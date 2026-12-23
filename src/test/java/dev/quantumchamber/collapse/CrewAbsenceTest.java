package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** 1.5.0 P5：準備好了但沒有任何隊員在線時先不開通道；有人在線就開，最多等約 5 分鐘，每段等待只記一次 log。 */
class CrewAbsenceTest {
    @Test void waitsOnlyWhileNobodyIsOnlineAndNotForever() {
        var absence = new CrewAbsence();
        var logged = new AtomicInteger();
        assertFalse(absence.holds(true, 100, logged::incrementAndGet), "有人在線：馬上開");
        assertTrue(absence.holds(false, 101, logged::incrementAndGet), "沒有人在線：先不開");
        assertTrue(absence.holds(false, 101 + 6000 - 1, logged::incrementAndGet), "還沒到上限");
        assertFalse(absence.holds(false, 101 + 6000, logged::incrementAndGet), "到了上限：照原本的方式開");
        assertEquals(1, logged.get(), "同一段等待只記一次");
        assertAll(
                () -> assertFalse(absence.holds(true, 8000, logged::incrementAndGet), "有人回來：開"),
                () -> assertTrue(absence.holds(false, 8001, logged::incrementAndGet), "又都離線：重新計時"),
                () -> assertEquals(2, logged.get(), "新的一段再記一次"),
                () -> {
                    absence.reset();
                    assertTrue(absence.holds(false, 30000, logged::incrementAndGet), "重新開始準備：不沿用很久以前的起點");
                });
    }
}
