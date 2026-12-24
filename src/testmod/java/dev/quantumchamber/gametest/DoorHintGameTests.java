package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.TripSounds;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.transfer.SessionTransferService;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * 1.4.0 W4 的提示：從原艙出發的走廊點一般門，與旅程紀錄停止寫入之後的出發被拒。防的風險：門點了沒有反應，玩家不知道要再等一下；旅程紀錄要重開才會恢復時，
 * 還叫玩家「稍後再試」。從投影艙出發的走廊在 {@code M7ExploreCorridorGameTests}。
 */
public final class DoorHintGameTests implements FabricGameTest {
    static final String CORRIDOR_BUILDING = "message.quantumchamber.m7.corridor_building", JOURNAL_STOPPED = "message.quantumchamber.journal_stopped";

    /**
     * 走廊正在換區段時，參與者每次點門都收到「新走廊還在生成」；點不到自己這一趟的人、來源艙條件不符、同伴失去藥效時照舊不提示（那些不是再等一下就能選的）。
     * 換完之後，同伴失去藥效的點門同樣沒有提示。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w4_door_hint_rebuilding", tickLimit = 100000)
    public void candidate_door_tells_participants_while_the_corridor_is_rebuilding(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        var trip = new ReturnLandingGameTests.Trip(c, "w4_door_hint_rebuilding", 2);
        trip.active(ignored -> {
            var pages = trip.f.pages;
            var sid = trip.sid;
            var door = new DoorKey(sid, 1, DoorKey.DoorWallSide.NEGATIVE_LATERAL);
            var clicker = trip.f.players.getFirst();
            var other = trip.f.players.get(1);
            ReturnLandingGameTests.await(c, trip.step, "W4_FIXTURE：門沒有發佈", () -> pages.selectableDoors(sid).contains(door), () -> "record=" + trip.f.record(), () -> {
                walk(trip, clicker.player(), 11.5);
                walk(trip, other.player(), 96.5);
                ReturnLandingGameTests.await(c, trip.step, "W4_FIXTURE：沒有開始換區段", () -> pending(pages, trip), () -> "record=" + trip.f.record(), () -> {
                    var cell = cell(pages, door);
                    M5GameTestSupport.hud(clicker);
                    M5GameTestSupport.hud(other);
                    for (int i = 1; i <= 2; i++) requireClick(trip, cell, clicker, List.of(CORRIDOR_BUILDING), "換區段中第 " + i + " 次");
                    c.assertTrue(M5GameTestSupport.hud(other).overlays().isEmpty(), "W4_HINT_TO_BYSTANDER：提示只送點門的人");
                    try (var outsider = new ConnectedGameTestPlayer(trip.f.target)) {
                        var at = clicker.player().getPos();
                        outsider.player().teleport(trip.f.target, at.x, at.y, at.z, Set.of(), 0, 0);
                        M5GameTestSupport.hud(outsider);
                        requireClick(trip, cell, outsider, List.of(), "不是參與者");
                    }
                    var controller = trip.f.controller();
                    controller.markRemoved();
                    try { requireClick(trip, cell, clicker, List.of(), "來源艙條件不符"); }
                    finally { controller.cancelRemoval(); }
                    withoutEffect(other.player(), () -> requireClick(trip, cell, clicker, List.of(), "換區段中，同伴失去藥效"));
                    ReturnLandingGameTests.await(c, trip.step, "W4_FIXTURE：換區段沒有完成", () -> !pending(pages, trip) && pages.selectableDoors(sid).contains(door),
                            () -> "record=" + trip.f.record(), () -> {
                                M5GameTestSupport.hud(clicker);
                                var after = cell(pages, door);
                                withoutEffect(other.player(), () -> requireClick(trip, after, clicker, List.of(), "換完之後，同伴失去藥效"));
                                trip.finish();
                            });
                });
            });
        });
    }

    /** 旅程紀錄已停止寫入：選門不成立，點門的人看到要重開伺服器，不是沒有反應。紀錄恢復之後照常返還。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w4_door_journal_stopped", tickLimit = 100000)
    public void candidate_door_tells_that_the_journal_has_stopped(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        var trip = new ReturnLandingGameTests.Trip(c, "w4_door_journal_stopped", 1);
        trip.active(ignored -> {
            var pages = trip.f.pages;
            var door = new DoorKey(trip.sid, 1, DoorKey.DoorWallSide.NEGATIVE_LATERAL);
            var clicker = trip.f.players.getFirst();
            ReturnLandingGameTests.await(c, trip.step, "W4_FIXTURE：門沒有發佈", () -> pages.selectableDoors(trip.sid).contains(door), () -> "record=" + trip.f.record(), () -> {
                walk(trip, clicker.player(), 11.5);
                M5GameTestSupport.hud(clicker);
                var stop = JournalStop.stop(trip.f.server, trip.hooks);
                requireClick(trip, cell(pages, door), clicker, List.of(JOURNAL_STOPPED), "旅程紀錄已停止寫入");
                c.assertTrue(trip.f.record().state() == SessionState.SUPERPOSITION, "W4_FIXTURE：選門沒有寫成：" + trip.f.record());
                stop.close();
                trip.f.power();
                trip.finish();
            });
        });
    }

    /**
     * 旅程紀錄原本正常，點門的這一次寫出之後才停止寫入：這一趟的人從此都被凍結到重開伺服器，所以點門的人與還在走廊裡的隊友都看到原因，各恰一則。紀錄恢復之後照常返還。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w4_door_stops_journal", tickLimit = 100000)
    public void everyone_is_told_when_this_very_click_stops_the_journal(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        var trip = new ReturnLandingGameTests.Trip(c, "w4_door_stops_journal", 2);
        trip.active(ignored -> {
            var pages = trip.f.pages;
            var door = new DoorKey(trip.sid, 1, DoorKey.DoorWallSide.NEGATIVE_LATERAL);
            var clicker = trip.f.players.getFirst();
            var other = trip.f.players.get(1);
            ReturnLandingGameTests.await(c, trip.step, "W4_FIXTURE：門沒有發佈", () -> pages.selectableDoors(trip.sid).contains(door), () -> "record=" + trip.f.record(), () -> {
                walk(trip, clicker.player(), 11.5);
                M5GameTestSupport.hud(clicker);
                M5GameTestSupport.hud(other);
                var stop = JournalStop.onNextWrite(trip.f.server, trip.hooks);
                requireClick(trip, cell(pages, door), clicker, List.of(JOURNAL_STOPPED), "這一次點門讓旅程紀錄停止寫入");
                var teammate = M5GameTestSupport.hud(other);
                c.assertTrue(teammate.overlays().equals(List.of(JOURNAL_STOPPED)) && teammate.m9Overlays().isEmpty(), "W4_TEAMMATE_HINT：隊友也要看到原因：" + teammate);
                stop.close();
                trip.f.power();
                trip.finish();
            });
        });
    }

    /** 旅程紀錄已停止寫入：出發被拒時每位參與者看到要重開伺服器恰一則；紀錄恢復之後同一座艙照常出發。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w4_start_journal_stopped", tickLimit = 100000)
    public void start_rejection_tells_that_the_journal_has_stopped(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        var trip = new ReturnLandingGameTests.Trip(c, "w4_start_journal_stopped", 2);
        c.waitAndRun(2, trip.step.apply(() -> {
            var stop = JournalStop.stop(trip.f.server, trip.hooks);
            trip.f.players.forEach(M5GameTestSupport::hud);
            trip.f.power();
            for (var connection : trip.f.players) {
                var hud = M5GameTestSupport.hud(connection);
                c.assertTrue(hud.overlays().equals(List.of(JOURNAL_STOPPED)) && hud.m9Overlays().isEmpty(), "W4_START_HINT：出發被拒要說明旅程紀錄已停止寫入：" + hud);
                c.assertEquals(List.of(TripSounds.REFUSED), hud.sounds(), "出發被拒的提示音");
            }
            c.assertTrue(trip.f.record() == null, "W4_FIXTURE：沒有出發：" + trip.f.record());
            stop.close();
            ChamberControllerBlock.refreshState(trip.world, trip.f.frame.controllerPos());
            ReturnLandingGameTests.await(c, trip.step, "W4_NOT_DEPARTED：紀錄恢復之後照常出發", trip.f::activeReady, () -> "record=" + trip.f.record(), () -> {
                trip.sid = trip.f.record().sessionUuid();
                trip.finish();
            });
        }));
    }

    private static boolean pending(CorridorPageManager pages, ReturnLandingGameTests.Trip trip) {
        return M4CandidateTestAccess.get(M4CandidateTestAccess.space(pages, trip.sid), "pending") != null;
    }

    /** 這扇門的一格（門格是邏輯 z 往前第 1～5 格、y 1～5）。 */
    private static BlockPos cell(CorridorPageManager pages, DoorKey door) {
        for (var view : pages.currentMappings(door.sessionUuid()).instances()) {
            long start = door.logicalStationIndex() * 8;
            if (start < view.aliasStartBlock() || start + 5 >= view.aliasEndBlock()) continue;
            double x = door.wallSide() == DoorKey.DoorWallSide.NEGATIVE_LATERAL ? 0.5 : 6.5;
            return BlockPos.ofFloored(pages.toPhysical(view.ref(), new CorridorPageManager.LogicalPose(x, 2.5, start + 3.5, Vec3d.ZERO, 0, 0)).position());
        }
        throw new IllegalStateException("W4_FIXTURE：走廊沒有這扇門：" + door);
    }

