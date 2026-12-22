package dev.quantumchamber.persistence;

import static dev.quantumchamber.persistence.M7ExploreRecordTest.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.persistence.SessionRecoveryState.CommitResult;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * M8 T4（spec 7.4 情況二；V22）：一般門的兩個新寫入（選一般門、候選追加）寫出結果不明時，沿用 M5、M7 既有的 pending 保護，所以這裡是守門測試。journal 有三列，各在
 * 自己的艙：未選定的 M8 列、還在返還的 M7 列、通道已開的 M7 列。
 * <p>「結果不明」以正式檔位置是既存目錄重現：atomic move 真的失敗，而且 {@code possiblyMoved=true}（同 {@link M7NativeSaveFailureTest}）。磁碟上是舊權威還是這次的嘗試，
 * 由測試事後放回；「這次的嘗試」是同一份起始 journal 另外提交成功寫出的 bytes。
 */
class M7ExploreWriteOutcomeTest {
    private static final String PRECONDITION = "HOME CAS 或提交邊不符";
    /** 一筆提交。{@code from} 是起始 journal 的其中一列。 */
    private record Attempt(String label, NbtCompound from, NbtCompound to, boolean restore) {}

    @TempDir Path directory;
    @BeforeAll static void version() { net.minecraft.SharedConstants.createGameVersion(); }

    @Test void pendingRejectsExploreAndHomeCommits() throws Exception {
        var attempts = List.of(selectGeneral(), append(), new Attempt("選 HOME", corridor(), M7HomeJournalTest.measured(1), true), returned(), crossed());
        var arrivals = List.of(elsewhere(state(M7BudgetSpikeTest.home(1), "ARMING"), 3), elsewhere(state(ledger(active(), List.of()), "ARMING"), 3));
        // 對照：沒有 pending 時，同樣的提交與入場都會成功。
        for (var attempt : attempts) { var file = save(); assertTrue(submit(load(file), file, attempt).committed(), attempt.label()); }
        for (var arriving : arrivals) { var file = save(); assertEquals(CommitResult.Status.COMMITTED, admit(load(file), file, arriving).status()); }

        for (var first : List.of(selectGeneral(), append())) {
            var file = save(); var journal = load(file); byte[] old = unknown(journal, file, first); Files.write(file, old);
            var rows = journal.allSessions(); var pending = journal.pendingSessions();
            for (var attempt : attempts) {
                var result = submit(journal, file, attempt); var label = first.label() + " 之後 " + attempt.label();
                assertEquals(CommitResult.Status.REJECTED, result.status(), label);
                // 另一道檢查（requireRoom）也會拒絕；要在提交的前置就擋下，還沒動到候選狀態。
                assertEquals(PRECONDITION, result.failure().orElseThrow().getMessage(), label);
            }
            for (var arriving : arrivals) assertEquals(CommitResult.Status.REJECTED, admit(journal, file, arriving).status(), first.label() + " 之後出發");
            assertEquals(rows, journal.allSessions()); assertEquals(rows, journal.allFlushedSessions()); assertEquals(pending, journal.pendingSessions());
            assertArrayEquals(old, Files.readAllBytes(file), "被拒的提交都沒有寫出");
        }
    }

    @Test void oldAuthorityOnDiskClearsPending() throws Exception {
        for (var first : List.of(selectGeneral(), append())) {
            var file = save(); var journal = load(file); Files.write(file, unknown(journal, file, first));
            var rows = journal.allSessions();
            journal.save(file.toFile(), null); // pending 期間提交都被拒，所以實際觸發核對的是原生存檔
            assertTrue(journal.pendingSessions().isEmpty() && !journal.isDirty(), first.label());
            assertFalse(journal.restartRequired(), first.label()+"：核對得出上一份權威，照常再寫");
            assertEquals(rows, journal.allFlushedSessions()); assertEquals(rows, load(file).allFlushedSessions(), "寫出的仍是舊權威");
            for (var attempt : List.of(first, returned(), crossed())) {
                assertTrue(submit(journal, file, attempt).committed(), first.label() + " 之後 " + attempt.label());
                assertEquals(HomeJournalCodec.decode(attempt.to()), load(file).allFlushedSessions().get(attempt.to().getUuid("SessionUuid")));
            }
        }
    }

    @Test void exactAttemptOnDiskRequiresRestart() throws Exception {
        for (var first : List.of(selectGeneral(), append())) {
            var file = save(); var journal = load(file); byte[] old = unknown(journal, file, first), attempted = written(first);
            Files.write(file, attempted);
            assertFalse(journal.restartRequired(), first.label()+"：還沒核對磁碟，不能先說要重開");
            assertEquals("JOURNAL_PENDING_EXACT_ATTEMPT_RESTART_REQUIRED", refusedSave(journal, file), first.label());
            assertTrue(journal.restartRequired(), first.label()+"：本 instance 不再寫出");
            assertArrayEquals(attempted, Files.readAllBytes(file), "這次的嘗試不得被覆寫");
            // 之後連舊權威也不再核對：本 instance 停寫，checked 與原生存檔都一樣。
            Files.write(file, old);
            assertEquals("JOURNAL_PENDING_RESTART_REQUIRED", refusedSave(journal, file), first.label());
            journal.save(file.toFile(), null);
            assertTrue(journal.isDirty() && !journal.pendingSessions().isEmpty()); assertArrayEquals(old, Files.readAllBytes(file));
            for (var attempt : List.of(first, returned())) assertEquals(CommitResult.Status.REJECTED, submit(journal, file, attempt).status(), attempt.label());
        }
    }

