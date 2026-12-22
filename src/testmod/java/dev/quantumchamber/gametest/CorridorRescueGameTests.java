package dev.quantumchamber.gametest;

import com.mojang.authlib.GameProfile;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionWorld;
import java.util.Set;
import java.util.function.Function;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * 1.3.3 S8：走廊救援。防的風險（H3-2、H2-1）：玩家人在走廊世界、卻不是任何進行中旅程還沒返還的參與者（紀錄已不在、被傳送進來、登入時就在走廊、已返還卻又回到走廊）時沒有任何程式處理，
 * 掉進虛空或困在挖不動的牆裡；S9 之後外人不再擋住清理，所以清空或蓋幾何之前也要先把範圍內的外人送走，不能把地板從他腳下清掉。
 * <p>被送走的人：存活、非旁觀；物品與藥效不變，落點是他的重生點（這裡用強制重生點，位置可以精確斷言），收到一則 actionbar。旁觀者與進行中旅程的參與者不受影響
 * （{@code CorridorOutsiderGameTests} 與每一個入場案都會看到）。
 */
public final class CorridorRescueGameTests implements FabricGameTest {
    static final String RESCUED = "message.quantumchamber.corridor.rescued";

    /** 沒有任何旅程，被傳送進走廊世界的人：前 10 ticks 還在（寬限 20 ticks），之後被送到重生點。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s8_teleported_outsider", tickLimit = 100000)
    public void teleported_outsider_is_sent_to_respawn_point_after_grace(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var step = plainStep(hooks);
        c.runAtTick(2, step.apply(() -> {
            var stray = new Stray(c, hooks, "s8_teleported_outsider");
            stray.enter(new Vec3d(40000.5, 100, 40000.5));
            c.runAtTick(c.getTick() + 10, step.apply(() -> c.assertTrue(stray.player.getServerWorld() == stray.corridor,
                    "S8_TOO_EARLY：寬限 20 ticks 之內不送走（同一 tick 的入場、返還、換頁不會誤判）")));
            stray.awaitHome(step, () -> { hooks.release(); c.complete(); });
        }));
    }

    /** 登入時就在走廊世界（傳送進去之後立刻斷線、再登入；沒有任何旅程）：送到重生點。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s8_login_inside_corridor", tickLimit = 100000)
    public void player_logging_in_inside_the_corridor_is_sent_to_respawn_point(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var step = plainStep(hooks);
        c.runAtTick(2, step.apply(() -> {
            var first = new Stray(c, hooks, "s8_login_inside_corridor");
            first.enter(new Vec3d(41000.5, 100, 41000.5));
            var profile = first.player.getGameProfile();
            first.connection.disconnect();
            c.runAtTick(c.getTick() + 2, step.apply(() -> {
                var again = new Stray(c, hooks, "s8_login_inside_corridor", profile, first);
                c.assertTrue(again.player.getServerWorld() == again.corridor, "S8_FIXTURE：重新登入時人在走廊世界：" + again.player.getServerWorld().getRegistryKey().getValue());
                again.awaitHome(step, () -> { hooks.release(); c.complete(); });
            }));
        }));
    }

    /**
     * 已返還的參與者又回到走廊（兩人出發、乙斷線、斷電：甲被送回、紀錄因為乙還在；再把甲傳進走廊）：甲被送回那座艙裡，紀錄不變。之後乙登入、旅程收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s8_returned_participant", tickLimit = 100000)
    public void returned_participant_found_in_the_corridor_goes_back_to_the_chamber(TestContext c) {
        var label = "s8_returned_participant";
        if (!NativeCheckpointCases.begin(c)) return;
        var f = new M2CorridorGameTests.NativeEntry(c, 2);
        var hooks = new M2CorridorGameTests.TestHooks();
        ConnectedGameTestPlayer[] rejoined = {null};
        hooks.add(() -> { if (rejoined[0] != null) rejoined[0].close(); });
        var step = M9StartRejectionSupport.defaultStep(c, f, hooks);
        var journal = SessionRecoveryState.get(f.server);
        c.waitAndRun(2, step.apply(f::power));
        CorridorRemapJournalFaultGameTests.await(c, step, 3, label + "：沒有入場", f::activeReady, () -> "record=" + f.record(), () -> {
            var sid = f.record().sessionUuid();
            var first = f.players.getFirst();
            var player = first.player();
            var inside = f.pages.toPhysical(sid, 3.5, 1, 3.5);
            var second = f.players.remove(1);
            var profile = second.player().getGameProfile();
            second.disconnect();
            f.power();
            CorridorRemapJournalFaultGameTests.await(c, step, c.getTick() + 1, label + "：甲沒有被送回原艙", () -> returned(journal, sid, player), () -> "record=" + f.record(), () -> {
                c.assertTrue(player.teleport(f.target, inside.x, inside.y, inside.z, Set.of(), 0, 0) && player.getServerWorld() == f.target, "S8_FIXTURE：已返還的甲又進到走廊");
                M5GameTestSupport.hud(first);
                CorridorRemapJournalFaultGameTests.await(c, step, c.getTick() + 1, "S8_NOT_RESCUED（" + label + "）：已返還的參與者沒有被送回艙",
                        () -> player.getServerWorld() == c.getWorld(), () -> "甲@" + player.getServerWorld().getRegistryKey().getValue(), () -> {
                    c.assertTrue(ChamberOccupantService.contains(ChamberGeometry.interiorBox(f.frame), player.getBoundingBox()),
                            "S8_NOT_IN_CHAMBER（" + label + "）：送回的是那座艙的艙內：" + player.getPos());
                    c.assertTrue(M5GameTestSupport.hud(first).overlays().contains(RESCUED), "S8_NO_MESSAGE（" + label + "）：被送走的人收到提示");
                    var record = f.record();
                    c.assertTrue(record != null && record.sessionUuid().equals(sid) && record.state() == SessionState.RETURNING && returned(journal, sid, player),
                            "S8_RECORD_CHANGED（" + label + "）：紀錄不變（仍在等乙）：" + record);
                    rejoined[0] = new ConnectedGameTestPlayer(c.getWorld(), profile);
                    CorridorRemapJournalFaultGameTests.await(c, step, c.getTick() + 1, label + "：乙登入之後旅程沒有收尾", () -> f.record() == null
                            && !journal.records().containsKey(sid), () -> "record=" + f.record(), () -> { hooks.release(); f.close(); c.complete(); });
                });
            });
        });
    }

    /** 進行中的旅程，生存模式的外人被傳送到這趟的走廊裡：外人被送到重生點，旅程照常（60 ticks 後仍是 SUPERPOSITION），之後斷電正常收尾。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s8_outsider_in_active_trip", tickLimit = 100000)
    public void outsider_inside_an_active_trip_is_sent_away_and_the_trip_goes_on(TestContext c) {
        trip(c, "s8_outsider_in_active_trip", (t, stray) -> {
            stray.enter(t.f.pages.toPhysical(t.sid, 3.5, 1, 10.5));
            long placed = c.getTick();
            stray.awaitHome(t.step, () -> c.runAtTick(Math.max(c.getTick() + 1, placed + 60), t.step.apply(() -> {
                t.requireTrip("外人被送走之後");
                t.f.trustedTeardown((int) c.getTick() + 1, c::complete, t.hooks);
            })));
        });
    }

    /**
     * 返還收尾時外人站在這趟的走廊裡（斷電的同一個 tick 把他傳進去）：清空走廊之前先把他送到重生點，他在走廊世界的每一個 tick 腳下都還有地板；隊伍照常收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s8_outsider_during_release", tickLimit = 100000)
    public void outsider_standing_in_a_lease_being_released_is_sent_away_first(TestContext c) {
        trip(c, "s8_outsider_during_release", (t, stray) -> {
            stray.enter(t.f.pages.toPhysical(t.sid, 3.5, 1, 10.5));
            stray.watchFloor(t.step);
            t.f.trustedTeardown((int) c.getTick() + 1, () -> {
                stray.requireHome("返還收尾之後");
                c.complete();
            }, t.hooks);
        });
    }

    /**
     * 換頁之後外人站在正在退休的那一頁裡（新頁發布的那個 tick 把他傳進舊頁）：清空舊頁之前先把他送到重生點，腳下的地板沒有被清掉；舊頁照常退休、旅程照常。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s8_outsider_in_retiring_page", tickLimit = 100000)
    public void outsider_standing_in_a_retiring_page_is_sent_away_first(TestContext c) {
        trip(c, "s8_outsider_in_retiring_page", (t, stray) -> {
            var old = t.f.pages.toPhysical(t.sid, 3.5, 1, 10.5);
            var journal = SessionRecoveryState.get(t.f.server);
            M2CorridorGameTests.walkNative(t.f, t.f.players.getFirst().player(), 96.5);
            CorridorRemapJournalFaultGameTests.await(c, t.step, c.getTick() + 1, t.label + "：沒有換頁", () -> t.f.pages.currentMappings(t.sid).epoch() == 2,
                    () -> "record=" + t.f.record(), () -> {
                c.assertTrue(journal.flushedRecords().get(t.sid).spaceLeases().size() == 2, "S8_FIXTURE（" + t.label + "）：新頁剛發布、舊頁還沒退休");
                stray.enter(old);
                stray.watchFloor(t.step);
                CorridorRemapJournalFaultGameTests.await(c, t.step, c.getTick() + 1, "S8_PAGE_NOT_RETIRED（" + t.label + "）：舊頁沒有退休",
                        () -> journal.flushedRecords().get(t.sid).spaceLeases().size() == 1 && stray.player.getServerWorld() != stray.corridor,
                        () -> "leases=" + journal.flushedRecords().get(t.sid).spaceLeases().size() + " 外人@" + stray.player.getServerWorld().getRegistryKey().getValue(), () -> {
                    stray.requireHome("舊頁退休之後");
                    t.requireTrip("舊頁退休之後");
                    t.f.trustedTeardown((int) c.getTick() + 1, c::complete, t.hooks);
                });
            });
        });
    }

    private static boolean returned(SessionRecoveryState journal, java.util.UUID sid, ServerPlayerEntity player) {
        var record = journal.flushedRecords().get(sid);
        return record != null && record.state() == SessionState.RETURNING
                && record.participants().stream().anyMatch(person -> person.playerUuid().equals(player.getUuid()) && person.returned());
    }

    /** 一趟從原艙出發、已入場的一人旅程。 */
    private record Trip(TestContext c, M2CorridorGameTests.NativeEntry f, M2CorridorGameTests.TestHooks hooks, Function<Runnable, Runnable> step, java.util.UUID sid, String label) {
        void requireTrip(String where) {
            var record = f.record();
            var player = f.players.getFirst().player();
            c.assertTrue(record != null && record.sessionUuid().equals(sid) && record.state() == SessionState.SUPERPOSITION && player.getServerWorld() == f.target,
                    "S8_TRIP_ENDED（" + label + "，" + where + "）：外人不得讓旅程結束：record=" + (record == null ? "none" : record.state()));
        }
    }

