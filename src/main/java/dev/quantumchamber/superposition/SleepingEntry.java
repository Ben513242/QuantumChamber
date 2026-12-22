package dev.quantumchamber.superposition;

import dev.quantumchamber.corridor.CorridorPageManager.PhysicalPose;
import net.minecraft.entity.EntityPose;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/**
 * 1.3.3 S13：睡著的參與者入場。起床由 {@code SessionTransferService.move} 在移動之前做；快照是睡姿的位置（床的高度），床架得高時站起來會超出入口艙的頂，
 * 這裡先把目的位置往下移到站得下的高度。
 */
final class SleepingEntry {
    private SleepingEntry() {}

    static PhysicalPose standing(ServerPlayerEntity player,Box entrance,PhysicalPose pose) {
        if(player==null || !player.isSleeping()) return pose;
        double highest=entrance.maxY-player.getDimensions(EntityPose.STANDING).height()-1e-3;
        var at=pose.position();
        return at.y<=highest ? pose : new PhysicalPose(new Vec3d(at.x,highest,at.z),pose.velocity(),pose.yaw(),pose.pitch());
    }
}
