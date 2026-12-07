package dev.quantumchamber.gametest;

import dev.quantumchamber.candidate.CandidateEntropyState;
import dev.quantumchamber.candidate.CandidateLedgerEntry;
import dev.quantumchamber.candidate.CandidatePolicySnapshot;
import dev.quantumchamber.candidate.CandidateResolver;
import dev.quantumchamber.candidate.CandidateSelection;
import dev.quantumchamber.candidate.M6CandidatePolicySelector;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.candidate.SourceGenerationSnapshot;
import dev.quantumchamber.candidate.UniverseDiscoveryState;
import dev.quantumchamber.chamber.ChamberCollapsePort;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.collapse.HomeClosure;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Destination;
import dev.quantumchamber.persistence.HomeSessionRecord.Explore;
import dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.Unselected;
import dev.quantumchamber.persistence.SessionRecoveryRecord.Participant;
import dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.GenerationSettingsSnapshot;
import dev.quantumchamber.universe.Minecraft121SettingsLifecycle;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.test.GameTestException;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.Vec3d;

/**
 * M8 T9：已選一般門的列，不經走廊，由正式的 journal 入口與邊一步一步走到塌縮狀態：入場（ARMING）→ SUPERPOSITION → 追加候選 → 選一般門 → 逐位返還 → 清租約 → COLLAPSING → 開通道 → 跨越或封存。
 * 候選由正式的推導產生，選中的是 NEW。A、當站 B 與參與者（{@link HomeEntry} 的全部玩家）只讀使用。
 * <p>HomePassage 依 testmod 既有的 opt-in 只推進登記過的 SID；這裡不登記，所以列只由回程終局 owner（{@link HomeClosure}）處理。
 */
final class M7ExploreFixture {
    private static final String FIXTURE = "M8_T9_FIXTURE：";

    private M7ExploreFixture() {}

    /** 全員已返還、租約已清的 checked COLLAPSING，目的地是新的宇宙；選定與提交的時間都是 {@code at}。{@code slot} 在同一個案內不重複。 */
    static HomeSessionRecord collapsing(HomeEntry e, int slot, long at) {
        var sid = UUID.randomUUID();
        var gate = (SuperpositionSessionManager) ChamberSessions.gateway();
        var people = e.f.players.stream().map(connection -> connection.player())
                .map(player -> new Participant(player.getUuid(), player.getPos(), Vec3d.ZERO, 0, 0, new NbtCompound(), false)).toList();
        int x = 670000 + slot * 1000;
        var lease = new SpaceLease(slot, new BlockBox(x, 64, 670000, x + 6, 70, 670006));
        var home = home(-1, -1, List.of());
        var offers = offers(e, sid);
        var empty = new Explore(offers.context(), List.of(), new CandidateSelection.Selectable(), new Destination.None(), Optional.empty());
        var arming = new HomeSessionRecord(sid, e.chamber, e.root, e.entry, people, List.of(lease), SessionState.ARMING, home, Optional.of(empty));
        e.beforeClose(() -> abandon(e, sid));
        e.c.assertTrue(gate.claimProvisional(e.server, e.chamber, sid), FIXTURE + "先占後寫");
        committed(e, e.journal.admitHome(e.server, arming), "入場");
        e.c.assertTrue(gate.finishProvisional(e.server, e.chamber, sid), FIXTURE + "入場之後釋放暫占");
        var row = restore(e, arming, arming.withState(SessionState.SUPERPOSITION), "SUPERPOSITION");
        row = restore(e, row, row.withExplore(SessionState.SUPERPOSITION, home, empty.withLedger(offers.doors())), "追加候選");
        var chosen = offers.doors().getFirst();
        var selected = empty.withLedger(List.of(chosen))
                .withSelection(new CandidateSelection.Selected(chosen.doorKey(), chosen.candidate().candidateId(), people.getFirst().playerUuid(), at, 1));
        row = restore(e, row, row.withExplore(SessionState.MEASURED, home, selected), "選一般門");
        for (int i = 0; i < people.size(); i++) {
            var progress = new ArrayList<>(row.participants());
            var p = progress.get(i);
            progress.set(i, new Participant(p.playerUuid(), p.sourcePosition(), p.sourceVelocity(), p.yaw(), p.pitch(), p.quantumStateSnapshot(), true));
            row = forward(e, row, row.withProgress(progress), "返還第 " + (i + 1) + " 位");
        }
        row = forward(e, row, row.withLeases(List.of()), "清租約");
        return restore(e, row, row.withExplore(SessionState.COLLAPSING, home(at, -1, List.of()), selected.withDestination(Destination.of(chosen.candidate()))), "COLLAPSING");
    }

    /** 同 {@link #collapsing}，再開通道：{@code openedAt} 開啟，1200 tick 之後到期。 */
    static HomeSessionRecord ready(HomeEntry e, int slot, long openedAt) {
        var row = collapsing(e, slot, openedAt);
        return restore(e, row, row.withHome(SessionState.PASSAGE_READY, home(openedAt, openedAt, List.of())), "開通道");
    }

    /** 記下第 {@code index} 位參與者已跨越；只寫 journal，玩家不移動。 */
    static HomeSessionRecord crossed(HomeEntry e, HomeSessionRecord ready, int index) {
        var h = ready.home();
        var crossed = new ArrayList<>(h.crossed());
        crossed.add(e.player(index).getUuid());
        return forward(e, ready, ready.withHome(SessionState.PASSAGE_READY, home(h.committedAtGameTime(), h.passageOpenedAtGameTime(), crossed)), "跨越");
    }

