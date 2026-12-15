package dev.quantumchamber.chamber;

import java.util.function.Function;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;

/**
 * 外裝甲判定（M10 spec 3.1、plan P1）：只讀外裝甲的 553 格（{@link ChamberTierGeometry#armorCells}），夾層與門前通道一律不讀。每格以
 * {@link WorldChamberBlockView#cellOf} 的規則判斷，是外殼格（{@link ChamberCell#BEDROCK}＝基岩或任何狀態的合金）才算，553 格全是才成立。
 * <p>同時記下外裝甲裡有沒有基岩（plan 審查 I-1）：{@link ChamberBlockView} 把基岩和合金都歸成 {@code BEDROCK}，分不出來，所以輸入是讀 {@link BlockState} 的函式。
 * <p>不呼叫 {@link ChamberDetector#validate}：等級 11＝本體 {@code validate} 有效且外裝甲成立，由呼叫端組合；外框範圍是否已載入也由呼叫端先確認（spec 3.1）。
 *
 * @param complete 外裝甲 553 格都是外殼格
 * @param containsBedrock 外裝甲裡至少一格是基岩（不論成立與否）
 */
public record ArmorJudgment(boolean complete, boolean containsBedrock) {
    public static ArmorJudgment judge(Function<BlockPos, BlockState> states, ChamberFrame frame) {
        boolean complete = true;
        boolean containsBedrock = false;
        for (BlockPos pos : ChamberTierGeometry.armorCells(frame)) {
            BlockState state = states.apply(pos);
            if (WorldChamberBlockView.cellOf(state) != ChamberCell.BEDROCK) complete = false;
            if (state.isOf(Blocks.BEDROCK)) containsBedrock = true;
        }
        return new ArmorJudgment(complete, containsBedrock);
    }
}
