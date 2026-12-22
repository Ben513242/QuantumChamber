package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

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
import dev.quantumchamber.persistence.HomeSessionRecord.Close;
import dev.quantumchamber.persistence.HomeSessionRecord.CloseReason;
import dev.quantumchamber.persistence.HomeSessionRecord.Destination;
import dev.quantumchamber.persistence.HomeSessionRecord.DoorGoal;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.HomeSessionRecord.Explore;
import dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.ParticipantClosed;
import dev.quantumchamber.persistence.HomeSessionRecord.Phase;
import dev.quantumchamber.persistence.HomeSessionRecord.PrepareTimedOut;
import dev.quantumchamber.persistence.HomeSessionRecord.RootReason;
import dev.quantumchamber.persistence.HomeSessionRecord.Seal;
import dev.quantumchamber.persistence.HomeSessionRecord.Selected;
import dev.quantumchamber.persistence.HomeSessionRecord.Unselected;
import dev.quantumchamber.persistence.SessionRecoveryRecord.Participant;
import dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;

/**
 * M9 T11（M9 spec 2.3 一般門列、V02 的決策部分）：T4 檔 {@code HomeClosure} 的準備逾時純決策。
 * <ul>
 * <li>{@link HomeClosure#decide}（沒有事件）與 {@link HomeClosure#participantClose} 在任何列與事實下都不產生 {@code PREPARE_TIMEOUT}。</li>
 * <li>{@link HomeClosure#prepareTimeout} 只對合格的一般門列（RecordVersion 3、已選一般門、{@code Destination=UNIVERSE}、COLLAPSING、全員 Returned、lease 空、CloseIntent＝NONE）在
 *     {@code observedAt==now} 回 {@code Close(PREPARE_TIMEOUT, observedAt, OPEN, PrepareTimedOut(observedAt))}；HOME 列一律不回（[Q24]）。</li>
 * </ul>
 * 列的建法比照 {@code M7ExploreCloseDecisionTest}（同一組時間）。
 */
class M9GeneralTimeoutDecisionTest {
    private static final UUID SID = new UUID(0x9B, 1), CHAMBER = new UUID(0x9B, 2), INSTANCE = new UUID(0x9B, 3), FIRST = new UUID(0x9B, 11), SECOND = new UUID(0x9B, 12);
    private static final UniverseId STATION = UniverseId.of(new UUID(0x9B, 21));
    private static final BlockPos POS = new BlockPos(7, 70, 9);
    private static final long SELECTED = 20, COMMITTED = 21, OPENED = 30, EXPIRES = OPENED + 1200;
    private static final QuantumCandidate ELSEWHERE = new QuantumCandidate.Existing(new CandidateId(bytes(5)), UniverseId.of(new UUID(0x9B, 22))),
            STAY = new QuantumCandidate.Source(new CandidateId(bytes(7)));

    /** {@code decide}（任何事實）與 {@code participantClose}（任何階段）都不產生 PREPARE_TIMEOUT：一般門列、留在當站的列、HOME 列的各種狀態都一樣。 */
    @Test
    void decideNeverProducesPrepareTimeout() {
        var rows = new ArrayList<HomeSessionRecord>();
        rows.addAll(generalRows(ELSEWHERE));
        rows.add(general(STAY, SessionState.COLLAPSING, -1, List.of(), true, Optional.empty()));
        for (var state : List.of(SessionState.COLLAPSING, SessionState.PASSAGE_READY))
            rows.add(home(state, state == SessionState.PASSAGE_READY ? OPENED : -1, List.of(), Optional.empty(), Optional.empty()));
        rows.add(home(SessionState.PASSAGE_READY, OPENED, List.of(), Optional.of(RootReason.ROOT_DESTROYED), Optional.empty()));
        rows.add(home(SessionState.SEALED, OPENED, List.of(), Optional.empty(), Optional.of(Seal.AUTHORITY_UNREADABLE)));
        int decided = 0;
        for (var row : rows) {
            for (var facts : everyFact()) {
                var close = HomeClosure.decide(row, facts);
                if (close.isPresent()) decided++;
                assertNotEquals(Optional.of(CloseReason.PREPARE_TIMEOUT), close.map(Close::reason), () -> row.state() + " " + facts);
            }
            for (var phase : DoorPhase.values())
                for (long now : new long[]{40, EXPIRES})
                    assertNotEquals(Optional.of(CloseReason.PREPARE_TIMEOUT), HomeClosure.participantClose(row, FIRST, phase, now, now).map(Close::reason), () -> row.state() + " " + phase);
        }
        // 對照：這組列與事實確實讓 decide 結過案（不是全部都不結案才「沒有 PREPARE_TIMEOUT」）。
        assertNotEquals(0, decided, "fixture：decide 至少結過一次案");
    }

