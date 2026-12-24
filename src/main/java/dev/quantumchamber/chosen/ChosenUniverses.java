package dev.quantumchamber.chosen;

import dev.quantumchamber.candidate.CandidatePolicySnapshot;
import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.candidate.UniverseDiscoveryState;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.collapse.ProjectionPresence;
import dev.quantumchamber.universe.DesiredAvailability;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.io.IOException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.GlobalPos;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 每位玩家指定的宇宙，與每座艙最後是誰關的門（1.7.0 S1，題目 4、5）。只在記憶體：到達、改掉、取消或伺服器重開就沒有了。
 * 還沒選門的旅程在重開之後一律返還，所以不用跟著存檔。限 server thread。
 */
public final class ChosenUniverses {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    private static final Map<UUID, UniverseId> TARGETS = new HashMap<>();
    private static final Map<GlobalPos, UUID> CLOSERS = new HashMap<>();

    private ChosenUniverses() {}

    public static void initialize() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> forgetAll());
    }

    static void forgetAll() {
        TARGETS.clear();
        CLOSERS.clear();
    }

    public static Optional<UniverseId> of(UUID player) { return Optional.ofNullable(TARGETS.get(player)); }

    public static void choose(UUID player, UniverseId universe) { TARGETS.put(player, universe); }

    /** 取消指定；原本有指定時回 true。 */
    public static boolean cancel(UUID player) { return TARGETS.remove(player) != null; }

    /** 到達指定的宇宙就用掉了；到別的宇宙時保留。 */
    public static void arrived(UUID player, UniverseId universe) { TARGETS.remove(player, universe); }

    /** 玩家親手關上這座艙的門。 */
    public static void doorClosed(ServerWorld world, BlockPos controller, UUID player) {
        CLOSERS.put(GlobalPos.create(world.getRegistryKey(), controller.toImmutable()), player);
    }

    /**
     * 誰的指定算數：關門的人；他不在這一趟裡就沒有。沒有關門紀錄（門在伺服器重開之前就關著、或蓋好之後沒開過）而且只有一個人出發時，就是那個人。
     */
    static Optional<UUID> chooser(@Nullable UUID closer, Collection<UUID> crew) {
        if (closer == null) return crew.size() == 1 ? Optional.of(crew.iterator().next()) : Optional.empty();
        return crew.contains(closer) ? Optional.of(closer) : Optional.empty();
    }

    /** 這一趟的指定門。不丟例外：指定門出問題時旅程照常，只是沒有指定門。 */
    public static ChosenDoor forDeparture(ServerWorld world, ChamberFrame frame, UUID chamber, Collection<UUID> crew, CandidatePolicySnapshot context) {
        var chooser = chooser(CLOSERS.get(GlobalPos.create(world.getRegistryKey(), frame.controllerPos())), crew).orElse(null);
        if (chooser == null) return ChosenDoor.NONE;
        var target = TARGETS.get(chooser);
        if (target == null) return ChosenDoor.NONE;
        try {
            var server = world.getServer();
            var refusal = refusal(server, context.sourceFamilyRef(), chamber, frame, target);
            if (refusal.isEmpty() && !discovered(server, context, target)) refusal = Optional.of(ChosenDoor.Reason.UNAVAILABLE);
            return refusal.<ChosenDoor>map(reason -> new ChosenDoor.Refused(chooser, target, reason)).orElseGet(() -> new ChosenDoor.Door(chooser, target));
        } catch (IOException | RuntimeException unreadable) {
            LOGGER.warn("指定門的條件讀不到，這一趟沒有指定門：chamber={} universe={}", chamber, target.value(), unreadable);
            return new ChosenDoor.Refused(chooser, target, ChosenDoor.Reason.UNAVAILABLE);
        }
    }

    /** 從這座艙出發時，{@code target} 不能成為指定門的原因；可以時為空。只讀記憶體。{@code chamber} 是還沒登記的原艙時為 null。 */
    public static Optional<ChosenDoor.Reason> refusal(MinecraftServer server, SourceFamilyRef source, @Nullable UUID chamber, ChamberFrame frame, UniverseId target) {
        return ChosenDoor.refusal(source, target, () -> {
            var record = UniverseRegistryState.get(server).records().get(target);
            return record != null && record.desiredAvailability() == DesiredAvailability.EAGER_ENABLED;
        }, () -> ProjectionPresence.standing(server, chamber, frame, target));
    }

    /** 這一趟凍結的候選範圍裡有它，走廊寫入門的紀錄時才不會被拒。 */
    private static boolean discovered(MinecraftServer server, CandidatePolicySnapshot context, UniverseId target) throws IOException {
        return UniverseDiscoveryState.load(server.getSavePath(WorldSavePath.ROOT)).eligibleSnapshot(context.discoveryWatermark(), context.sourceFamilyRef())
                .stream().anyMatch(record -> record.universeId().equals(target));
    }
}
