package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.collapse.CollapseService;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import java.util.ArrayList;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import org.apache.logging.log4j.Level;

/** 1.5.0 P5（從投影艙出發）：目的地準備好了，但沒有任何隊員在線時先不開通道；有一位回來就開，不必等全員。從原艙出發的在 {@link M5CrewAbsenceGameTests}。 */
public final class M7CrewAbsenceGameTests implements FabricGameTest {
    /** 有人回來到門打開，容許的 ticks：重新載入原艙、核對、套上量子膜。 */
    private static final int SOON = 60;
    private static final int SHORT_LIMIT = 500;

    /** 經一般門前往另一個宇宙：兩位隊員在準備期間都離線。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_crew_absent_general_windows", tickLimit = 4000)
    public void general_passage_waits_until_a_participant_is_back(TestContext c) {
        var label = "general_passage_waits_until_a_participant_is_back";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.prepare(e, 231, label, station -> {
                absentThenOneReturns(e, capture, station.sid(), label, 200, () -> station.hold().release(), ready ->
                        M7ExploreFixture.finishTrip(e, 0, station.destination(), label, e::finish));
            });
        });
    }

    /**
     * 回家：選了回家門、全員已回到投影艙，兩位隊員都離線將近 2 分鐘才回來，門照樣馬上開。
     * 防的風險：原艙的準備票 200 ticks 到期，重取的間隔每次加倍，離線越久回來等越久（1.5.0 審查）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_crew_absent_home_windows", tickLimit = 12000)
    public void home_passage_opens_at_once_after_a_long_absence(TestContext c) {
        home(c, "home_passage_opens_at_once_after_a_long_absence", 2300);
    }

    /** 回家：一直沒有人回來，滿上限（正式版 5 分鐘，這裡縮成 {@value #SHORT_LIMIT} ticks）就照原本的方式開，60 秒之後收尾，兩座艙都空出來。防的風險：回家旅程的準備沒有上限，兩座艙被離線的隊伍一直占住。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_crew_absent_home_limit_windows", tickLimit = 14000)
    public void home_passage_stops_waiting_at_the_limit(TestContext c) {
        home(c, "home_passage_stops_waiting_at_the_limit", -1);
    }

    /** {@code away}：第一位隊員離線多久才回來；負數表示一直不回來。 */
    private static void home(TestContext c, String label, int away) {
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
                {
                    if (away < 0) neverReturns(e, capture, sid, label);
                    else absentThenOneReturns(e, capture, sid, label, away, () -> { }, ready -> M7HomeSelectGameTests.closeOut(e, sid, label, e::finish));
                }), e.timeout(label + "/返還與清理沒有完成"));
            });
        });
    }

    private static LogCapture capture(HomeEntry e) {
        var capture = new LogCapture("quantumchamber");
        e.hooks.add(capture::close);
        return capture;
    }

    /**
     * 全員離線之後才放行準備（{@code proceed}；回家旅程這時剛要開始準備）：{@code away} ticks 內通道不開；第二位先回來，{@value #SOON} ticks 內就開，60 秒從那時算起；
     * 第一位再回來，之後交給 {@code then}。
     */
    private static void absentThenOneReturns(HomeEntry e, LogCapture capture, UUID sid, String label, int away, Runnable proceed, Consumer<HomeSessionRecord> then) {
        var profiles = everyoneLeaves(e);
        proceed.run();
        M7HomeClosureGameTests.until(e.c, label + "/held", 800, () -> !held(capture, sid).isEmpty(), e.step(() -> {
            long since = e.server.getTicks();
            M7HomeClosureGameTests.until(e.c, label + "/still_held", away + 50, () -> {
                var row = e.homeRow();
                e.c.assertTrue(row != null && row.state() == SessionState.COLLAPSING, "沒有人在線時不開通道：" + row);
                return e.server.getTicks() - since >= away;
            }, e.step(() -> {
                e.c.assertEquals(1, held(capture, sid).size(), "同一段等待只記一次");
                long back = e.server.getOverworld().getTime();
                int tick = e.server.getTicks();
                rejoin(e, 1, profiles.get(1));
                M7ExploreFixture.awaitReady(e, sid, label, () -> { }, ready -> {
                    var home = ready.home();
                    e.c.assertTrue(e.server.getTicks() - tick <= SOON, "一位隊員回來，門馬上開，不必再等：等了 " + (e.server.getTicks() - tick) + " ticks");
                    e.c.assertTrue(home.passageOpenedAtGameTime() >= back && home.passageExpiresAtGameTime() == home.passageOpenedAtGameTime() + 1200, "60 秒從他回來之後算起：" + home);
                    rejoin(e, 0, profiles.get(0));
                    then.accept(ready);
                });
            }), e.timeout(label + "/等待 " + away + " ticks"));
        }), e.timeout(label + "/沒有人在線時沒有進入等待：row=" + e.homeRow()));
    }

    /** 一直沒有人回來：上限之前不開，之後很快就開，再過 60 秒由到期收尾，列移除、艙空出來。 */
    private static void neverReturns(HomeEntry e, LogCapture capture, UUID sid, String label) {
        CrewAbsenceLimit.shorten(e.c, e.hooks, SHORT_LIMIT);
        everyoneLeaves(e);
        M7HomeClosureGameTests.until(e.c, label + "/held", 800, () -> !held(capture, sid).isEmpty(), e.step(() -> {
            long since = e.server.getTicks();
            M7HomeClosureGameTests.until(e.c, label + "/opened", SHORT_LIMIT + SOON, () -> {
                var row = e.homeRow();
                boolean open = row != null && row.state() == SessionState.PASSAGE_READY;
                e.c.assertTrue(!open || e.server.getTicks() - since >= SHORT_LIMIT, "不到上限就開了：" + (e.server.getTicks() - since) + " ticks");
                return open;
            }, e.step(() -> M7HomeClosureGameTests.until(e.c, label + "/closed", 2000, () -> e.homeRow() == null
                    && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(e.server, e.chamber), e.step(e::finish),
                    e.timeout(label + "/通道到期之後沒有收尾"))), e.timeout(label + "/滿上限之後沒有開：row=" + e.homeRow()));
        }), e.timeout(label + "/沒有人在線時沒有進入等待：row=" + e.homeRow()));
    }

    private static java.util.List<com.mojang.authlib.GameProfile> everyoneLeaves(HomeEntry e) {
        var profiles = new ArrayList<com.mojang.authlib.GameProfile>();
        for (var connection : e.f.players) {
            profiles.add(connection.player().getGameProfile());
            e.hooks.add(connection::close);
            connection.disconnect();
        }
        return profiles;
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
