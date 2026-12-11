package dev.quantumchamber.corridor;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.ShellTargets;
import dev.quantumchamber.corridor.CorridorPageManager.MappingView;
import dev.quantumchamber.corridor.HomeDoorLayout.Mode;
import dev.quantumchamber.persistence.SessionSemantics;
import dev.quantumchamber.registry.ModBlocks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 T6A（spec 文末修訂 R-7；V34 的 JUnit 部分）：走廊幾何改合金。只列合法組合：LEGACY 模式 × 兩種語意、{@code HOME_ONLY}、{@code HOME_WITH_CANDIDATES} × LATERAL
 * （HOME 模式配 LEGACY 語意會丟例外，{@code M7HomeDoorLayoutTest#home_mode_requires_lateral_semantics}）。每種組合四個朝向、有入口與沒有入口的分量、front／rear 四種組合：
 * <ul>
 * <li>走廊頁每一格外殼是 {@code ADAPTIVE_ALLOY} 的預設狀態（{@code deco=0}、{@code facing=north}）；{@code HOME_ONLY} 改為牆的側門格同樣是一般合金。</li>
 * <li>入口艙的每個外殼格等於 {@link ShellTargets#target}（入口 frame 的朝向）；連接開啟時（LEGACY：後壁、LATERAL：左右壁的 y、z 1～5）那些格是空氣。</li>
 * <li>任何輸出都沒有基岩。</li>
 * </ul>
 * 走廊頁的分類（外殼、側門、HOME 門）以字面座標算，不從 {@link HomeDoorLayout} 推導。
 */
class M9CorridorShellTest {
    private static final List<Direction> FACINGS = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    private static final SessionSemantics LATERAL = SessionSemantics.LATERAL_BUFF_MAINTAINED;
    private static final SessionSemantics LEGACY = SessionSemantics.LEGACY_FORWARD_CONSUMED;
    /** 有入口（初始頁、走到第二頁）與沒有入口的分量。 */
    private static final List<Set<Long>> PAGES = List.of(Set.of(0L), Set.of(0L, 1L), Set.of(10L));

    private record Combo(Mode mode, SessionSemantics semantics) {}

    private static final List<Combo> COMBOS = List.of(new Combo(Mode.LEGACY, LEGACY), new Combo(Mode.LEGACY, LATERAL),
            new Combo(Mode.HOME_ONLY, LATERAL), new Combo(Mode.HOME_WITH_CANDIDATES, LATERAL));

    @BeforeAll
    static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        ModBlocks.register();
    }

    @Test
    void corridorPagesAreAlloyAndEntranceIsDecorated() {
        BlockState plain = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        List<Executable> checks = new ArrayList<>();
        for (var combo : COMBOS) for (var facing : FACINGS) for (var pages : PAGES) for (int flags = 0; flags < 4; flags++) {
            boolean front = (flags & 1) != 0, rear = (flags & 2) != 0;
            String label = combo + " " + facing + " " + pages + " front=" + front + " rear=" + rear;
            MappingView view = M7ExploreDoorLayoutTest.view(CorridorLayout.plan(pages, 576).getFirst(), facing, 0);
            Map<BlockPos, BlockState> cells = build(view, front, rear, combo);
            int bedrock = 0, pageShells = 0, walledDoors = 0, pageWrongCount = 0;
            for (var state : cells.values()) if (state.isOf(Blocks.BEDROCK)) bedrock++;
            int noBedrock = bedrock;
            checks.add(() -> assertEquals(0, noBedrock, label + "：任何輸出都沒有基岩"));
            boolean entrance = CorridorGeometry.hasEntrance(view);
            long start = view.aliasStartBlock(), end = view.aliasEndBlock();
            var frame = CorridorGeometry.frame(view);
            List<String> pageWrong = new ArrayList<>();
            for (long z = start; z < end; z++) for (int y = 0; y <= 6; y++) for (int x = 0; x <= 6; x++) {
                if (entrance && z >= 0 && z <= 6) continue;
                var pos = CorridorGeometry.block(frame, x, y, Math.toIntExact(z - view.logicalAnchorBlock()));
                var actual = cells.get(pos);
                boolean side = x == 0 || x == 6;
                boolean shell = side || y == 0 || y == 6 || z == start || z == end - 1;
                boolean doorCell = side && y >= 1 && y <= 5 && Math.floorMod(z, 8) >= 1 && Math.floorMod(z, 8) <= 5;
                boolean homeCell = x == 6 && y >= 1 && y <= 5 && z >= 9 && z <= 13;
                if (doorCell && (combo.mode().candidateDoors() || combo.mode().homeDoor() && homeCell)) continue;
                if (!shell) continue;
                if (doorCell) walledDoors++;
                pageShells++;
                if (!plain.equals(actual)) {
                    if (pageWrong.size() < 5) pageWrong.add("x=" + x + " y=" + y + " z=" + z + "=" + actual);
                    pageWrongCount++;
                }
            }
            int shells = pageShells, walls = walledDoors, wrongCount = pageWrongCount;
            checks.add(() -> assertTrue(shells > 0, label + "：有走廊頁的外殼格"));
            checks.add(() -> assertEquals(List.of(), pageWrong, label + "：走廊頁的外殼是一般合金（共 " + wrongCount + " 格不符）"));
            if (combo.mode() == Mode.HOME_ONLY) checks.add(() -> assertTrue(walls > 0, label + "：HOME_ONLY 改為牆的側門格是一般合金"));
            if (!entrance) continue;
            var entranceFrame = CorridorGeometry.entrance(view, combo.semantics());
            List<String> entranceWrong = new ArrayList<>();
            for (int z = 0; z <= 6; z++) for (int y = 0; y <= 6; y++) for (int x = 0; x <= 6; x++) {
                if (!ShellTargets.isShell(x, y, z)) continue;
                boolean opened = rear && (combo.semantics() == LEGACY ? z == 6 && x >= 1 && x <= 5 && y >= 1 && y <= 5
                        : (x == 0 || x == 6) && y >= 1 && y <= 5 && z >= 1 && z <= 5);
                BlockState want = opened ? Blocks.AIR.getDefaultState() : ShellTargets.target(entranceFrame.outwardFacing(), x, y, z);
                var actual = cells.get(ChamberSpaceCoordinates.block(entranceFrame, x, y, z));
                if (!want.equals(actual)) entranceWrong.add("x=" + x + " y=" + y + " z=" + z + " 期待 " + want + " 實得 " + actual);
            }
            // 失敗清單只留前 5 筆（總數另列在訊息裡）；lambda 不抓整份清單，避免 192 種組合的失敗字串一起留在記憶體。
            var entranceFirst = List.copyOf(entranceWrong.subList(0, Math.min(5, entranceWrong.size())));
            int entranceCount = entranceWrong.size();
            checks.add(() -> assertEquals(List.of(), entranceFirst, label + "：入口艙的外殼照表（共 " + entranceCount + " 格不符）"));
        }
        assertAll(checks);
    }

    private static Map<BlockPos, BlockState> build(MappingView view, boolean front, boolean rear, Combo combo) {
        var builder = new CorridorGeometry.Builder(view, front, rear, combo.semantics(), combo.mode());
        var cells = new HashMap<BlockPos, BlockState>();
        for (CorridorGeometry.Cell cell; (cell = builder.next()) != null; ) assertNull(cells.put(cell.position(), cell.state()), "同一格輸出兩次");
        return cells;
    }
}
