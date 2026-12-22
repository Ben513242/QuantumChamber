package dev.quantumchamber.collapse;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.chamber.ChamberTierGeometry;
import dev.quantumchamber.chamber.DoorPanels;
import dev.quantumchamber.chamber.MembraneState;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.chamber.ShellTargets;
import dev.quantumchamber.registry.ModBlocks;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.inventory.LootableInventory;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Clearable;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/**
 * spec §9.2 的投影寫入（F4b-1；PREPARE 的呼叫端屬 F4b-2）：在目的世界的同 XYZ、同朝向寫入投影艙的方塊，寫完逐格驗證。只寫方塊：不讀寫任何權威（projection
 * ledger 的 PENDING／COMPLETE、§6.5 的實體交叉檢查與 §9.2 的衝突都由 F4b-2 判斷），也不記 log（結果帶著原因與 cause，由 F4b-2 依 session 記錄）。只在
 * server thread 呼叫。
 * <ul>
 * <li><b>目標方塊</b>：shell（7×7×7 的邊界）為自適應合金，M9 T6A 起依位置帶裝飾（{@code deco}、{@code facing}，spec 文末修訂 R-3 的表，以 {@code outwardFacing} 換算）
 *     （{@link ShellTargets#target}，spec 6.1.6、修訂 R-5；M8 以前是基岩、T5 時期只有燈條，舊投影在修復時轉成目標）；local (3,6,0) 為 Controller，{@code FACING}＝outwardFacing，block entity 是方塊新建的預設值，不複製
 *     來源艙的身分欄位；門板 25 格（local x、y 1..5，z 0）為 bulkhead，{@code open=true}、{@code membrane=none}，M9 起另帶門板位置 {@code panel}（{@link DoorPanels#panel}，
 *     spec 5.2）。第一次寫入另把 interior 5×5×5 清成 AIR。</li>
 * <li><b>Controller 的比對</b>（M9 spec [D-18]）：Controller 格只比方塊與 {@code FACING}，不比燈號 {@code lamp}（供電協調在投影寫入之後改燈號；若照舊逐格 {@code equals}，
 *     修復與 checkpoint 前後的再驗會一直把燈號改回 0、一直做 checkpoint）。其他格（含門格的 {@code panel}）照舊逐格 {@code equals}。</li>
 * <li><b>兩種模式</b>（{@link Mode}）：第一次寫入（ledger 為 PENDING）寫完整的 7×7×7；修復（COMPLETE，EXISTING 再次造訪）只寫不變量 cell（shell、Controller、
 *     門）中與目標不同的格，不碰 interior，保留之前玩家在投影艙內的修改，門因此回到開啟。兩種模式都只寫與目標不同的格；第一次寫入時，Controller 的位置上
 *     若已有 Controller（例如寫到一半 crash 之後的 PENDING），先清成 AIR 再寫，讓 block entity 一定是新建的預設值。</li>
 * <li><b>寫入方式</b>（plan 決策 3，比照原版 {@code /setblock}）：寫入前清掉既有 block entity 的內容（{@link #discardContents}），箱子等容器在原版的
 *     {@code onStateReplaced} 不會噴出物品；flags 為 {@link #FLAGS}（{@code NOTIFY_LISTENERS | FORCE_STATE | SKIP_DROPS}：寫入本身不送鄰格的方塊更新，也不送形狀更新）；
 *     全部在 {@link ChamberProtectionService#authorizedMutation} 之內（COMPLETE 投影的不變量 cell 受 §9.3 保護）。<b>旗標管不到被覆寫方塊自己的 {@code onStateReplaced}</b>
 *     （M10 P5 審查技術席 M-5 更正）：原版不看旗標，被覆寫的紅石線、中繼器、比較器、紅石火把、通電中的拉桿或按鈕仍會通知鄰格，範圍外的紅石元件因此可能被觸發（例如投擲器或
 *     發射器動作一次）。容器都先清空，不會噴出物品；被觸發的投擲器、發射器丟出的是它自己的物品，物品仍在世界上，不是吞物。</li>
 * <li><b>既有 entity</b>：任何非旁觀玩家的 bbox 與這次要寫入的 cell 相交時，一個方塊都不寫（{@link Status#BLOCKED_BY_PLAYER}，呼叫端下一個 tick 再試）。
 *     第一次寫入的檢查範圍是整個 7×7×7；修復只看這次要寫的不變量 cell，所以留在投影艙 interior 的玩家不會擋住修復。非玩家 entity 不檢查、不移動、不移除，
 *     方塊照常寫入，後果交由原版處理（spec §2）。M8 T12A（spec 修訂 R-1）：第一次寫入、而且 Controller 的位置還沒有 Controller 時，就是投影艙第一次出現，不檢查玩家、照常
 *     寫入；範圍內的玩家與非玩家 entity 由呼叫端（{@code DestinationPreparer} 交給 {@code ProjectionArrival}）處置。Controller 已在（重做）與修復照舊檢查。</li>
 * <li><b>前提</b>：目的 volume 涵蓋的 chunk 都已是 FULL（F4b-2 的預載）。有任何一個不是時不讀不寫任何一格、不載入 chunk，回 {@link Status#NOT_LOADED}。</li>
 * <li><b>尺寸</b>（M10 spec 6.2）：4 參數的 {@link #write(ServerWorld, ChamberFrame, Mode, ChamberTier)} 依 entry 的尺寸寫；上面說的「7×7×7」「volume」在 tier 11 時是外框範圍
 *     （{@link ChamberTierGeometry#bounds}，11×11×11）。第一次寫入另把外裝甲 553 格寫成素面合金（預設狀態），夾層 337 格與門前通道 98 格清成 AIR，共 1331 格；修復的不變量 cell
 *     另加外裝甲，共 771 格，夾層、門前通道與 interior 不碰。{@code loaded} 與第一次寫入的擋人範圍都跟著用外框範圍。3 參數的版本是 tier 7（testmod 直接呼叫）。</li>
 * </ul>
 */
