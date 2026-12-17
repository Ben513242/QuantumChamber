package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M5GameTestSupport.at;
import static dev.quantumchamber.gametest.M5GameTestSupport.cleanupFixtures;
import static dev.quantumchamber.gametest.M5GameTestSupport.moveInside;
import static dev.quantumchamber.gametest.M5GameTestSupport.moveOutside;
import static dev.quantumchamber.gametest.M5GameTestSupport.whenTicks;
import static dev.quantumchamber.gametest.M5UniverseHold.asTestFailure;
import static dev.quantumchamber.gametest.M5UniverseHold.begin;
import static dev.quantumchamber.gametest.M5UniverseSupport.PREPARE_WAIT_TICKS;
import static dev.quantumchamber.gametest.M5UniverseSupport.bytes;
import static dev.quantumchamber.gametest.M5UniverseSupport.collapsedToUniverse;
import static dev.quantumchamber.gametest.M5UniverseSupport.crossMidline;
import static dev.quantumchamber.gametest.M5UniverseSupport.extraPlayer;
import static dev.quantumchamber.gametest.M5UniverseSupport.openOrigin;
import static dev.quantumchamber.gametest.M5UniverseSupport.passageToUniverse;
import static dev.quantumchamber.gametest.M5UniverseSupport.prepared;
import static dev.quantumchamber.gametest.M5UniverseSupport.releaseThenComplete;
import static dev.quantumchamber.gametest.M5UniverseSupport.sealedWith;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.CollapseService;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.collapse.SealedReason;
import dev.quantumchamber.gametest.ChamberGameTestBuilder.AdvancedZone;
import dev.quantumchamber.gametest.M5GameTestSupport.DormantOrigin;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeverBlock;
import net.minecraft.block.RedstoneWireBlock;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.enums.BlockFace;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Clearable;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import org.apache.logging.log4j.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * M10 P5 的 M5 run GameTest（spec 6.1～6.6、10.1 的 V09、V10、V11 的 M5 部分、V12、V13）：高階原艙（11×11×11）出發到宇宙 U 的投影。寫法照 README「新增 M5 GameTest」的第 1～8 點：
 * batch 前綴 {@code m5_universe}、一個 test 一個 batch、第一個動作是 {@code begin}、最後以 {@code releaseThenComplete}（catalog 增量 1）完成。
 * <ul>
 * <li>原艙是 {@link DormantOrigin#openAdvanced}：錨點是 7×7×7 的錨點＋(0,2,0)，外框範圍落在模板內，供電、拉桿與 controller 都用高階艙自己的位置（plan P-3），不混用 7 的常數。</li>
 * <li>投影在 U 的同 XYZ、同朝向。外裝甲、夾層、門前通道與本體外殼由 test 自己以 local 座標的手寫規則推得（{@link ChamberGameTestBuilder#advancedZone}、
 *     {@link M5GameTestSupport#projectionTarget}），不讀 production 的 {@code ChamberTierGeometry}、{@code ProjectionWriter}。</li>
 * <li>保護一律以 {@code ChamberProtectionService.mayMutate}、未授權的 {@code setBlockState} 回 false，或投影保護索引的 {@code protectedCell}（動態世界的 {@code mayMutate}
 *     就是它的反面，{@code ChamberProtectionService:65}）斷言，不用爆炸、活塞（spec 10.1）。</li>
 * <li>V11 的「record 已移除時用 7」從原艙出發走不到：M5 的閘門要求原艙在 chamber registry（{@code CollapseService.sourceSignal}），沒有紀錄就不進 PREPARE。那一點放在 M7
 *     {@code ExploreTrip} 段（從投影艙出發、旅程中原艙拆除），規則另有 JUnit（{@code M10ProjectionTierTest}）。</li>
 * <li>投影艙複製紅石電路（電路複製 spec 8.1 的 V03、V04、V07；batch 前綴 {@code m5_universe_circuit_}）也放在這裡：直接用這個 class 的 helper，不必另開第六個 M5 run 的 class。
 *     V03 是高階原艙，V04、V07 是 7×7×7 原艙（{@link DormantOrigin#open}）；座標一樣以 local 寫，由 {@link #cell} 換算。</li>
 * </ul>
 */
public final class M10UniverseGameTests implements FabricGameTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber-testmod");
    /** 投影艙第一次出現的 INFO 字首（{@code ProjectionArrival}）。 */
    private static final String ARRIVAL_INFO = "投影艙第一次出現";
    /** 電路複製寫成任何一格時的 INFO 字首（{@code DestinationPreparer}；後面有「寫入 N 格」）。 */
    private static final String CIRCUIT_COPY_INFO = "投影艙複製了出發艙的紅石電路";

    // ---------------------------------------------------------------- V09、V11（從原艙出發取登記等級）

    /**
     * V09：高階原艙（合金外裝甲，登記成 ADVANCED）出發到新的宇宙 U。RESOLVE 之後保留 U 預載範圍的 entity storage（第一次寫入之前會等它），實體讀回之後清出投影附近的空間
     * （外框範圍外擴 3 格、外面包一層石頭，擋住 U 原有的流體），再擺：
     * <ul>
     * <li>夾層 local (−1,4,5) 一個裝了 5 顆鑽石的箱子；夾層 local (7,1,3) 一座不受重力的盔甲座；</li>
     * <li>甲站在門前通道 local (3.5,1,−0.5)（z=−1）、帶 3 個金錠；乙站在夾層 local (−0.5,1,3.5)、帶 2 個綠寶石；</li>
     * <li>丙站在後面外側 local (3.5,1,9.3)：bbox 只貼著外框範圍的後面（玩家半寬是 float，越過約 1E-8，比照 M8 的戊）。</li>
     * </ul>
     * 放開之後準備完成時：1331 格逐格是高階投影的目標（本體照舊、外裝甲素面合金、夾層與門前通道 AIR；電路複製之後，夾層 (3,7,0) 是從原艙複製的紅石塊，spec 9.4）；箱子那一格是 AIR，附近沒有鑽石的掉落物；甲、乙死亡，他們的金錠與綠寶石
     * 都完整在本體的 interior；丙活著、位置不變；盔甲座被移除；第一次出現的 INFO 恰一則、帶甲乙不帶丙、「移除的實體=1」（只有盔甲座）；projection ledger 是 COMPLETE、
     * 尺寸 11（V11：新宇宙取登記等級）。
     * <p>P5 審查（技術席 M-2）：U 的原生存檔 checkpoint 恰兩次、當下都是尺寸 11 的 PENDING，相關 chunks 都等於 test 自己由 local −2..8 推得的集合；第一次 checkpoint 存檔之前與
     * 下一個 tick 各弄壞一格外裝甲，分別由 checkpoint 之後與之前的再驗（REPAIR）修好。chunk 集合只在這次的模板位置讓外框範圍多涵蓋 chunk 時才分得出 7 與 11（log 的
     * {@code outerChunks}／{@code bodyChunks}），兩次再驗則不論位置都分得出。地形先以 {@link M5GameTestSupport#generatePreload} 同步產生（技術席 I-1）。
     * 防的風險：範圍錯（仍寫 7×7×7 的實作過不了）、吞物（夾層箱子噴物品）、誤殺（外側的人死）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m10_first_write", tickLimit = 1200)
    public void m10_first_write_fills_the_outer_range(TestContext context) {
        begin(context, "m10_first_write_fills_the_outer_range");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openAdvanced(context, hooks, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
        var frame = origin.frame; var capture = origin.capture;
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            witness.put("registeredAdvanced", tier(server, chamber) == ChamberTier.ADVANCED);
            var passage = extraPlayer(context, hooks, frame).player();
            var interlayer = extraPlayer(context, hooks, frame).player();
            var outsider = extraPlayer(context, hooks, frame).player();
            var hold = M5GameTestSupport.holdEntityStorage(context, universe, M5GameTestSupport.preloadArea(frame), hooks);
            // 技術席 I-1：同步產生 U 的預載範圍（比照 passageToUniverse），下面的 400 tick 有界等待只量 PREPARE 本身，不量 CI 機器產生地形的快慢。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            // 技術席 M-2：checkpoint 的相關 chunks 與兩次再驗都要照 11。第一次 checkpoint 存檔之前把頂面外裝甲 local (3,8,3) 改成 AIR，checkpoint 之後的驗證（REPAIR）要修好它；
            // 同時排定下一個 tick 的 test 階段（塌縮流程在 END_SERVER_TICK，排在它之後）把後面外裝甲 local (3,6,8) 改成 AIR，checkpoint 之前的再驗（REPAIR）要修好它。照 11 修時恰好兩次
            // checkpoint；之後的驗證照 7 修會只有一次（頂面沒修好就寫 COMPLETE），之前的再驗照 7 修會變成三次。
            var damagedTop = cell(frame, 3, 8, 3); var damagedBack = cell(frame, 3, 6, 8);
            var probe = M5GameTestSupport.installChunkCheckpointProbe(context, universe.getRegistryKey(), 0, call -> {
                if (call == 0) {
                    ChamberProtectionService.get().authorizedMutation(() -> universe.setBlockState(damagedTop, Blocks.AIR.getDefaultState()));
                    at(context, context.getTick() + 1, hooks, () -> ChamberProtectionService.get().authorizedMutation(
                            () -> universe.setBlockState(damagedBack, Blocks.AIR.getDefaultState())));
                }
                return entry(server, chamber, id).map(entry -> entry.status() + "/" + entry.tier()).orElse("ABSENT");
            }, hooks);
            whenTicks(context, resolved + 1, 400, () -> hold.hits() > 0 && M5GameTestSupport.entityStorageLoaded(universe, frame), held -> {
                witness.put("absentBeforeTheFirstWrite", ProjectionWriter.controllerPresence(universe, frame) == ProjectionWriter.ControllerPresence.ABSENT);
                clearSite(universe, frame);
                witness.put("clearedSiteHasNoFluid", dry(universe, frame));
                var chest = cell(frame, -1, 4, 5);
                universe.setBlockState(chest, Blocks.CHEST.getDefaultState());
                witness.put("chestInTheInterlayer", universe.getBlockEntity(chest) instanceof ChestBlockEntity
                        && ChamberGameTestBuilder.advancedZone(-1, 4, 5) == AdvancedZone.INTERLAYER);
                ((ChestBlockEntity) universe.getBlockEntity(chest)).setStack(0, new ItemStack(Items.DIAMOND, 5));
                var stand = EntityType.ARMOR_STAND.create(universe);
                stand.setNoGravity(true);
                var standAt = local(frame, 7.5, 1, 3.5);
                stand.refreshPositionAndAngles(standAt.x, standAt.y, standAt.z, 0, 0);
                witness.put("standSpawned", universe.spawnEntity(stand));
                hooks.add(() -> { if (!stand.isRemoved()) stand.discard(); });
                place(passage, universe, local(frame, 3.5, 1, -0.5), new ItemStack(Items.GOLD_INGOT, 3));
                place(interlayer, universe, local(frame, -0.5, 1, 3.5), new ItemStack(Items.EMERALD, 2));
                place(outsider, universe, local(frame, 3.5, 1, 9.3), ItemStack.EMPTY);
                var outsiderAt = outsider.getPos();
                var volume = outerBox(frame);
                witness.put("victimsInsideOutsiderOnlyTouches", passage.getBoundingBox().intersects(volume.contract(1.0E-5))
                        && interlayer.getBoundingBox().intersects(volume.contract(1.0E-5))
                        && outsider.getBoundingBox().intersects(volume) && !outsider.getBoundingBox().intersects(volume.contract(1.0E-5)));
                hold.release();
                whenTicks(context, held + 1, 400, () -> !prepared(capture, sid).isEmpty(), ready -> {
                    // 電路複製 spec 9.4：原艙以夾層 (3,7,0) 的紅石塊供電（ADVANCED_POWER），第一次寫入之後複製到 U 的同一格；其他夾層與門前通道照模板是 AIR。
                    var wrong = mismatches(universe, frame, false, Map.of(new BlockPos(3, 7, 0), Blocks.REDSTONE_BLOCK.getDefaultState()));
                    witness.put("every1331CellIsTheAdvancedTarget", wrong.isEmpty());
                    witness.put("chestClearedWithoutDrops", universe.getBlockState(chest).isAir() && drops(universe, frame, Items.DIAMOND) == 0
                            && drops(universe, frame, Items.CHEST) == 0);
                    witness.put("passageAndInterlayerPlayersDied", passage.isDead() && interlayer.isDead());
                    witness.put("theirItemsAreInTheBodyInterior", inside(universe, frame, Items.GOLD_INGOT) == 3 && inside(universe, frame, Items.EMERALD) == 2
                            && drops(universe, frame, Items.GOLD_INGOT) == 3 && drops(universe, frame, Items.EMERALD) == 2);
                    witness.put("touchingOutsiderAlive", outsider.isAlive() && outsider.getPos().equals(outsiderAt));
                    witness.put("interlayerEntityRemoved", stand.isRemoved());
                    var infos = capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), ARRIVAL_INFO, sid.toString());
                    var arrival = infos.size() == 1 ? infos.getFirst().message() : "";
                    witness.put("oneArrivalInfoNamingTheTwoVictims", infos.size() == 1 && arrival.contains(passage.getUuid().toString())
                            && arrival.contains(interlayer.getUuid().toString()) && !arrival.contains(outsider.getUuid().toString()));
                    // 規格席 M-2：clearSite 之後範圍內的非玩家實體只有盔甲座，所以「移除的實體」恰是 1。寫入器漏了 Clearable.clear 時，箱子的鑽石會先噴成掉落物，再被一起移除，
                    // 數量就不是 1（上面的「沒有鑽石掉落物」看不出這件事）。
                    witness.put("arrivalRemovedOnlyTheArmorStand", removedCount(arrival) == 1);
                    var calls = probe.calls();
                    var chunks = outerChunks(frame);
                    witness.put("twoCheckpointsWhilePendingEleven", calls.size() == 2 && calls.stream().allMatch(call -> call.observed().equals("PENDING/ADVANCED")));
                    witness.put("checkpointCoversTheOuterRangeChunks", !calls.isEmpty() && calls.stream().allMatch(call -> call.chunks().equals(chunks)));
                    var alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
                    witness.put("armorDamageRepairedByBothRechecks", universe.getBlockState(damagedTop).equals(alloy) && universe.getBlockState(damagedBack).equals(alloy)
                            && capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), "已修復 1 格", sid.toString()).size() == 1);
                    witness.put("completeWithTierEleven", entry(server, chamber, id).filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE
                            && entry.tier() == ChamberTier.ADVANCED).isPresent());
                    witness.put("noWarnOrError", M5GameTestSupport.noWarnOrError(capture, sid));
                    LOGGER.info("M10_FIRST_WRITE ready={} mismatches={} infos={} removed={} checkpoints={} outerChunks={} bodyChunks={}", ready - held, wrong, infos.size(),
                            removedCount(arrival), calls, chunks, bodyChunks(frame));
                    releaseThenComplete(context, hooks, witness, "V09 高階 FIRST_WRITE：" + witness + " mismatches=" + wrong, 20,
                            () -> M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                }, () -> "沒有準備完成：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
            }, () -> "第一次寫入之前沒有等到預載範圍的實體讀回：hits=" + hold.hits() + " record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }

    // ---------------------------------------------------------------- V10

    /**
     * V10（REPAIR 只修 771 格）：高階原艙把 U 投影成 11（D1，COMPLETE）。之後在 U：夾層 local (−1,2,3) 放石頭、local (7,2,3) 放裝了 4 個綠寶石的箱子、門前通道 local (3,3,−1)
     * 放木板，都是未授權的寫入、照常成功；外裝甲 local (−2,3,3) 不准未授權的寫入，再以授權寫入把它與本體外殼 local (0,3,3) 損壞成 AIR。移除 D1，同一座艙以 EXISTING U 的
     * D2 再訪：ALREADY_COMPLETE → 修復恰好寫 2 格（INFO「投影=REPAIR（寫入 2 格）」），771 格都回到目標；石頭、箱子與內容、木板都還在；ledger 檔案不變、仍是尺寸 11。
     * 防的風險：吞物（修復清掉玩家放在投影夾層的東西）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m10_repair", tickLimit = 1400)
    public void m10_repair_keeps_the_interlayer(TestContext context) {
        begin(context, "m10_repair_keeps_the_interlayer");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var data = server.getSavePath(WorldSavePath.ROOT).resolve("data");
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openAdvanced(context, hooks, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid1, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var protection = ChamberProtectionService.get();
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            whenTicks(context, resolved + 1, PREPARE_WAIT_TICKS, () -> !prepared(capture, sid1).isEmpty(), first -> {
                witness.put("firstProjectionIsEleven", entry(server, chamber, id).filter(entry -> entry.tier() == ChamberTier.ADVANCED).isPresent());
                var stone = cell(frame, -1, 2, 3); var chest = cell(frame, 7, 2, 3); var plank = cell(frame, 3, 3, -1);
                witness.put("interlayerAndPassageAreFree", protection.mayMutate(universe, stone) && protection.mayMutate(universe, chest) && protection.mayMutate(universe, plank));
                witness.put("unauthorizedPlacementWorks", universe.setBlockState(stone, Blocks.STONE.getDefaultState())
                        && universe.setBlockState(chest, Blocks.CHEST.getDefaultState()) && universe.setBlockState(plank, Blocks.OAK_PLANKS.getDefaultState()));
                ((ChestBlockEntity) universe.getBlockEntity(chest)).setStack(0, new ItemStack(Items.EMERALD, 4));
                var kept = contents(universe, chest);
                var armorHole = cell(frame, -2, 3, 3); var shellHole = cell(frame, 0, 3, 3);
                witness.put("armorRefusesUnauthorizedWrites", !protection.mayMutate(universe, armorHole) && !universe.setBlockState(armorHole, Blocks.AIR.getDefaultState()));
                protection.authorizedMutation(() -> {
                    universe.setBlockState(armorHole, Blocks.AIR.getDefaultState());
                    universe.setBlockState(shellHole, Blocks.AIR.getDefaultState());
                });
                cleanupFixtures(server, List.of(sid1));
                moveOutside(p, frame);
                var ledgerBefore = bytes(data, ProjectionLedger.FILE_NAME);
                var second = origin.own(M5GameTestSupport.existingReceipt(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()),
                        Map.of(p.getUuid(), true), id));
                var sid2 = second.sessionUuid();
                at(context, first + 1, hooks, () -> moveInside(p, frame));
                whenTicks(context, first + 2, 400, () -> !prepared(capture, sid2).isEmpty(), revisited -> {
                    var wrong = mismatches(universe, frame, true);
                    witness.put("all771InvariantCellsRepaired", wrong.isEmpty());
                    witness.put("repairWroteOnlyTheTwoHoles", prepared(capture, sid2).getFirst().message().contains("投影=REPAIR（寫入 2 格）"));
                    witness.put("interlayerAndPassageKept", universe.getBlockState(stone).isOf(Blocks.STONE) && universe.getBlockState(chest).isOf(Blocks.CHEST)
                            && kept.equals(contents(universe, chest)) && universe.getBlockState(plank).isOf(Blocks.OAK_PLANKS));
                    witness.put("ledgerUntouched", Arrays.equals(ledgerBefore, bytes(data, ProjectionLedger.FILE_NAME)));
                    witness.put("stillCompleteEleven", entry(server, chamber, id).filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE
                            && entry.tier() == ChamberTier.ADVANCED).isPresent());
                    witness.put("noWarnOrError", M5GameTestSupport.noWarnOrError(capture, sid2));
                    LOGGER.info("M10_REPAIR ready={} mismatches={}", prepared(capture, sid2).getFirst().message(), wrong);
                    releaseThenComplete(context, hooks, witness, "V10 高階 REPAIR：" + witness + " mismatches=" + wrong, 20,
                            () -> M5GameTestSupport.destinationTickets(universe, sid2).isEmpty());
                }, () -> "D2 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid2) + " witness=" + witness, hooks);
            }, () -> "D1 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid1), hooks);
        });
    }

    /**
     * V10（舊投影不長大）與 V11（已有 entry 時用 entry）：原艙在高階艙的位置只蓋本體（外裝甲的位置是空氣），登記成 STANDARD，D1 把 U 投影成 7。U 在舊外殼旁 2 格內放四個裝了 3 個金錠
     * 的箱子（夾層 local (−1,1,3)、外裝甲 local (−2,3,3)、門前通道 local (3,3,−2)、後面外裝甲 local (8,5,5)）。移除 D1 之後原艙斷電、補上合金外裝甲、再通電：升級成 ADVANCED。
     * 同一座艙以 EXISTING U 的 D2 再訪：entry 仍是尺寸 7 的 COMPLETE，只修 218 格的本體外殼；四個箱子與內容都不變，U 的外裝甲位置沒有長出合金。
     * 防的風險：吞物（照登記等級把舊投影當成 11 修，清掉旁邊的箱子）。
     * <p>電路複製 V05（spec [R3]、8.1；brief 的等價改寫）：D1 之後 U 的 (3,7,0) 是從原艙複製的紅石塊；在投影把它拿掉、在另一個複製格 (5,7,1) 放一支關著的拉桿。D2 再訪時原艙的
     * (3,7,0) 又是紅石塊，修復之後兩格仍維持改過的樣子。防的風險：重訪時把玩家在投影改過的電路蓋回原艙的樣子（修復也複製）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m10_old_projection", tickLimit = 1600)
    public void m10_old_projection_stays_seven_after_upgrade(TestContext context) {
        begin(context, "m10_old_projection_stays_seven_after_upgrade");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openAdvanced(context, hooks, Blocks.AIR.getDefaultState());
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid1, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            witness.put("registeredSeven", tier(server, chamber) == ChamberTier.STANDARD);
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            whenTicks(context, resolved + 1, PREPARE_WAIT_TICKS, () -> !prepared(capture, sid1).isEmpty(), first -> {
                witness.put("firstProjectionIsSeven", entry(server, chamber, id).filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE
                        && entry.tier() == ChamberTier.STANDARD).isPresent());
                // 電路複製 V05（spec [R3]）：第一次寫入之後從原艙複製了 Controller 上方 (3,7,0) 的電源；玩家在投影把它改掉——拿掉紅石塊、在另一個複製格 (5,7,1) 放一支關著的拉桿
                // （FLOOR，支撐是本體頂面外殼）。重訪（REPAIR）之後兩格都維持改過的樣子：修復不複製、不碰複製過的格。
                var copiedPower = cell(frame, 3, 7, 0); var addedLever = cell(frame, 5, 7, 1);
                var offLever = Blocks.LEVER.getDefaultState().with(LeverBlock.FACE, BlockFace.FLOOR).with(LeverBlock.POWERED, false);
                witness.put("originPowerCopiedAtTheFirstWrite", universe.getBlockState(copiedPower).isOf(Blocks.REDSTONE_BLOCK));
                witness.put("projectionCircuitEdited", universe.setBlockState(copiedPower, Blocks.AIR.getDefaultState()) && universe.setBlockState(addedLever, offLever)
                        && universe.getBlockState(addedLever).equals(offLever));
                var chests = List.of(cell(frame, -1, 1, 3), cell(frame, -2, 3, 3), cell(frame, 3, 3, -2), cell(frame, 8, 5, 5));
                var kept = new HashMap<BlockPos, NbtCompound>();
                boolean placed = true;
                for (var pos : chests) {
                    placed &= universe.setBlockState(pos, Blocks.CHEST.getDefaultState());
                    ((ChestBlockEntity) universe.getBlockEntity(pos)).setStack(0, new ItemStack(Items.GOLD_INGOT, 3));
                    kept.put(pos, contents(universe, pos));
                }
                witness.put("chestsBesideTheOldShellPlacedFreely", placed);
                cleanupFixtures(server, List.of(sid1));
                moveOutside(p, frame);
                at(context, first + 1, hooks, () -> context.setBlockState(origin.power, Blocks.AIR));
                at(context, first + 3, hooks, () -> {
                    LOGGER.info("M10_OLD_PROJECTION beforeUpgrade={}", record(server, chamber));
                    ChamberGameTestBuilder.advancedArmor(world, frame, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
                    context.setBlockState(origin.power, Blocks.REDSTONE_BLOCK);
                    witness.put("originUpgradedToEleven", tier(server, chamber) == ChamberTier.ADVANCED);
                    var second = origin.own(M5GameTestSupport.existingReceipt(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()),
                            Map.of(p.getUuid(), true), id));
                    var sid2 = second.sessionUuid();
                    at(context, first + 4, hooks, () -> moveInside(p, frame));
                    whenTicks(context, first + 5, 400, () -> !prepared(capture, sid2).isEmpty(), revisited -> {
                        witness.put("entryStillSeven", entry(server, chamber, id).filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE
                                && entry.tier() == ChamberTier.STANDARD).isPresent());
                        witness.put("bodyShellRepairedAsSeven", M5GameTestSupport.projectionMismatches(universe, frame, true).isEmpty());
                        witness.put("chestsBesideTheOldShellKept", chests.stream().allMatch(pos -> universe.getBlockState(pos).isOf(Blocks.CHEST)
                                && kept.get(pos).equals(contents(universe, pos))));
                        long grown = ChamberGameTestBuilder.advancedCells(frame, AdvancedZone.ARMOR).stream()
                                .filter(pos -> universe.getBlockState(pos).isOf(ModBlocks.ADAPTIVE_ALLOY)).count();
                        witness.put("noArmorGrewInU", grown == 0);
                        witness.put("editedCircuitKeptByTheRepair", universe.getBlockState(copiedPower).isAir() && universe.getBlockState(addedLever).equals(offLever));
                        witness.put("originStillEleven", tier(server, chamber) == ChamberTier.ADVANCED);
                        LOGGER.info("M10_OLD_PROJECTION ready={} grown={}", prepared(capture, sid2).getFirst().message(), grown);
                        releaseThenComplete(context, hooks, witness, "V10 舊投影維持 7：" + witness + " grown=" + grown, 20,
                                () -> M5GameTestSupport.destinationTickets(universe, sid2).isEmpty());
                    }, () -> "D2 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid2) + " witness=" + witness, hooks);
                });
            }, () -> "D1 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid1), hooks);
        });
    }

    // ---------------------------------------------------------------- V12

    /**
     * V12（衝突）：RESOLVE 之後、PREPARE 之前，另一座艙（隨機 UUID，等同已拆除的舊艙）在 U 留有 COMPLETE 的 7×7×7 投影，位置沿寬度方向偏 7 格：它和本艙的外框範圍相交（local x 7..8），
     * 不和本體相交。fixture 只經權威與索引寫入（不寫方塊）。PREPARE：SEALED(PROJECTION_CONFLICT)，永久，ERROR 帶那座投影的 chamber；本艙沒有 PENDING、位置上沒有 Controller。
     * 防的風險：覆寫鄰艙（仍以 7×7×7 檢查衝突的實作會照常寫入）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m10_conflict", tickLimit = 900)
    public void m10_conflict_with_the_outer_range_seals(TestContext context) {
        begin(context, "m10_conflict_with_the_outer_range_seals");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openAdvanced(context, hooks, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
        var frame = origin.frame; var capture = origin.capture;
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            // 技術席 I-1：同步產生 U 的預載範圍，下面的 400 tick 有界等待只量 PREPARE 本身（比照 passageToUniverse）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            var witness = new LinkedHashMap<String, Boolean>();
            witness.put("registeredAdvanced", tier(server, chamber) == ChamberTier.ADVANCED);
            var other = sideways(frame, 7);
            var otherChamber = UUID.randomUUID();
            witness.put("fixtureTouchesOnlyTheOuterRange", completeElsewhere(server, id, otherChamber, other)
                    && ChamberGeometry.bounds(other).intersects(outerBounds(frame)) && !ChamberGeometry.bounds(other).intersects(ChamberGeometry.bounds(frame)));
            whenTicks(context, resolved + 1, 400, () -> sealedWith(journal, sid, SealedReason.PROJECTION_CONFLICT), sealed -> {
                witness.put("noPendingForThisChamber", CollapseAuthorities.get(server).projection(chamber, id).status() == CollapseAuthorities.Lookup.Status.ABSENT);
                witness.put("notOverwritten", !universe.getBlockState(frame.controllerPos()).isOf(ModBlocks.CHAMBER_CONTROLLER));
                var errors = capture.matching(Level.ERROR, sid.toString());
                witness.put("onePermanentErrorNamingTheOtherProjection", errors.size() == 1 && errors.getFirst().message().contains("SEALED(PROJECTION_CONFLICT)")
                        && errors.getFirst().message().contains(otherChamber.toString()));
                witness.put("ticketsReleased", M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                releaseThenComplete(context, hooks, witness, "V12 外框範圍的衝突：" + witness, 20, () -> true);
            }, () -> "沒有進 SEALED(PROJECTION_CONFLICT)：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
        });
    }

    /**
     * V12（不衝突）：同上，但另一座艙的投影偏 9 格（local x 9..15），緊貼外框範圍外側、完全不相交。PREPARE 照常準備完成：本艙的 entry 是尺寸 11 的 COMPLETE，771 格不變量都是目標，
     * 另一座艙的紀錄仍是 COMPLETE。防的風險：外框範圍的相交判斷多算一格，把鄰座封鎖。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m10_no_conflict", tickLimit = 900)
    public void m10_projection_beyond_the_outer_range_does_not_conflict(TestContext context) {
        begin(context, "m10_projection_beyond_the_outer_range_does_not_conflict");
        var server = context.getWorld().getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openAdvanced(context, hooks, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
        var frame = origin.frame; var capture = origin.capture;
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            var other = sideways(frame, 9);
            var otherChamber = UUID.randomUUID();
            witness.put("fixtureJustBeyondTheOuterRange", completeElsewhere(server, id, otherChamber, other)
                    && !ChamberGeometry.bounds(other).intersects(outerBounds(frame)) && ChamberGeometry.bounds(other).expand(1).intersects(outerBounds(frame)));
            whenTicks(context, resolved + 1, PREPARE_WAIT_TICKS, () -> !prepared(capture, sid).isEmpty(), ready -> {
                witness.put("completeWithTierEleven", entry(server, chamber, id).filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE
                        && entry.tier() == ChamberTier.ADVANCED).isPresent());
                var wrong = mismatches(universe, frame, true);
                witness.put("invariantCellsWritten", wrong.isEmpty());
                witness.put("otherProjectionUntouched", CollapseAuthorities.get(server).projection(otherChamber, id).value()
                        .filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE).isPresent());
                witness.put("noWarnOrError", M5GameTestSupport.noWarnOrError(capture, sid));
                releaseThenComplete(context, hooks, witness, "V12 外框範圍外不衝突：" + witness + " mismatches=" + wrong, 20,
                        () -> M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
            }, () -> "沒有準備完成：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
        });
    }

    // ---------------------------------------------------------------- V13

    /**
     * V13：高階原艙把 U 投影成 11（COMPLETE）。
     * <ul>
     * <li>外框範圍 1331 格的 {@code mayMutate}：恰好本體外殼與外裝甲 771 格為否，interior、夾層、門前通道 560 格放行；</li>
     * <li>夾層 local (−1,2,3) 與門前通道 local (3,2,−1) 未授權寫成石頭照常成功；創造模式玩家拆得掉夾層的那塊石頭（對照組），同一位玩家破壞外裝甲 local (−2,3,3) 被保護擋下：
     *     方塊還在（創造模式不經 {@code SurvivalMining.beforeBreak} 的維度閘門，所以擋下它的只有保護）；未授權把外裝甲 local (3,−2,3) 寫成水回 false；</li>
     * <li>退化模式：移除 D1 之後刪掉 projection ledger 檔，下一次 checked 寫入發現遺失、索引退化。另一個沒有投影的動態主世界裡，原艙同位置只有本體外殼 218 格受保護，外裝甲與夾層都不保護
     *     （[D-10]）。最後以重建 hook 還原權威（README 的隔離規則）。</li>
     * </ul>
     * 防的風險：白拿（外裝甲挖得到）、保護失效、退化時凍住不該凍的地形。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_m10_protection", tickLimit = 1400)
    public void m10_projection_protects_the_armor_and_degraded_mode_only_the_body(TestContext context) {
        begin(context, "m10_projection_protects_the_armor_and_degraded_mode_only_the_body");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var data = server.getSavePath(WorldSavePath.ROOT).resolve("data");
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openAdvanced(context, hooks, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid1, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var protection = ChamberProtectionService.get();
            // CI 49531353874：先同步產生 U 的預載範圍，下面以 tick 計的有界等待只量 PREPARE 本身，不含非同步產生地形的時間（慢的 runner 要 300～480 tick）。
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            whenTicks(context, resolved + 1, PREPARE_WAIT_TICKS, () -> !prepared(capture, sid1).isEmpty(), first -> {
                witness.put("completeWithTierEleven", entry(server, chamber, id).filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE
                        && entry.tier() == ChamberTier.ADVANCED).isPresent());
                var wrongProtection = new ArrayList<String>();
                int denied = 0, allowed = 0;
                for (int x = -2; x <= 8; x++) for (int y = -2; y <= 8; y++) for (int z = -2; z <= 8; z++) {
                    boolean may = protection.mayMutate(universe, cell(frame, x, y, z));
                    if (may) allowed++; else denied++;
                    if (may == invariant(x, y, z)) wrongProtection.add(x + "," + y + "," + z + "=" + may);
                }
                witness.put("exactlyTheInvariantCellsAreDenied", wrongProtection.isEmpty() && denied == 771 && allowed == 560);
                var breaker = new ConnectedGameTestPlayer(world);
                hooks.add(breaker::close);
                var player = breaker.player();
                // P5 審查（兩席 M-1）：平行宇宙裡 SurvivalMining.beforeBreak 一律取消生存玩家的挖掘，生存模式的破壞和保護無關，不能當證據。創造模式在 beforeBreak 直接放行，
                // 之後原版 tryBreakBlock 的 removeBlock 只會被保護擋下：對照組是夾層的石頭（創造模式照常拆掉）。創造模式本來就不掉落，所以「方塊還在」才是保護的證據，
                // 「沒有合金的掉落物」只是附帶核對。
                player.changeGameMode(GameMode.CREATIVE);
                player.setNoGravity(true);
                place(player, universe, local(frame, 3.5, 1, -1.5), ItemStack.EMPTY);
                var armor = cell(frame, -2, 3, 3); var floor = cell(frame, 3, -2, 3);
                var alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
                var interlayer = cell(frame, -1, 2, 3); var passage = cell(frame, 3, 2, -1);
                witness.put("interlayerAndPassageWritable", universe.setBlockState(interlayer, Blocks.STONE.getDefaultState())
                        && universe.setBlockState(passage, Blocks.STONE.getDefaultState()) && universe.getBlockState(interlayer).isOf(Blocks.STONE)
                        && universe.getBlockState(passage).isOf(Blocks.STONE));
                player.interactionManager.tryBreakBlock(interlayer);
                witness.put("creativeBreaksTheInterlayerStone", universe.getBlockState(interlayer).isAir());
                player.interactionManager.tryBreakBlock(armor);
                witness.put("creativeBreakingOfTheArmorRefused", universe.getBlockState(armor).equals(alloy) && drops(universe, frame, ModBlocks.ADAPTIVE_ALLOY.asItem()) == 0);
                witness.put("fluidIntoTheArmorRefused", !universe.setBlockState(floor, Blocks.WATER.getDefaultState()) && universe.getBlockState(floor).equals(alloy));
                // 退化模式（spec 6.6、[D-10]）：比照 M5 的 deleting_the_projection_ledger 案。
                cleanupFixtures(server, List.of(sid1));
                moveOutside(p, frame);
                var authorities = CollapseAuthorities.get(server);
                var index = ProjectionProtectionIndex.get(server);
                var saved = bytes(data, ProjectionLedger.FILE_NAME);
                var rebuilt = new AtomicBoolean();
                hooks.add(() -> { if (rebuilt.compareAndSet(false, true)) M5GameTestSupport.rebuildProjectionAuthority(server, saved); });
                try {
                    Files.delete(data.resolve(ProjectionLedger.FILE_NAME));
                } catch (IOException failure) { throw new IllegalStateException(failure); }
                var probe = authorities.writeProjection(new ProjectionLedger.Entry(UUID.randomUUID(), id, DimensionRole.OVERWORLD,
                        frame.controllerPos().add(64, 0, 0), frame.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
                witness.put("indexDegraded", probe.status() == CollapseAuthorities.WriteResult.Status.CORRUPT
                        && index.degradation().equals(Optional.of(SealedReason.AUTHORITY_CORRUPT)));
                var elsewhere = UniverseKeys.world(UniverseId.of(UUID.randomUUID()), DimensionRole.OVERWORLD);
                var wrongDegraded = new ArrayList<String>();
                int guarded = 0;
                for (int x = -2; x <= 8; x++) for (int y = -2; y <= 8; y++) for (int z = -2; z <= 8; z++) {
                    boolean shielded = ProjectionProtectionIndex.protectedCell(server, elsewhere, cell(frame, x, y, z));
                    if (shielded) guarded++;
                    boolean bodyShell = ChamberGameTestBuilder.advancedZone(x, y, z) == AdvancedZone.BODY && shell(x, y, z);
                    if (shielded != bodyShell) wrongDegraded.add(x + "," + y + "," + z + "=" + shielded);
                }
                witness.put("degradedModeProtectsOnlyTheBodyShell", wrongDegraded.isEmpty() && guarded == 218);
                M5GameTestSupport.rebuildProjectionAuthority(server, saved);
                rebuilt.set(true);
                witness.put("rebuiltHealthy", Arrays.equals(saved, bytes(data, ProjectionLedger.FILE_NAME))
                        && authorities.unhealthy(CollapseAuthorities.Authority.PROJECTION_LEDGER).isEmpty() && index.degradation().isEmpty());
                LOGGER.info("M10_PROTECTION denied={} allowed={} wrong={} degradedGuarded={} wrongDegraded={}", denied, allowed,
                        wrongProtection.subList(0, Math.min(8, wrongProtection.size())), guarded, wrongDegraded.subList(0, Math.min(8, wrongDegraded.size())));
                releaseThenComplete(context, hooks, witness, "V13 高階投影保護：" + witness + " wrong=" + wrongProtection.size() + " wrongDegraded=" + wrongDegraded.size(), 20,
                        () -> true);
            }, () -> "D1 沒有準備完成：record=" + M5GameTestSupport.state(journal, sid1), hooks);
        });
    }

    // ---------------------------------------------------------------- 電路複製（投影艙複製紅石電路 spec 8.1 的 V03、V04、V07）

    /**
     * V03（spec 3.1～3.7）：高階原艙（合金外裝甲，登記成 ADVANCED）改以夾層 local (3,7,0) 一支開著的拉桿供電（FACE=FLOOR，支撐是 Controller；同一次寫入取代原本的紅石塊，原艙一直有電），
     * 夾層另放一個裝了 5 顆鑽石的箱子（local (−1,4,5)）與一格泥土（local (7,1,3)）。出發到新的宇宙 U；U 以 V09 的時點（保留 entity storage、讀回之後 {@link #clearSite}）清出投影附近。
     * 提交 PASSAGE_READY 時：U 的 (3,7,0) 是開著的拉桿（{@code POWERED=true}、{@code FACE=FLOOR}）；箱子與泥土的位置是 AIR（不是元件，不複製）；預載範圍內沒有任何掉落物；複製的 INFO
     * 恰一則；這個 session 沒有 WARN／ERROR。P 越過門板中線到 U，等 40 ticks（玩家抵達、chunk 開始 tick 之後，spec 8.1）：投影 Controller 讀到電（{@code WasPowered}）、比較器不是 0；
     * 拉桿仍是開著的；清場範圍內仍沒有掉落物（{@link #siteDrops}：玩家抵達之後整個預載範圍的天然地形也開始 tick，例如雞下蛋、水流沖掉花，所以這一步只看清場範圍，複製區整個在裡面）。
     * 防的風險：主要功能（高階艙一到新宇宙就有電）、吞物或多出物品（箱子噴物、元件沒有支撐而掉落，含玩家抵達、chunk 開始 tick 之後才掉的）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_circuit_advanced_lever", tickLimit = 1200)
    public void circuit_advanced_lever_powers_the_projection(TestContext context) {
        begin(context, "circuit_advanced_lever_powers_the_projection");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openAdvanced(context, hooks, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        var lever = cell(frame, 3, 7, 0); var chest = cell(frame, -1, 4, 5); var dirt = cell(frame, 7, 1, 3);
        var on = Blocks.LEVER.getDefaultState().with(LeverBlock.FACE, BlockFace.FLOOR).with(LeverBlock.POWERED, true);
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            witness.put("registeredAdvanced", tier(server, chamber) == ChamberTier.ADVANCED);
            var hold = M5GameTestSupport.holdEntityStorage(context, universe, M5GameTestSupport.preloadArea(frame), hooks);
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            // 原艙：拉桿取代紅石塊（openAdvanced 的收尾把 ADVANCED_POWER 清成 AIR，也清掉拉桿）；箱子與泥土在夾層，收尾時先清空箱子再拿掉。
            hooks.add(() -> {
                Clearable.clear(world.getBlockEntity(chest));
                world.setBlockState(chest, Blocks.AIR.getDefaultState());
                world.setBlockState(dirt, Blocks.AIR.getDefaultState());
            });
            witness.put("originPoweredByTheLever", world.setBlockState(lever, on) && world.isReceivingRedstonePower(frame.controllerPos()));
            witness.put("chestAndDirtPlacedInTheInterlayer", world.setBlockState(chest, Blocks.CHEST.getDefaultState()) && world.setBlockState(dirt, Blocks.DIRT.getDefaultState())
                    && ChamberGameTestBuilder.advancedZone(-1, 4, 5) == AdvancedZone.INTERLAYER && ChamberGameTestBuilder.advancedZone(7, 1, 3) == AdvancedZone.INTERLAYER
                    && ChamberGameTestBuilder.advancedZone(3, 7, 0) == AdvancedZone.INTERLAYER);
            ((ChestBlockEntity) world.getBlockEntity(chest)).setStack(0, new ItemStack(Items.DIAMOND, 5));
            whenTicks(context, resolved + 1, 400, () -> hold.hits() > 0 && M5GameTestSupport.entityStorageLoaded(universe, frame), held -> {
                clearSite(universe, frame);
                hold.release();
                whenTicks(context, held + 1, 400, () -> M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY"), readyAt -> {
                    var copied = universe.getBlockState(lever);
                    witness.put("leverCopiedOn", copied.isOf(Blocks.LEVER) && copied.get(LeverBlock.POWERED) && copied.get(LeverBlock.FACE) == BlockFace.FLOOR);
                    witness.put("chestAndDirtNotCopied", universe.getBlockState(chest).isAir() && universe.getBlockState(dirt).isAir());
                    witness.put("noDropsInThePreloadArea", allDrops(universe, frame) == 0);
                    witness.put("oneCopyInfo", capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), CIRCUIT_COPY_INFO, sid.toString()).size() == 1);
                    witness.put("noWarnOrError", M5GameTestSupport.noWarnOrError(capture, sid));
                    crossMidline(context, readyAt + 1, hooks, p, frame, 3.5);
                    whenTicks(context, readyAt + 3, 10, () -> p.getServerWorld() == universe, crossed -> at(context, crossed + 40, hooks, () -> {
                        var controller = M5GameTestSupport.controller(universe, frame);
                        int signal = universe.getBlockState(frame.controllerPos()).getComparatorOutput(universe, frame.controllerPos());
                        witness.put("projectionPoweredAfterArrival", controller != null && controller.wasPowered() && signal != 0);
                        var after = universe.getBlockState(lever);
                        witness.put("leverStillOnAfterArrival", after.isOf(Blocks.LEVER) && after.get(LeverBlock.POWERED));
                        witness.put("noDropsInTheSiteAfterArrival", siteDrops(universe, frame) == 0);
                        LOGGER.info("M10_CIRCUIT_ADVANCED copied={} after={} drops={} siteDropsAfterArrival={} wasPowered={} signal={}", copied, after, allDrops(universe, frame),
                                siteDrops(universe, frame), controller != null && controller.wasPowered(), signal);
                        releaseThenComplete(context, hooks, witness, "V03 高階拉桿的電路複製：" + witness, 40,
                                () -> M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                    }), () -> "P 沒有跨到 U：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
                }, () -> "沒有提交 PASSAGE_READY：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
            }, () -> "第一次寫入之前沒有等到預載範圍的實體讀回：hits=" + hold.hits() + " record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }

    /**
     * V04（spec 3.3～3.7、D-11）：7×7×7 原艙（{@link DormantOrigin#open}），所有座標都是 local。原艙（先清掉這些格附近）：
     * <ul>
     * <li>紅石塊 (3,6,−2)；主線：紅石粉 (3,6,−1) 在草 (3,5,−1) 上。紅石塊、粉、Controller 成一直線，粉指向 Controller；</li>
     * <li>相鄰的兩格粉 (5,6,−1)、(6,6,−1) 在草上，不接到主線（(4,6,−1) 是空氣）；孤立的粉 (1,6,−1) 在草 (1,5,−1) 上；</li>
     * <li>這些都放好、原艙由主線供電之後，拿掉 fixture 在 Controller 上方 (3,7,0) 的紅石塊：投影的電只能來自複製的主線。</li>
     * </ul>
     * 目的地 U（RESOLVE 之後、第一次寫入之前，比照 V09 的時點：等預載範圍的實體讀回再 {@link #clearSite}，複製區都是空氣）：(3,6,−2) 放一個裝了 5 顆鑽石的箱子；(6,2,−2) 放一格羊毛
     * （複製區、但不會被複製）；(1,5,−1) 放基岩；(5,5,−1) 先放石頭（支撐的位置本來就是要寫的狀態）。準備完成時：(3,6,−2) 是紅石塊、附近沒有鑽石與箱子的掉落物；(3,5,−1)、(5,5,−1)、
     * (6,5,−1) 是石頭，(3,6,−1)、(5,6,−1)、(6,6,−1) 是紅石粉（(5,6,−1) 的支撐「原本就是」也照寫）；(1,5,−1) 仍是基岩、(1,6,−1) 是 AIR；(6,2,−2) 仍是羊毛；預載範圍內沒有任何掉落物；
     * 複製的 INFO 恰一則、「新寫 6 格、原本就是 1 格」；這個 session 沒有 WARN／ERROR。P 越過門板中線到 U，等 40 ticks（玩家抵達之後，spec 8.1）：Controller 讀到電、比較器不是 0；
     * 紅石塊與主線的粉仍在；清場範圍內仍沒有掉落物（{@link #siteDrops}，理由同 V03）。
     * 防的風險：主要功能（7×7×7 的電路與石頭支撐）、覆寫範圍（不是元件的格保留目的地的方塊）、吞物（箱子的內容）、多出物品（元件沒有支撐而掉落）、挖穿基岩、
     * 支撐本來就在時把依附的元件當成支撐沒寫成而跳過。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_circuit_standard_dust", tickLimit = 1200)
    public void circuit_standard_copies_dust_on_stone(TestContext context) {
        begin(context, "circuit_standard_copies_dust_on_stone");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        var p = origin.player();
        var block = cell(frame, 3, 6, -2);
        var dust = List.of(cell(frame, 3, 6, -1), cell(frame, 5, 6, -1), cell(frame, 6, 6, -1));
        var grass = List.of(cell(frame, 3, 5, -1), cell(frame, 5, 5, -1), cell(frame, 6, 5, -1));
        var lone = cell(frame, 1, 6, -1); var loneGrass = cell(frame, 1, 5, -1); var wool = cell(frame, 6, 2, -2);
        // 原艙的電路：先清掉附近（local x −2..8、y 4..8、z −2..−1，都在 7×7×7 外），草先放、紅石塊再放、粉最後放（粉放入時就讀到紅石塊的電）。收尾時清回 AIR。
        hooks.add(() -> clearCircuitArea(world, frame));
        clearCircuitArea(world, frame);
        for (var pos : grass) world.setBlockState(pos, Blocks.GRASS_BLOCK.getDefaultState());
        world.setBlockState(loneGrass, Blocks.GRASS_BLOCK.getDefaultState());
        world.setBlockState(block, Blocks.REDSTONE_BLOCK.getDefaultState());
        for (var pos : dust) world.setBlockState(pos, Blocks.REDSTONE_WIRE.getDefaultState());
        world.setBlockState(lone, Blocks.REDSTONE_WIRE.getDefaultState());
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            witness.put("registeredSeven", tier(server, chamber) == ChamberTier.STANDARD);
            // 原艙改由主線供電：拿掉 Controller 上方的紅石塊（它也在複製區裡），Controller 仍有電。
            context.setBlockState(origin.power, Blocks.AIR);
            witness.put("originPoweredOnlyByTheMainLine", world.getBlockState(cell(frame, 3, 7, 0)).isAir() && world.isReceivingRedstonePower(frame.controllerPos())
                    && world.getBlockState(dust.getFirst()).isOf(Blocks.REDSTONE_WIRE) && world.getBlockState(dust.getFirst()).get(RedstoneWireBlock.POWER) > 0);
            var hold = M5GameTestSupport.holdEntityStorage(context, universe, M5GameTestSupport.preloadArea(frame), hooks);
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            whenTicks(context, resolved + 1, 400, () -> hold.hits() > 0 && M5GameTestSupport.entityStorageLoaded(universe, frame), held -> {
                clearSite(universe, frame);
                witness.put("destinationFixturePlaced", universe.setBlockState(block, Blocks.CHEST.getDefaultState()) && universe.setBlockState(wool, Blocks.WHITE_WOOL.getDefaultState())
                        && universe.setBlockState(loneGrass, Blocks.BEDROCK.getDefaultState()) && universe.setBlockState(grass.get(1), Blocks.STONE.getDefaultState()));
                ((ChestBlockEntity) universe.getBlockEntity(block)).setStack(0, new ItemStack(Items.DIAMOND, 5));
                hold.release();
                whenTicks(context, held + 1, 400, () -> M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY"), readyAt -> {
                    witness.put("blockReplacedTheChestWithoutDrops", universe.getBlockState(block).isOf(Blocks.REDSTONE_BLOCK) && drops(universe, frame, Items.DIAMOND) == 0
                            && drops(universe, frame, Items.CHEST) == 0);
                    witness.put("supportsAreStone", grass.stream().allMatch(pos -> universe.getBlockState(pos).isOf(Blocks.STONE)));
                    witness.put("dustCopied", dust.stream().allMatch(pos -> universe.getBlockState(pos).isOf(Blocks.REDSTONE_WIRE)));
                    witness.put("bedrockKeptAndItsDustSkipped", universe.getBlockState(loneGrass).isOf(Blocks.BEDROCK) && universe.getBlockState(lone).isAir());
                    witness.put("woolKept", universe.getBlockState(wool).isOf(Blocks.WHITE_WOOL));
                    witness.put("noDropsInThePreloadArea", allDrops(universe, frame) == 0);
                    // 支撐 4 格（紅石塊、3 格石頭，其中 (5,5,−1) 原本就是石頭）＋粉 3 格：新寫 6、原本就是 1。
                    witness.put("oneCopyInfoSixNewOneInPlace", capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), CIRCUIT_COPY_INFO, "新寫 6 格、原本就是 1 格",
                            sid.toString()).size() == 1);
                    witness.put("noWarnOrError", M5GameTestSupport.noWarnOrError(capture, sid));
                    crossMidline(context, readyAt + 1, hooks, p, frame, 3.5);
                    whenTicks(context, readyAt + 3, 10, () -> p.getServerWorld() == universe, crossed -> at(context, crossed + 40, hooks, () -> {
                        var controller = M5GameTestSupport.controller(universe, frame);
                        int signal = universe.getBlockState(frame.controllerPos()).getComparatorOutput(universe, frame.controllerPos());
                        witness.put("projectionPoweredAfterArrival", controller != null && controller.wasPowered() && signal != 0);
                        witness.put("blockAndMainDustStillThereAfterArrival", universe.getBlockState(block).isOf(Blocks.REDSTONE_BLOCK)
                                && universe.getBlockState(dust.getFirst()).isOf(Blocks.REDSTONE_WIRE));
                        witness.put("noDropsInTheSiteAfterArrival", siteDrops(universe, frame) == 0);
                        LOGGER.info("M10_CIRCUIT_STANDARD drops={} siteDropsAfterArrival={} wasPowered={} signal={} infos={}", allDrops(universe, frame), siteDrops(universe, frame),
                                controller != null && controller.wasPowered(), signal, capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), CIRCUIT_COPY_INFO, sid.toString()));
                        releaseThenComplete(context, hooks, witness, "V04 7×7×7 的電路複製：" + witness, 40,
                                () -> M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                    }), () -> "P 沒有跨到 U：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
                }, () -> "沒有提交 PASSAGE_READY：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
            }, () -> "第一次寫入之前沒有等到預載範圍的實體讀回：hits=" + hold.hits() + " record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }

    /**
     * V07（spec 3.6 第 1 點、D-3、D-11）：目的投影是 tier 7（tier 11 的複製區落在自己的外框範圍裡，碰到別座艙會直接 PROJECTION_CONFLICT）。RESOLVE 之後，另一座艙（隨機 UUID）在 U
     * 留有 COMPLETE 的 7×7×7 投影（只經權威與索引，比照 V12），位置沿寬度方向偏 7 格：蓋住本艙複製區 local x=7..8 那一面，不和本艙的 7×7×7 相交，所以不衝突。原艙在 local x=8、
     * 對方 interior 的格放元件（保護擋不住、只有索引檢查擋得住）：紅石塊 (8,2,3)；貼在泥土 (8,4,3) 上、位在 x=7 的拉桿 (7,4,3)（FACE=WALL，支撐是 x=8 那一格）。
     * 拉桿那一格本身在對方的外殼（受保護），所以它的「不寫」先來自自己的格被跳過。另一組只驗「依附的元件也不寫」（D-11，規格席 I-1）：紅石粉 (8,7,3) 在泥土 (8,6,3) 上——
     * 粉那一格在本艙複製區、在對方外框外（y=7）、不受保護，只有它的支撐 (8,6,3) 在對方外框裡（對方頂面外殼）。
     * 準備完成、旅程照常 PASSAGE_READY（沒有 SEALED）：x=8 的三格、x=7 的拉桿與 (8,7,3) 的粉都沒有寫（U 清場之後是 AIR）；預載範圍內沒有掉落物；另一座艙的紀錄仍是 COMPLETE；這個
     * session 沒有 WARN／ERROR。
     * 防的風險：覆寫別座艙的投影、誤封存（把碰到別座艙當成衝突）、多出物品（支撐沒寫的元件掉落）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_circuit_other_projection", tickLimit = 1200)
    public void circuit_skips_another_chambers_projection(TestContext context) {
        begin(context, "circuit_skips_another_chambers_projection");
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        var frame = origin.frame; var capture = origin.capture;
        var block = cell(frame, 8, 2, 3); var support = cell(frame, 8, 4, 3); var lever = cell(frame, 7, 4, 3);
        var dust = cell(frame, 8, 7, 3); var dustSupport = cell(frame, 8, 6, 3);
        // 拉桿朝 local −x（支撐在 local +x，也就是 outwardFacing 逆時針轉一次的方向）。
        var wallLever = Blocks.LEVER.getDefaultState().with(LeverBlock.FACE, BlockFace.WALL)
                .with(LeverBlock.FACING, frame.outwardFacing().rotateYCounterclockwise().getOpposite());
        // 收尾：依附的元件（拉桿、粉）先拿掉，再拿掉支撐，不讓元件掉成物品。
        hooks.add(() -> {
            for (var pos : List.of(lever, dust, block, support, dustSupport)) world.setBlockState(pos, Blocks.AIR.getDefaultState());
        });
        world.setBlockState(block, Blocks.REDSTONE_BLOCK.getDefaultState());
        world.setBlockState(support, Blocks.DIRT.getDefaultState());
        world.setBlockState(lever, wallLever);
        world.setBlockState(dustSupport, Blocks.DIRT.getDefaultState());
        world.setBlockState(dust, Blocks.REDSTONE_WIRE.getDefaultState());
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sid, chamber, id) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            witness.put("registeredSeven", tier(server, chamber) == ChamberTier.STANDARD);
            witness.put("originFixtureInPlace", world.getBlockState(block).isOf(Blocks.REDSTONE_BLOCK) && world.getBlockState(lever).equals(wallLever)
                    && world.getBlockState(support).isOf(Blocks.DIRT) && world.getBlockState(dust).isOf(Blocks.REDSTONE_WIRE) && world.getBlockState(dustSupport).isOf(Blocks.DIRT));
            var other = sideways(frame, 7);
            var otherChamber = UUID.randomUUID();
            var regionBox = outerBounds(frame); var otherBox = ChamberGeometry.bounds(other); var body = ChamberGeometry.bounds(frame);
            witness.put("otherCoversOnlyTheCopyRegion", completeElsewhere(server, id, otherChamber, other)
                    && otherBox.intersects(regionBox) && !otherBox.intersects(body)
                    && otherBox.contains(block) && otherBox.contains(support) && otherBox.contains(lever));
            // 規格席 I-1 的前提：粉在本艙複製區（外框內、本體外）、在對方外框外；它的支撐在本艙複製區、在對方外框內。
            witness.put("dustOutsideTheOtherItsSupportInside", regionBox.contains(dust) && !body.contains(dust) && !otherBox.contains(dust)
                    && regionBox.contains(dustSupport) && !body.contains(dustSupport) && otherBox.contains(dustSupport));
            var hold = M5GameTestSupport.holdEntityStorage(context, universe, M5GameTestSupport.preloadArea(frame), hooks);
            M5GameTestSupport.generatePreload(universe, frame, hooks);
            whenTicks(context, resolved + 1, 400, () -> hold.hits() > 0 && M5GameTestSupport.entityStorageLoaded(universe, frame), held -> {
                clearSite(universe, frame);
                // 前提：x=8 的兩格是對方的 interior，保護擋不住（只有索引檢查擋得住）；x=7 是對方的外殼。
                var protection = ChamberProtectionService.get();
                witness.put("onlyTheIndexGuardsTheInterior", protection.mayMutate(universe, block) && protection.mayMutate(universe, support)
                        && !protection.mayMutate(universe, lever));
                // 粉那一格自己不受保護（不會因為自己的格被跳過），它的支撐是對方的頂面外殼（受保護）。
                witness.put("dustCellFreeItsSupportGuarded", protection.mayMutate(universe, dust) && !protection.mayMutate(universe, dustSupport));
                hold.release();
                whenTicks(context, held + 1, 400, () -> M5GameTestSupport.state(journal, sid).equals("PASSAGE_READY"), readyAt -> {
                    witness.put("passageReadyNotSealed", !sealedWith(journal, sid, SealedReason.PROJECTION_CONFLICT) && !prepared(capture, sid).isEmpty());
                    witness.put("otherProjectionCellsNotWritten", universe.getBlockState(block).isAir() && universe.getBlockState(support).isAir()
                            && universe.getBlockState(lever).isAir());
                    witness.put("dustWithACoveredSupportNotWritten", universe.getBlockState(dust).isAir() && universe.getBlockState(dustSupport).isAir());
                    witness.put("noDropsInThePreloadArea", allDrops(universe, frame) == 0);
                    witness.put("completeWithTierSeven", entry(server, chamber, id).filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE
                            && entry.tier() == ChamberTier.STANDARD).isPresent());
                    witness.put("otherProjectionStillComplete", entry(server, otherChamber, id).filter(entry -> entry.status() == ProjectionLedger.Entry.Status.COMPLETE).isPresent());
                    witness.put("noWarnOrError", M5GameTestSupport.noWarnOrError(capture, sid));
                    LOGGER.info("M10_CIRCUIT_OTHER block={} support={} lever={} dust={} dustSupport={} infos={}", universe.getBlockState(block), universe.getBlockState(support),
                            universe.getBlockState(lever), universe.getBlockState(dust), universe.getBlockState(dustSupport),
                            capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), CIRCUIT_COPY_INFO, sid.toString()));
                    releaseThenComplete(context, hooks, witness, "V07 別座艙投影的複製格：" + witness, 20,
                            () -> M5GameTestSupport.destinationTickets(universe, sid).isEmpty());
                }, () -> "沒有提交 PASSAGE_READY：record=" + M5GameTestSupport.state(journal, sid) + " witness=" + witness, hooks);
            }, () -> "第一次寫入之前沒有等到預載範圍的實體讀回：hits=" + hold.hits() + " record=" + M5GameTestSupport.state(journal, sid), hooks);
        });
    }

    // ---------------------------------------------------------------- 共用

    private static DormantOrigin openAdvanced(TestContext context, M2CorridorGameTests.TestHooks hooks, BlockState armor) {
        try {
            return DormantOrigin.openAdvanced(context, hooks, armor);
        } catch (RuntimeException failure) { throw asTestFailure(context, "fixture", failure); }
    }

    /** 高階艙 local (x, y, z)（−2..8）的世界座標（test 自己的換算，{@link ChamberGameTestBuilder#advancedPos}）。 */
    private static BlockPos cell(ChamberFrame frame, int x, int y, int z) { return ChamberGameTestBuilder.advancedPos(frame, x, y, z); }

    /** 艙體 local 連續座標的位置。 */
    private static Vec3d local(ChamberFrame frame, double x, double y, double z) { return ChamberSpaceCoordinates.position(frame, x, y, z); }

    /** 本體的外殼面（外殼、Controller、門）：local 0..6 之內、任一軸是 0 或 6。 */
    private static boolean shell(int x, int y, int z) {
        return x >= 0 && x <= 6 && y >= 0 && y <= 6 && z >= 0 && z <= 6 && (x == 0 || x == 6 || y == 0 || y == 6 || z == 0 || z == 6);
    }

    /** 高階投影的不變量格：本體外殼加外裝甲（771 格）。 */
    private static boolean invariant(int x, int y, int z) {
        var zone = ChamberGameTestBuilder.advancedZone(x, y, z);
        return zone == AdvancedZone.ARMOR || zone == AdvancedZone.BODY && shell(x, y, z);
    }

    /** 高階投影在 local (x, y, z) 的目標：本體照 {@link M5GameTestSupport#projectionTarget}，外裝甲是素面合金（預設狀態），夾層與門前通道是 AIR。 */
    private static BlockState target(ChamberFrame frame, int x, int y, int z) {
        return switch (ChamberGameTestBuilder.advancedZone(x, y, z)) {
            case BODY -> M5GameTestSupport.projectionTarget(frame, x, y, z);
            case ARMOR -> ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
            case INTERLAYER, PASSAGE -> Blocks.AIR.getDefaultState();
        };
    }

    /** 外框範圍 1331 格（{@code invariantOnly} 時只看 771 格不變量）中不符目標的格（{@code x,y,z=實際}）。Controller 只比方塊與 {@code FACING}（M9 [D-18]）。 */
    private static List<String> mismatches(ServerWorld world, ChamberFrame frame, boolean invariantOnly) {
        return mismatches(world, frame, invariantOnly, Map.of());
    }

    /**
     * 同 {@link #mismatches(ServerWorld, ChamberFrame, boolean)}，但 {@code copied}（local 座標 → 狀態）列出的格以它為目標，不用模板的 {@link #target}：第一次寫入之後從原艙複製來的
     * 電路格（電路複製 spec 3.1、9.4）。
     */
    private static List<String> mismatches(ServerWorld world, ChamberFrame frame, boolean invariantOnly, Map<BlockPos, BlockState> copied) {
        var result = new ArrayList<String>();
        for (int x = -2; x <= 8; x++) for (int y = -2; y <= 8; y++) for (int z = -2; z <= 8; z++) {
            if (invariantOnly && !invariant(x, y, z)) continue;
            var actual = world.getBlockState(cell(frame, x, y, z));
            var expected = copied.getOrDefault(new BlockPos(x, y, z), target(frame, x, y, z));
            boolean ok = x == 3 && y == 6 && z == 0
                    ? actual.isOf(ModBlocks.CHAMBER_CONTROLLER) && actual.get(ChamberControllerBlock.FACING) == expected.get(ChamberControllerBlock.FACING)
                    : actual.equals(expected);
            if (!ok) result.add(x + "," + y + "," + z + "=" + actual);
        }
        return result;
    }

    /** 外框範圍（整格；test 自己由 local −2..8 的兩個角推得）。 */
    private static BlockBox outerBounds(ChamberFrame frame) {
        var a = cell(frame, -2, -2, -2); var b = cell(frame, 8, 8, 8);
        return new BlockBox(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
    }

    /** 外框範圍（local −2..8）涵蓋的 chunk（test 自己由各格推得）。 */
    private static Set<ChunkPos> outerChunks(ChamberFrame frame) {
        var chunks = new HashSet<ChunkPos>();
        for (int x = -2; x <= 8; x++) for (int z = -2; z <= 8; z++) chunks.add(new ChunkPos(cell(frame, x, 0, z)));
        return Set.copyOf(chunks);
    }

    /** 本體（local 0..6）涵蓋的 chunk；只用於 log：這一次的模板位置下，外框範圍是否多涵蓋了 chunk（多了才分得出 checkpoint 照 7 還是照 11）。 */
    private static Set<ChunkPos> bodyChunks(ChamberFrame frame) {
        var chunks = new HashSet<ChunkPos>();
        for (int x = 0; x <= 6; x++) for (int z = 0; z <= 6; z++) chunks.add(new ChunkPos(cell(frame, x, 0, z)));
        return Set.copyOf(chunks);
    }

    /** 第一次出現的 INFO 的「移除的實體=」後面的數（比照 M8 V23 的寫法）；沒有時是 −1。 */
    private static int removedCount(String record) {
        int at = record.lastIndexOf("移除的實體="), from = at + "移除的實體=".length(), to = from;
        if (at < 0) return -1;
        while (to < record.length() && Character.isDigit(record.charAt(to))) to++;
        return to == from ? -1 : Integer.parseInt(record.substring(from, to));
    }

    private static Box outerBox(ChamberFrame frame) {
        var bounds = outerBounds(frame);
        return new Box(bounds.getMinX(), bounds.getMinY(), bounds.getMinZ(), bounds.getMaxX() + 1, bounds.getMaxY() + 1, bounds.getMaxZ() + 1);
    }

    /**
     * 投影附近（local x、z −5..11、y −3..10）清成空氣，最外一層是石頭（擋住 U 原有的流體），並移除附近原有的非玩家實體；以 {@link ProjectionWriter#FLAGS} 寫（不送鄰格更新、
     * 不掉落），清掉的容器先清空。比照 M8 V23 的 {@code clearSite}，範圍是外框範圍外擴 3 格。
     */
    private static void clearSite(ServerWorld world, ChamberFrame frame) {
        ChamberProtectionService.get().authorizedMutation(() -> {
            for (int x = -5; x <= 11; x++) for (int y = -3; y <= 10; y++) for (int z = -5; z <= 11; z++) {
                var pos = ChamberSpaceCoordinates.block(frame, x, y, z);
                boolean wall = x == -5 || x == 11 || y == -3 || y == 10 || z == -5 || z == 11;
                Clearable.clear(world.getBlockEntity(pos));
                world.setBlockState(pos, wall ? Blocks.STONE.getDefaultState() : Blocks.AIR.getDefaultState(), ProjectionWriter.FLAGS);
            }
        });
        for (var entity : world.getEntitiesByClass(Entity.class, outerBox(frame).expand(8), other -> !(other instanceof PlayerEntity))) {
            Clearable.clear(entity);
            entity.discard();
        }
    }

    /** {@link #clearSite} 的範圍（含最外那一層石頭）沒有任何流體。 */
    private static boolean dry(ServerWorld world, ChamberFrame frame) {
        for (int x = -5; x <= 11; x++) for (int y = -3; y <= 10; y++) for (int z = -5; z <= 11; z++)
            if (!world.getFluidState(ChamberSpaceCoordinates.block(frame, x, y, z)).isEmpty()) return false;
        return true;
    }

    /** 跨世界把玩家放到 {@code at}（腳的位置）、速度歸零，主手放 {@code held}。 */
    private static void place(ServerPlayerEntity player, ServerWorld world, Vec3d at, ItemStack held) {
        player.teleport(world, at.x, at.y, at.z, java.util.Set.of(), 0, 0);
        player.setVelocity(Vec3d.ZERO);
        if (!held.isEmpty()) player.getInventory().setStack(0, held);
    }

    /**
     * 預載範圍（{@link M5GameTestSupport#preloadArea}，test 自己推得的 chunk）內、整個世界高度的掉落物總數，不分物品（電路複製的「沒有新產生的掉落物」：U 是新產生的世界，
     * 一開始沒有任何掉落物）。
     */
    private static int allDrops(ServerWorld world, ChamberFrame frame) {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (var chunk : M5GameTestSupport.preloadArea(frame)) {
            minX = Math.min(minX, chunk.getStartX()); minZ = Math.min(minZ, chunk.getStartZ());
            maxX = Math.max(maxX, chunk.getEndX()); maxZ = Math.max(maxZ, chunk.getEndZ());
        }
        var area = new Box(minX, world.getBottomY(), minZ, maxX + 1, world.getTopY(), maxZ + 1);
        return world.getEntitiesByClass(ItemEntity.class, area, drop -> true).stream().mapToInt(drop -> drop.getStack().getCount()).sum();
    }

    /**
     * V04 原艙電路附近（local x −2..8、y 4..8、z −2..−1，都在 7×7×7 之外）清成 AIR：放電路之前與收尾時。由上往下清（y 外層、遞減）：粉一定比它下面的草先拿掉，
     * 收尾時粉不會因為支撐先不見而掉成物品。
     */
    private static void clearCircuitArea(ServerWorld world, ChamberFrame frame) {
        for (int y = 8; y >= 4; y--) for (int x = -2; x <= 8; x++) for (int z = -2; z <= -1; z++) world.setBlockState(cell(frame, x, y, z), Blocks.AIR.getDefaultState());
    }

    /**
     * {@link #clearSite} 清過的範圍（外框範圍外擴 3 格）裡的掉落物總數，不分物品。複製區整個在裡面；清場之後這裡只有投影與複製的格，所以玩家抵達、chunk 開始 tick 之後仍是決定的
     * （整個預載範圍的天然地形這時也開始 tick，例如雞下蛋、水流沖掉花，不適合當「沒有新掉落物」的範圍）。
     */
    private static int siteDrops(ServerWorld world, ChamberFrame frame) {
        return world.getEntitiesByClass(ItemEntity.class, outerBox(frame).expand(3), drop -> true).stream().mapToInt(drop -> drop.getStack().getCount()).sum();
    }

    /** 外框範圍外擴 4 格內 {@code item} 的掉落物總數。 */
    private static int drops(ServerWorld world, ChamberFrame frame, Item item) {
        return world.getEntitiesByClass(ItemEntity.class, outerBox(frame).expand(4), drop -> drop.getStack().isOf(item)).stream()
                .mapToInt(drop -> drop.getStack().getCount()).sum();
    }

    /** {@code item} 的掉落物中，bbox 完整在本體 interior 的總數。 */
    private static int inside(ServerWorld world, ChamberFrame frame, Item item) {
        var interior = ChamberGeometry.interiorBox(frame);
        return world.getEntitiesByClass(ItemEntity.class, outerBox(frame).expand(4), drop -> drop.getStack().isOf(item)).stream()
                .filter(drop -> within(interior, drop.getBoundingBox())).mapToInt(drop -> drop.getStack().getCount()).sum();
    }

    private static boolean within(Box outer, Box inner) {
        return outer.minX <= inner.minX && inner.maxX <= outer.maxX && outer.minY <= inner.minY && inner.maxY <= outer.maxY && outer.minZ <= inner.minZ && inner.maxZ <= outer.maxZ;
    }

    private static NbtCompound contents(ServerWorld world, BlockPos chest) {
        return world.getBlockEntity(chest) instanceof ChestBlockEntity entity ? entity.createNbt(world.getRegistryManager()) : null;
    }

    private static ChamberTier tier(MinecraftServer server, UUID chamber) {
        var record = ChamberRegistryState.get(server).registry().records().get(chamber);
        return record == null ? null : record.tier();
    }

    private static String record(MinecraftServer server, UUID chamber) {
        return String.valueOf(ChamberRegistryState.get(server).registry().records().get(chamber));
    }

    private static Optional<ProjectionLedger.Entry> entry(MinecraftServer server, UUID chamber, UniverseId id) {
        return CollapseAuthorities.get(server).projection(chamber, id).value();
    }

    /** 沿寬度方向（local +x）移 {@code blocks} 格的同朝向位置。 */
    private static ChamberFrame sideways(ChamberFrame frame, int blocks) {
        return new ChamberFrame(frame.controllerPos().offset(frame.outwardFacing().rotateYCounterclockwise(), blocks), frame.outwardFacing());
    }

    /** 另一座艙 {@code chamber} 在 {@code id} 的 {@code other} 留下 COMPLETE 的 7×7×7 投影（只經權威與索引：checked PENDING→COMPLETE 並登記，不寫方塊）。 */
    private static boolean completeElsewhere(MinecraftServer server, UniverseId id, UUID chamber, ChamberFrame other) {
        var authorities = CollapseAuthorities.get(server);
        var index = ProjectionProtectionIndex.get(server);
        var pending = authorities.writeProjection(new ProjectionLedger.Entry(chamber, id, DimensionRole.OVERWORLD, other.controllerPos(), other.outwardFacing(),
                ProjectionLedger.Entry.Status.PENDING));
        index.confirmed(pending);
        var complete = authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE));
        index.confirmed(complete);
        return complete.status() == CollapseAuthorities.WriteResult.Status.WRITTEN;
    }
}
