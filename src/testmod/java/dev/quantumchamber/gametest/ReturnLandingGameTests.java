package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.superposition.SessionState;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.apache.logging.log4j.Level;

/**
 * 1.3.3 S12：返還落點的安全。防的風險：S2 放寬之後，別人可以趁隊伍在走廊時往原艙倒岩漿或塞滿方塊，回來的人掉進岩漿（掉物品）或卡在方塊裡，走廊裡的掉落物被岩漿燒掉。
 * <p>每一案都是真的出發：全員進走廊之後由測試改艙內，再斷電返還；落點以 {@link #danger} 判斷（測試自己列的方塊與 bbox，不讀 production 的判斷）。
 */
public final class ReturnLandingGameTests implements FabricGameTest {
    /** 走廊返還的前 6 個預設地板格各放一種沒有碰撞的危險方塊：6 位玩家都要落在別格；其他格安全時不清、不挖；正中央安全時掉落物照舊落在正中央。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s12_landing_hazard_cells", tickLimit = 100000)
    public void returns_avoid_cells_holding_hazards(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        var hazards = List.of(Blocks.LAVA, Blocks.FIRE, Blocks.SWEET_BERRY_BUSH, Blocks.WITHER_ROSE, Blocks.POWDER_SNOW, Blocks.LAVA);
        new Trip(c, "s12_landing_hazard_cells", 6).run(t -> {
            for (int i = 0; i < hazards.size(); i++) t.put(1 + i % 5, 1, 1 + i / 5, hazards.get(i).getDefaultState());
            t.dropInCorridor(new ItemStack(Items.DIAMOND, 5));
        }, t -> {
            t.requireSafe();
            for (int i = 0; i < hazards.size(); i++) c.assertTrue(t.state(1 + i % 5, 1, 1 + i / 5).isOf(hazards.get(i)), "S12_CLEARED_TOO_MUCH：還有安全的位置時不清、不挖：" + i);
            c.assertTrue(t.clearings().isEmpty(), "S12_CLEARED_TOO_MUCH：沒有清理就沒有 INFO：" + t.clearings());
            c.assertTrue(t.item().getPos().squaredDistanceTo(ChamberSpaceCoordinates.position(t.f.frame, 3.5, 1, 3.5)) < 1e-9 && t.item().getStack().getCount() == 5,
                    "S12_ITEM_CENTER：正中央安全時掉落物照舊落在正中央：" + t.item());
            t.finish();
        });
    }

    /** 地板 25 格都有碰撞：20 格是站上去會受傷的方塊（岩漿塊、點燃的營火、仙人掌、裝岩漿的鍋釜），5 格是石頭；玩家與掉落物都要在石頭上面。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s12_landing_hazard_floor", tickLimit = 100000)
    public void returns_avoid_standing_on_hazards(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        var hazards = List.of(Blocks.MAGMA_BLOCK, Blocks.CAMPFIRE, Blocks.CACTUS, Blocks.LAVA_CAULDRON);
        new Trip(c, "s12_landing_hazard_floor", 3).run(t -> {
            for (int i = 0; i < 25; i++) t.put(1 + i % 5, 1, 1 + i / 5, (i < 20 ? hazards.get(i % 4) : Blocks.STONE).getDefaultState());
            t.dropInCorridor(new ItemStack(Items.DIAMOND, 5));
        }, t -> {
            t.requireSafe();
            for (var player : t.players()) c.assertTrue(t.local(player).y == 2 && t.local(player).z > 5, "S12_NOT_ON_STONE：要站在第 5 排的石頭上：" + t.local(player));
            c.assertTrue(danger(t.world, t.item().getBoundingBox(), t.floor()).isEmpty() && t.item().getStack().getCount() == 5, "S12_ITEM_ON_HAZARD：" + t.item());
            c.assertTrue(t.clearings().isEmpty(), "S12_CLEARED_TOO_MUCH：" + t.clearings());
            t.finish();
        });
    }

    /** 地板整層是岩漿、上面是空的：站上一層的候選腳下雖然是空氣，掉下去就是岩漿，所以整座艙不安全。清掉岩漿就有落點，不挖任何方塊；掉落物也完好。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s12_landing_lava_floor", tickLimit = 100000)
    public void lava_floor_is_drained_before_landing(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        new Trip(c, "s12_landing_lava_floor", 2).run(t -> {
            t.fill((x, y, z) -> y == 1 ? Blocks.LAVA.getDefaultState() : y == 5 ? Blocks.STONE.getDefaultState() : null);
            t.dropInCorridor(new ItemStack(Items.DIAMOND, 5));
        }, t -> {
            t.requireSafe();
            c.assertTrue(t.count(state -> state.getFluidState().isEmpty() && !state.isIn(BlockTags.FIRE)) == 125 && t.count(state -> state.isOf(Blocks.STONE)) == 25,
                    "S12_NOT_DRAINED：艙內的岩漿全部清掉，其他方塊不動");
            c.assertTrue(t.clearings().size() == 1, "S12_CLEAR_LOG：清理記一則 INFO：" + t.clearings());
            c.assertTrue(danger(t.world, t.item().getBoundingBox(), t.floor()).isEmpty() && t.item().getStack().getCount() == 5, "S12_ITEM_LOST：" + t.item());
            t.finish();
        });
    }

    /**
     * 艙內 125 格全滿：最底一層是裝了鑽石的木桶，其他是石頭，另有岩漿與火各一格。落點挖開兩格，挖掉的方塊照常掉落、木桶內容一顆不少；岩漿與火清掉；其他方塊與外殼不動。
     * 三位玩家共用落點、都不受傷；只清一次。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s12_landing_filled", tickLimit = 100000)
    public void filled_chamber_is_dug_once_and_keeps_every_item(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        new Trip(c, "s12_landing_filled", 3).run(t -> {
            t.fill((x, y, z) -> y == 1 ? Blocks.BARREL.getDefaultState() : Blocks.STONE.getDefaultState());
            for (int x = 1; x <= 5; x++) for (int z = 1; z <= 5; z++) ((BarrelBlockEntity) t.world.getBlockEntity(t.at(x, 1, z))).setStack(0, new ItemStack(Items.DIAMOND, 3));
            t.put(3, 4, 3, Blocks.LAVA.getDefaultState());
            t.put(2, 5, 2, Blocks.FIRE.getDefaultState());
        }, t -> {
            t.requireSafe();
            int barrels = t.count(state -> state.isOf(Blocks.BARREL)), stones = t.count(state -> state.isOf(Blocks.STONE)), air = t.count(BlockState::isAir);
            c.assertTrue(barrels == 24 && stones == 97 && air == 4, "S12_DUG：只挖開落點兩格，另外清掉岩漿與火各一格：barrel=" + barrels + " stone=" + stones + " air=" + air);
            c.assertTrue(t.dropped(Items.BARREL) == 1 && t.dropped(Items.COBBLESTONE) == 1 && t.dropped(Items.DIAMOND) == 3,
                    "S12_DROPS：挖掉的方塊照常掉落，容器內容不能吞掉：barrel=" + t.dropped(Items.BARREL) + " cobblestone=" + t.dropped(Items.COBBLESTONE) + " diamond=" + t.dropped(Items.DIAMOND));
            c.assertTrue(t.clearings().size() == 1, "S12_CLEAR_LOG：清理記一則 INFO：" + t.clearings());
            t.finish();
        });
    }

    /** 艙內塞滿沙子：只挖兩格的話，上面的沙子會掉下來把人埋住。返還之後再過 40 個 tick，玩家仍不在方塊裡；沙子一格不少。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s12_landing_sand", tickLimit = 100000)
    public void sand_does_not_bury_the_returned_player(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        new Trip(c, "s12_landing_sand", 1).run(t -> t.fill((x, y, z) -> Blocks.SAND.getDefaultState()), t -> {
            t.requireSafe();
            c.runAtTick(c.getTick() + 40, t.step.apply(() -> {
                t.requireSafe();
                c.assertTrue(t.count(state -> state.isOf(Blocks.SAND)) + t.dropped(Items.SAND) == 125, "S12_SAND_LOST：沙子不能不見");
                t.finish();
            }));
        });
    }

    /** 沙子中間夾一層岩漿：清掉岩漿之後，落點上方隔著空格的沙子也會掉下來，要一起挖掉。40 個 tick 之後玩家仍不在方塊裡，沙子一格不少。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s12_landing_sand_over_lava", tickLimit = 100000)
    public void sand_left_hanging_by_drained_lava_does_not_bury_the_player(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        new Trip(c, "s12_landing_sand_over_lava", 1).run(t -> t.fill((x, y, z) -> (y == 3 ? Blocks.LAVA : Blocks.SAND).getDefaultState()), t -> {
            t.requireSafe();
            c.runAtTick(c.getTick() + 40, t.step.apply(() -> {
                t.requireSafe();
                c.assertTrue(t.count(state -> state.isOf(Blocks.SAND)) + t.dropped(Items.SAND) == 100, "S12_SAND_LOST：沙子不能不見");
                c.assertTrue(t.clearings().size() == 1, "S12_CLEAR_LOG：" + t.clearings());
                t.finish();
            }));
        });
    }

    /** 隊友離線：先回來的人已清過一次；之後又被倒滿岩漿，離線的人登入返還時照樣要有安全的落點（每個人的返還各清一次，不是每個 tick 清）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s12_landing_late_return", tickLimit = 100000)
    public void late_participant_is_safe_after_the_chamber_is_refilled(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        var trip = new Trip(c, "s12_landing_late_return", 2);
        trip.active(t -> {
            var online = t.f.players.getFirst().player();
            var offline = t.f.players.remove(1);
            t.hooks.add(offline::close);
            var absent = offline.player().getUuid();
            var profile = offline.player().getGameProfile();
            t.fill((x, y, z) -> Blocks.LAVA.getDefaultState());
            t.f.power();
            offline.disconnect();
            await(c, t.step, "S12_FIRST_NOT_RETURNED", () -> returned(t, online.getUuid()), () -> "record=" + t.f.record(), () -> {
                t.requireSafe();
                c.assertTrue(t.clearings().size() == 1, "第一位返還清一次：" + t.clearings());
                t.fill((x, y, z) -> Blocks.LAVA.getDefaultState());
                c.runAtTick(c.getTick() + 5, t.step.apply(() -> {
                    c.assertTrue(t.count(state -> state.isOf(Blocks.LAVA)) == 125 && t.clearings().size() == 1, "S12_CLEARED_EVERY_TICK：沒有人要返還時不清：" + t.clearings());
                    t.f.players.add(new ConnectedGameTestPlayer(t.world, profile));
                    var late = t.f.players.getLast().player();
                    c.assertTrue(late.getUuid().equals(absent) && late.getServerWorld() == t.f.target, "前提：離線的人登入時還在走廊");
                    await(c, t.step, "S12_LATE_NOT_RETURNED", () -> late.getServerWorld() == t.world, () -> "record=" + t.f.record(), () -> {
                        t.requireSafe();
                        c.assertTrue(t.clearings().size() == 2, "離線的人返還時再清一次：" + t.clearings());
                        t.finish();
                    });
                }));
            });
        });
    }

    /** 入場失敗的回復：玩家已移進走廊、最後的 checkpoint 失敗而整組移回原位，這時原位有岩漿：改放到安全的位置，不把他放回岩漿裡。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s12_landing_entry_rollback", tickLimit = 100000)
    public void failed_entry_rolls_back_to_a_safe_position(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        var trip = new Trip(c, "s12_landing_entry_rollback", 1);
        var player = trip.f.players.getFirst().player();
        c.waitAndRun(2, trip.step.apply(trip.f::power));
        await(c, trip.step, "S12_NO_ARMING", () -> trip.f.record() != null && trip.f.record().state() == SessionState.ARMING, () -> "record=" + trip.f.record(), () -> {
            trip.sid = trip.f.record().sessionUuid();
            var marker = "quantumchamber$rawRecoveryMarker";
            var original = M4CandidateTestAccess.get(player, marker);
            Runnable restore = () -> M4CandidateTestAccess.set(player, marker, original);
            trip.hooks.add(restore);
            M4CandidateTestAccess.set(player, marker, NbtString.of("s12-corrupt-marker"));
            trip.put(1, 1, 1, Blocks.LAVA.getDefaultState());
            await(c, trip.step, "S12_NO_ROLLBACK", trip.f::returning, () -> "record=" + trip.f.record(), () -> {
                c.assertTrue(player.getServerWorld() == trip.world, "入場失敗，已移動的人回到原艙");
                trip.requireSafe();
                c.assertTrue(trip.state(1, 1, 1).isOf(Blocks.LAVA) && trip.clearings().isEmpty(), "還有安全的位置，不清理");
                restore.run();
                trip.finish();
            });
        });
    }

    private static boolean returned(Trip t, UUID player) {
        var record = t.f.record();
        return record != null && record.participants().stream().anyMatch(person -> person.playerUuid().equals(player) && person.returned());
    }

    // ---- 共用 ----

    @FunctionalInterface
    interface Filler { BlockState at(int x, int y, int z); }

    /** 一座原艙的一趟旅程：入場 → 改艙內 → 斷電 → 全員回到原艙的那個 tick 核對 → 正式收尾。 */
    static final class Trip {
        final TestContext c;
        final String label;
        final M2CorridorGameTests.NativeEntry f;
        final M2CorridorGameTests.TestHooks hooks = new M2CorridorGameTests.TestHooks();
        final Function<Runnable, Runnable> step;
        final ServerWorld world;
        final LogCapture log;
        UUID sid, itemId;

