package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M10 P3a 天然基岩層的高度判定（{@link NaturalBedrockLayers#contains(int, int, boolean, boolean)}，純函式）邊界。外殼轉換與外裝甲轉換以它決定哪些基岩不轉；邊界錯一格時，
 * 最底層或地獄頂的基岩會被轉成合金，「OFF 且已核對」時生存玩家就挖得穿世界屏障（或反過來，不該留的基岩被留下）。
 */
class NaturalBedrockLayersTest {
    /** 主世界（bottomY=−64）：−64～−60 是，−59 不是；地獄頂的高度在主世界不算。 */
    @Test
    void overworldBottomFiveLayers() {
        assertLayers(-64, false, List.of(-64, -60), List.of(-65, -59, 0, 123, 127));
    }

    /** 地獄（bottomY=0）：0～4 是、5 不是；122 不是、123～127 是、128 不是。 */
    @Test
    void netherBottomAndRoof() {
        assertLayers(0, true, List.of(0, 4, 123, 127), List.of(-1, 5, 122, 128));
    }

    /**
     * 終界（bottomY=0）：任何高度都是（小收尾 spec 3.2）。防的風險：出口傳送門（約 y=60～64）、折躍門、黑曜石柱頂的基岩被轉成合金，生存玩家挖走之後結構壞掉、白拿合金。
     * 涵蓋最底層、底層以上、出口傳送門附近、建築上限（y=255）與範圍外的 −1、256。
     */
    @Test
    void endAnyHeight() {
        assertLayers(0, false, true, List.of(0, 4, 5, 60, 61, 62, 63, 64, 123, 127, 255, -1, 256), List.of());
    }

    private static void assertLayers(int bottomY, boolean nether, List<Integer> inside, List<Integer> outside) {
        assertLayers(bottomY, nether, false, inside, outside);
    }

    private static void assertLayers(int bottomY, boolean nether, boolean end, List<Integer> inside, List<Integer> outside) {
        List<Executable> checks = new ArrayList<>();
        for (int y : inside) checks.add(() -> assertEquals(true, NaturalBedrockLayers.contains(y, bottomY, nether, end),
                "bottomY=" + bottomY + "、nether=" + nether + "、end=" + end + "：y=" + y + " 在天然基岩層"));
        for (int y : outside) checks.add(() -> assertEquals(false, NaturalBedrockLayers.contains(y, bottomY, nether, end),
                "bottomY=" + bottomY + "、nether=" + nether + "、end=" + end + "：y=" + y + " 不在天然基岩層"));
        assertAll(checks);
    }
}
