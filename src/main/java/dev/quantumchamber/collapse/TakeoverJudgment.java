package dev.quantumchamber.collapse;

import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.persistence.FailureText;
import dev.quantumchamber.persistence.JournalSession;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;

/**
 * M9 T12（spec 4.2、[D-9]）：原地重建的接管判定。目的宇宙裡與本艙要寫的投影同一位置、其他艙的非 SUPERSEDED 已確認紀錄，每一座舊艙依它在 chamber registry 與 journal 的狀態判成
 * 可接管／要等（TAKEOVER 或 CONFIRMING）／衝突（{@link #judge(Root, Supplier)}）；同一位置有多座舊艙時合起來判（{@link #combine}）。
 * <ul>
 * <li><b>registry</b>（{@link #root}）：健康而且沒有那個 UUID 的紀錄或紀錄是 destroyed → DEAD；仍登記（未 destroyed）→ REGISTERED（衝突，推論不可達，spec 4.6）；不健康或讀取丟出 →
 *     UNREADABLE（不知道是否已拆除，只能等）。不沿用 {@code HomeEndpointAuthority.rootRecord}：它把「讀不到」與「身分不符」都歸成 UNVERIFIED，而 spec 4.2 對前者是等、對後者
 *     （仍登記）是衝突。</li>
 * <li><b>journal</b>（{@link #trips}，比照 {@code SuperpositionSessionManager.permanentlySealedOnly}，但「沒有任何列」也成立）：還有永久封存以外的列（current 或 flushed 任一份）、runtime
 *     或暫占、走廊 reservation 或進行中的操作 → ACTIVE（TAKEOVER）；否則有未確認的寫入（任何一份送出中的 attempt、身分不明的隔離列，或這座艙的列 current 與 flushed 不同、roll-forward
 *     未確認、隔離中）→ UNCONFIRMED（CONFIRMING）；都沒有 → IDLE（可接管）。已確認的永久封存列依 [Q18] 不算進行中的旅程。</li>
 * <li>TAKEOVER 優先於 CONFIRMING（同一座舊艙兩者都有時，以及同一位置多座舊艙時；spec 4.3 第 2 步）；registry 讀不到或仍登記時不看 journal。</li>
 * </ul>
 * 只在 server thread 使用；只讀。
 */
public final class TakeoverJudgment {
    private TakeoverJudgment() {}

    /** 舊艙在 chamber registry 的紀錄（{@link #root}）。 */
    public enum Root { DEAD, REGISTERED, UNREADABLE }

    /** 舊艙在 journal 的旅程（{@link #trips}）。 */
    public enum Trips { IDLE, ACTIVE, UNCONFIRMED, UNREADABLE }

    /** 一座舊艙（或同一位置全部舊艙，{@link #combine}）的判定。 */
    public enum Verdict {
        /** 可接管。 */
        TAKE(null),
        /** 要等舊艙的旅程結束（spec 4.2「要等（TAKEOVER）」；計入 5 分鐘上限）。 */
        WAIT_TAKEOVER(WaitReason.TAKEOVER_OLD_TRIP),
        /** 要等確認舊艙的資料（spec 4.2「要等（CONFIRMING）」；計入 5 分鐘上限）。 */
        WAIT_CONFIRMING(WaitReason.TAKEOVER_UNCONFIRMED),
        /** 舊 UUID 仍登記：{@code PROJECTION_CONFLICT}（防禦）。 */
        CONFLICT(null);

        private final WaitReason wait;

        Verdict(WaitReason wait) { this.wait = wait; }

        /** 要等時的等待產生點（M9 T9 的等待提示類別由它決定，V08）；不是等待時為空。 */
        public Optional<WaitReason> waitReason() { return Optional.ofNullable(wait); }
    }

    /** 一座舊艙的判定（純函式，spec 4.2 的表）：只有已拆除（DEAD）才讀 {@code trips}。 */
    static Verdict judge(Root root, Supplier<Trips> trips) {
        return switch (Objects.requireNonNull(root, "root")) {
            case UNREADABLE -> Verdict.WAIT_CONFIRMING;
            case REGISTERED -> Verdict.CONFLICT;
            case DEAD -> switch (Objects.requireNonNull(trips.get(), "trips")) {
                case IDLE -> Verdict.TAKE;
                case ACTIVE -> Verdict.WAIT_TAKEOVER;
                case UNCONFIRMED, UNREADABLE -> Verdict.WAIT_CONFIRMING;
            };
        };
    }

    /** 同一位置多座舊艙的判定（純函式，spec 4.3 第 2 步）：任何一座衝突就衝突；否則任何一座要等就等，TAKEOVER 優先於 CONFIRMING；全部可接管才接管。 */
    static Verdict combine(List<Verdict> verdicts) {
        if (verdicts.contains(Verdict.CONFLICT)) return Verdict.CONFLICT;
        if (verdicts.contains(Verdict.WAIT_TAKEOVER)) return Verdict.WAIT_TAKEOVER;
        if (verdicts.contains(Verdict.WAIT_CONFIRMING)) return Verdict.WAIT_CONFIRMING;
        return Verdict.TAKE;
    }

