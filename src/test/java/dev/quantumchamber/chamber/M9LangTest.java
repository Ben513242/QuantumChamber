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
 * M9（spec 6.1.2、第 10 節、V08）：M9 新增的 lang key。兩份 locale 都有、不是空白，zh_tw 逐字等於 spec。T1 是合金的方塊名稱；T6 加放置與生存挖掘被拒的三則；
 * 之後各片追加提示的 key。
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

    /** M9 T6（spec 第 10 節、[D-37]、[D-40]、[D-44]）：放置被拒與生存挖掘被拒的三則提示，兩份 locale 都有，zh_tw 與 en_us 逐字等於 spec。 */
    @Test
    void survivalMessagesInBothLocales() throws IOException {
        JsonObject zh = lang("zh_tw");
        JsonObject en = lang("en_us");
        var texts = java.util.List.of(
                java.util.List.of("message.quantumchamber.m9.place_refused", "量子艙的方塊只能放在主世界、地獄或終界。",
                        "Quantum chamber blocks can only be placed in the Overworld, the Nether or the End."),
                java.util.List.of("message.quantumchamber.m9.mine_refused", "這座艙還有電、正在使用中，或還在核對狀態；斷電並等旅程結束後才挖得動。",
                        "This chamber is powered, in use, or still being checked. Cut the power and wait for any trip to finish before mining it."),
                java.util.List.of("message.quantumchamber.m9.mine_refused_projection", "投影艙與走廊的方塊挖不動。",
                        "Projection chamber and corridor blocks cannot be mined."));
        var checks = new java.util.ArrayList<org.junit.jupiter.api.function.Executable>();
        for (var text : texts) {
            String key = text.get(0);
            checks.add(() -> assertTrue(zh.has(key) && en.has(key), "兩份 locale 都有 " + key));
            checks.add(() -> assertEquals(text.get(1), zh.has(key) ? zh.get(key).getAsString() : null, "zh_tw 逐字等於 spec 第 10 節：" + key));
            checks.add(() -> assertEquals(text.get(2), en.has(key) ? en.get(key).getAsString() : null, "en_us 等於 spec 第 10 節：" + key));
        }
        assertAll(checks);
    }

    /** M9 T8（spec 第 10 節、3.2）：出發被拒的五則提示，兩份 locale 都有，zh_tw 與 en_us 逐字等於 spec（★ 只是 spec 標「取自選項說明」的記號，不在字句裡）。 */
    @Test
    void startRejectedMessagesInBothLocales() throws IOException {
        JsonObject zh = lang("zh_tw");
        JsonObject en = lang("en_us");
        var texts = java.util.List.of(
                java.util.List.of("message.quantumchamber.m9.start_rejected.participant_busy", "有參與者還在另一趟旅程中", "A participant is still on another trip."),
                // 1.3.3 S6：有參與者騎乘時不出發（fix-1-3-3 spec S6）。
                java.util.List.of("message.quantumchamber.m9.start_rejected.participant_riding", "有人正在騎乘，請先下來再出發。", "Someone is riding. Dismount before departing."),
                java.util.List.of("message.quantumchamber.m9.start_rejected.platform_unsupported", "存檔所在的磁碟或系統不支援量子旅行，不能出發。",
                        "This save's drive or system does not support quantum travel."),
                // 1.7.0：C2ME 的預設設定會讓旅程收不了尾（使用者 2026-12-25 裁示）。
                java.util.List.of("message.quantumchamber.m9.start_rejected.storage_replaced", "有模組（例如 C2ME）換掉了存檔方式，旅程會卡住，所以不能出發。解法寫在 README。",
                        "A mod (such as C2ME) replaced world saving, so you cannot depart. See the README."),
                // 1.8.0 S2：來源世界開不出新的宇宙（release-1-8-0 spec S2）。
                java.util.List.of("message.quantumchamber.m9.start_rejected.world_unsupported", "這個世界的地形不支援（例如超平坦、單一生態域），開不出新的宇宙，所以不能出發。",
                        "This world's terrain (such as superflat or single biome) can't open new universes, so you cannot depart."),
                // 1.8.1 S1、S2：人數超過上限；地獄與終界的艙（release-1-8-1 spec）。
                java.util.List.of("message.quantumchamber.m9.start_rejected.crew_too_large", "艙內超過 25 人，一趟最多 25 人；請多出來的人先離開。",
                        "More than 25 players are inside. A trip takes at most 25, so the rest must leave first."),
                java.util.List.of("message.quantumchamber.m9.start_rejected.dimension_unsupported", "地獄與終界的艙不能出發，只有主世界的艙能前往平行宇宙。",
                        "Chambers in the Nether and the End cannot depart. Only Overworld chambers can reach parallel universes."),
                java.util.List.of("message.quantumchamber.m9.start_rejected.data_unavailable", "旅行資料無法讀取：剛重新載入設定就稍後再試，一直出現請找管理員。",
                        "Travel data can't be read. If settings were just reloaded, try again later; if it keeps happening, ask an admin."),
                // 1.4.0 W1：被拒之後空出來會自動出發，字句寫明（release-1-4-0 spec W1）。
                java.util.List.of("message.quantumchamber.m9.start_rejected.corridor_full", "走廊容量已滿，空出來後會自動出發；等待時藥效照常消耗。",
                        "The corridor is full. You will depart automatically once space frees up. The potion keeps running while you wait."),
                // 1.9.0 F4：不是客滿時不說「空出來」（release-1-9-0 spec F4）。
                java.util.List.of("message.quantumchamber.m9.start_rejected.corridor_unavailable", "走廊暫時開不起來，會自動重試；一直這樣時請管理員查看伺服器記錄。",
                        "The corridor can't open right now. It will retry automatically; if this keeps happening, ask an admin to check the server log."),
                java.util.List.of("message.quantumchamber.m9.start_rejected.journal_unavailable", "旅程紀錄暫時寫不進去，請稍後再試。",
                        "The trip record cannot be written right now. Try again later."));
        var checks = new java.util.ArrayList<org.junit.jupiter.api.function.Executable>();
        for (var text : texts) {
            String key = text.get(0);
            checks.add(() -> assertTrue(zh.has(key) && en.has(key), "兩份 locale 都有 " + key));
            checks.add(() -> assertEquals(text.get(1), zh.has(key) ? zh.get(key).getAsString() : null, "zh_tw 逐字等於 spec 第 10 節：" + key));
            checks.add(() -> assertEquals(text.get(2), en.has(key) ? en.get(key).getAsString() : null, "en_us 等於 spec 第 10 節：" + key));
        }
        assertAll(checks);
    }

    /** M9 T9（spec 第 10 節、2.5）：準備的等待提示六則（TAKEOVER 由 T12 加），兩份 locale 都有，zh_tw 與 en_us 逐字等於 spec。 */
    @Test
    void prepareWaitMessagesInBothLocales() throws IOException {
        JsonObject zh = lang("zh_tw");
        JsonObject en = lang("en_us");
        var texts = java.util.List.of(
                java.util.List.of("message.quantumchamber.m9.prepare_wait.loading", "正在載入目的地，請稍候；關門可以取消這趟。",
                        "Loading the destination, please wait. Close the door to cancel this trip."),
                java.util.List.of("message.quantumchamber.m9.prepare_wait.occupied", "目的地的艙位有人，等他離開後繼續；關門可以取消這趟。",
                        "Someone is in the way at the destination chamber; waiting for them to move. Close the door to cancel this trip."),
                java.util.List.of("message.quantumchamber.m9.prepare_wait.confirming", "正在確認旅行資料，請稍候；關門可以取消這趟。",
                        "Confirming travel data, please wait. Close the door to cancel this trip."),
                java.util.List.of("message.quantumchamber.m9.prepare_wait.unstable", "目的地的艙體一直被改動，等它穩定後繼續；關門可以取消這趟。",
                        "The destination chamber keeps being changed; waiting for it to settle. Close the door to cancel this trip."),
                java.util.List.of("message.quantumchamber.m9.prepare_wait.takeover", "目的地的舊艙體還有旅程在進行，等它結束後繼續；關門可以取消這趟。",
                        "The old chamber at the destination still has a trip in progress; waiting for it to finish. Close the door to cancel this trip."),
                java.util.List.of("message.quantumchamber.m9.home_wait.root", "正在確認原艙能不能回，請稍候；關門可以取消這趟。",
                        "Checking whether the home chamber can be reached, please wait. Close the door to cancel this trip."));
        var checks = new java.util.ArrayList<org.junit.jupiter.api.function.Executable>();
        for (var text : texts) {
            String key = text.get(0);
            checks.add(() -> assertTrue(zh.has(key) && en.has(key), "兩份 locale 都有 " + key));
            checks.add(() -> assertEquals(text.get(1), zh.has(key) ? zh.get(key).getAsString() : null, "zh_tw 逐字等於 spec 第 10 節：" + key));
            checks.add(() -> assertEquals(text.get(2), en.has(key) ? en.get(key).getAsString() : null, "en_us 等於 spec 第 10 節：" + key));
        }
        assertAll(checks);
    }

    /** M9 T10（spec 第 10 節、2.3）：準備逾時取消的提示，兩份 locale 都有，zh_tw 逐字等於 spec（★ 取自選項說明的原句），en_us 等於 spec。 */
    @Test
    void prepareTimedOutMessageInBothLocales() throws IOException {
        JsonObject zh = lang("zh_tw");
        JsonObject en = lang("en_us");
        String key = "message.quantumchamber.m9.prepare_timed_out";
        assertAll(
                () -> assertTrue(zh.has(key) && en.has(key), "兩份 locale 都有 " + key),
                () -> assertEquals("目的地準備逾時，這趟已取消", zh.has(key) ? zh.get(key).getAsString() : null, "zh_tw 逐字等於 spec 第 10 節"),
                () -> assertEquals("Destination preparation timed out; this trip has been cancelled.", en.has(key) ? en.get(key).getAsString() : null,
                        "en_us 等於 spec 第 10 節"));
    }

    /**
     * 1.3.3 S11：選門之後等待的提示。{@link M9Feedback.Message} 的每一個 key 兩份 locale 都有、不是空白（少一個 key 玩家會看到原始 key）；等待的四則不寫「關門可以取消」
     * （等待期間門是一般門，關門不會取消這趟）。
     */
    @Test
    void everyFeedbackMessageInBothLocalesAndTripWaitDoesNotPromiseDoorCancel() throws IOException {
        JsonObject zh = lang("zh_tw");
        JsonObject en = lang("en_us");
        var checks = new java.util.ArrayList<org.junit.jupiter.api.function.Executable>();
        for (var message : M9Feedback.Message.values()) {
            String key = message.key();
            checks.add(() -> assertTrue(zh.has(key) && !zh.get(key).getAsString().isBlank() && en.has(key) && !en.get(key).getAsString().isBlank(), "兩份 locale 都有 " + key));
            if (!message.name().startsWith("TRIP_WAIT_")) continue;
            checks.add(() -> assertTrue(!zh.get(key).getAsString().contains("關門") && !en.get(key).getAsString().toLowerCase(java.util.Locale.ROOT).contains("door"),
                    "等待提示不寫關門取消：" + key));
        }
        assertAll(checks);
    }

    private static JsonObject lang(String locale) throws IOException {
        String path = "/assets/quantumchamber/lang/" + locale + ".json";
        try (InputStream stream = M9LangTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, "資源不存在：" + path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
