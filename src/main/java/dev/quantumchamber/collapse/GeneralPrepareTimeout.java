package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseService.LOG_MARKER;

import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Destination;
import dev.quantumchamber.persistence.SessionRecoveryState;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M9 T11：一般門列（從投影艙經一般門前往另一個宇宙，{@code Destination=UNIVERSE}）的準備 5 分鐘逾時（spec 2.2～2.4、2.6、[D-1]、[D-2]、[D-4]）。每個 {@link HomePassage} 一份，
 * 只在 server thread、經它的一般門列 PREPARE 呼叫。逾時的結案唯一經 T4 檔 {@link HomeClosure#onPrepareTimedOut}（mint、checked 凍結、改門、checkpoint、收據、移除都在那裡）。
 * <ul>
 * <li><b>判斷時點</b>（{@link #advance}）：每個 PREPARE 的 tick，在 {@code HomePassage.prepareStep} 以物理訊號確認仍在 PREPARE、當站權威沒有判出封存之後，推進目的端之前（[D-2]）。
 *     同一個 tick 物理訊號失效時先退回 WAITING、當站權威要封存時先封存，都不逾時（spec 2.6）。計時以這一段的 {@code prepareSince}（server tick），只在記憶體；離開 PREPARE、進 SEALED、
 *     重啟都會重新起算（[D-1]）。</li>
 * <li><b>取消</b>：逾時而且取消自己的 per-SID 退避（{@link CollapseBackoff}，200→12000；獨立於 HomePassage 的 {@code backoff}，不讓列進 PAUSED）允許時，呼叫
 *     {@link HomeClosure#onPrepareTimedOut}。之後依 {@link #afterCancel}：CLOSE 已 checked → 這一趟由 HomeClosure 收尾，這個 tick 不再推進；沒有 mint，或 latch 沒有 checked 而 journal
 *     仍是這個 tick 開頭讀到的列（REJECTED／RESTORED）→ 記一次退避失敗，這個 tick 照常推進；journal 已不是開頭讀到的列（ROLL_FORWARD_PENDING／QUARANTINED，寫出結果不明）→ 這個 tick
 *     停止推進（不改門、不提交 READY），交給既有的收斂（roll-forward 確認之後 HomeClosure 收尾並補送提示）。latch 沒有 checked 的 WARN 由 HomeClosure 記（spec 2.4）。</li>
 * <li><b>PAUSED 時的當站權威</b>：提交 PASSAGE_READY 被拒之後的退避期間（PAUSED）照樣計時（spec 2.2），但那個 tick 不核當站權威；要取消之前先核一次，權威已是會封存的失效（持久錯配、
 *     其他來源的 AUTHORITY_UNREADABLE）就這個 tick 不取消，等退避期過後由 {@code prepareStep} 封存。理由：逾時的 CLOSE 由 {@code HomeClosure.converge} 收尾，那裡要求 B 是合法投影，
 *     權威永久失效時永遠收不了尾、整座艙一直被占用；封存則有 M7 v1.6 D 的解除路徑（比照 M8 T12 Step 0 的 {@code sealInsteadOfExpiry}；spec 2.6「進入 SEALED 先於逾時」）。</li>
 * <li>每段一則逾時 WARN（「PREPARE 逾時：…」，帶 session、chamber、目的地與最後一次等待的原因；spec 2.2）。600 ticks 的等待 WARN 照舊（HomePassage 的 {@code destinationWait}）。</li>
 * </ul>
 * HOME 列不在這裡（不逾時，[Q24]）；舊列在 {@link LegacyPrepareTimeout}。這裡的每一則 log 都帶 {@link CollapseService#LOG_MARKER}。
 */
final class GeneralPrepareTimeout {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** {@link #advance} 的 {@code step} 是 WAIT 時的等待原因。 */
    static final String STATION_WAIT = "當站權威的技術等待（投影 ledger 或 catalog 有未確認的寫入）";
    /** {@link #advance} 的 {@code step} 是 PAUSED 時的等待原因。 */
    static final String READY_BACKOFF = "提交 PASSAGE_READY 失敗之後的退避";

    /** 取消（{@link HomeClosure#onPrepareTimedOut}）之後，這個 tick 怎麼走（{@link #afterCancel}）。 */
    enum Next {
        /** CLOSE 已 checked：由 HomeClosure 收尾，這個 tick 不再推進。 */
        ENDED,
        /** 沒有 mint，或寫出之前就被拒、寫出失敗而 journal 還原成這個 tick 開頭讀到的列：記一次取消的退避失敗，這個 tick 照常推進。 */
        ADVANCE,
        /** 寫出結果不明（journal 已不是這個 tick 開頭讀到的列）：這個 tick 停止推進（不改門、不提交 READY），交給既有的收斂。 */
        HALT
    }

    /** spec 2.3、2.4：取消的每一種結果之後這個 tick 怎麼走（純函式，窮舉）。{@code unchanged}：取消之後 journal 仍是這個 tick 開頭讀到的列（current＝flushed＝它，沒有未確認的寫入）。 */
    static Next afterCancel(HomeClosure.PrepareTimeoutResult result, boolean unchanged) {
        return switch (Objects.requireNonNull(result, "result")) {
            case CLOSED -> Next.ENDED;
            case NOT_MINTED, NOT_CHECKED -> unchanged ? Next.ADVANCE : Next.HALT;
        };
    }

    /** 這個 tick 要不要嘗試取消（純函式）：這一段已逾時（上限 {@code limit}），而且在取消自己的退避期之外。 */
    static boolean attemptCancel(long since, long now, long limit, CollapseBackoff cancel) {
        return PrepareTimeout.expired(since, now, limit) && cancel.ready(now);
    }

    /**
     * 要嘗試取消的這個 tick 是否改成不取消（純函式；M9 T12 Step 0，T11 品質 M-2）：只有 PAUSED（那個 tick 沒有核當站權威）而且當站權威已是會封存的失效（{@code sealable}）時為真，
     * 等退避期過後由 {@code prepareStep} 先封存（使用者 2026-12-12 07:3x 的裁示，spec 2.6；理由見類別說明）。WAIT 與 DESTINATION 已在 {@code prepareStep} 核過權威，不呼叫
     * {@code sealable}。
     */
    static boolean defer(HomePassage.PrepareStep step, BooleanSupplier sealable) {
        return step == HomePassage.PrepareStep.PAUSED && sealable.getAsBoolean();
    }

    private final MinecraftServer server;
    /** 每個 SID 目前這一段 PREPARE 的簿記（段開始的 tick 不同就換新）。 */
    private final Map<UUID, Segment> segments = new HashMap<>();
    /** 「結案的前提不成立、沒有 mint」的 WARN 已記過的 SID（每個 SID 一則；離開 journal 時移除）。 */
    private final Map<UUID, Boolean> notMintedWarned = new HashMap<>();

    /** 一段 PREPARE 的簿記：段開始的 server tick、逾時 WARN 記過沒有、「不取消」的 INFO 記過沒有、最後一次等待的原因。 */
    private static final class Segment {
        final int since;
        boolean warned;
        boolean deferLogged;
        String lastWait;
        Segment(int since) { this.since = since; }
    }

    GeneralPrepareTimeout(MinecraftServer server) { this.server = Objects.requireNonNull(server, "server"); }

    /**
     * 一般門列 PREPARE 的一個 tick（呼叫端已確認物理訊號 OK、當站權威沒有判出封存，{@code step} 是 PAUSED、WAIT 或 DESTINATION；列 settled）。回傳這個 tick 要不要照常推進
     * （PAUSED 的交還門、WAIT 的提示、DESTINATION 的目的端）。{@code since} 是這一段 PREPARE 開始的 server tick，{@code prepared} 是這一段的投影是否已完成；{@code cancel} 是這個 SID
     * 取消自己的退避（HomePassage 的 per-SID 簿記，獨立於決定 PAUSED 的那一份）；{@code stationSealable} 只在 PAUSED 時呼叫（見類別說明）。
     */
    boolean advance(HomeSessionRecord row, int since, int now, HomePassage.PrepareStep step, boolean prepared, CollapseBackoff cancel, BooleanSupplier stationSealable) {
        var sid = row.sessionUuid();
        var segment = segment(sid, since);
        if (step == HomePassage.PrepareStep.WAIT) segment.lastWait = STATION_WAIT;
        int limit = PrepareTimeout.limitTicks();
        if (!PrepareTimeout.expired(since, now, limit)) return true;
        if (!segment.warned) {
            segment.warned = true;
            // M9 T12 Step 0（T11 品質 M-5）：中性字句。PAUSED 而當站權威會封存、或一直沒有 mint 時並不取消，不取消的原因另記（INFO 每段一則、沒有 mint 的 WARN 每個 SID 一則）。
            LOGGER.warn(LOG_MARKER, "PREPARE 逾時：一般門旅程同一段 PREPARE 滿 {} ticks 仍未提交 PASSAGE_READY，接著嘗試取消這一趟（取消成立時當站的門恢復一般開門，要親手重新關門"
                    + "才再出發；沒有取消時另記原因）：session={} chamber={} 目的地={} 最後一次等待的原因：{}，段開始 tick {}", limit, sid, row.chamberUuid(), destination(row),
                    lastWait(segment, step, prepared), since);
        }
        if (!attemptCancel(since, now, limit, cancel)) return true;
        if (defer(step, stationSealable)) {
            if (!segment.deferLogged) {
                segment.deferLogged = true;
                LOGGER.info(LOG_MARKER, "一般門旅程 PREPARE 已逾時，但當站權威已是會封存的失效：不取消這一趟，退避期過後先封存（這一段 PREPARE 只記一次）：session={} chamber={}", sid,
                        row.chamberUuid());
            }
            return true;
        }
        var result = HomeClosure.onPrepareTimedOut(server, row, server.getOverworld().getTime());
        return switch (afterCancel(result, unchanged(row))) {
            case ENDED -> {
                LOGGER.info(LOG_MARKER, "PREPARE 逾時，這一趟已取消（一般門旅程；checked 結案 PREPARE_TIMEOUT，由回程終局 owner 收尾：當站的門改為一般開門；不重抽，目的宇宙保留）：session={} "
                        + "chamber={} 目的地={}", sid, row.chamberUuid(), destination(row));
                yield false;
            }
            case ADVANCE -> {
                cancel.failed(now);
                if (result == HomeClosure.PrepareTimeoutResult.NOT_MINTED && notMintedWarned.put(sid, Boolean.TRUE) == null)
                    LOGGER.warn(LOG_MARKER, "一般門旅程準備逾時的取消沒有提交（結案的前提這個 tick 不成立，沒有 mint）：依取消自己的退避（{} ticks 後，tick {}）重試；這個 tick 照常準備：session={} chamber={}",
                            cancel.delayTicks(), cancel.retryAtTick(), sid, row.chamberUuid());
                yield true;
            }
            case HALT -> false;
        };
    }

    /** HomePassage 的目的端等待（{@code destinationWait}）：記下這一段最後一次等待的原因，給逾時 WARN 用。不在 PREPARE（{@code since < 0}）時不記。 */
    void waited(UUID sid, int since, String what) {
        if (since >= 0) segment(sid, since).lastWait = what;
    }

    /** 只留仍在 journal 的 SID 的簿記（HomePassage 的 {@code retainAll}）。 */
    void retainAll(Set<UUID> sids) {
        segments.keySet().retainAll(sids);
        notMintedWarned.keySet().retainAll(sids);
    }

    private Segment segment(UUID sid, int since) {
        var segment = segments.get(sid);
        if (segment == null || segment.since != since) {
            segment = new Segment(since);
            segments.put(sid, segment);
        }
        return segment;
    }

    /**
     * 取消之後 journal 仍是這個 tick 開頭讀到的列：current＝flushed＝{@code row}、沒有未確認的 roll-forward、沒有送出中的寫出、沒有隔離。
     * <p>這是 T4 檔 {@code HomeClosure.settled}（private）的逐字複本（M9 T12 Step 0，T11 品質 M-6）：保護檔不放寬可見性，所以這裡另寫一份，兩者的條件必須相同；改其中一份時
     * 另一份一起改（改 {@code HomeClosure} 要先問使用者）。
     */
    private boolean unchanged(HomeSessionRecord row) {
        var journal = SessionRecoveryState.get(server);
        var sid = row.sessionUuid();
        return row.equals(journal.allSessions().get(sid)) && row.equals(journal.allFlushedSessions().get(sid)) && !journal.rollForwardPending(sid)
                && !journal.pendingSessions().containsKey(sid) && !journal.quarantinedSessions().contains(sid);
    }

    /** 逾時 WARN 裡「最後一次等待的原因」。 */
    private static String lastWait(Segment segment, HomePassage.PrepareStep step, boolean prepared) {
        if (step == HomePassage.PrepareStep.PAUSED) return READY_BACKOFF;
        if (segment.lastWait != null) return segment.lastWait;
        return prepared ? "準備已完成，等待提交 PASSAGE_READY" : "（這一段沒有記到等待）";
    }

    private static String destination(HomeSessionRecord row) {
        return row.explore().map(explore -> explore.destination() instanceof Destination.Universe universe ? universe.id().value().toString() : explore.destination().toString())
                .orElse("（沒有）");
    }
}
