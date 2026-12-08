package dev.quantumchamber.persistence;

import static dev.quantumchamber.persistence.M7ExploreRecordTest.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.collapse.HomePassage.HomeSourceProof;
import dev.quantumchamber.persistence.SessionRecoveryState.TerminalResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * M8 T12（spec 5.2、D-5；V09）：「留在這裡」的列只經 {@code finishHomeSource} 移除。JUnit 沒有 {@code MinecraftServer}，所以走它收 flush、owner 與 tick 的版本，owner 是 null；
 * 真的 server 與 tick、public 入口，以及 {@code finishHomeReturn} 的拒絕由 {@code M7ExploreSourceGameTests} 驗。
 */
class M7ExploreSourceFinishTest {
    private static final int TICK = 40;
    private static final UUID SID = M7BudgetSpikeTest.SID;

    @TempDir Path directory;
    @BeforeAll static void version() { net.minecraft.SharedConstants.createGameVersion(); }

    /** 一份存檔：journal 裡只有 {@code row}。 */
    private record Save(Path file, SessionRecoveryState journal, HomeSessionRecord row) {
        TerminalResult finish(HomeSessionRecord expected, HomeSourceProof proof) {
            return journal.finishHomeSource(() -> journal.checkedSave(file.toFile(), null), expected, proof, null, TICK);
        }
        /** 被拒：沒有移除，也沒有寫出。 */
        void refused(HomeSessionRecord expected, HomeSourceProof proof, String label) throws Exception {
            byte[] disk = Files.isRegularFile(file) ? Files.readAllBytes(file) : new byte[0]; var rows = journal.allSessions(); var flushed = journal.allFlushedSessions();
            assertEquals(TerminalResult.Status.REJECTED, finish(expected, proof).status(), label);
            assertEquals(rows, journal.allSessions(), label); assertEquals(flushed, journal.allFlushedSessions(), label);
            if (disk.length > 0) assertArrayEquals(disk, Files.readAllBytes(file), label);
        }
        /** 對照：同一列、同一個 tick 的新 proof 移除，磁碟上也沒有這一列，沒有收據。 */
        void removes(String label) throws Exception {
            var result = finish(row, proof(TICK, row));
            assertEquals(TerminalResult.Status.REMOVED, result.status(), label + "：" + result.failure());
            assertEquals(Map.of(), journal.allSessions(), label); assertEquals(Map.of(), SessionRecoveryState.load(file, intents -> { }).allFlushedSessions(), label);
            assertFalse(Files.exists(file.resolveSibling("quantumchamber_home_receipts")), label);
        }
    }

    /** proof 只在同一個 tick、對同一列有效，用過就失效，即使那次寫出沒有成功。 */
    @Test void staleOrWrongTickProofRejected() throws Exception {
        var save = save(collapsing(SOURCE)); var row = save.row();
        save.refused(row, null, "沒有 proof");
        save.refused(row, proof(TICK - 1, row), "前一個 tick 的 proof");
        save.refused(row, proof(TICK + 1, row), "不是這個 tick 的 proof");
        save.refused(row, proof(TICK, decode(later(collapsing(SOURCE)))), "別列的 proof");
        var used = proof(TICK, row);
        var failed = save.journal().finishHomeSource(() -> { throw new IllegalStateException("寫出之前失敗"); }, row, used, null, TICK);
        assertEquals(TerminalResult.Status.RESTORED, failed.status(), "寫出之前失敗就還原：" + failed.failure());
        assertEquals(Map.of(SID, row), save.journal().allSessions()); assertEquals(Map.of(SID, row), save.journal().allFlushedSessions());
        save.refused(row, used, "用過的 proof");
        save.removes("新的 proof");
    }

    /** {@code finishHomeReturn} 與結案共用的移除本體 {@code terminateHome}，以及結案的入口，都不收這種列；封存之後也一樣。 */
    @Test void legacyEntriesRejectSourceRow() throws Exception {
        for (var nbt : List.of(collapsing(SOURCE), seal(collapsing(SOURCE), "AUTHORITY_UNREADABLE"), seal(collapsing(SOURCE), "ENTRY_AUTHORITY_INVALID"))) {
            var save = save(nbt); var row = save.row(); var journal = save.journal(); byte[] disk = Files.readAllBytes(save.file());
            var store = new HomeReceiptStore(save.file().getParent().getParent()); Runnable flush = () -> journal.checkedSave(save.file().toFile(), null);
            var ended = journal.terminateHome(store, flush, row); var closed = journal.finishHomeClose(store, flush, row, null, null);
            assertEquals(TerminalResult.Status.REJECTED, ended.status(), "terminateHome " + row.state()); assertEquals(TerminalResult.Status.REJECTED, closed.status(), "finishHomeClose " + row.state());
            assertEquals(Map.of(SID, row), journal.allSessions()); assertEquals(Map.of(SID, row), journal.allFlushedSessions()); assertArrayEquals(disk, Files.readAllBytes(save.file()));
        }
        save(collapsing(SOURCE)).removes("只有專用入口移除");
    }

