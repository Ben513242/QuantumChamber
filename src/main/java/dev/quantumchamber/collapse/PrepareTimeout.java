package dev.quantumchamber.collapse;

/**
 * M9（spec 第 2 節）：準備的計時純函式。T9 只有等待提示的時點（spec 2.5、[D-6]）；逾時（{@code PREPARE_TIMEOUT_TICKS}）在 T10 加。時間一律是 server tick
 * （{@code server.getTicks()}），{@code since} 是這一段 PREPARE 開始的 tick，不在 PREPARE 時是負數。
 */
public final class PrepareTimeout {
    /** 等待提示的間隔：段開始滿 200 ticks（約 10 秒）送第一則，之後每 200 ticks（spec 2.5）。 */
    public static final int WAIT_PROMPT_TICKS = 200;
    /** T10 RED 骨架：上限（GREEN 定為 6000）。 */
    public static final int LIMIT_TICKS = 0;

    private PrepareTimeout() {}

    /** T10 RED 骨架。 */
    public static int limitTicks() { return LIMIT_TICKS; }

    /** T10 RED 骨架。 */
    public static boolean expired(long since, long now) { return expired(since, now, limitTicks()); }

    /** T10 RED 骨架。 */
    public static boolean expired(long since, long now, long limit) { return false; }

    /** {@code now} 是不是等待提示的時點：同一段 PREPARE 內、段開始後滿 200 起每 200 個 tick（以段開始為基準，不以上一則為基準）。 */
    public static boolean waitPromptDue(long since, long now) {
        long elapsed = now - since;
        return since >= 0 && elapsed >= WAIT_PROMPT_TICKS && elapsed % WAIT_PROMPT_TICKS == 0;
    }

    /**
     * 這個 tick 要不要送等待提示：是時點，而且 PREPARE 擁有出發艙的門（spec 2.5：提交 PASSAGE_READY 被拒的退避等不擁有門的期間不送）。時點落在不擁有門的期間就跳過那一則、
     * 不補送；之後從下一個時點照常送。
     */
    public static boolean waitPrompt(long since, long now, boolean ownsDoor) {
        return ownsDoor && waitPromptDue(since, now);
    }
}
