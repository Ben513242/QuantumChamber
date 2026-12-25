package dev.quantumchamber.chosen;

import dev.quantumchamber.exploration.ExplorationJournalAccess;
import dev.quantumchamber.exploration.UniverseCodeLookup;
import dev.quantumchamber.universe.UniverseId;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 剛進走廊時，在聊天欄說明指定門（1.7.0 S1；使用者 2026-12-25 改放聊天欄：客戶端可能還在載入，畫面下方的字會錯過，也會和聊天文字疊在一起）。
 * 宇宙的名字是私人的，只有指定的人看得到；不能出現指定門的原因也只告訴他。
 */
public final class ChosenDoorNotice {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    static final String PREFIX = "message.quantumchamber.chosen.";

    private ChosenDoorNotice() {}

    /** 對還在走廊裡的人說一次。送不出去只記 DEBUG，不影響旅程。 */
    public static void tell(ServerWorld corridor, UUID session, Collection<UUID> crew, ChosenDoor chosen) {
        switch (chosen) {
            case ChosenDoor.None none -> { }
            case ChosenDoor.Door door -> {
                LOGGER.info("指定門：session={} 指定的人={} universe={}", session, door.chooser(), door.universe().value());
                for (var id : crew) send(corridor, id, door.universe(), id.equals(door.chooser()), "door");
            }
            case ChosenDoor.Refused refused -> send(corridor, refused.chooser(), refused.universe(), true, key(refused.reason()));
        }
    }

    static String key(ChosenDoor.Reason reason) {
        return switch (reason) {
            case DIMENSION -> "refused.dimension";
            case ALREADY_THERE -> "refused.already_there";
            case UNAVAILABLE -> "refused.unavailable";
            case NO_PROJECTION -> "refused.no_projection";
        };
    }

    private static void send(ServerWorld corridor, UUID id, UniverseId universe, boolean withName, String key) {
        var player = corridor.getServer().getPlayerManager().getPlayer(id);
        if (player == null || player.getServerWorld() != corridor) return;
        try { player.sendMessage(Text.translatable(PREFIX + key, label(player, universe, withName)), false); }
        catch (RuntimeException failure) { LOGGER.debug("指定門的說明沒有送出：{}", failure.toString()); }
    }

    /** 宇宙的代號；{@code withName} 時加上這位玩家自己取的名字，例如「U-7「礦坑世界」」。 */
    public static Text label(ServerPlayerEntity player, UniverseId universe, boolean withName) {
        var code = Text.literal(UniverseCodeLookup.codeOf(player.getServer(), universe).orElse("U-?"));
        var name = withName ? name(player, universe) : Optional.<String>empty();
        return name.<Text>map(value -> Text.translatable(PREFIX + "named", code, Text.literal(value))).orElse(code);
    }

    private static Optional<String> name(ServerPlayerEntity player, UniverseId universe) {
        try { return ((ExplorationJournalAccess) player).quantumchamber$getExplorationJournal().find(universe.value()).flatMap(entry -> entry.name()); }
        catch (IllegalStateException corrupt) { return Optional.empty(); }
    }
}
