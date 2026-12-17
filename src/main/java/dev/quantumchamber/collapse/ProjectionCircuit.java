package dev.quantumchamber.collapse;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.chamber.ChamberTierGeometry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ButtonBlock;
import net.minecraft.block.WallMountedBlock;
import net.minecraft.block.WallRedstoneTorchBlock;
import net.minecraft.util.math.BlockPos;

/**
 * 投影艙複製紅石電路的計畫（電路複製 spec 3.3～3.5）：純函式，不碰 server、不讀寫世界；世界的讀取與「哪些格不能寫」都由呼叫端以函式傳入。
 * <p>複製區（{@link #region}）是外框 11×11×11 之內、不屬於目的投影本身的格；元件（{@link #component}）只有 8 種；
 * 每個元件的支撐（{@link #supportOf}）依 spec 3.5 決定：落在投影本身就不寫（門格除外，元件不寫）、落在複製區就寫成石頭（紅石塊與紅石燈照寫）、落在複製區外元件不寫。
 */
public final class ProjectionCircuit {
    /** 本體的最大 local 座標（local 0..6）。 */
    private static final int BODY_MAX = ChamberGeometry.OUTER_SIZE - 1;
    /** 外框範圍每邊比本體多出的格數上限（tier 11 的 2 格）。 */
    private static final int MARGIN = 2;

    private ProjectionCircuit() {
    }

    /** 計畫裡的一格：位置與要寫的狀態。 */
    public record Cell(BlockPos pos, BlockState state) {
    }

    /** 計畫：{@code supports} 先寫（石頭、紅石塊、紅石燈），{@code components} 後寫；兩個清單都依 {@link #region} 的迭代順序，同一格只出現一次。 */
    public record Plan(List<Cell> supports, List<Cell> components) {
    }

    /**
     * 複製區：tier 11 是夾層＋門前通道（435 格，依序是夾層再門前通道，各自 x、y、z 由小到大）；tier 7 是 local −2..8 去掉本體（988 格，x、y、z 由小到大）。
     * 回不可改的 {@link LinkedHashSet}，迭代順序固定。
     */
    public static Set<BlockPos> region(ChamberFrame frame, ChamberTier tier) {
        Set<BlockPos> region = new LinkedHashSet<>();
        switch (tier) {
            case ADVANCED -> {
                region.addAll(ChamberTierGeometry.interlayerCells(frame));
                region.addAll(ChamberTierGeometry.frontPassage(frame));
            }
            case STANDARD -> {
                for (int x = -MARGIN; x <= BODY_MAX + MARGIN; x++) {
                    for (int y = -MARGIN; y <= BODY_MAX + MARGIN; y++) {
                        for (int z = -MARGIN; z <= BODY_MAX + MARGIN; z++) {
                            if (inBody(x, y, z)) continue;
                            region.add(ChamberSpaceCoordinates.block(frame, x, y, z));
                        }
                    }
                }
            }
        }
        return Collections.unmodifiableSet(region);
    }

    /** 元件的寫入狀態（spec 3.4）；不是 8 種元件回空。按鈕一律寫成沒按下，其他照原樣。 */
    public static Optional<BlockState> component(BlockState source) {
        Block block = source.getBlock();
        // 不用 BlockTags.BUTTONS：JUnit 沒有 populate tag（讀碼勘誤第 4 點）。
        if (block instanceof ButtonBlock) return Optional.of(source.with(ButtonBlock.POWERED, false));
        if (block == Blocks.LEVER
                || block == Blocks.REDSTONE_WIRE
                || block == Blocks.REPEATER
                || block == Blocks.COMPARATOR
                || block == Blocks.REDSTONE_TORCH
                || block == Blocks.REDSTONE_WALL_TORCH
                || block == Blocks.REDSTONE_BLOCK
                || block == Blocks.REDSTONE_LAMP) {
            return Optional.of(source);
        }
        return Optional.empty();
    }

    /** 元件的支撐位置（spec 3.5 第 1 點）；紅石塊、紅石燈沒有支撐。 */
    public static Optional<BlockPos> supportOf(BlockPos pos, BlockState component) {
        Block block = component.getBlock();
        if (block == Blocks.REDSTONE_WIRE || block == Blocks.REPEATER || block == Blocks.COMPARATOR || block == Blocks.REDSTONE_TORCH) {
            return Optional.of(pos.down());
        }
        if (block == Blocks.REDSTONE_WALL_TORCH) {
            return Optional.of(pos.offset(component.get(WallRedstoneTorchBlock.FACING).getOpposite()));
        }
        if (block == Blocks.LEVER || block instanceof ButtonBlock) {
            return Optional.of(switch (component.get(WallMountedBlock.FACE)) {
                case FLOOR -> pos.down();
                case CEILING -> pos.up();
                case WALL -> pos.offset(component.get(WallMountedBlock.FACING).getOpposite());
            });
        }
        return Optional.empty();
    }

