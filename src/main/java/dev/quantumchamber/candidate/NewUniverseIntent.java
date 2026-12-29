package dev.quantumchamber.candidate;

import dev.quantumchamber.universe.GenerationSettingsSnapshot;
import dev.quantumchamber.universe.GeneratorProfile;
import dev.quantumchamber.universe.OverworldPreset;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** 明確分開舊四欄與 M6 九欄意圖；snapshot 本身亦為不可變值。 */
public final class NewUniverseIntent {
    public static final String RANDOM_PROFILE_ID = "quantumchamber:random_vanilla_v1";
    public static final String SAME_SEED_PROFILE_ID = "quantumchamber:same_seed_fresh_v1";
    public static final String TOGGLE_AMPLIFIED_PROFILE_ID = "quantumchamber:same_seed_toggle_amplified_v1";
    public static final String LARGE_BIOMES_PROFILE_ID = "quantumchamber:random_large_biomes_v1";
    public static final String SPIRAL_PROFILE_ID = "quantumchamber:random_spiral_v1";
    public static final String FLOODED_PROFILE_ID = "quantumchamber:random_flooded_v1";
    /** 新的一趟使用的 policy。更早的版本只留給已經凍結的旅程，選法不變。 */
    public static final int CURRENT_POLICY = 5;
    private static final List<String> PROFILES = List.of(RANDOM_PROFILE_ID, SAME_SEED_PROFILE_ID, TOGGLE_AMPLIFIED_PROFILE_ID,
            LARGE_BIOMES_PROFILE_ID, SPIRAL_PROFILE_ID, FLOODED_PROFILE_ID);
    private final CandidateBytes allocationToken;
    private final CandidateBytes generationSeedMaterial;
    private final int profileVersion;
    private final M6Fields m6;
    private record M6Fields(int policyVersion, String profileId, long sourceRootWorldSeed,
            GenerationSettingsSnapshot source, GenerationSettingsSnapshot target, int capability) {}

    public NewUniverseIntent(CandidateBytes allocationToken, GeneratorProfile profile,
            int profileVersion, CandidateBytes generationSeedMaterial) {
        this.allocationToken = Objects.requireNonNull(allocationToken, "allocationToken");
        Objects.requireNonNull(profile, "profile");
        this.generationSeedMaterial = Objects.requireNonNull(generationSeedMaterial, "generationSeedMaterial");
        if (profile != GeneratorProfile.VANILLA_OVERWORLD_SHARED_SEED_V1 || profileVersion != 1)
            throw new IllegalArgumentException("M4 NEW 僅支援 vanilla overworld shared seed profile v1");
        this.profileVersion = profileVersion; this.m6 = null;
    }

    public NewUniverseIntent(CandidateBytes token, CandidateBytes material, int policyVersion, String profileId,
            int profileVersion, long sourceSeed, GenerationSettingsSnapshot source,
            GenerationSettingsSnapshot target, int capability) {
        allocationToken = Objects.requireNonNull(token, "allocationToken");
        generationSeedMaterial = Objects.requireNonNull(material, "generationSeedMaterial");
        Objects.requireNonNull(source, "source"); Objects.requireNonNull(target, "target");
        if (!knownPolicy(policyVersion) || profileVersion != 1 || capability != 0
                || !selectedProfileId(policyVersion, material).equals(profileId))
            throw new IllegalArgumentException("不支援的 M6 policy/profile/capability");
        validateBuiltin(source); validateBuiltin(target);
        if (SAME_SEED_PROFILE_ID.equals(profileId) && !source.toNbt().equals(target.toNbt()))
            throw new IllegalArgumentException("same-seed 目標必須保留 exact 來源 snapshot");
        if (target.preset() != targetPreset(profileId, source.preset())
                || source.parameters().getByte("GenerateStructures") != target.parameters().getByte("GenerateStructures"))
            throw new IllegalArgumentException("目標地形與 profile 不符，或沒有保留來源 GenerateStructures");
        this.profileVersion = profileVersion;
        m6 = new M6Fields(policyVersion, profileId, sourceSeed, source, target, capability);
    }

    private static void validateBuiltin(GenerationSettingsSnapshot snapshot) {
        GenerationSettingsSnapshot.validateBuiltinParameters(snapshot.parameters());
        snapshot.preset();
        if (snapshot.providerVersion() != 1) throw new IllegalArgumentException("M6 來源／目標設定不屬於受支援內建 provider");
    }

    public static boolean knownPolicy(int policyVersion) { return policyVersion >= 1 && policyVersion <= CURRENT_POLICY; }

    /** 這個版本會選到的 profile；{@link #selectedProfileId} 在其中平均選一個。 */
    public static List<String> profiles(int policyVersion) {
        if (!knownPolicy(policyVersion)) throw new IllegalArgumentException("尚未支援的 profile policy");
        // 1～3 版每版多一種；4 版（1.6.0）一次多兩種，5 版（1.9.0）再多淹水。
        return PROFILES.subList(0, policyVersion <= 3 ? policyVersion : policyVersion + 1);
    }

