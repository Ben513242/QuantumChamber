package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;
import java.util.UUID;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

/** 1.6.0 C4：什麼時候響、什麼時候不響。 */
class TripSoundsTest {
    private static final StartRejectionNotices.Key KEY = new StartRejectionNotices.Key(
            RegistryKey.of(RegistryKeys.WORLD, Identifier.of("minecraft", "overworld")), BlockPos.ORIGIN);

    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);

    /** 待機時刷新一次；{@code people} 是門以外的條件都齊時艙內的人。 */
    private static Set<UUID> idle(DepartureCue cue, boolean doorOpen, UUID... people) {
        return cue.update(KEY, ChamberState.IDLE, () -> new DepartureCue.Inside(Set.of(people), doorOpen));
    }

    @Test void theDepartureCueSoundsOnlyWhenTheConditionTurnsTrue() {
        var cue = new DepartureCue();
        assertEquals(Set.of(), idle(cue, true));
        assertEquals(Set.of(A), idle(cue, true, A));
        assertEquals(Set.of(), idle(cue, true, A), "一直成立只響一次");
        assertEquals(Set.of(B), idle(cue, true, A, B), "帶著藥效後來才進艙的人也聽得到，先到的人不重複");
        assertEquals(Set.of(), idle(cue, true));
        assertEquals(Set.of(A, B), idle(cue, true, A, B), "不成立過再成立");
    }

    @Test void aTripThatJustEndedStaysSilent() {
        for (var during : Set.of(ChamberState.READY, ChamberState.ARMED, ChamberState.PASSAGE)) for (boolean closedFirst : new boolean[] {false, true}) {
            var cue = new DepartureCue();
            assertEquals(Set.of(), cue.update(KEY, during, () -> { throw new AssertionError("旅程中不用看條件"); }));
            if (closedFirst) for (int i = 0; i < 3; i++) assertEquals(Set.of(), idle(cue, false, A), "關門取消，人還在艙內");
            assertEquals(Set.of(), idle(cue, true, A), during + " 之後開門要出來");
            assertEquals(Set.of(), cue.update(KEY, ChamberState.INVALID, () -> { throw new AssertionError("斷電時不用看條件"); }));
            assertEquals(Set.of(A), idle(cue, true, A), "重新供電");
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
