package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M5GameTestSupport.at;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberPowerCoordinator;
import dev.quantumchamber.chamber.ChamberPowerState;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.collapse.SealedReason;
import dev.quantumchamber.gametest.M5GameTestSupport.DormantOrigin;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.server.MinecraftServer;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.WorldSavePath;
import org.apache.logging.log4j.Level;

/**
 * M7 T4A（spec v1.6 D、V15）：永久封存的最小解除路徑。艙的每一列都是已 checked 的永久原因 SEALED 時，原艙停用而且實際斷電，供電協調把 power state 設為 OFF
 * （比較器 0）並照既有流程核對，之後可沿既有拆除路徑移除 Controller；封存列與各 ledger 都不改寫。
 */
public final class M7SealReleaseGameTests implements FabricGameTest {
    private static SuperpositionSessionManager gate() { return (SuperpositionSessionManager) ChamberSessions.gateway(); }

    /**
     * 舊列永久封存（EXISTING_INELIGIBLE）：停用、斷電 → OFF、比較器 0、艙體可寫 → 原生 setter 移除 Controller、registry 不再有這座艙；封存列在 current、flushed 與磁碟上
     * 都不變，projection／allocation／discovery ledger 與 HOME 收據目錄不變；封存列仍標記這個 UUID busy。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_seal_release_dismantle", tickLimit = 600)
    public void permanent_sealed_origin_dismantles_after_disable_and_power_off(TestContext context) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = DormantOrigin.open(context, hooks);
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var frame = origin.frame;
        origin.whenRegistered((registered, chamber) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var registry = ChamberRegistryState.get(server).registry();
            SessionRecoveryRecord sealed = M5GameTestSupport.sealedFixture(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()),
                    Map.of(UUID.randomUUID(), true), SealedReason.EXISTING_INELIGIBLE, origin.owned);
            var sid = sealed.sessionUuid();
            var before = Evidence.of(server, sid);
            witness.put("diskRowPresent", !before.row().equals(Evidence.ABSENT));
            context.assertTrue(new ChamberLifecycleService(registry).setEnabled(chamber, false), "管理員停用原艙");
            context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
            at(context, registered + 3, hooks, () -> {
                var record = registry.records().get(chamber);
                var power = record == null ? "ABSENT" : record.powerState().name();
                int comparator = M7RearmGameTests.comparator(world, frame);
                boolean writable = ChamberProtectionService.get().mayMutate(world, frame.controllerPos().down(3));
                if (record == null || record.powerState() != ChamberPowerState.OFF || comparator != 0 || !writable) {
                    // 訊息先組好再收尾：收尾會以終局 API 移除封存列。
                    var row = journal.flushedRecords().get(sid);
                    var failure = new GameTestException("PERMANENT_SEAL_NOT_RELEASED：永久封存的原艙停用並斷電之後仍受保護：power=" + power + " comparator=" + comparator
                            + " 可寫=" + writable + " 封存列=" + (row == null ? "ABSENT" : row.state() + "/" + row.collapse().sealedReason()));
                    hooks.releaseAfter(failure);
                    throw failure;
                }
                witness.put("dismantledByTheNativeSetter", world.setBlockState(frame.controllerPos(), Blocks.AIR.getDefaultState())
                        && !world.getBlockState(frame.controllerPos()).isOf(ModBlocks.CHAMBER_CONTROLLER));
                witness.put("registryForgotTheChamber", !registry.records().containsKey(chamber));
                witness.put("sealedRowUnchangedInMemory", sealed.equals(journal.flushedRecords().get(sid)) && sealed.equals(journal.records().get(sid)));
                var after = Evidence.of(server, sid);
                witness.put("sealedRowAndLedgersUnchangedOnDisk", before.equals(after));
                witness.put("uuidStillBusy", gate().globalChamberBusy(server, chamber));
                hooks.release();
                context.assertTrue(!witness.containsValue(false), "永久封存停用斷電後可拆：" + witness + " before=" + before + " after=" + after);
                context.complete();
            });
        });
    }

    /**
     * spec v1.6 D、V15：永久封存（AUTHORITY_CORRUPT）的艙只在停用而且斷電時解除。啟用中斷電、停用但仍供電都維持保護（power state RETURNING、比較器 11、艙體不可寫、
     * 原生 setter 拆不掉 Controller）；停用而且斷電才 OFF。之後重新供電、或重新啟用，都回到既有保護。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_seal_release_protected", tickLimit = 600)
    public void permanent_sealed_stays_protected_while_enabled_or_powered(TestContext context) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = DormantOrigin.open(context, hooks);
        var world = context.getWorld(); var server = world.getServer();
        var frame = origin.frame;
        origin.whenRegistered((registered, chamber) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var registry = ChamberRegistryState.get(server).registry();
            var lifecycle = new ChamberLifecycleService(registry);
            M5GameTestSupport.sealedFixture(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()), Map.of(UUID.randomUUID(), true),
                    SealedReason.AUTHORITY_CORRUPT, origin.owned);
            // 啟用中斷電。
            context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
            at(context, registered + 3, hooks, () -> {
                protectedNow(world, frame, chamber, "enabledLow", witness);
                // 恢復供電之後停用（停用但仍供電）。
                context.setBlockState(DormantOrigin.POWER, Blocks.REDSTONE_BLOCK);
                context.assertTrue(lifecycle.setEnabled(chamber, false), "管理員停用原艙");
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                at(context, registered + 6, hooks, () -> {
                    protectedNow(world, frame, chamber, "disabledPowered", witness);
                    // 停用而且斷電：解除。
                    context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
                    at(context, registered + 9, hooks, () -> {
                        witness.put("disabledLowReleased", power(registry, chamber) == ChamberPowerState.OFF && M7RearmGameTests.comparator(world, frame) == 0
                                && ChamberProtectionService.get().mayMutate(world, frame.controllerPos().down(3)));
                        // 重新供電：回到保護。
                        context.setBlockState(DormantOrigin.POWER, Blocks.REDSTONE_BLOCK);
                        at(context, registered + 12, hooks, () -> {
                            protectedNow(world, frame, chamber, "repoweredProtected", witness);
                            // 再斷電解除一次，之後重新啟用：回到保護。
                            context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
                            at(context, registered + 15, hooks, () -> {
                                witness.put("releasedAgain", power(registry, chamber) == ChamberPowerState.OFF);
                                context.assertTrue(lifecycle.setEnabled(chamber, true), "重新啟用原艙");
                                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                                protectedNow(world, frame, chamber, "reenabledProtected", witness);
                                hooks.release();
                                context.assertTrue(!witness.containsValue(false), "永久封存在啟用或供電時仍受保護：" + witness);
                                context.complete();
                            });
                        });
                    });
                });
            });
        });
    }

    /**
     * spec v1.6 D、V15：可重試的 SEALED（PROJECTION_FAILED）與未 checked 的永久封存（COLLAPSING→SEALED(EXISTING_INELIGIBLE) 的 roll-forward 寫出失敗、尚未確認）
     * 在停用而且斷電時都不解除（RETURNING、比較器 11、艙體不可寫）。故障解除、recovery 的重試確認寫出之後，同一列才解除（OFF）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_seal_release_unchecked", tickLimit = 1500)
    public void retryable_or_unchecked_seal_never_released(TestContext context) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = DormantOrigin.open(context, hooks);
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var frame = origin.frame;
        origin.whenRegistered((registered, chamber) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var registry = ChamberRegistryState.get(server).registry();
            var lifecycle = new ChamberLifecycleService(registry);
            var authority = M4CandidateTestAccess.origin(chamber, frame.controllerPos());
            // 1. 可重試的 SEALED：停用而且斷電也不解除。
            var retryable = M5GameTestSupport.sealedFixture(server, authority, Map.of(UUID.randomUUID(), true), SealedReason.PROJECTION_FAILED, origin.owned);
            context.assertTrue(lifecycle.setEnabled(chamber, false), "管理員停用原艙");
            context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
            at(context, registered + 3, hooks, () -> {
                protectedNow(world, frame, chamber, "retryableNotReleased", witness);
                M5GameTestSupport.cleanupFixtures(server, List.of(retryable.sessionUuid()));
                // 2. 未 checked 的永久封存：COLLAPSING（暫停推進）→SEALED 的 roll-forward 寫出在 flush 開頭受控失敗。
                context.setBlockState(DormantOrigin.POWER, Blocks.REDSTONE_BLOCK);
                context.assertTrue(lifecycle.setEnabled(chamber, true), "重新啟用原艙");
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                var collapsing = M5GameTestSupport.collapseFixtureOwnedBy(server, authority, Map.of(UUID.randomUUID(), true), List.of(), true,
                        dev.quantumchamber.superposition.SessionState.COLLAPSING, true, origin.owned);
                var sid = collapsing.sessionUuid();
                var failing = new java.util.concurrent.atomic.AtomicBoolean(true);
                M5GameTestSupport.installFlushProbe(context, state -> { if (failing.get()) throw new IllegalStateException("M7_T4A_FLUSH_FAULT：受控的 journal 寫出失敗"); }, hooks);
                var sealed = collapsing.withCollapse(dev.quantumchamber.superposition.SessionState.SEALED, collapsing.collapse().sealed(SealedReason.EXISTING_INELIGIBLE));
                var commit = journal.commitRollForward(server, collapsing, sealed);
                witness.put("rollForwardPending", commit.status() == SessionRecoveryState.CommitResult.Status.ROLL_FORWARD_PENDING && journal.rollForwardPending(sid)
                        && sealed.equals(journal.records().get(sid)) && collapsing.equals(journal.flushedRecords().get(sid)));
                context.assertTrue(lifecycle.setEnabled(chamber, false), "管理員停用原艙（未 checked 的封存）");
                context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
                at(context, registered + 6, hooks, () -> {
                    protectedNow(world, frame, chamber, "uncheckedNotReleased", witness);
                    failing.set(false);
                    M5GameTestSupport.whenTicks(context, registered + 7, 1200, () -> sealed.equals(journal.flushedRecords().get(sid)) && !journal.rollForwardPending(sid), converged -> {
                        ChamberControllerBlock.refreshState(world, frame.controllerPos());
                        witness.put("releasedOnceChecked", power(registry, chamber) == ChamberPowerState.OFF && M7RearmGameTests.comparator(world, frame) == 0
                                && ChamberProtectionService.get().mayMutate(world, frame.controllerPos().down(3)));
                        hooks.release();
                        context.assertTrue(!witness.containsValue(false), "可重試或未 checked 的封存不解除：" + witness);
                        context.complete();
                    }, () -> "受控故障解除之後 roll-forward 沒有確認：current=" + journal.records().get(sid) + " flushed=" + journal.flushedRecords().get(sid), hooks);
                });
            });
        });
    }

    /**
     * spec v1.6 D、V15：同艙另一端的回程（HOME 列）只剩永久封存（ENTRY_AUTHORITY_INVALID）時，A 停用並斷電後協調為 OFF，原生 setter 可以拆除 A 的 Controller（拆除防線放行）。
     * 對照：同一座 A 已斷電核對為 OFF、HOME 列仍是 DORMANT（非永久）時，正式拆除入口被拆除防線拒絕。HOME 列在拆除前後都不變。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_seal_release_home", tickLimit = 600)
    public void home_permanent_seal_allows_root_removal_after_disable(TestContext context) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var p = new M7HomeClosureGameTests.Projection(context, hooks);
        var sid = UUID.randomUUID();
        Runnable cleanup = () -> {
            try {
                var journal = SessionRecoveryState.get(p.f.server);
                if (journal.allSessions().containsKey(sid) || journal.allFlushedSessions().containsKey(sid)) M4CandidateTestAccess.removeMeasuredForTeardown(p.f.server, sid);
            } finally { p.close(); }
        };
        try {
            var world = context.getWorld(); var server = p.f.server; var journal = SessionRecoveryState.get(server);
            var registry = ChamberRegistryState.get(server).registry();
            var lifecycle = new ChamberLifecycleService(registry);
            var witness = new LinkedHashMap<String, Boolean>();
            var pos = p.frame.controllerPos();
            // A 斷電核對為 OFF（還沒有任何旅程）。
            new ChamberPowerCoordinator().refresh(world, pos);
            context.assertTrue(power(registry, p.chamber) == ChamberPowerState.OFF, "前提：A 已斷電協調為 OFF");
            var dormant = p.dormant(sid, 41);
            // 對照：非永久的 HOME 列（DORMANT）時，拆除防線拒絕正式拆除入口。
            boolean removedWhileDormant = lifecycle.dismantleOrigin(p.root, () -> ChamberProtectionService.get().authorizedMutation(world, pos,
                    () -> world.removeBlock(pos, false)));
            boolean controllerKept = world.getBlockState(pos).isOf(ModBlocks.CHAMBER_CONTROLLER), registeredKept = registry.records().containsKey(p.chamber);
            // T4B Step 0（T4A 審查 M-4）：對照不成立時立即以具名錯因丟出，不讓後續步驟（HOME 列的 checked 轉移）以無關的錯因失敗。
            if (removedWhileDormant || !controllerKept || !registeredKept)
                throw new GameTestException("HOME_DORMANT_ROOT_REMOVED：非永久的 HOME 列（DORMANT）時拆除防線必須拒絕正式拆除：removed=" + removedWhileDormant
                        + " Controller 保留=" + controllerKept + " 已登記=" + registeredKept);
            witness.put("dormantHomeRowKeepsTheRoot", true);
            // HOME 列 checked 進入永久封存：MEASURED→COLLAPSING（restore）→SEALED(ENTRY_AUTHORITY_INVALID)（roll-forward）。
            var h = dormant.home();
            long now = server.getOverworld().getTime();
            var collapsing = new HomeSessionRecord(sid, dormant.chamberUuid(), dormant.rootAnchor(), dormant.entryEndpoint(), dormant.participants(), List.of(),
                    dev.quantumchamber.superposition.SessionState.COLLAPSING, new HomeSessionRecord.Home(h.selection(), now, -1, -1, List.of(), List.of(), Optional.empty(), -1,
                    new HomeSessionRecord.None(), Optional.empty()));
            context.assertTrue(journal.commitHomeRestore(server, dormant, collapsing).committed(), "checked HOME COLLAPSING");
            var sealed = new HomeSessionRecord(sid, dormant.chamberUuid(), dormant.rootAnchor(), dormant.entryEndpoint(), dormant.participants(), List.of(),
                    dev.quantumchamber.superposition.SessionState.SEALED, new HomeSessionRecord.Home(h.selection(), now, -1, -1, List.of(), List.of(), Optional.empty(), -1,
                    new HomeSessionRecord.None(), Optional.of(HomeSessionRecord.Seal.ENTRY_AUTHORITY_INVALID)));
            context.assertTrue(journal.commitHomeRollForward(server, collapsing, sealed).committed(), "checked HOME SEALED(ENTRY_AUTHORITY_INVALID)");
            context.assertTrue(lifecycle.setEnabled(p.chamber, false), "管理員停用 A（永久封存不 latch 停止原因）");
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("releasedToOff", power(registry, p.chamber) == ChamberPowerState.OFF && M7RearmGameTests.comparator(world, p.frame) == 0
                    && ChamberProtectionService.get().mayMutate(world, pos.down(3)));
            witness.put("dismantledByTheNativeSetter", world.setBlockState(pos, Blocks.AIR.getDefaultState()) && !world.getBlockState(pos).isOf(ModBlocks.CHAMBER_CONTROLLER)
                    && !registry.records().containsKey(p.chamber));
            witness.put("homeRowUnchanged", sealed.equals(journal.allSessions().get(sid)) && sealed.equals(journal.allFlushedSessions().get(sid)));
            cleanup.run();
            context.assertTrue(!witness.containsValue(false), "HOME 永久封存停用斷電後 A 可拆：" + witness);
            context.complete();
        } catch (RuntimeException | Error failure) {
            try { cleanup.run(); } catch (RuntimeException | Error suppressed) { failure.addSuppressed(suppressed); }
            hooks.releaseAfter(failure);
            throw failure;
        }
    }

    /**
     * spec v1.6 D、V15：解除並拆除之後，同位置重建的艙登記成新的身分（新 UUID），不 busy、presence NONE、比較器 3；舊封存列原樣保留，仍標記舊 UUID busy。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_seal_release_rebuild", tickLimit = 600)
    public void rebuild_after_release_gets_new_identity_and_is_not_busy(TestContext context) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = DormantOrigin.open(context, hooks);
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var frame = origin.frame;
        origin.whenRegistered((registered, chamber) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var sealed = releaseAndDismantle(context, origin, chamber, SealedReason.PROJECTION_CONFLICT, registered, hooks, witness, (dismantledAt, oldRow) -> {
                var rebuilt = rebuild(context, frame);
                witness.put("rebuiltWithANewIdentity", rebuilt != null && !rebuilt.equals(chamber));
                at(context, dismantledAt + 2, hooks, () -> {
                    witness.put("newChamberNotBusy", rebuilt != null && !gate().globalChamberBusy(server, rebuilt)
                            && gate().presence(server, rebuilt) == dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE);
                    witness.put("newChamberIdle", M7RearmGameTests.comparator(world, frame) == 3);
                    witness.put("oldUuidStillBusy", gate().globalChamberBusy(server, chamber));
                    witness.put("sealedRowUnchanged", oldRow.equals(journal.flushedRecords().get(oldRow.sessionUuid())) && oldRow.equals(journal.records().get(oldRow.sessionUuid())));
                    hooks.release();
                    context.assertTrue(!witness.containsValue(false), "解除並拆除之後原地重建：" + witness);
                    context.complete();
                });
            });
        });
    }

    /**
     * spec v1.6 D、V15、審查焦點 9：舊封存列 S（EXISTING_INELIGIBLE）解除、拆除並原地重建成新艙 A' 之後，S 不得以原艙座標改動 A' 的門。三個時點都要 A' 的門維持
     * 一般開門：
     * <ol>
     * <li>待套用門：模擬重啟之後 S 的第一次觀察排入了關門（CLOSE_ON_SEALED，套用在下一個 tick），排入之後、套用之前拆除並重建；</li>
     * <li>重建之後再模擬一次重啟之後的第一次觀察；</li>
     * <li>重建之後模擬 chunk 重新載入（本 instance 看過沒有載入、這次已載入）。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_seal_release_rebuilt_reapply", tickLimit = 600)
    public void rebuilt_chamber_door_ignores_released_seal_after_restart_reapply(TestContext context) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = DormantOrigin.open(context, hooks);
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var frame = origin.frame;
        origin.whenRegistered((registered, chamber) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            var registry = ChamberRegistryState.get(server).registry();
            var sealed = M5GameTestSupport.sealedFixture(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()), Map.of(UUID.randomUUID(), true),
                    SealedReason.EXISTING_INELIGIBLE, origin.owned);
            var sid = sealed.sessionUuid();
            context.assertTrue(new ChamberLifecycleService(registry).setEnabled(chamber, false), "管理員停用原艙");
            context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
            at(context, registered + 3, hooks, () -> {
                witness.put("releasedToOff", power(registry, chamber) == ChamberPowerState.OFF);
                witness.put("doorOpened", new dev.quantumchamber.chamber.ChamberDoorService().applyTarget(world, frame,
                        dev.quantumchamber.chamber.ChamberDoorService.DoorState.OPEN).succeeded());
                M5GameTestSupport.simulateDoorStartup(server, sid);
                M5GameTestSupport.whenTicks(context, registered + 4, 10, () -> M5UniverseSupport.reapplyQueuedTicks(origin.capture, sid).size() == 1, queuedAt -> {
                    // 排入之後、套用之前：拆除並原地重建。
                    witness.put("dismantled", world.setBlockState(frame.controllerPos(), Blocks.AIR.getDefaultState()) && !registry.records().containsKey(chamber));
                    var rebuilt = rebuild(context, frame);
                    witness.put("rebuilt", rebuilt != null && !rebuilt.equals(chamber));
                    at(context, queuedAt + 3, hooks, () -> {
                        witness.put("pendingCloseLeftTheRebuiltDoorOpen", M5GameTestSupport.doorAll(world, frame, true, dev.quantumchamber.chamber.MembraneState.NONE));
                        M5GameTestSupport.simulateDoorStartup(server, sid);
                        at(context, queuedAt + 6, hooks, () -> {
                            witness.put("restartReapplyLeftTheRebuiltDoorOpen", M5GameTestSupport.doorAll(world, frame, true, dev.quantumchamber.chamber.MembraneState.NONE));
                            M4CandidateTestAccess.set(track(server, sid), "doorLoaded", Boolean.FALSE);
                            at(context, queuedAt + 9, hooks, () -> {
                                witness.put("chunkReloadReapplyLeftTheRebuiltDoorOpen", M5GameTestSupport.doorAll(world, frame, true,
                                        dev.quantumchamber.chamber.MembraneState.NONE));
                                witness.put("sealedRowUnchanged", sealed.equals(journal.flushedRecords().get(sid)) && sealed.equals(journal.records().get(sid)));
                                witness.put("rebuiltNotBusy", rebuilt != null && !gate().globalChamberBusy(server, rebuilt));
                                // T4B Step 0（T4A 審查 M-8）：模擬重啟之後的開服提醒（永久原因 SEALED）恰一則，字句附上解除路徑與「封存紀錄保留」（CollapseService.PERMANENT_RELEASE_HINT）。
                                var reminders = origin.capture.matching(org.apache.logging.log4j.Level.ERROR, M5GameTestSupport.STARTUP_SEALED_REMINDER, sid.toString());
                                boolean hinted = reminders.size() == 1 && reminders.getFirst().message().contains("解除佔地：")
                                        && reminders.getFirst().message().contains("封存紀錄保留在 journal");
                                var failure = witness.containsValue(false) ? new GameTestException("REBUILT_DOOR_CHANGED_BY_RELEASED_SEAL：舊封存列以原艙座標改動了原地重建的艙門："
                                        + witness + " 排入=" + M5UniverseSupport.reapplyQueuedTicks(origin.capture, sid) + " 套用=" + M5UniverseSupport.reappliedTicks(origin.capture, sid))
                                        : !hinted ? new GameTestException("PERMANENT_RELEASE_HINT_MISSING：開服提醒沒有恰一則、或字句沒有解除路徑與「封存紀錄保留」："
                                        + reminders.stream().map(LogCapture.Entry::message).toList()) : null;
                                hooks.release();
                                if (failure != null) throw failure;
                                context.complete();
                            });
                        });
                    });
                }, () -> "模擬重啟之後 S 沒有排入重新套用：witness=" + witness, hooks);
            });
        });
    }

    /**
     * T4B Step 0（T4A 審查 M-3）：原艙座標門權威（{@code OriginDoors.ownsDoor}）的 ORIGIN 與非 destroyed 兩個子條件。舊封存列 S（EXISTING_INELIGIBLE）的艙在 registry
     * 的同一 frame 上仍是同一個 Chamber UUID，只把那一筆改成（以反射直接改 registry 的記憶體列，不經通知，模擬讀到這樣的 registry）：
     * <ol>
     * <li>{@code destroyed=true}：模擬重啟之後的第一次觀察不排入重新套用、記「原艙座標上已不是這座艙」；</li>
     * <li>{@code instanceKind=PROJECTION}：同上；</li>
     * <li>對照（還原原列）：同一個觀察排入一次重新套用。</li>
     * </ol>
     * 每一步之後還原原列；收尾也還原。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_seal_release_door_authority", tickLimit = 600)
    public void door_authority_requires_origin_and_not_destroyed(TestContext context) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = DormantOrigin.open(context, hooks);
        var world = context.getWorld(); var server = world.getServer();
        var frame = origin.frame;
        origin.whenRegistered((registered, chamber) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            @SuppressWarnings("unchecked")
            var rows = (Map<UUID, dev.quantumchamber.chamber.ChamberRecord>) M4CandidateTestAccess.get(ChamberRegistryState.get(server).registry(), "records");
            var original = rows.get(chamber);
            hooks.add(() -> rows.put(chamber, original));
            var sealed = M5GameTestSupport.sealedFixture(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()), Map.of(UUID.randomUUID(), true),
                    SealedReason.EXISTING_INELIGIBLE, origin.owned);
            var sid = sealed.sessionUuid();
            java.util.function.Supplier<Integer> queued = () -> M5UniverseSupport.reapplyQueuedTicks(origin.capture, sid).size();
            java.util.function.Supplier<Integer> notOwned = () -> origin.capture.matching(org.apache.logging.log4j.Level.INFO, "原艙座標上已不是這座艙", sid.toString()).size();
            at(context, registered + 2, hooks, () -> {
                rows.put(chamber, withRecord(original, original.instanceKind(), true));
                M5GameTestSupport.simulateDoorStartup(server, sid);
                at(context, registered + 4, hooks, () -> {
                    witness.put("destroyedRowIsNotTheDoorAuthority", queued.get() == 0 && notOwned.get() == 1);
                    rows.put(chamber, withRecord(original, dev.quantumchamber.chamber.ChamberInstanceKind.PROJECTION, false));
                    M5GameTestSupport.simulateDoorStartup(server, sid);
                    at(context, registered + 6, hooks, () -> {
                        witness.put("projectionRowIsNotTheDoorAuthority", queued.get() == 0 && notOwned.get() == 2);
                        rows.put(chamber, original);
                        M5GameTestSupport.simulateDoorStartup(server, sid);
                        at(context, registered + 8, hooks, () -> {
                            witness.put("sameOriginRowStillQueuesTheReapply", queued.get() == 1 && notOwned.get() == 2);
                            var failure = witness.containsValue(false) ? new GameTestException("DOOR_AUTHORITY_SUBCONDITION：registry 的 ORIGIN／未拆除子條件沒有守住原艙座標門權威："
                                    + witness + " 排入=" + M5UniverseSupport.reapplyQueuedTicks(origin.capture, sid) + " 不屬這座艙=" + notOwned.get()) : null;
                            hooks.release();
                            if (failure != null) throw failure;
                            context.complete();
                        });
                    });
                });
            });
        });
    }

    /** 同一筆 registry 列，只換 instanceKind 與 destroyed。 */
    private static dev.quantumchamber.chamber.ChamberRecord withRecord(dev.quantumchamber.chamber.ChamberRecord r, dev.quantumchamber.chamber.ChamberInstanceKind kind,
            boolean destroyed) {
        return new dev.quantumchamber.chamber.ChamberRecord(r.chamberUuid(), r.originWorldKey(), r.originDimensionRole(), r.anchorPos(), r.facing(), kind, r.enabled(),
                destroyed, r.powerState());
    }

