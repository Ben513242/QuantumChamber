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
import java.util.function.BiFunction;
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
 * M9 T1（spec 6.1.3、V24 的判定部分）：外殼格永久接受基岩與自適應合金（不論 {@code deco}、{@code facing}、不論在不在裝飾格），可以混；其他任何方塊都是
 * SHELL_MISSING；門板與 Controller 位置的判定不變。艙體以真實的方塊狀態組成，經 {@link WorldChamberBlockView#cellOf} 對到判定用的格，再交
 * {@link ChamberDetector}。T6A：裝飾表（含 T5 的燈條位置）在 {@code M9DecorationLayoutTest}。
 */
class M9StructureJudgmentTest {
    private final ChamberDetector detector = new ChamberDetector();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        ModBlocks.register();
    }

    @Test
    void bedrockAlloyAndMixedShellsAreValid() {
        BlockState bedrock = Blocks.BEDROCK.getDefaultState();
        BlockState alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        BlockState decorated = alloy.with(AdaptiveAlloyBlock.DECO, 6).with(AdaptiveAlloyBlock.FACING, Direction.EAST);
        Map<String, BiFunction<Integer, BlockPos, BlockState>> shells = Map.of(
                "全基岩", (index, pos) -> bedrock,
                "全合金", (index, pos) -> alloy,
                "全裝飾合金", (index, pos) -> decorated,
                "基岩、合金、裝飾合金輪流", (index, pos) -> switch (index % 3) { case 0 -> bedrock; case 1 -> alloy; default -> decorated; },
                "一半基岩一半合金", (index, pos) -> index < 96 ? bedrock : alloy);
        List<Executable> checks = new ArrayList<>();
        for (Direction facing : Direction.Type.HORIZONTAL) {
            ChamberFrame frame = new ChamberFrame(new BlockPos(40, 80, -20), facing);
            for (var shell : shells.entrySet()) {
                for (boolean open : new boolean[] {false, true}) {
                    var result = detector.validate(view(chamber(frame, open, shell.getValue())), frame);
                    checks.add(() -> assertTrue(result.valid(), facing + " " + shell.getKey() + " open=" + open + "：" + result.failures()));
                    checks.add(() -> assertEquals(!open, result.sealed(), facing + " " + shell.getKey() + " open=" + open + " 的 sealed"));
                }
            }
        }
        assertAll(checks);
    }

    @Test
    void anyOtherShellBlockIsShellMissing() {
        BlockState alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        List<Executable> checks = new ArrayList<>();
        for (Direction facing : Direction.Type.HORIZONTAL) {
            ChamberFrame frame = new ChamberFrame(new BlockPos(-300, 64, 900), facing);
            BlockPos shellCell = ChamberGeometry.localToWorld(frame, 0, 3, 3);
            for (BlockState other : List.of(Blocks.AIR.getDefaultState(), Blocks.STONE.getDefaultState(), Blocks.OBSIDIAN.getDefaultState(),
                    ModBlocks.QUANTUM_BULKHEAD.getDefaultState())) {
                var cells = chamber(frame, false, (index, pos) -> alloy);
                cells.put(shellCell, other);
                var result = detector.validate(view(cells), frame);
                checks.add(() -> assertFalse(result.valid(), facing + " 外殼一格是 " + other));
                checks.add(() -> assertTrue(result.failures().contains(ChamberStructureResult.Failure.SHELL_MISSING), facing + " 外殼一格是 " + other + "：" + result.failures()));
            }
            // 門板與 Controller 的位置放合金：判定不變（不是門、不是 Controller）。
            var doorAlloy = chamber(frame, false, (index, pos) -> alloy);
            doorAlloy.put(ChamberGeometry.localToWorld(frame, 2, 2, 0), alloy);
            var door = detector.validate(view(doorAlloy), frame);
            checks.add(() -> assertTrue(!door.valid() && door.failures().contains(ChamberStructureResult.Failure.BULKHEAD_MISSING), facing + " 門板放合金：" + door.failures()));
            var controllerAlloy = chamber(frame, false, (index, pos) -> alloy);
            controllerAlloy.put(frame.controllerPos(), alloy.with(AdaptiveAlloyBlock.DECO, 1).with(AdaptiveAlloyBlock.FACING, facing));
            var controller = detector.validate(view(controllerAlloy), frame);
            checks.add(() -> assertTrue(!controller.valid() && controller.failures().contains(ChamberStructureResult.Failure.CONTROLLER_MISSING),
                    facing + " Controller 放合金：" + controller.failures()));
        }
        assertAll(checks);
    }

    @Test
    void alloyMapsToShellCellRegardlessOfDecoration() {
        List<Executable> checks = new ArrayList<>();
        var states = ModBlocks.ADAPTIVE_ALLOY.getStateManager().getStates();
        checks.add(() -> assertEquals(40, states.size(), "合金 40 個狀態（deco 0～9 × facing 四向）"));
        for (BlockState state : states) {
            checks.add(() -> assertEquals(ChamberCell.BEDROCK, WorldChamberBlockView.cellOf(state), state + " 是外殼格"));
        }
        assertAll(checks);
        assertAll(
                () -> assertEquals(ChamberCell.BEDROCK, WorldChamberBlockView.cellOf(Blocks.BEDROCK.getDefaultState()), "基岩仍是外殼格"),
                () -> assertEquals(ChamberCell.OTHER, WorldChamberBlockView.cellOf(Blocks.STONE.getDefaultState()), "石頭不是外殼格"),
                () -> assertEquals(ChamberCell.CONTROLLER, WorldChamberBlockView.cellOf(ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.LAMP, 5)),
                        "任何 lamp 的 Controller 都是 Controller"),
                () -> assertEquals(ChamberCell.BULKHEAD_CLOSED, WorldChamberBlockView.cellOf(QuantumBulkheadBlock.withPanel(ModBlocks.QUANTUM_BULKHEAD.getDefaultState(), 13)),
                        "任何 panel 的關門都是關門"),
                () -> assertEquals(ChamberCell.BULKHEAD_OPEN, WorldChamberBlockView.cellOf(QuantumBulkheadBlock.withPanel(
                        QuantumBulkheadBlock.withOpen(ModBlocks.QUANTUM_BULKHEAD.getDefaultState(), true), 25)), "任何 panel 的開門都是開門"));
    }

    /** 一座艙的 7×7×7 方塊狀態：外殼由 {@code shell}（外殼格的序號、位置）決定，門板 25 格、Controller、interior 空氣。 */
    private static Map<BlockPos, BlockState> chamber(ChamberFrame frame, boolean open, BiFunction<Integer, BlockPos, BlockState> shell) {
        Map<BlockPos, BlockState> cells = new HashMap<>();
        BlockState door = QuantumBulkheadBlock.withOpen(ModBlocks.QUANTUM_BULKHEAD.getDefaultState(), open);
        int index = 0;
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
            BlockPos pos = ChamberGeometry.localToWorld(frame, x, y, z);
            if (x == 3 && y == 6 && z == 0) cells.put(pos, ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, frame.outwardFacing()));
            else if (z == 0 && x >= 1 && x <= 5 && y >= 1 && y <= 5) cells.put(pos, door);
            else if (ChamberGeometry.isShellCell(x, y, z)) cells.put(pos, shell.apply(index++, pos));
            else cells.put(pos, Blocks.AIR.getDefaultState());
        }
        assertEquals(192, index, "外殼 192 格");
        return cells;
    }

    private static ChamberBlockView view(Map<BlockPos, BlockState> cells) {
        return pos -> WorldChamberBlockView.cellOf(cells.getOrDefault(pos, Blocks.AIR.getDefaultState()));
    }
}
