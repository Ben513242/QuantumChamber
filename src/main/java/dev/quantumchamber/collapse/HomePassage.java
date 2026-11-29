package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseService.LOG_MARKER;

import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberDetector;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.WorldChamberBlockView;
import dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.persistence.FailureText;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.Selected;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M7 T6 的回程塌縮流程（HOME 列；T6 設計稿第 2 節）。{@link CollapseService} 每個 END tick 在 legacy 迴圈之後，對每一筆 flushed HOME 列呼叫 {@link #tick}；
 * 實例由這個 server instance 的 {@code CollapseService} 持有（開服時擷取當下的 HOME 列，2.5），停服時隨它移除。
 * <ul>
 * <li>每個 SID、每個 server tick 最多推進一次（per-SID 的 {@code lastTick}，2.1）；per-SID 狀態只在 {@link #tick} 內建立，開服擷取只記 SID 集合。</li>
 * <li>每列開頭（2.2）：session operation guard 忙碌、隔離、roll-forward 未確認、current／flushed 與傳入的列不一致、CloseIntent 不是 NONE、有 StopReason，或有排隊中的
 *     原艙根事件（{@link HomeRootFence#queued}）時都不推進；後三者交 {@link HomeClosure}。</li>
 * <li>選定的 MEASURED（2.3 前三列）：本 instance 選定的 live 列在選門之後的第一個 tick 提交 COLLAPSING；提交被拒只記 WARN 與退避，不再 live 重試，由 T5 的保留式
 *     返還送到 DORMANT。開服當下就在的非 DORMANT 列不提交，等返還到 DORMANT。DORMANT 只在原參與者由 B 艙外進入 B 艙內的邊緣、B 的物理訊號 OK、退避期外、B 權威 VALID
 *     時提交（2.4）；B 還沒載入，或 B 權威只是有未確認的寫入時，不消耗這次觸發。提交之後請 SSM 登記 B 來源票的 owner
 *     （{@link SuperpositionSessionManager#adoptHomeSource}，2.6；owner 不換、既有的票原地沿用）。</li>
 * <li>每一筆 journal 寫入都在該 SID 的 session operation guard 內，寫入前核 current＝flushed＝傳入的列（2.7，I-4）。</li>
 * </ul>
 * COLLAPSING 之後的準備、READY、跨越與封存由 T6-3 起加入。只在 server thread 執行；每一則 log 都帶 {@link CollapseService#LOG_MARKER}。
 */
public final class HomePassage {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** WARN 的寫入種類（{@link #warn}）與附帶動作（{@link CollapseService#sideEffect}）。 */
    private static final String COMMIT = "提交 MEASURED→COLLAPSING", ADOPT = "登記 B 來源票 owner";
    /** DORMANT 的進入觸發成立、B 權威卻不是 VALID 的 WARN 去重鍵（值是那次的 {@link EntryStatus}）。 */
    private static final String ENTRY_REFUSED = "B 權威不是 VALID";

    private final MinecraftServer server;
    /** 開服當下 journal 的全部 HOME SID（2.5）：DORMANT 的首次觀察算觸發、開服當下非 DORMANT 的選定 MEASURED 等返還到 DORMANT。 */
    final Set<UUID> startupHome;
    /** 開服當下 CloseIntent＝NONE 的 PASSAGE_READY（2.5）：整個 instance 不推進、不重套 passable（T6-5 起使用）。 */
    final Set<UUID> startupReady;
    private final Map<UUID, Row> rows = new HashMap<>();
    private final Map<UUID, String> stepFailures = new HashMap<>();

    HomePassage(MinecraftServer server, Collection<HomeSessionRecord> startupRows) {
        this.server = Objects.requireNonNull(server, "server");
        var home = new LinkedHashSet<UUID>();
        var ready = new LinkedHashSet<UUID>();
        for (var row : startupRows) {
            home.add(row.sessionUuid());
            if (row.state() == SessionState.PASSAGE_READY && row.home().closeIntent() instanceof None) ready.add(row.sessionUuid());
        }
        startupHome = Set.copyOf(home);
        startupReady = Set.copyOf(ready);
    }

    /**
     * 一筆 flushed HOME 列這個 tick 的推進（{@link CollapseService} 每個 END tick 呼叫；GameTest 也可以在已清理的列上同步呼叫）。查本 server 的實例後委派；
     * 同一個 SID 在同一個 server tick 的第二次呼叫直接 return（2.1，讓「設定→同步呼叫→還原」不會在同一個 tick 被自然的 END tick 再推進一次）。
     */
    public static void tick(MinecraftServer server, HomeSessionRecord row) {
        Objects.requireNonNull(row, "row");
        if (!server.isOnThread()) throw new IllegalStateException("回程塌縮流程只在 server thread 推進");
        var passage = CollapseService.homePassage(server);
        if (passage == null) return;
        int now = server.getTicks();
        var state = passage.rows.computeIfAbsent(row.sessionUuid(), ignored -> new Row());
        if (state.lastTick == now) return;
        state.lastTick = now;
        passage.advance(row, now);
    }

    /** lastTick 守門之後的推進本體：每列開頭的檢查（2.2），再依列狀態分流（2.3）。 */
    private void advance(HomeSessionRecord row, int now) {
        var sid = row.sessionUuid();
        var state = rows.get(sid);
        var journal = SessionRecoveryState.get(server);
        var pages = CorridorPageManager.forServer(server);
        if (pages.operationInProgress(sid) || journal.quarantinedSessions().contains(sid) || journal.rollForwardPending(sid) || !settled(journal, row)) return;
        var h = row.home();
        if (!(h.closeIntent() instanceof None) || h.stopReason().isPresent() || HomeRootFence.queued(server, sid)) return;
        if (row.state() != SessionState.MEASURED || !(h.selection() instanceof Selected)) return;
        switch (measuredStep(pages.homeMeasuredReleaseComplete(sid), startupHome.contains(sid), state.liveFailed, state.backoff.ready(now))) {
            case WAIT -> { }
            case COMMIT_LIVE -> commit(row, state, journal, pages, now, false);
            case DORMANT_EDGE -> dormant(row, state, journal, pages, now);
        }
    }

    /** 選定 MEASURED 這個 tick 的處置（{@link #measuredStep}）。 */
    enum MeasuredStep { WAIT, COMMIT_LIVE, DORMANT_EDGE }

    /**
     * 選定 MEASURED 的分流（設計稿 2.3 前三列），純函式。{@code dormant}：保留式返還與清理已完成（全員已返還、空租約、走廊 space 已釋放）；{@code startup}：開服當下就在
     * journal；{@code liveFailed}：本 instance 的 live 提交被拒過；{@code backoffReady}：不在提交失敗之後的退避期內。
     * <ol>
     * <li>DORMANT 一律走 B 的進入觸發（退避在觸發成立之後才看）。</li>
     * <li>開服當下就在的非 DORMANT 列不提交，等返還引擎送到 DORMANT（spec §10 :299）。</li>
     * <li>本 instance 選定的 live 列在退避期外、沒有被拒過時提交；被拒過之後不再 live 重試（比照 M5：live 提交失敗交保留式返還，DORMANT 之後才依觸發與退避重試）。</li>
     * </ol>
     */
    static MeasuredStep measuredStep(boolean dormant, boolean startup, boolean liveFailed, boolean backoffReady) {
        if (dormant) return MeasuredStep.DORMANT_EDGE;
        if (startup || liveFailed || !backoffReady) return MeasuredStep.WAIT;
        return MeasuredStep.COMMIT_LIVE;
    }

    /**
     * DORMANT 的續行（設計稿 2.3 DORMANT 列、2.4；§7.1 沿 M5）：原參與者由 B 艙外進入 B 艙內（開服當下就在的 SID 第一次觀察到在艙內也算）而且沒有被其他 session 佔用。
     * B 的物理訊號是 NOT_LOADED 時不消耗這次觸發（之後每個 tick 再判斷，H7）；其他物理條件不成立、或在退避期內時照樣消耗，維持邊緣觸發。觸發成立之後核 B 權威：VALID 才提交；
     * UNKNOWN 或只是有未確認的寫入（技術等待）時不提交、不消耗；其他（永久錯配、其他來源的 AUTHORITY_UNREADABLE）不提交，記一次 WARN。
     */
    private void dormant(HomeSessionRecord row, Row state, SessionRecoveryState journal, CorridorPageManager pages, int now) {
        var sid = row.sessionUuid();
        var watch = state.entry(startupHome.contains(sid));
        var entered = watch.observe(inside(row)).stream().filter(player -> journal.participantsAvailable(List.of(player))).toList();
        if (entered.isEmpty()) return;
        var signal = entrySignal(row);
        if (signal == SourceSignal.NOT_LOADED) {
            watch.forget(entered);
            return;
        }
        if (signal != SourceSignal.OK) return;
        if (!state.backoff.ready(now)) {
            LOGGER.debug(LOG_MARKER, "回程 DORMANT 續行在退避期內，這次觸發不提交：session={} 下一次可在 tick {} 之後", sid, state.backoff.retryAtTick());
            return;
        }
        var check = entryCheck(row);
        switch (dormantEntry(check.status(), check.technicalWait())) {
            case COMMIT -> {
                state.warnings.remove(ENTRY_REFUSED);
                commit(row, state, journal, pages, now, true);
            }
            case WAIT -> watch.forget(entered);
            case REFUSE -> {
                if (!check.status().name().equals(state.warnings.put(ENTRY_REFUSED, check.status().name())))
                    LOGGER.warn(LOG_MARKER, "回程 DORMANT 的進入觸發成立，但 B 權威不是 VALID（{}），不提交 COLLAPSING（DORMANT 照舊持鎖）：session={} chamber={}", check.status(), sid,
                            row.chamberUuid());
            }
        }
    }

    /** DORMANT 的進入觸發成立之後，依 B 權威（{@link #entryCheck}）的處置（{@link #dormantEntry}）。 */
    enum DormantEntry { COMMIT, WAIT, REFUSE }

    /**
     * DORMANT 觸發成立之後的 B 權威分流（純函式）：VALID 提交；UNKNOWN 或只是有未確認的寫入（技術等待）時不提交、不消耗這次觸發；其他（永久錯配、其他來源的
     * AUTHORITY_UNREADABLE）不提交、消耗觸發。
     */
    static DormantEntry dormantEntry(EntryStatus status, boolean technicalWait) {
        if (status == EntryStatus.VALID) return DormantEntry.COMMIT;
        if (status == EntryStatus.UNKNOWN || technicalWait) return DormantEntry.WAIT;
        return DormantEntry.REFUSE;
    }

    /**
     * checked MEASURED→COLLAPSING（restore 類，設計稿 2.3、2.7）：只改狀態與提交時間；前置核對與寫入都在這個 SID 的 session operation guard 內（DORMANT 沒有走廊 space
     * 也照樣取，{@link CorridorPageManager#exclusiveOperation}）。成功之後清掉退避與進入觀察，請 SSM 登記 B 來源票的 owner（2.6）。被拒時記 WARN 與退避；live 的被拒另記
     * {@link Row#liveFailed}，之後不再 live 重試。
     */
    private void commit(HomeSessionRecord row, Row state, SessionRecoveryState journal, CorridorPageManager pages, int now, boolean dormant) {
        var sid = row.sessionUuid();
        var h = row.home();
        // HomeSessionRecord 的「提交時間」要求 committedAt ≥ selectedAt：世界時間被調回時以選定時間為下限（比照 HomeRootFence 的 stoppedAt）。
        long committedAt = Math.max(server.getOverworld().getTime(), ((Selected) h.selection()).selectedAtGameTime());
        var next = new HomeSessionRecord(sid, row.chamberUuid(), row.rootAnchor(), row.entryEndpoint(), row.participants(), row.spaceLeases(), SessionState.COLLAPSING,
                new Home(h.selection(), committedAt, h.passageOpenedAtGameTime(), h.passageExpiresAtGameTime(), h.crossed(), h.recoveryRequired(), h.stopReason(),
                        h.stoppedAtGameTime(), h.closeIntent(), h.sealedReason()));
        var result = pages.exclusiveOperation(sid, () -> settled(journal, row) ? journal.commitHomeRestore(server, row, next) : null);
        if (result == null) return;
        if (!result.committed()) {
            warn(sid, state, COMMIT, result.failure().orElseThrow(), result.status().name(),
                    dormant ? "退避期過後、下一次進入觸發時重試" : "不再 live 重試，交 T5 的保留式返還送到 DORMANT，之後依 B 的進入觸發與退避重試");
            state.backoff.failed(now);
            if (!dormant) state.liveFailed = true;
            return;
        }
        state.warnings.remove(COMMIT);
        state.backoff.reset();
        state.entry = null;
        CollapseService.sideEffect(state.warnings, () -> state.warnings, sid, ADOPT, "本 server instance 不重試，開服接手時依 checked 列重新登記",
                () -> sessions().adoptHomeSource(server, next));
        LOGGER.info(LOG_MARKER, "回程塌縮已提交（MEASURED→COLLAPSING）：session={} chamber={} 觸發={}", sid, row.chamberUuid(), dormant ? "DORMANT 續行" : "選門之後");
    }

    /** current＝flushed＝{@code row}，而且沒有送出中的寫出帶這個 SID（寫入前置，比照 {@link HomeClosure}）。 */
    private static boolean settled(SessionRecoveryState journal, HomeSessionRecord row) {
        var sid = row.sessionUuid();
        return row.equals(journal.allSessions().get(sid)) && row.equals(journal.allFlushedSessions().get(sid)) && !journal.pendingSessions().containsKey(sid);
    }

    /**
     * B 的物理訊號（設計稿 2.4 第 1 步；規則逐條與 {@code HomeClosure.entrySignal} 相同）：exact live B 不在或艙體外擴 3 格的鄰域沒有都 FULL 是 NOT_LOADED；Controller 不是
     * PROJECTION 或艙體驗證不通過是 INVALID；沒有即時紅石輸入是 LOW。只查詢、不載入。
     */
    SourceSignal entrySignal(HomeSessionRecord row) {
        var entry = row.entryEndpoint();
        var world = HomeClosure.exactEntry(server, entry);
        if (world == null) return SourceSignal.NOT_LOADED;
        var frame = new ChamberFrame(entry.controllerPos(), entry.facing());
        if (!CollapseService.neighborhoodLoaded(world, frame)) return SourceSignal.NOT_LOADED;
        var pos = frame.controllerPos();
        if (!(world.getBlockEntity(pos) instanceof ChamberControllerBlockEntity controller) || controller.instanceKind() != ChamberInstanceKind.PROJECTION
                || !new ChamberDetector().validate(new WorldChamberBlockView(world), frame).valid()) return SourceSignal.INVALID;
        return world.isReceivingRedstonePower(pos) ? SourceSignal.OK : SourceSignal.LOW;
    }

    /** B 權威的判定（{@link #entryCheck}）：{@code technicalWait} 只在重判之後仍是 AUTHORITY_UNREADABLE、而且原因是投影 ledger 或 catalog 有未確認的寫入時為真。 */
    record EntryCheck(EntryStatus status, boolean technicalWait) { }

    /**
     * B 權威（設計稿 2.4 第 2、3 步）：先 {@link HomeEndpointAuthority#inspectEntry}（catalog 不健康時在這一步就是 AUTHORITY_CORRUPT）；只在回 AUTHORITY_UNREADABLE 時，
     * 收斂投影 ledger 與 catalog 再重判一次（C-1）。重判仍是 AUTHORITY_UNREADABLE 時，投影 ledger 未確認、或 catalog 健康但未確認（{@code catalogRecord} 回 WAIT）是技術等待，
     * 其他是其他來源的 AUTHORITY_UNREADABLE。不改 {@code HomeEndpointAuthority}。
     */
    EntryCheck entryCheck(HomeSessionRecord row) {
        var entry = row.entryEndpoint();
        var status = HomeEndpointAuthority.inspectEntry(server, entry);
        if (status != EntryStatus.AUTHORITY_UNREADABLE) return new EntryCheck(status, false);
        var authorities = CollapseAuthorities.get(server);
        authorities.convergeIfNeeded(CollapseAuthorities.Authority.PROJECTION_LEDGER);
        authorities.convergeIfNeeded(CollapseAuthorities.Authority.CATALOG);
        status = HomeEndpointAuthority.inspectEntry(server, entry);
        boolean unconfirmed = status == EntryStatus.AUTHORITY_UNREADABLE && (authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER)
                || authorities.catalogRecord(entry.universeId()).status() == CollapseAuthorities.Lookup.Status.WAIT);
        return new EntryCheck(status, unconfirmed);
    }

    /** 原參與者中在線、存活、非旁觀、位於 B 的 world（以 world key 查，不要求 exact live），而且 bbox 完整在 B 艙 interior 內的人（比照 {@code CollapseService.inside}）。 */
    private Set<UUID> inside(HomeSessionRecord row) {
        var result = new LinkedHashSet<UUID>();
        var entry = row.entryEndpoint();
        var world = server.getWorld(RegistryKey.of(RegistryKeys.WORLD, entry.worldKey()));
        if (world == null) return result;
        var interior = ChamberGeometry.interiorBox(new ChamberFrame(entry.controllerPos(), entry.facing()));
        for (var person : row.participants()) {
            var player = server.getPlayerManager().getPlayer(person.playerUuid());
            if (player != null && !player.isRemoved() && player.isAlive() && !player.isSpectator() && player.getServerWorld() == world
                    && world.getEntity(player.getUuid()) == player && ChamberOccupantService.contains(interior, player.getBoundingBox()))
                result.add(person.playerUuid());
        }
        return result;
    }

    private static SuperpositionSessionManager sessions() {
        if (ChamberSessions.gateway() instanceof SuperpositionSessionManager manager) return manager;
        throw new IllegalStateException("session gateway 不是 SuperpositionSessionManager，不能登記 B 來源票");
    }

    /** 依 (SID, 寫入種類, {@link FailureText#dedupeKey}) 去重記 WARN；{@code next} 是之後實際會發生的事。 */
    private static void warn(UUID sid, Row state, String what, RuntimeException failure, String status, String next) {
        if (!CollapseService.firstWarning(state.warnings, what, failure)) return;
        LOGGER.warn(LOG_MARKER, "回程塌縮流程的{}沒有完成{}，{}：session={}：{}", what, status == null ? "" : "（" + status + "）", next, sid,
                FailureText.describe(failure), failure);
    }

    /** 只留仍在 journal（flushed）的 HOME SID 的簿記。 */
    void retainAll(Set<UUID> sids) {
        rows.keySet().retainAll(sids);
        stepFailures.keySet().retainAll(sids);
    }

    /** {@link #tick} 丟出例外：依 SID 去重記 WARN，下一個 tick 重試。 */
    void stepFailed(UUID sid, RuntimeException failure) {
        var key = FailureText.dedupeKey(failure);
        if (key.equals(stepFailures.put(sid, key))) return;
        LOGGER.warn(LOG_MARKER, "回程塌縮流程的推進丟出例外，下一個 tick 重試：session={}：{}", sid, FailureText.describe(failure), failure);
    }

    /** {@link #tick} 正常回傳：清掉推進例外的去重鍵。 */
    void stepSucceeded(UUID sid) { stepFailures.remove(sid); }

    /** 一個 HOME SID 在本 instance 的簿記（不持久化；只在 {@link #tick} 內建立，SID 離開 journal 時移除）。 */
    private static final class Row {
        /** 上一次通過守門的 server tick（同一個 tick 不推進第二次）。 */
        int lastTick = Integer.MIN_VALUE;
        /** DORMANT 的進入觀察（§7.1 的邊緣觸發）；提交成功時丟棄。 */
        EntryWatch entry;
        /** 提交被拒之後的退避（200→12000 ticks，新 instance 沒有退避）。 */
        final CollapseBackoff backoff = new CollapseBackoff();
        /** 本 instance 的 live 提交被拒過：之後不再 live 重試，等返還到 DORMANT。 */
        boolean liveFailed;
        /** WARN 的去重：寫入種類 → 最近一次的去重鍵。 */
        final Map<String, String> warnings = new HashMap<>();

        EntryWatch entry(boolean armedAtStartup) {
            if (entry == null) entry = new EntryWatch(armedAtStartup);
            return entry;
        }
    }
}
