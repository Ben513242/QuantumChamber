package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomeEntryGameTests.DEAD_CHAMBER;
import static dev.quantumchamber.gametest.M7HomeEntryGameTests.hud;
import static dev.quantumchamber.gametest.M7HomeEntryGameTests.requireCloseHint;
import static dev.quantumchamber.gametest.M7HomePassageSupport.INSIDE_B;
import static dev.quantumchamber.gametest.M7HomePassageSupport.comparator;
import static dev.quantumchamber.gametest.M7HomePassageSupport.holdBTicking;
import static dev.quantumchamber.gametest.M7HomePassageSupport.moveLive;
import static dev.quantumchamber.gametest.M7HomePassageSupport.plainDoor;
import static dev.quantumchamber.gametest.M7HomePassageSupport.power;
import static dev.quantumchamber.gametest.M7HomePassageSupport.useDoor;

import dev.quantumchamber.candidate.CandidateSelection;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.chamber.ChamberActivationService;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessionGateway.Presence;
import dev.quantumchamber.chamber.ChamberSessionGateway.StartResult;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.M7HomeFeedback;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.gametest.mixin.ChunkTicketManagerTestAccessor;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.Minecraft121SettingsLifecycle;
import dev.quantumchamber.universe.UniverseId;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientStatusC2SPacket;
import net.minecraft.resource.LifecycledResourceManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * M8 T6：從投影艙同步出發、Dead Chamber、{@code /reload} 失敗之後照樣出發，以及未選定時回當站（M8 spec 第 2、6 節，V02、V03、V10、V17 的重試記號）。B 是 fixture 造出的確認合法 COMPLETE 投影
 * （{@link HomeEntry}），協調器的 B 分支以 {@link M7HomeProbe#enableEntry} 依 B 端點開放。入場需要原生玩家 checkpoint，所以全部是 Windows 案。
 */
public final class M7ExploreDepartureGameTests implements FabricGameTest {
    private static final String ENTRY_UNVERIFIED = M7HomeFeedback.key(M7HomeFeedback.Reason.ENTRY_UNVERIFIED);

    private static SuperpositionSessionManager gate() { return (SuperpositionSessionManager) ChamberSessions.gateway(); }

    /**
     * 各案的起點：B 的 Controller 已完成 load-sync（之前的 neighbor update 不刷新），chunk 由測試票保持 tick；B 斷電、開放協調器的 B 分支之後執行 {@code then}，之後 B 一上電就會
     * 在同一次刷新評估出發。
     */
    private static void ready(HomeEntry e, String label, Runnable then) {
        holdBTicking(e.b, e.frame, e.hooks);
        M7HomeClosureGameTests.until(e.c, label + "/b_ready", 200, () -> M7HomePassageSupport.entryTicking(e.b, e.frame) && M7HomePassageSupport.loadSynced(e.bController), e.step(() -> {
            power(e.b, e.frame, false);
            M7HomePassageSupport.enableEntry(e.b, e.frame, e.hooks);
            then.run();
        }), e.timeout(label + "/b_ready"));
    }

    // ---------------------------------------------------------------- V02：同步出發、不檢查 A

    /**
     * A 依序是斷電、停用、側牆拆一格，最後一座的 A 在沒有載入的 chunk：B 上電的同一次刷新都出發（checked ARMING、7），並走到 SUPERPOSITION。出發到返還整段期間 A 世界的
     * {@code quantumchamber_home_root} 票數恆為 0：取票入口一次都沒有被呼叫（{@link M7HomeProbe#rootAcquires}，取了又放也算），每個 tick 的票數也是 0；沒有「正在檢查原艙…」，
     * 也沒有其他提示。每次以 B 斷電返還。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_departure_skips_root_check_windows", tickLimit = 4000)
    public void projection_departure_skips_root_check(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, false);
        e.guard(() -> {
            var label = "projection_departure_skips_root_check";
            var root = new M7HomeEntryGameTests.RootFaults(e);
            hooks.add(root::restoreAll);
            var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(e.server).registry());
            hooks.add(() -> lifecycle.setEnabled(e.chamber, true));
            var tickets = new int[1];
            Runnable sample = () -> tickets[0] = Math.max(tickets[0], e.homeRootTickets());
            ready(e, label, () -> departs(c, e, "LOW", RootStatus.LOW, sample, tickets, () -> {
                e.f.power();
                c.assertTrue(lifecycle.setEnabled(e.chamber, false), "M8_T6_PRECONDITION：A 停用");
                departs(c, e, "DISABLED", RootStatus.DISABLED, sample, tickets, () -> {
                    c.assertTrue(lifecycle.setEnabled(e.chamber, true), "M8_T6_PRECONDITION：A 重新啟用");
                    root.breakWall();
                    departs(c, e, "INVALID_STRUCTURE", RootStatus.INVALID_STRUCTURE, sample, tickets, () -> {
                        root.restoreWall();
                        unloadedRoot(c, e, label, sample, tickets);
                    });
                });
            }));
        });
    }

    /** 一次出發：A 已處於 {@code status}，B 上電 → checked ARMING、7 → SUPERPOSITION，期間沒有 A 的票與提示 → B 斷電返還 → {@code then}。 */
    private static void departs(TestContext c, HomeEntry e, String step, RootStatus status, Runnable sample, int[] tickets, Runnable then) {
        c.assertTrue(HomeEndpointAuthority.checkRoot(e.server, e.root, true) == status, "M8_T6_PRECONDITION：A 是 " + status + "：" + HomeEndpointAuthority.checkRoot(e.server, e.root, true));
        var connection = e.f.players.getFirst();
        hud(c, connection, step + "（之前）");
        power(e.b, e.frame, true);
        var sid = e.requireArming("DEPARTURE_BLOCKED_BY_ROOT（" + step + "）").sessionUuid();
        c.assertTrue(comparator(e.b, e.frame) == 7, "DEPARTURE_BLOCKED_BY_ROOT（" + step + "）：出發之後 B 7：" + comparator(e.b, e.frame));
        M7HomeClosureGameTests.until(c, "departure/" + step, 400, () -> { sample.run(); return e.superpositionReady(); }, e.step(() -> {
            requireNoRootCheck(c, e.chamber, step, tickets, hud(c, connection, step + "（出發到走廊）"));
            e.lowCancel(sid, "departure/" + step, sample, () -> {
                requireNoRootTicket(c, e.chamber, step + "（返還）", tickets);
                then.run();
            });
        }), e.timeout("departure/" + step));
    }

    private static void requireNoRootTicket(TestContext c, UUID chamber, String step, int[] tickets) {
        c.assertTrue(M7HomeProbe.rootAcquires(chamber) == 0 && tickets[0] == 0, "ROOT_TICKET_TAKEN（" + step + "）：從投影艙出發不得取 A 的票：acquires=" + M7HomeProbe.rootAcquires(chamber)
                + " 最多 " + tickets[0] + " 張");
    }

    private static void requireNoRootCheck(TestContext c, UUID chamber, String step, int[] tickets, M7HomeEntryGameTests.Hud shown) {
        requireNoRootTicket(c, chamber, step, tickets);
        c.assertTrue(shown.overlays().isEmpty() && shown.titles().isEmpty(), "ROOT_CHECK_MESSAGE（" + step + "）：出發不檢查 A，沒有提示：" + shown);
    }

    /**
     * 第 4 種 A：只登記在 registry（遠處，沒有任何 chunk 載入），同座標的 B 投影已確認 COMPLETE。沿用 {@code e} 的參與者，移到這座 B 之後以同樣方式出發；出發、入場與返還
     * 期間每個 tick 核對：A 艙體（外擴 4 格）涵蓋的 chunk 都不載入，也沒有任何種類的票。
     */
    private static void unloadedRoot(TestContext c, HomeEntry e, String label, Runnable sample, int[] tickets) {
        var step = "UNLOADED";
        var a = e.server.getOverworld();
        var frame = new ChamberFrame(e.frame.controllerPos().add(4096, 0, 0), e.frame.outwardFacing());
        var chamber = ChamberRegistryState.get(e.server).registry().registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, frame).chamberUuid();
        var id = UniverseId.of(UUID.randomUUID());
        var b = M6ProfileProbePhases.fixtureSource(e.server, id, "normal");
        var controller = completeProjection(c, e, b, chamber, id, frame);
        M7HomePassageSupport.enableEntry(b, frame, e.hooks);
        var connection = e.f.players.getFirst();
        c.assertTrue(new SessionTransferService().move(connection.player(), b, Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(frame, 1, 1, 3)), Vec3d.ZERO, 0, 0), "參與者移到第二座 B 艙內");
        M7HomeSelectGameTests.ack(connection);
        holdBTicking(b, frame, e.hooks);
        M7HomeClosureGameTests.until(c, label + "/" + step + "/b_ready", 200, () -> M7HomePassageSupport.entryTicking(b, frame) && M7HomePassageSupport.loadSynced(controller),
                e.step(() -> departsFromUnloaded(c, e, label + "/" + step, a, b, controller, frame, chamber, sample, tickets)), e.timeout(label + "/" + step + "/b_ready"));
    }

    /** {@link #unloadedRoot} 在第二座 B 就緒之後的本體。 */
    private static void departsFromUnloaded(TestContext c, HomeEntry e, String label, ServerWorld a, ServerWorld b, ChamberControllerBlockEntity controller, ChamberFrame frame,
            UUID chamber, Runnable sample, int[] tickets) {
        var step = "UNLOADED";
        BooleanSupplier unloaded = () -> untouched(a, frame);
        var connection = e.f.players.getFirst();
        var player = connection.player();
        c.assertTrue(unloaded.getAsBoolean() && gate().entryVerified(b, controller), "M8_T6_PRECONDITION：A 沒有載入、沒有票，B 已核實");
        hud(c, connection, step + "（之前）");
        power(b, frame, true);
        var sid = M7HomeCorridorGameTests.requireArming(c, e.server, chamber, "DEPARTURE_BLOCKED_BY_ROOT（" + step + "）").sessionUuid();
        e.settleOnFailure(chamber, b, controller);
        Runnable watch = () -> {
            sample.run();
            if (!unloaded.getAsBoolean()) throw new GameTestException("ROOT_CHUNK_LOADED：從投影艙出發到返還，都不得載入 A 的 chunk 或在那裡放票");
        };
        M7HomeClosureGameTests.until(c, label, 400, () -> {
            watch.run();
            var row = M7HomeCorridorGameTests.homeRow(e.server, chamber);
            return row != null && row.state() == SessionState.SUPERPOSITION && player.getServerWorld() == e.corridor() && e.pages.currentMappings(sid).epoch() == 1;
        }, e.step(() -> {
            requireNoRootCheck(c, chamber, step, tickets, hud(c, connection, step + "（出發到走廊）"));
            M7HomeCorridorGameTests.lowCancel(c, b, frame, chamber, sid, label, watch, e::step, () -> {
                requireNoRootTicket(c, chamber, step + "（返還）", tickets);
                c.assertTrue(player.getServerWorld() == b && ChamberOccupantService.contains(ChamberGeometry.interiorBox(frame), player.getBoundingBox()) && unloaded.getAsBoolean() && M7HomeProbe.rootAcquires(chamber) == 0,
                        "ROOT_CHUNK_LOADED：返還之後參與者在 exact B，A 仍沒有載入：" + player.getServerWorld().getRegistryKey().getValue() + " " + player.getPos());
                e.finish();
            });
        }), e.step(() -> { throw new GameTestException("DEPARTURE_NOT_ENTERED（" + step + "）：row=" + M7HomeCorridorGameTests.homeRow(e.server, chamber)); }));
    }

    /** A 艙體外擴 4 格（與 {@code holdChunks} 同範圍，涵蓋選門檢查要載入的 chunk）涵蓋的每個 chunk 都沒有載入，ticket 表在那些位置也沒有任何票。 */
    private static boolean untouched(ServerWorld a, ChamberFrame frame) {
        var tickets = ((ChunkTicketManagerTestAccessor) a.getChunkManager().chunkLoadingManager.getTicketManager()).quantumchamberTest$getTicketsByPosition();
        var bounds = ChamberGeometry.bounds(frame);
        for (int x = (bounds.getMinX() - 4) >> 4; x <= (bounds.getMaxX() + 4) >> 4; x++) for (int z = (bounds.getMinZ() - 4) >> 4; z <= (bounds.getMaxZ() + 4) >> 4; z++) {
            var held = tickets.get(ChunkPos.toLong(x, z));
            if (a.getChunkManager().getWorldChunk(x, z) != null || held != null && !held.isEmpty()) return false;
        }
        return true;
    }

    /** 比照 {@link HomeEntry} 建一座已確認 COMPLETE 的投影（門關著、沒有電），回傳它的 Controller。 */
    private static ChamberControllerBlockEntity completeProjection(TestContext c, HomeEntry e, ServerWorld b, UUID chamber, UniverseId id, ChamberFrame frame) {
        var authorities = CollapseAuthorities.get(e.server);
        var index = ProjectionProtectionIndex.get(e.server);
        var pending = authorities.writeProjection(new ProjectionLedger.Entry(chamber, id, DimensionRole.OVERWORLD, frame.controllerPos(), frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
        index.confirmed(pending);
        e.hooks.add(M7HomeClosureGameTests.holdChunks(b, frame));
        c.assertTrue(ProjectionWriter.write(b, frame, ProjectionWriter.Mode.FIRST_WRITE).status() == ProjectionWriter.Status.WRITTEN, "正式投影寫入");
        var controller = (ChamberControllerBlockEntity) b.getBlockEntity(frame.controllerPos());
        controller.setInstanceKind(ChamberInstanceKind.PROJECTION);
        index.confirmed(authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE)));
        c.assertTrue(new ChamberDoorService().applyTarget(b, frame, ChamberDoorService.DoorState.CLOSED).succeeded(), "門關上（封艙）");
        return controller;
    }

    /**
     * 同步出發的契約（M8 spec 2.1）：正式 gateway 的 {@code start} 回 STAGING 的當下，flushed 已有 checked ARMING 的 M8 列（磁碟上的原始 NBT 是 RecordVersion 3、
     * TravelCapabilityVersion 2），候選 context 的來源是 CATALOG(當站)、ledger 是空的、沒有選擇；暫占已由 runtime 取代，當站來源票恰一張，全員還在 B。之後同艙不能再出發，
     * 正式取消返回 B。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_departure_checked_arming_windows", tickLimit = 1200)
    public void projection_departure_checked_arming_before_return(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 2, hooks, false);
        e.guard(() -> {
            var label = "projection_departure_checked_arming_before_return";
            var pos = e.frame.controllerPos();
            // M8 T9 fix2：本案不等 B 就緒就出發；先生成 B 的鄰近區塊，取消之後的收尾才不必等地形。
            M7HomePassageSupport.generateB(e.b, e.frame);
            var result = gate().start(e.b, e.bController, e.ids());
            c.assertTrue(result == StartResult.STAGING, "DEPARTURE_REJECTED：合法的 B 必須受理：" + result);
            var row = e.requireArming("NO_CHECKED_ARMING_AT_RETURN");
            var sid = row.sessionUuid();
            var disk = M7HomeCorridorGameTests.diskRow(e.server, sid);
            c.assertTrue(row.explore().isPresent() && disk != null && disk.getInt("RecordVersion") == 3 && disk.getInt("TravelCapabilityVersion") == 2,
                    "NOT_RECORD_VERSION_3：出發建立的是 M8 列：row=" + row + " disk=" + disk);
            var explore = row.explore().orElseThrow();
            c.assertTrue(explore.candidateContext().sourceFamilyRef().equals(new SourceFamilyRef.Catalog(e.entry.universeId(), DimensionRole.OVERWORLD)),
                    "SOURCE_NOT_STATION：候選 context 的來源必須是 CATALOG(當站)：" + explore.candidateContext().sourceFamilyRef());
            c.assertTrue(explore.candidateLedger().isEmpty() && explore.candidateSelection() instanceof CandidateSelection.Selectable
                    && explore.destination() instanceof HomeSessionRecord.Destination.None && explore.sealedReason().isEmpty()
                    && row.home().selection() instanceof HomeSessionRecord.Unselected, "ARMING_NOT_EMPTY：剛出發的列是空 ledger、沒有選擇：" + row);
            c.assertTrue(row.entryEndpoint().equals(e.entry) && row.rootAnchor().equals(e.root) && row.spaceLeases().size() == 1 && row.participants().size() == 2
                    && e.ids().stream().allMatch(id -> e.inB(e.server.getPlayerManager().getPlayer(id))), "Entry 是 exact B、Root 是 A、一筆租約，全員還在 B：" + row);
            c.assertTrue("HomeRuntime".equals(M7HomeCorridorGameTests.ownerType(e.chamber)) && e.homeRootTickets() == 0 && M7HomeProbe.rootAcquires(e.chamber) == 0
                    && !e.bController.candidateRetryRequiresLow(),
                    "PROVISIONAL_NOT_REPLACED：回傳時暫占已由 runtime 取代、沒有 A 的票、不設重試記號：" + M7HomeCorridorGameTests.ownerType(e.chamber));
            e.assertSourceTicketOnB(sid);
            c.assertTrue(gate().localPresence(e.b, pos) == Presence.ARMING && gate().localPresence(e.a, pos) == Presence.BUSY, "B 是 ARMING、A 是 BUSY");
            c.assertTrue(gate().start(e.b, e.bController, e.ids()) == StartResult.REJECTED && row.equals(e.homeRow()), "同艙一次一趟：再出發被拒、列不變");
            c.assertTrue(!gate().returnToOrigin(e.b, e.bController), "正式取消（返回 B）開始");
            e.awaitReleased(sid, label, null, () -> {
                c.assertTrue(e.ids().stream().allMatch(id -> e.inB(e.server.getPlayerManager().getPlayer(id))) && M7HomeProbe.rootAcquires(e.chamber) == 0, "取消之後全員在 exact B，整段沒有取 A 的票");
                e.finish();
            });
        });
    }

    // ---------------------------------------------------------------- V03：Dead Chamber

    /**
     * 原艙已拆除（A 的 registry 紀錄不在；B 有電、門關、全員有藥效）：比較器 0，一個刷新窗口內不呼叫 start，沒有暫占、走廊、journal 或票；直接呼叫 {@code start} 也被拒。
     * 構成出發嘗試的關門收到 dead_chamber 恰一則。紀錄還在但標成 destroyed 時相同。還原紀錄作正向對照：同一次刷新就出發（7），B 斷電返還。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_dead_chamber_windows", tickLimit = 1200)
    public void dead_chamber_blocks_departure(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, false);
        e.guard(() -> {
            var label = "dead_chamber_blocks_departure";
            var key = e.b.getRegistryKey();
            var pos = e.frame.controllerPos();
            var connection = e.f.players.getFirst();
            var root = new M7HomeEntryGameTests.RootFaults(e);
            hooks.add(root::restoreAll);
            ready(e, label, () -> {
                root.removeRecord();
                var before = e.ownership();
                int calls = M7HomeProbe.entryPassed(key, pos) + M7HomeProbe.entryBlocked(key, pos);
                Runnable dead = () -> {
                    if (comparator(e.b, e.frame) != 0 || M7HomeProbe.entryPassed(key, pos) + M7HomeProbe.entryBlocked(key, pos) != calls || !before.equals(e.ownership()))
                        throw new GameTestException("DEAD_CHAMBER_DEPARTED：原艙已拆除時比較器 0、不呼叫 start、沒有暫占、走廊、journal 或票：comparator=" + comparator(e.b, e.frame)
                                + " calls=" + (M7HomeProbe.entryPassed(key, pos) + M7HomeProbe.entryBlocked(key, pos)) + "/" + calls + " row=" + e.homeRow());
                };
                power(e.b, e.frame, true);
                dead.run();
                M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "原艙已拆除", e::nextTick, dead, () -> {
                    var forced = gate().start(e.b, e.bController, e.ids());
                    c.assertTrue(forced == StartResult.REJECTED, "DEAD_CHAMBER_DEPARTED：直接呼叫 start 也必須拒絕：" + forced);
                    dead.run();
                    requireCloseHint(c, e.b, e.frame, connection, DEAD_CHAMBER, "紀錄不在");
                    dead.run();
                    root.restoreRecord();
                    root.destroyRecord();
                    requireCloseHint(c, e.b, e.frame, connection, DEAD_CHAMBER, "紀錄是 destroyed");
                    dead.run();
                    root.restoreRecord();
                    ChamberControllerBlock.refreshState(e.b, pos);
                    var sid = e.requireArming("RESTORED_ROOT_NOT_DEPARTED（還原紀錄之後）").sessionUuid();
                    c.assertTrue(comparator(e.b, e.frame) == 7, "RESTORED_ROOT_NOT_DEPARTED：出發之後 B 7：" + comparator(e.b, e.frame));
                    e.lowCancel(sid, label, e::finish);
                });
            });
        });
    }

    /**
     * registry 不健康（注入 {@code loadError}；A 的紀錄同時不在，讀起來與拆除一樣）：不能說成原艙已拆除，關門收到 entry_unverified 恰一則，比較器 0、不出發。
     * 注入只在同一個 callback 內：A 的排程刷新遇到不健康的 registry 會丟出。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_unhealthy_registry_windows", tickLimit = 600)
    public void dead_chamber_unhealthy_registry_sends_unverified(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, false);
        e.guard(() -> {
            var root = new M7HomeEntryGameTests.RootFaults(e);
            hooks.add(root::restoreAll);
            ready(e, "dead_chamber_unhealthy_registry_sends_unverified", () -> {
                root.removeRecord();
                var before = e.ownership();
                var registry = ChamberRegistryState.get(e.server);
                try {
                    M4CandidateTestAccess.set(registry, "loadError", "M8_T6_UNHEALTHY_REGISTRY");
                    c.assertTrue(registry.loadError().isPresent() && !gate().entryVerified(e.b, e.bController), "M8_T6_PRECONDITION：registry 不健康，B 未核實");
                    power(e.b, e.frame, true);
                    requireCloseHint(c, e.b, e.frame, e.f.players.getFirst(), ENTRY_UNVERIFIED, "registry 不健康");
                    c.assertTrue(comparator(e.b, e.frame) == 0 && gate().start(e.b, e.bController, e.ids()) == StartResult.REJECTED && before.equals(e.ownership()),
                            "UNVERIFIED_DEPARTED：registry 不健康時比較器 0、不出發、零副作用：" + comparator(e.b, e.frame));
                } finally { M4CandidateTestAccess.set(registry, "loadError", null); }
                // 對照：registry 恢復健康、紀錄仍不在，才是原艙已拆除。
                requireCloseHint(c, e.b, e.frame, e.f.players.getFirst(), DEAD_CHAMBER, "registry 恢復健康");
                e.finish();
            });
        });
    }

    // ---------------------------------------------------------------- /reload 失敗之後

    /**
     * 讓設定 context 因為一次失敗的 reload 而不可用，直到 {@link #restore}。只送 Fabric 的 START／END 事件，走 production 的同一段 listener（比照 {@code M6UniverseReloadGameTests}）。
     * 還原是冪等的，而且只補送需要的事件：RELOADING 時再送 START 會進 POISONED，之後無法恢復。
     */
    private static final class FailedReload {
        private final MinecraftServer server;
        private boolean started, failed;

        FailedReload(MinecraftServer server) { this.server = server; }

        void fail() {
            start();
            end(false);
            failed = true;
        }

        void restore() {
            if (!started && !failed) return;
            if (!started) start();
            failed = false;
            end(true);
            Minecraft121SettingsLifecycle.acquire(server).requireValid();
        }

        boolean unavailable() {
            try { Minecraft121SettingsLifecycle.acquire(server); return false; }
            catch (IllegalStateException unavailable) { return true; }
        }

        private void start() {
            ServerLifecycleEvents.START_DATA_PACK_RELOAD.invoker().startDataPackReload(server, (LifecycledResourceManager) server.getResourceManager());
            started = true;
        }

        private void end(boolean success) {
            ServerLifecycleEvents.END_DATA_PACK_RELOAD.invoker().endDataPackReload(server, (LifecycledResourceManager) server.getResourceManager(), success);
            started = false;
        }
    }

    /**
     * {@code /reload} 失敗之後（設定 context 不可用，直到下一次成功的 reload 或重啟），投影艙照樣出發、走進走廊、點 HOME 門選定（M8 spec 第 6 節「候選失敗不擋 HOME」；M7 的回程本來就
     * 不需要它）。走廊上只有 NEW 的門延後，SOURCE、EXISTING 的門照常可選（D-20）。對照：同一個人在條件齊全的 A 艙內，同一狀態下 A 的 {@code start} 仍被拒、零副作用。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_failed_reload_windows", tickLimit = 2400)
    public void projection_departure_reaches_home_door_after_failed_reload(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var label = "projection_departure_reaches_home_door_after_failed_reload";
            var player = e.player(0);
            var origin = e.f.controller();
            var reload = new FailedReload(e.server);
            hooks.add(reload::restore);
            reload.fail();
            c.assertTrue(reload.unavailable(), "M8_T6_PRECONDITION：失敗的 reload 之後取不到設定 context");
            moveLive(e, 0, e.a, INSIDE_B, "參與者移到 A 艙內（對照）");
            c.assertTrue(new ChamberActivationService().evaluateReadiness(e.a, origin).accepted() && e.a.isReceivingRedstonePower(origin.getPos()) && !origin.rearmRequiresPlayerClose(),
                    "M8_T6_PRECONDITION：A 除了設定 context 之外都符合出發條件");
            var before = e.ownership();
            var refused = gate().start(e.a, origin, e.ids());
            c.assertTrue(refused == StartResult.REJECTED && before.equals(e.ownership()), "ORIGIN_DEPARTED_WITHOUT_CONTEXT：設定 context 不可用時 A 仍拒絕出發、零副作用：" + refused);
            moveLive(e, 0, e.b, INSIDE_B, "參與者回到 B 艙內");
            var result = gate().start(e.b, e.bController, e.ids());
            c.assertTrue(result == StartResult.STAGING, "PROJECTION_BLOCKED_BY_RELOAD：reload 失敗之後投影艙必須照樣出發：" + result);
            var row = e.requireArming("PROJECTION_BLOCKED_BY_RELOAD");
            var sid = row.sessionUuid();
            c.assertTrue(row.explore().isPresent(), "出發建立的是 M8 列：" + row);
            e.awaitSuperposition(label, entered -> {
                var doors = e.candidateKeys(sid);
                var expected = M7ExploreCorridorGameTests.withoutNew(e, sid, doors).keySet();
                c.assertTrue(!expected.isEmpty() && expected.size() < doors.size(), "M8_T8_PRECONDITION：走廊上有 NEW，也有其他候選：" + expected.size() + "/" + doors.size());
                c.assertTrue(e.pages.selectableDoors(sid).equals(expected) && e.ledger(sid).stream().noneMatch(entry -> entry.candidate() instanceof QuantumCandidate.New),
                        "CONTEXT_FAILURE_HID_DOORS：設定 context 不可用時只延後 NEW，SOURCE、EXISTING 的門照常可選：selectable=" + e.pages.selectableDoors(sid).size() + " expected=" + expected.size());
                e.walkHome(sid, player, 11.5);
                M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, player, M7HomeSelectGameTests.doorCell(e, sid)));
                M7HomeClosureGameTests.until(c, label + "/selected", 300, () -> M7HomeSelectGameTests.selected(e, sid), e.step(() -> {
                    c.assertTrue(reload.unavailable(), "M8_T6_PRECONDITION：出發到選定的整段期間，設定 context 都不可用");
                    reload.restore();
                    M7HomeSelectGameTests.awaitDormant(e, sid, label, () -> M7HomeSelectGameTests.closeOut(e, sid, label, e::finish));
                }), e.step(() -> { throw new GameTestException("HOME_NOT_SELECTED：reload 失敗之後點 HOME 門沒有選定：row=" + e.homeRow()); }));
            });
        });
    }

    // ---------------------------------------------------------------- V10：未選定時回當站

    /** 一趟未選定旅程的 A：快照之前各刷新一次 A 的 Controller，讓供電協調維護的外觀一致。 */
    private static Map<String, Object> rootSnapshot(HomeEntry e) {
        ChamberControllerBlock.refreshState(e.a, e.frame.controllerPos());
        return M7HomePassageSupport.chamberSnapshot(e.a, e.frame);
    }

    /** B 上電出發 → SUPERPOSITION → {@code cause} → checked RETURNING → {@link #backAtStation} → {@code then}。 */
    private static void cancelled(TestContext c, HomeEntry e, String step, Map<String, Object> rootBefore, Runnable cause, Runnable then) {
        power(e.b, e.frame, true);
        var sid = e.requireArming("DEPARTURE_REJECTED（" + step + "）").sessionUuid();
        e.awaitSuperposition("unselected/" + step, row -> {
            cause.run();
            awaitReturning(c, e, sid, step, () -> backAtStation(c, e, sid, step, rootBefore, then));
        });
    }

    /**
     * 等這個 SID 轉成 checked RETURNING，它仍是未選定的 M8 列（磁碟上也是 RecordVersion 3，候選 context 沒有在複製時掉）。之後 B 斷電：返還不看電，只是不讓協調器在收尾之後
     * 立刻再出發。
     */
    private static void awaitReturning(TestContext c, HomeEntry e, UUID sid, String step, Runnable then) {
        M7HomeClosureGameTests.until(c, "unselected/" + step + "/returning", 60, () -> e.homeRow() != null && e.homeRow().state() == SessionState.RETURNING, e.step(() -> {
            var row = e.homeRow();
            var disk = M7HomeCorridorGameTests.diskRow(e.server, sid);
            c.assertTrue(row.sessionUuid().equals(sid) && row.home().selection() instanceof HomeSessionRecord.Unselected && row.explore().isPresent() && disk != null
                    && disk.getInt("RecordVersion") == 3, "EXPLORE_LOST_ON_RETURN（" + step + "）：未選定的返還仍是 M8 列：row=" + row + " disk=" + disk);
            if (e.b.isReceivingRedstonePower(e.frame.controllerPos())) power(e.b, e.frame, false);
            then.run();
        }), e.timeout("unselected/" + step + "/returning"));
    }

    /** 列已移除、全員在 exact B（途中沒有到過 A），A 的方塊與容器不變、沒有 latch；B 也不上 latch。 */
    private static void backAtStation(TestContext c, HomeEntry e, UUID sid, String step, Map<String, Object> rootBefore, Runnable then) {
        boolean[] inA = {false};
        e.awaitReleased(sid, "unselected/" + step, () -> inA[0] |= e.f.players.stream().anyMatch(connection -> connection.player().getServerWorld() == e.a), () -> {
            c.assertTrue(!inA[0] && e.ids().stream().allMatch(id -> e.inB(e.server.getPlayerManager().getPlayer(id))), "NOT_BACK_AT_STATION（" + step + "）：全員必須回 exact B、不經過 A：viaA=" + inA[0]);
            var rootNow = rootSnapshot(e);
            c.assertTrue(rootBefore.equals(rootNow) && !e.f.controller().rearmRequiresPlayerClose() && !e.bController.rearmRequiresPlayerClose(),
                    "RETURN_CHANGED_ROOT（" + step + "）：A 不變、兩端都不上 latch：diff=" + M7HomePassageSupport.snapshotDiff(rootBefore, rootNow, e.frame));
            then.run();
        });
    }

    /** {@link #ready} 之後記下 A 的快照，B 上電出發，SUPERPOSITION 時把 SID 與快照交給 {@code then}。 */
    private static void entered(TestContext c, HomeEntry e, String step, BiConsumer<UUID, Map<String, Object>> then) {
        ready(e, "unselected/" + step, () -> {
            M7HomePassageSupport.sealSnapshotFloor(e.a, e.frame);
            var rootBefore = rootSnapshot(e);
            power(e.b, e.frame, true);
            var sid = e.requireArming("DEPARTURE_REJECTED（" + step + "）").sessionUuid();
            e.awaitSuperposition("unselected/" + step, row -> then.accept(sid, rootBefore));
        });
    }

    /** 兩人入走廊、都沒有選門：一人喝牛奶、另一人藥效自然到期、B 斷電，三次都整組回 exact B，列移除、A 不變；失去的藥效不退款。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_unselected_returns_windows", tickLimit = 4000)
    public void unselected_returns_to_station_on_milk_expiry_and_power_loss(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 2, hooks, true);
        var first = e.player(0);
        var second = e.player(1);
        e.guard(() -> ready(e, "unselected", () -> {
            M7HomePassageSupport.sealSnapshotFloor(e.a, e.frame);
            var rootBefore = rootSnapshot(e);
            cancelled(c, e, "牛奶", rootBefore, () -> c.assertTrue(first.clearStatusEffects() && !first.hasStatusEffect(ModEffects.QUANTUM_STATE), "一人喝牛奶"), () -> {
                c.assertTrue(!first.hasStatusEffect(ModEffects.QUANTUM_STATE) && second.hasStatusEffect(ModEffects.QUANTUM_STATE), "BUFF_REFUNDED：喝牛奶的人不退款，另一人保留");
                first.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1_000_000));
                cancelled(c, e, "藥效到期", rootBefore, () -> {
                    second.removeStatusEffect(ModEffects.QUANTUM_STATE);
                    second.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1));
                    // 假連線不經網路 tick，效果不會自己倒數；執行原生 network handler 用的 playerTick，讓它自然到期（比照 M2 的到期案）。
                    second.playerTick();
                    c.assertTrue(!second.hasStatusEffect(ModEffects.QUANTUM_STATE), "另一人的藥效自然到期");
                }, () -> {
                    c.assertTrue(!second.hasStatusEffect(ModEffects.QUANTUM_STATE), "BUFF_REFUNDED：到期的人不退款");
                    second.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1_000_000));
                    cancelled(c, e, "斷電", rootBefore, () -> power(e.b, e.frame, false), e::finish);
                });
            });
        }));
    }

    /** 唯一的參與者在走廊斷線：列轉 RETURNING、保留未返還與占用；重新登入之後才由正式 recovery 送回 exact B，列移除、A 不變。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_unselected_relog_windows", tickLimit = 2400)
    public void unselected_returns_to_station_after_relog(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var step = "重新登入";
            entered(c, e, step, (sid, rootBefore) -> {
                var offline = e.f.players.removeFirst();
                hooks.add(offline::close);
                var profile = offline.player().getGameProfile();
                offline.disconnect();
                awaitReturning(c, e, sid, step, () -> e.hold(10, () -> {
                    var held = e.homeRow();
                    if (held == null || held.participants().getFirst().returned() || !gate().globalChamberBusy(e.server, e.chamber))
                        throw new GameTestException("OFFLINE_RETURNED：離線的人不可當作已返還，艙仍占用：row=" + held);
                }, () -> {
                    var rejoined = new ConnectedGameTestPlayer(e.a, profile);
                    e.f.players.add(rejoined);
                    c.assertTrue(rejoined.player().getServerWorld() == e.corridor(), "前提：照 playerdata 先回到走廊：" + rejoined.player().getServerWorld().getRegistryKey().getValue());
                    backAtStation(c, e, sid, step, rootBefore, () -> {
                        c.assertTrue(rejoined.player().hasStatusEffect(ModEffects.QUANTUM_STATE), "重新登入不改藥效");
                        e.finish();
                    });
                }));
            });
        });
    }

    /**
     * 未選定時在走廊死亡：重生之後送回 exact B（不是 A，也不留在 spawn），列移除；他掉的物品（火把 7 支）隨返還到 B 艙內。重生照真客戶端走
     * {@code onClientStatus(PERFORM_RESPAWN)}，之後每 tick 有原生 teleport 封包就 ACK（比照 {@code M7HomeSelectGameTests.corridor_death_returns_to_exact_b_with_returned}）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_corridor_death_windows", tickLimit = 2400)
    public void corridor_death_respawns_at_station(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var step = "走廊死亡";
            entered(c, e, step, (sid, rootBefore) -> {
                var connection = e.f.players.getFirst();
                var player = connection.player();
                var uuid = player.getUuid();
                c.assertTrue(player.getInventory().count(Items.TORCH) == 7, "前提：身上有 7 支火把");
                // 原生 damage 在傳送確認之前（假連線不回確認）會被 invulnerable 擋下，所以直接以原版的死亡流程（health 0＋onDeath）。
                player.setHealth(0.0f);
                player.onDeath(player.getDamageSources().genericKill());
                c.assertTrue(!player.isAlive() && player.getInventory().count(Items.TORCH) == 0, "前提：他在走廊內死亡、物品已掉落");
                awaitReturning(c, e, sid, step, () -> e.hold(5, () -> {
                    var held = e.homeRow();
                    if (held == null || held.participants().getFirst().returned()) throw new GameTestException("DEAD_RETURNED：死亡期間不得記 Returned：row=" + held);
                }, () -> {
                    player.networkHandler.onClientStatus(new ClientStatusC2SPacket(ClientStatusC2SPacket.Mode.PERFORM_RESPAWN));
                    var respawned = e.server.getPlayerManager().getPlayer(uuid);
                    c.assertTrue(respawned != null && respawned != player && respawned.isAlive() && respawned.networkHandler.player == respawned, "前提：真重生之後是新的、活著的玩家實體");
                    hooks.add(() -> { if (e.server.getPlayerManager().getPlayer(uuid) == respawned) e.server.getPlayerManager().remove(respawned); });
                    e.awaitReleased(sid, "unselected/" + step, () -> M7HomeSelectGameTests.ack(connection), () -> {
                        c.assertTrue(e.server.getPlayerManager().getPlayer(uuid) == respawned && respawned.isAlive() && e.inB(respawned), "DEATH_NOT_BACK_AT_STATION：重生之後必須送回 exact B：world="
                                + respawned.getServerWorld().getRegistryKey().getValue() + " pos=" + respawned.getPos());
                        int torches = torchesInB(e) + respawned.getInventory().count(Items.TORCH);
                        c.assertTrue(torches == 7, "DROPS_NOT_AT_STATION：走廊掉的物品必須隨返還到 B 艙內：" + torches);
                        var rootNow = rootSnapshot(e);
                        c.assertTrue(rootBefore.equals(rootNow), "RETURN_CHANGED_ROOT（" + step + "）：A 不變：diff=" + M7HomePassageSupport.snapshotDiff(rootBefore, rootNow, e.frame));
                        e.finish();
                    });
                }));
            });
        });
    }

    private static int torchesInB(HomeEntry e) {
        return e.b.getEntitiesByClass(ItemEntity.class, ChamberGeometry.interiorBox(e.frame), item -> item.getStack().isOf(Items.TORCH)).stream().mapToInt(item -> item.getStack().getCount()).sum();
    }

    // ---------------------------------------------------------------- V17：M7 時期的重試記號

    /**
     * M7 存檔留下的 {@code CandidateRetryRequiresLow}（從 NBT 讀回；M8 spec 7.8）：為真時協調器照 M7 停在 3、不出發。三條清除規則各走一次：當站實際斷電、玩家親手關門、checked
     * ARMING（直接呼叫 {@code start}，它不看這個記號）。每次清除之後照常出發，出發、取消都不再設它。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_legacy_retry_flag_windows", tickLimit = 2400)
    public void legacy_entry_retry_flag_clears_by_m7_rules(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, true);
        var player = e.player(0);
        e.guard(() -> ready(e, "legacy_retry", () -> {
            blockedByLegacyFlag(c, e, "斷電");
            power(e.b, e.frame, false);
            c.assertTrue(!e.bController.candidateRetryRequiresLow() && comparator(e.b, e.frame) == 0, "LOW_KEPT_RETRY：當站斷電清記號、0：" + comparator(e.b, e.frame));
            power(e.b, e.frame, true);
            departedWithoutFlag(c, e, "斷電", () -> {
                blockedByLegacyFlag(c, e, "親手關門");
                c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true) && e.bController.candidateRetryRequiresLow(), "玩家親手開門不清記號");
                c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "玩家親手關門");
                departedWithoutFlag(c, e, "親手關門", () -> {
                    blockedByLegacyFlag(c, e, "ARMING");
                    var result = gate().start(e.b, e.bController, e.ids());
                    c.assertTrue(result == StartResult.STAGING, "DEPARTURE_REJECTED：start 不看重試記號：" + result);
                    departedWithoutFlag(c, e, "ARMING", e::finish);
                });
            });
        }));
    }

    /** B 沒有電時把記號從存檔讀回（Controller 自己的 NBT，記號改成 true），再上電：協調器照 M7 停在 3、不出發。 */
    private static void blockedByLegacyFlag(TestContext c, HomeEntry e, String step) {
        var saved = e.bController.createNbt(e.b.getRegistryManager());
        c.assertTrue(saved.contains("CandidateRetryRequiresLow") && !saved.getBoolean("CandidateRetryRequiresLow"), "RETRY_SET_BY_M8（" + step + "）：M8 不設這個記號：" + saved);
        saved.putBoolean("CandidateRetryRequiresLow", true);
        e.bController.read(saved, e.b.getRegistryManager());
        power(e.b, e.frame, true);
        c.assertTrue(e.bController.candidateRetryRequiresLow() && comparator(e.b, e.frame) == 3 && e.homeRow() == null && !gate().globalChamberBusy(e.server, e.chamber),
                "LEGACY_RETRY_IGNORED（" + step + "）：M7 存檔的記號為真時停在 3、不出發：comparator=" + comparator(e.b, e.frame) + " row=" + e.homeRow());
    }

    /** 這次清除之後已出發（checked ARMING）、記號為假；B 斷電返還之後仍是假。 */
    private static void departedWithoutFlag(TestContext c, HomeEntry e, String step, Runnable then) {
        var sid = e.requireArming("LEGACY_RETRY_NOT_CLEARED（" + step + "）").sessionUuid();
        c.assertTrue(!e.bController.candidateRetryRequiresLow(), "LEGACY_RETRY_NOT_CLEARED（" + step + "）：出發之後記號為假");
        e.lowCancel(sid, "legacy_retry/" + step, () -> {
            c.assertTrue(!e.bController.candidateRetryRequiresLow(), "RETRY_SET_BY_M8（" + step + "）：取消、返還之後記號仍為假");
            then.run();
        });
    }
}
