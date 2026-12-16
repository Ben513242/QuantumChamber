package dev.quantumchamber.gametest;

/**
 * session manager 的原生 checkpoint 預檢 WARN 去重記號（{@code SuperpositionSessionManager.checkpointWarning}，整個 server 共用；只在預檢通過或停服時重設）。
 * {@link #capture} 記下目前的值、登記還原，再把記號清成 null，所以「恰一則 WARN」的斷言與 batch 順序、平台都無關（M7 T4B Step 0，fix1 審查 M1）；hooks 收尾時以反射還原原值，
 * 只撤回本案造成的改變。production 的預檢本身每次入場都重新判斷，記號只影響 WARN 是否重複記錄，以及預檢恢復通過時是否記「已恢復通過」INFO（fix1 審查 M3）。
 * <p>不還原的話，同一個 server 之後依賴這個記號的案例會看到被本案改過的值（T4A fix1 曾因此讓當時的 Ubuntu 拒絕案看不到自己那一次入場的 WARN，CI 44259424086）。
 * 原本是 {@code M7RearmGameTests} 的 private record，Linux 支援 L1 抽出共用（{@code M2CorridorGameTests} 的平台模擬案也用它）。
 */
record CheckpointWarningMemo(Object prior) {
    static CheckpointWarningMemo capture(M2CorridorGameTests.TestHooks hooks) {
        var gateway = dev.quantumchamber.chamber.ChamberSessions.gateway();
        var memo = new CheckpointWarningMemo(M4CandidateTestAccess.get(gateway, "checkpointWarning"));
        hooks.add(() -> M4CandidateTestAccess.set(gateway, "checkpointWarning", memo.prior()));
        M4CandidateTestAccess.set(gateway, "checkpointWarning", null);
        return memo;
    }
}
