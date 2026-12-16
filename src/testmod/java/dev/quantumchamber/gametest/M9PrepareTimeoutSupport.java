package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M5GameTestSupport.at;
import static dev.quantumchamber.gametest.M5GameTestSupport.doorAll;
import static dev.quantumchamber.gametest.M5GameTestSupport.whenTicks;
import static dev.quantumchamber.gametest.M5UniverseSupport.collapsedToUniverse;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberSessionGateway;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.MembraneState;
import dev.quantumchamber.collapse.CollapseService;
import dev.quantumchamber.gametest.M5GameTestSupport.DormantOrigin;
import dev.quantumchamber.persistence.PlayerCheckpointStore;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DesiredAvailability;
import dev.quantumchamber.candidate.UniverseDiscoveryState;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseLifecycleService;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.block.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.WorldSavePath;
import org.apache.logging.log4j.Level;

/**
 * M9 T10（spec 2.2～2.4、2.6、V04、V06）：舊列準備逾時的 M5 run GameTest（{@code M5UniversePassageGameTests} 的 {@code m5_universe_m9_old_*}）共用步驟。
 * <ul>
 * <li>{@link #held}：DORMANT NEW 收據的正式塌縮（{@code M5UniverseSupport.collapsedToUniverse}），RESOLVE 時裝上 PASSAGE_READY 的提交暫緩（READY_HOLD；spec V04「以 testmod
 *     擋住準備」）與準備逾時上限的覆寫（先設成很大，不會到期），進入 PREPARE 之後交出段開始的 server tick。</li>
 * <li>到期的 tick 由測試以 {@link Held#expireAt} 指定（上限＝到期的 server tick − 段開始），之後在那個 tick 的 GameTest callback（早於塌縮流程，{@link #atServerTick}）或塌縮流程
 *     tick 結束之後（{@link #afterCollapse}，plan [P-14] 的「逾時先」接點）觀察與動作。</li>
 * </ul>
 * key 與 log 字句寫成字面（不信任 production 常數）。
 */
final class M9PrepareTimeoutSupport {
    static final String TIMED_OUT = "message.quantumchamber.m9.prepare_timed_out";
    /** 每段一則的逾時 WARN 的開頭（spec V04「「PREPARE 逾時」WARN 恰一則」）。 */
    static final String TIMEOUT_WARN = "PREPARE 逾時：";
    /** 取消沒有完成（REJECTED、RESTORED、QUARANTINED、ROLL_FORWARD_PENDING）的 WARN（同 SID、同原因一則）。 */
    static final String CANCEL_WARN = "準備逾時的取消沒有完成";
    /** 取消成立的 INFO。 */
    static final String CANCELLED_INFO = "PREPARE 逾時，這一趟已取消";
    /** 取消的寫出結果不明、之後收斂成移除的 INFO（[D-29]）。 */
    static final String CONVERGED_INFO = "準備逾時的取消收斂成移除";
    /** 取消的寫出結果不明、之後收斂回 COLLAPSING、PREPARE 重新起算的 INFO。 */
    static final String RESUMED_INFO = "準備逾時的取消沒有成立，已收斂回 COLLAPSING";
    /** PREPARE 期間參與者關門的終局 INFO（M5 既有字句）。 */
    static final String PARTICIPANT_INFO = "PREPARE 期間參與者關門，塌縮已結束";
    /** 上限覆寫的初值：不會在測試期間到期。 */
    static final int UNSET = 1_000_000;

    private M9PrepareTimeoutSupport() {}

    /** 擋在 PASSAGE_READY 之前的一段 PREPARE。 */
    record Held(int since, ServerWorld universe, UUID sid, UUID chamber, UniverseId id, M5TestHooks.ReadyHold hold, M9TestHooks.Limit limit) {
        /** 讓這一段在 server tick {@code tick} 到期（上限＝tick − 段開始）。 */
        void expireAt(int tick) { limit.set(tick - since); }
    }

