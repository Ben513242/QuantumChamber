package dev.quantumchamber.chamber;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/**
 * M10 第一段的即時等級（spec 3.2、plan P-4；P3 改讀登記檔的等級並移除這個類別）：每座原艙最近一次刷新判出的等級，以 chamber uuid 為 key 只放在記憶體，
 * 不寫任何檔案，{@code SERVER_STOPPED} 時清空（{@link #initialize}）。
 * <ul>
 * <li>寫：{@code ChamberPowerCoordinator.refreshNow} 在外殼轉換之前，每次刷新判定一次（外框範圍已載入、本體 {@code validate} 有效、外裝甲成立就是
 *     {@link ChamberTier#ADVANCED}，否則 {@link ChamberTier#STANDARD}）。不做重疊檢查（plan P-4a）。</li>
 * <li>讀：輝光（{@link ChamberGlowEmitter}）與外裝甲轉換（{@link ArmorConversion} 的呼叫端）。沒有紀錄（沒登記，或這次開服還沒刷新過）時是 STANDARD。</li>
 * </ul>
 * 只在 server thread 使用。
 */
public final class ChamberLiveTier {
    private static final Map<UUID, ChamberTier> TIERS = new HashMap<>();

    private ChamberLiveTier() {
    }

    /** 註冊 {@code SERVER_STOPPED}：清空全部紀錄（不持久化）。 */
    public static void initialize() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> TIERS.clear());
    }

    /** 這座艙最近一次刷新判出的等級；沒有紀錄時是 STANDARD。 */
    public static ChamberTier of(UUID chamber) {
        return chamber == null ? ChamberTier.STANDARD : TIERS.getOrDefault(chamber, ChamberTier.STANDARD);
    }

    /** 記下這座艙這次刷新判出的等級（{@code ChamberPowerCoordinator.refreshNow}）。 */
    static void set(UUID chamber, ChamberTier tier) {
        TIERS.put(Objects.requireNonNull(chamber, "chamber"), Objects.requireNonNull(tier, "tier"));
    }
}
