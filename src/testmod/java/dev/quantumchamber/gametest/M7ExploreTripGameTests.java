package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomePassageSupport.comparator;
import static dev.quantumchamber.gametest.M7HomePassageSupport.power;

import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.UniverseDiscoveryState;
import dev.quantumchamber.chamber.ChamberActivationService;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberDoorService.DoorState;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessionGateway.StartResult;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.CollapseBackoff;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus;
import dev.quantumchamber.collapse.HomeRootFence;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.AllCrossed;
import dev.quantumchamber.persistence.HomeSessionRecord.Close;
import dev.quantumchamber.persistence.HomeSessionRecord.CloseReason;
import dev.quantumchamber.persistence.HomeSessionRecord.DoorGoal;
import dev.quantumchamber.persistence.HomeSessionRecord.Expired;
import dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal;
import dev.quantumchamber.persistence.HomeSessionRecord.ParticipantClosed;
import dev.quantumchamber.persistence.HomeSessionRecord.Phase;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * M8 T10：從投影艙 B 經一般門前往另一個宇宙 C 的完整旅程（M8 spec 5.3～5.5；V07、V08、V13）。出發、選門、返還、塌縮、準備、開通道、跨越都由真實的流程推進；測試只做玩家的動作，
 * 另外在 C 物化之後先同步生成預載範圍的地形，等待的上限才不受地形生成的快慢影響。
 * <p>M8 T11：同艙一次一趟（V12），旅程中原艙拆除（V14）。封存的案在 {@link M7ExploreSealGameTests}。
 * <p>另有一段驗投影 ledger 的寫入未確認時，由還在的一般門列收斂：它不是 PersistentState，沒有人收斂的話，每座投影艙都無法核對身分，這一趟也收不了尾。
 */
public final class M7ExploreTripGameTests implements FabricGameTest {
    private static final String COLLAPSED = "message.quantumchamber.m5.collapsed", PASSAGE_OPENED = "message.quantumchamber.m5.passage_opened", PASSAGE_CLOSED = "message.quantumchamber.m5.passage_closed",
            ARRIVED_NEW = "message.quantumchamber.m5.arrived_new", ARRIVED_EXISTING = "message.quantumchamber.m5.arrived_existing",
            BUSY = "message.quantumchamber.m7.chamber_busy", CONTROLLER_PASSAGE = "message.quantumchamber.m8.controller_passage";
    private static final float YAW = 37.5f, PITCH = -12.25f;

    // ---------------------------------------------------------------- 共用

    private static long now(HomeEntry e) { return e.server.getOverworld().getTime(); }
    private static M7HomeEntryGameTests.Hud hud(HomeEntry e, int index, String where) { return M7HomeEntryGameTests.hud(e.c, e.f.players.get(index), where); }

    /** 出發到走廊，第 {@code index} 位走到最近一扇候選是 {@code kind} 的門前，把 SID 與門交給 {@code then}。 */
    private static void departTo(HomeEntry e, int index, Class<? extends QuantumCandidate> kind, String label, BiConsumer<UUID, DoorKey> then) {
        M7ExploreCorridorGameTests.corridor(e, label, sid -> then.accept(sid, M7ExploreCorridorGameTests.approach(e, sid, index, kind)));
    }

    /** 艙內放一個裝了 5 個 {@code item} 的箱子，回傳它的位置。 */
    private static BlockPos chest(ServerWorld world, ChamberFrame frame, Item item) {
        var pos = ChamberGeometry.localToWorld(frame, 4, 1, 4);
        ChamberProtectionService.get().authorizedMutation(() -> world.setBlockState(pos, Blocks.CHEST.getDefaultState(), 3));
        ((ChestBlockEntity) world.getBlockEntity(pos)).setStack(0, new ItemStack(item, 5));
        return pos;
    }

    private static NbtCompound contents(ServerWorld world, BlockPos chest) {
        return world.getBlockEntity(chest) instanceof ChestBlockEntity entity ? entity.createNbt(world.getRegistryManager()) : null;
    }

    /** 磁碟上這位玩家的 playerdata 記的世界。 */
    private static String savedWorld(HomeEntry e, UUID player) {
        try { return M5CollapseDiskEvidence.playerDimension(e.server.getSavePath(WorldSavePath.ROOT), player); }
        catch (IOException failure) { throw new GameTestException("playerdata 讀取失敗：" + failure); }
    }

    /** 第 {@code index} 位剛跨越到 C：同 XYZ、yaw、pitch，到達提示恰是 {@code arrival}，沒有任何 actionbar。HUD 要先讀空。 */
    private static void requireArrived(HomeEntry e, int index, ServerWorld destination, String arrival, String label) {
        var player = e.player(index);
        e.c.assertTrue(M7ExploreFixture.arrived(e, index, destination) && player.getYaw() == YAW && player.getPitch() == PITCH, "ARRIVAL_WRONG（" + label + "）：跨越者在 C 的同 XYZ、yaw、pitch："
                + player.getServerWorld().getRegistryKey().getValue() + " " + player.getPos() + " " + player.getYaw() + "/" + player.getPitch());
        var seen = hud(e, index, label + "（跨越之後）");
        e.c.assertTrue(seen.titles().equals(M5GameTestSupport.arrivalTitle(arrival)) && seen.overlays().isEmpty(), "ARRIVAL_TITLE（" + label + "）：到達提示恰是 " + arrival + "，沒有別的提示：" + seen);
    }

