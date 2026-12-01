package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.chamber.ChamberSessionGateway.Presence;
import dev.quantumchamber.chamber.ChamberSessionGateway.StartResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M7 T7-1（T7 設計稿 2.3、3.4、4.2、5）：供電協調 B 分支的純函式 {@link ChamberPowerCoordinator#reconcileEntry}。對照表、檢查順序（電位 → 記號 → latch → 預覽 →
 * {@code activationBlocked} → start）、UNKNOWN 的已核實與未核實（M-1）、COLLAPSE／PASSAGE 斷電不取消，以及斷電清重試記號。每一案都核比較器數值與副作用次數。
 */
class M7EntryCoordinatorTest {
    private static final List<UUID> PARTICIPANTS = List.of(UUID.fromString("00000000-0000-0000-0000-0000000007e1"));

    /** M9、M-1：UNKNOWN 已核實時顯示 11，不啟動、不取消、不做資格預覽；有電沒電都一樣。 */
    @Test void unknownVerifiedShowsElevenWithoutStart() {
        var cases = new ArrayList<Executable>();
        for (boolean powered : List.of(true, false)) {
            var actions = new Actions(Presence.UNKNOWN);
            actions.verified = true;
            var next = ChamberPowerCoordinator.reconcileEntry(powered, actions);
            cases.add(() -> assertEquals(ChamberState.ARMED, next, "UNKNOWN 已核實：powered=" + powered));
            cases.add(() -> assertEquals(11, ChamberStatusSignal.forState(next)));
            cases.add(() -> assertEquals(0, actions.starts + actions.returns + actions.previews, "UNKNOWN 不啟動、不取消、不預覽：powered=" + powered));
        }
        assertAll(cases);
    }

    /** M-1：UNKNOWN 未核實（例如 session manager 還沒 attach）顯示 0，不啟動。 */
    @Test void unknownUnverifiedShowsZero() {
        var actions = new Actions(Presence.UNKNOWN);
        var next = ChamberPowerCoordinator.reconcileEntry(true, actions);
        assertAll(() -> assertEquals(ChamberState.INVALID, next),
                () -> assertEquals(0, actions.starts + actions.returns + actions.previews, "未核實不啟動"));
    }

    /** 自己的列 ARMING 或自己的 STAGING：有電顯示 7，不再啟動、不取消。 */
    @Test void armingPoweredShowsReady() {
        var actions = new Actions(Presence.ARMING);
        var next = ChamberPowerCoordinator.reconcileEntry(true, actions);
        assertAll(() -> assertEquals(ChamberState.READY, next), () -> assertEquals(7, ChamberStatusSignal.forState(next)),
                () -> assertEquals(0, actions.starts + actions.returns, "ARMING 有電不啟動也不取消"));
    }

    /** ARMING／ACTIVE（未選定）B 斷電：取消；returnToEntry 回 true（沒有旅程）時 0，回 false（轉 RETURNING 或無動作）時 11。各呼叫一次、不啟動。 */
    @Test void armingOrActiveLowCancels() {
        var cases = new ArrayList<Executable>();
        for (var presence : List.of(Presence.ARMING, Presence.ACTIVE)) for (boolean done : List.of(true, false)) {
            var actions = new Actions(presence);
            actions.returnResult = done;
            var next = ChamberPowerCoordinator.reconcileEntry(false, actions);
            var label = presence + " returnToEntry=" + done;
            cases.add(() -> assertEquals(done ? ChamberState.INVALID : ChamberState.ARMED, next, label));
            cases.add(() -> assertEquals(1, actions.returns, "B 斷電呼叫 returnToEntry 一次：" + label));
            cases.add(() -> assertEquals(0, actions.starts, "不啟動：" + label));
        }
        assertAll(cases);
    }

    /** ACTIVE（SUPERPOSITION、MEASURED）有電：11，不取消；RETURNING 不論電位：11，收尾交 SSM，不取消。 */
    @Test void activeAndReturningShowEleven() {
        var cases = new ArrayList<Executable>();
        var active = new Actions(Presence.ACTIVE);
        var activeNext = ChamberPowerCoordinator.reconcileEntry(true, active);
        cases.add(() -> assertEquals(ChamberState.ARMED, activeNext, "ACTIVE 有電"));
        cases.add(() -> assertEquals(0, active.returns + active.starts));
        for (boolean powered : List.of(true, false)) {
            var returning = new Actions(Presence.RETURNING);
            var next = ChamberPowerCoordinator.reconcileEntry(powered, returning);
            cases.add(() -> assertEquals(ChamberState.ARMED, next, "RETURNING powered=" + powered));
            cases.add(() -> assertEquals(0, returning.returns + returning.starts, "RETURNING 不取消、不啟動：powered=" + powered));
        }
        assertAll(cases);
    }

    /** M12（設計稿 4.2）：COLLAPSE 一律 11；PASSAGE 有電 15、沒電 11。兩者斷電都不呼叫 returnToEntry、不啟動。 */
    @Test void collapseAndPassageNeverReturnOnLow() {
        var cases = new ArrayList<Executable>();
        for (var presence : List.of(Presence.COLLAPSE, Presence.PASSAGE)) for (boolean powered : List.of(true, false)) {
            var actions = new Actions(presence);
            var next = ChamberPowerCoordinator.reconcileEntry(powered, actions);
            var label = presence + " powered=" + powered;
            var expected = presence == Presence.PASSAGE && powered ? ChamberState.PASSAGE : ChamberState.ARMED;
            cases.add(() -> assertEquals(expected, next, label));
            cases.add(() -> assertEquals(expected == ChamberState.PASSAGE ? 15 : 11, ChamberStatusSignal.forState(next), "比較器：" + label));
            cases.add(() -> assertEquals(0, actions.returns, "不呼叫 returnToEntry：" + label));
            cases.add(() -> assertEquals(0, actions.starts, "不啟動：" + label));
        }
        assertAll(cases);
    }

    /** NONE／BUSY 未核實（PENDING、異身分、錯 frame、原艙不在）：0，不啟動、不預覽。 */
    @Test void noneOrBusyUnverifiedShowsZero() {
        var cases = new ArrayList<Executable>();
        for (var presence : List.of(Presence.NONE, Presence.BUSY)) for (boolean powered : List.of(true, false)) {
            var actions = new Actions(presence);
            var next = ChamberPowerCoordinator.reconcileEntry(powered, actions);
            var label = presence + " powered=" + powered;
            cases.add(() -> assertEquals(ChamberState.INVALID, next, label));
            cases.add(() -> assertEquals(0, actions.starts + actions.returns + actions.previews, "未核實不啟動、不預覽：" + label));
        }
        assertAll(cases);
    }

    /** 同艙其他端 busy（已核實）：11，不啟動、不預覽。 */
    @Test void busyVerifiedShowsElevenWithoutStart() {
        var actions = new Actions(Presence.BUSY);
        actions.verified = true;
        var next = ChamberPowerCoordinator.reconcileEntry(true, actions);
        assertAll(() -> assertEquals(ChamberState.ARMED, next), () -> assertEquals(11, ChamberStatusSignal.forState(next)),
                () -> assertEquals(0, actions.starts + actions.returns + actions.previews, "其他端 busy 不啟動、不預覽"));
    }

    /** M16、設計稿 3.4：B 斷電時每一種 presence 都先清重試記號；NONE 已核實沒電顯示 0。斷電取消（ARMING、returnToEntry 成功）之後記號為假。 */
    @Test void lowClearsRetryForEveryPresence() {
        var cases = new ArrayList<Executable>();
        for (var presence : Presence.values()) {
            var actions = new Actions(presence);
            actions.verified = true;
            actions.retry = true;
            var next = ChamberPowerCoordinator.reconcileEntry(false, actions);
            boolean retryAfter = actions.retry;
            int clearedBeforePresence = actions.clearedBeforePresence;
            cases.add(() -> assertFalse(retryAfter, "B 斷電清記號：" + presence));
            cases.add(() -> assertEquals(1, clearedBeforePresence, "記號在讀 presence 之前清：" + presence));
            if (presence == Presence.NONE) cases.add(() -> assertEquals(ChamberState.INVALID, next, "NONE 已核實沒電：0"));
        }
        var cancelled = new Actions(Presence.ARMING);
        cancelled.retry = true;
        cancelled.returnResult = true;
        var next = ChamberPowerCoordinator.reconcileEntry(false, cancelled);
        boolean retryAfterCancel = cancelled.retry;
        cases.add(() -> assertEquals(ChamberState.INVALID, next, "自己的 STAGING 斷電取消：0"));
        cases.add(() -> assertFalse(retryAfterCancel, "B 斷電造成的取消之後記號為假"));
        var powered = new Actions(Presence.ARMING);
        powered.retry = true;
        ChamberPowerCoordinator.reconcileEntry(true, powered);
        boolean retryWhilePowered = powered.retry;
        cases.add(() -> assertTrue(retryWhilePowered, "有電時不清記號"));
        assertAll(cases);
    }

    /**
     * NONE 已核實、有電的檢查順序（設計稿 2.3）：記號 → latch → 資格預覽 → {@code activationBlocked} → start。記號與 latch 回 3 且不做預覽；預覽不通過回預覽的狀態；
     * {@code activationBlocked} 在預覽之後回 3；全部通過才 start。M6（B 分支不看 latch）、M10（不看 activationBlocked）。
     */
    @Test void noneChecksRetryLatchPreviewBlockedThenStart() {
        var cases = new ArrayList<Executable>();
        var retry = verifiedNone();
        retry.retry = true;
        retry.latched = true;
        retry.blocked = true;
        var retryNext = ChamberPowerCoordinator.reconcileEntry(true, retry);
        cases.add(() -> assertEquals(ChamberState.IDLE, retryNext, "記號：3"));
        cases.add(() -> assertEquals(0, retry.previews + retry.starts, "記號在預覽之前"));
        var latched = verifiedNone();
        latched.latched = true;
        latched.blocked = true;
        var latchedNext = ChamberPowerCoordinator.reconcileEntry(true, latched);
        cases.add(() -> assertEquals(ChamberState.IDLE, latchedNext, "latch：3"));
        cases.add(() -> assertEquals(0, latched.previews + latched.starts, "latch 在預覽之前"));
        for (var readiness : List.of(ChamberState.INVALID, ChamberState.IDLE)) {
            var rejected = verifiedNone();
            rejected.blocked = true;
            rejected.preview = new ArmAttemptResult(false, readiness, List.of(), Set.of(ArmAttemptResult.Failure.INVALID_STRUCTURE));
            var next = ChamberPowerCoordinator.reconcileEntry(true, rejected);
            cases.add(() -> assertEquals(readiness, next, "預覽不通過回預覽的狀態：" + readiness));
            cases.add(() -> assertEquals(1, rejected.previews, "預覽一次"));
            cases.add(() -> assertEquals(0, rejected.starts, "預覽不通過不啟動"));
        }
        var blocked = verifiedNone();
        blocked.blocked = true;
        var blockedNext = ChamberPowerCoordinator.reconcileEntry(true, blocked);
        cases.add(() -> assertEquals(ChamberState.IDLE, blockedNext, "activationBlocked：3"));
        cases.add(() -> assertEquals(1, blocked.previews, "activationBlocked 在預覽之後"));
        cases.add(() -> assertEquals(0, blocked.starts, "activationBlocked 不啟動"));
        var ready = verifiedNone();
        var readyNext = ChamberPowerCoordinator.reconcileEntry(true, ready);
        cases.add(() -> assertEquals(ChamberState.READY, readyNext, "全部通過：start → STAGING → 7"));
        cases.add(() -> assertEquals(1, ready.starts, "start 一次"));
        cases.add(() -> assertEquals(PARTICIPANTS, ready.startedWith, "start 帶預覽的參與者"));
        assertAll(cases);
    }

    /** start 的結果對比較器：STAGING、REJECTED（被拒或測試鉤子擋下）→ 7；ARMED_ONLY、STARTED（SSM 不會回）→ 11。 */
    @Test void startResultsMapToComparator() {
        var cases = new ArrayList<Executable>();
        for (var result : StartResult.values()) {
            var actions = verifiedNone();
            actions.startResult = result;
            var next = ChamberPowerCoordinator.reconcileEntry(true, actions);
            var expected = result == StartResult.STAGING || result == StartResult.REJECTED ? ChamberState.READY : ChamberState.ARMED;
            cases.add(() -> assertEquals(expected, next, "start=" + result));
        }
        assertAll(cases);
    }

    /** 已核實的 NONE 沒電：0，不預覽、不啟動、不取消（沒有旅程可取消）。 */
    @Test void noneVerifiedLowShowsZeroWithoutStart() {
        var actions = verifiedNone();
        var next = ChamberPowerCoordinator.reconcileEntry(false, actions);
        assertAll(() -> assertEquals(ChamberState.INVALID, next),
                () -> assertEquals(0, actions.previews + actions.starts + actions.returns, "沒電不預覽、不啟動、不取消"));
    }

    private static Actions verifiedNone() {
        var actions = new Actions(Presence.NONE);
        actions.verified = true;
        return actions;
    }

    /** 一座 B 的 {@code EntryActions}：{@code retry} 是 Controller 上的重試記號，{@code latched} 是 latch，{@code blocked} 是 activationBlocked。 */
    private static final class Actions implements ChamberPowerCoordinator.EntryActions {
        Presence presence;
        boolean verified;
        boolean retry;
        boolean latched;
        boolean blocked;
        boolean returnResult;
        ArmAttemptResult preview = new ArmAttemptResult(true, ChamberState.READY, PARTICIPANTS, Set.of());
        StartResult startResult = StartResult.STAGING;
        List<UUID> startedWith;
        int starts;
        int returns;
        int previews;
        int clears;
        int clearedBeforePresence;
        private boolean presenceRead;

        Actions(Presence presence) { this.presence = presence; }

        @Override public Presence presence() { presenceRead = true; return presence; }
        @Override public boolean verified() { return verified; }
        @Override public boolean retryRequiresReclose() { return retry; }
        @Override public void clearRetry() {
            clears++;
            if (!presenceRead) clearedBeforePresence++;
            retry = false;
        }
        @Override public boolean latched() { return latched; }
        @Override public boolean activationBlocked() { return blocked; }
        @Override public ArmAttemptResult readiness() { previews++; return preview; }
        @Override public StartResult start(List<UUID> participants) {
            starts++;
            startedWith = participants;
            return startResult;
        }
        @Override public boolean returnToEntry() { returns++; return returnResult; }
    }
}
