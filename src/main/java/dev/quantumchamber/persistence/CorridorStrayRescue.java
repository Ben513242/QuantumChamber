package dev.quantumchamber.persistence;

import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionWorld;
import dev.quantumchamber.transfer.SessionTransferService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.TeleportTarget;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 1.3.3 S8：走廊救援。存活、非旁觀的玩家人在走廊世界，卻不是任何旅程紀錄裡「還沒返還」的參與者（紀錄已不在、被傳送進來、登入時就在走廊、已返還卻又在走廊），
 * 連續 {@link #GRACE_TICKS} 個 tick 就送走；物品與藥效不動。寬限是為了避開同一 tick 的入場、返還與換頁（那些玩家在紀錄裡都還是未返還的參與者，本來就不算）。
 * <ul>
 * <li>他是某筆仍在的紀錄裡已返還的參與者：送回那座艙（與返還同一套落點挑選）；艙不可用（世界不在、區塊沒載入、控制器不在）或清過仍沒有安全的落點時照下一項。</li>
 * <li>其他：他的重生點（原版 {@code getRespawnTarget(alive=true)}：床或重生錨有效就用、不消耗重生錨；平行宇宙的床只要那個世界在就照用），再不行就主世界出生點。</li>
 * </ul>
 * 旁觀者不處理，除非他是某筆還占著走廊的紀錄裡已返還的參與者（他仍是那趟的 pin，不送走會一直擋住那趟的清理）。死亡中的玩家不處理（他重生時原版會把他帶離走廊）。
 * 計時只在記憶體。{@link #evacuate} 也給走廊在清空或蓋幾何之前立刻送走範圍內的外人用（不等寬限）。
 */
public final class CorridorStrayRescue {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** 寬限：連續這麼多個 server tick 都是「該送走」才送。 */
    public static final int GRACE_TICKS = 20;
    /** 被送走的人收到的 actionbar。 */
    public static final String MESSAGE = "message.quantumchamber.corridor.rescued";
    /** 送不走時同一位玩家的 WARN 間隔。 */
    private static final int WARN_INTERVAL_TICKS = 1200;
    private static final SessionTransferService TRANSFERS = new SessionTransferService();
    private static final Map<UUID, Integer> WARNED = new HashMap<>();

    /** 玩家 → 第一次被看到「該送走」的 server tick。 */
    private final Map<UUID, Integer> since = new HashMap<>();

    /** 每個 server instance attach 時建立一份；上一個 server 的 WARN 節流（以它的 tick 計）不帶過來。 */
    public CorridorStrayRescue() { WARNED.clear(); }

    enum Verdict { IGNORE, WAIT, RESCUE }

    /**
     * 這個 tick 對走廊世界裡一位玩家的判斷。{@code awaited}：他是某筆紀錄（current 或 flushed）裡還沒返還的參與者；{@code waited}：已連續幾個 tick 該送走。
     * {@code blocking}：他是某筆還占著走廊的紀錄裡已返還的參與者。死亡中、awaited，或不是 blocking 的旁觀者一律不處理（並清除計時）。
     */
    static Verdict verdict(boolean spectator, boolean alive, boolean awaited, boolean blocking, int waited) {
        if (spectator && !blocking || !alive || awaited) return Verdict.IGNORE;
        return waited >= GRACE_TICKS ? Verdict.RESCUE : Verdict.WAIT;
    }

    /** 每個 server tick（recovery 之後）呼叫。journal 不健康時不動任何人。 */
    public void tick(MinecraftServer server) {
        var corridor = server.getWorld(SuperpositionWorld.KEY);
        if (corridor == null) return;
        var players = List.copyOf(corridor.getPlayers());
        since.keySet().retainAll(players.stream().map(ServerPlayerEntity::getUuid).toList());
        if (players.isEmpty()) return;
        var journal = SessionRecoveryState.get(server);
        journal.requireHealthy();
        int now = server.getTicks();
        for (var player : players) {
            var id = player.getUuid();
            switch (verdict(player.isSpectator(), player.isAlive() && !player.isRemoved(), awaited(journal, id), blocking(journal, id), now - since.getOrDefault(id, now))) {
                case IGNORE -> since.remove(id);
                case WAIT -> since.putIfAbsent(id, now);
                case RESCUE -> { if (evacuate(player)) since.remove(id); }
            }
        }
    }

    private static boolean awaited(SessionRecoveryState journal, UUID player) {
        for (var rows : List.of(journal.allSessions(), journal.allFlushedSessions()))
            for (var row : rows.values()) if (row.participants().stream().anyMatch(person -> person.playerUuid().equals(player) && !person.returned())) return true;
        return false;
    }

    private static boolean blocking(SessionRecoveryState journal, UUID player) {
        return journal.allFlushedSessions().values().stream().anyMatch(row -> !row.spaceLeases().isEmpty() && returned(row, player).isPresent());
    }

    private static Optional<SessionRecoveryRecord.Participant> returned(JournalSession row, UUID player) {
        return row.participants().stream().filter(person -> person.playerUuid().equals(player) && person.returned()).findFirst();
    }

    private record Target(ServerWorld world, Vec3d pos, float yaw, float pitch, String kind) { }

    /**
     * 把走廊世界裡的 {@code player} 送走：依序試他已返還的那座艙、重生點、主世界出生點，離開走廊世界就算成功（跨維度傳送不重設速度，不以 pose 核對判斷）。
     * 墜落距離歸零；成功時送一則 actionbar、記 INFO。全部失敗（傳送被擋或丟出例外）回 false，呼叫端下一個 tick 再試；同一位玩家每 {@value #WARN_INTERVAL_TICKS} ticks 記一則 WARN。
     */
    public static boolean evacuate(ServerPlayerEntity player) {
        var server = player.getServer();
        var corridor = player.getServerWorld();
        if (server == null || !server.isOnThread() || corridor.getRegistryKey() != SuperpositionWorld.KEY) return false;
        var targets = new ArrayList<Target>();
        try { chamber(server, player).ifPresent(targets::add); }
        catch (RuntimeException unreadable) { LOGGER.debug("走廊救援讀不到旅程紀錄，改送重生點：{}", player.getUuid(), unreadable); }
        try {
            var respawn = player.getRespawnTarget(true, TeleportTarget.NO_OP);
            targets.add(new Target(respawn.world(), respawn.pos(), respawn.yaw(), respawn.pitch(), "重生點"));
        } catch (RuntimeException unresolved) { LOGGER.debug("走廊救援解析不到重生點，改送主世界出生點：{}", player.getUuid(), unresolved); }
        try { targets.add(new Target(server.getOverworld(), new TeleportTarget(server.getOverworld(), player, TeleportTarget.NO_OP).pos(), 0, 0, "主世界出生點")); }
        catch (RuntimeException unresolved) { targets.add(new Target(server.getOverworld(), server.getOverworld().getSpawnPos().toBottomCenterPos(), 0, 0, "主世界出生點")); }
        for (var target : targets) {
            if (target.world() == null || target.world() == corridor) continue;
            if (player.hasVehicle()) player.stopRiding();
            player.setVelocity(Vec3d.ZERO);
            player.fallDistance = 0;
            TRANSFERS.move(player, target.world(), target.pos(), Vec3d.ZERO, target.yaw(), target.pitch());
            if (player.getServerWorld() == corridor) continue;
            player.fallDistance = 0;
            WARNED.remove(player.getUuid());
            try { player.sendMessage(Text.translatable(MESSAGE), true); }
            catch (RuntimeException unsent) { LOGGER.debug("走廊救援的提示沒有送出：{}", player.getUuid(), unsent); }
            LOGGER.info("走廊救援：玩家不屬於任何進行中的旅程，已送出走廊世界：player={} 送到={} world={} pos={}", player.getUuid(), target.kind(),
                    target.world().getRegistryKey().getValue(), target.pos());
            return true;
        }
        int now = server.getTicks();
        var last = WARNED.get(player.getUuid());
        if (last == null || now - last >= WARN_INTERVAL_TICKS) {
            if (WARNED.size() >= 256) WARNED.clear();
            WARNED.put(player.getUuid(), now);
            LOGGER.warn("走廊救援：玩家送不出走廊世界（艙、重生點與主世界出生點的傳送都沒有成功），下一個 tick 再試：player={}", player.getUuid());
        }
        return false;
    }

    /**
     * 他已返還的那座艙（第一筆可用的）：一般列是原艙，從投影艙出發的列是那座投影艙（exact live）。封存的紀錄不算：那可能是很久以前、不相干的一趟，紀錄會一直留著。
     */
    private static Optional<Target> chamber(MinecraftServer server, ServerPlayerEntity player) {
        for (var row : SessionRecoveryState.get(server).allFlushedSessions().values()) {
            var person = returned(row, player.getUuid()).orElse(null);
            if (person == null || row.state() == SessionState.SEALED) continue;
            ServerWorld world;
            BlockPos controller;
            ChamberFrame frame;
            if (row instanceof HomeSessionRecord home) {
                var entry = home.entryEndpoint();
                world = server.getWorld(RegistryKey.of(RegistryKeys.WORLD, entry.worldKey()));
                if (world == null || dev.quantumchamber.universe.UniverseLifecycleService.resolveActive(server, entry.universeId()).orElse(null) != world) continue;
                controller = entry.controllerPos();
                frame = new ChamberFrame(controller, entry.facing());
            } else {
                var origin = ((SessionRecoveryRecord) row).origin();
                world = server.getWorld(RegistryKey.of(RegistryKeys.WORLD, origin.worldKey()));
                controller = origin.controllerPos();
                frame = new ChamberFrame(controller, origin.facing());
            }
            if (world == null || world == player.getServerWorld() || world.getChunkManager().getWorldChunk(controller.getX() >> 4, controller.getZ() >> 4) == null
                    || !(world.getBlockEntity(controller) instanceof ChamberControllerBlockEntity)) continue;
            var spot = SessionRecoveryManager.rescueSpot(row.sessionUuid(), world, frame, player.getUuid(), person.sourcePosition());
            if (spot.isPresent()) return Optional.of(new Target(world, spot.get(), person.yaw(), person.pitch(), "已返還的艙"));
        }
        return Optional.empty();
    }
}
