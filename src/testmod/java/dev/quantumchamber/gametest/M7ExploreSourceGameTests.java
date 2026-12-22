package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomePassageSupport.door;

import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberDoorService.DoorState;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus;
import dev.quantumchamber.collapse.HomePassage;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.gametest.M7HomeDoorGameTests.EntryAuthorityFault;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal;
import dev.quantumchamber.persistence.M7CapacityFixture;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.persistence.SessionRecoveryState.TerminalResult;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import org.apache.logging.log4j.Level;

/**
 * M8 T12：從投影艙 B 選了「留在這裡」的列，收尾、退避、重做、封存與重試（M8 spec 5.2、D-5、D-31、D-32、D-33；V09、V15）。第一案從正式出發開始；其他案由 {@link M7ExploreFixture} 經正式的
 * journal 入口造到 COLLAPSING，再交給 HomePassage 推進。
 */
public final class M7ExploreSourceGameTests implements FabricGameTest {
    private static final String COLLAPSED = "message.quantumchamber.m5.collapsed", CLOSED = "CLOSED/NONE", OPEN = "OPEN/NONE";

    private static M7HomeEntryGameTests.Hud hud(HomeEntry e, int index, String where) { return M7HomeEntryGameTests.hud(e.c, e.f.players.get(index), where); }

    /**
     * 這個 SID 的 checked 移除：寫出開頭 current 已沒有它、flushed 還有。{@link #failing} 時在寫出之前丟出（spec V09 的 (a)）；其他寫出照常，原生存檔不經過這裡。
     */
    private static final class Removal implements Consumer<SessionRecoveryState> {
        private final UUID sid;
        private final Runnable seen;
        boolean failing;
        int attempts;

        Removal(UUID sid, Runnable seen) {
            this.sid = sid;
            this.seen = seen;
        }

        @Override public void accept(SessionRecoveryState journal) {
            if (journal.allSessions().containsKey(sid) || !journal.allFlushedSessions().containsKey(sid)) return;
            attempts++;
            seen.run();
            if (failing) throw new IllegalStateException("M8_T12_REMOVAL_FAULT：testmod 讓這次移除在寫出之前失敗");
        }
    }

    /** 從這裡開始，這個 SID 的移除都在寫出之前失敗，直到 {@link Removal#failing} 改成假。失敗收尾先拿掉它，殘留的列才移除得掉。 */
    private static Removal blockRemoval(HomeEntry e, UUID sid) {
        var removal = M5GameTestSupport.installFlushProbe(e.c, new Removal(sid, () -> { }), e.hooks);
        removal.failing = true;
        e.beforeClose(() -> M5TestHooks.FLUSH_PROBE.remove(removal));
        return removal;
    }

    /** production 才能建的一次性 proof；這裡以反射建，直接呼叫移除入口。 */
    private static HomePassage.HomeSourceProof proof(MinecraftServer server, int tick, HomeSessionRecord row) {
        try {
            var constructor = HomePassage.HomeSourceProof.class.getDeclaredConstructor(MinecraftServer.class, int.class, HomeSessionRecord.class);
            constructor.setAccessible(true);
            return constructor.newInstance(server, tick, row);
        } catch (ReflectiveOperationException failure) { throw new GameTestException("HomeSourceProof 反射建立失敗：" + failure); }
    }

    /** B 的每一次原生 checkpoint；{@code seen} 在存檔之前執行，前 {@code failures} 次存檔失敗。 */
    private static M5TestHooks.ChunkCheckpointProbe saves(HomeEntry e, int failures, Runnable seen) {
        return M5GameTestSupport.installChunkCheckpointProbe(e.c, e.b.getRegistryKey(), failures, call -> {
            seen.run();
            return door(e.b, e.frame);
        }, e.hooks);
    }

    /**
     * B 就緒、Controller 也完成載入同步之後，造出全員已返還、已提交「留在這裡」的列；還沒有交給 HomePassage。甲在艙內，B 有電、門關著，HUD 已讀空。
     * 等載入同步：B 可能在 0 tick 就就緒，同步時的刷新要落在列建立之前，之後每個 tick 的 Controller 狀態才固定。
     */
    private static void staying(HomeEntry e, int slot, String label, Consumer<HomeSessionRecord> then) {
        M7ExploreDoorGameTests.whenReady(e, label, 0, () -> M7HomeClosureGameTests.until(e.c, label + "/b_synced", 20, () -> M7HomePassageSupport.loadSynced(e.bController), e.step(() -> {
            var row = M7ExploreFixture.collapsing(e, slot, e.server.getOverworld().getTime(), QuantumCandidate.Source.class);
            e.c.assertTrue(door(e.b, e.frame).equals(CLOSED) && e.inB(e.player(0)), "M8_T12_PRECONDITION：B 門關著、甲在艙內：" + door(e.b, e.frame));
            hud(e, 0, label + "（推進之前）");
            then.accept(row);
        }), e.timeout(label + "/b_synced")));
    }

