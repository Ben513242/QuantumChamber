package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.superposition.SessionState;
import java.util.Set;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

/**
 * 1.3.3 S9：不是這趟參與者的玩家不影響旅程。防的風險（H2-1）：旁觀者（極限模式死後跟著隊友看、活動伺服器的觀戰者、管理員）穿過走廊邊界就把整隊送回原艙；
 * 他留在走廊裡時返還收不了尾，原艙與全隊一直被占住。
 * <p>每一案：一人從原艙出發進走廊，另一位不是參與者的旁觀者被放進走廊世界的指定位置。旁觀者不會被送走（那是 S8 對非旁觀外人的規則），整案結束時他仍在走廊世界。
 */
public final class CorridorOutsiderGameTests implements FabricGameTest {
    /** 旁觀者的 bbox 跨在這趟走廊租約的邊界上，停 40 ticks：旅程照常（仍是 SUPERPOSITION、參與者仍在走廊），之後斷電正常收尾。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s9_spectator_on_lease_edge", tickLimit = 100000)
    public void spectator_straddling_the_lease_edge_does_not_end_the_trip(TestContext c) {
        run(c, "s9_spectator_on_lease_edge", false, (t, done) -> {
            var bounds = t.f.pages.currentMappings(t.sid()).instances().getFirst().bounds();
            var edge = new Vec3d((bounds.getMinX() + bounds.getMaxX() + 1) / 2.0, bounds.getMinY() + 2, bounds.getMinZ());
            t.place(edge);
            var lease = new Box(bounds.getMinX(), bounds.getMinY(), bounds.getMinZ(), bounds.getMaxX() + 1, bounds.getMaxY() + 1, bounds.getMaxZ() + 1);
            var box = t.watcher.getBoundingBox();
            c.assertTrue(box.intersects(lease) && !(box.minZ >= lease.minZ), "S9_FIXTURE：旁觀者的 bbox 要跨在租約邊界上：" + box + " lease=" + lease);
            c.runAtTick(c.getTick() + 40, t.step.apply(() -> {
                t.requireTrip("旁觀者跨在租約邊界上 40 ticks 之後");
                done.run();
            }));
        });
    }

    /** 旁觀者整個人在這趟的走廊裡不動，這時斷電：參與者被送回原艙、紀錄移除、原艙解除保護（返還照樣收尾）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s9_spectator_inside_during_return", tickLimit = 100000)
    public void spectator_inside_the_corridor_does_not_block_the_return(TestContext c) {
        run(c, "s9_spectator_inside_during_return", false, (t, done) -> {
            t.place(t.f.pages.toPhysical(t.sid(), 3.5, 2, 10.5));
            t.requireTrip("旁觀者進到走廊裡");
            done.run();
        });
    }

    /** 入場提交之前旁觀者就在入口艙裡（ARMING 期間放進去）：照常入場，之後斷電正常收尾。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s9_spectator_in_entrance_at_entry", tickLimit = 100000)
    public void spectator_in_the_entrance_does_not_fail_the_entry(TestContext c) {
        run(c, "s9_spectator_in_entrance_at_entry", true, (t, done) -> {
            t.requireTrip("旁觀者在入口艙裡時入場");
            done.run();
        });
    }

    /** 一案的夾具：原艙出發的一人旅程與一位旁觀者。 */
    private record Trip(TestContext c, M2CorridorGameTests.NativeEntry f, ServerPlayerEntity watcher, java.util.function.Function<Runnable, Runnable> step, String label) {
        java.util.UUID sid() { return f.record().sessionUuid(); }

        void place(Vec3d at) {
            c.assertTrue(watcher.teleport(f.target, at.x, at.y, at.z, Set.of(), 0, 0) && watcher.getServerWorld() == f.target && watcher.isSpectator(),
                    "S9_FIXTURE（" + label + "）：旁觀者進走廊世界");
        }

        /** 旅程還在進行：checked SUPERPOSITION、參與者在走廊世界；旁觀者也還在走廊世界（沒有被送走）。 */
        void requireTrip(String where) {
            var record = f.record();
            var player = f.players.getFirst().player();
            c.assertTrue(record != null && record.state() == SessionState.SUPERPOSITION && player.getServerWorld() == f.target,
                    "S9_TRIP_ENDED（" + label + "，" + where + "）：旁觀者不得讓旅程結束：record=" + (record == null ? "none" : record.state())
                            + " 參與者@" + player.getServerWorld().getRegistryKey().getValue());
            c.assertTrue(watcher.getServerWorld() == f.target && watcher.isSpectator(), "S9_WATCHER_MOVED（" + label + "，" + where + "）：旁觀者留在走廊世界");
        }
    }

    /**
     * {@code early}：ARMING 一落盤就把旁觀者放進入口艙，再等入場；否則等入場之後才執行 {@code body}。{@code body} 做完該案的斷言後呼叫 done：斷電，由真 backend 收尾
     * （參與者回原艙、紀錄移除、原艙解除保護），最後核對旁觀者仍在走廊世界。
     */
    private static void run(TestContext c, String label, boolean early, BiConsumer<Trip, Runnable> body) {
        if (!NativeCheckpointCases.begin(c)) return;
        var f = new M2CorridorGameTests.NativeEntry(c, 1);
        var hooks = new M2CorridorGameTests.TestHooks();
        var step = M9StartRejectionSupport.defaultStep(c, f, hooks);
        var connection = new ConnectedGameTestPlayer(c.getWorld());
        hooks.add(connection::close);
        var watcher = connection.player();
        var t = new Trip(c, f, watcher, step, label);
        Runnable done = () -> f.trustedTeardown((int) c.getTick() + 1, () -> {
            c.assertTrue(watcher.getServerWorld() == f.target && watcher.isSpectator(), "S9_WATCHER_MOVED（" + label + "，收尾之後）：旁觀者留在走廊世界");
            c.complete();
        }, hooks);
        c.waitAndRun(2, step.apply(() -> {
            c.assertTrue(watcher.changeGameMode(GameMode.SPECTATOR), "S9_FIXTURE（" + label + "）：外人切成旁觀模式");
            f.power();
        }));
        Runnable entered = () -> CorridorRemapJournalFaultGameTests.await(c, step, c.getTick() + 1, label + "：沒有入場", f::activeReady,
                () -> "record=" + f.record(), () -> body.accept(t, done));
        if (!early) { c.runAtTick(3, step.apply(entered)); return; }
        CorridorRemapJournalFaultGameTests.await(c, step, 3, label + "：沒有 checked ARMING", () -> f.record() != null, () -> "record=none", () -> {
            c.assertTrue(f.record().state() == SessionState.ARMING, "S9_FIXTURE（" + label + "）：旁觀者要在入場提交之前放進入口艙：" + f.record().state());
            t.place(ChamberSpaceCoordinates.position(f.pages.entrance(t.sid()), 3.5, 2, 3.5));
            entered.run();
        });
    }
}
