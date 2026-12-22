package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.corridor.SlotAllocator;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import java.util.ArrayList;
import java.util.TreeSet;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockBox;

/**
 * 1.4.0 W1：從投影艙出發的走廊，換頁配不到走廊空間時同樣留在原本的走廊等待，不回 B。防的風險：只有一般走廊改成等待，從投影艙出發的隊伍還是被無預警送回投影艙。
 */
public final class M7HomeCorridorWaitGameTests implements FabricGameTest {
    /** 一份只占一頁的走廊空間（1440×7）的相對範圍。 */
    private static final BlockBox ONE_PAGE = new BlockBox(-672, -6, -3, 767, 0, 3);

    /**
     * 一人從投影艙出發。測試把走廊其餘的額度占滿（直接向走廊的配置器要到要不到為止；不建幾何、不取票，只占額度），玩家走到下一頁：正式 tick 配不到新空間——
     * 230 ticks 內 HOME 列一直是原本那一筆（SUPERPOSITION、原 SID、未選定、原租約），沒有多拿 slot，映射不變，玩家留在走廊，滿 200 ticks 收到等待提示。把占用的額度還回去之後，正式 tick 自己換頁完成，
     * 還是原 SID。最後以正式取消返回 B 收尾。RED（1.3.3）：配不到空間時那一列轉 RETURNING、玩家被送回 B（{@code HOME_SPACE_SENT_RETURNING}）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_corridor_remap_space_wait_windows", tickLimit = 3000)
    public void home_remap_without_corridor_space_waits_in_place_and_continues(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            e.requireStarted();
            var label = "home_remap_without_corridor_space_waits_in_place_and_continues";
            e.awaitSuperposition(label, row -> {
                var sid = row.sessionUuid();
                var player = e.player(0);
                var mapping = e.pages.currentMappings(sid);
                var oldView = mapping.instances().getFirst();
                var rowSlots = new TreeSet<Integer>();
                row.spaceLeases().forEach(lease -> rowSlots.add(lease.slotId()));
                var allocator = (SlotAllocator) M4CandidateTestAccess.get(e.pages, "allocator");
                var filler = new ArrayList<Integer>();
                Runnable free = () -> { filler.forEach(allocator::release); filler.clear(); };
                e.beforeClose(free);
                while (true) {
                    var lease = allocator.reserve(ONE_PAGE);
                    if (lease.isEmpty()) break;
                    filler.add(lease.get().slotId());
                }
                c.assertTrue(!filler.isEmpty(), "前提：走廊其餘的額度已占滿");
                Runnable unchanged = () -> {
                    var current = e.homeRow();
                    if (!row.equals(current) || !row.equals(e.journal.allSessions().get(sid)))
                        throw new GameTestException("HOME_SPACE_SENT_RETURNING：配不到走廊空間時 HOME 列必須保持原 SUPERPOSITION、原 SID、未選定與原租約：" + current);
                    if (!rowSlots.equals(e.spaceSlots(sid)))
                        throw new GameTestException("HOME_SPACE_NOT_WITHDRAWN：配不到走廊空間時必須撤回多拿的 slot：space=" + e.spaceSlots(sid) + " row=" + rowSlots);
                    if (!mapping.equals(e.pages.currentMappings(sid)) || player.getServerWorld() != e.corridor())
                        throw new GameTestException("HOME_SPACE_MOVED：配不到走廊空間時保留原 mapping、玩家留在走廊：" + e.pages.currentMappings(sid));
                };
                var keys = new java.util.HashSet<String>();
                Runnable waiting = () -> {
                    unchanged.run();
                    for (var packet : e.f.players.getFirst().drainOutbound(net.minecraft.network.packet.s2c.play.GameMessageS2CPacket.class))
                        if (packet.overlay() && packet.content().getContent() instanceof net.minecraft.text.TranslatableTextContent text) keys.add(text.getKey());
                };
                e.walkHome(sid, player, 96.5);
                e.hold(230, waiting, () -> {
                    c.assertTrue(keys.contains("message.quantumchamber.m9.corridor_wait.space"), "HOME_SPACE_NO_NOTICE：等待滿 200 ticks 要收到走廊空間不足的提示：" + keys);
                    free.run();
                    M7HomeClosureGameTests.until(c, label + "/union", 200, () -> e.newLeaseWritten(sid, rowSlots), e.step(() -> {
                        e.pregenerateNewLeases(sid, rowSlots, label);
                        M7HomeClosureGameTests.until(c, label + "/remapped", 600, () -> e.remappedOnce(sid, oldView), e.step(() -> {
                            var after = e.homeRow();
                            c.assertTrue(after.sessionUuid().equals(sid) && after.state() == SessionState.SUPERPOSITION && after.home().equals(row.home()),
                                    "空間還回去之後以原 SID、未變的 Selection 完成換頁：" + after);
                            c.assertTrue(Math.abs(e.logicalZ(sid, player) - 96.5) < 1e-6, "玩家以同一個邏輯座標搬到新實例");
                            c.assertTrue(!((SuperpositionSessionManager) ChamberSessions.gateway()).returnToOrigin(e.b, e.bController), "正式取消（返回 B）開始");
                            e.awaitReleased(sid, label + "/cancel", null, () -> {
                                c.assertTrue(e.inB(player), "取消後回到 exact B");
                                e.finish();
                            });
                        }), e.step(() -> {
                            throw new GameTestException("HOME_REMAP_NOT_COMPLETED：空間還回去之後換頁沒有在 600 tick 內完成：epoch=" + e.pages.currentMappings(sid).epoch()
                                    + " " + e.spaceDiagnostics(sid) + " row=" + e.homeRow());
                        }));
                    }), e.step(() -> {
                        throw new GameTestException("HOME_SPACE_NOT_RETRIED：空間還回去之後正式 tick 沒有自己重試換頁：epoch=" + e.pages.currentMappings(sid).epoch()
                                + " row=" + e.homeRow() + " space=" + e.spaceSlots(sid));
                    }));
                });
            });
        });
    }
}
