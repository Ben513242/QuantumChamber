package dev.quantumchamber.collapse;

import java.util.Collection;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/**
 * 投影艙第一次出現在某個宇宙時，對目的世界的 7×7×7 做的事（M8 T12A；spec 修訂 R-1、D-34～D-37）。
 * <p>RED 的腳手架：{@link #arrive} 與 {@link #savePlayers} 還沒有人呼叫，也不做事；{@link #inside} 原樣回傳。之後的步驟才實作。
 */
final class ProjectionArrival {
    /** 死亡訊息的 key（spec 修訂 R-1 第 5 點、D-35；字句由 controller 撰寫）。 */
    static final String DEATH_MESSAGE = "death.attack.quantumchamber.projection";

    private ProjectionArrival() {}

    /** 第一次出現（腳手架：不做事）。 */
    static void arrive(CollapseTarget target, ServerWorld world, Collection<UUID> killed) {
    }

    /** 第一次出現之後第一次成功的 checkpoint 之後，存下死者的 playerdata（腳手架：不做事）。 */
    static void savePlayers(MinecraftServer server, DestinationPreparer.SessionProgress session, UUID sid) {
    }

    /** 寬 {@code width}、高 {@code height}、腳在 {@code pos} 的實體，bbox 完整在 {@code interior} 內的最近位置（腳手架：原樣回傳）。 */
    static Vec3d inside(Box interior, Vec3d pos, double width, double height) {
        return pos;
    }
}
