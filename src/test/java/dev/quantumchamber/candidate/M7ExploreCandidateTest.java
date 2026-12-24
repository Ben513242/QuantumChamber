package dev.quantumchamber.candidate;

import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.candidate.CandidateLedgerService.CandidateInputs;
import dev.quantumchamber.candidate.CandidateLedgerService.ExploreProgress;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.collapse.CollapseLogCapture;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.corridor.DoorKey.DoorWallSide;
import dev.quantumchamber.corridor.HomeDoorLayout;
import dev.quantumchamber.persistence.HomeJournalBudget;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState.CommitResult;
import dev.quantumchamber.persistence.SessionSemantics;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DesiredAvailability;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.GenerationSettingsSnapshot;
import dev.quantumchamber.universe.Minecraft121VanillaPresetProfileProvider;
import dev.quantumchamber.universe.SeedPolicy;
import dev.quantumchamber.universe.ServerSettingsContext;
import dev.quantumchamber.universe.UniverseDefinition;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import dev.quantumchamber.universe.UniverseProfileRegistry;
import dev.quantumchamber.universe.UniverseRecord;
import dev.quantumchamber.universe.UniverseRegistryState;
import dev.quantumchamber.universe.UniverseWorldDescriptor;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntPredicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.SimpleRegistry;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.dimension.DimensionOptions;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * M8 T7（spec 第 4 節、7.4、D-9、D-20、D-27；V04、V06、V18 的 JUnit 部分）：投影走廊的候選批次。走廊與 journal 換成記憶體裡的列，tick 由測試給；
 * 真的 checked 寫入與走廊由 {@code M7ExploreCorridorGameTests} 驗。
 */
class M7ExploreCandidateTest {
    private static final UUID SESSION = CandidateDerivationTest.SESSION, CHAMBER = new UUID(8, 1), PLAYER = new UUID(8, 2);
    private static final UniverseId STATION = UniverseId.of(new UUID(8, 3)), ELSEWHERE = UniverseId.of(new UUID(8, 4));
    private static final SourceFamilyRef HERE = new SourceFamilyRef.Catalog(STATION, DimensionRole.OVERWORLD);
    private static final long STATION_SEED = 20261207, CANONICAL_SEED = 42;
    /** 候選 bucket：0..4 SOURCE、5..24 EXISTING、25..99 NEW（spec 第 4 節）。 */
    private static final IntPredicate NEW = bucket -> bucket >= 25, OTHER = NEW.negate();

    @TempDir Path root;
    private final CandidateLedgerService service = new CandidateLedgerService();
    private CandidateEntropyState entropy;
    private UniverseDiscoveryState discovery;

    @BeforeEach void prepare() throws Exception {
        net.minecraft.SharedConstants.createGameVersion();
        entropy = CandidateEntropyStateTest.fixedState(root, CandidateDerivationTest.SECRET);
        discovery = UniverseDiscoveryState.fromRecords(List.of(new UniverseDiscoveryRecord(STATION, 0, 0, Optional.of(PLAYER), true),
                new UniverseDiscoveryRecord(ELSEWHERE, 1, 0, Optional.of(PLAYER), true)));
    }

    /** HOME 門只在投影走廊不是候選；從 A 出發的列，同一個 DoorKey 照樣寫進 ledger。 */
    @Test void homeKeyExcludedOnlyForExploreRows() {
        var home = HomeDoorLayout.key(SESSION); var others = doors(OTHER, 2, 4);
        var all = new HashSet<>(others); all.add(home);
        var port = new Port(row(List.of())); var progress = new ExploreProgress();
        var due = progress.due(all, 0);
        assertEquals(new HashSet<>(others), new HashSet<>(due), "HOME 門不是候選");
        commit(port, progress, due, refusing(), 0);
        assertEquals(new HashSet<>(others), port.keys());
        assertEquals(List.of(), new ExploreProgress().due(Set.of(home), 0), "沒有退避時，HOME 門也不送出");
        var legacy = new LegacyPort();
        var result = service.commitCandidates(legacy, () -> {}, () -> new CandidateInputs(new CandidateResolver(entropy), discovery), SESSION, List.of(home));
        assertFalse(result.sessionFailed()); assertEquals(List.of(home), result.committedKeys());
        assertEquals(home, legacy.record.candidateLedger().getFirst().doorKey());
    }

