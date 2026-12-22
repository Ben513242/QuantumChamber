package dev.quantumchamber.gametest;

import com.sun.jna.Platform;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.server.MinecraftServer;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;

/**
 * 1.3.3 S5：一般走廊（從原艙出發）換頁時，旅程紀錄的寫出失敗之後要能正常返還。防的風險：寫出失敗一次，這趟旅程就停在 RETURNING，原艙、走廊的 slot 與區塊票一直占著，
 * 直到重開伺服器（1.3.2 實測）。
 * <p>每一案：一人從原艙出發，走到下一頁觸發換頁；從換頁那一次寫出起（current 的租約比 flushed 多）在 flush 開頭注入失敗（正式檔沒有被動到）。之後不斷電、不介入：
 * 玩家要被送回原艙、這趟的紀錄與走廊空間要移除，而且同一座艙自己再出發一趟（電還開著、藥效還在）；最後斷電收尾，核對這趟用過的 slot 都已歸還。
 * 入場與原生 checkpoint 只在 Windows 驗，其他平台略過（比照 {@code M2CorridorGameTests} 的換頁案）。
 */
public final class CorridorRemapJournalFaultGameTests implements FabricGameTest {
    /** 對照：不注入，換頁成功、租約換成新的一頁，斷電之後正常收尾。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s5_remap_journal_fault_control", tickLimit = 100000)
    public void remap_without_fault_publishes_and_releases(TestContext c) { run(c, "s5_remap_journal_fault_control", 0, 0); }

    /** 只有換頁那一次寫出失敗（緊接著的 RETURNING 寫出成功）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s5_remap_journal_fault_once", tickLimit = 100000)
    public void remap_flush_fails_once_then_returns_and_departs_again(TestContext c) { run(c, "s5_remap_journal_fault_once", 1, 0); }

    /** 換頁的寫出與緊接著的 RETURNING 寫出都失敗，第三次才成功。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s5_remap_journal_fault_twice", tickLimit = 100000)
    public void remap_flush_fails_twice_then_returns_and_departs_again(TestContext c) { run(c, "s5_remap_journal_fault_twice", 2, 0); }

    /** 從換頁那一次起連續 5 個 server tick 的寫出都失敗，之後恢復。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s5_remap_journal_fault_ticks", tickLimit = 100000)
    public void remap_flush_fails_for_several_ticks_then_returns_and_departs_again(TestContext c) { run(c, "s5_remap_journal_fault_ticks", 0, 5); }

    private static void run(TestContext c, String label, int failHits, int failTicks) {
        if (!Platform.isWindows()) { M9StartRejectionSupport.platformSkip(c, label); return; }
        var f = new M2CorridorGameTests.NativeEntry(c, 1);
        var hooks = new M2CorridorGameTests.TestHooks();
        var step = M9StartRejectionSupport.defaultStep(c, f, hooks);
        var journal = SessionRecoveryState.get(f.server);
        c.waitAndRun(2, step.apply(f::power));
        await(c, step, 3, label + "：沒有入場", f::activeReady, () -> "record=" + f.record(), () -> {
            var sid = f.record().sessionUuid();
            var player = f.players.getFirst().player();
            var fault = new Fault(f.server, sid, failHits, failTicks);
            M5GameTestSupport.installFlushProbe(c, fault, hooks);
            M2CorridorGameTests.walkNative(f, player, 96.5);
            Supplier<String> state = () -> "注入失敗 " + fault.rejectedTicks.size() + " 次（ticks=" + fault.rejectedTicks + "） current=" + text(journal.records().get(sid))
                    + " flushed=" + text(journal.flushedRecords().get(sid)) + " space=" + spaces(f).containsKey(sid) + " player@" + player.getServerWorld().getRegistryKey().getValue();
            if (failHits == 0 && failTicks == 0) {
                await(c, step, c.getTick() + 1, "S5_CONTROL_NOT_REMAPPED（" + label + "）", () -> f.pages.currentMappings(sid).epoch() == 2
                        && journal.flushedRecords().get(sid).spaceLeases().size() == 1, state, () -> {
                    c.assertTrue(fault.rejectedTicks.isEmpty() && fault.slots.size() == 2 && journal.flushedRecords().get(sid).equals(journal.records().get(sid)),
                            "S5_CONTROL（" + label + "）：換頁照常完成，寫出過新舊兩份租約、最後只留新的一份：" + state.get());
                    f.trustedTeardown((int) c.getTick() + 1, () -> finish(c, f, fault, label), hooks);
                });
                return;
            }
            await(c, step, c.getTick() + 1, "S5_NOT_SETTLED（" + label + "）：換頁的寫出失敗之後，這趟旅程沒有收尾", () -> !fault.rejectedTicks.isEmpty()
                    && !journal.records().containsKey(sid) && !journal.flushedRecords().containsKey(sid) && !spaces(f).containsKey(sid), state, () -> {
                int rejected = fault.rejectedTicks.size();
                c.assertTrue(failTicks > 0 ? new LinkedHashSet<>(fault.rejectedTicks).size() >= 2 : rejected == failHits,
                        "S5_FIXTURE（" + label + "）：注入的次數與預期不符：" + state.get());
                c.assertTrue(player.getServerWorld() == c.getWorld() && ChamberOccupantService.contains(ChamberGeometry.interiorBox(f.frame), player.getBoundingBox()),
                        "S5_NOT_RETURNED（" + label + "）：玩家要被送回原艙內：" + state.get());
                await(c, step, c.getTick() + 1, "S5_NO_REDEPARTURE（" + label + "）：收尾之後原艙沒有再出發", () -> f.activeReady() && !f.record().sessionUuid().equals(sid),
                        () -> "record=" + f.record() + " " + state.get(), () -> f.trustedTeardown((int) c.getTick() + 1, () -> finish(c, f, fault, label), hooks));
            });
        });
    }

    /** 最後斷電收尾之後：這趟用過的 slot（含換頁新保留的）都已歸還，沒有留在保護範圍裡。 */
    private static void finish(TestContext c, M2CorridorGameTests.NativeEntry f, Fault fault, String label) {
        var held = (Map<?, ?>) M4CandidateTestAccess.get(f.pages, "protectedLeases");
        c.assertTrue(!fault.slots.isEmpty() && fault.slots.stream().noneMatch(held::containsKey) && !spaces(f).containsKey(fault.sid),
                "S5_LEASE_NOT_RELEASED（" + label + "）：這趟的 slot " + fault.slots + " 要全部歸還：仍受保護的 slot=" + held.keySet());
        c.complete();
    }

