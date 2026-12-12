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
import dev.quantumchamber.chamber.ChamberDoorService.DoorState;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.CollapseBackoff;
import dev.quantumchamber.collapse.CollapseService;
import dev.quantumchamber.collapse.HomeClosure;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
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
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.GenerationSettingsSnapshot;
import dev.quantumchamber.universe.Minecraft121SettingsLifecycle;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTestException;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.Vec3d;

/**
 * M8 T9：已選一般門的列，不經走廊，由正式的 journal 入口與邊一步一步走到塌縮狀態：入場（ARMING）→ SUPERPOSITION → 追加候選 → 選一般門 → 逐位返還 → 清租約 → COLLAPSING → 開通道 → 跨越或封存。
 * 候選由正式的推導產生，選中的預設是 NEW。A、當站 B 與參與者（{@link HomeEntry} 的全部玩家）只讀使用。
 * <p>HomePassage 依 testmod 既有的 opt-in 只推進登記過的 SID；這裡不登記，所以列只由回程終局 owner（{@link HomeClosure}）處理。
 * <p>M8 T10：讓 HomePassage 推進的旅程（走廊出發的，或登記過的 fixture 列）共用的等待與動作也在這裡。
 */
final class M7ExploreFixture {
    private static final String FIXTURE = "M8_T9_FIXTURE：";

    private M7ExploreFixture() {}

    /** 全員已返還、租約已清的 checked COLLAPSING，目的地是新的宇宙；選定與提交的時間都是 {@code at}。{@code slot} 在同一個案內不重複。 */
    static HomeSessionRecord collapsing(HomeEntry e, int slot, long at) { return collapsing(e, slot, at, QuantumCandidate.New.class); }

    /** 同上，選中的候選是 {@code kind}。EXISTING 的目的地來自當時的 discovery，裡面要有當站以外的宇宙。 */
    static HomeSessionRecord collapsing(HomeEntry e, int slot, long at, Class<? extends QuantumCandidate> kind) {
        var sid = UUID.randomUUID();
        var gate = (SuperpositionSessionManager) ChamberSessions.gateway();
        var people = e.f.players.stream().map(connection -> connection.player())
                .map(player -> new Participant(player.getUuid(), player.getPos(), Vec3d.ZERO, 0, 0, new NbtCompound(), false)).toList();
        int x = 670000 + slot * 1000;
        var lease = new SpaceLease(slot, new BlockBox(x, 64, 670000, x + 6, 70, 670006));
        var home = home(-1, -1, List.of());
        var offers = offers(e, sid, kind);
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
    static Home home(long committedAt, long openedAt, List<UUID> crossed) {
        return new Home(new Unselected(), committedAt, openedAt, openedAt < 0 ? -1 : openedAt + 1200, crossed, List.of(), Optional.empty(), -1, new None(), Optional.empty());
    }

    // ---------------------------------------------------------------- M8 T10：HomePassage 推進的旅程

    /** 已寫入的目的宇宙。 */
    static UniverseId destination(HomeSessionRecord row) {
        if (row.explore().orElseThrow().destination() instanceof Destination.Universe universe) return universe.id();
        throw new GameTestException("DESTINATION_NOT_WRITTEN：列沒有目的宇宙：" + row);
    }

    /** 目的宇宙的主世界；還沒物化時是 null。 */
    static ServerWorld world(HomeEntry e, UniverseId id) { return e.server.getWorld(UniverseKeys.world(id, DimensionRole.OVERWORLD)); }

    /** 這座艙在 {@code id} 的投影紀錄狀態；沒有時是 {@code ABSENT}。 */
    static String projection(HomeEntry e, UniverseId id) {
        return CollapseAuthorities.get(e.server).projection(e.chamber, id).value().map(entry -> entry.status().name()).orElse("ABSENT");
    }

    static boolean ledgerConfirmed(HomeEntry e) { return !CollapseAuthorities.get(e.server).unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER); }

