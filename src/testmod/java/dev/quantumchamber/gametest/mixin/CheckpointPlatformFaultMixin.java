package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.gametest.CheckpointPlatformFault;
import dev.quantumchamber.persistence.CheckpointPlatform;
import dev.quantumchamber.persistence.PlayerCheckpointStore;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 僅 testmod：own-server 平台模擬只攔 PlayerCheckpointStore 唯一的平台判斷點 {@code platform()}，模擬開著時直接回 UNSUPPORTED；
 * 不改 verifier、native API 或 production 行為。攔判斷點（不是改寫 {@code Platform.isWindows()}）讓 Windows 與 Linux 上的模擬結果一致（Linux spec 3.2）。
 */
@Mixin(PlayerCheckpointStore.class)
abstract class CheckpointPlatformFaultMixin {
    @Inject(method="platform",at=@At("HEAD"),cancellable=true,remap=false,require=1)
    private static void quantumchamberTest$platform(CallbackInfoReturnable<CheckpointPlatform> callback) {
        if(CheckpointPlatformFault.platformUnsupported()) callback.setReturnValue(CheckpointPlatform.UNSUPPORTED);
    }
}
