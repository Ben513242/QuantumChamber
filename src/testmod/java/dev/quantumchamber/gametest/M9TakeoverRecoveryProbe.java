package dev.quantumchamber.gametest;

import dev.quantumchamber.gametest.M5CollapseRun.PhaseFactory;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.api.ModInitializer;

/**
 * 僅 testmod（M9 T14，spec V17；使用者第 34 題「另立清單，既有 69 項與 W10 都不動（建議）」）：「接管之後重啟」的跨 JVM probe 的 entrypoint 與它自己的 phase 表。
 * <p>為什麼不加進 {@code M5CollapseRecoveryProbe.PHASES}：W10 的 crash phase 由固定的 m5 producer（舊版 testmod）執行，它的 halt receipt 記的 {@code phaseTable} 是當時那份 69 項的表，
 * consumer（{@code m5-collapse-probe.ps1}）與當時 run-all 的 summary step 都逐項比對；把新鏈加進那張表，W10 與 summary 一定失敗。所以這裡另立一張表（只有 {@code takeover-crash}、
 * {@code takeover-restart}），receipt 的 {@code phaseTable} 是這張表，由 {@code m5-collapse-probe.ps1} 的 {@code $m9Chains} 核對；既有 69 項與 W10 的核對都不動。測試分層整理 S3 起
 * run-all 已刪除，CI 的 {@code cross-restart-native} 以 {@code -Only} 列入 {@code takeover}，由 {@code cross-restart-check.ps1} 核這 2 個 phase。
 * <p>預設關閉：沒有 system property {@code quantumchamber.m9takeover.phase} 時不註冊任何 listener、不建立 runner 與 chain（{@code M5CollapseRun.Configuration.read} 回 null）；
 * {@code M5CollapseRecoveryProbe} 只看 {@code quantumchamber.m5collapse.phase}，所以兩個 entrypoint 不會互相干擾。runner、fixture 與 RESOLVE 之後的段沿用 M5 collapse probe 的
 * （{@link M5CollapseRun}，以 {@link #IDENTITY} 換屬性前綴、root 目錄名、evidence 位置與 producer）。每個 phase 一個 JVM，由 {@code m5-collapse-probe.ps1} 經 Gradle 的
 * {@code runM9Takeover} 啟動；root 是 nonce-owned 的 {@code run/m9-takeover-<nonce>}，evidence 在
 * {@code <repo>/.superpowers/sdd/2026-12-10-m9-chamber-polish/takeover-<nonce>/<phase>}。
 */
public final class M9TakeoverRecoveryProbe implements ModInitializer {
    /** 這個 probe 的身分（屬性前綴、root 目錄名、evidence 位置、receipt 的 producer）。 */
    static final M5CollapseRun.Identity IDENTITY = new M5CollapseRun.Identity("quantumchamber.m9takeover.", "m9-takeover-",
            ".superpowers/sdd/2026-12-10-m9-chamber-polish", "takeover-", "M9TakeoverRecoveryProbe", "M9 takeover probe");

    /** phase 表：phase 名稱 → 建立這個 phase 的 factory（依 chain 的順序；與 {@code m5-collapse-probe.ps1} 的 {@code $m9Chains} 一致）。 */
    static final Map<String, PhaseFactory> PHASES = phases();

    private static Map<String, PhaseFactory> phases() {
        var table = new LinkedHashMap<String, PhaseFactory>();
        // V17：新艙 Y 接管舊艙 X 在宇宙 U 的舊外殼（checked 寫入已確認）、修復的 checkpoint 之前 crash；重啟之後 Y 的列繼續 PREPARE 到 READY、跨越、終局。
        table.put(M5CollapseTakeoverChain.CRASH, run -> new M5CollapseTakeoverChain(run).crash());
        table.put(M5CollapseTakeoverChain.RESTART, run -> new M5CollapseTakeoverChain(run).restart());
        return Collections.unmodifiableMap(table);
    }

    @Override public void onInitialize() {
        var config = M5CollapseRun.Configuration.read(PHASES.keySet(), IDENTITY);
        if (config == null) return;
        new M5CollapseRun(config, List.copyOf(PHASES.keySet())).start(PHASES.get(config.phase()));
    }
}
