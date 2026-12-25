package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.G1StatusGameTests.s;

import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.status.ChamberStatusService;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.Vec3d;

/**
 * 1.8.0 S2：開不出新宇宙的世界，從原艙出發前就擋下。M6 的測試世界是超平坦，正好是不支援的世界。
 * <p>已達宇宙上限時照常出發、走完全程的在 {@link M6UniverseLimitGameTests}；進了走廊才認不出來的在 {@link M6UniverseGameTests}；從投影艙出發不擋的在 {@link M7ExploreCorridorGameTests}。
 */
public final class M6UnsupportedWorldGameTests implements FabricGameTest {
    private static final String DEPART = "message.quantumchamber.status.depart.";
    private static final String NEXT = "message.quantumchamber.status.next(";

    /**
     * 上電之前，狀態報告就說得出原因；喝了藥、關了門再上電，兩個人各收到一則提示（每 10 秒重送一次），沒有走廊保留、沒有旅程紀錄、沒有人移動、藥效還在，狀態報告說不能出發。
     * 之後宇宙已達上限，同一座艙不必再做任何事就出發。防的風險：整隊進了走廊又被送回，卻不知道原因。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_unsupported_world", tickLimit = 100000)
    public void flat_world_is_refused_before_departure_until_universes_are_full(TestContext context) {
        M2CorridorGameTests.rejectCategory(context, "m6_universe_unsupported_world", M9StartRejectionSupport.WORLD_UNSUPPORTED, (fixture, hooks) -> {
            var unpowered = departureLines(fixture);
            context.assertEquals(List.of(s("depart.blocked", s("reason.world_unsupported") + s("separator.reason") + s("reason.unpowered")), s("next", s("advice.world_unsupported"))), unpowered,
                    "還沒接電，狀態報告就先說地形不支援");
            var positions = positions(fixture);
            int reserved = M2CorridorGameTests.reservations(fixture);
            return () -> {
                fixture.assertNoSession();
                context.assertTrue(SessionRecoveryState.get(fixture.server).records().values().stream().noneMatch(record -> record.chamberUuid().equals(fixture.controller().chamberUuid())),
                        "UNSUPPORTED_LEFT_A_RECORD：沒有旅程紀錄，記憶體裡也沒有");
                context.assertEquals(reserved, M2CorridorGameTests.reservations(fixture), "UNSUPPORTED_LEFT_A_RESERVATION：沒有走廊保留");
                context.assertEquals(positions, positions(fixture), "UNSUPPORTED_MOVED_SOMEONE：沒有人移動");
                context.assertTrue(fixture.players.stream().allMatch(connection -> connection.player().hasStatusEffect(ModEffects.QUANTUM_STATE)), "UNSUPPORTED_CONSUMED_EFFECT：藥效還在");
                context.assertTrue(!fixture.controller().candidateRetryRequiresLow(), "UNSUPPORTED_REQUIRES_LOW：艙不必斷電再通電");
                context.assertEquals(List.of(s("depart.blocked", s("reason.world_unsupported")), s("next", s("advice.world_unsupported"))), departureLines(fixture),
                        "艙體就緒時，狀態報告也說不能出發");
                M6UniverseLimitGameTests.reach(fixture.server, hooks);
            };
        }, true);
    }

    private static List<Vec3d> positions(M2CorridorGameTests.NativeEntry fixture) {
        return fixture.players.stream().map(connection -> connection.player().getPos()).toList();
    }

    /** 第一位看原艙的狀態報告，回傳「出發」與「下一步」兩行。 */
    private static List<String> departureLines(M2CorridorGameTests.NativeEntry fixture) {
        var connection = fixture.players.getFirst();
        connection.drainOutbound(Object.class);
        ChamberStatusService.report(connection.player(), fixture.context.getWorld(), fixture.frame.controllerPos());
        return G1StatusGameTests.replies(connection).stream().filter(line -> line.startsWith(DEPART) || line.startsWith(NEXT)).toList();
    }
}
