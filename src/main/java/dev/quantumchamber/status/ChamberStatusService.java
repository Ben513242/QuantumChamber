package dev.quantumchamber.status;

import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * G1 查看的共用入口（spec D-1）：指令與拿望遠鏡右鍵（{@link #click}，先節流）都經 {@link #report}，讀取（{@link ChamberStatusReader}）與組報告
 * （{@link ChamberStatusReport#compose}）相同，結果相同。
 * <ul>
 * <li>報告逐行用 {@code player.sendMessage(line, false)} 送到聊天欄，只給查看的人，不受 gamerule {@code sendCommandFeedback} 影響（spec D-7）。</li>
 * <li>讀取與組報告整段接住 {@link RuntimeException}（spec 3.4、D-14）：改送一行紅字的「讀不到這座艙的資料」，記一則 WARN；同一個例外類別只記一次，
 *     {@code SERVER_STOPPED} 清空（{@link StatusModule}；前例 {@code ExplorationCommands} 的 WARN 去重）。</li>
 * </ul>
 * 只在 server thread 呼叫。
 */
public final class ChamberStatusService {
    static final String UNREADABLE = "message.quantumchamber.status.error.unreadable";
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** 已記過 WARN 的例外類別（完整類別名稱）。 */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private ChamberStatusService() { }

    /** 對 {@code player} 送 {@code world} 裡 {@code controller} 這座控制器的狀態報告；讀不到時改送一行。呼叫端已確認那一格是控制器、所在 chunk 已載入。 */
    public static void report(ServerPlayerEntity player, ServerWorld world, BlockPos controller) {
        var lines = new ArrayList<Text>();
        try {
            var snapshot = ChamberStatusReader.read(world, controller);
            lines.addAll(ChamberStatusReport.compose(snapshot));
            ChosenUniverseLine.read(player, world, controller, snapshot.kind()).ifPresent(lines::add);
        } catch (RuntimeException failure) {
            unreadable(player, world, controller, failure);
            return;
        }
        for (var line : lines) player.sendMessage(line, false);
    }

    /**
     * 拿望遠鏡右鍵的入口（spec 3.2、3.3）：由 {@link StatusModule} 安裝成 {@code ChamberStatusPort} 的實作，控制器的 {@code onUseWithItem} 在 server 端呼叫。
     * 節流（{@link StatusClickThrottle}）放行才送報告；被擋下時什麼都不送。
     * <p>讀碼勘誤第 23 點：最外層整段接住 {@link RuntimeException}，包含節流本身與 {@link #report}（它裡面另有一層）。接住時和 {@link #report} 相同，
     * 送一行「讀不到這座艙的資料」、記 WARN（同一個例外類別只記一次）。控制器一律回「已處理」，門不動。
     */
    static void click(ServerPlayerEntity player, ServerWorld world, BlockPos controller) {
        try {
            if (StatusClickThrottle.allow(player, world, controller)) report(player, world, controller);
        } catch (RuntimeException failure) {
            unreadable(player, world, controller, failure);
        }
    }

    /** spec 3.4：讀不到時記 WARN（同一個例外類別只記一次），對查看的人送一行紅字的「讀不到這座艙的資料」。 */
    private static void unreadable(ServerPlayerEntity player, ServerWorld world, BlockPos controller, RuntimeException failure) {
        if (WARNED.add(failure.getClass().getName())) {
            LOGGER.warn("量子艙狀態讀不到，改回覆「讀不到這座艙的資料」；同一個例外類別只記一次：world={} pos={} 原因={}",
                    world.getRegistryKey().getValue(), controller, failure.toString(), failure);
        }
        // spec 3.1「錯誤用 sendError」：共用入口沒有指令來源，改用紅字（和 sendError 的外觀相同），兩個入口結果一樣（D-1）
        player.sendMessage(Text.translatable(UNREADABLE).formatted(Formatting.RED), false);
    }

    /** {@code SERVER_STOPPED}：清空 WARN 去重。 */
    static void clearWarnings() {
        WARNED.clear();
    }
}
