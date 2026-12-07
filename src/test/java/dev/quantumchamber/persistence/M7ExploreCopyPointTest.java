package dev.quantumchamber.persistence;

import static dev.quantumchamber.persistence.M7ExploreRecordTest.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.corridor.CorridorPageManager.HomeAttach;
import dev.quantumchamber.persistence.HomeSessionRecord.Destination;
import dev.quantumchamber.persistence.HomeSessionRecord.Explore;
import dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal;
import dev.quantumchamber.superposition.SessionState;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * M8 T3（spec 7.1 的複製點與謂詞，D-22；V01 的「複製方法」）：同一列換欄位時一律保留 Explore，「已選定」包含一般門。期望的列都是 {@link M7ExploreRecordTest} 手寫的 NBT，
 * 不經被測的方法。能在 JUnit 呼叫的複製點直接呼叫 production（返還進度、隔離收斂、收據、預算）；其餘在 server 物件裡，這裡守它們共用的方法。
 */
class M7ExploreCopyPointTest {
    @TempDir Path directory;
    @BeforeAll static void version() { net.minecraft.SharedConstants.createGameVersion(); }

    @Test void withStatePreservesExplore() {
        var arming = state(ledger(active(), List.of()), "ARMING");
        copied("入場", arming, state(arming, "SUPERPOSITION"), row(arming).withState(SessionState.SUPERPOSITION), true);
        for (var before : List.of(arming, active())) copied("取消", before, state(before, "RETURNING"), row(before).withState(SessionState.RETURNING), true);
    }

    @Test void withLeasesPreservesExplore() {
        var wide = active(); wide.put("SpaceLeases", M7BudgetSpikeTest.home(2).getList("SpaceLeases", 10));
        copied("換頁的租約聯集", active(), wide, row(active()).withLeases(row(wide).spaceLeases()), false);
        copied("退休舊租約", wide, active(), row(wide).withLeases(row(active()).spaceLeases()), false);
        for (int choice : CHOICES) {
            var dormant = settle(choose(active(), choice)); var held = dormant.copy(); held.put("SpaceLeases", active().getList("SpaceLeases", 10));
            copied("選定之後清租約 " + choice, held, dormant, row(held).withLeases(List.of()), false);
        }
    }

    @Test void withProgressPreservesExplore() {
        var returning = state(active(), "RETURNING");
        copied("未選定的返還", returning, firstReturned(returning), SessionRecoveryManager.returnedHome(row(returning), player(0)), false);
        for (int choice : CHOICES) {
            var measured = choose(active(), choice);
            copied("選定之後的返還 " + choice, measured, firstReturned(measured), row(measured).withProgress(row(firstReturned(measured)).participants()), false);
        }
    }

    /** 開通道與跨越。另經磁碟提交：每次寫出都算預算，那裡也複製這一列（{@code HomeJournalBudget.compact}）。 */
    @Test void withHomePreservesExplore() throws Exception {
        var collapsing = collapsing(EXISTING); var ready = open(collapsing); var crossed = cross(ready, 1);
        copied("開通道", collapsing, ready, row(collapsing).withHome(SessionState.PASSAGE_READY, row(ready).home()), true);
        copied("跨越", ready, crossed, row(ready).withHome(SessionState.PASSAGE_READY, row(crossed).home()), false);
        var file = directory.resolve("data/session.dat");
        SessionJournalStore.write(file, M7BudgetSpikeTest.wrap(List.of(collapsing)));
        var journal = SessionRecoveryState.load(file); journal.requireHealthy();
        Runnable flush = () -> journal.save(file.toFile(), null);
        assertTrue(journal.commitHome(flush, row(collapsing), row(ready), true).committed());
        assertTrue(journal.commitHome(flush, row(ready), row(crossed), false).committed());
        assertEquals(crossed, onDisk(file));
    }

    /** 收據的 Session 是去掉 CloseIntent 的同一列，讀回時再放回去；兩個方向都經 {@code withClose}（spec 7.5）。 */
    @Test void withClosePreservesExplore() throws Exception {
        var ready = open(collapsing(NEW)); var closed = close(ready, "EXPIRED", observed("EXPIRED", 1230));
        var actual = row(ready).withClose(row(closed).home().closeIntent());
        copied("結案", ready, closed, actual, false);
        assertEquals(ready, HomeReceiptStore.wrapper(actual).getCompound("data").getCompound("Session"));
        var store = new HomeReceiptStore(directory); store.publishOrVerify(actual);
        assertEquals(Optional.of(actual), store.lookup(actual.sessionUuid()));
    }

    /** 隔離收斂不經 {@code edge}，丟掉 Explore 時沒有別的地方會擋。 */
    @Test void convergeQuarantinedKeepsRecordVersionThree() throws Exception {
        for (var before : List.of(state(ledger(active(), List.of()), "ARMING"), ledger(active(), without(entries(active()), NEW)))) {
            var file = directory.resolve("data/" + before.getString("State") + ".dat"); var sid = row(before).sessionUuid();
            SessionJournalStore.write(file, M7BudgetSpikeTest.wrap(List.of(before)));
            var journal = SessionRecoveryState.load(file); journal.requireHealthy();
            assertTrue(journal.quarantine(sid));
            var target = assertInstanceOf(HomeSessionRecord.class, journal.convergeQuarantined(sid).orElseThrow());
            copied("收斂 " + before.getString("State"), before, state(before, "RETURNING"), target, true);
            journal.save(file.toFile(), null);
            assertEquals(state(before, "RETURNING"), onDisk(file));
        }
    }

