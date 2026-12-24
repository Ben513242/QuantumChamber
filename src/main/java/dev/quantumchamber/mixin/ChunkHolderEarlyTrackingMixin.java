package dev.quantumchamber.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ChunkLevelType;
import net.minecraft.server.world.OptionalChunk;
import net.minecraft.server.world.ServerChunkLoadingManager;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 原版的死結防護（1.6.0，重型 CI run 51528016542 的 HomeDoor 段）：chunk 還沒載入完，裡面的實體不能先開始追蹤。
 * <p><b>原版 1.21 的死結。</b>等級升高時，原版等 chunk 載入完才通知實體管理器；等級降低時卻立刻通知。所以生成途中等級由「會運作」降到「只載入」（短暫的 ticket 釋放、
 * 玩家離開）時，實體管理器以為 chunk 已經載入。之後 chunk 轉成完整的那一刻，剛生成的悅靈（掠奪者前哨站、林地府邸）立刻開始追蹤，回頭同步要求自己所在的 chunk，
 * 而那個 chunk 正在等這一步做完：server thread 永遠停住。旅程常常短暫載入 chunk，收尾又要求立刻存檔，比一般遊玩更容易遇到。
 * <p><b>修正。</b>降低之後仍要載入、但 chunk 還沒載入完時，改走原版等級升高的同一條路：載入完才通知。再降到不載入時，原版照常取消。其他情況不變。
 */
@Mixin(ChunkHolder.class)
abstract class ChunkHolderEarlyTrackingMixin {
    @Shadow private volatile CompletableFuture<OptionalChunk<WorldChunk>> accessibleFuture;

    @Shadow private void increaseLevel(ServerChunkLoadingManager manager, CompletableFuture<OptionalChunk<WorldChunk>> chunk, Executor executor, ChunkLevelType target) {
        throw new AssertionError();
    }

    @WrapOperation(method = "updateFutures", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/world/ChunkHolder;decreaseLevel(Lnet/minecraft/server/world/ServerChunkLoadingManager;Lnet/minecraft/server/world/ChunkLevelType;)V"))
    private void quantumchamber$trackAfterLoading(ChunkHolder holder, ServerChunkLoadingManager manager, ChunkLevelType target, Operation<Void> original,
            ServerChunkLoadingManager sameManager, Executor executor) {
        if (target.isAfter(ChunkLevelType.FULL) && !accessibleFuture.isDone()) increaseLevel(manager, accessibleFuture, executor, target);
        else original.call(holder, manager, target);
    }
}
