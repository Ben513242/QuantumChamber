package dev.quantumchamber.chamber;

import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.universe.DimensionRole;
import java.util.Objects;
import net.minecraft.block.Block;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Direction;

/**
 * M9 門板拼圖（spec 5.2、[D-14]、[D-15]；plan [P-6]）：門板位置公式與 chamber 端的外觀寫入旗標。
 * <ul>
 * <li>位置：門格在 local (x, y, 0)，x、y 為 1～5（{@link ChamberGeometry} 的門板）；row＝5−y（最上一排是 0）；col 是門平面軸（{@link MembraneState#axisFor}）上世界座標由小到大
 *     排成的 0～4，<b>不依 local x</b>；{@code panel}＝1＋row×5＋col。模型的南、西面貼 tile(row, col)，北、東面貼 tile(row, 4−col)，所以從艙外或艙內看都不鏡像。</li>
 * <li>寫入：拼板與燈號一律以 {@link #FLAGS}（不通知鄰格、不做形狀更新、不掉落）在 {@link ChamberProtectionService#authorizedMutation} 內寫，只改 {@code panel}
 *     （{@link QuantumBulkheadBlock#withPanel}）、只寫與目標不同的格。{@code M9AppearanceWriteGuardTest} 守門。</li>
 * </ul>
 * 誰在什麼時機拼板見 spec 5.2：玩家開關整面門之後（{@code WorldChamberDoorAdapter}；原版維度與動態宇宙世界，排除走廊世界）、供電協調（{@code ChamberPowerCoordinator}；
 * 已登記原艙、已核實或 Dead Chamber 的投影）、投影寫入（collapse 的 {@code ProjectionWriter}，只用 {@link #panel}）。
 */
public final class DoorPanels {
    /** 門板每一排（與每一列）的格數。 */
    public static final int SIDE = 5;
    /** 門板的格數，也是 {@link QuantumBulkheadBlock#PANEL} 的上限（0＝未拼好）。 */
    public static final int CELLS = SIDE * SIDE;
    /**
     * chamber 端外觀維護寫入（拼板、燈號；T5 起含外殼轉換）的旗標：與 collapse 的 {@code ProjectionWriter.FLAGS} 同值（chamber package 不 import collapse，所以另放一份；
     * {@code M9AppearanceWriteGuardTest} 核對兩者相同）。沒有 {@code NOTIFY_NEIGHBORS}、有 {@code FORCE_STATE}：鄰格不觸發物理與紅石，observer 不會因外觀改變而觸發。
     */
    public static final int FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS;

    private DoorPanels() {}

    /**
     * 朝向為 {@code outwardFacing} 的艙，門格 local ({@code x}, {@code y}, 0) 的 {@code panel}（1～{@value #CELLS}）。local x 沿
     * {@code outwardFacing.rotateYCounterclockwise()} 前進（{@link ChamberGeometry#localToWorld}）：那個方向是門平面軸的正向時，世界座標隨 local x 遞增，col＝x−1；否則
     * col＝5−x。
     *
     * @throws IllegalArgumentException x 或 y 不在 1～5，或 outwardFacing 不是水平方向
     */
    public static int panel(Direction outwardFacing, int x, int y) {
        Objects.requireNonNull(outwardFacing, "outwardFacing");
        if (!outwardFacing.getAxis().isHorizontal()) throw new IllegalArgumentException("門的朝向必須是水平方向：" + outwardFacing);
        if (x < 1 || x > SIDE || y < 1 || y > SIDE) throw new IllegalArgumentException("門格的 local x、y 必須在 1～" + SIDE + "：(" + x + "," + y + ")");
        int row = SIDE - y;
        int col = outwardFacing.rotateYCounterclockwise().getDirection() == Direction.AxisDirection.POSITIVE ? x - 1 : SIDE - x;
        return 1 + row * SIDE + col;
    }

    /** {@code panel} 在十字上（row 或 col 是 2；spec 5.4 的發光格）。0（未拼好）不在。 */
    public static boolean onCross(int panel) {
        if (panel < 1 || panel > CELLS) return false;
        int row = (panel - 1) / SIDE, col = (panel - 1) % SIDE;
        return row == 2 || col == 2;
    }

    /**
     * 玩家開關整面門之後要不要拼板（spec 5.2 第 1 點）：原版維度與本 mod 的動態宇宙世界；走廊世界（{@code SuperpositionWorld.KEY}）一律不拼，走廊入口艙的 {@code panel}
     * 才恆為 0（技術席 M-4）。其他 mod 的維度也不拼（spec 寫明只限原版維度與動態宇宙世界）。
     */
    public static boolean assemblesIn(ServerWorld world) {
        var key = world.getRegistryKey();
        if (key.equals(dev.quantumchamber.superposition.SuperpositionWorld.KEY)) return false;
        return DimensionRole.fromVanillaKey(key).isPresent() || "quantumchamber".equals(key.getValue().getNamespace());
    }

    /**
     * 把 {@code frame} 這面門 25 格的 {@code panel} 補成公式（spec 5.2）：只改 {@code panel}、只寫與目標不同的格；不是 bulkhead 的格略過（呼叫端已確認結構有效）。
     * 全部在 {@link ChamberProtectionService#authorizedMutation} 內以 {@link #FLAGS} 寫。回傳寫了幾格。只在 server thread、門的 chunk 都已載入時呼叫（只查詢、不載入）。
     */
    public static int assemble(ServerWorld world, ChamberFrame frame) {
        Objects.requireNonNull(world, "world"); Objects.requireNonNull(frame, "frame");
        int[] written = {0};
        ChamberProtectionService.get().authorizedMutation(() -> {
            for (int y = 1; y <= SIDE; y++) for (int x = 1; x <= SIDE; x++) {
                var pos = ChamberGeometry.localToWorld(frame, x, y, 0);
                var state = world.getBlockState(pos);
                int target = panel(frame.outwardFacing(), x, y);
                if (!state.isOf(ModBlocks.QUANTUM_BULKHEAD) || state.get(QuantumBulkheadBlock.PANEL) == target) continue;
                if (world.setBlockState(pos, QuantumBulkheadBlock.withPanel(state, target), FLAGS)) written[0]++;
            }
        });
        return written[0];
    }
}
