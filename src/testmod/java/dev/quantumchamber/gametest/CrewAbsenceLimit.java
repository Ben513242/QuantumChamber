package dev.quantumchamber.gametest;

import net.minecraft.test.GameTestState;
import net.minecraft.test.TestContext;
import net.minecraft.test.TestListener;
import net.minecraft.test.TestRunContext;

/**
 * 僅 testmod（1.5.0 P5）：隊員都離線時等待上限的覆寫。{@code CrewAbsenceLimitMixin} 在 {@code CrewAbsence.limitTicks()} 的開頭讀 {@link #ticks}；沒有覆寫時是 −1（production 的 6000）。
 * 只在該案縮短；hooks 釋放或 test 結束（含 tickLimit 逾時）時恢復。只在 server thread 呼叫。
 */
public final class CrewAbsenceLimit {
    private static int ticks = -1;

    private CrewAbsenceLimit() {}

    /** mixin 呼叫：覆寫中的上限；沒有覆寫時 −1。 */
    public static int ticks() { return ticks; }

    static void shorten(TestContext context, M2CorridorGameTests.TestHooks hooks, int limit) {
        if (ticks > 0) throw new IllegalStateException("P5_TEST_HOOK_RESIDUE：離線等待上限的覆寫已被持有");
        if (limit < 1) throw new IllegalArgumentException("上限至少 1 tick：" + limit);
        hooks.add(() -> ticks = -1);
        M5GameTestSupport.gameTestState(context).addListener(new TestListener() {
            @Override public void onStarted(GameTestState test) { }
            @Override public void onPassed(GameTestState test, TestRunContext run) { ticks = -1; }
            @Override public void onFailed(GameTestState test, TestRunContext run) { ticks = -1; }
            @Override public void onRetry(GameTestState lastState, GameTestState nextState, TestRunContext run) { }
        });
        ticks = limit;
    }
}
