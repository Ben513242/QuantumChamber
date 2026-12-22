package dev.quantumchamber.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.quantumchamber.universe.minecraft121.DeferredStructurePlacement;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * 延後計算的 calculator（{@link DeferredStructurePlacement}）把 {@code tryCalculate} 包成同步；沒有延後的照原版執行。
 * <p>原版的 {@code tryCalculate} 沒有同步，靠建構子先算完才安全。延後之後，生成區塊的多個 worker 可能同時第一次查詢，
 * 所以整個呼叫（含「是否已算」的判斷）都在鎖內：只會算一次，而且每個查詢都先經過同一個鎖，之後讀到的兩張表已經寫完。
 * <p>不會死結：鎖內只把定位工作排進 worker pool 並組合 future，不等待；那些工作只查 biome，不碰這個鎖。
 * 等待（{@code getPlacementPositions} 的 {@code join}）發生在放開鎖之後，和原版新世界剛建好就生成區塊時 worker 的等待相同。
 */
@Mixin(StructurePlacementCalculator.class)
public abstract class StructurePlacementCalculatorDeferredMixin implements DeferredStructurePlacement.Access {
    @Unique private volatile boolean quantumchamber$deferred;

    @Override public void quantumchamber$deferCalculation() { quantumchamber$deferred = true; }

    @WrapMethod(method="tryCalculate()V", require=1)
    private void quantumchamber$calculateOnce(Operation<Void> original) {
        if (!quantumchamber$deferred) {
            original.call();
            return;
        }
        synchronized (this) {
            original.call();
        }
    }
}
