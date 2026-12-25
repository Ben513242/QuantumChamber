package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.gametest.ChunkStorageFault;
import dev.quantumchamber.persistence.ChunkStorageSupport;
import net.minecraft.world.storage.RegionBasedStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 僅 testmod：{@link ChunkStorageFault} 開著期間，讀到的 region 儲存是 null。 */
@Mixin(value = ChunkStorageSupport.class, remap = false)
abstract class ChunkStorageFaultMixin {
    @Inject(method = "regionStorage", at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private static void quantumchamberTest$replaced(CallbackInfoReturnable<RegionBasedStorage> callback) {
        if (ChunkStorageFault.isReplaced()) callback.setReturnValue(null);
    }
}
