package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.chamber.M9Feedback;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 T9（spec 2.5、[D-6]、V01 的等待提示、V08）：等待提示的時點（{@link PrepareTimeout}）與等待產生點 → 類別 → key 的對照（{@link WaitReason}）。
 * <p>V08「逐產生點」依使用者 2026-12-11 輕量裁示改成這張對照表（不新增原始碼守門）；每個類別另有能在 GameTest 實際造出的產生點的行為案（M5 run 與 PrepareWait 段）。
 */
class M9PrepareWaitTest {
    /** 段開始滿 200 ticks 才第一次送，之後每 200 ticks（段開始起算的時點）；段開始之前、{@code since<0} 都不送。 */
    @Test
    void firstAt200EveryNext200() {
        var checks = new ArrayList<Executable>();
        for (long since : List.of(0L, 37L, 1_000_000L)) {
            checks.add(() -> assertFalse(PrepareTimeout.waitPromptDue(since, since), "段開始的那個 tick 不送：since=" + since));
            checks.add(() -> assertFalse(PrepareTimeout.waitPromptDue(since, since + 199), "段開始後 199 不送：since=" + since));
            checks.add(() -> assertTrue(PrepareTimeout.waitPromptDue(since, since + 200), "段開始後 200 送：since=" + since));
            checks.add(() -> assertFalse(PrepareTimeout.waitPromptDue(since, since + 201), "上一則後 1 不送：since=" + since));
            checks.add(() -> assertFalse(PrepareTimeout.waitPromptDue(since, since + 399), "上一則後 199 不送：since=" + since));
            checks.add(() -> assertTrue(PrepareTimeout.waitPromptDue(since, since + 400), "上一則後 200 送：since=" + since));
            checks.add(() -> assertTrue(PrepareTimeout.waitPromptDue(since, since + 6000), "每 200 一則（第 30 則）：since=" + since));
        }
        checks.add(() -> assertFalse(PrepareTimeout.waitPromptDue(-1, 200), "since<0（不在 PREPARE 段）不送"));
        checks.add(() -> assertFalse(PrepareTimeout.waitPromptDue(400, 200), "now 在段開始之前不送"));
        checks.add(() -> assertEquals(200, PrepareTimeout.WAIT_PROMPT_TICKS, "spec 2.5：約 10 秒＝200 ticks"));
        assertAll(checks);
    }

    /**
     * 時點落在不擁有門的期間就跳過那一則、不補送；之後從下一個時點照常送（spec 2.5，v1.2 補明）。以 server tick 逐一模擬：段開始 1000，第 1150～1250 不擁有門
     * （提交 PASSAGE_READY 被拒的退避），送出的 tick 只有 1400、1600（1200 被跳過，1201～1399 都不補）。
     */
    @Test
    void skippedSlotNotBackfilled() {
        long since = 1000;
        var sent = new ArrayList<Long>();
        for (long now = since; now <= since + 600; now++) {
            boolean owns = now < 1150 || now > 1250;
            if (PrepareTimeout.waitPrompt(since, now, owns)) sent.add(now);
        }
        assertEquals(List.of(1400L, 1600L), sent, "第 1200 tick 不擁有門：跳過、不補送；之後的時點照常");
        assertFalse(PrepareTimeout.waitPrompt(since, since + 200, false), "時點上不擁有門不送");
        assertTrue(PrepareTimeout.waitPrompt(since, since + 200, true), "時點上擁有門才送");
    }

    /**
     * spec 2.5 的表：每個等待產生點的類別（不多不少），以及類別 → key（spec 第 10 節；M9Feedback 的 message 與 key 一致）。M9 T12 加接管的兩個產生點（TAKEOVER、CONFIRMING；plan Task 12 的具名 RED 寫成 {@code eachProducerCarriesSpecReason}，實際的方法是這一個）。
     */
    @Test
    void reasonToCategoryToKey() {
        var expected = new LinkedHashMap<String, String>();
        expected.put("LEDGER_UNCONFIRMED", "CONFIRMING");          // DestinationPreparer#project：projection ledger 未確認
        expected.put("CONTROLLER_CHUNK_NOT_FULL", "LOADING");      // 投影 Controller 位置的 chunk 不是 FULL
        expected.put("ENTITY_STORAGE_NOT_LOADED", "LOADING");      // 第一次出現之前的 entity storage
        expected.put("CHECKPOINT_NOT_READY", "LOADING");           // 目的 chunks 的原生存檔 checkpoint 未就緒
        expected.put("WRITER_NOT_LOADED", "LOADING");              // 寫入器 NOT_LOADED
        expected.put("WRITER_BLOCKED_BY_PLAYER", "OCCUPIED");      // 寫入器 BLOCKED_BY_PLAYER
        expected.put("INVARIANT_UNSTABLE", "UNSTABLE");            // 不變量 cell 一直被改動
        expected.put("READY_PRELOAD_NOT_FULL", "LOADING");         // DestinationPreparer#readiness：預載 chunk 不是都 FULL
        expected.put("READY_AUTHORITY_UNCONFIRMED", "CONFIRMING"); // READY 前的權威未確認
        expected.put("EXISTING_REVALIDATION", "CONFIRMING");       // EXISTING 重驗等待
        expected.put("DISCOVERY_UNCONFIRMED", "CONFIRMING");       // discovery 未確認
        expected.put("PRELOAD_NOT_FULL", "LOADING");               // 兩個呼叫端（CollapseService、HomePassage）的 preload 分支
        expected.put("STATION_AUTHORITY", "CONFIRMING");           // 一般門列的當站權威技術等待（HomePassage.prepareStep 的 WAIT）
        expected.put("TAKEOVER_OLD_TRIP", "TAKEOVER");             // M9 T12：接管要等舊艙的旅程結束（spec 4.2「要等（TAKEOVER）」）
        expected.put("TAKEOVER_UNCONFIRMED", "CONFIRMING");        // M9 T12：接管要等 registry／journal 讀得到、舊艙未確認的寫入確認（spec 4.2「要等（CONFIRMING）」）
        var actual = new LinkedHashMap<String, String>();
        for (var reason : WaitReason.values()) actual.put(reason.name(), reason.category().name());
        assertEquals(expected, actual, "每個等待產生點的類別（spec 2.5 的表）");

        Map<String, String> keys = new LinkedHashMap<>();
        keys.put("LOADING", "message.quantumchamber.m9.prepare_wait.loading");
        keys.put("OCCUPIED", "message.quantumchamber.m9.prepare_wait.occupied");
        keys.put("CONFIRMING", "message.quantumchamber.m9.prepare_wait.confirming");
        keys.put("UNSTABLE", "message.quantumchamber.m9.prepare_wait.unstable");
        keys.put("TAKEOVER", "message.quantumchamber.m9.prepare_wait.takeover");
        keys.put("ROOT", "message.quantumchamber.m9.home_wait.root");
        var actualKeys = new LinkedHashMap<String, String>();
        for (var category : WaitReason.Category.values()) actualKeys.put(category.name(), category.message().key());
        assertEquals(keys, actualKeys, "類別 → key（spec 第 10 節）");
        assertTrue(keys.values().stream().allMatch(key -> key.startsWith(M9Feedback.PREFIX)), "都在 M9 的前首碼下");
    }
}
