package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseService.LOG_MARKER;

import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberDetector;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberPowerCoordinator;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.WorldChamberBlockView;
import dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.persistence.FailureText;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Close;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.Selected;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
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
import net.minecraft.server.world.ServerWorld;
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
 *     返還送到 DORMANT。開服當下就在的非 DORMANT 列不提交，等返還到 DORMANT。DORMANT 只在原參與者由 B 艙外進入 B 艙內的邊緣、B 的物理訊號 OK、退避期外時提交
 *     （2.4）；B 還沒載入，或 B 權威是 UNKNOWN、只是有未確認的寫入時，不提交、不消耗這次觸發。提交之後請 SSM 登記 B 來源票的 owner
 *     （{@link SuperpositionSessionManager#adoptHomeSource}，2.6；owner 不換、既有的票原地沿用）。</li>
 * <li>COLLAPSING（T6-3；2.3、2.4、2.8、第 3 節）：返還還沒完成時不動作；已清理之後經 PREPARE 的閘門（第一次以位準評估，之後只看邊緣）進 PREPARE，每個 tick 依序做
 *     B 膜規則、B 權威（技術等待不 READY、不封存）、A 準備票（取票與判 FULL 分在不同 tick；逾時只依 {@code HomeRootTickets} 的 retry，FULL 之後原艙核對 UNKNOWN 走自身退避，
 *     其他原艙失效通知 {@link HomeRootFence#onRootEvent}）；FULL、原艙核對 READY、B 權威 VALID 時在 guard 內提交 PASSAGE_READY，之後 B 門改為 passable 量子膜。
 *     B 物理訊號失效退回 WAITING（釋放 A 準備票、B 門交還一般開門）。</li>
 * <li>PASSAGE_READY（T6-3 只到 READY 之後）：passable 量子膜套上之前每 tick 重試，A 準備票遺失時重取；跨越與 B 停止訊號由 T6-5 起加入。</li>
 * <li>每一筆 journal 寫入都在該 SID 的 session operation guard 內，寫入前核 current＝flushed＝傳入的列（2.7，I-4）。</li>
 * <li>B 門只以 {@link ChamberDoorService#applyTarget} 改，結果交 {@link OriginDoors#applyOutcome}，簿記在本類的 per-SID 狀態（第 3 節 R4：不碰 {@code OriginDoors} 的待套用門）。</li>
 * <li>B 門的攔截（T6-4；第 4 節）：{@link OriginDoors#door} 在舊列找不到所屬 session 時查 exact Entry 相符的 HOME 列，擁有期間由 {@link #owns(HomeSessionRecord)} 提供；
 *     SEALED 的門被照一般方式使用時取消還沒套用的關門（{@link #cancelSealedClose}）。</li>
 * </ul>
 * 封存與 AUTHORITY_UNREADABLE 的重試由 T6-6 起加入（T6-3 的 PREPARE 遇持久錯配只記 WARN、不提交 READY）。只在 server thread 執行；每一則 log 都帶
 * {@link CollapseService#LOG_MARKER}。
 */
public final class HomePassage {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** WARN 的寫入種類（{@link #warn}）與附帶動作（{@link CollapseService#sideEffect}）。 */
    private static final String COMMIT = "提交 MEASURED→COLLAPSING", ADOPT = "登記 B 來源票 owner", READY = "提交 PASSAGE_READY", LEASE_CLOSE = "釋放 A 準備票";
    /** PREPARE 的 B 權威不是 VALID（持久錯配或其他來源的 AUTHORITY_UNREADABLE）的 WARN 去重鍵（值是那次的 {@link EntryStatus}）。 */
    private static final String ENTRY_INVALID = "B 權威不是 VALID";
    /** A 準備票的租期（{@code HomeRootTickets}：取得之後這麼多 tick 內沒有 READY，就由它釋放並排 retry）。 */
    static final int LEASE_TICKS = 200;
    /** 通道的期限（spec §8：expires＝opened＋1200 game ticks）。 */
    static final int PASSAGE_TICKS = 1200;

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

    /**
     * lastTick 守門之後的推進本體：每列開頭的檢查（2.2），再依列狀態分流（2.3）。隔離中暫停（第 3 步：本 SID 擁有的 B 門交還一般開門）；CloseIntent 不是 NONE、
     * 有 StopReason 或有排隊中的原艙根事件時交 HomeClosure（第 6 步：B 門交還、釋放 A 準備票）。
     */
    private void advance(HomeSessionRecord row, int now) {
        var sid = row.sessionUuid();
        var state = rows.get(sid);
        var journal = SessionRecoveryState.get(server);
        var pages = CorridorPageManager.forServer(server);
        if (pages.operationInProgress(sid)) return;
        if (journal.quarantinedSessions().contains(sid)) {
            pause(row, state, now);
            return;
        }
        if (journal.rollForwardPending(sid) || !settled(journal, row)) return;
        var h = row.home();
        if (!(h.closeIntent() instanceof None) || h.stopReason().isPresent() || HomeRootFence.queued(server, sid)) {
            yieldToClosure(row, state, now);
            return;
        }
        if (!(h.selection() instanceof Selected)) return;
        state.paused = false;
        switch (row.state()) {
            case MEASURED -> {
                switch (measuredStep(pages.homeMeasuredReleaseComplete(sid), startupHome.contains(sid), state.liveFailed, state.backoff.ready(now))) {
                    case WAIT -> { }
                    case COMMIT_LIVE -> commit(row, state, journal, pages, now, false);
                    case DORMANT_EDGE -> dormant(row, state, journal, pages, now);
                }
            }
            case COLLAPSING -> collapsing(row, state, journal, pages, now);
            case PASSAGE_READY -> passage(row, state, now);
            case SEALED -> sealed(row, state, now);
            default -> { }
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
     * B 的物理訊號是 NOT_LOADED 時不消耗這次觸發（之後每個 tick 再判斷，H7）；其他物理條件不成立、或在退避期內時照樣消耗，維持邊緣觸發。觸發成立之後核 B 權威
     * （{@link #dormantEntry}）：UNKNOWN 或只是有未確認的寫入（技術等待）時不提交、不消耗；其他一律提交 COLLAPSING（持久錯配與其他來源的 AUTHORITY_UNREADABLE 由 PREPARE 封存）。
     */
    private void dormant(HomeSessionRecord row, Row state, SessionRecoveryState journal, CorridorPageManager pages, int now) {
        var sid = row.sessionUuid();
        var watch = state.entry(startupHome.contains(sid));
        var entered = watch.observe(inside(row)).stream().filter(player -> journal.participantsAvailable(List.of(player))).toList();
        // 技術等待的 WARN 只算連續的等待（T6-2 品質 M-7）：這個 tick 沒有走到技術等待就結束這一段。
        if (entered.isEmpty()) {
            state.wait.end();
            return;
        }
        var signal = entrySignal(row);
        if (signal == SourceSignal.NOT_LOADED) {
            watch.forget(entered);
            state.wait.end();
            return;
        }
        if (signal != SourceSignal.OK) {
            state.wait.end();
            return;
        }
        if (!state.backoff.ready(now)) {
            state.wait.end();
            LOGGER.debug(LOG_MARKER, "回程 DORMANT 續行在退避期內，這次觸發不提交：session={} 下一次可在 tick {} 之後", sid, state.backoff.retryAtTick());
            return;
        }
        var check = entryCheck(row);
        technicalWait(row, state, now, check, "DORMANT");
        switch (dormantEntry(check.status(), check.technicalWait())) {
            case COMMIT -> commit(row, state, journal, pages, now, true);
            case WAIT -> watch.forget(entered);
        }
    }

    /** DORMANT 的進入觸發成立之後，依 B 權威（{@link #entryCheck}）的處置（{@link #dormantEntry}）。 */
    enum DormantEntry { COMMIT, WAIT }

    /**
     * DORMANT 觸發成立之後的 B 權威分流（純函式；T6-3 Step 0 修 T6-2 規格席 I-1，設計稿 2.3 DORMANT 列沒有「權威 VALID」條件）：只有技術等待（UNKNOWN，或重判之後
     * 仍是 AUTHORITY_UNREADABLE 而原因是投影 ledger／catalog 有未確認的寫入）不提交、不消耗這次觸發；VALID、持久錯配（ENTRY_AUTHORITY_INVALID、AUTHORITY_CORRUPT）
     * 與其他來源的 AUTHORITY_UNREADABLE 都照樣提交 COLLAPSING，由 PREPARE 判出封存（MEASURED 不能直接進 SEALED；比照 M5 {@code resumeDormant} 先提交、之後封存）。
     */
    static DormantEntry dormantEntry(EntryStatus status, boolean technicalWait) {
        return status == EntryStatus.UNKNOWN || technicalWait ? DormantEntry.WAIT : DormantEntry.COMMIT;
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
        var next = withHome(row, SessionState.COLLAPSING, new Home(h.selection(), committedAt, h.passageOpenedAtGameTime(), h.passageExpiresAtGameTime(), h.crossed(),
                h.recoveryRequired(), h.stopReason(), h.stoppedAtGameTime(), h.closeIntent(), h.sealedReason()));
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

    // ---- T6-3：COLLAPSING 的準備與 READY（設計稿 2.3、2.4、2.8、第 3 節） ----

    /**
     * COLLAPSING 已清理之後的階段（2.3；只在記憶體）。RETURNING、MEASURED 時是 NONE；PREPARE 涵蓋 A_PRELOAD 與 HOME_CHECK_WAIT（{@link Row#checkWaiting}）。
     * SEALED（T6-4）：本 SID 擁有 B 門時看到列進入 SEALED，之後只處理進入 SEALED 的關門（第 3 節）。
     */
    enum Stage { NONE, WAITING, PREPARE, PASSAGE, SEALED }

    /**
     * COLLAPSING 的一個 tick（設計稿 2.3 RETURNING／WAITING／PREPARE／READY 提交）。
     * <ol>
     * <li>返還還沒完成（有人未返還或租約非空）：不動作（SRM 返還、CPM 清 lease）。</li>
     * <li>WAITING：開服集合內第一次觀察到 B 載入時正規化 B 門（第 3 節）；PREPARE 的閘門（{@link EntryWatch#gate}：原參與者在 B 艙內、B 物理訊號 OK）第一次以位準評估，
     *     之後只看邊緣。不成立時照一般門（交還的一般開門套上之前每 tick 重試）。</li>
     * <li>PREPARE：B 物理訊號不再 OK 就退回 WAITING；提交 PASSAGE_READY 被拒之後的退避期內暫停（B 門交還、不擁有）。否則依序 B 膜規則 → B 權威（2.4）→ A 準備票
     *     （2.8）→ FULL 之後 {@code checkRoot(false)}：READY 而且 B 權威 VALID 時提交 PASSAGE_READY；UNKNOWN 走自身退避、不寫 ROOT stop；DISABLED／INVALID_STRUCTURE／
     *     DESTROYED／IDENTITY_MISMATCH 通知 {@link HomeRootFence#onRootEvent}（T4 :257），之後列帶 StopReason，交 HomeClosure。A 的電位不看（spec §8 :209）。</li>
     * </ol>
     */
    private void collapsing(HomeSessionRecord row, Row state, SessionRecoveryState journal, CorridorPageManager pages, int now) {
        if (!cleaned(row)) return;
        if (state.stage != Stage.WAITING && state.stage != Stage.PREPARE) state.stage = Stage.WAITING;
        if (state.stage == Stage.WAITING) {
            startupDoor(row, state);
            if (!state.entry(false).gate(inside(row), player -> journal.participantsAvailable(List.of(player)), () -> entrySignal(row))) {
                releaseDoor(row, state, now);
                return;
            }
            enterPrepare(row, state);
        }
        if (entrySignal(row) != SourceSignal.OK) {
            leavePrepare(row, state, now);
            return;
        }
        if (!state.backoff.ready(now)) {
            releaseDoor(row, state, now);
            return;
        }
        if (state.readyPaused) {
            state.readyPaused = false;
            LOGGER.info(LOG_MARKER, "回程 PREPARE：提交 PASSAGE_READY 失敗之後的退避期已過，恢復：B 門依套用量子膜的條件判斷，並重試提交：session={} chamber={}", row.sessionUuid(),
                    row.chamberUuid());
        }
        prepareDoor(row, state, now);
        var check = entryCheck(row);
        technicalWait(row, state, now, check, "PREPARE");
        if (check.status() == EntryStatus.VALID) state.warnings.remove(ENTRY_INVALID);
        else if (check.status() != EntryStatus.UNKNOWN && !check.technicalWait()) entryInvalid(row, state, check.status());
        if (!leaseFull(row, state, now)) return;
        var root = HomeEndpointAuthority.checkRoot(server, row.rootAnchor(), false);
        switch (root) {
            case READY -> {
                if (check.status() == EntryStatus.VALID) commitReady(row, state, journal, pages, now);
            }
            case UNKNOWN, LOW -> rootUnknown(row, state, now, root);
            case DISABLED, INVALID_STRUCTURE, DESTROYED, IDENTITY_MISMATCH -> rootEvent(row, state, root);
        }
    }

    /** 全員已返還、租約已清（2.3；與 {@code HomeRootTickets} 授權 PREPARE 的條件相同）。 */
    private static boolean cleaned(HomeSessionRecord row) {
        return row.spaceLeases().isEmpty() && row.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned);
    }

    /** 進入 PREPARE（閘門剛成立）：開始這一段準備的簿記，B 門由 PREPARE 擁有。 */
    private void enterPrepare(HomeSessionRecord row, Row state) {
        state.stage = Stage.PREPARE;
        state.checkWaiting = false;
        state.releasing = false;
        state.sealedLogged = state.openLogged = state.rootEventLogged = false;
        state.wait.end();
        LOGGER.info(LOG_MARKER, "回程 PREPARE（閘門成立：原參與者在 B 艙內，B 已載入、結構合法、已供電）：預載 A、準備通道：session={} chamber={}", row.sessionUuid(), row.chamberUuid());
    }

    /**
     * 離開 PREPARE（B 物理訊號不再 OK；v1.6 B :446–447）：退回 WAITING，釋放 A 準備票，B 門交還一般開門（套上之前每 tick 重試，之後照一般門）。以目前在艙內的原參與者
     * 重新記下快照：PREPARE 期間進艙的人不算之後的邊緣（比照 M5 {@code leavePrepare}）。
     */
    private void leavePrepare(HomeSessionRecord row, Row state, int now) {
        state.stage = Stage.WAITING;
        state.checkWaiting = false;
        // T6-4（T6-3 品質 M-1／規格 M-2）：readyPaused 跨過 leavePrepare 保留（比照 M5 readyRetryPending）：READY 被拒之後的退避期內離開又回到 PREPARE，仍不擁有門。
        state.wait.end();
        state.entry(false).prime(inside(row));
        closeLease(row, state);
        state.door = null;
        state.releasing = true;
        releaseDoor(row, state, now);
        LOGGER.info(LOG_MARKER, "回程 PREPARE 的閘門不再成立（B 斷電、結構失效或未載入），退回 WAITING：A 準備票已釋放、B 門改為一般開門，之後依原參與者由 B 艙外進入的邊緣續做："
                + "session={} chamber={}", row.sessionUuid(), row.chamberUuid());
    }

    /**
     * A 準備票的簿記（設計稿 2.8；只用 public 的 {@code acquire}、{@code full}、{@code close}，不新增 {@code HomeRootTickets} 的方法）。回 true 表示票活著、不是這個 tick
     * 取的、而且 FULL。
     * <ul>
     * <li>沒有票：自身退避允許時取票；取到的那個 tick 不判 FULL（R2-I1）。取不到（{@code HomeRootTickets} 的 retry、額度或停服）時進 HOME_CHECK_WAIT，下一個 tick 再試。</li>
     * <li>有票、不是 FULL：COLLAPSING 而且取得之後已滿租期是逾時（{@code HomeRootTickets} 已釋放並排 retry；只依它的 retry，自身退避不動），丟掉引用、進 HOME_CHECK_WAIT。
     *     其他情況（還沒 FULL，或已被 {@code /reload}、不再授權而關閉）以 {@code acquire} 探測：票還在時一開始就回 empty、不改任何狀態；取到新票表示舊票已被關閉，換成新票。</li>
     * </ul>
     */
    private boolean leaseFull(HomeSessionRecord row, Row state, int now) {
        var sid = row.sessionUuid();
        if (state.lease == null) {
            if (!state.checkWait.ready(now)) return false;
            var acquired = HomeRootTickets.acquire(server, sid, row.rootAnchor(), HomeRootTickets.Purpose.HOME_PREPARE_PASSAGE);
            if (acquired.isEmpty()) {
                enterCheckWait(row, "取不到 A 準備票（原艙票 owner 的 retry、額度或停服中）");
                return false;
            }
            acquired(row, state, acquired.get(), now, "預載 A");
            return false;
        }
        if (state.acquiredAt == now) return false;
        if (state.lease.full()) return true;
        if (row.state() == SessionState.COLLAPSING && now - state.acquiredAt >= LEASE_TICKS) {
            state.lease = null;
            enterCheckWait(row, "A 準備票租期 " + LEASE_TICKS + " tick 內沒有 FULL，已由原艙票 owner 釋放並排 retry");
            return false;
        }
        var probe = HomeRootTickets.acquire(server, sid, row.rootAnchor(), HomeRootTickets.Purpose.HOME_PREPARE_PASSAGE);
        if (probe.isPresent()) acquired(row, state, probe.get(), now, "先前的票已被關閉（/reload 或不再授權），重取");
        return false;
    }

    private void acquired(HomeSessionRecord row, Row state, HomeRootTickets.Lease lease, int now, String why) {
        state.lease = lease;
        state.acquiredAt = now;
        state.checkWaiting = false;
        LOGGER.info(LOG_MARKER, "回程取得 A 準備票（{}；HOME_PREPARE_PASSAGE，租期 {} tick）：session={} chamber={}", why, LEASE_TICKS, row.sessionUuid(), row.chamberUuid());
    }

    /** 釋放 A 準備票（{@code Lease.close()}，不清 {@code HomeRootTickets} 的 retry）；釋放丟出時記 WARN，票由原艙票 owner 下一個 tick 續清。 */
    private void closeLease(HomeSessionRecord row, Row state) {
        var lease = state.lease;
        state.lease = null;
        if (lease == null) return;
        try {
            lease.close();
            state.warnings.remove(LEASE_CLOSE);
        } catch (RuntimeException failure) {
            warn(row.sessionUuid(), state, LEASE_CLOSE, failure, null, "原艙票 owner 下一個 tick 續清");
        }
    }

    /** FULL 之後 {@code checkRoot(false)} 是 UNKNOWN（2.8）：釋放 A 準備票、自身退避（200→400→…→12000）、進 HOME_CHECK_WAIT；不寫 ROOT stop。 */
    private void rootUnknown(HomeSessionRecord row, Row state, int now, RootStatus status) {
        closeLease(row, state);
        state.checkWait.failed(now);
        enterCheckWait(row, "A 準備票 FULL 之後原艙核對是 " + status + "（不寫 ROOT stop），" + state.checkWait.delayTicks() + " tick 後重取");
    }

    /** FULL 之後原艙核對到結構失效、停用、拆除或身分不符：通知原艙停用防線（T4 :257；它在 guard 內 checked latch，或排隊之後再 latch）。之後列帶 StopReason，交 HomeClosure。 */
    private void rootEvent(HomeSessionRecord row, Row state, RootStatus status) {
        boolean latched = HomeRootFence.onRootEvent(server, row.rootAnchor(), status, server.getOverworld().getTime());
        if (state.rootEventLogged) return;
        state.rootEventLogged = true;
        LOGGER.info(LOG_MARKER, "回程 PREPARE 觀察到原艙 {}，已通知原艙停用防線（{}；之後由回程終局 owner 以原艙停止收尾）：session={} chamber={}", status,
                latched ? "已 checked latch" : "排隊中", row.sessionUuid(), row.chamberUuid());
    }

    /**
     * 進入 HOME_CHECK_WAIT（設計稿 2.3、2.8；T6-7 的 cut 點）：PREPARE 中、A 準備票逾時、取不到或 FULL 之後原艙核對 UNKNOWN；通道期間 A 準備票遺失而取不到也走這裡。仍擁有 B 門、
     * 膜規則照常；之後依自身退避與 {@code HomeRootTickets} 的 retry 重取。回傳這一次是否真的轉入（T6-3 品質 M-6：已在 HOME_CHECK_WAIT、或這個 SID 沒有簿記時回 false、不重記），
     * 讓 T6-7 的 cut 點只在第一次進入時觸發；log 字句依階段標示 PREPARE 或 PASSAGE。
     */
    boolean enterCheckWait(HomeSessionRecord row, String why) {
        var state = rows.get(row.sessionUuid());
        if (state == null || state.checkWaiting) return false;
        state.checkWaiting = true;
        var phase = state.stage == Stage.PASSAGE ? "PASSAGE" : "PREPARE";
        LOGGER.info(LOG_MARKER, "回程 {} 進入 HOME_CHECK_WAIT（{}）：B 門維持 {} 的規則，之後重取 A 準備票：session={} chamber={}", phase, why, phase, row.sessionUuid(),
                row.chamberUuid());
        return true;
    }

    /**
     * 提交 PASSAGE_READY（restore 類，設計稿 2.3 READY 提交、2.7）：只改狀態、opened 與 expires（＝opened＋{@value #PASSAGE_TICKS}，{@code Math.addExact}）；opened 以提交時間為
     * 下限（世界時間被調回時，{@code HomeSessionRecord} 要求 opened ≥ committedAt）。前置核對與寫入都在這個 SID 的 session operation guard 內。成功：B 門改為 passable 量子膜
     * （立即嘗試，套上之前每 tick 重試）、自身退避重設。被拒：WARN、退避；退避期內 PREPARE 暫停（READY_PAUSED：B 門交還一般開門、不擁有）。
     */
    private void commitReady(HomeSessionRecord row, Row state, SessionRecoveryState journal, CorridorPageManager pages, int now) {
        var sid = row.sessionUuid();
        var h = row.home();
        long opened = Math.max(server.getOverworld().getTime(), h.committedAtGameTime());
        long expires = Math.addExact(opened, PASSAGE_TICKS);
        var next = withHome(row, SessionState.PASSAGE_READY, new Home(h.selection(), h.committedAtGameTime(), opened, expires, h.crossed(), h.recoveryRequired(),
                h.stopReason(), h.stoppedAtGameTime(), h.closeIntent(), h.sealedReason()));
        var result = pages.exclusiveOperation(sid, () -> settled(journal, row) ? journal.commitHomeRestore(server, row, next) : null);
        if (result == null) return;
        if (!result.committed()) {
            warn(sid, state, READY, result.failure().orElseThrow(), result.status().name(), "退避期內 PREPARE 暫停（B 門改為一般開門），期滿重試");
            state.backoff.failed(now);
            state.readyPaused = true;
            state.door = null;
            state.releasing = true;
            releaseDoor(row, state, now);
            return;
        }
        state.warnings.remove(READY);
        state.backoff.reset();
        state.checkWait.reset();
        state.wait.end();
        state.stage = Stage.PASSAGE;
        state.checkWaiting = false;
        state.door = null;
        state.passable = false;
        LOGGER.info(LOG_MARKER, "回程通道已開啟（COLLAPSING→PASSAGE_READY，opened={} expires={}）：session={} chamber={}", opened, expires, sid, row.chamberUuid());
        passable(next, state, now);
    }

    /**
     * PASSAGE_READY 的一個 tick（2.3 PASSAGE 列；T6-3 只到 READY 之後）：開服集合內的 READY 不推進（HomeClosure 以 RESTART_CLOSED 收尾），到期交 HomeClosure。期間 passable
     * 量子膜套上之前每 tick 重試；A 準備票遺失或還沒 FULL 時照 2.8 探測重取（READY 而且 FULL 時由 {@code HomeRootTickets} 延到 expires）。跨越、B 停止訊號與跨越的技術等待由
     * T6-5 起加入。
     */
    private void passage(HomeSessionRecord row, Row state, int now) {
        if (startupReady.contains(row.sessionUuid()) || server.getOverworld().getTime() >= row.home().passageExpiresAtGameTime()) return;
        if (state.stage != Stage.PASSAGE) {
            state.stage = Stage.PASSAGE;
            state.passable = false;
        }
        if (!state.passable) passable(row, state, now);
        leaseFull(row, state, now);
    }

    /** passable 量子膜（READY 提交成功之後；spec §8 :211）：套上時記 INFO，還沒套上時下一個 tick 再試。 */
    private void passable(HomeSessionRecord row, Row state, int now) {
        var world = HomeClosure.exactEntry(server, row.entryEndpoint());
        if (world == null) return;
        var frame = frame(row);
        if (applyDoor(row, state, world, frame, ChamberDoorService.DoorState.passable(frame.outwardFacing()), OriginDoors.DoorGoal.PASSABLE, now) == null) return;
        state.passable = true;
        LOGGER.info(LOG_MARKER, "回程通道：B 門已改為 passable 量子膜：session={} chamber={}", row.sessionUuid(), row.chamberUuid());
    }

    // ---- T6-3：B 門（設計稿第 3 節 R4：簿記在本類，不碰 OriginDoors.doors） ----

    /**
     * PREPARE 擁有 B 門的每個 tick（v1.6 B :460、spec §8 :210）：門口（25 格門）有 entity、門口的 entity storage 還沒載入，或 B 艙內有非參與者（不含旁觀者）時一般開門，
     * 否則 sealed 量子膜。判斷重用 {@link OriginDoors} 的 helper；改了門時每一段 PREPARE 兩種結果各只記一次 INFO。
     */
    private void prepareDoor(HomeSessionRecord row, Row state, int now) {
        state.releasing = false;
        var world = HomeClosure.exactEntry(server, row.entryEndpoint());
        if (world == null) return;
        var frame = frame(row);
        boolean doorwayClear = OriginDoors.doorwayEntitiesLoaded(world, frame) && !OriginDoors.doorwayOccupied(world, frame);
        boolean outsider = outsiderInside(row, world, frame);
        var target = OriginDoors.membraneTarget(frame.outwardFacing(), doorwayClear, outsider);
        if (applyDoor(row, state, world, frame, target, OriginDoors.DoorGoal.PREPARE_MEMBRANE, now) != ChamberDoorService.ApplyResult.Outcome.APPLIED) return;
        boolean sealed = target.membrane().sealed();
        if (sealed ? state.sealedLogged : state.openLogged) return;
        if (sealed) state.sealedLogged = true; else state.openLogged = true;
        LOGGER.info(LOG_MARKER, "回程 PREPARE：B 門{}（這一段 PREPARE 只記一次）：session={} chamber={}", sealed ? "套用 sealed 量子膜（有碰撞，不能穿過）"
                : outsider ? "維持一般開門（B 艙內有非參與者玩家）" : "維持一般開門（門口有 entity，或門口的 entity storage 尚未載入）", row.sessionUuid(), row.chamberUuid());
    }

    /** B 艙內有非參與者的玩家（不含旁觀者）：在 B world、bbox 與 interior 相交（判斷同 {@code OriginDoors.outsiderInside}；那個是 private、吃 legacy 列）。 */
    private static boolean outsiderInside(HomeSessionRecord row, ServerWorld world, ChamberFrame frame) {
        var interior = ChamberGeometry.interiorBox(frame);
        for (var player : world.getPlayers()) {
            if (player.isRemoved() || player.isSpectator() || row.participants().stream().anyMatch(person -> person.playerUuid().equals(player.getUuid()))) continue;
            if (player.getBoundingBox().intersects(interior)) return true;
        }
        return false;
    }

    /**
     * 交還的一般開門（PREPARE 暫停、閘門失效、隔離、開服之後的正規化；{@link Row#releasing}）：B 已載入時套用 OPEN，套上之前每 tick 重試；套上之後照一般門，不再改門。
     */
    private void releaseDoor(HomeSessionRecord row, Row state, int now) {
        if (!state.releasing) return;
        var world = HomeClosure.exactEntry(server, row.entryEndpoint());
        var frame = frame(row);
        if (world == null || !CollapseService.neighborhoodLoaded(world, frame)) return;
        if (applyDoor(row, state, world, frame, ChamberDoorService.DoorState.OPEN, OriginDoors.DoorGoal.OPEN_ON_LEAVE, now) != null) state.releasing = false;
    }

    /**
     * 開服之後第一次觀察到 B 載入（第 3 節）：開服集合內、已清理而本 SID 不擁有（WAITING）的 COLLAPSING，B 門帶著量子膜時交還一般開門（一次）。SEALED 的關門由 T6-6 起加入。
     */
    private void startupDoor(HomeSessionRecord row, Row state) {
        if (state.startupDoorChecked || !startupHome.contains(row.sessionUuid())) return;
        var world = HomeClosure.exactEntry(server, row.entryEndpoint());
        var frame = frame(row);
        if (world == null || !CollapseService.neighborhoodLoaded(world, frame)) return;
        state.startupDoorChecked = true;
        if (!ChamberPowerCoordinator.doorHasMembrane(world, frame)) return;
        state.releasing = true;
        LOGGER.info(LOG_MARKER, "開服之後第一次觀察到 B 載入：回程還沒進 PREPARE，B 門的量子膜改為一般開門：session={} chamber={}", row.sessionUuid(), row.chamberUuid());
    }

    /**
     * 套用 B 門（{@link ChamberDoorService#applyTarget}）：簿記在 {@link Row#door}（只當簿記用的 {@link OriginDoors.PendingDoor}），結果交 {@link OriginDoors#applyOutcome}／
     * {@link OriginDoors#applyFailure}（依原因去重 WARN、必要時退避；T6-4 起字句標示是回程的 B 門，{@link OriginDoors.PendingDoor#entry}）。套上（APPLIED 或 UNCHANGED）時回傳結果，
     * 還沒套上時回 null。
     */
    private ChamberDoorService.ApplyResult.Outcome applyDoor(HomeSessionRecord row, Row state, ServerWorld world, ChamberFrame frame, ChamberDoorService.DoorState target,
            OriginDoors.DoorGoal goal, int now) {
        if (state.door == null || state.door.goal != goal)
            state.door = OriginDoors.PendingDoor.entry(row.chamberUuid(), row.sessionUuid(), world.getRegistryKey(), frame, now, goal);
        var door = state.door;
        if (!door.backoff.ready(now)) return null;
        ChamberDoorService.ApplyResult result;
        try {
            result = new ChamberDoorService().applyTarget(world, frame, target);
        } catch (RuntimeException failure) {
            OriginDoors.applyFailure(door, failure, now);
            return null;
        }
        if (!OriginDoors.applyOutcome(door, result.outcome(), now)) return null;
        state.door = null;
        return result.outcome();
    }

    /**
     * 本 SID 的記憶體狀態擁有 B 門（2.3 擁有期間：PREPARE 而且不在暫停，或 PASSAGE）。暫停：隔離中交還過門（{@link Row#paused}），或提交 PASSAGE_READY 被拒之後的退避期內
     * （{@link #readyPaused}；T6-3 品質 M-1：比照 M5 依時間判斷，不是旗標）。
     */
    private static boolean owns(Row state, int now) {
        return !state.paused && (state.stage == Stage.PREPARE && !readyPaused(state, now) || state.stage == Stage.PASSAGE);
    }

    /** READY_PAUSED（2.3 READY 提交被拒）：被拒過、還沒恢復，而且仍在退避期內（比照 M5 {@code readyPaused(now)}；{@link Row#readyPaused} 跨過 {@link #leavePrepare} 保留）。 */
    private static boolean readyPaused(Row state, int now) {
        return state.readyPaused && !state.backoff.ready(now);
    }

    /**
     * T6-4：回程 B 門攔截的擁有期間（v1.6 B :450–454；設計稿 2.3 末段、第 4 節）。{@code row} 是 {@link OriginDoors#door} 依 exact Entry 查到的 flushed HOME 列。只讀本類的記憶體
     * 與 journal，不寫入、不持 guard；這個 SID 沒有 per-SID 狀態（HomePassage 沒有推進過它）時是 false。
     * <ul>
     * <li>列本身：已選定、CloseIntent＝NONE、沒有 StopReason、沒有隔離；COLLAPSING 已清理，或 PASSAGE_READY、不在開服集合、世界時間 &lt; expires。</li>
     * <li>記憶體：COLLAPSING 時是 PREPARE（含 A 預載、HOME_CHECK_WAIT、B 的 PREPARE 膜），PASSAGE_READY 時是 PASSAGE；都不在暫停（隔離、READY 被拒之後的退避）。
     *     WAITING（B 斷電等待）、RETURNING、DORMANT、SEALED 都在期間外。</li>
     * </ul>
     */
    boolean owns(HomeSessionRecord row) {
        var sid = row.sessionUuid();
        var state = rows.get(sid);
        if (state == null) return false;
        var h = row.home();
        if (!(h.selection() instanceof Selected) || !(h.closeIntent() instanceof None) || h.stopReason().isPresent()
                || SessionRecoveryState.get(server).quarantinedSessions().contains(sid)) return false;
        int now = server.getTicks();
        return switch (row.state()) {
            case COLLAPSING -> cleaned(row) && state.stage == Stage.PREPARE && owns(state, now);
            case PASSAGE_READY -> state.stage == Stage.PASSAGE && owns(state, now) && !startupReady.contains(sid)
                    && server.getOverworld().getTime() < h.passageExpiresAtGameTime();
            default -> false;
        };
    }

    /**
     * T6-4（第 3 節、7.1 末；照 M5 {@code OriginDoors.cancelSealedClose}）：SEALED 的 B 門被玩家照一般方式使用（攔截 PASS）時，取消本 SID 還沒套用的進入 SEALED 的關門，
     * 之後的門由玩家照一般方式開關，不會被關回去。門還帶著量子膜時不取消：之後的門切換若被拒，門仍是量子膜，排著的關門照樣把它清掉。在門切換之前呼叫，不改門、不寫 journal。
     */
    void cancelSealedClose(HomeSessionRecord row, ServerWorld world, ChamberFrame frame, net.minecraft.entity.player.PlayerEntity player) {
        var state = rows.get(row.sessionUuid());
        if (state == null || !state.sealing) return;
        if (ChamberPowerCoordinator.doorHasMembrane(world, frame)) {
            LOGGER.debug(LOG_MARKER, "SEALED 的 B 門被玩家使用，但門還帶著量子膜：保留還沒套用的關門，門切換被拒時由它清掉量子膜：session={} chamber={} 玩家={}", row.sessionUuid(),
                    row.chamberUuid(), player.getUuid());
            return;
        }
        state.sealing = false;
        state.door = null;
        LOGGER.info(LOG_MARKER, "SEALED 的 B 門被玩家照一般方式使用：取消還沒套用的關門，玩家開關的門不會被關回去：session={} chamber={} 玩家={}", row.sessionUuid(), row.chamberUuid(),
                player.getUuid());
    }

    /**
     * T6-4（第 3 節「HomePassage 自己封存（任何原因）」、7.1）：列已是 SEALED。上一次推進時本 SID 擁有 B 門（PREPARE 或 PASSAGE）的，進入 SEALED：釋放 A 準備票，B 門改為
     * 關門（門口有 entity 時一般開門，{@code OriginDoors.sealedDoor}），套上之前每 tick 重試；玩家照一般方式用門就取消（{@link #cancelSealedClose}）。封存的寫入本身由 T6-6 起加入，
     * 這裡只處理已 checked 的 SEALED 列的門。其他（開服當下就是 SEALED、本 instance 沒擁有過門）不改門。
     */
    private void sealed(HomeSessionRecord row, Row state, int now) {
        if (state.stage == Stage.PREPARE || state.stage == Stage.PASSAGE) {
            closeLease(row, state);
            state.stage = Stage.SEALED;
            state.sealing = true;
            state.door = null;
            state.releasing = false;
            state.passable = false;
            state.checkWaiting = false;
            state.readyPaused = false;
            state.wait.end();
            LOGGER.info(LOG_MARKER, "回程進入 SEALED（{}）：A 準備票已釋放，B 門改為關門（門口有 entity 時一般開門），套上之前每 tick 重試；玩家照一般方式用門即取消：session={} chamber={}",
                    row.home().sealedReason().map(Enum::name).orElse("?"), row.sessionUuid(), row.chamberUuid());
        }
        if (!state.sealing) return;
        var world = HomeClosure.exactEntry(server, row.entryEndpoint());
        if (world == null) return;
        var frame = frame(row);
        if (!OriginDoors.doorwayEntitiesLoaded(world, frame)) return;
        var target = OriginDoors.sealedDoor(OriginDoors.doorwayOccupied(world, frame));
        if (applyDoor(row, state, world, frame, target, OriginDoors.DoorGoal.CLOSE_ON_SEALED, now) == null) return;
        state.sealing = false;
        LOGGER.info(LOG_MARKER, "回程 SEALED：B 門已套用進入 SEALED 的目標（{}）：session={} chamber={}", target.open() ? "門口有 entity，一般開門" : "關門", row.sessionUuid(),
                row.chamberUuid());
    }

    /** T6-4：回程 B 門的攔截在處置途中丟出例外（{@link OriginDoors#door} 的 HOME 分支拒絕、不改門）：依（SID、處置、原因）去重記 WARN；這個 SID 沒有簿記時照記。 */
    void doorUseFailed(UUID sid, String what, RuntimeException failure) {
        var state = rows.get(sid);
        if (state != null && !CollapseService.firstWarning(state.warnings, what, failure)) return;
        LOGGER.warn(LOG_MARKER, "{}丟出例外，這次拒絕、不改門（之後的開關門重新判斷）：session={}：{}", what, sid, FailureText.describe(failure), failure);
    }

    /** T6-4：同一個處置沒有例外地完成時，只清這個處置的去重鍵（比照 {@code OriginDoors.doorUseKey}）。 */
    void doorUseSucceeded(UUID sid, String what) {
        var state = rows.get(sid);
        if (state != null) state.warnings.remove(what);
    }

    /** 隔離中（2.2 第 3 步）：PREPARE／PASSAGE 暫停，本 SID 擁有的 B 門交還一般開門一次（套上之前每 tick 重試）；隔離解除之後依原進度續做（passable 重新套用）。 */
    private void pause(HomeSessionRecord row, Row state, int now) {
        if (owns(state, now)) {
            state.paused = true;
            state.passable = false;
            state.door = null;
            state.releasing = true;
            LOGGER.info(LOG_MARKER, "session 隔離中（H3 的收斂），回程{}暫停：B 門改為一般開門，隔離解除之後依原進度續做：session={} chamber={}", state.stage,
                    row.sessionUuid(), row.chamberUuid());
        }
        releaseDoor(row, state, now);
    }

    /**
     * CloseIntent 不是 NONE、有 StopReason，或有排隊中的原艙根事件（2.2 第 6 步；spec §9.2 :270 的優先序）：交 HomeClosure。釋放 A 準備票；本 SID 擁有 B 門、而且還沒有凍結的
     * CLOSE 時交還一般開門（只試一次、不留待套用的門：之後的門歸 HomeClosure 的結案目標）。
     */
    private void yieldToClosure(HomeSessionRecord row, Row state, int now) {
        closeLease(row, state);
        if (owns(state, now) && !(row.home().closeIntent() instanceof Close)) {
            var world = HomeClosure.exactEntry(server, row.entryEndpoint());
            if (world != null) applyDoor(row, state, world, frame(row), ChamberDoorService.DoorState.OPEN, OriginDoors.DoorGoal.OPEN_ON_LEAVE, now);
        }
        if (state.stage != Stage.NONE)
            LOGGER.info(LOG_MARKER, "回程{}交回程終局 owner（CloseIntent、StopReason 或排隊中的原艙根事件）：A 準備票已釋放：session={} chamber={}", state.stage, row.sessionUuid(),
                    row.chamberUuid());
        state.stage = Stage.NONE;
        state.door = null;
        state.releasing = false;
        state.passable = false;
        state.checkWaiting = false;
        state.readyPaused = false;
        state.sealing = false;
        state.wait.end();
    }

    // ---- T6-3：B 權威的等待（設計稿 2.4） ----

    /** 技術等待（{@code check.technicalWait()}）：同一段連續等待超過 {@link CollapseService#WAIT_WARN_TICKS} ticks 記一次 WARN；不是技術等待時結束這一段。 */
    private void technicalWait(HomeSessionRecord row, Row state, int now, EntryCheck check, String phase) {
        if (!check.technicalWait()) {
            state.wait.end();
            return;
        }
        if (!state.wait.waiting(now)) return;
        LOGGER.warn(LOG_MARKER, "回程等待權威確認超過 {} ticks（投影 ledger 或 catalog 有尚未確認的寫入；不封存、不跨越，繼續等待）：session={} chamber={} 階段={} 自 tick {}",
                CollapseService.WAIT_WARN_TICKS, row.sessionUuid(), row.chamberUuid(), phase, state.wait.since());
    }

    /** PREPARE 的 B 權威是持久錯配或其他來源的 AUTHORITY_UNREADABLE：不提交 PASSAGE_READY（封存由 T6-6 起加入），同一原因只記一次 WARN。 */
    private void entryInvalid(HomeSessionRecord row, Row state, EntryStatus status) {
        if (status.name().equals(state.warnings.put(ENTRY_INVALID, status.name()))) return;
        LOGGER.warn(LOG_MARKER, "回程準備時 B 權威不是 VALID（{}），不提交 PASSAGE_READY、維持等待：session={} chamber={}", status, row.sessionUuid(), row.chamberUuid());
    }

    /**
     * 長時間技術等待的 WARN 判斷（設計稿 2.4 R2-M7；T6-2 品質 M-7 併入 DORMANT 觸發）：同一段連續的技術等待從第一次進入起超過 {@link CollapseService#WAIT_WARN_TICKS} ticks
     * 時回一次 true（比照 M5 {@code waitWarning}）；{@link #end} 之後下一段等待重新計時、再回一次。只記狀態、不讀時鐘。
     */
    static final class TechnicalWait {
        private long since = -1;
        private boolean warned;

        /** 這個 tick 仍在技術等待：回傳這一次是否要記 WARN（同一段等待只回一次 true）。 */
        boolean waiting(long now) {
            if (since < 0) since = now;
            if (!CollapseService.waitWarning(since, now, warned)) return false;
            warned = true;
            return true;
        }

        /** 等待結束（重判 VALID、離開這個階段、這個 tick 沒有走到技術等待）：下一段等待重新計時。 */
        void end() {
            since = -1;
            warned = false;
        }

        long since() { return since; }
    }

    /** 同一筆列只換狀態與 Home（其他欄位沿用；T6-2 品質 M-4）。 */
    private static HomeSessionRecord withHome(HomeSessionRecord row, SessionState state, Home home) {
        return new HomeSessionRecord(row.sessionUuid(), row.chamberUuid(), row.rootAnchor(), row.entryEndpoint(), row.participants(), row.spaceLeases(), state, home);
    }

    /** B 的艙體 frame（Entry 的 Controller 位置與朝向）。 */
    private static ChamberFrame frame(HomeSessionRecord row) {
        return new ChamberFrame(row.entryEndpoint().controllerPos(), row.entryEndpoint().facing());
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
        /** DORMANT 的進入觀察（§7.1 的邊緣觸發）；提交成功時丟棄，之後同一個欄位當 PREPARE 的閘門（第一次以位準評估，之後只看邊緣）。 */
        EntryWatch entry;
        /** 提交被拒之後的退避（200→12000 ticks，新 instance 沒有退避）。 */
        final CollapseBackoff backoff = new CollapseBackoff();
        /** 本 instance 的 live 提交被拒過：之後不再 live 重試，等返還到 DORMANT。 */
        boolean liveFailed;
        /** WARN 的去重：寫入種類 → 最近一次的去重鍵。 */
        final Map<String, String> warnings = new HashMap<>();
        /** T6-3：COLLAPSING 已清理之後的階段（{@link Stage}）。 */
        Stage stage = Stage.NONE;
        /** PREPARE 中、A 準備票逾時、取不到或 UNKNOWN 之後（HOME_CHECK_WAIT）；取得新票時清除。 */
        boolean checkWaiting;
        /** A 準備票（2.8）與取得當下的 server tick（等於 {@code HomeRootTickets} 的租期起點）。 */
        HomeRootTickets.Lease lease;
        int acquiredAt;
        /** FULL 之後原艙核對 UNKNOWN 的自身退避（200→12000；{@code HomeRootTickets} 的 retry 另計）。 */
        final CollapseBackoff checkWait = new CollapseBackoff();
        /**
         * 提交 PASSAGE_READY 被拒過、還沒恢復（T6-4 起跨過 {@link HomePassage#leavePrepare} 保留，比照 M5 {@code readyRetryPending}）。READY_PAUSED（B 門交還、不擁有）是它加上
         * 退避期內（{@link HomePassage#readyPaused(Row, int)}）；退避期滿、PREPARE 恢復時記一則 INFO 並清除。
         */
        boolean readyPaused;
        /** T6-4：進入 SEALED 的 B 門關門還沒套上（{@link HomePassage#sealed}）；玩家照一般方式用門時取消（{@link HomePassage#cancelSealedClose}）。 */
        boolean sealing;
        /** 隔離中的暫停：B 門已交還一次（之後照一般門，不再改門）。 */
        boolean paused;
        /** B 門的簿記（只當簿記用的 {@link OriginDoors.PendingDoor}；第 3 節）。 */
        OriginDoors.PendingDoor door;
        /** 交還的一般開門還沒套上（{@link #releaseDoor}）。 */
        boolean releasing;
        /** PASSAGE_READY 的 passable 量子膜已套上。 */
        boolean passable;
        /** 開服之後第一次觀察到 B 載入時的門正規化已做過（第 3 節）。 */
        boolean startupDoorChecked;
        /** 這一段 PREPARE 的 B 門 INFO（sealed／一般開門）、原艙失效通知的 INFO 各只記一次。 */
        boolean sealedLogged, openLogged, rootEventLogged;
        /** 長時間技術等待的 WARN（2.4 R2-M7）。 */
        final TechnicalWait wait = new TechnicalWait();

        EntryWatch entry(boolean armedAtStartup) {
            if (entry == null) entry = new EntryWatch(armedAtStartup);
            return entry;
        }
    }
}
