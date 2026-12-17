package dev.quantumchamber.collapse;

import static dev.quantumchamber.chamber.AdvancedChamberLayout.body;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.cells;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.cube;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.interlayer;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.passage;
import static dev.quantumchamber.chamber.AdvancedChamberLayout.world;
import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.chamber.ChamberTierGeometry;
import dev.quantumchamber.collapse.ProjectionCircuit.Cell;
import dev.quantumchamber.collapse.ProjectionCircuit.Plan;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ButtonBlock;
import net.minecraft.block.LeverBlock;
import net.minecraft.block.WallMountedBlock;
import net.minecraft.block.WallRedstoneTorchBlock;
import net.minecraft.block.enums.BlockFace;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * 投影艙電路複製的計畫（電路複製 spec 3.3～3.5，純函式）。預期值以 {@code AdvancedChamberLayout} 的手寫規則與獨立的 local→世界換算產生。
 * <ul>
 * <li>複製區：兩種 tier 的格數與內容、四個朝向、不含投影本身、跨等級（來源在外裝甲位置）。防的風險：範圍錯、寫進投影自己的格。</li>
 * <li>元件與支撐：8 種元件的判定、按鈕沒按下、各元件在各朝向的支撐位置。防的風險：複製到不該複製的方塊、支撐位置錯而元件掉落。</li>
 * <li>計畫：石頭支撐、紅石塊當支撐、投影本身與門格、複製區外、被擋的格與通知範圍。防的風險：元件放在沒有支撐的地方、吞掉目的地的方塊。</li>
 * </ul>
 */
