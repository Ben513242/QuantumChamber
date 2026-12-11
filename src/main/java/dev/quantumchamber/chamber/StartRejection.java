package dev.quantumchamber.chamber;

/**
 * M9 出發被拒的提示類別（spec 3.2、[D-7]）。session manager 在 {@code start}／{@code startHome} 回 REJECTED 的同一步記下其中一類（{@link StartRejectionHandoff}），
 * 協調器讀到之後依 {@link StartRejectionNotices} 的規則送給艙內參與者。spec 3.2 的「其餘」拒絕點（暫占、預覽不符、latch、即時電位、端點未核實等同一 tick 的競態）不記，
 * 也就不提示。
 */
public enum StartRejection {
    /** 艙內有參與者仍被另一座艙的旅程佔用（{@code participantsAvailable}）。 */
    PARTICIPANT_BUSY(M9Feedback.Message.START_REJECTED_PARTICIPANT_BUSY),
    /** 平台或存檔所在的磁碟不支援原生玩家 checkpoint（{@code checkpointCapable}）。 */
    PLATFORM_UNSUPPORTED(M9Feedback.Message.START_REJECTED_PLATFORM_UNSUPPORTED),
    /** 凍結候選 context 失敗（{@code /reload}、discovery／entropy 讀不到、legacy 列待清理）。 */
    DATA_UNAVAILABLE(M9Feedback.Message.START_REJECTED_DATA_UNAVAILABLE),
    /** 走廊容量（{@code reserveInitial}／{@code reserveHomeInitial} 被拒）。 */
    CORRIDOR_FULL(M9Feedback.Message.START_REJECTED_CORRIDOR_FULL),
    /** journal 不健康，或初始 ARMING 沒能 checked 落盤而放棄（沒有殘留）。 */
    JOURNAL_UNAVAILABLE(M9Feedback.Message.START_REJECTED_JOURNAL_UNAVAILABLE);

    private final M9Feedback.Message message;

    StartRejection(M9Feedback.Message message) { this.message = message; }

    /** 這一類的提示（spec 第 10 節）。 */
    public M9Feedback.Message message() { return message; }

    /** 這一類的 translatable key。 */
    public String key() { return message.key(); }
}
