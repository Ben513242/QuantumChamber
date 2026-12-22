package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M5GameTestSupport.at;
import static dev.quantumchamber.gametest.M5GameTestSupport.doorAll;
import static dev.quantumchamber.gametest.M5GameTestSupport.moveInside;
import static dev.quantumchamber.gametest.M5GameTestSupport.moveOutside;
import static dev.quantumchamber.gametest.M5GameTestSupport.whenTicks;
import static dev.quantumchamber.gametest.M5UniverseHold.begin;
import static dev.quantumchamber.gametest.M5UniverseSupport.entered;
import static dev.quantumchamber.gametest.M5UniverseSupport.openOrigin;
import static dev.quantumchamber.gametest.M5UniverseSupport.releaseThenComplete;
import static dev.quantumchamber.gametest.M5UniverseSupport.sealedWith;

import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberSessionGateway;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.MembraneState;
import dev.quantumchamber.collapse.SealedReason;
import dev.quantumchamber.collapse.UniverseAllocationLedger;
import dev.quantumchamber.gametest.M5GameTestSupport.DormantOrigin;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import org.apache.logging.log4j.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 1.3.3 S11（M5 run）：從原艙出發的旅程在選門之後的等待。防的是 H1-1：條件恢復卻不繼續、沒有提示、沒有上限（艙永久占用）。每一案都從「準備中、提交 PASSAGE_READY 被擋住」開始
 * （{@link M9PrepareTimeoutSupport#held}），斷電讓它退回等待。key 與 log 字句寫成字面。
 */
public final class M5TripWaitGameTests implements FabricGameTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber-testmod");
    static final String UNPOWERED = "message.quantumchamber.m9.trip_wait.unpowered";
    static final String RESUMING = "message.quantumchamber.m9.trip_wait.resuming";
    /** 每段一則的等待逾時 WARN 的開頭。 */
    static final String WAIT_TIMEOUT_WARN = "等待逾時：";
    /** 取消沒有完成的 WARN。 */
    static final String WAIT_CANCEL_WARN = "等待逾時的取消沒有完成";
    /** 取消成立的 INFO。 */
    static final String WAIT_CANCELLED_INFO = "等待逾時，這一趟已取消";

    /**
     * 自動繼續、提示與不來回震盪：
     * <ol>
     * <li>準備到一半斷電 → 退回等待。斷電滿 200 ticks 的那個 tick，艙內的參與者收到恰一則「沒有供電」；恢復供電之後參與者沒有移動，幾個 tick 內自動回到準備。</li>
     * <li>第二次斷電之後立刻恢復供電，之後又閃一次：自動繼續的退避加倍成 400 ticks，這段期間條件一直成立、人一直在艙內，也不回到準備（「進入 PREPARE」仍是 2 則），
     *     期間收到「即將繼續」；滿 400 ticks 才自動回到準備。</li>
     * <li>第三次斷電、恢復之後，參與者走出去再走進來：不受退避限制，立刻回到準備。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_s11_gate_loss_auto_resumes_after_the_hold", tickLimit = 2400)
    public void m5_universe_s11_gate_loss_auto_resumes_after_the_hold(TestContext context) {
        begin(context, "m5_universe_s11_gate_loss_auto_resumes_after_the_hold");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture; var p = origin.player();
        M9PrepareTimeoutSupport.held(context, origin, hooks, List.of(), held -> {
            var sid = held.sid();
            var witness = new LinkedHashMap<String, Boolean>();
            int lost = server.getTicks() + 5;
            M9PrepareTimeoutSupport.atServerTick(context, hooks, lost, () -> {
                M9PrepareTimeoutSupport.m9(origin.connection);
                context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
            });
            M9PrepareTimeoutSupport.afterCollapse(context, hooks, lost + 200, "斷電滿 200 ticks", () -> {
                witness.put("waitingWhileUnpowered", journal.flushedRecords().containsKey(sid) && M9PrepareWaitSupport.legacySince(server, sid) < 0 && entered(capture, sid) == 1);
                witness.put("oneUnpoweredPromptAt200", M9PrepareTimeoutSupport.m9(origin.connection).equals(List.of(UNPOWERED)));
            }, () -> {
                var stood = p.getPos();
                context.setBlockState(DormantOrigin.POWER, Blocks.REDSTONE_BLOCK);
                whenTicks(context, (int) context.getTick() + 1, 10, () -> M9PrepareWaitSupport.legacySince(server, sid) >= 0, resumed -> {
                    witness.put("resumedWithoutMoving", entered(capture, sid) == 2 && p.getPos().equals(stood)
                            && ChamberOccupantService.contains(ChamberGeometry.interiorBox(frame), p.getBoundingBox()));
                    int lost2 = server.getTicks() + 5;
                    M9PrepareTimeoutSupport.atServerTick(context, hooks, lost2, () -> {
                        M9PrepareTimeoutSupport.m9(origin.connection);
                        context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
                    });
                    M9PrepareTimeoutSupport.atServerTick(context, hooks, lost2 + 2, () -> context.setBlockState(DormantOrigin.POWER, Blocks.REDSTONE_BLOCK));
                    M9PrepareTimeoutSupport.atServerTick(context, hooks, lost2 + 60, () -> context.setBlockState(DormantOrigin.POWER, Blocks.AIR));
                    M9PrepareTimeoutSupport.atServerTick(context, hooks, lost2 + 62, () -> context.setBlockState(DormantOrigin.POWER, Blocks.REDSTONE_BLOCK));
                    M9PrepareTimeoutSupport.afterCollapse(context, hooks, lost2 + 399, "第二次失效之後的退避期內", () -> {
                        witness.put("heldForTheDoubledBackoffThoughConditionsHold", world.isReceivingRedstonePower(frame.controllerPos())
                                && ChamberOccupantService.contains(ChamberGeometry.interiorBox(frame), p.getBoundingBox())
                                && M9PrepareWaitSupport.legacySince(server, sid) < 0 && entered(capture, sid) == 2);
                        witness.put("resumingPromptWhileHeld", M9PrepareTimeoutSupport.m9(origin.connection).equals(List.of(RESUMING)));
                    }, () -> whenTicks(context, (int) context.getTick(), 5, () -> M9PrepareWaitSupport.legacySince(server, sid) >= 0, again -> {
                        witness.put("resumedWhenTheDoubledHoldEnded", entered(capture, sid) == 3 && M9PrepareWaitSupport.legacySince(server, sid) == lost2 + 400);
                        int lost3 = server.getTicks() + 5;
                        M9PrepareTimeoutSupport.atServerTick(context, hooks, lost3, () -> context.setBlockState(DormantOrigin.POWER, Blocks.AIR));
                        M9PrepareTimeoutSupport.atServerTick(context, hooks, lost3 + 2, () -> context.setBlockState(DormantOrigin.POWER, Blocks.REDSTONE_BLOCK));
                        M9PrepareTimeoutSupport.atServerTick(context, hooks, lost3 + 4, () -> moveOutside(p, frame));
                        M9PrepareTimeoutSupport.atServerTick(context, hooks, lost3 + 7, () -> moveInside(p, frame));
                        M9PrepareTimeoutSupport.afterCollapse(context, hooks, lost3 + 9, "由艙外走進來", () -> witness.put("entryEdgeSkipsTheHold",
                                entered(capture, sid) == 4 && M9PrepareWaitSupport.legacySince(server, sid) >= lost3 + 7), () -> {
                            witness.put("neverCancelled", journal.flushedRecords().containsKey(sid)
                                    && M9PrepareTimeoutSupport.warns(capture, sid, WAIT_TIMEOUT_WARN) == 0);
                            LOGGER.info("S11_AUTO_RESUME lost={} lost2={} lost3={} witness={}", lost, lost2, lost3, witness);
                            releaseThenComplete(context, hooks, witness, "等待之後自動繼續（S11）：" + witness, 20, () -> true);
                        });
                    }, () -> "S11_FIXTURE：退避期滿之後沒有自動回到準備：record=" + M5GameTestSupport.state(journal, sid), hooks));
                }, () -> "S11_FIXTURE：恢復供電之後沒有自動回到準備：record=" + M5GameTestSupport.state(journal, sid) + " entered=" + entered(capture, sid), hooks);
            });
        });
    }

    /**
     * 等待滿上限就取消：準備到一半斷電，等待的上限以 testmod 接點縮成 80 ticks。第 79 個 tick 旅程還在、沒有提示；第 80 個 tick 取消：紀錄移除、原艙門一般開門、
     * 要親手關門才再出發（latch）、在線的參與者收到恰一則「目的地準備逾時，這趟已取消」、票與占用都放開，目的宇宙保留。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_s11_wait_timeout_cancels", tickLimit = 1500)
    public void m5_universe_s11_wait_timeout_cancels(TestContext context) {
        begin(context, "m5_universe_s11_wait_timeout_cancels");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        M9PrepareTimeoutSupport.held(context, origin, hooks, List.of(), held -> {
            var sid = held.sid();
            var witness = new LinkedHashMap<String, Boolean>();
            int lost = server.getTicks() + 5;
            int limit = 80;
            M9PrepareTimeoutSupport.atServerTick(context, hooks, lost, () -> {
                held.limit().set(limit);
                M9PrepareTimeoutSupport.m9(origin.connection);
                context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
            });
            M9PrepareTimeoutSupport.afterCollapse(context, hooks, lost + limit - 1, "到期前一個 tick", () -> witness.put("notCancelledBeforeTheLimit",
                    journal.flushedRecords().containsKey(sid) && M9PrepareTimeoutSupport.warns(capture, sid, WAIT_TIMEOUT_WARN) == 0
                            && M9PrepareTimeoutSupport.m9(origin.connection).isEmpty()), () -> { });
            M9PrepareTimeoutSupport.afterCollapse(context, hooks, lost + limit, "到期", () -> {
                witness.put("rowRemoved", M9PrepareTimeoutSupport.gone(journal, sid));
                witness.put("doorPlainOpen", doorAll(world, frame, true, MembraneState.NONE));
                witness.put("latched", M9PrepareTimeoutSupport.latched(world, frame));
                witness.put("onePrompt", M9PrepareTimeoutSupport.m9(origin.connection).equals(List.of(M9PrepareTimeoutSupport.TIMED_OUT)));
                witness.put("oneTimeoutWarnNoOther", M9PrepareTimeoutSupport.warns(capture, sid, WAIT_TIMEOUT_WARN) == 1
                        && capture.matching(Level.WARN, sid.toString()).size() == 1 && capture.matching(Level.ERROR, sid.toString()).isEmpty());
                witness.put("oneCancelledInfo", M9PrepareTimeoutSupport.infos(capture, sid, WAIT_CANCELLED_INFO) == 1);
                witness.put("discoveryKept", M9PrepareTimeoutSupport.discovered(server, held.id()));
                witness.put("destinationTicketReleased", M5GameTestSupport.destinationTickets(held.universe(), sid).isEmpty());
                witness.put("runtimeAndSourceTicketReleased", !M4CandidateTestAccess.runtimeHeld(sid) && !M4CandidateTestAccess.sourceTicketHeld(sid));
                witness.put("presenceNone", ChamberSessions.gateway().presence(server, held.chamber()) == ChamberSessionGateway.Presence.NONE);
            }, () -> {
                LOGGER.info("S11_WAIT_TIMEOUT lost={} limit={} witness={}", lost, limit, witness);
                releaseThenComplete(context, hooks, witness, "等待滿上限取消（S11）：" + witness, 20, () -> true);
            });
        });
    }

    /**
     * H4-1（實測重現過的卡死）：準備到一半斷電退回等待，原參與者離開艙、不再回來；之後電恢復了。原本這座艙會一直是旅程中（比較器 11、不能改、不能拆），誰都解不開。
     * 等待的計時不看有沒有參與者在場、也不看條件恢復了沒：上限（縮成 80 ticks）前一個 tick 旅程還在；滿上限的那個 tick 取消：紀錄移除、占用放開（presence 回到 NONE）、
     * 要親手關門才再出發。沒有人在艙內，所以等待期間沒有任何等待提示。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_s11_wait_times_out_after_everyone_left", tickLimit = 1500)
    public void m5_universe_s11_wait_times_out_after_everyone_left(TestContext context) {
        begin(context, "m5_universe_s11_wait_times_out_after_everyone_left");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture; var p = origin.player();
        M9PrepareTimeoutSupport.held(context, origin, hooks, List.of(), held -> {
            var sid = held.sid();
            var witness = new LinkedHashMap<String, Boolean>();
            int lost = server.getTicks() + 5;
            int limit = 80;
            M9PrepareTimeoutSupport.atServerTick(context, hooks, lost, () -> {
                held.limit().set(limit);
                context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
            });
            M9PrepareTimeoutSupport.atServerTick(context, hooks, lost + 2, () -> {
                moveOutside(p, frame);
                M9PrepareTimeoutSupport.m9(origin.connection);
                context.setBlockState(DormantOrigin.POWER, Blocks.REDSTONE_BLOCK);
            });
            M9PrepareTimeoutSupport.afterCollapse(context, hooks, lost + limit - 1, "到期前一個 tick", () -> witness.put("stillOccupiedBeforeTheLimit",
                    journal.flushedRecords().containsKey(sid) && world.isReceivingRedstonePower(frame.controllerPos())
                            && !ChamberOccupantService.contains(ChamberGeometry.interiorBox(frame), p.getBoundingBox())
                            && ChamberSessions.gateway().presence(server, held.chamber()) == ChamberSessionGateway.Presence.COLLAPSE
                            && M9PrepareTimeoutSupport.m9(origin.connection).isEmpty()), () -> { });
            M9PrepareTimeoutSupport.afterCollapse(context, hooks, lost + limit, "到期", () -> {
                witness.put("cancelledThoughNobodyIsInside", M9PrepareTimeoutSupport.gone(journal, sid) && entered(capture, sid) == 1);
                witness.put("chamberFreed", ChamberSessions.gateway().presence(server, held.chamber()) == ChamberSessionGateway.Presence.NONE
                        && !M4CandidateTestAccess.runtimeHeld(sid) && !M4CandidateTestAccess.sourceTicketHeld(sid));
                witness.put("latched", M9PrepareTimeoutSupport.latched(world, frame));
                witness.put("oneTimeoutWarnOneCancelledInfo", M9PrepareTimeoutSupport.warns(capture, sid, WAIT_TIMEOUT_WARN) == 1
                        && M9PrepareTimeoutSupport.infos(capture, sid, WAIT_CANCELLED_INFO) == 1);
            }, () -> {
                LOGGER.info("S11_WAIT_TIMEOUT_NOBODY lost={} limit={} witness={}", lost, limit, witness);
                releaseThenComplete(context, hooks, witness, "沒有人在艙內也會到期取消（H4-1）：" + witness, 20, () -> true);
            });
        });
    }

    /**
     * 取消寫不出去（RESTORED）：到期那個 tick 取消的 journal 寫出受控失敗一次：紀錄還在、不送提示、一則取消失敗的 WARN；不是每個 tick 重試，依取消自己的退避在 200 ticks 後
     * 再試一次並成立（嘗試的 tick 恰為到期與到期＋200）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_s11_wait_cancel_write_failure_backs_off", tickLimit = 1500)
    public void m5_universe_s11_wait_cancel_write_failure_backs_off(TestContext context) {
        begin(context, "m5_universe_s11_wait_cancel_write_failure_backs_off");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        M9PrepareTimeoutSupport.held(context, origin, hooks, List.of(), held -> {
            var sid = held.sid();
            var witness = new LinkedHashMap<String, Boolean>();
            var fault = new M5GameTestSupport.FlushFault(server, "S11 GameTest 受控：等待逾時取消的 journal 寫出失敗（RESTORED）", 1, state -> {
                var durable = state.flushedRecords().get(sid);
                return durable != null && durable.state() == SessionState.COLLAPSING && !state.records().containsKey(sid);
            });
            M5GameTestSupport.installFlushProbe(context, fault, hooks);
            int lost = server.getTicks() + 5;
            int limit = 60;
            int expiry = lost + limit;
            M9PrepareTimeoutSupport.atServerTick(context, hooks, lost, () -> {
                held.limit().set(limit);
                M9PrepareTimeoutSupport.m9(origin.connection);
                context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
            });
            M9PrepareTimeoutSupport.afterCollapse(context, hooks, expiry, "第一次寫不出去", () -> {
                witness.put("failureKeepsTheRow", journal.flushedRecords().containsKey(sid) && journal.records().containsKey(sid) && fault.failures() == 1);
                witness.put("noPromptOnFailure", M9PrepareTimeoutSupport.m9(origin.connection).isEmpty());
                witness.put("oneTimeoutWarnOneCancelWarn", M9PrepareTimeoutSupport.warns(capture, sid, WAIT_TIMEOUT_WARN) == 1
                        && M9PrepareTimeoutSupport.warns(capture, sid, WAIT_CANCEL_WARN) == 1);
            }, () -> { });
            M9PrepareTimeoutSupport.afterCollapse(context, hooks, expiry + 199, "取消的退避期內", () -> witness.put("notRetriedEveryTick",
                    fault.ticks().equals(List.of(expiry)) && journal.flushedRecords().containsKey(sid)), () -> { });
            M9PrepareTimeoutSupport.afterCollapse(context, hooks, expiry + 200, "退避期滿", () -> {
                witness.put("cancelledOnTheRetry", M9PrepareTimeoutSupport.gone(journal, sid) && fault.ticks().equals(List.of(expiry, expiry + 200)));
                witness.put("latchedAndOpen", M9PrepareTimeoutSupport.latched(world, frame) && doorAll(world, frame, true, MembraneState.NONE));
                witness.put("onePromptAfterTheRetry", M9PrepareTimeoutSupport.m9(origin.connection).equals(List.of(M9PrepareTimeoutSupport.TIMED_OUT)));
                witness.put("warnsDeduped", M9PrepareTimeoutSupport.warns(capture, sid, WAIT_TIMEOUT_WARN) == 1
                        && M9PrepareTimeoutSupport.warns(capture, sid, WAIT_CANCEL_WARN) == 1);
            }, () -> {
                LOGGER.info("S11_WAIT_CANCEL_RESTORED expiry={} attempts={} witness={}", expiry, fault.ticks(), witness);
                releaseThenComplete(context, hooks, witness, "等待逾時的取消寫不出去（S11）：" + witness + " attempts=" + fault.ticks(), 20, () -> true);
            });
        });
    }

    /**
     * 取消的寫出結果不明（寫出之前 session 被隔離，終局回 QUARANTINED）：那個 tick 不送提示、紀錄還在、不設 latch。之後收斂回 COLLAPSING：等待重新計時（不會在收斂的那一刻
     * 立刻又取消），恢復供電之後照樣自動回到準備。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_s11_wait_cancel_unknown_outcome_restarts_the_wait", tickLimit = 2400)
    public void m5_universe_s11_wait_cancel_unknown_outcome_restarts_the_wait(TestContext context) {
        begin(context, "m5_universe_s11_wait_cancel_unknown_outcome_restarts_the_wait");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        M9PrepareTimeoutSupport.held(context, origin, hooks, List.of(), held -> {
            var sid = held.sid();
            var witness = new LinkedHashMap<String, Boolean>();
            var probe = new M9PrepareTimeoutSupport.QuarantineOnCancel(sid);
            int lost = server.getTicks() + 5;
            int limit = 60;
            int expiry = lost + limit;
            M9PrepareTimeoutSupport.atServerTick(context, hooks, lost, () -> {
                held.limit().set(limit);
                M9PrepareTimeoutSupport.m9(origin.connection);
                context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
            });
            M9PrepareTimeoutSupport.atServerTick(context, hooks, expiry, () -> M5GameTestSupport.installFlushProbe(context, probe, hooks));
            M9PrepareTimeoutSupport.afterCollapse(context, hooks, expiry, "結果不明", () -> {
                var flushed = journal.flushedRecords().get(sid);
                witness.put("cancelOutcomeUnknown", probe.hits() == 1 && journal.quarantinedSessions().contains(sid) && flushed != null
                        && flushed.state() == SessionState.COLLAPSING);
                witness.put("noPromptNoLatch", M9PrepareTimeoutSupport.m9(origin.connection).isEmpty() && !M9PrepareTimeoutSupport.latched(world, frame));
                witness.put("oneCancelWarnNoTerminal", M9PrepareTimeoutSupport.warns(capture, sid, WAIT_CANCEL_WARN) == 1
                        && M9PrepareTimeoutSupport.infos(capture, sid, WAIT_CANCELLED_INFO) == 0);
            }, () -> whenTicks(context, (int) context.getTick() + 1, 400, () -> !journal.quarantinedSessions().contains(sid)
                    && M9PrepareTimeoutSupport.infos(capture, sid, M9PrepareTimeoutSupport.RESUMED_INFO) == 1, converged -> {
                int convergedAt = server.getTicks();
                // 收斂之後等待重新計時：上限仍是 60，收斂之後 40 ticks 還沒到新的一段的上限，不得取消。
                M9PrepareTimeoutSupport.afterCollapse(context, hooks, convergedAt + 40, "收斂之後", () -> witness.put("waitRestartedAfterConvergence",
                        journal.flushedRecords().containsKey(sid) && M9PrepareTimeoutSupport.infos(capture, sid, WAIT_CANCELLED_INFO) == 0
                                && M9PrepareTimeoutSupport.warns(capture, sid, WAIT_TIMEOUT_WARN) == 1), () -> {
                    held.limit().set(M9PrepareTimeoutSupport.UNSET);
                    context.setBlockState(DormantOrigin.POWER, Blocks.REDSTONE_BLOCK);
                    whenTicks(context, (int) context.getTick() + 1, 260, () -> M9PrepareWaitSupport.legacySince(server, sid) >= 0, resumed -> {
                        witness.put("resumedAfterConvergence", entered(capture, sid) == 2);
                        witness.put("neverPrompted", !M9PrepareTimeoutSupport.m9(origin.connection).contains(M9PrepareTimeoutSupport.TIMED_OUT));
                        LOGGER.info("S11_WAIT_CANCEL_UNKNOWN expiry={} converged={} witness={}", expiry, convergedAt, witness);
                        releaseThenComplete(context, hooks, witness, "等待逾時的取消結果不明（S11）：" + witness, 20, () -> true);
                    }, () -> "S11_FIXTURE：收斂、恢復供電之後沒有自動回到準備：record=" + M5GameTestSupport.state(journal, sid), hooks);
                });
            }, () -> "S11_FIXTURE：取消的結果不明之後沒有收斂回 COLLAPSING：record=" + M5GameTestSupport.state(journal, sid) + " quarantined="
                    + journal.quarantinedSessions(), hooks));
        });
    }

    /**
     * 可重試的 SEALED 照退避自動重試：DORMANT NEW 收據的 RESOLVE 寫 allocation entry 時讀回失敗一次 → SEALED(ALLOCATION_IO_FAILED)。參與者 P 之後一直留在艙內、沒有移動：
     * 封存之後 199 ticks 內沒有重試（不是每個 tick 重寫 journal）；滿 200 ticks 起自動重試（「SEALED 重試」的 INFO），最後目的地確定、只配置一個宇宙。重試的次數有界
     * （退避每次封存加倍，這一案至多兩次）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_s11_sealed_retries_by_itself_after_the_backoff", tickLimit = 1500)
    public void m5_universe_s11_sealed_retries_by_itself_after_the_backoff(TestContext context) {
        begin(context, "m5_universe_s11_sealed_retries_by_itself_after_the_backoff");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture; var p = origin.player();
        origin.whenRegistered((registered, chamber) -> {
            var dormant = origin.own(origin.receipt(chamber, Map.of(p.getUuid(), true), true));
            var sid = dormant.sessionUuid();
            M5GameTestSupport.installCheckedReadFault(context, UniverseAllocationLedger.FILE_NAME, 0, 1, hooks);
            var witness = new LinkedHashMap<String, Boolean>();
            at(context, registered + 1, hooks, () -> moveInside(p, frame));
            // RESOLVE 在 registered+2 的 END_SERVER_TICK：寫 allocation entry 時讀回失敗，封存。
            at(context, registered + 3, hooks, () -> {
                int sealedAt = server.getTicks() - 1;
                var stood = p.getPos();
                witness.put("sealedAllocationIo", sealedWith(journal, sid, SealedReason.ALLOCATION_IO_FAILED));
                M9PrepareTimeoutSupport.afterCollapse(context, hooks, sealedAt + 199, "退避期內", () -> witness.put("notRetriedWithinTheBackoff",
                        sealedWith(journal, sid, SealedReason.ALLOCATION_IO_FAILED) && M9PrepareTimeoutSupport.infos(capture, sid, "SEALED 重試") == 0
                                && ChamberOccupantService.contains(ChamberGeometry.interiorBox(frame), p.getBoundingBox())), () -> { });
                M9PrepareTimeoutSupport.afterCollapse(context, hooks, sealedAt + 200, "退避期滿", () -> witness.put("retriedByItselfWhenTheBackoffEnded",
                        M9PrepareTimeoutSupport.infos(capture, sid, "SEALED 重試") == 1 && p.getPos().equals(stood)), () -> whenTicks(context, (int) context.getTick(), 700,
                        () -> M9PrepareTimeoutSupport.infos(capture, sid, "目的地已確定") == 1, resolved -> {
                            int retries = M9PrepareTimeoutSupport.infos(capture, sid, "SEALED 重試");
                            witness.put("resolvedWithoutReentryAndBoundedRetries", p.getPos().equals(stood) && retries >= 1 && retries <= 2);
                            witness.put("oneUniverse", M5UniverseSupport.allocationEntries(server, UniverseAllocationLedger.deriveUniverseId(
                                    ((dev.quantumchamber.candidate.QuantumCandidate.New) dormant.selectedCandidate().orElseThrow()).intent().allocationToken())) == 1);
                            LOGGER.info("S11_SEALED_AUTO_RETRY sealedAt={} resolved={} retries={} witness={}", sealedAt, resolved, retries, witness);
                            releaseThenComplete(context, hooks, witness, "可重試的 SEALED 自動重試（S11）：" + witness, 20, () -> true);
                        }, () -> "S11_FIXTURE：自動重試之後目的地沒有確定：record=" + M5GameTestSupport.state(journal, sid) + " retries="
                                + M9PrepareTimeoutSupport.infos(capture, sid, "SEALED 重試"), hooks));
            });
        });
    }
}
