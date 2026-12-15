package dev.quantumchamber.chamber;

import dev.quantumchamber.universe.DimensionRole;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * 原艙登記的一筆紀錄。M10（spec 5.1、7.1）加第 10 個欄位 {@code tier}：艙的等級（{@link ChamberTier#STANDARD}＝7、{@link ChamberTier#ADVANCED}＝11）。
 * 9 參數與 8 參數建構子保留（M7 T4 testmod 用 9 參數），等級一律是 7。逐欄位重建紀錄時要明確帶 {@code tier()}，否則等級會被悄悄重設成 7（spec [D-7]）。
 */
public record ChamberRecord(
        UUID chamberUuid,
        Identifier originWorldKey,
        DimensionRole originDimensionRole,
        BlockPos anchorPos,
        Direction facing,
        ChamberInstanceKind instanceKind,
        boolean enabled,
        boolean destroyed,
        ChamberPowerState powerState,
        ChamberTier tier) {
    /** 9 參數（M10 之前的完整欄位）：等級是 7。 */
    public ChamberRecord(UUID chamberUuid, Identifier originWorldKey, DimensionRole originDimensionRole,
            BlockPos anchorPos, Direction facing, ChamberInstanceKind instanceKind, boolean enabled, boolean destroyed,
            ChamberPowerState powerState) {
        this(chamberUuid, originWorldKey, originDimensionRole, anchorPos, facing, instanceKind,
                enabled, destroyed, powerState, ChamberTier.STANDARD);
    }

    /** 8 參數：電位 UNKNOWN、等級是 7。 */
    public ChamberRecord(UUID chamberUuid, Identifier originWorldKey, DimensionRole originDimensionRole,
            BlockPos anchorPos, Direction facing, ChamberInstanceKind instanceKind, boolean enabled, boolean destroyed) {
        this(chamberUuid, originWorldKey, originDimensionRole, anchorPos, facing, instanceKind,
                enabled, destroyed, ChamberPowerState.UNKNOWN, ChamberTier.STANDARD);
    }

    public ChamberRecord {
        Objects.requireNonNull(chamberUuid, "chamberUuid");
        Objects.requireNonNull(originWorldKey, "originWorldKey");
        Objects.requireNonNull(originDimensionRole, "originDimensionRole");
        Objects.requireNonNull(anchorPos, "anchorPos");
        Objects.requireNonNull(facing, "facing");
        Objects.requireNonNull(instanceKind, "instanceKind");
        Objects.requireNonNull(powerState, "powerState");
        Objects.requireNonNull(tier, "tier");
    }
}
