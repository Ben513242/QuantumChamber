package dev.quantumchamber.gametest;

import com.mojang.authlib.GameProfile;
import dev.quantumchamber.chamber.TripSounds;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.chamber.AdaptiveAlloyBlock;
import dev.quantumchamber.chamber.ChamberCollapsePort;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.ChamberState;
import dev.quantumchamber.chamber.MembraneState;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.collapse.CollapseService;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.collapse.SealedReason;
import dev.quantumchamber.corridor.CorridorGeometry;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.gametest.mixin.MinecraftServerAutosaveTestAccessor;
import dev.quantumchamber.gametest.mixin.TestContextStateTestAccessor;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.persistence.SessionSemantics;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.packet.s2c.play.ClearTitleS2CPacket;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.network.packet.s2c.play.OverlayMessageS2CPacket;
import net.minecraft.network.packet.s2c.play.PlaySoundS2CPacket;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTestState;
import net.minecraft.test.TestContext;
import net.minecraft.test.TestListener;
import net.minecraft.test.TestRunContext;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.apache.logging.log4j.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M5 GameTest 的共用支援（F4a-0）：default run 的 {@code M5CollapseGameTests}、M5 run 的 {@code M5UniverseGameTests} 等四個 class（F6-3c-2 起），以及
 * {@code M4CandidateDoorGameTests} 中 M5 期間加入的 test 共用。用法見 {@code scripts/verification/README.md}「新增 M5 GameTest」。
 * <ul>
 * <li>排程：{@link #at}、{@link #whenTicks}（以 server tick 計的有界等待；失敗路徑先釋放 hooks）。</li>
 * <li>journal flush 探針：{@link #installFlushProbe}（裝在 {@link M5TestHooks}；被占用時丟出、不覆蓋；hooks 釋放或 test 結束時移除，
 *     見 {@link #installHook}）與計數探針 {@link FlushFault}。F4a 的故障注入：{@link #installMaterializeFault}、{@link #installCheckedReadFault}。</li>
 * <li>原生 autosave 的窗口與 journal 寫出稽核：{@link #afterAutosaveClear}、{@link AutosaveWindow#journalWrites}。</li>
 * <li>塌縮 fixture：{@link #collapseFixture}、{@link #cleanupFixtures}；真原艙＋DORMANT 收據＋玩家在艙外：{@link DormantOrigin}；
 *     Nether 的真原艙＋真玩家：{@link NetherChamber}；選中 EXISTING 的收據：{@link #existingReceipt}（F4a）。</li>
 * <li>玩家收到的 actionbar 訊息：{@link #overlayKeys}（F4a）；同一次讀取的 actionbar 與 title：{@link #hud}、{@link #arrivalTitle}（F5-3）。</li>
 * <li>候選門：{@link CandidateDoor}、{@link #candidateDoor}、{@link #sourceDoor}。</li>
 * <li>log：{@link #captureLogs}（建立 capture 並登記關閉）、{@link #noWarnOrError}（這個 sid 沒有 WARN／ERROR）、
 *     {@link #collapseFlowNeverWarned}（依 marker）。</li>
 * </ul>
 * 這裡的程式不得丟出例外到 {@code END_SERVER_TICK}：探針只在 journal flush 的開頭丟出受控的例外（那次寫出因此失敗）。
 */
final class M5GameTestSupport {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber-testmod");

    private M5GameTestSupport() {}

    // ---- 排程 ----

    /** 在 {@code tick} 執行；例外或斷言失敗時先釋放 hooks（可為 null）。 */
    static void at(TestContext context, long tick, M2CorridorGameTests.TestHooks hooks, Runnable action) {
        context.runAtTick(tick, () -> {
            try { action.run(); }
            catch (RuntimeException | Error failure) { if (hooks != null) hooks.releaseAfter(failure); throw failure; }
        });
    }

    /**
     * 以 server tick 計的有界等待：GameTest server 不以 20 TPS 節流，wall-clock 期限可能晚於 tickLimit 才到，診斷訊息會被通用逾時蓋掉。
     * 從 {@code tick} 起每個 tick 檢查一次 {@code condition}，成立時以那個 tick 呼叫 {@code ready}；到 {@code tick+ticks} 仍不成立就附
     * {@code diagnostics} 失敗。逾時、斷言失敗或例外時先釋放 hooks（可為 null）。
     */
    static void whenTicks(TestContext context, int tick, int ticks, BooleanSupplier condition, IntConsumer ready,
            Supplier<String> diagnostics, M2CorridorGameTests.TestHooks hooks) {
        whenTicksUntil(context, tick, tick + ticks, condition, ready, diagnostics, hooks);
    }

    private static void whenTicksUntil(TestContext context, int tick, int last, BooleanSupplier condition, IntConsumer ready,
            Supplier<String> diagnostics, M2CorridorGameTests.TestHooks hooks) {
        context.runAtTick(tick, () -> {
            try {
                if (condition.getAsBoolean()) ready.accept(tick);
                else {
                    context.assertTrue(tick < last, "有界等待逾時（至 tick " + last + "）：" + diagnostics.get());
                    whenTicksUntil(context, tick + 1, last, condition, ready, diagnostics, hooks);
                }
            } catch (RuntimeException | Error failure) {
                if (hooks != null) hooks.releaseAfter(failure);
                throw failure;
            }
        });
    }

    // ---- journal flush 探針與寫出稽核（mixin 讀取的靜態 hook） ----

    /** 把 {@code probe} 裝成 journal flush 探針（{@link M5TestHooks#beforeJournalFlush}）；安裝、占用與移除的規則見 {@link #installHook}。 */
    static <T extends Consumer<SessionRecoveryState>> T installFlushProbe(TestContext context, T probe, M2CorridorGameTests.TestHooks hooks) {
        installHook(context, M5TestHooks.FLUSH_PROBE, probe, hooks);
        return probe;
    }

    /** 開始稽核 journal 寫出（{@link M5TestHooks#beforeJournalWrite}、{@link M5TestHooks.JournalWriteAudit}）；規則見 {@link #installHook}。 */
    static M5TestHooks.JournalWriteAudit installJournalAudit(TestContext context, M2CorridorGameTests.TestHooks hooks) {
        var audit = new M5TestHooks.JournalWriteAudit(context.getWorld().getServer());
        installHook(context, M5TestHooks.JOURNAL_AUDIT, audit, hooks);
        return audit;
    }

    /** F4a：這個 UniverseId 的 OVERWORLD 每一次 backend 物化都注入失敗（{@link M5TestHooks#MATERIALIZE_FAULT}）；安裝、占用與移除的規則見 {@link #installHook}。 */
    static M5TestHooks.MaterializeFault installMaterializeFault(TestContext context, dev.quantumchamber.universe.UniverseId universe,
            M2CorridorGameTests.TestHooks hooks) {
        var fault = new M5TestHooks.MaterializeFault(dev.quantumchamber.universe.UniverseKeys.world(universe, dev.quantumchamber.universe.DimensionRole.OVERWORLD));
        installHook(context, M5TestHooks.MATERIALIZE_FAULT, fault, hooks);
        return fault;
    }

    /**
     * F4a：checked NBT 檔的讀取失敗（{@link M5TestHooks#CHECKED_READ_FAULT}）：檔名為 {@code fileName}（例如 {@code UniverseAllocationLedger.FILE_NAME}）
     * 的讀取先放行 {@code skip} 次，之後 {@code failures} 次失敗；安裝、占用與移除的規則見 {@link #installHook}。
     */
    static M5TestHooks.CheckedReadFault installCheckedReadFault(TestContext context, String fileName, int skip, int failures,
            M2CorridorGameTests.TestHooks hooks) {
        var fault = new M5TestHooks.CheckedReadFault(fileName, skip, failures);
        installHook(context, M5TestHooks.CHECKED_READ_FAULT, fault, hooks);
        return fault;
    }

    /**
     * F4b-2：原生存檔 checkpoint 的探針（{@link M5TestHooks#CHUNK_CHECKPOINT_PROBE}）：{@code world} 的每一次 {@code ChunkSaveCheckpoint.save} 都記下（tick、相關
     * chunks、{@code observe} 在那一刻的觀察），前 {@code failFirst} 次在存檔之前受控失敗；安裝、占用與移除的規則見 {@link #installHook}。{@code observe} 在
     * production 的 {@code END_SERVER_TICK} 裡執行（server thread），可以讀權威、改世界；它丟出的例外只記下。
     */
    static M5TestHooks.ChunkCheckpointProbe installChunkCheckpointProbe(TestContext context, RegistryKey<World> world, int failFirst,
            IntFunction<String> observe, M2CorridorGameTests.TestHooks hooks) {
        var probe = new M5TestHooks.ChunkCheckpointProbe(world, failFirst, observe);
        installHook(context, M5TestHooks.CHUNK_CHECKPOINT_PROBE, probe, hooks);
        return probe;
    }

    /**
     * F4b-2：投影寫入失敗（{@link M5TestHooks#PROJECTION_WRITE_FAULT}）：{@code world} 以 {@code mode} 寫完的前 {@code failures} 次，結果換成 WRITE_FAILED；
     * 安裝、占用與移除的規則見 {@link #installHook}。
     */
    static M5TestHooks.ProjectionWriteFault installProjectionWriteFault(TestContext context, RegistryKey<World> world,
            ProjectionWriter.Mode mode, int failures, M2CorridorGameTests.TestHooks hooks) {
        var fault = new M5TestHooks.ProjectionWriteFault(world, mode, failures);
        installHook(context, M5TestHooks.PROJECTION_WRITE_FAULT, fault, hooks);
        return fault;
    }

    /**
     * 安裝 mixin 讀取的靜態 hook（F4a-0 fix round 1，quality Q1），依序：
     * <ol>
     * <li>在 hooks 登記移除：hooks 已釋放時在這裡就丟出，什麼都還沒裝，不會殘留；</li>
     * <li>在這個 test 的原版 {@code GameTestState} 登記 {@link TestListener}：test 結束時（通過、失敗，或 tickLimit 逾時——逾時時原版不執行任何
     *     callback，hooks 不會釋放）若仍裝著它，就移除並記一行 {@code M5_TEST_HOOK_RESIDUE} WARN；</li>
     * <li>安裝：位置已被占用（同一個 batch 的另一個 test 正在使用，或沒有被移除的殘留）時丟 IllegalStateException、不覆蓋，訊息列出持有者。</li>
     * </ol>
     * 移除只在位置仍是這個值時生效（{@link M5TestHooks.Slot#remove}），所以安裝失敗時登記的移除不會動到持有者的值。
     */
    static <T> void installHook(TestContext context, M5TestHooks.Slot<T> slot, T value, M2CorridorGameTests.TestHooks hooks) {
        Objects.requireNonNull(value, slot.name);
        var test = gameTestState(context);
        hooks.add(() -> slot.remove(value));
        test.addListener(new ReleaseOnCompletion<>(slot, value));
        slot.install(value, test);
    }

    /** {@link #installHook} 的 TestListener：test 結束時位置若仍是 {@code value} 就移除，並記一行 WARN。在原版的 test tick 裡執行，不丟出例外。 */
    private record ReleaseOnCompletion<T>(M5TestHooks.Slot<T> slot, T value) implements TestListener {
        @Override public void onStarted(GameTestState test) { }
        @Override public void onPassed(GameTestState test, TestRunContext context) { release(test); }
        @Override public void onFailed(GameTestState test, TestRunContext context) { release(test); }
        @Override public void onRetry(GameTestState lastState, GameTestState nextState, TestRunContext context) { }

        private void release(GameTestState test) {
            try {
                if (slot.remove(value)) LOGGER.warn("M5_TEST_HOOK_RESIDUE test={} hook={} failed={}：test 結束時仍裝著（hooks 沒有釋放，例如 tickLimit 逾時），"
                        + "已由 TestListener 移除", test, slot.name, test.isFailed());
            } catch (RuntimeException failure) {
                LOGGER.error("M5_TEST_HOOK_RESIDUE_FAILED test={} hook={}", test, slot.name, failure);
            }
        }
    }

    /**
     * 原版 {@code TestContext} 背後的 {@code GameTestState}（{@code TestContext.test}），經 testmod 的 accessor mixin {@code TestContextStateTestAccessor} 讀取（F6-0，F4a-0 quality
     * re-review Minor 3：原本這裡與 {@code M5UniverseGameTests.scheduledCount} 各以反射讀一次）。欄位改名時開服即失敗（accessor 套用不上），不是等到呼叫才丟出。
     */
    static GameTestState gameTestState(TestContext context) {
        return Objects.requireNonNull(((TestContextStateTestAccessor) context).quantumchamberTest$getTest(), "TestContext.test");
    }

    /**
     * 「記 tick、前 N 次失敗」的計數探針（F4a-0 合併 F3d 的 CommitFault、ReturnWriteFault 與 G-RFB、G-SEAL、G-TERM 的探針）。每次 journal flush
     * 的開頭對 journal 求 {@code matches}：成立就記下 server tick；武裝時前 {@code failFirst} 次以 {@code message} 丟出
     * IllegalStateException，那次寫出因此在 flush 開頭受控失敗。只在 server thread、journal flush 的開頭被呼叫。
     */
    static final class FlushFault implements Consumer<SessionRecoveryState> {
        private final MinecraftServer server;
        private final String message;
        private final int failFirst;
        private final Predicate<SessionRecoveryState> matches;
        private final List<Integer> ticks = new CopyOnWriteArrayList<>();
        private volatile int failures;
        private volatile boolean armed = true;

        FlushFault(MinecraftServer server, String message, int failFirst, Predicate<SessionRecoveryState> matches) {
            this.server = server; this.message = message; this.failFirst = failFirst; this.matches = matches;
        }

        @Override public void accept(SessionRecoveryState journal) {
            if (!matches.test(journal)) return;
            ticks.add(server.getTicks());
            if (armed && failures < failFirst) {
                failures++;
                throw new IllegalStateException(message);
            }
        }

        /** 每一次符合條件的寫出（含受控失敗的那幾次）所在的 server tick，依發生順序。 */
        List<Integer> ticks() { return List.copyOf(ticks); }
        /** 已受控失敗的次數。 */
        int failures() { return failures; }
        /** 第一次符合條件的 server tick；還沒有時為 −1。 */
        int first() { var all = ticks(); return all.isEmpty() ? -1 : all.getFirst(); }
        /** 受控失敗之後、照常寫出的那幾次。 */
        List<Integer> retries() { var all = ticks(); return List.copyOf(all.subList(Math.min(failures, all.size()), all.size())); }
        /** 之後不再受控失敗（仍記 tick）。 */
        void disarm() { armed = false; }
    }

    // ---- 原生 autosave 的窗口 ----

    /**
     * 原生 autosave 的排程（F3d fix round 3，spec re-review m-1）。Minecraft 1.21（Yarn 1.21+build.9）的 {@code MinecraftServer.tick}：
     * {@code ++ticks} → {@code tickWorlds}（GameTest 的 callback 在其中的 {@code TestManager.tick} 執行）→ {@code ticksUntilAutosave} 減一，
     * ≤0 時重設為 {@code getAutosaveInterval()}（20 TPS、沒有 sprint 時是 6000）並 {@code saveAll} → Fabric 的 {@code END_SERVER_TICK}
     * （recovery 的 RETRY_FLUSH、塌縮流程）。autosave 不經過 journal 的 flush 探針，會直接把尚未確認的 roll-forward 寫出確認，探針因此少記
     * 重試。callback 當下讀到倒數 c（≥1）時，下一次 autosave 發生在 server tick {@code getTicks()+c-1}：那個 tick 的 callback 之後、
     * END_SERVER_TICK 之前。
     */
    static int nextAutosaveTick(MinecraftServer server) {
        return server.getTicks() + ((MinecraftServerAutosaveTestAccessor) server).quantumchamberTest$getTicksUntilAutosave() - 1;
    }

    /**
     * 開始注入之前的等待：從 {@code tick} 起逐 tick 檢查，等到「從這個 tick 起連續 {@code window} 個 server tick 都不會有原生 autosave」
     * （下一次 autosave 在 {@code getTicks()+window} 或更晚），才在那個 tick 的 callback 開始稽核 journal 寫出（{@link #installJournalAudit}，
     * hooks 釋放或 test 結束時移除）並呼叫 {@code start}（test tick、窗口）。不成立時，倒數最晚再 {@code window} 個 tick 就觸發 autosave 並重設為一整個間隔，
     * 所以最多等 window＋1 個 tick；等不到代表 autosave 間隔被改過（{@code /tick rate}、{@code /tick sprint}），以失敗結束。窗口要涵蓋從開始注入
     * 到最後一次被探針計數的寫出。等待只降低誤判的機率；窗口內有沒有繞過探針的寫出，由 {@link AutosaveWindow#journalWrites} 判定與診斷。
     */
    static void afterAutosaveClear(TestContext context, int tick, String name, int window,
            BiConsumer<Integer, AutosaveWindow> start, M2CorridorGameTests.TestHooks hooks) {
        var server = context.getWorld().getServer();
        whenTicks(context, tick, window + 2, () -> nextAutosaveTick(server) - server.getTicks() >= window, ready -> {
            var audit = installJournalAudit(context, hooks);
            var clear = new AutosaveWindow(name, window, server.getTicks(), nextAutosaveTick(server), audit);
            LOGGER.info("M5_AUTOSAVE_CLEAR name={} start={} nextAutosave={} window={}", name, clear.start(), clear.autosaveAt(), window);
            start.accept(ready, clear);
        }, () -> "等不到 " + window + " 個 tick 內沒有原生 autosave 的窗口：tick=" + server.getTicks() + " nextAutosave=" + nextAutosaveTick(server), hooks);
    }

    /** {@link #afterAutosaveClear} 開始注入的 server tick、當時的下一次原生 autosave，以及從那時起的 journal 寫出稽核。 */
    record AutosaveWindow(String name, int window, int start, int autosaveAt, M5TestHooks.JournalWriteAudit audit) {
        /**
         * 窗口內每一次 journal 寫出都經過探針（F4a-0，F3d quality re-review m-1）：從開始注入到現在，正式檔的每一次實際寫出都經
         * {@code SessionRecoveryState.flush}（探針在 flush 開頭看得到），而且探針看到的每一次 flush（含受控失敗的那幾次）只帶 {@code own} 的
         * session 的變更。違反的事件逐則列在 {@link JournalWindow#problems}，並區分旁路的種類：原生 autosave、{@code server.save}（附呼叫端，例如
         * {@code ChunkSaveCheckpoint}）、停服存檔、其他寫出，以及其他 session 的 flush（例如前一個 batch 殘留的 session）。另記一行
         * {@code M5_JOURNAL_WINDOW}：被探針計數的 server tick、窗口內每一個事件，以及原生 autosave 的倒數是否移動過（{@code nativeAutosave}，
         * 即 F3d 的 {@code untouched} 為假；autosave 時 journal 沒有變更就不會寫出，所以只供診斷，不單獨判定）。
         */
        JournalWindow journalWrites(MinecraftServer server, List<Integer> counted, Collection<UUID> own) {
            int next = nextAutosaveTick(server);
            boolean nativeAutosave = next != autosaveAt;
            var verdict = audit.verdict(own);
            LOGGER.info("M5_JOURNAL_WINDOW name={} start={} now={} autosaveAt={} nextAutosave={} nativeAutosave={} counted={} own={} events={} problems={} status={}",
                    name, start, server.getTicks(), autosaveAt, next, nativeAutosave, counted, own, verdict.events(), verdict.problems(),
                    verdict.pass() ? "PASS" : "FAIL");
            return new JournalWindow(verdict.pass(), nativeAutosave, verdict.problems());
        }
    }

    /** {@link AutosaveWindow#journalWrites} 的結果：窗口內的寫出是否都經過探針、原生 autosave 的倒數是否移動過、違反的事件。 */
    record JournalWindow(boolean onlyProbed, boolean nativeAutosave, List<String> problems) { }

    // ---- 塌縮 fixture ----

    /** {@link #collapseFixture(MinecraftServer, ChamberOriginAuthority, Map, List, boolean, SessionState, boolean, long)}，時間取 overworld 的 game time。 */
    static SessionRecoveryRecord collapseFixture(MinecraftServer server, ChamberOriginAuthority origin, Map<UUID, Boolean> people,
            List<SessionRecoveryRecord.SpaceLease> leases, boolean newCandidate, SessionState phase, boolean suspend) {
        return collapseFixture(server, origin, people, leases, newCandidate, phase, suspend, server.getOverworld().getTime(), sid -> { });
    }

    /**
     * 同上（時間取 overworld 的 game time），另在任何寫入之前就把這份 fixture 的 session 加入 {@code owned}（F6-3c-1，H9 quality Minor 5）：之後任何一步失敗（例如 SEALED 的寫入沒有
     * 確認），已確認的中間狀態也由呼叫端的 {@link #cleanupFixtures} 收尾，不會以 COLLAPSING 留在共用 server 的 journal、之後被 RESOLVE 而連累後面的 test。
     * F6-3c-2（F6-3c-1 quality review「給 F6-3c-2」）：由 {@code collapseFixture} 的 overload 改名；原本與 {@code long time} 的 overload 都是 8 個參數、只差最後一個的型別。
     */
    static SessionRecoveryRecord collapseFixtureOwnedBy(MinecraftServer server, ChamberOriginAuthority origin, Map<UUID, Boolean> people,
            List<SessionRecoveryRecord.SpaceLease> leases, boolean newCandidate, SessionState phase, boolean suspend, Collection<UUID> owned) {
        return collapseFixture(server, origin, people, leases, newCandidate, phase, suspend, server.getOverworld().getTime(), owned::add);
    }

    /**
     * M5 fixture（F2a 裁定 (c)）：MEASURED 收據（選中 NEW 或 SOURCE）put＋flush 之後，只經 commitRestore（M→C、C→R）或 commitRollForward（C→S）
     * 進入指定狀態，最後確認 exact 落盤；全部在同一個 callback 內完成，塌縮流程看不到中間狀態。{@code suspend} 為真時先暫停這個 session 的
     * 塌縮流程（fixture 只用來驗證別的規則，決策 7）。SEALED 與 PASSAGE_READY 只能接在 UNIVERSE 目的地之後（{@code newCandidate} 為真）。
     */
    static SessionRecoveryRecord collapseFixture(MinecraftServer server, ChamberOriginAuthority origin, Map<UUID, Boolean> people,
            List<SessionRecoveryRecord.SpaceLease> leases, boolean newCandidate, SessionState phase, boolean suspend, long time) {
        return collapseFixture(server, origin, people, leases, newCandidate, phase, suspend, time, sid -> { });
    }

    /** {@link #collapseFixture(MinecraftServer, ChamberOriginAuthority, Map, List, boolean, SessionState, boolean, long)} 的本體：{@code owner} 在任何寫入之前收到 session（F6-3c-1）。 */
    private static SessionRecoveryRecord collapseFixture(MinecraftServer server, ChamberOriginAuthority origin, Map<UUID, Boolean> people,
            List<SessionRecoveryRecord.SpaceLease> leases, boolean newCandidate, SessionState phase, boolean suspend, long time, Consumer<UUID> owner) {
        var journal = SessionRecoveryState.get(server);
        var measured = M4CandidateTestAccess.measuredReceipt(server, origin, people, leases, newCandidate);
        owner.accept(measured.sessionUuid());
        if (suspend) M5TestHooks.suspendCollapse(measured.sessionUuid());
        journal.put(measured); fixtureFlush(journal, server, "M5 collapseFixture MEASURED");
        var record = M4CandidateTestAccess.collapsing(measured, time);
        requireCommitted(journal.commitRestore(server, measured, record), "MEASURED→COLLAPSING");
        if (phase == SessionState.PASSAGE_READY) {
            var ready = record.withCollapse(SessionState.PASSAGE_READY, record.collapse().withPassage(time));
            requireCommitted(journal.commitRestore(server, record, ready), "COLLAPSING→PASSAGE_READY"); record = ready;
        } else if (phase == SessionState.SEALED) {
            record = seal(server, record, SealedReason.PROJECTION_FAILED);
        }
        if (!record.equals(journal.flushedRecords().get(record.sessionUuid()))) throw new IllegalStateException("M5 fixture 未 exact 落盤：" + phase);
        return record;
    }

    /**
     * F4a：選中 EXISTING 候選的 candidate-aware MEASURED＋SELECTED 收據（比照 {@code M4CandidateTestAccess.measuredReceipt}，候選改為
     * {@code Existing(universe)}）。參與者的值是是否已返還，沒有 lease：全員已返還即 DORMANT。選中者是第一位參與者。只建立，不寫入。
     */
    static SessionRecoveryRecord existingReceipt(MinecraftServer server, ChamberOriginAuthority origin, Map<UUID, Boolean> people,
            dev.quantumchamber.universe.UniverseId universe) {
        var sid = UUID.randomUUID();
        var cohort = people.entrySet().stream().map(entry -> new SessionRecoveryRecord.Participant(entry.getKey(), Vec3d.ofCenter(origin.controllerPos()),
                Vec3d.ZERO, 0, 0, new net.minecraft.nbt.NbtCompound(), entry.getValue())).toList();
        var frozen = M4CandidateTestAccess.candidateAware(new SessionRecoveryRecord(sid, origin.chamberUuid(), origin, cohort,
                List.of(new SessionRecoveryRecord.SpaceLease(0, new net.minecraft.util.math.BlockBox(0, 0, 0, 6, 6, 6))), SessionState.ARMING, false,
                dev.quantumchamber.persistence.SessionSemantics.LATERAL_BUFF_MAINTAINED), server);
        var key = new DoorKey(sid, 1, DoorKey.DoorWallSide.NEGATIVE_LATERAL);
        var bytes = new byte[32];
        java.util.concurrent.ThreadLocalRandom.current().nextBytes(bytes);
        var id = new dev.quantumchamber.candidate.CandidateId(new dev.quantumchamber.candidate.CandidateBytes(bytes));
        return new SessionRecoveryRecord(sid, origin.chamberUuid(), origin, cohort, List.of(), SessionState.MEASURED, false, frozen.semantics(),
                frozen.candidateContext(), List.of(new dev.quantumchamber.candidate.CandidateLedgerEntry(key, new QuantumCandidate.Existing(id, universe))),
                Optional.of(new dev.quantumchamber.candidate.CandidateSelection.Selected(key, id, cohort.getFirst().playerUuid(), 0, 1)));
    }

    /**
     * H9 (b)：SEALED({@code reason}) 的 fixture（目的地 NEW；比照 {@link #collapseFixture} 的 SEALED，原因由呼叫端指定）：返還與清理都完成的 COLLAPSING 之後以 commitRollForward
     * 進入 SEALED；{@code TRANSFER_RECOVERY_REQUIRED} 經 PASSAGE_READY 寫入（RecoveryRequired 是第一位參與者，Crossed 是空的；收尾時無法移除，見 {@link #removeFixture}）。
     * 全部在同一個 callback 內完成（塌縮流程看不到中間狀態），最後確認 exact 落盤。F6-3c-1（H9 quality Minor 5）：{@code owned} 在任何寫入之前就加入這份 fixture 的 session
     * （同 {@link #collapseFixtureOwnedBy}；原本由呼叫端在 fixture 建好之後才加入，
     * SEALED 的寫入失敗時已確認的 COLLAPSING 不在 owned 裡）。
     */
    static SessionRecoveryRecord sealedFixture(MinecraftServer server, ChamberOriginAuthority origin, Map<UUID, Boolean> people, SealedReason reason,
            Collection<UUID> owned) {
        boolean transfer = reason == SealedReason.TRANSFER_RECOVERY_REQUIRED;
        var before = collapseFixtureOwnedBy(server, origin, people, List.of(), true, transfer ? SessionState.PASSAGE_READY : SessionState.COLLAPSING, false, owned);
        return seal(server, before, reason);
    }

    /**
     * fixture 的封存（F6-3c-1，H9 quality Minor 5：原本 {@link #collapseFixture} 的 SEALED 分支與 {@link #sealedFixture} 各寫一份）：{@code before}（COLLAPSING；
     * {@code TRANSFER_RECOVERY_REQUIRED} 時是 PASSAGE_READY）以 commitRollForward 進入 SEALED({@code reason})（{@code TRANSFER_RECOVERY_REQUIRED} 的 RecoveryRequired 是第一位參與者），
     * 確認 exact 落盤。
     */
    private static SessionRecoveryRecord seal(MinecraftServer server, SessionRecoveryRecord before, SealedReason reason) {
        var journal = SessionRecoveryState.get(server);
        var sealed = before.withCollapse(SessionState.SEALED, reason == SealedReason.TRANSFER_RECOVERY_REQUIRED
                ? before.collapse().transferRecoveryRequired(before.participants().getFirst().playerUuid()) : before.collapse().sealed(reason));
        requireCommitted(journal.commitRollForward(server, before, sealed), before.state() + "→SEALED(" + reason + ")");
        if (!sealed.equals(journal.flushedRecords().get(sealed.sessionUuid()))) throw new IllegalStateException("M5 fixture 未 exact 落盤：SEALED(" + reason + ")");
        return sealed;
    }

    private static void requireCommitted(SessionRecoveryState.CommitResult result, String edge) {
        if (!result.committed()) {
            var failure = new IllegalStateException("M5 fixture " + edge + " 未確認：" + result);
            logFixtureCommitFailure("M5 fixture " + edge, result);
            throw failure;
        }
    }

    // ---- fixture 的 checked 寫入失敗（T5 Step 0） ----

    /**
     * fixture 的 checked journal flush（T5 Step 0；使用者 2026-11-19 06:3x 所選選項說明「測試寫入失敗時要記下原因的修正，排進 T5 Step 0」）：寫入失敗時先記一則
     * 帶 cause 鏈的 ERROR（logger {@code quantumchamber-testmod}，開頭 {@code TESTMOD_FIXTURE_WRITE_FAILED}；stack 含每一層 cause，例如 Windows atomic move 的
     * {@code AccessDeniedException}），再原樣丟出同一個例外。不重試、不吞錯、不改任何斷言。GameTest XML 只記 message、這條路徑也不印 stack，
     * 沒有這則 ERROR 就無法判定 cause（T4B 完整回歸第一次 FAIL）。
     */
    static void fixtureFlush(SessionRecoveryState journal, MinecraftServer server, String fixture) {
        try { journal.flush(server); }
        catch (RuntimeException | Error failure) { logFixtureWriteFailure(fixture, failure); throw failure; }
    }

    /** 回傳 {@link SessionRecoveryState.CommitResult} 的 checked 寫入沒有 committed 時，記同一種 ERROR（附 result 的 failure 與 cause 鏈）；呼叫端照原樣失敗。 */
    static void logFixtureCommitFailure(String fixture, SessionRecoveryState.CommitResult result) {
        logFixtureWriteFailure(fixture + "（" + result.status() + "）", result.failure().orElse(null));
    }

    private static void logFixtureWriteFailure(String fixture, Throwable failure) {
        try {
            if (failure == null) LOGGER.error("TESTMOD_FIXTURE_WRITE_FAILED fixture={} cause=（沒有附 failure）", fixture);
            else LOGGER.error("TESTMOD_FIXTURE_WRITE_FAILED fixture={} cause={}", fixture, causeChain(failure), failure);
        } catch (RuntimeException logging) { if (failure != null && logging != failure) failure.addSuppressed(logging); }
    }

    /** {@code 類別: message <- 類別: message ...}，最多 16 層、遇到循環就停。 */
    static String causeChain(Throwable failure) {
        var line = new StringBuilder();
        var seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Throwable, Boolean>());
        for (Throwable cursor = failure; cursor != null && seen.add(cursor) && seen.size() <= 16; cursor = cursor.getCause()) {
            if (line.length() > 0) line.append(" <- ");
            line.append(cursor.getClass().getName()).append(": ").append(cursor.getMessage());
        }
        return line.toString();
    }

    /**
     * 收尾：{@code owned} 中還在 journal 的 fixture 依 {@link #removeFixture} 移除；不在 journal（current 與 flushed 都沒有）的，以正式 API 釋放
     * runtime 與來源 ticket（已由 production 終局的也再呼叫一次，冪等）。
     */
    static void cleanupFixtures(MinecraftServer server, Collection<UUID> owned) {
        var journal = SessionRecoveryState.get(server);
        for (var sid : List.copyOf(owned)) {
            var record = journal.flushedRecords().get(sid);
            if (record != null) removeFixture(server, record);
            if (!journal.flushedRecords().containsKey(sid) && !journal.records().containsKey(sid)) M4CandidateTestAccess.releaseAfterTerminal(server, sid);
        }
    }

    /** 收尾：flushed 中符合條件的 fixture 依 {@link #removeFixture} 移除，再以正式 API 釋放 runtime 與來源 ticket。 */
    static void cleanupFixtures(MinecraftServer server, Predicate<SessionRecoveryRecord> owned) {
        var journal = SessionRecoveryState.get(server);
        for (var record : List.copyOf(journal.flushedRecords().values())) if (owned.test(record)) {
            removeFixture(server, record);
            var sid = record.sessionUuid();
            if (!journal.flushedRecords().containsKey(sid) && !journal.records().containsKey(sid)) M4CandidateTestAccess.releaseAfterTerminal(server, sid);
        }
    }

    /**
     * 移除一份 fixture record：先移除沒有 lease 的 space（restoreSpace 為它建立的；有 lease 的 space 不處理），再依狀態移除——塌縮狀態走終局 API，
     * MEASURED（收據，或 collapseFixture 中途失敗留下的）以 testmod 反射移除，其他以一般 remove＋flush。只用於沒有走廊 lease 的 space。
     */
    private static void removeFixture(MinecraftServer server, SessionRecoveryRecord record) {
        var journal = SessionRecoveryState.get(server); var sid = record.sessionUuid();
        if (record.state() == SessionState.SEALED && record.collapse().sealedReason().filter(reason -> reason == SealedReason.TRANSFER_RECOVERY_REQUIRED).isPresent()) {
            // F5-1：SEALED(TRANSFER_RECOVERY_REQUIRED) 是永久的 recovery authority（spec §10.3、§11.2）：沒有任何 API 可以終局或重試它（SEALED→COLLAPSING 被 journal 拒絕），
            // 所以留在這個 run 的 journal。它的原參與者都已返還、不佔用任何人；原艙是這個 test 自己的，之後的 test 不會用到。
            LOGGER.info("M5 fixture 收尾：SEALED(TRANSFER_RECOVERY_REQUIRED) 是永久的 recovery authority，留在 journal、不移除：session={}", sid);
            return;
        }
        M4CandidateTestAccess.removeSpaceForTeardown(CorridorPageManager.forServer(server), sid);
        if (record.state().collapseState()) M4CandidateTestAccess.terminateCollapseFixture(server, sid);
        else if (record.state() == SessionState.MEASURED) M4CandidateTestAccess.removeMeasuredForTeardown(server, sid);
        else { journal.remove(sid); fixtureFlush(journal, server, "M5 removeFixture"); }
    }

    /** flushed 的狀態名稱；沒有 record 時為 ABSENT（診斷訊息用）。 */
    static String state(SessionRecoveryState journal, UUID sid) {
        var record = journal.flushedRecords().get(sid);
        return record == null ? "ABSENT" : record.state().name();
    }

    // ---- log ----

    /**
     * 開始擷取 {@code quantumchamber} logger 的 log（{@link LogCapture}），並在 hooks 登記關閉（F4a-0 fix round 1，quality Q5）。建立失敗（capture
     * 觀察不到 production logger）或 hooks 已釋放時，先關閉已建立的 capture、釋放 hooks，再丟出。
     */
    static LogCapture captureLogs(M2CorridorGameTests.TestHooks hooks) {
        LogCapture capture = null;
        try {
            capture = new LogCapture("quantumchamber");
            hooks.add(capture::close);
            return capture;
        } catch (RuntimeException | Error failure) {
            if (capture != null) {
                try { capture.close(); } catch (RuntimeException | Error cleanup) { failure.addSuppressed(cleanup); }
            }
            hooks.releaseAfter(failure);
            throw failure;
        }
    }

    /**
     * H9 (b)：開服 attach 當下就是永久原因 SEALED 的 session，塌縮流程每個 server instance 記一次的 ERROR 的字句片段（spec v5.10 §11.2；與進入 SEALED 時的「塌縮進入 SEALED」
     * 不同）。GameTest 與 M5 collapse probe（{@code trr-restart}）共用。
     */
    static final String STARTUP_SEALED_REMINDER = "開服時的提醒";

    /** capture 期間，訊息含這個 sid 的 WARN 與 ERROR 都沒有（不分 marker，塌縮流程以外的 log 也算）。 */
    static boolean noWarnOrError(LogCapture capture, UUID sid) {
        return capture.matching(Level.WARN, sid.toString()).isEmpty() && capture.matching(Level.ERROR, sid.toString()).isEmpty();
    }

    /**
     * capture 期間，這個 session 沒有任何塌縮流程（{@code CollapseService}）的 WARN 或 ERROR（F4a-0，F3d quality re-review m-2）。依 SLF4J marker
     * 篩選，不依訊息字串，所以新的 WARN 用什麼字句都會被看到：
     * <ul>
     * <li>帶 {@code CollapseService.LOG_MARKER}（含子 marker）、訊息含這個 sid 的 WARN／ERROR（能歸屬到 session 的都帶 {@code session=<UUID>}）；</li>
     * <li>任何帶 {@code CollapseService.TICK_LOG_MARKER} 的 WARN／ERROR：整個 tick 無法執行時的 WARN 不屬於任何 session，沒有 sid 可帶，
     *     所以以「整個 capture 期間沒有」涵蓋。</li>
     * </ul>
     * 判定之前先以 production 的子 marker 記一行 INFO 探針（{@code M5_COLLAPSE_MARKER_PROBE}），確認 capture 讀得到 marker 與父子關係；讀不到時
     * 丟出 IllegalStateException，不以空結果冒充「沒有 WARN」。
     */
    static boolean collapseFlowNeverWarned(LogCapture capture, UUID sid) {
        String flow = CollapseService.LOG_MARKER.getName(), tick = CollapseService.TICK_LOG_MARKER.getName();
        String probe = "M5_COLLAPSE_MARKER_PROBE " + UUID.randomUUID();
        LoggerFactory.getLogger("quantumchamber").info(CollapseService.TICK_LOG_MARKER, probe);
        if (capture.marked(Level.INFO, tick, probe).size() != 1 || capture.marked(Level.INFO, flow, probe).size() != 1)
            throw new IllegalStateException("log capture 讀不到塌縮流程的 marker（" + flow + "／" + tick + "）");
        for (var level : List.of(Level.WARN, Level.ERROR))
            if (!capture.marked(level, flow, sid.toString()).isEmpty() || !capture.marked(level, tick).isEmpty()) return false;
        return true;
    }

    /**
     * 真原艙（未供電、未註冊）＋一位在艙外的真玩家（G-DOR、G-TERM、G-RES 共用；之後各自寫入 DORMANT 收據）。{@link #open} 依序登記收尾：
     * 關閉玩家連線、斷電、移除 {@link #owned} 中的 fixture（{@link #cleanupFixtures}），再建置；之後開始的 {@link #capture} 也在 hooks 中關閉。
     * 已註冊的原艙比照其他原生 test 留在原地（只斷電）；不清除方塊，避免留下沒有 Controller 的 registry record。
     */
    static final class DormantOrigin {
        /** Controller 上方的紅石塊位置（test 結構的相對座標）。 */
        static final BlockPos POWER = ChamberGameTestBuilder.CONTROLLER.up();
        final TestContext context;
        final ServerWorld world;
        final MinecraftServer server;
        final ChamberFrame frame;
        final ConnectedGameTestPlayer connection;
        final LogCapture capture;
        /** 收尾時要移除的 session（{@link #own} 寫入的收據，或 test 自己加入的）。 */
        final List<UUID> owned;
        /**
         * 這座原艙的紅石塊位置（test 結構的相對座標；M10 P5，plan P-3）：{@link #open} 是 {@link #POWER}，{@link #openAdvanced} 是高階艙自己的
         * {@link ChamberGameTestBuilder#ADVANCED_POWER}（(7,10,4)，高階 Controller (7,9,4) 的正上方）。不能混用：7×7×7 的 {@link #POWER} (7,8,4) 在高階艙（錨點＋(0,2,0)）是
         * local (3,5,0) 的門格。
         */
        final BlockPos power;
        private final M2CorridorGameTests.TestHooks hooks;

        private DormantOrigin(TestContext context, ChamberFrame frame, ConnectedGameTestPlayer connection, LogCapture capture, List<UUID> owned,
                M2CorridorGameTests.TestHooks hooks) {
            this(context, frame, connection, capture, owned, hooks, POWER);
        }

        private DormantOrigin(TestContext context, ChamberFrame frame, ConnectedGameTestPlayer connection, LogCapture capture, List<UUID> owned,
                M2CorridorGameTests.TestHooks hooks, BlockPos power) {
            this.context = context; this.world = context.getWorld(); this.server = world.getServer(); this.frame = frame;
            this.connection = connection; this.capture = capture; this.owned = owned; this.hooks = hooks; this.power = power;
        }

        /** 建置朝北的原艙、連線一位玩家（不受重力）並移到艙外，再開始擷取 {@code quantumchamber} 的 log。失敗時先釋放 hooks。 */
        static DormantOrigin open(TestContext context, M2CorridorGameTests.TestHooks hooks) {
            var server = context.getWorld().getServer();
            var frame = new ChamberFrame(context.getAbsolutePos(ChamberGameTestBuilder.CONTROLLER), Direction.NORTH);
            var owned = new ArrayList<UUID>();
            ConnectedGameTestPlayer[] connection = {null};
            hooks.add(() -> { if (connection[0] != null) connection[0].close(); });
            hooks.add(() -> context.setBlockState(POWER, Blocks.AIR));
            hooks.add(() -> cleanupFixtures(server, owned));
            try {
                ChamberGameTestBuilder.buildForSession(context, false, Direction.NORTH, false);
                connection[0] = new ConnectedGameTestPlayer(context.getWorld());
                connection[0].player().setNoGravity(true);
                moveOutside(connection[0].player(), frame);
                return new DormantOrigin(context, frame, connection[0], captureLogs(hooks), owned, hooks);
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
        }

        /**
         * M10 P5（plan P-3）：同 {@link #open}，但原艙是朝北的高階艙（{@link ChamberGameTestBuilder#buildAdvancedForSession}，錨點是 7×7×7 的錨點＋(0,2,0)，外裝甲以
         * {@code armor} 蓋；AIR 就是只有本體、在同一個位置的 7×7×7）。供電位置是 {@link ChamberGameTestBuilder#ADVANCED_POWER}（Controller 上方 local (3,7,0)，在夾層），
         * 收尾時斷電的也是它。玩家移到門外 local (3.5, 1, −2.5)：在外框範圍外。
         */
        static DormantOrigin openAdvanced(TestContext context, M2CorridorGameTests.TestHooks hooks, BlockState armor) {
            var server = context.getWorld().getServer();
            var frame = new ChamberFrame(context.getAbsolutePos(ChamberGameTestBuilder.ADVANCED_CONTROLLER), Direction.NORTH);
            var owned = new ArrayList<UUID>();
            ConnectedGameTestPlayer[] connection = {null};
            hooks.add(() -> { if (connection[0] != null) connection[0].close(); });
            hooks.add(() -> context.setBlockState(ChamberGameTestBuilder.ADVANCED_POWER, Blocks.AIR));
            hooks.add(() -> cleanupFixtures(server, owned));
            try {
                ChamberGameTestBuilder.buildAdvancedForSession(context, false, Direction.NORTH, armor);
                connection[0] = new ConnectedGameTestPlayer(context.getWorld());
                connection[0].player().setNoGravity(true);
                moveOutside(connection[0].player(), frame);
                return new DormantOrigin(context, frame, connection[0], captureLogs(hooks), owned, hooks, ChamberGameTestBuilder.ADVANCED_POWER);
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
        }

        ServerPlayerEntity player() { return connection.player(); }

        /**
         * 以呼叫當下的 test tick（{@code context.getTick()}，記為 t0）為基準（F4a-0 fix round 1，quality Q2）：t0+2 供電（經 {@link #at}，例外時先釋放
         * hooks）；從 t0+3 起等原艙註冊並進入 IDLE（最多 40 tick），之後以那個 tick 與 Controller 的 chamber UUID 呼叫 {@code ready}。可以在 test
         * 方法本體（t0=0）或任何 callback 裡呼叫。供電的位置是這座原艙的 {@link #power}（M10 P5）。
         */
        void whenRegistered(BiConsumer<Integer, UUID> ready) {
            int start = Math.toIntExact(context.getTick());
            at(context, start + 2, hooks, () -> context.setBlockState(power, Blocks.REDSTONE_BLOCK));
            whenTicks(context, start + 3, 40, () -> registeredIdle(world, frame),
                    registered -> ready.accept(registered, controller(world, frame).chamberUuid()), () -> "原艙沒有註冊並進入 IDLE", hooks);
        }

        /** 這座原艙上的 MEASURED＋SELECTED 收據（只建立，不寫入）；參與者的值是是否已返還，沒有 lease。全員已返還即 DORMANT。 */
        SessionRecoveryRecord receipt(UUID chamber, Map<UUID, Boolean> people, boolean newCandidate) {
            return M4CandidateTestAccess.measuredReceipt(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()), people, List.of(), newCandidate);
        }

        /** 加入 {@link #owned}（收尾時移除），再 put＋flush；flush 失敗時記帶 cause 鏈的 ERROR 再原樣丟出（{@link #fixtureFlush}）。 */
        SessionRecoveryRecord own(SessionRecoveryRecord record) {
            var journal = SessionRecoveryState.get(server);
            owned.add(record.sessionUuid());
            journal.put(record); fixtureFlush(journal, server, "M5 DormantOrigin.own session=" + record.sessionUuid());
            return record;
        }
    }

    /**
     * Nether 的真原艙＋一位真玩家（G-NETHER、G-NLIVE 共用）：強制載入涵蓋的 chunk、以石頭圍住（隔開岩漿與地形）並蓋朝北的原艙，玩家移到艙內、
     * 不受重力、有 Buff。{@link #open} 依序登記收尾：解除強制載入、關閉玩家連線、斷電。已註冊的 Nether 原艙比照其他原生 test 留在原地（只斷電）；
     * 不清除方塊，避免留下沒有 Controller 的 registry record。
     */
    static final class NetherChamber {
        final ServerWorld nether;
        final ChamberFrame frame;
        final BlockPos power;
        final ConnectedGameTestPlayer connection;
        private final TestContext context;
        private final M2CorridorGameTests.TestHooks hooks;

        private NetherChamber(TestContext context, ServerWorld nether, ChamberFrame frame, ConnectedGameTestPlayer connection,
                M2CorridorGameTests.TestHooks hooks) {
            this.context = context; this.nether = nether; this.frame = frame; this.power = frame.controllerPos().up(); this.connection = connection;
            this.hooks = hooks;
        }

        /** 建置並連線（見類別說明）；之後的 {@link #whenEntered} 沿用這裡的 context 與 hooks。失敗時先釋放 hooks。 */
        static NetherChamber open(TestContext context, BlockPos controller, M2CorridorGameTests.TestHooks hooks) {
            var nether = context.getWorld().getServer().getWorld(World.NETHER);
            var frame = new ChamberFrame(controller, Direction.NORTH);
            var power = frame.controllerPos().up();
            var chunks = bunkerChunks(frame);
            ConnectedGameTestPlayer[] connection = {null};
            hooks.add(() -> chunks.forEach(chunk -> nether.setChunkForced(chunk.x, chunk.z, false)));
            hooks.add(() -> { if (connection[0] != null) connection[0].close(); });
            hooks.add(() -> nether.setBlockState(power, Blocks.AIR.getDefaultState()));
            try {
                chunks.forEach(chunk -> nether.setChunkForced(chunk.x, chunk.z, true));
                buildBunkerChamber(nether, frame);
                connection[0] = new ConnectedGameTestPlayer(context.getWorld());
                var player = connection[0].player();
                var inside = ChamberSpaceCoordinates.position(frame, 3.5, 1, 3.5);
                player.teleport(nether, inside.x, inside.y, inside.z, Set.of(), 0, 0);
                player.setNoGravity(true); player.setVelocity(Vec3d.ZERO);
                player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1_000_000));
                return new NetherChamber(context, nether, frame, connection[0], hooks);
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
        }

        ServerPlayerEntity player() { return connection.player(); }

        /** 這座艙（依 Controller 的 chamber UUID）在 journal 裡的 flushed record；尚未註冊或沒有 session 時為 null。 */
        SessionRecoveryRecord record(SessionRecoveryState journal) {
            if (!(nether.getBlockEntity(frame.controllerPos()) instanceof ChamberControllerBlockEntity controller) || controller.chamberUuid() == null) return null;
            return journal.flushedRecords().values().stream().filter(record -> record.chamberUuid().equals(controller.chamberUuid())).findFirst().orElse(null);
        }

        /**
         * 以呼叫當下的 test tick（{@code context.getTick()}，記為 t0）為基準（F4a-0 fix round 1，quality Q2）：t0+2 供電；從 t0+3 起等真入場、走廊
         * 發布 358 扇側門（最多 20000 tick），之後以那個 tick 呼叫 {@code ready}。context 與 hooks 沿用 {@link #open}；可以在 test 方法本體（t0=0）
         * 或任何 callback 裡呼叫。1.8.1 S2 起正式程式不讓 Nether 的原艙出發，這裡先略過那一項檢查（{@link M9TestHooks#departFromAnyDimension}），入場之後立刻恢復。
         */
        void whenEntered(IntConsumer ready) {
            var restore = M9TestHooks.departFromAnyDimension(context, hooks);
            var server = context.getWorld().getServer();
            var journal = SessionRecoveryState.get(server); var pages = CorridorPageManager.forServer(server);
            int start = Math.toIntExact(context.getTick());
            at(context, start + 2, hooks, () -> nether.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState()));
            whenTicks(context, start + 3, 20000, () -> {
                var record = record(journal);
                return record != null && record.state() == SessionState.SUPERPOSITION && pages.currentMappings(record.sessionUuid()).epoch() == 1
                        && pages.selectableDoors(record.sessionUuid()).size() == 358;
            }, tick -> { restore.run(); ready.accept(tick); }, () -> "Nether 原艙沒有入場：record=" + Optional.ofNullable(record(journal)).map(value -> value.state().name()).orElse("ABSENT"),
                    hooks);
        }

    }

    /** {@link NetherChamber} 與 {@link RemoteOrigin} 的 fixture 原艙所在的 chunk（含外圍石牆）。 */
    private static List<ChunkPos> bunkerChunks(ChamberFrame frame) {
        var a = ChamberSpaceCoordinates.block(frame, -3, -1, -5); var b = ChamberSpaceCoordinates.block(frame, 9, 9, 9);
        var chunks = new ArrayList<ChunkPos>();
        for (int x = Math.min(a.getX(), b.getX()) >> 4; x <= Math.max(a.getX(), b.getX()) >> 4; x++)
            for (int z = Math.min(a.getZ(), b.getZ()) >> 4; z <= Math.max(a.getZ(), b.getZ()) >> 4; z++) chunks.add(new ChunkPos(x, z));
        return chunks;
    }

    /**
     * {@link NetherChamber} 與 {@link RemoteOrigin} 的 fixture 原艙：以艙的區域座標，外圍（x −3..9、y −1..9、z −5..9 的邊界）一圈石頭、其餘清空，再照
     * {@link ChamberGameTestBuilder} 的配置蓋 7×7×7 的艙（外殼、關著的 25 格門、朝北的 Controller）。F4b-3 從 {@code NetherChamber} 搬出來共用，內容不變。M9 T5（spec 第 13 節的
     * 精確替換）：外殼以自適應合金蓋（原本是基岩；結構判定兩種都接受，語意不變）。
     */
    private static void buildBunkerChamber(ServerWorld world, ChamberFrame frame) {
        ChamberProtectionService.get().authorizedMutation(() -> {
            for (int x = -3; x <= 9; x++) for (int y = -1; y <= 9; y++) for (int z = -5; z <= 9; z++) {
                boolean boundary = x == -3 || x == 9 || y == -1 || y == 9 || z == -5 || z == 9;
                boolean chamber = x >= 0 && x <= 6 && y >= 0 && y <= 6 && z >= 0 && z <= 6;
                BlockState state;
                if (boundary) state = Blocks.STONE.getDefaultState();
                else if (!chamber) state = Blocks.AIR.getDefaultState();
                else if (z == 0 && x > 0 && x < 6 && y > 0 && y < 6) state = ModBlocks.QUANTUM_BULKHEAD.getDefaultState().with(QuantumBulkheadBlock.OPEN, false);
                else state = ChamberGeometry.isShellCell(x, y, z) ? ModBlocks.ADAPTIVE_ALLOY.getDefaultState() : Blocks.AIR.getDefaultState();
                world.setBlockState(ChamberSpaceCoordinates.block(frame, x, y, z), state, Block.NOTIFY_ALL);
            }
            world.setBlockState(frame.controllerPos(), ModBlocks.CHAMBER_CONTROLLER.getDefaultState()
                    .with(ChamberControllerBlock.FACING, frame.outwardFacing()), Block.NOTIFY_ALL);
        });
    }

    /**
     * F4b-3：overworld 遠處的真原艙（不在 test 結構裡；只有它自己強制載入，所以可以讓它的 chunk 真的卸載再載入），比照 {@link NetherChamber} 的建置：強制載入涵蓋的
     * chunk、以石頭圍住並蓋朝北的原艙（門關著）。沒有玩家。{@link #open} 依序登記收尾：解除強制載入、斷電。已註冊的原艙比照其他原生 test 留在原地（只斷電）。
     * <ul>
     * <li>{@link #whenRegistered}：同 {@link DormantOrigin#whenRegistered}（t0+2 供電、等註冊並進入 IDLE），交出 tick 與 chamber UUID。</li>
     * <li>{@link #unload}／{@link #reload}：解除／恢復強制載入。附近沒有玩家、塌縮流程也沒有來源 ticket（SEALED 已釋放）時，解除之後 chunk 不再是 FULL
     *     （{@link #unloaded}）；恢復之後重新載入到 FULL（{@link #loaded}）。兩者都要以有界等待確認。</li>
     * </ul>
     */
    static final class RemoteOrigin {
        final ServerWorld world;
        final ChamberFrame frame;
        final BlockPos power;
        final List<ChunkPos> chunks;
        private final TestContext context;
        private final M2CorridorGameTests.TestHooks hooks;

        private RemoteOrigin(TestContext context, ChamberFrame frame, List<ChunkPos> chunks, M2CorridorGameTests.TestHooks hooks) {
            this.context = context; this.world = context.getWorld(); this.frame = frame; this.power = frame.controllerPos().up(); this.chunks = chunks;
            this.hooks = hooks;
        }

        /** 在 test 的世界（overworld）以 {@code controller} 為 Controller 位置建置；失敗時先釋放 hooks。 */
        static RemoteOrigin open(TestContext context, BlockPos controller, M2CorridorGameTests.TestHooks hooks) {
            var world = context.getWorld();
            var frame = new ChamberFrame(controller, Direction.NORTH);
            var chunks = bunkerChunks(frame);
            hooks.add(() -> chunks.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false)));
            hooks.add(() -> world.setBlockState(frame.controllerPos().up(), Blocks.AIR.getDefaultState()));
            try {
                chunks.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, true));
                buildBunkerChamber(world, frame);
                return new RemoteOrigin(context, frame, chunks, hooks);
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
        }

        /** 同 {@link DormantOrigin#whenRegistered}：以呼叫當下的 test tick（t0）為基準，t0+2 供電，從 t0+3 起等註冊並進入 IDLE（最多 40 tick）。 */
        void whenRegistered(BiConsumer<Integer, UUID> ready) {
            int start = Math.toIntExact(context.getTick());
            at(context, start + 2, hooks, () -> world.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState()));
            whenTicks(context, start + 3, 40, () -> registeredIdle(world, frame),
                    registered -> ready.accept(registered, controller(world, frame).chamberUuid()), () -> "遠處的原艙沒有註冊並進入 IDLE", hooks);
        }

        /** 這座艙的原艙權威（overworld、朝北）。 */
        ChamberOriginAuthority authority(UUID chamber) { return M4CandidateTestAccess.origin(chamber, frame.controllerPos()); }

        /** 涵蓋的 chunk 都是 FULL（只查詢、不載入）。 */
        boolean loaded() { return chunks.stream().allMatch(chunk -> world.getChunkManager().getWorldChunk(chunk.x, chunk.z) != null); }

        /** 涵蓋的 chunk 都不是 FULL（只查詢、不載入）。 */
        boolean unloaded() { return chunks.stream().allMatch(chunk -> world.getChunkManager().getWorldChunk(chunk.x, chunk.z) == null); }

        /** 涵蓋的 chunk 的 entity storage 都已載入（F4b-3 fix round 1；重新載入之後 entity 是非同步載入的，比 FULL 晚）。 */
        boolean entitiesLoaded() { return chunks.stream().allMatch(chunk -> world.isChunkLoaded(chunk.toLong())); }

        void unload() { chunks.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false)); }

        void reload() { chunks.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, true)); }
    }

    // ---- 原艙門（F4b-3） ----

    /**
     * F4b-3：journal put 的拒絕（{@link M5TestHooks#JOURNAL_PUT_FAULT}）：{@code session} 寫成 {@code state} 的前 {@code failures} 次 put 被拒（checked 提交回 REJECTED）；
     * 每一次拒絕的 server tick 在 {@code ticks()}（F6-0）。安裝、占用與移除的規則見 {@link #installHook}。
     */
    static M5TestHooks.JournalPutFault installJournalPutFault(TestContext context, UUID session, SessionState state, int failures,
            M2CorridorGameTests.TestHooks hooks) {
        var fault = new M5TestHooks.JournalPutFault(context.getWorld().getServer(), session, state, failures);
        installHook(context, M5TestHooks.JOURNAL_PUT_FAULT, fault, hooks);
        return fault;
    }

    /**
     * F4b-3：模擬重啟之後的第一次觀察（比照 {@code M4CandidateTestAccess.markStartup}）：把 session 標成開服 attach 當下就在 journal，並以反射清掉塌縮流程對它「來源艙已載入」
     * 的觀察（{@code CollapseService.Track.doorLoaded} 與 {@code doorSeenLoaded}；本 mod 自己的欄位，不經 remap）。下一個 {@code END_SERVER_TICK} 的觀察就是「重啟之後第一次」，依 collapse view
     * 重新套用原艙門。只在 server thread 呼叫；真正跨 JVM 的重啟屬 F6。
     */
    @SuppressWarnings("unchecked")
    static void simulateDoorStartup(MinecraftServer server, UUID sid) {
        var service = collapseService(server);
        ((Set<UUID>) M4CandidateTestAccess.get(service, "startupSessions")).add(sid);
        var track = ((Map<UUID, ?>) M4CandidateTestAccess.get(service, "tracks")).get(sid);
        if (track == null) return;
        M4CandidateTestAccess.set(track, "doorLoaded", null);
        // F4b-3 fix round 1（Nit N-4）：重啟之後的 instance 還沒看過來源艙已載入。
        M4CandidateTestAccess.set(track, "doorSeenLoaded", false);
    }

    /**
     * H9 (a)：以反射把塌縮流程對這個 session 的 {@code CollapseService.Track.resolved} 設為真（本 mod 自己的欄位，不經 remap），之後的推導略過 RESOLVE、直接評估 PREPARE 的閘門。
     * default run 不得配置宇宙（plan 決策 6），而 NEW 的 RESOLVE 會配置；RESOLVE 不寫原艙門，所以略過它不改變門的觀察。呼叫端要讓閘門不成立（例如斷電）：PREPARE 需要已物化的
     * 目的世界。SEALED→COLLAPSING 的重試會把它重設為假，所以在重試之後呼叫。只在 server thread、塌縮流程已有這個 session 的簿記之後呼叫。
     */
    @SuppressWarnings("unchecked")
    static void skipResolve(MinecraftServer server, UUID sid) {
        var track = ((Map<UUID, ?>) M4CandidateTestAccess.get(collapseService(server), "tracks")).get(sid);
        if (track == null) throw new IllegalStateException("塌縮流程還沒有這個 session 的簿記：" + sid);
        M4CandidateTestAccess.set(track, "resolved", true);
    }

    /** 這個 server 的 {@code CollapseService}（反射；本 mod 自己的欄位，不經 remap）。 */
    @SuppressWarnings("unchecked")
    private static Object collapseService(MinecraftServer server) {
        var service = ((Map<MinecraftServer, ?>) M4CandidateTestAccess.get(CollapseService.class, "INSTANCES")).get(server);
        if (service == null) throw new IllegalStateException("沒有此 server 的 CollapseService");
        return service;
    }

    /** F4b-3 fix round 1：直接呼叫原艙門的攔截（{@link ChamberCollapsePort#doors()}；bulkhead 與 Controller 的 {@code onUse} 經過同一個 port），回傳它的處置。 */
    static ChamberCollapsePort.DoorUse useDoor(ServerWorld world, ChamberFrame frame, PlayerEntity player) {
        return ChamberCollapsePort.doors().use(world, frame, player);
    }

    /**
     * F4b-3 fix round 1（spec S-M2）：判斷身分時丟出例外的非參與者（不在世界裡，比照 {@code TestContext.createMockPlayer}）：{@code isSpectator()} 丟
     * {@link IllegalStateException}，用來造出攔截「判斷途中」的非預期例外（journal 健康）。
     */
    static PlayerEntity lookupFailingPlayer(ServerWorld world) {
        return new PlayerEntity(world, BlockPos.ORIGIN, 0, new GameProfile(UUID.randomUUID(), "qc-lookup-fault")) {
            @Override public boolean isSpectator() { throw new IllegalStateException("F4b-3 fix round 1 GameTest 受控：判斷玩家身分時丟出例外"); }
            @Override public boolean isCreative() { return false; }
        };
    }

    /**
     * F5-0（F4b-3 quality M-2，取代以反射把 {@code Track.backoff} 換成 null 的 {@code breakParticipantDoorUse}）：原艙門攔截的失敗注入（{@link M5TestHooks#DOOR_USE_FAULT}，
     * testmod {@code OriginDoorUseFaultMixin}）。安裝時就讓這個 session 的 PREPARE 期間參與者開關門的處置每次都在開頭丟出例外（持續性的處置失敗；{@code disarm()}／
     * {@code arm()}，{@code hits()}）；{@code armLookup()}／{@code disarmLookup()} 另讓 {@code frame} 這座艙的攔截在找出所屬 session 時丟出例外（spec m-1，
     * {@code lookupHits()}）。都在同一個 test 內切換。安裝、占用與移除的規則見 {@link #installHook}。
     */
    static M5TestHooks.DoorUseFault installDoorUseFault(TestContext context, UUID session, ChamberFrame frame, M2CorridorGameTests.TestHooks hooks) {
        var fault = new M5TestHooks.DoorUseFault(session, frame);
        installHook(context, M5TestHooks.DOOR_USE_FAULT, fault, hooks);
        return fault;
    }

    /**
     * F4b-3 fix round 1（quality Q-M1）：在 journal 放入一筆未 checked 的 authority，讓 {@code recoveryWritesSafe()} 為 false（等同 checked 提交 put→flush 之間的窗口，
     * 或 recovery tick 還沒收斂的殘留）：新的 ARMING session，candidate context 還沒經 flush 讀回確認；別的 chamber、別的玩家、不與其他 session 衝突的 slot。不 flush，
     * 也不交給塌縮流程（暫停）。回傳它的 session UUID；呼叫端在同一個 callback 內以 {@link #removeUncheckedAuthority} 移除（hooks 也登記移除）。
     */
    static UUID putUncheckedAuthority(MinecraftServer server, M2CorridorGameTests.TestHooks hooks) {
        var journal = SessionRecoveryState.get(server);
        var origin = M4CandidateTestAccess.origin(UUID.randomUUID(), new BlockPos(-30011, 100, -30011));
        var person = new SessionRecoveryRecord.Participant(UUID.randomUUID(), Vec3d.ofCenter(origin.controllerPos()), Vec3d.ZERO, 0, 0,
                new net.minecraft.nbt.NbtCompound(), false);
        var record = M4CandidateTestAccess.candidateAware(new SessionRecoveryRecord(UUID.randomUUID(), origin.chamberUuid(), origin, List.of(person),
                List.of(new SessionRecoveryRecord.SpaceLease(1_000_003, new net.minecraft.util.math.BlockBox(0, 0, 0, 6, 6, 6))), SessionState.ARMING, false,
                SessionSemantics.LATERAL_BUFF_MAINTAINED), server);
        var sid = record.sessionUuid();
        M5TestHooks.suspendCollapse(sid);
        hooks.add(() -> removeUncheckedAuthority(server, sid));
        journal.put(record);
        return sid;
    }

    /** {@link #putUncheckedAuthority} 放入的 session 從 current 移除（沒有 flush 過，所以 journal 回到放入之前的 authority）；已移除時不做事。 */
    static void removeUncheckedAuthority(MinecraftServer server, UUID sid) {
        var journal = SessionRecoveryState.get(server);
        if (journal.records().containsKey(sid)) journal.remove(sid);
    }

    /** 以授權寫入把 25 格門直接寫成 open＋membrane（例如模擬 crash 留下的量子膜；經 bulkhead 的守門 {@code withDoor}，不經門服務）。 */
    static void writeDoor(ServerWorld world, ChamberFrame frame, boolean open, MembraneState membrane) {
        ChamberProtectionService.get().authorizedMutation(() -> {
            for (var pos : door(frame)) world.setBlockState(pos, QuantumBulkheadBlock.withDoor(world.getBlockState(pos), open, membrane));
        });
    }

    /** 在門口（門格 local (3,1,0) 的中心、腳在那一格的底）放一座不受重力的盔甲座，在 hooks 登記移除，回傳它。 */
    static net.minecraft.entity.decoration.ArmorStandEntity doorwayEntity(ServerWorld world, ChamberFrame frame, M2CorridorGameTests.TestHooks hooks) {
        var stand = net.minecraft.entity.EntityType.ARMOR_STAND.create(world);
        if (stand == null) throw new IllegalStateException("建不出盔甲座");
        var cell = ChamberGeometry.localToWorld(frame, 3, 1, 0);
        stand.refreshPositionAndAngles(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5, 0, 0);
        stand.setNoGravity(true);
        hooks.add(stand::discard);
        if (!world.spawnEntity(stand)) throw new IllegalStateException("盔甲座沒有加入世界");
        return stand;
    }

    /**
     * F4b-3 fix round 1：移走門口（25 格門的外框，test 自己算）裡的所有 entity，回傳移走的數目。chunk 重新載入之後，門口的 entity 是從存檔重新載入的另一個物件，
     * 卸載前拿到的參照已經不在世界裡，所以以世界查詢移除。
     */
    static int discardDoorwayEntities(ServerWorld world, ChamberFrame frame) {
        var a = ChamberGeometry.localToWorld(frame, 1, 1, 0);
        var b = ChamberGeometry.localToWorld(frame, 5, 5, 0);
        var box = new net.minecraft.util.math.Box(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1);
        var found = world.getOtherEntities(null, box);
        found.forEach(net.minecraft.entity.Entity::discard);
        return found.size();
    }

    /** 25 格門都是朝向的 sealed 量子膜（{@code open=true}＋{@code sealed_<axis>}）。 */
    static boolean doorSealed(ServerWorld world, ChamberFrame frame) {
        return doorAll(world, frame, true, MembraneState.sealedFor(frame.outwardFacing()));
    }

    // ---- 通道（F5-1） ----

    /** 25 格門都是朝向的 passable 量子膜（{@code open=true}＋{@code passable_<axis>}；PASSAGE_READY 的門）。 */
    static boolean doorPassable(ServerWorld world, ChamberFrame frame) {
        return doorAll(world, frame, true, MembraneState.passableFor(frame.outwardFacing()));
    }

    /**
     * F5-1：通道的原生移動被拒（{@link M5TestHooks#NATIVE_MOVE_FAULT}，testmod {@code SessionTransferFaultMixin}）：{@code player} 往 {@code destination} 的原生移動前
     * {@code destinationFailures} 次被拒（玩家不動），往其他世界（回滾回來源）的前 {@code otherFailures} 次被拒。1／0 是 {@code FAILED_ROLLED_BACK}，1／1 是
     * {@code FAILED_RECOVERY_REQUIRED}。安裝、占用與移除的規則見 {@link #installHook}。
     */
    static M5TestHooks.NativeMoveFault installNativeMoveFault(TestContext context, UUID player, RegistryKey<World> destination, int destinationFailures,
            int otherFailures, M2CorridorGameTests.TestHooks hooks) {
        var fault = new M5TestHooks.NativeMoveFault(player, destination, destinationFailures, otherFailures);
        installHook(context, M5TestHooks.NATIVE_MOVE_FAULT, fault, hooks);
        return fault;
    }

    /**
     * F5-1：這個 session 準備完成之後不提交 PASSAGE_READY（{@link M5TestHooks#READY_HOLD}，testmod {@code CollapseReadyHoldMixin}），PREPARE 照常：給「準備完成之後仍在
     * PREPARE」的原艙門 test 用（F5-1 之前它們停在 READY stub），以及要控制通道起算時點的 test（例如等原生 autosave 的窗口開始才放行，{@link M5TestHooks.ReadyHold#release}）。
     * {@code hits()} 證明暫緩真的發生。安裝、占用與移除的規則見 {@link #installHook}。
     */
    static M5TestHooks.ReadyHold holdReady(TestContext context, UUID session, M2CorridorGameTests.TestHooks hooks) {
        var hold = new M5TestHooks.ReadyHold(session);
        installHook(context, M5TestHooks.READY_HOLD, hold, hooks);
        return hold;
    }

    /**
     * F5-1 fix round 1（spec review S-m1）：暫停這個 session 的塌縮流程推進（{@link M5TestHooks#STEP_PAUSE}，testmod {@code CollapseSuspendMixin} 經
     * {@link M5TestHooks#cancelStep} 讀它），{@code release()} 之後恢復；與不可撤銷的 {@link M5TestHooks#suspendCollapse} 不同。用來造出 production 中這個 session 的
     * 推進被略過的 tick（journal 有未 checked 的 authority、隔離中、整個 tick 無法執行）。{@code hits()} 證明暫停真的發生，只計 mixin 取消的推進；test 以
     * {@link M5TestHooks#collapseSuspended} 查詢時不計數（F5-2 Step 0，R-m2）。安裝、占用與移除的規則見 {@link #installHook}。
     */
    static M5TestHooks.StepPause installStepPause(TestContext context, UUID session, M2CorridorGameTests.TestHooks hooks) {
        var pause = new M5TestHooks.StepPause(session);
        installHook(context, M5TestHooks.STEP_PAUSE, pause, hooks);
        return pause;
    }

    /**
     * F5-2（F4a M-3）：進入 SEALED 的 Controller 探針（{@link M5TestHooks#SEAL_PROBE}，testmod {@code CollapseSealProbeMixin}）：這個 session 每一次
     * {@code CollapseService.sealCommitted} 的開頭與 RETURN 各記一次 {@code world} 裡 {@code controller} 的比較器與 {@code ChamberState}。用來鎖住「進入 SEALED 之後刷新
     * Controller」：SEALED 前後比較器的數值不同（例如通道開著的 15 → SEALED(TRANSFER_RECOVERY_REQUIRED) 的 11），而 RETURN 那一刻還沒有任何排程刷新。test 以
     * {@code hits()} 當 witness。安裝、占用與移除的規則見 {@link #installHook}。
     */
    static M5TestHooks.SealProbe installSealProbe(TestContext context, UUID session, ServerWorld world, BlockPos controller, M2CorridorGameTests.TestHooks hooks) {
        var probe = new M5TestHooks.SealProbe(session, world, controller);
        installHook(context, M5TestHooks.SEAL_PROBE, probe, hooks);
        return probe;
    }

    /**
     * F6-0（G-NLIVE 的根因）：原生存檔 checkpoint 的 entity storage 就緒保留（{@link M5TestHooks#ENTITY_STORAGE_HOLD}，testmod {@code ChunkSaveCheckpointEntityHoldMixin}）：裝著、
     * 還沒 {@code release()} 的期間，{@code world} 的 {@code chunks} 在 {@code ChunkSaveCheckpoint} 的就緒判斷裡回「entity storage 尚未載入」。test 以 {@code hits()} 當 witness。
     * 安裝、占用與移除的規則見 {@link #installHook}。
     */
    static M5TestHooks.EntityStorageHold holdEntityStorage(TestContext context, ServerWorld world, Set<ChunkPos> chunks, M2CorridorGameTests.TestHooks hooks) {
        var hold = new M5TestHooks.EntityStorageHold(world.getRegistryKey(), chunks);
        installHook(context, M5TestHooks.ENTITY_STORAGE_HOLD, hold, hooks);
        return hold;
    }

    /**
     * F6-0（F4b-3 spec S-M1）：隔離 session 的收斂失敗（{@link M5TestHooks#CONVERGE_FAULT}，testmod {@code QuarantineConvergeFaultMixin}）：裝著、還沒 {@code release()} 的期間，
     * {@code session} 的每一次收斂都失敗，它一直隔離著（test 自己以 {@code SessionRecoveryState.quarantine} 隔離它）。test 以 {@code hits()} 當 witness。安裝、占用與移除的規則見
     * {@link #installHook}；hooks 釋放（移除注入）之後，下一個 tick 的 recovery 就把仍隔離著的 session 收斂。
     */
    static M5TestHooks.ConvergeFault installConvergeFault(TestContext context, UUID session, M2CorridorGameTests.TestHooks hooks) {
        var fault = new M5TestHooks.ConvergeFault(session);
        installHook(context, M5TestHooks.CONVERGE_FAULT, fault, hooks);
        return fault;
    }

    /**
     * F5-1：把玩家放到來源艙的門口（腳在區域座標 ({@code x}, {@code y}, {@code z})，同一個世界），朝向 {@code yaw}、{@code pitch}，速度設為 {@code velocity}。z ≥ 0.5 是
     * 門板中線的內側，z &lt; 0.5 是外側；跨越是「上一個 tick 在內側、這個 tick 在外側」，而且腳在門口（x∈[1,6)、y∈[1,6)；spec §10.3）。
     */
    static void standInDoorway(ServerPlayerEntity player, ChamberFrame frame, double x, double y, double z, float yaw, float pitch, Vec3d velocity) {
        var position = ChamberSpaceCoordinates.position(frame, x, y, z);
        player.teleport(player.getServerWorld(), position.x, position.y, position.z, Set.of(), yaw, pitch);
        player.setVelocity(velocity);
    }

    // ---- 投影（F4b-1） ----

    /** {@link #forceProjectionChunks} 在投影的 7×7×7 外再水平外擴的格數：涵蓋紅石讀取（±3）、門的套用（±3）與 test 在投影外放的方塊。 */
    static final int PROJECTION_MARGIN = 8;

    /**
     * F4b-1：以強制載入（{@code setChunkForced}，entity ticking）讓 {@code frame} 的 7×7×7 與它水平外擴 {@value #PROJECTION_MARGIN} 格涵蓋的 chunk 都是
     * FULL，並在 server thread 上同步產生或載入它們（只有 test 可以這樣等待；production 的預載屬 F4b-2，不阻塞）。先在 hooks 登記解除強制載入，再載入。
     * 回傳這些 chunk。
     */
    static List<ChunkPos> forceProjectionChunks(ServerWorld world, ChamberFrame frame, M2CorridorGameTests.TestHooks hooks) {
        var bounds = ChamberGeometry.bounds(frame);
        var chunks = new ArrayList<ChunkPos>();
        for (int x = (bounds.getMinX() - PROJECTION_MARGIN) >> 4; x <= (bounds.getMaxX() + PROJECTION_MARGIN) >> 4; x++)
            for (int z = (bounds.getMinZ() - PROJECTION_MARGIN) >> 4; z <= (bounds.getMaxZ() + PROJECTION_MARGIN) >> 4; z++) chunks.add(new ChunkPos(x, z));
        hooks.add(() -> chunks.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false)));
        chunks.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, true));
        chunks.forEach(chunk -> world.getChunk(chunk.x, chunk.z));
        return chunks;
    }

    /**
     * F4b-1：{@code chunks} 都已 block ticking——在模擬距離內（方塊事件與 block entity 才會執行），而且 ticking future 已完成（排程刻與流體才會執行）。
     * 強制載入的 chunk 本身是同步載入的，但它開始 ticking 還要等鄰居非同步產生；GameTest server 不以 20 TPS 節流，固定等幾個 tick 不夠。
     */
    static boolean blockTicking(ServerWorld world, List<ChunkPos> chunks) {
        return chunks.stream().allMatch(chunk -> world.shouldTickBlocksInChunk(chunk.toLong()) && world.getChunkManager().isTickingFutureReady(chunk.toLong()));
    }

    /**
     * spec §9.2 的投影在區域座標 (x, y, z)（0..6）的目標方塊，由 test 依 spec 自己寫出（不讀 production 的 {@code ProjectionWriter}）：local (3,6,0) 是
     * {@code FACING}＝outwardFacing 的 Controller，門板 25 格是 {@code open=true}、{@code membrane=none} 的 bulkhead，其餘 shell 是外殼，interior 是 AIR。
     * M9 T4（spec 第 13 節的精確替換，V19）：門格另帶門板位置 {@code panel}＝{@link #expectedPanel}（test 自己由世界座標推得）。Controller 的燈號由供電協調維護、
     * 不是寫入的目標，比對只看方塊與 {@code FACING}（{@link #projectionMismatches}；spec [D-18]）。M9 T5（spec 第 13 節的精確替換，V26）：外殼格是合金；T6A（spec 文末
     * 修訂 R-13）：外殼格的目標是裝飾表（{@link #alloyTarget}，test 自己由 local 座標與 frame 的朝向推得）。
     */
    static BlockState projectionTarget(ChamberFrame frame, int x, int y, int z) {
        if (x == 3 && y == 6 && z == 0) return ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, frame.outwardFacing());
        if (z == 0 && x > 0 && x < 6 && y > 0 && y < 6) {
            return QuantumBulkheadBlock.withPanel(ModBlocks.QUANTUM_BULKHEAD.getDefaultState().with(QuantumBulkheadBlock.OPEN, true)
                    .with(QuantumBulkheadBlock.MEMBRANE, MembraneState.NONE), expectedPanel(frame, x, y));
        }
        return ChamberGeometry.isShellCell(x, y, z) ? alloyTarget(frame.outwardFacing(), x, y, z) : Blocks.AIR.getDefaultState();
    }

    /**
     * 投影的 7×7×7 中不符合 {@link #projectionTarget} 的格（{@code shellOnly} 時只看不變量 cell）；全部符合時為空。M9 T4（spec 第 13 節的精確替換、[D-18]）：Controller 格只比
     * 方塊與 {@code FACING}（燈號的值另以具名斷言核對，V20），其他格照舊逐格 {@code equals}。
     */
    static List<BlockPos> projectionMismatches(ServerWorld world, ChamberFrame frame, boolean shellOnly) {
        var result = new ArrayList<BlockPos>();
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
            if (shellOnly && !ChamberGeometry.isShellCell(x, y, z)) continue;
            var pos = ChamberGeometry.localToWorld(frame, x, y, z);
            var actual = world.getBlockState(pos);
            var target = projectionTarget(frame, x, y, z);
            boolean ok = x == 3 && y == 6 && z == 0
                    ? actual.isOf(ModBlocks.CHAMBER_CONTROLLER) && actual.get(ChamberControllerBlock.FACING) == target.get(ChamberControllerBlock.FACING)
                    : actual.equals(target);
            if (!ok) result.add(pos);
        }
        return result;
    }

    // ---- M9 外觀（T4：門板拼圖與燈號） ----

    /**
     * M9 spec 5.2 的門板位置，由 test 自己從世界座標推得（不讀 production 的 {@code DoorPanels}）：門格在 local (x, y, 0)，x、y 為 1～5；row＝5−y；
     * col 是這一格在門平面軸（同一排 local x＝1 與 5 兩格世界座標不同的那一軸）上，同一排 5 格中由小到大的名次；panel＝1＋row×5＋col。
     */
    static int expectedPanel(ChamberFrame frame, int x, int y) {
        var first = ChamberGeometry.localToWorld(frame, 1, y, 0);
        var last = ChamberGeometry.localToWorld(frame, 5, y, 0);
        boolean alongX = first.getX() != last.getX();
        var here = ChamberGeometry.localToWorld(frame, x, y, 0);
        int coordinate = alongX ? here.getX() : here.getZ();
        int smallest = alongX ? Math.min(first.getX(), last.getX()) : Math.min(first.getZ(), last.getZ());
        return 1 + (5 - y) * 5 + (coordinate - smallest);
    }

    /** 25 格門中不是 bulkhead、或 {@code panel} 不等於 {@link #expectedPanel} 的格（{@code 座標=實際}）；全部拼好時為空。 */
    static List<String> panelMismatches(ServerWorld world, ChamberFrame frame) {
        var result = new ArrayList<String>();
        for (int y = 1; y <= 5; y++) for (int x = 1; x <= 5; x++) {
            var pos = ChamberGeometry.localToWorld(frame, x, y, 0);
            var state = world.getBlockState(pos);
            if (!state.isOf(ModBlocks.QUANTUM_BULKHEAD) || state.get(QuantumBulkheadBlock.PANEL) != expectedPanel(frame, x, y))
                result.add(pos.toShortString() + "=" + state + "（預期 panel " + expectedPanel(frame, x, y) + "）");
        }
        return result;
    }

    /** 25 格門中 {@code panel} 不是 {@code panel} 的格；全部都是時為空。 */
    static List<String> panelsNot(ServerWorld world, ChamberFrame frame, int panel) {
        var result = new ArrayList<String>();
        for (int y = 1; y <= 5; y++) for (int x = 1; x <= 5; x++) {
            var pos = ChamberGeometry.localToWorld(frame, x, y, 0);
            var state = world.getBlockState(pos);
            if (!state.isOf(ModBlocks.QUANTUM_BULKHEAD) || state.get(QuantumBulkheadBlock.PANEL) != panel) result.add(pos.toShortString() + "=" + state);
        }
        return result;
    }

    /**
     * 把 25 格門的 {@code panel} 改回 0（授權寫入、不做形狀更新，所以不觸發協調）：模擬 M8 以前寫的門或投影。回傳 25 格是否都已是 {@code panel=0}。M9 T5 Step 0
     * （T4 規格席的觀察）：原本 {@code M1ChamberGameTests}、{@code M7HomeEntryGameTests}、{@code M5UniverseProjectionGameTests}（兩處）各寫一份，收成這一份。
     */
    static boolean resetPanels(ServerWorld world, ChamberFrame frame) {
        ChamberProtectionService.get().authorizedMutation(() -> {
            for (var cell : door(frame)) world.setBlockState(cell, QuantumBulkheadBlock.withPanel(world.getBlockState(cell), 0), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
        });
        return panelsNot(world, frame, 0).isEmpty();
    }

    /** {@code world} 在 {@code frame} 的 Controller 方塊的燈號（不是 Controller 時 −1）。 */
    static int lamp(ServerWorld world, ChamberFrame frame) {
        var state = world.getBlockState(frame.controllerPos());
        return state.isOf(ModBlocks.CHAMBER_CONTROLLER) ? state.get(ChamberControllerBlock.LAMP) : -1;
    }

    /**
     * M9 spec 第 13 節的精確替換：把 Controller 的 {@code lamp}、bulkhead 的 {@code panel} 與合金的 {@code deco}、{@code facing}（T6A 由 {@code strip} 換成這兩個，
     * spec 文末修訂 R-13）設成預設值（只這些屬性、只這三種方塊），其餘不變。這些屬性的值另以具名斷言核對（V19、V20、V25）。
     */
    static BlockState withoutAppearance(BlockState state) {
        if (state.isOf(ModBlocks.CHAMBER_CONTROLLER)) return state.with(ChamberControllerBlock.LAMP, 0);
        if (state.isOf(ModBlocks.QUANTUM_BULKHEAD)) return QuantumBulkheadBlock.withPanel(state, 0);
        if (state.isOf(ModBlocks.ADAPTIVE_ALLOY)) return state.with(AdaptiveAlloyBlock.DECO, 0).with(AdaptiveAlloyBlock.FACING, Direction.NORTH);
        return state;
    }

    /** 忽略 {@code panel}、{@code lamp}（與合金的 {@code deco}、{@code facing}）的方塊狀態比較（{@link #withoutAppearance}；spec 第 13 節「其他以完整 BlockState.equals 比對」的精確替換）。 */
    static boolean sameIgnoringAppearance(BlockState actual, BlockState expected) {
        return withoutAppearance(actual).equals(withoutAppearance(expected));
    }

    // ---- M9 外殼合金（T5：spec 6.1.5、6.1.6；T6A：spec 文末修訂 R-3 的裝飾表；V24～V26）。外殼格、裝飾格與合金目標由 test 自己由 local 座標與朝向推得，
    // 不讀 production 的 ShellTargets。 ----

    /** 一座艙的外殼格數（7×7×7 的邊界 218 格扣掉門板 25 格與 Controller 1 格）。 */
    static final int SHELL_CELLS = 192;
    /** 一座艙的裝飾格數（修訂 R-3）。 */
    static final int DECORATION_CELLS = 58;

    /** local (x, y, z) 是外殼格：7×7×7 的邊界，而且不是門板（local x、y 1～5，z 0）、不是 Controller（local (3,6,0)）。 */
    static boolean shellCell(int x, int y, int z) {
        if (!ChamberGeometry.isShellCell(x, y, z)) return false;
        if (z == 0 && x >= 1 && x <= 5 && y >= 1 && y <= 5) return false;
        return !(x == 3 && y == 6 && z == 0);
    }

    /**
     * 外殼格 local (x, y, z) 的裝飾種類（修訂 R-3 的表；0＝一般合金）：正面 1 燈條、2 門框直燈條、3 門框燈點；地板 4 十字光、5 中心；內壁 6 光柱、7 通風口、8 格柵；
     * 9 天花板核心。三面內壁的沿牆座標 u：左右壁 x=0／6 是 z，後壁 z=6 是 x。
     */
    static int decoration(int x, int y, int z) {
        if (!shellCell(x, y, z)) throw new IllegalArgumentException("不是外殼格：(" + x + "," + y + "," + z + ")");
        if (z == 0 && y == 6 && (x == 2 || x == 4)) return 1;
        if (z == 0 && (x == 0 || x == 6) && y >= 2 && y <= 4) return 2;
        if (z == 0 && (x == 0 || x == 6) && (y == 1 || y == 5)) return 3;
        if (y == 0 && x == 3 && z == 3) return 5;
        if (y == 0 && (x == 3 && z >= 1 && z <= 5 || z == 3 && x >= 1 && x <= 5)) return 4;
        if (y == 6 && x == 3 && z == 3) return 9;
        int u = (x == 0 || x == 6) && y >= 1 && y <= 5 && z >= 1 && z <= 5 ? z : z == 6 && x >= 1 && x <= 5 && y >= 1 && y <= 5 ? x : -1;
        if ((u == 2 || u == 4) && y >= 2) return 6;
        if ((u == 2 || u == 4) && y == 1) return 7;
        if (u == 3 && (y == 1 || y == 2)) return 8;
        return 0;
    }

    /**
     * 外殼格的 {@code facing}（修訂 R-3；{@code o} 是外向、{@code r}＝{@code o} 逆時針，即 local +x）：正面類朝 {@code o}；地板十字沿 local z 的臂朝 {@code o}、沿 local x 的臂朝
     * {@code r}；內壁類朝艙內（左壁 {@code r}、右壁 {@code r} 的反向、後壁 {@code o}）；一般合金、地板中心、天花板核心固定 north。
     */
    static Direction decorationFacing(Direction outward, int x, int y, int z) {
        Direction right = outward.rotateYCounterclockwise();
        return switch (decoration(x, y, z)) {
            case 1, 2, 3 -> outward;
            case 4 -> x == 3 ? outward : right;
            case 6, 7, 8 -> x == 0 ? right : x == 6 ? right.getOpposite() : outward;
            default -> Direction.NORTH;
        };
    }

    /** 外殼格 local (x, y, z) 的合金目標（修訂 R-3）：{@code deco}＝{@link #decoration}、{@code facing}＝{@link #decorationFacing}。 */
    static BlockState alloyTarget(Direction outward, int x, int y, int z) {
        return ModBlocks.ADAPTIVE_ALLOY.getDefaultState().with(AdaptiveAlloyBlock.DECO, decoration(x, y, z))
                .with(AdaptiveAlloyBlock.FACING, decorationFacing(outward, x, y, z));
    }

    /** 這座艙的 58 個裝飾格（世界座標，經 {@link ChamberGeometry#localToWorld} 換算）。 */
    static Set<BlockPos> expectedDecorationCells(ChamberFrame frame) {
        var result = new java.util.HashSet<BlockPos>();
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++)
            if (shellCell(x, y, z) && decoration(x, y, z) != 0) result.add(ChamberGeometry.localToWorld(frame, x, y, z));
        return Set.copyOf(result);
    }

    /** 192 格外殼中不等於 {@link #alloyTarget} 的格（{@code 座標=實際}，最多列 8 格，最後一項是總數）；全部是目標時為空。 */
    static List<String> shellMismatches(ServerWorld world, ChamberFrame frame) {
        var result = new ArrayList<String>();
        int count = 0;
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
            if (!shellCell(x, y, z)) continue;
            var pos = ChamberGeometry.localToWorld(frame, x, y, z);
            var state = world.getBlockState(pos);
            if (state.equals(alloyTarget(frame.outwardFacing(), x, y, z))) continue;
            if (++count <= 8) result.add(x + "," + y + "," + z + "=" + state);
        }
        if (count > 0) result.add("共 " + count + " 格");
        return result;
    }

    /** 192 格外殼中是基岩的格數。 */
    static int bedrockShellCells(ServerWorld world, ChamberFrame frame) {
        int count = 0;
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++)
            if (shellCell(x, y, z) && world.getBlockState(ChamberGeometry.localToWorld(frame, x, y, z)).isOf(Blocks.BEDROCK)) count++;
        return count;
    }

    /** 192 格外殼中 {@code deco} 不是 0 的合金格（世界座標，不論 {@code facing} 對不對）。 */
    static Set<BlockPos> decorationCells(ServerWorld world, ChamberFrame frame) {
        var result = new java.util.HashSet<BlockPos>();
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
            if (!shellCell(x, y, z)) continue;
            var pos = ChamberGeometry.localToWorld(frame, x, y, z);
            var state = world.getBlockState(pos);
            if (state.isOf(ModBlocks.ADAPTIVE_ALLOY) && state.get(AdaptiveAlloyBlock.DECO) != 0) result.add(pos);
        }
        return Set.copyOf(result);
    }

    /**
     * 以授權寫入（不通知鄰格、不做形狀更新，所以不觸發協調）把 {@code bedrock} 的外殼格（local 座標）放回基岩、把 {@code plain} 的格改成一般合金（{@code deco=0}、
     * {@code facing=north}）：模擬 M8 以前蓋的外殼、轉換中當機留下的混合外殼，或裝飾格被改成一般合金。
     */
    static void revertShell(ServerWorld world, ChamberFrame frame, List<BlockPos> bedrock, List<BlockPos> plain) {
        ChamberProtectionService.get().authorizedMutation(() -> {
            for (var local : bedrock) world.setBlockState(ChamberGeometry.localToWorld(frame, local.getX(), local.getY(), local.getZ()),
                    Blocks.BEDROCK.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            for (var local : plain) world.setBlockState(ChamberGeometry.localToWorld(frame, local.getX(), local.getY(), local.getZ()),
                    ModBlocks.ADAPTIVE_ALLOY.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
        });
    }

    /**
     * T6A（修訂 R-10 的 V25、V26）：以授權寫入把裝飾格 local (x, y, z) 改成同 {@code deco}、{@code facing} 轉 90 度（不等於目標），模擬 {@code facing} 被改掉的裝飾格。
     * 回傳改過之後的狀態。
     */
    static BlockState turnDecoration(ServerWorld world, ChamberFrame frame, BlockPos local) {
        var target = alloyTarget(frame.outwardFacing(), local.getX(), local.getY(), local.getZ());
        if (target.get(AdaptiveAlloyBlock.DECO) == 0) throw new IllegalArgumentException("不是裝飾格：" + local);
        var turned = target.with(AdaptiveAlloyBlock.FACING, target.get(AdaptiveAlloyBlock.FACING).rotateYClockwise());
        var pos = ChamberGeometry.localToWorld(frame, local.getX(), local.getY(), local.getZ());
        ChamberProtectionService.get().authorizedMutation(() -> world.setBlockState(pos, turned, Block.NOTIFY_LISTENERS | Block.FORCE_STATE));
        return turned;
    }

    /** {@link #revertShell} 之後還沒被轉：{@code bedrock} 的格仍是基岩、{@code plain} 的格仍是一般合金（{@code deco=0}、{@code facing=north}）。 */
    static boolean reverted(ServerWorld world, ChamberFrame frame, List<BlockPos> bedrock, List<BlockPos> plain) {
        for (var local : bedrock)
            if (!world.getBlockState(ChamberGeometry.localToWorld(frame, local.getX(), local.getY(), local.getZ())).isOf(Blocks.BEDROCK)) return false;
        for (var local : plain)
            if (!world.getBlockState(ChamberGeometry.localToWorld(frame, local.getX(), local.getY(), local.getZ())).equals(ModBlocks.ADAPTIVE_ALLOY.getDefaultState())) return false;
        return true;
    }

    /** {@link #legacyShell} 放回基岩的四格（local）：兩側牆各一格（一般合金格）、地板中心 (3,0,3)，以及燈條格 (4,6,0)（後兩者是裝飾格）。 */
    static final List<BlockPos> LEGACY_BEDROCK = List.of(new BlockPos(0, 3, 3), new BlockPos(6, 3, 3), new BlockPos(3, 0, 3), new BlockPos(4, 6, 0));
    /** {@link #legacyShell} 改成一般合金的裝飾格（燈條格 local (2,6,0)）。 */
    static final List<BlockPos> LEGACY_PLAIN = List.of(new BlockPos(2, 6, 0));

    /** 已轉好的外殼放回四格基岩（含兩個裝飾格）、另一個裝飾格改成一般合金（{@link #revertShell}）：之後的協調該轉時恰寫 5 格。 */
    static void legacyShell(ServerWorld world, ChamberFrame frame) {
        revertShell(world, frame, LEGACY_BEDROCK, LEGACY_PLAIN);
    }

    /** {@link #legacyShell} 的格都還沒被轉。 */
    static boolean legacyKept(ServerWorld world, ChamberFrame frame) {
        return reverted(world, frame, LEGACY_BEDROCK, LEGACY_PLAIN);
    }

    /** 192 格外殼全部放回基岩（授權寫入、不做形狀更新）：M8 以前寫的投影或蓋的原艙。 */
    static void bedrockShell(ServerWorld world, ChamberFrame frame) {
        var all = new ArrayList<BlockPos>();
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) if (shellCell(x, y, z)) all.add(new BlockPos(x, y, z));
        revertShell(world, frame, all, List.of());
    }

    /** T6A（修訂 R-10 的 V26）：192 格外殼全部改成一般合金（授權寫入、不做形狀更新）：T5 時期寫的投影（讀檔時 {@code strip} 被略過，都是 {@code deco=0}）。 */
    static void plainAlloyShell(ServerWorld world, ChamberFrame frame) {
        var all = new ArrayList<BlockPos>();
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) if (shellCell(x, y, z)) all.add(new BlockPos(x, y, z));
        revertShell(world, frame, List.of(), all);
    }

    /**
     * T6A（修訂 R-8、V33）：能量柱的三格（世界座標）：local (3,2,3)、(3,3,3)、(3,4,3)，test 自己經 {@link ChamberGeometry#localToWorld} 換算（frame 是 Controller 的位置與
     * {@code FACING}）。
     */
    static Set<BlockPos> columnCells(ChamberFrame frame) {
        return Set.of(ChamberGeometry.localToWorld(frame, 3, 2, 3), ChamberGeometry.localToWorld(frame, 3, 3, 3), ChamberGeometry.localToWorld(frame, 3, 4, 3));
    }

    /** T6A（V33）：封包中的能量柱粒子（{@code DUST}）。 */
    static List<net.minecraft.network.packet.s2c.play.ParticleS2CPacket> dustPackets(List<net.minecraft.network.packet.s2c.play.ParticleS2CPacket> packets) {
        return packets.stream().filter(packet -> packet.getParameters().getType() == net.minecraft.particle.ParticleTypes.DUST).toList();
    }

    /**
     * T6A（V33）：{@code M7ExploreTripGameTests.particles()} 的辨認條件（{@code DUST_COLOR_TRANSITION} 或 {@code END_ROD}、而且 count＞0）。能量柱的封包經這個條件過濾之後必須是
     * 空集合（否則會被誤認成投影艙出現的特效）。
     */
    static List<net.minecraft.network.packet.s2c.play.ParticleS2CPacket> arrivalEffectLike(List<net.minecraft.network.packet.s2c.play.ParticleS2CPacket> packets) {
        return packets.stream().filter(packet -> packet.getCount() > 0 && (packet.getParameters().getType() == net.minecraft.particle.ParticleTypes.DUST_COLOR_TRANSITION
                || packet.getParameters().getType() == net.minecraft.particle.ParticleTypes.END_ROD)).toList();
    }

    /** T6A（V33）：每個能量柱封包都在 {@code cells} 的方塊範圍內、而且 count=0（精確單粒子）。 */
    static boolean dustInsideCells(List<net.minecraft.network.packet.s2c.play.ParticleS2CPacket> dust, Set<BlockPos> cells) {
        return dust.stream().allMatch(packet -> packet.getCount() == 0 && cells.contains(BlockPos.ofFloored(packet.getX(), packet.getY(), packet.getZ())));
    }

    // ---- PREPARE（F4b-2） ----

    /** production 預載 ticket 的名稱（spec §9.1；以字面值比對，不讀 production 的常數）。 */
    static final String DESTINATION_TICKET = "quantumchamber_destination";

    /**
     * F4b-2：這個 session 在 {@code world} 持有的預載 ticket（名稱為 {@value #DESTINATION_TICKET}、argument 是 session UUID）所在的 chunk 與 level，
     * 從原生 ticket 表唯讀取得（{@code ChunkTicketManagerTestAccessor}；不修改原生集合）。沒有時為空。
     */
    static Map<ChunkPos, Integer> destinationTickets(ServerWorld world, UUID sid) {
        return tickets(world, DESTINATION_TICKET, sid);
    }

    private static final net.minecraft.server.world.ChunkTicketType<ChunkPos> PRELOAD_GENERATED = net.minecraft.server.world.ChunkTicketType.create(
            "quantumchamber_test_preload_generated", Comparator.comparingLong(ChunkPos::toLong));

    /**
     * 預載範圍（{@link #preloadArea}）的 chunk 在這個 tick 同步產生（server thread 等地形產生完，不經過 tick），並以 test 自己的 ticket（level 與 production
     * 的預載 ticket 相同）留住到 {@code hooks} 釋放。等 PASSAGE_READY 的有界等待因此只量 PREPARE 本身，不量 CI 機器產生地形的快慢（48760637330、48930781127 等
     * 曾在 400 tick 逾時）。production 的預載 ticket 照常由 PREPARE 加上與釋放，{@link #destinationTickets} 只看它的名稱，不受這個 ticket 影響。
     */
    static void generatePreload(ServerWorld world, ChamberFrame frame, M2CorridorGameTests.TestHooks hooks) {
        var chunks = preloadArea(frame);
        hooks.add(() -> { for (var pos : chunks) world.getChunkManager().removeTicket(PRELOAD_GENERATED, pos, 0, pos); });
        for (var pos : chunks) {
            world.getChunkManager().addTicket(PRELOAD_GENERATED, pos, 0, pos);
            world.getChunk(pos.x, pos.z);
        }
    }

    /** 首個 PREPARE 等待的單次唯讀觀測；診斷失敗不得改寫 GameTest 的原判決。 */
    static void prepare400Snapshot(String test, int resolved, UUID sid, ChamberFrame frame, ServerWorld universe,
            SessionRecoveryState journal, String target, boolean alreadyReady,
            Supplier<CollapseAuthorities.Lookup<ProjectionLedger.Entry>> projectionLookup) {
        try {
            var server = universe.getServer();
            var current = journal.records().get(sid);
            var flushed = journal.flushedRecords().get(sid);
            var currentState = current == null ? "ABSENT" : current.state().name();
            var flushedState = flushed == null ? "ABSENT" : flushed.state().name();
            var lookup = projectionLookup.get();
            var lookupStatus = lookup.status();
            var entryStatus = lookup.value().map(entry -> entry.status().name()).orElse("ABSENT");
            var targetNow = prepare400TargetNow(target, flushed == null ? null : flushed.state(), lookup);
            var targetReached = alreadyReady || targetNow;
            var worldKey = universe.getRegistryKey();
            var liveOwner = server.getWorld(worldKey) == universe;
            var owner = liveOwner ? "MATCH" : "WRONG_WORLD";
            if (targetReached || !liveOwner || current == null || flushed == null
                    || current.state() != SessionState.COLLAPSING || flushed.state() != SessionState.COLLAPSING) {
                var classification = targetReached ? "TARGET_REACHED" : !liveOwner ? "UNKNOWN" : "SESSION_TERMINATED_OR_ABSENT";
                LOGGER.info("M5_PREPARE_400_SNAPSHOT test={} sid={} resolved={} sampleTick={} serverTick={} target={} current={} flushed={} phase=UNKNOWN worldKey={} worldIdentity={} owner={} projectionLookupStatus={} projectionEntryStatus={} targetNow={} alreadyReady={} classification={}",
                        test, sid, resolved, resolved + 400, server.getTicks(), target, currentState, flushedState,
                        worldKey.getValue(), System.identityHashCode(universe), owner, lookupStatus, entryStatus, targetNow, alreadyReady, classification);
                return;
            }
            @SuppressWarnings("unchecked")
            var tracks = (Map<UUID, ?>) M4CandidateTestAccess.get(collapseService(server), "tracks");
            var track = tracks.get(sid);
            var preparing = track != null && Boolean.TRUE.equals(M4CandidateTestAccess.get(track, "preparing"));
            var area = preloadArea(frame).stream().sorted(Comparator.comparingInt((ChunkPos pos) -> pos.x).thenComparingInt(pos -> pos.z)).toList();
            var tickets = destinationTickets(universe, sid);
            var chunks = new ArrayList<String>(area.size());
            var missing = new ArrayList<String>();
            var notFull = new ArrayList<String>();
            for (var pos : area) {
                var level = tickets.get(pos);
                var coordinate = pos.x + "," + pos.z;
                var full = universe.getChunkManager().getWorldChunk(pos.x, pos.z) != null;
                chunks.add(coordinate + ":" + (level == null ? "ABSENT" : level) + ":" + full);
                if (level == null) missing.add(coordinate);
                if (!full) notFull.add(coordinate);
            }
            var lookupHealthy = lookupStatus == CollapseAuthorities.Lookup.Status.FOUND || lookupStatus == CollapseAuthorities.Lookup.Status.ABSENT;
            var classification = lookupHealthy
                    ? prepare400Classification(false, true, preparing, missing.size(), notFull.size()) : "UNKNOWN";
            LOGGER.info("M5_PREPARE_400_SNAPSHOT test={} sid={} resolved={} sampleTick={} serverTick={} target={} current={} flushed={} phase={} worldKey={} worldIdentity={} owner={} expectedChunks={} ticketMap={} eachChunk={} missingTickets={} notFull={} allFull={} projectionLookupStatus={} projectionEntryStatus={} targetNow={} alreadyReady={} classification={}",
                    test, sid, resolved, resolved + 400, server.getTicks(), target, currentState, flushedState,
                    preparing ? "PREPARE" : "NOT_PREPARE", worldKey.getValue(), System.identityHashCode(universe), owner, area.size(), tickets, chunks, missing,
                    notFull, notFull.isEmpty(), lookupStatus, entryStatus, targetNow, alreadyReady, classification);
        } catch (RuntimeException failure) {
            LOGGER.info("M5_PREPARE_400_SNAPSHOT test={} sid={} resolved={} sampleTick={} classification=DIAGNOSTIC_ERROR error={}",
                    test, sid, resolved, resolved + 400, failure.getClass().getSimpleName());
        }
    }

    /** 只用同一次 projection lookup 與已讀的 flushed state 判斷當刻目標。 */
    static boolean prepare400TargetNow(String target, SessionState flushedState,
            CollapseAuthorities.Lookup<ProjectionLedger.Entry> lookup) {
        return switch (target) {
            case "PASSAGE_READY" -> flushedState == SessionState.PASSAGE_READY;
            case "PENDING" -> lookup.status() == CollapseAuthorities.Lookup.Status.FOUND
                    && lookup.value().filter(entry -> entry.status() == ProjectionLedger.Entry.Status.PENDING).isPresent();
            default -> throw new IllegalArgumentException("未知的 PREPARE 快照目標：" + target);
        };
    }

    /** 固定資料負控亦使用此純分類器；單次快照只證當刻。 */
    static String prepare400Classification(boolean alreadyReady, boolean liveOwner, boolean active,
            int missingTickets, int notFull) {
        if (alreadyReady) return "TARGET_REACHED";
        if (!liveOwner || !active) return "UNKNOWN";
        if (missingTickets > 0) return "TICKET_MISSING";
        if (notFull > 0) return "CHUNK_NOT_FULL";
        return "PHASE_STALLED_AFTER_FULL";
    }

    /**
     * {@code world} 的原生 ticket 表中，類型名稱是 {@code type}、argument 是 {@code argument} 的 ticket 所在的 chunk 與 level（依 x、z 排序；同一個 chunk 有幾張時記最後
     * 讀到的那張），從原生 ticket 表唯讀取得（{@code ChunkTicketManagerTestAccessor}；不修改原生集合）。沒有時為空。F6-2d Step 0（F6-2c quality Minor 8）：由
     * {@link #destinationTickets} 抽出，M5 collapse probe 查來源 ticket 也用它（原本是 {@code M5CollapseFixture.tickets} 的同一個迴圈）。
     */
    static Map<ChunkPos, Integer> tickets(ServerWorld world, String type, Object argument) {
        Objects.requireNonNull(argument, "argument");
        var manager = world.getChunkManager().chunkLoadingManager.getTicketManager();
        var entries = ((dev.quantumchamber.gametest.mixin.ChunkTicketManagerTestAccessor) manager).quantumchamberTest$getTicketsByPosition();
        var result = new java.util.TreeMap<ChunkPos, Integer>(Comparator.comparingInt((ChunkPos chunk) -> chunk.x).thenComparingInt(chunk -> chunk.z));
        for (var entry : entries.long2ObjectEntrySet()) for (var ticket : entry.getValue()) {
            if (!type.equals(ticket.getType().toString())) continue;
            var held = ((dev.quantumchamber.gametest.mixin.ChunkTicketArgumentTestAccessor) (Object) ticket).quantumchamberTest$getArgument();
            if (argument.equals(held)) result.put(new ChunkPos(entry.getLongKey()), ticket.getLevel());
        }
        return result;
    }

    /**
     * F4b-2：testmod 專用的重建 hook（README「投影的殘留與隔離」）。projection ledger 在執行期遺失（檔案被刪、之後的 checked 寫入在前置檢查發現）之後，把檔案以
     * {@code bytes} 寫回，再以反射解除 M5 authority 的遺失標記（{@code CollapseAuthorities} 的 projection slot 的 {@code lost}）與投影保護索引的退化
     * （{@code degraded}），讓同一個 M5 run 之後的 batch 不受影響：兩者在同一個 instance 內本來不會解除，而 batch 的順序不固定。{@code bytes} 必須是遺失之前的正式檔
     * （遺失的偵測不改 current，所以寫回之後檔案、已確認的內容與 current 一致）。之後權威必須健康、索引不退化，否則丟 IllegalStateException。冪等；只在 M5 run 用。
     * 反射的 {@code projection}、{@code lost}、{@code degraded} 都是本 mod 自己的欄位，不經 remap（F4b-2 fix round 1 更正）；改名時這裡要跟著改。
     */
    static void rebuildProjectionAuthority(MinecraftServer server, byte[] bytes) {
        var file = server.getSavePath(net.minecraft.util.WorldSavePath.ROOT).resolve("data").resolve(dev.quantumchamber.collapse.ProjectionLedger.FILE_NAME);
        try {
            java.nio.file.Files.write(file, bytes);
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException("重建 hook 寫不回 projection ledger", failure);
        }
        var authorities = dev.quantumchamber.collapse.CollapseAuthorities.get(server);
        M4CandidateTestAccess.set(M4CandidateTestAccess.get(authorities, "projection"), "lost", null);
        var index = dev.quantumchamber.collapse.ProjectionProtectionIndex.get(server);
        M4CandidateTestAccess.set(index, "degraded", null);
        var health = authorities.unhealthy(dev.quantumchamber.collapse.CollapseAuthorities.Authority.PROJECTION_LEDGER);
        var degradation = index.degradation();
        if (health.isPresent() || degradation.isPresent()) throw new IllegalStateException("重建之後 projection ledger 仍不健康：" + health + " " + degradation);
        LOGGER.info("M5_PROJECTION_AUTHORITY_REBUILT bytes={}", bytes.length);
    }

    /**
     * spec §9.1 的預載範圍，由 test 自己逐格算出（不讀 production 的 {@code CollapseService.preloadChunks}）。F5-1（F4b-2 spec S-M1，spec 的 errata 交給 F7）起，預載與傳送時的
     * FULL 檢查同一個推導：艙體 bbox（整格的連續座標）水平外擴 1 格，再像 FULL 檢查一樣外擴 2 格，所以是 x 從 {@code minX − 3} 到 {@code maxX + 4}（z 同理）每一格的 chunk。
     */
    static Set<ChunkPos> preloadArea(ChamberFrame frame) {
        var bounds = ChamberGeometry.bounds(frame);
        var chunks = new java.util.HashSet<ChunkPos>();
        for (int x = bounds.getMinX() - 3; x <= bounds.getMaxX() + 4; x++)
            for (int z = bounds.getMinZ() - 3; z <= bounds.getMaxZ() + 4; z++) chunks.add(new ChunkPos(new BlockPos(x, 0, z)));
        return Set.copyOf(chunks);
    }

    /**
     * 預載範圍的每個 chunk 已是 WorldChunk、實體已從磁碟讀回（M8 T13 Step 0；原本是 {@code M5UniverseProjectionGameTests} 的 private，測試分層整理 S1 移來共用）。與
     * {@code ChunkSaveCheckpoint} 的就緒判斷同一個條件，但直接讀 entity manager，不經 {@link #holdEntityStorage} 的攔截，所以保留還擋著時也看得到實際狀態。
     */
    static boolean entityStorageLoaded(ServerWorld world, ChamberFrame frame) {
        var manager = ((dev.quantumchamber.mixin.ServerWorldRecoveryStorageAccessor) world).quantumchamber$entityManager();
        return preloadArea(frame).stream().allMatch(pos -> world.getChunkManager().getWorldChunk(pos.x, pos.z) != null && manager.isLoaded(pos.toLong()));
    }

    // ---- 候選門 ----

    /** 一扇候選門（SOURCE、NEW 或 EXISTING）與它可選擇的門格。 */
    record CandidateDoor(DoorKey key, BlockPos cell) { }

    /** 這個 session 第一個 mapping 裡的一扇 SOURCE 候選門（依 station 與側別排序取第一扇），以及它可選擇的門格。 */
    static CandidateDoor sourceDoor(M2CorridorGameTests.NativeEntry fixture) {
        return candidateDoor(fixture.pages, fixture.target, fixture.record().sessionUuid(), QuantumCandidate.Source.class);
    }

    /** 同 {@link #sourceDoor}，但指定候選種類。 */
    static CandidateDoor candidateDoor(CorridorPageManager pages, ServerWorld target, UUID sid, Class<? extends QuantumCandidate> kind) {
        var view = pages.currentMappings(sid).instances().getFirst();
        return pages.selectableDoors(sid).stream()
                .filter(key -> kind.isInstance(pages.flushedCandidate(key).orElse(null)))
                .sorted(Comparator.comparingLong(DoorKey::logicalStationIndex).thenComparing(DoorKey::wallSide))
                .map(key -> new CandidateDoor(key, doorCell(view, key)))
                .filter(door -> pages.selectableDoor(target, door.cell()).equals(Optional.of(door.key())))
                .findFirst().orElseThrow(() -> new IllegalStateException("358 扇側門裡找不到 " + kind.getSimpleName() + " 候選門"));
    }

    private static BlockPos doorCell(CorridorPageManager.MappingView view, DoorKey key) {
        var frame = new ChamberFrame(view.localBlockOrigin().offset(view.outwardFacing().rotateYCounterclockwise(), 3).up(6), view.outwardFacing());
        return CorridorGeometry.block(frame, key.wallSide() == DoorKey.DoorWallSide.NEGATIVE_LATERAL ? 0 : 6, 1,
                Math.toIntExact(key.logicalStationIndex() * 8 + 1 - view.logicalAnchorBlock()));
    }

    // ---- 原艙與玩家 ----

    /**
     * 讀掉玩家目前收到的 actionbar 訊息，回傳翻譯 key（不是翻譯訊息時為文字）；先呼叫一次可以清掉之前的封包。{@link ConnectedGameTestPlayer#drainOutbound} 會讀掉並釋放所有型別的
     * 封包，所以這裡也會讀掉 title 等其他封包（F6-1 Step 0，F5-3 quality n-4 附帶）：同一個時點還要看 title 時，改用 {@link #hud} 一次讀完，不要先呼叫這個。
     */
    static List<String> overlayKeys(ConnectedGameTestPlayer connection) {
        var keys = new ArrayList<String>();
        for (var message : connection.drainOutbound(net.minecraft.network.packet.s2c.play.GameMessageS2CPacket.class)) {
            if (!message.overlay()) continue;
            keys.add(message.content().getContent() instanceof net.minecraft.text.TranslatableTextContent translatable
                    ? translatable.getKey() : message.content().getString());
        }
        return keys;
    }

    /**
     * 一次讀掉玩家目前收到的全部封包，回傳其中的 actionbar 與 title 系列封包（F5-3）。{@link ConnectedGameTestPlayer#drainOutbound} 會讀掉並釋放所有型別的封包，
     * 所以同一個時點要同時看 actionbar 與 title 時只呼叫這一個：先呼叫 {@link #overlayKeys} 再讀 title 會讀不到。先呼叫一次可以清掉之前的封包。
     */
    static Hud hud(ConnectedGameTestPlayer connection) {
        var overlays = new ArrayList<String>();
        var titles = new ArrayList<String>();
        var sounds = new ArrayList<TripSounds>();
        var chat = new ArrayList<String>();
        for (var packet : connection.drainOutbound(Object.class)) {
            switch (packet) {
                case PlaySoundS2CPacket sound -> Arrays.stream(TripSounds.values()).filter(cue -> cue.sound() == sound.getSound().value()).forEach(sounds::add);
                case GameMessageS2CPacket message when message.overlay() -> overlays.add(textKey(message.content()));
                case GameMessageS2CPacket message -> chat.add(ExplorationGameTestSupport.describe(message.content()));
                case OverlayMessageS2CPacket overlay -> overlays.add(textKey(overlay.text()));
                case TitleFadeS2CPacket fade -> titles.add("fade " + fade.getFadeInTicks() + "/" + fade.getStayTicks() + "/" + fade.getFadeOutTicks());
                case TitleS2CPacket title -> titles.add("title " + textKey(title.text()));
                case SubtitleS2CPacket subtitle -> titles.add("subtitle " + textKey(subtitle.text()));
                case ClearTitleS2CPacket clear -> titles.add(clear.shouldReset() ? "reset" : "clear");
                default -> { }
            }
        }
        return Hud.of(overlays, titles, sounds, chat);
    }

    /** M9 的 actionbar 提示的 key 前首碼（M9 spec 第 10 節）。{@link Hud#overlays} 濾掉以它開頭的 key，另放在 {@link Hud#m9Overlays}（M9 spec 第 13 節、plan [P-12]）。 */
    static final String M9_KEY_PREFIX = "message.quantumchamber.m9.";

    /** 1.8.0 S3：聊天訊息的描述（{@link ExplorationGameTestSupport#describe}）裡的門外預報。 */
    static List<String> forecasts(List<String> chat) { return chat.stream().filter(message -> message.startsWith("message.quantumchamber.outside.")).toList(); }

    /**
     * {@link #hud} 讀到的封包：{@code overlays} 是 actionbar 的翻譯 key（overlay 的 {@code GameMessageS2CPacket} 與 {@code OverlayMessageS2CPacket}；不是翻譯訊息時為文字），
     * {@code titles} 是 title 系列封包的描述（{@code fade <淡入>/<停留>/<淡出>}、{@code title <key>}、{@code subtitle <key>}、{@code clear}、{@code reset}）；兩者都依送出順序。
     * <p>M9 spec 第 13 節（plan [P-12]，T6 Step 0）：{@code overlays} 不含 {@link #M9_KEY_PREFIX} 開頭的 key（只濾這個前首碼；M9 之前沒有這種 key，以精確清單或空集合斷言 actionbar 的
     * 既有案例因此不受 M9 新提示影響）。濾掉的 key 依送出順序放在 {@code m9Overlays}，M9 的案例以它做具名斷言（V07、V09、V27、V28）。
     * {@code chat} 是聊天欄的訊息（{@link ExplorationGameTestSupport#describe}）。
     */
    record Hud(List<String> overlays, List<String> titles, List<String> m9Overlays, List<TripSounds> sounds, List<String> chat) {
        /** 把讀到的 actionbar 分成 M9 與其他（各自保持送出順序）。 */
        static Hud of(List<String> all, List<String> titles, List<TripSounds> sounds, List<String> chat) {
            return new Hud(all.stream().filter(key -> !key.startsWith(M9_KEY_PREFIX)).toList(), List.copyOf(titles),
                    all.stream().filter(key -> key.startsWith(M9_KEY_PREFIX)).toList(), List.copyOf(sounds), List.copyOf(chat));
        }
    }

    /** spec §20.9 的到達提示依送出順序的 title 封包：先明確送出淡入、停留、淡出 10／70／20 ticks，再送 title，沒有 subtitle（以字面值斷言，不信任 production 常數）。 */
    static List<String> arrivalTitle(String key) {
        return List.of("fade 10/70/20", "title " + key);
    }

    private static String textKey(Text text) {
        return text.getContent() instanceof TranslatableTextContent translatable ? translatable.getKey() : text.getString();
    }

    /** 以玩家的身分使用 {@code pos} 的方塊（門、側門）。 */
    static ActionResult interact(ServerWorld world, BlockPos pos, PlayerEntity player) {
        return world.getBlockState(pos).onUse(world, player, new BlockHitResult(Vec3d.ofCenter(pos), Direction.UP, pos, false));
    }

    /** 25 格門都是 bulkhead，而且 open 與 membrane 都符合。 */
    static boolean doorAll(ServerWorld world, ChamberFrame frame, boolean open, MembraneState membrane) {
        return door(frame).stream().allMatch(pos -> doorIs(world, pos, open, membrane));
    }

    static boolean doorIs(ServerWorld world, BlockPos pos, boolean open, MembraneState membrane) {
        BlockState state = world.getBlockState(pos);
        return state.isOf(ModBlocks.QUANTUM_BULKHEAD) && state.get(QuantumBulkheadBlock.OPEN) == open
                && state.get(QuantumBulkheadBlock.MEMBRANE) == membrane;
    }

    /** 原艙門的 25 格（區域 x、y 1..5，z 0）。 */
    static List<BlockPos> door(ChamberFrame frame) {
        List<BlockPos> positions = new ArrayList<>(25);
        for (int y = 1; y <= 5; y++) for (int x = 1; x <= 5; x++) positions.add(ChamberGeometry.localToWorld(frame, x, y, 0));
        return positions;
    }

    static ChamberControllerBlockEntity controller(ServerWorld world, ChamberFrame frame) {
        return (ChamberControllerBlockEntity) world.getBlockEntity(frame.controllerPos());
    }

    /** Controller 已註冊（有 chamber UUID）而且是 IDLE。 */
    static boolean registeredIdle(ServerWorld world, ChamberFrame frame) {
        return world.getBlockEntity(frame.controllerPos()) instanceof ChamberControllerBlockEntity controller
                && controller.chamberUuid() != null && controller.chamberState() == ChamberState.IDLE;
    }

    /** 把玩家移到艙內正中（區域 3.5, 1, 3.5）。 */
    static void moveInside(PlayerEntity player, ChamberFrame frame) {
        var position = ChamberSpaceCoordinates.position(frame, 3.5, 1, 3.5);
        ((ServerPlayerEntity) player).teleport((ServerWorld) player.getWorld(), position.x, position.y, position.z, Set.of(), 0, 0);
    }

    /** 把玩家移到門外（區域 3.5, 1, −2.5）。 */
    static void moveOutside(PlayerEntity player, ChamberFrame frame) {
        var position = ChamberSpaceCoordinates.position(frame, 3.5, 1, -2.5);
        ((ServerPlayerEntity) player).teleport((ServerWorld) player.getWorld(), position.x, position.y, position.z, Set.of(), 0, 0);
    }

    /**
     * 再連線一位玩家（額外的玩家：第二位參與者或非參與者；F6-3c-2，盤點 #07）：建立之後先在 {@code hooks} 登記關閉，再設為不受重力、移到 {@code frame} 的門外
     * （{@link #moveOutside}）。例外照原樣丟出（不釋放 hooks、不轉換），由呼叫端依所在的 run 處理：M5 run 經 {@code M5UniverseSupport.extraPlayer} 轉成 test 失敗，
     * default run 的呼叫端自己 {@code releaseAfter}。
     */
    static ConnectedGameTestPlayer connectOutside(TestContext context, M2CorridorGameTests.TestHooks hooks, ChamberFrame frame) {
        var connection = new ConnectedGameTestPlayer(context.getWorld());
        hooks.add(connection::close);
        connection.player().setNoGravity(true);
        moveOutside(connection.player(), frame);
        return connection;
    }
}
