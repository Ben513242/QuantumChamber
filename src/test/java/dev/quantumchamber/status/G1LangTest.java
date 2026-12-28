package dev.quantumchamber.status;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * G1 V03：「艙體狀態查詢＋新手指引」的 lang key。後續各片（報告、讀取、指令、望遠鏡）用字面 key 組字句，
 * 漏一個 key 或兩份語言檔不同步，玩家就看到原始 key。key 以字面值寫在這裡，不信任 production 的字串。
 */
class G1LangTest {
    private static final String STATUS = "message.quantumchamber.status.";
    private static final String GUIDE = "advancements.quantumchamber.guide.";
    private static final String BOOK = "book.quantumchamber.manual.";

    private static final List<String> STATUS_SUFFIXES = List.of(
            "title", "this.origin", "this.origin_unsized", "this.origin_unregistered", "this.projection", "this.projection_unsized", "this.unrecognized",
            "size.standard", "size.advanced", "place.home_world", "place.nether", "place.end", "place.universe",
            "power.origin", "power.other", "powered.yes", "powered.no", "enabled.yes", "enabled.no",
            "structure.complete", "structure.incomplete", "structure.unknown", "fault.shell", "fault.bulkhead", "fault.mixed",
            "lamp", "lamp.off", "lamp.idle", "lamp.ready", "lamp.trip", "lamp.passage", "lamp.dead", "corridor", "separator.list", "separator.reason",
            "root.ready", "root.low", "root.disabled", "root.invalid", "root.destroyed", "root.identity", "root.unloaded", "root.unknown",
            "last.powered", "last.off", "last.returning", "last.unknown", "last.enabled", "last.disabled",
            "depart.sealed", "depart.passage", "depart.trip", "depart.waiting", "depart.busy", "depart.ready_notice", "depart.ready", "depart.blocked", "depart.can",
            "depart.soon", "depart.soon_root", "depart.unknown", "next",
            "reason.registry", "reason.dead", "reason.identity", "reason.entry_unverified", "reason.dimension", "reason.world_unsupported", "reason.structure", "reason.overlap",
            "reason.unpowered", "reason.disabled", "reason.root_unpowered", "reason.root_disabled", "reason.root_invalid", "reason.root_identity",
            "reason.door_fault", "reason.rearm", "reason.entry_retry", "reason.origin_retry",
            "advice.admin", "advice.dead", "advice.dimension", "advice.world_unsupported", "advice.structure", "advice.mixed", "advice.projection_structure", "advice.overlap",
            "advice.unpowered", "advice.disabled", "advice.root_unpowered", "advice.root_disabled", "advice.root_invalid",
            "advice.door_fault", "advice.rearm", "advice.entry_retry", "advice.origin_retry",
            "step.enter", "step.effect", "step.crew", "step.close", "note.root_check",
            "chosen.ready", "chosen.no_projection", "chosen.already_there", "chosen.dimension", "chosen.unavailable",
            "error.target", "error.owner", "error.unreadable");
    private static final List<String> GUIDE_SUFFIXES = List.of(
            "basics.title", "basics.description", "controller.title", "controller.description",
            "quantum_state.title", "quantum_state.description", "first_crossing.title", "first_crossing.description");
    private static final List<String> BOOK_SUFFIXES = List.of(
            "title", "prologue.1", "prologue.2", "page.1", "page.2", "page.3", "page.4", "page.5", "page.6", "page.7", "page.8");

    private static final List<String> DATA_FILES = List.of(
            "/data/quantumchamber/advancement/guide/basics.json",
            "/data/quantumchamber/advancement/guide/controller.json",
            "/data/quantumchamber/advancement/guide/quantum_state.json",
            "/data/quantumchamber/advancement/guide/first_crossing.json",
            "/data/quantumchamber/loot_table/guide/manual.json");

    private static final Pattern PLACEHOLDER = Pattern.compile("%s");

    private static List<String> allKeys() {
        var keys = new ArrayList<String>();
        STATUS_SUFFIXES.forEach(s -> keys.add(STATUS + s));
        GUIDE_SUFFIXES.forEach(s -> keys.add(GUIDE + s));
        BOOK_SUFFIXES.forEach(s -> keys.add(BOOK + s));
        return keys;
    }

    @Test
    void everyG1KeyExistsInBothLanguagesAndIsNotBlank() throws Exception {
        var zh = lang("zh_tw");
        var en = lang("en_us");
        for (var key : allKeys()) {
            assertTrue(zh.has(key), "zh_tw 缺 " + key);
            assertTrue(en.has(key), "en_us 缺 " + key);
            assertFalse(zh.get(key).getAsString().isEmpty(), "zh_tw 空字串：" + key);
            assertFalse(en.get(key).getAsString().isEmpty(), "en_us 空字串：" + key);
        }
        assertEquals(allKeys().size(), new TreeSet<>(allKeys()).size(), "測試的 key 清單不能有重複");
    }

    /** 程式用 %s 依序填值：兩種語言的 %s 個數不同，就會在其中一種語言少填或多填。 */
    @Test
    void placeholderCountsMatchBetweenLanguages() throws Exception {
        var zh = lang("zh_tw");
        var en = lang("en_us");
        for (var key : allKeys()) {
            assertEquals(count(en.get(key).getAsString()), count(zh.get(key).getAsString()), "%s 個數兩種語言要相同：" + key);
        }
    }

    /** 成就與戰利品表引用的每個 translate key 都存在於兩份語言檔，而且引用到的 key 就是附錄 B 的 key。 */
    @Test
    void translateKeysUsedByAdvancementsAndLootTableExistInBothLanguages() throws Exception {
        var zh = lang("zh_tw");
        var en = lang("en_us");
        var listed = new TreeSet<>(allKeys());
        var used = new ArrayList<String>();
        for (var path : DATA_FILES) {
            collectTranslate(json(path), used);
        }
        // 4 個成就各 title／description，加手冊書名與 10 頁（2 頁序章、8 頁正文）
        assertEquals(4 * 2 + 1 + 10, used.size(), "成就與戰利品表的 translate 引用數");
        for (var key : used) {
            assertTrue(zh.has(key), "zh_tw 缺資料檔引用的 " + key);
            assertTrue(en.has(key), "en_us 缺資料檔引用的 " + key);
            assertTrue(listed.contains(key), "資料檔引用的 key 不在附錄 B 清單：" + key);
        }
    }

    private static int count(String text) {
        return (int) PLACEHOLDER.matcher(text).results().count();
    }

    private static void collectTranslate(JsonElement element, List<String> out) {
        if (element.isJsonObject()) {
            var object = element.getAsJsonObject();
            for (var entry : object.entrySet()) {
                if (entry.getKey().equals("translate") && entry.getValue().isJsonPrimitive()) {
                    out.add(entry.getValue().getAsString());
                } else {
                    collectTranslate(entry.getValue(), out);
                }
            }
        } else if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(child -> collectTranslate(child, out));
        }
    }

    private static JsonObject lang(String name) throws Exception {
        return json("/assets/quantumchamber/lang/" + name + ".json").getAsJsonObject();
    }

    private static JsonElement json(String resource) throws Exception {
        try (var stream = G1LangTest.class.getResourceAsStream(resource)) {
            assertNotNull(stream, "資源不在 classpath：" + resource);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
    }
}
