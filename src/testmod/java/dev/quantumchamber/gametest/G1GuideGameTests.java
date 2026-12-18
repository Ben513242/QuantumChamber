package dev.quantumchamber.gametest;

import dev.quantumchamber.registry.ModItems;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.advancement.AdvancementEntry;
import net.minecraft.advancement.AdvancementFrame;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.LootTable;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.GameMode;

/**
 * G1 D1（V10）的 default run GameTest：新手指引的資料檔真的載得進伺服器，而且第一個成就會給手冊。
 * 防的是：成就或戰利品表 JSON 寫壞時，伺服器只在載入時 log 一行錯、成就整串消失，玩家什麼都看不到。
 * 不配置宇宙、不碰 catalog（default run 的 M4 boundary oracle）。每案獨立 batch，避免同 batch 平行案子的廣播混進來。
 * 成就 id 與 lang key 以字面值寫，不讀 production 常數。
 */
public final class G1GuideGameTests implements FabricGameTest {
    /** 指引成就的 id（{@code quantumchamber:guide/<name>}），由根往下依序，每個的 parent 是前一個。 */
    private static final List<String> STEPS = List.of("basics", "controller", "quantum_state", "first_crossing");
    private static final Identifier MANUAL_TABLE = Identifier.of("quantumchamber", "guide/manual");
    private static final String BOOK = "book.quantumchamber.manual.";
    private static final String ADVANCEMENT_ANNOUNCE = "chat.type.advancement.";

    /** 已載入的指引成就；沒載入（JSON 壞了、criterion 沒註冊或父成就不在）時丟 {@link IllegalStateException}，免得「沒達成」的斷言在成就根本不存在時成立。 */
    private static AdvancementEntry guide(MinecraftServer server, String name) {
        var entry = server.getAdvancementLoader().get(Identifier.of("quantumchamber", "guide/" + name));
        if (entry == null) throw new IllegalStateException("指引成就沒有載入：quantumchamber:guide/" + name);
        return entry;
    }

    private static boolean done(ServerPlayerEntity player, String name) {
        return player.getAdvancementTracker().getProgress(guide(player.getServer(), name)).isDone();
    }

    private static List<String> stepsDone(ServerPlayerEntity player) {
        return STEPS.stream().filter(name -> done(player, name)).toList();
    }

