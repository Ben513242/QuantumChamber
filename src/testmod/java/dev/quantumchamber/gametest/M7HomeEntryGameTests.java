package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomePassageSupport.INSIDE_B;
import static dev.quantumchamber.gametest.M7HomePassageSupport.OUTSIDE_A;
import static dev.quantumchamber.gametest.M7HomePassageSupport.comparator;
import static dev.quantumchamber.gametest.M7HomePassageSupport.entryEvaluations;
import static dev.quantumchamber.gametest.M7HomePassageSupport.holdBTicking;
import static dev.quantumchamber.gametest.M7HomePassageSupport.moveLive;
import static dev.quantumchamber.gametest.M7HomePassageSupport.plainDoor;
import static dev.quantumchamber.gametest.M7HomePassageSupport.power;
import static dev.quantumchamber.gametest.M7HomePassageSupport.useDoor;

import dev.quantumchamber.chamber.ChamberActivationService;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberPowerState;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRecord;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessionGateway;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.M7HomeFeedback;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.HomeRootTickets;
import dev.quantumchamber.collapse.HomeTicketFaultFixture;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.network.packet.s2c.play.OverlayMessageS2CPacket;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.ActionResult;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.dimension.DimensionType;
import org.apache.logging.log4j.Level;

/**
 * M7 T7-1（T7 設計稿 9.1、9.2；使用者 2026-12-01 選「拆成兩段（建議）」）：第 7 段 {@code Entry} 的短案——B 正式入口的比較器、重試記號、收尾 latch 與門的
 * callback。B 是 fixture 造出的確認合法 COMPLETE B（{@code M7HomeCorridorGameTests.HomeEntry}、{@code M7HomePassageSupport.Trip}；A 以正式 {@code attemptArm} 登記），
 * 協調器的 B 分支以 {@link M7HomeProbe#enableEntry} 依 B 端點開放（設計稿 7.3）。每一個負向斷言的窗口都要求協調器在窗口內評估這座 B（設計稿 7.4，
 * {@code M7HomePassageSupport.entryWindow}）。入場需要原生玩家 checkpoint，所以全部是 Windows 案（batch 以 {@code _windows} 結尾）。T7-2、T7-3 再加案（設計稿 9.2）。
 */
public final class M7HomeEntryGameTests implements FabricGameTest {
    private static SuperpositionSessionManager gate() { return (SuperpositionSessionManager) ChamberSessions.gateway(); }

    // ---------------------------------------------------------------- V02：未核實的投影

    /**
     * V02（plan :381、:395 M1、M8）：一座 B 依序是 PENDING、錯 frame（Controller 轉向，與 ledger 的朝向不符）、原艙不在（A 的 registry 紀錄暫時移除；投影是 COMPLETE），
     * 每一段 B 都有電、封艙、艙內有全員藥效的玩家、鉤子已開放：比較器 0、沒有暫占、不呼叫 start、不 registerOrigin、B 沒有 chamber UUID、registry 不變，協調器持續評估。
     * 最後還原 A 的紀錄（已核實）作正向對照：同一次刷新就開始 START_CHECK（7），B 斷電取消。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_unverified_projection_stays_inert_windows", tickLimit = 900)
    public void entry_unverified_projection_stays_inert(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        Unverified u;
        try { u = new Unverified(c, hooks); }
        catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
        var label = "entry_unverified_projection_stays_inert";
        var origins = M7HomePassageSupport.origins(u.server);
        var key = u.b.getRegistryKey();
        var pos = u.frame.controllerPos();
        int calls = M7HomeProbe.entryPassed(key, pos) + M7HomeProbe.entryBlocked(key, pos);
        Runnable inert = () -> {
            var controller = u.controller();
            if (comparator(u.b, u.frame) != 0 || M7HomeCorridorGameTests.provisionalSid(u.chamber) != null
                    || M7HomeProbe.entryPassed(key, pos) + M7HomeProbe.entryBlocked(key, pos) != calls)
                throw new GameTestException("UNVERIFIED_NOT_INERT：未核實的投影必須比較器 0、不暫占、不呼叫 start：comparator=" + comparator(u.b, u.frame)
                        + " provisional=" + M7HomeCorridorGameTests.provisionalSid(u.chamber) + " calls=" + (M7HomeProbe.entryPassed(key, pos) + M7HomeProbe.entryBlocked(key, pos)) + "/" + calls);
            // 「原艙不在」那一段 A 的紀錄是測試暫時移除的，所以這裡核「沒有新增」：現在的 ORIGIN 都是開始時就有的。
            if (controller == null || controller.chamberUuid() != null || controller.instanceKind() != ChamberInstanceKind.PROJECTION
                    || !origins.keySet().containsAll(M7HomePassageSupport.origins(u.server).keySet()))
                throw new GameTestException("UNVERIFIED_IDENTITY_WRITTEN：不得 registerOrigin 或寫 B 的 chamber UUID：controller=" + controller + " origins=" + M7HomePassageSupport.origins(u.server));
        };
        // T7-4 fix2c：這座 B 從頭到尾沒有會期（沒有來源票），三個窗口的 B ticking 由測試票保持到本案收尾（hooks 釋放），不靠玩家移入 B 才非同步套上的原版 PLAYER ticket。
        holdBTicking(u.b, u.frame, hooks);
        u.until(label + "/b_ticking", 200, () -> M7HomePassageSupport.entryTicking(u.b, u.frame), () -> {
            M7HomePassageSupport.enableEntry(u.b, u.frame, hooks);
            ChamberControllerBlock.refreshState(u.b, pos);
            inert.run();
            // PENDING
            M7HomePassageSupport.entryWindow(c, u.b, u.frame, 21, 1, 100, "PENDING", u::nextTick, inert, () -> {
                // 錯 frame：投影轉 COMPLETE，但 B 的 Controller 朝向與 ledger 不符。
                u.complete();
                u.rotate(u.frame.outwardFacing().rotateYClockwise());
                inert.run();
                M7HomePassageSupport.entryWindow(c, u.b, u.frame, 21, 1, 100, "錯 frame", u::nextTick, inert, () -> {
                    // 原艙不在：先移除 A 的 registry 紀錄，再把朝向轉回（COMPLETE、端點本身合法）。
                    u.removeRoot();
                    u.rotate(u.frame.outwardFacing());
                    inert.run();
                    M7HomePassageSupport.entryWindow(c, u.b, u.frame, 21, 1, 100, "原艙不在", u::nextTick, inert, () -> {
                        // 正向對照：還原 A 的紀錄（已核實）→ 同一次刷新開始 START_CHECK；B 斷電取消。
                        u.restoreRoot();
                        ChamberControllerBlock.refreshState(u.b, pos);
                        var sid = M7HomeCorridorGameTests.provisionalSid(u.chamber);
                        c.assertTrue(sid != null && comparator(u.b, u.frame) == 7, "VERIFIED_CONTROL_NOT_STARTED：還原原艙之後已核實的 B 必須開始 START_CHECK：provisional=" + sid
                                + " comparator=" + comparator(u.b, u.frame));
                        power(u.b, u.frame, false);
                        c.assertTrue(M7HomeCorridorGameTests.provisionalSid(u.chamber) == null && comparator(u.b, u.frame) == 0 && !gate().globalChamberBusy(u.server, u.chamber),
                                "對照收尾：B 斷電取消自己的 STAGING");
                        c.assertTrue(M7HomePassageSupport.origins(u.server).equals(origins) && u.controller().chamberUuid() == null, "registry 不變、B 沒有 chamber UUID");
                        hooks.release();
                        c.complete();
                    });
                });
            });
        });
    }

    // ---------------------------------------------------------------- 比較器與 A 的保護

    /**
     * plan :381、:349 的 15，:395 M2～M4、M7（設計稿 2.3、M-6 ①②）。T6 Trip fixture（已選定、全員已返還的 DORMANT）＋B 端點登記：
     * <ol>
     * <li>M-6 ②：A 有電、enabled、POWERED，B 斷電刷新之後 A 的 registry 仍是 POWERED；B 顯示 11（選定的列 returnToEntry 不寫）。</li>
     * <li>參與者走進 B → PASSAGE_READY：B 15、A 11；A 斷電不誤取消（列仍是 READY、沒有停止），普通玩家拆 A 被拒。</li>
     * <li>M-6 ①：收尾移除之後 A 斷電、OFF、已核對（可拆），再暫占（B 端的 START_CHECK 由此開始），在 A 下一次刷新之前與之後都不能拆 A。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_comparator_follows_local_stage_windows", tickLimit = 2400)
    public void entry_comparator_follows_local_stage_and_a_stays_protected(TestContext c) {
        var t = new M7HomePassageSupport.Trip(c, 1, Direction.NORTH, BlockPos.ORIGIN, 130, false);
        t.guard(() -> {
            var label = "entry_comparator_follows_local_stage_and_a_stays_protected";
            M7HomePassageSupport.enableEntry(t.b, t.frame, t.hooks);
            t.f.power();
            // fixture 建好的那個 tick 兩端的 Controller 還在等 load-sync（neighbor update 的刷新會略過），等 A 已 POWERED、B 已刷新過再開始。
            var bController = controller(t.b, t.frame);
            M7HomeClosureGameTests.until(c, label + "/loaded", 40, () -> powerState(t.server, t.chamber) == ChamberPowerState.POWERED && bController.powerInitialized(),
                    t.step(() -> comparatorStages(c, t, label)), t.step(() -> {
                        throw new GameTestException("M7_T71_PRECONDITION：A 有電、enabled、POWERED，B 已刷新：A=" + powerState(t.server, t.chamber) + " B=" + bController.powerInitialized());
                    }));
        });
    }

    /** {@link #entry_comparator_follows_local_stage_and_a_stays_protected} 在兩端都已 load-sync 之後的本體。 */
    private static void comparatorStages(TestContext c, M7HomePassageSupport.Trip t, String label) {
        var a = c.getWorld();
        var shell = t.frame.controllerPos().down(3);
        {
            c.assertTrue(a.isReceivingRedstonePower(t.frame.controllerPos()) && powerState(t.server, t.chamber) == ChamberPowerState.POWERED,
                    "M7_T71_PRECONDITION：A 有電、enabled、POWERED：" + powerState(t.server, t.chamber));
            int before = entryEvaluations(t.b, t.frame);
            power(t.b, t.frame, false);
            M7HomePassageSupport.requireEntryEvaluated(c, t.b, t.frame, before, "B 斷電刷新");
            c.assertTrue(powerState(t.server, t.chamber) == ChamberPowerState.POWERED, "ENTRY_WROTE_ROOT_POWER：B 斷電刷新之後 A 的 registry 必須仍是 POWERED：" + powerState(t.server, t.chamber));
            c.assertTrue(comparator(t.b, t.frame) == 11 && t.row() != null && t.row().state() == SessionState.MEASURED
                    && t.row().home().selection() instanceof HomeSessionRecord.Selected, "選定的 DORMANT：B 斷電顯示 11、列不變：B=" + comparator(t.b, t.frame) + " row=" + t.row());
            power(t.b, t.frame, true);
            // T7-2（T7-1 品質審查 Q-M4）：只等 B 15，再明確刷新 A 並核 A 11（A_USES_B_PRESENCE），marker 不取決於 A 的排程刷新先後。
            t.enterFromOutside(List.of(0), () -> t.awaitPassage(label, () -> M7HomeClosureGameTests.until(c, label + "/fifteen", 45,
                    () -> comparator(t.b, t.frame) == 15, t.step(() -> {
                        // A 的比較器可能還是 READY 之前那次刷新的值：B 15 之後明確刷新 A 一次再核，A 必須仍是 11（不採用 B 的 local presence，M2）。
                        ChamberControllerBlock.refreshState(a, t.frame.controllerPos());
                        c.assertTrue(comparator(a, t.frame) == 11 && comparator(t.b, t.frame) == 15, "A_USES_B_PRESENCE：B 15 時 A 刷新之後必須仍是 11：A=" + comparator(a, t.frame)
                                + " B=" + comparator(t.b, t.frame));
                        c.assertTrue(!ChamberProtectionService.get().mayMutate(a, shell) && !a.setBlockState(shell, net.minecraft.block.Blocks.DIRT.getDefaultState()),
                                "A_UNPROTECTED：READY 期間普通玩家拆 A 必須被拒");
                        var ready = t.row();
                        t.f.power();
                        c.assertTrue(!a.isReceivingRedstonePower(t.frame.controllerPos()), "A 斷電");
                        t.hold(25, () -> {
                            var row = t.row();
                            if (row == null || row.state() != SessionState.PASSAGE_READY || row.home().stopReason().isPresent() || !(row.home().closeIntent() instanceof HomeSessionRecord.None))
                                throw new GameTestException("A_LOW_CANCELLED_READY：READY 期間 A 斷電不得取消回程：row=" + row);
                        }, () -> {
                            c.assertTrue(comparator(t.b, t.frame) == 15 && comparator(a, t.frame) == 11 && ready.sessionUuid().equals(t.sid),
                                    "A 斷電之後 B 仍 15、A 11：B=" + comparator(t.b, t.frame) + " A=" + comparator(a, t.frame));
                            c.assertTrue(!ChamberProtectionService.get().mayMutate(a, shell), "A_UNPROTECTED：A 斷電之後仍受保護");
                            t.closeOut(label, () -> {
                                // M-6 ①：A 斷電、OFF、已核對 → 暫占 → A 下一次刷新之前與之後都不能拆。
                                ChamberControllerBlock.refreshState(a, t.frame.controllerPos());
                                c.assertTrue(powerState(t.server, t.chamber) == ChamberPowerState.OFF && ChamberProtectionService.get().mayMutate(a, shell),
                                        "M7_T71_PRECONDITION：收尾之後 A 斷電、OFF、已核對（可拆）：" + powerState(t.server, t.chamber));
                                var claim = UUID.randomUUID();
                                c.assertTrue(gate().claimProvisional(t.server, t.chamber, claim), "暫占（START_CHECK 的第一步）");
                                boolean beforeRefresh = !ChamberProtectionService.get().mayMutate(a, shell);
                                ChamberControllerBlock.refreshState(a, t.frame.controllerPos());
                                boolean afterRefresh = !ChamberProtectionService.get().mayMutate(a, shell);
                                gate().cancelProvisional(t.server, t.chamber, claim);
                                c.assertTrue(beforeRefresh && afterRefresh, "A_UNPROTECTED_DURING_STAGING：暫占起 A 就受保護（下一次刷新之前與之後）：before=" + beforeRefresh
                                        + " after=" + afterRefresh);
                                t.finish();
                            });
                        });
                    }), t.step(() -> { throw new GameTestException("ENTRY_COMPARATOR：READY 時 B 15：B=" + comparator(t.b, t.frame) + " A=" + comparator(a, t.frame)); }))));
        }
    }

