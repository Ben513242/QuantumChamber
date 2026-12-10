package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberRegistry;
import dev.quantumchamber.collapse.CollapseAuthorities.WriteResult;
import dev.quantumchamber.collapse.ProjectionLedger.Entry;
import dev.quantumchamber.collapse.ProjectionLedger.Entry.Status;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.Test;

/**
 * M9 T3（M9 spec 4.3 第 0 步、7.1、[D-11]、[D-25]；V12）：保護索引一律不含 SUPERSEDED（收錄時排除），以及 site 對齊 {@code reconcileSite}：同一次快照替換、
 * 冪等（以 package-private 的 {@code currentSnapshot()} 與 {@code assertSame} 觀察「不建立新的快照」）、只動同一位置、只在 server thread。
 * 純 JUnit：索引以 package-private 建構子建立（比照 {@code ProjectionProtectionIndexTest}）；索引不驗 ledger 的不變量，所以可以直接載入孤立的 SUPERSEDED。
 * 只用無參數的 {@code @Test}（plan [P-2]）。
 */
class M9ProjectionIndexSiteTest {
    private static final UniverseId U1 = UniverseId.of(UUID.fromString("00000000-0000-8000-8000-0000000009f1"));
    private static final UniverseId U2 = UniverseId.of(UUID.fromString("00000000-0000-8000-8000-0000000009f2"));
    private static final RegistryKey<World> W1 = UniverseKeys.world(U1, DimensionRole.OVERWORLD);
    private static final RegistryKey<World> W2 = UniverseKeys.world(U2, DimensionRole.OVERWORLD);
    /** 已拆除的舊艙。 */
    private static final UUID OLD = UUID.fromString("00000000-0000-4000-8000-0000000019a1");
    /** 原地重建的新艙（接管者）。 */
    private static final UUID NEW = UUID.fromString("00000000-0000-4000-8000-0000000019b1");
    private static final UUID OLD_TWO = UUID.fromString("00000000-0000-4000-8000-0000000019a2");
    private static final UUID TURNED = UUID.fromString("00000000-0000-4000-8000-0000000019c1");
    private static final UUID NEIGHBOUR = UUID.fromString("00000000-0000-4000-8000-0000000019d1");
    /** 接管發生的位置。 */
    private static final ChamberFrame SITE = new ChamberFrame(new BlockPos(7, 70, 9), Direction.NORTH);
    /** 同一個 Controller 位置、朝向不同：不是同一位置（M9 spec 1.1）。 */
    private static final ChamberFrame TURNED_SITE = new ChamberFrame(SITE.controllerPos(), Direction.EAST);
    /** 同一世界、遠離 SITE 的位置。 */
    private static final ChamberFrame FAR = new ChamberFrame(new BlockPos(80, 70, 9), Direction.WEST);
    /** 只有 catalog 有 U1 的 record；U2 不在 catalog，走 M3 的推導。 */
    private static final BiFunction<UniverseId, DimensionRole, Optional<RegistryKey<World>>> CATALOG =
            (id, role) -> id.equals(U1) && role == DimensionRole.OVERWORLD ? Optional.of(W1) : Optional.empty();

