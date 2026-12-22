package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.AdaptiveAlloyBlock;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGlowEmitter;
import dev.quantumchamber.chamber.ChamberGlowPattern;
import dev.quantumchamber.chamber.ChamberPowerState;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRecord;
import dev.quantumchamber.chamber.ChamberRegistrationResult;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.gametest.ChamberGameTestBuilder.AdvancedZone;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.registry.ModItems;
import dev.quantumchamber.universe.DimensionRole;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeverBlock;
import net.minecraft.block.ObserverBlock;
import net.minecraft.block.RedstoneWireBlock;
import net.minecraft.block.RepeaterBlock;
import net.minecraft.block.enums.BlockFace;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.ParticleS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameMode;
import org.apache.logging.log4j.Level;

/**
 * M10 的 default run GameTest。
 * <ul>
 * <li>第一段（spec 3.2、第 4 節；plan P2）：V07 的 GameTest 部分（外裝甲轉換、夾層的 observer、已是合金的格、tier 7 回歸、缺格不升級），以及輝光依等級取外框範圍的接線。
 *     P3 起等級是登記紀錄的 {@code tier}（P2 的即時等級已移除），斷言改讀登記。</li>
 * <li>第二段 P3（spec 3.3、第 5 節）：V04 的 GameTest 部分（升級、降級、保護跟著更新）、V06（原艙保護、夾層照常、夾層拉桿斷電），以及 P2 審查 M-3（外殼轉換的條件不成立時，
 *     判成 11 也不轉外裝甲）。保護一律以 {@code ChamberProtectionService.mayMutate} 或「未授權的 {@code setBlockState} 回 false」斷言，不用爆炸、活塞（spec 10.1）。</li>
 * <li>第三段 P3a（天然基岩層裁示）：落在主世界最底下 5 層的 7×7×7 地板與高階艙外裝甲底面維持基岩，其餘照常轉成合金。</li>
 * </ul>
 * 高階艙由 {@link ChamberGameTestBuilder#buildAdvanced} 蓋（錨點是 7×7×7 的錨點＋(0,2,0)，plan P-3；P3a 由＋(0,1,0) 上移一格，外框底面離開主世界最底下 5 層），
 * 整座 11×11×11 都在模板內，每案只有一座艙（兩座艙的情境——鄰艙、
 * 重疊——在 JUnit 的 registry 層驗，plan P3 Step 0 的決定）；NORTH 以外的朝向一律用依 frame 算的 helper（{@link ChamberGameTestBuilder#advancedPower}、
 * {@link ChamberGameTestBuilder#advancedController(TestContext, ChamberFrame)}，P2 審查 M-5）。外裝甲、夾層、門前通道的格與 7×7×7 外殼的裝飾表都由 test 自己的手寫規則推得
 * （{@link ChamberGameTestBuilder#advancedZone}、{@link M5GameTestSupport#alloyTarget}），不讀 production 的 {@code ChamberTierGeometry}、{@code ShellTargets}。每案一個 batch，
 * 前綴 {@code m10_}（不屬 normal、legacy、M5、M6、M7 的分流）。每案結束前一定斷電（finally），艙回到 OFF、保護解除，batch 之間清模板時外裝甲與 Controller 才清得掉
 * （Controller 被清掉時 registry 紀錄跟著移除）。
 */
public final class M10ChamberGameTests implements FabricGameTest {
    private static final String ARMOR_INFO = "外裝甲轉成自適應合金";
    private static final String SHELL_INFO = "外殼轉成自適應合金";

