package dev.quantumchamber.universe;

/** T6-1 RED stub：只有型別形狀，沒有證據不變式（GREEN 補上）。 */
public record HomeTransferResult(Outcome outcome, UniverseTransferAuthority.Decision decision,
        UniverseTransferPoint source, UniverseTransferResult.MoveEvidence move, UniverseTransferResult.RollbackEvidence rollback,
        CanonicalHomeTarget.Identity target, String detail) {
    public enum Outcome { REJECTED_BEFORE_MOVE, MOVED, FAILED_ROLLED_BACK, FAILED_RECOVERY_REQUIRED }

    /** T6-1 RED stub。 */
    static HomeTransferResult of(UniverseTransferResult result) {
        throw new UnsupportedOperationException("T6-1 RED stub");
    }

    public UniverseTransferResult.Observation actual() { return rollback.actual(); }
}
