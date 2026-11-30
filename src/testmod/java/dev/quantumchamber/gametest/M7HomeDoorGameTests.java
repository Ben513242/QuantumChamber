package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Close;
import dev.quantumchamber.persistence.HomeSessionRecord.CloseReason;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.ParticipantClosed;
import dev.quantumchamber.persistence.HomeSessionRecord.Phase;
import dev.quantumchamber.persistence.HomeSessionRecord.RootReason;
import dev.quantumchamber.persistence.HomeSessionRecord.Seal;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.transfer.SessionTransferService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.Vec3d;
import org.apache.logging.log4j.Level;

/**
 * M7 T6-4（B 門攔截；T6 設計稿第 3、4 節、13 節 T6-4；plan :557–:571；spec v1.6 B）的同 JVM 驗證。M7 GameTest 第 6 段 {@code HomeDoor}（使用者 2026-11-30 選「T6-4 起新案放第 6 段」；
 * 段名與類別名是 controller 的決定）；T6-5、T6-6 的新案也放這個類別。batch 一律 {@code m7_home_door_<案>_windows}（Ubuntu 不選到）。
 * <ul>
 * <li>fixture 多數是 {@code M7HomePassageGameTests.Dormant}（{@code M7HomeClosureGameTests.Projection} 加正式 journal 入口造出的 DORMANT，參與者真的走進 B 觸發）；
 *     {@link #home_b_door_passes_outside_owned_window} 用 T5 的 {@code HomeEntry} 正式入場，涵蓋走廊期間與返還中。</li>
 * <li>開關 B 門一律走真實 bulkhead 的 {@code onUse}（{@code QuantumBulkheadBlock.onUse} → {@code WorldChamberDoorAdapter.toggle} → {@code ChamberCollapsePort} 的攔截）。</li>
 * <li>非參與者是另一個連線中的假玩家（{@link ConnectedGameTestPlayer}），actionbar 由它的 channel 讀回（{@code chamber_busy} 的 translatable key）。</li>
 * <li>每個依鉤子推進的案，在負向斷言（門照一般門、不攔截、沒有結案）的窗口前後都斷言 HomePassage 對這個 SID 持續推進（I-5、R3-M1）。</li>
 * </ul>
 */
public final class M7HomeDoorGameTests implements FabricGameTest {
    private static final String BUSY = "message.quantumchamber.m7.chamber_busy";
    private static final String MARKER = "QUANTUMCHAMBER_COLLAPSE";