    private static boolean checked(HomeEntry e, HomeSessionRecord row) { return row.equals(e.homeRow()) && row.equals(e.journal.allSessions().get(row.sessionUuid())); }

    /**
     * 等這一列收完：移除讀回，整座艙解除占用。B 門是一般開門，沒有收據、沒有 latch，每位參與者看到「量子態塌縮。」恰一則；HUD 要先讀空。逾時以 {@code marker} 失敗。
     */
    private static void awaitFinished(HomeEntry e, UUID sid, int bound, String marker, String label, Runnable then) {
        M7HomeClosureGameTests.until(e.c, label + "/finished", bound, () -> e.homeRow() == null && !e.journal.allSessions().containsKey(sid)
                && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(e.server, e.chamber), e.step(() -> {
            e.c.assertTrue(door(e.b, e.frame).equals(OPEN), "SOURCE_DOOR_WRONG（" + label + "）：收完之後 B 門是一般開門：" + door(e.b, e.frame));
            e.c.assertTrue(M7ExploreDoorGameTests.receipt(e, sid) == null && !e.bController.rearmRequiresPlayerClose(), "SOURCE_LEFT_CLOSE_TRACES（" + label + "）：不留收據，不上 latch");
            for (int i = 0; i < e.f.players.size(); i++) {
                var seen = hud(e, i, label + "（收完之後）");
                e.c.assertTrue(seen.overlays().equals(List.of(COLLAPSED)) && seen.titles().isEmpty(), "COLLAPSED_PROMPT（" + label + "）：第 " + (i + 1) + " 位看到量子態塌縮恰一則：" + seen);
            }
            e.assertNoSourceTicket(sid);
            then.run();
        }), e.step(() -> { throw new GameTestException(marker + "（" + label + "）：這一列沒有收完：" + e.homeRow() + " door=" + door(e.b, e.frame)); }));
    }

    /**
     * V09：兩人從 B 正式出發，甲選「留在這裡」的門。全員返還、走廊還沒清完之前，B 有電也不收尾。這時 B 斷電：清完之後閘門不成立，列停著、門不動；1.3.3 S11（H1-1）：恢復供電之後兩人留在艙內、不必走出再走進，自動收尾。收尾
     * 依序是改門、原生存檔、在 guard 內移除，最後才有提示。四份宇宙權威的檔案與內容都不變，A 沒有被碰過。等待期間另核：別種移除入口、前一個 tick 的 proof、沒有 proof，都移除不了它。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_source_close_windows", tickLimit = 2600)
    public void source_closes_door_checkpoint_then_removes(TestContext c) {
        var label = "source_closes_door_checkpoint_then_removes";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> M7ExploreCorridorGameTests.corridor(e, label, sid -> {
            var authorities = M7HomePassageSupport.stores(e.server);
            M7ExploreCorridorGameTests.select(e, sid, 0, M7ExploreCorridorGameTests.approach(e, sid, 0, QuantumCandidate.Source.class), label);
            M7HomeClosureGameTests.until(c, label + "/committed", 60, () -> M7HomePassageSupport.collapsing(e.homeRow(), e.journal, sid), e.step(() -> returnWithPower(e, sid, authorities, label)),
                    e.step(() -> { throw new GameTestException("SOURCE_NOT_COMMITTED（" + label + "）：選定之後沒有提交塌縮：" + e.homeRow()); }));
        }));
    }

    /** 門的第一格改變、B 的原生存檔、這一列的移除，三個取樣點依序寫進 {@code events}。 */
    private static DoorWriteFault.DoorWatch watch(HomeEntry e, UUID sid, List<String> events) {
        var watch = DoorWriteFault.watchDoor(e.b, e.frame, () -> {
            events.add("door row=" + (e.homeRow() != null));
            return "seen";
        });
        e.hooks.add(watch::close);
        saves(e, 0, () -> events.add("save door=" + door(e.b, e.frame)));
        M5GameTestSupport.installFlushProbe(e.c, new Removal(sid, () -> events.add("remove door=" + door(e.b, e.frame) + " guard=" + e.pages.operationInProgress(sid))), e.hooks);
        return watch;
    }