    /** 重開之後採用磁碟上的列，也就是那次回報失敗的選擇或那一批候選。 */
    @Test void strictReloadReturnsAttemptedRow() throws Exception {
        for (var first : List.of(selectGeneral(), append())) {
            var file = save(); var journal = load(file); unknown(journal, file, first); Files.write(file, written(first));
            assertEquals("JOURNAL_PENDING_EXACT_ATTEMPT_RESTART_REQUIRED", refusedSave(journal, file), first.label());
            var sid = M7BudgetSpikeTest.SID; assertEquals(HomeJournalCodec.decode(first.from()), journal.allSessions().get(sid), "停寫的 instance 仍是舊的列");
            var restarted = load(file);
            assertEquals(HomeJournalCodec.decode(first.to()), restarted.allFlushedSessions().get(sid), first.label());
            assertTrue(submit(restarted, file, returned()).committed(), "重開之後照常寫出");
        }
    }

    // ---- 起始 journal 與提交 ----

    /** 未選定的 M8 列，已發佈 SOURCE 與 EXISTING。 */
    private static NbtCompound corridor() { return ledger(active(), without(entries(active()), NEW)); }
    private static NbtCompound returning() { return elsewhere(M7HomeJournalTest.measured(1), 1); }
    private static NbtCompound ready() { return elsewhere(HomeJournalCodec.encode(M7CloseMatrixTest.ready(0, "", -1)), 2); }
    private static Attempt selectGeneral() { return new Attempt("選一般門", corridor(), choose(corridor(), 1), true); }
    private static Attempt append() { return new Attempt("追加候選", corridor(), active(), true); }
    private static Attempt returned() {
        var next = returning(); next.getList("Participants", 10).getCompound(0).putBoolean("Returned", true); return new Attempt("M7 列返還", returning(), next, false);
    }
    private static Attempt crossed() { return new Attempt("M7 列跨越", ready(), cross(ready(), 1), false); }

    /** M7 或 M8 的手寫列搬到第 {@code place} 座艙：另一趟旅程、另一組玩家與租約。 */
    private static NbtCompound elsewhere(NbtCompound row, int place) {
        var next = row.copy(); var sid = new UUID(8, place); var chamber = new UUID(9, place); next.putUuid("SessionUuid", sid); next.putUuid("ChamberUuid", chamber);
        for (var end : List.of("RootAnchor", "EntryEndpoint")) {
            next.getCompound(end).putUuid("ChamberUuid", chamber); next.getCompound(end).putIntArray("ControllerPos", new int[] {1000 * place + 7, 70, 9});
        }
        var people = next.getList("Participants", 10); for (int i = 0; i < people.size(); i++) people.getCompound(i).putUuid("PlayerUuid", new UUID(80 + place, i));
        if (!next.getList("SpaceLeases", 10).isEmpty()) {
            var lease = new NbtList(); lease.add(M7BudgetSpikeTest.home(4).getList("SpaceLeases", 10).getCompound(place)); next.put("SpaceLeases", lease);
        }
        var selection = at(next, "Home/Selection");
        if (selection.getString("Kind").equals("HOME")) { selection.getCompound("DoorKey").putUuid("SessionUuid", sid); selection.putUuid("SelectedBy", new UUID(80 + place, 0)); }
        return next;
    }
    /** 在新的存檔目錄寫出起始 journal。 */
    private Path save() throws Exception {
        var file = Files.createTempDirectory(directory, "save").resolve("data/session.dat");
        SessionJournalStore.write(file, M7BudgetSpikeTest.wrap(List.of(corridor(), returning(), ready()))); return file;
    }
    private static SessionRecoveryState load(Path file) {
        var journal = SessionRecoveryState.load(file, intents -> { }); journal.requireHealthy(); journal.markCollapseAuthoritiesInitialized(); return journal;
    }
    private static CommitResult submit(SessionRecoveryState journal, Path file, Attempt attempt) {
        return journal.commitHome(() -> journal.checkedSave(file.toFile(), null), HomeJournalCodec.decode(attempt.from()), HomeJournalCodec.decode(attempt.to()), attempt.restore());
    }
    private static CommitResult admit(SessionRecoveryState journal, Path file, NbtCompound arriving) throws Exception {
        return journal.admitHome(new HomeReceiptStore(file.getParent().getParent()), () -> journal.checkedSave(file.toFile(), null), HomeJournalCodec.decode(arriving));
    }
    /** 提交 {@code attempt}，寫出結果不明：回 RESTORED、留下 pending。回傳原本的 bytes；之後磁碟上沒有正式檔，由呼叫端放回。 */
    private static byte[] unknown(SessionRecoveryState journal, Path file, Attempt attempt) throws Exception {
        byte[] old = Files.readAllBytes(file); Files.move(file, file.resolveSibling("aside.dat")); Files.createDirectory(file);
        var result = submit(journal, file, attempt); Files.delete(file);
        assertEquals(CommitResult.Status.RESTORED, result.status(), attempt.label());
        assertTrue(FailureText.dedupeKey(result.failure().orElseThrow()).contains("possiblyMoved=true"), attempt.label());
        var sid = attempt.from().getUuid("SessionUuid");
        assertEquals(HomeJournalCodec.decode(attempt.from()), journal.allSessions().get(sid)); assertEquals(HomeJournalCodec.decode(attempt.to()), journal.pendingSessions().get(sid));
        return old;
    }
    /** 同一份起始 journal 提交 {@code attempt} 成功時寫出的 bytes。 */
    private byte[] written(Attempt attempt) throws Exception {
        var file = save(); assertTrue(submit(load(file), file, attempt).committed()); return Files.readAllBytes(file);
    }
    private static String refusedSave(SessionRecoveryState journal, Path file) {
        return assertThrows(UncheckedIOException.class, () -> journal.checkedSave(file.toFile(), null)).getCause().getMessage();
    }
}
