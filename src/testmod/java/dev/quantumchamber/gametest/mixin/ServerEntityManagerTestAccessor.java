package dev.quantumchamber.gametest.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.server.world.ServerEntityManager;
import net.minecraft.world.entity.EntityTrackingStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 哪些 chunk 的實體已經開始追蹤（沒有列出的是還沒）。 */
@Mixin(ServerEntityManager.class)
public interface ServerEntityManagerTestAccessor {
    @Accessor("trackingStatuses") Long2ObjectMap<EntityTrackingStatus> quantumchamberTest$trackingStatuses();
}
