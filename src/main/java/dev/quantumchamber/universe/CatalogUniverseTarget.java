package dev.quantumchamber.universe;

/** T6-1 RED stub：只有型別形狀（GREEN 才由 moveToUniverse 使用）。 */
public record CatalogUniverseTarget(UniverseId universeId, UniverseWorldDescriptor descriptor) {
    /** T6-1 RED stub。 */
    static Resolution resolve(UniverseWorldDescriptor descriptor) {
        throw new UnsupportedOperationException("T6-1 RED stub");
    }

    record Resolution(CatalogUniverseTarget target, String detail) { }
}
