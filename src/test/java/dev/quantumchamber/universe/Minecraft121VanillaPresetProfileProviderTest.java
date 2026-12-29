package dev.quantumchamber.universe;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.Lifecycle;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.SimpleRegistry;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.biome.BiomeKeys;
import net.minecraft.world.dimension.DimensionOptions;
import net.minecraft.world.gen.chunk.FlatChunkGenerator;
import net.minecraft.world.gen.chunk.FlatChunkGeneratorConfig;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class Minecraft121VanillaPresetProfileProviderTest {
    @BeforeAll static void bootstrap() { Minecraft121WorldgenRegistryFixture.bootstrap(); }

    private static NbtCompound params(String preset) {
        var value = new NbtCompound(); value.putString("OverworldPreset", preset);
        value.putByte("GenerateStructures", (byte)1); return value;
    }
    private record Lease(DynamicRegistryManager.Immutable registries) implements ServerSettingsContext {
        @Override public void requireValid() {}
        @Override public boolean sourceGenerateStructures() { return true; }
    }
    private static DynamicRegistryManager.Immutable withOverworld(DynamicRegistryManager.Immutable base, DimensionOptions overworld) {
        var dimension = new SimpleRegistry<>(RegistryKeys.DIMENSION, Lifecycle.stable());
        Registry.register(dimension, DimensionOptions.OVERWORLD, overworld);
        dimension.freeze();
        return new DynamicRegistryManager.ImmutableImpl(Stream.concat(base.streamAllRegistries(),
                Stream.of(new DynamicRegistryManager.Entry<>(RegistryKeys.DIMENSION, dimension)))).toImmutable();
    }

    @Test void builtinProviderRejectsPresetMismatchWithId() {
        var normal = new Minecraft121VanillaPresetProfileProvider(OverworldPreset.NORMAL);
        var amplified = new Minecraft121VanillaPresetProfileProvider(OverworldPreset.AMPLIFIED);
        assertEquals(1, normal.version()); assertEquals(1, amplified.version());
        assertEquals(Minecraft121VanillaPresetProfileProvider.CAPABILITY, normal.adapterCapabilities());
        assertEquals(Minecraft121VanillaPresetProfileProvider.CAPABILITY, amplified.adapterCapabilities());
        assertThrows(IllegalArgumentException.class, () -> normal.parameterSchema().validate(params("amplified")));
        assertThrows(IllegalArgumentException.class, () -> amplified.parameterSchema().validate(params("normal")));
        assertDoesNotThrow(() -> normal.parameterSchema().validate(params("normal")));
        assertDoesNotThrow(() -> amplified.parameterSchema().validate(params("amplified")));
    }

    @Test void detectOverworldPresetMatchesOnlyExactVanillaNormalOrAmplified() {
        try (var f = Minecraft121WorldgenRegistryFixture.load()) {
            var normal = new Minecraft121VanillaPresetProfileProvider(OverworldPreset.NORMAL);
            var amplified = new Minecraft121VanillaPresetProfileProvider(OverworldPreset.AMPLIFIED);
            var source = new Lease(f.registries());
            var normalOption = normal.resolveGenerationSettings(params("normal"), source).roles().get(DimensionRole.OVERWORLD);
            var amplifiedOption = amplified.resolveGenerationSettings(params("amplified"), source).roles().get(DimensionRole.OVERWORLD);
            var otherOption = normal.resolveGenerationSettings(params("normal"), source).roles().get(DimensionRole.NETHER);
            assertEquals(OverworldPreset.NORMAL, Minecraft121VanillaPresetProfileProvider.detectOverworldPreset(
                    new Lease(withOverworld(f.registries(), normalOption))).orElseThrow());
            assertEquals(OverworldPreset.AMPLIFIED, Minecraft121VanillaPresetProfileProvider.detectOverworldPreset(
                    new Lease(withOverworld(f.registries(), amplifiedOption))).orElseThrow());
            assertTrue(Minecraft121VanillaPresetProfileProvider.detectOverworldPreset(
                    new Lease(withOverworld(f.registries(), otherOption))).isEmpty());
        }
    }

    /** 主世界是巨大生態域時，以前認不出來，整趟都被送回（1.6.0 設計第 4 題）。 */
    @Test void detectsLargeBiomesAndNeverMistakesTheMainWorldForAModKind() {
        try (var f = Minecraft121WorldgenRegistryFixture.load()) {
            var source = new Lease(f.registries());
            for (var preset : OverworldPreset.values()) {
                var option = new Minecraft121VanillaPresetProfileProvider(preset).resolveGenerationSettings(params(preset.id()), source).roles().get(DimensionRole.OVERWORLD);
                assertEquals(preset == OverworldPreset.SPIRAL || preset == OverworldPreset.FLOODED ? OverworldPreset.NORMAL : preset, Minecraft121VanillaPresetProfileProvider.detectOverworldPreset(
                        new Lease(withOverworld(f.registries(), option))).orElseThrow());
            }
        }
    }

    @Test void detectOverworldPresetReturnsEmptyForDirectDimensionTypeEntry() {
        try (var f = Minecraft121WorldgenRegistryFixture.load()) {
            var source = new Lease(f.registries());
            var normal = new Minecraft121VanillaPresetProfileProvider(OverworldPreset.NORMAL)
                    .resolveGenerationSettings(params("normal"), source).roles().get(DimensionRole.OVERWORLD);
            var direct = new DimensionOptions(RegistryEntry.of(normal.dimensionTypeEntry().value()), normal.chunkGenerator());
            assertTrue(Minecraft121VanillaPresetProfileProvider.detectOverworldPreset(
                    new Lease(withOverworld(f.registries(), direct))).isEmpty());
        }
    }

    @Test void detectOverworldPresetReturnsEmptyForFlatGenerator() {
        try (var f = Minecraft121WorldgenRegistryFixture.load()) {
            var source = new Lease(f.registries());
            var normal = new Minecraft121VanillaPresetProfileProvider(OverworldPreset.NORMAL)
                    .resolveGenerationSettings(params("normal"), source).roles().get(DimensionRole.OVERWORLD);
            var biome = f.registries().get(RegistryKeys.BIOME).getEntry(BiomeKeys.PLAINS).orElseThrow();
            var flat = new DimensionOptions(normal.dimensionTypeEntry(),
                    new FlatChunkGenerator(new FlatChunkGeneratorConfig(Optional.empty(), biome, List.of())));
            assertTrue(Minecraft121VanillaPresetProfileProvider.detectOverworldPreset(
                    new Lease(withOverworld(f.registries(), flat))).isEmpty());
        }
    }

    @Test void detectOverworldPresetPreservesInvalidLeaseFailure() {
        try (var f = Minecraft121WorldgenRegistryFixture.load()) {
            ServerSettingsContext invalid = new ServerSettingsContext() {
                @Override public void requireValid() { throw new IllegalStateException("CONTEXT_UNAVAILABLE"); }
                @Override public DynamicRegistryManager.Immutable registries() { return f.registries(); }
                @Override public boolean sourceGenerateStructures() { return true; }
            };
            var error = assertThrows(IllegalStateException.class,
                    () -> Minecraft121VanillaPresetProfileProvider.detectOverworldPreset(invalid));
            assertEquals("CONTEXT_UNAVAILABLE", error.getMessage());
        }
    }
}
