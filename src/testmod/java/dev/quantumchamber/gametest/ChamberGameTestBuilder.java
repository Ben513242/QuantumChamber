package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.*;
import dev.quantumchamber.registry.ModBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/** 固定的人工定義 fixture，不從 validator 推導預期結果。 */
public final class ChamberGameTestBuilder {
    public static final BlockPos CONTROLLER = new BlockPos(7, 7, 4);
    private ChamberGameTestBuilder() {}

    public static ChamberFrame build(TestContext context, boolean open, Direction facing, boolean missingShell) {
        return build(context,open,facing,missingShell,true);
    }

    public static ChamberFrame buildForSession(TestContext context,boolean open,Direction facing,boolean missingShell) {
        return build(context,open,facing,missingShell,false);
    }
    public static ChamberFrame buildForSession(TestContext context,boolean open,Direction facing,boolean missingShell,BlockPos offset) {
        return build(context,open,facing,missingShell,false,offset);
    }

    /** M9 T5（spec 6.1.5、V25）：外殼以 {@code shell} 蓋（例如 M8 以前的基岩艙，驗轉換），其餘同 {@link #build}。 */
    public static ChamberFrame buildWithShell(TestContext context,boolean open,Direction facing,BlockState shell) {
        return build(context,open,facing,false,true,BlockPos.ORIGIN,shell);
    }

    /** 同 {@link #buildWithShell}，但同 {@link #buildForSession} 不標記 M1 foundation。 */
    public static ChamberFrame buildForSessionWithShell(TestContext context,boolean open,Direction facing,BlockState shell) {
        return build(context,open,facing,false,false,BlockPos.ORIGIN,shell);
    }

    /**
     * M10 P3a：同 {@link #buildWithShell}，但錨點再加 {@code offset}（模板相對；例如 (0,−1,0) 讓 NORTH 艙的地板落在模板 y 0）。{@link #CONTROLLER}、{@link #controller}
     * 不適用於移過的艙，改用 {@code frame.controllerPos()}。
     */
    public static ChamberFrame buildWithShellAt(TestContext context,boolean open,Direction facing,BlockState shell,BlockPos offset) {
        return build(context,open,facing,false,true,offset,shell);
    }

    private static ChamberFrame build(TestContext context,boolean open,Direction facing,boolean missingShell,boolean foundation) {
        return build(context,open,facing,missingShell,foundation,BlockPos.ORIGIN);
    }
    /**
     * 一般 fixture 以自適應合金（一般合金 {@code deco=0}、{@code facing=north}，像玩家用合金新蓋、還沒登記的艙）蓋外殼：M9 spec 第 13 節的精確替換，結構判定接受基岩與合金，語意不變。
     * 驗轉換的案例以 {@link #buildWithShell} 指定基岩。
     */
    private static ChamberFrame build(TestContext context,boolean open,Direction facing,boolean missingShell,boolean foundation,BlockPos offset) {
        return build(context,open,facing,missingShell,foundation,offset,ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
    }
    private static ChamberFrame build(TestContext context,boolean open,Direction facing,boolean missingShell,boolean foundation,BlockPos offset,BlockState shellState) {
        BlockPos anchor = switch (facing) {
            case NORTH -> CONTROLLER;
            case SOUTH -> new BlockPos(7, 7, 10);
            case EAST -> new BlockPos(10, 7, 7);
            case WEST -> new BlockPos(4, 7, 7);
            default -> throw new IllegalArgumentException("fixture 僅支援水平朝向");
        };
        anchor=anchor.add(offset);
        ChamberFrame frame = new ChamberFrame(context.getAbsolutePos(anchor), facing);
        M1FoundationSessionFixture.set(context.getWorld(),frame.controllerPos(),foundation);
        ChamberProtectionService.get().authorizedMutation(() -> {
            for (int x = 0; x < 7; x++) {
                for (int y = 0; y < 7; y++) {
                    for (int z = 0; z < 7; z++) {
                        BlockPos pos = frame.controllerPos().offset(facing.rotateYCounterclockwise(), x - 3)
                                .add(0, y - 6, 0).offset(facing.getOpposite(), z);
                        boolean shell = x == 0 || x == 6 || y == 0 || y == 6 || z == 0 || z == 6;
                        var state = shell ? shellState : Blocks.AIR.getDefaultState();
                        if (z == 0 && x > 0 && x < 6 && y > 0 && y < 6) {
                            state = ModBlocks.QUANTUM_BULKHEAD.getDefaultState().with(QuantumBulkheadBlock.OPEN, open);
                        }
                        if (missingShell && x == 0 && y == 3 && z == 3) state = Blocks.AIR.getDefaultState();
                        context.getWorld().setBlockState(pos, state, 3);
                    }
                }
            }
            context.getWorld().setBlockState(frame.controllerPos(),
                    ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, facing), 3);
        });
        return frame;
    }

