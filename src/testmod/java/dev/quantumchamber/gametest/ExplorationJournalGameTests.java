package dev.quantumchamber.gametest;

import dev.quantumchamber.exploration.ExplorationJournal;
import dev.quantumchamber.exploration.ExplorationJournalAccess;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;

/**
 * G2 探險紀錄（J1）的 default run GameTest：紀錄掛在玩家資料上的 mixin（spec 3.2、6.2「死亡重生」與 {@code writeNbt}／{@code readNbt} 往返）。不配置宇宙、不碰 catalog
 * （default run 的 M4 boundary oracle）。需要真跨越的部分在 M5 run（{@code M5UniversePassageGameTests}）與 M7 各段。
 */
public final class ExplorationJournalGameTests implements FabricGameTest {
    private static ExplorationJournal sample() {
        return ExplorationJournal.EMPTY.recordArrival(UUID.randomUUID(), UUID.randomUUID(), ExplorationJournal.FROM_ROOT, 120, 1).journal()
                .recordHome(UUID.randomUUID(), 240, 1).journal()
                .recordArrival(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID().toString(), 360, 2).journal();
    }

    /**
     * spec 6.2「死亡重生（{@code copyFrom} 的 {@code alive=false}）之後紀錄還在」：真玩家先 set 一份紀錄，原生 {@code respawnPlayer(…, false, KILLED)} 之後新實體的紀錄相等；
     * 再 {@code respawnPlayer(…, true, CHANGED_DIMENSION)}（離開終界的路徑，前例 {@code M7HomeSelectGameTests.replacePlayer}）之後仍相等。收尾照
     * {@code M6UniverseRespawnGameTests} 的做法手動移除新實體。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "exploration_respawn")
    public void journal_survives_death_respawn(TestContext context) {
        var manager = context.getWorld().getServer().getPlayerManager();
        var connection = new ConnectedGameTestPlayer(context.getWorld());
        ServerPlayerEntity current = connection.player();
        try {
            var journal = sample();
            ((ExplorationJournalAccess) current).quantumchamber$setExplorationJournal(journal);
            var dead = manager.respawnPlayer(current, false, Entity.RemovalReason.KILLED);
            dead.networkHandler.player = dead;
            var died = current;
            current = dead;
            context.assertTrue(dead != died && ExplorationGameTestSupport.journalOf(dead).equals(journal), "JOURNAL_LOST_ON_DEATH：死亡重生之後紀錄相等："
                    + ExplorationGameTestSupport.journalOf(dead));
            var leftEnd = manager.respawnPlayer(dead, true, Entity.RemovalReason.CHANGED_DIMENSION);
            leftEnd.networkHandler.player = leftEnd;
            current = leftEnd;
            context.assertTrue(leftEnd != dead && ExplorationGameTestSupport.journalOf(leftEnd).equals(journal), "JOURNAL_LOST_ON_END_EXIT：離開終界的複製之後紀錄相等："
                    + ExplorationGameTestSupport.journalOf(leftEnd));
        } finally {
            // respawnPlayer 建立同 UUID 的新實體；原 close() 只移除原本那一個，這裡先移除新的，close() 只釋放 channel。
            if (current != connection.player() && manager.getPlayer(current.getUuid()) == current) manager.remove(current);
            connection.close();
        }
        context.complete();
    }

    /** 只驗 mixin 的讀寫：沒有紀錄時不寫 key；set 之後 {@code writeNbt} → 新的玩家實體 {@code readNbt} → 紀錄相等。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "exploration_player_nbt")
    public void journal_round_trips_through_player_nbt(TestContext context) {
        var world = context.getWorld();
        var source = ExplorationGameTestSupport.detached(world);
        context.assertTrue(ExplorationGameTestSupport.journalOf(source).equals(ExplorationJournal.EMPTY)
                && !source.writeNbt(new NbtCompound()).contains(ExplorationJournal.NBT_KEY), "JOURNAL_KEY_WITHOUT_DATA：沒有紀錄時是 EMPTY、不寫 key");
        var journal = sample();
        ((ExplorationJournalAccess) source).quantumchamber$setExplorationJournal(journal);
        var encoded = source.writeNbt(new NbtCompound());
        context.assertTrue(encoded.contains(ExplorationJournal.NBT_KEY, NbtCompound.COMPOUND_TYPE)
                && ExplorationJournal.fromNbt(encoded.get(ExplorationJournal.NBT_KEY)).equals(journal), "JOURNAL_NOT_WRITTEN：玩家 NBT 帶著紀錄：" + encoded.get(ExplorationJournal.NBT_KEY));
        var target = ExplorationGameTestSupport.detached(world);
        target.readNbt(encoded);
        context.assertTrue(ExplorationGameTestSupport.journalOf(target).equals(journal)
                && ((ExplorationJournalAccess) target).quantumchamber$copyExplorationJournalRaw().equals(Optional.of(encoded.get(ExplorationJournal.NBT_KEY))),
                "JOURNAL_NOT_READ：新的玩家實體讀回相同的紀錄：" + ((ExplorationJournalAccess) target).quantumchamber$copyExplorationJournalRaw());
        context.complete();
    }
}
