package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomePassageSupport.power;

import dev.quantumchamber.chamber.ChamberActivationService;
import dev.quantumchamber.chamber.ChamberCollapsePort.DoorUse;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberDoorService.DoorState;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.collapse.HomeClosure;
import dev.quantumchamber.collapse.HomeClosure.DoorPhase;
import dev.quantumchamber.collapse.HomeClosure.EntrySignal;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus;
import dev.quantumchamber.collapse.HomeEntryTickets;
import dev.quantumchamber.collapse.HomeRootFence;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.gametest.M7HomeDoorGameTests.EntryAuthorityFault;
import dev.quantumchamber.persistence.ChunkSaveCheckpoint;
import dev.quantumchamber.persistence.HomeReceiptStore;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.AllCrossed;
import dev.quantumchamber.persistence.HomeSessionRecord.Close;
import dev.quantumchamber.persistence.HomeSessionRecord.CloseReason;
import dev.quantumchamber.persistence.HomeSessionRecord.DoorGoal;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryStopped;
import dev.quantumchamber.persistence.HomeSessionRecord.Expired;
import dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal;
import dev.quantumchamber.persistence.HomeSessionRecord.ParticipantClosed;
import dev.quantumchamber.persistence.HomeSessionRecord.Phase;
import dev.quantumchamber.persistence.HomeSessionRecord.RestartClosed;
import dev.quantumchamber.persistence.HomeSessionRecord.RootReason;
import dev.quantumchamber.persistence.HomeSessionRecord.RootStop;
import dev.quantumchamber.persistence.HomeSessionRecord.Signal;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.dimension.DimensionType;
import org.apache.logging.log4j.Level;

/**
 * M8 T9：經一般門前往另一個宇宙的列，走 M7 的同一套收尾（M8 spec 5.5、7.5、D-5；V21 的終局部分），另驗選了 HOME 的列在原艙拆除時的收尾（V14(c)）。一般門列由 {@link M7ExploreFixture}
 * 經正式的 journal 入口造出，HomePassage 不推進，所以這裡驗的只有回程終局 owner（{@link HomeClosure}）。每個案都以 {@link #awaitClosed} 核對完整的收尾結果。
 */
public final class M7ExploreDoorGameTests implements FabricGameTest {
    /** 寫成字面，不從 {@code M7HomeFeedback} 取：一般門列用的就是 M5 的這個 key（M8 spec 第 10 節）。 */
    private static final String PASSAGE_CLOSED = "message.quantumchamber.m5.passage_closed", RETURN_STOPPED = "message.quantumchamber.m7.return_stopped";
    private static final String OPEN = "OPEN/NONE", CLOSED = "CLOSED/NONE";
    /** 到期的案把開通道的時間往回算，造出列之後這麼多 tick 就到期。 */
    private static final int REMAINING = 20;

    // ---------------------------------------------------------------- 共用

    private static long now(HomeEntry e) { return e.server.getOverworld().getTime(); }
    private static DoorState passable(HomeEntry e) { return DoorState.passable(e.frame.outwardFacing()); }
    private static String door(HomeEntry e) { return M7HomePassageSupport.door(e.b, e.frame); }
    private static List<String> shown(HomeEntry e, int index, String where) { return M7HomeEntryGameTests.hud(e.c, e.f.players.get(index), where).overlays(); }

    /** B 的區塊與 entity 都已載入（收尾的原生 checkpoint 要用）、世界時間至少是 {@code gameTime}，才執行 {@code then}。 */
    private static void whenReady(HomeEntry e, String label, long gameTime, Runnable then) {
        M7HomePassageSupport.holdBTicking(e.b, e.frame, e.hooks);
        var chunks = M7HomeEntryTicketGameTests.homeChunks(e.frame);
        M7HomeClosureGameTests.until(e.c, label + "/b_ready", 1400, () -> now(e) >= gameTime && ChunkSaveCheckpoint.ready(e.b, chunks) && M7HomePassageSupport.entryTicking(e.b, e.frame),
                e.step(then), e.step(() -> {
                    throw new GameTestException("ENV_NOT_READY（" + label + "）：B 沒有就緒，不是收尾的失敗：time=" + now(e) + " ready=" + ChunkSaveCheckpoint.ready(e.b, chunks));
                }));
    }

