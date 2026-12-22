package dev.quantumchamber.gametest;

import com.sun.jna.Platform;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.corridor.CorridorGeometry;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.corridor.SlotAllocator;
import dev.quantumchamber.superposition.SessionState;
import java.util.ArrayList;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * 1.4.0 W1：等待走廊空間的隊伍，已經出現的門照常可以選。防的風險：等待提示說門不受影響，實際點下去卻選不了，隊伍只能等到藥效結束。
 * 放在 M4 選門的 run（{@code m4_normal_}）：真的選門需要一般世界的來源與暫停塌縮（比照 {@code M4CandidateDoorGameTests}），default run 沒有這個環境。只在 Windows 跑（同那一組）。
 */
public final class CorridorWaitDoorGameTests implements FabricGameTest {
    /**
     * 兩人一隊入場、358 扇門都發布之後，測試把走廊其餘的額度占到放不下跨兩頁的空間，一人走到下一頁：隊伍在等待（原映射、一份空間）。
     * 另一人點第 1 站的門：互動被接受、收到「已鎖定」提示，那一趟變成 MEASURED、兩人都還在走廊；再過 20 ticks 仍然如此（沒有被送回，也沒有再去換頁）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m4_normal_w1_wait_then_select", tickLimit = 100000)
    public void team_waiting_for_corridor_space_can_still_select_a_door_windows(TestContext c) {
        var name = "team_waiting_for_corridor_space_can_still_select_a_door_windows";
        if (!Platform.isWindows()) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("平台略過：{} 只在 Windows 跑（_windows 案例）", name);
            c.complete();
            return;
        }
        c.assertTrue(Boolean.getBoolean("quantumchamber.gametest.m4NormalOnly"), "M4_NORMAL_SCOPE：必須使用 normal 專用 run");
        M4PerTestUniverseProbe.begin(c, name);
        var f = new M2CorridorGameTests.NativeEntry(c, 2, Direction.NORTH);
        var filler = new ArrayList<Integer>();
        SlotAllocator[] allocator = { null };
        Runnable free = () -> { if (allocator[0] != null) { filler.forEach(allocator[0]::release); filler.clear(); } };
        c.waitAndRun(2, f::power);
        until(c, f, free, 3, System.nanoTime() + 60_000_000_000L, "W1_FIXTURE：入場並發布 358 扇門",
                () -> f.activeReady() && f.pages.selectableDoors(f.record().sessionUuid()).size() == 358, () -> {
            var sid = f.record().sessionUuid();
            M5TestHooks.suspendCollapse(sid);
            var mapping = f.pages.currentMappings(sid);
            var view = mapping.instances().getFirst();
            allocator[0] = (SlotAllocator) M4CandidateTestAccess.get(f.pages, "allocator");
            fill(c, allocator[0], view.bounds(), filler);
            f.players.forEach(CorridorWaitDoorGameTests::keys);
            M2CorridorGameTests.walkNative(f, f.players.get(1).player(), 96.5);
            hold(c, f, free, 30, () -> {
                var waiting = f.record();
                c.assertTrue(waiting.state() == SessionState.SUPERPOSITION && waiting.spaceLeases().size() == 1 && f.pages.currentMappings(sid).equals(mapping),
                        "W1_FIXTURE：選門之前隊伍在等待走廊空間（原映射、一份空間）：" + waiting.state() + " leases=" + waiting.spaceLeases().size());
                var door = cell(view, new DoorKey(sid, 1, DoorKey.DoorWallSide.NEGATIVE_LATERAL), 1, 1);
                var result = M5GameTestSupport.interact(f.target, door, f.players.getFirst().player());
                var selected = f.record();
                var message = keys(f.players.getFirst());
                c.assertTrue(result.isAccepted() && selected.state() == SessionState.MEASURED && selected.candidateSelection().isPresent()
                                && message.contains("message.quantumchamber.candidate.selected"),
                        "W1_DOOR_NOT_SELECTED：等待走廊空間時點門，選門要成立：result=" + result + " state=" + selected.state() + " actionbar=" + message);
                hold(c, f, free, 20, () -> {
                    c.assertTrue(f.record().equals(selected) && f.pages.currentMappings(sid).equals(mapping)
                                    && f.players.stream().allMatch(p -> p.player().getServerWorld() == f.target),
                            "W1_DOOR_SELECTION_LOST：選門之後那一趟維持 MEASURED、原映射，兩人都還在走廊：" + f.record().state());
                    free.run();
                    M4CandidateTestAccess.resetMeasuredForTeardown(f.server, f.pages, sid);
                    f.trustedTeardown(Math.toIntExact(c.getTick() + 1), () -> M4PerTestUniverseProbe.complete(c));
                });
            });
        });
    }

    /** 把走廊其餘的額度占到「一份跨兩頁的空間配不到」：先放一頁大小的占位到放不下，拿掉最後一個，再用 7×7 的小占位補到跨兩頁的配不到。 */
    private static void fill(TestContext c, SlotAllocator allocator, BlockBox held, ArrayList<Integer> filler) {
        // 朝北的艙走廊沿 X：一頁的空間是 1440×7×7，跨兩頁的往任一端多 96 格。
        boolean alongX = held.getBlockCountX() > 7;
        int half = alongX ? held.getBlockCountX() : held.getBlockCountZ();
        var onePage = alongX ? new BlockBox(0, 0, 0, half - 1, 6, 6) : new BlockBox(0, 0, 0, 6, 6, half - 1);
        var twoPages = alongX ? new BlockBox(0, 0, 0, half + 95, 6, 6) : new BlockBox(0, 0, 0, 6, 6, half + 95);
        var small = new BlockBox(0, 0, 0, 6, 6, 6);
        Predicate<BlockBox> fits = box -> {
            var trial = allocator.reserve(box);
            trial.ifPresent(lease -> allocator.release(lease.slotId()));
            return trial.isPresent();
        };
        while (true) {
            var lease = allocator.reserve(onePage);
            if (lease.isEmpty()) break;
            filler.add(lease.get().slotId());
        }
        allocator.release(filler.removeLast());
        while (fits.test(twoPages)) filler.add(allocator.reserve(small).orElseThrow(() -> new GameTestException("W1_FIXTURE：小占位配不到")).slotId());
    }

