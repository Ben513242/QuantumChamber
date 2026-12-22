package dev.quantumchamber.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 1.3.3 S18：伺服器停止自動存檔（{@code /save-off}，線上備份的標準做法）期間，旅程先不寫世界檔。最多等 {@link #LIMIT_TICKS}（使用者 2026-12-22 第四次裁示）：長期停用自動存檔、
 * 只靠排程 {@code /save-all} 的伺服器，或備份腳本中途失敗而沒有 {@code /save-on} 時，旅程不能永遠停住；超過之後照常寫，直到自動存檔恢復過一次才重新起算。
 * 只記在記憶體，伺服器重開就重新起算。只在 server thread 使用。
 */
final class SavingPause {
    /** 上限：36000 server ticks（正常 20 TPS 約 30 分鐘）。 */
    static final int LIMIT_TICKS = 36000;
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** 這一段停止自動存檔第一次被看到的 server tick；沒有停止時是負數。 */
    private int since = -1;
    private boolean expiredLogged;

    /** 這個 tick 旅程要不要先等。{@code now} 比起點小表示換了 server（單人切換世界），重新起算。 */
    boolean holds(boolean savingOff, int now) {
        if (!savingOff) {
            since = -1;
            return false;
        }
        if (since < 0 || now < since) {
            since = now;
            expiredLogged = false;
            LOGGER.info("伺服器已停止自動存檔（/save-off）：旅程需要寫世界檔的步驟先等，執行 /save-on 之後自動接著做；最多等 {} ticks（約 30 分鐘）", LIMIT_TICKS);
        }
        if (now - since < LIMIT_TICKS) return true;
        if (!expiredLogged) {
            expiredLogged = true;
            LOGGER.warn("自動存檔已停止超過 {} ticks（約 30 分鐘），不再當成備份：旅程恢復寫世界檔。如果備份還在進行，世界檔可能被改寫；如果是備份腳本中斷，請執行 /save-on", LIMIT_TICKS);
        }
        return false;
    }
}