public final class ProjectionWriter {
    /** plan 決策 3 的 flags：通知 client（{@code NOTIFY_LISTENERS}），不送鄰格的形狀更新（{@code FORCE_STATE}），不掉落（{@code SKIP_DROPS}）；沒有 {@code NOTIFY_NEIGHBORS}。 */
    public static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS;
    /** 驗證失敗時，cause 的訊息最多列出的格數。 */
    private static final int SHOWN_MISMATCHES = 8;

    private ProjectionWriter() {}

    /** 寫法（spec §9.2）。 */
    public enum Mode {
        /**
         * 第一次寫入（ledger 為 PENDING）：整個 7×7×7，interior 清成 AIR；玩家檢查涵蓋整個 volume（Controller 還不在、也就是投影艙第一次出現時不檢查，見類別說明與
         * {@link ProjectionWriter#arriving}）。
         */
        FIRST_WRITE,
        /** 修復（ledger 為 COMPLETE）：只寫與目標不同的不變量 cell，不碰 interior；玩家檢查只看這次要寫的格。 */
        REPAIR
    }

    /** 寫入的結果；F4b-2 依它決定 COMPLETE、下一個 tick 再試，或 SEALED(PROJECTION_FAILED)。 */
    public enum Status {
        /** 寫入完成，而且這個模式的每一格都通過驗證。 */
        WRITTEN,
        /** 有非旁觀玩家的 bbox 與這次要寫入的 cell 相交：沒有寫任何方塊（{@link Result#blockingPlayers()}）；下一個 tick 再試。投影艙第一次出現時不檢查（類別說明）。 */
        BLOCKED_BY_PLAYER,
        /** 目的 volume 涵蓋的 chunk 有一個不是 FULL：沒有讀寫任何一格，也沒有載入 chunk；預載完成之後再試。 */
        NOT_LOADED,
        /** 寫完之後逐格驗證不符（{@link Result#mismatched()}，例如被其他 mod 拒絕或超出世界高度）。 */
        VERIFY_FAILED,
        /** 寫入時丟出例外：可能已寫了一部分；第一次寫入照第一次寫入重試，修復照修復重試（{@link Result#failure()}）。 */
        WRITE_FAILED
    }

