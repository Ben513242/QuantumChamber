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
 * G2 J2、J3（spec 第 4 節）：{@code /quantumchamber journal} 與成就的字句。兩份 locale 都逐字等於 spec（使用者已確認的字句），而且
 * {@code message.quantumchamber.journal.*}、{@code advancements.quantumchamber.exploration.*} 恰是這些 key。
 * 防的是之後改同兩個檔時改壞或漏掉字句：GameTest 只比對翻譯 key，看不到 lang 檔的內容。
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
            List.of("unavailable", "旅行資料無法讀取：剛重新載入設定就稍後再試，一直出現請找管理員。",
                    "Travel data can't be read. If settings were just reloaded, try again later; if it keeps happening, ask an admin."),
            List.of("corrupt", "探險紀錄資料損壞，無法讀取；旅行不受影響。", "Your journal data is damaged and cannot be read; travel is not affected."),
            List.of("target_button", "[指定]", "[Choose]"),
            List.of("target_button_hover", "由你關門出發時，走廊左邊第一扇門會變成金色，通往這裡",
                    "When you close the door to depart, the first door on the left of the corridor turns gold and leads here"),
            List.of("target_active", "[已指定]", "[Chosen]"),
            List.of("target_active_hover", "點一下取消指定", "Click to clear this choice"),
            List.of("targeted", "已指定：%s。由你關門出發時，走廊左邊第一扇門會變成金色，通往那裡；你用的艙要先到過那個宇宙。",
                    "Chose %s. When you close the door to depart, the first door on the left of the corridor turns gold and leads there. The chamber you use must have been to that universe before."),
            List.of("target_cleared", "已取消指定。", "Choice cleared."),
            List.of("target_none", "目前沒有指定宇宙。", "You have not chosen a universe."),
            List.of("target_current", "已指定：%s", "Chosen: %s"),
            List.of("with_kind", "%s（%s）", "%s (%s)"),
            List.of("kind.normal", "普通", "normal"),
            List.of("kind.amplified", "巨大化", "amplified"),
            List.of("kind.large_biomes", "巨大生態域", "large biomes"),
            List.of("kind.spiral", "螺旋", "spiral"),
            List.of("kind.flooded", "淹水", "flooded"));

    /** 1.7.0 S1：剛進走廊時對指定門的說明。 */
    private static final String C = "message.quantumchamber.chosen.";
    private static final List<List<String>> CHOSEN = List.of(
            List.of("door", "左邊第一扇金色的門通往 %s。", "The gold door, first on the left, leads to %s."),
            List.of("named", "%s「%s」", "%s \"%s\""),
            List.of("refused.dimension", "這一趟沒有金色的門：地獄與終界的艙去不了 %s。", "No gold door on this trip: chambers in the Nether and the End cannot reach %s."),
            List.of("refused.already_there", "這一趟沒有金色的門：你已經在 %s。", "No gold door on this trip: you are already in %s."),
            List.of("refused.unavailable", "這一趟沒有金色的門：%s 目前去不了。", "No gold door on this trip: %s cannot be reached right now."),
            List.of("refused.no_projection", "這一趟沒有金色的門：這座艙在 %s 還沒有可用的投影艙。", "No gold door on this trip: this chamber has no usable projection chamber in %s yet."));

    /**
     * J3：成就的標題與說明（spec 第 4 節「另一個世界：第一次穿過量子膜，抵達平行宇宙。」這種寫法以第一個冒號分成標題與說明）。分頁的根 {@code journal} 的標題是「成就分頁」那一列；
     * 說明沿用「另一個世界」的字句，用獨立的 key（使用者 2026-12-17 選甲，原文在 G2 note「J3 開工前的裁示」）。
     */
    private static final String A = "advancements.quantumchamber.exploration.";
    private static final String ANOTHER_WORLD_ZH = "第一次穿過量子膜，抵達平行宇宙。", ANOTHER_WORLD_EN = "Cross a quantum membrane into a parallel universe for the first time.";
    private static final List<List<String>> ADVANCEMENTS = List.of(
            List.of("journal.title", "量子探險", "Quantum Exploration"),
            List.of("journal.description", ANOTHER_WORLD_ZH, ANOTHER_WORLD_EN),
            List.of("another_world.title", "另一個世界", "Another World"),
            List.of("another_world.description", ANOTHER_WORLD_ZH, ANOTHER_WORLD_EN),
            List.of("safe_return.title", "平安回家", "Safe Return"),
            List.of("safe_return.description", "從投影艙回到原本的世界。", "Return home from a projection chamber."),
            List.of("deja_vu.title", "似曾相識", "Déjà Vu"),
            List.of("deja_vu.description", "再次抵達同一個平行宇宙。", "Arrive in the same parallel universe again."));

    @Test
    void journalMessagesMatchTheSpecInBothLocales() throws IOException {
        assertAll(checks(P, TEXTS, "journal"));
    }

    /** 1.8.0 S4：新增一種地形時要一起補名稱，不然玩家會在紀錄裡看到翻譯 key。 */
    @Test
    void everyTerrainKindHasAName() {
        var named = TEXTS.stream().map(text -> text.get(0)).filter(key -> key.startsWith("kind.")).collect(Collectors.toSet());
        assertEquals(java.util.Arrays.stream(dev.quantumchamber.universe.OverworldPreset.values()).map(kind -> "kind." + kind.id()).collect(Collectors.toSet()), named);
    }

    @Test
    void chosenDoorMessagesExistInBothLocales() throws IOException {
        assertAll(checks(C, CHOSEN, "chosen"));
    }

    @Test
    void advancementTextsMatchTheSpecInBothLocales() throws IOException {
        assertAll(checks(A, ADVANCEMENTS, "advancement"));
    }

    /** 兩份 locale 的 {@code prefix + 第 0 欄} 逐字等於第 1 欄（zh_tw）與第 2 欄（en_us），而且以 {@code prefix} 開頭的 key 恰是這些。 */
    private static List<Executable> checks(String prefix, List<List<String>> texts, String what) throws IOException {
        JsonObject zh = lang("zh_tw");
        JsonObject en = lang("en_us");
        var checks = new ArrayList<Executable>();
        for (var text : texts) {
            String key = prefix + text.get(0);
            checks.add(() -> assertEquals(text.get(1), zh.has(key) ? zh.get(key).getAsString() : null, "zh_tw 逐字等於 spec 第 4 節：" + key));
            checks.add(() -> assertEquals(text.get(2), en.has(key) ? en.get(key).getAsString() : null, "en_us 逐字等於 spec 第 4 節：" + key));
        }
        var expectedKeys = texts.stream().map(text -> prefix + text.get(0)).collect(Collectors.toSet());
        checks.add(() -> assertEquals(expectedKeys, zh.keySet().stream().filter(key -> key.startsWith(prefix)).collect(Collectors.toSet()), "zh_tw 沒有多餘或缺少的 " + what + " key"));
        checks.add(() -> assertEquals(expectedKeys, en.keySet().stream().filter(key -> key.startsWith(prefix)).collect(Collectors.toSet()), "en_us 沒有多餘或缺少的 " + what + " key"));
        return checks;
    }

    private static JsonObject lang(String locale) throws IOException {
        String path = "/assets/quantumchamber/lang/" + locale + ".json";
        try (InputStream stream = ExplorationLangTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, "資源不存在：" + path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
