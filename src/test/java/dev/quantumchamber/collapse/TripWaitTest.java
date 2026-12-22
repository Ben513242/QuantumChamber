package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.chamber.M9Feedback;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;

/**
 * 1.3.3 S11：選門之後等待的計時（{@link TripWait}）、位準判斷（{@link EntryWatch#level}）與提示的對照（{@link TripWaitNotices#reason}），不經 server。防的是：等待沒有上限讓艙永久
 * 占用；等待與準備反覆切換時總時間永遠不到期；改成位準之後在條件邊界上來回。
 */
class TripWaitTest {
    static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    static final BooleanSupplier NOT_READ = () -> { throw new AssertionError("不需要時不應讀條件的位準"); };

    @Test void oneSegmentExpiresAtTheLimitAndNotBefore() {
        var wait = new TripWait();
        assertFalse(wait.expired(100, 6000), "還沒等待過：不到期");
        wait.waiting(100);
        wait.waiting(101);
        assertEquals(100, wait.since(), "一段從第一個等待的 tick 起算，之後的等待 tick 不改起點");
        assertFalse(wait.expired(6099, 6000), "滿上限的前一個 tick 不到期");
        assertTrue(wait.expired(6100, 6000), "同一段等待連續滿上限：到期");
    }

    @Test void resumingEndsTheSegmentAndTheNextOneStartsFromZero() {
        var wait = new TripWait();
        wait.waiting(0);
        wait.resumed();
        assertTrue(wait.since() < 0, "進入準備之後不在等待");
        assertFalse(wait.expired(50_000, 6000), "不在等待時不到期（準備期間不因等待的時限被取消）");
        wait.waiting(1000);
        assertEquals(1000, wait.since(), "新的一段從自己的第一個 tick 起算");
        assertFalse(wait.expired(6999, 6000), "新的一段還沒滿上限");
        assertTrue(wait.expired(7000, 6000), "新的一段滿上限");
    }

    /** 等待 1 tick、準備 99 ticks 反覆切換：每一段等待都遠小於上限，仍在第一次等待起滿兩倍上限、而且正在等待時到期。 */
    @Test void flipFloppingBetweenWaitingAndPreparingStillExpiresAtTheTotalCap() {
        var wait = new TripWait();
        int limit = 6000;
        Integer expiredAt = null;
        for (int now = 0; now <= 20_000 && expiredAt == null; now++) {
            if (now % 100 == 0) {
                wait.waiting(now);
                if (wait.expired(now, limit)) expiredAt = now;
            } else if (now % 100 == 1) wait.resumed();
        }
        assertEquals(Integer.valueOf(TripWait.TOTAL_FACTOR * limit), expiredAt, "反覆切換時在第一次等待起滿 2×上限的那個等待 tick 到期");
        assertEquals(0, wait.first(), "總時間從第一次等待起算，進入準備不重設");
    }

    @Test void restartResetsBothClocks() {
        var wait = new TripWait();
        wait.waiting(0);
        wait.resumed();
        wait.restart();
        wait.waiting(20_000);
        assertEquals(20_000, wait.first(), "restart 之後總時間從下一次等待起算");
        assertFalse(wait.expired(25_999, 6000), "restart 之後不因為先前的等待而到期");
        assertTrue(wait.expired(26_000, 6000), "之後照單段上限到期");
    }

    /** 每次閘門失效之後自動繼續的退避加倍；同一趟旅程不重設，所以閃爍的電路不會讓準備每個 tick 進出。 */
    @Test void everyLostGateDoublesTheHoldBeforeAutoResume() {
        var wait = new TripWait();
        assertTrue(wait.holdReady(0), "沒有失效過：沒有退避");
        wait.gateLost(1000);
        assertFalse(wait.holdReady(1199), "第一次失效之後 200 ticks 內不自動繼續");
        assertTrue(wait.holdReady(1200), "滿 200 ticks 之後可以自動繼續");
        wait.resumed();
        wait.gateLost(1300);
        assertFalse(wait.holdReady(1699), "第二次失效：400 ticks（進入準備不重設退避）");
        assertTrue(wait.holdReady(1700), "滿 400 ticks");
        for (int i = 0; i < 10; i++) wait.gateLost(2000);
        assertEquals(2000 + 1200, wait.holdUntil(), "退避的上限是 1200 ticks");
        assertFalse(wait.holdReady(3199));
        assertTrue(wait.holdReady(3200));
        assertTrue(TripWait.MAX_HOLD_TICKS < PrepareTimeout.LIMIT_TICKS / 2, "間隔要遠短於等待的時限，否則條件恢復、人也在艙內，仍會等到取消");
    }

