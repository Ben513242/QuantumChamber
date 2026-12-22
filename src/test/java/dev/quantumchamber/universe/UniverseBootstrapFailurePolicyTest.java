package dev.quantumchamber.universe;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * 1.3.3 S15：宇宙重建失敗時，整合伺服器（單人、區網主機）只停服不丟出的話，客戶端會永遠停在載入畫面、只能強制結束；
 * 丟出才會有 crash report 並離開等待。專用伺服器照舊正常停服、不丟出。
 */
class UniverseBootstrapFailurePolicyTest {
    @Test
    void dedicatedServerKeepsTheOrderlyStopAndThrowsNothing() {
        assertNull(UniverseBootstrapFailurePolicy.toThrow(true, new IllegalStateException("任一種失敗")));
    }

    @Test
    void integratedServerThrowsWithTheOriginalReasonAndCause() {
        var reason = new IllegalStateException("Universe storage 存在 orphan，拒絕物化且保留原始資料：C:/save/dimensions/quantumchamber/universe/copy");

        var thrown = UniverseBootstrapFailurePolicy.toThrow(false, reason);

        assertNotNull(thrown, "整合伺服器必須丟出，否則客戶端等不到結果");
        assertSame(reason, thrown.getCause(), "crash report 要帶原始原因");
        assertTrue(thrown.getMessage().contains(reason.getMessage()), "訊息本身就要說明原因：" + thrown.getMessage());
    }

    @Test
    void successfulBootstrapThrowsNothingOnEitherServerType() {
        assertNull(UniverseBootstrapFailurePolicy.toThrow(false, null));
        assertNull(UniverseBootstrapFailurePolicy.toThrow(true, null));
    }
}
