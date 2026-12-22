package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.gametest.ReturnWaitLimit;
import dev.quantumchamber.persistence.ReturnWait;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 僅 testmod（1.3.3 S10）：返還等待的上限。{@code ReturnWait.limitTicks()} 是 production 讀上限的唯一入口；以 {@link ReturnWaitLimit#shorten} 覆寫期間回覆寫的值，
 * 沒有覆寫時不做任何事（production 的常數 6000）。release JAR 不含此類。{@code require=1}、{@code allow=1}：正式程式改名、改簽章、刪除時，套用 mixin 就失敗。
 */
@Mixin(value=ReturnWait.class,remap=false)
abstract class ReturnWaitLimitMixin {
    @Inject(method="limitTicks()I",at=@At("HEAD"),cancellable=true,remap=false,require=1,allow=1)
    private static void quantumchamberTest$limit(CallbackInfoReturnable<Integer> callback) {
        int limit=ReturnWaitLimit.ticks();
        if(limit>0) callback.setReturnValue(limit);
    }
}
