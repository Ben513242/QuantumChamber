package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.collapse.PrepareTimeout;
import dev.quantumchamber.gametest.M9TestHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 僅 testmod（M9 plan [P-4]、Task 10；spec 2.2「GameTest 以 testmod 的接點縮短」）：準備逾時的上限。{@code PrepareTimeout.limitTicks()} 是 production 讀上限的唯一入口；
 * 以 {@link M9TestHooks#overridePrepareTimeoutLimit} 覆寫期間回覆寫的值，沒有覆寫時不做任何事（production 的常數 6000）。release JAR 不含此類（既有 artifact oracle）。
 * {@code require=1}、{@code allow=1}：正式程式改名、改簽章、刪除時，套用 mixin 就失敗。
 */
@Mixin(value=PrepareTimeout.class,remap=false)
abstract class PrepareTimeoutLimitMixin {
    @Inject(method="limitTicks()I",at=@At("HEAD"),cancellable=true,remap=false,require=1,allow=1)
    private static void quantumchamberTest$limit(CallbackInfoReturnable<Integer> callback) {
        int limit=M9TestHooks.prepareTimeoutLimit();
        if(limit>0) callback.setReturnValue(limit);
    }
}
