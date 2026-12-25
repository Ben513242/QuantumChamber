package dev.quantumchamber.gametest;

import dev.quantumchamber.candidate.CandidateLedgerEntry;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.UniverseLimit;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DesiredAvailability;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.ActionResult;
import net.minecraft.world.World;

/**
 * 1.4.0 W2：宇宙的全服上限（遊戲規則 {@code quantumchamberMaxUniverses}）在真的伺服器上的行為。從投影艙出發的走廊在 {@link M7UniverseLimitGameTests}。
 * <p>規則是全服共用的，所以各案各自成批，結束時還原。
 */
public final class M6UniverseLimitGameTests implements FabricGameTest {
    /** 把上限設成 {@code limit}；{@code hooks} 釋放時還原。 */
    static void limit(MinecraftServer server, M2CorridorGameTests.TestHooks hooks, int limit) {
        var rule = server.getGameRules().get(UniverseLimit.RULE);
        int original = rule.get();
        hooks.add(() -> rule.set(original, server));
        rule.set(limit, server);
    }

    /** 開服會載入的宇宙數，也就是佔上限的數目。 */
    static int loadedAtStartup(MinecraftServer server) {
        return (int) UniverseRegistryState.get(server).records().values().stream().filter(record -> record.desiredAvailability() == DesiredAvailability.EAGER_ENABLED).count();
    }

    /** 把上限設成剛好已達上限（沒有任何宇宙時先造一個）；M6 的主世界是超平坦，這樣才出發得了（1.8.0 S2）。{@code hooks} 釋放時還原。 */
    static void reach(MinecraftServer server, M2CorridorGameTests.TestHooks hooks) {
        if (loadedAtStartup(server) == 0) M6ProfileProbePhases.fixtureSource(server, UniverseId.of(UUID.randomUUID()), "normal");
        limit(server, hooks, loadedAtStartup(server));
    }

    /**
     * 進了走廊才發現開不出新的宇宙（1.8.0 S2 的後盾）：上電時已達上限，所以從超平坦也放行；出發受理之後管理員取消上限，走廊接著抽到的新宇宙就認不出來源。
     */
    static void powerThenLift(M2CorridorGameTests.NativeEntry fixture, M2CorridorGameTests.TestHooks hooks) {
        reach(fixture.server, hooks);
        fixture.power();
        limit(fixture.server, hooks, 0);
    }