        Trip(TestContext c, String label, int count) {
            this.c = c; this.label = label;
            f = new M2CorridorGameTests.NativeEntry(c, count);
            world = c.getWorld();
            step = M9StartRejectionSupport.defaultStep(c, f, hooks);
            log = new LogCapture("quantumchamber");
            hooks.add(log::close);
        }

        /** 入場完成之後執行 {@code body}（{@link #sid} 已設定）。 */
        void active(Consumer<Trip> body) {
            c.waitAndRun(2, step.apply(f::power));
            await(c, step, "S12_NOT_ENTERED（" + label + "）", f::activeReady, () -> "record=" + f.record(), () -> {
                sid = f.record().sessionUuid();
                body.accept(this);
            });
        }

        void run(Consumer<Trip> prepare, Consumer<Trip> landed) {
            active(ignored -> {
                prepare.accept(this);
                f.power();
                await(c, step, "S12_NOT_RETURNED（" + label + "）", () -> players().stream().allMatch(player -> player.getServerWorld() == world)
                        && (itemId == null || world.getEntity(itemId) != null), () -> "record=" + f.record(), () -> landed.accept(this));
            });
        }

        /** 正式收尾（已斷電就只等返還完成），最後清空艙內。 */
        void finish() { finish(() -> { }); }

