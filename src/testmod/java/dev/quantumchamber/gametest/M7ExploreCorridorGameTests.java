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
import dev.quantumchamber.chamber.M7HomeFeedback;
import dev.quantumchamber.collapse.CollapseBackoff;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.corridor.HomeDoorLayout;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.Minecraft121SettingsLifecycle;
import dev.quantumchamber.universe.Minecraft121VanillaPresetProfileProvider;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseLifecycleService;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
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
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.biome.BiomeKeys;
import net.minecraft.world.dimension.DimensionOptions;
import net.minecraft.world.gen.chunk.FlatChunkGenerator;
import net.minecraft.world.gen.chunk.FlatChunkGeneratorConfig;
import org.apache.logging.log4j.Level;

/**
 * M8 T7：從投影艙出發的走廊，HOME 門以外的側門都發佈成候選，內容以當站的宇宙為準；產生不了或寫不進的門只是不發佈（M8 spec 3.1、第 4 節，V04、V06、V18）。
 * 出發都由玩家親手關門、真實協調器開始（{@link #depart}）。入場需要原生玩家 checkpoint，所以全部是 Windows 案。
 */
public final class M7ExploreCorridorGameTests implements FabricGameTest {
    private static final String NEW_UNAVAILABLE = "投影走廊的 NEW 候選取不到當站的來源設定", UNKNOWN_PRESET = "不支援來源 preset";

    // ---------------------------------------------------------------- 共用

    /** 當站斷電、開門、復電（門開著不出發），再由玩家親手關門：真實協調器在同一次互動同步出發。SUPERPOSITION 就緒之後把 SID 交給 {@code then}。 */
    private static void depart(HomeEntry e, String label, Consumer<UUID> then) {
        M7HomePassageSupport.holdBTicking(e.b, e.frame, e.hooks);
        M7HomeClosureGameTests.until(e.c, label + "/b_ready", 400, () -> M7HomePassageSupport.entryTicking(e.b, e.frame) && e.bController.powerInitialized(), e.step(() -> {
            var player = e.player(0);
            power(e.b, e.frame, false);
            M7HomePassageSupport.enableEntry(e.b, e.frame, e.hooks);
            if (!plainDoor(e.b, e.frame, true)) e.c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "玩家親手開 B 門");
            power(e.b, e.frame, true);
            e.c.assertTrue(e.homeRow() == null, "門開著時復電不出發：" + e.homeRow());
            e.c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "玩家親手關 B 門");
            var sid = e.requireArming("DEPARTURE_REJECTED（" + label + "）").sessionUuid();
            M7HomeClosureGameTests.until(e.c, label + "/superposition", 400, () -> {
                var row = e.homeRow();
                if (row == null || row.state() != SessionState.ARMING) requireInCorridor(e, sid, label);
                return e.superpositionReady();
            }, e.step(() -> then.accept(sid)), e.step(() -> { throw new GameTestException("CORRIDOR_NOT_READY（" + label + "）：row=" + e.homeRow() + " " + e.spaceDiagnostics(sid)); }));
        }), e.timeout(label + "/b_ready"));
    }

    /** 等 checked ledger 恰好涵蓋 {@code expected}（而且都可選）；走廊中途離開 SUPERPOSITION 就立刻失敗。 */
    private static void awaitPublished(HomeEntry e, UUID sid, Set<DoorKey> expected, String label, Runnable then) {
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

    /** 第一次換頁：參與者走到邏輯 z，正式 tick 準備新實例、搬移並退休舊實例，之後執行 {@code then}。只預先生成走廊 chunk，不呼叫換頁 API。 */
    private static void remap(HomeEntry e, UUID sid, double z, String label, Runnable then) {
        var old = view(e, sid);
        var slots = Set.of(old.ref().slotId());
        e.walkHome(sid, e.player(0), z);
        M7HomeClosureGameTests.until(e.c, label + "/union", 200, () -> e.newLeaseWritten(sid, slots), e.step(() -> {
            e.pregenerateNewLeases(sid, slots, label);
            M7HomeClosureGameTests.until(e.c, label + "/remapped", 600, () -> e.remappedOnce(sid, old), e.step(then),
                    e.step(() -> { throw new GameTestException("REMAP_NOT_COMPLETED（" + label + "）：" + e.spaceDiagnostics(sid) + " row=" + e.homeRow()); }));
        }), e.timeout(label + "/union"));
    }

    private static Path root(MinecraftServer server) { return server.getSavePath(WorldSavePath.ROOT); }

    /** 這個案期間的 discovery 恰為 {@code ids}（依序、都由別人發現）；收尾還原成原本的內容，不影響同一個 server 的其他案。要在出發之前呼叫。 */
    private static void discovery(HomeEntry e, List<UniverseId> ids) {
        try {
            var original = UniverseDiscoveryState.load(root(e.server));
            e.hooks.add(() -> {
                try { original.save(root(e.server)); } catch (IOException failure) { throw new IllegalStateException("還原 discovery 失敗", failure); }
            });
            var empty = new NbtCompound();
            empty.putInt("SchemaVersion", 1);
            empty.put("Records", new NbtList());
            var state = UniverseDiscoveryState.fromNbt(empty);
            for (var id : ids) state = state.append(id, 0, UUID.randomUUID()).next();
            state.save(root(e.server));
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
                    && Minecraft121VanillaPresetProfileProvider.detectOverworldPreset(lease).equals(Optional.of("normal")),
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
                c.assertTrue(kinds.keySet().equals(Set.of("SOURCE", "EXISTING", NewUniverseIntent.SAME_SEED_PROFILE_ID, NewUniverseIntent.TOGGLE_AMPLIFIED_PROFILE_ID, NewUniverseIntent.RANDOM_PROFILE_ID)),
                        "M8_T7_PRECONDITION：五種候選都出現，上面的斷言才都驗到：" + kinds);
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
            default -> false;
        };
        c.assertTrue(follows, "NEW_TARGET_NOT_STATION：" + intent.profileId() + " 的目標以當站為基準：seed=" + intent.rootWorldSeed() + " target=" + target);
        return intent.profileId();
    }

    /**
     * 候選在出發時凍結：走廊中多了一個新發現的宇宙、再 {@code /reload}，context 與磁碟上的 ledger 逐位元不變；之後換兩頁，新的門仍用出發時的 pool（不含新發現的宇宙），
     * 既有候選逐位元不變。選中的候選等於凍結的 entry 由 T8 的選門案驗。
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
                        e.lowCancel(sid, label, e::finish);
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
    private static Map<DoorKey, QuantumCandidate> withoutNew(HomeEntry e, UUID sid, Set<DoorKey> doors) {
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
}
