package dev.quantumchamber.candidate;

import static org.junit.jupiter.api.Assertions.*;
import static dev.quantumchamber.candidate.CandidateLedgerService.SelectionOutcome.*;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.corridor.DoorKey.DoorWallSide;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.persistence.SessionSemantics;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DimensionRole;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CandidateLedgerServiceTest {
    @Test void onlyTypedUnknownPresetIsMarkedForLowRetry() {
        var port=port(List.of());var before=port.state.flushedRecords();
        var result=service.commitCandidates(port,OWNER,()->{throw new IllegalStateException("包裝",new CandidateLedgerService.UnknownSourcePresetException());},SESSION,List.of(key(1)));
        assertEquals(CandidateLedgerService.BatchFailure.UNKNOWN_SOURCE_PRESET,result.failure());
        assertEquals(before,port.state.flushedRecords());assertEquals(0,port.puts);assertEquals(0,port.flushes);
    }
    @Test void ioProviderAndMatchingTextDoNotRequestLowRetry() {
        for(var error:List.of(new IllegalStateException("PROFILE_CLOSURE_UNBOUND"),new IllegalStateException("不支援來源 preset，禁止 NEW"),new java.io.UncheckedIOException(new java.io.IOException("IO")))) {
            var port=port(List.of());
            var result=service.commitCandidates(port,OWNER,()->{throw error;},SESSION,List.of(key(1)));
            assertEquals(CandidateLedgerService.BatchFailure.OTHER,result.failure());
            assertEquals(0,port.puts);assertEquals(0,port.flushes);
        }
    }
    @Test void missingGatewayCallbackAndUnattachedOwnerCannotAcknowledge() {
        var gateway=new dev.quantumchamber.chamber.ChamberSessionGateway() {
            public Presence presence(net.minecraft.server.MinecraftServer server,UUID chamber){return Presence.NONE;}
            public StartResult start(net.minecraft.server.world.ServerWorld world,dev.quantumchamber.chamber.ChamberControllerBlockEntity controller,List<UUID> people){return StartResult.REJECTED;}
            public boolean returnToOrigin(net.minecraft.server.world.ServerWorld world,dev.quantumchamber.chamber.ChamberControllerBlockEntity controller){return true;}
        };
        assertThrows(UnsupportedOperationException.class,()->gateway.onUnknownSourcePreset(null,fresh()));
        var manager=new dev.quantumchamber.superposition.SuperpositionSessionManager();
        assertThrows(IllegalStateException.class,()->manager.onUnknownSourcePreset(null,fresh()));
    }
    private static final UUID SESSION = CandidateDerivationTest.SESSION;
    private static final UUID PLAYER = new UUID(0, 20);
    private static final UUID SECOND_PLAYER = new UUID(0, 21);
    private static final Runnable OWNER = () -> {};
    @TempDir Path root;
    private CandidateResolver resolver;
    private CandidatePolicySnapshot policy;
    private final CandidateLedgerService service = new CandidateLedgerService();

    @BeforeAll static void initializeNativeVersion() { net.minecraft.SharedConstants.createGameVersion(); }
    @BeforeEach void prepare() throws Exception {
        var entropy = CandidateEntropyStateTest.fixedState(root, CandidateDerivationTest.SECRET);
        resolver = new CandidateResolver(entropy);
        policy = CandidateResolverTest.policy(entropy.entropyFingerprint(), 0,
                new SourceFamilyRef.Vanilla(World.OVERWORLD, DimensionRole.OVERWORLD));
    }

    @Test void batchDeduplicatesCanonicalKeysAndReturnsOnlyExactReadbackAfterOneFlush() {
        var port = port(List.of());
        var input = new ArrayList<>(List.of(key(1, true), key(-1), key(1), key(-1)));
        var result = commit(port, input);
        assertFalse(result.sessionFailed());
        assertEquals(List.of(key(-1), key(1), key(1, true)), result.committedKeys());
        assertEquals(1, port.puts); assertEquals(1, port.flushes); assertEquals(2, port.reads);
        assertEquals(result.committedKeys(), port.state.flushedRecords().get(SESSION).candidateLedger().stream()
                .map(CandidateLedgerEntry::doorKey).toList());
        assertEquals(List.of(key(1, true), key(-1), key(1), key(-1)), input);
        assertThrows(UnsupportedOperationException.class, () -> result.committedKeys().clear());
    }

    @Test void completeInputReusesDurableEntriesAndDefersOnlyNewKeysPast256() {
        var port = port(List.of());
        var input = java.util.stream.LongStream.range(0, 300).mapToObj(CandidateLedgerServiceTest::key).toList();
        var first = commit(port, input);
        assertFalse(first.sessionFailed()); assertEquals(input.subList(0, 256), first.committedKeys());
        var prefix = port.state.flushedRecords().get(SESSION).candidateLedger();
        var second = commit(port, input.reversed());
        assertFalse(second.sessionFailed()); assertEquals(input, second.committedKeys());
        assertEquals(prefix, port.state.flushedRecords().get(SESSION).candidateLedger().subList(0, 256));
        assertEquals(2, port.puts); assertEquals(2, port.flushes);
    }

    @Test void durableReuseAndEmptyInputNeedNoDerivationOrFlush() {
        var existing = entry(0); var port = port(List.of(existing));
        CandidateLedgerService.InputsLoader forbidden = () -> { throw new AssertionError("既有 candidate 不應重新解析"); };
        var reused = service.commitCandidates(port, OWNER, forbidden, SESSION, List.of(key(0), key(0)));
        assertFalse(reused.sessionFailed()); assertEquals(List.of(key(0)), reused.committedKeys());
        var empty = service.commitCandidates(port, OWNER, forbidden, SESSION, List.of());
        assertFalse(empty.sessionFailed()); assertTrue(empty.committedKeys().isEmpty());
        assertEquals(existing, port.state.flushedRecords().get(SESSION).candidateLedger().getFirst());
        assertEquals(0, port.puts); assertEquals(0, port.flushes);
    }

    @Test void batchDerivesUsingFrozenPolicyAndDiscoveryEligibility() {
        var port = port(List.of());
        var accepted = CandidateResolverTest.record(CandidateResolverTest.universe(1, 1), 0, true);
        var discovery = UniverseDiscoveryState.fromRecords(List.of(accepted,
                CandidateResolverTest.record(CandidateResolverTest.universe(1, 2), 1, true),
                CandidateResolverTest.record(CandidateResolverTest.universe(1, 3), 0, false)));
        var result = service.commitCandidates(port, OWNER, () -> new CandidateLedgerService.CandidateInputs(resolver, discovery),
                SESSION, List.of(key(5)));
        assertFalse(result.sessionFailed());
        var candidate = port.state.flushedRecords().get(SESSION).candidateLedger().getFirst().candidate();
        assertEquals(accepted.universeId(), assertInstanceOf(QuantumCandidate.Existing.class, candidate).universeId());
    }

    /**
     * 1.7.0 S1：指定門寫成通往指定宇宙的「已存在」候選，讀回相同、選得到；其他門照抽。識別碼和同一扇門抽到的不同，事後分得出來。
     * 不在這一趟凍結範圍裡的宇宙整批不寫，不會寫成別的宇宙。
     */
    @Test void chosenDoorLeadsToTheChosenUniverseAndIsToldApart() {
        var target = CandidateResolverTest.universe(1, 1); var later = CandidateResolverTest.universe(1, 2);
        var discovery = UniverseDiscoveryState.fromRecords(List.of(CandidateResolverTest.record(target, 0, true), CandidateResolverTest.record(later, 1, true)));
        CandidateLedgerService.InputsLoader inputs = () -> new CandidateLedgerService.CandidateInputs(resolver, discovery);
        var door = dev.quantumchamber.corridor.ChosenDoorLayout.key(SESSION); var other = key(37);
        var drawn = port(List.of()); var chosen = port(List.of());
        assertFalse(service.commitCandidates(drawn, OWNER, inputs, SESSION, List.of(door, other)).sessionFailed());
        assertEquals(List.of(door, other), service.commitCandidates(chosen, OWNER, inputs, SESSION, List.of(door, other), Optional.of(target)).committedKeys());
        var before = drawn.state.flushedRecords().get(SESSION).candidateLedger(); var after = chosen.state.flushedRecords().get(SESSION).candidateLedger();
        assertEquals(target, assertInstanceOf(QuantumCandidate.Existing.class, after.getFirst().candidate()).universeId());
        assertNotEquals(before.getFirst().candidate().candidateId(), after.getFirst().candidate().candidateId());
        assertEquals(before.getLast(), after.getLast(), "其他門不受指定影響");
        assertEquals(CandidateLedgerService.SelectionOutcome.SELECTED, select(chosen, door, PLAYER, 9));

        var outside = port(List.of());
        assertTrue(service.commitCandidates(outside, OWNER, inputs, SESSION, List.of(door), Optional.of(later)).sessionFailed());
        assertTrue(outside.state.flushedRecords().get(SESSION).candidateLedger().isEmpty());
    }

    /** 1.4.0 W2：從原艙出發的走廊。達到上限之後提交的門沒有新宇宙；之前已經寫進 ledger 的新宇宙門不變，選了照樣成立。 */
    @Test void universeLimitStopsNewDoorsButKeepsPublishedOnes() {
        var discovery = UniverseDiscoveryState.fromRecords(List.of(CandidateResolverTest.record(CandidateResolverTest.universe(1, 1), 0, true)));
        var port = port(List.of());
        // station 11、37 的 bucket 是新宇宙，5 是已存在（CandidateResolverTest 的獨立預算）。
        assertFalse(commitWith(port, discovery, false, key(37)).sessionFailed());
        var published = port.state.flushedRecords().get(SESSION).candidateLedger().getFirst();
        assertInstanceOf(QuantumCandidate.New.class, published.candidate());

        assertEquals(List.of(key(5), key(11), key(37)), commitWith(port, discovery, true, key(5), key(11), key(37)).committedKeys());
        var ledger = port.state.flushedRecords().get(SESSION).candidateLedger();
        assertEquals(published, ledger.getLast(), "已經出現的新宇宙門不變");
        for (var entry : ledger.subList(0, 2)) {
            assertEquals(CandidateResolverTest.universe(1, 1), assertInstanceOf(QuantumCandidate.Existing.class, entry.candidate()).universeId());
        }
        assertEquals(CandidateLedgerService.SelectionOutcome.SELECTED, select(port, key(37), PLAYER, 9), "已經出現的新宇宙門照樣有效");

        var nowhere = port(List.of());
        assertFalse(commitWith(nowhere, UniverseDiscoveryState.fromRecords(List.of()), true, key(5), key(11), key(37)).sessionFailed());
        for (var entry : nowhere.state.flushedRecords().get(SESSION).candidateLedger()) assertInstanceOf(QuantumCandidate.Source.class, entry.candidate());
    }
    private CandidateLedgerService.CandidateBatchResult commitWith(Port port, UniverseDiscoveryState discovery, boolean full, DoorKey... keys) {
        return service.commitCandidates(port, OWNER, () -> new CandidateLedgerService.CandidateInputs(resolver, discovery,
                ignored -> { throw new AssertionError("M4 的候選不取來源"); }, full), SESSION, List.of(keys));
    }

    @Test void capExhaustionFailsWithoutWritingAndNeverAdvertisesPartialSuccess() {
        var entries = java.util.stream.LongStream.range(0, 16384).mapToObj(CandidateLedgerServiceTest::entry).toList();
        var port = port(entries);
        var reused = commit(port, List.of(key(0)));
        assertFalse(reused.sessionFailed()); assertEquals(List.of(key(0)), reused.committedKeys());
        var failed = commit(port, List.of(key(0), key(16384)));
        assertTrue(failed.sessionFailed()); assertTrue(failed.committedKeys().isEmpty());
        assertEquals(0, port.puts); assertEquals(0, port.flushes);
        var near = port(entries.subList(0, 16383));
        assertFalse(commit(near, List.of(key(16383))).sessionFailed());
        assertEquals(16384, near.state.flushedRecords().get(SESSION).candidateLedger().size());
    }

    @Test void resolverFailureStopsMutationButEarlierCanonicalInsertPreservesExistingCandidate() throws Exception {
        var port = port(List.of());
        var wrong = new CandidateResolver(CandidateEntropyStateTest.fixedState(root.resolve("other"), new byte[32]));
        var mismatch = service.commitCandidates(port, OWNER,
                () -> new CandidateLedgerService.CandidateInputs(wrong, UniverseDiscoveryState.fromRecords(List.of())),
                SESSION, List.of(key(0)));
        assertTrue(mismatch.sessionFailed()); assertTrue(mismatch.committedKeys().isEmpty()); assertEquals(0, port.puts);
        var existing = port(List.of(entry(1)));
        var reordered = commit(existing, List.of(key(0), key(1)));
        assertFalse(reordered.sessionFailed()); assertEquals(List.of(key(0),key(1)),reordered.committedKeys());
        assertEquals(entry(1), existing.state.flushedRecords().get(SESSION).candidateLedger().getLast());
        assertEquals(2,existing.state.flushedRecords().get(SESSION).candidateLedger().size());
        assertEquals(1, existing.flushes);
    }

    @Test void batchPutFlushAndEveryReadbackFaultReturnNoCommittedKeys() {
        for (var fault : Fault.values()) {
            if (fault == Fault.NONE) continue;
            var port = port(List.of(entry(-1))); port.fault = fault;
            var result = commit(port, List.of(key(-1), key(0)));
            assertTrue(result.sessionFailed(), fault.name()); assertTrue(result.committedKeys().isEmpty(), fault.name());
            assertEquals(1, port.puts); assertEquals(fault == Fault.PUT ? 0 : 1, port.flushes);
            assertEquals(port.state.flushedRecords().get(SESSION), port.state.records().get(SESSION), "失敗 batch 不得殘留未 checked ledger：" + fault);
            assertTrue(port.state.recoveryWritesSafe(), fault.name());
        }
    }

    @Test void dirtyCandidateIsNeitherReusedNorSelectableAndConflictingAuthorityFailsClosed() {
        var port = port(List.of());
        port.state.put(copy(port.initial, List.of(entry(0)), new CandidateSelection.Selectable(), SessionState.SUPERPOSITION));
        var dirty = port.state.records(); var flushed = port.state.flushedRecords();
        assertEquals(REJECTED, select(port, key(0), PLAYER, 0));
        var result = commit(port, List.of(key(0)));
        assertTrue(result.sessionFailed()); assertTrue(result.committedKeys().isEmpty());
        assertEquals(0, port.puts); assertEquals(0, port.flushes);
        assertEquals(dirty, port.state.records()); assertEquals(flushed, port.state.flushedRecords());
        assertTrue(port.state.isDirty());
    }

    @Test void selectionRejectsDirtyStateReturnedOrLeasesWithoutOverwritingProgress() {
        for (String change : List.of("state", "returned", "leases")) {
            var port = port(List.of(entry(0)));
            var dirty = changedProgress(port.initial, change);
            port.state.put(dirty);
            var flushed = port.state.flushedRecords();
            assertEquals(REJECTED, select(port, key(0), PLAYER, 0), change);
            assertEquals(0, port.puts, change); assertEquals(0, port.flushes, change);
            assertEquals(dirty, port.state.records().get(SESSION), change);
            assertEquals(flushed, port.state.flushedRecords(), change); assertTrue(port.state.isDirty(), change);
        }
    }

    @Test void batchRejectsDirtyStateReturnedOrLeasesWithoutOverwritingProgress() {
        for (String change : List.of("state", "returned", "leases")) {
            var port = port(List.of(entry(0)));
            var dirty = changedProgress(port.initial, change);
            port.state.put(dirty);
            var flushed = port.state.flushedRecords();
            var result = commit(port, List.of(key(0), key(1)));
            assertTrue(result.sessionFailed(), change); assertTrue(result.committedKeys().isEmpty(), change);
            assertEquals(0, port.puts, change); assertEquals(0, port.flushes, change);
            assertEquals(dirty, port.state.records().get(SESSION), change);
            assertEquals(flushed, port.state.flushedRecords(), change); assertTrue(port.state.isDirty(), change);
        }
    }

    @Test void batchRechecksExpectedCurrentImmediatelyBeforePutAfterDerivationInputsLoad() {
        var port = port(List.of(entry(0)));
        var dirty = changedProgress(port.initial, "returned");
        var flushed = port.state.flushedRecords();
        var result = service.commitCandidates(port, OWNER, () -> {
            port.state.put(dirty);
            return inputs();
        }, SESSION, List.of(key(1)));
        assertTrue(result.sessionFailed()); assertTrue(result.committedKeys().isEmpty());
        assertEquals(0, port.puts); assertEquals(0, port.flushes);
        assertEquals(dirty, port.state.records().get(SESSION));
        assertEquals(flushed, port.state.flushedRecords()); assertTrue(port.state.isDirty());
    }

    @Test void firstParticipantSelectsAndSecondGetsAlreadySelectedWithExactStoredChoice() {
        var port = port(List.of(entry(0), entry(1)));
        assertEquals(SELECTED, select(port, key(0), PLAYER, 7));
        var selected = port.state.flushedRecords().get(SESSION);
        assertEquals(SessionState.MEASURED, selected.state());
        assertEquals(new CandidateSelection.Selected(key(0), entry(0).candidate().candidateId(), PLAYER, 7, 1),
                selected.candidateSelection().orElseThrow());
        assertEquals(ALREADY_SELECTED, select(port, key(1), SECOND_PLAYER, 7));
        assertEquals(selected, port.state.flushedRecords().get(SESSION));
        assertEquals(1, port.puts); assertEquals(1, port.flushes);
    }

    @Test void selectedSessionRejectsEvenExistingCandidateBatchWithoutWriting() {
        var port=port(List.of(entry(0),entry(1)));
        assertEquals(SELECTED,select(port,key(0),PLAYER,7));
        var selected=port.state.flushedRecords().get(SESSION);
        assertTrue(commit(port,List.of(key(0))).sessionFailed());
        assertTrue(commit(port,List.of(key(2))).sessionFailed());
        assertEquals(selected,port.state.flushedRecords().get(SESSION));
        assertEquals(1,port.puts); assertEquals(1,port.flushes);
    }

    @Test void missingCandidateAndInvalidIdentityPlayerTimeAreRejectedWithoutMutation() {
        var port = port(List.of(entry(0)));
        assertEquals(NOT_SELECTABLE, select(port, key(1), PLAYER, 0));
        assertEquals(REJECTED, select(port, key(0), UUID.randomUUID(), 0));
        assertEquals(REJECTED, select(port, key(0), PLAYER, -1));
        assertEquals(REJECTED, select(port, new DoorKey(UUID.randomUUID(), 0, DoorWallSide.NEGATIVE_LATERAL), PLAYER, 0));
        assertEquals(REJECTED, service.trySelect(port, OWNER, UUID.randomUUID(), key(0), PLAYER, 0));
        assertEquals(REJECTED, select(port, null, PLAYER, 0));
        assertTrue(service.commitCandidates(port, OWNER, this::inputs, SESSION,
                List.of(new DoorKey(UUID.randomUUID(), 0, DoorWallSide.NEGATIVE_LATERAL))).sessionFailed());
        assertEquals(0, port.puts); assertEquals(0, port.flushes);
    }

    @Test void selectionPutFlushAndEveryReadbackFaultNeverReturnSelected() {
        for (var fault : Fault.values()) {
            if (fault == Fault.NONE) continue;
            var port = port(List.of(entry(0))); port.fault = fault;
            assertEquals(COMMIT_FAILED, select(port, key(0), PLAYER, 0), fault.name());
            assertEquals(1, port.puts); assertEquals(fault == Fault.PUT ? 0 : 1, port.flushes);
            assertEquals(port.state.flushedRecords().get(SESSION), port.state.records().get(SESSION), "失敗選擇不得殘留未 checked current：" + fault);
            assertTrue(port.state.recoveryWritesSafe(), fault.name());
        }
    }

    @Test void failedFlushRevertsDirtySelectionSoNoLaterReadOrSaveCanTreatItAsSelected() throws Exception {
        var port = port(List.of(entry(0), entry(1))); port.fault = Fault.FLUSH;
        var previous = port.state.flushedRecords().get(SESSION);
        assertEquals(COMMIT_FAILED, select(port, key(0), PLAYER, 0), "checked 提交失敗必須明確要求 caller 標記 session failure");
        assertEquals(previous, port.state.records().get(SESSION), "current 以 CAS 還原為上一份 flushed SELECTABLE");
        assertEquals(previous, port.state.flushedRecords().get(SESSION));
        assertTrue(port.state.isDirty(), "還原後保持 dirty，下一次寫出覆寫任何未確認內容");
        port.fault = Fault.NONE;
        port.state.save(port.file.toFile(), null);
        assertEquals(previous, diskRecord(port.file), "還原後的任何寫出都只含 flushed SELECTABLE");
        assertEquals(1, port.puts); assertEquals(1, port.flushes);
    }

    @Test void failedSelectionFlushIsNeverAdmittedByOtherSessionFlushOrNativeSave() throws Exception {
        var port = port(List.of(entry(0), entry(1))); port.fault = Fault.FLUSH;
        var previous = port.state.flushedRecords().get(SESSION);
        assertNotEquals(SELECTED, select(port, key(0), PLAYER, 0));
        port.fault = Fault.NONE;
        // 其他 session 的 checked 寫入與原生 autosave/stop 都走同一個整份 journal save(File)。
        port.state.put(otherSession()); var disk = root.resolve("other-session-flush.dat"); port.state.save(disk.toFile(), null);
        var durable = diskRecord(disk);
        assertInstanceOf(CandidateSelection.Selectable.class, durable.candidateSelection().orElseThrow(),
                "其他 session flush／原生存檔不得承認已回報失敗的 dirty SELECTED");
        assertEquals(SessionState.SUPERPOSITION, durable.state());
        assertEquals(previous.candidateLedger(), durable.candidateLedger());
        assertEquals(port.state.flushedRecords().get(SESSION), port.state.records().get(SESSION), "失敗選擇不得殘留 in-memory SELECTED");
        assertTrue(port.state.recoveryWritesSafe(), "還原後 recovery 不得停擺");
        var returning = previous.withProgress(previous.participants(), previous.spaceLeases(), SessionState.RETURNING, false);
        port.state.put(returning); port.state.save(disk.toFile(), null);
        assertEquals(returning, diskRecord(disk), "session 必須能以 flushed SELECTABLE authority 寫 checked RETURNING");
    }

    @Test void failedBatchFlushIsNeverAdmittedByOtherSessionFlush() throws Exception {
        var port = port(List.of(entry(-1))); port.fault = Fault.FLUSH;
        var previous = port.state.flushedRecords().get(SESSION);
        assertTrue(commit(port, List.of(key(-1), key(0))).sessionFailed());
        port.fault = Fault.NONE;
        port.state.put(otherSession()); var disk = root.resolve("batch-other-session-flush.dat"); port.state.save(disk.toFile(), null);
        assertEquals(previous.candidateLedger(), diskRecord(disk).candidateLedger(), "其他 session flush 不得承認未 checked 的 candidate batch");
        assertEquals(port.state.flushedRecords().get(SESSION), port.state.records().get(SESSION), "失敗 batch 不得殘留 dirty ledger");
        var returning = previous.withProgress(previous.participants(), previous.spaceLeases(), SessionState.RETURNING, false);
        port.state.put(returning); port.state.save(disk.toFile(), null);
        assertEquals(returning, diskRecord(disk));
    }

    @Test void selectionWrittenButReadbackFailedRevertsAndReturningOverwritesUnacknowledgedDisk() throws Exception {
        var port = port(List.of(entry(0))); port.fault = Fault.WRITE_THEN_FAIL;
        var previous = port.state.flushedRecords().get(SESSION);
        assertNotEquals(SELECTED, select(port, key(0), PLAYER, 3));
        var unacknowledged = diskRecord(port.file);
        assertEquals(SessionState.MEASURED, unacknowledged.state(), "fixture 必須讓 next 真正落盤後才讓 readback 失敗");
        assertEquals(previous, port.state.flushedRecords().get(SESSION), "readback 失敗不得更新 flushed authority");
        assertEquals(previous, port.state.records().get(SESSION), "readback 失敗後 current 必須還原為上一份 flushed authority");
        port.fault = Fault.NONE;
        var returning = previous.withProgress(previous.participants(), previous.spaceLeases(), SessionState.RETURNING, false);
        port.state.put(returning); port.state.save(port.file.toFile(), null);
        assertEquals(returning, diskRecord(port.file), "同 process 以 flushed SELECTABLE 的 checked RETURNING 覆寫未確認的 MEASURED");
    }

    /** H3 q2：abort 本身丟例外時必須真的隔離該 session；log 稱已隔離時狀態相符，之後任何寫出都只帶上一份 flushed authority。 */
    @Test void abortFailureQuarantinesSessionSoNoLaterWriteAdmitsUncheckedAuthority() throws Exception {
        var port = port(List.of(entry(0))); port.fault = Fault.FLUSH; port.abortFails = true;
        var previous = port.state.flushedRecords().get(SESSION);
        assertEquals(COMMIT_FAILED, select(port, key(0), PLAYER, 0));
        assertEquals(1, port.aborts); assertEquals(1, port.quarantines, "abort 失敗後改以隔離 fail-closed");
        assertEquals(java.util.Set.of(SESSION), port.state.quarantinedSessions(), "session 必須真的在隔離中");
        assertTrue(port.state.uncheckedSessions().isEmpty(), "隔離 session 不讓 recovery 等待");
        assertThrows(IllegalStateException.class, () -> port.state.put(
                previous.withProgress(previous.participants(), previous.spaceLeases(), SessionState.RETURNING, false)), "隔離 session 拒絕再寫入");
        port.fault = Fault.NONE;
        port.state.put(otherSession()); var disk = root.resolve("abort-failure-other-flush.dat"); port.state.save(disk.toFile(), null);
        assertEquals(previous, diskRecord(disk), "隔離 session 的未 checked SELECTED 不得被其他 session 的寫出承認");
        var batch = port(List.of(entry(-1))); batch.fault = Fault.FLUSH; batch.abortFails = true;
        assertTrue(commit(batch, List.of(key(-1), key(0))).sessionFailed());
        assertEquals(1, batch.quarantines); assertEquals(java.util.Set.of(SESSION), batch.state.quarantinedSessions(), "batch 路徑同樣隔離");
    }

    /** H3 fix round 1：提交失敗後未 checked authority 的處置，依實際結果分類（log 文字取自分類）；abort／quarantine 的例外附在原失敗上。 */
    @Test void containmentClassifiesWhatActuallyHappened() {
        record Case(String name, Boolean abort, Boolean quarantine, boolean current, CandidateLedgerService.Containment expected, int suppressed) {}
        var next = port(List.of()).initial;
        var cases = List.of(
                new Case("CAS 還原成功", true, true, true, CandidateLedgerService.Containment.RESTORED, 0),
                new Case("CAS 不符而隔離", false, true, true, CandidateLedgerService.Containment.QUARANTINED, 0),
                new Case("abort 失敗後隔離", null, true, true, CandidateLedgerService.Containment.QUARANTINED_AFTER_ABORT_FAILURE, 1),
                new Case("abort 與隔離都失敗", null, null, true, CandidateLedgerService.Containment.UNCONTAINED, 2),
                new Case("abort 失敗、隔離回 false、current 已不存在", null, false, false, CandidateLedgerService.Containment.RESTORED, 1),
                new Case("abort 失敗、隔離回 false、原本就已隔離", null, false, true, CandidateLedgerService.Containment.QUARANTINED, 1));
        assertAll(cases.stream().map(test -> () -> {
            var failure = new IllegalStateException("受控提交失敗");
            assertEquals(test.expected(), CandidateLedgerService.contain(scripted(test.abort(), test.quarantine(), test.current() ? next : null), next, failure), test.name());
            assertEquals(test.suppressed(), failure.getSuppressed().length, test.name());
        }));
    }
    /** abort／quarantine：TRUE／FALSE 為回傳值，null 為丟出例外。 */
    private static CandidateLedgerService.JournalPort scripted(Boolean abort, Boolean quarantine, SessionRecoveryRecord current) {
        return new CandidateLedgerService.JournalPort() {
            @Override public Map<UUID, SessionRecoveryRecord> flushedRecords() { throw new AssertionError("contain 不讀 flushed"); }
            @Override public SessionRecoveryRecord currentRecord(UUID sessionUuid) { return current; }
            @Override public void put(SessionRecoveryRecord record) { throw new AssertionError("contain 不寫入"); }
            @Override public void flush() { throw new AssertionError("contain 不寫出"); }
            @Override public boolean abortUnchecked(SessionRecoveryRecord expected) {
                if (abort == null) throw new IllegalStateException("abort 本身失敗");
                return abort;
            }
            @Override public boolean quarantine(UUID sessionUuid) {
                if (quarantine == null) throw new IllegalStateException("隔離本身失敗");
                return quarantine;
            }
        };
    }

    /** M4 quality Nit 3：失敗 log 的 cause 鏈有多節點環時，describe 必須在有限步內結束（逐字輸出見 FailureTextTest）。 */
    @Test void failureLogTerminatesOnMultiNodeCauseCycle() {
        var first = new IllegalStateException("cause 環 A"); var second = new IllegalStateException("cause 環 B");
        first.initCause(second); second.initCause(first);
        var port = port(List.of());
        var batch = assertTimeoutPreemptively(java.time.Duration.ofSeconds(10),
                () -> service.commitCandidates(port, OWNER, () -> { throw first; }, SESSION, List.of(key(0))), "batch 失敗 log");
        assertTrue(batch.sessionFailed()); assertTrue(batch.committedKeys().isEmpty()); assertEquals(0, port.puts);
        port.readFailure = first;
        assertEquals(REJECTED, assertTimeoutPreemptively(java.time.Duration.ofSeconds(10), () -> select(port, key(0), PLAYER, 0), "選擇拒絕 log"));
    }

    @Test void nonOwnerThreadAndUnhealthyReadRejectBeforeMutation() {
        var port = port(List.of(entry(0)));
        Runnable wrongThread = () -> { throw new IllegalStateException("非 owner thread"); };
        assertTrue(service.commitCandidates(port, wrongThread, this::inputs, SESSION, List.of(key(1))).sessionFailed());
        assertEquals(REJECTED, service.trySelect(port, wrongThread, SESSION, key(0), PLAYER, 0));
        assertEquals(0, port.reads); assertEquals(0, port.puts); assertEquals(0, port.flushes);
        port.failInitialRead = true;
        assertTrue(commit(port, List.of(key(1))).sessionFailed());
        assertEquals(REJECTED, select(port, key(0), PLAYER, 0));
    }

    private CandidateLedgerService.CandidateBatchResult commit(Port port, List<DoorKey> keys) {
        return service.commitCandidates(port, OWNER, this::inputs, SESSION, keys);
    }
    private CandidateLedgerService.SelectionOutcome select(Port port, DoorKey key, UUID player, long time) {
        return service.trySelect(port, OWNER, SESSION, key, player, time);
    }
    private CandidateLedgerService.CandidateInputs inputs() {
        return new CandidateLedgerService.CandidateInputs(resolver, UniverseDiscoveryState.fromRecords(List.of()));
    }
    private Port port(List<CandidateLedgerEntry> ledger) {
        return new Port(copy(fresh(), ledger, new CandidateSelection.Selectable(), SessionState.SUPERPOSITION));
    }
    private SessionRecoveryRecord fresh() {
        var chamber = new UUID(0, 10);
        var origin = new ChamberOriginAuthority(chamber, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD,
                BlockPos.ORIGIN, Direction.NORTH, ChamberInstanceKind.ORIGIN);
        var people = List.of(PLAYER, SECOND_PLAYER).stream().map(id -> new SessionRecoveryRecord.Participant(id,
                Vec3d.ZERO, Vec3d.ZERO, 0, 0, new NbtCompound(), false)).toList();
        return SessionRecoveryRecord.candidateAware(SESSION, chamber, origin, people,
                List.of(new SessionRecoveryRecord.SpaceLease(0, new BlockBox(0, 0, 0, 10, 10, 10))),
                SessionState.SUPERPOSITION, false, SessionSemantics.LATERAL_BUFF_MAINTAINED, policy);
    }
    private static SessionRecoveryRecord copy(SessionRecoveryRecord original, List<CandidateLedgerEntry> ledger,
            CandidateSelection selection, SessionState phase) {
        return new SessionRecoveryRecord(original.sessionUuid(), original.chamberUuid(), original.origin(), original.participants(),
                original.spaceLeases(), phase, false, original.semantics(), original.candidateContext(), ledger, Optional.of(selection));
    }
    private static SessionRecoveryRecord changedProgress(SessionRecoveryRecord original, String change) {
        var people = new ArrayList<>(original.participants());
        if (change.equals("returned")) {
            var first = people.getFirst();
            people.set(0, new SessionRecoveryRecord.Participant(first.playerUuid(), first.sourcePosition(), first.sourceVelocity(),
                    first.yaw(), first.pitch(), first.quantumStateSnapshot(), true));
        }
        var leases = change.equals("leases")
                ? List.of(new SessionRecoveryRecord.SpaceLease(1, new BlockBox(20, 0, 0, 30, 10, 10)))
                : original.spaceLeases();
        return new SessionRecoveryRecord(original.sessionUuid(), original.chamberUuid(), original.origin(), people, leases,
                change.equals("state") ? SessionState.RETURNING : original.state(), original.restoreEntryEffectOnReturn(),
                original.semantics(), original.candidateContext(), original.candidateLedger(), original.candidateSelection());
    }
    private SessionRecoveryRecord otherSession() {
        var chamber = new UUID(0, 90);
        var origin = new ChamberOriginAuthority(chamber, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD,
                new BlockPos(64, 0, 0), Direction.NORTH, ChamberInstanceKind.ORIGIN);
        var person = new SessionRecoveryRecord.Participant(new UUID(0, 92), Vec3d.ZERO, Vec3d.ZERO, 0, 0, new NbtCompound(), false);
        return SessionRecoveryRecord.candidateAware(new UUID(0, 91), chamber, origin, List.of(person),
                List.of(new SessionRecoveryRecord.SpaceLease(5, new BlockBox(100, 0, 0, 110, 10, 10))),
                SessionState.ARMING, false, SessionSemantics.LATERAL_BUFF_MAINTAINED, policy);
    }
    private static SessionRecoveryRecord diskRecord(Path file) throws java.io.IOException {
        var decoded = SessionRecoveryState.fromNbt(dev.quantumchamber.persistence.SessionJournalStore.read(file).getCompound("data"));
        decoded.requireHealthy();
        return decoded.flushedRecords().get(SESSION);
    }
    private static DoorKey key(long station) { return key(station, false); }
    private static DoorKey key(long station, boolean positive) {
        return new DoorKey(SESSION, station, positive ? DoorWallSide.POSITIVE_LATERAL : DoorWallSide.NEGATIVE_LATERAL);
    }
    private static CandidateLedgerEntry entry(long station) {
        byte[] bytes = new byte[32]; ByteBuffer.wrap(bytes).putLong(station);
        return new CandidateLedgerEntry(key(station), new QuantumCandidate.Source(new CandidateId(new CandidateBytes(bytes))));
    }

    private enum Fault { NONE, PUT, FLUSH, READ_THROW, READ_STALE, READ_MISSING, READ_CHANGED, WRITE_THEN_FAIL }
    private final class Port implements CandidateLedgerService.JournalPort {
        private final SessionRecoveryState state;
        private final SessionRecoveryRecord initial;
        private final Path file;
        private int puts, flushes, reads, aborts, quarantines;
        private boolean failInitialRead, abortFails;
        private RuntimeException readFailure;
        private Fault fault = Fault.NONE;
        Port(SessionRecoveryRecord initial) {
            this.initial = initial; file = root.resolve(UUID.randomUUID() + ".dat");
            var seed = new SessionRecoveryState(); seed.put(initial);
            state = SessionRecoveryState.fromNbt(seed.writeNbt(new NbtCompound()));
        }
        @Override public Map<UUID, SessionRecoveryRecord> flushedRecords() {
            reads++;
            if (readFailure != null) throw readFailure;
            if (failInitialRead) throw new IllegalStateException("初次讀取失敗");
            if (flushes > 0) {
                if (fault == Fault.READ_THROW) throw new IllegalStateException("readback 失敗");
                if (fault == Fault.READ_STALE) return Map.of(SESSION, initial);
                if (fault == Fault.READ_MISSING) return Map.of();
                if (fault == Fault.READ_CHANGED) {
                    var actual = state.flushedRecords().get(SESSION);
                    var people = new ArrayList<>(actual.participants()); var first = people.getFirst();
                    people.set(0, new SessionRecoveryRecord.Participant(first.playerUuid(), first.sourcePosition(), first.sourceVelocity(),
                            first.yaw(), first.pitch(), first.quantumStateSnapshot(), true));
                    return Map.of(SESSION, new SessionRecoveryRecord(actual.sessionUuid(), actual.chamberUuid(), actual.origin(),
                            people, actual.spaceLeases(), actual.state(), false, actual.semantics(), actual.candidateContext(),
                            actual.candidateLedger(), actual.candidateSelection()));
                }
            }
            return state.flushedRecords();
        }
        @Override public SessionRecoveryRecord currentRecord(UUID sessionUuid) { return state.records().get(sessionUuid); }
        @Override public void put(SessionRecoveryRecord record) {
            puts++;
            if (fault == Fault.PUT) throw new IllegalStateException("put 失敗");
            state.put(record);
        }
        @Override public boolean abortUnchecked(SessionRecoveryRecord expected) {
            aborts++;
            if (abortFails) throw new IllegalStateException("abort 本身失敗");
            return state.abortUnchecked(expected);
        }
        @Override public boolean quarantine(UUID sessionUuid) { quarantines++; return state.quarantine(sessionUuid); }
        @Override public void flush() {
            flushes++;
            if (fault == Fault.FLUSH) throw new IllegalStateException("flush 失敗");
            if (fault == Fault.WRITE_THEN_FAIL) {
                // 正式檔已原子替換為 next，但 strict readback 失敗；flushed authority 不得前進。
                var wrapped = new NbtCompound(); wrapped.put("data", state.writeNbt(new NbtCompound()));
                net.minecraft.nbt.NbtHelper.putDataVersion(wrapped);
                try { dev.quantumchamber.persistence.SessionJournalStore.write(file, wrapped); }
                catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
                throw new java.io.UncheckedIOException(new java.io.IOException("受控 readback 失敗"));
            }
            state.save(file.toFile(), null);
        }
    }

}
