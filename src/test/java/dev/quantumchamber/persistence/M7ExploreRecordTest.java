package dev.quantumchamber.persistence;

import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.candidate.CandidateBytes;
import dev.quantumchamber.candidate.CandidateSelection;
import dev.quantumchamber.candidate.NewUniverseIntent;
import dev.quantumchamber.collapse.UniverseAllocationLedger;
import dev.quantumchamber.corridor.HomeDoorLayout;
import dev.quantumchamber.superposition.SessionState;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * M8 T2（spec 7.1～7.3，V01 與 V17 的 JUnit 部分）：RecordVersion 3 的 exact keys、拒絕規則與單步邊。列都由手寫的 NBT 建立，不經 production 的 encoder；
 * 拒絕案都核對是哪一條規則拒絕，fixture 自己壞掉時不會誤算成拒絕。
 */
class M7ExploreRecordTest {
    private static final UUID SID = M7BudgetSpikeTest.SID, HERE = M7BudgetSpikeTest.UNIVERSE, ELSEWHERE = new UUID(7, 4), THIRD = new UUID(7, 5);
    /** {@link #active} 的 ledger 中三種候選的位置。 */
    static final int SOURCE = 0, NEW = 1, EXISTING = 2;
    static final int[] CHOICES = {SOURCE, NEW, EXISTING};
    /** spec 5.6 的表；不從 production 的 enum 取。 */
    static final List<String> RETRYABLE = List.of("ALLOCATION_IO_FAILED", "PROJECTION_FAILED", "MATERIALIZE_FAILED", "AUTHORITY_UNREADABLE");
    static final String RECOVERY = "TRANSFER_RECOVERY_REQUIRED";
    static final List<String> PERMANENT = List.of("EXISTING_INELIGIBLE", "AUTHORITY_CORRUPT", "PROJECTION_CONFLICT", "ENTRY_AUTHORITY_INVALID", RECOVERY);
    static final List<String> SEALS = Stream.concat(RETRYABLE.stream(), PERMANENT.stream()).toList();
    /** 當站權威的三種原因：SOURCE 列只有這三種（spec 5.2）；通道開了之後，除了傳送待恢復也只有這三種。 */
    static final List<String> ENTRY_SEALS = List.of("ENTRY_AUTHORITY_INVALID", "AUTHORITY_CORRUPT", "AUTHORITY_UNREADABLE");
    /** M8 之前的 HomeJournalCodec（b33dc3b）編碼 {@code M7HomeJournalTest.measured(1)} 的未壓縮 bytes。 */
    private static final String M7_SELECTED_ROW_SHA256 = "dc8c09785321667ed6385691eba7ae80133822aaf4117ac4670829f5d901d471";

    @TempDir Path directory;
    @BeforeAll static void version() { net.minecraft.SharedConstants.createGameVersion(); }

    @Test void exactKeysRoundTrip() {
        var rows = new LinkedHashMap<String, NbtCompound>();
        rows.put("SUPERPOSITION", active());
        rows.put("SUPERPOSITION 空 ledger", ledger(active(), List.of()));
        rows.put("ARMING", state(ledger(active(), List.of()), "ARMING"));
        rows.put("RETURNING", state(active(), "RETURNING"));
        for (int choice : CHOICES) {
            rows.put("MEASURED " + choice, choose(active(), choice));
            rows.put("DORMANT " + choice, settle(choose(active(), choice)));
            rows.put("COLLAPSING " + choice, collapsing(choice));
        }
        rows.put("PASSAGE_READY", cross(open(collapsing(NEW)), 2));
        for (var reason : SEALS) rows.put("SEALED " + reason, seal(reason.equals(RECOVERY) ? open(collapsing(NEW)) : collapsing(NEW), reason));
        rows.put("CLOSE", close(open(collapsing(EXISTING)), "EXPIRED", observed("EXPIRED", 1230)));
        rows.forEach((label, row) -> {
            var record = assertDoesNotThrow(() -> HomeJournalCodec.decode(row), label);
            assertTrue(record.explore().isPresent(), label);
            var encoded = HomeJournalCodec.encode(record);
            assertEquals(row, encoded, label);
            assertEquals(List.of(3, 2, 1), List.of(encoded.getInt("RecordVersion"), encoded.getInt("TravelCapabilityVersion"),
                    encoded.getCompound("Explore").getInt("ExploreRevision")), label);
        });
        record Shape(NbtCompound row, String path) {}
        for (var shape : List.of(new Shape(active(), ""), new Shape(active(), "Explore"), new Shape(active(), "Explore/CandidateContext"),
                new Shape(active(), "Explore/CandidateSelection"), new Shape(choose(active(), NEW), "Explore/CandidateSelection"),
                new Shape(active(), "Explore/Destination"), new Shape(collapsing(SOURCE), "Explore/Destination"), new Shape(collapsing(NEW), "Explore/Destination"))) {
            for (var key : List.copyOf(at(shape.row(), shape.path()).getKeys())) {
                var missing = shape.row().copy(); at(missing, shape.path()).remove(key);
                assertThrows(IllegalArgumentException.class, () -> HomeJournalCodec.decode(missing), "缺少 " + shape.path() + "/" + key);
            }
            var extra = shape.row().copy(); at(extra, shape.path()).putInt("Extra", 1);
            rejected("欄位缺失或含未知欄位", extra);
        }
        // 訊息指出是哪一層。
        var top = active(); top.putInt("Extra", 1);
        rejected("：RecordVersion3 missing=[] unknown=1", top);
        for (var row : List.of(active(), collapsing(SOURCE), collapsing(NEW))) {
            at(row, "Explore/Destination").putInt("Extra", 1);
            rejected("：Explore.Destination missing=[] unknown=1", row);
        }
        // 舊候選列的頂層欄位不得出現在 M8 列。
        var mixed = active(); mixed.put("CandidateContext", at(active(), "Explore/CandidateContext"));
        rejected("欄位缺失或含未知欄位", mixed);
        for (int wrong : new int[] {1, 3}) { var row = active(); row.putInt("TravelCapabilityVersion", wrong); rejected("TravelCapabilityVersion", row); }
        for (int wrong : new int[] {0, 2}) { var row = active(); at(row, "Explore").putInt("ExploreRevision", wrong); rejected("ExploreRevision", row); }
        var typed = active(); at(typed, "Explore").putLong("ExploreRevision", 1);
        rejected("ExploreRevision 缺失或 NBT 型別錯誤", typed);
        var destination = collapsing(NEW); at(destination, "Explore").put("Destination", kind("OTHER"));
        rejected("未知 Destination variant", destination);
        at(destination, "Explore").putString("Destination", "SOURCE");
        rejected("Destination 缺失或 NBT 型別錯誤", destination);
        var selection = active(); at(selection, "Explore").put("CandidateSelection", kind("OTHER"));
        rejected("未知 selection variant", selection);
        var reason = collapsing(NEW); at(reason, "Explore").putInt("SealedReason", 0);
        rejected("SealedReason 缺失或 NBT 型別錯誤", reason);
        var universe = collapsing(NEW); at(universe, "Explore/Destination").putString("UniverseId", ELSEWHERE.toString());
        rejected("UniverseId 必須是有效 UUID", universe);
        at(universe, "Explore/Destination").putIntArray("UniverseId", new int[] {1, 2, 3});
        rejected("UniverseId 必須是有效 UUID", universe);
    }