    /**
     * V07：以基岩外裝甲蓋一座高階艙（NORTH），供電登記的那一次刷新：登記成 ADVANCED；外裝甲 553 格全部是合金預設狀態（deco=0、facing=north），記一則 INFO「寫入 553 格」，
     * 再刷新不再寫；夾層與門前通道除了供電的紅石塊之外逐格不變；本體外殼照 M9 的裝飾表轉好。輝光的封包等於以 11×11×11 外框範圍（手算模板相對 x、z 2..12、y 1..11）取樣的位置。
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
                context.assertEquals(tier(world, uuid), ChamberTier.ADVANCED, "M10_TIER：外裝甲完整的艙登記成 ADVANCED");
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
                assertGlow(context, world, frame, box(context, new BlockPos(2, 1, 2), new BlockPos(12, 11, 12)), "高階艙");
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
                    context.assertTrue(uuid != null && tier(world, uuid) == ChamberTier.ADVANCED, "供電之後登記成 ADVANCED");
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
                context.assertTrue(uuid != null && tier(world, uuid) == ChamberTier.ADVANCED, "供電之後登記成 ADVANCED（合金也算外裝甲格）");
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
     * V07、V16（tier 7 回歸）：以基岩蓋的 7×7×7 艙（7×7×7 的 builder 與錨點，沒有外裝甲）供電登記：登記成 STANDARD；本體外殼照 M9 轉好（192 格逐格等於裝飾表、INFO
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
                context.assertEquals(tier(world, uuid), ChamberTier.STANDARD, "M10_TIER：沒有外裝甲的艙登記成 STANDARD");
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
     * V07（spec 3.1、3.2）：高階艙的外裝甲缺一格（角 local (−2,−2,−2) 挖成空氣）時，供電登記之後登記成 STANDARD，其餘 552 格基岩都不轉，也沒有外裝甲轉換的 INFO；
     * 本體外殼照 M9 轉好；輝光的封包等於以本體 7×7×7（手算模板相對 x、z 4..10、y 3..9）取樣的位置。防的風險：誤判結構、外觀錯（不完整的外裝甲被當成高階艙）。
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
                context.assertEquals(tier(world, uuid), ChamberTier.STANDARD, "M10_TIER：外裝甲缺一格時登記成 STANDARD");
                context.assertTrue(count(world, rest, Blocks.BEDROCK.getDefaultState()) == 552 && world.getBlockState(hole).isAir(),
                        "M10_INCOMPLETE_ARMOR_CONVERTED：外裝甲不完整時基岩不轉、缺格不補：" + mismatches(world, rest, Blocks.BEDROCK.getDefaultState()));
                context.assertTrue(infos(capture, ARMOR_INFO, uuid).isEmpty(), "M10_INCOMPLETE_ARMOR_INFO：沒有外裝甲轉換");
                var shell = M5GameTestSupport.shellMismatches(world, frame);
                context.assertTrue(shell.isEmpty(), "M10_BODY_SHELL：本體外殼照 M9 的裝飾表轉好：" + shell);
                assertGlow(context, world, frame, box(context, new BlockPos(4, 3, 4), new BlockPos(10, 9, 10)), "外裝甲缺格");
            } finally {
                context.setBlockState(ChamberGameTestBuilder.ADVANCED_POWER, Blocks.AIR);
            }
            context.complete();
        });
    }

    // ---------------------------------------------------------------- 第二段 P3：登記等級與原艙保護（spec 3.3、第 5 節）

    /**
     * V04（GameTest 部分；spec 3.3、5.4）：WEST 朝向的高階艙（外裝甲是合金），依序：
     * <ol>
     * <li>外裝甲缺一格（側面 local (8,3,3)）時供電：第一次登記是 STANDARD，外裝甲 553 個位置的 {@code mayMutate} 都為真（tier 7 不擁有外裝甲）；</li>
     * <li>通電中把缺格補回（未授權的 {@code setBlockState} 成功）、再刷新：仍是 STANDARD（POWERED 期間不判定）；</li>
     * <li>斷電到 OFF 再通電：升成 ADVANCED；外裝甲 553 格的 {@code mayMutate} 全為否，未授權的 {@code setBlockState}（正面裝甲框 local (−1,3,−2)）回 false、方塊不變；
     *     夾層與門前通道 435 格仍放行；</li>
     * <li>斷電到 OFF（已協調）時外裝甲放行，拆掉頂面一格（local (3,8,3)）；再通電：降成 STANDARD；外裝甲在 POWERED 時全部放行，未授權的 {@code setBlockState} 成功。</li>
     * </ol>
     * 防的風險：等級錯、保護殘留（降級之後外裝甲仍改不動）、保護沒跟上（升級之後外裝甲仍改得動）。索引沒有以 11 的外框範圍加入時，只有落在本體 chunk 以外的外裝甲格會漏掉保護；
     * 這一案的擺放不一定涵蓋到那種格，確定性的斷言在 JUnit {@code M10ChamberTierJudgmentTest}（規格席 I-1、M-2）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m10_tier_follows_power_cycles", tickLimit = 100)
    public void m10_tier_follows_power_cycles(TestContext context) {
        var frame = ChamberGameTestBuilder.buildAdvanced(context, false, Direction.WEST, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
        var world = context.getWorld();
        var alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        var armor = ChamberGameTestBuilder.advancedCells(frame, AdvancedZone.ARMOR);
        var outside = interlayerAndPassage(frame);
        var side = ChamberGameTestBuilder.advancedPos(frame, 8, 3, 3);
        var frontFrame = ChamberGameTestBuilder.advancedPos(frame, -1, 3, -2);
        var top = ChamberGameTestBuilder.advancedPos(frame, 3, 8, 3);
        context.waitAndRun(2, () -> {
            try {
                context.assertTrue(armor.size() == 553 && outside.size() == 435 && armor.containsAll(List.of(side, frontFrame, top)),
                        "前提：外裝甲 553 格（含側面、正面裝甲框、頂面三格）、夾層與門前通道 435 格");
                // 1. 外裝甲缺一格：第一次登記是 STANDARD，外裝甲不受保護。
                world.setBlockState(side, Blocks.AIR.getDefaultState());
                setPower(world, frame, true);
                var uuid = ChamberGameTestBuilder.advancedController(context, frame).chamberUuid();
                context.assertTrue(uuid != null && record(world, uuid).powerState() == ChamberPowerState.POWERED, "前提：供電登記、POWERED");
                context.assertEquals(tier(world, uuid), ChamberTier.STANDARD, "M10_TIER_FIRST：外裝甲缺一格時第一次登記是 STANDARD");
                context.assertTrue(guarded(world, armor).isEmpty(), "M10_STANDARD_ARMOR_GUARDED：STANDARD 不擁有外裝甲，通電時照常放行：" + guarded(world, armor).size());
                // 2. 通電中補外裝甲：維持 STANDARD。
                context.assertTrue(world.setBlockState(side, alloy), "M10_REFILL_REFUSED：STANDARD 通電中補外裝甲（未授權寫入）成功");
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                context.assertEquals(tier(world, uuid), ChamberTier.STANDARD, "M10_TIER_WHILE_POWERED：通電中補齊外裝甲不升級（POWERED 期間不判定）");
                // 3. 斷電再通電：升級，保護跟著擴大到外裝甲。
                setPower(world, frame, false);
                context.assertTrue(record(world, uuid).powerState() == ChamberPowerState.OFF, "前提：斷電協調到 OFF");
                setPower(world, frame, true);
                context.assertEquals(tier(world, uuid), ChamberTier.ADVANCED, "M10_TIER_UPGRADE：斷電、補齊、再通電升成 ADVANCED");
                context.assertTrue(guarded(world, armor).size() == 553, "M10_ARMOR_NOT_GUARDED：升級之後外裝甲 553 格的 mayMutate 全為否：" + guarded(world, armor).size());
                context.assertTrue(!world.setBlockState(frontFrame, Blocks.STONE.getDefaultState()) && world.getBlockState(frontFrame).equals(alloy),
                        "M10_FRONT_FRAME_MUTATED：正面裝甲框的未授權寫入回 false、方塊不變：" + world.getBlockState(frontFrame));
                context.assertTrue(guarded(world, outside).isEmpty(), "M10_INTERLAYER_GUARDED：夾層與門前通道照常放行：" + guarded(world, outside).size());
                // 4. 斷電、拆一格、再通電：降級，保護讓出外裝甲。
                setPower(world, frame, false);
                context.assertTrue(record(world, uuid).powerState() == ChamberPowerState.OFF && guarded(world, armor).isEmpty(),
                        "前提：斷電協調到 OFF，外裝甲放行：" + guarded(world, armor).size());
                context.assertTrue(world.setBlockState(top, Blocks.AIR.getDefaultState()), "前提：OFF 時拆掉一格外裝甲");
                setPower(world, frame, true);
                context.assertEquals(tier(world, uuid), ChamberTier.STANDARD, "M10_TIER_DOWNGRADE：斷電、拆一格外裝甲、再通電降成 STANDARD");
                context.assertTrue(record(world, uuid).powerState() == ChamberPowerState.POWERED && guarded(world, armor).isEmpty(),
                        "M10_ARMOR_STILL_GUARDED：降級之後外裝甲在 POWERED 時放行（保護沒有殘留）：" + guarded(world, armor).size());
                context.assertTrue(world.setBlockState(frontFrame, Blocks.STONE.getDefaultState()), "M10_FRONT_FRAME_STILL_GUARDED：降級之後正面裝甲框的未授權寫入成功");
            } finally {
                setPower(world, frame, false);
            }
            context.complete();
        });
    }

    /**
     * V06（spec 5.4、5.5、[S1]）：EAST 朝向的高階艙（外裝甲是合金），以夾層裡、貼在 Controller 頂面的拉桿（local (3,7,0)）供電，登記成 ADVANCED。通電時：
     * <ul>
     * <li>外裝甲 553 格（每一面，含正面裝甲框）的 {@code mayMutate} 全為否；未授權的 {@code setBlockState}（正面裝甲框 local (−1,3,−2)、(3,8,−2)）回 false、方塊不變；</li>
     * <li>本體只有外殼面 218 格（外殼、門、Controller）受保護，艙內 125 格放行（1.3.3 S2）；</li>
     * <li>生存玩家用鐵鎬挖側面外裝甲（local (8,3,3)）被擋下：方塊還在、附近沒有掉落物；</li>
     * <li>夾層與門前通道 435 格的 {@code mayMutate} 全為真；放在夾層（local (−1,3,3)）與門前通道（local (3,1,−1)）的合金照常挖得下、各掉一個合金；</li>
     * <li>夾層地面的拉桿（local (2,−1,3)）、紅石線（(3,−1,3)）、中繼器（(4,−1,3)，輸入朝紅石線）照常改變狀態：拉桿打開時紅石線是 15、中繼器在延遲之後亮起；關掉之後
     *     紅石線是 0、中繼器在延遲之後熄滅；</li>
     * <li>用夾層的拉桿斷電：協調器回到 OFF，外裝甲 553 格才放行。</li>
     * </ul>
     * 防的風險：保護失效（外裝甲改得動）、複製（破壞被擋卻有掉落）、斷不了電（夾層被當成艙體凍住，拉桿與紅石改不了狀態）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m10_advanced_armor_guarded_interlayer_free", tickLimit = 100)
    public void m10_advanced_armor_guarded_interlayer_free(TestContext context) {
        var frame = ChamberGameTestBuilder.buildAdvanced(context, false, Direction.EAST, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
        var world = context.getWorld();
        var alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        var right = frame.outwardFacing().rotateYCounterclockwise();
        var powerLever = ChamberGameTestBuilder.advancedPower(frame);
        var floorLever = ChamberGameTestBuilder.advancedPos(frame, 2, -1, 3);
        var wire = ChamberGameTestBuilder.advancedPos(frame, 3, -1, 3);
        var repeater = ChamberGameTestBuilder.advancedPos(frame, 4, -1, 3);
        var interlayerBlock = ChamberGameTestBuilder.advancedPos(frame, -1, 3, 3);
        var passageBlock = ChamberGameTestBuilder.advancedPos(frame, 3, 1, -1);
        var side = ChamberGameTestBuilder.advancedPos(frame, 8, 3, 3);
        var frontFrames = List.of(ChamberGameTestBuilder.advancedPos(frame, -1, 3, -2), ChamberGameTestBuilder.advancedPos(frame, 3, 8, -2));
        var armor = ChamberGameTestBuilder.advancedCells(frame, AdvancedZone.ARMOR);
        var outside = interlayerAndPassage(frame);
        // 收尾：拿掉供電的拉桿（鄰格更新同步協調到 OFF），batch 之間清模板時外裝甲與 Controller 才清得掉。
        Runnable cleanup = () -> {
            world.setBlockState(powerLever, Blocks.AIR.getDefaultState());
            ChamberControllerBlock.refreshState(world, frame.controllerPos());
        };
        context.waitAndRun(2, () -> {
            try {
                context.assertTrue(outside.containsAll(List.of(powerLever, floorLever, wire, repeater, interlayerBlock, passageBlock))
                        && armor.contains(side) && armor.containsAll(frontFrames), "前提：拉桿、紅石與放的合金都在夾層或門前通道，挖的格與正面裝甲框在外裝甲上");
                // 佈置（還沒登記，不受保護）：供電的拉桿貼在 Controller 頂面；夾層地面的拉桿→紅石線→中繼器坐在底面外裝甲上。紅石線的連線依鄰格算好再放。
                world.setBlockState(powerLever, Blocks.LEVER.getDefaultState().with(LeverBlock.FACE, BlockFace.FLOOR).with(LeverBlock.FACING, frame.outwardFacing()));
                world.setBlockState(floorLever, Blocks.LEVER.getDefaultState().with(LeverBlock.FACE, BlockFace.FLOOR).with(LeverBlock.FACING, right));
                world.setBlockState(repeater, Blocks.REPEATER.getDefaultState().with(RepeaterBlock.FACING, right.getOpposite()));
                world.setBlockState(wire, net.minecraft.block.Block.postProcessState(Blocks.REDSTONE_WIRE.getDefaultState(), world, wire));
                world.setBlockState(interlayerBlock, alloy);
                world.setBlockState(passageBlock, alloy);
                context.assertTrue(toggle(world, powerLever), "前提：打開供電的拉桿");
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                var uuid = ChamberGameTestBuilder.advancedController(context, frame).chamberUuid();
                context.assertTrue(uuid != null && tier(world, uuid) == ChamberTier.ADVANCED && record(world, uuid).powerState() == ChamberPowerState.POWERED,
                        "前提：以夾層的拉桿供電、登記成 ADVANCED、POWERED");
                // 外裝甲每一面都受保護；夾層與門前通道放行。
                context.assertTrue(guarded(world, armor).size() == 553, "M10_ARMOR_NOT_GUARDED：通電時外裝甲 553 格的 mayMutate 全為否：" + guarded(world, armor).size());
                var body = guarded(world, ChamberGameTestBuilder.advancedCells(frame, AdvancedZone.BODY));
                context.assertTrue(body.size() == 218 && body.contains(frame.controllerPos()) && !body.contains(ChamberGameTestBuilder.advancedPos(frame, 3, 2, 3)),
                        "S2_BODY_GUARD：本體恰是外殼面 218 格受保護、艙內 125 格放行：" + body.size());
                for (var pos : frontFrames) context.assertTrue(!world.setBlockState(pos, Blocks.STONE.getDefaultState()) && world.getBlockState(pos).equals(alloy),
                        "M10_FRONT_FRAME_MUTATED：正面裝甲框 " + pos.toShortString() + " 的未授權寫入回 false、方塊不變：" + world.getBlockState(pos));
                context.assertTrue(guarded(world, outside).isEmpty(), "M10_INTERLAYER_GUARDED：夾層與門前通道照常放行：" + guarded(world, outside).size());
                // 生存玩家：外裝甲挖不走；夾層與門前通道的方塊照常挖得下。
                try (var miner = new ConnectedGameTestPlayer(world)) {
                    var player = miner.player();
                    player.changeGameMode(GameMode.SURVIVAL);
                    player.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
                    var stand = ChamberGameTestBuilder.advancedPos(frame, 3, 1, -3);
                    player.refreshPositionAndAngles(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 0, 0);
                    player.interactionManager.tryBreakBlock(side);
                    var refusedDrops = takeDrops(world, side);
                    context.assertTrue(world.getBlockState(side).equals(alloy) && refusedDrops.isEmpty(),
                            "M10_ARMOR_MINED：生存玩家挖外裝甲被擋下、方塊還在、沒有掉落：" + world.getBlockState(side) + " " + refusedDrops);
                    for (var pos : List.of(interlayerBlock, passageBlock)) {
                        boolean broken = player.interactionManager.tryBreakBlock(pos);
                        var drops = takeDrops(world, pos);
                        context.assertTrue(broken && world.getBlockState(pos).isAir() && drops.size() == 1 && drops.getFirst().isOf(ModItems.ADAPTIVE_ALLOY)
                                && drops.getFirst().getCount() == 1, "M10_INTERLAYER_NOT_MINED：夾層與門前通道 " + pos.toShortString() + " 的合金通電時照常挖得下、掉一個合金："
                                + world.getBlockState(pos) + " " + drops);
                    }
                }
                // 夾層的拉桿與紅石線照常改變狀態（中繼器在之後的 tick 看）。
                context.assertTrue(toggle(world, floorLever) && world.getBlockState(wire).get(RedstoneWireBlock.POWER) == 15,
                        "M10_INTERLAYER_REDSTONE_FROZEN：夾層的拉桿打開、紅石線是 15：" + world.getBlockState(floorLever) + " " + world.getBlockState(wire));
            } catch (RuntimeException | Error failure) { cleanup.run(); throw failure; }
            int start = Math.toIntExact(context.getTick());
            context.runAtTick(start + 4, () -> {
                try {
                    context.assertTrue(world.getBlockState(repeater).get(RepeaterBlock.POWERED), "M10_INTERLAYER_REPEATER_FROZEN：夾層的中繼器在延遲之後亮起：" + world.getBlockState(repeater));
                    context.assertTrue(!toggle(world, floorLever) && world.getBlockState(wire).get(RedstoneWireBlock.POWER) == 0,
                            "M10_INTERLAYER_REDSTONE_FROZEN：夾層的拉桿關掉、紅石線是 0：" + world.getBlockState(floorLever) + " " + world.getBlockState(wire));
                } catch (RuntimeException | Error failure) { cleanup.run(); throw failure; }
                context.runAtTick(start + 8, () -> {
                    try {
                        context.assertTrue(!world.getBlockState(repeater).get(RepeaterBlock.POWERED), "M10_INTERLAYER_REPEATER_FROZEN：夾層的中繼器在延遲之後熄滅：" + world.getBlockState(repeater));
                        var uuid = ChamberGameTestBuilder.advancedController(context, frame).chamberUuid();
                        context.assertTrue(record(world, uuid).powerState() == ChamberPowerState.POWERED && guarded(world, armor).size() == 553,
                                "前提：斷電之前仍是 POWERED、外裝甲受保護");
                        // 用夾層的拉桿斷電：協調器回到 OFF，外裝甲才放行。
                        context.assertTrue(!toggle(world, powerLever), "M10_POWER_LEVER_FROZEN：夾層裡供電的拉桿關得掉：" + world.getBlockState(powerLever));
                        ChamberControllerBlock.refreshState(world, frame.controllerPos());
                        context.assertTrue(record(world, uuid).powerState() == ChamberPowerState.OFF, "M10_CANNOT_POWER_OFF：用夾層的拉桿斷電，協調器回到 OFF：" + record(world, uuid).powerState());
                        context.assertTrue(guarded(world, armor).isEmpty(), "M10_ARMOR_GUARDED_AFTER_OFF：OFF 之後外裝甲放行：" + guarded(world, armor).size());
                    } finally { cleanup.run(); }
                    context.complete();
                });
            });
        });
    }

    /**
     * P2 審查 M-3（spec 4.1）：判成 11 的那一次刷新，外殼轉換的條件不成立時外裝甲不轉。NORTH 高階艙以基岩外裝甲蓋好，先以 3 參數 {@code registerOrigin} 直接登記
     * （tier 7、電位 UNKNOWN，像 {@code attemptArm} 登記或 v1 讀回的艙），同一個 tick 供電：
     * <ol>
     * <li>UNKNOWN 接上電要判定：升成 ADVANCED、外裝甲受保護；但外殼轉換要求紀錄是 OFF 或 POWERED（{@code convertsOriginShell}），這次不成立，所以外裝甲 553 格仍是
     *     基岩、沒有外裝甲轉換的 INFO；</li>
     * <li>POWERED 期間再刷新：不判定、不轉；斷電到 OFF 的那一次也不轉（沒有判定），登記仍是 ADVANCED；</li>
     * <li>再通電（OFF 轉成通電）：判成 ADVANCED、外殼轉換的條件成立，外裝甲 553 格轉成合金預設狀態，INFO 記「寫入 553 格」。</li>
     * </ol>
     * 防的風險：外觀回歸（外裝甲轉換不看外殼轉換的條件，在返還未完成或旅程中改寫外裝甲）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m10_armor_conversion_waits_for_shell_conditions", tickLimit = 100)
    public void m10_armor_conversion_waits_for_shell_conditions(TestContext context) {
        var frame = ChamberGameTestBuilder.buildAdvanced(context, false, Direction.NORTH, Blocks.BEDROCK.getDefaultState());
        var world = context.getWorld();
        var bedrock = Blocks.BEDROCK.getDefaultState();
        var alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        var armor = ChamberGameTestBuilder.advancedCells(frame, AdvancedZone.ARMOR);
        context.waitAndRun(2, () -> {
            try (var capture = new LogCapture("quantumchamber")) {
                var registry = ChamberRegistryState.get(world.getServer()).registry();
                var controller = ChamberGameTestBuilder.advancedController(context, frame);
                context.assertTrue(controller.chamberUuid() == null, "前提：還沒登記");
                var registration = registry.registerOrigin(world.getRegistryKey().getValue(), DimensionRole.OVERWORLD, frame);
                context.assertTrue(registration.status() == ChamberRegistrationResult.Status.CREATED, "前提：直接登記成功：" + registration.status());
                var uuid = registration.chamberUuid();
                controller.setChamberUuid(uuid);
                controller.markDirty();
                context.assertTrue(record(world, uuid).powerState() == ChamberPowerState.UNKNOWN && tier(world, uuid) == ChamberTier.STANDARD
                        && count(world, armor, bedrock) == 553, "前提：UNKNOWN、STANDARD，外裝甲 553 格是基岩");
                // 1. UNKNOWN 接上電：判成 ADVANCED，但外殼轉換的條件不成立，外裝甲不轉。
                setPower(world, frame, true);
                context.assertEquals(tier(world, uuid), ChamberTier.ADVANCED, "M10_TIER_UNKNOWN：UNKNOWN 接上電判成 ADVANCED");
                context.assertTrue(record(world, uuid).powerState() == ChamberPowerState.POWERED && guarded(world, armor).size() == 553,
                        "前提：協調之後 POWERED、外裝甲受保護：" + guarded(world, armor).size());
                context.assertTrue(count(world, armor, bedrock) == 553 && infos(capture, ARMOR_INFO, uuid).isEmpty(),
                        "M10_ARMOR_CONVERTED_WITHOUT_SHELL_CONDITIONS：判成 11 那次外殼轉換的條件不成立（紀錄 UNKNOWN），外裝甲不轉：" + mismatches(world, armor, bedrock));
                // 2. POWERED 期間與斷電那一次都不判定、不轉。
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                context.assertTrue(count(world, armor, bedrock) == 553, "M10_ARMOR_CONVERTED_WHILE_POWERED：POWERED 期間不判定、不轉：" + mismatches(world, armor, bedrock));
                setPower(world, frame, false);
                context.assertTrue(record(world, uuid).powerState() == ChamberPowerState.OFF && tier(world, uuid) == ChamberTier.ADVANCED
                        && count(world, armor, bedrock) == 553, "M10_ARMOR_CONVERTED_ON_POWER_OFF：斷電到 OFF 那一次不判定、不轉，登記仍是 ADVANCED：" + mismatches(world, armor, bedrock));
                // 3. 再轉成通電：外殼轉換的條件成立，外裝甲轉成合金。
                setPower(world, frame, true);
                context.assertTrue(count(world, armor, alloy) == 553,
                        "M10_ARMOR_NOT_CONVERTED：再轉成通電、外殼轉換的條件成立，外裝甲轉成合金預設狀態：" + mismatches(world, armor, alloy));
                var infos = infos(capture, ARMOR_INFO, uuid);
                context.assertTrue(infos.size() == 1 && infos.getFirst().contains("寫入 553 格"), "M10_ARMOR_INFO：轉換記一則 INFO（寫入 553 格）：" + infos);
            } finally {
                setPower(world, frame, false);
            }
            context.complete();
        });
    }

    // ---------------------------------------------------------------- P3a：天然基岩層（使用者 2026-12-15「照建議修，連 M9 內壁一起」）

    /**
     * P3a（M9 內壁）：以基岩蓋的 7×7×7 艙（NORTH）往下移一格（{@link ChamberGameTestBuilder#buildWithShellAt}，錨點＋(0,−1,0)），地板 local y=0 落在模板 y 0。前提：地板 49 格的
     * y 都 ≤ {@code bottomY+4}（主世界最底下 5 層）、其餘 143 格外殼的 y 都在它上面，192 格外殼都是基岩。供電登記之後：登記成 STANDARD；地板 49 格逐格仍是基岩；其餘 143 格逐格等於
     * M9 的裝飾表；外殼轉換的 INFO 一則「寫入 143 格」；再刷新不寫、不記（跳過的基岩不算寫入）。模板的擺放高度改變時前提失敗，不會在沒測到的情況下通過。
     * 防的風險：挖穿世界屏障（地板轉成合金之後，「OFF 且已核對」時生存玩家挖得動，挖穿主世界最底層）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m10_bottom_bedrock_layer_keeps_standard_floor", tickLimit = 100)
    public void m10_bottom_bedrock_layer_keeps_standard_floor(TestContext context) {
        var bedrock = Blocks.BEDROCK.getDefaultState();
        var frame = ChamberGameTestBuilder.buildWithShellAt(context, false, Direction.NORTH, bedrock, new BlockPos(0, -1, 0));
        var world = context.getWorld();
        int layerTop = world.getBottomY() + 4;
        // 地板（local y=0）與其餘外殼格；其餘外殼的預期狀態是 M9 的裝飾表（test 自己的手寫規則）。
        var floor = new ArrayList<BlockPos>();
        var walls = new HashMap<BlockPos, BlockState>();
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
            if (!M5GameTestSupport.shellCell(x, y, z)) continue;
            var pos = ChamberGameTestBuilder.advancedPos(frame, x, y, z);
            if (y == 0) floor.add(pos);
            else walls.put(pos, M5GameTestSupport.alloyTarget(frame.outwardFacing(), x, y, z));
        }
        context.waitAndRun(2, () -> {
            try (var capture = new LogCapture("quantumchamber")) {
                context.assertTrue(floor.size() == 49 && walls.size() == 143, "前提：地板 49 格、其餘外殼 143 格：" + floor.size() + "、" + walls.size());
                context.assertTrue(floor.stream().allMatch(pos -> pos.getY() <= layerTop) && walls.keySet().stream().allMatch(pos -> pos.getY() > layerTop),
                        "M10_P3A_PRECONDITION：地板在天然基岩層（y ≤ bottomY+4 = " + layerTop + "）、其餘外殼在它上面：地板 y=" + floor.getFirst().getY());
                context.assertTrue(M5GameTestSupport.bedrockShellCells(world, frame) == M5GameTestSupport.SHELL_CELLS, "前提：192 格外殼都是基岩");
                setPower(world, frame, true);
                var uuid = ChamberGameTestBuilder.advancedController(context, frame).chamberUuid();
                context.assertTrue(uuid != null, "供電之後登記");
                context.assertEquals(tier(world, uuid), ChamberTier.STANDARD, "M10_TIER：沒有外裝甲的艙登記成 STANDARD");
                context.assertTrue(count(world, floor, bedrock) == 49, "M10_BOTTOM_FLOOR_CONVERTED：天然基岩層的地板 49 格仍是基岩：" + mismatches(world, floor, bedrock));
                var wrongWalls = changed(world, walls);
                context.assertTrue(wrongWalls.isEmpty(), "M10_SHELL_NOT_CONVERTED：其餘 143 格外殼逐格等於裝飾表：" + wrongWalls);
                var shellInfos = infos(capture, SHELL_INFO, uuid);
                context.assertTrue(shellInfos.size() == 1 && shellInfos.getFirst().contains("寫入 143 格"), "M10_SHELL_INFO：外殼轉換記一則 INFO（寫入 143 格）：" + shellInfos);
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                context.assertTrue(count(world, floor, bedrock) == 49 && infos(capture, SHELL_INFO, uuid).size() == 1,
                        "M10_BOTTOM_FLOOR_REPEATED：再刷新地板仍是基岩、不寫、不記：" + mismatches(world, floor, bedrock) + " " + infos(capture, SHELL_INFO, uuid));
            } finally {
                setPower(world, frame, false);
            }
            context.complete();
        });
    }

    /**
     * P3a（M10 外裝甲）：以基岩外裝甲蓋的高階艙（NORTH）用 P3a 以前的錨點（{@link ChamberGameTestBuilder#buildAdvancedAt}，7×7×7 的錨點＋(0,1,0)），外框底面 local y=−2 落在模板
     * y 0。前提：底面 121 格的 y 都 ≤ {@code bottomY+4}、其餘 432 格外裝甲的 y 都在它上面，553 格都是基岩。供電登記之後：登記成 ADVANCED；底面 121 格逐格仍是基岩；其餘 432 格
     * 逐格是合金預設狀態；外裝甲轉換的 INFO 一則「寫入 432 格」；本體外殼照 M9 的裝飾表轉好。斷電到 OFF 再通電（重新判定，外裝甲是基岩與合金混合）：仍是 ADVANCED（判定接受
     * 基岩），底面仍是基岩、不再記 INFO。模板的擺放高度改變時前提失敗。防的風險：挖穿世界屏障（同上，外裝甲底面）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m10_bottom_bedrock_layer_keeps_advanced_armor_floor", tickLimit = 100)
    public void m10_bottom_bedrock_layer_keeps_advanced_armor_floor(TestContext context) {
        var bedrock = Blocks.BEDROCK.getDefaultState();
        var alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        var frame = ChamberGameTestBuilder.buildAdvancedAt(context, false, Direction.NORTH, bedrock, new BlockPos(0, 1, 0));
        var world = context.getWorld();
        int layerTop = world.getBottomY() + 4;
        var armor = ChamberGameTestBuilder.advancedCells(frame, AdvancedZone.ARMOR);
        var bottom = new ArrayList<BlockPos>();
        for (int x = -2; x <= 8; x++) for (int z = -2; z <= 8; z++) bottom.add(ChamberGameTestBuilder.advancedPos(frame, x, -2, z));
        var rest = armor.stream().filter(pos -> !bottom.contains(pos)).toList();
        context.waitAndRun(2, () -> {
            try (var capture = new LogCapture("quantumchamber")) {
                context.assertTrue(armor.size() == 553 && bottom.size() == 121 && armor.containsAll(bottom) && rest.size() == 432,
                        "前提：外裝甲 553 格＝底面 121 格＋其餘 432 格：" + armor.size() + "、" + bottom.size() + "、" + rest.size());
                context.assertTrue(bottom.stream().allMatch(pos -> pos.getY() <= layerTop) && rest.stream().allMatch(pos -> pos.getY() > layerTop),
                        "M10_P3A_PRECONDITION：外裝甲底面在天然基岩層（y ≤ bottomY+4 = " + layerTop + "）、其餘外裝甲在它上面：底面 y=" + bottom.getFirst().getY());
                context.assertTrue(count(world, armor, bedrock) == 553, "前提：外裝甲 553 格都是基岩");
                setPower(world, frame, true);
                var uuid = ChamberGameTestBuilder.advancedController(context, frame).chamberUuid();
                context.assertTrue(uuid != null, "供電之後登記");
                context.assertEquals(tier(world, uuid), ChamberTier.ADVANCED, "M10_TIER：外裝甲完整的艙登記成 ADVANCED");
                context.assertTrue(count(world, bottom, bedrock) == 121, "M10_BOTTOM_ARMOR_CONVERTED：天然基岩層的外裝甲底面 121 格仍是基岩：" + mismatches(world, bottom, bedrock));
                context.assertTrue(count(world, rest, alloy) == 432, "M10_ARMOR_NOT_CONVERTED：其餘 432 格外裝甲是合金預設狀態：" + mismatches(world, rest, alloy));
                var infos = infos(capture, ARMOR_INFO, uuid);
                context.assertTrue(infos.size() == 1 && infos.getFirst().contains("寫入 432 格"), "M10_ARMOR_INFO：外裝甲轉換記一則 INFO（寫入 432 格）：" + infos);
                var shell = M5GameTestSupport.shellMismatches(world, frame);
                context.assertTrue(shell.isEmpty(), "M10_BODY_SHELL：本體外殼照 M9 的裝飾表轉好：" + shell);
                // 斷電到 OFF 再通電：重新判定，外裝甲是基岩與合金混合。
                setPower(world, frame, false);
                context.assertTrue(record(world, uuid).powerState() == ChamberPowerState.OFF, "前提：斷電協調到 OFF");
                setPower(world, frame, true);
                context.assertEquals(tier(world, uuid), ChamberTier.ADVANCED, "M10_TIER_REJUDGED：底面維持基岩的外裝甲重新判定仍是 ADVANCED");
                context.assertTrue(count(world, bottom, bedrock) == 121 && count(world, rest, alloy) == 432 && infos(capture, ARMOR_INFO, uuid).size() == 1,
                        "M10_BOTTOM_ARMOR_REPEATED：重新判定之後底面仍是基岩、其餘仍是合金、不再記 INFO：" + mismatches(world, bottom, bedrock) + " "
                                + mismatches(world, rest, alloy) + " " + infos(capture, ARMOR_INFO, uuid));
            } finally {
                setPower(world, frame, false);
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

    /** 這座艙目前的登記紀錄（沒有時 null）。 */
    private static ChamberRecord record(ServerWorld world, UUID chamber) {
        return ChamberRegistryState.get(world.getServer()).registry().records().get(chamber);
    }

