package dev.quantumchamber.gametest;

import dev.quantumchamber.collapse.CollapseService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;

/**
 * M9 T9（spec 2.5、V07）：準備的等待提示的 GameTest 共用步驟，舊列（M5 run 的 {@code M5UniversePassageGameTests}）與一般門列、HOME 列（{@code M7PrepareWaitGameTests}）都用。
 * <ul>
 * <li>段開始的 server tick 由 production 的簿記讀（反射、只讀）：舊列 {@code CollapseService.Track.prepare.since}，一般門列與 HOME 列 {@code HomePassage.Row.prepareSince}。</li>
 * <li>{@link Log} 逐 tick 讀掉每位玩家的 actionbar，記下 M9 提示與讀到它的 server tick（{@link M5GameTestSupport#hud} 的 {@code m9Overlays}）。</li>
 * <li>提示在那個 server tick 的 END（塌縮流程）送出，GameTest 的 callback 在下一個 tick 才讀到，所以「段開始後第 200k tick 送出」的讀到時點是段開始＋200k 或＋200k＋1。</li>
 * <li>T9 修正輪 1（CI 48789810658）：讀到的 tick 只有在逐 tick 讀時才等於送出的 tick＋0／＋1。建立 {@link Log} 之後到觀察結束，每個等待都要逐 tick 讀（{@link #pollUntil}，
 *     或把判斷式包在 {@link #polling} 裡）；{@link Log} 在讀到提示而上一次讀不是前一個 tick 時丟出 {@code M9_T9_FIXTURE}，不讓留在佇列裡的舊提示被記成新的 tick。</li>
 * </ul>
 * key 寫成字面，RED 階段 production 還沒有這些 key 也能編譯。
 */
final class M9PrepareWaitSupport {
    static final String PREFIX = "message.quantumchamber.m9.";
    static final String LOADING = PREFIX + "prepare_wait.loading";
    static final String OCCUPIED = PREFIX + "prepare_wait.occupied";
    static final String CONFIRMING = PREFIX + "prepare_wait.confirming";
    static final String UNSTABLE = PREFIX + "prepare_wait.unstable";
    /** M9 T12：接管要等舊艙的旅程結束（spec 2.5 的 TAKEOVER）。 */
    static final String TAKEOVER = PREFIX + "prepare_wait.takeover";
    static final String ROOT = PREFIX + "home_wait.root";

    private M9PrepareWaitSupport() {}

    /** 舊列這一段 PREPARE 開始的 server tick（{@code CollapseService.Track.prepare.since}，反射、只讀）；沒有簿記或不在 PREPARE 時 -1。 */
    @SuppressWarnings("unchecked")
    static int legacySince(MinecraftServer server, UUID sid) {
        var service = ((Map<MinecraftServer, ?>) M4CandidateTestAccess.get(CollapseService.class, "INSTANCES")).get(server);
        if (service == null) return -1;
        var track = ((Map<UUID, ?>) M4CandidateTestAccess.get(service, "tracks")).get(sid);
        if (track == null) return -1;
        var prepare = M4CandidateTestAccess.get(track, "prepare");
        return prepare == null ? -1 : (int) M4CandidateTestAccess.get(prepare, "since");
    }

    /**
     * 1.3.3 S11：把舊列在選門之後等待的計時重新起算（{@code CollapseService.Track.wait.restart()}，反射）。只給「另一筆列擋著、要量的是別的時限」的案例用；沒有簿記時丟出。
     */
    @SuppressWarnings("unchecked")
    static void restartLegacyWait(MinecraftServer server, UUID sid) {
        var service = ((Map<MinecraftServer, ?>) M4CandidateTestAccess.get(CollapseService.class, "INSTANCES")).get(server);
        var track = service == null ? null : ((Map<UUID, ?>) M4CandidateTestAccess.get(service, "tracks")).get(sid);
        if (track == null) throw new IllegalStateException("S11_FIXTURE：這個 session 在本 instance 沒有塌縮簿記：" + sid);
        var wait = M4CandidateTestAccess.get(track, "wait");
        try {
            var restart = wait.getClass().getDeclaredMethod("restart");
            restart.setAccessible(true);
            restart.invoke(wait);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("S11_FIXTURE：等待的計時沒有重新起算", failure);
        }
    }

