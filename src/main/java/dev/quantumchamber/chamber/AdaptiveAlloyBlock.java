package dev.quantumchamber.chamber;

import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import org.jetbrains.annotations.Nullable;

/**
 * 自適應合金（M9 spec 6.1）：艙的外殼方塊，取代基岩。結構判定把它（不論 {@link #DECO}、{@link #FACING}）當外殼格（{@link WorldChamberBlockView#cellOf}），可以與基岩混用。
 * 設定在 {@code ModBlocks}（spec 6.1.2）。M9 T6（spec 6.1.7）：非原版維度挖不動（{@link #calcBlockBreakingDelta} 回 0）、放不下（{@link #getPlacementState} 回 null，
 * 所有遊戲模式），判斷在 {@link SurvivalMining}。
 * <p>M9 T6A（spec 文末「修訂（2026-12-11，使用者第 37～40 題）」的 R-2、R-4，[D-45]、[D-47]）：依位置的裝飾是方塊狀態 {@link #DECO}（種類）與 {@link #FACING}（上色面的朝向），
 * 取代 T5 的 {@code strip}；種類與位置表在 {@link ShellTargets}，只由外殼轉換、投影寫入與走廊入口艙寫出。舊存檔與帶 {@code strip} 的 NBT 讀成預設的 {@code deco=0}、
 * {@code facing=north}（不認得的屬性被略過）；玩家放下的也是預設狀態，掉落表只掉物品，所以玩家放不出裝飾。
 */
public final class AdaptiveAlloyBlock extends Block {
    /**
     * 裝飾種類（原版 {@code IntProperty}，[D-16]）：0 一般合金；正面 1 Controller 燈條、2 門框直燈條、3 門框燈點；地板 4 十字光、5 中心；內壁 6 紫光柱、7 青色通風口、8 機櫃格柵；
     * 9 天花板核心（修訂 R-3）。不是結構判定的條件。
     */
    public static final IntProperty DECO = IntProperty.of("deco", 0, 9);
    /** 上色面的朝向（原版 {@code HORIZONTAL_FACING}）；意義依種類而定，一般合金、地板中心、天花板核心固定 north（修訂 R-2、R-3）。 */
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
    /**
     * 依 {@code deco} 的光照（修訂 R-4 初值，[D-47]；T7 截圖確認時可調）：燈條、燈點、光線、光柱、光核 7（同 v1.3 燈條，[D-41]），一般合金、通風口、格柵 0。不看 {@code facing}。
     * 長度必須等於 {@link #DECO} 的值數。
     */
    private static final int[] DECO_LUMINANCE = {0, 7, 7, 7, 7, 7, 7, 0, 0, 7};

    static {
        if (DECO_LUMINANCE.length != DECO.getValues().size())
            throw new IllegalStateException("DECO_LUMINANCE 的長度 " + DECO_LUMINANCE.length + " 必須等於 deco 的值數 " + DECO.getValues().size());
    }

    public AdaptiveAlloyBlock(AbstractBlock.Settings settings) {
        super(settings);
        setDefaultState(getDefaultState().with(DECO, 0).with(FACING, Direction.NORTH));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(DECO, FACING);
    }

    /** 依狀態的光照（{@code ModBlocks} 的 luminance）：只看 {@code deco}。 */
    public static int luminance(BlockState state) {
        return DECO_LUMINANCE[state.get(DECO)];
    }

    /** spec 6.1.7 閘門 1（維度閘門）：平行宇宙與走廊裡回 0（client 與 server 同樣算，連裂痕都不出現）；原版維度照原版（硬度、工具）。 */
    @Override
    protected float calcBlockBreakingDelta(BlockState state, PlayerEntity player, BlockView world, BlockPos pos) {
        return SurvivalMining.gatedBreakingDelta(world, player, super.calcBlockBreakingDelta(state, player, world, pos));
    }

    /**
     * spec 6.1.7「放置」（[D-37]）：只在原版維度放得下（玩家放下的是預設的 {@code deco=0}、{@code facing=north}，不依玩家朝向設 {@code facing}；修訂 R-9）；其他維度回 null，
     * server 端對放置者送 {@code m9.place_refused}。
     */
    @Override
    public @Nullable BlockState getPlacementState(ItemPlacementContext context) {
        return SurvivalMining.placementAllowed(context) ? getDefaultState() : null;
    }
}
