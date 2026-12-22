package dev.quantumchamber.universe;

import java.util.Objects;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

public final class UniverseKeys {
    private UniverseKeys() {
    }

    public static RegistryKey<World> world(UniverseId universeId, DimensionRole role) {
        Objects.requireNonNull(universeId, "universeId");
        Objects.requireNonNull(role, "role");
        String path = "universe/" + universeId.value() + "/" + role.name().toLowerCase(java.util.Locale.ROOT);
        return RegistryKey.of(RegistryKeys.WORLD, Identifier.of("quantumchamber", path));
    }

    /** key 是不是 {@link #world} 的格式（{@code quantumchamber:universe/...}）。只看格式，不查 catalog，不當權威。 */
    public static boolean isUniverseWorld(RegistryKey<World> key) {
        return key.getValue().getNamespace().equals("quantumchamber") && key.getValue().getPath().startsWith("universe/");
    }
}