    /**
     * 舊艙 {@code chamber} 在 journal 的旅程（純函式；輸入比照 {@code SuperpositionSessionManager.permanentlySealedOnly}）。見類別說明。
     * @param pending 送出中尚未確認的 attempt（整份 journal 的；不是空的就算有未確認的寫入）
     * @param runtimeOrProvisional 這座艙有 runtime 或暫占
     * @param reserved 這個 SID 有走廊 reservation 或進行中的操作
     */
    public static Trips trips(UUID chamber, Map<UUID, JournalSession> current, Map<UUID, JournalSession> flushed, Map<UUID, JournalSession> pending,
            Set<UUID> quarantined, Predicate<UUID> rollForwardPending, boolean runtimeOrProvisional, Predicate<UUID> reserved) {
        boolean active = runtimeOrProvisional;
        boolean unconfirmed = !pending.isEmpty();
        for (var sid : quarantined) if (!current.containsKey(sid) && !flushed.containsKey(sid)) unconfirmed = true;
        var rows = new LinkedHashSet<UUID>();
        for (var snapshot : List.of(current, flushed)) snapshot.forEach((sid, row) -> { if (row.chamberUuid().equals(chamber)) rows.add(sid); });
        for (var sid : rows) {
            var now = current.get(sid);
            var durable = flushed.get(sid);
            if (now == null || !now.equals(durable) || rollForwardPending.test(sid) || quarantined.contains(sid)) unconfirmed = true;
            if (reserved.test(sid)) active = true;
            for (var row : Arrays.asList(now, durable)) if (row != null && !SuperpositionSessionManager.permanentSeal(row)) active = true;
        }
        if (active) return Trips.ACTIVE;
        return unconfirmed ? Trips.UNCONFIRMED : Trips.IDLE;
    }

    /** 舊艙在 chamber registry 的紀錄（見類別說明）。不載入任何世界。讀不到的原因不留（見三個參數的版本）。 */
    static Root root(Supplier<ChamberRegistryState> registry, UUID chamber) {
        return root(registry, chamber, unreadable -> { });
    }

    /**
     * 同上；讀不到（不健康或讀取丟出）時把原因交給 {@code unreadable}，回傳值不變（M9 T13 Step 0，T12 品質 M-3：原本吞掉例外，CONFIRMING 等滿 5 分鐘也看不出原因）。
     * M9 T13 的開服提醒（{@link SealReminder}）也經這裡判斷原艙是否已拆除。
     */
    static Root root(Supplier<ChamberRegistryState> registry, UUID chamber, Consumer<RuntimeException> unreadable) {
        try {
            var state = registry.get();
            state.requireHealthy();
            var record = state.registry().records().get(chamber);
            return record == null || record.destroyed() ? Root.DEAD : Root.REGISTERED;
        } catch (RuntimeException failure) {
            unreadable.accept(failure);
            return Root.UNREADABLE;
        }
    }

    /**
     * 同一位置上 {@code others}（其他艙的非 SUPERSEDED 紀錄）的判定：每座舊艙查一次 registry，已拆除時再查一次 journal。讀 registry 或 journal 失敗時（判成 CONFIRMING），
     * 把哪一座艙、讀哪一份、原因交給 {@code unreadable}（M9 T13 Step 0，T12 品質 M-3）；呼叫端把它放進等待的字句，所以每段的 600 ticks 等待 WARN 與逾時 WARN 會帶著原因。
     */
    static Verdict judge(MinecraftServer server, List<ProjectionLedger.Entry> others, Consumer<String> unreadable) {
        var verdicts = new ArrayList<Verdict>();
        for (var chamber : others.stream().map(ProjectionLedger.Entry::chamberUuid).distinct().toList()) {
            var root = root(() -> ChamberRegistryState.get(server), chamber,
                    failure -> unreadable.accept("舊艙 " + chamber + " 的 chamber registry：" + FailureText.describe(failure)));
            verdicts.add(judge(root, () -> journal(server, chamber, unreadable)));
        }
        return combine(verdicts);
    }

    /** {@link #trips} 的輸入由 session gateway 取得；gateway 不是 {@code SuperpositionSessionManager} 或讀取失敗時是 UNREADABLE，原因交給 {@code unreadable}。 */
    private static Trips journal(MinecraftServer server, UUID chamber, Consumer<String> unreadable) {
        if (!(ChamberSessions.gateway() instanceof SuperpositionSessionManager manager)) {
            unreadable.accept("舊艙 " + chamber + " 的 journal：session gateway 不是 SuperpositionSessionManager");
            return Trips.UNREADABLE;
        }
        return manager.takeoverTrips(server, chamber, failure -> unreadable.accept("舊艙 " + chamber + " 的 journal：" + FailureText.describe(failure)));
    }
}
