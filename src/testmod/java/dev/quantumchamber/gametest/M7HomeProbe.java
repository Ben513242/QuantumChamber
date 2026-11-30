package dev.quantumchamber.gametest;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.api.ModInitializer;

/**
 * 僅 testmod（M7 T4 Phase B1、B2a）：Windows 原生跨 JVM 鏈的 entrypoint。只有 system property {@code quantumchamber.m7home.*}（由 build.gradle 的
 * {@code m7HomeProbe} run 自 {@code -Pm7Home*} 轉入）存在時才建立 runner、註冊 listener；其他 run 不受影響。屬性存在但不合法時開服前就丟出。
 * close 矩陣 {@code close-{ordinary|sealed|passable}-{cut}} 的 phase 表、fixture 與斷言在 {@link M7HomeClosurePhases}；B2a 的其餘鏈
 * （{@code restart-*}、{@code receipt-*}）在 {@link M7HomeChainPhases}。cut 點由 {@code mixin.M7HomeCloseWindowMixin} 與
 * {@code mixin.M7HomeReceiptWindowMixin} 呼叫 {@link #reached}。T6-7a 的 transfer 族（{@link M7HomeTransferPhases}）由 {@code mixin.M7HomeTransferWindowMixin} 的 cut 點與錄製事件
 * 呼叫 {@link #transferReached}，並以 {@link #enableHomePassageAll} 讓 HomePassage 推進本 JVM 的全部 SID。
 */
public final class M7HomeProbe implements ModInitializer {
    /** 一個 phase 的 runner（close 矩陣或 B2a 的其餘鏈）；只在 server thread 記錄事件。 */
    interface Phase {
        void start();
        void reached(String event, UUID session, Object detail);
        /** T5-5 corridor 族的獨立事件通道（{@code mixin.M7HomeCorridorWindowMixin}）；只有 corridor runner 覆寫，其他族不錄。 */
        default void corridor(String event, UUID session, Object detail) {}
        /** T6-7a transfer 族的獨立事件通道（{@code mixin.M7HomeTransferWindowMixin} 的 cut 點與錄製事件）；只有 transfer runner 覆寫，其他族不錄。 */
        default void transfer(String event, UUID session, Object detail) {}
    }

    private static volatile Phase active;

    @Override public void onInitialize() {
        var config = M7HomeClosurePhases.Configuration.read();
        if (config == null) return;
        Phase run = M7HomeChainPhases.NAMES.contains(config.row()) ? new M7HomeChainPhases.Run(config)
                : M7HomeCorridorPhases.NAMES.contains(config.row()) ? new M7HomeCorridorPhases.Run(config)
                : M7HomeTransferPhases.NAMES.contains(config.row()) ? new M7HomeTransferPhases.Run(config) : new M7HomeClosurePhases.Run(config);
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

    /** T5-5：corridor 族的 cut 點（journal 讀回之前、HOME checkpoint 的 HEAD／RETURN）。probe 沒有啟用，或不是 corridor runner 時不做任何事。 */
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
    /** T6-7a：本 JVM 的全部 SID 都由 HomePassage 推進（只有原生 transfer 族的 runner 在 {@code start} 設定；GameTest 與其他原生族不設，照舊逐 SID 登記）。 */
    private static volatile boolean homePassageAll;

    /** T6-7a（設計稿 9.1「homePassageAll」）：原生 transfer 族的每一列都讓 HomePassage 真的推進（crash 與 reopen 的 SID 由正式入口產生，無法事先登記）。不可撤銷。 */
    static void enableHomePassageAll() { homePassageAll = true; }

    /** 讓這個 SID 由 HomePassage 推進（GameTest 在 startHome 之後或 DORMANT 建好之後登記）。沒有登記的 SID 一律在 {@code HomePassage.tick} 開頭取消，既有案不受影響。 */
    public static void enableHomePassage(UUID sid) { HOME_PASSAGE.add(Objects.requireNonNull(sid, "sid")); }

    /** 撤銷登記（計數保留，收尾之後仍可讀）。 */
    public static void disableHomePassage(UUID sid) { HOME_PASSAGE.remove(Objects.requireNonNull(sid, "sid")); }

    /** I-5：{@code HomePassage.tick} 對這個 SID 沒有被鉤子取消的次數（含之後被 lastTick 守門擋下的同 tick 第二次呼叫）。 */
    public static int homePassageTicks(UUID sid) { return HOME_PASSAGE_TICKS.getOrDefault(sid, 0); }

    /** R3-M1：通過 lastTick 守門、進入推進本體（{@code HomePassage.advance}）的次數。只斷言「沒有發生」的子情境另斷言它增加。 */
    public static int homePassageAdvanced(UUID sid) { return HOME_PASSAGE_ADVANCED.getOrDefault(sid, 0); }

    /** mixin 專用：{@code HomePassage.tick} 的開頭。回傳這個 SID 是否已登記；已登記時計一次 {@link #homePassageTicks}。 */
    public static boolean homePassageCalled(UUID sid) {
        if (!homePassageAll && !HOME_PASSAGE.contains(sid)) return false;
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
