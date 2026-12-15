package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.AdaptiveAlloyBlock;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGlowEmitter;
import dev.quantumchamber.chamber.ChamberGlowPattern;
import dev.quantumchamber.chamber.ChamberLiveTier;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.gametest.ChamberGameTestBuilder.AdvancedZone;
import dev.quantumchamber.registry.ModBlocks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ObserverBlock;
import net.minecraft.network.packet.s2c.play.ParticleS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.apache.logging.log4j.Level;

/**
 * M10 第一段（spec 3.2、第 4 節；plan P2）的 default run GameTest：V07 的 GameTest 部分（外裝甲轉換、夾層的 observer、已是合金的格、tier 7 回歸、缺格不升級），
 * 以及輝光依即時等級取外框範圍的接線。高階艙由 {@link ChamberGameTestBuilder#buildAdvanced} 蓋（錨點是 7×7×7 的錨點＋(0,1,0)，plan P-3）；外裝甲、夾層、門前通道的格與
 * 7×7×7 外殼的裝飾表都由 test 自己的手寫規則推得（{@link ChamberGameTestBuilder#advancedZone}、{@link M5GameTestSupport#alloyTarget}），不讀 production 的
 * {@code ChamberTierGeometry}、{@code ShellTargets}。每案一個 batch，前綴 {@code m10_}（不屬 normal、legacy、M5、M6、M7 的分流）。
 */
public final class M10ChamberGameTests implements FabricGameTest {
    private static final String ARMOR_INFO = "外裝甲轉成自適應合金";
    private static final String SHELL_INFO = "外殼轉成自適應合金";

