package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M5GameTestSupport.at;
import static dev.quantumchamber.gametest.M5GameTestSupport.whenTicks;
import static dev.quantumchamber.gametest.M5UniverseHold.begin;
import static dev.quantumchamber.gametest.M5UniverseSupport.crossMidline;
import static dev.quantumchamber.gametest.M5UniverseSupport.openOrigin;
import static dev.quantumchamber.gametest.M5UniverseSupport.passageOpened;
import static dev.quantumchamber.gametest.M5UniverseSupport.passageToUniverse;
import static dev.quantumchamber.gametest.M5UniverseSupport.prepared;
import static dev.quantumchamber.gametest.M5UniverseSupport.releaseThenComplete;

import dev.quantumchamber.collapse.CollapseService;
import dev.quantumchamber.persistence.SessionRecoveryState;
import java.util.LinkedHashMap;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import org.apache.logging.log4j.Level;

/** 1.5.0 P5（從原艙出發）：目的地準備好了，但沒有任何隊員在線時先不開通道。從投影艙出發的兩種在 {@link M7CrewAbsenceGameTests}。 */
public final class M5CrewAbsenceGameTests implements FabricGameTest {
    static final String HELD_INFO = "沒有任何隊員在線，先不開通道";

    /**
     * 準備到一半，唯一的隊員離線：準備好之後通道不開、不倒數；他回來（人還在艙內）就開，60 秒從那時算起，走出去照樣到目的宇宙。
     * 停在死亡畫面不算回來，重生之後才算。
     * 防的風險：玩家選好門就離開遊戲，通道在沒有人的時候打開又過期，或重開後那一趟直接結束。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_passage_crew_absent", tickLimit = 2000)
    public void passage_waits_until_a_participant_is_back(TestContext context) {
        begin(context, "passage_waits_until_a_participant_is_back");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        var profile = origin.player().getGameProfile();
        passageToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var hold = M5GameTestSupport.holdReady(context, sid, hooks);
            whenTicks(context, resolved + 1, 400, () -> !prepared(capture, sid).isEmpty(), preparedAt -> {
                origin.connection.disconnect();
                hold.release();
                witness.put("nobodyOnline", server.getPlayerManager().getPlayer(profile.getId()) == null);
                at(context, preparedAt + 200, hooks, () -> {
                    witness.put("stillPreparing", M5GameTestSupport.state(journal, sid).equals("COLLAPSING") && passageOpened(capture, sid) == 0);
                    witness.put("doorNotPassable", !M5GameTestSupport.doorPassable(world, frame));
                    witness.put("oneInfo", capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), HELD_INFO, sid.toString()).size() == 1);
                    long back = server.getOverworld().getTime();
                    var rejoined = new ConnectedGameTestPlayer(world, profile);
                    hooks.add(rejoined::close);
                    var player = rejoined.player();
                    // 死亡的那一刻起就不算在線：原版要再過 20 ticks 才把屍體移出世界。
                    player.setHealth(0);
                    at(context, preparedAt + 205, hooks, () -> {
                        witness.put("deadIsNotBack", M5GameTestSupport.state(journal, sid).equals("COLLAPSING") && passageOpened(capture, sid) == 0);
                        player.setHealth(player.getMaxHealth());
                    });
                    whenTicks(context, preparedAt + 206, 40, () -> M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY"), readyAt -> {
                        var ready = journal.flushedRecords().get(sid).collapse();
                        witness.put("countdownStartsWhenHeIsBack", ready.passageOpenedAtGameTime() >= back && ready.passageExpiresAtGameTime() == ready.passageOpenedAtGameTime() + 1200);
                        witness.put("passableNow", M5GameTestSupport.doorPassable(world, frame));
                        crossMidline(context, readyAt + 1, hooks, player, frame, 3.5);
                        at(context, readyAt + 4, hooks, () -> {
                            witness.put("reachesTheUniverse", player.getServerWorld() == universe);
                            releaseThenComplete(context, hooks, witness, "隊員離線時的通道：" + witness, 20, () -> true);
                        });
                    }, () -> "隊員回來之後通道沒有開：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
                });
            }, () -> "沒有準備完成：record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }
}
