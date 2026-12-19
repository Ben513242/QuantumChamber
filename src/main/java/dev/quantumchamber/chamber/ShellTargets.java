package dev.quantumchamber.chamber;

import dev.quantumchamber.registry.ModBlocks;
import java.util.Objects;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Direction;

/**
 * M9 外殼的合金目標（spec 6.1.5、6.1.6；T6A 是 spec 文末「修訂（2026-12-11，使用者第 37～40 題）」的 R-3、R-5，[D-45]、[D-46]；plan [P-6]）：每個外殼格的目標（依位置的裝飾表）
 * 與外殼轉換。供電協調器（原艙與投影的外殼轉換，{@link #convert}）、collapse 的 {@code ProjectionWriter}（投影寫入的外殼目標）與走廊入口艙（{@code SessionEntranceAllocator}）
 * 共用這一份（collapse、corridor 可以 import chamber，反過來不行）。
 * <ul>
 * <li>外殼格：7×7×7 的邊界扣掉門板 25 格（local x、y 1～5，z 0）與 Controller（local (3,6,0)），共 {@value #CELLS} 格（{@link #isShell}）。</li>
 * <li>目標（{@link #target}）：合金，{@code deco}、{@code facing} 依位置表（{@link #decoration}、{@link #decorationFacing}）：58 個裝飾格、其餘 134 格一般合金。位置只由 local 座標
 *     決定，{@code facing} 由外向 {@code o} 與 {@code r}＝{@code o} 逆時針（local +x）換算，世界座標經 {@link ChamberGeometry#localToWorld}，所以四個朝向的裝飾都在同一個相對位置。</li>
 * <li>轉換（{@link #convert}）：只換目前是基岩的格、只改狀態與目標不同的合金；其他格（空氣、別的方塊）、門板、Controller、interior 一律不碰，也不補缺格。
 *     M10 P3a：天然基岩層（{@link NaturalBedrockLayers}：每個維度最底下 5 層、地獄 y=123～127、終界任何高度）的基岩也不轉，維持基岩（不然「OFF 且已核對」時生存玩家挖得穿世界屏障）；
 *     同一層裡已是合金的格照常改成目標狀態，已轉成合金的不轉回基岩。原艙與投影的轉換一律適用。全部在 {@link ChamberProtectionService#authorizedMutation} 內以 {@link DoorPanels#FLAGS} 寫（不通知鄰格、不做形狀更新：貼著外殼的 observer 不觸發）。
 *     {@code M9AppearanceWriteGuardTest} 守門：外殼轉換恰一處寫入、旗標是 chamber 端的常數，合金的 {@code deco} 只由 {@link #target} 給出；守門只掃 chamber package
 *     （collapse 的 {@code ProjectionWriter} 與走廊的 {@code SessionEntranceAllocator} 只用 {@link #target} 當寫入目標，不在這個守門內）。誰在什麼條件下轉換見
 *     {@code ChamberPowerCoordinator}（spec 6.1.5 的 (1)～(4)、6.1.6）。</li>
 * </ul>
 */
public final class ShellTargets {
    /** 一座艙的外殼格數。 */
    public static final int CELLS = 192;
    private static final int LAST = ChamberGeometry.OUTER_SIZE - 1;

    // 裝飾種類（AdaptiveAlloyBlock 的 deco 值，修訂 R-3 的表）。
    private static final int PLAIN = 0;
    private static final int STRIP = 1;
    private static final int FRAME_STRIP = 2;
    private static final int FRAME_DOT = 3;
    private static final int FLOOR_CROSS = 4;
    private static final int FLOOR_CORE = 5;
    private static final int WALL_PILLAR = 6;
    private static final int WALL_VENT = 7;
    private static final int WALL_GRILLE = 8;
    private static final int CEILING_CORE = 9;

    private ShellTargets() {}

    /** local (x, y, z) 是外殼格：邊界，而且不是門板、不是 Controller。座標不在 0～6 時丟 IllegalArgumentException（{@link ChamberGeometry#isShellCell}）。 */
    public static boolean isShell(int x, int y, int z) {
        if (!ChamberGeometry.isShellCell(x, y, z)) return false;
        if (z == 0 && x >= 1 && x <= LAST - 1 && y >= 1 && y <= LAST - 1) return false;
        var controller = ChamberGeometry.CONTROLLER_LOCAL_POS;
        return x != controller.getX() || y != controller.getY() || z != controller.getZ();
    }

    /**
     * 外殼格 local (x, y, z) 的合金目標（修訂 R-3）：{@code deco}＝{@link #decoration}、{@code facing}＝{@link #decorationFacing}（{@code outward} 是這座艙的外向
     * {@code frame.outwardFacing()}）。不是外殼格、或 {@code outward} 不是水平方向時丟 IllegalArgumentException。
     */
    public static BlockState target(Direction outward, int x, int y, int z) {
        if (!isShell(x, y, z)) throw new IllegalArgumentException("不是外殼格：(" + x + "," + y + "," + z + ")");
        Objects.requireNonNull(outward, "outward");
        if (!outward.getAxis().isHorizontal()) throw new IllegalArgumentException("外向必須是水平方向：" + outward);
        return ModBlocks.ADAPTIVE_ALLOY.getDefaultState().with(AdaptiveAlloyBlock.DECO, decoration(x, y, z))
                .with(AdaptiveAlloyBlock.FACING, decorationFacing(outward, x, y, z));
    }

