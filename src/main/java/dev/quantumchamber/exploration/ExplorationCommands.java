package dev.quantumchamber.exploration;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.quantumchamber.chosen.ChosenDoorNotice;
import dev.quantumchamber.chosen.ChosenUniverses;
import dev.quantumchamber.mixin.ServerCommandSourceAccessor;
import dev.quantumchamber.universe.OverworldPreset;
import dev.quantumchamber.universe.UniverseId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code /quantumchamber journal}（G2 spec 3.5、第 4 節）：查看自己的探險紀錄、替紀錄裡的宇宙取名與寫備註。
 * <ul>
 * <li>permission level 0；只限玩家本人：來源實體是玩家，而且輸出對象就是同一位玩家（{@link ServerCommandSourceAccessor}，比身分）。
 *     {@code /execute as <別人>}、主控台、指令方塊都被拒。</li>
 * <li>成功用 {@code sendFeedback(…, false)}、失敗用 {@code sendError}，兩者都不廣播給 op（controller 的決定：失敗改用 {@code sendError}，意圖同 spec「不廣播」）。
 *     {@code sendFeedback} 受 gamerule {@code sendCommandFeedback} 控制，關掉時看不到列表與成功訊息（原版行為）。</li>
 * <li>玩家自取的文字用 {@link Text#literal}；{@code §} 與控制字元已由 {@link ExplorationJournal#normalizeText} 擋掉。</li>
 * </ul>
 */
public final class ExplorationCommands {
    static final String PREFIX = "message.quantumchamber.journal.";
    static final String HEADER = PREFIX + "header", LOCATION = PREFIX + "location", ENTRY_NAMED = PREFIX + "entry_named", ENTRY = PREFIX + "entry",
            NOTE = PREFIX + "note", HOME = PREFIX + "home", UNCATALOGED = PREFIX + "uncataloged", PAGE = PREFIX + "page", EMPTY = PREFIX + "empty";
    static final String PLACE_HOME_WORLD = PREFIX + "place.home_world", PLACE_NETHER = PREFIX + "place.nether", PLACE_END = PREFIX + "place.end",
            PLACE_CORRIDOR = PREFIX + "place.corridor", PLACE_OTHER = PREFIX + "place.other";
    static final String NAMED = PREFIX + "named", NAME_CLEARED = PREFIX + "name_cleared", NOTED = PREFIX + "noted", NOTE_CLEARED = PREFIX + "note_cleared",
            NOT_FOUND = PREFIX + "not_found", INVALID_TEXT = PREFIX + "invalid_text", OWNER_ONLY = PREFIX + "owner_only", UNAVAILABLE = PREFIX + "unavailable",
            CORRUPT = PREFIX + "corrupt";
    /** 1.8.0 S4：代號後面的宇宙種類，後綴是 {@code OverworldPreset} 的 id。 */
    static final String WITH_KIND = PREFIX + "with_kind", KIND = PREFIX + "kind.";
    /** 1.7.0 S1：指定下一趟要去的宇宙。 */
    static final String TARGET_BUTTON = PREFIX + "target_button", TARGET_BUTTON_HOVER = PREFIX + "target_button_hover", TARGET_ACTIVE = PREFIX + "target_active",
            TARGET_ACTIVE_HOVER = PREFIX + "target_active_hover", TARGETED = PREFIX + "targeted", TARGET_CLEARED = PREFIX + "target_cleared", TARGET_NONE = PREFIX + "target_none",
            TARGET_CURRENT = PREFIX + "target_current";
    private static final String TARGET_COMMAND = "/quantumchamber journal target";
    /** 一頁 8 筆，配合聊天欄的高度（spec D-4）。 */
    static final int PAGE_SIZE = 8;
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** 讀不到旅行資料的 WARN 去重：每位玩家第一次才記（比照 {@link ExplorationRecorder}）。 */
    private static final Set<UUID> WARNED = ConcurrentHashMap.newKeySet();

    private enum Field {
        NAME(ExplorationJournal.MAX_NAME), NOTE(ExplorationJournal.MAX_NOTE);

        final int max;
        Field(int max) { this.max = max; }
    }

    private ExplorationCommands() { }

    public static void initialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> register(dispatcher));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> WARNED.clear());
    }

    static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(literal("quantumchamber").then(literal("journal")
                .executes(context -> list(context, 1))
                .then(argument("page", IntegerArgumentType.integer(1)).executes(context -> list(context, IntegerArgumentType.getInteger(context, "page"))))
                .then(literal("name").then(argument("code", StringArgumentType.word())
                        .executes(context -> edit(context, Field.NAME, ""))
                        .then(argument("text", StringArgumentType.greedyString())
                                .executes(context -> edit(context, Field.NAME, StringArgumentType.getString(context, "text"))))))
                .then(literal("note").then(argument("code", StringArgumentType.word())
                        .executes(context -> edit(context, Field.NOTE, ""))
                        .then(argument("text", StringArgumentType.greedyString())
                                .executes(context -> edit(context, Field.NOTE, StringArgumentType.getString(context, "text"))))))
                .then(literal("target").executes(ExplorationCommands::clearTarget)
                        .then(argument("code", StringArgumentType.word()).suggests(ExplorationCommands::suggestVisited).executes(ExplorationCommands::target)))));
    }

    // ---------------------------------------------------------------- 查看

    private static int list(CommandContext<ServerCommandSource> context, int requestedPage) {
        var source = context.getSource();
        var player = owner(source);
        if (player == null) return 0;
        var journal = journal(source, player);
        if (journal == null) return 0;
        if (journal.universes().isEmpty() && journal.home().isEmpty()) {
            reply(source, Text.translatable(EMPTY));
            return 1;
        }
        Map<UUID, String> codes;
        Text location;
        try {
            codes = UniverseShortCodes.codes(UniverseShortCodes.catalogOrdinals(player.getServer()));
            location = UniverseShortCodes.location(player, codes);
        } catch (RuntimeException failure) {
            return unavailable(source, player, failure);
        }
        var entries = new ArrayList<>(journal.universes());
        entries.sort(Comparator.comparingLong(ExplorationJournal.UniverseEntry::lastArrival).reversed());
        int pages = Math.max(1, (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.min(requestedPage, pages);
        reply(source, Text.translatable(HEADER, entries.size(), journal.home().map(ExplorationJournal.HomeEntry::returns).orElse(0)));
        reply(source, Text.translatable(LOCATION, location));
        var target = ChosenUniverses.of(player.getUuid());
        target.ifPresent(universe -> reply(source, Text.translatable(TARGET_CURRENT, ChosenDoorNotice.label(player, universe, true))));
        for (var entry : entries.subList((page - 1) * PAGE_SIZE, Math.min(entries.size(), page * PAGE_SIZE))) {
            var code = withKind(code(codes, entry.universe()), UniverseShortCodes.kind(player.getServer(), entry.universe()));
            var from = ExplorationJournal.FROM_ROOT.equals(entry.lastFrom()) ? Text.translatable(PLACE_HOME_WORLD) : code(codes, UUID.fromString(entry.lastFrom()));
            var row = entry.name()
                    .map(name -> Text.translatable(ENTRY_NAMED, code, Text.literal(name), entry.arrivals(), entry.firstDay(), entry.lastDay(), from))
                    .orElseGet(() -> Text.translatable(ENTRY, code, entry.arrivals(), entry.firstDay(), entry.lastDay(), from));
            if (codes.containsKey(entry.universe())) row.append(" ").append(targetButton(codes.get(entry.universe()), target.filter(id -> id.value().equals(entry.universe())).isPresent()));
            reply(source, row);
            entry.note().ifPresent(note -> reply(source, Text.translatable(NOTE, Text.literal(note))));
        }
        journal.home().ifPresent(home -> reply(source, Text.translatable(HOME, home.returns(), home.lastDay())));
        reply(source, Text.translatable(PAGE, page, pages));
        return 1;
    }

    /** 代號；不在 catalog 的宇宙（catalog 不刪列，不應發生）顯示「已不在宇宙目錄中」。 */
    private static Text code(Map<UUID, String> codes, UUID universe) {
        var code = codes.get(universe);
        return code == null ? Text.translatable(UNCATALOGED) : Text.literal(code);
    }

    /** 「U-7（螺旋）」；宇宙目錄沒有記種類（1.0.0 之前的宇宙）時只有代號。 */
    private static Text withKind(Text code, Optional<OverworldPreset> kind) {
        return kind.<Text>map(known -> Text.translatable(WITH_KIND, code, Text.translatable(KIND + known.id()))).orElse(code);
    }

    // ---------------------------------------------------------------- 指定下一趟要去的宇宙（1.7.0 S1）

    /** 列表每一列後面可以點的「[指定]」；已指定的那一列點下去是取消。 */
    private static Text targetButton(String code, boolean active) {
        return Text.translatable(active ? TARGET_ACTIVE : TARGET_BUTTON).styled(style -> style.withColor(active ? Formatting.GRAY : Formatting.GOLD)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, active ? TARGET_COMMAND : TARGET_COMMAND + " " + code))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.translatable(active ? TARGET_ACTIVE_HOVER : TARGET_BUTTON_HOVER))));
    }

    /** 只能指定自己紀錄裡的宇宙。這座艙去不去得了，出發時才看（{@link ChosenUniverses#forDeparture}）。 */
    private static int target(CommandContext<ServerCommandSource> context) {
        var source = context.getSource();
        var player = owner(source);
        if (player == null) return 0;
        var journal = journal(source, player);
        if (journal == null) return 0;
        var input = StringArgumentType.getString(context, "code");
        Optional<UUID> universe;
        try {
            universe = UniverseShortCodes.resolve(input, UniverseShortCodes.codes(UniverseShortCodes.catalogOrdinals(player.getServer()))).filter(id -> journal.find(id).isPresent());
        } catch (RuntimeException failure) {
            return unavailable(source, player, failure);
        }
        if (universe.isEmpty()) {
            source.sendError(Text.translatable(NOT_FOUND, Text.literal(input)));
            return 0;
        }
        var id = UniverseId.of(universe.get());
        ChosenUniverses.choose(player.getUuid(), id);
        reply(source, Text.translatable(TARGETED, ChosenDoorNotice.label(player, id, true)));
        return 1;
    }

    private static int clearTarget(CommandContext<ServerCommandSource> context) {
        var player = owner(context.getSource());
        if (player == null) return 0;
        reply(context.getSource(), Text.translatable(ChosenUniverses.cancel(player.getUuid()) ? TARGET_CLEARED : TARGET_NONE));
        return 1;
    }

    /** 自己去過的宇宙代號，提示文字是自己取的名字。讀不到時不提示。 */
    private static CompletableFuture<Suggestions> suggestVisited(CommandContext<ServerCommandSource> context, SuggestionsBuilder builder) {
        var player = context.getSource().getPlayer();
        if (player == null) return builder.buildFuture();
        try {
            var codes = UniverseShortCodes.codes(UniverseShortCodes.catalogOrdinals(player.getServer()));
            for (var entry : ((ExplorationJournalAccess) player).quantumchamber$getExplorationJournal().universes()) {
                var code = codes.get(entry.universe());
                if (code == null || !CommandSource.shouldSuggest(builder.getRemainingLowerCase(), code.toLowerCase(Locale.ROOT))) continue;
                if (entry.name().isPresent()) builder.suggest(code, Text.literal(entry.name().get())); else builder.suggest(code);
            }
        } catch (RuntimeException unreadable) {
            LOGGER.debug("指定宇宙的指令提示讀不到旅行資料：{}", unreadable.toString());
        }
        return builder.buildFuture();
    }

    // ---------------------------------------------------------------- 取名與備註

    private static int edit(CommandContext<ServerCommandSource> context, Field field, String text) {
        var source = context.getSource();
        var player = owner(source);
        if (player == null) return 0;
        // 損壞優先（spec 3.5：紀錄損壞時編輯一律回覆損壞）；字元規則在讀 catalog、解析代號之前檢查。
        var journal = journal(source, player);
        if (journal == null) return 0;
        Optional<String> value;
        try {
            value = ExplorationJournal.normalizeText(text, field.max);
        } catch (IllegalArgumentException invalid) {
            source.sendError(Text.translatable(INVALID_TEXT));
            return 0;
        }
        Map<UUID, String> codes;
        try {
            codes = UniverseShortCodes.codes(UniverseShortCodes.catalogOrdinals(player.getServer()));
        } catch (RuntimeException failure) {
            return unavailable(source, player, failure);
        }
        var input = StringArgumentType.getString(context, "code");
        var universe = UniverseShortCodes.resolve(input, codes).filter(id -> journal.find(id).isPresent());
        if (universe.isEmpty()) {
            source.sendError(Text.translatable(NOT_FOUND, Text.literal(input)));
            return 0;
        }
        var id = universe.get();
        ((ExplorationJournalAccess) player).quantumchamber$setExplorationJournal(field == Field.NAME ? journal.withName(id, value) : journal.withNote(id, value));
        var code = Text.literal(codes.get(id));
        reply(source, switch (field) {
            case NAME -> value.<Text>map(name -> Text.translatable(NAMED, code, Text.literal(name))).orElseGet(() -> Text.translatable(NAME_CLEARED, code));
            case NOTE -> Text.translatable(value.isPresent() ? NOTED : NOTE_CLEARED, code);
        });
        return 1;
    }

    // ---------------------------------------------------------------- 共通

    /** 只限玩家本人：來源實體是玩家，而且輸出對象就是同一位玩家；不是就回覆只限本人、回 null。 */
    private static ServerPlayerEntity owner(ServerCommandSource source) {
        var player = source.getPlayer();
        if (player != null && ((ServerCommandSourceAccessor) source).quantumchamber$output() == player) return player;
        source.sendError(Text.translatable(OWNER_ONLY));
        return null;
    }

    /**
     * 讀不到 catalog（或目前位置）：回覆「旅行資料無法讀取」（字句在小收尾 1.3.2 改過，見小收尾 spec 3.1），並記一則帶例外的 WARN。比照 {@link ExplorationRecorder}：同一位玩家只記一次，
     * {@code SERVER_STOPPED} 清空，玩家重複執行不會洗版。
     */
    private static int unavailable(ServerCommandSource source, ServerPlayerEntity player, RuntimeException failure) {
        if (WARNED.add(player.getUuid())) {
            LOGGER.warn("探險紀錄指令讀不到旅行資料，回覆暫時無法讀取；同一位玩家只記一次：玩家={} 原因={}", player.getUuid(), failure.toString(), failure);
        }
        source.sendError(Text.translatable(UNAVAILABLE));
        return 0;
    }

    /** 自己的紀錄；損壞時回覆損壞、回 null（不改資料）。 */
    private static ExplorationJournal journal(ServerCommandSource source, ServerPlayerEntity player) {
        try {
            return ((ExplorationJournalAccess) player).quantumchamber$getExplorationJournal();
        } catch (IllegalStateException corrupt) {
            source.sendError(Text.translatable(CORRUPT));
            return null;
        }
    }

    private static void reply(ServerCommandSource source, Text text) {
        source.sendFeedback(() -> text, false);
    }
}
