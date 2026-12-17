package dev.quantumchamber.collapse;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.chamber.ChamberTierGeometry;
import dev.quantumchamber.universe.UniverseId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Clearable;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;

/**
 * 投影艙複製紅石電路（電路複製 spec 3.2～3.8）：讀出發艙的複製區、依 {@link ProjectionCircuit#plan} 寫進目的投影的四周，最後讓寫成的元件各收到一次原版的方塊更新。
 * {@code DestinationPreparer} 只在 PENDING 的第一次寫入回 {@code WRITTEN} 之後、同一個 tick 呼叫（spec 3.1）；這裡不判斷時點，也不記 log（結果帶著格數與原因，由呼叫端依
 * session 記錄）。只在 server thread 呼叫；不往外丟例外：任何一步丟出 {@link RuntimeException} 就停下，回已寫的格數與原因（spec 3.8：盡力而為）。
 * <ul>
 * <li><b>來源</b>（spec 3.2）：出發艙與目的投影同 XYZ、同朝向，所以兩邊以同一個 frame 逐格對應。外框 11×11×11 涵蓋的 chunk 在來源有任何一個不是 FULL 時一格都不寫（防禦，
 *     推論不可達：寫投影的那一刻出發艙一定已載入）；之後的讀取都在已 FULL 的 chunk 裡，不會載入 chunk。</li>
 * <li><b>不寫的格</b>（spec 3.6 第 1 點、D-3、D-11）：超出目的世界高度、目的地這一格的 chunk 不是 FULL、目的地現在是不可破壞的方塊（硬度小於 0）、目的地這一格受保護
 *     （{@link ChamberProtectionService#mayMutate}，只讀，和寫入時擋下 {@code setBlockState} 的是同一個判斷；所以不會先清了容器、寫入才被拒）、落在目的世界另一座艙投影的
 *     外框範圍（投影保護索引的 {@code intersecting}，PENDING、COMPLETE 都算；本艙在這個宇宙的 entry 不算；外框裡不受保護的 interior 也算）。會通知鄰格的元件另要求外擴 2 格的
 *     chunk 都是 FULL。這些格是某個元件的支撐時，那個元件也不寫（{@link ProjectionCircuit#plan}）。</li>
 * <li><b>寫法</b>（spec 3.6 第 2、3 點）：先寫全部支撐，再寫其他元件；每一格先 {@link Clearable#clear} 既有方塊實體的內容（容器不噴出物品），再以 {@link ProjectionWriter#FLAGS}
 *     寫入。不在 {@code authorizedMutation} 之內。支撐沒寫成時，依附它的元件跳過（不放上沒有支撐、會掉落的元件）。</li>
 * <li><b>寫成</b>：寫入之後讀回是同一種方塊，而且 {@code setBlockState} 回 true（新寫），或寫入之前這一格就已是要寫的狀態（原本就是，例如目的地本來就是石頭的支撐、重做時上一次
 *     寫好的格）。只看方塊種類：紅石粉放入時 {@code onBlockAdded} 會當場重算 {@code POWER}，讀回不會等於複製的狀態（讀碼勘誤第 5 點）。</li>
 * <li><b>穩定</b>（spec 3.7、D-5）：全部寫完之後，對每一格寫成的元件（含當支撐的紅石塊、紅石燈；不含寫成石頭的支撐）呼叫一次原版的鄰格更新（{@code updateNeighbor}，來源是自己），
 *     讓紅石粉、中繼器、比較器、火把、燈依原版規則重算。</li>
 * <li><b>失敗</b>（spec 3.8）：來源沒有載入、寫入時丟出例外、某一格沒寫成，都以 {@link Result#failure} 回傳；沒寫成的格不停下，其他格照寫。例外的 message 固定，沒寫成的格的
 *     明細放在 cause。</li>
 * </ul>
 */
public final class ProjectionCircuitCopier {
    /** 失敗原因裡最多列出的沒寫成的格數。 */
    private static final int SHOWN_CELLS = 8;
    /** 會通知鄰格的元件放入與更新時，通知到的水平距離（spec 3.6 第 1 點：紅石粉、紅石火把、中繼器、比較器）。 */
    private static final int NOTIFY_REACH = 2;

    private ProjectionCircuitCopier() {}

    /**
     * 複製的結果（支撐與元件都算）：{@code newlyWritten} 是這次寫入改變了的格數，{@code alreadyInPlace} 是寫入之前就已是要寫的狀態的格數，兩者合起來是寫成的格數
     * （{@link #placed}）；{@code failure} 只在複製沒有完整做完時存在（來源沒有載入、例外、某一格沒寫成），呼叫端記 WARN、不封存。
     */
    public record Result(int newlyWritten, int alreadyInPlace, Optional<RuntimeException> failure) {
        public Result {
            if (newlyWritten < 0 || alreadyInPlace < 0) throw new IllegalArgumentException("格數不能是負數：" + newlyWritten + "／" + alreadyInPlace);
            Objects.requireNonNull(failure, "failure");
        }

        /** 寫成的格數：新寫的加上原本就是的。 */
        public int placed() { return newlyWritten + alreadyInPlace; }
    }

    /** 一格的寫入結果（{@link #write}）。 */
    private enum Outcome { NEWLY_WRITTEN, ALREADY_IN_PLACE, NOT_WRITTEN }

