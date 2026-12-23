package dev.quantumchamber.gametest;

import dev.quantumchamber.collapse.CollapseService;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.superposition.SessionState;
import java.util.ArrayList;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import org.apache.logging.log4j.Level;

/** 1.5.0 P5（從投影艙出發）：目的地準備好了，但沒有任何隊員在線時先不開通道；有一位回來就開，不必等全員。從原艙出發的在 {@link M5CrewAbsenceGameTests}。 */
public final class M7CrewAbsenceGameTests implements FabricGameTest {
    /** 經一般門前往另一個宇宙：兩位隊員在準備期間都離線。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_crew_absent_general_windows", tickLimit = 4000)
    public void general_passage_waits_until_a_participant_is_back(TestContext c) {
        var label = "general_passage_waits_until_a_participant_is_back";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.prepare(e, 231, label, station -> {
                absentThenOneReturns(e, capture, station.sid(), label, () -> station.hold().release(), ready ->
                        M7ExploreFixture.finishTrip(e, 0, station.destination(), label, e::finish));
            });
        });
    }

    /** 回家：選了回家門、全員已回到投影艙，兩位隊員都離線。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_crew_absent_home_windows", tickLimit = 4000)
    public void home_passage_waits_until_a_participant_is_back(TestContext c) {
        var label = "home_passage_waits_until_a_participant_is_back";
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 2, hooks, true);
        e.guard(() -> {
            e.requireStarted();
            var capture = capture(e);
            e.awaitSuperposition(label, row -> {
                var sid = row.sessionUuid();
                var player = e.player(0);
                M7HomePassageSupport.enableHomePassage(sid, hooks);
                e.walkHome(sid, player, 11.5);
                M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, player, M7HomeSelectGameTests.doorCell(e, sid)));
                M7HomeClosureGameTests.until(c, label + "/cleaned", 900, () -> M7HomePassageSupport.cleanedCollapsing(e.homeRow(), e.journal, e.pages, sid), e.step(() ->
                        absentThenOneReturns(e, capture, sid, label, () -> { }, ready ->
                                M7HomeSelectGameTests.closeOut(e, sid, label, e::finish))), e.timeout(label + "/返還與清理沒有完成"));
            });
        });
    }

    private static LogCapture capture(HomeEntry e) {
        var capture = new LogCapture("quantumchamber");
        e.hooks.add(capture::close);
        return capture;
    }

    /** 全員離線之後才放行準備（{@code proceed}；回家旅程這時剛要開始準備）：200 ticks 內通道不開；第二位先回來就開，60 秒從那時算起；第一位再回來，之後交給 {@code then}。 */
    private static void absentThenOneReturns(HomeEntry e, LogCapture capture, UUID sid, String label, Runnable proceed, Consumer<HomeSessionRecord> then) {
        var profiles = new ArrayList<com.mojang.authlib.GameProfile>();
        for (var connection : e.f.players) {
            profiles.add(connection.player().getGameProfile());
            e.hooks.add(connection::close);
            connection.disconnect();
        }
        proceed.run();
        M7HomeClosureGameTests.until(e.c, label + "/held", 800, () -> !held(capture, sid).isEmpty(), e.step(() -> {
            long since = e.server.getTicks();
            M7HomeClosureGameTests.until(e.c, label + "/still_held", 250, () -> {
                var row = e.homeRow();
                e.c.assertTrue(row != null && row.state() == SessionState.COLLAPSING, "沒有人在線時不開通道：" + row);
                return e.server.getTicks() - since >= 200;
            }, e.step(() -> {
                e.c.assertEquals(1, held(capture, sid).size(), "同一段等待只記一次");
                long back = e.server.getOverworld().getTime();
                rejoin(e, 1, profiles.get(1));
                M7ExploreFixture.awaitReady(e, sid, label, () -> { }, ready -> {
                    var home = ready.home();
                    e.c.assertTrue(home.passageOpenedAtGameTime() >= back && home.passageExpiresAtGameTime() == home.passageOpenedAtGameTime() + 1200,
                            "一位隊員回來就開，60 秒從那時算起：" + home);
                    rejoin(e, 0, profiles.get(0));
                    then.accept(ready);
                });
            }), e.timeout(label + "/等待 200 ticks"));
        }), e.timeout(label + "/準備好之後沒有進入等待：row=" + e.homeRow()));
    }

    private static java.util.List<LogCapture.Entry> held(LogCapture capture, UUID sid) {
        return capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), M5CrewAbsenceGameTests.HELD_INFO, sid.toString());
    }

    private static void rejoin(HomeEntry e, int index, com.mojang.authlib.GameProfile profile) {
        var rejoined = new ConnectedGameTestPlayer(e.a, profile);
        e.hooks.add(rejoined::close);
        e.f.players.set(index, rejoined);
        e.c.assertTrue(rejoined.player().getServerWorld() == e.b, "前提：照 playerdata 回到投影艙所在的宇宙：" + rejoined.player().getServerWorld().getRegistryKey().getValue());
    }
}
