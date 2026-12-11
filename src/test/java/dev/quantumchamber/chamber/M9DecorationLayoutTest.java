package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.registry.ModBlocks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 T6A（spec 文末「修訂（2026-12-11，使用者第 37～40 題）」的 R-3；V24）：外殼依位置的裝飾表。期待值由 test 自己照 R-3 的表逐列寫出（{@link #table}），不讀
 * {@link ShellTargets} 的實作；四個朝向逐格核對 {@link ShellTargets#target} 的 {@code deco}、{@code facing}，另核各種類的格數、上色面的不變式、{@code floor_cross} 兩臂的
 * 朝向，以及 {@code needsConversion} 在同 {@code deco} 不同 {@code facing} 時也要轉。T5 的燈條位置案（{@code stripTargetsAreTheTwoControllerNeighbours}）由
 * {@code M9StructureJudgmentTest} 搬來。
 */
class M9DecorationLayoutTest {
    private static final List<Direction> FACINGS = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    /** 各種類的格數（R-3、V24）：deco 0～9。 */
    private static final int[] COUNTS = {134, 2, 6, 4, 8, 1, 24, 6, 6, 1};

    @BeforeAll
    static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        ModBlocks.register();
    }

    private record Expected(int deco, Direction facing) {}

    /**
     * R-3 的表，以 {@code o}＝外向、{@code r}＝{@code o} 逆時針（local +x）逐列寫出；沒有列在表上的外殼格是一般合金（{@code deco=0}、{@code facing=north}）。
     * 三面內壁：左壁 x=0（u＝z，朝內＝r）、右壁 x=6（u＝z，朝內＝r 的反向）、後壁 z=6（u＝x，朝內＝o）。
     */
    private static Map<BlockPos, Expected> table(Direction o) {
        Direction r = o.rotateYCounterclockwise();
        Map<BlockPos, Expected> table = new HashMap<>();
        // deco 1 strip：(2,6,0)、(4,6,0)。
        for (int x : new int[] {2, 4}) table.put(new BlockPos(x, 6, 0), new Expected(1, o));
        // deco 2 frame_strip：x∈{0,6}，y∈{2,3,4}，z=0。
        for (int x : new int[] {0, 6}) for (int y = 2; y <= 4; y++) table.put(new BlockPos(x, y, 0), new Expected(2, o));
        // deco 3 frame_dot：x∈{0,6}，y∈{1,5}，z=0。
        for (int x : new int[] {0, 6}) for (int y : new int[] {1, 5}) table.put(new BlockPos(x, y, 0), new Expected(3, o));
        // deco 4 floor_cross：(3,0,z) z∈{1,2,4,5} 朝 o；(x,0,3) x∈{1,2,4,5} 朝 r。
        for (int z : new int[] {1, 2, 4, 5}) table.put(new BlockPos(3, 0, z), new Expected(4, o));
        for (int x : new int[] {1, 2, 4, 5}) table.put(new BlockPos(x, 0, 3), new Expected(4, r));
        // deco 5 floor_core、deco 9 ceiling_core：固定 north。
        table.put(new BlockPos(3, 0, 3), new Expected(5, Direction.NORTH));
        table.put(new BlockPos(3, 6, 3), new Expected(9, Direction.NORTH));
        // deco 6～8：三面內壁。
        Map<Direction, List<BlockPos>> walls = new HashMap<>();
        for (int u = 1; u <= 5; u++) for (int y = 1; y <= 5; y++) {
            walls.computeIfAbsent(r, ignored -> new ArrayList<>()).add(new BlockPos(0, y, u));
            walls.computeIfAbsent(r.getOpposite(), ignored -> new ArrayList<>()).add(new BlockPos(6, y, u));
            walls.computeIfAbsent(o, ignored -> new ArrayList<>()).add(new BlockPos(u, y, 6));
        }
        for (var wall : walls.entrySet()) {
            for (BlockPos cell : wall.getValue()) {
                int u = cell.getX() == 0 || cell.getX() == 6 ? cell.getZ() : cell.getX();
                int y = cell.getY();
                if ((u == 2 || u == 4) && y >= 2) table.put(cell, new Expected(6, wall.getKey()));
                else if ((u == 2 || u == 4) && y == 1) table.put(cell, new Expected(7, wall.getKey()));
                else if (u == 3 && y <= 2) table.put(cell, new Expected(8, wall.getKey()));
            }
        }
        return table;
    }

    /** 外殼格（7×7×7 的邊界扣掉門板 25 格與 Controller），test 自己由 local 座標推得。 */
    private static boolean shell(int x, int y, int z) {
        boolean boundary = x == 0 || x == 6 || y == 0 || y == 6 || z == 0 || z == 6;
        boolean door = z == 0 && x >= 1 && x <= 5 && y >= 1 && y <= 5;
        boolean controller = x == 3 && y == 6 && z == 0;
        return boundary && !door && !controller;
    }

    /** V24：四個朝向，192 個外殼格每一格的目標是合金，{@code deco}、{@code facing} 等於 R-3 的表；門板、Controller、interior 不是外殼格。 */
    @Test
    void everyShellCellMatchesTheTable() {
        List<Executable> checks = new ArrayList<>();
        for (Direction o : FACINGS) {
            var table = table(o);
            int shells = 0;
            for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
                int lx = x, ly = y, lz = z;
                boolean shell = shell(x, y, z);
                checks.add(() -> assertEquals(shell, ShellTargets.isShell(lx, ly, lz), o + " local (" + lx + "," + ly + "," + lz + ") 是不是外殼格"));
                if (!shell) continue;
                shells++;
                Expected want = table.getOrDefault(new BlockPos(x, y, z), new Expected(0, Direction.NORTH));
                BlockState target = ShellTargets.target(o, x, y, z);
                checks.add(() -> assertTrue(target.isOf(ModBlocks.ADAPTIVE_ALLOY), o + " local (" + lx + "," + ly + "," + lz + ") 的目標是合金：" + target));
                checks.add(() -> assertEquals(want.deco(), target.get(AdaptiveAlloyBlock.DECO), o + " local (" + lx + "," + ly + "," + lz + ") 的 deco"));
                checks.add(() -> assertEquals(want.facing(), target.get(AdaptiveAlloyBlock.FACING), o + " local (" + lx + "," + ly + "," + lz + ") 的 facing"));
            }
            int counted = shells;
            checks.add(() -> assertEquals(192, counted, o + " 外殼 192 格"));
            checks.add(() -> assertEquals(58, table.size(), o + " 表上 58 個裝飾格"));
        }
        assertAll(checks);
    }

    /** V24：各種類的格數（2、6、4、8、1、24、6、6、1、134），四個朝向相同；發光的種類（1～6、9）合計 46 格。 */
    @Test
    void countsPerKind() {
        List<Executable> checks = new ArrayList<>();
        for (Direction o : FACINGS) {
            int[] counts = new int[10];
            for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
                if (shell(x, y, z)) counts[ShellTargets.target(o, x, y, z).get(AdaptiveAlloyBlock.DECO)]++;
            }
            for (int deco = 0; deco <= 9; deco++) {
                int want = COUNTS[deco], got = counts[deco], kind = deco;
                checks.add(() -> assertEquals(want, got, o + " deco=" + kind + " 的格數"));
            }
            int lit = counts[1] + counts[2] + counts[3] + counts[4] + counts[5] + counts[6] + counts[9];
            checks.add(() -> assertEquals(46, lit, o + " 發光的裝飾格"));
        }
        assertAll(checks);
    }

    /**
     * R-3 的不變式：從裝飾格沿上色面走一步，艙內類（4～9）一定落在 interior，正面類（1～3）一定落在 7×7×7 之外。上色面：正面類與內壁類是 {@code facing}，地板類是上，天花板是下。
     * 以世界座標驗（四個朝向）。
     */
    @Test
    void paintedFaceStepsIntoInteriorOrOutside() {
        List<Executable> checks = new ArrayList<>();
        for (Direction o : FACINGS) {
            ChamberFrame frame = new ChamberFrame(new BlockPos(17, 64, -40), o);
            Set<BlockPos> interior = new HashSet<>(), chamber = new HashSet<>();
            for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
                BlockPos world = ChamberGeometry.localToWorld(frame, x, y, z);
                chamber.add(world);
                if (x >= 1 && x <= 5 && y >= 1 && y <= 5 && z >= 1 && z <= 5) interior.add(world);
            }
            for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
                if (!shell(x, y, z)) continue;
                BlockState target = ShellTargets.target(o, x, y, z);
                int deco = target.get(AdaptiveAlloyBlock.DECO);
                if (deco == 0) continue;
                Direction painted = deco == 4 || deco == 5 ? Direction.UP : deco == 9 ? Direction.DOWN : target.get(AdaptiveAlloyBlock.FACING);
                BlockPos step = ChamberGeometry.localToWorld(frame, x, y, z).offset(painted);
                String label = o + " local (" + x + "," + y + "," + z + ") deco=" + deco + " 上色面 " + painted;
                if (deco <= 3) checks.add(() -> assertFalse(chamber.contains(step), label + "：正面類的上色面朝 7×7×7 之外"));
                else checks.add(() -> assertTrue(interior.contains(step), label + "：艙內類的上色面朝 interior"));
            }
        }
        assertAll(checks);
    }

    /** R-3：{@code floor_cross} 沿 local z 的那一臂朝 {@code o}、沿 local x 的那一臂朝 {@code r}（兩臂在中心的 {@code floor_core} 接起來）。 */
    @Test
    void floorCrossArmsFaceOutwardAndRight() {
        List<Executable> checks = new ArrayList<>();
        for (Direction o : FACINGS) {
            Direction r = o.rotateYCounterclockwise();
            for (int z : new int[] {1, 2, 4, 5}) {
                BlockState target = ShellTargets.target(o, 3, 0, z);
                checks.add(() -> assertEquals(Map.of("deco", 4, "facing", o), Map.of("deco", target.get(AdaptiveAlloyBlock.DECO), "facing", target.get(AdaptiveAlloyBlock.FACING)),
                        o + " (3,0," + z + ") 沿 local z 的臂"));
            }
            for (int x : new int[] {1, 2, 4, 5}) {
                BlockState target = ShellTargets.target(o, x, 0, 3);
                checks.add(() -> assertEquals(Map.of("deco", 4, "facing", r), Map.of("deco", target.get(AdaptiveAlloyBlock.DECO), "facing", target.get(AdaptiveAlloyBlock.FACING)),
                        o + " (" + x + ",0,3) 沿 local x 的臂"));
            }
        }
        assertAll(checks);
    }

    /** R-5：{@code needsConversion} 是「基岩，或狀態不等於目標的合金」：同 {@code deco} 不同 {@code facing} 也要轉；目標本身、空氣與別的方塊不轉。 */
    @Test
    void needsConversionWhenOnlyFacingDiffers() {
        List<Executable> checks = new ArrayList<>();
        for (Direction o : FACINGS) {
            // 左壁的光柱格 (0,3,2) 與一般合金格 (0,3,3)。
            BlockState pillar = ShellTargets.target(o, 0, 3, 2);
            BlockState turned = pillar.with(AdaptiveAlloyBlock.FACING, pillar.get(AdaptiveAlloyBlock.FACING).rotateYClockwise());
            BlockState plain = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
            checks.add(() -> assertEquals(6, pillar.get(AdaptiveAlloyBlock.DECO), o + " 前提：(0,3,2) 是光柱"));
            checks.add(() -> assertTrue(ShellTargets.needsConversion(turned, o, 0, 3, 2), o + " 同 deco、facing 不同要轉"));
            checks.add(() -> assertTrue(ShellTargets.needsConversion(plain, o, 0, 3, 2), o + " 裝飾格是一般合金要轉"));
            checks.add(() -> assertTrue(ShellTargets.needsConversion(Blocks.BEDROCK.getDefaultState(), o, 0, 3, 2), o + " 基岩要轉"));
            checks.add(() -> assertFalse(ShellTargets.needsConversion(pillar, o, 0, 3, 2), o + " 已是目標不轉"));
            checks.add(() -> assertFalse(ShellTargets.needsConversion(plain, o, 0, 3, 3), o + " 一般合金格已是目標不轉"));
            checks.add(() -> assertTrue(ShellTargets.needsConversion(pillar, o, 0, 3, 3), o + " 一般合金格放了光柱要轉"));
            checks.add(() -> assertFalse(ShellTargets.needsConversion(Blocks.AIR.getDefaultState(), o, 0, 3, 2), o + " 空氣不轉、不補"));
            checks.add(() -> assertFalse(ShellTargets.needsConversion(Blocks.STONE.getDefaultState(), o, 0, 3, 2), o + " 別的方塊不轉"));
        }
        assertAll(checks);
    }

    /**
     * M9 T5（V24 的燈條位置；T6A 由 {@code M9StructureJudgmentTest} 搬來）：四個朝向，{@code deco=1}（Controller 燈條）的目標恰是 Controller 沿門平面左右相鄰的兩格（期望由
     * Controller 的世界座標往門平面左右各一格推得，不經 local 座標）。
     */
    @Test
    void stripTargetsAreTheTwoControllerNeighbours() {
        List<Executable> checks = new ArrayList<>();
        for (Direction facing : FACINGS) {
            ChamberFrame frame = new ChamberFrame(new BlockPos(-12, 70, 33), facing);
            Set<BlockPos> strips = new HashSet<>();
            Map<Integer, Integer> kinds = new TreeMap<>();
            for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
                if (!shell(x, y, z)) continue;
                BlockState target = ShellTargets.target(facing, x, y, z);
                kinds.merge(target.get(AdaptiveAlloyBlock.DECO), 1, Integer::sum);
                if (target.get(AdaptiveAlloyBlock.DECO) == 1) strips.add(ChamberGeometry.localToWorld(frame, x, y, z));
            }
            Direction along = facing.rotateYCounterclockwise();
            Set<BlockPos> neighbours = Set.of(frame.controllerPos().offset(along), frame.controllerPos().offset(along.getOpposite()));
            checks.add(() -> assertEquals(neighbours, strips, facing + " deco=1 的目標恰是 Controller 左右兩格：" + kinds));
        }
        assertAll(checks);
    }
}
