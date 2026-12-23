package dev.quantumchamber.gametest.mixin;

import java.util.List;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.spawner.SpecialSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 僅 testmod（1.5.0 P3）：讀一個世界的特殊生成器清單。 */
@Mixin(ServerWorld.class)
public interface ServerWorldSpawnersTestAccessor {
    @Accessor("spawners") List<SpecialSpawner> quantumchamberTest$spawners();
}
