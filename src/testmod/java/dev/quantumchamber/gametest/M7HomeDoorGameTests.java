package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.MembraneState;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.HomePassage;
import dev.quantumchamber.gametest.M7HomePassageSupport.Trip;
import dev.quantumchamber.persistence.HomeReceiptStore;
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
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.UniverseId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.apache.logging.log4j.Level;

/**
 * M7 T6-4（B 門攔截；T6 設計稿第 3、4 節、13 節 T6-4；plan :557–:571；spec v1.6 B）的同 JVM 驗證。M7 GameTest 第 6 段 {@code HomeDoor}（使用者 2026-11-30 選「T6-4 起新案放第 6 段」；
 * 段名與類別名是 controller 的決定）；T6-5、T6-6 的新案也放這個類別。batch 一律 {@code m7_home_door_<案>_windows}（Ubuntu 不選到）。
 * <ul>
 * <li>fixture 多數是 {@code M7HomePassageSupport.Dormant}（{@code M7HomeClosureGameTests.Projection} 加正式 journal 入口造出的 DORMANT，參與者真的走進 B 觸發）；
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
        var d = new M7HomePassageSupport.Dormant(c, 82);
        d.guard(() -> {
            var label = "home_b_door_participant_cancels_during_check_wait";
            var capture = capture(d.hooks);
            M7HomePassageSupport.blockRootFull(d.sid, 1, d.hooks);
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/acquired", 40, () -> tickets(d) > 0, d.step(() ->
                    M7HomeClosureGameTests.until(c, label + "/check-wait", 230, () -> {
                        M7HomePassageSupport.requireNoReady(d, "READY_WITHOUT_ROOT_FULL：被擋的票沒有 FULL 時不得 READY");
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
        var d = new M7HomePassageSupport.Dormant(c, 83);
        d.guard(() -> {
            var label = "home_b_door_participant_cancels_during_prepare_and_passage";
            M7HomePassageSupport.blockRootFull(d.sid, 1, d.hooks);
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/prepare", 40, () -> tickets(d) > 0 && sealedDoor(d), d.step(() -> {
                M7HomePassageSupport.requireNoReady(d, "前提：延遲 FULL 讓 PREPARE 維持");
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
                        var second = new M7HomePassageSupport.Dormant(d, 84);
                        second.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/passable", 60, () -> M7HomePassageSupport.ready(second.row(), second.journal, second.sid)
                                && doorIs(second, ChamberDoorService.DoorState.passable(second.p.frame.outwardFacing())), second.step(() -> {
                            // T6-5（T6-4 品質 M-4）：第二趟換裝自己的 flush 探針，寫出照樣記錄（不再是不記錄的空物件）。
                            var kinds = second.writes.kinds();
                            c.assertTrue(kinds.contains("state:COLLAPSING guard=true") && kinds.contains("state:PASSAGE_READY guard=true")
                                    && kinds.stream().allMatch(kind -> kind.endsWith(" guard=true")), "SECOND_TRIP_WRITE_OUTSIDE_GUARD：第二趟的 DORMANT 續行與 READY 提交都在 guard 內寫出：" + kinds);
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
        var d = new M7HomePassageSupport.Dormant(c, 85);
        d.guard(() -> {
            var label = "home_b_door_refuses_non_participants_while_owned";
            M7HomePassageSupport.blockRootFull(d.sid, 1, d.hooks);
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
                M7HomePassageSupport.enableHomePassage(sid, hooks);
                M7HomePassageSupport.blockRootFull(sid, 1, hooks);
                var corridor = M7HomePassageSupport.counts(sid);
                // T6-5（T6-4 品質 M-1）：先讓 HomePassage 推進這個 SID 兩個 tick（建立 per-SID 狀態），按門之前就斷言推進，「走廊期間照一般門」才不是 state==null 的空真。
                e.hold(2, () -> { }, () -> {
                M7HomePassageSupport.requireAdvanced(c, sid, corridor, "走廊期間（按門之前）");
                move(c, visitor, outsider, e.b, frontOf(e.frame), "非參與者原生移動到 B 艙外");
                requirePasses(c, e.b, e.frame, outsider, "CORRIDOR_DOOR_INTERCEPTED：走廊期間 B 門照一般門");
                requirePasses(c, e.b, e.frame, outsider, "CORRIDOR_DOOR_INTERCEPTED：走廊期間 B 門照一般門（第二次）");
                move(c, visitor, outsider, e.a, frontOf(e.frame), "非參與者回到 A");
                var returningStart = M7HomePassageSupport.counts(sid);
                e.walkHome(sid, player, 11.5);
                M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, player, M7HomeSelectGameTests.doorCell(e, sid)));
                M7HomeClosureGameTests.until(c, label + "/returning", 300, () -> M7HomePassageSupport.collapsing(e.homeRow(), e.journal, sid)
                        && !M7HomePassageSupport.settledRow(e.homeRow()), e.step(() -> {
                    M7HomePassageSupport.requireAdvanced(c, sid, returningStart, "走廊期間之後到返還中");
                    move(c, visitor, outsider, e.b, frontOf(e.frame), "非參與者原生移動到 B 艙外");
                    requirePasses(c, e.b, e.frame, outsider, "RETURNING_DOOR_INTERCEPTED：返還中 B 門照一般門");
                    requirePasses(c, e.b, e.frame, outsider, "RETURNING_DOOR_INTERCEPTED：返還中 B 門照一般門（第二次）");
                    move(c, visitor, outsider, e.a, frontOf(e.frame), "非參與者回到 A");
                    // 清理完成之前切斷 B 的供電：清理之後 PREPARE 的閘門不成立，直接進 WAITING（B 斷電等待，不經 PREPARE）。
                    ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(power, Blocks.AIR.getDefaultState(), 3));
                    c.assertTrue(!e.b.isReceivingRedstonePower(e.frame.controllerPos()), "前提：B 已斷電");
                    M7HomeClosureGameTests.until(c, label + "/cleaned", 900, () -> M7HomePassageSupport.cleanedCollapsing(e.homeRow(), e.journal, e.pages, sid), e.step(() -> {
                        var waiting = M7HomePassageSupport.counts(sid);
                        e.hold(3, () -> {
                            if (M7HomePassageSupport.rootTickets(e.server, sid) != 0) throw new GameTestException("WAITING_TOOK_ROOT_TICKET：B 斷電等待時不取 A 準備票");
                        }, () -> {
                            M7HomePassageSupport.requireAdvanced(c, sid, waiting, "B 斷電等待");
                            c.assertTrue(e.inB(player), "前提：參與者已返還到 B 艙內");
                            requireParticipantPasses(c, e.b, e.frame, e.f.players.getFirst(), e.journal, sid, receipts(e.server),
                                    "WAITING_PARTICIPANT_INTERCEPTED：B 斷電等待時參與者按門照一般門、不結案");
                            c.assertTrue(e.homeRow() != null && e.homeRow().state() == SessionState.COLLAPSING && e.homeRow().home().closeIntent() instanceof None,
                                    "WAITING_PARTICIPANT_INTERCEPTED：B 斷電等待時參與者按門不結案：row=" + e.homeRow());
                            move(c, visitor, outsider, e.b, frontOf(e.frame), "非參與者原生移動到 B 艙外");
                            requirePasses(c, e.b, e.frame, outsider, "WAITING_OUTSIDER_INTERCEPTED：B 斷電等待時非參與者按門照一般門");
                            requireNoBusy(c, outsider, "WAITING_OUTSIDER_BUSY：期間外不顯示 chamber_busy");
                            move(c, visitor, outsider, e.a, frontOf(e.frame), "非參與者回到 A");
                            ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3));
                            M7HomePassageSupport.moveLive(e, 0, e.a, M7HomePassageSupport.OUTSIDE_A, "恢復供電：參與者走出 B（到 A 艙外）");
                            e.nextTick(() -> {
                                M7HomePassageSupport.moveLive(e, 0, e.b, M7HomePassageSupport.INSIDE_B, "參與者走回 B 艙內");
                                var sealedState = ChamberDoorService.DoorState.sealed(e.frame.outwardFacing());
                                M7HomeClosureGameTests.until(c, label + "/prepare", 40, () -> M7HomePassageSupport.rootTickets(e.server, sid) > 0
                                        && M7HomePassageSupport.doorIs(e.b, e.frame, sealedState), e.step(() -> {
                                    move(c, visitor, outsider, e.b, insideB(e.frame), "非參與者原生移動進 B 艙內");
                                    requireRefused(c, e.b, e.frame, outsider, true, "PREPARE_OUTSIDER_NOT_REFUSED：恢復之後的 PREPARE 期間非參與者按門被拒（對照）");
                                    e.nextTick(() -> sealedSubScenario(c, e, sid, label, capture, outsider));
                                }), e.step(() -> { throw new GameTestException("WAITING_NOT_RESUMED：恢復供電、走出再走進之後沒有回到 PREPARE：row=" + e.homeRow() + " door="
                                        + M7HomePassageSupport.door(e.b, e.frame)); }));
                            });
                        });
                    }), e.step(() -> { throw new GameTestException("COLLAPSING_NOT_CLEANED：live 提交之後返還與清理沒有完成：row=" + e.homeRow()); }));
                }), e.step(() -> { throw new GameTestException("HOME_LIVE_NOT_COMMITTED：選門之後沒有返還中的 COLLAPSING：row=" + e.homeRow()); }));
                });
            });
        });
    }

    /** {@link #home_b_door_passes_outside_owned_window} 的第 5、6 步（SEALED 的待套用關門被玩家用門取消；CLOSE 收尾中照一般門）。非參與者在 B 艙內，門是一般開門。 */
    private static void sealedSubScenario(TestContext c, M7HomeCorridorGameTests.HomeEntry e, UUID sid, String label, LogCapture capture, ConnectedGameTestPlayer outsider) {
        c.assertTrue(M7HomePassageSupport.doorIs(e.b, e.frame, ChamberDoorService.DoorState.OPEN), "前提：B 艙內有非參與者，PREPARE 的門是一般開門：door="
                + M7HomePassageSupport.door(e.b, e.frame));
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
            c.assertTrue(M7HomePassageSupport.doorIs(e.b, e.frame, ChamberDoorService.DoorState.OPEN), "前提：待套用的關門還沒套上，門仍是一般開門：door="
                    + M7HomePassageSupport.door(e.b, e.frame));
            requirePasses(c, e.b, e.frame, outsider, "SEALED_DOOR_INTERCEPTED：SEALED 的 B 門照一般門（關上）");
            requirePasses(c, e.b, e.frame, outsider, "SEALED_DOOR_INTERCEPTED：SEALED 的 B 門照一般門（再打開）");
            requireNoBusy(c, outsider, "SEALED_OUTSIDER_BUSY：期間外不顯示 chamber_busy");
            var held = M7HomePassageSupport.counts(sid);
            e.hold(215, () -> {
                if (!M7HomePassageSupport.doorIs(e.b, e.frame, ChamberDoorService.DoorState.OPEN))
                    throw new GameTestException("SEALED_CLOSE_NOT_CANCELLED：玩家照一般方式用門之後，待套用的關門不得把他留下的一般開門關回去：door=" + M7HomePassageSupport.door(e.b, e.frame));
            }, () -> {
                M7HomePassageSupport.requireAdvanced(c, sid, held, "SEALED 的退避期");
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
            requireParticipantPasses(c, e.b, e.frame, e.f.players.getFirst(), e.journal, sid, receipts(e.server), "CLOSING_PARTICIPANT_INTERCEPTED：CLOSE 收尾中參與者按門照一般門");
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
        var d = new M7HomePassageSupport.Dormant(c, 86);
        d.guard(() -> {
            var label = "home_b_door_interception_runs_outside_sid_guard";
            var capture = capture(d.hooks);
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/passable", 60, () -> M7HomePassageSupport.ready(d.row(), d.journal, d.sid)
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
        var d = new M7HomePassageSupport.Dormant(c, 87);
        d.guard(() -> {
            var label = "home_b_check_wait_outsider_teleported_in_gets_open_door";
            var capture = capture(d.hooks);
            M7HomePassageSupport.blockRootFull(d.sid, 1, d.hooks);
            var outsider = outsider(c, d.hooks);
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/acquired", 40, () -> tickets(d) > 0, d.step(() ->
                    M7HomeClosureGameTests.until(c, label + "/check-wait", 230, () -> {
                        M7HomePassageSupport.requireNoReady(d, "READY_WITHOUT_ROOT_FULL：被擋的票沒有 FULL 時不得 READY");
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
        var d = new M7HomePassageSupport.Dormant(c, 88);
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
                requireParticipantPasses(c, d, participant, "READY_PAUSE_OWNED：READY 被拒之後的退避期內參與者按門照一般門");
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
                            requireParticipantPasses(c, d, participant, "READY_PAUSE_LOST_ACROSS_WAITING：退避期內重新進 PREPARE，參與者按門照一般門、不結案");
                            c.assertTrue(collapsing(d) && d.row().home().closeIntent() instanceof None, "READY_PAUSE_LOST_ACROSS_WAITING：不結案：row=" + d.row());
                            d.requireAdvanced(paused, "READY_PAUSED");
                            move(c, outsider.player(), outsider, c.getWorld(), frontOf(d.p.frame), "非參與者離開 B");
                            var passable = ChamberDoorService.DoorState.passable(d.p.frame.outwardFacing());
                            M7HomeClosureGameTests.until(c, label + "/ready", 700, () -> M7HomePassageSupport.ready(d.row(), d.journal, d.sid) && doorIs(d, passable),
                                    d.step(() -> quarantineSubScenario(c, d, label, outsider, participant)),
                                    d.step(() -> { throw new GameTestException("READY_PAUSE_NEVER_RESUMED：退避期滿之後沒有 READY：row=" + d.row() + " attempts=" + d.writes.readyAttempts); }));
                        });
                    });
                });
            })), d.step(() -> { throw new GameTestException("READY_NOT_ATTEMPTED：PREPARE 沒有嘗試提交 PASSAGE_READY：row=" + d.row() + " attempts=" + d.writes.readyAttempts); })));
        });
    }

    /** {@link #home_b_prepare_pause_releases_door_and_passes} 的第 3、4 步（PASSAGE 中的隔離與 roll-forward 尚未確認）。 */
    private static void quarantineSubScenario(TestContext c, M7HomePassageSupport.Dormant d, String label, ConnectedGameTestPlayer outsider, ConnectedGameTestPlayer participant) {
        var passable = ChamberDoorService.DoorState.passable(d.p.frame.outwardFacing());
        var fault = M5GameTestSupport.installConvergeFault(c, d.sid, d.hooks);
        c.assertTrue(d.journal.quarantine(d.sid), "fixture：隔離這個 SID（收斂受控失敗而維持）");
        // 隔離的同一個 callback（HomePassage 還沒推進到暫停）：攔截自己看 journal 的隔離，門已不被擁有，參與者按門照一般門（passable → 關上）。
        requireParticipantPasses(c, d, participant, "QUARANTINE_SAME_TICK_OWNED：隔離開始的同一個 tick，參與者按門照一般門、不結案");
        var start = d.counts();
        d.nextTick(() -> {
            c.assertTrue(d.journal.quarantinedSessions().contains(d.sid) && doorIs(d, ChamberDoorService.DoorState.OPEN),
                    "前提：隔離中 passable 交還一般開門：door=" + door(d));
            move(c, outsider.player(), outsider, d.p.b, insideB(d.p.frame), "非參與者原生移動進 B 艙內");
            requireParticipantPasses(c, d, participant, "QUARANTINE_OWNED：隔離中參與者按門照一般門");
            requirePasses(c, d.p.b, d.p.frame, outsider, "QUARANTINE_OWNED：隔離中非參與者按門照一般門");
            requireNoBusy(c, outsider, "QUARANTINE_BUSY：隔離中不顯示 chamber_busy");
            c.assertTrue(M7HomePassageSupport.ready(d.row(), d.journal, d.sid) && d.row().home().closeIntent() instanceof None, "QUARANTINE_OWNED：隔離中參與者按門不結案：row=" + d.row());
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
        var d = new M7HomePassageSupport.Dormant(c, 89);
        d.guard(() -> {
            var label = "home_b_waiting_resumes_after_power_and_reentry";
            M7HomePassageSupport.blockRootFull(d.sid, 2, d.hooks);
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
                    requireParticipantPasses(c, d, participant, "WAITING_PARTICIPANT_INTERCEPTED：B 斷電等待時參與者按門照一般門");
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

    // ---------------------------------------------------------------- T6-5：跨越（設計稿 6.2、10.2、13 節 T6-5；使用者裁示：新案放第 6 段 HomeDoor）

    private static final double IN = M7HomePassageSupport.INSIDE_MIDLINE, OUT = M7HomePassageSupport.OUTSIDE_MIDLINE;

    /**
     * T6-5 RED（plan :345；13 節 T6-5 mutation「跨越不看 now&lt;expires」）：兩位參與者的 READY。第一位越過 B 門板中線 → 傳到 A 的同 XYZ，Crossed＝[他]、opened／expires 不變、
     * 寫出在 guard 內。以「設定世界時間到 expires→同步呼叫 {@code HomePassage.tick}→還原」在到期那一 tick 擺好跨線的第二位：HomePassage 推進了一次但不跨。之後自然等到期：
     * 回程終局 owner 以 EXPIRED 收尾，收據保留 Crossed 與原 timing，未跨者留在 B。RED（沒有跨越）：{@code PARTIAL_CROSSING_NOT_MOVED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_partial_crossing_preserves_deadline_windows", tickLimit = 2400)
    public void partial_crossing_preserves_deadline(TestContext c) {
        var t = new Trip(c, 2, Direction.NORTH, BlockPos.ORIGIN, 90, true);
        t.guard(() -> {
            var label = "partial_crossing_preserves_deadline";
            t.enterFromOutside(List.of(0, 1), () -> t.awaitPassage(label, () -> {
                var opened = t.row().home();
                var first = t.player(0);
                var second = t.player(1);
                var crossing = t.counts();
                t.stepAcross(0, () -> {
                    t.requireAdvanced(crossing, "第一位越過中線");
                    c.assertTrue(M7HomePassageSupport.arrivedAt(t.server, first, t.frame, M7HomePassageSupport.column(0), 1, OUT), "PARTIAL_CROSSING_NOT_MOVED：第一位越過 B 門板中線之後在 A 的同 XYZ："
                            + first.getServerWorld().getRegistryKey().getValue() + " " + first.getPos() + " row=" + t.row());
                    var row = t.row();
                    c.assertTrue(M7HomePassageSupport.ready(row, t.journal, t.sid) && row.home().crossed().equals(List.of(first.getUuid()))
                            && row.home().passageOpenedAtGameTime() == opened.passageOpenedAtGameTime() && row.home().passageExpiresAtGameTime() == opened.passageExpiresAtGameTime(),
                            "PARTIAL_CROSSING_DEADLINE_CHANGED：一人跨過之後 Crossed＝[他]、opened／expires 不變：" + row);
                    c.assertTrue(t.writes.kinds().contains("crossed:1 guard=true"), "CROSSED_WRITE_OUTSIDE_GUARD：Crossed 的寫出在 session operation guard 內：" + t.writes.kinds());
                    c.assertTrue(M7HomePassageSupport.inWorld(second, t.b), "另一位仍在 B");
                    t.moveInside(0, t.server.getOverworld(), "已跨者移到 A 艙內（不留在 A 的門板裡）");
                    t.stand(1, 1, IN, Vec3d.ZERO);
                    t.nextTick(() -> {
                        t.stand(1, 1, OUT, Vec3d.ZERO);
                        var before = t.counts();
                        var current = t.row();
                        M7HomePassageSupport.tickAt(t.server, current, current.home().passageExpiresAtGameTime());
                        var after = t.counts();
                        c.assertTrue(after.ticks() == before.ticks() + 1 && after.advanced() == before.advanced() + 1, "前提（R3-M1）：到期那一 tick 的同步呼叫真的推進一次：before=" + before
                                + " after=" + after);
                        c.assertTrue(M7HomePassageSupport.inWorld(second, t.b) && t.row().home().crossed().size() == 1, "CROSSED_AT_EXPIRY：世界時間已到 expires 時不得跨越："
                                + second.getServerWorld().getRegistryKey().getValue() + " row=" + t.row());
                        // T6-5 mutation m11 的第一輪存活（t6-5-mutations-run-a319f039）：到期之後 A 準備票的授權也不成立（HomeRootTickets 要求 READY 且未到期），被變異的程式在跨越前的
                        // lease.full() 就被拒，所以只看「不跨」分不出來。到期那一 tick HomePassage 不得推進通道：連 A 準備票都不碰（正確的程式在第一行就 return）。
                        c.assertTrue(M7HomePassageSupport.rootTickets(t.server, t.sid) > 0, "EXPIRY_TICK_TOUCHED_PASSAGE：世界時間已到 expires 時 HomePassage 不推進通道（不碰 A 準備票）：refs="
                                + M7HomePassageSupport.rootTickets(t.server, t.sid));
                        t.moveInside(1, t.b, "第二位回到 B 艙內");
                        var waiting = t.counts();
                        M7HomeClosureGameTests.until(c, label + "/expired", 1400, () -> t.row() == null || t.row().home().closeIntent() instanceof Close, t.step(() -> {
                            t.requireAdvanced(waiting, "等待到期");
                            t.awaitRemoved(label, () -> {
                                var receipt = t.receipt();
                                c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.EXPIRED
                                        && receipt.home().crossed().equals(List.of(first.getUuid())) && receipt.home().passageOpenedAtGameTime() == opened.passageOpenedAtGameTime()
                                        && receipt.home().passageExpiresAtGameTime() == opened.passageExpiresAtGameTime(),
                                        "PARTIAL_CROSSING_NOT_EXPIRED：自然等到期之後回程終局 owner 以 EXPIRED 收尾、保留 Crossed 與原 timing：" + receipt);
                                c.assertTrue(M7HomePassageSupport.inWorld(second, t.b), "未跨者留在 B");
                                t.finish();
                            });
                        }), t.step(() -> { throw new GameTestException("PARTIAL_CROSSING_NOT_EXPIRED：到期之後沒有結案：row=" + t.row()); }));
                    });
                });
            }));
        });
    }

    /**
     * T6-5 RED（plan :556；v1.6 A 事件 3；13 節 T6-5 mutation「拿掉 A latch」）：A 門原本關著、A 供電、到達者有剩餘藥效。跨越之前 A 的 latch 已設定；全員跨過收尾之後到達者在
     * A 艙內也不出發、比較器 3；玩家親手開一次、再關一次門才出發（出發的新 session 以 {@code trustedTeardown} 斷電返還）。A 的方塊、門、容器與 registry 紀錄不變（latch 欄不計）。
     * RED（沒有跨越）：{@code ARRIVAL_NOT_MOVED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_arrival_requires_player_reclose_at_a_windows", tickLimit = 2400)
    public void home_arrival_requires_player_reclose_at_a(TestContext c) {
        var t = new Trip(c, 1, Direction.NORTH, BlockPos.ORIGIN, 91, true);
        t.guard(() -> {
            var label = "home_arrival_requires_player_reclose_at_a";
            var a = c.getWorld();
            var door = ChamberGeometry.localToWorld(t.frame, 3, 3, 0);
            c.assertTrue(M5GameTestSupport.doorAll(a, t.frame, false, MembraneState.NONE) && !t.f.controller().rearmRequiresPlayerClose(), "前提：A 門關著、A 沒有上鎖");
            t.f.power();
            c.assertTrue(a.isReceivingRedstonePower(t.frame.controllerPos()) && t.player(0).hasStatusEffect(ModEffects.QUANTUM_STATE), "前提：A 供電、到達者有剩餘藥效");
            Object[] before = new Object[2];
            t.enterFromOutside(List.of(0), () -> t.awaitPassage(label, () -> {
                // 跨越之前（READY、A 已供電一段時間，registry 的電位欄已反映）記下 A 的方塊、門、容器與 registry 紀錄。
                before[0] = M7HomePassageSupport.chamberSnapshot(a, t.frame);
                before[1] = registryRecord(t.server, t.chamber);
                t.stepAcross(0, () -> {
                var rootBefore = before[0];
                var registryBefore = before[1];
                var player = t.player(0);
                c.assertTrue(M7HomePassageSupport.arrivedAt(t.server, player, t.frame, M7HomePassageSupport.column(0), 1, OUT), "ARRIVAL_NOT_MOVED：參與者越過中線之後在 A 的同 XYZ："
                        + player.getServerWorld().getRegistryKey().getValue() + " " + player.getPos() + " row=" + t.row());
                c.assertTrue(t.f.controller().rearmRequiresPlayerClose(), "ARRIVAL_A_NOT_LATCHED：對 A 發起跨越之前要在同一步驟設定 A 的 latch（v1.6 A 事件 3）");
                t.moveInside(0, a, "到達者移到 A 艙內（有藥效、A 供電、門關著）");
                t.awaitRemoved(label, () -> {
                    var receipt = t.receipt();
                    c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ALL_CROSSED, "前提：全員跨過之後 ALL_CROSSED 收尾：" + receipt);
                    c.assertTrue(rootBefore.equals(M7HomePassageSupport.chamberSnapshot(a, t.frame)), "ARRIVAL_WROTE_ROOT：A 的方塊、門與容器不變（latch 欄不計）");
                    c.assertTrue(registryBefore.equals(registryRecord(t.server, t.chamber)), "ARRIVAL_WROTE_REGISTRY：A 的 registry 紀錄不變：" + registryRecord(t.server, t.chamber));
                    t.hold(25, () -> {
                        if (M7RearmGameTests.departed(t.server, t.chamber))
                            throw new GameTestException("ARRIVAL_DEPARTED_WITHOUT_RECLOSE：到達之後沒有玩家親手開關門就出發：" + M7RearmGameTests.sessionsOf(t.server, t.chamber));
                    }, () -> {
                        c.assertTrue(M7RearmGameTests.comparator(a, t.frame) == 3 && t.f.controller().rearmRequiresPlayerClose(), "ARRIVAL_NOT_IDLE：到達之後 A 上鎖、比較器 3：comparator="
                                + M7RearmGameTests.comparator(a, t.frame));
                        c.assertTrue(M5GameTestSupport.interact(a, door, player).isAccepted() && M5GameTestSupport.doorAll(a, t.frame, true, MembraneState.NONE), "玩家親手開 A 門");
                        c.assertTrue(!M7RearmGameTests.departed(t.server, t.chamber) && M7RearmGameTests.comparator(a, t.frame) == 3, "ARRIVAL_DEPARTED_ON_OPEN：開門不解鎖、不出發");
                        t.hold(2, () -> { }, () -> {
                            c.assertTrue(M5GameTestSupport.interact(a, door, player).isAccepted() && M5GameTestSupport.doorAll(a, t.frame, false, MembraneState.NONE), "玩家親手關 A 門");
                            var next = M7RearmGameTests.sessionsOf(t.server, t.chamber);
                            c.assertTrue(!t.f.controller().rearmRequiresPlayerClose() && next.size() == 1, "ARRIVAL_RECLOSE_DID_NOT_DEPART：親手開關一次之後解鎖、出發：sessions=" + next
                                    + " latch=" + t.f.controller().rearmRequiresPlayerClose());
                            t.f.trustedTeardown(Math.toIntExact(c.getTick()) + 1, t::finish);
                        });
                    });
                });
                });
            }));
        });
    }

    /**
     * 設計稿 10.2 I-3、R2-M5（13 節 T6-5 mutation「跨越前查 A 電位」「朝向計算錯」）：四個朝向各自建 A＋B（{@code Trip}，同一個 test 的四座艙），A 都沒有供電
     * （{@code checkRoot(...,true)} 是 LOW）。每座各一位參與者越過 B 門板中線：都傳到 A 的同 XYZ、ALL_CROSSED 收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_crossing_four_facings_with_root_unpowered_windows", tickLimit = 1600)
    public void home_crossing_four_facings_with_root_unpowered(TestContext c) {
        var first = new Trip(c, 1, Direction.NORTH, BlockPos.ORIGIN, 92, false);
        first.guard(() -> {
            var trips = new ArrayList<Trip>(List.of(first));
            trips.add(new Trip(first, 1, Direction.SOUTH, new BlockPos(24, 0, 0), 93));
            trips.add(new Trip(first, 1, Direction.EAST, new BlockPos(0, 0, 24), 94));
            trips.add(new Trip(first, 1, Direction.WEST, new BlockPos(24, 0, 24), 95));
            crossEach(c, first, trips, 0, "home_crossing_four_facings_with_root_unpowered");
        });
    }

    /** 依序讓第 {@code index} 座艙的參與者跨越、收尾，再做下一座；都完成之後由 {@code owner} 收尾。 */
    private static void crossEach(TestContext c, Trip owner, List<Trip> trips, int index, String label) {
        if (index == trips.size()) {
            owner.finish();
            return;
        }
        var t = trips.get(index);
        var facing = t.frame.outwardFacing();
        c.assertTrue(!c.getWorld().isReceivingRedstonePower(t.frame.controllerPos()) && HomeEndpointAuthority.checkRoot(t.server, t.root, true) == HomeEndpointAuthority.RootStatus.LOW,
                "前提（" + facing + "）：A 斷電（checkRoot 要求電位時是 LOW）");
        t.enterFromOutside(List.of(0), () -> t.awaitPassage(label + "/" + facing, () -> t.stepAcross(0, () -> {
            var player = t.player(0);
            c.assertTrue(M7HomePassageSupport.arrivedAt(t.server, player, t.frame, M7HomePassageSupport.column(0), 1, OUT), "FACING_NOT_CROSSED（" + facing + "）：越過 B 門板中線之後在 A 的同 XYZ："
                    + player.getServerWorld().getRegistryKey().getValue() + " " + player.getPos() + " row=" + t.row());
            c.assertTrue(HomeEndpointAuthority.checkRoot(t.server, t.root, true) == HomeEndpointAuthority.RootStatus.LOW, "前提（" + facing + "）：跨越時 A 仍斷電");
            t.moveInside(0, t.server.getOverworld(), "到達者移到 A 艙內");
            t.awaitRemoved(label + "/" + facing, () -> {
                var receipt = t.receipt();
                c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ALL_CROSSED, "FACING_NOT_ALL_CROSSED（" + facing + "）：" + receipt);
                crossEach(c, owner, trips, index + 1, label);
            });
        })));
    }

    /**
     * 設計稿 10.2、plan :359（spec §8 :215：三個階段都不新增碰撞／流體／地板檢查）：三位參與者同一個 tick 越過中線，落點各是 A 門外的水（bbox 伸進去）、半空中往上跳、腳下更高的半空
     * 往下掉。passage 的政策不看這些：三位都在 Crossed 寫出的當下位於 A 的同 XYZ、同速度，沒有傳送失敗的 WARN，ALL_CROSSED 收尾、Crossed 依參與者順序。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_crossing_jump_fluid_and_unsupported_feet_windows", tickLimit = 1200)
    public void home_crossing_jump_fluid_and_unsupported_feet(TestContext c) {
        var t = new Trip(c, 3, Direction.NORTH, BlockPos.ORIGIN, 96, true);
        t.guard(() -> {
            var label = "home_crossing_jump_fluid_and_unsupported_feet";
            var capture = capture(t.hooks);
            var a = c.getWorld();
            var water = ChamberGeometry.localToWorld(t.frame, 1, 1, 0).offset(t.frame.outwardFacing());
            var original = a.getBlockState(water);
            t.hooks.add(() -> ChamberProtectionService.get().authorizedMutation(() -> a.setBlockState(water, original, 3)));
            double[] heights = {1, 1.42, 2.5};
            Vec3d[] velocities = {Vec3d.ZERO, new Vec3d(0, 0.42, 0), new Vec3d(0.05, -0.2, 0)};
            var seen = new java.util.LinkedHashMap<UUID, String>();
            t.writes.onCrossedWrite = row -> {
                var id = row.home().crossed().getLast();
                var player = t.server.getPlayerManager().getPlayer(id);
                if (player != null) seen.put(id, player.getServerWorld().getRegistryKey().getValue() + "|" + player.getPos() + "|" + player.getVelocity());
            };
            t.enterFromOutside(List.of(0, 1, 2), () -> t.awaitPassage(label, () -> {
                ChamberProtectionService.get().authorizedMutation(() -> a.setBlockState(water, Blocks.WATER.getDefaultState(), 3));
                c.assertTrue(a.getFluidState(water).isIn(FluidTags.WATER), "fixture：A 門外一格放水");
                for (int i = 0; i < 3; i++) t.stand(i, heights[i], IN, velocities[i]);
                t.nextTick(() -> {
                    for (int i = 0; i < 3; i++) t.stand(i, heights[i], 0.2, velocities[i]);
                    t.nextTick(() -> {
                        var names = List.of("water", "midJump", "unsupported");
                        for (int i = 0; i < 3; i++) {
                            var player = t.player(i);
                            var expected = World.OVERWORLD.getValue() + "|" + dev.quantumchamber.chamber.ChamberSpaceCoordinates.position(t.frame, M7HomePassageSupport.column(i), heights[i], 0.2)
                                    + "|" + velocities[i];
                            c.assertTrue(expected.equals(seen.get(player.getUuid())), "HAZARD_NOT_CROSSED（" + names.get(i) + "）：passage 的政策不看流體、碰撞與腳下，同 XYZ 同速度到 A：seen="
                                    + seen.get(player.getUuid()) + " expected=" + expected);
                        }
                        c.assertTrue(a.containsFluid(t.player(0).getBoundingBox()), "前提：水的那位 bbox 伸進 A 門外的水");
                        c.assertTrue(capture.matching(Level.WARN, "回程跨越的傳送", t.sid.toString()).isEmpty(), "HAZARD_TRANSFER_WARN：沒有傳送失敗的 WARN");
                        // 到達者留在 A 的門口（全員跨過之後幾個 tick 內就收尾）；green-wip3 實測：在水中／半空的到達者以原生移動搬進艙內會被拒，這裡不搬。
                        t.awaitRemoved(label, () -> {
                            var receipt = t.receipt();
                            c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ALL_CROSSED
                                    && receipt.home().crossed().equals(List.of(t.player(0).getUuid(), t.player(1).getUuid(), t.player(2).getUuid())), "HAZARD_NOT_ALL_CROSSED：" + receipt);
                            t.finish();
                        });
                    });
                });
            }));
        });
    }

    /**
     * 設計稿 10.2 I-3（13 節 T6-5 mutation「Crossed 未確認仍續傳」「騎乘者也傳」）：
     * <ol>
     * <li>兩位同一個 tick 越過中線，第一位的 Crossed 寫出受控失敗（ROLL_FORWARD_PENDING）：第一位已在 A，第二位這個 tick 不得傳送；收斂之後 Crossed＝[第一位]。</li>
     * <li>第二位騎著 armor stand、非參與者，都越過中線：都不傳、沒有傳送失敗的 WARN。</li>
     * <li>第二位下來再越過中線 → 傳送，ALL_CROSSED（Crossed 依順序）。跨越前後投影 ledger、allocation、catalog、discovery 的 hash 與筆數不變，A 的方塊、門與容器不變。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_two_players_one_crosses_one_stays_riding_and_outsiders_never_cross_windows", tickLimit = 1600)
    public void two_players_one_crosses_one_stays_riding_and_outsiders_never_cross(TestContext c) {
        var t = new Trip(c, 2, Direction.NORTH, BlockPos.ORIGIN, 97, true);
        t.guard(() -> {
            var label = "two_players_one_crosses_one_stays_riding_and_outsiders_never_cross";
            var capture = capture(t.hooks);
            var outsider = outsider(c, t.hooks);
            var a = c.getWorld();
            var first = t.player(0);
            var second = t.player(1);
            t.enterFromOutside(List.of(0, 1), () -> t.awaitPassage(label, () -> {
                var rootBefore = M7HomePassageSupport.chamberSnapshot(a, t.frame);
                var storesBefore = M7HomePassageSupport.stores(t.server);
                t.writes.failCrossed = 1;
                t.stand(0, 1, IN, Vec3d.ZERO);
                t.stand(1, 1, IN, Vec3d.ZERO);
                t.nextTick(() -> {
                    t.stand(0, 1, OUT, Vec3d.ZERO);
                    t.stand(1, 1, OUT, Vec3d.ZERO);
                    t.nextTick(() -> {
                        c.assertTrue(M7HomePassageSupport.arrivedAt(t.server, first, t.frame, M7HomePassageSupport.column(0), 1, OUT) && t.writes.crossedAttempts >= 1,
                                "前提：第一位已傳到 A、Crossed 的寫出受控失敗：attempts=" + t.writes.crossedAttempts + " " + first.getPos());
                        c.assertTrue(M7HomePassageSupport.inWorld(second, t.b), "CROSSED_UNCONFIRMED_CONTINUED：Crossed 尚未確認時，同一個 tick 其他參與者不得傳送：world="
                                + second.getServerWorld().getRegistryKey().getValue());
                        t.moveInside(0, a, "第一位移到 A 艙內");
                        t.moveInside(1, t.b, "第二位回到 B 艙內");
                        M7HomeClosureGameTests.until(c, label + "/converged", 400, () -> !t.journal.rollForwardPending(t.sid) && t.row() != null
                                && t.row().home().crossed().equals(List.of(first.getUuid())), t.step(() -> {
                            c.assertTrue(M7HomePassageSupport.inWorld(second, t.b), "CROSSED_UNCONFIRMED_CONTINUED：收斂期間第二位仍在 B");
                            var stand = new ArmorStandEntity(EntityType.ARMOR_STAND, t.b);
                            stand.setNoGravity(true);
                            var seat = dev.quantumchamber.chamber.ChamberSpaceCoordinates.position(t.frame, M7HomePassageSupport.column(1), 1, OUT);
                            stand.refreshPositionAndAngles(seat.x, seat.y, seat.z, 0, 0);
                            c.assertTrue(t.b.spawnEntity(stand), "fixture：B 門口放一個 armor stand");
                            t.hooks.add(stand::discard);
                            move(c, outsider.player(), outsider, t.b, dev.quantumchamber.chamber.ChamberSpaceCoordinates.position(t.frame, 4.5, 1, 3.5), "非參與者原生移動進 B 艙內");
                            t.stand(1, 1, IN, Vec3d.ZERO);
                            M5GameTestSupport.standInDoorway(outsider.player(), t.frame, 4.5, 1, IN, 0, 0, Vec3d.ZERO);
                            var riding = t.counts();
                            t.nextTick(() -> {
                                t.stand(1, 1, OUT, Vec3d.ZERO);
                                c.assertTrue(second.startRiding(stand, true) && second.hasVehicle(), "fixture：第二位騎上 armor stand");
                                M5GameTestSupport.standInDoorway(outsider.player(), t.frame, 4.5, 1, OUT, 0, 0, Vec3d.ZERO);
                                t.nextTick(() -> {
                                    t.requireAdvanced(riding, "騎乘者與非參與者越過中線");
                                    c.assertTrue(M7HomePassageSupport.inWorld(second, t.b) && t.row().home().crossed().size() == 1, "RIDING_PARTICIPANT_TRANSFERRED：騎乘的參與者不傳："
                                            + second.getServerWorld().getRegistryKey().getValue() + " row=" + t.row());
                                    c.assertTrue(M7HomePassageSupport.inWorld(outsider.player(), t.b), "OUTSIDER_TRANSFERRED：非參與者不傳");
                                    c.assertTrue(capture.matching(Level.WARN, "回程跨越的傳送", t.sid.toString()).isEmpty(), "RIDING_TRANSFER_ATTEMPTED：騎乘者與非參與者不在跨越的對象裡（沒有傳送嘗試）");
                                    second.stopRiding();
                                    stand.discard();
                                    move(c, outsider.player(), outsider, a, frontOf(t.frame), "非參與者回到 A");
                                    t.stepAcross(1, () -> {
                                        c.assertTrue(M7HomePassageSupport.arrivedAt(t.server, second, t.frame, M7HomePassageSupport.column(1), 1, OUT), "SECOND_NOT_CROSSED：下來之後第二位照常跨越");
                                        t.moveInside(1, a, "第二位移到 A 艙內");
                                        t.awaitRemoved(label, () -> {
                                            var receipt = t.receipt();
                                            c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ALL_CROSSED
                                                    && receipt.home().crossed().equals(List.of(first.getUuid(), second.getUuid())), "TWO_PLAYERS_NOT_ALL_CROSSED：Crossed 依跨越順序：" + receipt);
                                            c.assertTrue(storesBefore.equals(M7HomePassageSupport.stores(t.server)), "CROSSING_STORES_WRITTEN：投影 ledger、allocation、catalog、discovery 不變");
                                            c.assertTrue(rootBefore.equals(M7HomePassageSupport.chamberSnapshot(a, t.frame)), "CROSSING_WROTE_ROOT：A 的方塊、門與容器不變");
                                            t.finish();
                                        });
                                    });
                                });
                            });
                        }), t.step(() -> { throw new GameTestException("CROSSED_NOT_CONVERGED：Crossed 的 roll-forward 沒有收斂：row=" + t.row() + " current=" + t.journal.allSessions().get(t.sid)); }));
                    });
                });
            }));
        });
    }

    /**
     * 設計稿 10.2（13 節 T6-5 mutation「先存 player 再 checked Crossed」「FAILED_ROLLED_BACK 也寫 Crossed」「TRR 之後仍自動重送」；併入 T6-4 規格 M-2 跨越的一半：
     * 「SEALED(TRR) 寫入被拒待重試時不擁有門」）：
     * <ol>
     * <li>第一位往 A 的原生移動被拒一次（FAILED_ROLLED_BACK）：留在 B、Crossed 不變、WARN 一則；同一個通道再越過中線就傳送，Crossed 確認之後才存 playerdata（Crossed 寫出的當下，
     *     磁碟上的 playerdata 還不是落點）。</li>
     * <li>第二位的移動與回滾都被拒（FAILED_RECOVERY_REQUIRED），同步呼叫期間 testmod 讓 SEALED(TRR) 的寫入被拒（journal 的已終局集合暫時含這個 SID）：列不變、管理員 ERROR 一則、
     *     B 門交還一般開門；參與者與非參與者按門都照一般門、不結案（不擁有門）。</li>
     * <li>退避期滿重試：checked SEALED(TRANSFER_RECOVERY_REQUIRED)、RecoveryRequired＝[第二位]、保留 Crossed 與 timing，ERROR 仍只一則；第二位再越過中線也不重送。</li>
     * </ol>
     * SEALED(TRR) 是永久原因，列留在 journal（不歸檔、不刪除）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_rolled_back_crossing_retries_and_unrecoverable_seals_trr_once_windows", tickLimit = 1800)
    public void rolled_back_crossing_retries_and_unrecoverable_seals_trr_once(TestContext c) {
        var t = new Trip(c, 2, Direction.NORTH, BlockPos.ORIGIN, 98, true);
        t.guard(() -> {
            var label = "rolled_back_crossing_retries_and_unrecoverable_seals_trr_once";
            var capture = capture(t.hooks);
            var outsider = outsider(c, t.hooks);
            var a = c.getWorld();
            var first = t.player(0);
            var second = t.player(1);
            t.enterFromOutside(List.of(0, 1), () -> t.awaitPassage(label, () -> {
                var opened = t.row().home();
                var rollback = M5GameTestSupport.installNativeMoveFault(c, first.getUuid(), World.OVERWORLD, 1, 0, t.hooks);
                t.stepAcross(0, () -> {
                    c.assertTrue(rollback.destinationHits() == 1, "前提：第一位往 A 的原生移動被拒一次（FAILED_ROLLED_BACK）：hits=" + rollback.hits());
                    c.assertTrue(M7HomePassageSupport.inWorld(first, t.b) && t.row().home().crossed().isEmpty(), "ROLLED_BACK_WROTE_CROSSED：回滾之後他留在 B、Crossed 不變：" + t.row());
                    c.assertTrue(capture.matching(Level.WARN, "回程跨越的傳送", t.sid.toString()).size() == 1, "ROLLED_BACK_WARN_MISSING：回滾記一則 WARN");
                    M5TestHooks.NATIVE_MOVE_FAULT.remove(rollback);
                    Object[] atWrite = {"UNSET"};
                    var landing = dev.quantumchamber.chamber.ChamberSpaceCoordinates.position(t.frame, M7HomePassageSupport.column(0), 1, OUT);
                    t.writes.onCrossedWrite = row -> { if ("UNSET".equals(atWrite[0])) atWrite[0] = String.valueOf(savedPos(t.server, first.getUuid())); };
                    t.stepAcross(0, () -> {
                        c.assertTrue(M7HomePassageSupport.arrivedAt(t.server, first, t.frame, M7HomePassageSupport.column(0), 1, OUT) && t.row().home().crossed().equals(List.of(first.getUuid())),
                                "ROLLED_BACK_NOT_RETRIED：回滾之後可在原期限內重試：row=" + t.row());
                        var saved = savedPos(t.server, first.getUuid());
                        c.assertTrue(saved != null && saved.squaredDistanceTo(landing) < 1e-6, "CROSSED_PLAYERDATA_NOT_SAVED：Crossed 確認之後立即存 playerdata（落點）：" + saved);
                        c.assertTrue(!"UNSET".equals(atWrite[0]) && !String.valueOf(landing).equals(atWrite[0]),
                                "PLAYERDATA_SAVED_BEFORE_CROSSED：Crossed 寫出的當下，磁碟上的 playerdata 不得已是落點（先 checked Crossed、再存 playerdata）：atWrite=" + atWrite[0]);
                        t.moveInside(0, a, "第一位移到 A 艙內");
                        var trr = M5GameTestSupport.installNativeMoveFault(c, second.getUuid(), World.OVERWORLD, 1, 1, t.hooks);
                        t.stand(1, 1, IN, Vec3d.ZERO);
                        t.nextTick(() -> {
                            t.stand(1, 1, OUT, Vec3d.ZERO);
                            var row = t.row();
                            var before = t.counts();
                            @SuppressWarnings("unchecked") var terminated = (java.util.Set<UUID>) M4CandidateTestAccess.get(t.journal, "terminated");
                            terminated.add(t.sid);
                            try { HomePassage.tick(t.server, row); }
                            finally { terminated.remove(t.sid); }
                            var after = t.counts();
                            c.assertTrue(after.advanced() == before.advanced() + 1 && trr.destinationHits() == 1 && trr.otherHits() == 1,
                                    "前提：同步呼叫推進一次，第二位的移動與回滾都被拒（FAILED_RECOVERY_REQUIRED）：hits=" + trr.hits() + " before=" + before + " after=" + after);
                            c.assertTrue(row.equals(t.row()) && row.equals(t.journal.allSessions().get(t.sid)), "前提：SEALED(TRR) 的寫入被拒（journal 沒有改變）：" + t.row());
                            c.assertTrue(trrErrors(capture, t) == 1, "TRR_ERROR_NOT_ONCE：進入 TRR 時一則管理員 ERROR（帶解除路徑）：" + trrErrors(capture, t));
                            c.assertTrue(M7HomePassageSupport.doorIs(t.b, t.frame, ChamberDoorService.DoorState.OPEN), "TRR_PENDING_DOOR_NOT_RELEASED：寫入被拒待重試時 B 門交還一般開門："
                                    + M7HomePassageSupport.door(t.b, t.frame));
                            move(c, outsider.player(), outsider, t.b, frontOf(t.frame), "非參與者原生移動到 B 艙外");
                            requireParticipantPasses(c, t.b, t.frame, t.connection(1), t.journal, t.sid, t.receipts(), "TRR_PENDING_OWNED：寫入被拒待重試時參與者按門照一般門、不結案");
                            requirePasses(c, t.b, t.frame, outsider, "TRR_PENDING_OWNED：寫入被拒待重試時非參與者按門照一般門");
                            requireNoBusy(c, outsider, "TRR_PENDING_BUSY：不擁有門時不顯示 chamber_busy");
                            move(c, outsider.player(), outsider, a, frontOf(t.frame), "非參與者回到 A");
                            var pending = t.counts();
                            M7HomeClosureGameTests.until(c, label + "/sealed", 300, () -> t.row() != null && t.row().state() == SessionState.SEALED, t.step(() -> {
                                t.requireAdvanced(pending, "SEALED(TRR) 寫入的退避期");
                                var sealed = t.row();
                                c.assertTrue(sealed.home().sealedReason().orElse(null) == Seal.TRANSFER_RECOVERY_REQUIRED && sealed.home().recoveryRequired().equals(List.of(second.getUuid()))
                                        && sealed.home().crossed().equals(List.of(first.getUuid())) && sealed.home().passageOpenedAtGameTime() == opened.passageOpenedAtGameTime()
                                        && sealed.home().passageExpiresAtGameTime() == opened.passageExpiresAtGameTime() && sealed.equals(t.journal.allSessions().get(t.sid)),
                                        "TRR_NOT_SEALED：checked SEALED(TRANSFER_RECOVERY_REQUIRED)、RecoveryRequired＝[他]、保留 Crossed 與 timing：" + sealed);
                                c.assertTrue(trrErrors(capture, t) == 1, "TRR_ERROR_NOT_ONCE：每 instance 一則：" + trrErrors(capture, t));
                                c.assertTrue(M7HomePassageSupport.inWorld(second, t.b), "TRR_RESENT：不重送、不拉回");
                                t.stepAcross(1, () -> {
                                    c.assertTrue(M7HomePassageSupport.inWorld(second, t.b) && trr.hits() == 2, "TRR_RESENT：SEALED(TRR) 之後不自動重送：hits=" + trr.hits() + " world="
                                            + second.getServerWorld().getRegistryKey().getValue());
                                    t.finish();
                                });
                            }), t.step(() -> { throw new GameTestException("TRR_NOT_SEALED：退避期滿之後沒有 checked SEALED(TRR)：row=" + t.row()); }));
                        });
                    });
                });
            }));
        });
    }

    /**
     * 設計稿 10.2（T4 :261；13 節 T6-5 mutation「READY 期間 B LOW 不呼叫 onEntryStopped」）：READY 期間 B 斷電 → HomePassage 呼叫 {@code onEntryStopped}，回程終局 owner
     * mint ENTRY_STOPPED(LOW) 收尾；同一座艙的下一趟 READY 期間 B 的一格牆被拆掉 → ENTRY_STOPPED(INVALID)。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_ready_b_low_or_invalid_calls_entry_stopped_windows", tickLimit = 1200)
    public void ready_b_low_or_invalid_calls_entry_stopped(TestContext c) {
        var t = new Trip(c, 1, Direction.NORTH, BlockPos.ORIGIN, 99, true);
        t.guard(() -> {
            var label = "ready_b_low_or_invalid_calls_entry_stopped";
            var power = t.frame.controllerPos().offset(t.frame.outwardFacing());
            t.hooks.add(() -> ChamberProtectionService.get().authorizedMutation(() -> t.b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3)));
            t.enterFromOutside(List.of(0), () -> t.awaitPassage(label + "/low", () -> {
                var low = t.counts();
                ChamberProtectionService.get().authorizedMutation(() -> t.b.setBlockState(power, Blocks.AIR.getDefaultState(), 3));
                t.awaitRemoved(label + "/low", "ENTRY_STOPPED_LOW_NOT_MINTED", () -> {
                    t.requireAdvanced(low, "B 斷電");
                    requireEntryStopped(c, t, HomeSessionRecord.Signal.LOW, "ENTRY_STOPPED_LOW_NOT_MINTED");
                    ChamberProtectionService.get().authorizedMutation(() -> t.b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3));
                    t.moveInside(0, c.getWorld(), "參與者回到 A 艙內");
                    t.next(100, true);
                    t.enterFromOutside(List.of(0), () -> t.awaitPassage(label + "/invalid", () -> {
                        var wall = ChamberGeometry.localToWorld(t.frame, 0, 3, 3);
                        var original = t.b.getBlockState(wall);
                        t.hooks.add(() -> { if (!t.b.getBlockState(wall).equals(original)) ChamberProtectionService.get().authorizedMutation(() -> t.b.setBlockState(wall, original, 3)); });
                        var invalid = t.counts();
                        ChamberProtectionService.get().authorizedMutation(() -> t.b.setBlockState(wall, Blocks.AIR.getDefaultState(), 3));
                        // B 結構失效時回程終局 owner 凍結 ENTRY_STOPPED(INVALID) 之後保留結案與占用（T4：B 端點不是 exact 合法投影時不收尾），所以先看凍結的 CLOSE，再放回牆收尾。
                        M7HomeClosureGameTests.until(c, label + "/invalid-latched", 40, () -> t.row() != null && t.row().home().closeIntent() instanceof Close, t.step(() -> {
                            t.requireAdvanced(invalid, "B 結構失效");
                            var latched = t.row().home().closeIntent();
                            c.assertTrue(latched instanceof Close k && k.reason() == CloseReason.ENTRY_STOPPED && k.evidence() instanceof HomeSessionRecord.EntryStopped evidence
                                    && evidence.signal() == HomeSessionRecord.Signal.INVALID, "ENTRY_STOPPED_INVALID_NOT_MINTED：READY 期間 B 結構失效由回程終局 owner mint ENTRY_STOPPED(INVALID)：" + latched);
                            ChamberProtectionService.get().authorizedMutation(() -> t.b.setBlockState(wall, original, 3));
                            t.awaitRemoved(label + "/invalid", () -> {
                                requireEntryStopped(c, t, HomeSessionRecord.Signal.INVALID, "ENTRY_STOPPED_INVALID_NOT_MINTED");
                                t.finish();
                            });
                        }), t.step(() -> { throw new GameTestException("ENTRY_STOPPED_INVALID_NOT_MINTED：B 結構失效之後 40 tick 內沒有凍結 CLOSE：row=" + t.row()); }));
                    }));
                });
            }));
        });
    }

    /**
     * 設計稿 10.2（含 X6；13 節 T6-5 mutation「跨越前的 A 重驗改用快取」「startup 重開 READY（同 JVM）」；併入 T6-2 品質 M-6：開服集合不以反射改寫）：
     * <ol>
     * <li>跨越前同步注入 UNKNOWN（設 registry 的 loadError → 同步呼叫 → 還原；READY 期間票已延到 expires）：推進一次但不跨、不加時、不寫 stop、不釋票。</li>
     * <li>解除之後第一位照常跨越。READY 中 A 停用（registry 正式入口）：停止跨越（第二位越過中線也不傳），ROOT_DISABLED 收尾，已跨者留 A、Crossed 保留。</li>
     * <li>A 重新啟用、同一座艙的下一趟 READY：以 HomePassage 的測試登記入口把 SID 當成開服當下的 READY → HomePassage 持續推進但不跨。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_crossing_reverifies_root_and_startup_ready_never_reopens_windows", tickLimit = 1800)
    public void crossing_reverifies_root_and_startup_ready_never_reopens(TestContext c) {
        var t = new Trip(c, 2, Direction.NORTH, BlockPos.ORIGIN, 101, true);
        t.guard(() -> {
            var label = "crossing_reverifies_root_and_startup_ready_never_reopens";
            var a = c.getWorld();
            var first = t.player(0);
            var second = t.player(1);
            t.enterFromOutside(List.of(0, 1), () -> t.awaitPassage(label, () -> {
                var opened = t.row().home();
                t.stand(0, 1, IN, Vec3d.ZERO);
                t.nextTick(() -> {
                    t.stand(0, 1, OUT, Vec3d.ZERO);
                    var row = t.row();
                    c.assertTrue(M7HomePassageSupport.rootTickets(t.server, t.sid) > 0, "前提：READY 期間 A 準備票延到 expires 仍持有");
                    var before = t.counts();
                    var registry = ChamberRegistryState.get(t.server);
                    var original = M4CandidateTestAccess.get(registry, "loadError");
                    M4CandidateTestAccess.set(registry, "loadError", "M7_T65_ROOT_UNKNOWN：testmod 讓跨越前的 checkRoot 回 UNKNOWN");
                    try {
                        c.assertTrue(HomeEndpointAuthority.checkRoot(t.server, t.root, false) == HomeEndpointAuthority.RootStatus.UNKNOWN, "前提：注入期間 checkRoot 是 UNKNOWN");
                        HomePassage.tick(t.server, row);
                    } finally {
                        M4CandidateTestAccess.set(registry, "loadError", original);
                    }
                    var after = t.counts();
                    c.assertTrue(after.ticks() == before.ticks() + 1 && after.advanced() == before.advanced() + 1, "前提（R3-M1）：同步呼叫真的推進一次：before=" + before + " after=" + after);
                    c.assertTrue(M7HomePassageSupport.inWorld(first, t.b) && t.row().home().crossed().isEmpty(), "ROOT_UNKNOWN_CROSSED：跨越前原艙核對 UNKNOWN 時不得跨越（不能以快取放行）："
                            + first.getServerWorld().getRegistryKey().getValue() + " row=" + t.row());
                    c.assertTrue(t.row().home().passageExpiresAtGameTime() == opened.passageExpiresAtGameTime() && t.row().home().stopReason().isEmpty()
                            && M7HomePassageSupport.rootTickets(t.server, t.sid) > 0, "ROOT_UNKNOWN_EXTENDED_OR_RELEASED：UNKNOWN 不加時、不寫 stop、不釋放 A 準備票：" + t.row());
                    t.moveInside(0, t.b, "第一位回到 B 艙內");
                    t.nextTick(() -> t.stepAcross(0, () -> {
                        c.assertTrue(M7HomePassageSupport.arrivedAt(t.server, first, t.frame, M7HomePassageSupport.column(0), 1, OUT) && t.row().home().crossed().equals(List.of(first.getUuid())),
                                "前提：UNKNOWN 解除之後第一位照常跨越：row=" + t.row());
                        t.moveInside(0, a, "第一位移到 A 艙內");
                        var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(t.server).registry());
                        t.hooks.add(() -> lifecycle.setEnabled(t.chamber, true));
                        c.assertTrue(lifecycle.setEnabled(t.chamber, false), "READY 中 A 停用（registry 正式入口，同步通知原艙停用防線）");
                        t.stepAcross(1, () -> {
                            c.assertTrue(M7HomePassageSupport.inWorld(second, t.b), "X6_CROSSED_AFTER_ROOT_DISABLED：A 停用之後停止跨越");
                            t.awaitRemoved(label + "/disabled", "X6_ROOT_DISABLED_NOT_CLOSED", () -> {
                                var receipt = t.receipt();
                                c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ROOT_DISABLED
                                        && receipt.home().crossed().equals(List.of(first.getUuid())) && receipt.home().passageExpiresAtGameTime() == opened.passageExpiresAtGameTime(),
                                        "X6_ROOT_DISABLED_NOT_CLOSED：READY 中 A 停用以 ROOT_DISABLED 收尾，保留 Crossed 與原 timing：" + receipt);
                                c.assertTrue(first.getServerWorld() == t.server.getOverworld(), "X6：已跨者留 A");
                                c.assertTrue(lifecycle.setEnabled(t.chamber, true), "A 重新啟用");
                                t.moveInside(1, a, "第二位回到 A 艙內");
                                t.next(102, true);
                                t.enterFromOutside(List.of(0, 1), () -> t.awaitPassage(label + "/startup", () -> {
                                    M7HomePassageSupport.registerStartupReady(t.server, t.sid);
                                    var startup = t.counts();
                                    t.stepAcross(0, () -> {
                                        t.requireAdvanced(startup, "開服集合內的 READY");
                                        c.assertTrue(M7HomePassageSupport.inWorld(first, t.b) && t.row().home().crossed().isEmpty(),
                                                "STARTUP_READY_REOPENED：開服當下就是 READY 的通道本 instance 不推進、不跨越：" + first.getServerWorld().getRegistryKey().getValue());
                                        t.closeOut(label + "/startup", t::finish);
                                    });
                                }));
                            });
                        });
                    }));
                });
            }));
        });
    }

    /**
     * 設計稿 2.4 C-1、5.4 X8、10.2（13 節 T6-5 mutation「unconfirmed 時仍跨」）：READY 期間另一個 UniverseId 的 catalog 配置寫出讀回受控失敗一次，catalog 未確認：參與者越過中線也
     * 不跨、不封存、不加時，也不走持久錯配的處置；HomePassage 自己的收斂確認 catalog 之後續跨，ALL_CROSSED 收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_passage_waits_while_catalog_unconfirmed_windows", tickLimit = 1600)
    public void passage_waits_while_catalog_unconfirmed(TestContext c) {
        var t = new Trip(c, 1, Direction.NORTH, BlockPos.ORIGIN, 103, true);
        t.guard(() -> {
            var label = "passage_waits_while_catalog_unconfirmed";
            var capture = capture(t.hooks);
            var first = t.player(0);
            t.enterFromOutside(List.of(0), () -> t.awaitPassage(label, () -> {
                var opened = t.row().home();
                var authorities = CollapseAuthorities.get(t.server);
                t.hooks.add(() -> healCatalog(t.server));
                var fault = installCatalogReadbackFault(c, t.hooks);
                var written = authorities.allocateOrVerifyCatalog(UniverseId.of(UUID.randomUUID()), CollapseAuthorities.AvailabilityPolicy.EAGER_ONLY);
                c.assertTrue(authorities.catalogRecord(t.entry.universeId()).status() == CollapseAuthorities.Lookup.Status.WAIT,
                        "CATALOG_FAULT_NOT_APPLIED（前提）：另一筆 catalog 配置的寫出讀回失敗、catalog 未確認：" + written.status());
                var start = t.counts();
                t.stepAcross(0, () -> {
                    t.requireAdvanced(start, "catalog 未確認期間");
                    c.assertTrue(M7HomePassageSupport.inWorld(first, t.b) && t.row().home().crossed().isEmpty(), "CATALOG_UNCONFIRMED_CROSSED：catalog 未確認時不跨越");
                    var row = t.row();
                    c.assertTrue(M7HomePassageSupport.ready(row, t.journal, t.sid) && row.home().passageExpiresAtGameTime() == opened.passageExpiresAtGameTime() && row.home().stopReason().isEmpty(),
                            "CATALOG_UNCONFIRMED_NOT_WAITING：catalog 未確認時不封存、不停止、不加時：" + row);
                    c.assertTrue(capture.marked(Level.WARN, MARKER, "B 權威不是 VALID", t.sid.toString()).isEmpty(), "CATALOG_UNCONFIRMED_TREATED_AS_PERSISTENT：未確認的寫入是技術等待");
                    M7HomeClosureGameTests.until(c, label + "/converged", 450, () -> authorities.catalogRecord(t.entry.universeId()).status() != CollapseAuthorities.Lookup.Status.WAIT,
                            t.step(() -> {
                                c.assertTrue(M7HomePassageSupport.ready(t.row(), t.journal, t.sid), "收斂期間仍是 READY：" + t.row());
                                t.stepAcross(0, () -> {
                                    c.assertTrue(M7HomePassageSupport.arrivedAt(t.server, first, t.frame, M7HomePassageSupport.column(0), 1, OUT), "CATALOG_CONVERGED_NOT_CROSSED：收斂之後續跨："
                                            + first.getServerWorld().getRegistryKey().getValue());
                                    t.moveInside(0, t.server.getOverworld(), "到達者移到 A 艙內");
                                    t.awaitRemoved(label, t::finish);
                                });
                            }), t.step(() -> {
                                healCatalog(t.server);
                                throw new GameTestException("CATALOG_NOT_CONVERGED_BY_PASSAGE：PASSAGE 沒有收斂 catalog（技術等待要由 HomePassage 自己收斂）：row=" + t.row());
                            }));
                });
            }));
        });
    }

    /**
     * X7（設計稿 2.8 末段、5.4；13 節 T6-5 mutation「READY 中票遺失不重取」）：READY 期間 {@code /reload}（{@code HomeRootTickets.closeAll} 關掉 A 準備票、清空 retry）→ HomePassage
     * 下一個 tick 以探測重取、之後持續持有；expires 不變，參與者照常跨越、ALL_CROSSED 收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_reload_during_ready_reacquires_root_ticket_and_crossing_continues_windows", tickLimit = 900)
    public void reload_during_ready_reacquires_root_ticket_and_crossing_continues(TestContext c) {
        var t = new Trip(c, 1, Direction.NORTH, BlockPos.ORIGIN, 104, true);
        t.guard(() -> {
            var label = "reload_during_ready_reacquires_root_ticket_and_crossing_continues";
            var first = t.player(0);
            t.enterFromOutside(List.of(0), () -> t.awaitPassage(label, () -> {
                var opened = t.row().home();
                c.assertTrue(M7HomePassageSupport.rootTickets(t.server, t.sid) > 0, "前提：READY 期間持有 A 準備票");
                M7HomePassageSupport.reload(t.server);
                c.assertTrue(M7HomePassageSupport.rootTickets(t.server, t.sid) == 0, "前提：/reload 關掉 A 準備票");
                int reloadAt = t.server.getTicks();
                M7HomeClosureGameTests.until(c, label + "/reacquired", 10, () -> M7HomePassageSupport.rootTickets(t.server, t.sid) > 0, t.step(() -> {
                    c.assertTrue(t.server.getTicks() - reloadAt <= 3, "READY_RELOAD_NOT_REACQUIRED：/reload 之後下一個 tick 就重取：reload=" + reloadAt + " now=" + t.server.getTicks());
                    t.hold(5, () -> {
                        if (M7HomePassageSupport.rootTickets(t.server, t.sid) == 0) throw new GameTestException("READY_RELOAD_TICKET_DROPPED：重取之後持續持有 A 準備票");
                    }, () -> {
                        c.assertTrue(t.row().home().passageExpiresAtGameTime() == opened.passageExpiresAtGameTime(), "READY_RELOAD_EXTENDED：重取不加時：" + t.row());
                        t.stepAcross(0, () -> {
                            c.assertTrue(M7HomePassageSupport.arrivedAt(t.server, first, t.frame, M7HomePassageSupport.column(0), 1, OUT), "READY_RELOAD_CROSSING_STOPPED：重取之後照常跨越："
                                    + first.getServerWorld().getRegistryKey().getValue());
                            t.moveInside(0, t.server.getOverworld(), "到達者移到 A 艙內");
                            t.awaitRemoved(label, t::finish);
                        });
                    });
                }), t.step(() -> { throw new GameTestException("READY_RELOAD_NOT_REACQUIRED：/reload 之後 10 tick 內沒有重取：refs=" + M7HomePassageSupport.rootTickets(t.server, t.sid)); }));
            }));
        });
    }

    /**
     * 併入 T6-3 規格 M-1（A 準備票租期最後一 tick 的 READY）與 T6-4 規格 M-1（{@code owns} 的 CloseIntent／StopReason 條件的見證）：
     * <ol>
     * <li>延遲 FULL 擋住第一張 A 準備票，直到取得之後第 199 個 tick（租期最後一 tick）才放行：READY 在那一 tick 提交；之後的 tick A 準備票仍持有（HomePassage 在提交的同一步換新票，
     *     下一個 START 的 refresh 把它延到 expires；沒有換票時原票在原租期到時被收回、排 200 tick 的 retry，T6-5 green-wip1 實測）。</li>
     * <li>READY 列 checked latch 原艙停止的同一個 callback（HomePassage 還沒推進）：參與者按門照一般門、不結案，非參與者照一般門、沒有 chamber_busy；之後 ROOT_DISABLED 收尾。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_ready_at_last_lease_tick_keeps_root_ticket_windows", tickLimit = 1200)
    public void ready_at_last_lease_tick_keeps_root_ticket(TestContext c) {
        var t = new Trip(c, 1, Direction.NORTH, BlockPos.ORIGIN, 105, true);
        t.guard(() -> {
            var label = "ready_at_last_lease_tick_keeps_root_ticket";
            var outsider = outsider(c, t.hooks);
            M7HomePassageSupport.blockRootFull(t.sid, 1, t.hooks);
            t.enterFromOutside(List.of(0), () -> M7HomeClosureGameTests.until(c, label + "/acquired", 40, () -> M7HomePassageSupport.rootTickets(t.server, t.sid) > 0, t.step(() -> {
                // 票在上一個 END tick 取得（這個回呼在本 tick 的 END 之前）。
                int acquiredAt = t.server.getTicks() - 1;
                M7HomeClosureGameTests.until(c, label + "/last-tick", 230, () -> t.server.getTicks() >= acquiredAt + 199, t.step(() -> {
                    c.assertTrue(t.server.getTicks() == acquiredAt + 199 && M7HomePassageSupport.rootTickets(t.server, t.sid) > 0
                            && M7HomePassageSupport.collapsing(t.row(), t.journal, t.sid) && M7HomeProbe.rootFullBlockedLeases(t.sid) == 1,
                            "前提：A 準備票租期的最後一 tick、票仍在、被延遲 FULL 擋住：now=" + t.server.getTicks() + " acquired=" + acquiredAt + " row=" + t.row());
                    long unblockedAt = t.server.getOverworld().getTime();
                    M7HomeProbe.unblockRootFull(t.sid);
                    t.nextTick(() -> {
                        var row = t.row();
                        c.assertTrue(M7HomePassageSupport.ready(row, t.journal, t.sid) && row.home().passageOpenedAtGameTime() >= unblockedAt
                                && row.home().passageOpenedAtGameTime() <= unblockedAt + 1, "LEASE_BOUNDARY_READY_NOT_AT_LAST_TICK（前提）：READY 在 A 準備票租期最後一 tick 提交：" + row
                                + " unblockedAt=" + unblockedAt);
                        t.hold(6, () -> {
                            if (M7HomePassageSupport.rootTickets(t.server, t.sid) == 0)
                                throw new GameTestException("ROOT_TICKET_LOST_AT_LEASE_BOUNDARY：READY 在租期最後一 tick 提交時 A 準備票要延到 expires，不得在原租期到時收回：now="
                                        + t.server.getTicks() + " acquired=" + acquiredAt);
                        }, () -> {
                            var passable = ChamberDoorService.DoorState.passable(t.frame.outwardFacing());
                            c.assertTrue(M7HomePassageSupport.doorIs(t.b, t.frame, passable) && t.server.getTicks() > acquiredAt + 205, "前提：passable 量子膜、已過原租期");
                            var ready = t.row();
                            var stopped = M7HomeClosureGameTests.withStop(ready, RootReason.ROOT_DISABLED, t.server.getOverworld().getTime());
                            c.assertTrue(t.pages.exclusiveOperation(t.sid, () -> t.journal.commitHomeRollForward(t.server, ready, stopped)).committed(), "fixture：READY 列 checked latch 原艙停止");
                            requireParticipantPasses(c, t.b, t.frame, t.connection(0), t.journal, t.sid, t.receipts(), "STOP_SAME_TICK_OWNED：latch 的同一個 callback，參與者按門照一般門、不結案");
                            move(c, outsider.player(), outsider, t.b, frontOf(t.frame), "非參與者原生移動到 B 艙外");
                            requirePasses(c, t.b, t.frame, outsider, "STOP_SAME_TICK_OWNED：latch 的同一個 callback，非參與者按門照一般門");
                            requireNoBusy(c, outsider, "STOP_SAME_TICK_BUSY：期間外不顯示 chamber_busy");
                            move(c, outsider.player(), outsider, c.getWorld(), frontOf(t.frame), "非參與者回到 A");
                            t.awaitRemoved(label, () -> {
                                var receipt = t.receipt();
                                c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ROOT_DISABLED, "前提：ROOT_DISABLED 收尾：" + receipt);
                                t.finish();
                            });
                        });
                    });
                }), t.step(() -> { throw new GameTestException("LEASE_BOUNDARY_WAIT：等不到租期最後一 tick：row=" + t.row()); }));
            }), t.step(() -> { throw new GameTestException("PREPARE_TICKET_NOT_ACQUIRED：DORMANT 續行之後 PREPARE 沒有取 A 準備票：row=" + t.row()); })));
        });
    }

    /** 收據的結案是 ENTRY_STOPPED、DoorGoal OPEN、evidence 的訊號是 {@code signal}。 */
    private static void requireEntryStopped(TestContext c, Trip t, HomeSessionRecord.Signal signal, String marker) {
        var receipt = t.receipt();
        c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ENTRY_STOPPED
                && k.evidence() instanceof HomeSessionRecord.EntryStopped evidence && evidence.signal() == signal, marker + "：READY 期間 B 的訊號 " + signal + " 由回程終局 owner mint ENTRY_STOPPED："
                + receipt);
    }

    /** TRANSFER_RECOVERY_REQUIRED 的管理員 ERROR（帶解除路徑）的則數。 */
    private static int trrErrors(LogCapture capture, Trip t) {
        return capture.matching(Level.ERROR, "SEALED(TRANSFER_RECOVERY_REQUIRED)", "解除佔地", t.sid.toString()).size();
    }

    /** A 的 registry 紀錄（testmod 反射讀；只比對、不寫）。 */
    private static Object registryRecord(net.minecraft.server.MinecraftServer server, UUID chamber) {
        return ((java.util.Map<?, ?>) M4CandidateTestAccess.get(ChamberRegistryState.get(server).registry(), "records")).get(chamber);
    }

    /** 磁碟上這位玩家的 playerdata 記的位置（{@code Pos}）；檔案不存在時為 null。 */
    private static Vec3d savedPos(net.minecraft.server.MinecraftServer server, UUID player) {
        var file = server.getSavePath(net.minecraft.util.WorldSavePath.PLAYERDATA).resolve(player + ".dat");
        try {
            if (!java.nio.file.Files.exists(file)) return null;
            var pos = net.minecraft.nbt.NbtIo.readCompressed(file, net.minecraft.nbt.NbtSizeTracker.ofUnlimitedBytes()).getList("Pos", net.minecraft.nbt.NbtElement.DOUBLE_TYPE);
            return pos.size() == 3 ? new Vec3d(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2)) : null;
        } catch (java.io.IOException failure) { throw new GameTestException("playerdata 讀取失敗：" + failure); }
    }

    /** catalog 寫出的讀回受控失敗一次（{@code M5TestHooks.CATALOG_READBACK_FAULT}；比照 {@code M5GameTestSupport.installHook}：hooks 與 test 結束時都移除）。 */
    private static M5TestHooks.CheckedReadFault installCatalogReadbackFault(TestContext c, M2CorridorGameTests.TestHooks hooks) {
        var fault = new M5TestHooks.CheckedReadFault(M5CollapseDiskEvidence.CATALOG, 0, 1, "M7 T6-5 GameTest 受控：catalog 寫出之後的讀回失敗");
        var test = M5GameTestSupport.gameTestState(c);
        hooks.add(() -> M5TestHooks.CATALOG_READBACK_FAULT.remove(fault));
        test.addListener(new net.minecraft.test.TestListener() {
            @Override public void onStarted(net.minecraft.test.GameTestState state) { }
            @Override public void onPassed(net.minecraft.test.GameTestState state, net.minecraft.test.TestRunContext context) { M5TestHooks.CATALOG_READBACK_FAULT.remove(fault); }
            @Override public void onFailed(net.minecraft.test.GameTestState state, net.minecraft.test.TestRunContext context) { M5TestHooks.CATALOG_READBACK_FAULT.remove(fault); }
            @Override public void onRetry(net.minecraft.test.GameTestState last, net.minecraft.test.GameTestState next, net.minecraft.test.TestRunContext context) { }
        });
        M5TestHooks.CATALOG_READBACK_FAULT.install(fault, test);
        return fault;
    }

    /** 測試收尾：catalog 仍未確認時清掉它的收斂退避（testmod 反射）再收斂一次（比照 {@code healLedger}）；仍未確認時不丟出。 */
    private static void healCatalog(net.minecraft.server.MinecraftServer server) {
        var authorities = CollapseAuthorities.get(server);
        if (authorities.catalogRecord(UniverseId.of(UUID.randomUUID())).status() != CollapseAuthorities.Lookup.Status.WAIT) return;
        ((dev.quantumchamber.collapse.CollapseBackoff) M4CandidateTestAccess.get(authorities, "catalogBackoff")).reset();
        authorities.convergeIfNeeded(CollapseAuthorities.Authority.CATALOG);
    }

    // ---------------------------------------------------------------- helpers

    /**
     * 參與者真互動之後的結案：互動受理（HANDLED → {@code onUse} 回 SUCCESS），列立即凍結 PARTICIPANT_CLOSED（或已收尾移除），之後收尾移除；收據的 CLOSE 是 PARTICIPANT_CLOSED、
     * DoorGoal CLOSE_IF_CLEAR_ELSE_OPEN、actor 與 Phase 相符。之後執行 {@code then}。
     */
    private static void requireParticipantClosed(TestContext c, M7HomePassageSupport.Dormant d, ActionResult result, ServerPlayerEntity actor, Phase phase, String label,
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
        var before = M7HomePassageSupport.door(b, frame);
        var result = use(b, frame, connection.player());
        var target = wasOpen ? ChamberDoorService.DoorState.CLOSED : ChamberDoorService.DoorState.OPEN;
        c.assertTrue(result.isAccepted() && M7HomePassageSupport.doorIs(b, frame, target), marker + "：門照一般門切換：result=" + result + " before=" + before + " after="
                + M7HomePassageSupport.door(b, frame));
    }

    /**
     * T6-5（T6-4 品質 M-2）：參與者按門要照一般門（{@link #requirePasses}），而且不是參與者關門：同一個 helper、同一個 marker 內另核 checked 與 current 列都不變、收據有無不變。
     * 門口淨空時 PARTICIPANT_CLOSE 的關門與一般門的切換結果相同，只看門分不出兩者。
     */
    private static void requireParticipantPasses(TestContext c, ServerWorld b, ChamberFrame frame, ConnectedGameTestPlayer connection, SessionRecoveryState journal, UUID sid,
            HomeReceiptStore receipts, String marker) {
        var flushed = journal.allFlushedSessions().get(sid);
        var current = journal.allSessions().get(sid);
        boolean receipt = hasReceipt(receipts, sid, marker);
        requirePasses(c, b, frame, connection, marker);
        var flushedAfter = journal.allFlushedSessions().get(sid);
        c.assertTrue(java.util.Objects.equals(flushed, flushedAfter) && java.util.Objects.equals(current, journal.allSessions().get(sid)) && hasReceipt(receipts, sid, marker) == receipt,
                marker + "（照一般門，不是參與者關門）：參與者按門不得結案、不得改變列或收據：before=" + flushed + " after=" + flushedAfter);
    }

    private static void requireParticipantPasses(TestContext c, M7HomePassageSupport.Dormant d, ConnectedGameTestPlayer connection, String marker) {
        requireParticipantPasses(c, d.p.b, d.p.frame, connection, d.journal, d.sid, d.p.receipts(), marker);
    }

    private static HomeReceiptStore receipts(net.minecraft.server.MinecraftServer server) {
        try { return new HomeReceiptStore(server.getSavePath(net.minecraft.util.WorldSavePath.ROOT)); }
        catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
    }

    private static boolean hasReceipt(HomeReceiptStore receipts, UUID sid, String marker) {
        try { return receipts.lookup(sid).isPresent(); }
        catch (java.io.IOException failure) { throw new GameTestException(marker + "：收據讀取失敗：" + failure); }
    }

    /** 以 {@code connection} 的玩家真互動開關一次 B 門，要求拒絕（{@code onUse} 回 FAIL）、門不變；{@code busy} 時另要求 actionbar 是 {@code chamber_busy}，否則不得有。 */
    private static void requireRefused(TestContext c, ServerWorld b, ChamberFrame frame, ConnectedGameTestPlayer connection, boolean busy, String marker) {
        overlayKeys(connection);
        var before = M7HomePassageSupport.door(b, frame);
        var result = use(b, frame, connection.player());
        var after = M7HomePassageSupport.door(b, frame);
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

    private static int tickets(M7HomePassageSupport.Dormant d) { return M7HomePassageSupport.rootTickets(d.server, d.sid); }

    private static boolean collapsing(M7HomePassageSupport.Dormant d) { return M7HomePassageSupport.collapsing(d.row(), d.journal, d.sid); }

    private static boolean doorIs(M7HomePassageSupport.Dormant d, ChamberDoorService.DoorState target) { return M7HomePassageSupport.doorIs(d.p.b, d.p.frame, target); }

    private static boolean sealedDoor(M7HomePassageSupport.Dormant d) { return doorIs(d, ChamberDoorService.DoorState.sealed(d.p.frame.outwardFacing())); }

    private static String door(M7HomePassageSupport.Dormant d) { return M7HomePassageSupport.door(d.p.b, d.p.frame); }
}
