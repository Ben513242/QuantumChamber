package dev.quantumchamber.universe;

import java.util.Objects;
import java.util.UUID;

/**
 * catalog 宇宙的 transfer target（spec §8 :214；plan :342；T6 設計稿 6.1）：舊 {@link UniverseTransferService#moveToUniverse} 內部以它包裝 schema 1 Overworld
 * descriptor 的核對，介面與 non-null receipt 都不變。與 {@link CanonicalHomeTarget} 明確區分：canonical 原艙不經 catalog，也不造 descriptor 或 UniverseId。
 */
public record CatalogUniverseTarget(UniverseId universeId, UniverseWorldDescriptor descriptor) {
    public CatalogUniverseTarget {
        Objects.requireNonNull(universeId, "universeId");
        Objects.requireNonNull(descriptor, "descriptor");
        if (descriptor.role() != DimensionRole.OVERWORLD || !UniverseKeys.world(universeId, DimensionRole.OVERWORLD).equals(descriptor.worldKey())) {
            throw new IllegalArgumentException("catalog target 必須是該 UniverseId 的 schema 1 Overworld descriptor");
        }
    }

    /**
     * schema 1 Overworld descriptor 的核對：T6-1 之前 {@code moveToUniverse} 本體的程式（{@code UniverseTransferService.java:89–101} @ 43a511f），逐行搬來、
     * 順序與拒絕文字不變。成立時回 target，不成立時回 {@code REJECT_DESCRIPTOR} 的 detail。
     */
    static Resolution resolve(UniverseWorldDescriptor descriptor) {
        try {
            String[] path = descriptor.worldKey().getValue().getPath().split("/");
            if (path.length != 3 || descriptor.role() != DimensionRole.OVERWORLD) {
                return Resolution.rejected("不是 schema 1 Overworld descriptor");
            }
            var universeId = UniverseId.of(UUID.fromString(path[1]));
            if (!UniverseKeys.world(universeId, DimensionRole.OVERWORLD).equals(descriptor.worldKey())) {
                return Resolution.rejected("Universe UUID 與 key 不一致");
            }
            return new Resolution(new CatalogUniverseTarget(universeId, descriptor), "");
        } catch (IllegalArgumentException failure) {
            return Resolution.rejected(failure.toString());
        }
    }

    /** {@link #resolve} 的結果：{@code target} 為 null 時是拒絕，{@code detail} 是拒絕文字。 */
    record Resolution(CatalogUniverseTarget target, String detail) {
        Resolution {
            Objects.requireNonNull(detail, "detail");
        }

        static Resolution rejected(String detail) { return new Resolution(null, detail); }
    }
}
