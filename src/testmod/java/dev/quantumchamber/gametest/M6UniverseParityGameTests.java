package dev.quantumchamber.gametest;

import dev.quantumchamber.gametest.mixin.ServerChunkManagerSpawnTestAccessor;
import dev.quantumchamber.gametest.mixin.ServerWorldSpawnersTestAccessor;
import dev.quantumchamber.superposition.SuperpositionWorld;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.SharedConstants;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.enums.BedPart;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.ForcedChunkState;
import net.minecraft.world.GameRules;
import net.minecraft.world.TeleportTarget;

/**
 * 1.5.0 P1、P3：平行宇宙和原本的主世界一樣能睡過夜晚、有五種原版生成，並套用伺服器的生怪設定與強制載入。
 * <p>時間、天氣、遊戲規則與難度是全服共用的，所以各案各自成批，結束時還原。
 */
public final class M6UniverseParityGameTests implements FabricGameTest {
    private static final long NIGHT = 15000;

    /**
     * 宇宙裡的人都睡了：全服跳到早上並停雨，睡著的人醒來。只有一部分人睡時不跳（人數照原版，只算這個世界的人）。
     * 防的風險：玩家在宇宙的床上睡，畫面叫醒他，夜晚卻沒有過去。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_sleep", tickLimit = 2400)
    public void sleeping_in_a_universe_brings_morning_and_stops_the_rain(TestContext context) {
        var server = context.getWorld().getServer();
        var overworld = server.getOverworld();
        var hooks = new M2CorridorGameTests.TestHooks();
        try {
            var universe = M6ProfileProbePhases.fixtureSource(server, UniverseId.of(UUID.randomUUID()), "normal");
            var rules = server.getGameRules();
            for (var key : List.of(GameRules.DO_DAYLIGHT_CYCLE, GameRules.DO_WEATHER_CYCLE)) {
                boolean original = rules.getBoolean(key);
                hooks.add(() -> rules.get(key).set(original, server));
                rules.get(key).set(true, server);
            }
            long time = overworld.getTimeOfDay();
            hooks.add(() -> { overworld.setTimeOfDay(time); overworld.setWeather(6000, 0, false, false); });
            long night = overworld.getTimeOfDay() / 24000L * 24000L + NIGHT;
            overworld.setTimeOfDay(night);
            overworld.setWeather(0, 12000, true, false);
            var first = sleeper(universe, new BlockPos(1000, 150, 1000), hooks);
            var second = sleeper(universe, new BlockPos(1040, 150, 1000), hooks);
            M5GameTestSupport.whenTicks(context, 2, 200, () -> !universe.isDay() && universe.isRaining(), dark -> {
                context.assertTrue(first.player().trySleep(first.bed()).right().isPresent(), "第一個人在宇宙的床上睡著");
                M5GameTestSupport.whenTicks(context, dark + 1, 200, () -> { first.tick(); second.tick(); return first.player().canResetTimeBySleeping(); }, waiting ->
                        M5GameTestSupport.whenTicks(context, waiting + 1, 40, new Countdown(20, () -> { first.tick(); second.tick(); })::done, still -> {
                            context.assertTrue(overworld.getTimeOfDay() < night + 1000, "還有人沒睡，夜晚不會過去");
                            context.assertTrue(first.player().isSleeping(), "還有人沒睡，先睡的人繼續睡");
                            context.assertTrue(second.player().trySleep(second.bed()).right().isPresent(), "第二個人也睡著");
                            M5GameTestSupport.whenTicks(context, still + 1, 200, () -> { first.tick(); second.tick(); return !second.player().isSleeping(); }, awake -> {
                                long now = overworld.getTimeOfDay();
                                context.assertTrue(now >= night / 24000L * 24000L + 24000L && now % 24000L < 200, "全服跳到隔天早上，實際 " + now);
                                context.assertEquals(now, universe.getTimeOfDay(), "宇宙和主世界同一個時間");
                                context.assertTrue(!overworld.getLevelProperties().isRaining(), "睡過之後停雨");
                                context.assertTrue(!first.player().isSleeping(), "兩個人都醒來");
                                hooks.release();
                                context.complete();
                            }, () -> "大家都睡了，夜晚沒有過去：time=" + overworld.getTimeOfDay() + " 睡著=" + second.player().isSleeping(), hooks);
                        }, () -> "等待 20 ticks", hooks),
                        () -> "第一個人睡滿 100 ticks：睡著=" + first.player().isSleeping(), hooks);
            }, () -> "宇宙沒有變成下雨的夜晚：day=" + universe.isDay() + " rain=" + universe.isRaining(), hooks);
        } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
    }

    /** 兩個宇宙的人在同一刻睡滿：只過一夜。防的風險：各跳一次，日期與月相多走一天。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_sleep_together", tickLimit = 2400)
    public void two_universes_asleep_at_once_skip_one_night(TestContext context) {
        var server = context.getWorld().getServer();
        var overworld = server.getOverworld();
        var hooks = new M2CorridorGameTests.TestHooks();
        try {
            var sleepers = List.of(sleeper(M6ProfileProbePhases.fixtureSource(server, UniverseId.of(UUID.randomUUID()), "normal"), new BlockPos(1000, 150, 1000), hooks),
                    sleeper(M6ProfileProbePhases.fixtureSource(server, UniverseId.of(UUID.randomUUID()), "normal"), new BlockPos(1000, 150, 1000), hooks));
            long time = overworld.getTimeOfDay();
            hooks.add(() -> overworld.setTimeOfDay(time));
            long day = time / 24000L * 24000L;
            overworld.setTimeOfDay(day + NIGHT);
            M5GameTestSupport.whenTicks(context, 2, 200, () -> sleepers.stream().noneMatch(sleeper -> sleeper.player().getServerWorld().isDay()), dark -> {
                for (var sleeper : sleepers) context.assertTrue(sleeper.player().trySleep(sleeper.bed()).right().isPresent(), "兩個宇宙的人同時睡著");
                M5GameTestSupport.whenTicks(context, dark + 1, 200, () -> { sleepers.forEach(Sleeper::tick); return sleepers.stream().noneMatch(sleeper -> sleeper.player().isSleeping()); }, awake -> {
                    long now = overworld.getTimeOfDay();
                    context.assertTrue(now >= day + 24000 && now < day + 24000 + 200, "只到隔天早上：開始 " + (day + NIGHT) + "，現在 " + now);
                    hooks.release();
                    context.complete();
                }, () -> "夜晚沒有過去：time=" + overworld.getTimeOfDay(), hooks);
            }, () -> "沒有變成夜晚", hooks);
        } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
    }

    /** 五種特殊生成和原本的主世界相同；走廊與其他世界不受影響。防的風險：宇宙裡永遠沒有幻翼、巡邏隊、補貓、圍城與流浪商人。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_spawners", tickLimit = 1200)
    public void a_universe_has_the_same_special_spawners_as_the_overworld(TestContext context) {
        var server = context.getWorld().getServer();
        var universe = M6ProfileProbePhases.fixtureSource(server, UniverseId.of(UUID.randomUUID()), "normal");
        var expected = spawners(server.getOverworld());
        context.assertEquals(5, expected.size(), "原版主世界有五種特殊生成");
        context.assertEquals(expected, spawners(universe), "宇宙的特殊生成");
        context.assertTrue(spawners(server.getWorld(SuperpositionWorld.KEY)).isEmpty(), "走廊沒有特殊生成");
        context.complete();
    }

    /** 建立宇宙的時候就套用伺服器目前的生怪設定。防的風險：{@code spawn-monsters=false} 的伺服器，宇宙裡照樣生怪。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_spawn_options", tickLimit = 1200)
    public void a_new_universe_follows_the_server_monster_setting(TestContext context) {
        var server = context.getWorld().getServer();
        var original = server.getSaveProperties().getDifficulty();
        try {
            // GameTest 伺服器沒有 server.properties；和平難度走的是同一個開關（MinecraftServer.isMonsterSpawningEnabled）。
            server.setDifficulty(Difficulty.PEACEFUL, true);
            context.assertTrue(!server.isMonsterSpawningEnabled(), "前提：伺服器不生怪");
            var universe = M6ProfileProbePhases.fixtureSource(server, UniverseId.of(UUID.randomUUID()), "normal");
            context.assertTrue(!((ServerChunkManagerSpawnTestAccessor) universe.getChunkManager()).quantumchamberTest$spawnMonsters(), "新的宇宙也不生怪");
        } finally { server.setDifficulty(original, true); }
        context.complete();
    }

    /** 宇宙存檔裡的強制載入清單，在建立這個宇宙時就生效。防的風險：重開伺服器之後，宇宙裡 {@code /forceload} 的農場停擺，清單卻還在。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_forceload", tickLimit = 1200)
    public void forced_chunks_of_a_universe_load_when_it_is_created(TestContext context) {
        var server = context.getWorld().getServer();
        var id = UniverseId.of(UUID.randomUUID());
        var chunk = new ChunkPos(220, -180);
        try {
            var key = UniverseKeys.world(id, DimensionRole.OVERWORLD).getValue();
            var data = server.getSavePath(WorldSavePath.ROOT).resolve("dimensions").resolve(key.getNamespace()).resolve(key.getPath()).resolve("data");
            Files.createDirectories(data);
            var forced = new ForcedChunkState();
            forced.getChunks().add(chunk.toLong());
            var root = new NbtCompound();
            root.put("data", forced.writeNbt(new NbtCompound(), server.getRegistryManager()));
            root.putInt("DataVersion", SharedConstants.getGameVersion().getSaveVersion().getId());
            NbtIo.writeCompressed(root, data.resolve("chunks.dat"));
        } catch (IOException failure) { throw new UncheckedIOException(failure); }
        var universe = M6ProfileProbePhases.fixtureSource(server, id, "normal");
        context.assertTrue(universe.getForcedChunks().contains(chunk.toLong()), "前提：存檔裡有強制載入清單");
        M5GameTestSupport.whenTicks(context, 1, 1000, () -> universe.getChunkManager().isChunkLoaded(chunk.x, chunk.z), loaded -> {
            universe.setChunkForced(chunk.x, chunk.z, false);
            context.complete();
        }, () -> "沒有玩家時，強制載入的區塊沒有載入：" + chunk, null);
    }

    private static List<Class<?>> spawners(ServerWorld world) {
        return ((ServerWorldSpawnersTestAccessor) world).quantumchamberTest$spawners().stream().<Class<?>>map(Object::getClass).toList();
    }

    /** 睡在宇宙裡的玩家；沒有真的連線迴圈，所以由測試每個 tick 推進。 */
    private record Sleeper(ServerPlayerEntity player, BlockPos bed) { void tick() { player.playerTick(); } }

