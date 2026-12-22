package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.gametest.HostReturnSaveGameTests.SimulatedHost;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.PlayerManager;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 僅 testmod（1.3.3 S14）：裝著模擬主機時，比照 {@code IntegratedPlayerManager}：存玩家時留下主機的那一份，{@code MinecraftServer.save} 把它寫進 {@code level.dat}。 */
@Mixin(PlayerManager.class)
abstract class SimulatedHostPlayerManagerMixin {
    @Inject(method="savePlayerData(Lnet/minecraft/server/network/ServerPlayerEntity;)V",at=@At("HEAD"),require=1)
    private void quantumchamberTest$saved(ServerPlayerEntity player,CallbackInfo callback) { SimulatedHost.saved(player); }

    @Inject(method="getUserData()Lnet/minecraft/nbt/NbtCompound;",at=@At("HEAD"),cancellable=true,require=1)
    private void quantumchamberTest$userData(CallbackInfoReturnable<NbtCompound> callback) {
        var data=SimulatedHost.userData();
        if(data!=null) callback.setReturnValue(data);
    }
}