    /**
     * 讓一個檔案權威像寫出之後讀回失敗那樣處於未確認：內容不變，收斂要等退避。回傳解除退避的動作；之後的收斂由 production 自己做。案結束時仍未確認，就在這裡收斂，不留給後面的案。
     */
    static Runnable unconfirm(HomeEntry e, CollapseAuthorities.Authority authority) {
        var authorities = CollapseAuthorities.get(e.server);
        var slot = M4CandidateTestAccess.get(authorities, switch (authority) {
            case DISCOVERY -> "discovery";
            case ALLOCATION_LEDGER -> "allocation";
            case PROJECTION_LEDGER -> "projection";
            case CATALOG -> throw new IllegalArgumentException("catalog 不是檔案權威");
        });
        var backoff = (CollapseBackoff) M4CandidateTestAccess.get(slot, "backoff");
        e.hooks.add(() -> {
            if (!authorities.unconfirmed(authority)) return;
            backoff.reset();
            authorities.convergeIfNeeded(authority);
        });
        M4CandidateTestAccess.set(slot, "unconfirmed", true);
        backoff.failed(e.server.getTicks());
        e.c.assertTrue(authorities.unconfirmed(authority), "M8_T10_FIXTURE：" + authority + " 未確認");
        return backoff::reset;
    }

    /**
     * M8 T11：當站在投影 ledger 的紀錄換成相反的朝向，當站因此是 ENTRY_AUTHORITY_INVALID；艙體與物理訊號不變。只換記憶體中已確認的內容，檔案不動，期間不可以再寫投影。回傳還原的動作，
     * 案結束時也會還原。
     */
    @SuppressWarnings("unchecked")
    static Runnable mismatchStation(HomeEntry e) {
        var slot = M4CandidateTestAccess.get(CollapseAuthorities.get(e.server), "projection");
        var original = M4CandidateTestAccess.get(slot, "current");
        e.c.assertTrue(original == M4CandidateTestAccess.get(slot, "confirmed") && ledgerConfirmed(e), "M8_T11_FIXTURE：投影 ledger 已確認");
        var nbt = ((Function<Object, NbtCompound>) M4CandidateTestAccess.get(slot, "encode")).apply(original);
        for (var element : nbt.getList("Entries", NbtElement.COMPOUND_TYPE)) {
            var entry = (NbtCompound) element;
            if (entry.getUuid("ChamberUuid").equals(e.chamber) && entry.getUuid("UniverseId").equals(e.entry.universeId().value())) entry.putString("OutwardFacing", e.frame.outwardFacing().getOpposite().name());
        }
        var changed = ((Function<NbtCompound, Object>) M4CandidateTestAccess.get(slot, "decode")).apply(nbt);
        Runnable restore = () -> { for (var field : List.of("current", "confirmed")) if (M4CandidateTestAccess.get(slot, field) == changed) M4CandidateTestAccess.set(slot, field, original); };
        e.hooks.add(restore);
        for (var field : List.of("current", "confirmed")) M4CandidateTestAccess.set(slot, field, changed);
        var status = HomeEndpointAuthority.inspectEntry(e.server, e.entry);
        e.c.assertTrue(status == HomeEndpointAuthority.EntryStatus.ENTRY_AUTHORITY_INVALID, "M8_T11_FIXTURE：當站的投影紀錄錯配：" + status);
        return restore;
    }

    /** 這個 SID 在 HomePassage 的記憶體簿記；第一次推進之前沒有。 */
    static Object passageRow(HomeEntry e, UUID sid) {
        var service = ((Map<?, ?>) M4CandidateTestAccess.get(CollapseService.class, "INSTANCES")).get(e.server);
        return ((Map<?, ?>) M4CandidateTestAccess.get(M4CandidateTestAccess.get(service, "homePassage"), "rows")).get(sid);
    }

    /** 這個 SID 在 HomePassage 的退避（被拒的寫入、可重試的封存）。 */
    static CollapseBackoff passageBackoff(HomeEntry e, UUID sid) { return (CollapseBackoff) M4CandidateTestAccess.get(passageRow(e, sid), "backoff"); }

    /** 讓 {@code backoff} 現在就期滿；延遲的長度不變，所以下一次失敗照樣加倍。 */
    static void elapse(HomeEntry e, CollapseBackoff backoff) { M4CandidateTestAccess.set(backoff, "retryAtTick", (long) e.server.getTicks()); }

