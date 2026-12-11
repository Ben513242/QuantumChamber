package dev.quantumchamber.chamber;

import java.util.Objects;
import java.util.Optional;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * M9 spec 3.3「原因的傳遞」：session manager 在 {@code start}／{@code startHome} 回 REJECTED 的同一步 {@link #put} 原因，gateway 的
 * {@code consumeStartRejection} 以 {@link #consume} 讀一次。只留最近一次：協調器呼叫 {@code start} 之前先讀一次（丟掉別處直接呼叫 {@code start} 留下的），
 * {@code start} 回來之後立刻再讀。讀一次就清，讀的不是這座 Controller 時回空、一併清掉。只在 server thread 使用；不持久化。
 */
public final class StartRejectionHandoff {
    private RegistryKey<World> world;
    private BlockPos pos;
    private StartRejection reason;

    /** 記下這座 Controller（維度 key＋座標）這次被拒的原因，取代前一筆。 */
    public void put(RegistryKey<World> world, BlockPos pos, StartRejection reason) {
        this.world = Objects.requireNonNull(world, "world");
        this.pos = pos.toImmutable();
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    /** 讀出這座 Controller 的原因並清掉紀錄（不論是不是這座）。 */
    public Optional<StartRejection> consume(RegistryKey<World> world, BlockPos pos) {
        var matched = reason != null && this.world.equals(world) && this.pos.equals(pos) ? reason : null;
        this.world = null;
        this.pos = null;
        this.reason = null;
        return Optional.ofNullable(matched);
    }
}
