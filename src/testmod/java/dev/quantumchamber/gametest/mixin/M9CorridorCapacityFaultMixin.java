package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.gametest.M9TestHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 僅 testmod（M9 Task 8；spec V09 的 CORRIDOR_FULL「容量 fixture」）：以 {@link M9TestHooks#fillCorridor} 開著期間，原艙的 {@code reserveInitial}（帶語意的那一個
 * overload，另一個委派給它）與投影艙的 {@code reserveHomeInitial} 在開頭丟出 {@code CorridorSpaceFull}（1.4.0 W1：走廊全空時放得下，也就是等別隊離開就有空間的那一種，型別同真實的走廊額度不足），
 * 出發因此走 production 的走廊容量被拒分支。沒有開時不做任何事。{@code require=1}、{@code allow=1}。
 */
@Mixin(value=CorridorPageManager.class,remap=false)
abstract class M9CorridorCapacityFaultMixin {
    @Inject(method="reserveInitial(Ljava/util/UUID;Ljava/util/UUID;Lnet/minecraft/util/math/Direction;Ljava/util/Set;Ldev/quantumchamber/persistence/SessionSemantics;)Ldev/quantumchamber/corridor/CorridorPageManager$PreparedMappings;",
            at=@At("HEAD"),remap=false,require=1,allow=1)
    private void quantumchamberTest$origin(CallbackInfoReturnable<CorridorPageManager.PreparedMappings> callback) {
        if(M9TestHooks.corridorFull()) throw new dev.quantumchamber.corridor.CorridorSpaceFull("走廊空間不足（M9 GameTest 受控的走廊容量 fixture）",false,true);
    }

    @Inject(method="reserveHomeInitial",at=@At("HEAD"),remap=false,require=1,allow=1)
    private void quantumchamberTest$projection(CallbackInfoReturnable<CorridorPageManager.PreparedMappings> callback) {
        if(M9TestHooks.corridorFull()) throw new dev.quantumchamber.corridor.CorridorSpaceFull("走廊空間不足（M9 GameTest 受控的走廊容量 fixture）",false,true);
    }
}
