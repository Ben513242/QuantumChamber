package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomePassageSupport.comparator;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberPowerState;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import org.apache.logging.log4j.Level;

/**
 * M8 T11：從投影艙 B 前往 C 的一般門列，封存、重試與解除（M8 spec 5.6、D-32、D-33；V15）。列由 {@link M7ExploreFixture} 經正式的 journal 入口造到 COLLAPSING 或 PASSAGE_READY，之後由真實的流程
 * 推進；測試只注入故障、移動玩家。封存的列沒有正式的結束路徑，核對完由測試移除。
 */
public final class M7ExploreSealGameTests implements FabricGameTest {
    private static final String SEALED = "message.quantumchamber.m5.sealed", CLOSED = "CLOSED/NONE", OPEN = "OPEN/NONE";

    private static SuperpositionSessionManager gate() { return (SuperpositionSessionManager) ChamberSessions.gateway(); }
    private static long now(HomeEntry e) { return e.server.getOverworld().getTime(); }
    private static M7HomeEntryGameTests.Hud hud(HomeEntry e, int index, String where) { return M7HomeEntryGameTests.hud(e.c, e.f.players.get(index), where); }

    /** 從這裡開始收 production 的 log；案結束時移除。 */
    private static LogCapture capture(HomeEntry e) {
        var capture = new LogCapture("quantumchamber");
        e.hooks.add(capture::close);
        return capture;
    }

    /** {@code row} 因 {@code reason} 封存之後的列：只改狀態與 Explore 裡的原因。 */
    private static HomeSessionRecord sealed(HomeSessionRecord row, ExploreSeal reason) {
        return row.withExplore(SessionState.SEALED, row.home(), row.explore().orElseThrow().withSealedReason(Optional.of(reason)));
    }

    /** 等 {@code before} 因 {@code reason} 封存；在那之前列不變。每位參與者的 HUD 要先讀空。{@code destination} 還沒有時是 null。 */
    static void awaitSealed(HomeEntry e, HomeSessionRecord before, ExploreSeal reason, ServerWorld destination, int bound, String label, Consumer<HomeSessionRecord> then) {
        awaitSealed(e, before, sealed(before, reason), destination, CLOSED, bound, label, then);
    }

    /** 同上；封存的同一步，目的世界的票已釋放，當站的門是 {@code door}，每位參與者都看到已封存恰一則、沒有別的提示。 */
    private static void awaitSealed(HomeEntry e, HomeSessionRecord before, HomeSessionRecord expected, ServerWorld destination, String door, int bound, String label, Consumer<HomeSessionRecord> then) {
        var sid = before.sessionUuid();
        var reason = expected.sealCause().orElseThrow();
        M7HomeClosureGameTests.until(e.c, label + "/sealed", bound, () -> {
            var row = e.homeRow();
            if (!before.equals(row) && !expected.equals(row)) throw new GameTestException("SEAL_WRONG（" + label + "）：列只會從原狀變成 SEALED(" + reason + ")，其他欄位不變：" + row);
            return expected.equals(row) && expected.equals(e.journal.allSessions().get(sid));
        }, e.step(() -> {
            var tickets = destination == null ? Map.of() : M5GameTestSupport.destinationTickets(destination, sid);
            e.c.assertTrue(tickets.isEmpty(), "SEALED_TICKET_LEAKED（" + label + "）：封存的同一步釋放目的世界的票：" + tickets);
            e.c.assertTrue(M7HomePassageSupport.door(e.b, e.frame).equals(door), "SEALED_DOOR_WRONG（" + label + "）：封存的同一步，當站的門是 " + door + "：" + M7HomePassageSupport.door(e.b, e.frame));
            for (int i = 0; i < e.f.players.size(); i++) {
                var seen = hud(e, i, label + "（封存之後）");
                e.c.assertTrue(seen.overlays().equals(List.of(SEALED)) && seen.titles().isEmpty(), "SEALED_PROMPT（" + label + "）：第 " + (i + 1) + " 位看到已封存恰一則：" + seen);
            }
            then.accept(expected);
        }), e.step(() -> { throw new GameTestException("NOT_SEALED（" + label + "）：要以 " + reason + " 封存：" + e.homeRow() + " door=" + M7HomePassageSupport.door(e.b, e.frame)); }));
    }

