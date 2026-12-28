package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.candidate.SourceWorldSupport;
import dev.quantumchamber.gametest.M9TestHooks;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 僅 testmod（1.8.1 S2）：{@link M9TestHooks#departFromAnyDimension} 開著期間，地獄與終界的原艙照 1.8.0 以前那樣出發。沒有開時不做任何事。 */
@Mixin(value=SourceWorldSupport.class,remap=false)
abstract class DepartureDimensionSwitchMixin {
    @Inject(method="wrongDimension",at=@At("HEAD"),cancellable=true,remap=false,require=1,allow=1)
    private static void quantumchamberTest$anyDimension(World world,CallbackInfoReturnable<Boolean> callback) {
        if(M9TestHooks.departingFromAnyDimension()) callback.setReturnValue(false);
    }
}
