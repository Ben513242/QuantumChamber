package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.collapse.TakeoverJudgment;
import dev.quantumchamber.gametest.M9TestHooks;
import java.util.function.Supplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 僅 testmod（M9 T12，spec V14 (4)「registry 不健康（注入 loadError）→ 等待、不封存」）：接管判定讀 chamber registry 時（{@code TakeoverJudgment.root} 的 HEAD），以
 * {@link M9TestHooks#takeoverRegistry} 換掉傳入的 registry：開關開著時換成一份 {@code loadError} 已設的 registry，production 的 {@code requireHealthy} 照常丟出、判定回 UNREADABLE；
 * 其他一律原樣。只影響接管判定這一次讀取，出發閘門讀到的 registry 不變（這一趟才會留在 PREPARE）。release JAR 不含此類（既有 artifact oracle）。{@code require=1}、{@code allow=1}：
 * 正式程式改名、改簽章、刪除時，套用 mixin 就失敗。
 * <p>M9 T13 Step 0（T12 品質 M-3）：{@code root} 多了一個收「讀不到的原因」的參數，兩個參數的版本轉呼叫它，所以目標改成三個參數的版本（兩個版本都經過這裡）。M9 T13 起永久封存列的
 * 開服提醒（{@code SealReminder}）也經 {@code root} 讀 registry，開關開著時同樣讀到不健康的 registry。
 */
@Mixin(value=TakeoverJudgment.class,remap=false)
abstract class TakeoverRegistryFaultMixin {
    @ModifyVariable(method="root(Ljava/util/function/Supplier;Ljava/util/UUID;Ljava/util/function/Consumer;)Ldev/quantumchamber/collapse/TakeoverJudgment$Root;",
            at=@At("HEAD"),argsOnly=true,ordinal=0,remap=false,require=1,allow=1)
    private static Supplier<ChamberRegistryState> quantumchamberTest$unhealthy(Supplier<ChamberRegistryState> registry) {
        return M9TestHooks.takeoverRegistry(registry);
    }
}