    /** 這個 SID 的管理員 ERROR 恰一則，寫明原因、解除佔地的做法與 {@code fragments}。 */
    private static void requireOneError(HomeEntry e, LogCapture capture, HomeSessionRecord sealed, String label, String... fragments) {
        var errors = capture.matching(Level.ERROR, sealed.sessionUuid().toString());
        var reason = "SEALED(" + sealed.sealCause().orElseThrow() + ")";
        e.c.assertTrue(errors.size() == 1 && errors.getFirst().message().contains(reason) && errors.getFirst().message().contains("解除佔地")
                        && List.of(fragments).stream().allMatch(errors.getFirst().message()::contains),
                "SEAL_ERROR（" + label + "）：永久封存的管理員 ERROR 恰一則，寫明 " + reason + "、解除佔地與 " + List.of(fragments) + "：" + errors.stream().map(LogCapture.Entry::message).toList());
    }

    /**
     * 永久封存的最小解除路徑（M7 v1.6 D）。runtime 與當站來源票釋放之後，A 仍被占用、不能拆；管理員停用 A、A 沒有供電，A 就是 OFF、比較器 0、可以拆。封存的列不變，艙仍被占用。
     */
    private static void releaseRoot(HomeEntry e, HomeSessionRecord sealed, String label, Runnable then) {
        var c = e.c;
        var pos = e.frame.controllerPos();
        M7HomeClosureGameTests.until(c, label + "/owner_released", 20, () -> M7HomeCorridorGameTests.ownerType(e.chamber) == null, e.step(() -> {
            e.assertNoSourceTicket(sealed.sessionUuid());
            ChamberControllerBlock.refreshState(e.a, pos);
            c.assertTrue(comparator(e.a, e.frame) == 11 && !ChamberProtectionService.get().mayMutate(e.a, pos), "ROOT_NOT_BUSY（" + label + "）：停用之前 A 被占用、不能拆：" + comparator(e.a, e.frame));
            var registry = ChamberRegistryState.get(e.server).registry();
            var lifecycle = new ChamberLifecycleService(registry);
            e.hooks.add(() -> lifecycle.setEnabled(e.chamber, true));
            c.assertTrue(lifecycle.setEnabled(e.chamber, false) && !e.a.isReceivingRedstonePower(pos), "M8_T11_PRECONDITION：A 停用、沒有供電");
            ChamberControllerBlock.refreshState(e.a, pos);
            var power = registry.records().get(e.chamber).powerState();
            c.assertTrue(power == ChamberPowerState.OFF && comparator(e.a, e.frame) == 0 && ChamberProtectionService.get().mayMutate(e.a, pos),
                    "SEAL_NOT_RELEASED（" + label + "）：只剩永久封存時，A 停用、沒有供電就解除：power=" + power + " comparator=" + comparator(e.a, e.frame));
            c.assertTrue(sealed.equals(e.homeRow()) && gate().globalChamberBusy(e.server, e.chamber), "SEALED_ROW_CHANGED（" + label + "）：解除只放開 A，封存的列不變：" + e.homeRow());
            then.run();
        }), e.step(() -> { throw new GameTestException("SEALED_OWNER_LEAKED（" + label + "）：封存之後 runtime 與來源票要釋放：" + M7HomeCorridorGameTests.ownerType(e.chamber)); }));
    }

    /** 封存之後重新算一次當站的比較器，是 {@code expected}：當站的權威正常時是 11（COLLAPSE），自己的權威失效時是 0（未核實）。 */
    private static void requireStation(HomeEntry e, int expected, String label) {
        ChamberControllerBlock.refreshState(e.b, e.frame.controllerPos());
        e.c.assertTrue(comparator(e.b, e.frame) == expected, "SEALED_COMPARATOR（" + label + "）：封存之後當站是 " + expected + "：" + comparator(e.b, e.frame));
    }

