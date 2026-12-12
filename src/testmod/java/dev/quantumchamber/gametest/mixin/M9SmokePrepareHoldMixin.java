package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.gametest.M9SmokeSwitches;
import java.util.UUID;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 僅 testmod（M9 T15，人工 smoke H01、H02 的「擋住準備」）：{@code DestinationPreparer.preload}（舊列的 {@code CollapseService.prepareUniverse} 與一般門列的
 * {@code HomePassage.destination} 共用的目的地預載）的每一個回傳點：原本要回 true（預載範圍全部 FULL），而且 {@link M9SmokeSwitches#prepareHeld} 為真時，改回 false。
 * 呼叫端因此停在 {@code WaitReason.PRELOAD_NOT_FULL}（LOADING），等待提示與逾時照 production 走；ticket 照常加上、chunk 照常載入，只是不回報 FULL。
 * 開關只在 smokeServer run 以 {@code -Dquantumchamber.smoke.holdPrepare=true} 打開；其他 run 不做任何事，不改參數與結果、不吞例外。
 * {@code DestinationPreparer} 是 package-private，所以以 {@code targets} 指定；{@code preload} 有兩個回傳點，所以不加 {@code allow}；{@code require=1}：正式程式改名或改簽章時套用
 * mixin 就失敗。release JAR 不含此類（既有 artifact oracle）。
 */
@Mixin(targets="dev.quantumchamber.collapse.DestinationPreparer",remap=false)
abstract class M9SmokePrepareHoldMixin {
    @Inject(method="preload(Ljava/util/UUID;Lnet/minecraft/server/world/ServerWorld;Ldev/quantumchamber/chamber/ChamberFrame;)Z",at=@At("RETURN"),cancellable=true,
            remap=false,require=1)
    private void quantumchamberTest$smokeHoldPrepare(UUID sid,ServerWorld world,ChamberFrame frame,CallbackInfoReturnable<Boolean> callback) {
        if(callback.getReturnValueZ() && M9SmokeSwitches.prepareHeld(sid)) callback.setReturnValue(false);
    }
}
