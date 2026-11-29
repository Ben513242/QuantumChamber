package dev.quantumchamber.universe;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/**
 * canonical 原艙（A）的當次 transfer target（spec §8 :208、:214；plan :342；T6 設計稿 6.1）：呼叫端以 {@code server.getOverworld()} 與 exact live root
 * 當次取得，不造 descriptor 或 UniverseId，也不經 catalog（與 {@link CatalogUniverseTarget} 明確區分）。
 * <ul>
 * <li>{@link #server} 與 {@link #world}：本次 server instance 的 live 參照，只限本次 instance 使用。record 只核 {@code world} 的 key 是 canonical OVERWORLD；
 *     live 身分（{@code world == server.getOverworld()}、exact world）由 {@link UniverseTransferService#moveToHome} 在移動前後各核一次，不以 key 相等代替。</li>
 * <li>{@link #identity}：原 ORIGIN 的 Chamber UUID、Controller 位置與朝向，以及經核的 exact Entry（B）的 world key 與 UniverseId，只作證據與身分比對。
 *     原艙的 ORIGIN／registry／enabled／結構由呼叫端在前一步核對（{@code HomeEndpointAuthority.checkRoot}）；本型別不持有任何原艙、journal 或 catalog 的寫入端。</li>
 * </ul>
 */
public record CanonicalHomeTarget(MinecraftServer server, ServerWorld world, Identity identity) {
    public CanonicalHomeTarget {
        Objects.requireNonNull(server, "server");
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(identity, "identity");
        if (!World.OVERWORLD.equals(world.getRegistryKey())) {
            throw new IllegalArgumentException("canonical home 的 world 必須是 OVERWORLD key");
        }
    }

    /** canonical 落點：同一個 XYZ、速度、yaw 與 pitch，world key 換成 canonical OVERWORLD（spec §8 :215；不找安全 Y）。 */
    public static UniverseTransferPoint destination(UniverseTransferPoint source) {
        Objects.requireNonNull(source, "source");
        return new UniverseTransferPoint(World.OVERWORLD, source.position(), source.velocity(), source.yaw(), source.pitch());
    }

    /**
     * canonical target 的純值身分（{@link HomeTransferResult} 的 MOVED 帶它，不帶 live 參照）。Entry 必須是 {@code entryUniverseId} 的 exact OVERWORLD key：
     * canonical OVERWORLD 不能冒充 Entry，也不能為 A 捏造 UniverseId。
     */
    public record Identity(UUID chamberUuid, BlockPos controllerPos, Direction facing,
            RegistryKey<World> entryWorldKey, UniverseId entryUniverseId) {
        public Identity {
            Objects.requireNonNull(chamberUuid, "chamberUuid");
            controllerPos = Objects.requireNonNull(controllerPos, "controllerPos").toImmutable();
            Objects.requireNonNull(facing, "facing");
            Objects.requireNonNull(entryWorldKey, "entryWorldKey");
            Objects.requireNonNull(entryUniverseId, "entryUniverseId");
            if (!facing.getAxis().isHorizontal()) throw new IllegalArgumentException("原艙朝向必須是水平方向");
            if (!UniverseKeys.world(entryUniverseId, DimensionRole.OVERWORLD).equals(entryWorldKey)) {
                throw new IllegalArgumentException("Entry 必須是 entryUniverseId 的 exact OVERWORLD key");
            }
        }
    }
}