    /**
     * 寫入的結果。{@code written} 是實際改變的格數；{@code mismatched} 只在 {@link Status#VERIFY_FAILED} 非空；{@code blockingPlayers} 只在
     * {@link Status#BLOCKED_BY_PLAYER} 非空；{@code failure} 只在 {@link Status#VERIFY_FAILED} 與 {@link Status#WRITE_FAILED} 存在（可直接當成
     * SEALED 的 root cause）。
     */
    public record Result(Status status, int written, List<BlockPos> mismatched, List<UUID> blockingPlayers, Optional<RuntimeException> failure) {
        public Result {
            Objects.requireNonNull(status, "status");
            mismatched = List.copyOf(mismatched);
            blockingPlayers = List.copyOf(blockingPlayers);
            Objects.requireNonNull(failure, "failure");
            if ((status == Status.VERIFY_FAILED || status == Status.WRITE_FAILED) != failure.isPresent()) {
                throw new IllegalArgumentException("只有 VERIFY_FAILED、WRITE_FAILED 帶 failure：" + status);
            }
            if ((status == Status.VERIFY_FAILED) != !mismatched.isEmpty()) throw new IllegalArgumentException("只有 VERIFY_FAILED 帶不符的格：" + status);
            if ((status == Status.BLOCKED_BY_PLAYER) != !blockingPlayers.isEmpty()) throw new IllegalArgumentException("只有 BLOCKED_BY_PLAYER 帶玩家：" + status);
        }

        /** 寫入完成並通過驗證。 */
        public boolean succeeded() { return status == Status.WRITTEN; }
    }

    /** {@link #controllerPresence} 的結果（spec §6.5 的實體交叉檢查用）。 */
    public enum ControllerPresence { ABSENT, PRESENT, NOT_LOADED }

    /**
     * 目的世界的投影 Controller 位置（local (3,6,0)）是否已經有 Controller 方塊（spec §6.5 的實體交叉檢查：ledger 沒有這個 key、這裡卻有 Controller 時，F4b-2
     * 進 SEALED(PROJECTION_CONFLICT)）。只查已是 FULL 的 chunk，不載入；不是 FULL 時為 {@link ControllerPresence#NOT_LOADED}。只在 server thread 呼叫。
     */
    public static ControllerPresence controllerPresence(ServerWorld world, ChamberFrame frame) {
        Objects.requireNonNull(world, "world"); Objects.requireNonNull(frame, "frame");
        requireServerThread(world);
        var pos = frame.controllerPos();
        var chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return ControllerPresence.NOT_LOADED;
        return chunk.getBlockState(pos).isOf(ModBlocks.CHAMBER_CONTROLLER) ? ControllerPresence.PRESENT : ControllerPresence.ABSENT;
    }

    /**
     * 投影艙第一次出現（M8 T12A，spec 修訂 R-1、D-34）：第一次寫入，而且投影 Controller 的位置還沒有 Controller（{@link ControllerPresence#ABSENT}）。寫入器以它決定不檢查
     * 玩家，{@code DestinationPreparer} 以它決定寫之前先等 entity storage：兩處共用這一個「寫之前」的判定。寫入之後要不要交給 {@code ProjectionArrival}，由
     * {@code DestinationPreparer} 另以 Controller 是否已寫成決定。寫入失敗、Controller 沒有寫成時，已寫的格可能在人身上而沒有處置（spec 修訂 R-1 第 1 點的定義；見 M8 已知
     * 限制表）。Controller 所在的 chunk 不是 FULL 時是 false（寫入器在確認 volume 都是 FULL 之後才判定）。只在 server thread 呼叫。
     */
    static boolean arriving(ServerWorld world, ChamberFrame frame, Mode mode) {
        return mode == Mode.FIRST_WRITE && controllerPresence(world, frame) == ControllerPresence.ABSENT;
    }

