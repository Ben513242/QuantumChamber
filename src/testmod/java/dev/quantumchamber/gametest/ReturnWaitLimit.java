package dev.quantumchamber.gametest;

import net.minecraft.test.GameTestState;
import net.minecraft.test.TestContext;
import net.minecraft.test.TestListener;
import net.minecraft.test.TestRunContext;

/**
 * 僅 testmod（1.3.3 S10）：返還等待上限的覆寫。{@code ReturnWaitLimitMixin} 在 {@code ReturnWait.limitTicks()} 的開頭讀 {@link #ticks}；沒有覆寫時是 −1（production 的 6000）。
 * 只在該案縮短；hooks 釋放或 test 結束（含 tickLimit 逾時）時恢復。只在 server thread 呼叫。
 */
public final class ReturnWaitLimit {
    private static int ticks = -1;

    private ReturnWaitLimit() {}

    /** mixin 呼叫：覆寫中的上限；沒有覆寫時 −1。 */
    public static int ticks() { return ticks; }

    static void shorten(TestContext context, M2CorridorGameTests.TestHooks hooks, int limit) {
        if (ticks > 0) throw new IllegalStateException("S10_TEST_HOOK_RESIDUE：返還等待上限的覆寫已被持有");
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