        /** 同 {@link #finish()}；{@code check} 在這趟旅程正式收尾（紀錄已移除）之後執行。 */
        void finish(Runnable check) {
            f.trustedTeardown((int) c.getTick() + 1, () -> { check.run(); fill((x, y, z) -> Blocks.AIR.getDefaultState()); c.complete(); }, hooks);
        }

        List<ServerPlayerEntity> players() { return f.players.stream().map(ConnectedGameTestPlayer::player).toList(); }
        BlockPos at(int x, int y, int z) { return ChamberGeometry.localToWorld(f.frame, x, y, z); }
        BlockState state(int x, int y, int z) { return world.getBlockState(at(x, y, z)); }
        Vec3d local(Entity entity) { return ChamberSpaceCoordinates.localPosition(f.frame, entity.getPos()); }
        int floor() { return f.frame.controllerPos().getY() - 6; }

        /** 不觸發鄰格更新（測試要的是「返還當下艙內長這樣」，不是佈置過程的連鎖反應）。 */
        void put(int x, int y, int z, BlockState state) {
            world.setBlockState(at(x, y, z), state, Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            c.assertTrue(state(x, y, z).isOf(state.getBlock()), "S12_FIXTURE：艙內要能放 " + state);
        }

        /** 由下往上填滿艙內；null 是不動那一格。 */
        void fill(Filler filler) {
            for (int y = 1; y <= 5; y++) for (int x = 1; x <= 5; x++) for (int z = 1; z <= 5; z++) {
                var state = filler.at(x, y, z);
                if (state != null) put(x, y, z, state);
            }
        }

        int count(java.util.function.Predicate<BlockState> predicate) {
            int found = 0;
            for (int x = 1; x <= 5; x++) for (int y = 1; y <= 5; y++) for (int z = 1; z <= 5; z++) if (predicate.test(state(x, y, z))) found++;
            return found;
        }

        int dropped(Item item) {
            return world.getEntitiesByClass(ItemEntity.class, ChamberGeometry.interiorBox(f.frame).expand(1), entity -> entity.getStack().isOf(item)).stream()
                    .mapToInt(entity -> entity.getStack().getCount()).sum();
        }

        void dropInCorridor(ItemStack stack) {
            var view = f.pages.currentMappings(sid).instances().getFirst();
            var position = f.pages.toPhysical(view.ref(), new CorridorPageManager.LogicalPose(3.5, 1, 20.5, Vec3d.ZERO, 0, 0)).position();
            var item = new ItemEntity(f.target, position.x, position.y, position.z, stack);
            item.setNoGravity(true);
            item.setVelocity(Vec3d.ZERO);
            item.setNeverDespawn();
            item.setPickupDelayInfinite();
            c.assertTrue(f.target.spawnEntity(item), "S12_FIXTURE：走廊裡的掉落物");
            itemId = item.getUuid();
        }

        ItemEntity item() { return (ItemEntity) world.getEntity(itemId); }

        List<String> clearings() { return log.matching(Level.INFO, "返還落點", sid.toString()).stream().map(LogCapture.Entry::message).toList(); }

        /** 在原艙的每一位玩家：bbox 完整在艙內、不與方塊碰撞、沒有碰到或站在會傷人的方塊上；外殼沒有少。 */
        void requireSafe() {
            for (var player : players()) {
                if (player.getServerWorld() != world) continue;
                var box = player.getBoundingBox();
                c.assertTrue(ChamberOccupantService.contains(ChamberGeometry.interiorBox(f.frame), box), "S12_OUTSIDE（" + label + "）：" + local(player));
                var danger = new ArrayList<>(danger(world, box, floor()));
                if (!world.isSpaceEmpty(player, box)) danger.add("collision");
                if (!danger.isEmpty()) throw new GameTestException("S12_UNSAFE_LANDING（" + label + "）：落點 local=" + local(player) + " " + danger);
            }
            c.assertTrue(new dev.quantumchamber.chamber.ChamberDetector().validate(new dev.quantumchamber.chamber.WorldChamberBlockView(world), f.frame).valid(), "S12_SHELL：艙體自己的方塊不動");
        }
    }

