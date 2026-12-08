package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomePassageSupport.comparator;
import static dev.quantumchamber.gametest.M7HomePassageSupport.power;

import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.UniverseDiscoveryState;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberDoorService.DoorState;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.CollapseBackoff;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus;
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
import dev.quantumchamber.persistence.HomeSessionRecord.ParticipantClosed;
import dev.quantumchamber.persistence.HomeSessionRecord.Phase;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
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

/**
 * M8 T10：從投影艙 B 經一般門前往另一個宇宙 C 的完整旅程（M8 spec 5.3～5.5；V07、V08、V13）。出發、選門、返還、塌縮、準備、開通道、跨越都由真實的流程推進；測試只做玩家的動作，
 * 另外在 C 物化之後先同步生成預載範圍的地形，等待的上限才不受地形生成的快慢影響。
 * <p>最後一段驗投影 ledger 的寫入未確認時，由還在的一般門列收斂：它不是 PersistentState，沒有人收斂的話，每座投影艙都無法核對身分，這一趟也收不了尾。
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
        M7ExploreFixture.generateStation(e);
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
     * C 的投影 COMPLETE 寫入讀回失敗一次，ledger 未確認；當站接著斷電，列退回等待，沒有人進艙。未確認期間，投影艙都讀成 AUTHORITY_UNREADABLE；退避解除之後由這一列收斂，當站恢復 VALID，這一趟也收得了尾。
     * 之後沒有再準備過 C，所以收斂的那一列也要登記保護索引，C 的外殼才受保護。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_ledger_waiting_windows", tickLimit = 2600)
    public void general_projection_write_failure_converges_while_waiting(TestContext c) {
        var label = "general_projection_write_failure_converges_while_waiting";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            e.hooks.add(() -> M7HomePassageSupport.healLedger(e.server));
            var fault = new M5TestHooks.CheckedReadFault[1];
            M7ExploreDoorGameTests.travel(e, 178, label, world -> fault[0] = M5GameTestSupport.installCheckedReadFault(c, ProjectionLedger.FILE_NAME, 1, 1, e.hooks),
                    station -> M7HomeClosureGameTests.until(c, label + "/write_failed", 200, () -> fault[0].hits() == 1, e.step(() -> {
                        c.assertTrue(!M7ExploreFixture.ledgerConfirmed(e) && HomeEndpointAuthority.inspectEntry(e.server, e.entry) == EntryStatus.AUTHORITY_UNREADABLE && station.row().equals(e.homeRow()),
                                "M8_T10_PRECONDITION：投影寫入未確認，當站讀成 AUTHORITY_UNREADABLE：" + HomeEndpointAuthority.inspectEntry(e.server, e.entry) + " " + e.homeRow());
                        power(e.b, e.frame, false);
                        waitForLedger(e, station, label);
                    }), e.step(() -> { throw new GameTestException("PROJECTION_NOT_WRITTEN（" + label + "）：沒有寫到 C 的投影紀錄：" + e.homeRow()); })));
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

    private static void waitForLedger(HomeEntry e, M7ExploreDoorGameTests.Station station, String label) {
        Runnable waiting = () -> {
            if (!station.row().equals(e.homeRow()) || !M7HomePassageSupport.plainDoor(e.b, e.frame, true) || !M5GameTestSupport.destinationTickets(station.destination(), station.sid()).isEmpty())
                throw new GameTestException("NOT_WAITING（" + label + "）：當站斷電，列退回等待：" + M7HomePassageSupport.door(e.b, e.frame) + " " + e.homeRow());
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
                M7ExploreFixture.finishTrip(e, 0, station.destination(), label, e::finish);
            }), e.step(() -> { throw new GameTestException("LEDGER_NOT_CONVERGED（" + label + "）：列在等待期間也要收斂投影 ledger：" + e.homeRow()); }));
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
}