    @Test void rejectsVanillaSourceFamilyRefOrForeignUniverse() {
        assertDoesNotThrow(() -> HomeJournalCodec.decode(active()));
        var vanilla = kind("VANILLA"); vanilla.putString("Role", "OVERWORLD"); vanilla.putString("WorldKey", "minecraft:overworld");
        for (var source : List.of(vanilla, catalog(ELSEWHERE, "OVERWORLD"), catalog(HERE, "NETHER"))) {
            var row = active(); at(row, "Explore/CandidateContext").put("SourceFamilyRef", source);
            rejected("候選來源不是當站", row);
        }
        var moved = active(); moved.getCompound("EntryEndpoint").putUuid("UniverseId", ELSEWHERE);
        rejected("候選來源不是當站", moved);
    }

    @Test void rejectsHomeKeyInLedger() {
        var home = active(); door(ledger(home).getCompound(EXISTING), 1, "POSITIVE_LATERAL");
        rejected("HOME 門不得是候選", home);
        // 同一站的對側與相鄰站的同側都是一般門。
        var opposite = active(); door(ledger(opposite).getCompound(EXISTING), 1, "NEGATIVE_LATERAL");
        var next = active(); door(ledger(next).getCompound(EXISTING), 2, "POSITIVE_LATERAL");
        assertDoesNotThrow(() -> HomeJournalCodec.decode(opposite));
        assertDoesNotThrow(() -> HomeJournalCodec.decode(next));
    }

    @Test void rejectsLedgerOverCapacity() {
        assertEquals(4096, HomeJournalCodec.decode(filled(4096)).explore().orElseThrow().candidateLedger().size());
        rejected("候選容量", filled(4097));
        // 先比對上限再逐筆解碼：超過上限時，原因不會被後面的壞 entry 蓋掉。
        var broken = filled(4097); ledger(broken).getCompound(4096).remove("Candidate");
        rejected("候選容量", broken);
        // 不經 codec、在記憶體內追加的列也有同一個上限。
        var full = HomeJournalCodec.decode(filled(4096)).explore().orElseThrow(); var over = new ArrayList<>(full.candidateLedger());
        over.addAll(HomeJournalCodec.decode(ledger(active(), List.of(entry(5000, "NEGATIVE_LATERAL", "SOURCE", 9)))).explore().orElseThrow().candidateLedger());
        var failure = assertThrows(IllegalArgumentException.class, () -> new HomeSessionRecord.Explore(full.candidateContext(), over, full.candidateSelection(),
                full.destination(), full.sealedReason()));
        assertTrue(failure.getMessage().contains("候選容量"), failure::getMessage);
    }

    @Test void rejectsExploreInRecordVersionTwo() {
        assertTrue(HomeJournalCodec.decode(M7BudgetSpikeTest.home(1)).explore().isEmpty());
        for (int capability : new int[] {1, 2}) {
            var two = active(); two.putInt("RecordVersion", 2); two.putInt("TravelCapabilityVersion", capability);
            rejected("欄位缺失或含未知欄位", two);
            journalRejected("欄位缺失或含未知欄位", two);
        }
        var three = active(); three.remove("Explore");
        rejected("欄位缺失或含未知欄位", three);
    }

    @Test void rejectsRecordVersionFour() {
        for (int unknown : new int[] {4, 1, 0, -1}) {
            var row = active(); row.putInt("RecordVersion", unknown);
            rejected("未知 RecordVersion", row);
            journalRejected("未知 RecordVersion", row);
        }
        var typed = active(); typed.putLong("RecordVersion", 3);
        rejected("RecordVersion 缺失或 NBT 型別錯誤", typed);
        journalRejected("RecordVersion 缺失或 NBT 型別錯誤", typed);
    }

    /** raw 檢重在 {@code SessionJournalStore} 的 schema6 路徑，對帶 RecordVersion 的列涵蓋所有深度；這裡守住它也涵蓋 Explore。 */
    @Test void rejectsRawDuplicateKeyInExplore() throws Exception {
        var wrapped = M7BudgetSpikeTest.wrap(List.of(choose(active(), NEW)));
        var file = directory.resolve("raw.dat");
        writeRaw(file, wrapped, "");
        assertEquals(wrapped, SessionJournalStore.read(file));
        assertDoesNotThrow(() -> HomeJournalCodec.decode(choose(active(), NEW)));
        for (var path : List.of("Explore", "Explore/ExploreRevision", "Explore/CandidateContext/PolicyId", "Explore/CandidateContext/SourceFamilyRef/UniverseId",
                "Explore/CandidateLedger", "Explore/CandidateLedger/[]/DoorKey", "Explore/CandidateLedger/[]/Candidate/Intent/TargetSettingsSnapshot/Parameters/OverworldPreset",
                "Explore/CandidateSelection/CandidateId", "Explore/Destination/Kind", "Explore/SealedReason")) {
            writeRaw(file, wrapped, "data/Records/[]/" + path);
            var failure = assertThrows(IOException.class, () -> SessionJournalStore.read(file), path);
            assertTrue(failure.getMessage().contains("HOME 列有重複鍵"), () -> path + "：" + failure.getMessage());
        }
    }

    @Test void rejectsHomeSealedReasonOnGeneralRow() {
        var sealed = seal(collapsing(NEW), "AUTHORITY_UNREADABLE");
        assertDoesNotThrow(() -> HomeJournalCodec.decode(sealed));
        var both = sealed.copy(); both.getCompound("Home").putString("SealedReason", "AUTHORITY_UNREADABLE");
        rejected("Home.SealedReason 必須為空", both);
        var moved = both.copy(); at(moved, "Explore").putString("SealedReason", "");
        rejected("Home.SealedReason 必須為空", moved);
    }

    @Test void rejectsUnknownExploreSeal() {
        assertEquals(Set.copyOf(SEALS), Arrays.stream(HomeSessionRecord.ExploreSeal.values()).map(Enum::name).collect(Collectors.toSet()));
        for (var unknown : List.of("ROOT_DISABLED", "UNKNOWN", "authority_unreadable")) rejected("ExploreSeal", seal(collapsing(NEW), unknown));
        rejected("封存原因", seal(collapsing(NEW), ""));
        var unsealed = collapsing(NEW); at(unsealed, "Explore").putString("SealedReason", "PROJECTION_FAILED");
        rejected("封存原因", unsealed);
    }

