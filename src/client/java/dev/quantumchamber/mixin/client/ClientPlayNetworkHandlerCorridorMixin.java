package dev.quantumchamber.mixin.client;

import dev.quantumchamber.client.CorridorFrameHold;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.5.0 P4：位置變更套用之前通知 {@link CorridorFrameHold}。注入點在 {@code forceMainThread} 之後，所以只在 render thread 執行一次。 */
@Mixin(ClientPlayNetworkHandler.class)
abstract class ClientPlayNetworkHandlerCorridorMixin {
    @Inject(method = "onPlayerPositionLook", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/network/NetworkThreadUtils;forceMainThread(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/util/thread/ThreadExecutor;)V"))
    private void quantumchamber$holdTheLastFrame(PlayerPositionLookS2CPacket packet, CallbackInfo callback) {
        var client = MinecraftClient.getInstance();
        var player = client.player;
        if (player == null) return;
        var flags = packet.getFlags();
        CorridorFrameHold.beforeMove(client, new Vec3d(
                flags.contains(PositionFlag.X) ? packet.getX() : packet.getX() - player.getX(),
                flags.contains(PositionFlag.Y) ? packet.getY() : packet.getY() - player.getY(),
                flags.contains(PositionFlag.Z) ? packet.getZ() : packet.getZ() - player.getZ()));
    }
}
