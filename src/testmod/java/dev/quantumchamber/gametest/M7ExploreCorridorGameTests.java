package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomePassageSupport.INSIDE_B;
import static dev.quantumchamber.gametest.M7HomePassageSupport.moveLive;
import static dev.quantumchamber.gametest.M7HomePassageSupport.plainDoor;
import static dev.quantumchamber.gametest.M7HomePassageSupport.power;
import static dev.quantumchamber.gametest.M7HomePassageSupport.useDoor;

import dev.quantumchamber.candidate.CandidateEntropyState;
import dev.quantumchamber.candidate.CandidateLedgerEntry;
import dev.quantumchamber.candidate.CandidateResolver;
import dev.quantumchamber.candidate.CandidateSelection;
import dev.quantumchamber.candidate.NewUniverseIntent;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.candidate.UniverseDiscoveryState;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.M7HomeFeedback;
import dev.quantumchamber.collapse.CollapseBackoff;
import dev.quantumchamber.collapse.CollapseService;
import dev.quantumchamber.collapse.DepartureRootCheck;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus;
import dev.quantumchamber.collapse.HomeTicketFaultFixture;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.corridor.HomeDoorLayout;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.JournalSession;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.Minecraft121SettingsLifecycle;
import dev.quantumchamber.universe.Minecraft121VanillaPresetProfileProvider;
import dev.quantumchamber.universe.OverworldPreset;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseLifecycleService;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.ActionResult;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.biome.BiomeKeys;
import net.minecraft.world.dimension.DimensionOptions;
import net.minecraft.world.gen.chunk.FlatChunkGenerator;
import net.minecraft.world.gen.chunk.FlatChunkGeneratorConfig;
import org.apache.logging.log4j.Level;

/**
 * M8 T7：從投影艙出發的走廊，HOME 門以外的側門都發佈成候選，內容以當站的宇宙為準；產生不了或寫不進的門只是不發佈（M8 spec 3.1、第 4 節，V04、V06、V18）。
 * M8 T8：選一般門、點 HOME 門時的占住，以及選定失敗與選定之後的點門（3.2～3.4、第 6 節，V05、V13、V14(b)）。
 * 出發都由玩家親手關門、真實協調器開始（{@link #depart}）。入場需要原生玩家 checkpoint，所以全部是 Windows 案。
 */
public final class M7ExploreCorridorGameTests implements FabricGameTest {
    private static final String NEW_UNAVAILABLE = "投影走廊的 NEW 候選取不到當站的來源設定", UNKNOWN_PRESET = "不支援來源 preset";

    // ---------------------------------------------------------------- 共用

    /**
     * 當站斷電、開門、復電（門開著不出發），再由玩家親手關門：真實協調器在同一次互動同步出發。SUPERPOSITION 就緒之後把 SID 交給 {@code then}。
     * 投影艙電路 spec 第 4 節（D1）：出發時 A 要有電；A 本來沒電的 fixture 只在出發的這一步供電，checked ARMING 之後扳回去（{@link HomeEntry#powerAForDeparture}）。
     */
    private static void depart(HomeEntry e, String label, Consumer<UUID> then) { depart(e, label, false, then); }