    /**
     * V07：以基岩外裝甲蓋一座高階艙（NORTH），供電登記的那一次刷新：即時等級 ADVANCED；外裝甲 553 格全部是合金預設狀態（deco=0、facing=north），記一則 INFO「寫入 553 格」，
     * 再刷新不再寫；夾層與門前通道除了供電的紅石塊之外逐格不變；本體外殼照 M9 的裝飾表轉好。輝光的封包等於以 11×11×11 外框範圍（手算模板相對 x、z 2..12、y 0..10）取樣的位置。
     * 防的風險：外觀回歸（外裝甲沒轉、夾層被改、本體外殼轉換被影響、輝光仍在本體外側）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m10_advanced_bedrock_armor_converts", tickLimit = 100)
    public void m10_advanced_bedrock_armor_converts(TestContext context) {
        var frame = ChamberGameTestBuilder.buildAdvanced(context, false, Direction.NORTH, Blocks.BEDROCK.getDefaultState());
        var world = context.getWorld();
        var power = context.getAbsolutePos(ChamberGameTestBuilder.ADVANCED_POWER);
        context.waitAndRun(2, () -> {
            try (var capture = new LogCapture("quantumchamber")) {
                var armor = ChamberGameTestBuilder.advancedCells(frame, AdvancedZone.ARMOR);
                context.assertTrue(armor.size() == 553 && count(world, armor, Blocks.BEDROCK.getDefaultState()) == 553, "前提：外裝甲 553 格都是基岩");
                context.assertTrue(ChamberGameTestBuilder.advancedController(context).chamberUuid() == null, "前提：還沒登記");
                var outside = outsideBody(world, frame);
                context.setBlockState(ChamberGameTestBuilder.ADVANCED_POWER, Blocks.REDSTONE_BLOCK);
                var uuid = ChamberGameTestBuilder.advancedController(context).chamberUuid();
                context.assertTrue(uuid != null, "供電之後登記");
                context.assertEquals(ChamberLiveTier.of(uuid), ChamberTier.ADVANCED, "M10_LIVE_TIER：外裝甲完整的艙即時等級是 ADVANCED");
                context.assertTrue(count(world, armor, ModBlocks.ADAPTIVE_ALLOY.getDefaultState()) == 553,
                        "M10_ARMOR_NOT_CONVERTED：外裝甲 553 格都是合金預設狀態：" + mismatches(world, armor, ModBlocks.ADAPTIVE_ALLOY.getDefaultState()));
                outside.put(power, Blocks.REDSTONE_BLOCK.getDefaultState());
                var changed = changed(world, outside);
                context.assertTrue(changed.isEmpty(), "M10_INTERLAYER_TOUCHED：夾層與門前通道只多了供電的紅石塊：" + changed);
                var shell = M5GameTestSupport.shellMismatches(world, frame);
                context.assertTrue(shell.isEmpty(), "M10_BODY_SHELL：本體外殼照 M9 的裝飾表轉好：" + shell);
                var infos = infos(capture, ARMOR_INFO, uuid);
                context.assertTrue(infos.size() == 1 && infos.getFirst().contains("寫入 553 格"), "M10_ARMOR_INFO：轉換記一則 INFO（寫入 553 格）：" + infos);
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                context.assertTrue(infos(capture, ARMOR_INFO, uuid).size() == 1, "M10_ARMOR_INFO_REPEATED：已轉好的外裝甲再刷新不寫、不記");
                assertGlow(context, world, frame, box(context, new BlockPos(2, 0, 2), new BlockPos(12, 10, 12)), "高階艙");
            } finally {
                context.setBlockState(ChamberGameTestBuilder.ADVANCED_POWER, Blocks.AIR);
            }
            context.complete();
        });
    }

    /**
     * V07（spec 4.1「不通知鄰格」）：夾層裡兩個 observer 緊貼外裝甲、面向它（側面 local (−1,3,3) 看 (−2,3,3)、頂面 local (3,7,3) 看 (3,8,3)）。observer 靜止之後供電，登記的
     * 那一次刷新把兩格基岩轉成合金；轉換之後同一個 tick 與之後 4 個 tick，兩個 observer 都沒有排程的 tick、沒有輸出（{@code POWERED}）。防的風險：夾層的紅石被外裝甲轉換觸發
     * （吞物、誤觸發）。observer 只對形狀更新反應，所以這個案例只涵蓋「少了 {@code FORCE_STATE}」；只發 neighborUpdate 的寫法（BUD 類）不在涵蓋範圍內。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m10_armor_conversion_does_not_pulse_interlayer_observer", tickLimit = 200)
    public void m10_armor_conversion_does_not_pulse_interlayer_observer(TestContext context) {
        var frame = ChamberGameTestBuilder.buildAdvanced(context, false, Direction.NORTH, Blocks.BEDROCK.getDefaultState());
        var world = context.getWorld();
        var right = frame.outwardFacing().rotateYCounterclockwise();
        var side = ChamberGameTestBuilder.advancedPos(frame, -1, 3, 3);
        var top = ChamberGameTestBuilder.advancedPos(frame, 3, 7, 3);
        var watched = List.of(ChamberGameTestBuilder.advancedPos(frame, -2, 3, 3), ChamberGameTestBuilder.advancedPos(frame, 3, 8, 3));
        var observers = List.of(side, top);
        Runnable cleanup = () -> context.setBlockState(ChamberGameTestBuilder.ADVANCED_POWER, Blocks.AIR);
        context.waitAndRun(2, () -> {
            world.setBlockState(side, Blocks.OBSERVER.getDefaultState().with(ObserverBlock.FACING, right.getOpposite()));
            world.setBlockState(top, Blocks.OBSERVER.getDefaultState().with(ObserverBlock.FACING, Direction.UP));
            int placed = Math.toIntExact(context.getTick());
            M5GameTestSupport.whenTicks(context, placed + 1, 60, () -> quiet(world, observers).isEmpty(), settled -> {
                var pulses = new ArrayList<String>();
                try {
                    context.assertTrue(count(world, watched, Blocks.BEDROCK.getDefaultState()) == 2, "前提：observer 看著的兩格外裝甲是基岩");
                    context.setBlockState(ChamberGameTestBuilder.ADVANCED_POWER, Blocks.REDSTONE_BLOCK);
                    var uuid = ChamberGameTestBuilder.advancedController(context).chamberUuid();
                    context.assertTrue(uuid != null && ChamberLiveTier.of(uuid) == ChamberTier.ADVANCED, "供電之後登記、即時等級 ADVANCED");
                    context.assertTrue(count(world, watched, ModBlocks.ADAPTIVE_ALLOY.getDefaultState()) == 2,
                            "前提：這一次刷新把 observer 看著的兩格轉成合金：" + mismatches(world, watched, ModBlocks.ADAPTIVE_ALLOY.getDefaultState()));
                    for (var pulse : quiet(world, observers)) pulses.add("轉換當下 " + pulse);
                } catch (RuntimeException | Error failure) { cleanup.run(); throw failure; }
                observe(context, world, observers, settled + 1, 1, pulses, cleanup, () -> {
                    try {
                        context.assertEquals(pulses, List.of(), "M10_ARMOR_PULSED_OBSERVER：外裝甲轉換不得讓夾層裡貼著它的 observer 觸發");
                    } finally { cleanup.run(); }
                    context.complete();
                });
            }, () -> "M10_P2_PRECONDITION：observer 靜止：" + quiet(world, observers), null);
        });
    }

    /**
     * V07（spec 4.1、[D-5]）：外裝甲裡已是合金的格不改，不論狀態：三格先放非預設狀態的合金（側面 deco=2／facing=east、角 deco=0／facing=south、底面 deco=9／facing=north），
     * 其餘 550 格是基岩。供電之後那三格的狀態逐值不變，其餘 550 格是合金預設狀態，INFO 記「寫入 550 格」。防的風險：外觀回歸（玩家放的合金被改寫）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m10_alloy_armor_cells_keep_state", tickLimit = 100)
    public void m10_alloy_armor_cells_keep_state(TestContext context) {
        var frame = ChamberGameTestBuilder.buildAdvanced(context, false, Direction.NORTH, Blocks.BEDROCK.getDefaultState());
        var world = context.getWorld();
        var alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        var kept = Map.of(
                ChamberGameTestBuilder.advancedPos(frame, -2, 3, 3), alloy.with(AdaptiveAlloyBlock.DECO, 2).with(AdaptiveAlloyBlock.FACING, Direction.EAST),
                ChamberGameTestBuilder.advancedPos(frame, 8, 8, 8), alloy.with(AdaptiveAlloyBlock.FACING, Direction.SOUTH),
                ChamberGameTestBuilder.advancedPos(frame, 3, -2, 3), alloy.with(AdaptiveAlloyBlock.DECO, 9));
        context.waitAndRun(2, () -> {
            try (var capture = new LogCapture("quantumchamber")) {
                kept.forEach((pos, state) -> world.setBlockState(pos, state));
                var armor = ChamberGameTestBuilder.advancedCells(frame, AdvancedZone.ARMOR);
                var rest = armor.stream().filter(pos -> !kept.containsKey(pos)).toList();
                context.assertTrue(kept.keySet().stream().allMatch(armor::contains) && rest.size() == 550 && count(world, rest, Blocks.BEDROCK.getDefaultState()) == 550,
                        "前提：三格是非預設狀態的合金、其餘 550 格是基岩");
                context.setBlockState(ChamberGameTestBuilder.ADVANCED_POWER, Blocks.REDSTONE_BLOCK);
                var uuid = ChamberGameTestBuilder.advancedController(context).chamberUuid();
                context.assertTrue(uuid != null && ChamberLiveTier.of(uuid) == ChamberTier.ADVANCED, "供電之後登記、即時等級 ADVANCED（合金也算外裝甲格）");
                var touched = new ArrayList<String>();
                kept.forEach((pos, state) -> { if (!world.getBlockState(pos).equals(state)) touched.add(pos.toShortString() + "=" + world.getBlockState(pos)); });
                context.assertTrue(touched.isEmpty(), "M10_ALLOY_ARMOR_CHANGED：已是合金的外裝甲格不改：" + touched);
                context.assertTrue(count(world, rest, alloy) == 550, "M10_ARMOR_NOT_CONVERTED：其餘 550 格是合金預設狀態：" + mismatches(world, rest, alloy));
                var infos = infos(capture, ARMOR_INFO, uuid);
                context.assertTrue(infos.size() == 1 && infos.getFirst().contains("寫入 550 格"), "M10_ARMOR_INFO：只寫基岩的 550 格：" + infos);
            } finally {
                context.setBlockState(ChamberGameTestBuilder.ADVANCED_POWER, Blocks.AIR);
            }
            context.complete();
        });
    }

    /**
     * V07、V16（tier 7 回歸）：以基岩蓋的 7×7×7 艙（7×7×7 的 builder 與錨點，沒有外裝甲）供電登記：即時等級 STANDARD；本體外殼照 M9 轉好（192 格逐格等於裝飾表、INFO
     * 「寫入 192 格」一則）；沒有外裝甲轉換的 INFO；放在外裝甲位置的一格基岩（local (−2,3,3)）不轉。輝光的封包等於以本體 7×7×7（手算模板相對 x、z 4..10、y 1..7）取樣的位置。
     * 防的風險：外觀回歸（7×7×7 艙的外殼轉換或輝光改變、零散的基岩被當成外裝甲轉掉）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m10_standard_chamber_conversion_unchanged", tickLimit = 100)
    public void m10_standard_chamber_conversion_unchanged(TestContext context) {
        var frame = ChamberGameTestBuilder.buildWithShell(context, false, Direction.NORTH, Blocks.BEDROCK.getDefaultState());
        var world = context.getWorld();
        var stray = ChamberGameTestBuilder.advancedPos(frame, -2, 3, 3);
        context.waitAndRun(2, () -> {
            try (var capture = new LogCapture("quantumchamber")) {
                world.setBlockState(stray, Blocks.BEDROCK.getDefaultState());
                context.assertTrue(M5GameTestSupport.bedrockShellCells(world, frame) == M5GameTestSupport.SHELL_CELLS, "前提：192 格外殼都是基岩");
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                var uuid = ChamberGameTestBuilder.controller(context).chamberUuid();
                context.assertTrue(uuid != null, "供電之後登記");
                context.assertEquals(ChamberLiveTier.of(uuid), ChamberTier.STANDARD, "M10_LIVE_TIER：沒有外裝甲的艙即時等級是 STANDARD");
                var shell = M5GameTestSupport.shellMismatches(world, frame);
                context.assertTrue(shell.isEmpty(), "M10_STANDARD_SHELL：外殼 192 格逐格等於裝飾表：" + shell);
                var shellInfos = infos(capture, SHELL_INFO, uuid);
                context.assertTrue(shellInfos.size() == 1 && shellInfos.getFirst().contains("寫入 192 格"), "M10_STANDARD_SHELL_INFO：外殼轉換記一則 INFO（寫入 192 格）：" + shellInfos);
                context.assertTrue(infos(capture, ARMOR_INFO, uuid).isEmpty(), "M10_STANDARD_ARMOR_INFO：7×7×7 艙沒有外裝甲轉換");
                context.assertTrue(world.getBlockState(stray).isOf(Blocks.BEDROCK), "M10_STRAY_BEDROCK_CONVERTED：外裝甲位置的零散基岩不轉：" + world.getBlockState(stray));
                assertGlow(context, world, frame, box(context, new BlockPos(4, 1, 4), new BlockPos(10, 7, 10)), "7×7×7 艙");
            } finally {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
            }
            context.complete();
        });
    }

    /**
     * V07（spec 3.1、3.2）：高階艙的外裝甲缺一格（角 local (−2,−2,−2) 挖成空氣）時，供電登記之後即時等級是 STANDARD，其餘 552 格基岩都不轉，也沒有外裝甲轉換的 INFO；
     * 本體外殼照 M9 轉好；輝光的封包等於以本體 7×7×7（手算模板相對 x、z 4..10、y 2..8）取樣的位置。防的風險：誤判結構、外觀錯（不完整的外裝甲被當成高階艙）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m10_missing_armor_cell_stays_standard", tickLimit = 100)
    public void m10_missing_armor_cell_stays_standard(TestContext context) {
        var frame = ChamberGameTestBuilder.buildAdvanced(context, false, Direction.NORTH, Blocks.BEDROCK.getDefaultState());
        var world = context.getWorld();
        var hole = ChamberGameTestBuilder.advancedPos(frame, -2, -2, -2);
        context.waitAndRun(2, () -> {
            try (var capture = new LogCapture("quantumchamber")) {
                world.setBlockState(hole, Blocks.AIR.getDefaultState());
                var rest = ChamberGameTestBuilder.advancedCells(frame, AdvancedZone.ARMOR).stream().filter(pos -> !pos.equals(hole)).toList();
                context.assertTrue(rest.size() == 552 && count(world, rest, Blocks.BEDROCK.getDefaultState()) == 552 && world.getBlockState(hole).isAir(),
                        "前提：外裝甲缺一角、其餘 552 格是基岩");
                context.setBlockState(ChamberGameTestBuilder.ADVANCED_POWER, Blocks.REDSTONE_BLOCK);
                var uuid = ChamberGameTestBuilder.advancedController(context).chamberUuid();
                context.assertTrue(uuid != null, "供電之後登記（本體有效）");
                context.assertEquals(ChamberLiveTier.of(uuid), ChamberTier.STANDARD, "M10_LIVE_TIER：外裝甲缺一格時即時等級是 STANDARD");
                context.assertTrue(count(world, rest, Blocks.BEDROCK.getDefaultState()) == 552 && world.getBlockState(hole).isAir(),
                        "M10_INCOMPLETE_ARMOR_CONVERTED：外裝甲不完整時基岩不轉、缺格不補：" + mismatches(world, rest, Blocks.BEDROCK.getDefaultState()));
                context.assertTrue(infos(capture, ARMOR_INFO, uuid).isEmpty(), "M10_INCOMPLETE_ARMOR_INFO：沒有外裝甲轉換");
                var shell = M5GameTestSupport.shellMismatches(world, frame);
                context.assertTrue(shell.isEmpty(), "M10_BODY_SHELL：本體外殼照 M9 的裝飾表轉好：" + shell);
                assertGlow(context, world, frame, box(context, new BlockPos(4, 2, 4), new BlockPos(10, 8, 10)), "外裝甲缺格");
            } finally {
                context.setBlockState(ChamberGameTestBuilder.ADVANCED_POWER, Blocks.AIR);
            }
            context.complete();
        });
    }

    // ---------------------------------------------------------------- 共用

    /**
     * 輝光的接線：艙外、32 格內一名連線玩家，丟掉加入時的封包之後直接呼叫一次 {@link ChamberGlowEmitter#emit}，同一個 tick 讀出的輝光封包（{@code DUST_COLOR_TRANSITION}
     * 或 {@code END_ROD}、count=0）依序等於以 {@code expected}（test 手算的方塊範圍）在這個 tick 取樣的位置。樣本本身的形狀由 JUnit {@code ChamberGlowPatternTest} 驗。
     */
    private static void assertGlow(TestContext context, ServerWorld world, ChamberFrame frame, BlockBox expected, String label) {
        try (var observer = new ConnectedGameTestPlayer(world)) {
            var near = context.getAbsolutePos(new BlockPos(1, 1, 1));
            observer.player().refreshPositionAndAngles(near.getX() + 0.5, near.getY(), near.getZ() + 0.5, 0, 0);
            observer.drainOutbound(ParticleS2CPacket.class);
            ChamberGlowEmitter.emit(world, frame.controllerPos());
            var glow = observer.drainOutbound(ParticleS2CPacket.class).stream().filter(packet -> packet.getCount() == 0
                    && (packet.getParameters().getType() == ParticleTypes.DUST_COLOR_TRANSITION || packet.getParameters().getType() == ParticleTypes.END_ROD)).toList();
            var samples = ChamberGlowPattern.sample(expected, world.getTime());
            var actual = glow.stream().map(packet -> packet.getX() + "," + packet.getY() + "," + packet.getZ()).toList();
            var wanted = samples.stream().map(sample -> sample.x() + "," + sample.y() + "," + sample.z()).toList();
            context.assertTrue(!glow.isEmpty() && actual.equals(wanted), "M10_GLOW_BOUNDS（" + label + "）：輝光封包等於以 " + expected + " 取樣的位置：實際 " + actual + "，預期 " + wanted);
        }
    }

