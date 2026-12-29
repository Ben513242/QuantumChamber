package dev.quantumchamber.universe;

import java.util.Arrays;
import java.util.Optional;

/**
 * 平行宇宙主世界的地形種類。{@link #id} 與 {@link #providerId} 都存進宇宙目錄與旅程紀錄，不能改名。
 * 同一個 provider id 的地形也不能改：已經去過的宇宙走到新區塊時會和舊區塊接不起來。要改就新增一個。
 */
public enum OverworldPreset {
    NORMAL("normal", "quantumchamber:vanilla_normal_v1"),
    AMPLIFIED("amplified", "quantumchamber:vanilla_amplified_v1"),
    LARGE_BIOMES("large_biomes", "quantumchamber:vanilla_large_biomes_v1"),
    /** 原版普通地形，生態域與大地形繞著原點旋成螺旋（{@code SpiralTerrain}）。 */
    SPIRAL("spiral", "quantumchamber:spiral_v1"),
    /** 原版普通地形，海平面抬高、陸地壓低，幾乎整片是海（{@code FloodedTerrain}）。 */
    FLOODED("flooded", "quantumchamber:flooded_v1");

    private final String id;
    private final String providerId;

    OverworldPreset(String id, String providerId) {
        this.id = id;
        this.providerId = providerId;
    }

    public String id() { return id; }
    public String providerId() { return providerId; }

    /** 「一般與巨大化互換」：巨大化換回普通，其他都換成巨大化。 */
    public OverworldPreset toggledAmplified() { return this == AMPLIFIED ? NORMAL : AMPLIFIED; }

    public static Optional<OverworldPreset> byId(String id) {
        return Arrays.stream(values()).filter(preset -> preset.id.equals(id)).findFirst();
    }

    public static Optional<OverworldPreset> byProviderId(String providerId) {
        return Arrays.stream(values()).filter(preset -> preset.providerId.equals(providerId)).findFirst();
    }
}