    private static void trip(TestContext c, String label, java.util.function.BiConsumer<Trip, Stray> body) {
        if (!NativeCheckpointCases.begin(c)) return;
        var f = new M2CorridorGameTests.NativeEntry(c, 1);
        var hooks = new M2CorridorGameTests.TestHooks();
        var step = M9StartRejectionSupport.defaultStep(c, f, hooks);
        c.waitAndRun(2, step.apply(f::power));
        CorridorRemapJournalFaultGameTests.await(c, step, 3, label + "：沒有入場", f::activeReady, () -> "record=" + f.record(),
                () -> body.accept(new Trip(c, f, hooks, step, f.record().sessionUuid(), label), new Stray(c, hooks, label)));
    }

    /**
     * 給 {@code player} 一個測試區上方的強制重生點（位置可精確斷言；不需要床），回傳他重生時站的位置。測試世界是天然地形、場地位置隨機：旁邊的地下水會流進清空的場地，
     * 重生點那一格有水時原版改送世界出生點（1.3.3 在 Linux 測試機實際遇到），所以用玻璃圍起來。
     */
    static Vec3d respawnPoint(TestContext c, ServerPlayerEntity player) {
        var spawn = c.getAbsolutePos(new BlockPos(1, 30, 1));
        for (var pos : BlockPos.iterate(spawn.add(-1, -1, -1), spawn.add(1, 2, 1))) {
            boolean inside = pos.getX() == spawn.getX() && pos.getZ() == spawn.getZ() && (pos.getY() == spawn.getY() || pos.getY() == spawn.getY() + 1);
            c.getWorld().setBlockState(pos.toImmutable(), (inside ? Blocks.AIR : Blocks.GLASS).getDefaultState(), 2);
        }
        player.setSpawnPoint(World.OVERWORLD, spawn, 90, true, false);
        return new Vec3d(spawn.getX() + 0.5, spawn.getY() + 0.1, spawn.getZ() + 0.5);
    }

