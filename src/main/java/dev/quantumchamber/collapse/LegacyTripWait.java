package dev.quantumchamber.collapse;

import dev.quantumchamber.collapse.CollapseService.Track;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import java.util.Objects;

/**
 * 1.3.3 S11：從原艙出發的旅程（舊列）在選門之後的等待：自動繼續的判斷、等待的計時與提示、到期時的取消。每個 {@link CollapseService} 一份，只在 server thread、經它的 tick 呼叫，
 * 共用它每個 tick 取得的 context。計時與規則在 {@link TripWait}（每個 session 一份，在 {@link Track#wait}）；取消走 {@link LegacyPrepareTimeout#cancelWait}（和準備逾時同一條
 * 終局路徑與 latch）。
 * <ul>
 * <li><b>WAITING 的閘門</b>（{@link #gate}）：原參與者由艙外進入的邊緣（{@link EntryWatch#gate}，含本 instance 第一次以位準評估）照舊立即成立；另外，條件的位準成立（來源艙
 *     OK、有可用的原參與者在艙內）而且不在「準備到一半閘門失效」之後的退避期內，也成立。</li>
 * <li><b>DORMANT 的續行</b>（{@link #dormantReady}）：只看位準；提交失敗之後的 per-session 退避（{@code Track.backoff}）由呼叫端照舊把關，所以寫入失敗時不會每個 tick 重試。</li>
 * <li><b>可重試的 SEALED</b>（{@link #sealedRetry}）：邊緣照舊；另外位準成立而且在自動重試自己的退避期之外（{@link Track#sealRetry}：每次以可重試的原因封存就加倍，不因
 *     RESOLVE 成功而重設，所以「重試 → 又封存」不會變成每 200 ticks 一輪）時也觸發。兩者之後都還要過 {@code Track.backoff}。沒有上限。</li>
 * <li><b>等待的一個 tick</b>（{@link #waiting}）：閘門這個 tick 不成立之後才呼叫。到期就取消；否則在提示的時點對艙內的原參與者送提示。</li>
 * </ul>
 * 這裡不記 log（進入準備、取消各自在 {@code CollapseService.enterPrepare} 與 {@link LegacyPrepareTimeout} 記）。
 */
final class LegacyTripWait {
    private final CollapseService service;

    LegacyTripWait(CollapseService service) { this.service = Objects.requireNonNull(service, "service"); }

    /** PREPARE 的閘門（上一個 tick 不在 PREPARE）這個 tick 是否成立；見類別說明。來源艙的訊號每個 tick 至多查詢一次。 */
    boolean gate(SessionRecoveryRecord view, Track track) {
        return TripWait.gate(track.entry(false), track.wait, service.now, service.inside(view), service::triggerReady, () -> service.sourceSignal(view));
    }

    /** DORMANT 這個 tick 條件是否成立（位準）：來源艙 OK，而且有可用的原參與者在艙內。 */
    boolean dormantReady(SessionRecoveryRecord record) {
        return EntryWatch.level(service.inside(record), service::triggerReady, () -> service.sourceSignal(record));
    }

    /** 可重試的 SEALED 這個 tick 是否觸發重試（之後呼叫端再看 {@code Track.backoff}）。{@code startup}：開服 attach 當下就在 journal。 */
    boolean sealedRetry(SessionRecoveryRecord view, Track track, boolean startup) {
        var inside = service.inside(view);
        var signal = TripWait.once(() -> service.sourceSignal(view));
        boolean edge = track.entry(startup).trigger(inside, service::triggerReady, signal);
        return TripWait.resume(edge, track.sealRetry.ready(service.now), () -> EntryWatch.level(inside, service::triggerReady, signal));
    }

    /**
     * 等待的一個 tick（COLLAPSING 的 WAITING，或 DORMANT；呼叫端已確認這個 tick 不能繼續、current＝flushed＝{@code view}）。回傳這個 tick 是否到此為止：這一趟已取消，或取消的
     * 寫出結果不明（交給既有的收斂）。
     */
    boolean waiting(SessionRecoveryRecord view, Track track) {
        var wait = track.wait;
        int now = service.now;
        wait.waiting(now);
        if (wait.expired(now, PrepareTimeout.limitTicks())) return !service.timeouts.cancelWait(view, track);
        TripWaitNotices.send(service.server, wait.since(), now, () -> service.sourceSignal(view), () -> service.inside(view), service::triggerReady);
        return false;
    }
}
