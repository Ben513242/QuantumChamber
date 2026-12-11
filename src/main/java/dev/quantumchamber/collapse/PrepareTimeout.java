package dev.quantumchamber.collapse;

/**
 * M9（spec 第 2 節）：準備的計時純函式：等待提示的時點（spec 2.5、[D-6]，T9）與 5 分鐘上限（spec 2.2、[D-1]，T10）。時間一律是 server tick
 * （{@code server.getTicks()}），{@code since} 是這一段 PREPARE 開始的 tick，不在 PREPARE 時是負數。
 */
public final class PrepareTimeout {
    /** 等待提示的間隔：段開始滿 200 ticks（約 10 秒）送第一則，之後每 200 ticks（spec 2.5）。 */
    public static final int WAIT_PROMPT_TICKS = 200;
    /**
     * 準備的上限：同一段 PREPARE 滿 6000 server ticks（正常 20 TPS 約 5 分鐘）仍未提交 PASSAGE_READY 就逾時（spec 2.2）。不提供設定項、不讀系統屬性；GameTest 以 testmod 的接點
     * 縮短 {@link #limitTicks()} 的回傳值（plan [P-4]），production 的常數由 JUnit 守。只適用舊列與一般門列（HOME 列沒有上限，[Q24]）。
     */
    public static final int LIMIT_TICKS = 6000;

    private PrepareTimeout() {}

    /** 目前的上限（production 恆為 {@link #LIMIT_TICKS}）。逾時的判斷一律經這裡讀上限，testmod 的接點只改這一個方法。 */
    public static int limitTicks() { return LIMIT_TICKS; }

    /** 同一段 PREPARE 在 {@code now} 是否已逾時（上限 {@link #limitTicks()}）：見 {@link #expired(long, long, long)}。 */
    public static boolean expired(long since, long now) { return expired(since, now, limitTicks()); }

    /** 同一段 PREPARE 內，第一個滿足 {@code now − since ≥ limit} 的 tick 起就是逾時；不在 PREPARE（{@code since < 0}）時不逾時（spec 2.2）。 */
    public static boolean expired(long since, long now, long limit) {
        return since >= 0 && now - since >= limit;
    }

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
