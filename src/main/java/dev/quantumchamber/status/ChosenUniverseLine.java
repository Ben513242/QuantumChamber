package dev.quantumchamber.status;

import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.candidate.SourceWorldSupport;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chosen.ChosenDoor;
import dev.quantumchamber.chosen.ChosenDoorNotice;
import dev.quantumchamber.chosen.ChosenUniverses;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.status.ChamberStatusSnapshot.Kind;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.Optional;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

/** 狀態報告最後一行：查看的人指定的宇宙，從這座艙去不去得了（1.7.0 S1）。沒有指定、或這不是能出發的艙時沒有這一行。和報告其他部分一樣只讀記憶體。 */
final class ChosenUniverseLine {
    static final String PREFIX = "message.quantumchamber.status.chosen.";
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("quantumchamber");

    private ChosenUniverseLine() {}

    static Optional<Text> read(ServerPlayerEntity player, ServerWorld world, BlockPos controller, Kind kind) {
        var target = ChosenUniverses.of(player.getUuid());
        if (target.isEmpty() || kind == Kind.UNRECOGNIZED || kind == Kind.CORRIDOR_ENTRANCE) return Optional.empty();
        // 1.8.0 S2：這座艙根本不能出發，報告已經寫了原因，不再說指定的宇宙去得了。
        if (kind != Kind.PROJECTION && SourceWorldSupport.blocksDeparture(world.getServer())) return Optional.empty();
        try {
            var refusal = kind == Kind.PROJECTION ? projection(world, controller, target.get()) : origin(world, controller, target.get());
            return Optional.of(Text.translatable(PREFIX + refusal.map(ChosenUniverseLine::key).orElse("ready"), ChosenDoorNotice.label(player, target.get(), true)));
        } catch (RuntimeException unreadable) {
            // 只少這一行：宇宙或投影的資料讀不到時，報告的其他部分正是玩家需要看的（G1 spec 3.4）。
            LOGGER.debug("狀態報告讀不到指定的宇宙，略過這一行：{}", unreadable.toString());
            return Optional.empty();
        }
    }

    static String key(ChosenDoor.Reason reason) {
        return switch (reason) {
            case DIMENSION -> "dimension";
            case ALREADY_THERE -> "already_there";
            case UNAVAILABLE -> "unavailable";
            case NO_PROJECTION -> "no_projection";
        };
    }

    private static Optional<ChosenDoor.Reason> origin(ServerWorld world, BlockPos pos, UniverseId target) {
        var entity = controller(world, pos);
        var source = new SourceFamilyRef.Vanilla(world.getRegistryKey(), DimensionRole.fromVanillaKey(world.getRegistryKey()).orElseThrow());
        return ChosenUniverses.refusal(world.getServer(), source, entity.chamberUuid(), new ChamberFrame(pos.toImmutable(), entity.getCachedState().get(ChamberControllerBlock.FACING)), target);
    }

    /** 投影艙的旅程記在原艙名下。讀不到原艙時這座艙出不了發，也說去不了。 */
    private static Optional<ChosenDoor.Reason> projection(ServerWorld world, BlockPos pos, UniverseId target) {
        return HomeEndpointAuthority.entryRoot(world, controller(world, pos)).map(root -> root.endpoint())
                .map(endpoint -> ChosenUniverses.refusal(world.getServer(), new SourceFamilyRef.Catalog(endpoint.universeId(), DimensionRole.OVERWORLD), endpoint.chamberUuid(),
                        new ChamberFrame(endpoint.controllerPos(), endpoint.facing()), target))
                .orElse(Optional.of(ChosenDoor.Reason.UNAVAILABLE));
    }

    private static ChamberControllerBlockEntity controller(ServerWorld world, BlockPos pos) {
        var chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk != null && chunk.getBlockEntity(pos) instanceof ChamberControllerBlockEntity entity) return entity;
        throw new IllegalStateException("控制器沒有載入：" + pos);
    }
}