    /**
     * spec v1.6 D、V15、審查焦點 9：舊封存列 S 解除、拆除並原地重建成 A' 之後，A' 的新 session R（DORMANT NEW 收據，參與者由艙外進入）在 PREPARE 期間參與者關門，照常 checked 終局。
     * 前提：S 在 journal 的走訪順序（{@code OriginDoors.sessionAt} 依 {@code flushedRecords()}）排在 R 之前；收據的 SID 依實際順序重抽，直到成立（最多 32 次）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_seal_release_rebuilt_prepare_windows", tickLimit = 3000)
    public void rebuilt_chamber_prepare_participant_close_still_cancels_windows(TestContext context) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = DormantOrigin.open(context, hooks);
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var frame = origin.frame;
        var p = origin.player();
        origin.whenRegistered((registered, chamber) -> {
            var witness = new LinkedHashMap<String, Boolean>();
            releaseAndDismantle(context, origin, chamber, SealedReason.EXISTING_INELIGIBLE, registered, hooks, witness, (dismantledAt, sealed) -> {
                var rebuilt = rebuild(context, frame);
                context.assertTrue(rebuilt != null && !rebuilt.equals(chamber), "原地重建成新的艙：" + rebuilt);
                SessionRecoveryRecord receipt = null;
                int attempts = 0;
                while (attempts++ < 32) {
                    var candidate = origin.own(origin.receipt(rebuilt, Map.of(p.getUuid(), true), true));
                    if (visitedFirst(journal, sealed.sessionUuid(), candidate.sessionUuid())) { receipt = candidate; break; }
                    origin.owned.remove(candidate.sessionUuid());
                    M4CandidateTestAccess.removeMeasuredForTeardown(server, candidate.sessionUuid());
                }
                context.assertTrue(receipt != null, "ORDER_PRECONDITION：32 次內沒有抽到走訪順序排在舊封存列之後的收據");
                var r = receipt;
                int tries = attempts;
                at(context, dismantledAt + 1, hooks, () -> M5GameTestSupport.moveInside(p, frame));
                M5GameTestSupport.whenTicks(context, dismantledAt + 2, 1200, () -> {
                    var record = journal.flushedRecords().get(r.sessionUuid());
                    return record != null && record.state() == dev.quantumchamber.superposition.SessionState.COLLAPSING && M5GameTestSupport.doorSealed(world, frame);
                }, prepareAt -> {
                    context.assertTrue(visitedFirst(journal, sealed.sessionUuid(), r.sessionUuid()), "ORDER_PRECONDITION：關門之前舊封存列仍排在新 session 之前");
                    witness.put("participantCloses", M5GameTestSupport.interact(world, dev.quantumchamber.chamber.ChamberGeometry.localToWorld(frame, 3, 3, 0), p).isAccepted());
                    witness.put("newSessionTerminated", !journal.records().containsKey(r.sessionUuid()) && !journal.flushedRecords().containsKey(r.sessionUuid()));
                    witness.put("oneTerminalInfo", origin.capture.matching(org.apache.logging.log4j.Level.INFO, "PREPARE 期間參與者關門，塌縮已結束",
                            r.sessionUuid().toString()).size() == 1);
                    witness.put("doorClosed", M5GameTestSupport.doorAll(world, frame, false, dev.quantumchamber.chamber.MembraneState.NONE));
                    witness.put("sealedRowUnchanged", sealed.equals(journal.flushedRecords().get(sealed.sessionUuid())));
                    var failure = witness.containsValue(false) ? new GameTestException("REBUILT_PREPARE_CLOSE_NOT_CANCELLED：原地重建的艙在 PREPARE 期間參與者關門沒有終局："
                            + witness + " 收據重抽次數=" + tries + " record=" + M5GameTestSupport.state(journal, r.sessionUuid())) : null;
                    hooks.release();
                    if (failure != null) throw failure;
                    context.complete();
                }, () -> "原地重建的艙沒有塌縮到 PREPARE：record=" + M5GameTestSupport.state(journal, r.sessionUuid()), hooks);
            });
        });
    }

    // ---------------------------------------------------------------- M9 T5：永久封存解除之後的外殼轉換（spec 6.1.5 的 (4b)；V25）
    // default run 不配置宇宙，HOME 列與一般門列的封存放在這裡（SealRelease 段，M9 T13 起；plan [P-3]）。外殼的格與目標由 test 自己推得（M5GameTestSupport.legacyShell、shellMismatches）。
    // 只在 Windows（plan [P-2]）。

    /**
     * M9 V25（[D-33]、[Ctl-fix2-2]，技術席 T-M2）：同艙另一端的 HOME 列佔住 A（presence BUSY）。fixture 同 {@link #home_permanent_seal_allows_root_removal_after_disable}
     * （{@code M7HomeClosureGameTests.Projection}，只讀使用；A 沒有供電）。A 斷電核對為 OFF 之後：
     * <ol>
     * <li>HOME 列還在進行（DORMANT，不是永久封存；規格席 P-M6）：外殼放回四格基岩、一格燈條改成一般合金（{@code legacyShell}）→ 刷新不轉。</li>
     * <li>HOME 列 checked 進入永久封存（ENTRY_AUTHORITY_INVALID），A 仍啟用：刷新不轉（還沒解除）。</li>
     * <li>停用（斷電本來就成立）→ 解除的那一次協調：power state OFF、比較器 0，同一次刷新外殼轉成合金、逐格等於裝飾表；HOME 核對（{@code checkRoot}）與 B 的 Dead Chamber 判定在
     *     這次刷新前後相同。HOME 列不變。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_home_seal_release_converts_busy_windows", tickLimit = 600)
    public void m9_home_seal_release_converts_busy(TestContext context) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var p = new M7HomeClosureGameTests.Projection(context, hooks);
        var sid = UUID.randomUUID();
        var server = p.f.server;
        var registry = ChamberRegistryState.get(server).registry();
        var lifecycle = new ChamberLifecycleService(registry);
        Runnable cleanup = () -> {
            try {
                lifecycle.setEnabled(p.chamber, true);
                var journal = SessionRecoveryState.get(server);
                if (journal.allSessions().containsKey(sid) || journal.allFlushedSessions().containsKey(sid)) M4CandidateTestAccess.removeMeasuredForTeardown(server, sid);
            } finally { p.close(); }
        };
        try {
            var world = context.getWorld(); var journal = SessionRecoveryState.get(server);
            var witness = new LinkedHashMap<String, Boolean>();
            var pos = p.frame.controllerPos();
            // A 斷電核對為 OFF（還沒有任何旅程）。
            new ChamberPowerCoordinator().refresh(world, pos);
            new ChamberPowerCoordinator().refresh(world, pos);
            context.assertTrue(power(registry, p.chamber) == ChamberPowerState.OFF, "M9_T5_PRECONDITION：A 已斷電協調為 OFF");
            var dormant = p.dormant(sid, 61);
            context.assertTrue(gate().localPresence(world, pos) == dev.quantumchamber.chamber.ChamberSessionGateway.Presence.BUSY,
                    "M9_T5_PRECONDITION：同艙另一端的 HOME 列佔住 A（presence BUSY）");
            // 1. HOME 列還在進行：不轉。
            M5GameTestSupport.legacyShell(world, p.frame);
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("busyTripNotConverted", M5GameTestSupport.legacyKept(world, p.frame) && M7RearmGameTests.comparator(world, p.frame) == 11);
            // 2. HOME 列 checked 進入永久封存：MEASURED→COLLAPSING（restore）→SEALED(ENTRY_AUTHORITY_INVALID)（roll-forward）；A 仍啟用：不轉。
            var h = dormant.home();
            long now = server.getOverworld().getTime();
            var collapsing = new HomeSessionRecord(sid, dormant.chamberUuid(), dormant.rootAnchor(), dormant.entryEndpoint(), dormant.participants(), List.of(),
                    dev.quantumchamber.superposition.SessionState.COLLAPSING, new HomeSessionRecord.Home(h.selection(), now, -1, -1, List.of(), List.of(), Optional.empty(), -1,
                    new HomeSessionRecord.None(), Optional.empty()));
            context.assertTrue(journal.commitHomeRestore(server, dormant, collapsing).committed(), "checked HOME COLLAPSING");
            var sealed = new HomeSessionRecord(sid, dormant.chamberUuid(), dormant.rootAnchor(), dormant.entryEndpoint(), dormant.participants(), List.of(),
                    dev.quantumchamber.superposition.SessionState.SEALED, new HomeSessionRecord.Home(h.selection(), now, -1, -1, List.of(), List.of(), Optional.empty(), -1,
                    new HomeSessionRecord.None(), Optional.of(HomeSessionRecord.Seal.ENTRY_AUTHORITY_INVALID)));
            context.assertTrue(journal.commitHomeRollForward(server, collapsing, sealed).committed(), "checked HOME SEALED(ENTRY_AUTHORITY_INVALID)");
            context.assertTrue(gate().permanentlySealedOnly(server, p.chamber) && gate().localPresence(world, pos) == dev.quantumchamber.chamber.ChamberSessionGateway.Presence.BUSY,
                    "M9_T5_PRECONDITION：只剩 HOME 列的永久封存（presence BUSY）");
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("sealedEnabledNotConverted", M5GameTestSupport.legacyKept(world, p.frame) && M7RearmGameTests.comparator(world, p.frame) == 11);
            // 3. 停用：解除的那一次協調就轉；HOME 核對與 Dead Chamber 判定不變。
            var bController = (dev.quantumchamber.chamber.ChamberControllerBlockEntity) p.b.getBlockEntity(pos);
            context.assertTrue(lifecycle.setEnabled(p.chamber, false) && !world.isReceivingRedstonePower(pos), "管理員停用 A（A 沒有供電）");
            // M9 T6 Step 0（T5 規格席 S-M2）：停用不觸發協調，所以這一刻外殼仍是舊格、power state 也還不是 OFF（前兩次刷新在 BUSY 下記成 RETURNING）。
            // 有這個前提，下面「解除的那一次刷新就轉」才由這一案本身證明，不是更早的某次協調轉的。
            context.assertTrue(M5GameTestSupport.legacyKept(world, p.frame) && power(registry, p.chamber) != ChamberPowerState.OFF,
                    "M9_T5_PRECONDITION：停用還沒協調（外殼仍是舊格、power state 不是 OFF）：power=" + power(registry, p.chamber));
            var rootBefore = dev.quantumchamber.collapse.HomeEndpointAuthority.checkRoot(server, p.root, false);
            boolean deadBefore = dev.quantumchamber.collapse.HomeEndpointAuthority.deadChamber(p.b, bController);
            ChamberControllerBlock.refreshState(world, pos);
            witness.put("releasedToOff", power(registry, p.chamber) == ChamberPowerState.OFF && M7RearmGameTests.comparator(world, p.frame) == 0);
            witness.put("convertedSameRefresh", M5GameTestSupport.shellMismatches(world, p.frame).isEmpty()
                    && M5GameTestSupport.decorationCells(world, p.frame).equals(M5GameTestSupport.expectedDecorationCells(p.frame)));
            var rootAfter = dev.quantumchamber.collapse.HomeEndpointAuthority.checkRoot(server, p.root, false);
            boolean deadAfter = dev.quantumchamber.collapse.HomeEndpointAuthority.deadChamber(p.b, bController);
            witness.put("homeCheckAndDeadUnchanged", rootBefore == rootAfter && deadBefore == deadAfter && !deadAfter);
            witness.put("homeRowUnchanged", sealed.equals(journal.allSessions().get(sid)) && sealed.equals(journal.allFlushedSessions().get(sid)));
            var shell = M5GameTestSupport.shellMismatches(world, p.frame);
            cleanup.run();
            context.assertTrue(!witness.containsValue(false), "M9_HOME_SEAL_RELEASE：HOME 列的永久封存解除的那一次協調就轉：" + witness + " root=" + rootBefore + "/" + rootAfter
                    + " dead=" + deadBefore + "/" + deadAfter + " shell=" + shell);
            context.complete();
        } catch (RuntimeException | Error failure) {
            try { cleanup.run(); } catch (RuntimeException | Error suppressed) { failure.addSuppressed(suppressed); }
            hooks.releaseAfter(failure);
            throw failure;
        }
    }

    /**
     * M9 V25（v1.2 技術席 T2-M1、PT-M3）：registry 留著旅程開始之前的 OFF，A 停用而且載入時有電：外殼不變、停在 A8。fixture：{@code M7HomeCorridorGameTests.HomeEntry}（A 沒有供電、
     * 投影艙 B）。同一個 tick 內依序（A 在這段期間沒有任何一次協調，與 A 的 chunk 卸載時相同）：
     * <ol>
     * <li>A 斷電核對到 OFF（presence NONE，保護解除）。</li>
     * <li>從 B 經一般門出發的列（{@code M7ExploreFixture.collapsing}，以 A 為原艙；暫占撤銷 A 在記憶體裡的核對結果）checked 進入永久封存（EXISTING_INELIGIBLE）：presence BUSY、
     *     只剩永久封存，registry 仍是旅程開始之前的 OFF。</li>
     * <li>A 的外殼放回舊格（{@code legacyShell}）、停用、在 Controller 前方接上電（不送鄰格更新，所以都不觸發協調）。</li>
     * <li>A 之後的第一次協調（載入同步與這裡呼叫的是同一個刷新）：停用而且有電 → 不解除、外殼不變，A8（比較器 11、燈號 3、power state 不再是 OFF）。這是唯一分得出「讀即時
     *     電位」與「讀 registry 的 OFF」的變體（{@code ChamberPowerCoordinator.releasesPermanentSeal}）；仍啟用的變體兩者都不轉。</li>
     * <li>對照：斷電（停用、實際 LOW、只剩永久封存）→ 解除的那一次協調就轉（一般門列的封存也一樣）。</li>
     * </ol>
     * 只在 Windows（plan [P-2]）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_stale_off_sealed_not_converted_windows", tickLimit = 1800)
    public void m9_stale_off_sealed_not_converted(TestContext c) {
        var label = "m9_stale_off_sealed_not_converted";
        var e = new M7HomeCorridorGameTests.HomeEntry(c, 1, new M2CorridorGameTests.TestHooks(), false);
        e.guard(() -> M7ExploreDoorGameTests.whenReady(e, label, 0, () -> {
            var a = e.a;
            var pos = e.frame.controllerPos();
            var registry = ChamberRegistryState.get(e.server).registry();
            var lifecycle = new ChamberLifecycleService(registry);
            var powerPos = pos.offset(e.frame.outwardFacing());
            var interior = dev.quantumchamber.chamber.ChamberGeometry.localToWorld(e.frame, 3, 1, 3);
            int quiet = net.minecraft.block.Block.NOTIFY_LISTENERS | net.minecraft.block.Block.FORCE_STATE;
            e.hooks.add(() -> lifecycle.setEnabled(e.chamber, true));
            e.hooks.add(() -> a.setBlockState(powerPos, Blocks.AIR.getDefaultState(), quiet));
            var witness = new LinkedHashMap<String, Boolean>();
            // 1. A 斷電核對到 OFF。
            c.assertTrue(!a.isReceivingRedstonePower(pos), "M9_T5_PRECONDITION：A 沒有供電");
            ChamberControllerBlock.refreshState(a, pos);
            ChamberControllerBlock.refreshState(a, pos);
            c.assertTrue(power(registry, e.chamber) == ChamberPowerState.OFF && ChamberProtectionService.get().mayMutate(a, interior),
                    "M9_T5_PRECONDITION：A 斷電核對到 OFF（保護解除）：power=" + power(registry, e.chamber));
            // 2. 一般門列以 A 為原艙，checked 進入永久封存。
            var row = M7ExploreFixture.collapsing(e, 191, e.server.getOverworld().getTime());
            var sealed = M7ExploreFixture.sealed(e, row, dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal.EXISTING_INELIGIBLE);
            c.assertTrue(gate().localPresence(a, pos) == dev.quantumchamber.chamber.ChamberSessionGateway.Presence.BUSY && gate().permanentlySealedOnly(e.server, e.chamber)
                            && power(registry, e.chamber) == ChamberPowerState.OFF && !ChamberProtectionService.get().mayMutate(a, interior),
                    "M9_T5_PRECONDITION：一般門列的永久封存佔住 A（BUSY、只剩永久封存），registry 仍是旅程開始之前的 OFF，記憶體裡的核對已撤銷");
            // 3. 放回舊格、停用、接上電（都不觸發協調）。
            M5GameTestSupport.legacyShell(a, e.frame);
            c.assertTrue(lifecycle.setEnabled(e.chamber, false), "管理員停用 A");
            a.setBlockState(powerPos, Blocks.REDSTONE_BLOCK.getDefaultState(), quiet);
            witness.put("staleOffBeforeTheRefresh", power(registry, e.chamber) == ChamberPowerState.OFF && a.isReceivingRedstonePower(pos)
                    && !registry.records().get(e.chamber).enabled());
            // 4. A 之後的第一次協調：停用而且有電 → 不轉，停在 A8。
            ChamberControllerBlock.refreshState(a, pos);
            witness.put("shellUnchanged", M5GameTestSupport.legacyKept(a, e.frame));
            witness.put("heldAtA8", M7RearmGameTests.comparator(a, e.frame) == 11 && M5GameTestSupport.lamp(a, e.frame) == 3
                    && power(registry, e.chamber) != ChamberPowerState.OFF);
            // 5. 對照：斷電 → 解除的那一次協調就轉。
            a.setBlockState(powerPos, Blocks.AIR.getDefaultState(), quiet);
            ChamberControllerBlock.refreshState(a, pos);
            witness.put("releasedAndConvertedSameRefresh", power(registry, e.chamber) == ChamberPowerState.OFF && M7RearmGameTests.comparator(a, e.frame) == 0
                    && M5GameTestSupport.shellMismatches(a, e.frame).isEmpty() && M5GameTestSupport.decorationCells(a, e.frame).equals(M5GameTestSupport.expectedDecorationCells(e.frame)));
            witness.put("sealedRowUnchanged", sealed.equals(e.homeRow()));
            c.assertTrue(!witness.containsValue(false), "M9_STALE_OFF：registry 留著旅程開始之前的 OFF、A 停用而且有電時不轉：" + witness
                    + " shell=" + M5GameTestSupport.shellMismatches(a, e.frame));
            M4CandidateTestAccess.removeMeasuredForTeardown(e.server, sealed.sessionUuid());
            M7HomeClosureGameTests.until(c, label + "/discarded", 20, () -> e.homeRow() == null && !gate().globalChamberBusy(e.server, e.chamber), e.step(e::finish),
                    e.timeout(label + "/discarded"));
        }));
    }

    // ---------------------------------------------------------------- M9 T13：接管之後的門權威、開服提醒與解除提示（spec 4.5、4.7、4.8、[D-12]、[D-13]；V16）
    // 只在 Windows（plan [P-2]）。

    /** 塌縮流程 log 的 marker 名稱。 */
    private static final String MARKER = dev.quantumchamber.collapse.CollapseService.LOG_MARKER.getName();
    /** 開服時的提醒的開頭（production 的字句，寫成字面；ERROR 與 M9 T13 的 INFO 共用）。 */
    private static final String STARTUP_REMINDER = M5GameTestSupport.STARTUP_SEALED_REMINDER;
    /** 原艙已拆除時開服提醒（INFO）的關鍵字句（spec 4.7，寫成字面）。 */
    private static final String DESTROYED_REMINDER = "原艙已拆除";
    /** 被接管的舊艙的列沒有門權威時的 log 片段（production 的字句，寫成字面；SEALED 的列是 INFO，M9 T14 Step 0）。 */
    private static final String OLD_ROW_DENIED = "這一列對那座外殼沒有門權威";
    /** 解除提示（spec 4.8）裡 V16 要求的四段字句（寫成字面）。 */
    private static final List<String> RELEASE_HINT = List.of("解除佔地：", "封存紀錄保留在 journal", "同一位置、同一朝向", "接管");

