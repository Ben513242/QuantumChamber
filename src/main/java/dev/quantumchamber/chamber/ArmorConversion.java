package dev.quantumchamber.chamber;

import dev.quantumchamber.registry.ModBlocks;
import java.util.Objects;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * M10 外裝甲轉換（spec 4.1、[D-5]、plan P-2）：把高階艙外裝甲 553 格（{@link ChamberTierGeometry#armorCells}）裡的基岩寫成素面合金
 * {@code ModBlocks.ADAPTIVE_ALLOY.getDefaultState()}（deco=0、facing=north）。
 * <ul>
 * <li>只換目前是基岩的格；已是合金（任何狀態）的格不改，其他方塊（含空氣）也不碰、不補缺格。夾層與門前通道不讀不寫。</li>
 * <li>M10 P3a：天然基岩層（{@link NaturalBedrockLayers}：每個維度最底下 5 層、地獄 y=123～127、終界任何高度）的基岩不轉，維持基岩（不然「OFF 且已核對」時生存玩家挖得穿
 *     世界屏障）；已轉成合金的不轉回基岩。外裝甲判定不看這裡，基岩照樣算外裝甲格。</li>
 * <li>全部在 {@link ChamberProtectionService#authorizedMutation} 內以 {@link DoorPanels#FLAGS} 寫：不通知鄰格、不做形狀更新，所以夾層裡貼著外裝甲的紅石與 observer
 *     不會因此觸發（同 M9 外殼轉換）。</li>
 * <li>不寫合金的 {@code DECO}、不經 {@code ShellTargets}，{@code M9AppearanceWriteGuardTest} 的「外殼轉換恰一處寫入」不受影響（spec 4.1、[D-5]）。</li>
 * </ul>
 * 誰在什麼條件下轉換見 {@code ChamberPowerCoordinator.refreshNow}（內壁轉換的全部條件，而且這次刷新的登記等級判定得到 ADVANCED、判定時外裝甲裡有基岩；
 * {@code ChamberTierJudgment.Outcome.convertsArmor}）。
 */
public final class ArmorConversion {
    private ArmorConversion() {
    }

    /**
     * 把 {@code frame} 這座艙外裝甲裡的基岩轉成素面合金，回傳寫了幾格（0＝沒有要轉的基岩）。呼叫端確認條件與外框範圍已載入之後，在 server thread 呼叫：這個方法本身不檢查載入
     * （讀寫的都是已載入的格，不會載入 chunk）。冪等；不寫 registry、journal、ledger。寫到一半丟出時已寫的格留著：外裝甲是基岩與合金混合，判定照樣成立（spec 3.1），
     * 下一次呼叫補完。天然基岩層（{@link NaturalBedrockLayers}）的基岩跳過、不算寫入，所以這種艙轉好之後再呼叫也回 0。
     */
    public static int convert(ServerWorld world, ChamberFrame frame) {
        Objects.requireNonNull(world, "world"); Objects.requireNonNull(frame, "frame");
        var alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        int[] written = {0};
        ChamberProtectionService.get().authorizedMutation(() -> {
            for (BlockPos pos : ChamberTierGeometry.armorCells(frame)) {
                if (!world.getBlockState(pos).isOf(Blocks.BEDROCK) || NaturalBedrockLayers.contains(world, pos)) continue;
                if (world.setBlockState(pos, alloy, DoorPanels.FLAGS)) written[0]++;
            }
        });
        return written[0];
    }
}
