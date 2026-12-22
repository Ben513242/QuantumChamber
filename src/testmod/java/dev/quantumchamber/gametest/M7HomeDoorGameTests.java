package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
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
import dev.quantumchamber.universe.UniverseRegistryState;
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
 * 段名與類別名是 controller 的決定）；T6-5、T6-6 的新案也放這個類別（T6-6：永久封存、AUTHORITY_UNREADABLE、Q3，與 {@code inspectEntry} 注入的 arm 表 {@link EntryAuthorityFault}）。
 * batch 一律 {@code m7_home_door_<案>_windows}（Ubuntu 不選到）。T6-6 起「前提」類斷言以 {@code M7_T65_PRECONDITION}、fixture 斷言以 {@code M7_T65_FIXTURE} 開頭（T6-5 品質 M-7）。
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
                                "M7_T65_PRECONDITION：前提：HOME_CHECK_WAIT，仍擁有 B 門（sealed 量子膜）：door=" + door(d) + " row=" + d.row());
                        var actor = d.player();
                        c.assertTrue(actor.getServerWorld() == d.p.b, "M7_T65_PRECONDITION：前提：參與者在 exact B");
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
                M7HomePassageSupport.requireNoReady(d, "M7_T65_PRECONDITION：前提：延遲 FULL 讓 PREPARE 維持");
                var actor = d.player();
                // 參與者走出 B 艙、站在同一個 B world 的門外兩格（不在門口 25 格內，膜規則照樣是 sealed），在同一個 callback 內關門。
                move(c, actor, d.p.f.players.getFirst(), d.p.b, frontOf(d.p.frame), "參與者原生移動到 B 艙外（門外兩格）");
                c.assertTrue(actor.getServerWorld() == d.p.b && !inside(d.p.frame, actor) && sealedDoor(d), "M7_T65_PRECONDITION：前提：參與者在 exact B、不在艙內，門仍是 sealed：door=" + door(d));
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
                            c.assertTrue(second.p.b.spawnEntity(stand), "M7_T65_FIXTURE：fixture：門口放一個 armor stand");
                            second.hooks.add(stand::discard);
                            var player = second.player();
                            c.assertTrue(player.getServerWorld() == second.p.b && inside(second.p.frame, player), "M7_T65_PRECONDITION：前提：參與者在 B 艙內");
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
                c.assertTrue(sealedDoor(d), "M7_T65_PRECONDITION：前提：同一個 callback 內門仍是 sealed：door=" + door(d));
                requireRefused(c, d.p.b, d.p.frame, outsider, true, "INSIDER_NON_PARTICIPANT_OPENED：B 艙內的非參與者按門也要拒絕、門不變（不提供原艙門的開門讓他離開）");
                d.nextTick(() -> {
                    c.assertTrue(doorIs(d, ChamberDoorService.DoorState.OPEN), "M7_T65_PRECONDITION：前提：B 艙內有非參與者時，膜規則把門改為一般開門：door=" + door(d));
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
     * <li>恢復供電、參與者留在艙內不移動 → 自動回到 PREPARE（1.3.3 S11；原本要走出再走進。延遲 FULL 擋住）：期間內非參與者被拒（對照）；</li>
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
                    c.assertTrue(!e.b.isReceivingRedstonePower(e.frame.controllerPos()), "M7_T65_PRECONDITION：前提：B 已斷電");
                    M7HomeClosureGameTests.until(c, label + "/cleaned", 900, () -> M7HomePassageSupport.cleanedCollapsing(e.homeRow(), e.journal, e.pages, sid), e.step(() -> {
                        var waiting = M7HomePassageSupport.counts(sid);
                        e.hold(3, () -> {
                            if (M7HomePassageSupport.rootTickets(e.server, sid) != 0) throw new GameTestException("WAITING_TOOK_ROOT_TICKET：B 斷電等待時不取 A 準備票");
                        }, () -> {
                            M7HomePassageSupport.requireAdvanced(c, sid, waiting, "B 斷電等待");
                            c.assertTrue(e.inB(player), "M7_T65_PRECONDITION：前提：參與者已返還到 B 艙內");
                            requireParticipantPasses(c, e.b, e.frame, e.f.players.getFirst(), e.journal, sid, receipts(e.server),
                                    "WAITING_PARTICIPANT_INTERCEPTED：B 斷電等待時參與者按門照一般門、不結案");
                            c.assertTrue(e.homeRow() != null && e.homeRow().state() == SessionState.COLLAPSING && e.homeRow().home().closeIntent() instanceof None,
                                    "WAITING_PARTICIPANT_INTERCEPTED：B 斷電等待時參與者按門不結案：row=" + e.homeRow());
                            move(c, visitor, outsider, e.b, frontOf(e.frame), "非參與者原生移動到 B 艙外");
                            requirePasses(c, e.b, e.frame, outsider, "WAITING_OUTSIDER_INTERCEPTED：B 斷電等待時非參與者按門照一般門");
                            requireNoBusy(c, outsider, "WAITING_OUTSIDER_BUSY：期間外不顯示 chamber_busy");
                            move(c, visitor, outsider, e.a, frontOf(e.frame), "非參與者回到 A");
                            ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3));
                            // 1.3.3 S11（H1-1）：恢復供電之後參與者留在 B 艙內、不移動，回程自動回到 PREPARE（原本要走出再走進）。
                            var stood = player.getPos();
                            e.nextTick(() -> {
                                c.assertTrue(e.inB(player) && player.getPos().equals(stood), "M7_T65_PRECONDITION：前提：恢復供電之後參與者留在 B 艙內、沒有移動");
                                var sealedState = ChamberDoorService.DoorState.sealed(e.frame.outwardFacing());
                                M7HomeClosureGameTests.until(c, label + "/prepare", 40, () -> M7HomePassageSupport.rootTickets(e.server, sid) > 0
                                        && M7HomePassageSupport.doorIs(e.b, e.frame, sealedState), e.step(() -> {
                                    move(c, visitor, outsider, e.b, insideB(e.frame), "非參與者原生移動進 B 艙內");
                                    requireRefused(c, e.b, e.frame, outsider, true, "PREPARE_OUTSIDER_NOT_REFUSED：恢復之後的 PREPARE 期間非參與者按門被拒（對照）");
                                    e.nextTick(() -> sealedSubScenario(c, e, sid, label, capture, outsider));
                                }), e.step(() -> { throw new GameTestException("WAITING_NOT_RESUMED：恢復供電之後（參與者留在艙內）沒有自動回到 PREPARE：row=" + e.homeRow() + " door="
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
        c.assertTrue(M7HomePassageSupport.doorIs(e.b, e.frame, ChamberDoorService.DoorState.OPEN), "M7_T65_PRECONDITION：前提：B 艙內有非參與者，PREPARE 的門是一般開門：door="
                + M7HomePassageSupport.door(e.b, e.frame));
        var corner = ChamberGeometry.localToWorld(e.frame, 1, 1, 0);
        var cornerState = e.b.getBlockState(corner);
        ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(corner, Blocks.STONE.getDefaultState(), 3));
        e.hooks.add(() -> { if (!e.b.getBlockState(corner).equals(cornerState)) ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(corner, cornerState, 3)); });
        var row = e.homeRow();
        var h = row.home();
        var sealed = new HomeSessionRecord(sid, row.chamberUuid(), row.rootAnchor(), row.entryEndpoint(), row.participants(), row.spaceLeases(), SessionState.SEALED,
                new Home(h.selection(), h.committedAtGameTime(), -1, -1, List.of(), List.of(), Optional.empty(), -1, new None(), Optional.of(Seal.AUTHORITY_UNREADABLE)));
        c.assertTrue(e.pages.exclusiveOperation(sid, () -> e.journal.commitHomeRollForward(e.server, row, sealed)).committed(), "M7_T65_FIXTURE：fixture：列 checked 進入 SEALED(AUTHORITY_UNREADABLE)");
        e.nextTick(() -> {
            ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(corner, cornerState, 3));
            c.assertTrue(!capture.marked(Level.INFO, MARKER, "回程進入 SEALED", sid.toString()).isEmpty()
                    && !capture.marked(Level.WARN, MARKER, "回程的 B 門", "進入 SEALED", sid.toString()).isEmpty(),
                    "SEALED_CLOSE_NOT_PENDING（前提）：HomePassage 進入 SEALED 的關門因門板不完整而待套用（WARN 字句是回程的 B 門）：infos="
                            + capture.marked(Level.INFO, MARKER, sid.toString()).size());
            c.assertTrue(M7HomePassageSupport.doorIs(e.b, e.frame, ChamberDoorService.DoorState.OPEN), "M7_T65_PRECONDITION：前提：待套用的關門還沒套上，門仍是一般開門：door="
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
        c.assertTrue(e.pages.exclusiveOperation(sid, () -> e.journal.commitHomeRollForward(e.server, row, stopped)).committed(), "M7_T65_FIXTURE：fixture：原艙停止 checked latch");
        e.nextTick(() -> {
            var closing = e.homeRow();
            c.assertTrue(closing != null && closing.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ROOT_DISABLED && fault.failures() >= 1,
                    "M7_T65_PRECONDITION：前提：回程終局 owner 已凍結 CLOSE，checked 移除受控失敗、列仍在：row=" + closing + " failures=" + fault.failures());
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
                c.assertTrue(!d.pages.operationInProgress(d.sid) && inside(d.p.frame, actor), "M7_T65_PRECONDITION：前提：沒有進行中的操作，參與者在 B 艙內");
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
                                "M7_T65_PRECONDITION：前提：HOME_CHECK_WAIT，sealed 量子膜：door=" + door(d));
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
     * <li>T6-6：SEALED 寫入被拒（下一趟；{@link #sealRejectedSubScenario}）：B 門一般開門、照一般門，參與者開關門不取消；待重試期間的根事件讓這筆封存放棄、記 ERROR。</li>
     * <li>T6-6 fix1：待重試的 SEALED(AUTHORITY_UNREADABLE) 在交回程終局 owner 時放棄（下一趟；{@link #sealAbandonedOnYieldSubScenario}），ERROR 是可重試字句。</li>
     * </ol>
     * RED：{@code QUARANTINE_RESUMED_NOT_OWNED}。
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
                        "M7_T65_PRECONDITION：前提：READY 提交被拒（WARN），READY_PAUSED 時 B 門交還一般開門：door=" + door(d));
                var paused = d.counts();
                move(c, outsider.player(), outsider, d.p.b, insideB(d.p.frame), "非參與者原生移動進 B 艙內");
                requireParticipantPasses(c, d, participant, "READY_PAUSE_OWNED：READY 被拒之後的退避期內參與者按門照一般門");
                requirePasses(c, d.p.b, d.p.frame, outsider, "READY_PAUSE_OWNED：READY 被拒之後的退避期內非參與者按門照一般門");
                requireNoBusy(c, outsider, "READY_PAUSE_BUSY：暫停期間不顯示 chamber_busy");
                c.assertTrue(collapsing(d) && d.row().home().closeIntent() instanceof None, "READY_PAUSE_OWNED：暫停期間參與者按門不結案：row=" + d.row());
                // M-1：退避期內 B 斷電、退回 WAITING，再恢復供電、參與者走出再走進。
                ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(power, Blocks.AIR.getDefaultState(), 3));
                d.nextTick(() -> {
                    c.assertTrue(!capture.marked(Level.INFO, MARKER, "閘門不再成立", d.sid.toString()).isEmpty(), "M7_T65_PRECONDITION：前提：退避期內 B 斷電，退回 WAITING");
                    ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3));
                    d.leaveB();
                    d.nextTick(() -> {
                        d.enterB();
                        d.hold(2, () -> { }, () -> {
                            c.assertTrue(capture.marked(Level.INFO, MARKER, "回程 PREPARE（閘門成立", d.sid.toString()).size() == 2 && d.server.getTicks() < refusedAt + 190,
                                    "M7_T65_PRECONDITION：前提：退避期內重新進 PREPARE：prepares=" + capture.marked(Level.INFO, MARKER, "回程 PREPARE（閘門成立", d.sid.toString()).size() + " refusedAt=" + refusedAt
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
        c.assertTrue(d.journal.quarantine(d.sid), "M7_T65_FIXTURE：fixture：隔離這個 SID（收斂受控失敗而維持）");
        // 隔離的同一個 callback（HomePassage 還沒推進到暫停）：攔截自己看 journal 的隔離，門已不被擁有，參與者按門照一般門（passable → 關上）。
        requireParticipantPasses(c, d, participant, "QUARANTINE_SAME_TICK_OWNED：隔離開始的同一個 tick，參與者按門照一般門、不結案");
        var start = d.counts();
        d.nextTick(() -> {
            c.assertTrue(d.journal.quarantinedSessions().contains(d.sid) && doorIs(d, ChamberDoorService.DoorState.OPEN),
                    "M7_T65_PRECONDITION：前提：隔離中 passable 交還一般開門：door=" + door(d));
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
                        "M7_T65_FIXTURE：fixture：原艙停止的 roll-forward 寫出受控失敗、尚未確認：" + pending.status());
                requireRefused(c, d.p.b, d.p.frame, participant, false, "ROLL_FORWARD_PARTICIPANT_NOT_REFUSED：roll-forward 尚未確認時參與者按門拒絕、門不變");
                requireRefused(c, d.p.b, d.p.frame, outsider, false, "ROLL_FORWARD_OUTSIDER_NOT_REFUSED：roll-forward 尚未確認時非參與者按門拒絕、門不變、不顯示 chamber_busy");
                c.assertTrue(row.equals(d.row()), "roll-forward 尚未確認時 checked 列不變：row=" + d.row());
                d.writes.failStops = false;
                move(c, outsider.player(), outsider, c.getWorld(), frontOf(d.p.frame), "非參與者離開 B");
                M7HomeClosureGameTests.until(c, label + "/closed", 400, () -> d.row() == null && !d.journal.allSessions().containsKey(d.sid)
                        && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(d.server, d.p.chamber), d.step(() -> {
                    c.assertTrue(d.writes.kinds().contains("stop:ROOT_DISABLED guard=true") && d.writes.kinds().contains("remove guard=true"),
                            "roll-forward 收斂之後以原艙停止結案移除：" + d.writes.kinds());
                    sealRejectedSubScenario(c, d, label, outsider, participant);
                }), d.step(() -> { throw new GameTestException("ROLL_FORWARD_NOT_CLOSED：roll-forward 收斂之後沒有結案移除：row=" + d.journal.allSessions().get(d.sid)); }));
            }), d.step(() -> { throw new GameTestException("QUARANTINE_NOT_RESUMED：解除故障之後隔離沒有收斂或 passable 沒有重新套用：door=" + door(d)); }));
        });
    }

    /**
     * {@link #home_b_prepare_pause_releases_door_and_passes} 的第 5 步（T6-6：plan :570「SEALED 寫入被拒」，T6-4 D7 延後項、T6-4 規格 M-2 封存的一半；T6-5 規格 M-1 的放棄 log）：同一座艙的
     * 下一趟，B 的 Controller 換成另一個 Chamber UUID（ENTRY_AUTHORITY_INVALID）。PREPARE 閘門那一個 tick 以同步呼叫推進、testmod 讓進入 SEALED 的寫入被拒：列不變、B 門一般開門；
     * 參與者與非參與者按門都照一般門（參與者開關門不取消、不結案）、沒有 chamber_busy。待重試期間原艙停止 checked latch：回程終局 owner 以 ROOT_DISABLED 收尾，這筆封存放棄、記一則
     * ERROR（已知限制，使用者 2026-11-30 裁示）。
     */
    private static void sealRejectedSubScenario(TestContext c, M7HomePassageSupport.Dormant first, String label, ConnectedGameTestPlayer outsider, ConnectedGameTestPlayer participant) {
        var capture = capture(first.hooks);
        first.leaveB();
        var d = new M7HomePassageSupport.Dormant(first, 109);
        var controller = (ChamberControllerBlockEntity) d.p.b.getBlockEntity(d.p.frame.controllerPos());
        var chamberUuid = controller.chamberUuid();
        controller.setChamberUuid(UUID.randomUUID());
        d.hooks.add(() -> controller.setChamberUuid(chamberUuid));
        d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/seal-collapsing", 20, () -> collapsing(d), d.step(() -> {
            var row = d.row();
            var before = d.counts();
            rejectingWrites(d.journal, d.sid, () -> HomePassage.tick(d.server, row));
            c.assertTrue(d.counts().advanced() == before.advanced() + 1 && row.equals(d.row()) && !capture.marked(Level.WARN, MARKER, "寫入 SEALED", "REJECTED", d.sid.toString()).isEmpty(),
                    "M7_T65_PRECONDITION：前提：PREPARE 遇 ENTRY_AUTHORITY_INVALID、進入 SEALED 的寫入被拒（同步呼叫推進一次、列不變）：row=" + d.row());
            c.assertTrue(doorIs(d, ChamberDoorService.DoorState.OPEN), "SEAL_PENDING_DOOR_NOT_RELEASED：SEALED 寫入被拒時 B 門交還一般開門：door=" + door(d));
            move(c, outsider.player(), outsider, d.p.b, insideB(d.p.frame), "非參與者原生移動進 B 艙內");
            requireParticipantPasses(c, d, participant, "SEAL_PENDING_OWNED：SEALED 寫入被拒待重試時參與者按門照一般門、不取消");
            requirePasses(c, d.p.b, d.p.frame, outsider, "SEAL_PENDING_OWNED：SEALED 寫入被拒待重試時非參與者按門照一般門");
            requireNoBusy(c, outsider, "SEAL_PENDING_BUSY：不擁有門時不顯示 chamber_busy");
            c.assertTrue(collapsing(d) && d.row().home().closeIntent() instanceof None, "SEAL_PENDING_OWNED：待重試期間參與者按門不結案：row=" + d.row());
            move(c, outsider.player(), outsider, c.getWorld(), frontOf(d.p.frame), "非參與者離開 B");
            var pending = d.row();
            var stopped = M7HomeClosureGameTests.withStop(pending, RootReason.ROOT_DISABLED, d.server.getOverworld().getTime());
            c.assertTrue(d.pages.exclusiveOperation(d.sid, () -> d.journal.commitHomeRollForward(d.server, pending, stopped)).committed(), "M7_T65_FIXTURE：fixture：待重試期間原艙停止 checked latch");
            // 回程終局 owner 收尾要 B 是 exact 合法投影：B 端點先恢復（HomePassage 交出回程時照樣放棄待重試的封存）。
            controller.setChamberUuid(chamberUuid);
            // 這個 tick 的 HomePassage 已由上面的同步呼叫推進過，回程終局 owner 在同一個 END tick 就收尾移除：HomePassage 下一個 tick 丟掉這個 SID 的簿記時記放棄的 ERROR。
            M7HomeClosureGameTests.until(c, label + "/seal-abandoned", 200, () -> d.row() == null && !d.journal.allSessions().containsKey(d.sid)
                    && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(d.server, d.p.chamber), d.step(() -> d.nextTick(() -> {
                // T6-6 fix1（品質 M-1）：列已移除時放棄的 ERROR 也帶 chamber。
                c.assertTrue(capture.matching(Level.ERROR, "SEALED(ENTRY_AUTHORITY_INVALID) 的寫入被拒之後一直沒有確認", "沒有落盤", d.sid.toString(), "chamber=" + pending.chamberUuid()).size() == 1,
                        "SEAL_ABANDON_NOT_LOGGED：待重試的封存被根事件蓋過時記一則 ERROR（已知限制，帶 chamber）：" + capture.matching(Level.ERROR, d.sid.toString()));
                sealAbandonedOnYieldSubScenario(c, d, label);
            })), d.step(() -> { throw new GameTestException("SEAL_PENDING_NOT_CLOSED：待重試期間原艙停止之後沒有結案移除：row=" + d.journal.allSessions().get(d.sid)); }));
        }), d.step(() -> { throw new GameTestException("DORMANT_EDGE_NOT_COMMITTED：B 端點持久錯配時 DORMANT 也要提交 COLLAPSING：row=" + d.row()); })));
    }

    /**
     * {@link #home_b_prepare_pause_releases_door_and_passes} 的第 6 步（T6-6 fix1 規格 M-3、品質 M-7）：同一座艙的下一趟，PREPARE 閘門那一個 tick testmod 讓這個 B 端點的
     * {@code inspectEntry} 回 AUTHORITY_UNREADABLE、以同步呼叫推進、進入 SEALED 的寫入被拒（待重試的 SEALED(AUTHORITY_UNREADABLE)）。同一個 callback 原艙停止 checked latch；
     * 注入還在時回程終局 owner 等 B 恢復、保留結案，HomePassage 下一次推進交回程終局 owner 時放棄這筆封存、記一則 ERROR（字句是可重試原因，不寫「永久原因」）。解除注入之後收尾移除，
     * 放棄的 ERROR 仍只一則。
     */
    private static void sealAbandonedOnYieldSubScenario(TestContext c, M7HomePassageSupport.Dormant first, String label) {
        var capture = capture(first.hooks);
        first.leaveB();
        var d = new M7HomePassageSupport.Dormant(first, 112);
        String abandoned = "SEALED(AUTHORITY_UNREADABLE) 的寫入被拒之後一直沒有確認";
        d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/yield-collapsing", 20, () -> collapsing(d), d.step(() -> {
            EntryAuthorityFault.arm(c, d.p.entry, HomeEndpointAuthority.EntryStatus.AUTHORITY_UNREADABLE, d.hooks);
            var row = d.row();
            var before = d.counts();
            rejectingWrites(d.journal, d.sid, () -> HomePassage.tick(d.server, row));
            c.assertTrue(d.counts().advanced() == before.advanced() + 1 && row.equals(d.row()) && !capture.marked(Level.WARN, MARKER, "寫入 SEALED", "REJECTED", d.sid.toString()).isEmpty(),
                    "M7_T65_PRECONDITION：前提：PREPARE 遇 AUTHORITY_UNREADABLE、進入 SEALED 的寫入被拒（同步呼叫推進一次、列不變）：row=" + d.row());
            var stopped = M7HomeClosureGameTests.withStop(row, RootReason.ROOT_DISABLED, d.server.getOverworld().getTime());
            c.assertTrue(d.pages.exclusiveOperation(d.sid, () -> d.journal.commitHomeRollForward(d.server, row, stopped)).committed(), "M7_T65_FIXTURE：fixture：待重試期間原艙停止 checked latch");
            M7HomeClosureGameTests.until(c, label + "/yield-abandoned", 20, () -> errors(capture, d.sid, abandoned) > 0, d.step(() -> {
                c.assertTrue(errors(capture, d.sid, abandoned, "回程已交回程終局 owner", "可重試", "chamber=" + row.chamberUuid()) == 1
                                && errors(capture, d.sid, "的寫入被拒之後一直沒有確認", "永久原因") == 0,
                        "SEAL_ABANDON_YIELD_NOT_LOGGED：交回程終局 owner 時放棄待重試的 SEALED(AUTHORITY_UNREADABLE)，一則可重試字句的 ERROR（不寫永久原因）："
                                + capture.matching(Level.ERROR, d.sid.toString()));
                c.assertTrue(d.row() != null && d.journal.allSessions().containsKey(d.sid),
                        "M7_T65_PRECONDITION：前提：注入還在時回程終局 owner 保留結案（這則 ERROR 是 HomePassage 交出時記的，不是列移除時）：row=" + d.row());
                EntryAuthorityFault.disarm(d.p.entry);
                M7HomeClosureGameTests.until(c, label + "/yield-closed", 200, () -> d.row() == null && !d.journal.allSessions().containsKey(d.sid)
                        && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(d.server, d.p.chamber), d.step(() -> d.nextTick(() -> {
                    c.assertTrue(errors(capture, d.sid, "的寫入被拒之後一直沒有確認") == 1, "SEAL_ABANDON_TWICE：放棄的 ERROR 只一則（列移除時不再記）："
                            + capture.matching(Level.ERROR, d.sid.toString()));
                    d.finish();
                })), d.step(() -> { throw new GameTestException("SEAL_PENDING_NOT_CLOSED：解除注入之後沒有結案移除：row=" + d.journal.allSessions().get(d.sid)); }));
            }), d.step(() -> { throw new GameTestException("SEAL_ABANDON_YIELD_NOT_LOGGED：待重試期間原艙停止，HomePassage 交回程終局 owner 時沒有放棄、記 ERROR：row=" + d.row()
                    + " errors=" + capture.matching(Level.ERROR, d.sid.toString())); }));
        }), d.step(() -> { throw new GameTestException("DORMANT_EDGE_NOT_COMMITTED：走進 B 之後沒有提交 COLLAPSING：row=" + d.row()); })));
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
                        c.assertTrue(after.ticks() == before.ticks() + 1 && after.advanced() == before.advanced() + 1, "M7_T65_PRECONDITION：前提（R3-M1）：到期那一 tick 的同步呼叫真的推進一次：before=" + before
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
            c.assertTrue(M5GameTestSupport.doorAll(a, t.frame, false, MembraneState.NONE) && !t.f.controller().rearmRequiresPlayerClose(), "M7_T65_PRECONDITION：前提：A 門關著、A 沒有上鎖");
            t.f.power();
            c.assertTrue(a.isReceivingRedstonePower(t.frame.controllerPos()) && t.player(0).hasStatusEffect(ModEffects.QUANTUM_STATE), "M7_T65_PRECONDITION：前提：A 供電、到達者有剩餘藥效");
            Object[] before = new Object[2];
            t.enterFromOutside(List.of(0), () -> t.awaitPassage(label, () -> {
                // 跨越之前（READY、A 已供電一段時間，registry 的電位欄已反映）記下 A 的方塊、門、容器與 registry 紀錄。
                // T7-3 Step 1：快照之前封住快照最底層（測試環境的水，見 sealSnapshotFloor）；判定不變。
                M7HomePassageSupport.sealSnapshotFloor(a, t.frame);
                before[0] = M7HomePassageSupport.chamberSnapshot(a, t.frame);
                before[1] = registryRecord(t.server, t.chamber);
                // 1.4.0 W5：一個 tick 就到門外很遠不算走過，仍在 B，收到恰一則提示；之後走回來再走出去照常跨越。
                t.stand(0, 1, IN, Vec3d.ZERO);
                t.nextTick(() -> { M5GameTestSupport.hud(t.connection(0)); t.stand(0, 1, -4, Vec3d.ZERO); t.nextTick(() -> {
                var told = M5GameTestSupport.hud(t.connection(0));
                c.assertTrue(M7HomePassageSupport.inWorld(t.player(0), t.b) && told.overlays().equals(List.of("message.quantumchamber.passage_not_crossed")),
                        "W5_NOT_CROSSED_HINT：瞬移到門外仍在 B，提示走回艙內再走一次：" + t.player(0).getServerWorld().getRegistryKey().getValue() + " " + told);
                t.stepAcross(0, () -> {
                var rootBefore = before[0];
                var registryBefore = before[1];
                var player = t.player(0);
                c.assertTrue(M7HomePassageSupport.arrivedAt(t.server, player, t.frame, M7HomePassageSupport.column(0), 1, OUT), "ARRIVAL_NOT_MOVED：參與者越過中線之後在 A 的同 XYZ："
                        + player.getServerWorld().getRegistryKey().getValue() + " " + player.getPos() + " row=" + t.row());
                c.assertTrue(t.f.controller().rearmRequiresPlayerClose(), "ARRIVAL_A_NOT_LATCHED：對 A 發起跨越之前要在同一步驟設定 A 的 latch（v1.6 A 事件 3）");
                // G2 J1（spec 6.2「M7 回家」）：穿膜回家記一次，Returns=1、LastSession 是這一趟。
                var home = ExplorationGameTestSupport.journalOf(player).home();
                c.assertTrue(home.filter(entry -> entry.returns() == 1 && entry.lastSession().equals(t.sid)).isPresent(), "JOURNAL_HOME_NOT_RECORDED：回家之後 Returns=1：" + home);
                // G2 J3（spec 6.2「M7 回家」）：穿膜回家發放「平安回家」。
                c.assertTrue(ExplorationGameTestSupport.advancementDone(player, "safe_return"), "JOURNAL_SAFE_RETURN_NOT_GRANTED：回家之後達成平安回家："
                        + ExplorationGameTestSupport.advancementsDone(player));
                t.moveInside(0, a, "到達者移到 A 艙內（有藥效、A 供電、門關著）");
                t.awaitRemoved(label, () -> {
                    var receipt = t.receipt();
                    c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ALL_CROSSED, "M7_T65_PRECONDITION：前提：全員跨過之後 ALL_CROSSED 收尾：" + receipt);
                    var rootNow = M7HomePassageSupport.chamberSnapshot(a, t.frame);
                    c.assertTrue(rootBefore.equals(rootNow), "ARRIVAL_WROTE_ROOT：A 的方塊、門與容器不變（latch 欄不計）：diff=" + M7HomePassageSupport.snapshotDiff(rootBefore, rootNow, t.frame));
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
                }); });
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
                "M7_T65_PRECONDITION：前提（" + facing + "）：A 斷電（checkRoot 要求電位時是 LOW）");
        t.enterFromOutside(List.of(0), () -> t.awaitPassage(label + "/" + facing, () -> t.stepAcross(0, () -> {
            var player = t.player(0);
            c.assertTrue(M7HomePassageSupport.arrivedAt(t.server, player, t.frame, M7HomePassageSupport.column(0), 1, OUT), "FACING_NOT_CROSSED（" + facing + "）：越過 B 門板中線之後在 A 的同 XYZ："
                    + player.getServerWorld().getRegistryKey().getValue() + " " + player.getPos() + " row=" + t.row());
            c.assertTrue(HomeEndpointAuthority.checkRoot(t.server, t.root, true) == HomeEndpointAuthority.RootStatus.LOW, "M7_T65_PRECONDITION：前提（" + facing + "）：跨越時 A 仍斷電");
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
                c.assertTrue(a.getFluidState(water).isIn(FluidTags.WATER), "M7_T65_FIXTURE：fixture：A 門外一格放水");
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
                        c.assertTrue(a.containsFluid(t.player(0).getBoundingBox()), "M7_T65_PRECONDITION：前提：水的那位 bbox 伸進 A 門外的水");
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
     * <li>T6-6（T6-5 規格 M-2）：兩位同一個 tick 越過中線，同步呼叫期間 Crossed 的寫入被拒（journal 不變）：第一位已在 A、Crossed 沒有記下，第二位這個 tick 不得傳送；兩位回到 B 艙內。</li>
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
                // T7-3 Step 1：快照之前封住快照最底層（測試環境的水，見 sealSnapshotFloor）；判定不變。
                M7HomePassageSupport.sealSnapshotFloor(a, t.frame);
                var rootBefore = M7HomePassageSupport.chamberSnapshot(a, t.frame);
                var storesBefore = M7HomePassageSupport.stores(t.server);
                // T6-6（T6-5 規格 M-2，m5「Crossed 未確認仍續傳」的殺手）：兩位同一個 tick 越過中線，同步呼叫期間 Crossed 的寫入被拒（journal 不變，A 準備票仍授權）：第一位已傳到 A、
                // Crossed 沒有記下；第二位這個 tick 不得傳送。之後兩位都回到 B 艙內，照原本的步驟。
                t.stand(0, 1, IN, Vec3d.ZERO);
                t.stand(1, 1, IN, Vec3d.ZERO);
                t.nextTick(() -> {
                    t.stand(0, 1, OUT, Vec3d.ZERO);
                    t.stand(1, 1, OUT, Vec3d.ZERO);
                    var rejected = t.row();
                    var before = t.counts();
                    rejectingWrites(t.journal, t.sid, () -> HomePassage.tick(t.server, rejected));
                    c.assertTrue(t.counts().advanced() == before.advanced() + 1 && M7HomePassageSupport.arrivedAt(t.server, first, t.frame, M7HomePassageSupport.column(0), 1, OUT)
                                    && rejected.equals(t.row()) && rejected.equals(t.journal.allSessions().get(t.sid)),
                            "M7_T65_PRECONDITION：前提：同步呼叫推進一次、第一位已傳到 A、Crossed 的寫入被拒（列不變）：row=" + t.row() + " " + first.getPos());
                    c.assertTrue(M7HomePassageSupport.inWorld(second, t.b), "CROSSED_REJECTED_CONTINUED：Crossed 的寫入被拒時，同一個 tick 其他參與者不得傳送：world="
                            + second.getServerWorld().getRegistryKey().getValue());
                    // G2 J1（spec 6.2「寫入沒有確認時不記」）：Crossed 的寫入被拒，第一位已在 A，但不記回家。
                    c.assertTrue(ExplorationGameTestSupport.journalOf(first).home().isEmpty(), "JOURNAL_RECORDED_A_REJECTED_CROSSING：Crossed 被拒時不記回家："
                            + ExplorationGameTestSupport.journalOf(first));
                    t.moveInside(0, t.b, "第一位回到 B 艙內（Crossed 沒有記下）");
                    t.moveInside(1, t.b, "第二位回到 B 艙內");
                    t.nextTick(() -> twoPlayersCrossedPending(c, t, label, capture, outsider, rootBefore, storesBefore));
                });
            }));
        });
    }

    /** {@link #two_players_one_crosses_one_stays_riding_and_outsiders_never_cross} 的第 1～3 步（Crossed 寫出受控失敗、騎乘、非參與者、ALL_CROSSED）。 */
    private static void twoPlayersCrossedPending(TestContext c, Trip t, String label, LogCapture capture, ConnectedGameTestPlayer outsider, java.util.Map<String, Object> rootBefore,
            java.util.Map<String, Object> storesBefore) {
        var a = c.getWorld();
        var first = t.player(0);
        var second = t.player(1);
        // 兩層區塊只為了保留 T6-5 原本的縮排（這一段由原方法整段移入，內容不變）。
        {
            {
                t.writes.failCrossed = 1;
                t.stand(0, 1, IN, Vec3d.ZERO);
                t.stand(1, 1, IN, Vec3d.ZERO);
                t.nextTick(() -> {
                    t.stand(0, 1, OUT, Vec3d.ZERO);
                    t.stand(1, 1, OUT, Vec3d.ZERO);
                    t.nextTick(() -> {
                        c.assertTrue(M7HomePassageSupport.arrivedAt(t.server, first, t.frame, M7HomePassageSupport.column(0), 1, OUT) && t.writes.crossedAttempts >= 1,
                                "M7_T65_PRECONDITION：前提：第一位已傳到 A、Crossed 的寫出受控失敗：attempts=" + t.writes.crossedAttempts + " " + first.getPos());
                        c.assertTrue(M7HomePassageSupport.inWorld(second, t.b), "CROSSED_UNCONFIRMED_CONTINUED：Crossed 尚未確認時，同一個 tick 其他參與者不得傳送：world="
                                + second.getServerWorld().getRegistryKey().getValue());
                        // G2 J1（spec 6.2「寫入沒有確認時不記」）：Crossed 寫出待確認（ROLL_FORWARD_PENDING），第一位已在 A，但不記回家。
                        c.assertTrue(ExplorationGameTestSupport.journalOf(first).home().isEmpty(), "JOURNAL_RECORDED_A_PENDING_CROSSING：Crossed 待確認時不記回家："
                                + ExplorationGameTestSupport.journalOf(first));
                        t.moveInside(0, a, "第一位移到 A 艙內");
                        t.moveInside(1, t.b, "第二位回到 B 艙內");
                        M7HomeClosureGameTests.until(c, label + "/converged", 400, () -> !t.journal.rollForwardPending(t.sid) && t.row() != null
                                && t.row().home().crossed().equals(List.of(first.getUuid())), t.step(() -> {
                            c.assertTrue(M7HomePassageSupport.inWorld(second, t.b), "CROSSED_UNCONFIRMED_CONTINUED：收斂期間第二位仍在 B");
                            // G2 J1（spec 9-2 的已知限制）：Crossed 收斂之後也不補記第一位的回家。
                            c.assertTrue(ExplorationGameTestSupport.journalOf(first).home().isEmpty(), "JOURNAL_BACKFILLED_AFTER_CONVERGENCE：收斂之後不補記："
                                    + ExplorationGameTestSupport.journalOf(first));
                            var stand = new ArmorStandEntity(EntityType.ARMOR_STAND, t.b);
                            stand.setNoGravity(true);
                            var seat = dev.quantumchamber.chamber.ChamberSpaceCoordinates.position(t.frame, M7HomePassageSupport.column(1), 1, OUT);
                            stand.refreshPositionAndAngles(seat.x, seat.y, seat.z, 0, 0);
                            c.assertTrue(t.b.spawnEntity(stand), "M7_T65_FIXTURE：fixture：B 門口放一個 armor stand");
                            t.hooks.add(stand::discard);
                            move(c, outsider.player(), outsider, t.b, dev.quantumchamber.chamber.ChamberSpaceCoordinates.position(t.frame, 4.5, 1, 3.5), "非參與者原生移動進 B 艙內");
                            // M8 T10：回程的通道開著時，外人按 B 的 Controller 照舊只看到這座艙已有旅程；一般門的字句不用在回程。
                            var opened = t.row();
                            overlayKeys(outsider);
                            var pressed = M5GameTestSupport.interact(t.b, t.frame.controllerPos(), outsider.player());
                            var told = overlayKeys(outsider);
                            c.assertTrue(!pressed.isAccepted() && told.equals(List.of(BUSY)) && opened.equals(t.row())
                                            && M7HomePassageSupport.doorIs(t.b, t.frame, ChamberDoorService.DoorState.passable(t.frame.outwardFacing())),
                                    "HOME_CONTROLLER_PROMPT：回程的通道期間，外人按 B 的 Controller 被拒、門與列不變，只有 chamber_busy：" + pressed + " " + told);
                            t.stand(1, 1, IN, Vec3d.ZERO);
                            M5GameTestSupport.standInDoorway(outsider.player(), t.frame, 4.5, 1, IN, 0, 0, Vec3d.ZERO);
                            var riding = t.counts();
                            t.nextTick(() -> {
                                t.stand(1, 1, OUT, Vec3d.ZERO);
                                c.assertTrue(second.startRiding(stand, true) && second.hasVehicle(), "M7_T65_FIXTURE：fixture：第二位騎上 armor stand");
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
                                        // G2 J1（spec 6.2「M7 回家」）：寫入確認的第二位記一次回家；第一位始終沒有。
                                        var secondHome = ExplorationGameTestSupport.journalOf(second).home();
                                        c.assertTrue(secondHome.filter(entry -> entry.returns() == 1 && entry.lastSession().equals(t.sid)).isPresent()
                                                && ExplorationGameTestSupport.journalOf(first).home().isEmpty(), "JOURNAL_HOME_WRONG：第二位 Returns=1、第一位沒有回家紀錄："
                                                + secondHome + " " + ExplorationGameTestSupport.journalOf(first));
                                        t.moveInside(1, a, "第二位移到 A 艙內");
                                        t.awaitRemoved(label, () -> {
                                            var receipt = t.receipt();
                                            c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ALL_CROSSED
                                                    && receipt.home().crossed().equals(List.of(first.getUuid(), second.getUuid())), "TWO_PLAYERS_NOT_ALL_CROSSED：Crossed 依跨越順序：" + receipt);
                                            c.assertTrue(storesBefore.equals(M7HomePassageSupport.stores(t.server)), "CROSSING_STORES_WRITTEN：投影 ledger、allocation、catalog、discovery 不變");
                                            var rootNow = M7HomePassageSupport.chamberSnapshot(a, t.frame);
                                            c.assertTrue(rootBefore.equals(rootNow), "CROSSING_WROTE_ROOT：A 的方塊、門與容器不變：diff=" + M7HomePassageSupport.snapshotDiff(rootBefore, rootNow, t.frame));
                                            t.finish();
                                        });
                                    });
                                });
                            });
                        }), t.step(() -> { throw new GameTestException("CROSSED_NOT_CONVERGED：Crossed 的 roll-forward 沒有收斂：row=" + t.row() + " current=" + t.journal.allSessions().get(t.sid)); }));
                    });
                });
            }
        }
    }

    /**
     * 設計稿 10.2（13 節 T6-5 mutation「先存 player 再 checked Crossed」「FAILED_ROLLED_BACK 也寫 Crossed」「TRR 之後仍自動重送」；併入 T6-4 規格 M-2 跨越的一半：
     * 「SEALED(TRR) 寫入被拒待重試時不擁有門」）：
     * <ol>
     * <li>第一位往 A 的原生移動被拒一次（FAILED_ROLLED_BACK）：留在 B、Crossed 不變、WARN 一則；同一個通道再越過中線就傳送，Crossed 確認之後才存 playerdata（Crossed 寫出的當下，
     *     磁碟上的 playerdata 還不是落點）。</li>
     * <li>第二位的移動與回滾都被拒（FAILED_RECOVERY_REQUIRED），同步呼叫期間 testmod 讓 SEALED(TRR) 的寫入被拒（journal 的已終局集合暫時含這個 SID）：列不變；T6-6 起（T6-5
     *     規格 M-1）不記「已進入 SEALED」，改記一則「寫入被拒」的管理員 ERROR；B 門交還一般開門；參與者與非參與者按門都照一般門、不結案（不擁有門）。</li>
     * <li>退避期滿重試：checked SEALED(TRANSFER_RECOVERY_REQUIRED)、RecoveryRequired＝[第二位]、保留 Crossed 與 timing，這時才記一則進入 SEALED 的管理員 ERROR；第二位再越過中線也不重送；
     *     T6-6 起 SSM 釋放這一列的 B 來源票（T6-5 品質 M-8）。</li>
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
                    c.assertTrue(rollback.destinationHits() == 1, "M7_T65_PRECONDITION：前提：第一位往 A 的原生移動被拒一次（FAILED_ROLLED_BACK）：hits=" + rollback.hits());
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
                            // T6-6 fix1（品質 M-4）：「SEALED(TRR) 之後 B 來源票釋放」的前提——注入 TRR 之前這一列持有 B 來源票。
                            c.assertTrue(M5GameTestSupport.tickets(t.b, "quantumchamber_source", t.sid).size() == 1,
                                    "M7_T65_PRECONDITION：前提：注入 TRR 之前這一列持有 B 來源票：" + M5GameTestSupport.tickets(t.b, "quantumchamber_source", t.sid));
                            var row = t.row();
                            var before = t.counts();
                            rejectingWrites(t.journal, t.sid, () -> HomePassage.tick(t.server, row));
                            var after = t.counts();
                            c.assertTrue(after.advanced() == before.advanced() + 1 && trr.destinationHits() == 1 && trr.otherHits() == 1,
                                    "M7_T65_PRECONDITION：前提：同步呼叫推進一次，第二位的移動與回滾都被拒（FAILED_RECOVERY_REQUIRED）：hits=" + trr.hits() + " before=" + before + " after=" + after);
                            c.assertTrue(row.equals(t.row()) && row.equals(t.journal.allSessions().get(t.sid)), "M7_T65_PRECONDITION：前提：SEALED(TRR) 的寫入被拒（journal 沒有改變）：" + t.row());
                            // T6-6（T6-5 規格 M-1）：寫入之前不記「已進入 SEALED」；被拒時另記一則「寫入被拒」的管理員 ERROR。
                            c.assertTrue(trrErrors(capture, t) == 0 && trrRejectedErrors(capture, t) == 1, "TRR_ERROR_BEFORE_WRITE：寫入被拒時不得記「已進入 SEALED」的 ERROR，"
                                    + "另記一則「寫入被拒」的管理員 ERROR：entered=" + trrErrors(capture, t) + " rejected=" + trrRejectedErrors(capture, t));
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
                                c.assertTrue(trrErrors(capture, t) == 1 && trrRejectedErrors(capture, t) == 1, "TRR_ERROR_NOT_ONCE：寫入確認之後一則進入 SEALED 的管理員 ERROR（帶解除路徑），"
                                        + "被拒的那則仍只一則：entered=" + trrErrors(capture, t) + " rejected=" + trrRejectedErrors(capture, t));
                                c.assertTrue(M7HomePassageSupport.inWorld(second, t.b), "TRR_RESENT：不重送、不拉回");
                                t.stepAcross(1, () -> {
                                    c.assertTrue(M7HomePassageSupport.inWorld(second, t.b) && trr.hits() == 2, "TRR_RESENT：SEALED(TRR) 之後不自動重送：hits=" + trr.hits() + " world="
                                            + second.getServerWorld().getRegistryKey().getValue());
                                    // T6-6（T6-5 品質 M-8）：SEALED 之後 SSM 釋放這一列的 B 來源票（永久封存列留在 journal，B 的 Controller chunk 不再被它保持載入）。
                                    c.assertTrue(M5GameTestSupport.tickets(t.b, "quantumchamber_source", t.sid).isEmpty(), "TRR_SOURCE_TICKET_RETAINED：SEALED(TRR) 之後 B 來源票釋放："
                                            + M5GameTestSupport.tickets(t.b, "quantumchamber_source", t.sid));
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
     * <p>T6-6 併入：(1) T6-5 規格 M-3（T6-4 規格 M-1 的 CloseIntent 那一半）：第一趟凍結 ENTRY_STOPPED 的 CLOSE（熱列的 checked 移除受控失敗）之後的第一個 callback，HomePassage 還沒
     * 推進到交回程終局 owner，參與者與非參與者按門都照一般門、沒有 chamber_busy。(2) T6-5 規格 M-5：第三趟 READY，fixture 以 checked roll-forward 記下全員 Crossed、B 同時斷電，
     * 同步呼叫 HomePassage：不搶先 mint ENTRY_STOPPED，交回程終局 owner 的 ALL_CROSSED（比照 M5 的結束條件順序）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_ready_b_low_or_invalid_calls_entry_stopped_windows", tickLimit = 1200)
    public void ready_b_low_or_invalid_calls_entry_stopped(TestContext c) {
        var t = new Trip(c, 1, Direction.NORTH, BlockPos.ORIGIN, 99, true);
        t.guard(() -> {
            var label = "ready_b_low_or_invalid_calls_entry_stopped";
            var power = t.frame.controllerPos().offset(t.frame.outwardFacing());
            var outsider = outsider(c, t.hooks);
            t.hooks.add(() -> ChamberProtectionService.get().authorizedMutation(() -> t.b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3)));
            t.enterFromOutside(List.of(0), () -> t.awaitPassage(label + "/low", () -> {
                var low = t.counts();
                t.writes.failRemoval = true;
                t.hooks.add(() -> t.writes.failRemoval = false);
                ChamberProtectionService.get().authorizedMutation(() -> t.b.setBlockState(power, Blocks.AIR.getDefaultState(), 3));
                M7HomeClosureGameTests.until(c, label + "/low-latched", 40, () -> t.row() != null && t.row().home().closeIntent() instanceof Close, t.step(() -> {
                    t.requireAdvanced(low, "B 斷電");
                    // 凍結 CLOSE 的下一個 callback（HomePassage 要到這個 tick 的 END 才交回程終局 owner）：擁有期間由列的 CloseIntent 結束。
                    requireParticipantPasses(c, t.b, t.frame, t.connection(0), t.journal, t.sid, t.receipts(), "CLOSE_SAME_TICK_OWNED：凍結 CLOSE 之後、HomePassage 交出之前，參與者按門照一般門");
                    move(c, outsider.player(), outsider, t.b, frontOf(t.frame), "非參與者原生移動到 B 艙外");
                    requirePasses(c, t.b, t.frame, outsider, "CLOSE_SAME_TICK_OWNED：凍結 CLOSE 之後、HomePassage 交出之前，非參與者按門照一般門");
                    requireNoBusy(c, outsider, "CLOSE_SAME_TICK_BUSY：期間外不顯示 chamber_busy");
                    move(c, outsider.player(), outsider, c.getWorld(), frontOf(t.frame), "非參與者回到 A");
                    t.writes.failRemoval = false;
                    t.awaitRemoved(label + "/low", "ENTRY_STOPPED_LOW_NOT_MINTED", () -> {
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
                                    allCrossedBeforeEntryStop(c, t, label, power);
                                });
                            }), t.step(() -> { throw new GameTestException("ENTRY_STOPPED_INVALID_NOT_MINTED：B 結構失效之後 40 tick 內沒有凍結 CLOSE：row=" + t.row()); }));
                        }));
                    });
                }), t.step(() -> { throw new GameTestException("ENTRY_STOPPED_LOW_NOT_MINTED：B 斷電之後 40 tick 內沒有凍結 ENTRY_STOPPED：row=" + t.row()); }));
            }));
        });
    }

    /** {@link #ready_b_low_or_invalid_calls_entry_stopped} 的第三趟（T6-5 規格 M-5：全員已跨越時 B 的停止訊號不搶先 ALL_CROSSED）。 */
    private static void allCrossedBeforeEntryStop(TestContext c, Trip t, String label, BlockPos power) {
        t.moveInside(0, c.getWorld(), "參與者回到 A 艙內");
        t.next(110, true);
        t.enterFromOutside(List.of(0), () -> t.awaitPassage(label + "/all-crossed", () -> {
            var ready = t.row();
            var h = ready.home();
            var crossed = new HomeSessionRecord(ready.sessionUuid(), ready.chamberUuid(), ready.rootAnchor(), ready.entryEndpoint(), ready.participants(), ready.spaceLeases(),
                    SessionState.PASSAGE_READY, new Home(h.selection(), h.committedAtGameTime(), h.passageOpenedAtGameTime(), h.passageExpiresAtGameTime(),
                    List.of(t.player(0).getUuid()), h.recoveryRequired(), h.stopReason(), h.stoppedAtGameTime(), h.closeIntent(), h.sealedReason()));
            c.assertTrue(t.pages.exclusiveOperation(t.sid, () -> t.journal.commitHomeRollForward(t.server, ready, crossed)).committed(), "M7_T65_FIXTURE：fixture：全員 Crossed checked roll-forward");
            ChamberProtectionService.get().authorizedMutation(() -> t.b.setBlockState(power, Blocks.AIR.getDefaultState(), 3));
            var before = t.counts();
            HomePassage.tick(t.server, crossed);
            c.assertTrue(t.counts().advanced() == before.advanced() + 1, "M7_T65_PRECONDITION：前提（R3-M1）：同步呼叫推進一次（全員已跨、B 斷電）：before=" + before + " after=" + t.counts());
            t.awaitRemoved(label + "/all-crossed", "ALL_CROSSED_PREEMPTED_BY_B_STOP", () -> {
                var receipt = t.receipt();
                c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ALL_CROSSED,
                        "ALL_CROSSED_PREEMPTED_BY_B_STOP：全員已跨越時交回程終局 owner 的 ALL_CROSSED，B 的停止訊號不搶先（比照 M5 的結束條件順序）：" + receipt);
                ChamberProtectionService.get().authorizedMutation(() -> t.b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3));
                t.finish();
            });
        }));
    }

    /**
     * 設計稿 10.2（含 X6；13 節 T6-5 mutation「跨越前的 A 重驗改用快取」「startup 重開 READY（同 JVM）」；併入 T6-2 品質 M-6：開服集合不以反射改寫）：
     * <ol>
     * <li>跨越前同步注入 UNKNOWN（設 registry 的 loadError → 同步呼叫 → 還原；READY 期間票已延到 expires）：推進一次但不跨、不加時、不寫 stop、不釋票。</li>
     * <li>解除之後第一位照常跨越。READY 中 A 停用（registry 正式入口）：停止跨越（第二位越過中線也不傳），ROOT_DISABLED 收尾，已跨者留 A、Crossed 保留。</li>
     * <li>A 重新啟用、同一座艙的下一趟 READY：以 HomePassage 的測試登記入口把 SID 當成開服當下的 READY → HomePassage 持續推進但不跨。</li>
     * <li>T6-6（T6-5 規格 M-4）：再下一趟 READY 期間 A 結構失效，跨越前的重驗通知原艙停用防線（{@link #rootStructureDuringPassage}）。</li>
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
                    c.assertTrue(M7HomePassageSupport.rootTickets(t.server, t.sid) > 0, "M7_T65_PRECONDITION：前提：READY 期間 A 準備票延到 expires 仍持有");
                    var before = t.counts();
                    var registry = ChamberRegistryState.get(t.server);
                    var original = M4CandidateTestAccess.get(registry, "loadError");
                    M4CandidateTestAccess.set(registry, "loadError", "M7_T65_ROOT_UNKNOWN：testmod 讓跨越前的 checkRoot 回 UNKNOWN");
                    try {
                        c.assertTrue(HomeEndpointAuthority.checkRoot(t.server, t.root, false) == HomeEndpointAuthority.RootStatus.UNKNOWN, "M7_T65_PRECONDITION：前提：注入期間 checkRoot 是 UNKNOWN");
                        HomePassage.tick(t.server, row);
                    } finally {
                        M4CandidateTestAccess.set(registry, "loadError", original);
                    }
                    var after = t.counts();
                    c.assertTrue(after.ticks() == before.ticks() + 1 && after.advanced() == before.advanced() + 1, "M7_T65_PRECONDITION：前提（R3-M1）：同步呼叫真的推進一次：before=" + before + " after=" + after);
                    c.assertTrue(M7HomePassageSupport.inWorld(first, t.b) && t.row().home().crossed().isEmpty(), "ROOT_UNKNOWN_CROSSED：跨越前原艙核對 UNKNOWN 時不得跨越（不能以快取放行）："
                            + first.getServerWorld().getRegistryKey().getValue() + " row=" + t.row());
                    c.assertTrue(t.row().home().passageExpiresAtGameTime() == opened.passageExpiresAtGameTime() && t.row().home().stopReason().isEmpty()
                            && M7HomePassageSupport.rootTickets(t.server, t.sid) > 0, "ROOT_UNKNOWN_EXTENDED_OR_RELEASED：UNKNOWN 不加時、不寫 stop、不釋放 A 準備票：" + t.row());
                    t.moveInside(0, t.b, "第一位回到 B 艙內");
                    t.nextTick(() -> t.stepAcross(0, () -> {
                        c.assertTrue(M7HomePassageSupport.arrivedAt(t.server, first, t.frame, M7HomePassageSupport.column(0), 1, OUT) && t.row().home().crossed().equals(List.of(first.getUuid())),
                                "M7_T65_PRECONDITION：前提：UNKNOWN 解除之後第一位照常跨越：row=" + t.row());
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
                                        t.closeOut(label + "/startup", () -> rootStructureDuringPassage(c, t, label));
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
     * {@link #crossing_reverifies_root_and_startup_ready_never_reopens} 的第 4 步（T6-6：T6-5 規格 M-4，spec :244「結構失效在實際觀察時通知」）：同一座艙的下一趟 READY，A 艙體的一格牆
     * 被拆掉（registry 不會自己發這個根事件，PASSAGE 期間唯一的觀察點是跨越前的重驗）。參與者越過中線：跨越前的 {@code checkRoot} 是 INVALID_STRUCTURE，HomePassage 通知原艙停用防線，
     * 他不傳，回程終局 owner 以 ROOT_INVALID_STRUCTURE 收尾。
     */
    private static void rootStructureDuringPassage(TestContext c, Trip t, String label) {
        var a = c.getWorld();
        t.moveInside(0, a, "第一位回到 A 艙內");
        t.moveInside(1, a, "第二位回到 A 艙內");
        t.next(111, true);
        t.enterFromOutside(List.of(0), () -> t.awaitPassage(label + "/root-structure", () -> {
            var wall = ChamberGeometry.localToWorld(t.frame, 0, 3, 3);
            var original = a.getBlockState(wall);
            ChamberProtectionService.get().authorizedMutation(() -> a.setBlockState(wall, Blocks.AIR.getDefaultState(), 3));
            t.hooks.add(() -> { if (!a.getBlockState(wall).equals(original)) ChamberProtectionService.get().authorizedMutation(() -> a.setBlockState(wall, original, 3)); });
            c.assertTrue(HomeEndpointAuthority.checkRoot(t.server, t.root, false) == HomeEndpointAuthority.RootStatus.INVALID_STRUCTURE, "M7_T65_PRECONDITION：前提：A 艙體結構失效");
            var first = t.player(0);
            t.stepAcross(0, () -> {
                c.assertTrue(M7HomePassageSupport.inWorld(first, t.b), "ROOT_STRUCTURE_CROSSED：A 結構失效時這一位不傳：" + first.getServerWorld().getRegistryKey().getValue());
                t.awaitRemoved(label + "/root-structure", "PASSAGE_ROOT_STRUCTURE_NOT_NOTIFIED", () -> {
                    var receipt = t.receipt();
                    c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ROOT_INVALID_STRUCTURE && receipt.home().crossed().isEmpty(),
                            "PASSAGE_ROOT_STRUCTURE_NOT_NOTIFIED：PASSAGE 期間跨越前觀察到 A 結構失效要通知原艙停用防線（ROOT_INVALID_STRUCTURE 收尾）：" + receipt);
                    ChamberProtectionService.get().authorizedMutation(() -> a.setBlockState(wall, original, 3));
                    t.finish();
                });
            });
        }));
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
                    // T6-6：持久錯配由封存處置（取代 T6-5 的「B 權威不是 VALID」WARN），所以改看沒有任何封存的寫入嘗試。
                    c.assertTrue(capture.marked(Level.WARN, MARKER, "寫入 SEALED", t.sid.toString()).isEmpty() && capture.marked(Level.INFO, MARKER, "回程進入 SEALED", t.sid.toString()).isEmpty(),
                            "CATALOG_UNCONFIRMED_TREATED_AS_PERSISTENT：未確認的寫入是技術等待，不封存");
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
                c.assertTrue(M7HomePassageSupport.rootTickets(t.server, t.sid) > 0, "M7_T65_PRECONDITION：前提：READY 期間持有 A 準備票");
                M7HomePassageSupport.reload(t.server);
                c.assertTrue(M7HomePassageSupport.rootTickets(t.server, t.sid) == 0, "M7_T65_PRECONDITION：前提：/reload 關掉 A 準備票");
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
                            "M7_T65_PRECONDITION：前提：A 準備票租期的最後一 tick、票仍在、被延遲 FULL 擋住：now=" + t.server.getTicks() + " acquired=" + acquiredAt + " row=" + t.row());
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
                            c.assertTrue(M7HomePassageSupport.doorIs(t.b, t.frame, passable) && t.server.getTicks() > acquiredAt + 205, "M7_T65_PRECONDITION：前提：passable 量子膜、已過原租期");
                            var ready = t.row();
                            var stopped = M7HomeClosureGameTests.withStop(ready, RootReason.ROOT_DISABLED, t.server.getOverworld().getTime());
                            c.assertTrue(t.pages.exclusiveOperation(t.sid, () -> t.journal.commitHomeRollForward(t.server, ready, stopped)).committed(), "M7_T65_FIXTURE：fixture：READY 列 checked latch 原艙停止");
                            requireParticipantPasses(c, t.b, t.frame, t.connection(0), t.journal, t.sid, t.receipts(), "STOP_SAME_TICK_OWNED：latch 的同一個 callback，參與者按門照一般門、不結案");
                            move(c, outsider.player(), outsider, t.b, frontOf(t.frame), "非參與者原生移動到 B 艙外");
                            requirePasses(c, t.b, t.frame, outsider, "STOP_SAME_TICK_OWNED：latch 的同一個 callback，非參與者按門照一般門");
                            requireNoBusy(c, outsider, "STOP_SAME_TICK_BUSY：期間外不顯示 chamber_busy");
                            move(c, outsider.player(), outsider, c.getWorld(), frontOf(t.frame), "非參與者回到 A");
                            t.awaitRemoved(label, () -> {
                                var receipt = t.receipt();
                                c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ROOT_DISABLED, "M7_T65_PRECONDITION：前提：ROOT_DISABLED 收尾：" + receipt);
                                t.finish();
                            });
                        });
                    });
                }), t.step(() -> { throw new GameTestException("LEASE_BOUNDARY_WAIT：等不到租期最後一 tick：row=" + t.row()); }));
            }), t.step(() -> { throw new GameTestException("PREPARE_TICKET_NOT_ACQUIRED：DORMANT 續行之後 PREPARE 沒有取 A 準備票：row=" + t.row()); })));
        });
    }

    // ---------------------------------------------------------------- T6-6：永久封存、AUTHORITY_UNREADABLE 與 Q3（設計稿 7.1–7.5、2.3 SEALED 列、2.5、13 節 T6-6）

    /** {@code HomePassage} 的 AUTHORITY_UNREADABLE 重試：寫入沒有完成或 B 權威不是 VALID 時的 WARN 片段、提交成功的 INFO 片段。 */
    private static final String UNREADABLE_RETRY = "SEALED(AUTHORITY_UNREADABLE) 的重試", UNREADABLE_RETRIED = "SEALED(AUTHORITY_UNREADABLE) 重試（本 server instance 唯一一次）";

    /**
     * T6-6 RED（設計稿 7.1、7.3、10.2；spec §9.2 :263；plan :563、v1.6 D；併入 T6-3 規格 M-3「DORMANT 遇持久錯配的端到端」與 T6-4 規格 M-3「封存寫入的同一步進入 SEALED」）：
     * <ol>
     * <li>B 的 Controller 換成另一個 Chamber UUID：B 的物理訊號仍 OK，{@code inspectEntry} 是 ENTRY_AUTHORITY_INVALID。參與者由 B 艙外走進 B → DORMANT 照樣提交 COLLAPSING。</li>
     * <li>PREPARE 閘門那一個 tick 以同步呼叫推進，testmod 讓進入 SEALED 的寫入被拒（journal 的已終局集合暫時含這個 SID）：列維持 COLLAPSING，B 門交還一般開門、沒有 A 準備票。</li>
     * <li>退避期滿只重試這筆：checked SEALED(ENTRY_AUTHORITY_INVALID)（沒開過通道）。封存寫入的同一步 B 門已關、A 準備票已釋放；參與者這時照一般方式打開的門之後不被關回去。
     *     一則管理員 ERROR，帶解除路徑與「封存紀錄保留在 journal，不歸檔、不刪除」。之後 owner 與 B 來源票釋放，v1.6 D 的解除前提成立（{@code permanentlySealedOnly}）。</li>
     * <li>B 端點恢復、以測試登記入口把這個 SID 當成新 instance 的開服集合：永久封存不重試（沒有 SEALED→COLLAPSING 的嘗試），開服時的提醒恰一則。T6-6 fix1（品質 M-7）：
     *     重啟前 B 門換成 sealed 量子膜，開服之後第一次觀察到 B 載入時改套進入 SEALED 的關門（{@code startupSealedDoor}）。</li>
     * </ol>
     * 永久封存列留在 journal（不歸檔、不刪除）。live runtime 的釋放見 {@link #ready_authority_corrupt_seals_and_releases_live_runtime}；寫入被拒期間的擁有與根事件見
     * {@link #home_b_prepare_pause_releases_door_and_passes} 第 5 步。RED（封存屬 T6-6）：{@code PERMANENT_SEAL_NOT_ATTEMPTED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_entry_authority_invalid_seals_permanently_with_release_hint_windows", tickLimit = 1200)
    public void entry_authority_invalid_seals_permanently_with_release_hint(TestContext c) {
        var d = new M7HomePassageSupport.Dormant(c, 106);
        d.guard(() -> {
            var label = "entry_authority_invalid_seals_permanently_with_release_hint";
            var capture = capture(d.hooks);
            var participant = d.p.f.players.getFirst();
            var controller = (ChamberControllerBlockEntity) d.p.b.getBlockEntity(d.p.frame.controllerPos());
            var chamberUuid = controller.chamberUuid();
            controller.setChamberUuid(UUID.randomUUID());
            d.hooks.add(() -> controller.setChamberUuid(chamberUuid));
            c.assertTrue(HomeEndpointAuthority.inspectEntry(d.server, d.p.entry) == HomeEndpointAuthority.EntryStatus.ENTRY_AUTHORITY_INVALID,
                    "M7_T65_PRECONDITION：前提：B 的 Controller 換成另一個 Chamber UUID 之後 B 端點是 ENTRY_AUTHORITY_INVALID");
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/collapsing", 20, () -> collapsing(d), d.step(() -> {
                // DORMANT 遇持久錯配照樣提交 COLLAPSING（T6-3 Step 0）；這個回呼在 PREPARE 閘門那一個 END tick 之前。
                // T6-6 fix1（品質 M-4）：「進入 SEALED 之後 B 來源票釋放」的前提——COLLAPSING 時這一列持有 B 來源票。
                d.assertSourceTicketOnB();
                var row = d.row();
                var before = d.counts();
                rejectingWrites(d.journal, d.sid, () -> HomePassage.tick(d.server, row));
                c.assertTrue(d.counts().advanced() == before.advanced() + 1, "M7_T65_PRECONDITION：前提（R3-M1）：同步呼叫推進一次：before=" + before + " after=" + d.counts());
                c.assertTrue(!capture.marked(Level.WARN, MARKER, "寫入 SEALED", "REJECTED", d.sid.toString()).isEmpty(),
                        "PERMANENT_SEAL_NOT_ATTEMPTED：PREPARE 遇 ENTRY_AUTHORITY_INVALID 要寫入 SEALED（這次被拒）：row=" + d.row() + " door=" + door(d));
                c.assertTrue(row.equals(d.row()) && row.equals(d.journal.allSessions().get(d.sid)), "SEAL_REJECTED_ROW_CHANGED：寫入被拒時列不變：" + d.row());
                c.assertTrue(doorIs(d, ChamberDoorService.DoorState.OPEN) && tickets(d) == 0,
                        "SEAL_PENDING_DOOR_NOT_RELEASED：寫入被拒待重試時 B 門交還一般開門、沒有 A 準備票：door=" + door(d) + " refs=" + tickets(d));
                int rejectedAt = d.server.getTicks();
                var pending = d.counts();
                M7HomeClosureGameTests.until(c, label + "/sealed", 260, () -> {
                    var now = d.row();
                    if (now != null && now.state() == SessionState.COLLAPSING && sealedDoor(d))
                        throw new GameTestException("SEAL_PENDING_RESUMED：待重試期間只重試這筆寫入（不再套量子膜）：door=" + door(d));
                    return now == null || now.state() != SessionState.COLLAPSING;
                }, d.step(() -> {
                    var sealed = d.row();
                    d.requireAdvanced(pending, "進入 SEALED 的寫入的退避期");
                    c.assertTrue(sealed != null && sealed.state() == SessionState.SEALED && sealed.home().sealedReason().orElse(null) == Seal.ENTRY_AUTHORITY_INVALID
                                    && sealed.home().passageOpenedAtGameTime() == -1 && sealed.equals(d.journal.allSessions().get(d.sid)) && d.server.getTicks() - rejectedAt >= 199,
                            "PERMANENT_SEAL_NOT_RETRIED：退避期滿只重試這筆，checked SEALED(ENTRY_AUTHORITY_INVALID)：" + sealed + " rejectedAt=" + rejectedAt + " now=" + d.server.getTicks());
                    c.assertTrue(doorIs(d, ChamberDoorService.DoorState.CLOSED) && tickets(d) == 0,
                            "SEALED_DOOR_NOT_SAME_STEP：封存寫入的同一步 B 門改為關門、A 準備票釋放：door=" + door(d) + " refs=" + tickets(d));
                    requireParticipantPasses(c, d, participant, "SEALED_DOOR_INTERCEPTED：SEALED 的 B 門照一般門（參與者打開）");
                    c.assertTrue(doorIs(d, ChamberDoorService.DoorState.OPEN), "M7_T65_PRECONDITION：前提：參與者打開了 B 門：door=" + door(d));
                    c.assertTrue(errors(capture, d.sid, "回程進入 SEALED(ENTRY_AUTHORITY_INVALID)") == 1 && errors(capture, d.sid, "回程進入 SEALED(ENTRY_AUTHORITY_INVALID)", "需要管理員處理",
                                    "解除佔地", "封存紀錄保留在 journal，不歸檔、不刪除") == 1,
                            "PERMANENT_SEAL_ERROR_NOT_ONCE：進入永久封存時一則管理員 ERROR，帶解除路徑與「封存紀錄保留」：" + capture.matching(Level.ERROR, d.sid.toString()));
                    var held = d.counts();
                    d.hold(3, () -> {
                        if (!doorIs(d, ChamberDoorService.DoorState.OPEN)) throw new GameTestException("SEALED_DOOR_CLOSED_BACK：封存之後玩家打開的門不得被關回去：door=" + door(d));
                    }, () -> {
                        d.requireAdvanced(held, "SEALED 之後");
                        var gate = (SuperpositionSessionManager) ChamberSessions.gateway();
                        c.assertTrue(M7HomeCorridorGameTests.ownerType(d.p.chamber) == null && M5GameTestSupport.tickets(d.p.b, "quantumchamber_source", d.sid).isEmpty()
                                        && gate.permanentlySealedOnly(d.server, d.p.chamber),
                                "SEALED_OWNER_NOT_RELEASED：進入 SEALED 之後 owner 與 B 來源票釋放，v1.6 D 的解除前提成立：owner=" + M7HomeCorridorGameTests.ownerType(d.p.chamber)
                                        + " sourceTickets=" + M5GameTestSupport.tickets(d.p.b, "quantumchamber_source", d.sid));
                        controller.setChamberUuid(chamberUuid);
                        c.assertTrue(HomeEndpointAuthority.inspectEntry(d.server, d.p.entry) == HomeEndpointAuthority.EntryStatus.VALID, "M7_T65_PRECONDITION：前提：B 端點恢復 VALID");
                        // T6-6 fix1（品質 M-7）：開服之後 SEALED 的 B 門帶著量子膜（模擬 crash 前沒來得及關門）→ 第一次觀察到 B 載入時改套進入 SEALED 的關門。
                        c.assertTrue(new ChamberDoorService().applyTarget(d.p.b, d.p.frame, ChamberDoorService.DoorState.sealed(d.p.frame.outwardFacing())).succeeded() && sealedDoor(d),
                                "M7_T65_FIXTURE：fixture：B 門換成 sealed 量子膜：door=" + door(d));
                        M7HomePassageSupport.restartAsNewInstance(d.server, d.sid);
                        var restarted = d.counts();
                        d.hold(5, () -> {
                            var now = d.row();
                            if (now == null || now.state() != SessionState.SEALED || now.home().sealedReason().orElse(null) != Seal.ENTRY_AUTHORITY_INVALID)
                                throw new GameTestException("PERMANENT_SEAL_RETRIED：永久封存不重試：row=" + now);
                        }, () -> {
                            d.requireAdvanced(restarted, "新 instance 的開服集合內");
                            c.assertTrue(capture.marked(Level.WARN, MARKER, UNREADABLE_RETRY, d.sid.toString()).isEmpty()
                                            && capture.marked(Level.INFO, MARKER, UNREADABLE_RETRIED, d.sid.toString()).isEmpty()
                                            && capture.marked(Level.WARN, MARKER, "推進丟出例外", d.sid.toString()).isEmpty(),
                                    "PERMANENT_SEAL_RETRIED：永久封存沒有 SEALED→COLLAPSING 的嘗試：" + capture.marked(Level.WARN, MARKER, d.sid.toString()).size());
                            c.assertTrue(errors(capture, d.sid, "開服時的提醒", "SEALED(ENTRY_AUTHORITY_INVALID)", "解除佔地") == 1
                                            && errors(capture, d.sid, "回程進入 SEALED(ENTRY_AUTHORITY_INVALID)") == 1,
                                    "PERMANENT_SEAL_REMINDER_NOT_ONCE：新 instance 的開服集合內，永久封存每 instance 一則開服時的提醒：" + capture.matching(Level.ERROR, d.sid.toString()));
                            c.assertTrue(doorIs(d, ChamberDoorService.DoorState.CLOSED)
                                            && capture.marked(Level.INFO, MARKER, "開服之後第一次觀察到 B 載入：回程是 SEALED", d.sid.toString()).size() == 1,
                                    "STARTUP_SEALED_MEMBRANE_KEPT：開服之後第一次觀察到 B 載入，SEALED 的 B 門帶量子膜時改套進入 SEALED 的關門（一次）：door=" + door(d));
                            d.finish();
                        });
                    });
                }), d.step(() -> { throw new GameTestException("PERMANENT_SEAL_NOT_RETRIED：退避期滿之後沒有 checked SEALED：row=" + d.row() + " door=" + door(d)); }));
            }), d.step(() -> { throw new GameTestException("DORMANT_EDGE_NOT_COMMITTED：B 端點持久錯配時 DORMANT 也要提交 COLLAPSING（由 PREPARE 封存）：row=" + d.row()); })));
        });
    }

    /**
     * T6-6 RED（設計稿 7.2、7.5、2.3 AU_RETRY；spec §9.2 :264、:269；plan :357）：兩位參與者、同一座艙兩趟。
     * <ol>
     * <li>第一趟 READY、第一位跨越之後，testmod 讓這個 B 端點的 {@code inspectEntry} 回 AUTHORITY_UNREADABLE（7.5 的注入）：HomePassage 收斂之後仍讀不到 → checked
     *     SEALED(AUTHORITY_UNREADABLE)（保留 opened／expires 與 Crossed）、B 門同一步關上、一則可重試的 WARN、沒有管理員 ERROR。解除注入、把 SID 當成新 instance 的開服集合
     *     （HomePassage 的測試登記入口與回程終局 owner 的開服集合）：曾開膜的不重開（沒有 SEALED→COLLAPSING 的嘗試），回程終局 owner 核對 B 恢復之後以 RESTART_CLOSED 收尾，收據保留原
     *     timing 與 Crossed。</li>
     * <li>第二趟 DORMANT → PREPARE，注入 AU → SEALED(AUTHORITY_UNREADABLE)（沒開過通道）。T6-6 fix1（規格 M-2）：新 instance 第一次邊緣時注入還在（B 權威非 VALID）→ 維持封存、
     *     一則 WARN；解除注入、參與者走出再走進，同一個 instance 不再驗證。再換一個新 instance：第一次觀察到參與者在 B 艙內、B 權威 VALID → checked SEALED→COLLAPSING
     *     一次（只清 SealedReason；寫入在 guard 內）。再注入 AU → 又進 SEALED(AU)；解除注入、參與者走出再走進 B：同一個 instance 不再重試。最後原艙停止 latch，ROOT_DISABLED 收尾。</li>
     * </ol>
     * RED（封存屬 T6-6）：{@code UNREADABLE_NOT_SEALED}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_unreadable_retries_once_per_instance_and_opened_never_reopens_windows", tickLimit = 1200)
    public void unreadable_retries_once_per_instance_and_opened_never_reopens(TestContext c) {
        var t = new Trip(c, 2, Direction.NORTH, BlockPos.ORIGIN, 107, true);
        t.guard(() -> {
            var label = "unreadable_retries_once_per_instance_and_opened_never_reopens";
            var capture = capture(t.hooks);
            var a = c.getWorld();
            var first = t.player(0);
            t.enterFromOutside(List.of(0, 1), () -> t.awaitPassage(label, () -> t.stepAcross(0, () -> {
                c.assertTrue(M7HomePassageSupport.arrivedAt(t.server, first, t.frame, M7HomePassageSupport.column(0), 1, OUT) && t.row().home().crossed().equals(List.of(first.getUuid())),
                        "M7_T65_PRECONDITION：前提：第一位跨越：row=" + t.row());
                t.moveInside(0, a, "第一位移到 A 艙內");
                var opened = t.row().home();
                EntryAuthorityFault.arm(c, t.entry, HomeEndpointAuthority.EntryStatus.AUTHORITY_UNREADABLE, t.hooks);
                M7HomeClosureGameTests.until(c, label + "/opened-sealed", 10, () -> t.row() != null && t.row().state() == SessionState.SEALED, t.step(() -> {
                    var sealed = t.row();
                    c.assertTrue(sealed.home().sealedReason().orElse(null) == Seal.AUTHORITY_UNREADABLE && sealed.home().passageOpenedAtGameTime() == opened.passageOpenedAtGameTime()
                                    && sealed.home().passageExpiresAtGameTime() == opened.passageExpiresAtGameTime() && sealed.home().crossed().equals(List.of(first.getUuid()))
                                    && sealed.home().recoveryRequired().isEmpty() && sealed.equals(t.journal.allSessions().get(t.sid)),
                            "UNREADABLE_NOT_SEALED：READY 期間 B 端點讀不到（不是未確認的寫入）時 checked SEALED(AUTHORITY_UNREADABLE)，保留 timing 與 Crossed：" + sealed);
                    c.assertTrue(M7HomePassageSupport.doorIs(t.b, t.frame, ChamberDoorService.DoorState.CLOSED) && M7HomePassageSupport.rootTickets(t.server, t.sid) == 0,
                            "SEALED_DOOR_NOT_SAME_STEP：封存寫入的同一步 B 門改為關門、A 準備票釋放：door=" + M7HomePassageSupport.door(t.b, t.frame));
                    c.assertTrue(capture.marked(Level.WARN, MARKER, "回程進入 SEALED(AUTHORITY_UNREADABLE)", "可重試", t.sid.toString()).size() == 1
                                    && capture.matching(Level.ERROR, t.sid.toString()).isEmpty(),
                            "UNREADABLE_LOG：進入 SEALED(AUTHORITY_UNREADABLE) 記一則可重試的 WARN、沒有管理員 ERROR：" + capture.matching(Level.ERROR, t.sid.toString()));
                    EntryAuthorityFault.disarm(t.entry);
                    M7HomePassageSupport.restartAsNewInstance(t.server, t.sid);
                    var instance = M7HomeEntryTicketGameTests.Startup.add(t.server, t.sid, t.hooks);
                    var restarted = t.counts();
                    t.awaitRemoved(label + "/restart-closed", "OPENED_UNREADABLE_NOT_RESTART_CLOSED", () -> {
                        t.requireAdvanced(restarted, "新 instance 的開服集合內（曾開膜）");
                        var receipt = t.receipt();
                        c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.RESTART_CLOSED
                                        && k.evidence() instanceof HomeSessionRecord.RestartClosed evidence && evidence.startupInstanceUuid().equals(instance)
                                        && receipt.home().passageOpenedAtGameTime() == opened.passageOpenedAtGameTime() && receipt.home().passageExpiresAtGameTime() == opened.passageExpiresAtGameTime()
                                        && receipt.home().crossed().equals(List.of(first.getUuid())),
                                "OPENED_UNREADABLE_NOT_RESTART_CLOSED：曾開膜的 AUTHORITY_UNREADABLE 以 RESTART_CLOSED 收尾、保留原 timing 與 Crossed：" + receipt);
                        c.assertTrue(capture.marked(Level.WARN, MARKER, UNREADABLE_RETRY, t.sid.toString()).isEmpty()
                                        && capture.marked(Level.INFO, MARKER, UNREADABLE_RETRIED, t.sid.toString()).isEmpty()
                                        && capture.marked(Level.WARN, MARKER, "推進丟出例外", t.sid.toString()).isEmpty(),
                                "OPENED_UNREADABLE_REOPENED：曾開膜的不重開（沒有 SEALED→COLLAPSING 的嘗試）：" + capture.marked(Level.WARN, MARKER, t.sid.toString()));
                        t.moveInside(1, a, "第二位回到 A 艙內");
                        unreadableSecondTrip(c, t, label, capture);
                    });
                }), t.step(() -> { throw new GameTestException("UNREADABLE_NOT_SEALED：READY 期間 B 端點讀不到時沒有進 SEALED(AUTHORITY_UNREADABLE)：row=" + t.row()); }));
            })));
        });
    }

    /** {@link #unreadable_retries_once_per_instance_and_opened_never_reopens} 的第二趟（沒開過通道的 AUTHORITY_UNREADABLE 每 instance 只重試一次）。 */
    private static void unreadableSecondTrip(TestContext c, Trip t, String label, LogCapture capture) {
        t.next(108, true);
        t.enterFromOutside(List.of(0), () -> M7HomeClosureGameTests.until(c, label + "/collapsing", 20, () -> M7HomePassageSupport.collapsing(t.row(), t.journal, t.sid), t.step(() -> {
            // 這個回呼在 PREPARE 閘門那一個 END tick 之前。
            EntryAuthorityFault.arm(c, t.entry, HomeEndpointAuthority.EntryStatus.AUTHORITY_UNREADABLE, t.hooks);
            M7HomeClosureGameTests.until(c, label + "/prepare-sealed", 10, () -> t.row() != null && t.row().state() == SessionState.SEALED, t.step(() -> {
                var sealed = t.row();
                c.assertTrue(sealed.home().sealedReason().orElse(null) == Seal.AUTHORITY_UNREADABLE && sealed.home().passageOpenedAtGameTime() == -1
                                && M7HomePassageSupport.doorIs(t.b, t.frame, ChamberDoorService.DoorState.CLOSED),
                        "UNREADABLE_NOT_SEALED：PREPARE 期間 B 端點讀不到時 checked SEALED(AUTHORITY_UNREADABLE)（沒開過通道）、B 門關上：" + sealed + " door=" + M7HomePassageSupport.door(t.b, t.frame));
                // T6-6 fix1（規格 M-2）：新 instance 第一次邊緣時 B 權威仍讀不到（不解除注入）→ 維持 SEALED(AU)、一則 WARN，用掉本 instance 的這次驗證。
                M7HomePassageSupport.restartAsNewInstance(t.server, t.sid);
                var refusedFrom = t.counts();
                M7HomeClosureGameTests.until(c, label + "/retry-refused", 10,
                        () -> !capture.marked(Level.WARN, MARKER, UNREADABLE_RETRY, "本 server instance 不再重試", t.sid.toString()).isEmpty(), t.step(() -> unreadableRefusedThenRetried(c, t, label, capture,
                                sealed, refusedFrom)), t.step(() -> { throw new GameTestException("UNREADABLE_REFUSED_NOT_LOGGED：新 instance 第一次邊緣時 B 權威非 VALID 要維持封存、記一則 WARN：row="
                                + t.row() + " warns=" + capture.marked(Level.WARN, MARKER, t.sid.toString())); }));
            }), t.step(() -> { throw new GameTestException("UNREADABLE_NOT_SEALED：PREPARE 期間 B 端點讀不到時沒有進 SEALED(AUTHORITY_UNREADABLE)：row=" + t.row()); }));
        }), t.step(() -> { throw new GameTestException("DORMANT_EDGE_NOT_COMMITTED：走進 B 之後沒有提交 COLLAPSING：row=" + t.row()); })));
    }

    /**
     * {@link #unreadableSecondTrip} 的後半（T6-6 fix1 規格 M-2；spec §9.2 :269「每instance一次驗證」）：新 instance 第一次邊緣時 B 權威非 VALID 已用掉這次驗證——解除注入、
     * 參與者走出再走進 B，同一個 instance 仍不重試；再換一個新 instance，B 權威 VALID → 重試一次（原第 2 步之後的內容不變）。
     */
    private static void unreadableRefusedThenRetried(TestContext c, Trip t, String label, LogCapture capture, HomeSessionRecord sealed, M7HomePassageSupport.Counts refusedFrom) {
        t.requireAdvanced(refusedFrom, "新 instance 第一次邊緣（B 權威非 VALID）");
        c.assertTrue(sealed.equals(t.row()) && sealed.equals(t.journal.allSessions().get(t.sid)) && capture.marked(Level.INFO, MARKER, UNREADABLE_RETRIED, t.sid.toString()).isEmpty(),
                "UNREADABLE_REFUSED_NOT_KEPT：重試時 B 權威非 VALID，維持 SEALED(AUTHORITY_UNREADABLE)、不提交：row=" + t.row());
        EntryAuthorityFault.disarm(t.entry);
        t.moveInside(0, c.getWorld(), "參與者走出 B（到 A 艙內）");
        t.nextTick(() -> {
            t.moveInside(0, t.b, "參與者再走進 B 艙內（B 權威已 VALID）");
            var reentered = t.counts();
            t.hold(5, () -> {
                var now = t.row();
                if (now == null || now.state() != SessionState.SEALED)
                    throw new GameTestException("UNREADABLE_REFUSED_RETRIED_SAME_INSTANCE：本 instance 的驗證已因 B 權威非 VALID 用掉，同一個 instance 不再重試：row=" + now);
            }, () -> {
                t.requireAdvanced(reentered, "驗證用掉之後走出再走進");
                c.assertTrue(capture.marked(Level.WARN, MARKER, UNREADABLE_RETRY, "本 server instance 不再重試", t.sid.toString()).size() == 1
                                && capture.marked(Level.INFO, MARKER, UNREADABLE_RETRIED, t.sid.toString()).isEmpty(),
                        "UNREADABLE_REFUSED_RETRIED_SAME_INSTANCE：WARN 只一則、沒有重試：" + capture.marked(Level.WARN, MARKER, t.sid.toString()));
                M7HomePassageSupport.restartAsNewInstance(t.server, t.sid);
                unreadableRetried(c, t, label, capture, sealed);
            });
        });
    }

    /**
     * {@link #unreadableSecondTrip} 的最後：新 instance、B 權威 VALID → 重試一次；再注入 AU 又封存；同一個 instance 不再重試；收尾。內容由原 {@code unreadableSecondTrip} 搬來、
     * 不變，以兩層區塊保留原縮排（比照 T6-6 D20）。
     */
    private static void unreadableRetried(TestContext c, Trip t, String label, LogCapture capture, HomeSessionRecord sealed) {
        {
            {
                var restarted = t.counts();
                M7HomeClosureGameTests.until(c, label + "/retried", 10, () -> M7HomePassageSupport.collapsing(t.row(), t.journal, t.sid), t.step(() -> {
                    t.requireAdvanced(restarted, "新 instance 的開服集合內（沒開過通道）");
                    var retried = t.row();
                    long collapsingWrites = t.writes.kinds().stream().filter("state:COLLAPSING guard=true"::equals).count();
                    c.assertTrue(retried.home().sealedReason().isEmpty() && retried.home().passageOpenedAtGameTime() == -1
                                    && retried.home().committedAtGameTime() == sealed.home().committedAtGameTime() && collapsingWrites == 2
                                    && t.writes.kinds().stream().allMatch(write -> write.endsWith(" guard=true"))
                                    && capture.marked(Level.INFO, MARKER, UNREADABLE_RETRIED, t.sid.toString()).size() == 1,
                            "UNREADABLE_NOT_RETRIED：新 instance 第一次觀察到參與者在 B 艙內、B 權威 VALID 時 checked SEALED→COLLAPSING 一次（只清 SealedReason、在 guard 內）：" + retried
                                    + " writes=" + t.writes.kinds());
                    // 這個回呼在重試之後的 PREPARE 閘門那一個 END tick 之前：再注入一次 AU。
                    EntryAuthorityFault.arm(c, t.entry, HomeEndpointAuthority.EntryStatus.AUTHORITY_UNREADABLE, t.hooks);
                    M7HomeClosureGameTests.until(c, label + "/resealed", 10, () -> t.row() != null && t.row().state() == SessionState.SEALED, t.step(() -> {
                        EntryAuthorityFault.disarm(t.entry);
                        t.moveInside(0, c.getWorld(), "參與者走出 B（到 A 艙內）");
                        t.nextTick(() -> {
                            t.moveInside(0, t.b, "參與者再走進 B 艙內");
                            var reentered = t.counts();
                            t.hold(5, () -> {
                                var now = t.row();
                                if (now == null || now.state() != SessionState.SEALED)
                                    throw new GameTestException("UNREADABLE_RETRIED_TWICE：AUTHORITY_UNREADABLE 每個 server instance 只重試一次：row=" + now);
                            }, () -> {
                                t.requireAdvanced(reentered, "第二次封存之後走出再走進");
                                c.assertTrue(capture.marked(Level.INFO, MARKER, UNREADABLE_RETRIED, t.sid.toString()).size() == 1, "UNREADABLE_RETRIED_TWICE：重試的 INFO 只有一則");
                                var row = t.row();
                                var stopped = M7HomeClosureGameTests.withStop(row, RootReason.ROOT_DISABLED, t.server.getOverworld().getTime());
                                c.assertTrue(t.pages.exclusiveOperation(t.sid, () -> t.journal.commitHomeRollForward(t.server, row, stopped)).committed(),
                                        "收尾：SEALED(AUTHORITY_UNREADABLE) checked latch 原艙停止");
                                t.awaitRemoved(label + "/closed", t::finish);
                            });
                        });
                    }), t.step(() -> { throw new GameTestException("UNREADABLE_NOT_SEALED：重試之後再注入 AU 沒有再進 SEALED：row=" + t.row()); }));
                }), t.step(() -> { throw new GameTestException("UNREADABLE_NOT_RETRIED：新 instance 的開服集合內沒有 SEALED→COLLAPSING：row=" + t.row()); }));
            }
        }
    }

    /**
     * T6-6（設計稿 7.4，Q3：使用者 2026-11-29 選「不新增出口，記為已知限制（建議）」；13 節 T6-6 mutation「B 長期失效不退避」）：真入場的走廊期間，B 的 Controller 換成另一個
     * Chamber UUID（B 端點持久失效）→ live runtime 整組返還（未選定的 RETURNING），返還引擎不動任何人。SSM 釋放 B 來源票、每 instance 一則 ERROR（字句涵蓋「結構被破壞」與
     * 「ledger／catalog 錯配」兩種原因）；退避 200 tick 期滿之前不重取（列、busy 保留）。重取之後 B 修好 → 返還續做、列移除、B 來源票釋放。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_long_invalid_b_backs_off_source_ticket_and_errors_once_windows", tickLimit = 1200)
    public void long_invalid_b_backs_off_source_ticket_and_errors_once(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            e.requireStarted();
            var label = "long_invalid_b_backs_off_source_ticket_and_errors_once";
            var capture = capture(hooks);
            e.awaitSuperposition(label, row -> {
                var sid = row.sessionUuid();
                var player = e.player(0);
                e.assertSourceTicketOnB(sid);
                var chamberUuid = e.bController.chamberUuid();
                e.bController.setChamberUuid(UUID.randomUUID());
                hooks.add(() -> e.bController.setChamberUuid(chamberUuid));
                c.assertTrue(HomeEndpointAuthority.inspectEntry(e.server, e.entry) == HomeEndpointAuthority.EntryStatus.ENTRY_AUTHORITY_INVALID, "M7_T65_PRECONDITION：前提：B 端點持久失效（ENTRY_AUTHORITY_INVALID）");
                M7HomeClosureGameTests.until(c, label + "/released", 40, () -> sourceTickets(e, sid) == 0 && e.homeRow() != null && e.homeRow().state() == SessionState.RETURNING,
                        e.step(() -> {
                    int releasedAt = e.server.getTicks();
                    c.assertTrue(q3Errors(capture, sid) == 1, "Q3_ERROR_NOT_ONCE：B 端點持久失效時一則 ERROR（字句涵蓋兩種原因）：" + capture.matching(Level.ERROR, sid.toString()));
                    M7HomeClosureGameTests.until(c, label + "/reacquired", 260, () -> {
                        var now = e.homeRow();
                        if (now == null || now.state() != SessionState.RETURNING || e.inB(player))
                            throw new GameTestException("Q3_RETURN_NOT_HELD：B 端點失效期間保留列、不返還：row=" + now + " inB=" + e.inB(player));
                        return sourceTickets(e, sid) > 0;
                    }, e.step(() -> {
                        int reacquiredAt = e.server.getTicks();
                        c.assertTrue(reacquiredAt - releasedAt >= 199, "Q3_TICKET_REACQUIRED_BEFORE_BACKOFF：B 來源票依退避（200 tick）之後才重取：released=" + releasedAt
                                + " reacquired=" + reacquiredAt);
                        c.assertTrue(q3Errors(capture, sid) == 1, "Q3_ERROR_NOT_ONCE：每個 server instance 一則");
                        e.bController.setChamberUuid(chamberUuid);
                        M7HomeClosureGameTests.until(c, label + "/returned", 300, () -> e.homeRow() == null
                                && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(e.server, e.chamber), e.step(() -> {
                            c.assertTrue(e.inB(player), "Q3_NOT_RESUMED：B 修好之後返還續做，參與者回到 B 艙內");
                            c.assertTrue(q3Errors(capture, sid) == 1, "Q3_ERROR_NOT_ONCE：修好之後仍只一則");
                            e.assertNoSourceTicket(sid);
                            e.finish();
                        }), e.step(() -> { throw new GameTestException("Q3_NOT_RESUMED：B 修好、重取 B 來源票之後沒有完成返還：row=" + e.homeRow()); }));
                    }), e.step(() -> { throw new GameTestException("Q3_TICKET_NOT_REACQUIRED：退避期滿之後沒有重取 B 來源票：row=" + e.homeRow()); }));
                }), e.step(() -> { throw new GameTestException("Q3_TICKET_NOT_RELEASED：返還中的列遇到 B 端點持久失效時要釋放 B 來源票：row=" + e.homeRow() + " tickets="
                        + sourceTickets(e, sid)); }));
            });
        });
    }

    /**
     * T6-6（設計稿 7.1、2.6 第 2 點、13 節 T6-6 mutation「SEALED 不釋放 live runtime」「catalog 不健康當成未確認」；併入 T6-5 品質 M-2 的 controller 決定：PENDING 也當場進入 SEALED）：
     * 真入場（live runtime）選門、返還、PREPARE、READY 之後：
     * <ol>
     * <li>catalog 暫時不健康（同步設 loadError → 同步呼叫 → 還原）：{@code inspectEntry} 是 AUTHORITY_CORRUPT，但 exact live B 解析不到（{@code resolveActive} 要求 catalog 健康），
     *     HomePassage 判成 B 未載入：推進一次、不封存、不跨越、列不變（設計稿 R2-M1 的子情境在「物理先」的判定順序下走不到封存，見 T6-6 報告）。</li>
     * <li>testmod 讓這個 B 端點的 {@code inspectEntry} 回 AUTHORITY_CORRUPT，而且進入 SEALED 的寫出受控失敗一次（ROLL_FORWARD_PENDING）：current 是 SEALED(AUTHORITY_CORRUPT)、
     *     flushed 仍是 READY；同一步 B 門關上、A 準備票釋放、一則管理員 ERROR。</li>
     * <li>收斂之後 live runtime 與 B 來源票釋放，v1.6 D 的解除前提成立。</li>
     * </ol>
     * 永久封存列留在 journal。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_ready_authority_corrupt_seals_and_releases_live_runtime_windows", tickLimit = 2400)
    public void ready_authority_corrupt_seals_and_releases_live_runtime(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            e.requireStarted();
            var label = "ready_authority_corrupt_seals_and_releases_live_runtime";
            var capture = capture(hooks);
            e.awaitSuperposition(label, row -> {
                var sid = row.sessionUuid();
                var player = e.player(0);
                M7HomePassageSupport.enableHomePassage(sid, hooks);
                e.walkHome(sid, player, 11.5);
                M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, player, M7HomeSelectGameTests.doorCell(e, sid)));
                var passable = ChamberDoorService.DoorState.passable(e.frame.outwardFacing());
                M7HomeClosureGameTests.until(c, label + "/ready", 1200, () -> M7HomePassageSupport.ready(e.homeRow(), e.journal, sid) && M7HomePassageSupport.doorIs(e.b, e.frame, passable),
                        e.step(() -> {
                    c.assertTrue("HomeRuntime".equals(M7HomeCorridorGameTests.ownerType(e.chamber)), "M7_T65_PRECONDITION：前提：live runtime 持有這座艙：" + M7HomeCorridorGameTests.ownerType(e.chamber));
                    var ready = e.homeRow();
                    var before = M7HomePassageSupport.counts(sid);
                    var catalog = UniverseRegistryState.get(e.server);
                    var loadError = M4CandidateTestAccess.get(catalog, "loadError");
                    M4CandidateTestAccess.set(catalog, "loadError", "M7_T66_CATALOG_UNHEALTHY：testmod 讓 catalog 暫時不健康");
                    HomeEndpointAuthority.EntryStatus unhealthy;
                    try {
                        unhealthy = HomeEndpointAuthority.inspectEntry(e.server, e.entry);
                        HomePassage.tick(e.server, ready);
                    } finally {
                        M4CandidateTestAccess.set(catalog, "loadError", loadError);
                    }
                    var after = M7HomePassageSupport.counts(sid);
                    c.assertTrue(unhealthy == HomeEndpointAuthority.EntryStatus.AUTHORITY_CORRUPT && after.advanced() == before.advanced() + 1,
                            "M7_T65_PRECONDITION：前提（R3-M1）：catalog 不健康時 inspectEntry 是 AUTHORITY_CORRUPT、同步呼叫推進一次：" + unhealthy + " before=" + before + " after=" + after);
                    c.assertTrue(ready.equals(e.homeRow()) && ready.equals(e.journal.allSessions().get(sid)) && capture.marked(Level.WARN, MARKER, "寫入 SEALED", sid.toString()).isEmpty(),
                            "CATALOG_UNHEALTHY_SEALED_WITHOUT_EXACT_B：exact live B 解析不到時（物理訊號 NOT_LOADED）不封存：" + e.homeRow());
                    var fault = new M5GameTestSupport.FlushFault(e.server, "T6-6 GameTest 受控：進入 SEALED 的寫出失敗", 1,
                            state -> state.allSessions().get(sid) instanceof HomeSessionRecord now && now.state() == SessionState.SEALED
                                    && !(state.allFlushedSessions().get(sid) instanceof HomeSessionRecord flushed && flushed.state() == SessionState.SEALED));
                    M5GameTestSupport.installFlushProbe(c, fault, hooks);
                    // T6-6 fix1（品質 M-4）：「封存之後 B 來源票釋放」的前提——arm 之前這一列持有 B 來源票。
                    c.assertTrue(sourceTickets(e, sid) == 1, "M7_T65_PRECONDITION：前提：arm 之前這一列持有 B 來源票：" + sourceTickets(e, sid));
                    EntryAuthorityFault.arm(c, e.entry, HomeEndpointAuthority.EntryStatus.AUTHORITY_CORRUPT, hooks);
                    M7HomeClosureGameTests.until(c, label + "/pending", 10, () -> e.journal.allSessions().get(sid) instanceof HomeSessionRecord now && now.state() == SessionState.SEALED,
                            e.step(() -> {
                        var current = (HomeSessionRecord) e.journal.allSessions().get(sid);
                        c.assertTrue(current.home().sealedReason().orElse(null) == Seal.AUTHORITY_CORRUPT && e.journal.rollForwardPending(sid) && e.homeRow().state() == SessionState.PASSAGE_READY
                                        && fault.failures() == 1, "M7_T65_PRECONDITION：前提：進入 SEALED(AUTHORITY_CORRUPT) 的寫出受控失敗（ROLL_FORWARD_PENDING）：current=" + current + " flushed=" + e.homeRow()
                                        + " failures=" + fault.failures());
                        c.assertTrue(M7HomePassageSupport.doorIs(e.b, e.frame, ChamberDoorService.DoorState.CLOSED) && M7HomePassageSupport.rootTickets(e.server, sid) == 0,
                                "SEALED_PENDING_NOT_ENTERED：寫出沒有確認時也在同一步進入 SEALED（B 門關上、A 準備票釋放）：door=" + M7HomePassageSupport.door(e.b, e.frame) + " refs="
                                        + M7HomePassageSupport.rootTickets(e.server, sid));
                        c.assertTrue(errors(capture, sid, "回程進入 SEALED(AUTHORITY_CORRUPT)", "解除佔地", "封存紀錄保留在 journal，不歸檔、不刪除") == 1,
                                "PERMANENT_SEAL_ERROR_NOT_ONCE：進入 SEALED(AUTHORITY_CORRUPT) 一則管理員 ERROR：" + capture.matching(Level.ERROR, sid.toString()));
                        EntryAuthorityFault.disarm(e.entry);
                        fault.disarm();
                        e.journal.flush(e.server);
                        c.assertTrue(!e.journal.rollForwardPending(sid) && e.homeRow() != null && e.homeRow().state() == SessionState.SEALED, "M7_T65_PRECONDITION：前提：寫出收斂：" + e.homeRow());
                        M7HomeClosureGameTests.until(c, label + "/released", 10, () -> M7HomeCorridorGameTests.ownerType(e.chamber) == null && sourceTickets(e, sid) == 0, e.step(() -> {
                            c.assertTrue(((SuperpositionSessionManager) ChamberSessions.gateway()).permanentlySealedOnly(e.server, e.chamber),
                                    "SEALED_LIVE_RUNTIME_NOT_RELEASED：live runtime 釋放之後 v1.6 D 的解除前提成立");
                            finishSealed(c, e, hooks);
                        }), e.step(() -> { throw new GameTestException("SEALED_LIVE_RUNTIME_NOT_RELEASED：checked SEALED 之後 live runtime 與 B 來源票要釋放：owner="
                                + M7HomeCorridorGameTests.ownerType(e.chamber) + " tickets=" + sourceTickets(e, sid)); }));
                    }), e.step(() -> { throw new GameTestException("READY_CORRUPT_NOT_SEALED：READY 期間 B 端點是 AUTHORITY_CORRUPT 時要進 SEALED：row=" + e.homeRow()); }));
                }), e.step(() -> { throw new GameTestException("PASSAGE_NOT_READY：真入場選門之後沒有 READY：row=" + e.homeRow() + " door=" + M7HomePassageSupport.door(e.b, e.frame)); }));
            });
        });
    }

    /**
     * T6-6（設計稿 7.5 I-6、R2-M4）：{@code M7HomeEntryAuthorityFaultMixin} 讀的 arm 表（只在這裡）。key 是完整的 {@code EntryEndpoint}（record，值相等；每個 GameTest 有自己的 B 宇宙
     * 與艙，不會撞到其他案），值是要換成的回傳值（設計稿的 AUTHORITY_UNREADABLE；T6-6 另用 AUTHORITY_CORRUPT 造 READY 期間的永久封存，因為 catalog 不健康時 exact live B 解析不到）。
     * arm 時在 hooks 與這個 test 的 {@code TestListener} 兩處登記 disarm（通過、失敗與 tickLimit 逾時都會執行；比照 {@code M5GameTestSupport.installHook}）。mixin 只呼叫
     * {@link #armed}：一次 {@code ConcurrentHashMap.get}，不丟例外。
     * <p>T6-6 fix1（規格 M-5）：換成 AUTHORITY_CORRUPT／ENTRY_AUTHORITY_INVALID 只能 arm 在已清理的列（COLLAPSING 之後）：返還中的列會被 SSM 的 Q3 當成 B 端點持久失效
     * （釋放 B 來源票、記 ERROR）。AUTHORITY_UNREADABLE 不受這條限制（Q3 不處理它）。
     * <p>T6-6 fix1（品質 M-6）：原生 crash JVM（T6-7 的 {@code M7HomeProbe}，同一個 package）沒有 {@code TestContext}，用 {@link #armForProbe} arm、{@link #disarm} 解除——
     * 同一張表、mixin 照樣一次 {@code get}。生命週期：表是 static，只活在這個 JVM；crash phase 以 {@code Runtime.halt} 結束時隨 JVM 消失，reopen JVM 從空表開始，不需要
     * disarm。同一個 JVM 內要讓端點恢復時，由 arm 的那個 {@code M7HomeProbe} phase runner 自己呼叫 {@link #disarm}（沒有 hooks／listener 的保底，GameTest 不用這個入口）。
     */
    public static final class EntryAuthorityFault {
        private static final java.util.concurrent.ConcurrentHashMap<HomeSessionRecord.EntryEndpoint, HomeEndpointAuthority.EntryStatus> ARMED = new java.util.concurrent.ConcurrentHashMap<>();

        private EntryAuthorityFault() {}

        /** mixin 用：這個端點 arm 的回傳值；沒有 arm 時為 null。 */
        public static HomeEndpointAuthority.EntryStatus armed(HomeSessionRecord.EntryEndpoint endpoint) { return ARMED.get(endpoint); }

        static void arm(TestContext c, HomeSessionRecord.EntryEndpoint endpoint, HomeEndpointAuthority.EntryStatus status, M2CorridorGameTests.TestHooks hooks) {
            hooks.add(() -> disarm(endpoint));
            M5GameTestSupport.gameTestState(c).addListener(new net.minecraft.test.TestListener() {
                @Override public void onStarted(net.minecraft.test.GameTestState state) { }
                @Override public void onPassed(net.minecraft.test.GameTestState state, net.minecraft.test.TestRunContext context) { disarm(endpoint); }
                @Override public void onFailed(net.minecraft.test.GameTestState state, net.minecraft.test.TestRunContext context) { disarm(endpoint); }
                @Override public void onRetry(net.minecraft.test.GameTestState last, net.minecraft.test.GameTestState next, net.minecraft.test.TestRunContext context) { }
            });
            ARMED.put(endpoint, status);
        }

        /** 原生 JVM 用（T6-6 fix1 品質 M-6）：不需要 {@code TestContext}、不登記保底 disarm；生命週期與誰解除見類別 Javadoc。 */
        static void armForProbe(HomeSessionRecord.EntryEndpoint endpoint, HomeEndpointAuthority.EntryStatus status) {
            ARMED.put(java.util.Objects.requireNonNull(endpoint, "endpoint"), java.util.Objects.requireNonNull(status, "status"));
        }

        static void disarm(HomeSessionRecord.EntryEndpoint endpoint) { ARMED.remove(endpoint); }
    }

    /** 同步呼叫期間讓這個 SID 的 HOME 寫入一律被拒（journal 的已終局集合暫時含這個 SID；T6-5 D4 的造法）；呼叫前要求集合不含它（T6-5 品質 M-9），finally 移除。 */
    static void rejectingWrites(SessionRecoveryState journal, UUID sid, Runnable call) {
        @SuppressWarnings("unchecked") var terminated = (java.util.Set<UUID>) M4CandidateTestAccess.get(journal, "terminated");
        if (terminated.contains(sid)) throw new GameTestException("M7_T65_PRECONDITION：前提：journal 的已終局集合已含這個 SID，不能注入被拒：" + sid);
        terminated.add(sid);
        try { call.run(); }
        finally { terminated.remove(sid); }
    }

    /** 這個 SID、含全部 {@code fragments} 的 ERROR 則數。 */
    private static int errors(LogCapture capture, UUID sid, String... fragments) {
        var all = new ArrayList<>(List.of(fragments));
        all.add(sid.toString());
        return capture.matching(Level.ERROR, all.toArray(String[]::new)).size();
    }

    /** Q3 的 ERROR（SSM；字句涵蓋「結構被破壞」與「ledger／catalog 錯配」兩種原因）的則數。 */
    private static int q3Errors(LogCapture capture, UUID sid) {
        return errors(capture, sid, "B 端點的結構或身分紀錄不合法", "結構被破壞", "ledger／catalog 錯配", "B 修好之後會自動續做返還");
    }

    /** 這個 SID 在 B 的 Entry=B 來源票張數。 */
    private static int sourceTickets(M7HomeCorridorGameTests.HomeEntry e, UUID sid) { return M5GameTestSupport.tickets(e.b, "quantumchamber_source", sid).size(); }

    /**
     * 成功路徑的收尾，列是永久封存（不歸檔、不刪除，留在共用 GT server 的 journal）：{@code HomeEntry.finish} 要求沒有殘留，所以照成功路徑收掉 fixture（HomeEntry 的 finishing
     * 旗標以 testmod 反射設定），留下的列由它記 {@code M7_GT_LEFTOVER_HOME}。
     */
    private static void finishSealed(TestContext c, M7HomeCorridorGameTests.HomeEntry e, M2CorridorGameTests.TestHooks hooks) {
        M4CandidateTestAccess.set(e, "finishing", true);
        e.close();
        hooks.release();
        c.complete();
    }

    /** 收據的結案是 ENTRY_STOPPED、DoorGoal OPEN、evidence 的訊號是 {@code signal}。 */
    private static void requireEntryStopped(TestContext c, Trip t, HomeSessionRecord.Signal signal, String marker) {
        var receipt = t.receipt();
        c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close k && k.reason() == CloseReason.ENTRY_STOPPED
                && k.evidence() instanceof HomeSessionRecord.EntryStopped evidence && evidence.signal() == signal, marker + "：READY 期間 B 的訊號 " + signal + " 由回程終局 owner mint ENTRY_STOPPED："
                + receipt);
    }

    /** TRANSFER_RECOVERY_REQUIRED 的管理員 ERROR（進入 SEALED，帶解除路徑）的則數。 */
    private static int trrErrors(LogCapture capture, Trip t) {
        return capture.matching(Level.ERROR, "SEALED(TRANSFER_RECOVERY_REQUIRED)", "解除佔地", t.sid.toString()).size();
    }

    /** T6-6（T6-5 規格 M-1）：「要進入 SEALED(TRANSFER_RECOVERY_REQUIRED)，但這筆寫入被拒」的管理員 ERROR 的則數。 */
    private static int trrRejectedErrors(LogCapture capture, Trip t) {
        return capture.matching(Level.ERROR, "要進入 SEALED(TRANSFER_RECOVERY_REQUIRED)，但這筆寫入被拒", t.sid.toString()).size();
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

    // ---- 1.3.3 S19：回家旅程（HOME 列）的等待也有上限 ----

    private static final String S19_TIMED_OUT = "message.quantumchamber.m9.prepare_timed_out";

    /** 這個 SID 的收據是 `PREPARE_TIMEOUT` 的結案。 */
    private static boolean timeoutReceipt(M7HomePassageSupport.Dormant d) {
        try {
            return receipts(d.server).lookup(d.sid).filter(row -> row.home().closeIntent() instanceof Close close && close.reason() == CloseReason.PREPARE_TIMEOUT).isPresent();
        } catch (java.io.IOException failure) { throw new GameTestException("收據讀取失敗：" + failure); }
    }

    private static void powerB(M7HomePassageSupport.Dormant d, boolean on) {
        var power = d.p.frame.controllerPos().offset(d.p.frame.outwardFacing());
        ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(power, (on ? Blocks.REDSTONE_BLOCK : Blocks.AIR).getDefaultState(), 3));
    }

    /**
     * S19 的共同前段：HOME DORMANT → 參與者走進 B → PREPARE（延遲 FULL 擋住，A 準備票已取、B 門是 sealed 量子膜），上限的覆寫先設成不會到期。
     */
    private static void s19Prepared(M7HomePassageSupport.Dormant d, String label, java.util.function.Consumer<M9TestHooks.Limit> then) {
        M7HomePassageSupport.blockRootFull(d.sid, 2, d.hooks);
        var limit = M9TestHooks.overridePrepareTimeoutLimit(d.c, d.hooks, M9PrepareTimeoutSupport.UNSET);
        d.hooks.add(() -> powerB(d, true));
        d.enterFromOutside(() -> M7HomeClosureGameTests.until(d.c, label + "/prepare", 40, () -> tickets(d) > 0 && sealedDoor(d), d.step(() -> then.accept(limit)),
                d.step(() -> { throw new GameTestException("S19_FIXTURE（" + label + "）：沒有進入 PREPARE：row=" + d.row()); })));
    }

    /**
     * S19：回家旅程準備到一半 B 斷電，退回等待；{@code leave} 為真時參與者另外離開 B、不再回來，而且電恢復了（H4-1 的回家版）。等待的上限以 testmod 接點縮成 60 ticks：
     * 滿上限之前列還在；滿上限之後取消：列移除、收據是 `PREPARE_TIMEOUT`、整座艙（投影艙與原艙）不再被占用、A 準備票與來源票都放開、在線的參與者收到恰一則
     * 「目的地準備逾時，這趟已取消」。
     */
    private static void s19WaitExpires(TestContext c, int slot, String label, boolean leave) {
        var d = new M7HomePassageSupport.Dormant(c, slot);
        d.guard(() -> s19Prepared(d, label, limit -> {
            var participant = d.p.f.players.getFirst();
            limit.set(60);
            powerB(d, false);
            int lost = d.server.getTicks();
            d.nextTick(() -> {
                c.assertTrue(collapsing(d) && tickets(d) == 0, "S19_FIXTURE（" + label + "）：B 斷電之後退回 WAITING：row=" + d.row());
                M9PrepareTimeoutSupport.m9(participant);
                if (leave) {
                    d.leaveB();
                    powerB(d, true);
                }
                d.hold(50, () -> {
                    if (!collapsing(d) || !(d.row().home().closeIntent() instanceof None))
                        throw new GameTestException("HOME_WAIT_CANCELLED_EARLY（" + label + "）：滿上限之前列不變：now=" + d.server.getTicks() + " lost=" + lost + " row=" + d.row());
                }, () -> M7HomeClosureGameTests.until(c, label + "/cancelled", 60, () -> d.row() == null && !d.journal.allSessions().containsKey(d.sid)
                        && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(d.server, d.p.chamber), d.step(() -> {
                    c.assertTrue(d.server.getTicks() >= lost + 60 && timeoutReceipt(d), "HOME_WAIT_CLOSE_WRONG（" + label + "）：滿上限才取消，收據是 PREPARE_TIMEOUT：now=" + d.server.getTicks()
                            + " lost=" + lost);
                    var seen = M9PrepareTimeoutSupport.m9(participant);
                    c.assertTrue(seen.stream().filter(S19_TIMED_OUT::equals).count() == 1, "HOME_WAIT_PROMPT（" + label + "）：參與者收到恰一則逾時取消的提示：" + seen);
                    c.assertTrue(tickets(d) == 0, "HOME_WAIT_ROOT_TICKET_LEFT（" + label + "）：A 準備票已放開：" + tickets(d));
                    d.assertNoSourceTicket();
                    d.finish();
                }), d.step(() -> { throw new GameTestException("HOME_WAIT_NOT_CANCELLED（" + label + "）：回家旅程的等待滿上限之後沒有取消、整座艙仍被占用：row=" + d.row()); })));
            });
        }));
    }

    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_s19_home_wait_expiry_cancels_windows", tickLimit = 1200)
    public void s19_home_wait_expiry_cancels_and_frees_both_chambers(TestContext c) {
        s19WaitExpires(c, 241, "s19_home_wait_expiry_cancels_and_frees_both_chambers", false);
    }

    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_s19_home_wait_expires_after_everyone_left_windows", tickLimit = 1200)
    public void s19_home_wait_expires_after_everyone_left(TestContext c) {
        s19WaitExpires(c, 242, "s19_home_wait_expires_after_everyone_left", true);
    }

    /** S19（M9 第 24 題不變）：回家旅程「準備中」不設上限：上限縮成 20 ticks，準備中停 80 ticks，列不變、不結案、A 準備票還在。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_s19_home_prepare_never_times_out_windows", tickLimit = 1200)
    public void s19_home_prepare_never_times_out(TestContext c) {
        var label = "s19_home_prepare_never_times_out";
        var d = new M7HomePassageSupport.Dormant(c, 243);
        d.guard(() -> s19Prepared(d, label, limit -> {
            limit.set(20);
            var start = d.counts();
            d.hold(80, () -> {
                if (!collapsing(d) || !(d.row().home().closeIntent() instanceof None) || tickets(d) == 0)
                    throw new GameTestException("HOME_PREPARE_TIMED_OUT：回家旅程準備中不得因上限取消：row=" + d.row() + " refs=" + tickets(d));
            }, () -> {
                d.requireAdvanced(start, "準備中超過上限");
                limit.set(M9PrepareTimeoutSupport.UNSET);
                d.closeOut(label, d::finish);
            });
        }));
    }

    /**
     * S19：等待到期時投影艙缺一格外殼（也沒電）：不凍結結案（結案要當站是合法投影才收得了尾）、不封存，列不變。補回、復電之後以原艙停止收尾（沒有卡住）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_s19_home_wait_expiry_broken_station_keeps_waiting_windows", tickLimit = 1200)
    public void s19_home_wait_expiry_broken_station_keeps_waiting(TestContext c) {
        var label = "s19_home_wait_expiry_broken_station_keeps_waiting";
        var d = new M7HomePassageSupport.Dormant(c, 244);
        d.guard(() -> s19Prepared(d, label, limit -> {
            var wall = ChamberGeometry.localToWorld(d.p.frame, 0, 3, 3);
            var original = d.p.b.getBlockState(wall);
            d.hooks.add(() -> { if (!d.p.b.getBlockState(wall).equals(original)) ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(wall, original, 3)); });
            limit.set(40);
            powerB(d, false);
            ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(wall, Blocks.AIR.getDefaultState(), 3));
            var start = d.counts();
            d.hold(100, () -> {
                var row = d.row();
                if (row == null || row.state() != SessionState.COLLAPSING || !(row.home().closeIntent() instanceof None))
                    throw new GameTestException("HOME_WAIT_FROZEN_ON_BROKEN_STATION：當站外殼不完整時不得凍結結案、不封存：row=" + row);
            }, () -> {
                d.requireAdvanced(start, "等待到期、當站外殼不完整");
                limit.set(M9PrepareTimeoutSupport.UNSET);
                ChamberProtectionService.get().authorizedMutation(() -> d.p.b.setBlockState(wall, original, 3));
                powerB(d, true);
                d.closeOut(label, d::finish);
            });
        }));
    }

    /**
     * S19：從投影艙出發、停在 DORMANT 的回家旅程（參與者不在 B 艙內、不再回來）。等待的上限縮成 40 ticks：滿上限之前維持 DORMANT、沒有提交；滿上限之後先走既有的
     * MEASURED→COLLAPSING 提交（恰一筆），再照等待到期取消：列移除、收據是 `PREPARE_TIMEOUT`、整座艙不再被占用。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_door_s19_home_dormant_wait_expires_windows", tickLimit = 1200)
    public void s19_home_dormant_wait_expires(TestContext c) {
        var label = "s19_home_dormant_wait_expires";
        var d = new M7HomePassageSupport.Dormant(c, 245);
        d.guard(() -> {
            var limit = M9TestHooks.overridePrepareTimeoutLimit(c, d.hooks, M9PrepareTimeoutSupport.UNSET);
            M7HomePassageSupport.enableHomePassage(d.sid, d.hooks);
            d.hold(3, d::requireDormant, () -> {
                limit.set(40);
                d.hold(30, d::requireDormant, () -> M7HomeClosureGameTests.until(c, label + "/cancelled", 80, () -> d.row() == null && !d.journal.allSessions().containsKey(d.sid)
                        && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(d.server, d.p.chamber), d.step(() -> {
                    c.assertTrue(d.writes.collapsingAttempts == 1 && timeoutReceipt(d), "HOME_DORMANT_CLOSE_WRONG：先提交 COLLAPSING 恰一筆，再以 PREPARE_TIMEOUT 結案：writes=" + d.writes.kinds());
                    d.assertNoSourceTicket();
                    d.finish();
                }), d.step(() -> { throw new GameTestException("HOME_DORMANT_NOT_CANCELLED：DORMANT 的等待滿上限之後沒有取消：row=" + d.row() + " writes=" + d.writes.kinds()); })));
            });
        });
    }
}
