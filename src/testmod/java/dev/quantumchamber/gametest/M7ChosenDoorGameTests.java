package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.ExplorationGameTestSupport.j;

import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.chosen.ChosenUniverses;
import dev.quantumchamber.corridor.ChosenDoorLayout;
import dev.quantumchamber.exploration.ExplorationJournal;
import dev.quantumchamber.exploration.ExplorationJournalAccess;
import dev.quantumchamber.exploration.UniverseCodeLookup;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.universe.UniverseId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;

/** 1.7.0 S1：從投影艙出發的指定門，和回家門並存。從原艙出發的在 {@link M6ChosenDoorGameTests}。 */
public final class M7ChosenDoorGameTests implements FabricGameTest {
    /**
     * 甲用指令指定去過的 C（自己取了名字）並親手關門，乙指定當站以外的 D。走廊左邊第一扇是金色、通往 C，右邊第一扇仍是回家門；甲看得到名字，乙只看到代號。
     * 由乙點金色的門，兩人都到 C，甲的指定用掉。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_chosen_door_windows", tickLimit = 2600)
    public void chosen_door_beside_the_home_door_leads_to_the_chosen_universe(TestContext c) {
        var label = "chosen_door_beside_the_home_door_leads_to_the_chosen_universe";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> {
            var target = UniverseId.of(UUID.randomUUID());
            var other = UniverseId.of(UUID.randomUUID());
            var world = known(e, target);
            M6ProfileProbePhases.fixtureSource(e.server, other, "normal");
            M7ExploreCorridorGameTests.discovery(e, List.of(e.entry.universeId(), other, target));
            var code = UniverseCodeLookup.codeOf(e.server, target).orElseThrow();
            var closer = e.player(0);
            var mate = e.player(1);
            e.hooks.add(() -> { ChosenUniverses.cancel(closer.getUuid()); ChosenUniverses.cancel(mate.getUuid()); });
            ((ExplorationJournalAccess) closer).quantumchamber$setExplorationJournal(ExplorationJournal.EMPTY
                    .recordArrival(target.value(), UUID.randomUUID(), ExplorationJournal.FROM_ROOT, 1, 1).journal().withName(target.value(), Optional.of("礦坑世界")));
            var named = ChosenDoorSupport.NOTICE + "named(" + code + ",礦坑世界)";
            c.assertEquals(List.of(j("not_found", UniverseCodeLookup.codeOf(e.server, other).orElseThrow())),
                    ExplorationGameTestSupport.journal(e.f.players.getFirst(), "target " + UniverseCodeLookup.codeOf(e.server, other).orElseThrow()), "沒去過的宇宙不能指定");
            c.assertEquals(List.of(j("targeted", named)), ExplorationGameTestSupport.journal(e.f.players.getFirst(), "target " + code), "用指令指定");
            ChosenUniverses.choose(mate.getUuid(), other);
            M7ExploreCorridorGameTests.published(e, label, sid -> {
                var key = ChosenDoorSupport.requireDoor(e.pages, e.corridor(), sid, e.ledger(sid), target, label);
                c.assertEquals(List.of(ChosenDoorSupport.NOTICE + "door(" + named + ")"), ChosenDoorSupport.notices(e.f.players.getFirst()), "指定的人看得到自己取的名字");
                c.assertEquals(List.of(ChosenDoorSupport.NOTICE + "door(" + code + ")"), ChosenDoorSupport.notices(e.f.players.getLast()), "隊友只看到代號");
                requireSeparateFromHome(e, sid, label);
                e.walkHome(sid, closer, key.logicalStationIndex() * 8 + 5.5);
                e.walkHome(sid, mate, key.logicalStationIndex() * 8 + 3.5);
                M7HomeEntryGameTests.hud(c, e.f.players.getLast(), label);
                var selected = M7ExploreCorridorGameTests.select(e, sid, 1, key, label);
                Runnable watch = () -> M7ExploreFixture.requireRootUntouched(e, label);
                M7ExploreFixture.awaitCommitted(e, selected, label, watch, destination -> {
                    c.assertTrue(destination.equals(target), "DESTINATION_WRONG（" + label + "）：" + destination);
                    M7ExploreFixture.awaitReady(e, sid, label, watch, ready -> M7ExploreFixture.stepAcross(e, List.of(0, 1), 0, 0, () -> {
                        c.assertTrue(M7ExploreFixture.arrived(e, 0, world) && M7ExploreFixture.arrived(e, 1, world), "NOT_ARRIVED（" + label + "）");
                        c.assertTrue(ChosenUniverses.of(closer.getUuid()).isEmpty() && ChosenUniverses.of(mate.getUuid()).filter(other::equals).isPresent(), "到了就用掉，別人的不變");
                        M7ExploreFixture.awaitGone(e, sid, world, label, e::finish);
                    }));
                });
            });
        });
    }

    /** 走到下一段、走遠，再走回來：左邊第一扇重新建造之後仍是金色、仍通往同一個宇宙；中途沒有第二扇。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_chosen_door_remap_windows", tickLimit = 6000)
    public void chosen_door_is_the_same_after_walking_away_and_back(TestContext c) {
        var label = "chosen_door_is_the_same_after_walking_away_and_back";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var target = UniverseId.of(UUID.randomUUID());
            known(e, target);
            M7ExploreCorridorGameTests.discovery(e, List.of(e.entry.universeId(), target));
            e.hooks.add(() -> ChosenUniverses.cancel(e.player(0).getUuid()));
            ChosenUniverses.choose(e.player(0).getUuid(), target);
            M7ExploreCorridorGameTests.published(e, label, sid -> {
                ChosenDoorSupport.requireDoor(e.pages, e.corridor(), sid, e.ledger(sid), target, label);
                var before = e.ledger(sid);
                // 一段走廊往前後各延伸 576 格，所以走兩大步就看不到第一扇，走兩大步回來。
                walk(e, sid, List.of(480.5, 960.5), label + "/走遠", () -> {
                    c.assertTrue(ChosenDoorSupport.marked(e.pages, e.corridor(), sid).isEmpty(), "CHOSEN_DOOR_STILL_THERE（" + label + "）：前提是第一扇所在的段已經清掉");
                    walk(e, sid, List.of(480.5, 11.5), label + "/回來", () -> M7ExploreCorridorGameTests.awaitPublished(e, sid, e.candidateKeys(sid), label + "/回來", () -> {
                        ChosenDoorSupport.requireDoor(e.pages, e.corridor(), sid, e.ledger(sid), target, label + "/回來");
                        c.assertTrue(e.ledger(sid).containsAll(before), "既有的門都不變");
                        requireSeparateFromHome(e, sid, label + "/回來");
                        e.lowCancel(sid, label, e::finish);
                    }));
                });
            });
        });
    }

    /** 依序走到這些邏輯 z，每一步都等換頁完成。 */
    private static void walk(HomeEntry e, UUID sid, List<Double> stops, String label, Runnable then) {
        if (stops.isEmpty()) then.run();
        else M7ExploreCorridorGameTests.remap(e, sid, stops.getFirst(), label + " " + stops.getFirst(), () -> walk(e, sid, stops.subList(1, stops.size()), label, then));
    }

    /** 這座艙去過 {@code id}：宇宙存在、有它的投影艙。 */
    private static ServerWorld known(HomeEntry e, UniverseId id) {
        var world = M6ProfileProbePhases.fixtureSource(e.server, id, "normal");
        e.hooks.add(M7HomeClosureGameTests.holdChunks(world, e.frame));
        ChosenDoorSupport.project(world, e.frame, e.chamber, id);
        return world;
    }

    /** 回家門恰一扇，和指定門沒有共用的格。 */
    private static void requireSeparateFromHome(HomeEntry e, UUID sid, String label) {
        for (var view : e.pages.currentMappings(sid).instances()) e.assertSingleHomeDoor(sid, view, label);
        e.c.assertTrue(ChosenDoorSupport.marked(e.pages, e.corridor(), sid).stream().noneMatch(pos -> e.corridor().getBlockState(pos).get(QuantumBulkheadBlock.HOME_MARKER)
                || e.pages.homeDoorAt(e.corridor(), pos).isPresent()), "CHOSEN_DOOR_IS_HOME（" + label + "）");
        e.c.assertTrue(e.ledger(sid).stream().anyMatch(entry -> entry.doorKey().equals(ChosenDoorLayout.key(sid))), "指定門在紀錄裡");
    }
}
