package dev.quantumchamber.collapse;

/**
 * 1.5.0 P5：目的地準備好之後，沒有任何參與者在線就先不開通道，有人回來才開。以前通道照樣打開並開始 60 秒倒數，這時重開伺服器或單人世界，那一趟就直接結束。
 * <p>最多等 {@value #MAX_TICKS} ticks（約 5 分鐘），從第一次「準備好而沒有人在線」算起；到了就照原本的方式開。從原艙出發與一般門的旅程另有從 PREPARE 開始算的
 * {@link PrepareTimeout} 上限，一定先到，由它取消；回家旅程沒有那個上限，靠這裡的上限讓兩座艙不會一直被占住。只在記憶體，重開之後重新算。
 */
final class CrewAbsence {
    static final int MAX_TICKS = 6000;
    /** 準備逾時的 WARN 帶的「正在等什麼」。 */
    static final String WAITING_FOR = "隊員回到線上（目的地已準備好）";
    private int since = -1;

    /** 這個 tick 要不要先不開通道。{@code first} 在這一段等待的第一個 tick 執行（記 log 用）。 */
    boolean holds(boolean anyoneOnline, int now, Runnable first) {
        if (anyoneOnline) {
            since = -1;
            return false;
        }
        if (since < 0) {
            since = now;
            first.run();
        }
        return now - since < MAX_TICKS;
    }
}