    /**
     * 全服只有一份：原版的三個世界與平行宇宙拿到同一份遊戲規則，在哪個世界下 {@code /gamerule} 都改到伺服器讀的那一份。負數被指令拒絕。
     * 防的風險：管理員站在平行宇宙裡設了上限，卻沒有生效。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_limit_rule", tickLimit = 1200)
    public void every_world_changes_the_one_universe_limit(TestContext context) {
        var server = context.getWorld().getServer();
        var hooks = new M2CorridorGameTests.TestHooks();
        try {
            limit(server, hooks, 0);
            var universe = M6ProfileProbePhases.fixtureSource(server, UniverseId.of(UUID.randomUUID()), "normal");
            for (var world : server.getWorlds()) {
                context.assertTrue(world.getGameRules() == server.getGameRules(), "每個世界都是同一份遊戲規則：" + world.getRegistryKey().getValue());
            }
            int value = 40;
            for (var world : List.of(server.getOverworld(), server.getWorld(World.NETHER), server.getWorld(World.END), universe)) {
                command(server, world, ++value);
                context.assertEquals(value, server.getGameRules().getInt(UniverseLimit.RULE), "在 " + world.getRegistryKey().getValue() + " 下指令改的是伺服器那一份");
            }
            command(server, universe, -1);
            context.assertEquals(value, server.getGameRules().getInt(UniverseLimit.RULE), "負數不接受，值不變");
        } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
        hooks.release();
        context.complete();
    }

    private static void command(MinecraftServer server, ServerWorld world, int value) {
        server.getCommandManager().executeWithPrefix(server.getCommandSource().withWorld(world).withSilent(), "gamerule quantumchamberMaxUniverses " + value);
    }

    /**
     * 達到上限之後，從原艙正式出發：走廊的 358 扇門照常全部發佈，沒有新宇宙，已存在的門都通往那個已去過的宇宙；選一扇走完全程，到的是它，宇宙總數不變。
     * M6 的測試世界是超平坦，新宇宙的門在這裡一定產生不了（{@code flat_unknown_new_fails_closed_and_returns}），所以只要還抽出一扇，這一趟就會整隊返還。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_limit_corridor", tickLimit = 100000)
    public void full_server_origin_corridor_leads_only_to_known_universes(TestContext context) {
        if (!NativeCheckpointCases.begin(context)) return;
        var server = context.getWorld().getServer();
        var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        try {
            var known = UniverseId.of(UUID.randomUUID());
            var universe = M6ProfileProbePhases.fixtureSource(server, known, "normal");
            M7HomeClosureGameTests.requireCandidateStores(server);
            M7ExploreCorridorGameTests.discovery(server, hooks, List.of(known));
            int universes = loadedAtStartup(server), total = UniverseRegistryState.get(server).records().size();
            limit(server, hooks, universes);
            var fixture = new M2CorridorGameTests.NativeEntry(context, 1);
            hooks.add(fixture::close);
            M5GameTestSupport.generatePreload(universe, fixture.frame, hooks);
            var player = fixture.players.getFirst().player();
            M5GameTestSupport.at(context, 2, hooks, fixture::power);
            M5GameTestSupport.whenTicks(context, 3, 20000, () -> {
                context.assertTrue(fixture.record() != null && !fixture.returning(), "走廊抽出了產生不了的新宇宙，整隊返還");
                return fixture.activeReady() && fixture.pages.selectableDoors(fixture.record().sessionUuid()).size() == 358;
            }, ready -> {
                var sid = fixture.record().sessionUuid();
                requireOnlyKnown(context, fixture.record().candidateLedger(), known);
                context.assertEquals(0, nowhereNotices(fixture.players.getFirst()), "還有已去過的宇宙可去，不提示沒有地方可去");
                var door = M5GameTestSupport.candidateDoor(fixture.pages, fixture.target, sid, QuantumCandidate.Existing.class);
                context.assertTrue(M5GameTestSupport.interact(fixture.target, door.cell(), player) == ActionResult.SUCCESS, "選門受理");
                M5GameTestSupport.whenTicks(context, ready + 1, 20000, () -> player.getServerWorld() == context.getWorld(), returned -> {
                    M5GameTestSupport.moveInside(player, fixture.frame);
                    M5GameTestSupport.whenTicks(context, returned + 1, 20000, () -> {
                        var record = journal.flushedRecords().get(sid);
                        return record != null && record.state() == SessionState.PASSAGE_READY && M5GameTestSupport.doorPassable(context.getWorld(), fixture.frame);
                    }, open -> {
                        M5UniverseSupport.crossMidline(context, open + 1, hooks, player, fixture.frame, 3.5);
                        M5GameTestSupport.whenTicks(context, open + 3, 200, () -> player.getServerWorld() == universe && fixture.record() == null, arrived -> {
                            context.assertEquals(universes, loadedAtStartup(server), "到達已去過的宇宙，開服載入的宇宙數不變");
                            context.assertEquals(total, UniverseRegistryState.get(server).records().size(), "宇宙目錄沒有多一筆");
                            hooks.release();
                            context.complete();
                        }, () -> "沒有到達已去過的宇宙：" + player.getServerWorld().getRegistryKey().getValue(), hooks);
                    }, () -> "通道沒有開：record=" + M5GameTestSupport.state(journal, sid), hooks);
                }, () -> "選門之後沒有返還原艙：record=" + M5GameTestSupport.state(journal, sid), hooks);
            }, () -> "達到上限之後走廊沒有發佈 358 扇側門：record=" + fixture.record().state(), hooks);
        } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
    }

    /**
     * 達到上限，而且沒有別的宇宙可去：每一扇門都留在這裡，走廊裡的每一位在聊天欄收到一則說明，之後不重複。
     * 防的風險：玩家一扇一扇門試，每次都回到原地，卻不知道原因。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_limit_nowhere", tickLimit = 100000)
    public void full_server_with_nowhere_to_go_tells_the_team_once(TestContext context) {
        if (!NativeCheckpointCases.begin(context)) return;
        var server = context.getWorld().getServer();
        var hooks = new M2CorridorGameTests.TestHooks();
        try {
            // 佔上限的宇宙存在，但沒有人去過，所以不在可去的名單裡。
            M6ProfileProbePhases.fixtureSource(server, UniverseId.of(UUID.randomUUID()), "normal");
            M7HomeClosureGameTests.requireCandidateStores(server);
            M7ExploreCorridorGameTests.discovery(server, hooks, List.of());
            limit(server, hooks, loadedAtStartup(server));
            var fixture = new M2CorridorGameTests.NativeEntry(context, 2);
            hooks.add(fixture::close);
            M5GameTestSupport.at(context, 2, hooks, fixture::power);
            M5GameTestSupport.whenTicks(context, 3, 20000, () -> fixture.activeReady() && fixture.pages.selectableDoors(fixture.record().sessionUuid()).size() == 358, ready -> {
                context.assertTrue(fixture.record().candidateLedger().stream().allMatch(entry -> entry.candidate() instanceof QuantumCandidate.Source), "前提：每一扇門都留在這裡");
                for (var connection : fixture.players) context.assertEquals(1, nowhereNotices(connection), "走廊裡的每一位都收到一則說明");
                M5GameTestSupport.at(context, ready + 100, hooks, () -> {
                    for (var connection : fixture.players) context.assertEquals(0, nowhereNotices(connection), "同一趟只說一次");
                    fixture.trustedTeardown((int) context.getTick() + 1, context::complete, hooks);
                });
            }, () -> "走廊沒有發佈 358 扇側門：record=" + fixture.record().state(), hooks);
        } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
    }

    /** 這位玩家上次讀取之後，在聊天欄收到幾則「沒有別的宇宙可去」。 */
    static int nowhereNotices(ConnectedGameTestPlayer connection) {
        return (int) connection.drainOutbound(GameMessageS2CPacket.class).stream()
                .filter(packet -> !packet.overlay() && packet.content().getContent() instanceof TranslatableTextContent text && text.getKey().equals("message.quantumchamber.universe_limit_nowhere")).count();
    }

    /** 沒有新宇宙；已存在的門都通往 {@code known}。兩種都有：全是「留在這裡」也不對。 */
    static void requireOnlyKnown(TestContext context, List<CandidateLedgerEntry> ledger, UniverseId known) {
        long fresh = ledger.stream().filter(entry -> entry.candidate() instanceof QuantumCandidate.New).count();
        long existing = ledger.stream().filter(entry -> entry.candidate() instanceof QuantumCandidate.Existing candidate && candidate.universeId().equals(known)).count();
        long here = ledger.stream().filter(entry -> entry.candidate() instanceof QuantumCandidate.Source).count();
        context.assertTrue(fresh == 0 && existing + here == ledger.size(), "達到上限之後沒有新宇宙的門：新的 " + fresh + "、已去過的 " + existing + "、留在這裡 " + here + "、共 " + ledger.size());
        context.assertTrue(existing > here * 5, "新宇宙的門改成通往已去過的宇宙，留在這裡維持約 5%：已去過的 " + existing + "、留在這裡 " + here);
    }
}
