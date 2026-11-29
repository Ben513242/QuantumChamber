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
 * {@code mixin.M7HomeReceiptWindowMixin} 呼叫 {@link #reached}。
 */
public final class M7HomeProbe implements ModInitializer {
    /** 一個 phase 的 runner（close 矩陣或 B2a 的其餘鏈）；只在 server thread 記錄事件。 */
    interface Phase {
        void start();
        void reached(String event, UUID session, Object detail);
        /** T5-5 corridor 族的獨立事件通道（{@code mixin.M7HomeCorridorWindowMixin}）；只有 corridor runner 覆寫，其他族不錄。 */
        default void corridor(String event, UUID session, Object detail) {}
    }

    private static volatile Phase active;

    @Override public void onInitialize() {
        var config = M7HomeClosurePhases.Configuration.read();
        if (config == null) return;
        Phase run = M7HomeChainPhases.NAMES.contains(config.row()) ? new M7HomeChainPhases.Run(config)
                : M7HomeCorridorPhases.NAMES.contains(config.row()) ? new M7HomeCorridorPhases.Run(config) : new M7HomeClosurePhases.Run(config);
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

    // ---- T6-2：HomePassage 的 opt-in 鉤子（T6 設計稿第 5 節；mixin.M7HomeTransferWindowMixin 呼叫，GameTest 登記與讀計數） ----

    private static final Set<UUID> HOME_PASSAGE = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Integer> HOME_PASSAGE_TICKS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> HOME_PASSAGE_ADVANCED = new ConcurrentHashMap<>();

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
        if (!HOME_PASSAGE.contains(sid)) return false;
        HOME_PASSAGE_TICKS.merge(sid, 1, Integer::sum);
        return true;
    }

    /** mixin 專用：{@code HomePassage.advance} 的開頭（lastTick 守門之後）；計一次 {@link #homePassageAdvanced}。 */
    public static void homePassageAdvancing(UUID sid) { HOME_PASSAGE_ADVANCED.merge(sid, 1, Integer::sum); }
}
