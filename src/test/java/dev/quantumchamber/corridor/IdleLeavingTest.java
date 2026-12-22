package dev.quantumchamber.corridor;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 1.4.0 W1：哪些空間算「確定很快會歸還」。防的風險：把故障後一直占著空間的隊當成馬上會走，等待中的隊首一直被判「只要等」，白擋後面現在就放得下的隊，
 * 後面的隊只能等到藥效結束。
 */
class IdleLeavingTest {
    private static Set<Integer> leaving(boolean releasing, boolean failed) {
        var out = new HashSet<Integer>();
        IdleLeaving.add(out, List.of(9), List.of(1, 2, 9), releasing, failed, List.of(1));
        return out;
    }

    @Test void failedTeamThatIsNotReleasingKeepsItsSpace() {
        assertEquals(Set.of(), leaving(false, true), "故障的隊在開始釋放之前什麼都不算：故障後不再跑退休，退休中的舊空間也會占到返還結束");
    }

    @Test void remappingTeamGivesBackItsOldSpace() {
        assertEquals(Set.of(1, 9), leaving(false, false), "正常換頁中的隊：退休中的與這次要換掉的舊空間");
    }

    @Test void releasingTeamGivesBackEverything() {
        assertEquals(Set.of(1, 2, 9), leaving(true, false));
        assertEquals(Set.of(1, 2, 9), leaving(true, true), "已經在釋放的隊，不論是否故障都算");
    }

    /** 接到配置器：故障的隊占著的空間不算會歸還時，隊首被判放不下（不擋後面）；後面要一頁的隊現在就配得到。 */
    @Test void headBehindAFailedTeamDoesNotCountOnItsSpace() {
        var onePage = new net.minecraft.util.math.BlockBox(-672, -6, -3, 767, 0, 3);
        var twoPages = new net.minecraft.util.math.BlockBox(-672, -6, -3, 863, 0, 3);
        var small = new net.minecraft.util.math.BlockBox(0, 0, 0, 6, 6, 6);
        java.util.function.Predicate<net.minecraft.util.math.BlockBox> anywhere = box -> true;
        var allocator = new SlotAllocator();
        var failedTeam = allocator.reserve(onePage).orElseThrow();
        while (allocator.reserve(onePage).isPresent()) { }
        // 留一份一頁的位置，再補到跨兩頁的配不到。
        int last = -1;
        for (int slot = 0; slot < 64; slot++) if (allocator.fitsWhenIdle(Set.of(slot), List.of(onePage), anywhere) && slot != failedTeam.slotId()) last = slot;
        allocator.release(last);
        while (true) {
            var trial = allocator.reserve(twoPages);
            if (trial.isEmpty()) break;
            allocator.release(trial.get().slotId());
            allocator.reserve(small).orElseThrow();
        }
        var counted = new HashSet<Integer>(); IdleLeaving.add(counted, List.of(), List.of(failedTeam.slotId()), false, true, List.of());
        assertFalse(allocator.fitsWhenIdle(counted, List.of(twoPages), anywhere), "故障的隊不算會歸還：隊首放不下，不擋後面");
        assertTrue(allocator.fitsWhenIdle(Set.of(failedTeam.slotId()), List.of(twoPages), anywhere), "對照：把它當成會歸還的話會被判「只要等」（修正前的行為）");
        assertTrue(allocator.reserve(onePage).isPresent(), "後面只要一頁的隊現在就配得到");
    }
}
