package dev.quantumchamber.universe;

import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.universe.minecraft121.FloodedTerrain;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.source.MultiNoiseBiomeSource;
import net.minecraft.world.biome.source.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.densityfunction.DensityFunction;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.minecraft.world.gen.noise.NoiseRouter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** 淹水宇宙的地形（1.9.0 F1）。 */
class FloodedTerrainTest {
    /** 最後兩點分別落在「降到最低值為止」與「本來就更低、不變」的範圍，三種算法都守得到。 */
    private static final int[][] SPOTS = {{0, 0}, {100, -40}, {-1500, 900}, {12_000, 7}, {-250_000, 250_000}, {4600, -7000}, {4200, -3800}};
    private static final HeightLimitView HEIGHT = HeightLimitView.create(-64, 384);

    @BeforeAll static void bootstrap() { Minecraft121WorldgenRegistryFixture.bootstrap(); }

    private static ChunkGeneratorSettings vanilla(Minecraft121WorldgenRegistryFixture f) {
        return f.registries().get(RegistryKeys.CHUNK_GENERATOR_SETTINGS).getOrThrow(ChunkGeneratorSettings.OVERWORLD);
    }

    private static NoiseConfig noise(ChunkGeneratorSettings settings, Minecraft121WorldgenRegistryFixture f, long seed) {
        return NoiseConfig.create(settings, f.registries().getWrapperOrThrow(RegistryKeys.NOISE_PARAMETERS), seed);
    }

    private static double[] sample(ChunkGeneratorSettings settings, Minecraft121WorldgenRegistryFixture f, Function<NoiseRouter, DensityFunction> part) {
        var router = noise(settings, f, 160L).getNoiseRouter();
        return Arrays.stream(SPOTS).mapToDouble(spot -> part.apply(router).sample(new DensityFunction.UnblendedNoisePos(spot[0], 64, spot[1]))).toArray();
    }

    /** 約 20,000×20,000 格裡 400 個點的海底與水面高度。 */
    private static List<int[]> columns(ChunkGeneratorSettings settings, Minecraft121WorldgenRegistryFixture f) {
        var biomes = MultiNoiseBiomeSource.create(f.registries().get(RegistryKeys.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getEntry(MultiNoiseBiomeSourceParameterLists.OVERWORLD).orElseThrow());
        var generator = new NoiseChunkGenerator(biomes, RegistryEntry.of(settings));
        var noise = noise(settings, f, 160L);
        return IntStream.range(0, 400).parallel().mapToObj(i -> {
            int x = (i % 20 - 10) * 1000 + 8, z = (i / 20 - 10) * 1000 + 8;
            return new int[] {generator.getHeight(x, z, Heightmap.Type.OCEAN_FLOOR_WG, HEIGHT, noise), generator.getHeight(x, z, Heightmap.Type.WORLD_SURFACE_WG, HEIGHT, noise)};
        }).toList();
    }

    private static long wet(List<int[]> columns) { return columns.stream().filter(column -> column[1] > column[0]).count(); }

    /** 防的風險：設定少接一半（只抬海平面，或只壓低陸地），開出來的不是「整片淹水」。 */
    @Test void almostEverythingIsUnderDeepWater() {
        try (var f = Minecraft121WorldgenRegistryFixture.load()) {
            var plain = columns(vanilla(f), f);
            var flooded = columns(FloodedTerrain.flood(vanilla(f)), f);
            assertTrue(wet(plain) < 240, "普通宇宙：400 個點有水的 " + wet(plain));
            assertTrue(wet(flooded) > 370, "淹水宇宙：400 個點有水的 " + wet(flooded));
            assertTrue(flooded.stream().filter(column -> column[1] > column[0]).allMatch(column -> column[1] == 83), "水面在 y 83");
            var depths = flooded.stream().mapToInt(column -> column[1] - column[0]).sorted().toArray();
            assertTrue(depths[200] >= 30, "水深中位數 " + depths[200]);
        }
    }

    /** 已經去過的淹水宇宙會一直走到新區塊；算法變了，新舊區塊就接不起來。要改淹水程度請新增一種 {@link OverworldPreset}。 */
    @Test void theTerrainOfAnExistingFloodedUniverseNeverChanges() {
        try (var f = Minecraft121WorldgenRegistryFixture.load()) {
            var flooded = FloodedTerrain.flood(vanilla(f));
            assertEquals(83, flooded.seaLevel());
            var actual = sample(flooded, f, NoiseRouter::continents);
            assertArrayEquals(new double[] {-0.3142513335912456, -0.08866779813743342, -0.8137006019282733, -0.2826120892471672, -0.6411025325499833, -1.02, -1.081659829256086}, actual, 1.0E-9, () -> Arrays.toString(actual));
        }
    }

    /** 只有大陸性變低，其他雜訊、地表規則與礦脈照原版；原本的主世界和其他宇宙用的是同一份設定，不能被改到。 */
    @Test void onlyTheContinentsSinkAndTheVanillaSettingsStayUntouched() {
        try (var f = Minecraft121WorldgenRegistryFixture.load()) {
            var vanilla = vanilla(f);
            var before = sample(vanilla, f, NoiseRouter::continents);
            var flooded = FloodedTerrain.flood(vanilla);
            var expected = Arrays.stream(before).map(value -> value <= -1.02 ? value : Math.max(value - 0.5, -1.02)).toArray();
            assertArrayEquals(expected, sample(flooded, f, NoiseRouter::continents), 1.0E-9);
            for (Function<NoiseRouter, DensityFunction> part : Arrays.<Function<NoiseRouter, DensityFunction>>asList(NoiseRouter::erosion, NoiseRouter::ridges,
                    NoiseRouter::temperature, NoiseRouter::vegetation, NoiseRouter::veinToggle))
                assertArrayEquals(sample(vanilla, f, part), sample(flooded, f, part));
            assertSame(vanilla.surfaceRule(), flooded.surfaceRule());
            assertArrayEquals(before, sample(vanilla, f, NoiseRouter::continents));
            assertEquals(63, vanilla.seaLevel());
        }
    }
}
