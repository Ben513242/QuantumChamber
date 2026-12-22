package dev.quantumchamber.chamber;

import dev.quantumchamber.registry.ModBlocks;
import java.util.UUID;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 1.3.3 S17：登記紀錄與現場的控制器對不上時的修復。登記檔立刻落盤，控制器的識別碼要等 chunk 存檔，這段時間硬當機就會對不上；重置某個維度、只還原某個 region 檔也會。
 * 放著不管時整座艙鎖死：外殼與控制器都改不了，新艙也登記不了，返還也核對不過。
 * <ul>
 * <li><b>認領</b>（{@link #adopt}）：控制器沒有識別碼，登記檔有同一座艙（世界、role、位置、朝向都相同）的紀錄時，控制器取回那個識別碼。正常拆除會移除紀錄，所以這種組合只在
 *     資料對不上時出現。</li>
 * <li><b>接手</b>（{@link #reclaim}）：新艙和舊紀錄重疊，而舊艙的控制器確定已不在、也沒有任何旅程時，移除舊紀錄。任何一項不確定就不動。</li>
 * </ul>
 * 只讀已載入的 chunk。只在 server thread 使用。
 */
public final class ChamberRecordRepair {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");

    private ChamberRecordRepair() { }

    /**
     * 認領：{@code record} 是 {@code controller} 這個位置與朝向的登記紀錄（{@link ChamberRegistry#findOrigin}）。控制器已有識別碼、紀錄已拆除或不是原艙時不做事。不要求結構完整，
     * 斷電因此照樣能解除保護。
     */
    static void adopt(ServerWorld world, ChamberControllerBlockEntity controller, ChamberRecord record) {
        if (controller.chamberUuid() != null || record.destroyed() || record.instanceKind() != ChamberInstanceKind.ORIGIN) return;
        controller.setChamberUuid(record.chamberUuid());
        controller.markDirty();
        LOGGER.info("控制器沒有識別碼，但登記檔有同一座艙：認領艙體 {}（world={} pos={}）", record.chamberUuid(), world.getRegistryKey().getValue(), controller.getPos());
    }

    /**
     * 登記紀錄 {@code record} 已被棄置，可以讓給 {@code claimant}（還沒登記的新控制器）：錨點的 chunk 已載入、那一格確定不是舊艙的控制器，而且那座艙沒有任何旅程紀錄或進行中的
     * 旅程（{@link ChamberSessionGateway#presence} 是 NONE；journal 任何狀態都算，含永久封存）。錨點就是 {@code claimant} 時，那一格是新控制器（同位置、朝向不同），舊的一定不在了。
     * 只查詢，不載入 chunk、不改任何東西。
     */
    public static boolean abandoned(ServerWorld world, ChamberRecord record, BlockPos claimant) {
        var server = world.getServer();
        if (server.getWorld(world.getRegistryKey()) != world || !record.originWorldKey().equals(world.getRegistryKey().getValue())) return false;
        var anchor = record.anchorPos();
        var chunk = world.getChunkManager().getWorldChunk(anchor.getX() >> 4, anchor.getZ() >> 4);
        if (chunk == null) return false;
        if (!anchor.equals(claimant) && chunk.getBlockState(anchor).isOf(ModBlocks.CHAMBER_CONTROLLER)) return false;
        return ChamberSessions.gateway().presence(server, record.chamberUuid()) == ChamberSessionGateway.Presence.NONE;
    }

    /** 接手：{@link #abandoned} 成立時移除舊紀錄 {@code chamber}（經 {@link ChamberRegistry#removeOrigin}，回程防線照常把關），回傳是否已移除。 */
    static boolean reclaim(ServerWorld world, ChamberRegistry registry, UUID chamber, BlockPos claimant) {
        var record = registry.records().get(chamber);
        if (record == null || !abandoned(world, record, claimant) || !registry.removeOrigin(chamber)) return false;
        ChamberProtectionService.get().revokeReconciliation(chamber);
        LOGGER.info("登記檔裡艙體 {} 的控制器已不在（world={} pos={}），也沒有旅程：移除舊紀錄，由 {} 的新艙接手", chamber, record.originWorldKey(), record.anchorPos(), claimant);
        return true;
    }
}
