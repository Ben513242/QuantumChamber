package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.G1StatusGameTests.doors;
import static dev.quantumchamber.gametest.G1StatusGameTests.idleOpenReport;
import static dev.quantumchamber.gametest.G1StatusGameTests.outsideLookingAtController;
import static dev.quantumchamber.gametest.G1StatusGameTests.record;
import static dev.quantumchamber.gametest.G1StatusGameTests.registeredOrigin;
import static dev.quantumchamber.gametest.G1StatusGameTests.replies;
import static dev.quantumchamber.gametest.G1StatusGameTests.s;
import static dev.quantumchamber.gametest.G1StatusGameTests.statusAsSelf;
import static dev.quantumchamber.gametest.G1StatusGameTests.witness;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberSessionGateway;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.collapse.DepartureRootCheck;
import dev.quantumchamber.corridor.SessionSpaceProtection;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.status.ChamberStatusReaderFixture;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * G1 R2 的 default run GameTest：拿望遠鏡右鍵控制器（spec 3.2、3.3；9.1 的 V04、V08、V09、V11 右鍵路徑、V12，與走廊入口艙）。
 * <ul>
 * <li>右鍵一律走原版 {@code player.interactionManager.interactBlock}（讀碼勘誤第 5 點）：直接呼叫 {@code onUse} 的 helper 會繞過 {@code onUseWithItem}。
 *     它不經網路層，所以觸及距離與出生點保護（{@code canPlayerModifyAt}）不在這裡驗。</li>
 * <li>原艙的佈置、看著控制器的玩家、回覆的讀法與前後比較共用 {@link G1StatusGameTests}（同 package）。</li>
 * <li>每案獨立 batch：節流與讀取替換點是全域的。V12 開真的旅程（{@link M2CorridorGameTests.NativeEntry}），不配置宇宙、不碰 catalog。</li>
 * </ul>
 */
public final class G1SpyglassGameTests implements FabricGameTest {

    // ---------------------------------------------------------------- 小工具

    /** 一次右鍵：原版的回傳與這次收到的狀態回覆（{@link G1StatusGameTests#replies}）。 */
    private record Click(ActionResult result, List<String> replies) { }

    /** 先讀掉之前的封包，以 {@code hand} 右鍵 {@code world} 裡 {@code frame} 的控制器（原版 {@code interactBlock}，打在朝外那一面）。 */
    private static Click click(ConnectedGameTestPlayer connection, ServerWorld world, ChamberFrame frame, Hand hand) {
        connection.drainOutbound(Object.class);
        var player = connection.player();
        var pos = frame.controllerPos();
        var result = player.interactionManager.interactBlock(player, world, player.getStackInHand(hand), hand,
                new BlockHitResult(Vec3d.ofCenter(pos), frame.outwardFacing(), pos, false));
        return new Click(result, replies(connection));
    }

