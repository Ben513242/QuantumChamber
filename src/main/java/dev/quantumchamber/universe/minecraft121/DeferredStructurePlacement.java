package dev.quantumchamber.universe.minecraft121;

import dev.quantumchamber.universe.UniverseKeys;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;

/**
 * 平行宇宙建構時不提前計算要塞位置（1.3.3 S1）。原版 {@code ServerWorld} 建構子會把約 128 個定位工作排進共用 worker pool，
 * 下一個世界建構時要等前一批排空；開服重建幾十個宇宙會超過看門狗的時限。原版的查詢入口本來就會先補算，延後不改變結果。
 * <p>只作用在本模組的平行宇宙（{@link UniverseKeys#isUniverseWorld}，schema 1 與 2 都算）；原版三個維度、走廊維度與其他模組的維度照舊。
 */
public final class DeferredStructurePlacement {
    private DeferredStructurePlacement() {}

    /** 由 {@code StructurePlacementCalculatorDeferredMixin} 實作。 */
    public interface Access {
        /** 標記這個 calculator 的第一次計算已延後；之後它的 {@code tryCalculate} 以自己為鎖互斥。 */
        void quantumchamber$deferCalculation();
    }

    /** 建構子裡的那一次提前計算：是平行宇宙時標記延後並回 true（caller 略過原呼叫），否則回 false。 */
    public static boolean defer(ServerWorld world, StructurePlacementCalculator calculator) {
        if (!UniverseKeys.isUniverseWorld(world.getRegistryKey())) return false;
        ((Access) calculator).quantumchamber$deferCalculation();
        return true;
    }
}