    public static ChamberControllerBlockEntity controller(TestContext context) {
        return (ChamberControllerBlockEntity) context.getWorld().getBlockEntity(context.getAbsolutePos(CONTROLLER));
    }

    // ---------------------------------------------------------------- M10 高階艙（11×11×11；plan P-3）
    // 錨點＝7×7×7 的錨點＋(0,2,0)（NORTH 是 (7,9,4)）。四個朝向的外框範圍（local −2..8）都是模板相對 x、z 2..12、y 1..11，落在 m1_empty（16×12×16）內。
    // M10 P3a：原本是＋(0,1,0)，外框底面在模板 y 0；GameTest 模板的原點在世界 y=−60，那一層落在主世界最底下 5 層（天然基岩層，外裝甲轉換跳過），所以上移一格。
    // 要故意落在底層的案例用 buildAdvancedAt。
    // 高階 fixture 一律用下面的常數與 advancedController，不混用 7 的 CONTROLLER／controller(context)：(7,7,4) 在高階艙是門格。
    // 外裝甲、夾層、門前通道由 test 自己以 local 座標的手寫規則推得（advancedZone），不讀 production 的 ChamberTierGeometry。

    /** {@link #buildAdvanced} 的錨點相對 7×7×7 錨點的位移（M10 P5 起 public：M7 的 {@code NativeEntry}／{@code HomeEntry} 以它當 offset 蓋高階原艙）。 */
    public static final BlockPos ADVANCED_OFFSET = new BlockPos(0, 2, 0);
    /** 高階艙（NORTH）的 Controller（模板相對座標）。 */
    public static final BlockPos ADVANCED_CONTROLLER = new BlockPos(7, 9, 4);
    /** 高階艙（NORTH）的供電位置：Controller 上方 local (3,7,0)，在夾層裡。其他朝向也是 Controller 正上方一格。 */
    public static final BlockPos ADVANCED_POWER = new BlockPos(7, 10, 4);

    /** 高階艙 local 座標（−2..8）所屬的區（spec 1.1）。 */
    public enum AdvancedZone { BODY, INTERLAYER, ARMOR, PASSAGE }

    /**
     * 高階艙 local (x, y, z) 的區：到本體 local 0..6 的 Chebyshev 距離 0 是本體、1 是夾層、2 是外裝甲；正面 z=−1、−2 而且 x、y 在 0..6 的是門前通道。
     * 超出 −2..8 時丟 IllegalArgumentException。
     */
    public static AdvancedZone advancedZone(int x, int y, int z) {
        int distance = Math.max(gapToBody(x), Math.max(gapToBody(y), gapToBody(z)));
        if (distance > 2) throw new IllegalArgumentException("不在高階艙的外框範圍內：(" + x + "," + y + "," + z + ")");
        if (distance == 0) return AdvancedZone.BODY;
        if (z < 0 && x >= 0 && x <= 6 && y >= 0 && y <= 6) return AdvancedZone.PASSAGE;
        return distance == 1 ? AdvancedZone.INTERLAYER : AdvancedZone.ARMOR;
    }

    private static int gapToBody(int value) {
        return value < 0 ? -value : Math.max(0, value - 6);
    }

    /** {@code frame} 這座艙 local (x, y, z) 的世界座標（不限 0..6；與 {@link #build} 的換算相同：x 沿外向逆時針、y 向上、z 向艙內，Controller 在 (3,6,0)）。 */
    public static BlockPos advancedPos(ChamberFrame frame, int x, int y, int z) {
        var facing = frame.outwardFacing();
        return frame.controllerPos().offset(facing.rotateYCounterclockwise(), x - 3).add(0, y - 6, 0).offset(facing.getOpposite(), z);
    }

    /** {@code frame} 這座高階艙某一區的全部格（世界座標；x、y、z 由小到大）。 */
    public static java.util.List<BlockPos> advancedCells(ChamberFrame frame, AdvancedZone zone) {
        var cells = new java.util.ArrayList<BlockPos>();
        for (int x = -2; x <= 8; x++) for (int y = -2; y <= 8; y++) for (int z = -2; z <= 8; z++)
            if (advancedZone(x, y, z) == zone) cells.add(advancedPos(frame, x, y, z));
        return java.util.List.copyOf(cells);
    }

