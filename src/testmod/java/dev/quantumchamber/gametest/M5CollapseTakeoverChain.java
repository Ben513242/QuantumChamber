package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M5CollapseFixture.FRAME;
import static dev.quantumchamber.gametest.M5CollapseFixture.local;

import com.google.gson.JsonObject;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberPowerCoordinator;
import dev.quantumchamber.chamber.ChamberPowerState;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberState;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.CollapseLedgerTestAccess;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.gametest.M5CollapseRun.HaltAt;
import dev.quantumchamber.gametest.M5CollapseRun.Phase;
import dev.quantumchamber.gametest.M5CollapseRun.Step;
import dev.quantumchamber.gametest.M5TestHooks.CrashWindow;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.util.math.ChunkPos;
import org.apache.logging.log4j.Level;

/**
 * 僅 testmod（M9 T14，spec V17、第 9 節「接管寫入已確認，修復與 checkpoint 之前，當機或停服」）：原地重建的新艙接管舊外殼之後重啟。phase 表在 {@code M9TakeoverRecoveryProbe}
 * （另立的清單，使用者第 34 題「另立清單，既有 69 項與 W10 都不動」），不在 {@code M5CollapseRecoveryProbe.PHASES}。
 * <ul>
 * <li>{@link #crash}（{@code takeover-crash}，halt）：fresh 世界蓋原艙 X、一位參與者 → X 的 DORMANT NEW 收據、參與者由艙外進入 → 塌縮到 PASSAGE_READY（U 的投影 (X,U) COMPLETE）→
 *     拿掉 Controller 上方的紅石塊，通道以 (d) 來源艙沒有供電結束 → 參與者移到艙外 → 斷電協調到 OFF、以創造模式拆除的正式入口 {@code dismantleOrigin} 拆掉 X（registry 移除 X）→
 *     同一位置、同一朝向放回 Controller 與紅石塊，協調器登記新艙 Y → Y 選 EXISTING U 的 DORMANT 收據、原生存檔 → 裝上 crash 點 → 參與者由艙外進入 → Y 的 PREPARE 接管 U 的舊外殼
 *     （checked 寫入，(X,U) SUPERSEDED、(Y,U) COMPLETE）→ 修復之後、原生存檔 checkpoint 開始之前（{@link CrashWindow#DESTINATION_CHECKPOINT}；chain 自己的條件是記憶體裡的 ledger
 *     已是接管後的內容，所以 X 那一趟的 checkpoint 不會誤觸）halt，不存檔。不新增 crash 窗口、不改 {@code M5CollapseWindows} 的表。</li>
 * <li>{@link #restart}（{@code takeover-restart}，stop）：開服時 projection ledger 是 schema 2、(X,U) SUPERSEDED（SupersededBy＝Y）、(Y,U) COMPLETE；保護索引建立時 SUPERSEDED 不入索引
 *     （這個位置唯一的紀錄是 Y，U 的外殼格受保護）；Y 的列仍是 COLLAPSING → 參與者 JOIN 在艙外 → RESOLVE → 進入艙內 → PREPARE 到 PASSAGE_READY：U 的外殼逐格等於 spec 文末修訂 R-3 的表、
 *     門格 {@code panel} 等於公式、Controller 在 → 跨越 → (b) 終局。Y 的列從來不是 SEALED；{@code quantumchamber} logger 由 {@code onInitialize} 起到停服存檔之後都沒有 ERROR
 *     （不含以 class 命名的其他 logger）；停服存檔之後磁碟上的 ledger 仍是接管後的兩筆。重啟之後的準備走修復（「準備完成」記的是 REPAIR）、沒有再接管；不斷言修復寫入的格數與 checkpoint
 *     次數（spec V17：開服之後協調器的投影分支可能先補好外殼，修復寫 0 格、不 checkpoint，兩者都合規；修復格數記在 proof）。</li>
 * </ul>
 */
