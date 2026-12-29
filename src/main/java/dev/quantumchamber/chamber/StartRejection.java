package dev.quantumchamber.chamber;

/**
 * M9 出發被拒的提示類別（spec 3.2、[D-7]）。session manager 在 {@code start}／{@code startHome} 回 REJECTED 的同一步記下其中一類（{@link StartRejectionHandoff}），
 * 協調器讀到之後依 {@link StartRejectionNotices} 的規則送給艙內參與者。spec 3.2 的「其餘」拒絕點（暫占、預覽不符、latch、即時電位、端點未核實等同一 tick 的競態）不記，
 * 也就不提示。
 * <p>投影艙電路 spec 4.3、[D-13]：從投影艙出發時檢查原艙 A 的同步原因（檢查中、沒電、停用、結構不完整、身分不符，以及防禦用的已拆除）也是這裡的類別，走同一條管道。
 * 它們沿用 M7、M8 的字句或新增 {@code message.quantumchamber.depart.*}，不是 {@code m9.} 開頭，所以每一類帶完整的 translatable key。
 */
public enum StartRejection {
    /** 艙內有參與者仍被另一座艙的旅程佔用（{@code participantsAvailable}）。 */
    PARTICIPANT_BUSY(M9Feedback.Message.START_REJECTED_PARTICIPANT_BUSY.key()),
    /** 艙內有參與者正在騎乘（1.3.3 S6）：入場不會帶著坐騎，騎乘者下一個 tick 就被坐騎拉回、整組返還，所以不出發。 */
    PARTICIPANT_RIDING(M9Feedback.Message.START_REJECTED_PARTICIPANT_RIDING.key()),
    /** 1.8.1 S1：艙內超過 {@link ChamberOccupantService#MAX_CREW} 人。 */
    CREW_TOO_LARGE(M9Feedback.Message.START_REJECTED_CREW_TOO_LARGE.key()),
    /** 平台或存檔所在的磁碟不支援原生玩家 checkpoint（{@code checkpointCapable}）。 */
    PLATFORM_UNSUPPORTED(M9Feedback.Message.START_REJECTED_PLATFORM_UNSUPPORTED.key()),
    /** 1.7.0：別的模組換掉了區塊的存檔元件（{@code ChunkStorageSupport}），旅程收不了尾；改設定並重開之前不會變好。 */
    STORAGE_REPLACED(M9Feedback.Message.START_REJECTED_STORAGE_REPLACED.key()),
    /** 1.8.1 S2：原艙在地獄或終界（{@code SourceWorldSupport.wrongDimension}）；走廊裡的門一扇都打不開，所以出發前就擋。 */
    DIMENSION_UNSUPPORTED(M9Feedback.Message.START_REJECTED_DIMENSION_UNSUPPORTED.key()),
    /** 1.8.0 S2：來源世界認不出地形種類、也還沒達到宇宙上限（{@code SourceWorldSupport}），走廊裡會開不出新的宇宙。只有從原艙出發才擋。 */
    WORLD_UNSUPPORTED(M9Feedback.Message.START_REJECTED_WORLD_UNSUPPORTED.key()),
    /** 凍結候選 context 失敗（{@code /reload}、discovery／entropy 讀不到、legacy 列待清理）。 */
    DATA_UNAVAILABLE(M9Feedback.Message.START_REJECTED_DATA_UNAVAILABLE.key()),
    /** 走廊容量（{@code reserveInitial}／{@code reserveHomeInitial} 被拒）：等別隊離開就會有空間，之後自動出發。 */
    CORRIDOR_FULL(M9Feedback.Message.START_REJECTED_CORRIDOR_FULL.key()),
    /** 1.4.0 W1：世界邊界小到連空的走廊都放不下（{@code CorridorSpaceFull.fitsWhenEmpty} 為假）；等別隊離開也沒有用，要管理員放大邊界。 */
    BORDER_TOO_SMALL(M9Feedback.Message.START_REJECTED_BORDER_TOO_SMALL.key()),
    /** 1.9.0 F4：走廊因為別的原因開不起來；會自動重試，但等別隊離開沒有用，原因在 log。 */
    CORRIDOR_UNAVAILABLE(M9Feedback.Message.START_REJECTED_CORRIDOR_UNAVAILABLE.key()),
    /** journal 不健康，或初始 ARMING 沒能 checked 落盤而放棄（沒有殘留）。 */
    JOURNAL_UNAVAILABLE(M9Feedback.Message.START_REJECTED_JOURNAL_UNAVAILABLE.key()),
    /** 1.4.0 W4：journal 確定要重開伺服器才會恢復（{@code SessionRecoveryState.restartRequired}）；代替 {@link #JOURNAL_UNAVAILABLE} 的「請稍後再試」。 */
    JOURNAL_STOPPED(M7HomeFeedback.key(M7HomeFeedback.Reason.JOURNAL_STOPPED)),
    /** 從投影艙出發：A 沒載入，開始等它載入（「正在檢查原艙…」，只在開段的那一次）。 */
    ROOT_CHECKING("message.quantumchamber.m7.checking_root"),
    /** 從投影艙出發：A 沒有供電（RootStatus.LOW）。 */
    ROOT_UNPOWERED("message.quantumchamber.depart.root_unpowered"),
    /** 從投影艙出發：A 已停用（RootStatus.DISABLED）。 */
    ROOT_DISABLED("message.quantumchamber.depart.root_disabled"),
    /** 從投影艙出發：A 結構不完整（RootStatus.INVALID_STRUCTURE）。 */
    ROOT_INVALID("message.quantumchamber.depart.root_invalid"),
    /** 從投影艙出發：A 的身分不符（RootStatus.IDENTITY_MISMATCH）。 */
    ROOT_UNVERIFIED("message.quantumchamber.m7.entry_unverified"),
    /** 從投影艙出發：A 已拆除（RootStatus.DESTROYED）。防禦：Dead Chamber 在當站權威那一步就先擋下，推論不可達。 */
    ROOT_DESTROYED("message.quantumchamber.m8.dead_chamber");

    /**
     * 走廊預留被拒時的類別：等別隊離開就有空間的是 {@link #CORRIDOR_FULL}，走廊完全沒有別人也放不下的是 {@link #BORDER_TOO_SMALL}（1.4.0 W1）。
     * 不是空間不夠的例外是 {@link #CORRIDOR_UNAVAILABLE}（1.9.0 F4），呼叫端另外把原因記進 log。
     */
    public static StartRejection corridorRefusal(RuntimeException refused) {
        if (!(refused instanceof dev.quantumchamber.corridor.CorridorSpaceFull full)) return CORRIDOR_UNAVAILABLE;
        return full.fitsWhenEmpty() ? CORRIDOR_FULL : BORDER_TOO_SMALL;
    }

    private final String key;

    StartRejection(String key) { this.key = key; }

    /** 這一類的 translatable key。 */
    public String key() { return key; }
}
