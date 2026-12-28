package dev.quantumchamber.candidate;

import dev.quantumchamber.universe.Minecraft121SettingsLifecycle;
import dev.quantumchamber.universe.Minecraft121VanillaPresetProfileProvider;
import dev.quantumchamber.universe.OverworldPreset;
import java.lang.ref.WeakReference;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import net.minecraft.world.dimension.DimensionOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 從原艙出發之前的地形檢查（1.8.0 S2）。來源主世界認不出是普通、巨大化或巨大生態域時（超平坦、單一生態域、資料包把生態域清單直接寫進維度設定）產生不了新的宇宙，
 * 而走廊的門大多是新的宇宙，整隊進去之後一定會被送回，所以出發前就要擋下。
 * <p>不擋的兩種：宇宙已達上限（{@link UniverseLimit}），門只通往去過的宇宙，旅程走得完；從投影艙出發，回家門一定要走得到，所以那條路徑不問這裡。
 * 進了走廊才認不出來（例如管理員在旅程中調高上限）照舊由 {@link CandidateLedgerService} 讓整隊返還。
 * <p>1.8.1 S2 加上 {@link #wrongDimension}：地獄與終界的原艙，不論地形與上限都不能出發。
 */
public final class SourceWorldSupport {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** 上一次認不出來的設定：擋下期間每秒都會問，而把生態域清單直接寫進去的設定，辨認一次要編碼數千筆。設定換掉就重新辨認。 */
    private static volatile WeakReference<DimensionOptions> unrecognized = new WeakReference<>(null);

    private SourceWorldSupport() {}

    /**
     * 原艙不在主世界（1.8.1 S2）：平行宇宙只有主世界，走廊裡的一般門全部會被拒（{@link CandidateDoorInteraction}，保留當後盾），所以出發前就擋下。
     * {@code world} 是原艙所在的世界；投影艙不問這裡。
     */
    public static boolean wrongDimension(World world) {
        return !world.getRegistryKey().equals(World.OVERWORLD);
    }

    /** 現在從原艙出發，會不會因為地形不支援而走不完。限 server thread；只讀，出發與狀態報告都問這裡。 */
    public static boolean blocksDeparture(MinecraftServer server) {
        return blocksDeparture(() -> UniverseLimit.reached(server), () -> source(server));
    }

    private static Optional<OverworldPreset> source(MinecraftServer server) {
        var lease = Minecraft121SettingsLifecycle.acquire(server);
        var settings = lease.registries().get(RegistryKeys.DIMENSION).get(DimensionOptions.OVERWORLD);
        if (settings != null && unrecognized.get() == settings) return Optional.empty();
        var preset = Minecraft121VanillaPresetProfileProvider.detectOverworldPreset(lease);
        if (preset.isEmpty()) unrecognized = new WeakReference<>(settings);
        return preset;
    }

    /** 設定讀不到時（例如 {@code /reload} 期間）不判定、回 false：出發由後面凍結候選 context 的那一步說明原因，狀態報告只少這一項。 */
    static boolean blocksDeparture(BooleanSupplier universesFull, Supplier<Optional<OverworldPreset>> source) {
        try { return !universesFull.getAsBoolean() && source.get().isEmpty(); }
        catch (RuntimeException unavailable) {
            LOGGER.debug("來源世界的地形種類暫時判斷不了，不以地形為由擋下：{}", unavailable.toString());
            return false;
        }
    }
}
