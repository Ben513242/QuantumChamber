package dev.quantumchamber.chamber;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.world.ServerWorld;

/**
 * 「只差關門就會出發」的提示音（1.6.0 C4，使用者第 5 題）：供電協調器每次刷新之後判斷，由不成立變成成立時響一次。旅程進行中與剛結束時不響，
 * 要條件先不成立過（有人離開、藥效到期、斷電）再成立才會再響。紀錄只在記憶體，{@code SERVER_STOPPED} 時清空；只在 server thread 使用。
 */
final class DepartureCue {
    private static final DepartureCue INSTANCE = new DepartureCue();
    /** 已經響過，或正在旅程中的 Controller。 */
    private final Set<StartRejectionNotices.Key> settled = new HashSet<>();

    static void initialize() { ServerLifecycleEvents.SERVER_STOPPED.register(server -> INSTANCE.settled.clear()); }

    /** {@code onlyDoorLeft} 只在待機時才問。回傳這次要不要響。 */
    boolean update(StartRejectionNotices.Key key, ChamberState state, java.util.function.BooleanSupplier onlyDoorLeft) {
        if (state == ChamberState.INVALID || state == ChamberState.IDLE && !onlyDoorLeft.getAsBoolean()) {
            settled.remove(key);
            return false;
        }
        return settled.add(key) && state == ChamberState.IDLE;
    }

    /** 供電協調器的刷新之後呼叫。{@code readiness} 是這座艙的資格預覽，沒有人在艙內時不算。 */
    static void refreshed(ServerWorld world, ChamberControllerBlockEntity controller, ChamberFrame frame, ChamberState state, boolean blocked,
            Supplier<ArmAttemptResult> readiness) {
        var participants = new List[] {List.of()};
        boolean sound = INSTANCE.update(new StartRejectionNotices.Key(world.getRegistryKey(), controller.getPos()), state, () -> {
            if (blocked || new ChamberOccupantService().findParticipants(world, frame).isEmpty()) return false;
            var preview = readiness.get();
            participants[0] = preview.participantUuids();
            return preview.failureReasons().equals(Set.of(ArmAttemptResult.Failure.UNSEALED));
        });
        if (!sound) return;
        for (var id : participants[0]) TripSounds.READY_TO_DEPART.play(world.getServer().getPlayerManager().getPlayer((java.util.UUID) id));
    }
}
