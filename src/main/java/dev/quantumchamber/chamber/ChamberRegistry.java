package dev.quantumchamber.chamber;

import dev.quantumchamber.universe.DimensionRole;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public final class ChamberRegistry {
    private final Map<UUID, ChamberRecord> records = new LinkedHashMap<>();
    private final ProjectionIndex projectionIndex = new ProjectionIndex();
    private final Runnable changed;

    public ChamberRegistry() {
        this(() -> { });
    }

    ChamberRegistry(Runnable changed) {
        this.changed = Objects.requireNonNull(changed, "changed");
    }

    /** 以等級 7 登記（M10 之前的版本；M7 T4 testmod 經 {@code ChamberActivationService.attemptArm} 走這裡）。 */
    public ChamberRegistrationResult registerOrigin(Identifier worldKey, DimensionRole role, ChamberFrame frame) {
        return registerOrigin(worldKey, role, frame, ChamberTier.STANDARD);
    }

    /**
     * M10（spec 5.2、5.3）：以 {@code tier} 登記。同一顆 Controller（世界、role、位置、朝向相同）已有紀錄時回 EXISTING，不改等級；{@code tier} 的外框範圍和任何已登記艙的
     * 外框範圍（各自依自己的等級）相交時回 OVERLAP，不寫任何東西。「11 撞到就改用 7」的退回不在這裡，見 {@code ChamberTierJudgment.register}。
     */
    public ChamberRegistrationResult registerOrigin(Identifier worldKey, DimensionRole role, ChamberFrame frame, ChamberTier tier) {
        Objects.requireNonNull(worldKey, "worldKey");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(frame, "frame");
        Objects.requireNonNull(tier, "tier");

        Optional<ChamberRecord> existing = findOrigin(worldKey, role, frame);
        if (existing.isPresent()) {
            return new ChamberRegistrationResult(ChamberRegistrationResult.Status.EXISTING, existing.get().chamberUuid());
        }

        Optional<UUID> overlapping = overlapping(role, ChamberTierGeometry.bounds(frame, tier), null);
        if (overlapping.isPresent()) {
            return new ChamberRegistrationResult(ChamberRegistrationResult.Status.OVERLAP, overlapping.get());
        }

        UUID chamberUuid = UUID.randomUUID();
        ChamberRecord record = new ChamberRecord(
                chamberUuid, worldKey, role, frame.controllerPos(), frame.outwardFacing(),
                ChamberInstanceKind.ORIGIN, true, false, ChamberPowerState.UNKNOWN, tier);
        putLoaded(record);
        changed.run();
        return new ChamberRegistrationResult(ChamberRegistrationResult.Status.CREATED, chamberUuid);
    }

    /** 完全唯讀地查找相同世界、role、Controller 位置與朝向的既有紀錄。 */
    public Optional<ChamberRecord> findOrigin(Identifier worldKey, DimensionRole role, ChamberFrame frame) {
        Objects.requireNonNull(worldKey, "worldKey");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(frame, "frame");
        return records.values().stream()
                .filter(record -> record.originWorldKey().equals(worldKey))
                .filter(record -> record.originDimensionRole() == role)
                .filter(record -> record.anchorPos().equals(frame.controllerPos()))
                .filter(record -> record.facing() == frame.outwardFacing())
                .findFirst();
    }

    /**
     * 擁有 {@code pos} 的原艙（M10 spec 5.4、[D-8]）：空間索引以外框範圍找候選，再以 {@link ChamberTierGeometry#owns} 判斷。tier 7 的擁有格就是本體（結果和 M10 之前相同）；
     * tier 11 是本體加外裝甲，夾層與門前通道不算。本體包含艙內 5×5×5；只問艙體自己的格時用 {@link #bodyAt}。
     */
    public Optional<ChamberRecord> findAt(DimensionRole role, BlockPos pos) {
        for (UUID chamberUuid : projectionIndex.candidates(role, pos)) {
            ChamberRecord record = records.get(chamberUuid);
            if (record != null && contains(bounds(record), pos)
                    && ChamberTierGeometry.owns(frame(record), record.tier(), pos)) {
                return Optional.of(record);
            }
        }
        return Optional.empty();
    }

    /**
     * {@code pos} 是哪一座原艙的艙體格（1.3.3 S2）：{@link #findAt} 之中的外殼面，也就是外殼、Controller、門，tier 11 另加外裝甲（{@link ChamberTierGeometry#invariant}）；
     * 艙內 5×5×5 不算。只看幾何、不讀方塊。保護（{@code ChamberProtectionService.mayMutate}）、生存挖掘、維護互動都經這裡，所以語意一致。
     */
    public Optional<ChamberRecord> bodyAt(DimensionRole role, BlockPos pos) {
        return findAt(role, pos).filter(record -> ChamberTierGeometry.invariant(frame(record), record.tier(), pos));
    }

    public Map<UUID, ChamberRecord> records() {
        return Map.copyOf(records);
    }

    /**
     * G1 spec 第 7 節「重疊查詢」：一座還沒登記的原艙，以 7×7×7 本體登記時會撞到的已登記艙（各自依自己等級的外框範圍）。和 {@link #registerOrigin} 以
     * {@link ChamberTier#STANDARD} 登記時的 OVERLAP 判斷相同；能不能登記只看 7×7×7（11×11×11 撞到時 {@code ChamberTierJudgment.register} 改判 7）。
     * 只用登記紀錄做幾何比對：不讀方塊、不判外裝甲、不寫任何東西。
     */
    public Optional<UUID> overlappingStandard(DimensionRole role, ChamberFrame frame) {
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(frame, "frame");
        return overlapping(role, ChamberTierGeometry.bounds(frame, ChamberTier.STANDARD), null);
    }

    /**
     * 停用／啟用的持久提交點（直接 setter 與維護入口都經這裡）。M7 spec §9.1：啟用先經回程停用防線，已選定旅程的停止尚未 checked 時保持 pending；
     * 停用提交後同步通知防線，回程 latch 尚未 checked 時不回報成功。
     */
    boolean setEnabled(UUID chamberUuid, boolean enabled) {
        ChamberRecord current = records.get(chamberUuid);
        if (current == null || current.enabled() == enabled) {
            return false;
        }
        var roots = ChamberCollapsePort.roots();
        if (enabled && !roots.permitsEnable(this, chamberUuid)) return false;
        records.put(chamberUuid, new ChamberRecord(
                current.chamberUuid(), current.originWorldKey(), current.originDimensionRole(), current.anchorPos(),
                current.facing(), current.instanceKind(), enabled, current.destroyed(), current.powerState(), current.tier()));
        changed.run();
        return enabled || roots.onRootEvent(this, current, ChamberCollapsePort.RootEvent.DISABLED);
    }

    public boolean setPowerState(UUID chamberUuid, ChamberPowerState state) {
        Objects.requireNonNull(chamberUuid, "chamberUuid");
        Objects.requireNonNull(state, "state");
        ChamberRecord current = records.get(chamberUuid);
        if (current == null || current.powerState() == state) {
            return false;
        }
        records.put(chamberUuid, new ChamberRecord(
                current.chamberUuid(), current.originWorldKey(), current.originDimensionRole(), current.anchorPos(),
                current.facing(), current.instanceKind(), current.enabled(), current.destroyed(), state, current.tier()));
        changed.run();
        return true;
    }

    /**
     * M10 spec 3.3「寫入」：把這座艙的登記等級改成 {@code tier}。值和紀錄相同時不做事、不 markDirty；不同時依序：
     * <ol>
     * <li>以新外框範圍做重疊檢查（排除自己），撞到其他已登記艙時不改、回 false；</li>
     * <li>以舊外框範圍從空間索引移除；</li>
     * <li>寫入新紀錄（其他欄位不變）；</li>
     * <li>以新外框範圍加入索引；</li>
     * <li>{@code changed.run()}。</li>
     * </ol>
     * 空間索引以外框範圍加入，所以必須先移除、再加入；保護與 {@link #findAt} 跟著新等級。
     *
     * @return 紀錄的等級現在是 {@code tier}（原本就是，或這次改成）；沒有這筆紀錄或新外框範圍撞到其他已登記艙時回 false（紀錄不變）
     */
    boolean setTier(UUID chamberUuid, ChamberTier tier) {
        Objects.requireNonNull(chamberUuid, "chamberUuid");
        Objects.requireNonNull(tier, "tier");
        ChamberRecord current = records.get(chamberUuid);
        if (current == null) return false;
        if (current.tier() == tier) return true;
        BlockBox next = ChamberTierGeometry.bounds(frame(current), tier);
        if (overlapping(current.originDimensionRole(), next, chamberUuid).isPresent()) return false;
        // 技術席 M-3：新紀錄先建好，移除與加入之間只剩 map 操作，不會因中途丟出讓這座艙從索引消失（失去保護、鄰艙可蓋進來）。
        ChamberRecord updated = new ChamberRecord(
                current.chamberUuid(), current.originWorldKey(), current.originDimensionRole(), current.anchorPos(),
                current.facing(), current.instanceKind(), current.enabled(), current.destroyed(), current.powerState(), tier);
        projectionIndex.remove(current.originDimensionRole(), chamberUuid, bounds(current));
        records.put(chamberUuid, updated);
        projectionIndex.add(current.originDimensionRole(), chamberUuid, next);
        changed.run();
        return true;
    }

    void putLoaded(ChamberRecord record) {
        records.put(record.chamberUuid(), record);
        projectionIndex.add(record.originDimensionRole(), record.chamberUuid(), bounds(record));
    }

    /** 真正移除的持久提交點（含原生 setter 的收尾）：同艙另一端的回程未終局時拒絕；移除後同步通知回程停用防線（M7 spec §9.1、[R3]）。 */
    boolean removeOrigin(UUID chamberUuid) {
        ChamberRecord record = records.get(chamberUuid);
        if (record == null || record.instanceKind() != ChamberInstanceKind.ORIGIN || record.destroyed()) return false;
        var roots = ChamberCollapsePort.roots();
        if (!roots.permitsRemoval(this, chamberUuid)) return false;
        records.remove(chamberUuid);
        projectionIndex.remove(record.originDimensionRole(), chamberUuid, bounds(record));
        changed.run();
        roots.onRootEvent(this, record, ChamberCollapsePort.RootEvent.DESTROYED);
        return true;
    }

    /**
     * 和 {@code box} 相交的已登記艙（同一 role、各自依自己等級的外框範圍；{@code self} 不算，可以是 null）。M10 spec 5.3：雙方都用自己的外框範圍，所以 7×7×7 不能
     * 蓋進高階艙的夾層，兩座高階艙的夾層也不能共用（[D-4]）。
     */
    private Optional<UUID> overlapping(DimensionRole role, BlockBox box, UUID self) {
        for (UUID candidateUuid : projectionIndex.candidates(role, box)) {
            if (candidateUuid.equals(self)) continue;
            ChamberRecord candidate = records.get(candidateUuid);
            if (candidate != null && intersects(box, bounds(candidate))) return Optional.of(candidateUuid);
        }
        return Optional.empty();
    }

    /** 這筆紀錄的外框範圍（M10：依等級；tier 7 等於 {@link ChamberGeometry#bounds}）。空間索引、重疊與 {@link #findAt} 的候選都用它。 */
    private static BlockBox bounds(ChamberRecord record) {
        return ChamberTierGeometry.bounds(frame(record), record.tier());
    }

    private static ChamberFrame frame(ChamberRecord record) {
        return new ChamberFrame(record.anchorPos(), record.facing());
    }

    private static boolean intersects(BlockBox first, BlockBox second) {
        return first.getMinX() <= second.getMaxX() && first.getMaxX() >= second.getMinX()
                && first.getMinY() <= second.getMaxY() && first.getMaxY() >= second.getMinY()
                && first.getMinZ() <= second.getMaxZ() && first.getMaxZ() >= second.getMinZ();
    }

    private static boolean contains(BlockBox bounds, BlockPos pos) {
        return pos.getX() >= bounds.getMinX() && pos.getX() <= bounds.getMaxX()
                && pos.getY() >= bounds.getMinY() && pos.getY() <= bounds.getMaxY()
                && pos.getZ() >= bounds.getMinZ() && pos.getZ() <= bounds.getMaxZ();
    }
}
