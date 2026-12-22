package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.chamber.ChamberTierGeometry;
import dev.quantumchamber.collapse.ProjectionCircuitCopier;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.universe.UniverseId;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ItemEntity;
import net.minecraft.inventory.LootableInventory;
import net.minecraft.loot.LootTables;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/**
 * 1.4.0 W5-3：投影艙的外殼與電路蓋掉還沒開過的戰利品容器時，不生出戰利品。防的風險：原版的戰利品箱在散落時才產生內容，只清空格子的話整箱戰利品會噴在投影艙旁邊
 * （README 說內容會被清掉）。目的地用測試世界的高處，來源艙的電路放在終界的同一個位置。
 */
public final class UnopenedLootOverwriteGameTests implements FabricGameTest {
    private static final List<Block> CONTAINERS = List.of(Blocks.CHEST, Blocks.BARREL, Blocks.DISPENSER, Blocks.DECORATED_POT);

    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w5_unopened_loot_circuit")
    public void copied_circuit_discards_unopened_loot(TestContext c) {
        var world = c.getWorld();
        var source = world.getServer().getWorld(World.END);
        var frame = frame(c);
        var region = ChamberTierGeometry.bounds(frame, ChamberTier.ADVANCED);
        for (int x = region.getMinX() >> 4; x <= region.getMaxX() >> 4; x++) for (int z = region.getMinZ() >> 4; z <= region.getMaxZ() >> 4; z++) source.getChunk(x, z);
        var cells = List.of(cell(frame, 0, 6, -2), cell(frame, 2, 6, -2), cell(frame, 4, 6, -2), cell(frame, 6, 6, -2));
        try {
            for (int i = 0; i < cells.size(); i++) {
                c.assertTrue(source.setBlockState(cells.get(i), Blocks.REDSTONE_BLOCK.getDefaultState()), "W5_FIXTURE：來源艙旁的紅石塊");
                unopened(c, world, cells.get(i), CONTAINERS.get(i));
            }
            var copied = ProjectionCircuitCopier.copy(source, world, frame, ChamberTier.STANDARD, ProjectionProtectionIndex.get(world.getServer()), UUID.randomUUID(),
                    UniverseId.of(UUID.randomUUID()));
            c.assertTrue(copied.failure().isEmpty() && copied.newlyWritten() == cells.size() && cells.stream().allMatch(pos -> world.getBlockState(pos).isOf(Blocks.REDSTONE_BLOCK)),
                    "W5_FIXTURE：容器換成紅石塊：" + copied);
            requireNoDrops(c, world, region);
        } finally { clear(world, region); clear(source, region); }
        c.complete();
    }

    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w5_unopened_loot_shell")
    public void projected_shell_discards_unopened_loot(TestContext c) {
        var world = c.getWorld();
        var frame = frame(c);
        var region = ChamberTierGeometry.bounds(frame, ChamberTier.ADVANCED);
        try {
            // 兩格在外殼、兩格在艙內（艙內會清成空氣）。
            var cells = List.of(cell(frame, 0, 2, 3), cell(frame, 3, 0, 3), cell(frame, 2, 1, 2), cell(frame, 4, 3, 4));
            for (int i = 0; i < cells.size(); i++) unopened(c, world, cells.get(i), CONTAINERS.get(i));
            var written = ProjectionWriter.write(world, frame, ProjectionWriter.Mode.FIRST_WRITE);
            c.assertTrue(written.succeeded(), "W5_FIXTURE：外殼寫入成功：" + written);
            requireNoDrops(c, world, region);
        } finally { clear(world, region); }
        c.complete();
    }

    private static ChamberFrame frame(TestContext c) {
        var at = c.getAbsolutePos(new BlockPos(7, 0, 7));
        return new ChamberFrame(new BlockPos(at.getX(), 100, at.getZ()), Direction.NORTH);
    }

    private static BlockPos cell(ChamberFrame frame, int x, int y, int z) { return ChamberSpaceCoordinates.block(frame, x, y, z); }

    /** 放一個還沒開過的容器（帶戰利品表，內容還沒產生）。 */
    private static void unopened(TestContext c, ServerWorld world, BlockPos pos, Block block) {
        world.setBlockState(pos, block.getDefaultState());
        c.assertTrue(world.getBlockEntity(pos) instanceof LootableInventory, "W5_FIXTURE：" + block + " 要能帶戰利品表");
        ((LootableInventory) world.getBlockEntity(pos)).setLootTable(LootTables.SIMPLE_DUNGEON_CHEST, 20261222L);
    }

    private static void requireNoDrops(TestContext c, ServerWorld world, BlockBox region) {
        var drops = world.getEntitiesByClass(ItemEntity.class, Box.enclosing(new BlockPos(region.getMinX(), region.getMinY(), region.getMinZ()),
                new BlockPos(region.getMaxX(), region.getMaxY(), region.getMaxZ())).expand(2), entity -> true);
        var stacks = drops.stream().map(drop -> drop.getStack().toString()).toList();
        drops.forEach(ItemEntity::discard);
        c.assertTrue(drops.isEmpty(), "W5_LOOT_SPILLED：沒開過的容器被蓋掉時不能噴出戰利品：" + stacks);
    }

    private static void clear(ServerWorld world, BlockBox region) {
        ChamberProtectionService.get().authorizedMutation(() -> BlockPos.stream(region).forEach(pos -> {
            if (world.getBlockEntity(pos) instanceof LootableInventory lootable) lootable.setLootTable(null);
            world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS);
        }));
    }
}