    /**
     * 合格的一般門列在 {@code observedAt==now} 回精確的 Close，而且通過列的正式驗證；{@code observedAt != now}、不是 COLLAPSING（MEASURED、PASSAGE_READY、SEALED）、留在當站（SOURCE）、
     * 還有人沒返還、已有 CLOSE、觀察時間早於提交時間時都不回。
     */
    @Test
    void prepareTimeoutOnlyForEligibleRowAtNow() {
        var row = general(ELSEWHERE, SessionState.COLLAPSING, -1, List.of(), true, Optional.empty());
        long now = 6021;
        var expected = new Close(CloseReason.PREPARE_TIMEOUT, now, DoorGoal.OPEN, new PrepareTimedOut(now));
        var participantClose = new Close(CloseReason.PARTICIPANT_CLOSED, now, DoorGoal.CLOSE_IF_CLEAR_ELSE_OPEN, new ParticipantClosed(FIRST, Phase.PREPARE, now));
        assertAll(
                () -> assertEquals(Optional.of(expected), HomeClosure.prepareTimeout(row, now, now), "合格列、observedAt==now"),
                () -> assertEquals(expected, row.withClose(expected).home().closeIntent(), "回傳的 Close 通過列的正式驗證"),
                () -> assertEquals(Optional.empty(), HomeClosure.prepareTimeout(row, now - 1, now), "observedAt 早於 now"),
                () -> assertEquals(Optional.empty(), HomeClosure.prepareTimeout(row, now + 1, now), "observedAt 晚於 now"),
                () -> assertEquals(Optional.empty(), HomeClosure.prepareTimeout(row, COMMITTED - 1, COMMITTED - 1), "觀察時間早於提交時間（世界時間被調回）"),
                () -> assertEquals(Optional.empty(), HomeClosure.prepareTimeout(general(ELSEWHERE, SessionState.MEASURED, -1, List.of(), true, Optional.empty()), now, now), "MEASURED"),
                () -> assertEquals(Optional.empty(), HomeClosure.prepareTimeout(general(ELSEWHERE, SessionState.PASSAGE_READY, OPENED, List.of(), true, Optional.empty()), now, now),
                        "PASSAGE_READY"),
                () -> assertEquals(Optional.empty(), HomeClosure.prepareTimeout(general(ELSEWHERE, SessionState.SEALED, -1, List.of(), true,
                        Optional.of(ExploreSeal.ALLOCATION_IO_FAILED)), now, now), "SEALED"),
                () -> assertEquals(Optional.empty(), HomeClosure.prepareTimeout(general(STAY, SessionState.COLLAPSING, -1, List.of(), true, Optional.empty()), now, now),
                        "留在當站（Destination=SOURCE）"),
                () -> assertEquals(Optional.empty(), HomeClosure.prepareTimeout(general(ELSEWHERE, SessionState.COLLAPSING, -1, List.of(), false, Optional.empty()), now, now),
                        "還有人沒返還（租約還在）"),
                () -> assertEquals(Optional.empty(), HomeClosure.prepareTimeout(row.withClose(participantClose), now, now), "已有 CLOSE（參與者先關門）"));
    }