    /** tier 7 的寫入（M10 spec 6.2 第 1 點：保留給 testmod 直接呼叫），委派到 {@link #write(ServerWorld, ChamberFrame, Mode, ChamberTier)}。 */
    public static Result write(ServerWorld world, ChamberFrame frame, Mode mode) {
        return write(world, frame, mode, ChamberTier.STANDARD);
    }

    /**
     * 依 {@code mode} 與尺寸 {@code tier} 寫入投影（見類別說明），回傳結果；不丟出例外（寫入時的例外轉成 {@link Status#WRITE_FAILED}）。只在 server thread 呼叫（否則丟
     * {@link IllegalStateException}，這是 caller 錯誤）。testmod 的 {@code ProjectionWriteFaultMixin}、{@code ProjectionWriterCrashWindowMixin} 以完整描述子掛在這個方法上。
     */
    public static Result write(ServerWorld world, ChamberFrame frame, Mode mode, ChamberTier tier) {
        Objects.requireNonNull(world, "world"); Objects.requireNonNull(frame, "frame"); Objects.requireNonNull(mode, "mode"); Objects.requireNonNull(tier, "tier");
        requireServerThread(world);
        var bounds = ChamberTierGeometry.bounds(frame, tier);
        if (!loaded(world, bounds)) return new Result(Status.NOT_LOADED, 0, List.of(), List.of(), Optional.empty());
        var targets = targets(frame, mode, tier);
        var pending = new LinkedHashMap<BlockPos, BlockState>();
        targets.forEach((pos, target) -> { if (needsWrite(world, frame, mode, pos, target)) pending.put(pos, target); });
        var reach = mode == Mode.FIRST_WRITE ? List.of(box(bounds)) : pending.keySet().stream().map(Box::new).toList();
        // M8 T12A（spec 修訂 R-1）：投影艙第一次出現（arriving）不等玩家，範圍內的人由 ProjectionArrival 處置。重做與修復照舊等人。
        var blocking = arriving(world, frame, mode) ? List.<UUID>of() : blockingPlayers(world, reach);
        if (!blocking.isEmpty()) return new Result(Status.BLOCKED_BY_PLAYER, 0, List.of(), blocking, Optional.empty());
        int[] written = {0};
        try {
            ChamberProtectionService.get().authorizedMutation(() -> pending.forEach((pos, target) -> {
                if (writeCell(world, frame, mode, pos, target)) written[0]++;
            }));
        } catch (RuntimeException failure) {
            return new Result(Status.WRITE_FAILED, written[0], List.of(), List.of(), Optional.of(failure));
        }
        var mismatched = mismatched(world, frame, mode, targets);
        if (mismatched.isEmpty()) return new Result(Status.WRITTEN, written[0], List.of(), List.of(), Optional.empty());
        var shown = mismatched.stream().limit(SHOWN_MISMATCHES).map(pos -> pos.toShortString() + "=" + world.getBlockState(pos)).toList();
        return new Result(Status.VERIFY_FAILED, written[0], mismatched, List.of(), Optional.of(new IllegalStateException(
                "投影寫入之後逐格驗證不符 " + mismatched.size() + " 格（" + mode + "）：" + shown)));
    }

    /**
     * 這個模式要驗證的每一格與它的目標狀態，依 local 座標固定的順序：第一次寫入是整個 7×7×7（interior 為 AIR），修復只有不變量 cell（shell、Controller、門）。門格的目標帶
     * M9 的門板位置（spec 5.2），外殼格的目標是合金與依位置的裝飾（{@link ShellTargets#target}，spec 6.1.6、修訂 R-5）；Controller 的目標燈號是預設的 0，但比對時不看燈號（{@link #matches}）。
     */
    static Map<BlockPos, BlockState> targets(ChamberFrame frame, Mode mode) {
        return targets(frame, mode, ChamberTier.STANDARD);
    }

