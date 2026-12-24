package dev.quantumchamber.chosen;

import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.chosen.ChosenDoor.Reason;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.world.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** 1.7.0 S1：指定門的條件，與玩家指定的宇宙保留到什麼時候。 */
class ChosenDoorTest {
    private static final UniverseId TARGET = UniverseId.of(new UUID(17, 1)), OTHER = UniverseId.of(new UUID(17, 2));
    private static final SourceFamilyRef HOME = new SourceFamilyRef.Vanilla(World.OVERWORLD, DimensionRole.OVERWORLD);
    private static final UUID PLAYER = new UUID(17, 3), MATE = new UUID(17, 4);

    @AfterEach void forget() { ChosenUniverses.forgetAll(); }

    /** 沒有投影艙的地方不能指定：否則能在主世界算好座標，故意蓋掉別人在某個宇宙的基地。 */
    @Test void onlyReachableWhenAvailableAndAlreadyProjected() {
        assertEquals(Optional.empty(), ChosenDoor.refusal(HOME, TARGET, () -> true, () -> true));
        assertEquals(Optional.of(Reason.NO_PROJECTION), ChosenDoor.refusal(HOME, TARGET, () -> true, () -> false));
        assertEquals(Optional.of(Reason.UNAVAILABLE), ChosenDoor.refusal(HOME, TARGET, () -> false, () -> { throw new AssertionError("已停用就不必查投影"); }));
        assertEquals(Optional.empty(), ChosenDoor.refusal(new SourceFamilyRef.Catalog(OTHER, DimensionRole.OVERWORLD), TARGET, () -> true, () -> true), "從別的宇宙出發也可以");
    }

    @Test void refusesTheUniverseYouAreInAndOtherDimensions() {
        assertEquals(Optional.of(Reason.ALREADY_THERE), ChosenDoor.refusal(new SourceFamilyRef.Catalog(TARGET, DimensionRole.OVERWORLD), TARGET, () -> true, () -> true));
        assertEquals(Optional.of(Reason.DIMENSION), ChosenDoor.refusal(new SourceFamilyRef.Vanilla(World.NETHER, DimensionRole.NETHER), TARGET, () -> true, () -> true));
    }

    /** 題目 4：以關門的人為準。沒有關門紀錄時，一個人出發算他自己的；多人就沒有，不替大家猜。 */
    @Test void theDoorCloserDecides() {
        assertEquals(Optional.of(MATE), ChosenUniverses.chooser(MATE, List.of(PLAYER, MATE)));
        assertEquals(Optional.empty(), ChosenUniverses.chooser(MATE, List.of(PLAYER)), "關門的人不在這一趟裡");
        assertEquals(Optional.of(PLAYER), ChosenUniverses.chooser(null, List.of(PLAYER)));
        assertEquals(Optional.empty(), ChosenUniverses.chooser(null, List.of(PLAYER, MATE)));
    }

    @Test void onlyADoorHasADestination() {
        assertEquals(Optional.empty(), ChosenDoor.NONE.destination());
        assertEquals(Optional.of(TARGET), new ChosenDoor.Door(PLAYER, TARGET).destination());
        assertEquals(Optional.empty(), new ChosenDoor.Refused(PLAYER, TARGET, Reason.NO_PROJECTION).destination());
    }

    /** 題目 5：到達那個宇宙、改掉或取消之後才沒有；到別的宇宙與隊友的動作都不影響。 */
    @Test void keptUntilArrivalChangeOrCancel() {
        ChosenUniverses.choose(PLAYER, TARGET);
        ChosenUniverses.choose(MATE, TARGET);
        ChosenUniverses.arrived(PLAYER, OTHER);
        assertEquals(Optional.of(TARGET), ChosenUniverses.of(PLAYER));
        ChosenUniverses.arrived(PLAYER, TARGET);
        assertEquals(Optional.empty(), ChosenUniverses.of(PLAYER));
        assertEquals(Optional.of(TARGET), ChosenUniverses.of(MATE));
        ChosenUniverses.choose(MATE, OTHER);
        assertEquals(Optional.of(OTHER), ChosenUniverses.of(MATE));
        assertTrue(ChosenUniverses.cancel(MATE));
        assertFalse(ChosenUniverses.cancel(MATE));
        assertEquals(Optional.empty(), ChosenUniverses.of(MATE));
    }
}
