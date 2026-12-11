package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.quantumchamber.persistence.SessionRecoveryState.TerminalResult;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * M9 T10（spec 2.3、2.4、[D-2]、V06 (1)(4) 的決策部分）：舊列逾時的純決策（{@link LegacyPrepareTimeout}）。
 * <ul>
 * <li>取消（checked 終局）的每一種結果之後這個 tick 怎麼走：已終局；寫出之前被拒或寫出失敗而還原時照常推進；寫出結果不明時停止推進。</li>
 * <li>取消的嘗試只在逾時之後、而且在自己的 per-SID 退避（200→12000，獨立於 {@code Track.backoff}）之外。</li>
 * </ul>
 */
class M9LegacyPrepareTimeoutTest {
    /** spec 2.3：REMOVED → 收尾；REJECTED／RESTORED → 照常推進；QUARANTINED／ROLL_FORWARD_PENDING → 這個 tick 停止推進。每一種結果都有對應（窮舉）。 */
    @Test
    void afterTerminateMapsEveryStatus() {
        var expected = new EnumMap<TerminalResult.Status, LegacyPrepareTimeout.Next>(TerminalResult.Status.class);
        expected.put(TerminalResult.Status.REMOVED, LegacyPrepareTimeout.Next.ENDED);
        expected.put(TerminalResult.Status.REJECTED, LegacyPrepareTimeout.Next.ADVANCE);
        expected.put(TerminalResult.Status.RESTORED, LegacyPrepareTimeout.Next.ADVANCE);
        expected.put(TerminalResult.Status.QUARANTINED, LegacyPrepareTimeout.Next.HALT);
        expected.put(TerminalResult.Status.ROLL_FORWARD_PENDING, LegacyPrepareTimeout.Next.HALT);
        assertEquals(TerminalResult.Status.values().length, expected.size(), "fixture：每一種終局結果都列出");
        var actual = new EnumMap<TerminalResult.Status, LegacyPrepareTimeout.Next>(TerminalResult.Status.class);
        for (var status : TerminalResult.Status.values()) actual.put(status, LegacyPrepareTimeout.afterTerminate(status));
        assertEquals(expected, actual);
    }

    /**
     * spec 2.3、2.4、[D-2]：逾時之前不嘗試；逾時之後第一個 tick 就嘗試；取消一直失敗時，依自己的退避 200、400、800、…、12000（之後固定 12000）重試，
     * 不是每個 tick 重試。這裡只用取消自己的 {@link CollapseBackoff}，不經 {@code Track.backoff}。
     */
    @Test
    void cancelAttemptsFollowTheirOwnBackoffUpTo12000() {
        long since = 1000, limit = 6000, expiry = since + limit;
        var cancel = new CollapseBackoff();
        var attempts = new ArrayList<Long>();
        for (long now = since; now <= expiry + 40_000; now++) {
            if (LegacyPrepareTimeout.attemptCancel(since, now, limit, cancel)) {
                attempts.add(now - expiry);
                cancel.failed(now);
            }
        }
        assertEquals(List.of(0L, 200L, 600L, 1400L, 3000L, 6200L, 12600L, 24600L, 36600L), attempts,
                "逾時那一刻嘗試，之後依 200→12000 的退避（相對到期的 tick）");
    }

    /**
     * T11 Step 0（T10 品質 M-1）：{@code afterTick} 的逐筆處置（收斂成移除的補設與釋放、等著 chunk 的 latch）一筆丟出例外時，之後的筆照樣處置、例外不往外丟（同一個 tick 的
     * {@code applyPending} 不被跳過）；只回傳成功的那些（呼叫端只把它們從待處理中移除，丟出的那一筆留到下一個 tick 重試），丟出的交給失敗的處置。
     */
    @Test
    void isolatedKeepsGoingAfterAFailure() {
        var ran = new ArrayList<String>();
        var failed = new ArrayList<String>();
        var done = LegacyPrepareTimeout.isolated(List.of("a", "boom", "b", "notYet"), item -> {
            ran.add(item);
            if (item.equals("boom")) throw new IllegalStateException("注入的例外");
            return !item.equals("notYet");
        }, (item, failure) -> failed.add(item + "：" + failure.getMessage()));
        assertAll(
                () -> assertEquals(List.of("a", "boom", "b", "notYet"), ran, "丟出之後的筆照樣處置"),
                () -> assertEquals(List.of("a", "b"), done, "只回傳成功（回 true、沒有丟出）的那些"),
                () -> assertEquals(List.of("boom：注入的例外"), failed, "丟出的交給失敗的處置"));
    }