    /**
     * plan :565（設計稿 13 節 T6-4 mutation「HOME_CHECK_WAIT 判成期間外」）：延遲 FULL 讓第一張 A 準備票逾時，HomePassage 進 HOME_CHECK_WAIT（仍擁有 B 門、sealed 量子膜）。
     * 參與者在 B 艙內以真實 bulkhead 關門：checked PARTICIPANT_CLOSED（Phase PREPARE、actor 是他）、DoorGoal CLOSE_IF_CLEAR_ELSE_OPEN（門口淨空 → 關門）、收據與移除，A 準備票沒有殘留。
     * RED：{@code CHECK_WAIT_PARTICIPANT_NOT_CLOSED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_participant_cancels_during_check_wait_windows", tickLimit = 900)
    public void home_b_door_participant_cancels_during_check_wait(TestContext c) {
        var d = new M7HomePassageGameTests.Dormant(c, 82);
        d.guard(() -> {
            var label = "home_b_door_participant_cancels_during_check_wait";
            var capture = capture(d.hooks);
            M7HomePassageGameTests.blockRootFull(d.sid, 1, d.hooks);
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/acquired", 40, () -> tickets(d) > 0, d.step(() ->
                    M7HomeClosureGameTests.until(c, label + "/check-wait", 230, () -> {
                        M7HomePassageGameTests.requireNoReady(d, "READY_WITHOUT_ROOT_FULL：被擋的票沒有 FULL 時不得 READY");
                        return tickets(d) == 0;
                    }, d.step(() -> d.nextTick(() -> {
                        c.assertTrue(!capture.marked(Level.INFO, MARKER, "HOME_CHECK_WAIT", d.sid.toString()).isEmpty() && sealedDoor(d) && collapsing(d),
                                "前提：HOME_CHECK_WAIT，仍擁有 B 門（sealed 量子膜）：door=" + door(d) + " row=" + d.row());
                        var actor = d.player();
                        c.assertTrue(actor.getServerWorld() == d.p.b, "前提：參與者在 exact B");
                        var result = use(d.p.b, d.p.frame, actor);
                        requireParticipantClosed(c, d, result, actor, Phase.PREPARE, label, "CHECK_WAIT_PARTICIPANT_NOT_CLOSED", () -> {
                            c.assertTrue(doorIs(d, ChamberDoorService.DoorState.CLOSED), "CHECK_WAIT_CLOSE_DOOR_GOAL：門口淨空時 CLOSE_IF_CLEAR_ELSE_OPEN 是關門：door=" + door(d));
                            c.assertTrue(tickets(d) == 0, "CHECK_WAIT_CLOSE_ROOT_TICKET_LEAKED：結案之後沒有 A 準備票");
                            d.closeOut(label, d::finish);
                        });
                    })), d.step(() -> { throw new GameTestException("LATE_FULL_TICKET_NOT_RELEASED_AT_200：被擋的第一張票沒有在租期到時釋放：refs=" + tickets(d)); }))),
                    d.step(() -> { throw new GameTestException("PREPARE_TICKET_NOT_ACQUIRED：DORMANT 續行之後 PREPARE 沒有取 A 準備票：row=" + d.row()); })));
        });
    }

    /**
     * plan :565（含設計稿 5.4 X4；mutation「跳過 HOME 查找」「參與者改以人在艙內判定」）：
     * <ol>
     * <li>第一趟 PREPARE（延遲 FULL 擋住，A 預載中、sealed 量子膜）：參與者站在 B 艙外（同一個 B world、門外兩格）以真實 bulkhead 關門 → PARTICIPANT_CLOSED（Phase PREPARE）、
     *     門口淨空時關門、收據，A 準備票隨收尾釋放（X4）。</li>
     * <li>第二趟（同一座艙的新 SID）PASSAGE（READY、passable 量子膜）：門口放 armor stand，參與者在 B 艙內關門 → PARTICIPANT_CLOSED（Phase PASSAGE）、DoorGoal 防夾（門口有 entity
     *     → 一般開門）、收據、A 準備票釋放。</li>
     * </ol>
     * RED：{@code PREPARE_PARTICIPANT_OUTSIDE_NOT_CLOSED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_participant_cancels_during_prepare_and_passage_windows", tickLimit = 1200)
    public void home_b_door_participant_cancels_during_prepare_and_passage(TestContext c) {
        var d = new M7HomePassageGameTests.Dormant(c, 83);
        d.guard(() -> {
            var label = "home_b_door_participant_cancels_during_prepare_and_passage";
            M7HomePassageGameTests.blockRootFull(d.sid, 1, d.hooks);
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/prepare", 40, () -> tickets(d) > 0 && sealedDoor(d), d.step(() -> {
                M7HomePassageGameTests.requireNoReady(d, "前提：延遲 FULL 讓 PREPARE 維持");
                var actor = d.player();
                // 參與者走出 B 艙、站在同一個 B world 的門外兩格（不在門口 25 格內，膜規則照樣是 sealed），在同一個 callback 內關門。
                move(c, actor, d.p.f.players.getFirst(), d.p.b, frontOf(d.p.frame), "參與者原生移動到 B 艙外（門外兩格）");
                c.assertTrue(actor.getServerWorld() == d.p.b && !inside(d.p.frame, actor) && sealedDoor(d), "前提：參與者在 exact B、不在艙內，門仍是 sealed：door=" + door(d));
                var result = use(d.p.b, d.p.frame, actor);
                move(c, actor, d.p.f.players.getFirst(), c.getWorld(), Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(d.p.frame, 2, 1, 3)), "參與者回到 A");
                requireParticipantClosed(c, d, result, actor, Phase.PREPARE, label + "/prepare", "PREPARE_PARTICIPANT_OUTSIDE_NOT_CLOSED", () -> {
                    c.assertTrue(doorIs(d, ChamberDoorService.DoorState.CLOSED), "PREPARE_CLOSE_DOOR_GOAL：門口淨空時關門：door=" + door(d));
                    c.assertTrue(tickets(d) == 0, "X4_ROOT_TICKET_NOT_RELEASED：PREPARE 中參與者關門之後 A 準備票隨收尾釋放：refs=" + tickets(d));
                    d.closeOut(label + "/first", () -> {
                        var second = new M7HomePassageGameTests.Dormant(d, 84);
                        second.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/passable", 60, () -> M7HomePassageGameTests.ready(second.row(), second.journal, second.sid)
                                && doorIs(second, ChamberDoorService.DoorState.passable(second.p.frame.outwardFacing())), second.step(() -> {
                            var stand = new ArmorStandEntity(EntityType.ARMOR_STAND, second.p.b);
                            stand.setNoGravity(true);
                            var spot = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(second.p.frame, 3, 2, 0));
                            stand.refreshPositionAndAngles(spot.x, spot.y, spot.z, 0, 0);
                            c.assertTrue(second.p.b.spawnEntity(stand), "fixture：門口放一個 armor stand");
                            second.hooks.add(stand::discard);
                            var player = second.player();
                            c.assertTrue(player.getServerWorld() == second.p.b && inside(second.p.frame, player), "前提：參與者在 B 艙內");
                            var closed = use(second.p.b, second.p.frame, player);
                            requireParticipantClosed(c, second, closed, player, Phase.PASSAGE, label + "/passage", "PASSAGE_PARTICIPANT_NOT_CLOSED", () -> {
                                c.assertTrue(doorIs(second, ChamberDoorService.DoorState.OPEN), "PASSAGE_CLOSE_TRAPS_DOORWAY：門口有 entity 時 CLOSE_IF_CLEAR_ELSE_OPEN 是一般開門（防夾）：door="
                                        + door(second));
                                c.assertTrue(tickets(second) == 0, "PASSAGE_CLOSE_ROOT_TICKET_LEAKED：通道中參與者關門之後 A 準備票釋放：refs=" + tickets(second));
                                stand.discard();
                                second.closeOut(label + "/second", second::finish);
                            });
                        }), second.step(() -> { throw new GameTestException("SECOND_TRIP_NOT_READY：第二趟沒有 READY：row=" + second.row() + " door=" + door(second)); })));
                    });
                });
            }), d.step(() -> { throw new GameTestException("PREPARE_NOT_OWNED：PREPARE 沒有取 A 準備票或套上 sealed 量子膜：row=" + d.row() + " door=" + door(d)); })));
        });
    }

    /**
     * plan :566（mutation「B 艙內非參與者改為開門」「非參與者拒絕時不送 chamber_busy」）：PREPARE 擁有 B 門的期間（延遲 FULL 擋住、sealed 量子膜）：
     * <ol>
     * <li>非參與者在 B 艙外按門 → 拒絕、門不變（sealed）、actionbar {@code chamber_busy}；</li>
     * <li>他進到 B 艙內、在同一個 callback（門仍是 sealed）按門 → 拒絕、門不變、{@code chamber_busy}（B 不提供原艙門的「艙內非參與者開門讓他離開」，v1.6 B）；</li>
     * <li>下一個 tick 膜規則把門改為一般開門，他再按 → 仍拒絕、門不變（一般開門）、{@code chamber_busy}。</li>
     * </ol>
     * 列一直是 COLLAPSING、沒有結案，HomePassage 持續推進。RED：{@code NON_PARTICIPANT_NOT_REFUSED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_refuses_non_participants_while_owned_windows", tickLimit = 600)
    public void home_b_door_refuses_non_participants_while_owned(TestContext c) {
        var d = new M7HomePassageGameTests.Dormant(c, 85);
        d.guard(() -> {
            var label = "home_b_door_refuses_non_participants_while_owned";
            M7HomePassageGameTests.blockRootFull(d.sid, 1, d.hooks);
            var outsider = outsider(c, d.hooks);
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/prepare", 40, () -> tickets(d) > 0 && sealedDoor(d), d.step(() -> {
                var start = d.counts();
                var visitor = outsider.player();
                move(c, visitor, outsider, d.p.b, frontOf(d.p.frame), "非參與者原生移動到 B 艙外（門外兩格）");
                requireRefused(c, d.p.b, d.p.frame, outsider, true, "NON_PARTICIPANT_NOT_REFUSED：擁有期間內 B 艙外的非參與者按門要拒絕、門不變、顯示 chamber_busy");
                move(c, visitor, outsider, d.p.b, insideB(d.p.frame), "非參與者原生移動進 B 艙內");
                c.assertTrue(sealedDoor(d), "前提：同一個 callback 內門仍是 sealed：door=" + door(d));
                requireRefused(c, d.p.b, d.p.frame, outsider, true, "INSIDER_NON_PARTICIPANT_OPENED：B 艙內的非參與者按門也要拒絕、門不變（不提供原艙門的開門讓他離開）");
                d.nextTick(() -> {
                    c.assertTrue(doorIs(d, ChamberDoorService.DoorState.OPEN), "前提：B 艙內有非參與者時，膜規則把門改為一般開門：door=" + door(d));
                    requireRefused(c, d.p.b, d.p.frame, outsider, true, "INSIDER_NON_PARTICIPANT_OPENED：門已是一般開門時艙內的非參與者按門仍拒絕、門不變");
                    c.assertTrue(collapsing(d) && d.row().home().closeIntent() instanceof None, "非參與者按門不結案：row=" + d.row());
                    d.requireAdvanced(start, "非參與者被拒的窗口");
                    move(c, visitor, outsider, c.getWorld(), frontOf(d.p.frame), "非參與者離開 B");
                    d.closeOut(label, d::finish);
                });
            }), d.step(() -> { throw new GameTestException("PREPARE_NOT_OWNED：PREPARE 沒有取 A 準備票或套上 sealed 量子膜：row=" + d.row() + " door=" + door(d)); })));
        });
    }

    /**
     * plan :567（mutation「B 斷電等待判成期間內」「玩家用門不取消 SEALED 待關門」）：真入場（{@code HomeEntry}）的一趟，擁有期間外的 B 門都照一般門（PASS）：
     * <ol>
     * <li>走廊期間（SUPERPOSITION）：非參與者按 B 門兩次，照一般門切換、沒有 chamber_busy；</li>
     * <li>返還中（COLLAPSING、還沒清理）：同上；這時切斷 B 的供電；</li>
     * <li>B 斷電等待（清理完成、閘門不成立的 WAITING）：參與者與非參與者按門都照一般門、不結案；</li>
     * <li>恢復供電、參與者走出再走進 → PREPARE（延遲 FULL 擋住）：期間內非參與者被拒（對照）；</li>
     * <li>SEALED（含「用門取消待關門」）：非參與者在艙內讓門維持一般開門，B 門一格暫時換成石頭，列 checked 進入 SEALED(AUTHORITY_UNREADABLE)。HomePassage 的進入 SEALED 關門因
     *     門板不完整（DOOR_INCOMPLETE）而退避、待套用（WARN 字句是「回程的 B 門」，D4）；放回門板之後，非參與者照一般方式開關門兩次 → 取消待套用的關門，退避期滿之後門仍是他留下的一般開門；</li>
     * <li>CLOSE 收尾中（原艙停止 checked latch、回程終局 owner 凍結 CLOSE，checked 移除受控失敗、退避中）：參與者與非參與者按門都照一般門；解除故障之後收尾移除。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_passes_outside_owned_window_windows", tickLimit = 2400)
    public void home_b_door_passes_outside_owned_window(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            e.requireStarted();
            var label = "home_b_door_passes_outside_owned_window";
            var capture = capture(hooks);
            var outsider = outsider(c, hooks);
            var visitor = outsider.player();
            var power = e.frame.controllerPos().offset(e.frame.outwardFacing());
            hooks.add(() -> ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3)));
            e.awaitSuperposition(label, row -> {
                var sid = row.sessionUuid();
                var player = e.player(0);
                M7HomePassageGameTests.enableHomePassage(sid, hooks);
                M7HomePassageGameTests.blockRootFull(sid, 1, hooks);
                var corridor = M7HomePassageGameTests.counts(sid);
                move(c, visitor, outsider, e.b, frontOf(e.frame), "非參與者原生移動到 B 艙外");
                requirePasses(c, e.b, e.frame, outsider, "CORRIDOR_DOOR_INTERCEPTED：走廊期間 B 門照一般門");
                requirePasses(c, e.b, e.frame, outsider, "CORRIDOR_DOOR_INTERCEPTED：走廊期間 B 門照一般門（第二次）");
                move(c, visitor, outsider, e.a, frontOf(e.frame), "非參與者回到 A");
                e.walkHome(sid, player, 11.5);
                M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, player, M7HomeSelectGameTests.doorCell(e, sid)));
                M7HomeClosureGameTests.until(c, label + "/returning", 300, () -> M7HomePassageGameTests.collapsing(e.homeRow(), e.journal, sid)
                        && !M7HomePassageGameTests.settledRow(e.homeRow()), e.step(() -> {
                    M7HomePassageGameTests.requireAdvanced(c, sid, corridor, "走廊期間");
                    move(c, visitor, outsider, e.b, frontOf(e.frame), "非參與者原生移動到 B 艙外");
                    requirePasses(c, e.b, e.frame, outsider, "RETURNING_DOOR_INTERCEPTED：返還中 B 門照一般門");
                    requirePasses(c, e.b, e.frame, outsider, "RETURNING_DOOR_INTERCEPTED：返還中 B 門照一般門（第二次）");
                    move(c, visitor, outsider, e.a, frontOf(e.frame), "非參與者回到 A");
                    // 清理完成之前切斷 B 的供電：清理之後 PREPARE 的閘門不成立，直接進 WAITING（B 斷電等待，不經 PREPARE）。
                    ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(power, Blocks.AIR.getDefaultState(), 3));
                    c.assertTrue(!e.b.isReceivingRedstonePower(e.frame.controllerPos()), "前提：B 已斷電");
                    M7HomeClosureGameTests.until(c, label + "/cleaned", 900, () -> M7HomePassageGameTests.cleanedCollapsing(e.homeRow(), e.journal, e.pages, sid), e.step(() -> {
                        var waiting = M7HomePassageGameTests.counts(sid);
                        e.hold(3, () -> {
                            if (M7HomePassageGameTests.rootTickets(e.server, sid) != 0) throw new GameTestException("WAITING_TOOK_ROOT_TICKET：B 斷電等待時不取 A 準備票");
                        }, () -> {
                            M7HomePassageGameTests.requireAdvanced(c, sid, waiting, "B 斷電等待");
                            c.assertTrue(e.inB(player), "前提：參與者已返還到 B 艙內");
                            requirePasses(c, e.b, e.frame, e.f.players.getFirst(), "WAITING_PARTICIPANT_INTERCEPTED：B 斷電等待時參與者按門照一般門、不結案");
                            c.assertTrue(e.homeRow() != null && e.homeRow().state() == SessionState.COLLAPSING && e.homeRow().home().closeIntent() instanceof None,
                                    "WAITING_PARTICIPANT_INTERCEPTED：B 斷電等待時參與者按門不結案：row=" + e.homeRow());
                            move(c, visitor, outsider, e.b, frontOf(e.frame), "非參與者原生移動到 B 艙外");
                            requirePasses(c, e.b, e.frame, outsider, "WAITING_OUTSIDER_INTERCEPTED：B 斷電等待時非參與者按門照一般門");
                            requireNoBusy(c, outsider, "WAITING_OUTSIDER_BUSY：期間外不顯示 chamber_busy");
                            move(c, visitor, outsider, e.a, frontOf(e.frame), "非參與者回到 A");
                            ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3));
                            M7HomePassageGameTests.moveLive(e, 0, e.a, M7HomePassageGameTests.OUTSIDE_A, "恢復供電：參與者走出 B（到 A 艙外）");
                            e.nextTick(() -> {
                                M7HomePassageGameTests.moveLive(e, 0, e.b, M7HomePassageGameTests.INSIDE_B, "參與者走回 B 艙內");
                                var sealedState = ChamberDoorService.DoorState.sealed(e.frame.outwardFacing());
                                M7HomeClosureGameTests.until(c, label + "/prepare", 40, () -> M7HomePassageGameTests.rootTickets(e.server, sid) > 0
                                        && M7HomePassageGameTests.doorIs(e.b, e.frame, sealedState), e.step(() -> {
                                    move(c, visitor, outsider, e.b, insideB(e.frame), "非參與者原生移動進 B 艙內");
                                    requireRefused(c, e.b, e.frame, outsider, true, "PREPARE_OUTSIDER_NOT_REFUSED：恢復之後的 PREPARE 期間非參與者按門被拒（對照）");
                                    e.nextTick(() -> sealedSubScenario(c, e, sid, label, capture, outsider));
                                }), e.step(() -> { throw new GameTestException("WAITING_NOT_RESUMED：恢復供電、走出再走進之後沒有回到 PREPARE：row=" + e.homeRow() + " door="
                                        + M7HomePassageGameTests.door(e.b, e.frame)); }));
                            });
                        });
                    }), e.step(() -> { throw new GameTestException("COLLAPSING_NOT_CLEANED：live 提交之後返還與清理沒有完成：row=" + e.homeRow()); }));
                }), e.step(() -> { throw new GameTestException("HOME_LIVE_NOT_COMMITTED：選門之後沒有返還中的 COLLAPSING：row=" + e.homeRow()); }));
            });
        });
    }

    /** {@link #home_b_door_passes_outside_owned_window} 的第 5、6 步（SEALED 的待套用關門被玩家用門取消；CLOSE 收尾中照一般門）。非參與者在 B 艙內，門是一般開門。 */
    private static void sealedSubScenario(TestContext c, M7HomeCorridorGameTests.HomeEntry e, UUID sid, String label, LogCapture capture, ConnectedGameTestPlayer outsider) {
        c.assertTrue(M7HomePassageGameTests.doorIs(e.b, e.frame, ChamberDoorService.DoorState.OPEN), "前提：B 艙內有非參與者，PREPARE 的門是一般開門：door="
                + M7HomePassageGameTests.door(e.b, e.frame));
        var corner = ChamberGeometry.localToWorld(e.frame, 1, 1, 0);
        var cornerState = e.b.getBlockState(corner);
        ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(corner, Blocks.STONE.getDefaultState(), 3));
        e.hooks.add(() -> { if (!e.b.getBlockState(corner).equals(cornerState)) ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(corner, cornerState, 3)); });
        var row = e.homeRow();
        var h = row.home();
        var sealed = new HomeSessionRecord(sid, row.chamberUuid(), row.rootAnchor(), row.entryEndpoint(), row.participants(), row.spaceLeases(), SessionState.SEALED,
                new Home(h.selection(), h.committedAtGameTime(), -1, -1, List.of(), List.of(), Optional.empty(), -1, new None(), Optional.of(Seal.AUTHORITY_UNREADABLE)));
        c.assertTrue(e.pages.exclusiveOperation(sid, () -> e.journal.commitHomeRollForward(e.server, row, sealed)).committed(), "fixture：列 checked 進入 SEALED(AUTHORITY_UNREADABLE)");
        e.nextTick(() -> {
            ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(corner, cornerState, 3));
            c.assertTrue(!capture.marked(Level.INFO, MARKER, "回程進入 SEALED", sid.toString()).isEmpty()
                    && !capture.marked(Level.WARN, MARKER, "回程的 B 門", "進入 SEALED", sid.toString()).isEmpty(),
                    "SEALED_CLOSE_NOT_PENDING（前提）：HomePassage 進入 SEALED 的關門因門板不完整而待套用（WARN 字句是回程的 B 門）：infos="
                            + capture.marked(Level.INFO, MARKER, sid.toString()).size());
            c.assertTrue(M7HomePassageGameTests.doorIs(e.b, e.frame, ChamberDoorService.DoorState.OPEN), "前提：待套用的關門還沒套上，門仍是一般開門：door="
                    + M7HomePassageGameTests.door(e.b, e.frame));
            requirePasses(c, e.b, e.frame, outsider, "SEALED_DOOR_INTERCEPTED：SEALED 的 B 門照一般門（關上）");
            requirePasses(c, e.b, e.frame, outsider, "SEALED_DOOR_INTERCEPTED：SEALED 的 B 門照一般門（再打開）");
            requireNoBusy(c, outsider, "SEALED_OUTSIDER_BUSY：期間外不顯示 chamber_busy");
            var held = M7HomePassageGameTests.counts(sid);
            e.hold(215, () -> {
                if (!M7HomePassageGameTests.doorIs(e.b, e.frame, ChamberDoorService.DoorState.OPEN))
                    throw new GameTestException("SEALED_CLOSE_NOT_CANCELLED：玩家照一般方式用門之後，待套用的關門不得把他留下的一般開門關回去：door=" + M7HomePassageGameTests.door(e.b, e.frame));
            }, () -> {
                M7HomePassageGameTests.requireAdvanced(c, sid, held, "SEALED 的退避期");
                c.assertTrue(capture.marked(Level.INFO, MARKER, "取消還沒套用的關門", sid.toString()).size() == 1,
                        "SEALED_CLOSE_NOT_CANCELLED：玩家用門時記一則取消待套用關門的 INFO");
                closeSubScenario(c, e, sid, label, outsider);
            });
        });
    }

    /** 第 6 步：CLOSE 收尾中（checked 移除受控失敗、回程終局 owner 退避）參與者與非參與者按門都照一般門；解除故障之後收尾移除。 */
    private static void closeSubScenario(TestContext c, M7HomeCorridorGameTests.HomeEntry e, UUID sid, String label, ConnectedGameTestPlayer outsider) {
        var fault = new M5GameTestSupport.FlushFault(e.server, "T6-4 GameTest 受控：回程熱列的 checked 移除寫出失敗", Integer.MAX_VALUE,
                state -> state.allFlushedSessions().containsKey(sid) && !state.allSessions().containsKey(sid));
        M5GameTestSupport.installFlushProbe(c, fault, e.hooks);
        var row = e.homeRow();
        var stopped = M7HomeClosureGameTests.withStop(row, RootReason.ROOT_DISABLED, e.server.getOverworld().getTime());
        c.assertTrue(e.pages.exclusiveOperation(sid, () -> e.journal.commitHomeRollForward(e.server, row, stopped)).committed(), "fixture：原艙停止 checked latch");
        e.nextTick(() -> {
            var closing = e.homeRow();
            c.assertTrue(closing != null && closing.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ROOT_DISABLED && fault.failures() >= 1,
                    "前提：回程終局 owner 已凍結 CLOSE，checked 移除受控失敗、列仍在：row=" + closing + " failures=" + fault.failures());
            requirePasses(c, e.b, e.frame, e.f.players.getFirst(), "CLOSING_PARTICIPANT_INTERCEPTED：CLOSE 收尾中參與者按門照一般門");
            requirePasses(c, e.b, e.frame, outsider, "CLOSING_OUTSIDER_INTERCEPTED：CLOSE 收尾中非參與者按門照一般門");
            requireNoBusy(c, outsider, "CLOSING_OUTSIDER_BUSY：期間外不顯示 chamber_busy");
            fault.disarm();
            move(c, outsider.player(), outsider, e.a, frontOf(e.frame), "非參與者回到 A");
            M7HomeClosureGameTests.until(c, label + "/closed", 300, () -> e.homeRow() == null
                    && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(e.server, e.chamber), e.step(e::finish),
                    e.step(() -> { throw new GameTestException("CLOSING_ROW_NOT_REMOVED：解除故障之後回程終局 owner 沒有收尾移除：row=" + e.homeRow()); }));
        });
    }

    /**
     * plan :568（mutation「攔截包進同 SID guard」）：PASSAGE（READY、passable 量子膜）時參與者以真實 bulkhead 關門。攔截不持同 SID 的 session operation guard：回程終局 owner
     * 的 {@code onParticipantClose} 自己取 guard、checked PARTICIPANT_CLOSED（Phase PASSAGE）並收尾，沒有「同一 session 已有進行中的操作」的拒絕 WARN；凍結 CLOSE 的寫出在 guard 內。
     * 之前的子情境（mutation「journal 不健康仍攔截」的殺手；設計稿指定的 JUnit 看不到 {@code door} 的健康檢查，見 T6-4 報告）：同一個擁有期間內 journal 暫時不健康時，參與者按門照一般門、
     * 不結案。RED：{@code INTERCEPTION_PARTICIPANT_NOT_CLOSED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_interception_runs_outside_sid_guard_windows", tickLimit = 600)
    public void home_b_door_interception_runs_outside_sid_guard(TestContext c) {
        var d = new M7HomePassageGameTests.Dormant(c, 86);
        d.guard(() -> {
            var label = "home_b_door_interception_runs_outside_sid_guard";
            var capture = capture(d.hooks);
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/passable", 60, () -> M7HomePassageGameTests.ready(d.row(), d.journal, d.sid)
                    && doorIs(d, ChamberDoorService.DoorState.passable(d.p.frame.outwardFacing())), d.step(() -> {
                var actor = d.player();
                c.assertTrue(!d.pages.operationInProgress(d.sid) && inside(d.p.frame, actor), "前提：沒有進行中的操作，參與者在 B 艙內");
                // 子情境（13 節 T6-4 mutation「journal 不健康仍攔截」；plan :557「journal 不健康 PASS」）：擁有期間內 journal 暫時不健康（testmod 反射設 loadError，同一個 callback
                // 內還原）時，攔截照一般門：參與者按門照一般門切換、不結案。
                var ready = d.row();
                var original = M4CandidateTestAccess.get(d.journal, "loadError");
                M4CandidateTestAccess.set(d.journal, "loadError", "M7_T64_JOURNAL_UNHEALTHY：testmod 讓 journal 暫時不健康");
                try {
                    requirePasses(c, d.p.b, d.p.frame, d.p.f.players.getFirst(), "JOURNAL_UNHEALTHY_INTERCEPTED：journal 不健康時 B 門照一般門");
                } finally {
                    M4CandidateTestAccess.set(d.journal, "loadError", original);
                }
                c.assertTrue(ready.equals(d.row()) && ready.equals(d.journal.allSessions().get(d.sid)), "JOURNAL_UNHEALTHY_INTERCEPTED：journal 不健康時不結案、列不變：row=" + d.row());
                var result = use(d.p.b, d.p.frame, actor);
                c.assertTrue(capture.matching(Level.WARN, "同一 session 已有進行中的操作", d.sid.toString()).isEmpty(),
                        "GUARD_HELD_DURING_INTERCEPTION：攔截不得持有同 SID 的 session operation guard（回程終局 owner 會以「同一 session 已有進行中的操作」拒絕）");
                requireParticipantClosed(c, d, result, actor, Phase.PASSAGE, label, "INTERCEPTION_PARTICIPANT_NOT_CLOSED", () -> {
                    c.assertTrue(d.writes.kinds().contains("close guard=true") && !d.pages.operationInProgress(d.sid),
                            "凍結 CLOSE 的寫出在回程終局 owner 自己取的 guard 內，之後 guard 已釋放：" + d.writes.kinds());
                    d.closeOut(label, d::finish);
                });
            }), d.step(() -> { throw new GameTestException("PASSAGE_NOT_READY：沒有 READY 或 passable 量子膜：row=" + d.row() + " door=" + door(d)); })));
        });
    }

    /**
     * plan :569（mutation「退避期間停掉膜規則」）：延遲 FULL 讓第一張 A 準備票逾時，HomePassage 進 HOME_CHECK_WAIT（sealed 量子膜）。把非參與者原生傳進 sealed 的 B 艙內：
     * 下一個 tick 膜規則把門改為一般開門（退避本身不放開膜，也不停止每 tick 的判斷）；他按門仍被拒、門不變、{@code chamber_busy}。他離開之後門回到 sealed。
     * RED：{@code CHECK_WAIT_OUTSIDER_NOT_REFUSED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_check_wait_outsider_teleported_in_gets_open_door_windows", tickLimit = 900)
    public void home_b_check_wait_outsider_teleported_in_gets_open_door(TestContext c) {
        var d = new M7HomePassageGameTests.Dormant(c, 87);
        d.guard(() -> {
            var label = "home_b_check_wait_outsider_teleported_in_gets_open_door";
            var capture = capture(d.hooks);
            M7HomePassageGameTests.blockRootFull(d.sid, 1, d.hooks);
            var outsider = outsider(c, d.hooks);
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/acquired", 40, () -> tickets(d) > 0, d.step(() ->
                    M7HomeClosureGameTests.until(c, label + "/check-wait", 230, () -> {
                        M7HomePassageGameTests.requireNoReady(d, "READY_WITHOUT_ROOT_FULL：被擋的票沒有 FULL 時不得 READY");
                        return tickets(d) == 0;
                    }, d.step(() -> d.nextTick(() -> {
                        c.assertTrue(!capture.marked(Level.INFO, MARKER, "HOME_CHECK_WAIT", d.sid.toString()).isEmpty() && sealedDoor(d),
                                "前提：HOME_CHECK_WAIT，sealed 量子膜：door=" + door(d));
                        var start = d.counts();
                        move(c, outsider.player(), outsider, d.p.b, insideB(d.p.frame), "非參與者原生傳進 sealed 的 B 艙內");
                        d.nextTick(() -> {
                            c.assertTrue(doorIs(d, ChamberDoorService.DoorState.OPEN), "CHECK_WAIT_MEMBRANE_STOPPED：HOME_CHECK_WAIT 期間膜規則照常，艙內有非參與者的下一個 tick 門改一般開門：door="
                                    + door(d));
                            requireRefused(c, d.p.b, d.p.frame, outsider, true, "CHECK_WAIT_OUTSIDER_NOT_REFUSED：HOME_CHECK_WAIT 期間艙內的非參與者按門仍被拒、門不變、chamber_busy");
                            d.requireAdvanced(start, "HOME_CHECK_WAIT 中非參與者進艙");
                            move(c, outsider.player(), outsider, c.getWorld(), frontOf(d.p.frame), "非參與者離開 B");
                            M7HomeClosureGameTests.until(c, label + "/resealed", 10, () -> sealedDoor(d), d.step(() -> d.closeOut(label, d::finish)),
                                    d.step(() -> { throw new GameTestException("CHECK_WAIT_MEMBRANE_NOT_RESEALED：非參與者離開之後沒有回到 sealed：door=" + door(d)); }));
                        });
                    })), d.step(() -> { throw new GameTestException("LATE_FULL_TICKET_NOT_RELEASED_AT_200：被擋的第一張票沒有在租期到時釋放：refs=" + tickets(d)); }))),
                    d.step(() -> { throw new GameTestException("PREPARE_TICKET_NOT_ACQUIRED：DORMANT 續行之後 PREPARE 沒有取 A 準備票：row=" + d.row()); })));
        });
    }

    /**
     * plan :570（mutation「暫停時仍擁有門」；併入 T6-3 品質 M-1／規格 M-2：READY 退避期間不擁有門）：
     * <ol>
     * <li>READY 提交被拒（testmod 讓第一次 COLLAPSING→PASSAGE_READY 的寫出失敗）→ READY_PAUSED：B 門交還一般開門；參與者與非參與者按門都照一般門、不結案、沒有 chamber_busy。</li>
     * <li>退避期內 B 斷電（退回 WAITING）再恢復供電、參與者走出再走進（重新進 PREPARE，但仍在退避期內）：門仍不被擁有（M-1：比照 M5 依時間判斷，不因 leavePrepare 清掉）。</li>
     * <li>退避期滿：恢復、READY（第二次提交成功）。隔離（收斂受控失敗而維持）：passable 交還一般開門，參與者與非參與者按門照一般門；解除隔離之後重新擁有（非參與者被拒）。</li>
     * <li>roll-forward 尚未確認（原艙停止的 roll-forward 寫出受控失敗）：參與者與非參與者按門都拒絕、門不變、沒有 chamber_busy；解除之後收斂、收尾。</li>
     * </ol>
     * SEALED 寫入被拒的暫停由 T6-6 起才有（封存寫入屬 T6-6），本案不含。RED：{@code QUARANTINE_RESUMED_NOT_OWNED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_prepare_pause_releases_door_and_passes_windows", tickLimit = 1800)
    public void home_b_prepare_pause_releases_door_and_passes(TestContext c) {
        var d = new M7HomePassageGameTests.Dormant(c, 88);
        d.guard(() -> {
            var label = "home_b_prepare_pause_releases_door_and_passes";
            var capture = capture(d.hooks);
            var outsider = outsider(c, d.hooks);
            var participant = d.p.f.players.getFirst();
            var power = d.p.frame.controllerPos().offset(d.p.frame.outwardFacing());
            d.hooks.add(() -> ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3)));
            d.writes.failReady = 1;
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/ready-refused", 60, () -> d.writes.readyAttempts == 1 && collapsing(d), d.step(() -> d.nextTick(() -> {
                int refusedAt = d.server.getTicks();
                c.assertTrue(!capture.marked(Level.WARN, MARKER, "提交 PASSAGE_READY", d.sid.toString()).isEmpty() && doorIs(d, ChamberDoorService.DoorState.OPEN),
                        "前提：READY 提交被拒（WARN），READY_PAUSED 時 B 門交還一般開門：door=" + door(d));
                var paused = d.counts();
                move(c, outsider.player(), outsider, d.p.b, insideB(d.p.frame), "非參與者原生移動進 B 艙內");
                requirePasses(c, d.p.b, d.p.frame, participant, "READY_PAUSE_OWNED：READY 被拒之後的退避期內參與者按門照一般門");
                requirePasses(c, d.p.b, d.p.frame, outsider, "READY_PAUSE_OWNED：READY 被拒之後的退避期內非參與者按門照一般門");
                requireNoBusy(c, outsider, "READY_PAUSE_BUSY：暫停期間不顯示 chamber_busy");
                c.assertTrue(collapsing(d) && d.row().home().closeIntent() instanceof None, "READY_PAUSE_OWNED：暫停期間參與者按門不結案：row=" + d.row());
                // M-1：退避期內 B 斷電、退回 WAITING，再恢復供電、參與者走出再走進。
                ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(power, Blocks.AIR.getDefaultState(), 3));
                d.nextTick(() -> {
                    c.assertTrue(!capture.marked(Level.INFO, MARKER, "閘門不再成立", d.sid.toString()).isEmpty(), "前提：退避期內 B 斷電，退回 WAITING");
                    ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3));
                    d.leaveB();
                    d.nextTick(() -> {
                        d.enterB();
                        d.hold(2, () -> { }, () -> {
                            c.assertTrue(capture.marked(Level.INFO, MARKER, "回程 PREPARE（閘門成立", d.sid.toString()).size() == 2 && d.server.getTicks() < refusedAt + 190,
                                    "前提：退避期內重新進 PREPARE：prepares=" + capture.marked(Level.INFO, MARKER, "回程 PREPARE（閘門成立", d.sid.toString()).size() + " refusedAt=" + refusedAt
                                            + " now=" + d.server.getTicks());
                            requirePasses(c, d.p.b, d.p.frame, outsider, "READY_PAUSE_LOST_ACROSS_WAITING：退避期內離開又回到 PREPARE 仍不擁有門，非參與者按門照一般門");
                            requireNoBusy(c, outsider, "READY_PAUSE_LOST_ACROSS_WAITING：退避期內重新進 PREPARE 不得顯示 chamber_busy");
                            requirePasses(c, d.p.b, d.p.frame, participant, "READY_PAUSE_LOST_ACROSS_WAITING：退避期內重新進 PREPARE，參與者按門照一般門、不結案");
                            c.assertTrue(collapsing(d) && d.row().home().closeIntent() instanceof None, "READY_PAUSE_LOST_ACROSS_WAITING：不結案：row=" + d.row());
                            d.requireAdvanced(paused, "READY_PAUSED");
                            move(c, outsider.player(), outsider, c.getWorld(), frontOf(d.p.frame), "非參與者離開 B");
                            var passable = ChamberDoorService.DoorState.passable(d.p.frame.outwardFacing());
                            M7HomeClosureGameTests.until(c, label + "/ready", 700, () -> M7HomePassageGameTests.ready(d.row(), d.journal, d.sid) && doorIs(d, passable),
                                    d.step(() -> quarantineSubScenario(c, d, label, outsider, participant)),
                                    d.step(() -> { throw new GameTestException("READY_PAUSE_NEVER_RESUMED：退避期滿之後沒有 READY：row=" + d.row() + " attempts=" + d.writes.readyAttempts); }));
                        });
                    });
                });
            })), d.step(() -> { throw new GameTestException("READY_NOT_ATTEMPTED：PREPARE 沒有嘗試提交 PASSAGE_READY：row=" + d.row() + " attempts=" + d.writes.readyAttempts); })));
        });
    }

    /** {@link #home_b_prepare_pause_releases_door_and_passes} 的第 3、4 步（PASSAGE 中的隔離與 roll-forward 尚未確認）。 */
    private static void quarantineSubScenario(TestContext c, M7HomePassageGameTests.Dormant d, String label, ConnectedGameTestPlayer outsider, ConnectedGameTestPlayer participant) {
        var passable = ChamberDoorService.DoorState.passable(d.p.frame.outwardFacing());
        var fault = M5GameTestSupport.installConvergeFault(c, d.sid, d.hooks);
        c.assertTrue(d.journal.quarantine(d.sid), "fixture：隔離這個 SID（收斂受控失敗而維持）");
        // 隔離的同一個 callback（HomePassage 還沒推進到暫停）：攔截自己看 journal 的隔離，門已不被擁有，參與者按門照一般門（passable → 關上）。
        requirePasses(c, d.p.b, d.p.frame, participant, "QUARANTINE_SAME_TICK_OWNED：隔離開始的同一個 tick，參與者按門照一般門、不結案");
        var start = d.counts();
        d.nextTick(() -> {
            c.assertTrue(d.journal.quarantinedSessions().contains(d.sid) && doorIs(d, ChamberDoorService.DoorState.OPEN),
                    "前提：隔離中 passable 交還一般開門：door=" + door(d));
            move(c, outsider.player(), outsider, d.p.b, insideB(d.p.frame), "非參與者原生移動進 B 艙內");
            requirePasses(c, d.p.b, d.p.frame, participant, "QUARANTINE_OWNED：隔離中參與者按門照一般門");
            requirePasses(c, d.p.b, d.p.frame, outsider, "QUARANTINE_OWNED：隔離中非參與者按門照一般門");
            requireNoBusy(c, outsider, "QUARANTINE_BUSY：隔離中不顯示 chamber_busy");
            c.assertTrue(M7HomePassageGameTests.ready(d.row(), d.journal, d.sid) && d.row().home().closeIntent() instanceof None, "QUARANTINE_OWNED：隔離中參與者按門不結案：row=" + d.row());
            d.requireAdvanced(start, "隔離中");
            fault.release();
            M7HomeClosureGameTests.until(c, label + "/unquarantined", 60, () -> !d.journal.quarantinedSessions().contains(d.sid) && doorIs(d, passable), d.step(() -> {
                requireRefused(c, d.p.b, d.p.frame, outsider, true, "QUARANTINE_RESUMED_NOT_OWNED：解除隔離之後重新擁有 B 門，非參與者被拒");
                // roll-forward 尚未確認：原艙停止的 roll-forward 寫出受控失敗。
                var row = d.row();
                var stopped = M7HomeClosureGameTests.withStop(row, RootReason.ROOT_DISABLED, d.server.getOverworld().getTime());
                d.writes.failStops = true;
                d.hooks.add(() -> { d.writes.failStops = false; if (d.journal.rollForwardPending(d.sid)) d.journal.flush(d.server); });
                var pending = d.pages.exclusiveOperation(d.sid, () -> d.journal.commitHomeRollForward(d.server, row, stopped));
                c.assertTrue(pending.status() == SessionRecoveryState.CommitResult.Status.ROLL_FORWARD_PENDING && d.journal.rollForwardPending(d.sid),
                        "fixture：原艙停止的 roll-forward 寫出受控失敗、尚未確認：" + pending.status());
                requireRefused(c, d.p.b, d.p.frame, participant, false, "ROLL_FORWARD_PARTICIPANT_NOT_REFUSED：roll-forward 尚未確認時參與者按門拒絕、門不變");
                requireRefused(c, d.p.b, d.p.frame, outsider, false, "ROLL_FORWARD_OUTSIDER_NOT_REFUSED：roll-forward 尚未確認時非參與者按門拒絕、門不變、不顯示 chamber_busy");
                c.assertTrue(row.equals(d.row()), "roll-forward 尚未確認時 checked 列不變：row=" + d.row());
                d.writes.failStops = false;
                move(c, outsider.player(), outsider, c.getWorld(), frontOf(d.p.frame), "非參與者離開 B");
                M7HomeClosureGameTests.until(c, label + "/closed", 400, () -> d.row() == null && !d.journal.allSessions().containsKey(d.sid)
                        && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(d.server, d.p.chamber), d.step(() -> {
                    c.assertTrue(d.writes.kinds().contains("stop:ROOT_DISABLED guard=true") && d.writes.kinds().contains("remove guard=true"),
                            "roll-forward 收斂之後以原艙停止結案移除：" + d.writes.kinds());
                    d.finish();
                }), d.step(() -> { throw new GameTestException("ROLL_FORWARD_NOT_CLOSED：roll-forward 收斂之後沒有結案移除：row=" + d.journal.allSessions().get(d.sid)); }));
            }), d.step(() -> { throw new GameTestException("QUARANTINE_NOT_RESUMED：解除故障之後隔離沒有收斂或 passable 沒有重新套用：door=" + door(d)); }));
        });
    }

    /**
     * plan :571（含設計稿 13 節 T6-6 mutation「B 物理分類拿掉」的殺手，M-15）：PREPARE（延遲 FULL 擋住兩張票，A 預載維持）中 B 斷電 → WAITING：B 門交還一般開門、A 準備票釋放，
     * 參與者按門照一般門、不結案；恢復供電但參與者沒有走出再走進時維持 WAITING（不取票、不套膜）；走出再走進即續行（重新取 A 準備票、sealed 量子膜，期間內非參與者被拒）。
     * 另一個子情境：PREPARE 中 B 艙體一格牆被拆掉（結構失效）→ WAITING、B 門一般開門，列仍是 COLLAPSING、不封存、不停止。RED：{@code WAITING_RESUMED_NOT_OWNED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_waiting_resumes_after_power_and_reentry_windows", tickLimit = 1200)
    public void home_b_waiting_resumes_after_power_and_reentry(TestContext c) {
        var d = new M7HomePassageGameTests.Dormant(c, 89);
        d.guard(() -> {
            var label = "home_b_waiting_resumes_after_power_and_reentry";
            M7HomePassageGameTests.blockRootFull(d.sid, 2, d.hooks);
            var outsider = outsider(c, d.hooks);
            var participant = d.p.f.players.getFirst();
            var power = d.p.frame.controllerPos().offset(d.p.frame.outwardFacing());
            d.hooks.add(() -> ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3)));
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/prepare", 40, () -> tickets(d) > 0 && sealedDoor(d), d.step(() -> {
                ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(power, Blocks.AIR.getDefaultState(), 3));
                d.nextTick(() -> {
                    c.assertTrue(doorIs(d, ChamberDoorService.DoorState.OPEN) && tickets(d) == 0 && collapsing(d),
                            "WAITING_DOOR_NOT_RELEASED：PREPARE 中 B 斷電，退回 WAITING：B 門交還一般開門、A 準備票釋放：door=" + door(d) + " refs=" + tickets(d));
                    var waiting = d.counts();
                    requirePasses(c, d.p.b, d.p.frame, participant, "WAITING_PARTICIPANT_INTERCEPTED：B 斷電等待時參與者按門照一般門");
                    c.assertTrue(collapsing(d) && d.row().home().closeIntent() instanceof None, "WAITING_PARTICIPANT_INTERCEPTED：B 斷電等待時參與者按門不結案：row=" + d.row());
                    ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3));
                    d.hold(3, () -> {
                        if (tickets(d) != 0 || !doorIs(d, ChamberDoorService.DoorState.CLOSED))
                            throw new GameTestException("WAITING_RESUMED_WITHOUT_REENTRY：恢復供電但參與者沒有走出再走進時維持 WAITING（不取票、不套膜）：refs=" + tickets(d) + " door=" + door(d));
                    }, () -> {
                        d.requireAdvanced(waiting, "恢復供電、還沒走出再走進");
                        d.leaveB();
                        d.nextTick(() -> {
                            d.enterB();
                            M7HomeClosureGameTests.until(c, label + "/resumed", 40, () -> tickets(d) > 0 && sealedDoor(d), d.step(() -> {
                                move(c, outsider.player(), outsider, d.p.b, frontOf(d.p.frame), "非參與者原生移動到 B 艙外");
                                requireRefused(c, d.p.b, d.p.frame, outsider, true, "WAITING_RESUMED_NOT_OWNED：走出再走進續行之後重新擁有 B 門，非參與者被拒");
                                move(c, outsider.player(), outsider, c.getWorld(), frontOf(d.p.frame), "非參與者回到 A");
                                // 子情境：B 結構失效 → WAITING、不封存（M-15）。
                                var wall = ChamberGeometry.localToWorld(d.p.frame, 0, 3, 3);
                                var original = d.p.b.getBlockState(wall);
                                ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(wall, Blocks.AIR.getDefaultState(), 3));
                                d.hooks.add(() -> { if (!d.p.b.getBlockState(wall).equals(original)) ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(wall, original, 3)); });
                                var invalid = d.counts();
                                d.hold(20, () -> {
                                    var row = d.row();
                                    if (row == null || row.state() != SessionState.COLLAPSING || row.home().stopReason().isPresent() || !(row.home().closeIntent() instanceof None))
                                        throw new GameTestException("B_STRUCTURE_INVALID_SEALED：B 結構失效時退回 WAITING，不封存、不停止：row=" + row);
                                }, () -> {
                                    d.requireAdvanced(invalid, "B 結構失效");
                                    c.assertTrue(doorIs(d, ChamberDoorService.DoorState.OPEN) && tickets(d) == 0, "B_STRUCTURE_INVALID_NOT_WAITING：B 結構失效時退回 WAITING：B 門一般開門、A 準備票釋放：door="
                                            + door(d) + " refs=" + tickets(d));
                                    ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(wall, original, 3));
                                    d.closeOut(label, d::finish);
                                });
                            }), d.step(() -> { throw new GameTestException("WAITING_NOT_RESUMED：恢復供電、走出再走進之後沒有續行：row=" + d.row() + " refs=" + tickets(d) + " door=" + door(d)); }));
                        });
                    });
                });
            }), d.step(() -> { throw new GameTestException("PREPARE_NOT_OWNED：PREPARE 沒有取 A 準備票或套上 sealed 量子膜：row=" + d.row() + " door=" + door(d)); })));
        });
    }

    // ---------------------------------------------------------------- helpers

    /**
     * 參與者真互動之後的結案：互動受理（HANDLED → {@code onUse} 回 SUCCESS），列立即凍結 PARTICIPANT_CLOSED（或已收尾移除），之後收尾移除；收據的 CLOSE 是 PARTICIPANT_CLOSED、
     * DoorGoal CLOSE_IF_CLEAR_ELSE_OPEN、actor 與 Phase 相符。之後執行 {@code then}。
     */
    private static void requireParticipantClosed(TestContext c, M7HomePassageGameTests.Dormant d, ActionResult result, ServerPlayerEntity actor, Phase phase, String label,
            String marker, Runnable then) {
        var current = d.journal.allSessions().get(d.sid);
        c.assertTrue(result.isAccepted() && (current == null || current instanceof HomeSessionRecord h && h.home().closeIntent() instanceof Close k
                && k.reason() == CloseReason.PARTICIPANT_CLOSED), marker + "：擁有期間內參與者關門要交回程終局 owner 凍結 PARTICIPANT_CLOSED：result=" + result + " row=" + current
                + " door=" + door(d));
        M7HomeClosureGameTests.until(c, label + "/closed", 200, () -> d.row() == null && !d.journal.allSessions().containsKey(d.sid)
                && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(d.server, d.p.chamber), d.step(() -> {
            HomeSessionRecord receipt;
            try { receipt = d.p.receipts().lookup(d.sid).orElse(null); }
            catch (java.io.IOException failure) { throw new GameTestException(marker + "：收據讀取失敗：" + failure); }
            c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.PARTICIPANT_CLOSED
                    && k.doorGoal() == HomeSessionRecord.DoorGoal.CLOSE_IF_CLEAR_ELSE_OPEN && k.evidence() instanceof ParticipantClosed evidence
                    && evidence.actor().equals(actor.getUuid()) && evidence.phase() == phase, marker + "：收據的結案是 PARTICIPANT_CLOSED（actor、Phase " + phase + "）：" + receipt);
            then.run();
        }), d.step(() -> { throw new GameTestException(marker + "：參與者關門之後沒有收尾移除：row=" + d.journal.allSessions().get(d.sid)); }));
    }

    /** 以 {@code connection} 的玩家真互動開關一次 B 門，要求照一般門切換（攔截 PASS）：受理、門的開關翻轉、沒有量子膜。 */
    private static void requirePasses(TestContext c, ServerWorld b, ChamberFrame frame, ConnectedGameTestPlayer connection, String marker) {
        boolean wasOpen = open(b, frame);
        var before = M7HomePassageGameTests.door(b, frame);
        var result = use(b, frame, connection.player());
        var target = wasOpen ? ChamberDoorService.DoorState.CLOSED : ChamberDoorService.DoorState.OPEN;
        c.assertTrue(result.isAccepted() && M7HomePassageGameTests.doorIs(b, frame, target), marker + "：門照一般門切換：result=" + result + " before=" + before + " after="
                + M7HomePassageGameTests.door(b, frame));
    }

    /** 以 {@code connection} 的玩家真互動開關一次 B 門，要求拒絕（{@code onUse} 回 FAIL）、門不變；{@code busy} 時另要求 actionbar 是 {@code chamber_busy}，否則不得有。 */
    private static void requireRefused(TestContext c, ServerWorld b, ChamberFrame frame, ConnectedGameTestPlayer connection, boolean busy, String marker) {
        overlayKeys(connection);
        var before = M7HomePassageGameTests.door(b, frame);
        var result = use(b, frame, connection.player());
        var after = M7HomePassageGameTests.door(b, frame);
        var keys = overlayKeys(connection);
        c.assertTrue(!result.isAccepted() && before.equals(after), marker + "：拒絕、門不變：result=" + result + " before=" + before + " after=" + after);
        // 具名殺手（13 節 T6-4「非參與者拒絕時不送 chamber_busy」）：actionbar 的斷言另有固定的 marker，與拒絕本身的 marker 分開。
        c.assertTrue(keys.contains(BUSY) == busy, (busy ? "CHAMBER_BUSY_NOT_SENT" : "CHAMBER_BUSY_SENT") + "（" + marker + "）：actionbar " + (busy ? "要" : "不得")
                + "是 chamber_busy：" + keys);
    }

    /** 讀掉 {@code connection} 目前的 actionbar，要求沒有 {@code chamber_busy}。 */
    private static void requireNoBusy(TestContext c, ConnectedGameTestPlayer connection, String marker) {
        var keys = overlayKeys(connection);
        c.assertTrue(!keys.contains(BUSY), marker + "：" + keys);
    }

    /** 真互動：以 bulkhead 的 {@code onUse} 開關門中央一格（{@code QuantumBulkheadBlock.onUse} → {@code WorldChamberDoorAdapter.toggle} → 攔截）。 */
    private static ActionResult use(ServerWorld world, ChamberFrame frame, ServerPlayerEntity player) {
        var pos = ChamberGeometry.localToWorld(frame, 3, 3, 0);
        return world.getBlockState(pos).onUse(world, player, new BlockHitResult(Vec3d.ofCenter(pos), frame.outwardFacing().getOpposite(), pos, false));
    }

    private static boolean open(ServerWorld world, ChamberFrame frame) {
        return world.getBlockState(ChamberGeometry.localToWorld(frame, 3, 3, 0)).get(QuantumBulkheadBlock.OPEN);
    }

    /** 讀出連線送出的 actionbar 訊息（同時讀掉其他封包）：translatable 的取 key，其他取文字（照抄 {@code M5CollapseGameTests.overlayKeys}）。 */
    private static List<String> overlayKeys(ConnectedGameTestPlayer connection) {
        var keys = new ArrayList<String>();
        for (var message : connection.drainOutbound(GameMessageS2CPacket.class)) {
            if (!message.overlay()) continue;
            keys.add(message.content().getContent() instanceof TranslatableTextContent translatable ? translatable.getKey() : message.content().getString());
        }
        return keys;
    }

    /** 原生移動 {@code player} 到 {@code world} 的 {@code spot}（速度歸零、確認原生傳送封包）。 */
    private static void move(TestContext c, ServerPlayerEntity player, ConnectedGameTestPlayer connection, ServerWorld world, Vec3d spot, String message) {
        c.assertTrue(new SessionTransferService().move(player, world, spot, Vec3d.ZERO, 0, 0) && player.getServerWorld() == world, message);
        player.setVelocity(Vec3d.ZERO);
        try { connection.confirmTeleport(); }
        catch (IllegalStateException none) { /* 沒有待確認的原生傳送封包 */ }
    }

    /** 非參與者：另一個連線中的假玩家（一開始在 A 的 test world），hooks 釋放時斷開。 */
    private static ConnectedGameTestPlayer outsider(TestContext c, M2CorridorGameTests.TestHooks hooks) {
        var connection = new ConnectedGameTestPlayer(c.getWorld());
        hooks.add(connection::close);
        return connection;
    }

    private static LogCapture capture(M2CorridorGameTests.TestHooks hooks) {
        var capture = new LogCapture("quantumchamber");
        hooks.add(capture::close);
        return capture;
    }

    /** B 艙內（艙體區域座標 (4,1,3)，Dormant 的參與者站在 (2,1,3)）。 */
    private static Vec3d insideB(ChamberFrame frame) { return Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(frame, 4, 1, 3)); }

    /** 門外兩格（門中央 (3,1,0) 往外兩格；不在門口 25 格內，也不在艙內）。 */
    private static Vec3d frontOf(ChamberFrame frame) { return Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(frame, 3, 1, 0).offset(frame.outwardFacing(), 2)); }

    private static boolean inside(ChamberFrame frame, ServerPlayerEntity player) {
        return dev.quantumchamber.chamber.ChamberOccupantService.contains(ChamberGeometry.interiorBox(frame), player.getBoundingBox());
    }

    private static int tickets(M7HomePassageGameTests.Dormant d) { return M7HomePassageGameTests.rootTickets(d.server, d.sid); }

    private static boolean collapsing(M7HomePassageGameTests.Dormant d) { return M7HomePassageGameTests.collapsing(d.row(), d.journal, d.sid); }

    private static boolean doorIs(M7HomePassageGameTests.Dormant d, ChamberDoorService.DoorState target) { return M7HomePassageGameTests.doorIs(d.p.b, d.p.frame, target); }

    private static boolean sealedDoor(M7HomePassageGameTests.Dormant d) { return doorIs(d, ChamberDoorService.DoorState.sealed(d.p.frame.outwardFacing())); }

    private static String door(M7HomePassageGameTests.Dormant d) { return M7HomePassageGameTests.door(d.p.b, d.p.frame); }
}