    static HomeSessionRecord withCrossed(HomeSessionRecord ready, List<UUID> crossed) {
        var h = ready.home();
        return ready.withHome(SessionState.PASSAGE_READY, home(h.committedAtGameTime(), h.passageOpenedAtGameTime(), crossed));
    }

    /** 一般門旅程不碰原艙：沒有借過、也沒有持有原艙的票，沒有參與者到過 A 的世界，A 的 Controller 也沒有鎖成要玩家重新關門。 */
    static void requireRootUntouched(HomeEntry e, String label) {
        int tickets = e.homeRootTickets(), acquires = M7HomeProbe.rootAcquires(e.chamber);
        boolean visited = e.f.players.stream().anyMatch(connection -> connection.player().getServerWorld() == e.a), latched = e.f.controller().rearmRequiresPlayerClose();
        if (tickets != 0 || acquires != 0 || visited || latched)
            throw new GameTestException("HOME_PATH_TAKEN（" + label + "）：一般門旅程不得走 HOME 的流程：tickets=" + tickets + " acquires=" + acquires + " visitedA=" + visited + " latchedA=" + latched + " row=" + e.homeRow());
    }

    /** 別人跨越或傳送失敗時，第 {@code index} 位參與者沒有收到任何提示；他的 HUD 要先讀空。 */
    static void requireNotTold(HomeEntry e, int index, String label) {
        var seen = M7HomeEntryGameTests.hud(e.c, e.f.players.get(index), label);
        e.c.assertTrue(seen.overlays().isEmpty() && seen.titles().isEmpty(), "OTHER_PLAYER_TOLD（" + label + "）：提示只給跨越的那一位：" + seen);
    }

    /** 選定之後提交 COLLAPSING：同一筆寫入由候選推導的目的地，候選與選擇不變。{@code each} 每 tick 執行一次。 */
    static void awaitCommitted(HomeEntry e, HomeSessionRecord selected, String label, Runnable each, Consumer<UniverseId> then) {
        var explore = selected.explore().orElseThrow();
        var expected = explore.withDestination(Destination.of(explore.candidateLedger().getFirst().candidate()));
        M7HomeClosureGameTests.until(e.c, label + "/committed", 60, () -> {
            each.run();
            return M7HomePassageSupport.collapsing(e.homeRow(), e.journal, selected.sessionUuid());
        }, e.step(() -> {
            var row = e.homeRow();
            e.c.assertTrue(row.explore().equals(Optional.of(expected)) && row.home().equals(home(row.home().committedAtGameTime(), -1, List.of()))
                    && row.home().committedAtGameTime() >= selected.selectedAtGameTime(), "COMMIT_WRONG（" + label + "）：提交只改狀態、時間與目的地：" + row);
            then.accept(destination(row));
        }), e.step(() -> { throw new GameTestException("GENERAL_NOT_COMMITTED（" + label + "）：選定一般門之後沒有提交 COLLAPSING：" + e.homeRow()); }));
    }

    /** 等目的宇宙物化（RESOLVE）；{@code bound} 要涵蓋還沒完成的返還與清理。 */
    static void awaitDestination(HomeEntry e, UniverseId id, int bound, String label, Runnable each, Consumer<ServerWorld> then) {
        M7HomeClosureGameTests.until(e.c, label + "/materialized", bound, () -> {
            each.run();
            return world(e, id) != null;
        }, e.step(() -> then.accept(world(e, id))), e.step(() -> {
            throw new GameTestException("DESTINATION_NOT_MATERIALIZED（" + label + "）：目的宇宙沒有物化：row=" + e.homeRow() + " " + (e.homeRow() == null ? "" : e.spaceDiagnostics(e.homeRow().sessionUuid())));
        }));
    }

    /** 同步生成目的世界的預載範圍（由測試自己算出的範圍）。只生成地形，不加票。 */
    static void generate(HomeEntry e, ServerWorld world) {
        for (var chunk : M5GameTestSupport.preloadArea(e.frame)) world.getChunk(chunk.x, chunk.z);
    }

