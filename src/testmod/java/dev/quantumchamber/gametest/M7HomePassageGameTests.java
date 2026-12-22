package dev.quantumchamber.gametest;

import dev.quantumchamber.candidate.UniverseDiscoveryState;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessionGateway;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.CollapseBackoff;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.HomePassage;
import dev.quantumchamber.collapse.HomeRootFence;
import dev.quantumchamber.collapse.HomeTicketFaultFixture;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.collapse.UniverseAllocationLedger;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.RootReason;
import dev.quantumchamber.persistence.HomeSessionRecord.Selected;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.CanonicalHomeTarget;
import dev.quantumchamber.universe.DynamicDimensionBackend;
import dev.quantumchamber.universe.HomeTransferResult;
import dev.quantumchamber.universe.MaterializeResult;
import dev.quantumchamber.universe.TransferSafety;
import dev.quantumchamber.universe.UniverseLifecycleService;
import dev.quantumchamber.universe.UniverseRegistryState;
import dev.quantumchamber.universe.UniverseTransferAuthority.Decision;
import dev.quantumchamber.universe.UniverseTransferPoint;
import dev.quantumchamber.universe.UniverseTransferResult.NativeOutcome;
import dev.quantumchamber.universe.UniverseTransferResult.RollbackOutcome;
import dev.quantumchamber.universe.UniverseTransferService;
import dev.quantumchamber.universe.UniverseWorldDescriptor;
import dev.quantumchamber.universe.UnloadResult;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.resource.LifecycledResourceManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkStatus;
import org.apache.logging.log4j.Level;

import static dev.quantumchamber.gametest.M7HomePassageSupport.*;

/**
 * M7 T6（HOME 準備、B 膜與 canonical 原生傳送）的同 JVM 驗證。T6-1 先放直接呼叫 {@link UniverseTransferService#moveToHome} 的案（T6 設計稿 10.2、13 節 T6-1）：
 * fixture 是 {@code M7HomeClosureGameTests.Projection}（正式登記的 A 原艙、同艙已確認 COMPLETE 的 B 投影），玩家以原生移動進到 B 之後，直接以 canonical target 呼叫
 * {@code moveToHome}，政策是 passage 的 {@code PassageTransferPolicy.INSTANCE}（package-private，反射取得）。原生移動一律經 {@link SessionTransferService}；
 * 故障只在 testmod 的 {@link UniverseTransferService.NativeMove} 包裝內注入，不改 production。batch 一律 {@code m7_home_passage_<案>_windows}。
 * <p>T6-2 起另有 HomePassage 的案（HOME 提交與續行，設計稿 10.2、13 節 T6-2）：每案以 {@link M7HomeProbe#enableHomePassage} 登記自己的 SID（opt-in 鉤子，設計稿 5.1；
 * 沒有登記的 SID 一律不被 HomePassage 推進），負向斷言的窗口內先斷言推進計數增加（I-5、R3-M1）。live 的案用 {@code M7HomeCorridorGameTests.HomeEntry} 真互動入場與點門；
 * DORMANT 的案用 {@code Projection} 的正式 journal 入口造 DORMANT，再讓參與者以原生移動進出 B。
 */
public final class M7HomePassageGameTests implements FabricGameTest {
    private static final ChunkTicketType<ChunkPos> FAR = ChunkTicketType.create("quantumchamber_m7_passage_far", Comparator.comparingLong(ChunkPos::toLong));
    private static final Vec3d VELOCITY = new Vec3d(0.125, 0.03125, -0.0625);
    private static final float YAW = 37.5f;
    private static final float PITCH = -12.5f;

