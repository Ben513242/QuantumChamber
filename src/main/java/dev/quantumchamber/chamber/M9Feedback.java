package dev.quantumchamber.chamber;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M9 的 actionbar 提示（spec 第 10 節、plan [P-6]）：key 一律是 {@value #PREFIX} 開頭的 translatable，不帶參數、UUID 或 schema（兩份 locale 同 key，JUnit
 * {@code M9LangTest} 與 {@code M7HomeFeedbackTest} 核）。送出集中在 {@link #actionbar}：玩家是 null 或送出丟出時不做事（只記 DEBUG），提示不影響流程（比照
 * {@code M7HomeFeedback.actionbar}）。{@code M7HomeFeedback} 與它的 key 不動。
 * <p>T6 先有放置與生存挖掘被拒的三則（spec 6.1.7、[D-37]、[D-40]、[D-44]）；T8 加出發被拒的五則（spec 3.2，經 {@link StartRejection}）；T9 加準備的等待提示五則
 * （spec 2.5，經 {@code WaitReason.Category}）；T10 加準備逾時的一則（spec 2.3）；T12 加接管的等待提示（spec 2.5 的 TAKEOVER）。1.3.3 S11 加選門之後等待的四則
 * （{@code TripWaitNotices}）。
 */
public final class M9Feedback {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** M9 提示的 key 前首碼。 */
    public static final String PREFIX = "message.quantumchamber.m9.";

    private M9Feedback() {}

    /** M9 的提示（spec 第 10 節的 key）。 */
    public enum Message {
        /** 平行宇宙或走廊裡放合金、艙門、控制器（[D-37]）。 */
        PLACE_REFUSED("place_refused"),
        /** 原版維度裡開始挖、或挖完（閘門 3 照字面，任何維度）合金、艙門、控制器而定義不成立（spec 6.1.7 閘門 2、3，[D-40]）。 */
        MINE_REFUSED("mine_refused"),
        /** 平行宇宙或走廊裡開始挖合金、艙門、控制器（spec 6.1.7 閘門 2，[D-44]）。 */
        MINE_REFUSED_PROJECTION("mine_refused_projection"),
        /** 出發被拒：參與者還在另一趟旅程中（spec 3.2）。 */
        START_REJECTED_PARTICIPANT_BUSY("start_rejected.participant_busy"),
        /** 出發被拒：有參與者正在騎乘（1.3.3 S6）。 */
        START_REJECTED_PARTICIPANT_RIDING("start_rejected.participant_riding"),
        /** 出發被拒：艙內人數超過上限（1.8.1 S1）。 */
        START_REJECTED_CREW_TOO_LARGE("start_rejected.crew_too_large"),
        /** 出發被拒：平台或磁碟不支援（spec 3.2）。 */
        START_REJECTED_PLATFORM_UNSUPPORTED("start_rejected.platform_unsupported"),
        /** 出發被拒：別的模組換掉了存檔元件（1.7.0）。 */
        START_REJECTED_STORAGE_REPLACED("start_rejected.storage_replaced"),
        /** 出發被拒：原艙在地獄或終界（1.8.1 S2）。 */
        START_REJECTED_DIMENSION_UNSUPPORTED("start_rejected.dimension_unsupported"),
        /** 出發被拒：這個世界的地形開不出新的宇宙（1.8.0 S2）。 */
        START_REJECTED_WORLD_UNSUPPORTED("start_rejected.world_unsupported"),
        /** 出發被拒：旅行資料暫時讀不到（spec 3.2）。 */
        START_REJECTED_DATA_UNAVAILABLE("start_rejected.data_unavailable"),
        /** 出發被拒：走廊容量已滿（spec 3.2）。 */
        START_REJECTED_CORRIDOR_FULL("start_rejected.corridor_full"),
        /** 出發被拒：世界邊界太小，放不下走廊（1.4.0 W1）。 */
        START_REJECTED_BORDER_TOO_SMALL("start_rejected.border_too_small"),
        /** 1.9.0 F4：走廊開不起來，但不是客滿也不是邊界太小。 */
        START_REJECTED_CORRIDOR_UNAVAILABLE("start_rejected.corridor_unavailable"),
        /** 出發被拒：旅程紀錄寫不進去（spec 3.2）。 */
        START_REJECTED_JOURNAL_UNAVAILABLE("start_rejected.journal_unavailable"),
        /** 準備的等待：載入（spec 2.5 的 LOADING）。 */
        PREPARE_WAIT_LOADING("prepare_wait.loading"),
        /** 準備的等待：目的地的艙位有人（OCCUPIED）。 */
        PREPARE_WAIT_OCCUPIED("prepare_wait.occupied"),
        /** 準備的等待：確認旅行資料（CONFIRMING；舊列、一般門列、HOME 列）。 */
        PREPARE_WAIT_CONFIRMING("prepare_wait.confirming"),
        /** 準備的等待：目的地的艙體一直被改動（UNSTABLE）。 */
        PREPARE_WAIT_UNSTABLE("prepare_wait.unstable"),
        /** 準備的等待：目的地的舊艙體還有旅程在進行（TAKEOVER，M9 T12；舊列、一般門列）。 */
        PREPARE_WAIT_TAKEOVER("prepare_wait.takeover"),
        /** HOME 列的等待：確認原艙能不能回（ROOT）。 */
        HOME_WAIT_ROOT("home_wait.root"),
        /** 準備逾時，這一趟已取消（spec 2.3；舊列：在線參與者，一般門列：未跨越的在線參與者）。 */
        PREPARE_TIMED_OUT("prepare_timed_out"),
        /** 1.3.3 S11：選門之後的等待，出發艙沒有供電。 */
        TRIP_WAIT_UNPOWERED("trip_wait.unpowered"),
        /** 1.3.3 S11：選門之後的等待，出發艙被停用。 */
        TRIP_WAIT_DISABLED("trip_wait.disabled"),
        /** 1.3.3 S11：選門之後的等待，出發艙的結構不完整。 */
        TRIP_WAIT_STRUCTURE("trip_wait.structure"),
        /** 1.3.3 S11：選門之後的等待，條件已恢復、即將自動繼續。 */
        TRIP_WAIT_RESUMING("trip_wait.resuming"),
        /** 1.4.0 W1：換頁配不到走廊空間，留在原本的走廊等待。 */
        CORRIDOR_WAIT_SPACE("corridor_wait.space");

        private final String key;

        Message(String suffix) { this.key = PREFIX + suffix; }

        /** 這則提示的 translatable key。 */
        public String key() { return key; }
    }

    /** 對 {@code player} 送一則 actionbar。玩家是 null 或送出丟出時不做事（只記 DEBUG）。 */
    public static void actionbar(PlayerEntity player, Message message) {
        if (player == null) return;
        try { player.sendMessage(Text.translatable(message.key()), true); }
        catch (RuntimeException failure) { LOGGER.debug("M9 提示沒有送出（{}）：{}", message, failure.toString()); }
    }
}
