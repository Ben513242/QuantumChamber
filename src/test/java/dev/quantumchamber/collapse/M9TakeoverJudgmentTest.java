package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.quantumchamber.candidate.CandidateBytes;
import dev.quantumchamber.candidate.CandidateId;
import dev.quantumchamber.candidate.CandidateLedgerEntry;
import dev.quantumchamber.candidate.CandidatePolicySnapshot;
import dev.quantumchamber.candidate.CandidateSelection;
import dev.quantumchamber.candidate.NewUniverseIntent;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.persistence.CollapseFields;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.Seal;
import dev.quantumchamber.persistence.HomeSessionRecord.Selected;
import dev.quantumchamber.persistence.JournalSession;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryRecord.Participant;
import dev.quantumchamber.persistence.SessionSemantics;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.GeneratorProfile;
import dev.quantumchamber.universe.UniverseId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 T12（spec 4.2、[D-9]、V08「4.2 的接管判定把 TAKEOVER 與 CONFIRMING 分開」、V14 的純函式部分）：接管判定（{@link TakeoverJudgment}）。
 * <ul>
 * <li>每座舊艙三態：可接管／要等（TAKEOVER 或 CONFIRMING）／衝突。registry 讀不到 → CONFIRMING（不看 journal）；舊 UUID 仍登記 → 衝突；已拆除時看 journal：還有永久封存以外的列、runtime、
 *     暫占或走廊 reservation → TAKEOVER；只有未確認的寫入（pending、roll-forward、隔離、current 與 flushed 不同）或 journal 讀不到 → CONFIRMING；只剩已確認的永久封存或沒有列 → 可接管。</li>
 * <li>同一位置有多座舊艙時：任何一座衝突就衝突；否則任何一座要等就等，TAKEOVER 優先於 CONFIRMING；全部可接管才接管。</li>
 * <li>等待的類別：TAKEOVER 與 CONFIRMING 各有自己的 {@link WaitReason}，提示的 key 不同。</li>
 * </ul>
 * 只用無參數的 {@code @Test}（plan [P-2]）。
 */
class M9TakeoverJudgmentTest {
    private static final UUID OLD = UUID.fromString("00000000-0000-4000-8000-00000000a0d1");
    private static final UUID OTHER = UUID.fromString("00000000-0000-4000-8000-00000000a0d2");
    private static final UUID PLAYER = UUID.fromString("00000000-0000-4000-8000-00000000a0e1");
    private static final UniverseId UNIVERSE = UniverseId.of(UUID.fromString("00000000-0000-4000-8000-00000000a0f1"));
    private static final BlockPos POS = new BlockPos(12, 70, -40);

    @BeforeAll static void gameVersion() {
        SharedConstants.createGameVersion();
    }