    @Test void rejectsHomeSelectedWithExplore() {
        var home = M7HomeJournalTest.measured(1).getCompound("Home");
        var kept = state(active(), "MEASURED"); kept.put("Home", home.copy());
        rejected("選了 HOME 的列不得帶 Explore", kept);
        var both = choose(active(), NEW); both.put("Home", home.copy());
        rejected("選了 HOME 的列不得帶 Explore", both);
    }

    @Test void rejectsSourceRowSealOutsideEntryAuthorityReasons() {
        String rule = "SOURCE 列";
        for (var reason : SEALS) {
            if (reason.equals(RECOVERY)) continue;
            var source = seal(collapsing(SOURCE), reason); var universe = seal(collapsing(NEW), reason);
            if (ENTRY_SEALS.contains(reason)) assertTrue(edge(collapsing(SOURCE), source, false), reason);
            else rejected(rule, source);
            assertDoesNotThrow(() -> HomeJournalCodec.decode(universe), "這條只限 SOURCE：" + reason);
        }
        // SOURCE 列永遠不開通道，所以沒有開過通道的封存，也沒有結案。
        rejected(rule, open(collapsing(SOURCE)));
        rejected(rule, seal(open(collapsing(SOURCE)), "AUTHORITY_UNREADABLE"));
        rejected(rule, seal(open(collapsing(SOURCE)), RECOVERY));
        rejected(rule, close(collapsing(SOURCE), "PARTICIPANT_CLOSED", participant("PREPARE")));
        assertDoesNotThrow(() -> HomeJournalCodec.decode(close(collapsing(NEW), "PARTICIPANT_CLOSED", participant("PREPARE"))), "對照：UNIVERSE 可以結案");
    }

    @Test void rejectsSourceRowRetryForNonUnreadableReason() {
        for (var reason : ENTRY_SEALS) {
            assertEquals(reason.equals("AUTHORITY_UNREADABLE"), edge(seal(collapsing(SOURCE), reason), collapsing(SOURCE), true), reason);
            assertFalse(edge(seal(collapsing(SOURCE), reason), collapsing(SOURCE), false), "重試是 restore CAS：" + reason);
        }
    }

    @Test void ledgerShrinkOutsideSelectEdgeFailsClosed() {
        var all = active(); var entries = entries(all);
        for (int dropped : CHOICES) {
            var fewer = ledger(all, without(entries, dropped));
            assertFalse(edge(all, fewer, true), "減少：" + dropped);
            assertFalse(edge(all, fewer, false), "減少：" + dropped);
            assertTrue(edge(fewer, all, true), "對照：候選追加是 restore CAS");
            assertFalse(edge(fewer, all, false), "候選追加不是 roll-forward");
            for (var state : List.of("ARMING", "RETURNING")) assertFalse(edge(state(fewer, state), state(all, state), true), "只在 SUPERPOSITION 追加：" + state);
            assertFalse(edge(all, state(fewer, "RETURNING"), true), "狀態邊夾帶減少");
            assertFalse(edge(state(all, "ARMING"), fewer, true), "狀態邊夾帶減少");
        }
        assertFalse(edge(all, ledger(all, List.of()), true), "清空");
        assertTrue(edge(ledger(all, List.of()), all, true), "對照：第一批追加");
        assertTrue(edge(all, state(all, "RETURNING"), true), "對照：ledger 不變的狀態邊");
        assertTrue(edge(state(all, "ARMING"), all, true), "對照：ledger 不變的狀態邊");
        var rewritten = all.copy(); ledger(rewritten).getCompound(EXISTING).getCompound("Candidate").putUuid("UniverseId", THIRD);
        assertFalse(edge(all, rewritten, true), "改寫既有的候選");
        var replaced = without(entries, EXISTING); replaced.add(entry(6, "NEGATIVE_LATERAL", "SOURCE", 4));
        assertFalse(edge(all, ledger(all, replaced), true), "同一筆寫入一減一增");
        var carried = all.copy(); carried.put("SpaceLeases", M7BudgetSpikeTest.home(2).getList("SpaceLeases", 10));
        assertFalse(edge(ledger(all, List.of()), carried, true), "追加夾帶租約");
        assertFalse(edge(ledger(all, List.of()), watermark(all), true), "追加夾帶 context");
    }

    /** 入場不經 {@code edge}：候選只能在 SUPERPOSITION 追加，所以 ARMING 列帶著候選時不得入場（spec 7.3）。隔離收斂也不經 {@code edge}，靠複製方法保留 Explore。 */
    @Test void admissionRejectsPrefilledLedger() throws Exception {
        var file = directory.resolve("data/session.dat"); var store = new HomeReceiptStore(directory);
        var journal = SessionRecoveryState.load(file); journal.markCollapseAuthoritiesInitialized();
        Runnable flush = () -> journal.save(file.toFile(), null);
        var prefilled = HomeJournalCodec.decode(state(ledger(active(), without(entries(active()), NEW)), "ARMING"));
        assertEquals(SessionRecoveryState.CommitResult.Status.REJECTED, journal.admitHome(store, flush, prefilled).status());
        assertFalse(Files.exists(file));
        var empty = HomeJournalCodec.decode(state(ledger(active(), List.of()), "ARMING"));
        assertTrue(journal.admitHome(store, flush, empty).committed(), "對照：空 ledger 可以入場");
        assertEquals(empty, SessionRecoveryState.load(file).allFlushedSessions().get(SID));
    }

