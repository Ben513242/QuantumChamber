package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseService.LOG_MARKER;

import dev.quantumchamber.universe.DimensionRole;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M9 T12（spec 4.3 第 0～4 步、[D-8]、[D-25]、[D-26]、[D-42]）：原地重建的新艙接管舊外殼。{@link DestinationPreparer#project} 在讀到已確認的投影 ledger 之後（未確認與讀取失敗的檢查已先回）、
 * 實體交叉檢查之前呼叫 {@link #prepare}，兩個呼叫端（舊列 {@code CollapseService}、一般門列 {@code HomePassage}）共用：
 * <ol start="0">
 * <li><b>site 對齊</b>（[D-25]）：以已確認的 ledger 中與目標同一位置的全部紀錄對齊保護索引的同一位置（{@link ProjectionProtectionIndex#reconcileSite}，冪等；每次呼叫都做）。</li>
 * <li>同一位置、其他艙、非 SUPERSEDED 的紀錄；沒有就照舊往下（不是接管）。</li>
 * <li>判定（{@link TakeoverJudgment}）：衝突 → {@code PROJECTION_CONFLICT}；要等 → 技術等待（TAKEOVER 優先於 CONFIRMING，計入 5 分鐘上限）；全部可接管才寫。</li>
 * <li><b>接管寫入</b>（{@link CollapseAuthorities#writeTakeover}，一筆 checked 寫入：被接管的紀錄改成 SUPERSEDED、本艙的紀錄成為 COMPLETE；WRITTEN 或 WRITE_FAILED 時權威設下
 *     「接管後還沒 checkpoint」的記號，[D-42]）。</li>
 * <li>結果：WRITTEN → 再對齊一次（索引移除被接管者、登記本艙的 COMPLETE）、記一則 INFO、要求呼叫端重讀 {@code known}（[D-26]）；閘門未確認 → 等待；WRITE_FAILED、CORRUPT、
 *     UNREADABLE → 以結果帶的原因封存（WRITE_FAILED 可重試，收斂之後重試時第 0 步以確認後的 ledger 對齊）。</li>
 * </ol>
 * 之後 {@code project} 照既有步驟走修復（{@code writeProjection(PENDING)} 回 {@code ALREADY_COMPLETE}）：不碰 interior、只在要寫的格上等人、不經第一次出現（spec 4.4）。只在 server thread 使用；
 * log 都帶 {@link CollapseService#LOG_MARKER} 與 {@code session=}。
 */
final class ProjectionTakeover {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** TAKEOVER 等待的字句（600 ticks 的 WARN 與逾時 WARN 的「正在等／最後一次等待的原因」）。 */
    static final String WAIT_OLD_TRIP = "接管要等舊艙的旅程結束（舊艙已拆除，但還有永久封存以外的列、runtime、暫占或走廊 reservation）";
    /** CONFIRMING 等待的字句。 */
    static final String WAIT_UNCONFIRMED = "接管要等確認舊艙的資料（chamber registry 或 journal 讀不到，或舊艙有未確認的寫入）";

    private ProjectionTakeover() {}

    /** {@link #prepare} 的結果：{@code stop} 不是 null 時 {@code project} 直接回它；否則照既有步驟往下，{@code tookOver} 為真時先重讀 {@code known}（[D-26]）。 */
    record Result(DestinationPreparer.Step stop, boolean tookOver) {
        static final Result PROCEED = new Result(null, false);
        static Result stop(DestinationPreparer.Step step) { return new Result(Objects.requireNonNull(step, "step"), false); }
    }

    /** 見類別說明。呼叫前提：投影 ledger 健康而且已確認（{@code project} 的 {@code known} 已 succeeded）、保護索引沒有退化（呼叫端已核）。 */
    static Result prepare(MinecraftServer server, CollapseAuthorities authorities, ProjectionProtectionIndex index, ServerWorld world, CollapseTarget target) {
        var frame = target.frame();
        // self 只取 key 與位置；它的尺寸（6 參數，7）不參與接管：接管沿用被接管者的尺寸（M10 spec 6.7，ProjectionLedger.takeover）。
        var self = new ProjectionLedger.Entry(target.chamberUuid(), target.destination().id(), DimensionRole.OVERWORLD, frame.controllerPos(), frame.outwardFacing(),
                ProjectionLedger.Entry.Status.PENDING);
        var site = self.site();
        align(authorities, index, world, site, target);
        var others = atSite(authorities, site).stream()
                .filter(entry -> !entry.chamberUuid().equals(self.chamberUuid()) && entry.status() != ProjectionLedger.Entry.Status.SUPERSEDED).toList();
        if (others.isEmpty()) return Result.PROCEED;
        var unreadable = new ArrayList<String>();
        var verdict = TakeoverJudgment.judge(server, others, unreadable::add);
        switch (verdict) {
            case CONFLICT -> {
                return Result.stop(new DestinationPreparer.Step.Sealed(SealedReason.PROJECTION_CONFLICT, new IllegalStateException(
                        "同一位置的舊外殼屬於仍在 chamber registry 登記的艙，不接管（spec 4.2 的衝突）：" + describe(others))));
            }
            case WAIT_TAKEOVER, WAIT_CONFIRMING -> {
                // M9 T13 Step 0（T12 品質 M-2）：等待原因只由 Verdict 決定（一份對照）；讀不到的原因（T12 品質 M-3）併進字句，每段的等待 WARN 與逾時 WARN 都看得到。
                return Result.stop(new DestinationPreparer.Step.Waiting(verdict.waitReason().orElseThrow(), waiting(verdict, others, unreadable)));
            }
            case TAKE -> { }
        }
        var written = authorities.writeTakeover(self);
        return switch (written.status()) {
            case WRITTEN -> {
                align(authorities, index, world, site, target);
                LOGGER.info(LOG_MARKER, "接管舊外殼：session={} chamber={} 目的地={} 位置={} 朝向={} 被接管的紀錄={}（同一筆 checked 寫入改成 SUPERSEDED，本艙的紀錄成為 COMPLETE；之後走修復，"
                        + "不清艙內、不致死；READY 之前先做原生存檔 checkpoint）", target.sessionUuid(), target.chamberUuid(), target.destination().id().value(),
                        frame.controllerPos().toShortString(), frame.outwardFacing(), describe(others));
                yield new Result(null, true);
            }
            case UNCONFIRMED -> Result.stop(new DestinationPreparer.Step.Waiting(WaitReason.LEDGER_UNCONFIRMED, "projection ledger 有尚未確認的寫入（收斂之前不做新決策）"));
            case WRITE_FAILED, CORRUPT, UNREADABLE -> Result.stop(new DestinationPreparer.Step.Sealed(written.sealedReason().orElseThrow(), written.failure().orElseThrow()));
            case UNCHANGED, ALREADY_COMPLETE -> throw new IllegalStateException("接管寫入不會回 " + written.status());
        };
    }

    /** 第 0 步：保護索引同一位置的紀錄對齊已確認的 ledger（冪等；換了快照時記一則 INFO）。 */
    private static void align(CollapseAuthorities authorities, ProjectionProtectionIndex index, ServerWorld world, ProjectionLedger.Site site, CollapseTarget target) {
        var confirmed = atSite(authorities, site);
        if (index.reconcileSite(world.getRegistryKey(), site, confirmed)) {
            LOGGER.info(LOG_MARKER, "投影保護索引的 site 對齊：同一位置的紀錄已依已確認的 projection ledger 更新（不含 SUPERSEDED）：session={} chamber={} 位置={} 紀錄={}",
                    target.sessionUuid(), target.chamberUuid(), site.controllerPos().toShortString(), describe(confirmed));
        }
    }

    /** 已確認的 ledger 中與 {@code site} 同一位置的全部紀錄（含 SUPERSEDED），依寫入順序。 */
    private static List<ProjectionLedger.Entry> atSite(CollapseAuthorities authorities, ProjectionLedger.Site site) {
        return authorities.confirmedProjections().stream().filter(entry -> entry.site().equals(site)).toList();
    }

    /**
     * 要等時的字句（{@link #WAIT_OLD_TRIP} 或 {@link #WAIT_UNCONFIRMED}，加上同一位置的舊紀錄；讀 registry 或 journal 失敗時再加上原因）。這就是 {@code Step.Waiting} 的
     * {@code what}，呼叫端 600 ticks 的等待 WARN 與逾時 WARN 的「正在等／最後一次等待的原因」都印它。M9 T14 Step 0（T13 規格 M-3）由 private 改為 package-private，JUnit 直接驗字句。
     */
    static String waiting(TakeoverJudgment.Verdict verdict, List<ProjectionLedger.Entry> others, List<String> unreadable) {
        var text = (verdict == TakeoverJudgment.Verdict.WAIT_TAKEOVER ? WAIT_OLD_TRIP : WAIT_UNCONFIRMED) + "：" + describe(others);
        return unreadable.isEmpty() ? text : text + "；讀不到的原因：" + String.join("；", unreadable);
    }

    /** log 用：艙=狀態。 */
    private static String describe(List<ProjectionLedger.Entry> entries) {
        return entries.stream().map(entry -> entry.chamberUuid() + "=" + entry.status()).toList().toString();
    }
}