    /**
     * 從 {@code source}（出發艙的世界）把複製區的電路寫進 {@code destination}（目的投影所在的世界）。{@code tier} 是目的投影的尺寸，決定複製區（spec 3.3、D-12）；
     * {@code chamber}、{@code universe} 是目的投影在投影保護索引的 key（自己的 entry 不算別座艙）。
     */
    public static Result copy(ServerWorld source, ServerWorld destination, ChamberFrame frame, ChamberTier tier, ProjectionProtectionIndex index, UUID chamber,
            UniverseId universe) {
        int newlyWritten = 0, alreadyInPlace = 0;
        try {
            Objects.requireNonNull(source, "source"); Objects.requireNonNull(destination, "destination"); Objects.requireNonNull(frame, "frame");
            Objects.requireNonNull(tier, "tier"); Objects.requireNonNull(index, "index"); Objects.requireNonNull(chamber, "chamber"); Objects.requireNonNull(universe, "universe");
            if (!destination.getServer().isOnThread()) throw new IllegalStateException("電路複製只能在 server thread 執行");
            if (!ProjectionWriter.loaded(source, ChamberTierGeometry.bounds(frame, ChamberTier.ADVANCED))) {
                return new Result(0, 0, Optional.of(new IllegalStateException("來源艙的複製區沒有載入")));
            }
            var plan = ProjectionCircuit.plan(frame, tier, source::getBlockState, pos -> blocked(destination, index, chamber, universe, pos),
                    pos -> notifyRangeLoaded(destination, pos));
            var placed = new ArrayList<ProjectionCircuit.Cell>();
            Set<BlockPos> failedSupports = new HashSet<>();
            var unwritten = new ArrayList<BlockPos>();
            // 1. 支撐（石頭、紅石塊、紅石燈）先寫：之後放入的元件通知鄰格時，它們的支撐已經在了（spec 3.6 第 2 點）。
            for (var cell : plan.supports()) {
                var outcome = write(destination, cell);
                if (outcome == Outcome.NOT_WRITTEN) {
                    failedSupports.add(cell.pos());
                    unwritten.add(cell.pos());
                    continue;
                }
                if (outcome == Outcome.NEWLY_WRITTEN) newlyWritten++; else alreadyInPlace++;
                placed.add(cell);
            }
            // 2. 其他元件：支撐在計畫裡卻沒寫成的跳過（D-11）。
            for (var cell : plan.components()) {
                var support = ProjectionCircuit.supportOf(cell.pos(), cell.state());
                if (support.isPresent() && failedSupports.contains(support.get())) continue;
                var outcome = write(destination, cell);
                if (outcome == Outcome.NOT_WRITTEN) {
                    unwritten.add(cell.pos());
                    continue;
                }
                if (outcome == Outcome.NEWLY_WRITTEN) newlyWritten++; else alreadyInPlace++;
                placed.add(cell);
            }
            // 3. 穩定：寫成的元件各收到一次原版的鄰格更新（spec 3.7、D-5）。寫成石頭的支撐不是元件，不更新。
            for (var cell : placed) {
                if (ProjectionCircuit.component(cell.state()).isPresent()) destination.updateNeighbor(cell.pos(), cell.state().getBlock(), cell.pos());
            }
            if (!unwritten.isEmpty()) {
                var shown = unwritten.stream().limit(SHOWN_CELLS).map(pos -> pos.toShortString() + "=" + destination.getBlockState(pos)).toList();
                return new Result(newlyWritten, alreadyInPlace, Optional.of(new IllegalStateException("電路複製有格子沒有寫成",
                        new IllegalStateException(unwritten.size() + " 格沒有寫成：" + shown))));
            }
            return new Result(newlyWritten, alreadyInPlace, Optional.empty());
        } catch (RuntimeException failure) {
            return new Result(newlyWritten, alreadyInPlace, Optional.of(failure));
        }
    }

    /** 寫一格（見類別說明的「寫法」與「寫成」）。 */
    private static Outcome write(ServerWorld destination, ProjectionCircuit.Cell cell) {
        var pos = cell.pos();
        var state = cell.state();
        boolean alreadyThere = destination.getBlockState(pos).equals(state);
        Clearable.clear(destination.getBlockEntity(pos));
        boolean changed = destination.setBlockState(pos, state, ProjectionWriter.FLAGS);
        if (!destination.getBlockState(pos).isOf(state.getBlock())) return Outcome.NOT_WRITTEN;
        if (changed) return Outcome.NEWLY_WRITTEN;
        return alreadyThere ? Outcome.ALREADY_IN_PLACE : Outcome.NOT_WRITTEN;
    }

    /** 不能寫的格（spec 3.6 第 1 點、D-3、D-11）；依序判斷，前面的條件成立就不讀後面的（chunk 不是 FULL 時不讀方塊）。 */
    private static boolean blocked(ServerWorld destination, ProjectionProtectionIndex index, UUID chamber, UniverseId universe, BlockPos pos) {
        if (destination.isOutOfHeightLimit(pos)) return true;
        if (destination.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4) == null) return true;
        if (destination.getBlockState(pos).getHardness(destination, pos) < 0) return true;
        if (!ChamberProtectionService.get().mayMutate(destination, pos)) return true;
        for (var entry : index.intersecting(destination.getRegistryKey(), new BlockBox(pos))) {
            if (!(entry.chamberUuid().equals(chamber) && entry.universeId().equals(universe))) return true;
        }
        return false;
    }

    /** 會通知鄰格的元件：{@code pos} 水平外擴 {@link #NOTIFY_REACH} 格涵蓋的 chunk 都是 FULL（不同步載入預載範圍外的 chunk）。 */
    private static boolean notifyRangeLoaded(ServerWorld destination, BlockPos pos) {
        return ProjectionWriter.loaded(destination, new BlockBox(pos.getX() - NOTIFY_REACH, pos.getY(), pos.getZ() - NOTIFY_REACH, pos.getX() + NOTIFY_REACH, pos.getY(),
                pos.getZ() + NOTIFY_REACH));
    }
}
