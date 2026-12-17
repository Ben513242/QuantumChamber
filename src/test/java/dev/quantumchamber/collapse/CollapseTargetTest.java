package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseServiceTest.A;
import static dev.quantumchamber.collapse.CollapseServiceTest.B;
import static dev.quantumchamber.collapse.CollapseServiceTest.CHAMBER;
import static dev.quantumchamber.collapse.CollapseServiceTest.EXISTING;
import static dev.quantumchamber.collapse.CollapseServiceTest.EXISTING_ID;
import static dev.quantumchamber.collapse.CollapseServiceTest.NEW;
import static dev.quantumchamber.collapse.CollapseServiceTest.SESSION;
import static dev.quantumchamber.collapse.CollapseServiceTest.SOURCE;
import static dev.quantumchamber.collapse.CollapseServiceTest.cleared;
import static dev.quantumchamber.collapse.CollapseServiceTest.collapsing;
import static dev.quantumchamber.collapse.CollapseServiceTest.measured;
import static dev.quantumchamber.collapse.CollapseServiceTest.returned;
import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseKeys;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M8 T1（spec D-4）：{@link CollapseTarget} 是目的端共用元件（{@link DestinationResolver}、{@link DestinationPreparer}、{@link UniverseCrossing}）唯一看得到的列資料。
 * 這裡守住 legacy 候選列的 adapter（{@link CollapseTarget#of}）：帶出的欄位就是搬移之前各元件直接從 {@link SessionRecoveryRecord} 讀的那幾個；還沒有目的端的列一律拒絕。
 */
class CollapseTargetTest {
    /** NEW 與 EXISTING、COLLAPSING（RESOLVE、PREPARE）與 PASSAGE_READY（跨越）都帶出同一份目標；來源 role 照凍結的 SourceFamilyRef。 */
    @Test void legacyAdapterCarriesSelectedCandidateFrameAndDestination() {
        var frame = new ChamberFrame(new BlockPos(7, 70, 9), Direction.NORTH);
        var cases = new ArrayList<Executable>();
        for (int choice : new int[] {NEW, EXISTING}) for (var role : List.of(DimensionRole.OVERWORLD, DimensionRole.NETHER)) {
            var label = (choice == NEW ? "NEW" : "EXISTING") + " 來源 " + role;
            var measured = measured(role, choice);
            var destination = (CollapseDestination.Universe) CollapseService.destination(measured);
            var settled = settled(measured);
            var expected = new CollapseTarget(SESSION, CHAMBER, frame, destination, measured.selectedCandidate().orElseThrow(), A, role, originWorld(role));
            var ready = settled.withCollapse(SessionState.PASSAGE_READY, settled.collapse().withPassage(50));
            cases.add(() -> assertEquals(expected, CollapseTarget.of(settled), label + "：COLLAPSING"));
            cases.add(() -> assertEquals(expected, CollapseTarget.of(ready), label + "：PASSAGE_READY"));
        }
        cases.add(() -> assertEquals(EXISTING_ID, CollapseTarget.of(settled(measured(DimensionRole.OVERWORLD, EXISTING))).destination().id(), "EXISTING 的 UniverseId"));
        assertAll(cases);
    }

    /** 還沒有目的端的列：沒有 Destination（MEASURED）、Destination 是 SOURCE、有人還沒返還、lease 還沒清空。 */
    @Test void legacyAdapterRejectsUnsettledRows() {
        var measured = measured(DimensionRole.OVERWORLD, NEW);
        var committed = collapsing(measured, CollapseService.destination(measured));
        var source = settled(measured(DimensionRole.OVERWORLD, SOURCE));
        var partial = returned(committed, A);
        var leased = returned(committed, A, B);
        var settled = cleared(leased);
        assertAll(
                () -> assertThrows(NullPointerException.class, () -> CollapseTarget.of(null), "null"),
                () -> rejected("只有 Destination=UNIVERSE", measured, "MEASURED 沒有 Destination"),
                () -> rejected("只有 Destination=UNIVERSE", source, "SOURCE 沒有目的端"),
                () -> rejected("全員返還、lease 清空之後", committed, "沒有人返還"),
                () -> rejected("全員返還、lease 清空之後", partial, "只有部分返還"),
                () -> rejected("全員返還、lease 清空之後", leased, "全員返還、lease 未清"),
                () -> assertDoesNotThrow(() -> CollapseTarget.of(settled), "全員返還、lease 清空"));
    }

    /**
     * 電路複製 spec 3.2（讀碼勘誤第 6 點，V06 的 JUnit 部分）：複製的來源世界是出發艙的世界。舊候選列（從原艙出發）是原艙的世界，依原艙的 role 各不相同；M8 一般門列（從投影艙
     * 出發）是當站的世界，不是原艙的主世界。防的風險：連續穿越時從原艙 A 複製，新投影 C 帶的是 A 的電路而不是出發的 B 改過的電路（[P1]）。
     */
    @Test void sourceWorldIsTheDepartingChambersWorld() {
        var cases = new ArrayList<Executable>();
        for (var role : DimensionRole.values()) {
            var target = CollapseTarget.of(settled(measured(role, NEW)));
            cases.add(() -> assertEquals(originWorld(role), target.sourceWorld(), "舊候選列：原艙 " + role));
        }
        var explore = CollapseTarget.ofExplore(M7ExplorePassageDecisionTest.travelling(SessionState.COLLAPSING));
        var station = UniverseKeys.world(M7ExplorePassageDecisionTest.STATION, DimensionRole.OVERWORLD);
        cases.add(() -> assertEquals(station, explore.sourceWorld(), "一般門列：當站的世界"));
        cases.add(() -> assertNotEquals(World.OVERWORLD, explore.sourceWorld(), "一般門列：不是原艙的世界"));
        assertAll(cases);
    }

    /** 舊候選列 fixture（{@code CollapseServiceTest.measured}）的原艙世界：依 role 是原版的主世界、地獄或終界。 */
    private static RegistryKey<World> originWorld(DimensionRole role) {
        return switch (role) { case OVERWORLD -> World.OVERWORLD; case NETHER -> World.NETHER; case END -> World.END; };
    }

    /** 列由呼叫端先建好，並核對是 {@link CollapseTarget#of} 的哪一條規則拒絕：列本身建不出來時不會誤算成拒絕。 */
    private static void rejected(String rule, SessionRecoveryRecord row, String label) {
        var failure = assertThrows(IllegalArgumentException.class, () -> CollapseTarget.of(row), label);
        assertTrue(failure.getMessage().contains(rule), () -> label + "：" + failure.getMessage());
    }

    private static SessionRecoveryRecord settled(SessionRecoveryRecord measured) {
        return cleared(returned(collapsing(measured, CollapseService.destination(measured)), A, B));
    }
}
