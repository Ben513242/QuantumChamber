package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.quantumchamber.candidate.CandidateBytes;
import dev.quantumchamber.candidate.CandidateId;
import dev.quantumchamber.candidate.CandidateLedgerEntry;
import dev.quantumchamber.candidate.CandidatePolicySnapshot;
import dev.quantumchamber.candidate.CandidateSelection;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.collapse.HomeClosure.DoorPhase;
import dev.quantumchamber.collapse.HomeClosure.Facts;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.corridor.HomeDoorLayout;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.AllCrossed;
import dev.quantumchamber.persistence.HomeSessionRecord.Close;
import dev.quantumchamber.persistence.HomeSessionRecord.CloseReason;
import dev.quantumchamber.persistence.HomeSessionRecord.Destination;
import dev.quantumchamber.persistence.HomeSessionRecord.DoorGoal;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.HomeSessionRecord.Expired;
import dev.quantumchamber.persistence.HomeSessionRecord.Explore;
import dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.ParticipantClosed;
import dev.quantumchamber.persistence.HomeSessionRecord.Phase;
import dev.quantumchamber.persistence.HomeSessionRecord.RestartClosed;
import dev.quantumchamber.persistence.HomeSessionRecord.RootReason;
import dev.quantumchamber.persistence.HomeSessionRecord.RootStop;
import dev.quantumchamber.persistence.HomeSessionRecord.Seal;
import dev.quantumchamber.persistence.HomeSessionRecord.Selected;
import dev.quantumchamber.persistence.HomeSessionRecord.Unselected;
import dev.quantumchamber.persistence.SessionRecoveryRecord.Participant;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;

/**
 * M8 T9（M8 spec 5.5、5.6、D-5）：一般門列的結案決策。拿同一組時間與跨越者的 HOME 列對照：除了原艙停止，兩種列的結果要一樣。{@link #sourceRowNeverCloses} 的對照組是前往另一個
 * 宇宙的一般門列。
 */
class M7ExploreCloseDecisionTest {
    private static final UUID SID = new UUID(0x9A, 1), CHAMBER = new UUID(0x9A, 2), INSTANCE = new UUID(0x9A, 3), FIRST = new UUID(0x9A, 11), SECOND = new UUID(0x9A, 12);
    private static final UniverseId STATION = UniverseId.of(new UUID(0x9A, 21));
    private static final BlockPos POS = new BlockPos(7, 70, 9);
    private static final long SELECTED = 20, COMMITTED = 21, OPENED = 30, EXPIRES = OPENED + 1200;
    private static final QuantumCandidate ELSEWHERE = new QuantumCandidate.Existing(new CandidateId(bytes(5)), UniverseId.of(new UUID(0x9A, 22))),
            STAY = new QuantumCandidate.Source(new CandidateId(bytes(7)));

    @Test void generalReadyExpiryDecidesExpired() {
        for (var crossed : List.of(List.<UUID>of(), List.of(SECOND))) {
            decides(null, ready(crossed), homeReady(crossed), at(EXPIRES - 1));
            for (long now : new long[]{EXPIRES, EXPIRES + 500})
                decides(new Close(CloseReason.EXPIRED, now, DoorGoal.OPEN, new Expired(now)), ready(crossed), homeReady(crossed), at(now));
        }
    }

    @Test void generalReadyAllCrossedDecidesAllCrossed() {
        var partly = List.of(FIRST);
        var all = List.of(SECOND, FIRST);
        decides(null, ready(partly), homeReady(partly), at(40));
        // 全員跨越優先於開服收尾與到期。
        for (var facts : List.of(at(40), startup(40, false), at(EXPIRES)))
            decides(new Close(CloseReason.ALL_CROSSED, facts.now(), DoorGoal.OPEN, new AllCrossed()), ready(all), homeReady(all), facts);
    }

    /** 一般門旅程不受原艙影響：列不接受 StopReason，也不接受 ROOT_* 的結案；任何狀態與事實都只決定 5.5 的原因。HOME 列是對照。 */
    @Test void generalRowNeverRootStop() {
        for (var reason : RootReason.values()) {
            var close = new Close(CloseReason.valueOf(reason.name()), 40, DoorGoal.OPEN, new RootStop(reason, 35));
            assertEquals(Optional.of(close), HomeClosure.decide(home(SessionState.PASSAGE_READY, OPENED, List.of(), Optional.of(reason), Optional.empty()), at(40)), "HOME 列 " + reason);
            for (var state : List.of(SessionState.MEASURED, SessionState.COLLAPSING, SessionState.PASSAGE_READY, SessionState.SEALED)) {
                var seal = state == SessionState.SEALED ? Optional.of(ExploreSeal.AUTHORITY_UNREADABLE) : Optional.<ExploreSeal>empty();
                long opened = state == SessionState.PASSAGE_READY || state == SessionState.SEALED ? OPENED : -1;
                assertThrows(IllegalArgumentException.class, () -> general(ELSEWHERE, state, opened, List.of(), Optional.of(reason), seal), state + " 接受了 " + reason);
                var row = general(ELSEWHERE, state, opened, List.of(), Optional.empty(), seal);
                assertThrows(IllegalArgumentException.class, () -> row.withClose(close), state + " 以 " + reason + " 結案");
            }
        }
        var decided = EnumSet.noneOf(CloseReason.class);
        for (var row : generalRows()) for (var facts : everyFact()) HomeClosure.decide(row, facts).ifPresent(close -> decided.add(close.reason()));
        assertEquals(EnumSet.of(CloseReason.ALL_CROSSED, CloseReason.EXPIRED, CloseReason.RESTART_CLOSED), decided, "沒有事件時只有這三種");
    }

