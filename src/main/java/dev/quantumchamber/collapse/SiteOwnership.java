package dev.quantumchamber.collapse;

import dev.quantumchamber.persistence.HomeSessionRecord;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * M9 T13（spec 4.5、[D-12]）：投影外殼目前的擁有者，以及一列（HOME 或一般門列）對那座外殼有沒有門權威。原地重建的新艙接管舊外殼之後（M9 T12），被接管的舊艙可能還留著以那座外殼為
 * Entry 的列（只剩永久封存）；它們對那座外殼沒有門權威，B 門的攔截（{@code OriginDoors.homeSessionAt}）、回程塌縮流程的門動作（{@code HomePassage}）與 Controller 字句的選擇
 * （{@code SuperpositionSessionManager.exploreTrip}）只認擁有者的列。比照 M7 v1.6 D 的座標門權威。
 * <ul>
 * <li><b>擁有者</b>＝保護索引在這個 Controller 位置唯一的紀錄（{@link ProjectionProtectionIndex#uniqueSite}）的 chamber。被接管的紀錄是 SUPERSEDED，不入索引，所以接管寫入確認、
 *     site 對齊之後擁有者就是新艙。</li>
 * <li><b>擁有者讀不到時維持既有行為</b>（spec 4.5「索引退化、未核實」）：沒有這個 server 的索引、索引已退化、這個位置沒有紀錄或不只一筆（{@code uniqueSite} 為空；例如接管之前的既有
 *     不唯一），或查詢丟出時，每一列都照舊有門權威。</li>
 * </ul>
 * 只讀記憶體（索引的快照），不讀 ledger 或 registry、不載入世界。只在 server thread 呼叫（{@code uniqueSite} 的要求）。
 */
public final class SiteOwnership {
    private SiteOwnership() {}

    /** chamber 是 {@code chamber} 的列對這座外殼有沒有門權威（純函式）：擁有者讀不到（空）時有（既有行為）；讀得到時只有擁有者自己的列有。 */
    public static boolean admits(Optional<UUID> owner, UUID chamber) {
        Objects.requireNonNull(chamber, "chamber");
        return owner.map(chamber::equals).orElse(true);
    }

    /** 索引裡 {@code world} 的 {@code controllerPos} 的擁有者：索引沒有退化、這個位置恰有一筆紀錄時是它的 chamber；否則空。 */
    static Optional<UUID> owner(ProjectionProtectionIndex index, RegistryKey<World> world, BlockPos controllerPos) {
        if (index.degradation().isPresent()) return Optional.empty();
        return index.uniqueSite(world, controllerPos).map(ProjectionLedger.Entry::chamberUuid);
    }

    /** 同上，以這個 server 的索引；沒有索引或查詢丟出時是空（呼叫端維持既有行為）。 */
    public static Optional<UUID> owner(MinecraftServer server, RegistryKey<World> world, BlockPos controllerPos) {
        try {
            return owner(ProjectionProtectionIndex.get(server), world, controllerPos);
        } catch (RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    /** Entry 是一座投影外殼的列（HOME 或一般門列）對那座外殼有沒有門權威（{@link #admits(Optional, UUID)}）。 */
    static boolean admits(MinecraftServer server, HomeSessionRecord row) {
        var entry = row.entryEndpoint();
        return admits(owner(server, RegistryKey.of(RegistryKeys.WORLD, entry.worldKey()), entry.controllerPos()), row.chamberUuid());
    }
}
