package dev.quantumchamber.persistence;

import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;

class CandidateJournalCodecTest {

    @Test void policyThreeToggleRoundTripsAndRejectsContextMismatch() {
        var row=SessionRecoverySchema3Test.record(SessionRecoverySchema3Test.fixture(false,false)).copy();
        row.put("Collapse",new NbtCompound());var context=m6Context();context.putInt("PolicyVersion",3);row.put("CandidateContext",context);
        var entry=m6Entry(row.getUuid("SessionUuid"));var intent=entry.getCompound("Candidate").getCompound("Intent");
        byte[] material=new byte[32];material[0]=2;intent.putByteArray("GenerationSeedMaterial",material);
        intent.putInt("PolicyVersion",3);intent.putString("ProfileId","quantumchamber:same_seed_toggle_amplified_v1");
        var entries=new NbtList();entries.add(entry);row.put("CandidateLedger",entries);
        var record=SessionRecoveryRecord.fromNbt(row,5);assertEquals(row,record.toNbt(5));
        var selected=((dev.quantumchamber.candidate.QuantumCandidate.New)record.candidateLedger().getFirst().candidate()).intent();
        assertEquals(42,selected.rootWorldSeed());
        for(int old:new int[]{1,2}) {
            var bad=row.copy();bad.getCompound("CandidateContext").putInt("PolicyVersion",old);
            assertThrows(IllegalArgumentException.class,()->SessionRecoveryRecord.fromNbt(bad,5));
        }
    }

    @org.junit.jupiter.api.io.TempDir java.nio.file.Path root;