    /** 唯一的參與者跨越到 C，這一趟以 ALL_CROSSED 收尾：收據恰是 {@code ready} 加上跨越者與結案，當站的門開著，占用與票都解除。 */
    private static void crossAlone(HomeEntry e, HomeSessionRecord ready, ServerWorld destination, String arrival, String label, Runnable then) {
        var sid = ready.sessionUuid();
        M7ExploreFixture.stepAcross(e, 0, YAW, PITCH, () -> {
            requireArrived(e, 0, destination, arrival, label);
            M7ExploreFixture.awaitGone(e, sid, destination, label, () -> {
                var receipt = M7ExploreDoorGameTests.receipt(e, sid);
                long at = receipt != null && receipt.home().closeIntent() instanceof Close close ? close.closedAtGameTime() : -1;
                var expected = M7ExploreFixture.withCrossed(ready, List.of(e.player(0).getUuid())).withClose(new Close(CloseReason.ALL_CROSSED, at, DoorGoal.OPEN, new AllCrossed()));
                e.c.assertTrue(expected.equals(receipt), "RECEIPT_NOT_EXACT（" + label + "）：全員跨越的收據：" + receipt);
                e.c.assertTrue(M7HomePassageSupport.plainDoor(e.b, e.frame, true), "CLOSE_DOOR_WRONG（" + label + "）：收尾之後當站的門是一般開門：" + M7HomePassageSupport.door(e.b, e.frame));
                then.run();
            });
        });
    }

    // ---------------------------------------------------------------- V07

    /**
     * V07：B→新的宇宙 C。
     * <ol>
     * <li>乙選 NEW 的門；提交 COLLAPSING 時寫入由這個候選推導的 C，兩人都看到量子態塌縮。</li>
     * <li>全員回 B，C 物化。C 的投影 checkpoint 開始時：列仍是 COLLAPSING、投影紀錄是 PENDING、discovery 已追加、B 門是 sealed 膜、A 比較器 11。</li>
     * <li>READY：一個刷新週期內 B 比較器 15、A 比較器 11（到期之前再核一次），B 門 passable，兩人都看到通道已開啟。C 的投影完整、紀錄 COMPLETE，第一位觀察者是選門的乙。外人按 B 的 Controller，門不變，看到艙體維持封鎖。</li>
     * <li>甲跨越：同 XYZ、yaw、pitch，title 是進入新的宇宙。Crossed 寫出的當下，磁碟上的 playerdata 還不在 C；確認之後才存成 C。乙這時沒有收到提示。</li>
     * <li>乙留在 B。到期以 EXPIRED 收尾，收據 exact，列移除，B 門開。只有乙看到通道已關閉。</li>
     * </ol>
     * 從選門到收尾，每個 tick 都核對沒有取過原艙的票、沒有人到 A、A 的 Controller 沒有上鎖；A 的方塊與箱子內容從頭到尾不變。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_trip_new_windows", tickLimit = 5000)
    public void b_to_new_c_full_trip(TestContext c) {
        var label = "b_to_new_c_full_trip";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> {
            chest(e.a, e.frame, Items.DIAMOND);
            M7HomePassageSupport.sealSnapshotFloor(e.a, e.frame);
            var origin = M7HomePassageSupport.chamberSnapshot(e.a, e.frame);
            departTo(e, 1, QuantumCandidate.New.class, label, (sid, door) -> {
                var selected = M7ExploreCorridorGameTests.select(e, sid, 1, door, label);
                for (int i = 0; i < 2; i++) hud(e, i, label + "（選門之後）");
                Runnable watch = () -> M7ExploreFixture.requireRootUntouched(e, label);
                M7ExploreFixture.awaitCommitted(e, selected, label, watch, id -> {
                    for (int i = 0; i < 2; i++) requireTold(e, i, COLLAPSED, label);
                    c.assertTrue(M7ExploreFixture.world(e, id) == null && M7ExploreFixture.projection(e, id).equals("ABSENT"), "M8_T10_PRECONDITION：提交的當下 C 還沒有物化、沒有投影");
                    var probe = M5GameTestSupport.installChunkCheckpointProbe(c, UniverseKeys.world(id, DimensionRole.OVERWORLD), 0, call -> "state=" + e.homeRow().state() + " projection="
                            + M7ExploreFixture.projection(e, id) + " observer=" + observer(e, id) + " sealed=" + M7HomePassageSupport.doorIs(e.b, e.frame, DoorState.sealed(e.frame.outwardFacing())) + " A=" + comparator(e.a, e.frame), e.hooks);
                    M7ExploreFixture.awaitDestination(e, id, 800, label, watch, world -> {
                        M7ExploreFixture.generate(e, world);
                        M7ExploreFixture.awaitReady(e, sid, label, watch, ready -> {
                            var expected = "state=COLLAPSING projection=PENDING observer=" + e.player(1).getUuid() + " sealed=true A=11";
                            c.assertTrue(!probe.calls().isEmpty() && probe.calls().getFirst().observed().equals(expected), "PREPARE_STAGE_WRONG：C 的投影 checkpoint 開始時是 " + expected + "：" + probe.calls());
                            M5TestHooks.CHUNK_CHECKPOINT_PROBE.remove(probe);
                            M7HomeClosureGameTests.until(c, label + "/comparators", 45, () -> {
                                watch.run();
                                return comparator(e.b, e.frame) == 15 && comparator(e.a, e.frame) == 11;
                            }, e.step(() -> {
                                opened(e, ready, id, world, label);
                                requireOriginUnchanged(e, origin, label + "/READY");
                                crossFirst(e, ready, world, origin, watch, label);
                            }), e.step(() -> { throw new GameTestException("READY_COMPARATOR（" + label + "）：開通道之後 B 15、A 11：" + comparator(e.b, e.frame) + " " + comparator(e.a, e.frame)); }));
                        });
                    });
                });
            });
        });
    }

    private static void requireTold(HomeEntry e, int index, String key, String label) {
        var overlays = hud(e, index, label + "/" + key).overlays();
        e.c.assertTrue(Collections.frequency(overlays, key) == 1, "PROMPT_MISSING（" + label + "）：第 " + (index + 1) + " 位看到 " + key + " 恰一則：" + overlays);
    }

    /** 磁碟上 discovery 記的第一位觀察者；沒有這個宇宙、或不可進入時寫明。 */
    private static String observer(HomeEntry e, UniverseId id) {
        try {
            return UniverseDiscoveryState.load(e.server.getSavePath(WorldSavePath.ROOT)).find(id)
                    .map(record -> record.gameplayEligible() ? record.firstObserver().map(UUID::toString).orElse("NONE") : "INELIGIBLE").orElse("ABSENT");
        } catch (IOException failure) { throw new GameTestException("discovery 讀取失敗：" + failure); }
    }

