package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.collapse.OutsideForecast.Forecast;
import dev.quantumchamber.collapse.OutsideForecast.Kind;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntConsumer;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.fluid.Fluids;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.math.BlockPos;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * 1.8.0 S3 門外預報：每一種地形、五欄合併的順序、受傷與摔死的邊界、看的位置，以及兩份語言檔的字句。防的風險：預報說錯，害人走進岩漿或摔死；預報出錯時通道打不開。
 * 實際送給誰、送幾則由 GameTest 看（{@code M5UniversePassageGameTests}、{@code M7HomeEntryTripGameTests}）。
 */
class OutsideForecastTest {
    private static final int BOTTOM = -60;
    private static BlockState STONE, LAVA, WATER;

    @BeforeAll static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        // 液體的 tag 平常由資料包載入；內容照原版。
        Registries.FLUID.populateTags(Map.of(
                FluidTags.LAVA, List.of(Registries.FLUID.getEntry(Fluids.LAVA), Registries.FLUID.getEntry(Fluids.FLOWING_LAVA)),
                FluidTags.WATER, List.of(Registries.FLUID.getEntry(Fluids.WATER), Registries.FLUID.getEntry(Fluids.FLOWING_WATER))));
        STONE = Blocks.STONE.getDefaultState();
        LAVA = Blocks.LAVA.getDefaultState();
        WATER = Blocks.WATER.getDefaultState();
    }

    /** 門外的地形；沒有放的格是空氣。 */
    private static final class Terrain implements OutsideForecast.Cells {
        final Map<BlockPos, BlockState> cells = new HashMap<>();
        int z = -1;

        Terrain at(int x, int y, BlockState state) { cells.put(new BlockPos(x, y, z), state); return this; }
        Terrain row(int y, BlockState state) { for (int x = 1; x <= 5; x++) at(x, y, state); return this; }
        /** 沒有放過方塊的欄是平地；要看懸空時把那一欄放成空氣。 */
        @Override public BlockState at(int x, int y, int z) {
            var placed = cells.get(new BlockPos(x, y, z));
            if (placed != null) return placed;
            return y == 0 && cells.keySet().stream().noneMatch(pos -> pos.getX() == x && pos.getZ() == z) ? STONE : Blocks.AIR.getDefaultState();
        }
        Forecast read() { return read(ChamberTier.STANDARD); }
        Forecast read(ChamberTier tier) { return OutsideForecast.read(tier, this, BOTTOM).orElseThrow(); }
    }

    /** 緊貼門外的那一排是懸空，往外與兩側是平地。 */
    private static Terrain terrain() { return new Terrain().row(0, Blocks.AIR.getDefaultState()); }
    private static Terrain ground() { return terrain().row(0, STONE); }
    private static Forecast of(Kind kind) { return new Forecast(kind, 0); }

    @Test void levelGroundIsClear() {
        assertEquals(of(Kind.CLEAR), ground().read());
        assertEquals(of(Kind.CLEAR), ground().row(1, STONE).read(), "只有腳的高度有方塊，跳得上去");
        assertEquals(of(Kind.CLEAR), ground().row(-1, LAVA).read(), "地面下的岩漿碰不到");
        assertEquals(of(Kind.CLEAR), ground().row(1, Blocks.SHORT_GRASS.getDefaultState()).row(2, Blocks.TORCH.getDefaultState()).read(), "沒有碰撞箱的方塊不擋路");
    }

    @Test void lavaAtWalkingHeightOrAtTheEndOfTheFall() {
        for (int y = 1; y <= 3; y++) assertEquals(of(Kind.LAVA), ground().at(4, y, LAVA).read(), "走得出去的高度有岩漿：y=" + y);
        assertEquals(of(Kind.LAVA), ground().at(2, 0, LAVA).read(), "門檻高度的岩漿");
        assertEquals(of(Kind.LAVA), ground().at(2, 0, Blocks.AIR.getDefaultState()).at(2, -40, LAVA).read(), "掉下去第一個碰到的是岩漿");
        assertEquals(of(Kind.LAVA), ground().row(2, STONE).at(3, 1, LAVA).read(), "全部擋住，但挖開就是岩漿");
    }

    @Test void nothingBelowIsTheVoid() {
        assertEquals(of(Kind.VOID), terrain().read());
        assertEquals(of(Kind.VOID), ground().at(5, 0, Blocks.AIR.getDefaultState()).read(), "只有一欄沒有地面");
        assertEquals(new Forecast(Kind.DEADLY_FALL, -BOTTOM), terrain().row(BOTTOM, STONE).read(), "世界最底下那一格也算地面");
    }

    /** 原版從 4 格起受傷，23 格摔死；離地的格數不足一格的算一格。 */
    @Test void fallsHurtFromFourBlocksAndKillFromTwentyThree() {
        assertEquals(of(Kind.CLEAR), terrain().row(-3, STONE).read(), "離地 3 格不受傷");
        assertEquals(new Forecast(Kind.FALL, 4), terrain().row(-4, STONE).read());
        assertEquals(new Forecast(Kind.FALL, 22), terrain().row(-22, STONE).read());
        assertEquals(new Forecast(Kind.DEADLY_FALL, 23), terrain().row(-23, STONE).read());
        var slab = Blocks.STONE_SLAB.getDefaultState();
        assertEquals(new Forecast(Kind.FALL, 4), terrain().row(-3, slab).read(), "半磚離地 3.5 格，會受傷");
        assertEquals(new Forecast(Kind.DEADLY_FALL, 23), terrain().row(-22, slab).read(), "半磚離地 22.5 格，會摔死");
        assertEquals(new Forecast(Kind.FALL, 9), ground().at(1, 0, Blocks.AIR.getDefaultState()).at(1, -5, STONE).at(3, 0, Blocks.AIR.getDefaultState()).at(3, -9, STONE).read(),
                "取最深的一欄");
    }

    @Test void waterAtTheHeadOrBelow() {
        assertEquals(of(Kind.UNDERWATER), ground().row(1, WATER).row(2, WATER).read());
        assertEquals(of(Kind.WATER), ground().row(1, WATER).read(), "只到腳");
        assertEquals(of(Kind.WATER), terrain().row(-3, WATER).read());
        assertEquals(new Forecast(Kind.HIGH_WATER, 4), terrain().row(-4, WATER).read(), "掉下去的時間夠走過水面，要說有多高");
        assertEquals(new Forecast(Kind.HIGH_WATER, 30), terrain().row(-30, Blocks.STONE_SLAB.getDefaultState().with(Properties.WATERLOGGED, true)).read(), "含水的半磚：先碰到水");
        assertEquals(new Forecast(Kind.DEADLY_FALL, 30), terrain().row(-30, Blocks.OAK_LEAVES.getDefaultState().with(Properties.WATERLOGGED, true)).read(), "含水的樹葉踩得到，水碰不到");
    }

    @Test void blockedOnlyWhenEveryColumnIs() {
        assertEquals(of(Kind.BLOCKED), ground().row(2, STONE).read(), "頭的高度有方塊");
        assertEquals(of(Kind.BLOCKED), ground().row(1, STONE).row(3, STONE).read(), "要跳上去，但上面也有方塊");
        assertEquals(of(Kind.CLEAR), ground().row(2, STONE).at(3, 2, Blocks.AIR.getDefaultState()).read(), "有一欄走得出去");
        assertEquals(of(Kind.BLOCKED), terrain().row(2, STONE).read(), "擋住的欄不看下面");
    }

    /** 每兩種混在一起（一欄是甲、四欄是乙）都取危險的那一種；只擋住一部分時，看沒擋住的那幾欄。 */
    @Test void theMostDangerousColumnWins() {
        Map<Kind, IntConsumer> columns = new HashMap<>();
        var mixed = new Terrain[1];
        columns.put(Kind.LAVA, x -> mixed[0].at(x, 0, LAVA));
        columns.put(Kind.VOID, x -> { });
        columns.put(Kind.DEADLY_FALL, x -> mixed[0].at(x, -30, STONE));
        columns.put(Kind.FALL, x -> mixed[0].at(x, -10, STONE));
        columns.put(Kind.UNDERWATER, x -> mixed[0].at(x, 0, STONE).at(x, 1, WATER).at(x, 2, WATER));
        columns.put(Kind.BLOCKED, x -> mixed[0].at(x, 0, STONE).at(x, 2, STONE));
        columns.put(Kind.HIGH_WATER, x -> mixed[0].at(x, -8, WATER));
        columns.put(Kind.WATER, x -> mixed[0].at(x, 0, WATER));
        columns.put(Kind.CLEAR, x -> mixed[0].at(x, 0, STONE));
        var order = List.of(Kind.LAVA, Kind.VOID, Kind.DEADLY_FALL, Kind.FALL, Kind.UNDERWATER, Kind.HIGH_WATER, Kind.WATER, Kind.CLEAR);
        for (var one : Kind.values()) for (var others : Kind.values()) {
            mixed[0] = terrain();
            for (int x = 1; x <= 5; x++) columns.get(x == 4 ? one : others).accept(x);
            var expected = one == Kind.BLOCKED ? others : others == Kind.BLOCKED ? one : order.indexOf(one) < order.indexOf(others) ? one : others;
            assertEquals(expected, mixed[0].read().kind(), "一欄 " + one + "、四欄 " + others);
        }
    }

    /** 走出膜之後停不住：往外三格、左右各多一欄裡的岩漿、虛空與落差都要說。 */
    @Test void dangersWithinThreeBlocksCount() {
        for (int z = -3; z < 0; z++) for (int x : new int[] {0, 3, 6}) {
            var where = "x=" + x + " z=" + z;
            assertEquals(of(Kind.LAVA), beyond(x, z).at(x, 0, LAVA).read(), where);
            assertEquals(of(Kind.VOID), beyond(x, z).at(x, 0, Blocks.AIR.getDefaultState()).read(), where);
            assertEquals(new Forecast(Kind.DEADLY_FALL, 30), beyond(x, z).at(x, -30, STONE).read(), where);
            assertEquals(new Forecast(Kind.FALL, 6), beyond(x, z).at(x, -6, STONE).read(), where);
        }
        assertEquals(of(Kind.CLEAR), beyond(3, -2).at(3, 0, WATER).read(), "一步之外的水窪不危險");
        assertEquals(of(Kind.CLEAR), beyond(3, -3).row(0, STONE).row(1, STONE).row(2, STONE).read(), "前面是上坡或牆，門口仍走得出去");
        assertEquals(of(Kind.CLEAR), beyond(3, -4).at(3, 1, LAVA).read(), "三格以外不看");
        var walled = ground().row(2, STONE);
        walled.z = -2;
        assertEquals(of(Kind.BLOCKED), walled.at(3, -30, STONE).read(), "門口整排擋住時，後面的落差掉不下去");
        assertEquals(of(Kind.LAVA), walled.at(4, 1, LAVA).read(), "挖開就會碰到的岩漿要先說");
    }

    /** 只有 {@code (x, z)} 這一欄沒有地面，其他都是平地；之後放的方塊都在這一排。 */
    private static Terrain beyond(int x, int z) {
        var terrain = ground();
        terrain.z = z;
        return terrain.at(x, 0, Blocks.AIR.getDefaultState());
    }

    /** 高階艙門口的狀況看外裝甲外面的第一格；門前通道地面低 2 格是正常的，但通道裡的岩漿要說（再訪時不會清掉）。 */
    @Test void advancedChamberLooksBeyondTheArmorAndIntoTheDoorway() {
        var outside = new Terrain();
        for (int z = -2; z < 0; z++) for (int x = 0; x <= 6; x++) { outside.z = z; outside.at(x, -2, STONE); }
        assertEquals(of(Kind.CLEAR), outside.read(ChamberTier.ADVANCED));
        outside.z = -3;
        outside.row(2, STONE);
        assertEquals(of(Kind.BLOCKED), outside.read(ChamberTier.ADVANCED));
        outside.z = -1;
        assertEquals(of(Kind.LAVA), outside.at(5, -1, LAVA).read(ChamberTier.ADVANCED));
    }

    /** 落在朝上的石筍尖上，原版傷害是（落差－1）的兩倍：離地 11 格就摔死。 */
    @Test void stalagmitesHurtMore() {
        var spike = Blocks.POINTED_DRIPSTONE.getDefaultState();
        assertEquals(of(Kind.CLEAR), terrain().row(0, spike).read());
        assertEquals(new Forecast(Kind.FALL, 3), terrain().row(-2, spike).read());
        assertEquals(new Forecast(Kind.FALL, 10), terrain().row(-9, spike).read());
        assertEquals(new Forecast(Kind.DEADLY_FALL, 11), terrain().row(-10, spike).read());
    }

    @Test void nothingIsSaidWhenAColumnIsNotLoaded() {
        var ground = ground();
        for (int column = 0; column < 21; column++) {
            int goneX = column % 7, goneZ = -1 - column / 7;
            assertEquals(Optional.empty(), OutsideForecast.read(ChamberTier.STANDARD, (x, y, z) -> x == goneX && z == goneZ ? null : ground.at(x, y, z), BOTTOM));
        }
    }

    /** 讀取或送出失敗都不丟出來（通道已經打開，後面還有提示音），也不記 WARN。 */
    @Test void failuresNeverReachThePassage() {
        try (var logs = new CollapseLogCapture()) {
            var chat = new ArrayList<Text>();
            OutsideForecast.announce(() -> { throw new IllegalStateException("受控的讀取失敗"); }, chat::add);
            OutsideForecast.announce(Optional::empty, chat::add);
            assertEquals(List.of(), chat);
            OutsideForecast.announce(() -> Optional.of(of(Kind.CLEAR)), text -> { throw new IllegalStateException("受控的送出失敗"); });
            OutsideForecast.announce(() -> Optional.of(of(Kind.CLEAR)), chat::add);
            assertEquals(1, chat.size(), "之後照常送出");
            assertEquals(0, logs.count(Level.WARN) + logs.count(Level.ERROR));
        }
    }

    /** 玩家看到的字句逐字等於設計 S3 的表；而且 {@code message.quantumchamber.outside.*} 恰是這九個 key。 */
    @Test void messagesMatchTheDesignInBothLanguages() throws Exception {
        var rows = List.of(
                new Row(of(Kind.LAVA), "門外預報：有岩漿，不要直接走出去。", "Outside the door: lava. Do not walk straight out."),
                new Row(of(Kind.VOID), "門外預報：有地方下面沒有地面，會掉進虛空。", "Outside the door: a spot with no ground below. You could fall into the void."),
                new Row(new Forecast(Kind.DEADLY_FALL, 40), "門外預報：有懸空的地方，離地約 40 格，沒有防護會摔死。", "Outside the door: a drop of about 40 blocks. It will kill you without protection."),
                new Row(new Forecast(Kind.FALL, 7), "門外預報：有懸空的地方，離地約 7 格，掉下去會受傷。", "Outside the door: a drop of about 7 blocks. Falling will hurt you."),
                new Row(of(Kind.UNDERWATER), "門外預報：在水裡，走出去要憋氣。", "Outside the door: underwater. Hold your breath when you walk out."),
                new Row(of(Kind.BLOCKED), "門外預報：被方塊擋住，要挖開才走得出去。", "Outside the door: blocked. You will have to dig your way out."),
                new Row(new Forecast(Kind.HIGH_WATER, 9), "門外預報：懸空，下面約 9 格是水。", "Outside the door: a drop of about 9 blocks into water."),
                new Row(of(Kind.WATER), "門外預報：下面是水。", "Outside the door: water below."),
                new Row(of(Kind.CLEAR), "門外預報：門口三格內沒看到危險，可以走出去。", "Outside the door: no danger seen within three blocks."));
        assertEquals(Arrays.asList(Kind.values()), rows.stream().map(row -> row.forecast().kind()).toList(), "每一種都有字句");
        for (var language : List.of("zh_tw", "en_us")) {
            try (var stream = OutsideForecastTest.class.getResourceAsStream("/assets/quantumchamber/lang/" + language + ".json");
                    var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                var lang = JsonParser.parseReader(reader).getAsJsonObject();
                var keys = new HashSet<String>();
                for (var row : rows) {
                    var content = assertInstanceOf(TranslatableTextContent.class, row.forecast().text().getContent());
                    keys.add(content.getKey());
                    assertTrue(lang.has(content.getKey()), () -> language + " 缺 " + content.getKey());
                    assertEquals(language.equals("zh_tw") ? row.zh() : row.en(), lang.get(content.getKey()).getAsString().formatted(content.getArgs()));
                }
                assertEquals(keys, new HashSet<>(lang.keySet().stream().filter(key -> key.startsWith(OutsideForecast.PREFIX)).toList()), language + " 沒有多餘的 key");
            }
        }
    }

    private record Row(Forecast forecast, String zh, String en) { }
}
