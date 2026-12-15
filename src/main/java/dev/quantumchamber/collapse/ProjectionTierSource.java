package dev.quantumchamber.collapse;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.chamber.ChamberTierGeometry;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.world.HeightLimitView;

/**
 * 這座艙在這個宇宙的投影尺寸從哪裡來（M10 spec 6.1、[D-9]）。{@link DestinationPreparer#project} 在接管處理之後、衝突檢查之前呼叫一次，依序：
 * <ol>
 * <li>這座艙在這個宇宙已有 entry（{@code known}）：用 entry 的尺寸（[S3]：已出現過的宇宙維持第一次出現時的尺寸）。</li>
 * <li>沒有 entry：用記憶體裡艙登記 record 的等級（含已拆除的 record）；record 不存在（已移除）時用 7。</li>
 * <li>第 2 點得到 11、但 11 的外框範圍超出目的世界的高度範圍時用 7（防禦；宇宙與主世界同高度時推論不可達）。</li>
 * </ol>
 * 純函式：登記 record 的讀取由呼叫端注入（只在沒有 entry 時才讀），不讀寫世界的方塊，所以不違反 M8 5.3 的「目的端不讀、不寫 A」（spec 6.1、第 13 節）。
 * 尺寸只在 PENDING 那一刻決定；之後一律用寫入結果的 entry 的尺寸（既有 key 時 ledger 回傳原本那一筆，「既有 entry 優先」由結構保證）。
 */
final class ProjectionTierSource {
    private ProjectionTierSource() { }

    /**
     * @param known 這座艙在這個宇宙已確認的 entry（{@code CollapseAuthorities.projection} 的值；沒有時為空）
     * @param registered 這座艙在艙登記檔的等級（record 不存在時為空）；只在 {@code known} 為空時呼叫
     * @param frame 投影的位置（與原艙同 XYZ、同朝向）
     * @param destination 目的世界的高度範圍
     */
    static ChamberTier tier(Optional<ProjectionLedger.Entry> known, Supplier<Optional<ChamberTier>> registered, ChamberFrame frame,
            HeightLimitView destination) {
        Objects.requireNonNull(known, "known"); Objects.requireNonNull(registered, "registered");
        Objects.requireNonNull(frame, "frame"); Objects.requireNonNull(destination, "destination");
        if (known.isPresent()) return known.get().tier();
        var tier = Objects.requireNonNull(registered.get(), "registered").orElse(ChamberTier.STANDARD);
        if (tier == ChamberTier.STANDARD) return tier;
        var bounds = ChamberTierGeometry.bounds(frame, tier);
        if (destination.isOutOfHeightLimit(bounds.getMinY()) || destination.isOutOfHeightLimit(bounds.getMaxY())) return ChamberTier.STANDARD;
        return tier;
    }
}
