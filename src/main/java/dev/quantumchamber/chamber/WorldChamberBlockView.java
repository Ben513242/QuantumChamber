package dev.quantumchamber.chamber;

import dev.quantumchamber.registry.ModBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class WorldChamberBlockView implements ChamberBlockView {
    private final World world;

    public WorldChamberBlockView(World world) {
        this.world = world;
    }

    @Override
    public ChamberCell cellAt(BlockPos pos) {
        return cellOf(world.getBlockState(pos));
    }

    /**
     * 方塊狀態對到判定用的格。外殼格（{@link ChamberCell#BEDROCK}）永久接受基岩與自適應合金，合金不論 {@code strip}（M9 spec 6.1.3）；門與 Controller
     * 只看方塊種類與開關，不看 {@code panel}、{@code lamp}（spec 5.7）。
     */
    public static ChamberCell cellOf(BlockState state) {
        if (state.isOf(Blocks.BEDROCK) || state.isOf(ModBlocks.ADAPTIVE_ALLOY)) return ChamberCell.BEDROCK;
        if (state.isOf(ModBlocks.CHAMBER_CONTROLLER)) return ChamberCell.CONTROLLER;
        if (state.isOf(ModBlocks.QUANTUM_BULKHEAD)) {
            return state.get(QuantumBulkheadBlock.OPEN) ? ChamberCell.BULKHEAD_OPEN : ChamberCell.BULKHEAD_CLOSED;
        }
        return ChamberCell.OTHER;
    }
}
