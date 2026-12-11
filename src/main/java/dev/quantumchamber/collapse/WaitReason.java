package dev.quantumchamber.collapse;

import dev.quantumchamber.chamber.M9Feedback;

/** M9 T9 RED 骨架：等待產生點與類別（GREEN 時補上對照）。 */
public enum WaitReason {
    LEDGER_UNCONFIRMED, CONTROLLER_CHUNK_NOT_FULL, ENTITY_STORAGE_NOT_LOADED, CHECKPOINT_NOT_READY, WRITER_NOT_LOADED, WRITER_BLOCKED_BY_PLAYER, INVARIANT_UNSTABLE,
    READY_PRELOAD_NOT_FULL, READY_AUTHORITY_UNCONFIRMED, EXISTING_REVALIDATION, DISCOVERY_UNCONFIRMED, PRELOAD_NOT_FULL, STATION_AUTHORITY;

    public Category category() { throw new UnsupportedOperationException("M9 T9 RED"); }

    public enum Category {
        LOADING, OCCUPIED, CONFIRMING, UNSTABLE, ROOT;

        public M9Feedback.Message message() { throw new UnsupportedOperationException("M9 T9 RED"); }
    }
}
