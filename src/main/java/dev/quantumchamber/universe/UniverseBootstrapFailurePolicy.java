package dev.quantumchamber.universe;

/**
 * 宇宙重建（{@code SERVER_STARTED} 的 bootstrap）失敗之後要不要往外丟（1.3.3 S15）。
 * <p>專用伺服器照舊：bootstrap 已請求正常停服並保留 catalog 與 storage，不丟出。整合伺服器（單人、區網主機）若只停服，
 * {@code runServer} 一個 tick 都不跑、{@code isLoading()} 永遠是 false，客戶端的等待迴圈只會在有 crash report 時離開，
 * 所以改成丟出：原版 {@code runServer} 會寫 crash report 交給客戶端，再照常 {@code shutdown()}（含 {@code SERVER_STOPPING}／{@code SERVER_STOPPED}）。
 * 丟出發生在 bootstrap 的反向清理與停服請求都做完之後，不改變清理。
 */
final class UniverseBootstrapFailurePolicy {
    private UniverseBootstrapFailurePolicy() {}

    /** {@code failure} 為 null（bootstrap 成功）或專用伺服器時回 null；整合伺服器回要丟出的例外，訊息含原因、cause 是原始失敗。 */
    static IllegalStateException toThrow(boolean dedicated, Throwable failure) {
        if (failure == null || dedicated) return null;
        String reason = failure.getMessage() == null ? failure.toString() : failure.getMessage();
        return new IllegalStateException("QuantumChamber 無法載入這個世界的平行宇宙，已中止開啟；存檔沒有被修改"
                + " (QuantumChamber could not load this world's parallel universes; the save was not modified): " + reason, failure);
    }
}
