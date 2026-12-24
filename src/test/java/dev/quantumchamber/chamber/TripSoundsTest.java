package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

/** 1.6.0 C4：什麼時候響、什麼時候不響。 */
class TripSoundsTest {
    private static final StartRejectionNotices.Key KEY = new StartRejectionNotices.Key(
            RegistryKey.of(RegistryKeys.WORLD, Identifier.of("minecraft", "overworld")), BlockPos.ORIGIN);

    @Test void theDepartureCueSoundsOnlyWhenTheConditionTurnsTrue() {
        var cue = new DepartureCue();
        assertFalse(cue.update(KEY, ChamberState.IDLE, () -> false));
        assertTrue(cue.update(KEY, ChamberState.IDLE, () -> true));
        assertFalse(cue.update(KEY, ChamberState.IDLE, () -> true), "一直成立只響一次");
        assertFalse(cue.update(KEY, ChamberState.IDLE, () -> false));
        assertTrue(cue.update(KEY, ChamberState.IDLE, () -> true), "不成立過再成立");
    }

    @Test void aTripThatJustEndedStaysSilent() {
        for (var during : Set.of(ChamberState.READY, ChamberState.ARMED, ChamberState.PASSAGE)) {
            var cue = new DepartureCue();
            assertFalse(cue.update(KEY, during, () -> { throw new AssertionError("旅程中不用看條件"); }));
            assertFalse(cue.update(KEY, ChamberState.IDLE, () -> true), during + " 之後人還在艙內、門開著");
            assertFalse(cue.update(KEY, ChamberState.INVALID, () -> true), "斷電");
            assertTrue(cue.update(KEY, ChamberState.IDLE, () -> true), "重新供電");
        }
    }

    @Test void repeatedRefusalTextsDoNotRepeatTheSound() {
        var full = new StartRejectionNotices.Entry(StartRejection.CORRIDOR_FULL, 0, 0, Set.of());
        assertTrue(StartRejectionNotices.soundsFirstTime(null, StartRejection.CORRIDOR_FULL));
        assertFalse(StartRejectionNotices.soundsFirstTime(full, StartRejection.CORRIDOR_FULL));
        assertTrue(StartRejectionNotices.soundsFirstTime(full, StartRejection.ROOT_UNPOWERED));
        assertFalse(StartRejectionNotices.soundsFirstTime(null, StartRejection.ROOT_CHECKING), "正在檢查還不是被拒");
    }

    @Test void waitingAndResultTextsHaveNoRefusalSound() {
        assertTrue(M7HomeFeedback.refused(M7HomeFeedback.Reason.ROOT_UNPOWERED));
        for (var reason : Set.of(M7HomeFeedback.Reason.CHECKING_ROOT, M7HomeFeedback.Reason.CORRIDOR_BUILDING, M7HomeFeedback.Reason.PASSAGE_CLOSED))
            assertFalse(M7HomeFeedback.refused(reason), reason.name());
    }
}
