package dev.quantumchamber.chamber;

import java.util.Optional;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** M9 T8 RED 骨架：session manager 交給協調器的「讀一次」被拒原因（spec 3.3）。GREEN 補上記錄與讀取。 */
public final class StartRejectionHandoff {
    public void put(RegistryKey<World> world, BlockPos pos, StartRejection reason) { }

    public Optional<StartRejection> consume(RegistryKey<World> world, BlockPos pos) { return Optional.empty(); }
}
