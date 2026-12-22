package dev.quantumchamber.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** 1.3.3 S10：任何人最多被旅程占住 5 分鐘。防的風險：計時算錯，把正常返還中或時限內已返還的人提早放開（他會由救援送到重生點，而不是回艙）。 */
class ReturnWaitTest {
    private static final UUID SID = UUID.randomUUID(), OTHER = UUID.randomUUID(), A = UUID.randomUUID(), B = UUID.randomUUID();

    @Test
    void productionLimitIsFiveMinutes() {
        assertEquals(6000, ReturnWait.LIMIT_TICKS);
        assertEquals(6000, ReturnWait.limitTicks(), "production 的上限就是常數（testmod 才覆寫）");
    }

    @Test
    void expiresOnlyAfterTheLimitOfContinuousAbsence() {
        var wait = new ReturnWait();
        assertFalse(wait.expired(SID, A, true, 100, 6000), "第一次看到不在：開始計時");
        assertFalse(wait.expired(SID, A, true, 6099, 6000), "差 1 tick 還沒到");
        assertTrue(wait.expired(SID, A, true, 6100, 6000), "滿 6000 ticks");
        assertTrue(wait.expired(SID, A, true, 6101, 6000), "寫入失敗時下一個 tick 仍是逾時，可以重試");
    }

    @Test
    void comingBackClearsTheTimer() {
        var wait = new ReturnWait();
        assertFalse(wait.expired(SID, A, true, 0, 6000));
        assertFalse(wait.expired(SID, A, false, 5000, 6000), "已返還或不再需要返還：清除");
        assertFalse(wait.expired(SID, A, true, 5999, 6000), "重新計時，從 5999 起算");
        assertFalse(wait.expired(SID, A, true, 11998, 6000));
        assertTrue(wait.expired(SID, A, true, 11999, 6000));
    }

    @Test
    void waitingNoticeIsDueEveryTenSecondsWhileTimed() {
        var wait = new ReturnWait();
        assertEquals(200, ReturnWait.NOTICE_TICKS);
        assertFalse(wait.noticeDue(SID, A, 500), "沒有在計時就沒有提示");
        wait.expired(SID, A, true, 1000, 6000);
        assertFalse(wait.noticeDue(SID, A, 1000));
        assertFalse(wait.noticeDue(SID, A, 1199));
        assertTrue(wait.noticeDue(SID, A, 1200), "滿 200 ticks 第一則");
        assertFalse(wait.noticeDue(SID, A, 1201));
        assertTrue(wait.noticeDue(SID, A, 1400), "之後每 200 ticks");
        wait.expired(SID, A, false, 1401, 6000);
        assertFalse(wait.noticeDue(SID, A, 1600), "返還之後不再提示");
    }

    @Test
    void eachTripAndPlayerIsTimedSeparatelyAndEndedTripsAreForgotten() {
        var wait = new ReturnWait();
        wait.expired(SID, A, true, 0, 6000);
        wait.expired(OTHER, B, true, 3000, 6000);
        assertTrue(wait.expired(SID, A, true, 6000, 6000));
        assertFalse(wait.expired(OTHER, B, true, 6000, 6000));
        wait.retain(Set.of(OTHER));
        assertFalse(wait.expired(SID, A, true, 6001, 6000), "旅程紀錄不在之後忘掉它的計時");
        assertTrue(wait.expired(OTHER, B, true, 9000, 6000));
    }
}
