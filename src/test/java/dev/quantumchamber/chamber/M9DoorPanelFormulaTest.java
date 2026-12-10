package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 T4（spec 5.2 的位置公式、[D-14]；V18 的公式部分）。期望值由測試自己從世界座標推得（不讀 production 的推導）：門格在 local (x, y, 0)，
 * row＝5−y；col 是這一格在門平面軸上的世界座標，在同一排 5 格中由小到大的名次（0～4）；panel＝1＋row×5＋col。
 */
class M9DoorPanelFormulaTest {
    private static final String NS = "quantumchamber:";
    private static final List<Direction> FACINGS = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    /** frame 的 Controller 位置：任選一個不在原點、各軸正負都有的位置，避免公式碰巧對齊。 */
    private static final BlockPos ANCHOR = new BlockPos(-37, 70, 211);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
    }

    @Test
    void fourFacingsFollowWorldAxisAndAreDistinct() {
        List<Executable> checks = new ArrayList<>();
        for (Direction facing : FACINGS) {
            var frame = new ChamberFrame(ANCHOR, facing);
            Set<Integer> seen = new TreeSet<>();
            for (int y = 1; y <= 5; y++) {
                for (int x = 1; x <= 5; x++) {
                    int expected = 1 + (5 - y) * 5 + worldRank(frame, x, y);
                    int actual = DoorPanels.panel(facing, x, y);
                    int localX = x, localY = y;
                    checks.add(() -> assertEquals(expected, actual, facing + " 的門格 local (" + localX + "," + localY + ",0)"));
                    seen.add(actual);
                }
            }
            checks.add(() -> assertEquals(IntStream.rangeClosed(1, 25).boxed().collect(Collectors.toCollection(TreeSet::new)), seen,
                    facing + "：25 格兩兩不同，恰為 1～25"));
        }
        // 四個朝向中，至少有一個朝向的 col 與 local x 的順序相反（從艙內看 local x 會左右顛倒，研究稿；不依 local x 編號）。
        checks.add(() -> assertTrue(FACINGS.stream().anyMatch(facing -> DoorPanels.panel(facing, 1, 3) != 1 + 2 * 5),
                "至少一個朝向的 local x=1 不在 col 0（公式依世界座標，不依 local x）"));
        assertAll(checks);
    }

    /**
     * 同一面門從南／西看與從北／東看（spec 5.2 的模型規則：南、西面貼 {@code #a}＝tile(row, col)，北、東面貼 {@code #b}＝tile(row, 4−col)）：
     * <ul>
     * <li>依門平面軸的世界座標由小到大排，{@code #a} 的序列與 {@code #b} 的序列互為鏡像；</li>
     * <li>兩側的觀看者由左到右看到的都是 tile(row, 0)～tile(row, 4)（南面的觀看者向北看、左手是西；北面的觀看者向南看、左手是東；
     *     西面的觀看者向東看、左手是北；東面的觀看者向西看、左手是南），整面不鏡像。</li>
     * </ul>
     * 讀 {@code models/block/quantum_bulkhead_cross_<panel>.json} 的 {@code textures.a}、{@code textures.b}。
     */
    @Test
    void southWestAndNorthEastTileOrdersMirror() throws IOException {
        List<Executable> checks = new ArrayList<>();
        for (Direction facing : FACINGS) {
            var frame = new ChamberFrame(ANCHOR, facing);
            var axis = doorAxis(frame);
            for (int y = 1; y <= 5; y++) {
                int row = 5 - y;
                // 依世界座標由小到大排的 5 格（x 是 local x）。
                List<Integer> byWorld = new ArrayList<>(List.of(1, 2, 3, 4, 5));
                int localY = y;
                byWorld.sort((left, right) -> Integer.compare(coordinate(frame, left, localY, axis), coordinate(frame, right, localY, axis)));
                List<String> a = new ArrayList<>(), b = new ArrayList<>();
                for (int x : byWorld) {
                    JsonObject textures = model("quantum_bulkhead_cross_" + DoorPanels.panel(facing, x, y)).getAsJsonObject("textures");
                    a.add(textures.get("a").getAsString());
                    b.add(textures.get("b").getAsString());
                }
                List<String> reversedB = new ArrayList<>(b);
                Collections.reverse(reversedB);
                List<String> wanted = IntStream.range(0, 5).mapToObj(col -> tile(row, col)).toList();
                checks.add(() -> assertEquals(a, reversedB, facing + " row " + row + "：#a 與 #b 依世界座標互為鏡像"));
                // 南／西側的觀看者：左→右是世界座標由小到大（X 軸：西→東；Z 軸：北→南），看到 #a。
                checks.add(() -> assertEquals(wanted, a, facing + " row " + row + "：南或西側由左到右是 tile(row,0)～tile(row,4)"));
                // 北／東側的觀看者：左→右是世界座標由大到小，看到 #b。
                checks.add(() -> assertEquals(wanted, reversedB, facing + " row " + row + "：北或東側由左到右是 tile(row,0)～tile(row,4)"));
            }
        }
        assertAll(checks);
    }

    /** 門格 (x, y) 在同一排 5 格中，依門平面軸世界座標由小到大的名次（0～4）。 */
    private static int worldRank(ChamberFrame frame, int x, int y) {
        var axis = doorAxis(frame);
        int here = coordinate(frame, x, y, axis);
        int rank = 0;
        for (int other = 1; other <= 5; other++) if (coordinate(frame, other, y, axis) < here) rank++;
        return rank;
    }

    /** 門平面軸：同一排 local x＝1 與 5 兩格世界座標不同的那一軸（只用 ChamberGeometry 的 frame 定義，不用 production 的公式）。 */
    private static Direction.Axis doorAxis(ChamberFrame frame) {
        BlockPos first = ChamberGeometry.localToWorld(frame, 1, 3, 0), last = ChamberGeometry.localToWorld(frame, 5, 3, 0);
        return first.getX() != last.getX() ? Direction.Axis.X : Direction.Axis.Z;
    }

    private static int coordinate(ChamberFrame frame, int x, int y, Direction.Axis axis) {
        BlockPos pos = ChamberGeometry.localToWorld(frame, x, y, 0);
        return axis == Direction.Axis.X ? pos.getX() : pos.getZ();
    }

    private static String tile(int row, int col) {
        return NS + "block/quantum_door_cross_" + String.format("%02d", row * 5 + col);
    }

    private static JsonObject model(String name) throws IOException {
        String path = "/assets/quantumchamber/models/block/" + name + ".json";
        try (InputStream stream = M9DoorPanelFormulaTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, "資源不存在：" + path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
