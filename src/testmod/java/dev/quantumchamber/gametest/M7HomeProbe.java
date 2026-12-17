package dev.quantumchamber.gametest;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;

/**
 * 僅 testmod（M7 T4 Phase B1、B2a）：Windows 原生跨 JVM 鏈的 entrypoint。只有 system property {@code quantumchamber.m7home.*}（由 build.gradle 的
 * {@code m7HomeProbe} run 自 {@code -Pm7Home*} 轉入）存在時才建立 runner、註冊 listener；其他 run 不受影響。屬性存在但不合法時開服前就丟出。
 * close 矩陣 {@code close-{ordinary|sealed|passable}-{cut}} 的 phase 表、fixture 與斷言在 {@link M7HomeClosurePhases}；B2a 的其餘鏈
 * （{@code restart-*}、{@code receipt-*}）在 {@link M7HomeChainPhases}。cut 點由 {@code mixin.M7HomeCloseWindowMixin} 與
 * {@code mixin.M7HomeReceiptWindowMixin} 呼叫 {@link #reached}。T6-7a 的 transfer 族（{@link M7HomeTransferPhases}）由 {@code mixin.M7HomeTransferWindowMixin} 的 cut 點與錄製事件
 * 呼叫 {@link #transferReached}，並以 {@link #enableHomePassageAll} 讓 HomePassage 推進本 JVM 的全部 SID。M8 T13 的 explore 族（{@link M7ExplorePhases}）共用
 * {@link #corridorReached}（讀回通知）、{@link #transferReached}（READY 與 SEALED(AU)）與 {@link #reached}（結案的 13 個 cut）。M8 T14 的 explore-trip 族
 * （{@link M7ExploreTripPhases}）用 {@link #transferReached}（READY 與跨越的三個存檔窗口）與 {@link #reached}（結案的 13 個 cut）。
 */
public final class M7HomeProbe implements ModInitializer {
    /** 一個 phase 的 runner（close 矩陣或 B2a 的其餘鏈）；只在 server thread 記錄事件。 */
    interface Phase {
        void start();
        void reached(String event, UUID session, Object detail);
        /**
         * T5-5 corridor 族的獨立事件通道（{@code mixin.M7HomeCorridorWindowMixin}）；corridor 與 explore 的 runner 覆寫，其他族不錄。mixin 不吞例外：M8 T13 的 explore runner
         * 在第 1～3 列刻意於讀回通知丟出受控例外，重現「正式檔已原子替換、讀回失敗」（SDD t13/design.md 1.1）；其他 runner 不得丟出。
         */
        default void corridor(String event, UUID session, Object detail) {}
        /** T6-7a transfer 族的獨立事件通道（{@code mixin.M7HomeTransferWindowMixin} 的 cut 點與錄製事件）；transfer 與 explore 的 runner 覆寫，其他族不錄。 */
        default void transfer(String event, UUID session, Object detail) {}
        /** T7-4 entry 族：供電協調器對一座 B 走 B 分支（{@link #entryEvaluated} 計數之後轉來）；只有 entry runner 覆寫，其他族不錄。不得丟出例外。 */
        default void entryEvaluated(net.minecraft.registry.RegistryKey<net.minecraft.world.World> world, net.minecraft.util.math.BlockPos pos) {}
    }

    private static volatile Phase active;

    @Override public void onInitialize() {
        var config = M7HomeClosurePhases.Configuration.read();
        if (config == null) return;
        Phase run = M7HomeChainPhases.NAMES.contains(config.row()) ? new M7HomeChainPhases.Run(config)
                : M7HomeCorridorPhases.NAMES.contains(config.row()) ? new M7HomeCorridorPhases.Run(config)
                : M7HomeTransferPhases.NAMES.contains(config.row()) ? new M7HomeTransferPhases.Run(config)
                : M7HomeEntryPhases.NAMES.contains(config.row()) ? new M7HomeEntryPhases.Run(config)
                : M7ExplorePhases.NAMES.contains(config.row()) ? new M7ExplorePhases.Run(config)
                : M7ExploreTripPhases.NAMES.contains(config.row()) ? new M7ExploreTripPhases.Run(config) : new M7HomeClosurePhases.Run(config);
        active = run;
        run.start();
    }

