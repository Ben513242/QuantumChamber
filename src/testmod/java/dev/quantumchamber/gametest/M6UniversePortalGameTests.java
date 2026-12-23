package dev.quantumchamber.gametest;

import dev.quantumchamber.superposition.SuperpositionWorld;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import dev.quantumchamber.universe.DimensionRole;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.NetherPortalBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.TeleportTarget;
import net.minecraft.world.World;

/**
 * 1.5.0 P2：平行宇宙點得起地獄門，通往共用的地獄；從地獄門回來時回到進去的那個宇宙。
 * <p>同一個 server 只物化一次宇宙，各案用不重疊的座標。兩邊的門都由測試先蓋好（地獄座標是宇宙的 1/8），不靠原版臨時找地方蓋。
 */
public final class M6UniversePortalGameTests implements FabricGameTest {
    private static final String NBT_KEY = "quantumchamber:nether_portal_from";
    private static MinecraftServer sharedServer;
    private static ServerWorld shared;

    private static ServerWorld universe(MinecraftServer server) {
        if (sharedServer != server || shared == null) {
            sharedServer = server;
            shared = M6ProfileProbePhases.fixtureSource(server, UniverseId.of(UUID.randomUUID()), "normal");
        }
        return shared;
    }

    /** 宇宙裡的黑曜石框點火成門；走廊世界不行。防的風險：打火石只放出普通的火。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_portal", tickLimit = 2400)
    public void a_portal_can_be_lit_in_a_universe_but_not_in_the_corridor(TestContext context) {
        var server = context.getWorld().getServer();
        var universe = universe(server);
        var pos = new BlockPos(4000, 150, 0);
        frame(universe, pos);
        universe.setBlockState(pos, Blocks.FIRE.getDefaultState());
        context.assertTrue(universe.getBlockState(pos).isOf(Blocks.NETHER_PORTAL) && universe.getBlockState(pos.add(1, 2, 0)).isOf(Blocks.NETHER_PORTAL), "宇宙裡點火成門");
        var corridor = server.getWorld(SuperpositionWorld.KEY);
        var inside = new BlockPos(4000, 150, 0);
        frame(corridor, inside);
        corridor.setBlockState(inside, Blocks.FIRE.getDefaultState());
        context.assertTrue(!corridor.getBlockState(inside).isOf(Blocks.NETHER_PORTAL), "走廊世界點不起門");
        for (int dx = -1; dx <= 2; dx++) for (int dy = -1; dy <= 3; dy++) corridor.setBlockState(inside.add(dx, dy, 0), Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
        context.complete();
    }

    /** 玩家從宇宙進地獄再回來：回到同一個宇宙；回來之後紀錄清掉，再從原本的主世界進出就照原版。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_portal", tickLimit = 2400)
    public void a_player_returns_to_the_universe_he_left(TestContext context) {
        var trip = new Trip(context, 5000);
        try (var connection = new ConnectedGameTestPlayer(trip.overworld)) {
            var player = connection.player();
            enter(player, trip.universe, trip.portal);
            through(context, trip.universe, player, trip.portal, trip.nether, "宇宙 → 地獄");
            context.assertTrue(player.writeNbt(new NbtCompound()).getString(NBT_KEY).equals(trip.universe.getRegistryKey().getValue().toString()), "來處存進玩家檔");
            through(context, trip.nether, player, trip.netherPortal, trip.universe, "地獄 → 進去的那個宇宙");
            context.assertTrue(!player.writeNbt(new NbtCompound()).contains(NBT_KEY), "回來之後紀錄清掉");
            enter(player, trip.overworld, trip.portal);
            enter(player, trip.nether, trip.netherPortal);
            through(context, trip.nether, player, trip.netherPortal, trip.overworld, "沒有紀錄：照原版到原本的主世界");
        }
        context.complete();
    }

    /** 從宇宙進地獄、改用別的方法回到主世界，再從主世界的門進出：舊紀錄不算。防的風險：莫名其妙被送到很久以前去過的宇宙。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_portal", tickLimit = 2400)
    public void entering_from_the_overworld_forgets_the_old_universe(TestContext context) {
        var trip = new Trip(context, 6000);
        try (var connection = new ConnectedGameTestPlayer(trip.overworld)) {
            var player = connection.player();
            enter(player, trip.universe, trip.portal);
            through(context, trip.universe, player, trip.portal, trip.nether, "宇宙 → 地獄");
            enter(player, trip.overworld, trip.portal);
            through(context, trip.overworld, player, trip.portal, trip.nether, "主世界 → 地獄");
            through(context, trip.nether, player, trip.netherPortal, trip.overworld, "回到最後進去的主世界");
        }
        context.complete();
    }

    /** 掉落物，以及載著豬的礦車與船，也回到同一個宇宙，內容不變；在地獄才出現的東西照原版到原本的主世界。防的風險：運貨時東西跑到別的世界或不見。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_portal", tickLimit = 2400)
    public void items_and_ridden_vehicles_return_to_the_same_universe(TestContext context) {
        var trip = new Trip(context, 7000);
        var item = new ItemEntity(trip.universe, trip.portal.getX() + 0.5, trip.portal.getY(), trip.portal.getZ() + 0.5, new ItemStack(Items.DIAMOND, 7));
        trip.universe.spawnEntity(item);
        var there = through(context, trip.universe, item, trip.portal, trip.nether, "掉落物：宇宙 → 地獄");
        var back = through(context, trip.nether, there, trip.netherPortal, trip.universe, "掉落物：地獄 → 宇宙");
        context.assertTrue(back instanceof ItemEntity stack && stack.getStack().isOf(Items.DIAMOND) && stack.getStack().getCount() == 7, "掉落物內容不變");
        back.discard();

        for (var type : List.of(EntityType.MINECART, EntityType.BOAT)) {
            var name = type.getUntranslatedName();
            var ride = type.create(trip.universe);
            ride.refreshPositionAndAngles(trip.portal, 0, 0);
            var pig = EntityType.PIG.create(trip.universe);
            pig.refreshPositionAndAngles(trip.portal, 0, 0);
            trip.universe.spawnEntity(ride);
            trip.universe.spawnEntity(pig);
            context.assertTrue(pig.startRiding(ride, true), "前提：豬坐上 " + name);
            var rideThere = through(context, trip.universe, ride, trip.portal, trip.nether, name + "：宇宙 → 地獄");
            var pigThere = rideThere.getFirstPassenger();
            context.assertTrue(pigThere != null && pigThere.getUuid().equals(pig.getUuid()), "豬還在 " + name + " 上");
            pigThere.stopRiding();
            through(context, trip.nether, pigThere, trip.netherPortal, trip.universe, "豬自己走：回到同一個宇宙").discard();
            through(context, trip.nether, rideThere, trip.netherPortal, trip.universe, "空的 " + name + "：回到同一個宇宙").discard();
        }

        var native_ = new ItemEntity(trip.nether, trip.netherPortal.getX() + 0.5, trip.netherPortal.getY(), trip.netherPortal.getZ() + 0.5, new ItemStack(Items.QUARTZ, 3));
        trip.nether.spawnEntity(native_);
        through(context, trip.nether, native_, trip.netherPortal, trip.overworld, "地獄裡才出現的東西：原本的主世界").discard();
        context.complete();
    }

    /**
     * 不同宇宙送來的同一種掉落物，在共用的地獄裡不合併成一堆；同一個宇宙的照原版合併。防的風險：兩個宇宙各運一堆鑽石，合併之後整堆被送到其中一個宇宙。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_portal", tickLimit = 2400)
    public void items_from_different_universes_do_not_merge(TestContext context) {
        var trip = new Trip(context, 12000);
        var other = UniverseKeys.world(UniverseId.of(UUID.randomUUID()), DimensionRole.OVERWORLD).getValue().toString();
        var hooks = new M2CorridorGameTests.TestHooks();
        var chunk = new ChunkPos(trip.netherPortal);
        trip.nether.setChunkForced(chunk.x, chunk.z, true);
        hooks.add(() -> trip.nether.setChunkForced(chunk.x, chunk.z, false));
        // 區塊剛載入時，原版還搜不到裡面的實體，也就不會合併；等搜得到再開始。
        var probe = new ItemEntity(trip.nether, chunk.getStartX() + 8, 120, chunk.getStartZ() + 8, new ItemStack(Items.STICK));
        probe.setNoGravity(true);
        trip.nether.spawnEntity(probe);
        M5GameTestSupport.whenTicks(context, 1, 400, () -> trip.nether.getEntitiesByClass(ItemEntity.class, probe.getBoundingBox().expand(1), item -> item == probe).size() == 1, ready -> {
            probe.discard();
            var first = arrive(context, trip, 7);
            var foreign = beside(first, 5, other);
            var local = beside(first, 3, null);
            // 抵達的那一刻，原版就會和旁邊的同種掉落物合併。
            var second = arrive(context, trip, 9);
            context.assertTrue(!foreign.isRemoved() && foreign.getStack().getCount() == 5, "別的宇宙送來的不合併：" + foreign);
            context.assertTrue(!local.isRemoved() && local.getStack().getCount() == 3, "地獄裡才出現的不合併：" + local);
            context.assertTrue(first.isRemoved() && second.getStack().getCount() == 16, "同一個宇宙送來的照樣合併：" + first + " " + second);
            for (var item : List.of(foreign, local, second)) item.discard();
            hooks.release();
            context.complete();
        }, () -> "地獄的區塊沒有載入到搜得到實體", hooks);
    }

    /** {@code count} 顆鑽石從宇宙的門抵達地獄。 */
    private static ItemEntity arrive(TestContext context, Trip trip, int count) {
        var item = new ItemEntity(trip.universe, trip.portal.getX() + 0.5, trip.portal.getY(), trip.portal.getZ() + 0.5, new ItemStack(Items.DIAMOND, count));
        trip.universe.spawnEntity(item);
        return (ItemEntity) through(context, trip.universe, item, trip.portal, trip.nether, "鑽石 " + count + "：宇宙 → 地獄");
    }

