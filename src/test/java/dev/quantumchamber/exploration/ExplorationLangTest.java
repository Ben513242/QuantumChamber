package dev.quantumchamber.exploration;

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
 * G2 J2（spec 第 4 節）：{@code /quantumchamber journal} 的字句。兩份 locale 都逐字等於 spec（使用者已確認的字句），而且 {@code message.quantumchamber.journal.*} 恰是這些 key。
 * 防的是之後的片（J3 的成就字句也改同兩個檔）改壞或漏掉字句：GameTest 只比對翻譯 key，看不到 lang 檔的內容。
 */
class ExplorationLangTest {
    private static final String P = "message.quantumchamber.journal.";
    private static final List<List<String>> TEXTS = List.of(
            List.of("header", "量子探險紀錄：到過 %s 個宇宙，回家 %s 次", "Quantum journal: %s universes visited, %s returns home"),
            List.of("location", "你現在在：%s", "You are in: %s"),
            List.of("entry_named", "%s「%s」：到過 %s 次，初次第 %s 天，最近第 %s 天，最近從 %s 出發", "%s \"%s\": %s visits, first on day %s, last on day %s, last from %s"),
            List.of("entry", "%s：到過 %s 次，初次第 %s 天，最近第 %s 天，最近從 %s 出發", "%s: %s visits, first on day %s, last on day %s, last from %s"),
            List.of("note", "　備註：%s", "　Note: %s"),
            List.of("home", "原本世界：回家 %s 次，最近第 %s 天", "Home world: %s returns, last on day %s"),
            List.of("place.home_world", "原本世界", "the home world"),
            List.of("place.nether", "%s（地獄）", "%s (Nether)"),
            List.of("place.end", "%s（終界）", "%s (End)"),
            List.of("place.corridor", "量子走廊", "the quantum corridor"),
            List.of("place.other", "不在平行宇宙", "not in a parallel universe"),
            List.of("uncataloged", "已不在宇宙目錄中", "no longer in the universe catalog"),
            List.of("page", "第 %s／%s 頁", "Page %s of %s"),
            List.of("empty", "你還沒有到過任何平行宇宙。", "You have not visited any parallel universe yet."),
            List.of("named", "已把 %s 取名為「%s」。", "Named %s \"%s\"."),
            List.of("name_cleared", "已清除 %s 的名字。", "Cleared the name of %s."),
            List.of("noted", "已更新 %s 的備註。", "Updated the note for %s."),
            List.of("note_cleared", "已清除 %s 的備註。", "Cleared the note for %s."),
            List.of("not_found", "你的紀錄裡沒有 %s。", "%s is not in your journal."),
            List.of("invalid_text", "名字最多 24 個字、備註最多 100 個字，而且不能有格式碼或控制字元。",
                    "Names are up to 24 characters and notes up to 100, without formatting codes or control characters."),
            List.of("owner_only", "只能由玩家本人查看或修改自己的探險紀錄。", "Only you can view or change your own journal."),
            List.of("unavailable", "旅行資料暫時無法讀取，請稍後再試。", "Travel data is temporarily unavailable. Try again later."),
            List.of("corrupt", "探險紀錄資料損壞，無法讀取；旅行不受影響。", "Your journal data is damaged and cannot be read; travel is not affected."));

    @Test
    void journalMessagesMatchTheSpecInBothLocales() throws IOException {
        JsonObject zh = lang("zh_tw");
        JsonObject en = lang("en_us");
        var checks = new ArrayList<Executable>();
        for (var text : TEXTS) {
            String key = P + text.get(0);
            checks.add(() -> assertEquals(text.get(1), zh.has(key) ? zh.get(key).getAsString() : null, "zh_tw 逐字等於 spec 第 4 節：" + key));
            checks.add(() -> assertEquals(text.get(2), en.has(key) ? en.get(key).getAsString() : null, "en_us 逐字等於 spec 第 4 節：" + key));
        }
        var expectedKeys = TEXTS.stream().map(text -> P + text.get(0)).collect(Collectors.toSet());
        checks.add(() -> assertEquals(expectedKeys, zh.keySet().stream().filter(key -> key.startsWith(P)).collect(Collectors.toSet()), "zh_tw 沒有多餘或缺少的 journal key"));
        checks.add(() -> assertEquals(expectedKeys, en.keySet().stream().filter(key -> key.startsWith(P)).collect(Collectors.toSet()), "en_us 沒有多餘或缺少的 journal key"));
        assertAll(checks);
    }

    private static JsonObject lang(String locale) throws IOException {
        String path = "/assets/quantumchamber/lang/" + locale + ".json";
        try (InputStream stream = ExplorationLangTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, "資源不存在：" + path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
