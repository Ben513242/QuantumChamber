package dev.quantumchamber.chamber;

import java.util.Objects;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * M10 P3a 天然基岩層（使用者 2026-12-15「照建議修，連 M9 內壁一起」；原文與 controller 讀法在 M10 note 的「天然基岩層裁示」節）：世界生成基岩所在的高度。
 * 外殼轉換（{@link ShellTargets#convert}）與外裝甲轉換（{@link ArmorConversion#convert}）都跳過這些高度的基岩，讓它們維持基岩：「OFF 且已核對」時生存玩家挖得動合金
 * （{@code SurvivalMining.permits}），轉成合金就能挖穿主世界最底層或打穿地獄頂。
 * <ul>
 * <li>每個維度最底下 {@value #BOTTOM_LAYERS} 層：{@code bottomY}～{@code bottomY+4}。</li>
 * <li>地獄（{@link World#NETHER}）另加 y={@value #NETHER_ROOF_MIN_Y}～{@value #NETHER_ROOF_MAX_Y}（地獄頂）。</li>
 * <li>終界（{@link World#END}）：任何高度的基岩都算（小收尾 1.3.2，使用者 2026-12-19 裁示第 2 題；原文在小收尾 note 的 Step0，規則在小收尾 spec 3.2）。
 * 終界的基岩只有出口傳送門、折躍門與黑曜石柱頂這些結構，轉成合金再挖走會壞掉結構、白拿合金。已經轉成合金的格不會轉回；只認原版終界，資料包自訂的維度不在範圍內。</li>
 * </ul>
 * 只是高度判定，不讀方塊；{@code ChamberDetector.validate} 與外裝甲判定不看這裡，基岩照樣算數（在終界用基岩蓋的艙照樣成立、能用，只是這些格維持基岩外觀）。
 */
public final class NaturalBedrockLayers {
    /** 每個維度最底下算天然基岩層的層數。 */
    public static final int BOTTOM_LAYERS = 5;
    /** 地獄頂基岩層的最低 y。 */
    public static final int NETHER_ROOF_MIN_Y = 123;
    /** 地獄頂基岩層的最高 y。 */
    public static final int NETHER_ROOF_MAX_Y = 127;

    private NaturalBedrockLayers() {
    }

    /**
     * 純判定（不依賴世界物件）：高度 {@code y} 在不在天然基岩層。
     *
     * @param y 方塊的 y
     * @param bottomY 所在世界的最低 y（{@code World.getBottomY()}）
     * @param nether 所在世界是地獄（{@link World#NETHER}）
     * @param end 所在世界是終界（{@link World#END}）：任何高度都算
     */
    public static boolean contains(int y, int bottomY, boolean nether, boolean end) {
        if (end) return true;
        if (y >= bottomY && y <= bottomY + BOTTOM_LAYERS - 1) return true;
        return nether && y >= NETHER_ROOF_MIN_Y && y <= NETHER_ROOF_MAX_Y;
    }

    /** {@code world} 的 {@code pos} 在不在天然基岩層（{@link #contains(int, int, boolean, boolean)} 的便利版本）。 */
    public static boolean contains(World world, BlockPos pos) {
        Objects.requireNonNull(world, "world"); Objects.requireNonNull(pos, "pos");
        return contains(pos.getY(), world.getBottomY(), World.NETHER.equals(world.getRegistryKey()), World.END.equals(world.getRegistryKey()));
    }
}
