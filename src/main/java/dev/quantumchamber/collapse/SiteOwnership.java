package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseService.LOG_MARKER;

import dev.quantumchamber.persistence.FailureText;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.superposition.SessionState;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M9 T13（spec 4.5、[D-12]）：投影外殼目前的擁有者，以及一列（HOME 或一般門列）對那座外殼有沒有門權威。原地重建的新艙接管舊外殼之後（M9 T12），被接管的舊艙可能還留著以那座外殼為
 * Entry 的列（只剩永久封存）；它們對那座外殼沒有門權威，B 門的攔截（{@code OriginDoors.homeSessionAt}）、回程塌縮流程的門動作（{@code HomePassage}）與 Controller 字句的選擇
 * （{@code SuperpositionSessionManager.exploreTrip}）只認擁有者的列。比照 M7 v1.6 D 的座標門權威。
 * <ul>
 * <li><b>擁有者</b>＝保護索引在這個 Controller 位置唯一的紀錄（{@link ProjectionProtectionIndex#uniqueSite}）的 chamber。被接管的紀錄是 SUPERSEDED，不入索引，所以接管寫入確認、
 *     site 對齊之後擁有者就是新艙。</li>
 * <li><b>擁有者讀不到時維持既有行為</b>（spec 4.5「索引退化、未核實」）：沒有這個 server 的索引、索引已退化、這個位置沒有紀錄或不只一筆（{@code uniqueSite} 為空；例如接管之前的既有
 *     不唯一），或查詢丟出時，每一列都照舊有門權威。M9 T14 Step 0（T13 品質 M-2）：查詢丟出時只有預期的「還沒有或已釋放這個 server 的索引」不記 log；其他例外（T14 修正輪 1 起
 *     含不在 server thread）照樣回空，另記一則去重的 WARN（{@link #owner(Supplier, RegistryKey, BlockPos, Set)}）。</li>
 * <li><b>被拒門權威的 log</b>（{@link #logDenied}；M9 T14 Step 0，T13 品質 M-5）：SEALED 的列（被接管的舊艙只剩永久封存，預期的情況）記 INFO；不是 SEALED 的列被拒是不變量被違反，記 WARN。</li>
 * </ul>
 * 只讀記憶體（索引的快照），不讀 ledger 或 registry、不載入世界。只在 server thread 呼叫（{@code uniqueSite} 的要求）。
 */
public final class SiteOwnership {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** 擁有者的查詢丟出非預期例外時，已記過 WARN 的去重鍵（{@link FailureText#dedupeKey}），每個 server instance 各一份。 */
    private static final Map<MinecraftServer, Set<String>> WARNED = Collections.synchronizedMap(new WeakHashMap<>());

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
        Set<String> warned;
        synchronized (WARNED) {
            warned = WARNED.computeIfAbsent(server, ignored -> new HashSet<>());
        }
        return owner(() -> ProjectionProtectionIndex.get(server), world, controllerPos, warned);
    }

    /**
     * 同上，索引由 {@code index} 取得（JUnit 也從這裡進）。取得索引或查詢丟出時一律回空（呼叫端維持既有行為，回傳值與 M9 T13 相同）：
     * <ul>
     * <li>取得索引時的 {@link IllegalStateException} 是預期的（{@link ProjectionProtectionIndex#get} 在 SERVER_STARTED 之前、SERVER_STOPPED 之後沒有這個 server 的索引），不記 log；</li>
     * <li>其他例外是非預期的，包括查詢時的 {@link IllegalStateException}（{@code uniqueSite} 不在 server thread，是呼叫端的程式錯誤；T14 修正輪 1，T14 品質 M-1）：依
     *     {@link FailureText#dedupeKey} 去重（{@code warned} 是已記過的鍵；同一種原因只記一次），記一則 WARN。</li>
     * </ul>
     */
    static Optional<UUID> owner(Supplier<ProjectionProtectionIndex> index, RegistryKey<World> world, BlockPos controllerPos, Set<String> warned) {
        ProjectionProtectionIndex found;
        try {
            found = index.get();
        } catch (IllegalStateException absent) {
            return Optional.empty();
        } catch (RuntimeException unexpected) {
            return unreadable(unexpected, world, controllerPos, warned);
        }
        try {
            return owner(found, world, controllerPos);
        } catch (RuntimeException unexpected) {
            return unreadable(unexpected, world, controllerPos, warned);
        }
    }

    /** 非預期的例外：依原因去重記一則 WARN，回空（讀不到）。 */
    private static Optional<UUID> unreadable(RuntimeException unexpected, RegistryKey<World> world, BlockPos controllerPos, Set<String> warned) {
        boolean first;
        synchronized (warned) {
            first = warned.add(FailureText.dedupeKey(unexpected));
        }
        if (first) {
            LOGGER.warn(LOG_MARKER, "投影外殼擁有者的查詢丟出非預期的例外，這次當成讀不到（每一列照舊有門權威）：世界={} 位置={}：{}", world.getValue(),
                    controllerPos.toShortString(), FailureText.describe(unexpected), unexpected);
        }
        return Optional.empty();
    }

    /** Entry 是一座投影外殼的列（HOME 或一般門列）對那座外殼有沒有門權威（{@link #admits(Optional, UUID)}）。 */
    static boolean admits(MinecraftServer server, HomeSessionRecord row) {
        var entry = row.entryEndpoint();
        return admits(owner(server, RegistryKey.of(RegistryKeys.WORLD, entry.worldKey()), entry.controllerPos()), row.chamberUuid());
    }

    /** {@link #logDenied} 記過的種類（每一列每種一則）。 */
    enum Denial {
        /** SEALED 的列被拒（被接管的舊艙只剩永久封存，spec 4.5 的預期情況）：INFO。 */
        SEALED_ROW,
        /** 不是 SEALED 的列被拒（不變量被違反）：WARN。 */
        LIVE_ROW
    }

    /**
     * M9 T14 Step 0（T13 品質 M-5）：{@code row} 對 Entry 那座外殼沒有門權威（{@link #admits(MinecraftServer, HomeSessionRecord)} 為否）時的 log，{@code subject} 是字句的主詞
     * （「回程」或「一般門旅程」）。
     * <ul>
     * <li>SEALED 的列：被接管的舊艙只剩永久封存列（spec 4.2、4.5 的預期情況），記一則 INFO（字句與 M9 T13 相同）。</li>
     * <li>不是 SEALED 的列：原地重建的新艙只在舊艙只剩永久封存時接管舊外殼（spec 4.2），活著的列被拒表示不變量被違反，記一則 WARN（不說成已接管）。</li>
     * </ul>
     * {@code logged} 是這一列已記過的種類（呼叫端每一列一份）：每種只記一次，記了就加進去。回傳值不變（呼叫端照舊不改門）。
     */
    static void logDenied(HomeSessionRecord row, String subject, Set<Denial> logged) {
        if (row.state() == SessionState.SEALED) {
            if (!logged.add(Denial.SEALED_ROW)) return;
            LOGGER.info(LOG_MARKER, "{}的 Entry 外殼目前屬於另一座艙（原地重建的新艙已接管舊外殼）：這一列對那座外殼沒有門權威，不改門：session={} chamber={}", subject,
                    row.sessionUuid(), row.chamberUuid());
            return;
        }
        if (!logged.add(Denial.LIVE_ROW)) return;
        LOGGER.warn(LOG_MARKER, "{}的 Entry 外殼目前屬於另一座艙，但這一列不是 SEALED（{}）：不變量被違反（原地重建的新艙只在舊艙只剩永久封存時接管舊外殼）；這一列對那座外殼沒有門權威，"
                + "不改門：session={} chamber={}", subject, row.state(), row.sessionUuid(), row.chamberUuid());
    }
}
