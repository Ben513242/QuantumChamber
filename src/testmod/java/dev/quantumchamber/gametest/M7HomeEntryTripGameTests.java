package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomePassageSupport.INSIDE_B;
import static dev.quantumchamber.gametest.M7HomePassageSupport.comparator;
import static dev.quantumchamber.gametest.M7HomePassageSupport.entryEvaluations;
import static dev.quantumchamber.gametest.M7HomePassageSupport.moveLive;
import static dev.quantumchamber.gametest.M7HomePassageSupport.plainDoor;
import static dev.quantumchamber.gametest.M7HomePassageSupport.useDoor;

import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;

/**
 * M7 T7-1（T7 設計稿 9.1、9.2；使用者 2026-12-01 選「拆成兩段（建議）」）：第 8 段 {@code EntryTrip} 的端到端長案。B 一律是 fixture 造出的確認合法 COMPLETE B
 * （{@code M7HomeCorridorGameTests.HomeEntry}：A 以正式 {@code attemptArm} 登記），協調器的 B 分支以 {@link M7HomeProbe#enableEntry} 依 B 端點開放（設計稿 7.3）。
 * 入場需要原生玩家 checkpoint，所以全部是 Windows 案（batch 以 {@code _windows} 結尾）。T7-3 延伸本類的案（設計稿 9.2）。
 */
public final class M7HomeEntryTripGameTests implements FabricGameTest {
    private static SuperpositionSessionManager gate() { return (SuperpositionSessionManager) ChamberSessions.gateway(); }