    private static Sleeper sleeper(ServerWorld world, BlockPos foot, M2CorridorGameTests.TestHooks hooks) {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -3; dz <= 2; dz++) {
            world.setBlockState(foot.add(dx, -1, dz), Blocks.STONE.getDefaultState(), Block.NOTIFY_LISTENERS);
            for (int dy = 0; dy < 3; dy++) world.setBlockState(foot.add(dx, dy, dz), Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
        }
        var bed = Blocks.RED_BED.getDefaultState().with(BedBlock.FACING, Direction.NORTH);
        world.setBlockState(foot, bed.with(BedBlock.PART, BedPart.FOOT), Block.NOTIFY_LISTENERS);
        world.setBlockState(foot.north(), bed.with(BedBlock.PART, BedPart.HEAD), Block.NOTIFY_LISTENERS);
        var connection = new ConnectedGameTestPlayer(world.getServer().getOverworld());
        hooks.add(connection::close);
        connection.player().teleportTo(new TeleportTarget(world, Vec3d.ofBottomCenter(foot.east()), Vec3d.ZERO, 0, 0, TeleportTarget.NO_OP));
        return new Sleeper(connection.player(), foot.north());
    }

    private static final class Countdown {
        private int left;
        private final Runnable each;
        Countdown(int ticks, Runnable each) { left = ticks; this.each = each; }
        boolean done() { each.run(); return --left <= 0; }
    }
}
