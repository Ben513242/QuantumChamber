package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import dev.quantumchamber.collapse.HomePassage.ExpiryStep;
import dev.quantumchamber.collapse.HomePassage.PrepareStep;
import dev.quantumchamber.collapse.HomePassage.RetryEntry;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.corridor.HomeDoorLayout;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Destination;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.HomeSessionRecord.Explore;
import dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.Seal;
import dev.quantumchamber.persistence.HomeSessionRecord.SealCause;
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

/**
 * M8 T10：前往另一個宇宙的一般門列，PREPARE 的次序（D-32）、目的端的目標（D-4）、投影寫到哪個世界，以及 Controller 的字句（D-16）。
 * M8 T11：當站權威的封存與重試（M8 spec 5.6、D-32、D-33）；M7 的 HOME 列不變。
 */
class M7ExplorePassageDecisionTest {
    private static final UUID SID = new UUID(0xA0, 1), CHAMBER = new UUID(0xA0, 2), FIRST = new UUID(0xA0, 11), SECOND = new UUID(0xA0, 12);
    /** 當站（投影 B）所在的宇宙；{@code CollapseTargetTest} 以它核對一般門列的複製來源世界（電路複製 spec 3.2）。 */
    static final UniverseId STATION = UniverseId.of(new UUID(0xA0, 21));
    private static final UniverseId ELSEWHERE = UniverseId.of(new UUID(0xA0, 22));
    private static final BlockPos POS = new BlockPos(7, 70, 9);
    private static final QuantumCandidate TRAVEL = new QuantumCandidate.Existing(new CandidateId(bytes(5)), ELSEWHERE), STAY = new QuantumCandidate.Source(new CandidateId(bytes(7)));
    private static final String MEMBRANE = "膜", AUTHORITY = "權威";

    /** D-32：PREPARE 的閘門只看當站的物理訊號。訊號不是 OK 時，不論權威如何都離開，而且不碰膜、不查權威；訊號 OK 時，膜規則在查權威之前照常執行，再依權威推進、等待或封存。 */
    @Test void gateIgnoresAuthority() {
        for (var check : everyCheck()) {
            for (var signal : SourceSignal.values()) for (boolean backoffReady : new boolean[]{true, false}) {
                if (signal == SourceSignal.OK) continue;
                var ran = new ArrayList<String>();
                assertEquals(PrepareStep.LEAVE, step(signal, backoffReady, check, ran), "離開 PREPARE：" + signal + " " + check);
                assertEquals(List.of(), ran, "離開時不碰膜、不查權威：" + signal + " " + check);
            }
            var ran = new ArrayList<String>();
            assertEquals(check.status() == EntryStatus.VALID ? PrepareStep.DESTINATION : waits(check) ? PrepareStep.WAIT : PrepareStep.SEAL, step(SourceSignal.OK, true, check, ran), "閘門之後：" + check);
            assertEquals(List.of(MEMBRANE, AUTHORITY), ran, "膜規則在查權威之前：" + check);
        }
    }

    /** 當站權威是技術等待時不碰目的端，也就不提交 PASSAGE_READY；退避期內什麼都不做。 */
    @Test void technicalWaitBlocksDestinationAndReady() {
        assertEquals(PrepareStep.WAIT, step(SourceSignal.OK, true, new EntryCheck(EntryStatus.AUTHORITY_UNREADABLE, true), new ArrayList<>()), "技術等待");
        for (var check : everyCheck()) {
            if (waits(check)) assertEquals(PrepareStep.WAIT, step(SourceSignal.OK, true, check, new ArrayList<>()), check.toString());
            var ran = new ArrayList<String>();
            assertEquals(PrepareStep.PAUSED, step(SourceSignal.OK, false, check, ran), "退避期內：" + check);
            assertEquals(List.of(), ran, "退避期內不擁有門、不查權威：" + check);
        }
        assertEquals(PrepareStep.DESTINATION, step(SourceSignal.OK, true, new EntryCheck(EntryStatus.VALID, false), new ArrayList<>()), "權威 VALID 才輪到目的端");
    }

