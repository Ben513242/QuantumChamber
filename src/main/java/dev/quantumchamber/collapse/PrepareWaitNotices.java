package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseService.TICK_LOG_MARKER;

import dev.quantumchamber.chamber.M9Feedback;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M9 T9（spec 2.5、[D-6]、[D-28]）：準備的等待提示的送出。舊列（{@code CollapseService}）、一般門列與 HOME 列（{@code HomePassage}）在 PREPARE 這個 tick 停在等待時呼叫
 * {@link #send}：時點（{@link PrepareTimeout#waitPrompt}）與擁有門的條件都成立，才對艙內的原參與者各送一則這一類的 actionbar。只送出、不寫任何狀態；送不出時只記 DEBUG
 * （比照 {@code M7HomeFeedback.actionbar}；帶 {@link CollapseService#TICK_LOG_MARKER}，collapse package 的 log 規則）。只在 server thread 使用。
 */
final class PrepareWaitNotices {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");

    private PrepareWaitNotices() {}

    /**
     * @param since 這一段 PREPARE 開始的 server tick（不在 PREPARE 時是負數，不送）
     * @param ownsDoor PREPARE 擁有出發艙的門（舊列 {@code OriginDoors.door} 的 owns；一般門列與 HOME 列 {@code HomePassage.owns}）
     * @param inside 艙內的原參與者（只在要送時才讀）
     */
    static void send(MinecraftServer server, long since, long now, boolean ownsDoor, WaitReason.Category category, Supplier<Set<UUID>> inside) {
        if (!PrepareTimeout.waitPrompt(since, now, ownsDoor)) return;
        try {
            for (var id : inside.get()) M9Feedback.actionbar(server.getPlayerManager().getPlayer(id), category.message());
        } catch (RuntimeException failure) {
            LOGGER.debug(TICK_LOG_MARKER, "M9 等待提示沒有送出（{}）：{}", category, failure.toString());
        }
    }
}