    /** 等 checked PASSAGE_READY，而且當站的門已是 passable 膜；把開通道的列交給 {@code then}。 */
    static void awaitReady(HomeEntry e, UUID sid, String label, Runnable each, Consumer<HomeSessionRecord> then) {
        var passable = DoorState.passable(e.frame.outwardFacing());
        M7HomeClosureGameTests.until(e.c, label + "/ready", 800, () -> {
            each.run();
            boolean open = M7HomePassageSupport.doorIs(e.b, e.frame, passable), ready = M7HomePassageSupport.ready(e.homeRow(), e.journal, sid);
            if (open && !ready) throw new GameTestException("PASSABLE_BEFORE_READY（" + label + "）：還沒開通道，當站的門卻能穿過：" + e.homeRow());
            return ready && open;
        }, e.step(() -> then.accept(e.homeRow())), e.step(() -> {
            throw new GameTestException("READY_NOT_REACHED（" + label + "）：沒有開通道：row=" + e.homeRow() + " door=" + M7HomePassageSupport.door(e.b, e.frame));
        }));
    }

    /** 第 {@code index} 位參與者走過當站門的中線：這個 tick 在內側，下一個 tick 在外側，再下一個 tick 執行 {@code then}。 */
    static void stepAcross(HomeEntry e, int index, float yaw, float pitch, Runnable then) { stepAcross(e, List.of(index), yaw, pitch, then); }

    /** 同上，{@code indices} 各位在同一個 tick 一起走。每一步只排一筆 callback：分開各排一筆時，他們可能差一個 tick。 */
    static void stepAcross(HomeEntry e, List<Integer> indices, float yaw, float pitch, Runnable then) {
        Consumer<Double> stand = z -> {
            for (int index : indices) M5GameTestSupport.standInDoorway(e.player(index), e.frame, M7HomePassageSupport.column(index), 1, z, yaw, pitch, Vec3d.ZERO);
        };
        stand.accept(M7HomePassageSupport.INSIDE_MIDLINE);
        e.nextTick(() -> {
            stand.accept(M7HomePassageSupport.OUTSIDE_MIDLINE);
            e.nextTick(then);
        });
    }

    /** {@link #stepAcross} 的那一位在 {@code world} 的同一個 XYZ。 */
    static boolean arrived(HomeEntry e, int index, ServerWorld world) {
        var landing = ChamberSpaceCoordinates.position(e.frame, M7HomePassageSupport.column(index), 1, M7HomePassageSupport.OUTSIDE_MIDLINE);
        return M7HomePassageSupport.inWorld(e.player(index), world) && e.player(index).getPos().squaredDistanceTo(landing) < 1e-9;
    }

    /** 等這一趟的列移除、艙解除占用；下一個 tick 目的世界的票也已釋放。 */
    static void awaitGone(HomeEntry e, UUID sid, ServerWorld destination, String label, Runnable then) {
        M7HomeClosureGameTests.until(e.c, label + "/gone", 300, () -> e.homeRow() == null && !e.journal.allSessions().containsKey(sid)
                && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(e.server, e.chamber), e.step(() -> e.nextTick(() -> {
            var left = M5GameTestSupport.destinationTickets(destination, sid);
            e.c.assertTrue(left.isEmpty(), "DESTINATION_TICKET_LEAKED（" + label + "）：這一趟結束之後，目的世界的票要釋放：" + left);
            then.run();
        })), e.step(() -> { throw new GameTestException("TRIP_NOT_CLOSED（" + label + "）：這一趟沒有收尾：" + e.homeRow()); }));
    }

    /** 第 {@code index} 位參與者經終局 owner 的正式入口結束這一趟（不經門），再等 {@link #awaitGone}。 */
    static void finishTrip(HomeEntry e, int index, ServerWorld destination, String label, Runnable then) {
        var row = e.homeRow();
        var phase = row.state() == SessionState.PASSAGE_READY ? HomeClosure.DoorPhase.PASSAGE : HomeClosure.DoorPhase.PREPARE;
        var used = HomeClosure.onParticipantClose(e.server, row, e.player(index), phase, e.server.getOverworld().getTime());
        e.c.assertTrue(used == ChamberCollapsePort.DoorUse.HANDLED, "M8_T10_FIXTURE（" + label + "）：參與者結束這一趟：" + used + " " + row.state());
        awaitGone(e, row.sessionUuid(), destination, label, then);
    }