    private static void requireOriginUnchanged(HomeEntry e, Map<String, Object> before, String label) {
        var after = M7HomePassageSupport.chamberSnapshot(e.a, e.frame);
        e.c.assertTrue(before.equals(after), "ORIGIN_CHANGED（" + label + "）：A 的方塊與容器內容不變：" + M7HomePassageSupport.snapshotDiff(before, after, e.frame));
    }

    /** 通道剛開啟：提示、C 的投影與紀錄、目的世界的票，以及外人按 B 的 Controller。 */
    private static void opened(HomeEntry e, HomeSessionRecord ready, UniverseId id, ServerWorld world, String label) {
        var c = e.c;
        for (int i = 0; i < 2; i++) requireTold(e, i, PASSAGE_OPENED, label);
        var mismatches = M5GameTestSupport.projectionMismatches(world, e.frame, false);
        c.assertTrue(mismatches.isEmpty() && M7ExploreFixture.projection(e, id).equals("COMPLETE"), "PROJECTION_INCOMPLETE（" + label + "）：C 的投影完整、紀錄 COMPLETE：" + M7ExploreFixture.projection(e, id) + " " + mismatches.size());
        var tickets = M5GameTestSupport.destinationTickets(world, ready.sessionUuid()).keySet();
        c.assertTrue(tickets.equals(M5GameTestSupport.preloadArea(e.frame)), "DESTINATION_TICKETS（" + label + "）：通道期間持有 C 的預載票：" + tickets);
        var visitor = M7ExploreFixture.visitor(e);
        M7ExploreFixture.place(e, visitor, e.b, M7ExploreFixture.front(e));
        M7HomeEntryGameTests.hud(c, visitor, label + "（按 Controller 之前）");
        var used = M5GameTestSupport.interact(e.b, e.frame.controllerPos(), visitor.player());
        var told = M7HomeEntryGameTests.hud(c, visitor, label + "（按 Controller 之後）").overlays();
        c.assertTrue(!used.isAccepted() && told.equals(List.of(BUSY, CONTROLLER_PASSAGE)) && ready.equals(e.homeRow()) && M7HomePassageSupport.doorIs(e.b, e.frame, DoorState.passable(e.frame.outwardFacing())),
                "CONTROLLER_PASSAGE（" + label + "）：外人按 B 的 Controller，門與列不變，看到艙體維持封鎖：" + used + " " + told);
        M7ExploreFixture.place(e, visitor, e.a, M7ExploreFixture.front(e));
    }

    private static void crossFirst(HomeEntry e, HomeSessionRecord ready, ServerWorld world, Map<String, Object> origin, Runnable watch, String label) {
        var c = e.c;
        var first = e.player(0);
        var there = world.getRegistryKey().getValue().toString();
        String[] atWrite = {"沒有寫出"};
        var writes = M7HomePassageSupport.watchWrites(c, e.pages, ready.sessionUuid(), 0, e.hooks);
        writes.onCrossedWrite = row -> atWrite[0] = savedWorld(e, first.getUuid());
        hud(e, 0, label + "（跨越之前）");
        M7ExploreFixture.stepAcross(e, 0, YAW, PITCH, () -> {
            watch.run();
            requireArrived(e, 0, world, ARRIVED_NEW, label);
            var crossed = M7ExploreFixture.withCrossed(ready, List.of(first.getUuid()));
            c.assertTrue(crossed.equals(e.homeRow()) && writes.error == null, "CROSSED_WRONG（" + label + "）：Crossed 恰加甲一位，其他欄位不變：" + e.homeRow() + " " + writes.error);
            c.assertTrue(!atWrite[0].equals("沒有寫出") && !atWrite[0].equals(there), "PLAYERDATA_BEFORE_CROSSED（" + label + "）：Crossed 寫出的當下，playerdata 還不在 C：" + atWrite[0]);
            c.assertTrue(savedWorld(e, first.getUuid()).equals(there), "PLAYERDATA_NOT_SAVED（" + label + "）：Crossed 確認之後存下甲的 playerdata：" + savedWorld(e, first.getUuid()));
            c.assertTrue(e.inB(e.player(1)), "STAYED_PLAYER_MOVED（" + label + "）：沒有跨越的乙留在 B");
            M7ExploreFixture.requireNotTold(e, 1, label + "（甲跨越之後的乙）");
            M7HomePassageSupport.unwatch(writes);
            expire(e, crossed, world, origin, watch, label);
        });
    }

    private static void expire(HomeEntry e, HomeSessionRecord crossed, ServerWorld world, Map<String, Object> origin, Runnable watch, String label) {
        var c = e.c;
        long expires = crossed.home().passageExpiresAtGameTime();
        var handoff = M7ExploreDoorGameTests.watchHandoff(e);
        M7HomeClosureGameTests.until(c, label + "/near_expiry", 1250, () -> {
            watch.run();
            if (!crossed.equals(e.homeRow())) throw new GameTestException("CLOSED_BEFORE_EXPIRY（" + label + "）：到期之前列不變：" + e.homeRow());
            return now(e) >= expires - 5;
        }, e.step(() -> {
            c.assertTrue(comparator(e.b, e.frame) == 15 && comparator(e.a, e.frame) == 11, "READY_COMPARATOR（" + label + "）：通道期間 B 15、A 11：" + comparator(e.b, e.frame) + " " + comparator(e.a, e.frame));
            var before = M7ExploreDoorGameTests.observed(e, handoff, crossed, label);
            M7ExploreDoorGameTests.awaitClosed(e, before, new Close(CloseReason.EXPIRED, expires, DoorGoal.OPEN, new Expired(expires)), "OPEN/NONE", List.of(List.of(), List.of(PASSAGE_CLOSED)), label, watch, () -> {
                c.assertTrue(e.player(0).getServerWorld() == world && e.inB(e.player(1)), "PLAYERS_MOVED_BY_CLOSE（" + label + "）：收尾不移動任何人");
                requireOriginUnchanged(e, origin, label + "/收尾之後");
                M7ExploreFixture.awaitGone(e, crossed.sessionUuid(), world, label, e::finish);
            });
        }), e.timeout(label + "/near_expiry"));
    }

