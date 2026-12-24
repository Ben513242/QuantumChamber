package dev.quantumchamber.universe;

import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.mixin.DensityNoiseAccess;
import dev.quantumchamber.mixin.DensityShiftAccess;
import dev.quantumchamber.universe.minecraft121.SpiralTerrain;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.math.noise.DoublePerlinNoiseSampler.NoiseParameters;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.minecraft.world.gen.densityfunction.DensityFunction;
import net.minecraft.world.gen.densityfunction.DensityFunctionTypes;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.minecraft.world.gen.noise.NoiseParametersKeys;
import net.minecraft.world.gen.noise.NoiseRouter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** 螺旋宇宙的地形（1.6.0）。 */
class SpiralTerrainTest {
    private static final int[][] SPOTS = {{0, 0}, {100, -40}, {-1500, 900}, {12_000, 7}, {-250_000, 250_000}};
    private static final List<RegistryKey<NoiseParameters>> LARGE_SCALE = List.of(NoiseParametersKeys.CONTINENTALNESS, NoiseParametersKeys.EROSION,
            NoiseParametersKeys.RIDGE, NoiseParametersKeys.TEMPERATURE, NoiseParametersKeys.VEGETATION, NoiseParametersKeys.JAGGED);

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
            // 六種雜訊在整份地形裡都換成了螺旋版；山峰鋸齒只出現在最終密度，平地上是零，光看取樣值看不出漏掉。
            var left = new ArrayList<String>();
            spiral.noiseRouter().apply(function -> {
                var noise = function instanceof DensityShiftAccess shift ? shift.quantumchamber$noise() : function instanceof DensityNoiseAccess plain ? plain.quantumchamber$noise() : null;
                if (noise != null) for (var key : LARGE_SCALE) if (noise.noiseData().matchesKey(key)) left.add(key.getValue().toString());
                return function;
            });
            assertEquals(List.of(), left, "沒有換到的雜訊");
            var jagged = onlyJagged(vanilla, f);
            assertFalse(Arrays.equals(sample(jagged, f, NoiseRouter::continents), sample(SpiralTerrain.warp(jagged), f, NoiseRouter::continents)), "山峰鋸齒");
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
            assertArrayEquals(new double[] {-0.708940473551699, 0.014599898035457758, -0.050613082436210884, -0.40340278419652703, -0.2743502469825204}, sample(SpiralTerrain.warp(onlyJagged(f.registries().get(RegistryKeys.CHUNK_GENERATOR_SETTINGS)
                    .getOrThrow(ChunkGeneratorSettings.OVERWORLD), f)), f, NoiseRouter::continents), 1.0E-9);
        }
    }

    /** 原版的山峰鋸齒單獨拿出來，放在 continents 的位置取樣（1500 與 0 是原版的比例）。 */
    private static ChunkGeneratorSettings onlyJagged(ChunkGeneratorSettings vanilla, Minecraft121WorldgenRegistryFixture f) {
        var none = DensityFunctionTypes.zero();
        var jagged = DensityFunctionTypes.noise(f.registries().getWrapperOrThrow(RegistryKeys.NOISE_PARAMETERS).getOrThrow(NoiseParametersKeys.JAGGED), 1500.0, 0.0);
        return new ChunkGeneratorSettings(vanilla.generationShapeConfig(), vanilla.defaultBlock(), vanilla.defaultFluid(),
                new NoiseRouter(none, none, none, none, none, none, jagged, none, none, none, none, none, none, none, none), vanilla.surfaceRule(), vanilla.spawnTarget(),
                vanilla.seaLevel(), vanilla.mobGenerationDisabled(), vanilla.aquifers(), vanilla.oreVeins(), vanilla.usesLegacyRandom());
    }
}