    /**
     * spec 4.2 的表：registry 三種 × journal 四種，每一格的結果。registry 讀不到或舊 UUID 仍登記時不看 journal（registry 讀不到時不知道是否已拆除，只能等；仍登記時是衝突，
     * 與 journal 無關）。
     */
    @Test
    void threeStatesIncludingRegisteredIsConflict() {
        var expected = new LinkedHashMap<String, TakeoverJudgment.Verdict>();
        for (var trips : TakeoverJudgment.Trips.values()) {
            expected.put("UNREADABLE/" + trips, TakeoverJudgment.Verdict.WAIT_CONFIRMING);
            expected.put("REGISTERED/" + trips, TakeoverJudgment.Verdict.CONFLICT);
        }
        expected.put("DEAD/IDLE", TakeoverJudgment.Verdict.TAKE);
        expected.put("DEAD/ACTIVE", TakeoverJudgment.Verdict.WAIT_TAKEOVER);
        expected.put("DEAD/UNCONFIRMED", TakeoverJudgment.Verdict.WAIT_CONFIRMING);
        expected.put("DEAD/UNREADABLE", TakeoverJudgment.Verdict.WAIT_CONFIRMING);
        assertEquals(TakeoverJudgment.Root.values().length * TakeoverJudgment.Trips.values().length, expected.size(), "fixture：每一格都列出");
        var actual = new LinkedHashMap<String, TakeoverJudgment.Verdict>();
        var journalReads = new EnumMap<TakeoverJudgment.Root, Integer>(TakeoverJudgment.Root.class);
        for (var root : TakeoverJudgment.Root.values()) {
            for (var trips : TakeoverJudgment.Trips.values()) {
                actual.put(root + "/" + trips, TakeoverJudgment.judge(root, () -> {
                    journalReads.merge(root, 1, Integer::sum);
                    return trips;
                }));
            }
        }
        assertAll(
                () -> assertEquals(expected, actual, "spec 4.2 的表"),
                () -> assertEquals(Map.of(TakeoverJudgment.Root.DEAD, TakeoverJudgment.Trips.values().length), Map.copyOf(journalReads),
                        "只有已拆除（DEAD）才看 journal"));

        // registry 的分類（spec 4.2「沒有那個 UUID 的紀錄或紀錄是 destroyed」→ DEAD；仍登記 → REGISTERED；不健康或讀取丟出 → UNREADABLE）。
        var healthy = new ChamberRegistryState();
        var registered = healthy.registry().registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, new ChamberFrame(POS, Direction.NORTH));
        var live = registered.chamberUuid();
        var broken = ChamberRegistryState.fromNbt(new NbtCompound());
        // M9 T13 Step 0（T12 品質 M-3）：讀不到時回傳值不變，原因交給呼叫端；讀得到時不交任何原因。
        var reasons = new ArrayList<RuntimeException>();
        var deadRead = TakeoverJudgment.root(() -> healthy, OLD, reasons::add);
        var liveRead = TakeoverJudgment.root(() -> healthy, live, reasons::add);
        var readableReasons = List.copyOf(reasons);
        var brokenRead = TakeoverJudgment.root(() -> broken, OLD, reasons::add);
        var thrownRead = TakeoverJudgment.root(() -> { throw new IllegalStateException("注入：讀不到 registry"); }, OLD, reasons::add);
        assertAll(
                () -> assertEquals(TakeoverJudgment.Root.DEAD, TakeoverJudgment.root(() -> healthy, OLD), "沒有那個 UUID 的紀錄（已拆除）"),
                () -> assertEquals(TakeoverJudgment.Root.REGISTERED, TakeoverJudgment.root(() -> healthy, live), "仍登記"),
                () -> assertEquals(TakeoverJudgment.Root.UNREADABLE, TakeoverJudgment.root(() -> broken, OLD), "registry 不健康（loadError）"),
                () -> assertEquals(TakeoverJudgment.Root.UNREADABLE, TakeoverJudgment.root(() -> { throw new IllegalStateException("注入：讀不到 registry"); }, OLD),
                        "讀取丟出"),
                () -> assertEquals(List.of(TakeoverJudgment.Root.DEAD, TakeoverJudgment.Root.REGISTERED, TakeoverJudgment.Root.UNREADABLE, TakeoverJudgment.Root.UNREADABLE),
                        List.of(deadRead, liveRead, brokenRead, thrownRead), "收原因的版本回傳值相同"),
                () -> assertEquals(List.of(), readableReasons, "讀得到時不交原因"),
                () -> assertEquals(2, reasons.size(), () -> "兩次讀不到各交一個原因：" + reasons),
                () -> assertEquals("注入：讀不到 registry", reasons.getLast().getMessage(), "讀取丟出的例外原樣交出"));
    }

    /**
     * spec 4.3 第 2 步：同一位置多座舊艙時，任何一座衝突就衝突；否則有任何一筆要等就等，TAKEOVER 優先於 CONFIRMING（不論順序）；全部可接管才接管。一座舊艙同時有進行中的旅程與
     * 未確認的寫入時也是 TAKEOVER。兩種等待各有自己的 {@link WaitReason}，提示的類別不同（V08）。
     */
    @Test
    void takeoverWaitBeatsConfirming() {
        var take = TakeoverJudgment.Verdict.TAKE;
        var takeover = TakeoverJudgment.Verdict.WAIT_TAKEOVER;
        var confirming = TakeoverJudgment.Verdict.WAIT_CONFIRMING;
        var conflict = TakeoverJudgment.Verdict.CONFLICT;
        var permanent = sealed(new UUID(0xA1, 1), OLD, SealedReason.EXISTING_INELIGIBLE);
        var dormant = dormant(new UUID(0xA1, 2), OLD);
        assertAll(
                () -> assertEquals(takeover, TakeoverJudgment.combine(List.of(confirming, takeover)), "CONFIRMING 在前：TAKEOVER"),
                () -> assertEquals(takeover, TakeoverJudgment.combine(List.of(takeover, confirming)), "TAKEOVER 在前：TAKEOVER"),
                () -> assertEquals(takeover, TakeoverJudgment.combine(List.of(take, confirming, takeover)), "混有可接管：仍等"),
                () -> assertEquals(confirming, TakeoverJudgment.combine(List.of(take, confirming)), "只有 CONFIRMING 要等"),
                () -> assertEquals(conflict, TakeoverJudgment.combine(List.of(takeover, conflict, confirming)), "任何一座衝突就衝突"),
                () -> assertEquals(take, TakeoverJudgment.combine(List.of(take, take)), "全部可接管"),
                () -> assertEquals(TakeoverJudgment.Trips.ACTIVE, Journal.of(permanent, dormant).withRollForward(permanent.sessionUuid()).trips(),
                        "同一座舊艙同時有進行中的旅程與未確認的寫入：ACTIVE（TAKEOVER）"),
                () -> assertEquals("TAKEOVER", takeover.waitReason().map(reason -> reason.category().name()).orElse("（不是等待）"), "TAKEOVER 的提示類別"),
                () -> assertEquals("CONFIRMING", confirming.waitReason().map(reason -> reason.category().name()).orElse("（不是等待）"), "CONFIRMING 的提示類別"),
                () -> assertEquals(Optional.empty(), take.waitReason(), "可接管不是等待"),
                () -> assertEquals(Optional.empty(), conflict.waitReason(), "衝突不是等待"));
    }

    /**
     * spec 4.2「沒有進行中旅程」依 [Q18] 讀成「沒有永久封存以外的列」（[D-9]）：舊艙只剩已 checked 的永久封存列（舊列、HOME 列）或沒有任何列 → 可接管（與 M7 v1.6 D 的
     * {@code permanentlySealedOnly} 不同，「沒有列」也成立）。還有其他列（DORMANT、WAITING、可重試的 SEALED）、runtime 或暫占、走廊 reservation → ACTIVE。未確認的寫入（任何一份送出中尚未
     * 確認的 attempt、roll-forward、隔離中的這一列或身分不明的隔離列、current 與 flushed 不同）→ UNCONFIRMED。其他艙的列不影響。
     */
    @Test
    void onlyPermanentSealsOrNoRowsAllowTakeover() {
        var cases = new ArrayList<Executable>();
        int[] seed = {0};
        var permanent = sealed(sid(seed), OLD, SealedReason.EXISTING_INELIGIBLE);
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.IDLE, Journal.of().trips(), "沒有任何列"));
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.IDLE, Journal.of(sealed(sid(seed), OTHER, SealedReason.PROJECTION_FAILED)).trips(), "只有其他艙的列"));
        for (var reason : List.of(SealedReason.EXISTING_INELIGIBLE, SealedReason.AUTHORITY_CORRUPT, SealedReason.PROJECTION_CONFLICT,
                SealedReason.TRANSFER_RECOVERY_REQUIRED)) {
            var row = sealed(sid(seed), OLD, reason);
            cases.add(() -> assertEquals(TakeoverJudgment.Trips.IDLE, Journal.of(row).trips(), "只剩舊列 SEALED(" + reason + ")"));
        }
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.IDLE, Journal.of(permanent, home(sid(seed), OLD, Seal.AUTHORITY_CORRUPT)).trips(), "永久封存（舊列＋HOME）"));
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.IDLE, Journal.of(permanent, dormant(sid(seed), OTHER)).trips(), "其他艙的列不影響"));
        // 進行中的旅程。
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.ACTIVE, Journal.of(dormant(sid(seed), OLD)).trips(), "DORMANT"));
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.ACTIVE, Journal.of(waiting(sid(seed), OLD)).trips(), "WAITING（COLLAPSING）"));
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.ACTIVE, Journal.of(permanent, sealed(sid(seed), OLD, SealedReason.PROJECTION_FAILED)).trips(),
                "永久封存之外還有可重試的 SEALED"));
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.ACTIVE, Journal.of(home(sid(seed), OLD, Seal.AUTHORITY_UNREADABLE)).trips(), "HOME 的 restart-only SEALED"));
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.ACTIVE, Journal.of(permanent).withRuntime().trips(), "有 runtime 或暫占"));
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.ACTIVE, Journal.of().withRuntime().trips(), "沒有列但有 runtime 或暫占"));
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.ACTIVE, Journal.of(permanent).withReservation(permanent.sessionUuid()).trips(), "有走廊 reservation"));
        // 未確認的寫入。
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.UNCONFIRMED, Journal.of(permanent).withPending(permanent).trips(), "pending 含這一列"));
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.UNCONFIRMED, Journal.of(permanent).withPending(dormant(sid(seed), OTHER)).trips(), "pending 只含其他艙的列"));
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.UNCONFIRMED, Journal.of(permanent).withRollForward(permanent.sessionUuid()).trips(), "roll-forward 尚未確認"));
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.UNCONFIRMED, Journal.of(permanent).withQuarantine(permanent.sessionUuid()).trips(), "這一列隔離中"));
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.UNCONFIRMED, Journal.of(permanent).withQuarantine(sid(seed)).trips(), "身分不明的隔離列"));
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.UNCONFIRMED, Journal.of(permanent).withoutFlushed(permanent.sessionUuid()).trips(), "只剩 current"));
        cases.add(() -> assertEquals(TakeoverJudgment.Trips.UNCONFIRMED, Journal.of(permanent).withoutCurrent(permanent.sessionUuid()).trips(), "只剩 flushed"));
        assertAll(cases);
    }

    /**
     * M9 T14 Step 0（T13 規格 M-3，選做）：TAKEOVER／CONFIRMING 等待的字句（{@code Step.Waiting} 的 {@code what}，600 ticks 的等待 WARN 印在「正在等：」之後）在讀不到 registry 或
     * journal 時帶著原因；讀得到時不帶。
     */
    @Test
    void waitingTextCarriesTheUnreadableReason() {
        var old = List.of(new ProjectionLedger.Entry(OLD, UNIVERSE, DimensionRole.OVERWORLD, POS, Direction.NORTH, ProjectionLedger.Entry.Status.COMPLETE));
        var reason = "舊艙 " + OLD + " 的 chamber registry：java.lang.IllegalStateException: 注入：讀不到 registry";
        var takeover = ProjectionTakeover.waiting(TakeoverJudgment.Verdict.WAIT_TAKEOVER, old, List.of(reason));
        var confirming = ProjectionTakeover.waiting(TakeoverJudgment.Verdict.WAIT_CONFIRMING, old, List.of(reason));
        var readable = ProjectionTakeover.waiting(TakeoverJudgment.Verdict.WAIT_CONFIRMING, old, List.of());
        var described = "[" + OLD + "=COMPLETE]";
        assertAll(
                () -> assertEquals(ProjectionTakeover.WAIT_OLD_TRIP + "：" + described + "；讀不到的原因：" + reason, takeover, "TAKEOVER 等待帶原因"),
                () -> assertEquals(ProjectionTakeover.WAIT_UNCONFIRMED + "：" + described + "；讀不到的原因：" + reason, confirming, "CONFIRMING 等待帶原因"),
                () -> assertEquals(ProjectionTakeover.WAIT_UNCONFIRMED + "：" + described, readable, "讀得到時不帶原因"));
    }

    // ---- fixtures（比照 superposition.M7SealReleasePredicateTest） ----

    /** 判定的輸入，預設 current＝flushed。 */
    private record Journal(Map<UUID, JournalSession> current, Map<UUID, JournalSession> flushed, Map<UUID, JournalSession> pending, Set<UUID> quarantined,
            Set<UUID> rollForward, boolean runtime, Set<UUID> reserved) {
        static Journal of(JournalSession... rows) {
            var map = new LinkedHashMap<UUID, JournalSession>();
            for (var row : rows) map.put(row.sessionUuid(), row);
            return new Journal(map, new LinkedHashMap<>(map), Map.of(), Set.of(), Set.of(), false, Set.of());
        }
        Journal withPending(JournalSession row) {
            var map = new LinkedHashMap<>(current); map.put(row.sessionUuid(), row);
            return new Journal(current, flushed, map, quarantined, rollForward, runtime, reserved);
        }
        Journal withoutCurrent(UUID sid) {
            var map = new LinkedHashMap<>(current); map.remove(sid);
            return new Journal(map, flushed, pending, quarantined, rollForward, runtime, reserved);
        }
        Journal withoutFlushed(UUID sid) {
            var map = new LinkedHashMap<>(flushed); map.remove(sid);
            return new Journal(current, map, pending, quarantined, rollForward, runtime, reserved);
        }
        Journal withQuarantine(UUID sid) { return new Journal(current, flushed, pending, Set.of(sid), rollForward, runtime, reserved); }
        Journal withRollForward(UUID sid) { return new Journal(current, flushed, pending, quarantined, Set.of(sid), runtime, reserved); }
        Journal withRuntime() { return new Journal(current, flushed, pending, quarantined, rollForward, true, reserved); }
        Journal withReservation(UUID sid) { return new Journal(current, flushed, pending, quarantined, rollForward, runtime, Set.of(sid)); }
        TakeoverJudgment.Trips trips() {
            return TakeoverJudgment.trips(OLD, Map.copyOf(current), Map.copyOf(flushed), Map.copyOf(pending), quarantined, rollForward::contains, runtime,
                    reserved::contains);
        }
    }

    private static UUID sid(int[] seed) { return new UUID(0xA9, ++seed[0]); }

    private static ChamberOriginAuthority origin(UUID chamber) {
        return new ChamberOriginAuthority(chamber, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, POS, Direction.NORTH, ChamberInstanceKind.ORIGIN);
    }

    /** 已選 NEW、全員返還、無租約的 MEASURED（DORMANT）。 */
    private static SessionRecoveryRecord dormant(UUID sid, UUID chamber) {
        var people = List.of(new Participant(PLAYER, new Vec3d(12.5, 66, -39.5), Vec3d.ZERO, 0, 0, new NbtCompound(), true));
        var context = new CandidatePolicySnapshot(Identifier.of("quantumchamber:m4_v1"), 1, 1, 5, 20, 75, -1, 16384, bytes(41),
                new SourceFamilyRef.Vanilla(World.OVERWORLD, DimensionRole.OVERWORLD));
        var key = new DoorKey(sid, -2, DoorKey.DoorWallSide.POSITIVE_LATERAL);
        var candidate = new QuantumCandidate.New(new CandidateId(bytes(3)), new NewUniverseIntent(bytes(21), GeneratorProfile.VANILLA_OVERWORLD_SHARED_SEED_V1, 1, bytes(31)));
        return new SessionRecoveryRecord(sid, chamber, origin(chamber), people, List.of(), SessionState.MEASURED, false,
                SessionSemantics.LATERAL_BUFF_MAINTAINED, Optional.of(context), List.of(new CandidateLedgerEntry(key, candidate)),
                Optional.of(new CandidateSelection.Selected(key, candidate.candidateId(), PLAYER, 0, 1)));
    }

    /** DORMANT 提交塌縮之後、閘門不成立的 COLLAPSING（WAITING）。 */
    private static SessionRecoveryRecord waiting(UUID sid, UUID chamber) {
        return dormant(sid, chamber).withCollapse(SessionState.COLLAPSING, CollapseFields.committed(40, new CollapseDestination.Universe(UNIVERSE)));
    }

    /** SEALED({@code reason})；TRANSFER_RECOVERY_REQUIRED 經 PASSAGE_READY 進入。 */
    private static SessionRecoveryRecord sealed(UUID sid, UUID chamber, SealedReason reason) {
        var collapsing = waiting(sid, chamber);
        if (reason == SealedReason.TRANSFER_RECOVERY_REQUIRED) {
            var ready = collapsing.withCollapse(SessionState.PASSAGE_READY, collapsing.collapse().withPassage(50));
            return ready.withCollapse(SessionState.SEALED, ready.collapse().transferRecoveryRequired(PLAYER));
        }
        return collapsing.withCollapse(SessionState.SEALED, collapsing.collapse().sealed(reason));
    }

    /** HOME SEALED({@code seal})；TRANSFER_RECOVERY_REQUIRED 與 AUTHORITY_UNREADABLE 帶通道時間，前者另帶 RecoveryRequired。 */
    private static HomeSessionRecord home(UUID sid, UUID chamber, Seal seal) {
        boolean opened = seal == Seal.TRANSFER_RECOVERY_REQUIRED || seal == Seal.AUTHORITY_UNREADABLE;
        var selected = new Selected(new DoorKey(sid, 1, DoorKey.DoorWallSide.POSITIVE_LATERAL), PLAYER, 10);
        var home = new Home(selected, 20, opened ? 30 : -1, opened ? 1230 : -1, List.of(), seal == Seal.TRANSFER_RECOVERY_REQUIRED ? List.of(PLAYER) : List.of(),
                Optional.empty(), -1, new None(), Optional.of(seal));
        var entry = new EntryEndpoint(chamber, UNIVERSE, Identifier.of("quantumchamber", "universe/" + UNIVERSE.value() + "/overworld"), DimensionRole.OVERWORLD,
                POS, Direction.NORTH, ChamberInstanceKind.PROJECTION);
        var people = List.of(new Participant(PLAYER, Vec3d.ZERO, Vec3d.ZERO, 0, 0, new NbtCompound(), true));
        return new HomeSessionRecord(sid, chamber, origin(chamber), entry, people, List.of(), SessionState.SEALED, home, Optional.empty());
    }

    private static CandidateBytes bytes(int seed) {
        byte[] result = new byte[32]; for (int i = 0; i < result.length; i++) result[i] = (byte) (seed + i); return new CandidateBytes(result);
    }
}