    /**
     * M9 T13 V16（spec 4.5、[D-12]）：被接管的舊艙的列對那座外殼沒有門權威。fixture（{@code M7HomePassageSupport.Dormant}）：這座艙 Y 的投影艙 B（＝U）與 Y 的 DORMANT HOME 列。
     * <ol>
     * <li>Y 接管 U：同一位置有已拆除（從未登記）的舊艙 X 的 COMPLETE（既有不唯一，注入已確認的 ledger），以正式的接管寫入（{@code writeTakeover}）→ (X,U) SUPERSEDED（SupersededBy＝Y）、
     *     (Y,U) COMPLETE；保護索引的擁有者是 Y。</li>
     * <li>X 留下一筆以 U 外殼為 Entry 的永久封存一般門列（EXISTING_INELIGIBLE；正式 journal 入口；參與者是不在線的隨機玩家），在 journal 的走訪順序排在 Y 的列之前（重抽 X 的 SID 直到成立；
     *     走訪順序由 SID 的雜湊、每個 JVM 的 SALT 與 map 的大小決定，Y 的 SID 若落在走訪的最前面，換 X 永遠排不到前面，所以每 3 次也一併重抽 Y 的 DORMANT 列）。</li>
     * <li>{@code exploreTrip} 只看 Y 的列（X 的一般門列不算）；U 的 presence 以 Y 的列判斷（ACTIVE，不是 X 的永久封存列的 COLLAPSE）。</li>
     * <li>Y 從 U 出發的 HOME 旅程在 PREPARE（A 準備票擋住，一直 PREPARE；U 門是 Y 的 sealed 量子膜）。以開服集合 fixture 模擬重啟（X 的列在新 instance）：之後 5 個 tick U 門一直是 Y 的膜，
     *     X 的列沒有任何門的動作（沒有「開服之後第一次觀察到 B 載入」與「進入 SEALED 的目標」的 INFO），X 的開服提醒是 INFO 一則（原艙已拆除），沒有 ERROR；X 的列確實走到門權威的
     *     判斷（「沒有門權威」的 INFO 恰一則，M9 T14 Step 0）。</li>
     * <li>參與者關 U 門 → Y 的 PARTICIPANT_CLOSED（不是一般開關）。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_taken_over_door_authority_windows", tickLimit = 1500)
    public void m7_home_m9_taken_over_door_authority_windows(TestContext c) {
        var label = "m7_home_m9_taken_over_door_authority_windows";
        var first = new M7HomePassageSupport.Dormant(c, 240);
        first.guard(() -> {
            var capture = new LogCapture("quantumchamber");
            first.hooks.add(capture::close);
            var server = first.server; var journal = first.journal; var b = first.p.b; var frame = first.p.frame; var pos = frame.controllerPos();
            var y = first.p.chamber; var id = first.p.entry.universeId();
            var witness = new LinkedHashMap<String, Boolean>();
            // 1. Y 接管 U。
            var x = UUID.randomUUID();
            var authorities = dev.quantumchamber.collapse.CollapseAuthorities.get(server);
            M9TakeoverFixture.injectConfirmed(server, new dev.quantumchamber.collapse.ProjectionLedger.Entry(x, id, dev.quantumchamber.universe.DimensionRole.OVERWORLD, pos,
                    frame.outwardFacing(), dev.quantumchamber.collapse.ProjectionLedger.Entry.Status.COMPLETE));
            var taken = authorities.writeTakeover(new dev.quantumchamber.collapse.ProjectionLedger.Entry(y, id, dev.quantumchamber.universe.DimensionRole.OVERWORLD, pos,
                    frame.outwardFacing(), dev.quantumchamber.collapse.ProjectionLedger.Entry.Status.PENDING));
            first.hooks.add(() -> M9TakeoverFixture.clearTakeoverMark(server, y, id));
            var xEntry = authorities.projection(x, id).value().orElse(null);
            var owner = M9TakeoverFixture.uniqueSite(server, b, pos).map(dev.quantumchamber.collapse.ProjectionLedger.Entry::chamberUuid).orElse(null);
            c.assertTrue(taken.status() == dev.quantumchamber.collapse.CollapseAuthorities.WriteResult.Status.WRITTEN && xEntry != null
                    && xEntry.status() == dev.quantumchamber.collapse.ProjectionLedger.Entry.Status.SUPERSEDED && xEntry.supersededBy().equals(Optional.of(y))
                    && y.equals(owner) && !ChamberRegistryState.get(server).registry().records().containsKey(x),
                    "M9_T13_PRECONDITION（" + label + "）：Y 接管 U（(X,U) SUPERSEDED、擁有者是 Y、X 不在 registry）：taken=" + taken + " X=" + xEntry + " owner=" + owner);
            // 2. X 的永久封存一般門列，走訪順序排在 Y 的列之前。
            HomeSessionRecord xRow = null;
            var dy = first;
            int attempts = 0;
            while (attempts++ < 24) {
                var candidate = M9TakeoverFixture.sealedGeneralRow(c, server, x, first.p.entry, UUID.randomUUID(), 241, server.getOverworld().getTime(),
                        HomeSessionRecord.ExploreSeal.EXISTING_INELIGIBLE, first.hooks);
                if (visitedFirst(journal.allFlushedSessions(), candidate.sessionUuid(), dy.sid)) { xRow = candidate; break; }
                M4CandidateTestAccess.removeMeasuredForTeardown(server, candidate.sessionUuid());
                if (attempts % 3 == 0) {
                    // Y 的 SID 可能落在走訪的最前面（換 X 永遠排不到前面）：移除 Y 的 DORMANT 列，同一個 Projection 換新的 SID 再造一次。
                    M4CandidateTestAccess.removeMeasuredForTeardown(server, dy.sid);
                    dy = new M7HomePassageSupport.Dormant(dy, 240);
                }
            }
            c.assertTrue(xRow != null, "ORDER_PRECONDITION（" + label + "）：24 次內沒有抽到走訪順序排在 Y 的列之前的 X 的列");
            var d = dy;
            var oldRow = xRow;
            var xSid = oldRow.sessionUuid();
            int tries = attempts;
            // 3. exploreTrip 與 presence。
            witness.put("exploreTripOnlyOwner", !gate().exploreTrip(b, pos));
            witness.put("presenceFromOwner", gate().localPresence(b, pos) == dev.quantumchamber.chamber.ChamberSessionGateway.Presence.ACTIVE);
            // 4. Y 的 HOME 旅程留在 PREPARE；X 的列交給 HomePassage 推進（模擬重啟之前它沒有任何動作）。
            M7HomePassageSupport.enableHomePassage(xSid, d.hooks);
            M7HomePassageSupport.blockRootFull(d.sid, 100, d.hooks);
            var membrane = dev.quantumchamber.chamber.ChamberDoorService.DoorState.sealed(frame.outwardFacing());
            d.enterFromOutside(() -> M7HomeClosureGameTests.until(c, label + "/prepare", 200,
                    () -> M9PrepareWaitSupport.homeSince(server, d.sid) >= 0 && M7HomePassageSupport.doorIs(b, frame, membrane), d.step(() -> {
                M7HomePassageSupport.restartAsNewInstance(server, xSid);
                var held = d.counts();
                var doorAlways = new boolean[] {true};
                d.hold(5, () -> doorAlways[0] &= M7HomePassageSupport.doorIs(b, frame, membrane), () -> {
                    d.requireAdvanced(held, "模擬重啟之後");
                    witness.put("restartLeftOwnersMembrane", doorAlways[0] && M7HomePassageSupport.doorIs(b, frame, membrane));
                    witness.put("noDoorActionFromTheOldRow", capture.marked(Level.INFO, MARKER, "開服之後第一次觀察到 B 載入", xSid.toString()).isEmpty()
                            && capture.marked(Level.INFO, MARKER, "B 門已套用進入 SEALED 的目標", xSid.toString()).isEmpty());
                    witness.put("oldRowReminderIsInfo", capture.marked(Level.INFO, MARKER, STARTUP_REMINDER, DESTROYED_REMINDER, xSid.toString()).size() == 1
                            && capture.matching(Level.ERROR, xSid.toString()).isEmpty());
                    // M9 T14 Step 0（T13 品質 M-4）：X 的列確實走到了門權威的判斷（開服的封存關門先核擁有者），「沒有門權威」的 INFO 恰一則；X 的列是 SEALED，不是 WARN。
                    witness.put("oldRowDeniedOnce", capture.marked(Level.INFO, MARKER, OLD_ROW_DENIED, xSid.toString()).size() == 1
                            && capture.matching(Level.WARN, OLD_ROW_DENIED, xSid.toString()).isEmpty());
                    witness.put("exploreTripStillOnlyOwner", !gate().exploreTrip(b, pos));
                    // 5. 參與者關 U 門。
                    c.assertTrue(visitedFirst(journal.allFlushedSessions(), xSid, d.sid), "ORDER_PRECONDITION（" + label + "）：關門之前 X 的列仍排在 Y 的列之前");
                    boolean accepted = M7HomePassageSupport.useDoor(b, frame, d.player());
                    var current = journal.allSessions().get(d.sid);
                    HomeSessionRecord closed = current instanceof HomeSessionRecord h ? h : null;
                    if (current == null) {
                        try { closed = d.p.receipts().lookup(d.sid).orElse(null); }
                        catch (java.io.IOException failure) { throw new GameTestException("M9_T13_FIXTURE（" + label + "）：收據讀取失敗：" + failure); }
                    }
                    witness.put("participantCloseIsOwners", accepted && closed != null && closed.home().closeIntent() instanceof HomeSessionRecord.Close k
                            && k.reason() == HomeSessionRecord.CloseReason.PARTICIPANT_CLOSED);
                    witness.put("oldRowUnchanged", oldRow.equals(journal.allFlushedSessions().get(xSid)));
                    var closedRow = closed;
                    d.closeOut(label, () -> {
                        var failure = witness.containsValue(false) ? new GameTestException("TAKEN_OVER_DOOR_AUTHORITY（" + label + "）：被接管的舊艙的列對那座外殼沒有門權威："
                                + witness + " 重抽=" + tries + " 收尾列=" + closedRow + " door=" + M7HomePassageSupport.door(b, frame)) : null;
                        if (failure != null) throw failure;
                        d.finish();
                    });
                });
            }), d.step(() -> { throw new GameTestException("PREPARE_NOT_REACHED（" + label + "）：Y 的 HOME 列沒有進到 PREPARE 或 U 門不是膜：row=" + d.row()
                    + " door=" + M7HomePassageSupport.door(b, frame)); })));
        });
    }

    /**
     * M9 T13 V16（spec 4.7、[D-13]）：已拆除的艙的永久封存列，模擬重啟之後的開服提醒是 INFO 一則（含「原艙已拆除」），沒有 ERROR。
     * <ol>
     * <li>HOME 列（{@code M7HomeClosureGameTests.Projection}）：原艙 A 的 HOME 列 checked 進入永久封存（ENTRY_AUTHORITY_INVALID），停用、斷電協調為 OFF，以原生 setter 拆除 A。先在 chamber
     *     registry 讀不到（testmod 接點，與接管判定共用 {@code TakeoverJudgment.root} 的那一次讀取）時模擬重啟 → 照舊 ERROR 一則（讀不到不說成已拆除）；再以健康的 registry 模擬一次重啟
     *     → INFO 一則、ERROR 仍只有那一則。</li>
     * <li>舊列：journal 一座艙只能有一列，所以另一座從未登記的艙（registry 健康而沒有它的紀錄，也就是已拆除）的永久封存舊列（EXISTING_INELIGIBLE），模擬重啟之後的第一次觀察 → INFO 一則，
     *     沒有 ERROR。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_destroyed_seal_reminder_is_info_windows", tickLimit = 600)
    public void m7_home_m9_destroyed_seal_reminder_is_info_windows(TestContext c) {
        var label = "m7_home_m9_destroyed_seal_reminder_is_info_windows";
        var hooks = new M2CorridorGameTests.TestHooks();
        var r = Reminder.open(c, hooks);
        try {
            var world = c.getWorld(); var pos = r.p().frame.controllerPos(); var registry = ChamberRegistryState.get(r.server()).registry();
            sealHome(c, r.p(), r.home(), 242);
            c.assertTrue(new ChamberLifecycleService(registry).setEnabled(r.p().chamber, false), "管理員停用 A");
            ChamberControllerBlock.refreshState(world, pos);
            c.assertTrue(gate().permanentlySealedOnly(r.server(), r.p().chamber) && power(registry, r.p().chamber) == ChamberPowerState.OFF,
                    "M9_T13_PRECONDITION：A 只剩永久封存、停用而且 OFF：power=" + power(registry, r.p().chamber));
            c.assertTrue(world.setBlockState(pos, Blocks.AIR.getDefaultState()) && !registry.records().containsKey(r.p().chamber),
                    "M9_T13_PRECONDITION：以原生 setter 拆除 A（registry 不再有 A）");
            var far = c.getAbsolutePos(net.minecraft.util.math.BlockPos.ORIGIN).add(6000, 70, 6000);
            var legacy = M5GameTestSupport.sealedFixture(r.server(), M4CandidateTestAccess.origin(UUID.randomUUID(), far), Map.of(UUID.randomUUID(), true),
                    SealedReason.EXISTING_INELIGIBLE, r.owned()).sessionUuid();
            var witness = new LinkedHashMap<String, Boolean>();
            M7HomePassageSupport.enableHomePassage(r.home(), hooks);
            var unreadable = M9TestHooks.unhealthyTakeoverRegistry(c, hooks);
            M7HomePassageSupport.restartAsNewInstance(r.server(), r.home());
            at(c, c.getTick() + 3, hooks, () -> {
                unreadable.run();
                witness.put("unreadableRegistryStillError", r.reminders(Level.ERROR, r.home()) == 1 && r.reminders(Level.INFO, r.home()) == 0);
                M7HomePassageSupport.restartAsNewInstance(r.server(), r.home());
                M5GameTestSupport.simulateDoorStartup(r.server(), legacy);
                at(c, c.getTick() + 3, hooks, () -> {
                    witness.put("homeReminderInfo", r.reminders(Level.INFO, r.home()) == 1 && r.destroyedInfo(r.home()) == 1
                            && r.capture().matching(Level.ERROR, r.home().toString()).size() == 1);
                    witness.put("legacyReminderInfo", r.reminders(Level.INFO, legacy) == 1 && r.destroyedInfo(legacy) == 1
                            && r.capture().matching(Level.ERROR, legacy.toString()).isEmpty());
                    var failure = witness.containsValue(false) ? new GameTestException("DESTROYED_SEAL_REMINDER（" + label + "）：已拆除的艙的永久封存列，開服提醒是 INFO、含「原艙已拆除」，"
                            + "registry 讀不到時照舊 ERROR：" + witness + " " + r.texts(r.home(), legacy)) : null;
                    hooks.release();
                    if (failure != null) throw failure;
                    c.complete();
                });
            });
        } catch (RuntimeException | Error failure) {
            hooks.releaseAfter(failure);
            throw failure;
        }
    }

    /**
     * M9 T13 V16（spec 4.7、4.8、[D-13]、規格席 M-15）：原艙仍登記（停用、未拆）時，永久封存列模擬重啟之後的開服提醒照舊是 ERROR 一則，字句含「解除佔地：」「封存紀錄保留在 journal」
     * 「同一位置、同一朝向」與「接管」；沒有「原艙已拆除」的 INFO。fixture（{@code M7HomeClosureGameTests.Projection}，A 停用、斷電協調為 OFF）：journal 一座艙只能有一列，所以先後兩段：
     * A 的永久封存舊列（EXISTING_INELIGIBLE）模擬重啟之後的第一次觀察；以終局 API 移除它之後，A 的 HOME 列 checked 進入永久封存（ENTRY_AUTHORITY_INVALID）再模擬重啟。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_registered_seal_reminder_error_with_hint_windows", tickLimit = 600)
    public void m7_home_m9_registered_seal_reminder_error_with_hint_windows(TestContext c) {
        var label = "m7_home_m9_registered_seal_reminder_error_with_hint_windows";
        var hooks = new M2CorridorGameTests.TestHooks();
        var r = Reminder.open(c, hooks);
        try {
            var world = c.getWorld(); var pos = r.p().frame.controllerPos(); var registry = ChamberRegistryState.get(r.server()).registry();
            c.assertTrue(new ChamberLifecycleService(registry).setEnabled(r.p().chamber, false), "管理員停用 A");
            ChamberControllerBlock.refreshState(world, pos);
            var legacy = M5GameTestSupport.sealedFixture(r.server(), M4CandidateTestAccess.origin(r.p().chamber, pos), Map.of(UUID.randomUUID(), true),
                    SealedReason.EXISTING_INELIGIBLE, r.owned()).sessionUuid();
            M5GameTestSupport.simulateDoorStartup(r.server(), legacy);
            at(c, c.getTick() + 3, hooks, () -> {
                M5GameTestSupport.cleanupFixtures(r.server(), r.owned());
                c.assertTrue(registry.records().containsKey(r.p().chamber) && !registry.records().get(r.p().chamber).enabled(), "M9_T13_PRECONDITION：A 仍登記、停用");
                sealHome(c, r.p(), r.home(), 243);
                M7HomePassageSupport.enableHomePassage(r.home(), hooks);
                M7HomePassageSupport.restartAsNewInstance(r.server(), r.home());
                at(c, c.getTick() + 3, hooks, () -> {
                    var witness = new LinkedHashMap<String, Boolean>();
                    for (var entry : Map.of("home", r.home(), "legacy", legacy).entrySet()) {
                        var errors = r.capture().matching(Level.ERROR, STARTUP_REMINDER, entry.getValue().toString());
                        witness.put(entry.getKey() + "ReminderErrorOnce", errors.size() == 1 && r.capture().matching(Level.ERROR, entry.getValue().toString()).size() == 1);
                        witness.put(entry.getKey() + "ReminderHasTheHint", errors.size() == 1 && RELEASE_HINT.stream().allMatch(errors.getFirst().message()::contains));
                        witness.put(entry.getKey() + "NoDestroyedInfo", r.destroyedInfo(entry.getValue()) == 0);
                    }
                    var failure = witness.containsValue(false) ? new GameTestException("REGISTERED_SEAL_REMINDER（" + label + "）：原艙仍登記時開服提醒照舊 ERROR 一則，帶解除提示的四段字句："
                            + witness + " " + r.texts(r.home(), legacy)) : null;
                    hooks.release();
                    if (failure != null) throw failure;
                    c.complete();
                });
            });
        } catch (RuntimeException | Error failure) {
            hooks.releaseAfter(failure);
            throw failure;
        }
    }

    /**
     * 開服提醒兩案的 fixture：{@code M7HomeClosureGameTests.Projection}（A 沒有供電，斷電核對為 OFF）、這一案 HOME 列的 SID、舊列 fixture 的擁有清單與 log 擷取。hooks 收尾時移除仍在
     * journal 的舊列與 HOME 列，再釋放 Projection。
     */
    record Reminder(MinecraftServer server, M7HomeClosureGameTests.Projection p, UUID home, List<UUID> owned, LogCapture capture) {
        static Reminder open(TestContext c, M2CorridorGameTests.TestHooks hooks) {
            var p = new M7HomeClosureGameTests.Projection(c, hooks);
            var server = p.f.server;
            var home = UUID.randomUUID();
            var owned = new java.util.ArrayList<UUID>();
            hooks.add(() -> {
                try {
                    M5GameTestSupport.cleanupFixtures(server, owned);
                    var journal = SessionRecoveryState.get(server);
                    if (journal.allSessions().containsKey(home) || journal.allFlushedSessions().containsKey(home)) M4CandidateTestAccess.removeMeasuredForTeardown(server, home);
                } finally { p.close(); }
            });
            var capture = new LogCapture("quantumchamber");
            hooks.add(capture::close);
            new ChamberPowerCoordinator().refresh(c.getWorld(), p.frame.controllerPos());
            c.assertTrue(power(ChamberRegistryState.get(server).registry(), p.chamber) == ChamberPowerState.OFF, "M9_T13_PRECONDITION：A 已斷電協調為 OFF");
            return new Reminder(server, p, home, owned, capture);
        }