    /** 改 Explore 欄位的方法，照一趟一般門旅程的次序使用；每一筆都是合法的單步邊。 */
    @Test void withExploreFollowsGeneralJourney() {
        var fewer = ledger(active(), without(entries(active()), EXISTING)); var all = active();
        var appended = row(fewer).withExplore(SessionState.SUPERPOSITION, row(fewer).home(), explore(row(fewer)).withLedger(explore(row(all)).candidateLedger()));
        copied("追加候選", fewer, all, appended, true);
        var measured = choose(all, EXISTING); var chosen = explore(appended).candidateLedger().get(EXISTING);
        var selected = appended.withExplore(SessionState.MEASURED, appended.home(),
                explore(appended).withLedger(List.of(chosen)).withSelection(explore(row(measured)).candidateSelection()));
        copied("選一般門", all, measured, selected, true);
        var committed = commit(measured);
        var collapsing = selected.withExplore(SessionState.COLLAPSING, row(committed).home(), explore(selected).withDestination(Destination.of(chosen.candidate())));
        copied("提交", measured, committed, collapsing, true);
        var settled = row(settle(committed));
        var sealed = settled.withExplore(SessionState.SEALED, settled.home(), explore(settled).withSealedReason(Optional.of(ExploreSeal.PROJECTION_FAILED)));
        copied("封存", settle(committed), seal(settle(committed), "PROJECTION_FAILED"), sealed, false);
        copied("重試", seal(settle(committed), "PROJECTION_FAILED"), settle(committed),
                sealed.withExplore(SessionState.COLLAPSING, sealed.home(), explore(sealed).withSealedReason(Optional.empty())), true);
    }

    @Test void selectedCoversGeneralSelection() {
        for (int choice : CHOICES) {
            var measured = choose(active(), choice);
            for (var held : List.of(measured, commit(measured))) {
                var record = row(held); var label = record.state() + " " + choice;
                assertTrue(record.selected() && !record.homeSelected(), label);
                assertTrue(SessionRecoveryManager.homeReturning(record), "租約仍在，由保留式返還送回當站：" + label);
                assertEquals(HomeAttach.TICKET_AND_SPACE, CorridorPageManager.homeAttachAction(record), "開服接手保留選擇：" + label);
                copied("返還 " + label, held, firstReturned(held), SessionRecoveryManager.returnedHome(record, player(0)), false);
            }
            var dormant = row(settle(measured));
            assertTrue(dormant.selected() && !SessionRecoveryManager.homeReturning(dormant), "DORMANT 不再返還");
        }
        for (var unselected : List.of(row(active()), row(state(active(), "RETURNING")), row(M7BudgetSpikeTest.home(1))))
            assertFalse(unselected.selected() || unselected.homeSelected());
        assertTrue(SessionRecoveryManager.homeReturning(row(state(active(), "RETURNING"))), "未選定的 RETURNING");
        assertEquals(HomeAttach.RETURN_TICKET_AND_SPACE, CorridorPageManager.homeAttachAction(row(active())), "未選定的列開服後返還");
        var home = row(M7HomeJournalTest.measured(1));
        assertTrue(home.selected() && home.homeSelected());
    }

    @Test void selectedAtGameTimeReadsExploreSelection() {
        var general = choose(active(), NEW); at(general, "Explore/CandidateSelection").putLong("SelectedAtGameTime", 17);
        for (var selected : List.of(general, settle(general), commit(general))) assertEquals(17, row(selected).selectedAtGameTime());
        var home = M7HomeJournalTest.measured(1); home.getCompound("Home").getCompound("Selection").putLong("SelectedAtGameTime", 18);
        assertEquals(18, row(home).selectedAtGameTime());
        for (var unselected : List.of(active(), M7BudgetSpikeTest.home(1))) assertEquals(-1, row(unselected).selectedAtGameTime());
    }

    private static HomeSessionRecord row(NbtCompound nbt) { return HomeJournalCodec.decode(nbt); }
    private static Explore explore(HomeSessionRecord record) { return record.explore().orElseThrow(); }
    private static NbtCompound firstReturned(NbtCompound row) {
        var next = row.copy(); next.getList("Participants", 10).getCompound(0).putBoolean("Returned", true); return next;
    }
    private static NbtCompound onDisk(Path file) throws Exception {
        NbtList rows = SessionJournalStore.read(file).getCompound("data").getList("Records", 10);
        assertEquals(1, rows.size()); return rows.getCompound(0);
    }
    /** {@code actual} 恰好是手寫的 {@code expected}，而且從 {@code before} 走得到。先比 Explore，失敗訊息才看得懂。 */
    private static void copied(String label, NbtCompound before, NbtCompound expected, HomeSessionRecord actual, boolean restore) {
        assertEquals(row(expected).explore(), actual.explore(), label);
        assertEquals(expected, HomeJournalCodec.encode(actual), label);
        assertTrue(HomeSessionRecord.edge(row(before), actual, restore), label);
    }
}