    @Test void selectEdgeMustShrinkToSelectedEntry() {
        var all = active(); var entries = entries(all);
        for (var kept : List.of(entries, without(entries, SOURCE), List.<NbtCompound>of(), List.of(entries.get(EXISTING))))
            rejected("只保留被選中的候選", ledger(choose(all, NEW), kept));
        var otherId = choose(all, NEW); at(otherId, "Explore/CandidateSelection").putByteArray("CandidateId", SessionRecoverySchema3Test.bytes(9));
        rejected("只保留被選中的候選", otherId);
        var otherDoor = choose(all, NEW); at(otherDoor, "Explore/CandidateSelection/DoorKey").putLong("LogicalStationIndex", 9);
        rejected("只保留被選中的候選", otherDoor);
        // 只看 Explore 就能判斷，所以單獨建構時就拒絕。
        var before = HomeJournalCodec.decode(all).explore().orElseThrow(); var selection = HomeJournalCodec.decode(choose(all, NEW)).explore().orElseThrow().candidateSelection();
        var failure = assertThrows(IllegalArgumentException.class, () -> new HomeSessionRecord.Explore(before.candidateContext(), before.candidateLedger(), selection,
                before.destination(), before.sealedReason()));
        assertTrue(failure.getMessage().contains("只保留被選中的候選"), failure::getMessage);
        // 下面每一列自己都合法，但不是由上一份縮成的。
        assertFalse(edge(ledger(all, without(entries, EXISTING)), choose(all, EXISTING), true), "上一份沒有這一筆");
        var rewritten = choose(all, EXISTING); ledger(rewritten).getCompound(0).getCompound("Candidate").putUuid("UniverseId", THIRD);
        assertFalse(edge(all, rewritten, true), "同一扇門、同一個 CandidateId，內容不同");
        var returned = choose(all, NEW); returned.getList("Participants", 10).getCompound(0).putBoolean("Returned", true);
        assertFalse(edge(all, returned, true), "選擇夾帶返還");
        assertFalse(edge(all, watermark(choose(all, NEW)), true), "選擇夾帶 context");
        assertTrue(edge(all, choose(all, EXISTING), true), "對照");
        var single = ledger(all, List.of(entries.get(EXISTING)));
        assertTrue(edge(single, choose(single, 0), true), "本來就只有被選中的那一筆，ledger 沒有變更");
    }

    /** M4§8 :199 的對應防護：以上一份 flushed 為準，先移除再放回不同內容也過不了。 */
    @Test void removeReinsertFailsClosed() throws Exception {
        var rejected = SessionRecoveryState.CommitResult.Status.REJECTED;
        var entries = entries(active()); var both = ledger(active(), without(entries, NEW));
        var removed = ledger(both, List.of(entries.get(SOURCE)));
        var reinserted = both.copy(); ledger(reinserted).getCompound(1).getCompound("Candidate").putUuid("UniverseId", THIRD);
        var file = directory.resolve("data/session.dat");
        SessionJournalStore.write(file, M7BudgetSpikeTest.wrap(List.of(both)));
        var journal = SessionRecoveryState.load(file); journal.requireHealthy();
        byte[] disk = Files.readAllBytes(file);
        assertEquals(rejected, commit(journal, file, both, removed, true), "移除");
        assertEquals(rejected, commit(journal, file, both, removed, false), "移除");
        assertEquals(rejected, commit(journal, file, removed, reinserted, true), "以沒有寫成的列當基準放回");
        assertEquals(rejected, commit(journal, file, both, reinserted, true), "直接換成放回之後的列");
        assertArrayEquals(disk, Files.readAllBytes(file));
        assertEquals(HomeJournalCodec.decode(both), journal.allFlushedSessions().get(SID));
        var more = new ArrayList<>(entries(both)); more.add(entry(6, "NEGATIVE_LATERAL", "SOURCE", 4));
        var appended = ledger(both, more);
        assertEquals(SessionRecoveryState.CommitResult.Status.COMMITTED, commit(journal, file, both, appended, true), "對照：追加");
        assertEquals(rejected, commit(journal, file, appended, both, true), "追加之後也不能減回去");
        assertEquals(HomeJournalCodec.decode(appended), SessionRecoveryState.load(file).allFlushedSessions().get(SID));
    }

    @Test void homeSelectEdgeMatchesM7EncodingBytes() throws Exception {
        var row = ledger(active(), without(entries(active()), NEW)); var before = HomeJournalCodec.decode(row);
        var expected = M7HomeJournalTest.measured(1);
        // 與 SuperpositionSessionManager.commitHomeSelect 相同：以 8 參數建構子建立選了 HOME 的列。
        var after = new HomeSessionRecord(before.sessionUuid(), before.chamberUuid(), before.rootAnchor(), before.entryEndpoint(), before.participants(), before.spaceLeases(),
                SessionState.MEASURED, new HomeSessionRecord.Home(new HomeSessionRecord.Selected(HomeDoorLayout.key(SID), player(0), 20), -1, -1, -1, List.of(), List.of(),
                        Optional.empty(), -1, new HomeSessionRecord.None(), Optional.empty()));
        assertTrue(HomeSessionRecord.edge(before, after, true));
        assertFalse(HomeSessionRecord.edge(before, after, false), "選擇是 restore CAS");
        assertTrue(after.homeSelected() && after.selected() && after.explore().isEmpty());
        assertEquals(expected, HomeJournalCodec.encode(after));
        assertArrayEquals(raw(HomeJournalCodec.encode(HomeJournalCodec.decodeHome(expected))), raw(HomeJournalCodec.encode(after)));
        assertEquals(M7_SELECTED_ROW_SHA256, sha256(raw(HomeJournalCodec.encode(after))), "M7 列的編碼與 M8 之前逐 byte 相同");
        // 沒有選 HOME 就不能丟掉 Explore；M7 列也不能補上 Explore。
        var m7 = M7BudgetSpikeTest.home(1);
        for (boolean restore : new boolean[] {true, false}) {
            assertFalse(edge(row, m7, restore), "同狀態丟掉 Explore");
            assertFalse(edge(row, state(m7, "RETURNING"), restore), "返還時丟掉 Explore");
            assertFalse(edge(m7, row, restore), "M7 列補上 Explore");
        }
        assertTrue(edge(row, expected, true), "對照");
        var returned = expected.copy(); returned.getList("Participants", 10).getCompound(0).putBoolean("Returned", true);
        assertFalse(edge(row, returned, true), "選 HOME 夾帶返還");
        var leased = expected.copy(); leased.put("SpaceLeases", M7BudgetSpikeTest.home(2).getList("SpaceLeases", 10));
        assertFalse(edge(row, leased, true), "選 HOME 夾帶租約");
        var file = directory.resolve("data/session.dat");
        SessionJournalStore.write(file, M7BudgetSpikeTest.wrap(List.of(row)));
        var journal = SessionRecoveryState.load(file); journal.requireHealthy();
        assertTrue(journal.commitHome(() -> journal.save(file.toFile(), null), before, after, true).committed());
        assertEquals(expected, SessionJournalStore.read(file).getCompound("data").getList("Records", 10).getCompound(0), "磁碟上只剩 M7 列");
    }

    @Test void generalSelectEdgeKeepsOnlySelectedEntry() {
        var before = HomeJournalCodec.decode(active());
        assertFalse(before.selected() || before.homeSelected());
        for (int choice : CHOICES) {
            var after = HomeJournalCodec.decode(choose(active(), choice));
            assertTrue(HomeSessionRecord.edge(before, after, true), "選 " + choice);
            assertFalse(HomeSessionRecord.edge(before, after, false), "選擇是 restore CAS");
            var explore = after.explore().orElseThrow();
            assertEquals(List.of(before.explore().orElseThrow().candidateLedger().get(choice)), explore.candidateLedger());
            assertEquals(before.explore().orElseThrow().candidateContext(), explore.candidateContext());
            assertInstanceOf(CandidateSelection.Selected.class, explore.candidateSelection());
            assertEquals(before.home(), after.home(), "Home.Selection 保持 UNSELECTED，其他欄位不動");
            assertTrue(after.selected()); assertFalse(after.homeSelected());
        }
        // 保留收據的狀態 ⇔ 已選定（spec 7.1）。
        rejected("選擇與狀態", state(active(), "MEASURED"));
        for (var state : List.of("ARMING", "SUPERPOSITION", "RETURNING")) rejected("選擇與狀態", state(choose(active(), NEW), state));
    }

