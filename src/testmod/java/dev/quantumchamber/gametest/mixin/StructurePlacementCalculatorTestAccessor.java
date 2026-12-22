package dev.quantumchamber.gametest.mixin;

import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 僅 testmod（1.3.3 S1）：讀原版「要塞位置是否已經排入計算」的旗標（只讀）。 */
@Mixin(StructurePlacementCalculator.class)
public interface StructurePlacementCalculatorTestAccessor {
    @Accessor("calculated")
    boolean quantumchamberTest$calculated();
}
