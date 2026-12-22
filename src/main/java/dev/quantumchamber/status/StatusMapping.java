package dev.quantumchamber.status;

import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberLamp;
import dev.quantumchamber.chamber.ChamberPowerState;
import dev.quantumchamber.chamber.ChamberRecord;
import dev.quantumchamber.chamber.ChamberSessionGateway.EntryVerdict;
import dev.quantumchamber.chamber.ChamberSessionGateway.Presence;
import dev.quantumchamber.chamber.ChamberStructureResult;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus;
import dev.quantumchamber.status.ChamberStatusSnapshot.Activity;
import dev.quantumchamber.status.ChamberStatusSnapshot.Blocker;
import dev.quantumchamber.status.ChamberStatusSnapshot.Fault;
import dev.quantumchamber.status.ChamberStatusSnapshot.Lamp;
import dev.quantumchamber.status.ChamberStatusSnapshot.LastPower;
import dev.quantumchamber.status.ChamberStatusSnapshot.Place;
import dev.quantumchamber.status.ChamberStatusSnapshot.Root;
import dev.quantumchamber.status.ChamberStatusSnapshot.Structure;
import dev.quantumchamber.universe.DimensionRole;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * G1 讀取（{@link ChamberStatusReader}）用的純對應：世界上讀到的值 → 快照的欄位。不讀世界、不寫任何東西，JUnit 可直接測。
 */
final class StatusMapping {
    private StatusMapping() { }

    /** 原版世界裡控制器的身分（讀碼勘誤第 15 點）。 */
    enum OriginIdentity {
        /** 控制器的 UUID 和登記紀錄相同（或還沒認領，1.3.3 S17），紀錄是沒有拆除的原艙。 */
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
     * <li>有紀錄，但紀錄已拆除，或紀錄不是原艙；</li>
     * <li>控制器的 block entity 不是原艙（協調器 {@code :114} 對原版世界裡這種控制器一律判 INVALID，永遠不會登記；controller 的決定，讀法寫在 R1a 報告）。</li>
     * </ul>
     * 兩邊都沒有（控制器沒有 UUID、也沒有紀錄）才是 {@link OriginIdentity#UNREGISTERED}。控制器沒有 UUID、但有這座原艙的紀錄時算已登記：下一次協調就認領
     * （1.3.3 S17，{@code ChamberRecordRepair.adopt}）。
     */
    static OriginIdentity identity(UUID controllerUuid, ChamberInstanceKind controllerKind, Optional<ChamberRecord> existing) {
        if (controllerKind != ChamberInstanceKind.ORIGIN) return OriginIdentity.MISMATCH;
        var record = existing.orElse(null);
        if (controllerUuid != null && (record == null || !controllerUuid.equals(record.chamberUuid()))) return OriginIdentity.MISMATCH;
        if (record != null && (record.destroyed() || record.instanceKind() != ChamberInstanceKind.ORIGIN)) {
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
     * 1.3.3 S11：旅程進行中而且 {@code waiting}（選門之後、正在等這座艙的條件恢復，含還沒提交塌縮的 DORMANT；只在旅程進行中時才讀）時是 WAITING。
     */
    static Activity activity(boolean permanentlySealedOnly, Presence presence, BooleanSupplier waiting) {
        if (permanentlySealedOnly) return Activity.SEALED;
        return switch (presence) {
            case NONE -> Activity.NONE;
            case PASSAGE -> Activity.PASSAGE;
            case BUSY -> Activity.OTHER_END_BUSY;
            case ARMING, ACTIVE, RETURNING, COLLAPSE, UNKNOWN -> waiting.getAsBoolean() ? Activity.WAITING : Activity.TRIP;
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

    /** 投影艙「原艙」那一行（spec 4.2 第 5 點），以及它帶出的乙表原因（乙 2、4、9；原艙沒載入或無法確認時沒有原因）。 */
    record RootLine(Root root, Optional<Blocker> blocker) { }

    /**
     * 投影艙「原艙」那一行的判斷順序（brief R1b 改動 2，第一個成立的決定）：
     * <ol>
     * <li>端點讀不到（{@code entryRoot} 為空）或端點判定 UNVERIFIED：無法確認，乙 4。1.4.0 W5：投影艙自己的結構（{@code structure}）不完整時，端點本來就核不過，
     *     原因由乙 5 說明，這裡不再列乙 4；結構完整或無法確認時照舊。</li>
     * <li>端點判定 DEAD：已拆除，乙 2。</li>
     * <li>原艙的區塊沒有全部載入（{@code rootLoaded}）：登記紀錄的最後記錄（spec D-4）；沒有這筆紀錄時無法確認。不做原艙檢查。</li>
     * <li>其他：原艙檢查（{@code checkRoot}，要求有電）。UNKNOWN 是無法確認；LOW、DISABLED、INVALID_STRUCTURE、IDENTITY_MISMATCH 帶乙 9 的對應原因。
     *     DESTROYED 只在端點判定之後登記又變了才會出現，照 {@code checkRoot} 寫已拆除，原因同乙 2（controller 讀法，R1b 報告）。</li>
     * </ol>
     * 後三個參數只在走到那一步時才讀（{@code rootLoaded}、{@code record}、{@code check} 都由呼叫端傳入，呼叫端在端點讀不到時無法組出原艙）。
     */
    static RootLine root(Structure structure, boolean endpointKnown, EntryVerdict verdict, BooleanSupplier rootLoaded, Supplier<Optional<ChamberRecord>> record,
            Supplier<RootStatus> check) {
        if (!endpointKnown || verdict == EntryVerdict.UNVERIFIED)
            return new RootLine(new Root.Unknown(), structure == Structure.INCOMPLETE ? Optional.empty() : Optional.of(Blocker.ENTRY_UNVERIFIED));
        if (verdict == EntryVerdict.DEAD) return new RootLine(new Root.Checked(RootStatus.DESTROYED), Optional.of(Blocker.DEAD));
        if (!rootLoaded.getAsBoolean()) {
            Root last = record.get().<Root>map(found -> new Root.Unloaded(lastPower(found.powerState()), found.enabled())).orElseGet(Root.Unknown::new);
            return new RootLine(last, Optional.empty());
        }
        var status = check.get();
        return switch (status) {
            case UNKNOWN -> new RootLine(new Root.Unknown(), Optional.empty());
            case READY -> new RootLine(new Root.Checked(status), Optional.empty());
            case LOW -> new RootLine(new Root.Checked(status), Optional.of(Blocker.ROOT_UNPOWERED));
            case DISABLED -> new RootLine(new Root.Checked(status), Optional.of(Blocker.ROOT_DISABLED));
            case INVALID_STRUCTURE -> new RootLine(new Root.Checked(status), Optional.of(Blocker.ROOT_INVALID));
            case IDENTITY_MISMATCH -> new RootLine(new Root.Checked(status), Optional.of(Blocker.ROOT_IDENTITY));
            case DESTROYED -> new RootLine(new Root.Checked(status), Optional.of(Blocker.DEAD));
        };
    }

    /** 登記紀錄的電位 → 報告的「最後記錄」（spec 4.2 第 5 點：RETURNING 是返還保護中，不是旅程中）。 */
    static LastPower lastPower(ChamberPowerState state) {
        return switch (state) {
            case POWERED -> LastPower.POWERED;
            case OFF -> LastPower.OFF;
            case RETURNING -> LastPower.RETURNING;
            case UNKNOWN -> LastPower.UNKNOWN;
        };
    }
}
