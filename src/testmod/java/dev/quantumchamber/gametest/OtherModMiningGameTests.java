package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberPowerState;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.registry.ModBlocks;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameMode;

/**
 * 1.4.0 W5-5：領地保護模組以 Fabric 事件（預設階段）回絕時，原艙的控制器不會先被拆掉。防的風險：別人領地裡斷電的艙被拆走、登記消失。
 * 這裡的監聽器扮演那個模組：在模組初始化之後、於預設階段登記，只對測試指定的格子回答；沒有指定時一律放行，不影響其他測試。
 */
public final class OtherModMiningGameTests implements FabricGameTest {
    /** 開始挖（{@code AttackBlockCallback}）的回答；挖完（{@code PlayerBlockBreakEvents.BEFORE}）在 {@code BREAK_REFUSED} 裡就回 false。 */
    private static final Map<BlockPos, ActionResult> ATTACK_ANSWERS = new ConcurrentHashMap<>();
    private static final java.util.Set<BlockPos> BREAK_REFUSED = ConcurrentHashMap.newKeySet();

    static {
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> ATTACK_ANSWERS.getOrDefault(pos, ActionResult.PASS));
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> !BREAK_REFUSED.contains(pos));
    }

    /** 斷電、可以拆的原艙：其他模組回絕（挖完回 false；開始挖回 FAIL 或 SUCCESS）時控制器與登記都不變、沒有掉落；不回絕之後照常拆除。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w5_other_mod_refuses_dismantling", tickLimit = 100)
    public void another_mod_can_refuse_dismantling_first(TestContext c) {
        var frame = ChamberGameTestBuilder.build(c, false, Direction.NORTH, false);
        var world = c.getWorld();
        var pos = frame.controllerPos();
        var hooks = hooks(c, List.of(pos));
        c.waitAndRun(2, () -> {
            try {
                var chamber = M1ChamberGameTests.poweredThenOff(c, frame, "其他模組回絕");
                var miner = M1ChamberGameTests.miner(c, hooks, frame, Items.IRON_PICKAXE);
                var player = miner.player();
                BREAK_REFUSED.add(pos);
                M1ChamberGameTests.startMining(player, world, pos);
                c.assertTrue(!M1ChamberGameTests.finishMining(player, pos), "W5_FIXTURE：其他模組在挖完時回絕");
                untouched(c, world, pos, chamber, "生存模式挖完被其他模組回絕");
                BREAK_REFUSED.clear();
                player.changeGameMode(GameMode.CREATIVE);
                for (var answer : List.of(ActionResult.FAIL, ActionResult.SUCCESS)) {
                    ATTACK_ANSWERS.put(pos, answer);
                    M1ChamberGameTests.startMining(player, world, pos);
                    untouched(c, world, pos, chamber, "創造模式開始挖時其他模組回 " + answer);
                }
                ATTACK_ANSWERS.clear();
                player.changeGameMode(GameMode.SURVIVAL);
                M1ChamberGameTests.dismantled(c, miner, world, frame, chamber, true, "其他模組放行");
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            hooks.release();
            c.complete();
        });
    }

    /**
     * 有電的原艙：其他模組先回 SUCCESS、我們的監聽器因此沒有執行時，外殼與控制器一樣拆不掉；真的走到移除（創造模式挖完、別的程式直接改方塊）也被方塊層的保護擋下，不靠事件。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w5_powered_chamber_with_other_mod", tickLimit = 100)
    public void powered_chamber_stays_guarded_when_another_mod_answers_first(TestContext c) {
        var frame = ChamberGameTestBuilder.build(c, false, Direction.NORTH, false);
        var world = c.getWorld();
        var pos = frame.controllerPos();
        var shell = ChamberGeometry.localToWorld(frame, 0, 3, 0);
        var hooks = hooks(c, List.of(pos, shell));
        c.waitAndRun(2, () -> {
            try {
                c.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                ChamberControllerBlock.refreshState(world, pos);
                var chamber = ChamberGameTestBuilder.controller(c).chamberUuid();
                var registry = ChamberRegistryState.get(world.getServer()).registry();
                c.assertTrue(chamber != null && registry.records().get(chamber).powerState() != ChamberPowerState.OFF, "W5_FIXTURE：原艙有電、已登記");
                var miner = M1ChamberGameTests.miner(c, hooks, frame, Items.IRON_PICKAXE);
                var player = miner.player();
                for (var mode : List.of(GameMode.SURVIVAL, GameMode.CREATIVE)) {
                    player.changeGameMode(mode);
                    for (var target : List.of(pos, shell)) {
                        ATTACK_ANSWERS.put(target, ActionResult.SUCCESS);
                        M1ChamberGameTests.startMining(player, world, target);
                        M1ChamberGameTests.finishMining(player, target);
                        guarded(c, world, pos, shell, chamber, mode + " 挖 " + (target == pos ? "控制器" : "外殼"));
                    }
                }
                world.breakBlock(shell, false);
                world.breakBlock(pos, false);
                guarded(c, world, pos, shell, chamber, "別的程式直接移除方塊");
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            hooks.release();
            c.complete();
        });
    }

    private static M2CorridorGameTests.TestHooks hooks(TestContext c, List<BlockPos> cells) {
        var hooks = new M2CorridorGameTests.TestHooks();
        hooks.add(() -> c.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR));
        hooks.add(() -> cells.forEach(cell -> {
            ATTACK_ANSWERS.remove(cell);
            BREAK_REFUSED.remove(cell);
        }));
        return hooks;
    }

    private static void untouched(TestContext c, ServerWorld world, BlockPos pos, UUID chamber, String step) {
        var record = ChamberRegistryState.get(world.getServer()).registry().records().get(chamber);
        c.assertTrue(world.getBlockState(pos).isOf(ModBlocks.CHAMBER_CONTROLLER) && record != null && !record.destroyed(),
                "W5_DISMANTLED_FIRST（" + step + "）：控制器與登記都還在：" + world.getBlockState(pos) + " record=" + record);
        c.assertTrue(M1ChamberGameTests.takeDrops(world, pos).isEmpty(), "W5_DROPPED（" + step + "）：沒有掉落");
    }

    private static void guarded(TestContext c, ServerWorld world, BlockPos pos, BlockPos shell, UUID chamber, String step) {
        untouched(c, world, pos, chamber, step);
        c.assertTrue(world.getBlockState(shell).isOf(ModBlocks.ADAPTIVE_ALLOY), "W5_SHELL_REMOVED（" + step + "）：外殼還在：" + world.getBlockState(shell));
    }
}