    /**
     * MOVED：同 XYZ／yaw／pitch／速度落在 canonical overworld，catalog、allocation、discovery、projection 的檔案 hash、記憶體內容與筆數都不變，A 的方塊與
     * Controller 不變，backend 一次都沒被讀。先以同 key 的外來 overworld instance 當 target：必須以 REJECT_TARGET_IDENTITY 在原生移動之前拒絕
     * （設計稿 13 節 T6-1 mutation「canonical 換同 key 外來實例」的殺手）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_move_to_home_moves_exact_pose_without_catalog_writes_windows", tickLimit = 200)
    public void move_to_home_moves_exact_pose_without_catalog_writes(TestContext c) {
        withFixture(c, fixture -> {
            var server = fixture.server();
            var player = fixture.player();
            var source = fixture.enterB();
            var foreign = foreignOverworld();
            c.assertTrue(foreign != server.getOverworld() && World.OVERWORLD.equals(foreign.getRegistryKey()), "前提：外來 instance 與 canonical overworld 同 key、不同 instance");
            var foreignMoves = new Moves(REAL);
            var foreignBackend = new NoBackend();
            var rejected = new UniverseTransferService(foreignBackend, foreignMoves).moveToHome(player,
                    new CanonicalHomeTarget(server, foreign, fixture.identity()), fixture.policy());
            c.assertTrue(rejected.outcome() == HomeTransferResult.Outcome.REJECTED_BEFORE_MOVE && rejected.decision() == Decision.REJECT_TARGET_IDENTITY
                    && rejected.move().outcome() == NativeOutcome.NOT_ATTEMPTED && rejected.rollback().outcome() == RollbackOutcome.NOT_ATTEMPTED,
                    "CANONICAL_FOREIGN_INSTANCE_ACCEPTED：同 key 外來 instance 必須在原生移動前以 REJECT_TARGET_IDENTITY 拒絕：" + describe(rejected));
            c.assertTrue(foreignMoves.calls.isEmpty() && foreignBackend.calls == 0, "外來 target 不做 native move、不讀 backend：" + foreignMoves.calls);
            fixture.assertAt(fixture.b(), source, "外來 target 拒絕之後玩家仍在 B 原 pose");

            var storesBefore = stores(server);
            var rootBefore = fixture.rootSnapshot();
            var moves = new Moves(REAL);
            var backend = new NoBackend();
            var moved = new UniverseTransferService(backend, moves).moveToHome(player, fixture.target(), fixture.policy());
            var destination = CanonicalHomeTarget.destination(source);
            c.assertTrue(moved.outcome() == HomeTransferResult.Outcome.MOVED && moved.decision() == Decision.ALLOW && moved.target() == fixture.identity()
                    && moved.move().outcome() == NativeOutcome.REPORTED_SUCCESS && moved.rollback().outcome() == RollbackOutcome.NOT_ATTEMPTED,
                    "HOME_NOT_MOVED：canonical target 必須 MOVED：" + describe(moved));
            c.assertTrue(moved.actual().matches(destination), "MOVED 的實際觀測就是 canonical 落點：" + describe(moved));
            c.assertTrue(moves.calls.size() == 1 && moves.calls.getFirst().startsWith(World.OVERWORLD.getValue() + "@"),
                    "恰一次 native move、目標是 canonical overworld：" + moves.calls);
            c.assertTrue(backend.calls == 0, "moveToHome 不讀 backend：" + backend.calls);
            fixture.assertAt(server.getOverworld(), destination, "玩家實際在 canonical overworld 同 XYZ／yaw／pitch／速度");
            c.assertTrue(fixture.b().getEntity(player.getUuid()) == null, "B 不再持有這位玩家");
            var storesAfter = stores(server);
            c.assertTrue(storesBefore.equals(storesAfter),
                    "HOME_CATALOG_WRITTEN：catalog／allocation／discovery／projection 必須不變：before=" + storesBefore + " after=" + storesAfter);
            c.assertTrue(rootBefore.equals(fixture.rootSnapshot()), "HOME_ROOT_WRITTEN：A 的方塊與 Controller 必須不變");
        });
    }

    /**
     * REJECTED_BEFORE_MOVE：native move 與 rollback 都是 0 次，玩家原地不動。三個子情境：玩家不在 target 記的 Entry（仍在 A）、off-thread 呼叫、canonical 落點的 chunk
     * 不是 FULL（落點政策拒絕；設計稿 13 節 T6-1 mutation「REJECTED 分支仍呼叫 native」的殺手）。拒絕不得讓那個 chunk 被載入。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_move_to_home_preflight_rejection_makes_no_native_move_windows", tickLimit = 200)
    public void move_to_home_preflight_rejection_makes_no_native_move(TestContext c) {
        withFixture(c, fixture -> {
            var server = fixture.server();
            var player = fixture.player();
            var inA = fixture.current(server.getOverworld());
            var notEntryMoves = new Moves(REAL);
            var notEntry = new UniverseTransferService(new NoBackend(), notEntryMoves).moveToHome(player, fixture.target(), fixture.policy());
            assertRejected(c, notEntry, Decision.REJECT_SOURCE_IDENTITY, notEntryMoves, "玩家不在 Entry");
            fixture.assertAt(server.getOverworld(), inA, "不在 Entry 的拒絕不移動玩家");

            var source = fixture.enterB();
            var threadMoves = new Moves(REAL);
            var threadService = new UniverseTransferService(new NoBackend(), threadMoves);
            var target = fixture.target();
            var policy = fixture.policy();
            var offThread = new AtomicReference<Object>();
            var worker = new Thread(() -> {
                try { offThread.set(threadService.moveToHome(player, target, policy)); }
                catch (RuntimeException | Error failure) { offThread.set(failure); }
            }, "m7-passage-off-thread");
            worker.start();
            try { worker.join(10_000); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            c.assertTrue(!worker.isAlive() && offThread.get() instanceof HomeTransferResult, "off-thread 呼叫必須在時限內回傳結果：" + offThread.get());
            var threadResult = (HomeTransferResult) offThread.get();
            assertRejected(c, threadResult, Decision.REJECT_SERVER_THREAD, threadMoves, "off-thread");
            c.assertTrue(threadResult.source() == null && threadResult.actual() == null, "off-thread 拒絕不讀玩家觀測：" + describe(threadResult));
            fixture.assertAt(fixture.b(), source, "off-thread 拒絕不移動玩家");

            var far = fixture.moveWithinB(30_000);
            var farChunk = new ChunkPos(BlockPos.ofFloored(far.position()));
            c.assertTrue(server.getOverworld().getChunkManager().getChunk(farChunk.x, farChunk.z, ChunkStatus.FULL, false) == null,
                    "前提：canonical overworld 的落點 chunk 不是 FULL：" + farChunk);
            var farMoves = new Moves(REAL);
            var notFull = new UniverseTransferService(new NoBackend(), farMoves).moveToHome(player, fixture.target(), fixture.policy());
            assertRejected(c, notFull, Decision.REJECT_TARGET_NOT_FULL, farMoves, "落點不是 FULL");
            fixture.assertAt(fixture.b(), far, "落點拒絕之後玩家仍在 B 原 pose");
            c.assertTrue(server.getOverworld().getChunkManager().getChunk(farChunk.x, farChunk.z, ChunkStatus.FULL, false) == null,
                    "落點拒絕不得載入 canonical overworld 的 chunk：" + farChunk);
        });
    }

    /** FAILED_ROLLED_BACK：原生移動回報成功，但玩家只半改（到了 A、yaw 卻不是預期值），postcheck 拒絕之後依實際觀測回滾，玩家實際回到 B 的原 pose。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_move_to_home_half_move_rolls_back_to_b_windows", tickLimit = 200)
    public void move_to_home_half_move_rolls_back_to_b(TestContext c) {
        withFixture(c, fixture -> {
            var server = fixture.server();
            var player = fixture.player();
            var source = fixture.enterB();
            var moves = new Moves((call, p, target, point, real) -> {
                boolean reported = real.move(p, target, point);
                if (call == 0) p.setYaw(point.yaw() + 5f);
                return reported;
            });
            var result = new UniverseTransferService(new NoBackend(), moves).moveToHome(player, fixture.target(), fixture.policy());
            c.assertTrue(result.outcome() == HomeTransferResult.Outcome.FAILED_ROLLED_BACK && result.decision() == Decision.POST_MOVE_VERIFICATION_FAILED
                    && result.target() == null, "HALF_MOVE_NOT_ROLLED_BACK：半改之後必須 FAILED_ROLLED_BACK：" + describe(result));
            c.assertTrue(result.move().outcome() == NativeOutcome.REPORTED_SUCCESS && World.OVERWORLD.equals(result.move().actual().worldKey())
                    && Math.abs(MathHelper.wrapDegrees(result.move().actual().yaw() - (YAW + 5f))) < 1e-4,
                    "移動證據保留半改的實際觀測（在 A、yaw 不同）：" + describe(result));
            c.assertTrue(result.rollback().outcome() == RollbackOutcome.SUCCEEDED && result.rollback().nativeOutcome() == NativeOutcome.REPORTED_SUCCESS
                    && result.actual().matches(source), "回滾證據是實際回到 B 的原 pose：" + describe(result));
            c.assertTrue(moves.calls.size() == 2 && moves.calls.get(0).startsWith(World.OVERWORLD.getValue() + "@")
                    && moves.calls.get(1).startsWith(fixture.b().getRegistryKey().getValue() + "@"), "一次移動、一次回滾：" + moves.calls);
            fixture.assertAt(fixture.b(), source, "玩家實際回到 B 的原 pose");
            c.assertTrue(server.getOverworld().getEntity(player.getUuid()) == null, "A 不再持有這位玩家");
        });
    }

    /** FAILED_RECOVERY_REQUIRED：原生移動其實已把玩家送到 A 卻回報失敗，回滾的原生移動也失敗；結果保留移動與回滾的實際觀測（玩家在 A），不以預期 pose 補成成功。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_move_to_home_rollback_impossible_keeps_actual_evidence_windows", tickLimit = 200)
    public void move_to_home_rollback_impossible_keeps_actual_evidence(TestContext c) {
        withFixture(c, fixture -> {
            var server = fixture.server();
            var player = fixture.player();
            var source = fixture.enterB();
            var moves = new Moves((call, p, target, point, real) -> {
                if (call == 0) real.move(p, target, point);
                return false;
            });
            var result = new UniverseTransferService(new NoBackend(), moves).moveToHome(player, fixture.target(), fixture.policy());
            var destination = CanonicalHomeTarget.destination(source);
            c.assertTrue(result.outcome() == HomeTransferResult.Outcome.FAILED_RECOVERY_REQUIRED && result.decision() == Decision.POST_MOVE_VERIFICATION_FAILED
                    && result.target() == null, "ROLLBACK_IMPOSSIBLE_NOT_RECOVERY_REQUIRED：回滾失敗必須 FAILED_RECOVERY_REQUIRED：" + describe(result));
            c.assertTrue(result.move().outcome() == NativeOutcome.REPORTED_FAILURE && result.move().actual().matches(destination),
                    "移動證據保留實際觀測（玩家其實在 A）：" + describe(result));
            c.assertTrue(result.rollback().outcome() == RollbackOutcome.FAILED && result.rollback().nativeOutcome() == NativeOutcome.REPORTED_FAILURE
                    && result.actual().matches(destination) && !result.actual().matches(source),
                    "ROLLBACK_EVIDENCE_FABRICATED：回滾證據是實際觀測（仍在 A），不是預期的 B pose：" + describe(result));
            c.assertTrue(moves.calls.size() == 2 && moves.calls.get(1).startsWith(fixture.b().getRegistryKey().getValue() + "@"), "一次移動、一次回滾嘗試：" + moves.calls);
            fixture.assertAt(server.getOverworld(), destination, "玩家實際仍在 A");
        });
    }

    // ---------------------------------------------------------------- T6-2：HOME 提交與續行

    /**
     * T6-2 RED（設計稿 2.3 LIVE_COMMIT、10.2、M-14）：真互動點門選定之後，HomePassage 在選門之後的第一個 tick、在該 SID 的 session operation guard 內 checked
     * MEASURED→COLLAPSING：committedAt 與選定同一個或下一個 game tick，凍結的 cohort、租約與選擇不變、尚未有人返還。之後同一條返還引擎把參與者送回 exact B、清 lease
     * （COLLAPSING 已清理）。整趟的 journal 寫出都在 guard 內；B 來源票前後是同一個原生 ChunkTicket 實例（live 的 runtime 一直持票，交接不先釋放再取）。
     * RED（no-op stub）：{@code HOME_LIVE_NOT_COMMITTED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_live_measured_commits_collapsing_after_select_windows", tickLimit = 2400)
    public void live_measured_commits_collapsing_after_select(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            e.requireStarted();
            var label = "live_measured_commits_collapsing_after_select";
            e.awaitSuperposition(label, row -> {
                var sid = row.sessionUuid();
                var player = e.player(0);
                enableHomePassage(sid, hooks);
                e.assertSourceTicketOnB(sid);
                var ticket = sourceTicket(c, e.b, sid);
                var writes = e.guardWitness(sid);
                e.walkHome(sid, player, 11.5);
                M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, player, M7HomeSelectGameTests.doorCell(e, sid)));
                M7HomeClosureGameTests.until(c, label + "/collapsing", 300, () -> collapsing(e.homeRow(), e.journal, sid), e.step(() -> {
                    var committed = e.homeRow();
                    var selected = (Selected) committed.home().selection();
                    long delay = committed.home().committedAtGameTime() - selected.selectedAtGameTime();
                    c.assertTrue(delay >= 0 && delay <= 1, "HOME_LIVE_COMMIT_LATE：選門之後的第一個 tick 就提交 COLLAPSING：selectedAt=" + selected.selectedAtGameTime()
                            + " committedAt=" + committed.home().committedAtGameTime());
                    c.assertTrue(selected.selectedBy().equals(player.getUuid()) && committed.participants().equals(row.participants())
                                    && committed.spaceLeases().equals(row.spaceLeases()) && committed.home().stopReason().isEmpty(),
                            "提交只改狀態與提交時間：凍結的 cohort、租約與選擇不變、尚未有人返還：" + committed);
                    M7HomeClosureGameTests.until(c, label + "/cleaned", 600, () -> cleanedCollapsing(e.homeRow(), e.journal, e.pages, sid), e.step(() -> {
                        c.assertTrue(e.inB(player), "COLLAPSING 由同一條返還引擎送回 exact B");
                        e.assertSourceTicketOnB(sid);
                        c.assertTrue(sourceTicket(c, e.b, sid) == ticket,
                                "HOME_SOURCE_TICKET_REACQUIRED：live 提交前後 B 來源票必須是同一個原生 ChunkTicket 實例（不先釋放再取，spec §7 :203）");
                        c.assertTrue("HomeRuntime".equals(M7HomeCorridorGameTests.ownerType(e.chamber)), "live 的 runtime 仍是 B 來源票的 owner：" + M7HomeCorridorGameTests.ownerType(e.chamber));
                        var list = List.copyOf(writes);
                        c.assertTrue(!list.isEmpty() && list.stream().allMatch(write -> write.endsWith(" guard=true"))
                                        && list.contains("state:MEASURED guard=true") && list.contains("state:COLLAPSING guard=true") && list.contains("returned guard=true")
                                        && list.stream().anyMatch(write -> write.matches("leases:\\[[0-9, ]+\\]->\\[\\] guard=true"))
                                        && list.stream().filter(write -> write.startsWith("state:COLLAPSING")).count() == 1,
                                "HOME_WRITE_OUTSIDE_GUARD：選定、提交 COLLAPSING（恰一次）、返還進度與清 lease 的 journal 寫出都必須在 session operation guard 內：" + list);
                        c.assertTrue(M7HomeProbe.homePassageTicks(sid) > 0 && M7HomeProbe.homePassageAdvanced(sid) > 0, "前提（I-5）：HomePassage 確實推進了這個 SID");
                        M7HomeSelectGameTests.closeOut(e, sid, label, () -> {
                            e.assertNoSourceTicket(sid);
                            e.finish();
                        });
                    }), e.step(() -> { throw new GameTestException("COLLAPSING_NOT_CLEANED：提交之後的返還與清理沒有完成：row=" + e.homeRow() + " " + e.spaceDiagnostics(sid)); }));
                }), e.step(() -> { throw new GameTestException("HOME_LIVE_NOT_COMMITTED：選門之後 300 tick 內沒有 checked COLLAPSING：row=" + e.homeRow()); }));
            });
        });
    }

    /**
     * 設計稿 2.3 DORMANT、2.4、2.7 I-4、5.1 I-5、R3-M1；1.3.3 S11（H1-1）起 HOME DORMANT 看位準：有原參與者在 B 艙內、B 的條件成立就提交，不必由艙外再進入（方法名稱沿用，
     * 避免改動 M7 案例清單；原本第 1 步斷言的是「已在艙內不觸發」的舊規則）。
     * <ol>
     * <li>原參與者不在 B 艙內：不提交（HomePassage 在推進、計數增加的窗口內，列仍是 DORMANT）；</li>
     * <li>B 暫時不是 exact live（lifecycle 未就緒，物理訊號 NOT_LOADED）時走進：不提交；</li>
     * <li>B 恢復之後參與者沒有再移動，幾個 tick 內提交 COLLAPSING：寫入恰一筆、在 guard 內；之後由 SSM 的 HomeResume 持 B 來源票（2.6）。</li>
     * </ol>
     * RED：{@code DORMANT_EDGE_NOT_COMMITTED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_dormant_resumes_only_on_b_entry_edge_windows", tickLimit = 600)
    public void dormant_resumes_only_on_b_entry_edge(TestContext c) {
        var d = new Dormant(c, 71);
        d.guard(() -> {
            var label = "dormant_resumes_only_on_b_entry_edge";
            d.nextTick(() -> {
                enableHomePassage(d.sid, d.hooks);
                var inside = d.counts();
                d.hold(1, d::requireDormant, () -> {
                    d.requireAdvanced(inside, "開始推進");
                    var outside = d.counts();
                    d.hold(5, d::requireDormant, () -> {
                        d.requireAdvanced(outside, "原參與者不在 B 艙內");
                        d.unreadyLifecycle();
                        c.assertTrue(HomeEndpointAuthority.inspectEntry(d.server, d.p.entry) == HomeEndpointAuthority.EntryStatus.UNKNOWN, "前提：B 暫時不是 exact live");
                        d.enterB();
                        var unloaded = d.counts();
                        d.hold(5, d::requireDormant, () -> {
                            d.requireAdvanced(unloaded, "B 未載入時走進");
                            d.restoreLifecycle();
                            M7HomeClosureGameTests.until(c, label + "/collapsing", 20, () -> collapsing(d.row(), d.journal, d.sid), d.step(() -> {
                                var committed = d.row();
                                var selected = (Selected) committed.home().selection();
                                c.assertTrue(committed.home().committedAtGameTime() >= selected.selectedAtGameTime() && committed.participants().equals(d.dormant.participants())
                                                && committed.spaceLeases().isEmpty() && committed.home().selection().equals(d.dormant.home().selection()),
                                        "DORMANT 續行只改狀態與提交時間：" + committed);
                                var collapsingWrites = d.writes.kinds().stream().filter(write -> write.startsWith("state:COLLAPSING")).toList();
                                c.assertTrue(collapsingWrites.equals(List.of("state:COLLAPSING guard=true")),
                                        "HOME_WRITE_OUTSIDE_GUARD（I-4）：DORMANT 續行的提交恰一筆、在 session operation guard 內：" + d.writes.kinds());
                                c.assertTrue("HomeResume".equals(M7HomeCorridorGameTests.ownerType(d.p.chamber)),
                                        "DORMANT 續行之後由 SSM 的 HomeResume 持 B 來源票（2.6）：" + M7HomeCorridorGameTests.ownerType(d.p.chamber));
                                d.assertSourceTicketOnB();
                                d.closeOut(label, d::finish);
                            }), d.step(() -> {
                                throw new GameTestException("DORMANT_EDGE_NOT_COMMITTED：B 恢復之後，在艙內的參與者不必再移動就要提交：row=" + d.row() + " writes=" + d.writes.kinds());
                            }));
                        });
                    });
                });
            });
        });
    }

    /**
     * 設計稿 2.3 LIVE_COMMIT 的失敗、10.2、M-14：選門之後的 live 提交在寫出開頭被拒（testmod 的 flush 探針讓第一次 MEASURED→COLLAPSING 的寫出失敗，checked restore 還原），
     * 記 WARN。返還窗口內只有這一次提交嘗試（不退避、每 tick 重試的程式會有第二次；T6-3 併入 T6-2 品質 M-1：窗口內另斷言 HomePassage 持續推進），T5 的保留式返還照常把參與者
     * 送回 exact B、清 lease 成 DORMANT。T6-3 併入 T6-2 規格 M-2：live 被拒時的退避也作用在 DORMANT 的續行上，退避期內走出再走進 B 不提交。1.3.3 S11（H1-1）：退避期滿之後
     * 參與者留在 B 艙內、不必再走出走進，自動提交 COLLAPSING（不早於被拒之後 200 ticks）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_live_commit_failure_falls_back_to_dormant_windows", tickLimit = 2400)
    public void live_commit_failure_falls_back_to_dormant(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            e.requireStarted();
            var label = "live_commit_failure_falls_back_to_dormant";
            e.awaitSuperposition(label, row -> {
                var sid = row.sessionUuid();
                var player = e.player(0);
                enableHomePassage(sid, hooks);
                var capture = new LogCapture("quantumchamber");
                hooks.add(capture::close);
                var writes = watchWrites(c, e.pages, sid, 1, hooks);
                e.walkHome(sid, player, 11.5);
                M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, player, M7HomeSelectGameTests.doorCell(e, sid)));
                int[] failedAt = {-1};
                Counts[] returning = {null};
                M7HomeClosureGameTests.until(c, label + "/dormant", 900, () -> {
                    if (writes.collapsingAttempts > 1)
                        throw new GameTestException("LIVE_COMMIT_RETRIED：提交被拒之後，返還窗口內只能有一次提交嘗試：attempts=" + writes.collapsingAttempts + " writes=" + writes.kinds());
                    if (writes.collapsingAttempts == 1 && failedAt[0] < 0) {
                        failedAt[0] = e.server.getTicks();
                        returning[0] = counts(sid);
                    }
                    return dormantSelected(e.homeRow(), e.journal, e.pages, sid) && M7HomeCorridorGameTests.ownerType(e.chamber) == null;
                }, e.step(() -> {
                    c.assertTrue(writes.collapsingAttempts == 1 && writes.error == null && returning[0] != null,
                            "LIVE_COMMIT_NOT_ATTEMPTED：選門之後恰一次提交嘗試（被注入的寫出故障拒絕）：attempts=" + writes.collapsingAttempts + " error=" + writes.error);
                    requireAdvanced(c, sid, returning[0], "返還窗口");
                    c.assertTrue(!capture.marked(Level.WARN, "QUANTUMCHAMBER_COLLAPSE", "提交 MEASURED→COLLAPSING", sid.toString()).isEmpty(),
                            "LIVE_COMMIT_WARN_MISSING：提交被拒記一則帶塌縮 marker 的 WARN");
                    c.assertTrue(e.inB(player), "COLLAPSING_NOT_RETURNED_TO_B：保留式返還回到 exact B");
                    // T6-2 規格 M-2：live 被拒時的退避（200 tick）也擋住 DORMANT 的第一次進入觸發。
                    moveLive(e, 0, e.a, OUTSIDE_A, "參與者原生移動到 A 艙外（B 艙外）");
                    e.nextTick(() -> {
                        moveLive(e, 0, e.b, INSIDE_B, "參與者原生移動回 B 艙內");
                        var inBackoff = counts(sid);
                        e.hold(5, () -> {
                            if (writes.collapsingAttempts != 1)
                                throw new GameTestException("LIVE_FAILURE_BACKOFF_SKIPPED：live 提交被拒之後的退避期內，DORMANT 的進入觸發不得提交：writes=" + writes.kinds());
                        }, () -> {
                            requireAdvanced(c, sid, inBackoff, "live 被拒之後的退避期內");
                            c.assertTrue(e.server.getTicks() < failedAt[0] + 190, "LIVE_FAILURE_BACKOFF_WINDOW_MISSED（前提）：退避期內的進入要在被拒之後 200 tick 內：failedAt="
                                    + failedAt[0] + " now=" + e.server.getTicks());
                            c.assertTrue(dormantSelected(e.homeRow(), e.journal, e.pages, sid), "DORMANT 維持：" + e.homeRow());
                            // 1.3.3 S11：參與者留在 B 艙內。退避期內不得重試（不是每個 tick 重寫 journal）；期滿之後自動提交。
                            M7HomeClosureGameTests.until(c, label + "/retried", 260, () -> {
                                if (writes.collapsingAttempts > 1 && e.server.getTicks() < failedAt[0] + 200)
                                    throw new GameTestException("LIVE_FAILURE_BACKOFF_SKIPPED：退避期內不得重試提交：now=" + e.server.getTicks() + " failedAt=" + failedAt[0] + " writes=" + writes.kinds());
                                return writes.collapsingAttempts == 2;
                            }, e.step(() -> {
                                c.assertTrue(e.inB(player) && e.server.getTicks() >= failedAt[0] + 200 && e.homeRow() != null && e.homeRow().state() != SessionState.MEASURED,
                                        "LIVE_FAILURE_BACKOFF_NEVER_RETRIED：退避期滿之後參與者留在艙內就要自動提交：now=" + e.server.getTicks() + " failedAt=" + failedAt[0] + " row=" + e.homeRow());
                                // 被注入失敗的 live 嘗試也在寫出開頭記下一筆，所以恰兩筆：live 被拒的一筆、退避期滿之後 DORMANT 提交的一筆，都在 guard 內。
                                c.assertTrue(writes.kinds().stream().filter(write -> write.startsWith("state:COLLAPSING")).toList()
                                                .equals(List.of("state:COLLAPSING guard=true", "state:COLLAPSING guard=true")),
                                        "HOME_WRITE_OUTSIDE_GUARD：live 被拒的一筆與退避期滿之後的 DORMANT 提交一筆，都在 guard 內：" + writes.kinds());
                                M7HomeSelectGameTests.closeOut(e, sid, label, e::finish);
                            }), e.step(() -> {
                                throw new GameTestException("LIVE_FAILURE_BACKOFF_NEVER_RETRIED：退避期滿之後沒有自動提交：attempts=" + writes.collapsingAttempts + " row=" + e.homeRow());
                            }));
                        });
                    });
                }), e.step(() -> { throw new GameTestException("MEASURED_NOT_DORMANT：提交被拒之後保留式返還沒有到 DORMANT：row=" + e.homeRow() + " writes=" + writes.kinds()); }));
            });
        });
    }

    /**
     * 設計稿 2.2 第 6 步、10.2：帶 StopReason 的 DORMANT，在 HomePassage 推進的窗口內真的觸發（參與者在 latch 的同一個 callback 由 B 艙外走進 B 艙內）也不提交、不記提交的 WARN；
     * 回程終局 owner 以原艙停止結案移除。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_dormant_with_stop_never_commits_windows", tickLimit = 400)
    public void dormant_with_stop_never_commits(TestContext c) {
        var d = new Dormant(c, 72);
        d.guard(() -> {
            var label = "dormant_with_stop_never_commits";
            var capture = new LogCapture("quantumchamber");
            d.hooks.add(capture::close);
            enableHomePassage(d.sid, d.hooks);
            var start = d.counts();
            d.hold(5, d::requireDormant, () -> {
                d.requireAdvanced(start, "latch 之前");
                var row = d.row();
                var stopped = M7HomeClosureGameTests.withStop(row, RootReason.ROOT_DISABLED, d.server.getOverworld().getTime());
                c.assertTrue(d.pages.exclusiveOperation(d.sid, () -> d.journal.commitHomeRollForward(d.server, row, stopped)).committed(), "原艙停止 checked latch");
                d.enterB();
                var latched = d.counts();
                d.nextTick(() -> {
                    d.requireAdvanced(latched, "latch 與進入的那個 END tick");
                    requireNoCommit(c, d, capture, "STOPPED_DORMANT_COMMITTED");
                    d.closeOut(label, () -> {
                        requireNoCommit(c, d, capture, "STOPPED_DORMANT_COMMITTED");
                        c.assertTrue(d.writes.kinds().contains("stop:ROOT_DISABLED guard=true") && d.writes.kinds().contains("close guard=true")
                                && d.writes.kinds().contains("remove guard=true"), "回程終局 owner 以原艙停止結案移除：" + d.writes.kinds());
                        d.finish();
                    });
                });
            });
        });
    }

    /**
     * X1（設計稿 5.4、2.2 第 6 步）：根事件排隊（同 SID 的 session operation guard 被占，latch 未 checked）期間，HomePassage 不提交、不取 B 來源票，即使參與者在同一個
     * callback 由 B 艙外走進 B 艙內；同一個 END tick 稍後 {@code HomeRootFence} checked latch，交回程終局 owner 以 ROOT_DISABLED 結案移除。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_queued_root_event_pauses_home_passage_windows", tickLimit = 400)
    public void queued_root_event_pauses_home_passage(TestContext c) {
        var d = new Dormant(c, 73);
        d.guard(() -> {
            var label = "queued_root_event_pauses_home_passage";
            var capture = new LogCapture("quantumchamber");
            d.hooks.add(capture::close);
            enableHomePassage(d.sid, d.hooks);
            var start = d.counts();
            d.hold(5, d::requireDormant, () -> {
                d.requireAdvanced(start, "排隊之前");
                long now = d.server.getOverworld().getTime();
                boolean settled = d.pages.exclusiveOperation(d.sid, () -> HomeRootFence.onRootEvent(d.server, d.p.root, HomeEndpointAuthority.RootStatus.DISABLED, now));
                c.assertTrue(!settled && rootEventQueued(d.server, d.sid) && d.row().home().stopReason().isEmpty(),
                        "前提：同 SID 的 guard 被占時，根事件排隊、尚未 latch：settled=" + settled + " row=" + d.row());
                d.enterB();
                var queued = d.counts();
                d.nextTick(() -> {
                    d.requireAdvanced(queued, "根事件排隊的那個 END tick");
                    requireNoCommit(c, d, capture, "QUEUED_ROOT_EVENT_COMMITTED");
                    c.assertTrue(M5GameTestSupport.tickets(d.p.b, "quantumchamber_source", d.sid).isEmpty(), "QUEUED_ROOT_EVENT_TICKET：根事件排隊期間不取 B 來源票");
                    c.assertTrue(!rootEventQueued(d.server, d.sid) && d.writes.kinds().contains("stop:ROOT_DISABLED guard=true"),
                            "同一個 END tick 稍後由 HomeRootFence 在 guard 內 checked latch：writes=" + d.writes.kinds());
                    M7HomeClosureGameTests.until(c, label + "/closed", 200, () -> d.row() == null && !d.journal.allSessions().containsKey(d.sid)
                            && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(d.server, d.p.chamber), d.step(() -> {
                        requireNoCommit(c, d, capture, "QUEUED_ROOT_EVENT_COMMITTED");
                        c.assertTrue(d.writes.kinds().contains("close guard=true") && d.writes.kinds().contains("remove guard=true"),
                                "latch 確認之後交回程終局 owner 結案移除：" + d.writes.kinds());
                        d.assertNoSourceTicket();
                        d.finish();
                    }), d.step(() -> { throw new GameTestException("ROOT_STOPPED_ROW_NOT_CLOSED：latch 之後沒有結案移除：row=" + d.journal.allSessions().get(d.sid)); }));
                });
            });
        });
    }

    // ---------------------------------------------------------------- T6-3：HOME 準備與 READY

    /**
     * T6-3 RED（設計稿 2.3 RETURNING／WAITING／PREPARE／READY 提交、2.8、第 3 節、11.4 R5；plan :349）：真互動選門、live 提交 COLLAPSING 之後，返還還沒完成（有人未返還或
     * 租約非空）的每個 tick 都沒有 A 準備票、B 門維持封艙時的關門（沒有量子膜）。返還與清理完成之後，PREPARE 以 A 準備票預載 A；FULL、A 核對 READY、B 權威 VALID 時在 guard 內
     * checked COLLAPSING→PASSAGE_READY：opened 不早於提交時間、expires＝opened＋1200、沒有 StopReason。之後 B 門改為 passable 量子膜，SSM 對 B Controller 的 localPresence
     * 是 PASSAGE（R5：比較器 15 交 T7，本片以 PASSAGE＋passable 代證），A 準備票延到 expires 仍持有。RED（no-op）：{@code HOME_READY_NOT_COMMITTED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_prepare_waits_until_cleaned_then_ready_opens_b_passable_windows", tickLimit = 2400)
    public void prepare_waits_until_cleaned_then_ready_opens_b_passable(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            e.requireStarted();
            var label = "prepare_waits_until_cleaned_then_ready_opens_b_passable";
            e.awaitSuperposition(label, row -> {
                var sid = row.sessionUuid();
                var player = e.player(0);
                enableHomePassage(sid, hooks);
                var writes = e.guardWitness(sid);
                e.walkHome(sid, player, 11.5);
                M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, player, M7HomeSelectGameTests.doorCell(e, sid)));
                int[] returning = {0};
                Counts[] start = {null};
                M7HomeClosureGameTests.until(c, label + "/cleaned", 900, () -> {
                    var now = e.homeRow();
                    if (collapsing(now, e.journal, sid) && !settledRow(now)) {
                        if (start[0] == null) start[0] = counts(sid);
                        returning[0]++;
                        if (rootTickets(e.server, sid) != 0)
                            throw new GameTestException("PREPARE_TICKET_BEFORE_CLEANED：返還還沒完成時不得取 A 準備票：refs=" + rootTickets(e.server, sid) + " row=" + now);
                        if (!doorIs(e.b, e.frame, ChamberDoorService.DoorState.CLOSED))
                            throw new GameTestException("PREPARE_MEMBRANE_BEFORE_CLEANED：返還還沒完成時 B 門維持封艙的關門、不套量子膜：door=" + door(e.b, e.frame));
                    }
                    return collapsing(now, e.journal, sid) && settledRow(now);
                }, e.step(() -> {
                    c.assertTrue(returning[0] > 0 && start[0] != null, "RETURNING_WINDOW_NOT_OBSERVED（前提）：要看到返還中的 COLLAPSING：ticks=" + returning[0]);
                    requireAdvanced(c, sid, start[0], "返還窗口");
                    var committed = e.homeRow();
                    M7HomeClosureGameTests.until(c, label + "/ready", 40, () -> ready(e.homeRow(), e.journal, sid), e.step(() -> {
                        var opened = e.homeRow();
                        var h = opened.home();
                        c.assertTrue(h.passageOpenedAtGameTime() >= committed.home().committedAtGameTime()
                                        && h.passageExpiresAtGameTime() == h.passageOpenedAtGameTime() + 1200 && h.stopReason().isEmpty() && h.crossed().isEmpty()
                                        && h.selection().equals(committed.home().selection()) && opened.participants().equals(committed.participants()),
                                "HOME_READY_FIELDS：READY 只改狀態、opened 與 expires（＝opened＋1200）：" + opened);
                        var list = List.copyOf(writes);
                        c.assertTrue(list.contains("state:PASSAGE_READY guard=true") && list.stream().allMatch(write -> write.endsWith(" guard=true")),
                                "HOME_WRITE_OUTSIDE_GUARD：READY 的提交在 session operation guard 內：" + list);
                        M7HomeClosureGameTests.until(c, label + "/passable", 20, () -> doorIs(e.b, e.frame, ChamberDoorService.DoorState.passable(e.frame.outwardFacing())), e.step(() -> {
                            var presence = ((SuperpositionSessionManager) ChamberSessions.gateway()).localPresence(e.b, e.frame.controllerPos());
                            c.assertTrue(presence == ChamberSessionGateway.Presence.PASSAGE, "HOME_READY_PRESENCE：READY 期間 B Controller 的 localPresence 是 PASSAGE（R5）：" + presence);
                            c.assertTrue(rootTickets(e.server, sid) > 0, "HOME_READY_ROOT_TICKET_DROPPED：READY 期間 A 準備票延到 expires 仍持有");
                            M7HomeSelectGameTests.closeOut(e, sid, label, e::finish);
                        }), e.step(() -> { throw new GameTestException("HOME_READY_DOOR_NOT_PASSABLE：READY 之後 B 門沒有改為 passable 量子膜：door=" + door(e.b, e.frame)); }));
                    }), e.step(() -> {
                        throw new GameTestException("HOME_READY_NOT_COMMITTED：返還與清理完成之後 40 tick 內沒有 checked PASSAGE_READY：row=" + e.homeRow() + " refs=" + rootTickets(e.server, sid));
                    }));
                }), e.step(() -> { throw new GameTestException("COLLAPSING_NOT_CLEANED：live 提交之後返還與清理沒有完成：row=" + e.homeRow()); }));
            });
        });
    }

    /**
     * T6-3 RED（設計稿 2.8 逾時列、10.2；T4 :255 的具名證據；spec §7 :199、:202）：延遲 FULL（{@code M7HomeRootFullDelayMixin}）擋住 HomePassage 取的第一張 A 準備票。
     * 租期 200 tick 到時票被釋放（{@code HomeTicketFaultFixture.count}＝0），列不寫 StopReason、進 HOME_CHECK_WAIT；之後只依 {@code HomeRootTickets} 的 retry（200）重取，
     * 新票 FULL 之後才 READY：READY 不早於第一張票取得後 201 tick，opened 不早於重取。窗口內每個 tick 都斷言沒有 READY、沒有 StopReason，而且 HomePassage 持續推進。
     * RED（no-op）：{@code PREPARE_TICKET_NOT_ACQUIRED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_prepare_late_full_enters_check_wait_without_root_stop_windows", tickLimit = 1200)
    public void prepare_late_full_enters_check_wait_without_root_stop(TestContext c) {
        var d = new Dormant(c, 74);
        d.guard(() -> {
            var label = "prepare_late_full_enters_check_wait_without_root_stop";
            var capture = new LogCapture("quantumchamber");
            d.hooks.add(capture::close);
            blockRootFull(d.sid, 1, d.hooks);
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/acquired", 40, () -> rootTickets(d.server, d.sid) > 0, d.step(() -> {
                // 票在上一個 END tick 取得（這個回呼在本 tick 的 END 之前）。
                int acquiredAt = d.server.getTicks() - 1;
                var preload = d.counts();
                M7HomeClosureGameTests.until(c, label + "/released", 230, () -> {
                    requireNoReady(d, "READY_WITHOUT_ROOT_FULL：A 準備票還沒 FULL（延遲 FULL 擋住）時不得 READY");
                    return rootTickets(d.server, d.sid) == 0;
                }, d.step(() -> {
                    int releasedAt = d.server.getTicks();
                    d.requireAdvanced(preload, "延遲 FULL 的預載");
                    c.assertTrue(M7HomeProbe.rootFullBlockedLeases(d.sid) == 1, "DELAYED_FULL_NOT_APPLIED（前提）：延遲 FULL 擋住了 HomePassage 取的第一張票");
                    c.assertTrue(releasedAt - acquiredAt >= 199 && releasedAt - acquiredAt <= 203,
                            "LATE_FULL_TICKET_NOT_RELEASED_AT_200：第一張票在租期 200 tick 到時釋放：acquired=" + acquiredAt + " released=" + releasedAt);
                    c.assertTrue(d.row().state() == SessionState.COLLAPSING && d.row().home().stopReason().isEmpty(),
                            "LATE_FULL_WROTE_ROOT_STOP：A 預載逾時不寫 StopReason（T4 :255）：" + d.row());
                    // 票由 HomeRootTickets 在 START tick 的 refresh 關掉（這個回呼已看到 refs＝0），HomePassage 在同一個 tick 稍後的 END 才看到逾時、進 HOME_CHECK_WAIT，
                    // 所以 HOME_CHECK_WAIT 的 INFO 在下一個窗口才斷言（GREEN WIP 第一次執行 t6-3-green-wip-6740d32a 的時序）。
                    var waiting = d.counts();
                    long[] reacquiredGame = {-1};
                    M7HomeClosureGameTests.until(c, label + "/reacquired", 230, () -> {
                        requireNoReady(d, "READY_WITHOUT_ROOT_FULL：HOME_CHECK_WAIT 期間沒有票時不得 READY");
                        return rootTickets(d.server, d.sid) > 0;
                    }, d.step(() -> {
                        int reacquiredAt = d.server.getTicks() - 1;
                        reacquiredGame[0] = d.server.getOverworld().getTime();
                        d.requireAdvanced(waiting, "HOME_CHECK_WAIT");
                        c.assertTrue(!capture.marked(Level.INFO, "QUANTUMCHAMBER_COLLAPSE", "HOME_CHECK_WAIT", d.sid.toString()).isEmpty(),
                                "LATE_FULL_NO_CHECK_WAIT：逾時之後進 HOME_CHECK_WAIT");
                        c.assertTrue(reacquiredAt - releasedAt >= 198,
                                "LATE_FULL_REACQUIRED_BEFORE_RETRY：逾時之後依 HomeRootTickets 的 retry（200 tick）重取：released=" + releasedAt + " reacquired=" + reacquiredAt);
                        M7HomeClosureGameTests.until(c, label + "/ready", 20, () -> ready(d.row(), d.journal, d.sid), d.step(() -> {
                            var h = d.row().home();
                            c.assertTrue(d.server.getTicks() - acquiredAt > 201, "READY_WITHOUT_ROOT_FULL：READY 不得早於第一張票取得後 201 tick：acquired=" + acquiredAt
                                    + " now=" + d.server.getTicks());
                            c.assertTrue(h.passageOpenedAtGameTime() >= reacquiredGame[0] - 1 && h.passageExpiresAtGameTime() == h.passageOpenedAtGameTime() + 1200
                                    && h.stopReason().isEmpty(), "LATE_FULL_OPENED_BEFORE_REACQUIRE：opened 不早於重取、expires＝opened＋1200、沒有 StopReason：" + d.row()
                                    + " reacquiredGame=" + reacquiredGame[0]);
                            d.closeOut(label, d::finish);
                        }), d.step(() -> { throw new GameTestException("LATE_FULL_NOT_READY_AFTER_REACQUIRE：重取的票 FULL 之後沒有 READY：row=" + d.row()); }));
                    }), d.step(() -> { throw new GameTestException("LATE_FULL_NOT_REACQUIRED：HOME_CHECK_WAIT 之後沒有重取 A 準備票：row=" + d.row()); }));
                }), d.step(() -> { throw new GameTestException("LATE_FULL_TICKET_NOT_RELEASED_AT_200：延遲 FULL 的第一張票沒有在租期到時釋放：refs=" + rootTickets(d.server, d.sid)); }));
            }), d.step(() -> { throw new GameTestException("PREPARE_TICKET_NOT_ACQUIRED：DORMANT 續行之後 PREPARE 沒有取 A 準備票：row=" + d.row()); })));
        });
    }

    /**
     * T6-3 RED（C-1；設計稿 2.4 第 3 步、5.4 X8、10.2）：PREPARE 的閘門 tick 之前，另一座艙在同一個 B 宇宙的投影寫入讀回受控失敗一次（{@code CheckedNbtFileReadFaultMixin}），
     * 投影 ledger 未確認、以權威為單位退避。這段期間 {@code inspectEntry} 回 AUTHORITY_UNREADABLE，HomePassage 收斂未果、當技術等待：不 READY、不封存、不走持久錯配的
     * 處置（T6-6 起：沒有任何封存的寫入嘗試），B 膜規則照常。HomePassage 自己的收斂（{@code convergeIfNeeded}）確認 ledger 之後 READY；另一座艙的 PENDING 留在 ledger。
     * RED（no-op）：{@code LEDGER_NOT_CONVERGED_BY_PREPARE}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_prepare_waits_while_projection_ledger_unconfirmed_windows", tickLimit = 1400)
    public void prepare_waits_while_projection_ledger_unconfirmed(TestContext c) {
        var d = new Dormant(c, 75);
        d.guard(() -> {
            var label = "prepare_waits_while_projection_ledger_unconfirmed";
            var capture = new LogCapture("quantumchamber");
            d.hooks.add(capture::close);
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/collapsing", 20, () -> collapsing(d.row(), d.journal, d.sid), d.step(() -> {
                // 這個回呼在 PREPARE 閘門那一個 END tick 之前。收尾一定把投影 ledger 收斂回已確認（hooks 後登記先執行：排在移除讀取故障之後），
                // 失敗的案不得把未確認的 ledger 留給之後的 batch（RED 第二次執行 t6-3-red2-1064013a 的連坐）。
                var authorities = CollapseAuthorities.get(d.server);
                d.hooks.add(() -> healLedger(d.server));
                var fault = M5GameTestSupport.installCheckedReadFault(c, ProjectionLedger.FILE_NAME, 0, 1, d.hooks);
                var other = new ProjectionLedger.Entry(UUID.randomUUID(), d.p.entry.universeId(), DimensionRole.OVERWORLD, d.p.frame.controllerPos().add(64, 0, 0),
                        d.p.frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING);
                var written = authorities.writeProjection(other);
                c.assertTrue(written.status() == CollapseAuthorities.WriteResult.Status.WRITE_FAILED && fault.hits() == 1
                                && authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER),
                        "LEDGER_FAULT_NOT_APPLIED（前提）：另一座艙的投影寫入讀回失敗、投影 ledger 未確認：" + written.status() + " hits=" + fault.hits());
                var start = d.counts();
                boolean[] sealedSeen = {false};
                var sealed = ChamberDoorService.DoorState.sealed(d.p.frame.outwardFacing());
                M7HomeClosureGameTests.until(c, label + "/converged", 450, () -> {
                    var row = d.row();
                    String failure = null;
                    if (row == null || row.state() != SessionState.COLLAPSING || row.home().stopReason().isPresent())
                        failure = "LEDGER_UNCONFIRMED_NOT_WAITING：投影 ledger 未確認時不 READY、不封存、不停止：row=" + row;
                    // T6-6：持久錯配由封存處置（取代 T6-3 的「B 權威不是 VALID」WARN），所以改看沒有任何封存的寫入嘗試（t8 以封存的形式重跑）。
                    else if (!capture.marked(Level.WARN, "QUANTUMCHAMBER_COLLAPSE", "寫入 SEALED", d.sid.toString()).isEmpty()
                            || !capture.marked(Level.INFO, "QUANTUMCHAMBER_COLLAPSE", "回程進入 SEALED", d.sid.toString()).isEmpty())
                        failure = "LEDGER_UNCONFIRMED_TREATED_AS_PERSISTENT：未確認的寫入是技術等待，不得走持久錯配的處置（封存）";
                    if (failure != null) {
                        healLedger(d.server);
                        throw new GameTestException(failure);
                    }
                    if (doorIs(d.p.b, d.p.frame, sealed)) sealedSeen[0] = true;
                    return !authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER);
                }, d.step(() -> {
                    d.requireAdvanced(start, "投影 ledger 未確認期間");
                    c.assertTrue(sealedSeen[0], "LEDGER_UNCONFIRMED_MEMBRANE_STOPPED：技術等待期間 B 膜規則照常（門口淨空、艙內沒有非參與者時是 sealed 量子膜）：door=" + door(d.p.b, d.p.frame));
                    M7HomeClosureGameTests.until(c, label + "/ready", 450, () -> ready(d.row(), d.journal, d.sid), d.step(() -> {
                        c.assertTrue(d.row().home().stopReason().isEmpty(), "收斂之後 READY、沒有 StopReason：" + d.row());
                        c.assertTrue(authorities.projection(other.chamberUuid(), other.universeId()).value().filter(other::equals).isPresent(), "另一座艙的 PENDING 保留在 ledger");
                        d.closeOut(label, d::finish);
                    }), d.step(() -> { throw new GameTestException("LEDGER_CONVERGED_NOT_READY：投影 ledger 收斂之後沒有 READY：row=" + d.row() + " refs=" + rootTickets(d.server, d.sid)); }));
                }), d.step(() -> {
                    var row = d.row();
                    healLedger(d.server);
                    throw new GameTestException("LEDGER_NOT_CONVERGED_BY_PREPARE：PREPARE 沒有收斂投影 ledger（技術等待要由 HomePassage 自己收斂）：row=" + row);
                }));
            }), d.step(() -> { throw new GameTestException("DORMANT_EDGE_NOT_COMMITTED：走進 B 之後沒有提交 COLLAPSING：row=" + d.row()); })));
        });
    }

    /**
     * 設計稿 2.3 PREPARE、10.2、13 節 T6-3（spec §8 :209、:212）：A 斷電（fixture 的 A 沒有紅石輸入，{@code checkRoot(...,true)} 是 LOW）仍 READY；PREPARE 到 READY 的期間
     * A 艙體（外擴一格）的方塊、門與非 Controller 的 block entity 都不變，canonical overworld 沒有 FIRST_WRITE（{@code ProjectionWriteFaultMixin} 的計數），catalog／allocation／
     * discovery／projection 的檔案與內容不變。殺「選後查 A 電位」與「PREPARE 寫 A 門或 FIRST_WRITE」。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_prepare_ignores_root_power_and_never_writes_a_windows", tickLimit = 600)
    public void prepare_ignores_root_power_and_never_writes_a(TestContext c) {
        var d = new Dormant(c, 76);
        d.guard(() -> {
            var label = "prepare_ignores_root_power_and_never_writes_a";
            var a = c.getWorld();
            c.assertTrue(!a.isReceivingRedstonePower(d.p.frame.controllerPos()) && HomeEndpointAuthority.checkRoot(d.server, d.p.root, true) == HomeEndpointAuthority.RootStatus.LOW,
                    "前提：A 斷電（checkRoot 要求電位時是 LOW）");
            // T7-3 Step 1：快照之前封住快照最底層（測試環境的水，見 sealSnapshotFloor）；判定不變。
            sealSnapshotFloor(a, d.p.frame);
            var rootBefore = chamberSnapshot(a, d.p.frame);
            var storesBefore = stores(d.server);
            var firstWrite = M5GameTestSupport.installProjectionWriteFault(c, a.getRegistryKey(), ProjectionWriter.Mode.FIRST_WRITE, Integer.MAX_VALUE, d.hooks);
            // T6-4 併入 T6-3 品質 M-2：FIRST_WRITE 與 A 艙體的寫入每個 tick 都檢查（第一次看到就以具名 marker 失敗），逾時時另分「列已不在或帶 StopReason」與「仍是 COLLAPSING、沒有 READY」。
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/ready", 60, () -> {
                if (a.isReceivingRedstonePower(d.p.frame.controllerPos())) throw new GameTestException("前提：A 在 PREPARE 期間一直斷電");
                if (firstWrite.hits() != 0) throw new GameTestException("HOME_PREPARE_FIRST_WRITE：PREPARE 不得對 canonical overworld 做 FIRST_WRITE：hits=" + firstWrite.hits() + " row=" + d.row());
                var rootNow = chamberSnapshot(a, d.p.frame);
                if (!rootBefore.equals(rootNow)) throw new GameTestException("HOME_PREPARE_WROTE_ROOT：PREPARE 到 READY 期間 A 的方塊、門與容器不變：row=" + d.row()
                        + " diff=" + snapshotDiff(rootBefore, rootNow, d.p.frame));
                return ready(d.row(), d.journal, d.sid);
            }, d.step(() -> {
                c.assertTrue(HomeEndpointAuthority.checkRoot(d.server, d.p.root, true) == HomeEndpointAuthority.RootStatus.LOW, "前提：READY 時 A 仍斷電");
                var rootNow = chamberSnapshot(a, d.p.frame);
                c.assertTrue(rootBefore.equals(rootNow), "HOME_PREPARE_WROTE_ROOT：PREPARE 到 READY 期間 A 的方塊、門與容器不變：diff=" + snapshotDiff(rootBefore, rootNow, d.p.frame));
                c.assertTrue(firstWrite.hits() == 0, "HOME_PREPARE_FIRST_WRITE：PREPARE 不得對 canonical overworld 做 FIRST_WRITE：hits=" + firstWrite.hits());
                c.assertTrue(storesBefore.equals(stores(d.server)), "HOME_PREPARE_STORES_WRITTEN：catalog／allocation／discovery／projection 不變");
                d.closeOut(label, d::finish);
            }), d.step(() -> {
                var row = d.row();
                if (row == null || row.home().stopReason().isPresent() || !(row.home().closeIntent() instanceof None))
                    throw new GameTestException("HOME_PREPARE_ROW_CLOSED：PREPARE 期間列不得結案或帶 StopReason（A 斷電不是停止原因）：row=" + row + " current="
                            + d.journal.allSessions().get(d.sid) + " refs=" + rootTickets(d.server, d.sid));
                throw new GameTestException("HOME_READY_REQUIRES_ROOT_POWER：A 斷電時 PREPARE 沒有 READY：row=" + row + " refs=" + rootTickets(d.server, d.sid));
            })));
        });
    }

    /**
     * 設計稿 2.8 UNKNOWN 列、10.2 R2-I1、13 節 T6-3；D17 的實證：取票之後的下一個 tick（GameTest 回呼在同一個 tick 的 END 之前）以「設 {@code ChamberRegistryState.loadError}
     * → 同步呼叫 {@code HomePassage.tick} → 還原」注入「FULL 之後 UNKNOWN」。HomePassage 釋放 A 準備票（{@code HomeTicketFaultFixture.count}＝0）、不寫 StopReason、自身退避
     * 200 tick 才重取；第二次同法注入之後退避加倍到 400 tick。同步呼叫推進一次，同一個 tick 自然的 END 推進被 lastTick 擋下（下一個 tick 的回呼看到 ticks 加 1、advanced 不變）。
     * 殺「UNKNOWN 寫成 ROOT_STOP（當 DISABLED）」「UNKNOWN 不釋票」「自身退避不加倍」。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_prepare_root_unknown_after_full_backs_off_and_doubles_windows", tickLimit = 1400)
    public void prepare_root_unknown_after_full_backs_off_and_doubles(TestContext c) {
        var d = new Dormant(c, 77);
        d.guard(() -> {
            var label = "prepare_root_unknown_after_full_backs_off_and_doubles";
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/acquired", 40, () -> rootTickets(d.server, d.sid) > 0, d.step(() -> {
                var first = injectUnknown(c, d, "第一次");
                d.nextTick(() -> {
                    requireEndBlockedByLastTick(c, d, first, "第一次");
                    M7HomeClosureGameTests.until(c, label + "/reacquired", 260, () -> {
                        requireNoReady(d, "ROOT_UNKNOWN_READY：UNKNOWN 之後、重取之前不得 READY");
                        requireNoStop(d, "ROOT_UNKNOWN_WROTE_STOP：FULL 之後 UNKNOWN 不寫 ROOT stop");
                        return rootTickets(d.server, d.sid) > 0;
                    }, d.step(() -> {
                        int observed = d.server.getTicks();
                        c.assertTrue(observed >= first.tick() + 200, "ROOT_UNKNOWN_BACKOFF_SHORT：第一次 UNKNOWN 之後自身退避 200 tick 才重取：inject=" + first.tick() + " observed=" + observed);
                        var second = injectUnknown(c, d, "第二次");
                        d.nextTick(() -> {
                            requireEndBlockedByLastTick(c, d, second, "第二次");
                            M7HomeClosureGameTests.until(c, label + "/reacquired2", 460, () -> {
                                requireNoReady(d, "ROOT_UNKNOWN_READY：第二次 UNKNOWN 之後、重取之前不得 READY");
                                requireNoStop(d, "ROOT_UNKNOWN_WROTE_STOP：FULL 之後 UNKNOWN 不寫 ROOT stop");
                                return rootTickets(d.server, d.sid) > 0;
                            }, d.step(() -> {
                                int observed2 = d.server.getTicks();
                                c.assertTrue(observed2 >= second.tick() + 400, "ROOT_UNKNOWN_BACKOFF_NOT_DOUBLED：第二次 UNKNOWN 之後自身退避加倍到 400 tick：inject=" + second.tick()
                                        + " observed=" + observed2);
                                M7HomeClosureGameTests.until(c, label + "/ready", 20, () -> ready(d.row(), d.journal, d.sid), d.step(() -> d.closeOut(label, d::finish)),
                                        d.step(() -> { throw new GameTestException("ROOT_UNKNOWN_NOT_READY_AFTER_BACKOFF：退避之後重取的票 FULL、A 核對 READY 時沒有 READY：row=" + d.row()); }));
                            }), d.step(() -> { throw new GameTestException("ROOT_UNKNOWN_NOT_REACQUIRED：第二次 UNKNOWN 之後沒有重取：row=" + d.row()); }));
                        });
                    }), d.step(() -> { throw new GameTestException("ROOT_UNKNOWN_NOT_REACQUIRED：第一次 UNKNOWN 之後沒有重取：row=" + d.row()); }));
                });
            }), d.step(() -> { throw new GameTestException("PREPARE_TICKET_NOT_ACQUIRED：DORMANT 續行之後 PREPARE 沒有取 A 準備票：row=" + d.row()); })));
        });
    }

    /**
     * X7（設計稿 2.8 末段、5.4、10.2、13 節 T6-3；R2-M3）：延遲 FULL 擋住前兩張 A 準備票。
     * <ol>
     * <li>子情境二：第一張票租期到時由 {@code HomeRootTickets} 釋放並排 200 的 retry；接著 {@code /reload}（{@code closeAll} 清空 retry）→ 下一個 tick 就重取（逾時不動自身退避）。</li>
     * <li>子情境一：第二張票在 A 預載中（被擋）時 {@code /reload} 關掉它 → 下一個 tick 以探測重取第三張 → FULL → READY。</li>
     * </ol>
     * 殺「逾時之後自己也退避」與「/reload 之後不重取」。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_reload_during_preload_reacquires_root_ticket_windows", tickLimit = 900)
    public void reload_during_preload_reacquires_root_ticket(TestContext c) {
        var d = new Dormant(c, 78);
        d.guard(() -> {
            var label = "reload_during_preload_reacquires_root_ticket";
            blockRootFull(d.sid, 2, d.hooks);
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/acquired", 40, () -> rootTickets(d.server, d.sid) > 0, d.step(() -> {
                M7HomeClosureGameTests.until(c, label + "/timed-out", 230, () -> {
                    requireNoReady(d, "READY_WITHOUT_ROOT_FULL：被擋的票沒有 FULL 時不得 READY");
                    return rootTickets(d.server, d.sid) == 0;
                }, d.step(() -> d.nextTick(() -> {
                    c.assertTrue(rootTickets(d.server, d.sid) == 0 && M7HomeProbe.rootFullBlockedLeases(d.sid) == 1, "前提：第一張票被擋、租期到時已釋放（HomeRootTickets 排了 retry）");
                    reload(d.server);
                    int reloadAt = d.server.getTicks();
                    M7HomeClosureGameTests.until(c, label + "/reacquired-after-timeout", 10, () -> rootTickets(d.server, d.sid) > 0, d.step(() -> {
                        c.assertTrue(d.server.getTicks() - reloadAt <= 3, "RELOAD_AFTER_TIMEOUT_WAITED_OWN_BACKOFF：逾時之後接著 /reload，下一個 tick 就重取：reload=" + reloadAt
                                + " observed=" + d.server.getTicks());
                        d.hold(3, () -> requireNoReady(d, "READY_WITHOUT_ROOT_FULL：第二張票被擋時不得 READY"), () -> {
                            c.assertTrue(M7HomeProbe.rootFullBlockedLeases(d.sid) == 2 && rootTickets(d.server, d.sid) > 0, "前提：第二張票在 A 預載中（延遲 FULL 擋住）");
                            reload(d.server);
                            int reload2 = d.server.getTicks();
                            M7HomeClosureGameTests.until(c, label + "/ready-after-reload", 20, () -> ready(d.row(), d.journal, d.sid), d.step(() -> {
                                c.assertTrue(d.server.getTicks() - reload2 <= 6, "RELOAD_DURING_PRELOAD_NOT_REACQUIRED：A 預載中 /reload 之後下一個 tick 重取、FULL 之後 READY：reload="
                                        + reload2 + " ready=" + d.server.getTicks());
                                d.closeOut(label, d::finish);
                            }), d.step(() -> {
                                throw new GameTestException("RELOAD_DURING_PRELOAD_NOT_REACQUIRED：A 預載中 /reload 之後 20 tick 內沒有 READY：row=" + d.row() + " refs=" + rootTickets(d.server, d.sid));
                            }));
                        });
                    }), d.step(() -> {
                        throw new GameTestException("RELOAD_AFTER_TIMEOUT_WAITED_OWN_BACKOFF：逾時之後接著 /reload，10 tick 內沒有重取：refs=" + rootTickets(d.server, d.sid));
                    }));
                })), d.step(() -> { throw new GameTestException("LATE_FULL_TICKET_NOT_RELEASED_AT_200：被擋的第一張票沒有在租期到時釋放：refs=" + rootTickets(d.server, d.sid)); }));
            }), d.step(() -> { throw new GameTestException("PREPARE_TICKET_NOT_ACQUIRED：DORMANT 續行之後 PREPARE 沒有取 A 準備票：row=" + d.row()); })));
        });
    }

    /**
     * 設計稿第 3 節（v1.6 B :460、spec §8 :210）：PREPARE 擁有 B 門的期間（延遲 FULL 擋住第一張票，讓 PREPARE 維持），門口有 entity 時一般開門、淨空時 sealed 量子膜；
     * B 艙內有非參與者玩家時一般開門、他離開之後 sealed 量子膜。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_prepare_membrane_yields_to_doorway_entity_and_outsider_windows", tickLimit = 600)
    public void prepare_membrane_yields_to_doorway_entity_and_outsider(TestContext c) {
        var d = new Dormant(c, 79);
        d.guard(() -> {
            var label = "prepare_membrane_yields_to_doorway_entity_and_outsider";
            blockRootFull(d.sid, 1, d.hooks);
            var b = d.p.b;
            var frame = d.p.frame;
            var sealed = ChamberDoorService.DoorState.sealed(frame.outwardFacing());
            var open = ChamberDoorService.DoorState.OPEN;
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/sealed", 20, () -> doorIs(b, frame, sealed), d.step(() -> {
                var stand = new ArmorStandEntity(EntityType.ARMOR_STAND, b);
                stand.setNoGravity(true);
                var spot = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(frame, 3, 2, 0));
                stand.refreshPositionAndAngles(spot.x, spot.y, spot.z, 0, 0);
                c.assertTrue(b.spawnEntity(stand), "fixture：門口放一個 armor stand");
                d.hooks.add(stand::discard);
                M7HomeClosureGameTests.until(c, label + "/doorway-open", 10, () -> doorIs(b, frame, open), d.step(() -> {
                    stand.discard();
                    M7HomeClosureGameTests.until(c, label + "/resealed", 10, () -> doorIs(b, frame, sealed), d.step(() -> {
                        var connection = new ConnectedGameTestPlayer(c.getWorld());
                        d.hooks.add(connection::close);
                        var outsider = connection.player();
                        var inside = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(frame, 4, 1, 3));
                        c.assertTrue(new SessionTransferService().move(outsider, b, inside, Vec3d.ZERO, 0, 0) && outsider.getServerWorld() == b, "fixture：非參與者原生移動進 B 艙內");
                        M7HomeClosureGameTests.until(c, label + "/outsider-open", 10, () -> doorIs(b, frame, open), d.step(() -> {
                            var away = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(frame, 3, 1, 0).offset(frame.outwardFacing(), 2));
                            c.assertTrue(new SessionTransferService().move(outsider, c.getWorld(), away, Vec3d.ZERO, 0, 0), "fixture：非參與者離開 B");
                            M7HomeClosureGameTests.until(c, label + "/resealed-after-outsider", 10, () -> doorIs(b, frame, sealed), d.step(() -> {
                                requireNoReady(d, "前提：延遲 FULL 讓 PREPARE 維持");
                                d.closeOut(label, d::finish);
                            }), d.step(() -> { throw new GameTestException("PREPARE_MEMBRANE_NOT_RESEALED：非參與者離開之後沒有回到 sealed 量子膜：door=" + door(b, frame)); }));
                        }), d.step(() -> { throw new GameTestException("PREPARE_MEMBRANE_TRAPS_OUTSIDER：B 艙內有非參與者時要一般開門：door=" + door(b, frame)); }));
                    }), d.step(() -> { throw new GameTestException("PREPARE_MEMBRANE_NOT_RESEALED：門口淨空之後沒有回到 sealed 量子膜：door=" + door(b, frame)); }));
                }), d.step(() -> { throw new GameTestException("PREPARE_MEMBRANE_IGNORES_DOORWAY：門口有 entity 時要一般開門：door=" + door(b, frame)); }));
            }), d.step(() -> { throw new GameTestException("PREPARE_MEMBRANE_NOT_SEALED：PREPARE 門口淨空時要 sealed 量子膜：door=" + door(b, frame)); })));
        });
    }

    /**
     * 設計稿 2.3 A_PRELOAD 列、13 節 T6-3（T4 :257）：A 艙體的一格牆在 DORMANT 時被拆掉（registry 仍登記、未停用）。PREPARE 的 A 準備票 FULL 之後 {@code checkRoot(false)} 是
     * INVALID_STRUCTURE，HomePassage 通知 {@code HomeRootFence.onRootEvent}：列在 guard 內 checked latch ROOT_INVALID_STRUCTURE，不 READY；回程終局 owner 收尾移除，A 準備票釋放。
     * 殺「結構觀測不呼叫 onRootEvent」（registry 不會自己發這個根事件）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_root_structure_failure_in_prepare_notifies_root_fence_windows", tickLimit = 600)
    public void root_structure_failure_in_prepare_notifies_root_fence(TestContext c) {
        var d = new Dormant(c, 80);
        d.guard(() -> {
            var label = "root_structure_failure_in_prepare_notifies_root_fence";
            var a = c.getWorld();
            var wall = ChamberGeometry.localToWorld(d.p.frame, 0, 3, 3);
            var original = a.getBlockState(wall);
            ChamberProtectionService.get().authorizedMutation(() -> a.setBlockState(wall, Blocks.AIR.getDefaultState(), 3));
            d.hooks.add(() -> ChamberProtectionService.get().authorizedMutation(() -> a.setBlockState(wall, original, 3)));
            c.assertTrue(HomeEndpointAuthority.checkRoot(d.server, d.p.root, false) == HomeEndpointAuthority.RootStatus.INVALID_STRUCTURE, "前提：A 艙體結構失效");
            // latch、結案與移除可以在同一個 END tick 內完成（B 已載入時 HomeClosure 當場收尾），所以以 guard 內的寫出見證判斷 latch，不看當下的列（GREEN WIP 第二次執行
            // t6-3-green-wip2-30511ef6 的時序）。
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/stopped", 40, () -> {
                requireNoReady(d, "ROOT_INVALID_STRUCTURE_READY：A 結構失效時不得 READY");
                return d.writes.kinds().contains("stop:ROOT_INVALID_STRUCTURE guard=true");
            }, d.step(() -> M7HomeClosureGameTests.until(c, label + "/closed", 200, () -> d.row() == null && !d.journal.allSessions().containsKey(d.sid)
                    && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(d.server, d.p.chamber), d.step(() -> {
                c.assertTrue(d.writes.kinds().contains("stop:ROOT_INVALID_STRUCTURE guard=true") && d.writes.kinds().contains("close guard=true")
                        && d.writes.kinds().contains("remove guard=true"), "原艙結構失效在 guard 內 latch，回程終局 owner 以它結案移除：" + d.writes.kinds());
                c.assertTrue(rootTickets(d.server, d.sid) == 0, "ROOT_STRUCTURE_TICKET_LEAKED：收尾之後 A 準備票釋放");
                ChamberProtectionService.get().authorizedMutation(() -> a.setBlockState(wall, original, 3));
                d.finish();
            }), d.step(() -> { throw new GameTestException("ROOT_STOPPED_ROW_NOT_CLOSED：ROOT_INVALID_STRUCTURE 之後沒有結案移除：row=" + d.journal.allSessions().get(d.sid)); }))),
                    d.step(() -> {
                        throw new GameTestException("ROOT_STRUCTURE_NOT_NOTIFIED：A 結構失效時 PREPARE 必須通知原艙停用防線（ROOT_INVALID_STRUCTURE）：row=" + d.journal.allSessions().get(d.sid)
                                + " writes=" + d.writes.kinds());
                    })));
        });
    }

    /**
     * X2（設計稿 5.4、2.2 第 6 步）：延遲 FULL 讓第一張 A 準備票逾時，HomePassage 進 HOME_CHECK_WAIT（仍擁有 B 門、sealed 量子膜）。這時 A 停用（正式 registry 入口）：
     * 列 checked latch ROOT_DISABLED，HomePassage 交 HomeClosure、不再取 A 準備票；回程終局 owner 以 ROOT_DISABLED 結案移除，B 門 OPEN。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_passage_root_disable_during_check_wait_closes_out_windows", tickLimit = 900)
    public void root_disable_during_check_wait_closes_out(TestContext c) {
        var d = new Dormant(c, 81);
        d.guard(() -> {
            var label = "root_disable_during_check_wait_closes_out";
            var capture = new LogCapture("quantumchamber");
            d.hooks.add(capture::close);
            blockRootFull(d.sid, 1, d.hooks);
            var sealed = ChamberDoorService.DoorState.sealed(d.p.frame.outwardFacing());
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/acquired", 40, () -> rootTickets(d.server, d.sid) > 0, d.step(() -> {
                M7HomeClosureGameTests.until(c, label + "/check-wait", 230, () -> {
                    requireNoReady(d, "READY_WITHOUT_ROOT_FULL：被擋的票沒有 FULL 時不得 READY");
                    return rootTickets(d.server, d.sid) == 0;
                }, d.step(() -> d.nextTick(() -> {
                    c.assertTrue(!capture.marked(Level.INFO, "QUANTUMCHAMBER_COLLAPSE", "HOME_CHECK_WAIT", d.sid.toString()).isEmpty() && doorIs(d.p.b, d.p.frame, sealed),
                            "前提：HOME_CHECK_WAIT，仍擁有 B 門（sealed 量子膜）：door=" + door(d.p.b, d.p.frame));
                    var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(d.server).registry());
                    d.hooks.add(() -> lifecycle.setEnabled(d.p.chamber, true));
                    c.assertTrue(lifecycle.setEnabled(d.p.chamber, false), "A 停用（registry 正式入口，同步通知原艙停用防線）");
                    M7HomeClosureGameTests.until(c, label + "/closed", 300, () -> {
                        if (rootTickets(d.server, d.sid) != 0) throw new GameTestException("X2_ROOT_TICKET_REACQUIRED：A 停用之後不得再取 A 準備票：refs=" + rootTickets(d.server, d.sid));
                        return d.row() == null && !d.journal.allSessions().containsKey(d.sid)
                                && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(d.server, d.p.chamber);
                    }, d.step(() -> {
                        c.assertTrue(d.writes.kinds().contains("stop:ROOT_DISABLED guard=true") && d.writes.kinds().contains("close guard=true")
                                && d.writes.kinds().contains("remove guard=true"), "ROOT_DISABLED 在 guard 內 latch，回程終局 owner 以它結案移除：" + d.writes.kinds());
                        c.assertTrue(doorIs(d.p.b, d.p.frame, ChamberDoorService.DoorState.OPEN), "X2_B_DOOR_NOT_OPEN：ROOT_DISABLED 收尾之後 B 門 OPEN：door=" + door(d.p.b, d.p.frame));
                        d.finish();
                    }), d.step(() -> { throw new GameTestException("X2_ROOT_DISABLED_NOT_CLOSED：HOME_CHECK_WAIT 中 A 停用之後沒有結案移除：row=" + d.journal.allSessions().get(d.sid)); }));
                })), d.step(() -> { throw new GameTestException("LATE_FULL_TICKET_NOT_RELEASED_AT_200：被擋的第一張票沒有在租期到時釋放：refs=" + rootTickets(d.server, d.sid)); }));
            }), d.step(() -> { throw new GameTestException("PREPARE_TICKET_NOT_ACQUIRED：DORMANT 續行之後 PREPARE 沒有取 A 準備票：row=" + d.row()); })));
        });
    }

    /** {@link #injectUnknown} 的結果：注入的 server tick 與同步呼叫之後的推進計數。 */
    record Injected(int tick, Counts after) { }

