package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomePassageSupport.power;
import static dev.quantumchamber.gametest.M7HomePassageSupport.useDoor;

import dev.quantumchamber.chamber.ChamberActivationService;
import dev.quantumchamber.chamber.ChamberCollapsePort.DoorUse;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberDoorService.DoorState;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.collapse.CollapseAuthorities;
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
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.dimension.DimensionType;
import org.apache.logging.log4j.Level;

/**
 * M8 T9：經一般門前往另一個宇宙的列，走 M7 的同一套收尾（M8 spec 5.5、7.5、D-5；V21 的終局部分），另驗選了 HOME 的列在原艙拆除時的收尾（V14(c)）。一般門列由 {@link M7ExploreFixture}
 * 經正式的 journal 入口造出，HomePassage 不推進，所以這裡驗的只有回程終局 owner（{@link HomeClosure}）。每個案都以 {@link #awaitClosed} 核對完整的收尾結果。
 * <p>M8 T10：最後一段的列同樣由 {@link M7ExploreFixture} 造出，但交給 HomePassage 真的推進（解析、物化、投影、開通道），驗當站的門在準備與通道期間的行為（D-15；V21 的其餘部分）。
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
    static void whenReady(HomeEntry e, String label, long gameTime, Runnable then) {
        M7HomePassageSupport.holdBTicking(e.b, e.frame, e.hooks);
        var chunks = M7HomeEntryTicketGameTests.homeChunks(e.frame);
        M7HomeClosureGameTests.until(e.c, label + "/b_ready", 1400, () -> now(e) >= gameTime && ChunkSaveCheckpoint.ready(e.b, chunks) && M7HomePassageSupport.entryTicking(e.b, e.frame),
                e.step(then), e.step(() -> {
                    throw new GameTestException("ENV_NOT_READY（" + label + "）：B 沒有就緒，不是收尾的失敗：time=" + now(e) + " ready=" + ChunkSaveCheckpoint.ready(e.b, chunks));
                }));
    }

    /** 這個 SID 的收據，經正式的讀取入口；沒有時是 null。 */
    static HomeSessionRecord receipt(HomeEntry e, UUID sid) {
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
    record Handoff(DoorWriteFault.DoorWatch door, M5TestHooks.ChunkCheckpointProbe checkpoint) {}

    /** 一個案只裝一次。 */
    static Handoff watchHandoff(HomeEntry e) {
        var door = DoorWriteFault.watchDoor(e.b, e.frame, () -> sampled(e));
        e.hooks.add(door::close);
        return new Handoff(door, M5GameTestSupport.installChunkCheckpointProbe(e.c, e.b.getRegistryKey(), 0, call -> handoff(e), e.hooks));
    }

    /**
     * 收尾之前的列；{@code disk} 是它在 journal 檔裡的原文，{@code door} 是當時的 B 門，{@code checkpoints} 是當時已發生的 checkpoint 次數；{@code travelled} 是 HomePassage 推進的旅程
     * （{@link #observed}）。
     */
    record Before(HomeSessionRecord row, NbtCompound disk, String door, Handoff watch, int checkpoints, boolean travelled) {}

    /** 備妥收尾之前的狀態：B 門是 {@code target}、B 沒有 latch、參與者的 HUD 已讀空。之後的門、latch 與提示都來自這次收尾。 */
    private static Before before(HomeEntry e, Handoff watch, HomeSessionRecord row, DoorState target, String label) {
        e.c.assertTrue(new ChamberDoorService().applyTarget(e.b, e.frame, target).succeeded(), "M8_T9_PRECONDITION（" + label + "）：B 門是 " + target);
        M4CandidateTestAccess.set(e.bController, "rearmRequiresPlayerClose", false);
        return snapshot(e, watch, row, false, label);
    }

    /** HomePassage 推進的旅程（M8 T10）：只記錄，不改門與 latch；HUD 同樣先讀空。 */
    static Before observed(HomeEntry e, Handoff watch, HomeSessionRecord row, String label) { return snapshot(e, watch, row, true, label); }

    private static Before snapshot(HomeEntry e, Handoff watch, HomeSessionRecord row, boolean travelled, String label) {
        var disk = M7HomeCorridorGameTests.diskRow(e.server, row.sessionUuid());
        e.c.assertTrue(disk != null && row.equals(e.homeRow()) && row.equals(e.journal.allSessions().get(row.sessionUuid())), "M8_T9_PRECONDITION（" + label + "）：列已 checked：" + e.homeRow());
        for (int i = 0; i < e.f.players.size(); i++) shown(e, i, label + "（收尾之前）");
        watch.door().reset();
        return new Before(row, disk, door(e), watch, watch.checkpoint().calls().size(), travelled);
    }

    private static boolean busy(HomeEntry e) { return ((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(e.server, e.chamber); }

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
     * <li>占用與票都已解除。fixture 的列，HomePassage 從頭到尾沒有碰過這個 SID。</li>
     * </ul>
     * {@code each} 每 tick 執行一次。
     */
    static void awaitClosed(HomeEntry e, Before before, Close close, String door, List<List<String>> told, String label, Runnable each, Runnable then) {
        var c = e.c;
        var sid = before.row().sessionUuid();
        M7HomeClosureGameTests.until(c, label + "/closed", 300, () -> {
            each.run();
            // 真的出發過的旅程另有 runtime 與當站來源票，列移除之後的 tick 才釋放。
            return e.homeRow() == null && !e.journal.allSessions().containsKey(sid) && (!before.travelled() || !busy(e));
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
            int rootTickets = M7HomePassageSupport.rootTickets(e.server, sid), passage = M7HomeProbe.homePassageTicks(sid);
            c.assertTrue(!busy(e) && rootTickets == 0 && HomeEntryTickets.lease(e.server, sid).isEmpty() && passage > 0 == before.travelled(),
                    "CLOSE_RESIDUE（" + label + "）：占用與票都已解除，HomePassage 只推進該推進的列：busy=" + busy(e) + " rootTickets=" + rootTickets + " passage=" + passage);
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

    // ---------------------------------------------------------------- M8 T10：HomePassage 推進的當站門

    private static final String BUSY = "message.quantumchamber.m7.chamber_busy", CONTROLLER_PASSAGE = "message.quantumchamber.m8.controller_passage",
            TRANSFER_FAILED = "message.quantumchamber.m7.transfer_failed", ARRIVED_NEW = "message.quantumchamber.m5.arrived_new";

    /** HomePassage 推進的一趟：目前的列、目的世界，以及擋住目的世界 checkpoint 的鉤子（只有停在 PREPARE 的有）。 */
    record Station(HomeSessionRecord row, ServerWorld destination, M5TestHooks.EntityStorageHold hold) {
        UUID sid() { return row.sessionUuid(); }
    }

    private static boolean sealed(HomeEntry e) { return M7HomePassageSupport.doorIs(e.b, e.frame, DoorState.sealed(e.frame.outwardFacing())); }
    private static boolean opened(HomeEntry e) { return M7HomePassageSupport.doorIs(e.b, e.frame, passable(e)); }
    private static boolean holdsDestination(HomeEntry e, Station station) {
        return M5GameTestSupport.destinationTickets(station.destination(), station.sid()).keySet().equals(M5GameTestSupport.preloadArea(e.frame));
    }

    /** 造出全員已返還的 COLLAPSING，交給 HomePassage：目的宇宙物化之後先執行 {@code first}，再生成地形。 */
    static void travel(HomeEntry e, int slot, String label, Consumer<ServerWorld> first, Consumer<Station> then) {
        whenReady(e, label, 0, () -> {
            var row = M7ExploreFixture.collapsing(e, slot, now(e));
            M7HomePassageSupport.enableHomePassage(row.sessionUuid(), e.hooks);
            M7ExploreFixture.awaitDestination(e, M7ExploreFixture.destination(row), 100, label, () -> { }, world -> {
                first.accept(world);
                M7ExploreFixture.generate(e, world);
                then.accept(new Station(row, world, null));
            });
        });
    }

    /** 停在 PREPARE：投影還沒寫入，entity storage 被擋住（M8 T12A 起，投影艙第一次出現之前先等它），當站的門是 sealed 膜，目的世界的票已取，列沒有變。 */
    static void prepare(HomeEntry e, int slot, String label, Consumer<Station> then) {
        var hold = new M5TestHooks.EntityStorageHold[1];
        travel(e, slot, label, world -> hold[0] = M5GameTestSupport.holdEntityStorage(e.c, world, M7HomeEntryTicketGameTests.homeChunks(e.frame), e.hooks), station -> {
            var held = new Station(station.row(), station.destination(), hold[0]);
            awaitPrepared(e, held, label, () -> then.accept(held));
        });
    }

    private static void awaitPrepared(HomeEntry e, Station station, String label, Runnable then) {
        int hits = station.hold().hits();
        M7HomeClosureGameTests.until(e.c, label + "/prepare", 600, () -> station.hold().hits() > hits && sealed(e), e.step(() -> {
            e.c.assertTrue(station.row().equals(e.homeRow()) && holdsDestination(e, station), "PREPARE_WRONG（" + label + "）：PREPARE 期間列不變、持有目的世界的票：" + e.homeRow());
            then.run();
        }), e.step(() -> { throw new GameTestException("PREPARE_NOT_REACHED（" + label + "）：沒有進到 PREPARE：row=" + e.homeRow() + " door=" + door(e) + " hold=" + station.hold().hits()); }));
    }

    /** 走到通道開啟；參與者的 HUD 已讀空。 */
    static void openPassage(HomeEntry e, int slot, String label, Consumer<Station> then) {
        travel(e, slot, label, world -> { }, station -> M7ExploreFixture.awaitReady(e, station.sid(), label, () -> { }, ready -> {
            for (int i = 0; i < e.f.players.size(); i++) shown(e, i, label + "（通道開啟）");
            then.accept(new Station(ready, station.destination(), null));
        }));
    }

    /** 甲親手關當站的門：這一趟以 PARTICIPANT_CLOSED 收尾，門口淨空所以門關上，目的世界的票釋放。 */
    private static void closeByDoor(HomeEntry e, Handoff watch, Station station, Phase phase, List<String> told, String label) {
        var before = observed(e, watch, station.row(), label);
        var actor = e.player(0);
        var close = new Close(CloseReason.PARTICIPANT_CLOSED, now(e), DoorGoal.CLOSE_IF_CLEAR_ELSE_OPEN, new ParticipantClosed(actor.getUuid(), phase, now(e)));
        e.c.assertTrue(useDoor(e.b, e.frame, actor), "PARTICIPANT_CLOSE_REFUSED（" + label + "）：參與者關門由終局 owner 處理");
        awaitClosed(e, before, close, CLOSED, List.of(told, told), label, () -> { }, () -> M7ExploreFixture.awaitGone(e, station.sid(), station.destination(), label, e::finish));
    }

    /** V21、D-15：準備期間參與者關當站的門，結束這一趟。通道沒有開過，所以沒有提示。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_door_prepare_close_windows", tickLimit = 3000)
    public void general_prepare_participant_close_via_door(TestContext c) {
        var label = "general_prepare_participant_close_via_door";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var watch = watchHandoff(e);
            prepare(e, 170, label, station -> closeByDoor(e, watch, station, Phase.PREPARE, List.of(), label));
        });
    }

    /** V21、D-15：通道期間參與者關當站的門，結束這一趟；沒有跨越的人都看到通道已關閉。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_door_ready_close_windows", tickLimit = 3200)
    public void general_ready_participant_close_via_door(TestContext c) {
        var label = "general_ready_participant_close_via_door";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var watch = watchHandoff(e);
            openPassage(e, 171, label, station -> closeByDoor(e, watch, station, Phase.PASSAGE, List.of(PASSAGE_CLOSED), label));
        });
    }

    /** V21：通道期間當站斷電，HomePassage 交給終局 owner，以 ENTRY_STOPPED（LOW）收尾，門開著。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_door_ready_low_windows", tickLimit = 3200)
    public void general_ready_power_loss_entry_stopped(TestContext c) {
        var label = "general_ready_power_loss_entry_stopped";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var watch = watchHandoff(e);
            openPassage(e, 172, label, station -> {
                var before = observed(e, watch, station.row(), label);
                power(e.b, e.frame, false);
                awaitClosed(e, before, new Close(CloseReason.ENTRY_STOPPED, now(e), DoorGoal.OPEN, new EntryStopped(Signal.LOW, now(e))), OPEN, List.of(List.of(PASSAGE_CLOSED)), label, () -> { },
                        () -> M7ExploreFixture.awaitGone(e, station.sid(), station.destination(), label, e::finish));
            });
        });
    }

    /**
     * V21：通道期間當站的側牆缺一格，當場凍結 ENTRY_STOPPED（INVALID）。收尾要核對當站合法，所以修好之前列與門都保留；HomePassage 已經交出，目的世界的票先釋放。修好之後以凍結的時間收尾。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_door_ready_invalid_windows", tickLimit = 3200)
    public void general_ready_structure_invalid_entry_stopped(TestContext c) {
        var label = "general_ready_structure_invalid_entry_stopped";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var watch = watchHandoff(e);
            openPassage(e, 173, label, station -> {
                var before = observed(e, watch, station.row(), label);
                var wall = ChamberGeometry.localToWorld(e.frame, 0, 3, 3);
                var brick = e.b.getBlockState(wall);
                Runnable repair = () -> ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(wall, brick, 3));
                e.hooks.add(repair);
                ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(wall, Blocks.AIR.getDefaultState(), 3));
                var close = new Close(CloseReason.ENTRY_STOPPED, now(e), DoorGoal.OPEN, new EntryStopped(Signal.INVALID, now(e)));
                int[] ticks = {0};
                e.hold(6, () -> {
                    if (!station.row().withClose(close).equals(e.homeRow()) || !opened(e)) throw new GameTestException("INVALID_NOT_FROZEN：當場凍結結案，修好之前不改門、不移除：" + e.homeRow() + " door=" + door(e));
                    if (++ticks[0] > 2 && !M5GameTestSupport.destinationTickets(station.destination(), station.sid()).isEmpty())
                        throw new GameTestException("DESTINATION_TICKET_LEAKED（" + label + "）：交給終局 owner 之後，目的世界的票要釋放");
                }, () -> {
                    repair.run();
                    awaitClosed(e, before, close, OPEN, List.of(List.of(PASSAGE_CLOSED)), label, () -> { }, () -> M7ExploreFixture.awaitGone(e, station.sid(), station.destination(), label, e::finish));
                });
            });
        });
    }

    /** 外人對當站的 {@code pos} 互動：不受理，門與列不變，提示恰為 {@code told}。 */
    private static void requireRefused(HomeEntry e, ConnectedGameTestPlayer visitor, BlockPos pos, List<String> told, String label) {
        var row = e.homeRow();
        var was = door(e);
        M7HomeEntryGameTests.hud(e.c, visitor, label + "（互動之前）");
        var used = M5GameTestSupport.interact(e.b, pos, visitor.player());
        var overlays = M7HomeEntryGameTests.hud(e.c, visitor, label + "（互動之後）").overlays();
        e.c.assertTrue(!used.isAccepted() && was.equals(door(e)) && row != null && row.equals(e.homeRow()), "OUTSIDER_NOT_REFUSED（" + label + "）：外人不能開關當站的門：" + used + " " + was + "→" + door(e) + " " + e.homeRow());
        e.c.assertTrue(overlays.equals(told), "OUTSIDER_PROMPT_WRONG（" + label + "）：提示恰為 " + told + "：" + overlays);
    }

    /**
     * V21、D-15：準備與通道期間，當站的門由這一趟擁有。外人在艙外、艙內按門都被拒絕，看到這座艙已有旅程進行中；他在艙內時，膜在下一個 tick 讓開成一般開門，仍不能關；他離開之後膜恢復。
     * 目的端投影完成、但 discovery 有未確認的寫入時，不開通道（M5 spec §10.2 的檢查一般門列也要過）；收斂之後才開。通道開啟之後，他按門還是被拒絕；按 Controller 另外看到艙體維持封鎖。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_door_outsiders_windows", tickLimit = 3800)
    public void general_owned_door_refuses_outsiders(TestContext c) {
        var label = "general_owned_door_refuses_outsiders";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var visitor = M7ExploreFixture.visitor(e);
            var panel = ChamberGeometry.localToWorld(e.frame, 3, 3, 0);
            prepare(e, 174, label, station -> {
                M7ExploreFixture.place(e, visitor, e.b, M7ExploreFixture.front(e));
                requireRefused(e, visitor, panel, List.of(BUSY), label + "/PREPARE 艙外");
                M7ExploreFixture.place(e, visitor, e.b, Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(e.frame, 4, 1, 3)));
                requireRefused(e, visitor, panel, List.of(BUSY), label + "/PREPARE 艙內");
                e.nextTick(() -> {
                    c.assertTrue(door(e).equals(OPEN), "MEMBRANE_TRAPS_OUTSIDER：外人在艙內時，膜在下一個 tick 讓開成一般開門：" + door(e));
                    requireRefused(e, visitor, panel, List.of(BUSY), label + "/PREPARE 艙內、一般開門");
                    M7ExploreFixture.place(e, visitor, e.b, M7ExploreFixture.front(e));
                    e.nextTick(() -> {
                        c.assertTrue(sealed(e), "MEMBRANE_NOT_RESTORED：外人離開之後，下一個 tick 恢復 sealed 膜：" + door(e));
                        var converge = M7ExploreFixture.unconfirm(e, CollapseAuthorities.Authority.DISCOVERY);
                        station.hold().release();
                        M7HomeClosureGameTests.until(c, label + "/projected", 200, () -> M7ExploreFixture.projection(e, M7ExploreFixture.destination(station.row())).equals("COMPLETE"), e.step(() -> e.hold(10, () -> {
                            if (!station.row().equals(e.homeRow()) || !sealed(e)) throw new GameTestException("READY_BEFORE_AUTHORITIES：discovery 還沒確認，不開通道：" + door(e) + " " + e.homeRow());
                        }, () -> {
                            converge.run();
                            M7ExploreFixture.awaitReady(e, station.sid(), label, () -> { }, ready -> {
                                requireRefused(e, visitor, panel, List.of(BUSY), label + "/READY 門");
                                requireRefused(e, visitor, e.frame.controllerPos(), List.of(BUSY, CONTROLLER_PASSAGE), label + "/READY Controller");
                                M7ExploreFixture.finishTrip(e, 0, station.destination(), label, e::finish);
                            });
                        })), e.timeout(label + "/projected"));
                    });
                });
            });
        });
    }

    /** V21：準備期間門口有 entity 時，膜在下一個 tick 讓開成一般開門；entity 離開之後，下一個 tick 恢復。列與目的世界的準備不受影響。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_door_membrane_yields_windows", tickLimit = 3000)
    public void general_membrane_yields_to_doorway_entity(TestContext c) {
        var label = "general_membrane_yields_to_doorway_entity";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> prepare(e, 175, label, station -> {
            var stand = new ArmorStandEntity(EntityType.ARMOR_STAND, e.b);
            stand.setNoGravity(true);
            var spot = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(e.frame, 3, 2, 0));
            stand.refreshPositionAndAngles(spot.x, spot.y, spot.z, 0, 0);
            c.assertTrue(e.b.spawnEntity(stand), "M8_T10_FIXTURE：門口放一個盔甲座");
            e.hooks.add(stand::discard);
            e.hold(5, () -> {
                if (!door(e).equals(OPEN) || !station.row().equals(e.homeRow()) || !holdsDestination(e, station))
                    throw new GameTestException("MEMBRANE_NOT_YIELDED：門口有 entity 時，從下一個 tick 起是一般開門，準備不受影響：" + door(e) + " " + e.homeRow());
            }, () -> {
                stand.discard();
                e.nextTick(() -> {
                    c.assertTrue(sealed(e), "MEMBRANE_NOT_RESTORED：entity 離開之後，下一個 tick 恢復 sealed 膜：" + door(e));
                    M7ExploreFixture.finishTrip(e, 0, station.destination(), label, e::finish);
                });
            });
        }));
    }

    /** 擁有期間之外（V21）：外人與甲各把當站的門關上、再打開，都照一般門切換；列不變、沒有結案，也沒有「已有旅程進行中」。 */
    private static void requirePlainDoor(HomeEntry e, ConnectedGameTestPlayer visitor, Station station, String label) {
        M7ExploreFixture.place(e, visitor, e.b, M7ExploreFixture.front(e));
        for (var user : List.of(visitor, e.f.players.getFirst())) {
            var who = user == visitor ? "外人" : "甲";
            M7HomeEntryGameTests.hud(e.c, user, label + "（按門之前）");
            for (var expected : List.of(CLOSED, OPEN)) {
                boolean used = useDoor(e.b, e.frame, user.player());
                e.c.assertTrue(used && door(e).equals(expected) && station.row().equals(e.homeRow()) && station.row().equals(e.journal.allSessions().get(station.sid())) && receipt(e, station.sid()) == null,
                        "WAITING_DOOR_INTERCEPTED（" + label + "）：等待期間" + who + "按門照一般門切換成 " + expected + "，不結案：" + used + " " + door(e) + " " + e.homeRow());
            }
            var overlays = M7HomeEntryGameTests.hud(e.c, user, label + "（按門之後）").overlays();
            e.c.assertTrue(!overlays.contains(BUSY), "WAITING_DOOR_BUSY（" + label + "）：等待期間" + who + "按門沒有「已有旅程進行中」：" + overlays);
        }
        M7ExploreFixture.place(e, visitor, e.a, M7ExploreFixture.front(e));
    }

    /**
     * V21、D-32：準備期間當站斷電，退回等待：門是一般開門、目的世界的票釋放、列不變。等待期間不擁有門（{@link #requirePlainDoor}）。復電之後沒有人重新進艙，就不續做。甲走出再走進艙時，
     * 當站權威還無法判斷：照樣進入 PREPARE、套膜，只是不碰目的端；權威恢復之後續做到通道開啟，目的地不變。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_door_prepare_low_windows", tickLimit = 4200)
    public void general_prepare_power_loss_waits_then_resumes(TestContext c) {
        var label = "general_prepare_power_loss_waits_then_resumes";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var visitor = M7ExploreFixture.visitor(e);
            prepare(e, 176, label, station -> {
                power(e.b, e.frame, false);
                Runnable waiting = () -> {
                    if (!door(e).equals(OPEN) || !station.row().equals(e.homeRow()) || !M5GameTestSupport.destinationTickets(station.destination(), station.sid()).isEmpty())
                        throw new GameTestException("PREPARE_NOT_PAUSED：當站斷電之後門是一般開門、目的世界的票釋放、列不變：" + door(e) + " " + e.homeRow());
                };
                e.hold(5, waiting, () -> {
                    requirePlainDoor(e, visitor, station, label);
                    power(e.b, e.frame, true);
                    e.hold(20, waiting, () -> {
                        M7HomePassageSupport.moveLive(e, 0, e.a, M7HomePassageSupport.OUTSIDE_A, "甲離開當站");
                        e.hold(3, waiting, () -> reenter(e, station, label));
                    });
                });
            });
        });
    }

    private static void reenter(HomeEntry e, Station station, String label) {
        // UNKNOWN 不是失效，不會封存；D-32 要求這時也進得了 PREPARE。
        EntryAuthorityFault.arm(e.c, e.entry, EntryStatus.UNKNOWN, e.hooks);
        M7HomePassageSupport.moveLive(e, 0, e.b, M7HomePassageSupport.INSIDE_B, "甲回到當站艙內");
        M7HomeClosureGameTests.until(e.c, label + "/gate", 20, () -> sealed(e), e.step(() -> e.hold(5, () -> {
            if (!sealed(e) || !station.row().equals(e.homeRow()) || !M5GameTestSupport.destinationTickets(station.destination(), station.sid()).isEmpty())
                throw new GameTestException("DESTINATION_BEFORE_AUTHORITY：當站權威無法判斷時留在 PREPARE、膜照常，不碰目的端：" + door(e) + " " + e.homeRow());
        }, () -> {
            EntryAuthorityFault.disarm(e.entry);
            awaitPrepared(e, station, label + "/again", () -> {
                station.hold().release();
                M7ExploreFixture.awaitReady(e, station.sid(), label, () -> { }, ready -> {
                    e.c.assertTrue(M7ExploreFixture.destination(ready).equals(M7ExploreFixture.destination(station.row())) && M5GameTestSupport.projectionMismatches(station.destination(), e.frame, false).isEmpty(),
                            "RESUMED_ELSEWHERE：續做的是同一個目的宇宙，投影完整：" + ready);
                    M7ExploreFixture.finishTrip(e, 0, station.destination(), label, e::finish);
                });
            });
        })), e.step(() -> { throw new GameTestException("GATE_WAITS_FOR_AUTHORITY：進入 PREPARE 的閘門只看物理訊號，不等當站權威：" + door(e) + " " + e.homeRow()); }));
    }

    /**
     * V21、D-30：甲跨越的原生移動被拒、已回滾：人留在當站，Crossed 不變，看到傳送失敗恰一則，沒有到達提示；乙沒有收到提示。通道還開著。接著兩人同一個 tick 越過中線，甲的 Crossed 寫出失敗、待確認：
     * 甲已在目的宇宙，乙這個 tick 不傳送。收斂之後乙再走一次就到，收據依序是甲、乙。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_door_rollback_windows", tickLimit = 3400)
    public void general_transfer_rollback_sends_transfer_failed(TestContext c) {
        var label = "general_transfer_rollback_sends_transfer_failed";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> openPassage(e, 177, label, station -> {
            var fault = M5GameTestSupport.installNativeMoveFault(c, e.player(0).getUuid(), station.destination().getRegistryKey(), 1, 0, e.hooks);
            M7ExploreFixture.stepAcross(e, 0, 0, 0, () -> {
                var refused = M7HomeEntryGameTests.hud(c, e.f.players.getFirst(), label + "（回滾之後）");
                c.assertTrue(fault.destinationHits() == 1 && fault.otherHits() == 0, "M8_T10_PRECONDITION：往目的宇宙的移動被拒一次，回滾成功：" + fault.hits());
                c.assertTrue(M7HomePassageSupport.inWorld(e.player(0), e.b) && station.row().equals(e.homeRow()) && opened(e), "ROLLBACK_WRONG：回滾之後人留在當站，列與通道不變：" + e.homeRow());
                c.assertTrue(refused.overlays().equals(List.of(TRANSFER_FAILED)) && refused.titles().isEmpty(), "ROLLBACK_PROMPT_WRONG：看到傳送失敗恰一則，沒有到達提示：" + refused);
                M7ExploreFixture.requireNotTold(e, 1, label + "（甲回滾之後的乙）");
                M5TestHooks.NATIVE_MOVE_FAULT.remove(fault);
                crossTogether(e, station, label);
            });
        }));
    }

    private static void crossTogether(HomeEntry e, Station station, String label) {
        var c = e.c;
        var first = e.player(0).getUuid();
        var writes = M7HomePassageSupport.watchWrites(c, e.pages, station.sid(), 0, e.hooks);
        writes.failCrossed = 1;
        M7ExploreFixture.stepAcross(e, List.of(0, 1), 0, 0, () -> {
            var seen = M7HomeEntryGameTests.hud(c, e.f.players.getFirst(), label + "（兩人一起走）");
            c.assertTrue(M7ExploreFixture.arrived(e, 0, station.destination()) && seen.titles().equals(M5GameTestSupport.arrivalTitle(ARRIVED_NEW)), "ROLLBACK_NOT_RETRIED：甲再走一次就到目的宇宙："
                    + e.player(0).getServerWorld().getRegistryKey().getValue() + " " + seen);
            c.assertTrue(writes.crossedAttempts >= 1 && station.row().equals(e.homeRow()), "M8_T10_PRECONDITION：甲的 Crossed 寫出失敗、待確認：" + writes.crossedAttempts + " " + e.homeRow());
            // G2 J1（spec 6.2「寫入沒有確認時不記」）：甲已在目的宇宙，但 Crossed 待確認，紀錄裡沒有目的宇宙。
            var destination = M7ExploreFixture.destination(station.row()).value();
            c.assertTrue(ExplorationGameTestSupport.journalOf(e.player(0)).find(destination).isEmpty(), "JOURNAL_RECORDED_A_PENDING_CROSSING：Crossed 待確認時不記到達："
                    + ExplorationGameTestSupport.journalOf(e.player(0)));
            c.assertTrue(M7HomePassageSupport.inWorld(e.player(1), e.b), "CROSSED_UNCONFIRMED_CONTINUED：甲的 Crossed 確認之前，乙不傳送：" + e.player(1).getServerWorld().getRegistryKey().getValue());
            M7HomePassageSupport.moveLive(e, 1, e.b, M7HomePassageSupport.INSIDE_B, "乙回到當站艙內");
            M7HomeClosureGameTests.until(c, label + "/crossed_converged", 400, () -> M7ExploreFixture.withCrossed(station.row(), List.of(first)).equals(e.homeRow()) && !e.journal.rollForwardPending(station.sid()),
                    e.step(() -> M7ExploreFixture.stepAcross(e, 1, 0, 0, () -> {
                        c.assertTrue(M7ExploreFixture.arrived(e, 1, station.destination()), "SECOND_NOT_CROSSED：收斂之後乙照常跨越：" + e.player(1).getServerWorld().getRegistryKey().getValue());
                        M7ExploreFixture.awaitGone(e, station.sid(), station.destination(), label, () -> {
                            var receipt = receipt(e, station.sid());
                            c.assertTrue(receipt != null && receipt.home().closeIntent() instanceof Close close && close.reason() == CloseReason.ALL_CROSSED && receipt.state() == SessionState.PASSAGE_READY
                                    && receipt.home().crossed().equals(List.of(first, e.player(1).getUuid())), "RECEIPT_WRONG：全員跨越之後以 ALL_CROSSED 收尾，依跨越的次序：" + receipt);
                            e.finish();
                        });
                    })), e.timeout(label + "/crossed_converged"));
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
