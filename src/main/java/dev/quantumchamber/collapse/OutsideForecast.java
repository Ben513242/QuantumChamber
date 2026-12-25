package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseService.TICK_LOG_MARKER;

import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.universe.UniverseLifecycleService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PointedDripstoneBlock;
import net.minecraft.block.enums.Thickness;
import net.minecraft.fluid.Fluid;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.EmptyBlockView;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 門外預報（1.8.0 S3）：通往平行宇宙的通道打開時，在聊天欄告訴艙內的隊員門外是什麼狀況。只讀已經載入的區塊、只提醒，不改落點與地形；讀不到就不送，任何例外都不影響
 * 已經打開的通道。回家的旅程不呼叫。
 */
final class OutsideForecast {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    static final String PREFIX = "message.quantumchamber.outside.";
    /** 原版的摔落傷害是「落差減 3」無條件進位，滿血 20：落差無條件進位之後，4 格起受傷、23 格起摔死。 */
    private static final int HURTS = 4, KILLS = 23;
    /** 落在朝上的石筍尖上，原版的傷害是「落差減 1」的兩倍。 */
    private static final int SPIKE_HURTS = 2, SPIKE_KILLS = 11;
    /** 往外看幾格：穿過膜的人還在往前走，第二格就是懸崖時停不住。預載剛好涵蓋本體外 3 格（{@link PassageTransferPolicy#preloadChunks}）。 */
    private static final int AHEAD = 3;

    /** 由危險到安全；取排在最前面的一種。 */
    enum Kind { LAVA, VOID, DEADLY_FALL, FALL, UNDERWATER, BLOCKED, HIGH_WATER, WATER, CLEAR }

    /** @param drop 往下幾格；只有字句裡有格數的種類用得到，其他是 0 */
    record Forecast(Kind kind, int drop) {
        Text text() {
            var key = PREFIX + kind.name().toLowerCase(Locale.ROOT);
            return drop > 0 ? Text.translatable(key, drop) : Text.translatable(key);
        }
    }

    /** 艙的 local 座標（{@link ChamberSpaceCoordinates#block}）上的方塊；區塊沒載入時是 null。 */
    @FunctionalInterface interface Cells { @Nullable BlockState at(int x, int y, int z); }

    private OutsideForecast() { }

    /** 對 {@code insiders} 各送一則。限 server thread。 */
    static void tell(MinecraftServer server, Supplier<CollapseTarget> target, Collection<UUID> insiders) {
        announce(() -> look(server, target.get()), text -> {
            for (var id : insiders) {
                var player = server.getPlayerManager().getPlayer(id);
                if (player != null && !player.isRemoved()) player.sendMessage(text, false);
            }
        });
    }

    /** 讀不到就不送；讀取或送出丟出時只記 DEBUG。 */
    static void announce(Supplier<Optional<Forecast>> reading, Consumer<Text> chat) {
        try { reading.get().map(Forecast::text).ifPresent(chat); }
        catch (RuntimeException failure) { LOGGER.debug(TICK_LOG_MARKER, "門外預報沒有送出（不影響通道）：{}", failure.toString()); }
    }

    private static Optional<Forecast> look(MinecraftServer server, CollapseTarget target) {
        var world = UniverseLifecycleService.resolveActive(server, target.destination().id()).orElse(null);
        if (world == null) return Optional.empty();
        var frame = target.frame();
        // 投影艙在那個宇宙實際的大小，不是出發艙現在的等級。
        var tier = ProjectionProtectionIndex.projectionTier(server, world.getRegistryKey(), frame.controllerPos());
        if (tier.isEmpty()) return Optional.empty();
        return read(tier.get(), (x, y, z) -> {
            var pos = ChamberSpaceCoordinates.block(frame, x, y, z);
            var chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
            return chunk == null ? null : chunk.getBlockState(pos);
        }, world.getBottomY() - ChamberSpaceCoordinates.block(frame, 0, 0, 0).getY());
    }

