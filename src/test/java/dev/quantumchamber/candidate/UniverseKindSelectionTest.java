package dev.quantumchamber.candidate;

import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.universe.GenerationSettingsSnapshot;
import dev.quantumchamber.universe.OverworldPreset;
import java.nio.ByteBuffer;
import java.util.TreeMap;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;

/** 新宇宙的五種類型（1.6.0）。 */
class UniverseKindSelectionTest {
    private static CandidateBytes material(int value) { return new CandidateBytes(ByteBuffer.allocate(32).putInt(value).array()); }

    private static GenerationSettingsSnapshot settings(OverworldPreset preset, int structures) {
        var parameters = new NbtCompound(); parameters.putString("OverworldPreset", preset.id()); parameters.putByte("GenerateStructures", (byte) structures);
        var nbt = new NbtCompound(); nbt.putInt("SnapshotVersion", 1); nbt.putString("ProviderId", preset.providerId()); nbt.putInt("ProviderVersion", 1);
        nbt.put("Parameters", parameters); nbt.putByteArray("OutputFingerprint", new byte[32]);
        return GenerationSettingsSnapshot.fromNbt(nbt);
    }

    private static NewUniverseIntent intent(int policy, String profile, OverworldPreset source, GenerationSettingsSnapshot target) {
        for (int i = 0; ; i++) if (NewUniverseIntent.selectedProfileId(policy, material(i)).equals(profile))
            return new NewUniverseIntent(material(-1), material(i), policy, profile, 1, 42L, settings(source, 1), target, 0);
    }

    @Test void theFiveKindsAreEquallyLikely() {
        var counts = new TreeMap<String, Integer>();
        for (int i = 0; i < 10_000; i++) counts.merge(NewUniverseIntent.selectedProfileId(NewUniverseIntent.CURRENT_POLICY, material(i)), 1, Integer::sum);
        assertEquals(5, counts.size(), counts::toString);
        counts.forEach((profile, count) -> assertTrue(count > 1_850 && count < 2_150, profile + "=" + count));
    }

    /** 1.5.0 出發的旅程重開後照原本的版本重算；選法變了，那扇門就會變成別的宇宙。 */
    @Test void frozenTripsKeepTheirOldChoice() {
        var first = new byte[32];
        String[] expected = {NewUniverseIntent.SAME_SEED_PROFILE_ID, NewUniverseIntent.RANDOM_PROFILE_ID, NewUniverseIntent.TOGGLE_AMPLIFIED_PROFILE_ID};
        for (int i = 0; i < expected.length; i++) {
            first[0] = (byte) i;
            assertEquals(expected[i], NewUniverseIntent.selectedProfileId(3, new CandidateBytes(first)));
        }
        for (int i = 0; i < 500; i++) {
            assertEquals(NewUniverseIntent.RANDOM_PROFILE_ID, NewUniverseIntent.selectedProfileId(1, material(i)));
            assertFalse(NewUniverseIntent.selectedProfileId(3, material(i)).contains("spiral"));
        }
        assertThrows(IllegalArgumentException.class, () -> NewUniverseIntent.selectedProfileId(5, material(0)));
    }

    @Test void theTargetTerrainFollowsTheKind() {
        for (var source : OverworldPreset.values()) {
            assertEquals(OverworldPreset.NORMAL, NewUniverseIntent.targetPreset(NewUniverseIntent.RANDOM_PROFILE_ID, source));
            assertEquals(source, NewUniverseIntent.targetPreset(NewUniverseIntent.SAME_SEED_PROFILE_ID, source));
            assertEquals(OverworldPreset.LARGE_BIOMES, NewUniverseIntent.targetPreset(NewUniverseIntent.LARGE_BIOMES_PROFILE_ID, source));
            assertEquals(OverworldPreset.SPIRAL, NewUniverseIntent.targetPreset(NewUniverseIntent.SPIRAL_PROFILE_ID, source));
            assertEquals(source == OverworldPreset.AMPLIFIED ? OverworldPreset.NORMAL : OverworldPreset.AMPLIFIED,
                    NewUniverseIntent.targetPreset(NewUniverseIntent.TOGGLE_AMPLIFIED_PROFILE_ID, source));
        }
    }

    @Test void unusualKindsGetANewSeedAndRejectOtherTargets() {
        int policy = NewUniverseIntent.CURRENT_POLICY;
        for (var target : new OverworldPreset[] {OverworldPreset.LARGE_BIOMES, OverworldPreset.SPIRAL}) {
            var profile = target == OverworldPreset.SPIRAL ? NewUniverseIntent.SPIRAL_PROFILE_ID : NewUniverseIntent.LARGE_BIOMES_PROFILE_ID;
            assertNotEquals(42L, intent(policy, profile, OverworldPreset.NORMAL, settings(target, 1)).rootWorldSeed());
            assertThrows(IllegalArgumentException.class, () -> intent(policy, profile, OverworldPreset.NORMAL, settings(OverworldPreset.NORMAL, 1)));
            assertThrows(IllegalArgumentException.class, () -> intent(policy, profile, OverworldPreset.NORMAL, settings(target, 0)), "要保留來源的結構生成設定");
        }
        assertEquals(42L, intent(policy, NewUniverseIntent.SAME_SEED_PROFILE_ID, OverworldPreset.SPIRAL, settings(OverworldPreset.SPIRAL, 1)).rootWorldSeed());
    }

    @Test void aSavedUniverseMustMatchItsKind() {
        assertTrue(NewUniverseIntent.targetAllowed(NewUniverseIntent.SAME_SEED_PROFILE_ID, OverworldPreset.SPIRAL));
        assertTrue(NewUniverseIntent.targetAllowed(NewUniverseIntent.SPIRAL_PROFILE_ID, OverworldPreset.SPIRAL));
        assertFalse(NewUniverseIntent.targetAllowed(NewUniverseIntent.RANDOM_PROFILE_ID, OverworldPreset.SPIRAL));
        assertFalse(NewUniverseIntent.targetAllowed(NewUniverseIntent.TOGGLE_AMPLIFIED_PROFILE_ID, OverworldPreset.LARGE_BIOMES));
        assertFalse(NewUniverseIntent.targetAllowed("quantumchamber:unknown", OverworldPreset.NORMAL));
    }
}