    /**
     * 正式回程終局 owner 走到一個 cut 點或交接事件（{@code mixin.M7HomeCloseWindowMixin}、{@code mixin.M7HomeReceiptWindowMixin}）。probe 沒有啟用時不做任何事；
     * 啟用時只在 server thread 記錄，crash phase 走到預定的 cut 時寫 halt receipt 並 {@code Runtime.halt}。不丟出例外到正式程式。
     */
    public static void reached(String event, UUID session, Object detail) {
        var run = active;
        if (run != null) run.reached(event, session, detail);
    }

    /**
     * T5-5：corridor 族的 cut 點（journal 讀回之前、HOME checkpoint 的 HEAD／RETURN）。probe 沒有啟用，或不是 corridor、explore 的 runner 時不做任何事。M8 T13 的 explore runner
     * 在第 1～3 列把讀回通知當成受控故障點（丟出的例外照常傳回正式程式，見 {@link Phase#corridor}）。
     */
    public static void corridorReached(String event, UUID session, Object detail) {
        var run = active;
        if (run != null) run.corridor(event, session, detail);
    }

    /**
     * T6-7a：transfer 族的 cut 點與錄製事件（{@code mixin.M7HomeTransferWindowMixin}：{@code commitCrossed}、{@code saveCrossedPlayerData}、{@code sealCommitted}、
     * {@code enterCheckWait}、{@code acquired}、{@code commitReady}、{@code entryStopped}、{@code rootEvent}）。probe 沒有啟用，或不是 transfer runner 時不做任何事；
     * runner 自己吞掉例外（不丟到正式程式）。
     */
    public static void transferReached(String event, UUID session, Object detail) {
        var run = active;
        if (run != null) run.transfer(event, session, detail);
    }

    // ---- T6-2：HomePassage 的 opt-in 鉤子（T6 設計稿第 5 節；mixin.M7HomeTransferWindowMixin 呼叫，GameTest 登記與讀計數） ----

    private static final Set<UUID> HOME_PASSAGE = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Integer> HOME_PASSAGE_TICKS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> HOME_PASSAGE_ADVANCED = new ConcurrentHashMap<>();
    /** T6-7a：本 JVM 的全部 SID 都由 HomePassage 推進（原生 transfer 族與 M8 T13 的 explore 族的 runner 在 {@code start} 設定；GameTest 與其他原生族不設，照舊逐 SID 登記）。 */
    private static volatile boolean homePassageAll;

    /**
     * T6-7a（設計稿 9.1「homePassageAll」）：原生 transfer 族的每一列都讓 HomePassage 真的推進（crash 與 reopen 的 SID 由正式入口產生，無法事先登記）。M8 T13 的 explore 族也用
     * （第 6 列的 reopen 例外：B 斷電之後才以 {@link #enableHomePassage} 開放那一個 SID）。不可撤銷。
     */
    static void enableHomePassageAll() { homePassageAll = true; }

    /** 讓這個 SID 由 HomePassage 推進（GameTest 在 startHome 之後或 DORMANT 建好之後登記）。沒有登記的 SID 一律在 {@code HomePassage.tick} 開頭取消，既有案不受影響。 */
    public static void enableHomePassage(UUID sid) { HOME_PASSAGE.add(Objects.requireNonNull(sid, "sid")); }

    /** 撤銷登記（計數保留，收尾之後仍可讀）。 */
    public static void disableHomePassage(UUID sid) { HOME_PASSAGE.remove(Objects.requireNonNull(sid, "sid")); }