    /** 留在當站的列不開通道、不結案：沒有任何事實或參與者關門能讓它結案。對照組是同狀態、前往另一個宇宙的列。 */
    @Test void sourceRowNeverCloses() {
        var rows = new ArrayList<>(List.of(general(STAY, SessionState.MEASURED, -1, List.of(), Optional.empty(), Optional.empty()), collapsing(STAY)));
        for (var seal : List.of(ExploreSeal.ENTRY_AUTHORITY_INVALID, ExploreSeal.AUTHORITY_CORRUPT, ExploreSeal.AUTHORITY_UNREADABLE))
            rows.add(general(STAY, SessionState.SEALED, -1, List.of(), Optional.empty(), Optional.of(seal)));
        for (var row : rows) {
            var label = row.state() + " " + row.sealCause();
            for (var facts : everyFact()) assertEquals(Optional.empty(), HomeClosure.decide(row, facts), label + " " + facts);
            for (var phase : DoorPhase.values()) assertEquals(Optional.empty(), HomeClosure.participantClose(row, FIRST, phase, 40, 40), label + " " + phase);
        }
        var prepare = new Close(CloseReason.PARTICIPANT_CLOSED, 40, DoorGoal.CLOSE_IF_CLEAR_ELSE_OPEN, new ParticipantClosed(FIRST, Phase.PREPARE, 40));
        assertThrows(IllegalArgumentException.class, () -> collapsing(STAY).withClose(prepare));
        assertEquals(Optional.of(prepare), HomeClosure.participantClose(collapsing(ELSEWHERE), FIRST, DoorPhase.PREPARE, 40, 40), "前往另一個宇宙的列可以");
        assertEquals(Optional.empty(), HomeClosure.participantClose(collapsing(ELSEWHERE), new UUID(0x9A, 99), DoorPhase.PREPARE, 40, 40), "不是參與者");
    }

    /** 曾 READY 的 AUTHORITY_UNREADABLE 在開服集合內、而且當站已核對恢復時，以 RESTART_CLOSED 收尾，保留通道時間與跨越者。其他封存都不結案。 */
    @Test void generalUnreadableAfterReadyRestartCloses() {
        var crossed = List.of(FIRST);
        var sealed = general(ELSEWHERE, SessionState.SEALED, OPENED, crossed, Optional.empty(), Optional.of(ExploreSeal.AUTHORITY_UNREADABLE));
        var home = home(SessionState.SEALED, OPENED, crossed, Optional.empty(), Optional.of(Seal.AUTHORITY_UNREADABLE));
        decides(new Close(CloseReason.RESTART_CLOSED, 40, DoorGoal.OPEN, new RestartClosed(INSTANCE, 40)), sealed, home, startup(40, true));
        for (var facts : List.of(startup(40, false), at(40), at(EXPIRES), new Facts(40, Optional.empty(), true))) decides(null, sealed, home, facts);
        // 開服當下還是 READY 的，不必核對當站。
        decides(new Close(CloseReason.RESTART_CLOSED, 40, DoorGoal.OPEN, new RestartClosed(INSTANCE, 40)), ready(crossed), homeReady(crossed), startup(40, false));
        for (var seal : ExploreSeal.values()) {
            // TRANSFER_RECOVERY_REQUIRED 一定開過通道；開過通道的 AUTHORITY_UNREADABLE 在上面。
            for (long opened : new long[]{-1, OPENED}) {
                if (opened < 0 ? seal == ExploreSeal.TRANSFER_RECOVERY_REQUIRED : seal == ExploreSeal.AUTHORITY_UNREADABLE) continue;
                var row = general(ELSEWHERE, SessionState.SEALED, opened, List.of(), Optional.empty(), Optional.of(seal));
                for (var facts : everyFact()) assertEquals(Optional.empty(), HomeClosure.decide(row, facts), seal + " opened=" + opened + " " + facts);
                for (var phase : DoorPhase.values()) assertEquals(Optional.empty(), HomeClosure.participantClose(row, FIRST, phase, 40, 40), seal + " opened=" + opened + " " + phase);
            }
        }
    }

    // ---- 列與事實 ----

