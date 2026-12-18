package dev.quantumchamber.status;

import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberLamp;
import dev.quantumchamber.chamber.ChamberRecord;
import dev.quantumchamber.chamber.ChamberSessionGateway.Presence;
import dev.quantumchamber.chamber.ChamberStructureResult;
import dev.quantumchamber.status.ChamberStatusSnapshot.Activity;
import dev.quantumchamber.status.ChamberStatusSnapshot.Fault;
import dev.quantumchamber.status.ChamberStatusSnapshot.Lamp;
import dev.quantumchamber.status.ChamberStatusSnapshot.Place;
import dev.quantumchamber.universe.DimensionRole;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * G1 讀取（{@link ChamberStatusReader}）用的純對應：世界上讀到的值 → 快照的欄位。不讀世界、不寫任何東西，JUnit 可直接測。
 */
final class StatusMapping {
    private StatusMapping() { }

    /** 原版世界裡控制器的身分（讀碼勘誤第 15 點）。 */
    enum OriginIdentity {
        /** 控制器的 UUID 和登記紀錄相同，紀錄是沒有拆除的原艙。 */
        REGISTERED,
        /** 控制器沒有 UUID，這個位置與朝向也沒有登記紀錄。 */
        UNREGISTERED,
        /** 乙 3：控制器的身分和登記不符。 */
        MISMATCH
    }

    /**
     * 身分規則照協調器（{@code ChamberPowerCoordinator.java:114}、{@code :123-125}），下列任一成立就是 {@link OriginIdentity#MISMATCH}：
     * <ul>
     * <li>控制器有 UUID，但這個位置與朝向沒有紀錄，或紀錄的 UUID 不同；</li>
     * <li>有紀錄，但控制器沒有 UUID，或紀錄已拆除，或紀錄不是原艙；</li>
     * <li>控制器的 block entity 不是原艙（協調器 {@code :114} 對原版世界裡這種控制器一律判 INVALID，永遠不會登記；controller 的決定，讀法寫在 R1a 報告）。</li>
     * </ul>
     * 兩邊都沒有（控制器沒有 UUID、也沒有紀錄）才是 {@link OriginIdentity#UNREGISTERED}。
     */
    static OriginIdentity identity(UUID controllerUuid, ChamberInstanceKind controllerKind, Optional<ChamberRecord> existing) {
        if (controllerKind != ChamberInstanceKind.ORIGIN) return OriginIdentity.MISMATCH;
        var record = existing.orElse(null);
        if (controllerUuid != null && (record == null || !controllerUuid.equals(record.chamberUuid()))) return OriginIdentity.MISMATCH;
        if (record != null && (controllerUuid == null || record.destroyed() || record.instanceKind() != ChamberInstanceKind.ORIGIN)) {
            return OriginIdentity.MISMATCH;
        }
        return record == null ? OriginIdentity.UNREGISTERED : OriginIdentity.REGISTERED;
    }

    /**
     * {@code validate} 的缺項 → 快照的缺項（C1 審查 Minor 1 的裁示）：{@code CONTROLLER_MISSING} 歸外殼（控制器在外殼的前牆上；從控制器本身推出的艙框實際上走不到），
     * 所以結構不完整時缺項一定不是空的。
     */
    static Set<Fault> faults(Set<ChamberStructureResult.Failure> failures) {
        var faults = EnumSet.noneOf(Fault.class);
        for (var failure : failures) {
            faults.add(switch (failure) {
                case SHELL_MISSING, CONTROLLER_MISSING -> Fault.SHELL;
                case BULKHEAD_MISSING -> Fault.BULKHEAD;
                case BULKHEAD_MIXED -> Fault.MIXED;
            });
        }
        return faults;
    }

    /**
     * spec 4.3 甲 1～3：永久封存優先；其次依旅程狀態，PASSAGE 是通道開，ARMING、ACTIVE、RETURNING、COLLAPSE、UNKNOWN 都是旅程進行中，BUSY 是另一端有旅程。
     */
    static Activity activity(boolean permanentlySealedOnly, Presence presence) {
        if (permanentlySealedOnly) return Activity.SEALED;
        return switch (presence) {
            case NONE -> Activity.NONE;
            case PASSAGE -> Activity.PASSAGE;
            case BUSY -> Activity.OTHER_END_BUSY;
            case ARMING, ACTIVE, RETURNING, COLLAPSE, UNKNOWN -> Activity.TRIP;
        };
    }

    /** 方塊狀態 {@code lamp} 的值（{@link ChamberLamp}）→ 燈號。 */
    static Lamp lamp(int value) {
        return switch (value) {
            case ChamberLamp.OFF -> Lamp.OFF;
            case ChamberLamp.IDLE -> Lamp.IDLE;
            case ChamberLamp.READY -> Lamp.READY;
            case ChamberLamp.ACTIVE -> Lamp.TRIP;
            case ChamberLamp.PASSAGE -> Lamp.PASSAGE;
            case ChamberLamp.DEAD -> Lamp.DEAD;
            default -> throw new IllegalStateException("未知的燈號值：" + value);
        };
    }

    /** 原版世界 → 報告的地方（spec 4.2 第 2 點）。 */
    static Place place(DimensionRole role) {
        return switch (role) {
            case OVERWORLD -> Place.HOME_WORLD;
            case NETHER -> Place.NETHER;
            case END -> Place.END;
        };
    }
}
