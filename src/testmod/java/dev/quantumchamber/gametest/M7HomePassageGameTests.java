package dev.quantumchamber.gametest;

import dev.quantumchamber.candidate.UniverseDiscoveryState;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.UniverseAllocationLedger;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.CanonicalHomeTarget;
import dev.quantumchamber.universe.DynamicDimensionBackend;
import dev.quantumchamber.universe.HomeTransferResult;
import dev.quantumchamber.universe.MaterializeResult;
import dev.quantumchamber.universe.TransferSafety;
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
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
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

/**
 * M7 T6（HOME 準備、B 膜與 canonical 原生傳送）的同 JVM 驗證。T6-1 先放直接呼叫 {@link UniverseTransferService#moveToHome} 的案（T6 設計稿 10.2、13 節 T6-1）：
 * fixture 是 {@code M7HomeClosureGameTests.Projection}（正式登記的 A 原艙、同艙已確認 COMPLETE 的 B 投影），玩家以原生移動進到 B 之後，直接以 canonical target 呼叫
 * {@code moveToHome}，政策是 passage 的 {@code PassageTransferPolicy.INSTANCE}（package-private，反射取得）。原生移動一律經 {@link SessionTransferService}；
 * 故障只在 testmod 的 {@link UniverseTransferService.NativeMove} 包裝內注入，不改 production。batch 一律 {@code m7_home_passage_<案>_windows}。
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

    /** catalog、allocation、discovery、projection：檔案 SHA-256（不存在是 ABSENT），以及記憶體內 confirmed／current 的內容與筆數（slot 尚未載入是 UNSET）。 */
    private static Map<String, Object> stores(MinecraftServer server) {
        var out = new TreeMap<String, Object>();
        var data = server.getSavePath(WorldSavePath.ROOT).resolve("data");
        for (var name : List.of(UniverseRegistryState.STATE_ID + ".dat", UniverseAllocationLedger.FILE_NAME, UniverseDiscoveryState.FILE_NAME, ProjectionLedger.FILE_NAME)) {
            var path = data.resolve(name);
            try { out.put("file:" + name, Files.exists(path) ? HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))) : "ABSENT"); }
            catch (Exception failure) { throw new GameTestException("讀取 " + name + " 失敗：" + failure); }
        }
        var catalog = UniverseRegistryState.get(server);
        out.put("catalog.current", Map.copyOf(catalog.records()));
        out.put("catalog.current.count", catalog.records().size());
        out.put("catalog.flushed", Map.copyOf(catalog.flushedRecords()));
        out.put("catalog.flushed.count", catalog.flushedRecords().size());
        var authorities = CollapseAuthorities.get(server);
        for (var slotName : List.of("allocation", "projection", "discovery")) {
            var slot = M4CandidateTestAccess.get(authorities, slotName);
            for (var side : List.of("confirmed", "current")) {
                var value = M4CandidateTestAccess.get(slot, side);
                // discovery 的 slot 在 M5 寫入之前是 null（CollapseAuthorities 不建立或載入它，M4 擁有建立）；檔案 hash 已在上面。
                if (value == null) {
                    out.put(slotName + "." + side, "UNSET");
                    continue;
                }
                List<?> entries = switch (value) {
                    case UniverseAllocationLedger ledger -> ledger.entries();
                    case ProjectionLedger ledger -> ledger.entries();
                    case UniverseDiscoveryState state -> state.records();
                    default -> throw new GameTestException("未知的 authority slot 型別：" + slotName + "=" + value);
                };
                out.put(slotName + "." + side, List.copyOf(entries));
                out.put(slotName + "." + side + ".count", entries.size());
            }
        }
        return out;
    }

    private static String describe(HomeTransferResult result) {
        return "outcome=" + result.outcome() + " decision=" + result.decision() + " move=" + result.move().outcome() + "/" + result.move().actual()
                + " rollback=" + result.rollback().outcome() + "/" + result.rollback().nativeOutcome() + "/" + result.rollback().actual()
                + " target=" + result.target() + " detail=" + result.detail();
    }
}
