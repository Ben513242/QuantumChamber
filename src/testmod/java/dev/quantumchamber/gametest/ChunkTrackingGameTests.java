package dev.quantumchamber.gametest;

import dev.quantumchamber.gametest.mixin.ServerChunkManagerTestInvoker;
import dev.quantumchamber.gametest.mixin.ServerEntityManagerTestAccessor;
import dev.quantumchamber.mixin.ServerWorldRecoveryStorageAccessor;
import java.util.Comparator;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.EntityType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.ProtoChunk;

/** {@code ChunkHolderEarlyTrackingMixin}：chunk 還沒生成完，裡面的實體不能先開始追蹤。 */
public final class ChunkTrackingGameTests implements FabricGameTest {
    private static final ChunkTicketType<ChunkPos> TICKET = ChunkTicketType.create("quantumchamber_test_tracking", Comparator.comparingLong(ChunkPos::toLong));

    /**
     * 剛生成的 chunk 裡有悅靈（掠奪者前哨站、林地府邸），生成途中 ticket 變小（旅程的載入票釋放、玩家離開）。防的風險：原版在這時就讓實體開始追蹤，
     * 悅靈回頭等自己所在、還沒生成完的 chunk，伺服器永遠卡住（1.6.0 的重型 CI 遇到一次）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "chunk_tracking_during_generation", tickLimit = 100_000_000)
    public void a_chunk_whose_ticket_shrinks_while_generating_tracks_its_allay_only_after_loading(TestContext context) {
        var world = context.getWorld();
        var chunks = world.getChunkManager();
        var updates = (ServerChunkManagerTestInvoker) chunks;
        var tracked = ((ServerEntityManagerTestAccessor) ((ServerWorldRecoveryStorageAccessor) world).quantumchamber$entityManager()).quantumchamberTest$trackingStatuses();
        var random = ThreadLocalRandom.current();
        var pos = new ChunkPos(random.nextInt(200_000, 900_000), random.nextInt(200_000, 900_000));
        var allay = EntityType.ALLAY.create(world);
        allay.refreshPositionAndAngles(pos.getCenterX() + 0.5, 100, pos.getCenterZ() + 0.5, 0, 0);
        var saved = new NbtCompound();
        context.assertTrue(allay.saveSelfNbt(saved), "悅靈要能存成 NBT");
        ((ProtoChunk) chunks.getChunk(pos.x, pos.z, ChunkStatus.EMPTY, true)).addEntity(saved);
        chunks.addTicket(TICKET, pos, 2, pos);
        updates.quantumchamberTest$updateChunks();
        chunks.addTicket(TICKET, pos, 0, pos);
        chunks.removeTicket(TICKET, pos, 2, pos);
        updates.quantumchamberTest$updateChunks();
        boolean early = tracked.containsKey(pos.toLong());
        org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("CHUNK_TRACKING early={}", early);
        if (early) {
            // 先把 chunk 放掉再失敗：真的等它載入的話，整個測試伺服器會卡住。
            chunks.removeTicket(TICKET, pos, 0, pos);
            updates.quantumchamberTest$updateChunks();
            context.throwGameTestException("chunk 還沒生成完，實體就開始追蹤");
        }
        await(context, System.nanoTime() + 120_000_000_000L, () -> world.getEntity(allay.getUuid()) != null, loaded -> {
            boolean tracking = tracked.containsKey(pos.toLong());
            chunks.removeTicket(TICKET, pos, 0, pos);
            context.assertTrue(loaded && tracking, "載入完之後照常追蹤：載入=" + loaded + " 追蹤=" + tracking);
            context.complete();
        });
    }

    /** 測試伺服器的 tick 比生成 chunk 快得多，所以等實際時間，不等 tick 數。 */
    private static void await(TestContext context, long deadline, BooleanSupplier ready, Consumer<Boolean> then) {
        boolean done = ready.getAsBoolean();
        if (done || System.nanoTime() > deadline) then.accept(done);
        else context.waitAndRun(1, () -> await(context, deadline, ready, then));
    }
}