    /** HOME 列（回原艙 A）在任何狀態與任何時間都不逾時（[Q24]）；即使一般門列在同一組時間會逾時。 */
    @Test
    void prepareTimeoutNeverForHomeRow() {
        var homes = List.of(home(SessionState.COLLAPSING, -1, List.of(), Optional.empty(), Optional.empty()),
                home(SessionState.PASSAGE_READY, OPENED, List.of(), Optional.empty(), Optional.empty()),
                home(SessionState.COLLAPSING, -1, List.of(), Optional.of(RootReason.ROOT_DISABLED), Optional.empty()),
                home(SessionState.SEALED, -1, List.of(), Optional.empty(), Optional.of(Seal.AUTHORITY_UNREADABLE)));
        for (var row : homes)
            for (long now : new long[]{COMMITTED, 6021, 600_000})
                assertEquals(Optional.empty(), HomeClosure.prepareTimeout(row, now, now), () -> "HOME 列 " + row.state() + " " + row.home().stopReason() + " now=" + now);
        var general = general(ELSEWHERE, SessionState.COLLAPSING, -1, List.of(), true, Optional.empty());
        assertEquals(CloseReason.PREPARE_TIMEOUT, HomeClosure.prepareTimeout(general, 6021, 6021).orElseThrow().reason(), "對照：同一組時間的一般門列會逾時");
    }

    /**
     * 1.3.3 S19：等待到期的決策（{@code waitTimeout}）和準備逾時（{@code prepareTimeout}）分開：等待到期接受 COLLAPSING、已清理、沒有 CLOSE 與 StopReason 的 HOME 列與一般門
     * UNIVERSE 列；準備逾時對 HOME 列照舊拒絕（上一案，M9 第 24 題）。其他狀態、已停止、已結案、觀察時間不是現在的都不回。
     */
    @Test
    void waitTimeoutAcceptsHomeRowsWhilePrepareTimeoutStillRefusesThem() {
        long now = 6021;
        var home = home(SessionState.COLLAPSING, -1, List.of(), Optional.empty(), Optional.empty());
        var close = HomeClosure.waitTimeout(home, now, now).orElseThrow();
        assertAll(
                () -> assertEquals(CloseReason.PREPARE_TIMEOUT, close.reason(), "沿用既有的結案原因，不新增"),
                () -> assertEquals(DoorGoal.OPEN, close.doorGoal()),
                () -> assertDoesNotThrow(() -> home.withClose(close), "回傳的 Close 通過正式矩陣"),
                () -> assertEquals(Optional.empty(), HomeClosure.prepareTimeout(home, now, now), "同一列的準備逾時照舊拒絕"),
                () -> assertEquals(Optional.empty(), HomeClosure.waitTimeout(home, now - 1, now), "觀察時間不是現在"),
                () -> assertEquals(Optional.empty(), HomeClosure.waitTimeout(home(SessionState.PASSAGE_READY, OPENED, List.of(), Optional.empty(), Optional.empty()), now, now),
                        "通道已開"),
                () -> assertEquals(Optional.empty(), HomeClosure.waitTimeout(home(SessionState.COLLAPSING, -1, List.of(), Optional.of(RootReason.ROOT_DISABLED), Optional.empty()),
                        now, now), "原艙已停止的列交原艙停止的結案"),
                () -> assertEquals(Optional.empty(), HomeClosure.waitTimeout(home(SessionState.SEALED, -1, List.of(), Optional.empty(), Optional.of(Seal.AUTHORITY_UNREADABLE)),
                        now, now), "封存的列"),
                () -> assertEquals(CloseReason.PREPARE_TIMEOUT, HomeClosure.waitTimeout(general(ELSEWHERE, SessionState.COLLAPSING, -1, List.of(), true, Optional.empty()), now, now)
                        .orElseThrow().reason(), "一般門 UNIVERSE 列也經同一個決策"),
                () -> assertEquals(Optional.empty(), HomeClosure.waitTimeout(general(ELSEWHERE, SessionState.COLLAPSING, -1, List.of(), false, Optional.empty()), now, now),
                        "還有人沒返還"));
    }

    // ---- 列與事實（比照 M7ExploreCloseDecisionTest） ----

    private static List<Facts> everyFact() {
        var facts = new ArrayList<Facts>();
        for (long now : new long[]{40, 6021, EXPIRES, EXPIRES + 500}) for (var instance : List.of(Optional.<UUID>empty(), Optional.of(INSTANCE)))
            for (boolean recovered : new boolean[]{false, true}) facts.add(new Facts(now, instance, recovered));
        return facts;
    }

