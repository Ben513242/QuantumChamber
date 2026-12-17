package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.collapse.ProjectionCircuitCopier;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.gametest.CircuitCopySwitch;
import dev.quantumchamber.universe.UniverseId;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 僅 testmod（電路複製 C2）：投影艙複製紅石電路的關閉開關。{@code ProjectionCircuitCopier.copy} 的 HEAD：{@link CircuitCopySwitch#skip} 為真時直接回「新寫 0 格、原本就是 0 格、沒有失敗」，
 * 一格都不讀不寫；沒有關掉時不做任何事。{@code require=1}、{@code allow=1}：正式程式改名、改簽章、刪除或多出第二處時，套用 mixin 就失敗（開服即失敗），不會默默失去開關。
 */
@Mixin(value=ProjectionCircuitCopier.class,remap=false)
abstract class ProjectionCircuitCopySwitchMixin {
    @Inject(method="copy(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/server/world/ServerWorld;Ldev/quantumchamber/chamber/ChamberFrame;"
            + "Ldev/quantumchamber/chamber/ChamberTier;Ldev/quantumchamber/collapse/ProjectionProtectionIndex;Ljava/util/UUID;Ldev/quantumchamber/universe/UniverseId;)"
            + "Ldev/quantumchamber/collapse/ProjectionCircuitCopier$Result;",
            at=@At("HEAD"),cancellable=true,remap=false,require=1,allow=1)
    private static void quantumchamberTest$switchedOff(ServerWorld source,ServerWorld destination,ChamberFrame frame,ChamberTier tier,ProjectionProtectionIndex index,UUID chamber,
            UniverseId universe,CallbackInfoReturnable<ProjectionCircuitCopier.Result> callback) {
        if(CircuitCopySwitch.skip()) callback.setReturnValue(new ProjectionCircuitCopier.Result(0,0,Optional.empty()));
    }
}