    /** 站到 template 裡、關重力：新建的玩家在世界出生點，書掉出來的位置在 template 裡比較好找。 */
    private static void stand(TestContext context, ServerPlayerEntity player) {
        player.changeGameMode(GameMode.SURVIVAL);
        player.setNoGravity(true);
        var at = context.getAbsolutePos(new BlockPos(7, 2, 7));
        player.teleport(context.getWorld(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0);
    }

    /** 這本書是不是手冊：書名是可翻譯的 key、作者是 QuantumChamber、10 頁依序是 prologue.1、prologue.2、page.1～page.8 的 key（描述寫成 {@code key()}）。 */
    private static String manualProblem(ItemStack book) {
        var name = book.get(DataComponentTypes.CUSTOM_NAME);
        if (name == null || !ExplorationGameTestSupport.describe(name).equals(BOOK + "title()")) return "書名不是可翻譯的 " + BOOK + "title：" + name;
        var content = book.get(DataComponentTypes.WRITTEN_BOOK_CONTENT);
        if (content == null) return "沒有 WRITTEN_BOOK_CONTENT";
        if (!content.author().equals("QuantumChamber")) return "作者不是 QuantumChamber：" + content.author();
        var pages = content.pages();
        var expected = List.of("prologue.1", "prologue.2", "page.1", "page.2", "page.3", "page.4", "page.5", "page.6", "page.7", "page.8");
        if (pages.size() != expected.size()) return "頁數不是 " + expected.size() + "：" + pages.size();
        for (int index = 0; index < expected.size(); index++) {
            var actual = ExplorationGameTestSupport.describe(pages.get(index).raw());
            if (!actual.equals(BOOK + expected.get(index) + "()")) return "第 " + (index + 1) + " 頁不是 " + BOOK + expected.get(index) + "：" + actual;
        }
        return null;
    }

    /**
     * V10 靜態：4 個成就都載進伺服器。parent 鏈 basics ← controller ← quantum_state ← first_crossing；只有根帶背景；每個都跳通知（{@code show_toast}）、
     * 不在聊天公告（{@code announce_to_chat}，1.21 預設是 true，所以資料檔要明寫 false）；標題與說明是各自的 lang key；根的獎勵是手冊戰利品表；戰利品表載得進來。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_guide_load")
    public void guide_advancements_and_manual_load(TestContext context) {
        var server = context.getWorld().getServer();
        for (int index = 0; index < STEPS.size(); index++) {
            var name = STEPS.get(index);
            var advancement = guide(server, name).value();
            boolean root = index == 0;
            var parent = root ? Optional.<Identifier>empty() : Optional.of(Identifier.of("quantumchamber", "guide/" + STEPS.get(index - 1)));
            var display = advancement.display();
            String key = "advancements.quantumchamber.guide." + name;
            context.assertTrue(advancement.parent().equals(parent), "GUIDE_PARENT：" + name + " parent=" + advancement.parent());
            context.assertTrue(display.isPresent(), "GUIDE_DISPLAY：" + name + " 沒有 display");
            var shown = display.get();
            context.assertTrue(shown.shouldShowToast() && !shown.shouldAnnounceToChat() && !shown.isHidden() && shown.getFrame() == AdvancementFrame.TASK,
                    "GUIDE_DISPLAY_FLAGS：" + name + " toast=" + shown.shouldShowToast() + " announce=" + shown.shouldAnnounceToChat() + " hidden=" + shown.isHidden() + " frame=" + shown.getFrame());
            context.assertTrue(shown.getBackground().isPresent() == root, "GUIDE_BACKGROUND：只有根帶背景：" + name + " background=" + shown.getBackground());
            context.assertTrue(ExplorationGameTestSupport.describe(shown.getTitle()).equals(key + ".title()")
                            && ExplorationGameTestSupport.describe(shown.getDescription()).equals(key + ".description()"),
                    "GUIDE_TEXT：" + name + " title=" + ExplorationGameTestSupport.describe(shown.getTitle()) + " description=" + ExplorationGameTestSupport.describe(shown.getDescription()));
            var loot = advancement.rewards().loot();
            context.assertTrue(root ? loot.equals(List.of(RegistryKey.of(RegistryKeys.LOOT_TABLE, MANUAL_TABLE))) : loot.isEmpty(), "GUIDE_REWARD：只有根給手冊：" + name + " loot=" + loot);
        }
        var table = server.getReloadableRegistries().getLootTable(RegistryKey.of(RegistryKeys.LOOT_TABLE, MANUAL_TABLE));
        context.assertTrue(table != LootTable.EMPTY, "GUIDE_LOOT_TABLE_MISSING：quantumchamber:guide/manual 沒有載入（找不到時原版回 LootTable.EMPTY）");
        context.complete();
    }

    /**
     * V10 自然觸發：玩家拿到自適應合金，下一個玩家 tick 觸發 {@code inventory_changed}（GameTest 放進背包之後要等一個 tick，前例 M9 配方書）：
     * 第 1 步完成、後面三步沒有；背包剛好 1 本手冊（{@code minecraft:written_book}，可翻譯的書名、10 頁依序是 prologue.1、prologue.2、page.1～page.8）；不在聊天公告。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_guide_root_gives_manual", tickLimit = 100)
    public void guide_root_gives_manual(TestContext context) {
        var world = context.getWorld();
        var hooks = new M2CorridorGameTests.TestHooks();
        ServerPlayerEntity player;
        ConnectedGameTestPlayer connection;
        try {
            connection = new ConnectedGameTestPlayer(world);
            hooks.add(connection::close);
            player = connection.player();
            stand(context, player);
            context.assertTrue(stepsDone(player).isEmpty(), "GUIDE_PRECONDITION：剛連線時沒有指引成就：" + stepsDone(player));
            context.assertTrue(player.getInventory().count(Items.WRITTEN_BOOK) == 0, "GUIDE_PRECONDITION：剛連線時背包沒有書");
            connection.drainOutbound(Object.class);
            player.getInventory().insertStack(new ItemStack(ModItems.ADAPTIVE_ALLOY));
        } catch (RuntimeException | Error failure) {
            hooks.releaseAfter(failure);
            throw failure;
        }
        var p = player;
        var c = connection;
        M5GameTestSupport.whenTicks(context, 1, 40, () -> done(p, "basics"), tick -> {
            context.assertTrue(stepsDone(p).equals(List.of("basics")), "GUIDE_STEPS：拿到合金只完成第 1 步：" + stepsDone(p));
            var books = new java.util.ArrayList<ItemStack>();
            for (var stack : p.getInventory().main) if (stack.isOf(Items.WRITTEN_BOOK)) books.add(stack);
            context.assertTrue(books.size() == 1 && books.get(0).getCount() == 1, "GUIDE_MANUAL_COUNT：背包要有 1 本手冊：" + books);
            var problem = manualProblem(books.get(0));
            context.assertTrue(problem == null, "GUIDE_MANUAL_CONTENT：" + problem);
            var announced = ExplorationGameTestSupport.chat(c).stream().filter(message -> message.startsWith(ADVANCEMENT_ANNOUNCE)).toList();
            context.assertTrue(announced.isEmpty(), "GUIDE_ANNOUNCED：第 1 步不在聊天公告：" + announced);
            hooks.release();
            context.complete();
        }, () -> "GUIDE_NOT_GRANTED：拿到合金之後第 1 步沒有完成（已完成 " + stepsDone(p) + "）", hooks);
    }

    /**
     * V10 背包滿：36 格塞滿，用 {@code advancement grant} 授予第 1 步。原版 {@code AdvancementRewards} 在背包放不下時把書丟在腳邊（拾取延遲是 0、擁有者是玩家），
     * 所以同一個 tick 讀腳邊的 {@link ItemEntity}：1 本手冊；背包裡沒有書、36 格原封不動。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_guide_manual_drops_when_full")
    public void guide_manual_drops_when_full(TestContext context) {
        var world = context.getWorld();
        var server = world.getServer();
        var connection = new ConnectedGameTestPlayer(world);
        try {
            var player = connection.player();
            stand(context, player);
            for (int slot = 0; slot < player.getInventory().main.size(); slot++) player.getInventory().setStack(slot, new ItemStack(Items.DIRT));
            context.assertTrue(done(player, "basics") == false, "GUIDE_PRECONDITION：第 1 步還沒完成");
            connection.drainOutbound(Object.class);
            // 用玩家名字指定：advancement 只接受玩家，UUID 選擇器會被當成可能含非玩家而拒絕。
            server.getCommandManager().executeWithPrefix(server.getCommandSource(),
                    "advancement grant " + player.getGameProfile().getName() + " only quantumchamber:guide/basics");
            context.assertTrue(done(player, "basics"), "GUIDE_GRANT_FAILED：advancement grant 沒有完成第 1 步");
            context.assertTrue(player.getInventory().count(Items.WRITTEN_BOOK) == 0, "GUIDE_FULL_INVENTORY：背包滿時書不在背包裡");
            for (var stack : player.getInventory().main) context.assertTrue(stack.isOf(Items.DIRT) && stack.getCount() == 1, "GUIDE_FULL_INVENTORY_CHANGED：36 格原封不動：" + stack);
            var drops = new java.util.ArrayList<ItemEntity>();
            for (var entity : world.getEntitiesByClass(ItemEntity.class, new Box(player.getBlockPos()).expand(3), any -> true)) {
                if (entity.getStack().isOf(Items.WRITTEN_BOOK)) drops.add(entity);
            }
            context.assertTrue(drops.size() == 1 && drops.get(0).getStack().getCount() == 1, "GUIDE_MANUAL_NOT_DROPPED：腳邊要有 1 本手冊：" + drops);
            var problem = manualProblem(drops.get(0).getStack());
            context.assertTrue(problem == null, "GUIDE_MANUAL_CONTENT：" + problem);
            drops.forEach(ItemEntity::discard);
            var announced = ExplorationGameTestSupport.chat(connection).stream().filter(message -> message.startsWith(ADVANCEMENT_ANNOUNCE)).toList();
            context.assertTrue(announced.isEmpty(), "GUIDE_ANNOUNCED：第 1 步不在聊天公告：" + announced);
        } finally {
            connection.close();
        }
        context.complete();
    }
}
