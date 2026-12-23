package dev.quantumchamber.universe.minecraft121;

import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.village.ZombieSiegeManager;
import net.minecraft.world.ForcedChunkState;
import net.minecraft.world.WanderingTraderManager;
import net.minecraft.world.level.ServerWorldProperties;
import net.minecraft.world.spawner.CatSpawner;
import net.minecraft.world.spawner.PatrolSpawner;
import net.minecraft.world.spawner.PhantomSpawner;
import net.minecraft.world.spawner.SpecialSpawner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 1.5.0 P3：原版在建立主世界與開服時做、但動態建立的宇宙得自己補做的三件事。依據是固定的 1.21：{@code MinecraftServer.createWorlds}、{@code prepareStartRegion}、
 * {@code updateMobSpawnOptions}。
 */
final class UniverseVanillaParity {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");

    private UniverseVanillaParity() { }

    /**
     * 和原版主世界相同的五種特殊生成，順序也相同；每個宇宙各有一套，遊戲規則的開關照原版。{@code properties} 是宇宙唯讀的世界屬性：流浪商人的倒數寫不回存檔，
     * 所以只在記憶體，每次建立宇宙都從頭算（約 20 分鐘）。
     */
    static List<SpecialSpawner> spawners(ServerWorldProperties properties) {
        return List.of(new PhantomSpawner(), new PatrolSpawner(), new CatSpawner(), new ZombieSiegeManager(), new WanderingTraderManager(properties));
    }

    /** 生怪設定與強制載入：原版只在開服與改難度時對當時存在的世界做，宇宙在那之後才建立。只在宇宙已經啟用之後呼叫；失敗只記 WARN，不影響宇宙可用。 */
    static void applyServerSettings(MinecraftServer server, ServerWorld world) {
        try {
            world.setMobSpawnOptions(server.isMonsterSpawningEnabled(), server.shouldSpawnAnimals());
            var forced = world.getPersistentStateManager().get(ForcedChunkState.getPersistentStateType(), "chunks");
            if (forced == null) return;
            for (long chunk : forced.getChunks().toLongArray()) world.getChunkManager().setChunkForced(new ChunkPos(chunk), true);
        } catch (RuntimeException failure) {
            LOGGER.warn("宇宙已建立，但伺服器的生怪設定或強制載入沒有套用：{}", world.getRegistryKey().getValue(), failure);
        }
    }
}