final class M5CollapseTakeoverChain extends M5CollapseRestartChains {
    static final String CRASH = "takeover-crash";
    static final String RESTART = "takeover-restart";
    /** crash phase 記在 proof（halt receipt）的鍵：被接管的舊艙 X 與原地重建的新艙 Y（restart 以它讀回 X）。 */
    static final String TAKEOVER_PROOF = "takeover";

    /** 被接管的舊艙 X 與原地重建的新艙 Y 的 chamber UUID（crash 在註冊時記下，restart 由 halt receipt 讀回）。 */
    private UUID old, rebuilt;
    /** crash：Y 的收據已寫入（之前沒有 crash 前的 catalog 筆數，不做 {@code passage.invariants}）。 */
    private boolean receiptWritten;
    /** restart：PASSAGE_READY 之後已等的 tick 數（{@link #readyWithTheTakenOverShell}；只有一個 ready 段）。 */
    private int readyTicks = -1;

    M5CollapseTakeoverChain(M5CollapseRun run) {
        super(run);
    }

    // ---- crash ----

    /** {@code takeover-crash}（見類別說明）。 */
    Phase crash() {
        var steps = new ArrayList<Step>();
        steps.add(new Step("build", 1, () -> { fixture.buildOrigin(1); return true; }));
        steps.add(new Step("registered", 200, () -> {
            if (!fixture.registered()) return false;
            old = fixture.chamber();
            return true;
        }));
        steps.add(new Step("firstReceipt", 1, () -> { fixture.putReceipt(fixture.dormantNewReceipt()); return true; }));
        steps.add(new Step("firstEnter", 1, () -> { fixture.moveInside(); return true; }));
        steps.add(new Step("firstCommitted", 40, fixture::committed));
        steps.add(new Step("firstReady", 600, this::firstPassageReady));
        steps.add(new Step("endedByPowerLoss", 60, this::endedByPowerLoss));
        steps.add(new Step("dismantled", 200, this::dismantled));
        steps.add(new Step("rebuild", 1, () -> { rebuild(); return true; }));
        steps.add(new Step("rebuiltRegistered", 200, this::rebuiltRegistered));
        steps.add(new Step("existingReceipt", 1, () -> {
            fixture.writeCrashReceipt(fixture.existingReceiptForTheUniverse());
            receiptWritten = true;
            run.recordProof(TAKEOVER_PROOF, Map.of("old", old.toString(), "rebuilt", rebuilt.toString(), "universeId", fixture.universe().value().toString()));
            armTakeoverCheckpoint();
            return true;
        }));
        steps.add(enter());
        steps.add(new Step("committed", 40, fixture::committed));
        steps.add(new Step("halt", 600, () -> false));
        return Phase.halt(steps).started(fixture::requireFreshWorld).everyTick(() -> {
            if (receiptWritten) passage.invariants(null);
        });
    }

    /** X 那一段到 PASSAGE_READY：U 的投影 (X,U) COMPLETE；之後拿掉 Controller 上方的紅石塊（斷電）。 */
    private boolean firstPassageReady() throws Exception {
        var record = run.journal().flushedRecords().get(fixture.sid());
        if (record == null || record.state() != SessionState.PASSAGE_READY) return false;
        run.expect("firstProjectionComplete", () -> M5CollapseDiskEvidence.projections(run.data()).equals(List.of(fixture.projection())),
                () -> "projection ledger=" + fixture.projectionsOrError());
        run.source().setBlockState(FRAME.controllerPos().up(), Blocks.AIR.getDefaultState(), 3);
        return true;
    }

    /** X 的通道以 (d) 來源艙沒有供電結束（record 已移除）之後，參與者移到艙外；不恢復供電（X 之後要拆除）。 */
    private boolean endedByPowerLoss() {
        var sid = fixture.sid();
        if (run.journal().flushedRecords().containsKey(sid) || run.journal().records().containsKey(sid)) return false;
        run.expect("firstPassageEndedByPowerLoss", run.capture().matching(Level.INFO, "量子通道已結束", "(d) 來源艙沒有供電", sid.toString()).size() == 1,
                () -> "沒有恰一則 (d) 來源艙沒有供電的結束 INFO");
        fixture.moveOutside();
        return true;
    }

