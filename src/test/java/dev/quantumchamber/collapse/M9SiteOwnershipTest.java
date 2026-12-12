package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberRegistry;
import dev.quantumchamber.collapse.ProjectionLedger.Entry;
import dev.quantumchamber.collapse.ProjectionLedger.Entry.Status;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;

/**
 * M9 T13（spec 4.5、[D-12]）：投影外殼的擁有者（{@link SiteOwnership}）。擁有者＝保護索引在這個 Controller 位置唯一的紀錄的 chamber；接管之後（舊艙 SUPERSEDED、不入索引）是新艙。
 * 讀不到（這個位置沒有或不只一筆紀錄、索引已退化）時是空，呼叫端維持既有行為：每一列都有門權威。純 JUnit：索引以 package-private 建構子建立（比照 {@code M9ProjectionIndexSiteTest}）。
 */
class M9SiteOwnershipTest {
    private static final UniverseId U1 = UniverseId.of(UUID.fromString("00000000-0000-8000-8000-0000000013f1"));
    private static final RegistryKey<World> W1 = UniverseKeys.world(U1, DimensionRole.OVERWORLD);
    /** 被接管的舊艙。 */
    private static final UUID OLD = UUID.fromString("00000000-0000-4000-8000-0000000013a1");
    /** 原地重建的新艙（接管者）。 */
    private static final UUID NEW = UUID.fromString("00000000-0000-4000-8000-0000000013b1");
    private static final ChamberFrame SITE = new ChamberFrame(new BlockPos(7, 70, 9), Direction.NORTH);
    private static final BlockPos ELSEWHERE = new BlockPos(80, 70, 9);
    private static final BiFunction<UniverseId, DimensionRole, Optional<RegistryKey<World>>> CATALOG =
            (id, role) -> id.equals(U1) && role == DimensionRole.OVERWORLD ? Optional.of(W1) : Optional.empty();

    /** 純函式：擁有者讀不到時每一列都有門權威（既有行為）；讀得到時只有擁有者自己的列有。 */
    @Test void unknownOwnerAdmitsEveryRowAndKnownOwnerOnlyItself() {
        assertAll(
                () -> assertTrue(SiteOwnership.admits(Optional.empty(), OLD), "擁有者讀不到：舊艙的列照舊有門權威"),
                () -> assertTrue(SiteOwnership.admits(Optional.empty(), NEW), "擁有者讀不到：新艙的列照舊有門權威"),
                () -> assertTrue(SiteOwnership.admits(Optional.of(NEW), NEW), "擁有者自己的列有門權威"),
                () -> assertFalse(SiteOwnership.admits(Optional.of(NEW), OLD), "被接管的舊艙的列沒有門權威"));
    }

    /**
     * 擁有者的查詢：接管之後（舊艙 SUPERSEDED、新艙 COMPLETE）是新艙；只有舊艙時是舊艙；既有不唯一（同一位置兩筆非 SUPERSEDED）、沒有紀錄、別的位置都是空；索引在執行期間退化之後，
     * 快照仍在但一律是空（spec 4.5「索引退化」維持既有行為）。
     */
    @Test void ownerIsTheUniqueSiteUnlessDegradedOrShared() {
        var health = new AtomicReference<Optional<SealedReason>>(Optional.empty());
        var taken = new ProjectionProtectionIndex(health::get, CATALOG, new ChamberRegistry(), () -> true);
        taken.load(() -> List.of(entry(OLD, Status.COMPLETE).superseded(NEW), entry(NEW, Status.COMPLETE)));
        var ownedByOld = healthy();
        ownedByOld.load(() -> List.of(entry(OLD, Status.COMPLETE)));
        var shared = healthy();
        shared.load(() -> List.of(entry(OLD, Status.COMPLETE), entry(NEW, Status.PENDING)));
        var empty = healthy();
        empty.load(List::of);
        var beforeDegraded = SiteOwnership.owner(taken, W1, SITE.controllerPos());
        health.set(Optional.of(SealedReason.AUTHORITY_UNREADABLE));
        var afterDegraded = SiteOwnership.owner(taken, W1, SITE.controllerPos());
        assertAll(
                () -> assertEquals(Optional.of(NEW), beforeDegraded, "接管之後：擁有者是新艙"),
                () -> assertEquals(Optional.of(OLD), SiteOwnership.owner(ownedByOld, W1, SITE.controllerPos()), "接管之前：擁有者是舊艙"),
                () -> assertEquals(Optional.empty(), SiteOwnership.owner(shared, W1, SITE.controllerPos()), "既有不唯一：讀不到"),
                () -> assertEquals(Optional.empty(), SiteOwnership.owner(empty, W1, SITE.controllerPos()), "沒有紀錄：讀不到"),
                () -> assertEquals(Optional.empty(), SiteOwnership.owner(taken, W1, ELSEWHERE), "別的位置：讀不到"),
                () -> assertEquals(Optional.empty(), afterDegraded, "索引退化：讀不到（維持既有行為）"),
                () -> assertTrue(taken.uniqueSite(W1, SITE.controllerPos()).isPresent(), "前提：退化之後快照仍在（所以要另看退化）"));
    }

    private static ProjectionProtectionIndex healthy() {
        return new ProjectionProtectionIndex(Optional::empty, CATALOG, new ChamberRegistry(), () -> true);
    }

    private static Entry entry(UUID chamber, Status status) {
        return new Entry(chamber, U1, DimensionRole.OVERWORLD, SITE.controllerPos(), SITE.outwardFacing(), status);
    }
}
