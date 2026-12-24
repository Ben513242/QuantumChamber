package dev.quantumchamber.exploration;

import dev.quantumchamber.collapse.CollapseDestination;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.universe.UniverseId;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.network.ServerPlayerEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 探險紀錄的記錄點（G2 spec 3.3）。兩個跨越確認點在 {@code COMMITTED} 分支裡、{@code saveCrossedPlayerData} 之前呼叫，紀錄和玩家位置同一次落盤：
 * <ul>
 * <li>M5 原艙通道（{@code PassageService}）：{@link #passageCrossed}；</li>
 * <li>M7 回家與 M8 前往下一個宇宙（{@code HomePassage.commitCrossed}）：{@link #homeCrossed}。</li>
 * </ul>
 * 目的地與出發地都從 session 列取得，不讀 catalog。任何失敗（紀錄損壞、超過上限、取不到目的地、其他例外，含觸發成就時的例外）只記一則 WARN（依玩家與原因去重，
 * {@code SERVER_STOPPED} 清空），不往外丟：旅行、存檔與同一個 tick 的其他參與者都照常。紀錄更新之後對 {@link ExplorationJournal.Update#events()} 的每個事件觸發
 * {@link ExplorationCriterion}（J3）。
 */
public final class ExplorationRecorder {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** WARN 去重：（玩家, 原因）第一次才記。 */
    private static final Set<Warned> WARNED = ConcurrentHashMap.newKeySet();

    enum Reason {
        CORRUPT("紀錄損壞，保留原始資料"),
        CAPPED("宇宙數已達上限 " + ExplorationJournal.MAX_UNIVERSES + "，不新增"),
        NO_DESTINATION("取不到目的宇宙"),
        FAILURE("例外");

        final String text;
        Reason(String text) { this.text = text; }
    }

    private record Warned(UUID player, Reason reason) { }

    private ExplorationRecorder() { }

    /** {@code SERVER_STOPPED} 時清空 WARN 去重表（比照 {@code StartRejectionNotices}；整合伺服器重開世界之後會再記）。 */
    public static void initialize() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> WARNED.clear());
    }

    /** M5 原艙通道的 COMMITTED：目的地取 {@code current.collapse().destination()} 的 Universe，出發地一律 ROOT（M5 的原艙只在原版世界）。 */
    public static void passageCrossed(ServerPlayerEntity player, SessionRecoveryRecord current) {
        try {
            var sid = current.sessionUuid();
            if (current.collapse().destination() instanceof CollapseDestination.Universe universe) arrive(player, sid, universe.id(), ExplorationJournal.FROM_ROOT);
            else warn(player, sid, Reason.NO_DESTINATION, null);
        } catch (RuntimeException failure) {
            warn(player, current == null ? null : current.sessionUuid(), Reason.FAILURE, failure);
        }
    }

    /**
     * M7／M8 的 COMMITTED：{@code general} 為真是前往下一個宇宙（目的地取 {@code current.explore()} 的 {@code Destination.Universe}，出發地
     * {@code current.entryEndpoint().universeId()}），為假是回家。
     */
    public static void homeCrossed(ServerPlayerEntity player, HomeSessionRecord current, boolean general) {
        try {
            var sid = current.sessionUuid();
            if (!general) {
                returnHome(player, sid);
                return;
            }
            var destination = current.explore().map(HomeSessionRecord.Explore::destination).orElse(null);
            if (destination instanceof HomeSessionRecord.Destination.Universe universe)
                arrive(player, sid, universe.id(), current.entryEndpoint().universeId().value().toString());
            else warn(player, sid, Reason.NO_DESTINATION, null);
        } catch (RuntimeException failure) {
            warn(player, current == null ? null : current.sessionUuid(), Reason.FAILURE, failure);
        }
    }

    /** 到達 {@code destination}；{@code from} 是出發宇宙，empty 表示原本世界。J3 的 GameTest 直接呼叫。 */
    public static void universeArrival(ServerPlayerEntity player, UUID session, UniverseId destination, Optional<UniverseId> from) {
        try {
            arrive(player, session, destination, from.map(id -> id.value().toString()).orElse(ExplorationJournal.FROM_ROOT));
        } catch (RuntimeException failure) {
            warn(player, session, Reason.FAILURE, failure);
        }
    }

    /** 回家。J3 的 GameTest 直接呼叫。 */
    public static void homeReturn(ServerPlayerEntity player, UUID session) {
        try {
            returnHome(player, session);
        } catch (RuntimeException failure) {
            warn(player, session, Reason.FAILURE, failure);
        }
    }

    // ---------------------------------------------------------------- 內部（不接例外，由上面的入口接）

    private static void arrive(ServerPlayerEntity player, UUID session, UniverseId destination, String from) {
        dev.quantumchamber.chosen.ChosenUniverses.arrived(player.getUuid(), destination);
        var access = (ExplorationJournalAccess) player;
        var journal = read(player, session, access);
        if (journal == null) return;
        var overworld = player.getServer().getOverworld();
        var update = journal.recordArrival(destination.value(), session, from, overworld.getTime(), ExplorationJournal.dayOf(overworld.getTimeOfDay()));
        if (update.capped()) warn(player, session, Reason.CAPPED, null);
        apply(player, access, journal, update);
    }

    private static void returnHome(ServerPlayerEntity player, UUID session) {
        var access = (ExplorationJournalAccess) player;
        var journal = read(player, session, access);
        if (journal == null) return;
        var overworld = player.getServer().getOverworld();
        apply(player, access, journal, journal.recordHome(session, overworld.getTime(), ExplorationJournal.dayOf(overworld.getTimeOfDay())));
    }

    /**
     * journal 有變才 set；之後對每個事件觸發成就（spec 3.6，依 enum 順序，讓同時達成時的公告順序固定）。同一 session 重放時 events 是空的，不觸發；capped 時 journal 沒變，
     * 但照樣觸發 {@code ARRIVAL}。
     */
    private static void apply(ServerPlayerEntity player, ExplorationJournalAccess access, ExplorationJournal journal, ExplorationJournal.Update update) {
        if (!update.journal().equals(journal)) access.quantumchamber$setExplorationJournal(update.journal());
        for (var event : ExplorationJournal.Event.values()) {
            if (update.events().contains(event)) ExplorationCriterion.INSTANCE.trigger(player, event);
        }
    }

    /** 讀紀錄；損壞時記 WARN、回 null（不覆寫）。 */
    private static ExplorationJournal read(ServerPlayerEntity player, UUID session, ExplorationJournalAccess access) {
        try {
            return access.quantumchamber$getExplorationJournal();
        } catch (IllegalStateException corrupt) {
            warn(player, session, Reason.CORRUPT, corrupt);
            return null;
        }
    }

    private static void warn(ServerPlayerEntity player, UUID session, Reason reason, Throwable cause) {
        var id = player == null ? null : player.getUuid();
        if (!WARNED.add(new Warned(id, reason))) return;
        String message = "探險紀錄沒有更新（{}）；旅行與存檔照常，同一位玩家同一原因只記一次：玩家={} session={}";
        if (cause == null) LOGGER.warn(message, reason.text, id, session);
        else LOGGER.warn(message + " 原因={}", reason.text, id, session, cause.toString(), cause);
    }
}
