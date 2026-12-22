package dev.quantumchamber.collapse;

import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * 1.3.3 S11：選門之後「等待」的計時與自動繼續（每一趟旅程一份；只在記憶體，重啟之後重新計時，和準備逾時相同）。這裡的「等待」是旅程已經選了門、卻還不能進入準備的期間：
 * COLLAPSING 的 WAITING（來源艙沒電、停用、結構不完整，或沒有原參與者在艙內）與 DORMANT。只記狀態、不讀時鐘：呼叫端傳入 server tick。只在 server thread 使用。
 * <p><b>自動繼續</b>（{@link #resume}）：條件成立（來源艙 OK，而且至少一位沒有被別趟占用的原參與者在艙內）就繼續，不必走出去再走進來。原本只認「由艙外進入」的邊緣，是為了
 * 不讓閘門在條件邊界上來回：電路閃爍時每個 tick 進出 PREPARE（反覆改門、取放目的世界的票、洗 log）。改成位準之後由 {@link #gateLost} 的退避擋住：每次準備到一半閘門失效，
 * 下一次自動繼續至少要等 200 ticks，之後每次加倍，上限 {@link #MAX_HOLD_TICKS}（同一趟旅程不重設）。原參與者由艙外走進來的邊緣不受這個退避限制（照舊立即繼續）。
 * <p><b>時限</b>（{@link #expired}；{@code limit} 是 {@link PrepareTimeout#limitTicks()}，正式值 6000 ticks）：
 * <ol>
 * <li>同一段等待連續滿 {@code limit}：一段從第一個等待的 tick 起算，到進入準備（{@link #resumed}）為止。</li>
 * <li>總時間上限：從這一趟第一次等待起滿 {@code 2 × limit}（{@link #TOTAL_FACTOR}），而且這時正在等待。等待與準備反覆切換時，每一段等待都不滿 {@code limit}，只靠第 1 點永遠不到期；
 *     有了這一點，從第一次等待起最多 {@code 2 × limit} 就取消，或正在進行的那一段準備再走完它自己的上限（一般門與原艙出發的準備上限也是 {@code limit}），所以最晚
 *     {@code 3 × limit} 結束。準備期間本身不因為這一點被取消。回家旅程的準備不設上限（M9 第 24 題），所以它的總時間不算準備的時間
 *     （{@link #excludePreparing}）。</li>
 * </ol>
 * 兩個計時在進入 SEALED、取消的寫出結果不明之後收斂回原狀時重新起算（{@link #restart}）。到期只在等待的 tick 判斷，判斷排在閘門之後：同一個 tick 條件恢復就先繼續、不取消。
 */
final class TripWait {
    /** 總時間上限是單段上限的幾倍。 */
    static final int TOTAL_FACTOR = 2;
    /** 自動繼續的間隔最長 1200 ticks（約 1 分鐘）：要遠短於等待的時限，條件恢復而且有人在艙內時才一定會繼續，不會等到取消。 */
    static final int MAX_HOLD_TICKS = 1200;

    private long since = -1;
    private long first = -1;
    private final CollapseBackoff hold = new CollapseBackoff();
    private long lostAt;
    /** 這一段的逾時 WARN 已記過（每段一則，由記 log 的一方讀寫）。 */
    boolean timeoutWarned;

    /** 這個 tick 旅程在等待：還沒有進行中的一段就從這個 tick 起算。 */
    void waiting(long now) {
        if (since < 0) {
            since = now;
            timeoutWarned = false;
        }
        if (first < 0) first = now;
    }

    /** 進入準備（或提交）：這一段等待結束。總時間與 {@link #gateLost} 的退避不重設。 */
    void resumed() { since = -1; }

    /** 準備到一半閘門失效、退回等待：記一次自動繼續的退避（200、400、800，之後都是 {@link #MAX_HOLD_TICKS}）。 */
    void gateLost(long now) {
        hold.failed(now);
        lostAt = now;
    }

    /** 總時間不算剛結束的這一段準備（{@code ticks}）。只給回家旅程用：它的「準備中」不設上限（M9 第 24 題），準備很久之後閘門閃一下，不能因此立刻到期。 */
    void excludePreparing(long ticks) { if (first >= 0) first += ticks; }

    /** 兩個計時都重新起算（進入 SEALED；取消的寫出結果不明之後收斂回原狀）。自動繼續的退避不重設。 */
    void restart() {
        since = -1;
        first = -1;
        timeoutWarned = false;
    }

    /** 自動繼續不在 {@link #gateLost} 之後的退避期內。 */
    boolean holdReady(long now) { return now >= holdUntil(); }

    /** 自動繼續的退避下一次允許的 tick（沒有退避時為 0；給 log 用）。 */
    long holdUntil() { return hold.delayTicks() == 0 ? 0 : Math.min(hold.retryAtTick(), lostAt + MAX_HOLD_TICKS); }

    /** 正在等待的這一段開始的 server tick；不在等待時是負數。 */
    long since() { return since; }

    /** 這一趟第一次等待的 server tick；還沒等過時是負數。 */
    long first() { return first; }

    /** 見類別說明的兩個時限；不在等待時不到期。 */
    boolean expired(long now, long limit) { return expired(since, first, now, limit); }

    /** {@link #expired(long, long)} 的純函式：{@code since} 是這一段開始的 tick（負數表示不在等待），{@code first} 是第一次等待的 tick。 */
    static boolean expired(long since, long first, long now, long limit) {
        return since >= 0 && (now - since >= limit || now - first >= TOTAL_FACTOR * limit);
    }

    /**
     * 這個 tick 要不要繼續（純函式）：{@code edge} 是原參與者由艙外進入的邊緣已成立（照舊立即繼續）；否則要在 {@link #gateLost} 的退避期之外（{@code holdReady}），而且
     * {@code level}（條件的位準：來源艙 OK、有可用的原參與者在艙內；只在需要時才讀）成立。
     */
    static boolean resume(boolean edge, boolean holdReady, BooleanSupplier level) {
        return edge || holdReady && level.getAsBoolean();
    }

    /**
     * 準備的閘門（上一個 tick 不在準備）這個 tick 是否成立，舊列與從投影艙出發的列共用：{@code watch} 的邊緣（{@link EntryWatch#gate}，含本 instance 第一次以位準評估）照舊立即
     * 成立；否則 {@code wait} 不在 {@link #gateLost} 之後的退避期內，而且位準成立（{@link EntryWatch#level}）。{@code source} 在同一次呼叫裡至多查詢一次。
     */
    static boolean gate(EntryWatch watch, TripWait wait, long now, Set<UUID> inside, Predicate<UUID> ready, Supplier<SourceSignal> source) {
        var signal = once(source);
        boolean edge = watch.gate(inside, ready, signal);
        return resume(edge, wait.holdReady(now), () -> EntryWatch.level(inside, ready, signal));
    }

    /** 只查詢一次的 supplier（來源艙的訊號要驗整座艙體，同一個 tick 不重複驗）。 */
    static <T> Supplier<T> once(Supplier<T> source) {
        return new Supplier<>() {
            private boolean read;
            private T value;

            @Override public T get() {
                if (!read) {
                    value = source.get();
                    read = true;
                }
                return value;
            }
        };
    }
}
