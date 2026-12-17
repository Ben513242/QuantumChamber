package dev.quantumchamber.gametest;

import com.mojang.authlib.GameProfile;
import dev.quantumchamber.exploration.ExplorationJournal;
import dev.quantumchamber.exploration.ExplorationJournalAccess;
import java.io.IOException;
import java.nio.file.Files;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.WorldSavePath;

/** G2 探險紀錄的 GameTest 小工具（J1）：讀磁碟上的玩家檔、讀記憶體中的紀錄，以及只給損壞案用的原始 NBT 注入。 */
final class ExplorationGameTestSupport {
    private ExplorationGameTestSupport() { }

    /** 磁碟上的 {@code playerdata/<id>.dat}（spec 6.2「落盤」的讀法）；檔案不存在回 null。 */
    static NbtCompound readPlayerFile(MinecraftServer server, UUID id) {
        var file = server.getSavePath(WorldSavePath.PLAYERDATA).resolve(id + ".dat");
        if (!Files.exists(file)) return null;
        try {
            return NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes());
        } catch (IOException failure) {
            throw new IllegalStateException("讀不到玩家檔：" + file, failure);
        }
    }

    /** 玩家檔裡的紀錄：沒有 key 回 EMPTY；損壞時丟 {@link IllegalArgumentException}。 */
    static ExplorationJournal journalIn(NbtCompound playerFile) {
        var raw = playerFile.get(ExplorationJournal.NBT_KEY);
        return raw == null ? ExplorationJournal.EMPTY : ExplorationJournal.fromNbt(raw);
    }

    /** 記憶體中的紀錄（經正式的 access 介面）；損壞時丟 {@link IllegalStateException}。 */
    static ExplorationJournal journalOf(ServerPlayerEntity player) {
        return ((ExplorationJournalAccess) player).quantumchamber$getExplorationJournal();
    }

    /** 記憶體中的紀錄有 {@code universe} 那一筆，而且到過 {@code arrivals} 次。 */
    static boolean hasUniverse(ExplorationJournal journal, UUID universe, int arrivals) {
        return journal.find(universe).filter(entry -> entry.arrivals() == arrivals).isPresent();
    }

    /** 記憶體中的紀錄是壞的（getter 丟 {@link IllegalStateException}）。 */
    static boolean corrupt(ServerPlayerEntity player) {
        try {
            journalOf(player);
            return false;
        } catch (IllegalStateException expected) {
            return true;
        }
    }

    /**
     * 只給損壞案用：把原始 NBT 塞進玩家資料（{@code writeNbt} → 換掉 key → {@code readNbt}），並確認前後位置相同。正式程式沒有寫入原始 NBT 的入口。
     * 對活玩家 {@code readNbt} 會重建背包、效果與 Brain，所以要在 fixture 建好玩家、還沒入艙與開 session 之前注入。
     */
    static void injectRawJournal(ServerPlayerEntity player, NbtElement raw) {
        var before = player.getPos();
        var nbt = player.writeNbt(new NbtCompound());
        nbt.put(ExplorationJournal.NBT_KEY, raw.copy());
        player.readNbt(nbt);
        if (!player.getPos().equals(before)) throw new IllegalStateException("注入原始紀錄之後玩家位置改變：" + before + " → " + player.getPos());
    }

    /** 沒有連線、不在世界裡的玩家實體（新的 UUID；比照 {@code M2CorridorGameTests.disconnected}）。只用來驗 mixin 的 NBT 讀寫。 */
    static ServerPlayerEntity detached(ServerWorld world) {
        var uuid = UUID.randomUUID();
        var data = ConnectedClientData.createDefault(new GameProfile(uuid, "g2-" + uuid.toString().substring(0, 8)), false);
        return new ServerPlayerEntity(world.getServer(), world, data.gameProfile(), data.syncedOptions());
    }
}