    private static Map<?, ?> spaces(M2CorridorGameTests.NativeEntry f) { return (Map<?, ?>) M4CandidateTestAccess.get(f.pages, "spaces"); }

    private static String text(SessionRecoveryRecord record) { return record == null ? "none" : record.state() + "/leases=" + record.spaceLeases().size(); }

    /** 從 {@code tick} 起每個 test tick 判斷 {@code condition}，成立時執行 {@code then}；60 秒內不成立以 {@code marker} 與 {@code diagnostics} 失敗（時限比照既有換頁案的有限等待）。 */
    private static void await(TestContext c, Function<Runnable, Runnable> step, long tick, String marker, BooleanSupplier condition, Supplier<String> diagnostics, Runnable then) {
        await(c, step, tick, System.nanoTime() + TimeUnit.SECONDS.toNanos(60), marker, condition, diagnostics, then);
    }

    private static void await(TestContext c, Function<Runnable, Runnable> step, long tick, long deadline, String marker, BooleanSupplier condition,
            Supplier<String> diagnostics, Runnable then) {
        c.runAtTick(tick, step.apply(() -> {
            if (condition.getAsBoolean()) then.run();
            else if (tick >= 90000 || System.nanoTime() >= deadline) throw new GameTestException(marker + "：" + diagnostics.get());
            else await(c, step, tick + 1, deadline, marker, condition, diagnostics, then);
        }));
    }

    /**
     * journal flush 開頭的探針：這趟旅程第一次出現「current 的租約比 flushed 多」（換頁的那一次寫出）之後開始計數，前 {@code failHits} 次、或從那個 server tick 起
     * {@code failTicks} 個 tick 內的每一次寫出，都以 I/O 例外失敗。{@code slots} 是這趟旅程寫出過的全部 slot。
     */
    private static final class Fault implements Consumer<SessionRecoveryState> {
        private final MinecraftServer server;
        private final UUID sid;
        private final int failHits, failTicks;
        private int firstTick = -1, hits;
        final java.util.List<Integer> rejectedTicks = new java.util.ArrayList<>();
        final Set<Integer> slots = new LinkedHashSet<>();

        Fault(MinecraftServer server, UUID sid, int failHits, int failTicks) { this.server = server; this.sid = sid; this.failHits = failHits; this.failTicks = failTicks; }

        @Override public void accept(SessionRecoveryState journal) {
            var current = journal.records().get(sid);
            var flushed = journal.flushedRecords().get(sid);
            if (current != null) current.spaceLeases().forEach(lease -> slots.add(lease.slotId()));
            if (firstTick < 0) {
                if (current == null || flushed == null || current.spaceLeases().size() <= flushed.spaceLeases().size()) return;
                firstTick = server.getTicks();
            }
            hits++;
            if (failTicks > 0 ? server.getTicks() < firstTick + failTicks : hits <= failHits) {
                rejectedTicks.add(server.getTicks());
                throw new UncheckedIOException(new IOException("S5 GameTest 受控：換頁之後的 journal 寫出失敗"));
            }
        }
    }
}
