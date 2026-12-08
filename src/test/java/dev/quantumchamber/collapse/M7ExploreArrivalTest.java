package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M8 T12A（spec 修訂 R-3 V23 的 JUnit）：投影艙第一次出現時，把死者的東西移進 interior 的位置（{@link ProjectionArrival#inside}，純函式），以及死亡訊息在兩份語言檔的字句。
 * 實體的寬高以字面值寫出（不讀 registry）；bbox 照原版 {@code EntityDimensions.getBoxAt} 先以 float 算半寬。
 */
class M7ExploreArrivalTest {
    /** 物品（{@code EntityType.ITEM} 0.25×0.25）與鸚鵡（{@code EntityType.PARROT} 0.5×0.9）的寬、高。 */
    private static final float[][] SIZES = {{0.25f, 0.25f}, {0.5f, 0.9f}};
    /**
     * 7×7×7 的 local 連續座標（各軸 0～7，{@link ChamberSpaceCoordinates#position}）中的腳的位置：四個角落、側牆（死者站在牆那一格的外側那一半）、門框、屋頂，以及範圍外 1 格
     * （六個方向）。
     */
    private static final double[][] POINTS = {
            {0.05, 0.0, 0.05}, {6.95, 6.6, 6.95}, {0.05, 6.6, 6.95}, {6.95, 0.0, 0.05},
            {0.35, 1.0, 3.5}, {6.65, 2.0, 3.5},
            {3.5, 2.0, 0.2}, {1.2, 3.0, 0.5}, {5.8, 5.5, 0.1},
            {3.5, 6.5, 3.5},
            {-1.0, 1.0, 3.5}, {8.0, 1.0, 3.5}, {3.5, 1.0, -1.0}, {3.5, 1.0, 8.0}, {3.5, -1.0, 3.5}, {3.5, 8.0, 3.5}};

    /** 四個朝向、兩種大小：每一點移進之後 bbox 都完整在 interior 內；已經完整在 interior 內的不動。 */
    @Test void dropsMoveInsideForEveryFacing() {
        var checks = new ArrayList<Executable>();
        for (var facing : List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)) {
            var frame = new ChamberFrame(new BlockPos(100, 64, -200), facing);
            var interior = ChamberGeometry.interiorBox(frame);
            for (var size : SIZES) {
                for (var local : POINTS) {
                    var from = ChamberSpaceCoordinates.position(frame, local[0], local[1], local[2]);
                    var to = ProjectionArrival.inside(interior, from, size[0], size[1]);
                    checks.add(() -> assertTrue(within(interior, box(to, size[0], size[1])), () -> "ARRIVAL_NOT_INSIDE " + facing + " size=" + Arrays.toString(size)
                            + " local=" + Arrays.toString(local) + " from=" + from + " to=" + to + " bbox=" + box(to, size[0], size[1]) + " interior=" + interior));
                }
                var kept = ChamberSpaceCoordinates.position(frame, 3.5, 2.0, 3.5);
                checks.add(() -> assertEquals(kept, ProjectionArrival.inside(interior, kept, size[0], size[1]), () -> "ARRIVAL_MOVED_WHILE_INSIDE " + facing + " size=" + Arrays.toString(size)));
            }
        }
        assertAll(checks);
    }

    /** 死亡訊息（spec 修訂 R-1 第 5 點）：key 以字面值斷言；zh_tw 逐字，兩份都帶玩家名稱的參數 {@code %1$s}；兩份語言檔的 key 集合相同。 */
    @Test void deathMessageInBothLocales() throws Exception {
        var key = "death.attack.quantumchamber.projection";
        var zh = lang("zh_tw");
        var en = lang("en_us");
        assertAll(
                () -> assertEquals(key, ProjectionArrival.DEATH_MESSAGE, "ARRIVAL_DEATH_KEY：死亡訊息的 key"),
                () -> assertTrue(zh.has(key) && zh.get(key).getAsString().equals("%1$s 被憑空出現的投影艙壓死了"), () -> "ARRIVAL_DEATH_TEXT：zh_tw 逐字：" + zh.get(key)),
                () -> assertTrue(en.has(key) && en.get(key).getAsString().contains("%1$s"), () -> "ARRIVAL_DEATH_TEXT：en_us 帶 %1$s：" + en.get(key)),
                () -> assertEquals(zh.keySet(), en.keySet(), "兩個語言檔的 key 集合相同"));
    }

    /** 腳在 {@code feet}、寬 {@code width}、高 {@code height} 的 bbox（照原版先以 float 算半寬）。 */
    private static Box box(Vec3d feet, float width, float height) {
        float half = width / 2.0F;
        return new Box(feet.x - half, feet.y, feet.z - half, feet.x + half, feet.y + height, feet.z + half);
    }

    private static boolean within(Box outer, Box inner) {
        return outer.minX <= inner.minX && inner.maxX <= outer.maxX && outer.minY <= inner.minY && inner.maxY <= outer.maxY && outer.minZ <= inner.minZ && inner.maxZ <= outer.maxZ;
    }

    private static JsonObject lang(String name) throws Exception {
        try (var stream = ProjectionArrival.class.getResourceAsStream("/assets/quantumchamber/lang/" + name + ".json")) {
            assertNotNull(stream, "語言檔不在 classpath：" + name);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