    /** 見類別說明。{@code others} 是另外的原參與者（都已返還、在艙外）。 */
    static void held(TestContext c, DormantOrigin origin, M2CorridorGameTests.TestHooks hooks, List<UUID> others, Consumer<Held> then) {
        var server = c.getWorld().getServer();
        var journal = SessionRecoveryState.get(server);
        collapsedToUniverse(c, origin, hooks, others, (resolved, universe, sid, chamber, id) -> {
            var hold = M5GameTestSupport.holdReady(c, sid, hooks);
            var limit = M9TestHooks.overridePrepareTimeoutLimit(c, hooks, UNSET);
            whenTicks(c, resolved + 1, 40, () -> M9PrepareWaitSupport.legacySince(server, sid) >= 0,
                    entered -> then.accept(new Held(M9PrepareWaitSupport.legacySince(server, sid), universe, sid, chamber, id, hold, limit)),
                    () -> "M9_T10_FIXTURE：RESOLVE 之後沒有進入 PREPARE：record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }

    /** 在 server tick {@code serverTick} 的 GameTest callback（早於那個 tick 的塌縮流程）執行 {@code body}；callback 不在那個 server tick 執行時以 fixture 失敗。 */
    static void atServerTick(TestContext c, M2CorridorGameTests.TestHooks hooks, int serverTick, Runnable body) {
        var server = c.getWorld().getServer();
        long offset = server.getTicks() - c.getTick();
        if (serverTick - offset <= c.getTick()) throw new GameTestException("M9_T10_FIXTURE：server tick " + serverTick + " 已經過了（現在 " + server.getTicks() + "）");
        at(c, serverTick - offset, hooks, () -> {
            if (server.getTicks() != serverTick)
                throw new GameTestException("M9_T10_FIXTURE：排在 server tick " + serverTick + " 的 callback 在 server tick " + server.getTicks() + " 執行");
            body.run();
        });
    }

    /**
     * 在 server tick {@code serverTick} 的塌縮流程 tick 結束之後執行 {@code check}（{@link M9TestHooks#afterCollapseTick}），下一個 server tick 的 GameTest callback 交回 {@code check}
     * 的結果（例外原樣讓 test 失敗、先釋放 hooks），再執行 {@code then}。
     */
    static void afterCollapse(TestContext c, M2CorridorGameTests.TestHooks hooks, int serverTick, String label, Runnable check, Runnable then) {
        var after = M9TestHooks.afterCollapseTick(c, hooks, c.getWorld().getServer(), serverTick, check);
        atServerTick(c, hooks, serverTick + 1, () -> {
            after.rethrow(label);
            then.run();
        });
    }

    /** 這個 session 的 WARN（帶塌縮流程 marker）中含 {@code fragment} 的則數。 */
    static int warns(LogCapture capture, UUID sid, String fragment) {
        return capture.marked(Level.WARN, CollapseService.LOG_MARKER.getName(), fragment, sid.toString()).size();
    }

    /** 這個 session 的 INFO（帶塌縮流程 marker）中含 {@code fragment} 的則數。 */
    static int infos(LogCapture capture, UUID sid, String fragment) {
        return capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), fragment, sid.toString()).size();
    }

    /** 原艙 Controller 的 latch（M7 v1.6 A；NBT {@code RearmRequiresPlayerClose}）。 */
    static boolean latched(ServerWorld world, ChamberFrame frame) {
        var controller = M5GameTestSupport.controller(world, frame);
        return controller != null && controller.rearmRequiresPlayerClose();
    }

    /** 原艙 Controller 的燈號（{@code lamp}）。 */
    static int lamp(ServerWorld world, ChamberFrame frame) { return world.getBlockState(frame.controllerPos()).get(ChamberControllerBlock.LAMP); }

    /** journal（current 與 flushed）都沒有這個 session。 */
    static boolean gone(SessionRecoveryState journal, UUID sid) { return !journal.records().containsKey(sid) && !journal.flushedRecords().containsKey(sid); }

    /** 這位玩家目前讀到（並清掉）的 M9 actionbar。 */
    static List<String> m9(ConnectedGameTestPlayer connection) { return M5GameTestSupport.hud(connection).m9Overlays(); }

    /** discovery 有這個 UniverseId 的 gameplay-eligible record（直接讀正式檔）。 */
    static boolean discovered(MinecraftServer server, UniverseId id) {
        try {
            return UniverseDiscoveryState.load(server.getSavePath(WorldSavePath.ROOT)).find(id).filter(record -> record.gameplayEligible()).isPresent();
        } catch (IOException failure) {
            throw new IllegalStateException("讀不到 discovery", failure);
        }
    }

    /**
     * spec V04：逾時取消成立之後（到期那個 tick 的塌縮流程結束時）的共同斷言：列 checked 移除；原艙 25 格門一般開門；latch 為真；每位 {@code online} 參與者恰一則
     * {@code m9.prepare_timed_out}（呼叫前要先清掉他們的 actionbar）；「PREPARE 逾時」WARN 恰一則、這個 session 沒有其他 WARN 與 ERROR；取消成立的 INFO 恰一則；目的宇宙的 catalog 與
     * discovery 保留；目的世界的票、runtime 與來源票都已釋放；presence 回到 NONE。{@code cancelWarns} 是預期的取消失敗 WARN 數（V06 (1)）。
     */
    static Map<String, Boolean> cancelled(TestContext c, ChamberFrame frame, LogCapture capture, Held held, List<ConnectedGameTestPlayer> online, int cancelWarns) {
        var world = c.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var sid = held.sid();
        var witness = new LinkedHashMap<String, Boolean>();
        witness.put("rowRemoved", gone(journal, sid));
        witness.put("doorPlainOpen", doorAll(world, frame, true, MembraneState.NONE));
        witness.put("latched", latched(world, frame));
        for (var connection : online) witness.put("onePrompt." + connection.player().getName().getString(), m9(connection).equals(List.of(TIMED_OUT)));
        witness.put("oneTimeoutWarn", warns(capture, sid, TIMEOUT_WARN) == 1);
        witness.put("cancelWarns" + cancelWarns, warns(capture, sid, CANCEL_WARN) == cancelWarns);
        witness.put("noOtherWarnOrError", capture.matching(Level.WARN, sid.toString()).size() == 1 + cancelWarns && capture.matching(Level.ERROR, sid.toString()).isEmpty());
        witness.put("oneCancelledInfo", infos(capture, sid, CANCELLED_INFO) == 1);
        var record = UniverseRegistryState.get(server).flushedRecords().get(held.id());
        witness.put("catalogKept", record != null && record.desiredAvailability() == DesiredAvailability.EAGER_ENABLED
                && UniverseLifecycleService.resolveActive(server, held.id()).isPresent());
        witness.put("discoveryKept", discovered(server, held.id()));
        witness.put("destinationTicketReleased", M5GameTestSupport.destinationTickets(held.universe(), sid).isEmpty());
        witness.put("runtimeAndSourceTicketReleased", !M4CandidateTestAccess.runtimeHeld(sid) && !M4CandidateTestAccess.sourceTicketHeld(sid));
        witness.put("presenceNone", ChamberSessions.gateway().presence(server, held.chamber()) == ChamberSessionGateway.Presence.NONE);
        return witness;
    }

    /**
     * 參與者親手關門之後（spec V04「參與者親手關門 → 下一次刷新以新 SID 出發」、V06 (2b)）：支援原生 checkpoint 的平台（{@code PlayerCheckpointStore.nativeCheckpointPlatform()}，
     * Windows、Linux、macOS）上同一座艙已以新的 SID 出發（journal 有這座艙的另一個 session）；不支援的平台原生 checkpoint 的預檢會拒絕入場，改斷言比較器離開 3
     * （不再被 latch 擋住）。之後斷電，等新的 session 返還、移除（M7 {@code trustedTeardown} 的做法：正式 LOW 返還），
     * 再執行 {@code then}。
     */
    static void departedThenTeardown(TestContext c, M2CorridorGameTests.TestHooks hooks, DormantOrigin origin, Held held, Map<String, Boolean> witness, String label,
            Runnable then) {
        var world = c.getWorld(); var server = world.getServer();
        var others = M7RearmGameTests.sessionsOf(server, held.chamber()).stream().filter(sid -> !sid.equals(held.sid())).toList();
        if (PlayerCheckpointStore.nativeCheckpointPlatform()) {
            var next = others.size() == 1 ? journal(server).flushedRecords().get(others.getFirst()) : null;
            witness.put("departedWithANewSidArming", next != null && next.state() == SessionState.ARMING);
        } else {
            witness.put("latchNoLongerHolds", M7RearmGameTests.comparator(world, origin.frame) != 3);
        }
        if (others.isEmpty()) { then.run(); return; }
        c.setBlockState(DormantOrigin.POWER, Blocks.AIR);
        whenTicks(c, (int) c.getTick() + 1, 3000, () -> M7RearmGameTests.sessionsOf(server, held.chamber()).isEmpty()
                && ChamberSessions.gateway().presence(server, held.chamber()) == ChamberSessionGateway.Presence.NONE, returned -> then.run(),
                () -> "M9_T10_FIXTURE（" + label + "）：新的 session 斷電之後沒有返還、移除：" + M7RearmGameTests.sessionsOf(server, held.chamber()), hooks);
    }

    private static SessionRecoveryState journal(MinecraftServer server) { return SessionRecoveryState.get(server); }

    /**
     * 逾時取消（checked 終局）的寫出結果不明（V06 (4)(5)）：取消的那一次 journal flush（flushed 仍是這個 session 的 COLLAPSING、current 已沒有它）在寫出之前先把它隔離，
     * 再受控失敗；終局因此回 QUARANTINED（寫出前 CAS 不符，H3 的收斂接手）。只發生一次。
     */
    static final class QuarantineOnCancel implements Consumer<SessionRecoveryState> {
        private final UUID sid;
        private int hits;

        QuarantineOnCancel(UUID sid) { this.sid = sid; }

        @Override public void accept(SessionRecoveryState state) {
            if (hits > 0) return;
            var durable = state.flushedRecords().get(sid);
            if (durable == null || durable.state() != SessionState.COLLAPSING || state.records().containsKey(sid)) return;
            hits++;
            state.quarantine(sid);
            throw new IllegalStateException("M9 T10 GameTest 受控：逾時取消的寫出結果不明（寫出之前 session 已被隔離）");
        }

        int hits() { return hits; }
    }

    /**
     * V06 (5)：模擬「取消的移除其實已經落盤、本 instance 還沒讀回」：隔離中的 session 從 journal 的 flushed、checked authority 與 authority history 拿掉（反射；本 mod 的欄位），
     * 之後 H3 的收斂以「沒有 flushed authority → checked 移除」收斂成移除。只在 server thread、session 隔離中、current 已沒有它時呼叫。
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void removalLandedWhileQuarantined(SessionRecoveryState journal, UUID sid) {
        if (!journal.quarantinedSessions().contains(sid) || journal.records().containsKey(sid))
            throw new GameTestException("M9_T10_FIXTURE：只在隔離中、current 已沒有它時模擬落盤的移除：quarantined=" + journal.quarantinedSessions() + " current="
                    + journal.records().containsKey(sid));
        var flushed = new LinkedHashMap((Map) M4CandidateTestAccess.get(journal, "flushed"));
        flushed.remove(sid);
        M4CandidateTestAccess.set(journal, "flushed", Map.copyOf(flushed));
        ((Map) M4CandidateTestAccess.get(journal, "checkedAuthority")).remove(sid);
        ((Map) M4CandidateTestAccess.get(journal, "authorityHistory")).remove(sid);
    }
}
