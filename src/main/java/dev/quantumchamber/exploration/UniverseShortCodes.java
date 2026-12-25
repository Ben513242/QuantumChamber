package dev.quantumchamber.exploration;

import dev.quantumchamber.superposition.SuperpositionWorld;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.GenerationSettingsSnapshot;
import dev.quantumchamber.universe.OverworldPreset;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseRecord;
import dev.quantumchamber.universe.UniverseRegistryState;
import dev.quantumchamber.universe.UniverseRoleResolver;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

/**
 * 宇宙的短代號與玩家的目前位置（G2 spec 3.4，只給 {@link ExplorationCommands} 用）。
 * <ul>
 * <li>代號 {@code U-<n>}，n＝catalog 的 {@code AllocationOrdinal}＋1，不另存資料。n 重複時兩邊都顯示 {@code U-<n>-<UUID 前 4 個十六進位字元>}。</li>
 * <li>{@link #codes} 的輸入一律是整份 catalog（{@link #catalogOrdinals}）：只放紀錄裡有的宇宙會讓消歧後綴因人而異，違反「短代號全服一致」。</li>
 * <li>解析不分大小寫、去頭尾空白，接受 {@code U-7}、{@code u-7}、{@code 7} 與消歧後的 {@code U-7-ab12}；n 重複時裸的 {@code U-7} 解析不到。</li>
 * </ul>
 */
final class UniverseShortCodes {
    private static final Pattern INPUT = Pattern.compile("(?:u-)?([0-9]+)(?:-([0-9a-f]{4}))?");

    private UniverseShortCodes() { }

    /** 每個宇宙的代號：{@code U-<ordinal+1>}；ordinal 重複的宇宙都加上 {@code -<UUID 前 4 個十六進位字元>}。 */
    static Map<UUID, String> codes(Map<UUID, Long> ordinals) {
        var counts = ordinals.values().stream().collect(Collectors.groupingBy(ordinal -> ordinal, Collectors.counting()));
        var codes = new HashMap<UUID, String>(ordinals.size() * 2);
        ordinals.forEach((universe, ordinal) -> {
            var code = "U-" + (ordinal + 1);
            codes.put(universe, counts.get(ordinal) > 1 ? code + "-" + universe.toString().substring(0, 4) : code);
        });
        return Map.copyOf(codes);
    }

    /** 由玩家輸入的代號找宇宙：格式不對、沒有這個代號，或代號對到不只一個宇宙時回 empty。 */
    static Optional<UUID> resolve(String input, Map<UUID, String> codes) {
        var matcher = INPUT.matcher(input.strip().toLowerCase(Locale.ROOT));
        if (!matcher.matches()) return Optional.empty();
        var wanted = "u-" + matcher.group(1) + (matcher.group(2) == null ? "" : "-" + matcher.group(2));
        List<UUID> matches = codes.entrySet().stream().filter(entry -> entry.getValue().toLowerCase(Locale.ROOT).equals(wanted)).map(Map.Entry::getKey).toList();
        return matches.size() == 1 ? Optional.of(matches.getFirst()) : Optional.empty();
    }

    /** 整份 catalog 的 {@code AllocationOrdinal}。catalog 讀不到時丟 {@link RuntimeException}（含 {@code requireHealthy} 的 {@link IllegalStateException}），由呼叫端回覆讀不到。 */
    static Map<UUID, Long> catalogOrdinals(MinecraftServer server) {
        var ordinals = new HashMap<UUID, Long>();
        UniverseRegistryState.get(server).records().forEach((id, record) -> ordinals.put(id.value(), record.definition().allocationOrdinal()));
        return ordinals;
    }

    /** 宇宙的地形種類（1.8.0 S4）；不在 catalog，或 schema 1（1.0.0 之前）沒有記種類時是空的。讀不到 catalog 時和 {@link #catalogOrdinals} 相同。 */
    static Optional<OverworldPreset> kind(MinecraftServer server, UUID universe) {
        return Optional.ofNullable(UniverseRegistryState.get(server).records().get(UniverseId.of(universe))).map(UniverseRecord::generation)
                .map(generation -> GenerationSettingsSnapshot.fromNbt(generation.targetSettingsSnapshot()).preset());
    }

    /**
     * 玩家的目前位置（spec 3.4 的表）：走廊 → 量子走廊；原版三個世界 → 原本世界；宇宙的世界 → 代號；地獄、終界再加註；其他維度 → 不在平行宇宙。
     * 角色用 {@link UniverseRoleResolver}（catalog 讀不到時丟 {@link RuntimeException}）。
     */
    static Text location(ServerPlayerEntity player, Map<UUID, String> codes) {
        var server = player.getServer();
        var worldKey = player.getServerWorld().getRegistryKey();
        if (worldKey.equals(SuperpositionWorld.KEY)) return Text.translatable(ExplorationCommands.PLACE_CORRIDOR);
        var role = UniverseRoleResolver.resolve(server, worldKey);
        if (role.isEmpty()) return Text.translatable(ExplorationCommands.PLACE_OTHER);
        Text place;
        if (DimensionRole.fromVanillaKey(worldKey).isPresent()) place = Text.translatable(ExplorationCommands.PLACE_HOME_WORLD);
        else {
            var code = UniverseRegistryState.get(server).findByWorldKey(worldKey).map(record -> codes.get(record.definition().universeId().value()));
            if (code.isEmpty()) return Text.translatable(ExplorationCommands.PLACE_OTHER);
            place = Text.literal(code.get());
        }
        return switch (role.get()) {
            case OVERWORLD -> place;
            case NETHER -> Text.translatable(ExplorationCommands.PLACE_NETHER, place);
            case END -> Text.translatable(ExplorationCommands.PLACE_END, place);
        };
    }
}
