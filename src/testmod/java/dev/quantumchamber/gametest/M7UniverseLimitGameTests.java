package dev.quantumchamber.gametest;

import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;

/** 1.4.0 W2：宇宙達到全服上限之後，從投影艙出發的走廊規則和從原艙出發相同（{@link M6UniverseLimitGameTests}）。 */
public final class M7UniverseLimitGameTests implements FabricGameTest {
    /**
     * 當站 B 以外只去過 C，宇宙數剛好到上限。走廊的門照常發佈（和 HOME 門並存），沒有新宇宙，已存在的門都通往 C（不含當站）；選一扇走到底，到的是 C，宇宙總數不變。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_universe_limit_windows", tickLimit = 2600)
    public void full_server_projection_corridor_leads_only_to_known_universes(TestContext c) {
        var label = "full_server_projection_corridor_leads_only_to_known_universes";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> {
            var known = UniverseId.of(UUID.randomUUID());
            var world = M6ProfileProbePhases.fixtureSource(e.server, known, "normal");
            e.hooks.add(M7HomeClosureGameTests.holdChunks(world, e.frame));
            M7ExploreCorridorGameTests.discovery(e, List.of(e.entry.universeId(), known));
            int universes = M6UniverseLimitGameTests.loadedAtStartup(e.server), total = UniverseRegistryState.get(e.server).records().size();
            M6UniverseLimitGameTests.limit(e.server, e.hooks, universes);
            M7ExploreCorridorGameTests.corridor(e, label, sid -> {
                M6UniverseLimitGameTests.requireOnlyKnown(c, e.ledger(sid), known);
                var selected = M7ExploreCorridorGameTests.select(e, sid, 0, M7ExploreCorridorGameTests.approach(e, sid, 0, QuantumCandidate.Existing.class), label);
                Runnable watch = () -> M7ExploreFixture.requireRootUntouched(e, label);
                M7ExploreFixture.awaitCommitted(e, selected, label, watch, target -> {
                    c.assertTrue(target.equals(known), "DESTINATION_WRONG（" + label + "）：" + target);
                    M7ExploreFixture.generate(e, world);
                    M7ExploreFixture.awaitReady(e, sid, label, watch, ready -> M7ExploreFixture.stepAcross(e, 0, 0, 0, () -> {
                        c.assertTrue(M7ExploreFixture.arrived(e, 0, world), "NOT_ARRIVED（" + label + "）：" + e.player(0).getServerWorld().getRegistryKey().getValue());
                        M7ExploreFixture.awaitGone(e, sid, world, label, () -> {
                            c.assertEquals(universes, M6UniverseLimitGameTests.loadedAtStartup(e.server), "到達已去過的宇宙，開服載入的宇宙數不變");
                            c.assertEquals(total, UniverseRegistryState.get(e.server).records().size(), "宇宙目錄沒有多一筆");
                            e.finish();
                        });
                    }));
                });
            });
        });
    }

    /** 只去過當站 B：每一扇一般門都留在這裡，走廊裡的人在聊天欄收到一則說明，和從原艙出發相同。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_universe_limit_nowhere_windows", tickLimit = 2600)
    public void full_server_projection_corridor_with_nowhere_to_go_tells_the_player(TestContext c) {
        var label = "full_server_projection_corridor_with_nowhere_to_go_tells_the_player";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> {
            M7ExploreCorridorGameTests.discovery(e, List.of(e.entry.universeId()));
            M6UniverseLimitGameTests.limit(e.server, e.hooks, M6UniverseLimitGameTests.loadedAtStartup(e.server));
            // 就定位時會讀掉收到的訊息，所以出發之後直接等門發佈。
            M7ExploreCorridorGameTests.published(e, label, sid -> {
                c.assertTrue(e.ledger(sid).stream().allMatch(entry -> entry.candidate() instanceof QuantumCandidate.Source), "前提：每一扇一般門都留在這裡");
                c.assertEquals(1, M6UniverseLimitGameTests.nowhereNotices(e.f.players.getFirst()), "走廊裡的人收到一則說明");
                e.lowCancel(sid, label, e::finish);
            });
        });
    }
}