    /** 沒有夾具的案：失敗時先釋放 hooks（關掉連線）。 */
    private static Function<Runnable, Runnable> plainStep(M2CorridorGameTests.TestHooks hooks) {
        return body -> () -> {
            try { body.run(); }
            catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
        };
    }

    /**
     * 生存模式、不屬於任何旅程的玩家：身上有物品與藥效，重生點是測試區上方的強制重生點（位置可精確斷言；不需要床）。{@link #enter} 把他傳進走廊世界。
     */
    private static final class Stray {
        final TestContext c;
        final String label;
        final ConnectedGameTestPlayer connection;
        final ServerPlayerEntity player;
        final ServerWorld corridor;
        final NbtElement inventory;
        final Vec3d home;

        Stray(TestContext c, M2CorridorGameTests.TestHooks hooks, String label) { this(c, hooks, label, null, null); }

        /** {@code profile} 不是 null 時是同一位玩家重新登入：物品與重生點沿用 {@code before} 的（存在 playerdata 裡）。 */
        Stray(TestContext c, M2CorridorGameTests.TestHooks hooks, String label, GameProfile profile, Stray before) {
            this.c = c; this.label = label;
            connection = profile == null ? new ConnectedGameTestPlayer(c.getWorld()) : new ConnectedGameTestPlayer(c.getWorld(), profile);
            hooks.add(connection::close);
            player = connection.player();
            corridor = c.getWorld().getServer().getWorld(SuperpositionWorld.KEY);
            player.setNoGravity(true);
            if (before == null) {
                home = respawnPoint(c, player);
                player.getInventory().setStack(0, new ItemStack(Items.DIAMOND, 3));
                player.getInventory().setStack(9, new ItemStack(Items.TORCH, 11));
                player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1_000_000));
                inventory = player.writeNbt(new NbtCompound()).get("Inventory").copy();
            } else { inventory = before.inventory; home = before.home; }
        }

        void enter(Vec3d at) {
            player.fallDistance = 30;
            c.assertTrue(player.teleport(corridor, at.x, at.y, at.z, Set.of(), 0, 0) && player.getServerWorld() == corridor && !player.isSpectator(),
                    "S8_FIXTURE（" + label + "）：外人進走廊世界");
            M5GameTestSupport.hud(connection);
        }

        /** 60 秒內離開走廊世界，然後核對 {@link #requireHome}。 */
        void awaitHome(Function<Runnable, Runnable> step, Runnable then) {
            CorridorRemapJournalFaultGameTests.await(c, step, c.getTick() + 1, "S8_NOT_RESCUED（" + label + "）：人還在走廊世界", () -> player.getServerWorld() != corridor,
                    () -> "pos=" + player.getPos(), () -> { requireHome("離開走廊之後"); then.run(); });
        }

        /** 在重生點、活著、物品與藥效不變、墜落距離歸零，收到恰一則提示。 */
        void requireHome(String where) {
            c.assertTrue(player.getServerWorld() == c.getWorld() && player.getPos().squaredDistanceTo(home) < 1e-6 && player.isAlive() && !player.isRemoved(),
                    "S8_NOT_AT_RESPAWN_POINT（" + label + "，" + where + "）：人要活著在重生點 " + home + "：world=" + player.getServerWorld().getRegistryKey().getValue()
                            + " pos=" + player.getPos() + " alive=" + player.isAlive() + " 重生點的方塊=" + c.getWorld().getBlockState(BlockPos.ofFloored(home)));
            var now = player.writeNbt(new NbtCompound()).get("Inventory");
            if (!inventory.equals(now)) throw new GameTestException("S8_ITEMS_CHANGED（" + label + "，" + where + "）：物品不變：" + now);
            c.assertTrue(player.hasStatusEffect(ModEffects.QUANTUM_STATE) && player.fallDistance == 0, "S8_STATE_CHANGED（" + label + "，" + where + "）：藥效保留、墜落距離歸零："
                    + player.hasStatusEffect(ModEffects.QUANTUM_STATE) + " fall=" + player.fallDistance);
            var prompts = M5GameTestSupport.hud(connection).overlays().stream().filter(RESCUED::equals).count();
            c.assertTrue(prompts == 1, "S8_NO_MESSAGE（" + label + "，" + where + "）：被送走的人收到恰一則提示：" + prompts);
        }

        /** 他還在走廊世界的每一個 tick，腳下那一格都不是空氣（地板沒有從他腳下被清掉）；離開之後停止。 */
        void watchFloor(Function<Runnable, Runnable> step) {
            var floor = BlockPos.ofFloored(player.getPos()).down();
            c.assertTrue(!corridor.getBlockState(floor).isAir(), "S8_FIXTURE（" + label + "）：外人腳下有走廊地板：" + floor);
            watchFloor(step, floor, c.getTick() + 1);
        }

        private void watchFloor(Function<Runnable, Runnable> step, BlockPos floor, long tick) {
            c.runAtTick(tick, step.apply(() -> {
                if (player.getServerWorld() != corridor) return;
                if (corridor.getBlockState(floor).isAir()) throw new GameTestException("S8_FLOOR_CLEARED（" + label + "）：外人還在走廊裡，腳下的地板就被清掉了：" + floor);
                watchFloor(step, floor, tick + 1);
            }));
        }
    }
}
