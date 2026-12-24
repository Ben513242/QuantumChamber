package dev.quantumchamber.chamber;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * 選門鎖定的提示音（1.6.0 C4）：選好門之後約兩個 tick，整隊就被送回艙內，而客戶端換世界時會停掉所有聲音。所以記下這一隊，等每個人到了艙內才各自播。
 * 只在記憶體、只在 server thread 使用；太久沒有換世界（例如在走廊死亡）就作廢，不會在之後別的傳送時才響。
 */
public final class DoorLockedCue {
    private static final int WAIT_TICKS = 200;
    private static final Map<UUID, Integer> EXPIRES = new HashMap<>();

    private DoorLockedCue() {}

    static void initialize() {
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) -> arrived(player));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> EXPIRES.clear());
    }

    /** 選門已寫入：同一趟的每個人回到艙內時都聽到，不只點門的人。 */
    public static void selected(MinecraftServer server, Iterable<UUID> crew) {
        int now = server.getTicks();
        EXPIRES.values().removeIf(expires -> expires < now);
        for (var id : crew) EXPIRES.put(id, now + WAIT_TICKS);
    }

    private static void arrived(ServerPlayerEntity player) {
        var expires = EXPIRES.remove(player.getUuid());
        if (expires != null && player.server.getTicks() <= expires) TripSounds.DOOR_LOCKED.play(player);
    }
}
