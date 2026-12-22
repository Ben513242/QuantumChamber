package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M5GameTestSupport.at;
import static dev.quantumchamber.gametest.M5GameTestSupport.cleanupFixtures;
import static dev.quantumchamber.gametest.M5GameTestSupport.doorAll;
import static dev.quantumchamber.gametest.M5GameTestSupport.interact;
import static dev.quantumchamber.gametest.M5GameTestSupport.moveInside;
import static dev.quantumchamber.gametest.M5GameTestSupport.moveOutside;
import static dev.quantumchamber.gametest.M5GameTestSupport.whenTicks;
import static dev.quantumchamber.gametest.M5UniverseHold.asTestFailure;
import static dev.quantumchamber.gametest.M5UniverseHold.awaitConvergedThenComplete;
import static dev.quantumchamber.gametest.M5UniverseHold.begin;
import static dev.quantumchamber.gametest.M5UniverseSupport.PREPARE_WAIT_TICKS;
import static dev.quantumchamber.gametest.M5UniverseSupport.allocationEntries;
import static dev.quantumchamber.gametest.M5UniverseSupport.bytes;
import static dev.quantumchamber.gametest.M5UniverseSupport.collapsedToUniverse;
import static dev.quantumchamber.gametest.M5UniverseSupport.entered;
import static dev.quantumchamber.gametest.M5UniverseSupport.local;
import static dev.quantumchamber.gametest.M5UniverseSupport.newCollapse;
import static dev.quantumchamber.gametest.M5UniverseSupport.openOrigin;
import static dev.quantumchamber.gametest.M5UniverseSupport.outside;
import static dev.quantumchamber.gametest.M5UniverseSupport.passageOpened;
import static dev.quantumchamber.gametest.M5UniverseSupport.passageToUniverse;
import static dev.quantumchamber.gametest.M5UniverseSupport.preloaded;
import static dev.quantumchamber.gametest.M5UniverseSupport.prepared;
import static dev.quantumchamber.gametest.M5UniverseSupport.releaseThenComplete;
import static dev.quantumchamber.gametest.M5UniverseSupport.sealedWith;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberLoadSyncOutcome;
import dev.quantumchamber.chamber.ChamberLoadSyncTestAccess;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.ChamberState;
import dev.quantumchamber.chamber.MembraneState;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.CollapseService;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.collapse.SealedReason;
import dev.quantumchamber.gametest.M5GameTestSupport.DormantOrigin;
import dev.quantumchamber.gametest.M5UniverseSupport.ResolvedUniverse;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ObserverBlock;
import net.minecraft.block.PistonBlock;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Clearable;
import net.minecraft.util.Hand;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import org.apache.logging.log4j.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M5 run 的 GameTest：投影的第一次寫入、修復、不變量 cell 的保護與 Controller 的辨識（F4b-1），以及 PREPARE（F4b-2 起：預載、投影、
 * checkpoint、衝突與寫入失敗的 SEALED、重試）。由 {@link M5UniverseGameTests} 依主題純搬移拆出（F6-3c-2，盤點 #06）；test 的方法名稱、batchId、tickLimit 與 {@code @GameTest} 的屬性都不變，寫法的規則見
 * {@link M5UniverseGameTests} 的類別說明與 {@code scripts/verification/README.md}「新增 M5 GameTest」。
 */
