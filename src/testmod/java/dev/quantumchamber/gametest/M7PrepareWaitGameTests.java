package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Close;
import dev.quantumchamber.persistence.HomeSessionRecord.CloseReason;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DimensionRole;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.Vec3d;

/**
 * M9 T9（spec 2.5、V07）：準備的等待提示，一般門列（從投影艙 B 經一般門出發，{@code HomePassage} 的一般門列）與 HOME 列（回原艙 A）。時點、對象與擁有門的條件與舊列相同
 * （舊列在 M5 run 的 {@code M5UniversePassageGameTests}）；共用步驟在 {@link M9PrepareWaitSupport}。案例都只在 Windows（{@code _windows}），段 {@code PrepareWait}。
 */
public final class M7PrepareWaitGameTests implements FabricGameTest {

    // ---- 一般門列 ----

    /**
     * 一般門列 LOADING：目的宇宙物化之後以 {@code holdEntityStorage} 擋住投影第一次出現之前的 entity storage（{@code M7ExploreDoorGameTests.prepare} 的做法；預載由 fixture 同步生成）。
     * 進 PREPARE 之後乙走到 B 艙外。甲（艙內）在段開始後第 200、400 tick 各恰收到一則 {@code prepare_wait.loading}；乙（艙外）一則都沒有。之後甲親手關門，這一趟以
     * PARTICIPANT_CLOSED 結束（「關門可以取消這趟」）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_wait_loading_windows", tickLimit = 3000)
    public void m7_home_m9_general_wait_loading_windows(TestContext c) {
        var label = "m7_home_m9_general_wait_loading_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var hold = new M5TestHooks.EntityStorageHold[1];
            M7ExploreDoorGameTests.travel(e, 200, label,
                    world -> hold[0] = M5GameTestSupport.holdEntityStorage(e.c, world, M7HomeEntryTicketGameTests.homeChunks(e.frame), e.hooks), station ->
                    general(e, station.row().sessionUuid(), label, (since, log) -> {
                        M9PrepareWaitSupport.pollUntil(c, e::nextTick, log, since + 402, () -> {
                            M9PrepareWaitSupport.requirePrompts(log, List.of(e.f.players.get(0)), List.of(e.f.players.get(1)), since, M9PrepareWaitSupport.LOADING, 2,
                                    since + 403, label);
                            c.assertTrue(hold[0].hits() > 0, "M9_T9_FIXTURE（" + label + "）：entity storage 的保留擋在第一次寫入之前");
                            cancelByDoor(e, station.destination(), label);
                        });
                    }));
        });
    }

    // ---- HOME 列 ----

    /**
     * HOME 列 ROOT（spec 2.5、[Q24]、[P-11]）：A 準備票一直不 FULL（{@code blockRootFull} 擋住 100 張票：每張租期 200 tick 到時釋放、進 HOME_CHECK_WAIT、依 retry 重取）。
     * 參與者在 B 艙內，從段開始起每 200 tick 恰收到一則 {@code home_wait.root}，到第 6000 tick 共 30 則；超過 6000 ticks 仍不取消：列仍是 COLLAPSING、沒有 StopReason、
     * 沒有 CloseIntent，B 門仍是 sealed 量子膜。之後參與者親手關門：PARTICIPANT_CLOSED（{@code HomeClosure.participantClose}）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_home_wait_root_hold_never_cancels_windows", tickLimit = 7600)
    public void m7_home_m9_home_wait_root_hold_never_cancels_windows(TestContext c) {
        var d = new M7HomePassageSupport.Dormant(c, 110);
        d.guard(() -> {
            var label = "m7_home_m9_home_wait_root_hold_never_cancels_windows";
            M7HomePassageSupport.blockRootFull(d.sid, 100, d.hooks);
            var log = new M9PrepareWaitSupport.Log(List.of(d.p.f.players.getFirst()));
            d.enterFromOutside(() -> home(d, label, since -> M9PrepareWaitSupport.pollUntil(c, d::nextTick, log, since + 6002, () -> {
                M9PrepareWaitSupport.requirePrompts(log, List.of(d.p.f.players.getFirst()), List.of(), since, M9PrepareWaitSupport.ROOT, 30, since + 6003, label);
                var row = d.row();
                c.assertTrue(row != null && row.state() == SessionState.COLLAPSING && row.home().stopReason().isEmpty() && row.home().closeIntent() instanceof HomeSessionRecord.None
                        && M7HomePassageSupport.doorIs(d.p.b, d.p.frame, ChamberDoorService.DoorState.sealed(d.p.frame.outwardFacing())),
                        "HOME_WAIT_CANCELLED（" + label + "）：HOME 列超過 6000 ticks 仍不取消、列仍在、門仍是 sealed 量子膜：row=" + row + " door=" + M7HomePassageSupport.door(d.p.b, d.p.frame));
                participantCloses(d, label);
            })));
        });
    }

    /**
     * HOME 列 CONFIRMING（spec 2.5 的 HOME 表）：PREPARE 的閘門 tick 之前，另一座艙在同一個 B 宇宙的投影寫入讀回受控失敗三次（{@code CheckedNbtFileReadFaultMixin}；fixture 同
     * {@code M7HomePassageGameTests.prepare_waits_while_projection_ledger_unconfirmed}）：B 的核對不是 VALID（技術等待），A 準備票照常。參與者在段開始後第 200、400 tick
     * 各恰收到一則 {@code prepare_wait.confirming}。之後 ledger 收斂、READY，收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_home_wait_confirming_windows", tickLimit = 3000)
    public void m7_home_m9_home_wait_confirming_windows(TestContext c) {
        var d = new M7HomePassageSupport.Dormant(c, 111);
        d.guard(() -> {
            var label = "m7_home_m9_home_wait_confirming_windows";
            var log = new M9PrepareWaitSupport.Log(List.of(d.p.f.players.getFirst()));
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/collapsing", 20,
                    () -> M7HomePassageSupport.collapsing(d.row(), d.journal, d.sid), d.step(() -> {
                var authorities = CollapseAuthorities.get(d.server);
                d.hooks.add(() -> M7HomePassageSupport.healLedger(d.server));
                var fault = M5GameTestSupport.installCheckedReadFault(c, ProjectionLedger.FILE_NAME, 0, 3, d.hooks);
                var other = new ProjectionLedger.Entry(UUID.randomUUID(), d.p.entry.universeId(), DimensionRole.OVERWORLD, d.p.frame.controllerPos().add(64, 0, 0),
                        d.p.frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING);
                var written = authorities.writeProjection(other);
                c.assertTrue(written.status() == CollapseAuthorities.WriteResult.Status.WRITE_FAILED && authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER),
                        "M9_T9_FIXTURE（" + label + "）：另一座艙的投影寫入讀回失敗、投影 ledger 未確認：" + written.status() + " hits=" + fault.hits());
                home(d, label, since -> M9PrepareWaitSupport.pollUntil(c, d::nextTick, log, since + 402, () -> {
                    c.assertTrue(authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER),
                            "M9_T9_FIXTURE（" + label + "）：到第 400 tick 投影 ledger 仍未確認（三次讀回失敗）：hits=" + fault.hits());
                    M9PrepareWaitSupport.requirePrompts(log, List.of(d.p.f.players.getFirst()), List.of(), since, M9PrepareWaitSupport.CONFIRMING, 2, since + 403, label);
                    M7HomeClosureGameTests.until(c, label + "/ready", 1600, () -> M7HomePassageSupport.ready(d.row(), d.journal, d.sid),
                            d.step(() -> d.closeOut(label, d::finish)),
                            d.step(() -> { throw new GameTestException("M9_T9_FIXTURE（" + label + "）：ledger 收斂之後沒有 READY：row=" + d.row()); }));
                }));
            }), d.step(() -> { throw new GameTestException("DORMANT_EDGE_NOT_COMMITTED（" + label + "）：走進 B 之後沒有提交 COLLAPSING：row=" + d.row()); })));
        });
    }

    // ---- 共用 ----

    /** 一般門列進 PREPARE（{@code HomePassage.Row.prepareSince}）之後，乙走到 B 艙外（門外兩格），再把段開始的 tick 與 {@link M9PrepareWaitSupport.Log} 交給 {@code then}。 */
    private static void general(HomeEntry e, UUID sid, String label, Waiting then) {
        M7HomeClosureGameTests.until(e.c, label + "/prepare", 200, () -> M9PrepareWaitSupport.homeSince(e.server, sid) >= 0, e.step(() -> {
            int since = M9PrepareWaitSupport.homeSince(e.server, sid);
            var outside = ChamberSpaceCoordinates.position(e.frame, 3.5, 1, -3.5);
            var second = e.player(1);
            e.c.assertTrue(second.teleport(e.b, outside.x, outside.y, outside.z, Set.of(), 0, 0), "M9_T9_FIXTURE（" + label + "）：乙走到 B 艙外");
            second.setVelocity(Vec3d.ZERO);
            then.accept(since, new M9PrepareWaitSupport.Log(List.of(e.f.players.get(0), e.f.players.get(1))));
        }), e.step(() -> { throw new GameTestException("PREPARE_NOT_REACHED（" + label + "）：一般門列沒有進到 PREPARE：row=" + e.homeRow()); }));
    }

