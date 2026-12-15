package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseService.LOG_MARKER;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.chamber.ChamberTierGeometry;
import dev.quantumchamber.mixin.PlayerManagerSaveInvoker;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.DustColorTransitionParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Clearable;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 投影艙第一次出現在某個宇宙時，對目的世界的 7×7×7（範圍）做的事（M8 T12A；spec 修訂 R-1、D-34～D-37）。
 * <p>由 {@link DestinationPreparer#project} 在第一次寫入之後、判斷寫入結果之前呼叫，只在那次寫入讓投影 Controller 的位置由沒有變成有時（第一次出現）；重做（PENDING 而
 * Controller 已在）與修復（COMPLETE）都不經這裡，照舊等人、不致死。{@link ProjectionWriter} 仍只寫方塊。
 * <ol>
 * <li>{@link #arrive}：取樣範圍內還活著的玩家（不分模式）→ 移除範圍內的非玩家實體（不掉落，移除時新產生的也移除）→ 記下附近還在的實體 → 逐一致死，死後收起畫面 →
 *     致死之後新出現的非玩家實體移進 interior、速度歸零 → {@link #effects} → 有人死或有實體被移除時記一則 INFO。同一個 tick 完成，不往外丟例外。</li>
 * <li>{@link #savePlayers}：之後第一次成功的原生存檔 checkpoint 之後，存下死者名單上在線的人的 playerdata（D-36）。</li>
 * </ol>
 * 只在 server thread 使用。這裡的每一則 log（含 debug）都帶 {@link CollapseService#LOG_MARKER}。
 * <p>M10 spec 6.3：範圍依 entry 的尺寸（{@code tier}，由 {@link DestinationPreparer#project} 傳入）。tier 11 是外框範圍 11×11×11：致死、移除與粒子都跟著用它；致死之後的掉落物
 * 仍移進本體的 interior（與尺寸無關）。上面說的「7×7×7」在 tier 11 時改讀為外框範圍。
 */
final class ProjectionArrival {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** 死亡訊息的 key（spec 修訂 R-1 第 5 點、D-35；字句由 controller 撰寫）：zh_tw「%1$s 被憑空出現的投影艙壓死了」。 */
    static final String DEATH_MESSAGE = "death.attack.quantumchamber.projection";
    /** 範圍每一面內縮的距離：只碰到邊界、沒有進入範圍的不算（原版 {@code ServerPlayNetworkHandler} 的碰撞檢查用同一個值；玩家半寬是 float，越過外側面約 1.2E-8 的不算）。 */
    static final double INSET = 1.0E-5;
    /** 移除非玩家實體最多幾輪：移除時新產生的實體（例如正在死亡的大史萊姆分裂出的小史萊姆）也移除，到沒有新的為止（R-1 第 7 點）。 */
    static final int REMOVAL_ROUNDS = 4;
    /** 「附近」：範圍外擴的格數。致死之前記下這裡還在的實體，之後不在名單上的就是新出現的（死亡掉落、經驗球、肩上的鸚鵡、游標與合成格的物品）。 */
    static final double NEARBY = 4;
    /** 移進 interior 時，實體的 bbox 與 interior 各面至少留的距離（浮點誤差的餘裕）。 */
    static final double MARGIN = 1.0E-4;
    /** 粒子的中心在艙體每一面外側的距離，與在面內的標準差（D-37：出現的特效只寫在 {@link #effects}）。 */
    private static final double FACE_GAP = 0.2, SPREAD = 1.8;
    /** {@link #savePlayers} 失敗時 WARN 的寫入種類，後面接那位玩家（每人各自依原因去重，{@link DestinationPreparer.SessionProgress#warnings}）。 */
    private static final String PLAYER_DATA_SAVE = "投影艙第一次出現的死者 playerdata 存檔";

    private ProjectionArrival() {}

    /**
     * 第一次出現（spec 修訂 R-1 第 4 點第 2～5 步；第 1 步的寫方塊由呼叫端做完）。{@code killed} 是跨 PREPARE 段落保留的死者名單（{@link DestinationPreparer.SessionProgress#killed}）：
     * 每處理完一人，只要他已經死亡就立即加入，即使傷害的呼叫在他死後才丟出例外。外層攔下 {@link RuntimeException}、記 WARN，不往外丟；每個實體各自攔例外，其他照常。
     */
    static void arrive(CollapseTarget target, ServerWorld world, Collection<UUID> killed, ChamberTier tier) {
        var sid = target.sessionUuid();
        try {
            var frame = target.frame();
            var range = range(frame, tier);
            // 1. 範圍內還活著的玩家，不分模式（含創造與旁觀，D-35）。騎乘中的人在移除載具之前取樣；只碰到邊界的不算（INSET）。
            var victims = world.getPlayers(player -> !player.isDead() && player.getBoundingBox().intersects(range));
            // 2～4. 先移除原本就在範圍內的非玩家實體，再記下附近還在的實體，最後致死：死者的掉落物才不會被當成原本就在地上而移除（D-36）。
            int removed = remove(world, range, sid);
            var before = new HashSet<Entity>(entities(world, range.expand(NEARBY)));
            var dead = new ArrayList<UUID>();
            for (var player : victims) kill(player, killed, dead, sid);
            // 5. 致死之後新出現的非玩家實體，不論死在哪裡，一律移進 interior、速度歸零（R-1 第 6 點）。
            settle(world, ChamberGeometry.interiorBox(frame), entities(world, range.expand(NEARBY)), before, sid);
            // 6. 粒子（R-1 第 8 點；M10 spec 6.3：在外框範圍六個面的外側）。沒有人死也照發。
            effects(world, frame, tier);
            // 7. 紀錄（R-1 第 10 點）：管理員可以查是哪座艙、誰選的門。
            if (!dead.isEmpty() || removed > 0) {
                LOGGER.info(LOG_MARKER, "投影艙第一次出現（spec 修訂 R-1）：session={} chamber={} 目的地={} 選門者={} 死者={} 移除的實體={}", sid, target.chamberUuid(),
                        CollapseService.describe(target.destination()), target.selectedBy(), dead, removed);
            }
        } catch (RuntimeException failure) {
            LOGGER.warn(LOG_MARKER, "投影艙第一次出現的處置沒有完成（不往外丟，流程照常）：session={} chamber={}", sid, target.chamberUuid(), failure);
        }
    }

    /**
     * 第一次出現之後第一次成功的原生存檔 checkpoint 之後（{@link DestinationPreparer#project}），存下死者名單上目前在線的人的 playerdata（spec 修訂 R-1 第 4 點第 6 步、D-36）：
     * checkpoint 只存世界，不補存的話，下次 autosave 之前當機，死者會帶著全部物品活在外殼裡，艙內另有一份。
     * <ul>
     * <li>先取出名單並清空，再逐人以 UUID 找目前在線的玩家（重生過的就存新的那一個；離線的登出時已存過，略過）。</li>
     * <li>每人經 {@link CollapseService#sideEffect}（比照 {@code PassageService.saveCrossedPlayerData}）：失敗只記 WARN，不重試、不往外丟。去重鍵帶玩家，同一個原因讓好幾位
     *     都存不下時每一位各記一則（鍵的數目以死者人數為上限，跟著 SessionProgress 丟棄）。先清空才不會在存檔失敗時每個 tick 再做一次全伺服器存檔。</li>
     * <li>不改世界。名單不持久化（session 終局或重啟時丟棄，交給原版的存檔）。單人與區網的主機玩家沒有效果（資料在 level.dat，R-5）。</li>
     * </ul>
     */
    static void savePlayers(MinecraftServer server, DestinationPreparer.SessionProgress session, UUID sid) {
        if (session.killed.isEmpty()) return;
        var killed = List.copyOf(session.killed);
        session.killed.clear();
        for (var uuid : killed) {
            var player = server.getPlayerManager().getPlayer(uuid);
            if (player == null) continue;
            CollapseService.sideEffect(session.warnings, () -> session.warnings, sid, PLAYER_DATA_SAVE + "（玩家=" + uuid + "）",
                    "不重試；原版的 autosave、登出與停服仍會存，crash 時以最後一次存下的 playerdata 為準（spec 修訂 R-1 重啟表）",
                    () -> ((PlayerManagerSaveInvoker) server.getPlayerManager()).quantumchamber$savePlayerData(player));
        }
    }

    /**
     * 出現的特效（D-37：之後加音效只改這裡）。艙體六個面的外側各發兩筆非強制的粒子：沿用艙體輝光藍白色的 dust transition 40 顆、{@code END_ROD} 12 顆。同一個世界 32 格內的
     * 玩家看得到，尊重玩家的粒子設定（比照 {@code ChamberGlowEmitter}）。失敗只記 debug，不影響流程。
     */
    static void effects(ServerWorld world, ChamberFrame frame, ChamberTier tier) {
        try {
            var box = box(frame, tier);
            var center = box.getCenter();
            var dust = new DustColorTransitionParticleEffect(new Vector3f(0.35f, 0.85f, 1.0f), new Vector3f(0.65f, 0.9f, 1.0f), 1.5f);
            for (var face : Direction.values()) {
                var axis = face.getAxis();
                double reach = axis.choose(box.getLengthX(), box.getLengthY(), box.getLengthZ()) / 2 + FACE_GAP;
                double x = center.x + face.getOffsetX() * reach, y = center.y + face.getOffsetY() * reach, z = center.z + face.getOffsetZ() * reach;
                double dx = axis == Direction.Axis.X ? 0 : SPREAD, dy = axis == Direction.Axis.Y ? 0 : SPREAD, dz = axis == Direction.Axis.Z ? 0 : SPREAD;
                world.spawnParticles(dust, x, y, z, 40, dx, dy, dz, 0);
                world.spawnParticles(ParticleTypes.END_ROD, x, y, z, 12, dx, dy, dz, 0.08);
            }
        } catch (RuntimeException failure) {
            LOGGER.debug(LOG_MARKER, "投影艙第一次出現的特效略過（不影響流程）：{}", frame.controllerPos(), failure);
        }
    }

    /**
     * 寬 {@code width}、高 {@code height}、腳在 {@code pos} 的實體，bbox 完整在 {@code interior} 內的最近位置（純函式）：每一軸各自夾住，各面留 {@link #MARGIN}；已經完整在內的
     * 不動。
     */
    static Vec3d inside(Box interior, Vec3d pos, double width, double height) {
        double half = width / 2 + MARGIN;
        return new Vec3d(clamp(pos.x, interior.minX + half, interior.maxX - half), clamp(pos.y, interior.minY + MARGIN, interior.maxY - height - MARGIN),
                clamp(pos.z, interior.minZ + half, interior.maxZ - half));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    /** 投影的範圍（整格；tier 7 是 7×7×7，tier 11 是外框範圍），與寫入器同一個推導（{@link ProjectionWriter#box}、{@link ChamberTierGeometry#bounds}）。 */
    private static Box box(ChamberFrame frame, ChamberTier tier) {
        return ProjectionWriter.box(ChamberTierGeometry.bounds(frame, tier));
    }

    /** 範圍：依尺寸的範圍每一面內縮 {@link #INSET}。 */
    static Box range(ChamberFrame frame, ChamberTier tier) {
        return box(frame, tier).contract(INSET);
    }

    /** bbox 與 {@code area} 相交、還在世界上的非玩家實體。以實體索引逐一比對（範圍查詢對很高或放大過的實體會漏），先複製成清單：之後會移除或移動它們。 */
    private static List<Entity> entities(ServerWorld world, Box area) {
        var result = new ArrayList<Entity>();
        for (var entity : world.iterateEntities()) {
            if (!(entity instanceof PlayerEntity) && !entity.isRemoved() && entity.getBoundingBox().intersects(area)) result.add(entity);
        }
        return result;
    }

    /**
     * 移除範圍內的非玩家實體，不掉落、沒有死亡訊息，到沒有新的為止，最多 {@link #REMOVAL_ROUNDS} 輪；還有剩就記 WARN，留在原處。回傳確實已移除的數目：其他模組讓
     * {@code discard} 不生效時，那個實體下一輪還會被找到，不重複計。移除時丟出例外的實體，每個只記一則 WARN。
     */
    private static int remove(ServerWorld world, Box range, UUID sid) {
        int removed = 0;
        var failed = new HashSet<Entity>();
        for (int round = 0; round < REMOVAL_ROUNDS; round++) {
            var found = entities(world, range);
            if (found.isEmpty()) return removed;
            for (var entity : found) {
                try {
                    // 載具的內容也不掉落：DISCARDED 的 shouldDestroy 是 true，箱子礦車、箱子船移除時會把內容噴在中心那一格（可能在範圍外）。比照 ProjectionWriter 對容器的做法。
                    Clearable.clear(entity);
                    entity.discard();
                } catch (RuntimeException failure) {
                    if (failed.add(entity)) LOGGER.warn(LOG_MARKER, "投影艙第一次出現時，移除範圍內的實體丟出例外，略過它（之後幾輪不再記）：session={} 實體={}", sid, entity, failure);
                }
                if (entity.isRemoved()) removed++;
            }
        }
        var left = entities(world, range);
        if (!left.isEmpty()) {
            LOGGER.warn(LOG_MARKER, "投影艙第一次出現時移除了 {} 輪，範圍內仍有 {} 個非玩家實體（例如其他模組一移除就產生新的），留在原處：session={} 實體={}", REMOVAL_ROUNDS,
                    left.size(), sid, left);
        }
        return removed;
    }

    /**
     * 致死一位玩家（D-35）：傳送尚未確認的先解除那個狀態，再以 {@code generic_kill}、{@link Float#MAX_VALUE} 傷害，死亡訊息換成 {@link #DEATH_MESSAGE}。他已經死亡就加入
     * {@code killed}（在 finally 裡）。死後才收起畫面：游標與合成格的物品因此走原版死者的分支，一律掉出（之後移進 interior）。收畫面的兩步效果與原版
     * {@code PlayerEntity.remove} 等價：原版先 {@code playerScreenHandler.onClosed}、在另開畫面時才 {@code onHandledScreenClosed}；這裡順序相反、第一步不設條件，只開背包或
     * 另開容器兩種狀態下伺服器端的掉落相同，而且不送 CloseScreen：送 CloseScreen 的話，client 會把帶死亡訊息的死亡畫面換成沒有訊息的那一個。
     */
    private static void kill(ServerPlayerEntity player, Collection<UUID> killed, List<UUID> dead, UUID sid) {
        try {
            // 跨維度傳送還沒被 client 確認時，原版不看 tag 就讓他無敵（/kill 也一樣）。
            if (player.isInTeleportationState()) player.onTeleportationDone();
            // generic_kill 在 BYPASSES_INVULNERABILITY、BYPASSES_ARMOR、BYPASSES_RESISTANCE 裡：創造、旁觀、不死圖騰、護甲、抗性、重生無敵都擋不住。
            player.damage(new Crushed(player.getDamageSources().genericKill()), Float.MAX_VALUE);
        } catch (RuntimeException failure) {
            LOGGER.warn(LOG_MARKER, "投影艙第一次出現時致死丟出例外：session={} 玩家={}", sid, player.getUuid(), failure);
        } finally {
            if (player.isDead()) {
                killed.add(player.getUuid());
                dead.add(player.getUuid());
            }
        }
        if (!player.isDead()) {
            LOGGER.warn(LOG_MARKER, "投影艙第一次出現時致死之後他仍活著（例如其他模組取消了死亡），留在原處：session={} 玩家={}", sid, player.getUuid());
            return;
        }
        try {
            // 第一步收目前的畫面、不送 CloseScreen 封包（closeHandledScreen 會送，排在死亡封包之後，client 的死亡畫面就沒有死亡訊息）。第二步是背包的 2×2 合成格：另開畫面時，
            // 第一步只收目前的畫面。沒有東西時什麼都不做；之後屍體移除時原版那次收畫面也沒有東西可收。
            player.onHandledScreenClosed();
            player.playerScreenHandler.onClosed(player);
        } catch (RuntimeException failure) {
            LOGGER.warn(LOG_MARKER, "投影艙第一次出現時收起死者的畫面丟出例外：session={} 玩家={}", sid, player.getUuid(), failure);
        }
    }

    /** 把 {@code found} 中不在 {@code before} 的實體（致死之後新出現的）移進 {@code interior}、速度歸零（{@link #inside}）。 */
    private static void settle(ServerWorld world, Box interior, List<Entity> found, Set<Entity> before, UUID sid) {
        for (var entity : found) {
            if (before.contains(entity)) continue;
            try {
                var to = inside(interior, entity.getPos(), entity.getWidth(), entity.getHeight());
                entity.refreshPositionAndAngles(to.x, to.y, to.z, entity.getYaw(), entity.getPitch());
                entity.setVelocity(Vec3d.ZERO);
            } catch (RuntimeException failure) {
                LOGGER.warn(LOG_MARKER, "投影艙第一次出現時，把新出現的實體移進艙內丟出例外，略過它：session={} 實體={} 世界={}", sid, entity, world.getRegistryKey().getValue(), failure);
            }
        }
    }

    /** {@code generic_kill}（{@code /kill} 那一種）只換死亡訊息（D-35）：不另建 damage_type，免得漏掉一個 tag 就有人不死。 */
    private static final class Crushed extends DamageSource {
        Crushed(DamageSource kill) {
            super(kill.getTypeRegistryEntry());
        }

        @Override
        public Text getDeathMessage(LivingEntity killed) {
            return Text.translatable(DEATH_MESSAGE, killed.getDisplayName());
        }
    }
}
