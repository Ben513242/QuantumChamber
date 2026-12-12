package dev.quantumchamber.collapse;

import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.persistence.JournalSession;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** M9 T12 RED 骨架：接管判定（spec 4.2）。GREEN 之前恆為「可接管」，不接線。 */
public final class TakeoverJudgment {
    private TakeoverJudgment() {}

    /** 舊艙在 chamber registry 的紀錄。 */
    public enum Root { DEAD, REGISTERED, UNREADABLE }

    /** 舊艙在 journal 的旅程。 */
    public enum Trips { IDLE, ACTIVE, UNCONFIRMED, UNREADABLE }

    /** 一座舊艙（或同一位置全部舊艙）的判定。 */
    public enum Verdict {
        TAKE, WAIT_TAKEOVER, WAIT_CONFIRMING, CONFLICT;

        /** 要等時的等待產生點。 */
        public Optional<WaitReason> waitReason() { return Optional.empty(); }
    }

    static Verdict judge(Root root, Supplier<Trips> trips) { return Verdict.TAKE; }

    static Verdict combine(List<Verdict> verdicts) { return Verdict.TAKE; }

    public static Trips trips(UUID chamber, Map<UUID, JournalSession> current, Map<UUID, JournalSession> flushed, Map<UUID, JournalSession> pending,
            Set<UUID> quarantined, Predicate<UUID> rollForwardPending, boolean runtimeOrProvisional, Predicate<UUID> reserved) {
        return Trips.IDLE;
    }

    static Root root(Supplier<ChamberRegistryState> registry, UUID chamber) { return Root.DEAD; }
}