    /**
     * plan :379 RED、:381、:577（T7-1 只寫前段；T7-3 延伸到全程）。對照：A 的舊探索以真實門控制（玩家親手開門、進艙、親手關門）正常入場，再以 A 斷電正式返還。
     * 之後同一位參與者回到確認合法、完整供電的 B：門開著的一個刷新週期內不出發；玩家親手關門 → 真實協調器開始 START_CHECK（STAGING、B 7、重試記號為真）→ ARMING
     * （記號為假）→ SUPERPOSITION（B 11、A 11）；SID／Entry／Root 正確、registry 沒有新 ORIGIN、B 仍是沒有 chamber UUID 的 PROJECTION。收尾：B 斷電由協調器取消
     * （RETURNING）→ 回 B。RED（B 分支 inert）：{@code ENTRY_INERT}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entrytrip_formal_projection_trip_windows", tickLimit = 3000)
    public void formal_projection_trip_uses_real_controls(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var label = "formal_projection_trip_uses_real_controls";
            var player = e.player(0);
            var originsBefore = M7HomePassageSupport.origins(e.server);
            // ---- 對照（plan :379）：A 的舊探索以真實門控制正常入場 ----
            moveLive(e, 0, e.a, INSIDE_B, "參與者原生移動到 A 艙內（對照）");
            c.assertTrue(useDoor(e.a, e.frame, player) && plainDoor(e.a, e.frame, true), "A_CONTROL_DOOR：玩家親手開 A 門");
            e.nextTick(() -> {
                c.assertTrue(M7RearmGameTests.sessionsOf(e.server, e.chamber).isEmpty(), "A_CONTROL_PREMATURE：A 門開著時不出發");
                c.assertTrue(useDoor(e.a, e.frame, player) && plainDoor(e.a, e.frame, false), "A_CONTROL_DOOR：玩家親手關 A 門");
                var legacy = e.f.record();
                c.assertTrue(legacy != null && comparator(e.a, e.frame) == 7, "A_CONTROL_NOT_STARTED：A 的舊探索經玩家親手關門開始（READY 7、legacy 列）：comparator="
                        + comparator(e.a, e.frame) + " record=" + legacy);
                M7HomeClosureGameTests.until(c, label + "/a_entered", 600, e.f::activeReady, e.step(() -> {
                    c.assertTrue(player.getServerWorld() == e.corridor(), "A_CONTROL_NOT_ENTERED：A 的舊探索正常入場（參與者在走廊）");
                    e.f.power();
                    M7HomeClosureGameTests.until(c, label + "/a_returned", 600, () -> !gate().globalChamberBusy(e.server, e.chamber) && inA(e, player),
                            e.step(() -> enterB(c, e, hooks, label, originsBefore)),
                            e.timeout(label + "/a_returned"));
                }), e.timeout(label + "/a_entered"));
            });
        });
    }

    /** formal 的 B 段：參與者回到 B、A 重新供電；門開著的刷新週期內不出發，玩家親手關門才由真實協調器開始。 */
    private static void enterB(TestContext c, M7HomeCorridorGameTests.HomeEntry e, M2CorridorGameTests.TestHooks hooks, String label,
            java.util.Map<java.util.UUID, String> originsBefore) {
        var player = e.player(0);
        c.assertTrue(e.f.record() == null, "A_CONTROL_NOT_RELEASED：A 的舊探索已正式返還、列已移除");
        moveLive(e, 0, e.b, INSIDE_B, "參與者原生移動回 B 艙內");
        e.f.power();
        c.assertTrue(e.a.isReceivingRedstonePower(e.frame.controllerPos()), "A 重新供電（A 艙內沒有人）");
        // 負向窗口要靠 B Controller 的排程刷新：先等 B 的 Controller chunk 開始 block ticking（玩家剛移入時鄰居 chunk 還在非同步產生）。
        M7HomeClosureGameTests.until(c, label + "/b_ticking", 200, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
            c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "玩家親手開 B 門");
            M7HomePassageSupport.enableEntry(e.b, e.frame, hooks);
            M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "B 門開著的一個刷新週期", e::nextTick, () -> {
                if (M7HomeCorridorGameTests.provisionalSid(e.chamber) != null || e.homeRow() != null)
                    throw new GameTestException("ENTRY_STARTED_WHILE_OPEN：B 門開著（沒有封艙）時不得出發：provisional=" + M7HomeCorridorGameTests.provisionalSid(e.chamber) + " row=" + e.homeRow());
            }, () -> closeB(c, e, label, originsBefore));
        }), e.step(() -> { throw new GameTestException("ENV_B_NOT_TICKING：參與者移入 B 之後 200 tick 內 B 的 Controller chunk 沒有開始 block ticking"); }));
    }

    /** formal 的 B 段（續）：玩家親手關 B 門 → 真實協調器 STAGING → SUPERPOSITION；B 斷電由協調器取消收尾。 */
    private static void closeB(TestContext c, M7HomeCorridorGameTests.HomeEntry e, String label, java.util.Map<java.util.UUID, String> originsBefore) {
        var player = e.player(0);
        {
            c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "玩家親手關 B 門");
            var sid = M7HomeCorridorGameTests.provisionalSid(e.chamber);
            int b = comparator(e.b, e.frame);
            c.assertTrue(sid != null && b == 7, "ENTRY_INERT：合法、完整供電的 B 在玩家親手關門之後必須由真實協調器開始 START_CHECK（STAGING、比較器 7）：comparator=" + b
                    + " provisional=" + sid + " evaluations=" + entryEvaluations(e.b, e.frame) + " row=" + e.homeRow());
            c.assertTrue(e.bController.candidateRetryRequiresLow(), "RETRY_MARK_NOT_SET：START_CHECK 受理之後 B 的重試記號為真");
            e.awaitSuperposition(label, row -> {
                c.assertTrue(row.sessionUuid().equals(sid) && row.entryEndpoint().equals(e.entry) && row.rootAnchor().equals(e.root) && row.chamberUuid().equals(e.chamber),
                        "SID／Entry／Root：入場的 HOME 列是這次 START_CHECK 的 SID、Entry 是 exact B、Root 是 A：" + row);
                c.assertTrue(!e.bController.candidateRetryRequiresLow(), "RETRY_MARK_KEPT：checked ARMING 之後 B 的重試記號為假");
                c.assertTrue(M7HomePassageSupport.origins(e.server).equals(originsBefore), "NEW_ORIGIN：B 的正式入口不得 registerOrigin：before=" + originsBefore
                        + " after=" + M7HomePassageSupport.origins(e.server));
                c.assertTrue(e.bController.chamberUuid() == null && e.bController.instanceKind() == ChamberInstanceKind.PROJECTION, "B_IDENTITY_WRITTEN：B 仍是沒有 chamber UUID 的 PROJECTION");
                M7HomeClosureGameTests.until(c, label + "/comparators", 45, () -> comparator(e.b, e.frame) == 11 && comparator(e.a, e.frame) == 11, e.step(() -> {
                    M7HomePassageSupport.power(e.b, e.frame, false);
                    var returning = e.homeRow();
                    c.assertTrue(returning != null && returning.state() == SessionState.RETURNING, "LOW_NOT_RETURNING：B 斷電由協調器取消（checked RETURNING）：" + returning);
                    e.awaitReleased(sid, label + "/cancel", null, () -> {
                        c.assertTrue(e.inB(player), "NOT_BACK_IN_B：取消之後回到 exact B");
                        e.finish();
                    });
                }), e.step(() -> { throw new GameTestException("ENTRY_COMPARATOR：SUPERPOSITION 時 B 11、A 11：B=" + comparator(e.b, e.frame) + " A=" + comparator(e.a, e.frame)); }));
            });
        }
    }

    /**
     * 設計稿 4.2（plan :783 定案「維持不動」）：選定之後（COLLAPSING，T6 Trip fixture＋B 端點登記）B 斷電：協調器呼叫 returnToEntry 也不寫——列仍選定、不轉 RETURNING、沒有停止，
     * 協調器持續評估，B 比較器 11。再上電、原參與者走出再走進之後，T6 的 B 端續行到 PASSAGE_READY（B 15）；最後以原艙停止收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entrytrip_low_after_selection_keeps_home_windows", tickLimit = 4000)
    public void entry_low_after_selection_keeps_home(TestContext c) {
        var t = new M7HomePassageSupport.Trip(c, 1, net.minecraft.util.math.Direction.NORTH, net.minecraft.util.math.BlockPos.ORIGIN, 132, false);
        t.guard(() -> {
            var label = "entry_low_after_selection_keeps_home";
            M7HomePassageSupport.enableEntry(t.b, t.frame, t.hooks);
            t.enterFromOutside(java.util.List.of(0), () -> M7HomeClosureGameTests.until(c, label + "/collapsing", 60,
                    () -> M7HomePassageSupport.collapsing(t.row(), t.journal, t.sid), t.step(() -> {
                        int before = entryEvaluations(t.b, t.frame);
                        M7HomePassageSupport.power(t.b, t.frame, false);
                        M7HomePassageSupport.requireEntryEvaluated(c, t.b, t.frame, before, "COLLAPSING 期間 B 斷電");
                        Runnable kept = () -> {
                            var row = t.row();
                            if (row == null || !(row.home().selection() instanceof dev.quantumchamber.persistence.HomeSessionRecord.Selected) || row.state() == SessionState.RETURNING
                                    || row.home().stopReason().isPresent() || !(row.home().closeIntent() instanceof dev.quantumchamber.persistence.HomeSessionRecord.None))
                                throw new GameTestException("SELECTED_RETURNED_ON_LOW：選定之後 B 斷電不得轉 RETURNING、停止或結案：row=" + row);
                        };
                        kept.run();
                        c.assertTrue(comparator(t.b, t.frame) == 11, "選定之後 B 斷電：B 11：" + comparator(t.b, t.frame));
                        // T7-3（carryover 第 1 節，CI 46595652974 ENTRY_NOT_EVALUATED，B Controller chunk ticking=false；controller 決定）：參與者剛進 B 的下一個 tick 就提交
                        // COLLAPSING，窗口緊接著開始時 B 的 Controller chunk 可能還沒有 block ticking（鄰居 chunk 仍在非同步產生），排程刷新不會執行。比照 formal 案的
                        // b_ticking：窗口開始前先等它 block ticking（等待期間每 tick 照樣核 kept），窗口本身（至少 21 tick、至少再評估 1 次、上限 100）不變。
                        M7HomeClosureGameTests.until(c, label + "/b_ticking", 200, () -> { kept.run(); return M7HomePassageSupport.entryTicking(t.b, t.frame); }, t.step(() ->
                        M7HomePassageSupport.entryWindow(c, t.b, t.frame, 21, 1, 100, "選定之後 B 斷電", t::nextTick, kept, () -> {
                            c.assertTrue(comparator(t.b, t.frame) == 11, "選定之後 B 斷電的刷新窗口：B 11");
                            M7HomePassageSupport.power(t.b, t.frame, true);
                            t.moveInside(0, t.server.getOverworld(), "原參與者走出 B（回 A 艙內）");
                            t.nextTick(() -> {
                                t.moveInside(0, t.b, "原參與者再走進 B");
                                t.awaitPassage(label, () -> M7HomeClosureGameTests.until(c, label + "/fifteen", 45, () -> comparator(t.b, t.frame) == 15,
                                        t.step(() -> t.closeOut(label, t::finish)),
                                        t.step(() -> { throw new GameTestException("ENTRY_COMPARATOR：續行到 READY 時 B 15：" + comparator(t.b, t.frame)); })));
                            });
                        })), t.step(() -> { throw new GameTestException("ENV_B_NOT_TICKING：參與者進 B、B 斷電之後 200 tick 內 B 的 Controller chunk 沒有開始 block ticking"); }));
                    }), t.step(() -> { throw new GameTestException("DORMANT_EDGE_NOT_COMMITTED：走進 B 之後沒有提交 COLLAPSING：row=" + t.row()); })));
        });
    }

    /** 參與者在 A（canonical overworld）艙內。 */
    private static boolean inA(M7HomeCorridorGameTests.HomeEntry e, ServerPlayerEntity player) {
        return player.getServerWorld() == e.a && ChamberOccupantService.contains(ChamberGeometry.interiorBox(e.frame), player.getBoundingBox());
    }
}
