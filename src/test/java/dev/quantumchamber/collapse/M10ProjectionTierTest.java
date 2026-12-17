package dev.quantumchamber.collapse;

import static dev.quantumchamber.chamber.AdvancedChamberLayout.armor;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.bodyShell;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.cells;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.cube;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.interlayer;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.passage;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.world;
import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.chamber.AdvancedChamberLayout;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberRegistry;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.chamber.ChamberTierGeometry;
import dev.quantumchamber.collapse.ProjectionLedger.Entry.Status;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M10 P5 的純邏輯（spec 6.1、6.2、6.5、6.6）：投影尺寸的來源、寫入目標、checkpoint 的 chunk 與投影保護索引。世界與塌縮流程的接線由 M5 GameTest
 * （{@code M10UniverseGameTests}，V09～V13）與 M7 段（V11、V14）覆蓋。預期值以 {@link AdvancedChamberLayout} 的手寫規則產生，不從被測的類別推導。
 * <ul>
 * <li>尺寸來源：既有 entry 優先、否則登記 record（含已拆除）、沒有 record 用 7；11 的外框範圍超出高度時用 7（GameTest 構造不出來的防禦）。防的風險：尺寸錯。</li>
 * <li>寫入目標：第一次寫入 1331 格（本體照 tier 7、外裝甲素面合金、夾層與門前通道 AIR），修復 771 格。防的風險：範圍錯、吞物（修復碰到夾層）。</li>
 * <li>保護索引：tier 11 的 COMPLETE 恰好保護本體外殼與外裝甲；依 chunk 的索引與相交用外框範圍；退化模式只保護本體外殼（[D-10]）；tier 7 的不變量判斷和
 *     {@code onShell} 逐格相同（P1 審查 M-4 的遺留）。防的風險：白拿、保護失效、tier 7 回歸。</li>
 * </ul>
 */