    /** 這座艙目前的登記等級（沒有紀錄時 null）。 */
    private static ChamberTier tier(ServerWorld world, UUID chamber) {
        var record = record(world, chamber);
        return record == null ? null : record.tier();
    }

    /** {@code cells} 中受保護（{@code ChamberProtectionService.mayMutate} 為否）的格。 */
    private static List<BlockPos> guarded(ServerWorld world, List<BlockPos> cells) {
        var protection = ChamberProtectionService.get();
        return cells.stream().filter(pos -> !protection.mayMutate(world, pos)).toList();
    }

    /** 夾層 337 格加門前通道 98 格（test 自己的手寫規則）。 */
    private static List<BlockPos> interlayerAndPassage(ChamberFrame frame) {
        var cells = new ArrayList<BlockPos>(ChamberGameTestBuilder.advancedCells(frame, AdvancedZone.INTERLAYER));
        cells.addAll(ChamberGameTestBuilder.advancedCells(frame, AdvancedZone.PASSAGE));
        return cells;
    }

    /**
     * 供電或斷電：在 Controller 正上方（local (3,7,0)；高階艙的這一格在夾層裡，P3a 的 7×7×7 案例也用它）放上或拿掉紅石塊（鄰格更新同步協調），再直接刷新一次
     * （剛放下的 Controller 還在等載入同步時鄰格更新會略過；多的這一次不是「轉成通電」，不會再判定等級）。
     */
    private static void setPower(ServerWorld world, ChamberFrame frame, boolean on) {
        world.setBlockState(ChamberGameTestBuilder.advancedPower(frame), (on ? Blocks.REDSTONE_BLOCK : Blocks.AIR).getDefaultState());
        ChamberControllerBlock.refreshState(world, frame.controllerPos());
    }

    /** 以原版的 {@code LeverBlock.togglePower} 扳動 {@code lever} 的拉桿（未授權寫入，受保護時不會變），回傳扳完之後世界裡的拉桿是否打開。 */
    private static boolean toggle(ServerWorld world, BlockPos lever) {
        var state = world.getBlockState(lever);
        if (!state.isOf(Blocks.LEVER)) throw new IllegalStateException("不是拉桿：" + lever.toShortString() + "=" + state);
        ((LeverBlock) Blocks.LEVER).togglePower(state, world, lever, null);
        var after = world.getBlockState(lever);
        return after.isOf(Blocks.LEVER) && after.get(LeverBlock.POWERED);
    }

    /** {@code pos} 附近（1.5 格內）掉落物的物品（複本），讀完就移除，不留給之後的步驟。 */
    private static List<ItemStack> takeDrops(ServerWorld world, BlockPos pos) {
        var drops = new ArrayList<ItemStack>();
        for (var entity : world.getEntitiesByClass(ItemEntity.class, new Box(pos).expand(1.5), any -> true)) {
            drops.add(entity.getStack().copy());
            entity.discard();
        }
        return drops;
    }
}
