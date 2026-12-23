package dev.quantumchamber.collapse;

import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.persistence.FailureText;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 1.5.0 P5（使用者 2026-12-23 第 13 項裁示）：開服時，通道已經打開、時間還沒到、而且還沒有人穿過的旅程退回準備中（PASSAGE_READY→COLLAPSING，清掉打開與到期時間），之後照既有的
 * 重啟續做：有隊員回到艙內才再打開，重新倒數 60 秒。單人世界從選單離開時伺服器馬上停下，沒有下一個 tick 可以處理，所以在開服時做。
 * <p>必須在 {@link CollapseService} 與 {@link HomeClosure} 擷取「開服當下已打開」的名單之前執行；沒有退回的（有人穿過、開滿 60 秒、寫入失敗、M5 authority 沒有初始化成功）
 * 照舊由它們結束那一趟。
 * <p>{@link SuperpositionSessionManager} 的開服接手已經看過「已打開」的列、沒有取來源票，所以退回之後在這裡補：沒有票的話，沒有人在附近時投影艙不會載入，等待到期也取消不了，
 * 那座艙會一直算使用中。
 */
final class RestartReopen {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");

    private RestartReopen() {}

    static void onStarted(MinecraftServer server) {
        SessionRecoveryState journal;
        List<UUID> opened;
        try {
            journal = SessionRecoveryState.get(server);
            if (!journal.recoveryWritesSafe()) return;
            opened = journal.allFlushedSessions().entrySet().stream().filter(row -> row.getValue().state() == SessionState.PASSAGE_READY).map(Map.Entry::getKey).toList();
        } catch (RuntimeException unhealthy) {
            // 讀不到 journal 的 ERROR 由 CollapseService 記。
            return;
        }
        for (var sid : opened) {
            try { reopen(server, journal, sid); }
            catch (RuntimeException failure) { failed(sid, failure); }
        }
    }

    private static void reopen(MinecraftServer server, SessionRecoveryState journal, UUID sid) {
        long time = server.getOverworld().getTime();
        var pages = CorridorPageManager.forServer(server);
        SessionRecoveryState.CommitResult result;
        java.util.function.Consumer<SuperpositionSessionManager> ticket;
        switch (journal.allFlushedSessions().get(sid)) {
            case SessionRecoveryRecord row -> {
                if (!untouched(row.collapse().crossed(), row.collapse().passageExpiresAtGameTime(), time)) return;
                var next = row.withCollapse(SessionState.COLLAPSING, row.collapse().withoutPassage());
                result = pages.exclusiveOperation(sid, () -> journal.commitRestore(server, row, next));
                ticket = sessions -> sessions.acquireCollapseTicket(server, next);
            }
            case HomeSessionRecord row -> {
                var home = row.home();
                if (!(home.closeIntent() instanceof HomeSessionRecord.None) || home.stopReason().isPresent()
                        || !untouched(home.crossed(), home.passageExpiresAtGameTime(), time)) return;
                var next = row.withHome(SessionState.COLLAPSING, home.withoutPassage());
                result = pages.exclusiveOperation(sid, () -> journal.commitHomeRestore(server, row, next));
                ticket = sessions -> sessions.adoptHomeSource(server, next);
            }
        }
        if (!result.committed()) {
            failed(sid, result.failure().orElseThrow());
            return;
        }
        LOGGER.info(CollapseService.LOG_MARKER, "開服時通道已打開、還沒有人穿過，退回準備中，有隊員回到艙內再打開：session={}", sid);
        try {
            if (ChamberSessions.gateway() instanceof SuperpositionSessionManager sessions) ticket.accept(sessions);
        } catch (RuntimeException failure) {
            LOGGER.warn(CollapseService.LOG_MARKER, "退回準備中之後沒有取得來源票，要有人走近那座艙，等待才會繼續或到期取消：session={}：{}", sid, FailureText.describe(failure), failure);
        }
    }

    /** 沒有人穿過，而且 60 秒還沒走完。 */
    static boolean untouched(List<UUID> crossed, long expires, long time) { return crossed.isEmpty() && time < expires; }

    private static void failed(UUID sid, RuntimeException failure) {
        LOGGER.warn(CollapseService.LOG_MARKER, "開服時沒有把已打開的通道退回準備中，這一趟照舊結束：session={}：{}", sid, FailureText.describe(failure), failure);
    }
}
