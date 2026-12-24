package dev.quantumchamber.universe.minecraft121;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.quantumchamber.mixin.DensityNoiseAccess;
import dev.quantumchamber.mixin.DensityShiftAccess;
import java.util.List;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.dynamic.CodecHolder;
import net.minecraft.util.math.noise.DoublePerlinNoiseSampler.NoiseParameters;
import net.minecraft.world.dimension.DimensionOptions;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.densityfunction.DensityFunction;
import net.minecraft.world.gen.densityfunction.DensityFunctionTypes;
import net.minecraft.world.gen.noise.NoiseParametersKeys;

/**
 * 螺旋宇宙的地形：決定生態域與大地形的六種雜訊，取樣前把座標繞原點旋轉「{@value #TWIST} × ln(離原點的距離)」。
 * 規則取自 oskar2517/spiral-worlds（MIT），這裡依 1.21 重寫，而且只作用在螺旋宇宙自己的地形函式複本，不碰其他世界的取樣。
 */
public final class SpiralTerrain {
    /** 屬於 {@code quantumchamber:spiral_v1}，不能改；要換扭曲程度就新增一種 {@code OverworldPreset}。 */
    static final double TWIST = 3.0;
    private static final List<RegistryKey<NoiseParameters>> WARPED = List.of(NoiseParametersKeys.CONTINENTALNESS, NoiseParametersKeys.EROSION,
            NoiseParametersKeys.RIDGE, NoiseParametersKeys.TEMPERATURE, NoiseParametersKeys.VEGETATION, NoiseParametersKeys.JAGGED);

    private SpiralTerrain() {}

    /** {@code vanilla} 換成螺旋地形的複本；維度類型與生態域來源照舊。 */
    static DimensionOptions warp(DimensionOptions vanilla) {
        if (!(vanilla.chunkGenerator() instanceof NoiseChunkGenerator generator)) throw new IllegalStateException("SPIRAL_GENERATOR_UNSUPPORTED");
        return new DimensionOptions(vanilla.dimensionTypeEntry(),
                new NoiseChunkGenerator(generator.getBiomeSource(), RegistryEntry.of(warp(generator.getSettings().value()))));
    }

    /** {@code vanilla} 不變；JUnit 直接比對兩份設定。 */
    public static ChunkGeneratorSettings warp(ChunkGeneratorSettings vanilla) {
        return new ChunkGeneratorSettings(vanilla.generationShapeConfig(), vanilla.defaultBlock(), vanilla.defaultFluid(),
                vanilla.noiseRouter().apply(SpiralTerrain::warp), vanilla.surfaceRule(), vanilla.spawnTarget(), vanilla.seaLevel(),
                vanilla.mobGenerationDisabled(), vanilla.aquifers(), vanilla.oreVeins(), vanilla.usesLegacyRandom());
    }

    private static DensityFunction warp(DensityFunction function) {
        if (function instanceof DensityShiftAccess node && warped(node.quantumchamber$noise()))
            return new SpiralNoise(node.quantumchamber$noise(), node.quantumchamber$shiftX(), node.quantumchamber$shiftY(), node.quantumchamber$shiftZ(),
                    node.quantumchamber$xzScale(), node.quantumchamber$yScale());
        if (function instanceof DensityNoiseAccess node && warped(node.quantumchamber$noise()))
            return new SpiralNoise(node.quantumchamber$noise(), DensityFunctionTypes.zero(), DensityFunctionTypes.zero(), DensityFunctionTypes.zero(),
                    node.quantumchamber$xzScale(), node.quantumchamber$yScale());
        return function;
    }

    private static boolean warped(DensityFunction.Noise noise) { return WARPED.stream().anyMatch(noise.noiseData()::matchesKey); }

    /** 原版 shifted noise 加上旋轉。 */
    record SpiralNoise(Noise noise, DensityFunction shiftX, DensityFunction shiftY, DensityFunction shiftZ, double xzScale, double yScale)
            implements DensityFunction {
        private static final MapCodec<SpiralNoise> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Noise.CODEC.fieldOf("noise").forGetter(SpiralNoise::noise),
                DensityFunction.FUNCTION_CODEC.fieldOf("shift_x").forGetter(SpiralNoise::shiftX),
                DensityFunction.FUNCTION_CODEC.fieldOf("shift_y").forGetter(SpiralNoise::shiftY),
                DensityFunction.FUNCTION_CODEC.fieldOf("shift_z").forGetter(SpiralNoise::shiftZ),
                Codec.DOUBLE.fieldOf("xz_scale").forGetter(SpiralNoise::xzScale),
                Codec.DOUBLE.fieldOf("y_scale").forGetter(SpiralNoise::yScale)).apply(instance, SpiralNoise::new));
        /** 沒有註冊成資料包能用的類型：螺旋地形只存在記憶體裡，存檔只記它的 provider id。 */
        private static final CodecHolder<SpiralNoise> CODEC_HOLDER = CodecHolder.of(CODEC);

        @Override public double sample(NoisePos pos) {
            double x = pos.blockX() * xzScale + shiftX.sample(pos);
            double y = pos.blockY() * yScale + shiftY.sample(pos);
            double z = pos.blockZ() * xzScale + shiftZ.sample(pos);
            // StrictMath：Windows 與 Linux 算出來要逐位元相同，世界搬到別的機器地形才接得起來。
            double distance = StrictMath.sqrt(x * x + z * z);
            // 原點本身沒有方向，ln(0) 也沒有定義。
            if (distance < 1.0E-9) return noise.sample(x, y, z);
            double angle = TWIST * StrictMath.log(distance);
            double cos = StrictMath.cos(angle), sin = StrictMath.sin(angle);
            return noise.sample(x * cos - z * sin, y, x * sin + z * cos);
        }

        @Override public void fill(double[] densities, EachApplier applier) { applier.fill(densities, this); }

        @Override public DensityFunction apply(DensityFunctionVisitor visitor) {
            return visitor.apply(new SpiralNoise(visitor.apply(noise), shiftX.apply(visitor), shiftY.apply(visitor), shiftZ.apply(visitor), xzScale, yScale));
        }

        @Override public double minValue() { return -maxValue(); }
        @Override public double maxValue() { return noise.getMaxValue(); }
        @Override public CodecHolder<? extends DensityFunction> getCodecHolder() { return CODEC_HOLDER; }
    }
}