    /**
     * 同上。{@code rootUnloaded}：A 在遠處沒有載入（spec 4.1 的等待段）：關門的那一次不出發、開一段等待，A 載入之後由 B 的下一次定期刷新出發；等 checked ARMING 至多
     * 240 tick（等待段 200 tick 逾時，加上一次定期刷新）。
     */
    private static void depart(HomeEntry e, String label, boolean rootUnloaded, Consumer<UUID> then) {
        M7HomePassageSupport.holdBTicking(e.b, e.frame, e.hooks);
        // 等 load-sync：下面「門開著時復電不出發」的復電是一次 neighbor update，載入同步之前會被略過，那個負向斷言就恆真。
        M7HomeClosureGameTests.until(e.c, label + "/b_ready", 400, () -> M7HomePassageSupport.entryTicking(e.b, e.frame) && M7HomePassageSupport.loadSynced(e.bController), e.step(() -> {
            var player = e.player(0);
            power(e.b, e.frame, false);
            M7HomePassageSupport.enableEntry(e.b, e.frame, e.hooks);
            if (!plainDoor(e.b, e.frame, true)) e.c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "玩家親手開 B 門");
            power(e.b, e.frame, true);
            e.c.assertTrue(e.homeRow() == null, "門開著時復電不出發：" + e.homeRow());
            boolean lit = e.powerAForDeparture();
            e.c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "玩家親手關 B 門");
            if (!rootUnloaded) {
                var sid = e.requireArming("DEPARTURE_REJECTED（" + label + "）").sessionUuid();
                e.restoreAAfterDeparture(lit);
                awaitCorridor(e, sid, label, then);
                return;
            }
            e.c.assertTrue(e.homeRow() == null && DepartureRootCheck.waiting(e.server, e.b.getRegistryKey(), e.frame.controllerPos()),
                    "ROOT_NOT_WAITING（" + label + "）：A 沒有載入時關門先開等待段、不出發：row=" + e.homeRow());
            M7HomeClosureGameTests.until(e.c, label + "/root_loaded", 240, () -> e.homeRow() != null, e.step(() -> {
                var sid = e.requireArming("DEPARTURE_REJECTED（" + label + "，A 載入之後）").sessionUuid();
                awaitCorridor(e, sid, label, then);
            }), e.step(() -> { throw new GameTestException("ROOT_LOAD_NOT_DEPARTED（" + label + "）：A 載入之後沒有出發：waiting="
                    + DepartureRootCheck.waiting(e.server, e.b.getRegistryKey(), e.frame.controllerPos()) + " retry=" + e.bController.candidateRetryRequiresLow()); }));
        }), e.timeout(label + "/b_ready"));
    }

    /** 出發（checked ARMING）之後：等 SUPERPOSITION 就緒，期間列離開 ARMING 之後就必須一直在走廊；之後把 SID 交給 {@code then}。 */
    private static void awaitCorridor(HomeEntry e, UUID sid, String label, Consumer<UUID> then) {
        M7HomeClosureGameTests.until(e.c, label + "/superposition", 400, () -> {
            var row = e.homeRow();
            if (row == null || row.state() != SessionState.ARMING) requireInCorridor(e, sid, label);
            return e.superpositionReady();
        }, e.step(() -> then.accept(sid)), e.step(() -> { throw new GameTestException("CORRIDOR_NOT_READY（" + label + "）：row=" + e.homeRow() + " " + e.spaceDiagnostics(sid)); }));
    }

    /** 等 checked ledger 恰好涵蓋 {@code expected}（而且都可選）；走廊中途離開 SUPERPOSITION 就立刻失敗。 */
    static void awaitPublished(HomeEntry e, UUID sid, Set<DoorKey> expected, String label, Runnable then) {
        M7HomeClosureGameTests.until(e.c, label + "/published", 60, () -> {
            requireInCorridor(e, sid, label);
            return e.pages.selectableDoors(sid).equals(expected) && keys(e.ledger(sid)).containsAll(expected);
        }, e.step(then), e.step(() -> {
            var selectable = e.pages.selectableDoors(sid);
            throw new GameTestException("CANDIDATES_NOT_PUBLISHED（" + label + "）：60 tick 內沒有恰好發佈預期的門：published=" + selectable.size() + " expected=" + expected.size()
                    + " ledger=" + e.ledger(sid).size() + " row=" + (e.homeRow() == null ? null : e.homeRow().state()));
        }));
    }

    /** 列仍是這個 SID 未選定的 SUPERPOSITION，全員在走廊。 */
    private static void requireInCorridor(HomeEntry e, UUID sid, String label) {
        var row = e.homeRow();
        if (row == null || !row.sessionUuid().equals(sid) || row.state() != SessionState.SUPERPOSITION || row.selected() || e.player(0).getServerWorld() != e.corridor())
            throw new GameTestException("SESSION_FAILED_BY_CANDIDATES（" + label + "）：候選失敗不得讓走廊失敗、不得返還：row=" + row + " world=" + e.player(0).getServerWorld().getRegistryKey().getValue());
    }

    private static Set<DoorKey> keys(List<CandidateLedgerEntry> ledger) {
        var keys = new HashSet<DoorKey>();
        ledger.forEach(entry -> keys.add(entry.doorKey()));
        return keys;
    }

    private static CorridorPageManager.MappingView view(HomeEntry e, UUID sid) {
        var instances = e.pages.currentMappings(sid).instances();
        e.c.assertTrue(instances.size() == 1, "前提：一個 current 實例：" + instances.size());
        return instances.getFirst();
    }

    /** 換一次頁：參與者走到邏輯 z，正式 tick 準備新實例、搬移並退休舊實例，之後執行 {@code then}。只預先生成走廊 chunk，不呼叫換頁 API。 */
    static void remap(HomeEntry e, UUID sid, double z, String label, Runnable then) {
        var old = view(e, sid);
        long next = e.pages.currentMappings(sid).epoch() + 1;
        var slots = Set.of(old.ref().slotId());
        e.walkHome(sid, e.player(0), z);
        M7HomeClosureGameTests.until(e.c, label + "/union", 200, () -> e.newLeaseWritten(sid, slots), e.step(() -> {
            e.pregenerateNewLeases(sid, slots, label);
            M7HomeClosureGameTests.until(e.c, label + "/remapped", 600, () -> e.remapped(sid, old, next), e.step(then),
                    e.step(() -> { throw new GameTestException("REMAP_NOT_COMPLETED（" + label + "）：" + e.spaceDiagnostics(sid) + " row=" + e.homeRow()); }));
        }), e.timeout(label + "/union"));
    }

    private static Path root(MinecraftServer server) { return server.getSavePath(WorldSavePath.ROOT); }

    /** 這個案期間的 discovery 恰為 {@code ids}（依序、都由別人發現）；收尾還原成原本的內容，不影響同一個 server 的其他案。要在出發之前呼叫。 */
    static void discovery(HomeEntry e, List<UniverseId> ids) { discovery(e.server, e.hooks, ids); }

    /** 同上，沒有 {@code HomeEntry} 時（M9 T12：原地重建之前還沒有 B）。 */
    static void discovery(net.minecraft.server.MinecraftServer server, M2CorridorGameTests.TestHooks hooks, List<UniverseId> ids) {
        try {
            var original = UniverseDiscoveryState.load(root(server));
            hooks.add(() -> {
                try { original.save(root(server)); } catch (IOException failure) { throw new IllegalStateException("還原 discovery 失敗", failure); }
            });
            var empty = new NbtCompound();
            empty.putInt("SchemaVersion", 1);
            empty.put("Records", new NbtList());
            var state = UniverseDiscoveryState.fromNbt(empty);
            for (var id : ids) state = state.append(id, 0, UUID.randomUUID()).next();
            state.save(root(server));
        } catch (IOException failure) { throw new GameTestException("M8_T7_FIXTURE：寫 discovery 失敗：" + failure); }
    }

    // ---------------------------------------------------------------- V04：候選門與 HOME 門並存

    private static final List<Map.Entry<Direction, BlockPos>> FACINGS = List.of(Map.entry(Direction.NORTH, BlockPos.ORIGIN), Map.entry(Direction.SOUTH, new BlockPos(24, 0, 0)),
            Map.entry(Direction.EAST, new BlockPos(0, 0, 24)), Map.entry(Direction.WEST, new BlockPos(24, 0, 24)));

    /**
     * 四個朝向各一座艙：入口 overlay 全是 AIR，恰一扇 HOME 門，其餘完整側門都是一般 bulkhead、都已 checked 發佈；ledger 沒有 HOME key，HOME 門格不定位成候選，候選門格不定位成 HOME。
     * 最後一座再換一頁：新實例仍恰一扇 HOME 門，新的一般門照樣發佈，既有候選不變。每座都以當站斷電返還。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_candidates_beside_home_windows", tickLimit = 8000)
    public void explore_corridor_publishes_candidates_beside_home_door(TestContext c) { facing(c, new M2CorridorGameTests.TestHooks(), 0); }

    private static void facing(TestContext c, M2CorridorGameTests.TestHooks hooks, int index) {
        var at = FACINGS.get(index);
        boolean last = index == FACINGS.size() - 1;
        var label = "explore_corridor_publishes_candidates_beside_home_door/" + at.getKey();
        var e = new HomeEntry(c, 1, hooks, false, at.getKey(), at.getValue(), (server, id) -> M6ProfileProbePhases.fixtureSource(server, id, "normal"));
        e.guard(() -> {
            c.assertTrue(e.frame.outwardFacing() == at.getKey(), "M8_T7_PRECONDITION：艙的朝向是 " + at.getKey());
            depart(e, label, sid -> awaitPublished(e, sid, e.candidateKeys(sid), label, () -> {
                requireDoors(e, sid, label);
                if (last) nextPage(e, sid, label);
                else e.lowCancel(sid, label, () -> {
                    e.finishFixture();
                    facing(c, hooks, index + 1);
                });
            }));
        });
    }

    private static void nextPage(HomeEntry e, UUID sid, String label) {
        var before = e.ledger(sid);
        remap(e, sid, 96.5, label, () -> awaitPublished(e, sid, e.candidateKeys(sid), label + "/換頁", () -> {
            requireDoors(e, sid, label + "/換頁");
            var after = e.ledger(sid);
            e.c.assertTrue(after.containsAll(before) && after.size() > before.size(), "NEW_INSTANCE_NOT_PUBLISHED：新實例的門照樣發佈、既有候選不變：" + before.size() + "→" + after.size());
            e.lowCancel(sid, label, e::finish);
        }));
    }

    private static void requireDoors(HomeEntry e, UUID sid, String label) {
        var c = e.c;
        var view = view(e, sid);
        e.assertSingleHomeDoor(sid, view, label);
        for (var cell : e.overlayCells(sid)) c.assertTrue(e.corridor().getBlockState(cell).isAir(), "ENTRANCE_OVERLAY_NOT_AIR（" + label + "）：" + cell);
        var expected = e.candidateCells(sid, view);
        var homeAsCandidate = new ArrayList<BlockPos>();
        var mislocated = new ArrayList<BlockPos>();
        var candidateAsHome = new ArrayList<BlockPos>();
        e.bulkheads(view.bounds()).forEach((pos, marker) -> {
            var key = e.pages.candidateDoor(e.corridor(), pos).map(CorridorPageManager.CandidateDoorLocation::key);
            if (marker && key.isPresent()) homeAsCandidate.add(pos);
            if (!key.equals(Optional.ofNullable(expected.get(pos)))) mislocated.add(pos);
            if (!marker && e.pages.homeDoorAt(e.corridor(), pos).isPresent()) candidateAsHome.add(pos);
        });
        c.assertTrue(homeAsCandidate.isEmpty(), "HOME_DOOR_LOCATED_AS_CANDIDATE（" + label + "）：" + homeAsCandidate.size());
        c.assertTrue(candidateAsHome.isEmpty(), "CANDIDATE_LOCATED_AS_HOME（" + label + "）：" + candidateAsHome.size());
        c.assertTrue(mislocated.isEmpty(), "CANDIDATE_DOOR_MISLOCATED（" + label + "）：" + mislocated.size() + " " + mislocated.stream().limit(3).toList());
        var ledger = keys(e.ledger(sid));
        c.assertTrue(ledger.containsAll(expected.values()) && !ledger.contains(HomeDoorLayout.key(sid)), "HOME_KEY_IN_LEDGER（" + label + "）：ledger 涵蓋每扇候選門、沒有 HOME key：" + ledger.size());
    }

    /** 從 A 出發的走廊不變（D-9 只限投影走廊）：station 1 POSITIVE 仍是一般候選門，已 checked 發佈，真點門可以選定。選定之後的塌縮不在這裡驗，以 testmod 重設後正式返還。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_a_corridor_station1_windows", tickLimit = 4000)
    public void a_corridor_station1_positive_stays_candidate(TestContext c) {
        var label = "a_corridor_station1_positive_stays_candidate";
        var f = new M2CorridorGameTests.NativeEntry(c, 1);
        // 失敗時把選定重設、斷電，讓正式返還收掉這一趟；返還收尾之後才斷開玩家（FailureSettle）。
        UnaryOperator<Runnable> step = body -> () -> {
            try { body.run(); }
            catch (RuntimeException | Error failure) {
                try { abandon(f); } catch (RuntimeException | Error cleanup) { failure.addSuppressed(cleanup); }
                throw failure;
            }
        };
        c.waitAndRun(2, step.apply(() -> {
            f.power();
            M7HomeClosureGameTests.until(c, label + "/published", 800, () -> f.activeReady() && f.pages.selectableDoors(f.record().sessionUuid()).size() == 358, step.apply(() -> {
                var sid = f.record().sessionUuid();
                var key = HomeDoorLayout.key(sid);
                c.assertTrue(f.pages.selectableDoors(sid).contains(key) && f.record().candidateLedger().stream().anyMatch(entry -> entry.doorKey().equals(key)),
                        "A_STATION1_NOT_CANDIDATE：從 A 出發時 station 1 POSITIVE 仍是已發佈的候選門");
                var view = f.pages.currentMappings(sid).instances().getFirst();
                var player = f.players.getFirst().player();
                var cell = BlockPos.ofFloored(f.pages.toPhysical(view.ref(), new CorridorPageManager.LogicalPose(6.5, 1.5, 11.5, Vec3d.ZERO, 0, 0)).position());
                var near = f.pages.toPhysical(view.ref(), new CorridorPageManager.LogicalPose(3.5, 1, 11.5, Vec3d.ZERO, 0, 0));
                c.assertTrue(f.pages.candidateDoor(f.target, cell).map(CorridorPageManager.CandidateDoorLocation::key).equals(Optional.of(key))
                        && f.pages.selectableDoor(f.target, cell).equals(Optional.of(key)) && f.pages.homeDoorAt(f.target, cell).isEmpty(), "A_STATION1_NOT_CANDIDATE：這一格定位成候選門，不是 HOME 門");
                c.assertTrue(new SessionTransferService().move(player, f.target, near.position(), Vec3d.ZERO, near.yaw(), near.pitch()), "玩家走到門前");
                M5TestHooks.suspendCollapse(sid);
                var result = f.target.getBlockState(cell).onUse(f.target, player, new BlockHitResult(Vec3d.ofCenter(cell), Direction.WEST, cell, false));
                var record = f.record();
                c.assertTrue(result == ActionResult.SUCCESS && record.state() == SessionState.MEASURED && record.candidateSelection().orElseThrow() instanceof CandidateSelection.Selected selected
                        && selected.doorKey().equals(key), "A_STATION1_NOT_SELECTABLE：真點門選定 station 1 POSITIVE：" + result + " " + record.state() + " " + record.candidateSelection());
                M4CandidateTestAccess.resetMeasuredForTeardown(f.server, f.pages, sid);
                f.trustedTeardown((int) c.getTick() + 1, c::complete);
            }), step.apply(() -> {
                var record = f.record();
                throw new GameTestException("A_CORRIDOR_NOT_PUBLISHED：從 A 出發的 358 扇側門沒有發佈：" + (record == null ? null : record.state() + " " + record.candidateLedger().size()));
            }));
        }));
    }

    private static void abandon(M2CorridorGameTests.NativeEntry f) {
        try {
            var record = f.record();
            if (record != null) M4CandidateTestAccess.resetMeasuredForTeardown(f.server, f.pages, record.sessionUuid());
            if (f.context.getWorld().isReceivingRedstonePower(f.frame.controllerPos())) f.power();
        } finally {
            M7HomeCorridorGameTests.FailureSettle.settleThen(new M7HomeCorridorGameTests.Departure(f.server, f.controller().chamberUuid(), f.context.getWorld(), f.controller()), f::close);
        }
    }

    // ---------------------------------------------------------------- V06：以當站為準

    /**
     * 當站 B 是 amplified、seed 與 canonical 不同、有結構；canonical 是 normal、沒有結構。B 走廊的 NEW 都以 B 的 seed 與設定為來源：same-seed 照抄，toggle 翻成 normal，
     * random 換 seed、改 normal、保留 B 的結構設定。EXISTING 只會是別座艙發現的那個宇宙，不含 B 自己。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_station_rules_windows", tickLimit = 3000)
    public void station_rules_follow_entry_universe(TestContext c) {
        var label = "station_rules_follow_entry_universe";
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, false, Direction.NORTH, BlockPos.ORIGIN, (server, id) -> M6ProfileProbePhases.fixtureSource(server, id, "amplified"));
        e.guard(() -> {
            var here = e.entry.universeId();
            var elsewhere = UniverseId.of(UUID.randomUUID());
            var station = UniverseRegistryState.get(e.server).flushedRecords().get(here).generation();
            var settings = station.targetSettingsSnapshot();
            long canonicalSeed = e.server.getSaveProperties().getGeneratorOptions().getSeed();
            var lease = Minecraft121SettingsLifecycle.acquire(e.server);
            c.assertTrue(station.rootWorldSeed() != canonicalSeed && settings.getCompound("Parameters").getString("OverworldPreset").equals("amplified")
                    && settings.getCompound("Parameters").getByte("GenerateStructures") == 1 && !lease.sourceGenerateStructures()
                    && Minecraft121VanillaPresetProfileProvider.detectOverworldPreset(lease).equals(Optional.of(OverworldPreset.NORMAL)),
                    "M8_T7_PRECONDITION：B 與 canonical 的 seed、preset、結構設定都不同：station=" + station + " canonicalSeed=" + canonicalSeed);
            discovery(e, List.of(here, elsewhere));
            depart(e, label, sid -> awaitPublished(e, sid, e.candidateKeys(sid), label, () -> {
                var context = e.homeRow().explore().orElseThrow().candidateContext();
                c.assertTrue(context.sourceFamilyRef().equals(new SourceFamilyRef.Catalog(here, DimensionRole.OVERWORLD)), "SOURCE_NOT_STATION：" + context.sourceFamilyRef());
                var kinds = new HashMap<String, Integer>();
                for (var entry : e.ledger(sid)) {
                    var kind = switch (entry.candidate()) {
                        case QuantumCandidate.Source ignored -> "SOURCE";
                        case QuantumCandidate.Existing existing -> {
                            c.assertTrue(existing.universeId().equals(elsewhere), "EXISTING_POOL_NOT_STATION：EXISTING 只能是別座艙發現的宇宙，不含當站：" + existing.universeId() + " here=" + here);
                            yield "EXISTING";
                        }
                        case QuantumCandidate.New fresh -> requireStationIntent(c, fresh.intent(), station.rootWorldSeed(), settings);
                    };
                    kinds.merge(kind, 1, Integer::sum);
                }
                var every = new HashSet<>(NewUniverseIntent.profiles(NewUniverseIntent.CURRENT_POLICY));
                every.addAll(Set.of("SOURCE", "EXISTING"));
                c.assertTrue(kinds.keySet().equals(every), "M8_T7_PRECONDITION：每一種候選都出現，上面的斷言才都驗到：" + kinds);
                e.lowCancel(sid, label, e::finish);
            }));
        });
    }

    /** 一筆 NEW 的來源與目標都以當站為準；回傳 profile。 */
    private static String requireStationIntent(TestContext c, NewUniverseIntent intent, long seed, NbtCompound settings) {
        c.assertTrue(intent.sourceRootWorldSeed() == seed && intent.sourceSettingsSnapshot().toNbt().equals(settings),
                "NEW_SOURCE_NOT_STATION：NEW 的來源 seed 與設定都取當站：seed=" + intent.sourceRootWorldSeed() + " settings=" + intent.sourceSettingsSnapshot().toNbt());
        var target = intent.targetSettingsSnapshot().parameters();
        boolean follows = target.getByte("GenerateStructures") == 1 && switch (intent.profileId()) {
            case NewUniverseIntent.SAME_SEED_PROFILE_ID -> intent.rootWorldSeed() == seed && intent.targetSettingsSnapshot().toNbt().equals(settings);
            case NewUniverseIntent.TOGGLE_AMPLIFIED_PROFILE_ID -> intent.rootWorldSeed() == seed && target.getString("OverworldPreset").equals("normal");
            case NewUniverseIntent.RANDOM_PROFILE_ID -> intent.rootWorldSeed() != seed && target.getString("OverworldPreset").equals("normal");
            case NewUniverseIntent.LARGE_BIOMES_PROFILE_ID -> intent.rootWorldSeed() != seed && target.getString("OverworldPreset").equals("large_biomes");
            case NewUniverseIntent.SPIRAL_PROFILE_ID -> intent.rootWorldSeed() != seed && target.getString("OverworldPreset").equals("spiral");
            case NewUniverseIntent.FLOODED_PROFILE_ID -> intent.rootWorldSeed() != seed && target.getString("OverworldPreset").equals("flooded");
            default -> false;
        };
        c.assertTrue(follows, "NEW_TARGET_NOT_STATION：" + intent.profileId() + " 的目標以當站為基準：seed=" + intent.rootWorldSeed() + " target=" + target);
        return intent.profileId();
    }

    /**
     * 候選在出發時凍結：走廊中多了一個新發現的宇宙、再 {@code /reload}，context 與磁碟上的 ledger 逐位元不變；之後換兩頁，新的門仍用出發時的 pool（不含新發現的宇宙），
     * 既有候選逐位元不變。最後點一扇 {@code /reload} 之前就有候選的門，磁碟上選中的那一筆與凍結的 entry 逐位元相同。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_reload_keeps_candidates_windows", tickLimit = 4000)
    public void reload_keeps_frozen_explore_candidates(TestContext c) {
        var label = "reload_keeps_frozen_explore_candidates";
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, false);
        e.guard(() -> {
            var known = UniverseId.of(UUID.randomUUID());
            var late = UniverseId.of(UUID.randomUUID());
            discovery(e, List.of(known));
            e.beforeClose(() -> abandonGeneral(e));
            depart(e, label, sid -> awaitPublished(e, sid, e.candidateKeys(sid), label, () -> {
                var row = e.homeRow();
                var frozen = diskLedger(e, sid);
                try { UniverseDiscoveryState.load(root(e.server)).append(late, 1, UUID.randomUUID()).next().save(root(e.server)); }
                catch (IOException failure) { throw new GameTestException("M8_T7_FIXTURE：追加 discovery 失敗：" + failure); }
                M7HomePassageSupport.reload(e.server);
                e.hold(20, () -> {
                    requireInCorridor(e, sid, label);
                    if (!row.equals(e.homeRow())) throw new GameTestException("RELOAD_CHANGED_CANDIDATES：/reload 之後列不變：" + e.ledger(sid).size());
                }, () -> {
                    c.assertTrue(frozen.equals(diskLedger(e, sid)) && e.pages.selectableDoors(sid).equals(e.candidateKeys(sid)), "RELOAD_CHANGED_CANDIDATES：磁碟上的 ledger 逐位元不變、門照樣可選");
                    remap(e, sid, 192.5, label, () -> awaitPublished(e, sid, e.candidateKeys(sid), label + "/換頁", () -> {
                        var now = e.homeRow().explore().orElseThrow();
                        var disk = diskLedger(e, sid);
                        c.assertTrue(now.candidateContext().equals(row.explore().orElseThrow().candidateContext()) && disk.keySet().containsAll(frozen.keySet())
                                && frozen.entrySet().stream().allMatch(entry -> entry.getValue().equals(disk.get(entry.getKey()))), "FROZEN_CANDIDATES_CHANGED：換頁之後 context 與既有候選逐位元不變");
                        c.assertTrue(disk.size() > frozen.size() && now.candidateLedger().stream().noneMatch(entry -> entry.candidate() instanceof QuantumCandidate.Existing existing
                                && !existing.universeId().equals(known)), "POOL_NOT_FROZEN：新的門用出發時的 pool，不含之後發現的宇宙");
                        withoutPassage(e);
                        shown(e, 0, label + "（換頁之後）");
                        select(e, sid, 0, new DoorKey(sid, 24, DoorKey.DoorWallSide.NEGATIVE_LATERAL), label);
                        var chosen = diskLedger(e, sid);
                        c.assertTrue(chosen.size() == 1 && frozen.entrySet().containsAll(chosen.entrySet()), "SELECTED_NOT_FROZEN：選中的候選與 /reload 之前的 entry 逐位元相同：" + chosen.keySet());
                        settleGeneral(e, sid, label, e::finish);
                    }));
                });
            }));
        });
    }

    /** 磁碟上這個 SID 的候選：門的原始 NBT → 候選的原始 NBT。 */
    private static Map<NbtElement, NbtElement> diskLedger(HomeEntry e, UUID sid) {
        var row = M7HomeCorridorGameTests.diskRow(e.server, sid);
        e.c.assertTrue(row != null, "磁碟上有這一列");
        var entries = new HashMap<NbtElement, NbtElement>();
        for (var raw : row.getCompound("Explore").getList("CandidateLedger", NbtElement.COMPOUND_TYPE)) {
            var entry = (NbtCompound) raw;
            entries.put(entry.get("DoorKey"), entry.get("Candidate"));
        }
        return entries;
    }

    // ---------------------------------------------------------------- V18：NEW 的來源取不到

    /** M5 時期的宇宙（schema1：沒有自己的生成設定，與存檔同 seed、同設定），已物化。 */
    private static ServerWorld legacyUniverse(MinecraftServer server, UniverseId id) {
        var catalog = UniverseRegistryState.get(server);
        catalog.allocateOverworld(id.value(), catalog.records().size());
        catalog.flush(server);
        var result = UniverseLifecycleService.materializeAllocated(server, id);
        if (!result.active()) throw new GameTestException("M8_T7_FIXTURE：schema1 宇宙沒有物化：" + result.detail());
        return result.world().orElseThrow();
    }

    /**
     * canonical 主世界的生成設定在這個案期間是 flat：換掉 registry entry 的值，production 的 preset 偵測讀到的就是真的 flat 設定（M7 的 GameTest server 本身是 normal）。
     * 已載入的世界不受影響；收尾還原。
     */
    private static void flatCanonical(HomeEntry e) {
        var registries = e.server.getRegistryManager();
        var entry = registries.get(RegistryKeys.DIMENSION).getEntry(DimensionOptions.OVERWORLD).orElseThrow();
        var normal = entry.value();
        var plains = registries.get(RegistryKeys.BIOME).getEntry(BiomeKeys.PLAINS).orElseThrow();
        e.hooks.add(() -> M4CandidateTestAccess.set(entry, "value", normal));
        M4CandidateTestAccess.set(entry, "value", new DimensionOptions(normal.dimensionTypeEntry(), new FlatChunkGenerator(new FlatChunkGeneratorConfig(Optional.empty(), plains, List.of()))));
        e.c.assertTrue(UniverseRegistryState.get(e.server).flushedRecords().get(e.entry.universeId()).generation() == null
                && Minecraft121VanillaPresetProfileProvider.detectOverworldPreset(Minecraft121SettingsLifecycle.acquire(e.server)).isEmpty(),
                "M8_T7_PRECONDITION：當站是 schema1，canonical 的 preset 認不出來");
    }

    private static final class NeedsStation extends RuntimeException { }

    /** {@code doors} 中不需要當站來源設定的門（SOURCE、EXISTING）與各自的候選：以凍結的 context 重新推導，會去要來源的就是 NEW。 */
    static Map<DoorKey, QuantumCandidate> withoutNew(HomeEntry e, UUID sid, Set<DoorKey> doors) {
        var context = e.homeRow().explore().orElseThrow().candidateContext();
        var result = new HashMap<DoorKey, QuantumCandidate>();
        try {
            var resolver = new CandidateResolver(CandidateEntropyState.loadOrCreate(root(e.server), true), Minecraft121SettingsLifecycle.registry(), () -> { throw new NeedsStation(); });
            var pool = UniverseDiscoveryState.load(root(e.server)).eligibleSnapshot(context.discoveryWatermark(), context.sourceFamilyRef());
            for (var key : doors) {
                try { result.put(key, resolver.resolve(key, context, pool, () -> { throw new NeedsStation(); })); }
                catch (IllegalStateException fresh) { if (!(fresh.getCause() instanceof NeedsStation)) throw fresh; }
            }
        } catch (IOException failure) { throw new GameTestException("M8_T7_FIXTURE：讀 entropy 或 discovery 失敗：" + failure); }
        return result;
    }

    /** 只有 SOURCE、EXISTING 發佈，內容與重新推導的相同，沒有任何 NEW；WARN 恰一則、原因是認不出 preset。 */
    private static void requireNewHidden(HomeEntry e, UUID sid, LogCapture capture, Map<DoorKey, QuantumCandidate> expected, String label) {
        var ledger = e.ledger(sid);
        e.c.assertTrue(ledger.stream().noneMatch(entry -> entry.candidate() instanceof QuantumCandidate.New), "NEW_PUBLISHED_WITHOUT_SOURCE（" + label + "）：NEW 一律不發佈");
        e.c.assertTrue(expected.entrySet().stream().allMatch(door -> ledger.contains(new CandidateLedgerEntry(door.getKey(), door.getValue()))), "CANDIDATE_REDRAWN（" + label + "）：其他門的候選照原本的推導");
        var warns = capture.matching(Level.WARN, NEW_UNAVAILABLE, sid.toString());
        e.c.assertTrue(warns.size() == 1 && warns.getFirst().message().contains(UNKNOWN_PRESET), "NEW_SOURCE_WARN_NOT_ONCE（" + label + "）：同一趟、同一個原因恰一則 WARN：" + warns.size());
    }

    /**
     * 認不出 preset 的站：B 是 schema1 的宇宙，canonical 是 flat。B 走廊的 NEW 一律不發佈；SOURCE、EXISTING 照常；過了第一次退避重試仍不失敗、沒有返還、WARN 仍恰一則；HOME 門可選，
     * 走完整趟回到 A。之後回到 B 再出發不會被彈回；走到新的頁，SOURCE、EXISTING 的新門在 NEW 的退避期間照常發佈。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_unknown_preset_windows", tickLimit = 8000)
    public void unknown_preset_station_hides_new_doors_only(TestContext c) {
        var label = "unknown_preset_station_hides_new_doors_only";
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, true, Direction.NORTH, BlockPos.ORIGIN, M7ExploreCorridorGameTests::legacyUniverse);
        e.guard(() -> {
            discovery(e, List.of(e.entry.universeId(), UniverseId.of(UUID.randomUUID())));
            flatCanonical(e);
            var capture = new LogCapture("quantumchamber");
            hooks.add(capture::close);
            depart(e, label, sid -> {
                var expected = withoutNew(e, sid, e.candidateKeys(sid));
                c.assertTrue(expected.values().stream().anyMatch(QuantumCandidate.Source.class::isInstance) && expected.values().stream().anyMatch(QuantumCandidate.Existing.class::isInstance)
                        && expected.size() < e.candidateKeys(sid).size(), "M8_T7_PRECONDITION：SOURCE、EXISTING、NEW 三種門都有：" + expected.size());
                awaitPublished(e, sid, expected.keySet(), label, () -> {
                    requireNewHidden(e, sid, capture, expected, label);
                    // 1.4.0 W4：候選產生不了的門不會等一下就好，點了照舊沒有提示（不說「新走廊還在生成」）。
                    var hidden = e.candidateKeys(sid).stream().filter(key -> !expected.containsKey(key)).min(Comparator.comparingLong(key -> Math.abs(key.logicalStationIndex() - 1))).orElseThrow();
                    shown(e, 0, label);
                    requireHint(e, hidden, List.of(), "候選產生不了的門");
                    var row = e.homeRow();
                    e.hold(CollapseBackoff.INITIAL_TICKS + 10, () -> {
                        requireInCorridor(e, sid, label);
                        if (!row.equals(e.homeRow())) throw new GameTestException("NEW_PUBLISHED_WITHOUT_SOURCE（" + label + "/重試）：列不變：" + e.ledger(sid).size());
                    }, () -> {
                        requireNewHidden(e, sid, capture, expected, label + "/重試");
                        M7HomeEntryTripGameTests.selectAndReturn(c, e, sid, 0, label, () -> M7HomeEntryTripGameTests.awaitReady(c, e, sid, label,
                                () -> M7HomeEntryTripGameTests.stepAcross(e, 0, () -> arrivedHome(e, sid, capture, label))));
                    });
                });
            });
        });
    }

    private static void arrivedHome(HomeEntry e, UUID sid, LogCapture capture, String label) {
        e.c.assertTrue(M7HomePassageSupport.arrivedAt(e.server, e.player(0), e.frame, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.OUTSIDE_MIDLINE),
                "HOME_BLOCKED_BY_CANDIDATES：NEW 取不到來源時仍可經 HOME 門回到 A：" + e.player(0).getServerWorld().getRegistryKey().getValue() + " row=" + e.homeRow());
        moveLive(e, 0, e.a, INSIDE_B, "到達者移到 A 艙內");
        e.awaitReleased(sid, label + "/home", null, () -> {
            moveLive(e, 0, e.b, INSIDE_B, "回到 B 艙內");
            depart(e, label + "/again", next -> {
                var first = withoutNew(e, next, e.candidateKeys(next));
                awaitPublished(e, next, first.keySet(), label + "/again", () -> {
                    var backoff = (CollapseBackoff) M4CandidateTestAccess.get(M4CandidateTestAccess.get(M4CandidateTestAccess.space(e.pages, next), "candidateProgress"), "backoff");
                    long retryAt = backoff.retryAtTick();
                    remap(e, next, 192.5, label + "/again", () -> {
                        var expected = withoutNew(e, next, e.candidateKeys(next));
                        e.c.assertTrue(!first.keySet().containsAll(expected.keySet()), "M8_T7_PRECONDITION：新的頁有 SOURCE 或 EXISTING 的新門：" + expected.size());
                        awaitPublished(e, next, expected.keySet(), label + "/again/換頁", () -> {
                            e.c.assertTrue(backoff.retryAtTick() == retryAt && e.server.getTicks() < retryAt,
                                    "M8_T7_PRECONDITION：新門在換頁之前排定的那次退避期間發佈：retryAt=" + retryAt + "→" + backoff.retryAtTick() + " tick=" + e.server.getTicks());
                            requireNewHidden(e, next, capture, expected, label + "/again/換頁");
                            e.lowCancel(next, label + "/again", e::finish);
                        });
                    });
                });
            });
        });
    }

    /**
     * 最壞情況：同一種站，另外沒有任何去過的宇宙（EXISTING 的門都變成 NEW），A 也斷電，所以只剩 SOURCE 的門，HOME 門鎖住。藥效到期時全員回 exact B、列移除；再出發一次，
     * 喝牛奶同樣回到 B。沒有人被困超過藥效時間。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_unknown_preset_worst_case_windows", tickLimit = 5000)
    public void unknown_preset_worst_case_returns_by_expiry(TestContext c) {
        var label = "unknown_preset_worst_case_returns_by_expiry";
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, false, Direction.NORTH, BlockPos.ORIGIN, M7ExploreCorridorGameTests::legacyUniverse);
        e.guard(() -> {
            discovery(e, List.of(e.entry.universeId()));
            flatCanonical(e);
            var capture = new LogCapture("quantumchamber");
            hooks.add(capture::close);
            var player = e.player(0);
            stranded(e, capture, label + "/到期", () -> {
                player.removeStatusEffect(ModEffects.QUANTUM_STATE);
                player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1));
                // 假連線不經網路 tick，效果不會自己倒數；執行原生 network handler 用的 playerTick，讓它自然到期（比照 T6）。
                player.playerTick();
                c.assertTrue(!player.hasStatusEffect(ModEffects.QUANTUM_STATE), "藥效自然到期");
            }, () -> {
                player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1_000_000));
                stranded(e, capture, label + "/牛奶", () -> c.assertTrue(player.clearStatusEffects(), "喝牛奶"), e::finish);
            });
        });
    }

    /** 出發 → 只有 SOURCE 發佈、HOME 門鎖住 → {@code cause} 讓藥效消失 → 回 exact B、列移除 → {@code then}。 */
    private static void stranded(HomeEntry e, LogCapture capture, String label, Runnable cause, Runnable then) {
        var c = e.c;
        var player = e.player(0);
        depart(e, label, sid -> {
            var expected = withoutNew(e, sid, e.candidateKeys(sid));
            c.assertTrue(expected.values().stream().allMatch(QuantumCandidate.Source.class::isInstance), "M8_T7_PRECONDITION：沒有 EXISTING：" + expected.size());
            awaitPublished(e, sid, expected.keySet(), label, () -> {
                requireNewHidden(e, sid, capture, expected, label);
                e.walkHome(sid, player, 11.5);
                M7HomeEntryGameTests.hud(c, e.f.players.getFirst(), label + "（點 HOME 之前）");
                M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, player, M7HomeSelectGameTests.doorCell(e, sid)));
                M7HomeClosureGameTests.until(c, label + "/locked", 220, () -> !M7HomeSelectGameTests.hasSelectLease(e, sid) && M7HomeSelectGameTests.selectRequestPlayer(e) == null, e.step(() -> {
                    requireInCorridor(e, sid, label);
                    var shown = M7HomeEntryGameTests.hud(c, e.f.players.getFirst(), label + "（點 HOME 之後）");
                    c.assertTrue(shown.overlays().contains(M7HomeFeedback.key(M7HomeFeedback.Reason.ROOT_UNPOWERED)), "M8_T7_PRECONDITION：A 斷電，HOME 門鎖住：" + shown);
                    cause.run();
                    M7HomeClosureGameTests.until(c, label + "/returning", 60, () -> e.homeRow() != null && e.homeRow().state() == SessionState.RETURNING, e.step(() -> {
                        // 返還不看電；斷電只是不讓協調器在收尾之後立刻再出發。
                        power(e.b, e.frame, false);
                        e.awaitReleased(sid, label + "/returned", null, () -> {
                            c.assertTrue(e.inB(player), "STRANDED：藥效消失之後必須回到 exact B：" + player.getServerWorld().getRegistryKey().getValue() + " " + player.getPos());
                            then.run();
                        });
                    }), e.step(() -> { throw new GameTestException("STRANDED（" + label + "）：藥效消失之後沒有開始返還：row=" + e.homeRow()); }));
                }), e.timeout(label + "/locked"));
            });
        });
    }

    // ---------------------------------------------------------------- 選門：HOME 占住與一般門（M8 spec 3.2～3.4、第 6 節；V05、V13、V14(b)，D-21、D-28）

    private static final String CHECKING_ROOT = M7HomeFeedback.key(M7HomeFeedback.Reason.CHECKING_ROOT), CHECK_TIMEOUT = M7HomeFeedback.key(M7HomeFeedback.Reason.CHECK_TIMEOUT),
            ROOT_UNPOWERED = M7HomeFeedback.key(M7HomeFeedback.Reason.ROOT_UNPOWERED), ROOT_DISABLED = M7HomeFeedback.key(M7HomeFeedback.Reason.ROOT_DISABLED),
            ROOT_INVALID = M7HomeFeedback.key(M7HomeFeedback.Reason.ROOT_INVALID), ROOT_DESTROYED = M7HomeFeedback.key(M7HomeFeedback.Reason.ROOT_DESTROYED),
            HOME_SELECT_FAILED = M7HomeFeedback.key(M7HomeFeedback.Reason.SELECT_FAILED);
    /** M8 T8 的新提示。寫成字面，RED 階段 production 還沒有這些原因也能編譯。 */
    private static final String HOME_SELECTING = "message.quantumchamber.m8.home_selecting", DOOR_SELECT_FAILED = "message.quantumchamber.m8.select_failed";
    private static final String SELECTED_TEXT = "message.quantumchamber.candidate.selected", LOCKED_TEXT = "message.quantumchamber.candidate.locked", SELECT_FAULT = "M8_T8_SELECT_WRITE_FAULT";
    /** 甲（第 0 位）站在 HOME 門前，乙（第 1 位）站在一扇一般門前：走廊的邏輯 z。 */
    private static final double AT_HOME = 11.5, AT_DOOR = 19.5;

    /** 乙面前的一般門。 */
    private static DoorKey door(UUID sid) { return new DoorKey(sid, 2, DoorKey.DoorWallSide.NEGATIVE_LATERAL); }
    /** 隔壁的另一扇一般門。 */
    private static DoorKey nextDoor(UUID sid) { return new DoorKey(sid, 3, DoorKey.DoorWallSide.NEGATIVE_LATERAL); }

    /** 出發到走廊、候選都已發佈。參與者留在入口，收到的訊息還沒讀掉。 */
    static void published(HomeEntry e, String label, Consumer<UUID> then) {
        depart(e, label, sid -> awaitPublished(e, sid, e.candidateKeys(sid), label, () -> then.accept(sid)));
    }

    /** 出發到走廊、候選都已發佈，參與者各就定位，HUD 清空，再把 SID 交給 {@code then}。失敗時先收掉已選一般門的列（{@link #abandonGeneral}）。 */
    static void corridor(HomeEntry e, String label, Consumer<UUID> then) { corridor(e, label, false, then); }

    /** 同上；{@code rootUnloaded} 見 {@link #depart(HomeEntry, String, boolean, Consumer)}。 */
    static void corridor(HomeEntry e, String label, boolean rootUnloaded, Consumer<UUID> then) {
        e.beforeClose(() -> abandonGeneral(e));
        depart(e, label, rootUnloaded, sid -> awaitPublished(e, sid, e.candidateKeys(sid), label, () -> {
            for (int i = 0; i < e.f.players.size(); i++) {
                e.walkHome(sid, e.player(i), i == 0 ? AT_HOME : AT_DOOR);
                shown(e, i, label + "（就定位）");
            }
            then.accept(sid);
        }));
    }

    /** 第 {@code index} 位走到最近一扇候選是 {@code kind} 的門前，回傳那扇門。走廊一開始就有 357 扇一般門，三種候選都會有。 */
    static DoorKey approach(HomeEntry e, UUID sid, int index, Class<? extends QuantumCandidate> kind) {
        var door = e.ledger(sid).stream().filter(entry -> kind.isInstance(entry.candidate())).map(CandidateLedgerEntry::doorKey)
                .min(Comparator.comparingLong(key -> Math.abs(key.logicalStationIndex() - 1)))
                .orElseThrow(() -> new GameTestException("ENV_NO_SUCH_DOOR：走廊裡沒有 " + kind.getSimpleName() + " 的門：" + e.ledger(sid).size()));
        e.walkHome(sid, e.player(index), door.logicalStationIndex() * 8 + 3.5);
        return door;
    }

    /** 讀掉第 {@code index} 位參與者目前收到的 actionbar。 */
    private static List<String> shown(HomeEntry e, int index, String where) { return M7HomeEntryGameTests.hud(e.c, e.f.players.get(index), where).overlays(); }

    /** 提示只送點門者：輪到第 {@code index} 位點門之前，他沒有收過別人點門的提示。 */
    private static void requireNoMessage(HomeEntry e, int index, String where) {
        var overlays = shown(e, index, where);
        e.c.assertTrue(overlays.isEmpty(), "MESSAGE_TO_BYSTANDER（" + where + "）：提示只送點門者，第 " + (index + 1) + " 位這次點門之前就收到：" + overlays);
    }

    private static ActionResult clickHome(HomeEntry e, UUID sid, int index) { return M7HomeSelectGameTests.click(e, e.player(index), M7HomeSelectGameTests.doorCell(e, sid)); }

    private static ActionResult clickDoor(HomeEntry e, int index, DoorKey key) {
        return M7HomeSelectGameTests.click(e, e.player(index), e.doorCell(view(e, key.sessionUuid()), key, 2, 3));
    }

    /** 甲點 HOME 門受理，SELECT_CHECK 票擋住不 FULL：從這裡起是 HOME 占住。 */
    private static M7HomeSelectGameTests.Gate hold(HomeEntry e, UUID sid) {
        M7HomeSelectGameTests.requireAccepted(e, sid, clickHome(e, sid, 0));
        return M7HomeSelectGameTests.gateSelectTicket(e, sid);
    }

    /** 失敗訊息用：列目前的狀態；沒有列時是 null。 */
    private static SessionState state(HomeEntry e) { return e.homeRow() == null ? null : e.homeRow().state(); }

    private static boolean held(HomeEntry e, UUID sid) {
        return e.player(0).getUuid().equals(M7HomeSelectGameTests.selectRequestPlayer(e)) && M7HomeSelectGameTests.hasSelectLease(e, sid);
    }

    /** 沒有占住，也沒有 A 的票。 */
    private static boolean released(HomeEntry e, UUID sid) {
        return M7HomeSelectGameTests.selectRequestPlayer(e) == null && !M7HomeSelectGameTests.hasSelectLease(e, sid) && HomeTicketFaultFixture.count(e.a, sid) == 0;
    }

    /** 等占住解除（請求作廢、票釋放）；列仍是未選定的 SUPERPOSITION，人仍在走廊。 */
    private static void awaitHoldReleased(HomeEntry e, UUID sid, int bound, String label, Runnable then) {
        M7HomeClosureGameTests.until(e.c, label + "/hold_released", bound, () -> released(e, sid), e.step(() -> {
            var row = e.homeRow();
            e.c.assertTrue(row == null || !row.selected(), "HOLD_ENDED_SELECTED（" + label + "）：占住解除卻已選定：" + state(e));
            e.c.assertTrue(row != null && row.sessionUuid().equals(sid) && row.state() == SessionState.SUPERPOSITION && e.player(0).getServerWorld() == e.corridor(),
                    "HOLD_ENDED_RETURNING（" + label + "）：占住解除之後，列仍是 SUPERPOSITION、人仍在走廊：" + state(e) + " " + e.player(0).getServerWorld().getRegistryKey().getValue());
            then.run();
        }), e.step(() -> {
            throw new GameTestException("HOLD_NOT_RELEASED（" + label + "）：" + bound + " tick 內占住沒有解除：holder=" + M7HomeSelectGameTests.selectRequestPlayer(e) + " row=" + state(e));
        }));
    }

    /**
     * 第 {@code index} 位參與者點一般門並選定：同一筆 checked 寫入推進到 MEASURED，選門者與時間正確，ledger 恰剩被選中的那一筆、內容與點門之前相同，其他欄位不變；點門者收到鎖定的
     * 提示恰一則，之前沒有收過別人的提示。
     * 回傳選定的列。
     */
    static HomeSessionRecord select(HomeEntry e, UUID sid, int index, DoorKey key, String label) {
        var before = e.homeRow();
        var explore = before.explore().orElseThrow();
        var entry = explore.candidateLedger().stream().filter(candidate -> candidate.doorKey().equals(key)).findFirst().orElseThrow();
        requireNoMessage(e, index, label + "（點一般門之前）");
        var result = clickDoor(e, index, key);
        var overlays = shown(e, index, label + "（點一般門之後）");
        var row = e.homeRow();
        e.c.assertTrue(result == ActionResult.SUCCESS && row != null && row.state() == SessionState.MEASURED && overlays.equals(List.of(SELECTED_TEXT)),
                "GENERAL_NOT_SELECTED（" + label + "）：點一般門要 checked 選定並提示恰一則：" + result + " " + state(e) + " hud=" + overlays);
        var selection = row.explore().map(HomeSessionRecord.Explore::candidateSelection).orElse(null);
        e.c.assertTrue(selection instanceof CandidateSelection.Selected chosen && chosen.doorKey().equals(key) && chosen.candidateId().equals(entry.candidate().candidateId())
                        && chosen.selectedBy().equals(e.player(index).getUuid()) && chosen.selectedAtGameTime() == e.server.getOverworld().getTime()
                        && row.equals(before.withExplore(SessionState.MEASURED, before.home(), explore.withLedger(List.of(entry)).withSelection(chosen))) && row.equals(e.journal.allSessions().get(sid)),
                "GENERAL_SELECTION_WRONG（" + label + "）：只改狀態與選擇，選擇是這位點門者、此刻，ledger 恰剩被選中的那一筆：" + selection
                        + " now=" + e.server.getOverworld().getTime() + " ledger=" + e.ledger(sid).size());
        int version = M7HomeCorridorGameTests.diskRow(e.server, sid).getInt("RecordVersion");
        e.c.assertTrue(version == 3 && diskLedger(e, sid).size() == 1, "GENERAL_SELECTION_WRONG（" + label + "）：磁碟上是 RecordVersion 3、ledger 恰一筆：" + version + " " + diskLedger(e, sid).size());
        return row;
    }

    /** 選定之後的旅程不推進（testmod 既有的 opt-in）：選門案只驗到選定與返還，不依賴之後的流程。下一次出發時由 {@link #depart} 重新開放。 */
    private static void withoutPassage(HomeEntry e) { M7HomeProbe.disableEntry(e.b.getRegistryKey(), e.frame.controllerPos()); }

    /** 選定一般門（{@link #select}），等返還與清理完成，再收掉這一列。 */
    private static void selectAndSettle(HomeEntry e, UUID sid, int index, DoorKey key, String label, Runnable then) {
        withoutPassage(e);
        select(e, sid, index, key, label);
        settleGeneral(e, sid, label, then);
    }

    /** 已選一般門、還沒塌縮的列。 */
    private static boolean general(HomeSessionRecord row) { return row != null && row.state() == SessionState.MEASURED && !row.homeSelected(); }

    /** 已選一般門的保留式返還完成（{@link #awaitSettled}），再收掉這一列。 */
    private static void settleGeneral(HomeEntry e, UUID sid, String label, Runnable then) {
        awaitSettled(e, sid, label, () -> {
            removeGeneral(e, sid);
            then.run();
        });
    }

    /** 已選一般門的保留式返還完成：全員回 exact 當站，租約清空，走廊、runtime 與當站來源票都釋放。 */
    static void awaitSettled(HomeEntry e, UUID sid, String label, Runnable then) {
        M7HomeClosureGameTests.until(e.c, label + "/settled", 600, () -> {
            var row = e.homeRow();
            return general(row) && row.spaceLeases().isEmpty() && row.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned)
                    && row.equals(e.journal.allSessions().get(sid)) && !e.pages.hasReservation(sid) && M7HomeCorridorGameTests.ownerType(e.chamber) == null;
        }, e.step(() -> {
            e.assertNoSourceTicket(sid);
            for (int i = 0; i < e.f.players.size(); i++) e.c.assertTrue(e.inB(e.player(i)),
                    "GENERAL_NOT_AT_STATION（" + label + "）：選定之後全員回 exact 當站：" + i + " " + e.player(i).getServerWorld().getRegistryKey().getValue());
            then.run();
        }), e.step(() -> {
            throw new GameTestException("GENERAL_NOT_SETTLED（" + label + "）：選定之後的返還與清理沒有完成：row=" + e.homeRow() + " owner=" + M7HomeCorridorGameTests.ownerType(e.chamber)
                    + " " + e.spaceDiagnostics(sid));
        }));
    }

    /** 測試收尾：已清理的一般門列直接從 journal 移除（只在 testmod）。先讓當站斷電，艙解除占用之後才不會立刻再出發。 */
    private static void removeGeneral(HomeEntry e, UUID sid) {
        power(e.b, e.frame, false);
        M4CandidateTestAccess.removeMeasuredForTeardown(e.server, sid);
        e.c.assertTrue(e.homeRow() == null && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(e.server, e.chamber), "M8_T8_FIXTURE：收尾之後沒有殘留：" + e.homeRow());
    }

    /**
     * 失敗收尾（{@code HomeEntry.close} 最先執行）：還有走廊或還沒全員返還的列改回未選定，讓後面的正式返還收掉；已清理的 MEASURED 沒有正式的結束路徑，直接移除；已清理的塌縮列經正式入口
     * 以參與者關門結案（M8 T10）。成功路徑沒有這種列，不做事。
     */
    @SuppressWarnings("unchecked")
    static void abandonGeneral(HomeEntry e) {
        var row = e.homeRow();
        if (row == null || !row.selected() || row.homeSelected()) return;
        var sid = row.sessionUuid();
        if (row.spaceLeases().isEmpty()) {
            if (general(row)) M4CandidateTestAccess.removeMeasuredForTeardown(e.server, sid); else M7ExploreFixture.abandon(e, sid);
            return;
        }
        var reset = row.withExplore(SessionState.SUPERPOSITION, M7ExploreFixture.home(-1, -1, List.of()),
                row.explore().orElseThrow().withSelection(new CandidateSelection.Selectable()).withDestination(new HomeSessionRecord.Destination.None()));
        for (var field : List.of("records", "authorityHistory")) ((Map<UUID, JournalSession>) M4CandidateTestAccess.get(e.journal, field)).put(sid, reset);
        e.journal.markDirty();
        e.journal.flush(e.server);
    }

    /** 這個 SID 推進到 MEASURED 的 checked 寫出，前 {@code times} 次在寫出開頭失敗：正式檔沒有被替換，journal 不留 pending（M8 spec 7.4 情況一）。回傳嘗試次數。 */
    private static int[] failSelectWrites(HomeEntry e, UUID sid, int times) {
        int[] attempts = {0};
        M5GameTestSupport.installFlushProbe(e.c, state -> {
            if (state.allSessions().get(sid) instanceof HomeSessionRecord next && next.state() == SessionState.MEASURED && !next.equals(state.allFlushedSessions().get(sid))
                    && ++attempts[0] <= times) throw new IllegalStateException(SELECT_FAULT);
        }, e.hooks);
        return attempts;
    }

    /** V05(1)：甲占住時，乙點一般門與 HOME 門都不受理、零副作用，每次點門提示恰一則；甲沒有收到那則提示，占住不變。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_hold_rejects_others_windows", tickLimit = 2400)
    public void home_hold_rejects_others_with_message(TestContext c) {
        var label = "home_hold_rejects_others_with_message";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> corridor(e, label, sid -> {
            hold(e, sid);
            var before = e.ownership();
            for (int i = 1; i <= 2; i++) for (boolean home : new boolean[]{false, true}) {
                var where = label + (home ? "/HOME 門第 " : "/一般門第 ") + i + " 次";
                var result = home ? clickHome(e, sid, 1) : clickDoor(e, 1, door(sid));
                c.assertTrue(result == ActionResult.FAIL && before.equals(e.ownership()) && held(e, sid),
                        "HOLD_NOT_RESPECTED（" + where + "）：占住期間其他人點門不受理、不改變任何狀態：" + result + " " + state(e));
                var overlays = shown(e, 1, where);
                c.assertTrue(overlays.equals(List.of(HOME_SELECTING)), "HOLD_MESSAGE_MISSING（" + where + "）：每次點門提示已有人在選，恰一則：" + overlays);
            }
            c.assertTrue(shown(e, 0, label + "（甲）").isEmpty(), "HOLD_MESSAGE_TO_HOLDER：別人點門時，占住的人不收到提示");
            e.lowCancel(sid, label, e::finish);
        }));
    }

    /** V05(2)、D-29：占住的人自己點一般門：不受理、不改選、占住不解除，每次提示正在檢查原艙恰一則；再點 HOME 門沿 M7，不受理、沒有提示。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_hold_owner_click_windows", tickLimit = 2400)
    public void home_hold_owner_general_click_keeps_hold(TestContext c) {
        var label = "home_hold_owner_general_click_keeps_hold";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> corridor(e, label, sid -> {
            hold(e, sid);
            // 過兩個 tick，受理之後自動送的那一則「正在檢查原艙…」已經送出，後面算的都是點門的。
            e.hold(2, () -> { }, () -> {
                var waiting = shown(e, 0, label + "（等待）");
                c.assertTrue(waiting.equals(List.of(CHECKING_ROOT)), "M8_T8_PRECONDITION：等待 A 的期間自動提示恰一則：" + waiting);
                var before = e.ownership();
                for (int i = 1; i <= 2; i++) {
                    var result = clickDoor(e, 0, door(sid));
                    var overlays = shown(e, 0, label + "/一般門第 " + i + " 次");
                    c.assertTrue(result == ActionResult.FAIL && before.equals(e.ownership()) && held(e, sid), "HOLD_OWNER_RESELECTED：占住的人點一般門不改選、占住不解除：" + result + " " + state(e));
                    c.assertTrue(overlays.equals(List.of(CHECKING_ROOT)), "HOLD_OWNER_MESSAGE_WRONG：占住的人點一般門，每次提示正在檢查原艙恰一則：" + overlays);
                }
                var again = clickHome(e, sid, 0);
                var overlays = shown(e, 0, label + "/再點 HOME 門");
                c.assertTrue(again == ActionResult.FAIL && before.equals(e.ownership()) && overlays.isEmpty(), "HOLD_OWNER_HOME_CLICK：再點 HOME 門沿 M7，不受理、沒有提示：" + again + " " + overlays);
                e.lowCancel(sid, label, e::finish);
            });
        }));
    }

    /** V05(3)：放票之後 A 沒有電：甲看到原因恰一則，占住解除；乙接著點一般門就選定。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_hold_root_low_windows", tickLimit = 2400)
    public void home_hold_released_on_root_low_then_general_select(TestContext c) {
        var label = "home_hold_released_on_root_low_then_general_select";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> corridor(e, label, sid -> {
            var gate = hold(e, sid);
            M7HomeSelectGameTests.awaitGateReady(e, gate, label, () -> {
                shown(e, 0, label + "（放票之前）");
                gate.open();
                awaitHoldReleased(e, sid, 40, label, () -> {
                    var overlays = shown(e, 0, label + "（放票之後）");
                    c.assertTrue(gate.fullTrue >= 1 && overlays.equals(List.of(ROOT_UNPOWERED)), "ROOT_REASON_MISSING：A 沒有電時甲看到原因恰一則：full=" + gate.fullTrue + " " + overlays);
                    selectAndSettle(e, sid, 1, door(sid), label, e::finish);
                });
            });
        }));
    }

    /** V05(4)：票一直不 FULL，滿 200 tick 逾時：甲看到檢查逾時，占住解除；乙接著點一般門就選定。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_hold_timeout_windows", tickLimit = 2800)
    public void home_hold_timeout_releases(TestContext c) {
        var label = "home_hold_timeout_releases";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> corridor(e, label, sid -> {
            hold(e, sid);
            int start = e.server.getTicks();
            awaitHoldReleased(e, sid, 240, label, () -> {
                int elapsed = e.server.getTicks() - start;
                var overlays = shown(e, 0, label + "（逾時之後）");
                c.assertTrue(elapsed >= 200 && overlays.equals(List.of(CHECKING_ROOT, CHECK_TIMEOUT)), "HOLD_TIMEOUT_WRONG：滿 200 tick 才逾時，甲依序看到檢查中與逾時：" + elapsed + " " + overlays);
                selectAndSettle(e, sid, 1, door(sid), label, e::finish);
            });
        }));
    }

    /** V05(5)：受理之後甲離開 HOME 門，票 FULL 時重驗不過：沒有選定，占住解除；乙接著點一般門就選定。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_hold_revalidation_windows", tickLimit = 2400)
    public void home_hold_revalidation_failure_releases(TestContext c) {
        var label = "home_hold_revalidation_failure_releases";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> corridor(e, label, sid -> {
            var row = e.homeRow();
            var gate = hold(e, sid);
            M7HomeSelectGameTests.awaitGateReady(e, gate, label, () -> {
                e.walkHome(sid, e.player(0), AT_HOME + 32);
                gate.open();
                awaitHoldReleased(e, sid, 40, label, () -> {
                    c.assertTrue(gate.fullTrue >= 1 && row.equals(e.homeRow()), "HOLD_REVALIDATION_CHANGED：票 FULL 過，重驗不過時列不變：full=" + gate.fullTrue + " " + state(e));
                    selectAndSettle(e, sid, 1, door(sid), label, e::finish);
                });
            });
        }));
    }

    /** V05(6)：占住期間乙喝牛奶：整組回 exact 當站，SELECT_CHECK 票釋放，列移除。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_hold_milk_windows", tickLimit = 2400)
    public void home_hold_milk_returns_all(TestContext c) {
        var label = "home_hold_milk_returns_all";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> corridor(e, label, sid -> {
            hold(e, sid);
            c.assertTrue(e.player(1).clearStatusEffects(), "乙喝牛奶");
            M7HomeClosureGameTests.until(c, label + "/returning", 20, () -> e.homeRow() != null && e.homeRow().state() == SessionState.RETURNING, e.step(() -> {
                c.assertTrue(released(e, sid), "HOLD_LEAKED：返還開始時占住解除、票釋放：holder=" + M7HomeSelectGameTests.selectRequestPlayer(e));
                // 返還不看電；斷電只是不讓協調器在收尾之後再評估出發。
                power(e.b, e.frame, false);
                e.awaitReleased(sid, label + "/returned", null, () -> {
                    c.assertTrue(e.inB(e.player(0)) && e.inB(e.player(1)), "HOLD_RETURN_WRONG_PLACE：全員回 exact 當站");
                    e.finish();
                });
            }), e.step(() -> { throw new GameTestException("HOLD_BLOCKED_RETURN：占住期間喝牛奶，20 tick 內沒有開始返還：" + state(e)); }));
        }));
    }

    /** V05(7)：乙先選定一般門；同一個 tick 甲點 HOME 門不受理、提示已鎖定，不借 A 的票，列不變。提示只驗到伺服器互動層，見 {@link #requireLocked}。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_general_then_home_windows", tickLimit = 2400)
    public void general_first_then_home_locked(TestContext c) {
        var label = "general_first_then_home_locked";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> corridor(e, label, sid -> {
            withoutPassage(e);
            var row = select(e, sid, 1, door(sid), label);
            var result = clickHome(e, sid, 0);
            var overlays = shown(e, 0, label + "（甲點 HOME 門）");
            c.assertTrue(result == ActionResult.FAIL && released(e, sid) && M7HomeProbe.rootAcquires(e.chamber) == 0 && row.equals(e.homeRow()),
                    "HOME_AFTER_GENERAL_ACCEPTED：已選一般門之後 HOME 門不受理、不借票：" + result + " acquires=" + M7HomeProbe.rootAcquires(e.chamber));
            c.assertTrue(overlays.equals(List.of(LOCKED_TEXT)), "HOME_LOCKED_MESSAGE_MISSING：甲看到候選已鎖定恰一則：" + overlays);
            settleGeneral(e, sid, label, e::finish);
        }));
    }

    /**
     * V05(8)：同一個 tick 兩人點不同的一般門，恰一筆選定，ledger 恰剩那一筆，後點的不改變它。之前先驗不合格的點門都不寫入：點門者不在走廊的實例內、cohort 有人沒有藥效、
     * 當站的 Controller 已不是投影；每一項都在同一個 callback 內還原。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_same_tick_general_windows", tickLimit = 2400)
    public void same_tick_general_clicks_single_selection(TestContext c) {
        var label = "same_tick_general_clicks_single_selection";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> corridor(e, label, sid -> {
            var other = e.player(0);
            var clicker = e.player(1);
            var effect = new StatusEffectInstance(other.getStatusEffect(ModEffects.QUANTUM_STATE));
            var spot = clicker.getPos();
            requireIneligible(e, sid, "不在實例內", () -> clicker.setPosition(spot.add(0, 64, 0)), () -> clicker.setPosition(spot));
            requireIneligible(e, sid, "cohort 有人沒有藥效", () -> other.removeStatusEffect(ModEffects.QUANTUM_STATE), () -> other.addStatusEffect(effect));
            requireIneligible(e, sid, "當站不是投影", () -> e.bController.setInstanceKind(ChamberInstanceKind.ORIGIN), () -> e.bController.setInstanceKind(ChamberInstanceKind.PROJECTION));
            withoutPassage(e);
            var row = select(e, sid, 1, door(sid), label);
            var second = clickDoor(e, 0, nextDoor(sid));
            c.assertTrue(second == ActionResult.FAIL && row.equals(e.homeRow()) && row.equals(e.journal.allSessions().get(sid)), "SELECTED_TWICE：後點的人不改變選擇：" + second + " ledger=" + e.ledger(sid));
            settleGeneral(e, sid, label, e::finish);
        }));
    }

    /** {@code breaks} 之後乙點一般門：不受理、不寫入，兩人都沒有提示；點完立刻 {@code restore}，再判定。 */
    private static void requireIneligible(HomeEntry e, UUID sid, String what, Runnable breaks, Runnable restore) {
        var before = e.ownership();
        ActionResult result;
        breaks.run();
        try { result = clickDoor(e, 1, door(sid)); }
        finally { restore.run(); }
        e.c.assertTrue(result == ActionResult.FAIL && before.equals(e.ownership()), "INELIGIBLE_SELECTED（" + what + "）：不合格的點門不受理、不寫入：" + result + " " + state(e));
        for (int i = 0; i < 2; i++) {
            var overlays = shown(e, i, what);
            e.c.assertTrue(overlays.isEmpty(), "INELIGIBLE_MESSAGE（" + what + "）：不合格的點門不提示，第 " + (i + 1) + " 位收到：" + overlays);
        }
    }

    /** V05(9)：占住期間 {@code /reload}：當場解除並釋票，甲看到檢查逾時恰一則；乙接著點一般門就選定。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_hold_reload_windows", tickLimit = 2400)
    public void home_hold_reload_releases(TestContext c) {
        var label = "home_hold_reload_releases";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> corridor(e, label, sid -> {
            hold(e, sid);
            e.hold(2, () -> { }, () -> {
                shown(e, 0, label + "（reload 之前）");
                M7HomePassageSupport.reload(e.server);
                var overlays = shown(e, 0, label + "（reload 之後）");
                c.assertTrue(released(e, sid), "HOLD_NOT_RELEASED（" + label + "）：/reload 當場解除占住、釋票：holder=" + M7HomeSelectGameTests.selectRequestPlayer(e));
                c.assertTrue(overlays.equals(List.of(CHECK_TIMEOUT)), "HOLD_RELOAD_MESSAGE：甲看到檢查逾時恰一則：" + overlays);
                selectAndSettle(e, sid, 1, door(sid), label, e::finish);
            });
        }));
    }

    /** M8 spec 3.3 的第 5 種放開：選 HOME 的寫出沒有成立（寫出前失敗）：甲看到回程選擇沒有完成恰一則，WARN 恰一則，列保持未選定、占住解除；乙立即點一般門就選定。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_home_write_failure_windows", tickLimit = 2400)
    public void home_select_write_failure_releases_hold(TestContext c) {
        var label = "home_select_write_failure_releases_hold";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> {
            var capture = new LogCapture("quantumchamber");
            e.hooks.add(capture::close);
            corridor(e, label, sid -> {
                var row = e.homeRow();
                var attempts = failSelectWrites(e, sid, 1);
                var gate = hold(e, sid);
                M7HomeSelectGameTests.awaitGateReady(e, gate, label, () -> {
                    shown(e, 0, label + "（放票之前）");
                    gate.open();
                    awaitHoldReleased(e, sid, 40, label, () -> {
                        var overlays = shown(e, 0, label + "（寫出失敗之後）");
                        var warns = capture.matching(Level.WARN, "HOME 選門的寫出未確認（RESTORED）", sid.toString());
                        c.assertTrue(attempts[0] == 1 && row.equals(e.homeRow()) && row.equals(e.journal.allSessions().get(sid)) && e.journal.pendingSessions().isEmpty(),
                                "HOME_WRITE_FAILURE_STATE：寫出失敗之後列保持未選定、journal 沒有 pending：attempts=" + attempts[0] + " " + state(e));
                        c.assertTrue(overlays.equals(List.of(HOME_SELECT_FAILED)) && warns.size() == 1 && warns.getFirst().thrown() != null,
                                "HOME_WRITE_FAILURE_MESSAGE：甲的提示與 WARN 各恰一則：" + overlays + " warns=" + warns.size());
                        selectAndSettle(e, sid, 1, door(sid), label, e::finish);
                    });
                });
            });
        });
    }

    /**
     * 1.4.0 W4 的提示（從投影艙出發的走廊；從原艙出發的在 {@code DoorHintGameTests}）：
     * <ul>
     * <li>換區段中點一般門：點門者每次收到「新走廊還在生成」，其他人沒有；同伴失去藥效時照舊不提示。</li>
     * <li>旅程紀錄已停止寫入：點一般門與回家門都改說要重開伺服器，列保持未選定。紀錄恢復之後照常選定。</li>
     * </ul>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_door_hints_windows", tickLimit = 4000)
    public void general_door_hints_while_rebuilding_and_after_the_journal_stopped(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        var label = "general_door_hints";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> corridor(e, label, sid -> {
            var key = new DoorKey(sid, 1, DoorKey.DoorWallSide.NEGATIVE_LATERAL);
            var old = view(e, sid);
            var slots = Set.of(old.ref().slotId());
            e.walkHome(sid, e.player(1), 96.5);
            M7HomeClosureGameTests.until(c, label + "/union", 200, () -> e.newLeaseWritten(sid, slots), e.step(() -> {
                shown(e, 0, label);
                for (int i = 1; i <= 2; i++) requireHint(e, key, List.of(DoorHintGameTests.CORRIDOR_BUILDING), "換區段中第 " + i + " 次");
                requireNoMessage(e, 1, label + "（換區段中）");
                var effect = new net.minecraft.entity.effect.StatusEffectInstance(e.player(1).getStatusEffect(dev.quantumchamber.registry.ModEffects.QUANTUM_STATE));
                e.player(1).removeStatusEffect(dev.quantumchamber.registry.ModEffects.QUANTUM_STATE);
                try { requireHint(e, key, List.of(), "換區段中，同伴失去藥效"); }
                finally { e.player(1).addStatusEffect(effect); }
                e.pregenerateNewLeases(sid, slots, label);
                M7HomeClosureGameTests.until(c, label + "/remapped", 600, () -> e.remappedOnce(sid, old) && e.pages.selectableDoors(sid).contains(key), e.step(() -> {
                    var row = e.homeRow();
                    shown(e, 0, label);
                    var stop = JournalStop.stop(e.server, e.hooks);
                    requireHint(e, key, List.of(DoorHintGameTests.JOURNAL_STOPPED), "旅程紀錄已停止寫入");
                    M7HomeSelectGameTests.requireAccepted(e, sid, clickHome(e, sid, 0));
                    awaitHoldReleased(e, sid, 40, label, () -> {
                        var overlays = shown(e, 0, label + "（回家門之後）").stream().filter(shown -> !shown.equals(CHECKING_ROOT)).toList();
                        c.assertTrue(overlays.equals(List.of(DoorHintGameTests.JOURNAL_STOPPED)) && row.equals(e.homeRow()),
                                "W4_HOME_DOOR_HINT：旅程紀錄已停止寫入時，回家門也要說明要重開伺服器，列保持未選定：" + overlays + " " + state(e));
                        stop.close();
                        selectAndSettle(e, sid, 0, key, label, e::finish);
                    });
                }), e.timeout(label + "/remapped"));
            }), e.timeout(label + "/union"));
        }));
    }

    /** 第 0 位點 {@code key} 不受理，看到的提示恰為 {@code expected}；列不變。 */
    private static void requireHint(HomeEntry e, DoorKey key, List<String> expected, String when) {
        var row = e.homeRow();
        var result = M7HomeSelectGameTests.click(e, e.player(0), e.doorCell(e.pages.currentMappings(key.sessionUuid()).instances().getFirst(), key, 2, 3));
        var overlays = shown(e, 0, when);
        e.c.assertTrue(result == ActionResult.FAIL && overlays.equals(expected) && row.equals(e.homeRow()),
                "W4_DOOR_HINT（" + when + "）：不受理、列不變，提示應該是 " + expected + "：" + result + " " + overlays + " " + state(e));
    }

    /**
     * D-21、M8 spec 7.4：選一般門的寫入沒有成立時，點門者看到選門沒有完成，列保持未選定，沒有人被送回當站；兩種失敗之後各再過 5 個 tick，仍然如此。
     * <ul>
     * <li>寫出結果不明（journal 留著 pending）：在它收斂之前，其他人點門也寫不進，同樣提示。</li>
     * <li>寫出前失敗：同一個原因連續兩次只記一則 WARN；其他人立即再點就選定。</li>
     * </ul>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_general_write_failure_windows", tickLimit = 2400)
    public void general_select_write_failure_keeps_unselected(TestContext c) {
        var label = "general_select_write_failure_keeps_unselected";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> {
            var capture = new LogCapture("quantumchamber");
            e.hooks.add(capture::close);
            corridor(e, label, sid -> {
                var row = e.homeRow();
                var fault = e.armJournalFault(sid);
                requireSelectFailed(e, sid, row, 0, nextDoor(sid), label + "/結果不明");
                c.assertTrue(fault.hits() == 1 && e.journal.pendingSessions().containsKey(sid), "M8_T8_PRECONDITION：寫出已嘗試、結果不明：hits=" + fault.hits() + " pending=" + e.journal.pendingSessions().keySet());
                requireSelectFailed(e, sid, row, 1, door(sid), label + "/其他人");
                holdUnselected(e, sid, row, capture, true, label + "/結果不明之後", () -> {
                    fault.disarm();
                    e.journal.flush(e.server);
                    c.assertTrue(e.journal.pendingSessions().isEmpty() && row.equals(e.homeRow()), "M8_T8_PRECONDITION：解除故障之後 pending 收斂、仍未選定：" + state(e));
                    var attempts = failSelectWrites(e, sid, 2);
                    for (int i = 1; i <= 2; i++) requireSelectFailed(e, sid, row, 0, nextDoor(sid), label + "/寫出前失敗第 " + i + " 次");
                    holdUnselected(e, sid, row, capture, false, label + "/寫出前失敗之後", () -> {
                        var warns = capture.matching(Level.WARN, "一般門選門的寫出未確認（RESTORED）", sid.toString(), SELECT_FAULT);
                        c.assertTrue(attempts[0] == 2 && e.journal.pendingSessions().isEmpty() && warns.size() == 1 && warns.getFirst().thrown() != null,
                                "GENERAL_FAILURE_WARN：同一個原因恰一則 WARN、附 cause，journal 沒有 pending：attempts=" + attempts[0] + " warns=" + warns.size());
                        selectAndSettle(e, sid, 1, door(sid), label, e::finish);
                    });
                });
            });
        });
    }

    /**
     * 再過 5 個 tick，每 tick 核：列仍是 {@code row}，走廊沒有失敗，runtime 沒有轉成返還，全員仍在走廊。{@code pending}：這段期間 journal 是否留著結果不明的寫出。
     * runtime 轉成返還時，pending 會擋住 RETURNING 的寫出，列與走廊都看不出來，所以另看它的 WARN。
     */
    private static void holdUnselected(HomeEntry e, UUID sid, HomeSessionRecord row, LogCapture capture, boolean pending, String label, Runnable then) {
        e.hold(5, () -> {
            var returning = capture.matching(Level.WARN, "HOME 入場交易保留 RETURNING", sid.toString());
            boolean inside = e.ids().stream().map(e.server.getPlayerManager()::getPlayer).allMatch(player -> player != null && player.getServerWorld() == e.corridor());
            if (!row.equals(e.homeRow()) || !row.equals(e.journal.allSessions().get(sid)) || e.pages.homeFailed(sid) || !returning.isEmpty() || !inside)
                throw new GameTestException("GENERAL_FAILURE_RETURNED（" + label + "）：列保持未選定，走廊不失敗，沒有人被送回當站：" + state(e) + " failed=" + e.pages.homeFailed(sid)
                        + " returning=" + returning.size() + " inside=" + inside);
            if (e.journal.pendingSessions().containsKey(sid) != pending) throw new GameTestException("M8_T8_PRECONDITION（" + label + "）：journal 的 pending 應為 " + pending);
        }, then);
    }

    /** 點一般門而寫入沒有成立：不受理、提示恰一則；列仍是點門之前的那一列，走廊沒有標記失敗。 */
    private static void requireSelectFailed(HomeEntry e, UUID sid, HomeSessionRecord row, int index, DoorKey key, String label) {
        requireNoMessage(e, index, label + "（之前）");
        var result = clickDoor(e, index, key);
        var overlays = shown(e, index, label + "（之後）");
        e.c.assertTrue(row.equals(e.homeRow()) && row.equals(e.journal.allSessions().get(sid)) && !e.pages.homeFailed(sid),
                "GENERAL_FAILURE_RETURNED（" + label + "）：列保持未選定，不標記走廊失敗：" + state(e));
        e.c.assertTrue(result == ActionResult.FAIL && overlays.equals(List.of(DOOR_SELECT_FAILED)), "GENERAL_FAILURE_MESSAGE（" + label + "）：點門者看到選門沒有完成恰一則：" + result + " " + overlays);
    }

    /**
     * M8 T8 的守門，T10 改寫：已選一般門的列走自己的流程，不走 HOME 的。提交 COLLAPSING 時寫入目的地；從選門到跨越，每個 tick 都核對沒有取過原艙的票、沒有人到 A，開通道之前當站的門
     * 不能穿過；跨越的人到目的宇宙，不是 A。整段沒有 HomePassage 對這個 SID 的 WARN，runtime 也不當成走廊失敗。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_general_branch_windows", tickLimit = 3600)
    public void general_selected_row_never_takes_home_path(TestContext c) {
        var label = "general_selected_row_never_takes_home_path";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> {
            var capture = new LogCapture("quantumchamber");
            e.hooks.add(capture::close);
            // 開通道時換 A 準備票的條件是「取票之後滿 200 tick」；沒有取過票的列從 0 起算。等伺服器過了 200 tick，誤借 A 的票才一定看得到。
            M7HomeClosureGameTests.until(c, label + "/lease_boundary", 200, () -> e.server.getTicks() >= 200, e.step(() -> corridor(e, label, sid -> {
                var selected = select(e, sid, 1, approach(e, sid, 1, QuantumCandidate.New.class), label);
                Runnable watch = () -> M7ExploreFixture.requireRootUntouched(e, label);
                M7ExploreFixture.awaitCommitted(e, selected, label, watch, id -> M7ExploreFixture.awaitDestination(e, id, 800, label, watch, world -> {
                    M7ExploreFixture.generate(e, world);
                    M7ExploreFixture.awaitReady(e, sid, label, watch, ready -> M7ExploreFixture.stepAcross(e, 0, 0, 0, () -> {
                        watch.run();
                        c.assertTrue(M7ExploreFixture.arrived(e, 0, world) && M7ExploreFixture.withCrossed(ready, List.of(e.player(0).getUuid())).equals(e.homeRow()),
                                "GENERAL_CROSSING_WRONG：跨越的人到目的宇宙的同座標，Crossed 恰加他一位：" + e.player(0).getServerWorld().getRegistryKey().getValue() + " " + e.homeRow());
                        var passage = capture.marked(Level.WARN, CollapseService.LOG_MARKER.getName(), sid.toString());
                        c.assertTrue(passage.isEmpty(), "GENERAL_PASSAGE_WARNED：HomePassage 對這個 SID 沒有 WARN：" + passage.stream().map(LogCapture.Entry::message).limit(2).toList());
                        var runtime = capture.matching(Level.WARN, "HOME 入場交易保留 RETURNING", sid.toString());
                        c.assertTrue(runtime.isEmpty(), "GENERAL_RUNTIME_FAILED：選定之後 runtime 跟隨列的狀態，不當成走廊失敗：" + runtime.size());
                        M7ExploreFixture.finishTrip(e, 1, world, label, e::finish);
                    }));
                }));
            })), e.timeout(label + "/lease_boundary"));
        });
    }

    /**
     * V14(b)、D-8：走廊中 A 被拆除（標成 destroyed，或沒有紀錄）：甲點 HOME 門看到原艙已拆除恰一則，不受理、不借票、不占住。A 只是身分不符時照 M7，借不到票、沒有提示。
     * 之後乙照樣可以選一般門，全員回 exact 當站。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_dead_root_select_windows", tickLimit = 2400)
    public void dead_root_unselected_home_locked_general_selectable(TestContext c) {
        var label = "dead_root_unselected_home_locked_general_selectable";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> {
            var root = new M7HomeEntryGameTests.RootFaults(e);
            e.hooks.add(root::restoreAll);
            corridor(e, label, sid -> {
                root.mismatchRecord();
                requireHomeRefused(e, sid, List.of(), label + "/身分不符");
                c.assertTrue(M7HomeProbe.rootAcquires(e.chamber) == 1, "M8_T8_PRECONDITION：身分不符時走到借票、借不到：" + M7HomeProbe.rootAcquires(e.chamber));
                root.restoreRecord();
                root.destroyRecord();
                requireHomeRefused(e, sid, List.of(ROOT_DESTROYED), label + "/destroyed");
                root.restoreRecord();
                root.removeRecord();
                for (int i = 1; i <= 2; i++) requireHomeRefused(e, sid, List.of(ROOT_DESTROYED), label + "/沒有紀錄第 " + i + " 次");
                c.assertTrue(M7HomeProbe.rootAcquires(e.chamber) == 1, "DEAD_ROOT_TICKET：原艙已拆除時不借票：" + M7HomeProbe.rootAcquires(e.chamber));
                selectAndSettle(e, sid, 1, door(sid), label, e::finish);
            });
        });
    }

    /** 甲點 HOME 門：不受理、沒有占住與票、列不變，提示恰為 {@code expected}。 */
    private static void requireHomeRefused(HomeEntry e, UUID sid, List<String> expected, String label) {
        var before = e.ownership();
        var result = clickHome(e, sid, 0);
        var overlays = shown(e, 0, label);
        e.c.assertTrue(result == ActionResult.FAIL && released(e, sid) && before.equals(e.ownership()), "DEAD_ROOT_ACCEPTED（" + label + "）：不受理、不占住：" + result);
        e.c.assertTrue(overlays.equals(expected), "DEAD_ROOT_MESSAGE（" + label + "）：提示恰為 " + expected + "：" + overlays);
    }

    /**
     * D-28：選定之後點 current 實例上的任何門，都看到候選已鎖定恰一則，列不變。先驗選了一般門（ledger 只剩一筆），再出發一次驗選了 HOME 門（已沒有 Explore，列是 RecordVersion 2）。
     * M7 模式的走廊維持 M7：再點 HOME 門不受理、沒有提示。M8 起出發不再建 M7 模式的走廊，所以把同一條走廊的模式換成 M7 來驗，點完立刻還原。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_locked_message_windows", tickLimit = 4000)
    public void locked_message_only_in_explore_space(TestContext c) {
        var label = "locked_message_only_in_explore_space";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> corridor(e, label + "/general", sid -> {
            withoutPassage(e);
            select(e, sid, 1, door(sid), label);
            requireLocked(e, sid, label + "/選了一般門");
            settleGeneral(e, sid, label + "/general", () -> lockedAfterHome(e, label + "/home"));
        }));
    }

    /** {@link #locked_message_only_in_explore_space} 的後半：選了 HOME 門。 */
    private static void lockedAfterHome(HomeEntry e, String label) {
        corridor(e, label, sid -> {
            withoutPassage(e);
            M7HomeSelectGameTests.requireAccepted(e, sid, clickHome(e, sid, 0));
            awaitHomeSelected(e, sid, () -> { }, label, () -> {
                var disk = M7HomeCorridorGameTests.diskRow(e.server, sid);
                e.c.assertTrue(disk.getInt("RecordVersion") == 2 && disk.getInt("TravelCapabilityVersion") == 1 && !disk.contains("Explore"), "HOME_SELECTION_KEPT_EXPLORE：選了 HOME 的列是 M7 列：" + disk.getKeys());
                requireLocked(e, sid, label + "/選了 HOME");
                var space = M4CandidateTestAccess.space(e.pages, sid);
                ActionResult m7;
                M4CandidateTestAccess.set(space, "mode", HomeDoorLayout.Mode.HOME_ONLY);
                try { m7 = clickHome(e, sid, 0); }
                finally { M4CandidateTestAccess.set(space, "mode", HomeDoorLayout.Mode.HOME_WITH_CANDIDATES); }
                var overlays = shown(e, 0, label + "/M7 模式");
                e.c.assertTrue(m7 == ActionResult.FAIL && overlays.isEmpty(), "LOCKED_IN_M7_SPACE：M7 模式的走廊選定之後再點 HOME 門，不受理、沒有提示：" + m7 + " " + overlays);
                M7HomeSelectGameTests.awaitDormant(e, sid, label, () -> M7HomeSelectGameTests.closeOut(e, sid, label, e::finish));
            });
        });
    }

    /**
     * 選定之後，兩人依序點選中的門（或那個位置）、另一扇門與 HOME 門：都不受理、各提示已鎖定恰一則，列不變。
     * <p>直接呼叫 {@code onUse}，驗的是伺服器互動層。真 client 還沒返還的參與者選定之後被 {@code ServerPlayNetworkHandlerRecoveryMixin} 凍結，點門封包到不了這裡，看不到這則提示
     * （M4 spec §10、M5 spec §10.8）。
     */
    private static void requireLocked(HomeEntry e, UUID sid, String label) {
        var row = e.homeRow();
        for (int i = 0; i < 2; i++) for (int which = 0; which < 3; which++) {
            var where = label + "/第 " + (i + 1) + " 人點第 " + (which + 1) + " 扇";
            shown(e, i, where + "（之前）");
            var result = which == 2 ? clickHome(e, sid, i) : clickDoor(e, i, which == 0 ? door(sid) : nextDoor(sid));
            var overlays = shown(e, i, where);
            e.c.assertTrue(result == ActionResult.FAIL && row.equals(e.homeRow()) && released(e, sid) && overlays.equals(List.of(LOCKED_TEXT)),
                    "LOCKED_MESSAGE_MISSING（" + where + "）：不受理、提示已鎖定恰一則：" + result + " " + overlays);
        }
    }

    /** 等 checked 選定 HOME；{@code each} 每 tick 執行一次。 */
    private static void awaitHomeSelected(HomeEntry e, UUID sid, Runnable each, String label, Runnable then) {
        M7HomeClosureGameTests.until(e.c, label + "/home_selected", 240, () -> {
            each.run();
            return M7HomeSelectGameTests.selected(e, sid);
        }, e.step(then), e.step(() -> { throw new GameTestException("HOME_NOT_SELECTED（" + label + "）：HOME 門沒有選定：" + state(e) + " hud=" + shown(e, 0, label)); }));
    }

    /**
     * V13：A 斷電、停用、側牆缺一格，都只鎖住 HOME 門：甲看到對應的原因恰一則、占住解除；乙接著點一般門就選定。三種各出發一次。
     * 投影艙電路 spec 9.1：出發時 A 要正常，所以每一趟都是出發（A 有電）之後才讓 A 變成該狀態；斷電由 {@link #depart} 在出發之後扳回拉桿。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_root_off_windows", tickLimit = 6000)
    public void root_off_locks_home_only(TestContext c) {
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var root = new M7HomeEntryGameTests.RootFaults(e);
            e.hooks.add(root::restoreAll);
            var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(e.server).registry());
            e.hooks.add(() -> lifecycle.setEnabled(e.chamber, true));
            rootOff(e, RootStatus.LOW, ROOT_UNPOWERED, () -> { }, () -> rootOff(e, RootStatus.DISABLED, ROOT_DISABLED,
                    () -> c.assertTrue(lifecycle.setEnabled(e.chamber, false), "M8_T8_PRECONDITION：出發之後 A 停用"), () -> {
                c.assertTrue(lifecycle.setEnabled(e.chamber, true), "M8_T8_PRECONDITION：A 重新啟用");
                rootOff(e, RootStatus.INVALID_STRUCTURE, ROOT_INVALID, root::breakWall, () -> {
                    root.restoreWall();
                    e.finish();
                });
            }));
        });
    }

    /** 出發（A 正常）→ 在走廊時 {@code fault} 讓 A 處於 {@code status} → 甲點 HOME 門被鎖住並看到 {@code reason}、乙選定一般門、返還收尾。 */
    private static void rootOff(HomeEntry e, RootStatus status, String reason, Runnable fault, Runnable then) {
        var label = "root_off_locks_home_only/" + status;
        corridor(e, label, sid -> {
            fault.run();
            e.c.assertTrue(HomeEndpointAuthority.checkRoot(e.server, e.root, true) == status, "M8_T8_PRECONDITION：出發之後 A 是 " + status + "："
                    + HomeEndpointAuthority.checkRoot(e.server, e.root, true));
            M7HomeSelectGameTests.requireAccepted(e, sid, clickHome(e, sid, 0));
            awaitHoldReleased(e, sid, 220, label, () -> {
                var overlays = shown(e, 0, label).stream().filter(key -> !key.equals(CHECKING_ROOT)).toList();
                e.c.assertTrue(overlays.equals(List.of(reason)), "ROOT_REASON_MISSING（" + label + "）：甲看到 " + reason + " 恰一則：" + overlays);
                selectAndSettle(e, sid, 1, door(sid), label, then);
            });
        });
    }

    /**
     * V13：點 HOME 門時 A 沒有載入：以不超過 4 個 chunk 的 SELECT_CHECK 票載入 A，檢查通過就選定，選定之後釋票。這座艙離測試區 4096 格；A 的地形先生成、存檔、卸載，票期內只從
     * 磁碟讀，不現場生成（正式遊玩時 A 一定去過）。A 以紅石塊供電，不受附近流體影響。出發時 A 也沒有載入，由出發的等待段載入（{@link #selectUnloadedRoot}）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_root_unloaded_windows", tickLimit = 3000)
    public void root_unloaded_home_check_within_four_refs(TestContext c) {
        var label = "root_unloaded_home_check_within_four_refs";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false, Direction.NORTH, new BlockPos(4096, 0, 0), (server, id) -> M6ProfileProbePhases.fixtureSource(server, id, "normal"));
        e.guard(() -> {
            power(e.a, e.frame, true);
            // 這裡離測試區很遠，沒有人載入 A：在同一個 callback 內同步載入並核對，之後自行卸載。
            var chunks = M7HomeEntryTicketGameTests.homeChunks(e.frame);
            for (var chunk : chunks) for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) e.a.getChunk(chunk.x + x, chunk.z + z);
            var status = HomeEndpointAuthority.checkRoot(e.server, e.root, true);
            c.assertTrue(status == RootStatus.READY && chunks.size() <= 4, "M8_T8_PRECONDITION：A 可以回、艙體不超過 4 個 chunk：" + status + " " + chunks);
            M7HomeClosureGameTests.until(c, label + "/a_unloaded", 300, () -> !M7HomeEntryTicketGameTests.anyLoaded(e.a, chunks), e.step(() -> selectUnloadedRoot(e, chunks, label)),
                    e.step(() -> { throw new GameTestException("ENV_A_NOT_UNLOADED：300 tick 內 A 沒有卸載：loaded=" + M7HomeEntryTicketGameTests.loaded(e.a, chunks)); }));
        });
    }

    /**
     * 投影艙電路 spec 9.1：出發時 A 沒有載入，先經等待段載入 A 再出發（{@code corridor(…, true, …)}）；出發之後等 A 卸載（等待段的載入票已在 checked ARMING 時釋放），
     * 再照舊測 HOME 檢查。{@code rootAcquires} 只算 {@code HomeRootTickets}，出發的載入票不經它，所以斷言照舊。
     */
    private static void selectUnloadedRoot(HomeEntry e, Set<ChunkPos> chunks, String label) {
        corridor(e, label, true, sid -> M7HomeClosureGameTests.until(e.c, label + "/a_unloaded_after_departure", 300, () -> !M7HomeEntryTicketGameTests.anyLoaded(e.a, chunks), e.step(() -> {
            e.c.assertTrue(!M7HomeEntryTicketGameTests.anyLoaded(e.a, chunks) && M7HomeProbe.rootAcquires(e.chamber) == 0 && DepartureRootCheck.tickets(e.server) == 0,
                    "M8_T8_PRECONDITION：點門之前 A 沒有載入、沒有借過票，出發的載入票已釋放");
            withoutPassage(e);
            int[] refs = {0};
            Runnable sample = () -> refs[0] = Math.max(refs[0], HomeTicketFaultFixture.count(e.a, sid));
            M7HomeSelectGameTests.requireAccepted(e, sid, clickHome(e, sid, 0));
            sample.run();
            awaitHomeSelected(e, sid, sample, label, () -> {
                e.c.assertTrue(refs[0] == chunks.size() && M7HomeProbe.rootAcquires(e.chamber) == 1 && released(e, sid), "ROOT_CHECK_REFS：只借一次票，refs 恰為艙體的 chunk 數（不超過 4），選定之後釋放：refs="
                        + refs[0] + " chunks=" + chunks.size() + " acquires=" + M7HomeProbe.rootAcquires(e.chamber));
                M7HomeSelectGameTests.awaitDormant(e, sid, label, () -> M7HomeSelectGameTests.closeOut(e, sid, label, e::finish));
            });
        }), e.step(() -> { throw new GameTestException("ENV_A_NOT_UNLOADED：出發之後 300 tick 內 A 沒有卸載：loaded=" + M7HomeEntryTicketGameTests.loaded(e.a, chunks)); })));
    }
}
