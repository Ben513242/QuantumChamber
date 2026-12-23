package dev.quantumchamber.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.quantumchamber.universe.UniverseKeys;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 1.5.0 P2：平行宇宙和原本的主世界一樣點得起地獄門（原版只認主世界與地獄）；走廊不行。client 也用這個判斷決定打火石能不能點。 */
@Mixin(AbstractFireBlock.class)
abstract class AbstractFireUniversePortalMixin {
    @ModifyReturnValue(method = "isOverworldOrNether", at = @At("RETURN"))
    private static boolean quantumchamber$universeToo(boolean allowed, World world) {
        return allowed || UniverseKeys.isUniverseWorld(world.getRegistryKey());
    }
}
