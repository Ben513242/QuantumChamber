package dev.quantumchamber.universe;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.MultiNoiseBiomeSource;
import net.minecraft.world.biome.source.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.biome.source.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.biome.source.TheEndBiomeSource;
import net.minecraft.world.dimension.DimensionOptions;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.dimension.DimensionTypes;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;

/** 內建地形種類的 provider（version 1）。螺旋與淹水的三個 role 和普通相同，差別只在 {@code OverworldPreset}；地形在建立世界時才改。 */
public final class Minecraft121VanillaPresetProfileProvider implements UniverseProfileProvider {
    public static final String CAPABILITY = "quantumchamber:m6-settings-shallow-v1";
    private final OverworldPreset preset;

    public Minecraft121VanillaPresetProfileProvider(OverworldPreset preset) { this.preset = java.util.Objects.requireNonNull(preset, "preset"); }

    @Override public String id() { return preset.providerId(); }
    @Override public int version() { return 1; }
    @Override public String adapterCapabilities() { return CAPABILITY; }
    @Override public ParameterSchema parameterSchema() { return this::validate; }

    private void validate(NbtCompound parameters) {
        GenerationSettingsSnapshot.validateBuiltinParameters(parameters);
        if (!preset.id().equals(parameters.getString("OverworldPreset"))) throw new IllegalArgumentException("PROVIDER_PRESET_MISMATCH");
    }

    @Override public ResolvedSettings resolveGenerationSettings(NbtCompound parameters, ServerSettingsContext lease) {
        validate(parameters);
        DynamicRegistryManager.Immutable registries = lease.registries();
        var roles = Map.of(
                DimensionRole.OVERWORLD, new DimensionOptions(
                        entry(registries, RegistryKeys.DIMENSION_TYPE, DimensionTypes.OVERWORLD),
                        new NoiseChunkGenerator(MultiNoiseBiomeSource.create(entry(registries,
                                RegistryKeys.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST,
                                MultiNoiseBiomeSourceParameterLists.OVERWORLD)),
                                entry(registries, RegistryKeys.CHUNK_GENERATOR_SETTINGS,
                                        overworldSettings()))),
                DimensionRole.NETHER, new DimensionOptions(
                        entry(registries, RegistryKeys.DIMENSION_TYPE, DimensionTypes.THE_NETHER),
                        new NoiseChunkGenerator(MultiNoiseBiomeSource.create(entry(registries,
                                RegistryKeys.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST,
                                MultiNoiseBiomeSourceParameterLists.NETHER)),
                                entry(registries, RegistryKeys.CHUNK_GENERATOR_SETTINGS, ChunkGeneratorSettings.NETHER))),
                DimensionRole.END, new DimensionOptions(
                        entry(registries, RegistryKeys.DIMENSION_TYPE, DimensionTypes.THE_END),
                        new NoiseChunkGenerator(TheEndBiomeSource.createVanilla(registries.get(RegistryKeys.BIOME).getReadOnlyWrapper()),
                                entry(registries, RegistryKeys.CHUNK_GENERATOR_SETTINGS, ChunkGeneratorSettings.END))));
        lease.requireValid();
        return new ResolvedSettings(roles, parameters.getByte("GenerateStructures") == 1);
    }

    private RegistryKey<ChunkGeneratorSettings> overworldSettings() {
        return switch (preset) {
            case NORMAL, SPIRAL, FLOODED -> ChunkGeneratorSettings.OVERWORLD;
            case AMPLIFIED -> ChunkGeneratorSettings.AMPLIFIED;
            case LARGE_BIOMES -> ChunkGeneratorSettings.LARGE_BIOMES;
        };
    }

    private static <T> RegistryEntry.Reference<T> entry(DynamicRegistryManager.Immutable registries,
            RegistryKey<? extends net.minecraft.registry.Registry<T>> registryKey, RegistryKey<T> key) {
        return registries.get(registryKey).getEntry(key).orElseThrow(() -> new IllegalStateException("MISSING_SETTINGS_ENTRY:" + key.getValue()));
    }

    /** 只在來源 Overworld 與原版的普通、巨大化或巨大生態域設定逐 byte 相同時辨認。 */
    public static Optional<OverworldPreset> detectOverworldPreset(ServerSettingsContext lease) {
        lease.requireValid();
        var registries = lease.registries();
        var actual = registries.get(RegistryKeys.DIMENSION).get(DimensionOptions.OVERWORLD);
        if (actual == null) return Optional.empty();
        byte[] encoded;
        try {
            encoded = Minecraft121ShallowSettingsCanonicalizer.encodeRole(actual, lease);
        } catch (IllegalArgumentException error) {
            if (!"SHALLOW_INLINE_ELEMENT".equals(error.getMessage())) throw error;
            lease.requireValid();
            return Optional.empty();
        }
        for (var preset : List.of(OverworldPreset.NORMAL, OverworldPreset.AMPLIFIED, OverworldPreset.LARGE_BIOMES)) {
            var parameters = new NbtCompound();
            parameters.putString("OverworldPreset", preset.id());
            parameters.putByte("GenerateStructures", (byte)(lease.sourceGenerateStructures() ? 1 : 0));
            var expected = new Minecraft121VanillaPresetProfileProvider(preset)
                    .resolveGenerationSettings(parameters, lease).roles().get(DimensionRole.OVERWORLD);
            if (java.util.Arrays.equals(encoded, Minecraft121ShallowSettingsCanonicalizer.encodeRole(expected, lease)))
                return Optional.of(preset);
        }
        return Optional.empty();
    }
}