    /** 只收已提交「留在這裡」、全員已返還、租約已清、沒有結案的 COLLAPSING，而且 current＝flushed、沒有未確認的寫入、沒有隔離。 */
    @Test void conditionsRequireCloseIntentNoneAndSettled() throws Exception {
        var measured = choose(active(), SOURCE); var leased = commit(measured);
        for (var person : leased.getList("Participants", 10)) ((NbtCompound) person).putBoolean("Returned", true);
        var wrong = Map.of("還沒提交", settle(measured), "還沒返還", commit(measured), "租約還在", leased, "已封存", seal(collapsing(SOURCE), "AUTHORITY_UNREADABLE"),
                "前往去過的宇宙", collapsing(EXISTING), "已結案", close(collapsing(EXISTING), "PARTICIPANT_CLOSED", participant("PREPARE")));
        // 帶 NEW intent 的列要 server-bound 的 validator 才寫得進 journal（SessionJournalStore.write 用拒絕的那個），所以「不是留在這裡」以 EXISTING 驗。
        for (var entry : wrong.entrySet()) { var save = save(entry.getValue()); save.refused(save.row(), proof(TICK, save.row()), entry.getKey()); }
        // 「留在這裡」的列本身就不能結案，所以已結案只能以別種列驗。
        assertThrows(RuntimeException.class, () -> decode(close(collapsing(SOURCE), "PARTICIPANT_CLOSED", participant("PREPARE"))));

        var save = save(collapsing(SOURCE)); var row = save.row(); var stale = decode(later(collapsing(SOURCE)));
        save.refused(stale, proof(TICK, stale), "不是 journal 裡的那一列");
        for (var name : List.of("quarantined", "rollForwardPending")) {
            var marks = marks(save.journal(), name); marks.add(SID);
            save.refused(row, proof(TICK, row), name); marks.remove(SID);
        }
        // 移除的寫出結果不明：journal 留著這次的嘗試，之後的移除都被拒；下一次原生存檔核對出磁碟仍是舊的列，才能再移除。
        byte[] disk = Files.readAllBytes(save.file()); Files.delete(save.file()); Files.createDirectory(save.file());
        assertEquals(TerminalResult.Status.RESTORED, save.finish(row, proof(TICK, row)).status()); Files.delete(save.file()); Files.write(save.file(), disk);
        save.refused(row, proof(TICK, row), "上一次移除的結果還沒核對");
        save.journal().save(save.file().toFile(), null);
        save.removes("核對之後");
    }

    private static HomeSessionRecord decode(NbtCompound nbt) { return HomeJournalCodec.decode(nbt); }
    /** 同一趟、提交時間晚一個 tick 的列。 */
    private static NbtCompound later(NbtCompound row) {
        var next = row.copy(); var home = next.getCompound("Home"); home.putLong("CommittedAtGameTime", home.getLong("CommittedAtGameTime") + 1); return next;
    }
    private Save save(NbtCompound nbt) throws Exception {
        var file = Files.createTempDirectory(directory, "save").resolve("data/session.dat");
        SessionJournalStore.write(file, M7BudgetSpikeTest.wrap(List.of(nbt)));
        var journal = SessionRecoveryState.load(file, intents -> { }); journal.requireHealthy(); journal.markCollapseAuthoritiesInitialized();
        return new Save(file, journal, decode(nbt));
    }
    /** proof 只由當站 owner 建立，這裡以反射建。 */
    private static HomeSourceProof proof(int tick, HomeSessionRecord row) {
        try {
            var constructor = HomeSourceProof.class.getDeclaredConstructor(MinecraftServer.class, int.class, HomeSessionRecord.class); constructor.setAccessible(true);
            return constructor.newInstance(null, tick, row);
        } catch (ReflectiveOperationException failure) { throw new AssertionError("HomeSourceProof 反射建立失敗", failure); }
    }
    @SuppressWarnings("unchecked") private static Set<UUID> marks(SessionRecoveryState journal, String name) throws Exception {
        var field = SessionRecoveryState.class.getDeclaredField(name); field.setAccessible(true); return (Set<UUID>) field.get(journal);
    }
}