    /**
     * 同 {@link #targets(ChamberFrame, Mode)}，依尺寸（M10 spec 6.2 第 3 點）：本體的目標與 tier 7 相同；tier 11 另有外框範圍裡本體以外的格——外裝甲是素面合金（預設狀態，
     * {@code deco=0}、{@code facing=north}），夾層與門前通道是 AIR，修復只含外裝甲。順序是外框範圍的 local x、y、z 由小到大（tier 7 就是 0..6，與 M9 相同）。
     */
    static Map<BlockPos, BlockState> targets(ChamberFrame frame, Mode mode, ChamberTier tier) {
        var controller = ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, frame.outwardFacing());
        var door = QuantumBulkheadBlock.withDoor(ModBlocks.QUANTUM_BULKHEAD.getDefaultState(), true, MembraneState.NONE);
        var air = Blocks.AIR.getDefaultState();
        var armorTarget = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        Set<BlockPos> armor = tier == ChamberTier.ADVANCED ? ChamberTierGeometry.armorCells(frame) : Set.of();
        var result = new LinkedHashMap<BlockPos, BlockState>();
        int last = ChamberGeometry.OUTER_SIZE - 1;
        // 外框範圍每邊比本體多出的格數：tier 7 是 0，tier 11 是 2。
        int margin = (tier.size() - ChamberGeometry.OUTER_SIZE) / 2;
        for (int x = -margin; x <= last + margin; x++) for (int y = -margin; y <= last + margin; y++) for (int z = -margin; z <= last + margin; z++) {
            boolean body = x >= 0 && x <= last && y >= 0 && y <= last && z >= 0 && z <= last;
            if (!body) {
                // 本體以外（只有 tier 11）：外裝甲、夾層、門前通道。
                var pos = ChamberSpaceCoordinates.block(frame, x, y, z);
                boolean armored = armor.contains(pos);
                if (!armored && mode == Mode.REPAIR) continue;
                result.put(pos, armored ? armorTarget : air);
                continue;
            }
            boolean shell = ChamberGeometry.isShellCell(x, y, z);
            if (!shell && mode == Mode.REPAIR) continue;
            BlockState target;
            if (x == ChamberGeometry.CONTROLLER_LOCAL_POS.getX() && y == ChamberGeometry.CONTROLLER_LOCAL_POS.getY() && z == ChamberGeometry.CONTROLLER_LOCAL_POS.getZ()) {
                target = controller;
            } else if (z == 0 && x > 0 && x < last && y > 0 && y < last) {
                target = QuantumBulkheadBlock.withPanel(door, DoorPanels.panel(frame.outwardFacing(), x, y));
            } else {
                target = shell ? ShellTargets.target(frame.outwardFacing(), x, y, z) : air;
            }
            result.put(ChamberGeometry.localToWorld(frame, x, y, z), target);
        }
        return result;
    }

    /** 這一格這次要不要寫：與目標不同（{@link #matches}）；第一次寫入時，Controller 位置上已有的 Controller 也要重寫（block entity 一定是新建的預設值）。 */
    private static boolean needsWrite(ServerWorld world, ChamberFrame frame, Mode mode, BlockPos pos, BlockState target) {
        if (!matches(frame, pos, world.getBlockState(pos), target)) return true;
        return mode == Mode.FIRST_WRITE && pos.equals(frame.controllerPos());
    }

    /**
     * 這一格是否已是目標（M9 spec [D-18]）：Controller 格只比方塊與 {@code FACING}（燈號由供電協調維護，不是寫入器的目標）；其他格逐格 {@code equals}（門格含 {@code panel}，
     * 外殼含合金的 {@code deco}、{@code facing}，所以基岩的舊外殼、T5 時期只有燈條的合金、被改成一般合金或 {@code facing} 被改掉的裝飾格都會被修復；interior 照舊）。
     */
    private static boolean matches(ChamberFrame frame, BlockPos pos, BlockState current, BlockState target) {
        if (pos.equals(frame.controllerPos())) {
            return current.isOf(ModBlocks.CHAMBER_CONTROLLER) && target.isOf(ModBlocks.CHAMBER_CONTROLLER)
                    && current.get(ChamberControllerBlock.FACING) == target.get(ChamberControllerBlock.FACING);
        }
        return current.equals(target);
    }

    /** 寫一格：先清空既有 block entity 的內容（容器不噴出物品），再以 {@link #FLAGS} 寫入；回傳這一格是否改變。 */
    private static boolean writeCell(ServerWorld world, ChamberFrame frame, Mode mode, BlockPos pos, BlockState target) {
        discardContents(world, pos);
        boolean changed = false;
        if (mode == Mode.FIRST_WRITE && pos.equals(frame.controllerPos()) && world.getBlockState(pos).isOf(ModBlocks.CHAMBER_CONTROLLER)) {
            changed = world.setBlockState(pos, Blocks.AIR.getDefaultState(), FLAGS);
        }
        return world.setBlockState(pos, target, FLAGS) || changed;
    }

    /**
     * 覆寫一格之前清掉既有方塊實體的內容，容器在原版的 {@code onStateReplaced} 才不會噴出物品。先取消還沒產生的戰利品表（1.4.0 W5-3）：沒開過的戰利品箱要到散落時才產生內容，
     * 只清空格子的話整箱戰利品會噴出來。{@link ProjectionCircuitCopier} 也用。
     */
    static void discardContents(ServerWorld world, BlockPos pos) {
        var entity = world.getBlockEntity(pos);
        if (entity instanceof LootableInventory lootable) lootable.setLootTable(null);
        Clearable.clear(entity);
    }

    /** 逐格驗證：每一格都是目標狀態；Controller 另要有 block entity，第一次寫入時 block entity 沒有 chamber UUID（不複製來源的身分欄位）。 */
    private static List<BlockPos> mismatched(ServerWorld world, ChamberFrame frame, Mode mode, Map<BlockPos, BlockState> targets) {
        var result = new ArrayList<BlockPos>();
        targets.forEach((pos, target) -> {
            boolean ok = matches(frame, pos, world.getBlockState(pos), target);
            if (ok && pos.equals(frame.controllerPos())) {
                ok = world.getBlockEntity(pos) instanceof ChamberControllerBlockEntity controller && !controller.isRemoved()
                        && (mode == Mode.REPAIR || controller.chamberUuid() == null);
            }
            if (!ok) result.add(pos.toImmutable());
        });
        return result;
    }

    /** bbox 與任何一個 {@code reach} 相交的非旁觀玩家（依世界的玩家順序）。 */
    private static List<UUID> blockingPlayers(ServerWorld world, List<Box> reach) {
        if (reach.isEmpty()) return List.of();
        var result = new ArrayList<UUID>();
        for (var player : world.getPlayers()) {
            if (player.isSpectator()) continue;
            var bbox = player.getBoundingBox();
            if (reach.stream().anyMatch(bbox::intersects)) result.add(player.getUuid());
        }
        return result;
    }

    /** {@code bounds} 水平涵蓋的 chunk 都是 FULL（只查詢，不載入）。{@code ProjectionCircuitCopier} 也用（電路複製 C2）。 */
    static boolean loaded(ServerWorld world, BlockBox bounds) {
        var manager = world.getChunkManager();
        for (int x = bounds.getMinX() >> 4; x <= bounds.getMaxX() >> 4; x++)
            for (int z = bounds.getMinZ() >> 4; z <= bounds.getMaxZ() >> 4; z++)
                if (manager.getWorldChunk(x, z) == null) return false;
        return true;
    }

    /**
     * 投影的範圍（整格；M10 起是 {@code bounds} 傳進來的外框範圍）。{@code ProjectionArrival} 的範圍也由它推導（M8 T12A 審查 PRODUCTION-04：同一個推導只有一份，兩處的範圍才不會
     * 不一致）。
     */
    static Box box(BlockBox bounds) {
        return new Box(bounds.getMinX(), bounds.getMinY(), bounds.getMinZ(), bounds.getMaxX() + 1, bounds.getMaxY() + 1, bounds.getMaxZ() + 1);
    }

    private static void requireServerThread(ServerWorld world) {
        if (!world.getServer().isOnThread()) throw new IllegalStateException("投影寫入只能在 server thread 執行");
    }
}