    /** 1.7.0 S1：從投影艙出發時，指定門通往指定的宇宙；同一批的其他門照抽。指定當站自己不成立，只有那一扇不發佈。 */
    @Test void chosenDoorLeadsToTheChosenUniverse() {
        var door = dev.quantumchamber.corridor.ChosenDoorLayout.key(SESSION); var others = doors(OTHER, 2, 4);
        var due = new ArrayList<>(others); due.add(door);
        var drawn = new Port(row(List.of())); var chosen = new Port(row(List.of())); var here = new Port(row(List.of()));
        commit(drawn, new ExploreProgress(), others, refusing(), 0);
        service.commitExplore(chosen, () -> {}, refusing(), SESSION, due, new ExploreProgress(), 0, Optional.of(ELSEWHERE));
        service.commitExplore(here, () -> {}, refusing(), SESSION, due, new ExploreProgress(), 0, Optional.of(STATION));
        // ledger 依站號排序，指定門在 station 1，排最前面。
        var ledger = chosen.row.explore().orElseThrow().candidateLedger();
        assertEquals(door, ledger.getFirst().doorKey());
        assertEquals(ELSEWHERE, assertInstanceOf(QuantumCandidate.Existing.class, ledger.getFirst().candidate()).universeId());
        assertEquals(drawn.row.explore().orElseThrow().candidateLedger(), ledger.subList(1, ledger.size()), "其他門不受指定影響");
        assertEquals(new HashSet<>(others), here.keys());
    }

    /**
     * NEW 的來源取不到、或寫入沒有成立：只有那些門延後，依 200、400… 重試；退避期間新的頁照常，NEW 直接延後、不再取來源。恢復之後發佈的內容與一開始就成功時相同。
     */
    @Test void failedKeysBackOffNewKeysStillPublish() {
        try (var settings = CandidateResolverTest.settingsFixture()) {
            var registry = CandidateResolverTest.builtinRegistry(); var lease = new Lease(settings.registries(), true);
            var snapshot = registry.createSnapshot("quantumchamber:vanilla_amplified_v1", 1, CandidateResolverTest.parameters("amplified", true), lease);
            var source = new Source(snapshot); var port = new Port(row(List.of())); var progress = new ExploreProgress();
            CandidateLedgerService.InputsLoader inputs = () -> new CandidateInputs(new CandidateResolver(entropy, registry, () -> lease), discovery, source::get);
            var firstNew = doors(NEW, 2, 5); var firstOther = doors(OTHER, 2, 5); var secondNew = doors(NEW, 2000, 3); var secondOther = doors(OTHER, 2000, 3);
            var first = union(firstNew, firstOther); var both = union(first, secondNew, secondOther);

            source.available = false;
            tick(port, progress, first, inputs, 10);
            assertEquals(new HashSet<>(firstOther), port.keys(), "同一批可以產生的門照常發佈");
            assertEquals(1, source.calls, "一批只取一次來源");
            for (int tick = 11; tick < 210; tick++) assertEquals(List.of(), progress.due(port.missing(first), tick), "退避期間不重試");
            tick(port, progress, both, inputs, 50);
            assertEquals(union(firstOther, secondOther), port.keys(), "退避期間新的頁照常發佈");
            assertEquals(1, source.calls, "已知取不到時不重取");
            assertEquals(List.of(), progress.due(port.missing(both), 209));
            tick(port, progress, both, inputs, 210);
            assertEquals(2, source.calls, "期滿之後再試一次"); assertEquals(union(firstOther, secondOther), port.keys());
            assertEquals(List.of(), progress.due(port.missing(both), 609), "第二次等 400 tick");
            source.available = true;
            tick(port, progress, both, inputs, 610);
            assertEquals(both, port.keys());

            var control = new Port(row(List.of())); tick(control, new ExploreProgress(), both, inputs, 0);
            assertEquals(control.row, port.row, "延後的門由同一個 DoorKey 推導，不重抽");

            // 寫入沒有成立：整批延後；下一批不受影響，期滿之後補上，退避歸零。
            var third = doors(OTHER, 4000, 4); var fourth = doors(OTHER, 6000, 4); var all = union(both, third, fourth);
            port.refusal = new CommitResult(CommitResult.Status.RESTORED, Optional.of(new IllegalStateException("受控寫出失敗")));
            tick(port, progress, union(both, third), inputs, 1000);
            port.refusal = null;
            assertEquals(both, port.keys());
            tick(port, progress, all, inputs, 1001);
            assertEquals(union(both, fourth), port.keys(), "退避只套在失敗的門");
            assertEquals(List.of(), progress.due(port.missing(all), 1199));
            tick(port, progress, all, inputs, 1200);
            assertEquals(all, port.keys());
        }
    }

