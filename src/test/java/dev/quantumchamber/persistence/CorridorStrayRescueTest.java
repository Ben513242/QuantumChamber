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
            for (boolean blocking : new boolean[] {false, true}) for (int waited : new int[] {0, 1, 19, 20, 21, 6000}) {
                var expected = spectator && !blocking || !alive || awaited ? Verdict.IGNORE : waited >= 20 ? Verdict.RESCUE : Verdict.WAIT;
                assertEquals(expected, CorridorStrayRescue.verdict(spectator, alive, awaited, blocking, waited),
                        "spectator=" + spectator + " alive=" + alive + " awaited=" + awaited + " blocking=" + blocking + " waited=" + waited);
            }
        assertEquals(Verdict.WAIT, CorridorStrayRescue.verdict(false, true, false, false, 19), "第 19 tick 還在寬限內");
        assertEquals(Verdict.RESCUE, CorridorStrayRescue.verdict(false, true, false, false, 20), "滿 20 ticks 送走");
        assertEquals(Verdict.IGNORE, CorridorStrayRescue.verdict(true, true, false, false, 6000), "旁觀者不送");
        assertEquals(Verdict.RESCUE, CorridorStrayRescue.verdict(true, true, false, true, 20), "旁觀的人若是還占著走廊的那一趟已返還的參與者，要送走，否則那一趟收不了尾");
        assertEquals(Verdict.IGNORE, CorridorStrayRescue.verdict(false, false, false, true, 6000), "死亡畫面中不送（等他重生）");
        assertEquals(Verdict.IGNORE, CorridorStrayRescue.verdict(false, true, true, false, 6000), "進行中旅程還沒返還的參與者不送");
    }
}