    /**
     * SUPERSEDED 不入索引：孤立的 SUPERSEDED（舊艙）對 {@code intersecting}、{@code uniqueSite}、{@code protects}、{@code projectionController} 都看不到；
     * 與接管者的 COMPLETE 同一位置時，{@code uniqueSite} 只回接管者。{@code load} 的筆數併進同一則 INFO。{@code confirmed} 收到帶著 SUPERSEDED 的成功結果時，
     * 不登記、不丟例外，索引不變（plan T3 D4）。
     */
    @Test void supersededInvisibleToAllQueries() {
        var orphan = superseded(OLD, U1, SITE, NEW);
        var index = healthy();
        List<CollapseLogCapture.Entry> logs;
        try (var capture = new CollapseLogCapture()) {
            index.load(() -> List.of(orphan));
            logs = capture.entries();
        }
        var owner = entry(NEW, U1, SITE, Status.COMPLETE);
        var both = healthy();
        both.load(() -> List.of(orphan, owner));
        var beforeConfirmed = both.currentSnapshot();
        var cases = new ArrayList<org.junit.jupiter.api.function.Executable>();
        cases.add(() -> assertEquals(List.of(), index.intersecting(W1, ChamberGeometry.bounds(SITE)), "intersecting 看不到"));
        cases.add(() -> assertEquals(Optional.empty(), index.uniqueSite(W1, SITE.controllerPos()), "uniqueSite 看不到"));
        cases.add(() -> assertEquals(0, shellCells(SITE, pos -> index.protects(W1, pos)), "protects 看不到"));
        cases.add(() -> assertFalse(index.projectionController(W1, SITE.controllerPos()), "projectionController 看不到"));
        cases.add(() -> assertEquals(1, logs.size(), () -> "只記一則：" + logs));
        cases.add(() -> assertTrue(logs.getFirst().level() == Level.INFO && logs.getFirst().tick() && logs.getFirst().message().contains("SUPERSEDED 1 筆"),
                () -> "SUPERSEDED 的筆數併進同一則帶 TICK_LOG_MARKER 的 INFO：" + logs));
        cases.add(() -> assertEquals(Optional.of(owner), both.uniqueSite(W1, SITE.controllerPos()), "與接管者同一位置：uniqueSite 只回接管者"));
        cases.add(() -> assertEquals(List.of(owner), both.intersecting(W1, ChamberGeometry.bounds(SITE))));
        cases.add(() -> assertEquals(218, shellCells(SITE, pos -> both.protects(W1, pos)), "接管者的 COMPLETE 受保護"));
        cases.add(() -> assertTrue(both.projectionController(W1, SITE.controllerPos())));
        cases.add(() -> assertDoesNotThrow(() -> both.confirmed(WriteResult.of(WriteResult.Status.UNCHANGED, orphan)), "UNCHANGED 帶 SUPERSEDED：不丟例外"));
        cases.add(() -> assertDoesNotThrow(() -> both.confirmed(WriteResult.of(WriteResult.Status.WRITTEN, superseded(OLD_TWO, U1, FAR, NEW))),
                "WRITTEN 帶 SUPERSEDED：不丟例外"));
        cases.add(() -> assertSame(beforeConfirmed, both.currentSnapshot(), "confirmed 收到 SUPERSEDED：索引不變"));
        cases.add(() -> assertFalse(both.projectionController(W1, FAR.controllerPos()), "SUPERSEDED 沒有被登記"));
        cases.add(() -> assertEquals(Optional.of(owner), both.uniqueSite(W1, SITE.controllerPos())));
        assertAll(cases);
    }

    /**
     * 索引只有舊艙的 COMPLETE，ledger 已是「舊艙 SUPERSEDED＋新艙 COMPLETE」：對齊之後同一位置只剩新艙、{@code uniqueSite} 回新艙，對齊前後那座外殼的 218 個不變量
     * cell 都受保護。中間沒有保護空窗由「一次 volatile 指派」保證（讀碼）；這裡斷言前後兩個狀態。
     */
    @Test void reconcileSiteMakesOwnerUniqueWithoutProtectionGap() {
        var old = entry(OLD, U1, SITE, Status.COMPLETE);
        var owner = entry(NEW, U1, SITE, Status.COMPLETE);
        var index = healthy();
        index.load(() -> List.of(old));
        int protectedBefore = shellCells(SITE, pos -> index.protects(W1, pos));
        var uniqueBefore = index.uniqueSite(W1, SITE.controllerPos());
        boolean changed = index.reconcileSite(W1, old.site(), List.of(old.superseded(NEW), owner));
        assertAll(
            () -> assertEquals(218, protectedBefore, "對齊之前：舊艙的 COMPLETE 受保護"),
            () -> assertEquals(Optional.of(old), uniqueBefore),
            () -> assertTrue(changed, "換了快照"),
            () -> assertEquals(218, shellCells(SITE, pos -> index.protects(W1, pos)), "對齊之後：同一批 cell 改由新艙保護"),
            () -> assertEquals(Optional.of(owner), index.uniqueSite(W1, SITE.controllerPos()), "uniqueSite 回新艙"),
            () -> assertEquals(List.of(owner), index.intersecting(W1, ChamberGeometry.bounds(SITE)), "同一位置只剩新艙"),
            () -> assertTrue(index.projectionController(W1, SITE.controllerPos())));
    }