    /**
     * M9 T13 Step 0（T12 規格席 M-2）：舊列這一段 PREPARE 最後一次等待的字句（{@code CollapseService.Track.prepare.lastWait}，反射、只讀；它是 {@code DestinationPreparer.Step.Waiting}
     * 帶的字句，等待產生點與它的類別一一對應）；沒有簿記、不在 PREPARE 或還沒等過時為 null。
     */
    @SuppressWarnings("unchecked")
    static String legacyLastWait(MinecraftServer server, UUID sid) {
        var service = ((Map<MinecraftServer, ?>) M4CandidateTestAccess.get(CollapseService.class, "INSTANCES")).get(server);
        if (service == null) return null;
        var track = ((Map<UUID, ?>) M4CandidateTestAccess.get(service, "tracks")).get(sid);
        if (track == null) return null;
        var prepare = M4CandidateTestAccess.get(track, "prepare");
        return prepare == null ? null : (String) M4CandidateTestAccess.get(prepare, "lastWait");
    }

    /** 舊列這一段 PREPARE 的目的世界預載完成的 server tick（{@code CollapseService.Track.prepare.preloadedAt}，反射、只讀）；還沒完成或不在 PREPARE 時 -1。 */
    @SuppressWarnings("unchecked")
    static int legacyPreloadedAt(MinecraftServer server, UUID sid) {
        var service = ((Map<MinecraftServer, ?>) M4CandidateTestAccess.get(CollapseService.class, "INSTANCES")).get(server);
        if (service == null) return -1;
        var track = ((Map<UUID, ?>) M4CandidateTestAccess.get(service, "tracks")).get(sid);
        if (track == null) return -1;
        var prepare = M4CandidateTestAccess.get(track, "prepare");
        return prepare == null ? -1 : (int) M4CandidateTestAccess.get(prepare, "preloadedAt");
    }

    /**
     * 一般門列與 HOME 列這一段 PREPARE 開始的 server tick（{@code HomePassage.Row.prepareSince}，反射、只讀）；沒有簿記時 -1。只在列處於 PREPARE 期間讀才有意義：
     * {@code enterPrepare} 設、{@code leavePrepare} 清成 -1，但列進 PASSAGE、NONE、SEALED 時不清，可能留著上一段的值（T9 審查 M-2）。
     */
    @SuppressWarnings("unchecked")
    static int homeSince(MinecraftServer server, UUID sid) {
        var service = ((Map<MinecraftServer, ?>) M4CandidateTestAccess.get(CollapseService.class, "INSTANCES")).get(server);
        if (service == null) return -1;
        var passage = M4CandidateTestAccess.get(service, "homePassage");
        if (passage == null) return -1;
        var row = ((Map<UUID, ?>) M4CandidateTestAccess.get(passage, "rows")).get(sid);
        return row == null ? -1 : (int) M4CandidateTestAccess.get(row, "prepareSince");
    }

    /** 一則 M9 提示：讀到它的 server tick 與 key。 */
    record Seen(int tick, String key) { }

    /**
     * 逐 tick 讀掉每位玩家的 actionbar（建立時先丟掉舊封包、記下建立的 server tick），記下 M9 提示（只讀）。T9 修正輪 1：這次讀到 M9 提示，而上一次讀（或建立）不是前一個
     * tick 時，丟出 {@code M9_T9_FIXTURE}：中間沒有讀的期間送出的提示會留在佇列裡，讀到的 tick 不是送出的 tick。
     */
    static final class Log {
        private final Map<ConnectedGameTestPlayer, List<Seen>> seen = new LinkedHashMap<>();
        private int last;

        Log(List<ConnectedGameTestPlayer> players) {
            last = players.getFirst().player().getServer().getTicks();
            for (var player : players) {
                M5GameTestSupport.hud(player);
                seen.put(player, new ArrayList<>());
            }
        }

