package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.*;
import dev.quantumchamber.registry.ModBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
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
}
