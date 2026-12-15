package dev.quantumchamber.chamber;

import static dev.quantumchamber.chamber.AdvancedChamberLayout.SCAN_MAX;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.SCAN_MIN;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.cells;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.world;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M10 V01（spec 第 2 節、10.1）：高階艙的幾何。四個朝向（兩個 Controller 位置，含負座標）下，外裝甲 553、夾層 337、門前通道 98、外框範圍 1331、
 * tier 11 的擁有格 896 與不變量格 771；三組格兩兩不相交，加上本體正好鋪滿外框範圍；tier 7 的 {@code bounds}、{@code owns}、{@code invariant} 和現行
 * （{@link ChamberGeometry#bounds}、本體 bounds 的包含、投影保護索引的 {@code onShell}）逐格相同。防的風險：誤判、保護範圍錯。預期值由
 * {@link AdvancedChamberLayout} 的手寫規則產生，不從 {@link ChamberTierGeometry} 推導。
 */
class ChamberTierGeometryTest {
    private static final List<BlockPos> CONTROLLERS = List.of(new BlockPos(40, 80, -20), new BlockPos(-300, -10, 900));

    @Test
    void advancedRegionsHaveSpecCountsAndExactPositionsInEveryOrientation() {
        List<Executable> checks = new ArrayList<>();
        for (ChamberFrame frame : frames()) {
            Set<BlockPos> armor = ChamberTierGeometry.armorCells(frame);
            Set<BlockPos> interlayer = ChamberTierGeometry.interlayerCells(frame);
            Set<BlockPos> passage = ChamberTierGeometry.frontPassage(frame);
            BlockBox bounds = ChamberTierGeometry.bounds(frame, ChamberTier.ADVANCED);
            int owned = countScanned(frame, pos -> ChamberTierGeometry.owns(frame, ChamberTier.ADVANCED, pos));
            int invariant = countScanned(frame, pos -> ChamberTierGeometry.invariant(frame, ChamberTier.ADVANCED, pos));
            checks.add(() -> assertEquals(553, armor.size(), frame + " 外裝甲格數"));
            checks.add(() -> assertEquals(337, interlayer.size(), frame + " 夾層格數"));
            checks.add(() -> assertEquals(98, passage.size(), frame + " 門前通道格數"));
            checks.add(() -> assertEquals(List.of(11, 11, 11), List.of(bounds.getBlockCountX(), bounds.getBlockCountY(), bounds.getBlockCountZ()),
                    frame + " 外框範圍 11×11×11＝1331"));
            checks.add(() -> assertEquals(896, owned, frame + " tier 11 擁有格（本體 343＋外裝甲 553）"));
            checks.add(() -> assertEquals(771, invariant, frame + " tier 11 不變量格（本體外殼面 218＋外裝甲 553）"));
            checks.add(() -> assertEquals(cells(frame, AdvancedChamberLayout::armor), armor, frame + " 外裝甲的位置"));
            checks.add(() -> assertEquals(cells(frame, AdvancedChamberLayout::interlayer), interlayer, frame + " 夾層的位置"));
            checks.add(() -> assertEquals(cells(frame, AdvancedChamberLayout::passage), passage, frame + " 門前通道的位置"));
        }
        assertAll(checks);
    }

    @Test
    void regionsAreDisjointAndTileTheAdvancedBoundsWithTheBody() {
        List<Executable> checks = new ArrayList<>();
        for (ChamberFrame frame : frames()) {
            Set<BlockPos> armor = ChamberTierGeometry.armorCells(frame);
            Set<BlockPos> interlayer = ChamberTierGeometry.interlayerCells(frame);
            Set<BlockPos> passage = ChamberTierGeometry.frontPassage(frame);
            Set<BlockPos> body = cells(frame, AdvancedChamberLayout::body);
            Set<BlockPos> union = new HashSet<>();
            for (Set<BlockPos> part : List.of(armor, interlayer, passage, body)) union.addAll(part);
            Set<BlockPos> boundsCells = boxCells(ChamberTierGeometry.bounds(frame, ChamberTier.ADVANCED));
            checks.add(() -> assertEquals(343, body.size(), frame + " 本體（手寫）"));
            checks.add(() -> assertTrue(Collections.disjoint(armor, interlayer), frame + " 外裝甲與夾層相交"));
            checks.add(() -> assertTrue(Collections.disjoint(armor, passage), frame + " 外裝甲與門前通道相交"));
            checks.add(() -> assertTrue(Collections.disjoint(interlayer, passage), frame + " 夾層與門前通道相交"));
            checks.add(() -> assertTrue(Collections.disjoint(body, armor) && Collections.disjoint(body, interlayer) && Collections.disjoint(body, passage),
                    frame + " 三組格之一與本體相交"));
            checks.add(() -> assertEquals(1331, union.size(), frame + " 三組格加本體"));
            checks.add(() -> assertEquals(boundsCells, union, frame + " 三組格加本體等於外框範圍"));
        }
        assertAll(checks);
    }

    @Test
    void standardTierMatchesCurrentGeometryCellByCell() {
        List<Executable> checks = new ArrayList<>();
        for (ChamberFrame frame : frames()) {
            BlockBox current = ChamberGeometry.bounds(frame);
            checks.add(() -> assertEquals(corners(current), corners(ChamberTierGeometry.bounds(frame, ChamberTier.STANDARD)), frame + " tier 7 bounds"));
            List<String> mismatches = new ArrayList<>();
            int inside = 0;
            int shell = 0;
            for (int x = SCAN_MIN; x <= SCAN_MAX; x++) {
                for (int y = SCAN_MIN; y <= SCAN_MAX; y++) {
                    for (int z = SCAN_MIN; z <= SCAN_MAX; z++) {
                        BlockPos pos = world(frame, x, y, z);
                        boolean expectedOwns = within(current, pos);
                        boolean expectedInvariant = onShell(current, pos);
                        if (expectedOwns) inside++;
                        if (expectedInvariant) shell++;
                        if (ChamberTierGeometry.owns(frame, ChamberTier.STANDARD, pos) != expectedOwns) mismatches.add("owns local(" + x + "," + y + "," + z + ")");
                        if (ChamberTierGeometry.invariant(frame, ChamberTier.STANDARD, pos) != expectedInvariant)
                            mismatches.add("invariant local(" + x + "," + y + "," + z + ")");
                    }
                }
            }
            int insideCount = inside;
            int shellCount = shell;
            checks.add(() -> assertEquals(343, insideCount, frame + " 本體 bounds 內的格數"));
            checks.add(() -> assertEquals(218, shellCount, frame + " onShell 的格數"));
            checks.add(() -> assertEquals(List.of(), mismatches, frame + " tier 7 與現行不同的格"));
        }
        assertAll(checks);
    }

    @Test
    void advancedOwnershipAndInvariantFollowBodyShellAndArmorCellByCell() {
        List<Executable> checks = new ArrayList<>();
        for (ChamberFrame frame : frames()) {
            List<String> mismatches = new ArrayList<>();
            for (int x = SCAN_MIN; x <= SCAN_MAX; x++) {
                for (int y = SCAN_MIN; y <= SCAN_MAX; y++) {
                    for (int z = SCAN_MIN; z <= SCAN_MAX; z++) {
                        BlockPos pos = world(frame, x, y, z);
                        boolean armor = AdvancedChamberLayout.armor(x, y, z);
                        boolean expectedOwns = AdvancedChamberLayout.body(x, y, z) || armor;
                        boolean expectedInvariant = AdvancedChamberLayout.bodyShell(x, y, z) || armor;
                        if (ChamberTierGeometry.owns(frame, ChamberTier.ADVANCED, pos) != expectedOwns) mismatches.add("owns local(" + x + "," + y + "," + z + ")");
                        if (ChamberTierGeometry.invariant(frame, ChamberTier.ADVANCED, pos) != expectedInvariant)
                            mismatches.add("invariant local(" + x + "," + y + "," + z + ")");
                    }
                }
            }
            checks.add(() -> assertEquals(List.of(), mismatches, frame + " tier 11 擁有格或不變量格不符的格"));
        }
        assertAll(checks);
    }

    /** NORTH、Controller 在 (0,64,0)：世界座標手算。local (x,y,z) → 世界 (3−x, 58+y, z)。 */
    @Test
    void northFrontOpeningBelongsOnlyToThePassage() {
        ChamberFrame frame = new ChamberFrame(new BlockPos(0, 64, 0), Direction.NORTH);
        Set<BlockPos> armor = ChamberTierGeometry.armorCells(frame);
        Set<BlockPos> interlayer = ChamberTierGeometry.interlayerCells(frame);
        Set<BlockPos> passage = ChamberTierGeometry.frontPassage(frame);
        List<Executable> checks = new ArrayList<>();
        // 門（z=0）正前方的兩層：世界 z=−1、−2，x −3..3、y 58..64，共 98 格。
        for (int x = -3; x <= 3; x++) {
            for (int y = 58; y <= 64; y++) {
                for (int z = -2; z <= -1; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    checks.add(() -> assertTrue(passage.contains(pos), pos + " 應在門前通道"));
                    checks.add(() -> assertFalse(armor.contains(pos), pos + " 不應在外裝甲"));
                    checks.add(() -> assertFalse(interlayer.contains(pos), pos + " 不應在夾層"));
                    checks.add(() -> assertFalse(ChamberTierGeometry.owns(frame, ChamberTier.ADVANCED, pos), pos + " 不是擁有格"));
                    checks.add(() -> assertFalse(ChamberTierGeometry.invariant(frame, ChamberTier.ADVANCED, pos), pos + " 不是不變量格"));
                }
            }
        }
        // 正面裝甲框（z=−2）與夾層框（z=−1）緊貼門前通道的那一圈。
        for (BlockPos frontArmor : List.of(new BlockPos(5, 61, -2), new BlockPos(-4, 61, -2), new BlockPos(0, 66, -2), new BlockPos(0, 57, -2),
                new BlockPos(4, 57, -2), new BlockPos(-5, 56, -2))) {
            checks.add(() -> assertTrue(armor.contains(frontArmor), frontArmor + " 是正面裝甲框"));
            checks.add(() -> assertTrue(ChamberTierGeometry.invariant(frame, ChamberTier.ADVANCED, frontArmor), frontArmor + " 是 tier 11 不變量格"));
            checks.add(() -> assertFalse(ChamberTierGeometry.owns(frame, ChamberTier.STANDARD, frontArmor), frontArmor + " 不是 tier 7 擁有格"));
        }
        for (BlockPos frontInterlayer : List.of(new BlockPos(4, 61, -1), new BlockPos(-4, 61, -1), new BlockPos(0, 65, -1), new BlockPos(0, 57, -1))) {
            checks.add(() -> assertTrue(interlayer.contains(frontInterlayer), frontInterlayer + " 是夾層"));
            checks.add(() -> assertFalse(ChamberTierGeometry.owns(frame, ChamberTier.ADVANCED, frontInterlayer), frontInterlayer + " 不是擁有格"));
        }
        // 門板中央（local 3,3,0）屬本體：兩個等級都是擁有格與不變量格。
        BlockPos door = new BlockPos(0, 61, 0);
        for (ChamberTier tier : ChamberTier.values()) {
            checks.add(() -> assertTrue(ChamberTierGeometry.owns(frame, tier, door), tier + " 門是擁有格"));
            checks.add(() -> assertTrue(ChamberTierGeometry.invariant(frame, tier, door), tier + " 門是不變量格"));
        }
        checks.add(() -> assertEquals(List.of(-5, 56, -2, 5, 66, 8), corners(ChamberTierGeometry.bounds(frame, ChamberTier.ADVANCED)), "tier 11 外框範圍"));
        checks.add(() -> assertEquals(List.of(-3, 58, 0, 3, 64, 6), corners(ChamberTierGeometry.bounds(frame, ChamberTier.STANDARD)), "tier 7 外框範圍"));
        assertAll(checks);
    }

    private static List<ChamberFrame> frames() {
        List<ChamberFrame> frames = new ArrayList<>();
        for (BlockPos controller : CONTROLLERS) {
            for (Direction facing : Direction.Type.HORIZONTAL) frames.add(new ChamberFrame(controller, facing));
        }
        return frames;
    }

    /** 掃描範圍（local −3..9）內符合條件的格數；比外框範圍多一圈，範圍外的格若被算進來會讓數字變大。 */
    private static int countScanned(ChamberFrame frame, Predicate<BlockPos> rule) {
        int count = 0;
        for (int x = SCAN_MIN; x <= SCAN_MAX; x++) {
            for (int y = SCAN_MIN; y <= SCAN_MAX; y++) {
                for (int z = SCAN_MIN; z <= SCAN_MAX; z++) {
                    if (rule.test(world(frame, x, y, z))) count++;
                }
            }
        }
        return count;
    }

    private static Set<BlockPos> boxCells(BlockBox box) {
        Set<BlockPos> cells = new HashSet<>();
        for (int x = box.getMinX(); x <= box.getMaxX(); x++) {
            for (int y = box.getMinY(); y <= box.getMaxY(); y++) {
                for (int z = box.getMinZ(); z <= box.getMaxZ(); z++) cells.add(new BlockPos(x, y, z));
            }
        }
        return cells;
    }

    private static List<Integer> corners(BlockBox box) {
        return List.of(box.getMinX(), box.getMinY(), box.getMinZ(), box.getMaxX(), box.getMaxY(), box.getMaxZ());
    }

    private static boolean within(BlockBox bounds, BlockPos pos) {
        return pos.getX() >= bounds.getMinX() && pos.getX() <= bounds.getMaxX()
                && pos.getY() >= bounds.getMinY() && pos.getY() <= bounds.getMaxY()
                && pos.getZ() >= bounds.getMinZ() && pos.getZ() <= bounds.getMaxZ();
    }

    /** 投影保護索引 {@code onShell}（collapse 套件，package-private）的同一條規則：在 bounds 內，且任一軸落在邊界上。 */
    private static boolean onShell(BlockBox bounds, BlockPos pos) {
        return within(bounds, pos) && (pos.getX() == bounds.getMinX() || pos.getX() == bounds.getMaxX()
                || pos.getY() == bounds.getMinY() || pos.getY() == bounds.getMaxY()
                || pos.getZ() == bounds.getMinZ() || pos.getZ() == bounds.getMaxZ());
    }
}
