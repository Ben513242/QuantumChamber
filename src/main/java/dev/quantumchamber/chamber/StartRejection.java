package dev.quantumchamber.chamber;

/** M9 T8 RED 骨架：出發被拒的提示類別（spec 3.2）。GREEN 補上 key 與 M9Feedback 的對照。 */
public enum StartRejection {
    PARTICIPANT_BUSY, PLATFORM_UNSUPPORTED, DATA_UNAVAILABLE, CORRIDOR_FULL, JOURNAL_UNAVAILABLE;

    public M9Feedback.Message message() { throw new UnsupportedOperationException("M9 T8 RED 骨架"); }

    public String key() { throw new UnsupportedOperationException("M9 T8 RED 骨架"); }
}
