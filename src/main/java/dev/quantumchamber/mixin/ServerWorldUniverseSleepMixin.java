package dev.quantumchamber.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.quantumchamber.universe.UniverseKeys;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 1.5.0 P1：宇宙裡的人都睡了，全服跳到早上並停雨。宇宙的世界屬性是唯讀的，所以原版在 {@code tick} 裡改時間與停雨都沒有作用；這裡只把這兩步轉給原本的主世界，
 * 要多少人睡、叫醒誰、看哪些遊戲規則都照原版，每個世界各算各的。
 * <p>不改 {@code setTimeOfDay} 本身：{@code /time add} 會對每個世界各呼叫一次。
 */
@Mixin(ServerWorld.class)
abstract class ServerWorldUniverseSleepMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/world/ServerWorld;setTimeOfDay(J)V"), require = 1)
    private void quantumchamber$morningForEveryWorld(ServerWorld world, long time, Operation<Void> original) {
        if (!UniverseKeys.isUniverseWorld(world.getRegistryKey())) {
            original.call(world, time);
            return;
        }
        // 另一個世界在同一刻已經跳到早上：不再多跳一天。睡滿要 100 ticks，所以一天的頭 100 ticks 內睡滿的人，睡的是剛過去的那一夜。
        var overworld = world.getServer().getOverworld();
        if (Math.floorMod(overworld.getTimeOfDay(), 24000L) >= 100) original.call(overworld, time);
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/world/ServerWorld;resetWeather()V"), require = 1)
    private void quantumchamber$clearSkyForEveryWorld(ServerWorld world, Operation<Void> original) {
        original.call(UniverseKeys.isUniverseWorld(world.getRegistryKey()) ? world.getServer().getOverworld() : world);
    }
}
