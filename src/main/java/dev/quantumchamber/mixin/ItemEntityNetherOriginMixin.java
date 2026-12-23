package dev.quantumchamber.mixin;

import dev.quantumchamber.universe.UniverseNetherRoute;
import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.5.0 P2：不同宇宙送進地獄的掉落物不合併成一堆（{@link UniverseNetherRoute#sameOrigin}）。離開地獄就沒有紀錄，所以其他世界照原版。 */
@Mixin(ItemEntity.class)
abstract class ItemEntityNetherOriginMixin {
    @Inject(method = "tryMerge(Lnet/minecraft/entity/ItemEntity;)V", at = @At("HEAD"), cancellable = true)
    private void quantumchamber$keepOriginsApart(ItemEntity other, CallbackInfo callback) {
        if (!UniverseNetherRoute.sameOrigin((ItemEntity) (Object) this, other)) callback.cancel();
    }
}
