package dev.quantumchamber.gametest;

import net.minecraft.server.MinecraftServer;

/** 模擬別的模組（C2ME 的預設設定）換掉原版的 region 儲存：開著期間，production 的 {@code ChunkStorageSupport.regionStorage} 在這個伺服器的主執行緒回 null。真正的存檔元件不動。 */
public final class ChunkStorageFault implements AutoCloseable {
    private static volatile MinecraftServer active;

    private ChunkStorageFault() {}

    static ChunkStorageFault replaced(MinecraftServer server) { active = server; return new ChunkStorageFault(); }
    /** testmod mixin 的判斷點。 */
    public static boolean isReplaced() { var server = active; return server != null && server.isOnThread(); }
    @Override public void close() { active = null; }
}
