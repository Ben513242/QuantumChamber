package dev.quantumchamber.chamber;

import static dev.quantumchamber.chamber.AdvancedChamberLayout.cells;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.world;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.registry.ModBlocks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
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
 * M10 V02（spec 3.1、10.1）：外裝甲判定。四個朝向下，外裝甲 553 格全是基岩或合金（任何狀態、可混）就成立；缺任一格（逐格窮舉）或其中一格是石頭就不成立；
 * 夾層與門前通道放任何方塊都不影響結果，也不被讀；「外裝甲裡有沒有基岩」只看外裝甲。防的風險：誤判結構。方塊狀態是真的（比照
 * {@code M9StructureJudgmentTest} 的 Bootstrap），外裝甲位置由 {@link AdvancedChamberLayout} 的手寫規則產生。
 */
class ArmorJudgmentTest {
    /** 外裝甲的代表格（local）：角、邊、面中央、正面裝甲框（外圈與緊貼門前通道的內圈）。 */
    private static final List<Local> REPRESENTATIVES = List.of(
            new Local("前下左角", -2, -2, -2), new Local("後上右角", 8, 8, 8),
            new Local("後方直邊", 8, 3, 8), new Local("底面後邊", 3, -2, 8), new Local("頂面左邊", -2, 8, 3),
            new Local("背面中央", 3, 3, 8), new Local("左面中央", -2, 3, 3), new Local("右面中央", 8, 3, 3),
            new Local("底面中央", 3, -2, 3), new Local("頂面中央", 3, 8, 3),
            new Local("正面裝甲框左緣", -2, 3, -2), new Local("正面裝甲框頂緣", 3, 8, -2),
            new Local("正面裝甲框內圈右側", 7, 3, -2), new Local("正面裝甲框內圈底側", 3, -1, -2), new Local("正面裝甲框內圈角", -1, -1, -2));