    /**
     * 1.4.0 W2：投影走廊的規則和從原艙出發相同。達到上限之後的門沒有新宇宙、不取當站來源、沒有門延後；之前已經發佈的新宇宙門不變。
     * 沒有別的宇宙可去時，全部是「留在這裡」。
     */
    @Test void universeLimitStopsNewDoorsInTheProjectionCorridor() {
        try (var settings = CandidateResolverTest.settingsFixture()) {
            var registry = CandidateResolverTest.builtinRegistry(); var lease = new Lease(settings.registries(), true);
            var source = new Source(registry.createSnapshot("quantumchamber:vanilla_normal_v1", 1, CandidateResolverTest.parameters("normal", true), lease));
            var before = doors(NEW, 2, 3); var after = doors(NEW, 2000, 40);
            var port = new Port(row(List.of())); var progress = new ExploreProgress();
            tick(port, progress, new HashSet<>(before), () -> new CandidateInputs(new CandidateResolver(entropy, registry, () -> lease), discovery, source::get, false), 0);
            var published = port.row.explore().orElseThrow().candidateLedger();
            assertEquals(3, published.size());
            published.forEach(entry -> assertInstanceOf(QuantumCandidate.New.class, entry.candidate()));

            CandidateLedgerService.InputsLoader full = () -> new CandidateInputs(new CandidateResolver(entropy, registry, () -> lease), discovery,
                    from -> { throw new AssertionError("達到上限之後不取當站來源"); }, true);
            tick(port, progress, union(before, after), full, 1);
            var ledger = port.row.explore().orElseThrow().candidateLedger();
            assertEquals(published, ledger.subList(0, 3), "已經發佈的新宇宙門不變");
            assertEquals(union(before, after), port.keys(), "沒有門延後");
            for (var entry : ledger.subList(3, ledger.size())) {
                assertEquals(ELSEWHERE, assertInstanceOf(QuantumCandidate.Existing.class, entry.candidate()).universeId(), "當站不是可去的宇宙");
            }

            var alone = new Port(row(List.of())); var onlyStation = UniverseDiscoveryState.fromRecords(List.of(new UniverseDiscoveryRecord(STATION, 0, 0, Optional.of(PLAYER), true)));
            tick(alone, new ExploreProgress(), new HashSet<>(after), () -> new CandidateInputs(new CandidateResolver(entropy, registry, () -> lease), onlyStation,
                    from -> { throw new AssertionError("達到上限之後不取當站來源"); }, true), 0);
            assertEquals(new HashSet<>(after), alone.keys());
            alone.row.explore().orElseThrow().candidateLedger().forEach(entry -> assertInstanceOf(QuantumCandidate.Source.class, entry.candidate()));
        }
    }

