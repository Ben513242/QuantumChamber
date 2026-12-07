package dev.quantumchamber.superposition;

import dev.quantumchamber.chamber.*;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.candidate.*;
import dev.quantumchamber.universe.DimensionRole;
import java.io.IOException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;
import dev.quantumchamber.transfer.QuantumEffectTransaction;
import net.minecraft.server.world.ServerWorld;

/** 僅限 attached server 的 runtime 入場交易；恢復權威仍在 checked journal。 */
public final class SuperpositionSession implements SuperpositionSessionManager.Owner {
    final ServerWorld source;
    final ChamberControllerBlockEntity controller;
    final ChamberFrame sourceFrame;
    final QuantumEffectTransaction effects;
    final CorridorPageManager.PreparedMappings prepared;
    final SessionRecoveryRecord initial;
    SessionState state=SessionState.ARMING;
    /** 入場時本 session 已嘗試原生移動的參與者；ARMING rollback 只拉回這些人或目前真的在走廊世界的人。 */
    final java.util.Set<java.util.UUID> moveAttempted=new java.util.HashSet<>();
    /** 從 A 出發：來源是 A 所在的原版世界。 */
    static CandidatePolicySnapshot freezeCandidateContext(MinecraftServer server, ServerWorld source) throws IOException {
        return freezeCandidateContext(server,new SourceFamilyRef.Vanilla(source.getRegistryKey(),
                DimensionRole.fromVanillaKey(source.getRegistryKey()).orElseThrow()),M6CandidatePolicySelector.forNewSession(server));
    }
    /**
     * 先驗 discovery 與 entropy，再允許任何 session／space reservation。從投影艙出發時，{@code source} 是當站的 CATALOG（M8 spec 第 4 節）。{@code selector} 由呼叫端取得：
     * 能不能出發的前提依出發地不同，不由來源的型別推斷。
     */
    static CandidatePolicySnapshot freezeCandidateContext(MinecraftServer server, SourceFamilyRef source, M6CandidatePolicySelector selector) throws IOException {
        var journal=SessionRecoveryState.get(server);
        var records=java.util.stream.Stream.concat(journal.records().values().stream(),journal.flushedRecords().values().stream()).toList();
        if(records.stream().anyMatch(record -> record.candidateContext().isEmpty()))
            throw new IllegalStateException("legacy session 尚待 return-only 清理，禁止混裝 M4 session");
        boolean candidateEvidence=journal.candidateInitialized();
        var root=server.getSavePath(WorldSavePath.ROOT);
        var discovery=candidateEvidence ? UniverseDiscoveryState.load(root) : UniverseDiscoveryState.loadOrCreate(root);
        var entropy=CandidateEntropyState.loadOrCreate(root,candidateEvidence || !discovery.records().isEmpty());
        return selector.freeze(discovery.watermark(), entropy.entropyFingerprint(), source);
    }
    SuperpositionSession(ServerWorld source,ChamberControllerBlockEntity controller,ChamberFrame frame,
            QuantumEffectTransaction effects,CorridorPageManager.PreparedMappings prepared,SessionRecoveryRecord initial) {
        this.source=source; this.controller=controller; this.sourceFrame=frame;
        this.effects=effects; this.prepared=prepared; this.initial=initial;
    }
}
