package dev.quantumchamber.candidate;

import dev.quantumchamber.collapse.CollapseBackoff;
import dev.quantumchamber.persistence.HomeJournalBudget.CapacityExceeded;
import dev.quantumchamber.corridor.ChosenDoorLayout;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.corridor.HomeDoorLayout;
import dev.quantumchamber.persistence.FailureText;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.UniverseId;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;

/** 候選 journal 的 checked 提交入口；不處理實體門與世界物化。 */
public final class CandidateLedgerService {
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("quantumchamber");
    private static final int MAX_NEW_ENTRIES = 256;
    private static final Comparator<DoorKey> KEY_ORDER = Comparator.comparingLong(DoorKey::logicalStationIndex)
            .thenComparing(DoorKey::wallSide);
    public enum BatchFailure { NONE, OTHER, UNKNOWN_SOURCE_PRESET }
    /** 只有來源preset辨識的精確空值使用此型別；不涵蓋provider或IO失敗。 */
    public static final class UnknownSourcePresetException extends IllegalStateException {
        public UnknownSourcePresetException() { super("不支援來源 preset，禁止 NEW"); }
    }
    public record CandidateBatchResult(List<DoorKey> committedKeys, boolean sessionFailed, BatchFailure failure) {
        public CandidateBatchResult(List<DoorKey> keys, boolean failed) { this(keys,failed,failed?BatchFailure.OTHER:BatchFailure.NONE); }
        public CandidateBatchResult {
            committedKeys = List.copyOf(committedKeys);Objects.requireNonNull(failure);
            if(sessionFailed==(failure==BatchFailure.NONE))throw new IllegalArgumentException("batch失敗型別不一致");
        }
    }
    /**
     * COMMIT_FAILED：checked 提交已嘗試但失敗；未 checked authority 已由本 owner 還原或隔離（兩者都失敗時記 ERROR，由 recovery tick 隔離），
     * caller 必須標記 session failure。
     */
    public enum SelectionOutcome { SELECTED, ALREADY_SELECTED, NOT_SELECTABLE, REJECTED, COMMIT_FAILED }

    interface JournalPort {
        Map<UUID, SessionRecoveryRecord> flushedRecords();
        SessionRecoveryRecord currentRecord(UUID sessionUuid);
        void put(SessionRecoveryRecord record);
        void flush();
        boolean abortUnchecked(SessionRecoveryRecord expected);
        /** abort 本身失敗時，以隔離 fail-closed 停住該 session。 */
        boolean quarantine(UUID sessionUuid);
    }
    /** 已完成 CAS 還原／隔離並記錄 root cause 的提交失敗。 */
    private static final class CommitFailure extends RuntimeException {
        CommitFailure(Throwable cause) { super(cause.getMessage(), cause, false, false); }
    }
    /** {@code universesFull}：宇宙已達全服上限，這一批不再有新宇宙（{@link UniverseLimit}）。 */
    record CandidateInputs(CandidateResolver resolver, UniverseDiscoveryState discovery,
            java.util.function.Function<SourceFamilyRef, SourceGenerationSnapshot> source, boolean universesFull) {
        CandidateInputs(CandidateResolver resolver, UniverseDiscoveryState discovery) {
            this(resolver, discovery, ignored -> { throw new IllegalStateException("M6 source 未接線"); });
        }
        CandidateInputs(CandidateResolver resolver, UniverseDiscoveryState discovery,
                java.util.function.Function<SourceFamilyRef, SourceGenerationSnapshot> source) {
            this(resolver, discovery, source, false);
        }
    }
    @FunctionalInterface interface InputsLoader { CandidateInputs load() throws IOException; }

