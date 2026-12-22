package dev.quantumchamber.persistence;

import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.superposition.SessionState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 1.3.3 S10：任何人最多被旅程占住 5 分鐘（最後的保底，不取代各自的修正）。每個 recovery tick 最先執行，不在返還引擎的任何提早返回之後：逐筆看 flushed 的紀錄，
 * 「紀錄需要這位參與者返還、而他還沒返還」就計時（{@link ReturnWait}），不看原因（離線、停在死亡畫面、來源艙核對不過、移動或 checkpoint 一直失敗）。
 * <ul>
 * <li>在線上的人等待滿約 10 秒起，每約 10 秒收到一則 actionbar（{@link #NOTICE}）。</li>
 * <li>連續滿上限：在紀錄裡把他記為已返還，寫法與正常返還完全相同（一般列 {@code returnedRecord} 經 {@code put}，從投影艙出發的列 {@code returnedHome} 經 checked roll-forward），
 *     只是不搬人、不寫玩家 checkpoint。之後照正常流程收尾；他人還在走廊時由 {@link CorridorStrayRescue} 送走。</li>
 * <li>這一筆寫入在同 SID 的操作進行中、隔離中、roll-forward 未確認或 current 有未 checked 的內容時不做，等條件成立；寫不出去時退避
 *     {@value #RETRY_TICKS} ticks、同一原因只記一則 WARN。INFO 只在 flushed 讀到他已返還之後才記，不把沒落盤的寫入當成功。</li>
 * </ul>
 */
final class ReturnGiveUp {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** 等待返還中的人看到的 actionbar。 */
    static final String NOTICE = "message.quantumchamber.return.waiting";
    private static final int RETRY_TICKS = 200;

    private final ReturnWait wait = new ReturnWait();
    /** 已寫入「記為已返還」、等 flushed 確認之後記 INFO：旅程 → 參與者 → 原因。 */
    private final Map<UUID, Map<UUID, String>> written = new HashMap<>();
    private int retryTick = Integer.MIN_VALUE;
    private String warned;

    /**
     * 這趟要送回去的艙這個 tick 可不可用（返還引擎每次處理這一筆時回報）。連續不可用滿上限起回 true：之後收尾不再要求那座艙存在。計時與參與者的分開，
     * 鍵用旅程自己的 UUID（不會是參與者）。
     */
    boolean chamberMissing(UUID session, boolean missing, int now) { return wait.expired(session, session, missing, now); }

    void clear() { wait.clear(); written.clear(); retryTick = Integer.MIN_VALUE; warned = null; }

    void tick(MinecraftServer server, SessionRecoveryState journal, CorridorPageManager pages) {
        int now = server.getTicks();
        var flushed = journal.allFlushedSessions();
        wait.retain(flushed.keySet());
        written.keySet().retainAll(flushed.keySet());
        for (var row : flushed.values()) {
            var sid = row.sessionUuid();
            boolean returning = row instanceof HomeSessionRecord home ? SessionRecoveryManager.homeReturning(home) : needsReturn((SessionRecoveryRecord) row, pages);
            var overdue = new ArrayList<UUID>();
            for (var person : row.participants()) {
                var id = person.playerUuid();
                boolean pending = returning && !person.returned();
                if (wait.expired(sid, id, pending, now)) overdue.add(id);
                else if (pending && wait.noticeDue(sid, id, now)) notice(server.getPlayerManager().getPlayer(id));
                if (person.returned()) {
                    var reason = written.getOrDefault(sid, Map.of()).get(id);
                    if (reason != null) {
                        written.get(sid).remove(id);
                        LOGGER.info("返還等待已滿 {} ticks，不再等這位參與者，紀錄已把他記為已返還（{}）；人還在走廊時由走廊救援送走：session={} player={}",
                                ReturnWait.limitTicks(), reason, sid, id);
                    }
                }
            }
            if (overdue.isEmpty() || now < retryTick) continue;
            try {
                if (write(server, journal, pages, row, overdue)) for (var id : overdue) written.computeIfAbsent(sid, ignored -> new HashMap<>()).putIfAbsent(id, reason(server, id));
                warned = null;
            } catch (RuntimeException failure) {
                retryTick = now + RETRY_TICKS;
                var key = FailureText.dedupeKey(failure);
                if (!key.equals(warned)) LOGGER.warn("返還等待已滿上限，但「記為已返還」還寫不出去，{} ticks 後再試：session={}：{}", RETRY_TICKS, sid, FailureText.describe(failure), failure);
                warned = key;
            }
        }
    }

    /** 一般列現在需不需要參與者返還：RETURNING、已請求保留式返還的 MEASURED、COLLAPSING（還有人沒返還就是 RETURN_PLAYERS）。 */
    private static boolean needsReturn(SessionRecoveryRecord record, CorridorPageManager pages) {
        return switch (record.state()) {
            case RETURNING, COLLAPSING -> true;
            case MEASURED -> pages.measuredRecoveryRequested(record.sessionUuid());
            case ARMING, SUPERPOSITION, PASSAGE_READY, SEALED -> false;
        };
    }

    /** 把 {@code overdue} 記為已返還。回 false：現在不能寫（等條件成立，不算失敗）；寫出失敗時丟出。 */
    private static boolean write(MinecraftServer server, SessionRecoveryState journal, CorridorPageManager pages, JournalSession row, List<UUID> overdue) {
        var sid = row.sessionUuid();
        if (pages.operationInProgress(sid) || journal.quarantinedSessions().contains(sid) || journal.rollForwardPending(sid) || !journal.recoveryWritesSafe()) return false;
        if (row instanceof HomeSessionRecord home) {
            if (!home.equals(journal.allSessions().get(sid))) return false;
            var next = home;
            for (var id : overdue) next = SessionRecoveryManager.returnedHome(next, id);
            var target = next;
            var result = pages.exclusiveOperation(sid, () -> journal.commitHomeRollForward(server, home, target));
            if (!result.committed() && result.status() != SessionRecoveryState.CommitResult.Status.ROLL_FORWARD_PENDING)
                throw new IllegalStateException("HOME 列的返還進度尚未 checked：" + result.status(), result.failure().orElse(null));
            return true;
        }
        var record = (SessionRecoveryRecord) row;
        var current = journal.records().get(sid);
        // 與返還引擎相同：current 有未 checked 的 candidate／selection 時不隨這筆寫入承認。
        if (current == null || current.state() != record.state() || !record.candidateContext().equals(current.candidateContext())
                || !record.candidateLedger().equals(current.candidateLedger()) || !record.candidateSelection().equals(current.candidateSelection())) return false;
        var next = current;
        for (var id : overdue) next = SessionRecoveryManager.returnedRecord(next, id);
        var target = next;
        pages.exclusiveOperation(sid, () -> { journal.put(target); journal.flush(server); return null; });
        return true;
    }

    private static String reason(MinecraftServer server, UUID player) {
        var online = server.getPlayerManager().getPlayer(player);
        return online == null || online.isRemoved() ? "離線" : !online.isAlive() ? "停在死亡畫面" : "在線上，但來源艙核對不過、或移動與玩家 checkpoint 一直沒有成功";
    }

    private static void notice(ServerPlayerEntity player) {
        if (player == null || player.isRemoved()) return;
        try { player.sendMessage(Text.translatable(NOTICE), true); }
        catch (RuntimeException unsent) { LOGGER.debug("等待返還的提示沒有送出：{}", player.getUuid(), unsent); }
    }
}
