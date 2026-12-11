package dev.quantumchamber.collapse;

import dev.quantumchamber.persistence.SessionRecoveryState.TerminalResult;

/** T10 RED 骨架（GREEN 實作舊列的準備逾時）。 */
final class LegacyPrepareTimeout {
    enum Next { ENDED, ADVANCE, HALT }

    static Next afterTerminate(TerminalResult.Status status) { throw new UnsupportedOperationException("T10 RED 骨架"); }

    static boolean attemptCancel(long since, long now, long limit, CollapseBackoff cancel) { return false; }
}
