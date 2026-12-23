package dev.quantumchamber.candidate;

import dev.quantumchamber.persistence.FailureText;
import dev.quantumchamber.universe.DesiredAvailability;
import dev.quantumchamber.universe.UniverseRecord;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.lang.ref.WeakReference;
import java.util.Collection;
import java.util.List;
import java.util.function.IntSupplier;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.world.GameRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 宇宙的全服上限（1.4.0 spec W2）：遊戲規則 {@code quantumchamberMaxUniverses}，0 是不限制。只在產生候選門時看；達到之後
 * {@link CandidateResolver} 不再給新宇宙。已經出現的新宇宙門照樣有效，所以總數可能略超過上限。
 * <p>原版的三個世界與所有平行宇宙共用同一份遊戲規則（平行宇宙的 level properties 轉給存檔的那一份），所以在哪個世界改都一樣，設定存在 {@code level.dat}。
 */
public final class UniverseLimit {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    public static final GameRules.Key<GameRules.IntRule> RULE =
            GameRuleRegistry.register("quantumchamberMaxUniverses", GameRules.Category.MISC, GameRuleFactory.createIntRule(0, 0));
    private static final String NOWHERE_KEY = "message.quantumchamber.universe_limit_nowhere";
    /** 已經記過 WARN、還沒恢復的伺服器。 */
    private static WeakReference<Object> warned = new WeakReference<>(null);

    private UniverseLimit() {}

    /** 規則要在任何世界載入之前註冊；載入這個類別就完成註冊。 */
    public static void initialize() {}

    /** 這一批候選門是不是不該再有新宇宙。限 server thread。 */
    static boolean reached(MinecraftServer server) {
        return reachedOrUnreadable(server, server.getGameRules().getInt(RULE), () -> loadedAtStartup(UniverseRegistryState.get(server).records().values()));
    }

    /** 達到上限，而且這一趟到目前為止的每一扇門都留在這裡：沒有別的宇宙可去。限 server thread。 */
    public static boolean nowhereToGo(MinecraftServer server, List<CandidateLedgerEntry> ledger) {
        return !ledger.isEmpty() && ledger.stream().allMatch(entry -> entry.candidate() instanceof QuantumCandidate.Source) && reached(server);
    }

    /** 說明沒有別的宇宙可去。送到聊天欄：剛進走廊時客戶端可能還在載入畫面，畫面下方的提示會錯過。送不出去只記 DEBUG，不影響旅程。 */
    public static void tellNowhereToGo(ServerPlayerEntity player) {
        try { player.sendMessage(Text.translatable(NOWHERE_KEY), false); }
        catch (RuntimeException failure) { LOGGER.debug("宇宙上限的說明沒有送出：{}", failure.toString()); }
    }

    /**
     * 讀不到宇宙目錄時當作已達到上限：門照常出現，只是沒有新宇宙。丟出去的話，從原艙出發的整隊會被送回、投影走廊的門整批延後；
     * 當作沒達到的話，會放出之後配置不了的新宇宙門。
     */
    static boolean reachedOrUnreadable(Object owner, int limit, IntSupplier loadedAtStartup) {
        try {
            boolean reached = reached(limit, loadedAtStartup);
            warned.clear();
            return reached;
        } catch (RuntimeException failure) {
            if (warned.get() != owner) {
                LOGGER.warn("讀不到宇宙數目，這段期間的候選門當作已達到上限 {}（沒有新宇宙，其他門照常）：{}", limit, FailureText.describe(failure));
                warned = new WeakReference<>(owner);
            }
            return true;
        }
    }

    /** 上限 0 時不呼叫 {@code loadedAtStartup}。 */
    static boolean reached(int limit, IntSupplier loadedAtStartup) {
        return limit > 0 && loadedAtStartup.getAsInt() >= limit;
    }

    /** 開服會載入的宇宙。建立失敗而停用的不佔上限。 */
    static int loadedAtStartup(Collection<UniverseRecord> records) {
        return (int) records.stream().filter(record -> record.desiredAvailability() == DesiredAvailability.EAGER_ENABLED).count();
    }
}
