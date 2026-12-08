package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.quantumchamber.candidate.CandidateBytes;
import dev.quantumchamber.candidate.CandidateId;
import dev.quantumchamber.candidate.CandidateLedgerEntry;
import dev.quantumchamber.candidate.CandidatePolicySnapshot;
import dev.quantumchamber.candidate.CandidateSelection;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.chamber.M7HomeFeedback;
import dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus;
import dev.quantumchamber.collapse.HomePassage.EntryCheck;
import dev.quantumchamber.collapse.HomePassage.PrepareStep;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.corridor.HomeDoorLayout;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Destination;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.HomeSessionRecord.Explore;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.Selected;
import dev.quantumchamber.persistence.HomeSessionRecord.Unselected;
import dev.quantumchamber.persistence.SessionRecoveryRecord.Participant;
import dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import java.util.ArrayList;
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

/** M8 T10：前往另一個宇宙的一般門列，PREPARE 的次序（D-32）、目的端的目標（D-4）、投影寫到哪個世界，以及 Controller 的字句（D-16）。 */
class M7ExplorePassageDecisionTest {
    private static final UUID SID = new UUID(0xA0, 1), CHAMBER = new UUID(0xA0, 2), FIRST = new UUID(0xA0, 11), SECOND = new UUID(0xA0, 12);
    private static final UniverseId STATION = UniverseId.of(new UUID(0xA0, 21)), ELSEWHERE = UniverseId.of(new UUID(0xA0, 22));
    private static final BlockPos POS = new BlockPos(7, 70, 9);
    private static final QuantumCandidate TRAVEL = new QuantumCandidate.Existing(new CandidateId(bytes(5)), ELSEWHERE), STAY = new QuantumCandidate.Source(new CandidateId(bytes(7)));
    private static final String MEMBRANE = "膜", AUTHORITY = "權威";

    /** D-32：PREPARE 的閘門只看當站的物理訊號。訊號不是 OK 時，不論權威如何都離開，而且不碰膜、不查權威；訊號 OK 時，不論權威如何都留在 PREPARE，膜規則在查權威之前照常執行。 */
    @Test void gateIgnoresAuthority() {
        for (var check : everyCheck()) {
            for (var signal : SourceSignal.values()) for (boolean backoffReady : new boolean[]{true, false}) {
                if (signal == SourceSignal.OK) continue;
                var ran = new ArrayList<String>();
                assertEquals(PrepareStep.LEAVE, step(signal, backoffReady, check, ran), "離開 PREPARE：" + signal + " " + check);
                assertEquals(List.of(), ran, "離開時不碰膜、不查權威：" + signal + " " + check);
            }
            var ran = new ArrayList<String>();
            assertEquals(check.status() == EntryStatus.VALID ? PrepareStep.DESTINATION : PrepareStep.WAIT, step(SourceSignal.OK, true, check, ran), "留在 PREPARE：" + check);
            assertEquals(List.of(MEMBRANE, AUTHORITY), ran, "膜規則在查權威之前：" + check);
        }
    }

    /** 當站權威不是 VALID（包括有未確認的寫入）時不碰目的端，也就不提交 PASSAGE_READY；退避期內什麼都不做。 */
    @Test void technicalWaitBlocksDestinationAndReady() {
        assertEquals(PrepareStep.WAIT, step(SourceSignal.OK, true, new EntryCheck(EntryStatus.AUTHORITY_UNREADABLE, true), new ArrayList<>()), "技術等待");
        for (var check : everyCheck()) {
            if (check.status() != EntryStatus.VALID) assertEquals(PrepareStep.WAIT, step(SourceSignal.OK, true, check, new ArrayList<>()), check.toString());
            var ran = new ArrayList<String>();
            assertEquals(PrepareStep.PAUSED, step(SourceSignal.OK, false, check, ran), "退避期內：" + check);
            assertEquals(List.of(), ran, "退避期內不擁有門、不查權威：" + check);
        }
        assertEquals(PrepareStep.DESTINATION, step(SourceSignal.OK, true, new EntryCheck(EntryStatus.VALID, false), new ArrayList<>()), "權威 VALID 才輪到目的端");
    }

    /** 原艙、當站與目的地三個世界在同座標各有一座艙：投影只接受目的宇宙的主世界。 */
    @Test void projectionOnlyIntoDestinationOverworld() {
        var target = target();
        assertDoesNotThrow(() -> DestinationPreparer.requireDestination(target, UniverseKeys.world(ELSEWHERE, DimensionRole.OVERWORLD)));
        for (var wrong : List.of(World.OVERWORLD, UniverseKeys.world(STATION, DimensionRole.OVERWORLD), UniverseKeys.world(ELSEWHERE, DimensionRole.NETHER)))
            assertThrows(IllegalArgumentException.class, () -> DestinationPreparer.requireDestination(target, wrong), wrong.getValue() + " 不是目的世界");
    }