        /** 這個 SID 的開服提醒（含「開服時的提醒」與 sid）在 {@code level} 的則數。 */
        int reminders(Level level, UUID sid) { return capture.matching(level, STARTUP_REMINDER, sid.toString()).size(); }

        /** 這個 SID 的「原艙已拆除」開服提醒（INFO）的則數。 */
        int destroyedInfo(UUID sid) { return capture.matching(Level.INFO, STARTUP_REMINDER, DESTROYED_REMINDER, sid.toString()).size(); }

        /** 診斷：各 SID 的開服提醒（INFO）與 ERROR 全文。 */
        String texts(UUID... sids) {
            var out = new StringBuilder();
            for (var sid : sids) out.append(sid).append("=").append(capture.matching(Level.INFO, STARTUP_REMINDER, sid.toString()).stream().map(LogCapture.Entry::message).toList())
                    .append(capture.matching(Level.ERROR, sid.toString()).stream().map(LogCapture.Entry::message).toList()).append(' ');
            return out.toString();
        }
    }

    /** A 的 HOME 列：經正式 journal 入口到 DORMANT，再 checked MEASURED→COLLAPSING（restore）→SEALED(ENTRY_AUTHORITY_INVALID)（roll-forward）。 */
    private static HomeSessionRecord sealHome(TestContext c, M7HomeClosureGameTests.Projection p, UUID sid, int slot) {
        var server = p.f.server; var journal = SessionRecoveryState.get(server);
        var dormant = p.dormant(sid, slot);
        var h = dormant.home();
        long now = server.getOverworld().getTime();
        var collapsing = new HomeSessionRecord(sid, dormant.chamberUuid(), dormant.rootAnchor(), dormant.entryEndpoint(), dormant.participants(), List.of(),
                dev.quantumchamber.superposition.SessionState.COLLAPSING, new HomeSessionRecord.Home(h.selection(), now, -1, -1, List.of(), List.of(), Optional.empty(), -1,
                new HomeSessionRecord.None(), Optional.empty()));
        c.assertTrue(journal.commitHomeRestore(server, dormant, collapsing).committed(), "checked HOME COLLAPSING");
        var sealed = new HomeSessionRecord(sid, dormant.chamberUuid(), dormant.rootAnchor(), dormant.entryEndpoint(), dormant.participants(), List.of(),
                dev.quantumchamber.superposition.SessionState.SEALED, new HomeSessionRecord.Home(h.selection(), now, -1, -1, List.of(), List.of(), Optional.empty(), -1,
                new HomeSessionRecord.None(), Optional.of(HomeSessionRecord.Seal.ENTRY_AUTHORITY_INVALID)));
        c.assertTrue(journal.commitHomeRollForward(server, collapsing, sealed).committed(), "checked HOME SEALED(ENTRY_AUTHORITY_INVALID)");
        return sealed;
    }

