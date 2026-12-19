package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 小收尾 1.3.2 spec 2.2：原本寫死在程式裡的 14 則中文提示改走語言檔。
 * 漏 key 時玩家在遊戲裡直接看到 key 字串；中文字句被意外改掉時，中文玩家看到的提示就變了。
 * key 與 zh_tw 字句以字面值寫在這裡（逐字等於改走語言檔之前寫死的字串），不信任 production 的字串。
 */
class S1LangTest {
    private static final String PREFIX = "message.quantumchamber.";

    private static final Map<String, String> ZH_TW = new LinkedHashMap<>();
    static {
        ZH_TW.put("controller.door_fault", "艙門交易故障，已禁止新啟動；請完成一次成功開／關門以修復。斷電仍可安全返還。");
        ZH_TW.put("controller.unpowered", "艙門已切換；目前未供電。");
        ZH_TW.put("controller.invalid", "艙門已切換；量子功能已停用或結構無效。");
        ZH_TW.put("controller.idle", "已供電保護；請關門、進艙並讓全員取得 QuantumState。");
        ZH_TW.put("controller.ready", "條件已齊，等待啟動。");
        ZH_TW.put("controller.armed", "艙體已進入量子準備、活動或安全返還狀態。");
        ZH_TW.put("candidate.selected", "量子候選已鎖定，等待塌縮");
        ZH_TW.put("candidate.locked", "候選已鎖定。");
        ZH_TW.put("corridor.entity_refused", "量子走廊內不能放置船、盔甲架、展示框、生物等實體；物品未消耗。");
        ZH_TW.put("corridor.entrance_wall", "左右走廊的入口正門位於走廊牆面，不開放切換。");
        ZH_TW.put("corridor.entrance_denied", "入口狀態、身分或操作條件不符，拒絕操作並保持保護。");
        ZH_TW.put("corridor.entrance_busy", "本 tick 幾何預算不足，請稍後再試。");
        ZH_TW.put("corridor.entrance_toggled", "入口艙門已切換。");
        ZH_TW.put("corridor.entrance_unknown", "未知或恢復中的入口身分，保持保護並拒絕操作。");
    }

    @Test
    void everyKeyExistsInBothLanguagesAndIsNotBlank() throws Exception {
        var zh = lang("zh_tw");
        var en = lang("en_us");
        for (var suffix : ZH_TW.keySet()) {
            var key = PREFIX + suffix;
            assertTrue(zh.has(key), "zh_tw 缺 " + key);
            assertTrue(en.has(key), "en_us 缺 " + key);
            assertFalse(zh.get(key).getAsString().isBlank(), "zh_tw 空字串：" + key);
            assertFalse(en.get(key).getAsString().isBlank(), "en_us 空字串：" + key);
        }
    }

    @Test
    void zhTwTextIsExactlyTheOriginalHardcodedText() throws Exception {
        var zh = lang("zh_tw");
        for (var entry : ZH_TW.entrySet())
            assertEquals(entry.getValue(), zh.get(PREFIX + entry.getKey()).getAsString(), "zh_tw 字句和原本寫死的不同：" + entry.getKey());
    }

    private static JsonObject lang(String name) throws Exception {
        try (var stream = S1LangTest.class.getResourceAsStream("/assets/quantumchamber/lang/" + name + ".json")) {
            assertNotNull(stream, "資源不在 classpath：" + name);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