class ProjectionCircuitTest {
    private static final ChamberTier STANDARD = ChamberTier.STANDARD;
    private static final ChamberTier ADVANCED = ChamberTier.ADVANCED;
    private static final ChamberFrame NORTH = new ChamberFrame(new BlockPos(7, 70, 9), Direction.NORTH);
    private static final List<ChamberFrame> FRAMES = List.of(
            NORTH,
            new ChamberFrame(new BlockPos(40, 70, 9), Direction.EAST),
            new ChamberFrame(new BlockPos(-30, 70, -30), Direction.SOUTH),
            new ChamberFrame(new BlockPos(70, 70, -9), Direction.WEST));
    /** Bootstrap 之後才能取得方塊狀態，所以在 {@link #bootstrap} 設定。 */
    private static BlockState air;
    private static final Predicate<BlockPos> NOTHING_BLOCKED = pos -> false;
    private static final Predicate<BlockPos> ALL_LOADED = pos -> true;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        air = Blocks.AIR.getDefaultState();
    }

    // ---- V01：複製區（spec 3.3） ----

    @Test void regionIsTheCopyZoneForBothTiersInAllFacings() {
        var cases = new ArrayList<Executable>();
        for (var frame : FRAMES) {
            var facing = frame.outwardFacing();
            var standard = ProjectionCircuit.region(frame, STANDARD);
            var advanced = ProjectionCircuit.region(frame, ADVANCED);
            var expectedStandard = cells(frame, (x, y, z) -> cube(x, y, z, -2, 8) && !body(x, y, z));
            var expectedAdvanced = cells(frame, (x, y, z) -> interlayer(x, y, z) || passage(x, y, z));
            var unionOfGeometry = new LinkedHashSet<>(ChamberTierGeometry.interlayerCells(frame));
            unionOfGeometry.addAll(ChamberTierGeometry.frontPassage(frame));
            cases.add(() -> assertEquals(988, standard.size(), facing + "：tier 7 的格數"));
            cases.add(() -> assertEquals(435, advanced.size(), facing + "：tier 11 的格數"));
            cases.add(() -> assertEquals(expectedStandard, standard, facing + "：tier 7 是 local −2..8 去掉本體"));
            cases.add(() -> assertEquals(expectedAdvanced, advanced, facing + "：tier 11 是夾層加門前通道"));
            cases.add(() -> assertEquals(unionOfGeometry, advanced, facing + "：tier 11 等於 interlayerCells ∪ frontPassage"));
            cases.add(() -> assertTrue(standard.stream().noneMatch(pos -> ChamberTierGeometry.owns(frame, STANDARD, pos)), facing + "：tier 7 的複製區沒有投影自己的格"));
            cases.add(() -> assertTrue(advanced.stream().noneMatch(pos -> ChamberTierGeometry.owns(frame, ADVANCED, pos)), facing + "：tier 11 的複製區沒有投影自己的格"));
            for (var tier : List.of(STANDARD, ADVANCED)) {
                var region = ProjectionCircuit.region(frame, tier);
                cases.add(() -> assertTrue(region.contains(world(frame, 3, 7, 0)), facing + " " + tier + "：Controller 正上方在複製區"));
                cases.add(() -> assertTrue(region.contains(world(frame, 3, 6, -1)), facing + " " + tier + "：Controller 正前方在複製區"));
                cases.add(() -> assertThrows(UnsupportedOperationException.class, () -> region.add(BlockPos.ORIGIN), facing + " " + tier + "：不可改"));
            }
        }
        assertAll(cases);
    }

    @Test void regionIterationOrderIsFixedAscendingForStandard() {
        for (var frame : FRAMES) {
            var region = new ArrayList<>(ProjectionCircuit.region(frame, STANDARD));
            var expected = new ArrayList<BlockPos>();
            for (int x = -2; x <= 8; x++)
                for (int y = -2; y <= 8; y++)
                    for (int z = -2; z <= 8; z++)
                        if (!body(x, y, z)) expected.add(world(frame, x, y, z));
            assertEquals(expected, region, frame.outwardFacing() + "：tier 7 依 local x、y、z 由小到大");
        }
    }

    @Test void crossTierLeverOnArmorPositionKeepsStoneOnlyWhenTheDestinationDoesNotOwnIt() {
        var cases = new ArrayList<Executable>();
        for (var frame : FRAMES) {
            var facing = frame.outwardFacing();
            var armorPos = world(frame, -2, 3, 3);
            var leverPos = world(frame, -1, 3, 3);
            var lever = wallLever(localPlusX(frame), true);
            var source = Map.of(armorPos, Blocks.DIAMOND_BLOCK.getDefaultState(), leverPos, lever);
            var standard = planOf(frame, STANDARD, source);
            var advanced = planOf(frame, ADVANCED, source);
            cases.add(() -> assertEquals(List.of(new Cell(armorPos, Blocks.STONE.getDefaultState())), standard.supports(), facing + "：tier 7 目的，外裝甲位置寫成石頭"));
            cases.add(() -> assertEquals(List.of(new Cell(leverPos, lever)), standard.components(), facing + "：tier 7 目的，拉桿照寫"));
            cases.add(() -> assertEquals(List.of(), advanced.supports(), facing + "：tier 11 目的，外裝甲位置是投影的格，不寫石頭"));
            cases.add(() -> assertEquals(List.of(new Cell(leverPos, lever)), advanced.components(), facing + "：tier 11 目的，拉桿照寫"));
        }
        assertAll(cases);
    }

    // ---- V02：元件判定 ----

    @Test void componentAcceptsExactlyTheEightKinds() {
        var cases = new ArrayList<Executable>();
        for (var block : List.of(Blocks.LEVER, Blocks.OAK_BUTTON, Blocks.REDSTONE_WIRE, Blocks.REPEATER, Blocks.COMPARATOR, Blocks.REDSTONE_TORCH,
                Blocks.REDSTONE_WALL_TORCH, Blocks.REDSTONE_BLOCK, Blocks.REDSTONE_LAMP)) {
            cases.add(() -> assertTrue(ProjectionCircuit.component(block.getDefaultState()).isPresent(), block + " 是元件"));
        }
        for (var block : List.of(Blocks.OBSERVER, Blocks.CHEST, Blocks.DROPPER, Blocks.DISPENSER, Blocks.HOPPER, Blocks.PISTON, Blocks.STICKY_PISTON, Blocks.DIRT,
                Blocks.GRASS_BLOCK, Blocks.STONE, Blocks.AIR, Blocks.STONE_PRESSURE_PLATE, Blocks.TARGET, Blocks.TRIPWIRE_HOOK, Blocks.DAYLIGHT_DETECTOR, Blocks.OAK_DOOR)) {
            cases.add(() -> assertTrue(ProjectionCircuit.component(block.getDefaultState()).isEmpty(), block + " 不是元件"));
        }
        assertAll(cases);
    }

    @Test void componentWritesButtonsUnpressedAndKeepsOtherStatesAsIs() {
        var cases = new ArrayList<Executable>();
        for (var block : List.of(Blocks.OAK_BUTTON, Blocks.STONE_BUTTON, Blocks.POLISHED_BLACKSTONE_BUTTON, Blocks.CRIMSON_BUTTON)) {
            var pressed = block.getDefaultState().with(ButtonBlock.POWERED, true).with(WallMountedBlock.FACE, BlockFace.CEILING);
            var written = ProjectionCircuit.component(pressed).orElseThrow();
            cases.add(() -> assertFalse(written.get(ButtonBlock.POWERED), block + " 寫成沒按下"));
            cases.add(() -> assertEquals(BlockFace.CEILING, written.get(WallMountedBlock.FACE), block + " 其他狀態保留"));
        }
        var poweredLever = Blocks.LEVER.getDefaultState().with(LeverBlock.POWERED, true);
        cases.add(() -> assertSame(poweredLever, ProjectionCircuit.component(poweredLever).orElseThrow(), "拉桿的 POWERED=true 保留"));
        var lamp = Blocks.REDSTONE_LAMP.getDefaultState().with(net.minecraft.block.RedstoneLampBlock.LIT, true);
        cases.add(() -> assertSame(lamp, ProjectionCircuit.component(lamp).orElseThrow(), "紅石燈照原樣"));
        assertAll(cases);
    }

    @Test void notifiesNeighborsIsTrueForExactlyTheFiveKinds() {
        var cases = new ArrayList<Executable>();
        for (var block : List.of(Blocks.REDSTONE_WIRE, Blocks.REDSTONE_TORCH, Blocks.REDSTONE_WALL_TORCH, Blocks.REPEATER, Blocks.COMPARATOR)) {
            cases.add(() -> assertTrue(ProjectionCircuit.notifiesNeighbors(block.getDefaultState()), block + " 會通知鄰格"));
        }
        for (var block : List.of(Blocks.LEVER, Blocks.OAK_BUTTON, Blocks.REDSTONE_BLOCK, Blocks.REDSTONE_LAMP)) {
            cases.add(() -> assertFalse(ProjectionCircuit.notifiesNeighbors(block.getDefaultState()), block + " 不通知"));
        }
        assertAll(cases);
    }

    // ---- V02：支撐位置 ----

    @Test void supportOfFollowsEachComponentKind() {
        var pos = new BlockPos(10, 70, 10);
        var cases = new ArrayList<Executable>();
        for (var block : List.of(Blocks.REDSTONE_WIRE, Blocks.REPEATER, Blocks.COMPARATOR, Blocks.REDSTONE_TORCH)) {
            cases.add(() -> assertEquals(Optional.of(pos.down()), ProjectionCircuit.supportOf(pos, block.getDefaultState()), block + "：正下方"));
        }
        cases.add(() -> assertEquals(Optional.empty(), ProjectionCircuit.supportOf(pos, Blocks.REDSTONE_BLOCK.getDefaultState()), "紅石塊沒有支撐"));
        cases.add(() -> assertEquals(Optional.empty(), ProjectionCircuit.supportOf(pos, Blocks.REDSTONE_LAMP.getDefaultState()), "紅石燈沒有支撐"));
        for (var facing : Direction.Type.HORIZONTAL) {
            var torch = Blocks.REDSTONE_WALL_TORCH.getDefaultState().with(WallRedstoneTorchBlock.FACING, facing);
            cases.add(() -> assertEquals(Optional.of(pos.offset(facing.getOpposite())), ProjectionCircuit.supportOf(pos, torch), "牆上火把朝 " + facing + "：背後"));
            for (var base : List.of(Blocks.LEVER, Blocks.OAK_BUTTON, Blocks.STONE_BUTTON)) {
                var floor = base.getDefaultState().with(WallMountedBlock.FACE, BlockFace.FLOOR).with(WallMountedBlock.FACING, facing);
                var ceiling = base.getDefaultState().with(WallMountedBlock.FACE, BlockFace.CEILING).with(WallMountedBlock.FACING, facing);
                var wall = base.getDefaultState().with(WallMountedBlock.FACE, BlockFace.WALL).with(WallMountedBlock.FACING, facing);
                cases.add(() -> assertEquals(Optional.of(pos.down()), ProjectionCircuit.supportOf(pos, floor), base + " 地板 " + facing + "：正下方"));
                cases.add(() -> assertEquals(Optional.of(pos.up()), ProjectionCircuit.supportOf(pos, ceiling), base + " 天花板 " + facing + "：正上方"));
                cases.add(() -> assertEquals(Optional.of(pos.offset(facing.getOpposite())), ProjectionCircuit.supportOf(pos, wall), base + " 牆面 " + facing + "：朝向的反方向"));
            }
        }
        assertAll(cases);
    }

    // ---- V02：計畫 ----

    @Test void dustOnGrassGetsAStoneSupport() {
        var cases = new ArrayList<Executable>();
        for (var frame : FRAMES) {
            for (var tier : List.of(STANDARD, ADVANCED)) {
                var dust = Blocks.REDSTONE_WIRE.getDefaultState();
                var dustPos = world(frame, 3, 6, -1);
                var supportPos = world(frame, 3, 5, -1);
                var plan = planOf(frame, tier, Map.of(dustPos, dust, supportPos, Blocks.GRASS_BLOCK.getDefaultState()));
                var label = frame.outwardFacing() + " " + tier;
                cases.add(() -> assertEquals(List.of(new Cell(supportPos, Blocks.STONE.getDefaultState())), plan.supports(), label + "：草寫成石頭"));
                cases.add(() -> assertEquals(List.of(new Cell(dustPos, dust)), plan.components(), label + "：紅石粉照寫"));
            }
        }
        assertAll(cases);
    }

    @Test void dustOnAnyOtherBlockGetsAStoneSupport() {
        var dustPos = world(NORTH, 3, 6, -1);
        var supportPos = world(NORTH, 3, 5, -1);
        var cases = new ArrayList<Executable>();
        for (var block : List.of(Blocks.DIAMOND_BLOCK, Blocks.GLASS, Blocks.OAK_SLAB, Blocks.DIRT)) {
            var plan = planOf(NORTH, ADVANCED, Map.of(dustPos, Blocks.REDSTONE_WIRE.getDefaultState(), supportPos, block.getDefaultState()));
            cases.add(() -> assertEquals(List.of(new Cell(supportPos, Blocks.STONE.getDefaultState())), plan.supports(), block + " 上的紅石粉：支撐是石頭"));
        }
        assertAll(cases);
    }

    @Test void dustOnARedstoneBlockCopiesTheBlockAsASupport() {
        var dust = Blocks.REDSTONE_WIRE.getDefaultState();
        var dustPos = world(NORTH, 3, 6, -1);
        var blockPos = world(NORTH, 3, 5, -1);
        var plan = planOf(NORTH, ADVANCED, Map.of(dustPos, dust, blockPos, Blocks.REDSTONE_BLOCK.getDefaultState()));
        assertAll(
                () -> assertEquals(List.of(new Cell(blockPos, Blocks.REDSTONE_BLOCK.getDefaultState())), plan.supports(), "紅石塊在 supports，沒有石頭"),
                () -> assertEquals(List.of(new Cell(dustPos, dust)), plan.components(), "紅石粉在 components"));
    }

    @Test void dustOnAnotherNonSelfSupportingComponentIsNotWritten() {
        var dustPos = world(NORTH, 3, 6, -1);
        var leverPos = world(NORTH, 3, 5, -1);
        var lever = Blocks.LEVER.getDefaultState().with(WallMountedBlock.FACE, BlockFace.FLOOR);
        var plan = planOf(NORTH, ADVANCED, Map.of(dustPos, Blocks.REDSTONE_WIRE.getDefaultState(), leverPos, lever));
        assertAll(
                () -> assertEquals(List.of(new Cell(world(NORTH, 3, 4, -1), Blocks.STONE.getDefaultState())), plan.supports(), "只有拉桿自己的支撐（石頭）被寫"),
                () -> assertEquals(List.of(new Cell(leverPos, lever)), plan.components(), "拉桿照寫，紅石粉不寫（拉桿撐不住紅石粉）"));
    }

    @Test void leverInFrontOfTheControllerNeedsNoSupportCell() {
        var cases = new ArrayList<Executable>();
        for (var frame : FRAMES) {
            for (var tier : List.of(STANDARD, ADVANCED)) {
                var pos = world(frame, 3, 6, -1);
                var lever = wallLever(frame.outwardFacing(), false);
                var plan = planOf(frame, tier, Map.of(pos, lever));
                var label = frame.outwardFacing() + " " + tier;
                cases.add(() -> assertEquals(List.of(), plan.supports(), label + "：支撐是 Controller，不寫"));
                cases.add(() -> assertEquals(List.of(new Cell(pos, lever)), plan.components(), label + "：拉桿照寫"));
            }
        }
        assertAll(cases);
    }

    @Test void leverOnADoorCellIsNotWritten() {
        var cases = new ArrayList<Executable>();
        for (var frame : FRAMES) {
            for (var tier : List.of(STANDARD, ADVANCED)) {
                var lever = wallLever(frame.outwardFacing(), false);
                for (int[] door : new int[][] {{3, 3}, {1, 1}, {5, 5}, {1, 5}}) {
                    var plan = planOf(frame, tier, Map.of(world(frame, door[0], door[1], -1), lever));
                    cases.add(() -> assertEquals(List.of(), plan.components(), frame.outwardFacing() + " " + tier + " 門格 " + door[0] + "," + door[1] + "：不寫"));
                    cases.add(() -> assertEquals(List.of(), plan.supports(), "門格：沒有支撐被寫"));
                }
                // 門框的一圈（x 或 y 是 0、6）是外殼，不是門格。
                var shellPos = world(frame, 3, 0, -1);
                var shellLever = wallLever(frame.outwardFacing(), false);
                var shellPlan = planOf(frame, tier, Map.of(shellPos, shellLever));
                cases.add(() -> assertEquals(List.of(new Cell(shellPos, shellLever)), shellPlan.components(), frame.outwardFacing() + " " + tier + "：貼在外殼面（非門格）的拉桿照寫"));
            }
        }
        assertAll(cases);
    }

    @Test void leverWhoseSupportIsOutsideTheRegionIsNotWritten() {
        var cases = new ArrayList<Executable>();
        for (var frame : FRAMES) {
            // local (3,6,−2) 的拉桿朝艙內（FACING 是 outwardFacing 的反方向），貼著外側的 (3,6,−3)：−3 在兩種 tier 的外框範圍（−2..8）之外，也不是投影自己的格。
            for (var tier : List.of(STANDARD, ADVANCED)) {
                var plan = planOf(frame, tier, Map.of(world(frame, 3, 6, -2), wallLever(frame.outwardFacing().getOpposite(), false)));
                cases.add(() -> assertEquals(List.of(), plan.components(), frame.outwardFacing() + " " + tier + "：支撐在複製區外，不寫"));
                cases.add(() -> assertEquals(List.of(), plan.supports(), frame.outwardFacing() + " " + tier + "：沒有支撐被寫"));
            }
        }
        assertAll(cases);
    }

    @Test void blockedSupportOrBlockedComponentIsNotWritten() {
        var dustPos = world(NORTH, 3, 6, -1);
        var supportPos = world(NORTH, 3, 5, -1);
        Map<BlockPos, BlockState> source = Map.of(dustPos, Blocks.REDSTONE_WIRE.getDefaultState(), supportPos, Blocks.GRASS_BLOCK.getDefaultState());
        var supportBlocked = ProjectionCircuit.plan(NORTH, ADVANCED, lookup(source), supportPos::equals, ALL_LOADED);
        var componentBlocked = ProjectionCircuit.plan(NORTH, ADVANCED, lookup(source), dustPos::equals, ALL_LOADED);
        var redstoneBlockSupportBlocked = ProjectionCircuit.plan(NORTH, ADVANCED,
                lookup(Map.of(dustPos, Blocks.REDSTONE_WIRE.getDefaultState(), supportPos, Blocks.REDSTONE_BLOCK.getDefaultState())), supportPos::equals, ALL_LOADED);
        assertAll(
                () -> assertEquals(List.of(), supportBlocked.supports(), "支撐格被擋：石頭不寫"),
                () -> assertEquals(List.of(), supportBlocked.components(), "支撐格被擋：元件也不寫（D-11）"),
                () -> assertEquals(List.of(), componentBlocked.supports(), "元件格被擋：沒有支撐被寫"),
                () -> assertEquals(List.of(), componentBlocked.components(), "元件格被擋：不寫"),
                () -> assertEquals(List.of(), redstoneBlockSupportBlocked.supports(), "紅石塊的格被擋：不寫"),
                () -> assertEquals(List.of(), redstoneBlockSupportBlocked.components(), "紅石塊的格被擋：依附的紅石粉也不寫"));
    }

    @Test void blockedStandaloneRedstoneBlockIsNotWritten() {
        var pos = world(NORTH, 3, 7, 0);
        Map<BlockPos, BlockState> source = Map.of(pos, Blocks.REDSTONE_BLOCK.getDefaultState());
        assertAll(
                () -> assertEquals(List.of(new Cell(pos, Blocks.REDSTONE_BLOCK.getDefaultState())), planOf(NORTH, ADVANCED, source).supports(), "夾層裡的紅石塊自己就寫"),
                () -> assertEquals(List.of(), ProjectionCircuit.plan(NORTH, ADVANCED, lookup(source), pos::equals, ALL_LOADED).supports(), "被擋就不寫"));
    }

    @Test void notifyRangeNotLoadedSkipsTheNotifyingKindsButNotTheLever() {
        var dustPos = world(NORTH, 3, 6, -1);
        var dust = Blocks.REDSTONE_WIRE.getDefaultState();
        var groundPos = world(NORTH, 3, 5, -1);
        var lever = wallLever(NORTH.outwardFacing(), false);
        Predicate<BlockPos> notLoaded = pos -> false;
        var dustPlan = ProjectionCircuit.plan(NORTH, ADVANCED, lookup(Map.of(dustPos, dust, groundPos, Blocks.DIRT.getDefaultState())), NOTHING_BLOCKED, notLoaded);
        var leverPlan = ProjectionCircuit.plan(NORTH, ADVANCED, lookup(Map.of(dustPos, lever)), NOTHING_BLOCKED, notLoaded);
        assertAll(
                () -> assertEquals(List.of(), dustPlan.components(), "通知範圍沒載入：紅石粉不寫"),
                () -> assertEquals(List.of(), dustPlan.supports(), "紅石粉沒寫，石頭也不寫"),
                () -> assertEquals(List.of(new Cell(dustPos, lever)), leverPlan.components(), "拉桿不通知鄰格，照寫"));
    }

    @Test void containersAndDirtNeverAppearInThePlan() {
        var source = Map.of(
                world(NORTH, 3, 6, -1), Blocks.CHEST.getDefaultState(),
                world(NORTH, 2, 6, -1), Blocks.DIRT.getDefaultState(),
                world(NORTH, 4, 6, -1), Blocks.DROPPER.getDefaultState(),
                world(NORTH, 3, 7, 0), Blocks.OBSERVER.getDefaultState());
        for (var tier : List.of(STANDARD, ADVANCED)) {
            var plan = planOf(NORTH, tier, source);
            assertAll(tier.toString(),
                    () -> assertEquals(List.of(), plan.supports()),
                    () -> assertEquals(List.of(), plan.components()));
        }
    }

    @Test void planNeverContainsAnOwnedCellAndKeepsRegionOrderWithSupportsDisjointFromComponents() {
        var cases = new ArrayList<Executable>();
        for (var frame : FRAMES) {
            for (var tier : List.of(STANDARD, ADVANCED)) {
                var source = new java.util.HashMap<BlockPos, BlockState>();
                // 在複製區每格都放東西：循環放紅石粉、拉桿（朝外）、紅石塊、草。
                int[] index = {0};
                for (var pos : ProjectionCircuit.region(frame, tier)) {
                    source.put(pos, switch (index[0]++ % 4) {
                        case 0 -> Blocks.REDSTONE_WIRE.getDefaultState();
                        case 1 -> wallLever(frame.outwardFacing(), true);
                        case 2 -> Blocks.REDSTONE_BLOCK.getDefaultState();
                        default -> Blocks.GRASS_BLOCK.getDefaultState();
                    });
                }
                // 投影自己的格（來源在那裡有東西）不該被讀成要寫的格。
                for (int x = 0; x <= 6; x++) source.put(world(frame, x, 6, 0), Blocks.REDSTONE_BLOCK.getDefaultState());
                var plan = planOf(frame, tier, source);
                var order = new ArrayList<>(ProjectionCircuit.region(frame, tier));
                var label = frame.outwardFacing() + " " + tier;
                var all = new ArrayList<Cell>(plan.supports());
                all.addAll(plan.components());
                cases.add(() -> assertFalse(all.isEmpty(), label + "：前提，計畫不是空的"));
                cases.add(() -> assertTrue(all.stream().noneMatch(cell -> ChamberTierGeometry.owns(frame, tier, cell.pos())), label + "：沒有任何格在投影本身之內"));
                cases.add(() -> assertTrue(all.stream().allMatch(cell -> order.contains(cell.pos())), label + "：全部在複製區"));
                cases.add(() -> assertEquals(all.size(), new LinkedHashSet<>(all.stream().map(Cell::pos).toList()).size(), label + "：同一格只出現一次"));
                cases.add(() -> assertTrue(isAscendingIn(order, plan.supports()), label + "：supports 依複製區順序"));
                cases.add(() -> assertTrue(isAscendingIn(order, plan.components()), label + "：components 依複製區順序"));
                Set<BlockPos> supportPositions = new LinkedHashSet<>(plan.supports().stream().map(Cell::pos).toList());
                cases.add(() -> assertTrue(plan.components().stream().noneMatch(cell -> supportPositions.contains(cell.pos())), label + "：components 不會出現在 supports 裡"));
                cases.add(() -> assertTrue(plan.components().stream().allMatch(cell -> ProjectionCircuit.supportOf(cell.pos(), cell.state()).map(support ->
                        supportPositions.contains(support) || ChamberTierGeometry.owns(frame, tier, support)).orElse(true)),
                        label + "：每個元件的支撐不是已在 supports，就是投影本身（支撐先寫）"));
            }
        }
        assertAll(cases);
    }

    // ---- fixtures ----

    /** local +x 對應的世界方向（{@code ChamberTierGeometry} 的類別說明：x 向右＝outwardFacing 逆時針轉一次）。 */
    private static Direction localPlusX(ChamberFrame frame) {
        return frame.outwardFacing().rotateYCounterclockwise();
    }

    /** 貼在牆面的拉桿；{@code facing} 是世界方向，支撐在它的反方向。 */
    private static BlockState wallLever(Direction facing, boolean powered) {
        return Blocks.LEVER.getDefaultState()
                .with(WallMountedBlock.FACE, BlockFace.WALL)
                .with(WallMountedBlock.FACING, facing)
                .with(LeverBlock.POWERED, powered);
    }

    private static java.util.function.Function<BlockPos, BlockState> lookup(Map<BlockPos, BlockState> source) {
        return pos -> source.getOrDefault(pos, air);
    }

    private static Plan planOf(ChamberFrame frame, ChamberTier tier, Map<BlockPos, BlockState> source) {
        return ProjectionCircuit.plan(frame, tier, lookup(source), NOTHING_BLOCKED, ALL_LOADED);
    }

    private static boolean isAscendingIn(List<BlockPos> order, List<Cell> cells) {
        int previous = -1;
        for (var cell : cells) {
            int index = order.indexOf(cell.pos());
            if (index <= previous) return false;
            previous = index;
        }
        return true;
    }
}
