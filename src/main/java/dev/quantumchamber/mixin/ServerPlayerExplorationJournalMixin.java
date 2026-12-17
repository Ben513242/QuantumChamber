package dev.quantumchamber.mixin;

import dev.quantumchamber.exploration.ExplorationJournal;
import dev.quantumchamber.exploration.ExplorationJournalAccess;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** G2 spec 3.2：探險紀錄掛在玩家資料上，做法照 {@link ServerPlayerRecoveryCheckpointMixin}（讀寫保存原始 NBT、{@code copyFrom} 不論 alive 都帶過去、壞資料保留原樣）。 */
@Mixin(ServerPlayerEntity.class)
public abstract class ServerPlayerExplorationJournalMixin implements ExplorationJournalAccess {
    @Unique private NbtElement quantumchamber$rawExplorationJournal;

    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void quantumchamber$readJournal(NbtCompound nbt, CallbackInfo ci) {
        // 不在原生 load 裡 decode 或拋錯：壞資料只在使用時回報，原樣保留。
        NbtElement raw = nbt.get(ExplorationJournal.NBT_KEY);
        quantumchamber$rawExplorationJournal = raw == null ? null : raw.copy();
    }

    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void quantumchamber$writeJournal(NbtCompound nbt, CallbackInfo ci) {
        if (quantumchamber$rawExplorationJournal != null) nbt.put(ExplorationJournal.NBT_KEY, quantumchamber$rawExplorationJournal.copy());
    }

    @Inject(method = "copyFrom", at = @At("TAIL"))
    private void quantumchamber$copyJournal(ServerPlayerEntity oldPlayer, boolean alive, CallbackInfo ci) {
        quantumchamber$rawExplorationJournal = ((ExplorationJournalAccess) oldPlayer).quantumchamber$copyExplorationJournalRaw().orElse(null);
    }

    @Override public ExplorationJournal quantumchamber$getExplorationJournal() {
        if (quantumchamber$rawExplorationJournal == null) return ExplorationJournal.EMPTY;
        try {
            return ExplorationJournal.fromNbt(quantumchamber$rawExplorationJournal);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("探險紀錄損壞，保留原始資料", exception);
        }
    }

    @Override public void quantumchamber$setExplorationJournal(ExplorationJournal journal) {
        Objects.requireNonNull(journal, "journal");
        if (!((ServerPlayerEntity) (Object) this).getServer().isOnThread()) {
            throw new IllegalStateException("探險紀錄只能在伺服器執行緒修改");
        }
        quantumchamber$getExplorationJournal();
        quantumchamber$rawExplorationJournal = journal.toNbt();
    }

    @Override public Optional<NbtElement> quantumchamber$copyExplorationJournalRaw() {
        return Optional.ofNullable(quantumchamber$rawExplorationJournal).map(NbtElement::copy);
    }
}
