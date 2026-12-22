package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseService.LOG_MARKER;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.M9Feedback;
import dev.quantumchamber.collapse.CollapseService.Prepare;
import dev.quantumchamber.collapse.CollapseService.Track;
import dev.quantumchamber.persistence.FailureText;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState.TerminalOrigin;
import dev.quantumchamber.persistence.SessionRecoveryState.TerminalResult;
import dev.quantumchamber.superposition.SessionState;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ServerWorld;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M9 T10：舊列（{@code Destination=UNIVERSE}）的準備 5 分鐘逾時（spec 2.2～2.4、2.6、[D-1]～[D-3]、[D-29]）。每個 {@link CollapseService} 一份，只在 server thread、經它的 tick
 * 呼叫，共用它每個 tick 取得的 context（journal、server tick）。
 * <ul>
 * <li><b>判斷時點</b>（{@link #advance}）：每個 PREPARE 的 tick，在 {@link CollapsePhase#derive} 以閘門確認仍在 PREPARE 之後、推進目的端之前（[D-2]）。所以同一個 tick 閘門失效時先退回
 *     WAITING，不逾時（spec 2.6）。計時以這一段的 {@link Prepare#since}（server tick），只在記憶體；離開 PREPARE、進 SEALED、重啟都會重新起算（[D-1]）。</li>
 * <li><b>取消</b>：逾時而且取消自己的 per-SID 退避（{@link CollapseBackoff}，200→12000；獨立於 {@code Track.backoff}，不影響 READY 提交的退避，也不讓參與者關門被擋）允許時，
 *     checked 終局 {@code PREPARE_TIMED_OUT}。結果依 {@link #afterTerminate}：已終局 → 上鎖（M7 v1.6 A 上鎖事件 5）→ 釋放 → 一般開門 → 刷新 Controller → 對在線參與者提示；
 *     寫出前被拒或寫出失敗而還原 → 記一次退避失敗、WARN（同 SID、同原因一則），這個 tick 照常推進；寫出結果不明 → 這個 tick 停止推進，交給既有的收斂。</li>
 * <li><b>結果不明之後</b>（[D-29]）：同一個 server instance 記得這個 SID 的取消是逾時發起的。收斂成移除時視同取消已成立：補設原艙 latch（Controller 所在 chunk 沒載入時，在系統改門
 *     （無主量子膜的正規化）之前補設），釋放 runtime 與票，刷新 Controller；不補送提示。收斂回 COLLAPSING 時，這一段 PREPARE 從 0 重新起算（spec 2.4、第 9 節）。</li>
 * <li>每段一則逾時 WARN（「PREPARE 逾時：」，帶 session、chamber、目的地與最後一次等待的原因；spec 2.2）。600 ticks 的等待 WARN 照舊（{@code CollapseService.prepareWait}）。</li>
 * </ul>
 * HOME 列與一般門列不在這裡（一般門列的逾時經 T4 檔 {@code HomeClosure}，T11）。這裡的每一則 log 都帶 {@link CollapseService#LOG_MARKER}。
 */
final class LegacyPrepareTimeout {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** {@link CollapseService#warn} 的寫入種類：逾時的取消（checked 終局 {@code PREPARE_TIMED_OUT}）寫出之前被拒或寫出失敗而還原（照常推進）。 */
    static final String CANCEL = "準備逾時的取消";
    /**
     * {@link CollapseService#warn} 的寫入種類：逾時的取消寫出結果不明（停止推進）。去重鍵與 {@link #CANCEL} 分開（T11 Step 0，T10 品質 M-3：同一個原因先「寫不出去」、之後「結果不明」時，
     * 後者不被前者吞掉）；字句仍含「準備逾時的取消沒有完成」。
     */
    static final String CANCEL_UNKNOWN = "寫出結果不明的準備逾時的取消";
    /** 1.3.3 S11：等待逾時的取消（checked 終局 {@code WAIT_TIMED_OUT}）的兩種寫入種類，比照 {@link #CANCEL}、{@link #CANCEL_UNKNOWN}（去重鍵分開）。 */
    static final String WAIT_CANCEL = "等待逾時的取消", WAIT_CANCEL_UNKNOWN = "寫出結果不明的等待逾時的取消";
    /** {@link #afterTick} 的逐筆處置丟出例外時，WARN 的開頭（T11 Step 0，T10 品質 M-1）。 */
    private static final String CONVERGED_FAILED = "準備逾時的取消之後的逐筆處置";

    /** 取消（checked 終局）的結果之後，這個 tick 怎麼走（{@link #afterTerminate}）。 */
    enum Next {
        /** 已終局：照 spec 2.3 舊列第 3 點收尾，這個 tick 不再推進。 */
        ENDED,
        /** 寫出之前就被拒，或寫出失敗而 journal 還原成這個 tick 開頭讀到的列：記一次取消的退避失敗，這個 tick 照常推進。 */
        ADVANCE,
        /** 寫出結果不明（journal 已不是這個 tick 開頭讀到的列）：這個 tick 停止推進（不改門、不提交 READY），交給既有的收斂。 */
        HALT
    }

    /** spec 2.3：{@code terminate} 的每一種結果之後這個 tick 怎麼走（純函式，窮舉）。 */
    static Next afterTerminate(TerminalResult.Status status) {
        return switch (Objects.requireNonNull(status, "status")) {
            case REMOVED -> Next.ENDED;
            case REJECTED, RESTORED -> Next.ADVANCE;
            case QUARANTINED, ROLL_FORWARD_PENDING -> Next.HALT;
        };
    }

    /** 這個 tick 要不要嘗試取消（純函式）：這一段已逾時（上限 {@code limit}），而且在取消自己的退避期之外。 */
    static boolean attemptCancel(long since, long now, long limit, CollapseBackoff cancel) {
        return PrepareTimeout.expired(since, now, limit) && cancel.ready(now);
    }

    private final CollapseService service;
    /** 每個 SID 取消的退避（獨立於 {@code Track.backoff}）；SID 終局或離開 journal 時移除。 */
    private final Map<UUID, CollapseBackoff> cancelBackoff = new HashMap<>();
    /** 取消的寫出結果不明、還沒收斂的 SID → 寫入前的 view（[D-29]：收斂成移除時上鎖與釋放用）。 */
    private final Map<UUID, SessionRecoveryRecord> unresolved = new HashMap<>();
    /** 要補設、但 Controller 所在 chunk 還沒載入的 latch：chamber → view。 */
    private final Map<UUID, SessionRecoveryRecord> pendingLatch = new HashMap<>();
    /** {@link #afterTick} 逐筆失敗的 WARN 去重：SID → 最近一次的（處置、原因）鍵；成功或終局時移除。 */
    private final Map<UUID, String> isolatedWarned = new HashMap<>();

    LegacyPrepareTimeout(CollapseService service) { this.service = Objects.requireNonNull(service, "service"); }

    /**
     * 一個 PREPARE 的 tick（UNIVERSE；呼叫端已確認 {@code derive} 仍在 PREPARE、current＝flushed＝{@code view}、journal 沒有未 checked 的 authority）。回傳這個 tick 要不要照常推進
     * 目的端（{@code CollapseService.prepareUniverse}）。
     */
    boolean advance(SessionRecoveryRecord view, Track track) {
        var progress = Objects.requireNonNull(track.prepare, "PREPARE 的簿記應已由 enterPrepare 建立");
        var sid = view.sessionUuid();
        int now = service.now;
        int limit = PrepareTimeout.limitTicks();
        if (!PrepareTimeout.expired(progress.since, now, limit)) return true;
        if (!progress.timeoutWarned) {
            progress.timeoutWarned = true;
            LOGGER.warn(LOG_MARKER, "PREPARE 逾時：同一段 PREPARE 滿 {} ticks 仍未提交 PASSAGE_READY，取消這一趟（門恢復一般開門，要親手重新關門才再出發）：session={} chamber={} "
                    + "目的地={} 最後一次等待的原因：{}，段開始 tick {}", limit, sid, view.chamberUuid(), CollapseService.describe(view.collapse().destination()),
                    lastWait(track, progress, now), progress.since);
        }
        var backoff = cancelBackoff.computeIfAbsent(sid, ignored -> new CollapseBackoff());
        if (!attemptCancel(progress.since, now, limit, backoff)) return true;
        return cancel(view, backoff, false) == Next.ADVANCE;
    }

    /**
     * 1.3.3 S11：等待已到期的一個 tick（{@link TripWait#expired}：COLLAPSING 的 WAITING，或 DORMANT；呼叫端已確認閘門這個 tick 不成立、current＝flushed＝{@code view}、journal
     * 沒有未 checked 的 authority）。取消走和準備逾時同一條路（{@link #cancel}：同一份取消的退避、同樣的三種結果、同樣的收尾與 latch、同樣的提示），只有終局的起點是
     * {@code WAIT_TIMED_OUT}、log 的字句是「等待逾時」。回傳這個 tick 要不要照常等待（寫出之前被拒、寫出失敗而還原、或還在取消的退避期內：條件恢復時照樣自動繼續）；
     * 已取消或寫出結果不明時回 false。
     */
    boolean cancelWait(SessionRecoveryRecord view, Track track) {
        var wait = track.wait;
        var sid = view.sessionUuid();
        int now = service.now;
        if (!wait.timeoutWarned) {
            wait.timeoutWarned = true;
            int limit = PrepareTimeout.limitTicks();
            LOGGER.warn(LOG_MARKER, "等待逾時：選門之後的等待滿上限仍不能繼續（這一段自 tick {} 起，上限 {} ticks；這一趟第一次等待在 tick {}，總上限 {} ticks），取消這一趟（"
                    + "要親手重新關門才再出發）：session={} chamber={} 狀態={} 目的地={} 來源艙的訊號={}", wait.since(), limit, wait.first(), (long) TripWait.TOTAL_FACTOR * limit, sid,
                    view.chamberUuid(), view.state(), destination(view), service.sourceSignal(view));
        }
        var backoff = cancelBackoff.computeIfAbsent(sid, ignored -> new CollapseBackoff());
        if (!backoff.ready(now)) return true;
        return cancel(view, backoff, true) == Next.ADVANCE;
    }

    /**
     * 取消的一次嘗試（checked 終局）與它的三種結果（{@link #afterTerminate}）。{@code waiting}：等待逾時（1.3.3 S11，起點 {@code WAIT_TIMED_OUT}）；否則是準備逾時
     * （起點 {@code PREPARE_TIMED_OUT}）。
     */
    private Next cancel(SessionRecoveryRecord view, CollapseBackoff backoff, boolean waiting) {
        var sid = view.sessionUuid();
        int now = service.now;
        var result = service.journal.terminate(service.server, view, waiting ? TerminalOrigin.WAIT_TIMED_OUT : TerminalOrigin.PREPARE_TIMED_OUT);
        var next = afterTerminate(result.status());
        switch (next) {
            case ENDED -> cancelled(view, waiting);
            case ADVANCE -> {
                backoff.failed(now);
                service.warn(sid, waiting ? WAIT_CANCEL : CANCEL, result.failure().orElseThrow(), result.status().name(), "依取消自己的退避（" + backoff.delayTicks() + " ticks 後，tick "
                        + backoff.retryAtTick() + "）重試；" + (waiting ? "這個 tick 照常等待（條件恢復時照樣自動繼續）" : "這個 tick 照常準備（門、等待、提交 PASSAGE_READY 都照舊）"));
            }
            case HALT -> {
                unresolved.put(sid, view);
                service.warn(sid, waiting ? WAIT_CANCEL_UNKNOWN : CANCEL_UNKNOWN, result.failure().orElseThrow(), result.status().name(), waiting
                        ? "寫出結果不明，這個 tick 停止推進，交給既有的收斂；收斂成移除時視同已取消並補設原艙 latch，收斂回原狀時等待重新計時"
                        : "寫出結果不明，這個 tick 停止推進（不改門、不提交 PASSAGE_READY），交給既有的收斂；收斂成移除時視同已取消並補設原艙 latch，收斂回 COLLAPSING 時 PREPARE 從 0 重新起算");
            }
        }
        return next;
    }

    /** log 用的目的地：COLLAPSING 讀列上的 Destination；DORMANT 還沒有，依選中的候選推導。 */
    private static String destination(SessionRecoveryRecord view) {
        return CollapseService.describe(view.state() == SessionState.COLLAPSING ? view.collapse().destination() : CollapseService.destination(view));
    }

    /** 逾時 WARN 裡「最後一次等待的原因」。 */
    private static String lastWait(Track track, Prepare progress, int now) {
        if (track.readyPaused(now)) return "提交 PASSAGE_READY 或參與者關門的終局失敗之後的退避";
        if (progress.lastWait != null) return progress.lastWait;
        return progress.ready ? "準備已完成，等待提交 PASSAGE_READY" : "（這一段沒有記到等待）";
    }

    /** spec 2.3 舊列第 3 點：終局確認之後依序上鎖 → 釋放 → 一般開門 → 刷新 Controller → 對在線參與者提示。 */
    private void cancelled(SessionRecoveryRecord view, boolean waiting) {
        latchOrDefer(view);
        service.terminated(view);
        if (waiting) LOGGER.info(LOG_MARKER, "等待逾時，這一趟已取消（checked 終局 WAIT_TIMED_OUT；不重抽，已配置的目的宇宙保留；等待期間原艙門本來就照一般門、不改門；要親手重新關門才再出發）：session={} "
                + "chamber={} 目的地={}", view.sessionUuid(), view.chamberUuid(), destination(view));
        else LOGGER.info(LOG_MARKER, "PREPARE 逾時，這一趟已取消（checked 終局 PREPARE_TIMED_OUT；不重抽，目的宇宙保留；原艙門改為一般開門，要親手重新關門才再出發）：session={} chamber={} "
                + "目的地={}", view.sessionUuid(), view.chamberUuid(), CollapseService.describe(view.collapse().destination()));
        // 1.3.3 S11：等待（WAITING、DORMANT）期間門不由旅程管，閘門失效時已交還一般開門；取消不再改門。原艙這時可能已拆除或原地重建成另一座艙，也不該替它開門。
        if (!waiting) service.originDoors.openDoor(view, 0);
        service.refresh(view);
        for (var person : view.participants()) {
            var player = service.server.getPlayerManager().getPlayer(person.playerUuid());
            if (player != null && !player.isRemoved()) M9Feedback.actionbar(player, M9Feedback.Message.PREPARE_TIMED_OUT);
        }
    }

    /**
     * 取消的寫出結果不明之後，這個 SID 回到正常推進（收斂回 COLLAPSING；{@code CollapseService.collapsing} 走過 roll-forward 與 CAS 的檢查時呼叫）：這一段 PREPARE 從 0 重新起算
     * （spec 2.4「收斂回 COLLAPSING」、第 9 節）。不是這種 SID 時不做事。
     */
    void resumeAfterHalt(SessionRecoveryRecord view, Track track) {
        if (unresolved.remove(view.sessionUuid()) == null) return;
        if (track.prepare != null) track.prepare = new Prepare(service.now);
        // 1.3.3 S11：等待逾時的取消也走這裡（DORMANT 由 CollapseService.resumeDormant 呼叫）：等待的兩個計時重新起算。
        track.wait.restart();
        LOGGER.info(LOG_MARKER, "準備逾時的取消沒有成立，已收斂回 COLLAPSING：PREPARE 從 0 重新起算：session={} chamber={}（等待逾時的取消也是：收斂回原狀 {}，等待重新計時）", view.sessionUuid(),
                view.chamberUuid(), view.state());
    }

    /**
     * 每個 tick 推進完舊列與 HOME 列之後（{@code CollapseService.tick}）：取消的寫出結果不明、之後已收斂成移除（current 與 flushed 都沒有）的 SID，視同取消已成立（[D-29]）；
     * 離開 journal 的 SID 丟掉取消的退避；補設等著 chunk 載入的 latch。
     * <p>T11 Step 0（T10 品質 M-1、M-2）：
     * <ul>
     * <li>收斂成移除的補設與釋放、等著 chunk 的 latch 都逐筆隔離例外（{@link #isolated}）：一筆丟出不影響其他筆，也不往外丟（同一個 tick 的 {@code applyPending} 照常）；成功之後才從
     *     待處理中移除，失敗依（SID、原因）去重記 WARN、下一個 tick 重試（{@code latchRearm} 與釋放都是冪等的）。</li>
     * <li>「結果不明」的 SID 在 journal 裡（current 優先，沒有時看 flushed）已不是 COLLAPSING（例如之後停在 SEALED、PASSAGE_READY）時丟掉：之後它被其他路徑移除，不是逾時的取消成立。</li>
     * </ul>
     */
    void afterTick() {
        var journal = service.journal;
        var current = journal.records();
        var flushed = journal.flushedRecords();
        var removed = new ArrayList<SessionRecoveryRecord>();
        for (var view : List.copyOf(unresolved.values())) {
            var sid = view.sessionUuid();
            var row = current.containsKey(sid) ? current.get(sid) : flushed.get(sid);
            if (row == null) removed.add(view);
            // 1.3.3 S11：等待逾時的取消也可能從 DORMANT（MEASURED）發起，所以和取消當下的狀態比，不寫死 COLLAPSING。
            else if (row.state() != view.state()) {
                unresolved.remove(sid);
                LOGGER.info(LOG_MARKER, "準備逾時的取消原本寫出結果不明，之後這一趟已是 {}（不是收斂回 COLLAPSING，也不是移除）：不再當成逾時發起的取消：session={} chamber={}", row.state(), sid,
                        view.chamberUuid());
            }
        }
        for (var view : isolated(removed, this::convergedRemoval, (view, failure) -> isolatedFailed(view, "準備逾時的取消收斂成移除之後的補設與釋放", failure))) {
            unresolved.remove(view.sessionUuid());
            isolatedWarned.remove(view.sessionUuid());
        }
        cancelBackoff.keySet().removeIf(sid -> !current.containsKey(sid) && !flushed.containsKey(sid));
        for (var view : isolated(List.copyOf(pendingLatch.values()), this::latchIfLoaded, (view, failure) -> isolatedFailed(view, "補設等著 chunk 載入的原艙 latch", failure))) {
            pendingLatch.remove(view.chamberUuid(), view);
            isolatedWarned.remove(view.sessionUuid());
        }
    }

    /** [D-29]：收斂成移除時視同取消已成立：上鎖（或等 chunk 載入時補設）→ 釋放 → 刷新 Controller；不補送提示。回 true（{@link #isolated} 的成功）。 */
    private boolean convergedRemoval(SessionRecoveryRecord view) {
        latchOrDefer(view);
        service.terminated(view);
        LOGGER.info(LOG_MARKER, "準備逾時的取消收斂成移除（寫出結果原本不明）：視同這一趟已取消，已補設原艙 latch（Controller 所在 chunk 還沒載入時在系統改門之前補設）；原艙門由無主量子膜的"
                + "正規化改為一般開門，不補送提示：session={} chamber={}", view.sessionUuid(), view.chamberUuid());
        service.refresh(view);
        return true;
    }

    /** {@link #afterTick} 的逐筆失敗：依（SID、原因）去重記 WARN（{@link #CONVERGED_FAILED} 開頭），下一個 tick 重試。 */
    private void isolatedFailed(SessionRecoveryRecord view, String what, RuntimeException failure) {
        var key = what + "：" + FailureText.dedupeKey(failure);
        if (key.equals(isolatedWarned.put(view.sessionUuid(), key))) return;
        LOGGER.warn(LOG_MARKER, "{}（{}）丟出例外，留著下一個 tick 重試：session={} chamber={}：{}", CONVERGED_FAILED, what, view.sessionUuid(), view.chamberUuid(),
                FailureText.describe(failure), failure);
    }

    /**
     * 逐筆執行 {@code body}（純函式的組合，T11 Step 0，T10 品質 M-1）：一筆丟出 {@link RuntimeException} 不影響之後的筆，也不往外丟，改交給 {@code failed}；回傳 {@code body} 回 true
     * 而且沒有丟出的那些（依原順序），呼叫端只把它們從待處理中移除。
     */
    static <T> List<T> isolated(Collection<T> items, Predicate<T> body, BiConsumer<T, RuntimeException> failed) {
        var done = new ArrayList<T>();
        for (var item : items) {
            try {
                if (body.test(item)) done.add(item);
            } catch (RuntimeException failure) {
                failed.accept(item, failure);
            }
        }
        return done;
    }

    /**
     * 終局之後的收尾順序（M9 T12 Step 0，T11 品質 M-1；純函式的組合）：先 {@code release}（{@code CollapseService.terminated} 的釋放 runtime、來源與目的世界的票，可能丟出），
     * 它沒有丟出才 {@code forget}（{@link #forget}）。釋放丟出時不 forget：{@link #afterTick} 收斂成移除的那一筆仍在 {@code unresolved}、下一個 tick 重試（釋放與上鎖都是冪等的），
     * WARN 去重的那一筆在重試成功時才清，不會留下沒有對應的記憶。
     */
    static void releaseThenForget(Runnable release, Runnable forget) {
        release.run();
        forget.run();
    }

    /** 這個 SID 已終局（{@code CollapseService.terminated}，釋放成功之後，{@link #releaseThenForget}）：丟掉它的退避與「結果不明」的記憶。 */
    void forget(UUID sid) {
        cancelBackoff.remove(sid);
        unresolved.remove(sid);
        isolatedWarned.remove(sid);
    }

    /**
     * 系統要替這座艙改門之前（無主量子膜的正規化，{@code OriginDoors.applyOwnerless}）：有等著 chunk 載入的 latch 就先補設（比照 M7 v1.6 A 事件 1、2「未載入時在系統套用改門之前補設」）。
     */
    void latchBeforeSystemDoor(ServerWorld world, ChamberFrame frame, UUID chamber) {
        if (pendingLatch.remove(chamber) != null) OriginDoors.latchRearm(world, frame, chamber);
    }

    /** 設原艙 Controller 的 latch（M7 v1.6 A 上鎖事件 5）；Controller 所在 chunk 沒載入時記下，等載入或系統改門之前再補設。 */
    private void latchOrDefer(SessionRecoveryRecord view) {
        if (!latchIfLoaded(view)) pendingLatch.put(view.chamberUuid(), view);
    }

    /** Controller 所在 chunk 已載入時設 latch（{@link OriginDoors#latchRearm}，只查詢、不載入）並回 true；沒載入時回 false。 */
    private boolean latchIfLoaded(SessionRecoveryRecord view) {
        var origin = view.origin();
        var world = service.server.getWorld(RegistryKey.of(RegistryKeys.WORLD, origin.worldKey()));
        var pos = origin.controllerPos();
        if (world == null || world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4) == null) return false;
        OriginDoors.latchRearm(world, new ChamberFrame(pos, origin.facing()), view.chamberUuid());
        return true;
    }
}
