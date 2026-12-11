package dev.quantumchamber.gametest;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTestState;
import net.minecraft.test.TestContext;
import net.minecraft.test.TestListener;
import net.minecraft.test.TestRunContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M9 的 testmod hook（plan [P-4]；mixin 讀取的靜態狀態，release JAR 不含此類）。
 * <ul>
 * <li>投影的外觀維護暫停（spec V19、V23 (4)(5)、V26）：{@code ProjectionAppearancePauseMixin} 在 {@code ChamberPowerCoordinator.maintainProjectionAppearance}
 *     的開頭呼叫 {@link #projectionAppearancePaused}；暫停中的投影（世界＋投影 Controller 的位置）不做協調器的外觀維護寫入（T4：門板拼圖；T5 起另含外殼轉換與燈條），
 *     燈號照寫。只在該案以 {@link #pauseProjectionAppearance} 設定；呼叫端可用回傳的 Runnable 提早解除，hooks 釋放或 test 結束（含 tickLimit 逾時）時一定恢復。</li>
 * </ul>
 * 之後各片的接點（逾時上限、出發被拒提示的開關、同 tick 先後）依 plan [P-4] 加在這裡。
 */
public final class M9TestHooks {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber-testmod");
    /**
     * 暫停外觀維護的投影（世界 key＋投影 Controller 位置）→ 這次暫停的持有者 token。恢復一律以 {@code remove(site, token)}，只清自己的暫停（T4 品質席 Q-M4）。
     */
    private static final Map<Site, Object> PAUSED = new ConcurrentHashMap<>();

    private M9TestHooks() {}

    private record Site(RegistryKey<World> world, BlockPos controller) { }

    /**
     * 暫停 {@code world} 裡 Controller 在 {@code controller} 的這座投影的外觀維護（協調器的投影分支照常協調、照寫燈號，只是不補拼板）。同一座投影已被暫停（別的持有者、
     * 或沒有恢復的殘留）時，先丟 IllegalStateException，什麼都不登記（T4 品質席 Q-M4：不會在之後清掉別人的暫停）。之後的順序比照 {@code M5GameTestSupport.installHook}：
     * 先在 hooks 登記恢復（hooks 已釋放時在這裡就丟出，什麼都還沒暫停）；再在這個 test 的原版 {@code GameTestState} 登記 TestListener（test 結束時若仍暫停就恢復並記一行
     * {@code M9_TEST_HOOK_RESIDUE} WARN，涵蓋 tickLimit 逾時而 hooks 沒有釋放的情況）；最後才暫停。恢復一律只清這次的持有者 token。回傳的 Runnable 提早解除這次暫停
     * （可重複呼叫）。只在 server thread 呼叫。
     */
    static Runnable pauseProjectionAppearance(TestContext context, ServerWorld world, BlockPos controller, M2CorridorGameTests.TestHooks hooks) {
        var site = new Site(world.getRegistryKey(), controller.toImmutable());
        if (PAUSED.containsKey(site)) throw new IllegalStateException("M9_TEST_HOOK_RESIDUE：這座投影的外觀維護已被暫停（同一座投影只能有一個持有者）：" + site);
        var token = new Object();
        hooks.add(() -> PAUSED.remove(site, token));
        M5GameTestSupport.gameTestState(context).addListener(new TestListener() {
            @Override public void onStarted(GameTestState test) { }
            @Override public void onPassed(GameTestState test, TestRunContext run) { release(test); }
            @Override public void onFailed(GameTestState test, TestRunContext run) { release(test); }
            @Override public void onRetry(GameTestState lastState, GameTestState nextState, TestRunContext run) { }

            private void release(GameTestState test) {
                if (PAUSED.remove(site, token)) LOGGER.warn("M9_TEST_HOOK_RESIDUE test={} hook=投影的外觀維護暫停 site={} failed={}：test 結束時仍暫停（hooks 沒有釋放，例如 tickLimit 逾時），"
                        + "已由 TestListener 恢復", test, site, test.isFailed());
            }
        });
        if (PAUSED.putIfAbsent(site, token) != null) throw new IllegalStateException("M9_TEST_HOOK_RESIDUE：這座投影的外觀維護已被暫停（同一座投影只能有一個持有者）：" + site);
        return () -> PAUSED.remove(site, token);
    }

    /** {@code ProjectionAppearancePauseMixin} 呼叫：{@code world} 裡 Controller 在 {@code controller} 的投影的外觀維護是否暫停中。 */
    public static boolean projectionAppearancePaused(RegistryKey<World> world, BlockPos controller) {
        return !PAUSED.isEmpty() && PAUSED.containsKey(new Site(world, controller.toImmutable()));
    }
}
