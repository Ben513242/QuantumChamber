package dev.quantumchamber.status;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberPowerState;
import dev.quantumchamber.chamber.ChamberRecord;
import dev.quantumchamber.chamber.ChamberSessionGateway.EntryVerdict;
import dev.quantumchamber.chamber.ChamberSessionGateway.Presence;
import dev.quantumchamber.chamber.ChamberStructureResult.Failure;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus;
import dev.quantumchamber.status.ChamberStatusSnapshot.Activity;
import dev.quantumchamber.status.ChamberStatusSnapshot.Blocker;
import dev.quantumchamber.status.ChamberStatusSnapshot.Fault;
import dev.quantumchamber.status.ChamberStatusSnapshot.LastPower;
import dev.quantumchamber.status.ChamberStatusSnapshot.Root;
import dev.quantumchamber.status.ChamberStatusSnapshot.Structure;
import dev.quantumchamber.status.StatusMapping.OriginIdentity;
import dev.quantumchamber.status.StatusMapping.RootLine;
import dev.quantumchamber.universe.DimensionRole;
import java.util.EnumMap;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.junit.jupiter.api.Assertions;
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
                () -> assertEquals(OriginIdentity.REGISTERED, StatusMapping.identity(null, ORIGIN, registered), "有紀錄、控制器沒有 UUID：下一次協調就認領（1.3.3 S17）"),
                () -> assertEquals(OriginIdentity.MISMATCH, StatusMapping.identity(null, ORIGIN, Optional.of(record(SELF, ORIGIN, true))), "紀錄已拆除：不認領"),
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
            assertEquals(expected.get(presence), StatusMapping.activity(false, presence, () -> false), presence.name());
            assertEquals(Activity.SEALED, StatusMapping.activity(true, presence, () -> true), "永久封存優先：" + presence);
        }
    }

    /** 1.3.3 S11：選門之後在等待條件恢復的旅程和一般的「旅程進行中」分開，還沒提交塌縮的（DORMANT）也算；沒有旅程、通道已開或另一端忙碌時不問是不是在等待。 */
    @Test
    void waitingTripIsToldApartFromATripInProgress() {
        for (var presence : Presence.values()) {
            if (StatusMapping.activity(false, presence, () -> false) == Activity.TRIP) {
                assertEquals(Activity.WAITING, StatusMapping.activity(false, presence, () -> true), presence.name());
                continue;
            }
            assertEquals(StatusMapping.activity(false, presence, () -> false),
                    StatusMapping.activity(false, presence, () -> { throw new AssertionError("不是選門之後的旅程時不查詢等待：" + presence); }), presence.name());
        }
    }

    // ---------------------------------------------------------------- R1b：投影艙的「原艙」那一行

    private static final BooleanSupplier NOT_LOADED_CHECK = () -> Assertions.<Boolean>fail("這一步之前就該決定，不該再看原艙的區塊");
    private static final Supplier<Optional<ChamberRecord>> NOT_RECORD_READ = () -> Assertions.fail("這一步之前就該決定，不該再讀登記紀錄");
    private static final Supplier<RootStatus> NOT_CHECKED = () -> Assertions.fail("這一步之前就該決定，不該做原艙檢查");

    private static RootLine line(Root root, Blocker blocker) {
        return new RootLine(root, Optional.ofNullable(blocker));
    }

    private static Supplier<Optional<ChamberRecord>> last(ChamberPowerState power, boolean enabled) {
        return () -> Optional.of(new ChamberRecord(SELF, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, new BlockPos(0, 70, 0), Direction.NORTH,
                ChamberInstanceKind.ORIGIN, enabled, false, power));
    }

    /**
     * R1b（brief 改動 2 的四步）：第一個成立的決定「原艙」那一行與它帶出的原因。防的是報告寫錯原艙的原因（例如 Dead Chamber 寫成無法確認、原艙停用寫成沒電），
     * 以及原艙沒載入時仍去做原艙檢查（spec D-4：沒載入就只用登記紀錄的最後記錄）。走不到的步驟用會讓測試失敗的 supplier 代表。
     */
    @Test
    void rootLineFollowsTheBriefOrder() {
        assertAll(
                () -> assertEquals(line(new Root.Unknown(), Blocker.ENTRY_UNVERIFIED),
                        StatusMapping.root(Structure.COMPLETE, false, EntryVerdict.VERIFIED, NOT_LOADED_CHECK, NOT_RECORD_READ, NOT_CHECKED), "1：端點讀不到"),
                () -> assertEquals(line(new Root.Unknown(), Blocker.ENTRY_UNVERIFIED),
                        StatusMapping.root(Structure.COMPLETE, true, EntryVerdict.UNVERIFIED, NOT_LOADED_CHECK, NOT_RECORD_READ, NOT_CHECKED), "1：端點判定 UNVERIFIED"),
                () -> assertEquals(line(new Root.Checked(RootStatus.DESTROYED), Blocker.DEAD),
                        StatusMapping.root(Structure.COMPLETE, true, EntryVerdict.DEAD, NOT_LOADED_CHECK, NOT_RECORD_READ, NOT_CHECKED), "2：端點判定 DEAD"),
                () -> assertEquals(line(new Root.Unloaded(LastPower.OFF, true), null),
                        StatusMapping.root(Structure.COMPLETE, true, EntryVerdict.VERIFIED, () -> false, last(ChamberPowerState.OFF, true), NOT_CHECKED), "3：沒載入，最後記錄沒電、已啟用"),
                () -> assertEquals(line(new Root.Unloaded(LastPower.RETURNING, false), null),
                        StatusMapping.root(Structure.COMPLETE, true, EntryVerdict.VERIFIED, () -> false, last(ChamberPowerState.RETURNING, false), NOT_CHECKED),
                        "3：沒載入，最後記錄返還保護中、已停用"),
                () -> assertEquals(line(new Root.Unknown(), null),
                        StatusMapping.root(Structure.COMPLETE, true, EntryVerdict.VERIFIED, () -> false, Optional::empty, NOT_CHECKED), "3：沒載入，登記沒有這筆"));
        var expected = new EnumMap<RootStatus, RootLine>(RootStatus.class);
        expected.put(RootStatus.READY, line(new Root.Checked(RootStatus.READY), null));
        expected.put(RootStatus.UNKNOWN, line(new Root.Unknown(), null));
        expected.put(RootStatus.LOW, line(new Root.Checked(RootStatus.LOW), Blocker.ROOT_UNPOWERED));
        expected.put(RootStatus.DISABLED, line(new Root.Checked(RootStatus.DISABLED), Blocker.ROOT_DISABLED));
        expected.put(RootStatus.INVALID_STRUCTURE, line(new Root.Checked(RootStatus.INVALID_STRUCTURE), Blocker.ROOT_INVALID));
        expected.put(RootStatus.IDENTITY_MISMATCH, line(new Root.Checked(RootStatus.IDENTITY_MISMATCH), Blocker.ROOT_IDENTITY));
        expected.put(RootStatus.DESTROYED, line(new Root.Checked(RootStatus.DESTROYED), Blocker.DEAD));
        assertEquals(Set.of(RootStatus.values()), expected.keySet(), "每一種原艙檢查結果都要有對應");
        for (var status : RootStatus.values()) {
            assertEquals(expected.get(status), StatusMapping.root(Structure.COMPLETE, true, EntryVerdict.VERIFIED, () -> true, NOT_RECORD_READ, () -> status), "4：原艙檢查 " + status);
        }
    }

    /**
     * 1.4.0 W5：投影艙少一格外殼時端點判定一定是 UNVERIFIED。這時真正的原因是結構（reader 另外列出），再說「無法確認身分、請管理員處理」會把玩家帶錯方向。
     * 結構完整或無法確認（有區塊沒載入）時仍然要列出身分的原因。
     */
    @Test
    void incompleteStructureDoesNotAlsoBlameTheIdentity() {
        for (var structure : Structure.values()) {
            var blocker = structure == Structure.INCOMPLETE ? null : Blocker.ENTRY_UNVERIFIED;
            assertEquals(line(new Root.Unknown(), blocker),
                    StatusMapping.root(structure, false, EntryVerdict.UNVERIFIED, NOT_LOADED_CHECK, NOT_RECORD_READ, NOT_CHECKED), "端點讀不到，結構 " + structure);
            assertEquals(line(new Root.Unknown(), blocker),
                    StatusMapping.root(structure, true, EntryVerdict.UNVERIFIED, NOT_LOADED_CHECK, NOT_RECORD_READ, NOT_CHECKED), "端點判定 UNVERIFIED，結構 " + structure);
        }
    }

    @Test
    void lastPowerKeepsEveryRegistryPowerState() {
        for (var state : ChamberPowerState.values()) assertEquals(state.name(), StatusMapping.lastPower(state).name(), state.name());
    }
}