    /** I-5：{@code HomePassage.tick} 對這個 SID 沒有被鉤子取消的次數（含之後被 lastTick 守門擋下的同 tick 第二次呼叫）。 */
    public static int homePassageTicks(UUID sid) { return HOME_PASSAGE_TICKS.getOrDefault(sid, 0); }

    /** R3-M1：通過 lastTick 守門、進入推進本體（{@code HomePassage.advance}）的次數。只斷言「沒有發生」的子情境另斷言它增加。 */
    public static int homePassageAdvanced(UUID sid) { return HOME_PASSAGE_ADVANCED.getOrDefault(sid, 0); }

    /**
     * mixin 專用：{@code HomePassage.tick} 的開頭。回傳這一列是否開放；開放時計一次 {@link #homePassageTicks}。T7-1（設計稿 7.2）起開放條件是下列任一：
     * {@link #enableHomePassageAll}、SID 已登記、列的 Entry 端點已以 {@link #enableEntry} 登記、{@link #enableEntryAll}。既有案都沒有登記端點，行為不變。
     */
    public static boolean homePassageCalled(dev.quantumchamber.persistence.HomeSessionRecord row) {
        var sid = row.sessionUuid();
        var endpoint = row.entryEndpoint();
        if (!homePassageAll && !HOME_PASSAGE.contains(sid) && !entryAll
                && !ENTRY.contains(new EntryKey(net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.WORLD, endpoint.worldKey()), endpoint.controllerPos())))
            return false;
        HOME_PASSAGE_TICKS.merge(sid, 1, Integer::sum);
        return true;
    }

    /** mixin 專用：{@code HomePassage.advance} 的開頭（lastTick 守門之後）；計一次 {@link #homePassageAdvanced}。 */
    public static void homePassageAdvancing(UUID sid) { HOME_PASSAGE_ADVANCED.merge(sid, 1, Integer::sum); }

    // ---- T6-3：A 準備票的延遲 FULL（mixin.M7HomeRootFullDelayMixin 呼叫，GameTest 登記） ----

    /** 一個 SID 的延遲 FULL：還要擋住的新票張數，以及已擋住的票（以 instance 身分記）。 */
    private static final class RootFullBlock {
        int remaining;
        final Set<Object> blocked = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        RootFullBlock(int remaining) { this.remaining = remaining; }
    }

    private static final Map<UUID, RootFullBlock> ROOT_FULL_BLOCK = new ConcurrentHashMap<>();

    /** 這個 SID 接下來 {@code leases} 張真的 FULL 的 HOME_PREPARE_PASSAGE 票，{@code full()} 一律回 false（每張票從它第一次 FULL 起一直被擋）。 */
    public static void blockRootFull(UUID sid, int leases) {
        if (leases <= 0) throw new IllegalArgumentException("leases");
        ROOT_FULL_BLOCK.put(Objects.requireNonNull(sid, "sid"), new RootFullBlock(leases));
    }

    /** 撤銷這個 SID 的延遲 FULL（已擋住的票也放行）。 */
    public static void unblockRootFull(UUID sid) { ROOT_FULL_BLOCK.remove(Objects.requireNonNull(sid, "sid")); }

    /** 已被擋住的票張數（前提見證：延遲 FULL 真的作用在 HomePassage 取的票上）。 */
    public static int rootFullBlockedLeases(UUID sid) {
        var block = ROOT_FULL_BLOCK.get(sid);
        if (block == null) return 0;
        synchronized (block) { return block.blocked.size(); }
    }

    // ---- T7-1：供電協調 B 分支的 opt-in 鉤子（設計稿第 7 節；mixin.M7EntryCoordinatorMixin 呼叫，GameTest 依 B 端點登記與讀計數） ----

    /** 一座 B 的 Controller：世界 key 與 Controller 位置。 */
    private record EntryKey(net.minecraft.registry.RegistryKey<net.minecraft.world.World> world, net.minecraft.util.math.BlockPos pos) {
        EntryKey {
            Objects.requireNonNull(world, "world");
            pos = Objects.requireNonNull(pos, "pos").toImmutable();
        }
    }

    private static final Set<EntryKey> ENTRY = ConcurrentHashMap.newKeySet();
    private static final Map<EntryKey, Integer> ENTRY_EVALUATIONS = new ConcurrentHashMap<>();
    private static final Map<EntryKey, Integer> ENTRY_PASSED = new ConcurrentHashMap<>();
    private static final Map<EntryKey, Integer> ENTRY_BLOCKED = new ConcurrentHashMap<>();
    private static final Set<EntryKey> DOOR_CALLBACK_FAULT = ConcurrentHashMap.newKeySet();
    /** 原生 {@code entry} 族（T7-4）：本 JVM 的全部 B 都開放；GameTest 不設，照舊依 B 端點登記。 */
    private static volatile boolean entryAll;

    /** 讓這座 B 的協調器副作用（啟動、斷電取消）真的執行，HomePassage 也推進 Entry 是它的列。沒有登記的 B 一律擋：啟動回 REJECTED、取消回 false。 */
    public static void enableEntry(net.minecraft.registry.RegistryKey<net.minecraft.world.World> world, net.minecraft.util.math.BlockPos pos) { ENTRY.add(new EntryKey(world, pos)); }

    /** 撤銷登記（計數保留）。 */
    public static void disableEntry(net.minecraft.registry.RegistryKey<net.minecraft.world.World> world, net.minecraft.util.math.BlockPos pos) { ENTRY.remove(new EntryKey(world, pos)); }

    /** T7-4 原生 {@code entry} 族的 runner 在 {@code start} 設定；不可撤銷。 */
    static void enableEntryAll() { entryAll = true; }

    /** 協調器對這座 B 走 B 分支的次數（{@code refreshEntry} 的開頭）。負向斷言的窗口前後都要斷言它增加（設計稿 7.4）。 */
    public static int entryEvaluations(net.minecraft.registry.RegistryKey<net.minecraft.world.World> world, net.minecraft.util.math.BlockPos pos) {
        return ENTRY_EVALUATIONS.getOrDefault(new EntryKey(world, pos), 0);
    }

    /** B 分支的副作用呼叫（啟動與斷電取消）被放行的次數。 */
    public static int entryPassed(net.minecraft.registry.RegistryKey<net.minecraft.world.World> world, net.minecraft.util.math.BlockPos pos) {
        return ENTRY_PASSED.getOrDefault(new EntryKey(world, pos), 0);
    }

    /** B 分支的副作用呼叫被擋下的次數。 */
    public static int entryBlocked(net.minecraft.registry.RegistryKey<net.minecraft.world.World> world, net.minecraft.util.math.BlockPos pos) {
        return ENTRY_BLOCKED.getOrDefault(new EntryKey(world, pos), 0);
    }

    /** mixin 專用：{@code ChamberPowerCoordinator.refreshEntry} 的開頭（只計數）。T7-4：probe 啟用時另轉給 runner（entry 族記第一次評估的時點）。 */
    public static void entryEvaluated(net.minecraft.registry.RegistryKey<net.minecraft.world.World> world, net.minecraft.util.math.BlockPos pos) {
        ENTRY_EVALUATIONS.merge(new EntryKey(world, pos), 1, Integer::sum);
        var run = active;
        if (run != null) run.entryEvaluated(world, pos);
    }

    /** mixin 專用：{@code entryStart}／{@code entryReturn} 的開頭。回傳是否放行，並計入 {@link #entryPassed} 或 {@link #entryBlocked}。 */
    public static boolean entryAllowed(net.minecraft.registry.RegistryKey<net.minecraft.world.World> world, net.minecraft.util.math.BlockPos pos) {
        var key = new EntryKey(world, pos);
        boolean open = entryAll || ENTRY.contains(key);
        (open ? ENTRY_PASSED : ENTRY_BLOCKED).merge(key, 1, Integer::sum);
        return open;
    }

    /** M-4 的見證（設計稿 8.2）：這座艙下一次玩家親手關門的通知（{@code SuperpositionSessionManager.onPlayerClosedDoor}）丟一次 {@code IllegalStateException}。 */
    public static void failNextDoorCallback(net.minecraft.registry.RegistryKey<net.minecraft.world.World> world, net.minecraft.util.math.BlockPos controllerPos) {
        DOOR_CALLBACK_FAULT.add(new EntryKey(world, controllerPos));
    }

    /** 撤銷尚未用掉的一次性故障。 */
    public static void clearDoorCallbackFault(net.minecraft.registry.RegistryKey<net.minecraft.world.World> world, net.minecraft.util.math.BlockPos controllerPos) {
        DOOR_CALLBACK_FAULT.remove(new EntryKey(world, controllerPos));
    }

    /** mixin 專用：這一次通知是否要丟出（登記過就用掉）。 */
    public static boolean consumeDoorCallbackFault(net.minecraft.registry.RegistryKey<net.minecraft.world.World> world, net.minecraft.util.math.BlockPos controllerPos) {
        return DOOR_CALLBACK_FAULT.remove(new EntryKey(world, controllerPos));
    }

    // ---- M8 T6：取 A 票的次數（mixin.M7HomeRootAcquireCountMixin 呼叫，GameTest 依艙讀） ----

    private static final Map<UUID, Integer> ROOT_ACQUIRES = new ConcurrentHashMap<>();

    /** 這座艙的原艙票被取的次數（含被拒與取了又放；艙的 UUID 是每案新的，所以從 0 起算）。 */
    static int rootAcquires(UUID chamber) { return ROOT_ACQUIRES.getOrDefault(chamber, 0); }

    /** mixin 專用：{@code HomeRootTickets.acquire} 的開頭。 */
    public static void rootAcquiring(UUID chamber) { ROOT_ACQUIRES.merge(chamber, 1, Integer::sum); }

    // ---- M8 T6：同步出發的 admitHome 接縫（mixin.M7HomeAdmitHookMixin 呼叫，GameTest 依艙登記） ----

    private static final Map<UUID, Consumer<dev.quantumchamber.persistence.HomeSessionRecord>> ADMIT = new ConcurrentHashMap<>();

    /**
     * 這座艙下一次 HOME 入場在 {@code SessionRecoveryState.admitHome} 寫出之前執行一次 {@code hook}（參數是要寫出的 ARMING 列）。出發是同步的（A 已載入、有電時；投影艙電路 spec
     * 第 4 節），SID 在 {@code startHome} 內產生，
     * 受理之後已來不及注入故障。{@code hook} 不得丟出例外（{@code HomeEntry.onAdmit} 會接住並在事後斷言）。
     */
    static void onNextAdmit(UUID chamber, Consumer<dev.quantumchamber.persistence.HomeSessionRecord> hook) { ADMIT.put(Objects.requireNonNull(chamber, "chamber"), Objects.requireNonNull(hook, "hook")); }

    /** 撤銷尚未用掉的 {@link #onNextAdmit}。 */
    static void clearAdmit(UUID chamber) { ADMIT.remove(chamber); }

    /** mixin 專用：{@code admitHome} 的開頭。 */
    public static void admitting(dev.quantumchamber.persistence.HomeSessionRecord row) {
        var hook = ADMIT.remove(row.chamberUuid());
        if (hook != null) hook.accept(row);
    }

    /** mixin 專用：這張（原本會回 FULL 的）票是否要被擋住。已擋住的票一直擋；還有額度時把新票記下並擋住。 */
    public static boolean rootFullBlocked(UUID sid, Object lease) {
        var block = ROOT_FULL_BLOCK.get(sid);
        if (block == null) return false;
        synchronized (block) {
            if (block.blocked.contains(lease)) return true;
            if (block.remaining <= 0) return false;
            block.remaining--;
            block.blocked.add(lease);
            return true;
        }
    }
}
