package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.quantumchamber.collapse.HomeClosure.PrepareTimeoutResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * M9 T11（spec 2.3、2.4、[D-2]、V06 (1)(4) 的決策部分）：一般門列逾時的純決策（{@link GeneralPrepareTimeout}）。
 * <ul>
 * <li>取消（{@code HomeClosure.onPrepareTimedOut}）的每一種結果之後這個 tick 怎麼走：CLOSE 已 checked → 由 HomeClosure 收尾；沒有 mint 或沒有 checked 而 journal 仍是開頭讀到的列 →
 *     照常推進；journal 已不是開頭讀到的列（寫出結果不明）→ 停止推進。</li>
 * <li>取消的嘗試只在逾時之後、而且在自己的 per-SID 退避（200→12000，獨立於 HomePassage 的 {@code backoff}）之外。</li>
 * </ul>
 */
class M9GeneralPrepareTimeoutTest {
    /** spec 2.3：每一種取消結果與「journal 仍是開頭讀到的列」的組合都有對應（窮舉）。 */
    @Test
    void afterCancelMapsEveryResult() {
        var expected = new LinkedHashMap<String, GeneralPrepareTimeout.Next>();
        expected.put("CLOSED/unchanged", GeneralPrepareTimeout.Next.ENDED);
        expected.put("CLOSED/changed", GeneralPrepareTimeout.Next.ENDED);
        expected.put("NOT_MINTED/unchanged", GeneralPrepareTimeout.Next.ADVANCE);
        expected.put("NOT_MINTED/changed", GeneralPrepareTimeout.Next.HALT);
        expected.put("NOT_CHECKED/unchanged", GeneralPrepareTimeout.Next.ADVANCE);
        expected.put("NOT_CHECKED/changed", GeneralPrepareTimeout.Next.HALT);
        assertEquals(PrepareTimeoutResult.values().length * 2, expected.size(), "fixture：每一種取消結果都列出");
        Map<String, GeneralPrepareTimeout.Next> actual = new LinkedHashMap<>();
        for (var result : PrepareTimeoutResult.values())
            for (boolean unchanged : new boolean[]{true, false})
                actual.put(result + (unchanged ? "/unchanged" : "/changed"), GeneralPrepareTimeout.afterCancel(result, unchanged));
        assertEquals(expected, actual);
    }

    /**
     * spec 2.3、2.4、[D-2]：逾時之前不嘗試；逾時之後第一個 tick 就嘗試；取消一直失敗時，依自己的退避 200、400、800、…、12000（之後固定 12000）重試，不是每個 tick 重試。
     * 這裡只用取消自己的 {@link CollapseBackoff}，不經 HomePassage 的 {@code backoff}（那一份決定 PAUSED）。
     */
    @Test
    void cancelAttemptsFollowTheirOwnBackoffUpTo12000() {
        long since = 1000, limit = 6000, expiry = since + limit;
        var cancel = new CollapseBackoff();
        var attempts = new ArrayList<Long>();
        for (long now = since; now <= expiry + 40_000; now++) {
            if (GeneralPrepareTimeout.attemptCancel(since, now, limit, cancel)) {
                attempts.add(now - expiry);
                cancel.failed(now);
            }
        }
        assertEquals(List.of(0L, 200L, 600L, 1400L, 3000L, 6200L, 12600L, 24600L, 36600L), attempts, "逾時那一刻嘗試，之後依 200→12000 的退避（相對到期的 tick）");
    }

    /**
     * M9 T12 Step 0（T11 品質 M-2；使用者 2026-12-12 07:3x 的裁示，spec 2.6）：PAUSED 而當站權威會封存 → 這個 tick 不取消；PAUSED 而不會封存 → 照常取消；WAIT、DESTINATION 一律照常、
     * 而且不呼叫 {@code sealable}（那兩步已在 {@code prepareStep} 核過權威）。LEAVE 與 SEAL 不會走到逾時判斷，這裡只列會走到的三步。
     */
    @Test
    void deferOnlyWhenPausedAndTheStationWouldSeal() {
        var calls = new java.util.EnumMap<HomePassage.PrepareStep, Integer>(HomePassage.PrepareStep.class);
        java.util.function.Function<HomePassage.PrepareStep, java.util.function.BooleanSupplier> sealable = step -> () -> {
            calls.merge(step, 1, Integer::sum);
            return true;
        };
        boolean pausedSealable = GeneralPrepareTimeout.defer(HomePassage.PrepareStep.PAUSED, sealable.apply(HomePassage.PrepareStep.PAUSED));
        boolean pausedNotSealable = GeneralPrepareTimeout.defer(HomePassage.PrepareStep.PAUSED, () -> false);
        boolean wait = GeneralPrepareTimeout.defer(HomePassage.PrepareStep.WAIT, sealable.apply(HomePassage.PrepareStep.WAIT));
        boolean destination = GeneralPrepareTimeout.defer(HomePassage.PrepareStep.DESTINATION, sealable.apply(HomePassage.PrepareStep.DESTINATION));
        assertAll(
                () -> assertEquals(true, pausedSealable, "PAUSED＋會封存：不取消"),
                () -> assertEquals(false, pausedNotSealable, "PAUSED＋不會封存：照常取消"),
                () -> assertEquals(false, wait, "WAIT：照常取消"),
                () -> assertEquals(false, destination, "DESTINATION：照常取消"),
                () -> assertEquals(Map.of(HomePassage.PrepareStep.PAUSED, 1), Map.copyOf(calls), "只有 PAUSED 呼叫 sealable"));
    }

    /** 不在 PREPARE（{@code since < 0}）或還沒到期時不嘗試；到期而在取消的退避期內也不嘗試。 */
    @Test
    void attemptCancelOnlyWhenExpiredAndOutsideItsBackoff() {
        var fresh = new CollapseBackoff();
        var backingOff = new CollapseBackoff();
        backingOff.failed(10_000);
        assertAll(
                () -> assertEquals(false, GeneralPrepareTimeout.attemptCancel(-1, 1_000_000, 6000, fresh), "since<0"),
                () -> assertEquals(false, GeneralPrepareTimeout.attemptCancel(0, 5999, 6000, fresh), "5999"),
                () -> assertEquals(true, GeneralPrepareTimeout.attemptCancel(0, 6000, 6000, fresh), "6000"),
                () -> assertEquals(false, GeneralPrepareTimeout.attemptCancel(0, 10_199, 6000, backingOff), "退避期內"),
                () -> assertEquals(true, GeneralPrepareTimeout.attemptCancel(0, 10_200, 6000, backingOff), "退避期過"));
    }
}
