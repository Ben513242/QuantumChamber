package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.collapse.CollapseAuthorities.WriteResult;
import dev.quantumchamber.collapse.ProjectionLedger.Entry;
import dev.quantumchamber.collapse.ProjectionLedger.Entry.Status;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.Test;

/**
 * M9 T3（M9 spec 7.1、[D-30]、v1.1 技術席 T-M1）：一般門列 {@code HomePassage.convergeProjection} 收斂之後補登記的判斷（純函式
 * {@link HomePassage#convergedRegistration}）。讀到的紀錄是 SUPERSEDED 時不呼叫寫入、不登記——即使寫入會回成功的結果；寫入結果不成功時不登記（不交給保護索引，
 * 索引對失敗的結果會丟例外）；成功的結果原樣交給索引。只用無參數的 {@code @Test}（plan [P-2]）。
 */
class M9ConvergeProjectionDecisionTest {
    private static final UniverseId U = UniverseId.of(UUID.fromString("00000000-0000-4000-8000-0000000029e1"));
    private static final UUID CHAMBER = UUID.fromString("00000000-0000-4000-8000-0000000029a1");
    private static final UUID TAKER = UUID.fromString("00000000-0000-4000-8000-0000000029b1");
    private static final Entry ROW = new Entry(CHAMBER, U, DimensionRole.OVERWORLD, new BlockPos(8, 70, 8), Direction.NORTH, Status.COMPLETE);
    private static final Entry SUPERSEDED_ROW = ROW.superseded(TAKER);

    @Test void skipsSupersededAndUnsuccessful() {
        var calls = Collections.synchronizedList(new ArrayList<Entry>());
        var absent = HomePassage.convergedRegistration(Optional.empty(), entry -> { calls.add(entry); return WriteResult.of(WriteResult.Status.UNCHANGED, entry); });
        // 假的寫入對 SUPERSEDED 回「成功」（UNCHANGED 帶該列）：判斷必須在讀到的紀錄就擋下，不能只靠「不成功不登記」。
        var superseded = HomePassage.convergedRegistration(Optional.of(SUPERSEDED_ROW),
                entry -> { calls.add(entry); return WriteResult.of(WriteResult.Status.UNCHANGED, entry); });
        int callsAfterSkips = calls.size();
        var cases = new ArrayList<org.junit.jupiter.api.function.Executable>();
        cases.add(() -> assertEquals(Optional.empty(), absent, "讀不到紀錄：不登記"));
        cases.add(() -> assertEquals(Optional.empty(), superseded, "SUPERSEDED：不登記"));
        cases.add(() -> assertEquals(0, callsAfterSkips, "讀不到紀錄與 SUPERSEDED 都不呼叫寫入"));
        for (var status : List.of(WriteResult.Status.UNCONFIRMED, WriteResult.Status.WRITE_FAILED, WriteResult.Status.CORRUPT, WriteResult.Status.UNREADABLE)) {
            var failed = new WriteResult(status, Optional.empty(), Optional.of(SealedReason.PROJECTION_FAILED), Optional.of(new IllegalStateException("注入：" + status)));
            int before = calls.size();
            var result = HomePassage.convergedRegistration(Optional.of(ROW), entry -> { calls.add(entry); return failed; });
            int after = calls.size();
            cases.add(() -> assertEquals(Optional.empty(), result, status + "：不成功，不登記"));
            cases.add(() -> assertEquals(before + 1, after, status + "：寫入呼叫一次"));
        }
        for (var status : List.of(WriteResult.Status.UNCHANGED, WriteResult.Status.WRITTEN, WriteResult.Status.ALREADY_COMPLETE)) {
            var success = WriteResult.of(status, ROW);
            var result = HomePassage.convergedRegistration(Optional.of(ROW), entry -> { calls.add(entry); return success; });
            cases.add(() -> assertSame(success, result.orElseThrow(), status + "：成功的結果原樣交給索引"));
        }
        cases.add(() -> assertEquals(Collections.nCopies(7, ROW), List.copyOf(calls), "寫入只收到讀到的那一列，從沒收到 SUPERSEDED"));
        assertAll(cases);
    }
}
