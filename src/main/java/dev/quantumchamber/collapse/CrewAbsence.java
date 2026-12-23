package dev.quantumchamber.collapse;

import dev.quantumchamber.persistence.SessionRecoveryRecord.Participant;
import java.util.List;
import net.minecraft.server.MinecraftServer;

/**
 * 1.5.0 P5：沒有任何參與者在線就先不開通道，有人回來才開。以前目的地一準備好通道就打開並開始 60 秒倒數，這時重開伺服器或單人世界，那一趟就直接結束。
 * <p>最多等 {@value #MAX_TICKS} ticks（約 5 分鐘），從這一段準備裡第一次「該開了而沒有人在線」算起；到了就照原本的方式開。從原艙出發與一般門的旅程另有從 PREPARE 開始算的
 * {@link PrepareTimeout} 上限，一定先到，由它取消；回家旅程沒有那個上限，靠這裡的上限讓兩座艙不會一直被占住。只在記憶體，重開之後重新算。
 */
final class CrewAbsence {
    private static final int MAX_TICKS = 6000;
    /** 準備逾時的 WARN 帶的「正在等什麼」。 */
    static final String WAITING_FOR = "隊員回到線上（目的地已準備好）";
    private int since = -1;

    /** 上限的唯一入口（testmod 可以縮短）。 */
    static int limitTicks() { return MAX_TICKS; }

    /** 有沒有任何一位參與者在線。停在死亡畫面的不算，從死亡的那一刻起；重生之後才算（原版要再過 20 ticks 才把屍體移出世界，所以不能只看有沒有移除）。 */
    static boolean anyoneOnline(MinecraftServer server, List<Participant> crew) {
        return crew.stream().map(person -> server.getPlayerManager().getPlayer(person.playerUuid())).anyMatch(player -> player != null && player.isAlive());
    }

    /** 這個 tick 要不要先不開通道。{@code first} 在這一段等待的第一個 tick 執行（記 log 用）。 */
    boolean holds(boolean anyoneOnline, int now, Runnable first) {
        if (anyoneOnline) {
            reset();
            return false;
        }
        if (since < 0) {
            since = now;
            first.run();
        }
        return now - since < limitTicks();
    }

    /** 新的一段準備：重新計時。 */
    void reset() { since = -1; }
}
