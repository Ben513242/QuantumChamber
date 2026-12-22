package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.mixin.PlayerManagerSaveInvoker;
import dev.quantumchamber.persistence.SessionRecoveryManager;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SuperpositionWorld;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3.3 S14：單人主機沒選門就返還，移除旅程紀錄之前先把主機寫進 {@code level.dat}。防的風險：主機在走廊按過 Esc（{@code level.dat} 記著「人在走廊」），返還之後、下一次
 * 存檔之前當機，重開時主機在走廊世界、旅程紀錄已經不在，掉進虛空或困在走廊。
 * <p>整合伺服器不能在 GameTest 開。這裡以 {@link SimulatedHost} 讓 test server 對一位玩家表現得和 {@code IntegratedServer}／{@code IntegratedPlayerManager} 相同
 * （{@code isDedicated}、{@code isHost}，以及 {@code savePlayerData} 時留下、{@code save} 時寫進 {@code level.dat} 的那一份），其餘都走 production。
 */
public final class HostReturnSaveGameTests implements FabricGameTest {
    static final M5TestHooks.Slot<SimulatedHost> HOST = new M5TestHooks.Slot<>("S14_SIMULATED_HOST");

    /** 第一次存檔受控失敗：紀錄保留、退避之後重試；紀錄移除的那一次寫出開始時，磁碟上的 {@code level.dat} 已是主機在原艙的狀態。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s14_host_return_saves_level", tickLimit = 100000)
    public void host_is_saved_into_level_dat_before_the_record_is_removed(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        new ReturnLandingGameTests.Trip(c, "s14_host_return_saves_level", 2).active(t -> {
            var server = t.f.server;
            var host = t.f.players.getFirst().player();
            var journal = SessionRecoveryState.get(server);
            var inCorridor = pauseInCorridor(c, t, host);
            c.assertTrue(inCorridor.equals(SuperpositionWorld.KEY.getValue().toString()), "前提：level.dat 記著主機在走廊：" + inCorridor);
            var atRemoval = new ArrayList<String>();
            java.util.function.Consumer<SessionRecoveryState> removal = state -> {
                if (!state.records().containsKey(t.sid) && state.flushedRecords().containsKey(t.sid)) atRemoval.add(levelHost(server).getString("Dimension"));
            };
            M5GameTestSupport.installFlushProbe(c, removal, t.hooks);
            var saves = M5GameTestSupport.installChunkCheckpointProbe(c, SuperpositionWorld.KEY, 1,
                    ignored -> "record=" + journal.flushedRecords().containsKey(t.sid) + " corridor=" + (host.getServerWorld() == t.f.target), t.hooks);
            t.finish(() -> {
                var saved = levelHost(server);
                var pos = saved.getList("Pos", NbtElement.DOUBLE_TYPE);
                c.assertTrue(saved.getString("Dimension").equals(t.world.getRegistryKey().getValue().toString())
                        && ChamberGeometry.interiorBox(t.f.frame).contains(new Vec3d(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2))),
                        "S14_LEVEL_DAT_STALE：紀錄移除之後，level.dat 裡的主機要在原艙內：" + saved.getString("Dimension") + " " + pos);
                c.assertTrue(atRemoval.equals(java.util.List.of(t.world.getRegistryKey().getValue().toString())), "S14_REMOVED_BEFORE_SAVE：移除紀錄之前就要存好：" + atRemoval);
                c.assertTrue(saves.calls().size() == 2 && saves.calls().getFirst().failed() && saves.calls().stream().allMatch(call -> call.observed().equals("record=true corridor=false"))
                        && saves.calls().get(1).tick() - saves.calls().getFirst().tick() >= 20, "S14_RETRY：存檔失敗時保留紀錄、退避之後重試一次：" + saves.calls());
            });
        });
    }

    /** 沒有主機參與（專用伺服器，或區網訪客自己的旅程）：收尾照舊，不多做一次全伺服器存檔。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s14_guest_return_unchanged", tickLimit = 100000)
    public void return_without_the_host_does_not_save_the_world(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        new ReturnLandingGameTests.Trip(c, "s14_guest_return_unchanged", 1).active(t -> {
            var saves = M5GameTestSupport.installChunkCheckpointProbe(c, SuperpositionWorld.KEY, 0, ignored -> "", t.hooks);
            t.finish(() -> c.assertTrue(saves.calls().isEmpty(), "S14_EXTRA_SAVE：沒有主機參與時不存檔：" + saves.calls()));
        });
    }

    /**
     * 1.3.3 S18：{@code /save-off} 期間返還。人照樣回到原艙、不被凍結，但收尾（這裡是主機的世界存檔與移除紀錄）等到 {@code /save-on} 才做。防的風險：線上備份途中世界檔被改寫，
     * 或反過來為了等備份而把人凍結在走廊。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s18_return_while_saving_is_off", tickLimit = 100000)
    public void return_while_saving_is_off_frees_the_player_and_finishes_after_save_on(TestContext c) {
        if (!NativeCheckpointCases.begin(c)) return;
        var trip = new ReturnLandingGameTests.Trip(c, "s18_return_while_saving_is_off", 1);
        var saves = new java.util.concurrent.atomic.AtomicReference<M5TestHooks.ChunkCheckpointProbe>();
        trip.run(t -> {
            pauseInCorridor(c, t, t.f.players.getFirst().player());
            saves.set(M5GameTestSupport.installChunkCheckpointProbe(c, SuperpositionWorld.KEY, 0, ignored -> "", t.hooks));
            t.hooks.add(() -> t.f.server.getWorlds().forEach(world -> world.savingDisabled = false));
            t.f.server.getWorlds().forEach(world -> world.savingDisabled = true);
        }, t -> c.runAtTick(c.getTick() + 60, t.step.apply(() -> {
            var server = t.f.server;
            var player = t.f.players.getFirst().player();
            c.assertTrue(ChamberGeometry.interiorBox(t.f.frame).contains(player.getPos()) && !SessionRecoveryManager.blocks(player.getUuid(), server),
                    "S18_FROZEN：人要在原艙內而且能動：" + player.getPos());
            c.assertTrue(saves.get().calls().isEmpty() && SessionRecoveryState.get(server).flushedRecords().containsKey(t.sid),
                    "S18_SAVED_WHILE_OFF：停止自動存檔期間不做世界存檔，紀錄保留：" + saves.get().calls());
            server.getWorlds().forEach(world -> world.savingDisabled = false);
            t.finish(() -> c.assertTrue(saves.get().calls().size() == 1, "S18_NOT_SAVED：恢復之後存檔一次再收尾：" + saves.get().calls()));
        })));
    }

    /** 裝上模擬的主機，並做一次「在走廊裡按 Esc」的存檔；回傳 {@code level.dat} 裡主機的世界。 */
    private static String pauseInCorridor(TestContext c, ReturnLandingGameTests.Trip t, ServerPlayerEntity host) {
        M5GameTestSupport.installHook(c, HOST, new SimulatedHost(host.getUuid()), t.hooks);
        ((PlayerManagerSaveInvoker) t.f.server.getPlayerManager()).quantumchamber$savePlayerData(host);
        t.f.server.save(false, true, true);
        return levelHost(t.f.server).getString("Dimension");
    }

    private static NbtCompound levelHost(MinecraftServer server) {
        try { return NbtIo.readCompressed(server.getSavePath(WorldSavePath.LEVEL_DAT), NbtSizeTracker.ofUnlimitedBytes()).getCompound("Data").getCompound("Player"); }
        catch (IOException failure) { throw new UncheckedIOException(failure); }
    }

    /** 模擬的單人主機：{@code data} 是 {@code IntegratedPlayerManager.userData}。 */
    public static final class SimulatedHost {
        private final UUID uuid;
        private @Nullable NbtCompound data;

        SimulatedHost(UUID uuid) { this.uuid = uuid; }

        public static boolean installed() { return HOST.get() != null; }
        public static boolean is(UUID player) { var host = HOST.get(); return host != null && host.uuid.equals(player); }
        public static void saved(ServerPlayerEntity player) { if (is(player.getUuid())) HOST.get().data = player.writeNbt(new NbtCompound()); }
        public static @Nullable NbtCompound userData() { var host = HOST.get(); return host == null ? null : host.data; }
    }
}
