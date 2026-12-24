package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.MembraneState;
import dev.quantumchamber.chamber.TripSounds;
import dev.quantumchamber.registry.ModEffects;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;

/** 1.6.0 C4：「只差關門就會出發」的提示音。 */
public final class DepartureCueGameTests implements FabricGameTest {
    /**
     * 有電、艙內每個人都有藥效、門開著：每個人響一次，之後的刷新不再響；有人失去藥效再補上就再響一次。艙外的人聽不到，關上門真的會出發。
     * 防的風險：每秒響一次吵人，或明明還不能出發卻響了。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "c4_departure_cue", tickLimit = 100000)
    public void everyone_inside_hears_it_once_when_only_the_door_is_left(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        var trip = new ReturnLandingGameTests.Trip(c, "c4_departure_cue", 2);
        c.waitAndRun(2, trip.step.apply(() -> {
            var first = trip.f.players.getFirst();
            var second = trip.f.players.get(1);
            M5GameTestSupport.writeDoor(trip.world, trip.f.frame, true, MembraneState.NONE);
            List.of(first, second, trip.f.operator).forEach(M5GameTestSupport::hud);
            trip.f.power();
            expect(trip, List.of(TripSounds.READY_TO_DEPART), "條件剛齊");
            c.assertTrue(M5GameTestSupport.hud(trip.f.operator).sounds().isEmpty(), "C4：艙外的人聽不到");
            for (int i = 0; i < 3; i++) refresh(trip);
            expect(trip, List.of(), "條件一直齊");
            second.player().removeStatusEffect(ModEffects.QUANTUM_STATE);
            refresh(trip);
            expect(trip, List.of(), "有人失去藥效");
            second.player().addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1_000_000));
            refresh(trip);
            expect(trip, List.of(TripSounds.READY_TO_DEPART), "藥效補上");
            c.assertTrue(trip.f.record() == null, "C4：門開著不會出發：" + trip.f.record());
            M5GameTestSupport.interact(trip.world, trip.f.frame.controllerPos(), first.player());
            ReturnLandingGameTests.await(c, trip.step, "C4：關門之後沒有出發", trip.f::activeReady, () -> "record=" + trip.f.record(), () -> {
                trip.sid = trip.f.record().sessionUuid();
                expect(trip, List.of(), "出發與旅程中");
                trip.finish(() -> expect(trip, List.of(), "旅程剛結束"));
            });
        }));
    }

    private static void refresh(ReturnLandingGameTests.Trip trip) { ChamberControllerBlock.refreshState(trip.world, trip.f.frame.controllerPos()); }

    private static void expect(ReturnLandingGameTests.Trip trip, List<TripSounds> sounds, String when) {
        for (var person : trip.f.players) trip.c.assertEquals(sounds, M5GameTestSupport.hud(person).sounds(), "C4（" + when + "）的提示音");
    }
}