    /** 模板相對的兩個角（含）圍成的世界方塊範圍。 */
    private static BlockBox box(TestContext context, BlockPos first, BlockPos second) {
        return BlockBox.create(context.getAbsolutePos(first), context.getAbsolutePos(second));
    }

    /** 夾層與門前通道每一格目前的狀態（世界座標→狀態）。 */
    private static Map<BlockPos, BlockState> outsideBody(ServerWorld world, ChamberFrame frame) {
        var states = new HashMap<BlockPos, BlockState>();
        for (var zone : List.of(AdvancedZone.INTERLAYER, AdvancedZone.PASSAGE))
            for (var pos : ChamberGameTestBuilder.advancedCells(frame, zone)) states.put(pos, world.getBlockState(pos));
        return states;
    }

    /** {@code expected} 裡和世界目前狀態不同的格（最多列 8 格，最後一項是總數）。 */
    private static List<String> changed(ServerWorld world, Map<BlockPos, BlockState> expected) {
        var result = new ArrayList<String>();
        int count = 0;
        for (var entry : expected.entrySet()) {
            var actual = world.getBlockState(entry.getKey());
            if (actual.equals(entry.getValue())) continue;
            if (++count <= 8) result.add(entry.getKey().toShortString() + "=" + actual);
        }
        if (count > 0) result.add("共 " + count + " 格");
        return result;
    }