public final class M5UniverseProjectionGameTests implements FabricGameTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber-testmod");
    // ---- F4b-1：投影元件（ProjectionWriter、投影保護索引、保護、載入辨識） ----

    /**
     * F4b-1（spec §9.2；plan 決策 3；plan Step 1 第 2 組的「清 interior、箱子不噴物品、逐格驗證」與第 6 組的動物）：在真的 RESOLVE 建立的宇宙 U、原艙的同 XYZ
     * 同朝向，以 {@code ProjectionWriter} 的第一次寫入寫出投影。寫入之前，volume 內有兩個裝了東西的箱子（interior 一個、shell cell 一個）、interior 的石頭、
     * 一隻（不受傷的）豬與一位旁觀玩家；volume 外放兩個偵測器：看著一格 shell 的觀察者（抓形狀更新，即沒有 {@code FORCE_STATE}），以及懸空在另一格 shell
     * 旁邊的紅石線（抓鄰格的方塊更新，即 {@code NOTIFY_NEIGHBORS}：它一收到就會因為沒有支撐而掉落）。寫完：WRITTEN；343 格逐格是 spec 的目標（test 自己依
     * spec 寫出）；Controller 有預設的 block entity（沒有 chamber UUID）；沒有任何掉落物；觀察者沒有排程、沒有輸出；紅石線還在；豬沒有被移動或移除；旁觀
     * 玩家不擋寫入。catalog 增量 1（U）。M8 T12A：第一次出現（Controller 還不在的第一次寫入）不檢查玩家，這一案裡的旁觀玩家因此不再有辨識力；「旁觀者不擋」改由
     * {@link #projection_writer_waits_for_players_and_repairs_only_the_invariant_cells} 重做時的旁觀者 S 守住。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_projection_first_write", tickLimit = 400)
    public void projection_first_write_overwrites_the_volume_without_drops_or_neighbor_updates(TestContext context) {
        begin(context, "projection_first_write_overwrites_the_volume_without_drops_or_neighbor_updates");
        var hooks = new M2CorridorGameTests.TestHooks();
        DormantOrigin origin;
        try {
            origin = DormantOrigin.open(context, hooks);
        } catch (RuntimeException failure) { throw asTestFailure(context, "fixture", failure); }
        var frame = origin.frame;
        resolvedUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            var witness = new LinkedHashMap<String, Boolean>();
            var interiorChest = local(frame, 3, 1, 3); var shellChest = local(frame, 0, 4, 3); var interiorStone = local(frame, 2, 2, 2);
            var watched = local(frame, 0, 3, 3); var observer = outside(frame, -1, 3, 3);
            var wired = local(frame, 6, 2, 3); var wire = outside(frame, 7, 2, 3); var support = outside(frame, 7, 1, 3);
            wireSnapshot(universe, sid, id, frame, "beforeSetup", wire, support, wired);
            int fixtureDeadline = resolved + 4 + 200;
            var pocket = List.of(wire.up(), wire.north(), wire.south(), wire.west());
            var required = new ArrayList<BlockPos>(pocket);
            required.add(wire); required.add(support); required.add(wired);
            whenTicks(context, resolved + 4, 200, () -> required.stream().allMatch(pos -> {
                var chunk = new ChunkPos(pos);
                return universe.isChunkLoaded(chunk.toLong())
                        && universe.getChunkManager().getWorldChunk(chunk.x, chunk.z) != null;
            }) && universe.shouldTickBlocksInChunk(ChunkPos.toLong(wire))
                    && universe.getChunkManager().isTickingFutureReady(ChunkPos.toLong(wire)), full -> {
            wireSnapshot(universe, sid, id, frame, "beforeFixtureFull", wire, support, wired);
            context.assertTrue(full < fixtureDeadline, "投影的第一次寫入 fixture FULL/ticking 太晚：deadline=" + fixtureDeadline);
            context.assertTrue(wired.equals(wire.east()), "投影線路 fixture：EAST 必須是投影 shell");
            ChamberProtectionService.get().authorizedMutation(() -> {
                // 只在投影外封住流體入口；EAST 的 shell 仍交由 writer 寫入。
                for (var side : pocket) universe.setBlockState(side, Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
                for (var chest : List.of(interiorChest, shellChest)) {
                    universe.setBlockState(chest, Blocks.CHEST.getDefaultState(), Block.NOTIFY_ALL);
                    ((ChestBlockEntity) universe.getBlockEntity(chest)).setStack(0, new ItemStack(Items.DIAMOND, 5));
                }
                universe.setBlockState(interiorStone, Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
                universe.setBlockState(observer, Blocks.OBSERVER.getDefaultState()
                        .with(ObserverBlock.FACING, toward(observer, watched)), Block.NOTIFY_ALL);
                // 懸空的紅石線：先放在支撐上，再以不送更新的寫法拿掉支撐。
                universe.setBlockState(wire, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
                universe.setBlockState(support, Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
                universe.setBlockState(wire, Blocks.REDSTONE_WIRE.getDefaultState(), Block.NOTIFY_ALL);
                universe.setBlockState(support, Blocks.AIR.getDefaultState(),
                        Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            });
            wireSnapshot(universe, sid, id, frame, "afterSupportRemoval", wire, support, wired);
            var pig = EntityType.PIG.create(universe);
            var pigAt = ChamberSpaceCoordinates.position(frame, 2.5, 3, 4.5);
            pig.refreshPositionAndAngles(pigAt.x, pigAt.y, pigAt.z, 0, 0);
            pig.setInvulnerable(true); pig.setNoGravity(true); pig.setAiDisabled(true);
            universe.spawnEntity(pig);
            hooks.add(pig::discard);
            var spectator = new ConnectedGameTestPlayer(context.getWorld());
            hooks.add(spectator::close);
            spectator.player().changeGameMode(GameMode.SPECTATOR);
            var spectatorAt = ChamberSpaceCoordinates.position(frame, 4.5, 2, 2.5);
            spectator.player().teleport(universe, spectatorAt.x, spectatorAt.y, spectatorAt.z, Set.of(), 0, 0);
            var area = box(frame).expand(3);
            // 新產生的 chunk 的 entity storage 是非同步載入的：等到豬看得見（entity 的區段已在追蹤中），之後的掉落物檢查才有意義；同時等偵測器靜止。
            whenTicks(context, full + 1, Math.max(0, fixtureDeadline - full - 1), () -> visible(universe, pig, area)
                    && !universe.getBlockState(observer).get(ObserverBlock.POWERED)
                    && !universe.getBlockTickScheduler().isQueued(observer, Blocks.OBSERVER), settled -> {
                wireSnapshot(universe, sid, id, frame, "fixtureSettled", wire, support, wired);
                witness.put("fixtureSettled", universe.getBlockState(wire).isOf(Blocks.REDSTONE_WIRE) && universe.getBlockState(support).isAir()
                        && items(universe, area) == 0 && spectator.player().getServerWorld() == universe
                        && wired.equals(wire.east()));
                if (witness.get("fixtureSettled") == false) {
                    hooks.release();
                    context.assertTrue(false, "投影的第一次寫入 fixtureSettled=false：" + witness);
                    return;
                }
                var pigBefore = pig.getPos();
                var spectatorBefore = spectator.player().getPos();
                wireSnapshot(universe, sid, id, frame, "beforeWriter", wire, support, wired);
                witness.put("wirePocketFluidFreeBeforeWrite", pocket.stream().allMatch(side -> universe.getFluidState(side).isEmpty()));
                if (!witness.get("wirePocketFluidFreeBeforeWrite")) {
                    hooks.release();
                    context.assertTrue(false, "wirePocketFluidFreeBeforeWrite=false；writer 未執行：" + witness);
                    return;
                }
                var result = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.FIRST_WRITE);
                witness.put("written", result.status() == ProjectionWriter.Status.WRITTEN && result.written() > 0 && result.blockingPlayers().isEmpty());
                witness.put("everyCellIsTheSpecTarget", M5GameTestSupport.projectionMismatches(universe, frame, false).isEmpty());
                witness.put("controllerHasADefaultBlockEntity", universe.getBlockEntity(frame.controllerPos())
                        instanceof ChamberControllerBlockEntity controller && controller.chamberUuid() == null);
                witness.put("chestsDroppedNothing", items(universe, area) == 0);
                witness.put("observerNotScheduled", !universe.getBlockTickScheduler().isQueued(observer, Blocks.OBSERVER));
                witness.put("floatingWireStays", universe.getBlockState(wire).isOf(Blocks.REDSTONE_WIRE));
                wireSnapshot(universe, sid, id, frame, "writerReturn-" + result.status() + "-" + result.written()
                        + "-floating=" + witness.get("floatingWireStays"), wire, support, wired);
                witness.put("pigNotMovedOrRemoved", !pig.isRemoved() && pig.getPos().equals(pigBefore) && visible(universe, pig, area));
                witness.put("spectatorNotMoved", spectator.player().getPos().equals(spectatorBefore));
                LOGGER.info("M5_PROJECTION_FIRST_WRITE settled={} status={} written={} mismatched={}", settled - resolved, result.status(), result.written(),
                        result.mismatched().size());
                for (int delay = 1; delay <= 4; delay++) {
                    int sampledDelay = delay;
                    at(context, settled + delay, hooks, () -> wireSnapshot(universe, sid, id, frame,
                            "writerPlus" + sampledDelay, wire, support, wired));
                }
                at(context, settled + 4, hooks, () -> {
                    witness.put("observerNeverPulsed", !universe.getBlockState(observer).get(ObserverBlock.POWERED)
                            && !universe.getBlockTickScheduler().isQueued(observer, Blocks.OBSERVER));
                    witness.put("wireStillThere", universe.getBlockState(wire).isOf(Blocks.REDSTONE_WIRE));
                    witness.put("nothingDroppedLater", items(universe, area) == 0);
                    witness.put("pigStillThere", !pig.isRemoved() && visible(universe, pig, area));
                    hooks.release();
                    context.assertTrue(!witness.containsValue(false), "投影的第一次寫入：" + witness);
                    awaitConvergedThenComplete(context, 1, 20);
                });
            }, () -> "投影的第一次寫入 fixture 逾時：entity storage 沒有載入或偵測器沒有靜止；pigVisible="
                    + visible(universe, pig, area) + " deadline=" + fixtureDeadline, hooks);
            }, () -> "投影的第一次寫入 fixture FULL/ticking 逾時：wire=" + wire + " deadline=" + fixtureDeadline,
                    hooks);
        });
    }

    /** 只讀已載入的八格；排程與 ticking 僅是快照，不能據此推斷更新呼叫者。 */
    private static void wireSnapshot(ServerWorld world, UUID session, UniverseId id, ChamberFrame frame,
            String stage, BlockPos wire, BlockPos support, BlockPos wired) {
        var cells = new LinkedHashMap<String, BlockPos>();
        cells.put("wire", wire);
        for (var direction : Direction.values()) cells.put(direction.name(), wire.offset(direction));
        var states = new LinkedHashMap<String, String>();
        for (var cell : cells.entrySet()) {
            var pos = cell.getValue();
            var chunk = new ChunkPos(pos);
            if (!world.isChunkLoaded(chunk.toLong()) || world.getChunkManager().getWorldChunk(chunk.x, chunk.z) == null) {
                states.put(cell.getKey(), pos.toShortString() + "=NOT_LOADED");
            } else {
                states.put(cell.getKey(), pos.toShortString() + "=" + world.getBlockState(pos)
                        + "/fluid=" + world.getFluidState(pos));
            }
        }
        LOGGER.info("M5_WIRE_DIAG stage={} session={} universe={} frame={} world={} tick={} wire={} support={} wired={} cells={} "
                        + "wireQueued={} ticking={} futureReady={} writerFlags=NOTIFY_LISTENERS|FORCE_STATE|SKIP_DROPS",
                stage, session, id, frame, world.getRegistryKey().getValue(), world.getServer().getTicks(), wire, support, wired, states,
                world.getBlockTickScheduler().isQueued(wire, Blocks.REDSTONE_WIRE),
                world.shouldTick(new ChunkPos(wire)), world.getChunkManager().isTickingFutureReady(ChunkPos.toLong(wire)));
    }

    /** {@code entity} 在 {@code area} 內、而且以原版的 entity 查詢看得到（它所在的區段已在追蹤中）。 */
    private static boolean visible(ServerWorld world, Entity entity, Box area) {
        return world.getEntitiesByClass(entity.getClass(), area, candidate -> candidate == entity).size() == 1;
    }

    /**
     * F4b-1（spec §9.2 的既有 entity 與兩種寫法；plan Step 1 第 2 組的「修復只動不變量 cell、保留 interior」與第 6 組的玩家）：在宇宙 U 的投影位置，
     * <ol>
     * <li>重做（M8 T12A：第一次出現不再等玩家，擋住的那一步改在 Controller 已在時做，spec 修訂 R-4 第 13 節補列）：先核 Controller 的位置是 ABSENT，再放一座方塊狀態與
     *     目標相同但帶 chamber UUID 的 Controller。一位（創造模式、不受傷的）玩家 Q 站在 volume 內——他所在的兩格事先已清成 AIR，本來就不需要寫——另有一位旁觀者 S 也在
     *     volume 內：第一次寫入被擋，BLOCKED_BY_PLAYER 恰是 Q（旁觀者不擋）、343 格一格都沒有改變（檢查範圍是整個 7×7×7）。Q 移到 volume 外、S 仍在 volume 內時 WRITTEN：
     *     那座 Controller 仍被重寫，block entity 換成預設值（沒有 chamber UUID，不沿用既有身分）；Controller 的位置是 PRESENT（§6.5 實體交叉檢查用的查詢）。之後 S 離開。</li>
     * <li>修復：兩格 shell 損壞（AIR、石頭）、25 格門關閉、interior 放一塊玻璃，Q 站在 interior → WRITTEN、恰好改了 27 格；不變量 cell 全部回到目標（門回到
     *     開啟），interior 的玻璃保留，Q 沒有被移動（interior 的玩家不擋修復）。</li>
     * <li>修復被擋：Q 站在一格要寫的損壞 shell 裡 → BLOCKED_BY_PLAYER，兩格損壞都沒有寫；Q 改站在已開啟的門口（門已是目標，不需要寫）→ WRITTEN（修復只看
     *     這次要寫的格）。</li>
     * <li>驗證失敗：同 X／Z、頂端超出世界高度的 frame → VERIFY_FAILED，不符的格都在世界高度之外，帶 failure。</li>
     * <li>未載入：很遠的 frame → NOT_LOADED，沒有載入那個 chunk；Controller 位置的查詢也是 NOT_LOADED。</li>
     * </ol>
     * catalog 增量 1（U）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_projection_repair", tickLimit = 400)
    public void projection_writer_waits_for_players_and_repairs_only_the_invariant_cells(TestContext context) {
        begin(context, "projection_writer_waits_for_players_and_repairs_only_the_invariant_cells");
        var hooks = new M2CorridorGameTests.TestHooks();
        DormantOrigin origin;
        try {
            origin = DormantOrigin.open(context, hooks);
        } catch (RuntimeException failure) { throw asTestFailure(context, "fixture", failure); }
        var frame = origin.frame;
        resolvedUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            var witness = new LinkedHashMap<String, Boolean>();
            var connection = new ConnectedGameTestPlayer(context.getWorld());
            hooks.add(connection::close);
            var q = connection.player();
            q.changeGameMode(GameMode.CREATIVE); q.setNoGravity(true);
            var air = Blocks.AIR.getDefaultState();
            // 1. 重做（M8 T12A：第一次出現不檢查玩家，擋住的那一步在 Controller 已在時做）：Q 在 volume 內、站在已是目標（AIR）的兩格；先核 Controller 的位置還沒有 Controller。
            universe.setBlockState(local(frame, 3, 1, 3), air); universe.setBlockState(local(frame, 3, 2, 3), air);
            standAt(q, universe, frame, 3.5, 1, 3.5);
            witness.put("controllerAbsentBefore", ProjectionWriter.controllerPresence(universe, frame) == ProjectionWriter.ControllerPresence.ABSENT);
            // Controller 的位置上已有一座方塊狀態與目標相同、帶 chamber UUID 的 Controller：第一次寫入仍要重寫它，換成預設的 block entity。
            var stale = ModBlocks.CHAMBER_CONTROLLER.getDefaultState()
                    .with(ChamberControllerBlock.FACING, frame.outwardFacing());
            universe.setBlockState(frame.controllerPos(), stale);
            var staleController = Objects.requireNonNull(M5GameTestSupport.controller(universe, frame), "既有 Controller 的 block entity");
            staleController.setChamberUuid(UUID.randomUUID());
            // M9 T4（spec 第 13 節的精確替換）：Controller 只比忽略 panel、lamp 的方塊狀態；燈號的值另由 V20 的具名斷言核對。
            witness.put("staleControllerHasAnIdentity", staleController.chamberUuid() != null
                    && M5GameTestSupport.sameIgnoringAppearance(universe.getBlockState(frame.controllerPos()), M5GameTestSupport.projectionTarget(frame, 3, 6, 0)));
            // 旁觀者 S 也在 volume 內：重做時旁觀者不擋（第一次寫入的案在 T12A 之後看不出這一點，改由這裡守住）。
            var watching = new ConnectedGameTestPlayer(context.getWorld());
            hooks.add(watching::close);
            var s = watching.player();
            s.changeGameMode(GameMode.SPECTATOR);
            standAt(s, universe, frame, 4.5, 2, 2.5);
            var before = cells(universe, frame);
            var blocked = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.FIRST_WRITE);
            witness.put("firstWriteBlockedByQ", blocked.status() == ProjectionWriter.Status.BLOCKED_BY_PLAYER && blocked.blockingPlayers().equals(List.of(q.getUuid()))
                    && blocked.written() == 0);
            witness.put("nothingWrittenWhileBlocked", before.equals(cells(universe, frame)));
            standAt(q, universe, frame, 3.5, 1, -4.5);
            var first = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.FIRST_WRITE);
            witness.put("firstWriteAfterQLeft", first.status() == ProjectionWriter.Status.WRITTEN && M5GameTestSupport.projectionMismatches(universe, frame, false).isEmpty());
            var rewritten = M5GameTestSupport.controller(universe, frame);
            witness.put("existingControllerRewrittenWithADefaultBlockEntity", rewritten != null && rewritten != staleController && staleController.isRemoved()
                    && rewritten.chamberUuid() == null);
            witness.put("controllerPresentAfter", ProjectionWriter.controllerPresence(universe, frame) == ProjectionWriter.ControllerPresence.PRESENT);
            standAt(s, universe, frame, 4.5, 2, -4.5);
            // 第 2～5 步以第 1 步寫好的投影為前提：第 1 步不成立時先以 witness 回報，不讓後面的步驟以別的錯因失敗（例如門格還不是 bulkhead）。
            if (witness.containsValue(false)) {
                hooks.release();
                context.assertTrue(false, "投影的寫入與修復（第 1 步）：" + witness);
                return;
            }
            // 2. 修復：損壞兩格 shell、關門、interior 放玻璃；Q 在 interior。
            var holed = local(frame, 0, 3, 3); var stoned = local(frame, 6, 4, 2); var glass = local(frame, 2, 2, 2);
            damage(universe, frame, holed, stoned, true);
            ChamberProtectionService.get().authorizedMutation(() -> universe.setBlockState(glass, Blocks.GLASS.getDefaultState()));
            standAt(q, universe, frame, 3.5, 1, 3.5);
            var qInside = q.getPos();
            var repaired = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.REPAIR);
            witness.put("repairWritesExactlyTheDamagedInvariantCells", repaired.status() == ProjectionWriter.Status.WRITTEN && repaired.written() == 27);
            witness.put("invariantCellsRestoredDoorOpen", M5GameTestSupport.projectionMismatches(universe, frame, true).isEmpty()
                    && M5GameTestSupport.doorAll(universe, frame, true, MembraneState.NONE));
            witness.put("interiorKept", universe.getBlockState(glass).isOf(Blocks.GLASS));
            witness.put("interiorPlayerNotMoved", q.getPos().equals(qInside));
            // 3. 修復被擋（Q 在要寫的損壞 shell 裡），之後 Q 站在已開啟的門口也不擋。
            damage(universe, frame, holed, stoned, false);
            standAt(q, universe, frame, 0.5, 3, 3.5);
            var blockedRepair = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.REPAIR);
            witness.put("repairBlockedByAPlayerInADamagedCell", blockedRepair.status() == ProjectionWriter.Status.BLOCKED_BY_PLAYER
                    && universe.getBlockState(holed).isAir() && universe.getBlockState(stoned).isOf(Blocks.STONE));
            standAt(q, universe, frame, 3.5, 1, 0.5);
            var doorway = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.REPAIR);
            witness.put("doorwayPlayerDoesNotBlockTheRepair", doorway.status() == ProjectionWriter.Status.WRITTEN && doorway.written() == 2
                    && M5GameTestSupport.projectionMismatches(universe, frame, true).isEmpty());
            // 4. 驗證失敗：頂端超出世界高度。
            var high = new ChamberFrame(frame.controllerPos().withY(universe.getTopY() + 2), frame.outwardFacing());
            var overflow = ProjectionWriter.write(universe, high, ProjectionWriter.Mode.FIRST_WRITE);
            witness.put("verifyFailedAboveTheBuildLimit", overflow.status() == ProjectionWriter.Status.VERIFY_FAILED && overflow.failure().isPresent()
                    && !overflow.mismatched().isEmpty() && overflow.mismatched().stream().allMatch(pos -> pos.getY() >= universe.getTopY()));
            // 5. 未載入：很遠的 frame。
            var far = new ChamberFrame(frame.controllerPos().add(100_000, 0, 0), frame.outwardFacing());
            var unloaded = ProjectionWriter.write(universe, far, ProjectionWriter.Mode.FIRST_WRITE);
            witness.put("notLoadedWithoutLoading", unloaded.status() == ProjectionWriter.Status.NOT_LOADED
                    && ProjectionWriter.controllerPresence(universe, far) == ProjectionWriter.ControllerPresence.NOT_LOADED
                    && universe.getChunkManager().getWorldChunk(far.controllerPos().getX() >> 4, far.controllerPos().getZ() >> 4) == null);
            LOGGER.info("M5_PROJECTION_REPAIR blocked={} first={} repaired={}/{} blockedRepair={} doorway={}/{} overflow={}/{} unloaded={}", blocked.status(),
                    first.status(), repaired.status(), repaired.written(), blockedRepair.status(), doorway.status(), doorway.written(), overflow.status(),
                    overflow.mismatched().size(), unloaded.status());
            hooks.release();
            context.assertTrue(!witness.containsValue(false), "投影的寫入與修復：" + witness);
            awaitConvergedThenComplete(context, 1, 20);
        });
    }

    /**
     * F4b-1（spec §9.3 的保護；plan Step 1 第 8 組的「保護（破壞、放置、爆炸、活塞、流體）」；補充第 4 點）：宇宙 U 的投影依 F4b-2 的順序經過權威與投影保護索引——
     * checked 寫入 PENDING 並登記（這時還不受保護）、第一次寫入、checked 寫入 COMPLETE 並登記（受保護）。之後：
     * <ul>
     * <li>{@code ChamberProtectionService.mayMutate}：218 個不變量 cell 一律拒絕，125 格 interior 與 volume 外放行。</li>
     * <li>投影艙的門照既有的門邏輯開關：玩家用門板把整面門關上、再打開（既有的授權寫入）。</li>
     * <li>破壞：創造模式的玩家（直接走原版的 {@code tryBreakBlock}）打 shell、Controller 與門板都不會消失；interior 裡的石頭照常打掉。</li>
     * <li>放置：一格 shell 被授權寫入損壞成 AIR（模擬待修復的投影）之後，玩家對它放置石頭被拒、仍是 AIR；interior 照常放得下。</li>
     * <li>爆炸：一格 shell 換成玻璃（授權寫入）、相鄰的 interior 也放玻璃，在 interior 的玻璃上爆炸：interior 的玻璃消失，shell 的玻璃留著。</li>
     * <li>活塞：volume 外三台通電的活塞分別對著 shell、門板與 Controller：都推不動（不變量 cell 都是推不動的方塊，這條由既有的方塊設定擋下，
     *     關掉索引的 RED 也推不動；寫入也經過同一個保護）；對照組的活塞照常推動石頭，證明這裡的觀察看得到推動。另一台活塞把石頭推向一格損壞成 AIR 的
     *     shell：那一格的寫入被拒，仍是 AIR（關掉索引時會變成石頭）。原版 {@code PistonBlock.move} 在寫入被拒之後仍對那一格 {@code addBlockEntity}，
     *     所以這一步會有一則原版 WARN（「Trying to set block entity … does not allow it」），被推的石頭不會留下（活塞頭停在石頭原本的位置）。</li>
     * <li>流體：一格 shell 損壞成 AIR，外側相鄰放水源，水源南北兩側用石頭擋住，只能往西（損壞的 shell）與往東（對照組的空格）流，兩邊離落差一樣近：
     *     水流不進那一格；對照組的空格照常有水。</li>
     * <li>修復受保護的投影：上面四類留下的 4 格損壞（AIR、玻璃）由寫入器的修復寫回：WRITTEN、恰好 4 格，不變量 cell 全部符合、門開著，interior 放的石頭
     *     保留，之後仍受保護。寫入器若不在授權之內寫，會被這個保護拒絕而 VERIFY_FAILED。</li>
     * </ul>
     * 新 chunk 的鄰居是非同步產生的（GameTest server 不以 20 TPS 節流），活塞的方塊事件與流體的排程刻要等 chunk 開始 block ticking 才會執行，
     * 所以先等投影周圍強制載入的 chunk 都 block ticking 再佈置；活塞與流體的判定也等到對照組的活塞推動完成、水源流動過之後（有界等待），
     * 不用固定的 tick 數。catalog 增量 1（U）。
     * <p>tickLimit 600（F4b-2 Step 0，F4b-1 quality Q-m5）：有界等待最壞的總和約 486 tick（註冊 ≤43、RESOLVE ≤+22、block ticking ≤+200、
     * 對照組 ≤+200、收斂 ≤+20）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_projection_protection", tickLimit = 600)
    public void projection_invariant_cells_resist_breaking_placing_explosions_pistons_and_fluids(TestContext context) {
        begin(context, "projection_invariant_cells_resist_breaking_placing_explosions_pistons_and_fluids");
        var hooks = new M2CorridorGameTests.TestHooks();
        DormantOrigin origin;
        try {
            origin = DormantOrigin.open(context, hooks);
        } catch (RuntimeException failure) { throw asTestFailure(context, "fixture", failure); }
        var frame = origin.frame;
        resolvedUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var chunks = M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            whenTicks(context, resolved, 200, () -> M5GameTestSupport.blockTicking(universe, chunks),
                    ticking -> projectionProtection(context, hooks, universe, frame, sid, chamber, id, ticking),
                    () -> "投影周圍強制載入的 chunk 沒有開始 block ticking：" + chunks, hooks);
        });
    }

    /** {@link #projection_invariant_cells_resist_breaking_placing_explosions_pistons_and_fluids} 在投影周圍的 chunk 開始 block ticking（{@code ticking}）之後的本體。 */
    private static void projectionProtection(TestContext context, M2CorridorGameTests.TestHooks hooks, ServerWorld universe,
            ChamberFrame frame, UUID sid, UUID chamber, UniverseId id, int ticking) {
        var server = context.getWorld().getServer();
        var witness = new LinkedHashMap<String, Boolean>();
        var protection = ChamberProtectionService.get();
        var authorities = CollapseAuthorities.get(server);
        var index = ProjectionProtectionIndex.get(server);
        var shell = local(frame, 0, 3, 3);
        // F4b-2 的順序：PENDING 確認並登記 → 寫方塊 → COMPLETE 確認並登記。
        var pending = authorities.writeProjection(new ProjectionLedger.Entry(chamber, id, DimensionRole.OVERWORLD, frame.controllerPos(),
                frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
        witness.put("pendingConfirmed", pending.status() == CollapseAuthorities.WriteResult.Status.WRITTEN);
        index.confirmed(pending);
        witness.put("pendingNotProtected", protection.mayMutate(universe, shell));
        witness.put("firstWrite", ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.FIRST_WRITE).status() == ProjectionWriter.Status.WRITTEN);
        var complete = authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE));
        witness.put("completeConfirmed", complete.status() == CollapseAuthorities.WriteResult.Status.WRITTEN);
        index.confirmed(complete);
        int denied = 0, allowed = 0;
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
            boolean may = protection.mayMutate(universe, local(frame, x, y, z));
            if (ChamberGeometry.isShellCell(x, y, z) && !may) denied++;
            if (!ChamberGeometry.isShellCell(x, y, z) && may) allowed++;
        }
        int deniedCells = denied, allowedCells = allowed;
        witness.put("everyInvariantCellDenied", deniedCells == 218);
        witness.put("interiorAllowed", allowedCells == 125);
        witness.put("outsideAllowed", protection.mayMutate(universe, outside(frame, 3, 2, -2)) && protection.mayMutate(universe, outside(frame, 3, 7, 3)));
        var connection = new ConnectedGameTestPlayer(context.getWorld());
        hooks.add(connection::close);
        var b = connection.player();
        b.changeGameMode(GameMode.CREATIVE); b.setNoGravity(true);
        standAt(b, universe, frame, 3.5, 1, 3.5);
        // 門：既有的門邏輯（門板的 onUse → 整面門授權切換）。
        var doorCell = local(frame, 3, 3, 0);
        witness.put("doorClosesByTheExistingLogic", interact(universe, doorCell, b).isAccepted() && doorAll(universe, frame, false, MembraneState.NONE));
        witness.put("doorOpensByTheExistingLogic", interact(universe, doorCell, b).isAccepted() && doorAll(universe, frame, true, MembraneState.NONE));
        // 破壞。
        for (var target : List.of(shell, frame.controllerPos(), doorCell)) b.interactionManager.tryBreakBlock(target);
        witness.put("breakingRefused", universe.getBlockState(shell).isOf(ModBlocks.ADAPTIVE_ALLOY)
                && universe.getBlockState(frame.controllerPos()).isOf(ModBlocks.CHAMBER_CONTROLLER)
                && M5GameTestSupport.doorIs(universe, doorCell, true, MembraneState.NONE));
        var interiorStone = local(frame, 2, 1, 2);
        universe.setBlockState(interiorStone, Blocks.STONE.getDefaultState());
        b.interactionManager.tryBreakBlock(interiorStone);
        witness.put("interiorBreaks", universe.getBlockState(interiorStone).isAir());
        // 放置：損壞成 AIR 的不變量 cell 不能放；interior 可以。
        protection.authorizedMutation(() -> universe.setBlockState(shell, Blocks.AIR.getDefaultState()));
        b.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.STONE, 64));
        placeOnTop(b, universe, local(frame, 0, 2, 3));
        witness.put("placingIntoAnInvariantCellRefused", universe.getBlockState(shell).isAir());
        placeOnTop(b, universe, local(frame, 2, 0, 3));
        witness.put("interiorPlacementWorks", universe.getBlockState(local(frame, 2, 1, 3)).isOf(Blocks.STONE));
        // 爆炸：shell 的玻璃留著，interior 的玻璃消失。
        var shellGlass = local(frame, 6, 3, 3); var interiorGlass = local(frame, 5, 3, 3);
        protection.authorizedMutation(() -> {
            universe.setBlockState(shellGlass, Blocks.GLASS.getDefaultState());
            universe.setBlockState(interiorGlass, Blocks.GLASS.getDefaultState());
        });
        var blast = ChamberSpaceCoordinates.position(frame, 5.5, 3.5, 3.5);
        universe.createExplosion(null, blast.x, blast.y, blast.z, 2, World.ExplosionSourceType.BLOCK);
        witness.put("explosionKeepsTheInvariantCell", universe.getBlockState(shellGlass).isOf(Blocks.GLASS));
        witness.put("explosionClearsTheInterior", universe.getBlockState(interiorGlass).isAir());
        // 活塞：對著 shell、門板與 Controller 的活塞推不動；對照組照常推動石頭。
        var pistons = new ArrayList<BlockPos>();
        pistons.add(piston(universe, outside(frame, 7, 2, 4), local(frame, 6, 2, 4), outside(frame, 8, 2, 4)));
        pistons.add(piston(universe, outside(frame, 3, 2, -1), local(frame, 3, 2, 0), outside(frame, 3, 2, -2)));
        pistons.add(piston(universe, outside(frame, 3, 7, 0), frame.controllerPos(), outside(frame, 3, 8, 0)));
        var controlStone = outside(frame, 10, 2, 3); var controlTarget = outside(frame, 9, 2, 3);
        universe.setBlockState(controlTarget, Blocks.AIR.getDefaultState());
        universe.setBlockState(controlStone, Blocks.STONE.getDefaultState());
        var controlPiston = piston(universe, outside(frame, 11, 2, 3), controlStone, outside(frame, 12, 2, 3));
        // 活塞把石頭推進損壞成 AIR 的不變量 cell：那一格的寫入被拒，仍是 AIR。
        var pushedInto = local(frame, 6, 2, 2); var pushedStone = outside(frame, 7, 2, 2);
        protection.authorizedMutation(() -> universe.setBlockState(pushedInto, Blocks.AIR.getDefaultState()));
        universe.setBlockState(pushedStone, Blocks.STONE.getDefaultState());
        var intoDamaged = piston(universe, outside(frame, 8, 2, 2), pushedStone, outside(frame, 9, 2, 2));
        // 流體：損壞成 AIR 的不變量 cell 不進水；對照組的外側空格有水。水源南北兩側擋住，只剩往西（dry）與往東（wet）兩個方向，
        // 兩邊下一格都有落差（dry 那側是爆炸清掉的 interior 玻璃，wet 那側是外面的空格），流向一樣優先。
        var dry = local(frame, 6, 4, 3); var source = outside(frame, 7, 4, 3); var wet = outside(frame, 8, 4, 3);
        protection.authorizedMutation(() -> universe.setBlockState(dry, Blocks.AIR.getDefaultState()));
        for (var solid : List.of(outside(frame, 7, 3, 3), outside(frame, 8, 3, 3), outside(frame, 7, 4, 2), outside(frame, 7, 4, 4))) {
            universe.setBlockState(solid, Blocks.STONE.getDefaultState());
        }
        universe.setBlockState(wet, Blocks.AIR.getDefaultState());
        universe.setBlockState(outside(frame,9,4,3),Blocks.AIR.getDefaultState());
        universe.setBlockState(outside(frame,9,3,3),Blocks.AIR.getDefaultState());
        // 對照組的水流路徑在宇宙的自然地形裡（CI 49008724014 的 wet 在 y=-55，正是 deepslate 層洞穴空氣換成熔岩的高度；那次 wet 變成圓石）。
        // 路徑每一格的鄰格，除了路徑本身、dry 與活塞對照組的方塊，都換成石頭，自然的熔岩或水就流不進來。
        var controlPath = List.of(source, wet, outside(frame, 9, 4, 3), outside(frame, 9, 3, 3), controlTarget);
        var keep = new HashSet<BlockPos>(controlPath);
        keep.addAll(List.of(dry, controlStone, outside(frame, 9, 2, 2)));
        for (var cell : controlPath) for (var side : net.minecraft.util.math.Direction.values()) {
            var next = cell.offset(side);
            if (keep.add(next)) universe.setBlockState(next, Blocks.STONE.getDefaultState());
        }
        java.util.function.Supplier<String> waterGeometry=() -> {
            var samples=new ArrayList<String>();
            for(int x=5;x<=9;x++) for(int y=3;y<=4;y++) {
                var pos=x<=6?local(frame,x,y,3):outside(frame,x,y,3);
                samples.add("local="+x+","+y+",3 pos="+pos.toShortString()+" block="+universe.getBlockState(pos)
                        +" fluid="+universe.getFluidState(pos)+" mayMutate="+protection.mayMutate(universe,pos)+" blockTicking="+universe.shouldTickBlockPos(pos)
                        +" tickingFuture="+universe.getChunkManager().isTickingFutureReady(ChunkPos.toLong(pos)));
            }
            return samples.toString();
        };
        universe.setBlockState(source, Blocks.WATER.getDefaultState());
        LOGGER.info("M5_WATER_GEOMETRY stage=before-flow sid={} universe={} frame={} facing={} source={} wet={} dry={} samples={}",
                sid,id,frame.controllerPos().toShortString(),frame.outwardFacing(),source.toShortString(),wet.toShortString(),dry.toShortString(),waterGeometry.get());
        // 等對照組的活塞真的推動（方塊事件與 block entity 都跑過）、水源也流動過（排程刻跑過；同一次流動同時往 dry 與 wet）再判定。
        BooleanSupplier controlPistonPushed = () -> universe.getBlockState(controlPiston).get(PistonBlock.EXTENDED)
                && universe.getBlockState(controlTarget).isOf(Blocks.STONE);
        BooleanSupplier controlFluidFlowed = () -> !universe.getFluidState(wet).isEmpty();
        BooleanSupplier waterMoved = () -> controlFluidFlowed.getAsBoolean() || !universe.getFluidState(dry).isEmpty();
        // 推向損壞 cell 的活塞也伸出、移動中的方塊都已落定（沒有 MOVING_PISTON）才判定。
        BooleanSupplier pushSettled = () -> universe.getBlockState(intoDamaged).get(PistonBlock.EXTENDED)
                && !universe.getBlockState(pushedInto).isOf(Blocks.MOVING_PISTON)
                && !universe.getBlockState(pushedStone).isOf(Blocks.MOVING_PISTON);
        long waterDeadlineTick=ticking+1L+200;
        int[] waterDiagnosticTick={ticking};
        whenTicks(context, ticking + 1, 200, () -> controlPistonPushed.getAsBoolean() && waterMoved.getAsBoolean() && pushSettled.getAsBoolean(), settled -> {
            witness.put("pistonsCannotMoveInvariantCells", universe.getBlockState(local(frame, 6, 2, 4)).isOf(ModBlocks.ADAPTIVE_ALLOY)
                    && M5GameTestSupport.doorIs(universe, local(frame, 3, 2, 0), true, MembraneState.NONE)
                    && universe.getBlockState(frame.controllerPos()).isOf(ModBlocks.CHAMBER_CONTROLLER)
                    && pistons.stream().noneMatch(pos -> universe.getBlockState(pos).get(PistonBlock.EXTENDED)));
            witness.put("controlPistonPushes", controlPistonPushed.getAsBoolean());
            witness.put("pistonCannotPushIntoADamagedInvariantCell", universe.getBlockState(pushedInto).isAir());
            witness.put("fluidCannotEnterAnInvariantCell", universe.getBlockState(dry).isAir() && universe.getFluidState(dry).isEmpty());
            witness.put("controlFluidFlows", controlFluidFlowed.getAsBoolean());
            LOGGER.info("M5_PROJECTION_PROTECTION controlsSettledAfter={} denied={} allowed={} pushedInto={} pushedStone={}", settled - ticking, deniedCells,
                    allowedCells, universe.getBlockState(pushedInto), universe.getBlockState(pushedStone));
            // 修復已受保護的 COMPLETE 投影（EXISTING 再次造訪的路徑）：寫入器必須在授權之內寫，否則被自己的保護拒絕而 VERIFY_FAILED。
            // 損壞的不變量 cell：放置 test 的 local(0,3,3)、爆炸 test 的玻璃 local(6,3,3)、流體 test 的 local(6,4,3)、活塞 test 的 local(6,2,2)。
            var repair = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.REPAIR);
            witness.put("repairOfTheProtectedProjectionWritten", repair.status() == ProjectionWriter.Status.WRITTEN && repair.written() == 4);
            witness.put("repairRestoresEveryInvariantCell", M5GameTestSupport.projectionMismatches(universe, frame, true).isEmpty()
                    && doorAll(universe, frame, true, MembraneState.NONE));
            witness.put("repairKeepsTheInteriorChange", universe.getBlockState(local(frame, 2, 1, 3)).isOf(Blocks.STONE));
            witness.put("stillProtectedAfterTheRepair", !protection.mayMutate(universe, shell));
            LOGGER.info("M5_PROJECTION_PROTECTED_REPAIR status={} written={} mismatched={}", repair.status(), repair.written(), repair.mismatched().size());
            hooks.release();
            context.assertTrue(!witness.containsValue(false), "投影的保護：" + witness + " denied=" + deniedCells + " allowed=" + allowedCells);
            awaitConvergedThenComplete(context, 1, 20);
        }, () -> {
            if(++waterDiagnosticTick[0]>=waterDeadlineTick) LOGGER.info("M5_WATER_GEOMETRY stage=timeout sid={} universe={} frame={} facing={} source={} wet={} dry={} samples={}",
                    sid,id,frame.controllerPos().toShortString(),frame.outwardFacing(),source.toShortString(),wet.toShortString(),dry.toShortString(),waterGeometry.get());
            return "對照組沒有發生：controlPistonPushed=" + controlPistonPushed.getAsBoolean() + " waterMoved=" + waterMoved.getAsBoolean()
                + " piston=" + universe.getBlockState(controlPiston) + " target=" + universe.getBlockState(controlTarget) + " source=" + universe.getFluidState(source)
                + " wet=" + universe.getBlockState(wet) + " blockTicking=" + universe.shouldTickBlockPos(controlPiston) + "/" + universe.shouldTickBlockPos(wet)
                + " tickingFuture=" + universe.getChunkManager().isTickingFutureReady(ChunkPos.toLong(controlPiston))
                + "/" + universe.getChunkManager().isTickingFutureReady(ChunkPos.toLong(wet)) + " time=" + universe.getTime()
                + " witness=" + witness;
        }, hooks);
    }

    /**
     * F4b-1（spec §9.3 的載入辨識；plan Step 1 第 8 組；補充第 6 點）：動態世界的 Controller 依投影保護索引判定，不看 block entity 的 instanceKind。
     * 宇宙 U 裡三座 Controller：
     * <ul>
     * <li>A（原艙的 frame）：PENDING 確認並登記後由寫入器第一次寫入，接著丟掉 U 的 load-sync queue（{@code discardWorld}，收據
     *     DISCARDED_WORLD_UNLOAD），只剩 {@code onBlockAdded} 排的 refresh：寫入後 4 tick 還沒有 refresh 過（{@code powerInitialized=false}、ORIGIN），
     *     之後由排程的 refresh 判定為 PROJECTION。</li>
     * <li>B（沿區域 x 軸外移 32 格的 frame、另一個 chamber UUID）：PENDING 確認並登記後下一 tick 才寫入；load-sync 收據 CONSUMED，寫入後 3 tick 已判定為
     *     PROJECTION（早於它自己 20 tick 後的排程 refresh）。chunk 載入時的 {@code BLOCK_ENTITY_LOAD} 走同一個 queue。</li>
     * <li>C（外移 64 格，不在索引裡）：直接放一座 Controller → 照舊是 foreign：ORIGIN、INVALID、比較器 0。</li>
     * </ul>
     * A、B 是 INVALID、比較器 0、沒有 chamber UUID；兩座轉為 COMPLETE 並登記之後，在 Controller 上方放紅石塊供電，45 tick 後已讀到供電（{@code wasPowered}），
     * M7 T7-1 起同艙那座（已核實、同艙 busy）是 ARMED 11、仍是沒有 chamber UUID 的 PROJECTION，異身分那座仍是 inert 的 PROJECTION（原本兩座都 inert）；chamber registry 沒有 U 的紀錄、journal 沒有來源在 U 的 session。整段期間 quantumchamber logger 除了塌縮 session 本身的
     * log 之外沒有 WARN／ERROR，也沒有任何 log 提到這三座 Controller 的位置（排程的 refresh 每 20 tick 一次，不會反覆記 log）。catalog 增量 1（U）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_projection_recognition", tickLimit = 600)
    public void projection_controllers_are_recognized_by_the_index_on_load_sync_and_block_added(TestContext context) {
        begin(context, "projection_controllers_are_recognized_by_the_index_on_load_sync_and_block_added");
        var hooks = new M2CorridorGameTests.TestHooks();
        DormantOrigin origin;
        try {
            origin = DormantOrigin.open(context, hooks);
        } catch (RuntimeException failure) { throw asTestFailure(context, "fixture", failure); }
        var a = origin.frame;
        var b = new ChamberFrame(outside(a, 35, 6, 0), a.outwardFacing());
        var c = new ChamberFrame(outside(a, 67, 6, 0), a.outwardFacing());
        resolvedUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var chunks = new ArrayList<ChunkPos>();
            for (var frame : List.of(a, b, c)) chunks.addAll(M5GameTestSupport.forceProjectionChunks(universe, frame, hooks));
            whenTicks(context, resolved, 200, () -> M5GameTestSupport.blockTicking(universe, chunks),
                    ticking -> projectionRecognition(context, hooks, origin.capture, universe, sid, chamber, id, a, b, c, ticking),
                    () -> "投影周圍強制載入的 chunk 沒有開始 block ticking：" + chunks, hooks);
        });
    }

    /** {@link #projection_controllers_are_recognized_by_the_index_on_load_sync_and_block_added} 在 chunk 開始 block ticking（{@code ticking}）之後的本體。 */
    private static void projectionRecognition(TestContext context, M2CorridorGameTests.TestHooks hooks, LogCapture capture,
            ServerWorld universe, UUID sid, UUID chamber, UniverseId id, ChamberFrame a,
            ChamberFrame b, ChamberFrame c, int ticking) {
        var server = context.getWorld().getServer();
        var authorities = CollapseAuthorities.get(server);
        var index = ProjectionProtectionIndex.get(server);
        var witness = new LinkedHashMap<String, Boolean>();
        int mark = capture.entries().size();
        var pendingA = authorities.writeProjection(new ProjectionLedger.Entry(chamber, id, DimensionRole.OVERWORLD, a.controllerPos(), a.outwardFacing(),
                ProjectionLedger.Entry.Status.PENDING));
        var pendingB = authorities.writeProjection(new ProjectionLedger.Entry(UUID.randomUUID(), id, DimensionRole.OVERWORLD, b.controllerPos(),
                b.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
        witness.put("pendingConfirmed", pendingA.status() == CollapseAuthorities.WriteResult.Status.WRITTEN
                && pendingB.status() == CollapseAuthorities.WriteResult.Status.WRITTEN);
        index.confirmed(pendingA);
        index.confirmed(pendingB);
        // A：寫入後丟掉 U 的 load-sync queue，只剩 onBlockAdded 排的 refresh。
        witness.put("aWritten", ProjectionWriter.write(universe, a, ProjectionWriter.Mode.FIRST_WRITE).status() == ProjectionWriter.Status.WRITTEN);
        var controllerA = Objects.requireNonNull(M5GameTestSupport.controller(universe, a), "A 的 Controller block entity");
        var receiptsA = ChamberLoadSyncTestAccess.observe(universe, controllerA);
        hooks.add(receiptsA::close);
        ChamberLoadSyncTestAccess.discardWorld(universe);
        // C：不在索引裡的 Controller。
        universe.setBlockState(c.controllerPos(), ModBlocks.CHAMBER_CONTROLLER.getDefaultState()
                .with(ChamberControllerBlock.FACING, c.outwardFacing()));
        var controllerC = Objects.requireNonNull(M5GameTestSupport.controller(universe, c), "C 的 Controller block entity");
        var receiptsC = ChamberLoadSyncTestAccess.observe(universe, controllerC);
        hooks.add(receiptsC::close);
        var consumed = ChamberLoadSyncOutcome.CONSUMED;
        var discarded = List.of(ChamberLoadSyncOutcome.DISCARDED_WORLD_UNLOAD);
        at(context, ticking + 1, hooks, () -> {
            // B：PENDING 已登記一 tick 之後才寫入。
            witness.put("bWritten", ProjectionWriter.write(universe, b, ProjectionWriter.Mode.FIRST_WRITE).status() == ProjectionWriter.Status.WRITTEN);
            var controllerB = Objects.requireNonNull(M5GameTestSupport.controller(universe, b), "B 的 Controller block entity");
            var receiptsB = ChamberLoadSyncTestAccess.observe(universe, controllerB);
            hooks.add(receiptsB::close);
            at(context, ticking + 4, hooks, () -> {
                witness.put("aNotRefreshedYet", !controllerA.powerInitialized() && controllerA.instanceKind() == ChamberInstanceKind.ORIGIN
                        && receiptsA.outcomes().equals(discarded));
                witness.put("bRecognizedByLoadSync", receiptsB.outcomes().contains(consumed) && inertProjection(universe, controllerB));
                witness.put("cForeignAfterLoadSync", receiptsC.outcomes().contains(consumed) && foreign(universe, controllerC));
                at(context, ticking + 25, hooks, () -> {
                    witness.put("aRecognizedByBlockAdded", receiptsA.outcomes().equals(discarded) && inertProjection(universe, controllerA));
                    var completeA = authorities.writeProjection(pendingA.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE));
                    var completeB = authorities.writeProjection(pendingB.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE));
                    witness.put("completeConfirmed", completeA.status() == CollapseAuthorities.WriteResult.Status.WRITTEN
                            && completeB.status() == CollapseAuthorities.WriteResult.Status.WRITTEN);
                    index.confirmed(completeA);
                    index.confirmed(completeB);
                    // 供電：Controller 上方（volume 外）放紅石塊；B 的 neighbor update 立即 refresh，A 由排程的 refresh 讀到。
                    for (var frame : List.of(a, b)) universe.setBlockState(outside(frame, 3, 7, 0), Blocks.REDSTONE_BLOCK.getDefaultState());
                    at(context, ticking + 70, hooks, () -> {
                        // M7 T7-1（plan :387、T7 設計稿 I-4、採用決定 N-6）：已核實的同艙 COMPLETE 投影（同艙另一端 busy）顯示 11、仍是 PROJECTION、沒有 chamber UUID；
                        // 異身分（原艙查不到）的投影仍 inert。前提：同艙那座的入口權威可解析（resolveEntry 有值），否則以 M7_RECOGNITION_ENTRY_UNRESOLVED 失敗。
                        boolean sameChamberResolved = dev.quantumchamber.collapse.HomeEndpointAuthority.resolveEntry(universe, controllerA).isPresent();
                        witness.put("sameChamberResolved", sameChamberResolved);
                        witness.put("poweredSameChamberArmedOtherInert", controllerA.wasPowered() && controllerB.wasPowered()
                                && M5CollapseFixture.armedProjection(universe, controllerA) && inertProjection(universe, controllerB));
                        witness.put("cStillForeign", foreign(universe, controllerC));
                        var key = universe.getRegistryKey().getValue();
                        witness.put("noRegistryRecordInU", ChamberRegistryState.get(server).registry().records().values().stream()
                                .noneMatch(record -> record.originWorldKey().equals(key)));
                        witness.put("noSessionFromU", SessionRecoveryState.get(server).records().values().stream()
                                .noneMatch(record -> record.origin().worldKey().equals(key)));
                        // M7 T7-1（I-4）：typed Entry 的 HOME 列（current 與 flushed）也沒有任何 Entry 在 U。
                        witness.put("noHomeSessionFromU", M5CollapseFixture.noHomeSessionAt(server, key, null));
                        var entries = capture.entries();
                        var window = entries.subList(mark, entries.size());
                        var positions = List.of(a.controllerPos(), b.controllerPos(), c.controllerPos());
                        witness.put("noWarnOrErrorOutsideTheSession", window.stream().noneMatch(entry -> (entry.level() == Level.WARN
                                || entry.level() == Level.ERROR) && !entry.message().contains(sid.toString())));
                        witness.put("noLogAboutTheControllers", window.stream().noneMatch(entry -> positions.stream()
                                .anyMatch(pos -> entry.message().contains(pos.toShortString()) || entry.message().contains(pos.toString()))));
                        LOGGER.info("M5_PROJECTION_RECOGNITION a={}/{} b={}/{} c={}/{} receiptsA={} receiptsB={} receiptsC={}", controllerA.instanceKind(),
                                controllerA.chamberState(), controllerB.instanceKind(), controllerB.chamberState(), controllerC.instanceKind(),
                                controllerC.chamberState(), receiptsA.outcomes(), receiptsB.outcomes(), receiptsC.outcomes());
                        hooks.release();
                        context.assertTrue(sameChamberResolved, "M7_RECOGNITION_ENTRY_UNRESOLVED：同艙已確認 COMPLETE 投影的入口權威必須可解析（11 的前提）：" + witness);
                        context.assertTrue(!witness.containsValue(false), "投影 Controller 的載入辨識：" + witness);
                        awaitConvergedThenComplete(context, 1, 20);
                    });
                });
            });
        });
    }

    // ---- F4b-2：PREPARE 的目的宇宙側 ----

    /**
     * 1.3.3 S18：伺服器執行 {@code /save-off}（線上備份的標準做法）之後才選門。防的風險：備份程式正在複製世界資料夾時，旅程強制全伺服器存檔，備份裡的 region 檔新舊混雜。
     * 這段期間建立的宇宙同樣停止自動存檔；準備停在寫投影之前，一次世界存檔都沒有；{@code /save-on} 之後不必做任何事，準備自動完成、通道打開。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_s18_save_off", tickLimit = 1500)
    public void m5_universe_s18_save_off_holds_the_trip_until_save_on(TestContext context) {
        begin(context, "m5_universe_s18_save_off_holds_the_trip_until_save_on");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        hooks.add(() -> saving(server, true));
        saving(server, false);
        passageToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            witness.put("newUniverseAlsoStopsSaving", universe.savingDisabled);
            var probe = M5GameTestSupport.installChunkCheckpointProbe(context, universe.getRegistryKey(), 0, call -> "", hooks);
            at(context, resolved + 80, hooks, () -> {
                witness.put("stillPreparing", M5GameTestSupport.state(journal, sid).equals("COLLAPSING") && entered(origin.capture, sid) == 1);
                witness.put("nothingWritten", probe.calls().isEmpty()
                        && ProjectionWriter.controllerPresence(universe, origin.frame) == ProjectionWriter.ControllerPresence.ABSENT);
                saving(server, true);
                whenTicks(context, resolved + 81, 400, () -> passageOpened(origin.capture, sid) == 1, opened -> {
                    witness.put("savedAfterSaveOn", !probe.calls().isEmpty());
                    releaseThenComplete(context, hooks, witness, "停止自動存檔期間旅程要等：" + witness + " checkpoints=" + probe.calls(), 20,
                            () -> M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                }, () -> "S18_NOT_RESUMED：恢復自動存檔之後沒有自動完成準備：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
            });
        });
    }

    /** 等同 {@code /save-on}（true）與 {@code /save-off}（false）：原版對當下存在的每個世界設定。 */
    private static void saving(net.minecraft.server.MinecraftServer server, boolean on) {
        server.getWorlds().forEach(world -> world.savingDisabled = !on);
    }

    /**
     * F4b-2（spec §9.1、§7.3；plan Step 1 第 1 組）：DORMANT NEW 收據 → RESOLVE 物化宇宙 U → 下一個 tick 閘門成立（P 在艙內、已供電），進入 PREPARE：
     * <ul>
     * <li>預載：塌縮流程在 U 對預載範圍（F5-1 起與傳送時的 FULL 檢查同一個推導：艙體 bbox 水平外擴 1 格、再外擴 2 格，{@code M5GameTestSupport.preloadArea}）涵蓋的每個 chunk 加上自己的 ticket（{@code quantumchamber_destination}，argument 是 session，
     *     level 33＝FULL；涵蓋範圍由 test 依 spec 自己算出）。之後以非建立模式查詢：預載完成的 INFO 記下等了幾個 tick，至少 1（同一個 tick 加 ticket、
     *     又在 server thread 上阻塞載入的話是 0），完成時每個 chunk 都是 FULL。</li>
     * <li>投影（spec §6.5、§9.2；plan Step 1 第 2 組「checkpoint 之後才 COMPLETE」；補充第 1 點第 7 步）：checked 寫入 PENDING、第一次寫入、目的 volume 的 chunks
     *     原生存檔 checkpoint、再驗不變量 cell、checked 寫入 COMPLETE。以 checkpoint 探針（{@code ChunkSaveCheckpointProbeMixin}，只看 U）記下每一次 checkpoint
     *     當下 ledger 的狀態，並在第一次 checkpoint 存檔之前把一格 shell 改成 AIR（模擬第一次寫入與 checkpoint 之間、PENDING 不受保護時的改動）：checkpoint 之後的
     *     再驗修復這一格（INFO「已修復 1 格」）、不寫 COMPLETE，下一個 tick 重做 checkpoint，之後才寫 COMPLETE。所以 checkpoint 恰好兩次、兩次都看到 PENDING，
     *     涵蓋的是外框 11×11×11（local −2..8）的 chunks（電路複製 spec 3.9、D-7：tier 7 的第一次寫入也一樣，複製的格和投影一起存下）；最後 343 格都是 spec 的目標（test 自己寫出），COMPLETE 的 site 就是原艙的位置，不變量 cell 受保護、interior 不受保護，
     *     Controller 辨識為投影。</li>
     * <li>準備完成：INFO「準備完成」一則；F5-1 起同一個 tick 就 checked 提交 PASSAGE_READY（spec §10.2，取代 F4b-2 的停點與「通道尚未實作（F5）」的 WARN）：record 是
     *     PASSAGE_READY、expires＝opened＋1200，INFO「量子通道已開啟」一則；原艙門由 sealed 量子膜改為 passable 量子膜，艙內的參與者 P 收到「量子通道已開啟」；這個 session
     *     沒有任何 WARN／ERROR。之後幾個 tick 不再重做（「準備完成」仍是一則、checkpoint 仍是兩次），目的世界的 ticket 繼續持有（PASSAGE_READY 期間持有），門維持 passable。
     *     M8 T12A：這是投影艙第一次出現，但沒有人死、也沒有實體被移除，所以不記「投影艙第一次出現」的 INFO（spec 修訂 R-1 第 10 點）。
     *     T13 Step 0（T12A 窄審 F1-TESTS-02，清場、不放寬斷言）：U 是 normal 地形，種子與座標每次不同，投影範圍裡可能原本就有非玩家實體（例如礦井的運輸礦車）。所以
     *     RESOLVE 之後以 {@code holdEntityStorage} 保留預載範圍的 entity storage、擋住第一次寫入；寫入器已在第一次寫入之前等它（保留生效、Controller 不在），而且
     *     預載範圍的實體已從磁碟讀回之後，清掉投影 7×7×7 外擴 8 格內的非玩家實體（{@link #clearEntities}）再放開。「沒有移除實體」因此是決定的，不依賴 U 的地形。
     *     這依賴寫入器在第一次寫入之前呼叫 {@code ChunkSaveCheckpoint.loaded}（保留就擋在那裡）；等待逾時時，訊息以 {@code M5_T12A_FIXTURE}（hits=0，可能是 production
     *     回歸）與 {@code TEST_BUDGET}（實體讀回太慢）區分。T14 Step 0（S0-M-2）另放一台箱子礦車當「真的有實體要清」的對照（{@code controlEntityCleared}）。</li>
     * <li>終局之後（收尾的終局 API），下一個 tick 塌縮流程看到 session 已不在 journal，釋放目的世界的 ticket（完成條件）。</li>
     * </ul>
     * catalog 增量 1（U）。F5-1 改名（原本是 {@code prepare_new_runs_the_destination_side_then_stops_before_the_passage}，batch 不變）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_prepare_new", tickLimit = 900)
    public void prepare_new_runs_the_destination_side_then_opens_the_passage(TestContext context) {
        begin(context, "prepare_new_runs_the_destination_side_then_opens_the_passage");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var area = M5GameTestSupport.preloadArea(frame);
            var authorities = CollapseAuthorities.get(server);
            var damaged = local(frame, 6, 3, 3);
            // 每一次 checkpoint：記下 ledger 的狀態；第一次在存檔之前把一格 shell 改成 AIR。
            var probe = M5GameTestSupport.installChunkCheckpointProbe(context, universe.getRegistryKey(), 0, call -> {
                var lookup = authorities.projection(chamber, id);
                var observed = lookup.status() + lookup.value().map(entry -> " " + entry.status()).orElse("");
                if (call == 0) ChamberProtectionService.get().authorizedMutation(() -> universe.setBlockState(damaged, Blocks.AIR.getDefaultState()));
                return observed;
            }, hooks);
            // T13 Step 0（T12A 窄審 F1-TESTS-02）：保留預載範圍的 entity storage、擋住第一次寫入。寫入器已在第一次寫入之前等它（hits>0）、實體已從磁碟讀回之後，
            // 清掉投影附近原有的非玩家實體再放開：下面的 quietArrivalNotRecorded 才是決定的。
            var hold = M5GameTestSupport.holdEntityStorage(context, universe, area, hooks);
            var cleared = new int[]{-1};
            whenTicks(context, resolved + 1, 400, () -> hold.hits() > 0 && M5GameTestSupport.entityStorageLoaded(universe, frame), heldAt -> {
                witness.put("clearedBeforeFirstWrite", ProjectionWriter.controllerPresence(universe, frame) == ProjectionWriter.ControllerPresence.ABSENT);
                // T14 Step 0（T13 Step 0 窄審 S0-M-2）：真的有實體要清的對照——投影範圍中央放一台裝了鑽石的箱子礦車，清場要移除它（cleared≥1）、清掉內容物、不掉落物品；
                // 之後「沒有移除實體、不記第一次出現」的見證不變（quietArrivalNotRecorded）。
                var cart = EntityType.CHEST_MINECART.create(universe);
                var center = box(frame).getCenter();
                cart.refreshPositionAndAngles(center.x, center.y, center.z, 0, 0);
                cart.setStack(0, new ItemStack(Items.DIAMOND));
                witness.put("controlEntitySpawned", universe.spawnEntity(cart));
                cleared[0] = clearEntities(universe, frame);
                witness.put("controlEntityCleared", cleared[0] >= 1 && cart.isRemoved() && cart.isEmpty()
                        && universe.getEntitiesByClass(ItemEntity.class, box(frame).expand(8), item -> true).isEmpty());
                hold.release();
            }, () -> (hold.hits() == 0 ? "M5_T12A_FIXTURE（hits=0：寫入器沒有在第一次寫入之前問 entity storage，可能是 production 回歸）" : "TEST_BUDGET（實體讀回太慢）")
                    + "：第一次寫入之前沒有等到預載範圍的實體讀回：hits=" + hold.hits() + " loaded=" + M5GameTestSupport.entityStorageLoaded(universe, frame) + " record="
                    + M5GameTestSupport.state(journal, sid), hooks);
            whenTicks(context, resolved + 1, 20, () -> !M5GameTestSupport.destinationTickets(universe, sid).isEmpty(), ticketed -> {
                var tickets = M5GameTestSupport.destinationTickets(universe, sid);
                witness.put("enteredPrepareOnce", entered(capture, sid) == 1);
                witness.put("ticketsCoverThePreloadAreaAtFull", tickets.keySet().equals(area) && tickets.values().stream().allMatch(level -> level == 33));
                // CI 49531353874：production 加上 ticket、第一次查詢沒有 FULL（不阻塞）之後才同步產生預載範圍，preloadWaitedAtLeastOneTick 照舊成立，兩段 400 tick 的等待不含非同步產生地形的時間。
                M5GameTestSupport.generatePreload(universe, frame, hooks);
                whenTicks(context, ticketed, 400, () -> !prepared(capture, sid).isEmpty(), ready -> {
                    witness.put("preloadWaitedAtLeastOneTick", preloadWaitedTicks(capture, sid) >= 1);
                    // generatePreload 自己的 ticket 會留到 hooks 釋放，所以這一項必定成立；production ticket 的範圍與等級由上面的 ticketsCoverThePreloadAreaAtFull 核對。
                    witness.put("everyPreloadChunkFull", area.stream().allMatch(chunk -> universe.getChunkManager().getWorldChunk(chunk.x, chunk.z) != null));
                    var calls = probe.calls();
                    witness.put("checkpointedTwiceBothWhilePending", calls.size() == 2 && calls.stream().allMatch(call -> call.observed().equals("FOUND PENDING")));
                    // 電路複製 spec 3.9、D-7：第一次寫入那一段的 checkpoint 涵蓋外框 11×11×11（local −2..8）的 chunk，tier 7 也一樣（複製的格和投影一起存下）。
                    witness.put("checkpointCoversTheOuterRangeChunks", calls.stream().allMatch(call -> call.chunks().equals(outerChunks(frame))));
                    witness.put("windowDamageRepairedBeforeComplete", capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), "已修復 1 格",
                            sid.toString()).size() == 1 && universe.getBlockState(damaged).isOf(ModBlocks.ADAPTIVE_ALLOY));
                    witness.put("everyCellIsTheSpecTarget", M5GameTestSupport.projectionMismatches(universe, frame, false).isEmpty());
                    var complete = authorities.projection(chamber, id);
                    witness.put("completeAtTheOriginSite", complete.value().filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE
                            && entry.role() == DimensionRole.OVERWORLD && entry.controllerPos().equals(frame.controllerPos())
                            && entry.outwardFacing() == frame.outwardFacing()).isPresent());
                    var key = universe.getRegistryKey();
                    witness.put("invariantProtectedInteriorNot", ProjectionProtectionIndex.protectedCell(server, key, damaged)
                            && !ProjectionProtectionIndex.protectedCell(server, key, local(frame, 3, 3, 3)));
                    witness.put("controllerRecognized", ProjectionProtectionIndex.projectionControllerAt(server, key, frame.controllerPos()));
                    witness.put("oneReadyInfo", prepared(capture, sid).size() == 1);
                    witness.put("noWarnOrError", M5GameTestSupport.noWarnOrError(capture, sid) && M5GameTestSupport.collapseFlowNeverWarned(capture, sid));
                    witness.put("quietArrivalNotRecorded", capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), "投影艙第一次出現", sid.toString()).isEmpty());
                    var record = journal.flushedRecords().get(sid);
                    witness.put("readyCommittedOnce", record != null && record.state() == SessionState.PASSAGE_READY
                            && record.collapse().passageExpiresAtGameTime() == record.collapse().passageOpenedAtGameTime() + 1200
                            && passageOpened(capture, sid) == 1);
                    witness.put("openedMessageToTheParticipantInside", M5GameTestSupport.overlayKeys(origin.connection).contains(CollapseService.MESSAGE_PASSAGE_OPENED));
                    // 電路複製 D-7（比照 V09 的 outerChunks／bodyChunks）：只在這次的模板位置讓外框範圍多涵蓋 chunk 時，上面的 checkpointCoversTheOuterRangeChunks 才分得出照 7 還是照 11。
                    LOGGER.info("M5_PREPARE_NEW tickets={} area={} waited={} checkpoints={} cleared={} outerChunks={} volumeChunks={} outerDiffersFromVolume={}", tickets.size(),
                            area.size(), preloadWaitedTicks(capture, sid), calls, cleared[0], outerChunks(frame), volumeChunks(frame), !outerChunks(frame).equals(volumeChunks(frame)));
                    witness.put("passableMembraneWhenReady", M5GameTestSupport.doorPassable(world, frame));
                    at(context, ready + 5, hooks, () -> {
                        witness.put("holdsTheTicketWhileReady", prepared(capture, sid).size() == 1 && probe.calls().size() == 2
                                && M5GameTestSupport.destinationTickets(universe, sid).keySet().equals(area)
                                && M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY"));
                        witness.put("passableMembraneHeld", M5GameTestSupport.doorPassable(world, frame));
                        // 收尾：終局 API 移除 record；下一個 tick 塌縮流程釋放目的世界的 ticket（完成條件）。
                        releaseThenComplete(context, hooks, witness, "PREPARE 的目的宇宙側：" + witness + " tickets=" + tickets.keySet() + " area=" + area
                                + " checkpoints=" + probe.calls(), 20, () -> M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                    });
                }, () -> "沒有準備完成：tickets=" + M5GameTestSupport.destinationTickets(universe, sid).size() + " checkpoints=" + probe.calls()
                        + " witness=" + witness, hooks);
            }, () -> "RESOLVE 之後沒有進入 PREPARE：record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }

    /**
     * F4b-2（spec §7.3「PREPARE 進行到一半時閘門不再成立」、§7.1；plan Step 1 第 13 組的 ticket 與 WAITING）：收據有兩位原參與者 P、B（都已返還、在艙外），P 由艙外
     * 進入觸發塌縮。進入 PREPARE、預載還沒完成時，B 進艙（PREPARE 期間閘門不看邊緣，F4b-2 fix round 1，quality Q-M2），同一個 tick 斷電 → 下一個 tick 閘門失效：
     * 釋放目的世界的 ticket、退回 WAITING（INFO），record 仍是 COLLAPSING。恢復供電之後 P、B 都一直在艙內，沒有人移動，沒有邊緣觸發，不回到 PREPARE（B 在
     * PREPARE 期間的進入不算之後的邊緣：離開 PREPARE 時邊緣觸發的快照重新記下艙內的人）；P 由艙外再進入 → 回到 PREPARE，重新加上同一份 ticket、預載完成
     * （中斷的那一段沒有完成預載，所以「預載完成」只有一則），寫完投影、準備完成。RESOLVE 只有一次（「目的地已確定」恰一則），allocation entry 恰一筆，catalog
     * 增量 1（沒有第二個宇宙）。F4b-3（plan Step 1 第 13 組的門、spec §7.3 閘門失效的第 2 步）：原艙門在進入 PREPARE 的那個 tick 套用 sealed 量子膜，斷電之後改回
     * {@code open=true}＋{@code membrane=none} 的一般開門，回到 PREPARE 時重新套用。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_prepare_power", tickLimit = 900)
    public void prepare_power_loss_releases_the_destination_ticket_and_an_entry_edge_resumes_it(TestContext context) {
        begin(context, "prepare_power_loss_releases_the_destination_ticket_and_an_entry_edge_resumes_it");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        ConnectedGameTestPlayer second;
        try {
            second = new ConnectedGameTestPlayer(context.getWorld());
            hooks.add(second::close);
            second.player().setNoGravity(true);
            moveOutside(second.player(), frame);
        } catch (RuntimeException failure) { throw asTestFailure(context, "fixture", failure); }
        var b = second.player();
        collapsedToUniverse(context, origin, hooks, List.of(b.getUuid()), (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var area = M5GameTestSupport.preloadArea(frame);
            whenTicks(context, resolved + 1, 20, () -> !M5GameTestSupport.destinationTickets(universe, sid).isEmpty(), ticketed -> {
                witness.put("preparingWithTheTickets", entered(capture, sid) == 1 && M5GameTestSupport.destinationTickets(universe, sid).keySet().equals(area));
                witness.put("cutBeforeThePreloadCompleted", preloaded(capture, sid).isEmpty());
                // F4b-3（plan Step 1 第 13 組的門）：進入 PREPARE 的那個 tick 已套用 sealed 量子膜。
                witness.put("sealedWhilePreparing", M5GameTestSupport.doorSealed(context.getWorld(), frame));
                // PREPARE 進行到一半時 B 進艙，同一個 tick 斷電。
                moveInside(b, frame);
                context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
                at(context, ticketed + 1, hooks, () -> {
                    witness.put("ticketReleasedOnPowerLoss", M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                    // F4b-3（spec §7.3 閘門失效的第 2 步）：門由 sealed 量子膜改回 open=true＋membrane=none 的一般開門。
                    witness.put("plainOpenAfterThePowerLoss", doorAll(context.getWorld(), frame, true, MembraneState.NONE));
                    witness.put("backToWaitingWithOneInfo", capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), "退回 WAITING",
                            "已釋放目的世界的 ticket", sid.toString()).size() == 1);
                    var record = journal.flushedRecords().get(sid);
                    witness.put("stillCollapsing", record != null && record.state() == SessionState.COLLAPSING && record.equals(journal.records().get(sid)));
                    context.setBlockState(DormantOrigin.POWER, Blocks.REDSTONE_BLOCK);
                });
                at(context, ticketed + 5, hooks, () -> {
                    witness.put("noReentryWithoutAnEntryEdge", M5GameTestSupport.destinationTickets(universe, sid).isEmpty() && entered(capture, sid) == 1);
                    moveOutside(p, frame);
                });
                at(context, ticketed + 6, hooks, () -> moveInside(p, frame));
                // 回到 PREPARE 的那個 tick 重新套用 sealed（F5-1 起準備完成的同一個 tick 就提交 PASSAGE_READY、門改為 passable，所以在準備完成之前看）。
                whenTicks(context, ticketed + 7, 400, () -> entered(capture, sid) == 2, reentered -> {
                    witness.put("sealedAgainAfterTheEdge", M5GameTestSupport.doorSealed(context.getWorld(), frame));
                    // CI 49531353874：中斷（cutBeforeThePreloadCompleted）與重新 sealed 都見證之後才同步產生預載範圍。提早產生可能讓重新進入 PREPARE 的同一個 tick
                    // 就準備完成、門改成 passable，sealedAgainAfterTheEdge 會偶發失敗（偶發修正片一席審查 I-1）。之後 400 tick 的等待不含非同步產生地形的時間。
                    M5GameTestSupport.generatePreload(universe, frame, hooks);
                }, () -> "邊緣觸發之後沒有回到 PREPARE：entered=" + entered(capture, sid), hooks);
                whenTicks(context, ticketed + 7, 400, () -> entered(capture, sid) == 2 && prepared(capture, sid).size() == 1, resumed -> {
                    witness.put("resumedWithTheSameTickets", M5GameTestSupport.destinationTickets(universe, sid).keySet().equals(area));
                    witness.put("onePreloadCompletedAfterTheEdge", preloaded(capture, sid).size() == 1);
                    witness.put("projectedAfterTheEdge", M5GameTestSupport.projectionMismatches(universe, frame, false).isEmpty()
                            && CollapseAuthorities.get(server).projection(chamber, id).value().filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE).isPresent());
                    witness.put("resolvedOnlyOnce", capture.matching(Level.INFO, "目的地已確定", sid.toString()).size() == 1);
                    witness.put("oneAllocationEntry", allocationEntries(server, id) == 1);
                    releaseThenComplete(context, hooks, witness, "PREPARE 中斷電：" + witness, 20, () -> M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                }, () -> "邊緣觸發之後沒有回到 PREPARE：record=" + M5GameTestSupport.state(journal, sid) + " entered=" + entered(capture, sid)
                        + " witness=" + witness, hooks);
            }, () -> "RESOLVE 之後沒有進入 PREPARE：record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }

    /**
     * F4b-2（spec §9.2「之後（COMPLETE；EXISTING 再次造訪）」、§6.5；補充第 5 點）：D1（DORMANT NEW）把原艙投影到宇宙 U，準備完成（COMPLETE）。之後在 U 的
     * 投影艙 interior 放一塊石頭（玩家的修改，interior 不受保護），以授權寫入把一格 shell 損壞成 AIR、把 25 格門關上（COMPLETE 的不變量 cell 受保護），再以
     * 終局 API 移除 D1。同一座原艙寫入選中 EXISTING U 的 D2，P 由艙外進入 → RESOLVE 只重驗 → PREPARE：ledger 已有本艙在 U 的 COMPLETE，PENDING 的寫入回
     * ALREADY_COMPLETE（site 已驗證）→ 修復：只寫 26 格不變量 cell（1 格 shell＋25 格門，門回到開啟），interior 的石頭保留；不寫 ledger（projection 檔的
     * bytes 不變），準備完成（INFO 記 REPAIR）。F5-1（F4b-2 spec S-M2）起修復寫了方塊，READY 之前要有一次原生存檔 checkpoint：checkpoint 恰一次、當下 D2 仍是
     * COLLAPSING，之後才提交 PASSAGE_READY（F4b-2 時修復不做 checkpoint）。D2 沒有任何 WARN／ERROR。catalog 增量 1（只有 D1 的 U）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_prepare_revisit", tickLimit = 1400)
    public void existing_revisit_repairs_only_the_invariant_cells_and_keeps_the_interior(TestContext context) {
        begin(context, "existing_revisit_repairs_only_the_invariant_cells_and_keeps_the_interior");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var data = server.getSavePath(WorldSavePath.ROOT).resolve("data");
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid1, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var authorities = CollapseAuthorities.get(server);
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            whenTicks(context, resolved + 1, PREPARE_WAIT_TICKS, () -> !prepared(capture, sid1).isEmpty(), first -> {
                var stone = local(frame, 2, 1, 2); var hole = local(frame, 0, 3, 3);
                universe.setBlockState(stone, Blocks.STONE.getDefaultState());
                witness.put("interiorChangeAllowed", universe.getBlockState(stone).isOf(Blocks.STONE));
                witness.put("invariantCellProtected", !ChamberProtectionService.get().mayMutate(universe, hole));
                ChamberProtectionService.get().authorizedMutation(() -> {
                    universe.setBlockState(hole, Blocks.AIR.getDefaultState());
                    for (var cell : M5GameTestSupport.door(frame)) universe.setBlockState(cell, QuantumBulkheadBlock.withOpen(universe.getBlockState(cell), false));
                });
                cleanupFixtures(server, List.of(sid1));
                moveOutside(p, frame);
                var ledgerBefore = bytes(data, ProjectionLedger.FILE_NAME);
                var second = origin.own(M5GameTestSupport.existingReceipt(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()),
                        Map.of(p.getUuid(), true), id));
                var sid2 = second.sessionUuid();
                var probe = M5GameTestSupport.installChunkCheckpointProbe(context, universe.getRegistryKey(), 0, call -> M5GameTestSupport.state(journal, sid2), hooks);
                at(context, first + 1, hooks, () -> moveInside(p, frame));
                whenTicks(context, first + 2, 400, () -> !prepared(capture, sid2).isEmpty(), revisited -> {
                    witness.put("invariantCellsRepairedDoorOpen", M5GameTestSupport.projectionMismatches(universe, frame, true).isEmpty()
                            && doorAll(universe, frame, true, MembraneState.NONE));
                    witness.put("interiorKept", universe.getBlockState(stone).isOf(Blocks.STONE));
                    witness.put("repairWroteOnlyTheDamagedInvariantCells", prepared(capture, sid2).getFirst().message().contains("投影=REPAIR（寫入 26 格）"));
                    witness.put("ledgerUntouched", Arrays.equals(ledgerBefore, bytes(data, ProjectionLedger.FILE_NAME)));
                    witness.put("oneCheckpointBeforeTheReady", probe.calls().size() == 1 && probe.calls().getFirst().observed().equals("COLLAPSING")
                            && probe.calls().getFirst().chunks().equals(volumeChunks(frame)) && M5GameTestSupport.state(journal, sid2).equals("PASSAGE_READY"));
                    witness.put("completeKept", authorities.projection(chamber, id).value().filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE
                            && entry.controllerPos().equals(frame.controllerPos()) && entry.outwardFacing() == frame.outwardFacing()).isPresent());
                    witness.put("noWarnOrError", M5GameTestSupport.noWarnOrError(capture, sid2));
                    LOGGER.info("M5_PREPARE_REVISIT ready={}", prepared(capture, sid2).getFirst().message());
                    releaseThenComplete(context, hooks, witness, "EXISTING 再次造訪：" + witness, 20, () -> M5GameTestSupport.destinationTickets(universe, sid2).isEmpty());
                }, () -> "D2 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid2) + " witness=" + witness, hooks);
            }, () -> "D1 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid1), hooks);
        });
    }

    /**
     * F5-1 fix round 1（quality Q-m1；F4b-2 spec S-M2 跨 PREPARE 段落的版本）：同 {@code existing_revisit_repairs_only_the_invariant_cells_and_keeps_the_interior} 的前段（D1 把原艙投影到
     * 宇宙 U、準備完成之後，以授權寫入損壞一格 shell、關上 25 格門，再以終局 API 移除 D1；D2 選中 EXISTING U）。
     * <ul>
     * <li>第一段 PREPARE：修復寫了 26 格；第一次原生存檔 checkpoint 存檔之前（checkpoint 探針）再把那格 shell 改成 AIR，checkpoint 之後的再驗修復它（INFO「已修復 1 格」），還沒準備完成
     *     （checkpoint 存下的是損壞的那一格）。下一個 tick 斷電：閘門失效、退回 WAITING，這一段的修復沒有 checkpoint 涵蓋。</li>
     * <li>恢復供電、P 由艙外再進入 → 第二段 PREPARE：修復一格都沒有寫，但這個 session 之前寫過的方塊還沒有 checkpoint，所以 READY 之前先做一次 checkpoint（當下 D2 仍是 COLLAPSING），
     *     之後才提交 PASSAGE_READY（修正之前這一段直接提交，沒有 checkpoint）。</li>
     * </ul>
     * D2 沒有 WARN／ERROR。catalog 增量 1（只有 D1 的 U）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_prepare_revisit_interrupted", tickLimit = 1700)
    public void existing_revisit_checkpoints_a_repair_interrupted_before_its_checkpoint(TestContext context) {
        begin(context, "existing_revisit_checkpoints_a_repair_interrupted_before_its_checkpoint");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid1, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            whenTicks(context, resolved + 1, PREPARE_WAIT_TICKS, () -> !prepared(capture, sid1).isEmpty(), first -> {
                var hole = local(frame, 0, 3, 3);
                ChamberProtectionService.get().authorizedMutation(() -> {
                    universe.setBlockState(hole, Blocks.AIR.getDefaultState());
                    for (var cell : M5GameTestSupport.door(frame)) universe.setBlockState(cell, QuantumBulkheadBlock.withOpen(universe.getBlockState(cell), false));
                });
                cleanupFixtures(server, List.of(sid1));
                moveOutside(p, frame);
                var second = origin.own(M5GameTestSupport.existingReceipt(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()),
                        Map.of(p.getUuid(), true), id));
                var sid2 = second.sessionUuid();
                // 第一次 checkpoint 存檔之前把那格 shell 再改成 AIR（checkpoint 存下損壞的狀態，之後的再驗修復它）；之後的 checkpoint 不改動。
                var probe = M5GameTestSupport.installChunkCheckpointProbe(context, universe.getRegistryKey(), 0, call -> {
                    if (call == 0) ChamberProtectionService.get().authorizedMutation(() -> universe.setBlockState(hole, Blocks.AIR.getDefaultState()));
                    return M5GameTestSupport.state(journal, sid2);
                }, hooks);
                at(context, first + 1, hooks, () -> moveInside(p, frame));
                whenTicks(context, first + 2, 400, () -> probe.calls().size() == 1, checkpointed -> {
                    witness.put("firstSegmentRepairedAfterItsCheckpoint", repairedInfos(capture, sid2) == 1 && prepared(capture, sid2).isEmpty()
                            && M5GameTestSupport.state(journal, sid2).equals("COLLAPSING"));
                    // 這個 tick 的推導就看到斷電：閘門失效，這一段的修復沒有 checkpoint 涵蓋。
                    context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
                    at(context, checkpointed + 1, hooks, () -> {
                        witness.put("backToWaitingWithoutACleanCheckpoint", capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), "退回 WAITING",
                                sid2.toString()).size() == 1 && probe.calls().size() == 1 && prepared(capture, sid2).isEmpty());
                        context.setBlockState(DormantOrigin.POWER, Blocks.REDSTONE_BLOCK);
                        moveOutside(p, frame);
                    });
                    at(context, checkpointed + 3, hooks, () -> moveInside(p, frame));
                    whenTicks(context, checkpointed + 4, 400, () -> !prepared(capture, sid2).isEmpty(), done -> {
                        var calls = probe.calls();
                        witness.put("secondSegmentRepairedNothing", entered(capture, sid2) == 2
                                && prepared(capture, sid2).getFirst().message().contains("投影=REPAIR（寫入 0 格）"));
                        witness.put("checkpointBeforeTheReadyInTheSecondSegment", calls.size() == 2 && calls.get(1).observed().equals("COLLAPSING")
                                && calls.get(1).chunks().equals(volumeChunks(frame)) && M5GameTestSupport.state(journal, sid2).equals("PASSAGE_READY"));
                        witness.put("invariantCellsAreTheTarget", M5GameTestSupport.projectionMismatches(universe, frame, true).isEmpty());
                        witness.put("noWarnOrError", M5GameTestSupport.noWarnOrError(capture, sid2));
                        LOGGER.info("M5_PREPARE_REVISIT_INTERRUPTED checkpointed={} done={} checkpoints={}", checkpointed, done, calls);
                        releaseThenComplete(context, hooks, witness, "修復之後、checkpoint 之前中斷的 EXISTING 再次造訪：" + witness + " checkpoints=" + calls, 20,
                                () -> M5GameTestSupport.destinationTickets(universe, sid2).isEmpty());
                    }, () -> "第二段 PREPARE 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid2) + " checkpoints=" + probe.calls() + " witness=" + witness, hooks);
                }, () -> "D2 沒有做第一次 checkpoint：record=" + M5GameTestSupport.state(journal, sid2) + " checkpoints=" + probe.calls(), hooks);
            }, () -> "D1 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid1), hooks);
        });
    }

    /**
     * F4b-2（spec §9.2 的既有 entity、§9.1；plan Step 1 第 6 組的流程）：RESOLVE 之後、進入 PREPARE 之前，fixture 先造「上次出現過、還沒完成」：這座艙在宇宙 U 的
     * PENDING 已確認並登記，投影 Controller 已在（M8 T12A：第一次出現不再等玩家，等人只剩重做與修復，spec 修訂 R-1 第 9 點）。一位（創造模式、不受重力的）玩家 Q 站進
     * 投影 volume。重做的第一次寫入每個 tick 都被 Q 擋住：一格都不寫（Controller 的 block entity 一直是 fixture 放的那一個；重做一定會換掉它），也不移動 Q；PENDING 已確認。
     * 進入 PREPARE 到 WARN 記下為止，預載範圍的 entity storage 也被保留（{@code holdEntityStorage}）：重做不等 entity storage（spec 修訂 R-1 第 9 點），所以 WARN 點名的仍是 Q。
     * 從進入 PREPARE 起超過 600 ticks 時記一則 WARN（帶 session，寫明玩家擋住寫入與 Q），之前沒有；Q 再擋 5 個 tick 也不再記（去重）。Q 離開 volume 之後寫入、checkpoint、
     * COMPLETE，準備完成，WARN 仍只有一則。Q 從頭到尾活著（重做不致死）。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_prepare_blocked", tickLimit = 1500)
    public void prepare_waits_for_a_player_in_the_destination_volume_and_warns_once_after_six_hundred_ticks(TestContext context) {
        begin(context, "prepare_waits_for_a_player_in_the_destination_volume_and_warns_once_after_six_hundred_ticks");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            // M8 T12A：上次出現過、還沒完成——PENDING 已確認並登記，再放好 Controller，記下它的 block entity。這一次是重做：不致死，有人就等。強制載入讓 Controller 不會卸載重讀。
            M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            var pending = CollapseAuthorities.get(server).writeProjection(new ProjectionLedger.Entry(chamber, id, DimensionRole.OVERWORLD, frame.controllerPos(),
                    frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
            ProjectionProtectionIndex.get(server).confirmed(pending);
            universe.setBlockState(frame.controllerPos(), ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, frame.outwardFacing()));
            var placed = M5GameTestSupport.controller(universe, frame);
            if (!pending.succeeded() || placed == null) {
                hooks.release(); context.assertTrue(false, "M5_T12A_FIXTURE：PENDING 已確認、Controller 已在：" + pending.status() + " " + placed); return;
            }
            var connection = new ConnectedGameTestPlayer(context.getWorld());
            hooks.add(connection::close);
            var q = connection.player();
            q.changeGameMode(GameMode.CREATIVE); q.setNoGravity(true);
            standAt(q, universe, frame, 3.5, 1, 3.5);
            var qAt = q.getPos();
            // M8 T12A：到 WARN 記下為止也保留預載範圍的 entity storage。重做若也等 entity storage，WARN 會寫成它，不是 Q。
            var hold = M5GameTestSupport.holdEntityStorage(context, universe, M5GameTestSupport.preloadArea(frame), hooks);
            whenTicks(context, resolved + 1, 20, () -> entered(capture, sid) == 1, enteredAt -> {
                at(context, enteredAt + 590, hooks, () -> witness.put("noWarnBeforeSixHundredTicks", prepareWaitWarnings(capture, sid).isEmpty()
                        && prepared(capture, sid).isEmpty()));
                whenTicks(context, enteredAt + 595, 30, () -> prepareWaitWarnings(capture, sid).size() == 1, warned -> {
                    var warning = prepareWaitWarnings(capture, sid).getFirst().message();
                    witness.put("warnNamesTheBlockingPlayer", warning.contains("玩家") && warning.contains(q.getUuid().toString()));
                    witness.put("nothingWrittenWhileBlocked", M5GameTestSupport.controller(universe, frame) == placed);
                    witness.put("pendingConfirmed", CollapseAuthorities.get(server).projection(chamber, id).value()
                            .filter(entry -> entry.status() == ProjectionLedger.Entry.Status.PENDING).isPresent());
                    witness.put("playerNotMoved", q.getServerWorld() == universe && q.getPos().equals(qAt));
                    witness.put("neverKilledOnRedo", q.isAlive());
                    // 放開 entity storage 的保留，Q 仍擋著：重做若會致死，放開之後那次被 Q 擋住的寫入就會殺了他。
                    hold.release();
                    // Q 再擋 5 個 tick：WARN 仍只有一則（去重），之後才離開 volume。
                    at(context, warned + 5, hooks, () -> {
                        witness.put("stillOneWarnWhileBlocked", prepareWaitWarnings(capture, sid).size() == 1 && prepared(capture, sid).isEmpty()
                                && M5GameTestSupport.controller(universe, frame) == placed);
                        standAt(q, universe, frame, 3.5, 1, -4.5);
                    });
                    whenTicks(context, warned + 6, 300, () -> !prepared(capture, sid).isEmpty(), ready -> {
                        witness.put("writtenAfterQLeft", M5GameTestSupport.projectionMismatches(universe, frame, false).isEmpty());
                        witness.put("warnedOnlyOnce", prepareWaitWarnings(capture, sid).size() == 1);
                        witness.merge("neverKilledOnRedo", q.isAlive(), Boolean::logicalAnd);
                        LOGGER.info("M5_PREPARE_BLOCKED warned={} ready={} hold={} warning={}", warned - enteredAt, ready - enteredAt, hold.hits(), warning);
                        releaseThenComplete(context, hooks, witness, "玩家擋住投影寫入：" + witness, 20, () -> M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                    }, () -> "Q 離開之後沒有準備完成：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
                }, () -> "等待超過 600 ticks 沒有記 WARN：witness=" + witness, hooks);
            }, () -> "RESOLVE 之後沒有進入 PREPARE：record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }

    /**
     * F4b-2（spec §6.5 的實體交叉檢查；plan Step 1 第 3 組）：RESOLVE 之後、PREPARE 之前，宇宙 U 的投影 Controller 位置已經有一座 Controller（例如 ledger 遺失，
     * 或玩家在動態宇宙自行搭建），interior 另有一塊石頭；projection ledger 沒有這座艙在 U 的 entry。PREPARE 預載完成之後：PROJECTION_CONFLICT（永久，ERROR
     * 「需要管理員處理」一則），不寫 PENDING（ledger 的檔案 bytes 不變），不清 interior（石頭還在），不進 ProjectionWriter；測試核 343 格前後無淨變更，既有 Controller 的同一 BE、身分與 NBT 不被覆寫；
     * 目的世界與來源的 ticket 都已釋放。永久原因：P 再次由艙外進入也不重試。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_prepare_cross_check", tickLimit = 900)
    public void prepare_seals_a_conflict_when_the_destination_already_has_a_controller_without_a_ledger_entry(TestContext context) {
        begin(context, "prepare_seals_a_conflict_when_the_destination_already_has_a_controller_without_a_ledger_entry");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var data = server.getSavePath(WorldSavePath.ROOT).resolve("data");
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            var stone = local(frame, 2, 1, 2);
            universe.setBlockState(frame.controllerPos(), ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, frame.outwardFacing()));
            universe.setBlockState(stone, Blocks.STONE.getDefaultState());
            var volumeBefore=cells(universe,frame);
            var controllerBefore=Objects.requireNonNull(M5GameTestSupport.controller(universe,frame),"fixture Controller block entity");
            var chamberBefore=controllerBefore.chamberUuid();
            var nbtBefore=controllerBefore.createNbtWithIdentifyingData(server.getRegistryManager());
            var ledgerBefore = bytes(data, ProjectionLedger.FILE_NAME);
            LOGGER.info("M5_PROJECTION_PREIMAGE kind=controller stage=before sid={} universe={} frame={} facing={} count={} chamber={} nbt={} ledgerSha256={} cells={}",
                    sid,id,frame.controllerPos().toShortString(),frame.outwardFacing(),volumeBefore.size(),chamberBefore,nbtBefore,
                    com.google.common.hash.Hashing.sha256().hashBytes(ledgerBefore),volumeBefore);
            whenTicks(context, resolved + 1, 400, () -> sealedWith(journal, sid, SealedReason.PROJECTION_CONFLICT), sealed -> {
                witness.put("noPendingWritten", CollapseAuthorities.get(server).projection(chamber, id).status() == CollapseAuthorities.Lookup.Status.ABSENT
                        && Arrays.equals(ledgerBefore, bytes(data, ProjectionLedger.FILE_NAME)));
                witness.put("interiorNotCleared", universe.getBlockState(stone).isOf(Blocks.STONE));
                var volumeAfter=cells(universe,frame);
                var controllerAfter=M5GameTestSupport.controller(universe,frame);
                // 只證無淨方塊變更；Controller衝突在writer前早退的code-truth另列。
                witness.put("noProjectionBlocks",volumeBefore.size()==343 && volumeBefore.equals(volumeAfter));
                witness.put("sameControllerBlockEntity",controllerAfter==controllerBefore && !controllerBefore.isRemoved());
                witness.put("controllerIdentityUnchanged",controllerAfter!=null && Objects.equals(chamberBefore,controllerAfter.chamberUuid()));
                witness.put("controllerNbtUnchanged",controllerAfter!=null && nbtBefore.equals(controllerAfter.createNbtWithIdentifyingData(server.getRegistryManager())));
                LOGGER.info("M5_PROJECTION_PREIMAGE kind=controller stage=after sid={} universe={} frame={} facing={} count={} sameInstance={} removed={} chamber={} nbt={} netUnchanged={} cells={}",
                        sid,id,frame.controllerPos().toShortString(),frame.outwardFacing(),volumeAfter.size(),controllerAfter==controllerBefore,
                        controllerBefore.isRemoved(),controllerAfter==null?null:controllerAfter.chamberUuid(),
                        controllerAfter==null?null:controllerAfter.createNbtWithIdentifyingData(server.getRegistryManager()),volumeBefore.equals(volumeAfter),volumeAfter);
                witness.put("existingControllerKept", universe.getBlockState(frame.controllerPos()).isOf(ModBlocks.CHAMBER_CONTROLLER));
                var errors = capture.matching(Level.ERROR, sid.toString());
                witness.put("onePermanentAdminError", errors.size() == 1 && errors.getFirst().message().contains("SEALED(PROJECTION_CONFLICT)")
                        && errors.getFirst().message().contains("需要管理員處理") && errors.getFirst().message().contains("實體交叉檢查"));
                witness.put("ticketsReleased", M5GameTestSupport.destinationTickets(universe, sid).isEmpty() && !M4CandidateTestAccess.sourceTicketHeld(sid));
                moveOutside(p, frame);
                at(context, sealed + 2, hooks, () -> moveInside(p, frame));
                at(context, sealed + 5, hooks, () -> {
                    witness.put("permanentNeverRetried", sealedWith(journal, sid, SealedReason.PROJECTION_CONFLICT)
                            && capture.matching(Level.INFO, "SEALED 重試", sid.toString()).isEmpty() && capture.matching(Level.ERROR, sid.toString()).size() == 1);
                    releaseThenComplete(context, hooks, witness, "§6.5 的實體交叉檢查：" + witness, 20, () -> true);
                });
            }, () -> "沒有進 SEALED(PROJECTION_CONFLICT)：record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }

    /**
     * F4b-2（spec §9.2 的衝突；plan Step 1 第 7 組的「投影衝突 → PROJECTION_CONFLICT」）：RESOLVE 之後、PREPARE 之前，另一座艙（隨機的 chamber UUID）在宇宙 U
     * 已有一座 COMPLETE 投影，位置沿原艙的寬度方向偏 3 格，所以兩個 7×7×7 相交，但本艙的 Controller 位置沒有 Controller（不經 §6.5 的交叉檢查）。fixture 只經
     * 權威與索引寫入那座投影（checked PENDING→COMPLETE 並登記），不寫方塊。PREPARE 預載完成之後：PROJECTION_CONFLICT（永久，ERROR 帶那座投影的 chamber），
     * 不寫本艙的 PENDING、不覆寫（本艙的 volume 沒有任何投影方塊）。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_prepare_overlap", tickLimit = 900)
    public void prepare_seals_a_conflict_when_another_chamber_completed_an_overlapping_projection(TestContext context) {
        begin(context, "prepare_seals_a_conflict_when_another_chamber_completed_an_overlapping_projection");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var authorities = CollapseAuthorities.get(server);
            var index = ProjectionProtectionIndex.get(server);
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            var other = new ChamberFrame(frame.controllerPos().offset(frame.outwardFacing().rotateYCounterclockwise(), 3), frame.outwardFacing());
            var otherChamber = UUID.randomUUID();
            var pending = authorities.writeProjection(new ProjectionLedger.Entry(otherChamber, id, DimensionRole.OVERWORLD, other.controllerPos(),
                    other.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
            index.confirmed(pending);
            var complete = authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE));
            index.confirmed(complete);
            witness.put("fixtureOverlapsAnotherCompleteProjection", complete.status() == CollapseAuthorities.WriteResult.Status.WRITTEN
                    && ChamberGeometry.bounds(other).intersects(ChamberGeometry.bounds(frame)));
            whenTicks(context, resolved + 1, 400, () -> sealedWith(journal, sid, SealedReason.PROJECTION_CONFLICT), sealed -> {
                witness.put("noPendingForThisChamber", authorities.projection(chamber, id).status() == CollapseAuthorities.Lookup.Status.ABSENT);
                witness.put("notOverwritten", !universe.getBlockState(frame.controllerPos()).isOf(ModBlocks.CHAMBER_CONTROLLER)
                        && M5GameTestSupport.projectionMismatches(universe, frame, true).size() == 218);
                var errors = capture.matching(Level.ERROR, sid.toString());
                witness.put("onePermanentErrorNamingTheOtherProjection", errors.size() == 1 && errors.getFirst().message().contains("SEALED(PROJECTION_CONFLICT)")
                        && errors.getFirst().message().contains(otherChamber.toString()));
                witness.put("ticketsReleased", M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                releaseThenComplete(context, hooks, witness, "§9.2 的衝突：" + witness + " matchedShell=" + matchedShellCells(universe, frame), 20, () -> true);
            }, () -> "沒有進 SEALED(PROJECTION_CONFLICT)：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
        });
    }

    /**
     * F4b-2（spec §6「既有紀錄的驗證」、§6.5；plan Step 1 第 4 組）：projection ledger 已有本艙在宇宙 U 的 COMPLETE entry，但 ControllerPos 高了一格（不是本 session
     * 的來源艙）。{@code projection()} 只看 key，找得到這筆 COMPLETE；PREPARE 不直接拿它走修復，一律先以 {@code writeProjection(PENDING)} 驗證 site → 不符：
     * AUTHORITY_CORRUPT（永久），不寫任何投影方塊（本艙的位置沒有 Controller），ledger 不改寫。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_prepare_site", tickLimit = 900)
    public void prepare_validates_the_site_of_an_existing_complete_entry_before_repairing(TestContext context) {
        begin(context, "prepare_validates_the_site_of_an_existing_complete_entry_before_repairing");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var data = server.getSavePath(WorldSavePath.ROOT).resolve("data");
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var authorities = CollapseAuthorities.get(server);
            var index = ProjectionProtectionIndex.get(server);
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            var moved = new ProjectionLedger.Entry(chamber, id, DimensionRole.OVERWORLD, frame.controllerPos().up(), frame.outwardFacing(),
                    ProjectionLedger.Entry.Status.PENDING);
            var pending = authorities.writeProjection(moved);
            index.confirmed(pending);
            var complete = authorities.writeProjection(moved.withStatus(ProjectionLedger.Entry.Status.COMPLETE));
            index.confirmed(complete);
            witness.put("fixtureCompleteAtAnotherSite", complete.status() == CollapseAuthorities.WriteResult.Status.WRITTEN
                    && authorities.projection(chamber, id).value().filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE).isPresent());
            var ledgerBefore = bytes(data, ProjectionLedger.FILE_NAME);
            whenTicks(context, resolved + 1, 400, () -> sealedWith(journal, sid, SealedReason.AUTHORITY_CORRUPT), sealed -> {
                witness.put("nothingRepairedAtThisSite", !universe.getBlockState(frame.controllerPos()).isOf(ModBlocks.CHAMBER_CONTROLLER)
                        && M5GameTestSupport.projectionMismatches(universe, frame, true).size() == 218);
                witness.put("ledgerNotRewritten", Arrays.equals(ledgerBefore, bytes(data, ProjectionLedger.FILE_NAME))
                        && authorities.projection(chamber, id).value().equals(Optional.of(moved.withStatus(ProjectionLedger.Entry.Status.COMPLETE))));
                var errors = capture.matching(Level.ERROR, sid.toString());
                witness.put("onePermanentErrorAboutTheSite", errors.size() == 1 && errors.getFirst().message().contains("SEALED(AUTHORITY_CORRUPT)")
                        && errors.getFirst().message().contains("ControllerPos"));
                witness.put("ticketsReleased", M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                releaseThenComplete(context, hooks, witness, "既有 entry 的 site 驗證：" + witness + " matchedShell=" + matchedShellCells(universe, frame), 20, () -> true);
            }, () -> "沒有進 SEALED(AUTHORITY_CORRUPT)：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
        });
    }

    /**
     * F4b-2（spec §6.5、§9.3 的退化、§6；plan Step 1 第 2 組「COMPLETE 之後刪除 projection ledger → 不重寫 interior」與第 5 組「退化時進 SEALED」的流程；補充第 5 點）：
     * D1（DORMANT NEW）把原艙投影到宇宙 U，準備完成（COMPLETE）；在投影艙 interior 放一塊石頭，以授權寫入把一格 shell 損壞成 AIR，以終局 API 移除 D1。之後在
     * 執行期間刪除 projection ledger 檔（journal 已是 schema 4）：下一次 checked 寫入（這裡是另一座艙在 U 的 PENDING）在前置檢查發現檔案消失 → AUTHORITY_CORRUPT、
     * 權威不健康、不重建檔案，投影保護索引退化。同一座原艙選中 EXISTING U 的 D2 由 P 觸發：RESOLVE 只重驗（不看 projection ledger）→ PREPARE 先查退化 →
     * SEALED(AUTHORITY_CORRUPT)，永久，ERROR「需要管理員處理」一則；不寫任何方塊：interior 的石頭不被清掉，損壞的 shell 也不被修復；目的世界的 ticket 已釋放。
     * 最後以 testmod 的重建 hook 寫回 ledger 檔、解除遺失與退化（README 的隔離規則；batch 的順序不固定，之後的 batch 才不受影響），權威回到健康。
     * 真正重啟之後的遺失判定（初始化時 schema 4、檔案不存在）屬 F6 的重啟矩陣。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_prepare_degraded", tickLimit = 1400)
    public void deleting_the_projection_ledger_after_complete_degrades_and_seals_without_rewriting_the_interior(TestContext context) {
        begin(context, "deleting_the_projection_ledger_after_complete_degrades_and_seals_without_rewriting_the_interior");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var data = server.getSavePath(WorldSavePath.ROOT).resolve("data");
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid1, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var authorities = CollapseAuthorities.get(server);
            var index = ProjectionProtectionIndex.get(server);
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            whenTicks(context, resolved + 1, PREPARE_WAIT_TICKS, () -> !prepared(capture, sid1).isEmpty(), first -> {
                var stone = local(frame, 2, 1, 2); var hole = local(frame, 0, 3, 3);
                universe.setBlockState(stone, Blocks.STONE.getDefaultState());
                ChamberProtectionService.get().authorizedMutation(() -> universe.setBlockState(hole, Blocks.AIR.getDefaultState()));
                cleanupFixtures(server, List.of(sid1));
                moveOutside(p, frame);
                var saved = bytes(data, ProjectionLedger.FILE_NAME);
                var rebuilt = new AtomicBoolean();
                // 隔離（README）：失敗路徑也要把 ledger 與權威、索引還原，之後的 batch 才不受影響（hooks 後進先出，早於 DormantOrigin 的收尾）。
                hooks.add(() -> { if (rebuilt.compareAndSet(false, true)) M5GameTestSupport.rebuildProjectionAuthority(server, saved); });
                try {
                    Files.delete(data.resolve(ProjectionLedger.FILE_NAME));
                } catch (IOException failure) { throw new IllegalStateException(failure); }
                var probe = authorities.writeProjection(new ProjectionLedger.Entry(UUID.randomUUID(), id, DimensionRole.OVERWORLD,
                        frame.controllerPos().add(64, 0, 0), frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
                witness.put("lossDetectedByTheNextCheckedWrite", probe.status() == CollapseAuthorities.WriteResult.Status.CORRUPT
                        && probe.sealedReason().equals(Optional.of(SealedReason.AUTHORITY_CORRUPT))
                        && authorities.unhealthy(CollapseAuthorities.Authority.PROJECTION_LEDGER).equals(Optional.of(SealedReason.AUTHORITY_CORRUPT)));
                witness.put("indexDegraded", index.degradation().equals(Optional.of(SealedReason.AUTHORITY_CORRUPT)));
                witness.put("ledgerNotRecreated", bytes(data, ProjectionLedger.FILE_NAME).length == 0);
                var second = origin.own(M5GameTestSupport.existingReceipt(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()),
                        Map.of(p.getUuid(), true), id));
                var sid2 = second.sessionUuid();
                at(context, first + 1, hooks, () -> moveInside(p, frame));
                whenTicks(context, first + 2, 60, () -> sealedWith(journal, sid2, SealedReason.AUTHORITY_CORRUPT), sealed -> {
                    witness.put("interiorNotRewritten", universe.getBlockState(stone).isOf(Blocks.STONE));
                    witness.put("invariantNotRepaired", universe.getBlockState(hole).isAir());
                    witness.put("neverPrepared", prepared(capture, sid2).isEmpty());
                    var errors = capture.matching(Level.ERROR, sid2.toString());
                    witness.put("onePermanentAdminError", errors.size() == 1 && errors.getFirst().message().contains("SEALED(AUTHORITY_CORRUPT)")
                            && errors.getFirst().message().contains("需要管理員處理") && errors.getFirst().message().contains("退化"));
                    witness.put("destinationTicketReleased", M5GameTestSupport.destinationTickets(universe, sid2).isEmpty());
                    M5GameTestSupport.rebuildProjectionAuthority(server, saved);
                    rebuilt.set(true);
                    witness.put("rebuiltHealthy", Arrays.equals(saved, bytes(data, ProjectionLedger.FILE_NAME))
                            && authorities.unhealthy(CollapseAuthorities.Authority.PROJECTION_LEDGER).isEmpty() && index.degradation().isEmpty());
                    releaseThenComplete(context, hooks, witness, "projection ledger 遺失之後：" + witness, 20, () -> true);
                }, () -> "D2 沒有進 SEALED(AUTHORITY_CORRUPT)：record=" + M5GameTestSupport.state(journal, sid2) + " witness=" + witness, hooks);
            }, () -> "D1 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid1), hooks);
        });
    }

    /**
     * F4b-2（spec §6 收斂規則第 2 點、§6.5；plan Step 1 第 9 組「投影方塊只在 PENDING 確認之後寫」）：PENDING 的 checked 寫入在 atomic move 之後讀回失敗（testmod 的
     * {@code CheckedNbtFileReadFaultMixin}，對 {@code quantumchamber_projections.dat} 注入一次）。roll-forward：current 保留 PENDING、權威未確認；PREPARE 進
     * SEALED(PROJECTION_FAILED)（可重試的 WARN 一則），在 writer 前返回；測試核目的 343 格前後無淨變更（normal 地形不要求全 AIR）、沒有登記到投影保護索引；目的世界的 ticket 已釋放。完成之前等
     * projection ledger 收斂（權威的退避 200 tick 之後由 helper 重寫）。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_prepare_pending_fault", tickLimit = 900)
    public void pending_write_failure_seals_without_writing_any_block(TestContext context) {
        begin(context, "pending_write_failure_seals_without_writing_any_block");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var authorities = CollapseAuthorities.get(server);
            var data=server.getSavePath(WorldSavePath.ROOT).resolve("data");
            M5GameTestSupport.forceProjectionChunks(universe,frame,hooks);
            var ledgerBeforeCapture=bytes(data,ProjectionLedger.FILE_NAME);
            var volumeBefore=cells(universe,frame);
            witness.put("preimageReadKeptLedgerBytes",Arrays.equals(ledgerBeforeCapture,bytes(data,ProjectionLedger.FILE_NAME)));
            LOGGER.info("M5_PROJECTION_PREIMAGE kind=pending stage=before sid={} universe={} frame={} facing={} count={} ledgerSha256={} cells={}",
                    sid,id,frame.controllerPos().toShortString(),frame.outwardFacing(),volumeBefore.size(),
                    com.google.common.hash.Hashing.sha256().hashBytes(ledgerBeforeCapture),volumeBefore);
            var fault = M5GameTestSupport.installCheckedReadFault(context, ProjectionLedger.FILE_NAME, 0, 1, hooks);
            whenTicks(context, resolved + 1, 400, () -> sealedWith(journal, sid, SealedReason.PROJECTION_FAILED), sealed -> {
                witness.put("pendingReadbackFaultedOnce", fault.hits() == 1);
                witness.put("ledgerUnconfirmed", authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER));
                var ledgerAfterFault=bytes(data,ProjectionLedger.FILE_NAME);
                var volumeAfter=cells(universe,frame);
                // 只證無淨方塊變更；writer未達由正式PENDING失敗早退另證。
                witness.put("noBlockWritten",volumeBefore.size()==343 && volumeBefore.equals(volumeAfter));
                witness.put("postimageReadKeptLedgerBytes",Arrays.equals(ledgerAfterFault,bytes(data,ProjectionLedger.FILE_NAME)));
                LOGGER.info("M5_PROJECTION_PREIMAGE kind=pending stage=after sid={} universe={} frame={} facing={} count={} ledgerSha256={} faultHits={} netUnchanged={} cells={}",
                        sid,id,frame.controllerPos().toShortString(),frame.outwardFacing(),volumeAfter.size(),
                        com.google.common.hash.Hashing.sha256().hashBytes(ledgerAfterFault),fault.hits(),volumeBefore.equals(volumeAfter),volumeAfter);
                witness.put("notRegistered", !ProjectionProtectionIndex.projectionControllerAt(server, universe.getRegistryKey(), frame.controllerPos()));
                witness.put("oneRetryableWarn", capture.marked(Level.WARN, CollapseService.LOG_MARKER.getName(), "SEALED(PROJECTION_FAILED)", "退避期之外",
                        sid.toString()).size() == 1 && capture.matching(Level.ERROR, sid.toString()).isEmpty());
                witness.put("ticketsReleased", M5GameTestSupport.destinationTickets(universe, sid).isEmpty() && !M4CandidateTestAccess.sourceTicketHeld(sid));
                releaseThenComplete(context, hooks, witness, "PENDING 落盤失敗：" + witness, 260, () -> true);
            }, () -> "沒有進 SEALED(PROJECTION_FAILED)：record=" + M5GameTestSupport.state(journal, sid) + " hits=" + fault.hits(), hooks);
        });
    }

    /**
     * F4b-2（spec §9.2「以上都成功，才 checked 改為 COMPLETE」、§9.2 的失敗；plan Step 1 第 2 組「checkpoint 之後才 COMPLETE」；補充第 1 點第 6 步）：第一次寫入之後，
     * 目的 chunks 的原生存檔 checkpoint 受控失敗一次（testmod 的 {@code ChunkSaveCheckpointProbeMixin}）→ SEALED(PROJECTION_FAILED)（可重試的 WARN 一則，cause 是那次
     * checkpoint 的例外）。投影方塊已寫完，但 ledger 仍是 PENDING（沒有寫 COMPLETE），索引只辨識 Controller、不保護不變量 cell；目的世界的 ticket 已釋放。
     * catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_prepare_checkpoint_fault", tickLimit = 900)
    public void checkpoint_failure_seals_before_the_projection_is_complete(TestContext context) {
        begin(context, "checkpoint_failure_seals_before_the_projection_is_complete");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var authorities = CollapseAuthorities.get(server);
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            var probe = M5GameTestSupport.installChunkCheckpointProbe(context, universe.getRegistryKey(), 1, call -> {
                var lookup = authorities.projection(chamber, id);
                return lookup.status() + lookup.value().map(entry -> " " + entry.status()).orElse("");
            }, hooks);
            whenTicks(context, resolved + 1, 400, () -> sealedWith(journal, sid, SealedReason.PROJECTION_FAILED), sealed -> {
                var calls = probe.calls();
                witness.put("checkpointFailedOnceWhilePending", calls.size() == 1 && calls.getFirst().failed() && calls.getFirst().observed().equals("FOUND PENDING"));
                witness.put("stillPendingNotComplete", authorities.projection(chamber, id).value()
                        .filter(entry -> entry.status() == ProjectionLedger.Entry.Status.PENDING).isPresent());
                var key = universe.getRegistryKey();
                witness.put("writtenButNotProtected", M5GameTestSupport.projectionMismatches(universe, frame, false).isEmpty()
                        && ProjectionProtectionIndex.projectionControllerAt(server, key, frame.controllerPos())
                        && !ProjectionProtectionIndex.protectedCell(server, key, local(frame, 0, 3, 3)));
                witness.put("oneRetryableWarnWithTheCheckpointCause", capture.marked(Level.WARN, CollapseService.LOG_MARKER.getName(), "SEALED(PROJECTION_FAILED)",
                        "受控：原生存檔 checkpoint 失敗", sid.toString()).size() == 1 && capture.matching(Level.ERROR, sid.toString()).isEmpty());
                witness.put("ticketsReleased", M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                releaseThenComplete(context, hooks, witness, "checkpoint 失敗：" + witness + " calls=" + calls, 20, () -> true);
            }, () -> "沒有進 SEALED(PROJECTION_FAILED)：record=" + M5GameTestSupport.state(journal, sid) + " calls=" + probe.calls(), hooks);
        });
    }

    /**
     * F4b-2（spec §9.2 的失敗、§11.2 的重試、§6.5；plan Step 1 第 7 組「注入寫入失敗 → PROJECTION_FAILED → 邊緣觸發＋退避重試成功」與第 3 組「有 PENDING 時照第一次
     * 寫入」）：第一次寫入真的寫完之後，testmod 的 {@code ProjectionWriteFaultMixin} 把結果換成 WRITE_FAILED（模擬寫入途中丟出例外，方塊可能已寫了一部分）→
     * SEALED(PROJECTION_FAILED)（可重試的 WARN 一則，cause 是注入的例外）。ledger 留著 PENDING，目的地已有投影的 Controller；兩種 ticket 都已釋放。退避期內 P 再次
     * 由艙外進入不重試；per-session 退避（200 tick）之後再進入 → SEALED→COLLAPSING → RESOLVE（idempotent：allocation entry 仍是一筆）→ PREPARE：已有 PENDING，不做
     * §6.5 的交叉檢查（自己寫了一部分的 Controller 不是衝突），照第一次寫入重寫 → checkpoint → COMPLETE → 準備完成。catalog 增量 1（沒有第二個宇宙）。
     * <p>M8 T12A（spec 修訂 V24「先致死、再失敗、再重試」）：範圍以強制票保持載入（封存會釋放目的票）。兩位創造模式、不受重力的玩家：
     * <ul>
     * <li>Q 帶 5 顆鑽石，第一次寫入時站在範圍內：第一次出現在判斷寫入結果之前，所以封存當下 Q 已死、鑽石都在 interior。重試之前以 {@code playerTick()} 把 Q 推進到移出
     *     世界（測試玩家不經網路輪詢，不會自己走完 20 tick 的死亡；屍體會一直擋住重做）。</li>
     * <li>Q2 在封存之後走進範圍：重試是重做（Controller 已在），進入 PREPARE 之後 10 tick，Q2 活著、沒有移動，Controller 的 block entity 沒有換，還沒準備完成。Q2 離開之後才
     *     完成，仍活著。</li>
     * <li>checkpoint 探針記下每次 checkpoint 開頭的牆鐘時間（第一次寫入之後就封存，所以最後一次就是重試成功的那一次）。準備完成的下一個 callback：磁碟上 Q 的 playerdata 生命值
     *     是 0、沒有鑽石，修改時間不早於那一刻；interior 仍有 5 顆。autosave 排在 END_SERVER_TICK 之前，從那次 checkpoint 到這個 callback 之間插不進來。</li>
     * </ul>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_prepare_write_fault", tickLimit = 1200)
    public void projection_write_failure_seals_then_retries_after_the_backoff_over_its_own_pending(TestContext context) {
        begin(context, "projection_write_failure_seals_then_retries_after_the_backoff_over_its_own_pending");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var authorities = CollapseAuthorities.get(server);
            M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            var fault = M5GameTestSupport.installProjectionWriteFault(context, universe.getRegistryKey(), ProjectionWriter.Mode.FIRST_WRITE, 1, hooks);
            long[] checkpointAt = {-1};
            M5GameTestSupport.installChunkCheckpointProbe(context, universe.getRegistryKey(), 0, call -> {
                checkpointAt[0] = System.currentTimeMillis();
                return "checkpoint " + call;
            }, hooks);
            var first = new ConnectedGameTestPlayer(context.getWorld());
            hooks.add(first::close);
            var q = first.player();
            q.changeGameMode(GameMode.CREATIVE); q.setNoGravity(true);
            q.getInventory().setStack(0, new ItemStack(Items.DIAMOND, 5));
            standAt(q, universe, frame, 3.5, 1, 3.5);
            var second = new ConnectedGameTestPlayer(context.getWorld());
            hooks.add(second::close);
            var q2 = second.player();
            q2.changeGameMode(GameMode.CREATIVE); q2.setNoGravity(true);
            whenTicks(context, resolved + 1, 400, () -> sealedWith(journal, sid, SealedReason.PROJECTION_FAILED), sealed -> {
                witness.put("writeFaultedOnce", fault.hits() == 1);
                witness.put("pendingKept", authorities.projection(chamber, id).value().filter(entry -> entry.status() == ProjectionLedger.Entry.Status.PENDING).isPresent());
                witness.put("controllerWrittenBeforeTheFault", universe.getBlockState(frame.controllerPos()).isOf(ModBlocks.CHAMBER_CONTROLLER));
                witness.put("oneRetryableWarnWithTheInjectedCause", capture.marked(Level.WARN, CollapseService.LOG_MARKER.getName(), "SEALED(PROJECTION_FAILED)",
                        "受控：投影寫入失敗", sid.toString()).size() == 1 && capture.matching(Level.ERROR, sid.toString()).isEmpty());
                witness.put("ticketsReleased", M5GameTestSupport.destinationTickets(universe, sid).isEmpty() && !M4CandidateTestAccess.sourceTicketHeld(sid));
                // T12A：第一次出現在判斷寫入結果之前，封存當下 Q 已死、鑽石都在 interior。
                witness.put("killedBeforeSealing", q.isDead() && dropsInside(universe, frame, Items.DIAMOND) == 5);
                var controllerAtSeal = M5GameTestSupport.controller(universe, frame);
                // Q2 在封存之後走進範圍：之後的重試是重做，不致死，有人就等。
                standAt(q2, universe, frame, 2.5, 1, 4.5);
                var q2At = q2.getPos();
                moveOutside(p, frame);
                // 退避期內的邊緣觸發：不重試。
                at(context, sealed + 2, hooks, () -> moveInside(p, frame));
                at(context, sealed + 5, hooks, () -> {
                    witness.put("noRetryWithinTheBackoff", sealedWith(journal, sid, SealedReason.PROJECTION_FAILED)
                            && capture.matching(Level.INFO, "SEALED 重試", sid.toString()).isEmpty());
                    moveOutside(p, frame);
                    // 測試玩家不經網路輪詢，不會自己走完 20 tick 的死亡，屍體會一直擋住重做：重試之前把 Q 推進到移出世界（實際遊戲裡 20 tick 就移除，production 不改）。
                    for (int tick = 0; tick < 40 && !q.isRemoved(); tick++) q.playerTick();
                });
                // 封存在 sealed-1 的 END_SERVER_TICK；per-session 退避 200 tick 之後再由艙外進入，留 5 tick 餘裕。進入之後一兩個 tick 就回到 PREPARE，上限 150：各段上限的總和
                // （fixture 43＋22、封存 401、回到 PREPARE 356、準備完成 111、收尾 21）最壞約 954 tick，對 tickLimit 1200 留 20% 以上（T12A 審查 TESTS-07）。
                at(context, sealed + 205, hooks, () -> moveInside(p, frame));
                whenTicks(context, sealed + 206, 150, () -> entered(capture, sid) == 2, reentered -> at(context, reentered + 10, hooks, () -> {
                    witness.put("redoWaitsWithoutKilling", q.isRemoved() && q2.isAlive() && q2.getPos().equals(q2At) && M5GameTestSupport.controller(universe, frame) == controllerAtSeal
                            && prepared(capture, sid).isEmpty());
                    standAt(q2, universe, frame, 3.5, 1, -4.5);
                    whenTicks(context, reentered + 11, 100, () -> !prepared(capture, sid).isEmpty(), ready -> {
                        witness.put("retriedOnce", capture.matching(Level.INFO, "SEALED 重試", sid.toString()).size() == 1);
                        witness.put("rewroteOverItsOwnPending", M5GameTestSupport.projectionMismatches(universe, frame, false).isEmpty()
                                && authorities.projection(chamber, id).value().filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE).isPresent()
                                && capture.matching(Level.ERROR, sid.toString()).isEmpty());
                        witness.put("oneUniverse", allocationEntries(server, id) == 1 && capture.matching(Level.INFO, "目的地已確定", sid.toString()).size() == 2);
                        witness.put("faultNotHitAgain", fault.hits() == 1);
                        witness.merge("redoWaitsWithoutKilling", q2.isAlive(), Boolean::logicalAnd);
                        LOGGER.info("M5_PREPARE_WRITE_FAULT sealed={} reentered={} ready={} 回到 PREPARE 的等待={}/150", sealed - resolved, reentered - sealed, ready - reentered,
                                reentered - (sealed + 206));
                        var saved = playerSave(universe, q.getUuid());
                        witness.put("deathSavedAfterRetry", saved != null && saved.health() <= 0 && !saved.items().containsKey("minecraft:diamond") && checkpointAt[0] > 0
                                && saved.modifiedMillis() >= checkpointAt[0] && dropsInside(universe, frame, Items.DIAMOND) == 5);
                        releaseThenComplete(context, hooks, witness, "投影寫入失敗之後的重試：" + witness + " saved=" + saved + " checkpointAt=" + checkpointAt[0], 20,
                                () -> M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                    }, () -> "Q2 離開之後沒有準備完成：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
                }), () -> "退避之後的重試沒有進入 PREPARE：record=" + M5GameTestSupport.state(journal, sid) + " q=" + q.isDead() + "/" + q.isRemoved() + " witness=" + witness, hooks);
            }, () -> "沒有進 SEALED(PROJECTION_FAILED)：record=" + M5GameTestSupport.state(journal, sid) + " hits=" + fault.hits(), hooks);
        });
    }

    /**
     * F4b-2 fix round 1（quality Q-I1；spec §9.1、§9.2；{@code ChunkSaveCheckpoint} 的呼叫端契約：不是每個 tick 都存檔）：第一次寫入之後，原生存檔 checkpoint
     * 只在「checkpoint 之前的再驗」乾淨時才做。D 是門板格 {@code local(3,1,0)}：
     * <ul>
     * <li>第一次 checkpoint 存檔之前（checkpoint 探針）把 D 改成 AIR：checkpoint 之後的再驗修復它、不寫 COMPLETE（INFO「已修復 1 格」）。</li>
     * <li>之後每個 test tick 都把 D 改成 AIR（模擬持續改動不變量 cell 的 1-tick 裝置），直到進入 PREPARE 之後 610 ticks：checkpoint 之前的再驗每個 tick 都修復 D、
     *     不做 checkpoint（checkpoint 仍只有第一次那一次），「已修復」的 INFO 這一段 PREPARE 只記一次；超過 600 ticks 時記一則 PREPARE 等待的 WARN（帶 session，
     *     寫明不變量 cell 一直被改動）。ledger 仍是 PENDING。</li>
     * <li>接著把 D 改成 AIR，讓（創造模式、不受重力的）玩家 Q 站在 D：再驗被 Q 擋住，5 個 tick 都不做 checkpoint、不寫 D，WARN 仍是一則。</li>
     * <li>Q 離開之後：再驗修復 D，下一個 tick 再驗乾淨才做第二次 checkpoint，之後寫 COMPLETE、準備完成；343 格都是目標，「已修復」的 INFO 仍是一則。</li>
     * </ul>
     * catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_prepare_recheck", tickLimit = 1500)
    public void checkpoint_waits_for_a_clean_recheck_while_the_invariant_cells_keep_changing(TestContext context) {
        begin(context, "checkpoint_waits_for_a_clean_recheck_while_the_invariant_cells_keep_changing");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var authorities = CollapseAuthorities.get(server);
            var d = local(frame, 3, 1, 0);
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            Runnable damage = () -> ChamberProtectionService.get().authorizedMutation(() -> universe.setBlockState(d, Blocks.AIR.getDefaultState()));
            var probe = M5GameTestSupport.installChunkCheckpointProbe(context, universe.getRegistryKey(), 0, call -> {
                if (call == 0) damage.run();
                var lookup = authorities.projection(chamber, id);
                return lookup.status() + lookup.value().map(entry -> " " + entry.status()).orElse("");
            }, hooks);
            var connection = new ConnectedGameTestPlayer(context.getWorld());
            hooks.add(connection::close);
            var q = connection.player();
            q.changeGameMode(GameMode.CREATIVE); q.setNoGravity(true);
            BooleanSupplier pending = () -> authorities.projection(chamber, id).value().filter(entry -> entry.status() == ProjectionLedger.Entry.Status.PENDING).isPresent();
            whenTicks(context, resolved + 1, 20, () -> entered(capture, sid) == 1, enteredAt -> {
                whenTicks(context, enteredAt, 400, () -> probe.calls().size() >= 1, firstCheckpoint -> {
                    witness.put("firstCheckpointWhilePending", probe.calls().size() == 1 && probe.calls().getFirst().observed().equals("FOUND PENDING"));
                    witness.put("repairedAfterTheFirstCheckpoint", repairedInfos(capture, sid) == 1 && universe.getBlockState(d).equals(
                            M5GameTestSupport.projectionTarget(frame, 3, 1, 0)));
                    // 每個 test tick（早於那個 tick 的 END_SERVER_TICK）都改動 D，直到進入 PREPARE 之後 610 ticks；從這個 tick 就開始（第一次 checkpoint 在上一個
                    // tick 的 END_SERVER_TICK，這個 tick 的 END_SERVER_TICK 就會再驗）。
                    damage.run();
                    whenTicks(context, firstCheckpoint + 1, 700, () -> {
                        damage.run();
                        return context.getTick() >= enteredAt + 610;
                    }, changing -> {
                        witness.put("noCheckpointWhileChanging", probe.calls().size() == 1);
                        witness.put("oneRepairInfoWhileChanging", repairedInfos(capture, sid) == 1);
                        witness.put("oneWaitWarnNamingTheChange", prepareWaitWarnings(capture, sid).size() == 1
                                && prepareWaitWarnings(capture, sid).getFirst().message().contains("不變量 cell"));
                        witness.put("stillPendingWhileChanging", pending.getAsBoolean() && prepared(capture, sid).isEmpty());
                        // 改動停止，但 Q 站在被改成 AIR 的 D：再驗被擋住。
                        damage.run();
                        standAt(q, universe, frame, 3.5, 1, 0.5);
                        at(context, changing + 5, hooks, () -> {
                            witness.put("noCheckpointWhileBlocked", probe.calls().size() == 1 && universe.getBlockState(d).isAir()
                                    && prepareWaitWarnings(capture, sid).size() == 1 && repairedInfos(capture, sid) == 1 && pending.getAsBoolean());
                            standAt(q, universe, frame, 3.5, 1, -4.5);
                        });
                        whenTicks(context, changing + 6, 100, () -> !prepared(capture, sid).isEmpty(), ready -> {
                            var calls = probe.calls();
                            witness.put("secondCheckpointAfterACleanRecheck", calls.size() == 2 && calls.get(1).observed().equals("FOUND PENDING"));
                            witness.put("everyCellIsTheSpecTarget", M5GameTestSupport.projectionMismatches(universe, frame, false).isEmpty());
                            witness.put("complete", authorities.projection(chamber, id).value()
                                    .filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE).isPresent());
                            witness.put("stillOneRepairInfoAndOneWaitWarn", repairedInfos(capture, sid) == 1 && prepareWaitWarnings(capture, sid).size() == 1);
                            witness.put("onlyTheWaitWarnAndNoError", capture.matching(Level.WARN, sid.toString()).size() == 1
                                    && capture.matching(Level.ERROR, sid.toString()).isEmpty());
                            LOGGER.info("M5_PREPARE_RECHECK firstCheckpoint={} changing={} ready={} checkpoints={}", firstCheckpoint - enteredAt,
                                    changing - enteredAt, ready - enteredAt, calls);
                            releaseThenComplete(context, hooks, witness, "checkpoint 之前的再驗：" + witness + " checkpoints=" + calls, 20, () -> M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                        }, () -> "Q 離開之後沒有準備完成：checkpoints=" + probe.calls().size() + " witness=" + witness, hooks);
                    }, () -> "改動 D 的期間逾時：checkpoints=" + probe.calls().size() + " witness=" + witness, hooks);
                }, () -> "沒有做第一次 checkpoint：record=" + M5GameTestSupport.state(journal, sid), hooks);
            }, () -> "RESOLVE 之後沒有進入 PREPARE：record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }

    /**
     * F4b-2 fix round 1（quality Q-M1，controller 裁定；spec §6 收斂規則第 2 點：未確認期間只重試收斂、不做新決策）：projection ledger 有另一座艙尚未確認的寫入時，
     * PREPARE 等待、不進 SEALED。宇宙 U 預載範圍的 entity storage 以 {@code holdEntityStorage} 保留，擋住第一次寫入（M8 T12A：第一次出現不再等玩家，改在寫入之前等
     * entity storage）；（創造模式、不受重力的）玩家 Q 帶 5 顆鑽石站在 U 的投影 volume 裡，留在原地。本艙的 PENDING 確認之後，test 以 checked 寫入替另一座（不存在的）艙
     * 在 U 的遠處寫一筆 PENDING，讀回受控失敗一次（testmod 的 {@code CheckedNbtFileReadFaultMixin}）→ WRITE_FAILED、權威未確認（以權威為單位退避 200 tick）。這段期間本
     * session 的 projection 查詢回 UNCONFIRMED：不進 SEALED（沒有 SEALED 的 WARN／ERROR，record 仍是 COLLAPSING），不寫方塊，Q 活著。權威由塌縮流程自己的收斂
     * （{@code convergeIfNeeded}）確認之後放開保留：第一次出現，Q 死亡、5 顆鑽石都在 interior，INFO 恰一則（只有死者、沒有移除實體也記）；寫入、checkpoint、COMPLETE，
     * 準備完成；另一座艙的 PENDING 留在 ledger（收斂帶著它）。只有本 session 自己的 checked 寫入失敗才進 SEALED（T-PF）。catalog 增量 1。
     * <p>T13 Step 0（T12A 窄審 F1-TESTS-02）：U 是 normal 地形，種子與座標每次不同，投影範圍裡可能原本就有非玩家實體（例如礦井的運輸礦車）。所以放開保留之前，
     * 先有界地等預載範圍的實體從磁碟讀回（非同步；逾時是 {@code TEST_BUDGET}），再清掉投影 7×7×7 外擴 8 格內的非玩家實體（{@link #clearEntities}，比照 M7 V23 的
     * {@code clearSite}）。這時保留仍擋著第一次寫入，所以「移除的實體=0」是決定的，不依賴 U 的地形。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_prepare_unconfirmed", tickLimit = 1200)
    public void prepare_waits_while_another_projection_write_is_unconfirmed(TestContext context) {
        begin(context, "prepare_waits_while_another_projection_write_is_unconfirmed");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var authorities = CollapseAuthorities.get(server);
            // M8 T12A：擋住第一次寫入的改成預載範圍的 entity storage 保留；Q 留在原地，身上 5 顆鑽石。
            var hold = M5GameTestSupport.holdEntityStorage(context, universe, M5GameTestSupport.preloadArea(frame), hooks);
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            var connection = new ConnectedGameTestPlayer(context.getWorld());
            hooks.add(connection::close);
            var q = connection.player();
            q.changeGameMode(GameMode.CREATIVE); q.setNoGravity(true);
            q.getInventory().setStack(0, new ItemStack(Items.DIAMOND, 5));
            standAt(q, universe, frame, 3.5, 1, 3.5);
            // F5-1 起準備完成的同一個 tick 就提交 PASSAGE_READY：「沒有封存」是不是 SEALED、沒有封存的 WARN／ERROR。
            BooleanSupplier noSeal = () -> !M5GameTestSupport.state(journal, sid).equals("SEALED")
                    && capture.marked(Level.WARN, CollapseService.LOG_MARKER.getName(), "塌縮進入 SEALED", sid.toString()).isEmpty()
                    && capture.matching(Level.ERROR, sid.toString()).isEmpty();
            var pendingReady = new boolean[1];
            context.runAtTick(resolved + 400, () -> M5GameTestSupport.prepare400Snapshot(
                    "prepare_unconfirmed_first", resolved, sid, frame, universe, journal, "PENDING", pendingReady[0],
                    () -> authorities.projection(chamber, id)));
            if (resolved + 1 > 750) {
                hooks.release(); context.assertTrue(false, "TEST_BUDGET deadline=750：" + M5GameTestSupport.state(journal, sid)); return;
            }
            whenTicks(context, resolved + 1, 750 - (resolved + 1), () -> authorities.projection(chamber, id).value()
                    .filter(entry -> entry.status() == ProjectionLedger.Entry.Status.PENDING).isPresent(), pendingAt -> {
                pendingReady[0] = true;
                var fault = M5GameTestSupport.installCheckedReadFault(context, ProjectionLedger.FILE_NAME, 0, 1, hooks);
                var other = new ProjectionLedger.Entry(UUID.randomUUID(), id, DimensionRole.OVERWORLD, frame.controllerPos().add(64, 0, 0), frame.outwardFacing(),
                        ProjectionLedger.Entry.Status.PENDING);
                var written = authorities.writeProjection(other);
                witness.put("otherWriteUnconfirmed", written.status() == CollapseAuthorities.WriteResult.Status.WRITE_FAILED && fault.hits() == 1
                        && authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER));
                witness.put("blockedBeforeTheOtherWrite", ProjectionWriter.controllerPresence(universe, frame) == ProjectionWriter.ControllerPresence.ABSENT);
                at(context, pendingAt + 1, hooks, () -> witness.put("lookupUnconfirmed",
                        authorities.projection(chamber, id).status() == CollapseAuthorities.Lookup.Status.UNCONFIRMED));
                // 進了 SEALED 就不必再等收斂：在下面當場判定。
                whenTicks(context, pendingAt + 2, 300, () -> !noSeal.getAsBoolean() || !authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER),
                        converged -> {
                    witness.put("noSealWhileUnconfirmed", noSeal.getAsBoolean());
                    witness.put("nothingWrittenWhileUnconfirmed", ProjectionWriter.controllerPresence(universe, frame) == ProjectionWriter.ControllerPresence.ABSENT);
                    witness.put("convergedAfterTheAuthorityBackoff", !authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER)
                            && converged - pendingAt >= 190 && fault.hits() == 1);
                    witness.put("aliveWhileWaiting", q.isAlive());
                    // 保留確實擋在第一次寫入之前（寫之前問過 entity storage）；hits 是 0 表示沒有等它就去寫了。
                    witness.put("heldBeforeFirstWrite", hold.hits() > 0);
                    context.assertTrue(!witness.containsValue(false), "另一座艙的寫入未確認期間：" + witness + " hits=" + hold.hits() + " record="
                            + M5GameTestSupport.state(journal, sid));
                    // T13 Step 0（T12A 窄審 F1-TESTS-02）：放開保留之前清掉 U 的投影附近原有的非玩家實體，下面的「移除的實體=0」才是決定的。
                    // 實體從磁碟讀回是非同步的（IO worker），收斂的那個 tick 不一定已經讀完（Ubuntu CI 49758963810 在這裡以 M5_T12A_FIXTURE 失敗）。比照
                    // prepare_new_runs_the_destination_side_then_opens_the_passage 有界地等它讀回；這段期間保留仍擋著第一次寫入（clearedBeforeFirstWrite 核對）。
                    // 上限取 200 與剩餘預算的較小者：之後的準備完成（100）與收尾（20）都要在 tickLimit 1200 之前結束，留下自己的診斷訊息。
                    int loadBudget = Math.min(200, 1200 - 1 - 101 - 20 - converged);
                    context.assertTrue(loadBudget > 0, "TEST_BUDGET 收斂太晚，沒有剩下等實體讀回的預算：converged=" + converged);
                    whenTicks(context, converged, loadBudget, () -> M5GameTestSupport.entityStorageLoaded(universe, frame), loadedAt -> {
                        witness.put("clearedBeforeFirstWrite", ProjectionWriter.controllerPresence(universe, frame) == ProjectionWriter.ControllerPresence.ABSENT && q.isAlive());
                        int cleared = clearEntities(universe, frame);
                        hold.release();
                        whenTicks(context, loadedAt + 1, 100, () -> !prepared(capture, sid).isEmpty(), ready -> {
                            witness.put("preparedAfterTheConvergence", M5GameTestSupport.projectionMismatches(universe, frame, false).isEmpty()
                                    && authorities.projection(chamber, id).value().filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE).isPresent());
                            witness.put("otherPendingKept", authorities.projection(other.chamberUuid(), id).value().filter(other::equals).isPresent());
                            witness.put("stillNoSealAndReady", noSeal.getAsBoolean() && M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY"));
                            witness.put("killedAtFirstArrival", q.isDead());
                            witness.put("dropsInside", dropsInside(universe, frame, Items.DIAMOND) == 5);
                            // spec 修訂 R-1 第 10 點：有人死或有實體被移除時記一則 INFO。這裡只有 Q 死、沒有移除任何實體。
                            var arrivals = capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), "投影艙第一次出現", sid.toString());
                            witness.put("recordedWithOnlyTheDead", arrivals.size() == 1 && arrivals.getFirst().message().contains("死者=[" + q.getUuid() + "]")
                                    && arrivals.getFirst().message().endsWith("移除的實體=0"));
                            LOGGER.info("M5_PREPARE_UNCONFIRMED converged={} loaded={} ready={} cleared={}", converged - pendingAt, loadedAt - converged, ready - pendingAt, cleared);
                            releaseThenComplete(context, hooks, witness, "另一座艙的寫入未確認時：" + witness + " arrivals=" + arrivals.stream().map(LogCapture.Entry::message).toList(), 20,
                                    () -> M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                        }, () -> "放開保留之後沒有準備完成：record=" + M5GameTestSupport.state(journal, sid) + " q=" + q.isDead() + " witness=" + witness, hooks);
                    }, () -> "TEST_BUDGET（實體讀回太慢）：放開保留之前，預載範圍的實體沒有在 " + loadBudget + " tick 內從磁碟讀回：hits=" + hold.hits() + " record="
                            + M5GameTestSupport.state(journal, sid), hooks);
                }, () -> "projection ledger 沒有收斂：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
            }, () -> "TEST_BUDGET deadline=750 本艙的 PENDING 沒有確認：record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }

    // ---- M9 T4：門板拼圖與燈號（spec 5.2、5.3、[D-18]；V19、V20） ----

    /**
     * V19：投影第一次寫入之後，門板 25 格的 {@code panel} 等於公式（test 自己由世界座標推得，{@code M5GameTestSupport.expectedPanel}），兩兩不同；343 格逐格是 spec 的目標，
     * Controller 是燈號 0 的預設狀態。用 {@code resolvedUniverse}（暫停塌縮流程）直接呼叫寫入器：投影不在索引裡，協調器不碰它，所以拼板只來自寫入器。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_first_write_panels", tickLimit = 400)
    public void m9_first_write_panels(TestContext context) {
        begin(context, "m9_first_write_panels");
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame;
        resolvedUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            var witness = new LinkedHashMap<String, Boolean>();
            var result = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.FIRST_WRITE);
            witness.put("written", result.status() == ProjectionWriter.Status.WRITTEN);
            var mismatches = M5GameTestSupport.panelMismatches(universe, frame);
            witness.put("panelsFollowTheFormula", mismatches.isEmpty());
            var panels = new HashSet<Integer>();
            for (var cell : M5GameTestSupport.door(frame)) {
                var state = universe.getBlockState(cell);
                if (state.isOf(ModBlocks.QUANTUM_BULKHEAD)) panels.add(state.get(QuantumBulkheadBlock.PANEL));
            }
            witness.put("twentyFiveDistinctPanels", panels.size() == 25 && !panels.contains(0));
            witness.put("everyCellIsTheSpecTarget", M5GameTestSupport.projectionMismatches(universe, frame, false).isEmpty());
            witness.put("controllerLampDefault", M5GameTestSupport.lamp(universe, frame) == 0);
            LOGGER.info("M9_FIRST_WRITE_PANELS status={} written={} mismatches={} panels={}", result.status(), result.written(), mismatches, panels);
            hooks.release();
            context.assertTrue(!witness.containsValue(false), "投影第一次寫入的拼板：" + witness + " mismatches=" + mismatches);
            awaitConvergedThenComplete(context, 1, 20);
        });
    }

    /**
     * V19（M8 時期的投影，[D-18]）：D1（DORMANT NEW）把原艙投影到宇宙 U、準備完成（COMPLETE）。以 testmod 接點（{@code M9TestHooks.pauseProjectionAppearance}）暫停協調器對這座投影的
     * 外觀維護（燈號照寫），再把門板 25 格改回 {@code panel=0}（M8 時期寫的投影）。
     * 暫停接點生效的直接證據（T4 規格席 S-M2）：這時刷新一次 Controller，25 格仍是
     * {@code panel=0}（不暫停時協調器會補回公式，見 {@link #m9_lamp_change_then_repair_writes_zero}），而且這次刷新之後投影已核實（T5 Step 0：沒有這個前提，暫停的證據沒有意義）。之後以終局 API 移除 D1。同一座原艙寫入選中 EXISTING U 的 D2，P 由艙外進入：修復恰寫 25 格
     * （「投影=REPAIR（寫入 25 格）」），READY 之前原生存檔 checkpoint 恰一次（當下 D2 仍是 COLLAPSING），之後 25 格等於公式；再修復一次寫 0 格。D2 沒有 WARN／ERROR。
     * catalog 增量 1（只有 D1 的 U）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_m8_projection_repair_with_pause", tickLimit = 1400)
    public void m9_m8_projection_repair_with_pause(TestContext context) {
        begin(context, "m9_m8_projection_repair_with_pause");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid1, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            whenTicks(context, resolved + 1, PREPARE_WAIT_TICKS, () -> !prepared(capture, sid1).isEmpty(), first -> {
                // 先暫停協調器對這座投影的外觀維護（燈號照寫），再把門板改回 M8 時期的 panel=0：之後只有修復會補拼板。
                M9TestHooks.pauseProjectionAppearance(context, universe, frame.controllerPos(), hooks);
                witness.put("m8ProjectionPanelsZero", M5GameTestSupport.resetPanels(universe, frame));
                // T4 規格席 S-M2：暫停接點生效的直接證據。暫停中刷新一次，協調器的投影外觀維護被取消，25 格仍是 panel=0。
                ChamberControllerBlock.refreshState(universe, frame.controllerPos());
                witness.put("pausedRefreshKeepsPanelsZero", M5GameTestSupport.panelsNot(universe, frame, 0).isEmpty());
                // T5 Step 0（T4 規格席的觀察；比照 m9_lamp_change_then_repair_writes_zero 的 entryVerifiedAtReset）：暫停的證據要有意義，那一次刷新時投影必須已核實。
                // 剛寫出、協調器還沒刷新過的投影由 gateway 核對是未核實（T5 實測），所以在暫停中的刷新之後、同一個 tick（端點核對的輸入沒有變）核對。
                witness.put("entryVerifiedWhilePaused", dev.quantumchamber.chamber.ChamberSessions.gateway().entryStatus(universe, M5GameTestSupport.controller(universe, frame))
                        == dev.quantumchamber.chamber.ChamberSessionGateway.EntryVerdict.VERIFIED);
                cleanupFixtures(server, List.of(sid1));
                moveOutside(p, frame);
                var second = origin.own(M5GameTestSupport.existingReceipt(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()),
                        Map.of(p.getUuid(), true), id));
                var sid2 = second.sessionUuid();
                var probe = M5GameTestSupport.installChunkCheckpointProbe(context, universe.getRegistryKey(), 0, call -> M5GameTestSupport.state(journal, sid2), hooks);
                at(context, first + 1, hooks, () -> moveInside(p, frame));
                whenTicks(context, first + 2, 400, () -> !prepared(capture, sid2).isEmpty(), revisited -> {
                    witness.put("repairWroteTheTwentyFivePanels", prepared(capture, sid2).getFirst().message().contains("投影=REPAIR（寫入 25 格）"));
                    witness.put("oneCheckpointBeforeTheReady", probe.calls().size() == 1 && probe.calls().getFirst().observed().equals("COLLAPSING"));
                    witness.put("panelsFollowTheFormula", M5GameTestSupport.panelMismatches(universe, frame).isEmpty());
                    var again = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.REPAIR);
                    witness.put("repairAgainWritesZero", again.status() == ProjectionWriter.Status.WRITTEN && again.written() == 0);
                    witness.put("noWarnOrError", M5GameTestSupport.noWarnOrError(capture, sid2));
                    LOGGER.info("M9_M8_PROJECTION_REPAIR ready={} checkpoints={} again={}/{}", prepared(capture, sid2).getFirst().message(), probe.calls().size(),
                            again.status(), again.written());
                    releaseThenComplete(context, hooks, witness, "M8 時期投影的修復（暫停協調器）：" + witness + " panels=" + M5GameTestSupport.panelMismatches(universe, frame),
                            20, () -> M5GameTestSupport.destinationTickets(universe, sid2).isEmpty());
                }, () -> "D2 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid2) + " witness=" + witness, hooks);
            }, () -> "D1 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid1), hooks);
        });
    }

    /**
     * V19（[D-18]；spec 5.2 第 2(b) 點）：燈號改變之後，修復與 checkpoint 之後的再驗都不寫 Controller；不暫停協調器時，協調器替投影補拼板。D1 準備完成之後，以紅石塊在
     * 投影 Controller 上方（艙外，local (3,7,0)）供電並刷新：投影已核實、同艙忙（D1 開著）→ 燈號 3（不是寫入器的 0）。同一個 tick（沒有協調介入）以 REPAIR 修復一次：
     * 寫 0 格、燈號不變（寫入器不比 Controller 的 lamp）。接著（T4 規格席 S-I1；V19「M8 時期的投影、不暫停協調器」）以授權寫入把門板 25 格改回 {@code panel=0}、刷新一次
     * Controller：協調器的投影分支（已核實、bounds 已載入、結構有效）補回公式（與 {@link #m9_m8_projection_repair_with_pause} 暫停時仍是 0 互為對照）。之後一格外殼損壞成
     * AIR、以終局 API 移除 D1；D2 選中 EXISTING U，P 由艙外進入：修復恰寫那 1 格（「投影=REPAIR（寫入 1 格）」），checkpoint 恰一次，checkpoint 前後的再驗都沒有再修復
     * （沒有「已修復」的 INFO）；門板等於公式，再修復一次寫 0 格。D2 的燈號不斷言：T4 階段二實測，再訪的第一個 tick 燈號就已經是 0；較可能的原因是 D1 期間在
     * local (0,3,3) 打了外殼洞、B 的結構不完整（推論，未驗證）。所以「寫入器保留燈號」只在 D1 期間的那一次修復核對。D2 沒有 WARN／ERROR。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_lamp_change_then_repair_writes_zero", tickLimit = 1400)
    public void m9_lamp_change_then_repair_writes_zero(TestContext context) {
        begin(context, "m9_lamp_change_then_repair_writes_zero");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid1, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            whenTicks(context, resolved + 1, PREPARE_WAIT_TICKS, () -> !prepared(capture, sid1).isEmpty(), first -> {
                var power = outside(frame, 3, 7, 0);
                hooks.add(() -> universe.setBlockState(power, Blocks.AIR.getDefaultState()));
                universe.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState());
                ChamberControllerBlock.refreshState(universe, frame.controllerPos());
                witness.put("lampChangedBeforeTheRevisit", M5GameTestSupport.lamp(universe, frame) > 0);
                // plan Task 4「燈號改變後修復寫 0 格」：燈號改變之後立刻修復（同一個 tick，協調器沒有機會改燈號）。
                var lampBefore = M5GameTestSupport.lamp(universe, frame);
                var direct = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.REPAIR);
                witness.put("lampChangeRepairWritesZero", direct.status() == ProjectionWriter.Status.WRITTEN && direct.written() == 0
                        && M5GameTestSupport.lamp(universe, frame) == lampBefore);
                // T4 規格席 S-I1（V19「M8 時期的投影、不暫停協調器」；spec 5.2 第 2(b) 點）：打洞之前、B 已核實而且同艙忙，把門板改回 M8 時期的 panel=0，
                // 刷新一次 Controller：協調器的投影分支補回公式（不暫停；暫停時仍是 0，見 m9_m8_projection_repair_with_pause）。
                witness.put("entryVerifiedAtReset", dev.quantumchamber.chamber.ChamberSessions.gateway().entryStatus(universe, M5GameTestSupport.controller(universe, frame))
                        == dev.quantumchamber.chamber.ChamberSessionGateway.EntryVerdict.VERIFIED);
                witness.put("m8ProjectionPanelsZero", M5GameTestSupport.resetPanels(universe, frame));
                ChamberControllerBlock.refreshState(universe, frame.controllerPos());
                witness.put("coordinatorReassemblesProjectionPanels", M5GameTestSupport.panelMismatches(universe, frame).isEmpty());
                var hole = local(frame, 0, 3, 3);
                ChamberProtectionService.get().authorizedMutation(() -> universe.setBlockState(hole, Blocks.AIR.getDefaultState()));
                cleanupFixtures(server, List.of(sid1));
                moveOutside(p, frame);
                var second = origin.own(M5GameTestSupport.existingReceipt(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()),
                        Map.of(p.getUuid(), true), id));
                var sid2 = second.sessionUuid();
                var probe = M5GameTestSupport.installChunkCheckpointProbe(context, universe.getRegistryKey(), 0, call -> M5GameTestSupport.state(journal, sid2), hooks);
                at(context, first + 1, hooks, () -> moveInside(p, frame));
                whenTicks(context, first + 2, 400, () -> !prepared(capture, sid2).isEmpty(), revisited -> {
                    witness.put("repairWroteOnlyTheDamagedShell", prepared(capture, sid2).getFirst().message().contains("投影=REPAIR（寫入 1 格）"));
                    witness.put("oneCheckpoint", probe.calls().size() == 1 && probe.calls().getFirst().observed().equals("COLLAPSING"));
                    witness.put("noRepairAfterTheCheckpoint", repairedInfos(capture, sid2) == 0);
                    witness.put("panelsFollowTheFormula", M5GameTestSupport.panelMismatches(universe, frame).isEmpty());
                    var again = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.REPAIR);
                    witness.put("repairAgainWritesZero", again.status() == ProjectionWriter.Status.WRITTEN && again.written() == 0);
                    witness.put("noWarnOrError", M5GameTestSupport.noWarnOrError(capture, sid2));
                    LOGGER.info("M9_LAMP_REPAIR ready={} checkpoints={} lamp={} again={}/{}", prepared(capture, sid2).getFirst().message(), probe.calls().size(),
                            M5GameTestSupport.lamp(universe, frame), again.status(), again.written());
                    releaseThenComplete(context, hooks, witness, "燈號改變之後的修復：" + witness, 20,
                            () -> M5GameTestSupport.destinationTickets(universe, sid2).isEmpty());
                }, () -> "D2 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid2) + " witness=" + witness, hooks);
            }, () -> "D1 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid1), hooks);
        });
    }

    // ---- M9 T5：外殼合金轉換（spec 6.1.5、6.1.6、[D-33]～[D-35]；V25、V26） ----
    // 外殼格、裝飾格與合金目標一律由 test 自己由 local 座標與朝向推得（M5GameTestSupport.shellCell、decoration、alloyTarget；T6A 起是 spec 文末修訂 R-3 的裝飾表），
    // 不讀 production 的 ShellTargets。
    // presence COLLAPSE 與舊列的永久封存解除放在 M5 run（default 不配置宇宙，plan [P-3]）。每案一個 batch（plan [P-2]）。

    /**
     * V25（plan [P-3]）：原艙 A（{@code DormantOrigin}，合金 fixture）登記之後，以 checked fixture 寫一筆這座艙的 COLLAPSING（暫停塌縮流程；presence COLLAPSE），外殼放回四格基岩、
     * 一格燈條改成一般合金（{@code legacyShell}）。旅程中不轉、裝飾也不補：啟用、有電時刷新不轉；停用、斷電（解除的前兩個條件成立，但這一列不是永久封存）時刷新也不轉，仍受保護
     * （比較器 11）；重新啟用、供電之後仍不轉。以終局 API 移除這一列（旅程結束、presence 回到 NONE）之後，下一次刷新就轉。沒有配置宇宙，catalog 增量 0。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_collapse_presence_not_converted", tickLimit = 400)
    public void m9_collapse_presence_not_converted(TestContext context) {
        begin(context, "m9_collapse_presence_not_converted");
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var world = context.getWorld(); var server = world.getServer(); var frame = origin.frame;
        var pos = frame.controllerPos();
        var power = context.getAbsolutePos(DormantOrigin.POWER);
        origin.whenRegistered((registered, chamber) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var registry = ChamberRegistryState.get(server).registry();
            var lifecycle = new dev.quantumchamber.chamber.ChamberLifecycleService(registry);
            hooks.add(() -> lifecycle.setEnabled(chamber, true));
            witness.put("convertedOnRegistration", M5GameTestSupport.shellMismatches(world, frame).isEmpty());
            var collapsing = M5GameTestSupport.collapseFixtureOwnedBy(server, M4CandidateTestAccess.origin(chamber, pos), Map.of(UUID.randomUUID(), true), List.of(), true,
                    SessionState.COLLAPSING, true, origin.owned);
            context.assertTrue(dev.quantumchamber.chamber.ChamberSessions.localPresence(world, pos) == dev.quantumchamber.chamber.ChamberSessionGateway.Presence.COLLAPSE,
                    "M9_T5_PRECONDITION：COLLAPSING 佔住 A（presence COLLAPSE）");
            M5GameTestSupport.legacyShell(world, frame);
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("collapsingPoweredNotConverted", M5GameTestSupport.legacyKept(world, frame) && comparator(world, frame) == 11);
            context.assertTrue(lifecycle.setEnabled(chamber, false), "管理員停用原艙");
            world.setBlockState(power, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            context.assertTrue(!world.isReceivingRedstonePower(pos) && !gate().permanentlySealedOnly(server, chamber),
                    "M9_T5_PRECONDITION：停用、實際斷電，但這一列不是永久封存");
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("collapsingDisabledLowNotConverted", M5GameTestSupport.legacyKept(world, frame) && comparator(world, frame) == 11
                    && registry.records().get(chamber).powerState() != dev.quantumchamber.chamber.ChamberPowerState.OFF);
            context.assertTrue(lifecycle.setEnabled(chamber, true), "重新啟用原艙");
            context.setBlockState(DormantOrigin.POWER, Blocks.REDSTONE_BLOCK);
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("collapsingRepoweredNotConverted", M5GameTestSupport.legacyKept(world, frame) && comparator(world, frame) == 11);
            cleanupFixtures(server, List.of(collapsing.sessionUuid()));
            context.assertTrue(dev.quantumchamber.chamber.ChamberSessions.localPresence(world, pos) == dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE,
                    "M9_T5_PRECONDITION：終局之後 presence NONE");
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("convertedAfterTheTripEnded", M5GameTestSupport.shellMismatches(world, frame).isEmpty()
                    && M5GameTestSupport.decorationCells(world, frame).equals(M5GameTestSupport.expectedDecorationCells(frame)));
            LOGGER.info("M9_COLLAPSE_PRESENCE witness={} shell={}", witness, M5GameTestSupport.shellMismatches(world, frame));
            hooks.release();
            context.assertTrue(!witness.containsValue(false), "presence COLLAPSE 時不轉：" + witness + " shell=" + M5GameTestSupport.shellMismatches(world, frame));
            awaitConvergedThenComplete(context, 0, 20);
        });
    }

    /**
     * V25（spec 6.1.5 的 (4b)、[Ctl-fix1-20]；plan [P-3]）：舊列永久封存（EXISTING_INELIGIBLE，presence COLLAPSE）的原艙 A。外殼放回四格基岩、一格燈條改成一般合金之後：
     * <ol>
     * <li>還沒解除（啟用、有電）：刷新不轉，A8（比較器 11）。</li>
     * <li>停用、實際斷電（兩者都不觸發協調）→ 解除的那一次協調：power state OFF、比較器 0，同一次刷新外殼轉成合金、逐格等於裝飾表；HOME 核對（{@code checkRoot}）的結果在這次刷新前後相同
     *     （DISABLED：A 的紀錄仍在、沒有拆除、身分相符，所以投影的 Dead Chamber 判定的輸入也不變；這一案沒有投影），結構判定仍有效。</li>
     * <li>重新供電 → 回到 A8（比較器 11）：放回的舊格不轉（registry 留著解除時的 OFF，但電位不是 LOW）。</li>
     * <li>再斷電解除（轉），之後重新啟用 → 回到 A8：放回的舊格不轉。</li>
     * </ol>
     * 沒有配置宇宙，catalog 增量 0。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_old_seal_release_converts_same_refresh", tickLimit = 400)
    public void m9_old_seal_release_converts_same_refresh(TestContext context) {
        begin(context, "m9_old_seal_release_converts_same_refresh");
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var world = context.getWorld(); var server = world.getServer(); var frame = origin.frame;
        var pos = frame.controllerPos();
        var power = context.getAbsolutePos(DormantOrigin.POWER);
        origin.whenRegistered((registered, chamber) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var registry = ChamberRegistryState.get(server).registry();
            var lifecycle = new dev.quantumchamber.chamber.ChamberLifecycleService(registry);
            hooks.add(() -> lifecycle.setEnabled(chamber, true));
            var root = M4CandidateTestAccess.origin(chamber, pos);
            M5GameTestSupport.sealedFixture(server, root, Map.of(UUID.randomUUID(), true), SealedReason.EXISTING_INELIGIBLE, origin.owned);
            context.assertTrue(dev.quantumchamber.chamber.ChamberSessions.localPresence(world, pos) == dev.quantumchamber.chamber.ChamberSessionGateway.Presence.COLLAPSE
                    && gate().permanentlySealedOnly(server, chamber), "M9_T5_PRECONDITION：只剩舊列的永久封存（presence COLLAPSE）");
            // 1. 還沒解除。
            M5GameTestSupport.legacyShell(world, frame);
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("sealedNotReleasedNotConverted", M5GameTestSupport.legacyKept(world, frame) && comparator(world, frame) == 11);
            // 2. 停用、斷電：解除的那一次協調就轉。
            context.assertTrue(lifecycle.setEnabled(chamber, false), "管理員停用原艙");
            world.setBlockState(power, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            context.assertTrue(!world.isReceivingRedstonePower(pos) && M5GameTestSupport.legacyKept(world, frame)
                    && registry.records().get(chamber).powerState() != dev.quantumchamber.chamber.ChamberPowerState.OFF, "M9_T5_PRECONDITION：停用與斷電都還沒協調");
            var rootBefore = dev.quantumchamber.collapse.HomeEndpointAuthority.checkRoot(server, root, false);
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("releasedSameRefresh", registry.records().get(chamber).powerState() == dev.quantumchamber.chamber.ChamberPowerState.OFF
                    && comparator(world, frame) == 0 && M5GameTestSupport.lamp(world, frame) == 0);
            witness.put("convertedSameRefresh", M5GameTestSupport.shellMismatches(world, frame).isEmpty()
                    && M5GameTestSupport.decorationCells(world, frame).equals(M5GameTestSupport.expectedDecorationCells(frame)));
            var rootAfter = dev.quantumchamber.collapse.HomeEndpointAuthority.checkRoot(server, root, false);
            witness.put("homeCheckUnchanged", rootBefore == rootAfter && rootAfter == dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus.DISABLED);
            witness.put("structureStillValid", new dev.quantumchamber.chamber.ChamberDetector().validate(new dev.quantumchamber.chamber.WorldChamberBlockView(world), frame).valid());
            // 3. 重新供電：回到 A8，不轉。
            M5GameTestSupport.legacyShell(world, frame);
            context.setBlockState(DormantOrigin.POWER, Blocks.REDSTONE_BLOCK);
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("repoweredBackToA8", comparator(world, frame) == 11 && M5GameTestSupport.lamp(world, frame) == 3);
            witness.put("repoweredNotConverted", M5GameTestSupport.legacyKept(world, frame));
            // 4. 再斷電解除（轉），之後重新啟用：回到 A8，不轉。
            world.setBlockState(power, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("releasedAgainConverted", comparator(world, frame) == 0 && M5GameTestSupport.shellMismatches(world, frame).isEmpty());
            M5GameTestSupport.legacyShell(world, frame);
            context.assertTrue(lifecycle.setEnabled(chamber, true), "重新啟用原艙");
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("reenabledBackToA8", comparator(world, frame) == 11);
            witness.put("reenabledNotConverted", M5GameTestSupport.legacyKept(world, frame));
            LOGGER.info("M9_OLD_SEAL_RELEASE witness={} root={}/{}", witness, rootBefore, rootAfter);
            hooks.release();
            context.assertTrue(!witness.containsValue(false), "舊列永久封存解除的那一次協調就轉：" + witness + " shell=" + M5GameTestSupport.shellMismatches(world, frame));
            awaitConvergedThenComplete(context, 0, 20);
        });
    }

    /**
     * V26（spec 6.1.6、[D-35]）：投影第一次寫入的外殼是合金：192 格都是 {@code alloyTarget}（T6A：逐格等於裝飾表，帶裝飾的恰是表上的 58 格），沒有基岩；343 格逐格是 spec 的目標。
     * 用 {@code resolvedUniverse}（暫停塌縮流程）直接呼叫寫入器：投影不在索引裡，協調器不碰它，所以外殼只來自寫入器。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_first_write_is_alloy_with_strips", tickLimit = 400)
    public void m9_first_write_is_alloy_with_strips(TestContext context) {
        begin(context, "m9_first_write_is_alloy_with_strips");
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame;
        resolvedUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            var witness = new LinkedHashMap<String, Boolean>();
            var result = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.FIRST_WRITE);
            witness.put("written", result.status() == ProjectionWriter.Status.WRITTEN);
            var mismatches = M5GameTestSupport.shellMismatches(universe, frame);
            witness.put("shellIsAlloy", mismatches.isEmpty() && M5GameTestSupport.bedrockShellCells(universe, frame) == 0);
            witness.put("decorationsAsTheTable", M5GameTestSupport.decorationCells(universe, frame).equals(M5GameTestSupport.expectedDecorationCells(frame)));
            witness.put("everyCellIsTheSpecTarget", M5GameTestSupport.projectionMismatches(universe, frame, false).isEmpty());
            LOGGER.info("M9_FIRST_WRITE_SHELL status={} written={} mismatches={} decorations={}", result.status(), result.written(), mismatches,
                    M5GameTestSupport.decorationCells(universe, frame).size());
            hooks.release();
            context.assertTrue(!witness.containsValue(false), "投影第一次寫入的外殼：" + witness + " mismatches=" + mismatches);
            awaitConvergedThenComplete(context, 1, 20);
        });
    }

    /**
     * V26（spec 6.1.6、[D-35]；T6A 是 spec 文末修訂 R-10 的 V26）：裝飾格被改成一般合金或 {@code facing} 被改掉時，下一次修復補回。用 {@code resolvedUniverse} 直接呼叫寫入器
     * （不在索引裡，協調器不碰）：第一次寫入之後把光柱格 local (0,3,2) 改成一般合金、燈條格 local (2,6,0) 的 {@code facing} 改掉（授權寫入）→ 修復恰寫 2 格、兩格都回到目標、
     * 外殼逐格等於裝飾表；再修復一次寫 0 格。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_strip_cell_restored_by_repair", tickLimit = 400)
    public void m9_strip_cell_restored_by_repair(TestContext context) {
        begin(context, "m9_strip_cell_restored_by_repair");
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame;
        resolvedUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            var witness = new LinkedHashMap<String, Boolean>();
            witness.put("written", ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.FIRST_WRITE).status() == ProjectionWriter.Status.WRITTEN);
            var strip = local(frame, 2, 6, 0);
            var pillar = local(frame, 0, 3, 2);
            M5GameTestSupport.revertShell(universe, frame, List.of(), List.of(new BlockPos(0, 3, 2)));
            var turned = M5GameTestSupport.turnDecoration(universe, frame, new BlockPos(2, 6, 0));
            witness.put("stripCleared", universe.getBlockState(pillar).equals(ModBlocks.ADAPTIVE_ALLOY.getDefaultState()) && universe.getBlockState(strip).equals(turned));
            var repair = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.REPAIR);
            witness.put("repairWroteTheStrip", repair.status() == ProjectionWriter.Status.WRITTEN && repair.written() == 2);
            witness.put("stripRestored", universe.getBlockState(strip).equals(M5GameTestSupport.alloyTarget(frame.outwardFacing(), 2, 6, 0))
                    && universe.getBlockState(pillar).equals(M5GameTestSupport.alloyTarget(frame.outwardFacing(), 0, 3, 2))
                    && M5GameTestSupport.decorationCells(universe, frame).equals(M5GameTestSupport.expectedDecorationCells(frame))
                    && M5GameTestSupport.shellMismatches(universe, frame).isEmpty());
            var again = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.REPAIR);
            witness.put("repairAgainWritesZero", again.status() == ProjectionWriter.Status.WRITTEN && again.written() == 0);
            LOGGER.info("M9_STRIP_REPAIR repair={}/{} again={}/{}", repair.status(), repair.written(), again.status(), again.written());
            hooks.release();
            context.assertTrue(!witness.containsValue(false), "裝飾格的修復：" + witness + " strip=" + universe.getBlockState(strip) + " pillar=" + universe.getBlockState(pillar));
            awaitConvergedThenComplete(context, 1, 20);
        });
    }

    /**
     * V26（spec 6.1.6、[D-34]）：協調器的投影分支只轉換已載入、已核實或 Dead Chamber 的 COMPLETE 投影。{@code resolvedUniverse}（暫停塌縮流程）之後，test 經權威與索引在 U 寫兩座
     * 投影（比照 {@link #projection_invariant_cells_resist_breaking_placing_explosions_pistons_and_fluids} 的 PENDING → 寫入 → COMPLETE），外殼都以授權寫入放回基岩（192 格）：
     * <ol>
     * <li>本艙（原艙已登記）：PENDING 已登記並寫入方塊時刷新 → 不轉（PENDING 交給寫入器）；COMPLETE 之後刷新 → 已核實，192 格轉成合金、逐格等於裝飾表。再放回基岩：刷新前後燈號與
     *     比較器不變。</li>
     * <li>索引退化（未核實、也不是 Dead）：放回基岩、刷新 → 不轉；還原索引之後刷新 → 轉。</li>
     * <li>另一座艙（原艙沒有登記）的 COMPLETE 投影：Dead Chamber（燈號 5、比較器 0）。放回基岩、刷新 → 轉，燈號與比較器不變。</li>
     * </ol>
     * 第 1 點 COMPLETE 之後與第 3 點的轉換，各恰記一則投影的 INFO、寫入 192 格（依投影 Controller 的位置過濾；M9 T6 Step 0，T5 品質席 Q-M3）。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_coordinator_converts_loaded_complete_only", tickLimit = 400)
    public void m9_coordinator_converts_loaded_complete_only(TestContext context) {
        begin(context, "m9_coordinator_converts_loaded_complete_only");
        var server = context.getWorld().getServer();
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame;
        var other = new ChamberFrame(outside(frame, 35, 6, 0), frame.outwardFacing());
        resolvedUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            M5GameTestSupport.forceProjectionChunks(universe, other, hooks);
            var witness = new LinkedHashMap<String, Boolean>();
            var authorities = CollapseAuthorities.get(server);
            var index = ProjectionProtectionIndex.get(server);
            hooks.add(() -> M4CandidateTestAccess.set(index, "degraded", null));
            var gateway = dev.quantumchamber.chamber.ChamberSessions.gateway();
            // 1. 本艙：PENDING 不轉；COMPLETE（已核實）轉。
            var pending = authorities.writeProjection(new ProjectionLedger.Entry(chamber, id, DimensionRole.OVERWORLD, frame.controllerPos(), frame.outwardFacing(),
                    ProjectionLedger.Entry.Status.PENDING));
            index.confirmed(pending);
            witness.put("firstWrite", ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.FIRST_WRITE).status() == ProjectionWriter.Status.WRITTEN);
            M5GameTestSupport.bedrockShell(universe, frame);
            ChamberControllerBlock.refreshState(universe, frame.controllerPos());
            witness.put("pendingNotConverted", M5GameTestSupport.bedrockShellCells(universe, frame) == M5GameTestSupport.SHELL_CELLS);
            index.confirmed(authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE)));
            int verifiedMark = origin.capture.entries().size();
            ChamberControllerBlock.refreshState(universe, frame.controllerPos());
            var controller = M5GameTestSupport.controller(universe, frame);
            witness.put("verified", gateway.entryStatus(universe, controller) == dev.quantumchamber.chamber.ChamberSessionGateway.EntryVerdict.VERIFIED);
            witness.put("verifiedConverted", M5GameTestSupport.shellMismatches(universe, frame).isEmpty()
                    && M5GameTestSupport.decorationCells(universe, frame).equals(M5GameTestSupport.expectedDecorationCells(frame)));
            // M9 T6 Step 0（T5 品質席 Q-M3）：這次轉換恰記一則投影的 INFO、寫入 192 格（依這座投影 Controller 的位置過濾）。
            var verifiedInfos = projectionShellInfos(origin.capture, verifiedMark, frame);
            witness.put("verifiedInfoOnce", verifiedInfos.size() == 1 && verifiedInfos.getFirst().contains("寫入 192 格"));
            int lamp = M5GameTestSupport.lamp(universe, frame), signal = comparator(universe, frame);
            M5GameTestSupport.bedrockShell(universe, frame);
            ChamberControllerBlock.refreshState(universe, frame.controllerPos());
            witness.put("verifiedConvertedLampAndComparatorKept", M5GameTestSupport.shellMismatches(universe, frame).isEmpty()
                    && M5GameTestSupport.lamp(universe, frame) == lamp && comparator(universe, frame) == signal);
            // 2. 索引退化：未核實、也不是 Dead → 不轉；還原之後轉。
            M5GameTestSupport.bedrockShell(universe, frame);
            M4CandidateTestAccess.set(index, "degraded", SealedReason.AUTHORITY_UNREADABLE);
            witness.put("degradedUnverified", gateway.entryStatus(universe, controller) == dev.quantumchamber.chamber.ChamberSessionGateway.EntryVerdict.UNVERIFIED);
            ChamberControllerBlock.refreshState(universe, frame.controllerPos());
            witness.put("degradedNotConverted", M5GameTestSupport.bedrockShellCells(universe, frame) == M5GameTestSupport.SHELL_CELLS);
            M4CandidateTestAccess.set(index, "degraded", null);
            ChamberControllerBlock.refreshState(universe, frame.controllerPos());
            witness.put("restoredConverted", M5GameTestSupport.shellMismatches(universe, frame).isEmpty());
            // 3. 另一座艙（原艙沒有登記）的 COMPLETE 投影：Dead Chamber → 轉，燈號 5、比較器 0 不變。
            var otherPending = authorities.writeProjection(new ProjectionLedger.Entry(UUID.randomUUID(), id, DimensionRole.OVERWORLD, other.controllerPos(),
                    other.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
            index.confirmed(otherPending);
            witness.put("otherFirstWrite", ProjectionWriter.write(universe, other, ProjectionWriter.Mode.FIRST_WRITE).status() == ProjectionWriter.Status.WRITTEN);
            index.confirmed(authorities.writeProjection(otherPending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE)));
            ChamberControllerBlock.refreshState(universe, other.controllerPos());
            var otherController = M5GameTestSupport.controller(universe, other);
            witness.put("otherIsDead", gateway.entryStatus(universe, otherController) == dev.quantumchamber.chamber.ChamberSessionGateway.EntryVerdict.DEAD
                    && M5GameTestSupport.lamp(universe, other) == 5 && comparator(universe, other) == 0);
            M5GameTestSupport.bedrockShell(universe, other);
            int deadMark = origin.capture.entries().size();
            ChamberControllerBlock.refreshState(universe, other.controllerPos());
            witness.put("deadConvertedLampAndComparatorKept", M5GameTestSupport.shellMismatches(universe, other).isEmpty()
                    && M5GameTestSupport.decorationCells(universe, other).equals(M5GameTestSupport.expectedDecorationCells(other))
                    && M5GameTestSupport.lamp(universe, other) == 5 && comparator(universe, other) == 0);
            var deadInfos = projectionShellInfos(origin.capture, deadMark, other);
            witness.put("deadInfoOnce", deadInfos.size() == 1 && deadInfos.getFirst().contains("寫入 192 格"));
            LOGGER.info("M9_COORDINATOR_SHELL witness={} lamp={} comparator={} infos={}/{}", witness, lamp, signal, verifiedInfos, deadInfos);
            hooks.release();
            context.assertTrue(!witness.containsValue(false), "協調器只轉已核實或 Dead 的 COMPLETE 投影：" + witness
                    + " own=" + M5GameTestSupport.shellMismatches(universe, frame) + " other=" + M5GameTestSupport.shellMismatches(universe, other));
            awaitConvergedThenComplete(context, 1, 20);
        });
    }

    /**
     * V26（spec 6.1.6、[D-34]）：以 fixture 造的舊基岩投影（M8 時期寫的投影：外殼 192 格基岩、門板 {@code panel=0}）在 EXISTING 造訪時，暫停協調器對這座投影的外觀維護
     * （{@code M9TestHooks.pauseProjectionAppearance}；燈號照寫）。D1（DORMANT NEW）準備完成之後：暫停並放回基岩與 {@code panel=0}；暫停接點對外殼
     * 生效的直接證據（T4 品質席提醒）：暫停中刷新一次，192 格仍是基岩、25 格仍是 0（不暫停時協調器會轉，見 {@link #m9_coordinator_converts_loaded_complete_only}；負控把暫停旗標強制
     * 為 false 時這一步失敗），而且這次刷新之後投影已核實（暫停的證據才有意義）。之後以終局 API 移除 D1，D2 選中 EXISTING U、P 由艙外進入：修復恰寫 192＋25 格（「投影=REPAIR（寫入 217 格）」），READY 之前原生存檔 checkpoint 恰一次
     * （當下 D2 仍是 COLLAPSING），之後外殼是合金、逐格等於裝飾表、門板等於公式；再修復一次寫 0 格。D2 沒有 WARN／ERROR。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_old_bedrock_projection_repair_with_pause", tickLimit = 1400)
    public void m9_old_bedrock_projection_repair_with_pause(TestContext context) {
        begin(context, "m9_old_bedrock_projection_repair_with_pause");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid1, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            whenTicks(context, resolved + 1, PREPARE_WAIT_TICKS, () -> !prepared(capture, sid1).isEmpty(), first -> {
                M9TestHooks.pauseProjectionAppearance(context, universe, frame.controllerPos(), hooks);
                oldBedrockProjection(universe, frame);
                witness.put("m8BedrockProjection", M5GameTestSupport.bedrockShellCells(universe, frame) == M5GameTestSupport.SHELL_CELLS
                        && M5GameTestSupport.panelsNot(universe, frame, 0).isEmpty());
                ChamberControllerBlock.refreshState(universe, frame.controllerPos());
                witness.put("pausedRefreshKeepsBedrockShell", M5GameTestSupport.bedrockShellCells(universe, frame) == M5GameTestSupport.SHELL_CELLS
                        && M5GameTestSupport.panelsNot(universe, frame, 0).isEmpty());
                // 暫停的證據要有意義，那一次刷新時投影必須已核實：剛寫出、協調器還沒刷新過的投影由 gateway 核對是未核實（T5 實測），所以在暫停中的刷新之後、同一個 tick 核對。
                witness.put("entryVerifiedWhilePaused", dev.quantumchamber.chamber.ChamberSessions.gateway().entryStatus(universe, M5GameTestSupport.controller(universe, frame))
                        == dev.quantumchamber.chamber.ChamberSessionGateway.EntryVerdict.VERIFIED);
                cleanupFixtures(server, List.of(sid1));
                moveOutside(p, frame);
                var second = origin.own(M5GameTestSupport.existingReceipt(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()),
                        Map.of(p.getUuid(), true), id));
                var sid2 = second.sessionUuid();
                var probe = M5GameTestSupport.installChunkCheckpointProbe(context, universe.getRegistryKey(), 0, call -> M5GameTestSupport.state(journal, sid2), hooks);
                at(context, first + 1, hooks, () -> moveInside(p, frame));
                whenTicks(context, first + 2, 400, () -> !prepared(capture, sid2).isEmpty(), revisited -> {
                    witness.put("repairWroteShellAndPanels", prepared(capture, sid2).getFirst().message().contains("投影=REPAIR（寫入 217 格）"));
                    witness.put("oneCheckpointBeforeTheReady", probe.calls().size() == 1 && probe.calls().getFirst().observed().equals("COLLAPSING"));
                    witness.put("shellIsAlloyWithStrips", M5GameTestSupport.shellMismatches(universe, frame).isEmpty()
                            && M5GameTestSupport.decorationCells(universe, frame).equals(M5GameTestSupport.expectedDecorationCells(frame)));
                    witness.put("panelsFollowTheFormula", M5GameTestSupport.panelMismatches(universe, frame).isEmpty());
                    var again = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.REPAIR);
                    witness.put("repairAgainWritesZero", again.status() == ProjectionWriter.Status.WRITTEN && again.written() == 0);
                    witness.put("noWarnOrError", M5GameTestSupport.noWarnOrError(capture, sid2));
                    LOGGER.info("M9_OLD_BEDROCK_REPAIR_PAUSED ready={} checkpoints={} again={}/{}", prepared(capture, sid2).getFirst().message(), probe.calls().size(),
                            again.status(), again.written());
                    releaseThenComplete(context, hooks, witness, "舊基岩投影的修復（暫停協調器）：" + witness + " shell=" + M5GameTestSupport.shellMismatches(universe, frame),
                            20, () -> M5GameTestSupport.destinationTickets(universe, sid2).isEmpty());
                }, () -> "D2 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid2) + " witness=" + witness, hooks);
            }, () -> "D1 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid1), hooks);
        });
    }

    /**
     * V26（spec 6.1.6，v1.1 技術席 T-M3）：同 {@link #m9_old_bedrock_projection_repair_with_pause}，但不暫停協調器。誰先轉（協調器在 Controller 刷新時，或寫入器在修復時）取決於
     * 同一個 END tick 裡的先後，所以只斷言 READY 時的結果：外殼是合金、逐格等於裝飾表、{@code panel} 等於公式，checkpoint 至多一次（0 或 1 次都合規）；再修復一次寫 0 格。寫入的格數與
     * checkpoint 次數只記在 log。D2 沒有 WARN／ERROR。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_old_bedrock_projection_without_pause", tickLimit = 1400)
    public void m9_old_bedrock_projection_without_pause(TestContext context) {
        begin(context, "m9_old_bedrock_projection_without_pause");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid1, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            whenTicks(context, resolved + 1, PREPARE_WAIT_TICKS, () -> !prepared(capture, sid1).isEmpty(), first -> {
                oldBedrockProjection(universe, frame);
                witness.put("m8BedrockProjection", M5GameTestSupport.bedrockShellCells(universe, frame) == M5GameTestSupport.SHELL_CELLS
                        && M5GameTestSupport.panelsNot(universe, frame, 0).isEmpty());
                cleanupFixtures(server, List.of(sid1));
                moveOutside(p, frame);
                var second = origin.own(M5GameTestSupport.existingReceipt(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()),
                        Map.of(p.getUuid(), true), id));
                var sid2 = second.sessionUuid();
                var probe = M5GameTestSupport.installChunkCheckpointProbe(context, universe.getRegistryKey(), 0, call -> M5GameTestSupport.state(journal, sid2), hooks);
                at(context, first + 1, hooks, () -> moveInside(p, frame));
                whenTicks(context, first + 2, 400, () -> !prepared(capture, sid2).isEmpty(), revisited -> {
                    witness.put("readyShellIsAlloyWithStrips", M5GameTestSupport.shellMismatches(universe, frame).isEmpty()
                            && M5GameTestSupport.decorationCells(universe, frame).equals(M5GameTestSupport.expectedDecorationCells(frame)));
                    witness.put("panelsFollowTheFormula", M5GameTestSupport.panelMismatches(universe, frame).isEmpty());
                    witness.put("atMostOneCheckpoint", probe.calls().size() <= 1);
                    var again = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.REPAIR);
                    witness.put("repairAgainWritesZero", again.status() == ProjectionWriter.Status.WRITTEN && again.written() == 0);
                    witness.put("noWarnOrError", M5GameTestSupport.noWarnOrError(capture, sid2));
                    LOGGER.info("M9_OLD_BEDROCK_REPAIR_UNPAUSED ready={} checkpoints={} again={}/{}", prepared(capture, sid2).getFirst().message(), probe.calls().size(),
                            again.status(), again.written());
                    releaseThenComplete(context, hooks, witness, "舊基岩投影（不暫停協調器）：" + witness + " shell=" + M5GameTestSupport.shellMismatches(universe, frame),
                            20, () -> M5GameTestSupport.destinationTickets(universe, sid2).isEmpty());
                }, () -> "D2 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid2) + " witness=" + witness, hooks);
            }, () -> "D1 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid1), hooks);
        });
    }

    /** M8 時期寫的投影：外殼 192 格放回基岩、門板 25 格改回 {@code panel=0}（授權寫入、不做形狀更新）。 */
    private static void oldBedrockProjection(ServerWorld universe, ChamberFrame frame) {
        M5GameTestSupport.bedrockShell(universe, frame);
        M5GameTestSupport.resetPanels(universe, frame);
    }

    // ---- M9 T6A：外殼裝飾與能量柱（spec 文末修訂 R-3、R-5、R-8；V26、V33） ----

    /**
     * V26（spec 文末修訂 R-10）：T5 時期寫的投影（讀檔時 {@code strip} 被略過，192 格外殼都是一般合金 {@code deco=0}；門板已是公式）在 EXISTING 造訪時，暫停協調器對這座投影的
     * 外觀維護（{@code M9TestHooks.pauseProjectionAppearance}）。D1（DORMANT NEW）準備完成之後：暫停並把外殼改成一般合金；暫停中刷新一次，外殼仍沒有裝飾，而且這次刷新之後投影
     * 已核實（暫停的證據才有意義）。之後以終局 API 移除 D1，D2 選中 EXISTING U、P 由艙外進入：修復恰寫 58 格（「投影=REPAIR（寫入 58 格）」），READY 之前原生存檔 checkpoint
     * 恰一次（當下 D2 仍是 COLLAPSING），之後外殼逐格等於裝飾表；再修復一次寫 0 格。D2 沒有 WARN／ERROR。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_t5_alloy_projection_gets_decorations", tickLimit = 1400)
    public void m9_t5_alloy_projection_gets_decorations(TestContext context) {
        begin(context, "m9_t5_alloy_projection_gets_decorations");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid1, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            whenTicks(context, resolved + 1, PREPARE_WAIT_TICKS, () -> !prepared(capture, sid1).isEmpty(), first -> {
                M9TestHooks.pauseProjectionAppearance(context, universe, frame.controllerPos(), hooks);
                M5GameTestSupport.plainAlloyShell(universe, frame);
                witness.put("t5PlainAlloyProjection", M5GameTestSupport.decorationCells(universe, frame).isEmpty() && M5GameTestSupport.bedrockShellCells(universe, frame) == 0
                        && M5GameTestSupport.panelMismatches(universe, frame).isEmpty());
                ChamberControllerBlock.refreshState(universe, frame.controllerPos());
                witness.put("pausedRefreshKeepsPlainShell", M5GameTestSupport.decorationCells(universe, frame).isEmpty());
                witness.put("entryVerifiedWhilePaused", dev.quantumchamber.chamber.ChamberSessions.gateway().entryStatus(universe, M5GameTestSupport.controller(universe, frame))
                        == dev.quantumchamber.chamber.ChamberSessionGateway.EntryVerdict.VERIFIED);
                cleanupFixtures(server, List.of(sid1));
                moveOutside(p, frame);
                var second = origin.own(M5GameTestSupport.existingReceipt(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()),
                        Map.of(p.getUuid(), true), id));
                var sid2 = second.sessionUuid();
                var probe = M5GameTestSupport.installChunkCheckpointProbe(context, universe.getRegistryKey(), 0, call -> M5GameTestSupport.state(journal, sid2), hooks);
                at(context, first + 1, hooks, () -> moveInside(p, frame));
                whenTicks(context, first + 2, 400, () -> !prepared(capture, sid2).isEmpty(), revisited -> {
                    witness.put("repairWroteTheDecorations", prepared(capture, sid2).getFirst().message().contains("投影=REPAIR（寫入 58 格）"));
                    witness.put("oneCheckpointBeforeTheReady", probe.calls().size() == 1 && probe.calls().getFirst().observed().equals("COLLAPSING"));
                    witness.put("shellAsTheTable", M5GameTestSupport.shellMismatches(universe, frame).isEmpty()
                            && M5GameTestSupport.decorationCells(universe, frame).equals(M5GameTestSupport.expectedDecorationCells(frame)));
                    var again = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.REPAIR);
                    witness.put("repairAgainWritesZero", again.status() == ProjectionWriter.Status.WRITTEN && again.written() == 0);
                    witness.put("noWarnOrError", M5GameTestSupport.noWarnOrError(capture, sid2));
                    LOGGER.info("M9_T5_ALLOY_REPAIR_PAUSED ready={} checkpoints={} again={}/{}", prepared(capture, sid2).getFirst().message(), probe.calls().size(),
                            again.status(), again.written());
                    releaseThenComplete(context, hooks, witness, "T5 時期的合金投影補上裝飾：" + witness + " shell=" + M5GameTestSupport.shellMismatches(universe, frame),
                            20, () -> M5GameTestSupport.destinationTickets(universe, sid2).isEmpty());
                }, () -> "D2 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid2) + " witness=" + witness, hooks);
            }, () -> "D1 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid1), hooks);
        });
    }

    /**
     * T6A Step 0 第 4 點（V26 的朝向）：T5 的投影案都朝北（{@code DormantOrigin}），這一案在 U 另寫一座朝西的投影（{@code resolvedUniverse} 暫停塌縮流程，直接呼叫寫入器；
     * 不在索引裡，協調器不碰）：第一次寫入之後外殼逐格等於裝飾表（test 自己由 local 座標與朝向推得），帶裝飾的恰是表上的 58 格，沒有基岩。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_rotated_projection_decorations", tickLimit = 400)
    public void m9_rotated_projection_decorations(TestContext context) {
        begin(context, "m9_rotated_projection_decorations");
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame;
        var rotated = new ChamberFrame(outside(frame, 35, 6, 0), Direction.WEST);
        resolvedUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            M5GameTestSupport.forceProjectionChunks(universe, rotated, hooks);
            var witness = new LinkedHashMap<String, Boolean>();
            var result = ProjectionWriter.write(universe, rotated, ProjectionWriter.Mode.FIRST_WRITE);
            witness.put("written", result.status() == ProjectionWriter.Status.WRITTEN);
            var mismatches = M5GameTestSupport.shellMismatches(universe, rotated);
            witness.put("shellAsTheTable", mismatches.isEmpty() && M5GameTestSupport.bedrockShellCells(universe, rotated) == 0);
            witness.put("decorationsAsTheTable", M5GameTestSupport.decorationCells(universe, rotated).equals(M5GameTestSupport.expectedDecorationCells(rotated)));
            witness.put("everyCellIsTheSpecTarget", M5GameTestSupport.projectionMismatches(universe, rotated, false).isEmpty());
            LOGGER.info("M9_ROTATED_PROJECTION status={} written={} mismatches={}", result.status(), result.written(), mismatches);
            hooks.release();
            context.assertTrue(!witness.containsValue(false), "朝西投影第一次寫入的裝飾：" + witness + " mismatches=" + mismatches);
            awaitConvergedThenComplete(context, 1, 20);
        });
    }

    /**
     * V33（M5 run）：DORMANT NEW 收據、P 由艙外進入 → PREPARE → PASSAGE_READY。觀察者是兩位非參與者：一位在主世界原艙的門外、一位在 U 投影的門外（都在 32 格內）。
     * <ol>
     * <li>原艙燈號 4（通道開）：直接呼叫 {@code ChamberColumnEmitter.emit}，收到 {@code DUST}、都在原艙的能量柱三格內、count=0。</li>
     * <li>投影艙：投影 Controller 上方（艙外 local (3,7,0)）放紅石塊並刷新（比照 {@link #m9_lamp_change_then_repair_writes_zero}），燈號是 3 或 4（實際值記在 log）；emit 收到投影能量柱
     *     三格內的 {@code DUST}。另一個燈號（3 或 4）以授權寫入改 Controller 的燈號、同一個 tick 直接 emit：同樣收到（emitter 只讀方塊的燈號，不看 instanceKind、不讀 registry；
     *     B6 要這一站自己的旅程提交 PASSAGE_READY，M5 run 造不出來，所以這一步由 fixture 寫燈號）。</li>
     * <li>Dead Chamber（燈號 5）：在 U 另寫一座原艙沒有登記的 COMPLETE 投影（比照 {@link #m9_coordinator_converts_loaded_complete_only}），刷新之後燈號 5；U 的觀察者移到它的門外，
     *     emit：沒有 {@code DUST}。</li>
     * </ol>
     * 收到的所有粒子封包以 T12A 的辨認條件過濾都是空集合。最後 P 在原艙這一側以 bulkhead 關門結束通道。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_column_passage_and_projection", tickLimit = 900)
    public void m9_column_passage_and_projection(TestContext context) {
        begin(context, "m9_column_passage_and_projection");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame;
        var p = origin.player();
        var originWatcher = M5UniverseSupport.extraPlayer(context, hooks, frame);
        var other = new ChamberFrame(outside(frame, 35, 6, 0), frame.outwardFacing());
        passageToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var universeWatcher = M5UniverseSupport.extraPlayer(context, hooks, frame);
            whenTicks(context, resolved + 1, 400, () -> M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY"), readyAt -> {
                // CI 48760637330：U 的觀察者等到 PASSAGE_READY 之後才進 U（等待期間它周圍的 U 區塊生成會和 PREPARE 的預載搶時間）；第一次用它收投影粒子在下面第 2 步。
                standAt(universeWatcher.player(), universe, frame, 3.5, 1, -3.5);
                universeWatcher.player().setNoGravity(true);
                var pos = frame.controllerPos();
                // 1. 原艙燈號 4。
                witness.put("originLampFour", M5GameTestSupport.lamp(world, frame) == 4);
                var originDust = column(originWatcher, world, pos);
                witness.put("originColumn", !originDust.isEmpty() && M5GameTestSupport.dustInsideCells(originDust, M5GameTestSupport.columnCells(frame)));
                // 2. 投影艙：供電之後的燈號（3 或 4），另一個燈號由 fixture 寫入。
                var power = outside(frame, 3, 7, 0);
                hooks.add(() -> universe.setBlockState(power, Blocks.AIR.getDefaultState()));
                universe.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState());
                ChamberControllerBlock.refreshState(universe, pos);
                int natural = M5GameTestSupport.lamp(universe, frame);
                witness.put("projectionLampThreeOrFour", natural == 3 || natural == 4);
                var naturalDust = column(universeWatcher, universe, pos);
                witness.put("projectionColumnNatural", !naturalDust.isEmpty() && M5GameTestSupport.dustInsideCells(naturalDust, M5GameTestSupport.columnCells(frame)));
                int written = natural == 4 ? 3 : 4;
                var lampState = universe.getBlockState(pos).with(ChamberControllerBlock.LAMP, written);
                ChamberProtectionService.get().authorizedMutation(universe, pos, () -> universe.setBlockState(pos, lampState, Block.NOTIFY_LISTENERS | Block.FORCE_STATE));
                witness.put("projectionLampWritten", M5GameTestSupport.lamp(universe, frame) == written);
                var writtenDust = column(universeWatcher, universe, pos);
                witness.put("projectionColumnWritten", !writtenDust.isEmpty() && M5GameTestSupport.dustInsideCells(writtenDust, M5GameTestSupport.columnCells(frame)));
                ChamberControllerBlock.refreshState(universe, pos);
                // 3. Dead Chamber：沒有能量柱。
                M5GameTestSupport.forceProjectionChunks(universe, other, hooks);
                witness.put("otherProjectionComplete", completeProjection(server, universe, other, UUID.randomUUID(), id));
                ChamberControllerBlock.refreshState(universe, other.controllerPos());
                witness.put("otherIsDead", M5GameTestSupport.lamp(universe, other) == 5);
                standAt(universeWatcher.player(), universe, other, 3.5, 1, -3.5);
                var deadDust = column(universeWatcher, universe, other.controllerPos());
                witness.put("deadNoColumn", deadDust.isEmpty());
                // 對照：同一位觀察者在同一個位置，這座投影的燈號由 fixture 改成 3 時收得到，否則上一步沒有意義。之後刷新改回協調器的燈號。
                var otherPos = other.controllerPos();
                var otherLit = universe.getBlockState(otherPos).with(ChamberControllerBlock.LAMP, 3);
                ChamberProtectionService.get().authorizedMutation(universe, otherPos, () -> universe.setBlockState(otherPos, otherLit, Block.NOTIFY_LISTENERS | Block.FORCE_STATE));
                witness.put("deadWatcherInRange", !column(universeWatcher, universe, otherPos).isEmpty());
                ChamberControllerBlock.refreshState(universe, otherPos);
                witness.put("otherBackToDead", M5GameTestSupport.lamp(universe, other) == 5);
                witness.put("participantClosesTheDoor", interact(world, local(frame, 3, 3, 0), p).isAccepted());
                LOGGER.info("M9_COLUMN_M5 witness={} naturalProjectionLamp={} written={} dust={}/{}/{}/{}", witness, natural, written, originDust.size(), naturalDust.size(),
                        writtenDust.size(), deadDust.size());
                releaseThenComplete(context, hooks, witness, "能量柱（原艙通道開、投影艙 3 與 4、Dead 沒有）：" + witness, 20, () -> true);
            }, () -> "沒有提交 PASSAGE_READY：record=" + M5GameTestSupport.state(journal, sid) + " lamp=" + M5GameTestSupport.lamp(world, frame), hooks);
        });
    }

    /**
     * 先讀掉觀察者已收到的封包，直接呼叫 {@code ChamberColumnEmitter.emit(world, controllerPos)}，回傳這次收到的能量柱（{@code DUST}）封包；收到的所有粒子封包以 T12A 的辨認條件
     * 過濾必須是空集合，否則丟出（V33）。
     */
    private static List<net.minecraft.network.packet.s2c.play.ParticleS2CPacket> column(ConnectedGameTestPlayer watcher, ServerWorld world, BlockPos controllerPos) {
        watcher.drainOutbound(net.minecraft.network.packet.s2c.play.ParticleS2CPacket.class);
        dev.quantumchamber.chamber.ChamberColumnEmitter.emit(world, controllerPos);
        var packets = watcher.drainOutbound(net.minecraft.network.packet.s2c.play.ParticleS2CPacket.class);
        if (!M5GameTestSupport.arrivalEffectLike(packets).isEmpty()) throw new net.minecraft.test.GameTestException("M9_COLUMN_LOOKS_LIKE_ARRIVAL：能量柱被 T12A 的條件辨認成特效");
        return M5GameTestSupport.dustPackets(packets);
    }

    /**
     * {@code capture} 第 {@code mark} 則之後、協調器記的投影外殼轉換 INFO（「投影艙的外殼轉成自適應合金：寫入 N 格（world=… pos=…）」），只留這座投影（Controller 的位置）的
     * （M9 T6 Step 0，T5 品質席 Q-M3）。
     */
    private static List<String> projectionShellInfos(LogCapture capture, int mark, ChamberFrame frame) {
        var entries = capture.entries();
        return entries.subList(Math.min(mark, entries.size()), entries.size()).stream()
                .filter(entry -> entry.level() == Level.INFO && entry.message().contains("投影艙的外殼轉成自適應合金")
                        && entry.message().contains("pos=" + frame.controllerPos()))
                .map(LogCapture.Entry::message).toList();
    }

    /** 這座艙 Controller 的比較器輸出。 */
    private static int comparator(ServerWorld world, ChamberFrame frame) {
        var pos = frame.controllerPos();
        return world.getBlockState(pos).getComparatorOutput(world, pos);
    }

    /** 正式的 session gateway（{@code SuperpositionSessionManager}）。 */
    private static dev.quantumchamber.superposition.SuperpositionSessionManager gate() {
        return (dev.quantumchamber.superposition.SuperpositionSessionManager) dev.quantumchamber.chamber.ChamberSessions.gateway();
    }

    /**
     * 移除投影 7×7×7 外擴 8 格內的非玩家實體，回傳移除的數目（T13 Step 0，T12A 窄審 F1-TESTS-02；比照 M7 V23 {@code clearSite} 的實體部分）。只在第一次寫入之前、
     * {@code holdEntityStorage} 還擋著寫入，而且 {@link #entityStorageLoaded} 成立時呼叫：之後才從磁碟讀回的實體不會漏掉。移除之前先 {@code Clearable.clear}（T14 Step 0，
     * T13 Step 0 窄審 S0-M-1；比照 production 的 {@code ProjectionArrival.remove}）。
     */
    private static int clearEntities(ServerWorld world, ChamberFrame frame) {
        int cleared = 0;
        for (var entity : world.getEntitiesByClass(Entity.class, box(frame).expand(8), other -> !(other instanceof PlayerEntity))) {
            Clearable.clear(entity);
            entity.discard();
            cleared++;
        }
        return cleared;
    }

    /** 投影 7×7×7 外擴 4 格內 {@code item} 的掉落物總數；有任何一個的 bbox 不完整在 interior 內時回 -1（M8 T12A：第一次出現的死者的東西移進 interior）。 */
    private static int dropsInside(ServerWorld world, ChamberFrame frame, Item item) {
        var interior = ChamberGeometry.interiorBox(frame);
        int count = 0;
        for (var drop : world.getEntitiesByClass(ItemEntity.class, box(frame).expand(4), entity -> entity.getStack().isOf(item))) {
            var b = drop.getBoundingBox();
            if (b.minX < interior.minX || b.maxX > interior.maxX || b.minY < interior.minY || b.maxY > interior.maxY || b.minZ < interior.minZ || b.maxZ > interior.maxZ) return -1;
            count += drop.getStack().getCount();
        }
        return count;
    }

    /** 磁碟上這位玩家的 playerdata（{@link M5CollapseDiskEvidence#playerSave}）；讀不到時丟出，由 callback 轉成 test 失敗。 */
    private static M5CollapseDiskEvidence.PlayerSave playerSave(ServerWorld world, UUID player) {
        try {
            return M5CollapseDiskEvidence.playerSave(world.getServer().getSavePath(WorldSavePath.ROOT), player);
        } catch (IOException failure) { throw new IllegalStateException("playerdata 讀取失敗：" + player, failure); }
    }

    /** 這個 session「已修復 N 格」的 INFO 數（帶 LOG_MARKER）。 */
    private static int repairedInfos(LogCapture capture, UUID sid) {
        return capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), "已修復", sid.toString()).size();
    }

    /** 投影的不變量 cell 中已經是 spec 目標的格與方塊狀態（診斷用）。 */
    private static List<String> matchedShellCells(ServerWorld world, ChamberFrame frame) {
        var result = new ArrayList<String>();
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
            if (!ChamberGeometry.isShellCell(x, y, z)) continue;
            var pos = local(frame, x, y, z);
            if (world.getBlockState(pos).equals(M5GameTestSupport.projectionTarget(frame, x, y, z))) result.add(x + "," + y + "," + z + "=" + world.getBlockState(pos));
        }
        return result;
    }

    /** 這個 session「PREPARE 持續等待超過 600 ticks」的 WARN（帶 LOG_MARKER）。 */
    private static List<LogCapture.Entry> prepareWaitWarnings(LogCapture capture, UUID sid) {
        return capture.marked(Level.WARN, CollapseService.LOG_MARKER.getName(), "PREPARE 持續等待超過", sid.toString());
    }

    /** 投影的 7×7×7 涵蓋的 chunk（test 自己算，不讀 production）。 */
    private static Set<ChunkPos> volumeChunks(ChamberFrame frame) {
        var bounds = ChamberGeometry.bounds(frame);
        var chunks = new HashSet<ChunkPos>();
        for (int x = bounds.getMinX(); x <= bounds.getMaxX(); x++) for (int z = bounds.getMinZ(); z <= bounds.getMaxZ(); z++) chunks.add(new ChunkPos(new BlockPos(x, 0, z)));
        return Set.copyOf(chunks);
    }

    /** 外框 11×11×11（local −2..8）涵蓋的 chunk（test 自己由各格推得，不讀 production；第一次寫入那一段的 checkpoint，電路複製 spec 3.9）。 */
    private static Set<ChunkPos> outerChunks(ChamberFrame frame) {
        var chunks = new HashSet<ChunkPos>();
        for (int x = -2; x <= 8; x++) for (int z = -2; z <= 8; z++) chunks.add(new ChunkPos(outside(frame, x, 0, z)));
        return Set.copyOf(chunks);
    }

    /** 第一則「目的世界預載完成」記下的等待 tick 數；沒有時為 -1。 */
    private static int preloadWaitedTicks(LogCapture capture, UUID sid) {
        var all = preloaded(capture, sid);
        if (all.isEmpty()) return -1;
        var matcher = Pattern.compile("等了 (\\d+) ticks").matcher(all.getFirst().message());
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : -1;
    }

    /** inert 的 PROJECTION：仍在世界上、PROJECTION、INVALID、比較器 0、沒有 chamber UUID。 */
    private static boolean inertProjection(ServerWorld world, ChamberControllerBlockEntity controller) {
        return inWorld(world, controller) && controller.instanceKind() == ChamberInstanceKind.PROJECTION && inert(world, controller);
    }

    /** 未知的 foreign Controller：仍在世界上、refresh 過、ORIGIN（預設值）、INVALID、比較器 0、沒有 chamber UUID。 */
    private static boolean foreign(ServerWorld world, ChamberControllerBlockEntity controller) {
        return inWorld(world, controller) && controller.powerInitialized()
                && controller.instanceKind() == ChamberInstanceKind.ORIGIN && inert(world, controller);
    }

    private static boolean inWorld(ServerWorld world, ChamberControllerBlockEntity controller) {
        return !controller.isRemoved() && world.getBlockEntity(controller.getPos()) == controller;
    }

    private static boolean inert(ServerWorld world, ChamberControllerBlockEntity controller) {
        return controller.chamberState() == ChamberState.INVALID && controller.chamberUuid() == null
                && world.getBlockState(controller.getPos()).getComparatorOutput(world, controller.getPos()) == 0;
    }

    /** 玩家手上的方塊放在 {@code below} 的上方（原版 {@code interactBlock}，打在頂面）。 */
    private static void placeOnTop(ServerPlayerEntity player, ServerWorld world, BlockPos below) {
        var hit = new BlockHitResult(Vec3d.ofCenter(below).add(0, 0.5, 0), Direction.UP, below, false);
        player.interactionManager.interactBlock(player, world, player.getMainHandStack(), Hand.MAIN_HAND, hit);
    }

    /** 在 {@code at} 放一台朝向相鄰 {@code facing} 的活塞，再在 {@code power} 放紅石塊供電；回傳活塞的位置。 */
    private static BlockPos piston(ServerWorld world, BlockPos at,
            BlockPos facing, BlockPos power) {
        world.setBlockState(at, Blocks.PISTON.getDefaultState().with(PistonBlock.FACING, toward(at, facing)));
        world.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState());
        return at;
    }

    /**
     * F4b-1 的 fixture：原艙上的 DORMANT NEW 收據，P 由艙外進入 → 提交 COLLAPSING → RESOLVE 建立並物化宇宙 U。RESOLVE 完成之後，先以
     * {@code M5TestHooks.suspendCollapse} 暫停這個 session 的塌縮流程，再以那個 tick、U 的 world、session 與 U 呼叫 {@code ready}：F4b-2 起，RESOLVE 之後的下一個
     * tick（P 仍在艙內、已供電）閘門成立、塌縮流程自己預載並寫投影；F4b-1 的 test 自己以寫入器與權威操作同一個位置的投影，所以在第一次閘門評估之前暫停
     * （偵測 RESOLVE 完成的 callback 在它之後的 test tick 執行，早於那個 tick 的 {@code END_SERVER_TICK}）。收尾時 DormantOrigin 以終局 API 移除收據
     * （宇宙保留，catalog 增量 1）。
     */
    private static void resolvedUniverse(TestContext context, DormantOrigin origin, M2CorridorGameTests.TestHooks hooks, ResolvedUniverse ready) {
        newCollapse(context, origin, hooks, true, List.of(), ready);
    }

    /** 由 {@code from} 指向相鄰的 {@code to} 的方向。 */
    private static Direction toward(BlockPos from, BlockPos to) {
        return Objects.requireNonNull(Direction.fromVector(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ()),
                "不相鄰");
    }

    /** 投影的 7×7×7 外框（整格）。 */
    private static Box box(ChamberFrame frame) {
        var bounds = ChamberGeometry.bounds(frame);
        return new Box(bounds.getMinX(), bounds.getMinY(), bounds.getMinZ(), bounds.getMaxX() + 1, bounds.getMaxY() + 1, bounds.getMaxZ() + 1);
    }

    /** {@code area} 內的掉落物數。 */
    private static int items(ServerWorld world, Box area) {
        return world.getEntitiesByClass(ItemEntity.class, area, entity -> true).size();
    }

    /** 投影 7×7×7 的 343 格目前的方塊狀態（依區域座標順序）。 */
    private static List<BlockState> cells(ServerWorld world, ChamberFrame frame) {
        var result = new ArrayList<BlockState>();
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) result.add(world.getBlockState(local(frame, x, y, z)));
        return result;
    }

    /** 把玩家移到投影區域座標 (x, y, z) 的位置（同一個世界或跨世界）。 */
    private static void standAt(ServerPlayerEntity player, ServerWorld world,
            ChamberFrame frame, double x, double y, double z) {
        var at = ChamberSpaceCoordinates.position(frame, x, y, z);
        player.teleport(world, at.x, at.y, at.z, Set.of(), 0, 0);
        player.setVelocity(Vec3d.ZERO);
    }

    /** 以授權寫入損壞兩格不變量 cell（一格 AIR、一格石頭）；{@code closeDoor} 時另把 25 格門關上。 */
    private static void damage(ServerWorld world, ChamberFrame frame, BlockPos holed,
            BlockPos stoned, boolean closeDoor) {
        ChamberProtectionService.get().authorizedMutation(() -> {
            world.setBlockState(holed, Blocks.AIR.getDefaultState());
            world.setBlockState(stoned, Blocks.STONE.getDefaultState());
            if (closeDoor) for (var cell : M5GameTestSupport.door(frame)) {
                world.setBlockState(cell, QuantumBulkheadBlock.withOpen(world.getBlockState(cell), false));
            }
        });
    }

    // ---------------------------------------------------------------- M9 T6：生存挖掘與放置（spec 6.1.7；V27 的 [P-3] 子情境、V28）
    // M9 提示的 key 以字面值斷言（不讀 production 常數）。開始挖用原生 START_DESTROY_BLOCK（Fabric 在開頭觸發 AttackBlockCallback），callback 的回傳值另以
    // AttackBlockCallback.EVENT.invoker() 直接呼叫核對；挖完直接呼叫 tryBreakBlock（原版 finishMining 呼叫的就是它；Fabric 的 BEFORE 注入在它的 onBreak 之前）。

    private static final String MINE_REFUSED = "message.quantumchamber.m9.mine_refused";
    private static final String MINE_REFUSED_PROJECTION = "message.quantumchamber.m9.mine_refused_projection";
    private static final String PLACE_REFUSED = "message.quantumchamber.m9.place_refused";
    private static final String DISMANTLE_REQUIRES_CREATIVE = "message.quantumchamber.maintenance.dismantle_requires_creative";
    /** V28 的走廊格：走廊世界（{@code SuperpositionWorld.KEY}，y 0～255）裡遠離任何走廊頁的位置（這個 test 期間沒有走廊 session，沒有受保護的租約）。 */
    private static final BlockPos CORRIDOR_SPOT = new BlockPos(-50_000, 64, -50_000);

    /**
     * V27（plan [P-3]：「同艙另一端有旅程」）：原艙 A（{@code DormantOrigin}，合金 fixture）登記、斷電協調到 OFF（保護解除）之後，同艙另一端開始旅程（{@code claimProvisional}：
     * 暫占，撤銷 A 在記憶體裡的核對結果；presence BUSY）。生存玩家用鐵鎬：
     * <ul>
     * <li>挖外殼：開始挖被拒（{@code AttackBlockCallback} 回 FAIL、恰一則 {@code m9.mine_refused}），挖完也被 BEFORE 拒絕；方塊仍在、沒有掉落、不扣耐久。</li>
     * <li>挖控制器：{@code permitsRemoval} 為假；開始挖被拒（沒有創造模式拆除的字句），挖完也被拒；控制器仍在、registry 紀錄不變，沒有孤兒紀錄。</li>
     * <li>下一次協調（BUSY → power state RETURNING）之後挖控制器仍被拒。</li>
     * </ul>
     * 收尾時取消暫占。沒有配置宇宙，catalog 增量 0。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_other_end_trip_blocks_mining_and_dismantle", tickLimit = 400)
    public void m9_other_end_trip_blocks_mining_and_dismantle(TestContext context) {
        begin(context, "m9_other_end_trip_blocks_mining_and_dismantle");
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var world = context.getWorld(); var server = world.getServer(); var frame = origin.frame;
        var pos = frame.controllerPos();
        var shell = local(frame, 0, 3, 0);
        origin.whenRegistered((registered, chamber) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var registry = ChamberRegistryState.get(server).registry();
            context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
            ChamberControllerBlock.refreshState(world, pos);
            context.assertTrue(registry.records().get(chamber).powerState() == dev.quantumchamber.chamber.ChamberPowerState.OFF
                    && ChamberProtectionService.get().mayMutate(world, shell), "M9_T6_PRECONDITION：斷電協調到 OFF、保護解除");
            var miner = origin.connection;
            survival(miner, Items.IRON_PICKAXE);
            var sid = UUID.randomUUID();
            context.assertTrue(gate().claimProvisional(server, chamber, sid), "M9_T6_PRECONDITION：同艙另一端暫占");
            hooks.add(() -> gate().cancelProvisional(server, chamber, sid));
            context.assertTrue(!ChamberProtectionService.get().mayMutate(world, shell)
                    && dev.quantumchamber.chamber.ChamberSessions.localPresence(world, pos) == dev.quantumchamber.chamber.ChamberSessionGateway.Presence.BUSY,
                    "M9_T6_PRECONDITION：暫占撤銷了核對（受保護）、presence BUSY");
            var record = registry.records().get(chamber);
            var entity = M5GameTestSupport.controller(world, frame);
            witness.put("shellRefused", refusedMining(miner, world, shell, ModBlocks.ADAPTIVE_ALLOY, MINE_REFUSED));
            witness.put("removalNotPermitted", !dev.quantumchamber.chamber.ChamberCollapsePort.roots().permitsRemoval(registry, chamber));
            witness.put("controllerRefused", refusedMining(miner, world, pos, ModBlocks.CHAMBER_CONTROLLER, MINE_REFUSED));
            witness.put("registryUnchanged", record.equals(registry.records().get(chamber)));
            witness.put("noOrphanRecord", M5GameTestSupport.controller(world, frame) == entity && !entity.isRemoved() && chamber.equals(entity.chamberUuid()));
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("busyRefreshReturning", registry.records().get(chamber).powerState() == dev.quantumchamber.chamber.ChamberPowerState.RETURNING
                    && !ChamberProtectionService.get().mayMutate(world, shell));
            witness.put("controllerStillRefused", refusedMining(miner, world, pos, ModBlocks.CHAMBER_CONTROLLER, MINE_REFUSED)
                    && registry.records().containsKey(chamber));
            LOGGER.info("M9_OTHER_END_TRIP witness={} power={}", witness, registry.records().get(chamber).powerState());
            hooks.release();
            context.assertTrue(!witness.containsValue(false), "同艙另一端有旅程時挖不動、拆不了：" + witness);
            awaitConvergedThenComplete(context, 0, 20);
        });
    }

    /**
     * V27（plan [P-3]：拆控制器之後投影 lamp＝5、A9）：原艙 A（{@code DormantOrigin}）經 NEW 塌縮建立宇宙 U（{@code resolvedUniverse}，暫停塌縮流程），test 在 U 寫這座艙的
     * COMPLETE 投影（PENDING → 寫入 → COMPLETE，比照 {@link #m9_coordinator_converts_loaded_complete_only}），刷新之後投影已核實。之後以終局 API 移除這個 session，改寫一筆舊列的
     * 永久封存（EXISTING_INELIGIBLE；presence COLLAPSE、只剩永久封存）：
     * <ol>
     * <li>只停用、還有電：協調之後仍受保護，生存玩家開始挖外殼就被拒（{@code m9.mine_refused}）。</li>
     * <li>斷電：解除的那一次協調 OFF、比較器 0、保護解除（A9）。生存玩家用鐵鎬挖外殼，掉回一般合金；挖控制器，經 {@code dismantleOrigin} 拆除（registry 移除、恰掉一個控制器、
     *     沒有 block entity 資料）。</li>
     * <li>這座艙的投影刷新之後是 Dead Chamber：lamp＝5。</li>
     * </ol>
     * catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_dismantle_makes_projection_dead_and_a9_minable", tickLimit = 600)
    public void m9_dismantle_makes_projection_dead_and_a9_minable(TestContext context) {
        begin(context, "m9_dismantle_makes_projection_dead_and_a9_minable");
        var world = context.getWorld(); var server = world.getServer();
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame;
        var pos = frame.controllerPos();
        var shell = local(frame, 0, 3, 0);
        resolvedUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            var witness = new LinkedHashMap<String, Boolean>();
            var registry = ChamberRegistryState.get(server).registry();
            var lifecycle = new dev.quantumchamber.chamber.ChamberLifecycleService(registry);
            hooks.add(() -> lifecycle.setEnabled(chamber, true));
            var gateway = dev.quantumchamber.chamber.ChamberSessions.gateway();
            witness.put("projectionComplete", completeProjection(server, universe, frame, chamber, id));
            ChamberControllerBlock.refreshState(universe, pos);
            witness.put("projectionVerified", gateway.entryStatus(universe, M5GameTestSupport.controller(universe, frame))
                    == dev.quantumchamber.chamber.ChamberSessionGateway.EntryVerdict.VERIFIED);
            // 改成只剩舊列的永久封存。
            cleanupFixtures(server, List.of(sid));
            moveOutside(origin.player(), frame);
            M5GameTestSupport.sealedFixture(server, M4CandidateTestAccess.origin(chamber, pos), Map.of(UUID.randomUUID(), true), SealedReason.EXISTING_INELIGIBLE, origin.owned);
            context.assertTrue(dev.quantumchamber.chamber.ChamberSessions.localPresence(world, pos) == dev.quantumchamber.chamber.ChamberSessionGateway.Presence.COLLAPSE
                    && gate().permanentlySealedOnly(server, chamber), "M9_T6_PRECONDITION：只剩舊列的永久封存（presence COLLAPSE）");
            var miner = origin.connection;
            survival(miner, Items.IRON_PICKAXE);
            // 1. 只停用、還有電。
            context.assertTrue(lifecycle.setEnabled(chamber, false), "管理員停用原艙");
            ChamberControllerBlock.refreshState(world, pos);
            context.assertTrue(world.isReceivingRedstonePower(pos) && registry.records().get(chamber).powerState() != dev.quantumchamber.chamber.ChamberPowerState.OFF,
                    "M9_T6_PRECONDITION：停用、仍有電（還沒解除）");
            witness.put("disabledPoweredRefused", refusedStart(miner, world, shell, MINE_REFUSED) && world.getBlockState(shell).isOf(ModBlocks.ADAPTIVE_ALLOY));
            // 2. 斷電：A9。
            context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("a9Released", registry.records().get(chamber).powerState() == dev.quantumchamber.chamber.ChamberPowerState.OFF && comparator(world, frame) == 0
                    && ChamberProtectionService.get().mayMutate(world, shell));
            witness.put("a9ShellMinedBack", minedBack(miner, world, shell, dev.quantumchamber.registry.ModItems.ADAPTIVE_ALLOY));
            witness.put("a9ControllerDismantled", dismantledSurvival(miner, world, pos, chamber));
            // 3. 投影變成 Dead Chamber。
            ChamberControllerBlock.refreshState(universe, pos);
            witness.put("projectionDead", gateway.entryStatus(universe, M5GameTestSupport.controller(universe, frame)) == dev.quantumchamber.chamber.ChamberSessionGateway.EntryVerdict.DEAD
                    && M5GameTestSupport.lamp(universe, frame) == 5);
            LOGGER.info("M9_DISMANTLE_A9 witness={} lamp={}", witness, M5GameTestSupport.lamp(universe, frame));
            hooks.release();
            context.assertTrue(!witness.containsValue(false), "A9 挖得動、拆得了，拆掉之後投影是 Dead Chamber：" + witness);
            awaitConvergedThenComplete(context, 1, 20);
        });
    }

    /**
     * V28（[D-36]、[D-44]，v1.1 技術席 T-M4）：平行宇宙與走廊裡三種方塊挖不動。{@code resolvedUniverse} 之後 test 在 U 寫這座艙的 COMPLETE 投影，一位生存玩家（鐵鎬）站在
     * 投影艙內：
     * <ul>
     * <li>投影艙的合金、艙門、控制器：{@code calcBlockBreakingDelta}＝0（同一格在主世界的原艙是同一種方塊、不是 0：維度閘門，不是硬度）；{@code AttackBlockCallback} 回 FAIL；
     *     原生開始挖恰一則 {@code m9.mine_refused_projection}、沒有 {@code m9.mine_refused} 或 {@code maintenance.dismantle_requires_creative}；方塊仍在。</li>
     * <li>走廊的艙門：走廊世界裡一格艙門（{@link #CORRIDOR_SPOT}，授權寫入、強制載入那個 chunk），玩家移到它前面：同上（閘門只看維度）。</li>
     * </ul>
     * catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_universe_blocks_unminable", tickLimit = 400)
    public void m9_universe_blocks_unminable(TestContext context) {
        begin(context, "m9_universe_blocks_unminable");
        var world = context.getWorld(); var server = world.getServer();
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame;
        resolvedUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            var witness = new LinkedHashMap<String, Boolean>();
            witness.put("projectionComplete", completeProjection(server, universe, frame, chamber, id));
            var connection = M5UniverseSupport.extraPlayer(context, hooks, frame);
            var p = connection.player();
            survival(connection, Items.IRON_PICKAXE);
            standAt(p, universe, frame, 3.5, 1, 3.5);
            p.setNoGravity(true);
            for (var cell : List.of(local(frame, 0, 3, 0), local(frame, 3, 3, 0), frame.controllerPos())) {
                var block = universe.getBlockState(cell).getBlock();
                var label = block.getTranslationKey();
                witness.put("zeroDelta " + label, universe.getBlockState(cell).calcBlockBreakingDelta(p, universe, cell) == 0.0F);
                witness.put("vanillaNotZero " + label, world.getBlockState(cell).isOf(block) && world.getBlockState(cell).calcBlockBreakingDelta(p, world, cell) > 0.0F);
                witness.put("refused " + label, refusedStart(connection, universe, cell, MINE_REFUSED_PROJECTION) && universe.getBlockState(cell).isOf(block));
            }
            // 走廊的艙門。
            var corridor = server.getWorld(dev.quantumchamber.superposition.SuperpositionWorld.KEY);
            var door = CORRIDOR_SPOT;
            corridorChunk(corridor, door, hooks);
            ChamberProtectionService.get().authorizedMutation(() -> corridor.setBlockState(door, ModBlocks.QUANTUM_BULKHEAD.getDefaultState()));
            hooks.add(() -> ChamberProtectionService.get().authorizedMutation(() -> corridor.setBlockState(door, Blocks.AIR.getDefaultState())));
            p.teleport(corridor, door.getX() + 0.5, door.getY(), door.getZ() - 1.5, Set.of(), 0, 0);
            p.setVelocity(Vec3d.ZERO);
            witness.put("corridorZeroDelta", corridor.getBlockState(door).calcBlockBreakingDelta(p, corridor, door) == 0.0F);
            witness.put("corridorRefused", refusedStart(connection, corridor, door, MINE_REFUSED_PROJECTION) && corridor.getBlockState(door).isOf(ModBlocks.QUANTUM_BULKHEAD));
            LOGGER.info("M9_UNIVERSE_UNMINABLE witness={}", witness);
            hooks.release();
            context.assertTrue(!witness.containsValue(false), "平行宇宙與走廊裡挖不動：" + witness);
            awaitConvergedThenComplete(context, 1, 20);
        });
    }

    /**
     * V28（[D-37]，v1.1 規格席 S-M6）：生存模式。{@code resolvedUniverse} 之後在 U 寫一座投影（只為了有地板與艙內空間），玩家站在投影艙內：三種方塊都放不下、物品不消耗、
     * 恰一則 {@code m9.place_refused}；走廊世界（{@link #CORRIDOR_SPOT} 的石頭上）同樣；主世界照常放得下（物品消耗一個、沒有 M9 提示）。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_place_refused_survival", tickLimit = 400)
    public void m9_place_refused_survival(TestContext context) {
        placeRefused(context, "m9_place_refused_survival", GameMode.SURVIVAL);
    }

    /** V28（[D-37]、[Ctl-fix2-4]）：同 {@link #m9_place_refused_survival}，創造模式（宇宙與走廊裡也放不下；主世界照常放得下，創造模式不消耗物品）。catalog 增量 1。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_place_refused_creative", tickLimit = 400)
    public void m9_place_refused_creative(TestContext context) {
        placeRefused(context, "m9_place_refused_creative", GameMode.CREATIVE);
    }

    // ---- M9 T12：原地重建，新艙接管舊外殼（spec 4、V13、V14、V23；fixture 是 M9TakeoverFixture） ----

    /**
     * M9 T12 V13（spec 4.2～4.4、[D-8]、[D-25]、[D-26]、[D-42]；被接管者 COMPLETE、Controller 在）：原艙 X 以 NEW 正式塌縮到宇宙 U（COMPLETE），之後拆除 X、同位置同朝向重建 Y
     * （{@link M9TakeoverFixture#rebuilt}）。U 的 interior 放一個裝了物品的箱子、一位非旁觀玩家 Q 站在 interior；外殼缺一格、25 格門關上（修復有格可寫），協調器對 U 的外觀維護暫停
     * （修復的格數才確定）。Y 選 EXISTING U 出發：沒有 SEALED；ledger 的 (X,U) 是 SUPERSEDED（SupersededBy＝Y），(Y,U) 是 COMPLETE、位置相同；保護索引的 uniqueSite 回 (Y,U)；
     * 箱子內容逐項相同；Q 全程活著、位置不變；沒有「投影艙第一次出現」；修復寫入的格數等於與目標不同的不變量 cell 數（26），READY 之前 checkpoint 恰一次；接管的 INFO 恰一則；
     * U 的外殼逐格等於文末修訂 R-3 的表（V26 末句）；刷新之後 U 的投影以 Y 的端點核實、燈號不是 Dead。P 跨過通道之後收到 {@code m5.arrived_existing}。catalog 增量 1（只有 U）。
     * 對照組（位置偏 3 格、只相交）照舊 PROJECTION_CONFLICT，是既有的 {@link #prepare_seals_a_conflict_when_another_chamber_completed_an_overlapping_projection}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_takeover_complete_controller_present", tickLimit = 2400)
    public void m5_universe_m9_takeover_complete_controller_present(TestContext context) {
        begin(context, "m5_universe_m9_takeover_complete_controller_present");
        var hooks = new M2CorridorGameTests.TestHooks();
        M9TakeoverFixture.rebuilt(context, hooks, M9TakeoverFixture.Old.COMPLETE, M9TakeoverFixture.NO_ROWS, stage -> {
            var u = stage.universe(); var frame = stage.frame(); var journal = stage.journal(); var capture = stage.capture();
            var witness = new LinkedHashMap<String, Boolean>();
            var chest = M9TakeoverFixture.chest(u, frame, 2, 1, 2, List.of(new ItemStack(Items.DIAMOND, 5), new ItemStack(Items.EMERALD, 3)));
            var kept = M9TakeoverFixture.contents(u, chest);
            var q = M9TakeoverFixture.bystander(stage, 4.5, 1, 4.5).player();
            var qAt = q.getPos();
            var hole = local(frame, 0, 3, 3);
            ChamberProtectionService.get().authorizedMutation(() -> {
                u.setBlockState(hole, Blocks.AIR.getDefaultState());
                for (var cell : M5GameTestSupport.door(frame)) u.setBlockState(cell, QuantumBulkheadBlock.withOpen(u.getBlockState(cell), false));
            });
            M9TestHooks.pauseProjectionAppearance(context, u, frame.controllerPos(), hooks);
            int differing = M5GameTestSupport.projectionMismatches(u, frame, true).size();
            witness.put("fixtureDamagedAndUntouched", differing == 26 && M9TakeoverFixture.untouched(stage, ProjectionLedger.Entry.Status.COMPLETE) && kept != null
                    && !kept.isEmpty());
            var sid = M9TakeoverFixture.depart(stage);
            stage.observe(call -> M5GameTestSupport.state(journal, sid));
            takeoverSettled(stage, sid, 600, ready -> {
                witness.put("notSealed", M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY") && capture.matching(Level.ERROR, sid.toString()).isEmpty());
                witness.put("takenOver", M9TakeoverFixture.takenOver(stage));
                witness.put("uniqueSiteIsY", M9TakeoverFixture.uniqueSiteIsRebuilt(stage));
                witness.put("chestKept", kept.equals(M9TakeoverFixture.contents(u, chest)));
                witness.put("bystanderAliveInPlace", q.isAlive() && q.getServerWorld() == u && q.getPos().equals(qAt));
                witness.put("noArrival", M9TakeoverFixture.noArrival(capture, sid));
                witness.put("repairWroteTheDifferingCells", M9TakeoverFixture.repairWritten(capture, sid) == differing);
                var calls = stage.since(stage.checkpointBase());
                witness.put("oneCheckpointBeforeReady", calls.size() == 1 && !calls.getFirst().failed() && calls.getFirst().observed().equals("COLLAPSING"));
                witness.put("oneTakeoverInfo", M9TakeoverFixture.takeoverInfos(capture, sid) == 1);
                witness.put("shellIsTheTable", M5GameTestSupport.shellMismatches(u, frame).isEmpty()
                        && M5GameTestSupport.decorationCells(u, frame).equals(M5GameTestSupport.expectedDecorationCells(frame)));
                witness.put("invariantCellsAreTheTarget", M5GameTestSupport.projectionMismatches(u, frame, true).isEmpty());
                witness.put("verifiedForY", M9TakeoverFixture.verifiedForRebuilt(stage));
                witness.put("lampNotDead", M5GameTestSupport.lamp(u, frame) != 5);
                M5GameTestSupport.hud(stage.origin().connection);
                M9TakeoverFixture.cross(stage, ready + 1);
                whenTicks(context, ready + 3, 20, () -> !journal.flushedRecords().containsKey(sid), ended -> {
                    witness.put("pArrivedInU", stage.p().getServerWorld() == u);
                    witness.put("existingArrivalTitle", M5GameTestSupport.hud(stage.origin().connection).titles()
                            .equals(M5GameTestSupport.arrivalTitle(M9TakeoverFixture.ARRIVED_EXISTING)));
                    LOGGER.info("M9_TAKEOVER_COMPLETE differing={} repair={} checkpoints={} witness={}", differing, M9TakeoverFixture.repairWritten(capture, sid), calls, witness);
                    releaseThenComplete(context, hooks, witness, "V13 接管（COMPLETE、Controller 在）：" + witness + " ledger=" + ledger(stage), 20, () -> true);
                }, () -> "P 跨過之後 Y 這一趟沒有結束：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
            });
        });
    }

    /**
     * M9 T12 V14 (1)（spec 4.2「沒有進行中旅程」依 [Q18] 讀成「沒有永久封存以外的列」、[D-9]）：X 拆除之後只剩一筆已確認的永久封存列（EXISTING_INELIGIBLE fixture）→ 可接管：
     * Y 這一趟沒有 SEALED、到 PASSAGE_READY；ledger 接管；X 的封存列原樣保留。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_takeover_after_permanent_seal_only", tickLimit = 2400)
    public void m5_universe_m9_takeover_after_permanent_seal_only(TestContext context) {
        begin(context, "m5_universe_m9_takeover_after_permanent_seal_only");
        var hooks = new M2CorridorGameTests.TestHooks();
        var sealedRow = new SessionRecoveryRecord[1];
        M9TakeoverFixture.rebuilt(context, hooks, M9TakeoverFixture.Old.COMPLETE, (origin, old) -> sealedRow[0] = M5GameTestSupport.sealedFixture(origin.server,
                M4CandidateTestAccess.origin(old, origin.frame.controllerPos()), Map.of(UUID.randomUUID(), true), SealedReason.EXISTING_INELIGIBLE, origin.owned), stage -> {
            var journal = stage.journal(); var capture = stage.capture();
            var witness = new LinkedHashMap<String, Boolean>();
            var sealed = sealedRow[0];
            witness.put("onlyAPermanentSealLeft", sealed != null && dev.quantumchamber.chamber.ChamberSessions.gateway().permanentlySealedOnly(stage.server(), stage.old()));
            var sid = M9TakeoverFixture.depart(stage);
            takeoverSettled(stage, sid, 600, ready -> {
                witness.put("notSealed", M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY") && capture.matching(Level.ERROR, sid.toString()).isEmpty());
                witness.put("takenOver", M9TakeoverFixture.takenOver(stage) && M9TakeoverFixture.uniqueSiteIsRebuilt(stage));
                witness.put("sealedRowKept", sealed.equals(journal.flushedRecords().get(sealed.sessionUuid())) && sealed.equals(journal.records().get(sealed.sessionUuid())));
                LOGGER.info("M9_TAKEOVER_PERMANENT_ONLY witness={}", witness);
                releaseThenComplete(context, hooks, witness, "V14 (1) 只剩永久封存列：" + witness + " ledger=" + ledger(stage), 20, () -> true);
            });
        });
    }

    /**
     * M9 T12 V14 (2)、V07 的 TAKEOVER（spec 4.2「要等（TAKEOVER）」、2.5、[D-9]）：X 拆除之後以 fixture 留一筆 X 的非永久列（DORMANT 收據）。Y 這一趟（P 在艙內、N 是在艙外的原參與者）
     * 的 PREPARE 停在 TAKEOVER 等待：不封存、不寫 ledger（X 仍是 COMPLETE、Y 沒有紀錄）；預載完成當下或之後的連續兩個時點，P 各恰收到一則 {@code prepare_wait.takeover}，N 一則都沒有。
     * 之後移除那筆列：同一個 server tick 的塌縮流程就接管，走修復到 PASSAGE_READY。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_takeover_waits_for_old_trip", tickLimit = 2600)
    public void m5_universe_m9_takeover_waits_for_old_trip(TestContext context) {
        begin(context, "m5_universe_m9_takeover_waits_for_old_trip");
        var hooks = new M2CorridorGameTests.TestHooks();
        var oldRow = new UUID[1];
        M9TakeoverFixture.rebuilt(context, hooks, M9TakeoverFixture.Old.COMPLETE, (origin, old) -> oldRow[0] = M9TakeoverFixture.activeRow(origin, old), stage -> {
            var server = stage.server(); var journal = stage.journal(); var frame = stage.frame();
            var witness = new LinkedHashMap<String, Boolean>();
            var outsider = M5UniverseSupport.extraPlayer(context, hooks, frame);
            var sid = M9TakeoverFixture.depart(stage, orderedPeople(stage.p().getUuid(), outsider.player().getUuid()));
            var log = new M9PrepareWaitSupport.Log(List.of(stage.origin().connection, outsider));
            whenTicks(context, stage.tick() + 2, 300, M9PrepareWaitSupport.polling(log, server, () -> M9PrepareWaitSupport.legacyPreloadedAt(server, sid) >= 0), preloaded -> {
                int since = M9PrepareWaitSupport.legacySince(server, sid);
                int established = M9PrepareWaitSupport.legacyPreloadedAt(server, sid);
                int first = since + 200 * Math.max(1, (established - since + 199) / 200);
                M9PrepareWaitSupport.pollUntil(context, M9PrepareWaitSupport.next(context, hooks), log, first + 202, () -> {
                    M9PrepareWaitSupport.requireSlots(log, List.of(stage.origin().connection), List.of(outsider), since, established, M9PrepareWaitSupport.TAKEOVER, 2,
                            first + 203, "V14 (2) TAKEOVER");
                    witness.put("waitingNotSealed", M5GameTestSupport.state(journal, sid).equals("COLLAPSING") && capture(stage).matching(Level.ERROR, sid.toString()).isEmpty());
                    witness.put("ledgerNotWritten", M9TakeoverFixture.untouched(stage, ProjectionLedger.Entry.Status.COMPLETE));
                    witness.put("oldRowStillThere", journal.flushedRecords().containsKey(oldRow[0]));
                    int removeAt = server.getTicks() + 1;
                    M9PrepareTimeoutSupport.atServerTick(context, hooks, removeAt, () -> {
                        cleanupFixtures(server, List.of(oldRow[0]));
                        M9PrepareTimeoutSupport.afterCollapse(context, hooks, removeAt, "V14 (2) 移除舊列", () -> {
                            witness.put("oldRowRemoved", !journal.flushedRecords().containsKey(oldRow[0]));
                            witness.put("takenOverOnTheSameTick", M9TakeoverFixture.takenOver(stage));
                        }, () -> takeoverSettled(stage, sid, 600, ready -> {
                            witness.put("readyAfterTakeover", M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY") && M9TakeoverFixture.uniqueSiteIsRebuilt(stage));
                            LOGGER.info("M9_TAKEOVER_WAITS since={} established={} removeAt={} log={} witness={}", since, established, removeAt, log, witness);
                            releaseThenComplete(context, hooks, witness, "V14 (2) 舊艙還有非永久列：" + witness + " ledger=" + ledger(stage), 20, () -> true);
                        }));
                    });
                });
            }, () -> "Y 沒有完成預載：record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }

    /**
     * M9 T12 V14 (3)（spec 4.2、[Q18]「這段等待算在 5 分鐘上限內」、2.3、V04）：同 (2)，但那筆列不移除，等到逾時（上限以 testmod 接點縮短）：舊列的逾時取消照 V04 成立（列移除、
     * 門一般開門、latch、P 恰一則 {@code m9.prepare_timed_out}、逾時 WARN 一則而且寫明最後一次等待的是接管、取消成立的 INFO 一則、目的宇宙保留、票已釋放）；沒有接管（ledger 不變）。
     * catalog 增量 1。
     * <p>1.3.3 S11：擋著接管的那筆列是 X 的 DORMANT 收據，它自己的等待現在也有同一個上限（滿了就取消，之後接管不必再等）。這一案量的是「Y 的準備先到期」，所以縮短上限的同一個
     * callback 把那筆列的等待重新計時（{@link M9PrepareWaitSupport#restartLegacyWait}）：它比 Y 這一段準備晚開始，Y 先到期。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_takeover_wait_then_timeout", tickLimit = 2400)
    public void m5_universe_m9_takeover_wait_then_timeout(TestContext context) {
        begin(context, "m5_universe_m9_takeover_wait_then_timeout");
        var hooks = new M2CorridorGameTests.TestHooks();
        var oldRow = new UUID[1];
        M9TakeoverFixture.rebuilt(context, hooks, M9TakeoverFixture.Old.COMPLETE, (origin, old) -> oldRow[0] = M9TakeoverFixture.activeRow(origin, old), stage -> {
            var server = stage.server(); var journal = stage.journal(); var frame = stage.frame(); var capture = stage.capture();
            var witness = new LinkedHashMap<String, Boolean>();
            var limit = M9TestHooks.overridePrepareTimeoutLimit(context, hooks, M9PrepareTimeoutSupport.UNSET);
            var sid = M9TakeoverFixture.depart(stage);
            whenTicks(context, stage.tick() + 2, 300, () -> M9PrepareWaitSupport.legacyPreloadedAt(server, sid) >= 0, preloaded -> {
                int since = M9PrepareWaitSupport.legacySince(server, sid);
                var held = new M9PrepareTimeoutSupport.Held(since, stage.universe(), sid, stage.rebuilt(), stage.id(), null, limit);
                int expiry = server.getTicks() + 20;
                M9PrepareWaitSupport.restartLegacyWait(server, oldRow[0]);
                held.expireAt(expiry);
                M9PrepareTimeoutSupport.atServerTick(context, hooks, expiry, () -> {
                    M9PrepareTimeoutSupport.m9(stage.origin().connection);
                    M9PrepareTimeoutSupport.afterCollapse(context, hooks, expiry, "V14 (3) 逾時", () -> {
                        witness.putAll(M9PrepareTimeoutSupport.cancelled(context, frame, capture, held, List.of(stage.origin().connection), 0));
                        var warns = capture.marked(Level.WARN, CollapseService.LOG_MARKER.getName(), M9PrepareTimeoutSupport.TIMEOUT_WARN, sid.toString());
                        witness.put("timeoutWarnNamesTheTakeoverWait", warns.size() == 1 && warns.getFirst().message().contains(TAKEOVER_WAIT));
                        witness.put("notTakenOver", M9TakeoverFixture.untouched(stage, ProjectionLedger.Entry.Status.COMPLETE));
                    }, () -> {
                        LOGGER.info("M9_TAKEOVER_TIMEOUT since={} expiry={} witness={}", since, expiry, witness);
                        releaseThenComplete(context, hooks, witness, "V14 (3) 接管等待逾時：" + witness + " ledger=" + ledger(stage), 20, () -> true);
                    });
                });
            }, () -> "Y 沒有完成預載：record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }

    /**
     * M9 T12 V14 (4)（spec 4.2「要等（CONFIRMING）」、規格席 M-3）：X 拆除、沒有任何列，但接管判定讀到的 chamber registry 不健康（testmod 接點只對接管判定注入 loadError；
     * 出發閘門讀到的 registry 照常，所以這一趟留在 PREPARE）：等待、不封存，P 收到的是 {@code prepare_wait.confirming}（不是 takeover），ledger 不寫。解除注入之後接管、到 PASSAGE_READY。
     * catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_takeover_registry_unhealthy_confirming", tickLimit = 2600)
    public void m5_universe_m9_takeover_registry_unhealthy_confirming(TestContext context) {
        begin(context, "m5_universe_m9_takeover_registry_unhealthy_confirming");
        var hooks = new M2CorridorGameTests.TestHooks();
        M9TakeoverFixture.rebuilt(context, hooks, M9TakeoverFixture.Old.COMPLETE, M9TakeoverFixture.NO_ROWS, stage -> {
            var server = stage.server(); var journal = stage.journal();
            var witness = new LinkedHashMap<String, Boolean>();
            var unhealthy = M9TestHooks.unhealthyTakeoverRegistry(context, hooks);
            var sid = M9TakeoverFixture.depart(stage);
            var log = new M9PrepareWaitSupport.Log(List.of(stage.origin().connection));
            whenTicks(context, stage.tick() + 2, 300, M9PrepareWaitSupport.polling(log, server, () -> M9PrepareWaitSupport.legacyPreloadedAt(server, sid) >= 0), preloaded -> {
                int since = M9PrepareWaitSupport.legacySince(server, sid);
                int established = M9PrepareWaitSupport.legacyPreloadedAt(server, sid);
                int first = since + 200 * Math.max(1, (established - since + 199) / 200);
                M9PrepareWaitSupport.pollUntil(context, M9PrepareWaitSupport.next(context, hooks), log, first + 202, () -> {
                    M9PrepareWaitSupport.requireSlots(log, List.of(stage.origin().connection), List.of(), since, established, M9PrepareWaitSupport.CONFIRMING, 2, first + 203,
                            "V14 (4) registry 不健康");
                    witness.put("registryReadByTheJudgment", M9TestHooks.unhealthyTakeoverRegistryReads() > 0);
                    witness.put("waitingNotSealed", M5GameTestSupport.state(journal, sid).equals("COLLAPSING") && capture(stage).matching(Level.ERROR, sid.toString()).isEmpty());
                    witness.put("ledgerNotWritten", M9TakeoverFixture.untouched(stage, ProjectionLedger.Entry.Status.COMPLETE));
                    unhealthy.run();
                    takeoverSettled(stage, sid, 600, ready -> {
                        witness.put("takenOverAfterTheRegistryHealed", M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY") && M9TakeoverFixture.takenOver(stage));
                        LOGGER.info("M9_TAKEOVER_REGISTRY_UNHEALTHY since={} established={} log={} witness={}", since, established, log, witness);
                        releaseThenComplete(context, hooks, witness, "V14 (4) registry 不健康：" + witness + " ledger=" + ledger(stage), 20, () -> true);
                    });
                });
            }, () -> "Y 沒有完成預載：record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }

    /**
     * M9 T12 V14 (5)（spec 4.3 第 0、4 步、[D-25]、第 9 節、技術席 C-1）：接管寫入在 atomic move 之後讀回受控失敗一次（WRITE_FAILED，roll-forward）：Y 這一趟 SEALED(PROJECTION_FAILED)
     * （可重試）、投影 ledger 未確認、索引仍是 X（uniqueSite 回 X 的 COMPLETE）、「接管後還沒 checkpoint」的記號已設。權威依退避收斂之後（測試呼叫正式的 {@code convergeIfNeeded}，比照
     * {@code awaitConvergedThenComplete}；Y 已封存，沒有準備在推動收斂），Y 依邊緣觸發重試（退避期過後 P 由艙外再進入）：
     * 不得 PROJECTION_CONFLICT；uniqueSite 回 (Y,U)；走修復到 PASSAGE_READY；ledger 是接管後的內容；SEALED 重試恰一次。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_takeover_write_failed_then_retry", tickLimit = 2600)
    public void m5_universe_m9_takeover_write_failed_then_retry(TestContext context) {
        writeFailedThenRetry(context, "m5_universe_m9_takeover_write_failed_then_retry", M9TakeoverFixture.Old.COMPLETE);
    }

    /**
     * M9 T12 V14 (5) 的另一案（[D-42]、v1.2 技術席 T2-I1）：V23 (4) 的前置（X 是 M9 build 的 PENDING、Controller 在，方塊已等於 Y 的目標；協調器對 U 的外觀維護暫停），同樣讓接管寫入
     * WRITE_FAILED、收斂、重試：重試時修復寫 0 格，READY 之前仍 checkpoint 恰一次（記號在 WRITE_FAILED 時設），READY 之後記號已清除。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_takeover_write_failed_zero_repair_checkpoints", tickLimit = 2600)
    public void m5_universe_m9_takeover_write_failed_zero_repair_checkpoints(TestContext context) {
        writeFailedThenRetry(context, "m5_universe_m9_takeover_write_failed_zero_repair_checkpoints", M9TakeoverFixture.Old.PENDING_CONTROLLER_PRESENT);
    }

    /** V14 (5) 兩案的本體；{@code old} 是 PENDING（Controller 在）時另暫停外觀維護，斷言重試時修復寫 0 格仍 checkpoint 恰一次。 */
    private static void writeFailedThenRetry(TestContext context, String name, M9TakeoverFixture.Old old) {
        begin(context, name);
        var hooks = new M2CorridorGameTests.TestHooks();
        boolean zeroRepair = old == M9TakeoverFixture.Old.PENDING_CONTROLLER_PRESENT;
        M9TakeoverFixture.rebuilt(context, hooks, old, M9TakeoverFixture.NO_ROWS, stage -> {
            var server = stage.server(); var journal = stage.journal(); var capture = stage.capture(); var frame = stage.frame(); var p = stage.p();
            var authorities = CollapseAuthorities.get(server);
            var witness = new LinkedHashMap<String, Boolean>();
            var oldStatus = zeroRepair ? ProjectionLedger.Entry.Status.PENDING : ProjectionLedger.Entry.Status.COMPLETE;
            if (zeroRepair) M9TestHooks.pauseProjectionAppearance(context, stage.universe(), frame.controllerPos(), hooks);
            var fault = M5GameTestSupport.installCheckedReadFault(context, ProjectionLedger.FILE_NAME, 0, 1, hooks);
            var sid = M9TakeoverFixture.depart(stage);
            stage.observe(call -> M5GameTestSupport.state(journal, sid));
            whenTicks(context, stage.tick() + 2, 600, () -> sealedWith(journal, sid, SealedReason.PROJECTION_FAILED), sealed -> {
                witness.put("writeFailedOnce", fault.hits() == 1);
                witness.put("ledgerUnconfirmed", authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER));
                witness.put("indexStillTheOld", M9TakeoverFixture.uniqueSite(stage).filter(entry -> entry.chamberUuid().equals(stage.old())
                        && entry.status() == oldStatus).isPresent());
                witness.put("markSetOnWriteFailed", authorities.takeoverUncheckpointed(stage.rebuilt(), stage.id()));
                witness.put("oneRetryableWarn", capture.marked(Level.WARN, CollapseService.LOG_MARKER.getName(), "SEALED(PROJECTION_FAILED)", sid.toString()).size() == 1
                        && capture.matching(Level.ERROR, sid.toString()).isEmpty());
                int base = stage.checkpoints().calls().size();
                moveOutside(p, frame);
                // 投影 ledger 的收斂由下一次決策（或這裡）呼叫正式的 convergeIfNeeded 推動（Y 已封存，沒有準備在推動它；比照 M5UniverseHold.awaitConvergedThenComplete），
                // 權威的退避 200 tick 之後才重寫。
                whenTicks(context, sealed + 1, 400, () -> {
                    authorities.convergeIfNeeded(CollapseAuthorities.Authority.PROJECTION_LEDGER);
                    return !authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER);
                }, converged -> {
                    witness.put("convergedToTheTakeover", M9TakeoverFixture.takenOver(stage));
                    // per-session 退避（200 tick）之後由艙外再進入。
                    at(context, Math.max(converged + 1, sealed + 205), hooks, () -> moveInside(p, frame));
                    takeoverSettled(stage, sid, 600, Math.max(converged + 2, sealed + 206), ready -> {
                        witness.put("retriedWithoutConflict", M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY")
                                && !sealedWith(journal, sid, SealedReason.PROJECTION_CONFLICT) && capture.matching(Level.ERROR, sid.toString()).isEmpty());
                        witness.put("retriedOnce", capture.matching(Level.INFO, "SEALED 重試", sid.toString()).size() == 1);
                        witness.put("uniqueSiteIsY", M9TakeoverFixture.uniqueSiteIsRebuilt(stage) && M9TakeoverFixture.takenOver(stage));
                        if (zeroRepair) {
                            var calls = stage.since(base);
                            witness.put("zeroRepairStillCheckpointsOnce", M9TakeoverFixture.repairWritten(capture, sid) == 0 && calls.size() == 1
                                    && calls.getFirst().observed().equals("COLLAPSING"));
                            witness.put("markClearedAfterReady", !authorities.takeoverUncheckpointed(stage.rebuilt(), stage.id()));
                        }
                        LOGGER.info("M9_TAKEOVER_WRITE_FAILED old={} sealed={} converged={} ready={} witness={}", old, sealed, converged, ready, witness);
                        releaseThenComplete(context, hooks, witness, "V14 (5) 接管寫入 WRITE_FAILED 之後重試（" + old + "）：" + witness + " ledger=" + ledger(stage), 20, () -> true);
                    });
                }, () -> "投影 ledger 沒有收斂：witness=" + witness, hooks);
            }, () -> "接管寫入失敗之後沒有 SEALED(PROJECTION_FAILED)：record=" + M5GameTestSupport.state(journal, sid) + " hits=" + fault.hits() + " ledger=" + ledger(stage), hooks);
        });
    }

    /**
     * M9 T12 V23 (1)（[Ctl-fix1-2]、規格席 I-3）：X 只有 PENDING、U 的 Controller 在（X 的第一次寫入完成、原生存檔 checkpoint 受控失敗，COMPLETE 沒有寫成）。U 的 interior 放一個裝了物品的箱子、
     * 一位非旁觀玩家 Q 站在 interior。Y 出發：接管寫入之後 (X,U) SUPERSEDED、(Y,U) COMPLETE；箱子內容與 Q 不變（活著、位置不變）；沒有「投影艙第一次出現」；走修復到 PASSAGE_READY，
     * READY 之前 U 至少一次 checkpoint。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_takeover_pending_controller_present", tickLimit = 2400)
    public void m5_universe_m9_takeover_pending_controller_present(TestContext context) {
        begin(context, "m5_universe_m9_takeover_pending_controller_present");
        var hooks = new M2CorridorGameTests.TestHooks();
        M9TakeoverFixture.rebuilt(context, hooks, M9TakeoverFixture.Old.PENDING_CONTROLLER_PRESENT, M9TakeoverFixture.NO_ROWS, stage -> {
            var u = stage.universe(); var frame = stage.frame(); var journal = stage.journal(); var capture = stage.capture();
            var witness = new LinkedHashMap<String, Boolean>();
            var chest = M9TakeoverFixture.chest(u, frame, 2, 1, 2, List.of(new ItemStack(Items.GOLD_INGOT, 7)));
            var kept = M9TakeoverFixture.contents(u, chest);
            var q = M9TakeoverFixture.bystander(stage, 4.5, 1, 4.5).player();
            var qAt = q.getPos();
            witness.put("fixturePendingWithController", M9TakeoverFixture.untouched(stage, ProjectionLedger.Entry.Status.PENDING)
                    && M9TakeoverFixture.controllerPresent(u, frame) && kept != null && !kept.isEmpty());
            var sid = M9TakeoverFixture.depart(stage);
            stage.observe(call -> M5GameTestSupport.state(journal, sid));
            takeoverSettled(stage, sid, 600, ready -> {
                witness.put("readyNotSealed", M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY") && capture.matching(Level.ERROR, sid.toString()).isEmpty());
                witness.put("takenOver", M9TakeoverFixture.takenOver(stage) && M9TakeoverFixture.uniqueSiteIsRebuilt(stage));
                witness.put("chestKept", kept.equals(M9TakeoverFixture.contents(u, chest)));
                witness.put("bystanderAliveInPlace", q.isAlive() && q.getServerWorld() == u && q.getPos().equals(qAt));
                witness.put("noArrival", M9TakeoverFixture.noArrival(capture, sid));
                witness.put("repaired", M9TakeoverFixture.wentRepair(capture, sid));
                witness.put("checkpointBeforeReady", stage.since(stage.checkpointBase()).stream().anyMatch(call -> !call.failed() && call.observed().equals("COLLAPSING")));
                LOGGER.info("M9_TAKEOVER_PENDING_PRESENT repair={} checkpoints={} witness={}", M9TakeoverFixture.repairWritten(capture, sid),
                        stage.since(stage.checkpointBase()), witness);
                releaseThenComplete(context, hooks, witness, "V23 (1) 只有 PENDING、Controller 在：" + witness + " ledger=" + ledger(stage), 20, () -> true);
            });
        });
    }

    /**
     * M9 T12 V23 (2)（[Ctl-fix1-2]、規格席 I-3、spec 4.4 第四列）：X 只有 PENDING、U 的 Controller 不在（X 寫 PENDING 之後、第一次寫入之前就結束）。U 的 interior 先放一格石頭與一個裝了物品的
     * 箱子，一位非旁觀玩家 Q 站在 interior、一位 R 站在一格外殼目標格（地板）上。接管寫入之後 ledger 同 (1)；修復先 OCCUPIED 等待（R 擋住；M9 T13 Step 0 起直接斷言這一段最後一次等待是
     * 「玩家擋住」、擋住的是 R），R 離開之後寫外殼、Controller 與門；interior 的
     * 石頭與箱子內容不變；兩位玩家都活著；沒有「投影艙第一次出現」，沒有人因投影死亡。READY 之前 U 至少一次 checkpoint。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_takeover_pending_controller_absent", tickLimit = 2400)
    public void m5_universe_m9_takeover_pending_controller_absent(TestContext context) {
        begin(context, "m5_universe_m9_takeover_pending_controller_absent");
        var hooks = new M2CorridorGameTests.TestHooks();
        M9TakeoverFixture.rebuilt(context, hooks, M9TakeoverFixture.Old.PENDING_CONTROLLER_ABSENT, M9TakeoverFixture.NO_ROWS, stage -> {
            var u = stage.universe(); var frame = stage.frame(); var journal = stage.journal(); var capture = stage.capture();
            var witness = new LinkedHashMap<String, Boolean>();
            var stone = local(frame, 4, 1, 2);
            ChamberProtectionService.get().authorizedMutation(() -> u.setBlockState(stone, Blocks.STONE.getDefaultState(), 3));
            var chest = M9TakeoverFixture.chest(u, frame, 2, 1, 2, List.of(new ItemStack(Items.IRON_INGOT, 9)));
            var kept = M9TakeoverFixture.contents(u, chest);
            var q = M9TakeoverFixture.bystander(stage, 4.5, 1, 4.5).player();
            var qAt = q.getPos();
            var r = M9TakeoverFixture.bystander(stage, 3.5, 0, 3.5).player();
            witness.put("fixturePendingWithoutController", M9TakeoverFixture.untouched(stage, ProjectionLedger.Entry.Status.PENDING)
                    && !M9TakeoverFixture.controllerPresent(u, frame) && kept != null && !kept.isEmpty());
            var sid = M9TakeoverFixture.depart(stage);
            stage.observe(call -> M5GameTestSupport.state(journal, sid));
            whenTicks(context, stage.tick() + 2, 600, () -> M9TakeoverFixture.takenOver(stage), takenOver -> {
                // 接管寫入已確認；R 擋住修復（OCCUPIED）。
                at(context, takenOver + 20, hooks, () -> {
                    witness.put("occupiedWhileRStands", M5GameTestSupport.state(journal, sid).equals("COLLAPSING") && !M9TakeoverFixture.controllerPresent(u, frame)
                            && r.isAlive() && q.isAlive());
                    // M9 T13 Step 0（T12 規格席 M-2）：直接斷言等待原因是 OCCUPIED：修復被玩家擋住（WRITER_BLOCKED_BY_PLAYER，類別 OCCUPIED）的字句，擋住的是 R。
                    var lastWait = M9PrepareWaitSupport.legacyLastWait(stage.server(), sid);
                    witness.put("waitingIsOccupiedByR", dev.quantumchamber.collapse.WaitReason.WRITER_BLOCKED_BY_PLAYER.category() == dev.quantumchamber.collapse.WaitReason.Category.OCCUPIED
                            && lastWait != null && lastWait.startsWith(OCCUPIED_WAIT) && lastWait.contains(r.getUuid().toString()));
                    LOGGER.info("M9_TAKEOVER_PENDING_ABSENT_WAIT lastWait={}", lastWait);
                    M9TakeoverFixture.standAt(r, u, frame, 3.5, 1, -4.5);
                });
                takeoverSettled(stage, sid, 600, takenOver + 21, ready -> {
                    witness.put("readyNotSealed", M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY") && capture.matching(Level.ERROR, sid.toString()).isEmpty());
                    witness.put("takenOver", M9TakeoverFixture.takenOver(stage) && M9TakeoverFixture.uniqueSiteIsRebuilt(stage));
                    witness.put("shellControllerDoorWritten", M5GameTestSupport.projectionMismatches(u, frame, true).isEmpty() && M9TakeoverFixture.controllerPresent(u, frame));
                    witness.put("interiorKept", u.getBlockState(stone).isOf(Blocks.STONE) && kept.equals(M9TakeoverFixture.contents(u, chest)));
                    witness.put("bothAlive", q.isAlive() && r.isAlive() && q.getPos().equals(qAt));
                    witness.put("noArrival", M9TakeoverFixture.noArrival(capture, sid));
                    witness.put("noProjectionDeath", !q.isDead() && !r.isDead() && q.getHealth() > 0 && r.getHealth() > 0);
                    witness.put("checkpointBeforeReady", stage.since(stage.checkpointBase()).stream().anyMatch(call -> !call.failed() && call.observed().equals("COLLAPSING")));
                    LOGGER.info("M9_TAKEOVER_PENDING_ABSENT takenOver={} ready={} repair={} witness={}", takenOver, ready, M9TakeoverFixture.repairWritten(capture, sid), witness);
                    releaseThenComplete(context, hooks, witness, "V23 (2) 只有 PENDING、Controller 不在：" + witness + " ledger=" + ledger(stage), 20, () -> true);
                });
            }, () -> "沒有接管：record=" + M5GameTestSupport.state(journal, sid) + " ledger=" + ledger(stage), hooks);
        });
    }

    /**
     * M9 T12 V23 (3)（[Ctl-fix1-2]、技術席 M-1 的 (a)、spec 4.1 最後一點）：Y 在 U 已有 PENDING（M9 T12 之前的 build 留下的既有不唯一：一般寫入的新 key 現在不能落在占用的位置，
     * 所以 fixture 直接放進已確認的 ledger）、X 有 COMPLETE：同一筆接管寫入中 (Y,U) 前進為 COMPLETE、(X,U) SUPERSEDED，走修復到 PASSAGE_READY；READY 之前 U 至少一次 checkpoint。
     * catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_takeover_self_pending_advances", tickLimit = 2400)
    public void m5_universe_m9_takeover_self_pending_advances(TestContext context) {
        begin(context, "m5_universe_m9_takeover_self_pending_advances");
        var hooks = new M2CorridorGameTests.TestHooks();
        M9TakeoverFixture.rebuilt(context, hooks, M9TakeoverFixture.Old.COMPLETE, M9TakeoverFixture.NO_ROWS, stage -> {
            var journal = stage.journal(); var capture = stage.capture();
            var witness = new LinkedHashMap<String, Boolean>();
            var shared = M9TakeoverFixture.legacySharedSite(stage);
            witness.put("fixtureSharedSite", shared.stream().filter(entry -> entry.universeId().equals(stage.id())
                    && entry.controllerPos().equals(stage.frame().controllerPos())).map(entry -> entry.chamberUuid() + "=" + entry.status()).toList()
                    .equals(List.of(stage.old() + "=COMPLETE", stage.rebuilt() + "=PENDING")));
            var sid = M9TakeoverFixture.depart(stage);
            stage.observe(call -> M5GameTestSupport.state(journal, sid));
            takeoverSettled(stage, sid, 600, ready -> {
                witness.put("readyNotSealed", M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY") && capture.matching(Level.ERROR, sid.toString()).isEmpty());
                witness.put("selfAdvancedInTheTakeover", M9TakeoverFixture.takenOver(stage) && M9TakeoverFixture.uniqueSiteIsRebuilt(stage)
                        && M9TakeoverFixture.takeoverInfos(capture, sid) == 1);
                witness.put("repaired", M9TakeoverFixture.wentRepair(capture, sid));
                witness.put("checkpointBeforeReady", stage.since(stage.checkpointBase()).stream().anyMatch(call -> !call.failed() && call.observed().equals("COLLAPSING")));
                LOGGER.info("M9_TAKEOVER_SELF_PENDING witness={}", witness);
                releaseThenComplete(context, hooks, witness, "V23 (3) Y 已有 PENDING：" + witness + " ledger=" + ledger(stage), 20, () -> true);
            });
        });
    }

    /**
     * M9 T12 V23 (4)（[D-42]、v1.1 技術席 T-I1）：X 只有 PENDING、U 的 Controller 在，X 第一次寫入的方塊已等於 Y 的目標（M9 build 的合金、裝飾與 {@code panel}；協調器對 U 的外觀維護
     * 暫停，結果確定）。接管寫入確認之後 Y 的修復寫 0 格，READY 之前 checkpoint 恰一次；之後「接管後還沒 checkpoint」的記號已清除。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_takeover_zero_repair_checkpoints_once", tickLimit = 2400)
    public void m5_universe_m9_takeover_zero_repair_checkpoints_once(TestContext context) {
        begin(context, "m5_universe_m9_takeover_zero_repair_checkpoints_once");
        var hooks = new M2CorridorGameTests.TestHooks();
        M9TakeoverFixture.rebuilt(context, hooks, M9TakeoverFixture.Old.PENDING_CONTROLLER_PRESENT, M9TakeoverFixture.NO_ROWS, stage -> {
            var journal = stage.journal(); var capture = stage.capture();
            var authorities = CollapseAuthorities.get(stage.server());
            var witness = new LinkedHashMap<String, Boolean>();
            M9TestHooks.pauseProjectionAppearance(context, stage.universe(), stage.frame().controllerPos(), hooks);
            witness.put("fixtureAlreadyTheTarget", M5GameTestSupport.projectionMismatches(stage.universe(), stage.frame(), true).isEmpty()
                    && M9TakeoverFixture.untouched(stage, ProjectionLedger.Entry.Status.PENDING) && !authorities.takeoverUncheckpointed(stage.rebuilt(), stage.id()));
            var sid = M9TakeoverFixture.depart(stage);
            stage.observe(call -> M5GameTestSupport.state(journal, sid));
            takeoverSettled(stage, sid, 600, ready -> {
                var calls = stage.since(stage.checkpointBase());
                witness.put("readyNotSealed", M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY") && capture.matching(Level.ERROR, sid.toString()).isEmpty());
                witness.put("takenOver", M9TakeoverFixture.takenOver(stage));
                witness.put("zeroRepair", M9TakeoverFixture.repairWritten(capture, sid) == 0);
                witness.put("checkpointExactlyOnceBeforeReady", calls.size() == 1 && !calls.getFirst().failed() && calls.getFirst().observed().equals("COLLAPSING"));
                witness.put("markCleared", !authorities.takeoverUncheckpointed(stage.rebuilt(), stage.id()));
                LOGGER.info("M9_TAKEOVER_ZERO_REPAIR checkpoints={} witness={}", calls, witness);
                releaseThenComplete(context, hooks, witness, "V23 (4) 修復寫 0 格仍 checkpoint：" + witness + " ledger=" + ledger(stage), 20, () -> true);
            });
        });
    }

    /**
     * M9 T12 V23 (5)（[D-42]：記號跟著（本艙, 宇宙），不跟著這一趟）：同 (4) 的前置。第一趟：U 目的 chunks 的 checkpoint 就緒被保留，接管寫入確認、修復寫 0 格之後停在 checkpoint
     * 之前（記號已設、ledger 已是 Y 的 COMPLETE），P 親手關門結束這一趟。同一個 instance 裡 Y 的第二趟（新 SID）再抽到 U：修復寫 0 格，READY 之前仍 checkpoint 恰一次；第三趟
     * （記號已清除）修復寫 0 格時不 checkpoint（既有捷徑照舊）。catalog 增量 1。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m9_takeover_mark_spans_trips", tickLimit = 3200)
    public void m5_universe_m9_takeover_mark_spans_trips(TestContext context) {
        begin(context, "m5_universe_m9_takeover_mark_spans_trips");
        var hooks = new M2CorridorGameTests.TestHooks();
        M9TakeoverFixture.rebuilt(context, hooks, M9TakeoverFixture.Old.PENDING_CONTROLLER_PRESENT, M9TakeoverFixture.NO_ROWS, stage -> {
            var u = stage.universe(); var frame = stage.frame(); var journal = stage.journal(); var capture = stage.capture(); var p = stage.p();
            var server = stage.server();
            var authorities = CollapseAuthorities.get(server);
            var witness = new LinkedHashMap<String, Boolean>();
            M9TestHooks.pauseProjectionAppearance(context, u, frame.controllerPos(), hooks);
            var hold = M5GameTestSupport.holdEntityStorage(context, u, volumeChunks(frame), hooks);
            var first = M9TakeoverFixture.depart(stage);
            stage.observe(call -> M5GameTestSupport.state(journal, first));
            whenTicks(context, stage.tick() + 2, 600, () -> M9TakeoverFixture.takenOver(stage) && hold.hits() >= 3, held -> {
                witness.put("firstTripMarkedBeforeCheckpoint", authorities.takeoverUncheckpointed(stage.rebuilt(), stage.id()) && stage.since(stage.checkpointBase()).isEmpty()
                        && M5GameTestSupport.state(journal, first).equals("COLLAPSING"));
                // P 親手關門：PREPARE 期間的參與者關門結束這一趟（PREPARE_DOOR_CLOSED）。
                witness.put("firstTripClosedByTheParticipant", interact(stage.origin().world, local(frame, 3, 3, 0), p).isAccepted());
                at(context, held + 1, hooks, () -> {
                    witness.put("firstTripGone", !journal.flushedRecords().containsKey(first) && !journal.records().containsKey(first));
                    witness.put("markSurvivesTheTrip", authorities.takeoverUncheckpointed(stage.rebuilt(), stage.id()));
                    hold.release();
                    moveOutside(p, frame);
                    int base2 = stage.checkpoints().calls().size();
                    var second = M9TakeoverFixture.depart(stage);
                    stage.observe(call -> M5GameTestSupport.state(journal, second));
                    takeoverSettled(stage, second, 600, held + 3, ready2 -> {
                        var calls2 = stage.since(base2);
                        witness.put("secondTripZeroRepairCheckpointsOnce", M5GameTestSupport.state(journal, second).equals("PASSAGE_READY")
                                && M9TakeoverFixture.repairWritten(capture, second) == 0 && calls2.size() == 1 && calls2.getFirst().observed().equals("COLLAPSING"));
                        witness.put("markClearedAfterTheSecondTrip", !authorities.takeoverUncheckpointed(stage.rebuilt(), stage.id()));
                        cleanupFixtures(server, List.of(second));
                        moveOutside(p, frame);
                        at(context, ready2 + 2, hooks, () -> {
                            int base3 = stage.checkpoints().calls().size();
                            var third = M9TakeoverFixture.depart(stage);
                            stage.observe(call -> M5GameTestSupport.state(journal, third));
                            takeoverSettled(stage, third, 600, ready2 + 4, ready3 -> {
                                witness.put("thirdTripZeroRepairNoCheckpoint", M5GameTestSupport.state(journal, third).equals("PASSAGE_READY")
                                        && M9TakeoverFixture.repairWritten(capture, third) == 0 && stage.since(base3).isEmpty());
                                witness.put("noError", capture.matching(Level.ERROR, first.toString()).isEmpty() && capture.matching(Level.ERROR, second.toString()).isEmpty()
                                        && capture.matching(Level.ERROR, third.toString()).isEmpty());
                                LOGGER.info("M9_TAKEOVER_MARK_SPANS_TRIPS held={} ready2={} ready3={} checkpoints={} witness={}", held, ready2, ready3, stage.checkpoints().calls(), witness);
                                releaseThenComplete(context, hooks, witness, "V23 (5) 記號跨趟：" + witness + " ledger=" + ledger(stage), 20, () -> true);
                            });
                        });
                    });
                });
            }, () -> "第一趟沒有接管或沒有停在 checkpoint 之前：record=" + M5GameTestSupport.state(journal, first) + " hold=" + hold.hits() + " ledger=" + ledger(stage), hooks);
        });
    }

    /** 接管等待時 600 ticks WARN 與逾時 WARN 裡「正在等／最後一次等待的原因」的字句（production 的 {@code Step.Waiting.what}，寫成字面）。 */
    private static final String TAKEOVER_WAIT = "接管要等舊艙的旅程結束";
    /** 修復被玩家擋住（{@code WaitReason.WRITER_BLOCKED_BY_PLAYER}，類別 OCCUPIED）時 {@code Step.Waiting.what} 的開頭（production 的字句，寫成字面；M9 T13 Step 0）。 */
    private static final String OCCUPIED_WAIT = "玩家的 bbox 與要寫入的投影 cell 相交";

    /** 參與者依順序（第一位是選門者），都已返還。 */
    private static Map<UUID, Boolean> orderedPeople(UUID... people) {
        var map = new LinkedHashMap<UUID, Boolean>();
        for (var person : people) map.put(person, true);
        return map;
    }

    private static LogCapture capture(M9TakeoverFixture.Stage stage) { return stage.capture(); }

    /** 等 Y 這一趟到 PASSAGE_READY 或 SEALED（從下兩個 test tick 起，最多 {@code ticks}），再執行 {@code then}。 */
    private static void takeoverSettled(M9TakeoverFixture.Stage stage, UUID sid, int ticks, java.util.function.IntConsumer then) {
        takeoverSettled(stage, sid, ticks, stage.tick() + 2, then);
    }

    private static void takeoverSettled(M9TakeoverFixture.Stage stage, UUID sid, int ticks, int from, java.util.function.IntConsumer then) {
        var journal = stage.journal();
        whenTicks(stage.context(), Math.max(from, (int) stage.context().getTick() + 1), ticks,
                () -> Set.of("PASSAGE_READY", "SEALED").contains(M5GameTestSupport.state(journal, sid)), then,
                () -> "M9_T12：Y 這一趟沒有到 PASSAGE_READY 或 SEALED：record=" + M5GameTestSupport.state(journal, sid) + " ledger=" + ledger(stage), stage.hooks());
    }

    /** 診斷用：U 在這座艙位置的 ledger 紀錄（艙=狀態）。 */
    private static List<String> ledger(M9TakeoverFixture.Stage stage) {
        var authorities = CollapseAuthorities.get(stage.server());
        if (authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER)) return List.of("UNCONFIRMED");
        return authorities.confirmedProjections().stream().filter(entry -> entry.universeId().equals(stage.id()))
                .map(entry -> entry.chamberUuid() + "=" + entry.status() + entry.supersededBy().map(by -> "(by " + by + ")").orElse("")).toList();
    }

    /** {@link #m9_place_refused_survival} 與 {@link #m9_place_refused_creative} 的本體。 */
    private static void placeRefused(TestContext context, String name, GameMode mode) {
        begin(context, name);
        var world = context.getWorld(); var server = world.getServer();
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame;
        var items = List.of(dev.quantumchamber.registry.ModItems.ADAPTIVE_ALLOY, dev.quantumchamber.registry.ModItems.QUANTUM_BULKHEAD,
                dev.quantumchamber.registry.ModItems.CHAMBER_CONTROLLER);
        resolvedUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            var witness = new LinkedHashMap<String, Boolean>();
            witness.put("projectionWritten", ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.FIRST_WRITE).status() == ProjectionWriter.Status.WRITTEN);
            var connection = M5UniverseSupport.extraPlayer(context, hooks, frame);
            var p = connection.player();
            p.changeGameMode(mode);
            p.setNoGravity(true);
            // 平行宇宙：站在投影艙內，點地板（區域 (2,0,2) 的頂面），方塊會放在 (2,1,2)。
            standAt(p, universe, frame, 3.5, 1, 3.5);
            witness.putAll(refusedPlacements(connection, universe, local(frame, 2, 0, 2), items, "universe"));
            // 走廊：遠離走廊頁的一塊石頭（授權寫入、強制載入那個 chunk）。
            var corridor = server.getWorld(dev.quantumchamber.superposition.SuperpositionWorld.KEY);
            var floor = CORRIDOR_SPOT;
            corridorChunk(corridor, floor, hooks);
            ChamberProtectionService.get().authorizedMutation(() -> corridor.setBlockState(floor, Blocks.STONE.getDefaultState()));
            hooks.add(() -> ChamberProtectionService.get().authorizedMutation(() -> {
                corridor.setBlockState(floor.up(), Blocks.AIR.getDefaultState());
                corridor.setBlockState(floor, Blocks.AIR.getDefaultState());
            }));
            p.teleport(corridor, floor.getX() + 2.5, floor.getY() + 1, floor.getZ() + 0.5, Set.of(), 0, 0);
            p.setVelocity(Vec3d.ZERO);
            witness.putAll(refusedPlacements(connection, corridor, floor, items, "corridor"));
            // 主世界：照常放得下。
            var support = context.getAbsolutePos(new BlockPos(13, 1, 13));
            world.setBlockState(support, Blocks.STONE.getDefaultState());
            hooks.add(() -> { world.setBlockState(support.up(), Blocks.AIR.getDefaultState()); world.setBlockState(support, Blocks.AIR.getDefaultState()); });
            p.teleport(world, support.getX() + 2.5, support.getY() + 1, support.getZ() + 0.5, Set.of(), 0, 0);
            p.setVelocity(Vec3d.ZERO);
            for (var item : items) {
                p.setStackInHand(Hand.MAIN_HAND, new ItemStack(item, 2));
                M5GameTestSupport.hud(connection);
                placeOnTop(p, world, support);
                var told = M5GameTestSupport.hud(connection);
                witness.put("overworldPlaced " + item, world.getBlockState(support.up()).isOf(((net.minecraft.item.BlockItem) item).getBlock())
                        && p.getMainHandStack().getCount() == (mode == GameMode.CREATIVE ? 2 : 1) && told.m9Overlays().isEmpty());
                world.setBlockState(support.up(), Blocks.AIR.getDefaultState());
            }
            LOGGER.info("M9_PLACE_REFUSED mode={} witness={}", mode, witness);
            hooks.release();
            context.assertTrue(!witness.containsValue(false), "平行宇宙與走廊裡放不下（" + mode + "）：" + witness);
            awaitConvergedThenComplete(context, 1, 20);
        });
    }

    /** 在 {@code world} 的 {@code below} 頂面依序放三種方塊：都放不下（上面那格仍是空氣）、物品不消耗（仍是 2 個）、每次恰一則 {@code m9.place_refused}。 */
    private static Map<String, Boolean> refusedPlacements(ConnectedGameTestPlayer connection, ServerWorld world, BlockPos below, List<Item> items, String where) {
        var p = connection.player();
        var result = new LinkedHashMap<String, Boolean>();
        result.put(where + "TargetEmpty", world.getBlockState(below.up()).isAir() && !world.getBlockState(below).isAir());
        for (var item : items) {
            p.setStackInHand(Hand.MAIN_HAND, new ItemStack(item, 2));
            M5GameTestSupport.hud(connection);
            placeOnTop(p, world, below);
            var told = M5GameTestSupport.hud(connection);
            boolean refused = world.getBlockState(below.up()).isAir() && p.getMainHandStack().isOf(item) && p.getMainHandStack().getCount() == 2
                    && told.m9Overlays().equals(List.of(PLACE_REFUSED));
            if (!refused) LOGGER.info("M9_PLACE_NOT_REFUSED where={} item={} target={} hand={} told={}", where, item, world.getBlockState(below.up()), p.getMainHandStack(), told);
            result.put(where + "Refused " + item, refused);
        }
        return result;
    }

    /** 強制載入走廊世界裡 {@code pos} 所在的 chunk（hooks 釋放時解除）。 */
    private static void corridorChunk(ServerWorld corridor, BlockPos pos, M2CorridorGameTests.TestHooks hooks) {
        var chunk = new ChunkPos(pos);
        corridor.setChunkForced(chunk.x, chunk.z, true);
        hooks.add(() -> corridor.setChunkForced(chunk.x, chunk.z, false));
    }

    /** test 經權威與索引在 U 寫一座 COMPLETE 投影（PENDING 確認並登記 → 寫方塊 → COMPLETE 確認並登記）；三步都成功時回 true。 */
    private static boolean completeProjection(net.minecraft.server.MinecraftServer server, ServerWorld universe, ChamberFrame frame, UUID chamber, UniverseId id) {
        var authorities = CollapseAuthorities.get(server);
        var index = ProjectionProtectionIndex.get(server);
        var pending = authorities.writeProjection(new ProjectionLedger.Entry(chamber, id, DimensionRole.OVERWORLD, frame.controllerPos(), frame.outwardFacing(),
                ProjectionLedger.Entry.Status.PENDING));
        index.confirmed(pending);
        boolean written = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.FIRST_WRITE).status() == ProjectionWriter.Status.WRITTEN;
        var complete = authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE));
        index.confirmed(complete);
        return pending.status() == CollapseAuthorities.WriteResult.Status.WRITTEN && written && complete.status() == CollapseAuthorities.WriteResult.Status.WRITTEN;
    }

    /** 這位玩家改成生存模式、手上是 {@code tool}；先讀掉之前的封包。 */
    private static void survival(ConnectedGameTestPlayer connection, Item tool) {
        connection.player().changeGameMode(GameMode.SURVIVAL);
        connection.player().setStackInHand(Hand.MAIN_HAND, new ItemStack(tool));
        M5GameTestSupport.hud(connection);
    }

    /** 開始挖：原生 {@code START_DESTROY_BLOCK}。 */
    private static void startMining(ServerPlayerEntity player, ServerWorld world, BlockPos pos) {
        player.interactionManager.processBlockBreakingAction(pos, net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action.START_DESTROY_BLOCK, Direction.NORTH,
                world.getTopY(), 0);
    }

    /** 開始挖被拒：{@code AttackBlockCallback} 直接呼叫回 FAIL；原生開始挖恰一則 {@code told}、沒有創造模式拆除的字句。 */
    private static boolean refusedStart(ConnectedGameTestPlayer miner, ServerWorld world, BlockPos pos, String told) {
        var player = miner.player();
        var result = net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.invoker().interact(player, world, Hand.MAIN_HAND, pos, Direction.NORTH);
        M5GameTestSupport.hud(miner);
        startMining(player, world, pos);
        var started = M5GameTestSupport.hud(miner);
        boolean refused = result == net.minecraft.util.ActionResult.FAIL && started.m9Overlays().equals(List.of(told)) && !started.overlays().contains(DISMANTLE_REQUIRES_CREATIVE);
        if (!refused) LOGGER.info("M9_START_NOT_REFUSED pos={} callback={} started={}", pos.toShortString(), result, started);
        return refused;
    }

    /** 挖被拒：開始挖被拒（{@link #refusedStart}），挖完（BEFORE）也回 false；方塊仍是 {@code block}、沒有掉落、工具不扣耐久。 */
    private static boolean refusedMining(ConnectedGameTestPlayer miner, ServerWorld world, BlockPos pos, Block block, String told) {
        var player = miner.player();
        int damage = player.getMainHandStack().getDamage();
        boolean start = refusedStart(miner, world, pos, told);
        boolean finish = !player.interactionManager.tryBreakBlock(pos);
        M5GameTestSupport.hud(miner);
        boolean kept = world.getBlockState(pos).isOf(block) && takeDrops(world, pos).isEmpty() && player.getMainHandStack().getDamage() == damage;
        if (!(start && finish && kept)) LOGGER.info("M9_MINING_NOT_REFUSED pos={} start={} finish={} kept={} state={}", pos.toShortString(), start, finish, kept, world.getBlockState(pos));
        return start && finish && kept;
    }

    /** 挖得動：開始挖沒有任何提示，挖完方塊移除，恰掉一個 {@code item}（沒有附加資料）。 */
    private static boolean minedBack(ConnectedGameTestPlayer miner, ServerWorld world, BlockPos pos, Item item) {
        var player = miner.player();
        M5GameTestSupport.hud(miner);
        startMining(player, world, pos);
        var started = M5GameTestSupport.hud(miner);
        boolean mined = player.interactionManager.tryBreakBlock(pos) && world.getBlockState(pos).isAir();
        var drops = takeDrops(world, pos);
        boolean ok = started.m9Overlays().isEmpty() && started.overlays().isEmpty() && mined
                && drops.size() == 1 && drops.getFirst().isOf(item) && drops.getFirst().getCount() == 1 && drops.getFirst().getComponentChanges().isEmpty();
        if (!ok) LOGGER.info("M9_NOT_MINED_BACK pos={} started={} mined={} drops={}", pos.toShortString(), started, mined, drops);
        return ok;
    }

    /** 生存拆除：開始挖沒有提示；挖完 {@code tryBreakBlock} 回 false（BEFORE 拆除後取消原版移除）；控制器變成空氣、registry 沒有 {@code chamber}、恰掉一個控制器（沒有 block entity 資料）。 */
    private static boolean dismantledSurvival(ConnectedGameTestPlayer miner, ServerWorld world, BlockPos pos, UUID chamber) {
        var player = miner.player();
        var registry = ChamberRegistryState.get(world.getServer()).registry();
        M5GameTestSupport.hud(miner);
        startMining(player, world, pos);
        var started = M5GameTestSupport.hud(miner);
        boolean cancelled = !player.interactionManager.tryBreakBlock(pos);
        var drops = takeDrops(world, pos);
        boolean ok = started.m9Overlays().isEmpty() && started.overlays().isEmpty() && cancelled && world.getBlockState(pos).isAir() && !registry.records().containsKey(chamber)
                && drops.size() == 1 && drops.getFirst().isOf(dev.quantumchamber.registry.ModItems.CHAMBER_CONTROLLER) && drops.getFirst().getComponentChanges().isEmpty();
        if (!ok) LOGGER.info("M9_NOT_DISMANTLED pos={} started={} cancelled={} state={} recorded={} drops={}", pos.toShortString(), started, cancelled, world.getBlockState(pos),
                registry.records().containsKey(chamber), drops);
        return ok;
    }

    /** {@code pos} 附近（1.5 格內）掉落物的物品（複本），讀完就移除。 */
    private static List<ItemStack> takeDrops(ServerWorld world, BlockPos pos) {
        var drops = new ArrayList<ItemStack>();
        for (var entity : world.getEntitiesByClass(ItemEntity.class, new Box(pos).expand(1.5), any -> true)) {
            drops.add(entity.getStack().copy());
            entity.discard();
        }
        return drops;
    }
}
