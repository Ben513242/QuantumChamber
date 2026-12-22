package dev.quantumchamber.corridor;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.util.math.BlockBox;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 1.4.0 W1：首次入場要留換頁的備用量。防的風險：入場把額度用完，之後每一隊各占一份、都等第二份，沒有人能換頁（全體等到藥效結束）。
 */
class CorridorSpaceReserveTest {
    /** 一份只占一頁的走廊空間（1440×7，沿 X 軸）的相對範圍，和正式配置的形狀相同。 */
    private static final BlockBox ONE_PAGE = new BlockBox(-672, -6, -3, 767, 0, 3);
    /** 隊員跨相鄰兩頁時的一份（1536×7）。 */
    private static final BlockBox TWO_PAGES = new BlockBox(-672, -6, -3, 863, 0, 3);
    private static final java.util.function.Predicate<BlockBox> ANYWHERE = box -> true;

    @Test void admissionStopsWhileAPageChangeStillFits() {
        var allocator = new SlotAllocator();
        var admitted = new ArrayList<SlotAllocator.SlotLease>();
        while (true) {
            var lease = allocator.reserve(ONE_PAGE, SlotAllocator.ADMISSION_COVERAGE_CHUNKS, ANYWHERE);
            if (lease.isEmpty()) break;
            admitted.add(lease.get());
        }
        assertEquals(6, admitted.size(), "入場額度放得下 6 份一頁的空間");
        assertTrue(allocator.fitsWhenIdle(Set.of(), List.of(TWO_PAGES), ANYWHERE), "滿載時備用量放得下一份跨兩頁的空間");
        var transit = allocator.reserve(TWO_PAGES, SlotAllocator.MAX_TICKET_COVERAGE_CHUNKS, ANYWHERE);
        assertTrue(transit.isPresent(), "入場滿了之後，換頁仍配得到一份");
        assertTrue(allocator.reserve(ONE_PAGE, SlotAllocator.MAX_TICKET_COVERAGE_CHUNKS, ANYWHERE).isEmpty(), "備用量被一隊用掉時，第二隊換頁配不到");
        assertFalse(allocator.fitsWhenIdle(Set.of(), List.of(ONE_PAGE), ANYWHERE), "沒有人會歸還時放不下：不擋後面的隊");
        assertTrue(allocator.fitsWhenIdle(Set.of(transit.get().slotId()), List.of(ONE_PAGE), ANYWHERE), "前一隊換完歸還之後放得下，所以只要等");
        allocator.release(admitted.getFirst().slotId());
        assertTrue(allocator.reserve(ONE_PAGE, SlotAllocator.MAX_TICKET_COVERAGE_CHUNKS, ANYWHERE).isPresent(), "有隊伍離開之後配得到");
    }

    /** 估計照實際位置算，不用最壞情形高估：沿 Z 軸的一頁空間實際覆蓋不到 570；占到「再一份實際放得下、用 570 估就放不下」時，估計仍然說放得下，而且真的配得到。 */
    @Test void idleEstimateUsesTheRealPlacement() {
        var alongZ = new BlockBox(-3, -6, -672, 3, 0, 767);
        int one = SlotAllocator.coverage(List.of(new SlotAllocator().reserve(alongZ).orElseThrow().bounds())).orElseThrow().size();
        assertTrue(one < 570, "沿 Z 軸的一頁空間實際覆蓋比最壞情形（570）少：" + one);
        var allocator = new SlotAllocator();
        for (int i = 0; i < 7; i++) allocator.reserve(alongZ).orElseThrow();
        while (allocator.peakCoverage() + 570 <= SlotAllocator.MAX_TICKET_COVERAGE_CHUNKS) allocator.reserve(new BlockBox(0, 0, 0, 6, 6, 6)).orElseThrow();
        boolean really = allocator.peakCoverage() + one <= SlotAllocator.MAX_TICKET_COVERAGE_CHUNKS;
        assertTrue(really, "前提：用 570 估放不下、實際放得下：" + allocator.peakCoverage());
        assertTrue(allocator.fitsWhenIdle(Set.of(), List.of(alongZ), ANYWHERE), "估計照實際覆蓋");
        assertTrue(allocator.reserve(alongZ, SlotAllocator.MAX_TICKET_COVERAGE_CHUNKS, ANYWHERE).isPresent(), "估計放得下就真的配得到");
    }

    /**
     * 世界邊界（防的風險：設了邊界的伺服器，換頁配到邊界外的位置，整隊被無提示送回）：第一列只放得下一份時，第二份改用界內的下一列；
     * 邊界內完全沒有位置時配不到，而且「別隊靜止後」「走廊全空時」都放不下。
     */
    @Test void spaceOutsideTheWorldBorderIsSkipped() {
        java.util.function.Predicate<BlockBox> border = box -> box.getMinX() >= -1000 && box.getMaxX() < 3000 && box.getMinZ() >= 1000 && box.getMaxZ() < 5000;
        var allocator = new SlotAllocator();
        var first = allocator.reserve(ONE_PAGE, SlotAllocator.MAX_TICKET_COVERAGE_CHUNKS, border).orElseThrow();
        var second = allocator.reserve(ONE_PAGE, SlotAllocator.MAX_TICKET_COVERAGE_CHUNKS, border).orElseThrow();
        assertTrue(border.test(first.bounds()) && border.test(second.bounds()), "兩份都在邊界內：" + first.bounds() + " " + second.bounds());
        assertNotEquals(first.origin().getZ(), second.origin().getZ(), "第一列放不下第二份（最大 X 3208 超出邊界），改用下一列");
        assertTrue(allocator.fitsWhenIdle(Set.of(), List.of(ONE_PAGE), border), "界內還有位置時估計放得下");
        assertTrue(SlotAllocator.fitsWhenEmpty(List.of(ONE_PAGE), border), "走廊全空時這個邊界放得下一份");

        java.util.function.Predicate<BlockBox> tiny = box -> box.getMinX() >= 968 && box.getMaxX() < 1032 && box.getMinZ() >= 1968 && box.getMaxZ() < 2032;
        var empty = new SlotAllocator();
        assertTrue(empty.reserve(ONE_PAGE, SlotAllocator.ADMISSION_COVERAGE_CHUNKS, tiny).isEmpty(), "邊界內沒有任何位置時配不到");
        assertFalse(empty.fitsWhenIdle(Set.of(), List.of(ONE_PAGE), tiny), "因為邊界放不下：不算「只要等」，不擋後面的隊");
        assertFalse(SlotAllocator.fitsWhenEmpty(List.of(ONE_PAGE), tiny), "走廊全空也放不下：出發被拒要用世界邊界太小的原因");
    }

    @Test void savedLeasesUpToTheTotalStillLoad() {
        var filled = new SlotAllocator();
        var saved = new ArrayList<dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease>();
        while (true) {
            var lease = filled.reserve(ONE_PAGE);
            if (lease.isEmpty()) break;
            saved.add(new dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease(lease.get().slotId(), lease.get().bounds()));
        }
        assertTrue(saved.size() > 6, "總額放得下比入場額度更多的空間（舊版存檔可能就是這樣）");
        assertDoesNotThrow(() -> SlotAllocator.validateSavedLeases(saved), "超過入場額度、不超過總額的存檔照常載入");
    }
}
