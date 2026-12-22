package dev.quantumchamber.persistence;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 1.3.3 S10：旅程等一位參與者返還的上限。紀錄需要某位參與者返還，而他連續滿 {@link #LIMIT_TICKS} 個 server tick 都還沒返還時，不論原因都不再等他
 * （{@link ReturnGiveUp} 在紀錄裡把他記為已返還，其餘照正常流程收尾）。返還成功或紀錄不再需要他返還就清除，之後重新計時。
 * <p>只記在記憶體、以 server tick 計；伺服器重啟就重新計時（和準備逾時 {@code PrepareTimeout} 相同，不改存檔 schema）。
 */
public final class ReturnWait {
    /** 上限：6000 server ticks（正常 20 TPS 約 5 分鐘）。 */
    public static final int LIMIT_TICKS = 6000;
    /** 等待提示的間隔：開始等待滿 200 ticks（約 10 秒）送第一則，之後每 200 ticks。 */
    public static final int NOTICE_TICKS = 200;
    /** 旅程 → 參與者 → 第一次看到他該返還而還沒返還的 server tick。 */
    private final Map<UUID, Map<UUID, Integer>> since = new HashMap<>();

    /** 目前的上限（production 恆為 {@link #LIMIT_TICKS}）。逾時的判斷一律經這裡讀上限，testmod 的接點只改這一個方法（比照 {@code PrepareTimeout.limitTicks()}）。 */
    public static int limitTicks() { return LIMIT_TICKS; }

    /** {@link #expired(UUID, UUID, boolean, int, int)}，上限取 {@link #limitTicks()}。 */
    boolean expired(UUID session, UUID player, boolean pending, int now) { return expired(session, player, pending, now, limitTicks()); }

    /**
     * 每個 tick 對每位參與者呼叫一次。{@code pending}：紀錄需要他返還，而這個 tick 他還沒返還。不是：清除計時、回 false。是：第一次記下 {@code now}，
     * 連續滿 {@code limit} 起回 true（之後每次都回 true，寫入失敗時可以重試；旅程紀錄不在之後由 {@link #retain} 忘掉）。
     */
    boolean expired(UUID session, UUID player, boolean pending, int now, int limit) {
        if (!pending) {
            var players = since.get(session);
            if (players != null && players.remove(player) != null && players.isEmpty()) since.remove(session);
            return false;
        }
        return now - since.computeIfAbsent(session, ignored -> new HashMap<>()).computeIfAbsent(player, ignored -> now) >= limit;
    }

    /** {@code now} 是不是這位參與者等待提示的時點：計時中，開始後滿 {@value #NOTICE_TICKS} 起每 {@value #NOTICE_TICKS} 個 tick。 */
    boolean noticeDue(UUID session, UUID player, int now) {
        var start = since.getOrDefault(session, Map.of()).get(player);
        return start != null && now - start >= NOTICE_TICKS && (now - start) % NOTICE_TICKS == 0;
    }

    /** 只留紀錄還在的旅程。 */
    void retain(Set<UUID> sessions) { since.keySet().retainAll(sessions); }

    void clear() { since.clear(); }
}