    /** 回家旅程的準備不設上限：等待過一次、準備了很久，閘門閃一下時總時間不能立刻到期；真的等待滿總上限時照樣到期。 */
    @Test void preparingTimeOfAHomeTripDoesNotCountTowardsTheTotalCap() {
        var wait = new TripWait();
        wait.waiting(0);
        wait.resumed();
        wait.excludePreparing(50_000 - 100);
        wait.waiting(50_000);
        assertFalse(wait.expired(50_000, 6000), "只等待過 100 ticks：不到期");
        assertFalse(wait.expired(55_999, 6000));
        assertTrue(wait.expired(56_000, 6000), "這一段等待滿單段上限照樣到期");
        var untouched = new TripWait();
        untouched.excludePreparing(1000);
        assertTrue(untouched.first() < 0, "還沒等待過時不受影響");
    }

    @Test void resumeTakesAnEdgeAtOnceAndOtherwiseNeedsTheHoldAndTheLevel() {
        assertTrue(TripWait.resume(true, false, NOT_READ), "原參與者由艙外進入的邊緣：立即繼續，不看退避也不再讀位準");
        assertFalse(TripWait.resume(false, false, NOT_READ), "沒有邊緣、在退避期內：不繼續，也不讀位準");
        assertTrue(TripWait.resume(false, true, () -> true), "沒有邊緣、退避期外、條件成立：自動繼續");
        assertFalse(TripWait.resume(false, true, () -> false), "條件不成立：不繼續");
    }

    @Test void levelNeedsAnAvailableParticipantInsideAndAnOkSource() {
        assertTrue(EntryWatch.level(Set.of(A), id -> true, () -> SourceSignal.OK), "有可用的原參與者在艙內、來源艙 OK");
        assertFalse(EntryWatch.level(Set.of(), id -> true, () -> { throw new AssertionError("沒有人在艙內時不查詢來源艙"); }), "沒有人在艙內");
        assertFalse(EntryWatch.level(Set.of(A), id -> false, () -> { throw new AssertionError("沒有可用的人時不查詢來源艙"); }), "在艙內的人被別趟占用");
        for (var signal : SourceSignal.values()) {
            if (signal == SourceSignal.OK) continue;
            assertFalse(EntryWatch.level(Set.of(A), id -> true, () -> signal), "來源艙不是 OK：" + signal);
        }
    }

    /** 一般門列的等待到期：取消會凍結結案，當站不合法時收不了尾（艙永久占用），所以只有當站合法才取消。 */
    @Test void generalWaitExpiryCancelsOnlyWhenTheStationCanFinishTheClosure() {
        var valid = HomeEndpointAuthority.EntryStatus.VALID;
        assertEquals(GeneralPrepareTimeout.WaitExpiry.CANCEL, GeneralPrepareTimeout.waitExpiry(SourceSignal.LOW, valid, false), "只是沒電：取消");
        assertEquals(GeneralPrepareTimeout.WaitExpiry.CANCEL, GeneralPrepareTimeout.waitExpiry(SourceSignal.OK, valid, false), "條件都好、只是沒有人在艙內：取消");
        for (var status : HomeEndpointAuthority.EntryStatus.values()) {
            assertEquals(GeneralPrepareTimeout.WaitExpiry.KEEP_WAITING, GeneralPrepareTimeout.waitExpiry(SourceSignal.INVALID, status, true), "外殼不完整：不取消也不封存 " + status);
            assertEquals(GeneralPrepareTimeout.WaitExpiry.KEEP_WAITING, GeneralPrepareTimeout.waitExpiry(SourceSignal.NOT_LOADED, status, false), "沒載入：繼續等待 " + status);
            assertEquals(GeneralPrepareTimeout.WaitExpiry.SEAL, GeneralPrepareTimeout.waitExpiry(SourceSignal.LOW, status, true), "外殼完好、權威會封存：封存 " + status);
            if (status != valid) assertEquals(GeneralPrepareTimeout.WaitExpiry.KEEP_WAITING, GeneralPrepareTimeout.waitExpiry(SourceSignal.LOW, status, false),
                    "權威不是 VALID 也不封存（技術等待、UNKNOWN）：繼續等待 " + status);
        }
    }

    @Test void noticesNameWhatTheTripIsWaitingFor() {
        assertEquals(Optional.of(M9Feedback.Message.TRIP_WAIT_UNPOWERED), TripWaitNotices.reason(SourceSignal.LOW));
        assertEquals(Optional.of(M9Feedback.Message.TRIP_WAIT_DISABLED), TripWaitNotices.reason(SourceSignal.DISABLED));
        assertEquals(Optional.of(M9Feedback.Message.TRIP_WAIT_STRUCTURE), TripWaitNotices.reason(SourceSignal.INVALID));
        assertEquals(Optional.of(M9Feedback.Message.TRIP_WAIT_RESUMING), TripWaitNotices.reason(SourceSignal.OK));
        assertEquals(Optional.empty(), TripWaitNotices.reason(SourceSignal.NOT_LOADED), "來源艙沒載入時不提示");
    }
}