    /** 封存的列沒有正式的結束路徑：核對完直接移除，占用解除之後結束。 */
    static void discard(HomeEntry e, UUID sid, String label) {
        M4CandidateTestAccess.removeMeasuredForTeardown(e.server, sid);
        M7HomeClosureGameTests.until(e.c, label + "/discarded", 20, () -> e.homeRow() == null && !gate().globalChamberBusy(e.server, e.chamber), e.step(e::finish), e.timeout(label + "/discarded"));
    }

    /**
     * V15、D-32：沒有人在艙內，列在等待。投影 ledger 先變成未確認，由等待中的列收斂；再讓當站的投影紀錄錯配，列維持等待、不封存，HomePassage 持續推進。甲進艙，物理訊號 OK，照樣進入準備，
     * 核對權威時封存成 ENTRY_AUTHORITY_INVALID：目的宇宙沒有這座艙的投影紀錄，ERROR 恰一則，當站未核實所以比較器是 0。之後 A 可以解除。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_seal_waiting_windows", tickLimit = 2400)
    public void waiting_authority_invalid_seals_on_entry(TestContext c) {
        var label = "waiting_authority_invalid_seals_on_entry";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7HomePassageSupport.moveLive(e, 0, e.a, M7HomePassageSupport.OUTSIDE_A, "甲在當站艙外");
            M7ExploreDoorGameTests.travel(e, 181, label, world -> { }, station -> {
                Runnable waiting = () -> {
                    if (!station.row().equals(e.homeRow()) || !M7HomePassageSupport.door(e.b, e.frame).equals(CLOSED) || !M5GameTestSupport.destinationTickets(station.destination(), station.sid()).isEmpty())
                        throw new GameTestException("SEALED_WHILE_WAITING（" + label + "）：沒有人在艙內時維持等待：" + e.homeRow() + " door=" + M7HomePassageSupport.door(e.b, e.frame));
                };
                convergeWhileWaiting(e, waiting, label, () -> {
                    M7ExploreFixture.mismatchStation(e);
                    var before = M7HomePassageSupport.counts(station.sid());
                    e.hold(10, waiting, () -> {
                        M7HomePassageSupport.requireAdvanced(c, station.sid(), before, label + "/等待");
                        hud(e, 0, label + "（進艙之前）");
                        M7HomePassageSupport.moveLive(e, 0, e.b, M7HomePassageSupport.INSIDE_B, "甲進當站艙內");
                        awaitSealed(e, station.row(), ExploreSeal.ENTRY_AUTHORITY_INVALID, station.destination(), 20, label, sealed -> {
                            var id = M7ExploreFixture.destination(sealed);
                            c.assertTrue(M7ExploreFixture.projection(e, id).equals("ABSENT"), "DESTINATION_ADVANCED（" + label + "）：權威失效時不碰目的宇宙，沒有投影紀錄：" + M7ExploreFixture.projection(e, id));
                            requireOneError(e, capture, sealed, label);
                            requireStation(e, 0, label);
                            releaseRoot(e, sealed, label, () -> discard(e, sealed.sessionUuid(), label));
                        });
                    });
                });
            });
        });
    }

    /** 投影 ledger 變成未確認；退避期內不收斂，退避解除之後由等待中的列收斂。 */
    private static void convergeWhileWaiting(HomeEntry e, Runnable waiting, String label, Runnable then) {
        var converge = M7ExploreFixture.unconfirm(e, CollapseAuthorities.Authority.PROJECTION_LEDGER);
        e.hold(3, waiting, () -> {
            e.c.assertTrue(!M7ExploreFixture.ledgerConfirmed(e), "M8_T11_PRECONDITION：退避期內還沒有收斂");
            converge.run();
            M7HomeClosureGameTests.until(e.c, label + "/converged", 10, () -> {
                waiting.run();
                return M7ExploreFixture.ledgerConfirmed(e);
            }, e.step(then), e.step(() -> { throw new GameTestException("LEDGER_NOT_CONVERGED（" + label + "）：等待中的列也要收斂投影 ledger：" + e.homeRow()); }));
        });
    }
}
