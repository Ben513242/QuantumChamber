package dev.quantumchamber.persistence;

import static dev.quantumchamber.persistence.M7ExploreRecordTest.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.persistence.HomeSessionRecord.Close;
import dev.quantumchamber.persistence.HomeSessionRecord.CloseReason;
import dev.quantumchamber.persistence.HomeSessionRecord.DoorGoal;
import dev.quantumchamber.persistence.HomeSessionRecord.Expired;
import dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal;
import dev.quantumchamber.persistence.HomeSessionRecord.Seal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** M8 T3（spec 7.1「封存原因讀取點」、5.6、D-23；V19 的「SEALED 一般門列與 M7 列共存」）。 */
class M7ExploreSealAccessorTest {
    private static final String UNREADABLE = "AUTHORITY_UNREADABLE";
    private static final UUID OTHER_SESSION = new UUID(9, 1), OTHER_CHAMBER = new UUID(9, 2);

    @TempDir Path directory;
    @BeforeAll static void version() { net.minecraft.SharedConstants.createGameVersion(); }

    @Test void sealCauseReadsExploreReasonOnGeneralRows() {
        for (var name : SEALS) {
            var record = row(sealed(name));
            assertEquals(Optional.of(ExploreSeal.valueOf(name)), record.sealCause(), name);
            classified(record, name, PERMANENT.contains(name));
        }
        var m7Permanent = List.of("ENTRY_AUTHORITY_INVALID", "AUTHORITY_CORRUPT", RECOVERY);
        for (var seal : Seal.values()) {
            var record = M7CloseMatrixTest.sealed(seal);
            assertEquals(Optional.of(seal), record.sealCause(), "M7 列 " + seal);
            classified(record, seal.name(), m7Permanent.contains(seal.name()));
        }
        for (var record : unsealed()) {
            assertEquals(Optional.empty(), record.sealCause(), () -> "不是 SEALED：" + record.state());
            classified(record, "", false);
        }
    }

    @Test void sealBlocksCloseExceptUnreadable() {
        for (var name : SEALS) assertEquals(!name.equals(UNREADABLE), row(sealed(name)).sealBlocksClose(), name);
        assertFalse(row(seal(open(collapsing(EXISTING)), UNREADABLE)).sealBlocksClose(), "曾 READY 的 AUTHORITY_UNREADABLE 以 RESTART_CLOSED 收尾");
        for (var seal : Seal.values()) assertEquals(seal != Seal.AUTHORITY_UNREADABLE, M7CloseMatrixTest.sealed(seal).sealBlocksClose(), "M7 列 " + seal);
        for (var record : unsealed()) assertFalse(record.sealBlocksClose(), () -> "不是 SEALED：" + record.state());
    }

    /** spec 5.6 的三類：可重試、重啟後每 instance 一次、永久。 */
    @Test void restartOnlySealsMatchSpecTable() {
        for (var name : SEALS) {
            var reason = ExploreSeal.valueOf(name);
            assertEquals(List.of("MATERIALIZE_FAILED", UNREADABLE).contains(name), reason.restartOnly(), name);
            assertEquals(PERMANENT.contains(name), reason.permanent(), name);
        }
    }