    private static void walk(ReturnLandingGameTests.Trip trip, ServerPlayerEntity player, double z) {
        var view = trip.f.pages.currentMappings(trip.sid).instances().getFirst();
        var target = trip.f.pages.toPhysical(view.ref(), new CorridorPageManager.LogicalPose(3.5, 1, z, Vec3d.ZERO, 0, 0));
        trip.c.assertTrue(new SessionTransferService().move(player, trip.f.target, target.position(), target.velocity(), target.yaw(), target.pitch()), "W4_FIXTURE：走到走廊的另一處");
    }

    private static void requireClick(ReturnLandingGameTests.Trip trip, BlockPos cell, ConnectedGameTestPlayer who, List<String> expected, String when) {
        var before = SessionRecoveryState.get(trip.f.server).flushedRecords().get(trip.sid);
        var result = M5GameTestSupport.interact(trip.f.target, cell, who.player());
        var hud = M5GameTestSupport.hud(who);
        trip.c.assertTrue(result == ActionResult.FAIL && hud.overlays().equals(expected) && hud.m9Overlays().isEmpty(),
                "W4_DOOR_HINT（" + when + "）：不受理，提示應該是 " + expected + "：" + result + " " + hud);
        trip.c.assertTrue(before.equals(SessionRecoveryState.get(trip.f.server).flushedRecords().get(trip.sid)), "W4_DOOR_HINT（" + when + "）：不受理就不改旅程紀錄");
    }

    private static void withoutEffect(ServerPlayerEntity player, Runnable body) {
        var effect = new StatusEffectInstance(player.getStatusEffect(ModEffects.QUANTUM_STATE));
        player.removeStatusEffect(ModEffects.QUANTUM_STATE);
        try { body.run(); } finally { player.addStatusEffect(effect); }
    }
}
