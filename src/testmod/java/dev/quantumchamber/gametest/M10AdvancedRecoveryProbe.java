package dev.quantumchamber.gametest;

import dev.quantumchamber.gametest.M5CollapseRun.PhaseFactory;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.api.ModInitializer;

/**
 * 僅 testmod（M10 P6，spec 8.7、V15；plan P-8「比照 M9 另立的表」）：高階投影的第一次寫入寫到一半當機、重啟之後照 entry 的尺寸重做的跨 JVM probe 的 entrypoint 與它自己的 phase 表。
 * <p>為什麼不加進 {@code M5CollapseRecoveryProbe.PHASES}：理由同 {@code M9TakeoverRecoveryProbe}。W10 的 crash phase 由固定的 m5 producer（舊版 testmod）執行，它的 halt receipt 記的
 * {@code phaseTable} 是當時的表，{@code m5-collapse-probe.ps1} 逐項比對；把新鏈加進那張表，W10 一定失敗。所以這裡另立一張表（{@code advanced} 與 1.4.0 W6 的 {@code corridorunselected}，
 * 各一個 crash 與 restart phase），receipt 的 {@code phaseTable} 是這張表，由 {@code m5-collapse-probe.ps1} 的 {@code $m10Chains} 核對；CI 的 {@code cross-restart-native} 以 {@code -Only} 列入這兩條，
 * 由 {@code cross-restart-check.ps1} 核這 4 個 phase。M5 主表之後新增的 chain 也放這裡。
 * <p>預設關閉：沒有 system property {@code quantumchamber.m10advanced.phase} 時不註冊任何 listener、不建立 runner 與 chain（{@code M5CollapseRun.Configuration.read} 回 null）；
 * 其他 probe 只看自己的屬性前綴，互不干擾。runner、fixture 與 RESOLVE 之後的段沿用 M5 collapse probe 的（{@link M5CollapseRun}，以 {@link #IDENTITY} 換屬性前綴、root 目錄名、
 * evidence 位置與 producer）。每個 phase 一個 JVM，由 {@code m5-collapse-probe.ps1} 經 Gradle 的 {@code runM10Advanced} 啟動；root 是 nonce-owned 的
 * {@code run/m10-advanced-<nonce>}，evidence 在 {@code <repo>/.superpowers/sdd/2026-12-15-m10-advanced-chamber/advanced-<nonce>/<phase>}。
 */
public final class M10AdvancedRecoveryProbe implements ModInitializer {
    /** 這個 probe 的身分（屬性前綴、root 目錄名、evidence 位置、receipt 的 producer）。 */
    static final M5CollapseRun.Identity IDENTITY = new M5CollapseRun.Identity("quantumchamber.m10advanced.", "m10-advanced-",
            ".superpowers/sdd/2026-12-15-m10-advanced-chamber", "advanced-", "M10AdvancedRecoveryProbe", "M10 advanced probe");

    /** phase 表：phase 名稱 → 建立這個 phase 的 factory（依 chain 的順序；與 {@code m5-collapse-probe.ps1} 的 {@code $m10Chains} 一致）。 */
    static final Map<String, PhaseFactory> PHASES = phases();

    private static Map<String, PhaseFactory> phases() {
        var table = new LinkedHashMap<String, PhaseFactory>();
        // V15：高階原艙出發，U 的第一次寫入（1331 格）剛寫完 Controller 那一格時 crash；重啟之後照 entry 的尺寸（11）重做，再到 READY、跨越、終局。
        table.put(M10AdvancedRecoveryChain.CRASH, run -> new M10AdvancedRecoveryChain(run).crash());
        table.put(M10AdvancedRecoveryChain.RESTART, run -> new M10AdvancedRecoveryChain(run).restart());
        // 1.4.0 W6：從原艙出發、人在走廊、還沒選門時硬當機；重啟之後人與物品回到艙內，旅程與走廊清掉，同一座艙能再出發。
        table.put(CorridorUnselectedChain.CRASH, run -> new CorridorUnselectedChain(run).crash());
        table.put(CorridorUnselectedChain.RESTART, run -> new CorridorUnselectedChain(run).restart());
        return Collections.unmodifiableMap(table);
    }

    @Override public void onInitialize() {
        var config = M5CollapseRun.Configuration.read(PHASES.keySet(), IDENTITY);
        if (config == null) return;
        new M5CollapseRun(config, List.copyOf(PHASES.keySet())).start(PHASES.get(config.phase()));
    }
}
