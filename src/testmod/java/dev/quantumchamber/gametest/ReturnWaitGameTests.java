package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.persistence.SessionRecoveryManager;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * 1.3.3 S10：任何人最多被旅程占住 5 分鐘。防的風險（H2-2、S17 的殘餘情形）：參與者離線不回來，或人在線上但來源艙已經不在，返還永遠做不完：艙與走廊容量一直被占住、
 * 已返還的隊友不能再去任何艙、在線的人一直被凍結，沒有任何解法。
 * <p>上限以 testmod 的接點縮短到 {@value #LIMIT} ticks（production 是 6000）；計時以「紀錄第一次被看到是返還中」到「這位參與者被記為已返還」的 server tick 差核對。
 */
public final class ReturnWaitGameTests implements FabricGameTest {
    private static final int LIMIT = 300;
    private static final String WAITING = "message.quantumchamber.return.waiting";

    /**
     * 整條路：兩人出發，乙在走廊裡斷線 → 整組返還、甲回原艙、紀錄等乙 → 滿上限之後乙被記為已返還、紀錄與走廊釋放 → 電還開著，甲自己再出發一趟（艙可用、隊友不再被占住）
     * → 乙登入時還在走廊座標 → 由走廊救援送到他的重生點，物品不變；甲的新旅程不受影響。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s10_offline_teammate", tickLimit = 100000)
    public void offline_teammate_is_released_after_the_limit_and_rescued_on_login(TestContext c) {
        var label = "s10_offline_teammate";
        if (!NativeCheckpointCases.begin(c)) return;
        var f = new M2CorridorGameTests.NativeEntry(c, 2);
        var hooks = new M2CorridorGameTests.TestHooks();
        ConnectedGameTestPlayer[] rejoined = {null};
        hooks.add(() -> { if (rejoined[0] != null) rejoined[0].close(); });
        var step = M9StartRejectionSupport.defaultStep(c, f, hooks);
        var journal = SessionRecoveryState.get(f.server);
        c.waitAndRun(2, step.apply(f::power));
        CorridorRemapJournalFaultGameTests.await(c, step, 3, label + "：沒有入場", f::activeReady, () -> "record=" + f.record(), () -> {
            var sid = f.record().sessionUuid();
            var first = f.players.getFirst().player();
            var second = f.players.remove(1);
            var absent = second.player().getUuid();
            var profile = second.player().getGameProfile();
            var home = respawnPoint(c, second.player());
            ReturnWaitLimit.shorten(c, hooks, LIMIT);
            second.disconnect();
            int[] returning = {-1};
            CorridorRemapJournalFaultGameTests.await(c, step, c.getTick() + 1, "S10_NOT_RELEASED（" + label + "）：離線的乙滿上限之後沒有被放開", () -> {
                var row = journal.flushedRecords().get(sid);
                if (row != null && row.state() == SessionState.RETURNING && returning[0] < 0) returning[0] = f.server.getTicks();
                return returning[0] >= 0 && (row == null || row.participants().stream().anyMatch(person -> person.playerUuid().equals(absent) && person.returned()));
            }, () -> "row=" + journal.flushedRecords().get(sid), () -> {
                int waited = f.server.getTicks() - returning[0];
                c.assertTrue(waited >= LIMIT - 5, "S10_TOO_EARLY（" + label + "）：上限 " + LIMIT + " ticks 之前不得放開：只等了 " + waited);
                CorridorRemapJournalFaultGameTests.await(c, step, c.getTick() + 1, "S10_NO_REDEPARTURE（" + label + "）：放開之後紀錄沒有移除，或原艙沒有再出發",
                        () -> !journal.records().containsKey(sid) && !journal.flushedRecords().containsKey(sid) && f.activeReady(), () -> "record=" + f.record(), () -> {
                    var next = f.record().sessionUuid();
                    c.assertTrue(f.record().participants().size() == 1 && f.record().participants().getFirst().playerUuid().equals(first.getUuid()),
                            "S10_FIXTURE（" + label + "）：新的一趟只有甲");
                    rejoined[0] = new ConnectedGameTestPlayer(c.getWorld(), profile);
                    var back = rejoined[0].player();
                    back.setNoGravity(true);
                    c.assertTrue(back.getServerWorld() == f.target, "S10_FIXTURE（" + label + "）：乙登入時照 playerdata 還在走廊世界：" + back.getServerWorld().getRegistryKey().getValue());
                    M5GameTestSupport.hud(rejoined[0]);
                    CorridorRemapJournalFaultGameTests.await(c, step, c.getTick() + 1, "S10_NOT_RESCUED（" + label + "）：乙登入之後還在走廊世界", () -> back.getServerWorld() != f.target,
                            () -> "乙 pos=" + back.getPos(), () -> {
                        requireAtRespawnPoint(c, label, back, home, f.inventories);
                        c.assertTrue(M5GameTestSupport.hud(rejoined[0]).overlays().contains(CorridorRescueGameTests.RESCUED), "S10_NO_MESSAGE（" + label + "）：乙收到被送出走廊的提示");
                        var record = f.record();
                        c.assertTrue(record != null && record.sessionUuid().equals(next) && record.state() == SessionState.SUPERPOSITION && first.getServerWorld() == f.target,
                                "S10_NEW_TRIP_DISTURBED（" + label + "）：乙登入與被送走不影響甲的新旅程：" + record);
                        f.trustedTeardown((int) c.getTick() + 1, c::complete, hooks);
                    });
                });
            });
        });
    }

    /**
     * 人在線上、來源艙整座不在了（控制器與方塊都被移除）：返還核對不過。時限內他被凍結在走廊裡、看到等待提示；滿上限之後解除凍結，人在重生點、物品不變，
     * 紀錄、走廊空間與租約都清掉。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s10_chamber_gone", tickLimit = 100000)
    public void online_player_is_released_when_the_origin_chamber_no_longer_exists(TestContext c) { releasedWithoutChamber(c, "s10_chamber_gone", false); }

    /** 同上，但他在走廊裡切成旁觀模式（整分支審查 M-1）：旁觀的參與者照樣是這趟的人，不送走就會一直擋住走廊清理，艙與隊友也放不開。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s10_chamber_gone_spectating", tickLimit = 100000)
    public void spectating_participant_is_released_when_the_origin_chamber_no_longer_exists(TestContext c) { releasedWithoutChamber(c, "s10_chamber_gone_spectating", true); }

    private static void releasedWithoutChamber(TestContext c, String label, boolean spectating) {
        stranded(c, label, true, (t, done) -> {
            var journal = SessionRecoveryState.get(t.f.server);
            if (spectating) t.player.changeGameMode(net.minecraft.world.GameMode.SPECTATOR);
            c.runAtTick(c.getTick() + LIMIT - 40, t.step.apply(() -> {
                c.assertTrue(journal.flushedRecords().containsKey(t.sid) && t.player.getServerWorld() == t.f.target && SessionRecoveryManager.blocks(t.player.getUuid(), t.f.server),
                        "S10_TOO_EARLY（" + label + "）：時限內仍在等待返還、人在走廊而且被凍結：row=" + journal.flushedRecords().get(t.sid));
                c.assertTrue(M5GameTestSupport.hud(t.connection).overlays().contains(WAITING), "S10_NO_WAITING_NOTICE（" + label + "）：被凍結超過約 10 秒的人看到等待提示");
            }));
            CorridorRemapJournalFaultGameTests.await(c, t.step, c.getTick() + LIMIT - 39, "S10_NOT_RELEASED（" + label + "）：來源艙不在時，滿上限之後沒有放開並收尾",
                    () -> !journal.records().containsKey(t.sid) && !journal.flushedRecords().containsKey(t.sid) && !spaces(t.f).containsKey(t.sid)
                            && t.player.getServerWorld() != t.f.target,
                    () -> "row=" + journal.flushedRecords().get(t.sid) + " space=" + spaces(t.f).containsKey(t.sid) + " 玩家@" + t.player.getServerWorld().getRegistryKey().getValue(), () -> {
                c.assertTrue(f(t).getTicks() - t.returning >= LIMIT - 5, "S10_TOO_EARLY（" + label + "）：上限之前不得放開：只等了 " + (f(t).getTicks() - t.returning));
                c.assertTrue(!SessionRecoveryManager.blocks(t.player.getUuid(), t.f.server), "S10_STILL_FROZEN（" + label + "）：放開之後不再凍結");
                requireAtRespawnPoint(c, label, t.player, t.home, t.f.inventories);
                c.assertTrue(M5GameTestSupport.hud(t.connection).overlays().contains(CorridorRescueGameTests.RESCUED), "S10_NO_MESSAGE（" + label + "）：收到被送出走廊的提示");
                var held = (Map<?, ?>) M4CandidateTestAccess.get(t.f.pages, "protectedLeases");
                c.assertTrue(t.slots.stream().noneMatch(held::containsKey), "S10_LEASE_NOT_RELEASED（" + label + "）：走廊租約 " + t.slots + " 要歸還：" + held.keySet());
                done.run();
            });
        });
    }

    /**
     * 對照：時限內恢復。重啟之後（以拿掉記憶體裡的 session 模擬，同 S17 的案例）原位的控制器帶著別的識別碼，返還核對不過、人被凍結；60 ticks 後換成沒有識別碼的控制器
     * （S17 認領）：照正常規則送回艙內，不是重生點。這一案不縮短上限。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s10_controller_put_back", tickLimit = 100000)
    public void player_returns_to_the_chamber_when_the_controller_is_put_back_in_time(TestContext c) {
        var label = "s10_controller_put_back";
        stranded(c, label, false, (t, done) -> c.runAtTick(c.getTick() + 60, t.step.apply(() -> {
            var journal = SessionRecoveryState.get(t.f.server);
            var world = c.getWorld();
            c.assertTrue(journal.flushedRecords().containsKey(t.sid) && t.player.getServerWorld() == t.f.target && SessionRecoveryManager.blocks(t.player.getUuid(), t.f.server),
                    "S10_FIXTURE（" + label + "）：控制器不在時返還做不完，人在走廊而且被凍結");
            M1ChamberGameTests.controllerWithoutId(world, t.f.frame);
            ChamberControllerBlock.refreshState(world, t.f.frame.controllerPos());
            CorridorRemapJournalFaultGameTests.await(c, t.step, c.getTick() + 1, "S10_NOT_RETURNED（" + label + "）：控制器放回之後沒有正常返還",
                    () -> !journal.flushedRecords().containsKey(t.sid) && t.player.getServerWorld() == world,
                    () -> "row=" + journal.flushedRecords().get(t.sid) + " 玩家@" + t.player.getServerWorld().getRegistryKey().getValue(), () -> {
                c.assertTrue(ChamberOccupantService.contains(ChamberGeometry.interiorBox(t.f.frame), t.player.getBoundingBox()),
                        "S10_NOT_IN_CHAMBER（" + label + "）：時限內恢復就照現行規則回艙內：" + t.player.getPos());
                done.run();
            });
        })));
    }

    private static net.minecraft.server.MinecraftServer f(Stranded t) { return t.f.server; }

    /** 一人旅程、來源艙已被拿掉、紀錄剛被看到是返還中的那一刻。 */
    private record Stranded(M2CorridorGameTests.NativeEntry f, Function<Runnable, Runnable> step, UUID sid, ConnectedGameTestPlayer connection, ServerPlayerEntity player, Vec3d home,
            Set<Integer> slots, int returning) { }

    /**
     * 一人從原艙出發、入場之後斷電（紀錄轉 RETURNING、人還在走廊），同一步讓來源艙核對不過：{@code whole} 時整座艙的方塊都清成空氣，否則控制器換成別的識別碼。
     * 之後交 {@code body}；它呼叫 done 時關閉夾具、結束。
     */
    private static void stranded(TestContext c, String label, boolean whole, java.util.function.BiConsumer<Stranded, Runnable> body) {
        if (!NativeCheckpointCases.begin(c)) return;
        var f = new M2CorridorGameTests.NativeEntry(c, 1);
        var hooks = new M2CorridorGameTests.TestHooks();
        var step = M9StartRejectionSupport.defaultStep(c, f, hooks);
        var journal = SessionRecoveryState.get(f.server);
        c.waitAndRun(2, step.apply(f::power));
        CorridorRemapJournalFaultGameTests.await(c, step, 3, label + "：沒有入場", f::activeReady, () -> "record=" + f.record(), () -> {
            var sid = f.record().sessionUuid();
            var connection = f.players.getFirst();
            var player = connection.player();
            var home = respawnPoint(c, player);
            var slots = f.record().spaceLeases().stream().map(lease -> lease.slotId()).collect(Collectors.toSet());
            var world = c.getWorld();
            var controller = f.frame.controllerPos();
            if (whole) ReturnWaitLimit.shorten(c, hooks, LIMIT);
            f.power();
            c.assertTrue(journal.flushedRecords().get(sid).state() == SessionState.RETURNING && player.getServerWorld() == f.target, "S10_FIXTURE（" + label + "）：斷電之後返還中、人還在走廊");
            int returning = f.server.getTicks();
            var bounds = ChamberGeometry.bounds(f.frame);
            ChamberProtectionService.get().authorizedMutation(() -> {
                if (!whole) return;
                for (var pos : BlockPos.iterate(bounds.getMinX(), bounds.getMinY(), bounds.getMinZ(), bounds.getMaxX(), bounds.getMaxY(), bounds.getMaxZ()))
                    world.setBlockState(pos.toImmutable(), Blocks.AIR.getDefaultState(), 3);
            });
            if (whole) c.assertTrue(world.getBlockState(controller).isAir(), "S10_FIXTURE（" + label + "）：控制器已不在");
            else {
                ((Map<?, ?>) M4CandidateTestAccess.get(dev.quantumchamber.chamber.ChamberSessions.gateway(), "sessions")).remove(f.record().chamberUuid());
                ((dev.quantumchamber.chamber.ChamberControllerBlockEntity) world.getBlockEntity(controller)).setChamberUuid(UUID.randomUUID());
            }
            M5GameTestSupport.hud(connection);
            body.accept(new Stranded(f, step, sid, connection, player, home, slots, returning), () -> { hooks.release(); f.close(); c.complete(); });
        });
    }

    private static Map<?, ?> spaces(M2CorridorGameTests.NativeEntry f) { return (Map<?, ?>) M4CandidateTestAccess.get(f.pages, "spaces"); }

    /** 給 {@code player} 一個測試區上方的強制重生點（位置可精確斷言；不需要床），回傳他重生時站的位置。 */
    private static Vec3d respawnPoint(TestContext c, ServerPlayerEntity player) {
        var spawn = c.getAbsolutePos(new BlockPos(1, 30, 1));
        player.setSpawnPoint(World.OVERWORLD, spawn, 90, true, false);
        return new Vec3d(spawn.getX() + 0.5, spawn.getY() + 0.1, spawn.getZ() + 0.5);
    }

    private static void requireAtRespawnPoint(TestContext c, String label, ServerPlayerEntity player, Vec3d home, Map<UUID, net.minecraft.nbt.NbtElement> inventories) {
        c.assertTrue(player.getServerWorld() == c.getWorld() && player.getPos().squaredDistanceTo(home) < 1e-6 && player.isAlive(),
                "S10_NOT_AT_RESPAWN_POINT（" + label + "）：人要活著在重生點 " + home + "：world=" + player.getServerWorld().getRegistryKey().getValue() + " pos=" + player.getPos());
        var now = player.writeNbt(new NbtCompound()).get("Inventory");
        if (!inventories.get(player.getUuid()).equals(now)) throw new GameTestException("S10_ITEMS_CHANGED（" + label + "）：物品不變：" + now);
    }
}
