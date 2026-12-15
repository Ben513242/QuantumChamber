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

    /**
     * 一般門列 OCCUPIED：目的宇宙物化之後（生成地形之前）先造「上次出現過、還沒完成」：這座艙在目的宇宙的 PENDING 已確認、投影 Controller 已在（重做，不致死、有人就等），
     * 非參與者 Q（創造模式、不受重力）站在目的地的投影 volume 裡。甲在段開始後第 200、400 tick 各恰收到一則 {@code prepare_wait.occupied}；乙（艙外）沒有。之後甲親手關門取消。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_wait_occupied_windows", tickLimit = 3000)
    public void m7_home_m9_general_wait_occupied_windows(TestContext c) {
        var label = "m7_home_m9_general_wait_occupied_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var q = M7ExploreFixture.visitor(e).player();
            M7ExploreDoorGameTests.travel(e, 201, label, world -> redoSite(e, world, label), station -> {
                q.changeGameMode(net.minecraft.world.GameMode.CREATIVE); q.setNoGravity(true);
                var at = ChamberSpaceCoordinates.position(e.frame, 3.5, 1, 3.5);
                c.assertTrue(q.teleport(station.destination(), at.x, at.y, at.z, Set.of(), 0, 0), "M9_T9_FIXTURE（" + label + "）：Q 站在目的地的投影 volume 裡");
                q.setVelocity(Vec3d.ZERO);
                general(e, station.row().sessionUuid(), label, (since, log) -> M9PrepareWaitSupport.pollUntil(c, e::nextTick, log, since + 402, () -> {
                    M9PrepareWaitSupport.requireSlots(log, List.of(e.f.players.get(0)), List.of(e.f.players.get(1)), since, since, M9PrepareWaitSupport.OCCUPIED, 2, since + 403, label);
                    c.assertTrue(q.isAlive(), "M9_T9_FIXTURE（" + label + "）：重做不致死");
                    cancelByDoor(e, station.destination(), label);
                }));
            });
        });
    }

    /**
     * 一般門列 CONFIRMING：目的宇宙的第一次寫入由 entity storage 保留擋住；進 PREPARE 之後，另一座艙在目的宇宙的投影寫入讀回受控失敗兩次（投影 ledger 約 600 ticks 未確認；
     * 當站權威與目的端都停在確認資料）。注入當下或之後的連續兩個時點，甲各恰收到一則 {@code prepare_wait.confirming}（之前的時點只能是載入）；乙沒有。之後甲親手關門取消。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_wait_confirming_windows", tickLimit = 3000)
    public void m7_home_m9_general_wait_confirming_windows(TestContext c) {
        var label = "m7_home_m9_general_wait_confirming_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            M7ExploreDoorGameTests.travel(e, 202, label,
                    world -> M5GameTestSupport.holdEntityStorage(e.c, world, M7HomeEntryTicketGameTests.homeChunks(e.frame), e.hooks), station ->
                    general(e, station.row().sessionUuid(), label, (since, log) -> {
                        var authorities = CollapseAuthorities.get(e.server);
                        e.hooks.add(() -> M7HomePassageSupport.healLedger(e.server));
                        var fault = M5GameTestSupport.installCheckedReadFault(c, ProjectionLedger.FILE_NAME, 0, 2, e.hooks);
                        var other = new ProjectionLedger.Entry(UUID.randomUUID(), M7ExploreFixture.destination(station.row()), DimensionRole.OVERWORLD,
                                e.frame.controllerPos().add(64, 0, 0), e.frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING);
                        var written = authorities.writeProjection(other);
                        c.assertTrue(written.status() == CollapseAuthorities.WriteResult.Status.WRITE_FAILED && authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER),
                                "M9_T9_FIXTURE（" + label + "）：另一座艙的投影寫入讀回失敗、投影 ledger 未確認：" + written.status() + " hits=" + fault.hits());
                        int established = e.server.getTicks();
                        int first = since + 200 * Math.max(1, (established - since + 199) / 200);
                        M9PrepareWaitSupport.pollUntil(c, e::nextTick, log, first + 202, () -> {
                            c.assertTrue(authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER), "M9_T9_FIXTURE（" + label + "）：到第二個時點投影 ledger 仍未確認");
                            M9PrepareWaitSupport.requireSlots(log, List.of(e.f.players.get(0)), List.of(e.f.players.get(1)), since, established, M9PrepareWaitSupport.CONFIRMING, 2,
                                    first + 203, label);
                            cancelByDoor(e, station.destination(), label);
                        });
                    }));
        });
    }

    /**
     * M9 T12（spec 2.5 的 TAKEOVER、4.2「要等（TAKEOVER）」、V07；plan 3.1 第 4 點、規格席 P-I1）：這座艙（Y）從投影艙 B 經一般門抽到 U（EXISTING）。U 在這座艙的位置留有另一座已拆除的艙 X 的
     * COMPLETE 投影（X 不在 registry；ledger 與方塊以正式的寫入順序留下），另以 fixture 留一筆 X 的非永久列（DORMANT 收據）。進 PREPARE 之後乙走到 B 艙外：甲在段開始後第 200、400 tick
     * 各恰收到一則 {@code prepare_wait.takeover}，乙沒有；不封存（列仍 COLLAPSING）、不寫 ledger（X 仍 COMPLETE、Y 在 U 沒有紀錄）。移除那筆列之後接管照常（ledger 接管、開通道），
     * 之後甲經終局 owner 結束這一趟。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_wait_takeover_windows", tickLimit = 3000)
    public void m7_home_m9_general_wait_takeover_windows(TestContext c) {
        var label = "m7_home_m9_general_wait_takeover_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var id = dev.quantumchamber.universe.UniverseId.of(UUID.randomUUID());
            var world = M6ProfileProbePhases.fixtureSource(e.server, id, "normal");
            e.hooks.add(M7HomeClosureGameTests.holdChunks(world, e.frame));
            var old = UUID.randomUUID();
            oldProjection(e, world, id, old, label);
            M7ExploreCorridorGameTests.discovery(e, List.of(e.entry.universeId(), id));
            var oldRow = M4CandidateTestAccess.measuredReceipt(e.server, M4CandidateTestAccess.origin(old, e.frame.controllerPos()), java.util.Map.of(UUID.randomUUID(), true),
                    List.of(), true);
            e.journal.put(oldRow);
            M5GameTestSupport.fixtureFlush(e.journal, e.server, label + " X 的非永久列");
            e.beforeClose(() -> { if (e.journal.allFlushedSessions().containsKey(oldRow.sessionUuid())) M4CandidateTestAccess.removeMeasuredForTeardown(e.server, oldRow.sessionUuid()); });
            M7ExploreDoorGameTests.whenReady(e, label, 0, () -> {
                var row = M7ExploreFixture.collapsing(e, 204, e.server.getOverworld().getTime(), dev.quantumchamber.candidate.QuantumCandidate.Existing.class);
                var sid = row.sessionUuid();
                c.assertTrue(M7ExploreFixture.destination(row).equals(id), "M9_T12_PRECONDITION（" + label + "）：目的地是 U：" + M7ExploreFixture.destination(row));
                M7HomePassageSupport.enableHomePassage(sid, e.hooks);
                general(e, sid, label, (since, log) -> M9PrepareWaitSupport.pollUntil(c, e::nextTick, log, since + 402, () -> {
                    M9PrepareWaitSupport.requireSlots(log, List.of(e.f.players.get(0)), List.of(e.f.players.get(1)), since, since, M9PrepareWaitSupport.TAKEOVER, 2, since + 403,
                            label);
                    var authorities = CollapseAuthorities.get(e.server);
                    c.assertTrue(e.homeRow() != null && e.homeRow().state() == SessionState.COLLAPSING && status(authorities, old, id).equals("COMPLETE")
                            && status(authorities, e.chamber, id).equals("ABSENT"), "M9_TAKEOVER_WAIT_WROTE（" + label + "）：等待接管時不封存、不寫 ledger：row=" + e.homeRow()
                            + " X=" + status(authorities, old, id) + " Y=" + status(authorities, e.chamber, id));
                    M4CandidateTestAccess.removeMeasuredForTeardown(e.server, oldRow.sessionUuid());
                    M7ExploreFixture.awaitReady(e, sid, label, () -> { }, ready -> {
                        var x = authorities.projection(old, id).value().orElse(null);
                        c.assertTrue(x != null && x.status() == ProjectionLedger.Entry.Status.SUPERSEDED && x.supersededBy().equals(java.util.Optional.of(e.chamber))
                                && status(authorities, e.chamber, id).equals("COMPLETE"), "M9_TAKEOVER_NOT_AFTER_REMOVAL（" + label + "）：移除舊列之後接管照常：X=" + x
                                + " Y=" + status(authorities, e.chamber, id));
                        M7ExploreFixture.finishTrip(e, 0, world, label, e::finish);
                    });
                }));
            });
        });
    }

    /**
     * 一般門列 UNSTABLE：同 OCCUPIED 先造重做的現場（沒有 Q），目的宇宙預載範圍的 entity storage 由保留擋住 checkpoint；看到重做已寫入（Controller 的 block entity 換掉）、
     * 而且預載範圍的實體實際已從磁碟讀回（{@link M5GameTestSupport#entityStorageLoaded}，保留只擋 checkpoint 的判斷、不擋載入）之後才放開保留，每個 tick 以授權寫入把一格
     * 不變量 cell 改成 AIR（checkpoint 之前的再驗每次都要修復）。開始改動當下或之後的連續兩個時點，甲各恰收到一則 {@code prepare_wait.unstable}（之前的時點只能是載入）；
     * 乙沒有。之後甲親手關門取消。測試分層整理 S1：原本看到重做就放開保留，假設之後 200 tick 內讀完；CI 49046105241 放開之後的第一個時點仍是載入（遊戲正確），
     * 所以改成先等實際讀完再放開，放開的當下原因就成立。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_wait_unstable_windows", tickLimit = 3000)
    public void m7_home_m9_general_wait_unstable_windows(TestContext c) {
        var label = "m7_home_m9_general_wait_unstable_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var placed = new dev.quantumchamber.chamber.ChamberControllerBlockEntity[1];
            var hold = new M5TestHooks.EntityStorageHold[1];
            M7ExploreDoorGameTests.travel(e, 203, label, world -> {
                placed[0] = redoSite(e, world, label);
                hold[0] = M5GameTestSupport.holdEntityStorage(e.c, world, M5GameTestSupport.preloadArea(e.frame), e.hooks);
            }, station -> general(e, station.row().sessionUuid(), label, (since, log) -> {
                var world = station.destination();
                M7HomeClosureGameTests.until(c, label + "/rewritten", 600, M9PrepareWaitSupport.polling(log, e.server, () -> M5GameTestSupport.controller(world, e.frame) != placed[0]), e.step(() ->
                        M7HomeClosureGameTests.until(c, label + "/loaded", 600, M9PrepareWaitSupport.polling(log, e.server, () -> M5GameTestSupport.entityStorageLoaded(world, e.frame)), e.step(() -> {
                    int established = e.server.getTicks();
                    int first = since + 200 * Math.max(1, (established - since + 199) / 200);
                    hold[0].release();
                    var cell = dev.quantumchamber.chamber.ChamberGeometry.localToWorld(e.frame, 6, 3, 3);
                    damageEachTick(e, world, cell, log, first + 202, () -> {
                        M9PrepareWaitSupport.requireSlots(log, List.of(e.f.players.get(0)), List.of(e.f.players.get(1)), since, established, M9PrepareWaitSupport.UNSTABLE, 2,
                                first + 203, label);
                        cancelByDoor(e, world, label);
                    });
                }), e.step(() -> { throw new GameTestException("M9_T9_FIXTURE（" + label + "）：預載範圍的實體一直沒有從磁碟讀回"); }))),
                        e.step(() -> { throw new GameTestException("M9_T9_FIXTURE（" + label + "）：重做沒有寫入：row=" + e.homeRow()); }));
            }));
        });
    }

    /**
     * 一般門列 PAUSED（spec 2.5：提交 PASSAGE_READY 被拒之後的退避期間不擁有門、不送）：先以 entity storage 保留擋到段開始後第 200 tick（甲恰收到一則載入）再放開；第一次
     * COLLAPSING→PASSAGE_READY 的寫出受控失敗（testmod 的 journal flush 探針），一般門列在退避期（200 ticks）內暫停、當站的門交還一般開門。退避期內的時點不送（之後不補送）；
     * 退避期過後重試提交成功，下一個時點過後也沒有提示。之後甲親手關門結束這一趟。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_no_wait_prompt_while_paused_windows", tickLimit = 3000)
    public void m7_home_m9_general_no_wait_prompt_while_paused_windows(TestContext c) {
        var label = "m7_home_m9_general_no_wait_prompt_while_paused_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var hold = new M5TestHooks.EntityStorageHold[1];
            int[] attempts = {0};
            M7ExploreDoorGameTests.travel(e, 204, label,
                    world -> hold[0] = M5GameTestSupport.holdEntityStorage(e.c, world, M7HomeEntryTicketGameTests.homeChunks(e.frame), e.hooks), station -> {
                var sid = station.row().sessionUuid();
                failFirstReady(e, sid, attempts);
                general(e, sid, label, (since, log) -> M9PrepareWaitSupport.pollUntil(c, e::nextTick, log, since + 202, () -> {
                    M9PrepareWaitSupport.requirePrompts(log, List.of(e.f.players.get(0)), List.of(e.f.players.get(1)), since, M9PrepareWaitSupport.LOADING, 1, since + 203, label);
                    hold[0].release();
                    M7HomeClosureGameTests.until(c, label + "/refused", 190, M9PrepareWaitSupport.polling(log, e.server, () -> attempts[0] >= 1), e.step(() -> {
                        int failed = e.server.getTicks();
                        c.assertTrue(failed < since + 399, "M9_T9_FIXTURE（" + label + "）：提交失敗要在第 400 tick 的時點之前：failed=" + failed + " since=" + since);
                        M7HomeClosureGameTests.until(c, label + "/ready", 400, M9PrepareWaitSupport.polling(log, e.server, () -> M7HomePassageSupport.ready(e.homeRow(), e.journal, sid)), e.step(() -> {
                            int ready = e.server.getTicks();
                            int next = since + 200 * ((ready - since) / 200 + 1);
                            M9PrepareWaitSupport.pollUntil(c, e::nextTick, log, next + 2, () -> {
                                c.assertTrue(ready - failed >= 195 && attempts[0] == 2, "M9_T9_FIXTURE（" + label + "）：退避期過後才重試成功：failed=" + failed + " ready=" + ready);
                                M9PrepareWaitSupport.requireNone(log, List.of(e.f.players.get(0), e.f.players.get(1)), since + 203, next + 3, label + "：退避期內的時點不送、之後不補送");
                                cancelByDoor(e, station.destination(), label);
                            });
                        }), e.step(() -> { throw new GameTestException("M9_T9_FIXTURE（" + label + "）：退避之後沒有 READY：row=" + e.homeRow()); }));
                    }), e.step(() -> { throw new GameTestException("M9_T9_FIXTURE（" + label + "）：提交 PASSAGE_READY 的寫出沒有被注入失敗：row=" + e.homeRow()); }));
                }));
            });
        });
    }

    /**
     * HOME 列 PAUSED：A 準備票第一張不 FULL（{@code blockRootFull} 擋 1 張），之後重取 FULL、第一次 COLLAPSING→PASSAGE_READY 的寫出受控失敗（{@code Writes.failReady}）：READY_PAUSED
     * 期間（200 ticks）B 門交還一般開門、不送。提交失敗之前的時點都是 {@code home_wait.root}；退避期內沒有提示（不補送）。退避期過後票的租期已過，回到 HOME_CHECK_WAIT、
     * 重取之後 READY（這段期間照常送 ROOT，不另斷言）；READY 之後再過一個時點都沒有提示。之後收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_home_no_wait_prompt_while_paused_windows", tickLimit = 2400)
    public void m7_home_m9_home_no_wait_prompt_while_paused_windows(TestContext c) {
        var d = new M7HomePassageSupport.Dormant(c, 112);
        d.guard(() -> {
            var label = "m7_home_m9_home_no_wait_prompt_while_paused_windows";
            M7HomePassageSupport.blockRootFull(d.sid, 1, d.hooks);
            d.writes.failReady = 1;
            var log = new M9PrepareWaitSupport.Log(List.of(d.p.f.players.getFirst()));
            d.enterFromOutside(() -> home(d, label, since -> M7HomeClosureGameTests.until(c, label + "/refused", 900, () -> {
                log.poll(d.server.getTicks());
                return d.writes.readyAttempts >= 1;
            }, d.step(() -> {
                int failed = d.server.getTicks();
                int slots = Math.max(0, (failed - 2 - since) / 200);
                c.assertTrue(slots >= 1, "M9_T9_FIXTURE（" + label + "）：提交失敗之前至少經過一個時點：since=" + since + " failed=" + failed);
                M9PrepareWaitSupport.requireSlots(log, List.of(d.p.f.players.getFirst()), List.of(), since, since, M9PrepareWaitSupport.ROOT, slots, failed, label + "：提交失敗之前");
                M7HomeClosureGameTests.until(c, label + "/ready", 900, () -> {
                    log.poll(d.server.getTicks());
                    return M7HomePassageSupport.ready(d.row(), d.journal, d.sid);
                }, d.step(() -> {
                    int ready = d.server.getTicks();
                    int next = since + 200 * ((ready - since) / 200 + 1);
                    M9PrepareWaitSupport.pollUntil(c, d::nextTick, log, next + 2, () -> {
                        c.assertTrue(ready - failed >= 195 && d.writes.readyAttempts == 2, "M9_T9_FIXTURE（" + label + "）：退避期過後才重試成功：failed=" + failed + " ready=" + ready);
                        M9PrepareWaitSupport.requireNone(log, List.of(d.p.f.players.getFirst()), failed, failed + 200, label + "：READY_PAUSED 期間的時點不送");
                        M9PrepareWaitSupport.requireNone(log, List.of(d.p.f.players.getFirst()), ready + 2, next + 3, label + "：READY 之後");
                        d.closeOut(label, d::finish);
                    });
                }), d.step(() -> { throw new GameTestException("M9_T9_FIXTURE（" + label + "）：退避之後沒有 READY：row=" + d.row()); }));
            }), d.step(() -> { throw new GameTestException("M9_T9_FIXTURE（" + label + "）：READY 的提交沒有被注入失敗：row=" + d.row()); }))));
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
     * HOME 列 CONFIRMING（spec 2.5 的 HOME 表）：PREPARE 的閘門 tick 之前，另一座艙在同一個 B 宇宙的投影寫入讀回受控失敗兩次（{@code CheckedNbtFileReadFaultMixin}，以權威為單位退避 200→400，約 600 ticks 未確認；fixture 同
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
                var fault = M5GameTestSupport.installCheckedReadFault(c, ProjectionLedger.FILE_NAME, 0, 2, d.hooks);
                var other = new ProjectionLedger.Entry(UUID.randomUUID(), d.p.entry.universeId(), DimensionRole.OVERWORLD, d.p.frame.controllerPos().add(64, 0, 0),
                        d.p.frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING);
                var written = authorities.writeProjection(other);
                c.assertTrue(written.status() == CollapseAuthorities.WriteResult.Status.WRITE_FAILED && authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER),
                        "M9_T9_FIXTURE（" + label + "）：另一座艙的投影寫入讀回失敗、投影 ledger 未確認：" + written.status() + " hits=" + fault.hits());
                home(d, label, since -> M9PrepareWaitSupport.pollUntil(c, d::nextTick, log, since + 402, () -> {
                    c.assertTrue(authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER),
                            "M9_T9_FIXTURE（" + label + "）：到第 400 tick 投影 ledger 仍未確認（兩次讀回失敗）：hits=" + fault.hits());
                    M9PrepareWaitSupport.requirePrompts(log, List.of(d.p.f.players.getFirst()), List.of(), since, M9PrepareWaitSupport.CONFIRMING, 2, since + 403, label);
                    M7HomeClosureGameTests.until(c, label + "/ready", 1600, () -> M7HomePassageSupport.ready(d.row(), d.journal, d.sid),
                            d.step(() -> d.closeOut(label, d::finish)),
                            d.step(() -> { throw new GameTestException("M9_T9_FIXTURE（" + label + "）：ledger 收斂之後沒有 READY：row=" + d.row()); }));
                }));
            }), d.step(() -> { throw new GameTestException("DORMANT_EDGE_NOT_COMMITTED（" + label + "）：走進 B 之後沒有提交 COLLAPSING：row=" + d.row()); })));
        });
    }

    /**
     * HOME 列 ROOT（A 的核對 UNKNOWN）：A 準備票 FULL 之後，以 {@code M7HomePassageGameTests.injectUnknown}（設 {@code ChamberRegistryState.loadError} → 同步呼叫
     * {@code HomePassage.tick} → 還原）注入一次「FULL 之後 UNKNOWN」：HomePassage 釋放票、自身退避 200 ticks（HOME_CHECK_WAIT）。退避期間經過的時點（段開始後第 200 tick），
     * 參與者恰收到一則 {@code home_wait.root}；退避之後重取、READY，下一個時點過後沒有提示。之後收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_home_wait_root_unknown_windows", tickLimit = 1400)
    public void m7_home_m9_home_wait_root_unknown_windows(TestContext c) {
        var d = new M7HomePassageSupport.Dormant(c, 113);
        d.guard(() -> {
            var label = "m7_home_m9_home_wait_root_unknown_windows";
            var log = new M9PrepareWaitSupport.Log(List.of(d.p.f.players.getFirst()));
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/acquired", 40, () -> M7HomePassageSupport.rootTickets(d.server, d.sid) > 0, d.step(() -> {
                int since = M9PrepareWaitSupport.homeSince(d.server, d.sid);
                c.assertTrue(since >= 0, "M9_T9_FIXTURE（" + label + "）：取票時已在 PREPARE");
                M7HomePassageGameTests.injectUnknown(c, d, "M9 T9");
                M9PrepareWaitSupport.pollUntil(c, d::nextTick, log, since + 202, () -> {
                    M9PrepareWaitSupport.requirePrompts(log, List.of(d.p.f.players.getFirst()), List.of(), since, M9PrepareWaitSupport.ROOT, 1, since + 203, label);
                    M7HomeClosureGameTests.until(c, label + "/ready", 400, () -> {
                        log.poll(d.server.getTicks());
                        return M7HomePassageSupport.ready(d.row(), d.journal, d.sid);
                    }, d.step(() -> {
                        int ready = d.server.getTicks();
                        int next = since + 200 * ((ready - since) / 200 + 1);
                        M9PrepareWaitSupport.pollUntil(c, d::nextTick, log, next + 2, () -> {
                            // T10 Step 0（T9 審查 M-5）：比照 HOME PAUSED，不隱含 READY 在第 400 tick 之前；READY 之前仍在等的時點只能是 ROOT，READY 之後沒有提示。
                            M9PrepareWaitSupport.requireOnlyOnSlots(log, List.of(d.p.f.players.getFirst()), since, since + 203, ready + 2, M9PrepareWaitSupport.ROOT,
                                    label + "：READY 之前");
                            M9PrepareWaitSupport.requireNone(log, List.of(d.p.f.players.getFirst()), ready + 2, next + 3, label + "：READY 之後");
                            d.closeOut(label, d::finish);
                        });
                    }), d.step(() -> { throw new GameTestException("M9_T9_FIXTURE（" + label + "）：退避之後沒有 READY：row=" + d.row()); }));
                });
            }), d.step(() -> { throw new GameTestException("M9_T9_FIXTURE（" + label + "）：PREPARE 沒有取 A 準備票：row=" + d.row()); })));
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

    /**
     * 目的宇宙裡「上次出現過、還沒完成」的投影（重做的現場；比照 M5 {@code prepare_waits_for_a_player_in_the_destination_volume_and_warns_once_after_six_hundred_ticks}）：強制載入
     * 投影的 chunk，這座艙在目的宇宙的 PENDING 已確認並登記，投影 Controller 已在。回傳放好的 Controller 的 block entity（重做一定會換掉它）。
     */
    private static dev.quantumchamber.chamber.ChamberControllerBlockEntity redoSite(HomeEntry e, net.minecraft.server.world.ServerWorld world, String label) {
        M5GameTestSupport.forceProjectionChunks(world, e.frame, e.hooks);
        var id = M7ExploreFixture.destination(e.homeRow());
        var pending = CollapseAuthorities.get(e.server).writeProjection(new ProjectionLedger.Entry(e.chamber, id, DimensionRole.OVERWORLD, e.frame.controllerPos(),
                e.frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
        dev.quantumchamber.collapse.ProjectionProtectionIndex.get(e.server).confirmed(pending);
        world.setBlockState(e.frame.controllerPos(), dev.quantumchamber.registry.ModBlocks.CHAMBER_CONTROLLER.getDefaultState()
                .with(dev.quantumchamber.chamber.ChamberControllerBlock.FACING, e.frame.outwardFacing()));
        var placed = M5GameTestSupport.controller(world, e.frame);
        e.c.assertTrue(pending.succeeded() && placed != null, "M9_T9_FIXTURE（" + label + "）：PENDING 已確認、Controller 已在：" + pending.status());
        return placed;
    }

    /**
     * 這個 tick 起每個 tick 以授權寫入把 {@code cell} 改成 AIR（同一個 tick 的塌縮流程就看到改動），並從下一個 tick 起每個 tick 讀 {@code log}；讀到 server tick 不小於
     * {@code until} 之後（那個 tick 不再改動）執行 {@code then}。
     */
    private static void damageEachTick(HomeEntry e, net.minecraft.server.world.ServerWorld world, net.minecraft.util.math.BlockPos cell, M9PrepareWaitSupport.Log log,
            int until, Runnable then) {
        dev.quantumchamber.chamber.ChamberProtectionService.get().authorizedMutation(() -> world.setBlockState(cell, net.minecraft.block.Blocks.AIR.getDefaultState()));
        e.nextTick(() -> {
            int now = e.server.getTicks();
            log.poll(now);
            if (now >= until) then.run();
            else damageEachTick(e, world, cell, log, until, then);
        });
    }

    /** 這個 SID 第一次 COLLAPSING→PASSAGE_READY 的 journal 寫出在寫出開頭受控失敗（之後照常）；{@code attempts[0]} 是嘗試次數。hooks 釋放時移除探針。 */
    private static void failFirstReady(HomeEntry e, UUID sid, int[] attempts) {
        M5GameTestSupport.installFlushProbe(e.c, state -> {
            if (state.allSessions().get(sid) instanceof HomeSessionRecord now && state.allFlushedSessions().get(sid) instanceof HomeSessionRecord before
                    && now.state() == SessionState.PASSAGE_READY && before.state() == SessionState.COLLAPSING && ++attempts[0] == 1)
                throw new IllegalStateException("M9 T9 GameTest 受控：一般門列提交 PASSAGE_READY 的 journal 寫出失敗");
        }, e.hooks);
    }

    /**
     * M9 T12：另一座已拆除的艙 {@code old} 在 {@code world} 的這座艙位置留下的 COMPLETE 投影，以正式的寫入順序（PENDING 確認並登記 → 寫方塊 → COMPLETE 確認並登記；與 {@link HomeEntry} 造當站的
     * 步驟相同）。{@code old} 不在 chamber registry（等同已拆除）。
     */
    private static void oldProjection(HomeEntry e, net.minecraft.server.world.ServerWorld world, dev.quantumchamber.universe.UniverseId id, UUID old, String label) {
        var authorities = CollapseAuthorities.get(e.server);
        var index = dev.quantumchamber.collapse.ProjectionProtectionIndex.get(e.server);
        var pending = authorities.writeProjection(new ProjectionLedger.Entry(old, id, DimensionRole.OVERWORLD, e.frame.controllerPos(), e.frame.outwardFacing(),
                ProjectionLedger.Entry.Status.PENDING));
        index.confirmed(pending);
        e.c.assertTrue(dev.quantumchamber.collapse.ProjectionWriter.write(world, e.frame, dev.quantumchamber.collapse.ProjectionWriter.Mode.FIRST_WRITE).status()
                == dev.quantumchamber.collapse.ProjectionWriter.Status.WRITTEN, "M9_T12_FIXTURE（" + label + "）：X 在 U 的投影寫入");
        var complete = authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE));
        index.confirmed(complete);
        e.c.assertTrue(complete.status() == CollapseAuthorities.WriteResult.Status.WRITTEN, "M9_T12_FIXTURE（" + label + "）：X 在 U 的投影是 COMPLETE：" + complete.status());
    }

    /** 這座艙在 {@code id} 的投影紀錄狀態；沒有時是 {@code ABSENT}。 */
    private static String status(CollapseAuthorities authorities, UUID chamber, dev.quantumchamber.universe.UniverseId id) {
        return authorities.projection(chamber, id).value().map(entry -> entry.status().name()).orElse("ABSENT");
    }

    @FunctionalInterface private interface Waiting { void accept(int since, M9PrepareWaitSupport.Log log); }

    /** 甲親手關 B 的門：一般門列以 PARTICIPANT_CLOSED 結束這一趟，等收尾。 */
    private static void cancelByDoor(HomeEntry e, net.minecraft.server.world.ServerWorld destination, String label) {
        var sid = e.homeRow().sessionUuid();
        e.c.assertTrue(M7HomePassageSupport.useDoor(e.b, e.frame, e.player(0)), "PARTICIPANT_CLOSE_REFUSED（" + label + "）：參與者關門由終局 owner 處理");
        M7ExploreFixture.awaitGone(e, sid, destination, label, e::finish);
    }

    /**
     * HOME 列參與者親手關 B 的門：凍結 PARTICIPANT_CLOSED；若同一個呼叫裡已收尾移除，改核對收據的結案原因（T10 Step 0，T9 審查 M-5：不接受「列不在」本身當成證據）。之後收尾。
     */
    private static void participantCloses(M7HomePassageSupport.Dormant d, String label) {
        d.c.assertTrue(M7HomePassageSupport.useDoor(d.p.b, d.p.frame, d.player()), "PARTICIPANT_CLOSE_REFUSED（" + label + "）：參與者關門由終局 owner 處理");
        var current = d.journal.allSessions().get(d.sid);
        HomeSessionRecord closed = current instanceof HomeSessionRecord h ? h : null;
        if (current == null) {
            try { closed = d.p.receipts().lookup(d.sid).orElse(null); }
            catch (java.io.IOException failure) { throw new GameTestException("HOME_WAIT_CLOSE_NOT_PARTICIPANT（" + label + "）：收據讀取失敗：" + failure); }
        }
        d.c.assertTrue(closed != null && closed.home().closeIntent() instanceof Close k && k.reason() == CloseReason.PARTICIPANT_CLOSED,
                "HOME_WAIT_CLOSE_NOT_PARTICIPANT（" + label + "）：HOME 列 PREPARE 期間參與者關門是 PARTICIPANT_CLOSED（列或已移除時的收據）：row=" + current + " closed=" + closed);
        d.closeOut(label, d::finish);
    }
}
