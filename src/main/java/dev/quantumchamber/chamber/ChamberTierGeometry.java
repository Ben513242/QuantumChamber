package dev.quantumchamber.chamber;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * 依等級的艙體幾何（M10 spec 第 2 節）；純幾何，不讀世界。
 * <p>座標是本體的 local 座標，規則與 {@link ChamberGeometry#localToWorld} 相同（x 向右＝{@code outwardFacing} 逆時針轉一次、y 向上、z 向艙內，Controller 在 (3,6,0)），
 * 但不限 0..6：local→世界用不檢查範圍的 {@link ChamberSpaceCoordinates#block}，{@link ChamberGeometry} 不改（spec 2.1、2.4）。
 * <p>「距本體的距離」是到本體（local 0..6）的 Chebyshev 距離。高階艙的外框範圍是 local −2..8（11×11×11，1331 格），每格恰好屬於一區（spec 1.1）：
 * <ul>
 *   <li>本體：距離 0，343 格；</li>
 *   <li>夾層：距離恰好 1，去掉正面 z=−1 那塊 x、y∈0..6，337 格；</li>
 *   <li>外裝甲：距離恰好 2，去掉正面 z=−2 那塊 x、y∈0..6，553 格；</li>
 *   <li>門前通道：z∈{−1,−2}、x、y∈0..6，98 格。</li>
 * </ul>
 * 擁有格與不變量格依等級：tier 7 是本體（343）與本體外殼面（218）；tier 11 另加外裝甲（896 與 771）。
 */
public final class ChamberTierGeometry {
    private static final int BODY_MAX = ChamberGeometry.OUTER_SIZE - 1;
    /** 外裝甲、夾層、門前通道的 local 座標，類別初始化時算好（P1 審查 M-3）；每次呼叫只做 local→世界的映射。迭代順序：x、y、z 由小到大。 */
    private static final Map<Region, List<BlockPos>> LOCAL_CELLS = localCells();

    private ChamberTierGeometry() {
    }

    /** 外框範圍：tier 7 等於 {@link ChamberGeometry#bounds}（local 0..6），tier 11 是 local −2..8。 */
    public static BlockBox bounds(ChamberFrame frame, ChamberTier tier) {
        int margin = margin(tier);
        BlockPos first = ChamberSpaceCoordinates.block(frame, -margin, -margin, -margin);
        BlockPos second = ChamberSpaceCoordinates.block(frame, BODY_MAX + margin, BODY_MAX + margin, BODY_MAX + margin);
        return new BlockBox(
                Math.min(first.getX(), second.getX()), Math.min(first.getY(), second.getY()), Math.min(first.getZ(), second.getZ()),
                Math.max(first.getX(), second.getX()), Math.max(first.getY(), second.getY()), Math.max(first.getZ(), second.getZ()));
    }

    /** 外裝甲的 553 格（迭代順序固定）。 */
    public static Set<BlockPos> armorCells(ChamberFrame frame) {
        return cells(frame, Region.ARMOR);
    }

    /** 夾層的 337 格（迭代順序固定）。 */
    public static Set<BlockPos> interlayerCells(ChamberFrame frame) {
        return cells(frame, Region.INTERLAYER);
    }

    /** 門前通道的 98 格（迭代順序固定）。 */
    public static Set<BlockPos> frontPassage(ChamberFrame frame) {
        return cells(frame, Region.FRONT_PASSAGE);
    }

    /** 擁有格（spec 2.2）：tier 7＝在本體內；tier 11＝在本體內，或在外裝甲上。夾層、門前通道與外框範圍外都不是。 */
    public static boolean owns(ChamberFrame frame, ChamberTier tier, BlockPos pos) {
        Region region = regionOf(frame, pos);
        return switch (tier) {
            case STANDARD -> region == Region.BODY;
            case ADVANCED -> region == Region.BODY || region == Region.ARMOR;
        };
    }

    /**
     * 不變量格（spec 2.2）：tier 7＝本體的外殼面（外殼、Controller、門，218 格；與投影保護索引的 {@code onShell} 同一條規則）；tier 11 另加外裝甲（合計 771 格）。
     */
    public static boolean invariant(ChamberFrame frame, ChamberTier tier, BlockPos pos) {
        BlockPos local = toLocal(frame, pos);
        Region region = regionOf(local.getX(), local.getY(), local.getZ());
        boolean bodyShell = region == Region.BODY && ChamberGeometry.isShellCell(local.getX(), local.getY(), local.getZ());
        return switch (tier) {
            case STANDARD -> bodyShell;
            case ADVANCED -> bodyShell || region == Region.ARMOR;
        };
    }

    /** 世界座標轉成 local 座標（{@link ChamberSpaceCoordinates#block} 的反運算，不限範圍）；電路複製用它判斷門格。 */
    public static BlockPos local(ChamberFrame frame, BlockPos pos) {
        return toLocal(frame, pos);
    }

    /** 外框範圍每邊比本體多出的格數：tier 7 是 0，tier 11 是 2。 */
    private static int margin(ChamberTier tier) {
        return (tier.size() - ChamberGeometry.OUTER_SIZE) / 2;
    }

    private static Set<BlockPos> cells(ChamberFrame frame, Region region) {
        List<BlockPos> locals = LOCAL_CELLS.get(region);
        Set<BlockPos> positions = new LinkedHashSet<>(locals.size() * 2);
        for (BlockPos local : locals) positions.add(ChamberSpaceCoordinates.block(frame, local.getX(), local.getY(), local.getZ()));
        return Collections.unmodifiableSet(positions);
    }

    /** 掃一次外框範圍（local −2..8），把外裝甲、夾層、門前通道三區的 local 座標依序記下（本體與範圍外不記）。 */
    private static Map<Region, List<BlockPos>> localCells() {
        int margin = margin(ChamberTier.ADVANCED);
        Map<Region, List<BlockPos>> cells = new EnumMap<>(Region.class);
        for (Region region : List.of(Region.ARMOR, Region.INTERLAYER, Region.FRONT_PASSAGE)) cells.put(region, new ArrayList<>());
        for (int x = -margin; x <= BODY_MAX + margin; x++) {
            for (int y = -margin; y <= BODY_MAX + margin; y++) {
                for (int z = -margin; z <= BODY_MAX + margin; z++) {
                    List<BlockPos> list = cells.get(regionOf(x, y, z));
                    if (list != null) list.add(new BlockPos(x, y, z));
                }
            }
        }
        cells.replaceAll((region, list) -> List.copyOf(list));
        return Collections.unmodifiableMap(cells);
    }

    private static Region regionOf(ChamberFrame frame, BlockPos pos) {
        BlockPos local = toLocal(frame, pos);
        return regionOf(local.getX(), local.getY(), local.getZ());
    }

    /** local 座標所屬的區；本體以外依距離分層，正面 x、y∈0..6 的 z=−1、−2 兩層讓給門前通道。 */
    private static Region regionOf(int x, int y, int z) {
        int distance = Math.max(gap(x), Math.max(gap(y), gap(z)));
        if (distance == 0) return Region.BODY;
        if (distance > margin(ChamberTier.ADVANCED)) return Region.OUTSIDE;
        if (z < 0 && gap(x) == 0 && gap(y) == 0) return Region.FRONT_PASSAGE;
        return distance == 1 ? Region.INTERLAYER : Region.ARMOR;
    }

    /** 單一軸上到本體（0..6）的距離。 */
    private static int gap(int value) {
        if (value < 0) return -value;
        return Math.max(0, value - BODY_MAX);
    }

    /** 世界座標轉回 local 座標（{@link ChamberSpaceCoordinates#block} 的反運算，不限範圍）。 */
    private static BlockPos toLocal(ChamberFrame frame, BlockPos pos) {
        Direction right = frame.outwardFacing().rotateYCounterclockwise();
        Direction inward = frame.outwardFacing().getOpposite();
        BlockPos controller = frame.controllerPos();
        int dx = pos.getX() - controller.getX();
        int dz = pos.getZ() - controller.getZ();
        return new BlockPos(
                ChamberGeometry.CONTROLLER_LOCAL_POS.getX() + dx * right.getOffsetX() + dz * right.getOffsetZ(),
                ChamberGeometry.CONTROLLER_LOCAL_POS.getY() + pos.getY() - controller.getY(),
                ChamberGeometry.CONTROLLER_LOCAL_POS.getZ() + dx * inward.getOffsetX() + dz * inward.getOffsetZ());
    }

    private enum Region {
        BODY,
        INTERLAYER,
        ARMOR,
        FRONT_PASSAGE,
        OUTSIDE
    }
}