    /**
     * 斷電協調到 OFF（每個 tick 刷新一次 Controller）之後，以創造模式拆除的正式入口（{@code dismantleOrigin}＋授權內移除 Controller，比照 {@code M9TakeoverFixture.dismantle}）拆掉 X：
     * registry 不再有 X、Controller 位置是空氣。原艙的外殼與門留在原地。
     */
    private boolean dismantled() {
        var world = run.source();
        var pos = FRAME.controllerPos();
        var registry = ChamberRegistryState.get(run.server()).registry();
        ChamberControllerBlock.refreshState(world, pos);
        var record = registry.records().get(old);
        if (record == null || record.powerState() != ChamberPowerState.OFF) return false;
        boolean removed = new ChamberLifecycleService(registry).dismantleOrigin(M4CandidateTestAccess.origin(old, pos),
                () -> ChamberProtectionService.get().authorizedMutation(world, pos, () -> world.removeBlock(pos, false)));
        run.expect("oldDismantled", removed && !registry.records().containsKey(old) && world.getBlockState(pos).isAir(),
                () -> "拆除 X：removed=" + removed + " record=" + registry.records().get(old) + " block=" + world.getBlockState(pos));
        return true;
    }

    /** 同一位置、同一朝向放回 Controller（{@code FRAME} 朝北）與上方的紅石塊，刷新一次（比照 {@code M7SealReleaseGameTests.rebuild}）。 */
    private void rebuild() {
        var world = run.source();
        var pos = FRAME.controllerPos();
        run.expect("controllerPlacedBack", world.setBlockState(pos, ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, FRAME.outwardFacing()), 3),
                () -> "原地放回 Controller：block=" + world.getBlockState(pos));
        world.setBlockState(pos.up(), Blocks.REDSTONE_BLOCK.getDefaultState(), 3);
        new ChamberPowerCoordinator().refresh(world, pos);
    }

    /** 協調器登記了新艙 Y（新的 UUID，不是 X），IDLE。 */
    private boolean rebuiltRegistered() {
        if (!fixture.registered()) return false;
        rebuilt = fixture.chamber();
        run.expect("rebuiltIsANewChamber", rebuilt != null && !rebuilt.equals(old) && ChamberRegistryState.get(run.server()).registry().records().containsKey(rebuilt),
                () -> "原地重建沒有登記成新的艙：Y=" + rebuilt + " X=" + old);
        return true;
    }

    /**
     * crash 點：{@link CrashWindow#DESTINATION_CHECKPOINT}（{@code ChunkSaveCheckpoint.save} 開始之前，任何世界），條件是這次要存的 chunks 有 U 的，而且記憶體裡的 ledger 已是接管後的內容
     * （{@link #takenOverInMemory}）。halt 的時點是窗口成立的那一刻（不存檔）；halt 之前的取證見 {@link #atTheCheckpoint}。
     */
    private void armTakeoverCheckpoint() {
        run.armCrash(CrashWindow.DESTINATION_CHECKPOINT, HaltAt.WINDOW,
                detail -> detail instanceof M5TestHooks.ChunkCheckpoint checkpoint && checkpoint.relevant().keySet().stream().anyMatch(fixture::isUniverse) && takenOverInMemory(),
                detail -> detail instanceof M5TestHooks.ChunkCheckpoint checkpoint
                        ? "接管之後的 checkpoint：" + checkpoint.relevant().entrySet().stream().map(entry -> entry.getKey().getRegistryKey().getValue() + "=" + entry.getValue().size() + " chunks").toList()
                        : String.valueOf(detail),
                evidence -> evidence.put("takenOverInMemory", takenOverInMemory()),
                this::atTheCheckpoint);
    }

    /** 記憶體裡的 projection ledger：(X,U) SUPERSEDED、SupersededBy＝Y，(Y,U) COMPLETE。 */
    private boolean takenOverInMemory() {
        var authorities = CollapseAuthorities.get(run.server());
        var x = authorities.projection(old, fixture.universe()).value().orElse(null);
        var y = authorities.projection(rebuilt, fixture.universe()).value().orElse(null);
        return x != null && x.status() == ProjectionLedger.Entry.Status.SUPERSEDED && x.supersededBy().equals(Optional.of(rebuilt))
                && y != null && y.status() == ProjectionLedger.Entry.Status.COMPLETE;
    }

    /**
     * halt 之前的取證（接管寫入已 checked 確認、修復的 checkpoint 之前）：磁碟上的 projection ledger 已是接管後的內容（{@link #expectTakenOverOnDisk}），磁碟上的 journal 裡 Y 的列仍是
     * COLLAPSING，接管的 INFO 恰一則，registry 沒有 X、有 Y。
     */
    private void atTheCheckpoint(Object detail, Map<String, Object> evidence) throws Exception {
        var world = fixture.universeWorld().orElseThrow();
        evidence.put("checkpointChunks", ((M5TestHooks.ChunkCheckpoint) detail).relevant().get(world).stream().map(ChunkPos::toString).sorted().toList());
        expectTakenOverOnDisk("takenOverOnDiskAtHalt");
        var onDisk = M5CollapseDiskEvidence.journalRecord(run.server(), run.data(), fixture.sid()).map(record -> record.state().name()).orElse("ABSENT");
        evidence.put("journalStateOnDisk", onDisk);
        run.expect("collapsingOnDiskAtHalt", "COLLAPSING".equals(onDisk), () -> "磁碟上 Y 的列是 " + onDisk);
        int infos = M9TakeoverFixture.takeoverInfos(run.capture(), fixture.sid());
        run.expect("oneTakeoverInfoAtHalt", infos == 1, () -> "接管的 INFO 有 " + infos + " 則");
        var registry = ChamberRegistryState.get(run.server()).registry();
        run.expect("registryAtHalt", !registry.records().containsKey(old) && registry.records().containsKey(rebuilt), () -> "registry=" + registry.records().keySet());
    }

    // ---- restart ----

    /**
     * {@code takeover-restart}（見類別說明）。每個 tick：{@code passage.invariants}，以及 Y 的列從來不是 SEALED。停服之後（{@link #afterTheStop}；T14 修正輪 1，規格 M-3＝品質 M-3）
     * 再核一次 ERROR 與磁碟上的 ledger。
     */
    Phase restart() {
        var steps = new ArrayList<Step>();
        steps.add(joinOutside());
        steps.add(passage.resolve());
        steps.add(new Step("ready", 600, this::readyWithTheTakenOverShell));
        steps.addAll(passage.cross(M5CollapseFixture.EVERYONE));
        steps.add(new Step("ended", 40, this::ended));
        return Phase.stop(steps).started(this::startedAfterTheTakeover).everyTick(() -> {
            passage.invariants(null);
            var record = run.journal().flushedRecords().get(fixture.sid());
            run.expect("neverSealed", record == null || record.state() != SessionState.SEALED, () -> "Y 的列進入 SEALED：" + record.collapse().sealedReason());
        }).afterStop(this::afterTheStop);
    }

    /**
     * 停服之後（{@code SERVER_STOPPED}，runner 寫 {@code final.json} 之前；{@code startupLog} 在這之後才關）：{@code quantumchamber} logger 由 {@code onInitialize} 起、含停服與最後一次存檔，
     * 都沒有 ERROR（{@code noErrorThroughStop}）；停服存檔之後磁碟上的 projection ledger 仍是接管後的兩筆（{@code takenOverOnDiskAfterStop}；以 root 推得的 {@code world/data} 讀，不經
     * 已停止的 server）。
     */
    private void afterTheStop() throws Exception {
        var errors = run.startupLog().matching(Level.ERROR).stream().map(LogCapture.Entry::message).toList();
        run.expect("noErrorThroughStop", errors.isEmpty(), () -> "停服前後的 ERROR：" + errors);
        expectTakenOverOnDisk("takenOverOnDiskAfterStop", run.worldData());
    }

    /**
     * 開服時：讀回 crash phase 的 halt receipt 與收據（{@code readCrashReceipt}：Y 的 session、UniverseId、參與者），由 halt receipt 讀回 X；之後斷言 spec V17 phase 2 的開服狀態：
     * 磁碟上與記憶體裡的 projection ledger 是接管後的內容；保護索引建立時 SUPERSEDED 不入索引（建立的 INFO 記 SUPERSEDED 1 筆，這個位置唯一的紀錄是 Y），U 的 Controller、外殼與門受保護、
     * interior 不受；Y 的列仍是 COLLAPSING、Destination 是 U；registry 沒有 X。
     */
    private void startedAfterTheTakeover() throws Exception {
        var halt = fixture.readCrashReceipt(CRASH, CrashWindow.DESTINATION_CHECKPOINT);
        JsonObject noted = halt.getAsJsonObject(TAKEOVER_PROOF);
        old = UUID.fromString(M5CollapseRun.text(noted, "old"));
        rebuilt = UUID.fromString(M5CollapseRun.text(noted, "rebuilt"));
        run.expect("rebuiltIsTheReceiptChamber", rebuilt.equals(fixture.chamber()) && !old.equals(rebuilt)
                && fixture.universe().value().toString().equals(M5CollapseRun.text(noted, "universeId")), () -> "halt receipt 的 X／Y 與收據不符：" + noted);
        expectTakenOverOnDisk("takenOverOnDiskAtStart");
        run.expect("takenOverInMemoryAtStart", takenOverInMemory(), () -> "記憶體裡的 projection ledger 不是接管後的內容");
        var built = run.startupLog().matching(Level.INFO, "M5 投影保護索引已建立").stream().map(LogCapture.Entry::message).toList();
        run.expect("indexBuiltWithoutSuperseded", built.size() == 1 && built.getFirst().contains("SUPERSEDED 1 筆"), () -> "建立索引的 INFO：" + built);
        var world = fixture.universeWorld().orElseThrow(() -> new AssertionError("bootstrapMaterialized：開服 bootstrap 沒有物化 U"));
        var owner = M9TakeoverFixture.uniqueSite(run.server(), world, FRAME.controllerPos());
        run.expect("uniqueSiteIsTheRebuilt", owner.filter(entry -> entry.chamberUuid().equals(rebuilt) && entry.status() == ProjectionLedger.Entry.Status.COMPLETE).isPresent(),
                () -> "這個位置的唯一紀錄=" + owner);
        var protection = ChamberProtectionService.get();
        run.expect("shellProtectedAtStart", !protection.mayMutate(world, FRAME.controllerPos()) && !protection.mayMutate(world, local(0, 0, 0))
                && !protection.mayMutate(world, local(3, 3, 0)) && !protection.mayMutate(world, local(6, 3, 3)) && protection.mayMutate(world, local(3, 3, 3)),
                () -> "U 的 Controller、外殼、門應受保護，interior 不應受保護");
        var record = run.journal().flushedRecords().get(fixture.sid());
        run.expect("collapsingAtStart", collapsing(record) && M5CollapseFixture.destination(record).equals(Optional.of(fixture.universe())),
                () -> "state=" + M5GameTestSupport.state(run.journal(), fixture.sid()));
        run.expect("oldNotRegisteredAtStart", !ChamberRegistryState.get(run.server()).registry().records().containsKey(old), () -> "registry 仍有 X");
        run.recordProof("startedDisk", M5CollapseDiskEvidence.summary(run.server(), run.saveRoot(), fixture.sid()));
    }

    /**
     * PASSAGE_READY 之後最多再等 5 個 tick（門與 Controller 的刷新落地），斷言：還沒有人跨過、門 passable、比較器 15；projection ledger 仍是接管後的內容；U 的外殼逐格等於 R-3 的表
     * （{@code shellMismatches} 為空、裝飾格恰為那 58 格）、門格 {@code panel} 等於公式、Controller 在。T14 修正輪 1（規格 M-2）：重啟之後的準備走修復（{@code repairAtRestart}：「準備完成」
     * 記的是 REPAIR，格數不拘）、沒有再接管（{@code noTakeoverAtRestart}：接管的 INFO 0 則）；只看路徑。修復寫入的格數只記在 proof（{@code repairWrittenAtRestart}）。之後全員站到中線內側。
     */
    private boolean readyWithTheTakenOverShell() throws Exception {
        var record = run.journal().flushedRecords().get(fixture.sid());
        if (record == null || record.state() != SessionState.PASSAGE_READY) return false;
        readyTicks++;
        boolean door = M5CollapseDoors.is(run, M5CollapseWindows.OriginDoorState.PASSABLE_MEMBRANE), comparator = fixture.controllerSignal(ChamberState.PASSAGE, 15);
        if (!(door && comparator) && readyTicks < 5) return false;
        run.expect("noOneCrossedYet", record.collapse().crossed().isEmpty(), () -> "Crossed=" + record.collapse().crossed());
        run.expect("doorPassable", door, () -> "PASSAGE_READY 之後門不是 passable 量子膜");
        run.expect("comparatorFifteen", comparator, () -> "PASSAGE_READY 之後 Controller 不是 PASSAGE／比較器 15");
        expectTakenOverOnDisk("takenOverOnDiskAtReady");
        var world = fixture.universeWorld().orElseThrow();
        var shell = M5GameTestSupport.shellMismatches(world, FRAME);
        run.expect("shellFollowsTheTable", shell.isEmpty() && M5GameTestSupport.decorationCells(world, FRAME).equals(M5GameTestSupport.expectedDecorationCells(FRAME)),
                () -> "U 的外殼與 R-3 的表不同：" + shell);
        var panels = M5GameTestSupport.panelMismatches(world, FRAME);
        run.expect("panelsFollowTheFormula", panels.isEmpty(), () -> "U 的門板：" + panels);
        run.expect("controllerPresent", M9TakeoverFixture.controllerPresent(world, FRAME), () -> "U 的 Controller 位置是 " + world.getBlockState(FRAME.controllerPos()));
        int repaired = M9TakeoverFixture.repairWritten(run.capture(), fixture.sid()), takeovers = M9TakeoverFixture.takeoverInfos(run.capture(), fixture.sid());
        run.expect("repairAtRestart", M9TakeoverFixture.wentRepair(run.capture(), fixture.sid()), () -> "重啟之後的準備不是修復：「準備完成」="
                + M5UniverseSupport.prepared(run.capture(), fixture.sid()).stream().map(LogCapture.Entry::message).toList());
        run.expect("noTakeoverAtRestart", takeovers == 0, () -> "重啟之後又接管了 " + takeovers + " 次");
        run.recordProof("repairWrittenAtRestart", repaired);
        run.recordProof("takeoverInfosAtRestart", takeovers);
        for (var id : fixture.participants()) passage.standInDoorway(id, 0.7);
        return true;
    }

    /**
     * (b) 全員都已跨過的終局（record 已不在、「(b) 全員都已跨過」的 INFO 一則、原艙門一般開門），之後 spec §12 的終局（catalog 不變、allocation 恰一筆、discovery 恰一筆 U、ACTIVE world、
     * 參與者在 U），但 projection ledger 是接管後的兩筆（不是 {@code M5CollapsePassage.End} 預期的一筆，所以這裡另寫）；{@code noError}：{@code quantumchamber} logger 由
     * {@code onInitialize} 起到這個 step 為止沒有任何 ERROR（不含以 class 命名的其他 logger）。停服與最後一次存檔的 ERROR 由 {@link #afterTheStop} 另核。
     */
    private boolean ended() throws Exception {
        var sid = fixture.sid();
        if (run.journal().flushedRecords().containsKey(sid) || run.journal().records().containsKey(sid)) return false;
        run.expect("endedByEveryoneCrossing", run.capture().matching(Level.INFO, "量子通道已結束", "(b) 全員都已跨過", sid.toString()).size() == 1,
                () -> "沒有恰一則 (b) 的結束 INFO");
        run.expect("plainOpenAfterTheEnd", M5CollapseDoors.plainOpen(run), () -> "終局之後原艙門不是一般開門");
        fixture.expectCatalog("catalogUnchanged");
        var catalog = UniverseRegistryState.get(run.server()).flushedRecords();
        run.expect("catalogOnDisk", M5CollapseDiskEvidence.catalog(run.data()).keySet().equals(catalog.keySet()), () -> "磁碟上的 catalog 與 flushed 不同");
        fixture.expectOneAllocation();
        var discovery = M5CollapseDiskEvidence.discovery(run.saveRoot());
        run.expect("onlyTheDestinationDiscovered", discovery.size() == 1 && discovery.getFirst().universeId().equals(fixture.universe()) && discovery.getFirst().gameplayEligible(),
                () -> "discovery=" + discovery);
        expectTakenOverOnDisk("takenOverOnDiskAtTheEnd");
        var world = fixture.universeWorld();
        run.expect("activeUniverseWorld", world.isPresent(), () -> "U 不是 ACTIVE");
        for (var id : fixture.participants()) {
            var player = fixture.player(id);
            run.expect("participantInTheUniverse", player.getServerWorld() == world.orElseThrow(), () -> "參與者在 " + player.getServerWorld().getRegistryKey().getValue());
        }
        var errors = run.startupLog().matching(Level.ERROR).stream().map(LogCapture.Entry::message).toList();
        run.expect("noError", errors.isEmpty(), () -> "ERROR：" + errors);
        run.recordProof("finalDisk", M5CollapseDiskEvidence.summary(run.server(), run.saveRoot(), sid));
        return true;
    }

    // ---- 共用 ----

    /**
     * 斷言 {@code name}：磁碟上的 projection ledger（嚴格 decode）是 schema 2，恰為 (X,U) SUPERSEDED（SupersededBy＝Y）與 (Y,U) COMPLETE 兩筆，同一位置（這座艙的 Controller 位置與朝向）。
     * 兩筆記在 proof 的 {@code <name>Entries}。讀這個 server 的 {@code world/data}（{@link M5CollapseRun#data}）。
     */
    private void expectTakenOverOnDisk(String name) throws Exception {
        expectTakenOverOnDisk(name, run.data());
    }

    /** 同上，{@code world/data} 由呼叫端給（停服之後以 {@link M5CollapseRun#worldData} 讀，不經已停止的 server）。 */
    private void expectTakenOverOnDisk(String name, java.nio.file.Path data) throws Exception {
        var file = data.resolve(ProjectionLedger.FILE_NAME);
        var root = Files.exists(file) ? NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes()) : null;
        int schema = root == null ? -1 : root.getInt("SchemaVersion");
        var entries = root == null ? List.<ProjectionLedger.Entry>of() : CollapseLedgerTestAccess.projections(root);
        var described = new LinkedHashMap<String, String>();
        for (var entry : entries) described.put(entry.chamberUuid().toString(), entry.status() + entry.supersededBy().map(by -> "→" + by).orElse(""));
        run.recordProof(name + "Entries", described);
        var x = entries.stream().filter(entry -> entry.chamberUuid().equals(old)).toList();
        var y = entries.stream().filter(entry -> entry.chamberUuid().equals(rebuilt)).toList();
        boolean holds = schema == 2 && entries.size() == 2 && x.size() == 1 && y.size() == 1
                && x.getFirst().status() == ProjectionLedger.Entry.Status.SUPERSEDED && x.getFirst().supersededBy().equals(Optional.of(rebuilt))
                && y.getFirst().status() == ProjectionLedger.Entry.Status.COMPLETE && entries.stream().allMatch(entry -> entry.universeId().equals(fixture.universe())
                        && entry.controllerPos().equals(FRAME.controllerPos()) && entry.outwardFacing() == FRAME.outwardFacing());
        run.expect(name, holds, () -> "磁碟上的 projection ledger：SchemaVersion=" + schema + " " + described);
    }
}