    /** M9 的 enum 集合（M9 spec 第 13 節、7.2，V02）：{@code CloseReason} 在最後加 {@code PREPARE_TIMEOUT}；其餘值都不變。 */
    @Test void m9EnumSets() {
        assertEquals(List.of("ALL_CROSSED", "EXPIRED", "PARTICIPANT_CLOSED", "ENTRY_STOPPED", "RESTART_CLOSED",
                "ROOT_DISABLED", "ROOT_INVALID_STRUCTURE", "ROOT_DESTROYED", "ROOT_IDENTITY_MISMATCH", "PREPARE_TIMEOUT"),
                Arrays.stream(HomeSessionRecord.CloseReason.values()).map(Enum::name).toList());
        assertEquals(List.of("ENTRY_AUTHORITY_INVALID", "AUTHORITY_CORRUPT", "AUTHORITY_UNREADABLE", "TRANSFER_RECOVERY_REQUIRED"),
                Arrays.stream(HomeSessionRecord.Seal.values()).map(Enum::name).toList());
        assertEquals(List.of("ALLOCATION_IO_FAILED", "PROJECTION_FAILED", "MATERIALIZE_FAILED", "AUTHORITY_UNREADABLE", "EXISTING_INELIGIBLE",
                "AUTHORITY_CORRUPT", "PROJECTION_CONFLICT", "ENTRY_AUTHORITY_INVALID", "TRANSFER_RECOVERY_REQUIRED"),
                Arrays.stream(HomeSessionRecord.ExploreSeal.values()).map(Enum::name).toList());
        assertEquals(List.of("ROOT_DISABLED", "ROOT_INVALID_STRUCTURE", "ROOT_DESTROYED", "ROOT_IDENTITY_MISMATCH"),
                Arrays.stream(HomeSessionRecord.RootReason.values()).map(Enum::name).toList());
        assertEquals(List.of("OPEN", "CLOSE_IF_CLEAR_ELSE_OPEN"), Arrays.stream(HomeSessionRecord.DoorGoal.values()).map(Enum::name).toList());
        assertEquals(List.of("PREPARE", "PASSAGE"), Arrays.stream(HomeSessionRecord.Phase.values()).map(Enum::name).toList());
        assertEquals(List.of("LOW", "DISABLED", "INVALID"), Arrays.stream(HomeSessionRecord.Signal.values()).map(Enum::name).toList());
    }

    /** V17：{@link HomeJournalCodec#decodeHome} 就是 M7 build 的 decoder，遇到 RecordVersion 3 一律拒絕，連其他欄位都是 M7 的形狀時也一樣。 */
    @Test void m7DecoderRejectsRecordVersionThree() {
        var m7 = M7BudgetSpikeTest.home(1);
        assertDoesNotThrow(() -> HomeJournalCodec.decodeHome(m7));
        for (var row : List.of(active(), choose(active(), NEW), open(collapsing(EXISTING))))
            assertThrows(IllegalArgumentException.class, () -> HomeJournalCodec.decodeHome(row));
        var bare = m7.copy(); bare.putInt("RecordVersion", 3);
        var failure = assertThrows(IllegalArgumentException.class, () -> HomeJournalCodec.decodeHome(bare));
        assertTrue(failure.getMessage().endsWith("RecordVersion"), failure::getMessage);
    }

    @Test void rejectsContextOrLedgerOutsideFrozenPolicy() {
        for (int policy : new int[] {1, 2}) { var row = active(); at(row, "Explore/CandidateContext").putInt("PolicyVersion", policy); rejected("候選 policy", row); }
        var m4 = active(); at(m4, "Explore").put("CandidateContext", SessionRecoverySchema3Test.context(SessionRecoverySchema3Test.fixture(false, true)));
        rejected("候選 policy", m4);
        // policy1 只選 random；來源 amplified、目標 normal 對它也合法，所以只有版本與 context 不符。
        var older = active(); var intent = at(ledger(older).getCompound(NEW), "Candidate/Intent");
        intent.putInt("PolicyVersion", 1); intent.putString("ProfileId", NewUniverseIntent.RANDOM_PROFILE_ID);
        rejected("NEW intent 與 context 不符", older);
        var legacy = active(); var four = new NbtCompound();
        four.putByteArray("AllocationToken", SessionRecoverySchema3Test.bytes(23)); four.putByteArray("GenerationSeedMaterial", SessionRecoverySchema3Test.bytes(31));
        four.putString("Profile", "VANILLA_OVERWORLD_SHARED_SEED_V1"); four.putInt("ProfileVersion", 1);
        ledger(legacy).getCompound(NEW).getCompound("Candidate").put("Intent", four);
        rejected("NEW intent 與 context 不符", legacy);
        var foreign = active(); ledger(foreign).getCompound(NEW).getCompound("DoorKey").putUuid("SessionUuid", new UUID(8, 8));
        rejected("候選門不屬於這個 session", foreign);
        var sameDoor = active(); door(ledger(sameDoor).getCompound(NEW), -2, "NEGATIVE_LATERAL");
        rejected("重複候選", sameDoor);
        var sameId = active(); ledger(sameId).getCompound(NEW).getCompound("Candidate").putByteArray("CandidateId", SessionRecoverySchema3Test.bytes(1));
        rejected("重複候選", sameId);
        rejected("候選順序", ledger(active(), entries(active()).reversed()));
        var stranger = choose(active(), NEW); at(stranger, "Explore/CandidateSelection").putUuid("SelectedBy", new UUID(8, 8));
        rejected("一般門的選門者", stranger);
    }