    /** 來源取得到、只有一種 profile 產生不了：只延後那種門。其他 NEW 照常發佈，退避期間的新頁也是；這不是取不到來源。 */
    @Test void oneFailingProfileKeepsOtherNewDoors() {
        try (var settings = CandidateResolverTest.settingsFixture()) {
            // 沒有 amplified 的 provider；當站是 normal，所以只有 toggle 產生不了。
            var registry = new UniverseProfileRegistry(); registry.register(new Minecraft121VanillaPresetProfileProvider(dev.quantumchamber.universe.OverworldPreset.NORMAL)); registry.freeze();
            var lease = new Lease(settings.registries(), true);
            var source = new Source(registry.createSnapshot("quantumchamber:vanilla_normal_v1", 1, CandidateResolverTest.parameters("normal", true), lease));
            CandidateLedgerService.InputsLoader inputs = () -> new CandidateInputs(new CandidateResolver(entropy, registry, () -> lease), discovery, source::get);
            var first = doors(NEW, 2, 12); var second = doors(NEW, 2000, 6); var both = union(first, second);
            for (var page : List.of(first, second)) assertTrue(page.stream().anyMatch(this::toggles) && !toggles(page.getLast()), "前提：toggle 的門之後還有其他 NEW");
            var port = new Port(row(List.of())); var progress = new ExploreProgress();
            tick(port, progress, new HashSet<>(first), inputs, 0);
            assertEquals(withoutToggles(first), port.keys(), "同一批的其他 NEW 照常發佈");
            assertEquals(List.of(), progress.due(port.missing(new HashSet<>(first)), 1));
            tick(port, progress, both, inputs, 50);
            assertEquals(withoutToggles(both), port.keys(), "退避期間，新頁的其他 NEW 照常發佈");
            assertEquals(List.of(), progress.due(port.missing(both), 199));
            assertEquals(port.missing(both), new HashSet<>(progress.due(port.missing(both), 200)), "期滿只重試 toggle 的門");
        }
    }

    /**
     * 一批最多 256 扇。期滿時，排在前面、持續失敗的門不擠掉後面可以發佈的門：兩個 tick 內每扇失敗過的門都試過一次。整批寫不進時也只各試一次，再一起等下一次退避，不是每 tick 重試。
     */
    @Test void expiredRetryReachesDoorsBehindAFullBatch() {
        var stuck = doors(NEW, 2, 300); var behind = doors(OTHER, 2000, 3); var all = union(stuck, behind);
        var failure = new CommitResult(CommitResult.Status.RESTORED, Optional.of(new IllegalStateException("受控寫出失敗")));
        var port = new Port(row(List.of())); var progress = new ExploreProgress();
        tick(port, progress, all, refusing(), 10);
        port.refusal = failure; tick(port, progress, all, refusing(), 11); port.refusal = null;
        assertEquals(1, port.appends, "前提：後面的門寫入失敗過一次");
        for (int tick = 12; tick < 210; tick++) assertEquals(List.of(), progress.due(port.missing(all), tick));
        tick(port, progress, all, refusing(), 210);
        assertEquals(Set.of(), port.keys(), "前提：期滿的第一批都是持續失敗的門");
        tick(port, progress, all, refusing(), 211);
        assertEquals(new HashSet<>(behind), port.keys(), "後面的門在下一個 tick 發佈");
        for (int tick = 212; tick < 610; tick++) assertEquals(List.of(), progress.due(port.missing(all), tick), "其餘的門一起等第二次退避");

        var crowd = new HashSet<>(doors(OTHER, 2, 300)); var refused = new Port(row(List.of())); refused.refusal = failure; var waiting = new ExploreProgress();
        for (int tick = 1; tick <= 800; tick++) tick(refused, waiting, crowd, refusing(), tick);
        assertEquals(6, refused.appends, "300 扇分兩批：第 1、2、201、202、601、602 tick 各試一次");
        refused.refusal = null;
        tick(refused, waiting, crowd, refusing(), 1401); tick(refused, waiting, crowd, refusing(), 1402);
        assertEquals(crowd, refused.keys());
    }

