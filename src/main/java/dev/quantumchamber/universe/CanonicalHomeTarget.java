package dev.quantumchamber.universe;

import java.util.UUID;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/** T6-1 RED stub：只有型別形狀，沒有任何檢查（GREEN 補上）。 */
public record CanonicalHomeTarget(MinecraftServer server, ServerWorld world, Identity identity) {
    /** T6-1 RED stub。 */
    public record Identity(UUID chamberUuid, BlockPos controllerPos, Direction facing,
            RegistryKey<World> entryWorldKey, UniverseId entryUniverseId) { }
}
