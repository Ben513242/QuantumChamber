package dev.quantumchamber.persistence;

import static dev.quantumchamber.persistence.M7ExploreRecordTest.*;
import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.persistence.SessionRecoveryState.CommitResult;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * M8 T4（spec 7.6、D-24；V19）：滿載 ledger 的成長計算。滿載是 25 人、64 租約、4096 筆 NEW。4096 筆 NEW 的用量約 16.6 MiB，超過 journal 的 16 MiB，所以這一列
 * 只能在記憶體裡計時；「寫得進的都讀得回」用容量內最長的 NEW ledger 驗。
 */
class M7ExploreBudgetScaleTest {
    private static final int CAPACITY = 4096, WARMUP = 5, ROUNDS = 10;
    /** D-24 的上限；要放寬先問使用者。 */
    private static final double LIMIT_MILLIS = 100;

    @TempDir Path directory;
    @BeforeAll static void version() { net.minecraft.SharedConstants.createGameVersion(); }

    /** 計時範圍是 {@link HomeJournalBudget#reserve}：代理列建立、峰值形狀的列舉與量測、代理列基準、單 SID 收據的代理列檢查。不含整份 journal 的量測與逐列 decode。 */
    @Test void growthComputationUnderHundredMillis() {
        var encoded = filledNew(CAPACITY); var row = HomeJournalCodec.decode(encoded);
        assertEquals(List.of(25, 64, CAPACITY), List.of(row.participants().size(), row.spaceLeases().size(), row.explore().orElseThrow().candidateLedger().size()));
        long checksum = 0; var nanos = new long[ROUNDS];
        for (int i = 0; i < WARMUP; i++) checksum += HomeJournalBudget.reserve(row, encoded).receipt();
        for (int i = 0; i < ROUNDS; i++) {
            long started = System.nanoTime(); checksum += HomeJournalBudget.reserve(row, encoded).receipt(); nanos[i] = System.nanoTime() - started;
        }
        Arrays.sort(nanos); double median = (nanos[ROUNDS / 2 - 1] + nanos[ROUNDS / 2]) / 2e6;
        System.out.printf("M8_BUDGET_GROWTH medianMs=%.1f minMs=%.1f maxMs=%.1f limitMs=%.0f%n", median, nanos[0] / 1e6, nanos[ROUNDS - 1] / 1e6, LIMIT_MILLIS);
        assertTrue(checksum > 0, "每次都真的算過"); assertTrue(median <= LIMIT_MILLIS, "單一 M8 列的成長計算中位數 " + median + " ms");
    }

    /** 輸入列至多一筆候選，結果也和只有那一筆時相同。 */
    @Test void growthInputHasAtMostOneLedgerEntry() {
        for (var full : List.of(filled(CAPACITY), filledNew(CAPACITY))) {
            var single = ledger(full, entries(full).subList(0, 1)); var expected = HomeJournalBudget.reserve(HomeJournalCodec.decode(single), single);
            var actual = HomeJournalBudget.reserve(HomeJournalCodec.decode(full), full);
            assertEquals(1, actual.input().explore().orElseThrow().candidateLedger().size());
            assertEquals(List.of(expected.growth(), expected.receipt()), List.of(actual.growth(), actual.receipt()));
            var returning = state(full, "RETURNING");
            assertEquals(1, HomeJournalBudget.reserve(HomeJournalCodec.decode(returning), returning).input().explore().orElseThrow().candidateLedger().size());
        }
    }

    /** 以正式提交把 NEW 追加到容量為止：最後寫得進的那一份可以 strict 讀回；再一筆以容量拒絕、磁碟不變；之後仍選得成，ledger 縮成被選中的那一筆。 */
    @Test void fullestWritableLedgerReadsBack() throws Exception {
        var one = filledNew(1); long entry = M7BudgetSpikeTest.measure(filledNew(2)) - M7BudgetSpikeTest.measure(one);
        long reserve = M7BudgetSpikeTest.measure(commit(choose(one, 0))) - M7BudgetSpikeTest.measure(one);
        int most = 1 + Math.toIntExact((M7BudgetSpikeTest.LIMIT - reserve - M7BudgetSpikeTest.measure(M7BudgetSpikeTest.wrap(List.of(one)))) / entry);
        assertTrue(most < CAPACITY, "全是 NEW 時，先到的是 16 MiB，不是 4096 筆：" + most);
        var before = filledNew(most - 1); var fullest = filledNew(most); var file = directory.resolve("data/session.dat");
        Files.createDirectories(file.getParent()); NbtIo.writeCompressed(M7BudgetSpikeTest.wrap(List.of(before)), file);
        var journal = load(file);
        assertTrue(submit(journal, file, before, fullest).committed(), "第 " + most + " 筆");
        byte[] disk = Files.readAllBytes(file);
        assertTrue(Map.of(M7BudgetSpikeTest.SID, HomeJournalCodec.decode(fullest)).equals(load(file).allFlushedSessions()), "strict 讀回");
        var refused = submit(journal, file, fullest, filledNew(most + 1));
        assertEquals(CommitResult.Status.REJECTED, refused.status()); assertInstanceOf(HomeJournalBudget.CapacityExceeded.class, refused.failure().orElseThrow());
        assertArrayEquals(disk, Files.readAllBytes(file));
        var chosen = choose(fullest, most / 2);
        assertTrue(submit(journal, file, fullest, chosen).committed(), "容量用完之後仍選得成");
        assertEquals(Map.of(M7BudgetSpikeTest.SID, HomeJournalCodec.decode(chosen)), load(file).allFlushedSessions());
    }

    /** 25 人、64 租約、{@code count} 筆 NEW；每一筆都是編碼最大的 toggle。 */
    private static NbtCompound filledNew(int count) {
        var entries = new ArrayList<NbtCompound>(count);
        for (int i = 0; i < count; i++) {
            var entry = entry(i, "NEGATIVE_LATERAL", "NEW", 1); byte[] id = ByteBuffer.allocate(32).putInt(i).array();
            entry.getCompound("Candidate").putByteArray("CandidateId", id); at(entry, "Candidate/Intent").putByteArray("AllocationToken", id); entries.add(entry);
        }
        var row = ledger(active(), entries); row.put("SpaceLeases", M7BudgetSpikeTest.home(64).getList("SpaceLeases", 10)); return row;
    }
    private static SessionRecoveryState load(Path file) {
        var journal = SessionRecoveryState.load(file, intents -> { }); journal.requireHealthy(); return journal;
    }
    private static CommitResult submit(SessionRecoveryState journal, Path file, NbtCompound from, NbtCompound to) {
        return journal.commitHome(() -> journal.checkedSave(file.toFile(), null), HomeJournalCodec.decode(from), HomeJournalCodec.decode(to), true);
    }
}
