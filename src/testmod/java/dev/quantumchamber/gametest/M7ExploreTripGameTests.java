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
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.CollapseBackoff;
import dev.quantumchamber.collapse.CollapseService;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.exploration.ExplorationJournal;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.passive.ParrotEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.c2s.play.ClientStatusC2SPacket;
import net.minecraft.network.packet.s2c.play.CloseScreenS2CPacket;
import net.minecraft.network.packet.s2c.play.DeathMessageS2CPacket;
import net.minecraft.network.packet.s2c.play.ParticleS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.Clearable;
import net.minecraft.util.Hand;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import org.apache.logging.log4j.Level;

/**
 * M8 T10：從投影艙 B 經一般門前往另一個宇宙 C 的完整旅程（M8 spec 5.3～5.5；V07、V08、V13）。出發、選門、返還、塌縮、準備、開通道、跨越都由真實的流程推進；測試只做玩家的動作，
 * 另外在 C 物化之後先同步生成預載範圍的地形，等待的上限才不受地形生成的快慢影響。
 * <p>M8 T11：同艙一次一趟（V12），旅程中原艙拆除（V14）。封存的案在 {@link M7ExploreSealGameTests}。
 * <p>M8 T12A：投影艙第一次出現（V23）。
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

    /**
     * 電路複製 V06 在 B 的複製區加的那一格：local (1,7,−1)，7×7×7 外、前面外殼頂邊的斜上方（tier 7 的複製區）。不和 B 的電源（Controller 正前方 local (3,6,−1)）、Controller 或門格相鄰，
     * 不影響 B 原本的供電。
     */
    private static BlockPos addedCircuit(ChamberFrame frame) {
        return ChamberSpaceCoordinates.block(frame, 1, 7, -1);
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
     * <p>電路複製 V06（spec 3.2 [P1]；使用者 2026-12-17 裁示「改在 M7 段＋補 JUnit」）：出發之前在 B 的複製區加一格紅石塊（{@link #addedCircuit}，A 沒有；不碰 B 原本在 Controller
     * 正前方的供電），甲到 C 之後，C 的同一格是紅石塊。防的風險：連續穿越時從原艙 A 複製，新投影 C 帶的不是出發的 B 改過的電路。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_trip_new_windows", tickLimit = 5000)
    public void b_to_new_c_full_trip(TestContext c) {
        var label = "b_to_new_c_full_trip";
        var e = new HomeEntry(c, 2, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> {
            var added = addedCircuit(e.frame);
            c.assertTrue(e.b.setBlockState(added, Blocks.REDSTONE_BLOCK.getDefaultState(), 3) && e.b.isReceivingRedstonePower(e.frame.controllerPos())
                    && !e.a.getBlockState(added).isOf(Blocks.REDSTONE_BLOCK), "V06_FIXTURE（" + label + "）：B 的複製區加一格紅石塊、B 仍有電，A 的同一格不是紅石塊");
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
            // 電路複製 V06：C 的投影帶著 B 出發之前加上的那一格（從出發的 B 複製，不是從 A）。
            var copied = world.getBlockState(addedCircuit(e.frame));
            c.assertTrue(copied.isOf(Blocks.REDSTONE_BLOCK), "CIRCUIT_NOT_FROM_B（" + label + "）：C 的 local (1,7,−1) 是 B 出發前加上的紅石塊：" + copied);
            var crossed = M7ExploreFixture.withCrossed(ready, List.of(first.getUuid()));
            c.assertTrue(crossed.equals(e.homeRow()) && writes.error == null, "CROSSED_WRONG（" + label + "）：Crossed 恰加甲一位，其他欄位不變：" + e.homeRow() + " " + writes.error);
            c.assertTrue(!atWrite[0].equals("沒有寫出") && !atWrite[0].equals(there), "PLAYERDATA_BEFORE_CROSSED（" + label + "）：Crossed 寫出的當下，playerdata 還不在 C：" + atWrite[0]);
            c.assertTrue(savedWorld(e, first.getUuid()).equals(there), "PLAYERDATA_NOT_SAVED（" + label + "）：Crossed 確認之後存下甲的 playerdata：" + savedWorld(e, first.getUuid()));
            // G2 J1（spec 6.2「M8 前往另一個宇宙」與「落盤」）：甲的紀錄有 C 一筆，LastFrom 是當站 B 所在宇宙的 UUID；磁碟上已在 C 的那份玩家檔裡，紀錄也有 C。
            var destination = M7ExploreFixture.destination(ready).value();
            var station = e.entry.universeId().value().toString();
            var recorded = ExplorationGameTestSupport.journalOf(first).find(destination);
            c.assertTrue(recorded.filter(entry -> entry.arrivals() == 1 && entry.lastFrom().equals(station) && entry.lastSession().equals(ready.sessionUuid())).isPresent(),
                    "JOURNAL_ARRIVAL_WRONG（" + label + "）：甲的紀錄有 C、LastFrom 是 B 的宇宙 " + station + "：" + recorded);
            var file = ExplorationGameTestSupport.readPlayerFile(e.server, first.getUuid());
            c.assertTrue(file != null && there.equals(file.getString("Dimension")) && ExplorationGameTestSupport.hasUniverse(ExplorationGameTestSupport.journalIn(file), destination, 1),
                    "JOURNAL_NOT_SAVED_WITH_THE_POSITION（" + label + "）：玩家檔已在 C 時，紀錄也有 C：" + (file == null ? "（沒有檔）" : file.get(ExplorationJournal.NBT_KEY)));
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
    private static void project(HomeEntry e, ServerWorld world, UniverseId id) { project(e, world, id, e.chamber); }

    /** 同上，留下投影的是 {@code chamber}（M9 T12：另一座已拆除的艙，不在 chamber registry）。 */
    private static void project(HomeEntry e, ServerWorld world, UniverseId id, UUID chamber) {
        var authorities = CollapseAuthorities.get(e.server);
        var index = ProjectionProtectionIndex.get(e.server);
        var pending = authorities.writeProjection(new ProjectionLedger.Entry(chamber, id, DimensionRole.OVERWORLD, e.frame.controllerPos(), e.frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
        index.confirmed(pending);
        e.c.assertTrue(ProjectionWriter.write(world, e.frame, ProjectionWriter.Mode.FIRST_WRITE).status() == ProjectionWriter.Status.WRITTEN, "M8_T10_FIXTURE：C 的投影寫入");
        index.confirmed(authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE)));
    }

    /**
     * M9 T12 V15 (2)（spec 4.2～4.4、[D-8]；同 V13 的接管斷言）：這座艙（Y）從投影艙 B 經一般門抽到 U（EXISTING）。U 在這座艙的位置留有另一座已拆除的艙 X 的 COMPLETE 投影（X 不在
     * chamber registry；ledger 與方塊以正式的寫入順序留下）；U 的艙內有裝了物品的箱子與一位非旁觀的外人 Q，側牆缺一格、門關著。READY 時：ledger 的 (X,U) 是 SUPERSEDED（SupersededBy＝Y）、
     * (Y,U) 是 COMPLETE、位置相同；保護索引的 uniqueSite 回 (Y,U)；箱子內容相同、Q 活著而且位置不變、沒有「投影艙第一次出現」；外殼已修復、門開著；接管的 INFO 恰一則。跨越之後看到進入
     * 另一個宇宙，這一趟以 ALL_CROSSED 收尾。M9 T13 Step 0（T12 規格席 M-1，「同 V13 的接管斷言」）：比照 V13 暫停協調器對 U 的外觀維護，修復寫入的格數等於與目標不同的不變量 cell 數
     * （26），READY 之前 U 的原生存檔 checkpoint 恰一次。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_general_door_takeover_windows", tickLimit = 2600)
    public void m7_home_m9_general_door_takeover_windows(TestContext c) {
        var label = "m7_home_m9_general_door_takeover_windows";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> {
            var capture = new LogCapture("quantumchamber");
            e.hooks.add(capture::close);
            var id = UniverseId.of(UUID.randomUUID());
            var world = M6ProfileProbePhases.fixtureSource(e.server, id, "normal");
            e.hooks.add(M7HomeClosureGameTests.holdChunks(world, e.frame));
            var old = UUID.randomUUID();
            project(e, world, id, old);
            var chest = chest(world, e.frame, Items.EMERALD);
            var kept = contents(world, chest);
            var q = M7ExploreFixture.visitor(e);
            M7ExploreFixture.place(e, q, world, ChamberSpaceCoordinates.position(e.frame, 2.5, 1, 4.5));
            q.player().changeGameMode(net.minecraft.world.GameMode.CREATIVE);
            q.player().setNoGravity(true);
            var qAt = q.player().getPos();
            var wall = ChamberGeometry.localToWorld(e.frame, 0, 3, 3);
            c.assertTrue(new ChamberDoorService().applyTarget(world, e.frame, DoorState.CLOSED).succeeded(), "M9_T12_PRECONDITION：U 的門關著");
            ChamberProtectionService.get().authorizedMutation(() -> world.setBlockState(wall, Blocks.AIR.getDefaultState(), 3));
            var authorities = CollapseAuthorities.get(e.server);
            // M9 T13 Step 0（T12 規格席 M-1）：比照 V13，暫停協調器對 U 的外觀維護（修復的格數才確定），並以 checkpoint 探針記下 U 之後的每一次原生存檔 checkpoint。
            M9TestHooks.pauseProjectionAppearance(c, world, e.frame.controllerPos(), e.hooks);
            int differing = M5GameTestSupport.projectionMismatches(world, e.frame, true).size();
            var checkpoints = M5GameTestSupport.installChunkCheckpointProbe(c, world.getRegistryKey(), 0,
                    call -> e.homeRow() == null ? "ABSENT" : e.homeRow().state().name(), e.hooks);
            c.assertTrue(M5GameTestSupport.projectionMismatches(world, e.frame, true).contains(wall) && differing == 26 && kept != null
                    && authorities.projection(old, id).value().filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE).isPresent()
                    && M7ExploreFixture.projection(e, id).equals("ABSENT"), "M9_T12_PRECONDITION：U 有 X 的 COMPLETE、側牆缺一格與門關著（與目標不同的不變量 cell＝26）、箱子在、"
                    + "Y 在 U 沒有紀錄：differing=" + differing);
            // 當站不在候選池，所以 EXISTING 的門一定是 U。
            M7ExploreCorridorGameTests.discovery(e, List.of(e.entry.universeId(), id));
            departTo(e, 0, QuantumCandidate.Existing.class, label, (sid, door) -> {
                var selected = M7ExploreCorridorGameTests.select(e, sid, 0, door, label);
                Runnable watch = () -> M7ExploreFixture.requireRootUntouched(e, label);
                M7ExploreFixture.awaitCommitted(e, selected, label, watch, target -> {
                    c.assertTrue(target.equals(id), "DESTINATION_WRONG（" + label + "）：目的地是候選指定的 U：" + target);
                    M7ExploreFixture.awaitReady(e, sid, label, watch, ready -> {
                        var x = authorities.projection(old, id).value().orElse(null);
                        var y = authorities.projection(e.chamber, id).value().orElse(null);
                        c.assertTrue(x != null && x.status() == ProjectionLedger.Entry.Status.SUPERSEDED && x.supersededBy().equals(java.util.Optional.of(e.chamber))
                                && y != null && y.status() == ProjectionLedger.Entry.Status.COMPLETE && y.site().equals(x.site()),
                                "TAKEOVER_LEDGER（" + label + "）：(X,U) SUPERSEDED（SupersededBy＝Y）、(Y,U) COMPLETE、同一位置：X=" + x + " Y=" + y);
                        c.assertTrue(HomeEndpointAuthority.inspectEntry(e.server, new HomeSessionRecord.EntryEndpoint(e.chamber, id, world.getRegistryKey().getValue(), DimensionRole.OVERWORLD,
                                e.frame.controllerPos(), e.frame.outwardFacing(), dev.quantumchamber.chamber.ChamberInstanceKind.PROJECTION)) == EntryStatus.VALID,
                                "TAKEOVER_NOT_VERIFIED（" + label + "）：uniqueSite 回 (Y,U)，U 的投影以 Y 的端點核實");
                        c.assertTrue(kept.equals(contents(world, chest)), "TAKEOVER_CHEST_LOST（" + label + "）：箱子內容相同：" + contents(world, chest));
                        c.assertTrue(q.player().isAlive() && q.player().getServerWorld() == world && q.player().getPos().equals(qAt), "TAKEOVER_BYSTANDER（" + label + "）：Q 活著、位置不變");
                        c.assertTrue(capture.marked(org.apache.logging.log4j.Level.INFO, CollapseService.LOG_MARKER.getName(), "投影艙第一次出現", sid.toString()).isEmpty()
                                && capture.marked(org.apache.logging.log4j.Level.INFO, CollapseService.LOG_MARKER.getName(), "接管舊外殼：", sid.toString()).size() == 1,
                                "TAKEOVER_ARRIVAL（" + label + "）：接管走修復、不經第一次出現，接管的 INFO 恰一則");
                        var mismatches = M5GameTestSupport.projectionMismatches(world, e.frame, true);
                        c.assertTrue(mismatches.isEmpty() && M7HomePassageSupport.plainDoor(world, e.frame, true), "TAKEOVER_NOT_REPAIRED（" + label + "）：外殼已修復、門開著：" + mismatches);
                        // M9 T13 Step 0（T12 規格席 M-1）：同 V13 的接管斷言——修復寫入的格數等於與目標不同的不變量 cell 數，READY 之前 U 的 checkpoint 恰一次（在 PREPARE 中）。
                        int repaired = M9TakeoverFixture.repairWritten(capture, sid);
                        var calls = checkpoints.calls();
                        c.assertTrue(repaired == differing, "TAKEOVER_REPAIR_COUNT（" + label + "）：修復寫入的格數＝與目標不同的不變量 cell 數：repaired=" + repaired
                                + " differing=" + differing);
                        c.assertTrue(calls.size() == 1 && !calls.getFirst().failed() && calls.getFirst().observed().equals("COLLAPSING"),
                                "TAKEOVER_CHECKPOINT_NOT_ONCE（" + label + "）：READY 之前 U 的原生存檔 checkpoint 恰一次（PREPARE 中）：" + calls);
                        hud(e, 0, label + "（跨越之前）");
                        crossAlone(e, ready, world, ARRIVED_EXISTING, label, e::finish);
                    });
                });
            });
        });
    }

    /** projection ledger 檔案的 SHA-256。 */
    private static Object projectionFile(HomeEntry e) { return M7HomePassageSupport.stores(e.server).get("file:" + ProjectionLedger.FILE_NAME); }

    // ---------------------------------------------------------------- V13

    /**
     * V13：A 沒有供電、側牆缺一格、已停用，B 的一般門旅程照樣選 NEW 的門、走完到 C 並收尾。全程不取原艙的票，A 維持原樣。
     * 投影艙電路 spec 9.1：出發時 A 要正常，所以 A 在出發（checked ARMING）之後才斷電（出發的 helper 扳回拉桿）、拆側牆、停用；快照在這之後才拍。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_trip_root_off_windows", tickLimit = 3400)
    public void root_off_general_trip_completes(TestContext c) {
        var label = "root_off_general_trip_completes";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> {
            var root = new M7HomeEntryGameTests.RootFaults(e);
            e.hooks.add(root::restoreAll);
            var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(e.server).registry());
            e.hooks.add(() -> lifecycle.setEnabled(e.chamber, true));
            M7HomePassageSupport.sealSnapshotFloor(e.a, e.frame);
            departTo(e, 0, QuantumCandidate.New.class, label, (sid, door) -> {
                root.breakWall();
                c.assertTrue(lifecycle.setEnabled(e.chamber, false) && !e.a.isReceivingRedstonePower(e.frame.controllerPos()), "M8_T10_PRECONDITION：出發之後 A 停用、沒有供電");
                var origin = M7HomePassageSupport.chamberSnapshot(e.a, e.frame);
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
                    // 投影艙電路 spec 第 4 節：對照的出發要 A 有電（這個 fixture 的 A 起初沒電）。
                    e.f.power();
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

    // ---------------------------------------------------------------- M10 V11：從投影艙出發時新宇宙的尺寸

    /**
     * M10 V11（spec 6.1；從 7 的舊投影出發）：A 是高階艙（錨點＋(0,2,0)、合金外裝甲、供電之後登記成 ADVANCED），當站 B 是 {@link HomeEntry} 以 7×7×7 寫的舊投影。從 B 選 NEW 的門到
     * C：C 的投影紀錄是尺寸 11 的 COMPLETE，本體外殼是目標、外裝甲 553 格都是素面合金；之後甲跨越到 C，這一趟以 ALL_CROSSED 收尾。防的風險：尺寸錯（照出發的 B 寫成 7）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m10_old_projection_trip_windows", tickLimit = 3400)
    public void m7_home_m10_old_projection_trip_windows(TestContext c) {
        var label = "m7_home_m10_old_projection_trip_windows";
        var e = advancedHomeEntry(c);
        e.guard(() -> {
            advancedRoot(e, label);
            var station = CollapseAuthorities.get(e.server).projection(e.chamber, e.entry.universeId()).value().orElse(null);
            c.assertTrue(station != null && station.tier() == ChamberTier.STANDARD, "M10_FIXTURE（" + label + "）：當站 B 是 7 的舊投影：" + station);
            tierTrip(e, label, ChamberTier.ADVANCED, () -> { });
        });
    }

    /**
     * M10 V11（spec 3.4 的已知行為，固定實際行為）：A 登記成 ADVANCED 之後斷電，再拆掉整圈外裝甲：登記紀錄仍是 ADVANCED（只在轉成通電時判定）。這時從 B 出發到新的 C，C 仍是尺寸 11。
     * 防的風險：尺寸來源偷讀 A 的方塊（違反 M8 5.3「目的端不讀 A」），或行為悄悄改變而沒有人知道。
     * 投影艙電路 spec 9.1：出發時 A 要有電，所以斷電、拆外裝甲改在出發之後、選門之前（旅程中 A 被占用，協調到 RETURNING 而不是 OFF）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m10_stripped_root_trip_windows", tickLimit = 3400)
    public void m7_home_m10_stripped_root_trip_windows(TestContext c) {
        var label = "m7_home_m10_stripped_root_trip_windows";
        var e = advancedHomeEntry(c);
        e.guard(() -> {
            advancedRoot(e, label);
            tierTrip(e, label, ChamberTier.ADVANCED, () -> {
                rootOff(e, label);
                ChamberGameTestBuilder.advancedArmor(e.a, e.frame, net.minecraft.block.Blocks.AIR.getDefaultState());
                var record = ChamberRegistryState.get(e.server).registry().records().get(e.chamber);
                c.assertTrue(record != null && record.tier() == ChamberTier.ADVANCED, "M10_FIXTURE（" + label + "）：A 斷電、拆掉外裝甲之後登記仍是 ADVANCED：" + record);
            });
        });
    }

    /**
     * M10 V11（spec 6.1 第 2 點「record 不存在時用 7」）：A 登記成 ADVANCED、斷電之後，B 出發到走廊、還沒選門時 A 的紀錄就不在了（比照 V14(b) 的 {@link #loseRoot}）。選 NEW 的門到 C：
     * C 是尺寸 7 的 COMPLETE，外裝甲的位置沒有素面合金。從原艙出發走不到這一點（M5 的閘門要原艙在 registry），所以放在這一段（spec 10.1 寫在 M5 層，實作的偏離）。
     * 防的風險：讀不到登記時卡住或亂猜尺寸（M8 D-7：拆除當下已在進行的旅程照常走完）。
     * 投影艙電路 spec 9.1：出發時 A 要有電，所以斷電改在出發之後、拿掉紀錄之前。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m10_removed_root_trip_windows", tickLimit = 3800)
    public void m7_home_m10_removed_root_trip_windows(TestContext c) {
        var label = "m7_home_m10_removed_root_trip_windows";
        var e = advancedHomeEntry(c);
        e.guard(() -> {
            advancedRoot(e, label);
            var root = new M7HomeEntryGameTests.RootFaults(e);
            e.hooks.add(root::restoreAll);
            tierTrip(e, label, ChamberTier.STANDARD, () -> {
                rootOff(e, label);
                loseRoot(e, root, label);
            });
        });
    }

    /** M10：A 在高階艙的錨點（7×7×7 的錨點＋(0,2,0)）、還沒供電的 {@link HomeEntry}；當站 B 仍是 7×7×7 的投影。 */
    private static HomeEntry advancedHomeEntry(TestContext c) {
        return new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false, net.minecraft.util.math.Direction.NORTH, ChamberGameTestBuilder.ADVANCED_OFFSET,
                (server, id) -> M6ProfileProbePhases.fixtureSource(server, id, "normal"));
    }

    /**
     * M10：A 補上合金外裝甲（553 格，授權寫入），扳拉桿供電：協調器在轉成通電時把登記等級判成 ADVANCED。拉桿掛在門前通道 local (3,6,−1)；operator 原本站在 local (3.5,6,−1.5)，
     * 他的 bbox 會碰到外裝甲 local (3,7,−2)，先移到門前通道裡低一點的地方。A 是這個 tick 才蓋的，Controller 的 load-sync 還沒處理，拉桿的鄰格更新不會刷新：扳完之後正式呼叫一次
     * 協調器（比照 {@code M7HomeEntryTripGameTests} 的原地重建）。
     */
    private static void advancedRoot(HomeEntry e, String label) {
        var spot = ChamberSpaceCoordinates.position(e.frame, 3.5, 4, -1.5);
        e.f.operator.player().refreshPositionAndAngles(spot.x, spot.y, spot.z, 0, 0);
        ChamberGameTestBuilder.advancedArmor(e.a, e.frame, dev.quantumchamber.registry.ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
        e.f.power();
        new dev.quantumchamber.chamber.ChamberPowerCoordinator().refresh(e.a, e.frame.controllerPos());
        var record = ChamberRegistryState.get(e.server).registry().records().get(e.chamber);
        e.c.assertTrue(e.a.isReceivingRedstonePower(e.frame.controllerPos()) && record != null && record.tier() == ChamberTier.ADVANCED,
                "M10_FIXTURE（" + label + "）：A 補上外裝甲、供電之後登記成 ADVANCED：" + record);
    }

    /** M10：出發之後 A 斷電（扳回拉桿），刷新之後協調到 RETURNING（旅程中 A 被占用；出發之前斷電才會是 OFF）。 */
    private static void rootOff(HomeEntry e, String label) {
        e.f.power();
        ChamberControllerBlock.refreshState(e.a, e.frame.controllerPos());
        var record = ChamberRegistryState.get(e.server).registry().records().get(e.chamber);
        e.c.assertTrue(!e.a.isReceivingRedstonePower(e.frame.controllerPos()) && record != null && record.powerState() == dev.quantumchamber.chamber.ChamberPowerState.RETURNING,
                "M10_FIXTURE（" + label + "）：出發之後 A 斷電、協調到 RETURNING：" + record);
    }

    /**
     * M10：從 B 出發、甲選 NEW 的門（選門之前先執行 {@code beforeSelect}），到 C 準備完成時核 C 的尺寸（{@link #requireTier}），之後甲跨越到 C，以 ALL_CROSSED 收尾。
     */
    private static void tierTrip(HomeEntry e, String label, ChamberTier expected, Runnable beforeSelect) {
        departTo(e, 0, QuantumCandidate.New.class, label, (sid, door) -> {
            beforeSelect.run();
            var selected = M7ExploreCorridorGameTests.select(e, sid, 0, door, label);
            M7ExploreFixture.awaitCommitted(e, selected, label, () -> { }, id -> M7ExploreFixture.awaitDestination(e, id, 800, label, () -> { }, world -> {
                M7ExploreFixture.generate(e, world);
                M7ExploreFixture.awaitReady(e, sid, label, () -> { }, ready -> {
                    requireTier(e, id, world, expected, label);
                    hud(e, 0, label + "（跨越之前）");
                    crossAlone(e, ready, world, ARRIVED_NEW, label, e::finish);
                });
            }));
        });
    }

    /**
     * M10：C 的投影紀錄是尺寸 {@code expected} 的 COMPLETE，本體外殼 218 格是目標；外裝甲 553 格（test 自己的 {@link ChamberGameTestBuilder#advancedCells}）在 11 時都是素面合金，
     * 在 7 時沒有一格是（C 是 normal 地形，不會自己長出合金）。
     */
    private static void requireTier(HomeEntry e, UniverseId id, ServerWorld world, ChamberTier expected, String label) {
        var entry = CollapseAuthorities.get(e.server).projection(e.chamber, id).value().orElse(null);
        e.c.assertTrue(entry != null && entry.status() == ProjectionLedger.Entry.Status.COMPLETE && entry.tier() == expected,
                "M10_TIER_WRONG（" + label + "）：C 的投影紀錄是尺寸 " + expected.size() + " 的 COMPLETE：" + entry);
        var plain = dev.quantumchamber.registry.ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        var body = M5GameTestSupport.projectionMismatches(world, e.frame, true);
        long armor = ChamberGameTestBuilder.advancedCells(e.frame, ChamberGameTestBuilder.AdvancedZone.ARMOR).stream().filter(pos -> world.getBlockState(pos).equals(plain)).count();
        e.c.assertTrue(body.isEmpty() && armor == (expected == ChamberTier.ADVANCED ? 553 : 0),
                "M10_PROJECTION_SIZE（" + label + "）：C 的本體外殼是目標，外裝甲的素面合金格數符合尺寸 " + expected.size() + "：本體不符 " + body.size() + " 格，外裝甲合金 " + armor + " 格");
    }

    // ---------------------------------------------------------------- M8 T12A：投影艙第一次出現（V23）

    /** 死亡訊息的 key（spec 修訂 R-1 第 5 點；以字面值斷言，不讀 production 的常數）。 */
    private static final String DEATH_KEY = "death.attack.quantumchamber.projection";

    /**
     * V23（spec 修訂 R-1、R-3）：從 B 出發選 EXISTING，C 是別座艙發現、本艙沒有投影的宇宙，C 的實體在 tick。
     * <ol>
     * <li>C 的預載範圍 entity storage 被保留時擺人與實體，守 25 tick：218 個不變量 cell 都還不是投影的方塊、人都活著、實體都在、丁沒有收到粒子（{@code ARRIVED_BEFORE_ENTITIES}）。</li>
     * <li>放開之後的第一個 callback：
     *     <ul>
     *     <li>甲（生存：抗性 V、副手不死圖騰、肩上鸚鵡、5 級經驗、跨世界傳送尚未確認、站在側牆那一格、背包全滿、游標上地獄之星、合成格裡木棒）、乙（創造、坐船）、丙（旁觀、
     *         另開著容器畫面、游標上終界珍珠、合成格裡羽毛）都死亡，死亡訊息是投影艙的 key，之後沒有收到關閉畫面的封包（client 的死亡畫面才留著這則訊息；{@code NOT_KILLED}）；</li>
     *     <li>門外 2 格的丁與 bbox 剛好貼著外殼外側面的戊活著、沒有移動，只貼著邊界的盔甲座還在（{@code OUTSIDER_HIT}）；</li>
     *     <li>範圍內的豬、船、箱子礦車（中心在範圍外）、煤炭、死亡中的大史萊姆與它的分裂體、跨邊界的盔甲座都消失，整個預載範圍內沒有礦車的鐵錠（{@code ENTITY_LEFT}）；</li>
     *     <li>丁收到數量大於 0 的 dust transition 與 {@code END_ROD}（{@code NO_PARTICLES}）；INFO 恰一則，帶 session、艙、目的地 C、選門者、三名死者與移除數（至少 6），
     *         不含丁、戊（{@code NO_RECORD}）；</li>
     *     <li>死者的物品（含游標與合成格的）、鸚鵡、經驗球都完整在 interior，物品的水平速度是 0，旁觀者背包裡的綠寶石沒有掉落（{@code DROPS_LOST}）；</li>
     *     <li>C 的 checkpoint 恰一次，開頭磁碟上三人都還不是死亡狀態，這時都是（{@code DEATH_NOT_SAVED}）。第一次出現與 checkpoint 在同一個 END_SERVER_TICK，autosave 排在它
     *         之前，中間插不進一次 autosave。</li>
     *     </ul></li>
     * <li>通道照常開啟（{@code NOT_READY}）。60 tick 後只核物品：仍在 interior、確實有在 tick、已可拾取，丁進去撿得到（{@code DROPS_LOST}）。乙、丙以真重生封包重生，模式不變，
     *     丙的綠寶石在身上、終界珍珠不在（{@code MODE_CHANGED}）。最後由參與者關門結束這一趟（CLOSE 的 Phase 是 PASSAGE）。</li>
     * </ol>
     * 全案只有一條 tick 鏈（丁的 {@code playerTick()} 也接在上面）；同一條連線的封包一次讀完再分類。C 是 normal 地形、艙體在熔岩水位以下：清空的範圍外面包一層石頭，擺設之前
     * 核清空的範圍與那一層都沒有流體（{@code M8_T12A_FIXTURE}）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_trip_arrival_windows", tickLimit = 3400)
    public void first_arrival_kills_everyone_inside_and_keeps_their_items(TestContext c) {
        var label = "first_arrival_kills_everyone_inside_and_keeps_their_items";
        var e = new HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> {
            var capture = M5GameTestSupport.captureLogs(e.hooks);
            var id = UniverseId.of(UUID.randomUUID());
            var world = M6ProfileProbePhases.fixtureSource(e.server, id, "normal");
            // 當站不在候選池，所以 EXISTING 的門一定是 C；C 沒有這座艙的投影紀錄，這一趟是第一次出現。
            M7ExploreCorridorGameTests.discovery(e, List.of(e.entry.universeId(), id));
            c.assertTrue(M7ExploreFixture.projection(e, id).equals("ABSENT"), "M8_T12A_PRECONDITION：C 沒有這座艙的投影紀錄");
            var volume = volumeChunks(e.frame);
            M7HomeEntryTicketGameTests.pregenerate(world, volume);
            // 目的票與 holdChunks 都只到 FULL，C 的實體不會 tick；強制票是 entity ticking（hooks 收尾時解除）。holdBTicking 只涵蓋 Controller 那一個 chunk，艙體可能跨 chunk。
            M5GameTestSupport.forceProjectionChunks(world, e.frame, e.hooks);
            M7HomeClosureGameTests.until(c, label + "/c_ticking", 100, () -> volume.stream().allMatch(chunk -> world.shouldTickEntity(chunk.getStartPos())), e.step(() -> {
                clearSite(world, e.frame);
                var hold = M5GameTestSupport.holdEntityStorage(c, world, M5GameTestSupport.preloadArea(e.frame), e.hooks);
                var victims = new ArrayList<UUID>();
                var probe = M5GameTestSupport.installChunkCheckpointProbe(c, world.getRegistryKey(), 0, call -> savedStates(e, victims), e.hooks);
                departTo(e, 0, QuantumCandidate.Existing.class, label, (sid, door) -> {
                    var selected = M7ExploreCorridorGameTests.select(e, sid, 0, door, label);
                    M7ExploreFixture.awaitCommitted(e, selected, label, () -> { }, target -> {
                        c.assertTrue(target.equals(id), "DESTINATION_WRONG（" + label + "）：目的地是候選指定的 C：" + target);
                        M7HomeClosureGameTests.until(c, label + "/held", 800, () -> hold.hits() > 0 && M7HomePassageSupport.doorIs(e.b, e.frame, DoorState.sealed(e.frame.outwardFacing())),
                                e.step(() -> new Arrival(e, world, id, sid, hold, probe, capture, victims, label).place()), e.timeout(label + "/held"));
                    });
                });
            }), e.step(() -> { throw new GameTestException("C_NOT_TICKING（" + label + "）：C 的艙體 chunk 在 100 tick 內沒有開始 tick 實體：" + volume); }));
        });
    }

    /** V23 的人、實體與各階段的觀察。甲 {@code survivor}、乙 {@code rider}、丙 {@code spectator}、丁 {@code watcher}、戊 {@code neighbor}。 */
    private static final class Arrival {
        /**
         * {@code DROPS_LOST} 核的掉落物種類與總數：甲的鑽石 5、不死圖騰 1、泥土 35、游標上的地獄之星 1、合成格的木棒 1；乙的金錠 3；丙游標上的終界珍珠 1、合成格的羽毛 1
         * （丙另開著容器畫面：只收目前的畫面會漏掉他的合成格）。
         */
        private static final Map<Item, Integer> DROPS = Map.of(Items.DIAMOND, 5, Items.TOTEM_OF_UNDYING, 1, Items.DIRT, 35, Items.NETHER_STAR, 1, Items.GOLD_INGOT, 3,
                Items.ENDER_PEARL, 1, Items.STICK, 1, Items.FEATHER, 1);
        private final HomeEntry e;
        private final TestContext c;
        private final ServerWorld world;
        /** C。 */
        private final UniverseId id;
        private final UUID sid;
        private final M5TestHooks.EntityStorageHold hold;
        private final M5TestHooks.ChunkCheckpointProbe probe;
        private final LogCapture capture;
        private final List<UUID> victims;
        private final String label;
        /** 投影的 7×7×7（整格）。 */
        private final Box volume;
        private ConnectedGameTestPlayer survivor, rider, spectator, watcher, neighbor;
        private Entity pig, boat, minecart, coal, crossing, touching;
        private Vec3d watcherAt, neighborAt;

        Arrival(HomeEntry e, ServerWorld world, UniverseId id, UUID sid, M5TestHooks.EntityStorageHold hold, M5TestHooks.ChunkCheckpointProbe probe, LogCapture capture,
                List<UUID> victims, String label) {
            this.e = e; this.c = e.c; this.world = world; this.id = id; this.sid = sid; this.hold = hold; this.probe = probe; this.capture = capture; this.victims = victims;
            this.label = label;
            this.volume = box(e.frame);
        }

        /** C 的 entity storage 被保留、B 門是 sealed 膜：擺人與實體，之後守 25 tick 再放開。 */
        void place() {
            var frame = e.frame;
            requireNoFluid(c, world, frame);
            // 甲：以 visitor 建在 A，直接跨世界送到 C（同一世界內的 teleport 不會進入傳送中狀態），不確認、之前也不經過 place。站在側牆（local x＝0）那一格的外側那一半，面朝外。
            survivor = M7ExploreFixture.visitor(e);
            var a = survivor.player();
            a.changeGameMode(GameMode.SURVIVAL);
            var at = local(frame, 0.35, 1, 3.5);
            a.teleport(world, at.x, at.y, at.z, frame.outwardFacing().rotateYClockwise().asRotation(), 0);
            c.assertTrue(a.getServerWorld() == world, "M8_T12A_FIXTURE：甲跨世界到 C");
            a.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 1_000_000, 4));
            a.setStackInHand(Hand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            a.addExperienceLevels(5);
            a.getInventory().setStack(0, new ItemStack(Items.DIAMOND, 5));
            for (int slot = 1; slot < a.getInventory().main.size(); slot++) a.getInventory().setStack(slot, new ItemStack(Items.DIRT));
            a.currentScreenHandler.setCursorStack(new ItemStack(Items.NETHER_STAR));
            a.playerScreenHandler.getCraftingInput().setStack(0, new ItemStack(Items.STICK));
            // 原版只放下上肩超過 20 tick 的鸚鵡；setShoulderEntityLeft 是 protected，以 addShoulderEntity 放（要在地上）。
            a.setOnGround(true);
            var parrot = new NbtCompound();
            parrot.putString("id", "minecraft:parrot");
            c.assertTrue(a.addShoulderEntity(parrot) && a.getInventory().getEmptySlot() == -1 && a.experienceLevel == 5, "M8_T12A_FIXTURE：甲肩上有鸚鵡、背包全滿、5 級經驗");
            // 乙：創造，坐在範圍內的船上，帶 3 個金錠。先移動，再上船。
            rider = M7ExploreFixture.visitor(e);
            var b = rider.player();
            b.changeGameMode(GameMode.CREATIVE);
            b.getInventory().setStack(0, new ItemStack(Items.GOLD_INGOT, 3));
            var boatAt = local(frame, 2.5, 1, 2.5);
            M7ExploreFixture.place(e, rider, world, boatAt);
            boat = spawn(EntityType.BOAT.create(world), boatAt);
            c.assertTrue(b.startRiding(boat, true) && b.getVehicle() == boat, "M8_T12A_FIXTURE：乙坐在船上");
            // 丙：先移動，再改成旁觀；背包 3 個綠寶石。另開一個容器畫面，游標上 1 顆終界珍珠，背包的合成格裡 1 根羽毛：收畫面時只收目前的畫面，會漏掉合成格。
            spectator = M7ExploreFixture.visitor(e);
            var s = spectator.player();
            M7ExploreFixture.place(e, spectator, world, local(frame, 4.5, 1, 2.5));
            s.changeGameMode(GameMode.SPECTATOR);
            s.getInventory().setStack(0, new ItemStack(Items.EMERALD, 3));
            s.openHandledScreen(new SimpleNamedScreenHandlerFactory((sync, inventory, viewer) -> GenericContainerScreenHandler.createGeneric9x3(sync, inventory), Text.empty()));
            s.currentScreenHandler.setCursorStack(new ItemStack(Items.ENDER_PEARL));
            s.playerScreenHandler.getCraftingInput().setStack(0, new ItemStack(Items.FEATHER));
            c.assertTrue(s.currentScreenHandler instanceof GenericContainerScreenHandler, "M8_T12A_FIXTURE：丙另開著容器畫面");
            // 丁：生存，門外 2 格（看粒子、之後進去撿東西）。戊：生存，另一側牆外 local x＝7.3：玩家半寬是 float 的 0.3f，bbox 越過外殼外側面約 1.2E-8。
            watcher = M7ExploreFixture.visitor(e);
            watcher.player().changeGameMode(GameMode.SURVIVAL);
            M7ExploreFixture.place(e, watcher, world, M7ExploreFixture.front(e));
            watcherAt = watcher.player().getPos();
            neighbor = M7ExploreFixture.visitor(e);
            neighbor.player().changeGameMode(GameMode.SURVIVAL);
            M7ExploreFixture.place(e, neighbor, world, local(frame, 7.3, 1, 3.5));
            neighborAt = neighbor.player().getPos();
            // 實體：豬（不動、不受重力，離邊界 1 格以上）、地上的煤炭、裝鐵錠的箱子礦車（中心在後牆外 0.4 格、bbox 跨進範圍）、跨邊界與只貼著邊界的盔甲座（都不受重力）。
            var animal = EntityType.PIG.create(world);
            animal.setAiDisabled(true);
            animal.setNoGravity(true);
            pig = spawn(animal, local(frame, 4.5, 1, 4.5));
            var coalAt = local(frame, 2.5, 1, 4.5);
            coal = spawn(new ItemEntity(world, coalAt.x, coalAt.y, coalAt.z, new ItemStack(Items.COAL)), coalAt);
            var cart = EntityType.CHEST_MINECART.create(world);
            cart.setStack(0, new ItemStack(Items.IRON_INGOT, 5));
            cart.setNoGravity(true);
            minecart = spawn(cart, local(frame, 3.5, 1, 7.4));
            var across = EntityType.ARMOR_STAND.create(world);
            across.setNoGravity(true);
            crossing = spawn(across, local(frame, 7.0, 1, 1.5));
            var edge = EntityType.ARMOR_STAND.create(world);
            edge.setNoGravity(true);
            touching = spawn(edge, local(frame, 7.25, 1, 5.5));
            var inset = volume.contract(1.0E-5);
            c.assertTrue(neighbor.player().getBoundingBox().intersects(volume) && !neighbor.player().getBoundingBox().intersects(inset)
                            && crossing.getBoundingBox().intersects(inset) && !touching.getBoundingBox().intersects(volume)
                            && !volume.contains(minecart.getPos()) && minecart.getBoundingBox().intersects(inset),
                    "M8_T12A_FIXTURE：戊的 bbox 剛好越過外側面、盔甲座一座跨邊界一座只貼著、礦車中心在範圍外：戊=" + neighbor.player().getBoundingBox() + " volume=" + volume);
            victims.addAll(List.of(a.getUuid(), b.getUuid(), s.getUuid()));
            for (var connection : people()) connection.drainOutbound(Object.class);
            e.hold(25, this::requireNotArrived, this::release);
        }

        private List<ConnectedGameTestPlayer> people() { return List.of(survivor, rider, spectator, watcher, neighbor); }

        /** {@code ARRIVED_BEFORE_ENTITIES}：entity storage 還沒載入時，不寫方塊、不致死、不移除，也沒有粒子。 */
        private void requireNotArrived() {
            int written = projected(world, e.frame);
            var dead = people().stream().filter(connection -> !connection.player().isAlive()).map(connection -> connection.player().getUuid()).toList();
            boolean pigIn = !pig.isRemoved() && pig.getBoundingBox().intersects(volume);
            boolean cartAcross = !minecart.isRemoved() && !volume.contains(minecart.getPos()) && minecart.getBoundingBox().intersects(volume);
            boolean othersStay = !boat.isRemoved() && !coal.isRemoved() && !crossing.isRemoved() && !touching.isRemoved();
            var sparks = particles(watcher);
            if (written > 0 || !dead.isEmpty() || !pigIn || !cartAcross || !othersStay || !sparks.isEmpty())
                throw new GameTestException("ARRIVED_BEFORE_ENTITIES（" + label + "）：entity storage 載入之前不寫方塊、不致死、不移除、沒有粒子：已是投影方塊的不變量 cell=" + written
                        + " 死者=" + dead + " 豬=" + pigIn + " 礦車=" + cartAcross + " 其他實體=" + othersStay + " 粒子=" + sparks + " hold=" + hold.hits());
        }

        /**
         * 守滿 25 tick：甲的跨世界傳送仍未確認；同一個 callback 放一隻生命值 0、大小 4 的史萊姆，再放開保留（它還沒 tick 就遇到第一次出現）。放開之前再核一次丙的擺設
         * （T13 Step 0，T12A 窄審 F1-TESTS-01）：丙仍開著容器畫面、游標上仍是終界珍珠。畫面若在守 25 tick 期間被關掉，珍珠會先回到背包，之後的失敗看起來像
         * PRODUCTION-01 回歸，m29 也會失去殺手；這裡先以 {@code M8_T12A_FIXTURE} 具名失敗。
         */
        private void release() {
            c.assertTrue(survivor.player().isInTeleportationState(), "TELEPORT_CONFIRMED（" + label + "）：放開之前甲的跨世界傳送仍未確認（前提不成立）");
            var screen = spectator.player().currentScreenHandler;
            c.assertTrue(screen instanceof GenericContainerScreenHandler && screen.getCursorStack().isOf(Items.ENDER_PEARL),
                    "M8_T12A_FIXTURE（" + label + "）：放開之前丙仍開著容器畫面、游標上仍是終界珍珠：畫面=" + screen + " 游標=" + screen.getCursorStack());
            var slime = EntityType.SLIME.create(world);
            slime.setSize(4, true);
            slime.setHealth(0);
            spawn(slime, local(e.frame, 3.5, 2, 4.5));
            hold.release();
            e.nextTick(this::afterArrival);
        }

        /** 放開之後的第一個 callback（T+1）。 */
        private void afterArrival() {
            var deaths = new LinkedHashMap<String, String>();
            deaths.put("甲", deathKey(survivor));
            deaths.put("乙", deathKey(rider));
            deaths.put("丙", deathKey(spectator));
            var sparks = particles(watcher);
            neighbor.drainOutbound(Object.class);
            boolean allDead = survivor.player().isDead() && rider.player().isDead() && spectator.player().isDead();
            c.assertTrue(allDead && deaths.values().stream().allMatch(DEATH_KEY::equals), "NOT_KILLED（" + label + "）：範圍內的甲、乙、丙都死亡，死亡訊息是投影艙的 key，之後沒有收到"
                    + "關閉畫面的封包（它會把 client 帶著死亡訊息的死亡畫面換成沒有訊息的那一個）：dead=" + allDead + " " + deaths);
            var w = watcher.player();
            var n = neighbor.player();
            c.assertTrue(w.isAlive() && n.isAlive() && w.getPos().equals(watcherAt) && n.getPos().equals(neighborAt) && !touching.isRemoved(),
                    "OUTSIDER_HIT（" + label + "）：範圍外的丁、戊活著、沒有移動，只貼著邊界的盔甲座還在：丁=" + w.isAlive() + "@" + w.getPos() + " 戊=" + n.isAlive() + "@" + n.getPos()
                            + " 盔甲座=" + !touching.isRemoved());
            var area = volume.expand(4);
            var slimes = world.getEntitiesByClass(SlimeEntity.class, area, slime -> true);
            var iron = new ArrayList<String>();
            var preload = M5GameTestSupport.preloadArea(e.frame);
            for (var entity : world.iterateEntities())
                if (entity instanceof ItemEntity item && item.getStack().isOf(Items.IRON_INGOT) && preload.contains(new ChunkPos(item.getBlockPos()))) iron.add(item.getStack() + "@" + item.getPos());
            c.assertTrue(pig.isRemoved() && boat.isRemoved() && minecart.isRemoved() && coal.isRemoved() && crossing.isRemoved() && slimes.isEmpty() && iron.isEmpty(),
                    "ENTITY_LEFT（" + label + "）：範圍內的實體都消失，整個預載範圍內沒有礦車的鐵錠：豬=" + pig.isRemoved() + " 船=" + boat.isRemoved() + " 礦車=" + minecart.isRemoved()
                            + " 煤炭=" + coal.isRemoved() + " 跨邊界的盔甲座=" + crossing.isRemoved() + " 史萊姆=" + slimes + " 鐵錠=" + iron);
            c.assertTrue(sparks.equals(Set.of("dust_color_transition", "end_rod")), "NO_PARTICLES（" + label + "）：門外的丁收到艙體的兩種粒子：" + sparks);
            var infos = capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), "投影艙第一次出現", sid.toString());
            var record = infos.size() == 1 ? infos.getFirst().message() : "";
            // 選門者是 B 的參與者 0（select 已核）；移除數至少是豬、船、礦車、煤炭、跨邊界的盔甲座、史萊姆這 6 個（分裂體另計）。
            var selector = e.player(0).getUuid();
            c.assertTrue(infos.size() == 1 && record.contains(e.chamber.toString()) && victims.stream().allMatch(victim -> record.contains(victim.toString()))
                            && record.contains("目的地=UNIVERSE " + id.value()) && record.contains("選門者=" + selector) && removedCount(record) >= 6
                            && !record.contains(w.getUuid().toString()) && !record.contains(n.getUuid().toString()),
                    "NO_RECORD（" + label + "）：伺服器 INFO 恰一則，帶這個 session、艙、目的地 C、選門者、三名死者與移除數（至少 6），不含丁、戊：選門者=" + selector + " " + infos);
            requireDropsInside();
            var calls = probe.calls();
            var atCheckpoint = calls.isEmpty() ? "沒有 checkpoint" : calls.getFirst().observed();
            var now = savedStates(e, victims);
            var survivorSave = saved(e, survivor.player().getUuid());
            // C 的 checkpoint 恰一次（保留擋在寫入之前，所以就是第一次出現那一次），而且看到三人：之前若多一次 checkpoint，那次的名單是空的，「不是死亡狀態」會恆真。
            c.assertTrue(calls.size() == 1 && atCheckpoint.split(",", -1).length == 3 && !atCheckpoint.contains("DEAD") && !atCheckpoint.contains("觀察失敗")
                            && now.equals("DEAD,DEAD,DEAD") && survivorSave != null && !survivorSave.items().containsKey("minecraft:diamond"),
                    "DEATH_NOT_SAVED（" + label + "）：C 的 checkpoint 恰一次，開頭三人的 playerdata 都還不是死亡狀態，之後才存下死亡狀態、甲沒有鑽石：checkpoint " + calls.size()
                            + " 次，開頭=" + atCheckpoint + " 現在=" + now + " 甲=" + survivorSave);
            int arrived = e.server.getTicks();
            M7ExploreFixture.awaitReady(e, sid, label + "/NOT_READY", () -> { }, ready -> aged(arrived));
        }

        /** T+1 的 {@code DROPS_LOST}：物品依種類加總（物品會合併），都完整在 interior、水平速度是 0；沒有綠寶石；鸚鵡活著、在 interior（核完立即關 AI）；經驗球都在 interior，總經驗值 35。 */
        private void requireDropsInside() {
            var interior = ChamberGeometry.interiorBox(e.frame);
            var area = volume.expand(4);
            var counts = new HashMap<Item, Integer>();
            var stray = new ArrayList<String>();
            for (var item : world.getEntitiesByClass(ItemEntity.class, area, drop -> DROPS.containsKey(drop.getStack().getItem()) || drop.getStack().isOf(Items.EMERALD))) {
                counts.merge(item.getStack().getItem(), item.getStack().getCount(), Integer::sum);
                var velocity = item.getVelocity();
                if (!within(interior, item.getBoundingBox()) || velocity.x != 0 || velocity.z != 0) stray.add(item.getStack() + "@" + item.getPos() + " v=" + velocity);
            }
            var parrots = world.getEntitiesByClass(ParrotEntity.class, area, parrot -> true);
            boolean parrotInside = parrots.size() == 1 && parrots.getFirst().isAlive() && within(interior, parrots.getFirst().getBoundingBox());
            // 鸚鵡的 FlyOntoTreeGoal 會讓它飛出開著的門：核完立即關 AI，之後不再核它的位置。
            parrots.forEach(parrot -> parrot.setAiDisabled(true));
            var orbs = world.getEntitiesByClass(ExperienceOrbEntity.class, area, orb -> true);
            int experience = 0;
            boolean orbsInside = true;
            for (var orb : orbs) {
                // 原版把同值的球併成一顆、只加計數：每顆以 NBT 的 Value×Count 計。
                var nbt = orb.writeNbt(new NbtCompound());
                experience += nbt.getShort("Value") * nbt.getInt("Count");
                orbsInside &= within(interior, orb.getBoundingBox());
            }
            c.assertTrue(counts.equals(DROPS) && stray.isEmpty() && parrotInside && orbsInside && experience == 35,
                    "DROPS_LOST（" + label + "）：死者的物品、鸚鵡與經驗球都完整在 interior，物品的水平速度是 0，旁觀者背包裡的綠寶石沒有掉落：counts=" + counts + " stray=" + stray
                            + " parrots=" + parrots + " parrotInside=" + parrotInside + " xp=" + experience + " orbsInside=" + orbsInside);
        }

        /** T+1 之後 60 tick：只核物品（鸚鵡與經驗球只在 T+1 核）。之後丁進去撿。 */
        private void aged(int arrived) {
            M7HomeClosureGameTests.until(c, label + "/aged", 80, () -> e.server.getTicks() >= arrived + 60, e.step(() -> {
                var interior = ChamberGeometry.interiorBox(e.frame);
                var counts = new HashMap<Item, Integer>();
                var stale = new ArrayList<String>();
                for (var item : world.getEntitiesByClass(ItemEntity.class, volume.expand(4), drop -> DROPS.containsKey(drop.getStack().getItem()))) {
                    counts.merge(item.getStack().getItem(), item.getStack().getCount(), Integer::sum);
                    if (!within(interior, item.getBoundingBox()) || item.getItemAge() < 60 || item.cannotPickup()) stale.add(item.getStack() + "@" + item.getPos() + " age=" + item.getItemAge());
                }
                c.assertTrue(counts.equals(DROPS) && stale.isEmpty(), "DROPS_LOST（" + label + "，60 tick 後）：物品仍完整在 interior、確實有在 tick、已可拾取：" + counts + " " + stale);
                pickUp();
            }), e.timeout(label + "/aged"));
        }

        /**
         * 丁移到甲的掉落物上，每 tick {@code playerTick()} 一次（測試玩家不會自己撿），最多 20 tick，要撿到鑽石與地獄之星。站的位置是掉落物的位置夾進 interior（丁的 bbox 也完整在
         * interior 內、腳在地板上），否則靠牆的物品會讓他卡在外殼裡窒息；這樣仍在撿取的範圍內（bbox 水平外擴 1 格）。
         */
        private void pickUp() {
            var w = watcher.player();
            var interior = ChamberGeometry.interiorBox(e.frame);
            M7HomeClosureGameTests.until(c, label + "/pickup", 20, () -> {
                var wanted = w.getInventory().count(Items.DIAMOND) < 5 ? Items.DIAMOND : Items.NETHER_STAR;
                var drops = world.getEntitiesByClass(ItemEntity.class, volume.expand(4), item -> item.getStack().isOf(wanted));
                if (!drops.isEmpty()) {
                    var at = drops.getFirst().getPos();
                    double half = 0.31;
                    M7ExploreFixture.place(e, watcher, world, new Vec3d(Math.max(interior.minX + half, Math.min(interior.maxX - half, at.x)), interior.minY,
                            Math.max(interior.minZ + half, Math.min(interior.maxZ - half, at.z))));
                }
                w.playerTick();
                return w.getInventory().count(Items.DIAMOND) == 5 && w.getInventory().count(Items.NETHER_STAR) == 1;
            }, e.step(this::respawn), e.step(() -> {
                throw new GameTestException("DROPS_LOST（" + label + "）：丁進去撿不到甲的鑽石與地獄之星：鑽石=" + w.getInventory().count(Items.DIAMOND) + " 地獄之星="
                        + w.getInventory().count(Items.NETHER_STAR));
            }));
        }

        /** {@code MODE_CHANGED}：乙、丙重生之後模式不變，丙的綠寶石在身上、終界珍珠不在。最後由參與者關門結束這一趟。 */
        private void respawn() {
            var creative = reborn(rider);
            var watching = reborn(spectator);
            c.assertTrue(creative.interactionManager.getGameMode() == GameMode.CREATIVE && watching.interactionManager.getGameMode() == GameMode.SPECTATOR
                            && watching.getInventory().count(Items.EMERALD) == 3 && watching.getInventory().count(Items.ENDER_PEARL) == 0,
                    "MODE_CHANGED（" + label + "）：重生之後創造、旁觀的模式不變，旁觀者背包裡的綠寶石都在、終界珍珠不在：乙=" + creative.interactionManager.getGameMode() + " 丙="
                            + watching.interactionManager.getGameMode() + " 綠寶石=" + watching.getInventory().count(Items.EMERALD) + " 珍珠=" + watching.getInventory().count(Items.ENDER_PEARL));
            var row = e.homeRow();
            c.assertTrue(row != null && row.state() == SessionState.PASSAGE_READY, "M8_T12A_PRECONDITION：參與者關門時通道還開著：" + row);
            M7ExploreFixture.finishTrip(e, 0, world, label, e::finish);
        }

        /** 真重生（比照 {@code M7ExploreDepartureGameTests} 的走廊死亡案）：取新的玩家實體，登記收尾時移除。 */
        private ServerPlayerEntity reborn(ConnectedGameTestPlayer connection) {
            var old = connection.player();
            var uuid = old.getUuid();
            old.networkHandler.onClientStatus(new ClientStatusC2SPacket(ClientStatusC2SPacket.Mode.PERFORM_RESPAWN));
            var respawned = e.server.getPlayerManager().getPlayer(uuid);
            c.assertTrue(respawned != null && respawned != old && respawned.isAlive() && respawned.networkHandler.player == respawned, "M8_T12A_FIXTURE：真重生之後是新的、活著的玩家實體");
            e.hooks.add(() -> { if (e.server.getPlayerManager().getPlayer(uuid) == respawned) e.server.getPlayerManager().remove(respawned); });
            return respawned;
        }

        /** 放到 {@code at}、速度歸零，加進世界；收尾時還在就移除。 */
        private <T extends Entity> T spawn(T entity, Vec3d at) {
            entity.refreshPositionAndAngles(at.x, at.y, at.z, 0, 0);
            entity.setVelocity(Vec3d.ZERO);
            c.assertTrue(world.spawnEntity(entity), "M8_T12A_FIXTURE：放進 C：" + entity);
            e.hooks.add(() -> { if (!entity.isRemoved()) entity.discard(); });
            return entity;
        }
    }

    /** 艙體 local 連續座標（各軸 0～7）的位置。 */
    private static Vec3d local(ChamberFrame frame, double x, double y, double z) { return ChamberSpaceCoordinates.position(frame, x, y, z); }

    /** 投影的 7×7×7（整格）。 */
    private static Box box(ChamberFrame frame) {
        var bounds = ChamberGeometry.bounds(frame);
        return new Box(bounds.getMinX(), bounds.getMinY(), bounds.getMinZ(), bounds.getMaxX() + 1, bounds.getMaxY() + 1, bounds.getMaxZ() + 1);
    }

    /** 投影的 7×7×7 涵蓋的 chunk（測試自己算）。 */
    private static Set<ChunkPos> volumeChunks(ChamberFrame frame) {
        var bounds = ChamberGeometry.bounds(frame);
        var chunks = new TreeSet<ChunkPos>(java.util.Comparator.comparingInt((ChunkPos chunk) -> chunk.x).thenComparingInt(chunk -> chunk.z));
        for (int x = bounds.getMinX() >> 4; x <= bounds.getMaxX() >> 4; x++)
            for (int z = bounds.getMinZ() >> 4; z <= bounds.getMaxZ() >> 4; z++) chunks.add(new ChunkPos(x, z));
        return chunks;
    }

    private static boolean within(Box outer, Box inner) {
        return outer.minX <= inner.minX && inner.maxX <= outer.maxX && outer.minY <= inner.minY && inner.maxY <= outer.maxY && outer.minZ <= inner.minZ && inner.maxZ <= outer.maxZ;
    }

    /** 218 個不變量 cell 中，已是投影目標方塊的格數。 */
    private static int projected(ServerWorld world, ChamberFrame frame) {
        int written = 0;
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++)
            if (ChamberGeometry.isShellCell(x, y, z) && world.getBlockState(ChamberGeometry.localToWorld(frame, x, y, z)).equals(M5GameTestSupport.projectionTarget(frame, x, y, z))) written++;
        return written;
    }

    /**
     * C 的艙體附近（local x −3～9、z −4～9、y 0～8）清成空氣、鋪石頭地板（local y＝0），外面再包一層石頭（x −4 與 10、z −5 與 10、y −1 與 9），並移除附近原有的非玩家
     * 實體。以 {@link ProjectionWriter#FLAGS} 寫：不送鄰格更新、不掉落，清掉的容器先清空。C 是 normal 地形、艙體在熔岩水位以下：外面那一層擋住 C 原有的流體（pregenerate
     * 排下的流體 tick 可能在清空之後才執行），清出來的空間不會被熔岩或水流進來（擺設之前由 {@link #requireNoFluid} 核）。之後 218 個不變量 cell 都還不是投影的方塊（地板是
     * 石頭，不是 bedrock）。
     */
    private static void clearSite(ServerWorld world, ChamberFrame frame) {
        var air = Blocks.AIR.getDefaultState();
        var stone = Blocks.STONE.getDefaultState();
        ChamberProtectionService.get().authorizedMutation(() -> {
            for (int x = -4; x <= 10; x++) for (int z = -5; z <= 10; z++) for (int y = -1; y <= 9; y++) {
                var pos = ChamberSpaceCoordinates.block(frame, x, y, z);
                boolean shell = x == -4 || x == 10 || z == -5 || z == 10 || y == -1 || y == 9;
                Clearable.clear(world.getBlockEntity(pos));
                world.setBlockState(pos, shell || y == 0 ? stone : air, ProjectionWriter.FLAGS);
            }
        });
        for (var entity : world.getEntitiesByClass(Entity.class, box(frame).expand(8), other -> !(other instanceof PlayerEntity))) {
            Clearable.clear(entity); // T14 Step 0（T13 Step 0 窄審 S0-M-1）：比照 production 的 ProjectionArrival.remove
            entity.discard();
        }
    }

    /** {@code M8_T12A_FIXTURE}：{@link #clearSite} 的範圍（含外面那一層石頭）沒有任何流體。 */
    private static void requireNoFluid(TestContext c, ServerWorld world, ChamberFrame frame) {
        var wet = new ArrayList<BlockPos>();
        for (int x = -4; x <= 10; x++) for (int z = -5; z <= 10; z++) for (int y = -1; y <= 9; y++) {
            var pos = ChamberSpaceCoordinates.block(frame, x, y, z);
            if (!world.getFluidState(pos).isEmpty()) wet.add(pos);
        }
        c.assertTrue(wet.isEmpty(), "M8_T12A_FIXTURE：清空的範圍與外面那一層石頭沒有流體：" + wet.size() + " 格，例如 " + wet.subList(0, Math.min(8, wet.size())));
    }

    /** INFO 的「移除的實體=」後面的數；沒有時是 -1。 */
    private static int removedCount(String record) {
        int at = record.lastIndexOf("移除的實體="), from = at + "移除的實體=".length(), to = from;
        if (at < 0) return -1;
        while (to < record.length() && Character.isDigit(record.charAt(to))) to++;
        return to == from ? -1 : Integer.parseInt(record.substring(from, to));
    }

    /** 磁碟上每一位的 playerdata（依名單順序，以逗號分隔）：檔案不存在是 ABSENT，生命值大於 0 是 ALIVE，否則 DEAD。 */
    private static String savedStates(HomeEntry e, List<UUID> players) {
        var out = new ArrayList<String>();
        for (var player : List.copyOf(players)) {
            var save = saved(e, player);
            out.add(save == null ? "ABSENT" : save.health() > 0 ? "ALIVE" : "DEAD");
        }
        return String.join(",", out);
    }

    private static M5CollapseDiskEvidence.PlayerSave saved(HomeEntry e, UUID player) {
        try { return M5CollapseDiskEvidence.playerSave(e.server.getSavePath(WorldSavePath.ROOT), player); }
        catch (IOException failure) { throw new GameTestException("playerdata 讀取失敗：" + failure); }
    }

    /**
     * 一次讀完這條連線的封包（{@code drainOutbound} 會丟掉其他型別），回傳其中出現特效粒子的種類：只認 dust transition 與 {@code END_ROD}，而且數量大於 0。艙體輝光
     * （{@code ChamberGlowEmitter}，目前只有 ORIGIN 艙發光）也用這兩種，但數量是 0，所以以數量區分；出現的特效是 40 與 12 顆。M9 T6A 的能量柱（{@code ChamberColumnEmitter}，
     * 原艙與投影艙燈號 3、4 時都有）用 {@code DUST}、數量 0，不在辨認範圍。
     */
    private static Set<String> particles(ConnectedGameTestPlayer connection) {
        var seen = new TreeSet<String>();
        for (var packet : connection.drainOutbound(ParticleS2CPacket.class)) {
            if (packet.getCount() <= 0) continue;
            var type = packet.getParameters().getType();
            if (type == ParticleTypes.DUST_COLOR_TRANSITION) seen.add("dust_color_transition");
            else if (type == ParticleTypes.END_ROD) seen.add("end_rod");
        }
        return seen;
    }

    /**
     * 一次讀完這條連線的封包，回傳死亡封包訊息的翻譯 key；不是恰一則時寫明收到的。另收到關閉畫面的封包時接上「+CloseScreen×次數」：它會讓 client 把帶死亡訊息的死亡畫面
     * 換成沒有訊息的那一個（T12A 審查 PRODUCTION-01）。
     */
    private static String deathKey(ConnectedGameTestPlayer connection) {
        var keys = new ArrayList<String>();
        int closed = 0;
        for (var packet : connection.drainOutbound(Object.class)) {
            if (packet instanceof DeathMessageS2CPacket death)
                keys.add(death.message().getContent() instanceof TranslatableTextContent translatable ? translatable.getKey() : death.message().getString());
            else if (packet instanceof CloseScreenS2CPacket) closed++;
        }
        var key = keys.size() == 1 ? keys.getFirst() : "NOT_ONE" + keys;
        return closed == 0 ? key : key + "+CloseScreen×" + closed;
    }
}
