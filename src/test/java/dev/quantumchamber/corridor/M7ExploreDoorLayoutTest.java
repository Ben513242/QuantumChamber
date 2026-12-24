package dev.quantumchamber.corridor;

import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.chamber.ShellTargets;
import dev.quantumchamber.corridor.CorridorPageManager.MappingRef;
import dev.quantumchamber.corridor.CorridorPageManager.MappingView;
import dev.quantumchamber.corridor.HomeDoorLayout.Mode;
import dev.quantumchamber.persistence.SessionSemantics;
import dev.quantumchamber.registry.ModBlocks;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Property;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * M8 T5（spec 3.1、D-18；V04 的 JUnit 部分）：M8 列的走廊是 HOME 門加一般門。期待值都用字面座標算（HOME 門是走廊 x=6、y 1..5、邏輯 z 9..13），
 * 不從 {@link HomeDoorLayout} 或其他模式的輸出推導。M7 的「HOME＋全牆」與 legacy 以 M8 之前的逐格 hash 守住。
 */
class M7ExploreDoorLayoutTest {
    static final UUID SESSION = UUID.fromString("5a7d3c2e-0b1f-4c6a-9e8d-71f2a3b4c5d6");
    static final SessionSemantics LATERAL = SessionSemantics.LATERAL_BUFF_MAINTAINED;
    private static final List<Direction> FACINGS = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    /** 依序是入口與 station1 都有（初始頁、走到第二頁）、只有 station1（alias 從邏輯 z 0 開始，入口沒有物化）、兩者都沒有。 */
    private static final List<Set<Long>> PAGES = List.of(Set.of(0L), Set.of(0L, 1L), Set.of(7L), Set.of(10L));
    /**
     * M8 之前（{@code 6ccc97d}）的逐格 hash，演算法與 {@code M7HomeDoorLayoutTest.legacyDigest} 相同。legacy 的 8 個值就是那裡的 {@code LEGACY_DIGESTS}；
     * HOME_ONLY 的 4 個值是 M7「HOME＋全牆」的輸出。
     */
    private static final Map<String, String> DIGESTS = Map.ofEntries(
            Map.entry("LEGACY/north/LEGACY_FORWARD_CONSUMED", "806b5825c15fc4680a1e097a93e398474cbe2ee09a878babe1d06e2f358d6099"),
            Map.entry("LEGACY/east/LEGACY_FORWARD_CONSUMED", "7f5e1c2b35237a11408b933515ed0bec1fea6397e246f87b2ee9a2a94a4f1ae8"),
            Map.entry("LEGACY/south/LEGACY_FORWARD_CONSUMED", "f39486c4351d473f3ef48b0577dcb0d015a161eb509f9c46bae01cd4344b5a79"),
            Map.entry("LEGACY/west/LEGACY_FORWARD_CONSUMED", "db41ba52595adea0ce77686bd07bd721a29d1f88084fc15e992f93c1395c26ec"),
            Map.entry("LEGACY/north/LATERAL_BUFF_MAINTAINED", "ac964089522536b4ba5ab8dcad3fa6c342aa10ce63507b10aae09163d0342187"),
            Map.entry("LEGACY/east/LATERAL_BUFF_MAINTAINED", "c3facd8f0187c74c1a849dbdcf4a5a23233cea532385716230417f98e8a4a8ef"),
            Map.entry("LEGACY/south/LATERAL_BUFF_MAINTAINED", "823de8c5b2754991085c038071ce18a6393452e82fba725db28eef3772c6c91f"),
            Map.entry("LEGACY/west/LATERAL_BUFF_MAINTAINED", "bc9404478cb225ec2da9c793ad961010b1f3a3f880213555e4d871925cd60cd8"),
            Map.entry("HOME_ONLY/north/LATERAL_BUFF_MAINTAINED", "0e8398e19cd7ccc10c2fbf7a4ae90707fd73a908ec3d32ac06dbe62d27836fae"),
            Map.entry("HOME_ONLY/east/LATERAL_BUFF_MAINTAINED", "d79caaa249a763312c8b94eb08bbb9e59017cfa484b9e3ca6c2b98876138be4a"),
            Map.entry("HOME_ONLY/south/LATERAL_BUFF_MAINTAINED", "de321a04d301eb416c9e86339ccb801b8f6ffa42c4913d9dea5728e1e7c109e5"),
            Map.entry("HOME_ONLY/west/LATERAL_BUFF_MAINTAINED", "3bd081db08e16772c4553d7a4c652e7c1fb7d70f426241f2b816ea0d03f7fa87"));

