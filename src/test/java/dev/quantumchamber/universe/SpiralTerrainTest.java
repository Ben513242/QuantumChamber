package dev.quantumchamber.universe;

import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.universe.minecraft121.SpiralTerrain;
import java.util.Arrays;
import java.util.function.Function;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.minecraft.world.gen.densityfunction.DensityFunction;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.minecraft.world.gen.noise.NoiseRouter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** 螺旋宇宙的地形（1.6.0）。JUnit 沒有套用 mixin 時會略過：讀節點欄位要靠它。 */
class SpiralTerrainTest {
    private static final int[][] SPOTS = {{0, 0}, {100, -40}, {-1500, 900}, {12_000, 7}, {-250_000, 250_000}};

    @BeforeAll static void bootstrap() { Minecraft121WorldgenRegistryFixture.bootstrap(); }

    private static double[] sample(ChunkGeneratorSettings settings, Minecraft121WorldgenRegistryFixture f, Function<NoiseRouter, DensityFunction> part) {
        var router = NoiseConfig.create(settings, f.registries().getWrapperOrThrow(RegistryKeys.NOISE_PARAMETERS), 160L).getNoiseRouter();
        return Arrays.stream(SPOTS).mapToDouble(spot -> part.apply(router).sample(new DensityFunction.UnblendedNoisePos(spot[0], 64, spot[1]))).toArray();
    }

    @Test void everyLargeScaleNoiseIsTwistedAndTheVanillaSettingsStayUntouched() {
        try (var f = Minecraft121WorldgenRegistryFixture.load()) {
            var vanilla = f.registries().get(RegistryKeys.CHUNK_GENERATOR_SETTINGS).getOrThrow(ChunkGeneratorSettings.OVERWORLD);
            var before = sample(vanilla, f, NoiseRouter::continents);
            var spiral = SpiralTerrain.warp(vanilla);
            for (Function<NoiseRouter, DensityFunction> part : Arrays.<Function<NoiseRouter, DensityFunction>>asList(NoiseRouter::continents, NoiseRouter::erosion,
                    NoiseRouter::ridges, NoiseRouter::temperature, NoiseRouter::vegetation, NoiseRouter::initialDensityWithoutJaggedness)) {
                double[] plain = sample(vanilla, f, part), twisted = sample(spiral, f, part);
                int changed = 0;
                for (int i = 1; i < plain.length; i++) if (plain[i] != twisted[i]) changed++;
                assertTrue(changed >= 3, () -> Arrays.toString(plain) + " / " + Arrays.toString(twisted));
            }
            assertArrayEquals(before, sample(vanilla, f, NoiseRouter::continents), "原本的主世界和其他宇宙用的是同一份設定，不能被改到");
            assertSame(vanilla.surfaceRule(), spiral.surfaceRule());
            assertEquals(vanilla.seaLevel(), spiral.seaLevel());
        }
    }

    /** 已經去過的螺旋宇宙會一直走到新區塊；算法變了，新舊區塊就接不起來。要改扭曲程度請新增一種 {@link OverworldPreset}。 */
    @Test void theTerrainOfAnExistingSpiralUniverseNeverChanges() {
        try (var f = Minecraft121WorldgenRegistryFixture.load()) {
            var spiral = SpiralTerrain.warp(f.registries().get(RegistryKeys.CHUNK_GENERATOR_SETTINGS).getOrThrow(ChunkGeneratorSettings.OVERWORLD));
            assertArrayEquals(new double[] {0.17933651614367002, 0.08958894242939032, -0.2381612313563859, -0.9572139438238451, 0.02621955741104105},
                    sample(spiral, f, NoiseRouter::continents), 1.0E-9);
            assertArrayEquals(new double[] {0.05603944548464811, 0.0304550632012917, -0.12918861852289912, -0.3059674116844473, 0.44536504460623716},
                    sample(spiral, f, NoiseRouter::temperature), 1.0E-9);
        }
    }
}
