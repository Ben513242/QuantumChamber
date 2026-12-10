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
import org.junit.jupiter.api.Test;

/**
 * M9（spec 6.1.2、第 10 節、V08）：M9 新增的 lang key。兩份 locale 都有、不是空白，zh_tw 逐字等於 spec。T1 只有合金的方塊名稱；之後各片追加提示的 key。
 */
class M9LangTest {
    private static final String ALLOY = "block.quantumchamber.adaptive_alloy";

    @Test
    void alloyBlockNameInBothLocales() throws IOException {
        JsonObject zh = lang("zh_tw");
        JsonObject en = lang("en_us");
        assertAll(
                () -> assertTrue(zh.has(ALLOY) && en.has(ALLOY), "兩份 locale 都有 " + ALLOY),
                () -> assertEquals("自適應合金", zh.get(ALLOY).getAsString(), "zh_tw 逐字等於 spec 6.1.2"),
                () -> assertEquals("Adaptive Alloy", en.get(ALLOY).getAsString(), "en_us 等於 spec 6.1.2"));
    }

    private static JsonObject lang(String locale) throws IOException {
        String path = "/assets/quantumchamber/lang/" + locale + ".json";
        try (InputStream stream = M9LangTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, "資源不存在：" + path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
