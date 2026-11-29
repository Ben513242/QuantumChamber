package dev.quantumchamber.universe;

import dev.quantumchamber.universe.UniverseTransferResult.NativeOutcome;
import dev.quantumchamber.universe.UniverseTransferResult.RollbackOutcome;
import java.util.Objects;

/**
 * canonical 原艙傳送（{@link UniverseTransferService#moveToHome}）的窄 typed 結果（spec §8 :216–218；T6 設計稿 6.1）。證據不變式沿
 * {@link UniverseTransferResult}，只有成功值換成 canonical target 身分：MOVED 帶 {@link CanonicalHomeTarget.Identity}，沒有 catalog receipt，不捏造 A 的 UniverseId。
 * <ul>
 * <li>{@link Outcome#REJECTED_BEFORE_MOVE}：沒有 native move，也沒有 rollback；只有 off-thread 拒絕可以沒有 source／觀測，非有限來源的拒絕保留 raw 觀測，其餘都有完整的
 *     source 與觀測。</li>
 * <li>{@link Outcome#MOVED}：原生回報成功、沒有 rollback；來源是 target 記的 exact Entry，實際觀測逐欄核回 canonical 落點（{@link CanonicalHomeTarget#destination}）。</li>
 * <li>{@link Outcome#FAILED_ROLLED_BACK}：有移動嘗試，回滾原生成功，而且實際觀測核回 source（不能拿預期 pose 補成成功）。</li>
 * <li>{@link Outcome#FAILED_RECOVERY_REQUIRED}：有移動嘗試，回滾失敗或不可能；保留移動與回滾的實際觀測。</li>
 * </ul>
 */
public record HomeTransferResult(Outcome outcome, UniverseTransferAuthority.Decision decision,
        UniverseTransferPoint source, UniverseTransferResult.MoveEvidence move, UniverseTransferResult.RollbackEvidence rollback,
        CanonicalHomeTarget.Identity target, String detail) {
    public HomeTransferResult {
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(move, "move");
        Objects.requireNonNull(rollback, "rollback");
        Objects.requireNonNull(detail, "detail");
        if ((outcome == Outcome.MOVED) != (target != null)) {
            throw new IllegalArgumentException("只有 MOVED 必須且可以持有 canonical target 身分");
        }
        boolean attempted = move.outcome() != NativeOutcome.NOT_ATTEMPTED;
        boolean noRollback = rollback.outcome() == RollbackOutcome.NOT_ATTEMPTED;
        boolean beforeObservation = outcome == Outcome.REJECTED_BEFORE_MOVE
                && decision == UniverseTransferAuthority.Decision.REJECT_SERVER_THREAD
                && source == null && move.actual() == null && rollback.actual() == null;
        boolean nonFiniteSource = outcome == Outcome.REJECTED_BEFORE_MOVE
                && decision == UniverseTransferAuthority.Decision.REJECT_SOURCE_NON_FINITE
                && source == null && move.actual() != null && !move.actual().finitePose()
                && move.actual().equals(rollback.actual());
        boolean fullEvidence = source != null && move.actual() != null && rollback.actual() != null;
        if ((!beforeObservation && !nonFiniteSource && !fullEvidence)
                || (decision == UniverseTransferAuthority.Decision.REJECT_SERVER_THREAD && !beforeObservation)
                || (decision == UniverseTransferAuthority.Decision.REJECT_SOURCE_NON_FINITE && !nonFiniteSource)) {
            throw new IllegalArgumentException("只有前置拒絕可以缺少 source 或觀測，且必須符合明確原因");
        }
        boolean valid = switch (outcome) {
            case REJECTED_BEFORE_MOVE -> !attempted && noRollback && decision != UniverseTransferAuthority.Decision.ALLOW;
            case MOVED -> move.outcome() == NativeOutcome.REPORTED_SUCCESS && noRollback
                    && decision == UniverseTransferAuthority.Decision.ALLOW
                    && source.worldKey().equals(target.entryWorldKey())
                    && move.actual().matches(CanonicalHomeTarget.destination(source));
            case FAILED_ROLLED_BACK -> attempted && rollback.outcome() == RollbackOutcome.SUCCEEDED
                    && rollback.nativeOutcome() == NativeOutcome.REPORTED_SUCCESS
                    && rollback.actual().matches(source);
            case FAILED_RECOVERY_REQUIRED -> attempted && !noRollback && rollback.outcome() != RollbackOutcome.SUCCEEDED;
        };
        if (!valid) throw new IllegalArgumentException("結果與移動／回滾證據不一致");
    }

    /** HOME outcome 恰為這四種（spec §8 :217）；沒有 RETURNED。 */
    public enum Outcome { REJECTED_BEFORE_MOVE, MOVED, FAILED_ROLLED_BACK, FAILED_RECOVERY_REQUIRED }

    /**
     * 共用 helper 回的非成功結果（前置拒絕、回滾成功或需要復原）逐欄轉成 HOME 結果，沿用同一份移動／回滾證據。成功值不能轉：catalog 的 MOVED 帶 receipt，
     * RETURNED 不是 HOME outcome；HOME 的 MOVED 只由 {@link UniverseTransferService#moveToHome} 以 canonical target 身分建立。
     */
    static HomeTransferResult of(UniverseTransferResult result) {
        Objects.requireNonNull(result, "result");
        var outcome = switch (result.outcome()) {
            case REJECTED_BEFORE_MOVE -> Outcome.REJECTED_BEFORE_MOVE;
            case FAILED_ROLLED_BACK -> Outcome.FAILED_ROLLED_BACK;
            case FAILED_RECOVERY_REQUIRED -> Outcome.FAILED_RECOVERY_REQUIRED;
            case MOVED, RETURNED -> throw new IllegalArgumentException("成功的 catalog／返還結果不能轉成 HOME 結果：" + result.outcome());
        };
        return new HomeTransferResult(outcome, result.decision(), result.source(), result.move(), result.rollback(), null, result.detail());
    }

    /** 只有 REJECT_SERVER_THREAD 的 pre-observation rejection 回傳 null。 */
    public UniverseTransferResult.Observation actual() { return rollback.actual(); }
}
