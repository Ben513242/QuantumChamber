package dev.quantumchamber.corridor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.candidate.CandidateBytes;
import dev.quantumchamber.candidate.CandidateId;
import dev.quantumchamber.candidate.CandidateLedgerEntry;
import dev.quantumchamber.candidate.CandidatePolicySnapshot;
import dev.quantumchamber.candidate.CandidateSelection;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.corridor.CorridorPageManager.HomeAttach;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Close;
import dev.quantumchamber.persistence.HomeSessionRecord.CloseReason;
import dev.quantumchamber.persistence.HomeSessionRecord.Destination;
import dev.quantumchamber.persistence.HomeSessionRecord.DoorGoal;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.HomeSessionRecord.Explore;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.RootReason;
import dev.quantumchamber.persistence.HomeSessionRecord.RootStop;
import dev.quantumchamber.persistence.HomeSessionRecord.Seal;
import dev.quantumchamber.persistence.HomeSessionRecord.Selected;
import dev.quantumchamber.persistence.HomeSessionRecord.Unselected;
import dev.quantumchamber.persistence.SessionRecoveryRecord.Participant;
import dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;

/**
 * M7 T5-5：開服接手（attach）的決策純函式 {@link CorridorPageManager#homeAttachAction}（設計稿第 2 節的動作表）。
 * <p>C9-b「attach 把選定的 MEASURED 轉 RETURNING」在執行期有兩道結構性防線（{@code homeReturning} 對選定列直接 return、journal 的 edge 不允許
 * MEASURED→RETURNING），整合層等價，只有這裡能確定殺掉；同理 C9 的「沒有返還工作的列也取 B 票」。只用無參數的 {@code @Test}（m7-ci-gametest 的宣告限制）。
 */
class M7HomeAttachActionTest {
    private static final UUID SID = UUID.fromString("00000000-0000-0000-0000-0000000005a1");
    private static final UUID CHAMBER = UUID.fromString("00000000-0000-0000-0000-0000000005c1");
    private static final UUID FIRST = UUID.fromString("00000000-0000-0000-0000-0000000005b1");
    private static final UUID SECOND = UUID.fromString("00000000-0000-0000-0000-0000000005b2");
    private static final UniverseId UNIVERSE = UniverseId.of(UUID.fromString("00000000-0000-0000-0000-0000000005e1"));
    private static final UniverseId ELSEWHERE = UniverseId.of(UUID.fromString("00000000-0000-0000-0000-0000000005e2"));
    private static final BlockPos POS = new BlockPos(8, 70, 8);
    private static final List<SpaceLease> LEASES = List.of(new SpaceLease(0, new BlockBox(610000, 64, 610000, 610006, 70, 610006)));
    private static final long SELECTED_AT = 100, COMMITTED_AT = 150, STOPPED_AT = 120;

    @Test void unselectedArmingAndSuperpositionReturnWithTicketAndSpace() {
        for (var state : List.of(SessionState.ARMING, SessionState.SUPERPOSITION))
            assertEquals(HomeAttach.RETURN_TICKET_AND_SPACE, CorridorPageManager.homeAttachAction(unselected(state)),
                    "ATTACH_UNSELECTED_NOT_RETURNING：未選定的 " + state + " 開服後要取 B 票、重建 space 並轉 RETURNING");
    }

    @Test void returningTakesTicketAndSpaceWithoutRewrite() {
        assertEquals(HomeAttach.TICKET_AND_SPACE, CorridorPageManager.homeAttachAction(unselected(SessionState.RETURNING)),
                "ATTACH_RETURNING_ACTION：磁碟上已是 RETURNING 的未選定列只取 B 票與重建 space，不再寫 RETURNING");
    }

    @Test void selectedRowsWithLeasesKeepSelection() {
        var rows = List.of(selected(SessionState.MEASURED, List.of(person(FIRST, false)), LEASES, Optional.empty(), -1),
                selected(SessionState.MEASURED, List.of(person(FIRST, false)), LEASES, Optional.of(RootReason.ROOT_DISABLED), STOPPED_AT),
                selected(SessionState.MEASURED, List.of(person(FIRST, true)), LEASES, Optional.empty(), -1),
                selected(SessionState.COLLAPSING, List.of(person(FIRST, true), person(SECOND, false)), LEASES, Optional.empty(), -1),
                selected(SessionState.COLLAPSING, List.of(person(FIRST, true), person(SECOND, true)), LEASES, Optional.empty(), -1));
        for (var row : rows)
            assertEquals(HomeAttach.TICKET_AND_SPACE, CorridorPageManager.homeAttachAction(row),
                    "ATTACH_SELECTED_TO_RETURNING：選定、租約非空的列保留選擇（取 B 票、重建 space、絕不轉 RETURNING）：" + row.state() + " " + row.participants());
    }