    /** 放入或更新時會通知鄰格（外擴 2 格）的元件：紅石粉、兩種紅石火把、中繼器、比較器。 */
    public static boolean notifiesNeighbors(BlockState component) {
        Block block = component.getBlock();
        return block == Blocks.REDSTONE_WIRE
                || block == Blocks.REDSTONE_TORCH
                || block == Blocks.REDSTONE_WALL_TORCH
                || block == Blocks.REPEATER
                || block == Blocks.COMPARATOR;
    }

    /**
     * 算出要寫的格（spec 3.5、3.6）。
     *
     * @param source             讀來源艙的方塊（只會對複製區內的格與它們的支撐位置呼叫）
     * @param blocked            不能寫的格（別座艙投影的外框、目的地不可破壞、超出高度、chunk 不是 FULL；由呼叫端組合）
     * @param notifyRangeLoaded  會通知鄰格的元件，外擴 2 格涵蓋的 chunk 是否全部 FULL
     */
    public static Plan plan(
            ChamberFrame frame, ChamberTier tier, Function<BlockPos, BlockState> source, Predicate<BlockPos> blocked, Predicate<BlockPos> notifyRangeLoaded) {
        Set<BlockPos> region = region(frame, tier);
        Map<BlockPos, BlockState> supports = new HashMap<>();
        Map<BlockPos, BlockState> components = new HashMap<>();
        for (BlockPos pos : region) {
            Optional<BlockState> candidate = component(source.apply(pos));
            if (candidate.isEmpty() || blocked.test(pos)) continue;
            BlockState state = candidate.get();
            if (isSelfSupporting(state)) {
                supports.put(pos, state);
                continue;
            }
            if (notifiesNeighbors(state) && !notifyRangeLoaded.test(pos)) continue;
            Optional<BlockPos> support = supportOf(pos, state);
            if (support.isEmpty()) continue;
            BlockPos supportPos = support.get();
            if (ChamberTierGeometry.owns(frame, tier, supportPos)) {
                // 落在投影本身：由投影艙的方塊撐住，不寫；門格在投影裡是開的，元件不寫。
                if (isDoorCell(ChamberTierGeometry.local(frame, supportPos))) continue;
            } else if (region.contains(supportPos)) {
                if (blocked.test(supportPos)) continue;
                Optional<BlockState> supportComponent = component(source.apply(supportPos));
                if (supportComponent.isPresent()) {
                    // 支撐本身是元件：只有紅石塊、紅石燈能撐（照元件複製）；其他元件撐不住（防禦）。
                    if (!isSelfSupporting(supportComponent.get())) continue;
                    supports.put(supportPos, supportComponent.get());
                } else {
                    supports.put(supportPos, Blocks.STONE.getDefaultState());
                }
            } else {
                continue;
            }
            components.put(pos, state);
        }
        List<Cell> orderedSupports = new ArrayList<>(supports.size());
        List<Cell> orderedComponents = new ArrayList<>(components.size());
        for (BlockPos pos : region) {
            BlockState support = supports.get(pos);
            if (support != null) orderedSupports.add(new Cell(pos, support));
            BlockState component = components.get(pos);
            if (component != null) orderedComponents.add(new Cell(pos, component));
        }
        return new Plan(Collections.unmodifiableList(orderedSupports), Collections.unmodifiableList(orderedComponents));
    }

    /** 紅石塊與紅石燈沒有支撐，自己就能當別的元件的支撐，所以放進 {@code supports}。 */
    private static boolean isSelfSupporting(BlockState component) {
        Block block = component.getBlock();
        return block == Blocks.REDSTONE_BLOCK || block == Blocks.REDSTONE_LAMP;
    }

    /** 門格：local z==0、x 與 y 都在 1..5（和 {@code ProjectionWriter.targets} 的門格規則一致）。 */
    private static boolean isDoorCell(BlockPos local) {
        int last = BODY_MAX - 1;
        return local.getZ() == 0 && local.getX() >= 1 && local.getX() <= last && local.getY() >= 1 && local.getY() <= last;
    }

    private static boolean inBody(int x, int y, int z) {
        return x >= 0 && x <= BODY_MAX && y >= 0 && y <= BODY_MAX && z >= 0 && z <= BODY_MAX;
    }
}
