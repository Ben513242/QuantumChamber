package dev.quantumchamber.registry;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 V18 的資料檔部分（spec 6.1.4、6.1.2、[D-39]）：3 個有序配方（圖形、材料、產出、category）、3 個掉落表（掉自己、{@code survives_explosion}、不帶任何 function：控制器不帶
 * block entity 資料）、3 個配方書進度（父進度 {@code minecraft:recipes/root}、{@code inventory_changed} 解鎖、獎勵是配方、沒有 display：不出現在進度畫面）、4 個方塊 tag
 * （{@code "replace": false}，值是三種方塊）。期望值逐字寫在這裡（不讀 production 常數）；JSON 以結構比較（物件的鍵不論順序，陣列照順序；tag 的值以集合比較）。
 */
class M9RecipeResourceTest {
    private static final Set<String> CHAMBER_BLOCKS = Set.of("quantumchamber:adaptive_alloy", "quantumchamber:quantum_bulkhead", "quantumchamber:chamber_controller");

    @Test
    void recipesLootAdvancementsTagsEqualSpec() throws IOException {
        List<Executable> checks = new ArrayList<>();
        expect(checks, "/data/quantumchamber/recipe/adaptive_alloy.json", """
                {"type": "minecraft:crafting_shaped", "category": "building",
                 "key": {"I": {"item": "minecraft:iron_ingot"}, "O": {"item": "minecraft:obsidian"}, "A": {"item": "minecraft:amethyst_shard"}},
                 "pattern": ["IOI", "OAO", "IOI"],
                 "result": {"id": "quantumchamber:adaptive_alloy", "count": 8}}
                """);
        expect(checks, "/data/quantumchamber/recipe/quantum_bulkhead.json", """
                {"type": "minecraft:crafting_shaped", "category": "redstone",
                 "key": {"A": {"item": "quantumchamber:adaptive_alloy"}, "S": {"item": "minecraft:amethyst_shard"}, "E": {"item": "minecraft:ender_pearl"}},
                 "pattern": ["ASA", "SES", "ASA"],
                 "result": {"id": "quantumchamber:quantum_bulkhead", "count": 5}}
                """);
        expect(checks, "/data/quantumchamber/recipe/chamber_controller.json", """
                {"type": "minecraft:crafting_shaped", "category": "redstone",
                 "key": {"A": {"item": "quantumchamber:adaptive_alloy"}, "Y": {"item": "minecraft:ender_eye"}, "E": {"item": "minecraft:echo_shard"},
                         "C": {"item": "minecraft:comparator"}, "R": {"item": "minecraft:redstone_block"}},
                 "pattern": ["AYA", "ECE", "ARA"],
                 "result": {"id": "quantumchamber:chamber_controller", "count": 1}}
                """);
        for (String id : List.of("adaptive_alloy", "quantum_bulkhead", "chamber_controller")) {
            expect(checks, "/data/quantumchamber/loot_table/blocks/" + id + ".json", """
                    {"type": "minecraft:block",
                     "pools": [{"rolls": 1.0, "bonus_rolls": 0.0, "conditions": [{"condition": "minecraft:survives_explosion"}],
                                "entries": [{"type": "minecraft:item", "name": "quantumchamber:%s"}]}],
                     "random_sequence": "quantumchamber:blocks/%s"}
                    """.formatted(id, id));
        }
        expect(checks, "/data/quantumchamber/advancement/recipes/building/adaptive_alloy.json", advancement("has_amethyst_shard", "minecraft:amethyst_shard", "adaptive_alloy"));
        for (String id : List.of("quantum_bulkhead", "chamber_controller")) {
            expect(checks, "/data/quantumchamber/advancement/recipes/redstone/" + id + ".json", advancement("has_adaptive_alloy", "quantumchamber:adaptive_alloy", id));
        }
        for (String tag : List.of("mineable/pickaxe", "needs_iron_tool", "wither_immune", "dragon_immune")) {
            var json = read("/data/minecraft/tags/block/" + tag + ".json").getAsJsonObject();
            checks.add(() -> assertEquals(Set.of("replace", "values"), json.keySet(), tag + " 只有 replace 與 values"));
            checks.add(() -> assertEquals(false, json.get("replace").getAsBoolean(), tag + " 的 replace 是 false"));
            var values = new HashSet<String>();
            json.getAsJsonArray("values").forEach(value -> values.add(value.getAsString()));
            checks.add(() -> assertEquals(3, json.getAsJsonArray("values").size(), tag + " 恰列三個值"));
            checks.add(() -> assertEquals(CHAMBER_BLOCKS, values, tag + " 列三種方塊"));
        }
        assertAll(checks);
    }

    /** 配方書進度（原版 recipe 進度的格式）：拿到 {@code item} 時（{@code inventory_changed}）或已有配方時完成，獎勵是 {@code quantumchamber:<recipe>}，沒有 display。 */
    private static String advancement(String criterion, String item, String recipe) {
        return """
                {"parent": "minecraft:recipes/root",
                 "criteria": {"%1$s": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": "%2$s"}]}},
                              "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": "quantumchamber:%3$s"}}},
                 "requirements": [["has_the_recipe", "%1$s"]],
                 "rewards": {"recipes": ["quantumchamber:%3$s"]}}
                """.formatted(criterion, item, recipe);
    }

    private static void expect(List<Executable> checks, String path, String expected) throws IOException {
        var actual = read(path);
        var wanted = JsonParser.parseString(expected);
        checks.add(() -> assertEquals(wanted, actual, path + " 等於 spec"));
    }

    private static JsonElement read(String path) throws IOException {
        try (InputStream stream = M9RecipeResourceTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, "資源不存在：" + path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
    }
}
