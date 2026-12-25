package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomePassageSupport.INSIDE_B;
import static dev.quantumchamber.gametest.M7HomePassageSupport.OUTSIDE_A;
import static dev.quantumchamber.gametest.M7HomePassageSupport.comparator;
import static dev.quantumchamber.gametest.M7HomePassageSupport.entryEvaluations;
import static dev.quantumchamber.gametest.M7HomePassageSupport.holdBTicking;
import static dev.quantumchamber.gametest.M7HomePassageSupport.moveLive;
import static dev.quantumchamber.gametest.M7HomePassageSupport.plainDoor;
import static dev.quantumchamber.gametest.M7HomePassageSupport.useDoor;

import dev.quantumchamber.candidate.CandidateLedgerEntry;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.candidate.UniverseDiscoveryState;
import dev.quantumchamber.chamber.ChamberActivationService;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberPowerState;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessionGateway;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.M7HomeFeedback;
import dev.quantumchamber.collapse.UniverseAllocationLedger;
import dev.quantumchamber.persistence.ChunkSaveCheckpoint;
import dev.quantumchamber.persistence.HomeReceiptStore;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.superposition.SuperpositionWorld;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseLifecycleService;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.ActionResult;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * M7 T7-1（T7 設計稿 9.1、9.2；使用者 2026-12-01 選「拆成兩段（建議）」）：第 8 段 {@code EntryTrip} 的端到端長案。B 除了 {@link #formal_projection_trip_uses_real_controls}（M8 T14 起以 A 的正式 M5 旅程到 B）之外，一律是 fixture 造出的確認合法 COMPLETE B
 * （{@code M7HomeCorridorGameTests.HomeEntry}：A 以正式 {@code attemptArm} 登記），協調器的 B 分支以 {@link M7HomeProbe#enableEntry} 依 B 端點開放（設計稿 7.3）。
 * 1.4.0 起 Windows 與 Linux 都跑（batch 沒有 {@code _windows} 結尾；方法名稱的 {@code _windows} 只代表需要原生玩家 checkpoint）。T7-3 延伸本類的案（設計稿 9.2）。
 */
public final class M7HomeEntryTripGameTests implements FabricGameTest {
    private static SuperpositionSessionManager gate() { return (SuperpositionSessionManager) ChamberSessions.gateway(); }

    /**
     * plan :379 RED、:381、:577（T7-1 只寫前段；T7-3 延伸到全程）。對照：A 的舊探索以真實門控制（玩家親手開門、進艙、親手關門）正常入場，再以 A 斷電正式返還。
     * 之後同一位參與者回到確認合法、完整供電的 B：門開著的一個刷新週期內不出發；玩家親手關門 → 真實協調器同步出發（checked ARMING、B 7、重試記號為假）
     * → SUPERPOSITION（B 11、A 11）；SID／Entry／Root 正確、registry 沒有新 ORIGIN、B 仍是沒有 chamber UUID 的 PROJECTION。RED（B 分支 inert）：{@code ENTRY_INERT}。
     * T7-3 延伸到全程（{@link #homeTrip}、{@link #homeReentry}；plan :389 的 GameTest 部分、:577，併入原 {@code second_projection_reentry_creates_no_origin}）：唯一 HOME 門 →
     * 回 B → READY（B 15、A 11）→ 膜 → A（同 XYZ、到達 title、A latch）→ ALL_CROSSED 收尾（已抵達者不收到通道關閉、A 的方塊／門／容器不變）→ 收尾之後 B 3、B latch，
     * 親手開關一次才有新 SID → B 再入場沒有新 ORIGIN → B 斷電由協調器取消（RETURNING）→ 回 B。
     * M8 T14（spec 11.1 V11、第 13 節：GT 也是正式操作 A→B→C→A，不以 fixture 建列或建 B；plan Task 14）：對照之後，A 以正式 M5 旅程到 B（真紅石供電、親手關門、
     * 真點 NEW 門、越膜；{@link #formalAToB}），B＝那趟旅程物化並投影的宇宙（{@code HomeEntry} 的正式建構子，不另寫投影）。B 出發之後點 NEW 一般門 → 回 B → READY → 膜 → C
     * （{@link #generalLeg}）→ C 親手關門出發、點 HOME（{@link #departC}）→ 回 C → READY（C 15、A 11）→ 膜 → A；之後的到達、收尾與 B 再入場沿原本的斷言
     * （{@link #homeTrip} 改由 C 出發，當站的檢查換成 C）。A→B→A 原有各步驟的等待上限不變。controller 2026-12-09 決定 D5 准許把 tickLimit 調高到
     * 「實測最長一次 ×1.5 取整」；本機實測最長 334 tick（×1.5＝501，記在 log 的 M8_T14_V11_TICKS），低於原本的 4000，所以不調、維持 4000。
     * 1.8.0 S3：A→B 與 B→C 的通道打開時各收到一則門外預報，回家那一段沒有。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entrytrip_formal_projection_trip", tickLimit = 4000)
    public void formal_projection_trip_uses_real_controls(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var f = new M2CorridorGameTests.NativeEntry(c, 1, Direction.NORTH, true, BlockPos.ORIGIN);
        var front = new Front(c, hooks, f);
        front.guard(() -> {
            var label = "formal_projection_trip_uses_real_controls";
            var player = f.players.getFirst().player();
            var a = c.getWorld();
            M7HomeClosureGameTests.requireCandidateStores(f.server);
            c.assertTrue(new ChamberActivationService().attemptArm(a, f.controller()).accepted() && f.controller().chamberUuid() != null, "正式 A 登記");
            var frame = new ChamberFrame(f.controller().getPos(), f.controller().getCachedState().get(ChamberControllerBlock.FACING));
            var chamber = f.controller().chamberUuid();
            var originsBefore = M7HomePassageSupport.origins(f.server);
            f.power();
            c.assertTrue(a.isReceivingRedstonePower(frame.controllerPos()), "A 已供電（紅石拉桿）");
            // ---- 對照（plan :379）：A 的舊探索以真實門控制正常入場，再以 A 斷電正式返還 ----
            c.assertTrue(inside(a, frame, player), "參與者在 A 艙內（對照）");
            c.assertTrue(useDoor(a, frame, player) && plainDoor(a, frame, true), "A_CONTROL_DOOR：玩家親手開 A 門");
            c.waitAndRun(1, front.step(() -> {
                c.assertTrue(M7RearmGameTests.sessionsOf(f.server, chamber).isEmpty(), "A_CONTROL_PREMATURE：A 門開著時不出發");
                c.assertTrue(useDoor(a, frame, player) && plainDoor(a, frame, false), "A_CONTROL_DOOR：玩家親手關 A 門");
                var legacy = f.record();
                c.assertTrue(legacy != null && comparator(a, frame) == 7, "A_CONTROL_NOT_STARTED：A 的舊探索經玩家親手關門開始（READY 7、legacy 列）：comparator="
                        + comparator(a, frame) + " record=" + (legacy == null ? null : legacy.state()));
                M7HomeClosureGameTests.until(c, label + "/a_entered", 600, f::activeReady, front.step(() -> {
                    c.assertTrue(player.getServerWorld() == f.server.getWorld(SuperpositionWorld.KEY), "A_CONTROL_NOT_ENTERED：A 的舊探索正常入場（參與者在走廊）");
                    f.power();
                    M7HomeClosureGameTests.until(c, label + "/a_returned", 600, () -> !gate().globalChamberBusy(f.server, chamber) && inside(a, frame, player),
                            front.step(() -> formalAToB(c, front, hooks, label, frame, chamber, originsBefore)), front.timeout(label + "/a_returned"));
                }), front.timeout(label + "/a_entered"));
            }));
        });
    }

    /**
     * M8 T14（V11）：A 的正式 M5 旅程到 B——A 再供電、玩家親手開關門（協調器出發）→ 走廊全部 358 扇門發佈之後以原生互動點 NEW 門 → RESOLVE（物化 U）、返還 A →
     * PASSAGE_READY（A 門 passable）→ 越過 A 門板中線到 U（M5 的全員跨過收尾）。之後以 U 建 {@code HomeEntry}（正式建構子：不寫投影、不建列）接回原本的 B 段。
     * 等待上限沿原生 {@code formal-home-trip}（走廊 600、RESOLVE 與 READY 各 1200、跨越 40）。
     */
    private static void formalAToB(TestContext c, Front front, M2CorridorGameTests.TestHooks hooks, String label, ChamberFrame frame, UUID chamber,
            java.util.Map<UUID, String> originsBefore) {
        var f = front.f;
        var a = c.getWorld();
        var player = f.players.getFirst().player();
        var corridor = f.server.getWorld(SuperpositionWorld.KEY);
        // 先開門再供電：返還之後門若是關的，艙內有人、有藥效時一供電就會出發（沿對照段的次序：門開著時供電，親手關門才出發）。
        if (!plainDoor(a, frame, true)) c.assertTrue(useDoor(a, frame, player) && plainDoor(a, frame, true), "玩家親手開 A 門（M5 旅程）");
        f.power();
        c.assertTrue(a.isReceivingRedstonePower(frame.controllerPos()), "A 重新供電（M5 旅程；門開著）");
        c.waitAndRun(1, front.step(() -> {
            c.assertTrue(M7RearmGameTests.sessionsOf(f.server, chamber).isEmpty(), "M5_PREMATURE：A 門開著時不出發");
            c.assertTrue(useDoor(a, frame, player) && plainDoor(a, frame, false), "玩家親手關 A 門（M5 旅程）");
            var legacy = f.record();
            c.assertTrue(legacy != null && comparator(a, frame) == 7, "M5_NOT_STARTED：玩家親手關門之後協調器出發（A 7、legacy 列）");
            var aSid = legacy.sessionUuid();
            M7HomeClosureGameTests.until(c, label + "/m5_corridor", 600, () -> f.activeReady() && f.pages.selectableDoors(aSid).size() == 358, front.step(() -> {
                var door = M5GameTestSupport.candidateDoor(f.pages, corridor, aSid, QuantumCandidate.New.class);
                var result = M5GameTestSupport.interact(corridor, door.cell(), player);
                var measured = SessionRecoveryState.get(f.server).flushedRecords().get(aSid);
                c.assertTrue(result == ActionResult.SUCCESS && measured != null && measured.selectedCandidate().orElse(null) instanceof QuantumCandidate.New,
                        "M5_NEW_NOT_SELECTED：原生互動點 NEW 門受理：" + result + " state=" + (measured == null ? null : measured.state()));
                var bUniverse = UniverseAllocationLedger.deriveUniverseId(((QuantumCandidate.New) measured.selectedCandidate().orElseThrow()).intent().allocationToken());
                M7HomeClosureGameTests.until(c, label + "/m5_resolved", NEW_UNIVERSE_READY_TICKS, () -> UniverseLifecycleService.resolveActive(f.server, bUniverse).isPresent()
                        && player.getServerWorld() == a, front.step(() -> {
                    M5GameTestSupport.moveInside(player, frame);
                    M7HomeClosureGameTests.until(c, label + "/m5_ready", NEW_UNIVERSE_READY_TICKS, () -> {
                        var record = SessionRecoveryState.get(f.server).flushedRecords().get(aSid);
                        return record != null && record.state() == SessionState.PASSAGE_READY && M5GameTestSupport.doorPassable(a, frame);
                    }, front.step(() -> {
                        requireForecasts(c, M7HomeEntryGameTests.hud(c, f.players.getFirst(), "READY（A→B 跨越之前）"), 1, "從原艙前往 B");
                        M5GameTestSupport.standInDoorway(player, frame, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.INSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
                        c.waitAndRun(1, front.step(() -> {
                            M5GameTestSupport.standInDoorway(player, frame, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.OUTSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
                            M7HomeClosureGameTests.until(c, label + "/m5_crossed", 40, () -> {
                                var b = UniverseLifecycleService.resolveActive(f.server, bUniverse).orElse(null);
                                return b != null && player.getServerWorld() == b && f.record() == null;
                            }, front.step(() -> {
                                var b = UniverseLifecycleService.resolveActive(f.server, bUniverse).orElseThrow();
                                // M5 旅程的終局把 A 門交還一般開門並對 A 上 latch（M7 spec v1.6 A 上鎖事件 1、2；OriginDoors）。之後的 HOME 段要驗「到達 A 時才上 latch、
                                // A 門關著」（homeTrip 的前提），所以留在 A 的人（原生入場的 operator）親手把 A 門關上：玩家親手關門清除 latch
                                // （WorldChamberDoorAdapter.playerClosed），A 艙內沒有人，不會出發。
                                var operator = f.operator.player();
                                if (!plainDoor(a, frame, true)) c.assertTrue(useDoor(a, frame, operator) && plainDoor(a, frame, true), "A_RESET：留在 A 的人親手開 A 門");
                                c.assertTrue(useDoor(a, frame, operator) && plainDoor(a, frame, false) && !f.controller().rearmRequiresPlayerClose()
                                        && M7RearmGameTests.sessionsOf(f.server, chamber).isEmpty(), "A_RESET：留在 A 的人親手關 A 門、清除 latch、不出發");
                                var e = new M7HomeCorridorGameTests.HomeEntry(c, hooks, f, bUniverse, b, front.deregister);
                                e.guard(() -> enterB(c, e, hooks, label, originsBefore));
                            }), front.timeout(label + "/m5_crossed"));
                        }));
                    }), front.timeout(label + "/m5_ready"));
                }), front.timeout(label + "/m5_resolved"));
            }), front.timeout(label + "/m5_corridor"));
        }));
    }

    /** {@code formalAToB} 之前（還沒有 {@code HomeEntry}）的失敗收尾：任一步失敗都先關掉原生入場、放開 hooks（比照 {@code HomeEntry#step}）。 */
    private static final class Front {
        final TestContext c;
        final M2CorridorGameTests.TestHooks hooks;
        final M2CorridorGameTests.NativeEntry f;
        final Runnable deregister;

        Front(TestContext c, M2CorridorGameTests.TestHooks hooks, M2CorridorGameTests.NativeEntry f) {
            this.c = c; this.hooks = hooks; this.f = f;
            deregister = M7HomeClosureGameTests.onPredicateFailure(c, failure -> {
                try { f.close(); }
                finally { hooks.releaseAfter(failure); }
            });
        }

        Runnable step(Runnable body) {
            return () -> {
                try { body.run(); }
                catch (RuntimeException | Error failure) {
                    deregister.run();
                    try { f.close(); }
                    finally { hooks.releaseAfter(failure); }
                    throw failure;
                }
            };
        }

        void guard(Runnable body) { step(body).run(); }

        Runnable timeout(String label) { return step(() -> { throw new GameTestException("M8_T14_FORMAL_A_TO_B_TIMEOUT " + label); }); }
    }

    private static boolean inside(ServerWorld world, ChamberFrame frame, ServerPlayerEntity player) {
        return player.getServerWorld() == world && ChamberOccupantService.contains(ChamberGeometry.interiorBox(frame), player.getBoundingBox());
    }

    /** formal 的 B 段：參與者回到 B、A 重新供電；門開著的刷新週期內不出發，玩家親手關門才由真實協調器開始。 */
    private static void enterB(TestContext c, M7HomeCorridorGameTests.HomeEntry e, M2CorridorGameTests.TestHooks hooks, String label,
            java.util.Map<java.util.UUID, String> originsBefore) {
        var player = e.player(0);
        c.assertTrue(e.f.record() == null, "A_CONTROL_NOT_RELEASED：A 的舊探索已正式返還、列已移除");
        moveLive(e, 0, e.b, INSIDE_B, "參與者原生移動回 B 艙內");
        // M8 T14：A 在正式 M5 旅程之後仍供電（拉桿開著）；只有沒電時才扳拉桿。
        if (!e.a.isReceivingRedstonePower(e.frame.controllerPos())) e.f.power();
        c.assertTrue(e.a.isReceivingRedstonePower(e.frame.controllerPos()), "A 重新供電（A 艙內沒有人）");
        // 負向窗口要靠 B Controller 的排程刷新：先等 B 的 Controller chunk 開始 block ticking（玩家剛移入時鄰居 chunk 還在非同步產生）。
        // T7-4 fix2b：B ticking 由測試票保持到 SUPERPOSITION（之後由 production 的來源票接手，closeB 放掉），不靠參與者剛移入 B 才非同步套上的原版 PLAYER ticket。
        var releaseBTicking = holdBTicking(e.b, e.frame, e.hooks);
        M7HomeClosureGameTests.until(c, label + "/b_ticking", 200, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
            c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "玩家親手開 B 門");
            M7HomePassageSupport.enableEntry(e.b, e.frame, hooks);
            M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "B 門開著的一個刷新週期", e::nextTick, () -> {
                if (M7HomeCorridorGameTests.provisionalSid(e.chamber) != null || e.homeRow() != null)
                    throw new GameTestException("ENTRY_STARTED_WHILE_OPEN：B 門開著（沒有封艙）時不得出發：provisional=" + M7HomeCorridorGameTests.provisionalSid(e.chamber) + " row=" + e.homeRow());
            }, () -> closeB(c, e, label, originsBefore, releaseBTicking));
        }), e.step(() -> { throw new GameTestException("ENV_B_NOT_TICKING：參與者移入 B 之後 200 tick 內 B 的 Controller chunk 沒有開始 block ticking"); }));
    }

    /**
     * formal 的 B 段（續）：玩家親手關 B 門 → 真實協調器出發（ARMING）→ SUPERPOSITION；T7-3 起接全程（{@link #homeTrip}）。{@code releaseBTicking} 是 {@link #enterB} 取得的測試票，
     * SUPERPOSITION 時放掉。
     */
    private static void closeB(TestContext c, M7HomeCorridorGameTests.HomeEntry e, String label, java.util.Map<java.util.UUID, String> originsBefore, Runnable releaseBTicking) {
        var player = e.player(0);
        {
            c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "玩家親手關 B 門");
            var sid = e.requireArming("ENTRY_INERT（合法、完整供電的 B 在玩家親手關門之後；evaluations=" + entryEvaluations(e.b, e.frame) + "）").sessionUuid();
            c.assertTrue(comparator(e.b, e.frame) == 7, "ENTRY_INERT：真實協調器出發之後 B 7：" + comparator(e.b, e.frame));
            e.awaitSuperposition(label, row -> {
                // T7-4 fix2b：參與者已進走廊，B 由 production 的來源票保持；放掉 enterB 的測試票，之後與修正前相同。
                releaseBTicking.run();
                c.assertTrue(row.sessionUuid().equals(sid) && row.entryEndpoint().equals(e.entry) && row.rootAnchor().equals(e.root) && row.chamberUuid().equals(e.chamber),
                        "SID／Entry／Root：入場的 HOME 列是這次出發的 SID、Entry 是 exact B、Root 是 A：" + row);
                c.assertTrue(!e.bController.candidateRetryRequiresLow(), "RETRY_MARK_SET：出發不設 B 的重試記號");
                c.assertTrue(M7HomePassageSupport.origins(e.server).equals(originsBefore), "NEW_ORIGIN：B 的正式入口不得 registerOrigin：before=" + originsBefore
                        + " after=" + M7HomePassageSupport.origins(e.server));
                c.assertTrue(e.bController.chamberUuid() == null && e.bController.instanceKind() == ChamberInstanceKind.PROJECTION, "B_IDENTITY_WRITTEN：B 仍是沒有 chamber UUID 的 PROJECTION");
                M7HomeClosureGameTests.until(c, label + "/comparators", 45, () -> comparator(e.b, e.frame) == 11 && comparator(e.a, e.frame) == 11,
                        e.step(() -> generalLeg(c, e, label, sid, originsBefore)),
                        e.step(() -> { throw new GameTestException("ENTRY_COMPARATOR：SUPERPOSITION 時 B 11、A 11：B=" + comparator(e.b, e.frame) + " A=" + comparator(e.a, e.frame)); }));
            });
        }
    }

    /**
     * M9 T12 V15 (1)（spec 4.4「困在舊外殼裡的人」、[Q19]「接管之後就能用這座投影艙回到新原艙」）：原艙 X（正式 {@code attemptArm} 登記）在宇宙 U 有 COMPLETE 投影（以正式的寫入順序留下），
     * 甲（有藥效）站在 U 的投影艙內。拆除 X（斷電、創造模式拆除的正式入口 {@code dismantleOrigin}），原地重建 Y（放 Controller、供電、協調器登記成新的 UUID）；這時 U 的投影是 Dead
     * Chamber。Y 以 DORMANT 收據選 EXISTING U 出發（原生入場的 operator 是參與者，由艙外進入）：接管 U 的舊外殼（ledger 接管），走修復到 PASSAGE_READY，operator 越過 A 門板中線到 U，
     * Y 這一趟以全員跨過收尾；甲全程在 U 的艙內、活著。之後甲在 U 親手開關門出發 → 走廊只有一扇 HOME 門 → 點 HOME → 回 U → READY → 越過 U 的門板中線 → 到 Y 的原艙 A 同 XYZ、
     * 收到 {@code home_arrived}；HOME 列以 ALL_CROSSED 收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_trapped_player_returns_home_after_takeover", tickLimit = 4000)
    public void m7_home_m9_trapped_player_returns_home_after_takeover_windows(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var f = new M2CorridorGameTests.NativeEntry(c, 1, Direction.NORTH, true, BlockPos.ORIGIN);
        var front = new Front(c, hooks, f);
        front.guard(() -> {
            var label = "m7_home_m9_trapped_player_returns_home_after_takeover_windows";
            var a = c.getWorld();
            var server = f.server;
            var journal = SessionRecoveryState.get(server);
            var trapped = f.players.getFirst().player();
            var operator = f.operator.player();
            M7HomeClosureGameTests.requireCandidateStores(server);
            c.assertTrue(new ChamberActivationService().attemptArm(a, f.controller()).accepted() && f.controller().chamberUuid() != null, "正式 X 登記");
            var frame = new ChamberFrame(f.controller().getPos(), f.controller().getCachedState().get(ChamberControllerBlock.FACING));
            var pos = frame.controllerPos();
            var x = f.controller().chamberUuid();
            // U 與 X 在 U 的 COMPLETE 投影（以正式的寫入順序；與 HomeEntry 造當站的步驟相同）。
            var id = UniverseId.of(UUID.randomUUID());
            var u = M6ProfileProbePhases.fixtureSource(server, id, "normal");
            hooks.add(M7HomeClosureGameTests.holdChunks(u, frame));
            var authorities = dev.quantumchamber.collapse.CollapseAuthorities.get(server);
            var index = dev.quantumchamber.collapse.ProjectionProtectionIndex.get(server);
            var pending = authorities.writeProjection(new dev.quantumchamber.collapse.ProjectionLedger.Entry(x, id, DimensionRole.OVERWORLD, pos, frame.outwardFacing(),
                    dev.quantumchamber.collapse.ProjectionLedger.Entry.Status.PENDING));
            index.confirmed(pending);
            c.assertTrue(dev.quantumchamber.collapse.ProjectionWriter.write(u, frame, dev.quantumchamber.collapse.ProjectionWriter.Mode.FIRST_WRITE).status()
                    == dev.quantumchamber.collapse.ProjectionWriter.Status.WRITTEN, "X 在 U 的投影寫入");
            var complete = authorities.writeProjection(pending.entry().orElseThrow().withStatus(dev.quantumchamber.collapse.ProjectionLedger.Entry.Status.COMPLETE));
            index.confirmed(complete);
            c.assertTrue(complete.status() == dev.quantumchamber.collapse.CollapseAuthorities.WriteResult.Status.WRITTEN, "X 在 U 的投影是 COMPLETE");
            M7ExploreCorridorGameTests.discovery(server, hooks, List.of(id));
            // 甲（有藥效）走進 U 的投影艙；之後 X 斷電、以創造模式拆除的正式入口拆除。
            var spot = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(frame, 1, 1, 3));
            c.assertTrue(trapped.teleport(u, spot.x, spot.y, spot.z, java.util.Set.of(), 0, 0) && trapped.getServerWorld() == u, "甲站在 U 的投影艙內");
            trapped.setVelocity(Vec3d.ZERO);
            ChamberControllerBlock.refreshState(a, pos);
            var registry = ChamberRegistryState.get(server).registry();
            c.assertTrue(registry.records().get(x) != null && registry.records().get(x).powerState() == ChamberPowerState.OFF, "X 沒有供電，協調到 OFF");
            c.assertTrue(new ChamberLifecycleService(registry).dismantleOrigin(M4CandidateTestAccess.origin(x, pos),
                    () -> ChamberProtectionService.get().authorizedMutation(a, pos, () -> a.removeBlock(pos, false))) && !registry.records().containsKey(x), "拆除 X");
            ChamberControllerBlock.refreshState(u, pos);
            var uController = M5GameTestSupport.controller(u, frame);
            c.assertTrue(uController != null && ChamberSessions.gateway().entryStatus(u, uController) == ChamberSessionGateway.EntryVerdict.DEAD, "拆除 X 之後 U 的投影是 Dead Chamber");
            // 原地重建 Y：放 Controller、扳拉桿供電、協調器登記成新的 UUID（艙內沒有人，不會出發）。拉桿掛在 Controller 上，拆除 X 時失去支撐掉落，重建之後照 NativeEntry 的
            // 建構子重新掛回（關著）再扳；掉落的拉桿物品清掉。
            c.assertTrue(a.setBlockState(pos, ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, frame.outwardFacing())), "原地放 Controller");
            c.setBlockState(f.lever, Blocks.LEVER.getDefaultState().with(net.minecraft.block.LeverBlock.FACE, net.minecraft.block.enums.BlockFace.WALL)
                    .with(net.minecraft.block.LeverBlock.FACING, frame.outwardFacing()));
            for (var drop : a.getEntitiesByClass(net.minecraft.entity.ItemEntity.class, new net.minecraft.util.math.Box(c.getAbsolutePos(f.lever)).expand(3),
                    item -> item.getStack().isOf(net.minecraft.item.Items.LEVER))) drop.discard();
            f.power();
            new dev.quantumchamber.chamber.ChamberPowerCoordinator().refresh(a, pos);
            var y = f.controller().chamberUuid();
            c.assertTrue(y != null && !y.equals(x) && registry.records().containsKey(y) && a.isReceivingRedstonePower(pos), "原地重建成新的艙 Y：" + y);
            // Y 選 EXISTING U：operator 是參與者，由艙外進入。
            var receipt = M5GameTestSupport.existingReceipt(server, M4CandidateTestAccess.origin(y, pos), java.util.Map.of(operator.getUuid(), true), id);
            hooks.add(() -> M5GameTestSupport.cleanupFixtures(server, List.of(receipt.sessionUuid())));
            journal.put(receipt);
            M5GameTestSupport.fixtureFlush(journal, server, label + " Y 的 EXISTING 收據");
            var ySid = receipt.sessionUuid();
            M5GameTestSupport.moveOutside(operator, frame);
            c.waitAndRun(1, front.step(() -> {
                M5GameTestSupport.moveInside(operator, frame);
                M7HomeClosureGameTests.until(c, label + "/y_ready", NEW_UNIVERSE_READY_TICKS, () -> {
                    var record = journal.flushedRecords().get(ySid);
                    return record != null && (record.state() == SessionState.PASSAGE_READY || record.state() == SessionState.SEALED);
                }, front.step(() -> {
                    var record = journal.flushedRecords().get(ySid);
                    var takenX = authorities.projection(x, id).value().orElse(null);
                    var takenY = authorities.projection(y, id).value().orElse(null);
                    c.assertTrue(record.state() == SessionState.PASSAGE_READY && M5GameTestSupport.doorPassable(a, frame), "TAKEOVER_TRIP_NOT_READY：Y 這一趟接管之後開通道：" + record.state());
                    c.assertTrue(takenX != null && takenX.status() == dev.quantumchamber.collapse.ProjectionLedger.Entry.Status.SUPERSEDED
                            && takenX.supersededBy().equals(java.util.Optional.of(y)) && takenY != null
                            && takenY.status() == dev.quantumchamber.collapse.ProjectionLedger.Entry.Status.COMPLETE, "TAKEOVER_LEDGER：(X,U) SUPERSEDED（SupersededBy＝Y）、(Y,U) COMPLETE："
                            + takenX + " " + takenY);
                    c.assertTrue(trapped.isAlive() && trapped.getServerWorld() == u, "TRAPPED_PLAYER：甲在接管期間活著、仍在 U");
                    M5GameTestSupport.standInDoorway(operator, frame, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.INSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
                    c.waitAndRun(1, front.step(() -> {
                        M5GameTestSupport.standInDoorway(operator, frame, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.OUTSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
                        M7HomeClosureGameTests.until(c, label + "/y_crossed", 40, () -> operator.getServerWorld() == u && !journal.flushedRecords().containsKey(ySid)
                                && !journal.records().containsKey(ySid), front.step(() -> {
                            // operator 回到 A 的世界（艙外），A 門由他親手開關一次：清除 Y 這一趟收尾時的 A latch、A 門關著（homeTrip 的前提；A 艙內沒有人，不會出發）。
                            var home = dev.quantumchamber.corridor.CorridorGeometry.position(frame, 3.5, 6, -1.5); // NativeEntry 的 operator 原本的位置（艙外、門上方）
                            c.assertTrue(operator.teleport(a, home.x, home.y, home.z, java.util.Set.of(), 0, 0), "operator 回到 A 的世界");
                            operator.setVelocity(Vec3d.ZERO);
                            if (!plainDoor(a, frame, true)) c.assertTrue(useDoor(a, frame, operator) && plainDoor(a, frame, true), "A_RESET：operator 親手開 A 門");
                            c.assertTrue(useDoor(a, frame, operator) && plainDoor(a, frame, false) && !f.controller().rearmRequiresPlayerClose()
                                    && M7RearmGameTests.sessionsOf(server, y).isEmpty(), "A_RESET：operator 親手關 A 門、清除 latch、不出發");
                            var e = new M7HomeCorridorGameTests.HomeEntry(c, hooks, f, id, u, front.deregister);
                            e.guard(() -> trappedGoesHome(c, e, hooks, label, y));
                        }), front.timeout(label + "/y_crossed"));
                    }));
                }), front.timeout(label + "/y_ready"));
            }));
        });
    }

    /** V15 (1) 的後半：甲在 U（Y 接管之後的投影艙）親手開關門出發，點唯一的 HOME 門，回 U、READY，越過中線回到 Y 的原艙 A。 */
    private static void trappedGoesHome(TestContext c, M7HomeCorridorGameTests.HomeEntry e, M2CorridorGameTests.TestHooks hooks, String label, UUID y) {
        var player = e.player(0);
        var connection = e.f.players.getFirst();
        c.assertTrue(e.chamber.equals(y) && e.entry.chamberUuid().equals(y), "B 是 Y 的投影艙（接管之後）：" + e.entry);
        var releaseBTicking = holdBTicking(e.b, e.frame, e.hooks);
        M7HomeClosureGameTests.until(c, label + "/b_ticking", 200, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
            c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "甲親手開 U 的門");
            M7HomePassageSupport.enableEntry(e.b, e.frame, hooks);
            c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "甲親手關 U 的門");
            var sid = e.requireArming("TRAPPED_NOT_DEPARTED（接管之後甲在 U 親手關門；evaluations=" + entryEvaluations(e.b, e.frame) + "）").sessionUuid();
            e.awaitSuperposition(label, row -> {
                releaseBTicking.run();
                c.assertTrue(row.sessionUuid().equals(sid) && row.chamberUuid().equals(y) && row.entryEndpoint().equals(e.entry) && row.rootAnchor().equals(e.root),
                        "SID／Entry／Root：甲出發的 HOME 列屬於 Y、Entry 是 U、Root 是 Y 的原艙：" + row);
                selectAndReturn(c, e, sid, 0, label, () -> awaitReady(c, e, sid, label, () -> {
                    M7HomeEntryGameTests.hud(c, connection, "READY（跨越之前）");
                    stepAcross(e, 0, () -> {
                        c.assertTrue(M7HomePassageSupport.arrivedAt(e.server, player, e.frame, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.OUTSIDE_MIDLINE),
                                "ARRIVAL_POSE：越過中線之後在 Y 的原艙 A 同 XYZ：" + player.getServerWorld().getRegistryKey().getValue() + " " + player.getPos());
                        var arrived = M7HomeEntryGameTests.hud(c, connection, "到達");
                        c.assertTrue(arrived.titles().equals(List.of("fade 10/70/20", "title " + HOME_ARRIVED)), "ARRIVAL_TITLE_MISSING：到達 A 的人收到 home_arrived：" + arrived);
                        releasedAt(c, e, sid, e.b, label + "/arrived", () -> {
                            var closed = receipt(e.server, sid);
                            c.assertTrue(closed != null && closed.home().closeIntent() instanceof HomeSessionRecord.Close close
                                    && close.reason() == HomeSessionRecord.CloseReason.ALL_CROSSED && closed.home().crossed().equals(List.of(player.getUuid())),
                                    "ALL_CROSSED_RECEIPT：HOME 列以 ALL_CROSSED 收尾：" + brief(closed));
                            e.finish();
                        });
                    });
                }));
            });
        }), e.step(() -> { throw new GameTestException("ENV_B_NOT_TICKING：U 的 Controller chunk 200 tick 內沒有開始 block ticking"); }));
    }

    // ---------------------------------------------------------------- M10 V14：高階投影當 B 端點

    /**
     * M10 V14（spec 6.8）：A 是 7×7×7（正式 {@code attemptArm} 登記、供電），B 是尺寸 11 的投影（以正式的寫入順序留下：checked PENDING（尺寸 11）→ 4 參數寫入器的 FIRST_WRITE →
     * COMPLETE），甲站在 B 艙內。
     * <ul>
     * <li>B 當 HOME 端點：{@code HomeEndpointAuthority.inspectEntry} 回 {@code VALID}，不是 {@code ENTRY_AUTHORITY_INVALID}（P4 的遺留：把比對改回整筆 {@code equals} 時這裡會紅）；</li>
     * <li>甲在 B 親手開關門出發 → 走廊只有一扇 HOME 門 → 點 HOME → 回 B → READY → 越過 B 的門板中線 → 在 A 的本體裡、同 XYZ，收到 {@code home_arrived}；HOME 列移除，收據是
     *     ALL_CROSSED。</li>
     * </ul>
     * 防的風險：回不了家（高階投影被判成無效的端點）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m10_advanced_station_home", tickLimit = 4000)
    public void m7_home_m10_advanced_station_home_windows(TestContext c) {
        advancedStationHome(c, false, "m7_home_m10_advanced_station_home_windows");
    }

    /**
     * M10 V14 的另一案：A 本身是高階艙（NativeEntry 的錨點＋(0,2,0)、補上合金外裝甲、供電之後登記成 ADVANCED；門凹進 2 格，前面是門前通道），B 同上是尺寸 11 的投影。從 B 回家，
     * 到達的位置在 A 的本體裡（門板中線外側 local z=0.3，不在門前通道），HOME 列移除。防的風險：回家落在門前通道或外裝甲裡。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m10_advanced_root_home", tickLimit = 4000)
    public void m7_home_m10_advanced_root_home_windows(TestContext c) {
        advancedStationHome(c, true, "m7_home_m10_advanced_root_home_windows");
    }

    /** V14 兩案共用：建 A（{@code advancedRoot} 時是高階艙）與尺寸 11 的 B，核 B 端點是 VALID，之後甲從 B 回家（{@link #advancedGoesHome}）。 */
    private static void advancedStationHome(TestContext c, boolean advancedRoot, String label) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var f = new M2CorridorGameTests.NativeEntry(c, 1, Direction.NORTH, true, advancedRoot ? ChamberGameTestBuilder.ADVANCED_OFFSET : BlockPos.ORIGIN);
        var front = new Front(c, hooks, f);
        front.guard(() -> {
            var a = c.getWorld();
            var server = f.server;
            M7HomeClosureGameTests.requireCandidateStores(server);
            c.assertTrue(new ChamberActivationService().attemptArm(a, f.controller()).accepted() && f.controller().chamberUuid() != null, "正式 A 登記");
            var frame = new ChamberFrame(f.controller().getPos(), f.controller().getCachedState().get(ChamberControllerBlock.FACING));
            var pos = frame.controllerPos();
            var chamber = f.controller().chamberUuid();
            if (advancedRoot) {
                // 拉桿掛在門前通道 local (3,6,−1)；operator 原本的位置碰到外裝甲 local (3,7,−2)，先移到門前通道裡低一點的地方。
                var spot = ChamberSpaceCoordinates.position(frame, 3.5, 4, -1.5);
                f.operator.player().refreshPositionAndAngles(spot.x, spot.y, spot.z, 0, 0);
                ChamberGameTestBuilder.advancedArmor(a, frame, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
            }
            // B：尺寸 11 的 COMPLETE 投影（正式的寫入順序，與 HomeEntry 造當站的步驟相同，只差尺寸）。
            var id = UniverseId.of(UUID.randomUUID());
            var b = M6ProfileProbePhases.fixtureSource(server, id, "normal");
            hooks.add(M7HomeClosureGameTests.holdChunks(b, frame));
            var authorities = dev.quantumchamber.collapse.CollapseAuthorities.get(server);
            var index = dev.quantumchamber.collapse.ProjectionProtectionIndex.get(server);
            var pending = authorities.writeProjection(new dev.quantumchamber.collapse.ProjectionLedger.Entry(chamber, id, DimensionRole.OVERWORLD, pos, frame.outwardFacing(),
                    dev.quantumchamber.collapse.ProjectionLedger.Entry.Status.PENDING, Optional.empty(), dev.quantumchamber.chamber.ChamberTier.ADVANCED));
            index.confirmed(pending);
            c.assertTrue(dev.quantumchamber.collapse.ProjectionWriter.write(b, frame, dev.quantumchamber.collapse.ProjectionWriter.Mode.FIRST_WRITE,
                    dev.quantumchamber.chamber.ChamberTier.ADVANCED).status() == dev.quantumchamber.collapse.ProjectionWriter.Status.WRITTEN, "B 的高階投影寫入");
            var complete = authorities.writeProjection(pending.entry().orElseThrow().withStatus(dev.quantumchamber.collapse.ProjectionLedger.Entry.Status.COMPLETE));
            index.confirmed(complete);
            c.assertTrue(complete.entry().filter(entry -> entry.status() == dev.quantumchamber.collapse.ProjectionLedger.Entry.Status.COMPLETE
                    && entry.tier() == dev.quantumchamber.chamber.ChamberTier.ADVANCED).isPresent(), "M10_FIXTURE（" + label + "）：B 是尺寸 11 的 COMPLETE：" + complete);
            ((dev.quantumchamber.chamber.ChamberControllerBlockEntity) b.getBlockEntity(pos)).setInstanceKind(ChamberInstanceKind.PROJECTION);
            // V14 第 1 點（P4 遺留）：尺寸 11 的投影當 B 端點，inspectEntry 回 VALID。
            var endpoint = new HomeSessionRecord.EntryEndpoint(chamber, id, b.getRegistryKey().getValue(), DimensionRole.OVERWORLD, pos, frame.outwardFacing(),
                    ChamberInstanceKind.PROJECTION);
            var status = dev.quantumchamber.collapse.HomeEndpointAuthority.inspectEntry(server, endpoint);
            c.assertTrue(status == dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus.VALID,
                    "M10_HOME_ENDPOINT_INVALID（" + label + "）：尺寸 11 的投影當 B 端點，inspectEntry 回 VALID：" + status);
            var player = f.players.getFirst().player();
            var spot = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(frame, 1, 1, 3));
            c.assertTrue(player.teleport(b, spot.x, spot.y, spot.z, java.util.Set.of(), 0, 0) && player.getServerWorld() == b, "甲站在 B 艙內");
            player.setVelocity(Vec3d.ZERO);
            // 甲已離開 A 才扳拉桿供電（比照 HomeEntry 的建構子：參與者先到 B，A 艙內沒有人，不會出發）。A 是這個 tick 才蓋的，Controller 的 load-sync 還沒處理，
            // 拉桿的鄰格更新不會刷新：正式呼叫一次協調器（比照上面的原地重建）。
            f.power();
            new dev.quantumchamber.chamber.ChamberPowerCoordinator().refresh(a, pos);
            var record = ChamberRegistryState.get(server).registry().records().get(chamber);
            var rootTier = advancedRoot ? dev.quantumchamber.chamber.ChamberTier.ADVANCED : dev.quantumchamber.chamber.ChamberTier.STANDARD;
            c.assertTrue(a.isReceivingRedstonePower(pos) && record != null && record.tier() == rootTier && f.record() == null,
                    "M10_FIXTURE（" + label + "）：A 供電、沒有出發，登記等級是 " + rootTier + "：" + record + " origin=" + f.record());
            var e = new M7HomeCorridorGameTests.HomeEntry(c, hooks, f, id, b, front.deregister);
            e.guard(() -> advancedGoesHome(c, e, hooks, label));
        });
    }

    /** V14 的後半：甲在 B（尺寸 11 的投影）親手開關門出發，點唯一的 HOME 門，回 B、READY，越過 B 的門板中線回到 A 的本體裡（比照 {@link #trappedGoesHome}）。 */
    private static void advancedGoesHome(TestContext c, M7HomeCorridorGameTests.HomeEntry e, M2CorridorGameTests.TestHooks hooks, String label) {
        var player = e.player(0);
        var releaseBTicking = holdBTicking(e.b, e.frame, e.hooks);
        M7HomeClosureGameTests.until(c, label + "/b_ticking", 200, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
            c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "甲親手開 B 的門");
            M7HomePassageSupport.enableEntry(e.b, e.frame, hooks);
            // B 的 Controller 是這個 tick 才由寫入器放下的，load-sync 還沒處理：比照 enterB，門開著等一個刷新週期（期間不得出發）再關門。
            M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "B 門開著的一個刷新週期", e::nextTick, () -> {
                if (M7HomeCorridorGameTests.provisionalSid(e.chamber) != null || e.homeRow() != null)
                    throw new GameTestException("ENTRY_STARTED_WHILE_OPEN（" + label + "）：B 門開著時不得出發：row=" + e.homeRow());
            }, () -> advancedDeparts(c, e, hooks, label, releaseBTicking));
        }), e.step(() -> { throw new GameTestException("ENV_B_NOT_TICKING（" + label + "）：B 的 Controller chunk 200 tick 內沒有開始 block ticking"); }));
    }

    /** V14 的後半（續）：甲親手關 B 門出發，點 HOME、回 B、READY、越過中線回到 A 的本體裡。 */
    private static void advancedDeparts(TestContext c, M7HomeCorridorGameTests.HomeEntry e, M2CorridorGameTests.TestHooks hooks, String label, Runnable releaseBTicking) {
        var player = e.player(0);
        var connection = e.f.players.getFirst();
        c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "甲親手關 B 的門");
        var sid = e.requireArming("M10_NOT_DEPARTED（" + label + "：甲在尺寸 11 的 B 親手關門；evaluations=" + entryEvaluations(e.b, e.frame) + "）").sessionUuid();
        e.awaitSuperposition(label, row -> {
            releaseBTicking.run();
            c.assertTrue(row.sessionUuid().equals(sid) && row.chamberUuid().equals(e.chamber) && row.entryEndpoint().equals(e.entry) && row.rootAnchor().equals(e.root),
                    "SID／Entry／Root：甲出發的 HOME 列，Entry 是尺寸 11 的 B、Root 是 A：" + row);
            selectAndReturn(c, e, sid, 0, label, () -> awaitReady(c, e, sid, label, () -> {
                M7HomeEntryGameTests.hud(c, connection, "READY（跨越之前）");
                stepAcross(e, 0, () -> {
                    c.assertTrue(M7HomePassageSupport.arrivedAt(e.server, player, e.frame, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.OUTSIDE_MIDLINE),
                            "ARRIVAL_POSE：越過中線之後在 A 同 XYZ：" + player.getServerWorld().getRegistryKey().getValue() + " " + player.getPos());
                    var body = ChamberGeometry.bounds(e.frame);
                    var at = player.getBlockPos();
                    c.assertTrue(player.getServerWorld() == e.a && body.contains(at),
                            "M10_HOME_OUTSIDE_BODY（" + label + "）：回家的位置在 A 的本體裡（不在門前通道或外裝甲）：" + at + " body=" + body);
                    var arrived = M7HomeEntryGameTests.hud(c, connection, "到達");
                    c.assertTrue(arrived.titles().equals(List.of("fade 10/70/20", "title " + HOME_ARRIVED)), "ARRIVAL_TITLE_MISSING：到達 A 的人收到 home_arrived：" + arrived);
                    releasedAt(c, e, sid, e.b, label + "/arrived", () -> {
                        var closed = receipt(e.server, sid);
                        c.assertTrue(closed != null && closed.home().closeIntent() instanceof HomeSessionRecord.Close close
                                && close.reason() == HomeSessionRecord.CloseReason.ALL_CROSSED && closed.home().crossed().equals(List.of(player.getUuid())),
                                "ALL_CROSSED_RECEIPT：HOME 列以 ALL_CROSSED 收尾：" + brief(closed));
                        e.finish();
                    });
                });
            }));
        });
    }

    /**
     * 設計稿 4.2（plan :783 定案「維持不動」）：選定之後（COLLAPSING，T6 Trip fixture＋B 端點登記）B 斷電：協調器呼叫 returnToEntry 也不寫——列仍選定、不轉 RETURNING、沒有停止，
     * 協調器持續評估，B 比較器 11。再上電、原參與者走出再走進之後，T6 的 B 端續行到 PASSAGE_READY（B 15）；最後以原艙停止收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entrytrip_low_after_selection_keeps_home", tickLimit = 4000)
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
                        // M8 T9 fix2：先生成 B 的鄰近區塊；這裡仍不取測試票。
                        M7HomePassageSupport.generateB(t.b, t.frame);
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

    // ---------------------------------------------------------------- T7-3：生命週期與端到端（設計稿 9.2、11「T7-3」；簡報 task-7-3-brief.md 第 1 節）

    /**
     * T7-3（plan :391＋:577；spec §9.2 :259–:260、§9.3、[R1]～[R4]）：兩人經真實協調器入場、選 HOME 門、回 B、READY 之後：
     * <ol>
     * <li>[R1] A 只斷電：READY 不撤回、不停止，第一位照常跨到 A 的同 XYZ；</li>
     * <li>管理員停用 A：ROOT_DISABLED。回程終局 owner 凍結 CLOSE 的寫出先受控失敗（roll-forward 待確認）：待確認期間艙仍 busy、A 仍受保護（[R3]，即使 A 停用、斷電）、
     *     還沒有收據、沒有新 SID；解除故障、寫出確認之後才收尾移除（unlock only after checkpoint）；</li>
     * <li>[R2] 舊 SID 另以收據保留（ROOT_DISABLED、Crossed 只有已跨者），已跨者留 A、未跨者留 B；收尾之後 A（停用、斷電）解除保護；</li>
     * <li>:577：收尾之後 B latch、B 3：系統把門關上、一個刷新窗口內不出發；A 重新啟用並復電也不是 start（§9.3 :290）；</li>
     * <li>[R4] 未跨者不先出艙、沿用未到期藥效，親手開關一次 → 以新 SID 出發（未選定、cohort 只有他）；舊收據不變；B 斷電返還；</li>
     * <li>藥效過期（測試移除）之後 B 再上電不出發；補喝之後才出發。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entrytrip_root_stop_unlocks", tickLimit = 6000)
    public void root_stop_unlocks_only_after_checkpoint(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 2, hooks, true);
        e.guard(() -> {
            var label = "root_stop_unlocks_only_after_checkpoint";
            var pos = e.frame.controllerPos();
            var crosser = e.player(0);
            var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(e.server).registry());
            hooks.add(() -> lifecycle.setEnabled(e.chamber, true));
            // M8 T9 fix2：第一次出發之前沒有會期，B ticking 由測試票保持到 SUPERPOSITION（之後由來源票接手）。
            var releaseBTicking = holdBTicking(e.b, e.frame, hooks);
            M7HomeClosureGameTests.until(c, label + "/b_ticking", 400, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
                M7HomePassageSupport.enableEntry(e.b, e.frame, hooks);
                ChamberControllerBlock.refreshState(e.b, pos);
                var sid = e.requireArming("DEPARTURE_NOT_ADMITTED（真實協調器）").sessionUuid();
                c.assertTrue(comparator(e.b, e.frame) == 7, "DEPARTURE_NOT_ADMITTED：出發之後 B 7：" + comparator(e.b, e.frame));
                e.awaitSuperposition(label, row -> {
                    releaseBTicking.run();
                    c.assertTrue(row.sessionUuid().equals(sid) && row.participants().size() == 2, "M7_T73_PRECONDITION：兩位參與者以這個 SID 入場：" + row);
                    selectAndReturn(c, e, sid, 0, label, () -> awaitReady(c, e, sid, label, () -> {
                        e.f.power();
                        c.assertTrue(!e.a.isReceivingRedstonePower(pos), "M7_T73_PRECONDITION：A 斷電");
                        e.hold(5, () -> {
                            var now = e.homeRow();
                            if (!M7HomePassageSupport.ready(now, e.journal, sid) || now.home().stopReason().isPresent())
                                throw new GameTestException("ROOT_LOW_STOPPED_TRIP：選定之後 A 只斷電不得撤回 READY 或停止：row=" + now);
                        }, () -> stepAcross(e, 0, () -> {
                            c.assertTrue(M7HomePassageSupport.arrivedAt(e.server, crosser, e.frame, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.OUTSIDE_MIDLINE)
                                    && e.homeRow().home().crossed().equals(List.of(crosser.getUuid())),
                                    "ROOT_LOW_BLOCKED_CROSSING：A 斷電時第一位仍照常跨到 A 的同 XYZ：" + crosser.getPos() + " row=" + e.homeRow());
                            moveLive(e, 0, e.a, OUTSIDE_A, "已跨者走到 A 艙外");
                            rootStop(c, e, sid, label, lifecycle);
                        }));
                    }));
                });
            }), e.timeout(label + "/b_ticking"));
        });
    }

    /** root_stop 的第 2 步：管理員停用 A，凍結 CLOSE 的寫出受控失敗的窗口內維持占用與 A 保護；解除之後收尾移除。 */
    private static void rootStop(TestContext c, M7HomeCorridorGameTests.HomeEntry e, UUID sid, String label, ChamberLifecycleService lifecycle) {
        var pos = e.frame.controllerPos();
        var fault = new M5GameTestSupport.FlushFault(e.server, "T7-3 GameTest 受控：回程結案凍結的 journal 寫出失敗", Integer.MAX_VALUE,
                state -> state.allSessions().get(sid) instanceof HomeSessionRecord h && h.home().closeIntent() instanceof HomeSessionRecord.Close
                        && !Objects.equals(state.allSessions().get(sid), state.allFlushedSessions().get(sid)));
        M5GameTestSupport.installFlushProbe(c, fault, e.hooks);
        e.hooks.add(() -> { fault.disarm(); if (e.journal.rollForwardPending(sid)) e.journal.flush(e.server); });
        c.assertTrue(lifecycle.setEnabled(e.chamber, false), "管理員停用 A");
        M7HomeClosureGameTests.until(c, label + "/close_refused", 60, () -> fault.failures() >= 1, e.step(() -> e.hold(5, () -> {
            var current = e.journal.allSessions().get(sid);
            if (!(current instanceof HomeSessionRecord h && h.home().closeIntent() instanceof HomeSessionRecord.Close) || !e.journal.rollForwardPending(sid))
                throw new GameTestException("M7_T73_PRECONDITION：CLOSE 的凍結寫出待確認：current=" + current + " pending=" + e.journal.rollForwardPending(sid));
            boolean busy = gate().globalChamberBusy(e.server, e.chamber), protectedRoot = !ChamberProtectionService.get().mayMutate(e.a, pos);
            var sessions = M7RearmGameTests.sessionsOf(e.server, e.chamber);
            if (!busy || !protectedRoot || receipt(e.server, sid) != null || M7HomeCorridorGameTests.provisionalSid(e.chamber) != null || !sessions.equals(List.of(sid)))
                throw new GameTestException("UNLOCKED_BEFORE_CHECKPOINT：CLOSE checked、B 門 checkpoint、收據與移除完成之前必須維持占用與 A 保護、沒有收據也沒有新 SID：busy=" + busy
                        + " protected=" + protectedRoot + " receipt=" + receipt(e.server, sid) + " provisional=" + M7HomeCorridorGameTests.provisionalSid(e.chamber)
                        + " sessions=" + sessions + " sid=" + sid);
        }, () -> {
            fault.disarm();
            e.journal.flush(e.server);
            c.assertTrue(!e.journal.rollForwardPending(sid), "M7_T73_PRECONDITION：解除故障之後 CLOSE 的凍結已 checked");
            e.awaitReleased(sid, label + "/closed", null, () -> afterRootStop(c, e, sid, label, lifecycle));
        })), e.step(() -> { throw new GameTestException("M7_T73_PRECONDITION：A 停用之後回程終局 owner 沒有凍結 CLOSE（寫出沒有受控失敗）：row=" + e.journal.allSessions().get(sid)); }));
    }

    /** root_stop 的第 3～5 步：收尾之後的分留、收據、解除保護、B latch 與 A 修復都不是 start，未跨者親手開關一次才以新 SID 出發。 */
    private static void afterRootStop(TestContext c, M7HomeCorridorGameTests.HomeEntry e, UUID sid, String label, ChamberLifecycleService lifecycle) {
        var pos = e.frame.controllerPos();
        var crosser = e.player(0);
        var stayer = e.player(1);
        var old = receipt(e.server, sid);
        c.assertTrue(old != null && old.home().closeIntent() instanceof HomeSessionRecord.Close close && close.reason() == HomeSessionRecord.CloseReason.ROOT_DISABLED
                && old.home().crossed().equals(List.of(crosser.getUuid())), "ROOT_STOP_RECEIPT：舊 SID 另以收據保留（ROOT_DISABLED、Crossed 只有已跨者）：" + old);
        c.assertTrue(crosser.getServerWorld() == e.a && e.inB(stayer), "ROOT_STOP_SPLIT：已跨者留在 A、未跨者留在 B：crosser=" + crosser.getServerWorld().getRegistryKey().getValue()
                + " stayer=" + stayer.getServerWorld().getRegistryKey().getValue());
        ChamberControllerBlock.refreshState(e.a, pos);
        c.assertTrue(ChamberProtectionService.get().mayMutate(e.a, pos.down(3)), "ROOT_LOCKED_AFTER_CHECKPOINT：收尾 checked 之後（A 停用、斷電）A 解除保護");
        c.assertTrue(e.bController.rearmRequiresPlayerClose(), "B_LATCH_MISSING：原艙停止收尾之後 B latch（v1.6 A，所有 CloseReason）");
        // 收尾以 DoorGoal OPEN 留下一般開門；系統把門關上，B 除了 latch 都符合出發條件。
        if (!plainDoor(e.b, e.frame, false))
            c.assertTrue(new ChamberDoorService().applyTarget(e.b, e.frame, ChamberDoorService.DoorState.CLOSED).succeeded(), "系統把 B 門關上");
        var noStart = noNewSid(e.server, e.chamber, "原艙停止收尾之後");
        // T7-4 fix2：收尾已釋放 B 的來源票；之後各窗口（含藥效過期之後）的 B ticking 由測試自己的票保持到本案收尾（hooks 釋放）。
        holdBTicking(e.b, e.frame, e.hooks);
        whenBTicking(c, e.b, e.frame, label + "/b_ticking_closed", noStart, e::step, () -> M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "原艙停止收尾之後", e::nextTick, noStart, () -> {
            c.assertTrue(comparator(e.b, e.frame) == 3, "B_NOT_IDLE_AFTER_CLOSURE：收尾之後 B 3：" + comparator(e.b, e.frame));
            c.assertTrue(lifecycle.setEnabled(e.chamber, true), "管理員重新啟用 A");
            e.f.power();
            c.assertTrue(e.a.isReceivingRedstonePower(pos), "M7_T73_PRECONDITION：A 復電");
            ChamberControllerBlock.refreshState(e.a, pos);
            var repaired = noNewSid(e.server, e.chamber, "A 重新啟用並復電之後");
            repaired.run();
            M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "A 重新啟用並復電之後", e::nextTick, repaired, () -> {
                c.assertTrue(comparator(e.b, e.frame) == 3 && stayer.hasStatusEffect(ModEffects.QUANTUM_STATE), "M7_T73_PRECONDITION：B 3、未跨者的藥效還沒到期");
                c.assertTrue(useDoor(e.b, e.frame, stayer) && plainDoor(e.b, e.frame, true), "未跨者親手開 B 門（不先出艙）");
                c.assertTrue(useDoor(e.b, e.frame, stayer) && plainDoor(e.b, e.frame, false), "未跨者親手關 B 門");
                var next = e.requireArming("RECLOSE_NOT_STARTED（親手開關一次之後）").sessionUuid();
                c.assertTrue(!next.equals(sid) && comparator(e.b, e.frame) == 7, "RECLOSE_NOT_STARTED：親手開關一次之後以新 SID 出發：next=" + next
                        + " comparator=" + comparator(e.b, e.frame));
                e.awaitSuperposition(label + "/new", row -> {
                    c.assertTrue(row.sessionUuid().equals(next) && row.home().selection() instanceof HomeSessionRecord.Unselected
                                    && row.participants().stream().map(SessionRecoveryRecord.Participant::playerUuid).toList().equals(List.of(stayer.getUuid())),
                            "NEW_SID_NOT_FRESH：新 SID 未選定、cohort 只有仍在 B 的未跨者（沿用未到期藥效）：" + row);
                    c.assertTrue(old.equals(receipt(e.server, sid)), "OLD_RECEIPT_CHANGED：舊 SID 的收據不得修改");
                    M7HomePassageSupport.power(e.b, e.frame, false);
                    e.awaitReleased(next, label + "/new_returned", null, () -> expiredEffect(c, e, label, sid, old));
                });
            });
        }));
    }

    /** root_stop 的第 6 步：藥效過期（測試移除）之後 B 再上電不出發；補喝之後才開始。 */
    private static void expiredEffect(TestContext c, M7HomeCorridorGameTests.HomeEntry e, String label, UUID sid, HomeSessionRecord old) {
        var stayer = e.player(1);
        c.assertTrue(e.inB(stayer), "NOT_BACK_IN_B：新 SID 取消之後回到 exact B");
        stayer.removeStatusEffect(ModEffects.QUANTUM_STATE);
        M7HomePassageSupport.power(e.b, e.frame, true);
        var noStart = noNewSid(e.server, e.chamber, "藥效過期之後");
        noStart.run();
        // T7-4 fix2：未跨者剛由新 SID 的取消送回 B；B ticking 仍由 afterRootStop 取得的測試票保持（本案收尾才釋放），不靠它的原版 PLAYER ticket。
        whenBTicking(c, e.b, e.frame, label + "/b_ticking_expired", noStart, e::step, () -> M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "藥效過期之後", e::nextTick, noStart, () -> {
            stayer.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1_000_000));
            M7HomeClosureGameTests.until(c, label + "/refilled", 60, () -> e.homeRow() != null, e.step(() -> {
                var refilled = e.requireArming("補喝之後").sessionUuid();
                c.assertTrue(comparator(e.b, e.frame) == 7, "補喝之後出發（7）：" + comparator(e.b, e.frame));
                e.lowCancel(refilled, label + "/refilled", () -> {
                    c.assertTrue(old.equals(receipt(e.server, sid)), "OLD_RECEIPT_CHANGED：舊 SID 的收據不得修改");
                    e.finish();
                });
            }), e.step(() -> { throw new GameTestException("REFILL_NOT_STARTED：補喝之後 60 tick 內沒有出發：comparator=" + comparator(e.b, e.frame)); }));
        }));
    }

    /**
     * T7-3（plan :393 前半；spec §10 :312）：
     * <ol>
     * <li>B 的 ARMING（同 SID 的 session guard 被占，入場不推進）遇到 {@code /reload}：列與 runtime 都不變、沒有 A 的票；之後一個刷新窗口內不另開 SID、B 仍 7；</li>
     * <li>放開之後照常入場；SUPERPOSITION 遇到 {@code /reload}：列與 runtime 都不變、B 仍 11；之後 B 斷電返還；</li>
     * <li>玩家親手開關一次門 → B 端照常以新 SID 出發，B 斷電返還；</li>
     * <li>A 端：{@code /reload} 之後 A 的舊探索照常以真實門控制開新 session，A 斷電返還。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entrytrip_reload_independently", tickLimit = 4000)
    public void formal_a_and_b_reload_independently(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var label = "formal_a_and_b_reload_independently";
            var pos = e.frame.controllerPos();
            // T7-4 fix2b：B ticking 由測試票保持到 SUPERPOSITION（之後由來源票接手）。
            var releaseBTicking = holdBTicking(e.b, e.frame, hooks);
            M7HomeClosureGameTests.until(c, label + "/b_ticking", 400, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
                M7HomePassageSupport.enableEntry(e.b, e.frame, hooks);
                ChamberControllerBlock.refreshState(e.b, pos);
                var arming = e.requireArming("DEPARTURE_NOT_ADMITTED（真實協調器）");
                var first = arming.sessionUuid();
                var held = e.occupySessionGuard(first);
                Runnable kept = () -> {
                    if (!arming.equals(e.homeRow()) || !M7RearmGameTests.sessionsOf(e.server, e.chamber).equals(List.of(first))
                            || !"HomeRuntime".equals(M7HomeCorridorGameTests.ownerType(e.chamber)) || M7HomePassageSupport.rootTickets(e.server, first) != 0 || comparator(e.b, e.frame) != 7)
                        throw new GameTestException("RELOAD_DROPPED_ARMING：/reload 不動已 checked 的 ARMING 列與它的 runtime、不另開 SID、B 7：row=" + e.homeRow()
                                + " sessions=" + M7RearmGameTests.sessionsOf(e.server, e.chamber) + " owner=" + M7HomeCorridorGameTests.ownerType(e.chamber) + " comparator=" + comparator(e.b, e.frame));
                };
                M7HomePassageSupport.reload(e.server);
                kept.run();
                M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "ARMING 中 /reload 之後", e::nextTick, kept, () -> {
                    held.run();
                    e.awaitSuperposition(label, row -> {
                        releaseBTicking.run();
                        c.assertTrue(row.sessionUuid().equals(first), "入場的是原本的 SID：" + row.sessionUuid());
                        M7HomePassageSupport.reload(e.server);
                        e.nextTick(() -> {
                            var now = e.homeRow();
                            var owner = M7HomeCorridorGameTests.ownerType(e.chamber);
                            c.assertTrue(row.equals(now) && "HomeRuntime".equals(owner) && e.superpositionReady(),
                                    "RELOAD_DROPPED_CHECKED_HOME：/reload 不動已 checked 的 HOME 列與它的 runtime：before=" + row + " after=" + now + " owner=" + owner);
                            M7HomeClosureGameTests.until(c, label + "/eleven", 45, () -> comparator(e.b, e.frame) == 11,
                                    e.step(() -> e.lowCancel(first, label + "/b_returned", () -> reloadedB(c, e, label, first))),
                                    e.step(() -> { throw new GameTestException("ENTRY_COMPARATOR：/reload 之後 SUPERPOSITION 仍是 B 11：" + comparator(e.b, e.frame)); }));
                        });
                    });
                });
            }), e.timeout(label + "/b_ticking"));
        });
    }

    /** reload 案的 B 端再出發：玩家親手開門、B 復電（門開著不出發）、親手關門 → 新 SID；B 斷電返還之後接 {@link #reloadA}。 */
    private static void reloadedB(TestContext c, M7HomeCorridorGameTests.HomeEntry e, String label, UUID first) {
        var player = e.player(0);
        c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "玩家親手開 B 門");
        M7HomePassageSupport.power(e.b, e.frame, true);
        c.assertTrue(M7RearmGameTests.sessionsOf(e.server, e.chamber).isEmpty(), "B 門開著時復電不出發");
        c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "玩家親手關 B 門");
        var second = e.requireArming("B_RELOAD_NO_NEW_SESSION（/reload 之後玩家重新開關門）").sessionUuid();
        c.assertTrue(!second.equals(first) && comparator(e.b, e.frame) == 7, "B_RELOAD_NO_NEW_SESSION：/reload 之後 B 端照常以新 SID 出發、7：" + second);
        e.lowCancel(second, label + "/b_second", () -> reloadA(c, e, label));
    }

    /** reload 案的 A 端：{@code /reload} 之後 A 的舊探索照常以真實門控制入場，A 斷電返還。 */
    private static void reloadA(TestContext c, M7HomeCorridorGameTests.HomeEntry e, String label) {
        var player = e.player(0);
        c.assertTrue(e.inB(player), "NOT_BACK_IN_B：B 斷電返還之後回到 exact B");
        moveLive(e, 0, e.a, INSIDE_B, "參與者原生移動到 A 艙內");
        M7HomePassageSupport.reload(e.server);
        c.assertTrue(useDoor(e.a, e.frame, player) && plainDoor(e.a, e.frame, true), "玩家親手開 A 門");
        e.nextTick(() -> {
            c.assertTrue(M7RearmGameTests.sessionsOf(e.server, e.chamber).isEmpty(), "A 門開著時不出發");
            c.assertTrue(useDoor(e.a, e.frame, player) && plainDoor(e.a, e.frame, false), "玩家親手關 A 門");
            var legacy = e.f.record();
            c.assertTrue(legacy != null && comparator(e.a, e.frame) == 7, "A_RELOAD_NO_NEW_SESSION：/reload 之後 A 的舊探索照常開新 session（READY 7、legacy 列）：comparator="
                    + comparator(e.a, e.frame) + " record=" + legacy);
            M7HomeClosureGameTests.until(c, label + "/a_entered", 600, e.f::activeReady, e.step(() -> {
                e.f.power();
                M7HomeClosureGameTests.until(c, label + "/a_returned", 600, () -> !gate().globalChamberBusy(e.server, e.chamber) && inA(e, player), e.step(e::finish),
                        e.timeout(label + "/a_returned"));
            }), e.timeout(label + "/a_entered"));
        });
    }

    /**
     * T7-3（plan :385 末句；spec §9.3 :290、§10 :309；設計稿 9.2）：一趟真入口（T6 Trip fixture＋B 端點登記）的 READY 由參與者親手關 B 門收尾（PARTICIPANT_CLOSED）之後，
     * 收據存在、B latch、門關、原玩家仍在 B 艙內有未到期藥效、B 有電。下列都不是 start，各自的刷新窗口內都沒有新 SID：
     * <ol>
     * <li>收尾之後（收據本身、原玩家仍在 B、未到期藥效），三個刷新窗口；</li>
     * <li>A 停用再啟用（A 復啟）；</li>
     * <li>原玩家斷線再 JOIN（真 JOIN callback；仍在 B、藥效仍在）；</li>
     * <li>B 的 Controller chunk 完全卸載再載入（load-sync；latch 從 NBT 讀回），玩家移回，三個刷新窗口。</li>
     * </ol>
     * 之後玩家親手開關一次 → 以新 SID 出發，B 斷電取消收尾。真正的停服／開服（含設計稿第 5 節 M-8 的子情境）需要跨 JVM，不在本 GameTest（見 T7-3 報告）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entrytrip_join_startup_never_start", tickLimit = 4000)
    public void entry_join_startup_and_stop_never_start_new_sid(TestContext c) {
        var t = new M7HomePassageSupport.Trip(c, 1, Direction.NORTH, BlockPos.ORIGIN, 135, false);
        t.guard(() -> {
            var label = "entry_join_startup_and_stop_never_start_new_sid";
            var pos = t.frame.controllerPos();
            M7HomePassageSupport.enableEntry(t.b, t.frame, t.hooks);
            t.enterFromOutside(List.of(0), () -> t.awaitPassage(label, () -> {
                var sid = t.sid;
                c.assertTrue(useDoor(t.b, t.frame, t.player(0)), "參與者親手關 B 門（PARTICIPANT_CLOSED）");
                M7HomeClosureGameTests.until(c, label + "/removed", 300, () -> t.row() == null && !t.journal.allSessions().containsKey(sid), t.step(() -> {
                    var receipt = t.receipt();
                    c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof HomeSessionRecord.Close close
                            && close.reason() == HomeSessionRecord.CloseReason.PARTICIPANT_CLOSED, "M7_T73_PRECONDITION：收尾之後收據存在（PARTICIPANT_CLOSED）：" + receipt);
                    var player = t.player(0);
                    c.assertTrue(latched(t) && plainDoor(t.b, t.frame, false) && inChamber(t, player) && player.hasStatusEffect(ModEffects.QUANTUM_STATE)
                            && t.b.isReceivingRedstonePower(pos), "M7_T73_PRECONDITION：收尾之後 B latch、門關、原玩家仍在 B 艙內有未到期藥效、B 有電：door=" + M7HomePassageSupport.door(t.b, t.frame));
                    var window = "收尾之後（收據存在、原玩家仍在 B、藥效未到期）";
                    var afterClose = noNewSid(t.server, t.chamber, window);
                    // T7-4 fix2：收尾之後 B ticking 由測試票保持；load-sync 要讓 B 完全卸載，所以 loadSync 一開始先放掉這張票。
                    var releaseBTicking = holdBTicking(t.b, t.frame, t.hooks);
                    whenBTicking(c, t.b, t.frame, label + "/b_ticking_closed", afterClose, t::step, () -> M7HomePassageSupport.entryWindow(c, t.b, t.frame, 61, 3, 200, window, t::nextTick, afterClose, () -> {
                        c.assertTrue(comparator(t.b, t.frame) == 3 && receipt.equals(t.receipt()), "B_NOT_IDLE_AFTER_CLOSURE：收尾之後 B 3、收據不變：" + comparator(t.b, t.frame));
                        var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(t.server).registry());
                        t.hooks.add(() -> lifecycle.setEnabled(t.chamber, true));
                        c.assertTrue(lifecycle.setEnabled(t.chamber, false), "管理員停用 A");
                        ChamberControllerBlock.refreshState(c.getWorld(), pos);
                        c.assertTrue(lifecycle.setEnabled(t.chamber, true), "管理員重新啟用 A（A 復啟）");
                        ChamberControllerBlock.refreshState(c.getWorld(), pos);
                        var afterRoot = noNewSid(t.server, t.chamber, "A 停用再啟用之後");
                        afterRoot.run();
                        M7HomePassageSupport.entryWindow(c, t.b, t.frame, 21, 1, 100, "A 停用再啟用之後", t::nextTick, afterRoot, () -> join(c, t, label, releaseBTicking));
                    }));
                }), t.step(() -> { throw new GameTestException("CLOSE_NOT_REMOVED：參與者關門之後沒有收尾移除：row=" + t.journal.allSessions().get(sid)); }));
            }));
        });
    }

    /** JOIN 案的第 3 步：原玩家斷線再以同一個 profile 真 JOIN（原生 playerdata 讓他回到 B）。{@code releaseBTicking} 是收尾之後取得的測試票（交給 {@link #loadSync} 放掉）。 */
    private static void join(TestContext c, M7HomePassageSupport.Trip t, String label, Runnable releaseBTicking) {
        var old = t.connection(0);
        var profile = old.player().getGameProfile();
        old.disconnect();
        t.hooks.add(old::close);
        var rejoined = new ConnectedGameTestPlayer(c.getWorld(), profile);
        t.f.players.set(0, rejoined);
        try { rejoined.confirmTeleport(); }
        catch (IllegalStateException none) { /* 沒有待確認的原生傳送封包 */ }
        var player = rejoined.player();
        c.assertTrue(M7HomePassageSupport.inWorld(player, t.b) && player.hasStatusEffect(ModEffects.QUANTUM_STATE),
                "M7_T73_PRECONDITION：重新登入之後原玩家仍在 B、藥效未到期：world=" + player.getServerWorld().getRegistryKey().getValue());
        var afterJoin = noNewSid(t.server, t.chamber, "原玩家 JOIN 之後");
        afterJoin.run();
        M7HomePassageSupport.entryWindow(c, t.b, t.frame, 21, 1, 100, "原玩家 JOIN 之後", t::nextTick, afterJoin, () -> loadSync(c, t, label, releaseBTicking));
    }

    /** JOIN 案的第 4 步：B 的 Controller chunk 完全卸載再載入（load-sync），latch 從 NBT 讀回；之後親手開關一次才出發。 */
    private static void loadSync(TestContext c, M7HomePassageSupport.Trip t, String label, Runnable releaseBTicking) {
        var pos = t.frame.controllerPos();
        var oldController = M7HomeEntryGameTests.controller(t.b, t.frame);
        t.move(0, c.getWorld(), Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(t.frame, 3, 1, 0).offset(t.frame.outwardFacing(), 2)), "原玩家移出 B（到 A 艙外）");
        releaseBTicking.run();
        ((Runnable) M4CandidateTestAccess.get(t, "release")).run();
        M4CandidateTestAccess.set(t, "release", (Runnable) () -> { });
        var chunk = new ChunkPos(pos);
        // 真的卸載：WorldChunk 不在，而且 chunk holder 已移出現行與待卸載集合（存檔完成）；holder 還在時重新取票會沿用同一個 block entity，不是從 NBT 讀回。
        var manager = (dev.quantumchamber.gametest.mixin.ServerChunkLoadingManagerTestAccessor) t.b.getChunkManager().chunkLoadingManager;
        M7HomeClosureGameTests.until(c, label + "/b_unloaded", 300, () -> t.b.getChunkManager().getWorldChunk(chunk.x, chunk.z) == null
                && !manager.quantumchamberTest$currentChunkHolders().containsKey(chunk.toLong()) && !manager.quantumchamberTest$chunksToUnload().containsKey(chunk.toLong()), t.step(() -> {
            M4CandidateTestAccess.set(t, "release", M7HomeClosureGameTests.holdChunks(t.b, t.frame));
            var reloaded = M7HomeEntryGameTests.controller(t.b, t.frame);
            c.assertTrue(reloaded != null && reloaded != oldController && reloaded.rearmRequiresPlayerClose(), "LATCH_NOT_PERSISTED：B 的 Controller 重新載入之後從 NBT 讀回 latch：" + reloaded);
            t.moveInside(0, t.b, "原玩家移回 B 艙內");
            var window = "B 重新載入（load-sync）之後";
            var afterLoad = noNewSid(t.server, t.chamber, window);
            // T7-4 fix2：重新載入（latch 已從 NBT 讀回）之後再取測試票保持 B ticking，不靠玩家移回 B 之後才非同步套上的原版 PLAYER ticket；本案收尾時 hooks 釋放。
            holdBTicking(t.b, t.frame, t.hooks);
            M7HomeClosureGameTests.until(c, label + "/b_ticking", 400, () -> { afterLoad.run(); return M7HomePassageSupport.entryTicking(t.b, t.frame); }, t.step(() ->
                    M7HomePassageSupport.entryWindow(c, t.b, t.frame, 61, 3, 250, window, t::nextTick, afterLoad, () -> {
                        c.assertTrue(comparator(t.b, t.frame) == 3, "B 重新載入之後 B 3：" + comparator(t.b, t.frame));
                        var player = t.player(0);
                        // 投影艙電路 spec 第 4 節：出發時 A 要有電（Trip 的 A 起初沒電）。
                        t.f.power();
                        c.assertTrue(useDoor(t.b, t.frame, player) && plainDoor(t.b, t.frame, true), "原玩家親手開 B 門");
                        c.assertTrue(useDoor(t.b, t.frame, player) && plainDoor(t.b, t.frame, false), "原玩家親手關 B 門");
                        var next = M7HomeCorridorGameTests.requireArming(c, t.server, t.chamber, "RECLOSE_NOT_STARTED（親手開關一次之後）").sessionUuid();
                        t.settleOnFailure();
                        c.assertTrue(!latched(t) && comparator(t.b, t.frame) == 7, "RECLOSE_NOT_STARTED：親手開關一次之後解鎖、以新 SID 出發、7：" + comparator(t.b, t.frame));
                        M7HomeCorridorGameTests.lowCancel(c, t.b, t.frame, t.chamber, next, label, t::step, t::finish);
                    })), t.step(() -> { throw new GameTestException("ENV_B_NOT_TICKING：玩家移回 B 之後 400 tick 內 B 的 Controller chunk 沒有開始 block ticking"); }));
        }), t.step(() -> { throw new GameTestException("ENV_B_NOT_UNLOADED：放掉測試票、玩家移出之後 300 tick 內 B 的 Controller chunk 沒有完全卸載（holder 仍在）"); }));
    }

    /**
     * formal 的全程（T7-3；plan :389 的 GameTest 部分、:577）：SUPERPOSITION（B 11、A 11）之後走廊實例只有一扇 HOME 門，參與者真互動點門 → 選定、COLLAPSING、返還引擎送回
     * exact B → READY（B 15、A 11、passable 量子膜）→ 越過中線到 A 的同 XYZ（到達 title、沒有 actionbar、A latch）→ ALL_CROSSED 收尾：收據、不再 busy、已抵達者不收到
     * 通道關閉、A 的方塊／門／容器不變（快照之前封住快照底層，見 {@code sealSnapshotFloor}）。之後 {@link #homeReentry}。
     */
    private static void homeTrip(TestContext c, M7HomeCorridorGameTests.HomeEntry e, String label, UUID sid, UUID homeSid, ServerWorld station,
            java.util.Map<UUID, String> originsBefore) {
        var player = e.player(0);
        var connection = e.f.players.getFirst();
        returnedTo(c, e, homeSid, station, label, () -> readyAt(c, e, homeSid, station, label, () -> {
            M7HomePassageSupport.sealSnapshotFloor(e.a, e.frame);
            var rootBefore = M7HomePassageSupport.chamberSnapshot(e.a, e.frame);
            c.assertTrue(plainDoor(e.a, e.frame, false) && !e.f.controller().rearmRequiresPlayerClose(), "M7_T73_PRECONDITION：跨越之前 A 門關著、A 沒有 latch");
            requireForecasts(c, M7HomeEntryGameTests.hud(c, connection, "READY（跨越之前）"), 0, "從 C 回家");
            stepAcross(e, 0, () -> {
                c.assertTrue(M7HomePassageSupport.arrivedAt(e.server, player, e.frame, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.OUTSIDE_MIDLINE),
                        "ARRIVAL_POSE：越過中線之後在 A 的同 XYZ：" + player.getServerWorld().getRegistryKey().getValue() + " " + player.getPos() + " row=" + e.homeRow());
                var arrived = M7HomeEntryGameTests.hud(c, connection, "到達");
                c.assertTrue(arrived.titles().equals(List.of("fade 10/70/20", "title " + HOME_ARRIVED)) && arrived.overlays().isEmpty(),
                        "ARRIVAL_TITLE_MISSING：到達 A 的人收到 title（淡入 10、停留 70、淡出 20，再 title）、沒有 actionbar：" + arrived);
                c.assertTrue(e.f.controller().rearmRequiresPlayerClose(), "ARRIVAL_A_NOT_LATCHED：對 A 發起跨越時設定 A 的 latch（v1.6 A 事件 3）");
                moveLive(e, 0, e.a, INSIDE_B, "到達者移到 A 艙內（有藥效、A 供電、門關著）");
                releasedAt(c, e, homeSid, station, label + "/arrived", () -> {
                    var receipt = receipt(e.server, homeSid);
                    var cController = M7HomeEntryGameTests.controller(station, e.frame);
                    c.assertTrue(receipt != null && receipt.explore().isEmpty() && cController != null && cController.rearmRequiresPlayerClose(),
                            "HOME_RECEIPT_RV2：HOME 列的收據是 RecordVersion 2（沒有 Explore）、C latch：" + brief(receipt));
                    c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof HomeSessionRecord.Close close && close.reason() == HomeSessionRecord.CloseReason.ALL_CROSSED
                            && receipt.home().crossed().equals(List.of(player.getUuid())), "ALL_CROSSED_RECEIPT：全員跨過之後以 ALL_CROSSED 收尾、收據記下 Crossed：" + receipt);
                    var closed = M7HomeEntryGameTests.hud(c, connection, "收尾（已到 A）");
                    c.assertTrue(!closed.overlays().contains(PASSAGE_CLOSED) && closed.titles().isEmpty(), "CLOSED_NOTICE_TO_ARRIVED：已抵達者不收到通道關閉：" + closed);
                    var rootNow = M7HomePassageSupport.chamberSnapshot(e.a, e.frame);
                    c.assertTrue(rootBefore.equals(rootNow), "ARRIVAL_WROTE_ROOT：A 的方塊、門與容器不變（latch 欄不計）：diff=" + M7HomePassageSupport.snapshotDiff(rootBefore, rootNow, e.frame));
                    c.assertTrue(M7RearmGameTests.sessionsOf(e.server, e.chamber).isEmpty(), "A_STARTED_AFTER_ARRIVAL：到達者在 A 艙內（A 供電、門關、有藥效）不得自動出發");
                    homeReentry(c, e, label, sid, originsBefore);
                });
            });
        }));
    }

    /**
     * M8 T14 的 B→C 段（V11）：SUPERPOSITION（B 11）之後 P1 走到最近一扇 NEW 一般門前點它 → 返還回 B → READY（B passable、B 15）→ 跨過 B 門板中線到 C（同 XYZ、
     * 淡入＋{@code m5.arrived_new}、沒有 actionbar）→ 一般門列以 ALL_CROSSED 收尾（收據 RecordVersion 3、恰一筆 ledger、B latch），之後接 {@link #departC}。
     * 等待寫法比照既有步驟：返還 900（{@link #selectAndReturn}）、比較器 45（{@link #awaitReady}）、收尾 600（{@code awaitReleased}，當站是 B）。返還之後到 READY 要
     * RESOLVE（物化 NEW 宇宙 C）與 PREPARE（預載、寫投影），對照的是同一案正式 M5 A→B 段的 NEW 宇宙準備（{@link #NEW_UNIVERSE_READY_TICKS}），不是 HOME 列 READY 的 200
     * （T14 修正輪 2：CI 48288228279 以 200 逾時，當時 C 的 PREPARE 仍在預載；同一 run 的 M5 段 NEW 準備用了 215 tick）。
     */
    private static void generalLeg(TestContext c, M7HomeCorridorGameTests.HomeEntry e, String label, UUID sid, java.util.Map<UUID, String> originsBefore) {
        var player = e.player(0);
        var connection = e.f.players.getFirst();
        var door = M7ExploreCorridorGameTests.approach(e, sid, 0, QuantumCandidate.New.class);
        var result = M7HomeSelectGameTests.click(e, player, e.doorCell(e.pages.currentMappings(sid).instances().getFirst(), door, 2, 3));
        c.assertTrue(result == ActionResult.SUCCESS, "GENERAL_NOT_ACCEPTED：B 出發的走廊點 NEW 一般門受理：click=" + result);
        var passable = ChamberDoorService.DoorState.passable(e.frame.outwardFacing());
        M7HomeClosureGameTests.until(c, label + "/general_returned", 900, () -> M7HomePassageSupport.cleanedCollapsing(e.homeRow(), e.journal, e.pages, sid), e.step(() -> {
            var row = e.homeRow();
            c.assertTrue(row.selected() && !row.homeSelected() && row.explore().orElseThrow().candidateLedger().size() == 1
                    && row.explore().orElseThrow().candidateLedger().getFirst().candidate() instanceof QuantumCandidate.New && e.inB(player),
                    "GENERAL_NOT_RETURNED_TO_B：選定 NEW 一般門、COLLAPSING 之後由返還引擎送回 exact B：" + brief(row));
            var chosen = (QuantumCandidate.New) row.explore().orElseThrow().candidateLedger().getFirst().candidate();
            var cUniverse = UniverseAllocationLedger.deriveUniverseId(chosen.intent().allocationToken());
            M7HomeClosureGameTests.until(c, label + "/general_ready", NEW_UNIVERSE_READY_TICKS, () -> M7HomePassageSupport.ready(e.homeRow(), e.journal, sid)
                    && M7HomePassageSupport.doorIs(e.b, e.frame, passable), e.step(() -> M7HomeClosureGameTests.until(c, label + "/general_ready_comparator", 45,
                    () -> comparator(e.b, e.frame) == 15, e.step(() -> {
                requireForecasts(c, M7HomeEntryGameTests.hud(c, connection, "READY（B→C 跨越之前）"), 1, "從投影艙 B 走一般門前往 C");
                stepAcross(e, 0, () -> {
                    var station = UniverseLifecycleService.resolveActive(e.server, cUniverse).orElse(null);
                    c.assertTrue(station != null && player.getServerWorld() == station, "ARRIVED_C：越過 B 門板中線之後在 C：" + player.getServerWorld().getRegistryKey().getValue());
                    var arrived = M7HomeEntryGameTests.hud(c, connection, "到達 C");
                    c.assertTrue(arrived.titles().equals(List.of("fade 10/70/20", "title " + ARRIVED_NEW)) && arrived.overlays().isEmpty(),
                            "ARRIVED_C_TITLE：到達 C 收到淡入＋m5.arrived_new、沒有 actionbar：" + arrived);
                    e.awaitReleased(sid, label + "/general_closed", null, () -> {
                        var receipt = receipt(e.server, sid);
                        c.assertTrue(receipt != null && receipt.explore().isPresent() && receipt.explore().orElseThrow().candidateLedger().size() == 1
                                && receipt.home().closeIntent() instanceof HomeSessionRecord.Close close && close.reason() == HomeSessionRecord.CloseReason.ALL_CROSSED
                                && receipt.home().crossed().equals(List.of(player.getUuid())), "GENERAL_RECEIPT：一般門列以 ALL_CROSSED 收尾、收據 RecordVersion 3、一筆 ledger：" + brief(receipt));
                        c.assertTrue(e.bController.rearmRequiresPlayerClose(), "GENERAL_B_LATCH：一般門列收尾之後 B latch（spec 5.4）");
                        departC(c, e, label, sid, cUniverse, station, originsBefore);
                    });
                });
            }), e.step(() -> { throw new GameTestException("GENERAL_READY_COMPARATOR：READY 時 B 15：B=" + comparator(e.b, e.frame)); }))),
                    e.step(() -> { throw new GameTestException("GENERAL_READY_NOT_REACHED：返還之後沒有 READY 或 passable：row=" + brief(e.homeRow())); }));
        }), e.timeout(label + "/general_returned"));
    }

    /**
     * M8 T14 的 C 出發（V11）：P1 移進 C 艙內、C 供電、開放 C 的入口；C 開始 block ticking 之後，門開著時不出發（{@code cNotStartedWhileOpen}），親手關 C 門 → 新 SID 出發
     * （Entry＝C、Context＝CATALOG(C)）→ SUPERPOSITION、候選處理完（{@code superpositionReady}）、比較器 C 11、A 11 → pool 含 B、EXISTING 至少一筆、每一筆都在凍結的
     * pool 內而且不是 C（controller 2026-12-09；審查 M-1）→ 走廊恰一扇 HOME 門（{@code UNIQUE_HOME_DOOR}，審查 I-1）→ 點 HOME（受理 CONSUME；RecordVersion 2 在選定 checked 之後核，
     * {@link #returnedTo}）→ {@link #homeTrip}（由 C 出發）。
     */
    private static void departC(TestContext c, M7HomeCorridorGameTests.HomeEntry e, String label, UUID sid, UniverseId cUniverse, ServerWorld station,
            java.util.Map<UUID, String> originsBefore) {
        var player = e.player(0);
        moveLive(e, 0, station, INSIDE_B, "到 C 的參與者移進 C 艙內");
        var releaseCTicking = holdBTicking(station, e.frame, e.hooks);
        M7HomePassageSupport.power(station, e.frame, true);
        M7HomePassageSupport.enableEntry(station, e.frame, e.hooks);
        M7HomeClosureGameTests.until(c, label + "/c_ticking", 200, () -> M7HomePassageSupport.entryTicking(station, e.frame), e.step(() -> {
            if (!plainDoor(station, e.frame, true)) c.assertTrue(useDoor(station, e.frame, player) && plainDoor(station, e.frame, true), "玩家親手開 C 門");
            M7HomePassageSupport.entryWindow(c, station, e.frame, 21, 1, 100, "C 門開著的一個刷新週期", e::nextTick, () -> {
                if (M7HomeCorridorGameTests.provisionalSid(e.chamber) != null || e.homeRow() != null)
                    throw new GameTestException("C_ENTRY_STARTED_WHILE_OPEN：C 門開著時不得出發：provisional=" + M7HomeCorridorGameTests.provisionalSid(e.chamber));
            }, () -> {
                c.assertTrue(useDoor(station, e.frame, player) && plainDoor(station, e.frame, false), "玩家親手關 C 門");
                var homeSid = e.requireArming("C_ENTRY_INERT（親手關 C 門之後）").sessionUuid();
                var row = e.homeRow();
                var context = row.explore().orElseThrow().candidateContext();
                c.assertTrue(!homeSid.equals(sid) && row.entryEndpoint().universeId().equals(cUniverse) && comparator(station, e.frame) == 7
                        && context.sourceFamilyRef().equals(new SourceFamilyRef.Catalog(cUniverse, DimensionRole.OVERWORLD)),
                        "C_CONTEXT：C 出發的列 Entry＝C、Context＝CATALOG(C)、C 7：" + brief(row));
                e.awaitSuperposition(label + "/c", superposed -> M7HomeClosureGameTests.until(c, label + "/c_comparators", 45,
                        () -> comparator(station, e.frame) == 11 && comparator(e.a, e.frame) == 11, e.step(() -> {
                    // 比照 B 出發（closeB）的 SUPERPOSITION 比較器：當站 C 11、Root A 11（M7 spec「其他端 busy 為 11」；T14 審查提醒）。
                    releaseCTicking.run();
                    try {
                        var pool = UniverseDiscoveryState.load(e.server.getSavePath(WorldSavePath.ROOT)).eligibleSnapshot(context.discoveryWatermark(), context.sourceFamilyRef())
                                .stream().map(record -> record.universeId()).toList();
                        var existing = superposed.explore().orElseThrow().candidateLedger().stream().map(CandidateLedgerEntry::candidate)
                                .filter(QuantumCandidate.Existing.class::isInstance).map(candidate -> ((QuantumCandidate.Existing) candidate).universeId()).toList();
                        // T14 審查 M-1：B 的 discovery 在 A 的 M5 旅程 RESOLVE 時寫入，早於 C 出發凍結的 watermark，所以 pool 含 B；EXISTING 至少一筆，成員關係才有辨識力
                        // （policy 的 discoveredWeight 大於 0、走廊候選數百筆，0 筆的機率可忽略；筆數另記在 log 的 M8_T14_V11_EXISTING）。
                        org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("M8_T14_V11_EXISTING existing={} pool={}", existing.size(), pool.size());
                        c.assertTrue(pool.contains(e.entry.universeId()) && !existing.isEmpty() && existing.stream().allMatch(id -> pool.contains(id) && !id.equals(cUniverse)),
                                "C_EXISTING_POOL：C 的 pool 含 B、EXISTING 至少一筆、每一筆都在凍結的 pool 內而且不是 C：existing=" + existing.size() + " pool=" + pool);
                    } catch (java.io.IOException failure) { throw new GameTestException("C_EXISTING_POOL：讀 discovery 失敗：" + failure); }
                    // T14 審查 I-1：沿 selectAndReturn 的第一行，C 的走廊也核「current 實例恰一扇 25 格 HOME 門、其他 bulkhead 恰為入口正門與候選門位」。
                    e.assertSingleHomeDoor(homeSid, e.pages.currentMappings(homeSid).instances().getFirst(), "UNIQUE_HOME_DOOR");
                    e.walkHome(homeSid, player, 11.5);
                    M7HomeSelectGameTests.requireAccepted(e, homeSid, M7HomeSelectGameTests.click(e, player, M7HomeSelectGameTests.doorCell(e, homeSid)));
                    homeTrip(c, e, label, sid, homeSid, station, originsBefore);
                }), e.step(() -> { throw new GameTestException("C_SUPERPOSITION_COMPARATOR：SUPERPOSITION 時 C 11、A 11：C=" + comparator(station, e.frame) + " A=" + comparator(e.a, e.frame)); })));
            });
        }), e.step(() -> { throw new GameTestException("ENV_C_NOT_TICKING：參與者移入 C 之後 200 tick 內 C 的 Controller chunk 沒有開始 block ticking"); }));
    }

    /**
     * {@link #selectAndReturn} 的返還部分換到 {@code station}（C）：等 COLLAPSING 清理完（900），核點門者就是選定者、全員由返還引擎送回 {@code station} 艙內，
     * 以及選定 checked 之後列是 RecordVersion 2（沒有 Explore，磁碟也是；審查 I-1：選定是非同步的，點門當下只核 CONSUME）。
     */
    private static void returnedTo(TestContext c, M7HomeCorridorGameTests.HomeEntry e, UUID sid, ServerWorld station, String label, Runnable then) {
        var player = e.player(0);
        M7HomeClosureGameTests.until(c, label + "/returned", 900, () -> M7HomePassageSupport.cleanedCollapsing(e.homeRow(), e.journal, e.pages, sid), e.step(() -> {
            var row = e.homeRow();
            var disk = M7HomeCorridorGameTests.diskRow(e.server, sid);
            c.assertTrue(row.home().selection() instanceof HomeSessionRecord.Selected selected && selected.selectedBy().equals(player.getUuid())
                    && e.ids().stream().allMatch(id -> inside(station, e.frame, e.server.getPlayerManager().getPlayer(id))),
                    "HOME_NOT_RETURNED_TO_C：點門選定、COLLAPSING 之後全員由返還引擎送回 C：" + brief(row));
            c.assertTrue(row.homeSelected() && row.explore().isEmpty() && disk != null && disk.getInt("RecordVersion") == 2,
                    "HOME_SELECTED_RV2：C 出發的列選定 HOME 之後是 RecordVersion 2（沒有 Explore，磁碟也是）：" + brief(row));
            then.run();
        }), e.timeout(label + "/returned"));
    }

    /**
     * {@link #awaitReady} 換到 {@code station}（C）：checked PASSAGE_READY 與 passable 量子膜（200），再等比較器 C 15、A 11（45）。依據：M7 spec「各端比較器只顯示自己的
     * local 階段：READY 為 15；其他端 busy 為 11」——HOME 列的當站是 C、Root 是 A。
     */
    private static void readyAt(TestContext c, M7HomeCorridorGameTests.HomeEntry e, UUID sid, ServerWorld station, String label, Runnable then) {
        var passable = ChamberDoorService.DoorState.passable(e.frame.outwardFacing());
        M7HomeClosureGameTests.until(c, label + "/ready", 200, () -> M7HomePassageSupport.ready(e.homeRow(), e.journal, sid) && M7HomePassageSupport.doorIs(station, e.frame, passable),
                e.step(() -> M7HomeClosureGameTests.until(c, label + "/ready_comparators", 45, () -> comparator(station, e.frame) == 15 && comparator(e.a, e.frame) == 11, e.step(then),
                        e.step(() -> { throw new GameTestException("READY_COMPARATOR：READY 時 C 15、A 11：C=" + comparator(station, e.frame) + " A=" + comparator(e.a, e.frame)); }))),
                e.step(() -> { throw new GameTestException("READY_NOT_REACHED：返還之後沒有 READY 或 passable 量子膜：row=" + brief(e.homeRow()) + " door="
                        + M7HomePassageSupport.door(station, e.frame)); }));
    }

    /** {@code HomeEntry#awaitReleased} 換到 {@code station}（C）：艙不再 busy（600）之後，列已移除、走廊 space 已釋放、C 不再顯示旅程、C 與 A 都沒有這個 SID 的來源票。 */
    private static void releasedAt(TestContext c, M7HomeCorridorGameTests.HomeEntry e, UUID sid, ServerWorld station, String label, Runnable then) {
        M7HomeClosureGameTests.until(c, label + "/released", 600, () -> !gate().globalChamberBusy(e.server, e.chamber), e.step(() -> {
            c.assertTrue(!e.journal.allSessions().containsKey(sid) && !e.journal.allFlushedSessions().containsKey(sid) && !e.journal.pendingSessions().containsKey(sid),
                    "HOME 列已 checked 移除");
            c.assertTrue(!e.pages.hasReservation(sid) && !e.pages.releaseComplete(sid), "走廊 space 已釋放、完成收據已消費（ack）");
            c.assertTrue(gate().localPresence(station, e.frame.controllerPos()) == ChamberSessionGateway.Presence.NONE, "C 不再顯示旅程");
            var onStation = M5GameTestSupport.tickets(station, "quantumchamber_source", sid);
            var onRoot = M5GameTestSupport.tickets(e.a, "quantumchamber_source", sid);
            c.assertTrue(onStation.isEmpty() && onRoot.isEmpty(), "HOME_SOURCE_TICKET_LEAKED：收尾之後來源票必須釋放：C=" + onStation + " A=" + onRoot);
            then.run();
        }), e.timeout(label + "/released"));
    }

    /** 失敗訊息用的列摘要（列的 toString 含整份候選 ledger；T13 審查 M-4 的教訓）。 */
    private static String brief(HomeSessionRecord row) {
        return row == null ? "null" : row.sessionUuid() + " " + row.state() + " explore=" + row.explore().map(explore -> explore.candidateLedger().size()).orElse(-1)
                + " home=" + row.home().selection().getClass().getSimpleName() + " crossed=" + row.home().crossed().size();
    }

    /**
     * formal 的最後一段（:577、:389 末句）：收尾之後 B latch；到 A 的參與者回到 B，系統把門關上，一個刷新窗口內不出發、B 3；親手開關一次 → 新 SID 入場（B 再入場），
     * 沒有新 ORIGIN、B 仍是沒有 chamber UUID 的 PROJECTION；B 斷電由協調器取消（RETURNING）→ 回 B。
     */
    private static void homeReentry(TestContext c, M7HomeCorridorGameTests.HomeEntry e, String label, UUID sid, java.util.Map<UUID, String> originsBefore) {
        var player = e.player(0);
        c.assertTrue(e.bController.rearmRequiresPlayerClose(), "B_LATCH_MISSING：ALL_CROSSED 收尾之後 B latch");
        moveLive(e, 0, e.b, INSIDE_B, "到 A 的參與者回到 B 艙內");
        // T7-4 fix2b：ALL_CROSSED 收尾已釋放來源票；參與者剛由 A 移回 B，B ticking 由測試票保持到本案收尾（hooks 釋放），不靠非同步套上的原版 PLAYER ticket。
        holdBTicking(e.b, e.frame, e.hooks);
        M7HomeClosureGameTests.until(c, label + "/b_ticking_again", 400, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
            if (!plainDoor(e.b, e.frame, false))
                c.assertTrue(new ChamberDoorService().applyTarget(e.b, e.frame, ChamberDoorService.DoorState.CLOSED).succeeded(), "系統把 B 門關上");
            var noStart = noNewSid(e.server, e.chamber, "ALL_CROSSED 收尾之後回到 B");
            noStart.run();
            M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "ALL_CROSSED 收尾之後回到 B", e::nextTick, noStart, () -> {
                c.assertTrue(comparator(e.b, e.frame) == 3, "B_NOT_IDLE_AFTER_CLOSURE：收尾之後 B 3：" + comparator(e.b, e.frame));
                c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true), "玩家親手開 B 門");
                c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "玩家親手關 B 門");
                var next = e.requireArming("RECLOSE_NOT_STARTED（親手開關一次之後）").sessionUuid();
                c.assertTrue(!next.equals(sid) && comparator(e.b, e.frame) == 7 && !e.bController.rearmRequiresPlayerClose(),
                        "RECLOSE_NOT_STARTED：親手開關一次之後解鎖、以新 SID 出發：next=" + next + " comparator=" + comparator(e.b, e.frame));
                e.awaitSuperposition(label + "/reentry", row -> {
                    c.assertTrue(row.sessionUuid().equals(next) && row.entryEndpoint().equals(e.entry) && row.rootAnchor().equals(e.root),
                            "B 再入場的列是新 SID、同一個 Entry 與 Root：" + row);
                    c.assertTrue(M7HomePassageSupport.origins(e.server).equals(originsBefore), "REENTRY_NEW_ORIGIN：B 再入場不得建立新 ORIGIN：before=" + originsBefore
                            + " after=" + M7HomePassageSupport.origins(e.server));
                    c.assertTrue(e.bController.chamberUuid() == null && e.bController.instanceKind() == ChamberInstanceKind.PROJECTION,
                            "B_IDENTITY_WRITTEN：再入場之後 B 仍是沒有 chamber UUID 的 PROJECTION");
                    M7HomePassageSupport.power(e.b, e.frame, false);
                    var returning = e.homeRow();
                    c.assertTrue(returning != null && returning.state() == SessionState.RETURNING, "LOW_NOT_RETURNING：B 斷電由協調器取消（checked RETURNING）：" + returning);
                    e.awaitReleased(next, label + "/cancel", null, () -> {
                        c.assertTrue(e.inB(player), "NOT_BACK_IN_B：取消之後回到 exact B");
                        // M8 T14（controller 2026-12-09 決定 D5）：記下本案實際用掉的 tick，tickLimit＝實測最長一次 ×1.5 取整。
                        org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("M8_T14_V11_TICKS ticks={}", c.getTick());
                        e.finish();
                    });
                });
            });
        }), e.step(() -> { throw new GameTestException("ENV_B_NOT_TICKING：參與者回到 B 之後 400 tick 內 B 的 Controller chunk 沒有開始 block ticking"); }));
    }

    /**
     * T7-3（plan :578；spec v1.6 B、C、D、V13、V14、V15；收斂裁示第 2 條：EntryTrip 段的 in-process GameTest）：T6 Trip fixture＋B 端點登記（真入口）。
     * <ol>
     * <li>v1.6 B：READY（擁有期間、B 15）非參與者在 B 艙外按 B 門 → 拒絕、門不變（passable）、actionbar chamber_busy 恰一則、不結案；參與者親手關門 → PARTICIPANT_CLOSED 收尾；</li>
     * <li>v1.6 C：下一趟 DORMANT，參與者都在 A、B 的 home chunks 已卸載（B 無人無票）：原艙停止 latch → CLOSE 以 ≤4 refs 的 B 收尾票（CLOSE_CONVERGE）載入 B 收尾，
     *     A 不再 busy、票釋放、收據 ROOT_DISABLED；</li>
     * <li>v1.6 D：再下一趟 DORMANT 以 testmod 注入 checked 永久封存（ENTRY_AUTHORITY_INVALID；先撤銷 B 端點登記，HomePassage 不碰這列）；A 停用、斷電 → 協調為 OFF
     *     （比較器 0、解除保護）→ 原生 setter 可拆 A 的 Controller（registry 移除），封存列不變（測試收尾才移除）。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_entrytrip_owned_door_unmanned_seal", tickLimit = 4000)
    public void entry_owned_door_and_unmanned_closure_and_seal_release(TestContext c) {
        var t = new M7HomePassageSupport.Trip(c, 1, Direction.NORTH, BlockPos.ORIGIN, 136, false);
        t.guard(() -> {
            var label = "entry_owned_door_and_unmanned_closure_and_seal_release";
            M7HomePassageSupport.enableEntry(t.b, t.frame, t.hooks);
            var outsider = new ConnectedGameTestPlayer(c.getWorld());
            t.hooks.add(outsider::close);
            t.enterFromOutside(List.of(0), () -> t.awaitPassage(label, () -> M7HomeClosureGameTests.until(c, label + "/fifteen", 45, () -> comparator(t.b, t.frame) == 15, t.step(() -> {
                var sid = t.sid;
                var passable = ChamberDoorService.DoorState.passable(t.frame.outwardFacing());
                moveOutsider(c, outsider, t.b, frontOf(t.frame), "非參與者原生移動到 B 艙外（門外兩格）");
                M7HomeEntryGameTests.hud(c, outsider, "按門之前（非參與者）");
                useDoor(t.b, t.frame, outsider.player());
                var refused = M7HomeEntryGameTests.hud(c, outsider, "按門（非參與者）");
                var row = t.row();
                c.assertTrue(M7HomePassageSupport.doorIs(t.b, t.frame, passable) && refused.overlays().equals(List.of(CHAMBER_BUSY))
                                && M7HomePassageSupport.ready(row, t.journal, sid) && row.home().closeIntent() instanceof HomeSessionRecord.None,
                        "NON_PARTICIPANT_NOT_REFUSED：擁有期間非參與者按 B 門要拒絕、門不變、提示 chamber_busy 恰一則、不結案：door=" + M7HomePassageSupport.door(t.b, t.frame)
                                + " hud=" + refused + " row=" + row);
                moveOutsider(c, outsider, c.getWorld(), frontOf(t.frame), "非參與者回到 A");
                c.assertTrue(useDoor(t.b, t.frame, t.player(0)), "參與者親手關 B 門（擁有期間）");
                t.awaitRemoved(label + "/owned", () -> {
                    var closed = t.receipt();
                    c.assertTrue(closed != null && closed.home().closeIntent() instanceof HomeSessionRecord.Close close && close.reason() == HomeSessionRecord.CloseReason.PARTICIPANT_CLOSED,
                            "OWNED_DOOR_NOT_CLOSED：擁有期間參與者關 B 門 = PARTICIPANT_CLOSED：" + closed);
                    unmanned(c, t, label);
                });
            }), t.step(() -> { throw new GameTestException("ENTRY_COMPARATOR：READY 時 B 15：" + comparator(t.b, t.frame)); }))));
        });
    }

    /** v1.6 C：B 無人無票（DORMANT、home chunks 已卸載）時，原艙停止的 CLOSE 由 B 收尾票（≤4 refs）收尾。 */
    private static void unmanned(TestContext c, M7HomePassageSupport.Trip t, String label) {
        t.moveInside(0, c.getWorld(), "參與者回 A 艙內（B 無人）");
        t.next(137, false);
        var sid = t.sid;
        var chunks = M7HomeEntryTicketGameTests.homeChunks(t.frame);
        M7HomeClosureGameTests.until(c, label + "/b_saved", 380, () -> ChunkSaveCheckpoint.ready(t.b, chunks), t.step(() -> {
            ((Runnable) M4CandidateTestAccess.get(t, "release")).run();
            M4CandidateTestAccess.set(t, "release", (Runnable) () -> { });
            M7HomeClosureGameTests.until(c, label + "/b_unloaded", 300, () -> !M7HomeEntryTicketGameTests.anyLoaded(t.b, chunks), t.step(() -> {
                var row = t.row();
                var stopped = M7HomeClosureGameTests.withStop(row, HomeSessionRecord.RootReason.ROOT_DISABLED, t.server.getOverworld().getTime());
                c.assertTrue(t.pages.exclusiveOperation(sid, () -> t.journal.commitHomeRollForward(t.server, row, stopped)).committed(), "原艙停止 checked latch（B 無人、B 未載入）");
                var seen = new ArrayList<String>();
                M7HomeClosureGameTests.until(c, label + "/unmanned_closed", 600, () -> {
                    var lease = M7HomeEntryTicketGameTests.EntryTickets.describe(t.server, sid);
                    if (!lease.equals("NONE") && !seen.contains(lease)) seen.add(lease);
                    return t.row() == null && !t.journal.allSessions().containsKey(sid) && !gate().globalChamberBusy(t.server, t.chamber);
                }, t.step(() -> {
                    var receipt = t.receipt();
                    c.assertTrue(seen.equals(List.of("CLOSE_CONVERGE refs=" + chunks.size())) && chunks.size() <= 4
                                    && "NONE".equals(M7HomeEntryTicketGameTests.EntryTickets.describe(t.server, sid)),
                            "UNMANNED_CLOSE_WITHOUT_B_TICKET：B 無人無票時 CLOSE 以 ≤4 refs 的 B 收尾票收尾、之後釋放：seen=" + seen + " homeChunks=" + chunks.size());
                    c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof HomeSessionRecord.Close close && close.reason() == HomeSessionRecord.CloseReason.ROOT_DISABLED,
                            "UNMANNED_RECEIPT：B 無人時的收尾留下 ROOT_DISABLED 收據：" + receipt);
                    M4CandidateTestAccess.set(t, "release", M7HomeClosureGameTests.holdChunks(t.b, t.frame));
                    sealRelease(c, t);
                }), t.step(() -> { throw new GameTestException("UNMANNED_CLOSE_PENDING：B 無人無票時 600 tick 內沒有收尾：row=" + t.journal.allSessions().get(sid) + " 票=" + seen); }));
            }), t.step(() -> { throw new GameTestException("ENV_B_NOT_UNLOADED：放掉測試票、參與者在 A 之後 300 tick 內 B 的 home chunks 沒有卸載：loaded="
                    + M7HomeEntryTicketGameTests.loaded(t.b, chunks)); }));
        }), t.step(() -> { throw new GameTestException("ENV_NOT_READY：B 端在 380 tick 內沒有就緒"); }));
    }

    /** v1.6 D：HOME 永久封存（testmod 注入）之後 A 停用、斷電 → OFF → 原生 setter 可拆；封存列不變。 */
    private static void sealRelease(TestContext c, M7HomePassageSupport.Trip t) {
        var a = c.getWorld();
        var pos = t.frame.controllerPos();
        // 注入的封存列不經 HomePassage（撤銷 B 端點登記；hooks 釋放時的撤銷是冪等的）。
        M7HomeProbe.disableEntry(t.b.getRegistryKey(), pos);
        t.next(138, false);
        var sid = t.sid;
        var dormant = t.dormant;
        long now = t.server.getOverworld().getTime();
        var h = dormant.home();
        var collapsing = new HomeSessionRecord(sid, dormant.chamberUuid(), dormant.rootAnchor(), dormant.entryEndpoint(), dormant.participants(), List.of(), SessionState.COLLAPSING,
                new HomeSessionRecord.Home(h.selection(), now, -1, -1, List.of(), List.of(), Optional.empty(), -1, new HomeSessionRecord.None(), Optional.empty()));
        c.assertTrue(t.journal.commitHomeRestore(t.server, dormant, collapsing).committed(), "M7_T73_FIXTURE：checked HOME COLLAPSING");
        var sealed = new HomeSessionRecord(sid, dormant.chamberUuid(), dormant.rootAnchor(), dormant.entryEndpoint(), dormant.participants(), List.of(), SessionState.SEALED,
                new HomeSessionRecord.Home(h.selection(), now, -1, -1, List.of(), List.of(), Optional.empty(), -1, new HomeSessionRecord.None(),
                        Optional.of(HomeSessionRecord.Seal.ENTRY_AUTHORITY_INVALID)));
        c.assertTrue(t.journal.commitHomeRollForward(t.server, collapsing, sealed).committed(), "M7_T73_FIXTURE：checked HOME SEALED(ENTRY_AUTHORITY_INVALID)（testmod 注入）");
        t.hooks.add(() -> { if (t.journal.allSessions().containsKey(sid) || t.journal.allFlushedSessions().containsKey(sid)) M4CandidateTestAccess.removeMeasuredForTeardown(t.server, sid); });
        var registry = ChamberRegistryState.get(t.server).registry();
        c.assertTrue(new ChamberLifecycleService(registry).setEnabled(t.chamber, false), "管理員停用 A（永久封存不 latch 停止原因）");
        c.assertTrue(!a.isReceivingRedstonePower(pos), "M7_T73_PRECONDITION：A 斷電");
        ChamberControllerBlock.refreshState(a, pos);
        var record = registry.records().get(t.chamber);
        c.assertTrue(record != null && record.powerState() == ChamberPowerState.OFF && comparator(a, t.frame) == 0 && ChamberProtectionService.get().mayMutate(a, pos.down(3)),
                "SEAL_NOT_RELEASED：HOME 永久封存、A 停用且斷電時協調為 OFF（比較器 0、解除保護）：power=" + (record == null ? null : record.powerState()) + " comparator=" + comparator(a, t.frame));
        c.assertTrue(a.setBlockState(pos, Blocks.AIR.getDefaultState()) && !a.getBlockState(pos).isOf(ModBlocks.CHAMBER_CONTROLLER) && !registry.records().containsKey(t.chamber),
                "SEALED_ROOT_NOT_DISMANTLED：解除之後原生 setter 可拆 A 的 Controller（registry 移除）");
        c.assertTrue(sealed.equals(t.journal.allSessions().get(sid)) && sealed.equals(t.journal.allFlushedSessions().get(sid)), "SEALED_ROW_CHANGED：封存列不變");
        M4CandidateTestAccess.removeMeasuredForTeardown(t.server, sid);
        t.finish();
    }

    // ---------------------------------------------------------------- T7-3 helper

    /**
     * M8 T14：等待一個 NEW 宇宙準備好（RESOLVE 物化、PREPARE 預載與寫投影，到 PASSAGE_READY）的上限；正式 M5 A→B 段與 B→C 的一般門段共用（沿原生 formal-home-trip
     * 的 RESOLVE／READY 上限 1200）。HOME 列的 READY 不在此列（{@link #awaitReady} 的 200）。
     */
    private static final int NEW_UNIVERSE_READY_TICKS = 1200;
    private static final String ARRIVED_NEW = "message.quantumchamber.m5.arrived_new";
    private static final String HOME_ARRIVED = M7HomeFeedback.key(M7HomeFeedback.Reason.HOME_ARRIVED);
    private static final String PASSAGE_CLOSED = M7HomeFeedback.key(M7HomeFeedback.Reason.PASSAGE_CLOSED);
    private static final String CHAMBER_BUSY = M7HomeFeedback.key(M7HomeFeedback.Reason.CHAMBER_BUSY);

    /** 非參與者的原生移動（速度歸零、確認原生傳送封包）。 */
    private static void moveOutsider(TestContext c, ConnectedGameTestPlayer outsider, net.minecraft.server.world.ServerWorld world, Vec3d spot, String message) {
        var player = outsider.player();
        c.assertTrue(new dev.quantumchamber.transfer.SessionTransferService().move(player, world, spot, Vec3d.ZERO, 0, 0) && player.getServerWorld() == world, "M7_T73_FIXTURE_MOVE_REFUSED：" + message);
        player.setVelocity(Vec3d.ZERO);
        try { outsider.confirmTeleport(); }
        catch (IllegalStateException none) { /* 沒有待確認的原生傳送封包 */ }
    }

    /** 門外兩格（門中央 (3,1,0) 往外兩格；不在門口 25 格內，也不在艙內）。 */
    private static Vec3d frontOf(dev.quantumchamber.chamber.ChamberFrame frame) {
        return Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(frame, 3, 1, 0).offset(frame.outwardFacing(), 2));
    }

    /**
     * T7-3 fix1（品質席 I-1；比照 {@code 30b4787}）：負向窗口開始之前先等 B 的 Controller chunk block ticking（上限 400；等待期間每 tick 照樣核 {@code monitor}），
     * 排程刷新才會執行、窗口的推進見證才拿得到；之後執行 {@code then}。逾時以 {@code ENV_B_NOT_TICKING（label）} 失敗。只是前提，窗口本身不變。
     * T7-4 fix2：三個呼叫點之前都已以 {@link M7HomePassageSupport#holdBTicking} 取得測試票，這裡的等待只是核對票已生效（上限照舊）。
     */
    private static void whenBTicking(TestContext c, net.minecraft.server.world.ServerWorld b, dev.quantumchamber.chamber.ChamberFrame frame, String label, Runnable monitor,
            java.util.function.UnaryOperator<Runnable> step, Runnable then) {
        M7HomeClosureGameTests.until(c, label, 400, () -> { monitor.run(); return M7HomePassageSupport.entryTicking(b, frame); }, step.apply(then),
                step.apply(() -> { throw new GameTestException("ENV_B_NOT_TICKING（" + label + "）：400 tick 內 B 的 Controller chunk 沒有開始 block ticking"); }));
    }

    /** 這座艙沒有新的 SID：沒有暫占、journal（current 與 flushed）沒有這座艙的列；否則以 {@code NEW_SID_WITHOUT_RECLOSE（window）} 失敗。 */
    private static Runnable noNewSid(MinecraftServer server, UUID chamber, String window) {
        return () -> {
            if (M7HomeCorridorGameTests.provisionalSid(chamber) != null || M7RearmGameTests.departed(server, chamber))
                throw new GameTestException("NEW_SID_WITHOUT_RECLOSE（" + window + "）：沒有玩家親手重新關門不得開新 SID：provisional=" + M7HomeCorridorGameTests.provisionalSid(chamber)
                        + " sessions=" + M7RearmGameTests.sessionsOf(server, chamber));
        };
    }

    /** 走廊實例只有一扇 25 格 HOME 門；第 {@code selector} 位參與者走到門前、真互動點門受理，等 COLLAPSING 已清理（全員由返還引擎送回 exact B）之後執行 {@code then}。 */
    static void selectAndReturn(TestContext c, M7HomeCorridorGameTests.HomeEntry e, UUID sid, int selector, String label, Runnable then) {
        e.assertSingleHomeDoor(sid, e.pages.currentMappings(sid).instances().getFirst(), "UNIQUE_HOME_DOOR");
        var player = e.player(selector);
        e.walkHome(sid, player, 11.5);
        M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, player, M7HomeSelectGameTests.doorCell(e, sid)));
        M7HomeClosureGameTests.until(c, label + "/returned", 900, () -> M7HomePassageSupport.cleanedCollapsing(e.homeRow(), e.journal, e.pages, sid), e.step(() -> {
            var row = e.homeRow();
            c.assertTrue(row.home().selection() instanceof HomeSessionRecord.Selected selected && selected.selectedBy().equals(player.getUuid())
                    && e.ids().stream().allMatch(id -> e.inB(e.server.getPlayerManager().getPlayer(id))), "HOME_NOT_RETURNED_TO_B：點門選定、COLLAPSING 之後全員由返還引擎送回 exact B：" + row);
            then.run();
        }), e.timeout(label + "/returned"));
    }

    /** 等 checked PASSAGE_READY 與 passable 量子膜，再等兩端比較器 B 15、A 11，之後執行 {@code then}。 */
    static void awaitReady(TestContext c, M7HomeCorridorGameTests.HomeEntry e, UUID sid, String label, Runnable then) {
        var passable = ChamberDoorService.DoorState.passable(e.frame.outwardFacing());
        M7HomeClosureGameTests.until(c, label + "/ready", 200, () -> M7HomePassageSupport.ready(e.homeRow(), e.journal, sid) && M7HomePassageSupport.doorIs(e.b, e.frame, passable),
                e.step(() -> M7HomeClosureGameTests.until(c, label + "/ready_comparators", 45, () -> comparator(e.b, e.frame) == 15 && comparator(e.a, e.frame) == 11, e.step(then),
                        e.step(() -> { throw new GameTestException("READY_COMPARATOR：READY 時 B 15、A 11：B=" + comparator(e.b, e.frame) + " A=" + comparator(e.a, e.frame)); }))),
                e.step(() -> { throw new GameTestException("READY_NOT_REACHED：返還之後沒有 READY 或 passable 量子膜：row=" + e.homeRow() + " door=" + M7HomePassageSupport.door(e.b, e.frame)); }));
    }

    /** 第 {@code index} 位參與者由門板中線內側（這個 callback）走到外側（下一個 callback），再下一個 callback 執行 {@code then}（比照 {@code Trip.stepAcross}）。 */
    static void stepAcross(M7HomeCorridorGameTests.HomeEntry e, int index, Runnable then) {
        M5GameTestSupport.standInDoorway(e.player(index), e.frame, M7HomePassageSupport.column(index), 1, M7HomePassageSupport.INSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
        e.nextTick(() -> {
            M5GameTestSupport.standInDoorway(e.player(index), e.frame, M7HomePassageSupport.column(index), 1, M7HomePassageSupport.OUTSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
            e.nextTick(then);
        });
    }

    /** 1.8.0 S3：通道打開之後，艙內的隊員在聊天欄收到恰好 {@code count} 則門外預報（地形是天然的，不核是哪一種）；回家的旅程沒有。 */
    private static void requireForecasts(TestContext c, M7HomeEntryGameTests.Hud hud, int count, String trip) {
        c.assertTrue(M5GameTestSupport.forecasts(hud.chat()).size() == count, "OUTSIDE_FORECAST（" + trip + "）：門外預報恰 " + count + " 則：" + hud.chat());
    }

    /** 這個 SID 的收據（沒有時為 null）。 */
    private static HomeSessionRecord receipt(MinecraftServer server, UUID sid) {
        try { return new HomeReceiptStore(server.getSavePath(WorldSavePath.ROOT)).lookup(sid).orElse(null); }
        catch (java.io.IOException failure) { throw new GameTestException("收據讀取失敗：" + failure); }
    }

    private static boolean latched(M7HomePassageSupport.Trip t) {
        var controller = M7HomeEntryGameTests.controller(t.b, t.frame);
        return controller != null && controller.rearmRequiresPlayerClose();
    }

    private static boolean inChamber(M7HomePassageSupport.Trip t, ServerPlayerEntity player) {
        return player.getServerWorld() == t.b && ChamberOccupantService.contains(ChamberGeometry.interiorBox(t.frame), player.getBoundingBox());
    }

    /** 參與者在 A（canonical overworld）艙內。 */
    private static boolean inA(M7HomeCorridorGameTests.HomeEntry e, ServerPlayerEntity player) {
        return player.getServerWorld() == e.a && ChamberOccupantService.contains(ChamberGeometry.interiorBox(e.frame), player.getBoundingBox());
    }
}
