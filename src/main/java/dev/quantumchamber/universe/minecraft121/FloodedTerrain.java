package dev.quantumchamber.universe.minecraft121;

import com.mojang.serialization.MapCodec;
import dev.quantumchamber.mixin.DensityNoiseAccess;
import dev.quantumchamber.mixin.DensityShiftAccess;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.dynamic.CodecHolder;
import net.minecraft.world.dimension.DimensionOptions;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.densityfunction.DensityFunction;
import net.minecraft.world.gen.noise.NoiseParametersKeys;

/**
 * 淹水宇宙的地形：海平面抬高到 {@value #SEA_LEVEL}，大陸性整體降低 {@value #LOWERING}。只作用在淹水宇宙自己的地形設定複本。
 * 地形模組換掉大陸性雜訊時（例如 Tectonic），只剩抬高海平面有作用。
 */
public final class FloodedTerrain {
    /** 這三個值屬於 {@code quantumchamber:flooded_v1}，不能改；要換就新增一種 {@code OverworldPreset}。 */
    static final int SEA_LEVEL = 83;
    static final double LOWERING = 0.5;
    /** 原版的蘑菇島在 -1.05 以下，所以最低只降到這裡，不然深海會整片變成蘑菇島；本來就更低的不變。 */
    static final double LOWEST = -1.02;

    private FloodedTerrain() {}

    /** {@code vanilla} 換成淹水地形的複本；維度類型與生態域來源照舊。 */
    static DimensionOptions flood(DimensionOptions vanilla) {
        if (!(vanilla.chunkGenerator() instanceof NoiseChunkGenerator generator)) throw new IllegalStateException("FLOODED_GENERATOR_UNSUPPORTED");
        return new DimensionOptions(vanilla.dimensionTypeEntry(),
                new NoiseChunkGenerator(generator.getBiomeSource(), RegistryEntry.of(flood(generator.getSettings().value()))));
    }

    /** {@code vanilla} 不變；JUnit 直接比對兩份設定。 */
    public static ChunkGeneratorSettings flood(ChunkGeneratorSettings vanilla) {
        return new ChunkGeneratorSettings(vanilla.generationShapeConfig(), vanilla.defaultBlock(), vanilla.defaultFluid(),
                vanilla.noiseRouter().apply(FloodedTerrain::lower), vanilla.surfaceRule(), vanilla.spawnTarget(), SEA_LEVEL,
                vanilla.mobGenerationDisabled(), vanilla.aquifers(), vanilla.oreVeins(), vanilla.usesLegacyRandom());
    }

    private static DensityFunction lower(DensityFunction function) {
        var noise = function instanceof DensityShiftAccess shifted ? shifted.quantumchamber$noise()
                : function instanceof DensityNoiseAccess plain ? plain.quantumchamber$noise() : null;
        return noise != null && noise.noiseData().matchesKey(NoiseParametersKeys.CONTINENTALNESS) ? new Lowered(function) : function;
    }

    /** {@code continents} 的值降低之後的結果。 */
    record Lowered(DensityFunction continents) implements DensityFunction {
        private static final MapCodec<Lowered> CODEC = DensityFunction.FUNCTION_CODEC.fieldOf("continents").xmap(Lowered::new, Lowered::continents);
        /** 沒有註冊成資料包能用的類型：淹水地形只存在記憶體裡，存檔只記它的 provider id。 */
        private static final CodecHolder<Lowered> CODEC_HOLDER = CodecHolder.of(CODEC);

        private static double lower(double value) { return value <= LOWEST ? value : Math.max(value - LOWERING, LOWEST); }

        @Override public double sample(NoisePos pos) { return lower(continents.sample(pos)); }

        @Override public void fill(double[] densities, EachApplier applier) {
            continents.fill(densities, applier);
            for (int i = 0; i < densities.length; i++) densities[i] = lower(densities[i]);
        }

        @Override public DensityFunction apply(DensityFunctionVisitor visitor) { return visitor.apply(new Lowered(continents.apply(visitor))); }

        @Override public double minValue() { return lower(continents.minValue()); }
        @Override public double maxValue() { return lower(continents.maxValue()); }
        @Override public CodecHolder<? extends DensityFunction> getCodecHolder() { return CODEC_HOLDER; }
    }
}
