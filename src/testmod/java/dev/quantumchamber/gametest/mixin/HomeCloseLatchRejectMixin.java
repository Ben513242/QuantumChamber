package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.collapse.HomeClosure;
import dev.quantumchamber.gametest.M9TestHooks;
import dev.quantumchamber.persistence.SessionRecoveryState;
import java.util.Optional;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 僅 testmod（M9 T11，spec V06 (1)「取消寫不出去」的一般門列）：一般門列逾時結案的 latch 在寫入之前被拒。一般門列的 latch 是 roll-forward，寫出失敗只會是
 * ROLL_FORWARD_PENDING（V06 (4)），回不到 REJECTED／RESTORED；spec 2.3 列為「照常推進」的是寫入之前就被拒。在 {@code SessionRecoveryState.latchHomeClose}（三個參數的本體）的
 * HEAD 呼叫 {@link M9TestHooks#timeoutLatchRejected}：以 {@link M9TestHooks#rejectTimeoutLatch} 裝著、原因是 {@code PREPARE_TIMEOUT} 而且是指定的 SID 時，回 REJECTED（journal 沒有改變，
 * 一次性的 mint 也沒有消耗）；其他一律不做任何事。release JAR 不含此類（既有 artifact oracle）。{@code require=1}、{@code allow=1}：正式程式改名、改簽章、刪除時，套用 mixin 就失敗。
 */
@Mixin(value=SessionRecoveryState.class,remap=false)
abstract class HomeCloseLatchRejectMixin {
    @Inject(method="latchHomeClose(Ljava/lang/Runnable;Ldev/quantumchamber/collapse/HomeClosure$CloseMint;Lnet/minecraft/server/MinecraftServer;)Ldev/quantumchamber/persistence/SessionRecoveryState$CommitResult;",
            at=@At("HEAD"),cancellable=true,remap=false,require=1,allow=1)
    private void quantumchamberTest$reject(Runnable flush,HomeClosure.CloseMint mint,MinecraftServer owner,CallbackInfoReturnable<SessionRecoveryState.CommitResult> callback) {
        var failure=mint==null ? null : M9TestHooks.timeoutLatchRejected(mint.next(),owner);
        if(failure!=null) callback.setReturnValue(new SessionRecoveryState.CommitResult(SessionRecoveryState.CommitResult.Status.REJECTED,Optional.of(failure)));
    }
}
