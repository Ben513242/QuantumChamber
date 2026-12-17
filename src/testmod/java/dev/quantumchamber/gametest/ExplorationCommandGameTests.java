package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.ExplorationGameTestSupport.chat;
import static dev.quantumchamber.gametest.ExplorationGameTestSupport.j;
import static dev.quantumchamber.gametest.ExplorationGameTestSupport.journal;
import static dev.quantumchamber.gametest.ExplorationGameTestSupport.journalMessages;
import static dev.quantumchamber.gametest.ExplorationGameTestSupport.journalOf;

import dev.quantumchamber.exploration.ExplorationJournal;
import dev.quantumchamber.exploration.ExplorationJournal.HomeEntry;
import dev.quantumchamber.exploration.ExplorationJournal.UniverseEntry;
import dev.quantumchamber.exploration.ExplorationJournalAccess;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;

/**
 * G2 J2 的 default run GameTest：{@code /quantumchamber journal} 不需要 catalog 列的部分（spec 3.5、6.2「指令」）。default run 不能新增 catalog 列（M4 boundary oracle），
 * 所以這裡的宇宙都不在 catalog（顯示「已不在宇宙目錄中」）；代號、目前位置、取名與備註的成功路徑在 M5 run 的到期案。每案獨立 batch，避免同 batch 平行案子的廣播混進來。
 */
public final class ExplorationCommandGameTests implements FabricGameTest {
    private static final String HOME_WORLD = j("place.home_world"), UNCATALOGED = j("uncataloged");

    private static void set(ServerPlayerEntity player, ExplorationJournal journal) {
        ((ExplorationJournalAccess) player).quantumchamber$setExplorationJournal(journal);
    }

    /** 一筆不在 catalog 的宇宙。 */
    private static ExplorationJournal oneUncataloged() {
        return ExplorationJournal.EMPTY.recordArrival(UUID.randomUUID(), UUID.randomUUID(), ExplorationJournal.FROM_ROOT, 100, 1).journal();
    }

    /** spec 3.5：permission level 0 的玩家可以查看；沒有紀錄時回「你還沒有到過任何平行宇宙」。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "exploration_command_empty")
    public void journal_command_shows_empty_to_a_level_0_player(TestContext context) {
        var connection = new ConnectedGameTestPlayer(context.getWorld());
        try {
            context.assertTrue(!connection.player().hasPermissionLevel(1), "JOURNAL_PLAYER_NOT_LEVEL_0：測試玩家必須是 permission level 0");
            var replies = journal(connection, "");
            context.assertTrue(replies.equals(List.of(j("empty"))), "JOURNAL_EMPTY：空紀錄回 empty：" + replies);
        } finally {
            connection.close();
        }
        context.complete();
    }

    /**
     * spec 3.5、第 4 節：最近抵達的在前，一頁 8 筆；開頭是 header 與目前位置，接著各筆，有回家就一行回家，最後是頁碼；頁碼超過範圍時回最後一頁。宇宙都不在 catalog，代號與
     * 出發地（不是 ROOT 的）都顯示「已不在宇宙目錄中」，ROOT 顯示「原本世界」。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "exploration_command_pages")
    public void journal_command_pages_newest_first(TestContext context) {
        var connection = new ConnectedGameTestPlayer(context.getWorld());
        try {
            // 第 i 筆：最近抵達 i*100（排序欄位）；初次抵達、到過幾次、最近第幾天都是 other(i)，和 i 的順序無關；偶數從原本世界出發。插入順序打亂，驗排序。
            // 改用 lastArrival 以外的欄位（不論由大到小或由小到大）、或保持插入順序，第 1 頁的順序都會不同（J2 審查 m1）。
            var entries = new ArrayList<UniverseEntry>();
            for (int i : new int[] {5, 1, 9, 3, 7, 2, 8, 4, 6}) {
                entries.add(new UniverseEntry(UUID.randomUUID(), other(i), i * 100L, 1, other(i), other(i), UUID.randomUUID(),
                        i % 2 == 0 ? ExplorationJournal.FROM_ROOT : UUID.randomUUID().toString(), Optional.empty(), Optional.empty()));
            }
            set(connection.player(), new ExplorationJournal(entries, Optional.of(new HomeEntry(2, 50, 60, 1, 3, UUID.randomUUID()))));
            var head = List.of(j("header", 9, 2), j("location", HOME_WORLD));
            var first = new ArrayList<>(head);
            for (int i = 9; i >= 2; i--) first.add(entry(i));
            first.add(j("home", 2, 3));
            first.add(j("page", 1, 2));
            var second = new ArrayList<>(head);
            second.add(entry(1));
            second.add(j("home", 2, 3));
            second.add(j("page", 2, 2));
            var pageOne = journal(connection, "");
            var pageTwo = journal(connection, "2");
            var beyond = journal(connection, "5");
            context.assertTrue(pageOne.equals(first), "JOURNAL_PAGE_ONE：第 1 頁 8 筆、由新到舊：" + pageOne);
            context.assertTrue(pageTwo.equals(second), "JOURNAL_PAGE_TWO：第 2 頁 1 筆：" + pageTwo);
            context.assertTrue(beyond.equals(second), "JOURNAL_PAGE_CLAMPED：超過範圍回最後一頁：" + beyond);
        } finally {
            connection.close();
        }
        context.complete();
    }

    private static String entry(int i) {
        return j("entry", UNCATALOGED, other(i), 1, other(i), i % 2 == 0 ? HOME_WORLD : UNCATALOGED);
    }

    /** 1～9 的打散排列（i＝1…9 → 6、2、7、3、8、4、9、5、1）：既不和 i 同向、也不反向，用來填排序欄位以外的數值欄位。 */
    private static int other(int i) {
        return i * 5 % 9 + 1;
    }