        void poll(int tick) {
            int previous = last;
            last = Math.max(last, tick);
            seen.forEach((player, list) -> {
                var keys = M5GameTestSupport.hud(player).m9Overlays();
                if (!keys.isEmpty() && tick > previous + 1)
                    throw new GameTestException("M9_T9_FIXTURE：讀 actionbar 有空檔（上次 tick " + previous + "、這次 tick " + tick + "），提示讀到的 tick 不可信："
                            + player.player().getName().getString() + "=" + keys);
                keys.forEach(key -> list.add(new Seen(tick, key)));
            });
        }

        List<Seen> of(ConnectedGameTestPlayer player) { return List.copyOf(seen.get(player)); }

        @Override public String toString() {
            var text = new StringBuilder();
            seen.forEach((player, list) -> text.append(player.player().getName().getString()).append('=').append(list).append(' '));
            return text.toString().trim();
        }
    }

    /** T9 修正輪 1：等待的判斷式在每次判斷之前先讀一次 {@code log}（{@code whenTicks}／{@code until} 每個 tick 判斷一次，所以等待期間也逐 tick 讀）。 */
    static BooleanSupplier polling(Log log, MinecraftServer server, BooleanSupplier condition) {
        return () -> {
            log.poll(server.getTicks());
            return condition.getAsBoolean();
        };
    }

    /** 排下一個 test tick 的 callback（失敗時走該案的收尾）：M5 run 用 {@link #next}，M7 的 {@code HomeEntry} 用 {@code e::nextTick}。 */
    interface Next { void after(Runnable body); }

    /** M5 run 的 {@link Next}：下一個 test tick，失敗時先釋放 hooks（{@link M5GameTestSupport#at}）。 */
    static Next next(TestContext c, M2CorridorGameTests.TestHooks hooks) { return body -> M5GameTestSupport.at(c, c.getTick() + 1, hooks, body); }

    /**
     * 從下一個 test tick 起逐 tick 讀 {@code log}，讀到 server tick 不小於 {@code until} 的那一次之後（同一個 callback 裡）執行 {@code then}。每個 callback 只排下一個 tick
     * （比照 {@code M9StartRejectionSupport.quiet}：一次排很多個 callback，原版 {@code GameTestState} 逐一執行時可能重複執行）。
     */
    static void pollUntil(TestContext c, Next next, Log log, int until, Runnable then) {
        next.after(() -> {
            int now = c.getWorld().getServer().getTicks();
            log.poll(now);
            if (now >= until) then.run();
            else pollUntil(c, next, log, until, then);
        });
    }

    /**
     * spec V07：{@code insiders} 每人恰收到 {@code count} 則 {@code key}，第 k 則（k＝1..count）在段開始後第 200k tick 送出（讀到的 server tick 減段開始是 200k 或 200k＋1）；
     * {@code outsiders} 一則都沒有。只看 server tick 小於 {@code before} 的紀錄（之後的另以 {@link #requireNone} 斷言）。
     */
    static void requirePrompts(Log log, List<ConnectedGameTestPlayer> insiders, List<ConnectedGameTestPlayer> outsiders, int since, String key, int count,
            int before, String label) {
        for (var insider : insiders) {
            var got = log.of(insider).stream().filter(seen -> seen.tick() < before).toList();
            boolean ok = got.size() == count;
            for (int k = 0; ok && k < count; k++) {
                int offset = got.get(k).tick() - since - 200 * (k + 1);
                ok = got.get(k).key().equals(key) && (offset == 0 || offset == 1);
            }
            if (!ok) throw new GameTestException("M9_WAIT_PROMPT_WRONG（" + label + "）：艙內參與者 " + insider.player().getName().getString() + " 要在段開始（tick " + since
                    + "）後第 200、400… tick 各恰收到一則 " + key + "（共 " + count + " 則）：" + got);
        }
        requireNone(log, outsiders, Integer.MIN_VALUE, before, label + "（艙外的參與者）");
    }