    private static List<HomeSessionRecord> generalRows(QuantumCandidate candidate) {
        return List.of(general(candidate, SessionState.MEASURED, -1, List.of(), true, Optional.empty()), general(candidate, SessionState.COLLAPSING, -1, List.of(), true, Optional.empty()),
                general(candidate, SessionState.PASSAGE_READY, OPENED, List.of(), true, Optional.empty()),
                general(candidate, SessionState.PASSAGE_READY, OPENED, List.of(FIRST, SECOND), true, Optional.empty()),
                general(candidate, SessionState.SEALED, OPENED, List.of(), true, Optional.of(ExploreSeal.AUTHORITY_UNREADABLE)),
                general(candidate, SessionState.SEALED, -1, List.of(), true, Optional.of(ExploreSeal.PROJECTION_FAILED)));
    }

    /** 已選 {@code candidate} 的一般門列；{@code returned} 為假時第一位還沒返還（走廊租約還在）；{@code opened} 是 -1 表示沒開過通道。 */
    private static HomeSessionRecord general(QuantumCandidate candidate, SessionState state, long opened, List<UUID> crossed, boolean returned, Optional<ExploreSeal> seal) {
        var context = new CandidatePolicySnapshot(Identifier.of("quantumchamber:m6_profiles_v1"), 3, 2, 5, 20, 75, 0, 4096, bytes(41), new SourceFamilyRef.Catalog(STATION, DimensionRole.OVERWORLD));
        var key = new DoorKey(SID, 2, DoorKey.DoorWallSide.NEGATIVE_LATERAL);
        var explore = new Explore(context, List.of(new CandidateLedgerEntry(key, candidate)), new CandidateSelection.Selected(key, candidate.candidateId(), SECOND, SELECTED, 1),
                state == SessionState.MEASURED ? new Destination.None() : Destination.of(candidate), seal);
        return row(state, new Home(new Unselected(), state == SessionState.MEASURED ? -1 : COMMITTED, opened, opened < 0 ? -1 : opened + 1200, crossed, List.of(), Optional.empty(), -1,
                new None(), Optional.empty()), Optional.of(explore), returned);
    }

    /** 同一趟的 HOME 列（M7 列）。 */
    private static HomeSessionRecord home(SessionState state, long opened, List<UUID> crossed, Optional<RootReason> stop, Optional<Seal> seal) {
        return row(state, new Home(new Selected(HomeDoorLayout.key(SID), SECOND, SELECTED), COMMITTED, opened, opened < 0 ? -1 : opened + 1200, crossed, List.of(), stop,
                stop.isPresent() ? 35 : -1, new None(), seal), Optional.empty(), true);
    }

    private static HomeSessionRecord row(SessionState state, Home home, Optional<Explore> explore, boolean returned) {
        var root = new ChamberOriginAuthority(CHAMBER, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, POS, Direction.NORTH, ChamberInstanceKind.ORIGIN);
        var entry = new EntryEndpoint(CHAMBER, STATION, Identifier.of("quantumchamber", "universe/" + STATION.value() + "/overworld"), DimensionRole.OVERWORLD, POS, Direction.NORTH,
                ChamberInstanceKind.PROJECTION);
        var people = List.of(new Participant(FIRST, Vec3d.ZERO, Vec3d.ZERO, 0, 0, new NbtCompound(), returned),
                new Participant(SECOND, Vec3d.ZERO, Vec3d.ZERO, 0, 0, new NbtCompound(), true));
        // 還有人沒返還時走廊的租約還在（列的驗證：沒返還就不能是空租約）。
        var leases = returned ? List.<SpaceLease>of() : List.of(new SpaceLease(3, new BlockBox(670000, 64, 670000, 670006, 70, 670006)));
        return new HomeSessionRecord(SID, CHAMBER, root, entry, people, leases, state, home, explore);
    }

    private static CandidateBytes bytes(int seed) {
        byte[] result = new byte[32];
        for (int i = 0; i < result.length; i++) result[i] = (byte) (seed + i);
        return new CandidateBytes(result);
    }
}