    @Test void settledCollapsingKeepsTicketWithoutSpace() {
        assertEquals(HomeAttach.TICKET_ONLY, CorridorPageManager.homeAttachAction(
                        selected(SessionState.COLLAPSING, List.of(person(FIRST, true), person(SECOND, true)), List.of(), Optional.empty(), -1)),
                "ATTACH_COLLAPSING_TICKET：已清理的 COLLAPSING 持 B 來源票（交 T6 的 PREPARE 原地接手），不重建 space");
    }

    @Test void rowsWithoutReturnWorkTakeNothing() {
        var returned = List.of(person(FIRST, true));
        var rows = new java.util.ArrayList<HomeSessionRecord>();
        rows.add(selected(SessionState.MEASURED, returned, List.of(), Optional.empty(), -1));
        rows.add(selected(SessionState.MEASURED, returned, List.of(), Optional.of(RootReason.ROOT_DISABLED), STOPPED_AT));
        rows.add(row(SessionState.PASSAGE_READY, returned, List.of(), home(SessionState.PASSAGE_READY, 200, List.of(), Optional.empty(), -1, new None(), Optional.empty())));
        for (var seal : Seal.values()) {
            boolean opened = seal == Seal.TRANSFER_RECOVERY_REQUIRED || seal == Seal.AUTHORITY_UNREADABLE;
            rows.add(row(SessionState.SEALED, returned, List.of(), home(SessionState.SEALED, opened ? 200 : -1,
                    seal == Seal.TRANSFER_RECOVERY_REQUIRED ? List.of(FIRST) : List.of(), Optional.empty(), -1, new None(), Optional.of(seal))));
        }
        var close = new Close(CloseReason.ROOT_DISABLED, 300, DoorGoal.OPEN, new RootStop(RootReason.ROOT_DISABLED, STOPPED_AT));
        rows.add(row(SessionState.MEASURED, returned, List.of(), home(SessionState.MEASURED, -1, List.of(), Optional.of(RootReason.ROOT_DISABLED), STOPPED_AT, close, Optional.empty())));
        // CloseIntent 優先：已清理的 COLLAPSING 帶 CLOSE 時也不取票（否則會是 TICKET_ONLY）。
        rows.add(row(SessionState.COLLAPSING, returned, List.of(), home(SessionState.COLLAPSING, -1, List.of(), Optional.of(RootReason.ROOT_DISABLED), STOPPED_AT, close, Optional.empty())));
        for (var row : rows)
            assertEquals(HomeAttach.NONE, CorridorPageManager.homeAttachAction(row),
                    "ATTACH_TICKET_WITHOUT_RETURN_WORK：沒有返還工作的列（DORMANT、PASSAGE_READY、SEALED、CLOSE）不取 B 票、不建 space：" + row.state() + " " + row.home().sealedReason()
                            + " " + row.home().closeIntent());
    }

    /**
     * M8 T13（spec 第 9 節「已選一般門、返還與清理途中重啟」；plan T13 S16）：已選一般門的列（RecordVersion 3，Home 的 Selection 是 UNSELECTED）以 {@code selected()} 判斷，
     * 不能以 {@code Home.selection} 判斷。租約非空的 MEASURED／COLLAPSING 取 B 票、重建 space，絕不轉 RETURNING；已清理的 COLLAPSING 只取 B 來源票；DORMANT 什麼都不取。
     * SOURCE 與 EXISTING 各一遍（不需要 NEW intent）。
     */
    @Test void generalSelectedRowAttachesTicketAndSpace() {
        for (var candidate : List.<QuantumCandidate>of(new QuantumCandidate.Source(candidateId(1)), new QuantumCandidate.Existing(candidateId(2), ELSEWHERE))) {
            var kind = candidate.getClass().getSimpleName();
            var withLeases = List.of(general(SessionState.MEASURED, candidate, List.of(person(FIRST, false), person(SECOND, false)), LEASES),
                    general(SessionState.MEASURED, candidate, List.of(person(FIRST, true), person(SECOND, false)), LEASES),
                    general(SessionState.MEASURED, candidate, List.of(person(FIRST, true), person(SECOND, true)), LEASES),
                    general(SessionState.COLLAPSING, candidate, List.of(person(FIRST, true), person(SECOND, false)), LEASES));
            for (var row : withLeases) {
                assertTrue(row.selected() && !row.homeSelected() && row.explore().isPresent(), "M8_T13_FIXTURE：一般門的選定列：" + kind + " " + row.state());
                assertEquals(HomeAttach.TICKET_AND_SPACE, CorridorPageManager.homeAttachAction(row),
                        "ATTACH_GENERAL_SELECTED_DROPPED：已選一般門、租約非空的列保留選擇（取 B 票、重建 space、絕不轉 RETURNING）：" + kind + " " + row.state() + " " + row.participants());
            }
            var returned = List.of(person(FIRST, true), person(SECOND, true));
            assertEquals(HomeAttach.TICKET_ONLY, CorridorPageManager.homeAttachAction(general(SessionState.COLLAPSING, candidate, returned, List.of())),
                    "ATTACH_GENERAL_COLLAPSING_TICKET：已清理的一般門 COLLAPSING 只持 B 來源票：" + kind);
            assertEquals(HomeAttach.NONE, CorridorPageManager.homeAttachAction(general(SessionState.MEASURED, candidate, returned, List.of())),
                    "ATTACH_GENERAL_DORMANT：一般門的 DORMANT 不取票、不建 space：" + kind);
        }
    }

