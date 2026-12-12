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

    /**
     * M9 T14 Step 0（T13 品質 M-2）：取得索引或查詢丟出時回傳值不變（一律讀不到，呼叫端維持既有行為）。只有預期的「沒有這個 server 的索引」（取得索引時的
     * {@link IllegalStateException}）不記 log；其他例外記一則 WARN，同一種原因只記一次（去重），不同原因各一則。T14 修正輪 1（T14 品質 M-1）：查詢時不在 server thread 的
     * {@link IllegalStateException} 是呼叫端的程式錯誤，也記 WARN（原本與「沒有索引」一起靜默）。
     */
    @Test void unexpectedFailuresWarnOnceAndStillReadAsUnknown() {
        try (var logs = new CollapseLogCapture()) {
            var warned = new java.util.HashSet<String>();
            var expected = SiteOwnership.owner(() -> { throw new IllegalStateException("注入：沒有這個 server 的索引"); }, W1, SITE.controllerPos(), warned);
            int warnsAfterExpected = logs.count(org.apache.logging.log4j.Level.WARN);
            var offThread = SiteOwnership.owner(() -> offThread(), W1, SITE.controllerPos(), warned);
            var offThreadAgain = SiteOwnership.owner(() -> offThread(), W1, SITE.controllerPos(), warned);
            var first = SiteOwnership.owner(() -> { throw new IllegalArgumentException("注入：非預期"); }, W1, SITE.controllerPos(), warned);
            var again = SiteOwnership.owner(() -> { throw new IllegalArgumentException("注入：非預期"); }, W1, SITE.controllerPos(), warned);
            var other = SiteOwnership.owner(() -> { throw new UnsupportedOperationException("注入：另一種非預期"); }, W1, SITE.controllerPos(), warned);
            var warns = logs.messages(org.apache.logging.log4j.Level.WARN);
            var readable = healthy();
            readable.load(() -> List.of(entry(NEW, Status.COMPLETE)));
            assertAll(
                    () -> assertEquals(List.of(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()),
                            List.of(expected, offThread, offThreadAgain, first, again, other), "丟出時一律讀不到（回傳值不變）"),
                    () -> assertEquals(0, warnsAfterExpected, "沒有這個 server 的索引（預期的 IllegalStateException）不記 WARN"),
                    () -> assertEquals(3, warns.size(), () -> "不在 server thread 與兩種非預期的例外依原因去重，各一則 WARN：" + warns),
                    () -> assertTrue(warns.get(0).contains("只能在 server thread 呼叫") && warns.get(1).contains("注入：非預期") && warns.get(2).contains("注入：另一種非預期"),
                            () -> "WARN 帶原因：" + warns),
                    () -> assertTrue(logs.entries().stream().filter(entry -> entry.level() == org.apache.logging.log4j.Level.WARN).allMatch(CollapseLogCapture.Entry::marked),
                            "WARN 帶 LOG_MARKER"),
                    () -> assertEquals(Optional.of(NEW), SiteOwnership.owner(() -> readable, W1, SITE.controllerPos(), warned), "讀得到時照常回擁有者"));
        }
    }

    /**
     * M9 T14 Step 0（T13 品質 M-5）：被拒門權威的 log。SEALED 的列（被接管的舊艙只剩永久封存）記 INFO，字句同 M9 T13；不是 SEALED 的列被拒是不變量被違反，記 WARN（不說成已接管）。
     * 每一列每種只記一則（去重）。
     */
    @Test void deniedLiveRowsWarnAndSealedRowsInfo() {
        try (var logs = new CollapseLogCapture()) {
            var sealedLogged = java.util.EnumSet.noneOf(SiteOwnership.Denial.class);
            var liveLogged = java.util.EnumSet.noneOf(SiteOwnership.Denial.class);
            var sealed = row(dev.quantumchamber.superposition.SessionState.SEALED);
            var live = row(dev.quantumchamber.superposition.SessionState.COLLAPSING);
            SiteOwnership.logDenied(sealed, "一般門旅程", sealedLogged);
            SiteOwnership.logDenied(sealed, "一般門旅程", sealedLogged);
            SiteOwnership.logDenied(live, "回程", liveLogged);
            SiteOwnership.logDenied(live, "回程", liveLogged);
            var infos = logs.messages(org.apache.logging.log4j.Level.INFO);
            var warns = logs.messages(org.apache.logging.log4j.Level.WARN);
            assertAll(
                    () -> assertEquals(List.of("一般門旅程的 Entry 外殼目前屬於另一座艙（原地重建的新艙已接管舊外殼）：這一列對那座外殼沒有門權威，不改門：session=" + sealed.sessionUuid()
                            + " chamber=" + OLD), infos, "SEALED 的列：INFO 恰一則（字句同 M9 T13）"),
                    () -> assertEquals(1, warns.size(), () -> "不是 SEALED 的列：WARN 恰一則：" + warns),
                    () -> assertTrue(warns.getFirst().startsWith("回程的 Entry 外殼目前屬於另一座艙，但這一列不是 SEALED（COLLAPSING）：不變量被違反")
                            && warns.getFirst().contains("session=" + live.sessionUuid()) && !warns.getFirst().contains("已接管舊外殼"), () -> "WARN 的字句：" + warns),
                    () -> assertTrue(logs.entries().stream().allMatch(CollapseLogCapture.Entry::marked), "都帶 LOG_MARKER"),
                    () -> assertEquals(java.util.EnumSet.of(SiteOwnership.Denial.SEALED_ROW), sealedLogged, "SEALED 的列記下 SEALED_ROW"),
                    () -> assertEquals(java.util.EnumSet.of(SiteOwnership.Denial.LIVE_ROW), liveLogged, "不是 SEALED 的列記下 LIVE_ROW"));
        }
    }

    /** {@code uniqueSite} 不在 server thread 時丟出的 {@link IllegalStateException}（索引的 onServerThread 為否）。 */
    private static ProjectionProtectionIndex offThread() {
        var index = new ProjectionProtectionIndex(Optional::empty, CATALOG, new ChamberRegistry(), () -> false);
        index.load(() -> List.of(entry(NEW, Status.COMPLETE)));
        return index;
    }

    /** 以 {@link #SITE} 為 Entry 的舊艙 {@link #OLD} 的 HOME 列（{@code state}；SEALED 時帶永久封存）。 */
    private static dev.quantumchamber.persistence.HomeSessionRecord row(dev.quantumchamber.superposition.SessionState state) {
        var sid = UUID.randomUUID();
        var player = UUID.fromString("00000000-0000-4000-8000-0000000013e1");
        var selected = new dev.quantumchamber.persistence.HomeSessionRecord.Selected(new dev.quantumchamber.corridor.DoorKey(sid, 1,
                dev.quantumchamber.corridor.DoorKey.DoorWallSide.POSITIVE_LATERAL), player, 10);
        var seal = state == dev.quantumchamber.superposition.SessionState.SEALED
                ? Optional.of(dev.quantumchamber.persistence.HomeSessionRecord.Seal.ENTRY_AUTHORITY_INVALID) : Optional.<dev.quantumchamber.persistence.HomeSessionRecord.Seal>empty();
        var home = new dev.quantumchamber.persistence.HomeSessionRecord.Home(selected, 20, -1, -1, List.of(), List.of(), Optional.empty(), -1,
                new dev.quantumchamber.persistence.HomeSessionRecord.None(), seal);
        var entry = new dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint(OLD, U1, W1.getValue(), DimensionRole.OVERWORLD, SITE.controllerPos(),
                SITE.outwardFacing(), dev.quantumchamber.chamber.ChamberInstanceKind.PROJECTION);
        var origin = new dev.quantumchamber.chamber.ChamberOriginAuthority(OLD, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, new BlockPos(7, 70, 9),
                net.minecraft.util.math.Direction.NORTH, dev.quantumchamber.chamber.ChamberInstanceKind.ORIGIN);
        var people = List.of(new dev.quantumchamber.persistence.SessionRecoveryRecord.Participant(player, net.minecraft.util.math.Vec3d.ZERO, net.minecraft.util.math.Vec3d.ZERO,
                0, 0, new net.minecraft.nbt.NbtCompound(), true));
        return new dev.quantumchamber.persistence.HomeSessionRecord(sid, OLD, origin, entry, people, List.of(), state, home, Optional.empty());
    }

    private static ProjectionProtectionIndex healthy() {
        return new ProjectionProtectionIndex(Optional::empty, CATALOG, new ChamberRegistry(), () -> true);
    }

    private static Entry entry(UUID chamber, Status status) {
        return new Entry(chamber, U1, DimensionRole.OVERWORLD, SITE.controllerPos(), SITE.outwardFacing(), status);
    }
}
