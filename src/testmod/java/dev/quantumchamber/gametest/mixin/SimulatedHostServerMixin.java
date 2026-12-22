package dev.quantumchamber.gametest.mixin;

import com.mojang.authlib.GameProfile;
import dev.quantumchamber.gametest.HostReturnSaveGameTests.SimulatedHost;
import net.minecraft.test.TestServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 僅 testmod（1.3.3 S14）：裝著模擬主機時，比照 {@code IntegratedServer}：{@code isHost} 認得他、{@code isDedicated} 為 false。沒裝時不變。
 * Fabric 的 GameTest API 也在 {@code isDedicated} 的開頭注入（一律回 true），priority 低於預設值（先套用），這裡的判斷才會先執行。
 */
@Mixin(value=TestServer.class,priority=900)
abstract class SimulatedHostServerMixin {
    @Inject(method="isHost(Lcom/mojang/authlib/GameProfile;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void quantumchamberTest$host(GameProfile profile,CallbackInfoReturnable<Boolean> callback) {
        if(SimulatedHost.is(profile.getId())) callback.setReturnValue(true);
    }

    @Inject(method="isDedicated()Z",at=@At("HEAD"),cancellable=true,require=1)
    private void quantumchamberTest$integrated(CallbackInfoReturnable<Boolean> callback) {
        if(SimulatedHost.installed()) callback.setReturnValue(false);
    }
}