    /** 冪等：索引已一致時不建立新的快照（{@code assertSame}），回 false；輸入的順序不影響；同一位置沒有紀錄、輸入也是空的時同樣不換。 */
    @Test void reconcileSiteIsIdempotent() {
        var old = entry(OLD, U1, SITE, Status.COMPLETE);
        var owner = entry(NEW, U1, SITE, Status.COMPLETE);
        var input = List.of(old.superseded(NEW), owner);
        var index = healthy();
        index.load(() -> List.of(old));
        var loaded = index.currentSnapshot();
        boolean first = index.reconcileSite(W1, old.site(), input);
        var afterFirst = index.currentSnapshot();
        boolean second = index.reconcileSite(W1, old.site(), input);
        var afterSecond = index.currentSnapshot();
        boolean reordered = index.reconcileSite(W1, old.site(), List.of(owner, old.superseded(NEW)));
        var afterReordered = index.currentSnapshot();
        var consistent = healthy();
        consistent.load(() -> input);
        var consistentLoaded = consistent.currentSnapshot();
        boolean already = consistent.reconcileSite(W1, old.site(), input);
        var empty = healthy();
        empty.load(() -> List.of(entry(OLD_TWO, U1, FAR, Status.COMPLETE)));
        var emptyLoaded = empty.currentSnapshot();
        boolean none = empty.reconcileSite(W1, old.site(), List.of());
        assertAll(
            () -> assertTrue(first, "第一次：換了快照"),
            () -> assertNotSame(loaded, afterFirst),
            () -> assertFalse(second, "第二次：已一致，回 false"),
            () -> assertSame(afterFirst, afterSecond, "第二次不建立新的快照"),
            () -> assertFalse(reordered, "輸入的順序不影響"),
            () -> assertSame(afterFirst, afterReordered),
            () -> assertFalse(already, "開服時就已一致（load 已排除 SUPERSEDED）"),
            () -> assertSame(consistentLoaded, consistent.currentSnapshot()),
            () -> assertFalse(none, "同一位置沒有紀錄、輸入也是空的"),
            () -> assertSame(emptyLoaded, empty.currentSnapshot()));
    }

    /**
     * 只動同一位置：同一世界別的位置、同一個 Controller 位置但朝向不同、別的世界的同座標，對齊之後都還在，查詢結果不變。同一個 Controller 位置有兩筆（朝向不同）時
     * {@code uniqueSite} 照舊回空（既有行為，不在 T3 處理）。
     */
    @Test void reconcileSiteTouchesOnlySameSite() {
        var old = entry(OLD, U1, SITE, Status.COMPLETE);
        var owner = entry(NEW, U1, SITE, Status.COMPLETE);
        var turned = entry(TURNED, U1, TURNED_SITE, Status.COMPLETE);
        var far = entry(NEIGHBOUR, U1, FAR, Status.COMPLETE);
        var otherWorld = entry(OLD_TWO, U2, SITE, Status.COMPLETE);
        var index = healthy();
        index.load(() -> List.of(old, turned, far, otherWorld));
        var probes = List.of(new Probe(W1, FAR), new Probe(W2, SITE));
        var before = observe(index, probes);
        int turnedBefore = shellCells(TURNED_SITE, pos -> index.protects(W1, pos));
        boolean changed = index.reconcileSite(W1, old.site(), List.of(old.superseded(NEW), owner));
        var after = observe(index, probes);
        assertAll(
            () -> assertTrue(changed, "fixture：同一位置有變更"),
            () -> assertEquals(before, after, "同一世界別的位置、別的世界同座標：查詢結果不變"),
            () -> assertEquals(Optional.of(far), index.uniqueSite(W1, FAR.controllerPos())),
            () -> assertEquals(Optional.of(otherWorld), index.uniqueSite(W2, SITE.controllerPos())),
            () -> assertEquals(218, turnedBefore, "fixture：朝向不同的那一座受保護"),
            () -> assertEquals(218, shellCells(TURNED_SITE, pos -> index.protects(W1, pos)), "朝向不同的那一座仍受保護"),
            () -> assertEquals(Set.of(turned, owner), Set.copyOf(index.intersecting(W1, ChamberGeometry.bounds(TURNED_SITE))),
                    "朝向不同的那一座還在；同一位置換成新艙"),
            () -> assertEquals(Optional.empty(), index.uniqueSite(W1, SITE.controllerPos()), "同一個 Controller 位置兩筆（朝向不同）：照舊回空"));
    }