    /** {@code cells} 中狀態恰為 {@code state} 的格數。 */
    private static int count(ServerWorld world, List<BlockPos> cells, BlockState state) {
        return (int) cells.stream().filter(pos -> world.getBlockState(pos).equals(state)).count();
    }

    /** {@code cells} 中狀態不是 {@code state} 的格（最多列 8 格，最後一項是總數）。 */
    private static List<String> mismatches(ServerWorld world, List<BlockPos> cells, BlockState state) {
        var expected = new HashMap<BlockPos, BlockState>();
        for (var pos : cells) expected.put(pos, state);
        return changed(world, expected);
    }

    /** observer 有排程的 tick 或有輸出時列出（都靜止時是空的）。 */
    private static List<String> quiet(ServerWorld world, List<BlockPos> observers) {
        var busy = new ArrayList<String>();
        for (var observer : observers) {
            var state = world.getBlockState(observer);
            if (!state.isOf(Blocks.OBSERVER) || state.get(ObserverBlock.POWERED) || world.getBlockTickScheduler().isQueued(observer, Blocks.OBSERVER))
                busy.add(observer.toShortString() + "：" + state);
        }
        return busy;
    }

    /** 轉換之後第 {@code step} 個 tick（{@code start + step − 1}，step 1～4）讀 observer；每個 tick 只排一個 callback。 */
    private static void observe(TestContext context, ServerWorld world, List<BlockPos> observers, int start, int step, List<String> pulses, Runnable cleanup, Runnable done) {
        context.runAtTick(start + step - 1, () -> {
            try {
                for (var pulse : quiet(world, observers)) pulses.add("轉換之後第 " + step + " tick " + pulse);
            } catch (RuntimeException | Error failure) { cleanup.run(); throw failure; }
            if (step < 4) observe(context, world, observers, start, step + 1, pulses, cleanup, done);
            else done.run();
        });
    }

    /** 這座艙的某一種轉換 INFO（{@code kind} 是訊息裡的片語）。 */
    private static List<String> infos(LogCapture capture, String kind, UUID chamber) {
        return capture.matching(Level.INFO, kind, chamber.toString()).stream().map(LogCapture.Entry::message).toList();
    }
}
