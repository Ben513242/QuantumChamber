package dev.quantumchamber.gametest;

import dev.quantumchamber.candidate.CandidateEntropyState;
import dev.quantumchamber.candidate.CandidateResolver;
import dev.quantumchamber.candidate.M6CandidatePolicySelector;
import dev.quantumchamber.candidate.NewUniverseIntent;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.candidate.SourceGenerationSnapshot;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.UniverseAllocationLedger;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.universe.DesiredAvailability;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.GenerationSettingsSnapshot;
import dev.quantumchamber.universe.Minecraft121SettingsLifecycle;
import dev.quantumchamber.universe.OverworldPreset;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseLifecycleService;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.densityfunction.DensityFunction;

/** 1.6.0 C3：巨大生態域與螺旋宇宙真的建得起來、生成得出地形，而且只影響自己。 */
public final class M6UniverseTerrainGameTests implements FabricGameTest {
    private static final int[][] SPOTS = {{40, 40}, {3000, -2000}, {-60_000, 45_000}};

    /**
     * 同種子的四種宇宙各建兩個：同一種的兩個完全相同（重開伺服器時也是照目錄重建，走到新區塊才接得起來），不同種的不同；原本的主世界不變。
     * 防的風險：螺旋的扭曲漏到其他世界，或每次建立都不一樣。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_terrain_kinds", tickLimit = 2400)
    public void each_kind_is_reproducible_and_only_changes_itself(TestContext context) {
        var server = context.getWorld().getServer();
        var before = climate(server.getOverworld());
        var seen = new ArrayList<List<Double>>();
        for (var preset : OverworldPreset.values()) {
            var first = create(context, preset);
            var climate = climate(first);
            context.assertEquals(climate, climate(create(context, preset)), preset + "：同種子的兩個宇宙要一樣");
            context.assertTrue(preset == OverworldPreset.AMPLIFIED || !seen.contains(climate), preset + "：生態域分布要和其他種不同");
            seen.add(climate);
            var generator = (NoiseChunkGenerator) first.getChunkManager().getChunkGenerator();
            context.assertEquals(preset == OverworldPreset.LARGE_BIOMES, generator.matchesSettings(ChunkGeneratorSettings.LARGE_BIOMES), preset + " 的原版設定");
        }
        context.assertEquals(before, climate(server.getOverworld()), "原本的主世界不變");
        context.complete();
    }

    /**
     * 真的生成區塊：底層是基岩、地表在正常高度，地形和另一個同種子的宇宙逐格相同。防的風險：扭曲後的取樣在某些座標丟出，或變成空洞的世界。
     * 比的是地物之前的地形：礦脈與石頭團塊跨區塊時的先後，原版本來就不固定。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_terrain_chunks", tickLimit = 6000)
    public void unusual_universes_generate_solid_ground(TestContext context) {
        for (var preset : List.of(OverworldPreset.LARGE_BIOMES, OverworldPreset.SPIRAL)) {
            var first = create(context, preset);
            var second = create(context, preset);
            for (var spot : SPOTS) {
                var bottom = first.getChunk(spot[0] >> 4, spot[1] >> 4).getBlockState(new BlockPos(spot[0], first.getBottomY(), spot[1]));
                context.assertTrue(bottom.isOf(Blocks.BEDROCK), preset + " 的最底層是基岩：" + bottom);
                int top = first.getTopY(Heightmap.Type.WORLD_SURFACE, spot[0], spot[1]);
                context.assertTrue(top > 0 && top < 320, preset + " 的地表高度：" + top);
                context.assertEquals(terrain(first, spot), terrain(second, spot), preset + "：同種子的兩個宇宙逐格相同");
            }
        }
        context.complete();
    }

    /**
     * 從普通宇宙的走廊抽到這兩種門：配置、登錄、開出世界都成立，種子是新的，地形是抽到的那一種。防的風險：門選得到、宇宙卻開不出來，整隊被送回。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_terrain_doors", tickLimit = 6000)
    public void unusual_doors_open_the_universe_they_promise(TestContext context) throws Exception {
        var server = context.getWorld().getServer();
        var catalog = UniverseRegistryState.get(server);
        var sourceId = UniverseId.of(UUID.randomUUID());
        M6ProfileProbePhases.fixtureSource(server, sourceId, OverworldPreset.NORMAL.id());
        var source = catalog.flushedRecords().get(sourceId).generation();
        var entropy = CandidateEntropyState.loadOrCreate(server.getSavePath(WorldSavePath.ROOT), false);
        var policy = M6CandidatePolicySelector.forNewSession(server).freeze(-1, entropy.entropyFingerprint(), new SourceFamilyRef.Catalog(sourceId, DimensionRole.OVERWORLD));
        var resolver = new CandidateResolver(entropy, Minecraft121SettingsLifecycle.registry(), () -> Minecraft121SettingsLifecycle.acquire(server));
        var session = UUID.randomUUID();
        for (var wanted : Map.of(NewUniverseIntent.LARGE_BIOMES_PROFILE_ID, OverworldPreset.LARGE_BIOMES, NewUniverseIntent.SPIRAL_PROFILE_ID, OverworldPreset.SPIRAL).entrySet()) {
            var intent = IntStream.range(0, 4096).mapToObj(station -> resolver.resolve(new DoorKey(session, station, DoorKey.DoorWallSide.NEGATIVE_LATERAL), policy, List.of(),
                            () -> new SourceGenerationSnapshot(source.rootWorldSeed(), GenerationSettingsSnapshot.fromNbt(source.targetSettingsSnapshot()))))
                    .filter(QuantumCandidate.New.class::isInstance).map(door -> ((QuantumCandidate.New) door).intent())
                    .filter(found -> found.profileId().equals(wanted.getKey())).findFirst().orElseThrow();
            var id = UniverseAllocationLedger.deriveUniverseId(intent.allocationToken());
            var authority = CollapseAuthorities.get(server);
            context.assertTrue(authority.lookupOrAppendAllocation(intent).succeeded(), wanted + "：配置");
            context.assertTrue(authority.allocateOrVerifyCatalog(intent, CollapseAuthorities.AvailabilityPolicy.MATERIALIZE_RETRY).succeeded(), wanted + "：登錄");
            catalog.changeAvailability(id, DesiredAvailability.EAGER_ENABLED);
            catalog.flush(server);
            var opened = UniverseLifecycleService.materializeAllocated(server, id);
            context.assertTrue(opened.active(), wanted + "：開出世界：" + opened.detail());
            var row = catalog.flushedRecords().get(id).generation();
            context.assertEquals(wanted.getValue(), GenerationSettingsSnapshot.fromNbt(row.targetSettingsSnapshot()).preset(), "地形種類");
            context.assertTrue(row.rootWorldSeed() != source.rootWorldSeed() && opened.world().orElseThrow().getSeed() == row.rootWorldSeed(), wanted + "：新的種子");
        }
        context.complete();
    }

    private static ServerWorld create(TestContext context, OverworldPreset preset) {
        return M6ProfileProbePhases.fixtureSource(context.getWorld().getServer(), UniverseId.of(UUID.randomUUID()), preset.id());
    }

    /** 決定生態域與大地形的五個值。 */
    private static List<Double> climate(ServerWorld world) {
        var router = world.getChunkManager().getNoiseConfig().getNoiseRouter();
        var values = new ArrayList<Double>();
        for (var spot : SPOTS) for (var part : List.of(router.continents(), router.erosion(), router.ridges(), router.temperature(), router.vegetation()))
            values.add(part.sample(new DensityFunction.UnblendedNoisePos(spot[0], 64, spot[1])));
        return values;
    }

    private static List<BlockState> terrain(ServerWorld world, int[] spot) {
        var column = world.getChunkManager().getChunkGenerator().getColumnSample(spot[0], spot[1], world, world.getChunkManager().getNoiseConfig());
        return IntStream.range(world.getBottomY(), world.getTopY()).mapToObj(column::getState).toList();
    }
}