    /** {@code first} 在 {@code sessions}（journal 的 {@code allFlushedSessions()}，HOME 門的攔截與回程塌縮流程走訪的就是這份 map）的走訪順序排在 {@code second} 之前。 */
    private static boolean visitedFirst(Map<UUID, ?> sessions, UUID first, UUID second) {
        for (var sid : sessions.keySet()) {
            if (sid.equals(first)) return true;
            if (sid.equals(second)) return false;
        }
        return false;
    }

    /** {@code first} 在 {@code journal.flushedRecords()} 的走訪順序排在 {@code second} 之前（{@code OriginDoors.sessionAt} 走訪的就是這份 map）。 */
    private static boolean visitedFirst(SessionRecoveryState journal, UUID first, UUID second) {
        for (var record : journal.flushedRecords().values()) {
            if (record.sessionUuid().equals(first)) return true;
            if (record.sessionUuid().equals(second)) return false;
        }
        return false;
    }

    /** 塌縮流程對這個 session 的簿記（{@code CollapseService.Track}；反射，本 mod 自己的欄位）。 */
    @SuppressWarnings("unchecked")
    private static Object track(MinecraftServer server, UUID sid) {
        var service = ((Map<MinecraftServer, ?>) M4CandidateTestAccess.get(dev.quantumchamber.collapse.CollapseService.class, "INSTANCES")).get(server);
        var track = ((Map<UUID, ?>) M4CandidateTestAccess.get(service, "tracks")).get(sid);
        if (track == null) throw new GameTestException("塌縮流程沒有這個 session 的簿記：" + sid);
        return track;
    }

