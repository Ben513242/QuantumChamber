package dev.quantumchamber.persistence;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** 1.3.3 S18：停止自動存檔期間旅程先等，但不能永遠等下去（長期 {@code /save-off} 的伺服器、備份腳本中斷）。 */
class SavingPauseTest {
    @Test void waitsWhileSavingIsOffAndGoesOnAsSoonAsItIsBackOn() {
        var pause = new SavingPause();
        assertFalse(pause.holds(false, 100));
        assertTrue(pause.holds(true, 101));
        assertTrue(pause.holds(true, 101 + SavingPause.LIMIT_TICKS - 1), "滿 30 分鐘之前都等");
        assertFalse(pause.holds(false, 200), "恢復自動存檔就不等");
    }

    @Test void stopsWaitingAfterThirtyMinutesUntilSavingWasTurnedOnOnce() {
        var pause = new SavingPause();
        assertTrue(pause.holds(true, 50));
        assertFalse(pause.holds(true, 50 + 36000), "滿 30 分鐘不再當成備份");
        assertFalse(pause.holds(true, 50 + 90000), "之後也不再等");
        assertFalse(pause.holds(false, 200000));
        assertTrue(pause.holds(true, 200001), "恢復過一次之後，下一次備份重新起算");
    }

    @Test void anotherServerStartsOver() {
        var pause = new SavingPause();
        assertTrue(pause.holds(true, 500000));
        assertTrue(pause.holds(true, 3), "換了 server（tick 變小）重新起算");
        assertTrue(pause.holds(true, 3 + SavingPause.LIMIT_TICKS - 1));
        assertFalse(pause.holds(true, 3 + SavingPause.LIMIT_TICKS));
    }
}