    static HomeSessionRecord sealed(HomeEntry e, HomeSessionRecord row, ExploreSeal reason) {
        return forward(e, row, row.withExplore(SessionState.SEALED, row.home(), row.explore().orElseThrow().withSealedReason(Optional.of(reason))), "封存 " + reason);
    }

    /** 同一個 JVM 模擬重啟：再執行一次回程終局 owner 正式的開服接手，由它依 journal 重新擷取開服集合。回傳新 instance 的 UUID。 */
    static UUID restartClosure(MinecraftServer server) {
        try {
            var startup = HomeClosure.class.getDeclaredMethod("startup", MinecraftServer.class);
            startup.setAccessible(true);
            startup.invoke(null, server);
        } catch (ReflectiveOperationException failure) { throw new GameTestException(FIXTURE + "開服接手丟出：" + failure); }
        return (UUID) M4CandidateTestAccess.get(((Map<?, ?>) M4CandidateTestAccess.get(HomeClosure.class, "CONTEXTS")).get(server), "instance");
    }

    /** 塌縮之前的時間都是 -1；{@code openedAt} 是 -1 表示還沒開通道。 */
    private static Home home(long committedAt, long openedAt, List<UUID> crossed) {
        return new Home(new Unselected(), committedAt, openedAt, openedAt < 0 ? -1 : openedAt + 1200, crossed, List.of(), Optional.empty(), -1, new None(), Optional.empty());
    }

    private record Offers(CandidatePolicySnapshot context, List<CandidateLedgerEntry> doors) {}

    /** 以當站為來源凍結的 context，以及推導出的前兩扇 NEW 門（選定時 ledger 才真的會縮小）。 */
    private static Offers offers(HomeEntry e, UUID sid) {
        try {
            var root = e.server.getSavePath(WorldSavePath.ROOT);
            var entropy = CandidateEntropyState.loadOrCreate(root, true);
            var discovery = UniverseDiscoveryState.load(root);
            var source = new SourceFamilyRef.Catalog(e.entry.universeId(), DimensionRole.OVERWORLD);
            var context = M6CandidatePolicySelector.forProjectionDeparture(e.server).freeze(discovery.watermark(), entropy.entropyFingerprint(), source);
            var station = UniverseRegistryState.get(e.server).flushedRecords().get(e.entry.universeId()).generation();
            var settings = new SourceGenerationSnapshot(station.rootWorldSeed(), GenerationSettingsSnapshot.fromNbt(station.targetSettingsSnapshot()));
            var resolver = new CandidateResolver(entropy, Minecraft121SettingsLifecycle.registry(), () -> Minecraft121SettingsLifecycle.acquire(e.server));
            var pool = discovery.eligibleSnapshot(context.discoveryWatermark(), source);
            var doors = new ArrayList<CandidateLedgerEntry>();
            for (int index = 2; doors.size() < 2; index++) {
                var key = new DoorKey(sid, index, DoorKey.DoorWallSide.NEGATIVE_LATERAL);
                if (resolver.resolve(key, context, pool, () -> settings) instanceof QuantumCandidate.New fresh) doors.add(new CandidateLedgerEntry(key, fresh));
            }
            return new Offers(context, List.copyOf(doors));
        } catch (IOException failure) { throw new GameTestException(FIXTURE + "讀 entropy 或 discovery 失敗：" + failure); }
    }

    private static HomeSessionRecord restore(HomeEntry e, HomeSessionRecord from, HomeSessionRecord to, String step) { return committed(e, e.journal.commitHomeRestore(e.server, from, to), step, to); }
    private static HomeSessionRecord forward(HomeEntry e, HomeSessionRecord from, HomeSessionRecord to, String step) { return committed(e, e.journal.commitHomeRollForward(e.server, from, to), step, to); }
    private static HomeSessionRecord committed(HomeEntry e, SessionRecoveryState.CommitResult result, String step, HomeSessionRecord to) {
        committed(e, result, step);
        return to;
    }
    /** 寫入沒有成立時先記帶 cause 的 ERROR（分得出 AccessDenied），再失敗。 */
    private static void committed(HomeEntry e, SessionRecoveryState.CommitResult result, String step) {
        if (!result.committed()) M5GameTestSupport.logFixtureCommitFailure("M8 一般門 " + step, result);
        e.c.assertTrue(result.committed(), FIXTURE + step + " 沒有 checked：" + result.status());
    }

    /**
     * 失敗收尾（{@code HomeEntry.close} 最先執行；成功路徑沒有殘留的列，不做事）。還沒結案的 COLLAPSING、PASSAGE_READY 經正式入口以參與者關門結案，之後由終局 owner 收完；
     * 結不了案的直接從 journal 移除。已凍結的結案留給終局 owner，{@code HomeEntry} 會等它收完才斷開玩家。
     */
    private static void abandon(HomeEntry e, UUID sid) {
        if (!(e.journal.allFlushedSessions().get(sid) instanceof HomeSessionRecord row) || !(row.home().closeIntent() instanceof None)) return;
        var phase = row.state() == SessionState.PASSAGE_READY ? HomeClosure.DoorPhase.PASSAGE : HomeClosure.DoorPhase.PREPARE;
        for (var connection : e.f.players)
            if (HomeClosure.onParticipantClose(e.server, row, connection.player(), phase, e.server.getOverworld().getTime()) == ChamberCollapsePort.DoorUse.HANDLED) return;
        M4CandidateTestAccess.removeMeasuredForTeardown(e.server, sid);
    }
}
