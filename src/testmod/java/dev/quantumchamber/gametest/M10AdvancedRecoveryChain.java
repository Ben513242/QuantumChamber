package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M5CollapseFixture.ADAPTIVE_ALLOY;
import static dev.quantumchamber.gametest.M5CollapseFixture.FRAME;
import static dev.quantumchamber.gametest.M5CollapseFixture.GOLD_BLOCK;

import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.CollapseLedgerTestAccess;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.gametest.ChamberGameTestBuilder.AdvancedZone;
import dev.quantumchamber.gametest.M5CollapseRun.HaltAt;
import dev.quantumchamber.gametest.M5CollapseRun.Phase;
import dev.quantumchamber.gametest.M5CollapseRun.Step;
import dev.quantumchamber.gametest.M5TestHooks.CrashWindow;
import dev.quantumchamber.registry.ModBlocks;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * 僅 testmod（M10 P6，spec 8.7、V15）：高階投影的第一次寫入（FIRST_WRITE，外框範圍 1331 格）寫到一半當機，重啟之後照 entry 的尺寸重做。phase 表在
 * {@code M10AdvancedRecoveryProbe}（plan P-8「比照 M9 另立的表」），不在 {@code M5CollapseRecoveryProbe.PHASES}，W10 不動。
 * <ul>
 * <li>{@link #crash}（{@code advanced-crash}，halt）：fresh 世界蓋高階原艙（本體與 Controller 同 M5 fixture，放上方紅石塊之前先以合金蓋外裝甲 553 格，第一次登記就判成 11）、
 *     一位參與者 → DORMANT 的 NEW 收據 → 參與者由艙外進入 → U 的第一次寫入剛寫完 Controller 那一格時 halt。窗口重用 {@link CrashWindow#PROJECTION_CELL_WRITTEN}，條件由
 *     chain 自己給（FIRST_WRITE、U、Controller 的位置；寫入順序是外框範圍的 local x、y、z 由小到大，Controller 在 x=3，所以大約寫了一半）。halt 之前的取證：
 *     記憶體與磁碟上的 projection ledger 都是 PENDING、尺寸 11（磁碟是 schema 3、帶 {@code Tier}=11）；寫在 Controller 之前的外裝甲（local x=−2）已是合金，之後的（x=8）還不是。
 *     接著在 U 把夾層 337 格與門前通道 98 格放上金磚（代表地形或玩家放的方塊：照 7 重做時不會清掉它們），在門前通道外側 local z=−3 封一面 7×7 的石頭（擋住 U 原有的流體，
 *     重做之後門前通道才一定是空氣；比照 V09 的 {@code clearSite}），再把 U 存到磁碟（比照 W4 的 {@code savedHalfWrittenProjection}，刻意造出的最壞情況）並以 raw MCA 讀回確認。</li>
 * <li>{@link #restart}（{@code advanced-restart}，stop）：開服時磁碟上的 ledger 仍是 schema 3、PENDING、{@code Tier}=11，記憶體也是；登記檔裡這座艙仍是 11；磁碟上的 U 是寫到一半、
 *     夾層與門前通道是金磚 → 參與者 JOIN 在艙外 → RESOLVE → 進入艙內 → PASSAGE_READY：「準備完成」是 FIRST_WRITE；外裝甲 553 格是素面合金、夾層 337 格與門前通道 98 格是 AIR
 *     （電路複製之後，夾層 (3,7,0) 是從原艙複製的紅石塊）；
 *     READY 之前的 checkpoint 已把它們存到磁碟（含落在外框範圍才涵蓋的 chunk 的那一格外裝甲）；ledger 是 schema 3、COMPLETE、{@code Tier}=11 → 跨越 → (b) 終局。停服之後磁碟上的 ledger
 *     仍是 COMPLETE、{@code Tier}=11。</li>
 * </ul>
 * 防的風險（spec 8.7）：ledger v3 跨 JVM 往返（開服載入與索引重建只有跨 JVM 才走得到），以及重做是否照 11 而不是 7：照 7 重做時，右側的外裝甲補不齊、夾層與門前通道的金磚清不掉。
 * 這條鏈的 entry 與登記紀錄都是 11，分不出「照 entry」與「照登記紀錄」；「既有 entry 優先」的規則由 JUnit {@code M10ProjectionTierTest} 涵蓋（P6 審查 M-4）。
 */
final class M10AdvancedRecoveryChain extends M5CollapseRestartChains {
    static final String CRASH = "advanced-crash";
    static final String RESTART = "advanced-restart";
    /** spec 1.1 的格數：外裝甲、夾層、門前通道。 */
    private static final int ARMOR_CELLS = 553, INTERLAYER_CELLS = 337, PASSAGE_CELLS = 98;
    private static final String AIR = "minecraft:air";
    /** 寫在 Controller 之前的外裝甲（local x=−2，第一片）。 */
    private static final BlockPos WRITTEN_ARMOR = cell(-2, 3, 3);
    /** 寫在 Controller 之後的外裝甲（local x=8，最後一片）。 */
    private static final BlockPos UNWRITTEN_ARMOR = cell(8, 3, 3);
    /** 寫在 Controller 之後、落在外框範圍才涵蓋的 chunk 的外裝甲（local (8,3,8)；本體 local 0..6 只在 Controller 那一個 chunk 的 z 範圍內，這一格在下一個 chunk）。 */
    private static final BlockPos BACK_ARMOR = cell(8, 3, 8);
    private static final BlockPos INTERLAYER_BEFORE = cell(-1, 3, 3), INTERLAYER_AFTER = cell(7, 3, 3);
    private static final BlockPos PASSAGE_NEAR = cell(3, 3, -1), PASSAGE_FAR = cell(3, 3, -2);
    /** 夾層 local (3,7,0)：原艙的電源（Controller 上方的紅石塊）在複製區裡，重做的第一次寫入之後複製到這裡（電路複製 spec 9.4）。 */
    private static final BlockPos COPIED_POWER = cell(3, 7, 0);

    M10AdvancedRecoveryChain(M5CollapseRun run) {
        super(run);
    }

    // ---- crash ----

    /** {@code advanced-crash}（見類別說明）。build 到收據沿用 {@link #throughTheReceipt}，之後同 {@link #crash(CrashSetup, List, M5CollapseRun.Checked, CrashWindow, int)}，只是 crash 點由這裡裝。 */
    Phase crash() {
        var setup = new CrashSetup(this::buildAdvancedOrigin, this::registeredAsAdvanced, fixture::dormantNewReceipt);
        var steps = new ArrayList<>(throughTheReceipt(setup, List.of(), this::armHalfWrittenEleven));
        steps.add(enter());
        steps.add(new Step("committed", 40, fixture::committed));
        steps.add(new Step("halt", 600, () -> false));
        return Phase.halt(steps).started(fixture::requireFreshWorld);
    }

    /**
     * 高階原艙：以 probe 的 ticket 載入原艙所在 chunk 半徑 1（外框範圍跨到下一個 chunk；等級判定要整個外框範圍已載入），再蓋 M5 fixture 的本體與 Controller，放紅石塊之前
     * 以授權寫入把外裝甲 553 格蓋成合金預設狀態（{@link ChamberGameTestBuilder#advancedArmor}）。夾層不動（上方紅石塊在 local (3,7,0)，本來就在夾層裡）。
     */
    private void buildAdvancedOrigin() {
        run.expect("outerRangeLoadedAtBuild", fixture.loadAroundTheChamberNow(run.source(), 1), () -> "原艙所在 chunk 半徑 1 沒有都載入到 FULL");
        fixture.buildOrigin(1, world -> ChamberGameTestBuilder.advancedArmor(world, FRAME, ModBlocks.ADAPTIVE_ALLOY.getDefaultState()));
    }

    /** 收據之前：原艙的登記紀錄是 11（第一次登記就判成 11；不是的話之後的投影是 7，這條鏈就量不到它要量的東西）。 */
    private void registeredAsAdvanced() {
        var record = ChamberRegistryState.get(run.server()).registry().records().get(fixture.chamber());
        run.expect("registeredAsAdvanced", record != null && record.tier() == ChamberTier.ADVANCED, () -> "原艙的登記紀錄：" + record);
    }

    /** crash 點：{@link CrashWindow#PROJECTION_CELL_WRITTEN}，條件是 U 的第一次寫入剛寫完 Controller 那一格；在那一刻取證（{@link #halfWrittenEleven}）並 halt。 */
    private void armHalfWrittenEleven() {
        run.armCrash(CrashWindow.PROJECTION_CELL_WRITTEN, HaltAt.WINDOW,
                detail -> detail instanceof M5TestHooks.ProjectionCell cell && cell.mode() == ProjectionWriter.Mode.FIRST_WRITE
                        && cell.pos().equals(FRAME.controllerPos()) && fixture.isUniverse(cell.world()),
                M5CollapseWindows::describe, evidence -> { }, this::halfWrittenEleven);
    }

    /** halt 之前的取證與準備（見類別說明）。 */
    private void halfWrittenEleven(Object detail, Map<String, Object> evidence) throws Exception {
        var world = ((M5TestHooks.ProjectionCell) detail).world();
        // 只有與目標不同的格才呼叫 writeCell，所以這是到 Controller 為止實際寫了幾格，不是 1331。
        evidence.put("writeCellCallsThroughTheController", run.crashPoint().reached());
        var entry = inMemory();
        run.expect("pendingElevenInMemoryAtHalt", isEleven(entry, ProjectionLedger.Entry.Status.PENDING), () -> "記憶體裡的 projection entry：" + entry);
        expectElevenOnDisk("pendingElevenOnDiskAtHalt", run.data(), ProjectionLedger.Entry.Status.PENDING);
        var alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        run.expect("halfWrittenInMemory", world.getBlockState(WRITTEN_ARMOR).equals(alloy) && !world.getBlockState(UNWRITTEN_ARMOR).isOf(ModBlocks.ADAPTIVE_ALLOY)
                && !world.getBlockState(BACK_ARMOR).isOf(ModBlocks.ADAPTIVE_ALLOY), () -> "Controller 之前的外裝甲 " + world.getBlockState(WRITTEN_ARMOR)
                + "，之後的 " + world.getBlockState(UNWRITTEN_ARMOR) + "、" + world.getBlockState(BACK_ARMOR));
        int sealed = 0, gold = 0;
        for (int x = 0; x <= 6; x++) for (int y = 0; y <= 6; y++) {
            if (world.setBlockState(cell(x, y, -3), Blocks.STONE.getDefaultState(), ProjectionWriter.FLAGS)) sealed++;
        }
        for (var zone : List.of(AdvancedZone.INTERLAYER, AdvancedZone.PASSAGE)) for (var pos : cells(zone)) {
            if (world.setBlockState(pos, Blocks.GOLD_BLOCK.getDefaultState(), ProjectionWriter.FLAGS)) gold++;
        }
        evidence.put("frontSealChanged", sealed);
        evidence.put("goldPlaced", gold);
        int placed = gold;
        run.expect("goldInTheInterlayerAndPassage", placed == INTERLAYER_CELLS + PASSAGE_CELLS, () -> "放上金磚的格數 " + placed);
        world.save(null, true, false);
        var disk = diskSamples(world);
        evidence.put("onDisk", disk);
        run.expect("controllerOnDiskBeforeHalt", M5CollapseFixture.controllerBlock(fixture.diskBlock(world, FRAME.controllerPos())), () -> "存檔之後磁碟上的 Controller 位置：" + disk);
        run.expect("halfWrittenOnDisk", halfWritten(disk), () -> "存檔之後磁碟上：" + disk);
        run.expect("goldOnDisk", goldInPlace(disk), () -> "存檔之後磁碟上：" + disk);
    }

    // ---- restart ----

    /** {@code advanced-restart}（見類別說明）。每個 tick {@code passage.invariants}；PASSAGE_READY 時的斷言在 {@link #redoneAsEleven}，停服之後另核磁碟上的 ledger。 */
    Phase restart() {
        var steps = new ArrayList<Step>();
        steps.add(joinOutside());
        steps.addAll(passage.steps(new M5CollapseWindows.Prepared("rewrittenAsFirstWrite", ProjectionWriter.Mode.FIRST_WRITE, M5CollapseWindows.ANY_CELLS,
                (ignoredRun, ignoredFixture) -> redoneAsEleven())));
        return Phase.stop(steps).started(this::startedPendingEleven).everyTick(() -> passage.invariants(null)).afterStop(this::afterTheStop);
    }

    /**
     * 開服時：讀回 crash phase 的 halt receipt 與收據（{@code readCrashReceipt}），斷言這個 session 仍是 COLLAPSING、Destination 是 U；磁碟上與記憶體裡的 projection ledger 是 PENDING、
     * 尺寸 11（磁碟是 schema 3、{@code Tier}=11）；登記檔裡這座艙是 11；U 已由開服 bootstrap 物化；磁碟上的 U 是寫到一半、夾層與門前通道是金磚。
     */
    private void startedPendingEleven() throws Exception {
        fixture.readCrashReceipt(CRASH, CrashWindow.PROJECTION_CELL_WRITTEN);
        var record = run.journal().flushedRecords().get(fixture.sid());
        run.expect("restartedCollapsing", collapsing(record) && M5CollapseFixture.destination(record).equals(Optional.of(fixture.universe())),
                () -> "state=" + M5GameTestSupport.state(run.journal(), fixture.sid()));
        expectElevenOnDisk("pendingElevenOnDiskAtStart", run.data(), ProjectionLedger.Entry.Status.PENDING);
        var entry = inMemory();
        run.expect("pendingElevenInMemoryAtStart", isEleven(entry, ProjectionLedger.Entry.Status.PENDING), () -> "開服時記憶體裡的 projection entry：" + entry);
        var chamber = ChamberRegistryState.get(run.server()).registry().records().get(fixture.chamber());
        run.expect("registeredElevenAtStart", chamber != null && chamber.tier() == ChamberTier.ADVANCED, () -> "開服時原艙的登記紀錄：" + chamber);
        var world = fixture.universeWorld().orElseThrow(() -> new AssertionError("bootstrapMaterialized：開服 bootstrap 沒有物化 U"));
        var disk = diskSamples(world);
        run.recordProof("diskAtStart", disk);
        run.expect("halfWrittenOnDiskAtStart", halfWritten(disk), () -> "開服時磁碟上：" + disk);
        run.expect("goldOnDiskAtStart", goldInPlace(disk), () -> "開服時磁碟上：" + disk);
        run.recordProof("startedDisk", M5CollapseDiskEvidence.summary(run.server(), run.saveRoot(), fixture.sid()));
    }

    /**
     * PASSAGE_READY 時（{@code passage.ready} 已斷言門、比較器、投影 COMPLETE 與「準備完成」是 FIRST_WRITE）：記憶體裡外裝甲 553 格都是合金預設狀態、夾層除了 (3,7,0) 的 336 格與門前通道
     * 98 格都是 AIR、(3,7,0) 是紅石塊（電路複製：重做的第一次寫入之後，從原艙複製 Controller 上方的電源，spec 3.1、9.4）、Controller 在；READY 之前的 checkpoint 已把重做的格存到磁碟
     * （取樣：兩片外裝甲、外框範圍才涵蓋的 chunk 的那一格外裝甲、夾層、門前通道、Controller）；磁碟上的 ledger 是 schema 3、COMPLETE、{@code Tier}=11。
     */
    private void redoneAsEleven() throws Exception {
        var world = fixture.universeWorld().orElseThrow();
        var alloy = ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        int armor = count(world, AdvancedZone.ARMOR, alloy::equals);
        int interlayer = (int) cells(AdvancedZone.INTERLAYER).stream().filter(pos -> !pos.equals(COPIED_POWER) && world.getBlockState(pos).isAir()).count();
        int passageAir = count(world, AdvancedZone.PASSAGE, BlockState::isAir);
        var copiedPower = world.getBlockState(COPIED_POWER);
        run.recordProof("zonesAtReady", Map.of("armorAlloy", armor, "interlayerAirExceptPower", interlayer, "passageAir", passageAir, "copiedPower", copiedPower.toString()));
        run.expect("armorAllAlloyAtReady", cells(AdvancedZone.ARMOR).size() == ARMOR_CELLS && armor == ARMOR_CELLS, () -> "外裝甲是合金的格數 " + armor + "／" + ARMOR_CELLS);
        run.expect("interlayerAllAirAtReady", cells(AdvancedZone.INTERLAYER).size() == INTERLAYER_CELLS && cells(AdvancedZone.INTERLAYER).contains(COPIED_POWER)
                && interlayer == INTERLAYER_CELLS - 1, () -> "夾層除了 (3,7,0) 是 AIR 的格數 " + interlayer + "／" + (INTERLAYER_CELLS - 1));
        run.expect("originPowerCopiedAtReady", copiedPower.isOf(Blocks.REDSTONE_BLOCK), () -> "U 的夾層 (3,7,0) 是 " + copiedPower + "（應是從原艙複製的紅石塊）");
        run.expect("passageAllAirAtReady", cells(AdvancedZone.PASSAGE).size() == PASSAGE_CELLS && passageAir == PASSAGE_CELLS,
                () -> "門前通道是 AIR 的格數 " + passageAir + "／" + PASSAGE_CELLS);
        run.expect("controllerPresentAtReady", world.getBlockState(FRAME.controllerPos()).isOf(ModBlocks.CHAMBER_CONTROLLER),
                () -> "U 的 Controller 位置是 " + world.getBlockState(FRAME.controllerPos()));
        var disk = diskSamples(world);
        run.recordProof("diskAtReady", disk);
        boolean armorOnDisk = List.of("writtenArmor", "unwrittenArmor", "backArmor").stream().allMatch(name -> ADAPTIVE_ALLOY.equals(disk.get(name)));
        boolean clearedOnDisk = List.of("interlayerBefore", "interlayerAfter", "passageNear", "passageFar").stream().allMatch(name -> AIR.equals(disk.get(name)));
        run.expect("checkpointedElevenBeforeReady", armorOnDisk && clearedOnDisk && M5CollapseFixture.controllerBlock(fixture.diskBlock(world, FRAME.controllerPos())),
                () -> "READY 時磁碟上：" + disk);
        // 電路複製 spec 3.9、D-7：第一次寫入那一段的 checkpoint 也存下了複製的格（磁碟上 (3,7,0) 是紅石塊，不是 crash phase 留下的金磚）。
        run.expect("copiedPowerCheckpointedBeforeReady", "minecraft:redstone_block".equals(disk.get("copiedPower")), () -> "READY 時磁碟上的 (3,7,0)：" + disk);
        expectElevenOnDisk("completeElevenOnDiskAtReady", run.data(), ProjectionLedger.Entry.Status.COMPLETE);
    }

    /** 停服之後（以 root 推得的 {@code world/data} 讀，不經已停止的 server）：磁碟上的 projection ledger 仍是 schema 3、COMPLETE、{@code Tier}=11。 */
    private void afterTheStop() {
        expectElevenOnDisk("completeElevenOnDiskAfterStop", run.worldData(), ProjectionLedger.Entry.Status.COMPLETE);
    }

    // ---- 共用 ----

    /** 高階艙 local (x, y, z) 的世界座標（test 自己的換算，{@link ChamberGameTestBuilder#advancedPos}，不讀 production 的 {@code ChamberTierGeometry}）。 */
    private static BlockPos cell(int x, int y, int z) {
        return ChamberGameTestBuilder.advancedPos(FRAME, x, y, z);
    }

    /** 某一區的全部格（{@link ChamberGameTestBuilder#advancedCells}，test 自己以 local 座標的手寫規則推得）。 */
    private static List<BlockPos> cells(AdvancedZone zone) {
        return ChamberGameTestBuilder.advancedCells(FRAME, zone);
    }

    private static int count(ServerWorld world, AdvancedZone zone, Predicate<BlockState> expected) {
        return (int) cells(zone).stream().filter(pos -> expected.test(world.getBlockState(pos))).count();
    }

    /** 記憶體裡這座艙在 U 的 projection entry（沒有時是 null）。 */
    private ProjectionLedger.Entry inMemory() {
        return CollapseAuthorities.get(run.server()).projection(fixture.chamber(), fixture.universe()).value().orElse(null);
    }

    /** {@code entry} 是這座艙在 U、這個位置與朝向、狀態 {@code status}、尺寸 11 的那一筆。 */
    private boolean isEleven(ProjectionLedger.Entry entry, ProjectionLedger.Entry.Status status) {
        return entry != null && entry.chamberUuid().equals(fixture.chamber()) && entry.universeId().equals(fixture.universe()) && entry.status() == status
                && entry.tier() == ChamberTier.ADVANCED && entry.controllerPos().equals(FRAME.controllerPos()) && entry.outwardFacing() == FRAME.outwardFacing();
    }

    /**
     * 斷言 {@code name}：{@code data} 裡的 projection ledger 檔是 schema 3，恰一筆、原始 NBT 帶 {@code Tier}=11，嚴格 decode 之後是 {@link #isEleven}（狀態 {@code status}）。
     * 讀到的內容記在 proof 的 {@code <name>Ledger}。
     */
    private void expectElevenOnDisk(String name, Path data, ProjectionLedger.Entry.Status status) {
        var seen = new String[] {"（沒有讀到）"};
        run.expect(name, () -> {
            var file = data.resolve(ProjectionLedger.FILE_NAME);
            if (!Files.exists(file)) {
                seen[0] = "ABSENT";
                return false;
            }
            var root = NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes());
            int schema = root.getInt("SchemaVersion");
            var raw = root.getList("Entries", NbtElement.COMPOUND_TYPE);
            int rawTier = raw.size() == 1 && raw.getCompound(0).contains("Tier", NbtElement.INT_TYPE) ? raw.getCompound(0).getInt("Tier") : -1;
            var entries = CollapseLedgerTestAccess.projections(root);
            seen[0] = "SchemaVersion=" + schema + " Tier=" + rawTier + " " + entries;
            return schema == 3 && rawTier == 11 && entries.size() == 1 && isEleven(entries.getFirst(), status);
        }, () -> "磁碟上的 projection ledger：" + seen[0]);
        run.recordProof(name + "Ledger", seen[0]);
    }

    /** 磁碟上（raw MCA）取樣格的方塊名：兩片外裝甲、外框範圍才涵蓋的 chunk 的外裝甲、夾層（寫在 Controller 之前與之後）、門前通道（z=−1、−2）、門前通道外側的封口。 */
    private Map<String, String> diskSamples(ServerWorld world) throws Exception {
        var result = new LinkedHashMap<String, String>();
        result.put("writtenArmor", fixture.diskBlock(world, WRITTEN_ARMOR).name());
        result.put("unwrittenArmor", fixture.diskBlock(world, UNWRITTEN_ARMOR).name());
        result.put("backArmor", fixture.diskBlock(world, BACK_ARMOR).name());
        result.put("interlayerBefore", fixture.diskBlock(world, INTERLAYER_BEFORE).name());
        result.put("interlayerAfter", fixture.diskBlock(world, INTERLAYER_AFTER).name());
        result.put("passageNear", fixture.diskBlock(world, PASSAGE_NEAR).name());
        result.put("passageFar", fixture.diskBlock(world, PASSAGE_FAR).name());
        result.put("frontSeal", fixture.diskBlock(world, cell(3, 3, -3)).name());
        // 電路複製 D-7：夾層 (3,7,0)（重做之後是從原艙複製的紅石塊；開服時是 crash phase 放的金磚）。
        result.put("copiedPower", fixture.diskBlock(world, COPIED_POWER).name());
        return result;
    }

    /** 磁碟上是寫到一半的投影：Controller 之前那一片外裝甲是合金，之後的兩格不是。 */
    private static boolean halfWritten(Map<String, String> disk) {
        return ADAPTIVE_ALLOY.equals(disk.get("writtenArmor")) && !ADAPTIVE_ALLOY.equals(disk.get("unwrittenArmor")) && !ADAPTIVE_ALLOY.equals(disk.get("backArmor"));
    }

    /** 磁碟上夾層與門前通道的取樣都是金磚，封口是石頭。 */
    private static boolean goldInPlace(Map<String, String> disk) {
        return List.of("interlayerBefore", "interlayerAfter", "passageNear", "passageFar").stream().allMatch(name -> GOLD_BLOCK.equals(disk.get(name)))
                && "minecraft:stone".equals(disk.get("frontSeal"));
    }
}