    /** 從 {@code source} 出發、選到 {@code profileId} 時，新宇宙的地形種類。 */
    public static OverworldPreset targetPreset(String profileId, OverworldPreset source) {
        return switch (profileId) {
            case RANDOM_PROFILE_ID -> OverworldPreset.NORMAL;
            case SAME_SEED_PROFILE_ID -> source;
            case TOGGLE_AMPLIFIED_PROFILE_ID -> source.toggledAmplified();
            case LARGE_BIOMES_PROFILE_ID -> OverworldPreset.LARGE_BIOMES;
            case SPIRAL_PROFILE_ID -> OverworldPreset.SPIRAL;
            case FLOODED_PROFILE_ID -> OverworldPreset.FLOODED;
            default -> throw new IllegalArgumentException("未知的 profile");
        };
    }

    /** 只看已存檔的宇宙（沒有來源可比）時，{@code target} 是不是 {@code profileId} 開得出來的地形。 */
    public static boolean targetAllowed(String profileId, OverworldPreset target) {
        return PROFILES.contains(profileId) && Arrays.stream(OverworldPreset.values()).anyMatch(source -> targetPreset(profileId, source) == target);
    }

    /** 固定 domain、版本及順序；既有 policy1 永遠只選 random。 */
    public static String selectedProfileId(int policyVersion, CandidateBytes material) {
        var profiles = profiles(policyVersion);
        var hash = sha256();
        hash.update("quantumchamber:m6:profile-choice:v1".getBytes(StandardCharsets.UTF_8));
        hash.update(ByteBuffer.allocate(4).putInt(policyVersion).array());
        hash.update(material.bytes());
        long choice = ByteBuffer.wrap(hash.digest()).getLong();
        return profiles.get((int) Long.remainderUnsigned(choice, profiles.size()));
    }

    public boolean isM6() { return m6 != null; }
    public CandidateBytes allocationToken() { return allocationToken; }
    public CandidateBytes generationSeedMaterial() { return generationSeedMaterial; }
    public int profileVersion() { return profileVersion; }
    public GeneratorProfile profile() {
        if (isM6()) throw new IllegalStateException("M6 intent 不可當作 legacy GeneratorProfile");
        return GeneratorProfile.VANILLA_OVERWORLD_SHARED_SEED_V1;
    }
    private M6Fields requireM6() {
        if (m6 == null) throw new IllegalStateException("legacy intent 沒有 M6 欄位");
        return m6;
    }
    public int policyVersion() { return requireM6().policyVersion(); }
    public String profileId() { return requireM6().profileId(); }
    public int familyCapabilityVersion() { return requireM6().capability(); }
    public long sourceRootWorldSeed() { return requireM6().sourceRootWorldSeed(); }
    public GenerationSettingsSnapshot sourceSettingsSnapshot() { return requireM6().source(); }
    public GenerationSettingsSnapshot targetSettingsSnapshot() { return requireM6().target(); }
    public long rootWorldSeed() {
        var fields = requireM6();
        if (SAME_SEED_PROFILE_ID.equals(fields.profileId()) || TOGGLE_AMPLIFIED_PROFILE_ID.equals(fields.profileId())) return fields.sourceRootWorldSeed();
        var hash = sha256();
        hash.update("quantumchamber:m6:root-seed:v1".getBytes(StandardCharsets.UTF_8));
        hash.update(generationSeedMaterial.bytes()); hash.update(allocationToken.bytes());
        long result = ByteBuffer.wrap(hash.digest()).getLong();
        return result == fields.sourceRootWorldSeed() ? result ^ 0x9e3779b97f4a7c15L : result;
    }
    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    @Override public boolean equals(Object other) {
        if (!(other instanceof NewUniverseIntent value) || !allocationToken.equals(value.allocationToken)
                || !generationSeedMaterial.equals(value.generationSeedMaterial) || profileVersion != value.profileVersion
                || isM6() != value.isM6()) return false;
        return m6 == null || m6.policyVersion() == value.m6.policyVersion()
                && m6.profileId().equals(value.m6.profileId()) && m6.capability() == value.m6.capability()
                && m6.sourceRootWorldSeed() == value.m6.sourceRootWorldSeed()
                && m6.source().equals(value.m6.source())
                && m6.target().equals(value.m6.target());
    }
    @Override public int hashCode() {
        return Objects.hash(allocationToken, generationSeedMaterial, profileVersion,
                m6 == null ? null : m6.policyVersion(), m6 == null ? null : m6.profileId(),
                m6 == null ? null : m6.sourceRootWorldSeed(), m6 == null ? null : m6.capability(),
                m6 == null ? null : m6.source(), m6 == null ? null : m6.target());
    }
    @Override public String toString() { return "NewUniverseIntent[" + (isM6() ? m6.profileId() : "legacy") + "]"; }
}
