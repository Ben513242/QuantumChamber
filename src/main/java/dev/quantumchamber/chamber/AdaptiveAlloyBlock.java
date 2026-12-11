package dev.quantumchamber.chamber;

import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import org.jetbrains.annotations.Nullable;

/**
 * 自適應合金（M9 spec 6.1）：艙的外殼方塊，取代基岩。結構判定把它（不論 {@link #STRIP}）當外殼格（{@link WorldChamberBlockView#cellOf}），可以與基岩混用。
 * 設定在 {@code ModBlocks}（spec 6.1.2）。M9 T6（spec 6.1.7）：非原版維度挖不動（{@link #calcBlockBreakingDelta} 回 0）、放不下（{@link #getPlacementState} 回 null，
 * 所有遊戲模式），判斷在 {@link SurvivalMining}。
 */
public final class AdaptiveAlloyBlock extends Block {
    /** 燈條格（spec 6.1.2、[D-35]）：true 只用在 Controller 兩側的 local (2,6,0)、(4,6,0)；不是結構判定的條件。舊存檔與玩家放置都是預設的 false。 */
    public static final BooleanProperty STRIP = BooleanProperty.of("strip");
    /** 燈條格的光照（spec 5.4 初值，[D-41]；T7 截圖確認時可調）。一般合金不發光。 */
    private static final int STRIP_LUMINANCE = 7;

    public AdaptiveAlloyBlock(AbstractBlock.Settings settings) {
        super(settings);
        setDefaultState(getDefaultState().with(STRIP, false));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(STRIP);
    }

    /** 依狀態的光照（{@code ModBlocks} 的 luminance）：燈條格發光，一般合金 0。 */
    public static int luminance(BlockState state) {
        return state.get(STRIP) ? STRIP_LUMINANCE : 0;
    }

    /** spec 6.1.7 閘門 1（維度閘門）：平行宇宙與走廊裡回 0（client 與 server 同樣算，連裂痕都不出現）；原版維度照原版（硬度、工具）。 */
    @Override
    protected float calcBlockBreakingDelta(BlockState state, PlayerEntity player, BlockView world, BlockPos pos) {
        return SurvivalMining.gatedBreakingDelta(world, player, super.calcBlockBreakingDelta(state, player, world, pos));
    }

    /** spec 6.1.7「放置」（[D-37]）：只在原版維度放得下（玩家放下的是預設的 {@code strip=false}）；其他維度回 null，server 端對放置者送 {@code m9.place_refused}。 */
    @Override
    public @Nullable BlockState getPlacementState(ItemPlacementContext context) {
        return SurvivalMining.placementAllowed(context) ? getDefaultState() : null;
    }
}