    // ---- fixture ----

    private static Participant person(UUID id, boolean returned) {
        return new Participant(id, Vec3d.ZERO, Vec3d.ZERO, 0, 0, new NbtCompound(), returned);
    }

    private static HomeSessionRecord unselected(SessionState state) {
        return row(state, List.of(person(FIRST, false)), LEASES,
                new Home(new Unselected(), -1, -1, -1, List.of(), List.of(), Optional.empty(), -1, new None(), Optional.empty()));
    }

    private static HomeSessionRecord selected(SessionState state, List<Participant> people, List<SpaceLease> leases, Optional<RootReason> stop, long stoppedAt) {
        return row(state, people, leases, home(state, -1, List.of(), stop, stoppedAt, new None(), Optional.empty()));
    }

    /** 選定之後的 Home：COLLAPSING／PASSAGE_READY／SEALED 帶提交時間；{@code opened>=0} 時帶通道時間（到期＝開啟＋1200）。 */
    private static Home home(SessionState state, long opened, List<UUID> recovery, Optional<RootReason> stop, long stoppedAt,
            HomeSessionRecord.CloseIntent close, Optional<Seal> seal) {
        boolean committed = state == SessionState.COLLAPSING || state == SessionState.PASSAGE_READY || state == SessionState.SEALED;
        return new Home(new Selected(HomeDoorLayout.key(SID), FIRST, SELECTED_AT), committed ? COMMITTED_AT : -1, opened, opened >= 0 ? opened + 1200 : -1,
                List.of(), recovery, stop, stoppedAt, close, seal);
    }

    private static CandidateId candidateId(int seed) {
        var bytes = new byte[32];
        bytes[0] = (byte) seed;
        return new CandidateId(new CandidateBytes(bytes));
    }

    /**
     * 已選一般門的列（RecordVersion 3）：以當站為來源的 M6 context、ledger 只有被選中的那一扇（(SID, 2, NEGATIVE)，不是 HOME 門）；COLLAPSING 帶提交時間與候選推導的目的地。
     */
    private static HomeSessionRecord general(SessionState state, QuantumCandidate candidate, List<Participant> people, List<SpaceLease> leases) {
        var key = new DoorKey(SID, 2, DoorKey.DoorWallSide.NEGATIVE_LATERAL);
        var context = new CandidatePolicySnapshot(Identifier.of("quantumchamber:m6_profiles_v1"), 3, 2, 5, 20, 75, 0, 4096, new CandidateBytes(new byte[32]),
                new SourceFamilyRef.Catalog(UNIVERSE, DimensionRole.OVERWORLD), 0);
        boolean committed = state == SessionState.COLLAPSING;
        var explore = new Explore(context, List.of(new CandidateLedgerEntry(key, candidate)), new CandidateSelection.Selected(key, candidate.candidateId(), FIRST, SELECTED_AT, 1),
                committed ? Destination.of(candidate) : new Destination.None(), Optional.empty());
        var home = new Home(new Unselected(), committed ? COMMITTED_AT : -1, -1, -1, List.of(), List.of(), Optional.empty(), -1, new None(), Optional.empty());
        var root = new ChamberOriginAuthority(CHAMBER, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, POS, Direction.NORTH, ChamberInstanceKind.ORIGIN);
        var entry = new EntryEndpoint(CHAMBER, UNIVERSE, Identifier.of("quantumchamber", "universe/" + UNIVERSE.value() + "/overworld"), DimensionRole.OVERWORLD,
                POS, Direction.NORTH, ChamberInstanceKind.PROJECTION);
        return new HomeSessionRecord(SID, CHAMBER, root, entry, people, leases, state, home, Optional.of(explore));
    }

    private static HomeSessionRecord row(SessionState state, List<Participant> people, List<SpaceLease> leases, Home home) {
        var root = new ChamberOriginAuthority(CHAMBER, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, POS, Direction.NORTH, ChamberInstanceKind.ORIGIN);
        var entry = new EntryEndpoint(CHAMBER, UNIVERSE, Identifier.of("quantumchamber", "universe/" + UNIVERSE.value() + "/overworld"), DimensionRole.OVERWORLD,
                POS, Direction.NORTH, ChamberInstanceKind.PROJECTION);
        return new HomeSessionRecord(SID, CHAMBER, root, entry, people, leases, state, home);
    }
}
