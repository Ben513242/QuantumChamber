package dev.quantumchamber.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.quantumchamber.universe.UniverseNetherRoute;
import net.minecraft.block.NetherPortalBlock;
import net.minecraft.entity.Entity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.TeleportTarget;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 1.5.0 P2：地獄門的目的世界與抵達之後的紀錄（{@link UniverseNetherRoute}）；找門、蓋門、座標與落點都照原版。 */
@Mixin(NetherPortalBlock.class)
abstract class NetherPortalUniverseRouteMixin {
    @WrapOperation(method = "createTeleportTarget", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/MinecraftServer;getWorld(Lnet/minecraft/registry/RegistryKey;)Lnet/minecraft/server/world/ServerWorld;"), require = 1)
    private ServerWorld quantumchamber$backToTheUniverse(MinecraftServer server, RegistryKey<World> key, Operation<ServerWorld> original,
                                                         @Local(argsOnly = true) ServerWorld from, @Local(argsOnly = true) Entity entity) {
        var vanilla = original.call(server, key);
        return vanilla == null ? null : UniverseNetherRoute.destination(from, entity, vanilla);
    }

    @ModifyReturnValue(method = "createTeleportTarget", at = @At("RETURN"))
    private TeleportTarget quantumchamber$rememberTheUniverse(TeleportTarget target, @Local(argsOnly = true) ServerWorld from) {
        return target == null ? null : UniverseNetherRoute.remember(from, target);
    }
}
