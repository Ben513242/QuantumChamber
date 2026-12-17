package dev.quantumchamber.gametest;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 僅 testmod（電路複製 C2；controller 2026-12-17 的裁定，記在 SDD ledger）：投影艙複製紅石電路的關閉開關。{@code ProjectionCircuitCopySwitchMixin} 在
 * {@code ProjectionCircuitCopier.copy} 的開頭問 {@link #skip}：關掉時不讀不寫任何一格，直接回「新寫 0 格、原本就是 0 格、沒有失敗」，正式程式的其他部分照舊。預設開著（照常複製）。
 * <p>只給主題本身需要「投影剛出現時沒電」的既有測試用，保住它們原本要驗的語意；複製本身由 V03、V04、V07、V09、V15 驗。跨重啟鏈一個 phase 一個 JVM，
 * 所以在做第一次寫入的那個 phase 開服之前關掉（{@link #disableForThisJvm}），之後整個 JVM 都不複製；同一個 JVM 跑很多案的 GameTest 不用它。使用處（審查要逐一核）：
 * <ul>
 * <li>{@code M5CollapseRevisitChains.degradedSetup}（{@code deg-setup}）：退化的 restart 以「setup 停服時投影 Controller 沒有讀到電、restart 的 refresh 才讀到 witness 的電」
 *     證明 load-sync 的 refresh 跑過；複製來的紅石塊會讓 Controller 在 setup 就有電，witness 也放不上同一格。</li>
 * </ul>
 */
public final class CircuitCopySwitch {
    private static volatile boolean disabled;
    private static final AtomicInteger SKIPPED = new AtomicInteger();

    private CircuitCopySwitch() {}

    /** 這個 JVM 之後的每一次電路複製都不做（不恢復：只給一個 phase 一個 JVM 的跨重啟鏈用）。 */
    static void disableForThisJvm() {
        disabled = true;
    }

    /** mixin 讀取：關掉時回 true，並把略過的次數加一。 */
    public static boolean skip() {
        if (!disabled) return false;
        SKIPPED.incrementAndGet();
        return true;
    }

    /** 關掉之後略過的電路複製次數（witness：開關真的攔到了第一次寫入之後的那一次複製）。 */
    static int skipped() {
        return SKIPPED.get();
    }
}
