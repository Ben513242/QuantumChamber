package dev.quantumchamber.gametest;

import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.chamber.ChamberActivationService;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chosen.ChosenDoor;
import dev.quantumchamber.chosen.ChosenUniverses;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionPresence;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.corridor.ChosenDoorLayout;
import dev.quantumchamber.exploration.UniverseCodeLookup;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.status.ChamberStatusService;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DesiredAvailability;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.ActionResult;

/**
 * 1.7.0 S1：從原艙出發的指定門。從投影艙出發的在 {@link M7ChosenDoorGameTests}。
 * <p>M6 的測試世界是超平坦，產生不了新宇宙，所以把全服上限設成剛好，走廊只剩去過的宇宙（同 {@link M6UniverseLimitGameTests}）。
 */
public final class M6ChosenDoorGameTests implements FabricGameTest {
    private static final String STATUS = "message.quantumchamber.status.chosen.";

    /**
     * 兩個人各指定一個宇宙，以關門的人為準：左邊第一扇是金色、通往他指定的宇宙，點下去走完全程，到的就是那裡。到了之後他的指定用掉，隊友的還在。
     * 防的風險：指定門通往別的宇宙，或用錯人的指定。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_chosen_door", tickLimit = 100000)
    public void chosen_door_from_the_origin_leads_to_the_universe_of_the_door_closer(TestContext context) {
        if (!NativeCheckpointCases.begin(context)) return;
        var world = context.getWorld();
        var server = world.getServer();
        var hooks = new M2CorridorGameTests.TestHooks();
        try {
            var target = UniverseId.of(UUID.randomUUID());
            var other = UniverseId.of(UUID.randomUUID());
            var universe = M6ProfileProbePhases.fixtureSource(server, target, "normal");
            M6ProfileProbePhases.fixtureSource(server, other, "normal");
            M7HomeClosureGameTests.requireCandidateStores(server);
            M7ExploreCorridorGameTests.discovery(server, hooks, List.of(other, target));
            M6UniverseLimitGameTests.limit(server, hooks, M6UniverseLimitGameTests.loadedAtStartup(server));
            var fixture = new M2CorridorGameTests.NativeEntry(context, 2);
            hooks.add(fixture::close);
            M5GameTestSupport.generatePreload(universe, fixture.frame, hooks);
            var closer = fixture.players.getFirst().player();
            var mate = fixture.players.getLast().player();
            var chest = ChamberGeometry.localToWorld(fixture.frame, 4, 1, 4);
            hooks.add(() -> { ChosenUniverses.cancel(closer.getUuid()); ChosenUniverses.cancel(mate.getUuid()); });
            M5GameTestSupport.at(context, 2, hooks, () -> {
                context.assertTrue(new ChamberActivationService().attemptArm(world, fixture.controller()).accepted(), "前提：原艙正式登記");
                ChosenDoorSupport.project(universe, fixture.frame, fixture.controller().chamberUuid(), target);
                ChamberProtectionService.get().authorizedMutation(() -> universe.setBlockState(chest, Blocks.CHEST.getDefaultState()));
                ((ChestBlockEntity) universe.getBlockEntity(chest)).setStack(0, new ItemStack(Items.EMERALD, 5));
                context.assertTrue(!ProjectionPresence.standing(server, UUID.randomUUID(), fixture.frame, target), "還在的艙留下的投影艙，別座艙不能拿來指定");
                ChosenUniverses.choose(closer.getUuid(), target);
                ChosenUniverses.choose(mate.getUuid(), other);
                context.assertEquals(List.of(STATUS + "ready(" + code(server, target) + ")"), status(fixture, 0), "狀態報告：這座艙去得了");
                context.assertEquals(List.of(STATUS + "no_projection(" + code(server, other) + ")"), status(fixture, 1), "狀態報告：這座艙還沒到過隊友指定的那個");
                ChamberSessions.gateway().onPlayerClosedDoor(world, fixture.frame.controllerPos(), closer);
                fixture.power();
            });
            M5GameTestSupport.whenTicks(context, 3, 20000, () -> fixture.activeReady() && fixture.pages.selectableDoors(fixture.record().sessionUuid()).size() == 358, ready -> {
                var sid = fixture.record().sessionUuid();
                var key = ChosenDoorSupport.requireDoor(fixture.pages, fixture.target, sid, fixture.record().candidateLedger(), target, "原艙");
                for (var connection : fixture.players) context.assertEquals(List.of(ChosenDoorSupport.NOTICE + "door(" + code(server, target) + ")"), ChosenDoorSupport.notices(connection),
                        "走廊裡的每一位都知道金色的門通往哪裡，只說一次");
                var cell = ChosenDoorSupport.marked(fixture.pages, fixture.target, sid).iterator().next();
                context.assertTrue(M5GameTestSupport.interact(fixture.target, cell, closer) == ActionResult.SUCCESS && fixture.record().state() == SessionState.MEASURED, "點金色的門：" + key);
                var journal = SessionRecoveryState.get(server);
                M5GameTestSupport.whenTicks(context, ready + 1, 20000, () -> closer.getServerWorld() == world && mate.getServerWorld() == world, returned -> {
                    M5GameTestSupport.moveInside(closer, fixture.frame);
                    M5GameTestSupport.whenTicks(context, returned + 1, 20000, () -> {
                        var record = journal.flushedRecords().get(sid);
                        return record != null && record.state() == SessionState.PASSAGE_READY && M5GameTestSupport.doorPassable(world, fixture.frame);
                    }, open -> {
                        M5UniverseSupport.crossMidline(context, open + 1, hooks, closer, fixture.frame, 3.5);
                        M5GameTestSupport.whenTicks(context, open + 3, 200, () -> closer.getServerWorld() == universe, arrived -> {
                            context.assertTrue(universe.getBlockEntity(chest) instanceof ChestBlockEntity kept && kept.getStack(0).isOf(Items.EMERALD) && kept.getStack(0).getCount() == 5,
                                    "再去只修外殼與艙門，投影艙裡的箱子與東西都還在");
                            context.assertTrue(ChosenUniverses.of(closer.getUuid()).isEmpty(), "到了指定的宇宙，指定就用掉了");
                            // 1.8.0 S4：紀錄的代號後面是目錄記的種類（這個宇宙是普通地形）。
                            var kind = ExplorationGameTestSupport.j("with_kind", code(server, target), ExplorationGameTestSupport.j("kind.normal"));
                            var listed = ExplorationGameTestSupport.journal(fixture.players.getFirst(), "");
                            context.assertTrue(listed.stream().anyMatch(line -> line.contains(kind)), "探險紀錄要寫出宇宙種類：" + listed);
                            context.assertTrue(ChosenUniverses.of(mate.getUuid()).filter(other::equals).isPresent(), "隊友的指定不受影響");
                            // 隊友沒有跨越：通道到期之後正式收尾，再結束這一案。
                            M5GameTestSupport.whenTicks(context, arrived + 1, 3000, () -> fixture.record() == null, done -> { hooks.release(); context.complete(); },
                                    () -> "旅程沒有收尾：" + M5GameTestSupport.state(journal, sid), hooks);
                        }, () -> "沒有到指定的宇宙：" + closer.getServerWorld().getRegistryKey().getValue(), hooks);
                    }, () -> "通道沒有開：" + M5GameTestSupport.state(journal, sid), hooks);
                }, () -> "選門之後沒有返還原艙：" + M5GameTestSupport.state(journal, sid), hooks);
            }, () -> "走廊沒有發佈 358 扇側門：" + fixture.record(), hooks);
        } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
    }

    /**
     * 這座艙在那個宇宙沒有寫好的投影艙：旅程照常、358 扇門都發佈，但沒有金色的門，只對關門的人說明原因。同一位置有已拆除的舊艙留下的投影艙時（原地重蓋）則可以指定。
     * 防的風險：投影艙第一次出現會蓋掉那裡的方塊；能自選的話，就能故意蓋掉別人在某個宇宙的基地。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m6_universe_chosen_refused", tickLimit = 100000)
    public void chamber_that_never_reached_the_universe_gets_no_gold_door(TestContext context) {
        if (!NativeCheckpointCases.begin(context)) return;
        var world = context.getWorld();
        var server = world.getServer();
        var hooks = new M2CorridorGameTests.TestHooks();
        try {
            var target = UniverseId.of(UUID.randomUUID());
            var inherited = UniverseId.of(UUID.randomUUID());
            M6ProfileProbePhases.fixtureSource(server, target, "normal");
            var old = M6ProfileProbePhases.fixtureSource(server, inherited, "normal");
            M7HomeClosureGameTests.requireCandidateStores(server);
            M7ExploreCorridorGameTests.discovery(server, hooks, List.of(target));
            M6UniverseLimitGameTests.limit(server, hooks, M6UniverseLimitGameTests.loadedAtStartup(server));
            var fixture = new M2CorridorGameTests.NativeEntry(context, 2);
            hooks.add(fixture::close);
            M5GameTestSupport.generatePreload(old, fixture.frame, hooks);
            var closer = fixture.players.getFirst().player();
            hooks.add(() -> ChosenUniverses.cancel(closer.getUuid()));
            M5GameTestSupport.at(context, 2, hooks, () -> {
                context.assertTrue(new ChamberActivationService().attemptArm(world, fixture.controller()).accepted(), "前提：原艙正式登記");
                var chamber = fixture.controller().chamberUuid();
                ChosenDoorSupport.project(old, fixture.frame, UUID.randomUUID(), inherited);
                context.assertTrue(ProjectionPresence.standing(server, chamber, fixture.frame, inherited), "原地重蓋的艙可以指定舊艙去過的宇宙");
                var here = new SourceFamilyRef.Vanilla(world.getRegistryKey(), DimensionRole.OVERWORLD);
                context.assertEquals(Optional.empty(), ChosenUniverses.refusal(server, here, chamber, fixture.frame, inherited), "前提：重蓋的艙去得了");
                var catalog = UniverseRegistryState.get(server);
                catalog.changeAvailability(inherited, DesiredAvailability.DISABLED);
                var disabled = ChosenUniverses.refusal(server, here, chamber, fixture.frame, inherited);
                catalog.changeAvailability(inherited, DesiredAvailability.EAGER_ENABLED);
                context.assertEquals(Optional.of(ChosenDoor.Reason.UNAVAILABLE), disabled, "已停用的宇宙不能指定");
                context.assertTrue(!ProjectionPresence.standing(server, chamber, fixture.frame, target), "前提：這座艙在指定的宇宙沒有投影艙");
                // 上一趟停在第一次寫入之前：紀錄是 PENDING，方塊可能一格都還沒寫，再去會整個蓋掉。
                var pending = CollapseAuthorities.get(server).writeProjection(new ProjectionLedger.Entry(chamber, target, DimensionRole.OVERWORLD, fixture.frame.controllerPos(),
                        fixture.frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
                ProjectionProtectionIndex.get(server).confirmed(pending);
                context.assertTrue(pending.entry().isPresent() && !ProjectionPresence.standing(server, chamber, fixture.frame, target), "還沒寫完的投影艙不算");
                ChosenUniverses.choose(closer.getUuid(), target);
                ChamberSessions.gateway().onPlayerClosedDoor(world, fixture.frame.controllerPos(), closer);
                fixture.power();
            });
            M5GameTestSupport.whenTicks(context, 3, 20000, () -> fixture.activeReady() && fixture.pages.selectableDoors(fixture.record().sessionUuid()).size() == 358, ready -> {
                var sid = fixture.record().sessionUuid();
                context.assertTrue(ChosenDoorSupport.marked(fixture.pages, fixture.target, sid).isEmpty(), "沒有金色的門");
                context.assertTrue(fixture.pages.selectableDoors(sid).contains(ChosenDoorLayout.key(sid)), "左邊第一扇仍是一般門");
                context.assertEquals(List.of(ChosenDoorSupport.NOTICE + "refused.no_projection(" + code(server, target) + ")"), ChosenDoorSupport.notices(fixture.players.getFirst()), "對關門的人說明原因");
                context.assertEquals(List.of(), ChosenDoorSupport.notices(fixture.players.getLast()), "不告訴隊友");
                context.assertTrue(ChosenUniverses.of(closer.getUuid()).filter(target::equals).isPresent(), "沒有去成，指定保留");
                fixture.trustedTeardown((int) context.getTick() + 1, context::complete, hooks);
            }, () -> "走廊沒有發佈 358 扇側門：" + fixture.record(), hooks);
        } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
    }

    private static String code(net.minecraft.server.MinecraftServer server, UniverseId id) { return UniverseCodeLookup.codeOf(server, id).orElseThrow(); }

    /** 第 {@code index} 位看原艙的狀態報告，回傳其中「指定的宇宙」那一行。 */
    private static List<String> status(M2CorridorGameTests.NativeEntry fixture, int index) {
        var connection = fixture.players.get(index);
        connection.drainOutbound(Object.class);
        ChamberStatusService.report(connection.player(), fixture.context.getWorld(), fixture.frame.controllerPos());
        return ExplorationGameTestSupport.chat(connection).stream().filter(message -> message.startsWith(STATUS)).toList();
    }
}
