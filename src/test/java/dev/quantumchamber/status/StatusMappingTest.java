package dev.quantumchamber.status;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberPowerState;
import dev.quantumchamber.chamber.ChamberRecord;
import dev.quantumchamber.chamber.ChamberSessionGateway.Presence;
import dev.quantumchamber.chamber.ChamberStructureResult.Failure;
import dev.quantumchamber.status.ChamberStatusSnapshot.Activity;
import dev.quantumchamber.status.ChamberStatusSnapshot.Fault;
import dev.quantumchamber.status.StatusMapping.OriginIdentity;
import dev.quantumchamber.universe.DimensionRole;
import java.util.EnumMap;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;

/**
 * G1 R1a：讀取用的純對應（{@link StatusMapping}）。防的是報告和協調器實際的判斷不一致：身分照協調器的規則分成已登記、還沒登記、身分不符（讀碼勘誤第 15 點；分錯時報告會說
 * 「還沒登記，第一次有電時登記」或「可以出發」，協調器卻永遠判 INVALID）；結構不完整時缺項不能是空的（C1 審查 Minor 1）；旅程狀態照 spec 4.3 甲的表。
 */
class StatusMappingTest {
    private static final UUID SELF = UUID.randomUUID();

    private static ChamberRecord record(UUID uuid, ChamberInstanceKind kind, boolean destroyed) {
        return new ChamberRecord(uuid, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, new BlockPos(0, 70, 0), Direction.NORTH, kind, true, destroyed,
                ChamberPowerState.POWERED);
    }

    private static final ChamberInstanceKind ORIGIN = ChamberInstanceKind.ORIGIN;

    @Test
    void identityFollowsTheCoordinatorRules() {
        var registered = Optional.of(record(SELF, ORIGIN, false));
        assertAll(
                () -> assertEquals(OriginIdentity.UNREGISTERED, StatusMapping.identity(null, ORIGIN, Optional.empty()), "兩邊都沒有：還沒登記"),
                () -> assertEquals(OriginIdentity.REGISTERED, StatusMapping.identity(SELF, ORIGIN, registered), "UUID 相同、原艙、沒拆除：已登記"),
                () -> assertEquals(OriginIdentity.MISMATCH, StatusMapping.identity(SELF, ORIGIN, Optional.empty()), "控制器有 UUID、沒有紀錄"),
                () -> assertEquals(OriginIdentity.MISMATCH, StatusMapping.identity(UUID.randomUUID(), ORIGIN, registered), "紀錄的 UUID 不同"),
                () -> assertEquals(OriginIdentity.MISMATCH, StatusMapping.identity(null, ORIGIN, registered), "有紀錄、控制器沒有 UUID"),
                () -> assertEquals(OriginIdentity.MISMATCH, StatusMapping.identity(SELF, ORIGIN, Optional.of(record(SELF, ORIGIN, true))), "紀錄已拆除"),
                () -> assertEquals(OriginIdentity.MISMATCH,
                        StatusMapping.identity(SELF, ORIGIN, Optional.of(record(SELF, ChamberInstanceKind.PROJECTION, false))), "紀錄不是原艙"),
                () -> assertEquals(OriginIdentity.MISMATCH, StatusMapping.identity(SELF, ChamberInstanceKind.PROJECTION, registered),
                        "原版世界裡的控制器 block entity 不是原艙（協調器 :114 永遠判 INVALID）"),
                () -> assertEquals(OriginIdentity.MISMATCH, StatusMapping.identity(null, ChamberInstanceKind.PROJECTION, Optional.empty()),
                        "不是原艙的控制器沒有紀錄也不是還沒登記"));
    }

    @Test
    void everyStructureFailureMapsToAFault() {
        assertAll(
                () -> assertEquals(Set.of(Fault.SHELL), StatusMapping.faults(Set.of(Failure.SHELL_MISSING))),
                () -> assertEquals(Set.of(Fault.SHELL), StatusMapping.faults(Set.of(Failure.CONTROLLER_MISSING)), "缺控制器歸外殼，不留空"),
                () -> assertEquals(Set.of(Fault.BULKHEAD), StatusMapping.faults(Set.of(Failure.BULKHEAD_MISSING))),
                () -> assertEquals(Set.of(Fault.MIXED), StatusMapping.faults(Set.of(Failure.BULKHEAD_MIXED))),
                () -> assertEquals(Set.of(Fault.SHELL, Fault.MIXED), StatusMapping.faults(Set.of(Failure.SHELL_MISSING, Failure.CONTROLLER_MISSING, Failure.BULKHEAD_MIXED))));
        for (var failure : Failure.values()) assertEquals(1, StatusMapping.faults(Set.of(failure)).size(), failure.name());
    }

    @Test
    void activityFollowsTheDepartureTable() {
        var expected = new EnumMap<Presence, Activity>(Presence.class);
        expected.put(Presence.NONE, Activity.NONE);
        expected.put(Presence.ARMING, Activity.TRIP);
        expected.put(Presence.ACTIVE, Activity.TRIP);
        expected.put(Presence.RETURNING, Activity.TRIP);
        expected.put(Presence.UNKNOWN, Activity.TRIP);
        expected.put(Presence.COLLAPSE, Activity.TRIP);
        expected.put(Presence.PASSAGE, Activity.PASSAGE);
        expected.put(Presence.BUSY, Activity.OTHER_END_BUSY);
        assertEquals(Set.of(Presence.values()), expected.keySet(), "每一種旅程狀態都要有對應");
        for (var presence : Presence.values()) {
            assertEquals(expected.get(presence), StatusMapping.activity(false, presence), presence.name());
            assertEquals(Activity.SEALED, StatusMapping.activity(true, presence), "永久封存優先：" + presence);
        }
    }
}
