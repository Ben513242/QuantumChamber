package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.quantumchamber.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 T7（spec 5.4、文末修訂 R-4；V31 的精確值，plan [P-5]）：三種方塊每個狀態的光照，以使用者第一輪截圖意見第 2 題「維持」之後的定稿值逐一核對。期望值都在本測試明列，
 * 不讀 production 的常數；關係（誰發光、誰不發光）另見 {@code M9BlockStateResourceTest#lightRelations}。
 */
class M9LightLevelTest {
    /** spec 5.4：Controller 燈號 0～5 的光照 0／6／9／12／15／3。 */
    private static final List<Integer> CONTROLLER_BY_LAMP = List.of(0, 6, 9, 12, 15, 3);
    /** spec 5.4：關門、不是回家門、已拼好而且在十字上（row 或 col 是 2）的 9 個 panel 光照 7，其他狀態 0。 */
    private static final Set<Integer> CROSS_PANELS = Set.of(3, 8, 11, 12, 13, 14, 15, 18, 23);
    private static final int CROSS_LIGHT = 7;
    /** 文末修訂 R-4：合金依 deco 的光照（不看 facing）：1～6 與 9 是 7，0（一般合金）、7（通風口）、8（格柵）是 0。 */
    private static final Map<Integer, Integer> ALLOY_BY_DECO = Map.of(0, 0, 1, 7, 2, 7, 3, 7, 4, 7, 5, 7, 6, 7, 7, 0, 8, 0, 9, 7);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        ModBlocks.register();
    }

    @Test
    void controllerLightFollowsLampTable() {
        var states = ModBlocks.CHAMBER_CONTROLLER.getStateManager().getStates();
        List<Executable> checks = new ArrayList<>();
        checks.add(() -> assertEquals(24, states.size(), "走訪 Controller 的全部狀態"));
        for (BlockState state : states) {
            int want = CONTROLLER_BY_LAMP.get(state.get(ChamberControllerBlock.LAMP));
            checks.add(() -> assertEquals(want, state.getLuminance(), state + " 的光照"));
        }
        assertAll(checks);
    }

    @Test
    void bulkheadLightIsSevenOnlyOnClosedAssembledCrossAndChosenDoor() {
        var states = ModBlocks.QUANTUM_BULKHEAD.getStateManager().getStates();
        List<Executable> checks = new ArrayList<>();
        checks.add(() -> assertEquals(1040, states.size(), "走訪 bulkhead 的全部狀態"));
        for (BlockState state : states) {
            boolean lit = !state.get(QuantumBulkheadBlock.OPEN) && !state.get(QuantumBulkheadBlock.HOME_MARKER)
                    && (state.get(QuantumBulkheadBlock.CHOSEN_MARKER) || CROSS_PANELS.contains(state.get(QuantumBulkheadBlock.PANEL)));
            int want = lit ? CROSS_LIGHT : 0;
            checks.add(() -> assertEquals(want, state.getLuminance(), state + " 的光照"));
        }
        assertAll(checks);
    }

    @Test
    void alloyLightFollowsDecorationTable() {
        var states = ModBlocks.ADAPTIVE_ALLOY.getStateManager().getStates();
        List<Executable> checks = new ArrayList<>();
        checks.add(() -> assertEquals(40, states.size(), "走訪合金的全部狀態"));
        checks.add(() -> assertEquals(10, ALLOY_BY_DECO.size(), "deco 0～9 都有期望值"));
        for (BlockState state : states) {
            int want = ALLOY_BY_DECO.get(state.get(AdaptiveAlloyBlock.DECO));
            checks.add(() -> assertEquals(want, state.getLuminance(), state + " 的光照"));
        }
        assertAll(checks);
    }
}