    /**
     * 啟用中或供電時的保護：power state 不是 OFF、比較器 11、艙體不可寫，原生 setter 拆不掉 Controller、registry 仍有這座艙。
     * T4B Step 0（T4A 審查 M-4）：先記下狀態再試拆；對照不成立時立即以具名錯因丟出（{@code PERMANENT_SEAL_RELEASED_WHILE_PROTECTED}：試拆之前就已不受保護；
     * {@code PERMANENT_SEAL_DISMANTLED_WHILE_PROTECTED}：試拆真的拆掉了），不讓後續步驟以無關的錯因失敗。呼叫端在 {@code at} 內，丟出時 hooks 先釋放。
     */
    private static void protectedNow(net.minecraft.server.world.ServerWorld world, dev.quantumchamber.chamber.ChamberFrame frame, UUID chamber, String step,
            Map<String, Boolean> witness) {
        var registry = ChamberRegistryState.get(world.getServer()).registry();
        var pos = frame.controllerPos();
        var power = power(registry, chamber);
        int comparator = M7RearmGameTests.comparator(world, frame);
        boolean writable = ChamberProtectionService.get().mayMutate(world, pos.down(3));
        boolean registered = registry.records().containsKey(chamber);
        if (power == null || power == ChamberPowerState.OFF || comparator != 11 || writable || !registered)
            throw new GameTestException("PERMANENT_SEAL_RELEASED_WHILE_PROTECTED：" + step + " 應受保護，試拆之前就不成立：power=" + power + " comparator=" + comparator
                    + " 可寫=" + writable + " 已登記=" + registered + " witness=" + witness);
        boolean removed = world.setBlockState(pos, Blocks.AIR.getDefaultState()) || !world.getBlockState(pos).isOf(ModBlocks.CHAMBER_CONTROLLER);
        if (removed || !registry.records().containsKey(chamber))
            throw new GameTestException("PERMANENT_SEAL_DISMANTLED_WHILE_PROTECTED：" + step + " 原生 setter 拆掉了受保護的 Controller：已登記="
                    + registry.records().containsKey(chamber) + " witness=" + witness);
        witness.put(step, true);
    }

