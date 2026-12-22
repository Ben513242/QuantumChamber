package dev.quantumchamber.persistence;

import static dev.quantumchamber.persistence.M7ExploreRecordTest.*;
import static dev.quantumchamber.persistence.M9PrepareTimeoutRecordTest.timedOut;
import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.persistence.HomeJournalBudget.CapacityExceeded;
import dev.quantumchamber.persistence.HomeSessionRecord.Close;
import dev.quantumchamber.persistence.HomeSessionRecord.CloseReason;
import dev.quantumchamber.persistence.HomeSessionRecord.Destination;
import dev.quantumchamber.persistence.HomeSessionRecord.DoorGoal;
import dev.quantumchamber.persistence.HomeSessionRecord.PrepareTimedOut;
import dev.quantumchamber.persistence.HomeSessionRecord.Seal;
import dev.quantumchamber.superposition.SessionState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * M9 T2（spec 7.2 的預算、D-5；V03）：{@code PREPARE_TIMEOUT} 加進共用的 {@code CloseReason} 之後，峰值列舉依版本與目的地加入或略過它。
 * M7 列（含 HOME 列）走不到它；一般門 UNIVERSE 列恰多一個 COLLAPSING＋PREPARE_TIMEOUT 的形狀；SOURCE 列沒有。耗時沿用 M8 V19 的上限，由
 * {@code M7ExploreBudgetScaleTest.growthComputationUnderHundredMillis} 守（controller 的 D4），這裡不另計時。
 * <p>結案的正式提交要回程終局 owner 的 {@code HomeClosure.CloseMint}，JUnit 拿不到（{@link M7ExploreBudgetScaleTest#reservedStepsCommitAtLimit} 的說明），所以
 * {@link #timeoutCloseFitsReserveNearLimit} 以用量比較加上頂格的 store 寫出與收據發佈驗「寫得進」；正式提交由 T11 的 GameTest 驗（controller 的 D5）。
 */
class M9PrepareTimeoutBudgetTest {
    private static final long LIMIT = M7BudgetSpikeTest.LIMIT;
    /** M8 的九個原因：M7 列的形狀列舉恰好是這些。 */
    private static final Set<CloseReason> M8_REASONS = Arrays.stream(CloseReason.values()).filter(reason -> reason != CloseReason.PREPARE_TIMEOUT)
            .collect(Collectors.toSet());
    /** 一般門列通道開了之後的結案原因（M8 spec 5.5）。 */
    private static final Set<CloseReason> PASSAGE_REASONS = Set.of(CloseReason.ALL_CROSSED, CloseReason.EXPIRED, CloseReason.PARTICIPANT_CLOSED,
            CloseReason.ENTRY_STOPPED, CloseReason.RESTART_CLOSED);

    @TempDir Path directory;
    @BeforeAll static void version() { net.minecraft.SharedConstants.createGameVersion(); }

    /**
     * 1.3.3 S19：回家旅程的等待到期也以 `PREPARE_TIMEOUT` 結案，所以 HOME 的形狀多一個：COLLAPSING、全員返還、lease 空、沒有通道時間與跨越者（原本這一案斷言 M7 列沒有這個形狀）。
     */
    @Test void m7RowShapesHaveOneWaitTimeoutShape() {
        var rows = new LinkedHashMap<String, NbtCompound>();
        rows.put("M7 未選定", M7BudgetSpikeTest.home(1)); rows.put("M7 MEASURED", M7HomeJournalTest.measured(1)); rows.put("M7 COLLAPSING", homeCollapsing());
        rows.put("M7 PASSAGE_READY", HomeJournalCodec.encode(M7CloseMatrixTest.ready(0, "", -1)));
        rows.put("M7 SEALED 重啟限定", HomeJournalCodec.encode(M7CloseMatrixTest.sealed(Seal.AUTHORITY_UNREADABLE)));
        rows.put("M8 未選定（HOME 的部分）", active()); rows.put("M8 空 ledger（HOME 的部分）", ledger(active(), List.of()));
        rows.forEach((label, row) -> {
            var home = shapes(row).stream().filter(shape -> shape.explore().isEmpty()).toList();
            assertEquals(Set.of(CloseReason.values()), reasons(home), label);
            var timeouts = home.stream().filter(M9PrepareTimeoutBudgetTest::timeout).toList();
            assertEquals(1, timeouts.size(), label);
            var waited = timeouts.getFirst();
            assertTrue(waited.state() == SessionState.COLLAPSING && waited.spaceLeases().isEmpty() && waited.home().passageOpenedAtGameTime() == -1 && waited.home().crossed().isEmpty()
                    && waited.home().stopReason().isEmpty() && waited.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned), label);
            if (row.getInt("RecordVersion") == 2) assertTrue(shapes(row).stream().allMatch(each -> each.explore().isEmpty()), label + "：M7 列沒有一般門的形狀");
        });
    }

    @Test void generalUniverseRowHasOneTimeoutShape() {
        var rows = new LinkedHashMap<String, NbtCompound>();
        rows.put("未選定", active()); rows.put("空 ledger", ledger(active(), List.of())); rows.put("ARMING", state(ledger(active(), List.of()), "ARMING"));
        for (int choice : new int[] {NEW, EXISTING}) {
            rows.put("MEASURED " + choice, choose(active(), choice)); rows.put("DORMANT " + choice, settle(choose(active(), choice)));
            rows.put("COLLAPSING 持租約 " + choice, commit(choose(active(), choice))); rows.put("COLLAPSING " + choice, collapsing(choice));
        }
        rows.put("PASSAGE_READY", open(collapsing(NEW))); rows.put("SEALED 可重試", seal(collapsing(NEW), "PROJECTION_FAILED"));
        rows.put("SEALED 重啟限定", seal(collapsing(NEW), "AUTHORITY_UNREADABLE"));
        rows.forEach((label, row) -> {
            var shapes = shapes(row); var timeouts = shapes.stream().filter(shape -> shape.explore().isPresent()).filter(M9PrepareTimeoutBudgetTest::timeout).toList();
            assertEquals(1, timeouts.size(), label);
            var shape = timeouts.getFirst(); var h = shape.home(); var close = (Close) h.closeIntent();
            assertTrue(shape.explore().isPresent() && shape.explore().get().destination() instanceof Destination.Universe, label);
            assertEquals(SessionState.COLLAPSING, shape.state(), label);
            assertTrue(shape.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned) && shape.spaceLeases().isEmpty(), label + "：全員返還、lease 空");
            assertEquals(List.of(-1L, -1L), List.of(h.passageOpenedAtGameTime(), h.passageExpiresAtGameTime()), label + "：timing −1");
            assertTrue(h.crossed().isEmpty() && h.recoveryRequired().isEmpty() && h.stopReason().isEmpty() && shape.sealCause().isEmpty(), label);
            assertEquals(DoorGoal.OPEN, close.doorGoal(), label); assertInstanceOf(PrepareTimedOut.class, close.evidence(), label);
            // 通道開了之後的結案形狀不帶 PREPARE_TIMEOUT。
            var passage = shapes.stream().filter(s -> s.explore().isPresent() && s.state() == SessionState.PASSAGE_READY).toList();
            assertEquals(PASSAGE_REASONS, reasons(passage), label);
        });
    }

    @Test void sourceRowHasNoTimeoutShape() {
        var rows = new LinkedHashMap<String, NbtCompound>();
        rows.put("只有 SOURCE 的未選定", ledger(active(), List.of(entries(active()).get(SOURCE)))); rows.put("MEASURED", choose(active(), SOURCE));
        rows.put("COLLAPSING", collapsing(SOURCE)); rows.put("SEALED 重啟限定", seal(collapsing(SOURCE), "AUTHORITY_UNREADABLE"));
        rows.forEach((label, row) -> {
            var shapes = shapes(row);
            assertTrue(shapes.stream().filter(shape -> shape.explore().isPresent()).noneMatch(M9PrepareTimeoutBudgetTest::timeout), label);
            assertTrue(shapes.stream().filter(shape -> shape.explore().isPresent()).noneMatch(shape -> shape.home().closeIntent() instanceof Close), label + "：SOURCE 不結案");
        });
    }

    @Test void allShapesConstruct() {
        allRows().forEach((label, row) -> {
            var input = assertDoesNotThrow(() -> M7ExploreBudgetTest.reserve(row), label).input();
            var shapes = assertDoesNotThrow(() -> HomeJournalBudget.shapes(input), label);
            for (var shape : shapes) {
                assertDoesNotThrow(() -> HomeJournalCodec.encode(shape), label);
                if (shape.home().closeIntent() instanceof Close) assertDoesNotThrow(() -> HomeReceiptStore.wrapper(shape), label);
            }
        });
    }

    @Test void requireReservedNeverThrowsExceptCapacity() throws Exception {
        // CapacityExceeded 是 IllegalArgumentException 的子類，所以容量內的列一律要求完全不丟例外。
        allRows().forEach((label, row) -> assertDoesNotThrow(() -> HomeJournalBudget.requireReserved(M7BudgetSpikeTest.wrap(List.of(row))), label));
        // 逾時 CLOSE 列頂到先碰到的那道預留檢查（比照 M7ExploreBudgetTest#bothRowKindsReceiptsDecodeWithBoundedTracker 的 room／room＋1，T2 品質席 Q-M2）：
        // 頂格照常通過；多一個位元組時丟的是逐列預留（完成預留或單 SID 收據）的 CapacityExceeded，不是整檔量測的那一則（那一則在逐列檢查之前）。
        var closeRow = timedOut(collapsing(EXISTING), 1300);
        var reserve = M7ExploreBudgetTest.reserve(M7ExploreBudgetTest.padded(closeRow, 0));
        long growthRoom = M7ExploreBudgetTest.room(M7ExploreBudgetTest.padded(closeRow, 0), reserve.growth()), receiptRoom = LIMIT - reserve.receipt();
        int room = (int) Math.min(growthRoom, receiptRoom);
        // 兩道一樣緊時，完成預留（HomeJournalBudget 的逐列迴圈裡排在前面）先丟。
        var check = growthRoom <= receiptRoom ? "HOME 熱 journal 完成預留不足" : "HOME 單 SID 最壞收據超限";
        assertDoesNotThrow(() -> HomeJournalBudget.requireReserved(M7BudgetSpikeTest.wrap(List.of(M7ExploreBudgetTest.padded(closeRow, room)))), "頂格：照常通過");
        var over = assertThrows(CapacityExceeded.class,
                () -> HomeJournalBudget.requireReserved(M7BudgetSpikeTest.wrap(List.of(M7ExploreBudgetTest.padded(closeRow, room + 1)))), "多一個位元組");
        assertEquals(check, over.getMessage(), "例外出在逾時列的逐列預留檢查，不是整檔量測");
    }

    @Test void timeoutCloseFitsReserveNearLimit() throws Exception {
        // 用量：逾時結案這一步不讓「用量＋完成預留」與最壞收據變大（比照 M7ExploreBudgetTest 的 fits）。
        for (var from : List.of(collapsing(NEW), collapsing(EXISTING), alone(collapsing(NEW)), alone(collapsing(EXISTING)))) {
            var to = timedOut(from, 1300);
            assertTrue(HomeSessionRecord.edge(HomeJournalCodec.decode(from), HomeJournalCodec.decode(to), false), "前提：合法的單步邊");
            var before = M7ExploreBudgetTest.reserve(from); var after = M7ExploreBudgetTest.reserve(to);
            assertTrue(M7BudgetSpikeTest.measure(to) + after.growth() <= M7BudgetSpikeTest.measure(from) + before.growth(), "熱列的用量＋預留");
            assertTrue(after.receipt() <= before.receipt(), "最壞收據");
        }
        // 頂格：COLLAPSING 列恰好頂到先碰到的那道檢查，同樣填充的逾時 CLOSE 寫得進 journal，收據也發佈得出、讀得回。
        // EXISTING：SessionJournalStore.write 的 strict 讀回沒有 server-bound 的 M6 validator，不收 NEW（M7ExploreBudgetScaleTest 同樣不用 NEW）。
        var from = collapsing(EXISTING); var to = timedOut(from, 1300);
        var reserve = M7ExploreBudgetTest.reserve(M7ExploreBudgetTest.padded(from, 0));
        int room = (int) Math.min(M7ExploreBudgetTest.room(M7ExploreBudgetTest.padded(from, 0), reserve.growth()), LIMIT - reserve.receipt());
        var save = Files.createDirectory(directory.resolve("save")); var file = save.resolve("data/session.dat");
        assertThrows(CapacityExceeded.class, () -> SessionJournalStore.write(file, M7BudgetSpikeTest.wrap(List.of(M7ExploreBudgetTest.padded(from, room + 1)))));
        SessionJournalStore.write(file, M7BudgetSpikeTest.wrap(List.of(M7ExploreBudgetTest.padded(from, room))));
        var closed = M7ExploreBudgetTest.padded(to, room); var wrapped = M7BudgetSpikeTest.wrap(List.of(closed));
        assertDoesNotThrow(() -> HomeJournalBudget.requireReserved(wrapped));
        SessionJournalStore.write(file, wrapped);
        assertTrue(wrapped.equals(SessionJournalStore.read(file)), "逾時 CLOSE 寫出並讀回相同");
        var frozen = HomeJournalCodec.decode(closed);
        assertTrue(M7BudgetSpikeTest.measure(HomeReceiptStore.wrapper(frozen)) <= LIMIT, "收據在 16 MiB 之內");
        var store = new HomeReceiptStore(save); store.publishOrVerify(frozen);
        assertTrue(frozen.equals(store.lookup(frozen.sessionUuid()).orElseThrow()), "收據讀回相同");
        SessionJournalStore.write(file, wrapped); // 收據已發佈之後，熱列照樣通過收據核對。
    }

    // ---- fixture ----

    /** 代理列的形狀（production 只對代理列列舉）。 */
    private static List<HomeSessionRecord> shapes(NbtCompound row) { return HomeJournalBudget.shapes(M7ExploreBudgetTest.reserve(row).input()); }
    private static boolean timeout(HomeSessionRecord shape) {
        return shape.home().closeIntent() instanceof Close close && close.reason() == CloseReason.PREPARE_TIMEOUT;
    }
    private static Set<CloseReason> reasons(List<HomeSessionRecord> shapes) {
        return shapes.stream().map(shape -> shape.home().closeIntent()).filter(Close.class::isInstance).map(close -> ((Close) close).reason()).collect(Collectors.toSet());
    }
    /** M7 列（選了 HOME）在 21 提交、全員返還、租約清空。 */
    private static NbtCompound homeCollapsing() {
        var row = settle(state(M7HomeJournalTest.measured(1), "COLLAPSING")); row.getCompound("Home").putLong("CommittedAtGameTime", 21); return row;
    }
    /** 只留第一位參與者；他也是手寫列的選門者。 */
    private static NbtCompound alone(NbtCompound row) {
        var next = row.copy(); var people = next.getList("Participants", 10); while (people.size() > 1) people.remove(people.size() - 1); return next;
    }
    /** M7 列與一般門列的各種狀態，含每一種 Seal 與 ExploreSeal，以及兩種原因的已結案列。 */
    private static Map<String, NbtCompound> allRows() {
        var rows = new LinkedHashMap<String, NbtCompound>();
        rows.put("M7 未選定", M7BudgetSpikeTest.home(1)); rows.put("M7 未選定 64 租約", M7BudgetSpikeTest.home(64));
        rows.put("M7 MEASURED", M7HomeJournalTest.measured(1)); rows.put("M7 MEASURED 64 租約", M7HomeJournalTest.measured(64));
        rows.put("M7 COLLAPSING", homeCollapsing()); rows.put("M7 PASSAGE_READY", HomeJournalCodec.encode(M7CloseMatrixTest.ready(0, "", -1)));
        for (var seal : Seal.values()) rows.put("M7 SEALED " + seal, HomeJournalCodec.encode(M7CloseMatrixTest.sealed(seal)));
        rows.put("M7 CLOSE", HomeJournalCodec.encode(M7HomeHistoryTest.closed(31)));
        var empty = ledger(active(), List.of());
        rows.put("未選定", active()); rows.put("空 ledger", empty); rows.put("ARMING", state(empty, "ARMING")); rows.put("RETURNING", state(active(), "RETURNING"));
        for (int choice : CHOICES) {
            rows.put("MEASURED " + choice, choose(active(), choice)); rows.put("DORMANT " + choice, settle(choose(active(), choice)));
            rows.put("COLLAPSING 持租約 " + choice, commit(choose(active(), choice))); rows.put("COLLAPSING " + choice, collapsing(choice));
        }
        for (int choice : new int[] {NEW, EXISTING}) {
            var ready = open(collapsing(choice));
            rows.put("PASSAGE_READY " + choice, ready); rows.put("全員跨越 " + choice, cross(ready, 25));
            rows.put("逾時 CLOSE " + choice, timedOut(collapsing(choice), 1300)); rows.put("到期 CLOSE " + choice, close(ready, "EXPIRED", observed("EXPIRED", 1230)));
        }
        for (var reason : SEALS) rows.put("SEALED " + reason, seal(reason.equals(RECOVERY) ? open(collapsing(NEW)) : collapsing(NEW), reason));
        for (var reason : ENTRY_SEALS) rows.put("SOURCE SEALED " + reason, seal(collapsing(SOURCE), reason));
        return rows;
    }
}
