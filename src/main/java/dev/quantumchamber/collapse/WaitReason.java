package dev.quantumchamber.collapse;

import dev.quantumchamber.chamber.M9Feedback;
import java.util.Objects;

/**
 * M9 T9（spec 2.5、[D-6]、V08）：準備時每個等待產生點一個常數，附它的等待類別（純對照表）。產生點把它帶在 {@code DestinationPreparer.Step.Waiting}／
 * {@code Readiness.Waiting} 上（舊的字串照舊給 600 ticks 的 WARN），呼叫端的預載分支與一般門列的當站權威技術等待由呼叫端直接給。類別決定等待提示的 key
 * （{@link Category#message}）；HOME 列的兩類由 {@link HomeWait#classify} 決定，不經這裡的產生點。接管的兩個產生點（TAKEOVER、CONFIRMING）由 T12 加（{@code ProjectionTakeover}）。
 */
public enum WaitReason {
    /** {@code DestinationPreparer.project}：projection ledger 有尚未確認的寫入。 */
    LEDGER_UNCONFIRMED(Category.CONFIRMING),
    /** {@code project}：投影 Controller 位置的 chunk 不是 FULL。 */
    CONTROLLER_CHUNK_NOT_FULL(Category.LOADING),
    /** {@code project}：目的世界的 entity storage 尚未完整載入（投影第一次出現之前）。 */
    ENTITY_STORAGE_NOT_LOADED(Category.LOADING),
    /** {@code project}：目的 chunks 的原生存檔 checkpoint 未就緒。 */
    CHECKPOINT_NOT_READY(Category.LOADING),
    /** {@code project}：寫入器回 {@code NOT_LOADED}（投影 volume 的 chunk 不是都 FULL）。 */
    WRITER_NOT_LOADED(Category.LOADING),
    /** {@code project}：寫入器回 {@code BLOCKED_BY_PLAYER}（重做與修復時有人站在要寫的格上）。 */
    WRITER_BLOCKED_BY_PLAYER(Category.OCCUPIED),
    /** {@code project}：投影的不變量 cell 在第一次寫入之後一直被改動。 */
    INVARIANT_UNSTABLE(Category.UNSTABLE),
    /** {@code DestinationPreparer.readiness}：預載的 chunk 不是都 FULL。 */
    READY_PRELOAD_NOT_FULL(Category.LOADING),
    /** {@code readiness}：PASSAGE_READY 之前的相關權威有尚未確認的寫入。 */
    READY_AUTHORITY_UNCONFIRMED(Category.CONFIRMING),
    /** {@code readiness}：EXISTING 的重驗回 WAIT。 */
    EXISTING_REVALIDATION(Category.CONFIRMING),
    /** {@code readiness}：discovery 有尚未確認的寫入。 */
    DISCOVERY_UNCONFIRMED(Category.CONFIRMING),
    /** 呼叫端（{@code CollapseService.prepareUniverse}、{@code HomePassage.destination}）的預載分支：預載還沒全部 FULL。 */
    PRELOAD_NOT_FULL(Category.LOADING),
    /** 一般門列的當站權威技術等待（{@code HomePassage.prepareStep} 的 WAIT）。 */
    STATION_AUTHORITY(Category.CONFIRMING),
    /** M9 T12 {@code project} 的接管判定（{@code ProjectionTakeover}）：舊艙已拆除，但還有永久封存以外的列、runtime、暫占或走廊 reservation（spec 4.2「要等（TAKEOVER）」）。 */
    TAKEOVER_OLD_TRIP(Category.TAKEOVER),
    /** M9 T12 接管判定：chamber registry 或 journal 讀不到，或舊艙有未確認的寫入（spec 4.2「要等（CONFIRMING）」）。 */
    TAKEOVER_UNCONFIRMED(Category.CONFIRMING);

    private final Category category;

    WaitReason(Category category) { this.category = Objects.requireNonNull(category, "category"); }

    /** 這個產生點的等待類別（spec 2.5 的表）。 */
    public Category category() { return category; }

    /** 等待類別（spec 2.5）與它的提示（spec 第 10 節）。{@link #ROOT} 只用在 HOME 列。 */
    public enum Category {
        LOADING(M9Feedback.Message.PREPARE_WAIT_LOADING),
        OCCUPIED(M9Feedback.Message.PREPARE_WAIT_OCCUPIED),
        CONFIRMING(M9Feedback.Message.PREPARE_WAIT_CONFIRMING),
        UNSTABLE(M9Feedback.Message.PREPARE_WAIT_UNSTABLE),
        /** M9 T12：接管要等舊艙的旅程結束（舊列與一般門列）。 */
        TAKEOVER(M9Feedback.Message.PREPARE_WAIT_TAKEOVER),
        ROOT(M9Feedback.Message.HOME_WAIT_ROOT);

        private final M9Feedback.Message message;

        Category(M9Feedback.Message message) { this.message = message; }

        /** 這一類的等待提示。 */
        public M9Feedback.Message message() { return message; }
    }
}
