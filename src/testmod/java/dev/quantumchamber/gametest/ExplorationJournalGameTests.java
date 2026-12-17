package dev.quantumchamber.gametest;

import dev.quantumchamber.exploration.ExplorationJournal;
import dev.quantumchamber.exploration.ExplorationJournalAccess;
import dev.quantumchamber.exploration.ExplorationRecorder;
import dev.quantumchamber.universe.UniverseId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;

/**
 * G2 探險紀錄的 default run GameTest：紀錄掛在玩家資料上的 mixin（J1；spec 3.2、6.2「死亡重生」與 {@code writeNbt}／{@code readNbt} 往返），以及 recorder 觸發成就（J3；spec 3.6）。
 * 不配置宇宙、不碰 catalog（default run 的 M4 boundary oracle）。需要真跨越的部分在 M5 run（{@code M5UniversePassageGameTests}）與 M7 各段。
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

    /**
     * G2 J3（spec 3.6、6.2「重訪」）：直接對同一位玩家呼叫 recorder（宇宙不在 catalog；recorder 不讀 catalog，default run 不新增 catalog 列）。
     * <ol>
     * <li>成就樹照使用者裁示（甲，G2 note「J3 開工前的裁示」）：根 {@code journal}（分頁標題，不跳通知、不公告、帶背景）→ {@code another_world} →
     *     {@code safe_return}、{@code deja_vu}；三個成就都跳通知、公告。標題與說明都是各自的 lang key。</li>
     * <li>第一次到達：根與「另一個世界」；第二次到達同一個宇宙（不同 session）：再加「似曾相識」；回家：再加「平安回家」，四個都達成。</li>
     * <li>{@code /advancement revoke … from} 根之後，用同一 session 重放到達與回家：events 是空的、不觸發，四個都沒有達成。</li>
     * <li>對照：換新的 session 再到達與回家，四個又都達成（每次事件都觸發，收回之後下一次事件補發，spec 3.6）。這也證明上一步沒達成不是因為收回之後進度壞了。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "exploration_advancements")
    public void recorder_grants_each_advancement_on_its_event(TestContext context) {
        var server = context.getWorld().getServer();
        var connection = new ConnectedGameTestPlayer(context.getWorld());
        try {
            for (var name : ExplorationGameTestSupport.ADVANCEMENTS) {
                var advancement = ExplorationGameTestSupport.advancement(server, name).value();
                boolean root = name.equals("journal");
                var parent = switch (name) {
                    case "journal" -> Optional.<Identifier>empty();
                    case "another_world" -> Optional.of(Identifier.of("quantumchamber", "exploration/journal"));
                    default -> Optional.of(Identifier.of("quantumchamber", "exploration/another_world"));
                };
                var display = advancement.display();
                String key = "advancements.quantumchamber.exploration." + name;
                context.assertTrue(advancement.parent().equals(parent) && display.isPresent() && display.get().shouldShowToast() == !root
                        && display.get().shouldAnnounceToChat() == !root && display.get().getBackground().isPresent() == root
                        && ExplorationGameTestSupport.describe(display.get().getTitle()).equals(key + ".title()")
                        && ExplorationGameTestSupport.describe(display.get().getDescription()).equals(key + ".description()"),
                        "ADVANCEMENT_TREE：" + name + " parent=" + advancement.parent() + " toast=" + display.map(d -> d.shouldShowToast()) + " announce="
                                + display.map(d -> d.shouldAnnounceToChat()) + " background=" + display.flatMap(d -> d.getBackground()) + " title="
                                + display.map(d -> ExplorationGameTestSupport.describe(d.getTitle())) + " description=" + display.map(d -> ExplorationGameTestSupport.describe(d.getDescription())));
            }
            var player = connection.player();
            context.assertTrue(ExplorationGameTestSupport.advancementsDone(player).isEmpty(), "前提：剛連線時沒有探險成就：" + ExplorationGameTestSupport.advancementsDone(player));
            var universe = UniverseId.of(UUID.randomUUID());
            UUID first = UUID.randomUUID(), again = UUID.randomUUID(), home = UUID.randomUUID();

            ExplorationRecorder.universeArrival(player, first, universe, Optional.empty());
            var afterArrival = ExplorationGameTestSupport.advancementsDone(player);
            context.assertTrue(afterArrival.equals(List.of("journal", "another_world")), "ADVANCEMENT_ON_ARRIVAL：第一次到達只達成根與另一個世界：" + afterArrival);
            ExplorationRecorder.universeArrival(player, again, universe, Optional.empty());
            var afterRevisit = ExplorationGameTestSupport.advancementsDone(player);
            context.assertTrue(afterRevisit.equals(List.of("journal", "another_world", "deja_vu")), "ADVANCEMENT_ON_REVISIT：再次到達同一個宇宙才達成似曾相識：" + afterRevisit);
            ExplorationRecorder.homeReturn(player, home);
            var afterHome = ExplorationGameTestSupport.advancementsDone(player);
            context.assertTrue(afterHome.equals(ExplorationGameTestSupport.ADVANCEMENTS), "ADVANCEMENT_ON_HOME：回家之後四個都達成：" + afterHome);

            // 用玩家名字指定：advancement 只接受玩家，UUID 選擇器會被當成可能含非玩家而拒絕。
            server.getCommandManager().executeWithPrefix(server.getCommandSource(),
                    "advancement revoke " + player.getGameProfile().getName() + " from quantumchamber:exploration/journal");
            context.assertTrue(ExplorationGameTestSupport.advancementsDone(player).isEmpty(), "前提：revoke 之後四個都沒有達成：" + ExplorationGameTestSupport.advancementsDone(player));
            ExplorationRecorder.universeArrival(player, again, universe, Optional.empty());
            ExplorationRecorder.homeReturn(player, home);
            var afterReplay = ExplorationGameTestSupport.advancementsDone(player);
            context.assertTrue(afterReplay.isEmpty(), "ADVANCEMENT_ON_REPLAY：同一 session 重放不觸發：" + afterReplay);

            ExplorationRecorder.universeArrival(player, UUID.randomUUID(), universe, Optional.empty());
            ExplorationRecorder.homeReturn(player, UUID.randomUUID());
            var afterNewSessions = ExplorationGameTestSupport.advancementsDone(player);
            context.assertTrue(afterNewSessions.equals(ExplorationGameTestSupport.ADVANCEMENTS), "ADVANCEMENT_NOT_REGRANTED：收回之後新的到達與回家補發：" + afterNewSessions);
        } finally {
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
