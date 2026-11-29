package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseService.LOG_MARKER;

import dev.quantumchamber.persistence.FailureText;
import dev.quantumchamber.persistence.HomeSessionRecord;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M7 T6 的回程塌縮流程（HOME 列；T6 設計稿第 2 節）。T6-2 RED stub：只有入口與純謂詞的形狀，{@link #advance} 不推進、{@link #measuredStep} 丟出。
 */
public final class HomePassage {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");

    private final MinecraftServer server;
    private final Map<UUID, String> stepFailures = new HashMap<>();

    HomePassage(MinecraftServer server, Collection<HomeSessionRecord> startupRows) {
        this.server = Objects.requireNonNull(server, "server");
        Objects.requireNonNull(startupRows, "startupRows");
    }

    /** 一筆 flushed HOME 列這個 tick 的推進（{@link CollapseService} 每個 END tick 呼叫）。 */
    public static void tick(MinecraftServer server, HomeSessionRecord row) {
        Objects.requireNonNull(row, "row");
        if (!server.isOnThread()) throw new IllegalStateException("回程塌縮流程只在 server thread 推進");
        var passage = CollapseService.homePassage(server);
        if (passage != null) passage.advance(row, server.getTicks());
    }

    /** T6-2 RED stub：不推進。 */
    private void advance(HomeSessionRecord row, int now) { }

    /** 選定 MEASURED 這個 tick 的處置（{@link #measuredStep}）。 */
    enum MeasuredStep { WAIT, COMMIT_LIVE, DORMANT_EDGE }

    /** T6-2 RED stub。 */
    static MeasuredStep measuredStep(boolean dormant, boolean startup, boolean liveFailed, boolean backoffReady) {
        throw new UnsupportedOperationException("T6-2 RED stub");
    }

    /** 只留仍在 journal 的 HOME SID 的簿記。 */
    void retainAll(Set<UUID> sids) { stepFailures.keySet().retainAll(sids); }

    /** {@link #tick} 丟出例外：依 SID 去重記 WARN，下一個 tick 重試。 */
    void stepFailed(UUID sid, RuntimeException failure) {
        var key = FailureText.dedupeKey(failure);
        if (key.equals(stepFailures.put(sid, key))) return;
        LOGGER.warn(LOG_MARKER, "回程塌縮流程的推進丟出例外，下一個 tick 重試：session={}：{}", sid, FailureText.describe(failure), failure);
    }

    /** {@link #tick} 正常回傳：清掉推進例外的去重鍵。 */
    void stepSucceeded(UUID sid) { stepFailures.remove(sid); }
}