    /**
     * R2-I1 的注入（設計稿 10.2）：取票之後的下一個 tick 的回呼裡，設 {@code ChamberRegistryState.loadError}（private final，testmod 反射）→ 同步呼叫
     * {@code HomePassage.tick} → finally 還原。前提：票已在、B 膜已套上（這一次不寫門）、注入期間 {@code checkRoot(false)} 是 UNKNOWN。之後：同步呼叫推進一次（ticks 與
     * advanced 各加 1），A 準備票已釋放、沒有 StopReason。
     */
    static Injected injectUnknown(TestContext c, Dormant d, String which) {
        var registry = ChamberRegistryState.get(d.server);
        var row = d.row();
        c.assertTrue(rootTickets(d.server, d.sid) > 0 && collapsing(row, d.journal, d.sid), "ROOT_UNKNOWN_PRECONDITION（" + which + "）：注入那一 tick 票已在：refs="
                + rootTickets(d.server, d.sid) + " row=" + row);
        c.assertTrue(doorIs(d.p.b, d.p.frame, ChamberDoorService.DoorState.sealed(d.p.frame.outwardFacing())), "ROOT_UNKNOWN_PRECONDITION（" + which
                + "）：B 膜已套上，注入那一 tick 不寫門：door=" + door(d.p.b, d.p.frame));
        var before = d.counts();
        var original = M4CandidateTestAccess.get(registry, "loadError");
        M4CandidateTestAccess.set(registry, "loadError", "M7_T63_ROOT_UNKNOWN：testmod 讓 checkRoot 回 UNKNOWN");
        try {
            c.assertTrue(HomeEndpointAuthority.checkRoot(d.server, d.p.root, false) == HomeEndpointAuthority.RootStatus.UNKNOWN, "前提（" + which + "）：注入期間 checkRoot 是 UNKNOWN");
            HomePassage.tick(d.server, row);
        } finally {
            M4CandidateTestAccess.set(registry, "loadError", original);
        }
        var after = d.counts();
        c.assertTrue(after.ticks() == before.ticks() + 1 && after.advanced() == before.advanced() + 1,
                "D17_SYNC_NOT_ADVANCED（" + which + "）：同步呼叫要真的推進一次：before=" + before + " after=" + after);
        // StopReason 先核（設計稿 13 節：「UNKNOWN 寫成 ROOT_STOP」的具名殺手是 StopReason 空），再核票已釋放（「UNKNOWN 不釋票」的殺手）。
        requireNoStop(d, "ROOT_UNKNOWN_WROTE_STOP（" + which + "）：FULL 之後 UNKNOWN 不寫 ROOT stop");
        c.assertTrue(rootTickets(d.server, d.sid) == 0, "ROOT_UNKNOWN_TICKET_KEPT（" + which + "）：FULL 之後 UNKNOWN 必須釋放 A 準備票：refs=" + rootTickets(d.server, d.sid));
        return new Injected(d.server.getTicks(), after);
    }