    /** 門上第 {@code y}、{@code offset} 格（同 {@code M4CandidateDoorGameTests.cell}）。 */
    private static BlockPos cell(CorridorPageManager.MappingView view, DoorKey key, int y, int offset) {
        var frame = new ChamberFrame(view.localBlockOrigin().offset(view.outwardFacing().rotateYCounterclockwise(), 3).up(6), view.outwardFacing());
        return CorridorGeometry.block(frame, key.wallSide() == DoorKey.DoorWallSide.NEGATIVE_LATERAL ? 0 : 6, y,
                Math.toIntExact(key.logicalStationIndex() * 8 + offset - view.logicalAnchorBlock()));
    }

    private static java.util.List<String> keys(ConnectedGameTestPlayer player) {
        var keys = new ArrayList<String>();
        for (var packet : player.drainOutbound(GameMessageS2CPacket.class))
            if (packet.overlay() && packet.content().getContent() instanceof TranslatableTextContent text) keys.add(text.getKey());
        return keys;
    }

    private static void hold(TestContext c, M2CorridorGameTests.NativeEntry f, Runnable free, int ticks, Runnable then) {
        c.runAtTick(c.getTick() + ticks, guarded(f, free, then));
    }

    private static void until(TestContext c, M2CorridorGameTests.NativeEntry f, Runnable free, long tick, long deadline, String marker,
            java.util.function.BooleanSupplier condition, Runnable then) {
        c.runAtTick(tick, guarded(f, free, () -> {
            if (condition.getAsBoolean()) then.run();
            else if (System.nanoTime() >= deadline) throw new GameTestException(marker + "：逾時");
            else until(c, f, free, c.getTick() + 1, deadline, marker, condition, then);
        }));
    }

    /** 失敗時先歸還占位、解除選門、斷電，再丟出原本的失敗（比照 {@code M4CandidateDoorGameTests.selectionTeardown} 的失敗路徑）。 */
    private static Runnable guarded(M2CorridorGameTests.NativeEntry f, Runnable free, Runnable body) {
        return () -> {
            try { body.run(); }
            catch (RuntimeException | Error failure) {
                try {
                    free.run();
                    var record = f.record();
                    if (record != null) M4CandidateTestAccess.resetMeasuredForTeardown(f.server, f.pages, record.sessionUuid());
                    if (f.context.getWorld().isReceivingRedstonePower(f.frame.controllerPos())) f.power();
                } catch (RuntimeException | Error cleanup) { failure.addSuppressed(cleanup); }
                throw failure;
            }
        };
    }
}
