package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.quantumchamber.chamber.M7HomeFeedback.Reason;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M7 T7-2（T7 設計稿 8.1、plan :370、:383；spec §11 :320–322）：回程在地提示的 key 與兩份 locale。每個 {@link Reason} 都有 key、兩份 locale 都有翻譯；
 * m7 與維護（maintenance）的 key 集合在 zh_tw 與 en_us 相同；值不帶 UUID 樣式、schema、token、SID 或格式化參數；到達 title 的 key 存在；spec 原文的字句逐字相同。
 */
class M7HomeFeedbackTest {
    private static final Pattern UUID_LIKE = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    /** 「SID」當成一個詞（英文的 inside 之類不算）。 */
    private static final Pattern SID_WORD = Pattern.compile("(?i)\\bsid\\b");
    private static final List<String> PREFIXES =List.of("message.quantumchamber.m7.", "title.quantumchamber.m7.", "message.quantumchamber.maintenance.");

    /** 每個原因都有 key（互不重複），而且 zh_tw、en_us 都有非空白的翻譯（mutation「en_us 缺一個 key」的殺手）。 */
    @Test void everyReasonHasKeyInBothLocales() throws Exception {
        var zh = lang("zh_tw");
        var en = lang("en_us");
        var keys = new HashSet<String>();
        var checks = new ArrayList<Executable>();
        for (var reason : Reason.values()) {
            var key = M7HomeFeedback.key(reason);
            checks.add(() -> assertTrue(key != null && !key.isBlank() && keys.add(key), "M7_FEEDBACK_KEY_DUPLICATE：每個原因一個不重複的 key：" + reason + " → " + key));
            for (var locale : List.of(zh, en))
                checks.add(() -> assertTrue(locale.has(key) && !locale.get(key).getAsString().isBlank(),
                        "M7_FEEDBACK_KEY_MISSING：" + (locale == zh ? "zh_tw" : "en_us") + " 缺少 " + reason + " 的 key：" + key));
        }
        assertAll(checks);
    }

    /** m7、維護的 key 集合在 zh_tw 與 en_us 相同（plan :383「兩份 locale 同 key」）。 */
    @Test void localesShareM7AndMaintenanceKeys() throws Exception {
        var zh = scoped(lang("zh_tw"));
        var en = scoped(lang("en_us"));
        assertEquals(zh, en, "M7_FEEDBACK_LOCALE_KEYS_DIFFER：兩份 locale 的 m7／maintenance key 集合必須相同");
    }

    /** 值不帶 UUID 樣式、schema、token、SID 或格式化參數（spec §11 :320）；原因的 key 都在這個檢查範圍（m7、maintenance 或沿用的 M5 通道關閉）。 */
    @Test void valuesCarryNoIdentifiers() throws Exception {
        var checks = new ArrayList<Executable>();
        var used = new TreeSet<String>();
        for (var reason : Reason.values()) used.add(M7HomeFeedback.key(reason));
        for (var name : List.of("zh_tw", "en_us")) {
            var lang = lang(name);
            var keys = new TreeSet<>(scoped(lang));
            for (var key : used) if (lang.has(key)) keys.add(key);
            for (var key : keys) {
                var value = lang.get(key).getAsString();
                var lower = value.toLowerCase(Locale.ROOT);
                checks.add(() -> assertTrue(!UUID_LIKE.matcher(value).find() && !lower.contains("schema") && !lower.contains("token") && !SID_WORD.matcher(value).find()
                        && !value.contains("%") && !value.contains("{"), "M7_FEEDBACK_VALUE_LEAKS：" + name + " " + key + " 不得帶 UUID／schema／token／SID／格式化參數：" + value));
            }
        }
        assertAll(checks);
    }

    /** 到達提示是 title key（{@code title.quantumchamber.m7.home_arrived}），兩份 locale 都有。 */
    @Test void arrivalTitleKeyExists() throws Exception {
        var key = M7HomeFeedback.key(Reason.HOME_ARRIVED);
        assertEquals("title.quantumchamber.m7.home_arrived", key, "M7_FEEDBACK_TITLE_KEY：到達提示的 key");
        assertAll(
                () -> assertTrue(lang("zh_tw").has(key), "M7_FEEDBACK_TITLE_MISSING：zh_tw 缺少到達 title"),
                () -> assertTrue(lang("en_us").has(key), "M7_FEEDBACK_TITLE_MISSING：en_us 缺少到達 title"));
    }

    /** spec 原文的字句逐字相同（spec §4.1 :83、§7 :198、§8 :221、v1.6 B :465）；通道關閉沿用 M5 的 key。 */
    @Test void specTextsAreVerbatim() throws Exception {
        var zh = lang("zh_tw");
        var checks = new ArrayList<Executable>();
        for (var pair : List.of(List.of(Reason.CHECKING_ROOT, "正在檢查原艙…"), List.of(Reason.CHECK_TIMEOUT, "原艙檢查逾時，請稍後重試"),
                List.of(Reason.CHAMBER_BUSY, "這座艙已有旅程進行中"), List.of(Reason.HOME_ARRIVED, "已回到原本世界。"))) {
            var key = M7HomeFeedback.key((Reason) pair.get(0));
            checks.add(() -> assertTrue(zh.has(key) && pair.get(1).equals(zh.get(key).getAsString()), "M7_FEEDBACK_SPEC_TEXT：zh_tw 的 " + key + " 必須逐字是「" + pair.get(1) + "」"));
        }
        checks.add(() -> assertEquals(dev.quantumchamber.collapse.CollapseService.MESSAGE_PASSAGE_CLOSED, M7HomeFeedback.key(Reason.PASSAGE_CLOSED),
                "M7_FEEDBACK_PASSAGE_CLOSED_KEY：通道關閉沿用 M5 的 key"));
        checks.add(() -> assertEquals(EnumSet.allOf(Reason.class).size(), Reason.values().length));
        assertAll(checks);
    }

    // ---- fixture ----

    private static Set<String> scoped(JsonObject lang) {
        var keys = new TreeSet<String>();
        for (var key : lang.keySet()) if (PREFIXES.stream().anyMatch(key::startsWith)) keys.add(key);
        return keys;
    }

    private static JsonObject lang(String name) throws Exception {
        try (var stream = M7HomeFeedbackTest.class.getResourceAsStream("/assets/quantumchamber/lang/" + name + ".json")) {
            assertTrue(stream != null, "找不到 lang：" + name);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