    /** D17：注入那一 tick 自然的 END 推進被 lastTick 擋下——下一個 tick 的回呼看到 ticks 只加 1（END 那一次的鉤子計數）、advanced 不變。 */
    private static void requireEndBlockedByLastTick(TestContext c, Dormant d, Injected injected, String which) {
        var now = d.counts();
        c.assertTrue(now.ticks() == injected.after().ticks() + 1 && now.advanced() == injected.after().advanced(),
                "D17_SAME_TICK_END_NOT_BLOCKED（" + which + "）：同步呼叫那一 tick 的 END 推進要被 lastTick 擋下：after=" + injected.after() + " next=" + now);
    }

    /** 沒有任何 MEASURED→COLLAPSING 的寫出，也沒有 HomePassage 提交的 WARN（有 StopReason 仍嘗試提交的程式會被資料層拒絕而記 WARN）。 */
    private static void requireNoCommit(TestContext c, Dormant d, LogCapture capture, String marker) {
        var warned = capture.marked(Level.WARN, "QUANTUMCHAMBER_COLLAPSE", "提交 MEASURED→COLLAPSING", d.sid.toString());
        c.assertTrue(d.writes.collapsingAttempts == 0 && d.writes.error == null && warned.isEmpty(),
                marker + "：不得提交或嘗試提交 COLLAPSING：attempts=" + d.writes.collapsingAttempts + " writes=" + d.writes.kinds() + " warn=" + warned.size() + " error=" + d.writes.error);
    }