    private static ChamberPowerState power(dev.quantumchamber.chamber.ChamberRegistry registry, UUID chamber) {
        var record = registry.records().get(chamber);
        return record == null ? null : record.powerState();
    }

    @FunctionalInterface interface Dismantled { void accept(int tick, SessionRecoveryRecord sealed); }

    /**
     * 以 {@code reason} 的永久封存 fixture 封住已登記的艙，停用並斷電，3 tick 之後（OFF 已核對）以原生 setter 拆除 Controller，交出拆除的 tick 與封存列。
     * 任一步不成立時記下 witness 並失敗。
     */
    static SessionRecoveryRecord releaseAndDismantle(TestContext context, DormantOrigin origin, UUID chamber, SealedReason reason, int registered,
            M2CorridorGameTests.TestHooks hooks, Map<String, Boolean> witness, Dismantled next) {
        var server = context.getWorld().getServer(); var world = context.getWorld(); var frame = origin.frame;
        var registry = ChamberRegistryState.get(server).registry();
        var sealed = M5GameTestSupport.sealedFixture(server, M4CandidateTestAccess.origin(chamber, frame.controllerPos()), Map.of(UUID.randomUUID(), true), reason,
                origin.owned);
        context.assertTrue(new ChamberLifecycleService(registry).setEnabled(chamber, false), "管理員停用原艙");
        context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
        at(context, registered + 3, hooks, () -> {
            witness.put("releasedToOff", power(registry, chamber) == ChamberPowerState.OFF);
            witness.put("dismantled", world.setBlockState(frame.controllerPos(), Blocks.AIR.getDefaultState()) && !registry.records().containsKey(chamber));
            context.assertTrue(!witness.containsValue(false), "永久封存的解除與拆除：" + witness);
            next.accept(registered + 3, sealed);
        });
        return sealed;
    }

