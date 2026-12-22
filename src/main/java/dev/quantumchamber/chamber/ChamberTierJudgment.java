package dev.quantumchamber.chamber;

import dev.quantumchamber.universe.DimensionRole;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M10 登記等級的判定（spec 3.3、plan P3）：讀世界的部分經注入的 {@link WorldFacts}（production 由 {@code ChamberPowerCoordinator.refreshNow} 以世界接線，JUnit 注入），
 * 這裡只決定「要不要判、判成什麼、寫進登記」，比照 {@code ChamberPowerCoordinator.convertsOriginShell} 抽出來單獨測。
 * <ul>
 * <li><b>時機</b>：第一次登記（{@link #register}），以及紀錄不是 POWERED（OFF、UNKNOWN、RETURNING）而且這次刷新有電（{@link #refresh}）。POWERED 期間不再判定。
 *     呼叫端放在身分核對之後、外殼轉換之前（所以也在 {@code reconcile} 之前，[D-2]）。</li>
 * <li><b>結果</b>：外框範圍沒全部載入時這次不判定，維持原等級（第一次登記時是 7，[D-3]）；外框範圍已載入、外裝甲成立、本體 {@code validate} 有效，而且 11 的外框範圍
 *     不撞其他已登記艙，就是 11；其他都是 7（含撞到鄰艙，[D-4]）。</li>
 * <li><b>寫入</b>：已登記的經 {@link ChamberRegistry#setTier}（值相同時不做事）；第一次登記先以 11 登記，撞到就改用 7 登記，7 也撞到才照現行回 OVERLAP。</li>
 * </ul>
 * 只在 server thread 使用。
 */
final class ChamberTierJudgment {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");

    private ChamberTierJudgment() {
    }

    /** 判定要讀的世界事實。呼叫順序固定：先 {@link #advancedBoundsLoaded}，成立才 {@link #armor}，外裝甲成立才 {@link #bodyValid}。 */
    interface WorldFacts {
        /** 外框範圍（11×11×11）涵蓋的 chunk 都已載入（只查詢、不載入）。 */
        boolean advancedBoundsLoaded();

        /** 讀外裝甲 553 格（只在外框範圍已載入時呼叫）。 */
        ArmorJudgment armor();

        /** 本體 {@code ChamberDetector.validate} 有效（只在外裝甲成立時呼叫）。 */
        boolean bodyValid();
    }

    /**
     * 一次刷新的判定結果。
     *
     * @param judged 這次有判定（時機成立、外框範圍已載入）；false 時登記等級沒有動
     * @param tier 有判定時是這次判出、寫進登記的等級（11 撞到鄰艙時是 7）；沒有判定時是登記紀錄原本的等級。第一次登記時是登記的等級
     * @param armorBedrock 這次判定讀外裝甲時，外裝甲裡至少一格是基岩（沒有讀時是 false）
     */
    record Outcome(boolean judged, ChamberTier tier, boolean armorBedrock) {
        Outcome {
            Objects.requireNonNull(tier, "tier");
        }

        /**
         * 外裝甲轉換的等級條件（spec 4.1）：這次刷新的判定得到 11，而且外裝甲裡有基岩。不看登記紀錄本身，所以 OFF 期間過期的 11 不會觸發轉換（規格席 M-6）。
         * 外殼轉換的其他條件由呼叫端另外判斷。
         */
        boolean convertsArmor() {
            return judged && tier == ChamberTier.ADVANCED && armorBedrock;
        }
    }

    /** 第一次登記的結果：{@code result} 照 {@link ChamberRegistry#registerOrigin} 的語意；{@code outcome} 只在 CREATED 時有意義。 */
    record Registration(ChamberRegistrationResult result, Outcome outcome) {
        Registration {
            Objects.requireNonNull(result, "result");
            Objects.requireNonNull(outcome, "outcome");
        }
    }

    /** 判定時機（spec 3.3）：紀錄不是 POWERED（OFF、UNKNOWN、RETURNING），而且這次刷新有電。RETURNING 接上電會直接變成 POWERED，不經過 OFF，所以也算（窄審 N-I1）。 */
    static boolean due(ChamberPowerState recorded, boolean powered) {
        Objects.requireNonNull(recorded, "recorded");
        return powered && recorded != ChamberPowerState.POWERED;
    }

    /**
     * 第一次登記（spec 3.3 第一點；呼叫端已確認有電、本體 bounds 已載入、本體 {@code validate} 有效）。外框範圍已載入而且外裝甲成立時，先以 11 登記；撞到其他已登記艙
     * 就改用 7 登記（不讓高階艙因 11 重疊而不能用，[D-4]）。其他情況直接以 7 登記。7 也撞到時回 OVERLAP（現行行為）。
     *
     * @param reclaim 撞到的舊紀錄可以接手時移除它並回 true（1.3.3 S17，{@link ChamberRecordRepair#reclaim}）；回 true 就以同一個等級再登記一次
     */
    static Registration register(ChamberRegistry registry, Identifier worldKey, DimensionRole role, ChamberFrame frame, WorldFacts probe,
            Predicate<UUID> reclaim) {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(probe, "probe");
        Objects.requireNonNull(reclaim, "reclaim");
        Verdict verdict = judge(probe);
        if (verdict.tier() == ChamberTier.ADVANCED) {
            var advanced = registerReclaiming(registry, worldKey, role, frame, ChamberTier.ADVANCED, reclaim);
            if (advanced.status() != ChamberRegistrationResult.Status.OVERLAP)
                return new Registration(advanced, new Outcome(true, ChamberTier.ADVANCED, verdict.armorBedrock()));
        }
        var standard = registerReclaiming(registry, worldKey, role, frame, ChamberTier.STANDARD, reclaim);
        return new Registration(standard, new Outcome(verdict.tier() != null, ChamberTier.STANDARD, verdict.armorBedrock()));
    }

    /** 以 {@code tier} 登記；每接手一筆重疊的舊紀錄就再試一次，直到登記成功或撞到不能接手的艙。 */
    private static ChamberRegistrationResult registerReclaiming(ChamberRegistry registry, Identifier worldKey, DimensionRole role, ChamberFrame frame, ChamberTier tier,
            Predicate<UUID> reclaim) {
        var result = registry.registerOrigin(worldKey, role, frame, tier);
        while (result.status() == ChamberRegistrationResult.Status.OVERLAP && reclaim.test(result.chamberUuid())) result = registry.registerOrigin(worldKey, role, frame, tier);
        return result;
    }

    /**
     * 已登記原艙（spec 3.3 第二點）：時機不成立（{@link #due}）、沒有紀錄或已拆除時不讀世界、不改登記；外框範圍沒載入時維持原等級。判成 11 但新外框範圍撞到其他
     * 已登記艙時改判 7。
     */
    static Outcome refresh(ChamberRegistry registry, UUID chamber, boolean powered, WorldFacts probe) {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(chamber, "chamber");
        Objects.requireNonNull(probe, "probe");
        ChamberRecord record = registry.records().get(chamber);
        if (record == null) return new Outcome(false, ChamberTier.STANDARD, false);
        if (record.destroyed() || !due(record.powerState(), powered)) return new Outcome(false, record.tier(), false);
        Verdict verdict = judge(probe);
        if (verdict.tier() == null) return new Outcome(false, record.tier(), false);
        if (verdict.tier() == ChamberTier.ADVANCED && registry.setTier(chamber, ChamberTier.ADVANCED))
            return new Outcome(true, ChamberTier.ADVANCED, verdict.armorBedrock());
        // 判成 7，或 11 撞到鄰艙。降級的新外框範圍包含在原本的範圍裡，資料一致時不會撞到；撞到（例如登記檔裡本來就有重疊）時紀錄不變，這次仍算判成 7（不轉外裝甲）。
        if (!registry.setTier(chamber, ChamberTier.STANDARD)) {
            // 兩席審查 M-1：只有登記檔本來就重疊（手改或損壞）才會走到這裡。紀錄留在原本的等級，這次不轉外裝甲（安全的一邊）。
            LOGGER.warn("艙體 {} 判成 7，但登記檔裡已有和它重疊的紀錄，等級維持 {}（登記檔可能被手改或損壞）", chamber, record.tier().size());
        }
        return new Outcome(true, ChamberTier.STANDARD, verdict.armorBedrock());
    }

    /** 不看重疊的判定：外框範圍沒載入時 {@code tier} 是 null（不判定）；外裝甲成立而且本體有效時 ADVANCED；否則 STANDARD。 */
    private static Verdict judge(WorldFacts probe) {
        if (!probe.advancedBoundsLoaded()) return new Verdict(null, false);
        ArmorJudgment armor = Objects.requireNonNull(probe.armor(), "armor");
        boolean advanced = armor.complete() && probe.bodyValid();
        return new Verdict(advanced ? ChamberTier.ADVANCED : ChamberTier.STANDARD, armor.containsBedrock());
    }

    private record Verdict(ChamberTier tier, boolean armorBedrock) {
    }
}
