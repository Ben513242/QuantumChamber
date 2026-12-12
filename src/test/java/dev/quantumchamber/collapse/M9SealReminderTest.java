package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * M9 T13（spec 4.7、4.8、[D-13]、V16 的純函式部分）：永久封存列的開服提醒只有在原艙已拆除（chamber registry 健康而 DEAD）時是 INFO，仍登記或讀不到時照舊 ERROR；
 * INFO 的字句與解除提示（{@code CollapseService.PERMANENT_RELEASE_HINT}）照 spec。
 */
class M9SealReminderTest {
    /** spec 4.7：只有已拆除是 INFO；仍登記、registry 讀不到都照舊 ERROR（讀不到不說成已拆除）。 */
    @Test void onlyADestroyedChamberRemindsAtInfo() {
        assertAll(
                () -> assertTrue(SealReminder.info(TakeoverJudgment.Root.DEAD), "已拆除：INFO"),
                () -> assertFalse(SealReminder.info(TakeoverJudgment.Root.REGISTERED), "仍登記：ERROR"),
                () -> assertFalse(SealReminder.info(TakeoverJudgment.Root.UNREADABLE), "registry 讀不到：ERROR"));
    }

    /** spec 4.7 的 INFO 字句與 spec 4.8 的解除提示（V16 以子字串斷言的四段，加上生存模式的拆法）。 */
    @Test void reminderAndReleaseHintFollowTheSpecWording() {
        var info = SealReminder.destroyedMessage("session ");
        var hint = CollapseService.PERMANENT_RELEASE_HINT;
        assertAll(
                () -> assertTrue(info.startsWith("開服時的提醒：session 仍是 SEALED({})；原艙已拆除"), info),
                () -> assertTrue(info.contains("不需要再處理") && info.contains("同位置、同朝向重建的新艙會接管舊外殼") && info.endsWith("每個 server instance 提醒一次"), info),
                () -> assertEquals(1, info.split("\\{\\}", -1).length - 1, () -> "只有封存原因一個參數：" + info),
                () -> assertTrue(hint.startsWith("解除佔地："), hint),
                () -> assertTrue(List.of("封存紀錄保留在 journal，不歸檔、不刪除", "同一位置、同一朝向", "接管", "生存模式用鐵鎬以上的鎬子挖").stream().allMatch(hint::contains), hint));
    }

    /**
     * M9 T14 Step 0（T13 規格 M-4）：spec 4.7 的 INFO 與 4.8 的解除提示逐字相同（完整字句；spec 寫「SEALED(&lt;原因&gt;)」的地方是 log 的參數 {@code {}}）。
     */
    @Test void reminderAndReleaseHintAreTheSpecSentences() {
        assertAll(
                () -> assertEquals("開服時的提醒：session 仍是 SEALED({})；原艙已拆除，這筆永久封存紀錄只是保留的紀錄，不需要再處理（在原地同位置、同朝向重建的新艙會接管舊外殼）；"
                        + "每個 server instance 提醒一次", SealReminder.destroyedMessage("session "), "spec 4.7 的 INFO"),
                () -> assertEquals("解除佔地：管理員停用原艙並斷電，原艙不再受保護之後可以拆除 Controller（生存模式用鐵鎬以上的鎬子挖，或創造模式攻擊）；也可以在原地重建，請用同一位置、同一朝向，"
                        + "新艙取得新的身分，之後到舊艙去過的宇宙時會接管那裡的舊外殼；封存紀錄保留在 journal，不歸檔、不刪除", CollapseService.PERMANENT_RELEASE_HINT, "spec 4.8 的解除提示"));
    }
}
