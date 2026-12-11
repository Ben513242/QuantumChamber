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
     * 三種方塊共用的明確設定（M9 spec 6.1.2；取代原本的 {@code Settings.copy(Blocks.BEDROCK)}）。地圖顏色、樂器與生怪照 1.21 的 {@code Blocks.BEDROCK}（javap：
     * {@code create().mapColor(STONE_GRAY).instrument(BASEDRUM).strength(-1, 3600000).dropsNothing().allowsSpawning(Blocks::never)}），其餘保留
     * {@code create()} 的預設，所以不透光、實心、完整碰撞與剔除都和以前相同。與基岩不同的是：活塞 BLOCK（沿用）、金屬類聲音（[Ctl-fix1-24]）、依狀態的光照
     * （各方塊的 {@code luminance}，spec 5.4），以及 M9 T6 的生存取得（spec 6.1.2）：硬度 25、爆炸抗性仍是 3,600,000、{@code requiresTool()}（配合
     * {@code minecraft:mineable/pickaxe} 與 {@code minecraft:needs_iron_tool}，鐵鎬以上才掉落），掉落改由掉落表（不再 {@code dropsNothing()}；
     * {@code lootTableKey} 留空時原版推導成 {@code quantumchamber:blocks/<id>}，javap：{@code AbstractBlock.getLootTableKey}）。挖得動與掉落之外的閘門（維度、生存挖掘的定義、
     * 放置、凋零與終界龍的 tag）見 {@code SurvivalMining}、各方塊的 {@code calcBlockBreakingDelta}／{@code getPlacementState} 與 {@code data/minecraft/tags/block}（spec 6.1.7、6.1.8）。
     */
    private static AbstractBlock.Settings chamberSettings() {
        return AbstractBlock.Settings.create()
                .mapColor(MapColor.STONE_GRAY)
                .instrument(NoteBlockInstrument.BASEDRUM)
                .requiresTool()
                .strength(25.0F, 3_600_000.0F)
                .allowsSpawning((state, world, pos, type) -> false)
                .pistonBehavior(PistonBehavior.BLOCK)
                .sounds(BlockSoundGroup.NETHERITE);
    }

    private static Block register(String path, Block block) {
        return Registry.register(Registries.BLOCK, Identifier.of("quantumchamber", path), block);
    }
}
