package dev.quantumchamber.gametest.mixin;

import net.minecraft.server.world.ServerChunkManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 僅 testmod（1.5.0 P3）：讀一個世界目前生不生怪。 */
@Mixin(ServerChunkManager.class)
public interface ServerChunkManagerSpawnTestAccessor {
    @Accessor("spawnMonsters") boolean quantumchamberTest$spawnMonsters();
}