    /** 同艙另一端 busy（另一個暫占占著這座艙）：已核實、條件齊的 B 仍是 11、不暫占、不呼叫 start；另一端釋放之後同一個 B 就開始（正向對照）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_busy_elsewhere_shows_eleven_windows", tickLimit = 1200)
    public void entry_busy_elsewhere_shows_eleven_and_never_starts(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var label = "entry_busy_elsewhere_shows_eleven_and_never_starts";
            var key = e.b.getRegistryKey();
            var pos = e.frame.controllerPos();
            // T7-4 fix2c：另一端暫占期間 B 沒有會期（沒有來源票），窗口的 B ticking 由測試票保持到本案收尾。
            holdBTicking(e.b, e.frame, hooks);
            M7HomeClosureGameTests.until(c, label + "/b_ticking", 200, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
                var other = UUID.randomUUID();
                c.assertTrue(gate().claimProvisional(e.server, e.chamber, other), "同艙另一端暫占");
                hooks.add(() -> gate().cancelProvisional(e.server, e.chamber, other));
                M7HomePassageSupport.enableEntry(e.b, e.frame, hooks);
                int calls = M7HomeProbe.entryPassed(key, pos) + M7HomeProbe.entryBlocked(key, pos);
                ChamberControllerBlock.refreshState(e.b, pos);
                M7HomePassageSupport.entryWindow(c, e.b, e.frame, 61, 3, 150, "另一端 busy", e::nextTick, () -> {
                    if (comparator(e.b, e.frame) != 11 || !other.equals(M7HomeCorridorGameTests.provisionalSid(e.chamber))
                            || M7HomeProbe.entryPassed(key, pos) + M7HomeProbe.entryBlocked(key, pos) != calls || e.homeRow() != null)
                        throw new GameTestException("BUSY_ELSEWHERE_STARTED：另一端 busy 時已核實的 B 必須 11、不暫占、不呼叫 start：comparator=" + comparator(e.b, e.frame)
                                + " provisional=" + M7HomeCorridorGameTests.provisionalSid(e.chamber));
                }, () -> {
                    gate().cancelProvisional(e.server, e.chamber, other);
                    ChamberControllerBlock.refreshState(e.b, pos);
                    var sid = M7HomeCorridorGameTests.provisionalSid(e.chamber);
                    c.assertTrue(sid != null && !sid.equals(other) && comparator(e.b, e.frame) == 7, "BUSY_CONTROL_NOT_STARTED：另一端釋放之後同一個 B 必須開始：provisional=" + sid);
                    power(e.b, e.frame, false);
                    c.assertTrue(M7HomeCorridorGameTests.provisionalSid(e.chamber) == null && comparator(e.b, e.frame) == 0, "對照收尾：B 斷電取消");
                    e.finish();
                });
            }), e.timeout(label + "/b_ticking"));
        });
    }

    // ---------------------------------------------------------------- B 斷電

    /**
     * 設計稿 4.1、I-1、M16～M19：(a) START_CHECK 未 FULL（擋票）時 B 斷電：同一次刷新取消、釋票、B 0、重試記號為假；下一個 tick（早於下一次排程刷新）再上電，
     * neighbor update 的刷新就開出新的 START_CHECK。期間 B 的排程刷新顯示 7（自己的 STAGING 是 ARMING）。(b) 未選定的 SUPERPOSITION 時 B 斷電：協調器轉 RETURNING
     * → 回 B，記號為假（ARMING 已清）；再上電立刻開新的 START_CHECK（v1.6 E :522）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_low_cancels_staging_and_corridor_windows", tickLimit = 3000)
    public void entry_low_cancels_staging_and_unselected_corridor(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var label = "entry_low_cancels_staging_and_unselected_corridor";
            var player = e.player(0);
            var pos = e.frame.controllerPos();
            // T7-4 fix2c：STAGING（START_CHECK）期間 production 還沒有取 B 的來源票（checked ARMING 才取），窗口的 B ticking 由測試票保持到本案收尾。
            holdBTicking(e.b, e.frame, hooks);
            M7HomeClosureGameTests.until(c, label + "/b_ticking", 200, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
                M7HomePassageSupport.enableEntry(e.b, e.frame, hooks);
                ChamberControllerBlock.refreshState(e.b, pos);
                var first = M7HomeCorridorGameTests.provisionalSid(e.chamber);
                c.assertTrue(first != null && comparator(e.b, e.frame) == 7, "協調器開始 START_CHECK：provisional=" + first);
                M7HomePassageSupport.holdStartCheck(e.server, first);
                c.assertTrue(e.bController.candidateRetryRequiresLow(), "受理之後重試記號為真");
                M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "STAGING（擋票）", e::nextTick, () -> {
                    if (!first.equals(M7HomeCorridorGameTests.provisionalSid(e.chamber)) || e.homeRow() != null || comparator(e.b, e.frame) != 7)
                        throw new GameTestException("OWN_STAGING_NOT_ARMING：自己的 STAGING 期間 B 的排程刷新必須顯示 7：comparator=" + comparator(e.b, e.frame)
                                + " provisional=" + M7HomeCorridorGameTests.provisionalSid(e.chamber));
                }, () -> {
                    power(e.b, e.frame, false);
                    c.assertTrue(M7HomeCorridorGameTests.provisionalSid(e.chamber) == null && HomeTicketFaultFixture.count(e.a, first) == 0 && comparator(e.b, e.frame) == 0
                            && !gate().globalChamberBusy(e.server, e.chamber), "STAGING_NOT_CANCELLED_ON_LOW：B 斷電同一次刷新取消暫占、釋放 START_CHECK 票、B 0：provisional="
                            + M7HomeCorridorGameTests.provisionalSid(e.chamber) + " refs=" + HomeTicketFaultFixture.count(e.a, first) + " comparator=" + comparator(e.b, e.frame));
                    c.assertTrue(!e.bController.candidateRetryRequiresLow(), "RETRY_KEPT_AFTER_LOW_CANCEL：B 斷電造成的取消之後記號為假");
                    e.nextTick(() -> {
                        power(e.b, e.frame, true);
                        var second = M7HomeCorridorGameTests.provisionalSid(e.chamber);
                        c.assertTrue(second != null && !second.equals(first) && comparator(e.b, e.frame) == 7,
                                "LOW_CANCEL_NO_RESTART：斷電取消之後下一個 tick 再上電，必須立刻開新的 START_CHECK：provisional=" + second + " comparator=" + comparator(e.b, e.frame));
                        // (b) 未選定的 SUPERPOSITION 時 B 斷電。
                        e.awaitSuperposition(label, row -> {
                            c.assertTrue(row.sessionUuid().equals(second) && !e.bController.candidateRetryRequiresLow(), "RETRY_KEPT_AFTER_ARMING：checked ARMING 之後記號為假：" + row.sessionUuid());
                            power(e.b, e.frame, false);
                            var returning = e.homeRow();
                            c.assertTrue(returning != null && returning.state() == SessionState.RETURNING && returning.home().selection() instanceof HomeSessionRecord.Unselected,
                                    "LOW_NOT_RETURNING：B 斷電由協調器轉 checked RETURNING：" + returning);
                            e.awaitReleased(second, label + "/returned", null, () -> {
                                c.assertTrue(e.inB(player) && player.hasStatusEffect(ModEffects.QUANTUM_STATE) && !e.bController.rearmRequiresPlayerClose()
                                        && !e.bController.candidateRetryRequiresLow(), "NOT_BACK_IN_B：回到 B、藥效保留、未選定返還不上 latch、記號為假");
                                power(e.b, e.frame, true);
                                var third = M7HomeCorridorGameTests.provisionalSid(e.chamber);
                                c.assertTrue(third != null && comparator(e.b, e.frame) == 7, "RETURN_TO_B_NO_RESTART：回 B 之後再上電立刻開新的 START_CHECK：provisional=" + third);
                                power(e.b, e.frame, false);
                                c.assertTrue(M7HomeCorridorGameTests.provisionalSid(e.chamber) == null, "收尾：B 斷電取消");
                                e.finish();
                            });
                        });
                    });
                });
            }), e.timeout(label + "/b_ticking"));
        });
    }

    // ---------------------------------------------------------------- B 收尾 latch

    /**
     * plan :577、V12（設計稿第 6 節 M5、M6、M11b）：PASSAGE_READY 期間參與者親手關 B 門（PARTICIPANT_CLOSED）→ 收尾：門 CLOSED、參與者在 B 艙內有藥效、B 有電。收尾移除的
     * 那一個 tick，磁碟上 B Controller 的已存 NBT 已是 latch＝true（checkpoint 之前就設）；之後 B 3、連續三個刷新窗口沒有新 SID；斷電再供電、系統改門、{@code /reload} 都
     * 不解鎖；玩家親手開一次、關一次 → 新 SID 的 STAGING。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_closure_latches_b_windows", tickLimit = 3000)
    public void entry_closure_latches_b_until_player_recloses(TestContext c) {
        var t = new M7HomePassageSupport.Trip(c, 1, Direction.NORTH, BlockPos.ORIGIN, 131, false);
        t.guard(() -> {
            var label = "entry_closure_latches_b_until_player_recloses";
            var pos = t.frame.controllerPos();
            var player = t.player(0);
            M7HomePassageSupport.enableEntry(t.b, t.frame, t.hooks);
            t.enterFromOutside(List.of(0), () -> t.awaitPassage(label, () -> {
                var sid = t.sid;
                c.assertTrue(useDoor(t.b, t.frame, player), "參與者親手關 B 門");
                // 收尾可能在同一次呼叫裡就完成（凍結 CLOSE → 改門 → checkpoint → 收據 → 移除）：列還在就核列，已移除就核收據。
                var closed = t.journal.allSessions().get(sid) instanceof HomeSessionRecord row ? row : t.receipt();
                c.assertTrue(closed != null && closed.home().closeIntent() instanceof HomeSessionRecord.Close close
                        && close.reason() == HomeSessionRecord.CloseReason.PARTICIPANT_CLOSED, "PARTICIPANT_CLOSED 已凍結：" + closed);
                M7HomeClosureGameTests.until(c, label + "/removed", 300, () -> t.row() == null && !t.journal.allSessions().containsKey(sid), t.step(() -> {
                    String disk;
                    try { disk = M5CollapseDiskEvidence.blockEntityBoolean(DimensionType.getSaveDirectory(t.b.getRegistryKey(), t.server.getSavePath(WorldSavePath.ROOT)), pos,
                            "RearmRequiresPlayerClose"); }
                    catch (java.io.IOException failure) { throw new GameTestException("讀 B Controller 的已存 NBT 失敗：" + failure); }
                    c.assertTrue("true".equals(disk), "B_LATCH_NOT_ON_DISK：收尾移除時 B Controller 的已存 NBT 必須已是 latch＝true（checkpoint 之前設）：" + disk);
                    var controller = controller(t.b, t.frame);
                    c.assertTrue(controller.rearmRequiresPlayerClose() && plainDoor(t.b, t.frame, false) && inside(t.frame, player) && player.getServerWorld() == t.b
                            && player.hasStatusEffect(ModEffects.QUANTUM_STATE) && t.b.isReceivingRedstonePower(pos),
                            "M7_T71_PRECONDITION：收尾之後 B latch、門 CLOSED、參與者在 B 艙內有藥效、B 有電：door=" + M7HomePassageSupport.door(t.b, t.frame));
                    Runnable noStart = () -> {
                        if (M7HomeCorridorGameTests.provisionalSid(t.chamber) != null || M7RearmGameTests.departed(t.server, t.chamber))
                            throw new GameTestException("B_RESTARTED_WHILE_LATCHED：收尾之後 latch 期間不得開新 SID：provisional=" + M7HomeCorridorGameTests.provisionalSid(t.chamber)
                                    + " sessions=" + M7RearmGameTests.sessionsOf(t.server, t.chamber));
                    };
                    // T7-4 fix2c：收尾已釋放 B 的來源票（同 EntryTrip 的 JOIN 案），之後各窗口的 B ticking 由測試票保持到本案收尾。
                    holdBTicking(t.b, t.frame, t.hooks);
                    M7HomePassageSupport.entryWindow(c, t.b, t.frame, 61, 3, 200, "收尾之後的三個刷新窗口", t::nextTick, noStart, () -> {
                        c.assertTrue(comparator(t.b, t.frame) == 3, "B_NOT_IDLE_AFTER_CLOSURE：收尾之後 B 比較器 3：" + comparator(t.b, t.frame));
                        power(t.b, t.frame, false);
                        c.assertTrue(comparator(t.b, t.frame) == 0 && controller.rearmRequiresPlayerClose(), "LATCH_CLEARED_BY_LOW：B 斷電：0、latch 不清");
                        power(t.b, t.frame, true);
                        noStart.run();
                        c.assertTrue(comparator(t.b, t.frame) == 3 && controller.rearmRequiresPlayerClose(), "LATCH_CLEARED_BY_POWER_CYCLE：再供電仍 3、latch 不清");
                        var doors = new ChamberDoorService();
                        c.assertTrue(doors.applyTarget(t.b, t.frame, ChamberDoorService.DoorState.OPEN).succeeded()
                                && doors.applyTarget(t.b, t.frame, ChamberDoorService.DoorState.CLOSED).succeeded(), "系統改門（開、關）");
                        noStart.run();
                        c.assertTrue(comparator(t.b, t.frame) == 3 && controller.rearmRequiresPlayerClose(), "LATCH_CLEARED_BY_SYSTEM_DOOR：系統改門之後仍 3、latch 不清");
                        M7HomePassageSupport.reload(t.server);
                        ChamberControllerBlock.refreshState(t.b, pos);
                        noStart.run();
                        c.assertTrue(comparator(t.b, t.frame) == 3 && controller.rearmRequiresPlayerClose(), "LATCH_CLEARED_BY_RELOAD：/reload 之後仍 3、latch 不清");
                        M7HomePassageSupport.entryWindow(c, t.b, t.frame, 21, 1, 100, "斷電再供電、系統改門、/reload 之後", t::nextTick, noStart, () -> {
                            c.assertTrue(useDoor(t.b, t.frame, player) && plainDoor(t.b, t.frame, true) && controller.rearmRequiresPlayerClose(), "LATCH_CLEARED_BY_OPEN：玩家親手開門：latch 不清");
                            noStart.run();
                            c.assertTrue(useDoor(t.b, t.frame, player) && plainDoor(t.b, t.frame, false), "玩家親手關門");
                            var next = M7HomeCorridorGameTests.provisionalSid(t.chamber);
                            c.assertTrue(!controller.rearmRequiresPlayerClose() && next != null && !next.equals(sid) && comparator(t.b, t.frame) == 7,
                                    "RECLOSE_NOT_STARTED：玩家親手開關一次之後解鎖、新 SID 的 STAGING：provisional=" + next + " comparator=" + comparator(t.b, t.frame));
                            power(t.b, t.frame, false);
                            c.assertTrue(M7HomeCorridorGameTests.provisionalSid(t.chamber) == null, "收尾：B 斷電取消");
                            t.finish();
                        });
                    });
                }), t.step(() -> { throw new GameTestException("CLOSE_NOT_REMOVED：參與者關門之後沒有收尾移除：row=" + t.journal.allSessions().get(sid)); }));
            }));
        });
    }

    // ---------------------------------------------------------------- 重試記號

    /**
     * 使用者選「要玩家重新開關門才重試（建議）」、設計稿 3.4、採用決定 N-2、N-3，M13、M14、M19、M-6 ⑤：A 斷電時 START_CHECK 被拒。
     * <ol>
     * <li>N-3：START_CHECK 期間（擋票）玩家開關一次門（清記號）；放票之後被拒 → 結束時再設記號 → 之後三個刷新窗口不重試、B 3。</li>
     * <li>A 復電仍不重試。</li>
     * <li>M-6 ⑤：參與者移出、B 的 Controller chunk 卸載再載入、參與者移回艙內：新的 block entity 從 NBT 讀回記號，三個刷新窗口仍是 3。</li>
     * <li>玩家親手開關一次門 → 新的 START_CHECK → checked ARMING → 記號為假。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_start_check_rejection_waits_windows", tickLimit = 3000)
    public void entry_start_check_rejection_waits_for_reclose(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, false);
        e.guard(() -> {
            var label = "entry_start_check_rejection_waits_for_reclose";
            var player = e.player(0);
            var pos = e.frame.controllerPos();
            // T7-4 fix2c：START_CHECK 被拒之後沒有會期（沒有來源票），各窗口的 B ticking 由測試票保持；M-6 ⑤ 要 B 完全卸載，reloadB 先放掉、重新載入之後再取。
            var releaseBTicking = holdBTicking(e.b, e.frame, hooks);
            M7HomeClosureGameTests.until(c, label + "/b_ticking", 200, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
                M7HomePassageSupport.enableEntry(e.b, e.frame, hooks);
                ChamberControllerBlock.refreshState(e.b, pos);
                var first = M7HomeCorridorGameTests.provisionalSid(e.chamber);
                c.assertTrue(first != null && comparator(e.b, e.frame) == 7 && e.bController.candidateRetryRequiresLow(), "START_CHECK_NOT_ADMITTED：START_CHECK 受理、記號為真：provisional=" + first);
                var release = M7HomePassageSupport.holdStartCheck(e.server, first);
                c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "START_CHECK 期間玩家親手開門");
                c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "START_CHECK 期間玩家親手關門");
                c.assertTrue(!e.bController.candidateRetryRequiresLow() && first.equals(M7HomeCorridorGameTests.provisionalSid(e.chamber)) && comparator(e.b, e.frame) == 7,
                        "DOOR_KEPT_RETRY：玩家親手關門清記號、STAGING 照舊（7）");
                release.run();
                M7HomeClosureGameTests.until(c, label + "/rejected", 40, () -> M7HomeCorridorGameTests.provisionalSid(e.chamber) == null, e.step(() -> {
                    c.assertTrue(e.homeRow() == null && e.bController.candidateRetryRequiresLow(), "RETRY_NOT_RESET_AT_END：START_CHECK 被拒（A 斷電）結束時再設記號（N-3）");
                    Runnable noRetry = () -> {
                        if (M7HomeCorridorGameTests.provisionalSid(e.chamber) != null || e.homeRow() != null)
                            throw new GameTestException("RETRIED_WITHOUT_RECLOSE：被拒之後沒有玩家重新開關門就不得重試：provisional=" + M7HomeCorridorGameTests.provisionalSid(e.chamber)
                                    + " row=" + e.homeRow());
                    };
                    M7HomePassageSupport.entryWindow(c, e.b, e.frame, 61, 3, 200, "被拒之後的三個刷新窗口", e::nextTick, noRetry, () -> {
                        c.assertTrue(comparator(e.b, e.frame) == 3, "被拒之後 B 3：" + comparator(e.b, e.frame));
                        e.f.power();
                        c.assertTrue(e.a.isReceivingRedstonePower(pos), "A 復電（A 艙內沒有人）");
                        M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "A 復電之後", e::nextTick, noRetry, () -> {
                            c.assertTrue(comparator(e.b, e.frame) == 3, "A_POWER_RETRIED：A 復電之後仍 3");
                            reloadB(c, e, label, noRetry, releaseBTicking);
                        });
                    });
                }), e.step(() -> { throw new GameTestException("START_CHECK_NOT_REJECTED：放票之後 START_CHECK 沒有被拒（A 斷電）：provisional=" + M7HomeCorridorGameTests.provisionalSid(e.chamber)); }));
            }), e.timeout(label + "/b_ticking"));
        });
    }

    /**
     * M-6 ⑤：參與者移出、B 的 Controller chunk 卸載再載入、移回；三個刷新窗口仍是 3；之後玩家親手開關門 → 新檢查 → ARMING → 記號為假。
     * {@code releaseBTicking} 是本案開頭取得的測試票（T7-4 fix2c）：放掉 fixture 的票之前先放掉它，B 才會照原設計完全卸載。
     */
    private static void reloadB(TestContext c, M7HomeCorridorGameTests.HomeEntry e, String label, Runnable noRetry, Runnable releaseBTicking) {
        var player = e.player(0);
        var pos = e.frame.controllerPos();
        var oldController = e.bController;
        moveLive(e, 0, e.a, OUTSIDE_A, "參與者移出 B（到 A 艙外）");
        releaseBTicking.run();
        ((Runnable) M4CandidateTestAccess.get(e, "release")).run();
        M4CandidateTestAccess.set(e, "release", (Runnable) () -> { });
        var chunk = new ChunkPos(pos);
        // 真的卸載：WorldChunk 不在，而且 chunk holder 已移出現行與待卸載集合（存檔完成）；holder 還在時重新取票會沿用同一個 WorldChunk 與 block entity，不是從 NBT 讀回。
        var manager = (dev.quantumchamber.gametest.mixin.ServerChunkLoadingManagerTestAccessor) e.b.getChunkManager().chunkLoadingManager;
        M7HomeClosureGameTests.until(c, label + "/b_unloaded", 300, () -> e.b.getChunkManager().getWorldChunk(chunk.x, chunk.z) == null
                && !manager.quantumchamberTest$currentChunkHolders().containsKey(chunk.toLong()) && !manager.quantumchamberTest$chunksToUnload().containsKey(chunk.toLong()), e.step(() -> {
            M4CandidateTestAccess.set(e, "release", M7HomeClosureGameTests.holdChunks(e.b, e.frame));
            var reloaded = controller(e.b, e.frame);
            c.assertTrue(reloaded != null && reloaded != oldController && reloaded.candidateRetryRequiresLow(), "RETRY_NOT_PERSISTED：B 的 Controller 重新載入之後從 NBT 讀回記號：" + reloaded);
            moveLive(e, 0, e.b, INSIDE_B, "參與者移回 B 艙內");
            // T7-4 fix2c：重新載入（記號已從 NBT 讀回）之後再取測試票，本案收尾時 hooks 釋放。
            holdBTicking(e.b, e.frame, e.hooks);
            M7HomeClosureGameTests.until(c, label + "/b_ticking_again", 200, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() ->
                    M7HomePassageSupport.entryWindow(c, e.b, e.frame, 61, 3, 250, "重新載入之後的三個刷新窗口", e::nextTick, noRetry, () -> {
                        c.assertTrue(comparator(e.b, e.frame) == 3 && reloaded.candidateRetryRequiresLow(), "RETRIED_AFTER_RELOAD：重新載入之後仍 3、記號為真：" + comparator(e.b, e.frame));
                        c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "玩家親手開門");
                        c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "玩家親手關門");
                        var sid = M7HomeCorridorGameTests.provisionalSid(e.chamber);
                        c.assertTrue(sid != null && comparator(e.b, e.frame) == 7, "RECLOSE_NOT_RETRIED：玩家親手關門之後重新檢查：provisional=" + sid + " retry=" + reloaded.candidateRetryRequiresLow());
                        M7HomeClosureGameTests.until(c, label + "/armed", 60, () -> e.homeRow() != null, e.step(() -> {
                            c.assertTrue(e.homeRow().sessionUuid().equals(sid) && !reloaded.candidateRetryRequiresLow(), "RETRY_KEPT_AFTER_ARMING：checked ARMING 之後記號為假");
                            e.awaitSuperposition(label, row -> {
                                power(e.b, e.frame, false);
                                e.awaitReleased(sid, label + "/returned", null, e::finish);
                            });
                        }), e.timeout(label + "/armed"));
                    })), e.timeout(label + "/b_ticking_again"));
        }), e.step(() -> { throw new GameTestException("ENV_B_NOT_UNLOADED：放掉測試票、參與者移出之後 300 tick 內 B 的 Controller chunk 沒有完全卸載（holder 仍在）"); }));
    }

    /**
     * 設計稿 3.4、採用決定 N-3，M15、M20：(1) START_CHECK 200 tick 逾時（擋票）→ 結束時記號為真 → 3、不重試 → B 斷電再上電 → 重新檢查（斷電清記號）。
     * (2) 新的 START_CHECK 受理之後、結束之前記號已為真；STAGING 期間玩家親手開關門（清記號）之後 {@code /reload} → 結束時再設記號（N-3）→ 3、不重試 → 玩家親手開關門 →
     * 重新檢查。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_start_check_timeout_and_reload_windows", tickLimit = 3000)
    public void entry_start_check_timeout_and_reload_wait_for_retrigger(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var label = "entry_start_check_timeout_and_reload_wait_for_retrigger";
            var player = e.player(0);
            var pos = e.frame.controllerPos();
            Runnable noRetry = () -> {
                if (M7HomeCorridorGameTests.provisionalSid(e.chamber) != null || e.homeRow() != null)
                    throw new GameTestException("RETRIED_WITHOUT_RETRIGGER：START_CHECK 結束之後沒有重新觸發就不得重試：provisional=" + M7HomeCorridorGameTests.provisionalSid(e.chamber));
            };
            // T7-4 fix2c：START_CHECK 逾時、/reload 之後都沒有會期（沒有來源票），各窗口的 B ticking 由測試票保持到本案收尾。
            holdBTicking(e.b, e.frame, hooks);
            M7HomeClosureGameTests.until(c, label + "/b_ticking", 200, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
                M7HomePassageSupport.enableEntry(e.b, e.frame, hooks);
                ChamberControllerBlock.refreshState(e.b, pos);
                var first = M7HomeCorridorGameTests.provisionalSid(e.chamber);
                c.assertTrue(first != null && comparator(e.b, e.frame) == 7, "START_CHECK 受理：" + first);
                M7HomePassageSupport.holdStartCheck(e.server, first);
                M7HomeClosureGameTests.until(c, label + "/timed_out", 240, () -> M7HomeCorridorGameTests.provisionalSid(e.chamber) == null, e.step(() -> {
                    c.assertTrue(e.homeRow() == null && e.bController.candidateRetryRequiresLow(), "TIMEOUT_RETRY_NOT_SET：START_CHECK 逾時結束時記號為真");
                    M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "逾時之後", e::nextTick, noRetry, () -> {
                        c.assertTrue(comparator(e.b, e.frame) == 3, "逾時之後 B 3：" + comparator(e.b, e.frame));
                        power(e.b, e.frame, false);
                        c.assertTrue(comparator(e.b, e.frame) == 0 && !e.bController.candidateRetryRequiresLow(), "LOW_KEPT_RETRY：B 斷電清記號、0");
                        power(e.b, e.frame, true);
                        var second = M7HomeCorridorGameTests.provisionalSid(e.chamber);
                        c.assertTrue(second != null && !second.equals(first) && comparator(e.b, e.frame) == 7, "POWER_CYCLE_NOT_RETRIED：斷電再上電必須重新檢查：provisional=" + second);
                        M7HomePassageSupport.holdStartCheck(e.server, second);
                        c.assertTrue(e.bController.candidateRetryRequiresLow(), "RETRY_NOT_SET_AT_ADMISSION：START_CHECK 受理之後、結束之前記號已為真");
                        e.nextTick(() -> {
                            c.assertTrue(second.equals(M7HomeCorridorGameTests.provisionalSid(e.chamber)), "STAGING 仍在（擋票）");
                            // N-3：STAGING 期間玩家親手開關門清掉記號，之後的 /reload 結束仍要再設。
                            c.assertTrue(useDoor(e.b, e.frame, player) && useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false)
                                    && !e.bController.candidateRetryRequiresLow() && second.equals(M7HomeCorridorGameTests.provisionalSid(e.chamber)),
                                    "M7_T71_PRECONDITION：STAGING 期間玩家親手開關門清記號、STAGING 照舊");
                            M7HomePassageSupport.reload(e.server);
                            c.assertTrue(M7HomeCorridorGameTests.provisionalSid(e.chamber) == null && e.bController.candidateRetryRequiresLow(), "RELOAD_RETRY_NOT_SET：/reload 取消 STAGING、記號為真");
                            ChamberControllerBlock.refreshState(e.b, pos);
                            noRetry.run();
                            M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "/reload 之後", e::nextTick, noRetry, () -> {
                                c.assertTrue(comparator(e.b, e.frame) == 3, "/reload 之後 B 3：" + comparator(e.b, e.frame));
                                c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "玩家親手開門");
                                c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "玩家親手關門");
                                var third = M7HomeCorridorGameTests.provisionalSid(e.chamber);
                                c.assertTrue(third != null && comparator(e.b, e.frame) == 7, "RELOAD_RECLOSE_NOT_RETRIED：玩家親手開關門之後重新檢查：provisional=" + third);
                                power(e.b, e.frame, false);
                                c.assertTrue(M7HomeCorridorGameTests.provisionalSid(e.chamber) == null, "收尾：B 斷電取消");
                                e.finish();
                            });
                        });
                    });
                }), e.step(() -> { throw new GameTestException("START_CHECK_NOT_TIMED_OUT：擋票之後 240 tick 內沒有逾時結束：provisional=" + M7HomeCorridorGameTests.provisionalSid(e.chamber)); }));
            }), e.timeout(label + "/b_ticking"));
        });
    }

    // ---------------------------------------------------------------- 門的 callback

    /**
     * 設計稿 8.2 M-4、3.4，M21、M22：玩家親手關門之後的通知丟例外（testmod 一次性故障）時，門已切換、activationBlocked 為假、沒有 rollback ERROR（門 adapter 自己接住、記一則 WARN）。
     * B 門：PROJECTION 的重試記號由這條路徑清除。A 門：testmod 設的候選旗標（{@code requireCandidateRetryLow}）在玩家親手關門之後仍為真（只在實際 LOW 時清）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_door_close_paths_windows", tickLimit = 600)
    public void door_close_paths_keep_origin_flag_and_survive_callback_failure(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var player = e.player(0);
            var capture = new LogCapture("quantumchamber");
            hooks.add(capture::close);
            int mark = capture.entries().size();
            // B 門
            e.bController.requireCandidateRetryLow();
            c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "玩家親手開 B 門");
            M7HomeProbe.failNextDoorCallback(e.b.getRegistryKey(), e.frame.controllerPos());
            hooks.add(() -> M7HomeProbe.clearDoorCallbackFault(e.b.getRegistryKey(), e.frame.controllerPos()));
            boolean bAccepted = useDoor(e.b, e.frame, player);
            c.assertTrue(!M7HomeProbe.consumeDoorCallbackFault(e.b.getRegistryKey(), e.frame.controllerPos()), "M7_T71_PRECONDITION：B 門的一次性故障已用掉");
            c.assertTrue(bAccepted && plainDoor(e.b, e.frame, false) && !e.bController.activationBlocked(),
                    "CALLBACK_FAILURE_ROLLED_BACK：通知丟例外時 B 門仍切換成關、activationBlocked 為假：accepted=" + bAccepted + " door=" + M7HomePassageSupport.door(e.b, e.frame)
                            + " blocked=" + e.bController.activationBlocked());
            c.assertTrue(!e.bController.candidateRetryRequiresLow(), "DOOR_KEPT_RETRY：玩家親手關 B 門清 PROJECTION 的重試記號");
            // A 門
            var a = e.f.controller();
            a.requireCandidateRetryLow();
            c.assertTrue(useDoor(e.a, e.frame, player) && plainDoor(e.a, e.frame, true), "玩家親手開 A 門");
            M7HomeProbe.failNextDoorCallback(e.a.getRegistryKey(), e.frame.controllerPos());
            hooks.add(() -> M7HomeProbe.clearDoorCallbackFault(e.a.getRegistryKey(), e.frame.controllerPos()));
            boolean aAccepted = useDoor(e.a, e.frame, player);
            c.assertTrue(!M7HomeProbe.consumeDoorCallbackFault(e.a.getRegistryKey(), e.frame.controllerPos()), "M7_T71_PRECONDITION：A 門的一次性故障已用掉");
            c.assertTrue(aAccepted && plainDoor(e.a, e.frame, false) && !a.activationBlocked(), "CALLBACK_FAILURE_ROLLED_BACK：通知丟例外時 A 門仍切換成關、activationBlocked 為假");
            c.assertTrue(a.candidateRetryRequiresLow(), "ORIGIN_FLAG_CLEARED_BY_DOOR：玩家親手關 A 門不清 A 的候選旗標");
            var window = capture.entries().subList(mark, capture.entries().size());
            c.assertTrue(window.stream().noneMatch(entry -> entry.level() == Level.ERROR), "CALLBACK_FAILURE_ROLLED_BACK：不得有 rollback ERROR：" + window.stream()
                    .filter(entry -> entry.level() == Level.ERROR).map(LogCapture.Entry::message).toList());
            c.assertTrue(capture.matching(Level.WARN, "玩家關門之後的通知丟出例外").size() == 2, "通知例外各記一則 WARN：" + capture.matching(Level.WARN, "玩家關門之後的通知丟出例外").size());
            e.finish();
        });
    }

    // ---------------------------------------------------------------- T7-2：在地提示（設計稿 8.1、8.3）

    private static final String CHECKING_ROOT = M7HomeFeedback.key(M7HomeFeedback.Reason.CHECKING_ROOT);
    private static final String ROOT_UNPOWERED = M7HomeFeedback.key(M7HomeFeedback.Reason.ROOT_UNPOWERED);
    private static final String ROOT_DISABLED = M7HomeFeedback.key(M7HomeFeedback.Reason.ROOT_DISABLED);
    private static final String ROOT_DESTROYED = M7HomeFeedback.key(M7HomeFeedback.Reason.ROOT_DESTROYED);
    private static final String ROOT_INVALID = M7HomeFeedback.key(M7HomeFeedback.Reason.ROOT_INVALID);
    private static final String CHECK_TIMEOUT = M7HomeFeedback.key(M7HomeFeedback.Reason.CHECK_TIMEOUT);
    private static final String ENTRY_UNVERIFIED = M7HomeFeedback.key(M7HomeFeedback.Reason.ENTRY_UNVERIFIED);
    private static final String CORRIDOR_BUILDING = M7HomeFeedback.key(M7HomeFeedback.Reason.CORRIDOR_BUILDING);
    private static final String CHAMBER_BUSY = M7HomeFeedback.key(M7HomeFeedback.Reason.CHAMBER_BUSY);
    private static final String TRANSFER_FAILED = M7HomeFeedback.key(M7HomeFeedback.Reason.TRANSFER_FAILED);
    private static final String HOME_ARRIVED = M7HomeFeedback.key(M7HomeFeedback.Reason.HOME_ARRIVED);
    private static final String PASSAGE_CLOSED = M7HomeFeedback.key(M7HomeFeedback.Reason.PASSAGE_CLOSED);
    private static final String RETURN_STOPPED = M7HomeFeedback.key(M7HomeFeedback.Reason.RETURN_STOPPED);

    /**
     * T7-2（設計稿 8.1、8.3；spec §4.1 :83、§6 :190、§7 :198）：B 正式入口的 START 提示。一位有藥效的參與者在 B 艙內，A 起初沒有供電，協調器的 B 分支依 B 端點開放：
     * <ol>
     * <li>每次 START 嘗試都擋住 START_CHECK 票：未 FULL 時請求的 cohort 收到「正在檢查原艙…」恰一則（之後的 tick 不重送）；</li>
     * <li>放票之後 A 的檢查結果依序是 LOW、DISABLED、DESTROYED（A 的 registry 紀錄暫時移除）、INVALID_STRUCTURE（A 的側牆暫時拆一格），各送對應的原因恰一則、沒有 checked ARMING；</li>
     * <li>擋票到 200 tick 逾時、STAGING 中 {@code /reload}：各送 check_timeout 恰一則；</li>
     * <li>T7-2（T7-1 品質審查 Q-M6，SSM 的 START_CHECK 票讀取失敗分支）：STAGING 期間玩家親手開關門（清記號）之後 A 的票讀取丟出 → 拒絕、釋放暫占，結束時再設記號（B 3）；</li>
     * <li>未核實的 B（A 的紀錄暫時移除）：開門、艙內沒有人時關門都不提示；艙內有全員藥效的玩家時關門（構成啟動嘗試）才送 entry_unverified 恰一則，不啟動、比較器 0。</li>
     * </ol>
     * 每一則實際送出的 Text 都核：不帶參數、沒有附加文字的 translatable，解析字串不含 UUID 樣式（{@link #hud}）。被拒、逾時與 {@code /reload} 結束時會再設重試記號，所以第二次起
     * 由玩家親手開關門重新觸發。RED：{@code CHECKING_ROOT_MISSING}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_start_messages_windows", tickLimit = 4000)
    public void entry_start_messages_follow_root_status(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, false);
        e.guard(() -> {
            var label = "entry_start_messages_follow_root_status";
            var connection = e.f.players.getFirst();
            var root = new RootFaults(e);
            hooks.add(root::restoreAll);
            var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(e.server).registry());
            // T7-4 fix2c：各次 START 嘗試之間沒有會期（START_CHECK 都在 ARMING 之前結束，沒有來源票），B ticking 由測試票保持到本案收尾。
            holdBTicking(e.b, e.frame, hooks);
            M7HomeClosureGameTests.until(c, label + "/b_ticking", 200, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
                M7HomePassageSupport.enableEntry(e.b, e.frame, hooks);
                c.assertTrue(!e.a.isReceivingRedstonePower(e.frame.controllerPos()), "M7_T72_PRECONDITION：A 起初沒有供電");
                startAttempt(c, e, connection, label, "LOW", false, StartEnd.RELEASE, () -> { }, ROOT_UNPOWERED, () -> {
                    e.f.power();
                    c.assertTrue(e.a.isReceivingRedstonePower(e.frame.controllerPos()), "M7_T72_PRECONDITION：A 恢復供電");
                    c.assertTrue(lifecycle.setEnabled(e.chamber, false), "M7_T72_PRECONDITION：A 停用（registry）");
                }, () -> startAttempt(c, e, connection, label, "DISABLED", true, StartEnd.RELEASE, () -> { }, ROOT_DISABLED,
                        () -> c.assertTrue(lifecycle.setEnabled(e.chamber, true), "M7_T72_PRECONDITION：A 重新啟用"),
                        () -> startAttempt(c, e, connection, label, "DESTROYED", true, StartEnd.RELEASE, root::removeRecord, ROOT_DESTROYED, root::restoreRecord,
                                () -> startAttempt(c, e, connection, label, "INVALID_STRUCTURE", true, StartEnd.RELEASE, root::breakWall, ROOT_INVALID, root::restoreWall,
                                        () -> startAttempt(c, e, connection, label, "TIMEOUT", true, StartEnd.TIMEOUT, () -> { }, CHECK_TIMEOUT, () -> { },
                                                () -> startAttempt(c, e, connection, label, "RELOAD", true, StartEnd.RELOAD, () -> { }, CHECK_TIMEOUT, () -> { },
                                                        () -> leaseFaultAttempt(c, e, connection, () -> unverifiedAttempts(c, e, connection, root))))))));
            }), e.timeout(label + "/b_ticking"));
        });
    }

    /** START 嘗試的結束方式：放票（A 的檢查結果）、擋票到 200 tick 逾時、STAGING 中 {@code /reload}。 */
    private enum StartEnd { RELEASE, TIMEOUT, RELOAD }

    /**
     * 一次 START 嘗試：由協調器刷新（{@code viaDoor} 為假）或玩家親手開關 B 門受理 STAGING → 擋 START_CHECK 票 → 兩個 END tick 之後核「正在檢查原艙…」恰一則 →
     * {@code fault}（例如暫時拆掉 A 的一格）→ 依 {@code end} 結束 → 暫占結束時核 {@code expected} 恰一則、沒有 checked ARMING → {@code restore} → {@code then}。
     */
    private static void startAttempt(TestContext c, M7HomeCorridorGameTests.HomeEntry e, ConnectedGameTestPlayer connection, String label, String step, boolean viaDoor,
            StartEnd end, Runnable fault, String expected, Runnable restore, Runnable then) {
        var player = connection.player();
        hud(c, connection, step + "（之前）");
        if (viaDoor) {
            c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "玩家親手開 B 門（" + step + "）");
            c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "玩家親手關 B 門（" + step + "）");
        } else ChamberControllerBlock.refreshState(e.b, e.frame.controllerPos());
        var sid = M7HomeCorridorGameTests.provisionalSid(e.chamber);
        c.assertTrue(sid != null && comparator(e.b, e.frame) == 7, "START_CHECK_NOT_ADMITTED（" + step + "）：協調器必須受理 START_CHECK（STAGING、比較器 7）：provisional=" + sid
                + " comparator=" + comparator(e.b, e.frame));
        var release = M7HomePassageSupport.holdStartCheck(e.server, sid);
        e.nextTick(() -> e.nextTick(() -> {
            var staging = hud(c, connection, step + "（STAGING）");
            c.assertTrue(sid.equals(M7HomeCorridorGameTests.provisionalSid(e.chamber)) && staging.overlays().equals(List.of(CHECKING_ROOT)) && staging.titles().isEmpty(),
                    "CHECKING_ROOT_MISSING（" + step + "）：A 的 START_CHECK 票未 FULL 時，請求的 cohort 收到「正在檢查原艙…」恰一則：" + staging + " provisional="
                            + M7HomeCorridorGameTests.provisionalSid(e.chamber));
            fault.run();
            switch (end) {
                case RELEASE -> release.run();
                case RELOAD -> M7HomePassageSupport.reload(e.server);
                case TIMEOUT -> { }
            }
            M7HomeClosureGameTests.until(c, "entry_start_messages/" + step, end == StartEnd.TIMEOUT ? 240 : 40, () -> M7HomeCorridorGameTests.provisionalSid(e.chamber) == null,
                    e.step(() -> {
                        var result = hud(c, connection, step + "（結束）");
                        c.assertTrue(e.homeRow() == null && result.overlays().equals(List.of(expected)) && result.titles().isEmpty(),
                                (end == StartEnd.RELEASE ? "ROOT_MESSAGE_MISSING" : "CHECK_TIMEOUT_MISSING") + "（" + step + "）：START_CHECK 結束時請求的 cohort 收到 " + expected
                                        + " 恰一則、沒有 checked ARMING：" + result + " row=" + e.homeRow());
                        restore.run();
                        then.run();
                    }), e.step(() -> { throw new GameTestException("START_CHECK_NOT_ENDED（" + step + "）：START_CHECK 沒有結束：provisional=" + M7HomeCorridorGameTests.provisionalSid(e.chamber)); }));
        }));
    }

    /**
     * 未核實的 B（A 的 registry 紀錄暫時移除；投影本身仍是 COMPLETE）：開門、艙內沒有人時關門都不提示；艙內有全員藥效的玩家時關門才送 entry_unverified 恰一則，不啟動、比較器 0。
     * 最後還原 A 的紀錄、B 斷電（不留 STAGING）再收尾。
     */
    private static void unverifiedAttempts(TestContext c, M7HomeCorridorGameTests.HomeEntry e, ConnectedGameTestPlayer connection, RootFaults root) {
        var player = connection.player();
        root.removeRecord();
        c.assertTrue(!gate().entryVerified(e.b, e.bController), "M7_T72_PRECONDITION：A 的紀錄移除之後 B 是未核實的投影");
        hud(c, connection, "未核實（之前）");
        c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "未核實：玩家親手開 B 門");
        var opened = hud(c, connection, "未核實：開門");
        c.assertTrue(opened.overlays().isEmpty(), "ENTRY_UNVERIFIED_WITHOUT_ATTEMPT：開門不是啟動嘗試，不得提示：" + opened);
        moveLive(e, 0, e.b, OUTSIDE_A, "參與者走到 B 艙外");
        c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "未核實：艙內沒有人時玩家親手關 B 門");
        var empty = hud(c, connection, "未核實：艙內沒有人時關門");
        c.assertTrue(empty.overlays().isEmpty(), "ENTRY_UNVERIFIED_WITHOUT_ATTEMPT：艙內沒有人時關門不構成啟動嘗試，不得提示：" + empty);
        c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "未核實：再開門");
        moveLive(e, 0, e.b, INSIDE_B, "參與者走回 B 艙內");
        hud(c, connection, "未核實（走回之後）");
        c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "未核實：艙內有全員藥效的玩家時玩家親手關 B 門");
        var attempt = hud(c, connection, "未核實：構成啟動嘗試的關門");
        c.assertTrue(attempt.overlays().equals(List.of(ENTRY_UNVERIFIED)) && attempt.titles().isEmpty(),
                "ENTRY_UNVERIFIED_MISSING：未核實的 B 在構成啟動嘗試的關門時提示拒絕恰一則：" + attempt);
        c.assertTrue(M7HomeCorridorGameTests.provisionalSid(e.chamber) == null && comparator(e.b, e.frame) == 0, "UNVERIFIED_NOT_INERT：未核實的 B 不啟動、比較器 0："
                + comparator(e.b, e.frame));
        root.restoreRecord();
        M7HomePassageSupport.power(e.b, e.frame, false);
        c.assertTrue(M7HomeCorridorGameTests.provisionalSid(e.chamber) == null && e.homeRow() == null, "收尾：沒有 STAGING、沒有列");
        e.finish();
    }

    /**
     * T7-1 品質審查 Q-M6（SSM 的 START_CHECK 票讀取失敗分支，採用決定 N-3 的防禦點）：玩家親手開關門受理 STAGING、擋票；同一個 callback 內玩家再親手開關一次門（清記號、STAGING
     * 照舊），之後把票的 backend 換成讀取丟出的代理 → 下一個 END tick 拒絕、釋放暫占，結束時再設記號（{@code LEASE_FAILURE_RETRY_NOT_SET}），之後 B 3。
     */
    private static void leaseFaultAttempt(TestContext c, M7HomeCorridorGameTests.HomeEntry e, ConnectedGameTestPlayer connection, Runnable then) {
        var player = connection.player();
        c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "玩家親手開 B 門（票讀取失敗）");
        c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "玩家親手關 B 門（票讀取失敗）");
        var sid = M7HomeCorridorGameTests.provisionalSid(e.chamber);
        c.assertTrue(sid != null && comparator(e.b, e.frame) == 7 && e.bController.candidateRetryRequiresLow(), "START_CHECK_NOT_ADMITTED（票讀取失敗）：provisional=" + sid);
        M7HomePassageSupport.holdStartCheck(e.server, sid);
        c.assertTrue(useDoor(e.b, e.frame, player) && useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false) && !e.bController.candidateRetryRequiresLow()
                && sid.equals(M7HomeCorridorGameTests.provisionalSid(e.chamber)), "M7_T72_PRECONDITION：STAGING 期間玩家親手開關門清記號、STAGING 照舊");
        failStartCheckRead(e.server, sid);
        M7HomeClosureGameTests.until(c, "entry_start_messages/lease_fault", 40, () -> M7HomeCorridorGameTests.provisionalSid(e.chamber) == null, e.step(() -> {
            c.assertTrue(e.homeRow() == null && e.bController.candidateRetryRequiresLow(), "LEASE_FAILURE_RETRY_NOT_SET：START_CHECK 票讀取丟出而拒絕時，結束當下再設記號（N-3）");
            ChamberControllerBlock.refreshState(e.b, e.frame.controllerPos());
            c.assertTrue(comparator(e.b, e.frame) == 3 && M7HomeCorridorGameTests.provisionalSid(e.chamber) == null, "票讀取失敗之後 B 3、不自動重試：" + comparator(e.b, e.frame));
            hud(c, connection, "票讀取失敗之後");
            then.run();
        }), e.step(() -> { throw new GameTestException("START_CHECK_NOT_ENDED（票讀取失敗）：provisional=" + M7HomeCorridorGameTests.provisionalSid(e.chamber)); }));
    }

    /** 把這個 SID 的 START_CHECK 票的 backend 換成 {@code full} 一律丟出的代理（加票與移除照原生；比照 {@code HomeEntry.failFirstRootTicketRemoval} 的反射代理）。 */
    private static void failStartCheckRead(MinecraftServer server, UUID sid) {
        var owner = ((Map<?, ?>) M4CandidateTestAccess.get(HomeRootTickets.class, "servers")).get(server);
        var lease = owner == null ? null : ((Map<?, ?>) M4CandidateTestAccess.get(owner, "leases")).get(sid);
        if (lease == null) throw new GameTestException("M7_T72_FIXTURE_START_CHECK：這個 SID 沒有 START_CHECK 票：" + sid);
        var nativeBackend = M4CandidateTestAccess.get(HomeRootTickets.class, "NATIVE");
        Class<?> type;
        try { type = Class.forName("dev.quantumchamber.collapse.HomeRootTickets$Backend", false, HomeRootTickets.class.getClassLoader()); }
        catch (ClassNotFoundException failure) { throw new GameTestException("HomeRootTickets.Backend 找不到：" + failure); }
        var proxy = java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) -> {
            if (method.getName().equals("full")) throw new IllegalStateException("M7_T72_START_CHECK_READ_FAULT");
            method.setAccessible(true);
            try { return method.invoke(nativeBackend, args); }
            catch (java.lang.reflect.InvocationTargetException failure) { throw failure.getCause(); }
        });
        M4CandidateTestAccess.set(lease, "backend", proxy);
    }

    /**
     * T7-2（設計稿 8.1、8.3；切片方案交 T7 項 #8）：選門的提示。兩位參與者入場：
     * <ol>
     * <li>另一位走到下一頁觸發換頁，新實例還在建造（pending）時點 HOME 門：不受理（FAIL、不借票），點門者每次收到 corridor_building；</li>
     * <li>換頁完成之後的每次合法點門都擋住 SELECT_CHECK 票：未 FULL 時點門者收到「正在檢查原艙…」恰一則；開閘之後 A 的結果依序是 LOW、DISABLED、INVALID_STRUCTURE
     *     （點門之前就讓 A 處於該狀態），各送對應的原因恰一則、零 selection、只釋票；</li>
     * <li>擋票到 200 tick 逾時、SELECT_CHECK 中 {@code /reload}：各送 check_timeout 恰一則、只釋票。</li>
     * </ol>
     * 最後正式取消（未選定的整組返還 B）收尾。DESTROYED 只在 START 的案核：選門與 START 共用同一個 RootStatus → 原因的對應（{@code rootReason}），而 SELECT_CHECK 借票要求原艙
     * 已登記，拿掉紀錄要放在受理之後，本案不再多做這個子情境。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_select_messages_windows", tickLimit = 4000)
    public void select_check_messages_follow_root_status_and_building_hint(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 2, hooks, true);
        e.guard(() -> {
            e.requireStarted();
            var label = "select_check_messages_follow_root_status_and_building_hint";
            var connection = e.f.players.get(0);
            var selector = connection.player();
            var walker = e.player(1);
            var root = new RootFaults(e);
            hooks.add(root::restoreAll);
            var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(e.server).registry());
            hooks.add(() -> lifecycle.setEnabled(e.chamber, true));
            e.awaitSuperposition(label, row -> {
                var sid = row.sessionUuid();
                var oldView = e.pages.currentMappings(sid).instances().getFirst();
                var oldSlots = Set.of(oldView.ref().slotId());
                e.walkHome(sid, selector, 11.5);
                e.walkHome(sid, walker, 96.5);
                M7HomeClosureGameTests.until(c, label + "/union", 200, () -> e.newLeaseWritten(sid, oldSlots), e.step(() -> {
                    hud(c, connection, "建造中（之前）");
                    for (int i = 1; i <= 2; i++) {
                        var building = M7HomeSelectGameTests.click(e, selector, M7HomeSelectGameTests.doorCell(e, sid));
                        var hint = hud(c, connection, "建造中點門第 " + i + " 次");
                        c.assertTrue(building == ActionResult.FAIL && !M7HomeSelectGameTests.hasSelectLease(e, sid) && hint.overlays().equals(List.of(CORRIDOR_BUILDING)),
                                "CORRIDOR_BUILDING_MISSING：新走廊建造中點門不受理，點門者每次收到 corridor_building（第 " + i + " 次）：" + building + " " + hint + " " + e.spaceDiagnostics(sid));
                    }
                    e.pregenerateNewLeases(sid, oldSlots, label);
                    M7HomeClosureGameTests.until(c, label + "/remapped", 600, () -> e.remappedOnce(sid, oldView), e.step(() -> {
                        Runnable cancel = () -> {
                            c.assertTrue(!gate().returnToOrigin(e.b, e.bController), "正式取消（未選定的整組返還 B）開始");
                            e.awaitReleased(sid, label + "/cancel", null, e::finish);
                        };
                        selectAttempt(c, e, connection, sid, "LOW", () -> {
                            e.f.power();
                            c.assertTrue(!e.a.isReceivingRedstonePower(e.frame.controllerPos()), "M7_T72_PRECONDITION：A 斷電");
                        }, ROOT_UNPOWERED, () -> {
                            e.f.power();
                            c.assertTrue(e.a.isReceivingRedstonePower(e.frame.controllerPos()), "M7_T72_PRECONDITION：A 恢復供電");
                        }, () -> selectAttempt(c, e, connection, sid, "DISABLED", () -> c.assertTrue(lifecycle.setEnabled(e.chamber, false), "M7_T72_PRECONDITION：A 停用（registry）"),
                                ROOT_DISABLED, () -> c.assertTrue(lifecycle.setEnabled(e.chamber, true), "M7_T72_PRECONDITION：A 重新啟用"),
                                () -> selectAttempt(c, e, connection, sid, "INVALID_STRUCTURE", root::breakWall, ROOT_INVALID, root::restoreWall,
                                        () -> selectTimeout(c, e, connection, sid, false, () -> selectTimeout(c, e, connection, sid, true, cancel)))));
                    }), e.step(() -> { throw new GameTestException("HOME_REMAP_NOT_COMPLETED：" + e.spaceDiagnostics(sid) + " row=" + e.homeRow()); }));
                }), e.timeout(label + "/union"));
            });
        });
    }

    /**
     * 一次選門：{@code before}（讓 A 處於失效狀態）→ 合法點門受理、擋 SELECT_CHECK 票 → 兩個 END tick 之後核「正在檢查原艙…」恰一則 → 等票的 A chunk 就緒、開閘 → 票釋放時核
     * {@code expected} 恰一則、零 selection → {@code restore} → {@code then}。
     */
    private static void selectAttempt(TestContext c, M7HomeCorridorGameTests.HomeEntry e, ConnectedGameTestPlayer connection, UUID sid, String step, Runnable before,
            String expected, Runnable restore, Runnable then) {
        before.run();
        hud(c, connection, "選門 " + step + "（之前）");
        M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, connection.player(), M7HomeSelectGameTests.doorCell(e, sid)));
        var gate = M7HomeSelectGameTests.gateSelectTicket(e, sid);
        e.nextTick(() -> e.nextTick(() -> {
            var waiting = hud(c, connection, "選門 " + step + "（SELECT_CHECK）");
            c.assertTrue(waiting.overlays().equals(List.of(CHECKING_ROOT)) && M7HomeSelectGameTests.hasSelectLease(e, sid),
                    "SELECT_CHECKING_ROOT_MISSING（" + step + "）：A 的 SELECT_CHECK 票未 FULL 時點門者收到「正在檢查原艙…」恰一則：" + waiting);
            M7HomeSelectGameTests.awaitGateReady(e, gate, "select_messages/" + step, () -> {
                gate.open();
                M7HomeClosureGameTests.until(c, "select_messages/" + step + "/released", 40,
                        () -> !M7HomeSelectGameTests.hasSelectLease(e, sid) && M7HomeSelectGameTests.selectRequestPlayer(e) == null, e.step(() -> {
                    var result = hud(c, connection, "選門 " + step + "（FULL 之後）");
                    c.assertTrue(!M7HomeSelectGameTests.selected(e, sid) && result.overlays().equals(List.of(expected)),
                            "SELECT_ROOT_MESSAGE_MISSING（" + step + "）：FULL 之後 A 不是 READY，零 selection、點門者收到 " + expected + " 恰一則：" + result + " row=" + e.homeRow());
                    restore.run();
                    then.run();
                }), e.step(() -> { throw new GameTestException("SELECT_CHECK_NOT_RELEASED（" + step + "）：開閘之後 SELECT_CHECK 票沒有釋放：row=" + e.homeRow()); }));
            });
        }));
    }

    /** 選門請求逾時（擋票到 200 tick）或 SELECT_CHECK 中 {@code /reload}：點門者先收到「正在檢查原艙…」，結束時收到 check_timeout 恰一則、只釋票、零 selection。 */
    private static void selectTimeout(TestContext c, M7HomeCorridorGameTests.HomeEntry e, ConnectedGameTestPlayer connection, UUID sid, boolean reload, Runnable then) {
        var step = reload ? "RELOAD" : "TIMEOUT";
        hud(c, connection, "選門 " + step + "（之前）");
        M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, connection.player(), M7HomeSelectGameTests.doorCell(e, sid)));
        M7HomeSelectGameTests.gateSelectTicket(e, sid);
        e.nextTick(() -> e.nextTick(() -> {
            var waiting = hud(c, connection, "選門 " + step + "（SELECT_CHECK）");
            c.assertTrue(waiting.overlays().equals(List.of(CHECKING_ROOT)), "SELECT_CHECKING_ROOT_MISSING（" + step + "）：" + waiting);
            if (reload) M7HomePassageSupport.reload(e.server);
            // 原艙票 owner 在 START_SERVER_TICK 就關掉到期的票；session manager 的逾時在同一個 tick 的 END_SERVER_TICK，所以也等 runtime 的請求作廢。
            M7HomeClosureGameTests.until(c, "select_messages/" + step, reload ? 40 : 240,
                    () -> !M7HomeSelectGameTests.hasSelectLease(e, sid) && M7HomeSelectGameTests.selectRequestPlayer(e) == null, e.step(() -> {
                var result = hud(c, connection, "選門 " + step + "（結束）");
                c.assertTrue(!M7HomeSelectGameTests.selected(e, sid) && result.overlays().equals(List.of(CHECK_TIMEOUT)),
                        "SELECT_CHECK_TIMEOUT_MISSING（" + step + "）：選門的檢查" + (reload ? "被 /reload 取消" : "逾時") + "時點門者收到 check_timeout 恰一則：" + result);
                then.run();
            }), e.step(() -> { throw new GameTestException("SELECT_CHECK_NOT_RELEASED（" + step + "）：row=" + e.homeRow()); }));
        }));
    }

    /**
     * T7-2（設計稿 8.1、8.2、8.3；spec v1.6 B :465）：chamber_busy 只在關門那一端的 local presence 是 BUSY 時送（不是依 {@code globalChamberBusy}）：
     * <ol>
     * <li>同艙另一端暫占：B 門、A 門的玩家親手關門各送恰一則；開門不送；</li>
     * <li>B 自己的 STAGING（擋票）：B 門關門不送（這一端是 ARMING），A 門照樣送；</li>
     * <li>B 自己的列（SUPERPOSITION）：B 門關門不送，A 門照樣送。之後 B 斷電由協調器返還收尾。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_door_close_busy_windows", tickLimit = 1600)
    public void door_close_tells_chamber_busy_only_when_other_end_busy(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var label = "door_close_tells_chamber_busy_only_when_other_end_busy";
            var connection = e.f.players.getFirst();
            var pos = e.frame.controllerPos();
            // T7-4 fix2c：開頭沒有會期（沒有來源票），等 B ticking 只能靠原版 PLAYER ticket；改由測試票保持到本案收尾。
            holdBTicking(e.b, e.frame, hooks);
            M7HomeClosureGameTests.until(c, label + "/b_ticking", 200, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
                var other = UUID.randomUUID();
                c.assertTrue(gate().claimProvisional(e.server, e.chamber, other), "同艙另一端暫占");
                hooks.add(() -> gate().cancelProvisional(e.server, e.chamber, other));
                c.assertTrue(gate().localPresence(e.b, pos) == ChamberSessionGateway.Presence.BUSY && gate().localPresence(e.a, pos) == ChamberSessionGateway.Presence.BUSY,
                        "M7_T72_PRECONDITION：另一端暫占時兩端的 local presence 都是 BUSY");
                requireBusyOnClose(c, e.b, e.frame, connection, true, "B 門（另一端暫占）");
                requireBusyOnClose(c, e.a, e.frame, connection, true, "A 門（另一端暫占）");
                gate().cancelProvisional(e.server, e.chamber, other);
                M7HomePassageSupport.enableEntry(e.b, e.frame, hooks);
                ChamberControllerBlock.refreshState(e.b, pos);
                var sid = M7HomeCorridorGameTests.provisionalSid(e.chamber);
                c.assertTrue(sid != null && comparator(e.b, e.frame) == 7, "START_CHECK_NOT_ADMITTED：B 自己的 STAGING：provisional=" + sid);
                var release = M7HomePassageSupport.holdStartCheck(e.server, sid);
                requireBusyOnClose(c, e.b, e.frame, connection, false, "B 門（自己的 STAGING）");
                c.assertTrue(sid.equals(M7HomeCorridorGameTests.provisionalSid(e.chamber)) && gate().globalChamberBusy(e.server, e.chamber), "M7_T72_PRECONDITION：STAGING 照舊、艙 busy");
                requireBusyOnClose(c, e.a, e.frame, connection, true, "A 門（B 的 STAGING）");
                release.run();
                e.awaitSuperposition(label, row -> {
                    c.assertTrue(row.sessionUuid().equals(sid), "入場的是這次 STAGING 的 SID：" + row.sessionUuid());
                    requireBusyOnClose(c, e.b, e.frame, connection, false, "B 門（自己的列 SUPERPOSITION）");
                    requireBusyOnClose(c, e.a, e.frame, connection, true, "A 門（HOME 列進行中）");
                    power(e.b, e.frame, false);
                    e.awaitReleased(sid, label + "/returned", null, e::finish);
                });
            }), e.timeout(label + "/b_ticking"));
        });
    }

    /** 玩家親手開、關一次門：開門不得有 chamber_busy；關門時 {@code busy} 要恰一則，否則不得有。 */
    private static void requireBusyOnClose(TestContext c, ServerWorld world, ChamberFrame frame, ConnectedGameTestPlayer connection, boolean busy, String where) {
        var player = connection.player();
        hud(c, connection, where + "（之前）");
        c.assertTrue(useDoor(world, frame, player) && plainDoor(world, frame, true), "玩家親手開門（" + where + "）");
        var opened = hud(c, connection, where + "（開門）");
        c.assertTrue(!opened.overlays().contains(CHAMBER_BUSY), "CHAMBER_BUSY_ON_OPEN（" + where + "）：開門不提示：" + opened);
        c.assertTrue(useDoor(world, frame, player) && plainDoor(world, frame, false), "玩家親手關門（" + where + "）");
        var closed = hud(c, connection, where + "（關門）");
        c.assertTrue(busy ? closed.overlays().equals(List.of(CHAMBER_BUSY)) : !closed.overlays().contains(CHAMBER_BUSY),
                (busy ? "CHAMBER_BUSY_NOT_SENT" : "CHAMBER_BUSY_SENT") + "（" + where + "）：關門" + (busy ? "要" : "不得") + "提示 chamber_busy：" + closed);
    }

    /**
     * T7-2（設計稿 8.1、8.3；spec §8 :220–:221、plan :383、:395）：兩人一跨一留（T6 Trip fixture，READY、passable 量子膜）：
     * <ol>
     * <li>第一位第一次往 A 的原生移動被拒（FAILED_ROLLED_BACK）：留在 B，收到 transfer_failed 恰一則、沒有到達 title；</li>
     * <li>再越過中線（MOVED）：到 A，收到到達 title（淡入 10、停留 70、淡出 20，再 title），沒有 actionbar；未跨者沒有任何提示；</li>
     * <li>未跨者親手關 B 門（PARTICIPANT_CLOSED）→ 結案：未跨者收到通道關閉（沿用 M5 的 key）恰一則；已到 A 的人不收到關膜通知。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_arrival_title_windows", tickLimit = 3000)
    public void home_arrival_title_and_closed_notice_skip_arrived(TestContext c) {
        var t = new M7HomePassageSupport.Trip(c, 2, Direction.NORTH, BlockPos.ORIGIN, 133, false);
        t.guard(() -> {
            var label = "home_arrival_title_and_closed_notice_skip_arrived";
            var crosser = t.connection(0);
            var stayer = t.connection(1);
            t.enterFromOutside(List.of(0, 1), () -> t.awaitPassage(label, () -> {
                hud(c, crosser, "READY（跨越者）");
                hud(c, stayer, "READY（未跨者）");
                var rollback = M5GameTestSupport.installNativeMoveFault(c, t.player(0).getUuid(), net.minecraft.world.World.OVERWORLD, 1, 0, t.hooks);
                t.stepAcross(0, () -> {
                    c.assertTrue(rollback.destinationHits() == 1 && M7HomePassageSupport.inWorld(t.player(0), t.b) && t.row().home().crossed().isEmpty(),
                            "M7_T72_PRECONDITION：第一次往 A 的原生移動被拒一次（FAILED_ROLLED_BACK），他留在 B：hits=" + rollback.hits());
                    var failed = hud(c, crosser, "回滾");
                    c.assertTrue(failed.titles().isEmpty() && failed.overlays().equals(List.of(TRANSFER_FAILED)),
                            "ROLLED_BACK_ARRIVAL_TITLE：回滾送 transfer_failed 恰一則、不送到達 title：" + failed);
                    M5TestHooks.NATIVE_MOVE_FAULT.remove(rollback);
                    t.stepAcross(0, () -> {
                        c.assertTrue(t.player(0).getServerWorld() == t.server.getOverworld() && t.row().home().crossed().equals(List.of(t.player(0).getUuid())),
                                "M7_T72_PRECONDITION：再越過中線就到 A、Crossed 記下他：row=" + t.row());
                        var arrived = hud(c, crosser, "到達");
                        c.assertTrue(arrived.titles().equals(List.of("fade 10/70/20", "title " + HOME_ARRIVED)) && arrived.overlays().isEmpty(),
                                "ARRIVAL_TITLE_MISSING：到達 A 的人收到 title（淡入 10、停留 70、淡出 20，再 title）、沒有 actionbar：" + arrived);
                        var waiting = hud(c, stayer, "到達時（未跨者）");
                        c.assertTrue(waiting.titles().isEmpty() && waiting.overlays().isEmpty(), "ARRIVAL_NOTICE_TO_STAYER：未跨者不收到到達提示：" + waiting);
                        c.assertTrue(useDoor(t.b, t.frame, t.player(1)), "未跨者親手關 B 門");
                        t.awaitRemoved(label, () -> {
                            var stayed = hud(c, stayer, "結案（未跨者）");
                            var crossed = hud(c, crosser, "結案（已到 A）");
                            c.assertTrue(stayed.overlays().equals(List.of(PASSAGE_CLOSED)) && stayed.titles().isEmpty(),
                                    "CLOSED_NOTICE_MISSING：結案時未跨者收到通道關閉恰一則：" + stayed);
                            c.assertTrue(crossed.overlays().isEmpty() && crossed.titles().isEmpty(), "CLOSED_NOTICE_TO_ARRIVED：已到 A 的人不收到關膜通知：" + crossed);
                            t.finish();
                        });
                    });
                });
            }));
        });
    }

    /**
     * T7-2（設計稿 8.1、8.3 M-6 ④）：一跨一留的 READY 遇到原艙停止（ROOT_DISABLED，fixture 以 checked roll-forward 記下 stop）。回程終局 owner 凍結 CLOSE 的寫出先受控失敗
     * （roll-forward 待確認；比照 {@code home_roll_forward_retry_follows_journal_backoff} 的 FlushFault）：待確認期間兩人都沒有 return_stopped；解除故障、寫出確認之後，未跨者收到
     * return_stopped 恰一則，已到 A 的人沒有任何提示（也沒有通道關閉）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_root_stop_notice_windows", tickLimit = 3000)
    public void root_stop_sends_return_stopped_to_not_crossed(TestContext c) {
        var t = new M7HomePassageSupport.Trip(c, 2, Direction.NORTH, BlockPos.ORIGIN, 134, false);
        t.guard(() -> {
            var label = "root_stop_sends_return_stopped_to_not_crossed";
            var crosser = t.connection(0);
            var stayer = t.connection(1);
            t.enterFromOutside(List.of(0, 1), () -> t.awaitPassage(label, () -> t.stepAcross(0, () -> {
                var sid = t.sid;
                c.assertTrue(t.row().home().crossed().equals(List.of(t.player(0).getUuid())) && t.player(0).getServerWorld() == t.server.getOverworld(),
                        "M7_T72_PRECONDITION：第一位已跨越到 A：row=" + t.row());
                hud(c, crosser, "停止前（已到 A）");
                hud(c, stayer, "停止前（未跨者）");
                var fault = new M5GameTestSupport.FlushFault(t.server, "T7-2 GameTest 受控：回程結案凍結的 journal 寫出失敗", Integer.MAX_VALUE,
                        state -> state.allSessions().get(sid) instanceof HomeSessionRecord h && h.home().closeIntent() instanceof HomeSessionRecord.Close
                                && !java.util.Objects.equals(state.allSessions().get(sid), state.allFlushedSessions().get(sid)));
                M5GameTestSupport.installFlushProbe(c, fault, t.hooks);
                t.hooks.add(() -> { fault.disarm(); if (t.journal.rollForwardPending(sid)) t.journal.flush(t.server); });
                var row = t.row();
                var stopped = M7HomeClosureGameTests.withStop(row, HomeSessionRecord.RootReason.ROOT_DISABLED, t.server.getOverworld().getTime());
                c.assertTrue(t.pages.exclusiveOperation(sid, () -> t.journal.commitHomeRollForward(t.server, row, stopped)).committed(), "M7_T72_FIXTURE：原艙停止 checked roll-forward");
                M7HomeClosureGameTests.until(c, label + "/refused", 40, () -> fault.failures() >= 1, t.step(() -> t.hold(5, () -> {
                    var current = t.journal.allSessions().get(sid);
                    if (!(current instanceof HomeSessionRecord h && h.home().closeIntent() instanceof HomeSessionRecord.Close) || !t.journal.rollForwardPending(sid))
                        throw new GameTestException("M7_T72_PRECONDITION：CLOSE 的凍結寫出待確認：current=" + current + " pending=" + t.journal.rollForwardPending(sid));
                    var s = hud(c, stayer, "凍結被拒期間（未跨者）");
                    var x = hud(c, crosser, "凍結被拒期間（已到 A）");
                    if (s.overlays().contains(RETURN_STOPPED) || x.overlays().contains(RETURN_STOPPED))
                        throw new GameTestException("RETURN_STOPPED_BEFORE_CHECKED：CLOSE 的凍結 checked 之前不得提示：" + s + " / " + x);
                }, () -> {
                    fault.disarm();
                    t.journal.flush(t.server);
                    c.assertTrue(!t.journal.rollForwardPending(sid), "M7_T72_PRECONDITION：解除故障之後 CLOSE 的凍結已 checked");
                    t.awaitRemoved(label, () -> {
                        var s = hud(c, stayer, "結案（未跨者）");
                        var x = hud(c, crosser, "結案（已到 A）");
                        c.assertTrue(s.overlays().equals(List.of(RETURN_STOPPED)) && s.titles().isEmpty(), "RETURN_STOPPED_MISSING：CLOSE checked 之後未跨者收到 return_stopped 恰一則：" + s);
                        c.assertTrue(x.overlays().isEmpty() && x.titles().isEmpty(), "RETURN_STOPPED_TO_ARRIVED：已到 A 的人不收到：" + x);
                        t.finish();
                    });
                })), t.step(() -> { throw new GameTestException("M7_T72_PRECONDITION：凍結 CLOSE 的寫出沒有受控失敗：failures=" + fault.failures() + " row=" + t.journal.allSessions().get(sid)); }));
            })));
        });
    }

    // ---------------------------------------------------------------- T7-3：平台不支援原生玩家 checkpoint（設計稿第 12 節）

    /**
     * T7-3（設計稿第 12 節；plan :395 的 Ubuntu 案依使用者 11-24 裁示在 Windows 以 {@link CheckpointPlatformFault} 模擬，收斂裁示第 2 條一案即可）：平台不支援原生玩家
     * checkpoint 時走同一個普通入口——玩家親手開、關 B 門，真實協調器 → startHome 在暫占之前 REJECTED（前例 {@code M7HomeCorridorGameTests} 的
     * {@code start_home_checkpoint_unavailable_has_no_side_effects}）：零暫占、零票、零 reservation（走廊幾何）、零 journal、零移動、不設重試記號；B 7，之後每次刷新都重試
     * （預檢次數增加）；WARN 恰一則（{@code checkpointCapable} 去重）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_checkpoint_unavailable_windows", tickLimit = 900)
    public void formal_projection_checkpoint_unavailable_has_no_side_effects(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var label = "formal_projection_checkpoint_unavailable_has_no_side_effects";
            var player = e.player(0);
            // T7-4 fix2c：平台拒絕發生在暫占之前，整案沒有會期（沒有來源票），窗口的 B ticking 由測試票保持到本案收尾。
            holdBTicking(e.b, e.frame, hooks);
            M7HomeClosureGameTests.until(c, label + "/b_ticking", 400, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
                // checkpoint 能力 WARN 的去重是 gateway 的全域狀態：先清成沒有上一則（WARN 一定記），收尾時還原原值（比照前例）。
                var previousWarning = M4CandidateTestAccess.get(gate(), "checkpointWarning");
                hooks.add(() -> M4CandidateTestAccess.set(gate(), "checkpointWarning", previousWarning));
                M4CandidateTestAccess.set(gate(), "checkpointWarning", null);
                var capture = new LogCapture("quantumchamber");
                hooks.add(capture::close);
                var fault = CheckpointPlatformFault.simulateUnsupported(e.server);
                hooks.add(fault::close);
                var before = e.ownership();
                var journalBefore = List.of(e.journal.allSessions(), e.journal.allFlushedSessions(), e.journal.pendingSessions());
                M7HomePassageSupport.enableEntry(e.b, e.frame, hooks);
                c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "玩家親手開 B 門");
                c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "玩家親手關 B 門");
                var pose = player.getPos();
                int consulted = fault.consulted();
                Runnable none = () -> {
                    if (!before.equals(e.ownership()) || !journalBefore.equals(List.of(e.journal.allSessions(), e.journal.allFlushedSessions(), e.journal.pendingSessions()))
                            || !e.inB(player) || !pose.equals(player.getPos()) || e.bController.candidateRetryRequiresLow())
                        throw new GameTestException("CHECKPOINT_UNAVAILABLE_SIDE_EFFECT：平台拒絕必須零副作用（暫占、票、reservation、journal、移動、重試記號）：ownership=" + e.ownership()
                                + " retry=" + e.bController.candidateRetryRequiresLow() + " pose=" + player.getPos());
                };
                c.assertTrue(consulted > 0 && comparator(e.b, e.frame) == 7, "CHECKPOINT_NOT_CONSULTED：玩家親手關門之後真實協調器經 startHome 預檢並在暫占之前拒絕（B 7）：consulted="
                        + consulted + " comparator=" + comparator(e.b, e.frame));
                none.run();
                M7HomePassageSupport.entryWindow(c, e.b, e.frame, 41, 2, 150, "平台拒絕之後的兩個刷新窗口", e::nextTick, none, () -> {
                    c.assertTrue(fault.consulted() > consulted && comparator(e.b, e.frame) == 7, "PLATFORM_NOT_RETRIED：每次刷新都重新預檢、B 仍 7：consulted=" + fault.consulted()
                            + " comparator=" + comparator(e.b, e.frame));
                    c.assertTrue(capture.matching(Level.WARN, "玩家原生 checkpoint 能力預檢未通過").size() == 1, "CHECKPOINT_WARN_NOT_ONCE：平台拒絕的 WARN 恰一則（去重）："
                            + capture.matching(Level.WARN, "玩家原生 checkpoint 能力預檢未通過").size());
                    fault.close();
                    e.finish();
                });
            }), e.timeout(label + "/b_ticking"));
        });
    }

    // ---------------------------------------------------------------- T7-4 Step 0：選門提交失敗不再靜默（formal-select-diag-report 建議 1）

    private static final String SELECT_FAILED = M7HomeFeedback.key(M7HomeFeedback.Reason.SELECT_FAILED);

    /**
     * T7-4 Step 0（{@code formal-select-diag-report.md} 建議 1；controller 決定）：選門的 checked journal 寫出以 {@link M7NativeSaveFault} 受控失敗（正式 journal 檔的 atomic move
     * 失敗，Windows 是 AccessDenied，與外部程序鎖檔同簽章）。選門提交不成立（RESTORED、未確認的寫出 pending 保留）時：列保持 checked 未選定 SUPERPOSITION、恰一則帶原始 cause 的
     * WARN（cause 鏈含檔案系統例外）、點門者收到 select_failed 恰一則（spec §4.2「保持未選定、提示原因」）。不重試、不主動 flush：之後由本案解除故障、自己寫出收斂 pending，
     * 再以正式取消（未選定的整組返還 B）收尾。現況（非 committed 的結果被靜默丟棄）以 {@code SELECT_FAILURE_SILENT} 失敗。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entry_select_write_failure_windows", tickLimit = 1600)
    public void select_write_failure_warns_and_keeps_unselected(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            e.requireStarted();
            var label = "select_write_failure_warns_and_keeps_unselected";
            var connection = e.f.players.get(0);
            var selector = connection.player();
            var capture = new LogCapture("quantumchamber");
            hooks.add(capture::close);
            e.awaitSuperposition(label, row -> {
                var sid = row.sessionUuid();
                e.walkHome(sid, selector, 11.5);
                var cell = M7HomeSelectGameTests.doorCell(e, sid);
                hud(c, connection, "選門寫出失敗（之前）");
                var fault = e.armJournalFault(sid);
                M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, selector, cell));
                M7HomeClosureGameTests.until(c, label + "/released", 40,
                        () -> !M7HomeSelectGameTests.hasSelectLease(e, sid) && M7HomeSelectGameTests.selectRequestPlayer(e) == null, e.step(() -> {
                    var flushed = e.homeRow();
                    c.assertTrue(fault.hits() >= 1 && flushed != null && flushed.sessionUuid().equals(sid) && flushed.state() == SessionState.SUPERPOSITION
                                    && flushed.home().selection() instanceof HomeSessionRecord.Unselected && flushed.equals(e.journal.allSessions().get(sid))
                                    && e.journal.pendingSessions().containsKey(sid) && !M7HomeSelectGameTests.selected(e, sid),
                            "M7_T74_PRECONDITION：選門的 checked 寫出被導向而失敗（atomic move）、列仍是 checked 未選定 SUPERPOSITION、未確認的寫出保留：hits=" + fault.hits()
                                    + " row=" + flushed + " pending=" + e.journal.pendingSessions().keySet());
                    var result = hud(c, connection, "選門寫出失敗（提交之後）");
                    var warns = capture.matching(Level.WARN, "HOME 選門的寫出未確認", sid.toString());
                    var shown = result.overlays().stream().filter(key -> !key.equals(CHECKING_ROOT)).toList();
                    c.assertTrue(warns.size() == 1 && fileSystemCause(warns.getFirst().thrown()) && shown.equals(List.of(SELECT_FAILED)),
                            "SELECT_FAILURE_SILENT：選門提交沒有成立時要記一則帶原始 cause 的 WARN、提示點門者 select_failed 恰一則：warns=" + warns.size()
                                    + " cause=" + (warns.isEmpty() ? "NONE" : String.valueOf(warns.getFirst().thrown())) + " hud=" + result);
                    // 不重試、不主動 flush（production）：解除故障之後由本案寫出，收斂 pending，再正式取消。
                    fault.disarm();
                    e.journal.flush(e.server);
                    c.assertTrue(e.journal.pendingSessions().isEmpty() && !M7HomeSelectGameTests.selected(e, sid), "M7_T74_PRECONDITION：解除故障之後寫出收斂、仍未選定");
                    c.assertTrue(!gate().returnToOrigin(e.b, e.bController), "正式取消（未選定的整組返還 B）開始");
                    e.awaitReleased(sid, label + "/cancel", null, e::finish);
                }), e.timeout(label + "/released"));
            });
        });
    }

    /** {@code thrown} 的 cause 鏈含檔案系統例外（Windows 的 AccessDenied 是它的子類）。 */
    private static boolean fileSystemCause(Throwable thrown) {
        for (var cause = thrown; cause != null; cause = cause.getCause()) if (cause instanceof java.nio.file.FileSystemException) return true;
        return false;
    }

    /** 原艙已拆除（Dead Chamber）的提示。寫成字面，RED 階段 production 還沒有這個原因也能編譯。 */
    static final String DEAD_CHAMBER = "message.quantumchamber.m8.dead_chamber";

    /** 玩家親手開、關一次 {@code world} 的門：開門不提示；關門時收到的 actionbar 恰為 {@code expected} 一則、沒有 title。 */
    static void requireCloseHint(TestContext c, ServerWorld world, ChamberFrame frame, ConnectedGameTestPlayer connection, String expected, String where) {
        var player = connection.player();
        hud(c, connection, where + "（之前）");
        c.assertTrue(useDoor(world, frame, player) && plainDoor(world, frame, true), "玩家親手開門（" + where + "）");
        var opened = hud(c, connection, where + "（開門）");
        c.assertTrue(opened.overlays().isEmpty(), "ENTRY_HINT_ON_OPEN（" + where + "）：開門不是出發嘗試，不得提示：" + opened);
        c.assertTrue(useDoor(world, frame, player) && plainDoor(world, frame, false), "玩家親手關門（" + where + "）");
        var closed = hud(c, connection, where + "（關門）");
        c.assertTrue(closed.overlays().equals(List.of(expected)) && closed.titles().isEmpty(), "ENTRY_HINT_WRONG（" + where + "）：構成出發嘗試的關門要恰好提示 " + expected + " 一則：" + closed);
    }

    /** A 的暫時失效（測試內反射改 registry 紀錄，比照 {@link Unverified#removeRoot}；以授權寫入拆掉側牆一格），hooks 釋放時一律還原。 */
    static final class RootFaults {
        private final M7HomeCorridorGameTests.HomeEntry e;
        private final BlockPos wall;
        private ChamberRecord removed;
        private net.minecraft.block.BlockState wallState;

        RootFaults(M7HomeCorridorGameTests.HomeEntry e) {
            this.e = e;
            this.wall = ChamberGeometry.localToWorld(e.frame, 0, 3, 3);
        }

        @SuppressWarnings("unchecked")
        void removeRecord() {
            var rows = (Map<UUID, ChamberRecord>) M4CandidateTestAccess.get(ChamberRegistryState.get(e.server).registry(), "records");
            removed = rows.remove(e.chamber);
            e.c.assertTrue(removed != null && HomeEndpointAuthority.checkRoot(e.server, e.root, true) == HomeEndpointAuthority.RootStatus.DESTROYED,
                    "M7_T72_PRECONDITION：A 的 registry 紀錄移除之後 A 的檢查是 DESTROYED");
        }

        /** 紀錄還在，但身分不符（朝向轉 90 度）：registry 是健康的，原艙沒有拆除，是無法確認（M8 spec D-26）。 */
        void mismatchRecord() {
            replaceRecord(r -> new ChamberRecord(r.chamberUuid(), r.originWorldKey(), r.originDimensionRole(), r.anchorPos(), r.facing().rotateYClockwise(), r.instanceKind(),
                    r.enabled(), r.destroyed(), r.powerState()), HomeEndpointAuthority.RootStatus.IDENTITY_MISMATCH);
        }

        /** 紀錄還在，但標成 destroyed：與沒有紀錄一樣是原艙已拆除。 */
        void destroyRecord() {
            replaceRecord(r -> new ChamberRecord(r.chamberUuid(), r.originWorldKey(), r.originDimensionRole(), r.anchorPos(), r.facing(), r.instanceKind(),
                    r.enabled(), true, r.powerState()), HomeEndpointAuthority.RootStatus.DESTROYED);
        }

        @SuppressWarnings("unchecked")
        private void replaceRecord(java.util.function.UnaryOperator<ChamberRecord> change, HomeEndpointAuthority.RootStatus expected) {
            var rows = (Map<UUID, ChamberRecord>) M4CandidateTestAccess.get(ChamberRegistryState.get(e.server).registry(), "records");
            removed = rows.get(e.chamber);
            e.c.assertTrue(removed != null, "M8_T6_PRECONDITION：A 的 registry 紀錄存在");
            rows.put(e.chamber, change.apply(removed));
            e.c.assertTrue(HomeEndpointAuthority.checkRoot(e.server, e.root, true) == expected, "M8_T6_PRECONDITION：改紀錄之後 A 的檢查是 " + expected);
        }

        @SuppressWarnings("unchecked")
        void restoreRecord() {
            if (removed == null) return;
            ((Map<UUID, ChamberRecord>) M4CandidateTestAccess.get(ChamberRegistryState.get(e.server).registry(), "records")).put(e.chamber, removed);
            removed = null;
        }

        void breakWall() {
            wallState = e.a.getBlockState(wall);
            ChamberProtectionService.get().authorizedMutation(() -> e.a.setBlockState(wall, net.minecraft.block.Blocks.AIR.getDefaultState(), 3));
            e.c.assertTrue(HomeEndpointAuthority.checkRoot(e.server, e.root, true) == HomeEndpointAuthority.RootStatus.INVALID_STRUCTURE,
                    "M7_T72_PRECONDITION：A 的側牆拆一格之後 A 的檢查是 INVALID_STRUCTURE：" + HomeEndpointAuthority.checkRoot(e.server, e.root, true));
        }

        void restoreWall() {
            if (wallState == null) return;
            var state = wallState;
            wallState = null;
            ChamberProtectionService.get().authorizedMutation(() -> e.a.setBlockState(wall, state, 3));
        }

        void restoreAll() { restoreRecord(); restoreWall(); }
    }

    /**
     * 讀掉 {@code connection} 目前收到的全部封包（{@link ConnectedGameTestPlayer#drainOutbound} 會讀掉並釋放所有型別），回傳 actionbar 的翻譯 key（不是翻譯訊息時為文字）與
     * title 系列封包（{@code fade <淡入>/<停留>/<淡出>}、{@code title <key>}），都依送出順序。每一則都核（設計稿 8.3「訊息帶 UUID」，locale 的 JUnit 抓不到參數）：
     * 解析字串不含 UUID 樣式；旅程的 key（m7、m8、maintenance 與沿用的 M5 通道關閉）必須是不帶參數、沒有附加文字的 translatable。不符以 {@code MESSAGE_LEAKS_UUID} 失敗。
     */
    static Hud hud(TestContext c, ConnectedGameTestPlayer connection, String where) {
        var overlays = new java.util.ArrayList<String>();
        var titles = new java.util.ArrayList<String>();
        for (var packet : connection.drainOutbound(Object.class)) {
            switch (packet) {
                case GameMessageS2CPacket message when message.overlay() -> overlays.add(checked(c, message.content(), where));
                case OverlayMessageS2CPacket overlay -> overlays.add(checked(c, overlay.text(), where));
                case TitleFadeS2CPacket fade -> titles.add("fade " + fade.getFadeInTicks() + "/" + fade.getStayTicks() + "/" + fade.getFadeOutTicks());
                case TitleS2CPacket title -> titles.add("title " + checked(c, title.text(), where));
                case SubtitleS2CPacket subtitle -> titles.add("subtitle " + checked(c, subtitle.text(), where));
                default -> { }
            }
        }
        return new Hud(List.copyOf(overlays), List.copyOf(titles));
    }

    /** {@link #hud} 的結果：actionbar 的 key 與 title 系列封包的描述。 */
    record Hud(List<String> overlays, List<String> titles) { }

    private static final java.util.regex.Pattern UUID_LIKE = java.util.regex.Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private static String checked(TestContext c, Text text, String where) {
        var resolved = text.getString();
        String key = text.getContent() instanceof TranslatableTextContent translatable ? translatable.getKey() : null;
        boolean home = key != null && (key.startsWith("message.quantumchamber.m7.") || key.startsWith("title.quantumchamber.m7.") || key.startsWith("message.quantumchamber.m8.")
                || key.startsWith("message.quantumchamber.maintenance.") || key.equals(M7HomeFeedback.key(M7HomeFeedback.Reason.PASSAGE_CLOSED)));
        boolean bare = !home || ((TranslatableTextContent) text.getContent()).getArgs().length == 0 && text.getSiblings().isEmpty();
        c.assertTrue(!UUID_LIKE.matcher(resolved).find() && bare, "MESSAGE_LEAKS_UUID（" + where + "）：送出的訊息不得帶 UUID 或參數：key=" + key + " text=" + resolved
                + " siblings=" + text.getSiblings().size());
        return key != null ? key : resolved;
    }

    // ---------------------------------------------------------------- helper

    private static ChamberPowerState powerState(MinecraftServer server, UUID chamber) {
        var record = ChamberRegistryState.get(server).registry().records().get(chamber);
        return record == null ? null : record.powerState();
    }

    /** {@code world} 在 {@code frame} 的 Controller block entity（沒有時為 null）。 */
    static ChamberControllerBlockEntity controller(ServerWorld world, ChamberFrame frame) {
        return world.getBlockEntity(frame.controllerPos()) instanceof ChamberControllerBlockEntity controller ? controller : null;
    }

    private static boolean inside(ChamberFrame frame, net.minecraft.server.network.ServerPlayerEntity player) {
        return dev.quantumchamber.chamber.ChamberOccupantService.contains(ChamberGeometry.interiorBox(frame), player.getBoundingBox());
    }

    /**
     * V02 的 fixture：正式登記的 A、同艙投影 B（ledger 先 PENDING，比照 {@code HomeEntry} 的寫法）；B 門關上、以紅石塊供電，一位有 QuantumState 的玩家站在 B 艙內。
     * {@link #complete}、{@link #rotate}、{@link #removeRoot}／{@link #restoreRoot} 依序把它變成各種未核實的投影。hooks 釋放時還原 A 的 registry 紀錄、放掉 B 的測試票、斷開玩家。
     */
    private static final class Unverified {
        final TestContext c;
        final M2CorridorGameTests.TestHooks hooks;
        final M2CorridorGameTests.NativeEntry f;
        final MinecraftServer server;
        final ServerWorld b;
        final ChamberFrame frame;
        final UUID chamber;
        final CollapseAuthorities.WriteResult pending;
        private ChamberRecord removed;

        Unverified(TestContext c, M2CorridorGameTests.TestHooks hooks) {
            this.c = c; this.hooks = hooks;
            f = new M2CorridorGameTests.NativeEntry(c, 1);
            hooks.add(f::close);
            server = f.server;
            M7HomeClosureGameTests.requireCandidateStores(server);
            var origin = f.controller();
            c.assertTrue(new ChamberActivationService().attemptArm(c.getWorld(), origin).accepted(), "正式 A 登記");
            chamber = origin.chamberUuid();
            frame = new ChamberFrame(origin.getPos(), origin.getCachedState().get(ChamberControllerBlock.FACING));
            var id = UniverseId.of(UUID.randomUUID());
            b = M6ProfileProbePhases.fixtureSource(server, id, "normal");
            pending = CollapseAuthorities.get(server).writeProjection(new ProjectionLedger.Entry(chamber, id, DimensionRole.OVERWORLD, frame.controllerPos(),
                    frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
            ProjectionProtectionIndex.get(server).confirmed(pending);
            hooks.add(M7HomeClosureGameTests.holdChunks(b, frame));
            hooks.add(this::restoreRoot);
            c.assertTrue(ProjectionWriter.write(b, frame, ProjectionWriter.Mode.FIRST_WRITE).status() == ProjectionWriter.Status.WRITTEN, "正式投影寫入（PENDING）");
            controller().setInstanceKind(ChamberInstanceKind.PROJECTION);
            c.assertTrue(new ChamberDoorService().applyTarget(b, frame, ChamberDoorService.DoorState.CLOSED).succeeded(), "B 門關上（封艙）");
            power(b, frame, true);
            var player = f.players.getFirst().player();
            var spot = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(frame, 1, 1, 3));
            c.assertTrue(player.teleport(b, spot.x, spot.y, spot.z, Set.of(), 0, 0) && player.getServerWorld() == b, "有藥效的玩家站在 B 艙內");
            player.setVelocity(Vec3d.ZERO);
        }

        ChamberControllerBlockEntity controller() { return M7HomeEntryGameTests.controller(b, frame); }

        /** 投影轉 COMPLETE（ledger 與索引）。 */
        void complete() {
            var authorities = CollapseAuthorities.get(server);
            ProjectionProtectionIndex.get(server).confirmed(authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE)));
        }

        /** 把 B 的 Controller 轉成 {@code facing}（授權寫入，同一個 block entity）。 */
        void rotate(Direction facing) {
            var pos = frame.controllerPos();
            ChamberProtectionService.get().authorizedMutation(() -> b.setBlockState(pos, b.getBlockState(pos).with(ChamberControllerBlock.FACING, facing), 3));
            c.assertTrue(b.getBlockState(pos).get(ChamberControllerBlock.FACING) == facing && controller() != null, "B 的 Controller 轉向 " + facing);
        }

        /** 原艙不在：暫時移除 A 的 registry 紀錄（測試內反射，比照 {@code M7HomeAuthorityGameTests.checkAuthorityFailures}）。 */
        @SuppressWarnings("unchecked")
        void removeRoot() {
            var rows = (Map<UUID, ChamberRecord>) M4CandidateTestAccess.get(ChamberRegistryState.get(server).registry(), "records");
            removed = rows.remove(chamber);
            c.assertTrue(removed != null, "M7_T71_PRECONDITION：A 的 registry 紀錄存在");
        }

        @SuppressWarnings("unchecked")
        void restoreRoot() {
            if (removed == null) return;
            ((Map<UUID, ChamberRecord>) M4CandidateTestAccess.get(ChamberRegistryState.get(server).registry(), "records")).put(chamber, removed);
            removed = null;
        }

        void until(String label, int bound, java.util.function.BooleanSupplier done, Runnable then) {
            M7HomeClosureGameTests.until(c, label, bound, done, step(then), step(() -> { throw new GameTestException("M7_T71_TIMEOUT " + label); }));
        }

        void nextTick(Runnable body) { c.waitAndRun(1, step(body)); }

        Runnable step(Runnable body) {
            return () -> {
                try { body.run(); }
                catch (RuntimeException | Error failure) {
                    hooks.releaseAfter(failure);
                    if (failure instanceof GameTestException test) throw test;
                    var wrapped = new GameTestException("M7_T71_CALLBACK：回呼內例外：" + failure);
                    wrapped.initCause(failure);
                    throw wrapped;
                }
            };
        }
    }
}