    @BeforeAll static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        ModBlocks.register();
    }

    /** 入口 overlay 以外的每一格：HOME 門之外的側門格都是關著的一般 bulkhead，其餘是原來的牆與空氣。 */
    @Test void exploreModeHasBulkheadsBesideHomeCell() {
        var air = Blocks.AIR.getDefaultState();
        var wall = ModBlocks.ADAPTIVE_ALLOY.getDefaultState(); // M9 T6A（修訂 R-7、R-13）：走廊頁的牆是一般合金（原本是基岩）。
        var bulkhead = ModBlocks.QUANTUM_BULKHEAD.getDefaultState();
        assertFalse(bulkhead.get(QuantumBulkheadBlock.HOME_MARKER) || bulkhead.get(QuantumBulkheadBlock.OPEN), "一般門關著、不帶 HOME 標記");
        for (var facing : FACINGS) for (var pages : PAGES) {
            var view = view(pages, facing);
            var cells = build(view, false, true, Mode.HOME_WITH_CANDIDATES);
            boolean entrance = view.aliasStartBlock() < 0;
            long start = view.aliasStartBlock(), end = view.aliasEndBlock();
            for (long z = start; z < end; z++) for (int y = 0; y <= 6; y++) for (int x = 0; x <= 6; x++) {
                if (entrance && z >= 0 && z <= 6) continue;
                boolean side = x == 0 || x == 6;
                boolean door = side && y >= 1 && y <= 5 && Math.floorMod(z, 8) >= 1 && Math.floorMod(z, 8) <= 5;
                var expected = door ? x == 6 && z >= 9 && z <= 13 ? homeDoor() : bulkhead
                        : side || y == 0 || y == 6 || z == start || z == end - 1 ? wall : air;
                var actual = cells.get(cell(view, x, y, z));
                if (!expected.equals(actual)) fail(facing + " " + pages + " x=" + x + " y=" + y + " z=" + z + "：期待 " + expected + "，實得 " + actual);
            }
            assertEquals((end - start) * 49, cells.size(), facing + " " + pages + " 格數");
        }
    }

    /** 帶 HOME 標記的恰是 station1 POSITIVE 側的 25 格；一組頁面的所有實例合計最多一扇（換頁之後也一樣）。 */
    @Test void homeCellIsHomeMarkerInExploreMode() {
        var every = LongStream.range(0, 128).boxed().collect(Collectors.toSet());
        for (var facing : FACINGS) for (var pages : List.of(Set.of(0L), Set.of(0L, 1L), Set.of(7L), Set.of(8L), Set.of(-7L), Set.of(-8L), Set.of(0L, 20L), Set.of(3L, 50L), every)) {
            int slot = 0, doors = 0;
            for (var component : CorridorLayout.plan(pages, 576)) {
                var view = view(component, facing, slot++);
                boolean covered = component.aliasStartBlock() <= 9 && component.aliasEndBlock() >= 14;
                var expected = new HashSet<BlockPos>();
                if (covered) for (long z = 9; z <= 13; z++) for (int y = 1; y <= 5; y++) expected.add(cell(view, 6, y, z));
                var marked = new HashSet<BlockPos>();
                var builder = new CorridorGeometry.Builder(view, false, true, LATERAL, Mode.HOME_WITH_CANDIDATES);
                for (CorridorGeometry.Cell cell; (cell = builder.next()) != null; ) {
                    if (!cell.state().isOf(ModBlocks.QUANTUM_BULKHEAD) || !cell.state().get(QuantumBulkheadBlock.HOME_MARKER)) continue;
                    assertEquals(homeDoor(), cell.state(), "HOME 門關著、沒有量子膜");
                    assertEquals(Optional.of(new DoorKey(SESSION, 1, DoorKey.DoorWallSide.POSITIVE_LATERAL)),
                            CorridorGeometry.sideDoorKey(SESSION, view, LATERAL, cell.position()));
                    marked.add(cell.position());
                }
                assertEquals(expected, marked, facing + " " + pages + " " + component);
                if (covered) doors++;
            }
            assertTrue(doors <= 1, facing + " " + pages + "：station1 只在一個實例");
        }
        assertThrows(IllegalArgumentException.class, () -> new CorridorGeometry.Builder(view(Set.of(0L), Direction.NORTH), false, false,
                SessionSemantics.LEGACY_FORWARD_CONSUMED, Mode.HOME_WITH_CANDIDATES), "有 HOME 門的走廊只用 lateral 語意");
    }

    /** 1.7.0 S1：有指定門時，只有左邊第一扇的 25 格帶標記，和右邊的 HOME 門並存；其他格和沒有指定門時相同。換頁之後那一扇不會出現第二次。 */
    @Test void chosenDoorMarksOnlyTheFirstDoorOnTheLeft() {
        var chosen = ModBlocks.QUANTUM_BULKHEAD.getDefaultState().with(QuantumBulkheadBlock.CHOSEN_MARKER, true);
        for (var mode : List.of(Mode.LEGACY, Mode.HOME_WITH_CANDIDATES)) for (var facing : FACINGS) for (var pages : List.of(Set.of(0L), Set.of(0L, 1L), Set.of(7L), Set.of(-7L))) {
            var view = view(pages, facing);
            var expected = build(view, false, true, mode);
            if (view.aliasStartBlock() <= 9 && view.aliasEndBlock() >= 14) for (long z = 9; z <= 13; z++) for (int y = 1; y <= 5; y++) {
                assertEquals(Optional.of(ChosenDoorLayout.key(SESSION)), CorridorGeometry.sideDoorKey(SESSION, view, LATERAL, cell(view, 0, y, z)));
                assertEquals(ModBlocks.QUANTUM_BULKHEAD.getDefaultState(), expected.put(cell(view, 0, y, z), chosen), "沒有指定時是一般門");
            }
            var actual = new HashMap<BlockPos, BlockState>();
            var builder = new CorridorGeometry.Builder(view, false, true, LATERAL, mode, true);
            for (CorridorGeometry.Cell cell; (cell = builder.next()) != null; ) actual.put(cell.position(), cell.state());
            assertEquals(expected, actual, mode + " " + facing + " " + pages);
        }
        assertThrows(IllegalArgumentException.class, () -> new CorridorGeometry.Builder(view(Set.of(0L), Direction.NORTH), false, false, LATERAL, Mode.HOME_ONLY, true));
    }

    /**
     * 入口 overlay 的 343 格不受模式影響：連接開口（{@code commitHomeInitial} 寫成 AIR 的 50 格）在開啟之後是空氣，唯一的門是入口返還門，所以 station0 兩側都沒有候選門。
     */
    @Test void entranceOverlayStaysAir() {
        for (var facing : FACINGS) for (var pages : List.of(Set.of(0L), Set.of(0L, 1L))) for (int flags = 0; flags < 4; flags++) {
            boolean front = (flags & 1) != 0, connected = (flags & 2) != 0;
            var view = view(pages, facing);
            var cells = build(view, front, connected, Mode.HOME_WITH_CANDIDATES);
            var frame = CorridorGeometry.entrance(view, LATERAL);
            for (int z = 0; z <= 6; z++) for (int y = 0; y <= 6; y++) for (int x = 0; x <= 6; x++) {
                boolean middleX = x >= 1 && x <= 5, middleY = y >= 1 && y <= 5, middleZ = z >= 1 && z <= 5;
                BlockState expected;
                if (x == 3 && y == 6 && z == 0) expected = ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, frame.outwardFacing());
                else if (z == 0 && middleX && middleY) expected = ModBlocks.QUANTUM_BULKHEAD.getDefaultState().with(QuantumBulkheadBlock.OPEN, front);
                else if (middleY && middleZ && (middleX || connected)) expected = Blocks.AIR.getDefaultState();
                else expected = ShellTargets.target(frame.outwardFacing(), x, y, z); // M9 T6A（修訂 R-7、R-13）：入口艙的外殼照裝飾表。
                var actual = cells.get(ChamberSpaceCoordinates.block(frame, x, y, z));
                if (!expected.equals(actual)) fail(facing + " " + pages + " front=" + front + " connected=" + connected + " 入口 x=" + x + " y=" + y + " z=" + z
                        + "：期待 " + expected + "，實得 " + actual);
            }
        }
    }

    @Test void m7HomeAndLegacyDigestsUnchanged() throws Exception {
        var actual = new TreeMap<String, String>();
        for (var facing : FACINGS) {
            for (var semantics : SessionSemantics.values()) actual.put("LEGACY/" + facing.asString() + "/" + semantics, digest(facing, semantics, Mode.LEGACY));
            actual.put("HOME_ONLY/" + facing.asString() + "/" + LATERAL, digest(facing, LATERAL, Mode.HOME_ONLY));
        }
        assertEquals(new TreeMap<>(DIGESTS), actual);
    }

    // ---- helpers（M7ExploreSpaceModeTest 也用 view）----

    private static BlockState homeDoor() { return ModBlocks.QUANTUM_BULKHEAD.getDefaultState().with(QuantumBulkheadBlock.HOME_MARKER, true); }

    private static MappingView view(Set<Long> pages, Direction facing) {
        var components = CorridorLayout.plan(pages, 576);
        assertEquals(1, components.size(), pages + " 應為單一分量");
        return view(components.getFirst(), facing, 0);
    }

    /** 比照 {@code CorridorPageManager.reserve}；slot 的位置與 {@code M7HomeDoorLayoutTest} 相同，hash 才能對照。 */
    static MappingView view(CorridorLayout.LayoutComponent component, Direction facing, int slot) {
        long anchor = (component.firstCorePage() + 1) * 96;
        var origin = new BlockPos(1000 + 192 * slot, 70, 2000);
        var relative = CorridorGeometry.relativeBounds(component, anchor, facing);
        return new MappingView(new MappingRef(SESSION, 1, slot), component.firstCorePage(), component.lastCorePage(), component.aliasStartBlock(), component.aliasEndBlock(),
                anchor, CorridorGeometry.block(new ChamberFrame(origin, facing), 0, 0, 0), facing,
                new BlockBox(relative.getMinX() + origin.getX(), relative.getMinY() + origin.getY(), relative.getMinZ() + origin.getZ(),
                        relative.getMaxX() + origin.getX(), relative.getMaxY() + origin.getY(), relative.getMaxZ() + origin.getZ()));
    }

    private static BlockPos cell(MappingView view, int x, int y, long logicalZ) {
        return CorridorGeometry.block(CorridorGeometry.frame(view), x, y, Math.toIntExact(logicalZ - view.logicalAnchorBlock()));
    }

    private static Map<BlockPos, BlockState> build(MappingView view, boolean front, boolean rear, Mode mode) {
        var builder = new CorridorGeometry.Builder(view, front, rear, LATERAL, mode);
        var cells = new HashMap<BlockPos, BlockState>();
        for (CorridorGeometry.Cell cell; (cell = builder.next()) != null; ) assertNull(cells.put(cell.position(), cell.state()), "同一格輸出兩次");
        return cells;
    }

    /** 三個實例 × front／rear 四種組合，依輸出順序把位置、方塊與屬性餵入 SHA-256；{@code home_marker=false} 視同沒有這個屬性。 */
    private static String digest(Direction facing, SessionSemantics semantics, Mode mode) throws Exception {
        var sha = MessageDigest.getInstance("SHA-256");
        var names = new IdentityHashMap<BlockState, byte[]>();
        var position = new byte[8];
        int slot = 0;
        for (var pages : List.of(Set.of(0L), Set.of(0L, 1L), Set.of(10L))) {
            var view = view(CorridorLayout.plan(pages, 576).getFirst(), facing, slot);
            for (int flags = 0; flags < 4; flags++) {
                boolean front = (flags & 1) != 0, rear = (flags & 2) != 0;
                sha.update(("|" + slot + ":" + front + ":" + rear + "|").getBytes(StandardCharsets.UTF_8));
                var builder = new CorridorGeometry.Builder(view, front, rear, semantics, mode);
                long count = 0;
                for (CorridorGeometry.Cell cell; (cell = builder.next()) != null; count++) {
                    long packed = cell.position().asLong();
                    for (int i = 0; i < 8; i++) position[i] = (byte) (packed >>> (56 - 8 * i));
                    sha.update(position);
                    sha.update(names.computeIfAbsent(cell.state(), state -> {
                        requireCorridorAppearanceDefaults(state);
                        return (describe(state) + "\n").getBytes(StandardCharsets.UTF_8);
                    }));
                }
                sha.update(("#" + count).getBytes(StandardCharsets.UTF_8));
            }
            slot++;
        }
        return HexFormat.of().formatHex(sha.digest());
    }

    /**
     * M9（spec 第 13 節）：panel=0、lamp=0 比照 home_marker=false 視同沒有（M9 之前的輸出沒有它們）；兩個值另由 {@link #requireCorridorAppearanceDefaults} 斷言。
     * M9 T6A（spec 文末修訂 R-13）：合金（任何 deco、facing）寫成 v1.3 的 {@code minecraft:bedrock{}}，digest 期望值不變；材質另由逐格測試與 {@code M9CorridorShellTest} 核對。
     */
    private static String describe(BlockState state) {
        if (state.isOf(ModBlocks.ADAPTIVE_ALLOY)) return "minecraft:bedrock{}";
        var parts = new TreeMap<String, String>();
        for (var property : state.getProperties()) parts.put(property.getName(), value(state, property));
        parts.remove("home_marker", "false");
        parts.remove("chosen_marker", "false");
        parts.remove("panel", "0");
        parts.remove("lamp", "0");
        return Registries.BLOCK.getId(state.getBlock()) + parts.toString();
    }

    /** M9（spec 第 13 節、V19）：走廊幾何輸出的每個 bulkhead 的 panel 都是 0、每個 Controller 的 lamp 都是 0（每種方塊狀態檢查一次）。 */
    private static void requireCorridorAppearanceDefaults(BlockState state) {
        if (state.isOf(ModBlocks.QUANTUM_BULKHEAD)) assertEquals(0, state.get(QuantumBulkheadBlock.PANEL), "走廊的 bulkhead panel 恆為 0：" + state);
        if (state.isOf(ModBlocks.CHAMBER_CONTROLLER)) assertEquals(0, state.get(ChamberControllerBlock.LAMP), "走廊的 Controller lamp 恆為 0：" + state);
    }

    private static <T extends Comparable<T>> String value(BlockState state, Property<T> property) { return property.name(state.get(property)); }
}