    /** M8 列的 NEW intent 與舊候選列一樣，載入與寫出前都要過 server-bound 的 validator（M6:176、:193）。 */
    @Test void m6IntentValidatorCoversExploreLedger() throws Exception {
        var seen = new ArrayList<NewUniverseIntent>();
        for (var row : List.of(active(), choose(active(), NEW))) {
            var data = M7BudgetSpikeTest.wrap(List.of(row)).getCompound("data");
            seen.clear(); SessionRecoveryState.fromNbt(data, seen::addAll).requireHealthy();
            assertEquals(1, seen.size());
            assertArrayEquals(SessionRecoverySchema3Test.bytes(23), seen.getFirst().allocationToken().bytes());
            assertThrows(IllegalStateException.class, () -> SessionRecoveryState.fromNbt(data).requireHealthy(), "沒有 validator 時整份 journal 不可用");
        }
        seen.clear(); SessionRecoveryState.fromNbt(M7BudgetSpikeTest.wrap(List.of(choose(active(), EXISTING))).getCompound("data"), seen::addAll).requireHealthy();
        assertEquals(List.of(), seen);
        // 寫出：在走廊追加一筆 NEW。
        var before = ledger(active(), without(entries(active()), NEW)); var file = directory.resolve("data/session.dat");
        SessionJournalStore.write(file, M7BudgetSpikeTest.wrap(List.of(before))); byte[] disk = Files.readAllBytes(file);
        var refusing = SessionRecoveryState.load(file, intents -> { throw new IllegalStateException("注入：provider 不可用"); }); refusing.requireHealthy();
        assertEquals(SessionRecoveryState.CommitResult.Status.RESTORED, commit(refusing, file, before, active(), true));
        assertArrayEquals(disk, Files.readAllBytes(file), "validator 不過就不寫出");
        var recording = SessionRecoveryState.load(file, seen::addAll); recording.requireHealthy();
        assertEquals(SessionRecoveryState.CommitResult.Status.COMMITTED, commit(recording, file, before, active(), true));
        assertFalse(seen.isEmpty());
        for (var intent : seen) assertArrayEquals(SessionRecoverySchema3Test.bytes(23), intent.allocationToken().bytes());
    }

    @Test void destinationIsWrittenOnceAtCommit() {
        for (int choice : CHOICES) {
            var measured = choose(active(), choice); var committed = commit(measured);
            assertTrue(edge(measured, committed, true), "提交 " + choice);
            assertFalse(edge(measured, committed, false), "提交是 restore CAS");
            assertFalse(edge(measured, settle(committed), true), "提交夾帶返還");
            assertFalse(edge(measured, watermark(committed), true), "提交夾帶 context");
            var picker = committed.copy(); at(picker, "Explore/CandidateSelection").putUuid("SelectedBy", player(1));
            assertFalse(edge(measured, picker, true), "提交時改選門者");
            var later = committed.copy(); at(later, "Explore/CandidateSelection").putLong("SelectedAtGameTime", 21);
            assertFalse(edge(measured, later, true), "提交時改選定時間");
            for (var wrong : List.of(kind("NONE"), choice == SOURCE ? universe(HERE) : kind("SOURCE"), universe(THIRD))) {
                var row = committed.copy(); at(row, "Explore").put("Destination", wrong);
                rejected("目的地", row);
            }
            var early = measured.copy(); at(early, "Explore").put("Destination", at(committed, "Explore/Destination").copy());
            rejected("目的地", early);
            var backdated = committed.copy(); backdated.getCompound("Home").putLong("CommittedAtGameTime", 19);
            rejected("提交時間", backdated);
        }
        var unselected = active(); at(unselected, "Explore").put("Destination", kind("SOURCE"));
        rejected("目的地", unselected);
    }

    /** 一般門列的結案沿 M7§9.2 的驗證表，只少了原艙停止（spec 5.5）。 */
    @Test void closeKeepsM7MatrixWithoutRootReasons() {
        var ready = open(collapsing(EXISTING)); var unreadable = seal(ready, "AUTHORITY_UNREADABLE");
        var restart = observed("RESTART_CLOSED", 1230); restart.putUuid("StartupInstanceUuid", new UUID(7, 900));
        var low = observed("ENTRY_STOPPED", 1230); low.putString("Signal", "LOW");
        var invalid = low.copy(); invalid.putString("Signal", "INVALID");
        record Case(NbtCompound row, String reason, NbtCompound evidence) {}
        for (var c : List.of(new Case(cross(ready, 25), "ALL_CROSSED", kind("ALL_CROSSED")), new Case(ready, "EXPIRED", observed("EXPIRED", 1230)),
                new Case(ready, "PARTICIPANT_CLOSED", participant("PASSAGE")), new Case(collapsing(NEW), "PARTICIPANT_CLOSED", participant("PREPARE")),
                new Case(ready, "ENTRY_STOPPED", low), new Case(ready, "ENTRY_STOPPED", invalid),
                new Case(ready, "RESTART_CLOSED", restart), new Case(unreadable, "RESTART_CLOSED", restart))) {
            var closed = close(c.row(), c.reason(), c.evidence());
            assertTrue(edge(c.row(), closed, false), c.reason());
            assertFalse(edge(c.row(), closed, true), "結案是 roll-forward：" + c.reason());
        }
        for (var reason : List.of("ROOT_DISABLED", "ROOT_INVALID_STRUCTURE", "ROOT_DESTROYED", "ROOT_IDENTITY_MISMATCH")) {
            var stop = observed("ROOT_STOP", 25); stop.putString("Reason", reason);
            rejected("結案停止原因", close(ready, reason, stop));
            for (var row : List.of(choose(active(), NEW), ready, unreadable)) {
                var stopped = row.copy(); stopped.getCompound("Home").putString("StopReason", reason); stopped.getCompound("Home").putLong("StoppedAtGameTime", 25);
                rejected("一般門列不接受原艙停止", stopped);
            }
        }
        for (var reason : SEALS) if (!reason.equals("AUTHORITY_UNREADABLE"))
            rejected("結案來源", close(seal(reason.equals(RECOVERY) ? ready : collapsing(EXISTING), reason), "RESTART_CLOSED", restart));
    }

