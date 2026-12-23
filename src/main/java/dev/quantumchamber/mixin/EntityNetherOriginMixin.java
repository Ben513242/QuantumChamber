package dev.quantumchamber.mixin;

import dev.quantumchamber.universe.UniverseNetherRoute;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 1.5.0 P2：實體記得自己從哪個宇宙進地獄（{@link UniverseNetherRoute}）。跨維度時原版以 NBT 複製實體，所以跟著走；玩家重生不經 NBT，所以不帶過去。 */
@Mixin(Entity.class)
abstract class EntityNetherOriginMixin implements UniverseNetherRoute.Origin {
    @Unique private String quantumchamber$netherPortalFrom;

    @Override public String quantumchamber$netherPortalFrom() { return quantumchamber$netherPortalFrom; }
    @Override public void quantumchamber$setNetherPortalFrom(String world) { quantumchamber$netherPortalFrom = world; }

    @Inject(method = "writeNbt", at = @At("RETURN"))
    private void quantumchamber$writeNetherOrigin(NbtCompound nbt, CallbackInfoReturnable<NbtCompound> callback) {
        if (quantumchamber$netherPortalFrom != null) nbt.putString(UniverseNetherRoute.NBT_KEY, quantumchamber$netherPortalFrom);
    }

    @Inject(method = "readNbt", at = @At("RETURN"))
    private void quantumchamber$readNetherOrigin(NbtCompound nbt, CallbackInfo callback) {
        quantumchamber$netherPortalFrom = nbt.contains(UniverseNetherRoute.NBT_KEY, NbtElement.STRING_TYPE) ? nbt.getString(UniverseNetherRoute.NBT_KEY) : null;
    }
}