    // ---------------------------------------------------------------- V08

    /**
     * V08：從 B 選 EXISTING，回到已有這座艙 COMPLETE 投影的 C。C 的艙內有裝了物品的箱子，側牆缺一格，門關著。READY 時箱子內容相同、外殼已修復、門開著，projection ledger 的檔案不變；
     * 跨越之後看到進入另一個宇宙。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_trip_existing_windows", tickLimit = 2600)
    public void existing_revisit_repairs_and_keeps_chest(TestContext c) {
        var label = "existing_revisit_repairs_and_keeps_chest";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> {
            var id = UniverseId.of(UUID.randomUUID());
            var world = M6ProfileProbePhases.fixtureSource(e.server, id, "normal");
            e.hooks.add(M7HomeClosureGameTests.holdChunks(world, e.frame));
            project(e, world, id);
            var chest = chest(world, e.frame, Items.EMERALD);
            var kept = contents(world, chest);
            var wall = ChamberGeometry.localToWorld(e.frame, 0, 3, 3);
            c.assertTrue(new ChamberDoorService().applyTarget(world, e.frame, DoorState.CLOSED).succeeded(), "M8_T10_PRECONDITION：C 的門關著");
            ChamberProtectionService.get().authorizedMutation(() -> world.setBlockState(wall, Blocks.AIR.getDefaultState(), 3));
            c.assertTrue(M5GameTestSupport.projectionMismatches(world, e.frame, true).contains(wall) && kept != null && M7ExploreFixture.projection(e, id).equals("COMPLETE"), "M8_T10_PRECONDITION：C 的側牆缺一格、箱子在、紀錄 COMPLETE");
            // 當站不在候選池，所以 EXISTING 的門一定是 C。
            M7ExploreCorridorGameTests.discovery(e, List.of(e.entry.universeId(), id));
            var ledger = projectionFile(e);
            departTo(e, 0, QuantumCandidate.Existing.class, label, (sid, door) -> {
                var selected = M7ExploreCorridorGameTests.select(e, sid, 0, door, label);
                Runnable watch = () -> M7ExploreFixture.requireRootUntouched(e, label);
                M7ExploreFixture.awaitCommitted(e, selected, label, watch, target -> {
                    c.assertTrue(target.equals(id), "DESTINATION_WRONG（" + label + "）：目的地是候選指定的 C：" + target);
                    M7ExploreFixture.awaitReady(e, sid, label, watch, ready -> {
                        c.assertTrue(kept.equals(contents(world, chest)), "REVISIT_CHEST_LOST：重訪不清艙內，箱子內容相同：" + contents(world, chest));
                        var mismatches = M5GameTestSupport.projectionMismatches(world, e.frame, true);
                        c.assertTrue(mismatches.isEmpty() && M7HomePassageSupport.plainDoor(world, e.frame, true), "REVISIT_NOT_REPAIRED：外殼已修復、門開著：" + mismatches + " " + M7HomePassageSupport.door(world, e.frame));
                        c.assertTrue(ledger.equals(projectionFile(e)), "REVISIT_LEDGER_WRITTEN：projection ledger 不變");
                        hud(e, 0, label + "（跨越之前）");
                        crossAlone(e, ready, world, ARRIVED_EXISTING, label, e::finish);
                    });
                });
            });
        });
    }

    /** 這座艙先前去過 C：以正式的寫入順序留下 COMPLETE 的投影（與 {@link HomeEntry} 造當站的步驟相同）。 */
    private static void project(HomeEntry e, ServerWorld world, UniverseId id) {
        var authorities = CollapseAuthorities.get(e.server);
        var index = ProjectionProtectionIndex.get(e.server);
        var pending = authorities.writeProjection(new ProjectionLedger.Entry(e.chamber, id, DimensionRole.OVERWORLD, e.frame.controllerPos(), e.frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
        index.confirmed(pending);
        e.c.assertTrue(ProjectionWriter.write(world, e.frame, ProjectionWriter.Mode.FIRST_WRITE).status() == ProjectionWriter.Status.WRITTEN, "M8_T10_FIXTURE：C 的投影寫入");
        index.confirmed(authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE)));
    }

    /** projection ledger 檔案的 SHA-256。 */
    private static Object projectionFile(HomeEntry e) { return M7HomePassageSupport.stores(e.server).get("file:" + ProjectionLedger.FILE_NAME); }

    // ---------------------------------------------------------------- V13