    /** D-32：技術等待（UNKNOWN，或讀不到的原因是未確認的寫入）不封存、不重試。對照：同樣讀不到，不是未確認的寫入時就封存。 */
    @Test void technicalWaitDoesNotSeal() {
        for (var check : List.of(new EntryCheck(EntryStatus.UNKNOWN, false), new EntryCheck(EntryStatus.AUTHORITY_UNREADABLE, true))) {
            for (boolean general : new boolean[]{true, false}) {
                assertEquals(Optional.empty(), HomePassage.sealReason(check, general), "不封存：" + check + " general=" + general);
                assertEquals(RetryEntry.WAIT, HomePassage.retryEntry(general, check.status(), check.technicalWait()), "不重試、不消耗觸發：" + check + " general=" + general);
            }
            assertEquals(PrepareStep.WAIT, step(SourceSignal.OK, true, check, new ArrayList<>()), "PREPARE 只等：" + check);
        }
        assertEquals(PrepareStep.SEAL, step(SourceSignal.OK, true, new EntryCheck(EntryStatus.AUTHORITY_UNREADABLE, false), new ArrayList<>()), "對照：其他來源的讀不到要封存");
    }

    /** M8 spec 5.6、7.1：持續失效封存，一般門列寫 ExploreSeal，HOME 列寫 Seal；VALID 不封存。目的端的原因與 M5 同名、同一類。 */
    @Test void persistentFailureSeals() {
        for (var status : List.of(EntryStatus.ENTRY_AUTHORITY_INVALID, EntryStatus.AUTHORITY_CORRUPT, EntryStatus.AUTHORITY_UNREADABLE)) {
            var check = new EntryCheck(status, false);
            assertEquals(Optional.of(ExploreSeal.valueOf(status.name())), HomePassage.sealReason(check, true), "一般門列：" + status);
            assertEquals(Optional.of(Seal.valueOf(status.name())), HomePassage.sealReason(check, false), "HOME 列：" + status);
            assertEquals(PrepareStep.SEAL, step(SourceSignal.OK, true, check, new ArrayList<>()), "PREPARE 封存：" + status);
        }
        for (boolean general : new boolean[]{true, false}) assertEquals(Optional.empty(), HomePassage.sealReason(new EntryCheck(EntryStatus.VALID, false), general), "VALID general=" + general);
        for (var reason : SealedReason.values()) {
            var seal = ExploreSeal.valueOf(reason.name());
            assertEquals(reason.retryable(), !seal.permanent(), reason + " 可不可以重試");
            assertEquals(reason.restartOnly(), seal.restartOnly(), reason + " 是不是只在重啟之後");
        }
    }

    /** D-33：一般門列的重試觸發成立時，持續失效也回到 COLLAPSING，由 PREPARE 改封成永久原因。HOME 列照 M7：不是 VALID 就維持封存。 */
    @Test void restartRetryCommitsOnPersistentFailure() {
        for (var status : List.of(EntryStatus.ENTRY_AUTHORITY_INVALID, EntryStatus.AUTHORITY_CORRUPT, EntryStatus.AUTHORITY_UNREADABLE)) {
            assertEquals(RetryEntry.COMMIT, HomePassage.retryEntry(true, status, false), "一般門列：" + status);
            assertEquals(RetryEntry.REFUSE, HomePassage.retryEntry(false, status, false), "HOME 列：" + status);
        }
        for (boolean general : new boolean[]{true, false}) assertEquals(RetryEntry.COMMIT, HomePassage.retryEntry(general, EntryStatus.VALID, false), "VALID general=" + general);
    }

