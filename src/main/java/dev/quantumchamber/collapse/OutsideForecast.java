package dev.quantumchamber.collapse;

import static dev.quantumchamber.collapse.CollapseService.TICK_LOG_MARKER;

import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.universe.UniverseLifecycleService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.block.BlockState;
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

    /** 由危險到安全；五欄取排在最前面的一種。 */
    enum Kind { LAVA, VOID, DEADLY_FALL, FALL, UNDERWATER, BLOCKED, WATER, CLEAR }

    /** @param drop 離地幾格；只有 {@link Kind#DEADLY_FALL} 與 {@link Kind#FALL} 用得到，其他是 0 */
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
     * 看艙門 5 欄門外的第一格（高階艙是外裝甲外面的第一格），合併成一種。有一欄的區塊沒載入時是空的。
     * @param bottom 世界底部的 local y
     */
    static Optional<Forecast> read(ChamberTier tier, Cells cells, int bottom) {
        int z = -1 - (tier.size() - ChamberGeometry.OUTER_SIZE) / 2;
        var columns = new ArrayList<Forecast>();
        for (int x = 1; x <= 5; x++) {
            if (cells.at(x, 1, z) == null) return Optional.empty();
            columns.add(column(cells, x, z, bottom));
        }
        // 只擋住一部分時，走得出去的是沒擋住的那幾欄。
        var open = columns.stream().filter(column -> column.kind() != Kind.BLOCKED).toList();
        return (open.isEmpty() ? columns : open).stream().min(Comparator.comparing(Forecast::kind).thenComparing(Forecast::drop, Comparator.reverseOrder()));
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
            if (holds(state, FluidTags.WATER)) return new Forecast(Kind.WATER, 0);
            if (solid(state)) return landing(MathHelper.ceil(1 - y - top(state)));
        }
        return new Forecast(Kind.VOID, 0);
    }

    private static Forecast landing(int drop) {
        return drop >= KILLS ? new Forecast(Kind.DEADLY_FALL, drop) : drop >= HURTS ? new Forecast(Kind.FALL, drop) : new Forecast(Kind.CLEAR, 0);
    }

    /** 液體露在碰撞箱外面才碰得到：含水的完整方塊（例如樹葉）是實地，含水的半磚是水。 */
    private static boolean holds(BlockState state, TagKey<Fluid> fluid) {
        var held = state.getFluidState();
        return held.isIn(fluid) && (!solid(state) || top(state) < held.getHeight());
    }

    private static boolean solid(BlockState state) { return !state.getCollisionShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN).isEmpty(); }

    private static double top(BlockState state) { return state.getCollisionShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN).getMax(Direction.Axis.Y); }
}