    private static Facts at(long now) { return new Facts(now, Optional.empty(), false); }
    private static Facts startup(long now, boolean recovered) { return new Facts(now, Optional.of(INSTANCE), recovered); }
    private static List<Facts> everyFact() {
        var facts = new ArrayList<Facts>();
        for (long now : new long[]{40, EXPIRES, EXPIRES + 500}) for (var instance : List.of(Optional.<UUID>empty(), Optional.of(INSTANCE)))
            for (boolean recovered : new boolean[]{false, true}) facts.add(new Facts(now, instance, recovered));
        return facts;
    }

    /** 一般門列與對照的 HOME 列都決定 {@code expected}（null 是不結案），而且結案通過列的正式驗證。 */
    private static void decides(Close expected, HomeSessionRecord general, HomeSessionRecord home, Facts facts) {
        assertEquals(Optional.ofNullable(expected), HomeClosure.decide(home, facts), () -> "HOME 列 " + home.state() + " " + facts);
        assertEquals(Optional.ofNullable(expected), HomeClosure.decide(general, facts), () -> "一般門列 " + general.state() + " " + facts);
        if (expected != null) assertEquals(expected, general.withClose(expected).home().closeIntent());
    }

    private static List<HomeSessionRecord> generalRows() {
        return List.of(general(ELSEWHERE, SessionState.MEASURED, -1, List.of(), Optional.empty(), Optional.empty()), collapsing(ELSEWHERE), ready(List.of()), ready(List.of(FIRST)),
                ready(List.of(FIRST, SECOND)), general(ELSEWHERE, SessionState.SEALED, OPENED, List.of(), Optional.empty(), Optional.of(ExploreSeal.AUTHORITY_UNREADABLE)));
    }
    private static HomeSessionRecord collapsing(QuantumCandidate candidate) { return general(candidate, SessionState.COLLAPSING, -1, List.of(), Optional.empty(), Optional.empty()); }
    private static HomeSessionRecord ready(List<UUID> crossed) { return general(ELSEWHERE, SessionState.PASSAGE_READY, OPENED, crossed, Optional.empty(), Optional.empty()); }
    private static HomeSessionRecord homeReady(List<UUID> crossed) { return home(SessionState.PASSAGE_READY, OPENED, crossed, Optional.empty(), Optional.empty()); }

    /** 已選 {@code candidate}、全員返還、無租約的一般門列；{@code opened} 是 -1 表示沒開過通道。 */
    private static HomeSessionRecord general(QuantumCandidate candidate, SessionState state, long opened, List<UUID> crossed, Optional<RootReason> stop, Optional<ExploreSeal> seal) {
        var context = new CandidatePolicySnapshot(Identifier.of("quantumchamber:m6_profiles_v1"), 3, 2, 5, 20, 75, 0, 4096, bytes(41), new SourceFamilyRef.Catalog(STATION, DimensionRole.OVERWORLD));
        var key = new DoorKey(SID, 2, DoorKey.DoorWallSide.NEGATIVE_LATERAL);
        var explore = new Explore(context, List.of(new CandidateLedgerEntry(key, candidate)), new CandidateSelection.Selected(key, candidate.candidateId(), SECOND, SELECTED, 1),
                state == SessionState.MEASURED ? new Destination.None() : Destination.of(candidate), seal);
        var recovery = seal.equals(Optional.of(ExploreSeal.TRANSFER_RECOVERY_REQUIRED)) ? List.of(SECOND) : List.<UUID>of();
        return row(state, new Home(new Unselected(), state == SessionState.MEASURED ? -1 : COMMITTED, opened, opened < 0 ? -1 : opened + 1200, crossed, recovery, stop, stop.isPresent() ? 35 : -1,
                new None(), Optional.empty()), Optional.of(explore));
    }

    /** 同一趟的 HOME 列（M7 列）。 */
    private static HomeSessionRecord home(SessionState state, long opened, List<UUID> crossed, Optional<RootReason> stop, Optional<Seal> seal) {
        return row(state, new Home(new Selected(HomeDoorLayout.key(SID), SECOND, SELECTED), COMMITTED, opened, opened < 0 ? -1 : opened + 1200, crossed, List.of(), stop, stop.isPresent() ? 35 : -1,
                new None(), seal), Optional.empty());
    }

    private static HomeSessionRecord row(SessionState state, Home home, Optional<Explore> explore) {
        var root = new ChamberOriginAuthority(CHAMBER, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, POS, Direction.NORTH, ChamberInstanceKind.ORIGIN);
        var entry = new EntryEndpoint(CHAMBER, STATION, Identifier.of("quantumchamber", "universe/" + STATION.value() + "/overworld"), DimensionRole.OVERWORLD, POS, Direction.NORTH,
                ChamberInstanceKind.PROJECTION);
        var people = List.of(FIRST, SECOND).stream().map(id -> new Participant(id, Vec3d.ZERO, Vec3d.ZERO, 0, 0, new NbtCompound(), true)).toList();
        return new HomeSessionRecord(SID, CHAMBER, root, entry, people, List.of(), state, home, explore);
    }

    private static CandidateBytes bytes(int seed) {
        byte[] result = new byte[32];
        for (int i = 0; i < result.length; i++) result[i] = (byte) (seed + i);
        return new CandidateBytes(result);
    }
}
