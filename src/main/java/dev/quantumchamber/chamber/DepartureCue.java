package dev.quantumchamber.chamber;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 「只差關門就會出發」的提示音（1.6.0 C4，使用者第 5 題）：供電協調器每次刷新之後判斷，條件齊了，艙內每個人各響一次；後來才進艙的人輪到自己時也響。
 * 旅程進行中與剛結束時不響，要條件先不成立過（有人藥效到期、斷電）再成立才會再響。紀錄只在記憶體，{@code SERVER_STOPPED} 時清空；只在 server thread 使用。
 */
final class DepartureCue {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    private static final DepartureCue INSTANCE = new DepartureCue();
    /** 門以外的條件一直齊著的 Controller，與不用再提醒的人。 */
    private final Map<StartRejectionNotices.Key, Set<UUID>> heard = new HashMap<>();
    private final Set<StartRejectionNotices.Key> onTrip = new HashSet<>();

    /** 艙內的情況。{@code people} 是門以外的條件都齊時艙內的人，不齊時是空的。 */
    record Inside(Set<UUID> people, boolean doorOpen) {
        static final Inside NOT_READY = new Inside(Set.of(), false);
    }

    static void initialize() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            INSTANCE.heard.clear();
            INSTANCE.onTrip.clear();
        });
    }

    /** {@code inside} 只在待機時才問。回傳這次要聽到的人。 */
    Set<UUID> update(StartRejectionNotices.Key key, ChamberState state, Supplier<Inside> inside) {
        if (state != ChamberState.IDLE && state != ChamberState.INVALID) {
            onTrip.add(key);
            return Set.of();
        }
        boolean tripJustEnded = onTrip.remove(key) && state == ChamberState.IDLE;
        var now = state == ChamberState.IDLE ? inside.get() : Inside.NOT_READY;
        if (now.people().isEmpty()) {
            heard.remove(key);
            return Set.of();
        }
        var before = heard.put(key, now.people());
        // 門關著：正要出發，或旅程取消之後還沒重新關門。這時打開門是要出來，不提醒。
        if (tripJustEnded || !now.doorOpen()) return Set.of();
        return before == null ? now.people() : now.people().stream().filter(id -> !before.contains(id)).collect(Collectors.toUnmodifiableSet());
    }

    /** 供電協調器的刷新之後呼叫。{@code readiness} 是這座艙的資格預覽，沒有人在艙內時不算。判斷丟出時不響，不影響刷新。 */
    static void refreshed(ServerWorld world, ChamberControllerBlockEntity controller, ChamberFrame frame, ChamberState state, BooleanSupplier blocked,
            Supplier<ArmAttemptResult> readiness) {
        try {
            var players = world.getServer().getPlayerManager();
            for (var id : INSTANCE.update(new StartRejectionNotices.Key(world.getRegistryKey(), controller.getPos()), state, () -> inside(world, frame, blocked, readiness)))
                TripSounds.READY_TO_DEPART.play(players.getPlayer(id));
        } catch (RuntimeException failure) {
            LOGGER.debug("「可以出發」的提示音沒有判斷完：{}", failure.toString());
        }
    }

    private static Inside inside(ServerWorld world, ChamberFrame frame, BooleanSupplier blocked, Supplier<ArmAttemptResult> readiness) {
        var people = new ChamberOccupantService().findParticipants(world, frame);
        // 有人騎乘（1.3.3 S6）或人數超過上限時，關門會被拒，資格預覽不含這兩項。
        if (people.isEmpty() || people.size() > ChamberOccupantService.MAX_CREW || people.stream().anyMatch(Entity::hasVehicle) || blocked.getAsBoolean())
            return Inside.NOT_READY;
        var missing = readiness.get().failureReasons();
        if (!Set.of(ArmAttemptResult.Failure.UNSEALED).containsAll(missing)) return Inside.NOT_READY;
        return new Inside(people.stream().map(Entity::getUuid).collect(Collectors.toUnmodifiableSet()), !missing.isEmpty());
    }
}
