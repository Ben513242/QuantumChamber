package dev.quantumchamber.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.quantumchamber.client.CorridorFrameHold;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 1.5.0 P4：送上螢幕的那一步，等待中改用上一格畫面的複本（{@link CorridorFrameHold}）。 */
@Mixin(MinecraftClient.class)
abstract class MinecraftClientFrameMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gl/Framebuffer;draw(II)V"), require = 1)
    private void quantumchamber$presentHeldFrame(Framebuffer framebuffer, int width, int height, Operation<Void> original) {
        original.call(CorridorFrameHold.presented((MinecraftClient) (Object) this, framebuffer), width, height);
    }
}
