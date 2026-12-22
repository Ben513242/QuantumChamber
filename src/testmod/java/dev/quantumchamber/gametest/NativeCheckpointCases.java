package dev.quantumchamber.gametest;

import com.sun.jna.Platform;
import dev.quantumchamber.persistence.PlayerCheckpointStore;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;

/**
 * Linux spec 5.3 [D-5] 的平台規則：在 Linux 真跑的核心案例，以及以「這個平台會不會出發」決定預期的案例共用。
 * <p>Windows 與 Linux 一定支援原生 checkpoint。查詢在這兩個平台回 false（例如 testmod 的平台模擬殘留）時直接失敗，
 * 不讓案例走略過或「不支援」分支而假綠；只有其他平台查詢為 false 才略過。
 * <p>案例名稱與 batch 的 {@code _windows} 字尾只代表需要原生 checkpoint，不代表只在 Windows 跑：依字尾篩選平台的只有 M7 run（{@code M4LegacyGameTestFilterMixin}），其他 run 兩個平台都註冊。
 */
final class NativeCheckpointCases {
    private NativeCheckpointCases() {}

    /** 這個平台會不會嘗試原生 checkpoint（{@link PlayerCheckpointStore#nativeCheckpointPlatform()}）；Windows 或 Linux 上為 false 時丟出。 */
    static boolean expected() {
        boolean supported = PlayerCheckpointStore.nativeCheckpointPlatform();
        if (!supported && (Platform.isWindows() || Platform.isLinux()))
            throw new GameTestException("Windows／Linux 上原生 checkpoint 的平台查詢回 false（平台模擬殘留？）");
        return supported;
    }

    /**
     * 核心案例的第一個動作。查詢為真時先確認入場前的預檢通過（不通過就帶著原因失敗，不必等到逾時），回 true 照常執行；
     * 其他平台查詢為 false 時 {@code complete()} 並回 false，呼叫端直接 return。
     */
    static boolean begin(TestContext context) {
        if (!expected()) { context.complete(); return false; }
        var reason = PlayerCheckpointStore.unsupportedReason(context.getWorld().getServer());
        if (reason.isPresent()) throw new GameTestException("原生 checkpoint 預檢不通過：" + reason.get());
        return true;
    }
}
