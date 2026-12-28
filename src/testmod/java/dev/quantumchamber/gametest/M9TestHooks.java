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
 * <li>出發被拒提示的開關（T8，spec V09 的「只讀」）：{@code StartRejectionPromptSwitchMixin} 在 {@code StartRejectionNotices.send} 的開頭呼叫
 *     {@link #startRejectionPromptsSilenced}；以 {@link #silenceStartRejectionPrompts} 關掉期間，提示一則都不送（去重紀錄與 {@code start} 照舊）。</li>
 * <li>走廊容量 fixture（T8，spec V09 的 CORRIDOR_FULL）：{@code M9CorridorCapacityFaultMixin} 在 {@code CorridorPageManager.reserveInitial}／{@code reserveHomeInitial}
 *     的開頭呼叫 {@link #corridorFull}；以 {@link #fillCorridor} 開著期間，兩者都丟出與真實容量不足相同型別的 {@code IllegalStateException}。</li>
 * </ul>
 * 兩個 T8 開關都是整個 server 一份（同時只能有一個持有者），恢復規則與外觀維護暫停相同（{@link #hold}）。
 * <ul>
 * <li>準備逾時上限的覆寫（T10，spec 2.2「GameTest 以 testmod 的接點縮短」）：{@code PrepareTimeoutLimitMixin} 讀 {@link #prepareTimeoutLimit}；{@link #overridePrepareTimeoutLimit}。</li>
 * <li>同 tick 先後（T10，plan [P-14] 的 V06 (2b)「逾時先」）：{@code CollapseTickEndHookMixin} 在塌縮流程 tick 結束時呼叫 {@link #collapseTickEnded}；{@link #afterCollapseTick}。
 *     T11 的一般門列也在同一個 tick 推進（{@code HomePassage} 由 {@code CollapseService.tick} 呼叫），所以同一個接點也適用。</li>
 * <li>一般門列逾時結案的 latch 拒絕注入（T11，spec V06 (1)）：{@code HomeCloseLatchRejectMixin} 讀 {@link #timeoutLatchRejected}；{@link #rejectTimeoutLatch}。</li>
 * <li>接管判定讀到的 chamber registry 不健康（T12，spec V14 (4)）：{@code TakeoverRegistryFaultMixin} 讀 {@link #takeoverRegistry}；{@link #unhealthyTakeoverRegistry}。</li>
 * </ul>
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

    /** T12 的開關名稱：接管判定讀到的 chamber registry 不健康（{@link #unhealthyTakeoverRegistry}）。 */
    private static final String TAKEOVER_REGISTRY_UNHEALTHY = "接管判定讀到的 chamber registry 不健康";
    /** {@link #takeoverRegistry} 在開關開著時換掉 registry 的次數。 */
    private static final java.util.concurrent.atomic.AtomicInteger TAKEOVER_REGISTRY_READS = new java.util.concurrent.atomic.AtomicInteger();

    /**
     * T12（spec V14 (4)「registry 不健康（注入 loadError）→ 等待、不封存」）：開著期間，接管判定（{@code TakeoverJudgment.root}）讀到的 chamber registry 換成一份 {@code loadError} 已設的
     * {@code ChamberRegistryState}（{@code fromNbt} 讀不到 SchemaVersion 時的那一種），{@code requireHealthy} 照 production 丟出。只換接管判定的這一次讀取：出發閘門（{@code sourceSignal}）
     * 讀到的 registry 照常，所以這一趟留在 PREPARE。恢復規則比照 T8 的開關（{@link #hold}）。回傳提早關掉的動作。
     * <p>M9 T13：永久封存列的開服提醒（{@code SealReminder}）判斷原艙是否已拆除也經 {@code TakeoverJudgment.root}，所以開著期間它也讀到不健康的 registry（V16「registry 讀不到時照舊
     * ERROR」的邊界案用到）。
     */
    static Runnable unhealthyTakeoverRegistry(TestContext context, M2CorridorGameTests.TestHooks hooks) {
        TAKEOVER_REGISTRY_READS.set(0);
        return hold(context, hooks, TAKEOVER_REGISTRY_UNHEALTHY);
    }

    /** {@link #unhealthyTakeoverRegistry} 開著期間，接管判定讀 registry 的次數。 */
    static int unhealthyTakeoverRegistryReads() { return TAKEOVER_REGISTRY_READS.get(); }

    /** {@code TakeoverRegistryFaultMixin} 呼叫：開關開著時回一個讀不到（{@code loadError}）的 registry，否則原樣回傳 {@code registry}。 */
    public static java.util.function.Supplier<dev.quantumchamber.chamber.ChamberRegistryState> takeoverRegistry(
            java.util.function.Supplier<dev.quantumchamber.chamber.ChamberRegistryState> registry) {
        if (SWITCHES.isEmpty() || !SWITCHES.containsKey(TAKEOVER_REGISTRY_UNHEALTHY)) return registry;
        TAKEOVER_REGISTRY_READS.incrementAndGet();
        return () -> dev.quantumchamber.chamber.ChamberRegistryState.fromNbt(new net.minecraft.nbt.NbtCompound());
    }

    /** T8 的開關名稱（{@link #SWITCHES} 的 key）。 */
    private static final String PROMPTS_SILENCED = "出發被拒提示的送出關閉", CORRIDOR_FULL = "走廊容量 fixture";
    /** T8 開著的開關 → 持有者 token。 */
    private static final Map<String, Object> SWITCHES = new ConcurrentHashMap<>();

    /** 關掉出發被拒提示的送出（spec V09 的只讀案）；回傳的 Runnable 提早恢復，hooks 釋放或 test 結束時一定恢復。只在 server thread 呼叫。 */
    static Runnable silenceStartRejectionPrompts(TestContext context, M2CorridorGameTests.TestHooks hooks) { return hold(context, hooks, PROMPTS_SILENCED); }

    /** {@code StartRejectionPromptSwitchMixin} 呼叫：出發被拒提示的送出是否關閉中。 */
    public static boolean startRejectionPromptsSilenced() { return !SWITCHES.isEmpty() && SWITCHES.containsKey(PROMPTS_SILENCED); }

    /** 讓走廊的初始預留一律被拒（spec V09 的 CORRIDOR_FULL）；回傳的 Runnable 提早解除（解除原因），hooks 釋放或 test 結束時一定解除。只在 server thread 呼叫。 */
    static Runnable fillCorridor(TestContext context, M2CorridorGameTests.TestHooks hooks) { return hold(context, hooks, CORRIDOR_FULL); }

    /** {@code M9CorridorCapacityFaultMixin} 呼叫：走廊容量 fixture 是否開著。 */
    public static boolean corridorFull() { return !SWITCHES.isEmpty() && SWITCHES.containsKey(CORRIDOR_FULL); }

    /** 1.8.1 S2 的開關名稱（{@link #departFromAnyDimension}）。 */
    private static final String ANY_DIMENSION = "略過出發前的維度檢查";

    /**
     * 1.8.1 S2：地獄與終界的原艙在出發前就擋下，正式程式已走不進它們的走廊。走廊裡的拒絕與舊收據的取消仍保留當後盾，要測它們就先略過出發前的檢查。
     * hooks 釋放或 test 結束時一定恢復。只在 server thread 呼叫。
     */
    static Runnable departFromAnyDimension(TestContext context, M2CorridorGameTests.TestHooks hooks) { return hold(context, hooks, ANY_DIMENSION); }

    /** {@code DepartureDimensionSwitchMixin} 呼叫：出發前的維度檢查是否略過中。 */
    public static boolean departingFromAnyDimension() { return !SWITCHES.isEmpty() && SWITCHES.containsKey(ANY_DIMENSION); }

    /** T10 的準備逾時上限覆寫：目前的持有者 token 與上限（ticks）；沒有覆寫時 token 為 null。 */
    private static final Object[] LIMIT = new Object[2];

    /**
     * 準備逾時上限的覆寫（plan [P-4]，T10）：{@code PrepareTimeoutLimitMixin} 在 {@code PrepareTimeout.limitTicks()} 的開頭讀 {@link #prepareTimeoutLimit}。只在該案設定；
     * {@link Limit#set} 隨時改值（測試以「到期的 server tick − 段開始」控制到期的那一個 tick）。恢復規則比照 {@link #hold}：已被持有時先丟出、什麼都不登記；hooks 釋放或
     * test 結束（含 tickLimit 逾時）時一定恢復，只清自己的 token。只在 server thread 呼叫。
     */
    static Limit overridePrepareTimeoutLimit(TestContext context, M2CorridorGameTests.TestHooks hooks, int initial) {
        synchronized (LIMIT) {
            if (LIMIT[0] != null) throw new IllegalStateException("M9_TEST_HOOK_RESIDUE：準備逾時上限的覆寫已被持有（同一時間只能有一個持有者）");
        }
        var limit = new Limit();
        hooks.add(limit::restore);
        M5GameTestSupport.gameTestState(context).addListener(new TestListener() {
            @Override public void onStarted(GameTestState test) { }
            @Override public void onPassed(GameTestState test, TestRunContext run) { release(test); }
            @Override public void onFailed(GameTestState test, TestRunContext run) { release(test); }
            @Override public void onRetry(GameTestState lastState, GameTestState nextState, TestRunContext run) { }

            private void release(GameTestState test) {
                if (limit.restore()) LOGGER.warn("M9_TEST_HOOK_RESIDUE test={} hook=準備逾時上限的覆寫 failed={}：test 結束時仍覆寫著（hooks 沒有釋放，例如 tickLimit 逾時），"
                        + "已由 TestListener 恢復", test, test.isFailed());
            }
        });
        synchronized (LIMIT) {
            if (LIMIT[0] != null) throw new IllegalStateException("M9_TEST_HOOK_RESIDUE：準備逾時上限的覆寫已被持有（同一時間只能有一個持有者）");
            LIMIT[0] = limit;
            LIMIT[1] = initial;
        }
        return limit;
    }

    /** {@code PrepareTimeoutLimitMixin} 呼叫：覆寫中的上限；沒有覆寫時 −1（照 production 的常數）。 */
    public static int prepareTimeoutLimit() {
        synchronized (LIMIT) { return LIMIT[0] == null ? -1 : (Integer) LIMIT[1]; }
    }

    /** 準備逾時上限覆寫的持有者（{@link #overridePrepareTimeoutLimit}）。 */
    static final class Limit {
        /** 改成 {@code ticks}（必須 ≥ 1）；已恢復時丟出。 */
        void set(int ticks) {
            if (ticks < 1) throw new IllegalArgumentException("上限至少 1 tick：" + ticks);
            synchronized (LIMIT) {
                if (LIMIT[0] != this) throw new IllegalStateException("準備逾時上限的覆寫已恢復，不能再改");
                LIMIT[1] = ticks;
            }
        }

        /** 恢復 production 的常數；回傳這次是否真的恢復（已恢復時 false）。 */
        boolean restore() {
            synchronized (LIMIT) {
                if (LIMIT[0] != this) return false;
                LIMIT[0] = null;
                LIMIT[1] = null;
                return true;
            }
        }
    }

    /** T10 同 tick 先後的接點：排定在某個 server tick、塌縮流程的 tick 結束之後執行的動作。 */
    private static final java.util.List<AfterCollapseTick> AFTER = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * 同 tick 先後（plan [P-4]、[P-14]，T10）：{@code CollapseTickEndHookMixin} 在 {@code CollapseService.tick()} 結束時呼叫 {@link #collapseTickEnded}；server tick 恰為
     * {@code serverTick} 時執行 {@code action} 一次。{@code action} 丟出的例外不往 production 丟（mixin 在塌縮流程的 try 之外），記在回傳的物件，由測試在下一個 callback
     * 以 {@link AfterCollapseTick#rethrow} 交給 GameTest。hooks 釋放或 test 結束時移除。
     */
    static AfterCollapseTick afterCollapseTick(TestContext context, M2CorridorGameTests.TestHooks hooks, net.minecraft.server.MinecraftServer server, int serverTick,
            Runnable action) {
        var entry = new AfterCollapseTick(server, serverTick, action);
        hooks.add(() -> AFTER.remove(entry));
        M5GameTestSupport.gameTestState(context).addListener(new TestListener() {
            @Override public void onStarted(GameTestState test) { }
            @Override public void onPassed(GameTestState test, TestRunContext run) { AFTER.remove(entry); }
            @Override public void onFailed(GameTestState test, TestRunContext run) { AFTER.remove(entry); }
            @Override public void onRetry(GameTestState lastState, GameTestState nextState, TestRunContext run) { }
        });
        AFTER.add(entry);
        return entry;
    }

    /** {@code CollapseTickEndHookMixin} 呼叫：塌縮流程這個 tick 的推進已結束。 */
    public static void collapseTickEnded() {
        for (var entry : AFTER) {
            if (entry.server.getTicks() != entry.serverTick) continue;
            AFTER.remove(entry);
            try { entry.action.run(); entry.ran = true; }
            catch (RuntimeException | AssertionError failure) { entry.failure = failure; entry.ran = true; }
        }
    }

    /** 排定在塌縮流程 tick 結束之後的動作（{@link #afterCollapseTick}）。 */
    static final class AfterCollapseTick {
        private final net.minecraft.server.MinecraftServer server;
        private final int serverTick;
        private final Runnable action;
        private volatile boolean ran;
        private volatile Throwable failure;

        private AfterCollapseTick(net.minecraft.server.MinecraftServer server, int serverTick, Runnable action) {
            this.server = server; this.serverTick = serverTick; this.action = action;
        }

        /** 已執行（含丟出例外）。 */
        boolean ran() { return ran; }

        /** 執行時丟出的例外原樣交給 GameTest（GameTestException 照原樣，其他包成 GameTestException）；沒有執行時以 {@code M9_T10_FIXTURE} 失敗。 */
        void rethrow(String label) {
            if (!ran) throw new net.minecraft.test.GameTestException("M9_T10_FIXTURE（" + label + "）：塌縮流程 tick " + serverTick + " 結束之後的動作沒有執行");
            if (failure instanceof net.minecraft.test.GameTestException test) throw test;
            if (failure != null) throw new net.minecraft.test.GameTestException("（" + label + "）塌縮流程 tick 結束之後的動作丟出：" + failure);
        }
    }

    /** T11 的一般門列逾時結案的 latch 拒絕注入（{@link #rejectTimeoutLatch}）；沒有裝時為 null。 */
    private static final java.util.concurrent.atomic.AtomicReference<LatchReject> LATCH_REJECT = new java.util.concurrent.atomic.AtomicReference<>();

    /**
     * 一般門列逾時結案的 latch 拒絕注入（T11，spec V06 (1)）：{@code HomeCloseLatchRejectMixin} 在 {@code SessionRecoveryState.latchHomeClose} 的 HEAD 讀 {@link #timeoutLatchRejected}。
     * 裝著時，{@code sid} 的每一次 {@code PREPARE_TIMEOUT} latch 都記下嘗試的 server tick；前 {@code failures} 次回 REJECTED（寫入之前被拒）。恢復規則比照 {@link #hold}：已被持有時先丟出、
     * 什麼都不登記；hooks 釋放或 test 結束（含 tickLimit 逾時）時一定移除，只清自己的持有者。只在 server thread 呼叫。
     */
    static LatchReject rejectTimeoutLatch(TestContext context, M2CorridorGameTests.TestHooks hooks, net.minecraft.server.MinecraftServer server, java.util.UUID sid, int failures) {
        if (LATCH_REJECT.get() != null) throw new IllegalStateException("M9_TEST_HOOK_RESIDUE：一般門列逾時結案的 latch 拒絕注入已被持有（同一時間只能有一個持有者）");
        var reject = new LatchReject(server, sid, failures);
        hooks.add(() -> LATCH_REJECT.compareAndSet(reject, null));
        M5GameTestSupport.gameTestState(context).addListener(new TestListener() {
            @Override public void onStarted(GameTestState test) { }
            @Override public void onPassed(GameTestState test, TestRunContext run) { release(test); }
            @Override public void onFailed(GameTestState test, TestRunContext run) { release(test); }
            @Override public void onRetry(GameTestState lastState, GameTestState nextState, TestRunContext run) { }

            private void release(GameTestState test) {
                if (LATCH_REJECT.compareAndSet(reject, null)) LOGGER.warn("M9_TEST_HOOK_RESIDUE test={} hook=一般門列逾時結案的 latch 拒絕注入 failed={}：test 結束時仍裝著（hooks 沒有釋放，"
                        + "例如 tickLimit 逾時），已由 TestListener 移除", test, test.isFailed());
            }
        });
        if (!LATCH_REJECT.compareAndSet(null, reject)) throw new IllegalStateException("M9_TEST_HOOK_RESIDUE：一般門列逾時結案的 latch 拒絕注入已被持有（同一時間只能有一個持有者）");
        return reject;
    }

    /** {@code HomeCloseLatchRejectMixin} 呼叫：這次 latch 要被拒時回拒絕的原因，否則 null。只看 {@code PREPARE_TIMEOUT} 的結案、裝著時指定的 SID 與 server。 */
    public static RuntimeException timeoutLatchRejected(dev.quantumchamber.persistence.HomeSessionRecord next, net.minecraft.server.MinecraftServer owner) {
        var reject = LATCH_REJECT.get();
        if (reject == null || next == null || owner != reject.server || !reject.sid.equals(next.sessionUuid())
                || !(next.home().closeIntent() instanceof dev.quantumchamber.persistence.HomeSessionRecord.Close close)
                || close.reason() != dev.quantumchamber.persistence.HomeSessionRecord.CloseReason.PREPARE_TIMEOUT) return null;
        reject.attempts.add(owner.getTicks());
        if (reject.remaining <= 0) return null;
        reject.remaining--;
        return new IllegalStateException("M9 T11 GameTest 受控：一般門列逾時結案的 latch 在寫入之前被拒");
    }

    /** 一般門列逾時結案的 latch 拒絕注入的持有者（{@link #rejectTimeoutLatch}）。 */
    static final class LatchReject {
        private final net.minecraft.server.MinecraftServer server;
        private final java.util.UUID sid;
        private final java.util.List<Integer> attempts = new java.util.concurrent.CopyOnWriteArrayList<>();
        private volatile int remaining;

        private LatchReject(net.minecraft.server.MinecraftServer server, java.util.UUID sid, int failures) {
            this.server = server; this.sid = sid; this.remaining = failures;
        }

        /** 每一次 {@code PREPARE_TIMEOUT} latch 的 server tick（被拒與成立的都算）。 */
        java.util.List<Integer> attempts() { return java.util.List.copyOf(attempts); }
    }

    /**
     * 開一個 T8 開關，順序比照 {@link #pauseProjectionAppearance}：已被持有時先丟 IllegalStateException、什麼都不登記；先在 hooks 登記恢復，再在這個 test 的
     * {@code GameTestState} 登記 TestListener（test 結束時仍開著就恢復並記一行 {@code M9_TEST_HOOK_RESIDUE} WARN），最後才開。恢復只清自己的 token。
     */
    private static Runnable hold(TestContext context, M2CorridorGameTests.TestHooks hooks, String name) {
        if (SWITCHES.containsKey(name)) throw new IllegalStateException("M9_TEST_HOOK_RESIDUE：" + name + " 已被持有（同一時間只能有一個持有者）");
        var token = new Object();
        hooks.add(() -> SWITCHES.remove(name, token));
        M5GameTestSupport.gameTestState(context).addListener(new TestListener() {
            @Override public void onStarted(GameTestState test) { }
            @Override public void onPassed(GameTestState test, TestRunContext run) { release(test); }
            @Override public void onFailed(GameTestState test, TestRunContext run) { release(test); }
            @Override public void onRetry(GameTestState lastState, GameTestState nextState, TestRunContext run) { }

            private void release(GameTestState test) {
                if (SWITCHES.remove(name, token)) LOGGER.warn("M9_TEST_HOOK_RESIDUE test={} hook={} failed={}：test 結束時仍開著（hooks 沒有釋放，例如 tickLimit 逾時），已由 TestListener 恢復",
                        test, name, test.isFailed());
            }
        });
        if (SWITCHES.putIfAbsent(name, token) != null) throw new IllegalStateException("M9_TEST_HOOK_RESIDUE：" + name + " 已被持有（同一時間只能有一個持有者）");
        return () -> SWITCHES.remove(name, token);
    }
}