    /**
     * M9 T12 Step 0（T11 品質 M-1）：{@code CollapseService.terminated} 的釋放丟出（例外注入）時不 forget：收斂成移除的那一筆仍在待處理、下一個 tick 重試；WARN 去重只留這一筆，重試成功時
     * 才一起清掉。釋放沒有丟出時，forget 排在釋放之後。這裡以 {@link LegacyPrepareTimeout#releaseThenForget} 與 {@link LegacyPrepareTimeout#isolated} 照 {@code afterTick} 的接法組起來；
     * {@code forget} 照 {@link LegacyPrepareTimeout#forget} 清待處理與 WARN 去重。
     */
    @Test
    void releaseFailureKeepsTheTimeoutMemoryForTheNextTick() {
        var unresolved = new java.util.LinkedHashSet<>(List.of("S"));
        var warned = new java.util.HashMap<String, String>();
        var order = new ArrayList<String>();
        boolean[] releaseFails = {true};
        java.util.function.Predicate<String> convergedRemoval = sid -> {
            LegacyPrepareTimeout.releaseThenForget(() -> {
                order.add("release " + sid);
                if (releaseFails[0]) throw new IllegalStateException("注入：釋放丟出");
            }, () -> {
                order.add("forget " + sid);
                unresolved.remove(sid);
                warned.remove(sid);
            });
            return true;
        };
        // 第一個 tick：釋放丟出。
        for (var sid : LegacyPrepareTimeout.isolated(List.copyOf(unresolved), convergedRemoval, (sid, failure) -> warned.put(sid, failure.getMessage()))) {
            unresolved.remove(sid);
            warned.remove(sid);
        }
        var afterFailure = List.copyOf(order);
        boolean keptAfterFailure = unresolved.contains("S") && warned.equals(java.util.Map.of("S", "注入：釋放丟出"));
        // 第二個 tick：釋放成功。
        releaseFails[0] = false;
        for (var sid : LegacyPrepareTimeout.isolated(List.copyOf(unresolved), convergedRemoval, (sid, failure) -> warned.put(sid, failure.getMessage()))) {
            unresolved.remove(sid);
            warned.remove(sid);
        }
        assertAll(
                () -> assertEquals(List.of("release S"), afterFailure, "釋放丟出時不 forget"),
                () -> assertEquals(true, keptAfterFailure, "留在待處理、WARN 去重只有這一筆（下一個 tick 重試）"),
                () -> assertEquals(List.of("release S", "release S", "forget S"), order, "重試成功：forget 排在釋放之後"),
                () -> assertEquals(true, unresolved.isEmpty() && warned.isEmpty(), "重試成功之後待處理與 WARN 去重都清掉"));
    }

    /** 不在 PREPARE（{@code since < 0}）或還沒到期時不嘗試；到期而在取消的退避期內也不嘗試。 */
    @Test
    void attemptCancelOnlyWhenExpiredAndOutsideItsBackoff() {
        var fresh = new CollapseBackoff();
        var backingOff = new CollapseBackoff();
        backingOff.failed(10_000);
        Map<String, Boolean> actual = Map.of(
                "since<0", LegacyPrepareTimeout.attemptCancel(-1, 1_000_000, 6000, fresh),
                "5999", LegacyPrepareTimeout.attemptCancel(0, 5999, 6000, fresh),
                "6000", LegacyPrepareTimeout.attemptCancel(0, 6000, 6000, fresh),
                "退避期內", LegacyPrepareTimeout.attemptCancel(0, 10_199, 6000, backingOff),
                "退避期過", LegacyPrepareTimeout.attemptCancel(0, 10_200, 6000, backingOff));
        assertAll(
                () -> assertEquals(false, actual.get("since<0")),
                () -> assertEquals(false, actual.get("5999")),
                () -> assertEquals(true, actual.get("6000")),
                () -> assertEquals(false, actual.get("退避期內")),
                () -> assertEquals(true, actual.get("退避期過")));
    }
}