    /** 同一個位置、來處是 {@code from} 的鑽石（{@code null}：地獄裡才出現）。 */
    private static ItemEntity beside(ItemEntity at, int count, String from) {
        var item = new ItemEntity(at.getWorld(), at.getX(), at.getY(), at.getZ(), new ItemStack(Items.DIAMOND, count));
        if (from != null) {
            var nbt = item.writeNbt(new NbtCompound());
            nbt.putString(NBT_KEY, from);
            item.readNbt(nbt);
        }
        at.getWorld().spawnEntity(item);
        return item;
    }

    /** 騎著地獄裡的坐騎回來：以騎的人為準。防的風險：騎熾足獸回家，人卻到了別的世界。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_portal", tickLimit = 2400)
    public void a_mount_follows_its_rider(TestContext context) {
        var trip = new Trip(context, 8000);
        try (var connection = new ConnectedGameTestPlayer(trip.overworld)) {
            var player = connection.player();
            enter(player, trip.universe, trip.portal);
            through(context, trip.universe, player, trip.portal, trip.nether, "宇宙 → 地獄");
            var strider = EntityType.STRIDER.create(trip.nether);
            strider.refreshPositionAndAngles(trip.netherPortal, 0, 0);
            trip.nether.spawnEntity(strider);
            context.assertTrue(player.startRiding(strider, true), "前提：騎上熾足獸");
            var moved = through(context, trip.nether, strider, trip.netherPortal, trip.universe, "熾足獸載著玩家：回到玩家來的宇宙");
            context.assertTrue(player.getServerWorld() == trip.universe, "玩家也在宇宙");
            context.assertTrue(!player.writeNbt(new NbtCompound()).contains(NBT_KEY), "玩家的紀錄清掉");
            moved.discard();
        }
        context.complete();
    }

    /**
     * 不走地獄門也一樣，看的是進地獄那一刻所在的世界：被終界珍珠或指令帶進地獄，照樣回得了原來的宇宙；用指令離開過地獄，舊紀錄就不算。
     * 在地獄丟進門的終界珍珠跟著丟的人走；箭不會把人帶過去，照「地獄裡才出現的東西」到原本的主世界。防的風險：珍珠穿過地獄門之後，人回到別的世界。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_portal", tickLimit = 2400)
    public void pearls_and_commands_follow_the_same_rule(TestContext context) {
        var trip = new Trip(context, 11000);
        try (var connection = new ConnectedGameTestPlayer(trip.overworld)) {
            var player = connection.player();
            enter(player, trip.universe, trip.portal);
            enter(player, trip.nether, trip.netherPortal);
            var pearl = new EnderPearlEntity(trip.nether, player);
            pearl.refreshPositionAndAngles(trip.netherPortal, 0, 0);
            trip.nether.spawnEntity(pearl);
            through(context, trip.nether, pearl, trip.netherPortal, trip.universe, "在地獄丟的珍珠：到丟的人來的宇宙").discard();
            var arrow = new ArrowEntity(trip.nether, player, new ItemStack(Items.ARROW), null);
            arrow.refreshPositionAndAngles(trip.netherPortal, 0, 0);
            trip.nether.spawnEntity(arrow);
            through(context, trip.nether, arrow, trip.netherPortal, trip.overworld, "在地獄射的箭：原本的主世界").discard();
            through(context, trip.nether, player, trip.netherPortal, trip.universe, "不是走門進地獄的玩家：回到宇宙");
            enter(player, trip.nether, trip.netherPortal);
            enter(player, trip.overworld, trip.portal);
            enter(player, trip.nether, trip.netherPortal);
            through(context, trip.nether, player, trip.netherPortal, trip.overworld, "用指令離開過地獄：舊紀錄不算");
        }
        context.complete();
    }

    /** 那個宇宙已經不在：回原本的主世界，不卡在地獄。紀錄看不懂也一樣。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_portal", tickLimit = 2400)
    public void a_missing_universe_falls_back_to_the_overworld(TestContext context) {
        var trip = new Trip(context, 9000);
        for (var from : new String[]{UniverseKeys.world(UniverseId.of(UUID.randomUUID()), DimensionRole.OVERWORLD).getValue().toString(), "minecraft:the_end", "不是 識別字"}) {
            var pig = EntityType.PIG.create(trip.nether);
            var nbt = pig.writeNbt(new NbtCompound());
            nbt.putString(NBT_KEY, from);
            pig.readNbt(nbt);
            pig.refreshPositionAndAngles(trip.netherPortal, 0, 0);
            trip.nether.spawnEntity(pig);
            through(context, trip.nether, pig, trip.netherPortal, trip.overworld, "紀錄是「" + from + "」").discard();
        }
        context.complete();
    }

    /** 在地獄死亡：照 M6 的規則回原本的主世界，來處不帶到重生之後。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_portal", tickLimit = 2400)
    public void dying_in_the_nether_forgets_the_universe(TestContext context) {
        var trip = new Trip(context, 10000);
        var connection = new ConnectedGameTestPlayer(trip.overworld);
        try {
            var player = connection.player();
            enter(player, trip.universe, trip.portal);
            through(context, trip.universe, player, trip.portal, trip.nether, "宇宙 → 地獄");
            var reborn = trip.overworld.getServer().getPlayerManager().respawnPlayer(player, false, Entity.RemovalReason.KILLED);
            context.assertTrue(reborn.getServerWorld() == trip.overworld, "在地獄死亡，沒有床：原本的主世界");
            context.assertTrue(!reborn.writeNbt(new NbtCompound()).contains(NBT_KEY), "紀錄不帶到重生之後");
            reborn.getServer().getPlayerManager().remove(reborn);
        } finally { connection.close(); }
        context.complete();
    }

    /** 一座宇宙的門、同座標主世界的門，與對應的地獄門。 */
    private static final class Trip {
        final ServerWorld overworld, universe, nether;
        final BlockPos portal, netherPortal;
        Trip(TestContext context, int x) {
            var server = context.getWorld().getServer();
            overworld = server.getOverworld(); universe = M6UniversePortalGameTests.universe(server); nether = server.getWorld(World.NETHER);
            portal = new BlockPos(x, 150, 8);
            netherPortal = new BlockPos(x / 8, 100, 1);
            lit(universe, portal); lit(overworld, portal); lit(nether, netherPortal);
        }
    }