    /**
     * 索引落後於 ledger 的幾種情況，對齊之後都是「新艙唯一、受保護」：(a) 只有舊艙的 COMPLETE；(b) 舊、新兩筆（一般門列收斂時補登記了新艙，M9 spec 第 9 節）；
     * (c) 這一位置什麼都沒有；(d) 舊艙的 COMPLETE 加新艙的 PENDING。
     */
    @Test void reconcileSiteFixesLaggingIndex() {
        var old = entry(OLD, U1, SITE, Status.COMPLETE);
        var owner = entry(NEW, U1, SITE, Status.COMPLETE);
        var ledgerAtSite = List.of(old.superseded(NEW), owner);
        var onlyOld = healthy();
        onlyOld.load(() -> List.of(old));
        var both = healthy();
        both.load(() -> List.of(old));
        both.confirmed(WriteResult.of(WriteResult.Status.WRITTEN, owner));
        var bothBefore = both.uniqueSite(W1, SITE.controllerPos());
        var missing = healthy();
        missing.load(List::of);
        var pendingOwner = healthy();
        pendingOwner.load(() -> List.of(old, owner.withStatus(Status.PENDING)));
        var cases = new ArrayList<org.junit.jupiter.api.function.Executable>();
        cases.add(() -> assertEquals(Optional.empty(), bothBefore, "fixture (b)：同一位置兩筆，uniqueSite 回空（未核實）"));
        for (var index : List.of(onlyOld, both, missing, pendingOwner)) {
            boolean changed = index.reconcileSite(W1, owner.site(), ledgerAtSite);
            cases.add(() -> assertTrue(changed, "換了快照"));
            cases.add(() -> assertEquals(Optional.of(owner), index.uniqueSite(W1, SITE.controllerPos()), "新艙唯一"));
            cases.add(() -> assertEquals(List.of(owner), index.intersecting(W1, ChamberGeometry.bounds(SITE)), "舊艙不見"));
            cases.add(() -> assertEquals(218, shellCells(SITE, pos -> index.protects(W1, pos)), "受保護"));
        }
        assertAll(cases);
    }

    /** 開服時直接載入「舊艙 SUPERSEDED＋新艙 COMPLETE」，與「載入舊艙 COMPLETE 再對齊」的查詢結果相同（以集合比，不比登記順序）。 */
    @Test void loadWithSupersededMatchesReconciled() {
        var old = entry(OLD, U1, SITE, Status.COMPLETE);
        var owner = entry(NEW, U1, SITE, Status.COMPLETE);
        var far = entry(NEIGHBOUR, U1, FAR, Status.COMPLETE);
        var pendingElsewhere = entry(OLD_TWO, U2, FAR, Status.PENDING);
        var loaded = healthy();
        loaded.load(() -> List.of(old.superseded(NEW), far, owner, pendingElsewhere));
        var reconciled = healthy();
        reconciled.load(() -> List.of(old, far, pendingElsewhere));
        boolean changed = reconciled.reconcileSite(W1, owner.site(), List.of(old.superseded(NEW), owner));
        var probes = List.of(new Probe(W1, SITE), new Probe(W1, FAR), new Probe(W2, FAR), new Probe(W2, SITE));
        assertAll(
            () -> assertTrue(changed),
            () -> assertEquals(observe(loaded, probes), observe(reconciled, probes), "兩條路得到相同的查詢結果"),
            () -> assertEquals(Optional.of(owner), loaded.uniqueSite(W1, SITE.controllerPos()), "fixture：新艙唯一"));
    }

