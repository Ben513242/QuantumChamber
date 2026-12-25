package dev.quantumchamber.gametest;

import com.mojang.authlib.GameProfile;
import dev.quantumchamber.exploration.ExplorationJournal;
import dev.quantumchamber.exploration.ExplorationJournalAccess;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.advancement.AdvancementEntry;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandOutput;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.PlainTextContent;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * G2 探險紀錄的 GameTest 小工具：讀磁碟上的玩家檔、讀記憶體中的紀錄、只給損壞案用的原始 NBT 注入（J1），執行 {@code /quantumchamber journal} 並讀回覆（J2），以及讀探險成就的
 * 進度（J3）。
 */
final class ExplorationGameTestSupport {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber-testmod");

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

    // ---------------------------------------------------------------- J3：成就

    /** 探險成就的 id（{@code quantumchamber:exploration/<name>}）：根 {@code journal}、{@code another_world}、{@code safe_return}、{@code deja_vu}。測試以字面值寫，不讀 production 常數。 */
    static final List<String> ADVANCEMENTS = List.of("journal", "another_world", "safe_return", "deja_vu");

    /** 已載入的探險成就；沒有載入（JSON 壞了、criterion 沒註冊或父成就不在）時丟 {@link IllegalStateException}，免得「沒達成」的斷言在成就根本不存在時成立。 */
    static AdvancementEntry advancement(MinecraftServer server, String name) {
        var entry = server.getAdvancementLoader().get(Identifier.of("quantumchamber", "exploration/" + name));
        if (entry == null) throw new IllegalStateException("探險成就沒有載入：quantumchamber:exploration/" + name);
        return entry;
    }

    /** {@code player} 已達成探險成就 {@code name}。 */
    static boolean advancementDone(ServerPlayerEntity player, String name) {
        return player.getAdvancementTracker().getProgress(advancement(player.getServer(), name)).isDone();
    }

    /** {@code player} 已達成的探險成就（依 {@link #ADVANCEMENTS} 的順序），供斷言與失敗訊息用。 */
    static List<String> advancementsDone(ServerPlayerEntity player) {
        return ADVANCEMENTS.stream().filter(name -> advancementDone(player, name)).toList();
    }

    // ---------------------------------------------------------------- J2：/quantumchamber journal 的回覆

    /** 探險紀錄訊息的翻譯 key 前綴（spec 第 4 節）。測試以字面值比對，不讀 production 常數。 */
    static final String JOURNAL = "message.quantumchamber.journal.";

    /** 預期的一則訊息描述：{@code message.quantumchamber.journal.<key>(參數,…)}，格式同 {@link #describe}。 */
    static String j(String key, Object... args) {
        var out = new StringBuilder(JOURNAL).append(key).append('(');
        for (int i = 0; i < args.length; i++) out.append(i == 0 ? "" : ",").append(args[i]);
        return out.append(')').toString();
    }

    /**
     * 一則訊息的描述：翻譯訊息寫成 {@code key(參數,…)}（參數是 Text 時遞迴描述，其他照 {@code String.valueOf}），文字訊息寫原文，之後接 siblings 的描述。
     * {@code sendError} 把訊息包成 {@code Text.empty().append(msg).formatted(RED)}，key 在 siblings 裡，這樣也走得到。
     */
    static String describe(Text text) {
        var out = new StringBuilder();
        if (text.getContent() instanceof TranslatableTextContent translatable) {
            out.append(translatable.getKey()).append('(');
            var args = translatable.getArgs();
            for (int i = 0; i < args.length; i++) out.append(i == 0 ? "" : ",").append(args[i] instanceof Text arg ? describe(arg) : String.valueOf(args[i]));
            out.append(')');
        } else if (text.getContent() instanceof PlainTextContent plain) out.append(plain.string());
        for (var sibling : text.getSiblings()) out.append(describe(sibling));
        return out.toString();
    }

    /** 讀掉這個連線已送出的全部封包，回傳其中的聊天訊息（不含 actionbar）的描述，依送出順序。 */
    static List<String> chat(ConnectedGameTestPlayer connection) {
        return connection.drainOutbound(GameMessageS2CPacket.class).stream().filter(message -> !message.overlay()).map(message -> describe(message.content())).toList();
    }

    /** {@link #chat} 裡的探險紀錄訊息（key 以 {@link #JOURNAL} 開頭）；加入訊息、成就公告等其他聊天訊息不算。 */
    static List<String> journalMessages(ConnectedGameTestPlayer connection) {
        return chat(connection).stream().filter(message -> message.startsWith(JOURNAL)).toList();
    }