    /** bbox 碰到的格，以及往下到第一個有碰撞的方塊為止（含），有哪些會傷人的方塊。 */
    static List<String> danger(ServerWorld world, Box box, int floorY) {
        var found = new ArrayList<String>();
        int minX = (int) Math.floor(box.minX), maxX = (int) Math.floor(box.maxX - 1e-7), minZ = (int) Math.floor(box.minZ), maxZ = (int) Math.floor(box.maxZ - 1e-7);
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            for (int y = (int) Math.floor(box.maxY - 1e-7); y >= floorY; y--) {
                var pos = new BlockPos(x, y, z);
                var state = world.getBlockState(pos);
                if (hurts(state)) found.add(state.getBlock() + "@" + pos);
                if (pos.getY() < box.minY - 1e-7 && !state.getCollisionShape(world, pos).isEmpty()) break;
            }
        }
        return found;
    }

    private static boolean hurts(BlockState state) {
        return List.of(Blocks.LAVA, Blocks.FIRE, Blocks.SOUL_FIRE, Blocks.MAGMA_BLOCK, Blocks.CAMPFIRE, Blocks.SOUL_CAMPFIRE, Blocks.LAVA_CAULDRON, Blocks.CACTUS,
                Blocks.SWEET_BERRY_BUSH, Blocks.WITHER_ROSE, Blocks.POWDER_SNOW).contains(state.getBlock());
    }

    /** 每個 test tick 判斷 {@code condition}，成立時執行 {@code then}；60 秒內不成立以 {@code marker} 失敗。 */
    static void await(TestContext c, Function<Runnable, Runnable> step, String marker, BooleanSupplier condition, Supplier<String> diagnostics, Runnable then) {
        await(c, step, c.getTick() + 1, System.nanoTime() + TimeUnit.SECONDS.toNanos(60), marker, condition, diagnostics, then);
    }

    private static void await(TestContext c, Function<Runnable, Runnable> step, long tick, long deadline, String marker, BooleanSupplier condition,
            Supplier<String> diagnostics, Runnable then) {
        c.runAtTick(tick, step.apply(() -> {
            if (condition.getAsBoolean()) then.run();
            else if (System.nanoTime() >= deadline) throw new GameTestException(marker + "：" + diagnostics.get());
            else await(c, step, tick + 1, deadline, marker, condition, diagnostics, then);
        }));
    }
}
