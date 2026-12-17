package dev.quantumchamber.exploration;

import java.util.Optional;
import net.minecraft.nbt.NbtElement;

/**
 * 掛在 {@code ServerPlayerEntity} 上的探險紀錄（G2 spec 3.1、3.2；mixin {@code ServerPlayerExplorationJournalMixin}，比照 {@code ServerPlayerRecoveryCheckpointMixin}）。
 * 原始 NBT 在玩家存檔的 read／write 與 {@code copyFrom}（死亡重生、離開終界）都原樣保留；壞資料不覆寫。
 */
public interface ExplorationJournalAccess {
    /** 沒有 key 回 {@link ExplorationJournal#EMPTY}；損壞丟 {@link IllegalStateException}（保留原始 NBT）。 */
    ExplorationJournal quantumchamber$getExplorationJournal();

    /** 只在 server thread；先讀一次，損壞時拒絕覆寫（丟 {@link IllegalStateException}）。 */
    void quantumchamber$setExplorationJournal(ExplorationJournal journal);

    /** 原始 NBT 的複本（可能是壞的）；沒有 key 時是 empty。 */
    Optional<NbtElement> quantumchamber$copyExplorationJournalRaw();
}
