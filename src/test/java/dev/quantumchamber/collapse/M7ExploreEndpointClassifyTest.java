package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootRecord;
import dev.quantumchamber.universe.DimensionRole;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;

/** 原艙紀錄的分類（M8 spec 第 6 節、D-26）：只有健康的 registry 沒有這座艙、或紀錄是 destroyed 才是原艙已拆除；讀不到與身分不符都是無法確認。 */
class M7ExploreEndpointClassifyTest {
    private static final ChamberFrame FRAME = new ChamberFrame(new BlockPos(15, 70, 14), Direction.NORTH);

    @Test void healthyRegistryMissingRecordIsDead() {
        var state = new ChamberRegistryState();
        var chamber = state.registry().registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, FRAME).chamberUuid();
        assertEquals(RootRecord.REGISTERED, HomeEndpointAuthority.rootRecord(() -> state, root(chamber, Direction.NORTH)));
        assertEquals(RootRecord.DEAD, HomeEndpointAuthority.rootRecord(() -> state, root(UUID.randomUUID(), Direction.NORTH)));
        assertEquals(RootRecord.DEAD, HomeEndpointAuthority.rootRecord(ChamberRegistryState::new, root(chamber, Direction.NORTH)));
    }

    @Test void destroyedRecordIsDead() {
        var chamber = UUID.randomUUID();
        var destroyed = loaded(chamber, true);
        assertTrue(destroyed.loadError().isEmpty() && destroyed.registry().records().get(chamber).destroyed());
        assertEquals(RootRecord.DEAD, HomeEndpointAuthority.rootRecord(() -> destroyed, root(chamber, Direction.NORTH)));
        var standing = loaded(chamber, false);
        assertEquals(RootRecord.REGISTERED, HomeEndpointAuthority.rootRecord(() -> standing, root(chamber, Direction.NORTH)));
        assertEquals(RootRecord.UNVERIFIED, HomeEndpointAuthority.rootRecord(() -> standing, root(chamber, Direction.SOUTH)), "紀錄還在但身分不符，不是已拆除");
    }

    @Test void unhealthyOrThrowingRegistryIsUnverified() {
        var chamber = UUID.randomUUID();
        var unhealthy = ChamberRegistryState.fromNbt(new NbtCompound());
        assertTrue(unhealthy.loadError().isPresent() && unhealthy.registry().records().isEmpty(), "不健康的 registry 讀起來也沒有這座艙");
        assertEquals(RootRecord.UNVERIFIED, HomeEndpointAuthority.rootRecord(() -> unhealthy, root(chamber, Direction.NORTH)));
        assertEquals(RootRecord.UNVERIFIED, HomeEndpointAuthority.rootRecord(() -> { throw new IllegalStateException("registry 讀取失敗"); }, root(chamber, Direction.NORTH)));
    }

    private static ChamberOriginAuthority root(UUID chamber, Direction facing) {
        return new ChamberOriginAuthority(chamber, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, FRAME.controllerPos(), facing, ChamberInstanceKind.ORIGIN);
    }

    /** 經正式 codec 讀回的 registry，唯一一筆紀錄是 {@code chamber}。 */
    private static ChamberRegistryState loaded(UUID chamber, boolean destroyed) {
        var state = new ChamberRegistryState();
        state.registry().registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, FRAME);
        var nbt = state.writeNbt(new NbtCompound());
        var row = nbt.getList("Records", NbtElement.COMPOUND_TYPE).getCompound(0);
        row.putUuid("ChamberUuid", chamber);
        row.putBoolean("Destroyed", destroyed);
        return ChamberRegistryState.fromNbt(nbt);
    }
}
