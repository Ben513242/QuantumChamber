package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseService.LOG_MARKER;

import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberDetector;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberPowerCoordinator;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.M7HomeFeedback;
import dev.quantumchamber.chamber.TripSounds;
import dev.quantumchamber.chamber.WorldChamberBlockView;
import dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.mixin.PlayerManagerSaveInvoker;
import dev.quantumchamber.persistence.ChunkSaveCheckpoint;
import dev.quantumchamber.persistence.FailureText;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Close;
import dev.quantumchamber.persistence.HomeSessionRecord.Destination;
import dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.Seal;
import dev.quantumchamber.persistence.HomeSessionRecord.SealCause;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.CanonicalHomeTarget;
import dev.quantumchamber.universe.DynamicDimensionBackend;
import dev.quantumchamber.universe.HomeTransferResult;
import dev.quantumchamber.universe.MaterializeResult;
import dev.quantumchamber.universe.UniverseLifecycleService;
import dev.quantumchamber.universe.UniverseTransferResult;
import dev.quantumchamber.universe.UniverseTransferService;
import dev.quantumchamber.universe.UniverseWorldDescriptor;
import dev.quantumchamber.universe.UnloadResult;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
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
 *     B 膜規則、B 權威（技術等待不 READY、不封存；持久錯配與其他來源的 AUTHORITY_UNREADABLE 封存）、A 準備票（取票與判 FULL 分在不同 tick；逾時只依 {@code HomeRootTickets} 的 retry，FULL 之後原艙核對 UNKNOWN 走自身退避，
 *     其他原艙失效通知 {@link HomeRootFence#onRootEvent}）；FULL、原艙核對 READY、B 權威 VALID 時在 guard 內提交 PASSAGE_READY，之後 B 門改為 passable 量子膜。
 *     B 物理訊號失效退回 WAITING（釋放 A 準備票、B 門交還一般開門）。</li>
 * <li>PASSAGE_READY（T6-5；設計稿 2.3 PASSAGE 列、6.2）：開服當下就是 READY 的不推進、到期交 HomeClosure；passable 量子膜套上之前每 tick 重試，A 準備票遺失時重取。
 *     全員已跨越時交 HomeClosure 的 ALL_CROSSED（B 的停止訊號不搶先）；B 的物理訊號 LOW／INVALID 時呼叫 {@link HomeClosure#onEntryStopped}（T4 :261）；B 權威是技術等待時本 tick
 *     不跨越。跨越沿 M5 的判定（{@link PassageService#crosses}，B 的
 *     frame），每一位要跨的人當場重驗 A（{@code checkRoot(false)}＝READY、A 準備票 FULL；不查 A 電位、不用快取），冪等設定 A 的 latch（v1.6 A 事件 3），再以
 *     {@link UniverseTransferService#moveToHome} 傳送：MOVED 在 guard 內 roll-forward 加入 Crossed，確認之後才存 playerdata；FAILED_ROLLED_BACK／REJECTED_BEFORE_MOVE 留 B、
 *     可在原期限內重試；FAILED_RECOVERY_REQUIRED 進 SEALED(TRANSFER_RECOVERY_REQUIRED)（每 instance 一則管理員 ERROR，不自動重送、不拉回；寫入被拒時通道在記憶體內關閉、
 *     B 門一般開門、不擁有，依退避只重試這筆）。</li>
 * <li>每一筆 journal 寫入都在該 SID 的 session operation guard 內，寫入前核 current＝flushed＝傳入的列（2.7，I-4）。</li>
 * <li>B 門只以 {@link ChamberDoorService#applyTarget} 改，結果交 {@link OriginDoors#applyOutcome}，簿記在本類的 per-SID 狀態（第 3 節 R4：不碰 {@code OriginDoors} 的待套用門）。</li>
 * <li>B 門的攔截（T6-4；第 4 節）：{@link OriginDoors#door} 在舊列找不到所屬 session 時查 exact Entry 相符的 HOME 列，擁有期間由 {@link #owns(HomeSessionRecord)} 提供；
 *     SEALED 的門被照一般方式使用時取消還沒套用的關門（{@link #cancelSealedClose}）。</li>
 * <li>封存（T6-6；設計稿 7.1–7.3、2.3 SEALED 列、2.5）：PREPARE 或 PASSAGE 時，B 的物理訊號 OK、未確認的寫入已收斂，而 B 權威是 ENTRY_AUTHORITY_INVALID／AUTHORITY_CORRUPT（永久）
 *     或其他來源的 AUTHORITY_UNREADABLE（只在重啟之後重試）時，在 guard 內 roll-forward 進 SEALED，同一步釋放 A 準備票、B 門改為關門；永久原因記一則帶解除路徑的管理員 ERROR，
 *     之後不重試、不結案。寫入被拒時暫停、依退避只重試這筆。AUTHORITY_UNREADABLE 每 instance 只重試一次（沒開過通道的回到 COLLAPSING），開過通道的不重開
 *     （交 HomeClosure 的 RESTART_CLOSED）；開服集合內的永久封存每 instance 一則提醒（ERROR；M9 T13 起，這一列的艙已拆除時改記 INFO，{@link SealReminder}）。live runtime 與
 *     B 來源票由 SSM 在列進入 SEALED 之後釋放（2.6）。</li>
 * <li>M8 T10（M8 spec 5.1、5.3、5.4；前往另一個宇宙的一般門列）：每列開頭的檢查、MEASURED 的分流與提交、當站（上面的 B）的閘門、門與膜、READY 與 Crossed 的寫入、跨越的判定都與 HOME 列
 *     共用；只有目的端不同（{@link #generalCollapsing}）：提交時同一筆寫入 Destination，之後由 {@link DestinationResolver}、{@link DestinationPreparer}、{@link UniverseCrossing}
 *     （與 M5 共用，D-4）解析、準備、傳送。一般門列不讀、不寫、不借原艙 A 的任何東西。</li>
 * <li>M8 T11（M8 spec 5.6、D-32、D-33；一般門列的封存）：當站權威與傳送無法回滾的封存和 HOME 列走同一段，原因寫在 {@code Explore}（{@link ExploreSeal}）；另有目的端的失敗
 *     （{@link #sealDestination}，只在 COLLAPSING）。PASSAGE_READY 之後只寫當站權威的三種或 TRANSFER_RECOVERY_REQUIRED：開過通道的列回不了 COLLAPSING，其他原因既不能重試、也不能
 *     結案。</li>
 * <li>M8 T12（M8 spec 5.2；選了「留在這裡」的一般門列，Destination＝SOURCE）：提交塌縮與其他一般門列相同，之後沒有通道、沒有結案，也不擁有當站的門；由本類改門、存檔、移除列
 *     （{@link #sourceCollapsing}）。</li>
 * <li>M9 T11（M9 spec 2.2～2.4、[D-2]、[D-4]；前往另一個宇宙的一般門列）：PREPARE 的準備 5 分鐘逾時在 {@link GeneralPrepareTimeout}，本類只在 {@link #generalCollapsing} 的
 *     {@link #prepareStep} 之後、推進之前呼叫它；結案經 T4 檔 {@link HomeClosure#onPrepareTimedOut}。HOME 列沒有上限（[Q24]）。</li>
 * </ul>
 * 只在 server thread 執行；每一則 log 都帶 {@link CollapseService#LOG_MARKER}。
 */
public final class HomePassage {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** WARN 的寫入種類（{@link #warn}）與附帶動作（{@link CollapseService#sideEffect}）。 */
    private static final String COMMIT = "提交 MEASURED→COLLAPSING", ADOPT = "登記 B 來源票 owner", READY = "提交 PASSAGE_READY", LEASE_CLOSE = "釋放 A 準備票";
    /**
     * T6-5 的寫入種類與附帶動作：跨越的傳送沒有完成（成功時清除）、Crossed 的寫入、SEALED(TRANSFER_RECOVERY_REQUIRED) 的寫入、Crossed 確認之後的 playerdata 存檔。
     * T6-6（T6-5 品質 M-3）：{@link #warn} 的樣板是「回程塌縮流程：{種類} 沒有完成…」，種類不再重複「回程」、與「沒有完成」之間留空白。
     */
    private static final String TRANSFER = "跨越的傳送", CROSSED_WRITE = "寫入 Crossed", RECOVERY_WRITE = "寫入 SEALED(TRANSFER_RECOVERY_REQUIRED)",
            PLAYER_DATA_SAVE = "回程跨越之後的 playerdata 存檔";
    /** T6-6 的寫入種類：進入 SEALED（傳送無法回滾以外的原因）的寫入。 */
    private static final String SEAL_WRITE = "寫入 SEALED";
    /** M8 T11：一般門列進入 SEALED 的 WARN 的去重鍵前綴（後接原因）；RESOLVE 成功時清除。 */
    private static final String SEALED_LOG = "一般門旅程進入 SEALED ";
    /** M8 T12：「留在這裡」的收尾：log 的階段名稱，與四個失敗點的 WARN 種類（各自去重）。 */
    private static final String SOURCE_PHASE = "SOURCE 收尾", SOURCE_DOOR = "SOURCE 收尾的改門", SOURCE_SAVE = "SOURCE 收尾的原生存檔", SOURCE_RECHECK = "SOURCE 收尾的再確認",
            SOURCE_REMOVE = "SOURCE 收尾的移除";
    /** T6-6：AUTHORITY_UNREADABLE 重試的觸發成立、但當次 B 權威是持久錯配或仍讀不到時的 WARN 去重鍵（值是那次的 {@link EntryStatus}）。 */
    private static final String UNREADABLE_RETRY_REFUSED = "AUTHORITY_UNREADABLE 重試時 B 權威不是 VALID";
    /** T6-5：跨越前重驗 A 是 UNKNOWN 的 WARN 去重鍵（值是那次的 {@link RootStatus}）。 */
    private static final String ROOT_UNKNOWN_CROSSING = "跨越前原艙核對不是 READY";
    /** {@code moveToHome} 不讀 backend（設計稿 6.1）：永遠回 empty，物化與卸載直接丟出。 */
    private static final DynamicDimensionBackend NO_BACKEND = new DynamicDimensionBackend() {
        @Override public MaterializeResult materialize(MinecraftServer server, UniverseWorldDescriptor descriptor) {
            throw new UnsupportedOperationException("回程跨越不物化");
        }

        @Override public UnloadResult unload(MinecraftServer server, UniverseWorldDescriptor descriptor, ServerWorld expectedWorld) {
            throw new UnsupportedOperationException("回程跨越不卸載");
        }

        @Override public Optional<ServerWorld> resolveActive(MinecraftServer server, UniverseWorldDescriptor descriptor) { return Optional.empty(); }
    };
    /** A 準備票的租期（{@code HomeRootTickets}：取得之後這麼多 tick 內沒有 READY，就由它釋放並排 retry）。 */
    static final int LEASE_TICKS = 200;
    /** 通道的期限（spec §8：expires＝opened＋1200 game ticks）。 */
    static final int PASSAGE_TICKS = 1200;

    private final MinecraftServer server;
    /**
     * 開服當下 journal 的全部 HOME SID（2.5）：DORMANT 的首次觀察算觸發、開服當下非 DORMANT 的選定 MEASURED 等返還到 DORMANT。只在建構時與 {@link #registerStartupForTest}、
     * {@link #restartForTest}（僅測試）加入，不移除。
     */
    private final Set<UUID> startupHome = new LinkedHashSet<>();
    /** 開服當下 CloseIntent＝NONE 的 PASSAGE_READY（2.5）：整個 instance 不推進、不重套 passable、不跨越。加入規則同 {@link #startupHome}。 */
    private final Set<UUID> startupReady = new LinkedHashSet<>();
    private final Map<UUID, Row> rows = new HashMap<>();
    private final Map<UUID, String> stepFailures = new HashMap<>();
    /** 跨越的原生移動（{@code UniverseTransferService} 的 NativeMove）；它自己以 entity 去重原生例外的 WARN。 */
    private final SessionTransferService transfers = new SessionTransferService();
    /** M8 T10：一般門列在目的世界的票與投影。自己一個 instance：{@code CollapseService} 的那一個會在終局清理時釋放不在 legacy 列裡的票。 */
    private final DestinationPreparer destinations;
    /** M8 T10：一般門列的跨越（目的宇宙的傳送與到達提示）。 */
    private final UniverseCrossing crossing = new UniverseCrossing();
    /** M9 T11：一般門列的準備 5 分鐘逾時（{@link GeneralPrepareTimeout}；結案經 {@link HomeClosure#onPrepareTimedOut}）。 */
    private final GeneralPrepareTimeout timeouts;

    HomePassage(MinecraftServer server, Collection<HomeSessionRecord> startupRows) {
        this.server = Objects.requireNonNull(server, "server");
        this.destinations = new DestinationPreparer(server);
        this.timeouts = new GeneralPrepareTimeout(server);
        for (var row : startupRows) {
            startupHome.add(row.sessionUuid());
            if (row.state() == SessionState.PASSAGE_READY && row.home().closeIntent() instanceof None) startupReady.add(row.sessionUuid());
        }
    }

    /**
     * 僅測試（T6-2 品質 M-6；T6-5 起）：把 {@code sid} 當成這個 server instance 開服當下就在 journal 的 HOME 列（{@code ready} 為真時另當成開服當下的 PASSAGE_READY），讓同 JVM 的
     * GameTest 見證「開服 READY 不重開」。開服集合不以反射改寫；production 不呼叫。回傳這個 server 有沒有回程塌縮流程。只在 server thread 呼叫。
     */
    static boolean registerStartupForTest(MinecraftServer server, UUID sid, boolean ready) {
        Objects.requireNonNull(sid, "sid");
        if (!server.isOnThread()) throw new IllegalStateException("開服集合只在 server thread 登記");
        var passage = CollapseService.homePassage(server);
        if (passage == null) return false;
        passage.startupHome.add(sid);
        if (ready) passage.startupReady.add(sid);
        return true;
    }

    /**
     * 僅測試（T6-6）：同 JVM 模擬「這個 SID 在新的 server instance」：加進開服集合（{@link #startupHome}，不加 {@link #startupReady}），並丟掉它在本 instance 的記憶體簿記
     * （{@link Row}：退避、進入觀察、{@code restartRetryConsumed}、ERROR 去重等，新 instance 本來就沒有）。讓 GameTest 見證 AUTHORITY_UNREADABLE 每 instance 只重試一次、
     * 曾開膜的不重開、永久封存的開服提醒。開服集合不以反射改寫；production 不呼叫。回傳這個 server 有沒有回程塌縮流程。只在 server thread 呼叫。
     * <p>T6-6 fix1（品質 M-5）：只在列已 SEALED、A 準備票與待重試的封存寫入都已處理之後呼叫；簿記還持有 A 準備票、待重試的寫入（{@code pendingSeal}、{@code pendingRecovery}）或
     * 還沒套上的進入 SEALED 關門時丟 {@link IllegalStateException}、不改任何狀態（丟掉它們會讓 A 準備票失去 owner、或靜默放棄封存寫入）。
     */
    static boolean restartForTest(MinecraftServer server, UUID sid) {
        Objects.requireNonNull(sid, "sid");
        if (!server.isOnThread()) throw new IllegalStateException("開服集合只在 server thread 登記");
        var passage = CollapseService.homePassage(server);
        if (passage == null) return false;
        var state = passage.rows.get(sid);
        if (state != null && (state.lease != null || state.pendingSeal != null || state.pendingRecovery != null || state.sealing))
            throw new IllegalStateException("restartForTest 只在 SEALED 之後呼叫：這個 SID 仍持有 A 準備票、待重試的封存寫入或還沒套上的關門：session=" + sid);
        passage.startupHome.add(sid);
        passage.rows.remove(sid);
        return true;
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
        state.chamber = row.chamberUuid();
        state.general = row.selected() && !row.homeSelected();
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
        // M8 T10：一般門列自己寫投影 ledger；它不是 PersistentState，autosave 不會寫。寫入未確認時，每座投影艙都讀成 AUTHORITY_UNREADABLE，本列的收尾也會停住。所以只要列還在，不論在等待、
        // 退避、到期或已凍結結案，都由它收斂：已確認時只看一個旗標，未確認時依權威自己的退避重寫。終局 owner 在同一個 END tick 的後面，收斂成功就能接著收尾。
        if (state.general) convergeProjection(row, state);
        var h = row.home();
        if (!(h.closeIntent() instanceof None) || h.stopReason().isPresent() || HomeRootFence.queued(server, sid)) {
            yieldToClosure(row, state, now);
            return;
        }
        if (!row.selected()) return;
        state.paused = false;
        switch (row.state()) {
            case MEASURED -> {
                switch (measuredStep(pages.homeMeasuredReleaseComplete(sid), startupHome.contains(sid), state.liveFailed, state.backoff.ready(now))) {
                    case WAIT -> { }
                    case COMMIT_LIVE -> commit(row, state, journal, pages, now, false, false);
                    case DORMANT_EDGE -> dormant(row, state, journal, pages, now);
                }
            }
            case COLLAPSING -> {
                if (!state.general) collapsing(row, state, journal, pages, now);
                else if (stays(row)) sourceCollapsing(row, state, journal, pages, now);
                else generalCollapsing(row, state, journal, pages, now);
            }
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
     * DORMANT 的續行（設計稿 2.3 DORMANT 列、2.4；§7.1 沿 M5）。1.3.3 S11：只看位準，不必由 B 艙外再進入：有沒有被其他 session 佔用的原參與者在 B 艙內、B 的物理訊號 OK、
     * 在提交被拒之後的退避期之外（寫入失敗時照退避，不是每個 tick 重試）。成立之後核 B 權威（{@link #dormantEntry}）：UNKNOWN 或只是有未確認的寫入（技術等待）時不提交，下一個
     * tick 再看；其他一律提交 COLLAPSING（持久錯配與其他來源的 AUTHORITY_UNREADABLE 由 PREPARE 封存）。還不能提交的每個 tick 都算等待（計時與提示，{@link #tripWaiting}）。
     */
    private void dormant(HomeSessionRecord row, Row state, SessionRecoveryState journal, CorridorPageManager pages, int now) {
        tripWaiting(row, state, now);
        // 1.3.3 S19：DORMANT 的等待滿上限（MEASURED 不能直接結案）：先走既有的 MEASURED→COLLAPSING 提交（不看人與電，寫入失敗照退避），等待的計時不重設；提交之後下一個 tick
        // 由 WAITING 的到期規則處置（當站合法就取消、會封存就封存、「留在這裡」的列用重做條件收尾）。
        if (state.tripWait.expired(now, PrepareTimeout.limitTicks())) {
            state.wait.end();
            if (state.backoff.ready(now)) commit(row, state, journal, pages, now, true, true);
            return;
        }
        // 技術等待的 WARN 只算連續的等待（T6-2 品質 M-7）：這個 tick 沒有走到技術等待就結束這一段。
        if (inside(row).stream().noneMatch(player -> journal.participantsAvailable(List.of(player))) || entrySignal(row) != SourceSignal.OK || !state.backoff.ready(now)) {
            state.wait.end();
            return;
        }
        var check = entryCheck(row);
        technicalWait(row, state, now, check, "DORMANT");
        if (dormantEntry(check.status(), check.technicalWait()) == DormantEntry.COMMIT) commit(row, state, journal, pages, now, true, false);
    }

    /**
     * 1.3.3 S11、S19：從投影艙出發的旅程（一般門列與回家旅程）的等待已到期的一個 tick。取消之前先看當站（{@link GeneralPrepareTimeout#waitExpiry}）：結案（CLOSE）一旦凍結，要當站是合法投影才收得了尾，所以只有當站
     * 合法時才取消；當站權威已是會封存的失效時走既有的封存（{@link #seal}，有解除程序）；當站外殼不完整或還沒載入時繼續等待（照常計時與提示）。
     */
    private void waitExpired(HomeSessionRecord row, Row state, int now) {
        var signal = entrySignal(row);
        boolean physical = signal == SourceSignal.OK || signal == SourceSignal.LOW;
        var check = physical ? entryCheck(row) : null;
        var seal = physical ? sealReason(check, state.general) : Optional.<SealCause>empty();
        switch (GeneralPrepareTimeout.waitExpiry(signal, physical ? check.status() : EntryStatus.UNKNOWN, seal.isPresent())) {
            case CANCEL -> timeouts.cancelWait(row, state.tripWait, now, state.cancelBackoff, signal);
            case SEAL -> seal(row, state, seal.orElseThrow(), check.status(), now);
            case KEEP_WAITING -> {
                timeouts.waitKept(row, state.tripWait, signal, physical ? check.status() : null);
                tripWaiting(row, state, now);
            }
        }
    }

    /** 1.3.3 S11：當站的閘門（上一個 tick 不在 PREPARE）這個 tick 是否成立：由艙外進入的邊緣，或條件的位準加上 {@link TripWait} 的退避（{@link TripWait#gate}）。 */
    private boolean tripGate(HomeSessionRecord row, Row state, SessionRecoveryState journal, int now) {
        return TripWait.gate(state.entry(false), state.tripWait, now, inside(row), player -> journal.participantsAvailable(List.of(player)), () -> entrySignal(row));
    }

    /** 1.3.3 S11：等待的一個 tick（DORMANT，或閘門不成立的 WAITING）：計時，並在提示的時點對艙內的原參與者說明在等什麼（{@link TripWaitNotices}）。 */
    private void tripWaiting(HomeSessionRecord row, Row state, int now) {
        state.tripWait.waiting(now);
        TripWaitNotices.send(server, state.tripWait.since(), now, () -> entrySignal(row), () -> inside(row), player -> SessionRecoveryState.get(server).participantsAvailable(List.of(player)));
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
     * checked MEASURED→COLLAPSING（restore 類，設計稿 2.3、2.7）：只改狀態與提交時間（一般門列同一筆另寫入 Destination，M8 spec 7.3，成功之後對在線的參與者顯示「量子態塌縮」）；前置核對與寫入都在這個 SID 的 session operation guard 內（DORMANT 沒有走廊 space
     * 也照樣取，{@link CorridorPageManager#exclusiveOperation}）。成功之後清掉退避與進入觀察，請 SSM 登記 B 來源票的 owner（2.6）。被拒時記 WARN 與退避；live 的被拒另記
     * {@link Row#liveFailed}，之後不再 live 重試。
     */
    private void commit(HomeSessionRecord row, Row state, SessionRecoveryState journal, CorridorPageManager pages, int now, boolean dormant, boolean waitedOut) {
        var sid = row.sessionUuid();
        var h = row.home();
        // HomeSessionRecord 的「提交時間」要求 committedAt ≥ selectedAt：世界時間被調回時以選定時間為下限（比照 HomeRootFence 的 stoppedAt）。
        long committedAt = Math.max(server.getOverworld().getTime(), row.selectedAtGameTime());
        var fields = new Home(h.selection(), committedAt, h.passageOpenedAtGameTime(), h.passageExpiresAtGameTime(), h.crossed(),
                h.recoveryRequired(), h.stopReason(), h.stoppedAtGameTime(), h.closeIntent(), h.sealedReason());
        var next = state.general ? row.withExplore(SessionState.COLLAPSING, fields, row.explore().orElseThrow().withDestination(Destination.of(candidate(row))))
                : row.withHome(SessionState.COLLAPSING, fields);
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
        // 1.3.3 S11：DORMANT 的等待到提交為止是一段。S19：等待滿上限才提交的（waitedOut）不重設，讓 WAITING 的到期規則接著處置。
        if (!waitedOut) state.tripWait.resumed();
        CollapseService.sideEffect(state.warnings, () -> state.warnings, sid, ADOPT, "本 server instance 不重試，開服接手時依 checked 列重新登記",
                () -> sessions().adoptHomeSource(server, next));
        LOGGER.info(LOG_MARKER, "{}塌縮已提交（MEASURED→COLLAPSING）：session={} chamber={} 觸發={}", trip(state), sid, row.chamberUuid(), waitedOut ? "DORMANT 的等待滿上限（接著照等待到期處置）" : dormant ? "DORMANT 續行" : "選門之後");
        if (state.general) tell(next.participants().stream().map(SessionRecoveryRecord.Participant::playerUuid).toList(), CollapseService.MESSAGE_COLLAPSED);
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
     * <li>PREPARE：B 物理訊號不再 OK 就退回 WAITING；提交 PASSAGE_READY 被拒之後的退避期內暫停（B 門交還、不擁有）。否則依序 B 膜規則 → B 權威（2.4；T6-6 起持久錯配或其他
     *     來源的 AUTHORITY_UNREADABLE 當場封存，{@link #seal}）→ A 準備票（2.8）→ FULL 之後 {@code checkRoot(false)}：READY 而且 B 權威 VALID 時提交 PASSAGE_READY；UNKNOWN 走
     *     自身退避、不寫 ROOT stop；DISABLED／INVALID_STRUCTURE／DESTROYED／IDENTITY_MISMATCH 通知 {@link HomeRootFence#onRootEvent}（T4 :257），之後列帶 StopReason，交
     *     HomeClosure。A 的電位不看（spec §8 :209）。</li>
     * </ol>
     * 進入 SEALED 的寫入被拒待重試（{@link Row#pendingSeal}）時，返還完成之後只依退避重試那筆寫入（{@link #retrySeal}）。
     */
    private void collapsing(HomeSessionRecord row, Row state, SessionRecoveryState journal, CorridorPageManager pages, int now) {
        if (!cleaned(row)) return;
        // T6-6（設計稿 7.3）：進入 SEALED 的寫入被拒待重試：只依退避重試這筆寫入（保留當初判定的原因），其他一律暫停（B 門交還一般開門、不擁有）。
        if (state.pendingSeal != null) {
            retrySeal(row, state, now);
            return;
        }
        if (state.stage != Stage.WAITING && state.stage != Stage.PREPARE) state.stage = Stage.WAITING;
        if (state.stage == Stage.WAITING) {
            startupDoor(row, state);
            if (!tripGate(row, state, journal, now)) {
                releaseDoor(row, state, now);
                // 1.3.3 S19：回家旅程的等待也有上限（使用者第三次裁示第 1 題）；「準備中」仍不設上限（M9 第 24 題），所以只在這裡（閘門不成立的 WAITING）判斷。
                state.tripWait.waiting(now);
                if (state.tripWait.expired(now, PrepareTimeout.limitTicks())) waitExpired(row, state, now);
                else tripWaiting(row, state, now);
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
        // T6-6（設計稿 7.1、7.2；取代 T6-3 D5 的「只記 WARN、不提交 READY」）：持久錯配或其他來源的 AUTHORITY_UNREADABLE 在 PREPARE 當場封存。
        var seal = sealReason(check, false);
        if (seal.isPresent()) {
            seal(row, state, seal.get(), check.status(), now);
            return;
        }
        if (crewAbsent(row, state, now)) {
            // A 準備票 200 ticks 到期，到期的重取間隔每次加倍；沒有人等的時候不取票，有人回來再取，門才會馬上開。
            closeLease(row, state);
            return;
        }
        if (!leaseFull(row, state, now)) {
            homeWait(row, state, now, check.status(), false, null);
            return;
        }
        var root = HomeEndpointAuthority.checkRoot(server, row.rootAnchor(), false);
        switch (root) {
            case READY -> {
                if (check.status() == EntryStatus.VALID) commitReady(row, state, journal, pages, now);
                else homeWait(row, state, now, check.status(), true, root);
            }
            case UNKNOWN, LOW -> {
                rootUnknown(row, state, now, root);
                homeWait(row, state, now, check.status(), true, root);
            }
            case DISABLED, INVALID_STRUCTURE, DESTROYED, IDENTITY_MISMATCH -> rootEvent(row, state, root);
        }
    }

    /** 全員已返還、租約已清（2.3；與 {@code HomeRootTickets} 授權 PREPARE 的條件相同）。 */
    private static boolean cleaned(HomeSessionRecord row) {
        return row.spaceLeases().isEmpty() && row.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned);
    }

    // ---- M8 T10：前往另一個宇宙的一般門列（M8 spec 5.1、5.3、5.4、D-4、D-32） ----

    /** 一般門列被選中的候選：選定之後 ledger 只剩這一筆（{@link HomeSessionRecord.Explore} 的驗證）。 */
    private static QuantumCandidate candidate(HomeSessionRecord row) {
        return row.explore().orElseThrow().candidateLedger().getFirst().candidate();
    }

    /** log 開頭的旅程種類。 */
    private static String trip(Row state) { return state.general ? "一般門旅程" : "回程"; }

    /** 對 {@code players} 中在線的人送一則 actionbar（比照 {@code CollapseService.notifyParticipants}、{@code notifyInside}）。 */
    private void tell(Collection<UUID> players, String key) {
        for (var id : players) {
            var player = online(id);
            if (player != null) player.sendMessage(Text.translatable(key), true);
        }
    }

    /**
     * 收斂投影 ledger。未確認的寫入沒有登記到保護索引，而列可能接著收尾，不會再走到 {@link DestinationPreparer#project}；所以由未確認變成已確認時（不論是哪一列收斂的），補登記本列
     * 目的宇宙的投影。再寫一次 ledger 已有的同一筆，結果是 UNCHANGED，不寫檔。M9 T3：讀到的紀錄是 SUPERSEDED 時略過、寫入結果不成功時不登記
     * （{@link #convergedRegistration}）。
     */
    private void convergeProjection(HomeSessionRecord row, Row state) {
        var authorities = CollapseAuthorities.get(server);
        authorities.convergeIfNeeded(CollapseAuthorities.Authority.PROJECTION_LEDGER);
        if (authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER)) {
            state.projectionUnconfirmed = true;
            return;
        }
        if (!state.projectionUnconfirmed) return;
        state.projectionUnconfirmed = false;
        if (row.explore().orElseThrow().destination() instanceof Destination.Universe universe)
            convergedRegistration(authorities.projection(row.chamberUuid(), universe.id()).value(), authorities::writeProjection)
                    .ifPresent(result -> ProjectionProtectionIndex.get(server).confirmed(result));
    }

    /**
     * M9 T3（M9 spec 7.1、[D-30]、v1.1 技術席 T-M1）：一般門列收斂之後補登記的判斷。讀到的紀錄 {@code read} 不存在或是 SUPERSEDED（被同一位置的新艙接管）時，
     * 不呼叫 {@code write}、不登記；否則以 {@code write} 再寫一次，只有成功的結果（WRITTEN、UNCHANGED、ALREADY_COMPLETE）交給保護索引，其他結果不登記
     * （不讓索引對失敗的結果丟例外；那個例外會讓 {@code CollapseService} 為它記一則帶 stack 的 WARN）。
     * @return 要交給 {@link ProjectionProtectionIndex#confirmed} 的結果；不登記時為空
     */
    static Optional<CollapseAuthorities.WriteResult> convergedRegistration(Optional<ProjectionLedger.Entry> read,
            Function<ProjectionLedger.Entry, CollapseAuthorities.WriteResult> write) {
        if (read.isEmpty() || read.get().status() == ProjectionLedger.Entry.Status.SUPERSEDED) return Optional.empty();
        var result = write.apply(read.get());
        return result.succeeded() ? Optional.of(result) : Optional.empty();
    }

    /**
     * 一般門列 COLLAPSING 的一個 tick（M8 spec 5.1、5.3）。
     * <ol>
     * <li>返還還沒完成：不動作（與 HOME 列相同）。</li>
     * <li>RESOLVE（{@link #resolve}）：本 instance 還沒確認過目的地時先確認；不看當站的供電與人（比照 M5）。</li>
     * <li>WAITING：開服之後的門正規化與當站閘門都與 HOME 列相同。</li>
     * <li>PREPARE：次序見 {@link #prepareStep}；目的端見 {@link #destination}。</li>
     * </ol>
     * 進入 SEALED 的寫入被拒待重試時，只依退避重試那筆寫入，不重跑 RESOLVE 與準備（與 HOME 列相同）。
     */
    private void generalCollapsing(HomeSessionRecord row, Row state, SessionRecoveryState journal, CorridorPageManager pages, int now) {
        if (!cleaned(row)) return;
        if (state.pendingSeal != null) {
            retrySeal(row, state, now);
            return;
        }
        if (state.stage != Stage.WAITING && state.stage != Stage.PREPARE) state.stage = Stage.WAITING;
        if (state.stage == Stage.WAITING) {
            startupDoor(row, state);
            // 1.3.3 S19：等待已滿上限（DORMANT 滿上限才提交的列）而且條件這個 tick 仍不成立：不為一趟要取消的旅程配置宇宙，直接照等待到期處置。
            if (!state.resolved && state.tripWait.expired(now, PrepareTimeout.limitTicks())
                    && !EntryWatch.level(inside(row), player -> journal.participantsAvailable(List.of(player)), () -> entrySignal(row))) {
                releaseDoor(row, state, now);
                waitExpired(row, state, now);
                return;
            }
            if (!state.resolved && !resolve(row, state, now)) {
                releaseDoor(row, state, now);
                return;
            }
            if (!tripGate(row, state, journal, now)) {
                releaseDoor(row, state, now);
                // 1.3.3 S11：等待滿上限就取消（和準備逾時同一條結案，GeneralPrepareTimeout#cancelWait）；否則計時與提示。判斷排在閘門之後：同一個 tick 條件恢復就先繼續。
                state.tripWait.waiting(now);
                if (state.tripWait.expired(now, PrepareTimeout.limitTicks())) waitExpired(row, state, now);
                else tripWaiting(row, state, now);
                return;
            }
            enterPrepare(row, state);
        }
        var step = prepareStep(entrySignal(row), state.backoff.ready(now), () -> {
            if (state.readyPaused) {
                state.readyPaused = false;
                LOGGER.info(LOG_MARKER, "一般門旅程 PREPARE：退避期已過，恢復：當站的門依套用量子膜的條件判斷，並重試：session={} chamber={}", row.sessionUuid(), row.chamberUuid());
            }
            prepareDoor(row, state, now);
        }, () -> {
            var check = entryCheck(row);
            technicalWait(row, state, now, check, "PREPARE");
            return check;
        });
        // M9 T11（spec 2.3、[D-2]）：物理訊號確認仍在 PREPARE、當站權威沒有判出封存之後，推進之前判斷逾時（GeneralPrepareTimeout）；取消成立或寫出結果不明時這個 tick 不再推進。
        if (step.step() != PrepareStep.LEAVE && step.step() != PrepareStep.SEAL
                && !timeouts.advance(row, state.prepareSince, now, step.step(), state.prepared, state.cancelBackoff, () -> sealReason(entryCheck(row), true).isPresent())) return;
        switch (step.step()) {
            case LEAVE -> leavePrepare(row, state, now);
            case PAUSED -> releaseDoor(row, state, now);
            case WAIT -> waitPrompt(row, state, now, WaitReason.STATION_AUTHORITY.category());
            case SEAL -> seal(row, state, step.seal().orElseThrow(), step.check().status(), now);
            case DESTINATION -> destination(row, state, journal, pages, now);
        }
    }

    /**
     * RESOLVE（{@link DestinationResolver}；NEW：allocation、catalog、物化、discovery，EXISTING：重驗）。每一步都 idempotent，所以結果只記在本 instance（{@link Row#resolved}），
     * 重啟之後重新確認。回傳目的地是否已確認。
     */
    private boolean resolve(HomeSessionRecord row, Row state, int now) {
        if (!state.backoff.ready(now)) return false;
        return switch (DestinationResolver.forServer(server).resolve(CollapseTarget.ofExplore(row))) {
            case ResolveResult.Resolved ignored -> {
                state.resolved = true;
                state.backoff.reset();
                state.destinationWait.end();
                state.warnings.keySet().removeIf(what -> what.startsWith(SEALED_LOG));
                LOGGER.info(LOG_MARKER, "一般門旅程的目的地已確定（RESOLVE 完成）：session={} chamber={} 目的地={}", row.sessionUuid(), row.chamberUuid(), row.explore().orElseThrow().destination());
                yield true;
            }
            case ResolveResult.Wait wait -> {
                destinationWait(row, state, now, wait.reason());
                yield false;
            }
            case ResolveResult.Sealed sealed -> {
                sealDestination(row, state, sealed.reason(), sealed.failure(), now);
                yield false;
            }
        };
    }

    /**
     * PREPARE 的目的端一步（與 M5 的 {@code prepareUniverse} 同順序）：目的世界仍 ACTIVE → 預載 → 投影保護索引沒有退化 → 投影 → READY 之前的檢查 → 提交 PASSAGE_READY。
     * 這一段投影完成之後（{@link Row#prepared}）不再呼叫 {@link DestinationPreparer#project}：每次呼叫都可能再做一次全伺服器存檔。
     */
    private void destination(HomeSessionRecord row, Row state, SessionRecoveryState journal, CorridorPageManager pages, int now) {
        var sid = row.sessionUuid();
        var target = CollapseTarget.ofExplore(row);
        var id = target.destination().id();
        var world = UniverseLifecycleService.resolveActive(server, id).orElse(null);
        if (world == null) {
            // 比照 M5：RESOLVE 已確認過、動態世界在執行期間不卸載；不成立時回到 RESOLVE 重新確認，不換宇宙。
            state.resolved = false;
            LOGGER.warn(LOG_MARKER, "一般門旅程 PREPARE 的目的世界不是 ACTIVE（不應發生），回到 RESOLVE 重新確認；之後與閘門失效相同：session={} chamber={} 目的地={}", sid, row.chamberUuid(),
                    id.value());
            leavePrepare(row, state, now);
            return;
        }
        if (!state.prepared) {
            boolean preloaded = destinations.preload(sid, world, target.frame());
            var index = ProjectionProtectionIndex.get(server);
            var degraded = index.degradation();
            if (degraded.isPresent()) {
                sealDestination(row, state, degraded.get(), new IllegalStateException("投影保護索引已退化（projection ledger 不健康：" + degraded.get() + "）"), now);
                return;
            }
            if (!preloaded) {
                destinationWait(row, state, now, "預載目的世界（chunk 還沒全部 FULL）");
                waitPrompt(row, state, now, WaitReason.PRELOAD_NOT_FULL.category());
                return;
            }
            switch (destinations.project(target, state.projection, state.segment, world, index)) {
                case DestinationPreparer.Step.Waiting waiting -> {
                    destinationWait(row, state, now, waiting.what());
                    waitPrompt(row, state, now, waiting.reason().category());
                    return;
                }
                case DestinationPreparer.Step.Sealed sealed -> {
                    sealDestination(row, state, sealed.reason(), sealed.cause(), now);
                    return;
                }
                case DestinationPreparer.Step.Prepared done -> {
                    state.prepared = true;
                    LOGGER.info(LOG_MARKER, "一般門旅程準備完成（預載與投影都已完成）：session={} chamber={} 目的地={} 投影={}（寫入 {} 格）", sid, row.chamberUuid(), id.value(), done.mode(),
                            done.written());
                }
            }
        }
        switch (destinations.readiness(target, world)) {
            case DestinationPreparer.Readiness.Waiting waiting -> {
                destinationWait(row, state, now, waiting.what());
                waitPrompt(row, state, now, waiting.reason().category());
            }
            case DestinationPreparer.Readiness.Sealed sealed -> sealDestination(row, state, sealed.reason(), sealed.cause(), now);
            case DestinationPreparer.Readiness.Ready ignored -> {
                if (crewAbsent(row, state, now)) timeouts.waited(sid, state.prepareSince, CrewAbsence.WAITING_FOR);
                else commitReady(row, state, journal, pages, now);
            }
        }
    }

    /**
     * M9 T9（spec 2.5、[D-6]）：PREPARE 這個 tick 停在 {@code category} 那一類的等待。時點到了而且 PREPARE 擁有當站的門（{@link #owns(Row, int)}）時，對艙內的原參與者送等待提示
     * （{@link PrepareWaitNotices}）。
     */
    private void waitPrompt(HomeSessionRecord row, Row state, int now, WaitReason.Category category) {
        PrepareWaitNotices.send(server, state.prepareSince, now, owns(state, now), category, () -> inside(row));
    }

    /** M9 T9（spec 2.5 的 HOME 表、[D-28]）：HOME 列 PREPARE 這個 tick 的等待類別（{@link HomeWait#classify}）；是等待時送提示（{@link #waitPrompt}）。 */
    private void homeWait(HomeSessionRecord row, Row state, int now, EntryStatus entry, boolean leaseFull, RootStatus root) {
        HomeWait.classify(entry, leaseFull, state.checkWaiting, root).ifPresent(category -> waitPrompt(row, state, now, category));
    }

    /** 1.5.0 P5：沒有任何隊員在線，先不開通道（{@link CrewAbsence}）。回家旅程連準備都先不做：原艙就算載入了，也要等人回來重新核對。 */
    private boolean crewAbsent(HomeSessionRecord row, Row state, int now) {
        return state.absence.holds(CrewAbsence.anyoneOnline(server, row.participants()), now, () -> LOGGER.info(LOG_MARKER,
                "{} PREPARE：沒有任何隊員在線，先不開通道，有人回來就開：session={} chamber={}", trip(state), row.sessionUuid(), row.chamberUuid()));
    }

    /** 目的端的等待：下一個 tick 再試；同一段等待超過 {@link CollapseService#WAIT_WARN_TICKS} ticks 記一次 WARN。 */
    private void destinationWait(HomeSessionRecord row, Row state, int now, String what) {
        timeouts.waited(row.sessionUuid(), state.prepareSince, what);
        if (!state.destinationWait.waiting(now)) return;
        LOGGER.warn(LOG_MARKER, "一般門旅程等待目的宇宙超過 {} ticks（不重抽、不換目的地，繼續等待）：session={} chamber={} 正在等：{}，自 tick {}", CollapseService.WAIT_WARN_TICKS,
                row.sessionUuid(), row.chamberUuid(), what, state.destinationWait.since());
    }

    /** 目的端的失敗（RESOLVE、投影、READY 之前的檢查）：以元件回傳的原因封存，目的地不變（M8 spec 5.6；{@link ExploreSeal} 與 M5 的原因同名）。 */
    private void sealDestination(HomeSessionRecord row, Row state, SealedReason reason, RuntimeException cause, int now) {
        seal(row, state, new PendingSeal(ExploreSeal.valueOf(reason.name()), null, cause), now);
    }

    /** 一般門列 PREPARE 這個 tick 的下一步（{@link #prepareStep}）。 */
    enum PrepareStep { LEAVE, PAUSED, WAIT, SEAL, DESTINATION }

    /**
     * 一般門列 PREPARE 的次序（純函式；{@code membrane}、{@code authority} 只在走到那一步時執行）：當站的物理訊號 → 退避 → 當站的膜 → 當站權威 → 目的端。
     * 閘門只看物理訊號（D-32）：權威是技術等待時留在 PREPARE、膜規則照常，只是不碰目的端，也就不提交 PASSAGE_READY；持續失效時封存（{@link #sealReason}）。
     */
    static Prepare prepareStep(SourceSignal signal, boolean backoffReady, Runnable membrane, Supplier<EntryCheck> authority) {
        if (signal != SourceSignal.OK) return Prepare.of(PrepareStep.LEAVE);
        if (!backoffReady) return Prepare.of(PrepareStep.PAUSED);
        membrane.run();
        var check = authority.get();
        var seal = sealReason(check, true);
        if (seal.isPresent()) return new Prepare(PrepareStep.SEAL, check, seal);
        return new Prepare(check.status() == EntryStatus.VALID ? PrepareStep.DESTINATION : PrepareStep.WAIT, check, seal);
    }

    /** {@link #prepareStep} 的結果：走到權威那一步時帶著那次的判定與封存原因；沒走到時 {@code check} 是 null、{@code seal} 是空的。 */
    record Prepare(PrepareStep step, EntryCheck check, Optional<SealCause> seal) {
        static Prepare of(PrepareStep step) { return new Prepare(step, null, Optional.empty()); }
    }

    /** 進入 PREPARE（閘門剛成立）：開始這一段準備的簿記，B 門由 PREPARE 擁有。 */
    private void enterPrepare(HomeSessionRecord row, Row state) {
        state.stage = Stage.PREPARE;
        state.prepareSince = server.getTicks();
        state.tripWait.resumed();
        state.checkWaiting = false;
        state.releasing = false;
        state.sealedLogged = state.openLogged = state.rootEventLogged = false;
        state.wait.end();
        state.segment = new DestinationPreparer.SegmentProgress();
        state.prepared = false;
        state.destinationWait.end();
        state.absence.reset();
        LOGGER.info(LOG_MARKER, "{} PREPARE（閘門成立：原參與者在 B 艙內，B 已載入、結構合法、已供電）：預載 {}、準備通道：session={} chamber={}", trip(state),
                state.general ? "目的世界" : "A", row.sessionUuid(), row.chamberUuid());
    }

    /**
     * 離開 PREPARE（B 物理訊號不再 OK；v1.6 B :446–447）：退回 WAITING，釋放 A 準備票（一般門列是目的世界的票；已確認的 RESOLVE 與已寫入的投影都保留），B 門交還一般開門（套上之前每 tick 重試，之後照一般門）。以目前在艙內的原參與者
     * 重新記下快照：PREPARE 期間進艙的人不算之後的邊緣（比照 M5 {@code leavePrepare}）。
     */
    private void leavePrepare(HomeSessionRecord row, Row state, int now) {
        state.stage = Stage.WAITING;
        // 1.3.3 S11、S19：回家旅程的準備不設上限，等待的總時間也不算這一段準備。
        if (!state.general) state.tripWait.excludePreparing(now - state.prepareSince);
        state.prepareSince = -1;
        state.checkWaiting = false;
        // T6-4（T6-3 品質 M-1／規格 M-2）：readyPaused 跨過 leavePrepare 保留（比照 M5 readyRetryPending）：READY 被拒之後的退避期內離開又回到 PREPARE，仍不擁有門。
        state.wait.end();
        state.entry(false).prime(inside(row));
        // 1.3.3 S11：之後條件恢復會自動繼續；這裡記一次退避（200→1200，同一趟不重設），B 的電路閃爍時不會每個 tick 進出 PREPARE。等待從這個 tick 起算。
        state.tripWait.gateLost(now);
        state.tripWait.waiting(now);
        releasePreparation(row, state);
        state.door = null;
        state.releasing = true;
        releaseDoor(row, state, now);
        LOGGER.info(LOG_MARKER, "{} PREPARE 的閘門不再成立（B 斷電、結構失效或未載入），退回 WAITING：{}已釋放、B 門改為一般開門；條件恢復之後最早在 tick {} 自動繼續，原參與者由 B 艙外"
                + "進入則立即繼續：session={} chamber={}", trip(state), ticket(state), state.tripWait.holdUntil(), row.sessionUuid(), row.chamberUuid());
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

    /** 釋放這趟準備持有的票：HOME 列是 A 準備票，一般門列是目的世界的票（它沒有租期，只在這裡與 {@link #retainAll} 釋放）。 */
    private void releasePreparation(HomeSessionRecord row, Row state) {
        closeLease(row, state);
        if (state.general) destinations.release(row.sessionUuid());
    }

    /** log 的票名（{@link #releasePreparation}）。 */
    private static String ticket(Row state) { return state.general ? "目的世界的票" : "A 準備票"; }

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
        LOGGER.info(LOG_MARKER, "回程 {} 觀察到原艙 {}，已通知原艙停用防線（{}；之後由回程終局 owner 以原艙停止收尾）：session={} chamber={}",
                state.stage == Stage.PASSAGE ? "PASSAGE" : "PREPARE", status, latched ? "已 checked latch" : "排隊中", row.sessionUuid(), row.chamberUuid());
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
     * （立即嘗試，套上之前每 tick 重試）、自身退避重設；一般門列另對在 B 艙內的參與者顯示「量子通道已開啟」（M8 spec 第 10 節）。被拒：WARN、退避；退避期內 PREPARE 暫停（READY_PAUSED：B 門交還一般開門、不擁有）。
     */
    private void commitReady(HomeSessionRecord row, Row state, SessionRecoveryState journal, CorridorPageManager pages, int now) {
        var sid = row.sessionUuid();
        var h = row.home();
        long opened = Math.max(server.getOverworld().getTime(), h.committedAtGameTime());
        long expires = Math.addExact(opened, PASSAGE_TICKS);
        var next = row.withHome(SessionState.PASSAGE_READY, new Home(h.selection(), h.committedAtGameTime(), opened, expires, h.crossed(), h.recoveryRequired(),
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
        state.destinationWait.end();
        state.stage = Stage.PASSAGE;
        state.checkWaiting = false;
        state.door = null;
        state.passable = false;
        LOGGER.info(LOG_MARKER, "{}通道已開啟（COLLAPSING→PASSAGE_READY，opened={} expires={}）：session={} chamber={}", trip(state), opened, expires, sid, row.chamberUuid());
        // 一般門列沒有 A 準備票，也不得借：HomeRootTickets 只看列的狀態，會放行它。
        if (!state.general && now - state.acquiredAt >= LEASE_TICKS - 1) renewLeaseAtBoundary(next, state, now);
        passable(next, state, now);
        if (state.general) tell(inside(next), CollapseService.MESSAGE_PASSAGE_OPENED);
        if (state.general) OutsideForecast.tell(server, () -> CollapseTarget.ofExplore(next), inside(next));
        for (var id : inside(next)) TripSounds.PASSAGE_OPENED.play(online(id));
    }

    /**
     * T6-5（T6-3 規格 M-1）：READY 在 A 準備票租期的最後一 tick（取得＋{@value #LEASE_TICKS}−1）提交時，{@code HomeRootTickets} 下一個 START tick 的 refresh 已看到租期到了，
     * 不會把票延到 expires，而是收回並排 200 tick 的 retry（實測：T6-5 green-wip1 的租期邊界案在取得＋201 看到 refs＝0），通道期間最多 200 tick 沒有 A 票而不能跨越。
     * 所以在提交成功的同一步換一張新票（{@code Lease.close()} 不排 retry，再 {@code acquire}；READY 且未到期時授權），下一個 refresh 就以 READY 且 FULL 把它延到 expires。
     * 只用 public 的 {@code acquire}／{@code close}；取不到時照 2.8 的規則在之後的 tick 重取（PASSAGE 期間可以重取）。
     */
    private void renewLeaseAtBoundary(HomeSessionRecord row, Row state, int now) {
        closeLease(row, state);
        var renewed = HomeRootTickets.acquire(server, row.sessionUuid(), row.rootAnchor(), HomeRootTickets.Purpose.HOME_PREPARE_PASSAGE);
        if (renewed.isPresent()) acquired(row, state, renewed.get(), now, "READY 在原票租期最後一 tick 提交，換新票讓它延到 expires");
        else LOGGER.info(LOG_MARKER, "回程 READY 在 A 準備票租期最後一 tick 提交，換票時取不到新票，之後的 tick 重取：session={} chamber={}", row.sessionUuid(), row.chamberUuid());
    }

    /**
     * PASSAGE_READY 的一個 tick（2.3 PASSAGE 列、6.2；spec §8 :209–220、§9.2 :268）。
     * <ol>
     * <li>開服集合內的 READY 不推進（HomeClosure 以 RESTART_CLOSED 收尾）；世界時間已到 expires 不推進、不跨越（交 HomeClosure 的 EXPIRED；被拒待重試的 SEALED 寫入在這時放棄、
     *     記 ERROR，{@link #abandonPending}）。</li>
     * <li>記下每位參與者這個 tick 在 B 的 local z（{@link #observe}；跨越只認上一個 tick 的觀察）。</li>
     * <li>SEALED(TRANSFER_RECOVERY_REQUIRED) 的寫入被拒待重試（{@link Row#pendingRecovery}），或 T6-6 的其他封存原因的寫入被拒待重試（{@link Row#pendingSeal}）：通道在記憶體內關閉，
     *     只依退避重試這筆寫入。</li>
     * <li>全員已跨越：不再推進，交 HomeClosure 的 ALL_CROSSED（T6-5 規格 M-5：比照 M5 的結束條件順序「全跨 → 到期 → 來源訊號」，B 的停止訊號不搶先）。</li>
     * <li>passable 量子膜套上之前每 tick 重試；A 準備票遺失或還沒 FULL 時照 2.8 探測重取（READY 而且 FULL 時由 {@code HomeRootTickets} 延到 expires）。</li>
     * <li>B 的物理訊號 LOW／INVALID：呼叫 {@link HomeClosure#onEntryStopped}（T4 :261；它在 guard 內重算訊號，相同才 mint ENTRY_STOPPED）。B 未載入：本 tick 不跨越。</li>
     * <li>B 權威（2.4）：持久錯配或其他來源的 AUTHORITY_UNREADABLE 當場封存（T6-6，{@link #seal}）；UNKNOWN 與技術等待（C-1）本 tick 不跨越、不加時、不封存。</li>
     * <li>跨越（{@link #cross}）。</li>
     * </ol>
     * 一般門列（M8 T10）同一個次序，但沒有 A 準備票；到期時當站權威已永久失效的，先封存（{@link #sealInsteadOfExpiry}）。
     */
    private void passage(HomeSessionRecord row, Row state, int now) {
        if (startupReady.contains(row.sessionUuid())) return;
        if (server.getOverworld().getTime() >= row.home().passageExpiresAtGameTime()) {
            if (state.general && sealInsteadOfExpiry(row, state, now)) return;
            abandonPending(row.sessionUuid(), state, "通道已到期，交回程終局 owner 以 EXPIRED 收尾");
            return;
        }
        if (state.stage != Stage.PASSAGE) {
            state.stage = Stage.PASSAGE;
            state.passable = false;
            state.passagePositions.clear();
        }
        var previous = observe(row, state, now);
        if (state.pendingRecovery != null) {
            retryRecovery(row, state, now);
            return;
        }
        if (state.pendingSeal != null) {
            retrySeal(row, state, now);
            return;
        }
        if (row.home().crossed().size() == row.participants().size()) return;
        if (!state.passable) passable(row, state, now);
        if (!state.general) leaseFull(row, state, now);
        var signal = entrySignal(row);
        if (signal == SourceSignal.LOW || signal == SourceSignal.INVALID) {
            state.wait.end();
            entryStopped(row, state, signal);
            return;
        }
        if (signal != SourceSignal.OK) {
            state.wait.end();
            return;
        }
        var check = entryCheck(row);
        technicalWait(row, state, now, check, "PASSAGE");
        // T6-6（設計稿 7.1、7.2；取代 T6-5 D6 的「只記 WARN、本 tick 不跨」）：PASSAGE 期間的持久錯配或其他來源的 AUTHORITY_UNREADABLE 當場封存（READY→SEALED）。
        var seal = sealReason(check, state.general);
        if (seal.isPresent()) {
            seal(row, state, seal.get(), check.status(), now);
            return;
        }
        if (check.status() != EntryStatus.VALID) return;
        cross(row, state, previous, now);
    }

    /**
     * 一般門列到期的那個 tick 起（M8 T11；T12 Step 0 依 T11 審查 PRODUCTION-01、02）：當站權威已永久失效時先封存，不讓 EXPIRED 先凍結。終局 owner 排在同一個 END tick 的後面，看到的已是
     * SEALED。若讓它先凍結 EXPIRED，要等當站恢復 VALID 才收得完，又不能再改封存，整座艙會一直被占用、沒有解除的路。次序見 {@link #expiryStep}：
     * <ul>
     * <li>已判出、寫入被拒而待重試的永久原因（{@link Row#pendingSeal}）：沿用它，不重判（設計稿原則 5），當站這時只是無法判斷也一樣。到期之後第一次寫不等退避，之後再被拒才依退避；
     *     退避期內不重寫，也不放棄。</li>
     * <li>否則重判：物理訊號 OK、權威是永久原因時封存。讀不到的不在這裡封存：開過通道的要等下次開服，EXPIRED 在當站恢復時就收得完。</li>
     * <li>傳送無法回滾的寫入還在重試時照舊放棄（{@link #abandonPending}，與 HOME 列相同）。</li>
     * </ul>
     * 到期時永久失效優先於全員已跨越（PRODUCTION-01，controller 決定不改次序，列入 T15 的限制表）：全跨、到期、當站紀錄永久失效同時成立時也先封存，已跨越的人也會收到「量子通道無法開啟，
     * 已封存。」。改走 ALL_CROSSED 的話，收尾核對要當站 VALID，會卡住、沒有原艙解除的路；封存之後有 v1.6 D 的解除路徑。
     * 回傳是否由封存處理：寫入被拒時留著待重試，終局 owner 若接著凍結 EXPIRED，交接時才放棄並記一則 ERROR。
     */
    private boolean sealInsteadOfExpiry(HomeSessionRecord row, Row state, int now) {
        switch (expiryStep(state.pendingRecovery != null, Optional.ofNullable(state.pendingSeal).map(PendingSeal::reason), state.expirySealTried, state.backoff.ready(now),
                entrySignal(row))) {
            case EXPIRE -> {
                return false;
            }
            case WAIT -> {
                releaseDoor(row, state, now);
                return true;
            }
            case RETRY -> {
                state.stage = Stage.PASSAGE;
                state.expirySealTried = true;
                seal(row, state, state.pendingSeal, now);
                return true;
            }
            case JUDGE -> { }
        }
        var check = entryCheck(row);
        var reason = sealReason(check, true).filter(SealCause::permanent);
        if (reason.isEmpty()) return false;
        state.stage = Stage.PASSAGE;
        state.expirySealTried = true;
        seal(row, state, reason.get(), check.status(), now);
        return true;
    }

    /** 一般門列到期之後這個 tick 的處置（{@link #expiryStep}）。 */
    enum ExpiryStep { EXPIRE, RETRY, WAIT, JUDGE }

    /**
     * 一般門列到期之後的分流，純函式（{@link #sealInsteadOfExpiry}）。{@code recovering}：傳送無法回滾的寫入待重試；{@code pending}：被拒而待重試的封存原因；{@code tried}：本 instance 在到期之後
     * 寫過封存；{@code backoffReady}：退避期外；{@code signal}：當站的物理訊號。
     */
    static ExpiryStep expiryStep(boolean recovering, Optional<SealCause> pending, boolean tried, boolean backoffReady, SourceSignal signal) {
        if (recovering) return ExpiryStep.EXPIRE;
        if (pending.filter(SealCause::permanent).isPresent()) return !tried || backoffReady ? ExpiryStep.RETRY : ExpiryStep.WAIT;
        return signal == SourceSignal.OK ? ExpiryStep.JUDGE : ExpiryStep.EXPIRE;
    }

    // ---- T6-5：跨越（設計稿 6.2；spec §8 :209–220） ----

    /**
     * 記下每位參與者這個 tick（{@code now}）的腳在 B 艙的 local z（B 的 frame；不在 exact B、或不是在線的 exact 玩家時移除），回傳上一個 tick（now−1）記下的值
     * （{@link PassageService#previousTick}：更舊的觀察不算，比照 M5 F5-1 fix round 1）。只讀世界、只寫記憶體。
     */
    private Map<UUID, Vec3d> observe(HomeSessionRecord row, Row state, int now) {
        var previous = PassageService.previousTick(state.passagePositions, now);
        var world = HomeClosure.exactEntry(server, row.entryEndpoint());
        var frame = frame(row);
        for (var person : row.participants()) {
            var id = person.playerUuid();
            var player = online(id);
            if (player != null && inWorld(player, world)) state.passagePositions.put(id, new PassageService.Observed(ChamberSpaceCoordinates.localPosition(frame, player.getPos()), now));
            else state.passagePositions.remove(id);
        }
        return previous;
    }

    /**
     * 逐一檢查參與者（凍結 cohort 的順序），M5 §10.3 的七個條件全部成立才跨越（{@link PassageService#crosses}；騎乘者、旁觀者、已跨者、不在 exact B 的人與非參與者都不傳）。
     * 對要跨的人在同一個 server-thread 步驟依序：重驗 A（{@link #rootAllowsCrossing}；不成立就本 tick 停止跨越）→ 冪等設定 A 的 latch（v1.6 A 事件 3）→ {@code moveToHome}。
     * MOVED 之後以新的 checked 列為之後的人的寫入前提；Crossed 沒有確認或進入 TRR 時本 tick 不再檢查其他參與者（spec §8 :219）。一般門列的判定相同，要跨的人改走
     * {@link #crossUniverse}，不碰 A。
     */
    private void cross(HomeSessionRecord row, Row state, Map<UUID, Vec3d> previous, int now) {
        var world = HomeClosure.exactEntry(server, row.entryEndpoint());
        if (world == null) return;
        var frame = frame(row);
        var journal = SessionRecoveryState.get(server);
        var current = row;
        for (var person : row.participants()) {
            var id = person.playerUuid();
            var player = online(id);
            boolean exact = player != null && player.isAlive();
            boolean inEntry = exact && inWorld(player, world);
            var candidate = PassageService.Candidate.builder()
                    .participant(true)
                    .alreadyCrossed(current.home().crossed().contains(id))
                    .exactOnlineAlive(exact)
                    .spectator(exact && player.isSpectator())
                    .inSourceWorld(inEntry)
                    .riding(exact && player.hasVehicle())
                    .occupiedElsewhere(!journal.participantsAvailable(List.of(id)))
                    .local(inEntry ? ChamberSpaceCoordinates.localPosition(frame, player.getPos()) : null)
                    .previousLocal(previous.get(id))
                    .build();
            if (PassageService.leftWithoutCrossing(candidate)) M7HomeFeedback.actionbar(player, M7HomeFeedback.Reason.NOT_CROSSED);
            if (!PassageService.crosses(candidate)) continue;
            if (state.general) {
                current = crossUniverse(current, state, player, now);
                if (current == null) return;
                continue;
            }
            if (!rootAllowsCrossing(current, state, now)) return;
            OriginDoors.latchRearm(server.getOverworld(), rootFrame(current), current.chamberUuid());
            var result = transfer(current, player);
            switch (result.outcome()) {
                case MOVED -> {
                    var next = commitCrossed(current, state, player);
                    // M7 T7-2（設計稿 8.1；spec §8 :221）：到達 A 的 title 排在 Crossed 的寫入之後，寫入的三種結果（確認、roll-forward 待確認、被拒）他都已在 A，都顯示
                    // （比照 M5 PassageService 的到達提示）。只有 MOVED 走到這裡。
                    M7HomeFeedback.title(player, M7HomeFeedback.Reason.HOME_ARRIVED);
                    if (next == null) return;
                    current = next;
                }
                case FAILED_RECOVERY_REQUIRED -> {
                    recoveryRequired(current, state, id, recoveryCause(id, result), now);
                    return;
                }
                case FAILED_ROLLED_BACK, REJECTED_BEFORE_MOVE -> transferFailed(current, state, player, result);
            }
        }
    }

    /**
     * 一般門列的跨越（M8 spec 5.1、5.3）：傳送到目的宇宙的同 XYZ、yaw、pitch 與速度（{@link UniverseCrossing}）。MOVED：寫入 Crossed，之後顯示到達 title（寫入的三種結果他都已在目的
     * 宇宙，都顯示）。沒有傳送或已回滾：仍在當站，通道開著，可以再試。無法回滾：與 HOME 列相同（{@link #recoveryRequired}）。回傳之後的人要用的列；這個 tick 不再檢查其他人時回 null。
     */
    private HomeSessionRecord crossUniverse(HomeSessionRecord current, Row state, ServerPlayerEntity player, int now) {
        return switch (crossing.cross(server, CollapseTarget.ofExplore(current), player)) {
            case UniverseCrossing.Crossing.NotAttempted refused -> {
                exploreTransferFailed(current, state, player, refused.cause(), "沒有傳送");
                yield current;
            }
            case UniverseCrossing.Crossing.Attempted attempted -> {
                var result = attempted.result();
                yield switch (result.outcome()) {
                    case MOVED -> {
                        var next = commitCrossed(current, state, player);
                        attempted.arrivalKey().ifPresent(key -> UniverseCrossing.showArrival(player, key));
                        yield next;
                    }
                    case FAILED_RECOVERY_REQUIRED -> {
                        recoveryRequired(current, state, player.getUuid(), recoveryCause(player.getUuid(), result), now);
                        yield null;
                    }
                    case FAILED_ROLLED_BACK, REJECTED_BEFORE_MOVE, RETURNED -> {
                        exploreTransferFailed(current, state, player, new IllegalStateException("跨越的傳送沒有完成，玩家仍在當站：" + result.outcome() + " decision=" + result.decision()
                                + " move=" + result.move().outcome() + " rollback=" + result.rollback().outcome()), "detail=" + result.detail());
                        yield current;
                    }
                };
            }
        };
    }

    /** 一般門列的傳送沒有完成、玩家仍在當站：依原因去重記 WARN（成功傳送時清除），每次都提示（D-30：「傳送失敗，你仍在投影艙。」）。 */
    private void exploreTransferFailed(HomeSessionRecord row, Row state, ServerPlayerEntity player, RuntimeException failure, String detail) {
        warn(row.sessionUuid(), state, TRANSFER, failure, null, "通道仍開著，可以在原期限內再試：玩家=" + player.getUuid() + " 位置=" + player.getPos() + " " + detail);
        M7HomeFeedback.actionbar(player, M7HomeFeedback.Reason.TRANSFER_FAILED);
    }

    /**
     * 每一位真正跨越之前重驗 A（spec §8 :209、§9.2 :259；設計稿 6.2 第 3.1 步）：{@code checkRoot(false)}＝READY（不查 A 電位、不用快取），而且 A 準備票活著、不是這個 tick 取的、
     * FULL（2.8）。UNKNOWN：本 tick 停止跨越，不加時、不釋票（去重 WARN）。原艙失效：通知 {@link HomeRootFence#onRootEvent}，停止跨越（之後列帶 StopReason，交 HomeClosure）。
     */
    private boolean rootAllowsCrossing(HomeSessionRecord row, Row state, int now) {
        var root = HomeEndpointAuthority.checkRoot(server, row.rootAnchor(), false);
        switch (root) {
            case READY -> state.warnings.remove(ROOT_UNKNOWN_CROSSING);
            case UNKNOWN, LOW -> {
                if (!root.name().equals(state.warnings.put(ROOT_UNKNOWN_CROSSING, root.name())))
                    LOGGER.warn(LOG_MARKER, "回程跨越前原艙核對是 {}：本 tick 停止跨越（不加時、不釋放 A 準備票），之後每次跨越前重驗：session={} chamber={}", root,
                            row.sessionUuid(), row.chamberUuid());
                return false;
            }
            case DISABLED, INVALID_STRUCTURE, DESTROYED, IDENTITY_MISMATCH -> {
                rootEvent(row, state, root);
                return false;
            }
        }
        return state.lease != null && state.acquiredAt != now && state.lease.full();
    }

    /** 以 passage 的政策（{@link PassageTransferPolicy#INSTANCE}）把玩家傳到 canonical A 的同 XYZ、yaw、pitch 與速度（{@link UniverseTransferService#moveToHome}；不經 catalog）。 */
    private HomeTransferResult transfer(HomeSessionRecord row, ServerPlayerEntity player) {
        var root = row.rootAnchor();
        var entry = row.entryEndpoint();
        var identity = new CanonicalHomeTarget.Identity(row.chamberUuid(), root.controllerPos(), root.facing(), RegistryKey.of(RegistryKeys.WORLD, entry.worldKey()),
                entry.universeId());
        return new UniverseTransferService(NO_BACKEND, transfers).moveToHome(player, new CanonicalHomeTarget(server, server.getOverworld(), identity),
                PassageTransferPolicy.INSTANCE);
    }

    /**
     * MOVED（spec §8 :219；T6-7 的 cut 點 {@code move-before-crossed}）：在這個 SID 的 session operation guard 內 checked（roll-forward）把他加入 Crossed（恰加一位、保序；
     * opened／expires 不變）。確認（COMMITTED）之後才存 playerdata；ROLL_FORWARD_PENDING 只收斂（之後的推進由 journal 的 roll-forward 守門擋下），被拒時記 WARN。
     * 回傳新的 checked 列；沒有確認時回 null（本 tick 不傳送其他人）。
     */
    HomeSessionRecord commitCrossed(HomeSessionRecord current, Row state, ServerPlayerEntity player) {
        var sid = current.sessionUuid();
        var id = player.getUuid();
        var h = current.home();
        state.warnings.remove(TRANSFER);
        LOGGER.info(LOG_MARKER, "{}參與者已穿過 B 的量子通道，傳送到{} 的同 XYZ、yaw、pitch 與速度：session={} chamber={} 玩家={} 位置={} yaw={} pitch={}", trip(state),
                state.general ? "目的宇宙 " + player.getServerWorld().getRegistryKey().getValue() : "原艙 A", sid,
                current.chamberUuid(), id, player.getPos(), player.getYaw(), player.getPitch());
        var crossed = new ArrayList<>(h.crossed());
        crossed.add(id);
        var next = current.withHome(SessionState.PASSAGE_READY, new Home(h.selection(), h.committedAtGameTime(), h.passageOpenedAtGameTime(), h.passageExpiresAtGameTime(),
                crossed, h.recoveryRequired(), h.stopReason(), h.stoppedAtGameTime(), h.closeIntent(), h.sealedReason()));
        var journal = SessionRecoveryState.get(server);
        String arrived = state.general ? "玩家已在目的宇宙" : "玩家已在 A";
        var result = CorridorPageManager.forServer(server).exclusiveOperation(sid, () -> settled(journal, current) ? journal.commitHomeRollForward(server, current, next) : null);
        if (result == null) {
            warn(sid, state, CROSSED_WRITE, new IllegalStateException("session operation guard 被占或列已改變，Crossed 沒有寫入"), null,
                    arrived + "，但 Crossed 沒有記下；通道之後依原期限結束：玩家=" + id);
            return null;
        }
        switch (result.status()) {
            case COMMITTED -> {
                state.warnings.remove(CROSSED_WRITE);
                dev.quantumchamber.exploration.ExplorationRecorder.homeCrossed(player, current, state.general);
                saveCrossedPlayerData(sid, state, player);
                return next;
            }
            case ROLL_FORWARD_PENDING -> {
                warn(sid, state, CROSSED_WRITE, result.failure().orElseThrow(), result.status().name(),
                        "Crossed 已依 current 生效；寫出由 recovery 帶退避重試，確認之前只收斂（不傳送其他參與者、不終局）：玩家=" + id);
                return null;
            }
            default -> {
                warn(sid, state, CROSSED_WRITE, result.failure().orElseThrow(), result.status().name(), arrived + "，但 Crossed 沒有記下；通道之後依原期限結束：玩家=" + id);
                return null;
            }
        }
    }

    /**
     * Crossed 確認（COMMITTED）之後立即存下這位玩家的 playerdata（比照 M5 {@code PassageService.saveCrossedPlayerData}，spec §8 :219、§10 :303；T6-7 的 cut 點
     * {@code crossed-before-player-save}／{@code move-and-save}）。先寫 journal、再寫 playerdata；失敗只記 WARN（依原因去重），不重試、不往外丟。
     */
    void saveCrossedPlayerData(UUID sid, Row state, ServerPlayerEntity player) {
        CollapseService.sideEffect(state.warnings, () -> state.warnings, sid, state.general ? "一般門旅程跨越之後的 playerdata 存檔" : PLAYER_DATA_SAVE,
                "不重試；他已在" + (state.general ? "目的宇宙" : " A") + "、Crossed 已確認，crash 時以最後一次存下的 playerdata 為準（spec §10 :303）：玩家=" + player.getUuid(),
                () -> ((PlayerManagerSaveInvoker) server.getPlayerManager()).quantumchamber$savePlayerData(player));
    }

    /**
     * FAILED_ROLLED_BACK、REJECTED_BEFORE_MOVE（spec §8 :220）：玩家仍在 B，通道仍開著、可以在原期限內再試；依原因去重記 WARN（成功傳送時清除）。M7 T7-2（設計稿 8.1）：
     * 每次失敗對這位玩家送 actionbar「傳送失敗，你仍在投影艙。」（比照 M5 的通道傳送失敗提示；不送到達 title）。
     */
    private void transferFailed(HomeSessionRecord row, Row state, ServerPlayerEntity player, HomeTransferResult result) {
        var failure = new IllegalStateException("回程跨越的傳送沒有完成，玩家仍在 B：" + result.outcome() + " decision=" + result.decision() + " move=" + result.move().outcome()
                + " rollback=" + result.rollback().outcome());
        warn(row.sessionUuid(), state, TRANSFER, failure, null, "通道仍開著，可以在原期限內再試：玩家=" + player.getUuid() + " 位置=" + player.getPos() + " detail=" + result.detail());
        M7HomeFeedback.actionbar(player, M7HomeFeedback.Reason.TRANSFER_FAILED);
    }

    /** FAILED_RECOVERY_REQUIRED 的 root cause：移動與回滾的實際證據（source、move、rollback、detail）。 */
    private static IllegalStateException recoveryCause(UUID player, HomeTransferResult result) {
        return new IllegalStateException("回程跨越的傳送無法回滾（FAILED_RECOVERY_REQUIRED）：玩家=" + player + " 的實際位置未確認，不再自動移動他、也不拉回；decision="
                + result.decision() + " source=" + result.source() + " move=" + result.move() + " rollback=" + result.rollback() + " detail=" + result.detail());
    }

    private static IllegalStateException recoveryCause(UUID player, UniverseTransferResult result) {
        return new IllegalStateException("一般門旅程跨越的傳送無法回滾（FAILED_RECOVERY_REQUIRED）：玩家=" + player + " 的實際位置未確認，不再自動移動他、也不拉回；decision="
                + result.decision() + " source=" + result.source() + " move=" + result.move() + " rollback=" + result.rollback() + " detail=" + result.detail());
    }

    /**
     * FAILED_RECOVERY_REQUIRED（spec §8 :220、§9.2 :265；plan :353）：guard 內 checked（roll-forward）PASSAGE_READY→SEALED(TRANSFER_RECOVERY_REQUIRED)，RecoveryRequired＝[他]
     * （保留 Crossed 與 timing）。不重送、不拉回這位玩家。
     * <ul>
     * <li>COMMITTED 與 ROLL_FORWARD_PENDING：交 {@link #sealCommitted}，當場進入 SEALED（釋放 A 準備票、B 門改為關門；T6-6 起 PENDING 也一樣，比照 M5 {@code sealCommitted}，
     *     T6-5 品質 M-2 的 controller 決定），並在拿到寫入結果之後才記每 instance 一則的管理員 ERROR（帶移動與回滾的證據與 {@link CollapseService#PERMANENT_RELEASE_HINT}；
     *     T6-5 規格 M-1：寫入之前不記「已進入 SEALED」）。</li>
     * <li>被拒，或寫入前核對（current＝flushed＝這一列、沒有待寫出）不成立而沒有執行（journal 沒有改變；防禦性，比照 M5 {@code PendingRecovery}；T6-6 fix1 起兩者字句分開）：另記每 instance 一則的
     *     管理員 ERROR「要進入 SEALED(TRANSFER_RECOVERY_REQUIRED)，但這筆寫入被拒／沒有執行」
     *     （比照 M5 {@code PassageService} 被拒時的專用 ERROR）；通道在記憶體內關閉（{@link Row#pendingRecovery}：不跨越、不擁有 B 門、B 門交還一般開門），依 per-SID 退避只重試
     *     這筆寫入（{@link #retryRecovery}）。待重試期間若根事件或到期先由回程終局 owner 收尾，這筆寫入放棄並記 ERROR（{@link #abandonPending}；已知限制，使用者 2026-11-30 裁示）。</li>
     * </ul>
     */
    private void recoveryRequired(HomeSessionRecord current, Row state, UUID player, IllegalStateException cause, int now) {
        var sid = current.sessionUuid();
        SealCause reason = state.general ? ExploreSeal.TRANSFER_RECOVERY_REQUIRED : Seal.TRANSFER_RECOVERY_REQUIRED;
        var next = sealedRow(current, reason, List.of(player));
        var journal = SessionRecoveryState.get(server);
        var result = CorridorPageManager.forServer(server).exclusiveOperation(sid, () -> settled(journal, current) ? journal.commitHomeRollForward(server, current, next) : null);
        if (result != null && result.status() != SessionRecoveryState.CommitResult.Status.REJECTED) {
            sealCommitted(next, state, reason, cause, result, now);
            return;
        }
        boolean first = state.pendingRecovery == null;
        state.pendingRecovery = new PassageService.PendingRecovery(player, cause);
        state.backoff.failed(now);
        // T6-6 fix1（品質 M-1）：result 為 null 是寫入前的核對（settled：current＝flushed＝這一列、沒有待寫出）不成立、沒有執行，不是 journal 拒絕（guard 被占時
        // exclusiveOperation 直接丟出，不會走到這裡）；字句照實分開。與 seal 不同，這裡仍記待重試：傳送無法回滾是一次性的事件，下一個 tick 不會再判出來，丟掉就失去證據。
        String outcome = result == null ? "這筆寫入沒有執行（寫入前核對 current＝flushed＝這一列、沒有待寫出不成立）" : "這筆寫入被拒";
        if (!state.recoveryRejectedReported) {
            state.recoveryRejectedReported = true;
            LOGGER.error(LOG_MARKER, trip(state) + "跨越的傳送無法回滾，要進入 SEALED(TRANSFER_RECOVERY_REQUIRED)，但" + outcome + "（journal 沒有改變，還沒有封存）：通道在記憶體內關閉（不跨越、"
                    + "B 門改為一般開門、不擁有），依 per-SID 退避只重試這筆寫入；需要管理員處理（不自動重送、不拉回這位玩家）：session={} chamber={} 玩家={}：{}", sid, current.chamberUuid(),
                    player, FailureText.describe(cause), cause);
        }
        warn(sid, state, RECOVERY_WRITE, result == null ? new IllegalStateException("寫入前核對 current＝flushed＝這一列、沒有待寫出不成立，沒有執行") : result.failure().orElseThrow(),
                result == null ? null : result.status().name(), "通道在記憶體內關閉（不跨越、B 門改為一般開門、不擁有），依 per-SID 退避只重試這筆寫入；" + state.backoff.delayTicks()
                        + " tick 後重試");
        if (first) {
            // 通道已關，一般門列用不到目的世界；HOME 列的 A 準備票照舊留著。
            if (state.general) destinations.release(sid);
            state.passable = false;
            state.door = null;
            state.releasing = true;
        }
        releaseDoor(current, state, now);
    }

    /** 被拒而待重試的 SEALED(TRANSFER_RECOVERY_REQUIRED) 寫入（{@link Row#pendingRecovery}）：退避期內只確保 B 門交還一般開門；期滿以同一位玩家、同一份證據重試。 */
    private void retryRecovery(HomeSessionRecord row, Row state, int now) {
        if (!state.backoff.ready(now)) {
            releaseDoor(row, state, now);
            return;
        }
        var pending = state.pendingRecovery;
        recoveryRequired(row, state, pending.player(), pending.cause(), now);
    }

    // ---- T6-6：永久封存與 AUTHORITY_UNREADABLE（設計稿 7.1–7.3、2.3 AU_RETRY 與 SEALED 列、2.5） ----

    /**
     * B 權威的判定（{@link #entryCheck}）對應的封存原因（設計稿 2.4 第 2、3 步、7.1、7.2），純函式：ENTRY_AUTHORITY_INVALID 與 AUTHORITY_CORRUPT 是永久原因；收斂與重判之後仍是
     * AUTHORITY_UNREADABLE、而且不是未確認的寫入（技術等待）時是 AUTHORITY_UNREADABLE（只在重啟之後重試）。VALID、UNKNOWN 與技術等待不封存。HOME 列是 {@link Seal}，一般門列
     * （{@code general}）是 {@link ExploreSeal}，兩者不互轉（M8 spec 7.1）。
     */
    static Optional<SealCause> sealReason(EntryCheck check, boolean general) {
        return switch (check.status()) {
            case ENTRY_AUTHORITY_INVALID -> Optional.of(general ? ExploreSeal.ENTRY_AUTHORITY_INVALID : Seal.ENTRY_AUTHORITY_INVALID);
            case AUTHORITY_CORRUPT -> Optional.of(general ? ExploreSeal.AUTHORITY_CORRUPT : Seal.AUTHORITY_CORRUPT);
            case AUTHORITY_UNREADABLE -> check.technicalWait() ? Optional.empty() : Optional.of(general ? ExploreSeal.AUTHORITY_UNREADABLE : Seal.AUTHORITY_UNREADABLE);
            case VALID, UNKNOWN -> Optional.empty();
        };
    }

    /** 只在重啟之後重試的原因（M8 spec 5.6）；HOME 列只有 AUTHORITY_UNREADABLE。 */
    private static boolean restartOnly(SealCause reason) { return reason instanceof ExploreSeal seal ? seal.restartOnly() : reason.unreadable(); }

    /** {@code row} 進入 SEALED 之後的列：原因依型別寫在 {@link Home} 或 {@link HomeSessionRecord.Explore}（M8 spec 7.1），保留 timing 與 Crossed。 */
    private static HomeSessionRecord sealedRow(HomeSessionRecord row, SealCause reason, List<UUID> recoveryRequired) {
        var h = row.home();
        return switch (reason) {
            case Seal seal -> row.withHome(SessionState.SEALED, new Home(h.selection(), h.committedAtGameTime(), h.passageOpenedAtGameTime(), h.passageExpiresAtGameTime(), h.crossed(),
                    recoveryRequired, h.stopReason(), h.stoppedAtGameTime(), h.closeIntent(), Optional.of(seal)));
            case ExploreSeal seal -> row.withExplore(SessionState.SEALED, new Home(h.selection(), h.committedAtGameTime(), h.passageOpenedAtGameTime(), h.passageExpiresAtGameTime(),
                    h.crossed(), recoveryRequired, h.stopReason(), h.stoppedAtGameTime(), h.closeIntent(), h.sealedReason()), row.explore().orElseThrow().withSealedReason(Optional.of(seal)));
        };
    }

    /**
     * 當站權威持續失效：以判定當下的狀態當證據，進入 SEALED（{@link #seal(HomeSessionRecord, Row, PendingSeal, int)}）。
     */
    private void seal(HomeSessionRecord current, Row state, SealCause reason, EntryStatus status, int now) {
        seal(current, state, new PendingSeal(reason, status, new IllegalStateException(trip(state) + " " + phase(current, state) + " 時 B 權威是 " + status
                + "（B 端點的身分紀錄、投影 ledger 或 catalog；物理訊號已 OK，未確認的寫入已收斂）")), now);
    }

    /** 封存當下的階段，只給 log：一般門列在 RESOLVE 失敗時還在 WAITING（HOME 列不會在那裡封存）；「留在這裡」的列一直是 WAITING。 */
    private static String phase(HomeSessionRecord row, Row state) {
        if (stays(row)) return SOURCE_PHASE;
        return row.home().passageOpenedAtGameTime() >= 0 ? "PASSAGE" : state.stage == Stage.WAITING ? "RESOLVE" : "PREPARE";
    }

    /**
     * 進入 SEALED 的寫入（設計稿 7.1、7.2；COLLAPSING 或 PASSAGE_READY→SEALED，roll-forward 類，只改 State 與封存原因，保留 timing 與 Crossed）。
     * 前置核對與寫入都在這個 SID 的 session operation guard 內，寫入前核 current＝flushed＝傳入的列（2.7）。
     * <ul>
     * <li>COMMITTED 與 ROLL_FORWARD_PENDING：交 {@link #sealCommitted}（同一步進入 SEALED：B 門關門、A 準備票或目的世界的票釋放、ERROR／WARN）。</li>
     * <li>被拒（7.3；journal 沒有改變）：記 {@link Row#pendingSeal}，依 per-SID 退避只重試這筆（{@link #retrySeal}，保留這次判定的原因）；期間暫停：票釋放、B 門交還一般開門、
     *     不擁有門。待重試期間若根事件或到期先由回程終局 owner 收尾，這筆放棄並記 ERROR（{@link #abandonPending}；已知限制，使用者 2026-11-30 裁示，不改 T4 檔）。一般門列到期時先經
     *     {@link #sealInsteadOfExpiry}：永久原因沿用這筆再寫，不放棄。</li>
     * <li>guard 被占或列已改變（回 null）：不動作，下一個 tick 重新判斷。</li>
     * </ul>
     */
    private void seal(HomeSessionRecord current, Row state, PendingSeal pending, int now) {
        var sid = current.sessionUuid();
        var reason = pending.reason();
        var next = sealedRow(current, reason, current.home().recoveryRequired());
        var journal = SessionRecoveryState.get(server);
        var result = CorridorPageManager.forServer(server).exclusiveOperation(sid, () -> settled(journal, current) ? journal.commitHomeRollForward(server, current, next) : null);
        if (result == null) return;
        state.destinationWait.end();
        if (result.status() != SessionRecoveryState.CommitResult.Status.REJECTED) {
            sealCommitted(next, state, reason, pending.cause(), result, now);
            return;
        }
        boolean first = state.pendingSeal == null;
        // RESOLVE 失敗時，以及「留在這裡」的列，都在 WAITING：沒有票，也不擁有門，不去動它。
        boolean resolving = state.stage == Stage.WAITING;
        state.pendingSeal = pending;
        state.backoff.failed(now);
        warn(sid, state, SEAL_WRITE, result.failure().orElseThrow(), result.status().name(), "這筆 SEALED(" + reason + ") 沒有落盤，列維持 " + current.state() + "；" + trip(state)
                + "暫停（" + (resolving ? "還沒有取票、不動 B 門" : ticket(state) + "釋放、B 門改為一般開門、不擁有") + "），依 per-SID 退避只重試這筆寫入，" + state.backoff.delayTicks() + " tick 後重試");
        if (first) {
            releasePreparation(current, state);
            state.checkWaiting = false;
            state.passable = false;
            state.door = null;
            if (!resolving) state.releasing = true;
            state.wait.end();
            LOGGER.info(LOG_MARKER, "{} {} 進入 SEALED({}) 的寫入被拒，暫停：{}，依退避只重試這筆寫入：session={} chamber={}", trip(state), phase(current, state), reason,
                    resolving ? "還沒有取票、不動 B 門" : ticket(state) + "已釋放、B 門改為一般開門、不擁有門", sid, current.chamberUuid());
        }
        releaseDoor(current, state, now);
    }

    /** 被拒而待重試的進入 SEALED 寫入（{@link Row#pendingSeal}）：退避期內只確保 B 門交還一般開門；期滿以同一個原因重試（比照 M5 {@code sealRetryDue}，不重跑判定）。 */
    private void retrySeal(HomeSessionRecord row, Row state, int now) {
        if (!state.backoff.ready(now)) {
            releaseDoor(row, state, now);
            return;
        }
        seal(row, state, state.pendingSeal, now);
    }

    /**
     * 進入 SEALED 的寫入沒有在前置檢查被拒（COMMITTED，或 ROLL_FORWARD_PENDING：current 已是 SEALED）之後的共同步驟（設計稿 7.1；T6-5 的 TRANSFER_RECOVERY_REQUIRED 也走這裡；
     * T6-7 的 cut 點 {@code sealed-unreadable} 是本方法的 RETURN）：
     * <ol>
     * <li>清掉待重試的寫入與退避；PENDING 時記 WARN（寫出由 recovery 帶退避重試，確認之前只收斂）。一般門列的退避比照 M5：每次可以重試的封存都延長，RESOLVE 成功才重設。</li>
     * <li>只在重啟之後重試的原因：本 instance 自己封存的不重試（2.5，{@link Row#restartRetryConsumed}）。重試的進入觀察重新開始：封存時已在 B 艙內的人不算觸發（比照 M5）。</li>
     * <li>T6-4 規格 M-3：同一步進入 SEALED（{@link #sealed}：A 準備票或目的世界的票釋放、B 門改為關門、門口有 entity 時一般開門，套上之前每 tick 重試），不留到下一個 tick：封存之後那一個 tick
     *     玩家照一般方式打開的門不會被關回去。B 來源票由 SSM 在列進入 SEALED 之後的 tick 釋放（2.6 第 2 點）。</li>
     * <li>log：HOME 列每 instance 依原因一則（{@link #sealedLog}）：永久原因是管理員 ERROR，帶 {@link CollapseService#PERMANENT_RELEASE_HINT}（v1.6 D 的解除路徑與「封存紀錄保留」）；
     *     AUTHORITY_UNREADABLE 是 WARN（可重試，只在重啟之後）。一般門列（{@link #exploreSealedLog}）的永久原因每 instance 一則 ERROR；其他是 WARN，依原因與 root cause 去重，
     *     RESOLVE 成功時清除。</li>
     * <li>一般門列另對在線的參與者顯示「量子通道無法開啟，已封存。」（M8 spec 5.6）。</li>
     * </ol>
     */
    void sealCommitted(HomeSessionRecord sealedRow, Row state, SealCause reason, RuntimeException cause, SessionRecoveryState.CommitResult result, int now) {
        var sid = sealedRow.sessionUuid();
        var what = reason.transferRecovery() ? RECOVERY_WRITE : SEAL_WRITE;
        state.pendingSeal = null;
        state.pendingRecovery = null;
        if (state.general) {
            if (!reason.permanent()) state.backoff.failed(now);
            state.resolved = false;
        } else {
            state.backoff.reset();
        }
        if (result.committed()) state.warnings.remove(what);
        else warn(sid, state, what, result.failure().orElseThrow(), result.status().name(), "SEALED 已依 current 生效（B 門照 SEALED 處理）；寫出由 recovery 帶退避重試，確認之前只收斂");
        if (restartOnly(reason)) state.restartRetryConsumed = true;
        state.retryEntry = new EntryWatch(false);
        // 1.3.3 S11：封存不算等待（沒有上限）；之後重試回到 WAITING 時等待重新計時。非永久原因另記一次自動重試的退避。
        state.tripWait.restart();
        if (!reason.permanent()) state.sealRetry.failed(now);
        // log 先記（它設 sealedReported），sealed() 的開服提醒才不會以「開服時的提醒」的字句取代進入時的 ERROR。
        switch (reason) {
            case ExploreSeal seal -> exploreSealedLog(sealedRow, state, seal, cause);
            case Seal seal -> sealedLog(sealedRow, state, seal, cause);
        }
        sealed(sealedRow, state, now);
        if (state.general) tell(sealedRow.participants().stream().map(SessionRecoveryRecord.Participant::playerUuid).toList(), CollapseService.MESSAGE_SEALED);
    }

    /**
     * 一般門列進入 SEALED 的 log（M8 spec 5.6）：永久原因是管理員 ERROR，每 instance 一則，帶解除路徑與目的地；其他是 WARN，依原因與 root cause 去重，RESOLVE 成功時清除
     * （比照 M5 {@code sealedLog}）。
     */
    private void exploreSealedLog(HomeSessionRecord row, Row state, ExploreSeal reason, RuntimeException cause) {
        var sid = row.sessionUuid();
        var destination = row.explore().orElseThrow().destination();
        if (reason.permanent()) {
            if (state.sealedReported) return;
            state.sealedReported = true;
            LOGGER.error(LOG_MARKER, "一般門旅程進入 SEALED({})，永久原因，需要管理員處理（不自動重試、不結案{}；B 門關上，任何玩家都可以照一般方式開門；" + CollapseService.PERMANENT_RELEASE_HINT
                    + "）：session={} chamber={} 階段={} 目的地={}：{}", reason, reason.transferRecovery() ? "；不自動重送、不拉回這位玩家：" + row.home().recoveryRequired().getFirst() : "", sid,
                    row.chamberUuid(), phase(row, state), destination, FailureText.describe(cause), cause);
            return;
        }
        if (!CollapseService.firstWarning(state.warnings, SEALED_LOG + reason, cause)) return;
        boolean opened = row.home().passageOpenedAtGameTime() >= 0;
        LOGGER.warn(LOG_MARKER, "一般門旅程進入 SEALED({})，可重試（{}）：session={} chamber={} 階段={} 目的地={}：{}", reason,
                opened ? "開過通道的不重開，下次開服由終局 owner 核對 B 恢復之後以 RESTART_CLOSED 收尾" : restartOnly(reason) ? "只在重啟之後重試，每個 server instance 一次"
                        : "原參與者由 B 艙外進入、而且在退避期之外時重試", sid, row.chamberUuid(), phase(row, state), destination, FailureText.describe(cause), cause);
    }

    /**
     * HOME 列進入 SEALED 的 log（{@link #sealCommitted}；比照 M5 {@code sealedLog}），每 instance 每個 SID 依原因一則：
     * <ul>
     * <li>TRANSFER_RECOVERY_REQUIRED：管理員 ERROR，帶移動與回滾的證據（{@code cause}）、RecoveryRequired 的那位玩家與解除路徑。</li>
     * <li>ENTRY_AUTHORITY_INVALID、AUTHORITY_CORRUPT：管理員 ERROR「需要管理員處理」，帶解除路徑與「封存紀錄保留在 journal，不歸檔、不刪除」（plan :563、v1.6 D）。</li>
     * <li>AUTHORITY_UNREADABLE：WARN（可重試，只在重啟之後、每個 server instance 一次；曾開膜的不重開，交回程終局 owner 的開服核對）。</li>
     * </ul>
     * 永久原因記過之後，開服時的提醒（{@link #sealed}）不再記（{@link Row#sealedReported}）。
     */
    private void sealedLog(HomeSessionRecord row, Row state, Seal reason, RuntimeException cause) {
        var sid = row.sessionUuid();
        var phase = row.home().passageOpenedAtGameTime() >= 0 ? "PASSAGE" : "PREPARE";
        switch (reason) {
            case TRANSFER_RECOVERY_REQUIRED -> {
                if (state.recoveryReported) return;
                state.recoveryReported = state.sealedReported = true;
                LOGGER.error(LOG_MARKER, "回程跨越的傳送無法回滾：回程進入 SEALED(TRANSFER_RECOVERY_REQUIRED)，永久原因，需要管理員處理（不自動重送、不拉回這位玩家；" + CollapseService.PERMANENT_RELEASE_HINT
                        + "）：session={} chamber={} 玩家={}：{}", sid, row.chamberUuid(), row.home().recoveryRequired().getFirst(), FailureText.describe(cause), cause);
            }
            case ENTRY_AUTHORITY_INVALID, AUTHORITY_CORRUPT -> {
                if (state.sealedReported) return;
                state.sealedReported = true;
                LOGGER.error(LOG_MARKER, "回程進入 SEALED({})，永久原因，需要管理員處理（B 端點的身分紀錄、投影 ledger 或 catalog 錯配或損壞，不猜另一個端點；不自動重試、不結案，"
                        + "B 門關上，任何玩家都可以照一般方式開門；" + CollapseService.PERMANENT_RELEASE_HINT + "）：session={} chamber={} 階段={}：{}", reason, sid, row.chamberUuid(), phase,
                        FailureText.describe(cause), cause);
            }
            case AUTHORITY_UNREADABLE -> {
                if (!CollapseService.firstWarning(state.warnings, "回程進入 SEALED(AUTHORITY_UNREADABLE)", cause)) return;
                LOGGER.warn(LOG_MARKER, "回程進入 SEALED(AUTHORITY_UNREADABLE)，可重試（只在重啟之後重試，每個 server instance 一次：沒開過通道的由原參與者進入 B 艙觸發、B 權威 VALID 時回到 "
                        + "COLLAPSING；開過通道的不重開，重啟之後由回程終局 owner 核對 B 恢復再以 RESTART_CLOSED 收尾，保留原 timing 與 Crossed）：session={} chamber={} 階段={}：{}", sid,
                        row.chamberUuid(), phase, FailureText.describe(cause), cause);
            }
        }
    }

    /**
     * 待重試的 SEALED 寫入（{@link Row#pendingRecovery}、{@link Row#pendingSeal}）在確認之前，回程已交給回程終局 owner（根事件或其他原因的 CloseIntent／StopReason）、通道已到期，
     * 或列已被回程終局 owner 收尾移除（例如原艙停用防線在本類之後的同一個 END tick latch，回程終局 owner 當場收尾；{@link #retainAll} 時發現）：放棄這筆寫入，記一則管理員 ERROR
     * （T6-5 規格 M-1）——這個原因沒有落盤，證據只剩 log，收尾的收據不帶它（已知限制，使用者 2026-11-30 裁示「記為已知限制（建議）」，不改 T4 檔）。沒有待重試的寫入時不做任何事。
     * chamber 取簿記記下的（{@link Row#chamber}，T6-6 fix1 品質 M-1：列已移除時也有）。字句依原因分開（fix1 規格 M-3）：AUTHORITY_UNREADABLE 是可重試原因，不寫「永久原因」。
     */
    private static void abandonPending(UUID sid, Row state, String why) {
        var chamber = state.chamber;
        if (state.pendingRecovery != null) {
            LOGGER.error(LOG_MARKER, "{} SEALED(TRANSFER_RECOVERY_REQUIRED) 的寫入被拒之後一直沒有確認，{}：這筆永久原因沒有落盤（已知限制：證據只剩這則與先前的 ERROR log，收據不帶 "
                    + "RecoveryRequired），需要管理員處理：session={} chamber={} 玩家={}：{}", trip(state), why, sid, chamber, state.pendingRecovery.player(),
                    FailureText.describe(state.pendingRecovery.cause()));
        }
        var seal = state.pendingSeal;
        if (seal != null) {
            var evidence = seal.status() == null ? "原因是 " + FailureText.describe(seal.cause()) : "B 權威當時是 " + seal.status();
            if (seal.reason().permanent()) {
                LOGGER.error(LOG_MARKER, "{} SEALED({}) 的寫入被拒之後一直沒有確認，{}：這筆永久原因沒有落盤（已知限制：證據只剩這則 log 與先前的 WARN，{}），需要管理員處理：session={} chamber={}",
                        trip(state), seal.reason(), why, evidence, sid, chamber);
            } else {
                LOGGER.error(LOG_MARKER, "{} SEALED({}) 的寫入被拒之後一直沒有確認，{}：這筆 SEALED({})（{}）沒有落盤（已知限制：證據只剩這則 log 與先前的 WARN，{}）：session={} chamber={}", trip(state),
                        seal.reason(), why, seal.reason(), restartOnly(seal.reason()) ? "可重試，只在重啟之後" : "可重試", evidence, sid, chamber);
            }
        }
        state.pendingRecovery = null;
        state.pendingSeal = null;
    }

    /**
     * 這筆封存在這個 tick 可不可以重試，純函式。永久原因不重試；開過通道的不重開（終局 owner 開服核對 B 恢復之後以 RESTART_CLOSED 收尾）。只在重啟之後重試的原因（HOME 列的
     * AUTHORITY_UNREADABLE，設計稿 2.3 AU_RETRY；spec §9.2 :264、:269；plan :357；一般門列另有 MATERIALIZE_FAILED）：開服當下就在 journal、本 instance 還沒驗證過，而且不是
     * 本 instance 自己封存的才可以。一般門列的其他原因隨時可以（M8 spec 5.6）。
     */
    static boolean retryAllowed(SealCause reason, boolean opened, boolean startup, boolean restartRetryConsumed) {
        return !reason.permanent() && !opened && (!restartOnly(reason) || startup && !restartRetryConsumed);
    }

    /** 封存的重試觸發成立之後，依 B 權威的處置（{@link #retryEntry}）。 */
    enum RetryEntry { COMMIT, WAIT, REFUSE }

    /**
     * 重試觸發成立之後的 B 權威分流（純函式）。技術等待（UNKNOWN，或只是有未確認的寫入）：不提交、不消耗這次觸發。HOME 列要 VALID 才提交，其他算用掉本 instance 的這次驗證
     * （T6-6 fix1 規格 M-2）。一般門列（{@code general}）持續失效也提交，由 PREPARE 改封成永久原因，才有解除的路（M8 spec D-33）。
     */
    static RetryEntry retryEntry(boolean general, EntryStatus status, boolean technicalWait) {
        if (dormantEntry(status, technicalWait) == DormantEntry.WAIT) return RetryEntry.WAIT;
        return general || status == EntryStatus.VALID ? RetryEntry.COMMIT : RetryEntry.REFUSE;
    }

    /**
     * 封存的重試（{@link #retryAllowed}）：原參與者由 B 艙外進入 B 艙內的邊緣（開服之後第一次觀察到在艙內也算），B 的物理訊號 OK、退避期外，再依當次 B 權威（{@link #retryEntry}）
     * 在 guard 內 checked restore SEALED→COLLAPSING（只清封存原因）。B 還沒載入，或 B 權威是技術等待時不提交、不消耗觸發。HOME 列在持久錯配或仍讀不到時（T6-6 fix1，規格 M-2）用掉
     * 本 instance 的這次驗證（{@link Row#restartRetryConsumed}）、記一次 WARN，維持 SEALED(AUTHORITY_UNREADABLE)，下一個 instance 再判斷。提交成功之後，只在重啟之後重試的原因記
     * {@link Row#restartRetryConsumed}；請 SSM 登記 B 來源票的 owner（2.6），PREPARE 的閘門第一次以位準評估（比照 M5 {@code retrySealed} 的 {@code resetGate}）。提交被拒時退避，
     * 之後的邊緣再試。
     */
    private void retrySealed(HomeSessionRecord row, Row state, SealCause reason, int now) {
        var sid = row.sessionUuid();
        var h = row.home();
        boolean startup = startupHome.contains(sid);
        if (!retryAllowed(reason, h.passageOpenedAtGameTime() >= 0, startup, state.restartRetryConsumed)) return;
        var journal = SessionRecoveryState.get(server);
        if (state.retryEntry == null) state.retryEntry = new EntryWatch(startup);
        var watch = state.retryEntry;
        var insideNow = inside(row);
        var entered = watch.observe(insideNow).stream().filter(player -> journal.participantsAvailable(List.of(player))).toList();
        // 1.3.3 S11：沒有邊緣時，有可用的原參與者在艙內、而且在自動重試的退避期之外也觸發（不必走出去再走進來）；之後的條件與 per-SID 退避相同。
        if (entered.isEmpty() && !(state.sealRetry.ready(now) && insideNow.stream().anyMatch(player -> journal.participantsAvailable(List.of(player))))) return;
        var signal = entrySignal(row);
        if (signal == SourceSignal.NOT_LOADED) {
            watch.forget(entered);
            return;
        }
        if (signal != SourceSignal.OK) return;
        if (!state.backoff.ready(now)) return;
        var check = entryCheck(row);
        switch (retryEntry(state.general, check.status(), check.technicalWait())) {
            case WAIT -> {
                watch.forget(entered);
                return;
            }
            case REFUSE -> {
                // T6-6 fix1（規格 M-2；spec §9.2 :269「每instance一次驗證」、比照 M5 的一次重試）：持久錯配或仍讀不到也算用掉本 instance 的這次驗證。
                state.restartRetryConsumed = true;
                if (!check.status().name().equals(state.warnings.put(UNREADABLE_RETRY_REFUSED, check.status().name())))
                    LOGGER.warn(LOG_MARKER, "SEALED(AUTHORITY_UNREADABLE) 的重試：B 權威是 {}，不回到 COLLAPSING、維持封存；本 server instance 不再重試，下一個 instance 開服之後再判斷："
                            + "session={} chamber={}", check.status(), sid, row.chamberUuid());
                return;
            }
            case COMMIT -> state.warnings.remove(UNREADABLE_RETRY_REFUSED);
        }
        reopen(row, state, reason, now, "退避期過後、下一次原參與者由 B 艙外進入時重試");
    }

    /**
     * 「留在這裡」的列 SEALED(AUTHORITY_UNREADABLE) 的重試（M8 spec 5.2）：次數（{@link #retryAllowed}）與當站權威的分流（{@link #retryEntry}，D-33）和其他一般門列相同，但和重做一樣
     * 不等人進艙、不要求供電：當站已載入、結構合法、在退避期外就評估。技術等待時不提交，也不算用掉這次。
     */
    private void retrySource(HomeSessionRecord row, Row state, SealCause reason, int now) {
        if (!retryAllowed(reason, row.home().passageOpenedAtGameTime() >= 0, startupHome.contains(row.sessionUuid()), state.restartRetryConsumed)
                || !standing(entrySignal(row)) || !state.backoff.ready(now)) return;
        var check = entryCheck(row);
        if (retryEntry(state.general, check.status(), check.technicalWait()) == RetryEntry.COMMIT) reopen(row, state, reason, now, "退避期過後重試");
    }

    /** 重試的提交：checked SEALED→COLLAPSING 與之後的簿記（見 {@link #retrySealed}）。{@code later} 是提交被拒之後的下一次時機。 */
    private void reopen(HomeSessionRecord row, Row state, SealCause reason, int now, String later) {
        var sid = row.sessionUuid();
        var h = row.home();
        var journal = SessionRecoveryState.get(server);
        var next = state.general ? row.withExplore(SessionState.COLLAPSING, h, row.explore().orElseThrow().withSealedReason(Optional.empty()))
                : row.withHome(SessionState.COLLAPSING, new Home(h.selection(), h.committedAtGameTime(), h.passageOpenedAtGameTime(), h.passageExpiresAtGameTime(), h.crossed(),
                        h.recoveryRequired(), h.stopReason(), h.stoppedAtGameTime(), h.closeIntent(), Optional.empty()));
        var result = CorridorPageManager.forServer(server).exclusiveOperation(sid, () -> settled(journal, row) ? journal.commitHomeRestore(server, row, next) : null);
        if (result == null) return;
        var what = "SEALED(" + reason + ") 的重試";
        if (!result.committed()) {
            warn(sid, state, what, result.failure().orElseThrow(), result.status().name(), later);
            state.backoff.failed(now);
            return;
        }
        state.warnings.remove(what);
        // 回程列在這裡重設退避。一般門列的退避由 RESOLVE 成功重設（比照 M5），目的端連續失敗才會加倍；「留在這裡」的列沒有 RESOLVE，重試被拒時加倍的退避會延續到收尾
        // （仍受 200→12000 的上限），在列移除、簿記丟棄時才清除。
        if (!state.general) state.backoff.reset();
        if (restartOnly(reason)) state.restartRetryConsumed = true;
        state.retryEntry = null;
        state.entry = null;
        state.stage = Stage.NONE;
        // 還沒套上的關門作廢。一般門列要先做 RESOLVE，不一定馬上進 PREPARE，所以門若還帶著量子膜，先交還一般開門（比照 M5 H9）。
        state.releasing = state.general && state.sealing && ChamberPowerCoordinator.doorHasMembrane(HomeClosure.exactEntry(server, row.entryEndpoint()), frame(row));
        state.sealing = false;
        state.door = null;
        CollapseService.sideEffect(state.warnings, () -> state.warnings, sid, ADOPT, "本 server instance 不重試，開服接手時依 checked 列重新登記",
                () -> sessions().adoptHomeSource(server, next));
        LOGGER.info(LOG_MARKER, "SEALED({}) 重試{}：SEALED→COLLAPSING，重新準備{}：session={} chamber={}", reason, restartOnly(reason) ? "（本 server instance 唯一一次）" : "", trip(state), sid,
                row.chamberUuid());
    }

    /**
     * READY 期間 B 的物理訊號 LOW（斷電）或 INVALID（結構失效）：呼叫 {@link HomeClosure#onEntryStopped}（T4 :261；plan :355）。它在 guard 內重算 B 當下的訊號，與傳入的相同才
     * mint ENTRY_STOPPED、交接收尾；之後列帶 CloseIntent，HomePassage 交回程終局 owner。
     */
    private void entryStopped(HomeSessionRecord row, Row state, SourceSignal signal) {
        var stop = signal == SourceSignal.LOW ? HomeClosure.EntrySignal.LOW : HomeClosure.EntrySignal.INVALID;
        HomeClosure.onEntryStopped(server, row, HomeClosure.exactEntry(server, row.entryEndpoint()), stop, server.getOverworld().getTime());
        if (state.entryStopLogged) return;
        state.entryStopLogged = true;
        LOGGER.info(LOG_MARKER, "{}通道期間 B 的訊號是 {}：已交回程終局 owner 的 B 停止訊號入口（ENTRY_STOPPED）：session={} chamber={}", trip(state), stop, row.sessionUuid(),
                row.chamberUuid());
    }

    /** A 的艙體 frame（RootAnchor 的 Controller 位置與朝向）。 */
    private static ChamberFrame rootFrame(HomeSessionRecord row) {
        return new ChamberFrame(row.rootAnchor().controllerPos(), row.rootAnchor().facing());
    }

    /** {@code id} 在線的玩家 instance（不在線或已移除時為 null）。 */
    private ServerPlayerEntity online(UUID id) {
        var player = server.getPlayerManager().getPlayer(id);
        return player != null && !player.isRemoved() ? player : null;
    }

    /** {@code player} 位在 exact 的 {@code world} instance（他所在的世界就是它，而且它依 UUID 找到的 entity 就是他；{@code world} 為 null 時為假）。 */
    private static boolean inWorld(ServerPlayerEntity player, ServerWorld world) {
        return world != null && player.getServerWorld() == world && world.getEntity(player.getUuid()) == player;
    }

    /** passable 量子膜（READY 提交成功之後；spec §8 :211）：套上時記 INFO，還沒套上時下一個 tick 再試。 */
    private void passable(HomeSessionRecord row, Row state, int now) {
        var world = HomeClosure.exactEntry(server, row.entryEndpoint());
        if (world == null) return;
        var frame = frame(row);
        if (applyDoor(row, state, world, frame, ChamberDoorService.DoorState.passable(frame.outwardFacing()), OriginDoors.DoorGoal.PASSABLE, now) == null) return;
        state.passable = true;
        LOGGER.info(LOG_MARKER, "{}通道：B 門已改為 passable 量子膜：session={} chamber={}", trip(state), row.sessionUuid(), row.chamberUuid());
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
        LOGGER.info(LOG_MARKER, "{} PREPARE：B 門{}（這一段 PREPARE 只記一次）：session={} chamber={}", trip(state), sealed ? "套用 sealed 量子膜（有碰撞，不能穿過）"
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
     * 開服之後第一次觀察到 B 載入（第 3 節）：開服集合內、已清理而本 SID 不擁有（WAITING）的 COLLAPSING，B 門帶著量子膜時交還一般開門（一次）。SEALED 的關門見
     * {@link #startupSealedDoor}（T6-6）。M9 T13（spec 4.5、[D-12]）：改門之前先核門權威（{@link #doorAuthority}：這一列的艙要是 Entry 那座外殼目前的擁有者）；沒有門權威時不改門。
     */
    private void startupDoor(HomeSessionRecord row, Row state) {
        if (state.startupDoorChecked || !startupHome.contains(row.sessionUuid())) return;
        var world = HomeClosure.exactEntry(server, row.entryEndpoint());
        var frame = frame(row);
        if (world == null || !CollapseService.neighborhoodLoaded(world, frame)) return;
        state.startupDoorChecked = true;
        if (!doorAuthority(row, state)) return;
        if (!ChamberPowerCoordinator.doorHasMembrane(world, frame)) return;
        state.releasing = true;
        LOGGER.info(LOG_MARKER, "開服之後第一次觀察到 B 載入：{}還沒進 PREPARE，B 門的量子膜改為一般開門：session={} chamber={}", trip(state), row.sessionUuid(),
                row.chamberUuid());
    }

    /**
     * M9 T13（spec 4.5、[D-12]）：這一列對 Entry 那座外殼有沒有門權威（{@link SiteOwnership}：只有那個位置目前的擁有者的列有；擁有者讀不到時照舊有）。原地重建的新艙接管舊外殼之後，
     * 被接管的舊艙的列（只剩永久封存）對那座外殼不做任何門的動作：開服的門正規化與封存關門、進入 SEALED 的關門，以及 PREPARE／PASSAGE 的門（{@link #applyDoor}）。
     * M9 T14 Step 0（T13 品質 M-5）：log 交給 {@link SiteOwnership#logDenied}：SEALED 的列每個 SID 一則 INFO（同 M9 T13）；不是 SEALED 的列被拒是不變量被違反，每個 SID 一則 WARN。
     */
    private boolean doorAuthority(HomeSessionRecord row, Row state) {
        if (SiteOwnership.admits(server, row)) return true;
        SiteOwnership.logDenied(row, trip(state), state.notOwnerLogged);
        return false;
    }

    /**
     * 套用 B 門（{@link ChamberDoorService#applyTarget}）：簿記在 {@link Row#door}（只當簿記用的 {@link OriginDoors.PendingDoor}），結果交 {@link OriginDoors#applyOutcome}／
     * {@link OriginDoors#applyFailure}（依原因去重 WARN、必要時退避；T6-4 起字句標示是回程的 B 門，{@link OriginDoors.PendingDoor#entry}）。套上（APPLIED 或 UNCHANGED）時回傳結果，
     * 還沒套上時回 null。
     */
    private ChamberDoorService.ApplyResult.Outcome applyDoor(HomeSessionRecord row, Row state, ServerWorld world, ChamberFrame frame, ChamberDoorService.DoorState target,
            OriginDoors.DoorGoal goal, int now) {
        if (!doorAuthority(row, state)) return null;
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
     * 本 SID 的記憶體狀態擁有 B 門（2.3 擁有期間：PREPARE 而且不在暫停，或 PASSAGE）。暫停：隔離中交還過門（{@link Row#paused}）、提交 PASSAGE_READY 被拒之後的退避期內
     * （{@link #readyPaused}；T6-3 品質 M-1：比照 M5 依時間判斷，不是旗標），或 T6-6 起進入 SEALED 的寫入被拒待重試（{@link Row#pendingSeal}；spec :455，T6-4 規格 M-2 封存的一半）。
     */
    private static boolean owns(Row state, int now) {
        return !state.paused && state.pendingSeal == null && (state.stage == Stage.PREPARE && !readyPaused(state, now) || state.stage == Stage.PASSAGE);
    }

    /** READY_PAUSED（2.3 READY 提交被拒）：被拒過、還沒恢復，而且仍在退避期內（比照 M5 {@code readyPaused(now)}；{@link Row#readyPaused} 跨過 {@link #leavePrepare} 保留）。 */
    private static boolean readyPaused(Row state, int now) {
        return state.readyPaused && !state.backoff.ready(now);
    }

    /**
     * T6-4：回程 B 門攔截的擁有期間（v1.6 B :450–454；設計稿 2.3 末段、第 4 節）。{@code row} 是 {@link OriginDoors#door} 依 exact Entry 查到的 flushed HOME 列。只讀本類的記憶體
     * 與 journal，不寫入、不持 guard；這個 SID 沒有 per-SID 狀態（HomePassage 沒有推進過它）時是 false。
     * <ul>
     * <li>列本身：已選 HOME 門，或前往另一個宇宙的一般門（M8 spec D-15；「留在這裡」不開通道、不擁有門）、CloseIntent＝NONE、沒有 StopReason、沒有隔離；COLLAPSING 已清理，或 PASSAGE_READY、不在開服集合、世界時間 &lt; expires。</li>
     * <li>記憶體：COLLAPSING 時是 PREPARE（含 A 預載、HOME_CHECK_WAIT、B 的 PREPARE 膜），PASSAGE_READY 時是 PASSAGE；都不在暫停（隔離、READY 被拒之後的退避、
     *     SEALED(TRANSFER_RECOVERY_REQUIRED) 的寫入被拒待重試、T6-6 起其他原因進入 SEALED 的寫入被拒待重試）。
     *     WAITING（B 斷電等待）、RETURNING、DORMANT、SEALED 都在期間外。</li>
     * </ul>
     */
    boolean owns(HomeSessionRecord row) {
        var sid = row.sessionUuid();
        var state = rows.get(sid);
        if (state == null) return false;
        var h = row.home();
        boolean travels = row.homeSelected() || row.explore().filter(explore -> explore.destination() instanceof Destination.Universe).isPresent();
        if (!travels || !(h.closeIntent() instanceof None) || h.stopReason().isPresent()
                || SessionRecoveryState.get(server).quarantinedSessions().contains(sid)) return false;
        int now = server.getTicks();
        return switch (row.state()) {
            case COLLAPSING -> cleaned(row) && state.stage == Stage.PREPARE && owns(state, now);
            // T6-5（T6-4 規格 M-2 跨越的一半）：SEALED(TRANSFER_RECOVERY_REQUIRED) 的寫入被拒待重試時暫停，不擁有門（spec :455）。
            case PASSAGE_READY -> state.stage == Stage.PASSAGE && owns(state, now) && state.pendingRecovery == null && !startupReady.contains(sid)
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
     * 列已是 SEALED（T6-4 第 3 節「HomePassage 自己封存（任何原因）」、7.1；T6-6 的 2.3 SEALED 列、2.5）。
     * <ul>
     * <li>上一次推進時本 SID 在 PREPARE 或 PASSAGE，或是一般門列在 WAITING（{@link #sealedDoor}；HomePassage 自己封存時由 {@link #sealCommitted} 在寫入的同一步呼叫，fixture 等其他來源的
     *     SEALED 在下一次推進）：進入 SEALED，釋放 A 準備票或目的世界的票，B 門改為關門（門口有 entity 時一般開門，{@code OriginDoors.sealedDoor}），套上之前每 tick 重試；玩家照一般方式用門就取消（{@link #cancelSealedClose}）。</li>
     * <li>開服當下就在 journal、永久原因、本 instance 沒有自己封存過：每 instance 一則開服時的提醒（ERROR，帶解除路徑，2.5；比照 M5 {@code remindAtStartup}。M9 T13 起，這一列的艙
     *     已拆除時改記 INFO，{@link #remindAtStartup}）。</li>
     * <li>開服之後第一次觀察到 B 載入（第 3 節）：B 門帶著量子膜時改套進入 SEALED 的關門（一次）。</li>
     * <li>不是永久原因的依類別重試（{@link #retrySealed}；「留在這裡」的列是 {@link #retrySource}）：HOME 列只有 AUTHORITY_UNREADABLE，每 instance 一次。永久原因不重試、不結案（spec §9.2 :263、:269）。</li>
     * </ul>
     */
    private void sealed(HomeSessionRecord row, Row state, int now) {
        var reason = row.sealCause().orElseThrow();
        if (reason.permanent()) remindAtStartup(row, state, reason);
        startupSealedDoor(row, state);
        sealedDoor(row, state, now);
        if (reason.permanent()) return;
        if (stays(row)) retrySource(row, state, reason, now); else retrySealed(row, state, reason, now);
    }

    /**
     * 開服時的提醒（2.5；比照 M5 {@code remindAtStartup}）：開服集合內的永久原因 SEALED、本 instance 沒有記過進入時的 ERROR 或提醒時，記一則 ERROR（字句與進入時的不同）。
     * M9 T13（spec 4.7、[D-13]）：這一列的艙已拆除（{@link SealReminder}）時改記一則 INFO，說明只是保留的紀錄。
     */
    private void remindAtStartup(HomeSessionRecord row, Row state, SealCause reason) {
        if (state.sealedReported || !startupHome.contains(row.sessionUuid())) return;
        state.sealedReported = true;
        if (SealReminder.destroyed(server, row.chamberUuid())) {
            LOGGER.info(LOG_MARKER, SealReminder.destroyedMessage(trip(state)) + "：session={} chamber={}", reason, row.sessionUuid(), row.chamberUuid());
            return;
        }
        LOGGER.error(LOG_MARKER, "開服時的提醒：{}仍是 SEALED({})，永久原因，需要管理員處理（不自動重試、不結案；B 門關上，任何玩家都可以照一般方式開門；" + CollapseService.PERMANENT_RELEASE_HINT
                + "；每個 server instance 提醒一次）：session={} chamber={}", trip(state), reason, row.sessionUuid(), row.chamberUuid());
    }

    /**
     * 開服之後第一次觀察到 B 載入（第 3 節）：開服集合內的 SEALED，B 門帶著量子膜時改套進入 SEALED 的關門（{@link Row#sealing}；只做一次）。M9 T13（spec 4.5、[D-12]）：先核門權威
     * （{@link #doorAuthority}）；被接管的舊艙的列沒有門權威，不改門。
     */
    private void startupSealedDoor(HomeSessionRecord row, Row state) {
        if (state.startupDoorChecked || !startupHome.contains(row.sessionUuid())) return;
        var world = HomeClosure.exactEntry(server, row.entryEndpoint());
        var frame = frame(row);
        if (world == null || !CollapseService.neighborhoodLoaded(world, frame)) return;
        state.startupDoorChecked = true;
        if (!doorAuthority(row, state)) return;
        if (!ChamberPowerCoordinator.doorHasMembrane(world, frame)) return;
        state.sealing = true;
        state.door = null;
        LOGGER.info(LOG_MARKER, "開服之後第一次觀察到 B 載入：{}是 SEALED，B 門的量子膜改套進入 SEALED 的關門：session={} chamber={}", trip(state), row.sessionUuid(), row.chamberUuid());
    }

    /**
     * 進入 SEALED（上一次推進時本 SID 在 PREPARE 或 PASSAGE；一般門列在 RESOLVE 失敗時，以及「留在這裡」的列，是 WAITING，比照 M5 也關門）與進入 SEALED 的關門（{@link #sealed} 的第 1 款）。
     */
    private void sealedDoor(HomeSessionRecord row, Row state, int now) {
        if (state.stage == Stage.PREPARE || state.stage == Stage.PASSAGE || state.general && state.stage == Stage.WAITING) {
            releasePreparation(row, state);
            state.stage = Stage.SEALED;
            state.sealing = true;
            state.door = null;
            state.releasing = false;
            state.passable = false;
            state.checkWaiting = false;
            state.readyPaused = false;
            state.wait.end();
            LOGGER.info(LOG_MARKER, "{}進入 SEALED（{}）：{}已釋放，B 門改為關門（門口有 entity 時一般開門），套上之前每 tick 重試；玩家照一般方式用門即取消：session={} chamber={}", trip(state),
                    row.sealCause().map(SealCause::name).orElse("?"), ticket(state), row.sessionUuid(), row.chamberUuid());
        }
        if (!state.sealing) return;
        if (!doorAuthority(row, state)) {
            // M9 T13（spec 4.5）：外殼已由原地重建的新艙接管，這一列不再關那扇門；放棄待套用的關門（不每 tick 重試）。
            state.sealing = false;
            state.door = null;
            return;
        }
        var world = HomeClosure.exactEntry(server, row.entryEndpoint());
        if (world == null) return;
        var frame = frame(row);
        if (!OriginDoors.doorwayEntitiesLoaded(world, frame)) return;
        var target = OriginDoors.sealedDoor(OriginDoors.doorwayOccupied(world, frame));
        if (applyDoor(row, state, world, frame, target, OriginDoors.DoorGoal.CLOSE_ON_SEALED, now) == null) return;
        state.sealing = false;
        LOGGER.info(LOG_MARKER, "{} SEALED：B 門已套用進入 SEALED 的目標（{}）：session={} chamber={}", trip(state), target.open() ? "門口有 entity，一般開門" : "關門", row.sessionUuid(),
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
            LOGGER.info(LOG_MARKER, "session 隔離中（H3 的收斂），{}{}暫停：B 門改為一般開門，隔離解除之後依原進度續做：session={} chamber={}", trip(state), state.stage,
                    row.sessionUuid(), row.chamberUuid());
        }
        releaseDoor(row, state, now);
    }

    /**
     * CloseIntent 不是 NONE、有 StopReason，或有排隊中的原艙根事件（2.2 第 6 步；spec §9.2 :270 的優先序）：交 HomeClosure。釋放 A 準備票；本 SID 擁有 B 門、而且還沒有凍結的
     * CLOSE 時交還一般開門（只試一次、不留待套用的門：之後的門歸 HomeClosure 的結案目標）。被拒而待重試的 SEALED 寫入在這時放棄、記 ERROR（{@link #abandonPending}；T6-5 規格 M-1，
     * 已知限制）。
     */
    private void yieldToClosure(HomeSessionRecord row, Row state, int now) {
        abandonPending(row.sessionUuid(), state, "回程已交回程終局 owner（CloseIntent、StopReason 或排隊中的原艙根事件），由它以那個原因收尾");
        releasePreparation(row, state);
        if (owns(state, now) && !(row.home().closeIntent() instanceof Close)) {
            var world = HomeClosure.exactEntry(server, row.entryEndpoint());
            if (world != null) applyDoor(row, state, world, frame(row), ChamberDoorService.DoorState.OPEN, OriginDoors.DoorGoal.OPEN_ON_LEAVE, now);
        }
        if (state.stage != Stage.NONE)
            LOGGER.info(LOG_MARKER, "{}{}交回程終局 owner（CloseIntent、StopReason 或排隊中的原艙根事件）：{}已釋放：session={} chamber={}", trip(state), state.stage, ticket(state),
                    row.sessionUuid(), row.chamberUuid());
        state.stage = Stage.NONE;
        state.door = null;
        state.releasing = false;
        state.passable = false;
        state.checkWaiting = false;
        state.readyPaused = false;
        state.sealing = false;
        state.passagePositions.clear();
        state.wait.end();
    }

    // ---- M8 T12：「留在這裡」的一般門列（M8 spec 5.2、D-5） ----

    /** 選了「留在這裡」、已提交塌縮的列。 */
    private static boolean stays(HomeSessionRecord row) {
        return row.explore().filter(explore -> explore.destination() instanceof Destination.Source).isPresent();
    }

    /**
     * 「留在這裡」的列 COLLAPSING 的一個 tick（M8 spec 5.2）。記憶體的階段一直是 WAITING，所以本類不擁有當站的門（{@link #owns}），開關門照一般門。
     * <ol>
     * <li>返還還沒完成：不動作（與其他列相同）。</li>
     * <li>當站閘門（與 PREPARE 相同：原參與者在艙內、物理訊號 OK；第一次看位準，之後只看邊緣）成立之後進入準備階段（{@link Row#sourceReady}）。之後有人離艙、等當站權威，都不離開；
     *     只有物理訊號不再 OK 才退回等待。</li>
     * <li>重做（D-31）：開服當下就在 journal 的列，或本 instance 嘗試過改門（{@link Row#sourceDoorTried}）之後，不再看閘門，只要當站已載入、結構合法（{@link #standing}），不要求人與供電：
     *     門已開、不會再開通道，等人或等電只會讓整座艙（含 A）一直被占用。等不到時，同一段等待超過 {@link CollapseService#WAIT_WARN_TICKS} ticks 記一次 WARN。</li>
     * <li>退避期內不做任何一步。</li>
     * <li>當站權威（D-32）：VALID 才收尾（{@link #finishSource}）；技術等待時不做任何一步、不記退避；持續失效就封存，原因只有當站權威的三種。</li>
     * </ol>
     * 進入 SEALED 的寫入被拒待重試時，只依退避重試那筆寫入（與其他列相同）。封存之後與重試見 {@link #sealed}、{@link #retrySource}。
     */
    private void sourceCollapsing(HomeSessionRecord row, Row state, SessionRecoveryState journal, CorridorPageManager pages, int now) {
        if (!cleaned(row)) return;
        if (state.pendingSeal != null) {
            retrySeal(row, state, now);
            return;
        }
        state.stage = Stage.WAITING;
        // 1.3.3 S11：等人進艙、等供電滿上限之後改用重做條件（當站已載入、結構合法就收尾）：這一趟不開通道，收尾就是把門開著、移除列，等於「取消」。
        boolean waitedOut = state.tripWait.expired(now, PrepareTimeout.limitTicks());
        if (waitedOut && !state.tripWait.timeoutWarned) {
            state.tripWait.timeoutWarned = true;
            LOGGER.info(LOG_MARKER, "一般門旅程 {}的等待滿上限（自 tick {} 起）：不再等原參與者進艙與供電，當站已載入、結構合法就收尾：session={} chamber={}", SOURCE_PHASE,
                    state.tripWait.since(), row.sessionUuid(), row.chamberUuid());
        }
        boolean redo = state.sourceDoorTried || startupHome.contains(row.sessionUuid()) || waitedOut;
        if (!redo && !state.sourceReady) {
            if (!tripGate(row, state, journal, now)) {
                tripWaiting(row, state, now);
                return;
            }
            state.sourceReady = true;
            state.tripWait.resumed();
            LOGGER.info(LOG_MARKER, "一般門旅程 {}（閘門成立：原參與者在 B 艙內，B 已載入、結構合法、已供電）：session={} chamber={}", SOURCE_PHASE, row.sessionUuid(), row.chamberUuid());
        }
        var signal = entrySignal(row);
        if (redo ? !standing(signal) : signal != SourceSignal.OK) {
            state.wait.end();
            if (redo) {
                if (state.sourceWait.waiting(now))
                    LOGGER.warn(LOG_MARKER, "一般門旅程 {}等 B 恢復超過 {} ticks（B 的訊號是 {}：還沒載入，或艙體結構不完整）；列與整座艙的占用保留，恢復之後自動收完：session={} chamber={} 自 tick {}",
                            SOURCE_PHASE, CollapseService.WAIT_WARN_TICKS, signal, row.sessionUuid(), row.chamberUuid(), state.sourceWait.since());
                return;
            }
            state.sourceReady = false;
            state.entry(false).prime(inside(row));
            state.tripWait.gateLost(now);
            state.tripWait.waiting(now);
            LOGGER.info(LOG_MARKER, "一般門旅程 {}的閘門不再成立（B 的訊號是 {}），還沒有動 B 門，退回等待：條件恢復之後最早在 tick {} 自動再評估，原參與者由 B 艙外進入則立即再評估："
                    + "session={} chamber={}", SOURCE_PHASE, signal, state.tripWait.holdUntil(), row.sessionUuid(), row.chamberUuid());
            return;
        }
        state.sourceWait.end();
        if (!state.backoff.ready(now)) return;
        var check = entryCheck(row);
        technicalWait(row, state, now, check, SOURCE_PHASE);
        var seal = sealReason(check, true);
        if (seal.isPresent()) {
            seal(row, state, seal.get(), check.status(), now);
            return;
        }
        if (check.status() == EntryStatus.VALID) finishSource(row, state, journal, pages, now);
    }

    /** 當站已載入、結構合法；有沒有供電都可以。 */
    private static boolean standing(SourceSignal signal) { return signal == SourceSignal.OK || signal == SourceSignal.LOW; }

    /**
     * 收尾（M8 spec 5.2）：在這個 SID 的 session operation guard 內，當站的門改一般開門 → 當站 home chunks 的原生存檔 → 同一個 tick 再確認門與列 → checked 移除；移除讀回之後對在線的
     * 參與者顯示「量子態塌縮。」。先改門、存檔再移除（比照 {@link HomeClosure} 的交接）：列消失時，開門已經落盤。存檔的前提還沒就緒只是等待。不寫 CloseIntent、收據與 latch。
     */
    private void finishSource(HomeSessionRecord row, Row state, SessionRecoveryState journal, CorridorPageManager pages, int now) {
        var sid = row.sessionUuid();
        var world = HomeClosure.exactEntry(server, row.entryEndpoint());
        var frame = frame(row);
        if (world == null || !ChunkSaveCheckpoint.ready(world, PassageTransferPolicy.homeChunks(frame))) return;
        if (!pages.exclusiveOperation(sid, () -> settled(journal, row) && removeSource(row, state, journal, world, frame, now))) return;
        rows.remove(sid);
        LOGGER.info(LOG_MARKER, "一般門旅程已收尾（留在這裡，正常結束）：B 門是一般開門，原生存檔與列的移除都已 checked：session={} chamber={}", sid, row.chamberUuid());
        tell(row.participants().stream().map(SessionRecoveryRecord.Participant::playerUuid).toList(), CollapseService.MESSAGE_COLLAPSED);
    }

    /** guard 內的四步；回傳列是否已移除。任何一步沒有完成都交 {@link #sourceFailed}。 */
    private boolean removeSource(HomeSessionRecord row, Row state, SessionRecoveryState journal, ServerWorld world, ChamberFrame frame, int now) {
        var doors = new ChamberDoorService();
        var step = SOURCE_DOOR;
        state.sourceDoorTried = true;
        try {
            var door = doors.applyTarget(world, frame, ChamberDoorService.DoorState.OPEN);
            if (!door.succeeded()) return sourceFailed(row, state, step, new IllegalStateException("B 門沒有改成一般開門：" + door.outcome()), null, now);
            step = SOURCE_SAVE;
            ChunkSaveCheckpoint.save(server, Map.of(world, PassageTransferPolicy.homeChunks(frame)));
            step = SOURCE_RECHECK;
            door = doors.applyTarget(world, frame, ChamberDoorService.DoorState.OPEN);
            if (door.outcome() != ChamberDoorService.ApplyResult.Outcome.UNCHANGED)
                return sourceFailed(row, state, step, new IllegalStateException("存檔之後 B 門不是一般開門：" + door.outcome()), null, now);
            if (!settled(journal, row)) return sourceFailed(row, state, step, new IllegalStateException("存檔之後 journal 有這一列還沒確認的寫出"), null, now);
            step = SOURCE_REMOVE;
            var result = journal.finishHomeSource(server, row, new HomeSourceProof(server, server.getTicks(), row));
            return result.removed() || sourceFailed(row, state, step, result.failure().orElseGet(() -> new IllegalStateException("沒有原因")), result.status().name(), now);
        } catch (RuntimeException failure) {
            return sourceFailed(row, state, step, failure, null, now);
        }
    }

    /**
     * 收尾的一步沒有完成：記一次 per-SID 退避（200→12000 ticks）與 WARN（同一步、同一個原因一則）；列與整座艙的占用保留。每次重做都含一次全伺服器存檔，所以再確認不符也退避
     * （D-31，比 {@link HomeClosure} 嚴）。一律回 false。
     */
    private boolean sourceFailed(HomeSessionRecord row, Row state, String step, RuntimeException failure, String status, int now) {
        state.backoff.failed(now);
        // 這一列有還沒確認的寫出時，advance 開頭就 return，不會自己存檔；要等別的寫出核對 journal。
        warn(row.sessionUuid(), state, step, failure, status, settled(SessionRecoveryState.get(server), row)
                ? "列與占用保留，" + state.backoff.delayTicks() + " tick 後從改門重做（之後依退避，不要求供電與原參與者在艙內）"
                : "列與占用保留；要先等下一次原生存檔（autosave、/save-all 或別趟的存檔）核對 journal，再於退避期外從改門重做");
        return false;
    }

    /**
     * 「留在這裡」的列的一次性移除權威（M8 spec 5.2，比照 {@link CorridorPageManager.HomeReturnProof}）：當站的門已是一般開門、原生存檔已在同一個 server tick 成功、存檔之後門與列都沒有變，
     * 才由本類建立，交給 {@link SessionRecoveryState#finishHomeSource}。只在同一個 tick、對同一列有效，用過就失效。
     * <p>和 {@link CorridorPageManager.HomeReturnProof} 有兩處不同，都不影響 production：
     * <ul>
     * <li>{@link #consume} 不另外拒絕 owner 為 null：owner 與 tick 由呼叫端傳入，是為了讓 JUnit 以 null server 驗；production 的 proof 一律由本類以非 null 的 server 建立。</li>
     * <li>{@link SessionRecoveryState#finishHomeSource} 先核列的 CAS、才消耗 proof：CAS 不符時不消耗。proof 每次嘗試都新建，所以沒有可以重用的空窗。</li>
     * </ul>
     */
    public static final class HomeSourceProof {
        private final MinecraftServer server;
        private final int tick;
        private final HomeSessionRecord row;
        private boolean used;

        private HomeSourceProof(MinecraftServer server, int tick, HomeSessionRecord row) {
            this.server = server;
            this.tick = tick;
            this.row = row;
        }

        public boolean consume(MinecraftServer owner, int now, HomeSessionRecord expected) {
            if (used || owner != server || now != tick || !row.equals(expected)) return false;
            used = true;
            return true;
        }
    }

    // ---- T6-3：B 權威的等待（設計稿 2.4） ----

    /** 技術等待（{@code check.technicalWait()}）：同一段連續等待超過 {@link CollapseService#WAIT_WARN_TICKS} ticks 記一次 WARN；不是技術等待時結束這一段。 */
    private void technicalWait(HomeSessionRecord row, Row state, int now, EntryCheck check, String phase) {
        if (!check.technicalWait()) {
            state.wait.end();
            return;
        }
        if (!state.wait.waiting(now)) return;
        LOGGER.warn(LOG_MARKER, "{}等待權威確認超過 {} ticks（投影 ledger 或 catalog 有尚未確認的寫入；不封存、不跨越，繼續等待）：session={} chamber={} 階段={} 自 tick {}",
                trip(state), CollapseService.WAIT_WARN_TICKS, row.sessionUuid(), row.chamberUuid(), phase, state.wait.since());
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
     * B 權威（設計稿 2.4 第 2、3 步）：先 {@link HomeEndpointAuthority#inspectEntry}（catalog 執行期的磁碟基準不符在這一步就是 AUTHORITY_CORRUPT，照常永久封存；
     * T6-6 fix1 規格 M-1：catalog 帶 {@code loadError}——只在載入時產生——時 exact B 解析不到，第 1 步的物理訊號就是 NOT_LOADED，到不了這裡）；只在回 AUTHORITY_UNREADABLE 時，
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
        LOGGER.warn(LOG_MARKER, "{}：{} 沒有完成{}，{}：session={}：{}", state.general ? "一般門旅程" : "回程塌縮流程", what, status == null ? "" : "（" + status + "）", next, sid,
                FailureText.describe(failure), failure);
    }

    /**
     * 只留仍在 journal（flushed）的 HOME SID 的簿記；丟掉的簿記若還有待重試的 SEALED 寫入，先記放棄的 ERROR（{@link #abandonPending}）。M8 T10：列可能在本類看到 CloseIntent 之前就由
     * 終局 owner 收尾移除（例如參與者關門），所以目的世界的票也在這裡釋放。
     */
    void retainAll(Set<UUID> sids) {
        for (var sid : destinations.held()) if (!sids.contains(sid)) destinations.release(sid);
        timeouts.retainAll(sids);
        for (var entry : rows.entrySet())
            if (!sids.contains(entry.getKey())) abandonPending(entry.getKey(), entry.getValue(), "列已由回程終局 owner 收尾移除（根事件、到期或其他結案）");
        rows.keySet().retainAll(sids);
        stepFailures.keySet().retainAll(sids);
    }

    /** {@link #tick} 丟出例外：依 SID 去重記 WARN，下一個 tick 重試。 */
    void stepFailed(UUID sid, RuntimeException failure) {
        var key = FailureText.dedupeKey(failure);
        if (key.equals(stepFailures.put(sid, key))) return;
        var state = rows.get(sid);
        LOGGER.warn(LOG_MARKER, "{}的推進丟出例外，下一個 tick 重試：session={}：{}", state != null && state.general ? "一般門旅程" : "回程塌縮流程", sid, FailureText.describe(failure), failure);
    }

    /**
     * 1.3.3 S11（狀態報告用；只讀）：以這座投影艙（{@code worldKey} 世界 {@code controllerPos} 的控制器）為當站的列，在本 instance 是不是正在選門之後的等待
     * （{@link CollapseService#tripWaiting}）。
     */
    boolean tripWaiting(SessionRecoveryState journal, net.minecraft.util.Identifier worldKey, net.minecraft.util.math.BlockPos controllerPos) {
        for (var session : journal.allFlushedSessions().values()) {
            if (!(session instanceof HomeSessionRecord row) || row.state() != SessionState.COLLAPSING && row.state() != SessionState.MEASURED) continue;
            var entry = row.entryEndpoint();
            if (!entry.worldKey().equals(worldKey) || !entry.controllerPos().equals(controllerPos) || !(row.home().closeIntent() instanceof None)) continue;
            var state = rows.get(row.sessionUuid());
            if (state != null && state.tripWait.since() >= 0) return true;
        }
        return false;
    }

    /** {@link #tick} 正常回傳：清掉推進例外的去重鍵。 */
    void stepSucceeded(UUID sid) { stepFailures.remove(sid); }

    /** T6-6（設計稿 7.3）：要寫入（或被拒而待重試）的封存：原因、判定當下的 B 權威（只當證據；M8 T11 的目的端失敗沒有，為 null）與 root cause。 */
    private record PendingSeal(SealCause reason, EntryStatus status, RuntimeException cause) { }

    /** 一個 HOME SID 在本 instance 的簿記（不持久化；只在 {@link #tick} 內建立，SID 離開 journal 時移除）。 */
    private static final class Row {
        /** 上一次通過守門的 server tick（同一個 tick 不推進第二次）。 */
        int lastTick = Integer.MIN_VALUE;
        /** DORMANT 的進入觀察（§7.1 的邊緣觸發）；提交成功時丟棄，之後同一個欄位當 PREPARE 的閘門（第一次以位準評估，之後只看邊緣）。 */
        EntryWatch entry;
        /** 提交被拒之後的退避（200→12000 ticks，新 instance 沒有退避）。 */
        final CollapseBackoff backoff = new CollapseBackoff();
        /** 1.3.3 S11：選門之後等待的計時與自動繼續的退避（{@link TripWait}）；跟著這個 SID 的簿記，不隨階段重設。 */
        final TripWait tripWait = new TripWait();
        /** 1.3.3 S11：可重試的封存自動重試的退避（200→12000）：每次以非永久原因封存記一次，不重設（{@link #backoff} 在 RESOLVE 成功時會清除）。 */
        final CollapseBackoff sealRetry = new CollapseBackoff();
        /** M9 T11（spec 2.3、[D-2]）：一般門列準備逾時的取消自己的退避（200→12000）；獨立於 {@link #backoff}，取消失敗不讓列進 PAUSED（{@link GeneralPrepareTimeout}）。 */
        final CollapseBackoff cancelBackoff = new CollapseBackoff();
        /** 本 instance 的 live 提交被拒過：之後不再 live 重試，等返還到 DORMANT。 */
        boolean liveFailed;
        /** WARN 的去重：寫入種類 → 最近一次的去重鍵。 */
        final Map<String, String> warnings = new HashMap<>();
        /** T6-3：COLLAPSING 已清理之後的階段（{@link Stage}）。 */
        Stage stage = Stage.NONE;
        /** M9 T9（spec 2.2、2.5）：這一段 PREPARE 開始的 server tick（{@link HomePassage#enterPrepare} 設、{@link HomePassage#leavePrepare} 清成 -1）；等待提示的時點以它為基準。 */
        int prepareSince = -1;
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
        /**
         * M9 T13：「這一列對 Entry 外殼沒有門權威」的 log 已記過的種類（{@link HomePassage#doorAuthority}；M9 T14 Step 0 起 SEALED 的 INFO 與不是 SEALED 的 WARN 分開去重，
         * {@link SiteOwnership#logDenied}）。
         */
        final java.util.EnumSet<SiteOwnership.Denial> notOwnerLogged = java.util.EnumSet.noneOf(SiteOwnership.Denial.class);
        /** 這一段 PREPARE 的 B 門 INFO（sealed／一般開門）、原艙失效通知的 INFO 各只記一次。 */
        boolean sealedLogged, openLogged, rootEventLogged;
        /** 長時間技術等待的 WARN（2.4 R2-M7）。 */
        final TechnicalWait wait = new TechnicalWait();
        /** T6-5：每位參與者最近一次在 B 的 local 座標與觀察的 server tick（跨越只認上一個 tick，{@link PassageService#previousTick}）。 */
        final Map<UUID, PassageService.Observed> passagePositions = new HashMap<>();
        /** T6-5：被拒而待重試的 SEALED(TRANSFER_RECOVERY_REQUIRED) 寫入（通道在記憶體內關閉、不擁有 B 門）。 */
        PassageService.PendingRecovery pendingRecovery;
        /** T6-5：TRANSFER_RECOVERY_REQUIRED 的管理員 ERROR（進入 SEALED，寫入結果之後才記）已在本 instance 記過（每 instance 一則）。 */
        boolean recoveryReported;
        /** T6-6（T6-5 規格 M-1）：「要進入 SEALED(TRANSFER_RECOVERY_REQUIRED)，但寫入被拒」的管理員 ERROR 已在本 instance 記過（每 instance 一則）。 */
        boolean recoveryRejectedReported;
        /** T6-5：B 停止訊號交回程終局 owner 的 INFO 已記過。 */
        boolean entryStopLogged;
        /** T6-6（設計稿 7.3）：被拒而待重試的進入 SEALED 寫入（傳送無法回滾以外的原因）；期間暫停、不擁有 B 門。 */
        PendingSeal pendingSeal;
        /** T6-6（2.5）：永久原因的管理員 ERROR（進入時或開服時的提醒）已在本 instance 記過；開服時的提醒只在它為假時記。 */
        boolean sealedReported;
        /**
         * T6-6（2.3 AU_RETRY、2.5）：只在重啟之後重試的封存在本 instance 已重試過，或本 instance 自己封存了它（每 instance 只驗一次；新 instance 沒有這個簿記）。HOME 列是 AUTHORITY_UNREADABLE；
         * 一般門列是 {@link ExploreSeal#restartOnly()} 的兩種（MATERIALIZE_FAILED、AUTHORITY_UNREADABLE）。重試時 B 權威非 VALID、非技術等待也算用掉（fix1 規格 M-2）只限 HOME 列；一般門列這時照樣
         * 提交（D-33）。
         */
        boolean restartRetryConsumed;
        /** T12 Step 0：一般門列到期之後，本 instance 寫過封存（{@link HomePassage#expiryStep}）。 */
        boolean expirySealTried;
        /** T6-6 fix1（品質 M-1）：這個 SID 的 chamber（每次 {@link HomePassage#tick} 從 journal 列記下），列已由終局 owner 移除之後放棄 ERROR 仍能帶 chamber。 */
        UUID chamber;
        /** T6-6：封存重試的進入觀察（開服集合內第一次觀察到在艙內也算；封存時另開一份不算已在艙內的人）。 */
        EntryWatch retryEntry;
        /** M8 T10：已選一般門的列（每次 {@link HomePassage#tick} 從 journal 列記下）。 */
        boolean general;
        /** M8 T10：一般門列看過投影 ledger 未確認，還沒補登記保護索引（{@link HomePassage#convergeProjection}）。 */
        boolean projectionUnconfirmed;
        /** M8 T10：一般門列的目的地已在本 instance 確認過（RESOLVE）。 */
        boolean resolved;
        /** M8 T10：目的端的等待（RESOLVE、預載、投影、READY 之前的檢查）的 WARN。 */
        final TechnicalWait destinationWait = new TechnicalWait();
        /** 1.5.0 P5：這一段準備裡，沒有任何隊員在線的等待。 */
        final CrewAbsence absence = new CrewAbsence();
        /** M8 T10：寫過但還沒有 checkpoint 的投影方塊，跨 PREPARE 的段落保留。 */
        final DestinationPreparer.SessionProgress projection = new DestinationPreparer.SessionProgress();
        /** M8 T10：這一段 PREPARE 的投影進度，與這一段是否已投影完成。 */
        DestinationPreparer.SegmentProgress segment = new DestinationPreparer.SegmentProgress();
        boolean prepared;
        /** M8 T12：「留在這裡」的列已過當站閘門（準備階段）。 */
        boolean sourceReady;
        /** M8 T12：本 instance 嘗試過把當站的門改成一般開門（不論成敗）；之後的收尾用重做條件。 */
        boolean sourceDoorTried;
        /** M8 T12：重做時等當站載入、結構恢復的 WARN。 */
        final TechnicalWait sourceWait = new TechnicalWait();

        EntryWatch entry(boolean armedAtStartup) {
            if (entry == null) entry = new EntryWatch(armedAtStartup);
            return entry;
        }
    }
}