    /** 目標取自當站（同 XYZ、同朝向）與被選中的候選；塌縮與開通道之後相同。還沒返還、租約沒清、沒有目的宇宙的列都沒有目標。 */
    @Test void generalRowTargetsSelectedUniverse() {
        assertEquals(target(), CollapseTarget.ofExplore(general(TRAVEL, SessionState.COLLAPSING, true, List.of())), "COLLAPSING");
        assertEquals(target(), CollapseTarget.ofExplore(general(TRAVEL, SessionState.PASSAGE_READY, true, List.of())), "PASSAGE_READY");
        var lease = List.of(new SpaceLease(0, new BlockBox(610000, 64, 610000, 610006, 70, 610006)));
        for (var row : List.of(general(TRAVEL, SessionState.MEASURED, true, List.of()), general(STAY, SessionState.COLLAPSING, true, List.of()),
                general(TRAVEL, SessionState.COLLAPSING, false, lease), general(TRAVEL, SessionState.COLLAPSING, true, lease), home()))
            assertThrows(IllegalArgumentException.class, () -> CollapseTarget.ofExplore(row), row.state() + " " + row.explore());
    }

    /** D-16：一般門開的通道用自己的字句；回程與原艙照舊。寫成字面，不從原因取。 */
    @Test void controllerPassageKeyFollowsTrip() {
        assertEquals("message.quantumchamber.m8.controller_passage", M7HomeFeedback.controllerPassageKey(ChamberInstanceKind.PROJECTION, true), "一般門");
        assertEquals("message.quantumchamber.m7.controller_passage", M7HomeFeedback.controllerPassageKey(ChamberInstanceKind.PROJECTION, false), "回程");
        for (boolean explore : new boolean[]{true, false})
            assertEquals("message.quantumchamber.m5.controller_passage", M7HomeFeedback.controllerPassageKey(ChamberInstanceKind.ORIGIN, explore), "原艙");
    }

    // ---- 輸入與列 ----

    private static PrepareStep step(SourceSignal signal, boolean backoffReady, EntryCheck check, List<String> ran) {
        return HomePassage.prepareStep(signal, backoffReady, () -> ran.add(MEMBRANE), () -> {
            ran.add(AUTHORITY);
            return check;
        });
    }

    private static List<EntryCheck> everyCheck() {
        var checks = new ArrayList<EntryCheck>();
        for (var status : EntryStatus.values()) checks.add(new EntryCheck(status, false));
        checks.add(new EntryCheck(EntryStatus.AUTHORITY_UNREADABLE, true));
        return checks;
    }

    private static CollapseTarget target() {
        return new CollapseTarget(SID, CHAMBER, new ChamberFrame(POS, Direction.NORTH), new CollapseDestination.Universe(ELSEWHERE), TRAVEL, SECOND, DimensionRole.OVERWORLD);
    }

    private static HomeSessionRecord general(QuantumCandidate candidate, SessionState state, boolean returned, List<SpaceLease> leases) {
        var context = new CandidatePolicySnapshot(Identifier.of("quantumchamber:m6_profiles_v1"), 3, 2, 5, 20, 75, 0, 4096, bytes(41), new SourceFamilyRef.Catalog(STATION, DimensionRole.OVERWORLD));
        var key = new DoorKey(SID, 2, DoorKey.DoorWallSide.NEGATIVE_LATERAL);
        var explore = new Explore(context, List.of(new CandidateLedgerEntry(key, candidate)), new CandidateSelection.Selected(key, candidate.candidateId(), SECOND, 20, 1),
                state == SessionState.MEASURED ? new Destination.None() : Destination.of(candidate), Optional.empty());
        long opened = state == SessionState.PASSAGE_READY ? 30 : -1;
        return row(state, returned, leases, new Home(new Unselected(), state == SessionState.MEASURED ? -1 : 21, opened, opened < 0 ? -1 : opened + 1200, List.of(), List.of(), Optional.empty(), -1,
                new None(), Optional.empty()), Optional.of(explore));
    }

    private static HomeSessionRecord home() {
        return row(SessionState.COLLAPSING, true, List.of(), new Home(new Selected(HomeDoorLayout.key(SID), SECOND, 20), 21, -1, -1, List.of(), List.of(), Optional.empty(), -1, new None(),
                Optional.empty()), Optional.empty());
    }

    private static HomeSessionRecord row(SessionState state, boolean returned, List<SpaceLease> leases, Home home, Optional<Explore> explore) {
        var root = new ChamberOriginAuthority(CHAMBER, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, POS, Direction.NORTH, ChamberInstanceKind.ORIGIN);
        var entry = new EntryEndpoint(CHAMBER, STATION, UniverseKeys.world(STATION, DimensionRole.OVERWORLD).getValue(), DimensionRole.OVERWORLD, POS, Direction.NORTH, ChamberInstanceKind.PROJECTION);
        var people = List.of(FIRST, SECOND).stream().map(id -> new Participant(id, Vec3d.ZERO, Vec3d.ZERO, 0, 0, new NbtCompound(), returned)).toList();
        return new HomeSessionRecord(SID, CHAMBER, root, entry, people, leases, state, home, explore);
    }

    private static CandidateBytes bytes(int seed) {
        byte[] result = new byte[32];
        for (int i = 0; i < result.length; i++) result[i] = (byte) (seed + i);
        return new CandidateBytes(result);
    }
}
