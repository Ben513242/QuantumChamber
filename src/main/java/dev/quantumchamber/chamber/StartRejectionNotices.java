package dev.quantumchamber.chamber;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** M9 T8 RED 骨架：出發被拒提示的去重、同 tick 紀錄與送出（spec 3.3）。GREEN 補上規則。 */
public final class StartRejectionNotices {
    static final int RESEND_TICKS = 200;
    static final StartRejectionNotices INSTANCE = new StartRejectionNotices();

    public record Key(RegistryKey<World> world, BlockPos pos) { }

    record Entry(StartRejection category, int sentTick, int rejectedTick, Set<UUID> sentThisTick) { }

    public record SameTick(StartRejection category, Set<UUID> sent) { }

    private final Map<Key, Entry> entries = new HashMap<>();

    StartRejectionNotices() { }

    public static void initialize() { }

    static boolean shouldSend(Entry previous, StartRejection category, int now) { return false; }

    static boolean onUseSends(SameTick tick, UUID clicker) { return false; }

    Set<UUID> rejected(Key key, StartRejection category, int now, Collection<UUID> online) { return Set.of(); }

    Optional<SameTick> sameTick(Key key, int now) { return Optional.empty(); }

    void clear(Key key) { }

    void begin(Key key) { }

    void started(Key key) { }

    void end(Key key) { }

    void clearAll() { entries.clear(); }

    public static void beginRefresh(ServerWorld world, BlockPos pos) { }

    public static void endRefresh(ServerWorld world, BlockPos pos) { }

    public static ChamberSessionGateway.StartResult observe(ServerWorld world, ChamberControllerBlockEntity controller, List<UUID> participants,
                                                            Supplier<ChamberSessionGateway.StartResult> start) {
        return start.get();
    }

    public static boolean controllerClicked(ServerWorld world, BlockPos pos, PlayerEntity player) { return false; }

    private static void send(PlayerEntity player, StartRejection category) { }
}
