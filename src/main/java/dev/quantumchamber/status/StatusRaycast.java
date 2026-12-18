package dev.quantumchamber.status;

import dev.quantumchamber.registry.ModBlocks;
import java.util.Optional;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import net.minecraft.world.RaycastContext;

/**
 * G1 指令的目標（spec 3.1；讀碼勘誤第 13、24 點）：從玩家本身的眼睛位置（{@code getCameraPosVec(1.0f)}）沿視線（{@code getRotationVec(1.0f)}），在玩家自己的方塊觸及距離
 * （{@code getBlockInteractionRange()}）內找第一個方塊。指令來源的位置與朝向一律不用，所以 {@code /execute positioned … rotated …} 改不了目標。
 * <p>和原版 {@code Entity.raycast(range, 1.0f, false)} 的差別只有一點：每一格先核那一格的區塊已載入（{@code getWorldChunk}，只查詢、不加票、不等待），
 * 遇到沒載入的區塊就當沒打到並停止，不載入區塊（觸及距離的屬性上限是 64）。方塊狀態從已載入的 chunk 直接讀；形狀照原版 {@code World.raycast}
 * （{@code ShapeType.OUTLINE}、{@code FluidHandling.NONE}，流體不算），所以在玩家看得到的範圍內結果和原版相同。
 */
final class StatusRaycast {
    private StatusRaycast() { }

    /** 玩家準星指著、觸及距離內的量子艙控制器；沒打到、打到的不是控制器、或射線先遇到沒載入的區塊時回空。 */
    static Optional<BlockPos> controller(ServerPlayerEntity player) {
        var world = player.getServerWorld();
        var hit = raycast(world, player, player.getBlockInteractionRange());
        if (hit.getType() != HitResult.Type.BLOCK) return Optional.empty();
        var pos = hit.getBlockPos().toImmutable();
        var chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk != null && chunk.getBlockState(pos).isOf(ModBlocks.CHAMBER_CONTROLLER) ? Optional.of(pos) : Optional.empty();
    }

    /** 從 {@code entity} 的眼睛沿視線 {@code range} 格的射線；只走已載入的區塊。 */
    static BlockHitResult raycast(ServerWorld world, Entity entity, double range) {
        var start = entity.getCameraPosVec(1.0f);
        var direction = entity.getRotationVec(1.0f);
        var end = start.add(direction.x * range, direction.y * range, direction.z * range);
        var context = new RaycastContext(start, end, RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, entity);
        return BlockView.raycast(start, end, context, (inner, pos) -> {
            var chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
            // 回非 null 就停止走訪：沒載入的區塊當沒打到
            if (chunk == null) return missed(inner);
            var state = chunk.getBlockState(pos);
            return world.raycastBlock(inner.getStart(), inner.getEnd(), pos, inner.getBlockShape(state, world, pos), state);
        }, StatusRaycast::missed);
    }

    /** 沒打到（同原版 {@code BlockView.raycast} 的 miss）。 */
    private static BlockHitResult missed(RaycastContext context) {
        var back = context.getStart().subtract(context.getEnd());
        return BlockHitResult.createMissed(context.getEnd(), Direction.getFacing(back.x, back.y, back.z), BlockPos.ofFloored(context.getEnd()));
    }
}
