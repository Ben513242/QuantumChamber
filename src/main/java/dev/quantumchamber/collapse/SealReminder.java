package dev.quantumchamber.collapse;

import dev.quantumchamber.chamber.ChamberRegistryState;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;

/**
 * M9 T13（spec 4.7、[Ctl-1]、[D-13]）：永久封存列的開服時的提醒（舊列 {@code CollapseService.remindAtStartup}；HOME 與一般門列 {@code HomePassage.remindAtStartup}）的等級。
 * 那一列的 chamber 已拆除（chamber registry 健康，而沒有它的紀錄或紀錄是 destroyed）時，改記一則 INFO（{@link #destroyedMessage}）：原艙已拆除之後不需要管理員處置，每次開服記
 * ERROR 會誤導（INFO 是 controller 的決定，[Ctl-fix1-3]）。原艙仍登記或 registry 讀不到時照舊 ERROR（讀不到時不說成已拆除）。已解除的永久封存列照 M7 v1.6 D 留在熱 journal，
 * 不歸檔、不刪除（[Ctl-1]）。registry 的分類與接管判定共用 {@link TakeoverJudgment#root}。只讀 registry。
 */
final class SealReminder {
    /** 原艙已拆除時開服提醒的說明（spec 4.7 的字句）。 */
    static final String DESTROYED = "原艙已拆除，這筆永久封存紀錄只是保留的紀錄，不需要再處理（在原地同位置、同朝向重建的新艙會接管舊外殼）";

    private SealReminder() {}

    /** 開服提醒是不是 INFO（純函式）：只有 registry 健康而且那座艙已拆除（{@link TakeoverJudgment.Root#DEAD}）時是；仍登記或讀不到時照舊 ERROR。 */
    static boolean info(TakeoverJudgment.Root root) { return root == TakeoverJudgment.Root.DEAD; }

    /** {@code chamber} 已拆除，開服提醒記 INFO（{@link #info}）。 */
    static boolean destroyed(MinecraftServer server, UUID chamber) {
        return info(TakeoverJudgment.root(() -> ChamberRegistryState.get(server), chamber));
    }

    /**
     * INFO 的訊息樣板（spec 4.7：「開服時的提醒：session 仍是 SEALED(&lt;原因&gt;)；原艙已拆除，…；每個 server instance 提醒一次」）。{@code subject} 是「session 」或回程塌縮流程的
     * 「回程」「一般門旅程」；第一個 {@code {}} 是封存原因，呼叫端接著加 session、chamber 等欄位。
     */
    static String destroyedMessage(String subject) {
        return "開服時的提醒：" + subject + "仍是 SEALED({})；" + DESTROYED + "；每個 server instance 提醒一次";
    }
}