    /** 玩家自己（{@code player.getCommandSource()}）執行 {@code /quantumchamber journal <arguments>}，回傳這次收到的探險紀錄訊息。先讀掉之前的封包。 */
    static List<String> journal(ConnectedGameTestPlayer connection, String arguments) {
        connection.drainOutbound(Object.class);
        var player = connection.player();
        player.getServer().getCommandManager().executeWithPrefix(player.getCommandSource(), ("quantumchamber journal " + arguments).strip());
        return journalMessages(connection);
    }

    /**
     * J2 的 M5 段（spec 3.4、3.5、第 4 節；需要 catalog 列，所以在 M5 run）：{@code connection} 的玩家剛從原本世界跨越到 catalog 裡的宇宙 {@code universe}，紀錄恰一筆、
     * 沒有回家。依序查看、取名（{@code U-<n>}）、查看、清除名字（小寫 {@code u-<n>}）、寫備註（純數字 {@code <n>}）、查看、清除備註，回傳每一步的 witness（回覆的 key 與參數都對，
     * 記憶體中的紀錄也跟著變）。代號照 spec 由 {@code allocationOrdinal}＋1 算。實際回覆記一行 INFO，供失敗時對照。
     */
    static Map<String, Boolean> journalCommandWalkthrough(ConnectedGameTestPlayer connection, UUID universe, long allocationOrdinal) {
        var witness = new LinkedHashMap<String, Boolean>();
        var player = connection.player();
        var entry = journalOf(player).find(universe);
        if (entry.isEmpty()) {
            witness.put("journalCommandHasTheArrival", false);
            return witness;
        }
        long n = allocationOrdinal + 1;
        String code = "U-" + n, name = "北方 冰原", note = "有村莊與沙漠神殿";
        String header = j("header", 1, 0), location = j("location", code), page = j("page", 1, 1), from = j("place.home_world");
        // 1.7.0 S1：catalog 裡的宇宙，每一列後面有「[指定]」。這裡的宇宙是 schema 1，沒有記種類，只有代號（1.8.0 S4；有種類的在 M6ChosenDoorGameTests）。
        String button = " " + j("target_button"), plain = j("entry", code, 1, entry.get().firstDay(), entry.get().lastDay(), from) + button;
        var replies = new ArrayList<List<String>>();
        Function<String, List<String>> run = arguments -> {
            var reply = journal(connection, arguments);
            replies.add(reply);
            return reply;
        };
        witness.put("journalListsTheCodeAndTheLocation", run.apply("").equals(List.of(header, location, plain, page)));
        witness.put("journalNamesByCode", run.apply("name " + code + " " + name).equals(List.of(j("named", code, name)))
                && journalOf(player).find(universe).flatMap(ExplorationJournal.UniverseEntry::name).equals(Optional.of(name)));
        witness.put("journalListsTheName", run.apply("").equals(List.of(header, location,
                j("entry_named", code, name, 1, entry.get().firstDay(), entry.get().lastDay(), from) + button, page)));
        witness.put("journalClearsTheNameByLowerCaseCode", run.apply("name u-" + n).equals(List.of(j("name_cleared", code)))
                && journalOf(player).find(universe).flatMap(ExplorationJournal.UniverseEntry::name).isEmpty());
        witness.put("journalNotesByNumber", run.apply("note " + n + " " + note).equals(List.of(j("noted", code)))
                && journalOf(player).find(universe).flatMap(ExplorationJournal.UniverseEntry::note).equals(Optional.of(note)));
        witness.put("journalListsTheNote", run.apply("").equals(List.of(header, location, plain, j("note", note), page)));
        witness.put("journalClearsTheNote", run.apply("note " + code).equals(List.of(j("note_cleared", code)))
                && journalOf(player).find(universe).flatMap(ExplorationJournal.UniverseEntry::note).isEmpty());
        LOGGER.info("G2_JOURNAL_COMMAND code={} replies={}", code, replies);
        return witness;
    }

    /** 收集回覆的非玩家輸出對象（主控台、指令方塊的替身），用 {@code server.getCommandSource().withOutput(…)} 掛上。 */
    static final class CapturedOutput implements CommandOutput {
        private final List<String> messages = new ArrayList<>();

        List<String> messages() { return List.copyOf(messages); }
        @Override public void sendMessage(Text message) { messages.add(describe(message)); }
        @Override public boolean shouldReceiveFeedback() { return true; }
        @Override public boolean shouldTrackOutput() { return true; }
        @Override public boolean shouldBroadcastConsoleToOps() { return false; }
    }

    /** 沒有連線、不在世界裡的玩家實體（新的 UUID；比照 {@code M2CorridorGameTests.disconnected}）。只用來驗 mixin 的 NBT 讀寫。 */
    static ServerPlayerEntity detached(ServerWorld world) {
        var uuid = UUID.randomUUID();
        var data = ConnectedClientData.createDefault(new GameProfile(uuid, "g2-" + uuid.toString().substring(0, 8)), false);
        return new ServerPlayerEntity(world.getServer(), world, data.gameProfile(), data.syncedOptions());
    }
}
