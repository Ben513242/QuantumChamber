package dev.quantumchamber.chosen;

import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** 一趟旅程有沒有指定門（1.7.0 S1）：出發時決定一次，之後不變，只在記憶體。 */
public sealed interface ChosenDoor {
    ChosenDoor NONE = new None();

    /** 關門的人沒有指定宇宙。 */
    record None() implements ChosenDoor {}

    /** 走廊左邊第一扇門通往 {@code universe}。 */
    record Door(UUID chooser, UniverseId universe) implements ChosenDoor {
        public Door { Objects.requireNonNull(chooser, "chooser"); Objects.requireNonNull(universe, "universe"); }
    }

    /** 有指定，但這一趟不能出現指定門。旅程照常。 */
    record Refused(UUID chooser, UniverseId universe, Reason reason) implements ChosenDoor {
        public Refused { Objects.requireNonNull(chooser, "chooser"); Objects.requireNonNull(universe, "universe"); Objects.requireNonNull(reason, "reason"); }
    }

    enum Reason {
        /** 從地獄或終界的艙出發，一般門本來就不能選。 */
        DIMENSION,
        /** 出發的艙就在那個宇宙。 */
        ALREADY_THERE,
        /** 那個宇宙已停用，或資料讀不到。 */
        UNAVAILABLE,
        /** 這座艙的位置在那個宇宙還沒有投影艙：第一次出現會蓋掉那裡的方塊，所以只能抽到，不能指定。 */
        NO_PROJECTION
    }

    default Optional<UniverseId> destination() {
        return this instanceof Door door ? Optional.of(door.universe()) : Optional.empty();
    }

    /** 不能出現指定門的原因；可以時為空。後面兩項要查資料，前面已經不成立時不查。 */
    static Optional<Reason> refusal(SourceFamilyRef source, UniverseId target, BooleanSupplier available, BooleanSupplier projected) {
        if (source.role() != DimensionRole.OVERWORLD) return Optional.of(Reason.DIMENSION);
        if (source instanceof SourceFamilyRef.Catalog here && here.universeId().equals(target)) return Optional.of(Reason.ALREADY_THERE);
        if (!available.getAsBoolean()) return Optional.of(Reason.UNAVAILABLE);
        return projected.getAsBoolean() ? Optional.empty() : Optional.of(Reason.NO_PROJECTION);
    }
}