class M10ProjectionTierTest {
    private static final ChamberTier STANDARD = ChamberTier.STANDARD;
    private static final ChamberTier ADVANCED = ChamberTier.ADVANCED;
    private static final UniverseId U = UniverseId.of(UUID.fromString("00000000-0000-4000-8000-000000010f01"));
    private static final RegistryKey<World> W = UniverseKeys.world(U, DimensionRole.OVERWORLD);
    private static final UUID CHAMBER = UUID.fromString("00000000-0000-4000-8000-000000010f11");
    private static final ChamberFrame NORTH = new ChamberFrame(new BlockPos(7, 70, 9), Direction.NORTH);
    private static final ChamberFrame EAST = new ChamberFrame(new BlockPos(40, 70, 9), Direction.EAST);
    /** 本體 x 16..22 都在 chunk 1，外裝甲 x 14..24 跨進 chunk 0（local x=8 那一面在 x 14）。 */
    private static final ChamberFrame CHUNK_EDGE = new ChamberFrame(new BlockPos(19, 70, 20), Direction.NORTH);
    /** 主世界的高度範圍（−64..319）。 */
    private static final HeightLimitView OVERWORLD_HEIGHT = HeightLimitView.create(-64, 384);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        ModBlocks.register();
    }

    // ---- 尺寸來源（spec 6.1） ----

    @Test void tierComesFromTheEntryFirstThenTheRegistryRecordElseSeven() {
        var reads = new AtomicInteger();
        var cases = new ArrayList<Executable>();
        var entry7 = entry(NORTH, Status.COMPLETE, STANDARD);
        var entry11 = entry(NORTH, Status.PENDING, ADVANCED);
        cases.add(() -> assertEquals(STANDARD, ProjectionTierSource.tier(Optional.of(entry7), () -> { reads.incrementAndGet(); return Optional.of(ADVANCED); },
                NORTH, OVERWORLD_HEIGHT), "已有 7 的 entry：原艙升級成 11 也維持 7（[S3]）"));
        cases.add(() -> assertEquals(ADVANCED, ProjectionTierSource.tier(Optional.of(entry11), () -> { reads.incrementAndGet(); return Optional.of(STANDARD); },
                NORTH, OVERWORLD_HEIGHT), "已有 11 的 PENDING：原艙降級成 7 也照 11 重做（spec 第 15 節第 5 點）"));
        cases.add(() -> assertEquals(0, reads.get(), "有 entry 時不讀登記檔"));
        cases.add(() -> assertEquals(ADVANCED, ProjectionTierSource.tier(Optional.empty(), () -> Optional.of(ADVANCED), NORTH, OVERWORLD_HEIGHT),
                "沒有 entry：用登記 record 的 11"));
        cases.add(() -> assertEquals(STANDARD, ProjectionTierSource.tier(Optional.empty(), () -> Optional.of(STANDARD), NORTH, OVERWORLD_HEIGHT),
                "沒有 entry：用登記 record 的 7"));
        cases.add(() -> assertEquals(STANDARD, ProjectionTierSource.tier(Optional.empty(), Optional::empty, NORTH, OVERWORLD_HEIGHT),
                "record 已移除：7"));
        assertAll(cases);
    }

    @Test void advancedRecordFallsBackToSevenOnlyWhenTheOuterRangeLeavesTheWorldHeight() {
        // NORTH 的 Controller 在 local (3,6,0)：本體 y 是 Controller−6..Controller，外框範圍 y 是 Controller−8..Controller+2。
        int bottom = -64, top = 319;
        var lowestFit = frameAtY(bottom + 8);
        var tooLow = frameAtY(bottom + 7);
        var highestFit = frameAtY(top - 2);
        var tooHigh = frameAtY(top - 1);
        var cases = new ArrayList<Executable>();
        cases.add(() -> assertEquals(bottom, ChamberTierGeometry.bounds(lowestFit, ADVANCED).getMinY(), "前提：外框底面恰好是 bottomY"));
        cases.add(() -> assertEquals(top, ChamberTierGeometry.bounds(highestFit, ADVANCED).getMaxY(), "前提：外框頂面恰好是最高一層"));
        cases.add(() -> assertEquals(ADVANCED, ProjectionTierSource.tier(Optional.empty(), () -> Optional.of(ADVANCED), lowestFit, OVERWORLD_HEIGHT), "底面在世界內"));
        cases.add(() -> assertEquals(STANDARD, ProjectionTierSource.tier(Optional.empty(), () -> Optional.of(ADVANCED), tooLow, OVERWORLD_HEIGHT), "底面低於 bottomY：7"));
        cases.add(() -> assertEquals(ADVANCED, ProjectionTierSource.tier(Optional.empty(), () -> Optional.of(ADVANCED), highestFit, OVERWORLD_HEIGHT), "頂面在世界內"));
        cases.add(() -> assertEquals(STANDARD, ProjectionTierSource.tier(Optional.empty(), () -> Optional.of(ADVANCED), tooHigh, OVERWORLD_HEIGHT), "頂面超出：7"));
        cases.add(() -> assertEquals(ADVANCED, ProjectionTierSource.tier(Optional.of(entry(tooHigh, Status.PENDING, ADVANCED)), () -> Optional.of(STANDARD), tooHigh,
                OVERWORLD_HEIGHT), "既有 entry 不再套高度的防禦（第一次寫 PENDING 時已決定）"));
        assertAll(cases);
    }

    // ---- 寫入目標（spec 6.2） ----

    /**
     * 寫入器的模板（{@code ProjectionWriter.targets}）：夾層與門前通道仍是 AIR。投影艙複製紅石電路（電路複製 spec 3.1、9.4）不改模板，是第一次寫入之後另走的一段
     * （{@code ProjectionCircuitCopier}），所以這裡的斷言不變。
     */
    @Test void advancedTargetsAreTheOuterRangeWithPlainAlloyArmorAndAirInTheInterlayerAndPassage() {
        var alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        var air = Blocks.AIR.getDefaultState();
        var cases = new ArrayList<Executable>();
        for (var frame : List.of(NORTH, EAST, new ChamberFrame(new BlockPos(-30, 70, -30), Direction.SOUTH), new ChamberFrame(new BlockPos(70, 70, -9), Direction.WEST))) {
            var first = ProjectionWriter.targets(frame, ProjectionWriter.Mode.FIRST_WRITE, ADVANCED);
            var repair = ProjectionWriter.targets(frame, ProjectionWriter.Mode.REPAIR, ADVANCED);
            var standardFirst = ProjectionWriter.targets(frame, ProjectionWriter.Mode.FIRST_WRITE);
            var standardRepair = ProjectionWriter.targets(frame, ProjectionWriter.Mode.REPAIR);
            var facing = frame.outwardFacing();
            cases.add(() -> assertEquals(cells(frame, (x, y, z) -> cube(x, y, z, -2, 8)), first.keySet(), facing + "：第一次寫入是外框範圍 1331 格"));
            cases.add(() -> assertEquals(1331, first.size(), facing + " 第一次寫入的格數"));
            cases.add(() -> assertEquals(cells(frame, AdvancedChamberLayout::body), standardFirst.keySet(), facing + "：tier 7 仍是本體 343 格"));
            cases.add(() -> assertTrue(standardFirst.entrySet().stream().allMatch(cell -> cell.getValue().equals(first.get(cell.getKey()))),
                    facing + "：本體的目標和 tier 7 相同"));
            cases.add(() -> assertTrue(cells(frame, AdvancedChamberLayout::armor).stream().allMatch(pos -> alloy.equals(first.get(pos))),
                    facing + "：外裝甲 553 格是素面合金（預設狀態）"));
            cases.add(() -> assertTrue(cells(frame, (x, y, z) -> interlayer(x, y, z) || passage(x, y, z)).stream().allMatch(pos -> air.equals(first.get(pos))),
                    facing + "：夾層與門前通道是 AIR"));
            cases.add(() -> assertEquals(cells(frame, (x, y, z) -> bodyShell(x, y, z) || armor(x, y, z)), repair.keySet(), facing + "：修復是本體外殼加外裝甲"));
            cases.add(() -> assertEquals(771, repair.size(), facing + " 修復的格數"));
            cases.add(() -> assertTrue(repair.entrySet().stream().allMatch(cell -> cell.getValue().equals(first.get(cell.getKey()))), facing + "：修復與第一次寫入的目標相同"));
            cases.add(() -> assertEquals(cells(frame, AdvancedChamberLayout::bodyShell), standardRepair.keySet(), facing + "：tier 7 的修復仍是 218 格"));
        }
        assertAll(cases);
    }

    // ---- checkpoint 的 chunk（spec 6.5） ----

    @Test void advancedVolumeChunksCoverTheOuterRangeAndStayInsideThePreload() {
        var cases = new ArrayList<Executable>();
        for (var frame : List.of(NORTH, EAST, CHUNK_EDGE)) {
            var expected = new HashSet<ChunkPos>();
            for (var pos : cells(frame, (x, y, z) -> cube(x, y, z, -2, 8))) expected.add(new ChunkPos(pos));
            var chunks = DestinationPreparer.volumeChunks(frame, ADVANCED);
            cases.add(() -> assertEquals(expected, chunks, frame + "：外框範圍涵蓋的 chunk"));
            cases.add(() -> assertTrue(Set.copyOf(PassageTransferPolicy.preloadChunks(frame)).containsAll(chunks), frame + "：是預載範圍的子集"));
            cases.add(() -> assertEquals(DestinationPreparer.volumeChunks(frame, STANDARD), CollapseService.volumeChunks(frame), frame + "：1 參數仍是 tier 7"));
        }
        cases.add(() -> assertTrue(DestinationPreparer.volumeChunks(CHUNK_EDGE, ADVANCED).contains(new ChunkPos(0, 1))
                && !DestinationPreparer.volumeChunks(CHUNK_EDGE, STANDARD).contains(new ChunkPos(0, 1)), "外裝甲跨進的 chunk 只在 11 的集合裡"));
        assertAll(cases);
    }

    // ---- 投影保護索引（spec 6.6） ----

    @Test void advancedCompleteProtectsExactlyTheBodyShellAndTheArmor() {
        var cases = new ArrayList<Executable>();
        for (var frame : List.of(NORTH, EAST)) {
            var index = healthy();
            index.load(() -> List.of(entry(frame, Status.COMPLETE, ADVANCED)));
            int[] protectedCells = {0};
            var wrong = new ArrayList<String>();
            for (int x = AdvancedChamberLayout.SCAN_MIN; x <= AdvancedChamberLayout.SCAN_MAX; x++)
                for (int y = AdvancedChamberLayout.SCAN_MIN; y <= AdvancedChamberLayout.SCAN_MAX; y++)
                    for (int z = AdvancedChamberLayout.SCAN_MIN; z <= AdvancedChamberLayout.SCAN_MAX; z++) {
                        boolean expected = bodyShell(x, y, z) || armor(x, y, z);
                        boolean actual = index.protects(W, world(frame, x, y, z));
                        if (actual) protectedCells[0]++;
                        if (actual != expected) wrong.add("(" + x + "," + y + "," + z + ")=" + actual);
                    }
            var facing = frame.outwardFacing();
            cases.add(() -> assertEquals(List.of(), wrong, facing + "：只有本體外殼與外裝甲受保護（夾層、門前通道、interior、範圍外都不保護）"));
            cases.add(() -> assertEquals(771, protectedCells[0], facing + "：受保護的格數"));
        }
        assertAll(cases);
    }

    @Test void advancedIndexUsesTheOuterRangeForChunksAndIntersections() {
        var index = healthy();
        index.load(() -> List.of(entry(CHUNK_EDGE, Status.COMPLETE, ADVANCED)));
        var armorInChunkZero = world(CHUNK_EDGE, 8, 3, 3);
        var corner = world(CHUNK_EDGE, -2, -2, 8);
        var beyond = world(CHUNK_EDGE, -3, -2, 8);
        var standard = healthy();
        standard.load(() -> List.of(entry(CHUNK_EDGE, Status.COMPLETE, STANDARD)));
        assertAll(
            () -> assertEquals(0, armorInChunkZero.getX() >> 4, "前提：這格外裝甲在 chunk 0，本體都在 chunk 1"),
            () -> assertTrue(cells(CHUNK_EDGE, AdvancedChamberLayout::body).stream().allMatch(pos -> pos.getX() >> 4 == 1), "前提：本體都在 chunk 1"),
            () -> assertTrue(index.protects(W, armorInChunkZero), "外裝甲跨進的 chunk 也查得到（依 chunk 的索引用外框範圍）"),
            () -> assertEquals(1, index.intersecting(W, new BlockBox(corner)).size(), "外框範圍的角與它相交"),
            () -> assertEquals(List.of(), index.intersecting(W, new BlockBox(beyond)), "外框範圍外不相交"),
            () -> assertEquals(List.of(), standard.intersecting(W, new BlockBox(corner)), "tier 7 的投影不延伸到那裡"),
            () -> assertFalse(standard.protects(W, armorInChunkZero), "tier 7 的投影不保護那一格"));
    }

    @Test void degradedModeProtectsOnlyTheBodyShellOfAnAdvancedOrigin() {
        var registry = new ChamberRegistry();
        registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, NORTH, ADVANCED);
        var index = new ProjectionProtectionIndex(() -> Optional.of(SealedReason.AUTHORITY_CORRUPT), (id, role) -> Optional.empty(), registry, () -> true);
        index.load(List::of);
        var armorCell = world(NORTH, 3, 3, 8);
        assertAll(
            () -> assertTrue(registry.findAt(DimensionRole.OVERWORLD, armorCell).isPresent(), "前提：登記檔把外裝甲算成高階艙的擁有格"),
            () -> assertTrue(index.degradation().isPresent(), "前提：退化"),
            () -> assertTrue(cells(NORTH, AdvancedChamberLayout::bodyShell).stream().allMatch(pos -> index.protects(W, pos)), "本體外殼受保護"),
            () -> assertTrue(cells(NORTH, AdvancedChamberLayout::armor).stream().noneMatch(pos -> index.protects(W, pos)), "外裝甲不受保護（[D-10]）"));
    }

    @Test void standardInvariantIsExactlyOnShellOfTheBodyBounds() {
        var wrong = new ArrayList<String>();
        for (var facing : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
            var frame = new ChamberFrame(new BlockPos(5, 64, -5), facing);
            var bounds = ChamberGeometry.bounds(frame);
            for (int x = AdvancedChamberLayout.SCAN_MIN; x <= AdvancedChamberLayout.SCAN_MAX; x++)
                for (int y = AdvancedChamberLayout.SCAN_MIN; y <= AdvancedChamberLayout.SCAN_MAX; y++)
                    for (int z = AdvancedChamberLayout.SCAN_MIN; z <= AdvancedChamberLayout.SCAN_MAX; z++) {
                        var pos = world(frame, x, y, z);
                        if (ChamberTierGeometry.invariant(frame, STANDARD, pos) != ProjectionProtectionIndex.onShell(bounds, pos)) wrong.add(facing + " " + pos);
                    }
        }
        assertEquals(List.of(), wrong, "tier 7 的不變量判斷和 onShell（M9 的保護）逐格相同");
    }

    // ---- fixtures ----

    private static ChamberFrame frameAtY(int controllerY) {
        return new ChamberFrame(new BlockPos(7, controllerY, 9), Direction.NORTH);
    }

    private static ProjectionLedger.Entry entry(ChamberFrame frame, Status status, ChamberTier tier) {
        return new ProjectionLedger.Entry(CHAMBER, U, DimensionRole.OVERWORLD, frame.controllerPos(), frame.outwardFacing(), status, Optional.empty(), tier);
    }

    private static ProjectionProtectionIndex healthy() {
        return new ProjectionProtectionIndex(Optional::empty, (id, role) -> Optional.empty(), new ChamberRegistry(), () -> true);
    }
}