    /**
     * 兩種容量：journal 的 16 MiB 是退避後重試，4096 筆是填滿之後不再試。讀不到 entropy 或 discovery 時整批延後，同樣退避後重試。都不丟例外，已發佈的門不變。
     * 寫入沒有成立時，WARN 依 journal 還能不能寫，說明其他門是否照常。
     */
    @Test void capacityStopsPublishingWithoutFailing() {
        var pad = new NbtCompound(); pad.putByteArray("Pad", new byte[17 << 20]);
        var full = assertThrows(HomeJournalBudget.CapacityExceeded.class, () -> HomeJournalBudget.requireReserved(pad));
        var published = doors(OTHER, 2, 3); var waiting = doors(OTHER, 2000, 3);
        var port = new Port(row(List.of())); var progress = new ExploreProgress();
        tick(port, progress, new HashSet<>(published), refusing(), 0);
        port.refusal = new CommitResult(CommitResult.Status.REJECTED, Optional.of(full)); port.appends = 0;
        for (int tick = 1; tick <= 800; tick++) tick(port, progress, union(published, waiting), refusing(), tick);
        assertEquals(3, port.appends, "第 1、201、601 tick 各試一次，不是每 tick");
        assertEquals(new HashSet<>(published), port.keys());
        port.refusal = null;
        tick(port, progress, union(published, waiting), refusing(), 1401);
        assertEquals(union(published, waiting), port.keys());

        try (var logs = new CollapseLogCapture()) {
            var unread = new Port(row(List.of())); var reading = new ExploreProgress(); int[] loads = {0};
            tick(unread, reading, new HashSet<>(published), refusing(), 0); unread.appends = 0;
            for (int tick = 1; tick <= 800; tick++) tick(unread, reading, union(published, waiting), () -> { loads[0]++; throw new IOException("受控讀檔失敗"); }, tick);
            assertEquals(3, loads[0], "讀不到檔案：第 1、201、601 tick 各讀一次，不是每 tick"); assertEquals(0, unread.appends);
            assertEquals(new HashSet<>(published), unread.keys());
            assertEquals(1, warns(logs, "候選無法提交").size(), "同一個原因一則 WARN");
            tick(unread, reading, union(published, waiting), refusing(), 1401);
            assertEquals(union(published, waiting), unread.keys());

            for (boolean writable : new boolean[] {true, false}) {
                var refused = new Port(row(List.of())); refused.writableAfterRefusal = writable;
                refused.refusal = new CommitResult(CommitResult.Status.RESTORED, Optional.of(new IllegalStateException("受控寫出失敗")));
                tick(refused, new ExploreProgress(), new HashSet<>(published), refusing(), 0);
                var warn = warns(logs, "候選寫入沒有成立（RESTORED）").getLast();
                assertTrue(warn.contains(writable ? "HOME 門與其他門照常" : "HOME 門與其他門也選不了"), () -> "WARN 說明實際影響（寫入之後" + (writable ? "可寫" : "不可寫") + "）：" + warn);
            }
        }

        // 結果不明的寫出或隔離期間：這個 tick 什麼都不算，也不算失敗。
        var blocked = new Port(row(List.of())); blocked.writable = false; var fresh = new ExploreProgress();
        commit(blocked, fresh, fresh.due(new HashSet<>(published), 0), () -> { throw new AssertionError("不能寫時不推導候選"); }, 0);
        blocked.writable = true;
        tick(blocked, fresh, new HashSet<>(published), refusing(), 1);
        assertEquals(new HashSet<>(published), blocked.keys());

        var ledger = new ArrayList<CandidateLedgerEntry>();
        for (int i = 0; i < 4096 - 2; i++) ledger.add(new CandidateLedgerEntry(new DoorKey(SESSION, -10_000 - i, DoorWallSide.NEGATIVE_LATERAL),
                new QuantumCandidate.Source(new CandidateId(new CandidateBytes(java.nio.ByteBuffer.allocate(32).putInt(i).array())))));
        var nearly = new Port(row(ledger)); var last = new ExploreProgress(); var more = doors(OTHER, 2, 5);
        for (int tick = 0; tick < 5; tick++) tick(nearly, last, new HashSet<>(more), refusing(), tick);
        assertEquals(4096, nearly.row.explore().orElseThrow().candidateLedger().size(), "填滿剩下的位置"); assertEquals(1, nearly.appends);
        assertTrue(nearly.row.explore().orElseThrow().candidateLedger().containsAll(ledger), "不丟掉既有候選");
        assertEquals(List.of(), last.due(nearly.missing(new HashSet<>(more)), 1_000_000), "滿了之後不再試");
    }