    /** 其餘單步邊比照 M7§9.1 的分類（spec 7.3）。 */
    @Test void generalEdgesFollowM7Classification() {
        var measured = choose(active(), NEW);
        var one = measured.copy(); one.getList("Participants", 10).getCompound(0).putBoolean("Returned", true);
        var two = one.copy(); two.getList("Participants", 10).getCompound(1).putBoolean("Returned", true);
        assertTrue(edge(measured, one, false), "返還一位");
        assertFalse(edge(measured, one, true), "返還是 roll-forward");
        assertFalse(edge(measured, two, false), "一次返還兩位");
        var dormant = settle(measured); var leased = dormant.copy(); leased.put("SpaceLeases", measured.getList("SpaceLeases", 10).copy());
        assertTrue(edge(leased, dormant, false), "清租約");
        var collapsing = collapsing(NEW); var ready = open(collapsing);
        assertTrue(edge(dormant, collapsing, true), "DORMANT 提交");
        assertTrue(edge(collapsing, ready, true), "開通道");
        assertFalse(edge(collapsing, ready, false), "開通道是 restore CAS");
        // 1.5.0 P5：開服時，沒有人穿過的通道退回準備中。
        assertTrue(edge(ready, collapsing, true), "沒有人穿過：退回準備中");
        assertFalse(edge(ready, collapsing, false), "退回準備中是 restore CAS");
        assertFalse(edge(cross(ready, 1), collapsing, true), "有人穿過：不退回");
        assertFalse(edge(ready, watermark(collapsing), true), "退回準備中夾帶 context");
        assertTrue(edge(ready, cross(ready, 1), false), "跨越一位");
        assertFalse(edge(ready, cross(ready, 2), false), "一次跨越兩位");
        for (var reason : Stream.concat(ENTRY_SEALS.stream(), Stream.of(RECOVERY)).toList()) {
            var sealed = seal(ready, reason);
            assertTrue(edge(ready, sealed, false), "READY 封存：" + reason);
            assertFalse(edge(ready, sealed, true), "封存是 roll-forward：" + reason);
            assertFalse(edge(sealed, collapsing, true), "曾 READY 的不重開：" + reason);
            assertFalse(edge(sealed, ready, true), "曾 READY 的不重開：" + reason);
        }
        for (var reason : SEALS) {
            if (reason.equals(RECOVERY)) continue;
            var sealed = seal(collapsing, reason);
            assertTrue(edge(collapsing, sealed, false), "COLLAPSING 封存：" + reason);
            assertFalse(edge(collapsing, sealed, true), "封存是 roll-forward：" + reason);
            assertEquals(RETRYABLE.contains(reason), edge(sealed, collapsing, true), "重試：" + reason);
            assertFalse(edge(sealed, collapsing, false), "重試是 restore CAS：" + reason);
        }
    }

    // ---- 手寫的列（同 package 的 M8 列測試共用） ----

    /** 未選定的 M8 列（SUPERPOSITION）：M7 的手寫 fixture 加上 Explore，ledger 依序是 SOURCE、NEW、EXISTING 各一筆。 */
    static NbtCompound active() {
        var row = M7BudgetSpikeTest.home(1); row.putInt("RecordVersion", 3); row.putInt("TravelCapabilityVersion", 2);
        var context = CandidateJournalCodecTest.m6Context(); context.putInt("PolicyVersion", 3); context.putLong("DiscoveryWatermark", 0);
        context.put("SourceFamilyRef", catalog(HERE, "OVERWORLD"));
        var explore = new NbtCompound(); explore.putInt("ExploreRevision", 1); explore.put("CandidateContext", context);
        explore.put("CandidateSelection", kind("SELECTABLE")); explore.put("Destination", kind("NONE")); explore.putString("SealedReason", "");
        row.put("Explore", explore);
        return ledger(row, List.of(entry(-2, "NEGATIVE_LATERAL", "SOURCE", 1), entry(-2, "POSITIVE_LATERAL", "NEW", 3), entry(5, "NEGATIVE_LATERAL", "EXISTING", 2)));
    }
    /** NEW 用 policy3 的 toggle（material 首 byte 為 2，同 CandidateResolverTest），AllocationToken 是 {@code bytes(id + 20)}；EXISTING 指向 {@link #ELSEWHERE}。 */
    static NbtCompound entry(long station, String side, String kind, int id) {
        var entry = CandidateJournalCodecTest.m6Entry(SID); door(entry, station, side);
        var candidate = entry.getCompound("Candidate"); candidate.putString("Kind", kind); candidate.putByteArray("CandidateId", SessionRecoverySchema3Test.bytes(id));
        if (kind.equals("NEW")) {
            var intent = candidate.getCompound("Intent"); byte[] material = new byte[32]; material[0] = 2;
            intent.putByteArray("AllocationToken", SessionRecoverySchema3Test.bytes(id + 20)); intent.putByteArray("GenerationSeedMaterial", material);
            intent.putInt("PolicyVersion", 3); intent.putString("ProfileId", NewUniverseIntent.TOGGLE_AMPLIFIED_PROFILE_ID);
        } else candidate.remove("Intent");
        if (kind.equals("EXISTING")) candidate.putUuid("UniverseId", ELSEWHERE);
        return entry;
    }
    static void door(NbtCompound entry, long station, String side) {
        entry.getCompound("DoorKey").putLong("LogicalStationIndex", station); entry.getCompound("DoorKey").putString("WallSide", side);
    }
    static NbtCompound filled(int count) {
        var entries = new ArrayList<NbtCompound>();
        for (int i = 0; i < count; i++) {
            var entry = entry(i, "NEGATIVE_LATERAL", "SOURCE", 1);
            entry.getCompound("Candidate").putByteArray("CandidateId", ByteBuffer.allocate(32).putInt(i).array()); entries.add(entry);
        }
        return ledger(active(), entries);
    }
    /** 選第 {@code choice} 筆一般門（時間 20）：MEASURED，ledger 只剩那一筆；參與者與租約不動。 */
    static NbtCompound choose(NbtCompound row, int choice) {
        var chosen = ledger(row).getCompound(choice); var next = ledger(state(row, "MEASURED"), List.of(chosen));
        var selection = kind("SELECTED"); selection.put("DoorKey", chosen.getCompound("DoorKey").copy());
        selection.putByteArray("CandidateId", chosen.getCompound("Candidate").getByteArray("CandidateId"));
        selection.putUuid("SelectedBy", player(0)); selection.putLong("SelectedAtGameTime", 20); selection.putInt("SelectionRevision", 1);
        at(next, "Explore").put("CandidateSelection", selection); return next;
    }
    /** MEASURED→COLLAPSING：提交時間 21 與目的地。 */
    static NbtCompound commit(NbtCompound measured) {
        var next = state(measured, "COLLAPSING"); next.getCompound("Home").putLong("CommittedAtGameTime", 21);
        var candidate = ledger(next).getCompound(0).getCompound("Candidate");
        at(next, "Explore").put("Destination", switch (candidate.getString("Kind")) {
            case "EXISTING" -> universe(ELSEWHERE);
            case "NEW" -> universe(UniverseAllocationLedger.deriveUniverseId(new CandidateBytes(candidate.getCompound("Intent").getByteArray("AllocationToken"))).value());
            default -> kind("SOURCE");
        });
        return next;
    }
    /** 已提交、全員返還、租約清空的一般門列。 */
    static NbtCompound collapsing(int choice) { return settle(commit(choose(active(), choice))); }
    static NbtCompound settle(NbtCompound row) {
        var next = row.copy(); next.put("SpaceLeases", new NbtList());
        for (var person : next.getList("Participants", 10)) ((NbtCompound) person).putBoolean("Returned", true);
        return next;
    }
    /** COLLAPSING→PASSAGE_READY：30 開、1230 到期。 */
    static NbtCompound open(NbtCompound collapsing) {
        var next = state(collapsing, "PASSAGE_READY"); next.getCompound("Home").putLong("PassageOpenedAtGameTime", 30);
        next.getCompound("Home").putLong("PassageExpiresAtGameTime", 1230); return next;
    }
    /** 前 {@code count} 位已跨越。 */
    static NbtCompound cross(NbtCompound ready, int count) {
        var next = ready.copy(); next.getCompound("Home").put("Crossed", players(next, count)); return next;
    }
    /** 進入 SEALED；TRANSFER_RECOVERY_REQUIRED 另帶一位待恢復的參與者。 */
    static NbtCompound seal(NbtCompound row, String reason) {
        var next = state(row, "SEALED"); at(next, "Explore").putString("SealedReason", reason);
        if (reason.equals(RECOVERY)) next.getCompound("Home").put("RecoveryRequired", players(next, 1));
        return next;
    }
    /** 時間 1300 的 CLOSE；門目標照 M7 的規則。 */
    static NbtCompound close(NbtCompound row, String reason, NbtCompound evidence) {
        var next = row.copy(); var intent = kind("CLOSE"); intent.putInt("CloseRevision", 1); intent.putString("CloseReason", reason);
        intent.putLong("ClosedAtGameTime", 1300); intent.putString("DoorGoal", reason.equals("PARTICIPANT_CLOSED") ? "CLOSE_IF_CLEAR_ELSE_OPEN" : "OPEN");
        intent.put("Evidence", evidence.copy()); next.getCompound("Home").put("CloseIntent", intent); return next;
    }
    static NbtCompound observed(String kind, long time) { var evidence = kind(kind); evidence.putLong("ObservedAtGameTime", time); return evidence; }
    static NbtCompound participant(String phase) {
        var evidence = observed("PARTICIPANT_CLOSED", 1230); evidence.putUuid("Actor", player(0)); evidence.putString("Phase", phase); return evidence;
    }
    static NbtCompound kind(String kind) { return M7BudgetSpikeTest.kind(kind); }
    static NbtCompound catalog(UUID universe, String role) {
        var source = kind("CATALOG"); source.putString("Role", role); source.putUuid("UniverseId", universe); return source;
    }
    static NbtCompound universe(UUID id) { var destination = kind("UNIVERSE"); destination.putUuid("UniverseId", id); return destination; }
    /** 只把凍結的 DiscoveryWatermark 由 0 改成 1；列本身仍合法。 */
    static NbtCompound watermark(NbtCompound row) {
        var next = row.copy(); at(next, "Explore/CandidateContext").putLong("DiscoveryWatermark", 1); return next;
    }
    static NbtCompound state(NbtCompound row, String state) { var next = row.copy(); next.putString("State", state); return next; }
    /** {@code M7BudgetSpikeTest.home} 的第 {@code index} 位參與者。 */
    static UUID player(int index) { return new UUID(7, 100 + index); }
    static NbtList players(NbtCompound row, int count) {
        var list = new NbtList(); for (int i = 0; i < count; i++) list.add(row.getList("Participants", 10).getCompound(i).get("PlayerUuid").copy());
        return list;
    }
    /** {@code path} 以斜線分隔；空字串是 {@code row} 本身。回傳的是列內的同一個物件。 */
    static NbtCompound at(NbtCompound row, String path) {
        var result = row; if (!path.isEmpty()) for (var key : path.split("/")) result = result.getCompound(key);
        return result;
    }
    static NbtList ledger(NbtCompound row) { return row.getCompound("Explore").getList("CandidateLedger", 10); }
    static NbtCompound ledger(NbtCompound row, List<NbtCompound> entries) {
        var next = row.copy(); var list = new NbtList(); for (var entry : entries) list.add(entry.copy());
        next.getCompound("Explore").put("CandidateLedger", list); return next;
    }
    static List<NbtCompound> entries(NbtCompound row) { return ledger(row).stream().map(entry -> (NbtCompound) entry).toList(); }
    static List<NbtCompound> without(List<NbtCompound> entries, int index) { var kept = new ArrayList<>(entries); kept.remove(index); return kept; }

