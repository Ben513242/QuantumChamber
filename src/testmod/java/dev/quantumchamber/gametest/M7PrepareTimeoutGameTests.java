package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M9PrepareTimeoutSupport.CANCELLED_INFO;
import static dev.quantumchamber.gametest.M9PrepareTimeoutSupport.TIMED_OUT;
import static dev.quantumchamber.gametest.M9PrepareTimeoutSupport.TIMEOUT_WARN;
import static dev.quantumchamber.gametest.M9PrepareTimeoutSupport.infos;
import static dev.quantumchamber.gametest.M9PrepareTimeoutSupport.m9;
import static dev.quantumchamber.gametest.M9PrepareTimeoutSupport.warns;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberDoorService.DoorState;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus;
import dev.quantumchamber.gametest.M7ExploreDoorGameTests.Station;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.gametest.M7HomeDoorGameTests.EntryAuthorityFault;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Close;
import dev.quantumchamber.persistence.HomeSessionRecord.CloseReason;
import dev.quantumchamber.persistence.HomeSessionRecord.DoorGoal;
import dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.PrepareTimedOut;
import dev.quantumchamber.superposition.SessionState;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.Vec3d;
import org.apache.logging.log4j.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M9 T11（spec 2.2～2.4、2.6、V05、V06（一般門列））：一般門列（從投影艙 B 經一般門前往另一個宇宙）的準備 5 分鐘逾時。逾時的結案經 T4 檔 {@code HomeClosure} 的新入口
 * {@code onPrepareTimedOut}（`PREPARE_TIMEOUT`，DoorGoal OPEN），之後沿 M7 已驗的收尾（B latch → B 門一般開門 → checkpoint → 收據 → 移除）。
 * <ul>
 * <li>一般門列由 {@code M7ExploreDoorGameTests.prepare} 造出並交 HomePassage 推進，停在 PREPARE（目的世界的 entity storage 被擋住，投影還沒寫入，當站的門是 sealed 膜）。</li>
 * <li>上限以 {@code M9TestHooks.overridePrepareTimeoutLimit} 縮短，測試以「到期的 server tick − 段開始」控制到期的那一個 tick；在那個 tick 的 GameTest callback（早於 END tick 的塌縮流程）
 *     或塌縮流程 tick 結束之後（{@code CollapseTickEndHookMixin}，plan [P-4] 的同 tick 接點）觀察與動作。</li>
 * </ul>
 * 案例都只在 Windows（{@code _windows}），段 {@code PrepareTimeout}（使用者第 32 題）。key 與 log 字句寫成字面（{@link M9PrepareTimeoutSupport}）。
 */
