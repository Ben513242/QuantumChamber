package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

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
import net.minecraft.block.BlockState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.IntProperty;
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

    @BeforeAll
    static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        ModBlocks.register();
    }

    // ---- 狀態數（spec 7.3） ----

    @Test
    void bulkheadHasFiveHundredTwentyStates() {
        var manager = ModBlocks.QUANTUM_BULKHEAD.getStateManager();
        assertAll(
                () -> assertSame(QuantumBulkheadBlock.PANEL, manager.getProperty("panel"), "bulkhead 有 panel 屬性"),
                () -> assertEquals(IntProperty.class, QuantumBulkheadBlock.PANEL.getClass(), "panel 是原版 IntProperty"),
                () -> assertEquals(IntStream.rangeClosed(0, 25).boxed().collect(Collectors.toSet()), Set.copyOf(QuantumBulkheadBlock.PANEL.getValues()), "panel 值域 0～25"),
                () -> assertEquals(520, manager.getStates().size(), "open×membrane×home_marker×panel＝2×5×2×26"),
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

    @Test
    void alloyHasTwoStrips() {
        var manager = ModBlocks.ADAPTIVE_ALLOY.getStateManager();
        assertAll(
                () -> assertEquals("quantumchamber:adaptive_alloy", Registries.BLOCK.getId(ModBlocks.ADAPTIVE_ALLOY).toString(), "合金的方塊 id"),
                () -> assertSame(AdaptiveAlloyBlock.STRIP, manager.getProperty("strip"), "合金有 strip 屬性"),
                () -> assertEquals(BooleanProperty.class, AdaptiveAlloyBlock.STRIP.getClass(), "strip 是原版 BooleanProperty"),
                () -> assertEquals(Set.of("strip"), manager.getProperties().stream().map(Property::getName).collect(Collectors.toSet()), "只有 strip"),
                () -> assertEquals(2, manager.getStates().size(), "strip 兩個狀態"),
                () -> assertFalse(ModBlocks.ADAPTIVE_ALLOY.getDefaultState().get(AdaptiveAlloyBlock.STRIP), "預設 strip=false"));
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
            checks.add(() -> assertEquals(ModBlocks.ADAPTIVE_ALLOY.getDefaultState(), decodedAlloy, path + "：沒有屬性的合金讀成 strip=false"));
            checks.add(() -> assertFalse(decodedAlloy.get(AdaptiveAlloyBlock.STRIP), path + "：strip 預設 false"));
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
        for (BlockState state : ModBlocks.ADAPTIVE_ALLOY.getStateManager().getStates()) {
            var matched = matching(state, alloy);
            checks.add(() -> assertEquals(1, matched.size(), state + " 恰好一個 variant：" + matched));
            if (matched.size() != 1) continue;
            JsonElement entry = matched.getFirst();
            if (state.get(AdaptiveAlloyBlock.STRIP)) {
                checks.add(() -> assertTrue(entry.isJsonObject() && entry.getAsJsonObject().get("model").getAsString().equals(NS + "block/adaptive_alloy_strip"),
                        "strip=true 對到 adaptive_alloy_strip：" + entry));
            } else {
                checks.add(() -> assertTrue(entry.isJsonArray(), "strip=false 是隨機 variant 陣列：" + entry));
                if (!entry.isJsonArray()) continue;
                var models = new ArrayList<String>();
                entry.getAsJsonArray().forEach(element -> models.add(element.getAsJsonObject().get("model").getAsString()));
                int n = models.size();
                checks.add(() -> assertTrue(n >= 2 && n <= 4, "合金變化圖 N 在 2～4 之間：" + n));
                var wanted = IntStream.rangeClosed(1, n).mapToObj(i -> NS + "block/adaptive_alloy_" + i).toList();
                checks.add(() -> assertEquals(wanted, models, "隨機 variant 依序是 adaptive_alloy_1～_N"));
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
        checks.add(() -> assertFaces(model("adaptive_alloy_strip"), Map.of("south", "#strip", "west", "#strip", "north", "#strip", "east", "#strip", "up", "#base", "down", "#base"),
                "adaptive_alloy_strip"));
        for (int lamp = 0; lamp <= 5; lamp++) {
            JsonObject lampModel = model(LAMP_MODELS.get(lamp));
            String label = LAMP_MODELS.get(lamp);
            String texture = NS + "block/chamber_lamp_" + LAMP_TEXTURES.get(lamp);
            checks.add(() -> assertEquals(NS + "block/chamber_controller_template", lampModel.get("parent").getAsString(), label + " 的 parent"));
            checks.add(() -> assertEquals(texture, lampModel.getAsJsonObject("textures").get("lamp").getAsString(), label + " 的燈條材質"));
        }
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
        checks.add(() -> assertTrue(models.contains(NS + "item/adaptive_alloy"), "合金的 item 模型"));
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
        checks.add(() -> assertTrue(textures.containsAll(required), "spec 5.5 列的材質都有模型引用：缺 " + required.stream().filter(t -> !textures.contains(t)).toList()));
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
        for (BlockState state : ModBlocks.QUANTUM_BULKHEAD.getStateManager().getStates()) {
            int panel = state.get(QuantumBulkheadBlock.PANEL);
            boolean cross = panel != 0 && ((panel - 1) / 5 == 2 || (panel - 1) % 5 == 2);
            boolean lit = !state.get(QuantumBulkheadBlock.OPEN) && !state.get(QuantumBulkheadBlock.HOME_MARKER) && cross;
            checks.add(() -> assertEquals(lit, state.getLuminance() > 0, state + "：只有關門、已拼好、不是回家門、在十字上的 9 格發光：" + state.getLuminance()));
        }
        for (BlockState state : ModBlocks.ADAPTIVE_ALLOY.getStateManager().getStates()) {
            boolean strip = state.get(AdaptiveAlloyBlock.STRIP);
            checks.add(() -> assertEquals(strip, state.getLuminance() > 0, state + "：一般合金不發光，燈條格發光：" + state.getLuminance()));
        }
        assertAll(checks);
    }

    // ---- helpers ----

    private static String tile(int row, int col) {
        return NS + "block/quantum_door_cross_" + String.format("%02d", row * 5 + col);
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