    // ---- 斷言與 raw bytes ----

    private static boolean edge(NbtCompound from, NbtCompound to, boolean restore) {
        return HomeSessionRecord.edge(HomeJournalCodec.decode(from), HomeJournalCodec.decode(to), restore);
    }
    private static SessionRecoveryState.CommitResult.Status commit(SessionRecoveryState journal, Path file, NbtCompound from, NbtCompound to, boolean restore) {
        return journal.commitHome(() -> journal.save(file.toFile(), null), HomeJournalCodec.decode(from), HomeJournalCodec.decode(to), restore).status();
    }
    private static void rejected(String rule, NbtCompound row) {
        var failure = assertThrows(IllegalArgumentException.class, () -> HomeJournalCodec.decode(row), rule);
        assertTrue(failure.getMessage().contains(rule), () -> "應由這條規則拒絕：" + rule + "；實際：" + failure.getMessage());
    }
    /** 一列不合法，整份 journal 就不可用；同檔的合法舊列也不會單獨留下。 */
    private static void journalRejected(String rule, NbtCompound row) {
        var data = M7BudgetSpikeTest.wrap(List.of(M7HomeJournalTest.other(), row)).getCompound("data");
        var failure = assertThrows(IllegalStateException.class, () -> SessionRecoveryState.fromNbt(data, intents -> { }).requireHealthy(), rule);
        assertTrue(failure.getMessage().contains(rule), () -> "應由這條規則拒絕：" + rule + "；實際：" + failure.getMessage());
    }
    private static byte[] raw(NbtCompound nbt) throws IOException {
        var bytes = new ByteArrayOutputStream(); NbtIo.write(nbt, new DataOutputStream(bytes)); return bytes.toByteArray();
    }
    private static String sha256(byte[] value) throws Exception { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value)); }
    /** 寫出 {@code nbt}，其中 {@code duplicate} 路徑的欄位連續寫兩次。 */
    private static void writeRaw(Path file, NbtCompound nbt, String duplicate) throws IOException {
        try (var out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file)))) {
            out.writeByte(10); out.writeUTF(""); writePayload(out, nbt, "", duplicate);
        }
    }
    private static void writePayload(DataOutputStream out, NbtElement element, String path, String duplicate) throws IOException {
        if (element instanceof NbtCompound compound) {
            for (var key : compound.getKeys()) {
                var child = compound.get(key); String childPath = path.isEmpty() ? key : path + "/" + key;
                for (int i = 0; i < (childPath.equals(duplicate) ? 2 : 1); i++) {
                    out.writeByte(child.getType()); out.writeUTF(key); writePayload(out, child, childPath, duplicate);
                }
            }
            out.writeByte(0);
        } else if (element instanceof NbtList list) {
            out.writeByte(list.getHeldType()); out.writeInt(list.size());
            for (var child : list) writePayload(out, child, path + "/[]", duplicate);
        } else element.write(out);
    }
}
