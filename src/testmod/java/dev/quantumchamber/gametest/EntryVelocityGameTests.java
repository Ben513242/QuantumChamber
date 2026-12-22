package dev.quantumchamber.gametest;

import dev.quantumchamber.superposition.SessionState;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.Vec3d;
import org.apache.logging.log4j.Level;

/**
 * 1.4.0 W5-1：從原艙出發時不比玩家的速度。防的風險：原版跨維度移動不設定玩家的速度，要求它和出發當下的快照相同，就會讓「有人在跳、被推擠、躺床」的整組入場失敗、
 * 反覆重試。從投影艙出發的同一案在 {@code M7HomeCorridorGameTests}。
 */
public final class EntryVelocityGameTests implements FabricGameTest {
    /** 出發之後（ARMING）一人跳起來、一人被推開：第一次就入場成功，速度不被改掉。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w5_entry_velocity", tickLimit = 100000)
    public void moving_participants_enter_on_the_first_try(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        enter(c, "w5_entry_velocity", false);
    }

    /** 睡在床上的人被旁邊的人推了一下：起床之後同樣第一次就入場成功。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w5_entry_velocity_sleeping", tickLimit = 100000)
    public void sleeping_participant_enters_on_the_first_try(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        enter(c, "w5_entry_velocity_sleeping", true);
    }

    private static void enter(TestContext c, String label, boolean sleeping) {
        var trip = new ReturnLandingGameTests.Trip(c, label, 2);
        var first = trip.f.players.getFirst().player();
        var second = trip.f.players.get(1).player();
        var bed = sleeping ? SleepingEntryGameTests.sleep(trip.world, trip.f.frame, 1, first) : null;
        var jump = new Vec3d(0, 0.42, 0);
        var push = new Vec3d(0.05, 0, -0.03);
        c.waitAndRun(2, trip.step.apply(() -> {
            trip.f.power();
            var arming = trip.f.record();
            c.assertTrue(arming != null && arming.state() == SessionState.ARMING && arming.participants().stream().allMatch(person -> person.sourceVelocity().equals(Vec3d.ZERO)),
                    "W5_FIXTURE：供電的同一步出發，快照的速度是 0：" + arming);
            first.setVelocity(sleeping ? push : jump);
            second.setVelocity(push);
            ReturnLandingGameTests.await(c, trip.step, "W5_NOT_ENTERED（" + label + "）", trip.f::activeReady, () -> "record=" + trip.f.record(), () -> {
                trip.sid = trip.f.record().sessionUuid();
                var retried = trip.log.matching(Level.WARN, "入場交易保留 RETURNING");
                c.assertTrue(trip.sid.equals(arming.sessionUuid()) && retried.isEmpty(), "W5_ENTRY_RETRIED（" + label + "）：第一次就要入場成功：" + retried);
                c.assertTrue(first.getVelocity().equals(sleeping ? push : jump) && second.getVelocity().equals(push), "W5_VELOCITY_CHANGED：入場不改玩家的速度");
                if (sleeping) SleepingEntryGameTests.requireAwake(trip.world, bed, first, label);
                trip.finish();
            });
        }));
    }
}
