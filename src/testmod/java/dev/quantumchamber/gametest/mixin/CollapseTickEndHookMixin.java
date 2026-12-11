package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.collapse.CollapseService;
import dev.quantumchamber.gametest.M9TestHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 僅 testmod（M9 plan [P-4]、[P-14]，Task 10）：同 tick 先後的接點。{@code CollapseService.tick()}（每個 {@code END_SERVER_TICK} 推進舊列與 HOME 列、再套用待套用的門）
 * 結束時呼叫 {@link M9TestHooks#collapseTickEnded}，執行測試排定在這個 server tick 的動作（例如 V06 (2b)：逾時在這個 tick 先成立之後，參與者才關門）。沒有排定時不做任何事；
 * 動作的例外由 {@link M9TestHooks} 收下，不往 production 丟。{@code require=1}、{@code allow=1}：方法改名或改簽章時，套用 mixin 就失敗。
 */
@Mixin(value=CollapseService.class,remap=false)
abstract class CollapseTickEndHookMixin {
    @Inject(method="tick()V",at=@At("TAIL"),remap=false,require=1,allow=1)
    private void quantumchamberTest$afterTick(CallbackInfo callback) {
        M9TestHooks.collapseTickEnded();
    }
}
