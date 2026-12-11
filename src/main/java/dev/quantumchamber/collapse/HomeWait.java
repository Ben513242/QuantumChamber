package dev.quantumchamber.collapse;

import dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus;
import java.util.Objects;
import java.util.Optional;

/**
 * M9 T9（spec 2.5 的 HOME 表、[D-28]）：HOME 列 PREPARE 這個 tick 的等待類別（純函式）。只用 {@code HomePassage} 已算出的結果：B 的核對（{@code entryCheck}）、A 準備票是否
 * FULL（{@code leaseFull}）、是否在 HOME_CHECK_WAIT（{@code checkWaiting}）與 FULL 之後 A 的核對（{@code checkRoot(…, false)}；票沒有 FULL 時沒有核對，傳 null）。不讀
 * {@code HomeRootTickets}、{@code HomeRootFence}、{@code HomeClosure} 的狀態。
 */
final class HomeWait {
    private HomeWait() {}

    /**
     * B 的核對不是 VALID → CONFIRMING；B 的核對是 VALID，而 A 準備票還沒 FULL、停在 HOME_CHECK_WAIT，或 A 的核對是 UNKNOWN（PREPARE 以 {@code requirePower=false} 核對，
     * 照 {@code HomePassage} 的 {@code case UNKNOWN, LOW} 一併算）→ ROOT。其他（票 FULL 而 A 的核對 READY：提交 PASSAGE_READY；DISABLED 等：交 HomeClosure 收尾）不是等待。
     */
    static Optional<WaitReason.Category> classify(EntryStatus entry, boolean leaseFull, boolean checkWaiting, RootStatus root) {
        Objects.requireNonNull(entry, "entry");
        if (entry != EntryStatus.VALID) return Optional.of(WaitReason.Category.CONFIRMING);
        if (!leaseFull || checkWaiting || root == RootStatus.UNKNOWN || root == RootStatus.LOW) return Optional.of(WaitReason.Category.ROOT);
        return Optional.empty();
    }
}
