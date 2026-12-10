package dev.quantumchamber.registry;

import dev.quantumchamber.chamber.AdaptiveAlloyBlock;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.block.enums.NoteBlockInstrument;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.Identifier;

/**
 * 本 mod 的方塊。class init 只註冊方塊，不得引用 {@code ModItems}（M6 canonicalizer JUnit 在 static registry freeze 之前只初始化本類；
 * {@code M9BlockSettingsTest} 守門）。
 */
public final class ModBlocks {
    public static final Block CHAMBER_CONTROLLER = register("chamber_controller",
            new ChamberControllerBlock(chamberSettings().luminance(ChamberControllerBlock::luminance)));
    public static final Block QUANTUM_BULKHEAD = register("quantum_bulkhead",
            new QuantumBulkheadBlock(chamberSettings().luminance(QuantumBulkheadBlock::luminance)));
    /** 自適應合金（M9 spec 6.1）：艙的外殼。 */
    public static final Block ADAPTIVE_ALLOY = register("adaptive_alloy",
            new AdaptiveAlloyBlock(chamberSettings().luminance(AdaptiveAlloyBlock::luminance)));

    private ModBlocks() {
    }

    public static void register() {
        // Class loading performs the registrations above.
    }

    /**
     * 三種方塊共用的明確設定（M9 spec 6.1.2；取代原本的 {@code Settings.copy(Blocks.BEDROCK)}）。逐項照 1.21 的 {@code Blocks.BEDROCK}（javap：
     * {@code create().mapColor(STONE_GRAY).instrument(BASEDRUM).strength(-1, 3600000).dropsNothing().allowsSpawning(Blocks::never)}），其餘保留
     * {@code create()} 的預設，所以不透光、實心、完整碰撞與剔除都和以前相同。與基岩不同的只有：活塞 BLOCK（沿用）、金屬類聲音（[Ctl-fix1-24]）、依狀態的光照
     * （各方塊的 {@code luminance}，spec 5.4）。M9 T1 先維持基岩的強度（不可破壞）與「沒有掉落」；硬度、工具與掉落表在 T6 一起改。
     */
    private static AbstractBlock.Settings chamberSettings() {
        return AbstractBlock.Settings.create()
                .mapColor(MapColor.STONE_GRAY)
                .instrument(NoteBlockInstrument.BASEDRUM)
                .strength(-1.0F, 3_600_000.0F)
                .dropsNothing()
                .allowsSpawning((state, world, pos, type) -> false)
                .pistonBehavior(PistonBehavior.BLOCK)
                .sounds(BlockSoundGroup.NETHERITE);
    }

    private static Block register(String path, Block block) {
        return Registry.register(Registries.BLOCK, Identifier.of("quantumchamber", path), block);
    }
}
