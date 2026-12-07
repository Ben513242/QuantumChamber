package dev.quantumchamber.persistence;

import static dev.quantumchamber.persistence.M7ExploreRecordTest.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.persistence.HomeJournalBudget.CapacityExceeded;
import dev.quantumchamber.persistence.HomeJournalBudget.Reserve;
import dev.quantumchamber.persistence.SessionRecoveryState.CommitResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * M8 T4（spec 7.6、D-13、D-24；V19）：M8 列的完成預留與單 SID 收據。期望的峰值都是手寫的列，用量是原生 tracker 的實測值（{@link M7BudgetSpikeTest#measure}）。
 * 耗時與滿載的 ledger 在 {@link M7ExploreBudgetScaleTest}。帶 16 MiB 填充的列用 {@code assertTrue(equals)} 比較，失敗訊息才不會印出整份填充。
 */
class M7ExploreBudgetTest {
    private static final long LIMIT = M7BudgetSpikeTest.LIMIT;
    /** 當站權威的三種封存：SOURCE 列只有這三種（spec 5.2）；通道開了之後，除了傳送待恢復也只有這三種。 */
    private static final List<String> ENTRY_SEALS = List.of("ENTRY_AUTHORITY_INVALID", "AUTHORITY_CORRUPT", "AUTHORITY_UNREADABLE");

    @TempDir Path directory;
    /** 一列在 journal 的兩道檢查中占多少：{@code hot} 是用量加完成預留，{@code receipt} 是最壞的單 SID 收據。 */
    private record Claim(long hot, long receipt) {}
    private final Map<NbtCompound, Claim> claims = new HashMap<>();
    @BeforeAll static void version() { net.minecraft.SharedConstants.createGameVersion(); }

    /** M7 列的數值是 M8 T4 之前的 HomeJournalBudget 算出來的；成長與收據都要逐位元組相同。 */
    @Test void m7RowsKeepExactReserve() {
        record Case(String label, NbtCompound row, long growth, long receipt) {}
        for (var c : List.of(new Case("未選定", M7BudgetSpikeTest.home(1), 17416, 44558), new Case("未選定，64 租約", M7BudgetSpikeTest.home(64), 784, 44558),
                new Case("ARMING", state(M7BudgetSpikeTest.home(1), "ARMING"), 17430, 44558), new Case("RETURNING", state(M7BudgetSpikeTest.home(1), "RETURNING"), 0, 0),
                new Case("MEASURED", M7HomeJournalTest.measured(1), 2010, 44558), new Case("MEASURED，64 租約", M7HomeJournalTest.measured(64), 48, 44558),
                new Case("COLLAPSING，64 租約", homeCollapsing(64), 44, 44558),
                new Case("PASSAGE_READY", HomeJournalCodec.encode(M7CloseMatrixTest.ready(0, "", -1)), 2264, 44558),
                new Case("SEALED，重啟限定", HomeJournalCodec.encode(M7CloseMatrixTest.sealed(HomeSessionRecord.Seal.AUTHORITY_UNREADABLE)), 2238, 44558),
                new Case("SEALED，永久", HomeJournalCodec.encode(M7CloseMatrixTest.sealed(HomeSessionRecord.Seal.ENTRY_AUTHORITY_INVALID)), 0, 0),
                new Case("CLOSE", HomeJournalCodec.encode(M7HomeHistoryTest.closed(31)), 0, 43360))) {
            var reserve = reserve(c.row());
            assertEquals(List.of(c.growth(), c.receipt()), List.of(reserve.growth(), reserve.receipt()), c.label());
        }
    }

    /**
     * 除了候選追加，一趟 M8 旅程的每一步都不會讓 journal 的兩道檢查變大：整份的「用量＋完成預留」，以及單 SID 的最壞收據。所以寫得進的列，之後每一步也都寫得進。
     * 走五種 ledger，以及只有一位參與者的旅程；逐位返還、逐位跨越合併成一步。最後在恰好 16 MiB 的邊界上經正式提交各走一段；JUnit 拿不到回程終局 owner 的 mint，
     * 所以 CLOSE 只比用量。
     */
    @Test void selectionsCloseCrossedAndSealsFitReserve() throws Exception {
        var three = entries(active()); var empty = ledger(active(), List.of());
        for (var corridor : List.of(active(), ledger(active(), List.of(three.get(SOURCE))), ledger(active(), List.of(three.get(EXISTING))), ledger(active(), List.of(three.get(NEW))),
                empty, alone(active()), alone(empty))) corridorJourney(corridor);
        for (var arming : List.of(state(empty, "ARMING"), state(alone(empty), "ARMING"))) {
            step("入場", arming, state(arming, "SUPERPOSITION"), true); step("入場前取消", arming, state(arming, "RETURNING"), true);
            step("入場前的租約聯集", arming, wide(arming), false);
        }
        // 預留恰好是最大的那個形狀，不是寬鬆的估計。
        for (var start : List.of(active(), alone(active()))) {
            assertEquals(size(commit(choose(wide(start), NEW))) - size(ledger(start, List.of(three.get(NEW)))), growth(start), "未選定：64 租約、選了最大的那一筆並提交");
            for (int choice : new int[] {NEW, EXISTING}) {
                var collapsing = settle(commit(choose(start, choice))); assertEquals(size(largestClose(collapsing)) - size(collapsing), growth(collapsing), "清租約之後：全員跨越並結案");
            }
            var source = settle(commit(choose(start, SOURCE)));
            assertEquals(size(seal(source, "ENTRY_AUTHORITY_INVALID")) - size(source), growth(source), "SOURCE：只剩封存");
        }
        assertEquals(growth(ledger(active(), List.of(three.get(NEW)))), growth(empty), "空 ledger 比照一筆 NEW");

        var corridor = ledger(active(), without(three, NEW)); var measured = choose(wide(corridor), 1); var ready = open(collapsing(EXISTING));
        commitsAtLimit("general", corridor, wide(corridor), measured, commit(measured));
        commitsAtLimit("passage", ready, cross(ready, 1), seal(cross(ready, 1), "ENTRY_AUTHORITY_INVALID"));
        commitsAtLimit("source", collapsing(SOURCE), seal(collapsing(SOURCE), "ENTRY_AUTHORITY_INVALID"));
        // 空 ledger 的代理列比實際列多一筆 NEW；那一筆只供計算，不得另外占用 16 MiB。
        commitsAtLimit("empty", state(empty, "ARMING"), empty, wide(empty), homeSelected(wide(empty)));
    }

    /** 形狀用 {@code getSizeInBytes} 量；對列舉到的每個形狀與它的收據，都等於有界 tracker 的用量。 */
    @Test void shapeSizesMatchBoundedTracker() throws Exception {
        var rows = new ArrayList<>(List.of(M7BudgetSpikeTest.home(1), M7HomeJournalTest.measured(64), homeCollapsing(1), HomeJournalCodec.encode(M7CloseMatrixTest.ready(0, "", -1))));
        for (var start : List.of(active(), alone(active()), ledger(active(), List.of()))) {
            rows.add(start); rows.add(state(start, "RETURNING"));
            for (int choice = 0; choice < ledger(start).size(); choice++) {
                var collapsing = settle(commit(choose(start, choice))); rows.addAll(List.of(choose(start, choice), collapsing, seal(collapsing, "AUTHORITY_UNREADABLE")));
            }
        }
        for (var row : rows) for (var shape : HomeJournalBudget.shapes(reserve(row).input())) {
            var hot = HomeJournalCodec.encode(shape); assertEquals(size(hot), hot.getSizeInBytes(), () -> row.getString("State") + " 的形狀 " + shape.state());
            if (shape.home().closeIntent() instanceof HomeSessionRecord.Close) {
                var receipt = HomeReceiptStore.wrapper(shape); assertEquals(size(receipt), receipt.getSizeInBytes(), () -> row.getString("State") + " 的收據 " + shape.home().closeIntent());
            }
        }
    }

    /** 容量不足只拒絕那一批：journal 與已提交的候選不變，這趟旅程照常，已發佈的門仍選得成（spec 7.4、7.6）。 */
    @Test void candidateAppendCapacityExceededKeepsCommittedKeys() throws Exception {
        var three = entries(active());
        var one = wide(ledger(active(), List.of(three.get(EXISTING)))); var two = wide(ledger(active(), without(three, NEW)));
        long reserve = size(commit(choose(one, 0))) - size(one); int room = (int) room(padded(one, 0), reserve);
        var before = padded(one, room); var after = padded(two, room);
        assertTrue(M7BudgetSpikeTest.measure(M7BudgetSpikeTest.wrap(List.of(after))) <= LIMIT, "前提：追加本身還在 16 MiB 之內，擋下它的是完成預留");
        var file = save("append"); SessionJournalStore.write(file, M7BudgetSpikeTest.wrap(List.of(before)));
        var journal = load(file); var rows = journal.allSessions(); byte[] disk = Files.readAllBytes(file);
        var refused = submit(journal, file, before, after, true);
        assertEquals(CommitResult.Status.REJECTED, refused.status());
        assertInstanceOf(CapacityExceeded.class, refused.failure().orElseThrow());
        assertTrue(rows.equals(journal.allSessions()) && rows.equals(journal.allFlushedSessions()), "journal 不變"); assertArrayEquals(disk, Files.readAllBytes(file));
        assertEquals(entries(before), entries(HomeJournalCodec.encode((HomeSessionRecord) journal.allSessions().get(M7BudgetSpikeTest.SID))), "已提交的候選不變");
        assertTrue(!journal.isDirty() && journal.pendingSessions().isEmpty() && journal.uncheckedSessions().isEmpty() && journal.quarantinedSessions().isEmpty(), "旅程沒有失敗");
        assertTrue(submit(journal, file, before, choose(before, 0), true).committed(), "已發佈的門仍選得成");
    }

    /**
     * 收據在選定之後才產生，那時 ledger 至多一筆，所以最壞收據和目前的 ledger 筆數無關（spec 7.6）。未選定時熱列的檢查一定先擋下（64 租約比收據多的部分大得多），
     * 看不出收據用哪一列算，所以直接比對算出來的用量。
     */
    @Test void receiptCheckUsesProxyRow() throws Exception {
        var three = entries(active()); long general = size(receipt(largestClose(collapsing(NEW)))), home = reserve(M7BudgetSpikeTest.home(1)).receipt();
        assertTrue(general > home);
        var many = new ArrayList<>(List.of(three.get(SOURCE), three.get(NEW))); many.addAll(entries(filled(512)));
        List<List<NbtCompound>> ledgers = List.of(three, many, List.of(three.get(NEW)), List.of());
        for (var ledger : ledgers) for (var row : List.of(ledger(active(), ledger), wide(ledger(active(), ledger))))
            assertEquals(general, reserve(row).receipt(), () -> "未選定，ledger " + ledger.size() + " 筆");
        for (var row : List.of(choose(active(), NEW), collapsing(NEW), open(collapsing(NEW)), cross(open(collapsing(NEW)), 3), largestClose(collapsing(NEW))))
            assertEquals(general, reserve(row).receipt(), () -> row.getString("State"));
        assertEquals(size(receipt(largestClose(collapsing(EXISTING)))), reserve(ledger(active(), without(three, NEW))).receipt(), "最大的一筆是 EXISTING");
        assertEquals(home, reserve(ledger(active(), List.of(three.get(SOURCE)))).receipt(), "只有 SOURCE：還能選 HOME");
        assertEquals(0, reserve(choose(active(), SOURCE)).receipt(), "選了 SOURCE 就沒有收據");
        // 合法的 NEW 每一種形狀都不大於空 ledger 用的那一筆；混在一起時取最大的。
        var shapes = newShapes(); long worst = 0;
        for (var shape : shapes) worst = Math.max(worst, reserve(ledger(active(), List.of(shape))).receipt());
        assertEquals(worst, reserve(ledger(active(), List.of())).receipt()); assertEquals(worst, reserve(ledger(active(), shapes)).receipt());
    }

    /** 一般門列與 HOME 列：預留檢查放行的最大一列，它最壞的收據恰好 16 MiB，發佈與讀回都經有界 tracker；再多一個位元組，檢查就拒絕，收據也確實讀不回。 */
    @Test void bothRowKindsReceiptsDecodeWithBoundedTracker() throws Exception {
        var home = HomeJournalCodec.encode(M7CloseMatrixTest.ready(0, "", -1));
        for (var kind : List.of(List.of(open(collapsing(EXISTING)), largestClose(collapsing(EXISTING))), List.of(home, close(cross(home, 25), "PARTICIPANT_CLOSED", participant("PASSAGE"))))) {
            var ready = kind.getFirst(); var closed = kind.getLast(); var label = "RecordVersion " + ready.getInt("RecordVersion");
            int room = (int) (LIMIT - size(receipt(padded(closed, 0))));
            assertDoesNotThrow(() -> HomeJournalBudget.requireReserved(M7BudgetSpikeTest.wrap(List.of(padded(ready, room)))), label);
            var over = assertThrows(CapacityExceeded.class, () -> HomeJournalBudget.requireReserved(M7BudgetSpikeTest.wrap(List.of(padded(ready, room + 1)))), label);
            assertTrue(over.getMessage().contains("單 SID 最壞收據"), over::getMessage);
            var store = new HomeReceiptStore(Files.createDirectory(directory.resolve(label))); var frozen = row(padded(closed, room));
            assertEquals(LIMIT, size(HomeReceiptStore.wrapper(frozen)), label);
            store.publishOrVerify(frozen);
            assertTrue(frozen.equals(store.lookup(frozen.sessionUuid()).orElseThrow()), label);
            var unreadable = new HomeReceiptStore(Files.createDirectory(directory.resolve(label + " over")));
            assertThrows(IOException.class, () -> unreadable.publishOrVerify(row(padded(closed, room + 1))), label);
        }
    }

    // ---- 一趟 M8 旅程 ----

    private void corridorJourney(NbtCompound corridor) throws Exception {
        var union = wide(corridor); step("換頁的租約聯集", corridor, union, false); step("退休舊租約", union, corridor, false);
        for (var held : List.of(corridor, union)) {
            step("取消", held, state(held, "RETURNING"), true); step("選 HOME", held, homeSelected(held), true);
            for (int choice = 0; choice < ledger(held).size(); choice++) generalJourney(held, choice);
        }
    }
    private void generalJourney(NbtCompound held, int choice) throws Exception {
        var measured = choose(held, choice); var committed = commit(measured); var dormant = settle(measured); var collapsing = settle(committed); int people = people(held);
        step("選一般門", held, measured, true);
        step("提交", measured, committed, true); fits("COLLAPSING 返還與清租約", committed, collapsing);
        fits("MEASURED 返還與清租約", measured, dormant); step("DORMANT 提交", dormant, collapsing, true);
        boolean source = ledger(measured).getCompound(0).getCompound("Candidate").getString("Kind").equals("SOURCE");
        for (var reason : source ? ENTRY_SEALS : SEALS) {
            if (reason.equals(RECOVERY)) continue;
            var sealed = seal(collapsing, reason); step("封存 " + reason, collapsing, sealed, false);
            if (RETRYABLE.contains(reason)) step("重試 " + reason, sealed, collapsing, true);
            assertEquals(PERMANENT.contains(reason), growth(sealed) == 0, "只有永久封存不再預留：" + reason);
        }
        if (source) return;
        step("準備中關門", collapsing, close(collapsing, "PARTICIPANT_CLOSED", participant("PREPARE")), false);
        var ready = open(collapsing); var some = cross(ready, 1); var all = cross(ready, people);
        step("開通道", collapsing, ready, true); step("第一位跨越", ready, some, false); fits("其餘的人跨越", some, all);
        var restart = observed("RESTART_CLOSED", 1230); restart.putUuid("StartupInstanceUuid", new UUID(7, 900));
        for (var passage : List.of(ready, all)) {
            for (var signal : List.of("LOW", "INVALID")) {
                var stopped = observed("ENTRY_STOPPED", 1230); stopped.putString("Signal", signal); step("當站停止 " + signal, passage, close(passage, "ENTRY_STOPPED", stopped), false);
            }
            step("到期", passage, close(passage, "EXPIRED", observed("EXPIRED", 1230)), false);
            step("通道中關門", passage, close(passage, "PARTICIPANT_CLOSED", participant("PASSAGE")), false);
            step("開服收尾", passage, close(passage, "RESTART_CLOSED", restart), false);
            for (var reason : ENTRY_SEALS) step("READY 封存 " + reason, passage, seal(passage, reason), false);
            var unreadable = seal(passage, "AUTHORITY_UNREADABLE"); step("封存之後開服收尾", unreadable, close(unreadable, "RESTART_CLOSED", restart), false);
        }
        step("全員跨越", all, close(all, "ALL_CROSSED", kind("ALL_CROSSED")), false);
        var most = cross(ready, people - 1); var stuck = seal(most, RECOVERY); var last = new NbtList();
        last.add(most.getList("Participants", 10).getCompound(people - 1).get("PlayerUuid").copy()); stuck.getCompound("Home").put("RecoveryRequired", last);
        step("最後一位傳送待恢復", most, stuck, false); assertEquals(0, growth(stuck));
    }
    private void step(String label, NbtCompound from, NbtCompound to, boolean restore) throws Exception {
        assertTrue(HomeSessionRecord.edge(row(from), row(to), restore), () -> "前提：合法的單步邊：" + label);
        fits(label, from, to);
    }
    private void fits(String label, NbtCompound from, NbtCompound to) throws Exception {
        var before = claim(from); var after = claim(to);
        assertTrue(after.hot() <= before.hot() && after.receipt() <= before.receipt(),
                () -> label + "（" + from.getString("State") + "→" + to.getString("State") + "）需要 " + after + "，上一列只保留了 " + before);
    }
    private Claim claim(NbtCompound row) throws Exception {
        var known = claims.get(row); if (known != null) return known;
        var reserve = reserve(row); var value = new Claim(size(row) + reserve.growth(), reserve.receipt()); claims.put(row, value); return value;
    }

    /** {@code rows} 的第一列恰好頂到先碰到的那道檢查（再多一個位元組就寫不進），其餘各列依序經正式提交。 */
    private void commitsAtLimit(String label, NbtCompound... rows) throws Exception {
        var first = padded(rows[0], 0); var file = save(label);
        int room = (int) Math.min(room(first, growth(first)), LIMIT - reserve(first).receipt());
        assertThrows(CapacityExceeded.class, () -> SessionJournalStore.write(file, M7BudgetSpikeTest.wrap(List.of(padded(rows[0], room + 1)))), label);
        SessionJournalStore.write(file, M7BudgetSpikeTest.wrap(List.of(padded(rows[0], room))));
        var journal = load(file);
        for (int i = 1; i < rows.length; i++) {
            boolean restore = !rows[i].getString("State").equals(rows[i - 1].getString("State")) && !rows[i].getString("State").equals("SEALED");
            var result = submit(journal, file, padded(rows[i - 1], room), padded(rows[i], room), restore);
            assertTrue(result.committed(), label + " 第 " + i + " 步：" + result);
        }
        assertTrue(Map.of(M7BudgetSpikeTest.SID, row(padded(rows[rows.length - 1], room))).equals(load(file).allFlushedSessions()), label);
    }

    // ---- 手寫的列與量測 ----

    /** 租約換成 64 格的新舊聯集。 */
    private static NbtCompound wide(NbtCompound row) { var next = row.copy(); next.put("SpaceLeases", M7BudgetSpikeTest.home(64).getList("SpaceLeases", 10)); return next; }
    private static int people(NbtCompound row) { return row.getList("Participants", 10).size(); }
    /** 只留第一位參與者；他也是手寫列的選門者與關門者。 */
    private static NbtCompound alone(NbtCompound row) {
        var next = row.copy(); var people = next.getList("Participants", 10); while (people.size() > 1) people.remove(people.size() - 1); return next;
    }
    /** {@code held} 選了 HOME 之後的 M7 列。 */
    private static NbtCompound homeSelected(NbtCompound held) {
        var next = M7HomeJournalTest.measured(held.getList("SpaceLeases", 10).size()); next.put("Participants", held.getList("Participants", 10).copy()); return next;
    }
    private static NbtCompound homeCollapsing(int slots) {
        var next = state(M7HomeJournalTest.measured(slots), "COLLAPSING"); next.getCompound("Home").putLong("CommittedAtGameTime", 21); return next;
    }
    /** 最大的結案：全員跨越之後，參與者關門。{@code collapsing} 是租約已清的一般門列。 */
    private static NbtCompound largestClose(NbtCompound collapsing) { return close(cross(open(collapsing), people(collapsing)), "PARTICIPANT_CLOSED", participant("PASSAGE")); }
    /** M7 spec §5.3 的單 SID 收據；{@code closed} 是已結案的列。 */
    private static NbtCompound receipt(NbtCompound closed) {
        var session = closed.copy(); session.getCompound("Home").put("CloseIntent", kind("NONE"));
        var data = new NbtCompound(); data.putInt("SchemaVersion", 1); data.putUuid("SessionUuid", closed.getUuid("SessionUuid"));
        data.put("CloseIntent", at(closed, "Home/CloseIntent").copy()); data.put("Session", session);
        var wrapper = new NbtCompound(); wrapper.putInt("DataVersion", 3953); wrapper.put("data", data); return wrapper;
    }
    /** policy 3 合法的六種 NEW：random、same-seed、toggle，來源各為 normal 與 amplified。material 的首 byte 決定 profile。 */
    private static List<NbtCompound> newShapes() {
        var result = new ArrayList<NbtCompound>();
        var profiles = List.of("quantumchamber:same_seed_fresh_v1", "quantumchamber:random_vanilla_v1", "quantumchamber:same_seed_toggle_amplified_v1");
        for (int profile = 0; profile < 3; profile++) for (var preset : List.of("normal", "amplified")) {
            var entry = entry(result.size(), "NEGATIVE_LATERAL", "NEW", 40 + result.size()); var intent = at(entry, "Candidate/Intent");
            byte[] material = new byte[32]; material[0] = (byte) profile; intent.putByteArray("GenerationSeedMaterial", material); intent.putString("ProfileId", profiles.get(profile));
            intent.put("SourceSettingsSnapshot", CandidateJournalCodecTest.snapshot(preset));
            intent.put("TargetSettingsSnapshot", CandidateJournalCodecTest.snapshot(profile == 0 ? preset : profile == 1 || preset.equals("amplified") ? "normal" : "amplified"));
            result.add(entry);
        }
        return result;
    }
    /** 第一位參與者的來源快照多帶 {@code bytes} 個位元組；整趟旅程都不變，用量恰好多這麼多。 */
    private static NbtCompound padded(NbtCompound row, int bytes) {
        var next = row.copy(); next.getList("Participants", 10).getCompound(0).getCompound("QuantumState").putByteArray("Padding", new byte[bytes]); return next;
    }
    private static long room(NbtCompound row, long reserve) throws Exception { return LIMIT - size(M7BudgetSpikeTest.wrap(List.of(row))) - reserve; }
    private static long size(NbtCompound nbt) throws Exception { return M7BudgetSpikeTest.measure(nbt); }
    private static HomeSessionRecord row(NbtCompound nbt) { return HomeJournalCodec.decode(nbt); }
    private static Reserve reserve(NbtCompound row) { return HomeJournalBudget.reserve(row(row), row); }
    private static long growth(NbtCompound row) { return reserve(row).growth(); }
    private Path save(String label) throws Exception { return Files.createDirectory(directory.resolve(label)).resolve("data/session.dat"); }
    private static SessionRecoveryState load(Path file) {
        var journal = SessionRecoveryState.load(file); journal.requireHealthy(); journal.markCollapseAuthoritiesInitialized(); return journal;
    }
    private static CommitResult submit(SessionRecoveryState journal, Path file, NbtCompound from, NbtCompound to, boolean restore) {
        return journal.commitHome(() -> journal.checkedSave(file.toFile(), null), row(from), row(to), restore);
    }
}
