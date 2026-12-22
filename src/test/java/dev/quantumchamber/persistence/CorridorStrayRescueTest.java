package dev.quantumchamber.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.quantumchamber.persistence.CorridorStrayRescue.Verdict;
import org.junit.jupiter.api.Test;

/** 1.3.3 S8：走廊救援對一位玩家的判斷。防的風險：把旁觀者、死亡畫面中的人或進行中旅程的參與者送走，或在寬限內（同一 tick 的入場、返還、換頁）就動手。 */
class CorridorStrayRescueTest {
    @Test
    void graceIsTwentyTicks() { assertEquals(20, CorridorStrayRescue.GRACE_TICKS); }

    @Test
    void onlyLivingNonSpectatorsWhoAreNotAwaitedAreRescuedAndOnlyAfterTheGrace() {
        for (boolean spectator : new boolean[] {false, true}) for (boolean alive : new boolean[] {false, true}) for (boolean awaited : new boolean[] {false, true})
            for (int waited : new int[] {0, 1, 19, 20, 21, 6000}) {
                var expected = spectator || !alive || awaited ? Verdict.IGNORE : waited >= 20 ? Verdict.RESCUE : Verdict.WAIT;
                assertEquals(expected, CorridorStrayRescue.verdict(spectator, alive, awaited, waited),
                        "spectator=" + spectator + " alive=" + alive + " awaited=" + awaited + " waited=" + waited);
            }
        assertEquals(Verdict.WAIT, CorridorStrayRescue.verdict(false, true, false, 19), "第 19 tick 還在寬限內");
        assertEquals(Verdict.RESCUE, CorridorStrayRescue.verdict(false, true, false, 20), "滿 20 ticks 送走");
        assertEquals(Verdict.IGNORE, CorridorStrayRescue.verdict(true, true, false, 6000), "旁觀者永遠不送");
        assertEquals(Verdict.IGNORE, CorridorStrayRescue.verdict(false, false, false, 6000), "死亡畫面中不送（等他重生）");
        assertEquals(Verdict.IGNORE, CorridorStrayRescue.verdict(false, true, true, 6000), "進行中旅程還沒返還的參與者不送");
    }
}