    /**
     * 外殼格的裝飾種類（修訂 R-3 的位置表；呼叫端保證是外殼格）：
     * <ul>
     * <li>正面 z=0：Controller 左右 (2,6,0)、(4,6,0) 燈條；x∈{0,6} 的 y 2～4 門框直燈條、y 1 與 5 門框燈點；四角素面。</li>
     * <li>地板 y=0（x、z 都在 1～5）：(3,0,3) 中心，(3,0,z) 與 (x,0,3) 十字光。天花板 y=6：(3,6,3) 核心。</li>
     * <li>三面內壁（左壁 x=0、右壁 x=6：沿牆座標 u＝z；後壁 z=6：u＝x；y 1～5）：u∈{2,4} 的 y 2～5 紫光柱、y 1 通風口；u=3 的 y 1、2 機櫃格柵。</li>
     * </ul>
     */
    private static int decoration(int x, int y, int z) {
        if (z == 0) {
            if (y == LAST && (x == 2 || x == 4)) return STRIP;
            if (x == 0 || x == LAST) {
                if (y >= 2 && y <= 4) return FRAME_STRIP;
                if (y == 1 || y == 5) return FRAME_DOT;
            }
            return PLAIN;
        }
        boolean innerX = x >= 1 && x <= LAST - 1, innerY = y >= 1 && y <= LAST - 1, innerZ = z >= 1 && z <= LAST - 1;
        if (y == 0 && innerX && innerZ) {
            if (x == 3 && z == 3) return FLOOR_CORE;
            return x == 3 || z == 3 ? FLOOR_CROSS : PLAIN;
        }
        if (y == LAST && innerX && innerZ) return x == 3 && z == 3 ? CEILING_CORE : PLAIN;
        int u;
        if ((x == 0 || x == LAST) && innerY && innerZ) u = z;
        else if (z == LAST && innerX && innerY) u = x;
        else return PLAIN;
        if (u == 2 || u == 4) return y == 1 ? WALL_VENT : WALL_PILLAR;
        if (u == 3 && y <= 2) return WALL_GRILLE;
        return PLAIN;
    }

    /**
     * 外殼格的 {@code facing}（修訂 R-3）：正面類朝外（{@code o}）；地板十字沿 local z 的那一臂（x=3）朝 {@code o}、沿 local x 的那一臂（z=3）朝 {@code r}；內壁類朝艙內
     * （左壁 x=0 朝 {@code r}、右壁 x=6 朝 {@code r} 的反向、後壁 z=6 朝 {@code o}）；一般合金、地板中心、天花板核心固定 north，讓每格只有一個目標狀態。
     */
    private static Direction decorationFacing(Direction outward, int x, int y, int z) {
        Direction right = outward.rotateYCounterclockwise();
        return switch (decoration(x, y, z)) {
            case STRIP, FRAME_STRIP, FRAME_DOT -> outward;
            case FLOOR_CROSS -> x == 3 ? outward : right;
            case WALL_PILLAR, WALL_VENT, WALL_GRILLE -> x == 0 ? right : x == LAST ? right.getOpposite() : outward;
            default -> Direction.NORTH;
        };
    }

    /**
     * 外殼格 local (x, y, z) 目前的方塊 {@code current} 要不要轉（修訂 R-5）：基岩，或是狀態不等於目標的合金（同 {@code deco} 不同 {@code facing} 也要轉）。其他方塊（含空氣）
     * 一律不轉。
     */
    static boolean needsConversion(BlockState current, Direction outward, int x, int y, int z) {
        if (current.isOf(Blocks.BEDROCK)) return true;
        return current.isOf(ModBlocks.ADAPTIVE_ALLOY) && !current.equals(target(outward, x, y, z));
    }

    /**
     * 把 {@code frame} 這座艙的外殼轉成合金與裝飾（見類別說明），回傳寫了幾格（0＝已經轉好）。呼叫端確認轉換的條件、bounds 已載入、結構有效之後，在 server thread 呼叫：
     * bounds 已載入是呼叫端的保證，這個方法本身不檢查（讀寫的都是已載入的格，所以不會載入 chunk）。冪等；不寫 registry、journal、ledger。寫到一半丟出時已寫的格留著：
     * 外殼是基岩、合金與部分裝飾混合，結構判定照樣有效（spec 6.1.3），下一次呼叫補完。M10 P3a：落在天然基岩層（{@link NaturalBedrockLayers}）的基岩跳過、
     * 不算寫入，所以這種艙轉好之後再呼叫也回 0。
     */
    public static int convert(ServerWorld world, ChamberFrame frame) {
        Objects.requireNonNull(world, "world"); Objects.requireNonNull(frame, "frame");
        var outward = frame.outwardFacing();
        int[] written = {0};
        ChamberProtectionService.get().authorizedMutation(() -> {
            for (int x = 0; x <= LAST; x++) for (int y = 0; y <= LAST; y++) for (int z = 0; z <= LAST; z++) {
                if (!isShell(x, y, z)) continue;
                var pos = ChamberGeometry.localToWorld(frame, x, y, z);
                var current = world.getBlockState(pos);
                // M10 P3a：天然基岩層的基岩維持基岩（挖不穿世界屏障）。
                if (current.isOf(Blocks.BEDROCK) && NaturalBedrockLayers.contains(world, pos)) continue;
                if (!needsConversion(current, outward, x, y, z)) continue;
                if (world.setBlockState(pos, target(outward, x, y, z), DoorPanels.FLAGS)) written[0]++;
            }
        });
        return written[0];
    }
}
