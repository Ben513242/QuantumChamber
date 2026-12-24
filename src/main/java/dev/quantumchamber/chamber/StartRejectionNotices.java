package dev.quantumchamber.chamber;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M9 出發被拒的提示（spec 3.3、3.4、[D-7]、[D-27]）：去重、同一 tick 的紀錄、清除與送出。供電協調器只呼叫 {@link #observe}（包住 {@code start}）、
 * {@link #beginRefresh}／{@link #endRefresh}（一次刷新的前後）；{@code ChamberControllerBlock.onUse} 呼叫 {@link #controllerClicked}。只在 server thread 使用；
 * 紀錄只在記憶體、不持久化，{@code SERVER_STOPPED} 時全部清空（{@link #initialize}）。
 * <ul>
 * <li>去重：以 Controller 所在維度 key＋座標為 key，記上一則的類別與送出的 server tick；沒有紀錄、類別不同或距上一則 ≥ {@value #RESEND_TICKS} ticks 時送出
 *     並更新紀錄（{@link #shouldSend}）。</li>
 * <li>清除：同一座 Controller 的 {@code start} 回 REJECTED 以外的結果，或一次刷新沒有走到 {@code start}。回 REJECTED 但原因不提示（spec 3.2 的「其餘」，同一 tick 的
 *     競態）時不送、紀錄不動。</li>
 * <li>同一 tick（[D-27]）：被拒的類別連同 server tick 記在紀錄上（不論這次是否因去重而沒有送出），並記下這個 tick 實際送出的對象，給 {@code onUse} 查
 *     （{@link #sameTick}、{@link #onUseSends}）。{@code onUse} 的個別送出不更新送出時間。</li>
 * </ul>
 * 只讀（spec 3.4）：不改 {@code start} 的回傳、比較器、registry、journal、方塊、暫占或走廊；提示的計算與送出丟出例外時接住，只記 DEBUG。
 */
public final class StartRejectionNotices {
    /** 同一原因的重送間隔（server ticks）；協調器每 20 ticks 刷新一次，所以約每 10 秒一則。 */
    static final int RESEND_TICKS = 200;
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** 供電協調器與 Controller 共用的紀錄（server thread）。 */
    static final StartRejectionNotices INSTANCE = new StartRejectionNotices();

    /** 紀錄的 key：Controller 所在的維度 key 與座標（不持有世界物件）。 */
    public record Key(RegistryKey<World> world, BlockPos pos) {
        public Key {
            Objects.requireNonNull(world, "world");
            pos = pos.toImmutable();
        }
    }

    /** 一座 Controller 的紀錄：上一則的類別與送出的 tick、最近一次被拒的 tick、那個 tick 實際送出的對象。 */
    record Entry(StartRejection category, int sentTick, int rejectedTick, Set<UUID> sentThisTick) { }

    /** 同一 tick 的查詢結果：這個 tick 被拒的類別與已送出的對象（[D-27]）。 */
    public record SameTick(StartRejection category, Set<UUID> sent) { }

    private final Map<Key, Entry> entries = new HashMap<>();
    /** 這一次刷新已走到 {@code start} 的 Controller（{@link #begin} 清掉、{@link #started} 記下、{@link #end} 讀）。 */
    private final Set<Key> started = new HashSet<>();

    StartRejectionNotices() { }

    /** 註冊 {@code SERVER_STOPPED}：清空全部紀錄（不持久化）。 */
    public static void initialize() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> INSTANCE.clearAll());
    }

    // ---------------------------------------------------------------- 純規則

    /** 去重（spec 3.3）：沒有紀錄、類別和上一則不同、或距上一則 ≥ {@value #RESEND_TICKS} ticks 時送出。 */
    static boolean shouldSend(Entry previous, StartRejection category, int now) {
        return previous == null || previous.category() != category || now - previous.sentTick() >= RESEND_TICKS;
    }

    /** 提示音（1.6.0 C4）：同一個原因每 10 秒重送的文字不再響一次；「正在檢查」還不是被拒。 */
    static boolean soundsFirstTime(Entry previous, StartRejection category) {
        return category != StartRejection.ROOT_CHECKING && (previous == null || previous.category() != category);
    }

    /** {@code onUse}（[D-27]）：點擊者不在這個 tick 已送出的對象之內時，由 {@code onUse} 對他送一則。 */
    static boolean onUseSends(SameTick tick, UUID clicker) {
        return !tick.sent().contains(clicker);
    }

    // ---------------------------------------------------------------- 紀錄

    /**
     * 這座 Controller 在 {@code now} 被拒、原因是 {@code category}：依去重決定送不送並更新紀錄，回傳要送的對象（{@code online} 的複本；不送時是空集合）。
     * 不送時紀錄的送出 tick 不變、被拒 tick 改成 {@code now}；這個 tick 稍早已送過同一類時，保留那一批對象。
     */
    Set<UUID> rejected(Key key, StartRejection category, int now, Collection<UUID> online) {
        var previous = entries.get(key);
        if (shouldSend(previous, category, now)) {
            var sent = Set.copyOf(online);
            entries.put(key, new Entry(category, now, now, sent));
            return sent;
        }
        var kept = previous.rejectedTick() == now ? previous.sentThisTick() : Set.<UUID>of();
        entries.put(key, new Entry(category, previous.sentTick(), now, kept));
        return Set.of();
    }

    /** 這座 Controller 在 {@code now} 這個 tick 的被拒類別與已送出的對象；這個 tick 沒有被拒時回空。 */
    Optional<SameTick> sameTick(Key key, int now) {
        var entry = entries.get(key);
        return entry != null && entry.rejectedTick() == now ? Optional.of(new SameTick(entry.category(), entry.sentThisTick())) : Optional.empty();
    }

    /** 清掉這座 Controller 的紀錄。 */
    void clear(Key key) { entries.remove(key); }

    /** 一次刷新開始。 */
    void begin(Key key) { started.remove(key); }

    /** 這次刷新走到了 {@code start}。 */
    void started(Key key) { started.add(key); }

    /** 一次刷新結束：沒有走到 {@code start} 時清掉紀錄。 */
    void end(Key key) {
        if (!started.remove(key)) entries.remove(key);
    }

    /** 全部清空（{@code SERVER_STOPPED}）。 */
    void clearAll() {
        entries.clear();
        started.clear();
    }

    // ---------------------------------------------------------------- 協調器與 Controller 的入口

    /**
     * G1 spec 第 7 節：這座 Controller 最近一次出發被拒的類別（不限這個 tick；清除規則見類別說明）。沒有紀錄時回空。
     * 只讀：不清除、不送訊息、不改紀錄（和 {@link #controllerClicked}、{@link #observe} 不同）。只在 server thread 使用。
     */
    public static Optional<StartRejection> lastCategory(ServerWorld world, BlockPos pos) {
        return Optional.ofNullable(INSTANCE.entries.get(new Key(world.getRegistryKey(), pos))).map(Entry::category);
    }

    /** 供電協調器的一次刷新開始（{@code ChamberPowerCoordinator.refresh}）。 */
    public static void beginRefresh(ServerWorld world, BlockPos pos) {
        INSTANCE.begin(new Key(world.getRegistryKey(), pos));
    }

    /** 供電協調器的一次刷新結束：這次沒有走到 {@code start} 時清掉紀錄（spec 3.3）。 */
    public static void endRefresh(ServerWorld world, BlockPos pos) {
        INSTANCE.end(new Key(world.getRegistryKey(), pos));
    }

    /**
     * 包住協調器對 {@code start} 的呼叫（原艙 {@code reconcile} 與投影艙 {@code startEntry}）：呼叫之前先讀一次 gateway 的被拒原因（丟掉別處直接呼叫 {@code start} 留下的），
     * 回來之後立刻再讀，依結果清除、去重、送出。{@code start} 本身照舊呼叫一次，回傳值與丟出的例外原樣交回；提示的處理丟出例外時只記 DEBUG（spec 3.4）。
     */
    public static ChamberSessionGateway.StartResult observe(ServerWorld world, ChamberControllerBlockEntity controller, List<UUID> participants,
                                                            Supplier<ChamberSessionGateway.StartResult> start) {
        try { ChamberSessions.gateway().consumeStartRejection(world, controller); }
        catch (RuntimeException failure) { LOGGER.debug("出發被拒的提示：丟掉舊紀錄時丟出例外（不影響出發）：{}", failure.toString()); }
        var result = start.get();
        try { INSTANCE.handle(world, controller, participants, result); }
        catch (RuntimeException failure) { LOGGER.debug("出發被拒的提示沒有處理（不影響出發）：{}", failure.toString()); }
        return result;
    }

    private void handle(ServerWorld world, ChamberControllerBlockEntity controller, List<UUID> participants, ChamberSessionGateway.StartResult result) {
        var key = new Key(world.getRegistryKey(), controller.getPos());
        started(key);
        var reason = ChamberSessions.gateway().consumeStartRejection(world, controller);
        if (result != ChamberSessionGateway.StartResult.REJECTED) {
            clear(key);
            return;
        }
        if (reason.isEmpty()) return;
        var players = world.getServer().getPlayerManager();
        var online = new ArrayList<PlayerEntity>();
        for (var id : participants) {
            var player = players.getPlayer(id);
            if (player != null) online.add(player);
        }
        var previous = entries.get(key);
        boolean sound = soundsFirstTime(previous, reason.get());
        var targets = rejected(key, reason.get(), world.getServer().getTicks(), online.stream().map(PlayerEntity::getUuid).toList());
        for (var player : online) if (targets.contains(player.getUuid())) send(player, reason.get(), sound);
    }

    /**
     * {@code ChamberControllerBlock.onUse}（[D-27]）：門切換之後，這座 Controller 在同一個 server tick 出發被拒時回 true（呼叫端不送艙體字句），並在點擊者不在協調器
     * 這個 tick 已送出的對象之內時對他送該類別的提示。沒有同 tick 的被拒、或查詢丟出例外時回 false（照舊送艙體字句）。
     */
    public static boolean controllerClicked(ServerWorld world, BlockPos pos, PlayerEntity player) {
        try {
            var tick = INSTANCE.sameTick(new Key(world.getRegistryKey(), pos), world.getServer().getTicks());
            if (tick.isEmpty()) return false;
            if (onUseSends(tick.get(), player.getUuid())) send(player, tick.get().category(), tick.get().category() != StartRejection.ROOT_CHECKING);
            return true;
        } catch (RuntimeException failure) {
            LOGGER.debug("出發被拒的提示：Controller 的同 tick 查詢丟出例外，照舊送艙體字句：{}", failure.toString());
            return false;
        }
    }

    /**
     * 送一則被拒提示（所有送出都經這裡；testmod 的 {@code StartRejectionPromptSwitchMixin} 在開頭依開關取消，見證「只讀」）。以類別的完整 key 送 actionbar（投影艙電路 spec 4.3：
     * 原艙檢查的類別不是 {@code m9.} 開頭）；比照 {@link M9Feedback#actionbar}，玩家是 null 或送出丟出時不做事（只記 DEBUG）。
     */
    private static void send(PlayerEntity player, StartRejection category, boolean sound) {
        if (player == null) return;
        try { player.sendMessage(Text.translatable(category.key()), true); }
        catch (RuntimeException failure) { LOGGER.debug("出發被拒的提示沒有送出（{}）：{}", category, failure.toString()); }
        if (sound) TripSounds.REFUSED.play(player);
    }
}