    /** 這個 SID 的收據，經正式的讀取入口；沒有時是 null。 */
    private static HomeSessionRecord receipt(HomeEntry e, UUID sid) {
        try { return new HomeReceiptStore(e.server.getSavePath(WorldSavePath.ROOT)).lookup(sid).orElse(null); }
        catch (IOException failure) { throw new GameTestException("收據讀取失敗：" + failure); }
    }

    /** 磁碟上收據的 {@code Session} 原文，不經 codec。 */
    private static NbtCompound receiptSession(HomeEntry e, UUID sid) {
        var file = e.server.getSavePath(WorldSavePath.ROOT).resolve("data").resolve("quantumchamber_home_receipts").resolve(sid + ".dat");
        try { return NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes()).getCompound("data").getCompound("Session"); }
        catch (IOException failure) { throw new GameTestException("收據讀取失敗：" + failure); }
    }

    /** 收尾進行到哪裡：B 門、B 的 latch、凍結的結案原因、有沒有收據。 */
    private static String handoff(HomeEntry e) {
        var row = e.homeRow();
        return "door=" + door(e) + " latch=" + e.bController.rearmRequiresPlayerClose() + " close=" + (row != null && row.home().closeIntent() instanceof Close close ? close.reason() : "NONE")
                + " receipt=" + (row != null && receipt(e, row.sessionUuid()) != null);
    }

    /** 在門的寫入途中取樣：例外不丟回 production。 */
    private static String sampled(HomeEntry e) {
        try { return handoff(e); }
        catch (RuntimeException failure) { return "取樣失敗：" + failure; }
    }

    /** 兩個取樣點，都記 {@link #handoff}：B 門的第一格實際改變之前（{@link #before} 之後重新等），以及每一次 B 的原生 checkpoint 開始時。 */
    private record Handoff(DoorWriteFault.DoorWatch door, M5TestHooks.ChunkCheckpointProbe checkpoint) {}

    /** 一個案只裝一次。 */
    private static Handoff watchHandoff(HomeEntry e) {
        var door = DoorWriteFault.watchDoor(e.b, e.frame, () -> sampled(e));
        e.hooks.add(door::close);
        return new Handoff(door, M5GameTestSupport.installChunkCheckpointProbe(e.c, e.b.getRegistryKey(), 0, call -> handoff(e), e.hooks));
    }

    /** 收尾之前的列；{@code disk} 是它在 journal 檔裡的原文，{@code door} 是當時的 B 門，{@code checkpoints} 是當時已發生的 checkpoint 次數。 */
    private record Before(HomeSessionRecord row, NbtCompound disk, String door, Handoff watch, int checkpoints) {}

    /** 備妥收尾之前的狀態：B 門是 {@code target}、B 沒有 latch、參與者的 HUD 已讀空。之後的門、latch 與提示都來自這次收尾。 */
    private static Before before(HomeEntry e, Handoff watch, HomeSessionRecord row, DoorState target, String label) {
        var disk = M7HomeCorridorGameTests.diskRow(e.server, row.sessionUuid());
        e.c.assertTrue(disk != null && row.equals(e.homeRow()) && row.equals(e.journal.allSessions().get(row.sessionUuid())), "M8_T9_PRECONDITION（" + label + "）：列已 checked：" + e.homeRow());
        e.c.assertTrue(new ChamberDoorService().applyTarget(e.b, e.frame, target).succeeded(), "M8_T9_PRECONDITION（" + label + "）：B 門是 " + target);
        M4CandidateTestAccess.set(e.bController, "rearmRequiresPlayerClose", false);
        for (int i = 0; i < e.f.players.size(); i++) shown(e, i, label + "（收尾之前）");
        watch.door().reset();
        return new Before(row, disk, door(e), watch, watch.checkpoint().calls().size());
    }

    /** 列還是收尾之前的那一列，沒有收據。 */
    private static void requireUntouched(HomeEntry e, Before before, String marker) {
        var sid = before.row().sessionUuid();
        if (!before.row().equals(e.homeRow()) || !before.row().equals(e.journal.allSessions().get(sid)) || receipt(e, sid) != null)
            throw new GameTestException(marker + "：這時不得結案：" + e.homeRow() + " receipt=" + receipt(e, sid));
    }

    /**
     * 等這一列收尾，再核對整個結果：
     * <ul>
     * <li>收據恰是原列加上 {@code close}；檔案裡的 {@code Session} 與結案之前 journal 裡的原文逐欄相同。一般門列是 RecordVersion 3，只帶被選中的那一筆候選；</li>
     * <li>B 門是 {@code door}。第一格改變之前 latch 已設、結案已凍結（每一種結案都核）；checkpoint 開始時門已改，還沒有收據；</li>
     * <li>{@code told} 依序是每位參與者這段期間收到的 actionbar；</li>
     * <li>占用與票都已解除，HomePassage 從頭到尾沒有碰過這個 SID。</li>
     * </ul>
     * {@code each} 每 tick 執行一次。
     */
    private static void awaitClosed(HomeEntry e, Before before, Close close, String door, List<List<String>> told, String label, Runnable each, Runnable then) {
        var c = e.c;
        var sid = before.row().sessionUuid();
        M7HomeClosureGameTests.until(c, label + "/closed", 300, () -> {
            each.run();
            return e.homeRow() == null && !e.journal.allSessions().containsKey(sid);
        }, e.step(() -> {
            var receipt = receipt(e, sid);
            c.assertTrue(before.row().withClose(close).equals(receipt), "RECEIPT_NOT_EXACT（" + label + "）：收據是原列加上 " + close + "：" + receipt);
            var session = receiptSession(e, sid);
            boolean shape = before.row().homeSelected() ? session.getInt("RecordVersion") == 2 && !session.contains("Explore")
                    : session.getInt("RecordVersion") == 3 && session.getCompound("Explore").getList("CandidateLedger", NbtElement.COMPOUND_TYPE).size() == 1;
            c.assertTrue(shape && session.equals(before.disk()), "RECEIPT_SESSION_CHANGED（" + label + "）：收據的 Session 就是結案之前的列：shape=" + shape + " " + session.getKeys());
            var first = before.watch().door().observed();
            c.assertTrue(("door=" + before.door() + " latch=true close=" + close.reason() + " receipt=false").equals(first),
                    "LATCH_AFTER_DOOR（" + label + "）：B 門的第一格改變之前，latch 已設、結案已凍結：" + first);
            var calls = before.watch().checkpoint().calls();
            c.assertTrue(calls.size() > before.checkpoints() && calls.get(before.checkpoints()).observed().equals("door=" + door + " latch=true close=" + close.reason() + " receipt=false"),
                    "HANDOFF_ORDER（" + label + "）：改門在 checkpoint 之前，收據在之後：" + calls);
            c.assertTrue(door(e).equals(door), "CLOSE_DOOR_WRONG（" + label + "）：收尾之後 B 門是 " + door + "：" + door(e));
            for (int i = 0; i < told.size(); i++) {
                var overlays = shown(e, i, label + "（收尾之後）");
                c.assertTrue(overlays.equals(told.get(i)), "CLOSE_PROMPT_WRONG（" + label + "）：第 " + (i + 1) + " 位收到 " + told.get(i) + "：" + overlays);
            }
            boolean busy = ((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(e.server, e.chamber);
            int rootTickets = M7HomePassageSupport.rootTickets(e.server, sid), passage = M7HomeProbe.homePassageTicks(sid);
            c.assertTrue(!busy && rootTickets == 0 && HomeEntryTickets.lease(e.server, sid).isEmpty() && passage == 0,
                    "CLOSE_RESIDUE（" + label + "）：占用與票都已解除，HomePassage 沒有推進過：busy=" + busy + " rootTickets=" + rootTickets + " passage=" + passage);
            then.run();
        }), e.step(() -> { throw new GameTestException("CLOSE_NOT_COMPLETED（" + label + "）：沒有收尾：row=" + e.homeRow() + " door=" + door(e) + " checkpoints=" + before.watch().checkpoint().calls()); }));
    }

    // ---------------------------------------------------------------- 沒有事件的結案

    /**
     * V21：READY 到期以 EXPIRED 收尾，收據 exact，列移除，B 門開。到期之前列不變。這段期間原艙 A 先停用、再拆除（registry 沒有紀錄，開服掃描也跑過一次）：一般門列不受影響（spec 5.5），
     * 收尾也不看 A。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_close_expired_windows", tickLimit = 2400)
    public void general_ready_expiry_closes_with_receipt(TestContext c) {
        var label = "general_ready_expiry_closes_with_receipt";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var root = new M7HomeEntryGameTests.RootFaults(e);
            e.hooks.add(root::restoreAll);
            var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(e.server).registry());
            var watch = watchHandoff(e);
            whenReady(e, label, 1200, () -> {
                var before = before(e, watch, M7ExploreFixture.ready(e, 160, now(e) - 1200 + REMAINING), passable(e), label);
                long expires = before.row().home().passageExpiresAtGameTime();
                c.assertTrue(lifecycle.setEnabled(e.chamber, false), "ROOT_AFFECTS_GENERAL：停用 A 立即成立，沒有要先停止的旅程");
                requireUntouched(e, before, "ROOT_AFFECTS_GENERAL（停用）");
                root.removeRecord();
                HomeRootFence.bootstrap(e.server);
                requireUntouched(e, before, "ROOT_AFFECTS_GENERAL（拆除）");
                awaitClosed(e, before, new Close(CloseReason.EXPIRED, expires, DoorGoal.OPEN, new Expired(expires)), OPEN, List.of(List.of(PASSAGE_CLOSED), List.of(PASSAGE_CLOSED)), label, () -> {
                    // 這個 callback 在同一個 tick 的終局 owner 之前，所以時間剛到 expires 的這一次，列還在。
                    if (now(e) <= expires) requireUntouched(e, before, "CLOSED_BEFORE_EXPIRY");
                }, () -> {
                    root.restoreRecord();
                    c.assertTrue(lifecycle.setEnabled(e.chamber, true), "收尾之後 A 可以重新啟用");
                    e.finish();
                });
            });
        });
    }

    /** V21：只有一位跨越時不結案；全員都跨越的那個 tick 以 ALL_CROSSED 收尾，跨越的次序留在收據，沒有人收到提示。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_close_all_crossed_windows", tickLimit = 2400)
    public void general_ready_all_crossed_closes(TestContext c) {
        var label = "general_ready_all_crossed_closes";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var watch = watchHandoff(e);
            whenReady(e, label, 0, () -> {
                var partly = before(e, watch, M7ExploreFixture.crossed(e, M7ExploreFixture.ready(e, 161, now(e)), 1), passable(e), label);
                e.hold(5, () -> requireUntouched(e, partly, "CLOSED_BEFORE_ALL_CROSSED"), () -> {
                    var before = before(e, watch, M7ExploreFixture.crossed(e, partly.row(), 0), passable(e), label);
                    c.assertTrue(before.row().home().crossed().equals(List.of(e.player(1).getUuid(), e.player(0).getUuid())), "M8_T9_PRECONDITION：跨越的次序：" + before.row().home().crossed());
                    awaitClosed(e, before, new Close(CloseReason.ALL_CROSSED, now(e), DoorGoal.OPEN, new AllCrossed()), OPEN, List.of(List.of(), List.of()), label, () -> { }, e::finish);
                });
            });
        });
    }

    /**
     * 開服收尾（spec 5.5、5.6、第 9 節）。第一趟在開服當下是 READY：重啟之前不結案，重啟之後以 RESTART_CLOSED 收尾，證據是新的 instance。第二趟曾 READY、一位已跨越，之後因
     * AUTHORITY_UNREADABLE 封存：同一個 instance 不結案；重啟之後當站還讀不到時也不結案，讀得到才收尾，收據保留封存原因、通道時間與跨越者。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_close_restart_windows", tickLimit = 2600)
    public void general_ready_restart_closed(TestContext c) {
        var label = "general_ready_restart_closed";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var watch = watchHandoff(e);
            whenReady(e, label, 0, () -> {
                var ready = before(e, watch, M7ExploreFixture.ready(e, 162, now(e)), passable(e), label);
                e.hold(5, () -> requireUntouched(e, ready, "CLOSED_WITHOUT_RESTART（READY）"), () -> {
                    var instance = M7ExploreFixture.restartClosure(e.server);
                    awaitClosed(e, ready, new Close(CloseReason.RESTART_CLOSED, now(e), DoorGoal.OPEN, new RestartClosed(instance, now(e))), OPEN,
                            List.of(List.of(PASSAGE_CLOSED), List.of(PASSAGE_CLOSED)), label + "/READY", () -> { }, () -> restartUnreadable(e, watch, label + "/UNREADABLE"));
                });
            });
        });
    }

    private static void restartUnreadable(HomeEntry e, Handoff watch, String label) {
        var crossed = M7ExploreFixture.crossed(e, M7ExploreFixture.ready(e, 163, now(e)), 0);
        // 封存之後 B 門是關著的（spec 5.6）。
        var sealed = before(e, watch, M7ExploreFixture.sealed(e, crossed, ExploreSeal.AUTHORITY_UNREADABLE), DoorState.CLOSED, label);
        e.hold(5, () -> requireUntouched(e, sealed, "CLOSED_WITHOUT_RESTART（SEALED）"), () -> {
            EntryAuthorityFault.arm(e.c, e.entry, EntryStatus.AUTHORITY_UNREADABLE, e.hooks);
            var instance = M7ExploreFixture.restartClosure(e.server);
            e.hold(5, () -> requireUntouched(e, sealed, "CLOSED_WHILE_UNREADABLE"), () -> {
                EntryAuthorityFault.disarm(e.entry);
                // 封存的列沒有開著的通道；沿 M5、M7，收尾時不再提示。
                awaitClosed(e, sealed, new Close(CloseReason.RESTART_CLOSED, now(e), DoorGoal.OPEN, new RestartClosed(instance, now(e))), OPEN, List.of(List.of(), List.of()), label, () -> { }, e::finish);
            });
        });
    }

    // ---------------------------------------------------------------- latch 與提示

    /**
     * V21、M7 v1.6 A 事件 4：改 B 門失敗時，latch 也已經設好。擋下改門的第一筆寫入，在那一刻取樣：latch 已是真，門還是通道的膜，結案已凍結，沒有收據。退避期間結案保留、門不動；
     * 解除故障之後，以原本凍結的時間收尾，latch 隨 checkpoint 落盤。改門成功時的次序由 {@link #awaitClosed} 在每一種結案核對。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_close_latch_windows", tickLimit = 2400)
    public void general_close_latch_set_before_door_change(TestContext c) {
        var label = "general_close_latch_set_before_door_change";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = new LogCapture("quantumchamber");
            e.hooks.add(capture::close);
            var watch = watchHandoff(e);
            whenReady(e, label, 0, () -> {
                var before = before(e, watch, M7ExploreFixture.crossed(e, M7ExploreFixture.ready(e, 164, now(e)), 0), passable(e), label);
                var membrane = door(e);
                var close = new Close(CloseReason.ALL_CROSSED, now(e), DoorGoal.OPEN, new AllCrossed());
                var fault = DoorWriteFault.failOpens(e.b, e.frame);
                e.hooks.add(fault::close);
                String[] atWrite = {"沒有取樣"};
                fault.observeFirstHit(() -> atWrite[0] = sampled(e));
                M7HomeClosureGameTests.until(c, label + "/first_write", 20, () -> fault.failures() > 0, e.step(() -> {
                    c.assertTrue(atWrite[0].equals("door=" + membrane + " latch=true close=ALL_CROSSED receipt=false"), "LATCH_AFTER_DOOR：改門的第一筆寫入時，latch 已設、結案已凍結：" + atWrite[0]);
                    e.hold(20, () -> {
                        if (!before.row().withClose(close).equals(e.homeRow()) || !door(e).equals(membrane) || watch.checkpoint().calls().size() != before.checkpoints())
                            throw new GameTestException("CLOSE_NOT_KEPT：改門失敗之後保留結案、門不動、不做 checkpoint：" + e.homeRow() + " door=" + door(e) + " checkpoints=" + watch.checkpoint().calls());
                    }, () -> {
                        var warns = capture.matching(Level.WARN, "B 門尚未改為結案目標", before.row().sessionUuid().toString());
                        c.assertTrue(warns.size() == 1, "M8_T9_PRECONDITION：改門失敗記一則 WARN：" + warns.size());
                        fault.close();
                        awaitClosed(e, before, close, OPEN, List.of(List.of()), label, () -> { }, () -> {
                            c.assertTrue(savedLatch(e).equals("true"), "LATCH_NOT_SAVED：收尾時 latch 已隨 checkpoint 落盤：" + savedLatch(e));
                            e.finish();
                        });
                    });
                }), e.step(() -> { throw new GameTestException("CLOSE_NOT_COMPLETED（" + label + "）：20 tick 內沒有走到改門：row=" + e.homeRow()); }));
            });
        });
    }

    /** B Controller 在 region 檔裡的 latch。 */
    private static String savedLatch(HomeEntry e) {
        var dimension = DimensionType.getSaveDirectory(e.b.getRegistryKey(), e.server.getSavePath(WorldSavePath.ROOT));
        try { return M5CollapseDiskEvidence.blockEntityBoolean(dimension, e.frame.controllerPos(), "RearmRequiresPlayerClose"); }
        catch (IOException failure) { throw new GameTestException("讀 B Controller 的已存 NBT 失敗：" + failure); }
    }

    /** spec 5.5、第 10 節：結案時還沒跨越的參與者各收到「量子通道已關閉。」（M5 的 key）恰一則，已跨越的人沒有。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_close_prompts_windows", tickLimit = 2400)
    public void general_close_prompts_use_passage_closed_key(TestContext c) {
        var label = "general_close_prompts_use_passage_closed_key";
        var e = new HomeEntry(c, 3, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var watch = watchHandoff(e);
            whenReady(e, label, 1200, () -> {
                var row = M7ExploreFixture.crossed(e, M7ExploreFixture.ready(e, 165, now(e) - 1200 + REMAINING), 1);
                long expires = row.home().passageExpiresAtGameTime();
                awaitClosed(e, before(e, watch, row, passable(e), label), new Close(CloseReason.EXPIRED, expires, DoorGoal.OPEN, new Expired(expires)), OPEN,
                        List.of(List.of(PASSAGE_CLOSED), List.of(), List.of(PASSAGE_CLOSED)), label, () -> { }, e::finish);
            });
        });
    }

    // ---------------------------------------------------------------- 事件的正式入口

    /**
     * V21 的兩個正式入口，直接呼叫（由開關門與斷電觸發在 T10）。四趟依序：
     * <ol>
     * <li>COLLAPSING、門口淨空：參與者關門（PREPARE）→ 門關上；通道沒有開過，所以沒有提示；</li>
     * <li>READY、有人站在門口：參與者關門（PASSAGE）→ 防夾，改一般開門；</li>
     * <li>READY、B 斷電：ENTRY_STOPPED（LOW）；</li>
     * <li>READY、B 的側牆缺一格：ENTRY_STOPPED（INVALID）當場凍結；收尾要核對當站合法（沿 M7），所以結構修好之後才改門、移除。</li>
     * </ol>
     * 每趟先以不符的階段或訊號呼叫，都不寫入。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_close_entries_windows", tickLimit = 3400)
    public void general_participant_close_and_entry_stopped_entries(TestContext c) {
        var label = "general_participant_close_and_entry_stopped_entries";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var watch = watchHandoff(e);
            whenReady(e, label, 0, () -> {
                var actor = e.player(0);
                var inside = actor.getPos();
                var prepare = before(e, watch, M7ExploreFixture.collapsing(e, 166, now(e)), DoorState.sealed(e.frame.outwardFacing()), label + "/PREPARE");
                participantCloses(e, prepare, DoorPhase.PREPARE, CLOSED, List.of(), label + "/PREPARE", () -> {
                    var passage = before(e, watch, M7ExploreFixture.ready(e, 167, now(e)), passable(e), label + "/PASSAGE");
                    M5GameTestSupport.standInDoorway(actor, e.frame, 3.5, 1, 0.5, 0, 0, Vec3d.ZERO);
                    participantCloses(e, passage, DoorPhase.PASSAGE, OPEN, List.of(PASSAGE_CLOSED), label + "/PASSAGE", () -> {
                        actor.setPosition(inside);
                        entryStops(e, watch, label);
                    });
                });
            });
        });
    }

    private static void participantCloses(HomeEntry e, Before before, DoorPhase phase, String door, List<String> told, String label, Runnable then) {
        var actor = e.player(0);
        var refused = HomeClosure.onParticipantClose(e.server, before.row(), actor, phase == DoorPhase.PREPARE ? DoorPhase.PASSAGE : DoorPhase.PREPARE, now(e));
        requireUntouched(e, before, "WRONG_PHASE_CLOSED（" + label + "）");
        var handled = HomeClosure.onParticipantClose(e.server, before.row(), actor, phase, now(e));
        e.c.assertTrue(refused == DoorUse.REFUSED && handled == DoorUse.HANDLED, "PARTICIPANT_CLOSE_REFUSED（" + label + "）：階段相符的關門由終局 owner 處理：" + refused + " " + handled);
        var evidence = new ParticipantClosed(actor.getUuid(), Phase.valueOf(phase.name()), now(e));
        awaitClosed(e, before, new Close(CloseReason.PARTICIPANT_CLOSED, now(e), DoorGoal.CLOSE_IF_CLEAR_ELSE_OPEN, evidence), door, List.of(told, told), label, () -> { }, then);
    }

    private static void entryStops(HomeEntry e, Handoff watch, String label) {
        var told = List.of(List.of(PASSAGE_CLOSED), List.of(PASSAGE_CLOSED));
        var low = before(e, watch, M7ExploreFixture.ready(e, 168, now(e)), passable(e), label + "/LOW");
        power(e.b, e.frame, false);
        for (var wrong : List.of(EntrySignal.INVALID, EntrySignal.DISABLED)) HomeClosure.onEntryStopped(e.server, low.row(), e.b, wrong, now(e));
        requireUntouched(e, low, "WRONG_SIGNAL_CLOSED（" + label + "/LOW）");
        HomeClosure.onEntryStopped(e.server, low.row(), e.b, EntrySignal.LOW, now(e));
        awaitClosed(e, low, new Close(CloseReason.ENTRY_STOPPED, now(e), DoorGoal.OPEN, new EntryStopped(Signal.LOW, now(e))), OPEN, told, label + "/LOW", () -> { }, () -> {
            power(e.b, e.frame, true);
            var broken = before(e, watch, M7ExploreFixture.ready(e, 169, now(e)), passable(e), label + "/INVALID");
            var membrane = door(e);
            var wall = ChamberGeometry.localToWorld(e.frame, 0, 3, 3);
            var brick = e.b.getBlockState(wall);
            Runnable repair = () -> ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(wall, brick, 3));
            e.hooks.add(repair);
            ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(wall, Blocks.AIR.getDefaultState(), 3));
            HomeClosure.onEntryStopped(e.server, broken.row(), e.b, EntrySignal.LOW, now(e));
            requireUntouched(e, broken, "WRONG_SIGNAL_CLOSED（" + label + "/INVALID）");
            var close = new Close(CloseReason.ENTRY_STOPPED, now(e), DoorGoal.OPEN, new EntryStopped(Signal.INVALID, now(e)));
            HomeClosure.onEntryStopped(e.server, broken.row(), e.b, EntrySignal.INVALID, now(e));
            e.hold(5, () -> {
                if (!broken.row().withClose(close).equals(e.homeRow()) || !door(e).equals(membrane))
                    throw new GameTestException("INVALID_NOT_FROZEN：結構失效當場凍結結案，修好之前不改門、不移除：" + e.homeRow() + " door=" + door(e));
            }, () -> {
                repair.run();
                awaitClosed(e, broken, close, OPEN, told, label + "/INVALID", () -> { }, e::finish);
            });
        });
    }

    // ---------------------------------------------------------------- 選了 HOME 的列

    /**
     * V14(c)：從投影艙出發的 M8 列，真的點 HOME 門選定（列變成 M7 列）。全員回當站之後 A 的紀錄不在了，開服掃描以 ROOT_DESTROYED 停止這一趟。A 在收尾之前就修好，仍以同一個原因與時間收尾：
     * 收據 exact，參與者看到回程已停止。收尾之後也不會自己再出發（{@link #notRevived}）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_close_dead_root_windows", tickLimit = 2600)
    public void home_selected_row_dead_root_closes_root_destroyed(TestContext c) {
        var label = "home_selected_row_dead_root_closes_root_destroyed";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> {
            var root = new M7HomeEntryGameTests.RootFaults(e);
            e.hooks.add(root::restoreAll);
            e.requireStarted();
            e.awaitSuperposition(label, active -> {
                var sid = active.sessionUuid();
                c.assertTrue(active.explore().isPresent(), "M8_T9_PRECONDITION：從投影艙出發的是 M8 列");
                e.walkHome(sid, e.player(0), 11.5);
                M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, e.player(0), M7HomeSelectGameTests.doorCell(e, sid)));
                M7HomeClosureGameTests.until(c, label + "/selected", 300, () -> M7HomeSelectGameTests.selected(e, sid),
                        e.step(() -> M7HomeSelectGameTests.awaitDormant(e, sid, label, () -> deadRoot(e, root, label))), e.timeout(label + "/selected"));
            });
        });
    }

    private static void deadRoot(HomeEntry e, M7HomeEntryGameTests.RootFaults root, String label) {
        var c = e.c;
        var stopped = M7HomeClosureGameTests.withStop(e.homeRow(), RootReason.ROOT_DESTROYED, now(e));
        root.removeRecord();
        HomeRootFence.bootstrap(e.server);
        c.assertTrue(stopped.equals(e.homeRow()), "DEAD_ROOT_NOT_LATCHED：A 的紀錄不在時，已選 HOME 的列以 ROOT_DESTROYED 停止：" + e.homeRow());
        root.restoreRecord();
        var status = HomeEndpointAuthority.checkRoot(e.server, e.root, true);
        c.assertTrue(status == RootStatus.READY, "M8_T9_PRECONDITION：收尾之前 A 已修好：" + status);
        var close = new Close(CloseReason.ROOT_DESTROYED, now(e), DoorGoal.OPEN, new RootStop(RootReason.ROOT_DESTROYED, now(e)));
        awaitClosed(e, before(e, watchHandoff(e), stopped, DoorState.CLOSED, label), close, OPEN, List.of(List.of(RETURN_STOPPED)), label, () -> { }, () -> notRevived(e, label));
    }

    /**
     * 收尾之後開放 B 的協調器，保持 B ticking，由系統關上 B 門：供電、封艙、藥效都符合，只差玩家親手關門。latch 擋著，一個刷新窗口內沒有新的旅程，人留在當站。
     * 開放排在收尾的核對之後，所以不影響「HomePassage 沒有推進過」。
     */
    private static void notRevived(HomeEntry e, String label) {
        var c = e.c;
        Runnable still = () -> {
            var provisional = M7HomeCorridorGameTests.provisionalSid(e.chamber);
            if (provisional != null || M7RearmGameTests.departed(e.server, e.chamber) || !e.inB(e.player(0)))
                throw new GameTestException("DEAD_ROOT_REVIVED：收尾之後沒有新的旅程，人留在當站：provisional=" + provisional + " sessions=" + M7RearmGameTests.sessionsOf(e.server, e.chamber)
                        + " " + e.player(0).getPos());
        };
        M7HomePassageSupport.holdBTicking(e.b, e.frame, e.hooks);
        M7HomeClosureGameTests.until(c, label + "/b_ticking", 400, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
            M7HomePassageSupport.enableEntry(e.b, e.frame, e.hooks);
            c.assertTrue(new ChamberDoorService().applyTarget(e.b, e.frame, DoorState.CLOSED).succeeded(), "M8_T9_PRECONDITION：系統把 B 門關上");
            still.run();
            var ready = new ChamberActivationService().evaluateEntryReadiness(e.b, e.bController);
            c.assertTrue(ready.accepted() && ChamberActivationService.entryPowered(e.b, e.frame.controllerPos()), "M8_T9_PRECONDITION：B 除了 latch 都符合出發條件：" + ready);
            M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "原艙拆除的收尾之後", e::nextTick, still, () -> {
                int comparator = M7HomePassageSupport.comparator(e.b, e.frame);
                c.assertTrue(comparator == 3, "B_NOT_IDLE_AFTER_CLOSURE：收尾之後 B 的比較器是 3（等玩家親手關門）：" + comparator);
                e.finish();
            });
        }), e.step(() -> { throw new GameTestException("ENV_NOT_READY（" + label + "）：400 tick 內 B 的 Controller chunk 沒有開始 ticking"); }));
    }
}