    /**
     * M10 P2（plan P-3、V07）：蓋一座高階艙並標記 M1 foundation（同 {@link #build}）。本體同 {@link #build}（外殼是一般合金、門開關依 {@code open}），錨點是 7×7×7 的錨點＋(0,2,0)；
     * 外裝甲 553 格以 {@code armor} 蓋（V07 用基岩），夾層與門前通道是空氣（要放紅石或其他方塊的測試另外寫）。
     */
    public static ChamberFrame buildAdvanced(TestContext context, boolean open, Direction facing, BlockState armor) {
        return buildAdvancedAt(context, open, facing, armor, ADVANCED_OFFSET);
    }

    /**
     * M10 P3a：同 {@link #buildAdvanced}，但錨點是 7×7×7 的錨點＋{@code offset}（例如 (0,1,0) 讓外框底面落在模板 y 0）。{@link #ADVANCED_CONTROLLER}、{@link #ADVANCED_POWER}、
     * {@link #advancedController(TestContext)} 只適用於 {@link #buildAdvanced} 的錨點，移過的艙改用依 frame 算的 helper。
     */
    public static ChamberFrame buildAdvancedAt(TestContext context, boolean open, Direction facing, BlockState armor, BlockPos offset) {
        return buildAdvanced(context, open, facing, armor, offset, true);
    }

    /**
     * M10 P5（plan P-3）：同 {@link #buildAdvanced}，但同 {@link #buildForSession} 不標記 M1 foundation（M5 的塌縮 fixture 要讓 session 開始）。錨點、供電位置與 controller 存取
     * 同 {@link #buildAdvanced}（{@link #ADVANCED_CONTROLLER}、{@link #ADVANCED_POWER}、{@link #advancedController(TestContext)}）。
     */
    public static ChamberFrame buildAdvancedForSession(TestContext context, boolean open, Direction facing, BlockState armor) {
        return buildAdvanced(context, open, facing, armor, ADVANCED_OFFSET, false);
    }

    /**
     * M10 P5（plan P-3）：只把 {@code frame} 這座艙的外裝甲 553 格以授權寫入蓋成 {@code armor}，夾層與門前通道不動（M7 的 {@code NativeEntry} 已在門前掛了拉桿、站了 operator）。
     * 呼叫端負責讓外框範圍落在模板內（錨點＋(0,2,0)）。
     */
    public static void advancedArmor(ServerWorld world, ChamberFrame frame, BlockState armor) {
        ChamberProtectionService.get().authorizedMutation(() -> {
            for (var pos : advancedCells(frame, AdvancedZone.ARMOR)) world.setBlockState(pos, armor, 3);
        });
    }

    private static ChamberFrame buildAdvanced(TestContext context, boolean open, Direction facing, BlockState armor, BlockPos offset, boolean foundation) {
        var frame = build(context, open, facing, false, foundation, offset, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
        ChamberProtectionService.get().authorizedMutation(() -> {
            for (int x = -2; x <= 8; x++) for (int y = -2; y <= 8; y++) for (int z = -2; z <= 8; z++) {
                var zone = advancedZone(x, y, z);
                if (zone == AdvancedZone.BODY) continue;
                context.getWorld().setBlockState(advancedPos(frame, x, y, z), zone == AdvancedZone.ARMOR ? armor : Blocks.AIR.getDefaultState(), 3);
            }
        });
        return frame;
    }

    /** 高階艙（NORTH，{@link #ADVANCED_CONTROLLER}）的 Controller block entity。 */
    public static ChamberControllerBlockEntity advancedController(TestContext context) {
        return (ChamberControllerBlockEntity) context.getWorld().getBlockEntity(context.getAbsolutePos(ADVANCED_CONTROLLER));
    }

    /**
     * M10 P3（P2 審查 M-5）：任何朝向的高階艙的供電位置（世界座標）：Controller 正上方，local (3,7,0)，在夾層裡。NORTH 以外的朝向不要用 {@link #ADVANCED_POWER}。
     */
    public static BlockPos advancedPower(ChamberFrame frame) {
        return advancedPos(frame, 3, 7, 0);
    }

    /** M10 P3（P2 審查 M-5）：任何朝向的高階艙的 Controller block entity（依 {@code frame} 的位置讀）。NORTH 以外的朝向不要用 {@link #advancedController(TestContext)}。 */
    public static ChamberControllerBlockEntity advancedController(TestContext context, ChamberFrame frame) {
        return (ChamberControllerBlockEntity) context.getWorld().getBlockEntity(frame.controllerPos());
    }
}