    /** 用原版地獄門的目標把 {@code entity} 送過去，核對到的世界；回傳到了那邊的實體。 */
    private static Entity through(TestContext context, ServerWorld from, Entity entity, BlockPos portal, ServerWorld expected, String step) {
        var target = ((NetherPortalBlock) Blocks.NETHER_PORTAL).createTeleportTarget(from, entity, portal);
        context.assertTrue(target != null, step + "：有目標");
        context.assertTrue(target.world() == expected, step + "：應到 " + expected.getRegistryKey().getValue() + "，實際 " + target.world().getRegistryKey().getValue());
        var moved = entity.teleportTo(target);
        context.assertTrue(moved != null && moved.getWorld() == expected, step + "：真的到了");
        return moved;
    }

    private static void enter(net.minecraft.server.network.ServerPlayerEntity player, ServerWorld world, BlockPos pos) {
        player.teleportTo(new TeleportTarget(world, Vec3d.ofBottomCenter(pos), Vec3d.ZERO, 0, 0, TeleportTarget.NO_OP));
    }

    /** 內部 2×3 的黑曜石框，{@code pos} 是內部左下角。 */
    private static void frame(ServerWorld world, BlockPos pos) {
        for (int dx = -1; dx <= 2; dx++) for (int dy = -1; dy <= 3; dy++) {
            boolean inside = dx >= 0 && dx <= 1 && dy >= 0 && dy <= 2;
            world.setBlockState(pos.add(dx, dy, 0), inside ? Blocks.AIR.getDefaultState() : Blocks.OBSIDIAN.getDefaultState(), Block.NOTIFY_LISTENERS);
        }
    }

    private static void lit(ServerWorld world, BlockPos pos) {
        frame(world, pos);
        for (int dx = 0; dx <= 1; dx++) for (int dy = 0; dy <= 2; dy++)
            world.setBlockState(pos.add(dx, dy, 0), Blocks.NETHER_PORTAL.getDefaultState().with(NetherPortalBlock.AXIS, Direction.Axis.X), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
    }
}
