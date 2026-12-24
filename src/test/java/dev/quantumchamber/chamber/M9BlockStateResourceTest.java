package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.quantumchamber.registry.ModBlocks;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.state.property.Property;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 T1（spec 5.2～5.5、7.3；V18 的結構與資源部分）：三種方塊的狀態數、沒有新屬性的舊 NBT 解碼、blockstate 對到 spec 5.5 規定的模型、
 * 模型與材質都存在而且材質是 16×16，以及光照的關係（plan [P-5]：T7 之前只斷言關係，精確值在 T7 使用者確認之後由 {@code M9LightLevelTest} 斷言）。
 */
class M9BlockStateResourceTest {
    private static final String NS = "quantumchamber:";
    /** lamp 0～5 對到的模型（spec 5.5：lamp 0 沿用既有路徑 {@code chamber_controller}）。 */
    private static final List<String> LAMP_MODELS = List.of("chamber_controller", "chamber_controller_idle", "chamber_controller_ready",
            "chamber_controller_active", "chamber_controller_passage", "chamber_controller_dead");
    /** lamp 0～5 的燈條材質名（spec 5.5）。 */
    private static final List<String> LAMP_TEXTURES = List.of("off", "idle", "ready", "active", "passage", "dead");
    private static final Map<Direction, Integer> FACING_Y = Map.of(Direction.NORTH, 0, Direction.EAST, 90, Direction.SOUTH, 180, Direction.WEST, 270);
    /** 合金 deco 1～9 的名稱（spec 文末修訂 R-3、R-4；模型與材質是 {@code adaptive_alloy_<名稱>}）；index 0（一般合金）不用。 */
    private static final List<String> DECO_NAMES = List.of("", "strip", "frame_strip", "frame_dot", "floor_cross", "floor_core", "wall_pillar", "wall_vent",
            "wall_grille", "ceiling_core");
    /** 發光的裝飾種類（修訂 R-4：燈條、燈點、光線、光柱、光核；通風口與格柵不發光）。 */
    private static final Set<Integer> LIT_DECO = Set.of(1, 2, 3, 4, 5, 6, 9);
    /** 十字上的 9 個 panel（row 或 col 是 2；spec 5.4）。明列，不與 production 用同一個公式推導（審查 T1 Q-M4）。 */
    private static final Set<Integer> CROSS_PANELS = Set.of(3, 8, 11, 12, 13, 14, 15, 18, 23);
    /** 原版 1.21 的 vanilla 模型 id 省略 namespace 時是 {@code minecraft}。 */
    private static final String MINECRAFT = "minecraft:";
    /**
     * 測試的 classpath 沒有原版的模型檔。本 mod 模型的 parent 鏈用到的三個原版模型，只取與材質解析有關的 parent、textures 與 elements 的面材質，
     * 照 1.21 client jar 的 {@code assets/minecraft/models/block/{block,cube,cube_all}.json}（{@code block.json} 只有 gui_light 與 display）。其他原版模型
     * 出現在 parent 鏈時照樣算缺模型。
     */
    private static final Map<String, String> VANILLA_MODELS = Map.of(
            MINECRAFT + "block/block", "{}",
            MINECRAFT + "block/cube", "{\"parent\":\"block/block\",\"elements\":[{\"faces\":{\"down\":{\"texture\":\"#down\"},\"up\":{\"texture\":\"#up\"},"
                    + "\"north\":{\"texture\":\"#north\"},\"south\":{\"texture\":\"#south\"},\"west\":{\"texture\":\"#west\"},\"east\":{\"texture\":\"#east\"}}}]}",
            MINECRAFT + "block/cube_all", "{\"parent\":\"block/cube\",\"textures\":{\"particle\":\"#all\",\"down\":\"#all\",\"up\":\"#all\",\"north\":\"#all\","
                    + "\"east\":\"#all\",\"south\":\"#all\",\"west\":\"#all\"}}");