public final class M7PrepareTimeoutGameTests implements FabricGameTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber-testmod");
    /** HomeClosure 的 latch 沒有 checked 的 WARN 開頭（後接狀態）。 */
    private static final String LATCH_WARN = "回程結案尚未 checked（";
    /** 1.3.3 S11：等待逾時的 WARN 開頭、取消成立的 INFO、「沒有供電」的等待提示。 */
    private static final String WAIT_TIMEOUT_WARN = "等待逾時：", WAIT_CANCELLED_INFO = "等待逾時，這一趟已取消",
            WAIT_UNPOWERED = "message.quantumchamber.m9.trip_wait.unpowered", WAIT_KEPT_WARN = "等待已滿上限，但當站";

    /**
     * 1.3.3 S11（H1-1；一般門列）：準備到一半 B 斷電，退回等待。斷電滿 200 ticks 的那個 tick，艙內的兩位參與者各收到恰一則「沒有供電」的等待提示，列不變。恢復供電之後兩人都沒有
     * 移動，幾個 tick 內自動回到準備（原本要有人走出去再走進來）。之後以準備逾時收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_s11_general_wait_resumes_when_power_returns_windows", tickLimit = 3000)
    public void m7_home_s11_general_wait_resumes_when_power_returns_windows(TestContext c) {
        var label = "m7_home_s11_general_wait_resumes_when_power_returns_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.prepare(e, 228, label, station -> held(e, station, label, held -> {
                var sid = held.sid();
                var witness = new LinkedHashMap<String, Boolean>();
                int lost = e.server.getTicks() + 5;
                atServerTick(e, lost, () -> {
                    clearHud(e);
                    M7HomePassageSupport.power(e.b, e.frame, false);
                    afterCollapse(e, lost + 200, label + "/斷電滿 200 ticks", () -> {
                        witness.put("waitingWhileUnpowered", untouched(e, held) && M9PrepareWaitSupport.homeSince(e.server, sid) < 0);
                        witness.put("oneUnpoweredPromptEach", m9(e.f.players.get(0)).equals(List.of(WAIT_UNPOWERED)) && m9(e.f.players.get(1)).equals(List.of(WAIT_UNPOWERED)));
                    }, () -> {
                        var stood = List.of(e.player(0).getPos(), e.player(1).getPos());
                        M7HomePassageSupport.power(e.b, e.frame, true);
                        M7HomeClosureGameTests.until(e.c, label + "/resumed", 20, () -> M9PrepareWaitSupport.homeSince(e.server, sid) >= 0, e.step(() -> {
                            witness.put("resumedWithoutMoving", untouched(e, held) && stood.equals(List.of(e.player(0).getPos(), e.player(1).getPos()))
                                    && e.inB(e.player(0)) && e.inB(e.player(1)) && M9PrepareWaitSupport.homeSince(e.server, sid) > lost + 200);
                            witness.put("notCancelled", warns(capture, sid, WAIT_TIMEOUT_WARN) == 0 && infos(capture, sid, WAIT_CANCELLED_INFO) == 0);
                            requireAll(e, label, witness);
                            int expiry = e.server.getTicks() + 10;
                            held.limit().set(expiry - M9PrepareWaitSupport.homeSince(e.server, sid));
                            afterCollapse(e, expiry, label + "/以準備逾時收尾", () -> witness.put("endedByThePrepareTimeout", gone(e, sid)), () -> {
                                LOGGER.info("S11_GENERAL_WAIT_RESUMES lost={} witness={}", lost, witness);
                                requireAll(e, label, witness);
                                M7ExploreFixture.awaitGone(e, sid, held.destination(), label, e::finish);
                            });
                        }), e.timeout(label + "/恢復供電之後沒有自動回到準備"));
                    });
                });
            }));
        });
    }

    /**
     * 1.3.3 S11（一般門列）：等待滿上限就取消。準備到一半 B 斷電，等待的上限以 testmod 接點縮成 80 ticks：第 79 個 tick 列不變、沒有提示；第 80 個 tick 取消，走和準備逾時同一條
     * 結案（`PREPARE_TIMEOUT`、DoorGoal OPEN）：列移除、收據 exact、B 門一般開門、B latch 為真、兩位在線參與者各恰一則 {@code m9.prepare_timed_out}，等待逾時的 WARN 與取消成立的
     * INFO 各恰一則。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_s11_general_wait_timeout_closes_windows", tickLimit = 3000)
    public void m7_home_s11_general_wait_timeout_closes_windows(TestContext c) {
        var label = "m7_home_s11_general_wait_timeout_closes_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.prepare(e, 229, label, station -> held(e, station, label, held -> {
                var sid = held.sid();
                var witness = new LinkedHashMap<String, Boolean>();
                int lost = e.server.getTicks() + 5;
                int limit = 80;
                atServerTick(e, lost, () -> {
                    held.limit().set(limit);
                    clearHud(e);
                    M7HomePassageSupport.power(e.b, e.frame, false);
                    afterCollapse(e, lost + limit - 1, label + "/到期前一個 tick", () -> witness.put("notCancelledBeforeTheLimit", untouched(e, held)
                            && warns(capture, sid, WAIT_TIMEOUT_WARN) == 0 && m9(e.f.players.get(0)).isEmpty() && m9(e.f.players.get(1)).isEmpty()),
                            () -> afterCollapse(e, lost + limit, label + "/到期", () -> {
                                long t = e.server.getOverworld().getTime();
                                witness.put("rowRemoved", gone(e, sid));
                                witness.put("receiptExact", held.row().withClose(new Close(CloseReason.PREPARE_TIMEOUT, t, DoorGoal.OPEN, new PrepareTimedOut(t)))
                                        .equals(M7ExploreDoorGameTests.receipt(e, sid)));
                                witness.put("bDoorPlainOpen", M7HomePassageSupport.plainDoor(e.b, e.frame, true));
                                witness.put("bLatched", latched(e));
                                for (var connection : e.f.players) witness.put("onePrompt." + connection.player().getName().getString(), m9(connection).equals(List.of(TIMED_OUT)));
                                witness.put("oneWaitTimeoutWarn", warns(capture, sid, WAIT_TIMEOUT_WARN) == 1);
                                witness.put("oneCancelledInfo", infos(capture, sid, WAIT_CANCELLED_INFO) == 1);
                                witness.put("noError", capture.matching(Level.ERROR, sid.toString()).isEmpty());
                            }, () -> {
                                LOGGER.info("S11_GENERAL_WAIT_TIMEOUT lost={} limit={} witness={}", lost, limit, witness);
                                requireAll(e, label, witness);
                                M7ExploreFixture.awaitGone(e, sid, held.destination(), label, e::finish);
                            }));
                });
            }));
        });
    }

    /**
     * 1.3.3 S11（一般門列）：等待到期時當站權威已是會封存的失效（ENTRY_AUTHORITY_INVALID；當站外殼完好、只是沒電）。不能取消：結案（CLOSE）凍結之後要當站是合法投影才收得了尾，
     * 永久失效時這一列會一直停在 CLOSE、沒有解除的辦法。所以比照準備逾時（「進入 SEALED 先於逾時」）改走既有的封存：SEALED(ENTRY_AUTHORITY_INVALID)、CloseIntent 仍是 NONE、
     * 沒有 `PREPARE_TIMEOUT` 的收據與提示；封存有既有的解除程序（整座艙只剩永久封存的列）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_s11_general_wait_expiry_failed_station_seals_windows", tickLimit = 3000)
    public void m7_home_s11_general_wait_expiry_failed_station_seals_windows(TestContext c) {
        var label = "m7_home_s11_general_wait_expiry_failed_station_seals_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.prepare(e, 230, label, station -> held(e, station, label, held -> {
                var sid = held.sid();
                var witness = new LinkedHashMap<String, Boolean>();
                int lost = e.server.getTicks() + 5;
                int limit = 60;
                atServerTick(e, lost, () -> {
                    held.limit().set(limit);
                    clearHud(e);
                    M7HomePassageSupport.power(e.b, e.frame, false);
                    atServerTick(e, lost + limit, () -> {
                        EntryAuthorityFault.arm(e.c, e.entry, EntryStatus.ENTRY_AUTHORITY_INVALID, e.hooks);
                        afterCollapse(e, lost + limit, label + "/到期", () -> {
                            var row = e.homeRow();
                            witness.put("sealedNotClosed", row != null && row.sessionUuid().equals(sid) && row.state() == SessionState.SEALED
                                    && row.sealCause().equals(Optional.of(ExploreSeal.ENTRY_AUTHORITY_INVALID)) && row.home().closeIntent() instanceof None);
                            witness.put("noTimeoutClosure", infos(capture, sid, WAIT_CANCELLED_INFO) == 0 && M7ExploreDoorGameTests.receipt(e, sid) == null);
                            witness.put("noTimeoutPrompt", !m9(e.f.players.get(0)).contains(TIMED_OUT) && !m9(e.f.players.get(1)).contains(TIMED_OUT));
                            witness.put("releasableByTheExistingProcedure", dev.quantumchamber.chamber.ChamberSessions.gateway().permanentlySealedOnly(e.server, held.row().chamberUuid()));
                        }, () -> {
                            LOGGER.info("S11_GENERAL_WAIT_EXPIRY_SEALS lost={} witness={}", lost, witness);
                            requireAll(e, label, witness);
                            EntryAuthorityFault.disarm(e.entry);
                            M4CandidateTestAccess.removeMeasuredForTeardown(e.server, sid);
                            M7ExploreFixture.awaitGone(e, sid, held.destination(), label, e::finish);
                        });
                    });
                });
            }));
        });
    }

    /**
     * 1.3.3 S11（一般門列）：等待到期時投影艙缺了一格外殼（結構不完整；也沒電）。這時不能取消（結案要當站是合法投影才收得了尾，會停在 CLOSE），也不封存（結構失效照既有規則只是等待）：
     * 列不變、CloseIntent 仍是 NONE、沒有收據與提示，記一則「繼續等待」的 WARN。補回那一格、恢復供電之後照樣自動回到準備（沒有卡住）。之後以準備逾時收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_s11_general_wait_expiry_broken_station_keeps_waiting_windows", tickLimit = 3000)
    public void m7_home_s11_general_wait_expiry_broken_station_keeps_waiting_windows(TestContext c) {
        var label = "m7_home_s11_general_wait_expiry_broken_station_keeps_waiting_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.prepare(e, 231, label, station -> held(e, station, label, held -> {
                var sid = held.sid();
                var witness = new LinkedHashMap<String, Boolean>();
                int lost = e.server.getTicks() + 5;
                int limit = 60;
                var wall = ChamberGeometry.localToWorld(e.frame, 0, 3, 3);
                var original = e.b.getBlockState(wall);
                e.hooks.add(() -> { if (!e.b.getBlockState(wall).equals(original)) ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(wall, original, 3)); });
                atServerTick(e, lost, () -> {
                    held.limit().set(limit);
                    clearHud(e);
                    M7HomePassageSupport.power(e.b, e.frame, false);
                    ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(wall, Blocks.AIR.getDefaultState(), 3));
                    afterCollapse(e, lost + limit + 5, label + "/到期之後", () -> {
                        witness.put("stillWaitingNotClosedNotSealed", untouched(e, held) && held.row().home().closeIntent() instanceof None
                                && M9PrepareWaitSupport.homeSince(e.server, sid) < 0);
                        witness.put("noClosure", infos(capture, sid, WAIT_CANCELLED_INFO) == 0 && M7ExploreDoorGameTests.receipt(e, sid) == null
                                && !m9(e.f.players.get(0)).contains(TIMED_OUT) && !m9(e.f.players.get(1)).contains(TIMED_OUT));
                        witness.put("oneKeptWaitingWarn", warns(capture, sid, WAIT_KEPT_WARN) == 1);
                    }, () -> {
                        requireAll(e, label + "：等待到期、當站結構不完整時不得凍結結案", witness);
                        held.limit().set(M9PrepareTimeoutSupport.UNSET);
                        ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(wall, original, 3));
                        M7HomePassageSupport.power(e.b, e.frame, true);
                        M7HomeClosureGameTests.until(e.c, label + "/resumed", 260, () -> M9PrepareWaitSupport.homeSince(e.server, sid) >= 0, e.step(() -> {
                            witness.put("resumedAfterTheRepair", untouched(e, held));
                            int expiry = e.server.getTicks() + 10;
                            held.limit().set(expiry - M9PrepareWaitSupport.homeSince(e.server, sid));
                            afterCollapse(e, expiry, label + "/以準備逾時收尾", () -> witness.put("endedByThePrepareTimeout", gone(e, sid)), () -> {
                                LOGGER.info("S11_GENERAL_WAIT_EXPIRY_BROKEN lost={} witness={}", lost, witness);
                                requireAll(e, label, witness);
                                M7ExploreFixture.awaitGone(e, sid, held.destination(), label, e::finish);
                            });
                        }), e.timeout(label + "/補回結構、恢復供電之後沒有自動回到準備"));
                    });
                });
            }));
        });
    }

    /**
     * V05：到期的那個 tick（塌縮流程結束時）：checked 結案 `PREPARE_TIMEOUT`、DoorGoal OPEN、Evidence 的 ObservedAt＝ClosedAt＝當下 game time，之後單 SID 收據 exact、列移除；B 門 25 格一般開門；
     * B latch 為真；兩位未跨越的在線參與者各恰一則 {@code m9.prepare_timed_out}；逾時 WARN 恰一則；原艙 A 的方塊與容器（艙內放一個裝了物品的箱子）不變。之後只斷電再供電不出發（B 比較器 3，
     * latch 仍為真）；甲親手關門 → 門關上、latch 清除 → 下一次刷新以新 SID 出發（ARMING），之後以正式 LOW 取消收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_prepare_timeout_closes_windows", tickLimit = 3000)
    public void m7_home_m9_general_prepare_timeout_closes_windows(TestContext c) {
        var label = "m7_home_m9_general_prepare_timeout_closes_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            rootChest(e);
            M7ExploreDoorGameTests.prepare(e, 220, label, station -> held(e, station, label, held -> {
                var sid = held.sid();
                var witness = new LinkedHashMap<String, Boolean>();
                var rootBefore = M7HomePassageSupport.chamberSnapshot(e.a, e.frame);
                int expiry = e.server.getTicks() + 20;
                held.expireAt(expiry);
                clearHud(e);
                afterCollapse(e, expiry, label, () -> witness.putAll(timedOut(e, capture, held)), () -> {
                    var rootChange = M7HomePassageSupport.snapshotDifference(rootBefore, M7HomePassageSupport.chamberSnapshot(e.a, e.frame));
                    witness.put("rootUnchanged", rootChange.isEmpty());
                    // 只斷電再供電：不出發，B 比較器 3，latch 仍為真。
                    M7HomePassageSupport.enableEntry(e.b, e.frame, e.hooks);
                    M7HomePassageSupport.power(e.b, e.frame, false);
                    ChamberControllerBlock.refreshState(e.b, e.frame.controllerPos());
                    e.nextTick(() -> {
                        M7HomePassageSupport.power(e.b, e.frame, true);
                        ChamberControllerBlock.refreshState(e.b, e.frame.controllerPos());
                        e.hold(20, () -> { }, () -> {
                            witness.put("powerCycleDoesNotDepart", e.homeRow() == null);
                            witness.put("bComparator3", M7HomePassageSupport.comparator(e.b, e.frame) == 3);
                            witness.put("stillLatched", latched(e));
                            witness.put("destinationTicketReleased", M5GameTestSupport.destinationTickets(held.destination(), sid).isEmpty());
                            witness.put("noSecondPrompt", m9(e.f.players.get(0)).isEmpty() && m9(e.f.players.get(1)).isEmpty());
                            // 參與者親手關門 → 以新 SID 出發。投影艙電路 spec 第 4 節：出發時 A 要有電（A 的快照已在上面比過）。
                            e.f.power();
                            witness.put("participantClosesAPlainDoor", M7HomePassageSupport.useDoor(e.b, e.frame, e.player(0)) && M7HomePassageSupport.plainDoor(e.b, e.frame, false));
                            witness.put("latchClearedByTheHandClose", !latched(e));
                            ChamberControllerBlock.refreshState(e.b, e.frame.controllerPos());
                            var next = e.homeRow();
                            witness.put("departedWithANewSidArming", next != null && !next.sessionUuid().equals(sid) && next.state() == SessionState.ARMING);
                            LOGGER.info("M9_GENERAL_TIMEOUT_CLOSES since={} expiry={} witness={}", held.since(), expiry, witness);
                            requireAll(e, rootChange.isEmpty() ? label : label + "，原艙的改變＝" + rootChange, witness);
                            e.lowCancel(next.sessionUuid(), label, e::finish);
                        });
                    });
                });
            }));
        });
    }

    /**
     * V06 (1)（spec 2.3、2.4、[D-2]）：取消寫不出去。一般門列的 latch 是 roll-forward，寫出失敗只會是 ROLL_FORWARD_PENDING（見 (4)），所以以 testmod 讓逾時結案的 latch 前兩次在寫入之前被拒
     * （REJECTED，spec 2.3 列為照常推進的那一類）。到期的那一刻第一次被拒：列不變、段開始不變、不送提示、門仍由 PREPARE 擁有（sealed 量子膜）；逾時 WARN 一則、latch 沒有 checked 的 WARN 一則。
     * 取消自己的退避期內準備照常推進（目的端每個 tick 仍走到 entity storage 的保留，次數增加；沒有進 PAUSED），門仍是膜。取消依自己的退避在到期 +200 再被拒（WARN 去重）、+600 成立
     * （嘗試的 tick 恰為 0、200、600）：V05 的結案斷言、兩位各恰一則提示。[P-11]：每 1000 ticks 記一則進度。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_timeout_cancel_restored_retries_bounded_windows", tickLimit = 3000)
    public void m7_home_m9_general_timeout_cancel_restored_retries_bounded_windows(TestContext c) {
        var label = "m7_home_m9_general_timeout_cancel_restored_retries_bounded_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            progressEvery1000(e, label);
            M7ExploreDoorGameTests.prepare(e, 221, label, station -> held(e, station, label, held -> {
                var sid = held.sid();
                var witness = new LinkedHashMap<String, Boolean>();
                var reject = M9TestHooks.rejectTimeoutLatch(e.c, e.hooks, e.server, sid, 2);
                int expiry = e.server.getTicks() + 10;
                held.expireAt(expiry);
                clearHud(e);
                int[] holdHits = {-1};
                afterCollapse(e, expiry, label + "/第一次", () -> {
                    witness.put("firstFailureKeepsTheRowAndSegment", untouched(e, held) && M9PrepareWaitSupport.homeSince(e.server, sid) == held.since()
                            && reject.attempts().equals(List.of(expiry)));
                    witness.put("noPromptOnFailure", !m9(e.f.players.get(0)).contains(TIMED_OUT) && !m9(e.f.players.get(1)).contains(TIMED_OUT));
                    witness.put("doorStillOwnedByPrepare", membrane(e));
                    witness.put("oneTimeoutWarnOneLatchWarn", warns(capture, sid, TIMEOUT_WARN) == 1 && warns(capture, sid, LATCH_WARN + "REJECTED）") == 1);
                    holdHits[0] = held.hold().hits();
                }, () -> atServerTick(e, expiry + 150, () -> {
                    witness.put("prepareKeepsAdvancingDuringTheCancelBackoff", held.hold().hits() > holdHits[0]);
                    witness.put("doorStillOwnedDuringTheBackoff", membrane(e) && untouched(e, held));
                    afterCollapse(e, expiry + 200, label + "/第二次", () -> {
                        witness.put("secondFailureKeepsTheRow", untouched(e, held) && reject.attempts().equals(List.of(expiry, expiry + 200)));
                        witness.put("latchWarnDeduped", warns(capture, sid, LATCH_WARN + "REJECTED）") == 1);
                        witness.put("stillNoPrompt", !m9(e.f.players.get(0)).contains(TIMED_OUT) && !m9(e.f.players.get(1)).contains(TIMED_OUT));
                    }, () -> afterCollapse(e, expiry + 600, label + "/成立", () -> {
                        witness.putAll(timedOut(e, capture, held));
                        witness.put("attemptsFollowTheirOwnBackoff", reject.attempts().equals(List.of(expiry, expiry + 200, expiry + 600)));
                    }, () -> {
                        LOGGER.info("M9_GENERAL_TIMEOUT_REJECTED expiry={} attempts={} witness={}", expiry, reject.attempts(), witness);
                        requireAll(e, label, witness);
                        M7ExploreFixture.awaitGone(e, sid, held.destination(), label, e::finish);
                    }));
                }));
            }));
        });
    }

    /**
     * V06 (1) 括號「門仍由 PREPARE 擁有（參與者關門仍會取消）」的直接斷言（M9 T12 Step 0，T11 規格 M-2；比照 T10 舊列的 {@code m5_universe_m9_old_timeout_backoff_participant_close_cancels}）：
     * 逾時結案的 latch 在到期那一刻在寫入之前被拒（REJECTED）：列不變、門仍是 PREPARE 的 sealed 量子膜。取消自己的退避期內（到期 +50），甲親手關門仍照 PREPARE 期間的規則結束這一趟：
     * 收據是 `PARTICIPANT_CLOSED`、列移除、門關上（門口淨空）、B latch 為真；沒有逾時的提示與取消成立的 INFO，逾時結案只嘗試過到期那一次。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_timeout_backoff_participant_close_cancels_windows", tickLimit = 3000)
    public void m7_home_m9_general_timeout_backoff_participant_close_cancels_windows(TestContext c) {
        var label = "m7_home_m9_general_timeout_backoff_participant_close_cancels_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.prepare(e, 227, label, station -> held(e, station, label, held -> {
                var sid = held.sid();
                var witness = new LinkedHashMap<String, Boolean>();
                var reject = M9TestHooks.rejectTimeoutLatch(e.c, e.hooks, e.server, sid, Integer.MAX_VALUE);
                int expiry = e.server.getTicks() + 10;
                held.expireAt(expiry);
                clearHud(e);
                afterCollapse(e, expiry, label + "/取消被拒", () -> {
                    witness.put("cancelRejectedTheRowStays", untouched(e, held) && reject.attempts().equals(List.of(expiry)));
                    witness.put("doorStillOwnedByPrepare", membrane(e));
                }, () -> atServerTick(e, expiry + 50, () -> {
                    witness.put("participantCloseStillCancels", M7HomePassageSupport.useDoor(e.b, e.frame, e.player(0)));
                    afterCollapse(e, expiry + 50, label + "/參與者關門", () -> {
                        var receipt = M7ExploreDoorGameTests.receipt(e, sid);
                        witness.put("participantTerminal", gone(e, sid) && receipt != null && receipt.home().closeIntent() instanceof Close close
                                && close.reason() == CloseReason.PARTICIPANT_CLOSED);
                        witness.put("doorClosed", M7HomePassageSupport.plainDoor(e.b, e.frame, false));
                        witness.put("latched", latched(e));
                        witness.put("noCancelledInfoNorTimeoutPrompt", infos(capture, sid, CANCELLED_INFO) == 0
                                && !m9(e.f.players.get(0)).contains(TIMED_OUT) && !m9(e.f.players.get(1)).contains(TIMED_OUT));
                        witness.put("cancelAttemptedOnlyAtExpiry", reject.attempts().equals(List.of(expiry)));
                    }, () -> {
                        LOGGER.info("M9_GENERAL_TIMEOUT_BACKOFF_CLOSE expiry={} attempts={} witness={}", expiry, reject.attempts(), witness);
                        requireAll(e, label, witness);
                        M7ExploreFixture.awaitGone(e, sid, held.destination(), label, e::finish);
                    });
                }));
            }));
        });
    }

    /**
     * V06 (2a)（spec 2.6「參與者先」）：到期的那個 server tick，甲在 GameTest 的 callback（早於塌縮流程的 END tick）親手關門：PARTICIPANT_CLOSED 先在同 SID 的 guard 內成立並收尾，
     * 塌縮流程看到列已不在、不逾時。恰一個終局（收據是參與者關門），門關上（CLOSE_IF_CLEAR_ELSE_OPEN，門口淨空）、latch 為真，沒有逾時的提示、INFO 與 WARN，也沒有新 session。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_timeout_vs_close_participant_first_windows", tickLimit = 3000)
    public void m7_home_m9_general_timeout_vs_close_participant_first_windows(TestContext c) {
        var label = "m7_home_m9_general_timeout_vs_close_participant_first_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.prepare(e, 222, label, station -> held(e, station, label, held -> {
                var sid = held.sid();
                var witness = new LinkedHashMap<String, Boolean>();
                int expiry = e.server.getTicks() + 20;
                held.expireAt(expiry);
                clearHud(e);
                atServerTick(e, expiry, () -> {
                    witness.put("participantClosesFirst", M7HomePassageSupport.useDoor(e.b, e.frame, e.player(0)));
                    afterCollapse(e, expiry, label, () -> {
                        var receipt = M7ExploreDoorGameTests.receipt(e, sid);
                        witness.put("oneParticipantTerminal", gone(e, sid) && receipt != null && receipt.home().closeIntent() instanceof Close close
                                && close.reason() == CloseReason.PARTICIPANT_CLOSED);
                        witness.put("noTimeout", infos(capture, sid, CANCELLED_INFO) == 0 && warns(capture, sid, TIMEOUT_WARN) == 0);
                        witness.put("doorClosed", M7HomePassageSupport.plainDoor(e.b, e.frame, false));
                        witness.put("latched", latched(e));
                        witness.put("noTimeoutPrompt", !m9(e.f.players.get(0)).contains(TIMED_OUT) && !m9(e.f.players.get(1)).contains(TIMED_OUT));
                        witness.put("noNewSession", e.homeRow() == null);
                    }, () -> {
                        LOGGER.info("M9_GENERAL_TIMEOUT_VS_CLOSE_PARTICIPANT_FIRST expiry={} witness={}", expiry, witness);
                        requireAll(e, label, witness);
                        M7ExploreFixture.awaitGone(e, sid, held.destination(), label, e::finish);
                    });
                });
            }));
        });
    }

    /**
     * V06 (2b)（spec 2.6「逾時先」；使用者 2026-12-11 23:4x 第 1、2 題「照現行程式，改驗收字句」「T11 照上一題一起處理」）：到期的那個 tick 逾時先成立並由 HomeClosure 當場收尾，甲（有藥效、
     * 在 B 艙內）在塌縮流程結束之後才親手關門（plan [P-4] 的同 tick 接點）。逾時那一刻：逾時是唯一的終局（收據 `PREPARE_TIMEOUT`、提示與 WARN 各一則），列已移除，B 門一般開門、latch 為真。
     * 甲這一下是沒有 session 擁有的一般門切換：門關上、latch 清除，刷新時以新 SID 出發（ARMING），之後以正式 LOW 取消收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_timeout_vs_close_timeout_first_windows", tickLimit = 3000)
    public void m7_home_m9_general_timeout_vs_close_timeout_first_windows(TestContext c) {
        var label = "m7_home_m9_general_timeout_vs_close_timeout_first_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.prepare(e, 223, label, station -> held(e, station, label, held -> {
                var sid = held.sid();
                var witness = new LinkedHashMap<String, Boolean>();
                M7HomePassageSupport.enableEntry(e.b, e.frame, e.hooks);
                int expiry = e.server.getTicks() + 20;
                held.expireAt(expiry);
                clearHud(e);
                UUID[] next = {null};
                afterCollapse(e, expiry, label, () -> {
                    witness.putAll(timedOut(e, capture, held));
                    // 投影艙電路 spec 第 4 節：出發時 A 要有電（這個 fixture 的 A 起初沒電）。
                    e.f.power();
                    witness.put("participantClosesAPlainDoor", M7HomePassageSupport.useDoor(e.b, e.frame, e.player(0)) && M7HomePassageSupport.plainDoor(e.b, e.frame, false));
                    witness.put("latchClearedByTheHandClose", !latched(e));
                    ChamberControllerBlock.refreshState(e.b, e.frame.controllerPos());
                    var row = e.homeRow();
                    next[0] = row == null ? null : row.sessionUuid();
                    witness.put("departedWithANewSidArming", row != null && !row.sessionUuid().equals(sid) && row.state() == SessionState.ARMING);
                    witness.put("stillOnlyTheTimeoutTerminal", infos(capture, sid, CANCELLED_INFO) == 1 && warns(capture, sid, TIMEOUT_WARN) == 1
                            && m9(e.f.players.get(0)).isEmpty() && m9(e.f.players.get(1)).isEmpty());
                }, () -> {
                    LOGGER.info("M9_GENERAL_TIMEOUT_VS_CLOSE_TIMEOUT_FIRST expiry={} witness={}", expiry, witness);
                    requireAll(e, label, witness);
                    e.lowCancel(next[0], label, e::finish);
                });
            }));
        });
    }

    /**
     * V06 (3)（spec 2.2、2.6、[D-2]）：到期的同一個 tick B 斷電（GameTest 的 callback，早於塌縮流程）：物理訊號先讓列退回 WAITING，不逾時（列還在、段開始清成 −1、沒有逾時的提示、
     * INFO 與 WARN，B 門一般開門）。恢復供電、甲走出再走進：新的一段從 0 起算，上一段的剩餘時間（0）過後仍不逾時，到新的一段滿同一個上限才逾時。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_power_loss_restarts_segment_windows", tickLimit = 3000)
    public void m7_home_m9_general_power_loss_restarts_segment_windows(TestContext c) {
        var label = "m7_home_m9_general_power_loss_restarts_segment_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.prepare(e, 224, label, station -> held(e, station, label, held -> {
                var sid = held.sid();
                var witness = new LinkedHashMap<String, Boolean>();
                int expiry = e.server.getTicks() + 20;
                int limit = expiry - held.since();
                held.expireAt(expiry);
                clearHud(e);
                atServerTick(e, expiry, () -> {
                    M7HomePassageSupport.power(e.b, e.frame, false);
                    afterCollapse(e, expiry, label + "/到期同 tick 斷電", () -> {
                        witness.put("backToWaitingNotCancelled", untouched(e, held) && M9PrepareWaitSupport.homeSince(e.server, sid) < 0);
                        witness.put("noTimeoutAtThePowerLossTick", infos(capture, sid, CANCELLED_INFO) == 0 && warns(capture, sid, TIMEOUT_WARN) == 0
                                && !m9(e.f.players.get(0)).contains(TIMED_OUT) && !m9(e.f.players.get(1)).contains(TIMED_OUT));
                        witness.put("doorPlainOpenAfterLeavingPrepare", M7HomePassageSupport.plainDoor(e.b, e.frame, true));
                    }, () -> {
                        requireAll(e, label + "：到期同 tick 斷電要先退回 WAITING、不逾時", witness);
                        M7HomePassageSupport.power(e.b, e.frame, true);
                        atServerTick(e, expiry + 3, () -> {
                            moveOut(e, 0, label);
                            atServerTick(e, expiry + 6, () -> {
                                moveIn(e, 0, label);
                                M7HomeClosureGameTests.until(e.c, label + "/reentered", 80,
                                        () -> e.server.getTicks() > expiry + 6 && M9PrepareWaitSupport.homeSince(e.server, sid) >= 0, e.step(() -> {
                                    int since2 = M9PrepareWaitSupport.homeSince(e.server, sid);
                                    int expiry2 = since2 + limit;
                                    witness.put("newSegmentAfterTheReentry", since2 > expiry);
                                    afterCollapse(e, expiry2 - 1, label + "/新的一段到期前一 tick", () -> witness.put("notExpiredBeforeItsOwnLimit",
                                            untouched(e, held) && M9PrepareWaitSupport.homeSince(e.server, sid) == since2 && infos(capture, sid, CANCELLED_INFO) == 0),
                                            () -> afterCollapse(e, expiry2, label + "/新的一段到期", () -> witness.put("newSegmentExpiresAtItsOwnLimit",
                                                    gone(e, sid) && infos(capture, sid, CANCELLED_INFO) == 1 && warns(capture, sid, TIMEOUT_WARN) == 1), () -> {
                                                LOGGER.info("M9_GENERAL_POWER_LOSS since={} expiry={} since2={} expiry2={} witness={}", held.since(), expiry, since2, expiry2, witness);
                                                requireAll(e, label, witness);
                                                M7ExploreFixture.awaitGone(e, sid, held.destination(), label, e::finish);
                                            }));
                                }), e.timeout(label + "/reentered"));
                            });
                        });
                    });
                });
            }));
        });
    }

    /**
     * V06 (4)（spec 2.3、2.4、[D-2]、技術席 M-5）：注入真的 ROLL_FORWARD_PENDING：逾時結案的 latch（roll-forward）的那一次 journal 寫出受控失敗。到期的那一刻同時放開目的世界 entity storage
     * 的保留：照常推進的話，這個 tick 的目的端就會第一次寫入投影（Controller 出現）。那個 tick 停止推進：門不改（仍是 sealed 量子膜）、不提交 READY、投影沒有寫入、還沒有提示；latch 沒有
     * checked 的 WARN 一則。之後 recovery 依 journal 退避重寫同一份 current，確認之後 HomeClosure 收尾（收據就是到期那一刻凍結的 `PREPARE_TIMEOUT`），提示在確認之後補送、每位恰一則，投影始終
     * 沒有寫入。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_timeout_rollforward_halts_tick_windows", tickLimit = 3000)
    public void m7_home_m9_general_timeout_rollforward_halts_tick_windows(TestContext c) {
        var label = "m7_home_m9_general_timeout_rollforward_halts_tick_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.prepare(e, 225, label, station -> held(e, station, label, held -> {
                var sid = held.sid();
                var witness = new LinkedHashMap<String, Boolean>();
                var fault = new M5GameTestSupport.FlushFault(e.server, "M9 T11 GameTest 受控：一般門列逾時結案的 journal 寫出失敗（ROLL_FORWARD_PENDING）", 1, state ->
                        state.allSessions().get(sid) instanceof HomeSessionRecord now && now.home().closeIntent() instanceof Close close && close.reason() == CloseReason.PREPARE_TIMEOUT
                                && state.allFlushedSessions().get(sid) instanceof HomeSessionRecord before && before.home().closeIntent() instanceof None);
                int expiry = e.server.getTicks() + 10;
                held.expireAt(expiry);
                clearHud(e);
                long[] observed = {-1};
                atServerTick(e, expiry, () -> {
                    held.hold().release();
                    M5GameTestSupport.installFlushProbe(e.c, fault, e.hooks);
                    afterCollapse(e, expiry, label, () -> {
                        observed[0] = e.server.getOverworld().getTime();
                        var current = e.journal.allSessions().get(sid);
                        witness.put("cancelOutcomeUnknown", fault.failures() == 1 && e.journal.rollForwardPending(sid) && current instanceof HomeSessionRecord row
                                && row.home().closeIntent() instanceof Close close && close.reason() == CloseReason.PREPARE_TIMEOUT
                                && held.row().equals(e.journal.allFlushedSessions().get(sid)));
                        witness.put("doorUnchangedThisTick", membrane(e));
                        witness.put("noReadyThisTick", current instanceof HomeSessionRecord row && row.state() == SessionState.COLLAPSING);
                        witness.put("noProjectionWriteThisTick", M5GameTestSupport.controller(held.destination(), e.frame) == null);
                        witness.put("noPromptYet", m9(e.f.players.get(0)).isEmpty() && m9(e.f.players.get(1)).isEmpty());
                        witness.put("oneLatchWarnNoCancelledInfo", warns(capture, sid, LATCH_WARN + "ROLL_FORWARD_PENDING）") == 1 && infos(capture, sid, CANCELLED_INFO) == 0);
                    }, () -> M7HomeClosureGameTests.until(e.c, label + "/converged", 600, () -> gone(e, sid), e.step(() -> {
                        long t = observed[0];
                        var receipt = M7ExploreDoorGameTests.receipt(e, sid);
                        witness.put("closedAfterConfirmation", held.row().withClose(new Close(CloseReason.PREPARE_TIMEOUT, t, DoorGoal.OPEN, new PrepareTimedOut(t))).equals(receipt));
                        witness.put("bDoorPlainOpen", M7HomePassageSupport.plainDoor(e.b, e.frame, true));
                        witness.put("bLatched", latched(e));
                        witness.put("onePromptAfterConfirmation", m9(e.f.players.get(0)).equals(List.of(TIMED_OUT)) && m9(e.f.players.get(1)).equals(List.of(TIMED_OUT)));
                        witness.put("neverProjected", M5GameTestSupport.controller(held.destination(), e.frame) == null);
                        witness.put("oneFaultOnly", fault.failures() == 1);
                        LOGGER.info("M9_GENERAL_TIMEOUT_HALTS expiry={} flushes={} witness={}", expiry, fault.ticks(), witness);
                        requireAll(e, label, witness);
                        M7ExploreFixture.awaitGone(e, sid, held.destination(), label, e::finish);
                    }), e.timeout(label + "/converged")));
                });
            }));
        });
    }

    /**
     * spec 2.6「進入 SEALED 先於逾時」（T11 Step 0 的 NC-4）：到期的同一個 tick，當站權威讀成永久失效（ENTRY_AUTHORITY_INVALID；GameTest 的 callback 早於塌縮流程）：當站權威的判斷先封存
     * （SEALED(ENTRY_AUTHORITY_INVALID)，有 M7 v1.6 D 的解除路徑），不逾時：沒有 `PREPARE_TIMEOUT` 的結案與收據、沒有逾時的提示、INFO 與 WARN。先逾時的話，結案要等 B 恢復成合法投影才收得完，
     * 整座艙會一直被占用。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_timeout_vs_station_seal_windows", tickLimit = 3000)
    public void m7_home_m9_general_timeout_vs_station_seal_windows(TestContext c) {
        var label = "m7_home_m9_general_timeout_vs_station_seal_windows";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.prepare(e, 226, label, station -> held(e, station, label, held -> {
                var sid = held.sid();
                var witness = new LinkedHashMap<String, Boolean>();
                int expiry = e.server.getTicks() + 20;
                held.expireAt(expiry);
                clearHud(e);
                atServerTick(e, expiry, () -> {
                    EntryAuthorityFault.arm(e.c, e.entry, EntryStatus.ENTRY_AUTHORITY_INVALID, e.hooks);
                    afterCollapse(e, expiry, label, () -> {
                        var row = e.homeRow();
                        witness.put("sealedNotTimedOut", row != null && row.sessionUuid().equals(sid) && row.state() == SessionState.SEALED
                                && row.sealCause().equals(Optional.of(ExploreSeal.ENTRY_AUTHORITY_INVALID)) && row.home().closeIntent() instanceof None);
                        witness.put("noTimeout", infos(capture, sid, CANCELLED_INFO) == 0 && warns(capture, sid, TIMEOUT_WARN) == 0 && M7ExploreDoorGameTests.receipt(e, sid) == null);
                        witness.put("noTimeoutPrompt", !m9(e.f.players.get(0)).contains(TIMED_OUT) && !m9(e.f.players.get(1)).contains(TIMED_OUT));
                    }, () -> {
                        LOGGER.info("M9_GENERAL_TIMEOUT_VS_STATION_SEAL expiry={} witness={}", expiry, witness);
                        requireAll(e, label, witness);
                        EntryAuthorityFault.disarm(e.entry);
                        M4CandidateTestAccess.removeMeasuredForTeardown(e.server, sid);
                        M7ExploreFixture.awaitGone(e, sid, held.destination(), label, e::finish);
                    });
                });
            }));
        });
    }

    // ---- 共用 ----

    /** 停在 PREPARE 的一般門列：列（PREPARE 期間不變）、目的世界、entity storage 的保留、段開始的 server tick、逾時上限的覆寫。 */
    record Held(HomeSessionRecord row, ServerWorld destination, M5TestHooks.EntityStorageHold hold, int since, M9TestHooks.Limit limit) {
        UUID sid() { return row.sessionUuid(); }

        /** 讓這一段在 server tick {@code tick} 到期（上限＝tick − 段開始）。 */
        void expireAt(int tick) { limit.set(tick - since); }
    }

    /** 裝上逾時上限的覆寫（先設成很大，不會到期），讀段開始的 tick，交出 {@link Held}。 */
    private static void held(HomeEntry e, Station station, String label, Consumer<Held> then) {
        var limit = M9TestHooks.overridePrepareTimeoutLimit(e.c, e.hooks, M9PrepareTimeoutSupport.UNSET);
        int since = M9PrepareWaitSupport.homeSince(e.server, station.sid());
        e.c.assertTrue(since >= 0 && station.row().equals(e.homeRow()) && station.hold() != null, "M9_T11_FIXTURE（" + label + "）：一般門列停在 PREPARE：since=" + since + " row=" + e.homeRow());
        then.accept(new Held(station.row(), station.destination(), station.hold(), since, limit));
    }

    /**
     * V05 的共同斷言（到期那個 tick 的塌縮流程結束時讀）：列 checked 移除；收據 exact 是原列加上 `Close(PREPARE_TIMEOUT, t, OPEN, PrepareTimedOut(t))`（t＝這個 END tick 的 game time）；B 門 25 格
     * 一般開門；B latch 為真；兩位未跨越的在線參與者各恰一則 {@code m9.prepare_timed_out}；逾時 WARN、取消成立的 INFO 各恰一則；這個 session 沒有 ERROR。
     */
    private static Map<String, Boolean> timedOut(HomeEntry e, LogCapture capture, Held held) {
        var sid = held.sid();
        long t = e.server.getOverworld().getTime();
        var witness = new LinkedHashMap<String, Boolean>();
        witness.put("rowRemoved", gone(e, sid));
        witness.put("receiptExact", held.row().withClose(new Close(CloseReason.PREPARE_TIMEOUT, t, DoorGoal.OPEN, new PrepareTimedOut(t))).equals(M7ExploreDoorGameTests.receipt(e, sid)));
        witness.put("bDoorPlainOpen", M7HomePassageSupport.plainDoor(e.b, e.frame, true));
        witness.put("bLatched", latched(e));
        for (var connection : e.f.players) witness.put("onePrompt." + connection.player().getName().getString(), oneTimeoutPrompt(m9(connection)));
        witness.put("oneTimeoutWarn", warns(capture, sid, TIMEOUT_WARN) == 1);
        witness.put("oneCancelledInfo", infos(capture, sid, CANCELLED_INFO) == 1);
        witness.put("noError", capture.matching(Level.ERROR, sid.toString()).isEmpty());
        return witness;
    }

    /**
     * 在 server tick {@code serverTick} 的 GameTest callback（早於那個 tick 的塌縮流程）執行 {@code body}；失敗時 HomeEntry 先收尾。callback 不在那個 server tick 執行時以 fixture 失敗。
     * 每個 callback 只執行一次：原版 {@code GameTestState} 在逐一執行排程時，同一輪新增排程會讓 hash map 重排，正在執行的那一個可能被再執行一次（{@code M9StartRejectionSupport.quiet}
     * 的說明；本類的 RED 實測過一次），所以再執行時直接略過。呼叫端每個 callback 也只排一筆。
     */
    private static void atServerTick(HomeEntry e, int serverTick, Runnable body) {
        long offset = e.server.getTicks() - e.c.getTick();
        if (serverTick - offset <= e.c.getTick()) throw new GameTestException("M9_T11_FIXTURE：server tick " + serverTick + " 已經過了（現在 " + e.server.getTicks() + "）");
        boolean[] ran = {false};
        e.c.runAtTick(serverTick - offset, e.callback(() -> {
            if (ran[0]) return;
            ran[0] = true;
            if (e.server.getTicks() != serverTick)
                throw new GameTestException("M9_T11_FIXTURE：排在 server tick " + serverTick + " 的 callback 在 server tick " + e.server.getTicks() + " 執行");
            body.run();
        }));
    }

    /**
     * 恰一則 {@code m9.prepare_timed_out}；其他讀到的 M9 提示只能是等待提示（{@code m9.prepare_wait.*}：取消的退避期間這一趟照常準備，等待提示照常送，spec 2.4、2.5）。
     */
    private static boolean oneTimeoutPrompt(List<String> keys) {
        return keys.stream().filter(TIMED_OUT::equals).count() == 1
                && keys.stream().allMatch(key -> key.equals(TIMED_OUT) || key.startsWith(M9PrepareWaitSupport.PREFIX + "prepare_wait."));
    }

    /** 在 server tick {@code serverTick} 的塌縮流程 tick 結束之後執行 {@code check}（{@link M9TestHooks#afterCollapseTick}），下一個 server tick 的 callback 交回結果，再執行 {@code then}。 */
    private static void afterCollapse(HomeEntry e, int serverTick, String label, Runnable check, Runnable then) {
        var after = M9TestHooks.afterCollapseTick(e.c, e.hooks, e.server, serverTick, check);
        atServerTick(e, serverTick + 1, () -> {
            after.rethrow(label);
            then.run();
        });
    }

    private static LogCapture capture(HomeEntry e) {
        var capture = new LogCapture("quantumchamber");
        e.hooks.add(capture::close);
        return capture;
    }

    /** 原艙 A 的艙內放一個裝了物品的箱子（spec V05「A 的容器不變」；{@code chamberSnapshot} 會記下它的 NBT）。 */
    private static void rootChest(HomeEntry e) {
        var pos = ChamberGeometry.localToWorld(e.frame, 3, 1, 3);
        ChamberProtectionService.get().authorizedMutation(() -> e.a.setBlockState(pos, Blocks.CHEST.getDefaultState(), 3));
        e.c.assertTrue(e.a.getBlockEntity(pos) instanceof ChestBlockEntity, "M9_T11_FIXTURE：原艙 A 的艙內放了箱子");
        ((ChestBlockEntity) e.a.getBlockEntity(pos)).setStack(0, new ItemStack(Items.DIAMOND, 3));
        e.hooks.add(() -> ChamberProtectionService.get().authorizedMutation(() -> e.a.setBlockState(pos, Blocks.AIR.getDefaultState(), 3)));
    }

    /** 每位參與者的 actionbar 讀空（之後讀到的 M9 提示都在這之後）。 */
    private static void clearHud(HomeEntry e) {
        for (var connection : e.f.players) m9(connection);
    }

    /** 列還是 PREPARE 期間那一列（current＝flushed＝它）。 */
    private static boolean untouched(HomeEntry e, Held held) {
        return held.row().equals(e.homeRow()) && held.row().equals(e.journal.allSessions().get(held.sid()));
    }

    /** journal（current 與 flushed）都沒有這個 session。 */
    private static boolean gone(HomeEntry e, UUID sid) {
        return !e.journal.allSessions().containsKey(sid) && !e.journal.allFlushedSessions().containsKey(sid);
    }

    /** B 門是 PREPARE 的 sealed 量子膜。 */
    private static boolean membrane(HomeEntry e) { return M7HomePassageSupport.doorIs(e.b, e.frame, DoorState.sealed(e.frame.outwardFacing())); }

    /** B Controller 的 latch（M7 v1.6 A；NBT {@code RearmRequiresPlayerClose}）。 */
    private static boolean latched(HomeEntry e) {
        var controller = M5GameTestSupport.controller(e.b, e.frame);
        return controller != null && controller.rearmRequiresPlayerClose();
    }

    /** 第 {@code index} 位參與者走到 B 艙外（門外兩格）。 */
    private static void moveOut(HomeEntry e, int index, String label) {
        var outside = ChamberSpaceCoordinates.position(e.frame, 3.5, 1, -3.5);
        e.c.assertTrue(e.player(index).teleport(e.b, outside.x, outside.y, outside.z, Set.of(), 0, 0), "M9_T11_FIXTURE（" + label + "）：走到 B 艙外");
        e.player(index).setVelocity(Vec3d.ZERO);
    }

    /** 第 {@code index} 位參與者走回 B 艙內（原本的位置）。 */
    private static void moveIn(HomeEntry e, int index, String label) {
        var spot = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(e.frame, 1 + index, 1, 3));
        e.c.assertTrue(e.player(index).teleport(e.b, spot.x, spot.y, spot.z, Set.of(), 0, 0) && e.inB(e.player(index)), "M9_T11_FIXTURE（" + label + "）：走回 B 艙內");
        e.player(index).setVelocity(Vec3d.ZERO);
    }

    /** [P-11]：M7 段的 Gradle 呼叫有 90 秒無輸出逾時，長案每 1000 ticks 記一則進度（{@code M9_LONG_CASE_PROGRESS}）。test 結束之後排著的那一筆不再執行。 */
    private static void progressEvery1000(HomeEntry e, String label) {
        boolean[] ran = {false};
        e.c.waitAndRun(1000, () -> {
            if (ran[0]) return;
            ran[0] = true;
            LOGGER.info("M9_LONG_CASE_PROGRESS case={} tick={}", label, e.server.getTicks());
            progressEvery1000(e, label);
        });
    }

    private static void requireAll(HomeEntry e, String label, Map<String, Boolean> witness) {
        e.c.assertTrue(!witness.containsValue(false), "M9_GENERAL_TIMEOUT_WRONG（" + label + "）：" + witness);
    }
}