    /** 可攜的 strict codec fixture；不冒稱歷史真玩家 journal。 */
    @Test void policyTwoJournalRoundTripAndPolicyOneNeverUpgrades() throws Exception {
        for (int[] vector : new int[][] {{1, 0}, {2, 0}, {2, 1}}) {
            int version = vector[0];
            var record = SessionRecoverySchema3Test.record(SessionRecoverySchema3Test.fixture(false, false)).copy();
            record.put("Collapse", new NbtCompound());
            var context = m6Context(); context.putInt("PolicyVersion", version);
            record.put("CandidateContext", context);
            var entry = m6Entry(record.getUuid("SessionUuid"));
            var intent = entry.getCompound("Candidate").getCompound("Intent");
            intent.putInt("PolicyVersion", version);
            byte[] rawMaterial = new byte[32]; rawMaterial[0] = (byte) vector[1];
            intent.putByteArray("GenerationSeedMaterial", rawMaterial);
            var material = new dev.quantumchamber.candidate.CandidateBytes(intent.getByteArray("GenerationSeedMaterial"));
            String profile = dev.quantumchamber.candidate.NewUniverseIntent.selectedProfileId(version, material);
            // Python hashlib 獨立預算：policy2 的首byte=0→random、1→same。
            assertEquals(vector[1] == 1 ? "quantumchamber:same_seed_fresh_v1" : "quantumchamber:random_vanilla_v1", profile);
            intent.putString("ProfileId", profile);
            if (profile.equals("quantumchamber:same_seed_fresh_v1")) intent.put("TargetSettingsSnapshot", intent.getCompound("SourceSettingsSnapshot").copy());
            var entries = new NbtList(); entries.add(entry); record.put("CandidateLedger", entries);
            var read = assertDoesNotThrow(() -> SessionRecoveryRecord.fromNbt(record, 5));
            assertEquals(record, read.toNbt(5));
            assertEquals(version, read.candidateContext().orElseThrow().policyVersion());
            var path = root.resolve("policy-" + version + "-" + vector[1] + "-fixture.nbt");
            NbtIo.writeCompressed(read.toNbt(5), path);
            var reopened = SessionRecoveryRecord.fromNbt(NbtIo.readCompressed(path, NbtSizeTracker.of(16L * 1024 * 1024)), 5);
            assertEquals(record, reopened.toNbt(5));
            assertEquals(version, reopened.candidateContext().orElseThrow().policyVersion());
            var originalIntent = ((dev.quantumchamber.candidate.QuantumCandidate.New)read.candidateLedger().getFirst().candidate()).intent();
            var reopenedIntent = ((dev.quantumchamber.candidate.QuantumCandidate.New)reopened.candidateLedger().getFirst().candidate()).intent();
            assertEquals(originalIntent.rootWorldSeed(), reopenedIntent.rootWorldSeed());
            assertEquals(originalIntent.sourceSettingsSnapshot().toNbt(), reopenedIntent.sourceSettingsSnapshot().toNbt());
            assertEquals(originalIntent.targetSettingsSnapshot().toNbt(), reopenedIntent.targetSettingsSnapshot().toNbt());
            if (version == 1) assertEquals("quantumchamber:random_vanilla_v1", reopenedIntent.profileId());
            var mismatch = record.copy(); mismatch.getCompound("CandidateContext").putInt("PolicyVersion", version == 1 ? 2 : 1);
            assertThrows(IllegalArgumentException.class, () -> SessionRecoveryRecord.fromNbt(mismatch, 5));
        }
    }
    @Test void m6ContextAndIntentRoundTripWithoutChangingLegacyShape() {
        var legacy = SessionRecoverySchema3Test.fixture(false, false);
        var oldContext = SessionRecoverySchema3Test.context(legacy);
        assertEquals(oldContext, CandidateJournalCodec.context(CandidateJournalCodec.context(oldContext)));
        var oldEntry = SessionRecoverySchema3Test.ledger(legacy).getCompound(1);
        assertEquals(oldEntry, CandidateJournalCodec.entry(CandidateJournalCodec.entry(oldEntry)));
        var context = m6Context();
        assertEquals(context, CandidateJournalCodec.context(assertDoesNotThrow(() -> CandidateJournalCodec.context(context))));
        var row = m6Entry(UUID.randomUUID());
        assertEquals(row, CandidateJournalCodec.entry(assertDoesNotThrow(() -> CandidateJournalCodec.entry(row))));
    }
    @Test void newShapeDoesNotFallBackAfterMalformedPolicyMarker() {
        var row = m6Entry(UUID.randomUUID()); var intent = row.getCompound("Candidate").getCompound("Intent");
        intent.putString("PolicyVersion", "1");
        assertThrows(IllegalArgumentException.class, () -> CandidateJournalCodec.entry(row));
        var context = m6Context(); context.remove("FamilyCapabilityVersion");
        assertThrows(IllegalArgumentException.class, () -> CandidateJournalCodec.context(context));
    }
    @Test void unknownOrExtraNewFieldsAreRejected() {
        var row = m6Entry(UUID.randomUUID()); row.getCompound("Candidate").getCompound("Intent").putInt("Extra", 1);
        assertThrows(IllegalArgumentException.class, () -> CandidateJournalCodec.entry(row));
        var context = m6Context(); context.putInt("PolicyVersion", 5);
        assertThrows(IllegalArgumentException.class, () -> CandidateJournalCodec.context(context));
        var futureFamily = m6Context(); futureFamily.putInt("FamilyCapabilityVersion", 1);
        assertThrows(IllegalArgumentException.class, () -> CandidateJournalCodec.context(futureFamily));
        var wrongType = m6Context(); wrongType.putByte("FamilyCapabilityVersion", (byte) 0);
        assertThrows(IllegalArgumentException.class, () -> CandidateJournalCodec.context(wrongType));
        var oldWithNewField = SessionRecoverySchema3Test.context(SessionRecoverySchema3Test.fixture(false, false)).copy();
        oldWithNewField.putInt("FamilyCapabilityVersion", 0);
        assertThrows(IllegalArgumentException.class, () -> CandidateJournalCodec.context(oldWithNewField));
    }
    @Test void schemaFiveRoundTripsMixedLegacyIntent() {
        var old = SessionRecoverySchema3Test.record(SessionRecoverySchema3Test.fixture(false, false)).copy();
        old.put("Collapse", new NbtCompound());
        var fresh = old.copy(); fresh.put("CandidateContext", m6Context());
        var entries = new NbtList(); entries.add(m6Entry(fresh.getUuid("SessionUuid"))); fresh.put("CandidateLedger", entries);
        for (var row : new NbtCompound[] {old, fresh}) {
            var decoded = assertDoesNotThrow(() -> SessionRecoveryRecord.fromNbt(row, 5));
            assertEquals(row, decoded.toNbt(5));
        }
        assertThrows(IllegalArgumentException.class, () -> SessionRecoveryRecord.fromNbt(fresh, 4));
        var newContextWithOldIntent = old.copy(); newContextWithOldIntent.put("CandidateContext", m6Context());
        assertThrows(IllegalArgumentException.class, () -> SessionRecoveryRecord.fromNbt(newContextWithOldIntent, 5));
        fresh.put("CandidateContext", old.getCompound("CandidateContext"));
        assertThrows(IllegalArgumentException.class, () -> SessionRecoveryRecord.fromNbt(fresh, 5));
    }
    @Test void formalRecordRejectsUnknownSchemaSix() {
        var row = SessionRecoverySchema3Test.record(SessionRecoverySchema3Test.fixture(false, false));
        assertThrows(IllegalArgumentException.class, () -> SessionRecoveryRecord.fromNbt(row, 6));
    }
    static NbtCompound m6Context() {
        var result = SessionRecoverySchema3Test.context(SessionRecoverySchema3Test.fixture(false, false)).copy();
        result.putString("PolicyId", "quantumchamber:m6_profiles_v1"); result.putInt("CandidateSchemaVersion", 2);
        result.putInt("MaxCandidateEntries", 4096); result.putInt("FamilyCapabilityVersion", 0); return result;
    }
    static NbtCompound m6Entry(UUID session) {
        var entry = new NbtCompound(); var door = new NbtCompound(); door.putUuid("SessionUuid", session);
        door.putLong("LogicalStationIndex", 0); door.putString("WallSide", "NEGATIVE_LATERAL"); entry.put("DoorKey", door);
        var candidate = new NbtCompound(); candidate.putString("Kind", "NEW"); candidate.putByteArray("CandidateId", new byte[32]);
        var intent = new NbtCompound(); intent.putByteArray("AllocationToken", new byte[32]); intent.putByteArray("GenerationSeedMaterial", new byte[32]);
        intent.putInt("PolicyVersion", 1); intent.putString("ProfileId", "quantumchamber:random_vanilla_v1"); intent.putInt("ProfileVersion", 1);
        intent.putLong("SourceRootWorldSeed", 42); intent.putInt("FamilyCapabilityVersion", 0);
        intent.put("SourceSettingsSnapshot", snapshot("amplified")); intent.put("TargetSettingsSnapshot", snapshot("normal"));
        candidate.put("Intent", intent); entry.put("Candidate", candidate); return entry;
    }
    static NbtCompound snapshot(String preset) {
        var nbt = new NbtCompound(); nbt.putInt("SnapshotVersion", 1); nbt.putString("ProviderId", dev.quantumchamber.universe.OverworldPreset.byId(preset).orElseThrow().providerId());
        nbt.putInt("ProviderVersion", 1); var params = new NbtCompound(); params.putString("OverworldPreset", preset); params.putByte("GenerateStructures", (byte) 0);
        nbt.put("Parameters", params); nbt.putByteArray("OutputFingerprint", new byte[32]); return nbt;
    }
}