    @BeforeAll
    static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        ModBlocks.register();
    }

    // ---- 狀態數（spec 7.3） ----

    @Test
    void bulkheadHasOneThousandFortyStates() {
        var manager = ModBlocks.QUANTUM_BULKHEAD.getStateManager();
        assertAll(
                () -> assertSame(QuantumBulkheadBlock.PANEL, manager.getProperty("panel"), "bulkhead 有 panel 屬性"),
                () -> assertEquals(IntProperty.class, QuantumBulkheadBlock.PANEL.getClass(), "panel 是原版 IntProperty"),
                () -> assertEquals(IntStream.rangeClosed(0, 25).boxed().collect(Collectors.toSet()), Set.copyOf(QuantumBulkheadBlock.PANEL.getValues()), "panel 值域 0～25"),
                () -> assertEquals(1040, manager.getStates().size(), "open×membrane×home_marker×chosen_marker×panel＝2×5×2×2×26"),
                () -> assertEquals(0, ModBlocks.QUANTUM_BULKHEAD.getDefaultState().get(QuantumBulkheadBlock.PANEL), "預設 panel=0"));
    }

    @Test
    void controllerHasTwentyFourStates() {
        var manager = ModBlocks.CHAMBER_CONTROLLER.getStateManager();
        assertAll(
                () -> assertSame(ChamberControllerBlock.LAMP, manager.getProperty("lamp"), "Controller 有 lamp 屬性"),
                () -> assertEquals(IntProperty.class, ChamberControllerBlock.LAMP.getClass(), "lamp 是原版 IntProperty"),
                () -> assertEquals(IntStream.rangeClosed(0, 5).boxed().collect(Collectors.toSet()), Set.copyOf(ChamberControllerBlock.LAMP.getValues()), "lamp 值域 0～5"),
                () -> assertEquals(Set.of("facing", "lamp"), manager.getProperties().stream().map(Property::getName).collect(Collectors.toSet()), "只有 facing 與 lamp"),
                () -> assertEquals(24, manager.getStates().size(), "facing×lamp＝4×6"),
                () -> assertEquals(0, ModBlocks.CHAMBER_CONTROLLER.getDefaultState().get(ChamberControllerBlock.LAMP), "預設 lamp=0"));
    }

    /** spec 文末修訂 R-2（V18）：合金以 {@code deco}（原版 IntProperty 0～9）與 {@code facing}（原版 HORIZONTAL_FACING）取代 {@code strip}，共 40 個狀態。 */
    @Test
    void alloyHasFortyStates() {
        var manager = ModBlocks.ADAPTIVE_ALLOY.getStateManager();
        assertAll(
                () -> assertEquals("quantumchamber:adaptive_alloy", Registries.BLOCK.getId(ModBlocks.ADAPTIVE_ALLOY).toString(), "合金的方塊 id"),
                () -> assertSame(AdaptiveAlloyBlock.DECO, manager.getProperty("deco"), "合金有 deco 屬性"),
                () -> assertEquals(IntProperty.class, AdaptiveAlloyBlock.DECO.getClass(), "deco 是原版 IntProperty"),
                () -> assertEquals(IntStream.rangeClosed(0, 9).boxed().collect(Collectors.toSet()), Set.copyOf(AdaptiveAlloyBlock.DECO.getValues()), "deco 值域 0～9"),
                () -> assertSame(Properties.HORIZONTAL_FACING, AdaptiveAlloyBlock.FACING, "facing 是原版 HORIZONTAL_FACING"),
                () -> assertSame(AdaptiveAlloyBlock.FACING, manager.getProperty("facing"), "合金有 facing 屬性"),
                () -> assertEquals(DirectionProperty.class, AdaptiveAlloyBlock.FACING.getClass(), "facing 是原版 DirectionProperty"),
                () -> assertEquals(Set.of("deco", "facing"), manager.getProperties().stream().map(Property::getName).collect(Collectors.toSet()), "只有 deco 與 facing"),
                () -> assertEquals(40, manager.getStates().size(), "deco×facing＝10×4"),
                () -> assertEquals(0, ModBlocks.ADAPTIVE_ALLOY.getDefaultState().get(AdaptiveAlloyBlock.DECO), "預設 deco=0"),
                () -> assertEquals(Direction.NORTH, ModBlocks.ADAPTIVE_ALLOY.getDefaultState().get(AdaptiveAlloyBlock.FACING), "預設 facing=north"));
    }

    // ---- 舊 NBT（spec 7.3） ----

    @Test
    void oldNbtWithoutNewPropertiesDecodesToDefaults() {
        var bulkhead = blockNbt("quantumchamber:quantum_bulkhead", Map.of("open", "true", "membrane", "sealed_x", "home_marker", "false"));
        var controller = blockNbt("quantumchamber:chamber_controller", Map.of("facing", "east"));
        var alloy = blockNbt("quantumchamber:adaptive_alloy", Map.of());
        List<Executable> checks = new ArrayList<>();
        for (var path : List.of("NbtHelper.toBlockState", "BlockState.CODEC")) {
            BlockState decodedBulkhead = decode(path, bulkhead), decodedController = decode(path, controller), decodedAlloy = decode(path, alloy);
            checks.add(() -> assertEquals(ModBlocks.QUANTUM_BULKHEAD.getDefaultState().with(QuantumBulkheadBlock.OPEN, true)
                    .with(QuantumBulkheadBlock.MEMBRANE, MembraneState.SEALED_X), decodedBulkhead, path + "：舊艙門讀成 panel=0，其他屬性照舊"));
            checks.add(() -> assertEquals(ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, Direction.EAST),
                    decodedController, path + "：舊 Controller 讀成 lamp=0，facing 照舊"));
            checks.add(() -> assertEquals(ModBlocks.ADAPTIVE_ALLOY.getDefaultState(), decodedAlloy, path + "：沒有屬性的合金讀成 deco=0、facing=north"));
            checks.add(() -> assertEquals(0, decodedAlloy.get(AdaptiveAlloyBlock.DECO), path + "：deco 讀成 0"));
            checks.add(() -> assertEquals(Direction.NORTH, decodedAlloy.get(AdaptiveAlloyBlock.FACING), path + "：facing 讀成 north"));
            // spec 文末修訂 R-2、V18：T5 時期帶 strip（true 或 false）的合金，兩條路徑都略過不認得的 strip，讀成 deco=0、facing=north（硬斷言）。
            for (String strip : List.of("true", "false")) {
                BlockState decodedStrip = decode(path, blockNbt("quantumchamber:adaptive_alloy", Map.of("strip", strip)));
                checks.add(() -> assertEquals(ModBlocks.ADAPTIVE_ALLOY.getDefaultState(), decodedStrip, path + "：strip=" + strip + " 的合金讀成 deco=0、facing=north"));
            }
            // 與預設狀態比對之外，直接斷言新屬性的值（預設值被改壞時上面的比對仍會成立；審查 T1 Q-M8）。
            checks.add(() -> assertEquals(0, decodedBulkhead.get(QuantumBulkheadBlock.PANEL), path + "：panel 讀成 0"));
            checks.add(() -> assertEquals(0, decodedController.get(ChamberControllerBlock.LAMP), path + "：lamp 讀成 0"));
        }
        assertAll(checks);
    }

    /** 三種方塊的每個狀態（含非預設的 panel、lamp、deco、facing）經兩條路徑寫出再讀回，都得到同一個狀態（審查 T1 Q-M8）。 */
    @Test
    void everyStateRoundTripsThroughNbtHelperAndCodec() {
        List<String> wrong = new ArrayList<>();
        int count = 0;
        for (Block block : List.of(ModBlocks.QUANTUM_BULKHEAD, ModBlocks.CHAMBER_CONTROLLER, ModBlocks.ADAPTIVE_ALLOY)) {
            for (BlockState state : block.getStateManager().getStates()) {
                count++;
                BlockState viaHelper = NbtHelper.toBlockState(Registries.BLOCK.getReadOnlyWrapper(), NbtHelper.fromBlockState(state));
                if (!state.equals(viaHelper)) wrong.add("NbtHelper：" + state + " → " + viaHelper);
                BlockState viaCodec = BlockState.CODEC.parse(NbtOps.INSTANCE, BlockState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow()).getOrThrow();
                if (!state.equals(viaCodec)) wrong.add("BlockState.CODEC：" + state + " → " + viaCodec);
            }
        }
        assertEquals(1040 + 24 + 40, count, "bulkhead、Controller、合金的全部狀態");
        assertEquals(List.of(), first(wrong), "寫出再讀回不同（共 " + wrong.size() + " 處）");
    }

    // ---- 門的寫入保留 panel；withPanel 只改 panel（plan Task 1「withOpen／withDoor 不動 panel」；審查 T1 Q-I1） ----

    @Test
    void withOpenAndWithDoorKeepPanel() {
        var states = ModBlocks.QUANTUM_BULKHEAD.getStateManager().getStates();
        assertEquals(1040, states.size(), "走訪 bulkhead 的全部狀態");
        List<String> wrong = new ArrayList<>();
        for (BlockState state : states) {
            for (boolean open : new boolean[] {false, true}) keepsPanel(wrong, state, "withOpen " + open, QuantumBulkheadBlock.withOpen(state, open));
            for (MembraneState membrane : MembraneState.values()) {
                keepsPanel(wrong, state, "withDoor true " + membrane.asString(), QuantumBulkheadBlock.withDoor(state, true, membrane));
            }
            keepsPanel(wrong, state, "withDoor false none", QuantumBulkheadBlock.withDoor(state, false, MembraneState.NONE));
        }
        assertEquals(List.of(), first(wrong), "門的寫入改了 panel（共 " + wrong.size() + " 處）");
    }

    @Test
    void withPanelChangesOnlyPanelAndRejectsInvalidInput() {
        var manager = ModBlocks.QUANTUM_BULKHEAD.getStateManager();
        var states = manager.getStates();
        assertEquals(1040, states.size(), "走訪 bulkhead 的全部狀態");
        List<String> wrong = new ArrayList<>();
        for (BlockState state : states) {
            for (int panel = 0; panel <= 25; panel++) {
                BlockState written = QuantumBulkheadBlock.withPanel(state, panel);
                if (!written.isOf(ModBlocks.QUANTUM_BULKHEAD) || written.get(QuantumBulkheadBlock.PANEL) != panel) wrong.add(state + " withPanel " + panel + " → " + written);
                for (Property<?> property : manager.getProperties()) {
                    if (property != QuantumBulkheadBlock.PANEL && !sameValue(state, written, property)) wrong.add(state + " withPanel " + panel + " 改了 " + property.getName());
                }
            }
            for (int invalid : new int[] {-1, 26}) {
                try {
                    QuantumBulkheadBlock.withPanel(state, invalid);
                    wrong.add(state + " withPanel " + invalid + " 沒有丟例外");
                } catch (IllegalArgumentException expected) {
                    // 審查 T1 F1-M1：原版 State.with 對值域外的值也丟同型例外，以訊息確認是 withPanel 自己的範圍檢查。
                    if (expected.getMessage() == null || !expected.getMessage().contains("panel 必須在")) {
                        wrong.add(state + " withPanel " + invalid + " 的例外不是 withPanel 自己的範圍檢查：" + expected.getMessage());
                    }
                }
            }
        }
        assertEquals(List.of(), first(wrong), "withPanel 只改 panel、拒絕範圍外的值（共 " + wrong.size() + " 處）");
        List<Executable> checks = new ArrayList<>();
        for (BlockState other : List.of(ModBlocks.CHAMBER_CONTROLLER.getDefaultState(), ModBlocks.ADAPTIVE_ALLOY.getDefaultState(), Blocks.BEDROCK.getDefaultState())) {
            for (int panel : new int[] {0, 1, 25}) {
                checks.add(() -> {
                    var thrown = assertThrows(IllegalArgumentException.class, () -> QuantumBulkheadBlock.withPanel(other, panel), other + " 不是 bulkhead：withPanel " + panel);
                    // 審查 T1 F1-M1：原版 State.with 對不存在的屬性也丟同型例外，以訊息確認是 withPanel 自己的方塊檢查。
                    assertTrue(thrown.getMessage() != null && thrown.getMessage().contains("不是 bulkhead"), other + " withPanel " + panel + " 的例外不是 withPanel 自己的方塊檢查：" + thrown.getMessage());
                });
            }
        }
        assertAll(checks);
    }

    // ---- blockstate → 模型（spec 5.5） ----

    @Test
    void everyStateMapsToExactlyOneSpecifiedModel() throws IOException {
        List<Executable> checks = new ArrayList<>();
        JsonObject bulkhead = variants("quantum_bulkhead");
        for (BlockState state : ModBlocks.QUANTUM_BULKHEAD.getStateManager().getStates()) {
            var matched = matching(state, bulkhead);
            checks.add(() -> assertEquals(1, matched.size(), state + " 恰好一個 variant：" + matched));
            if (matched.size() != 1 || !matched.getFirst().isJsonObject()) continue;
            var variant = matched.getFirst().getAsJsonObject();
            String model = variant.get("model").getAsString();
            int y = variant.has("y") ? variant.get("y").getAsInt() : 0;
            String expected;
            int expectedY = 0;
            if (!state.get(QuantumBulkheadBlock.OPEN)) {
                int panel = state.get(QuantumBulkheadBlock.PANEL);
                expected = state.get(QuantumBulkheadBlock.HOME_MARKER) ? NS + "block/quantum_bulkhead_home"
                        : state.get(QuantumBulkheadBlock.CHOSEN_MARKER) ? NS + "block/quantum_bulkhead_chosen"
                        : panel == 0 ? NS + "block/quantum_bulkhead" : NS + "block/quantum_bulkhead_cross_" + panel;
            } else {
                MembraneState membrane = state.get(QuantumBulkheadBlock.MEMBRANE);
                expected = membrane.isMembrane() ? NS + "block/quantum_bulkhead_membrane" : "minecraft:block/air";
                if (membrane.isMembrane() && membrane.axis().orElseThrow() == Direction.Axis.Z) expectedY = 90;
            }
            String want = expected;
            int wantY = expectedY;
            checks.add(() -> assertEquals(want, model, state + " 的模型"));
            checks.add(() -> assertEquals(wantY, y, state + " 的 y 旋轉"));
            checks.add(() -> assertFalse(variant.has("x"), state + " 不繞 x 旋轉"));
        }
        JsonObject controller = variants("chamber_controller");
        for (BlockState state : ModBlocks.CHAMBER_CONTROLLER.getStateManager().getStates()) {
            var matched = matching(state, controller);
            checks.add(() -> assertEquals(1, matched.size(), state + " 恰好一個 variant：" + matched));
            if (matched.size() != 1 || !matched.getFirst().isJsonObject()) continue;
            var variant = matched.getFirst().getAsJsonObject();
            String want = NS + "block/" + LAMP_MODELS.get(state.get(ChamberControllerBlock.LAMP));
            int wantY = FACING_Y.get(state.get(ChamberControllerBlock.FACING));
            checks.add(() -> assertEquals(want, variant.get("model").getAsString(), state + " 的模型"));
            checks.add(() -> assertEquals(wantY, variant.has("y") ? variant.get("y").getAsInt() : 0, state + " 的 y 旋轉"));
        }
        JsonObject alloy = variants("adaptive_alloy");
        // 修訂 R-4 預先允許的 floor_cross 替代對應：blockstate 引用了 adaptive_alloy_floor_cross_ew 就照替代對應驗，否則照 y 旋轉驗。
        boolean floorCrossAlternate = alloy.toString().contains(NS + "block/adaptive_alloy_floor_cross_ew");
        for (BlockState state : ModBlocks.ADAPTIVE_ALLOY.getStateManager().getStates()) {
            var matched = matching(state, alloy);
            checks.add(() -> assertEquals(1, matched.size(), state + " 恰好一個 variant：" + matched));
            if (matched.size() != 1) continue;
            JsonElement entry = matched.getFirst();
            int deco = state.get(AdaptiveAlloyBlock.DECO);
            Direction facing = state.get(AdaptiveAlloyBlock.FACING);
            if (deco != 0) {
                // spec 文末修訂 R-4（V18）：deco=k 對到 adaptive_alloy_<名稱k>、y 依 facing；deco=4 另接受預先允許的替代對應（north／south → floor_cross、east／west →
                // floor_cross_ew，不旋轉），blockstate 是哪一種就驗哪一種。
                checks.add(() -> assertTrue(entry.isJsonObject(), state + " 對到單一 variant：" + entry));
                if (!entry.isJsonObject()) continue;
                var variant = entry.getAsJsonObject();
                String model = variant.get("model").getAsString();
                int y = variant.has("y") ? variant.get("y").getAsInt() : 0;
                if (deco == 4 && floorCrossAlternate) {
                    String want = NS + "block/adaptive_alloy_floor_cross" + (facing.getAxis() == Direction.Axis.X ? "_ew" : "");
                    checks.add(() -> assertEquals(want, model, state + " 的替代對應模型"));
                    checks.add(() -> assertEquals(0, y, state + " 的替代對應不旋轉"));
                } else {
                    String want = NS + "block/adaptive_alloy_" + DECO_NAMES.get(deco);
                    int wantY = FACING_Y.get(facing);
                    checks.add(() -> assertEquals(want, model, state + " 的模型"));
                    checks.add(() -> assertEquals(wantY, y, state + " 的 y 旋轉"));
                }
                checks.add(() -> assertFalse(variant.has("x"), state + " 不繞 x 旋轉"));
                checks.add(() -> assertFalse(variant.has("uvlock") && variant.get("uvlock").getAsBoolean(), state + " 不用 uvlock（頂面的圖要跟著 y 旋轉）"));
            } else {
                checks.add(() -> assertTrue(entry.isJsonArray(), state + "：deco=0 是隨機 variant 陣列（四個 facing 都同一個）：" + entry));
                if (!entry.isJsonArray()) continue;
                var models = new ArrayList<String>();
                entry.getAsJsonArray().forEach(element -> models.add(element.getAsJsonObject().get("model").getAsString()));
                int n = models.size();
                checks.add(() -> assertTrue(n >= 2 && n <= 4, "合金變化圖 N 在 2～4 之間：" + n));
                var wanted = IntStream.rangeClosed(1, n).mapToObj(i -> NS + "block/adaptive_alloy_" + i).toList();
                checks.add(() -> assertEquals(wanted, models, "隨機 variant 依序是 adaptive_alloy_1～_N"));
                entry.getAsJsonArray().forEach(element -> checks.add(() -> assertFalse(element.getAsJsonObject().has("y") || element.getAsJsonObject().has("x"),
                        state + "：一般合金不旋轉：" + element)));
            }
        }
        // 拼板模型：parent 是 template，a＝tile(row, col)、b＝tile(row, 4−col)，tile 的檔名序號是 row×5＋col（spec 5.5）。
        for (int panel = 1; panel <= 25; panel++) {
            int row = (panel - 1) / 5, col = (panel - 1) % 5;
            JsonObject cross = model("quantum_bulkhead_cross_" + panel);
            String label = "quantum_bulkhead_cross_" + panel;
            checks.add(() -> assertEquals(NS + "block/quantum_bulkhead_cross_template", cross.get("parent").getAsString(), label + " 的 parent"));
            checks.add(() -> assertEquals(tile(row, col), cross.getAsJsonObject("textures").get("a").getAsString(), label + " 的 a"));
            checks.add(() -> assertEquals(tile(row, 4 - col), cross.getAsJsonObject("textures").get("b").getAsString(), label + " 的 b"));
        }
        checks.add(() -> assertFaces(model("quantum_bulkhead_cross_template"), Map.of("south", "#a", "west", "#a", "north", "#b", "east", "#b", "up", "#base", "down", "#base"),
                "quantum_bulkhead_cross_template"));
        // spec 文末修訂 R-4（V18）：三個模板只有上色面是 #deco、其餘五面 #base、六面都帶 cullface；9 個裝飾模型的 parent 是對應的模板，base＝adaptive_alloy_1、
        // deco＝同名材質（adaptive_alloy_strip 是改寫的既有檔）。
        for (String template : List.of("face", "floor", "ceiling")) {
            String painted = paintedFace(template);
            Map<String, String> faces = new HashMap<>();
            for (String face : List.of("down", "up", "north", "south", "west", "east")) faces.put(face, face.equals(painted) ? "#deco" : "#base");
            String name = "adaptive_alloy_" + template + "_template";
            checks.add(() -> assertFaces(model(name), faces, name));
            checks.add(() -> assertEquals("#base", model(name).getAsJsonObject("textures").get("particle").getAsString(), name + " 的 particle"));
        }
        for (int deco = 1; deco <= 9; deco++) {
            String name = "adaptive_alloy_" + DECO_NAMES.get(deco);
            JsonObject decoration = model(name);
            String parent = NS + "block/adaptive_alloy_" + decoTemplate(deco) + "_template";
            checks.add(() -> assertEquals(parent, decoration.get("parent").getAsString(), name + " 的 parent"));
            checks.add(() -> assertEquals(NS + "block/adaptive_alloy_1", decoration.getAsJsonObject("textures").get("base").getAsString(), name + " 的 base"));
            checks.add(() -> assertEquals(NS + "block/" + name, decoration.getAsJsonObject("textures").get("deco").getAsString(), name + " 的 deco 材質"));
            checks.add(() -> assertFalse(decoration.has("elements"), name + " 不自己定義幾何（沿用模板）"));
        }
        for (int lamp = 0; lamp <= 5; lamp++) {
            JsonObject lampModel = model(LAMP_MODELS.get(lamp));
            String label = LAMP_MODELS.get(lamp);
            String texture = NS + "block/chamber_lamp_" + LAMP_TEXTURES.get(lamp);
            checks.add(() -> assertEquals(NS + "block/chamber_controller_template", lampModel.get("parent").getAsString(), label + " 的 parent"));
            checks.add(() -> assertEquals(texture, lampModel.getAsJsonObject("textures").get("lamp").getAsString(), label + " 的燈條材質"));
        }
        // 審查 T1 S-M2：Controller template 的面用到 #lamp 與 #base（spec 5.5 固定 texture 變數名）。這裡只看變數（T7 定稿的燈條幾何另見
        // controllerLampStripsAreThreePixelsWideAndUndersideIsPlain）：少了 #lamp 時 6 種燈號在畫面上一樣，上面子模型的 textures.lamp 仍然成立。
        Set<String> templateFaces = faceTextures(model("chamber_controller_template"));
        checks.add(() -> assertTrue(templateFaces.contains("#lamp"), "chamber_controller_template 至少一個面用 #lamp：" + templateFaces));
        checks.add(() -> assertTrue(templateFaces.contains("#base"), "chamber_controller_template 至少一個面用 #base：" + templateFaces));
        assertAll(checks);
    }

    // ---- 模型與材質（spec 5.5） ----

    @Test
    void everyReferencedModelAndTextureExistsAndIs16() throws IOException {
        var pending = new ArrayDeque<String>();
        for (var name : List.of("quantum_bulkhead", "chamber_controller", "adaptive_alloy")) {
            for (var entry : variants(name).entrySet()) {
                var value = entry.getValue();
                if (value.isJsonArray()) value.getAsJsonArray().forEach(element -> pending.add(element.getAsJsonObject().get("model").getAsString()));
                else pending.add(value.getAsJsonObject().get("model").getAsString());
            }
        }
        for (var item : List.of("adaptive_alloy", "chamber_controller", "quantum_bulkhead")) pending.add(NS + "item/" + item);
        Set<String> models = new LinkedHashSet<>();
        Set<String> textures = new TreeSet<>();
        List<Executable> checks = new ArrayList<>();
        while (!pending.isEmpty()) {
            String model = pending.removeFirst();
            if (!model.startsWith(NS) || !models.add(model)) continue;
            String path = "/assets/quantumchamber/models/" + model.substring(NS.length()) + ".json";
            if (M9BlockStateResourceTest.class.getResource(path) == null) {
                checks.add(() -> fail("模型不存在：" + path));
                continue;
            }
            JsonObject json = json(path);
            if (json.has("parent")) pending.add(json.get("parent").getAsString());
            if (json.has("textures")) for (var texture : json.getAsJsonObject("textures").entrySet()) {
                String value = texture.getValue().getAsString();
                if (value.startsWith(NS)) textures.add(value);
            }
        }
        // item 模型檔直接以路徑斷言存在（審查 T1 Q-M3：原本的 models.contains 在檢查檔案之前就成立）。
        for (var item : List.of("adaptive_alloy", "chamber_controller", "quantum_bulkhead")) {
            String path = "/assets/quantumchamber/models/item/" + item + ".json";
            checks.add(() -> assertNotNull(M9BlockStateResourceTest.class.getResource(path), "item 模型檔存在：" + path));
        }
        for (String texture : textures) {
            String path = "/assets/quantumchamber/textures/" + texture.substring(NS.length()) + ".png";
            checks.add(() -> {
                try (InputStream stream = M9BlockStateResourceTest.class.getResourceAsStream(path)) {
                    assertNotNull(stream, "材質存在：" + path);
                    BufferedImage image = ImageIO.read(stream);
                    assertNotNull(image, "材質是 PNG：" + path);
                    assertEquals(16, image.getWidth(), path + " 寬 16");
                    assertEquals(16, image.getHeight(), path + " 高 16");
                }
            });
        }
        var required = new ArrayList<String>();
        for (int index = 0; index < 25; index++) required.add(NS + "block/quantum_door_cross_" + String.format("%02d", index));
        required.add(NS + "block/chamber_controller_face");
        for (var lamp : LAMP_TEXTURES) required.add(NS + "block/chamber_lamp_" + lamp);
        required.add(NS + "block/adaptive_alloy_strip");
        // spec 文末修訂 R-4：另 8 張裝飾材質。
        for (int deco = 2; deco <= 9; deco++) required.add(NS + "block/adaptive_alloy_" + DECO_NAMES.get(deco));
        checks.add(() -> assertTrue(textures.containsAll(required), "spec 5.5 與修訂 R-4 列的材質都有模型引用：缺 " + required.stream().filter(t -> !textures.contains(t)).toList()));
        assertAll(checks);
    }

    /**
     * blockstate 的每個 variant key 都至少對到一個狀態（審查 T1 Q-M3）：拼錯的屬性名或超出值域的值在 {@link #everyStateMapsToExactlyOneSpecifiedModel}
     * 只是不匹配，原版載入時卻會記警告。
     */
    @Test
    void everyVariantKeyMatchesAtLeastOneState() throws IOException {
        List<Executable> checks = new ArrayList<>();
        for (var entry : Map.of("quantum_bulkhead", ModBlocks.QUANTUM_BULKHEAD, "chamber_controller", ModBlocks.CHAMBER_CONTROLLER,
                "adaptive_alloy", ModBlocks.ADAPTIVE_ALLOY).entrySet()) {
            for (String key : variants(entry.getKey()).keySet()) {
                long matched = entry.getValue().getStateManager().getStates().stream().filter(state -> matches(state, key)).count();
                checks.add(() -> assertTrue(matched > 0, entry.getKey() + " 的 variant「" + key + "」沒有對到任何狀態"));
            }
        }
        assertAll(checks);
    }

    /**
     * 模型的 {@code #變數} 沿 parent 鏈都解析得到材質（審查 T1 Q-M3）：從 blockstate 與 item 直接引用的模型出發（template 本身不單獨顯示，不檢查），
     * elements 取 parent 鏈上最近一個有 elements 的模型，textures 由子模型覆蓋父模型；每個面的材質與 {@code particle} 都要解析到非 {@code #} 的值。
     * 原版的 {@code minecraft:block/air} 沒有 elements，不檢查。
     */
    @Test
    void everyTextureVariableResolvesAlongTheParentChain() throws IOException {
        Set<String> roots = new LinkedHashSet<>();
        for (var name : List.of("quantum_bulkhead", "chamber_controller", "adaptive_alloy")) {
            for (var entry : variants(name).entrySet()) {
                var value = entry.getValue();
                if (value.isJsonArray()) value.getAsJsonArray().forEach(element -> roots.add(element.getAsJsonObject().get("model").getAsString()));
                else roots.add(value.getAsJsonObject().get("model").getAsString());
            }
        }
        for (var item : List.of("adaptive_alloy", "chamber_controller", "quantum_bulkhead")) roots.add(NS + "item/" + item);
        List<Executable> checks = new ArrayList<>();
        for (String root : roots) {
            if (qualify(root).equals(MINECRAFT + "block/air")) continue;
            List<JsonObject> chain = new ArrayList<>();
            String missing = null;
            for (String id = qualify(root); id != null; ) {
                String path = modelPath(id);
                JsonObject json;
                if (M9BlockStateResourceTest.class.getResource(path) != null) json = json(path);
                else if (VANILLA_MODELS.containsKey(id)) json = JsonParser.parseString(VANILLA_MODELS.get(id)).getAsJsonObject();
                else {
                    missing = path;
                    break;
                }
                chain.add(json);
                id = json.has("parent") ? qualify(json.get("parent").getAsString()) : null;
                if (chain.size() > 16) {
                    missing = "parent 鏈超過 16 層：" + root;
                    break;
                }
            }
            if (missing != null) {
                String reason = missing;
                checks.add(() -> fail(root + " 的 parent 鏈缺模型：" + reason));
                continue;
            }
            Map<String, String> textureMap = new HashMap<>();
            for (int index = chain.size() - 1; index >= 0; index--) {
                if (chain.get(index).has("textures")) {
                    for (var texture : chain.get(index).getAsJsonObject("textures").entrySet()) textureMap.put(texture.getKey(), texture.getValue().getAsString());
                }
            }
            var elements = chain.stream().filter(json -> json.has("elements") && !json.getAsJsonArray("elements").isEmpty())
                    .map(json -> json.getAsJsonArray("elements")).findFirst();
            checks.add(() -> assertTrue(elements.isPresent(), root + " 沿 parent 鏈有 elements"));
            if (elements.isEmpty()) continue;
            Set<String> used = new TreeSet<>(List.of("#particle"));
            elements.get().forEach(element -> element.getAsJsonObject().getAsJsonObject("faces").entrySet()
                    .forEach(face -> used.add(face.getValue().getAsJsonObject().get("texture").getAsString())));
            for (String reference : used) {
                String resolved = resolveTexture(reference, textureMap);
                checks.add(() -> assertTrue(resolved != null && !resolved.isEmpty() && !resolved.startsWith("#"), root + " 的 " + reference + " 解析不到材質：" + resolved));
            }
        }
        assertAll(checks);
    }

    // ---- 光照的關係（plan [P-5]） ----

    @Test
    void lightRelations() {
        List<Executable> checks = new ArrayList<>();
        for (BlockState state : ModBlocks.CHAMBER_CONTROLLER.getStateManager().getStates()) {
            int lamp = state.get(ChamberControllerBlock.LAMP);
            checks.add(() -> assertEquals(lamp != 0, state.getLuminance() > 0, state + "：只有熄滅（lamp 0）不發光，其他燈號發光（含 Dead 5）：" + state.getLuminance()));
        }
        Set<Integer> litPanels = new TreeSet<>();
        for (BlockState state : ModBlocks.QUANTUM_BULKHEAD.getStateManager().getStates()) {
            int panel = state.get(QuantumBulkheadBlock.PANEL);
            boolean lit = !state.get(QuantumBulkheadBlock.OPEN) && !state.get(QuantumBulkheadBlock.HOME_MARKER)
                    && (state.get(QuantumBulkheadBlock.CHOSEN_MARKER) || CROSS_PANELS.contains(panel));
            if (state.getLuminance() > 0 && !state.get(QuantumBulkheadBlock.CHOSEN_MARKER)) litPanels.add(panel);
            checks.add(() -> assertEquals(lit, state.getLuminance() > 0, state + "：只有關門、不是回家門，而且是指定門或在十字上的 9 格才發光：" + state.getLuminance()));
        }
        checks.add(() -> assertEquals(9, CROSS_PANELS.size(), "十字明列 9 格"));
        checks.add(() -> assertEquals(new TreeSet<>(CROSS_PANELS), litPanels, "會發光的 panel 恰為十字 9 格 {3,8,11,12,13,14,15,18,23}"));
        // spec 文末修訂 R-4（V31 的 T6A 部分）：合金的光照依 deco：燈條、燈點、光線、光柱、光核發光，一般合金、通風口、格柵不發光；不看 facing。精確值在 T7（plan [P-5]）。
        for (BlockState state : ModBlocks.ADAPTIVE_ALLOY.getStateManager().getStates()) {
            boolean lit = LIT_DECO.contains(state.get(AdaptiveAlloyBlock.DECO));
            checks.add(() -> assertEquals(lit, state.getLuminance() > 0, state + "：只有發光的裝飾種類發光：" + state.getLuminance()));
            BlockState north = state.with(AdaptiveAlloyBlock.FACING, Direction.NORTH);
            checks.add(() -> assertEquals(north.getLuminance(), state.getLuminance(), state + "：光照不看 facing"));
        }
        assertAll(checks);
    }

    /**
     * spec 文末修訂 R-3「上色面」、R-4（V18；讀模型 JSON 的行為測試）：9 個裝飾模型沿 parent 鏈解析之後，恰有一個面畫裝飾圖（同名材質），它是側面類的 north、地板類的 up、
     * 天花板的 down；其他五面都是一般合金的 {@code adaptive_alloy_1}。
     */
    @Test
    void decorationTemplatesPaintOnlyOneFace() throws IOException {
        List<Executable> checks = new ArrayList<>();
        for (int deco = 1; deco <= 9; deco++) {
            String name = "adaptive_alloy_" + DECO_NAMES.get(deco);
            Map<String, String> faces = resolvedFaces(NS + "block/" + name);
            String painted = paintedFace(decoTemplate(deco));
            checks.add(() -> assertEquals(Set.of("down", "up", "north", "south", "west", "east"), faces.keySet(), name + " 六個面"));
            for (var face : faces.entrySet()) {
                String want = face.getKey().equals(painted) ? NS + "block/" + name : NS + "block/adaptive_alloy_1";
                checks.add(() -> assertEquals(want, face.getValue(), name + " 的 " + face.getKey() + " 面"));
            }
        }
        assertAll(checks);
    }

    // ---- T7 定稿值（plan Task 7「使用者確認之後」、[P-5]；使用者第一輪截圖意見 2026-12-11） ----

    /**
     * spec 5.5、文末修訂 R-4：一般合金（deco=0）的隨機 variant 恰是 3 張變化圖 adaptive_alloy_1～_3（N＝3）。「都不旋轉」不在這裡斷言，由
     * {@link #everyStateMapsToExactlyOneSpecifiedModel} 對每個隨機 variant 的不旋轉斷言涵蓋（T11 Step 0，T7 審查 M-2）。
     */
    @Test
    void alloyVariantCountIsThree() throws IOException {
        JsonElement plain = variants("adaptive_alloy").get("deco=0");
        assertNotNull(plain, "adaptive_alloy 有 deco=0 的 variant");
        assertTrue(plain.isJsonArray(), "deco=0 是隨機 variant 陣列：" + plain);
        var models = new ArrayList<String>();
        plain.getAsJsonArray().forEach(element -> models.add(element.getAsJsonObject().get("model").getAsString()));
        assertEquals(List.of(NS + "block/adaptive_alloy_1", NS + "block/adaptive_alloy_2", NS + "block/adaptive_alloy_3"), models, "N＝3：依序 adaptive_alloy_1～_3");
    }

    /**
     * spec 5.5（Controller 模型的幾何細節，T7 可調）：使用者第一輪截圖意見第 1 題 A，兩側燈條元件由 1.5px 加粗成 3px（x 1～4、12～15，y 2～14，凸出正面 0.125），
     * 正面以一比一的 uv [6,2,9,14] 貼 {@code #lamp}；第 3 題 B，Controller 底面維持素面：完整方塊的 down 面是 {@code #base}、帶 cullface，燈條元件都不在底面上。
     */
    @Test
    void controllerLampStripsAreThreePixelsWideAndUndersideIsPlain() throws IOException {
        var elements = model("chamber_controller_template").getAsJsonArray("elements");
        assertNotNull(elements, "chamber_controller_template 有 elements");
        assertEquals(3, elements.size(), "一個完整方塊＋兩支燈條");
        List<Executable> checks = new ArrayList<>();
        var cube = elements.get(0).getAsJsonObject();
        checks.add(() -> assertEquals(List.of(0.0, 0.0, 0.0), numbers(cube.getAsJsonArray("from")), "完整方塊 from"));
        checks.add(() -> assertEquals(List.of(16.0, 16.0, 16.0), numbers(cube.getAsJsonArray("to")), "完整方塊 to"));
        var cubeFaces = cube.getAsJsonObject("faces");
        Map<String, String> wantCube = Map.of("down", "#base", "up", "#base", "north", "#face", "south", "#base", "west", "#base", "east", "#base");
        checks.add(() -> assertEquals(wantCube.keySet(), cubeFaces.keySet(), "完整方塊六個面"));
        for (var face : wantCube.entrySet()) {
            checks.add(() -> assertEquals(face.getValue(), cubeFaces.getAsJsonObject(face.getKey()).get("texture").getAsString(), "完整方塊 " + face.getKey() + " 面的材質"));
            checks.add(() -> assertEquals(face.getKey(), cubeFaces.getAsJsonObject(face.getKey()).get("cullface").getAsString(), "完整方塊 " + face.getKey() + " 面的 cullface"));
        }
        List<List<List<Double>>> wantStrips = List.of(
                List.of(List.of(1.0, 2.0, -0.125), List.of(4.0, 14.0, 0.0)),
                List.of(List.of(12.0, 2.0, -0.125), List.of(15.0, 14.0, 0.0)));
        Map<String, List<Double>> wantUv = Map.of(
                "north", List.of(6.0, 2.0, 9.0, 14.0), "up", List.of(6.0, 2.0, 9.0, 3.0), "down", List.of(6.0, 13.0, 9.0, 14.0),
                "west", List.of(6.0, 2.0, 7.0, 14.0), "east", List.of(8.0, 2.0, 9.0, 14.0));
        for (int index = 0; index < 2; index++) {
            var strip = elements.get(index + 1).getAsJsonObject();
            var want = wantStrips.get(index);
            String label = "燈條 " + (index + 1);
            List<Double> from = numbers(strip.getAsJsonArray("from")), to = numbers(strip.getAsJsonArray("to"));
            checks.add(() -> assertEquals(want.get(0), from, label + " from"));
            checks.add(() -> assertEquals(want.get(1), to, label + " to"));
            checks.add(() -> assertEquals(3.0, to.get(0) - from.get(0), label + " 寬 3px"));
            checks.add(() -> assertTrue(from.get(1) > 0, label + " 不在 Controller 底面上（y 從 " + from.get(1) + " 起）"));
            var faces = strip.getAsJsonObject("faces");
            checks.add(() -> assertEquals(wantUv.keySet(), faces.keySet(), label + " 的面（貼著方塊的 south 面不畫）"));
            for (var face : wantUv.entrySet()) {
                var json = faces.getAsJsonObject(face.getKey());
                if (json == null) continue;
                checks.add(() -> assertEquals("#lamp", json.get("texture").getAsString(), label + " " + face.getKey() + " 面的材質"));
                checks.add(() -> assertEquals(face.getValue(), numbers(json.getAsJsonArray("uv")), label + " " + face.getKey() + " 面的 uv"));
                checks.add(() -> assertEquals("north", json.get("cullface").getAsString(), label + " " + face.getKey() + " 面隨正面剔除"));
            }
        }
        assertAll(checks);
    }

    // ---- helpers ----

    /** JSON 數字陣列轉成 double 清單（模型的 from、to、uv）。 */
    private static List<Double> numbers(JsonArray array) {
        List<Double> result = new ArrayList<>();
        array.forEach(element -> result.add(element.getAsDouble()));
        return result;
    }

    /** 失敗清單只列前 20 筆（全部狀態走訪時可能很長）；總數在訊息裡另列。 */
    private static List<String> first(List<String> wrong) {
        return wrong.stream().limit(20).toList();
    }

    private static void keepsPanel(List<String> wrong, BlockState state, String write, BlockState result) {
        if (!result.isOf(ModBlocks.QUANTUM_BULKHEAD) || !result.get(QuantumBulkheadBlock.PANEL).equals(state.get(QuantumBulkheadBlock.PANEL))) {
            wrong.add(state + " " + write + " → " + result);
        }
    }

    private static <T extends Comparable<T>> boolean sameValue(BlockState a, BlockState b, Property<T> property) {
        return a.get(property).equals(b.get(property));
    }

    /** 裝飾種類的模板（修訂 R-4）：地板十字與地板中心用 floor、天花板核心用 ceiling，其餘（正面類、內壁類）用 face。 */
    private static String decoTemplate(int deco) {
        return deco == 4 || deco == 5 ? "floor" : deco == 9 ? "ceiling" : "face";
    }

    /** 模板的上色面（修訂 R-3、R-4）：face 是 north、floor 是 up、ceiling 是 down。 */
    private static String paintedFace(String template) {
        return switch (template) {
            case "floor" -> "up";
            case "ceiling" -> "down";
            default -> "north";
        };
    }

    /** 模型沿 parent 鏈解析之後，每個面的材質（elements 取最近一個有 elements 的模型，textures 由子模型覆蓋父模型；同 {@link #everyTextureVariableResolvesAlongTheParentChain}）。 */
    private static Map<String, String> resolvedFaces(String root) throws IOException {
        List<JsonObject> chain = new ArrayList<>();
        for (String id = qualify(root); id != null && chain.size() <= 16; ) {
            String path = modelPath(id);
            JsonObject json = M9BlockStateResourceTest.class.getResource(path) != null ? json(path)
                    : JsonParser.parseString(VANILLA_MODELS.getOrDefault(id, "{}")).getAsJsonObject();
            chain.add(json);
            id = json.has("parent") ? qualify(json.get("parent").getAsString()) : null;
        }
        Map<String, String> textureMap = new HashMap<>();
        for (int index = chain.size() - 1; index >= 0; index--) {
            if (chain.get(index).has("textures")) {
                for (var texture : chain.get(index).getAsJsonObject("textures").entrySet()) textureMap.put(texture.getKey(), texture.getValue().getAsString());
            }
        }
        Map<String, String> faces = new HashMap<>();
        chain.stream().filter(json -> json.has("elements") && !json.getAsJsonArray("elements").isEmpty()).findFirst()
                .ifPresent(elements -> elements.getAsJsonArray("elements").forEach(element -> element.getAsJsonObject().getAsJsonObject("faces").entrySet()
                        .forEach(face -> faces.put(face.getKey(), resolveTexture(face.getValue().getAsJsonObject().get("texture").getAsString(), textureMap)))));
        return faces;
    }

    /** 省略 namespace 的模型 id 補上 {@code minecraft:}（原版 cube_all 的 parent 寫成 {@code block/cube}）。 */
    private static String qualify(String id) {
        return id.contains(":") ? id : MINECRAFT + id;
    }

    private static String modelPath(String id) {
        int colon = id.indexOf(':');
        return "/assets/" + id.substring(0, colon) + "/models/" + id.substring(colon + 1) + ".json";
    }

    /** {@code #變數} 沿合併後的 textures 解析（值可以再指向另一個 {@code #變數}）；解析不到回 null。 */
    private static String resolveTexture(String reference, Map<String, String> textureMap) {
        String value = reference;
        for (int depth = 0; value != null && value.startsWith("#"); depth++) {
            if (depth > 16) return null;
            value = textureMap.get(value.substring(1));
        }
        return value;
    }

    private static String tile(int row, int col) {
        return NS + "block/quantum_door_cross_" + String.format("%02d", row * 5 + col);
    }

    /** 模型 elements 裡每個面的 {@code texture} 值（例如 {@code #lamp}），不看幾何。沒有 elements 時為空。 */
    private static Set<String> faceTextures(JsonObject model) {
        Set<String> result = new TreeSet<>();
        if (!model.has("elements")) return result;
        model.getAsJsonArray("elements").forEach(element -> element.getAsJsonObject().getAsJsonObject("faces").entrySet()
                .forEach(face -> result.add(face.getValue().getAsJsonObject().get("texture").getAsString())));
        return result;
    }

    private static void assertFaces(JsonObject model, Map<String, String> wanted, String label) {
        var elements = model.getAsJsonArray("elements");
        assertNotNull(elements, label + " 有 elements");
        assertEquals(1, elements.size(), label + " 是一個完整方塊");
        var element = elements.get(0).getAsJsonObject();
        assertEquals("[0,0,0]", element.get("from").toString(), label + " from");
        assertEquals("[16,16,16]", element.get("to").toString(), label + " to");
        var faces = element.getAsJsonObject("faces");
        assertEquals(wanted.keySet(), faces.keySet(), label + " 六個面");
        for (var face : wanted.entrySet()) {
            var json = faces.getAsJsonObject(face.getKey());
            assertEquals(face.getValue(), json.get("texture").getAsString(), label + " " + face.getKey() + " 的材質");
            assertEquals(face.getKey(), json.has("cullface") ? json.get("cullface").getAsString() : null, label + " " + face.getKey() + " 的 cullface");
        }
    }

    private static NbtCompound blockNbt(String name, Map<String, String> properties) {
        var nbt = new NbtCompound();
        nbt.putString("Name", name);
        if (!properties.isEmpty()) {
            var props = new NbtCompound();
            properties.forEach(props::putString);
            nbt.put("Properties", props);
        }
        return nbt;
    }

    private static BlockState decode(String path, NbtCompound nbt) {
        return path.equals("NbtHelper.toBlockState") ? NbtHelper.toBlockState(Registries.BLOCK.getReadOnlyWrapper(), nbt)
                : BlockState.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow();
    }

    private static List<JsonElement> matching(BlockState state, JsonObject variants) {
        List<JsonElement> result = new ArrayList<>();
        for (var entry : variants.entrySet()) if (matches(state, entry.getKey())) result.add(entry.getValue());
        return result;
    }

    private static boolean matches(BlockState state, String key) {
        if (key.isEmpty()) return true;
        Map<String, String> wanted = new HashMap<>();
        for (String pair : key.split(",")) {
            String[] parts = pair.split("=", 2);
            wanted.put(parts[0], parts[1]);
        }
        Map<String, String> actual = state.getProperties().stream().collect(Collectors.toMap(Property::getName, property -> name(state, property)));
        return actual.keySet().containsAll(wanted.keySet()) && wanted.entrySet().stream().allMatch(entry -> entry.getValue().equals(actual.get(entry.getKey())));
    }

    private static <T extends Comparable<T>> String name(BlockState state, Property<T> property) {
        return property.name(state.get(property));
    }

    private static JsonObject variants(String block) throws IOException {
        JsonObject variants = json("/assets/quantumchamber/blockstates/" + block + ".json").getAsJsonObject("variants");
        assertNotNull(variants, block + " 的 variants");
        return variants;
    }

    private static JsonObject model(String name) throws IOException {
        return json("/assets/quantumchamber/models/block/" + name + ".json");
    }

    private static JsonObject json(String path) throws IOException {
        try (InputStream stream = M9BlockStateResourceTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, "資源不存在：" + path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
