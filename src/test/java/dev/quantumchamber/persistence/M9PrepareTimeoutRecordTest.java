package dev.quantumchamber.persistence;

import static dev.quantumchamber.persistence.M7ExploreRecordTest.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.persistence.HomeSessionRecord.Close;
import dev.quantumchamber.persistence.HomeSessionRecord.CloseReason;
import dev.quantumchamber.persistence.HomeSessionRecord.DoorGoal;
import dev.quantumchamber.persistence.HomeSessionRecord.PrepareTimedOut;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * M9 T2（spec 7.2、D-4；V02 的資料部分）：一般門列的新結案原因 {@code PREPARE_TIMEOUT}。受測的列除了一列之外都由手寫的 NBT 建立（{@link M7ExploreRecordTest}
 * 的 fixture），不靠 production 的 encoder 產生；那一列是 {@link #rejectsHomeRow} 的 M7 PASSAGE_READY 列，由 {@code M7CloseMatrixTest.ready} 建構再經 encoder 轉成
 * NBT，只當拒絕案的起點。encoder 另外只用在往返與交叉比對的斷言（{@link #closeRoundTripsWithExactKeys}）。拒絕案都核對是哪一條規則拒絕，fixture 自己壞掉時
 * 不會誤算成拒絕。V02 的 {@code HomeClosure} 純決策部分在 T11。
 * <p>拒絕規則的分工：只有「有 Explore」「state＝COLLAPSING」「ClosedAt ≥ ObservedAt ≥ CommittedAt」「證據是 PrepareTimedOut」是新加的檢查；
 * 已選、全員返還、lease 空、RecoveryRequired 空、StopReason 空、timing −1、Crossed 空、DoorGoal＝OPEN、目的地不是 SOURCE 都由既有的檢查擋下，
 * 這裡逐項斷言是哪一條。
 */
class M9PrepareTimeoutRecordTest {
    /** 一般門列的 {@code close} fixture 在 1300 結案；committed 是 21（{@link M7ExploreRecordTest#commit}）。 */
    private static final long CLOSED = 1300, COMMITTED = 21;

    @TempDir Path directory;
    @BeforeAll static void version() { net.minecraft.SharedConstants.createGameVersion(); }

    @Test void closeRoundTripsWithExactKeys() {
        for (int choice : new int[] {NEW, EXISTING}) {
            for (long observed : new long[] {COMMITTED, 1230, CLOSED}) {
                var row = timedOut(collapsing(choice), observed); var label = "候選 " + choice + "，observed " + observed;
                var record = assertDoesNotThrow(() -> HomeJournalCodec.decode(row), label);
                assertEquals(new Close(CloseReason.PREPARE_TIMEOUT, CLOSED, DoorGoal.OPEN, new PrepareTimedOut(observed)), record.home().closeIntent(), label);
                assertEquals(row, HomeJournalCodec.encode(record), label);
                // 版本號都不升（spec 7.2、D-4）。
                assertEquals(List.of(3, 2, 1, 1, 1), List.of(row.getInt("RecordVersion"), row.getInt("TravelCapabilityVersion"),
                        at(row, "Explore").getInt("ExploreRevision"), at(row, "Home").getInt("HomeRevision"), at(row, "Home/CloseIntent").getInt("CloseRevision")), label);
                assertEquals(Set.of("Kind", "CloseRevision", "CloseReason", "ClosedAtGameTime", "DoorGoal", "Evidence"), at(row, "Home/CloseIntent").getKeys(), label);
                assertEquals(Set.of("Kind", "ObservedAtGameTime"), at(row, "Home/CloseIntent/Evidence").getKeys(), label);
                // production 自己建的 CLOSE 與手寫的 NBT 逐欄相同。
                var built = HomeJournalCodec.decode(collapsing(choice)).withClose(new Close(CloseReason.PREPARE_TIMEOUT, CLOSED, DoorGoal.OPEN, new PrepareTimedOut(observed)));
                assertEquals(row, HomeJournalCodec.encode(built), label);
            }
            // 結案是 roll-forward 的單步邊；之後沒有任何邊。
            var before = HomeJournalCodec.decode(collapsing(choice)); var closed = HomeJournalCodec.decode(timedOut(collapsing(choice), 1230));
            assertTrue(HomeSessionRecord.edge(before, closed, false), "COLLAPSING→CLOSE");
            assertFalse(HomeSessionRecord.edge(before, closed, true), "結案不是 restore CAS");
            assertFalse(HomeSessionRecord.edge(closed, before, true), "已結案的列沒有後續邊");
        }
        // 在 journal envelope（schema 6，不升）裡照樣讀得回。
        var row = timedOut(collapsing(NEW), 1230);
        var journal = SessionRecoveryState.fromNbt(M7BudgetSpikeTest.wrap(List.of(row)).getCompound("data"), intents -> { });
        journal.requireHealthy();
        assertEquals(HomeJournalCodec.decode(row), journal.allSessions().get(M7BudgetSpikeTest.SID));
    }

    @Test void receiptRoundTripsWithExactKeys() throws Exception {
        var row = timedOut(collapsing(EXISTING), 1230); var frozen = HomeJournalCodec.decode(row);
        var wrapper = HomeReceiptStore.wrapper(frozen);
        assertEquals(Set.of("DataVersion", "data"), wrapper.getKeys());
        assertEquals(receiptData(row), wrapper.getCompound("data"), "收據的 data 與手寫的相同（SchemaVersion 1、exact keys 照舊）");
        var store = new HomeReceiptStore(Files.createDirectory(directory.resolve("save")));
        store.publishOrVerify(frozen);
        assertEquals(Optional.of(frozen), store.lookup(frozen.sessionUuid()));
        assertEquals(wrapper, SessionJournalStore.readReceipt(HomeReceiptStore.receiptPath(directory.resolve("save").toRealPath(), frozen.sessionUuid())));
        assertDoesNotThrow(() -> store.requireExact(frozen));
        store.publishOrVerify(frozen); // 同一份快照重送只驗、不改。
        assertEquals(Optional.of(frozen), store.lookup(frozen.sessionUuid()));
    }

    /**
     * 1.3.3 S19（使用者 2026-12-22 第三次裁示第 1 題）：回家旅程的等待到期也以 `PREPARE_TIMEOUT` 結案，所以 M7 列（HOME 列）在 COLLAPSING 接受它；PASSAGE_READY 與 SEALED 照舊拒絕。
     * 原本這一案斷言 M7 列一律拒絕。帶這種結案的列降回 1.3.2 會讀不進去（1.3.2 的這條規則仍要求有 Explore），這是已告知使用者的限制。
     */
    @Test void homeRowAcceptsOnlyWhileCollapsing() {
        // M7 列（RecordVersion 2）的 COLLAPSING 一定是選了 HOME 的列。
        var home = M7HomeJournalTest.measured(1); home = settle(state(home, "COLLAPSING")); home.getCompound("Home").putLong("CommittedAtGameTime", COMMITTED);
        assertEquals(2, home.getInt("RecordVersion"));
        var row = home; assertDoesNotThrow(() -> HomeJournalCodec.decode(row), "前提：合法的 M7 COLLAPSING 列");
        var participant = participant("PREPARE");
        assertDoesNotThrow(() -> HomeJournalCodec.decode(close(row, "PARTICIPANT_CLOSED", participant)), "前提：同一列可以參與者關門結案");
        var closed = assertDoesNotThrow(() -> HomeJournalCodec.decode(timedOut(row, 1230)), "HOME 列在 COLLAPSING（全員返還、lease 空）接受等待到期的結案");
        assertEquals(timedOut(row, 1230), HomeJournalCodec.encode(closed), "編碼來回不變，沒有新欄位");
        assertTrue(HomeSessionRecord.edge(HomeJournalCodec.decode(row), closed, false), "COLLAPSING→CLOSE 是 roll-forward 的單步邊");
        // 重啟接手：停在已凍結結案的 HOME 列在 journal envelope 裡讀得回（schema 不升），收據也能發佈與讀回，之後才收得了尾。
        var journal = SessionRecoveryState.fromNbt(M7BudgetSpikeTest.wrap(List.of(timedOut(row, 1230))).getCompound("data"), intents -> { });
        assertDoesNotThrow(journal::requireHealthy);
        assertEquals(closed, journal.allSessions().get(closed.sessionUuid()));
        var store = assertDoesNotThrow(() -> new HomeReceiptStore(Files.createDirectory(directory.resolve("home-save"))));
        assertDoesNotThrow(() -> store.publishOrVerify(closed));
        assertEquals(Optional.of(closed), assertDoesNotThrow(() -> store.lookup(closed.sessionUuid())));
        var ready = HomeJournalCodec.encode(M7CloseMatrixTest.ready(0, "", -1));
        rejected("結案原因與證據", timedOut(ready, 1230));
        var live = HomeJournalCodec.decode(row); var h = live.home();
        var sealed = HomeJournalCodec.encode(live.withHome(dev.quantumchamber.superposition.SessionState.SEALED, new HomeSessionRecord.Home(h.selection(), h.committedAtGameTime(),
                h.passageOpenedAtGameTime(), h.passageExpiresAtGameTime(), h.crossed(), h.recoveryRequired(), h.stopReason(), h.stoppedAtGameTime(), h.closeIntent(),
                Optional.of(HomeSessionRecord.Seal.AUTHORITY_UNREADABLE))));
        rejected("結案原因與證據", timedOut(sealed, 1230));
        rejected("結案來源", timedOut(M7HomeJournalTest.measured(1), 1230));
    }

    @Test void rejectsSourceRow() {
        var source = collapsing(SOURCE);
        assertDoesNotThrow(() -> HomeJournalCodec.decode(source), "前提：合法的 SOURCE 列");
        rejected("SOURCE 列不開通道、不結案", timedOut(source, 1230));
    }

    @Test void rejectsPassageReady() {
        var ready = open(collapsing(NEW));
        assertDoesNotThrow(() -> HomeJournalCodec.decode(close(ready, "EXPIRED", observed("EXPIRED", 1230))), "前提：同一列可以到期結案");
        rejected("結案原因與證據", timedOut(ready, 1230));
        rejected("結案原因與證據", timedOut(cross(ready, 25), 1230));
    }

    @Test void rejectsSealed() {
        // AUTHORITY_UNREADABLE 是唯一能讓 SEALED 列結案的封存，所以只有它走得到新檢查。
        var restart = observed("RESTART_CLOSED", 1230); restart.putUuid("StartupInstanceUuid", new UUID(7, 900));
        var unreadable = seal(open(collapsing(NEW)), "AUTHORITY_UNREADABLE");
        assertDoesNotThrow(() -> HomeJournalCodec.decode(close(unreadable, "RESTART_CLOSED", restart)), "前提：同一列可以開服收尾");
        rejected("結案原因與證據", timedOut(unreadable, 1230));
        var preparing = seal(collapsing(NEW), "AUTHORITY_UNREADABLE");
        assertDoesNotThrow(() -> HomeJournalCodec.decode(preparing), "前提：準備中封存的列");
        rejected("結案原因與證據", timedOut(preparing, 1230));
        // 其他封存在通用的「結案來源」就被拒。
        rejected("結案來源", timedOut(seal(collapsing(NEW), "PROJECTION_FAILED"), 1230));
    }

    @Test void rejectsMeasuredDormant() {
        var dormant = settle(choose(active(), NEW));
        assertDoesNotThrow(() -> HomeJournalCodec.decode(dormant), "前提：合法的 MEASURED DORMANT 列");
        rejected("結案原因與證據", timedOut(dormant, 1230));
    }

    @Test void rejectsCloseIfClearDoorGoal() {
        var row = timedOut(collapsing(NEW), 1230); at(row, "Home/CloseIntent").putString("DoorGoal", "CLOSE_IF_CLEAR_ELSE_OPEN");
        rejected("結案門目標", row);
    }

    @Test void rejectsObservedBeforeCommit() {
        assertDoesNotThrow(() -> HomeJournalCodec.decode(timedOut(collapsing(NEW), COMMITTED)), "前提：observed 等於 committed 可以");
        rejected("結案原因與證據", timedOut(collapsing(NEW), COMMITTED - 1));
    }

    @Test void rejectsClosedBeforeObserved() {
        assertDoesNotThrow(() -> HomeJournalCodec.decode(timedOut(collapsing(NEW), CLOSED)), "前提：observed 等於 closed 可以");
        rejected("結案原因與證據", timedOut(collapsing(NEW), CLOSED + 1));
    }

    @Test void rejectsEvidenceWithExtraOrMissingKeys() {
        var extra = timedOut(collapsing(NEW), 1230); at(extra, "Home/CloseIntent/Evidence").putUuid("Actor", player(0));
        rejected("欄位缺失或含未知欄位", extra);
        var missing = timedOut(collapsing(NEW), 1230); at(missing, "Home/CloseIntent/Evidence").remove("ObservedAtGameTime");
        rejected("欄位缺失或含未知欄位", missing);
        var wrongType = timedOut(collapsing(NEW), 1230); at(wrongType, "Home/CloseIntent/Evidence").putInt("ObservedAtGameTime", 1230);
        rejected("ObservedAtGameTime 缺失或 NBT 型別錯誤", wrongType);
    }

    @Test void rejectsEvidenceKindMismatch() {
        var collapsing = collapsing(NEW); var ready = open(collapsing(NEW));
        rejected("結案原因與證據", close(collapsing, "PREPARE_TIMEOUT", observed("EXPIRED", 1230)));
        rejected("結案原因與證據", close(collapsing, "PREPARE_TIMEOUT", participant("PREPARE")));
        var stop = observed("ROOT_STOP", 1230); stop.putString("Reason", "ROOT_DISABLED");
        rejected("結案停止原因", close(collapsing, "PREPARE_TIMEOUT", stop));
        rejected("結案原因與證據", close(ready, "EXPIRED", observed("PREPARE_TIMEOUT", 1230)));
        rejected("結案原因與證據", close(collapsing, "PARTICIPANT_CLOSED", observed("PREPARE_TIMEOUT", 1230)));
        rejected("未知結案證據", close(collapsing, "PREPARE_TIMEOUT", observed("PREPARE_TIMED_OUT", 1230)));
    }

    @Test void rejectsWhenNotAllReturnedOrLeaseHeldOrCrossed() {
        var unreturned = commit(choose(active(), NEW));
        assertDoesNotThrow(() -> HomeJournalCodec.decode(unreturned), "前提：還沒返還、持租約的 COLLAPSING");
        rejected("結案來源", timedOut(unreturned, 1230));
        var leased = collapsing(NEW); leased.put("SpaceLeases", active().getList("SpaceLeases", 10).copy());
        assertDoesNotThrow(() -> HomeJournalCodec.decode(leased), "前提：全員返還、還持租約的 COLLAPSING");
        rejected("結案來源", timedOut(leased, 1230));
        // 沒開通道就不能有跨越者（建構子的既有規則，不經結案驗證）。
        var crossed = timedOut(collapsing(NEW), 1230); crossed.getCompound("Home").put("Crossed", players(crossed, 1));
        rejected("跨越者", crossed);
    }

    /** spec 7.2 其餘的條件由建構子既有的檢查擋下（controller 的 D3）：每一條都斷言是哪一條規則。 */
    @Test void existingCloseGuardsRejectTimeout() {
        var recovery = timedOut(collapsing(NEW), 1230); recovery.getCompound("Home").put("RecoveryRequired", players(recovery, 1));
        rejected("移動恢復", recovery);
        var stopped = timedOut(collapsing(NEW), 1230); stopped.getCompound("Home").putString("StopReason", "ROOT_DISABLED");
        stopped.getCompound("Home").putLong("StoppedAtGameTime", 25);
        rejected("一般門列不接受原艙停止", stopped);
        var timed = timedOut(collapsing(NEW), 1230); timed.getCompound("Home").putLong("PassageOpenedAtGameTime", 30);
        timed.getCompound("Home").putLong("PassageExpiresAtGameTime", 1230);
        rejected("通道時間", timed);
        var unselected = timedOut(collapsing(NEW), 1230); at(unselected, "Explore").put("CandidateSelection", kind("SELECTABLE"));
        rejected("選擇與狀態", unselected);
    }

    // ---- fixture 與斷言 ----

    /** {@code row} 在 1300 以 PREPARE_TIMEOUT 結案，觀察時間 {@code observed}；門目標 OPEN。 */
    static NbtCompound timedOut(NbtCompound row, long observed) { return close(row, "PREPARE_TIMEOUT", observed("PREPARE_TIMEOUT", observed)); }
    /** M7 spec §5.3 的單 SID 收據 data：SchemaVersion 1、SessionUuid、CloseIntent、CloseIntent 換成 NONE 的 Session。 */
    private static NbtCompound receiptData(NbtCompound closed) {
        var session = closed.copy(); session.getCompound("Home").put("CloseIntent", kind("NONE"));
        var data = new NbtCompound(); data.putInt("SchemaVersion", 1); data.putUuid("SessionUuid", closed.getUuid("SessionUuid"));
        data.put("CloseIntent", at(closed, "Home/CloseIntent").copy()); data.put("Session", session); return data;
    }
    private static void rejected(String rule, NbtCompound row) {
        var failure = assertThrows(IllegalArgumentException.class, () -> HomeJournalCodec.decode(row), rule);
        assertTrue(String.valueOf(failure.getMessage()).contains(rule), () -> "應由這條規則拒絕：" + rule + "；實際：" + failure.getMessage());
    }
}