    /** 當站有自己的生成設定（schema2）時，來源是它的 seed 與設定；還沒 checked 就拒絕。schema1 的當站取 canonical。 */
    @Test void sourceSnapshotUsesStationCatalog() {
        try (var settings = CandidateResolverTest.settingsFixture()) {
            var registry = CandidateResolverTest.builtinRegistry(); var plain = new Lease(settings.registries(), false);
            var amplified = registry.createSnapshot("quantumchamber:vanilla_amplified_v1", 1, CandidateResolverTest.parameters("amplified", true), plain);
            var normal = registry.resolve(registry.createSnapshot("quantumchamber:vanilla_normal_v1", 1, CandidateResolverTest.parameters("normal", false), plain), plain)
                    .roles().get(DimensionRole.OVERWORLD);
            var lease = new Lease(withOverworld(settings.registries(), normal), false);
            var catalog = catalog(STATION, amplified);
            var station = source(HERE, lease, registry, () -> catalog);
            assertEquals(STATION_SEED, station.rootSeed()); assertEquals(amplified.toNbt(), station.settings().toNbt());

            var old = new UniverseRegistryState(); old.allocateOverworld(STATION.value(), 0);
            var legacy = UniverseRegistryState.fromNbt(old.writeNbt(new NbtCompound()));
            for (var canonical : List.of(source(HERE, lease, registry, () -> legacy),
                    source(new SourceFamilyRef.Vanilla(World.OVERWORLD, DimensionRole.OVERWORLD), lease, registry, () -> { throw new AssertionError("原版來源不讀 catalog"); }))) {
                assertEquals(CANONICAL_SEED, canonical.rootSeed());
                assertEquals(CandidateResolverTest.parameters("normal", false), canonical.settings().parameters());
            }
            catalog.changeAvailability(STATION, DesiredAvailability.EAGER_ENABLED);
            assertTrue(assertThrows(IllegalStateException.class, () -> source(HERE, lease, registry, () -> catalog)).getMessage().contains("尚未 checked"));
        }
    }

    // ---- fixture ----

