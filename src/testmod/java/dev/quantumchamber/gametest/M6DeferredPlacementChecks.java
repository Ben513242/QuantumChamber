package dev.quantumchamber.gametest;

import dev.quantumchamber.gametest.mixin.StructurePlacementCalculatorTestAccessor;
import dev.quantumchamber.superposition.SuperpositionWorld;
import dev.quantumchamber.universe.UniverseLifecycleService;
import dev.quantumchamber.universe.UniverseLifecycleService.MaterializeOutcome.Status;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.TestContext;
import net.minecraft.util.Util;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.gen.chunk.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.gen.chunk.placement.StructurePlacement;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import net.minecraft.world.gen.structure.Structure;

/**
 * 1.3.3 S1：平行宇宙建構時不提前計算要塞位置。防的風險是宇宙多時開服被看門狗關掉（延後計算），以及延後之後多個執行緒同時第一次查詢
 * 把原版沒有同步的計算跑兩次（結果重複或例外）。物化與開服重建走同一個 {@code Minecraft121ServerWorldFactory.create}。
 */
final class M6DeferredPlacementChecks {
    private static final int PLAIN_THREADS = 12, WORKER_TASKS = 4;

    private M6DeferredPlacementChecks() {}

    /** 一次查詢的全部結果：各同心環 placement 的位置，以及每個 structure 對到的 placement 清單。 */
    private record Answer(Map<ConcentricRingsStructurePlacement, List<ChunkPos>> rings, Map<Structure, List<StructurePlacement>> placements) {}

    static void lazyMatchesEager(TestContext context) {
        var server = context.getWorld().getServer();
        var world = materialize(context, server);
        var calculator = world.getChunkManager().getStructurePlacementCalculator();
        context.assertTrue(!calculated(calculator), "DEFERRED：平行宇宙建構之後不應已經排入要塞位置的計算");
        context.assertTrue(calculated(server.getOverworld().getChunkManager().getStructurePlacementCalculator()), "DEFERRED：原版主世界應照舊在建構時計算");
        var corridor = server.getWorld(SuperpositionWorld.KEY);
        context.assertTrue(corridor != null && calculated(corridor.getChunkManager().getStructurePlacementCalculator()), "DEFERRED：走廊維度應照舊在建構時計算");

        var expected = query(eager(world));
        context.assertTrue(expected.rings().values().stream().anyMatch(positions -> !positions.isEmpty()), "DEFERRED：對照組沒有任何要塞位置，測不到東西");
        var actual = query(calculator);
        context.assertTrue(calculated(calculator), "DEFERRED：第一次查詢之後應已計算");
        context.assertTrue(expected.equals(actual), "DEFERRED：第一次查詢的結果與提前計算不同 expected=" + describe(expected) + " actual=" + describe(actual));
    }

    static void concurrentFirstQueriesAgree(TestContext context) throws Exception {
        var server = context.getWorld().getServer();
        var world = materialize(context, server);
        var calculator = world.getChunkManager().getStructurePlacementCalculator();
        var expected = query(eager(world));
        var ready = new CountDownLatch(PLAIN_THREADS);
        var go = new CountDownLatch(1);
        var answers = new ArrayList<CompletableFuture<Answer>>();
        var threads = new ArrayList<Thread>();
        for (int index = 0; index < PLAIN_THREADS; index++) {
            var answer = new CompletableFuture<Answer>();
            answers.add(answer);
            var thread = new Thread(() -> {
                ready.countDown();
                try { go.await(); answer.complete(query(calculator)); }
                catch (Throwable failure) { answer.completeExceptionally(failure); }
            }, "qc-deferred-placement-" + index);
            thread.setDaemon(true);
            threads.add(thread);
            thread.start();
        }
        // 生成區塊的 worker 第一次查詢並在 pool 裡 join 的情形；pool 可能只有一條執行緒，所以不等它們就緒。
        for (int index = 0; index < WORKER_TASKS; index++) {
            answers.add(CompletableFuture.supplyAsync(() -> {
                try { go.await(); } catch (InterruptedException interrupted) { throw new IllegalStateException(interrupted); }
                return query(calculator);
            }, Util.getMainWorkerExecutor()));
        }
        try {
            context.assertTrue(ready.await(30, TimeUnit.SECONDS), "DEFERRED_RACE：測試執行緒沒有就緒");
            context.assertTrue(!calculated(calculator), "DEFERRED_RACE：放行之前不應已計算");
        } finally {
            go.countDown();
        }
        for (int index = 0; index < answers.size(); index++) {
            Answer actual;
            try { actual = answers.get(index).get(120, TimeUnit.SECONDS); }
            catch (Exception failure) { throw new IllegalStateException("DEFERRED_RACE：第 " + index + " 個查詢失敗或逾時（可能死結）：" + failure, failure); }
            context.assertTrue(expected.equals(actual), "DEFERRED_RACE：第 " + index + " 個查詢的結果與提前計算不同 expected=" + describe(expected) + " actual=" + describe(actual));
        }
        for (var thread : threads) thread.join(10_000);
    }

    private static ServerWorld materialize(TestContext context, MinecraftServer server) {
        var id = M6UniverseReloadGameTests.allocate(server);
        var outcome = UniverseLifecycleService.materializeAllocated(server, id);
        context.assertTrue(outcome.status() == Status.MATERIALIZED, "DEFERRED_FIXTURE：預期 MATERIALIZED，實際 " + outcome.status() + " " + outcome.detail());
        return outcome.world().orElseThrow();
    }

    /** 同一份設定（generator、noise、seed、structure set）另建一個 calculator，照原版建構子的做法提前計算。 */
    private static StructurePlacementCalculator eager(ServerWorld world) {
        var manager = world.getChunkManager();
        var calculator = manager.getChunkGenerator().createStructurePlacementCalculator(
                world.getRegistryManager().getWrapperOrThrow(RegistryKeys.STRUCTURE_SET), manager.getNoiseConfig(), world.getSeed());
        calculator.tryCalculate();
        return calculator;
    }

    private static Answer query(StructurePlacementCalculator calculator) {
        var rings = new LinkedHashMap<ConcentricRingsStructurePlacement, List<ChunkPos>>();
        var placements = new LinkedHashMap<Structure, List<StructurePlacement>>();
        for (var set : calculator.getStructureSets()) {
            for (var entry : set.value().structures()) placements.put(entry.structure().value(), List.copyOf(calculator.getPlacements(entry.structure())));
            if (set.value().placement() instanceof ConcentricRingsStructurePlacement ring) {
                var positions = calculator.getPlacementPositions(ring);
                if (positions != null) rings.put(ring, List.copyOf(positions));
            }
        }
        return new Answer(rings, placements);
    }

    /** 失敗訊息只列數量：完整內容有上百個座標。 */
    private static String describe(Answer answer) {
        return "rings=" + answer.rings().values().stream().map(List::size).toList()
                + " placements=" + answer.placements().values().stream().map(List::size).toList();
    }

    private static boolean calculated(StructurePlacementCalculator calculator) {
        return ((StructurePlacementCalculatorTestAccessor) calculator).quantumchamberTest$calculated();
    }
}
