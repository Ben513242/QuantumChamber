package dev.quantumchamber.gametest.mixin;

import net.minecraft.server.world.ServerChunkManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 不等下一個 tick，立刻套用 ticket 的增減。 */
@Mixin(ServerChunkManager.class)
public interface ServerChunkManagerTestInvoker {
    @Invoker("updateChunks") boolean quantumchamberTest$updateChunks();
}