    /**
     * M8 spec 5.6：永久原因不重試；開過通道的不重開；MATERIALIZE_FAILED、AUTHORITY_UNREADABLE 只在重啟之後、每個 instance 一次；ALLOCATION_IO_FAILED、PROJECTION_FAILED 不限。
     * HOME 列只有 AUTHORITY_UNREADABLE 可以重試，條件不變。
     */
    @Test void retryFollowsReasonClass() {
        for (boolean opened : new boolean[]{true, false}) for (boolean startup : new boolean[]{true, false}) for (boolean consumed : new boolean[]{true, false}) {
            var where = " opened=" + opened + " startup=" + startup + " consumed=" + consumed;
            boolean afterRestart = !opened && startup && !consumed;
            for (var seal : ExploreSeal.values()) {
                boolean expected = switch (seal) {
                    case ALLOCATION_IO_FAILED, PROJECTION_FAILED -> !opened;
                    case MATERIALIZE_FAILED, AUTHORITY_UNREADABLE -> afterRestart;
                    default -> false;
                };
                assertEquals(expected, HomePassage.retryAllowed(seal, opened, startup, consumed), seal + where);
            }
            for (var seal : Seal.values()) {
                if (seal == Seal.AUTHORITY_UNREADABLE) assertEquals(afterRestart, HomePassage.retryAllowed(seal, opened, startup, consumed), "HOME " + seal + where);
                else assertFalse(HomePassage.retryAllowed(seal, opened, startup, consumed), "HOME " + seal + where);
            }
        }
    }

    /**
     * T12 Step 0（T11 審查 PRODUCTION-02）：到期之後，已判出、寫入被拒的永久原因沿用，不重判，當站這時是什麼訊號都一樣；到期之後第一次寫不等退避，之後依退避。傳送無法回滾待重試時照舊交給
     * EXPIRED；沒有待寫的永久原因時照 T11：物理訊號 OK 才重判。
     */
    @Test void expiryKeepsJudgedPermanentSeal() {
        for (var signal : SourceSignal.values()) for (boolean tried : new boolean[]{true, false}) for (boolean ready : new boolean[]{true, false}) {
            var where = " signal=" + signal + " tried=" + tried + " ready=" + ready;
            for (var pending : List.<Optional<SealCause>>of(Optional.empty(), Optional.of(ExploreSeal.ENTRY_AUTHORITY_INVALID), Optional.of(ExploreSeal.AUTHORITY_UNREADABLE)))
                assertEquals(ExpiryStep.EXPIRE, HomePassage.expiryStep(true, pending, tried, ready, signal), "傳送無法回滾待重試：" + pending + where);
            for (var reason : List.of(ExploreSeal.ENTRY_AUTHORITY_INVALID, ExploreSeal.AUTHORITY_CORRUPT))
                assertEquals(!tried || ready ? ExpiryStep.RETRY : ExpiryStep.WAIT, HomePassage.expiryStep(false, Optional.of(reason), tried, ready, signal), "沿用 " + reason + where);
            var judge = signal == SourceSignal.OK ? ExpiryStep.JUDGE : ExpiryStep.EXPIRE;
            assertEquals(judge, HomePassage.expiryStep(false, Optional.empty(), tried, ready, signal), "沒有待寫的封存" + where);
            assertEquals(judge, HomePassage.expiryStep(false, Optional.of(ExploreSeal.AUTHORITY_UNREADABLE), tried, ready, signal), "讀不到的不沿用" + where);
        }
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
        }).step();
    }

    /** 技術等待：無法判斷，或有未確認的寫入。 */
    private static boolean waits(EntryCheck check) { return check.status() == EntryStatus.UNKNOWN || check.technicalWait(); }

    private static List<EntryCheck> everyCheck() {
        var checks = new ArrayList<EntryCheck>();
        for (var status : EntryStatus.values()) checks.add(new EntryCheck(status, false));
        checks.add(new EntryCheck(EntryStatus.AUTHORITY_UNREADABLE, true));
        return checks;
    }

    private static CollapseTarget target() {
        return new CollapseTarget(SID, CHAMBER, new ChamberFrame(POS, Direction.NORTH), new CollapseDestination.Universe(ELSEWHERE), TRAVEL, SECOND, DimensionRole.OVERWORLD,
                UniverseKeys.world(STATION, DimensionRole.OVERWORLD));
    }

    /** 前往另一個宇宙、已寫入 Destination、全員返還、沒有 lease 的一般門列（{@code CollapseTargetTest} 共用）。 */
    static HomeSessionRecord travelling(SessionState state) {
        return general(TRAVEL, state, true, List.of());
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