    public CandidateBatchResult commitCandidates(MinecraftServer server, UUID sessionUuid, List<DoorKey> completeKeys) {
        return commitCandidates(server, sessionUuid, completeKeys, Optional.empty());
    }
    /** {@code chosen}：這一趟的指定門（{@link ChosenDoorLayout}）通往的宇宙（1.7.0 S1）；同一趟每一批都要相同。 */
    public CandidateBatchResult commitCandidates(MinecraftServer server, UUID sessionUuid, List<DoorKey> completeKeys, Optional<UniverseId> chosen) {
        CandidateBatchResult result;
        try {
            result = commitCandidates(journal(server), () -> requireServerThread(server), () -> inputs(server), sessionUuid, completeKeys, chosen);
        } catch (RuntimeException exception) {
            LOGGER.warn("候選 batch 無法進入 checked 提交，session={} 將安全返還：{}", sessionUuid, FailureText.describe(exception));
            return failedBatch();
        }
        // 通知必須在上方catch之外；正常返回才表示exact owner已實際設旗標。
        if(result.failure()==BatchFailure.UNKNOWN_SOURCE_PRESET) {
            var state=SessionRecoveryState.get(server);
            var record=state.flushedRecords().get(sessionUuid);
            if(record==null || !record.equals(state.records().get(sessionUuid)))throw new IllegalStateException("未知preset通知缺少exact checked record");
            dev.quantumchamber.chamber.ChamberSessions.gateway().onUnknownSourcePreset(server,record);
        }
        return result;
    }
    public SelectionOutcome trySelect(MinecraftServer server, UUID sessionUuid, DoorKey doorKey, UUID playerUuid, long gameTime) {
        try {
            return trySelect(journal(server), () -> requireServerThread(server), sessionUuid, doorKey, playerUuid, gameTime);
        } catch (RuntimeException exception) {
            LOGGER.debug("側門選擇在提交前拒絕，session={}：{}", sessionUuid, FailureText.describe(exception));
            return SelectionOutcome.REJECTED;
        }
    }
    CandidateBatchResult commitCandidates(JournalPort journal, Runnable threadGuard, InputsLoader inputs,
            UUID sessionUuid, List<DoorKey> completeKeys) {
        return commitCandidates(journal, threadGuard, inputs, sessionUuid, completeKeys, Optional.empty());
    }
    CandidateBatchResult commitCandidates(JournalPort journal, Runnable threadGuard, InputsLoader inputs,
            UUID sessionUuid, List<DoorKey> completeKeys, Optional<UniverseId> chosen) {
        try {
            threadGuard.run();
            var previous = candidateRecord(journal, sessionUuid);
            if (previous.state() != SessionState.SUPERPOSITION
                    || !(previous.candidateSelection().orElseThrow() instanceof CandidateSelection.Selectable)) return failedBatch();
            var requested = new TreeSet<DoorKey>(KEY_ORDER);
            for (var key : completeKeys) {
                if (!sessionUuid.equals(key.sessionUuid())) throw new IllegalArgumentException("DoorKey session 不符");
                requested.add(key);
            }
            var existing = new HashSet<DoorKey>();
            previous.candidateLedger().forEach(entry -> existing.add(entry.doorKey()));
            var missing = requested.stream().filter(key -> !existing.contains(key)).limit(MAX_NEW_ENTRIES).toList();
            if (missing.isEmpty()) return committedKeys(previous, requested);
            var context = previous.candidateContext().orElseThrow();
            if (previous.candidateLedger().size() + missing.size() > context.maxCandidateEntries()) return failedBatch();
            var loaded = inputs.load();
            var pool = loaded.discovery().eligibleSnapshot(context.discoveryWatermark(), context.sourceFamilyRef());
            var ledger = new ArrayList<>(previous.candidateLedger());
            for (var key : missing) ledger.add(new CandidateLedgerEntry(key, candidate(loaded, key, context, pool,
                    () -> loaded.source().apply(context.sourceFamilyRef()), chosen)));
            var next = copy(previous, ledger, previous.candidateSelection().orElseThrow(), previous.state());
            try { return committedKeys(commitChecked(journal, previous, next), requested); }
            catch(CapacityExceeded pending) {
                // 舊門保留已確認的發佈權；漏掉的新 key 由既有每 tick 的批次重新提出。
                return committedKeys(previous,requested);
            }
        } catch (CommitFailure alreadyLogged) {
            return failedBatch();
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("候選 batch 無法 checked 提交，session={} 將安全返還：{}", sessionUuid, FailureText.describe(exception));
            var seen=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Throwable,Boolean>());
            for(Throwable cause=exception;cause!=null && seen.add(cause);cause=cause.getCause()) {
                if(cause instanceof UnknownSourcePresetException)return new CandidateBatchResult(List.of(),true,BatchFailure.UNKNOWN_SOURCE_PRESET);
            }
            return failedBatch();
        }
    }

    /** 一扇門的候選：指定門通往指定的宇宙，其他照 policy 抽。 */
    private static QuantumCandidate candidate(CandidateInputs loaded, DoorKey key, CandidatePolicySnapshot context, List<UniverseDiscoveryRecord> pool,
            Supplier<SourceGenerationSnapshot> source, Optional<UniverseId> chosen) {
        if (chosen.isPresent() && key.equals(ChosenDoorLayout.key(key.sessionUuid()))) return loaded.resolver().chosen(key, context, pool, chosen.get());
        return loaded.resolver().resolve(key, context, pool, source, loaded.universesFull());
    }

    /** 只由 NEW lazy 分支呼叫；以凍結來源取得當次 exact server 的設定 lease。 */
    private static SourceGenerationSnapshot sourceSnapshot(MinecraftServer server, SourceFamilyRef source) {
        return sourceSnapshot(source, dev.quantumchamber.universe.Minecraft121SettingsLifecycle.acquire(server),
                dev.quantumchamber.universe.Minecraft121SettingsLifecycle.registry(), () -> dev.quantumchamber.universe.UniverseRegistryState.get(server),
                () -> server.getSaveProperties().getGeneratorOptions().getSeed());
    }
    /**
     * NEW 的來源設定。來源是 CATALOG（投影艙的當站，M8 spec 第 4 節）而且有自己的生成設定時，取那個宇宙的 seed 與設定；
     * schema1 的宇宙與存檔同 seed、同設定，和原版來源一樣取 canonical。
     */
    static SourceGenerationSnapshot sourceSnapshot(SourceFamilyRef source, dev.quantumchamber.universe.ServerSettingsContext lease,
            dev.quantumchamber.universe.UniverseProfileRegistry registry, Supplier<dev.quantumchamber.universe.UniverseRegistryState> catalogs, LongSupplier canonicalSeed) {
        if (source instanceof SourceFamilyRef.Catalog catalogSource) {
            var catalog = catalogs.get();
            catalog.requireHealthy();
            var record = java.util.Objects.requireNonNull(catalog.flushedRecords().get(catalogSource.universeId()), "來源 catalog");
            if (!record.equals(catalog.records().get(catalogSource.universeId())))
                throw new IllegalStateException("來源 catalog 尚未 checked");
            if (record.generation() != null) {
                var snapshot = dev.quantumchamber.universe.GenerationSettingsSnapshot.fromNbt(record.generation().targetSettingsSnapshot());
                registry.resolve(snapshot, lease);
                return new SourceGenerationSnapshot(record.generation().rootWorldSeed(), snapshot);
            }
        }
        var preset = dev.quantumchamber.universe.Minecraft121VanillaPresetProfileProvider.detectOverworldPreset(lease)
                .orElseThrow(UnknownSourcePresetException::new);
        var parameters = new net.minecraft.nbt.NbtCompound();
        parameters.putString("OverworldPreset", preset.id());
        parameters.putByte("GenerateStructures", (byte)(lease.sourceGenerateStructures() ? 1 : 0));
        var snapshot = registry.createSnapshot(preset.providerId(), 1, parameters, lease);
        lease.requireValid();
        return new SourceGenerationSnapshot(canonicalSeed.getAsLong(), snapshot);
    }
    SelectionOutcome trySelect(JournalPort journal, Runnable threadGuard,
            UUID sessionUuid, DoorKey doorKey, UUID playerUuid, long gameTime) {
        try {
            threadGuard.run();
            var previous = candidateRecord(journal, sessionUuid);
            if (gameTime < 0 || !sessionUuid.equals(doorKey.sessionUuid())
                    || previous.participants().stream().noneMatch(person -> person.playerUuid().equals(playerUuid))) {
                return SelectionOutcome.REJECTED;
            }
            if (previous.candidateSelection().orElseThrow() instanceof CandidateSelection.Selected) {
                return SelectionOutcome.ALREADY_SELECTED;
            }
            if (previous.state() != SessionState.SUPERPOSITION) return SelectionOutcome.REJECTED;
            var entry = previous.candidateLedger().stream().filter(candidate -> candidate.doorKey().equals(doorKey)).findFirst();
            if (entry.isEmpty()) return SelectionOutcome.NOT_SELECTABLE;
            var selection = new CandidateSelection.Selected(doorKey, entry.orElseThrow().candidate().candidateId(), playerUuid, gameTime, 1);
            var next = copy(previous, previous.candidateLedger(), selection, SessionState.MEASURED);
            commitChecked(journal, previous, next);
            return SelectionOutcome.SELECTED;
        } catch (CommitFailure alreadyLogged) {
            return SelectionOutcome.COMMIT_FAILED;
        } catch (RuntimeException exception) {
            LOGGER.debug("側門選擇在提交前拒絕，session={}：{}", sessionUuid, FailureText.describe(exception));
            return SelectionOutcome.REJECTED;
        }
    }

    private static SessionRecoveryRecord candidateRecord(JournalPort journal, UUID sessionUuid) {
        Objects.requireNonNull(sessionUuid, "sessionUuid");
        var record = Objects.requireNonNull(journal.flushedRecords().get(sessionUuid), "flushed session");
        if (!sessionUuid.equals(record.sessionUuid()) || record.candidateContext().isEmpty()
                || record.candidateLedger().size() > record.candidateContext().orElseThrow().maxCandidateEntries()) {
            throw new IllegalArgumentException("缺少合法 candidate session authority");
        }
        requireExpectedCurrent(journal, record);
        return record;
    }

    /**
     * 唯一的 candidate／selection 提交點。put 之後任何失敗都先以 CAS 還原未 checked authority（CAS 不符時隔離；abort 本身失敗時也改為隔離），
     * 確保之後其他 session 的 flush、原生 autosave 或 stop 都不能承認已回報失敗的 ledger／SELECTED。log 依實際處置描述。
     */
    private static SessionRecoveryRecord commitChecked(JournalPort journal, SessionRecoveryRecord previous, SessionRecoveryRecord next) {
        if (!SessionRecoveryRecord.sameAuthority(previous, next)) throw new IllegalArgumentException("候選 authority 非單調更新");
        requireExpectedCurrent(journal, previous);
        try {
            journal.put(next);
        } catch(CapacityExceeded pending) {
            // 僅 put 的無副作用預檢可退避。flush 或其他例外仍要 containment。
            throw pending;
        } catch(RuntimeException failure) {
            throw failedCommit(journal,next,failure);
        }
        try {
            journal.flush();
            var actual = journal.flushedRecords().get(next.sessionUuid());
            if (!next.equals(actual)) throw new IllegalStateException("候選 journal exact readback 不符");
            return actual;
        } catch (RuntimeException failure) {
            throw failedCommit(journal,next,failure);
        }
    }
    private static CommitFailure failedCommit(JournalPort journal,SessionRecoveryRecord next,RuntimeException failure) {
        var containment = contain(journal, next, failure);
        if (containment == Containment.UNCONTAINED) {
            LOGGER.error("候選 checked 提交失敗，session={}，{}：{}", next.sessionUuid(), containment.description, FailureText.describe(failure));
        } else {
            LOGGER.warn("候選 checked 提交失敗，session={}，{}：{}", next.sessionUuid(), containment.description, FailureText.describe(failure));
        }
        return new CommitFailure(failure);
    }

    /** 提交失敗後未 checked authority 的實際處置。 */
    enum Containment {
        RESTORED("已無未 checked authority（CAS 已還原為上一份 flushed authority，或 next 已 checked 而不倒退，或 session 已不在 current）"),
        QUARANTINED("已隔離該 session（CAS 不符，或原本就在隔離中；之後只寫出上一份 flushed authority，由 recovery 收斂）"),
        QUARANTINED_AFTER_ABORT_FAILURE("CAS 還原本身失敗，已隔離該 session（之後只寫出上一份 flushed authority，由 recovery 收斂）"),
        UNCONTAINED("CAS 還原與隔離都失敗，未 checked authority 仍在 current，等待 recovery tick 隔離");
        final String description;
        Containment(String description) { this.description = description; }
    }

    /** 以 CAS 還原未 checked authority；abort 本身失敗時改為隔離。abort／隔離的例外都附在 failure 上。 */
    static Containment contain(JournalPort journal, SessionRecoveryRecord next, RuntimeException failure) {
        try {
            return journal.abortUnchecked(next) ? Containment.RESTORED : Containment.QUARANTINED;
        } catch (RuntimeException abortFailure) {
            failure.addSuppressed(abortFailure);
            try {
                if (journal.quarantine(next.sessionUuid())) return Containment.QUARANTINED_AFTER_ABORT_FAILURE;
                // 沒有新進入隔離：session 已不在 current（沒有可被承認的未 checked authority），或原本就在隔離中。
                return journal.currentRecord(next.sessionUuid()) == null ? Containment.RESTORED : Containment.QUARANTINED;
            } catch (RuntimeException quarantineFailure) {
                failure.addSuppressed(quarantineFailure);
                return Containment.UNCONTAINED;
            }
        }
    }

    /** current 只用於 CAS 前置條件；候選與選擇仍以 expected flushed record 判斷。 */
    private static void requireExpectedCurrent(JournalPort journal, SessionRecoveryRecord expected) {
        if (!expected.equals(journal.currentRecord(expected.sessionUuid()))) {
            throw new IllegalStateException("session current 與 expected flushed record 不符，拒絕覆寫 dirty 進度");
        }
    }

    private static CandidateBatchResult committedKeys(SessionRecoveryRecord checked, Set<DoorKey> requested) {
        return new CandidateBatchResult(checked.candidateLedger().stream().map(CandidateLedgerEntry::doorKey)
                .filter(requested::contains).toList(), false);
    }
    private static CandidateBatchResult failedBatch() { return new CandidateBatchResult(List.of(), true); }

    private static SessionRecoveryRecord copy(SessionRecoveryRecord previous, List<CandidateLedgerEntry> ledger,
            CandidateSelection selection, SessionState state) {
        return new SessionRecoveryRecord(previous.sessionUuid(), previous.chamberUuid(), previous.origin(), previous.participants(),
                previous.spaceLeases(), state, previous.restoreEntryEffectOnReturn(), previous.semantics(),
                previous.candidateContext(), ledger, Optional.of(selection));
    }

    private static JournalPort journal(MinecraftServer server) {
        requireServerThread(server);
        var state = SessionRecoveryState.get(server);
        return new JournalPort() {
            @Override public Map<UUID, SessionRecoveryRecord> flushedRecords() { return state.flushedRecords(); }
            @Override public SessionRecoveryRecord currentRecord(UUID sessionUuid) { return state.records().get(sessionUuid); }
            @Override public void put(SessionRecoveryRecord record) { state.put(record); }
            @Override public void flush() { state.flush(server); }
            @Override public boolean abortUnchecked(SessionRecoveryRecord expected) { return state.abortUnchecked(expected); }
            @Override public boolean quarantine(UUID sessionUuid) { return state.quarantine(sessionUuid); }
        };
    }
    private static CandidateInputs inputs(MinecraftServer server) throws IOException {
        var root = server.getSavePath(WorldSavePath.ROOT);
        // 已存在 candidate session 就是 M4 evidence；缺失的 entropy 不得重新產生。
        return new CandidateInputs(new CandidateResolver(CandidateEntropyState.loadOrCreate(root, true),
                dev.quantumchamber.universe.Minecraft121SettingsLifecycle.registry(),
                () -> dev.quantumchamber.universe.Minecraft121SettingsLifecycle.acquire(server)),
                UniverseDiscoveryState.load(root), source -> sourceSnapshot(server, source), UniverseLimit.reached(server));
    }

    // ---- 從投影艙出發的走廊（M8 列；M8 spec 第 4 節、7.4）。A 出發的提交在上面，兩邊的失敗語意不同，所以不共用。 ----

    /** M8 列的候選追加：checked 的列、現在能不能寫，以及 restore CAS 的提交。 */
    interface ExplorePort {
        HomeSessionRecord checkedRow(UUID sessionUuid);
        /** 沒有結果不明的寫出（那段期間 HOME 類的提交一律被拒，M8 spec 7.4），這個 session 也不在隔離。 */
        boolean writable(UUID sessionUuid);
        SessionRecoveryState.CommitResult append(HomeSessionRecord expected, HomeSessionRecord next);
    }

    /**
     * 一條投影走廊的候選進度（M8 spec D-20、D-27）。產生不了或寫不進的門延後，共用一份退避（{@link CollapseBackoff}，200 到 12000 tick）；其他門照常。
     * 由走廊 space 持有，只在記憶體：重啟之後未選定的列一律返還，不再發佈候選。
     */
    public static final class ExploreProgress {
        /** WARN 的影響說明：只有這些門延後。 */
        private static final String DEFERRED = "這些門先不發佈，依退避重試；走廊、HOME 門與其他門照常";
        /** WARN 的影響說明：寫入之後 journal 不能再寫（{@link ExplorePort#writable}）。 */
        private static final String BLOCKED = "journal 的寫出結果未確認，或這個 session 已隔離：下一次存檔核對或收斂之前，HOME 門與其他門也選不了，換頁會返還當站";
        private final CollapseBackoff backoff = new CollapseBackoff();
        /** 失敗過、還在走廊上的門。最多是目前 mapping 的門數：離開 mapping 的由 {@link #due} 移除。 */
        private final Set<DoorKey> deferred = new HashSet<>();
        /** 已經記過 WARN 的原因；同一個 session、同一個原因只記一則。 */
        private final Set<String> warned = new HashSet<>();
        /** 已知取不到 NEW 的來源，退避期滿之前不再取。 */
        private boolean sourceFailed;
        /** ledger 已到上限。選定之前 ledger 只增不減，所以不再試。 */
        private boolean full;

        /** 這個 tick 要送去提交的門；{@code missing} 是走廊上完整、還沒有候選的門。失敗過的門等退避期滿；HOME 門不是候選（D-9）。 */
        public List<DoorKey> due(Set<DoorKey> missing, long tick) {
            deferred.retainAll(missing);
            if (full) return List.of();
            boolean retry = backoff.ready(tick);
            return missing.stream().filter(key -> (retry || !deferred.contains(key)) && !key.equals(HomeDoorLayout.key(key.sessionUuid())))
                    .sorted(KEY_ORDER).limit(MAX_NEW_ENTRIES).toList();
        }
        /** 1.4.0 W4：這扇門的候選產生不了、寫不進（等退避），或 ledger 已滿：不是等一下就能選的門。 */
        public boolean postponed(DoorKey key) { return full || deferred.contains(key); }
        private void settle(Set<DoorKey> failed, boolean retry, long tick) {
            // 期滿時失敗過的門都可以再試，但一批只有 256 扇：其餘的改當成沒失敗過，下一個 tick 送出，不會被排在前面、持續失敗的門擠掉。
            if (retry) deferred.clear();
            deferred.addAll(failed);
            // 退避期間送來的都不在 deferred，它們的結果不改變已排定的重試；再失敗就和其他門一起等。
            if (!retry) return;
            if (failed.isEmpty()) backoff.reset(); else backoff.failed(tick);
        }
        private void warn(UUID sessionUuid, String what, String effect, Throwable failure) {
            if (!warned.add(what + "｜" + FailureText.dedupeKey(failure))) return;
            LOGGER.warn("{}，session={}：{}：{}", what, sessionUuid, effect, FailureText.describe(failure));
        }
    }

    /** 當站的來源設定，一批只取一次；取不到時，退避期滿之前不再取。 */
    private static final class StationSource implements Supplier<SourceGenerationSnapshot> {
        private final Supplier<SourceGenerationSnapshot> load;
        private final ExploreProgress progress;
        private SourceGenerationSnapshot value;
        /** 目前這扇門用到來源，也就是它是 NEW。 */
        private boolean requested;
        /** 這一批取來源的失敗；之前的批次已知取不到時是 null。 */
        private RuntimeException failure;
        StationSource(Supplier<SourceGenerationSnapshot> load, ExploreProgress progress) { this.load = load; this.progress = progress; }
        @Override public SourceGenerationSnapshot get() {
            requested = true;
            if (value != null) return value;
            if (progress.sourceFailed) throw new IllegalStateException("當站來源已知取不到，等退避期滿");
            try { return value = load.get(); }
            catch (RuntimeException unavailable) { progress.sourceFailed = true; failure = unavailable; throw unavailable; }
        }
        /** 目前這扇門失敗，是因為取不到來源。來源取到之後才失敗的（例如其中一種 profile 產生不了），只影響那一扇。 */
        boolean unavailable() { return requested && value == null; }
    }

    /**
     * 投影走廊的一批候選（{@link ExploreProgress#due}）。產生不了或寫不進時只延後那些門：不丟例外，所以走廊不失敗、沒有人被送回當站；
     * 也不呼叫 {@code onUnknownSourcePreset}（M8 spec D-11、D-20）。
     * <p>例外是寫入之後 journal 不能再寫（M8 spec 7.4）：寫出結果不明時，下一次存檔核對之前換頁會返還當站；結果是 QUARANTINED 時由隔離收斂返還當站。
     */
    public void commitExplore(MinecraftServer server, UUID sessionUuid, List<DoorKey> due, ExploreProgress progress, Optional<UniverseId> chosen) {
        commitExplore(new ExplorePort() {
            @Override public HomeSessionRecord checkedRow(UUID sid) { return (HomeSessionRecord) SessionRecoveryState.get(server).allFlushedSessions().get(sid); }
            @Override public boolean writable(UUID sid) {
                var state = SessionRecoveryState.get(server);
                return state.pendingSessions().isEmpty() && !state.quarantinedSessions().contains(sid);
            }
            @Override public SessionRecoveryState.CommitResult append(HomeSessionRecord expected, HomeSessionRecord next) {
                return SessionRecoveryState.get(server).commitHomeRestore(server, expected, next);
            }
        }, () -> requireServerThread(server), () -> inputs(server), sessionUuid, due, progress, server.getTicks(), chosen);
    }

    void commitExplore(ExplorePort journal, Runnable threadGuard, InputsLoader inputs, UUID sessionUuid, List<DoorKey> due, ExploreProgress progress, long tick) {
        commitExplore(journal, threadGuard, inputs, sessionUuid, due, progress, tick, Optional.empty());
    }

    void commitExplore(ExplorePort journal, Runnable threadGuard, InputsLoader inputs, UUID sessionUuid, List<DoorKey> due, ExploreProgress progress, long tick,
            Optional<UniverseId> chosen) {
        var batch = due; var failed = new HashSet<DoorKey>();
        boolean retry = progress.backoff.ready(tick);
        if (retry) progress.sourceFailed = false;
        try {
            threadGuard.run();
            var row = journal.checkedRow(sessionUuid);
            // 還不能寫時什麼都不算，下一個 tick 再看；這不是候選失敗。
            if (row == null || row.state() != SessionState.SUPERPOSITION || row.selected() || row.explore().isEmpty() || !journal.writable(sessionUuid)) return;
            var explore = row.explore().get();
            var context = explore.candidateContext();
            int room = context.maxCandidateEntries() - explore.candidateLedger().size();
            if (room <= 0) {
                progress.full = true;
                LOGGER.warn("投影走廊的候選已有 {} 筆，到了上限，session={}：之後的門不再發佈；走廊、HOME 門與已發佈的門照常", context.maxCandidateEntries(), sessionUuid);
                return;
            }
            batch = due.subList(0, Math.min(due.size(), room));
            var loaded = inputs.load();
            var pool = loaded.discovery().eligibleSnapshot(context.discoveryWatermark(), context.sourceFamilyRef());
            var source = new StationSource(() -> loaded.source().apply(context.sourceFamilyRef()), progress);
            var ledger = new ArrayList<>(explore.candidateLedger());
            for (var key : batch) {
                source.requested = false;
                try { ledger.add(new CandidateLedgerEntry(key, candidate(loaded, key, context, pool, source, chosen))); }
                catch (RuntimeException failure) {
                    failed.add(key);
                    if (!source.unavailable()) progress.warn(sessionUuid, "投影走廊的候選無法產生", ExploreProgress.DEFERRED, failure);
                    else if (source.failure != null) progress.warn(sessionUuid, "投影走廊的 NEW 候選取不到當站的來源設定", ExploreProgress.DEFERRED, source.failure);
                }
            }
            if (failed.size() < batch.size()) {
                var result = journal.append(row, row.withExplore(row.state(), row.home(), explore.withLedger(ledger)));
                if (!result.committed()) {
                    failed.addAll(batch);
                    progress.warn(sessionUuid, "投影走廊的候選寫入沒有成立（" + result.status() + "）",
                            journal.writable(sessionUuid) ? ExploreProgress.DEFERRED : ExploreProgress.BLOCKED, result.failure().orElseThrow());
                }
            }
        } catch (IOException | RuntimeException failure) {
            failed.addAll(batch);
            progress.warn(sessionUuid, "投影走廊的候選無法提交", ExploreProgress.DEFERRED, failure);
        }
        progress.settle(failed, retry, tick);
    }

    /**
     * 投影走廊選一般門（M8 spec 3.2、7.3）：同一筆 checked 寫入推進到 MEASURED、記下選擇，並把 ledger 縮成被選中的那一筆（D-3）。{@code row} 是呼叫端在 guard 內核對過的
     * checked 列，{@code doorKey} 在它的 ledger 裡。寫入沒有成立時列保持未選定，由呼叫端提示；這裡不標記走廊失敗（D-21）。
     */
    public SessionRecoveryState.CommitResult selectExplore(MinecraftServer server, HomeSessionRecord row, DoorKey doorKey, UUID playerUuid, long gameTime) {
        requireServerThread(server);
        var explore = row.explore().orElseThrow();
        var entry = explore.candidateLedger().stream().filter(candidate -> candidate.doorKey().equals(doorKey)).findFirst().orElseThrow();
        var selection = new CandidateSelection.Selected(doorKey, entry.candidate().candidateId(), playerUuid, gameTime, 1);
        return SessionRecoveryState.get(server).commitHomeRestore(server, row,
                row.withExplore(SessionState.MEASURED, row.home(), explore.withLedger(List.of(entry)).withSelection(selection)));
    }

    private static void requireServerThread(MinecraftServer server) {
        if (!server.isOnThread()) throw new IllegalStateException("候選服務必須在伺服器執行緒操作");
    }
}