    /** 不是參與者的玩家；案結束時斷線。 */
    static ConnectedGameTestPlayer visitor(HomeEntry e) {
        var visitor = new ConnectedGameTestPlayer(e.a);
        e.hooks.add(visitor::close);
        return visitor;
    }

    static void place(HomeEntry e, ConnectedGameTestPlayer visitor, ServerWorld world, Vec3d spot) {
        e.c.assertTrue(new SessionTransferService().move(visitor.player(), world, spot, Vec3d.ZERO, 0, 0) && visitor.player().getServerWorld() == world, "M8_T10_FIXTURE：移動非參與者：" + spot);
        visitor.player().setVelocity(Vec3d.ZERO);
        try { visitor.confirmTeleport(); }
        catch (IllegalStateException none) { /* 沒有待確認的原生傳送封包 */ }
    }

    /** 門外兩格：不在門口，也不在艙內。 */
    static Vec3d front(HomeEntry e) { return Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(e.frame, 3, 1, 0).offset(e.frame.outwardFacing(), 2)); }

    record Offers(CandidatePolicySnapshot context, List<CandidateLedgerEntry> doors) {}

    /** 以當站為來源凍結的 context，以及推導出的前兩扇候選是 {@code kind} 的門（選定時 ledger 才真的會縮小）。 */
    private static Offers offers(HomeEntry e, UUID sid, Class<? extends QuantumCandidate> kind) { return offers(e.server, e.entry.universeId(), sid, kind); }

    /** 同上，當站是宇宙 {@code station}（M9 T13：不經 {@link HomeEntry} 造列的 fixture 也用）。 */
    static Offers offers(MinecraftServer server, UniverseId stationId, UUID sid, Class<? extends QuantumCandidate> kind) {
        try {
            var root = server.getSavePath(WorldSavePath.ROOT);
            var entropy = CandidateEntropyState.loadOrCreate(root, true);
            var discovery = UniverseDiscoveryState.load(root);
            var source = new SourceFamilyRef.Catalog(stationId, DimensionRole.OVERWORLD);
            var context = M6CandidatePolicySelector.forProjectionDeparture(server).freeze(discovery.watermark(), entropy.entropyFingerprint(), source);
            var station = UniverseRegistryState.get(server).flushedRecords().get(stationId).generation();
            var settings = new SourceGenerationSnapshot(station.rootWorldSeed(), GenerationSettingsSnapshot.fromNbt(station.targetSettingsSnapshot()));
            var resolver = new CandidateResolver(entropy, Minecraft121SettingsLifecycle.registry(), () -> Minecraft121SettingsLifecycle.acquire(server));
            var pool = discovery.eligibleSnapshot(context.discoveryWatermark(), source);
            var doors = new ArrayList<CandidateLedgerEntry>();
            for (int index = 2; doors.size() < 2; index++) {
                if (index >= 2 + 512) throw new GameTestException(FIXTURE + "推不出兩扇 " + kind.getSimpleName() + " 的門（試了 512 個 key）");
                var key = new DoorKey(sid, index, DoorKey.DoorWallSide.NEGATIVE_LATERAL);
                var candidate = resolver.resolve(key, context, pool, () -> settings);
                if (kind.isInstance(candidate)) doors.add(new CandidateLedgerEntry(key, candidate));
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
    static void abandon(HomeEntry e, UUID sid) {
        if (!(e.journal.allFlushedSessions().get(sid) instanceof HomeSessionRecord row) || !(row.home().closeIntent() instanceof None)) return;
        var phase = row.state() == SessionState.PASSAGE_READY ? HomeClosure.DoorPhase.PASSAGE : HomeClosure.DoorPhase.PREPARE;
        for (var connection : e.f.players)
            if (HomeClosure.onParticipantClose(e.server, row, connection.player(), phase, e.server.getOverworld().getTime()) == ChamberCollapsePort.DoorUse.HANDLED) return;
        M4CandidateTestAccess.removeMeasuredForTeardown(e.server, sid);
    }
}
