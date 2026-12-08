package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomePassageSupport.door;

import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.collapse.HomePassage;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.persistence.SessionRecoveryState.TerminalResult;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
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
}