    private static SourceGenerationSnapshot source(SourceFamilyRef from, ServerSettingsContext lease, UniverseProfileRegistry registry, Supplier<UniverseRegistryState> catalog) {
        return CandidateLedgerService.sourceSnapshot(from, lease, registry, catalog, () -> CANONICAL_SEED);
    }
    private static List<String> warns(CollapseLogCapture logs, String what) { return logs.messages(Level.WARN).stream().filter(message -> message.contains(what)).toList(); }
    /** 走廊的一個 tick：有該試的門才提交一批。 */
    private void tick(Port port, ExploreProgress progress, Set<DoorKey> doors, CandidateLedgerService.InputsLoader inputs, long tick) {
        var due = progress.due(port.missing(doors), tick);
        if (!due.isEmpty()) commit(port, progress, due, inputs, tick);
    }
    private void commit(Port port, ExploreProgress progress, List<DoorKey> due, CandidateLedgerService.InputsLoader inputs, long tick) {
        service.commitExplore(port, () -> {}, inputs, SESSION, due, progress, tick);
    }
    /** 沒有設定 registry 的輸入：SOURCE、EXISTING 照常，NEW 一律產生不了。 */
    private CandidateLedgerService.InputsLoader refusing() { return () -> new CandidateInputs(new CandidateResolver(entropy), discovery); }
    /** 從 station {@code from} 起，前 {@code count} 扇 bucket 符合 {@code kind} 的門。 */
    private List<DoorKey> doors(IntPredicate kind, long from, int count) {
        var derivation = new CandidateDerivation(entropy); var result = new ArrayList<DoorKey>();
        for (long station = from; result.size() < count; station++) {
            var key = new DoorKey(SESSION, station, DoorWallSide.NEGATIVE_LATERAL);
            if (kind.test(derivation.bucket(key, 2))) result.add(key);
        }
        return List.copyOf(result);
    }
    /** 這扇 NEW 門抽到 toggle。 */
    private boolean toggles(DoorKey key) {
        return NewUniverseIntent.selectedProfileId(3, new CandidateDerivation(entropy).derive(DerivationDomain.GENERATION_SEED_MATERIAL, key, 2)).equals(NewUniverseIntent.TOGGLE_AMPLIFIED_PROFILE_ID);
    }
    private Set<DoorKey> withoutToggles(Collection<DoorKey> doors) { var kept = new HashSet<>(doors); kept.removeIf(this::toggles); return kept; }
    private static Set<DoorKey> union(Collection<DoorKey> first, Collection<DoorKey> second) { var all = new HashSet<>(first); all.addAll(second); return all; }
    private static Set<DoorKey> union(Collection<DoorKey> first, Collection<DoorKey> second, Collection<DoorKey> third) { return union(union(first, second), third); }
    private HomeSessionRecord row(List<CandidateLedgerEntry> ledger) {
        var root = new ChamberOriginAuthority(CHAMBER, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, BlockPos.ORIGIN, Direction.NORTH, ChamberInstanceKind.ORIGIN);
        var entry = new HomeSessionRecord.EntryEndpoint(CHAMBER, STATION, UniverseKeys.world(STATION, DimensionRole.OVERWORLD).getValue(), DimensionRole.OVERWORLD, BlockPos.ORIGIN,
                Direction.NORTH, ChamberInstanceKind.PROJECTION);
        var context = new CandidatePolicySnapshot(Identifier.of("quantumchamber:m6_profiles_v1"), 3, 2, 5, 20, 75, 1, 4096, entropy.entropyFingerprint(), HERE, 0);
        return new HomeSessionRecord(SESSION, CHAMBER, root, entry, List.of(person()), List.of(lease()), SessionState.SUPERPOSITION,
                new HomeSessionRecord.Home(new HomeSessionRecord.Unselected(), -1, -1, -1, List.of(), List.of(), Optional.empty(), -1, new HomeSessionRecord.None(), Optional.empty()),
                Optional.of(new HomeSessionRecord.Explore(context, ledger, new CandidateSelection.Selectable(), new HomeSessionRecord.Destination.None(), Optional.empty())));
    }
    private static SessionRecoveryRecord.Participant person() { return new SessionRecoveryRecord.Participant(PLAYER, Vec3d.ZERO, Vec3d.ZERO, 0, 0, new NbtCompound(), false); }
    private static SessionRecoveryRecord.SpaceLease lease() { return new SessionRecoveryRecord.SpaceLease(0, new BlockBox(0, 0, 0, 6, 6, 6)); }

    /** schema2 的 catalog，只有一個已 checked 的宇宙。 */
    private static UniverseRegistryState catalog(UniverseId id, GenerationSettingsSnapshot settings) {
        var worlds = new EnumMap<DimensionRole, UniverseWorldDescriptor>(DimensionRole.class);
        for (var role : DimensionRole.values()) worlds.put(role, new UniverseWorldDescriptor(UniverseKeys.world(id, role), role, null, SeedPolicy.EXPLICIT_ROOT_SEED_V1, 1));
        var record = new UniverseRecord(new UniverseDefinition(2, id, 0, worlds), DesiredAvailability.DISABLED,
                new UniverseRecord.Generation(STATION_SEED, NewUniverseIntent.SAME_SEED_PROFILE_ID, 1, settings.toNbt(), UniverseRecord.Provenance.NEW_M6, null));
        var records = new NbtList(); records.add(record.toNbt());
        var nbt = new NbtCompound(); nbt.putInt("SchemaVersion", 2); nbt.put("Records", records);
        var catalog = UniverseRegistryState.fromNbt(nbt); catalog.requireHealthy(); return catalog;
    }
    /** {@code base} 加上 canonical 主世界的生成設定。 */
    private static DynamicRegistryManager.Immutable withOverworld(DynamicRegistryManager.Immutable base, DimensionOptions overworld) {
        var dimensions = new SimpleRegistry<>(RegistryKeys.DIMENSION, com.mojang.serialization.Lifecycle.stable());
        Registry.register(dimensions, DimensionOptions.OVERWORLD, overworld); dimensions.freeze();
        return new DynamicRegistryManager.ImmutableImpl(Stream.concat(base.streamAllRegistries(), Stream.of(new DynamicRegistryManager.Entry<>(RegistryKeys.DIMENSION, dimensions)))).toImmutable();
    }

