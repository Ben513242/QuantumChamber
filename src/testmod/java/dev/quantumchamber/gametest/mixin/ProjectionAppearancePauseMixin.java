package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberPowerCoordinator;
import dev.quantumchamber.gametest.M9TestHooks;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 僅 testmod（M9 plan [P-4]；spec V19、V23 (4)(5)、V26）：供電協調投影分支的外觀維護暫停。{@code ChamberPowerCoordinator.maintainProjectionAppearance} 的 HEAD：這座投影
 * （世界＋Controller 位置）經 {@link M9TestHooks#pauseProjectionAppearance} 暫停時取消這次外觀維護（T4：門板拼圖；T5 起另含外殼轉換與燈條），燈號照寫（燈號不在這個方法）。
 * 沒有暫停時不做任何事。{@code require=1}、{@code allow=1}：正式程式改名、改簽章、刪除或多出第二處時，套用 mixin 就失敗（開服即失敗），不會默默失去暫停。
 */
@Mixin(value=ChamberPowerCoordinator.class,remap=false)
abstract class ProjectionAppearancePauseMixin {
    @Inject(method="maintainProjectionAppearance(Lnet/minecraft/server/world/ServerWorld;Ldev/quantumchamber/chamber/ChamberFrame;)V",
            at=@At("HEAD"),cancellable=true,remap=false,require=1,allow=1)
    private static void quantumchamberTest$pause(ServerWorld world,ChamberFrame frame,CallbackInfo callback) {
        if(M9TestHooks.projectionAppearancePaused(world.getRegistryKey(),frame.controllerPos())) callback.cancel();
    }
}