    /** V13：A 沒有供電、側牆缺一格、已停用，從 B 照樣出發、選 NEW 的門、走完到 C 並收尾。全程不取原艙的票，A 維持原樣。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_trip_root_off_windows", tickLimit = 3400)
    public void root_off_general_trip_completes(TestContext c) {
        var label = "root_off_general_trip_completes";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var root = new M7HomeEntryGameTests.RootFaults(e);
            e.hooks.add(root::restoreAll);
            var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(e.server).registry());
            e.hooks.add(() -> lifecycle.setEnabled(e.chamber, true));
            root.breakWall();
            c.assertTrue(lifecycle.setEnabled(e.chamber, false) && !e.a.isReceivingRedstonePower(e.frame.controllerPos()), "M8_T10_PRECONDITION：A 停用、沒有供電");
            M7HomePassageSupport.sealSnapshotFloor(e.a, e.frame);
            var origin = M7HomePassageSupport.chamberSnapshot(e.a, e.frame);
            departTo(e, 0, QuantumCandidate.New.class, label, (sid, door) -> {
                var selected = M7ExploreCorridorGameTests.select(e, sid, 0, door, label);
                Runnable watch = () -> M7ExploreFixture.requireRootUntouched(e, label);
                M7ExploreFixture.awaitCommitted(e, selected, label, watch, id -> M7ExploreFixture.awaitDestination(e, id, 800, label, watch, world -> {
                    M7ExploreFixture.generate(e, world);
                    M7ExploreFixture.awaitReady(e, sid, label, watch, ready -> {
                        hud(e, 0, label + "（跨越之前）");
                        crossAlone(e, ready, world, ARRIVED_NEW, label, () -> {
                            watch.run();
                            requireOriginUnchanged(e, origin, label);
                            var record = ChamberRegistryState.get(e.server).registry().records().get(e.chamber);
                            c.assertTrue(record != null && !record.enabled(), "ORIGIN_CHANGED（" + label + "）：收尾之後 A 仍停用：" + record);
                            e.finish();
                        });
                    });
                }));
            });
        });
    }

    // ---------------------------------------------------------------- 投影寫入未確認

    /**
     * C 的投影 COMPLETE 寫入讀回失敗一次，ledger 未確認，這一趟封存成 PROJECTION_FAILED。甲離開當站，所以沒有人會觸發重試。未確認期間，投影艙都讀成 AUTHORITY_UNREADABLE；退避解除之後由封存的
     * 這一列收斂，當站恢復 VALID。之後沒有再準備過 C，所以收斂的那一列也要登記保護索引，C 的外殼才受保護。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_ledger_sealed_windows", tickLimit = 2400)
    public void general_projection_write_failure_converges_while_sealed(TestContext c) {
        var label = "general_projection_write_failure_converges_while_sealed";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            e.hooks.add(() -> M7HomePassageSupport.healLedger(e.server));
            var fault = new M5TestHooks.CheckedReadFault[1];
            M7ExploreDoorGameTests.travel(e, 178, label, world -> {
                fault[0] = M5GameTestSupport.installCheckedReadFault(c, ProjectionLedger.FILE_NAME, 1, 1, e.hooks);
                hud(e, 0, label + "（寫入之前）");
            }, station -> M7ExploreSealGameTests.awaitSealed(e, station.row(), ExploreSeal.PROJECTION_FAILED, station.destination(), 400, label, sealed -> {
                var unread = HomeEndpointAuthority.inspectEntry(e.server, e.entry);
                c.assertTrue(fault[0].hits() == 1 && !M7ExploreFixture.ledgerConfirmed(e) && unread == EntryStatus.AUTHORITY_UNREADABLE, "M8_T10_PRECONDITION：投影寫入未確認，當站讀成 AUTHORITY_UNREADABLE：" + unread);
                M7HomePassageSupport.moveLive(e, 0, e.a, M7HomePassageSupport.OUTSIDE_A, "甲離開當站");
                waitForLedger(e, station, sealed, label);
            }));
        });
    }

    /** C 的投影：ledger 與保護索引都是 COMPLETE，外殼受保護。 */
    private static void requireProtected(HomeEntry e, M7ExploreDoorGameTests.Station station, String label) {
        var key = station.destination().getRegistryKey();
        var ledger = M7ExploreFixture.projection(e, M7ExploreFixture.destination(station.row()));
        var indexed = ProjectionProtectionIndex.get(e.server).intersecting(key, ChamberGeometry.bounds(e.frame)).stream().map(ProjectionLedger.Entry::status).toList();
        boolean shell = ProjectionProtectionIndex.protectedCell(e.server, key, ChamberGeometry.localToWorld(e.frame, 0, 3, 3));
        e.c.assertTrue(ledger.equals("COMPLETE") && indexed.equals(List.of(ProjectionLedger.Entry.Status.COMPLETE)) && shell,
                "PROJECTION_UNPROTECTED（" + label + "）：收斂之後，C 的投影紀錄與保護索引都是 COMPLETE，外殼受保護：ledger=" + ledger + " index=" + indexed + " shell=" + shell);
    }

    private static void waitForLedger(HomeEntry e, M7ExploreDoorGameTests.Station station, HomeSessionRecord sealed, String label) {
        Runnable waiting = () -> {
            if (!sealed.equals(e.homeRow()) || !M5GameTestSupport.destinationTickets(station.destination(), station.sid()).isEmpty())
                throw new GameTestException("SEALED_ROW_CHANGED（" + label + "）：沒有人進艙，封存不變：" + e.homeRow());
        };
        e.hold(5, waiting, () -> {
            e.c.assertTrue(!M7ExploreFixture.ledgerConfirmed(e), "M8_T10_PRECONDITION：退避期內還沒有收斂");
            // 只解除退避（正式是 200 tick），收斂由 HomePassage 自己做。
            ((CollapseBackoff) M4CandidateTestAccess.get(M4CandidateTestAccess.get(CollapseAuthorities.get(e.server), "projection"), "backoff")).reset();
            M7HomeClosureGameTests.until(e.c, label + "/converged", 10, () -> {
                waiting.run();
                return M7ExploreFixture.ledgerConfirmed(e);
            }, e.step(() -> {
                var status = HomeEndpointAuthority.inspectEntry(e.server, e.entry);
                e.c.assertTrue(status == EntryStatus.VALID, "STATION_NOT_RESTORED（" + label + "）：收斂之後當站恢復 VALID：" + status);
                requireProtected(e, station, label);
                M7ExploreSealGameTests.discard(e, station.sid(), label);
            }), e.step(() -> { throw new GameTestException("LEDGER_NOT_CONVERGED（" + label + "）：封存的列也要收斂投影 ledger：" + e.homeRow()); }));
        });
    }

