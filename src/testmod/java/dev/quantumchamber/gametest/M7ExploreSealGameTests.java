package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomePassageSupport.comparator;

import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberDoorService.DoorState;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberPowerState;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus;
import dev.quantumchamber.collapse.HomePassage;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.gametest.M7HomeDoorGameTests.EntryAuthorityFault;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.universe.DesiredAvailability;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.Vec3d;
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

    /**
     * V15：C 的同一個位置偏三格，已有另一座艙的 COMPLETE 投影。準備時封存成 PROJECTION_CONFLICT：不寫這座艙的投影紀錄，也不寫任何投影方塊；ERROR 恰一則，寫明那座艙。甲在艙內、乙在原艙的世界，
     * 兩人都看到已封存。當站的權威是好的，所以比較器是 11。
     * <p>刻意保留這筆另一座艙的 COMPLETE 紀錄（T11 審查 TESTS-4，controller 決定）：production 沒有刪除紀錄的入口，以反射改正式權威資料的風險高於這筆殘留；同一 JVM 的後續 batch 帶著它，
     * T11 的完整回歸（run-all-5b46ebf5…）仍全部通過。它在本案新建的宇宙 C，別的案不讀 C。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_seal_conflict_windows", tickLimit = 2200)
    public void projection_conflict_seals_permanent(TestContext c) {
        var label = "projection_conflict_seals_permanent";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            var other = UUID.randomUUID();
            M7HomePassageSupport.moveLive(e, 1, e.a, M7HomePassageSupport.OUTSIDE_A, "乙在原艙的世界");
            M7ExploreDoorGameTests.travel(e, 182, label, world -> {
                var id = M7ExploreFixture.destination(e.homeRow());
                var frame = new ChamberFrame(e.frame.controllerPos().offset(e.frame.outwardFacing().rotateYCounterclockwise(), 3), e.frame.outwardFacing());
                var authorities = CollapseAuthorities.get(e.server);
                var index = ProjectionProtectionIndex.get(e.server);
                var pending = authorities.writeProjection(new ProjectionLedger.Entry(other, id, DimensionRole.OVERWORLD, frame.controllerPos(), frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
                index.confirmed(pending);
                var complete = authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE));
                index.confirmed(complete);
                c.assertTrue(complete.status() == CollapseAuthorities.WriteResult.Status.WRITTEN && ChamberGeometry.bounds(frame).intersects(ChamberGeometry.bounds(e.frame)), "M8_T11_FIXTURE：另一座艙的投影相交");
                for (int i = 0; i < 2; i++) hud(e, i, label + "（準備之前）");
            }, station -> awaitSealed(e, station.row(), ExploreSeal.PROJECTION_CONFLICT, station.destination(), 400, label, sealed -> {
                var id = M7ExploreFixture.destination(sealed);
                // 218 是投影會寫的格數（M5 的同一個判斷）：全部不符，表示一格都沒有寫。
                c.assertTrue(M7ExploreFixture.projection(e, id).equals("ABSENT") && M5GameTestSupport.projectionMismatches(station.destination(), e.frame, true).size() == 218,
                        "CONFLICT_OVERWRITTEN：衝突時不寫紀錄、不寫方塊：" + M7ExploreFixture.projection(e, id) + " " + M5GameTestSupport.projectionMismatches(station.destination(), e.frame, true).size());
                requireOneError(e, capture, sealed, label, other.toString());
                requireStation(e, 11, label);
                discard(e, sealed.sessionUuid(), label);
            }));
        });
    }

    /**
     * V15：選的是 EXISTING，C 的 catalog 是 DISABLED，確認目的地時就要封存。寫入第一次被拒：列不變，這時還不擁有當站的門，所以關著的門不動。退避之後封存成 EXISTING_INELIGIBLE：開著的門關上，
     * ERROR 恰一則。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_seal_ineligible_windows", tickLimit = 1800)
    public void existing_disabled_catalog_seals_ineligible(TestContext c) {
        var label = "existing_disabled_catalog_seals_ineligible";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            var id = UniverseId.of(UUID.randomUUID());
            var world = M6ProfileProbePhases.fixtureSource(e.server, id, "normal");
            var catalog = UniverseRegistryState.get(e.server);
            catalog.changeAvailability(id, DesiredAvailability.DISABLED);
            catalog.flush(e.server);
            // 當站不在候選池，所以 EXISTING 的門一定是 C。
            M7ExploreCorridorGameTests.discovery(e, List.of(e.entry.universeId(), id));
            M7ExploreDoorGameTests.whenReady(e, label, 0, () -> {
                var row = M7ExploreFixture.collapsing(e, 183, now(e), QuantumCandidate.Existing.class);
                var sid = row.sessionUuid();
                c.assertTrue(M7ExploreFixture.destination(row).equals(id), "M8_T11_PRECONDITION：目的地是 C：" + row.explore());
                hud(e, 0, label + "（推進之前）");
                M7HomePassageSupport.enableHomePassage(sid, e.hooks);
                M7HomeDoorGameTests.rejectingWrites(e.journal, sid, () -> HomePassage.tick(e.server, row));
                int warned = capture.matching(Level.WARN, sid.toString(), "SEALED(EXISTING_INELIGIBLE) 沒有落盤", "不動 B 門").size();
                c.assertTrue(row.equals(e.homeRow()) && M7HomePassageSupport.door(e.b, e.frame).equals(CLOSED) && warned == 1,
                        "REJECTED_SEAL_NOT_PAUSED（" + label + "）：確認目的地時封存被拒，列不變、關著的門不動：" + M7HomePassageSupport.door(e.b, e.frame) + " warned=" + warned + " " + e.homeRow());
                c.assertTrue(new ChamberDoorService().applyTarget(e.b, e.frame, DoorState.OPEN).succeeded(), "M8_T11_PRECONDITION：當站的門開著");
                M7ExploreFixture.elapse(e, M7ExploreFixture.passageBackoff(e, sid));
                awaitSealed(e, row, ExploreSeal.EXISTING_INELIGIBLE, world, 20, label, sealed -> {
                    requireOneError(e, capture, sealed, label, "DISABLED");
                    requireStation(e, 11, label);
                    discard(e, sealed.sessionUuid(), label);
                });
            });
        });
    }

    /**
     * V15：準備期間當站的投影紀錄變成錯配，封存的寫入第一次被拒：列不變，C 的票釋放，門是一般開門，沒有提示、沒有 ERROR。紀錄隨即修好，但判定不重來：退避 200 tick 之後以原本的
     * ENTRY_AUTHORITY_INVALID 封存。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_seal_prepare_windows", tickLimit = 3000)
    public void prepare_entry_ledger_mismatch_seals_permanent(TestContext c) {
        var label = "prepare_entry_ledger_mismatch_seals_permanent";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.prepare(e, 184, label, station -> {
                var sid = station.sid();
                var repair = M7ExploreFixture.mismatchStation(e);
                hud(e, 0, label + "（封存之前）");
                int rejectedAt = e.server.getTicks();
                var before = M7HomePassageSupport.counts(sid);
                M7HomeDoorGameTests.rejectingWrites(e.journal, sid, () -> HomePassage.tick(e.server, station.row()));
                c.assertTrue(M7HomePassageSupport.counts(sid).advanced() == before.advanced() + 1 && capture.matching(Level.WARN, sid.toString(), "SEALED(ENTRY_AUTHORITY_INVALID) 沒有落盤").size() == 1,
                        "SEAL_NOT_ATTEMPTED（" + label + "）：準備期間權威錯配，當場要封存：" + e.homeRow());
                repair.run();
                Runnable paused = () -> {
                    if (!station.row().equals(e.homeRow()) || !M7HomePassageSupport.door(e.b, e.frame).equals(OPEN) || !M5GameTestSupport.destinationTickets(station.destination(), sid).isEmpty())
                        throw new GameTestException("REJECTED_SEAL_NOT_PAUSED（" + label + "）：寫入被拒之後列不變、門一般開門、C 的票釋放：" + M7HomePassageSupport.door(e.b, e.frame) + " " + e.homeRow());
                };
                paused.run();
                e.hold(190, paused, () -> {
                    var seen = hud(e, 0, label + "（退避期內）");
                    c.assertTrue(seen.overlays().isEmpty() && capture.matching(Level.ERROR, sid.toString()).isEmpty(), "SEAL_REPORTED_EARLY（" + label + "）：還沒封存時沒有提示、沒有 ERROR：" + seen);
                    awaitSealed(e, station.row(), ExploreSeal.ENTRY_AUTHORITY_INVALID, station.destination(), 20, label, sealed -> {
                        c.assertTrue(e.server.getTicks() - rejectedAt >= 200, "SEAL_RETRIED_EARLY（" + label + "）：退避 200 tick 之後才重試：" + (e.server.getTicks() - rejectedAt));
                        requireOneError(e, capture, sealed, label);
                        requireStation(e, 11, label);
                        discard(e, sid, label);
                    });
                });
            });
        });
    }

    /**
     * V15：從投影艙正式出發、開通道之後，甲跨越的原生移動被拒，回滾也被拒。封存的寫入第一次被拒：列不變，通道關上（門一般開門、C 的票釋放），記一則 ERROR。退避之後以同一份證據封存成
     * TRANSFER_RECOVERY_REQUIRED：RecoveryRequired 是他，通道時間不變；不重送、不拉回；他還在門口，所以門是一般開門。runtime 與當站來源票釋放之後，A 停用、沒有供電就是 OFF、可以拆，
     * 當站仍是 11。
     * <p>封存之前先讓 discovery 沒有 C：通道開著時不再看目的端，所以列不變（通道開啟之後，只有當站權威或傳送無法回滾會封存）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_seal_release_windows", tickLimit = 3200)
    public void permanent_general_seal_releases_root(TestContext c) {
        var label = "permanent_general_seal_releases_root";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        Runnable none = () -> { };
        e.guard(() -> {
            M7ExploreCorridorGameTests.corridor(e, label, sid -> {
                var selected = M7ExploreCorridorGameTests.select(e, sid, 0, M7ExploreCorridorGameTests.approach(e, sid, 0, QuantumCandidate.New.class), label);
                M7ExploreFixture.awaitCommitted(e, selected, label, none, id -> M7ExploreFixture.awaitDestination(e, id, 800, label, none, world -> {
                    M7ExploreFixture.generate(e, world);
                    M7ExploreFixture.awaitReady(e, sid, label, none, ready -> {
                        c.assertTrue("HomeRuntime".equals(M7HomeCorridorGameTests.ownerType(e.chamber)), "M8_T11_PRECONDITION：封存之前還有出發的 runtime：" + M7HomeCorridorGameTests.ownerType(e.chamber));
                        e.assertSourceTicketOnB(sid);
                        M7ExploreCorridorGameTests.discovery(e, List.of(e.entry.universeId()));
                        e.hold(5, () -> {
                            if (!ready.equals(e.homeRow())) throw new GameTestException("DESTINATION_SEAL_AFTER_READY（" + label + "）：通道開啟之後不以目的端的原因封存：" + e.homeRow());
                        }, () -> loseTraveller(e, ready, world, label));
                    });
                }));
            });
        });
    }

    private static void loseTraveller(HomeEntry e, HomeSessionRecord ready, ServerWorld destination, String label) {
        var c = e.c;
        var sid = ready.sessionUuid();
        var lost = e.player(0).getUuid();
        var fault = M5GameTestSupport.installNativeMoveFault(c, lost, destination.getRegistryKey(), 1, 1, e.hooks);
        var rejected = capture(e);
        hud(e, 0, label + "（跨越之前）");
        M5GameTestSupport.standInDoorway(e.player(0), e.frame, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.INSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
        e.nextTick(() -> {
            M5GameTestSupport.standInDoorway(e.player(0), e.frame, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.OUTSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
            M7HomeDoorGameTests.rejectingWrites(e.journal, sid, () -> HomePassage.tick(e.server, ready));
            c.assertTrue(fault.destinationHits() == 1 && fault.otherHits() == 1, "M8_T11_PRECONDITION：移動與回滾都被拒：" + fault.hits());
            var tickets = M5GameTestSupport.destinationTickets(destination, sid);
            c.assertTrue(ready.equals(e.homeRow()) && M7HomePassageSupport.door(e.b, e.frame).equals(OPEN) && tickets.isEmpty() && hud(e, 0, label + "（寫入被拒）").overlays().isEmpty()
                            && rejected.matching(Level.ERROR, sid.toString(), "但這筆寫入被拒", lost.toString()).size() == 1,
                    "REJECTED_SEAL_NOT_PAUSED（" + label + "）：寫入被拒之後列不變、門一般開門、C 的票釋放，記一則 ERROR：" + M7HomePassageSupport.door(e.b, e.frame) + " " + tickets + " " + e.homeRow());
            M7ExploreFixture.elapse(e, M7ExploreFixture.passageBackoff(e, sid));
            var capture = capture(e);
            awaitSealed(e, ready, lostSeal(ready, lost), destination, OPEN, 2, label, sealed -> {
                requireOneError(e, capture, sealed, label, lost.toString(), "不拉回");
                var left = e.player(0).getPos();
                releaseRoot(e, sealed, label, () -> {
                    c.assertTrue(fault.destinationHits() == 1 && fault.otherHits() == 1 && e.player(0).getPos().equals(left),
                            "TRAVELLER_MOVED（" + label + "）：不重送、不拉回這位玩家：" + fault.hits() + " " + e.player(0).getPos());
                    requireStation(e, 11, label);
                    c.assertTrue(e.a.setBlockState(e.frame.controllerPos(), Blocks.AIR.getDefaultState()) && !ChamberRegistryState.get(e.server).registry().records().containsKey(e.chamber)
                                    && sealed.equals(e.homeRow()),
                            "SEALED_ROOT_NOT_DISMANTLED（" + label + "）：解除之後可以拆掉 A 的 Controller，封存的列不變");
                    discard(e, sid, label);
                });
            });
        });
    }

    /** {@code ready} 因為 {@code lost} 的傳送無法回滾而封存：通道時間與跨越者不變。 */
    private static HomeSessionRecord lostSeal(HomeSessionRecord ready, UUID lost) {
        var h = ready.home();
        return ready.withExplore(SessionState.SEALED, new Home(h.selection(), h.committedAtGameTime(), h.passageOpenedAtGameTime(), h.passageExpiresAtGameTime(), h.crossed(), List.of(lost),
                h.stopReason(), h.stoppedAtGameTime(), h.closeIntent(), Optional.empty()), ready.explore().orElseThrow().withSealedReason(Optional.of(ExploreSeal.TRANSFER_RECOVERY_REQUIRED)));
    }

    /**
     * 通道開著時當站權威持續失效。
     * <ol>
     * <li>第一趟讀不到：當場封存成 AUTHORITY_UNREADABLE，保留通道時間。之後讀得到，再以開服集合模擬重啟，甲在艙內：HomePassage 仍不重開，連寫入都不嘗試。這裡只模擬 HomePassage 的開服集合；
     *     回程終局 owner 開服之後以 RESTART_CLOSED 收尾，由 ExploreDoor 的 {@code general_ready_restart_closed} 驗（T11 審查 TESTS-1）。</li>
     * <li>第二趟（T12 Step 0，T11 審查 PRODUCTION-02）：通道開著時判出錯配，寫入被拒；到期之前退避期內不重寫。到期的 tick 當站只是無法判斷，仍以當初判定的原因封存，不放棄、不交 EXPIRED。</li>
     * <li>第三趟在到期的 tick 才變成錯配：先封存成永久原因，不讓 EXPIRED 先凍結，所以 A 還有解除的路。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_seal_ready_windows", tickLimit = 2200)
    public void ready_authority_failure_seals_before_expiry(TestContext c) {
        var label = "ready_authority_failure_seals_before_expiry";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.whenReady(e, label, 1200, () -> {
                var ready = openedFixture(e, 189, 0, label);
                EntryAuthorityFault.arm(c, e.entry, EntryStatus.AUTHORITY_UNREADABLE, e.hooks);
                awaitSealed(e, ready, ExploreSeal.AUTHORITY_UNREADABLE, null, 3, label + "/讀不到", sealed -> {
                    EntryAuthorityFault.disarm(e.entry);
                    var sid = sealed.sessionUuid();
                    M7HomePassageSupport.restartAsNewInstance(e.server, sid);
                    var before = M7HomePassageSupport.counts(sid);
                    var after = capture(e);
                    e.hold(5, () -> {
                        // 帶著通道時間的列本來就回不了 COLLAPSING；嘗試過就會留下 WARN。
                        var tried = after.matching(Level.WARN, sid.toString());
                        if (!sealed.equals(e.homeRow()) || !tried.isEmpty()) throw new GameTestException("OPENED_SEAL_REOPENED（" + label + "）：開過通道的封存不重開：tried=" + tried.size() + " " + e.homeRow());
                    }, () -> {
                        M7HomePassageSupport.requireAdvanced(c, sid, before, label + "/重啟之後");
                        c.assertTrue(capture.matching(Level.ERROR, sid.toString()).isEmpty(), "SEAL_ERROR（" + label + "）：讀不到不是永久原因，沒有 ERROR");
                        M4CandidateTestAccess.removeMeasuredForTeardown(e.server, sid);
                        e.nextTick(() -> keepPendingAtExpiry(e, capture, label + "/待重試", () -> expireInvalid(e, capture, label + "/到期")));
                    });
                });
            });
        });
    }

    /** 已開通道的 fixture 列，交給 HomePassage 推進；{@code elapsed} 是通道已經開了多久。 */
    private static HomeSessionRecord openedFixture(HomeEntry e, int slot, long elapsed, String label) {
        var ready = M7ExploreFixture.ready(e, slot, now(e) - elapsed);
        hud(e, 0, label + "（通道開啟）");
        M7HomePassageSupport.enableHomePassage(ready.sessionUuid(), e.hooks);
        return ready;
    }

    /** 上面第二趟：判出永久失效、寫入被拒，到期之前不重寫；到期的 tick 當站無法判斷，仍以當初的原因封存。 */
    private static void keepPendingAtExpiry(HomeEntry e, LogCapture capture, String label, Runnable then) {
        var c = e.c;
        var ready = openedFixture(e, 197, 1190, label);
        var sid = ready.sessionUuid();
        EntryAuthorityFault.arm(c, e.entry, EntryStatus.ENTRY_AUTHORITY_INVALID, e.hooks);
        M7HomeDoorGameTests.rejectingWrites(e.journal, sid, () -> HomePassage.tick(e.server, ready));
        int warned = capture.matching(Level.WARN, sid.toString(), "SEALED(ENTRY_AUTHORITY_INVALID) 沒有落盤").size();
        c.assertTrue(ready.equals(e.homeRow()) && warned == 1, "M8_T12_PRECONDITION（" + label + "）：通道開著時判出錯配，寫入被拒：warned=" + warned + " " + e.homeRow());
        EntryAuthorityFault.arm(c, e.entry, EntryStatus.UNKNOWN, e.hooks);
        M7HomeClosureGameTests.until(c, label + "/expiry", 15, () -> {
            if (!ready.equals(e.homeRow())) throw new GameTestException("REJECTED_SEAL_REWRITTEN（" + label + "）：到期之前、退避期內不重寫：" + e.homeRow());
            return now(e) >= ready.home().passageExpiresAtGameTime();
        }, e.step(() -> awaitSealed(e, ready, ExploreSeal.ENTRY_AUTHORITY_INVALID, null, 1, label, sealed -> {
            requireOneError(e, capture, sealed, label);
            EntryAuthorityFault.disarm(e.entry);
            M4CandidateTestAccess.removeMeasuredForTeardown(e.server, sid);
            e.nextTick(then);
        })), e.timeout(label + "/expiry"));
    }

    private static void expireInvalid(HomeEntry e, LogCapture capture, String label) {
        var ready = openedFixture(e, 190, 1190, label);
        M7HomeClosureGameTests.until(e.c, label + "/expiry", 15, () -> {
            if (!ready.equals(e.homeRow())) throw new GameTestException("M8_T11_PRECONDITION（" + label + "）：到期之前列不變：" + e.homeRow());
            return now(e) >= ready.home().passageExpiresAtGameTime();
        }, e.step(() -> {
            // 這個 callback 在到期後的第一個 END tick 之前。
            EntryAuthorityFault.arm(e.c, e.entry, EntryStatus.ENTRY_AUTHORITY_INVALID, e.hooks);
            awaitSealed(e, ready, ExploreSeal.ENTRY_AUTHORITY_INVALID, null, 1, label, sealed -> {
                requireOneError(e, capture, sealed, label);
                releaseRoot(e, sealed, label, () -> discard(e, sealed.sessionUuid(), label));
            });
        }), e.timeout(label + "/expiry"));
    }

    /**
     * V15：可重試的封存，退避與重試。
     * <ol>
     * <li>確認目的地時 allocation ledger 有未確認的寫入，連續兩次封存成 ALLOCATION_IO_FAILED：退避 200、400 tick，WARN 只記一則。</li>
     * <li>第三次確認成功，退避歸零。接著寫 C 的投影方塊失敗一次，封存成 PROJECTION_FAILED：退避是 200，WARN 一則、沒有 ERROR，A 不能解除。</li>
     * <li>退避期內甲走出再走進艙，不重試。期滿之後他再走進來：checked 回到 COLLAPSING，同一個 C 準備完成、通道開啟。</li>
     * </ol>
     * 第 1 點由測試讓退避提早期滿（長度不變），第 3 點等真的 200 tick。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_seal_writer_windows", tickLimit = 4200)
    public void writer_fault_seals_retryable_then_recovers(TestContext c) {
        var label = "writer_fault_seals_retryable_then_recovers";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.whenReady(e, label, 0, () -> {
                var row = M7ExploreFixture.collapsing(e, 185, now(e));
                var converge = M7ExploreFixture.unconfirm(e, CollapseAuthorities.Authority.ALLOCATION_LEDGER);
                hud(e, 0, label + "（推進之前）");
                M7HomePassageSupport.enableHomePassage(row.sessionUuid(), e.hooks);
                awaitSealed(e, row, ExploreSeal.ALLOCATION_IO_FAILED, null, 20, label + "/配置", sealed -> failAgain(e, capture, row, sealed, label, () -> {
                    converge.run();
                    failWriter(e, capture, row, label);
                }));
            });
        });
    }

    /** 第一次封存退避 200 tick；讓它提早期滿，甲重新進艙，重試又在同一步失敗：回到 COLLAPSING 再封存，退避加倍。 */
    private static void failAgain(HomeEntry e, LogCapture capture, HomeSessionRecord row, HomeSessionRecord sealed, String label, Runnable then) {
        var sid = row.sessionUuid();
        var backoff = M7ExploreFixture.passageBackoff(e, sid);
        e.c.assertTrue(backoff.delayTicks() == 200, "BACKOFF_NOT_STARTED（" + label + "）：第一次可重試的封存退避 200 tick：" + backoff.delayTicks());
        M7ExploreFixture.elapse(e, backoff);
        var writes = M7HomePassageSupport.watchWrites(e.c, e.pages, sid, 0, e.hooks);
        reenter(e, () -> { }, label + "/再失敗", () -> M7HomeClosureGameTests.until(e.c, label + "/failed_again", 20, () -> writes.kinds().size() >= 2, e.step(() -> {
            M7HomePassageSupport.unwatch(writes);
            e.c.assertTrue(writes.kinds().equals(List.of("state:COLLAPSING guard=true", "state:SEALED guard=true")) && sealed.equals(e.homeRow()),
                    "SECOND_FAILURE_WRONG（" + label + "）：重試之後以同一個原因再封存：" + writes.kinds() + " " + e.homeRow());
            e.c.assertTrue(backoff.delayTicks() == 400, "BACKOFF_NOT_DOUBLED（" + label + "）：連續第二次失敗，退避加倍：" + backoff.delayTicks());
            var seen = hud(e, 0, label + "（再封存）");
            int warned = capture.matching(Level.WARN, sid.toString(), "SEALED(ALLOCATION_IO_FAILED)，可重試").size();
            e.c.assertTrue(seen.overlays().equals(List.of(SEALED)) && warned == 1, "SECOND_FAILURE_REPORT（" + label + "）：每次封存都提示，同一個原因的 WARN 只記一則：" + seen + " " + warned);
            then.run();
        }), e.step(() -> { throw new GameTestException("SEAL_NOT_RETRIED（" + label + "）：退避期滿之後，原參與者進艙要重試：" + writes.kinds() + " " + e.homeRow()); })));
    }

    /** 第三次確認目的地成功，C 物化；投影方塊寫入失敗一次。 */
    private static void failWriter(HomeEntry e, LogCapture capture, HomeSessionRecord row, String label) {
        var c = e.c;
        var sid = row.sessionUuid();
        var id = M7ExploreFixture.destination(row);
        var fault = M5GameTestSupport.installProjectionWriteFault(c, UniverseKeys.world(id, DimensionRole.OVERWORLD), ProjectionWriter.Mode.FIRST_WRITE, 1, e.hooks);
        var backoff = M7ExploreFixture.passageBackoff(e, sid);
        M7ExploreFixture.elapse(e, backoff);
        reenter(e, () -> { }, label + "/確認成功", () -> M7ExploreFixture.awaitDestination(e, id, 100, label, () -> { }, world -> {
            M7ExploreFixture.generate(e, world);
            awaitSealed(e, row, ExploreSeal.PROJECTION_FAILED, world, 400, label, sealed -> {
                int sealedAt = e.server.getTicks();
                c.assertTrue(backoff.delayTicks() == 200, "BACKOFF_NOT_RESET（" + label + "）：確認目的地成功之後退避重新算：" + backoff.delayTicks());
                c.assertTrue(fault.hits() == 1 && capture.matching(Level.WARN, sid.toString(), "SEALED(PROJECTION_FAILED)，可重試").size() == 1 && capture.matching(Level.ERROR, sid.toString()).isEmpty()
                        && !gate().permanentlySealedOnly(e.server, e.chamber), "RETRYABLE_SEAL_WRONG（" + label + "）：可重試的封存記一則 WARN、沒有 ERROR，A 不能解除");
                Runnable still = () -> { if (!sealed.equals(e.homeRow())) throw new GameTestException("RETRIED_IN_BACKOFF（" + label + "）：退避期內不重試：" + e.homeRow()); };
                reenter(e, still, label + "/退避期內", () -> e.hold(10, still, () -> {
                    M7HomePassageSupport.moveLive(e, 0, e.a, M7HomePassageSupport.OUTSIDE_A, "甲離開當站");
                    M7HomeClosureGameTests.until(c, label + "/backoff", 220, () -> {
                        still.run();
                        return e.server.getTicks() - sealedAt > 200;
                    }, e.step(() -> retryAfterBackoff(e, new M7ExploreDoorGameTests.Station(row, world, null), label)), e.timeout(label + "/backoff"));
                }));
            });
        }));
    }

    /** 甲走出當站，隔三個 tick 再走進艙內；{@code each} 每 tick 執行一次。 */
    static void reenter(HomeEntry e, Runnable each, String label, Runnable then) {
        M7HomePassageSupport.moveLive(e, 0, e.a, M7HomePassageSupport.OUTSIDE_A, "甲離開當站（" + label + "）");
        e.hold(3, each, () -> {
            M7HomePassageSupport.moveLive(e, 0, e.b, M7HomePassageSupport.INSIDE_B, "甲回到當站艙內（" + label + "）");
            then.run();
        });
    }

    private static void retryAfterBackoff(HomeEntry e, M7ExploreDoorGameTests.Station station, String label) {
        var writes = M7HomePassageSupport.watchWrites(e.c, e.pages, station.sid(), 0, e.hooks);
        M7HomePassageSupport.moveLive(e, 0, e.b, M7HomePassageSupport.INSIDE_B, "甲在退避期滿之後進艙");
        M7HomeClosureGameTests.until(e.c, label + "/retried", 20, () -> !writes.kinds().isEmpty(), e.step(() -> M7ExploreFixture.awaitReady(e, station.sid(), label, () -> { }, ready -> {
            e.c.assertTrue(writes.kinds().equals(List.of("state:COLLAPSING guard=true", "state:PASSAGE_READY guard=true")) && writes.error == null,
                    "RETRY_WRITES_WRONG（" + label + "）：先回到 COLLAPSING，再開通道：" + writes.kinds() + " " + writes.error);
            var id = M7ExploreFixture.destination(ready);
            e.c.assertTrue(id.equals(M7ExploreFixture.destination(station.row())) && M7ExploreFixture.projection(e, id).equals("COMPLETE")
                            && M5GameTestSupport.projectionMismatches(station.destination(), e.frame, false).isEmpty(),
                    "RETRIED_ELSEWHERE（" + label + "）：重試的是同一個 C，投影完整：" + ready);
            M7HomePassageSupport.unwatch(writes);
            M7ExploreFixture.finishTrip(e, 0, station.destination(), label, e::finish);
        })), e.step(() -> { throw new GameTestException("SEAL_NOT_RETRIED（" + label + "）：退避期滿之後，原參與者進艙要重試：" + e.homeRow()); }));
    }

    /**
     * V15、D-33：準備期間當站讀不到，封存成 AUTHORITY_UNREADABLE（只在重啟之後重試）。同一個 instance 即使讀得到了、甲重新進艙，也不重試，A 也不能解除。接著當站的投影紀錄變成錯配；
     * 以開服集合模擬重啟，甲一直在艙內。權威還無法判斷時不重試，也不用掉這次觸發；判斷得出持續失效時，不必重新進艙就 checked 回到 COLLAPSING，登記當站來源票的 owner，再由準備改封成永久的
     * ENTRY_AUTHORITY_INVALID，ERROR 恰一則。之後 A 可以解除。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_seal_restart_windows", tickLimit = 2200)
    public void unreadable_seal_then_invalid_becomes_permanent_after_restart(TestContext c) {
        var label = "unreadable_seal_then_invalid_becomes_permanent_after_restart";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var capture = capture(e);
            M7ExploreDoorGameTests.travel(e, 188, label, world -> {
                hud(e, 0, label + "（封存之前）");
                EntryAuthorityFault.arm(c, e.entry, EntryStatus.AUTHORITY_UNREADABLE, e.hooks);
            }, station -> awaitSealed(e, station.row(), ExploreSeal.AUTHORITY_UNREADABLE, station.destination(), 20, label + "/讀不到", sealed -> {
                var sid = station.sid();
                c.assertTrue(capture.matching(Level.WARN, sid.toString(), "SEALED(AUTHORITY_UNREADABLE)，可重試（只在重啟之後").size() == 1 && capture.matching(Level.ERROR, sid.toString()).isEmpty()
                        && !gate().permanentlySealedOnly(e.server, e.chamber), "RESTART_ONLY_SEAL_WRONG（" + label + "）：只在重啟之後重試的封存記一則 WARN、沒有 ERROR，A 不能解除");
                EntryAuthorityFault.disarm(e.entry);
                Runnable still = () -> { if (!sealed.equals(e.homeRow())) throw new GameTestException("RETRIED_WITHOUT_RESTART（" + label + "）：本 instance 自己封存的不重試：" + e.homeRow()); };
                var before = M7HomePassageSupport.counts(sid);
                // 退避先期滿，不重試才是因為只限重啟之後。
                M7ExploreFixture.elapse(e, M7ExploreFixture.passageBackoff(e, sid));
                reenter(e, still, label, () -> e.hold(5, still, () -> {
                    M7HomePassageSupport.requireAdvanced(c, sid, before, label + "/重啟之前");
                    M7ExploreFixture.mismatchStation(e);
                    EntryAuthorityFault.arm(c, e.entry, EntryStatus.UNKNOWN, e.hooks);
                    M7HomePassageSupport.restartAsNewInstance(e.server, sid);
                    e.hold(3, () -> { if (!sealed.equals(e.homeRow())) throw new GameTestException("RETRIED_WHILE_UNKNOWN（" + label + "）：權威無法判斷時不重試：" + e.homeRow()); }, () -> {
                        EntryAuthorityFault.disarm(e.entry);
                        e.nextTick(() -> {
                            c.assertTrue(station.row().equals(e.homeRow()), "RESTART_RETRY_NOT_COMMITTED（" + label + "）：重啟之後權威持續失效，也要回到 COLLAPSING，不必重新進艙：" + e.homeRow());
                            c.assertTrue("HomeResume".equals(M7HomeCorridorGameTests.ownerType(e.chamber)),
                                    "RETRY_OWNER_MISSING（" + label + "）：回到 COLLAPSING 之後要登記當站來源票的 owner：" + M7HomeCorridorGameTests.ownerType(e.chamber));
                            e.assertSourceTicketOnB(sid);
                            awaitSealed(e, station.row(), ExploreSeal.ENTRY_AUTHORITY_INVALID, station.destination(), 20, label + "/改封", invalid -> {
                                requireOneError(e, capture, invalid, label);
                                releaseRoot(e, invalid, label, () -> discard(e, sid, label));
                            });
                        });
                    });
                }));
            }));
        });
    }
}
