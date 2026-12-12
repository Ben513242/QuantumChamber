package dev.quantumchamber.gametest;

import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 僅 testmod（M9 T15；使用者 2026-12-12「加開發用開關，Tier 3 沿用（建議）」）：人工 smoke H01、H02、H07 用的開發伺服器開關。只在 build.gradle 的 {@code smokeServer} run
 * （它帶 {@code -Dquantumchamber.smoke.run=true}）作用。其他 run（GameTest、原生 probe）沒有這個屬性：{@link #onInitialize} 直接返回，不註冊任何 listener、不開放任何閘門，
 * {@code M9SmokePrepareHoldMixin} 讀到的 {@link #prepareHeld} 恆為假，行為與加這個類之前相同。release JAR 不含此類（testmod 不進 jar／sourcesJar）。
 * <ul>
 * <li>smoke run 本身：testmod 的 M7 opt-in 閘門（{@code M7HomeTransferWindowMixin} 取消沒有登記的 {@code HomePassage.tick}、{@code M7EntryCoordinatorMixin} 擋沒有登記的投影艙出發）
 *     對整個 JVM 開放（{@link M7HomeProbe#enableHomePassageAll}、{@link M7HomeProbe#enableEntryAll}，與原生 transfer／entry 族的 runner 同一做法），否則帶 testmod 的伺服器上
 *     從投影艙出發、回程與一般門旅程都推不動。不可撤銷。</li>
 * <li>{@code quantumchamber.smoke.holdPrepare=true}：舊列與一般門列共用的目的地預載（{@code DestinationPreparer.preload}）原本要回「全部 FULL」時一律改回「還沒全部 FULL」
 *     （{@code M9SmokePrepareHoldMixin}）。PREPARE 因此一直停在 LOADING：照 production 每 200 ticks 對艙內參與者送 {@code prepare_wait.loading}，同一段滿 6000 ticks 逾時取消。
 *     逾時上限不縮短（不經 {@code PrepareTimeoutLimitMixin}）。HOME 列不經這個預載，不受影響。</li>
 * <li>{@code quantumchamber.smoke.holdHomeRoot=true}：每一筆回程列（{@link HomeSessionRecord}）一出現在 journal，就以 GameTest 的同一個接點 {@link M7HomeProbe#blockRootFull}
 *     （{@code M7HomeRootFullDelayMixin}）擋住它的 A 準備票（HOME_PREPARE_PASSAGE，只有選 HOME 門的那一趟會取）：選 HOME 門之後 PREPARE 一直停在 ROOT，照 production 送
 *     {@code home_wait.root}、不逾時；參與者關門照舊取消這一趟。V07 的 HOME ROOT 案擋 100 張，這裡不設上限（{@link Integer#MAX_VALUE}）。</li>
 * </ul>
 * 開關在 {@code SERVER_STARTED}（開服完成、第一個 tick 之前）安裝，各記一則 INFO（「smoke 開關：擋住準備」「smoke 開關：擋住原艙核對」）。屬性值只接受 {@code true}／{@code false}
 * （或不設）；在 smoke run 之外打開開關，或 smoke run 混入 GameTest、原生 probe 的屬性（{@code fabric-api.gametest*}、{@code quantumchamber.} 開頭而不是
 * {@code quantumchamber.smoke.} 的），或 {@code quantumchamber.smoke.} 底下有不認得的屬性時，開服之前就丟出。
 */
public final class M9SmokeSwitches implements ModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber-testmod");
    static final String PREFIX = "quantumchamber.smoke.";
    static final String RUN = PREFIX + "run";
    static final String HOLD_PREPARE = PREFIX + "holdPrepare";
    static final String HOLD_HOME_ROOT = PREFIX + "holdHomeRoot";

    /** {@code M9SmokePrepareHoldMixin} 讀：擋住準備的開關已安裝（{@code SERVER_STARTED} 設，{@code SERVER_STOPPING} 清）。 */
    private static volatile boolean prepareHeld;
    /** 擋住準備已生效、記過 INFO 的 SID（每個 SID 一則）。 */
    private static final Set<UUID> PREPARE_LOGGED = ConcurrentHashMap.newKeySet();
    /** 已登記擋住 A 準備票的回程列 SID（每個 SID 只登記、只記 INFO 一次）。 */
    private static final Set<UUID> ROOT_BLOCKED = ConcurrentHashMap.newKeySet();
    /** 讀不到 journal 的 WARN 只記一次。 */
    private static volatile boolean journalWarned;

    @Override public void onInitialize() {
        boolean run = flag(RUN);
        boolean prepare = flag(HOLD_PREPARE), root = flag(HOLD_HOME_ROOT);
        if (!run) {
            if (prepare || root) throw new IllegalStateException("M9_SMOKE_SWITCH_OUTSIDE_SMOKE_RUN：" + HOLD_PREPARE + "／" + HOLD_HOME_ROOT
                    + " 只能在 smokeServer run（" + RUN + "=true）使用");
            return;
        }
        requireOnlySmokeFlags();
        M7HomeProbe.enableHomePassageAll();
        M7HomeProbe.enableEntryAll();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> started(prepare, root));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> prepareHeld = false);
        if (root) ServerTickEvents.START_SERVER_TICK.register(M9SmokeSwitches::blockNewHomeRows);
    }

    /**
     * {@code M9SmokePrepareHoldMixin} 呼叫：{@code DestinationPreparer.preload} 原本要回「全部 FULL」時，這一次是否改回「還沒全部 FULL」。開關開著時每個 SID 第一次生效記一則 INFO。
     * 不丟出例外。
     */
    public static boolean prepareHeld(UUID sid) {
        if (!prepareHeld) return false;
        if (sid != null && PREPARE_LOGGED.add(sid))
            LOGGER.info("smoke 開關：擋住準備生效：session={} 的目的地預載其實已全部 FULL，回報為還沒全部 FULL（PREPARE 停在 LOADING，等待提示與 6000 ticks 逾時照常）", sid);
        return true;
    }

    private static void started(boolean prepare, boolean root) {
        LOGGER.info("smoke 開發伺服器（M9 T15，只給人工 smoke 用）：testmod 的 HomePassage 與投影艙出發的 opt-in 閘門已對整個 JVM 開放；holdPrepare={} holdHomeRoot={}", prepare, root);
        if (prepare) {
            prepareHeld = true;
            LOGGER.info("smoke 開關：擋住準備（舊列與一般門列的目的地預載一律回報還沒全部 FULL；PREPARE 停在 LOADING，等待提示每 200 ticks 一則，逾時上限 6000 ticks 不縮短）");
        }
        if (root) LOGGER.info("smoke 開關：擋住原艙核對（每一筆回程列一出現就擋住它的 A 準備票；選 HOME 門之後 PREPARE 停在 ROOT、不逾時，關門取消這一趟）");
        if (!prepare && !root) LOGGER.info("smoke 開關：沒有打開（準備與原艙核對照常）");
    }

    /** START_SERVER_TICK：journal 裡新出現的回程列，以 GameTest 的同一個接點擋住它的 A 準備票（每個 SID 一次）。 */
    private static void blockNewHomeRows(MinecraftServer server) {
        java.util.Map<UUID, dev.quantumchamber.persistence.JournalSession> sessions;
        try {
            sessions = SessionRecoveryState.get(server).allSessions();
        } catch (RuntimeException failure) {
            if (!journalWarned) {
                journalWarned = true;
                LOGGER.warn("smoke 開關：擋住原艙核對：讀不到 journal（{}），這個 tick 沒有登記新的回程列（之後每個 tick 再試，不再記這則）", failure.toString());
            }
            return;
        }
        for (var session : sessions.values()) {
            if (!(session instanceof HomeSessionRecord row) || !ROOT_BLOCKED.add(row.sessionUuid())) continue;
            M7HomeProbe.blockRootFull(row.sessionUuid(), Integer.MAX_VALUE);
            LOGGER.info("smoke 開關：擋住原艙核對：已登記回程列 session={} chamber={}（這一趟若選 HOME 門，A 準備票一律不 FULL）", row.sessionUuid(), row.chamberUuid());
        }
    }

    /** 屬性值：不設或 {@code false} 為假、{@code true} 為真，其他值丟出。 */
    static boolean flag(String key) {
        var value = System.getProperty(key);
        if (value == null || value.equals("false")) return false;
        if (value.equals("true")) return true;
        throw new IllegalStateException("M9_SMOKE_SWITCH_VALUE：" + key + " 只接受 true 或 false：" + value);
    }

    /** smoke run 不得混入 GameTest 或原生 probe 的屬性，{@code quantumchamber.smoke.} 底下也只認得三個。 */
    private static void requireOnlySmokeFlags() {
        for (var key : System.getProperties().stringPropertyNames()) {
            if (key.startsWith("fabric-api.gametest") || key.startsWith("quantumchamber.") && !key.startsWith(PREFIX))
                throw new IllegalStateException("M9_SMOKE_RUN_FLAGS_MIXED：smoke run 不得帶 GameTest 或原生 probe 的屬性：" + key);
            if (key.startsWith(PREFIX) && !key.equals(RUN) && !key.equals(HOLD_PREPARE) && !key.equals(HOLD_HOME_ROOT))
                throw new IllegalStateException("M9_SMOKE_SWITCH_UNKNOWN：不認得的 smoke 屬性：" + key);
        }
    }
}
