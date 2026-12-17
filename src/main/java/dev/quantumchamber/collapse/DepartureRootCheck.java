package dev.quantumchamber.collapse;

import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.chamber.M7HomeFeedback;
import dev.quantumchamber.chamber.StartRejection;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.persistence.FailureText;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 從投影艙出發時檢查原艙 A（投影艙電路 spec 第 4 節、[D-9]、[D-10]、[D-13]）。{@code SuperpositionSessionManager.startHome} 在當站權威之後、暫占之前呼叫 {@link #check}，
 * 艙忙碌與 checked ARMING 之後呼叫 {@link #release}；其他都在這裡。
 * <ul>
 * <li>判定用點回家門的同一個函式（{@code checkRoot(…, true)}，spec 4.2）：READY 照舊出發；LOW、DISABLED、INVALID_STRUCTURE、IDENTITY_MISMATCH、DESTROYED 當場拒絕，
 *     原因走 M9 的被拒提示管道（{@link StartRejection}，對應見 {@link #reason}）；UNKNOWN（A 沒載入）時開一段等待。</li>
 * <li>等待段（{@link Episode}，只在記憶體）：以 B 的（世界、位置）為 key，每段一個新的隨機 SID；只取一張載入 A 的票（{@link #TYPE}，不經 {@code HomeRootTickets}），
 *     範圍是 A 的 {@code homeChunks}，radius 0 只到 FULL、不 tick（plan 讀碼勘誤第 8 點）；計入 {@code reserveRootCoverage} 的額度，取不到時下一次呼叫再試。</li>
 * <li>結束（spec 4.1、4.4、4.5）：checked ARMING、A 不合格、艙忙碌（{@link #release}）；開段起 {@value #TIMEOUT_TICKS} ticks 仍沒判定而 B 仍在要求（最後一次要求距今不超過
 *     {@value #REFRESH_TICKS} ticks）時逾時（直接送「原艙檢查逾時」、B 設重試記號）；B 最後一次要求之後 {@value #STOP_TICKS} ticks 沒再要求（靜默）；{@code /reload}、停服（靜默）。A 判定 READY 之後被 M9 原因擋下時保留，
 *     讓 M9 的自動重試不必每次重新載入 A。</li>
 * <li>不主動刷新 B：A 載入之後，由 B 的定期刷新（20 ticks）再呼叫一次 {@code startHome} 時判定（plan 讀碼勘誤第 7 點）。</li>
 * <li>只在 server thread 使用。入口丟出的例外都在這裡接住、記 WARN（同一原因只記一次），{@code startHome} 照舊拿到結果；{@link #check} 丟出時當成等待、不帶原因。
 *     移除票丟出時保留未清的 refs，下一個 tick 再試，記一則 WARN（比照 {@code HomeRootTickets.Lease.close}）。</li>
 * </ul>
 */
public final class DepartureRootCheck {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** B 的定期刷新間隔：最後一次要求距今不超過這麼多 ticks，才算「B 仍在要求」（逾時只在這時成立，[D-9]）。 */
    static final int REFRESH_TICKS = 20;
    /** B 停止要求的判定（spec 4.5）：最後一次要求之後超過這麼多 ticks 沒再要求就靜默釋放（B 定期刷新間隔的 2 倍）。 */
    static final int STOP_TICKS = 40;
    /** 開段起 A 仍沒判定出來的逾時（spec 4.3）。 */
    static final int TIMEOUT_TICKS = 200;
    /** 載入 A 的票（argument 是等待段的 SID）；不持久化。 */
    static final ChunkTicketType<UUID> TYPE = ChunkTicketType.create("quantumchamber_root_check", Comparator.comparing(UUID::toString));

    /** 加票與移除票（testmod 同 package 的 fixture 以 {@link #backendForTest} 換掉；生產程式只用 {@link #NATIVE}）。 */
    interface Backend {
        void add(ServerWorld world, ChunkPos pos, UUID sid);
        void remove(ServerWorld world, ChunkPos pos, UUID sid);
    }

    static final Backend NATIVE = new Backend() {
        @Override public void add(ServerWorld world, ChunkPos pos, UUID sid) { world.getChunkManager().addTicket(TYPE, pos, 0, sid); }
        @Override public void remove(ServerWorld world, ChunkPos pos, UUID sid) { world.getChunkManager().removeTicket(TYPE, pos, 0, sid); }
    };
    /** 之後開的段用的 backend；每段在取票時記下自己的，移除時用同一個。 */
    private static Backend backend = NATIVE;

    /** testmod 用：換掉之後取票的 backend。 */
    static void backendForTest(Backend replacement) { backend = Objects.requireNonNull(replacement, "backend"); }

    /** 一次核對的結果。 */
    public enum Outcome { PROCEED, WAIT, REJECT }

    /** {@link #check} 的回傳：{@code reason} 是這次要經 M9 管道記下的原因（WAIT 只有開段那一次帶「檢查中」；REJECT 一定帶）。 */
    public record Verdict(Outcome outcome, Optional<StartRejection> reason) {
        public Verdict {
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(reason, "reason");
        }
    }

    /** 等待段在一個 server tick 的處置（{@link #next}）。 */
    enum Action { KEEP, RELEASE_SILENT, TIMEOUT }

    /**
     * {@link #check} 依 A 的這次判定對這個 B 的等待段做什麼（{@link #plan}）：直接出發；記下已判定再出發；開新的一段；沿用；判定過之後 A 又沒載入、重新起算逾時再沿用；拒絕。
     */
    enum Step { PROCEED, JUDGED, OPEN, CONTINUE, RESTART, REJECT }

    /** {@link #plan} 的結果：{@code releaseStale} 時先釋放屬於另一座 A 的舊段（同一個 B 位置換成另一座艙的投影），再照 {@code step} 處理。 */
    record Plan(boolean releaseStale, Step step) { }

    private static final Verdict PROCEED = new Verdict(Outcome.PROCEED, Optional.empty());
    private static final Verdict WAIT_SILENT = new Verdict(Outcome.WAIT, Optional.empty());

    private static final Map<MinecraftServer, State> servers = new IdentityHashMap<>();
    private static boolean initialized;

    private DepartureRootCheck() {}

    /** 生命週期比照 {@code HomeRootTickets.initialize}：開服建立狀態、每個 tick 開頭處理等待段、{@code /reload} 與停服釋放全部、停服之後移除。 */
    public static void initialize() {
        if (initialized) return;
        initialized = true;
        ServerLifecycleEvents.SERVER_STARTED.register(server -> servers.put(server, new State()));
        ServerTickEvents.START_SERVER_TICK.register(DepartureRootCheck::tick);
        ServerLifecycleEvents.START_DATA_PACK_RELOAD.register((server, resources) -> releaseAll(server, false));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> releaseAll(server, true));
        ServerLifecycleEvents.SERVER_STOPPED.register(servers::remove);
    }

    // ---------------------------------------------------------------- 純規則

    /**
     * 等待段在 {@code now} 的處置（spec 4.3、4.5、[D-9]）：B 最後一次要求之後超過 {@value #STOP_TICKS} ticks 沒再要求 → 靜默釋放；否則 A 還沒判定出來、開段起滿
     * {@value #TIMEOUT_TICKS} ticks、而且 B 仍在要求（最後一次要求距今不超過 {@value #REFRESH_TICKS} ticks）→ 逾時；否則保留。B 在逾時前不久停止要求時不逾時，
     * 等它超過 {@value #STOP_TICKS} ticks 靜默釋放（B 自己放棄不提示、不設記號）。
     */
    static Action next(int now, int startTick, int lastRequestTick, boolean judged) {
        if (now - lastRequestTick > STOP_TICKS) return Action.RELEASE_SILENT;
        if (!judged && now - startTick >= TIMEOUT_TICKS && now - lastRequestTick <= REFRESH_TICKS) return Action.TIMEOUT;
        return Action.KEEP;
    }

    /**
     * {@link #check} 的分支（純函式）。{@code waitingFor} 是這個 B 現有等待段的 A（沒有時是 null），{@code judged} 是它是否已判定過 READY。
     * <ul>
     * <li>現有的段屬於另一座 A：先釋放（{@code releaseStale}），之後當成沒有段。</li>
     * <li>READY：有段時 {@link Step#JUDGED}（記下已判定，段保留到 checked ARMING），沒有段時 {@link Step#PROCEED}。</li>
     * <li>UNKNOWN：沒有段時 {@link Step#OPEN}；有段而且判定過（A 又沒載入，例如沒取到票、A 只靠別人載入）時 {@link Step#RESTART}，重新起算逾時，不讓它停在等待卻不會逾時；
     *     否則 {@link Step#CONTINUE}。</li>
     * <li>其他：{@link Step#REJECT}。</li>
     * </ul>
     */
    static Plan plan(HomeEndpointAuthority.RootStatus status, ChamberOriginAuthority waitingFor, ChamberOriginAuthority root, boolean judged) {
        Objects.requireNonNull(root, "root");
        boolean stale = waitingFor != null && !waitingFor.equals(root);
        boolean waiting = waitingFor != null && !stale;
        var step = switch (Objects.requireNonNull(status, "status")) {
            case READY -> waiting ? Step.JUDGED : Step.PROCEED;
            case UNKNOWN -> !waiting ? Step.OPEN : judged ? Step.RESTART : Step.CONTINUE;
            default -> Step.REJECT;
        };
        return new Plan(stale, step);
    }

    /** A 的判定 → 出發被拒的原因（spec 4.3）。READY 與 UNKNOWN 不是拒絕。 */
    static StartRejection reason(HomeEndpointAuthority.RootStatus status) {
        return switch (Objects.requireNonNull(status, "status")) {
            case LOW -> StartRejection.ROOT_UNPOWERED;
            case DISABLED -> StartRejection.ROOT_DISABLED;
            case INVALID_STRUCTURE -> StartRejection.ROOT_INVALID;
            case IDENTITY_MISMATCH -> StartRejection.ROOT_UNVERIFIED;
            case DESTROYED -> StartRejection.ROOT_DESTROYED;
            case READY, UNKNOWN -> throw new IllegalArgumentException(status + " 不是出發被拒的原因");
        };
    }

    // ---------------------------------------------------------------- 入口

    /**
     * 核對 A（spec 4.1 第 2 步）。{@code entry}、{@code entryPos} 是 B 的世界與 Controller 位置，{@code requested} 是這次要出發的參與者（逾時提示的對象）。分支見 {@link #plan}：
     * <ul>
     * <li>READY：有等待段時記下已判定、更新最後要求的 tick（段保留到 checked ARMING）；回 PROCEED。</li>
     * <li>UNKNOWN：沒有等待段時開一段並試著取票，回 WAIT 帶「檢查中」；有就更新最後要求的 tick、還沒取到票時再試一次，回 WAIT 不帶原因。</li>
     * <li>其他：釋放等待段，回 REJECT 帶對應的原因。</li>
     * </ul>
     * 丟出的例外在這裡接住、記 WARN，回 WAIT 不帶原因。
     */
    public static Verdict check(MinecraftServer server, ServerWorld entry, BlockPos entryPos, ChamberOriginAuthority root, List<UUID> requested) {
        var state = servers.get(server);
        try {
            var status = HomeEndpointAuthority.checkRoot(server, root, true);
            var key = new Key(entry.getRegistryKey(), entryPos);
            int now = server.getTicks();
            var episode = state == null ? null : state.episodes.get(key);
            var plan = plan(status, episode == null ? null : episode.root, root, episode != null && episode.judged);
            if (plan.releaseStale()) {
                state.release(server, key);
                episode = null;
            }
            switch (plan.step()) {
                case PROCEED -> { return PROCEED; }
                case JUDGED -> {
                    episode.judged = true;
                    episode.requested(now, requested);
                    return PROCEED;
                }
                case OPEN -> {
                    if (state == null || state.stopping) return WAIT_SILENT;
                    episode = new Episode(root, now, requested);
                    state.episodes.put(key, episode);
                    state.acquire(server, episode);
                    return new Verdict(Outcome.WAIT, Optional.of(StartRejection.ROOT_CHECKING));
                }
                case RESTART, CONTINUE -> {
                    if (plan.step() == Step.RESTART) {
                        episode.judged = false;
                        episode.startTick = now;
                    }
                    episode.requested(now, requested);
                    state.acquire(server, episode);
                    return WAIT_SILENT;
                }
                default -> {
                    if (state != null) state.release(server, key);
                    return new Verdict(Outcome.REJECT, Optional.of(reason(status)));
                }
            }
        } catch (RuntimeException failure) {
            warn(state, "核對原艙", failure);
            return WAIT_SILENT;
        }
    }

    /** 釋放 B 的等待段（checked ARMING、艙忙碌）：沒有時不做事；有就移除票、歸還額度、移除等待段。丟出的例外在這裡接住、記 WARN。 */
    public static void release(MinecraftServer server, ServerWorld entry, BlockPos entryPos) {
        var state = servers.get(server);
        try {
            if (state != null) state.release(server, new Key(entry.getRegistryKey(), entryPos));
        } catch (RuntimeException failure) { warn(state, "釋放等待段", failure); }
    }

    /** 唯讀（testmod 斷言用）：B 現在有沒有等待段。 */
    public static boolean waiting(MinecraftServer server, RegistryKey<World> entryWorld, BlockPos entryPos) {
        var state = servers.get(server);
        return state != null && state.episodes.containsKey(new Key(entryWorld, entryPos));
    }

    /** 唯讀（testmod 斷言用）：目前持有票（含移除失敗、等下一個 tick 再試的）的等待段數。 */
    public static int tickets(MinecraftServer server) {
        var state = servers.get(server);
        if (state == null) return 0;
        int count = 0;
        for (var episode : state.episodes.values()) if (episode.lease != null && episode.lease.held()) count++;
        for (var lease : state.closing) if (lease.held()) count++;
        return count;
    }

    // ---------------------------------------------------------------- server tick 與生命週期

    private static void tick(MinecraftServer server) {
        var state = servers.get(server);
        if (state == null) return;
        state.retryClosing(server);
        int now = server.getTicks();
        for (var key : List.copyOf(state.episodes.keySet())) {
            var episode = state.episodes.get(key);
            if (episode == null) continue;
            try {
                switch (next(now, episode.startTick, episode.lastRequestTick, episode.judged)) {
                    case KEEP -> { }
                    case RELEASE_SILENT -> state.release(server, key);
                    case TIMEOUT -> timeout(server, state, key, episode);
                }
            } catch (RuntimeException failure) { warn(state, "等待段的 tick", failure); }
        }
    }

    /** 逾時（spec 4.3、4.4、[D-9]）：在線的參與者收到「原艙檢查逾時」，B 的 Controller 已載入而且是 PROJECTION 時設重試記號，最後釋放。 */
    private static void timeout(MinecraftServer server, State state, Key key, Episode episode) {
        try {
            var players = server.getPlayerManager();
            for (var id : episode.requested) M7HomeFeedback.actionbar(players.getPlayer(id), M7HomeFeedback.Reason.CHECK_TIMEOUT);
            var world = server.getWorld(key.world());
            if (world != null) {
                var chunk = world.getChunkManager().getWorldChunk(key.pos().getX() >> 4, key.pos().getZ() >> 4);
                if (chunk != null && chunk.getBlockEntity(key.pos()) instanceof ChamberControllerBlockEntity controller
                        && controller.instanceKind() == ChamberInstanceKind.PROJECTION) controller.requireCandidateRetryLow();
            }
        } finally { state.release(server, key); }
    }

    /** {@code /reload}（{@code stop=false}）與停服（{@code stop=true}）：靜默釋放全部等待段。停服之後不再開段，剩下沒清掉的票再試最後一次、仍不行時記 ERROR。 */
    private static void releaseAll(MinecraftServer server, boolean stop) {
        var state = servers.get(server);
        if (state == null) return;
        try {
            state.stopping = stop;
            for (var key : List.copyOf(state.episodes.keySet())) state.release(server, key);
            if (stop) {
                state.retryClosing(server);
                for (var lease : state.closing)
                    LOGGER.error(CollapseService.TICK_LOG_MARKER, "原艙檢查的載入票停止時仍未釋放：SID={} refs={}", lease.sid, lease.refs);
            }
        } catch (RuntimeException failure) { warn(state, stop ? "停服釋放等待段" : "/reload 釋放等待段", failure); }
    }

    /** 入口的例外：記 WARN，同一個原因（動作＋{@link FailureText#dedupeKey}）只記一次。 */
    private static void warn(State state, String what, RuntimeException failure) {
        var key = what + "｜" + FailureText.dedupeKey(failure);
        if (state != null) {
            if (key.equals(state.lastWarning)) return;
            state.lastWarning = key;
        }
        LOGGER.warn(CollapseService.TICK_LOG_MARKER, "從投影艙出發的原艙檢查丟出例外（{}；同一個原因只記一次），出發照舊拒絕或等待：{}", what, FailureText.describe(failure), failure);
    }

    // ---------------------------------------------------------------- 狀態

    /** 等待段的 key：B 的世界 key 與 Controller 座標。 */
    private record Key(RegistryKey<World> world, BlockPos pos) {
        Key {
            Objects.requireNonNull(world, "world");
            pos = pos.toImmutable();
        }
    }

    /** 一段連續的出發要求（spec 4.1「等待段」）。 */
    private static final class Episode {
        final UUID sid = UUID.randomUUID();
        final ChamberOriginAuthority root;
        final Set<ChunkPos> chunks;
        int startTick;
        int lastRequestTick;
        boolean judged;
        List<UUID> requested;
        /** 已取到的票；還沒取到（額度不夠）時是 null。 */
        Lease lease;

        Episode(ChamberOriginAuthority root, int now, List<UUID> requested) {
            this.root = root;
            this.chunks = PassageTransferPolicy.homeChunks(new ChamberFrame(root.controllerPos(), root.facing()));
            this.startTick = now;
            requested(now, requested);
        }

        void requested(int now, List<UUID> participants) {
            lastRequestTick = now;
            requested = List.copyOf(participants);
        }
    }

    /** 一段等待段在主世界加的票與它的額度（SID 是等待段的 SID）。全部移除之後才歸還額度。 */
    private static final class Lease {
        final UUID sid;
        final ServerWorld world;
        final Backend backend;
        final Set<ChunkPos> refs = new LinkedHashSet<>();
        boolean coverage = true;
        boolean warned;

        Lease(UUID sid, ServerWorld world, Backend backend) { this.sid = sid; this.world = world; this.backend = backend; }

        boolean held() { return !refs.isEmpty(); }

        /** 移除全部的票，清空之後歸還額度。移除丟出時保留沒清掉的 refs，丟出第一個例外。 */
        void close(MinecraftServer server) {
            RuntimeException failed = null;
            for (var chunk : List.copyOf(refs)) {
                try {
                    backend.remove(world, chunk, sid);
                    refs.remove(chunk);
                } catch (RuntimeException failure) {
                    if (failed == null) failed = failure; else failed.addSuppressed(failure);
                }
            }
            if (refs.isEmpty() && coverage) {
                CorridorPageManager.forServer(server).releaseRootCoverage(sid);
                coverage = false;
            }
            if (failed != null) throw failed;
        }

        void warnOnce(RuntimeException failure) {
            if (warned) return;
            warned = true;
            LOGGER.warn(CollapseService.TICK_LOG_MARKER, "原艙檢查的載入票移除失敗，保留未清 refs 下一個 tick 再試：SID={} refs={}", sid, refs, failure);
        }
    }

    /** 每個 server 的等待段（只在 server thread）。 */
    private static final class State {
        final Map<Key, Episode> episodes = new LinkedHashMap<>();
        /** 已結束、但移除票丟出而還有 refs 的票：每個 tick 再試。 */
        final List<Lease> closing = new ArrayList<>();
        boolean stopping;
        String lastWarning;

        /**
         * 還沒取到票時試著取（額度不夠就等下一次呼叫）。不丟出：取額度丟出時記 WARN，當成還沒取到、下一次呼叫再試（開段那一次照舊回「檢查中」）；加票丟出時把已加的撤掉
         * （撤不掉的交 {@link #closing}），記 WARN，這段照舊等待。
         */
        void acquire(MinecraftServer server, Episode episode) {
            if (episode.lease != null || stopping) return;
            var world = server.getOverworld();
            if (world == null) return;
            boolean reserved;
            try { reserved = CorridorPageManager.forServer(server).reserveRootCoverage(episode.sid, world.getRegistryKey(), episode.chunks); }
            catch (RuntimeException failure) {
                warn(this, "取原艙載入票的額度", failure);
                return;
            }
            if (!reserved) return;
            var lease = new Lease(episode.sid, world, backend);
            episode.lease = lease;
            try {
                for (var chunk : episode.chunks) {
                    // 先記責任：底層已加票才丟出時，移除同 SID 的票仍可回復。
                    lease.refs.add(chunk);
                    lease.backend.add(world, chunk, episode.sid);
                }
            } catch (RuntimeException failure) {
                episode.lease = null;
                close(server, lease);
                warn(this, "取原艙的載入票", failure);
            }
        }

        /** 移除這個 B 的等待段與它的票。不丟出。 */
        void release(MinecraftServer server, Key key) {
            var episode = episodes.remove(key);
            if (episode == null || episode.lease == null) return;
            var lease = episode.lease;
            episode.lease = null;
            close(server, lease);
        }

        private void close(MinecraftServer server, Lease lease) {
            try { lease.close(server); }
            catch (RuntimeException failure) {
                if (lease.held() || lease.coverage) closing.add(lease);
                lease.warnOnce(failure);
            }
        }

        void retryClosing(MinecraftServer server) {
            for (var lease : List.copyOf(closing)) {
                try {
                    lease.close(server);
                    closing.remove(lease);
                } catch (RuntimeException failure) { lease.warnOnce(failure); }
            }
        }
    }
}