    /** spec 3.5、第 4 節：代號不在自己的紀錄裡（或解析不到）回「你的紀錄裡沒有 %s」，紀錄不變。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "exploration_command_not_found")
    public void journal_command_reports_codes_not_in_the_journal(TestContext context) {
        var connection = new ConnectedGameTestPlayer(context.getWorld());
        try {
            var journal = oneUncataloged();
            set(connection.player(), journal);
            var byCode = journal(connection, "name U-1 北方");
            var byNumber = journal(connection, "note 1 有村莊");
            var unknown = journal(connection, "name u-999999");
            context.assertTrue(byCode.equals(List.of(j("not_found", "U-1"))) && byNumber.equals(List.of(j("not_found", "1")))
                    && unknown.equals(List.of(j("not_found", "u-999999"))), "JOURNAL_NOT_FOUND：" + byCode + " " + byNumber + " " + unknown);
            context.assertTrue(journalOf(connection.player()).equals(journal), "JOURNAL_CHANGED_BY_NOT_FOUND：紀錄不變");
        } finally {
            connection.close();
        }
        context.complete();
    }

    /** spec 3.2、第 4 節：名字超過 24 個字、含 §、備註超過 100 個字都回「字太長或不合法」，紀錄不變。字元規則在解析代號之前檢查，所以不需要 catalog。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "exploration_command_invalid_text")
    public void journal_command_rejects_invalid_text(TestContext context) {
        var connection = new ConnectedGameTestPlayer(context.getWorld());
        try {
            var journal = oneUncataloged();
            set(connection.player(), journal);
            var tooLong = journal(connection, "name U-1 " + "量".repeat(ExplorationJournal.MAX_NAME + 1));
            var formatting = journal(connection, "name U-1 北§c方");
            var noteTooLong = journal(connection, "note U-1 " + "x".repeat(ExplorationJournal.MAX_NOTE + 1));
            var invalid = List.of(j("invalid_text"));
            context.assertTrue(tooLong.equals(invalid) && formatting.equals(invalid) && noteTooLong.equals(invalid),
                    "JOURNAL_INVALID_TEXT：" + tooLong + " " + formatting + " " + noteTooLong);
            context.assertTrue(journalOf(connection.player()).equals(journal), "JOURNAL_CHANGED_BY_INVALID_TEXT：紀錄不變");
        } finally {
            connection.close();
        }
        context.complete();
    }

    /** spec 3.5、第 4 節：紀錄損壞時，查看與編輯（字不合法也一樣）都回「探險紀錄資料損壞」，原始 NBT 不變（不提供自助重設）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "exploration_command_corrupt")
    public void journal_command_reports_corrupt_and_keeps_the_raw_data(TestContext context) {
        var connection = new ConnectedGameTestPlayer(context.getWorld());
        try {
            var raw = new NbtCompound();
            raw.putInt("SchemaVersion", 99);
            ExplorationGameTestSupport.injectRawJournal(connection.player(), raw);
            var corrupt = List.of(j("corrupt"));
            var view = journal(connection, "");
            var name = journal(connection, "name U-1 北方");
            var note = journal(connection, "note U-1");
            var invalidText = journal(connection, "name U-1 北§c方");
            context.assertTrue(view.equals(corrupt) && name.equals(corrupt) && note.equals(corrupt) && invalidText.equals(corrupt),
                    "JOURNAL_CORRUPT：損壞優先於字元規則：" + view + " " + name + " " + note + " " + invalidText);
            var kept = ((ExplorationJournalAccess) connection.player()).quantumchamber$copyExplorationJournalRaw();
            context.assertTrue(kept.equals(Optional.of(raw)), "JOURNAL_RAW_CHANGED：原始 NBT 不變：" + kept);
        } finally {
            connection.close();
        }
        context.complete();
    }

    /**
     * spec 3.5「只限玩家本人」：op 以 {@code /execute as <別人>} 查看時，執行者收到「只限本人」、對方什麼都沒收到；非玩家的輸出對象（指令方塊、主控台的 {@code /execute as}）
     * 也被拒，對方的紀錄不變；主控台直接執行也被拒。對照：本人查看照常列出。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "exploration_command_owner_only")
    public void journal_command_is_owner_only(TestContext context) {
        var server = context.getWorld().getServer();
        var commands = server.getCommandManager();
        var operator = new ConnectedGameTestPlayer(context.getWorld());
        var owner = new ConnectedGameTestPlayer(context.getWorld());
        try {
            var journal = oneUncataloged();
            set(owner.player(), journal);
            var own = journal(owner, "");
            context.assertTrue(!own.isEmpty() && own.getFirst().equals(j("header", 1, 0)), "JOURNAL_OWNER_CONTROL：本人查看照常列出：" + own);

            chat(operator);
            chat(owner);
            commands.executeWithPrefix(operator.player().getCommandSource().withLevel(2), "execute as " + owner.player().getUuidAsString() + " run quantumchamber journal");
            var toOperator = journalMessages(operator);
            var toOwner = journalMessages(owner);
            context.assertTrue(toOperator.equals(List.of(j("owner_only"))) && toOwner.isEmpty(),
                    "JOURNAL_EXECUTE_AS：執行者只收到只限本人、對方沒有收到：" + toOperator + " " + toOwner);

            var block = new ExplorationGameTestSupport.CapturedOutput();
            commands.executeWithPrefix(server.getCommandSource().withOutput(block), "execute as " + owner.player().getUuidAsString() + " run quantumchamber journal name U-1 x");
            var ownerAfter = journalMessages(owner);
            context.assertTrue(block.messages().equals(List.of(j("owner_only"))) && ownerAfter.isEmpty() && journalOf(owner.player()).equals(journal),
                    "JOURNAL_NON_PLAYER_OUTPUT：非玩家輸出對象被拒、紀錄不變：" + block.messages() + " " + ownerAfter);

            var console = new ExplorationGameTestSupport.CapturedOutput();
            commands.executeWithPrefix(server.getCommandSource().withOutput(console), "quantumchamber journal");
            context.assertTrue(console.messages().equals(List.of(j("owner_only"))), "JOURNAL_CONSOLE：主控台被拒：" + console.messages());
        } finally {
            operator.close();
            owner.close();
        }
        context.complete();
    }

    /**
     * spec 3.5「回覆不廣播」：op O 在線時，P 查看與一次失敗的取名之後，O 沒有收到 {@code chat.type.admin}。對照：P 執行會廣播的原版指令（{@code experience add @s 0 points}，
     * {@code sendFeedback(…, true)}）時 O 收得到，證明這個觀察方式看得到廣播。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "exploration_command_no_broadcast")
    public void journal_command_replies_are_not_broadcast_to_ops(TestContext context) {
        var server = context.getWorld().getServer();
        var manager = server.getPlayerManager();
        var player = new ConnectedGameTestPlayer(context.getWorld());
        var op = new ConnectedGameTestPlayer(context.getWorld());
        manager.addToOperators(op.player().getGameProfile());
        try {
            chat(op);
            var view = journal(player, "");
            var failed = journal(player, "name U-1 北方");
            var toOp = chat(op);
            context.assertTrue(view.equals(List.of(j("empty"))) && failed.equals(List.of(j("not_found", "U-1"))), "JOURNAL_REPLIES：" + view + " " + failed);
            context.assertTrue(toOp.stream().noneMatch(message -> message.startsWith("chat.type.admin(")), "JOURNAL_BROADCAST：op 收到了廣播：" + toOp);

            server.getCommandManager().executeWithPrefix(player.player().getCommandSource().withLevel(2), "experience add @s 0 points");
            var control = chat(op);
            context.assertTrue(control.stream().anyMatch(message -> message.startsWith("chat.type.admin(")), "JOURNAL_BROADCAST_CONTROL：會廣播的指令 op 收得到：" + control);
        } finally {
            manager.removeFromOperators(op.player().getGameProfile());
            player.close();
            op.close();
        }
        context.complete();
    }
}