    /**
     * 只在 server thread（plan T3 D8 (b)）。caller 錯誤丟 IAE、索引不變：輸入不在這個位置；以及 controller 採用的三種早期失敗——site 對應的世界不對、
     * 輸入的 key 重複、某個 key 已以不同位置登記（T12 的呼叫端以已確認的 ledger 呼叫，保證不會觸發）。
     */
    @Test void reconcileSiteRequiresServerThreadAndMatchingInput() {
        var old = entry(OLD, U1, SITE, Status.COMPLETE);
        var owner = entry(NEW, U1, SITE, Status.COMPLETE);
        var offThread = new ProjectionProtectionIndex(Optional::empty, CATALOG, new ChamberRegistry(), () -> false);
        offThread.load(() -> List.of(old));
        var offLoaded = offThread.currentSnapshot();
        var index = healthy();
        index.load(() -> List.of(old));
        var loaded = index.currentSnapshot();
        // 同一個 key（NEW, U1）已以別的位置登記（只有 ledger 被改壞才會發生）。
        var movedKey = healthy();
        movedKey.load(() -> List.of(old, entry(NEW, U1, FAR, Status.COMPLETE)));
        var movedLoaded = movedKey.currentSnapshot();
        assertAll(
            () -> assertThrows(IllegalStateException.class, () -> offThread.reconcileSite(W1, old.site(), List.of(old.superseded(NEW), owner)),
                    "不在 server thread"),
            () -> assertSame(offLoaded, offThread.currentSnapshot(), "不在 server thread：索引不變"),
            () -> assertThrows(IllegalArgumentException.class, () -> index.reconcileSite(W1, old.site(), List.of(entry(NEW, U1, FAR, Status.COMPLETE))),
                    "輸入不在這個位置"),
            () -> assertThrows(IllegalArgumentException.class, () -> index.reconcileSite(W2, old.site(), List.of(owner)), "早期失敗一：site 對應的世界不是 W2"),
            () -> assertThrows(IllegalArgumentException.class, () -> index.reconcileSite(W2, old.site(), List.of()), "早期失敗一：輸入是空的也核得到"),
            () -> assertThrows(IllegalArgumentException.class, () -> index.reconcileSite(W1, old.site(), List.of(owner, owner)), "早期失敗二：key 重複"),
            () -> assertSame(loaded, index.currentSnapshot(), "被拒的呼叫不改變索引"),
            () -> assertThrows(IllegalArgumentException.class, () -> movedKey.reconcileSite(W1, old.site(), List.of(old.superseded(NEW), owner)),
                    "早期失敗三：同一個 key 已以不同位置登記"),
            () -> assertSame(movedLoaded, movedKey.currentSnapshot(), "早期失敗三：索引不變"));
    }

    // ---- fixtures ----

    private record Probe(RegistryKey<World> world, ChamberFrame frame) { }

    /** 一組查詢的結果：每個 (世界, frame) 的 intersecting（集合）、uniqueSite、受保護的不變量 cell 數與 Controller 辨識。 */
    private static List<Object> observe(ProjectionProtectionIndex index, List<Probe> probes) {
        var out = new ArrayList<Object>();
        for (var probe : probes) {
            out.add(Set.copyOf(index.intersecting(probe.world(), ChamberGeometry.bounds(probe.frame()))));
            out.add(index.uniqueSite(probe.world(), probe.frame().controllerPos()));
            out.add(shellCells(probe.frame(), pos -> index.protects(probe.world(), pos)));
            out.add(index.projectionController(probe.world(), probe.frame().controllerPos()));
        }
        return out;
    }

    private static ProjectionProtectionIndex healthy() {
        return new ProjectionProtectionIndex(Optional::empty, CATALOG, new ChamberRegistry(), () -> true);
    }

    private static Entry entry(UUID chamber, UniverseId universe, ChamberFrame frame, Status status) {
        return new Entry(chamber, universe, DimensionRole.OVERWORLD, frame.controllerPos(), frame.outwardFacing(), status);
    }

    private static Entry superseded(UUID chamber, UniverseId universe, ChamberFrame frame, UUID by) {
        return entry(chamber, universe, frame, Status.COMPLETE).superseded(by);
    }

    /** 這個 frame 的 218 個不變量 cell（7×7×7 的邊界）中，符合條件的有幾格。 */
    private static int shellCells(ChamberFrame frame, Predicate<BlockPos> condition) {
        int count = 0;
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
            if (!ChamberGeometry.isShellCell(x, y, z)) continue;
            if (condition.test(ChamberGeometry.localToWorld(frame, x, y, z))) count++;
        }
        return count;
    }
}