    /**
     * 擋住的原因要等目的世界預載完成才成立的類別（OCCUPIED、CONFIRMING、UNSTABLE）：預載的時間不定（CI 上常超過 200 ticks），所以只要求從 server tick {@code establishedAt}
     * 當下或之後的第一個時點起連續 {@code count} 個時點，{@code insiders} 每人各恰收到一則 {@code key}；之前的時點只能是 {@link #LOADING}（預載）；每則提示都落在時點上
     * （段開始後 200k 或 200k＋1 讀到）、同一個時點至多一則。{@code outsiders} 一則都沒有。只看 server tick 小於 {@code before} 的紀錄。回傳第一個要求的時點（段開始後的 tick 數）。
     */
    static int requireSlots(Log log, List<ConnectedGameTestPlayer> insiders, List<ConnectedGameTestPlayer> outsiders, int since, int establishedAt, String key, int count,
            int before, String label) {
        int first = Math.max(1, (establishedAt - since + 199) / 200);
        for (var insider : insiders) {
            var got = log.of(insider).stream().filter(seen -> seen.tick() < before).toList();
            var bySlot = new LinkedHashMap<Integer, String>();
            String problem = null;
            for (var seen : got) {
                int offset = seen.tick() - since;
                int slot = offset / 200;
                if (slot < 1 || offset % 200 > 1) { problem = "不在時點上：" + seen; break; }
                if (bySlot.put(slot, seen.key()) != null) { problem = "同一個時點不只一則：" + seen; break; }
                if (slot < first && !seen.key().equals(LOADING)) { problem = "原因成立之前的時點只能是預載：" + seen; break; }
                if (slot >= first && !seen.key().equals(key)) { problem = "類別不符：" + seen; break; }
            }
            for (int slot = first; problem == null && slot < first + count; slot++)
                if (!bySlot.containsKey(slot)) problem = "時點 " + (200 * slot) + " 沒有提示";
            if (problem == null && bySlot.keySet().stream().anyMatch(slot -> slot >= first + count)) problem = "要求的時點之後還有提示";
            if (problem != null) throw new GameTestException("M9_WAIT_PROMPT_WRONG（" + label + "）：艙內參與者 " + insider.player().getName().getString() + "（段開始 tick " + since
                    + "，原因成立 tick " + establishedAt + "，第一個要求的時點 " + (200 * first) + "）：" + problem + "；全部：" + got);
        }
        requireNone(log, outsiders, Integer.MIN_VALUE, before, label + "（艙外的參與者）");
        return 200 * first;
    }

    /**
     * {@code players} 在 server tick [{@code from}, {@code before}) 讀到的 M9 提示（可以沒有）都是 {@code key}、都落在時點上（段開始後 200k 或 200k＋1 讀到）、同一個時點至多一則
     * （T10 Step 0：等待的長度依機器快慢不定時，不寫死則數）。
     */
    static void requireOnlyOnSlots(Log log, List<ConnectedGameTestPlayer> players, int since, int from, int before, String key, String label) {
        for (var player : players) {
            var slots = new java.util.HashSet<Integer>();
            for (var seen : log.of(player)) {
                if (seen.tick() < from || seen.tick() >= before) continue;
                int offset = seen.tick() - since;
                if (!seen.key().equals(key) || offset < 200 || offset % 200 > 1 || !slots.add(offset / 200))
                    throw new GameTestException("M9_WAIT_PROMPT_WRONG（" + label + "）：" + player.player().getName().getString() + " 在 tick " + from + "～" + before
                            + " 只能在時點上收到 " + key + "（段開始 tick " + since + "）：" + seen + "；全部：" + log.of(player));
            }
        }
    }

    /** {@code players} 在 server tick [{@code from}, {@code before}) 讀到的 M9 提示是空的。 */
    static void requireNone(Log log, List<ConnectedGameTestPlayer> players, int from, int before, String label) {
        for (var player : players) {
            var got = log.of(player).stream().filter(seen -> seen.tick() >= from && seen.tick() < before).toList();
            if (!got.isEmpty()) throw new GameTestException("M9_WAIT_PROMPT_UNEXPECTED（" + label + "）：" + player.player().getName().getString()
                    + " 不應收到 M9 提示（tick " + from + "～" + before + "）：" + got);
        }
    }
}