    /**
     * 門口的狀況看艙門 5 欄門外的第一格地形（高階艙是外裝甲外面的第一格）；岩漿、虛空與會受傷的落差另外往外看 {@value #AHEAD} 格、左右各多看一欄，高階艙的門前通道也在裡面。
     * 有一格的區塊沒載入時是空的。
     * @param bottom 世界底部的 local y
     */
    static Optional<Forecast> read(ChamberTier tier, Cells cells, int bottom) {
        for (int z = -AHEAD; z < 0; z++) for (int x = 0; x <= 6; x++) if (cells.at(x, 1, z) == null) return Optional.empty();
        int first = -1 - (tier.size() - ChamberGeometry.OUTER_SIZE) / 2;
        var columns = IntStream.rangeClosed(1, 5).mapToObj(x -> column(cells, x, first, bottom)).toList();
        // 只擋住一部分時，走得出去的是沒擋住的那幾欄。
        var open = columns.stream().filter(column -> column.kind() != Kind.BLOCKED).toList();
        var door = worst(open.isEmpty() ? columns : open);
        var seen = new ArrayList<>(List.of(door));
        for (int z = -AHEAD; z < 0; z++) for (int x = 0; x <= 6; x++) {
            var ahead = column(cells, x, z, bottom);
            // 門口整排擋住時掉不下去，只有岩漿要先說：挖開就會碰到。
            if (ahead.kind() == Kind.LAVA || door.kind() != Kind.BLOCKED && ahead.kind().compareTo(Kind.FALL) <= 0) seen.add(ahead);
        }
        return Optional.of(worst(seen));
    }

    private static Forecast worst(List<Forecast> forecasts) {
        return forecasts.stream().min(Comparator.comparing(Forecast::kind).thenComparing(Forecast::drop, Comparator.reverseOrder())).orElseThrow();
    }

    /** 站在門口時腳在 y=1、頭在 y=2。 */
    private static Forecast column(Cells cells, int x, int z, int bottom) {
        // 擋住的欄也看：挖開之後，或從旁邊的欄走出去，一樣會碰到。
        for (int y = 1; y <= 3; y++) if (holds(cells.at(x, y, z), FluidTags.LAVA)) return new Forecast(Kind.LAVA, 0);
        // 只有腳的高度有方塊、上面兩格是空的，跳得上去，不算擋住。
        if (solid(cells.at(x, 2, z)) || solid(cells.at(x, 1, z)) && solid(cells.at(x, 3, z))) return new Forecast(Kind.BLOCKED, 0);
        if (holds(cells.at(x, 2, z), FluidTags.WATER)) return new Forecast(Kind.UNDERWATER, 0);
        for (int y = 1; y >= bottom; y--) {
            var state = cells.at(x, y, z);
            if (holds(state, FluidTags.LAVA)) return new Forecast(Kind.LAVA, 0);
            if (holds(state, FluidTags.WATER)) return -y >= HURTS ? new Forecast(Kind.HIGH_WATER, -y) : new Forecast(Kind.WATER, 0);
            if (solid(state)) return landing(state, MathHelper.ceil(1 - y - top(state)));
        }
        return new Forecast(Kind.VOID, 0);
    }

    private static Forecast landing(BlockState ground, int drop) {
        boolean spike = ground.isOf(Blocks.POINTED_DRIPSTONE) && ground.get(PointedDripstoneBlock.VERTICAL_DIRECTION) == Direction.UP
                && ground.get(PointedDripstoneBlock.THICKNESS) == Thickness.TIP;
        return drop >= (spike ? SPIKE_KILLS : KILLS) ? new Forecast(Kind.DEADLY_FALL, drop)
                : drop >= (spike ? SPIKE_HURTS : HURTS) ? new Forecast(Kind.FALL, drop) : new Forecast(Kind.CLEAR, 0);
    }

    /** 液體露在碰撞箱外面才碰得到：含水的完整方塊（例如樹葉）是實地，含水的半磚是水。 */
    private static boolean holds(BlockState state, TagKey<Fluid> fluid) {
        var held = state.getFluidState();
        return held.isIn(fluid) && (!solid(state) || top(state) < held.getHeight());
    }

    private static boolean solid(BlockState state) { return !state.getCollisionShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN).isEmpty(); }

    private static double top(BlockState state) { return state.getCollisionShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN).getMax(Direction.Axis.Y); }
}