    private static void returnWithPower(HomeEntry e, UUID sid, Map<String, Object> authorities, String label) {
        var events = new ArrayList<String>();
        var watch = watch(e, sid, events);
        M7HomeClosureGameTests.until(e.c, label + "/returned", 400, () -> {
            var row = e.homeRow();
            if (row == null || !events.isEmpty()) throw new GameTestException("SOURCE_ADVANCED_BEFORE_RETURN（" + label + "）：還沒返還、清完走廊就不收尾：" + events + " " + row);
            return row.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned) && !row.spaceLeases().isEmpty();
        }, e.step(() -> {
            M7HomePassageSupport.power(e.b, e.frame, false);
            M7HomeClosureGameTests.until(e.c, label + "/cleaned", 600, () -> {
                if (e.homeRow() == null) throw new GameTestException("SOURCE_ADVANCED_WITHOUT_GATE（" + label + "）：B 沒有電，走廊一清完就收掉了");
                return M7HomePassageSupport.cleanedCollapsing(e.homeRow(), e.journal, e.pages, sid);
            }, e.step(() -> waitForPower(e, e.homeRow(), watch, events, authorities, label)), e.step(() -> { throw new GameTestException("SOURCE_NOT_CLEANED（" + label + "）：返還之後走廊要清完：" + e.homeRow() + " " + e.spaceDiagnostics(sid)); }));
        }), e.step(() -> { throw new GameTestException("SOURCE_NOT_RETURNED（" + label + "）：選了留在這裡也要全員回 B：" + e.homeRow() + " " + e.spaceDiagnostics(sid)); }));
    }

    private static void waitForPower(HomeEntry e, HomeSessionRecord row, DoorWriteFault.DoorWatch watch, List<String> events, Map<String, Object> authorities, String label) {
        var c = e.c;
        var sid = row.sessionUuid();
        c.assertTrue(row.explore().orElseThrow().destination() instanceof HomeSessionRecord.Destination.Source, "SOURCE_DESTINATION_WRONG（" + label + "）：目的地是留在這裡：" + row);
        for (int i = 0; i < 2; i++) {
            var seen = hud(e, i, label + "（回到 B）").overlays();
            c.assertTrue(e.inB(e.player(i)) && Collections.frequency(seen, COLLAPSED) == 1, "COMMIT_PROMPT（" + label + "）：第 " + (i + 1) + " 位回到 B，提交時看到量子態塌縮恰一則：" + seen);
        }
        // 清走廊的 checkpoint 也存 B；從這裡重新記。
        var cleaning = List.copyOf(events);
        c.assertTrue(cleaning.stream().allMatch(("save door=" + CLOSED)::equals), "SOURCE_ADVANCED_WITHOUT_GATE（" + label + "）：清走廊期間 B 只有存檔，門不動：" + cleaning);
        events.clear();
        watch.reset();
        Runnable waiting = () -> {
            if (!checked(e, row) || !door(e.b, e.frame).equals(CLOSED) || !events.isEmpty())
                throw new GameTestException("SOURCE_ADVANCED_WITHOUT_GATE（" + label + "）：閘門不成立時列停著、門不動、不存檔：" + events + " door=" + door(e.b, e.frame) + " " + e.homeRow());
        };
        var before = M7HomePassageSupport.counts(sid);
        e.hold(10, waiting, () -> {
            M7HomePassageSupport.requireAdvanced(c, sid, before, label + "/斷電");
            requireOtherEntriesRefused(e, row, label);
            M7HomePassageSupport.power(e.b, e.frame, true);
            e.nextTick(() -> awaitFinished(e, sid, 20, "SOURCE_NOT_FINISHED", label, () -> {
                c.assertTrue(events.equals(List.of("door row=true", "save door=" + OPEN, "remove door=" + OPEN + " guard=true")), "SOURCE_ORDER_WRONG（" + label + "）：改門、存檔、移除依序各一次：" + events);
                var now = M7HomePassageSupport.stores(e.server);
                c.assertTrue(now.equals(authorities), "AUTHORITIES_CHANGED（" + label + "）：不配置宇宙、不寫 discovery 與投影：" + authorities.keySet().stream().filter(key -> !authorities.get(key).equals(now.get(key))).toList());
                M7ExploreFixture.requireRootUntouched(e, label);
                e.finish();
            }));
        });
    }

    /** 未選定返還的移除入口（proof 本身有效）、前一個 tick 的 proof、沒有 proof，都被拒，列不變。 */
    private static void requireOtherEntriesRefused(HomeEntry e, HomeSessionRecord row, String label) {
        int tick = e.server.getTicks();
        var results = List.of(e.journal.finishHomeReturn(e.server, row, M7CapacityFixture.forgeReturnProof(e.server, row)),
                e.journal.finishHomeSource(e.server, row, proof(e.server, tick - 1, row)), e.journal.finishHomeSource(e.server, row, null));
        e.c.assertTrue(results.stream().allMatch(result -> result.status() == TerminalResult.Status.REJECTED) && checked(e, row),
                "SOURCE_REMOVED_BY_WRONG_ENTRY（" + label + "）：別種入口或不是這個 tick 的 proof 移除不了：" + results.stream().map(TerminalResult::status).toList() + " " + e.homeRow());
    }

    /**
     * V09 的退避。先確認注入：移除在寫出之前失敗時回 RESTORED，列不變，journal 沒有留下未確認的嘗試。再交給 HomePassage：第一次收尾改門、存檔，移除失敗；之後 200 tick 內不再存檔，期滿
     * 才有第二次，退避加倍；列與占用一直在，WARN 恰一則。拿掉注入、退避期滿，就收完。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_source_backoff_windows", tickLimit = 2200)
    public void source_removal_rejected_backs_off(TestContext c) {
        var label = "source_removal_rejected_backs_off";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> staying(e, 192, label, row -> {
            var sid = row.sessionUuid();
            var removal = blockRemoval(e, sid);
            var direct = e.journal.finishHomeSource(e.server, row, proof(e.server, e.server.getTicks(), row));
            c.assertTrue(direct.status() == TerminalResult.Status.RESTORED && removal.attempts == 1 && M4CandidateTestAccess.get(e.journal, "pending") == null && checked(e, row),
                    "INJECTION_WRONG（" + label + "）：寫出之前失敗的移除要還原，不留未確認的嘗試：" + direct.status() + " attempts=" + removal.attempts + " " + direct.failure());
            var capture = M7ExploreSealGameTests.capture(e);
            var saves = saves(e, 0, () -> { });
            M7HomePassageSupport.enableHomePassage(sid, e.hooks);
            M7HomeClosureGameTests.until(c, label + "/first", 20, () -> !saves.calls().isEmpty(), e.step(() -> {
                int first = saves.calls().getFirst().tick();
                M7HomeClosureGameTests.until(c, label + "/second", 230, () -> {
                    int elapsed = e.server.getTicks() - first;
                    if (saves.calls().size() > (elapsed <= 200 ? 1 : 2)) throw new GameTestException("SAVED_TOO_OFTEN（" + label + "）：移除被拒之後 200 tick 才重做一次：elapsed=" + elapsed + " saves=" + saves.calls());
                    if (!checked(e, row) || !door(e.b, e.frame).equals(OPEN)) throw new GameTestException("REJECTED_REMOVAL_WRONG（" + label + "）：列保留、門是一般開門：" + door(e.b, e.frame) + " " + e.homeRow());
                    return saves.calls().size() == 2;
                }, e.step(() -> {
                    int warned = capture.matching(Level.WARN, sid.toString(), "SOURCE 收尾的移除 沒有完成（RESTORED）").size(), delay = M7ExploreFixture.passageBackoff(e, sid).delayTicks();
                    c.assertTrue(removal.attempts == 3 && warned == 1, "REMOVAL_WARN_WRONG（" + label + "）：每次重做都再試移除，同一個原因的 WARN 恰一則：attempts=" + removal.attempts + " warned=" + warned);
                    c.assertTrue(delay == 400 && hud(e, 0, label + "（移除被拒）").overlays().isEmpty(), "BACKOFF_NOT_DOUBLED（" + label + "）：第二次失敗退避加倍，還沒有提示：" + delay);
                    removal.failing = false;
                    M7ExploreFixture.elapse(e, M7ExploreFixture.passageBackoff(e, sid));
                    awaitFinished(e, sid, 10, "SOURCE_NOT_FINISHED", label, e::finish);
                }), e.step(() -> { throw new GameTestException("RETRY_NOT_TRIED（" + label + "）：退避期滿之後要重做：" + saves.calls()); }));
            }), e.step(() -> { throw new GameTestException("FINISH_NOT_TRIED（" + label + "）：閘門成立之後要收尾：" + e.homeRow() + " door=" + door(e.b, e.frame)); }));
        }));
    }

    /** 等收尾的 {@code step} 失敗：WARN 恰一則，列保留，退避是 {@code delay} tick。逾時以 {@code marker} 失敗。 */
    private static void awaitFailure(HomeEntry e, LogCapture capture, HomeSessionRecord row, String step, int delay, String marker, String label, Runnable then) {
        var sid = row.sessionUuid();
        M7HomeClosureGameTests.until(e.c, label + "/" + step, 20, () -> !capture.matching(Level.WARN, sid.toString(), step + " 沒有完成").isEmpty(), e.step(() -> {
            int warned = capture.matching(Level.WARN, sid.toString(), step + " 沒有完成").size(), waits = M7ExploreFixture.passageBackoff(e, sid).delayTicks();
            e.c.assertTrue(checked(e, row) && warned == 1 && waits == delay, "FAILED_STEP_WRONG（" + label + "）：" + step + "失敗之後列保留、退避 " + delay + "、WARN 一則：" + waits + " warned=" + warned + " " + e.homeRow());
            then.run();
        }), e.step(() -> { throw new GameTestException(marker + "（" + label + "）：要做到" + step + "：" + e.homeRow() + " door=" + door(e.b, e.frame)); }));
    }

    /**
     * V09 的重做。收尾的四步各失敗一次，每次都退避加倍、各一則 WARN，前一步沒成就不做下一步：
     * <ol>
     * <li>改門被擋：門沒動，也不存檔。B 這時斷電；嘗試過改門就用重做條件，所以沒有電也往下做。</li>
     * <li>存檔失敗：門已是一般開門，不去移除。甲離開 B；退避期內不動。B 的側牆缺一格時也不動，等待開始計時；修好之後計時結束，接著做。</li>
     * <li>存檔期間門被關上：再確認不符，門重新打開，不去移除。</li>
     * <li>移除被擋：列保留。</li>
     * </ol>
     * 移除可以寫出之後再期滿一次，沒有人、沒有電也收完，整座艙解除占用。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_source_redo_windows", tickLimit = 1900)
    public void source_redo_without_power_and_participants(TestContext c) {
        var label = "source_redo_without_power_and_participants";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> staying(e, 193, label, row -> {
            var sid = row.sessionUuid();
            var removal = blockRemoval(e, sid);
            var capture = M7ExploreSealGameTests.capture(e);
            var slam = new boolean[1];
            var saves = saves(e, 1, () -> {
                if (slam[0]) new ChamberDoorService().applyTarget(e.b, e.frame, DoorState.CLOSED);
                slam[0] = false;
            });
            var stuck = DoorWriteFault.failOpens(e.b, e.frame);
            e.hooks.add(stuck::close);
            M7HomePassageSupport.enableHomePassage(sid, e.hooks);
            Runnable elapse = () -> M7ExploreFixture.elapse(e, M7ExploreFixture.passageBackoff(e, sid));
            awaitFailure(e, capture, row, "SOURCE 收尾的改門", 200, "FINISH_NOT_TRIED", label, () -> {
                c.assertTrue(door(e.b, e.frame).equals(CLOSED) && saves.calls().isEmpty(), "SAVED_WITHOUT_DOOR（" + label + "）：門沒有改成就不存檔：" + saves.calls() + " door=" + door(e.b, e.frame));
                M7HomePassageSupport.power(e.b, e.frame, false);
                c.assertTrue(!e.b.isReceivingRedstonePower(e.frame.controllerPos()), "M8_T12_PRECONDITION：B 沒有電");
                stuck.close();
                elapse.run();
                awaitFailure(e, capture, row, "SOURCE 收尾的原生存檔", 400, "REDO_NOT_TRIED", label, () -> {
                    c.assertTrue(door(e.b, e.frame).equals(OPEN) && removal.attempts == 0, "REMOVED_WITHOUT_SAVE（" + label + "）：門已改，存檔沒有成功就不移除：attempts=" + removal.attempts + " door=" + door(e.b, e.frame));
                    M7HomePassageSupport.moveLive(e, 0, e.a, M7HomePassageSupport.OUTSIDE_A, "甲離開 B");
                    Runnable idle = () -> {
                        if (!checked(e, row) || saves.calls().size() != 1) throw new GameTestException("REDONE_TOO_EARLY（" + label + "）：退避期內、結構不完整時都不重做：" + saves.calls() + " " + e.homeRow());
                    };
                    e.hold(5, idle, () -> breakStation(e, capture, sid, idle, elapse, label, waiting -> {
                        slam[0] = true;
                        awaitFailure(e, capture, row, "SOURCE 收尾的再確認", 800, "RECHECK_NOT_DONE", label, () -> {
                            c.assertTrue((long) M4CandidateTestAccess.get(waiting, "since") < 0, "WAIT_NOT_RESET（" + label + "）：B 恢復之後，等待的計時結束");
                            c.assertTrue(door(e.b, e.frame).equals(OPEN) && removal.attempts == 0 && saves.calls().size() == 2,
                                    "REMOVED_WITHOUT_RECHECK（" + label + "）：存檔期間門變了就不移除：attempts=" + removal.attempts + " saves=" + saves.calls() + " door=" + door(e.b, e.frame));
                            elapse.run();
                            awaitFailure(e, capture, row, "SOURCE 收尾的移除", 1600, "REDO_NOT_TRIED", label, () -> {
                                removal.failing = false;
                                elapse.run();
                                awaitFinished(e, sid, 10, "REDO_NOT_FINISHED", label, e::finish);
                            });
                        });
                    }));
                });
            });
        }));
    }

    /**
     * B 的側牆缺一格、退避期滿：不重做，等待開始計時（{@code sourceWait}，記憶體的簿記），還沒有 WARN；修好之後把那份計時交給 {@code then}。超過 600 tick 才記的 WARN 在這裡等不到：
     * 能不能把起點挪到 600 tick 之前，依同一個 server 先跑過的 batch 而定（單跑時 server 約在 55 tick），不能靠挪起點觸發（{@code TechnicalWait} 以負數表示沒有在等，挪成負數只會重新計時）。
     * {@code TechnicalWait} 的 600 tick 門檻與同一段只記一次由 {@code M7HomePassageDecisionTest} 驗；SOURCE 重做分支在 {@code waiting} 回 true 時發出 WARN，以及 WARN 的字句，都只讀碼。
     */
    private static void breakStation(HomeEntry e, LogCapture capture, UUID sid, Runnable idle, Runnable elapse, String label, Consumer<Object> then) {
        var wall = ChamberGeometry.localToWorld(e.frame, 0, 3, 3);
        var brick = e.b.getBlockState(wall);
        Runnable repair = () -> ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(wall, brick, 3));
        e.hooks.add(repair);
        ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(wall, Blocks.AIR.getDefaultState(), 3));
        elapse.run();
        e.hold(3, idle, () -> {
            var waiting = M4CandidateTestAccess.get(M7ExploreFixture.passageRow(e, sid), "sourceWait");
            var since = (long) M4CandidateTestAccess.get(waiting, "since");
            e.c.assertTrue(since >= 0 && since < e.server.getTicks() && warned(capture, sid) == 0,
                    "WAIT_NOT_TRACKED（" + label + "）：B 結構不完整時重做在等，開始計時、還沒有 WARN：since=" + since + " warned=" + warned(capture, sid));
            repair.run();
            then.accept(waiting);
        });
    }

    private static int warned(LogCapture capture, UUID sid) { return capture.matching(Level.WARN, sid.toString(), "等 B 恢復超過").size(); }

    /**
     * V15（SOURCE）：全員已返還、甲在艙外，閘門還沒成立，這時當站的投影紀錄錯配：列停著、門不動、不存檔、不封存。甲進艙，閘門成立才封存成 ENTRY_AUTHORITY_INVALID，不做收尾的任何一步。第一次寫入
     * 被拒時列不變，開著的門不動；之後紀錄修好了，退避期滿仍以當初判定的原因寫入（不重判），門關上，ERROR 恰一則。
     * 比較器看當下是否核實（spec E-5）：紀錄已修好是 11，再次錯配是 0。紀錄錯配時，A 停用、沒有供電照樣解除。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_source_invalid_windows", tickLimit = 1900)
    public void source_authority_invalid_seals_permanent(TestContext c) {
        var label = "source_authority_invalid_seals_permanent";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> staying(e, 194, label, row -> {
            var sid = row.sessionUuid();
            var capture = M7ExploreSealGameTests.capture(e);
            var saves = saves(e, 0, () -> { });
            M7HomePassageSupport.moveLive(e, 0, e.a, M7HomePassageSupport.OUTSIDE_A, "甲在 B 艙外");
            c.assertTrue(new ChamberDoorService().applyTarget(e.b, e.frame, DoorState.OPEN).succeeded(), "M8_T12_PRECONDITION：封存之前當站的門開著");
            var repair = M7ExploreFixture.mismatchStation(e);
            M7HomePassageSupport.enableHomePassage(sid, e.hooks);
            var before = M7HomePassageSupport.counts(sid);
            e.hold(5, () -> {
                if (!checked(e, row) || !door(e.b, e.frame).equals(OPEN) || !saves.calls().isEmpty())
                    throw new GameTestException("SEALED_BEFORE_GATE（" + label + "）：閘門成立之前不看權威，列與門都不變：" + saves.calls() + " door=" + door(e.b, e.frame) + " " + e.homeRow());
            }, () -> {
                M7HomePassageSupport.requireAdvanced(c, sid, before, label + "/甲在艙外");
                M7HomePassageSupport.moveLive(e, 0, e.b, M7HomePassageSupport.INSIDE_B, "甲進 B 艙內");
                M7HomeDoorGameTests.rejectingWrites(e.journal, sid, () -> HomePassage.tick(e.server, row));
                int warned = capture.matching(Level.WARN, sid.toString(), "SEALED(ENTRY_AUTHORITY_INVALID) 沒有落盤", "不動 B 門").size();
                c.assertTrue(checked(e, row) && door(e.b, e.frame).equals(OPEN) && warned == 1 && hud(e, 0, label + "（寫入被拒）").overlays().isEmpty(),
                        "REJECTED_SEAL_NOT_PAUSED（" + label + "）：封存的寫入被拒，列不變、門不動：" + door(e.b, e.frame) + " warned=" + warned + " " + e.homeRow());
                repair.run();
                M7ExploreFixture.elapse(e, M7ExploreFixture.passageBackoff(e, sid));
                M7ExploreSealGameTests.awaitSealed(e, row, ExploreSeal.ENTRY_AUTHORITY_INVALID, null, 20, label, sealed -> {
                    c.assertTrue(saves.calls().isEmpty(), "SOURCE_FINISHED_WHILE_INVALID（" + label + "）：權威失效時不做收尾的任何一步：" + saves.calls());
                    M7ExploreSealGameTests.requireOneError(e, capture, sealed, label, "階段=SOURCE 收尾");
                    M7ExploreSealGameTests.requireStation(e, 11, label + "（紀錄已修好）");
                    M7ExploreFixture.mismatchStation(e);
                    M7ExploreSealGameTests.requireStation(e, 0, label + "（紀錄錯配）");
                    M7ExploreSealGameTests.releaseRoot(e, sealed, label, () -> M7ExploreSealGameTests.discard(e, sid, label));
                });
            });
        }));
    }

    /**
     * V15（SOURCE）：投影 ledger 有未確認的寫入，只是技術等待：不封存、不改門、不存檔、不提示。準備階段遇到 B 斷電就退回等待，所以復電、確認之後仍然不動。再一次未確認，甲走出再走進，重新
     * 進入準備（{@link #leaveWhileWaiting}）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_source_wait_windows", tickLimit = 1900)
    public void source_technical_wait_neither_seals_nor_closes(TestContext c) {
        var label = "source_technical_wait_neither_seals_nor_closes";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> staying(e, 195, label, row -> {
            var sid = row.sessionUuid();
            var saves = saves(e, 0, () -> { });
            var converge = M7ExploreFixture.unconfirm(e, CollapseAuthorities.Authority.PROJECTION_LEDGER);
            Runnable untouched = () -> {
                if (!checked(e, row) || !door(e.b, e.frame).equals(CLOSED) || !saves.calls().isEmpty())
                    throw new GameTestException("SOURCE_ADVANCED_WHILE_WAITING（" + label + "）：等待時列、門都不變，也不存檔：" + saves.calls() + " door=" + door(e.b, e.frame) + " " + e.homeRow());
            };
            M7HomePassageSupport.enableHomePassage(sid, e.hooks);
            var before = M7HomePassageSupport.counts(sid);
            e.hold(5, untouched, () -> {
                M7HomePassageSupport.requireAdvanced(c, sid, before, label + "/等待");
                M7HomePassageSupport.power(e.b, e.frame, false);
                e.hold(2, untouched, () -> {
                    M7HomePassageSupport.power(e.b, e.frame, true);
                    converge.run();
                    M7HomeClosureGameTests.until(c, label + "/confirmed", 10, () -> {
                        untouched.run();
                        return M7ExploreFixture.ledgerConfirmed(e);
                    }, e.step(() -> e.hold(3, untouched, () -> leaveWhileWaiting(e, sid, untouched, label))),
                            e.step(() -> { throw new GameTestException("LEDGER_NOT_CONVERGED（" + label + "）：等待中的列也要收斂投影 ledger：" + e.homeRow()); }));
                });
            });
        }));
    }

    /** 準備階段的技術等待期間，甲離開 B：仍在準備階段，確認之後不必有人回來。確認之後原生存檔的前提還沒就緒，也只是等，不算失敗；一就緒就收完。 */
    private static void leaveWhileWaiting(HomeEntry e, UUID sid, Runnable untouched, String label) {
        var c = e.c;
        var converge = M7ExploreFixture.unconfirm(e, CollapseAuthorities.Authority.PROJECTION_LEDGER);
        M7ExploreSealGameTests.reenter(e, untouched, label, () -> e.hold(3, untouched, () -> {
            M7HomePassageSupport.moveLive(e, 0, e.a, M7HomePassageSupport.OUTSIDE_A, "甲離開 B");
            e.hold(3, untouched, () -> {
                c.assertTrue(!M7ExploreFixture.ledgerConfirmed(e) && hud(e, 0, label + "（等待）").overlays().isEmpty(), "M8_T12_PRECONDITION：還沒有確認，也沒有提示");
                var storage = M5GameTestSupport.holdEntityStorage(c, e.b, M7HomeEntryTicketGameTests.homeChunks(e.frame), e.hooks);
                converge.run();
                M7HomeClosureGameTests.until(c, label + "/converged", 10, () -> {
                    untouched.run();
                    return M7ExploreFixture.ledgerConfirmed(e) && storage.hits() > 0;
                }, e.step(() -> e.hold(3, untouched, () -> {
                    storage.release();
                    awaitFinished(e, sid, 3, "SOURCE_NOT_FINISHED", label, e::finish);
                })), e.step(() -> { throw new GameTestException("SOURCE_LEFT_PREPARATION（" + label + "）：確認之後不必有人進艙就接著收尾：confirmed=" + M7ExploreFixture.ledgerConfirmed(e) + " hits=" + storage.hits()); }));
            });
        }));
    }

    /**
     * V15（SOURCE）：當站讀不到，封存成 AUTHORITY_UNREADABLE；同一個 instance 讀得到了也不重試。甲離開 B，B 斷電，再以開服集合模擬重啟：權威還無法判斷時不動，也不用掉這次；讀得到之後，沒有人、
     * 沒有電也 checked 回到 COLLAPSING，登記當站來源票的 owner，接著收完。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_source_unreadable_windows", tickLimit = 1900)
    public void source_unreadable_retry_without_participants(TestContext c) {
        var label = "source_unreadable_retry_without_participants";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> staying(e, 196, label, row -> {
            var sid = row.sessionUuid();
            EntryAuthorityFault.arm(c, e.entry, EntryStatus.AUTHORITY_UNREADABLE, e.hooks);
            M7HomePassageSupport.enableHomePassage(sid, e.hooks);
            M7ExploreSealGameTests.awaitSealed(e, row, ExploreSeal.AUTHORITY_UNREADABLE, null, 20, label, sealed -> {
                EntryAuthorityFault.disarm(e.entry);
                // 退避先期滿，不重試才是因為只限重啟之後。
                M7ExploreFixture.elapse(e, M7ExploreFixture.passageBackoff(e, sid));
                e.hold(5, () -> { if (!checked(e, sealed)) throw new GameTestException("RETRIED_WITHOUT_RESTART（" + label + "）：本 instance 自己封存的不重試：" + e.homeRow()); }, () -> {
                    M7HomePassageSupport.moveLive(e, 0, e.a, M7HomePassageSupport.OUTSIDE_A, "甲離開 B");
                    M7HomePassageSupport.power(e.b, e.frame, false);
                    EntryAuthorityFault.arm(c, e.entry, EntryStatus.UNKNOWN, e.hooks);
                    M7HomePassageSupport.restartAsNewInstance(e.server, sid);
                    e.hold(3, () -> { if (!checked(e, sealed)) throw new GameTestException("RETRIED_WHILE_UNKNOWN（" + label + "）：權威無法判斷時不重試：" + e.homeRow()); }, () -> {
                        EntryAuthorityFault.disarm(e.entry);
                        e.nextTick(() -> {
                            c.assertTrue(checked(e, row), "RESTART_RETRY_NOT_COMMITTED（" + label + "）：重啟之後讀得到，沒有人、沒有電也要回到 COLLAPSING：" + e.homeRow());
                            c.assertTrue("HomeResume".equals(M7HomeCorridorGameTests.ownerType(e.chamber)),
                                    "RETRY_OWNER_MISSING（" + label + "）：回到 COLLAPSING 之後要登記當站來源票的 owner：" + M7HomeCorridorGameTests.ownerType(e.chamber));
                            e.assertSourceTicketOnB(sid);
                            awaitFinished(e, sid, 20, "REDO_NOT_FINISHED", label, e::finish);
                        });
                    });
                });
            });
        }));
    }

    /**
     * 1.3.3 S11／S19：「留在這裡」的列等人進艙、等供電滿上限之後，改用重做條件收尾。B 斷電、甲離開 B 不再回來，上限縮成 40 ticks：滿上限之前列不變、門不動；滿上限之後
     * 沒有人、沒有電也收完（門一般開門、列移除、整座艙解除占用、沒有收據與 latch，參與者看到「量子態塌縮。」恰一則）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_source_wait_limit_windows", tickLimit = 1200)
    public void source_wait_limit_finishes_without_power_and_participants(TestContext c) {
        var label = "source_wait_limit_finishes_without_power_and_participants";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> staying(e, 197, label, row -> {
            var sid = row.sessionUuid();
            M9TestHooks.overridePrepareTimeoutLimit(c, e.hooks, 40);
            M7HomePassageSupport.power(e.b, e.frame, false);
            M7HomePassageSupport.moveLive(e, 0, e.a, M7HomePassageSupport.OUTSIDE_A, "甲離開 B");
            hud(e, 0, label + "（離開之後）");
            M7HomePassageSupport.enableHomePassage(sid, e.hooks);
            e.hold(30, () -> {
                if (!checked(e, row) || !door(e.b, e.frame).equals(CLOSED))
                    throw new GameTestException("SOURCE_FINISHED_BEFORE_THE_LIMIT（" + label + "）：滿上限之前列不變、門不動：door=" + door(e.b, e.frame) + " " + e.homeRow());
            }, () -> awaitFinished(e, sid, 60, "SOURCE_WAIT_LIMIT_NOT_APPLIED", label, e::finish));
        }));
    }
}
