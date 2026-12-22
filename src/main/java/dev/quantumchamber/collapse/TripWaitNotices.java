package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseService.TICK_LOG_MARKER;

import dev.quantumchamber.chamber.M9Feedback;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 1.3.3 S11：選門之後等待的提示。節奏與準備的等待提示相同（{@link PrepareTimeout#waitPromptDue}：這一段等待滿 200 ticks 送第一則，之後每 200 ticks），對象是當下在艙內的原參與者
 * （沒有人在艙內就沒有人收到）。內容寫明在等什麼（{@link #reason}）。只送出、不寫任何狀態；送不出時只記 DEBUG。只在 server thread 使用。
 */
final class TripWaitNotices {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");

    private TripWaitNotices() {}

    /**
     * 來源艙的訊號 → 提示（純函式）：沒電、停用、結構不完整各一則；訊號 OK（條件已恢復，還在自動繼續的退避或寫入的退避裡）是「即將繼續」；來源艙沒載入時不提示
     * （艙內不會有人）。
     */
    static Optional<M9Feedback.Message> reason(SourceSignal signal) {
        return switch (signal) {
            case LOW -> Optional.of(M9Feedback.Message.TRIP_WAIT_UNPOWERED);
            case DISABLED -> Optional.of(M9Feedback.Message.TRIP_WAIT_DISABLED);
            case INVALID -> Optional.of(M9Feedback.Message.TRIP_WAIT_STRUCTURE);
            case OK -> Optional.of(M9Feedback.Message.TRIP_WAIT_RESUMING);
            case NOT_LOADED -> Optional.empty();
        };
    }

    /**
     * @param since 這一段等待開始的 server tick（{@link TripWait#since}；負數時不送）
     * @param signal 來源艙當下的訊號（只在要送時才讀）
     * @param inside 艙內的原參與者（只在要送時才讀）
     * @param available 沒有被別趟旅程占用；被占用的人不會讓旅程繼續，不對他說「即將繼續」
     */
    static void send(MinecraftServer server, long since, long now, Supplier<SourceSignal> signal, Supplier<Set<UUID>> inside, Predicate<UUID> available) {
        if (!PrepareTimeout.waitPromptDue(since, now)) return;
        try {
            var players = inside.get().stream().filter(available).toList();
            if (players.isEmpty()) return;
            var message = reason(signal.get());
            if (message.isEmpty()) return;
            for (var id : players) M9Feedback.actionbar(server.getPlayerManager().getPlayer(id), message.get());
        } catch (RuntimeException failure) {
            LOGGER.debug(TICK_LOG_MARKER, "S11 等待提示沒有送出：{}", failure.toString());
        }
    }
}
