package dev.quantumchamber.mixin;

import net.minecraft.world.gen.densityfunction.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 原版帶位移的雜訊節點；給螺旋與淹水地形做複本用，只讀。 */
@Mixin(targets = "net.minecraft.world.gen.densityfunction.DensityFunctionTypes$ShiftedNoise")
public interface DensityShiftAccess {
    @Accessor("noise") DensityFunction.Noise quantumchamber$noise();
    @Accessor("xzScale") double quantumchamber$xzScale();
    @Accessor("yScale") double quantumchamber$yScale();
    @Accessor("shiftX") DensityFunction quantumchamber$shiftX();
    @Accessor("shiftY") DensityFunction quantumchamber$shiftY();
    @Accessor("shiftZ") DensityFunction quantumchamber$shiftZ();
}