    private record Lease(DynamicRegistryManager.Immutable registries, boolean sourceGenerateStructures) implements ServerSettingsContext {
        @Override public void requireValid() {}
    }
    /** 當站來源；可以暫時取不到，記下取了幾次。 */
    private static final class Source {
        private final GenerationSettingsSnapshot settings; private boolean available = true; private int calls;
        Source(GenerationSettingsSnapshot settings) { this.settings = settings; }
        SourceGenerationSnapshot get(SourceFamilyRef from) {
            calls++; assertEquals(HERE, from, "來源是當站");
            if (!available) throw new CandidateLedgerService.UnknownSourcePresetException();
            return new SourceGenerationSnapshot(STATION_SEED, settings);
        }
    }
    /** 記憶體裡的 M8 列。 */
    private static final class Port implements CandidateLedgerService.ExplorePort {
        private HomeSessionRecord row; private boolean writable = true, writableAfterRefusal = true; private CommitResult refusal; private int appends;
        Port(HomeSessionRecord row) { this.row = row; }
        @Override public HomeSessionRecord checkedRow(UUID sessionUuid) { return row; }
        @Override public boolean writable(UUID sessionUuid) { return writable; }
        @Override public CommitResult append(HomeSessionRecord expected, HomeSessionRecord next) {
            appends++; assertEquals(row, expected);
            if (refusal != null) { writable = writableAfterRefusal; return refusal; }
            row = next; return new CommitResult(CommitResult.Status.COMMITTED, Optional.empty());
        }
        Set<DoorKey> keys() {
            var keys = new HashSet<DoorKey>(); row.explore().orElseThrow().candidateLedger().forEach(entry -> keys.add(entry.doorKey())); return keys;
        }
        Set<DoorKey> missing(Set<DoorKey> doors) { var missing = new HashSet<>(doors); missing.removeAll(keys()); return missing; }
    }
    /** 記憶體裡的舊候選列（從 A 出發，M4 policy）。 */
    private final class LegacyPort implements CandidateLedgerService.JournalPort {
        private SessionRecoveryRecord record = SessionRecoveryRecord.candidateAware(SESSION, CHAMBER,
                new ChamberOriginAuthority(CHAMBER, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, BlockPos.ORIGIN, Direction.NORTH, ChamberInstanceKind.ORIGIN),
                List.of(person()), List.of(lease()), SessionState.SUPERPOSITION, false, SessionSemantics.LATERAL_BUFF_MAINTAINED,
                CandidateResolverTest.policy(entropy.entropyFingerprint(), 1, new SourceFamilyRef.Vanilla(World.OVERWORLD, DimensionRole.OVERWORLD)));
        private SessionRecoveryRecord current = record;
        @Override public Map<UUID, SessionRecoveryRecord> flushedRecords() { return Map.of(SESSION, record); }
        @Override public SessionRecoveryRecord currentRecord(UUID sessionUuid) { return current; }
        @Override public void put(SessionRecoveryRecord next) { current = next; }
        @Override public void flush() { record = current; }
        @Override public boolean abortUnchecked(SessionRecoveryRecord expected) { throw new AssertionError(); }
        @Override public boolean quarantine(UUID sessionUuid) { throw new AssertionError(); }
    }
}