    /**
     * 任何一列讓預算計算丟出，整份 journal 就寫不出（D-23）。JUnit 拿不到回程終局 owner 的一次性 mint（建構子是 private），所以 CLOSE 列以正式 writer 落盤，
     * 走的是同一個預算檢查；之後的正式移除也要寫得出。
     */
    @Test void requireReservedWithSealedGeneralRowDoesNotThrow() throws Exception {
        // 哪些封存列還預留成長：M7 列只有 AUTHORITY_UNREADABLE 還能結案。一般門列的方向由預算代理列的測試驗。
        for (var seal : Seal.values()) assertEquals(seal == Seal.AUTHORITY_UNREADABLE, HomeJournalBudget.remaining(M7CloseMatrixTest.sealed(seal)) > 0, "M7 列 " + seal);
        var measured = row(elsewhere(M7HomeJournalTest.measured(1)));
        var returned = SessionRecoveryManager.returnedHome(measured, measured.participants().getFirst().playerUuid());
        var ready = row(elsewhere(HomeJournalCodec.encode(M7CloseMatrixTest.ready(0, "", -1))));
        var crossed = row(elsewhere(HomeJournalCodec.encode(M7CloseMatrixTest.ready(1, "", -1))));
        var closed = crossed.withClose(new Close(CloseReason.EXPIRED, 1230, DoorGoal.OPEN, new Expired(1230)));
        for (var reason : SEALS) {
            var general = sealed(reason); var save = Files.createDirectory(directory.resolve(reason)); var file = save.resolve("data/session.dat");
            assertDoesNotThrow(() -> HomeJournalBudget.requireReserved(M7BudgetSpikeTest.wrap(List.of(general))), reason);
            for (var step : List.of(List.of(measured, returned), List.of(ready, crossed))) {
                var journal = load(file, general, step.getFirst());
                assertTrue(journal.commitHome(() -> journal.save(file.toFile(), null), step.getFirst(), step.getLast(), false).committed(), reason + " " + step.getLast().state());
                assertEquals(Map.of(M7BudgetSpikeTest.SID, row(general), OTHER_SESSION, step.getLast()), SessionRecoveryState.load(file).allFlushedSessions(), reason);
            }
            var journal = load(file, general, closed); var store = new HomeReceiptStore(save); store.publishOrVerify(closed);
            assertTrue(journal.terminateHome(store, () -> journal.save(file.toFile(), null), closed).removed(), reason);
            assertEquals(Map.of(M7BudgetSpikeTest.SID, row(general)), SessionRecoveryState.load(file).allFlushedSessions(), "封存列原樣留下：" + reason);
        }
    }

    private static HomeSessionRecord row(NbtCompound nbt) { return HomeJournalCodec.decode(nbt); }
    /** 已選 EXISTING 一般門的 SEALED；TRANSFER_RECOVERY_REQUIRED 只能由 PASSAGE_READY 進入。 */
    private static NbtCompound sealed(String reason) { return seal(reason.equals(RECOVERY) ? open(collapsing(EXISTING)) : collapsing(EXISTING), reason); }
    private static List<HomeSessionRecord> unsealed() {
        return List.of(row(active()), row(choose(active(), EXISTING)), row(collapsing(EXISTING)), row(open(collapsing(EXISTING))),
                row(M7BudgetSpikeTest.home(1)), row(M7HomeJournalTest.measured(1)), M7CloseMatrixTest.ready(0, "", -1));
    }
    private static void classified(HomeSessionRecord record, String name, boolean permanent) {
        assertEquals(name.equals(UNREADABLE), record.sealIsUnreadable(), name);
        assertEquals(name.equals(RECOVERY), record.sealIsTransferRecovery(), name);
        assertEquals(permanent, record.sealIsPermanent(), name);
    }
    /** 換成另一座艙、另一趟旅程；M7 與 M8 的手寫列都用同一組識別碼。 */
    private static NbtCompound elsewhere(NbtCompound row) {
        var next = row.copy(); next.putUuid("SessionUuid", OTHER_SESSION); next.putUuid("ChamberUuid", OTHER_CHAMBER);
        for (var end : List.of("RootAnchor", "EntryEndpoint")) {
            next.getCompound(end).putUuid("ChamberUuid", OTHER_CHAMBER); next.getCompound(end).putIntArray("ControllerPos", new int[] {1007, 70, 9});
        }
        at(next, "Home/Selection/DoorKey").putUuid("SessionUuid", OTHER_SESSION); return next;
    }
    private static SessionRecoveryState load(Path file, NbtCompound general, HomeSessionRecord other) throws Exception {
        SessionJournalStore.write(file, M7BudgetSpikeTest.wrap(List.of(general, HomeJournalCodec.encode(other))));
        var journal = SessionRecoveryState.load(file); journal.requireHealthy(); return journal;
    }
}
