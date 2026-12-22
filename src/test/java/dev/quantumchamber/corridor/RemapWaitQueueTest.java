package dev.quantumchamber.corridor;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 1.4.0 W1：等待走廊空間的先後順序。防的風險：後到的隊一直搶走空出來的空間（先到的餓死），或要不到空間的隊首把後面要得到的隊全部卡住。
 */
class RemapWaitQueueTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2), C = new UUID(0, 3);

    @Test void nobodyWaitingMeansAttemptRightAway() {
        var queue = new RemapWaitQueue();
        queue.beginTick(100, sid -> true);
        assertTrue(queue.mayAttempt(A, 100));
        assertFalse(queue.waiting(A), "沒被拒就不在等待序");
    }

    @Test void refusedTeamThatOnlyNeedsToWaitBlocksTeamsBehindIt() {
        var queue = new RemapWaitQueue();
        queue.beginTick(100, sid -> true);
        queue.refused(A, 100, true);
        assertFalse(queue.mayAttempt(B, 100), "同一個 tick 後面的隊不試");
        assertEquals(List.of(A, B), queue.order(), "後到的排在隊尾");
        queue.beginTick(101, sid -> true);
        assertFalse(queue.mayAttempt(A, 101), "還沒到下一輪");
        assertFalse(queue.mayAttempt(C, 101), "新來的也不能趁兩輪之間插隊");
        queue.beginTick(100 + RemapWaitQueue.RETRY_TICKS, sid -> true);
        assertTrue(queue.mayAttempt(A, 110), "下一輪隊首先試");
        queue.refused(A, 110, true);
        assertFalse(queue.mayAttempt(B, 110));
        assertEquals(100, queue.since(A), "再次被拒不重算等待的起點");
        queue.beginTick(120, sid -> true);
        assertTrue(queue.mayAttempt(A, 120));
        queue.leave(A);
        assertTrue(queue.mayAttempt(B, 120), "隊首拿到之後，同一輪輪到下一隊");
    }

    @Test void refusedTeamThatCannotFitEvenWhenIdleDoesNotBlock() {
        var queue = new RemapWaitQueue();
        queue.beginTick(100, sid -> true);
        queue.refused(A, 100, false);
        assertTrue(queue.mayAttempt(B, 100), "隊首就算別隊都靜止也放不下時，後面的隊照樣可以試");
        queue.beginTick(110, sid -> true);
        assertEquals(List.of(A), queue.order(), "它仍排在最前面，每一輪先試");
        assertTrue(queue.mayAttempt(A, 110));
    }

    @Test void teamsThatCanNoLongerChangePageAreDropped() {
        var queue = new RemapWaitQueue();
        queue.beginTick(100, sid -> true);
        queue.refused(A, 100, true);
        queue.refused(B, 100, true);
        queue.beginTick(101, sid -> !sid.equals(A));
        assertEquals(List.of(B), queue.order(), "返還、選門或結束的那一趟不留在等待序");
        assertEquals(-1, queue.since(A));
        queue.beginTick(102, sid -> false);
        assertTrue(queue.order().isEmpty());
        queue.beginTick(103, sid -> true);
        assertTrue(queue.mayAttempt(C, 103), "等待序清空之後，新的請求當下就試");
    }

    /** 每一隊的每一段等待各記一次（管理員查問題時每一隊都看得到）：先排隊等輪次、之後才真的被拒的隊也算第一次；離開之後再等是新的一段。 */
    @Test void everyTeamReportsItsFirstRefusalOncePerWait() {
        var queue = new RemapWaitQueue();
        queue.beginTick(100, sid -> true);
        assertTrue(queue.refused(A, 100, true), "第一隊第一次被拒");
        assertFalse(queue.mayAttempt(B, 100), "第二隊先排隊等輪次");
        queue.beginTick(100 + RemapWaitQueue.RETRY_TICKS, sid -> true);
        assertFalse(queue.refused(A, 110, false), "同一段等待不重複");
        assertTrue(queue.refused(B, 110, false), "排隊之後才被拒的隊也記一次");
        queue.leave(B);
        queue.beginTick(100 + 2 * RemapWaitQueue.RETRY_TICKS, sid -> !sid.equals(A));
        assertTrue(queue.refused(B, 120, false), "離開之後再等是新的一段");
        assertTrue(queue.refused(A, 120, false), "不再可以換頁而被移除的隊，之後再等也是新的一段");
    }
}