    @BeforeAll
    static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        ModBlocks.register();
    }

    @Test
    void completeArmorOfBedrockOrAnyAlloyIsFormedInEveryOrientation() {
        BlockState bedrock = Blocks.BEDROCK.getDefaultState();
        BlockState alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        BlockState decorated = alloy.with(AdaptiveAlloyBlock.DECO, 6).with(AdaptiveAlloyBlock.FACING, Direction.EAST);
        List<Executable> checks = new ArrayList<>();
        for (ChamberFrame frame : frames()) {
            Map<BlockPos, Integer> order = new HashMap<>();
            for (BlockPos pos : cells(frame, AdvancedChamberLayout::armor)) order.put(pos, order.size());
            List<Fill> fills = List.of(
                    new Fill("全合金", pos -> alloy, false),
                    new Fill("全裝飾合金", pos -> decorated, false),
                    new Fill("全基岩", pos -> bedrock, true),
                    new Fill("基岩、合金、裝飾合金輪流", pos -> switch (order.get(pos) % 3) { case 0 -> bedrock; case 1 -> alloy; default -> decorated; }, true));
            for (Fill fill : fills) {
                ArmorJudgment result = ArmorJudgment.judge(states(armorFilled(frame, fill.state())), frame);
                checks.add(() -> assertEquals(new ArmorJudgment(true, fill.hasBedrock()), result, frame + " " + fill.name()));
            }
        }
        assertAll(checks);
    }

    @Test
    void anySingleMissingArmorCellFailsTheJudgment() {
        BlockState alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        BlockState air = Blocks.AIR.getDefaultState();
        List<Executable> checks = new ArrayList<>();
        for (ChamberFrame frame : frames()) {
            Map<BlockPos, BlockState> base = armorFilled(frame, pos -> alloy);
            List<BlockPos> stillComplete = new ArrayList<>();
            int tried = 0;
            for (BlockPos missing : base.keySet()) {
                tried++;
                ArmorJudgment result = ArmorJudgment.judge(pos -> pos.equals(missing) ? air : base.getOrDefault(pos, air), frame);
                if (result.complete()) stillComplete.add(missing);
            }
            int triedCount = tried;
            checks.add(() -> assertEquals(553, triedCount, frame + " 逐格窮舉的格數"));
            checks.add(() -> assertEquals(List.of(), stillComplete, frame + " 缺了仍判成立的外裝甲格"));
        }
        assertAll(checks);
    }

    @Test
    void stoneAtCornerEdgeFaceCenterOrFrontArmorFrameFailsTheJudgment() {
        BlockState alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        BlockState stone = Blocks.STONE.getDefaultState();
        List<Executable> checks = new ArrayList<>();
        for (ChamberFrame frame : frames()) {
            for (Local local : REPRESENTATIVES) {
                BlockPos pos = world(frame, local.x(), local.y(), local.z());
                Map<BlockPos, BlockState> cells = armorFilled(frame, p -> alloy);
                // 放入石頭之前先算好：lambda 在 assertAll 才執行，那時 pos 已被 put，containsKey 必然為真。
                boolean isArmor = AdvancedChamberLayout.armor(local.x(), local.y(), local.z()) && cells.containsKey(pos);
                checks.add(() -> assertTrue(isArmor, frame + " " + local.name() + " 應是外裝甲（手寫規則）"));
                cells.put(pos, stone);
                ArmorJudgment result = ArmorJudgment.judge(states(cells), frame);
                checks.add(() -> assertEquals(new ArmorJudgment(false, false), result, frame + " " + local.name() + " 是石頭"));
                // 本艙自己的方塊（門板）不是外殼格，放在外裝甲位置也不成立。
                cells.put(pos, ModBlocks.QUANTUM_BULKHEAD.getDefaultState());
                ArmorJudgment bulkhead = ArmorJudgment.judge(states(cells), frame);
                checks.add(() -> assertEquals(new ArmorJudgment(false, false), bulkhead, frame + " " + local.name() + " 是門板"));
            }
        }
        assertAll(checks);
    }

    @Test
    void interlayerAndFrontPassageContentsNeverAffectOrGetRead() {
        BlockState alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        List<BlockState> fillers = List.of(Blocks.AIR.getDefaultState(), Blocks.STONE.getDefaultState(), Blocks.REDSTONE_WIRE.getDefaultState(),
                Blocks.LEVER.getDefaultState(), Blocks.CHEST.getDefaultState(), Blocks.BEDROCK.getDefaultState(), alloy);
        List<Executable> checks = new ArrayList<>();
        for (ChamberFrame frame : frames()) {
            Set<BlockPos> armor = cells(frame, AdvancedChamberLayout::armor);
            Set<BlockPos> others = new HashSet<>(cells(frame, AdvancedChamberLayout::interlayer));
            others.addAll(cells(frame, AdvancedChamberLayout::passage));
            BlockPos corner = world(frame, 8, 8, 8);
            for (BlockState filler : fillers) {
                Map<BlockPos, BlockState> complete = armorFilled(frame, pos -> alloy);
                for (BlockPos pos : others) complete.put(pos, filler);
                Set<BlockPos> reads = new HashSet<>();
                ArmorJudgment formed = ArmorJudgment.judge(pos -> {
                    reads.add(pos.toImmutable());
                    return complete.getOrDefault(pos, Blocks.AIR.getDefaultState());
                }, frame);
                Map<BlockPos, BlockState> missingCorner = new HashMap<>(complete);
                missingCorner.put(corner, Blocks.AIR.getDefaultState());
                ArmorJudgment broken = ArmorJudgment.judge(states(missingCorner), frame);
                checks.add(() -> assertEquals(new ArmorJudgment(true, false), formed, frame + " 夾層與門前通道放 " + filler));
                checks.add(() -> assertEquals(new ArmorJudgment(false, false), broken, frame + " 缺後上右角、夾層與門前通道放 " + filler));
                checks.add(() -> assertEquals(armor, reads, frame + " 只讀外裝甲 553 格（夾層與門前通道放 " + filler + "）"));
            }
        }
        assertAll(checks);
    }

    @Test
    void bedrockInAnyArmorCellIsReported() {
        BlockState alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        BlockState bedrock = Blocks.BEDROCK.getDefaultState();
        BlockState air = Blocks.AIR.getDefaultState();
        List<Executable> checks = new ArrayList<>();
        for (ChamberFrame frame : frames()) {
            Map<BlockPos, BlockState> base = armorFilled(frame, pos -> alloy);
            checks.add(() -> assertEquals(new ArmorJudgment(true, false), ArmorJudgment.judge(states(base), frame), frame + " 全合金"));
            List<BlockPos> unreported = new ArrayList<>();
            for (BlockPos rock : base.keySet()) {
                ArmorJudgment result = ArmorJudgment.judge(pos -> pos.equals(rock) ? bedrock : base.getOrDefault(pos, air), frame);
                if (!result.equals(new ArmorJudgment(true, true))) unreported.add(rock);
            }
            checks.add(() -> assertEquals(List.of(), unreported, frame + " 該格換成基岩卻沒有回報（或不再成立）的外裝甲格"));
            // 不成立時照樣回報基岩：前下左角是基岩、後上右角缺。
            Map<BlockPos, BlockState> brokenWithBedrock = new HashMap<>(base);
            brokenWithBedrock.put(world(frame, -2, -2, -2), bedrock);
            brokenWithBedrock.put(world(frame, 8, 8, 8), air);
            checks.add(() -> assertEquals(new ArmorJudgment(false, true), ArmorJudgment.judge(states(brokenWithBedrock), frame), frame + " 不成立但有基岩"));
            // 反向：缺格在前下左角、基岩在後上右角。不論讀取順序，兩個欄位都要正確（遇到缺格就提早結束的實作會漏報基岩）。
            Map<BlockPos, BlockState> bedrockAfterGap = new HashMap<>(base);
            bedrockAfterGap.put(world(frame, -2, -2, -2), air);
            bedrockAfterGap.put(world(frame, 8, 8, 8), bedrock);
            checks.add(() -> assertEquals(new ArmorJudgment(false, true), ArmorJudgment.judge(states(bedrockAfterGap), frame), frame + " 缺格在前、基岩在後"));
        }
        assertAll(checks);
    }

    private static List<ChamberFrame> frames() {
        List<ChamberFrame> frames = new ArrayList<>();
        for (Direction facing : Direction.Type.HORIZONTAL) frames.add(new ChamberFrame(new BlockPos(40, 80, -20), facing));
        return frames;
    }

    /** 外裝甲 553 格依 {@code armorState} 填入（手寫位置），其他格不放（讀到是空氣）。 */
    private static Map<BlockPos, BlockState> armorFilled(ChamberFrame frame, Function<BlockPos, BlockState> armorState) {
        Map<BlockPos, BlockState> cells = new HashMap<>();
        for (BlockPos pos : cells(frame, AdvancedChamberLayout::armor)) cells.put(pos, armorState.apply(pos));
        assertEquals(553, cells.size(), "外裝甲 553 格（手寫規則）");
        return cells;
    }

    private static Function<BlockPos, BlockState> states(Map<BlockPos, BlockState> cells) {
        return pos -> cells.getOrDefault(pos, Blocks.AIR.getDefaultState());
    }

    private record Local(String name, int x, int y, int z) {
    }

    private record Fill(String name, Function<BlockPos, BlockState> state, boolean hasBedrock) {
    }
}
