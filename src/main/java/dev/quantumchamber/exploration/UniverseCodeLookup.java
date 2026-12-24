package dev.quantumchamber.exploration;

import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.util.Optional;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;

/**
 * G1 spec 第 7 節「宇宙短代號」：讓 exploration 以外的套件（G1 的狀態報告）讀得到 G2 的宇宙短代號（{@code U-<n>}，規則見 {@link UniverseShortCodes}），
 * {@link UniverseShortCodes} 本身維持 package-private。
 * <p>只讀記憶體中的 catalog（{@link UniverseRegistryState#findByWorldKey}、{@link UniverseRegistryState#records}），不讀檔、不寫任何東西；只在 server thread 使用。
 */
public final class UniverseCodeLookup {
    private UniverseCodeLookup() { }

    /**
     * {@code worldKey} 所屬宇宙的短代號（消歧規則和 {@code /quantumchamber journal} 相同，用整份 catalog 算）。這個世界不在 catalog 時回空。
     * catalog 讀不到時丟 {@link RuntimeException}（含 {@code requireHealthy} 的 {@link IllegalStateException}），由呼叫端決定怎麼顯示。
     */
    public static Optional<String> codeOf(MinecraftServer server, RegistryKey<World> worldKey) {
        var record = UniverseRegistryState.get(server).findByWorldKey(worldKey);
        return record.flatMap(found -> codeOf(server, found.definition().universeId()));
    }

    /** 同上，由宇宙的 ID 查。 */
    public static Optional<String> codeOf(MinecraftServer server, UniverseId universe) {
        return Optional.ofNullable(UniverseShortCodes.codes(UniverseShortCodes.catalogOrdinals(server)).get(universe.value()));
    }
}
