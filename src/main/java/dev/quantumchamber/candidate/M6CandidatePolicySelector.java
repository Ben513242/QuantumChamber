package dev.quantumchamber.candidate;

import dev.quantumchamber.universe.Minecraft121SettingsLifecycle;
import dev.quantumchamber.universe.UniverseLifecycleService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Identifier;

/** 僅新入場選定已驗收的 policy；不接觸既有 session 的 frozen context。 */
public final class M6CandidatePolicySelector {
    private M6CandidatePolicySelector() {}

    public static M6CandidatePolicySelector forNewSession(MinecraftServer server) {
        if (!server.isOnThread() || !UniverseLifecycleService.ready(server))
            throw new IllegalStateException("M6 新 session 的 server 尚未 ready");
        Minecraft121SettingsLifecycle.acquire(server).requireValid();
        return new M6CandidatePolicySelector();
    }

    /**
     * 從投影艙出發（M8 spec 第 2、6 節）：只核 server thread 與宇宙目錄已就緒，不取設定 context。凍結只用固定的 policy、watermark、entropy 指紋與當站來源；設定 context 只在產生
     * NEW 候選時才需要，取不到時由候選批次延後（D-20），不擋出發。所以 {@code /reload} 失敗或重疊之後，投影艙照樣走得到 HOME 門。
     */
    public static M6CandidatePolicySelector forProjectionDeparture(MinecraftServer server) {
        if (!server.isOnThread() || !UniverseLifecycleService.ready(server))
            throw new IllegalStateException("投影艙出發的 server 尚未 ready");
        return new M6CandidatePolicySelector();
    }

    public CandidatePolicySnapshot freeze(long watermark, CandidateBytes fingerprint, SourceFamilyRef source) {
        return new CandidatePolicySnapshot(Identifier.of("quantumchamber:m6_profiles_v1"), NewUniverseIntent.CURRENT_POLICY, 2,
                5, 20, 75, watermark, 4096, fingerprint, source, 0);
    }
}
