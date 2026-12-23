package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.gametest.CrewAbsenceLimit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 僅 testmod（1.5.0 P5）：隊員都離線時的等待上限。{@code CrewAbsence.limitTicks()} 是 production 讀上限的唯一入口；以 {@link CrewAbsenceLimit#shorten} 覆寫期間回覆寫的值，
 * 沒有覆寫時不做任何事（production 的 6000）。{@code require=1}、{@code allow=1}：正式程式改名、改簽章、刪除時，套用 mixin 就失敗，不會悄悄失效。
 */
@Mixin(targets="dev.quantumchamber.collapse.CrewAbsence",remap=false)
abstract class CrewAbsenceLimitMixin {
    @Inject(method="limitTicks()I",at=@At("HEAD"),cancellable=true,remap=false,require=1,allow=1)
    private static void quantumchamberTest$limit(CallbackInfoReturnable<Integer> callback) {
        int limit=CrewAbsenceLimit.ticks();
        if(limit>0) callback.setReturnValue(limit);
    }
}