    /**
     * 通道開著時投影 ledger 變成未確認，甲按當站的 Controller 結束這一趟。結案已凍結，但當站暫時核對不了，所以門、列與占用都保留；他看到的是艙體的量子通道，不是回程的字句。退避解除之後由這一列
     * 收斂，終局 owner 以凍結的結案收尾，艙解除占用。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_ledger_close_windows", tickLimit = 3400)
    public void general_close_waits_for_ledger_then_completes(TestContext c) {
        var label = "general_close_waits_for_ledger_then_completes";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var handoff = M7ExploreDoorGameTests.watchHandoff(e);
            M7ExploreDoorGameTests.openPassage(e, 179, label, station -> M7HomeClosureGameTests.until(c, label + "/comparator", 45, () -> comparator(e.b, e.frame) == 15,
                    e.step(() -> closeUnconfirmed(e, handoff, station, label)), e.timeout(label + "/comparator")));
        });
    }

    private static void closeUnconfirmed(HomeEntry e, M7ExploreDoorGameTests.Handoff handoff, M7ExploreDoorGameTests.Station station, String label) {
        var c = e.c;
        var before = M7ExploreDoorGameTests.observed(e, handoff, station.row(), label);
        var converge = M7ExploreFixture.unconfirm(e, CollapseAuthorities.Authority.PROJECTION_LEDGER);
        var close = new Close(CloseReason.PARTICIPANT_CLOSED, now(e), DoorGoal.CLOSE_IF_CLEAR_ELSE_OPEN, new ParticipantClosed(e.player(0).getUuid(), Phase.PASSAGE, now(e)));
        var frozen = station.row().withClose(close);
        var used = M5GameTestSupport.interact(e.b, e.frame.controllerPos(), e.player(0));
        c.assertTrue(used.isAccepted() && frozen.equals(e.homeRow()), "CLOSE_NOT_FROZEN（" + label + "）：參與者關門先凍結結案：" + used + " " + e.homeRow());
        var told = hud(e, 0, label + "（凍結之後）").overlays();
        c.assertTrue(told.equals(List.of(PASSAGE_CLOSED, CONTROLLER_PASSAGE)), "FROZEN_CLOSE_PROMPT（" + label + "）：通道已關閉，之後是艙體的字句，不是回程的：" + told);
        e.hold(10, () -> {
            if (!frozen.equals(e.homeRow()) || !M7HomePassageSupport.doorIs(e.b, e.frame, DoorState.passable(e.frame.outwardFacing())))
                throw new GameTestException("CLOSED_WHILE_UNCONFIRMED（" + label + "）：當站核對不了時，保留凍結的結案、門與列：" + M7HomePassageSupport.door(e.b, e.frame) + " " + e.homeRow());
        }, () -> {
            converge.run();
            M7ExploreDoorGameTests.awaitClosed(e, before, close, "CLOSED/NONE", List.of(List.of()), label, () -> { },
                    () -> M7ExploreFixture.awaitGone(e, station.sid(), station.destination(), label, () -> {
                        requireProtected(e, station, label);
                        e.finish();
                    }));
        });
    }

    // ---------------------------------------------------------------- M8 T11：同艙一次一趟（V12）與旅程中的 Dead Chamber（V14）

    private static SuperpositionSessionManager gate() { return (SuperpositionSessionManager) ChamberSessions.gateway(); }

    /**
     * V12：B→C 的每個狀態（ARMING、SUPERPOSITION、MEASURED、DORMANT、COLLAPSING、PASSAGE_READY、已凍結的 CLOSE），同一座艙的 A 與另一座投影 D 都不能出發（{@link #requireExclusive}）。A 與 D
     * 都有電、門關著，艙內各有一位帶著藥效的外人，只差占用；列一移除，A 就載著那位外人出發。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_one_trip_windows", tickLimit = 5000)
    public void one_trip_per_chamber_during_b_to_c(TestContext c) {
        var label = "one_trip_per_chamber_during_b_to_c";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> {
            e.beforeClose(() -> M7ExploreCorridorGameTests.abandonGeneral(e));
            var id = UniverseId.of(UUID.randomUUID());
            var other = M6ProfileProbePhases.fixtureSource(e.server, id, "normal");
            e.hooks.add(M7HomeClosureGameTests.holdChunks(other, e.frame));
            project(e, other, id);
            ChamberControllerBlock.refreshState(other, e.frame.controllerPos());
            c.assertTrue(new ChamberDoorService().applyTarget(other, e.frame, DoorState.CLOSED).succeeded()
                            && gate().entryVerified(other, (ChamberControllerBlockEntity) other.getBlockEntity(e.frame.controllerPos())),
                    "M8_T11_FIXTURE：D 是已核實的投影艙，門關著");
            power(other, e.frame, true);
            M7HomePassageSupport.holdBTicking(e.b, e.frame, e.hooks);
            M7HomeClosureGameTests.until(c, label + "/b_ready", 400, () -> M7HomePassageSupport.entryTicking(e.b, e.frame), e.step(() -> {
                e.requireStarted();
                var inRoot = guest(e, e.a);
                var inOther = guest(e, other);
                Consumer<SessionState> exclusive = state -> requireExclusive(e, other, inRoot, inOther, state, label);
                exclusive.accept(SessionState.ARMING);
                e.awaitSuperposition(label, active -> {
                    var sid = active.sessionUuid();
                    exclusive.accept(SessionState.SUPERPOSITION);
                    var door = M7ExploreCorridorGameTests.approach(e, sid, 0, QuantumCandidate.New.class);
                    hud(e, 0, label + "（選門之前）");
                    var selected = M7ExploreCorridorGameTests.select(e, sid, 0, door, label);
                    exclusive.accept(SessionState.MEASURED);
                    // HomePassage 還沒有登記這個 SID，所以選定之後停在 DORMANT：runtime 已釋放，占用只剩 journal 的列。
                    M7ExploreCorridorGameTests.awaitSettled(e, sid, label, () -> {
                        exclusive.accept(SessionState.MEASURED);
                        M7HomePassageSupport.enableHomePassage(sid, e.hooks);
                        M7ExploreSealGameTests.reenter(e, () -> { }, label, () -> M7ExploreFixture.awaitCommitted(e, selected, label, () -> { }, destination -> {
                            exclusive.accept(SessionState.COLLAPSING);
                            M7ExploreFixture.awaitDestination(e, destination, 100, label, () -> { }, world -> {
                                M7ExploreFixture.generate(e, world);
                                M7ExploreFixture.awaitReady(e, sid, label, () -> { }, ready -> {
                                    exclusive.accept(SessionState.PASSAGE_READY);
                                    freezeThenClose(e, world, exclusive, label);
                                });
                            });
                        }));
                    });
                });
            }), e.timeout(label + "/b_ready"));
        });
    }

    /** 帶著藥效、站在 {@code world} 這座艙內的外人；案結束時斷線。 */
    private static ConnectedGameTestPlayer guest(HomeEntry e, ServerWorld world) {
        var guest = M7ExploreFixture.visitor(e);
        guest.player().setNoGravity(true);
        guest.player().addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1_000_000));
        M7ExploreFixture.place(e, guest, world, Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(e.frame, 3, 1, 3)));
        return guest;
    }

    /**
     * 這一刻 B 的列是 {@code state}，整座艙被占用。同艙的 A 與 D 除了占用都符合出發條件，直接要求出發都被拒、沒有副作用；兩端的比較器都是 11，A 不能拆；艙內的外人關門，都看到艙體使用中恰一則。
     */
    private static void requireExclusive(HomeEntry e, ServerWorld other, ConnectedGameTestPlayer inRoot, ConnectedGameTestPlayer inOther, SessionState state, String label) {
        var c = e.c;
        var pos = e.frame.controllerPos();
        var row = e.homeRow();
        var where = label + "/" + state + (row != null && row.home().closeIntent() instanceof Close ? "/CLOSE" : "") + (M7HomeCorridorGameTests.ownerType(e.chamber) == null ? "/沒有 runtime" : "");
        c.assertTrue(row != null && row.state() == state, "M8_T11_PRECONDITION（" + where + "）：列的狀態：" + row);
        c.assertTrue(gate().globalChamberBusy(e.server, e.chamber), "CHAMBER_NOT_BUSY（" + where + "）：旅程期間整座艙被占用；runtime 釋放之後靠 journal 的列");
        var origin = e.f.controller();
        var projection = (ChamberControllerBlockEntity) other.getBlockEntity(pos);
        var activation = new ChamberActivationService();
        c.assertTrue(activation.evaluateReadiness(e.a, origin).accepted() && e.a.isReceivingRedstonePower(pos) && !origin.rearmRequiresPlayerClose()
                        && activation.evaluateEntryReadiness(other, projection).accepted() && ChamberActivationService.entryPowered(other, pos) && !projection.rearmRequiresPlayerClose(),
                "M8_T11_PRECONDITION（" + where + "）：A 與 D 除了占用都符合出發條件");
        var fromRoot = gate().start(e.a, origin, List.of(inRoot.player().getUuid()));
        var fromOther = gate().start(other, projection, List.of(inOther.player().getUuid()));
        c.assertTrue(fromRoot == StartResult.REJECTED && fromOther == StartResult.REJECTED && row.equals(e.homeRow()) && e.f.record() == null && M7HomeCorridorGameTests.provisionalSid(e.chamber) == null,
                "SECOND_TRIP_STARTED（" + where + "）：同一座艙一次一趟：A=" + fromRoot + " D=" + fromOther + " row=" + e.homeRow() + " origin=" + e.f.record());
        ChamberControllerBlock.refreshState(e.a, pos);
        ChamberControllerBlock.refreshState(other, pos);
        c.assertTrue(comparator(e.a, e.frame) == 11 && comparator(other, e.frame) == 11 && !ChamberProtectionService.get().mayMutate(e.a, pos),
                "OTHER_END_NOT_BUSY（" + where + "）：A 與 D 都是 11，A 不能拆：" + comparator(e.a, e.frame) + " " + comparator(other, e.frame));
        M7HomeEntryGameTests.requireCloseHint(c, e.a, e.frame, inRoot, BUSY, where + "/A");
        M7HomeEntryGameTests.requireCloseHint(c, other, e.frame, inOther, BUSY, where + "/D");
    }

    /** 當站的側牆缺一格：結案凍結，修好之前列還在，仍是一次一趟。修好之後列移除，A 載著艙內的外人出發；再讓 A 斷電，等他回到 A。 */
    private static void freezeThenClose(HomeEntry e, ServerWorld destination, Consumer<SessionState> exclusive, String label) {
        var c = e.c;
        var sid = e.homeRow().sessionUuid();
        var wall = ChamberGeometry.localToWorld(e.frame, 0, 3, 3);
        var brick = e.b.getBlockState(wall);
        Runnable repair = () -> ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(wall, brick, 3));
        e.hooks.add(repair);
        ChamberProtectionService.get().authorizedMutation(() -> e.b.setBlockState(wall, Blocks.AIR.getDefaultState(), 3));
        M7HomeClosureGameTests.until(c, label + "/frozen", 5, () -> e.homeRow().home().closeIntent() instanceof Close, e.step(() -> {
            exclusive.accept(SessionState.PASSAGE_READY);
            repair.run();
            M7HomeClosureGameTests.until(c, label + "/origin_departed", 400, () -> e.homeRow() == null && e.f.record() != null, e.step(() -> {
                c.assertTrue(!e.journal.allSessions().containsKey(sid) && M5GameTestSupport.destinationTickets(destination, sid).isEmpty(),
                        "TRIP_NOT_CLOSED（" + label + "）：A 出發之前，這一趟已收完");
                e.f.power();
                M7HomeClosureGameTests.until(c, label + "/origin_returned", 600, () -> e.f.record() == null && !gate().globalChamberBusy(e.server, e.chamber), e.step(e::finish),
                        e.timeout(label + "/origin_returned"));
            }), e.step(() -> { throw new GameTestException("ORIGIN_STILL_BLOCKED（" + label + "）：列移除之後 A 可以出發：" + e.homeRow() + " origin=" + e.f.record()); }));
        }), e.timeout(label + "/frozen"));
    }

    /** V14(a)：已選一般門、目的宇宙剛確認，A 的紀錄就不在了（開服掃描也跑過）。列不受影響，照常開通道、跨越、收尾。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_dead_selected_windows", tickLimit = 3200)
    public void dead_root_selected_general_trip_completes(TestContext c) {
        var label = "dead_root_selected_general_trip_completes";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var root = new M7HomeEntryGameTests.RootFaults(e);
            e.hooks.add(root::restoreAll);
            M7ExploreDoorGameTests.travel(e, 186, label, world -> loseRoot(e, root, label), station -> M7ExploreFixture.awaitReady(e, station.sid(), label, () -> { }, ready -> {
                hud(e, 0, label + "（跨越之前）");
                crossAlone(e, ready, station.destination(), ARRIVED_NEW, label, e::finish);
            }));
        });
    }

    /** A 的紀錄移除，再跑一次原艙停用防線的開服掃描；一般門列不變。 */
    private static void loseRoot(HomeEntry e, M7HomeEntryGameTests.RootFaults root, String label) {
        var row = e.homeRow();
        root.removeRecord();
        HomeRootFence.bootstrap(e.server);
        e.c.assertTrue(row.equals(e.homeRow()), "DEAD_ROOT_STOPPED_TRIP（" + label + "）：一般門旅程不因原艙拆除而停止：" + e.homeRow());
    }

    /** V14(b)：在走廊、還沒選門時，A 的紀錄不在了。一般門照樣可選，選了照常走完到 C 並收尾。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_dead_unselected_windows", tickLimit = 3800)
    public void dead_root_unselected_general_trip_completes(TestContext c) {
        var label = "dead_root_unselected_general_trip_completes";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var root = new M7HomeEntryGameTests.RootFaults(e);
            e.hooks.add(root::restoreAll);
            departTo(e, 0, QuantumCandidate.New.class, label, (sid, door) -> {
                loseRoot(e, root, label);
                var selected = M7ExploreCorridorGameTests.select(e, sid, 0, door, label);
                Runnable watch = () -> M7ExploreFixture.requireRootUntouched(e, label);
                M7ExploreFixture.awaitCommitted(e, selected, label, watch, id -> M7ExploreFixture.awaitDestination(e, id, 800, label, watch, world -> {
                    M7ExploreFixture.generate(e, world);
                    M7ExploreFixture.awaitReady(e, sid, label, watch, ready -> {
                        hud(e, 0, label + "（跨越之前）");
                        crossAlone(e, ready, world, ARRIVED_NEW, label, e::finish);
                    });
                }));
            });
        });
    }

    /**
     * V14(d)：通道開著時 A 拆除，這一趟照常走完。之後在 C 與 B，艙內有人、有藥效、有電、門關著，都不能出發：比較器 0，關門看到原艙已拆除。對照：A 的紀錄還原之後，B 同樣的條件就出發。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_dead_after_windows", tickLimit = 4000)
    public void after_dead_trip_no_departure(TestContext c) {
        var label = "after_dead_trip_no_departure";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var root = new M7HomeEntryGameTests.RootFaults(e);
            e.hooks.add(root::restoreAll);
            M7ExploreDoorGameTests.openPassage(e, 191, label, station -> {
                loseRoot(e, root, label);
                crossAlone(e, station.row(), station.destination(), ARRIVED_NEW, label, () -> {
                    var world = station.destination();
                    e.hooks.add(M7HomeClosureGameTests.holdChunks(world, e.frame));
                    requireDead(e, world, label + "/C");
                    requireDead(e, e.b, label + "/B");
                    root.restoreRecord();
                    ChamberControllerBlock.refreshState(e.b, e.frame.controllerPos());
                    var sid = e.requireArming("RESTORED_ROOT_NOT_DEPARTED（" + label + "）").sessionUuid();
                    e.lowCancel(sid, label, e::finish);
                });
            });
        });
    }

    /** 甲在 {@code world} 的投影艙內，除了原艙都符合出發條件：關門看到原艙已拆除恰一則，比較器 0，直接要求出發也被拒，沒有副作用。 */
    private static void requireDead(HomeEntry e, ServerWorld world, String where) {
        var c = e.c;
        var pos = e.frame.controllerPos();
        M7HomePassageSupport.moveLive(e, 0, world, M7HomePassageSupport.INSIDE_B, "甲在艙內（" + where + "）");
        c.assertTrue(new ChamberDoorService().applyTarget(world, e.frame, DoorState.CLOSED).succeeded(), "M8_T11_FIXTURE（" + where + "）：門關著");
        power(world, e.frame, true);
        M7HomePassageSupport.enableEntry(world, e.frame, e.hooks);
        M7HomeEntryGameTests.requireCloseHint(c, world, e.frame, e.f.players.getFirst(), M7HomeEntryGameTests.DEAD_CHAMBER, where);
        var controller = (ChamberControllerBlockEntity) world.getBlockEntity(pos);
        var ready = new ChamberActivationService().evaluateEntryReadiness(world, controller);
        c.assertTrue(ready.accepted() && !controller.rearmRequiresPlayerClose(), "M8_T11_PRECONDITION（" + where + "）：除了原艙都符合出發條件：" + ready);
        var started = gate().start(world, controller, e.ids());
        ChamberControllerBlock.refreshState(world, pos);
        c.assertTrue(started == StartResult.REJECTED && comparator(world, e.frame) == 0 && e.homeRow() == null && !gate().globalChamberBusy(e.server, e.chamber),
                "DEAD_CHAMBER_DEPARTED（" + where + "）：原艙拆除之後不能出發，比較器 0：" + started + " " + comparator(world, e.frame) + " " + e.homeRow());
    }
}
