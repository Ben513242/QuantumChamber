package dev.quantumchamber.persistence;

import dev.quantumchamber.candidate.*;
import dev.quantumchamber.chamber.*;
import dev.quantumchamber.collapse.UniverseAllocationLedger;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.corridor.HomeDoorLayout;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.*;
import java.util.*;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import static dev.quantumchamber.superposition.SessionState.*;

/**
 * 從投影艙出發的旅程的不可變熱紀錄。所有欄位以同一套驗證服務 journal 與歷史。
 * <ul>
 * <li>{@code explore} 為空是 M7 列（RecordVersion 2），包含選了 HOME 之後的 M8 列（M8 spec D-2）。</li>
 * <li>{@code explore} 存在是 M8 列（RecordVersion 3，M8 spec 7.3）。一般門的選擇、目的地與封存原因都在 {@link Explore}；{@link Home#selection()} 只代表 HOME。</li>
 * </ul>
 */
public record HomeSessionRecord(UUID sessionUuid, UUID chamberUuid, ChamberOriginAuthority rootAnchor,
        EntryEndpoint entryEndpoint, List<SessionRecoveryRecord.Participant> participants,
        List<SessionRecoveryRecord.SpaceLease> spaceLeases, SessionState state, Home home, Optional<Explore> explore) implements JournalSession {
    /** SOURCE 列只會因當站權威失效而封存（M8 spec 5.2、D-32）。{@link HomeJournalBudget} 依它預留封存。 */
    static final Set<ExploreSeal> SOURCE_SEALS = Set.of(ExploreSeal.ENTRY_AUTHORITY_INVALID, ExploreSeal.AUTHORITY_CORRUPT, ExploreSeal.AUTHORITY_UNREADABLE);

    /** 沒有 {@link Explore} 的列，也就是 M7 列（M8 spec D-22）。 */
    public HomeSessionRecord(UUID sessionUuid, UUID chamberUuid, ChamberOriginAuthority rootAnchor,
            EntryEndpoint entryEndpoint, List<SessionRecoveryRecord.Participant> participants,
            List<SessionRecoveryRecord.SpaceLease> spaceLeases, SessionState state, Home home) {
        this(sessionUuid, chamberUuid, rootAnchor, entryEndpoint, participants, spaceLeases, state, home, Optional.empty());
    }
    public record EntryEndpoint(UUID chamberUuid, UniverseId universeId, Identifier worldKey, DimensionRole role,
            BlockPos controllerPos, Direction facing, ChamberInstanceKind instanceKind) {
        public EntryEndpoint {
            Objects.requireNonNull(chamberUuid); Objects.requireNonNull(universeId); Objects.requireNonNull(worldKey);
            controllerPos = controllerPos.toImmutable();
            check(role == DimensionRole.OVERWORLD && instanceKind == ChamberInstanceKind.PROJECTION
                    && facing.getAxis().isHorizontal(), "投影端點");
        }
    }
    public sealed interface Selection permits Unselected, Selected {}
    public record Unselected() implements Selection {}
    public record Selected(DoorKey doorKey, UUID selectedBy, long selectedAtGameTime) implements Selection {}
    public enum RootReason { ROOT_DISABLED, ROOT_INVALID_STRUCTURE, ROOT_DESTROYED, ROOT_IDENTITY_MISMATCH }
    /** 封存原因的聯集（M8 spec 7.1）：M7 列與 HOME 列是 {@link Seal}，一般門列是 {@link ExploreSeal}；兩者不互轉。 */
    public sealed interface SealCause permits Seal, ExploreSeal {
        String name();
        /** 永久原因：沒有 SEALED→COLLAPSING 的邊，也不結案。 */
        boolean permanent();
        default boolean unreadable() { return this == Seal.AUTHORITY_UNREADABLE || this == ExploreSeal.AUTHORITY_UNREADABLE; }
        default boolean transferRecovery() { return this == Seal.TRANSFER_RECOVERY_REQUIRED || this == ExploreSeal.TRANSFER_RECOVERY_REQUIRED; }
    }
    public enum Seal implements SealCause {
        ENTRY_AUTHORITY_INVALID, AUTHORITY_CORRUPT, AUTHORITY_UNREADABLE, TRANSFER_RECOVERY_REQUIRED;
        @Override public boolean permanent() { return this != AUTHORITY_UNREADABLE; }
    }
    /** {@code PREPARE_TIMEOUT} 是 M9 追加的（M9 spec 7.2、D-4）：一般門 UNIVERSE 列的準備逾時；1.3.3 S11／S19 起也用於選門之後等待到期的取消（一般門列與 HOME 列）。 */
    public enum CloseReason { ALL_CROSSED, EXPIRED, PARTICIPANT_CLOSED, ENTRY_STOPPED, RESTART_CLOSED,
        ROOT_DISABLED, ROOT_INVALID_STRUCTURE, ROOT_DESTROYED, ROOT_IDENTITY_MISMATCH, PREPARE_TIMEOUT }
    public enum DoorGoal { OPEN, CLOSE_IF_CLEAR_ELSE_OPEN }
    public enum Phase { PREPARE, PASSAGE }
    public enum Signal { LOW, DISABLED, INVALID }
    public sealed interface Evidence permits AllCrossed, Expired, ParticipantClosed, EntryStopped, RestartClosed, RootStop, PrepareTimedOut {}
    public record AllCrossed() implements Evidence {}
    public record Expired(long observedAtGameTime) implements Evidence {}
    public record ParticipantClosed(UUID actor, Phase phase, long observedAtGameTime) implements Evidence {}
    public record EntryStopped(Signal signal, long observedAtGameTime) implements Evidence {}
    public record RestartClosed(UUID startupInstanceUuid, long observedAtGameTime) implements Evidence {}
    public record RootStop(RootReason reason, long observedAtGameTime) implements Evidence {}
    /** 準備逾時的觀察時間（M9 spec 7.2）：編碼為 {@code {Kind:"PREPARE_TIMEOUT",ObservedAtGameTime:long}}。 */
    public record PrepareTimedOut(long observedAtGameTime) implements Evidence {}
    public sealed interface CloseIntent permits None, Close {}
    public record None() implements CloseIntent {}
    public record Close(CloseReason reason, long closedAtGameTime, DoorGoal doorGoal, Evidence evidence) implements CloseIntent {}
    public record Home(Selection selection, long committedAtGameTime, long passageOpenedAtGameTime,
            long passageExpiresAtGameTime, List<UUID> crossed, List<UUID> recoveryRequired, Optional<RootReason> stopReason,
            long stoppedAtGameTime, CloseIntent closeIntent, Optional<Seal> sealedReason) {
        public Home {
            Objects.requireNonNull(selection); Objects.requireNonNull(stopReason);
            Objects.requireNonNull(closeIntent); Objects.requireNonNull(sealedReason);
            crossed = List.copyOf(crossed); recoveryRequired = List.copyOf(recoveryRequired);
        }
        /** PASSAGE_READY→COLLAPSING（1.5.0 P5，開服時）：清掉 opened／expires。有人穿過的不能退回，由 {@link #edge} 擋下。 */
        public Home withoutPassage() {
            return new Home(selection, committedAtGameTime, -1, -1, crossed, recoveryRequired, stopReason, stoppedAtGameTime, closeIntent, sealedReason);
        }
        public Home withClose(CloseIntent intent) {
            return new Home(selection, committedAtGameTime, passageOpenedAtGameTime, passageExpiresAtGameTime,
                    crossed, recoveryRequired, stopReason, stoppedAtGameTime, intent, sealedReason);
        }
    }
    /** 一般門列的封存原因（M8 spec 5.6、D-23）。M7 的 {@link Seal} 不加值。 */
    public enum ExploreSeal implements SealCause {
        ALLOCATION_IO_FAILED(false, false), PROJECTION_FAILED(false, false),
        MATERIALIZE_FAILED(false, true), AUTHORITY_UNREADABLE(false, true),
        EXISTING_INELIGIBLE(true, false), AUTHORITY_CORRUPT(true, false), PROJECTION_CONFLICT(true, false), ENTRY_AUTHORITY_INVALID(true, false),
        TRANSFER_RECOVERY_REQUIRED(true, false);

        private final boolean permanent, restartOnly;
        ExploreSeal(boolean permanent, boolean restartOnly) { this.permanent = permanent; this.restartOnly = restartOnly; }
        @Override public boolean permanent() { return permanent; }
        /** 只在重啟之後重試，每個 server instance 一次（比照 M5 {@code SealedReason}）。永久原因一律為假。 */
        public boolean restartOnly() { return restartOnly; }
    }
    /** 一般門旅程的目的地：在 MEASURED→COLLAPSING 那一筆寫入，之後不變（M8 spec 7.3）。 */
    public sealed interface Destination {
        record None() implements Destination {}
        record Source() implements Destination {}
        record Universe(UniverseId id) implements Destination {
            public Universe { Objects.requireNonNull(id); }
        }
        /** 被選中的候選唯一合法的目的地；NEW 是 AllocationToken 的推導值（M5 spec §7.2）。 */
        static Destination of(QuantumCandidate candidate) {
            return switch (candidate) {
                case QuantumCandidate.Source ignored -> new Source();
                case QuantumCandidate.Existing existing -> new Universe(existing.universeId());
                case QuantumCandidate.New fresh -> new Universe(UniverseAllocationLedger.deriveUniverseId(fresh.intent().allocationToken()));
            };
        }
    }
    /**
     * M8 列的候選與一般門資料（M8 spec 7.3）。這裡驗只看自己就能判斷的規則，要看外層欄位的在 {@link HomeSessionRecord#validateExplore}。
     * ledger 一律排成 canonical 順序（station、wall side），與舊候選列相同。
     */
    public record Explore(CandidatePolicySnapshot candidateContext, List<CandidateLedgerEntry> candidateLedger, CandidateSelection candidateSelection,
            Destination destination, Optional<ExploreSeal> sealedReason) {
        public Explore {
            Objects.requireNonNull(candidateSelection); Objects.requireNonNull(destination); Objects.requireNonNull(sealedReason);
            // isM6 的 policy 已固定 PolicyId、schema 2、權重、容量 4096 與 FamilyCapabilityVersion 0（CandidatePolicySnapshot）。
            // 這種列從 policy 3 開始才有。
            check(candidateContext.isM6() && candidateContext.policyVersion() >= 3, "候選 policy");
            candidateLedger = candidateLedger.stream().sorted(SessionRecoveryRecord.LEDGER_ORDER).toList();
            check(candidateLedger.size() <= candidateContext.maxCandidateEntries(), "候選容量");
            var doors = new HashSet<DoorKey>(); var ids = new HashSet<CandidateId>();
            for (var entry : candidateLedger) {
                check(doors.add(entry.doorKey()) && ids.add(entry.candidate().candidateId()), "重複候選");
                if (entry.candidate() instanceof QuantumCandidate.New fresh) check(fresh.intent().isM6()
                        && fresh.intent().policyVersion() == candidateContext.policyVersion()
                        && fresh.intent().familyCapabilityVersion() == candidateContext.familyCapabilityVersion(), "NEW intent 與 context 不符");
            }
            if (candidateSelection instanceof CandidateSelection.Selected s) check(candidateLedger.size() == 1 && candidateLedger.getFirst().doorKey().equals(s.doorKey())
                    && candidateLedger.getFirst().candidate().candidateId().equals(s.candidateId()), "選定後只保留被選中的候選");
        }
        public Explore withLedger(List<CandidateLedgerEntry> ledger) { return new Explore(candidateContext, ledger, candidateSelection, destination, sealedReason); }
        /** 選定之前，ledger 必須先以 {@link #withLedger} 縮成被選中的那一筆。 */
        public Explore withSelection(CandidateSelection selection) { return new Explore(candidateContext, candidateLedger, selection, destination, sealedReason); }
        public Explore withDestination(Destination target) { return new Explore(candidateContext, candidateLedger, candidateSelection, target, sealedReason); }
        public Explore withSealedReason(Optional<ExploreSeal> reason) { return new Explore(candidateContext, candidateLedger, candidateSelection, destination, reason); }
    }

    public HomeSessionRecord {
        Objects.requireNonNull(sessionUuid); Objects.requireNonNull(chamberUuid); Objects.requireNonNull(state); Objects.requireNonNull(explore);
        check(rootAnchor.role() == DimensionRole.OVERWORLD && rootAnchor.worldKey().equals(World.OVERWORLD.getValue())
                && rootAnchor.instanceKind() == ChamberInstanceKind.ORIGIN && chamberUuid.equals(rootAnchor.chamberUuid())
                && chamberUuid.equals(entryEndpoint.chamberUuid()) && rootAnchor.facing() == entryEndpoint.facing()
                && rootAnchor.controllerPos().equals(entryEndpoint.controllerPos()), "來源與投影身分");
        participants = List.copyOf(participants); spaceLeases = List.copyOf(spaceLeases);
        Set<UUID> people = new HashSet<>();
        check(!participants.isEmpty() && participants.size() <= 25, "人數");
        for (var p : participants) check(people.add(p.playerUuid()), "重複玩家");
        Set<Integer> slots = new HashSet<>();
        check(spaceLeases.size() <= 64,"租約上限");
        for (var l : spaceLeases) check(slots.add(l.slotId()), "重複租約");
        dev.quantumchamber.corridor.SlotAllocator.validateSavedLeases(spaceLeases);
        boolean allReturned = participants.stream().allMatch(SessionRecoveryRecord.Participant::returned);
        check(!spaceLeases.isEmpty() || state.retainsReceipt() && allReturned, "空租約");
        // HOME 的選擇在 Home.Selection，一般門的在 Explore；兩者互斥（M8 spec 7.1）。
        check(explore.isEmpty() || home.selection() instanceof Unselected, "選了 HOME 的列不得帶 Explore");
        check(state.retainsReceipt() == (home.selection() instanceof Selected || generalDoor(explore) != null), "選擇與狀態");
        if (home.selection() instanceof Selected s) {
            // T5-4 Step 0（T5-1 審查 M-2）：固定選門與走廊幾何同一個來源（HomeDoorLayout.key）。
            check(HomeDoorLayout.key(sessionUuid).equals(s.doorKey())
                    && people.contains(s.selectedBy()) && s.selectedAtGameTime() >= 0, "固定選門");
        }
        long selected = selectedAt(home, explore);
        boolean committed = state == COLLAPSING || state == PASSAGE_READY || state == SEALED;
        check(committed ? home.committedAtGameTime() >= selected : home.committedAtGameTime() == -1, "提交時間");
        boolean opened = home.passageOpenedAtGameTime() >= 0;
        check(opened ? (state == PASSAGE_READY || state == SEALED) && home.passageOpenedAtGameTime() >= home.committedAtGameTime()
                && home.passageExpiresAtGameTime() == Math.addExact(home.passageOpenedAtGameTime(), 1200)
                : home.passageOpenedAtGameTime() == -1 && home.passageExpiresAtGameTime() == -1 && state != PASSAGE_READY,
                "通道時間");
        check((state != PASSAGE_READY && state != SEALED) || allReturned && spaceLeases.isEmpty(), "未清理的通道");
        check(explore.isEmpty() || home.sealedReason().isEmpty(), "M8 列的 Home.SealedReason 必須為空");
        var cause = sealCause(home, explore); boolean unreadable = cause.filter(SealCause::unreadable).isPresent();
        check(cause.isPresent() == (state == SEALED), "封存原因");
        check(people.containsAll(home.crossed()) && new HashSet<>(home.crossed()).size() == home.crossed().size()
                && (opened || home.crossed().isEmpty()), "跨越者");
        boolean recovery = cause.filter(SealCause::transferRecovery).isPresent();
        check(recovery ? opened && home.recoveryRequired().size() == 1 && people.contains(home.recoveryRequired().getFirst())
                && !home.crossed().contains(home.recoveryRequired().getFirst()) : home.recoveryRequired().isEmpty(), "移動恢復");
        check(home.stopReason().isEmpty() || state!=SEALED || unreadable, "永久封存與原艙停止互斥");
        check(home.stopReason().isPresent() ? selected >= 0 && home.stoppedAtGameTime() >= selected
                : home.stoppedAtGameTime() == -1, "停止時間");
        if (explore.isPresent()) validateExplore(sessionUuid, entryEndpoint, people, state, home, explore.get());
        if (home.closeIntent() instanceof Close close)
            validateClose(state, home, explore, people, allReturned && spaceLeases.isEmpty(), selected, unreadable, close);
    }

    /** 已選 HOME 門。這些列都沒有 {@link Explore}。 */
    public boolean homeSelected() { return home.selection() instanceof Selected; }
    /** 已選 HOME 門或一般門。 */
    public boolean selected() { return homeSelected() || generalDoor(explore) != null; }
    /** 選定的時間：HOME 取 {@link Home#selection()}，一般門取 {@link Explore#candidateSelection()}；未選定是 -1。 */
    public long selectedAtGameTime() { return selectedAt(home, explore); }

    /** 封存原因；不是 SEALED 時為空。一般門列的 {@link Home#sealedReason()} 一律是空的，所以讀封存原因都要經這裡或下面四個方法。 */
    public Optional<SealCause> sealCause() { return sealCause(home, explore); }
    public boolean sealIsUnreadable() { return sealCause().filter(SealCause::unreadable).isPresent(); }
    public boolean sealIsTransferRecovery() { return sealCause().filter(SealCause::transferRecovery).isPresent(); }
    /** M7 列是 AUTHORITY_UNREADABLE 以外的原因；一般門列見 {@link ExploreSeal}（M8 spec 5.6）。 */
    public boolean sealIsPermanent() { return sealCause().filter(SealCause::permanent).isPresent(); }
    /** SEALED 而且不是 AUTHORITY_UNREADABLE：不能結案。一般門列的可重試封存也在內，由重試處理（M8 spec 7.1）。 */
    public boolean sealBlocksClose() { return state == SEALED && !sealIsUnreadable(); }

    // 建構子驗證時欄位還沒有指定，所以與上面的方法共用收參數的版本。
    /** 已選的一般門；沒有時為 null。 */
    private static CandidateSelection.Selected generalDoor(Optional<Explore> explore) {
        return explore.map(Explore::candidateSelection).orElse(null) instanceof CandidateSelection.Selected door ? door : null;
    }
    private static long selectedAt(Home home, Optional<Explore> explore) {
        if (home.selection() instanceof Selected s) return s.selectedAtGameTime();
        var door = generalDoor(explore);
        return door == null ? -1 : door.selectedAtGameTime();
    }
    private static Optional<SealCause> sealCause(Home home, Optional<Explore> explore) {
        return explore.isPresent() ? explore.get().sealedReason().map(SealCause.class::cast) : home.sealedReason().map(SealCause.class::cast);
    }

    /** M8 列中要看外層欄位的規則（M8 spec 7.3）。{@code Home} 其餘的欄位沿 M7 對應狀態的規則，由建構子與 {@link #validateClose} 驗。 */
    private static void validateExplore(UUID sid, EntryEndpoint entry, Set<UUID> people, SessionState state, Home home, Explore e) {
        check(e.candidateContext().sourceFamilyRef().equals(new SourceFamilyRef.Catalog(entry.universeId(), DimensionRole.OVERWORLD)), "候選來源不是當站");
        var homeDoor = HomeDoorLayout.key(sid);
        for (var candidate : e.candidateLedger()) {
            check(candidate.doorKey().sessionUuid().equals(sid), "候選門不屬於這個 session");
            check(!candidate.doorKey().equals(homeDoor), "HOME 門不得是候選");
        }
        if (e.candidateSelection() instanceof CandidateSelection.Selected s) check(people.contains(s.selectedBy()), "一般門的選門者");
        // 塌縮狀態一定已選定（上面的「選擇與狀態」），所以 ledger 恰有被選中的那一筆。
        check(e.destination().equals(state.collapseState() ? Destination.of(e.candidateLedger().getFirst().candidate()) : new Destination.None()), "目的地");
        // 一般門旅程不受原艙 A 影響：沒有 StopReason，也就沒有 ROOT_* 的結案（M8 spec 5.5）。
        check(home.stopReason().isEmpty(), "一般門列不接受原艙停止");
        if (e.destination() instanceof Destination.Source) check(home.passageOpenedAtGameTime() == -1 && home.closeIntent() instanceof None
                && (e.sealedReason().isEmpty() || SOURCE_SEALS.contains(e.sealedReason().get())), "SOURCE 列不開通道、不結案，只因當站權威封存");
    }

    /**
     * CLOSE 與收據共用的原因驗證表（M7 spec §9.2；M9 spec 7.2 加 {@code PREPARE_TIMEOUT}）。{@code explore} 只用來分辨 M7 列與一般門列。
     * <p>{@code PREPARE_TIMEOUT} 在這裡只多核「state＝COLLAPSING」（1.3.3 S19 起不再要求有 Explore：HOME 列的等待到期也用它，StopReason 空由「結案停止原因」保證）「證據是 {@code PrepareTimedOut}」「ClosedAt ≥ ObservedAt ≥ CommittedAt」；M9 spec 7.2 其餘的條件由建構子既有的
     * 檢查保證：已選（「選擇與狀態」）、全員返還與 lease 空（本方法的「結案來源」）、RecoveryRequired 空（「移動恢復」）、StopReason 空（{@link #validateExplore}）、
     * timing −1 與 Crossed 空（「通道時間」「跨越者」）、DoorGoal＝OPEN（「結案門目標」）、目的地是 UNIVERSE（塌縮狀態的目的地只會是 SOURCE 或 UNIVERSE，
     * 而 SOURCE 列不得有 CLOSE，見 {@link #validateExplore}）。
     */
    private static void validateClose(SessionState state, Home h, Optional<Explore> explore, Set<UUID> people, boolean cleaned, long selected,
            boolean unreadable, Close c) {
        check(cleaned && selected >= 0 && h.recoveryRequired().isEmpty() && (state != SEALED || unreadable), "結案來源");
        long closed = c.closedAtGameTime(), opened = h.passageOpenedAtGameTime(), committed = h.committedAtGameTime();
        check(closed >= selected && closed >= opened && closed >= committed, "結案時序");
        check(c.doorGoal() == (c.reason() == CloseReason.PARTICIPANT_CLOSED ? DoorGoal.CLOSE_IF_CLEAR_ELSE_OPEN : DoorGoal.OPEN), "結案門目標");
        boolean root = c.evidence() instanceof RootStop;
        check(root == h.stopReason().isPresent(), "結案停止原因");
        boolean valid = switch (c.reason()) {
            case ALL_CROSSED -> state == PASSAGE_READY && c.evidence() instanceof AllCrossed && h.crossed().size() == people.size();
            case EXPIRED -> state == PASSAGE_READY && c.evidence() instanceof Expired e
                    && between(e.observedAtGameTime(), h.passageExpiresAtGameTime(), closed);
            case PARTICIPANT_CLOSED -> c.evidence() instanceof ParticipantClosed e && people.contains(e.actor())
                    && ((state == COLLAPSING && e.phase() == Phase.PREPARE) || (state == PASSAGE_READY && e.phase() == Phase.PASSAGE))
                    && between(e.observedAtGameTime(), Math.max(committed, opened), closed);
            case ENTRY_STOPPED -> state == PASSAGE_READY && c.evidence() instanceof EntryStopped e
                    && e.signal() != null && between(e.observedAtGameTime(), opened, closed);
            case RESTART_CLOSED -> (state == PASSAGE_READY || state == SEALED) && opened >= 0
                    && c.evidence() instanceof RestartClosed e && e.startupInstanceUuid() != null
                    && between(e.observedAtGameTime(), opened, closed);
            case ROOT_DISABLED, ROOT_DESTROYED, ROOT_INVALID_STRUCTURE, ROOT_IDENTITY_MISMATCH ->
                    c.evidence() instanceof RootStop e && e.reason() == h.stopReason().orElse(null)
                    && c.reason().name().equals(e.reason().name()) && e.observedAtGameTime() == h.stoppedAtGameTime()
                    && closed >= h.stoppedAtGameTime();
            // 1.3.3 S19：回家旅程的等待到期也用這個原因，所以不再要求有 Explore（M7 列也接受）；其餘條件不變。1.3.2 以前的版本讀到帶這種結案的 M7 列會拒絕。
            case PREPARE_TIMEOUT -> state == COLLAPSING && c.evidence() instanceof PrepareTimedOut e
                    && between(e.observedAtGameTime(), committed, closed);
        };
        check(valid, "結案原因與證據");
    }

    /**
     * 只准單一欄位群或狀態邊前進；來源順序、已選內容及時間均沿用。M8 列的 {@link Explore} 也逐欄比較，欄名加上 {@code Explore.}（M8 spec 7.3）：
     * ledger 只在 SUPERPOSITION 的候選追加（restore CAS）增加，只在選一般門的邊減少（{@link #selectEdge}）。
     */
    static boolean edge(HomeSessionRecord a, HomeSessionRecord b, boolean restore) {
        if(!a.sessionUuid.equals(b.sessionUuid) || !a.chamberUuid.equals(b.chamberUuid)
                || !a.rootAnchor.equals(b.rootAnchor) || !a.entryEndpoint.equals(b.entryEndpoint)
                || !SessionRecoveryRecord.sameParticipantSources(a.participants,b.participants)
                || a.home.closeIntent instanceof Close) return false;
        var old=HomeJournalCodec.encode(a); var next=HomeJournalCodec.encode(b);
        if(old.equals(next)) return false;
        var changes=new HashSet<String>();
        for(var key:old.getKeys()) if(!key.equals("Home") && !old.get(key).equals(next.get(key))) changes.add(key);
        var from=old.getCompound("Home"); var to=next.getCompound("Home");
        for(var key:from.getKeys()) if(!from.get(key).equals(to.get(key))) changes.add(key);
        if(a.explore.isPresent() && b.explore.isPresent()) {
            changes.remove("Explore");
            var was=old.getCompound("Explore"); var now=next.getCompound("Explore");
            for(var key:was.getKeys()) if(!was.get(key).equals(now.get(key))) changes.add("Explore."+key);
        }
        var h=a.home; String seal=a.explore.isPresent() ? "Explore.SealedReason" : "SealedReason";
        if(a.state==b.state) {
            if(a.state==SEALED && !a.sealIsUnreadable()) return false;
            if(restore) return a.state==SUPERPOSITION && changes.equals(Set.of("Explore.CandidateLedger"))
                    && new HashSet<>(b.explore.orElseThrow().candidateLedger()).containsAll(a.explore.orElseThrow().candidateLedger());
            if(changes.equals(Set.of("StopReason","StoppedAtGameTime")))
                return h.stopReason.isEmpty() && (a.state!=SEALED || a.sealIsUnreadable());
            if(changes.equals(Set.of("CloseIntent"))) return b.home.closeIntent instanceof Close;
            if(changes.equals(Set.of("SpaceLeases"))) {
                if(a.state==ARMING || a.state==SUPERPOSITION) return true;
                return b.spaceLeases.isEmpty() && (a.state==MEASURED || a.state==COLLAPSING);
            }
            if(changes.equals(Set.of("Participants"))) {
                if(a.state!=RETURNING && a.state!=MEASURED && a.state!=COLLAPSING) return false;
                int count=0;
                for(int i=0;i<a.participants.size();i++) {
                    var was=a.participants.get(i); var now=b.participants.get(i);
                    if(!was.playerUuid().equals(now.playerUuid()) || was.returned() && !now.returned()) return false;
                    if(!was.returned() && now.returned()) count++;
                }
                return count==1;
            }
            if(changes.equals(Set.of("Crossed"))) return a.state==PASSAGE_READY && h.stopReason.isEmpty()
                    && b.home.crossed.size()==h.crossed.size()+1 && b.home.crossed.subList(0,h.crossed.size()).equals(h.crossed);
            return false;
        }
        if(!restore) return b.state==SEALED && (a.state==COLLAPSING || a.state==PASSAGE_READY)
                && h.stopReason.isEmpty() && (changes.equals(Set.of("State",seal))
                || changes.equals(Set.of("State",seal,"RecoveryRequired")));
        if(h.stopReason.isPresent()) return false;
        return switch(a.state) {
            case ARMING -> (b.state==SUPERPOSITION || b.state==RETURNING) && changes.equals(Set.of("State"));
            case SUPERPOSITION -> b.state==RETURNING && changes.equals(Set.of("State"))
                    || b.state==MEASURED && (a.explore.isEmpty() ? changes.equals(Set.of("State","Selection")) : selectEdge(a.explore.get(),b,changes));
            case MEASURED -> b.state==COLLAPSING && changes.equals(a.explore.isEmpty() ? Set.of("State","CommittedAtGameTime")
                    : Set.of("State","CommittedAtGameTime","Explore.Destination"));
            case COLLAPSING -> b.state==PASSAGE_READY && changes.equals(Set.of("State","PassageOpenedAtGameTime","PassageExpiresAtGameTime"));
            // 1.5.0 P5（開服時）：沒有人穿過的通道退回準備中；已結案的在最上面、原艙已停止的在 switch 之前擋下。
            case PASSAGE_READY -> b.state==COLLAPSING && h.crossed.isEmpty()
                    && changes.equals(Set.of("State","PassageOpenedAtGameTime","PassageExpiresAtGameTime"));
            // 非永久的原因可以重試：M7 列只有 AUTHORITY_UNREADABLE，一般門列見 M8 spec 5.6。曾 READY 的都不重開。
            case SEALED -> b.state==COLLAPSING && !a.sealIsPermanent() && h.passageOpenedAtGameTime==-1 && changes.equals(Set.of("State",seal));
            default -> false;
        };
    }
    /**
     * M8 列的兩條選擇邊（M8 spec 7.3）。選 HOME 移除 Explore，兩個版本欄改回 M7 的值，之後就是 M7 列（D-2）。選一般門把 ledger 縮成上一份裡被選中的那一筆
     * （D-3；恰好一筆由 {@link Explore} 驗）；上一份本來就只有那一筆時，ledger 沒有變更。
     */
    private static boolean selectEdge(Explore from, HomeSessionRecord b, Set<String> changes) {
        if(b.explore.isEmpty()) return changes.equals(Set.of("RecordVersion","TravelCapabilityVersion","State","Selection","Explore"));
        return (changes.equals(Set.of("State","Explore.CandidateSelection"))
                || changes.equals(Set.of("State","Explore.CandidateSelection","Explore.CandidateLedger")))
                && from.candidateLedger().containsAll(b.explore.get().candidateLedger());
    }
    private static boolean between(long value, long min, long max) { return value >= min && value <= max; }
    static void check(boolean valid, String field) {
        if (!valid) throw new IllegalArgumentException("HOME 資料不合法：" + field);
    }
    // ---- 同一列換欄位：一律保留 Explore（M8 spec 7.1、D-22）。8 參數建構子只用來建立沒有 Explore 的列。 ----
    public HomeSessionRecord withState(SessionState next) { return with(participants, spaceLeases, next, home, explore); }
    public HomeSessionRecord withLeases(List<SessionRecoveryRecord.SpaceLease> leases) { return with(participants, leases, state, home, explore); }
    public HomeSessionRecord withProgress(List<SessionRecoveryRecord.Participant> people) { return with(people, spaceLeases, state, home, explore); }
    /** Explore 不變，所以一般門列只有開通道、跨越與結案（{@link #withClose}）用它；提交、封存與重試要同時改 Explore，用 {@link #withExplore}。 */
    public HomeSessionRecord withHome(SessionState next, Home fields) { return with(participants, spaceLeases, next, fields, explore); }
    public HomeSessionRecord withClose(CloseIntent intent) { return withHome(state, home.withClose(intent)); }
    /** 一筆寫入同時換狀態、Home 與 Explore：候選追加、選一般門、提交、封存與重試。 */
    public HomeSessionRecord withExplore(SessionState next, Home fields, Explore value) { return with(participants, spaceLeases, next, fields, Optional.of(value)); }
    private HomeSessionRecord with(List<SessionRecoveryRecord.Participant> people, List<SessionRecoveryRecord.SpaceLease> leases, SessionState next, Home fields,
            Optional<Explore> value) {
        return new HomeSessionRecord(sessionUuid, chamberUuid, rootAnchor, entryEndpoint, people, leases, next, fields, value);
    }
}