    private static void holdSpyglass(ConnectedGameTestPlayer connection) {
        connection.player().setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.SPYGLASS));
    }

    /** 門全開回 true、全關回 false，混著回 null。 */
    private static Boolean doorsOpen(ServerWorld world, ChamberFrame frame) {
        Boolean open = null;
        for (var pos : ChamberGeometry.bulkheadPositions(frame)) {
            boolean cell = world.getBlockState(pos).get(QuantumBulkheadBlock.OPEN);
            if (open == null) open = cell;
            else if (open != cell) return null;
        }
        return open;
    }

    private static boolean enabled(ServerWorld world, ChamberFrame frame) {
        return record(world, frame).orElseThrow().enabled();
    }

    // ---------------------------------------------------------------- V04、D-1

    /**
     * V04（右鍵入口）：主手拿望遠鏡、不蹲下右鍵原艙控制器，回「已處理」，聊天欄收到完整報告。同一個 tick 前後比較的清單和指令入口的 V04 相同（{@link G1StatusGameTests#witness}：
     * 門、控制器方塊與燈號、block entity 的各欄、比較器、登記紀錄、旅程狀態、出發被拒的紀錄、{@code DepartureRootCheck} 的票、排除 UNKNOWN 之後的各類票、周圍 chunk 的載入），
     * 查看之後 {@code DepartureRootCheck} 的票數是 0。
     * <p>佈置同指令入口的 V04：先拿掉控制器上方的紅石塊、不通知鄰格，快取仍是有電、實際已經沒電；右鍵若誤走開門或供電協調，門、電位、狀態與燈號都會變。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_spyglass_changes_nothing")
    public void spyglass_reports_and_changes_nothing(TestContext context) {
        var world = context.getWorld();
        var origin = registeredOrigin(context);
        var frame = origin.frame();
        var pos = frame.controllerPos();
        var connection = outsideLookingAtController(context, frame);
        try {
            holdSpyglass(connection);
            world.setBlockState(pos.up(), Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
            context.assertTrue(origin.controller().wasPowered() && !world.isReceivingRedstonePower(pos),
                    "G1_SPYGLASS_UNCHANGED_SETUP：快取應該仍是有電、實際沒電");
            var before = witness(world, frame, origin.controller());
            var click = click(connection, world, frame, Hand.MAIN_HAND);
            var after = witness(world, frame, origin.controller());
            context.assertTrue(click.result().isAccepted(), "G1_SPYGLASS_ACCEPTED：拿望遠鏡右鍵應該回「已處理」：" + click.result());
            context.assertTrue(click.replies().equals(idleOpenReport()), "G1_SPYGLASS_REPLIED：聊天欄應該收到完整報告：" + click.replies());
            context.assertTrue(before.equals(after), "G1_SPYGLASS_UNCHANGED：右鍵查看前後不同：\n before=" + before + "\n after=" + after);
            int rootCheckTickets = DepartureRootCheck.tickets(world.getServer());
            context.assertTrue(rootCheckTickets == 0, "G1_SPYGLASS_ROOT_CHECK_TICKETS：查看之後 DepartureRootCheck 的票數應該是 0：" + rootCheckTickets);
        } finally {
            connection.close();
        }
        context.complete();
    }

    /** spec D-1：同一個狀態下，拿望遠鏡右鍵與 {@code /quantumchamber status} 的報告逐行相同（而且不是空的）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_spyglass_matches_command")
    public void spyglass_matches_command(TestContext context) {
        var world = context.getWorld();
        var origin = registeredOrigin(context);
        var connection = outsideLookingAtController(context, origin.frame());
        try {
            holdSpyglass(connection);
            var spyglass = click(connection, world, origin.frame(), Hand.MAIN_HAND).replies();
            var command = statusAsSelf(connection);
            context.assertTrue(spyglass.equals(command) && command.equals(idleOpenReport()),
                    "G1_SPYGLASS_MATCHES_COMMAND：兩個入口的報告應該逐行相同：\n spyglass=" + spyglass + "\n command=" + command);
        } finally {
            connection.close();
        }
        context.complete();
    }

    // ---------------------------------------------------------------- V08：節流

    /** V08 按住右鍵的那幾次（原版按住時每 4 ticks 送一次互動）：第 5～25 tick。最後兩次（21、25）距離第一份已經 20 ticks 以上。 */
    private static final int HOLD_FIRST = 5, HOLD_LAST = 25, HOLD_STEP = 4;

    /**
     * V08（spec 3.3、D-6；使用者 2026-12-18 裁示「被擋下的右鍵也重新計時：按住不放只會收到第一份，放開 1 秒以上再點才會收到下一份」）：
     * <ol>
     * <li>第 1 tick 右鍵收到報告，同一個 tick 再右鍵沒有。</li>
     * <li>模擬按住：第 5～25 tick 每 4 ticks 右鍵一次，都沒有報告。第 21、25 tick 距離第一份已經 20 ticks 以上，只算上一份的話這裡會再送，所以這段證明被擋下的右鍵也重新計時。</li>
     * <li>停手：第 44 tick（距離最後一次右鍵 19 ticks）仍沒有；第 64 tick（距離第 44 tick 那次 20 ticks）收到第二份。</li>
     * <li>指令連打兩次收到兩份（指令不節流）。</li>
     * </ol>
     * 每次右鍵都回「已處理」、門不動。每兩次右鍵的間隔以 server tick 實測並斷言，排程沒對上時直接失敗。換另一座控制器立刻送（只記最後一座）由 JUnit {@code StatusClickThrottleTest} 驗。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_spyglass_throttle")
    public void spyglass_throttles_within_one_second(TestContext context) {
        var world = context.getWorld();
        var server = world.getServer();
        var origin = registeredOrigin(context);
        var frame = origin.frame();
        var connection = outsideLookingAtController(context, frame);
        holdSpyglass(connection);
        var doors = doors(world, frame);
        int[] last = new int[1];
        context.runAtTick(1, () -> closeOnFailure(connection, () -> {
            last[0] = server.getTicks();
            var report = click(connection, world, frame, Hand.MAIN_HAND);
            var again = click(connection, world, frame, Hand.MAIN_HAND);
            context.assertTrue(report.result().isAccepted() && report.replies().equals(idleOpenReport()),
                    "G1_SPYGLASS_THROTTLE_FIRST：第一次右鍵應該收到報告：" + report);
            context.assertTrue(again.result().isAccepted() && again.replies().isEmpty(), "G1_SPYGLASS_THROTTLE_SAME_TICK：同一個 tick 再右鍵不應該有報告：" + again);
            context.assertTrue(doors(world, frame).equals(doors), "G1_SPYGLASS_THROTTLE_DOORS_1：門不應該動");
        }));
        for (int tick = HOLD_FIRST; tick <= HOLD_LAST; tick += HOLD_STEP) {
            int at = tick;
            context.runAtTick(at, () -> closeOnFailure(connection, () -> {
                int gap = gap(server, last);
                var held = click(connection, world, frame, Hand.MAIN_HAND);
                context.assertTrue(gap == HOLD_STEP, "G1_SPYGLASS_THROTTLE_SCHEDULE_HOLD：按住的右鍵應該每 4 ticks 一次（第 " + at + " tick）：" + gap);
                context.assertTrue(held.result().isAccepted() && held.replies().isEmpty(),
                        "G1_SPYGLASS_THROTTLE_HOLD：按住時（第 " + at + " tick）不應該有報告：" + held);
                context.assertTrue(doors(world, frame).equals(doors), "G1_SPYGLASS_THROTTLE_DOORS_HOLD：門不應該動（第 " + at + " tick）");
            }));
        }
        context.runAtTick(HOLD_LAST + 19, () -> closeOnFailure(connection, () -> {
            int gap = gap(server, last);
            var blocked = click(connection, world, frame, Hand.MAIN_HAND);
            context.assertTrue(gap == 19, "G1_SPYGLASS_THROTTLE_SCHEDULE_19：應該在最後一次右鍵之後 19 ticks：" + gap);
            context.assertTrue(blocked.result().isAccepted() && blocked.replies().isEmpty(),
                    "G1_SPYGLASS_THROTTLE_WITHIN：距離最後一次右鍵 19 ticks 不應該有報告：" + blocked);
            context.assertTrue(doors(world, frame).equals(doors), "G1_SPYGLASS_THROTTLE_DOORS_19：門不應該動");
        }));
        context.runAtTick(HOLD_LAST + 19 + 20, () -> {
            closeOnFailure(connection, () -> {
                int gap = gap(server, last);
                var second = click(connection, world, frame, Hand.MAIN_HAND);
                context.assertTrue(gap == 20, "G1_SPYGLASS_THROTTLE_SCHEDULE_20：應該在最後一次右鍵（被擋的那次）之後 20 ticks：" + gap);
                context.assertTrue(second.result().isAccepted() && second.replies().equals(idleOpenReport()),
                        "G1_SPYGLASS_THROTTLE_AFTER：距離最後一次右鍵 20 ticks 應該收到第二份報告：" + second);
                context.assertTrue(doors(world, frame).equals(doors), "G1_SPYGLASS_THROTTLE_DOORS_20：門不應該動");
                var command1 = statusAsSelf(connection);
                var command2 = statusAsSelf(connection);
                context.assertTrue(command1.equals(idleOpenReport()) && command2.equals(idleOpenReport()),
                        "G1_SPYGLASS_THROTTLE_COMMAND：指令連打兩次應該收到兩份：" + command1 + " " + command2);
            });
            connection.close();
            context.complete();
        });
    }

    /** 距離上一次右鍵的 server tick 數，並把這一次記成上一次。 */
    private static int gap(net.minecraft.server.MinecraftServer server, int[] last) {
        int now = server.getTicks();
        int gap = now - last[0];
        last[0] = now;
        return gap;
    }

    /** 排在之後 tick 的步驟：失敗時先關掉玩家連線再丟出（不讓玩家留到後面的 batch）。 */
    private static void closeOnFailure(ConnectedGameTestPlayer connection, Runnable step) {
        try {
            step.run();
        } catch (RuntimeException | Error failure) {
            connection.close();
            throw failure;
        }
    }

    // ---------------------------------------------------------------- V09：回歸

    /** V09：主手拿木棍（不是望遠鏡）右鍵，照舊開關門（佈置的門開著，右鍵之後全關），沒有狀態報告。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_spyglass_stick_toggles")
    public void stick_still_toggles_door(TestContext context) {
        var world = context.getWorld();
        var origin = registeredOrigin(context);
        var frame = origin.frame();
        var connection = outsideLookingAtController(context, frame);
        try {
            connection.player().setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.STICK));
            var before = doorsOpen(world, frame);
            var click = click(connection, world, frame, Hand.MAIN_HAND);
            var after = doorsOpen(world, frame);
            context.assertTrue(Boolean.TRUE.equals(before), "G1_SPYGLASS_STICK_SETUP：佈置的門應該全開：" + before);
            context.assertTrue(click.result().isAccepted() && Boolean.FALSE.equals(after),
                    "G1_SPYGLASS_STICK_TOGGLES：拿木棍右鍵應該照舊關門：result=" + click.result() + " after=" + after);
            context.assertTrue(click.replies().isEmpty(), "G1_SPYGLASS_STICK_NO_REPORT：拿木棍不應該有狀態報告：" + click.replies());
        } finally {
            connection.close();
        }
        context.complete();
    }

    /** V09：雙手空手、蹲下右鍵，照舊切換啟用（啟用 → 停用），沒有狀態報告。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_spyglass_empty_sneak")
    public void empty_sneak_still_toggles_enabled(TestContext context) {
        var world = context.getWorld();
        var origin = registeredOrigin(context);
        var frame = origin.frame();
        var connection = outsideLookingAtController(context, frame);
        try {
            var player = connection.player();
            player.setSneaking(true);
            boolean before = enabled(world, frame);
            var click = click(connection, world, frame, Hand.MAIN_HAND);
            boolean after = enabled(world, frame);
            context.assertTrue(before && click.result().isAccepted() && !after,
                    "G1_SPYGLASS_EMPTY_SNEAK_TOGGLES：雙手空手蹲下右鍵應該照舊停用：before=" + before + " result=" + click.result() + " after=" + after);
            context.assertTrue(click.replies().isEmpty(), "G1_SPYGLASS_EMPTY_SNEAK_NO_REPORT：不應該有狀態報告：" + click.replies());
        } finally {
            connection.close();
        }
        context.complete();
    }

    /**
     * V09：主手空手、副手拿望遠鏡。(a) 主手那次互動照舊開關門（全開 → 全關），沒有報告；(b) 再明確送一次副手的互動（原版 client 在主手已處理時不會送，這裡模擬改過的
     * client）：沒有報告、門不動。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_spyglass_offhand")
    public void offhand_spyglass_main_hand_toggles_door(TestContext context) {
        var world = context.getWorld();
        var origin = registeredOrigin(context);
        var frame = origin.frame();
        var connection = outsideLookingAtController(context, frame);
        try {
            connection.player().setStackInHand(Hand.OFF_HAND, new ItemStack(Items.SPYGLASS));
            var before = doorsOpen(world, frame);
            var main = click(connection, world, frame, Hand.MAIN_HAND);
            var afterMain = doors(world, frame);
            var afterMainOpen = doorsOpen(world, frame);
            var off = click(connection, world, frame, Hand.OFF_HAND);
            context.assertTrue(Boolean.TRUE.equals(before), "G1_SPYGLASS_OFFHAND_SETUP：佈置的門應該全開：" + before);
            context.assertTrue(main.result().isAccepted() && Boolean.FALSE.equals(afterMainOpen) && main.replies().isEmpty(),
                    "G1_SPYGLASS_OFFHAND_MAIN：主手空手的互動應該照舊關門、沒有報告：result=" + main.result() + " after=" + afterMainOpen + " " + main.replies());
            context.assertTrue(off.replies().isEmpty() && doors(world, frame).equals(afterMain),
                    "G1_SPYGLASS_OFFHAND_OFF：副手望遠鏡的互動不應該有報告、門不動：result=" + off.result() + " " + off.replies());
        } finally {
            connection.close();
        }
        context.complete();
    }

    /** V09：蹲下、主手拿望遠鏡右鍵：原版直接用望遠鏡、不呼叫方塊，不切換啟用、門不動、沒有報告。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_spyglass_sneak")
    public void sneak_spyglass_does_nothing(TestContext context) {
        var world = context.getWorld();
        var origin = registeredOrigin(context);
        var frame = origin.frame();
        var connection = outsideLookingAtController(context, frame);
        try {
            holdSpyglass(connection);
            connection.player().setSneaking(true);
            var doors = doors(world, frame);
            boolean before = enabled(world, frame);
            var click = click(connection, world, frame, Hand.MAIN_HAND);
            context.assertTrue(before && enabled(world, frame), "G1_SPYGLASS_SNEAK_ENABLED：蹲下拿望遠鏡不應該切換啟用");
            context.assertTrue(doors(world, frame).equals(doors), "G1_SPYGLASS_SNEAK_DOORS：蹲下拿望遠鏡門不應該動");
            context.assertTrue(click.replies().isEmpty(), "G1_SPYGLASS_SNEAK_NO_REPORT：蹲下拿望遠鏡不應該有報告：result=" + click.result() + " " + click.replies());
        } finally {
            connection.close();
        }
        context.complete();
    }

    // ---------------------------------------------------------------- V11：讀取丟例外（右鍵路徑）

    /**
     * V11（右鍵路徑）：testmod 把讀取換成丟例外的，拿望遠鏡右鍵：例外不傳出 {@code interactBlock}（回「已處理」），玩家只收到一行 {@code error.unreadable}，門不動。
     * 不分辨是哪一層接住（port 實作的最外層或 {@code report} 裡面）。還原之後用指令確認照常回報告（右鍵還在節流窗口內）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_spyglass_reader_failure")
    public void spyglass_survives_reader_failure(TestContext context) {
        var world = context.getWorld();
        var origin = registeredOrigin(context);
        var frame = origin.frame();
        var connection = outsideLookingAtController(context, frame);
        try {
            holdSpyglass(connection);
            var doors = doors(world, frame);
            Click failed;
            ChamberStatusReaderFixture.failing();
            try {
                failed = click(connection, world, frame, Hand.MAIN_HAND);
            } finally {
                ChamberStatusReaderFixture.restore();
            }
            context.assertTrue(failed.result().isAccepted() && failed.replies().equals(List.of(s("error.unreadable"))),
                    "G1_SPYGLASS_UNREADABLE：讀取丟例外時應該回「已處理」、只回一行 error.unreadable：" + failed);
            context.assertTrue(doors(world, frame).equals(doors), "G1_SPYGLASS_UNREADABLE_DOORS：門不應該動");
            var recovered = statusAsSelf(connection);
            context.assertTrue(recovered.equals(idleOpenReport()), "G1_SPYGLASS_UNREADABLE_RESTORED：還原之後應該照常回報告：" + recovered);
        } finally {
            ChamberStatusReaderFixture.restore();
            connection.close();
        }
        context.complete();
    }

    // ---------------------------------------------------------------- V12＋走廊入口艙：真的旅程

    /** 等待真入場的上限（牆鐘；同 {@code M2CorridorGameTests.when} 的 60 秒）。 */
    private static final long TRIP_WAIT_NANOS = 60_000_000_000L;

    /**
     * V12（spec 3.2「旅程中…不結束旅程」、第 13 節第 16 點）與走廊入口艙（spec 3.2、4.4）：用 {@code NativeEntry} 開真的旅程（一位有藥效的參與者、門關著、拉桿供電），
     * 等到走廊入場完成（{@code activeReady}）之後，同一個 tick：
     * <ol>
     * <li>艙外的 {@code operator} 主手拿望遠鏡右鍵原艙控制器：回「已處理」；旅程狀態（{@code localPresence}）、journal 的 session 與狀態、原艙的門都不變；
     *     報告是 5 行，「出發」行寫「旅程進行中」。</li>
     * <li>參與者在走廊裡主手拿望遠鏡右鍵入口艙的控制器：回「已處理」，只收到一行 {@code corridor}，入口門不變。各斷言抓的是：
     *     <ul>
     *     <li>誤走 {@code onUse}（呼叫 {@code tryToggle}）：新的旅程都是左右模式，{@code tryToggle} 回 {@code changed=false}，{@code onUse} 回 FAIL，原版接著用望遠鏡的
     *         {@code useOnBlock}（PASS），由 {@code entranceClick.result().isAccepted()} 抓到。{@code tryToggle} 的回覆是 actionbar，{@code replies} 看不到；
     *         入口正門本來就拒絕切換，「入口門不變」也抓不到。所以 {@code isAccepted()} 不能拿掉。</li>
     *     <li>「只有一行 {@code corridor}」：port 沒呼叫，或讀取沒走走廊分支。</li>
     *     </ul></li>
     * </ol>
     * 之後照 M2 的做法斷電返還（{@code trustedTeardown}）。等待逾時或步驟失敗時走 {@code NativeEntry} 的正式失敗收尾，收尾之後才丟出原錯。等待的上限是牆鐘 60 秒或第 90000 tick，
     * 先到的為準（同 {@code M2CorridorGameTests.whenUntil}；default run 的 tick 不受 20 TPS 限制，可能比牆鐘先到）。{@code tickLimit} 照 M2 真入場案的 100000，
     * 第 90000 tick 逾時之後還留給失敗收尾（它自己以 min(99000, startTick＋20000) 為上限）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_spyglass_trip", tickLimit = 100000)
    public void spyglass_during_trip_keeps_trip(TestContext context) {
        if (!NativeCheckpointCases.begin(context)) return;
        var fixture = new M2CorridorGameTests.NativeEntry(context, 1);
        var world = context.getWorld();
        context.waitAndRun(2, fixture::power);
        whenReady(context, 3, System.nanoTime() + TRIP_WAIT_NANOS, fixture::activeReady, tick -> {
            var sid = fixture.record().sessionUuid();
            // 1. 艙外的 operator 拿望遠鏡右鍵原艙控制器
            var operator = fixture.operator;
            var originPos = fixture.frame.controllerPos();
            var presenceBefore = ChamberSessions.localPresence(world, originPos);
            var stateBefore = fixture.record().state();
            var originDoors = doors(world, fixture.frame);
            holdSpyglass(operator);
            Click originClick;
            try {
                originClick = click(operator, world, fixture.frame, Hand.MAIN_HAND);
            } finally {
                operator.player().setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
            }
            var presenceAfter = ChamberSessions.localPresence(world, originPos);
            var recordAfter = fixture.record();
            // 2. 參與者在走廊裡拿望遠鏡右鍵入口艙的控制器
            var participant = fixture.players.getFirst();
            var entrance = fixture.pages.entrance(sid);
            var entranceBefore = blocks(fixture.target, entrance);
            boolean entranceProtected = SessionSpaceProtection.isProtected(fixture.target, entrance.controllerPos());
            boolean inCorridor = participant.player().getServerWorld() == fixture.target;
            var held = participant.player().getMainHandStack().copy();
            holdSpyglass(participant);
            Click entranceClick;
            try {
                entranceClick = click(participant, fixture.target, entrance, Hand.MAIN_HAND);
            } finally {
                participant.player().setStackInHand(Hand.MAIN_HAND, held);
            }
            var entranceAfter = blocks(fixture.target, entrance);

            context.assertTrue(presenceBefore != ChamberSessionGateway.Presence.NONE && stateBefore != null,
                    "G1_SPYGLASS_TRIP_SETUP：應該在旅程中：presence=" + presenceBefore + " state=" + stateBefore);
            context.assertTrue(originClick.result().isAccepted(), "G1_SPYGLASS_TRIP_ACCEPTED：旅程中拿望遠鏡右鍵應該回「已處理」：" + originClick.result());
            context.assertTrue(presenceAfter == presenceBefore && recordAfter != null && recordAfter.sessionUuid().equals(sid) && recordAfter.state() == stateBefore,
                    "G1_SPYGLASS_TRIP_KEPT：旅程不應該結束：presence " + presenceBefore + "→" + presenceAfter + " state " + stateBefore + "→"
                            + (recordAfter == null ? "ABSENT" : recordAfter.state() + " sid=" + recordAfter.sessionUuid()));
            context.assertTrue(doors(world, fixture.frame).equals(originDoors), "G1_SPYGLASS_TRIP_DOORS：原艙的門不應該動");
            var report = originClick.replies();
            context.assertTrue(report.size() == 5 && report.get(0).equals(s("title")) && report.get(4).equals(s("depart.trip")),
                    "G1_SPYGLASS_TRIP_REPORT：報告的「出發」行應該寫旅程進行中：" + report);
            context.assertTrue(entranceProtected && inCorridor, "G1_SPYGLASS_CORRIDOR_SETUP：入口艙應該在走廊保護範圍內、參與者在走廊裡：protected="
                    + entranceProtected + " inCorridor=" + inCorridor);
            context.assertTrue(entranceClick.result().isAccepted() && entranceClick.replies().equals(List.of(s("corridor"))),
                    "G1_SPYGLASS_CORRIDOR：入口艙應該只回一行 corridor：result=" + entranceClick.result() + " " + entranceClick.replies());
            context.assertTrue(entranceAfter.equals(entranceBefore), "G1_SPYGLASS_CORRIDOR_DOORS：入口門不應該動");
            fixture.trustedTeardown(tick + 1, context::complete);
        });
    }

    /** 入口艙的控制器與 25 格正門（先確認真的是控制器與艙門，比較才有意義）。 */
    private static Map<BlockPos, BlockState> blocks(ServerWorld world, ChamberFrame frame) {
        var blocks = new HashMap<BlockPos, BlockState>();
        var controller = world.getBlockState(frame.controllerPos());
        if (!controller.isOf(ModBlocks.CHAMBER_CONTROLLER)) throw new GameTestException("G1_SPYGLASS_CORRIDOR_FIXTURE：入口艙的控制器位置不是控制器：" + controller);
        blocks.put(frame.controllerPos(), controller);
        for (var pos : ChamberGeometry.bulkheadPositions(frame)) {
            var state = world.getBlockState(pos);
            if (!state.isOf(ModBlocks.QUANTUM_BULKHEAD)) throw new GameTestException("G1_SPYGLASS_CORRIDOR_FIXTURE：入口正門不是艙門：" + pos + " " + state);
            blocks.put(pos, state);
        }
        return blocks;
    }

    /** 等待的 tick 上限（同 {@code M2CorridorGameTests.whenUntil} 的 90000），留 tick 給失敗收尾。 */
    private static final int TRIP_WAIT_TICKS = 90000;

    /**
     * 有界等待（比照 {@code M2CorridorGameTests.whenUntil}）：條件成立時執行 {@code ready}；{@code ready} 丟出時走 {@code NativeEntry} 的正式失敗收尾（這座艙還有 session 時先斷電返還，
     * 收尾之後才丟出原錯）。逾時（牆鐘 {@code deadline} 或第 {@value #TRIP_WAIT_TICKS} tick，先到的為準）也走同一條收尾。
     */
    private static void whenReady(TestContext context, int tick, long deadline, BooleanSupplier condition, IntConsumer ready) {
        context.runAtTick(tick, () -> {
            if (condition.getAsBoolean()) {
                try {
                    ready.accept(tick);
                } catch (RuntimeException failure) {
                    M2CorridorGameTests.NativeEntry.failAfterCallbackCleanup(context, tick, failure);
                }
                return;
            }
            if (tick >= TRIP_WAIT_TICKS || System.nanoTime() >= deadline) {
                M2CorridorGameTests.NativeEntry.failAfterTimeoutCleanup(context, tick,
                        new GameTestException("G1_SPYGLASS_TRIP_TIMEOUT：等不到走廊入場完成（activeReady）"));
                return;
            }
            whenReady(context, tick + 1, deadline, condition, ready);
        });
    }
}
