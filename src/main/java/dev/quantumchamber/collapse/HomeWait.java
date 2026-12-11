package dev.quantumchamber.collapse;

import dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus;
import java.util.Optional;

/** M9 T9 RED 骨架：HOME 列 PREPARE 的等待類別（GREEN 時補上）。 */
final class HomeWait {
    private HomeWait() {}

    static Optional<WaitReason.Category> classify(EntryStatus entry, boolean leaseFull, boolean checkWaiting, RootStatus root) { return Optional.empty(); }
}