    /** HOME 列進 PREPARE（{@code HomePassage.Row.prepareSince}）之後，把段開始的 tick 交給 {@code then}。 */
    private static void home(M7HomePassageSupport.Dormant d, String label, java.util.function.IntConsumer then) {
        M7HomeClosureGameTests.until(d.c, label + "/prepare", 200, () -> M9PrepareWaitSupport.homeSince(d.server, d.sid) >= 0,
                d.step(() -> then.accept(M9PrepareWaitSupport.homeSince(d.server, d.sid))),
                d.step(() -> { throw new GameTestException("PREPARE_NOT_REACHED（" + label + "）：HOME 列沒有進到 PREPARE：row=" + d.row()); }));
    }

    @FunctionalInterface private interface Waiting { void accept(int since, M9PrepareWaitSupport.Log log); }

    /** 甲親手關 B 的門：一般門列以 PARTICIPANT_CLOSED 結束這一趟，等收尾。 */
    private static void cancelByDoor(HomeEntry e, net.minecraft.server.world.ServerWorld destination, String label) {
        var sid = e.homeRow().sessionUuid();
        e.c.assertTrue(M7HomePassageSupport.useDoor(e.b, e.frame, e.player(0)), "PARTICIPANT_CLOSE_REFUSED（" + label + "）：參與者關門由終局 owner 處理");
        M7ExploreFixture.awaitGone(e, sid, destination, label, e::finish);
    }

    /** HOME 列參與者親手關 B 的門：凍結 PARTICIPANT_CLOSED（或已收尾移除），之後收尾。 */
    private static void participantCloses(M7HomePassageSupport.Dormant d, String label) {
        d.c.assertTrue(M7HomePassageSupport.useDoor(d.p.b, d.p.frame, d.player()), "PARTICIPANT_CLOSE_REFUSED（" + label + "）：參與者關門由終局 owner 處理");
        var current = d.journal.allSessions().get(d.sid);
        d.c.assertTrue(current == null || current instanceof HomeSessionRecord h && h.home().closeIntent() instanceof Close k && k.reason() == CloseReason.PARTICIPANT_CLOSED,
                "HOME_WAIT_CLOSE_NOT_PARTICIPANT（" + label + "）：HOME 列 PREPARE 期間參與者關門是 PARTICIPANT_CLOSED：row=" + current);
        d.closeOut(label, d::finish);
    }
}
