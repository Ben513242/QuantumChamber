package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 T10（spec 2.2、[D-1]、V01 的逾時部分）：準備的 5 分鐘上限（{@link PrepareTimeout}）。production 的上限是常數 6000 server ticks，不提供設定項；
 * GameTest 以 testmod 的接點縮短（plan [P-4]），這裡不載入 testmod，直接斷言常數。600 ticks 的等待 WARN（{@code CollapseService.waitWarning}）不變。
 */
class M9PrepareTimeoutTest {
    /** 上限是 6000 server ticks（正常 20 TPS 約 5 分鐘），{@code limitTicks()} 回同一個常數。 */
    @Test
    void limitIsSixThousand() {
        assertAll(
                () -> assertEquals(6000, PrepareTimeout.LIMIT_TICKS, "spec 2.2：上限 6000 ticks"),
                () -> assertEquals(6000, PrepareTimeout.limitTicks(), "production 的 limitTicks() 回常數（testmod 接點只在 GameTest 改它）"));
    }

    /** 同一段內，第一個 {@code now − since ≥ 6000} 的 tick 就是逾時：5999 不逾時、6000 逾時、之後仍逾時。 */
    @Test
    void expiresAt6000Not5999() {
        var checks = new ArrayList<Executable>();
        for (long since : List.of(0L, 37L, 1_000_000L)) {
            checks.add(() -> assertFalse(PrepareTimeout.expired(since, since), "段開始的那個 tick 不逾時：since=" + since));
            checks.add(() -> assertFalse(PrepareTimeout.expired(since, since + 5999), "5999 不逾時：since=" + since));
            checks.add(() -> assertTrue(PrepareTimeout.expired(since, since + 6000), "6000 逾時：since=" + since));
            checks.add(() -> assertTrue(PrepareTimeout.expired(since, since + 6001), "6000 之後仍逾時：since=" + since));
        }
        assertAll(checks);
    }

    /** 不在 PREPARE（{@code since < 0}）時任何 {@code now} 都不逾時。 */
    @Test
    void negativeSinceNeverExpires() {
        assertAll(
                () -> assertFalse(PrepareTimeout.expired(-1, 0)),
                () -> assertFalse(PrepareTimeout.expired(-1, 6000)),
                () -> assertFalse(PrepareTimeout.expired(-1, 6001)),
                () -> assertFalse(PrepareTimeout.expired(-1, 1_000_000_000L)));
    }

    /** spec V01：600 ticks 的等待 WARN（{@code CollapseService.waitWarning}）不變：超過 600 才記，記過不再記，不在等待（{@code since < 0}）不記。 */
    @Test
    void waitWarningUnchanged() {
        assertAll(
                () -> assertEquals(600, CollapseService.WAIT_WARN_TICKS),
                () -> assertFalse(CollapseService.waitWarning(0, 600, false), "等滿 600 還不記"),
                () -> assertTrue(CollapseService.waitWarning(0, 601, false), "超過 600 記一次"),
                () -> assertFalse(CollapseService.waitWarning(0, 601, true), "記過不再記"),
                () -> assertFalse(CollapseService.waitWarning(-1, 100_000, false), "不在等待不記"));
    }
}