    /** {@code HomeRootFence.queued}（package-private）的只讀反射。 */
    private static boolean rootEventQueued(MinecraftServer server, UUID sid) {
        try {
            var method = HomeRootFence.class.getDeclaredMethod("queued", MinecraftServer.class, UUID.class);
            method.setAccessible(true);
            return (Boolean) method.invoke(null, server, sid);
        } catch (ReflectiveOperationException failure) { throw new GameTestException("HomeRootFence.queued 讀不到：" + failure); }
    }

    /** 選定列的保留式清理已完成：checked MEASURED、全員已返還、租約已清、走廊 space 已釋放（DORMANT）。 */
    private static boolean dormantSelected(HomeSessionRecord row, SessionRecoveryState journal, CorridorPageManager pages, UUID sid) {
        return row != null && row.sessionUuid().equals(sid) && row.state() == SessionState.MEASURED && row.home().selection() instanceof Selected
                && row.spaceLeases().isEmpty() && row.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned)
                && row.equals(journal.allSessions().get(sid)) && !pages.hasReservation(sid);
    }

    /** B 上這個 SID 的 Entry=B 來源票（原生 {@code ChunkTicket} 實例，以 identity 比對）；沒有時為 null，多於一張時失敗。 */
    private static Object sourceTicket(TestContext c, ServerWorld b, UUID sid) {
        var manager = b.getChunkManager().chunkLoadingManager.getTicketManager();
        var index = ((dev.quantumchamber.gametest.mixin.ChunkTicketManagerTestAccessor) manager).quantumchamberTest$getTicketsByPosition();
        var found = new ArrayList<Object>();
        for (var entry : index.long2ObjectEntrySet()) for (var ticket : entry.getValue()) {
            if (!"quantumchamber_source".equals(ticket.getType().toString())) continue;
            if (sid.equals(((dev.quantumchamber.gametest.mixin.ChunkTicketArgumentTestAccessor) (Object) ticket).quantumchamberTest$getArgument())) found.add(ticket);
        }
        c.assertTrue(found.size() <= 1, "B 上這個 SID 的來源票最多一張：" + found.size());
        return found.isEmpty() ? null : found.getFirst();
    }

    // ---------------------------------------------------------------- fixture

    @FunctionalInterface
    private interface Body { void run(Fixture fixture); }

    /**
     * 建立 fixture，等兩個 tick 再同步執行 {@code body}。回呼內的非 GameTestException 一律包成 GameTestException（原版只把它記成測試失敗，其他例外會讓整個 test
     * server 崩潰）；收尾（區塊票、Projection、hooks）只做一次，收尾的例外附在原失敗上。
     */
    private static void withFixture(TestContext c, Body body) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var projection = new M7HomeClosureGameTests.Projection(c, hooks);
        Fixture fixture;
        try { fixture = new Fixture(c, projection, hooks); }
        catch (RuntimeException | Error failure) {
            try { projection.close(); }
            finally { hooks.releaseAfter(failure); }
            throw failure;
        }
        try {
            c.waitAndRun(2, () -> {
                Throwable primary = null;
                try {
                    body.run(fixture);
                    c.complete();
                } catch (RuntimeException | Error failure) { primary = failure; }
                try { fixture.close(); }
                catch (RuntimeException | Error cleanup) {
                    if (primary == null) primary = cleanup;
                    else if (primary != cleanup) primary.addSuppressed(cleanup);
                }
                if (primary instanceof GameTestException failure) throw failure;
                if (primary != null) {
                    var frames = java.util.Arrays.stream(primary.getStackTrace()).limit(3).map(StackTraceElement::toString).toList();
                    var wrapped = new GameTestException("回呼內例外：" + primary + " at " + frames);
                    wrapped.initCause(primary);
                    throw wrapped;
                }
            });
        } catch (RuntimeException | Error failure) {
            fixture.closeAfter(failure);
            throw failure;
        }
    }

    /** 直接呼叫 moveToHome 的共用 fixture：玩家、B、canonical target、passage 政策，以及本 fixture 加的區塊票。 */
    private static final class Fixture {
        private final TestContext c;
        private final M7HomeClosureGameTests.Projection projection;
        private final M2CorridorGameTests.TestHooks hooks;
        private final CanonicalHomeTarget.Identity identity;
        private final ArrayDeque<Runnable> releases = new ArrayDeque<>();
        private boolean closed;

        Fixture(TestContext c, M7HomeClosureGameTests.Projection projection, M2CorridorGameTests.TestHooks hooks) {
            this.c = c;
            this.projection = projection;
            this.hooks = hooks;
            identity = new CanonicalHomeTarget.Identity(projection.chamber, projection.frame.controllerPos(), projection.frame.outwardFacing(),
                    projection.b.getRegistryKey(), projection.entry.universeId());
            releases.push(M7HomeClosureGameTests.holdChunks(c.getWorld(), projection.frame));
        }

        MinecraftServer server() { return projection.f.server; }
        ServerPlayerEntity player() { return projection.f.players.getFirst().player(); }
        ServerWorld b() { return projection.b; }
        CanonicalHomeTarget.Identity identity() { return identity; }
        CanonicalHomeTarget target() { return new CanonicalHomeTarget(server(), server().getOverworld(), identity); }

        TransferSafety policy() {
            try { return (TransferSafety) M4CandidateTestAccess.get(Class.forName("dev.quantumchamber.collapse.PassageTransferPolicy"), "INSTANCE"); }
            catch (ClassNotFoundException failure) { throw new GameTestException("PassageTransferPolicy 不存在：" + failure); }
        }

        /** 玩家目前的 pose（以 {@code world} 的 key 記）。 */
        UniverseTransferPoint current(ServerWorld world) {
            var p = player();
            return new UniverseTransferPoint(world.getRegistryKey(), p.getPos(), p.getVelocity(), p.getYaw(), p.getPitch());
        }

        /** 以原生移動把玩家從 A 的艙內送到 B 同一個 XYZ（非零速度、指定 yaw／pitch），回傳 B 端的來源 pose。 */
        UniverseTransferPoint enterB() {
            var p = player();
            var position = p.getPos();
            p.setVelocity(VELOCITY);
            c.assertTrue(new SessionTransferService().move(p, b(), position, VELOCITY, YAW, PITCH), "fixture：原生移動進 B");
            var source = new UniverseTransferPoint(b().getRegistryKey(), position, VELOCITY, YAW, PITCH);
            assertAt(b(), source, "fixture：玩家在 B");
            return source;
        }

        /** 在 B 的世界內把玩家移到 x 方向 {@code dx} 格外的 chunk 中央（以測試票載入那一個 chunk），回傳新的來源 pose。 */
        UniverseTransferPoint moveWithinB(int dx) {
            var p = player();
            var world = b();
            var chunk = new ChunkPos(BlockPos.ofFloored(p.getX() + dx, p.getY(), p.getZ()));
            var position = new Vec3d(chunk.getStartX() + 8.5, p.getY(), chunk.getStartZ() + 8.5);
            world.getChunkManager().addTicket(FAR, chunk, 0, chunk);
            releases.push(() -> world.getChunkManager().removeTicket(FAR, chunk, 0, chunk));
            world.getChunk(chunk.x, chunk.z);
            c.assertTrue(world.getChunkManager().getChunk(chunk.x, chunk.z, ChunkStatus.FULL, false) != null, "fixture：B 的遠處 chunk 已是 FULL");
            p.setVelocity(VELOCITY);
            c.assertTrue(new SessionTransferService().move(p, world, position, VELOCITY, YAW, PITCH), "fixture：在 B 內原生移到遠處");
            var source = new UniverseTransferPoint(world.getRegistryKey(), position, VELOCITY, YAW, PITCH);
            assertAt(world, source, "fixture：玩家在 B 的遠處");
            return source;
        }

        /** 玩家實際在 {@code world}，PlayerManager 與 world entity 都是同一個 instance，pose 逐欄相同。 */
        void assertAt(ServerWorld world, UniverseTransferPoint expected, String message) {
            var p = player();
            c.assertTrue(p.getServerWorld() == world && server().getPlayerManager().getPlayer(p.getUuid()) == p && world.getEntity(p.getUuid()) == p
                    && world.getRegistryKey().equals(expected.worldKey()), message + "：world／PlayerManager／entity exact 不符 world=" + p.getServerWorld().getRegistryKey().getValue());
            c.assertTrue(p.getPos().squaredDistanceTo(expected.position()) < 1e-12 && p.getVelocity().squaredDistanceTo(expected.velocity()) < 1e-12
                    && Math.abs(MathHelper.wrapDegrees(p.getYaw() - expected.yaw())) < 1e-4 && Math.abs(p.getPitch() - expected.pitch()) < 1e-4,
                    message + "：pose 不符 pos=" + p.getPos() + " velocity=" + p.getVelocity() + " yaw=" + p.getYaw() + " pitch=" + p.getPitch());
        }

        /** A 原艙範圍（外擴一格）的方塊狀態，加上 Controller 的 block entity NBT。 */
        Map<String, Object> rootSnapshot() {
            var world = c.getWorld();
            var bounds = ChamberGeometry.bounds(projection.frame);
            var snapshot = new TreeMap<String, Object>();
            for (var pos : BlockPos.iterate(bounds.getMinX() - 1, bounds.getMinY() - 1, bounds.getMinZ() - 1,
                    bounds.getMaxX() + 1, bounds.getMaxY() + 1, bounds.getMaxZ() + 1)) {
                snapshot.put(pos.toShortString(), world.getBlockState(pos));
            }
            var controller = world.getBlockEntity(projection.frame.controllerPos());
            snapshot.put("controller", controller == null ? "ABSENT" : controller.createNbt(world.getRegistryManager()));
            return snapshot;
        }

        /** 收尾只做一次：本 fixture 的區塊票（後加的先放）、Projection、hooks；第一個例外照原樣丟出，其他附在上面。 */
        void close() {
            if (closed) return;
            closed = true;
            Throwable failure = null;
            while (!releases.isEmpty()) {
                try { releases.pop().run(); }
                catch (RuntimeException | Error release) { if (failure == null) failure = release; else failure.addSuppressed(release); }
            }
            try { projection.close(); }
            catch (RuntimeException | Error close) { if (failure == null) failure = close; else failure.addSuppressed(close); }
            try { hooks.release(); }
            catch (RuntimeException | Error release) { if (failure == null) failure = release; else failure.addSuppressed(release); }
            if (failure instanceof RuntimeException exception) throw exception;
            if (failure instanceof Error error) throw error;
        }

        /** 失敗路徑的收尾：收尾本身的例外附在原失敗上，不遮蔽原因。 */
        void closeAfter(Throwable original) {
            try { close(); }
            catch (RuntimeException | Error cleanup) { if (original != cleanup) original.addSuppressed(cleanup); }
        }
    }

    // ---------------------------------------------------------------- native move／backend 包裝

    /** 故障只在 testmod：{@code real} 是既有的 {@link SessionTransferService} 原生移動；{@code call} 是第幾次呼叫（0 是移動，1 是回滾）。 */
    @FunctionalInterface
    private interface Fault {
        boolean move(int call, ServerPlayerEntity player, ServerWorld target, UniverseTransferPoint point, UniverseTransferService.NativeMove real);
    }

    private static final Fault REAL = (call, player, target, point, real) -> real.move(player, target, point);

    /** 每次呼叫都記下目標 world 與位置；實際移動一律走既有原生入口，不直接改 pose（半改的案只在原生移動之後改 yaw）。 */
    private static final class Moves implements UniverseTransferService.NativeMove {
        private final SessionTransferService transfers = new SessionTransferService();
        private final Fault fault;
        final List<String> calls = new ArrayList<>();

        Moves(Fault fault) { this.fault = fault; }

        @Override public boolean move(ServerPlayerEntity player, ServerWorld target, UniverseTransferPoint point) {
            int call = calls.size();
            calls.add(target.getRegistryKey().getValue() + "@" + point.position());
            return fault.move(call, player, target, point, (p, w, q) -> transfers.move(p, w, q.position(), q.velocity(), q.yaw(), q.pitch()));
        }
    }

    /** moveToHome 不讀 backend（設計稿 6.1）：任何呼叫都記數；resolveActive 回 empty，物化與卸載直接丟出。 */
    private static final class NoBackend implements DynamicDimensionBackend {
        int calls;

        @Override public MaterializeResult materialize(MinecraftServer server, UniverseWorldDescriptor descriptor) {
            calls++;
            throw new UnsupportedOperationException("moveToHome 不物化");
        }

        @Override public UnloadResult unload(MinecraftServer server, UniverseWorldDescriptor descriptor, ServerWorld expectedWorld) {
            calls++;
            throw new UnsupportedOperationException("moveToHome 不卸載");
        }

        @Override public Optional<ServerWorld> resolveActive(MinecraftServer server, UniverseWorldDescriptor descriptor) {
            calls++;
            return Optional.empty();
        }
    }

    // ---------------------------------------------------------------- 斷言與觀察

    private static void assertRejected(TestContext c, HomeTransferResult result, Decision decision, Moves moves, String label) {
        c.assertTrue(result.outcome() == HomeTransferResult.Outcome.REJECTED_BEFORE_MOVE && result.decision() == decision && result.target() == null
                && result.move().outcome() == NativeOutcome.NOT_ATTEMPTED && result.rollback().outcome() == RollbackOutcome.NOT_ATTEMPTED,
                "PREFLIGHT_NOT_REJECTED（" + label + "）：必須 REJECTED_BEFORE_MOVE／" + decision + "：" + describe(result));
        c.assertTrue(moves.calls.isEmpty(), "PREFLIGHT_NATIVE_MOVE（" + label + "）：前置拒絕不得呼叫 native move：" + moves.calls);
    }

    /**
     * 同 key 的外來 overworld instance：以 {@code sun.misc.Unsafe} 配置、不跑建構子，只把 {@code World.registryKey} 設成 OVERWORLD。它不屬於任何 server；
     * 正確的程式在 identity 核對就拒絕，不會呼叫它的其他方法。
     */
    private static ServerWorld foreignOverworld() {
        try {
            var unsafeClass = Class.forName("sun.misc.Unsafe");
            var field = unsafeClass.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            var foreign = (ServerWorld) unsafeClass.getMethod("allocateInstance", Class.class).invoke(field.get(null), ServerWorld.class);
            var key = World.class.getDeclaredField("registryKey");
            key.setAccessible(true);
            key.set(foreign, World.OVERWORLD);
            return foreign;
        } catch (ReflectiveOperationException failure) {
            throw new GameTestException("同 key 外來 overworld instance 建立失敗：" + failure);
        }
    }

    private static String describe(HomeTransferResult result) {
        return "outcome=" + result.outcome() + " decision=" + result.decision() + " move=" + result.move().outcome() + "/" + result.move().actual()
                + " rollback=" + result.rollback().outcome() + "/" + result.rollback().nativeOutcome() + "/" + result.rollback().actual()
                + " target=" + result.target() + " detail=" + result.detail();
    }
}
