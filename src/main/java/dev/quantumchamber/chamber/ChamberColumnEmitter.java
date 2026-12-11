package dev.quantumchamber.chamber;

import dev.quantumchamber.registry.ModBlocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 艙心的能量柱（M9 spec 文末「修訂（2026-12-11，使用者第 37～40 題）」的 R-8，[D-48]）。由 {@code ChamberControllerBlock.scheduledTick} 在既有的刷新與輝光之後呼叫，所以每 20 ticks
 * 一次、看到的是這一次刷新剛寫好的燈號。條件全部成立才送，任何一項不成立就什麼都不送：
 * <ol>
 * <li>server thread；Controller 所在 chunk 已載入（{@code getWorldChunk}，不載入）；block entity 是這個位置、這個世界、沒有移除的 {@link ChamberControllerBlockEntity}；
 *     方塊是 Controller 而且等於 block entity 的 cachedState（同 {@link ChamberGlowEmitter}）。</li>
 * <li>Controller 的燈號是 {@link ChamberLamp#ACTIVE}（旅程中）或 {@link ChamberLamp#PASSAGE}（通道開）。原艙與投影艙都適用：不看 instanceKind、不讀 registry。</li>
 * <li>每個樣本所在的 chunk 都已載入（不載入）。</li>
 * </ol>
 * 樣本由 {@link ChamberColumnPattern} 決定；以原生非強制、count=0（精確單粒子，offset 當速度）的 {@code spawnParticles} 送出（32 格內的玩家、尊重粒子設定）。只送粒子封包，
 * 不寫方塊、不產生實體。例外只記 debug，不影響協調、保護、返還與下一次排程。不改 {@link ChamberGlowEmitter}。
 */
public final class ChamberColumnEmitter {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");

    private ChamberColumnEmitter() {}

    public static void emit(ServerWorld world, BlockPos controllerPos) {
        try {
            emitColumn(world, controllerPos);
        } catch (RuntimeException failure) {
            // 外觀失敗不能影響已完成的供電協調、保護、返還或下次排程。
            LOGGER.debug("艙體 {} 的能量柱輸出略過", controllerPos, failure);
        }
    }

    private static void emitColumn(ServerWorld world, BlockPos controllerPos) {
        if (!world.getServer().isOnThread()) return;
        var chunk = world.getChunkManager().getWorldChunk(controllerPos.getX() >> 4, controllerPos.getZ() >> 4);
        if (chunk == null || !(chunk.getBlockEntity(controllerPos) instanceof ChamberControllerBlockEntity controller)
                || controller.isRemoved() || controller.getWorld() != world || !controller.getPos().equals(controllerPos)) return;
        var block = chunk.getBlockState(controllerPos);
        if (!block.isOf(ModBlocks.CHAMBER_CONTROLLER) || !block.equals(controller.getCachedState())) return;
        int lamp = block.get(ChamberControllerBlock.LAMP);
        if (lamp != ChamberLamp.ACTIVE && lamp != ChamberLamp.PASSAGE) return;
        var samples = ChamberColumnPattern.sample(new ChamberFrame(controllerPos, block.get(ChamberControllerBlock.FACING)), world.getTime());
        for (var sample : samples) {
            var particlePos = BlockPos.ofFloored(sample.x(), sample.y(), sample.z());
            if (!world.isInBuildLimit(particlePos) || world.getChunkManager().getWorldChunk(particlePos.getX() >> 4, particlePos.getZ() >> 4) == null) return;
        }
        for (var sample : samples) {
            // 原生非強制 API 保留 32 格距離／玩家粒子設定；count=0 將 offset 精確當作速度。
            world.spawnParticles(sample.effect(), sample.x(), sample.y(), sample.z(), 0, sample.velocityX(), sample.velocityY(), sample.velocityZ(), 1);
        }
    }
}
