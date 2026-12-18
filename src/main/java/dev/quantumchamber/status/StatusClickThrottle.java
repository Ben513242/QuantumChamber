package dev.quantumchamber.status;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * G1 右鍵節流（spec 3.3、D-6）：同一位玩家對同一座控制器，距離上一次右鍵（不論有沒有送出報告）不到 {@value #WINDOW_TICKS} ticks 就不送報告。指令不經這裡（不節流）。
 * <ul>
 * <li>被擋下的右鍵也重新計時（使用者 2026-12-18 裁示）：按住右鍵時原版每 4 ticks 送一次互動，所以按住不放只會收到第一份，放開 1 秒以上再點才會收到下一份。</li>
 * <li>只存在伺服器記憶體：以玩家 UUID 為 key，記最後一次右鍵的控制器（維度 key＋座標）與 server tick；不持有世界或玩家物件。每位玩家最多一筆，換一座控制器就換掉。</li>
 * <li>清除：{@code SERVER_STOPPED} 清空、玩家離線（{@code ServerPlayConnectionEvents.DISCONNECT}）移除那一筆，兩個事件由 {@link StatusModule} 註冊。</li>
 * </ul>
 * 右鍵只在 server thread 呼叫；離線事件的執行緒不在這裡假設，所以用 {@link ConcurrentHashMap}。
 */
final class StatusClickThrottle {
    /** spec 3.3：1 秒。 */
    static final int WINDOW_TICKS = 20;

    private record Last(RegistryKey<World> world, BlockPos controller, int tick) { }

    private static final Map<UUID, Last> LAST = new ConcurrentHashMap<>();

    private StatusClickThrottle() { }

    /** 這次右鍵要不要送報告；不論結果都記下這一次（server 的 tick）。 */
    static boolean allow(ServerPlayerEntity player, ServerWorld world, BlockPos controller) {
        return allow(player.getUuid(), world.getRegistryKey(), controller, world.getServer().getTicks());
    }

    /**
     * {@link #allow(ServerPlayerEntity, ServerWorld, BlockPos)} 的本體：先把這一次記成最後一次右鍵，再和上一次比。上一次是同一個維度與座標，而且距離不到
     * {@value #WINDOW_TICKS} ticks 時回 false；其他情況回 true。tick 比上一次小（不該發生；例如沒清到的舊伺服器紀錄）時當作窗口已過，不讓查看一直被擋。
     */
    static boolean allow(UUID player, RegistryKey<World> world, BlockPos controller, int tick) {
        var last = LAST.put(player, new Last(world, controller.toImmutable(), tick));
        if (last == null || !last.world().equals(world) || !last.controller().equals(controller)) return true;
        long elapsed = (long) tick - last.tick();
        return elapsed < 0 || elapsed >= WINDOW_TICKS;
    }

    /** 玩家離線：移除他的那一筆。 */
    static void forget(UUID player) {
        LAST.remove(player);
    }

    /** {@code SERVER_STOPPED}：清空。 */
    static void clear() {
        LAST.clear();
    }
}
