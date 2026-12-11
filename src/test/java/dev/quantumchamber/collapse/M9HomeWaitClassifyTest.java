package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 T9（spec 2.5 的 HOME 表、[D-28]、V08）：HOME 列 PREPARE 的等待類別（{@link HomeWait#classify}）。只用 {@code HomePassage} 已算出的結果：B 的核對
 * （{@code entryCheck}）、A 準備票是否 FULL（{@code leaseFull}）、是否在 HOME_CHECK_WAIT（{@code checkWaiting}）與 A 的核對（{@code checkRoot}；票沒有 FULL 時沒有核對，傳 null）。
 */
class M9HomeWaitClassifyTest {
    private static final Optional<WaitReason.Category> CONFIRMING = Optional.of(WaitReason.Category.CONFIRMING);
    private static final Optional<WaitReason.Category> ROOT = Optional.of(WaitReason.Category.ROOT);

    /** B 的核對不是 VALID（技術等待或 UNKNOWN）：一律 CONFIRMING，不論 A 準備票與 A 的核對。 */
    @Test
    void confirmingWhenEntryNotValid() {
        var checks = new ArrayList<Executable>();
        for (var entry : EntryStatus.values()) {
            if (entry == EntryStatus.VALID) continue;
            for (boolean full : new boolean[] {false, true})
                for (boolean checkWaiting : new boolean[] {false, true})
                    for (var root : roots()) {
                        if (!full && root != null) continue;
                        checks.add(() -> assertEquals(CONFIRMING, HomeWait.classify(entry, full, checkWaiting, root),
                                "B 的核對 " + entry + " full=" + full + " checkWaiting=" + checkWaiting + " root=" + root));
                    }
        }
        assertAll(checks);
    }

    /**
     * B 的核對是 VALID：A 準備票還沒 FULL、停在 HOME_CHECK_WAIT，或 A 的核對是 UNKNOWN（PREPARE 以 {@code requirePower=false} 核對，不會是 LOW；照 {@code HomePassage} 的
     * {@code case UNKNOWN, LOW} 一併算 ROOT）→ ROOT。票 FULL、A 的核對 READY 是提交 PASSAGE_READY（不是等待）；DISABLED 等是交 HomeClosure 收尾（不是等待）→ 沒有類別。
     */
    @Test
    void rootWhenTicketNotFullOrCheckWaitOrRootUnknown() {
        assertAll(
                () -> assertEquals(ROOT, HomeWait.classify(EntryStatus.VALID, false, false, null), "票還沒 FULL"),
                () -> assertEquals(ROOT, HomeWait.classify(EntryStatus.VALID, false, true, null), "HOME_CHECK_WAIT"),
                () -> assertEquals(ROOT, HomeWait.classify(EntryStatus.VALID, true, true, RootStatus.UNKNOWN), "FULL 之後核對 UNKNOWN、同 tick 進 HOME_CHECK_WAIT"),
                () -> assertEquals(ROOT, HomeWait.classify(EntryStatus.VALID, true, false, RootStatus.UNKNOWN), "FULL 之後核對 UNKNOWN"),
                () -> assertEquals(ROOT, HomeWait.classify(EntryStatus.VALID, true, false, RootStatus.LOW), "LOW 照 UNKNOWN"),
                () -> assertEquals(Optional.empty(), HomeWait.classify(EntryStatus.VALID, true, false, RootStatus.READY), "READY：提交，不是等待"),
                () -> assertEquals(Optional.empty(), HomeWait.classify(EntryStatus.VALID, true, false, RootStatus.DISABLED), "DISABLED：交收尾"),
                () -> assertEquals(Optional.empty(), HomeWait.classify(EntryStatus.VALID, true, false, RootStatus.INVALID_STRUCTURE), "INVALID_STRUCTURE：交收尾"),
                () -> assertEquals(Optional.empty(), HomeWait.classify(EntryStatus.VALID, true, false, RootStatus.DESTROYED), "DESTROYED：交收尾"),
                () -> assertEquals(Optional.empty(), HomeWait.classify(EntryStatus.VALID, true, false, RootStatus.IDENTITY_MISMATCH), "IDENTITY_MISMATCH：交收尾"));
    }

    private static RootStatus[] roots() {
        var all = Arrays.copyOf(RootStatus.values(), RootStatus.values().length + 1);
        all[all.length - 1] = null;
        return all;
    }
}
