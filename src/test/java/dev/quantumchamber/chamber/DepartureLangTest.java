package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * 投影艙電路 V11（spec 4.3、[D-8]）：從投影艙出發時 A 不合格的三句。兩份 locale 都逐字等於 spec 與 plan 的字句，而且 {@code message.quantumchamber.depart.*} 恰是這三個 key。
 * 防的是之後改同兩個檔時改壞或漏掉字句：GameTest 只比對翻譯 key，看不到 lang 檔的內容。比照 {@code ExplorationLangTest}。
 */
class DepartureLangTest {
    private static final String P = "message.quantumchamber.depart.";
    private static final List<List<String>> TEXTS = List.of(
            List.of("root_unpowered", "原艙沒有供電，投影艙不能出發。", "The origin chamber has no power; this projection chamber cannot depart."),
            List.of("root_disabled", "原艙已停用，投影艙不能出發。", "The origin chamber is disabled; this projection chamber cannot depart."),
            List.of("root_invalid", "原艙結構不完整，投影艙不能出發。", "The origin chamber's structure is incomplete; this projection chamber cannot depart."));

    @Test
    void departureRejectionTextsMatchTheSpecInBothLocales() throws IOException {
        JsonObject zh = lang("zh_tw");
        JsonObject en = lang("en_us");
        var checks = new ArrayList<Executable>();
        for (var text : TEXTS) {
            String key = P + text.get(0);
            checks.add(() -> assertEquals(text.get(1), zh.has(key) ? zh.get(key).getAsString() : null, "zh_tw 逐字等於 spec 4.3：" + key));
            checks.add(() -> assertEquals(text.get(2), en.has(key) ? en.get(key).getAsString() : null, "en_us 逐字等於 plan 的字句：" + key));
        }
        var expectedKeys = TEXTS.stream().map(text -> P + text.get(0)).collect(Collectors.toSet());
        checks.add(() -> assertEquals(expectedKeys, zh.keySet().stream().filter(key -> key.startsWith(P)).collect(Collectors.toSet()), "zh_tw 沒有多餘或缺少的 depart key"));
        checks.add(() -> assertEquals(expectedKeys, en.keySet().stream().filter(key -> key.startsWith(P)).collect(Collectors.toSet()), "en_us 沒有多餘或缺少的 depart key"));
        assertAll(checks);
    }

    private static JsonObject lang(String locale) throws IOException {
        String path = "/assets/quantumchamber/lang/" + locale + ".json";
        try (InputStream stream = DepartureLangTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, "資源不存在：" + path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