    /** 在原處重新放 Controller（朝向同原艙）並恢復供電，以 Controller 的刷新登記成新的原艙；回傳新的 UUID（沒有登記時 null）。 */
    static UUID rebuild(TestContext context, dev.quantumchamber.chamber.ChamberFrame frame) {
        var world = context.getWorld();
        var pos = frame.controllerPos();
        context.assertTrue(world.setBlockState(pos, ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, frame.outwardFacing())),
                "原地重建 Controller");
        context.setBlockState(DormantOrigin.POWER, Blocks.REDSTONE_BLOCK);
        new ChamberPowerCoordinator().refresh(world, pos);
        return world.getBlockEntity(pos) instanceof dev.quantumchamber.chamber.ChamberControllerBlockEntity controller ? controller.chamberUuid() : null;
    }

    /**
     * 封存列與各 ledger 的磁碟證據：journal 檔中這個 SID 的列（SNBT 與 SHA-256），projection／allocation／discovery 等 {@code quantumchamber_} 資料檔的 SHA-256
     * （registry 與 journal 本身除外：registry 會因 OFF 與移除而改寫，journal 只比對這一列），以及 HOME 收據目錄的檔名。
     */
    record Evidence(String row, Map<String, String> files) {
        static final String ABSENT = "ABSENT";

        static Evidence of(MinecraftServer server, UUID sid) {
            var data = server.getSavePath(WorldSavePath.ROOT).resolve("data");
            var files = new TreeMap<String, String>();
            try (Stream<Path> list = Files.list(data)) {
                for (var file : list.sorted().toList()) {
                    var name = file.getFileName().toString();
                    if (Files.isDirectory(file)) {
                        if (name.equals("quantumchamber_home_receipts")) try (Stream<Path> receipts = Files.list(file)) {
                            files.put(name + "/", String.join(",", receipts.map(entry -> entry.getFileName().toString()).sorted().toList()));
                        }
                        continue;
                    }
                    if (!name.startsWith("quantumchamber_") || name.equals("quantumchamber_chambers.dat") || name.equals(SessionRecoveryState.STATE_ID + ".dat")) continue;
                    files.put(name, sha256(Files.readAllBytes(file)));
                }
                return new Evidence(diskRow(data.resolve(SessionRecoveryState.STATE_ID + ".dat"), sid), files);
            } catch (IOException failure) { throw new IllegalStateException("讀不到磁碟證據", failure); }
        }

        private static String diskRow(Path journal, UUID sid) throws IOException {
            var rows = NbtIo.readCompressed(journal, NbtSizeTracker.ofUnlimitedBytes()).getCompound("data").getList("Records", NbtElement.COMPOUND_TYPE);
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.getCompound(i);
                if (row.containsUuid("SessionUuid") && row.getUuid("SessionUuid").equals(sid)) return row + " sha256=" + sha256(bytes(row));
            }
            return ABSENT;
        }

        private static byte[] bytes(NbtCompound row) throws IOException {
            var out = new ByteArrayOutputStream();
            try (var data = new DataOutputStream(out)) { NbtIo.write(row, data); }
            return out.toByteArray();
        }

        private static String sha256(byte[] bytes) {
            try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
            catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
        }
    }
}
