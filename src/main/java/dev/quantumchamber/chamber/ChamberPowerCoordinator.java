package dev.quantumchamber.chamber;

import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.universe.DimensionRole;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 將實際電位、原艙保護及 session 返還序列化。 */
public final class ChamberPowerCoordinator {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    private static final ThreadLocal<Deferred> DEFERRED = new ThreadLocal<>();
    private static final ThreadLocal<Set<RefreshTarget>> REFRESHING = ThreadLocal.withInitial(LinkedHashSet::new);
    /**
     * T7-1：B 分支協調失敗的 WARN 去重（這座 B → 最近一次的原因）；成功一次就移除。只在 server thread 使用。T7-2（T7-1 品質審查 Q-M2）：key 是維度 key 加座標，不持有
     * {@code ServerWorld}（動態宇宙卸載或同一個 JVM 關掉世界之後不留住世界物件）；原因只用例外類別名（訊息可能每次不同）。
     */
    private static final java.util.Map<EntryFailureKey, String> ENTRY_FAILURES = new java.util.HashMap<>();
    /**
     * M9 T4、T5：外觀維護寫入失敗的 WARN 去重（這座 Controller 的哪一種寫入 → 最近一次的例外類別名）；成功一次就移除。種類：原艙分支的「門板拼圖」「外殼轉換」，兩個分支的「燈號」，
     * 投影分支的「投影的外觀維護」（條件判斷）、「投影的門板拼圖」「投影的外殼轉換」（M9 T6 Step 0，T5 品質席 Q-M2、Q-M8）；M10 加上原艙分支的「外裝甲轉換」
     * （P2 的「即時等級」在 P3 移除：登記等級的判定寫登記檔，不當成外觀）。key 不持有世界物件（同 {@link #ENTRY_FAILURES}），
     * 只在 server thread 使用。
     */
    private static final java.util.Map<AppearanceFailureKey, String> APPEARANCE_FAILURES = new java.util.HashMap<>();
    /**
     * M9 T4（spec 5.3「同一次刷新的核實與 Dead 判定共用一次端點核對」、plan [P-6]）：投影分支這一次刷新的端點核對。{@link #refreshNow} 設定、{@link #refreshEntry} 讀取；
     * {@code refreshEntry} 的簽章不變（testmod 的 {@code M7EntryCoordinatorMixin} 以原簽章攔它計數），所以經這個 ThreadLocal 交給它。巢狀刷新另一座 Controller 時保存、
     * 還原前一個值。只在 server thread 使用。
     */
    private static final ThreadLocal<EntryCheck> ENTRY_CHECK = new ThreadLocal<>();
    private final ChamberActivationService activation = new ChamberActivationService();

    public void refresh(ServerWorld world, BlockPos controllerPos) {
        Objects.requireNonNull(world, "world");
        if (!world.getServer().isOnThread()) throw new IllegalStateException("供電協調必須在 server thread 執行");
        Deferred deferred = DEFERRED.get();
        if (deferred != null) {
            deferred.pending.add(new RefreshTarget(world, controllerPos.toImmutable()));
            return;
        }
        var target = new RefreshTarget(world, controllerPos.toImmutable());
        var refreshing = REFRESHING.get();
        if (!refreshing.add(target)) return;
        // M9 spec 3.3：一次刷新沒有走到 start 時清掉出發被拒提示的去重紀錄（StartRejectionNotices）。提示的記帳丟出例外時只記 DEBUG（spec 3.4），
        // 不能讓這座 Controller 卡在 REFRESHING，也不能蓋掉 refreshNow 的原例外（T8 審查 M-1）。
        try { StartRejectionNotices.beginRefresh(world, controllerPos); }
        catch (RuntimeException failure) { LOGGER.debug("出發被拒的提示：刷新開始的記帳丟出例外（不影響刷新）：{}", failure.toString()); }
        try {
            refreshNow(world, controllerPos);
        } finally {
            refreshing.remove(target);
            if (refreshing.isEmpty()) REFRESHING.remove();
            try { StartRejectionNotices.endRefresh(world, controllerPos); }
            catch (RuntimeException failure) { LOGGER.debug("出發被拒的提示：刷新結束的記帳丟出例外（不影響刷新）：{}", failure.toString()); }
        }
    }

    private void refreshNow(ServerWorld world, BlockPos controllerPos) {
        if (world.getServer().getWorld(world.getRegistryKey()) != world) return;
        ChamberProtectionService.get().requireReconciliation(world, controllerPos);
        var chunk = world.getChunkManager().getWorldChunk(controllerPos.getX() >> 4, controllerPos.getZ() >> 4);
        if (chunk == null || !(chunk.getBlockEntity(controllerPos) instanceof ChamberControllerBlockEntity controller)
                || controller.isRemoved() || controller.getWorld() != world || !controller.getPos().equals(controllerPos)) return;
        var block = chunk.getBlockState(controllerPos);
        if (!block.isOf(ModBlocks.CHAMBER_CONTROLLER) || !controller.getCachedState().equals(block)) return;
        if (!ChamberRedstoneService.powerNeighborhoodLoaded(world, controllerPos)) return;
        boolean powered = world.isReceivingRedstonePower(controllerPos);
        controller.setWasPowered(powered);
        controller.setPowerInitialized(true);
        controller.markDirty();
        var role = DimensionRole.fromVanillaKey(world.getRegistryKey());
        if (role.isEmpty() && ChamberCollapsePort.projections().projectionControllerAt(world.getServer(), world.getRegistryKey(), controllerPos)) {
            // M5 spec §9.3：動態世界的 Controller 依投影保護索引判定（經 ChamberCollapsePort，F4b-3 Step 0），不看 block entity 的 instanceKind。instanceKind 寫回 PROJECTION
            // 只是把判定結果記在 block entity 上（與 M1 走廊投影的 Controller 一致；ORIGIN 專屬的發光、維護手勢與 session 守門因此一併不適用），不是判定依據。
            // M7 T7-1：在索引裡（含 PENDING）→ B 分支（refreshEntry）：只有已核實的入口 B 會啟動回程，未核實的仍是比較器 0；不 registerOrigin、不寫 registry、
            // 不寫 B 的 chamber UUID、不做 ORIGIN 尾段的量子膜正規化、正常路徑不記 log。
            if (controller.instanceKind() != ChamberInstanceKind.PROJECTION) {
                controller.setInstanceKind(ChamberInstanceKind.PROJECTION);
                controller.markDirty();
            }
            // M9 T4（plan [P-6]）：這一次刷新的端點核對只做一次，refreshEntry 的核實、燈號的 Dead 判定與外觀維護共用。
            var entry = new EntryCheck(world, controller);
            var previous = ENTRY_CHECK.get();
            ENTRY_CHECK.set(entry);
            ChamberState next;
            try {
                next = refreshEntry(world, controller, powered);
            } finally {
                if (previous == null) ENTRY_CHECK.remove();
                else ENTRY_CHECK.set(previous);
            }
            changeState(world, controller, next);
            var projection = new ChamberFrame(controllerPos, block.get(ChamberControllerBlock.FACING));
            // M9 spec 5.2 第 2(b) 點、6.1.6：已核實或 Dead Chamber、結構有效、bounds 已載入的投影補寫門板位置、外殼轉成合金與燈條（外觀維護集中在
            // maintainProjectionAppearance，testmod 可暫停）。這裡的 appearance 只接條件判斷丟出的例外；拼板與外殼轉換各自在 maintainProjectionAppearance 裡另有一次 appearance。
            appearance(world, controllerPos, "投影的外觀維護", () -> {
                if (entry.verifiedOrDead() && boundsLoaded(world, projection)
                        && new ChamberDetector().validate(new WorldChamberBlockView(world), projection).valid()) maintainProjectionAppearance(world, projection);
            });
            // M9 spec 5.3：燈號寫在 changeState 之後；Dead 只在 next＝INVALID 時看。
            writeLamp(world, controller, ChamberLamp.lamp(next, next == ChamberState.INVALID && entry.dead()));
            DepartureCue.refreshed(world, controller, projection, next, controller::activationBlocked,
                    () -> new ChamberActivationService().evaluateEntryReadiness(world, controller));
            return;
        }
        if (role.isEmpty() || controller.instanceKind() != ChamberInstanceKind.ORIGIN) {
            settle(world, controller, ChamberState.INVALID);
            return;
        }
        var state = ChamberRegistryState.get(world.getServer());
        state.requireHealthy();
        var registry = state.registry();
        var frame = new ChamberFrame(controllerPos, block.get(ChamberControllerBlock.FACING));
        var existing = registry.findOrigin(world.getRegistryKey().getValue(), role.get(), frame).orElse(null);
        // 1.3.3 S17：控制器沒有識別碼、登記檔有這座艙時先認領；載入同步也走這裡，返還的身分核對因此等得到。
        if (existing != null) ChamberRecordRepair.adopt(world, controller, existing);
        if ((controller.chamberUuid() != null && (existing == null || !controller.chamberUuid().equals(existing.chamberUuid())))
                || (existing != null && (controller.chamberUuid() == null || existing.destroyed()
                || existing.instanceKind() != ChamberInstanceKind.ORIGIN))) {
            settle(world, controller, ChamberState.INVALID);
            return;
        }
        // 停電返還不依賴 shell 完整；只有新註冊及資格掃描需要整個 bounds 已載入。
        boolean loaded = boundsLoaded(world, frame);
        // M10 P3（spec 3.3、[D-2]）：登記等級在身分核對之後、外殼轉換與 reconcile 之前判定。第一次登記併進登記本身（ChamberTierJudgment.register，以 11 或 7 登記）；
        // 已登記的在紀錄不是 POWERED 而且這次有電時判定（ChamberTierJudgment.refresh）。外裝甲轉換只看這次的判定結果（tier.convertsArmor）。
        var probe = tierFacts(world, frame);
        ChamberTierJudgment.Outcome tier;
        if (existing == null) {
            if (!powered || !loaded || !new ChamberDetector().validate(new WorldChamberBlockView(world), frame).valid()) {
                settle(world, controller, ChamberState.INVALID);
                return;
            }
            var registration = ChamberTierJudgment.register(registry, world.getRegistryKey().getValue(), role.get(), frame, probe,
                    other -> ChamberRecordRepair.reclaim(world, registry, other, controllerPos));
            if (registration.result().status() != ChamberRegistrationResult.Status.CREATED) {
                settle(world, controller, ChamberState.INVALID);
                return;
            }
            controller.setChamberUuid(registration.result().chamberUuid());
            controller.markDirty();
            registry.setPowerState(registration.result().chamberUuid(), ChamberPowerState.POWERED);
            ChamberRegistryState.flushAfterChange(world.getServer());
            tier = registration.outcome();
        } else {
            tier = ChamberTierJudgment.refresh(registry, existing.chamberUuid(), powered, probe);
        }
        // M9 spec 5.2 第 2(a) 點：已登記（含本次剛登記）、bounds 已載入、結構有效的原艙補寫門板位置（只改 panel，不影響門的開關與量子膜）。
        appearance(world, controllerPos, "門板拼圖", () -> {
            if (loaded && new ChamberDetector().validate(new WorldChamberBlockView(world), frame).valid()) DoorPanels.assemble(world, frame);
        });
        var gateway = ChamberSessions.gateway();
        // 外殼轉換的條件 (1)～(4) 這次都成立（外裝甲轉換沿用同一個判斷，spec 4.1）。
        boolean[] shellConverts = {false};
        // M9 spec 6.1.5（[D-33]、[D-35]）：外殼轉換。身分核對與新登記之後、reconcile 之前，所以新登記的艙在登記的同一次刷新轉好、解除永久封存的那一次刷新就轉（reconcile 以
        // 同樣的即時條件解除）。條件 (1) registry 有紀錄而且沒有 destroyed（上面的身分核對已排除不符與 destroyed，這裡再讀一次紀錄）、(2) bounds 已載入、(3) 結構有效、(4) 見
        // convertsOriginShell。寫入丟出只記 WARN，不擋協調（結構判定接受基岩，不轉也能用）。
        appearance(world, controllerPos, "外殼轉換", () -> {
            if (!loaded || !new ChamberDetector().validate(new WorldChamberBlockView(world), frame).valid()) return;
            var record = registry.records().get(controller.chamberUuid());
            if (record == null || record.destroyed()) return;
            var chamber = record.chamberUuid();
            if (!convertsOriginShell(ChamberSessions.localPresence(world, controllerPos), record.powerState(), powered, record.enabled(),
                    () -> gateway.permanentlySealedOnly(world.getServer(), chamber))) return;
            shellConverts[0] = true;
            int written = ShellTargets.convert(world, frame);
            if (written > 0) LOGGER.info("艙體 {} 的外殼轉成自適應合金：寫入 {} 格（world={} pos={}）", chamber, written, world.getRegistryKey().getValue(), controllerPos);
        });
        // M10 P2、P3（spec 4.1）：外裝甲轉換。條件：上面外殼轉換的條件都成立，而且這次刷新的登記等級判定（spec 3.3）得到 11、判定時外裝甲裡有基岩（判成 11 時外框範圍
        // 已載入、外裝甲成立）。不看登記紀錄本身，所以 OFF 期間過期的 11 不會觸發；判成 11 那次外殼轉換的條件不成立（例如紀錄是 UNKNOWN、RETURNING，或 presence 不是
        // NONE）時這次不轉，等下一次轉成通電判定時再轉（只影響外觀）。外殼轉換丟出時照樣轉（各自一次 appearance、各自的 WARN 去重 key）；寫入丟出只記 WARN。
        appearance(world, controllerPos, "外裝甲轉換", () -> {
            if (!shellConverts[0] || !tier.convertsArmor()) return;
            int written = ArmorConversion.convert(world, frame);
            if (written > 0) LOGGER.info("艙體 {} 的外裝甲轉成自適應合金：寫入 {} 格（world={} pos={}）", controller.chamberUuid(), written,
                    world.getRegistryKey().getValue(), controllerPos);
        });
        // 這一次協調最後讀到的 presence（讀取丟出或回 null 時是 null）：量子膜的正規化沿用它，不再讀一次（F6-0，F5-2 quality Nit）。
        ChamberSessionGateway.Presence[] observed = {null};
        ChamberState next = reconcile(registry, controller.chamberUuid(), powered, controller.chamberState(),
                () -> loaded ? activation.evaluateReadiness(world, controller)
                        : new ArmAttemptResult(false, ChamberState.INVALID, List.of(), Set.of(ArmAttemptResult.Failure.INVALID_STRUCTURE)),
                new SessionActions() {
                    @Override public boolean activationBlocked() { return controller.activationBlocked(); }
                    @Override public boolean heldByStart() { return controller.heldByStart(); }
                    @Override public void setHeldByStart(boolean held) { controller.setHeldByStart(held); }
                    @Override public boolean candidateRetryRequiresLow() { return controller.candidateRetryRequiresLow(); }
                    @Override public void clearCandidateRetryRequiresLow() { controller.clearCandidateRetryRequiresLow(); }
                    @Override public boolean rearmRequiresPlayerClose() { return controller.rearmRequiresPlayerClose(); }
                    @Override public boolean permanentlySealedOnly() { return gateway.permanentlySealedOnly(world.getServer(), controller.chamberUuid()); }
                    @Override public ChamberSessionGateway.Presence presence() {
                        observed[0] = null;
                        return observed[0] = ChamberSessions.localPresence(world,controller.getPos());
                    }
                    @Override public ChamberSessionGateway.StartResult start(List<UUID> participants) {
                        // M9 spec 3.3：被拒時依原因提示艙內參與者（只讀；回傳值照舊）。
                        return StartRejectionNotices.observe(world, controller, participants, () -> gateway.start(world, controller, participants));
                    }
                    @Override public boolean returnToOrigin() { return gateway.returnToOrigin(world, controller); }
                });
        changeState(world, controller, next);
        if (!controller.isRemoved() && controller.getWorld() == world
                && chunk.getBlockEntity(controllerPos) == controller && chunk.getBlockState(controllerPos).equals(block)
                && controller.getCachedState().equals(block)
                && registry.findOrigin(world.getRegistryKey().getValue(), role.get(), frame)
                        .filter(record -> record.chamberUuid().equals(controller.chamberUuid())).isPresent()) {
            ChamberProtectionService.get().completeReconciliation(registry, controller.chamberUuid());
            if (loaded) normalizeOwnerlessMembrane(world, frame, controller.chamberUuid(), observed[0]);
        }
        // M9 spec 5.3、[D-17]：燈號寫在保護協調與量子膜正規化之後。上面的事後核對拿的是開頭讀下的 block，燈號若先寫，核對會失敗、保護協調不完成。
        writeLamp(world, controller, ChamberLamp.lamp(next, false));
        // 要斷電才能再試的艙、地獄與終界的艙（1.8.1 S2），以及地形開不出新宇宙的世界（1.8.0 S2），關門不會出發。
        DepartureCue.refreshed(world, controller, frame, next, () -> controller.activationBlocked() || controller.candidateRetryRequiresLow()
                        || dev.quantumchamber.candidate.SourceWorldSupport.wrongDimension(world)
                        || dev.quantumchamber.candidate.SourceWorldSupport.blocksDeparture(world.getServer()),
                () -> activation.evaluateReadiness(world, controller));
    }

    /** M9 T4：只算得出 INVALID 的分支（{@code changeState} 之後寫燈號 0；spec 5.3 的 :74、:85、:92、:97）。 */
    private static void settle(ServerWorld world, ChamberControllerBlockEntity controller, ChamberState next) {
        changeState(world, controller, next);
        writeLamp(world, controller, ChamberLamp.lamp(next, false));
    }

    /**
     * M9 spec 5.3、[D-17]：燈號的唯一寫入點（{@code M9AppearanceWriteGuardTest} 守門）。目前方塊的 {@code lamp} 與 {@code lamp} 不同才寫一次，與 ChamberState 有沒有改變無關；
     * 同方塊換狀態，block entity 保留、cachedState 跟著更新（原版 {@code WorldChunk.setBlockState}）。以 {@link DoorPanels#FLAGS} 寫：不通知鄰格、不做形狀更新，
     * 貼著 Controller 的 observer 不會觸發、相鄰紅石線不重算；比較器仍讀 block entity 的 ChamberState。在 {@code authorizedMutation(world, pos, …)} 內寫（已登記原艙
     * 與 COMPLETE 投影的 Controller 受保護）。Controller 已移除、換了 block entity 或不是 Controller 時不寫。寫入丟出時只記 WARN（{@link #appearance}），不擋協調。
     */
    private static void writeLamp(ServerWorld world, ChamberControllerBlockEntity controller, int lamp) {
        var pos = controller.getPos();
        appearance(world, pos, "燈號", () -> {
            if (controller.isRemoved() || controller.getWorld() != world || world.getBlockEntity(pos) != controller) return;
            var current = world.getBlockState(pos);
            if (!current.isOf(ModBlocks.CHAMBER_CONTROLLER) || current.get(ChamberControllerBlock.LAMP) == lamp) return;
            ChamberProtectionService.get().authorizedMutation(world, pos, () -> world.setBlockState(pos, current.with(ChamberControllerBlock.LAMP, lamp), DoorPanels.FLAGS));
        });
    }

    /**
     * M9 plan [P-4]：協調器投影分支的外觀維護寫入集中在這裡（T4：門板拼圖；T5：spec 6.1.6 的外殼轉換與燈條；不含燈號）。呼叫端已確認投影已核實或是 Dead Chamber、bounds 已載入、
     * 結構有效；已核實與 Dead Chamber 都要求投影端點合法，其中包含 projection ledger 與索引是 COMPLETE（{@code HomeEndpointAuthority.inspectEntry}），所以 PENDING 不會走到這裡
     * （交給寫入器）。testmod 的 {@code ProjectionAppearancePauseMixin} 在開頭依座標取消它（V19、V26 的「暫停協調器對投影的外觀維護」），所以簽章固定。外殼轉換寫了格時記一則 INFO。
     * <p>M9 T6 Step 0（T5 品質席 Q-M2）：拼板與外殼轉換各自一次 {@link #appearance}（種類「投影的門板拼圖」「投影的外殼轉換」，各自的 WARN 去重 key），與原艙分支一致：拼板持續丟出時
     * 外殼照轉，反之亦然。
     */
    private static void maintainProjectionAppearance(ServerWorld world, ChamberFrame frame) {
        var controllerPos = frame.controllerPos();
        appearance(world, controllerPos, "投影的門板拼圖", () -> DoorPanels.assemble(world, frame));
        appearance(world, controllerPos, "投影的外殼轉換", () -> {
            int written = ShellTargets.convert(world, frame);
            if (written > 0) LOGGER.info("投影艙的外殼轉成自適應合金：寫入 {} 格（world={} pos={}）", written, world.getRegistryKey().getValue(), controllerPos);
        });
    }

    /**
     * M10 P3（spec 3.1、3.3）：登記等級判定讀世界的接線（{@link ChamberTierJudgment.WorldFacts}）。外框範圍（11×11×11）的 chunk 只查詢、不載入；外裝甲 553 格以
     * {@link ArmorJudgment#judge} 讀；本體以 {@code validate} 判定。只在判定時機成立時才被呼叫（{@link ChamberTierJudgment}），平常的刷新不多讀。
     */
    private static ChamberTierJudgment.WorldFacts tierFacts(ServerWorld world, ChamberFrame frame) {
        return new ChamberTierJudgment.WorldFacts() {
            @Override public boolean advancedBoundsLoaded() { return boundsLoaded(world, ChamberTierGeometry.bounds(frame, ChamberTier.ADVANCED)); }
            @Override public ArmorJudgment armor() { return ArmorJudgment.judge(world::getBlockState, frame); }
            @Override public boolean bodyValid() { return new ChamberDetector().validate(new WorldChamberBlockView(world), frame).valid(); }
        };
    }

    /**
     * M9 spec 6.1.5 的條件 (4)（純函式，[D-33]）：
     * <ul>
     * <li>(4a) presence 是 NONE（同艙任何一端都沒有旅程），而且 registry 記的 power state 是 OFF 或 POWERED；</li>
     * <li>(4b) 與 M7 v1.6 D 解除（{@link #releasesPermanentSeal}）相同的即時條件：這次刷新讀到的實際電位 LOW、紀錄已停用、只剩已 checked 的永久封存。不讀 registry 記的 power state
     *     （可能是旅程開始之前留下的 OFF，v1.2 技術席 T2-M1），也不另判 presence（只剩永久封存時 presence 是 COLLAPSE 或 BUSY，[Ctl-fix2-2]）。先看停用與電位，不成立時不查 journal。</li>
     * </ul>
     * 其他（旅程中、還沒解除的永久封存、返還未完成）都不轉。
     */
    static boolean convertsOriginShell(ChamberSessionGateway.Presence presence, ChamberPowerState recorded, boolean powered, boolean enabled,
                                       BooleanSupplier permanentlySealedOnly) {
        Objects.requireNonNull(presence, "presence");
        if (presence == ChamberSessionGateway.Presence.NONE && (recorded == ChamberPowerState.OFF || recorded == ChamberPowerState.POWERED)) return true;
        return releasesPermanentSeal(powered, enabled, permanentlySealedOnly);
    }

    /**
     * 外觀維護寫入（{@code kind}：見 {@link #APPEARANCE_FAILURES} 的種類清單）：丟出的例外只記 WARN（以 Controller 的位置、寫入的種類與例外類別去重，成功一次就清），不往外丟，供電協調照常完成
     * （刷新在 Controller 的排程刻與 neighbor update 裡，丟出會讓 server 停止）。
     */
    private static void appearance(ServerWorld world, BlockPos controllerPos, String kind, Runnable write) {
        var key = new AppearanceFailureKey(world.getRegistryKey(), controllerPos.toImmutable(), kind);
        try {
            write.run();
            APPEARANCE_FAILURES.remove(key);
        } catch (RuntimeException failure) {
            var reason = failure.getClass().getName();
            if (!reason.equals(APPEARANCE_FAILURES.put(key, reason)))
                LOGGER.warn("艙體的外觀維護寫入失敗（{}），不影響這次協調、下一次刷新再試：world={} pos={}", kind, world.getRegistryKey().getValue(), controllerPos, failure);
        }
    }

    /**
     * M5 spec §10.6 :613（F5-2）：找不到所屬 session、卻帶著量子膜的原艙門（例如終局之後、改門之前 crash），在協調完這座原艙之後交給塌縮流程，排入下一個 tick 正規化為一般開門
     * （{@link ChamberCollapsePort.Membranes}；chamber 不 import collapse）。只在 ORIGIN 分支、艙體的 chunk 都已載入（{@code loaded}）時讀門；門的 25 格有任何一格帶著量子膜，而且
     * presence 不是 COLLAPSE／PASSAGE／BUSY（{@link #normalizesOwnerless}）時才交出。MEASURED（含 DORMANT）的艙也包含在內（presence 是 ACTIVE 或 UNKNOWN）。有 COLLAPSING、SEALED、
     * PASSAGE_READY 的艙由該 session 的門邏輯負責，這裡不交出，塌縮流程套用時也再排除一次；BUSY（同艙其他端的旅程擁有門）這裡也不交出。排入、套用與 log 都在塌縮流程；這裡不寫門、
     * 不丟出例外（刷新在 Controller 的排程刻與 neighbor update 裡）。
     * <p>{@code presence} 是同一次 {@link #reconcile} 最後讀到的值（F6-0，F5-2 quality Nit：不再讀第二次）。協調裡的 {@code start}、{@code returnToOrigin} 只會讓 presence 在非塌縮的
     * presence（NONE、ARMING、ACTIVE、RETURNING、UNKNOWN）之間改變，不會變成或離開 COLLAPSE／PASSAGE，所以用它判斷與協調之後再讀一次的結果相同（F6-1 Step 0 補上 UNKNOWN，F6-0
     * quality Minor 2：durable 是 ARMING 但沒有 runtime 時、DORMANT 的 MEASURED 都是 UNKNOWN）。presence 是 BUSY 時，reconcile 讀到後先行 return，不呼叫 {@code start}、
     * {@code returnToOrigin}，所以協調之後仍是 BUSY，不會離開 BUSY。讀不到時（{@code null}；{@link #reconcile} 已以同一個原因記 WARN）略過，下一次刷新再判斷。
     */
    private static void normalizeOwnerlessMembrane(ServerWorld world, ChamberFrame frame, UUID chamber, ChamberSessionGateway.Presence presence) {
        boolean membrane = doorHasMembrane(world, frame);
        if (presence == null) {
            if (membrane) LOGGER.debug("艙體 {} 的量子膜正規化略過：這次協調讀不到 presence，下一次刷新再判斷", chamber);
            return;
        }
        if (!normalizesOwnerless(presence, membrane)) return;
        try {
            ChamberCollapsePort.membranes().normalizeOwnerless(world, frame, chamber);
        } catch (RuntimeException failure) {
            LOGGER.warn("艙體 {} 的量子膜正規化沒有排入（塌縮流程丟出例外），下一次刷新再試", chamber, failure);
        }
    }

    /**
     * M5 spec §10.6 :613 的條件（純函式，F5-2）：門帶著量子膜，而且 presence 不是 {@code COLLAPSE}／{@code PASSAGE}（COLLAPSING、SEALED、PASSAGE_READY 的 session 自己擁有門）
     * 也不是 {@code BUSY}（同艙其他端的旅程擁有門；M7 spec §6 :190：其他端 busy 不取得門控制權）時，才交給塌縮流程正規化。
     * 每次刷新都以這座艙的門實際讀到的 {@code doorHasMembrane} 呼叫（F6-0，F5-2 quality Nit：門沒有量子膜的那一半也是 production 的路徑）。
     */
    static boolean normalizesOwnerless(ChamberSessionGateway.Presence presence, boolean doorHasMembrane) {
        Objects.requireNonNull(presence, "presence");
        return doorHasMembrane && presence != ChamberSessionGateway.Presence.BUSY && presence != ChamberSessionGateway.Presence.COLLAPSE && presence != ChamberSessionGateway.Presence.PASSAGE;
    }

    /**
     * 原艙門的 25 格（區域 x、y 1..5，z 0）有任何一格是帶著量子膜（sealed 或 passable）的 bulkhead；呼叫前門的 chunk 必須已載入（只查詢、不載入）。:613 的正規化（這裡）與塌縮流程的
     * 原艙門（{@code collapse} 的 {@code OriginDoors}）共用這一份（F6-0，F5-2 quality Minor 2；collapse 可以 import chamber，反過來不行）。
     */
    public static boolean doorHasMembrane(ServerWorld world, ChamberFrame frame) {
        for (int y = 1; y <= 5; y++) for (int x = 1; x <= 5; x++) {
            var state = world.getBlockState(ChamberGeometry.localToWorld(frame, x, y, 0));
            if (state.isOf(ModBlocks.QUANTUM_BULKHEAD) && QuantumBulkheadBlock.membrane(state).isMembrane()) return true;
        }
        return false;
    }

    /**
     * 一座原艙的協調，回傳 Controller 該顯示的 {@link ChamberState}。reconcile 本身不直接讀世界、不直接改 Controller、不寫門；它自己寫 registry，經 {@code readiness} 與
     * {@link SessionActions} 的副作用如下（F6-0 更正，F5-2 quality Minor 1：原本寫「純函式」；F6-1 Step 0 再更正，F6-0 spec N-1：原本寫「不讀世界、不改 Controller」，但 production
     * 的 {@code readiness} 會讀世界，{@code setHeldByStart} 寫的是 Controller 的 block entity）：
     * <ul>
     * <li>registry 的 power state：依下方規則以 {@code setPowerState} 寫入 POWERED、RETURNING 或 OFF（協調失敗時一律 RETURNING）。</li>
     * <li>{@code readiness}：資格的預覽，只在需要時呼叫（production 讀世界評估資格，{@code ChamberActivationService.evaluateReadiness}）。</li>
     * <li>{@link SessionActions}：讀 {@code presence}（返還成功之後再讀一次）、{@code activationBlocked} 與 {@code heldByStart}；呼叫 {@code returnToOrigin} 與 {@code start}
     *     （會讓 session 返還或開始）；寫回 {@code heldByStart} 記號（production 寫在 Controller 的 block entity，見下方 R2 M5）。</li>
     * <li>協調丟出例外時記一則 WARN（保留返還保護，回 ARMED）。</li>
     * </ul>
     * M5 的塌縮狀態（spec §10.7）：presence 為 {@code COLLAPSE} 或 {@code PASSAGE} 時不走 pending／needsReturn、不呼叫 {@code returnToOrigin}；power state 只設 POWERED（已供電而且
     * enabled）或 RETURNING（不設 OFF，保護維持）；比較器是 {@code PASSAGE}＋已供電＋enabled 時 {@link ChamberState#PASSAGE}（15），其餘 {@link ChamberState#ARMED}（11）。
     * <p>R2 M5（spec §10.7 :634）：presence 為 NONE、目前是 ARMED 時，只有這座艙上一次協調由 {@code start} 回 ARMED_ONLY／STARTED 留下的 ARMED（M1.2 的 adapter：沒有 session，
     * 持續高電位不重複啟動）才保持。其他 ARMED（活動 session、M5 的 COLLAPSE、返還未完成或協調失敗時的保護）在 presence 回到 NONE 之後都已過時——例如 M5 的終局不經這裡的返還
     * 路徑——比照明確返還成功之後重新評估資格，不再卡在 11。記號在 Controller 的 block entity 上、不寫入 NBT（{@link SessionActions#heldByStart}，F6-0：原本是整個 JVM 共用的
     * static 集合）：每次協調先讀出並清除，只有這一次再由 start 留下 ARMED（或依記號保持）時才重新記下，所以 presence 一旦不是 NONE、或結果不是這種 ARMED 就不再保持；block entity
     * 重新建立（重啟、chunk 重新載入、同一個 JVM 內重開 server）時記號是 false，存下的 ARMED 一律重新評估。production 的 session gateway 的 {@code start} 只回 STAGING／REJECTED，
     * 所以 production 的記號恆為 false。
     * <p>M7 spec v1.6：
     * <ul>
     * <li>A（latch）：{@link SessionActions#rearmRequiresPlayerClose} 為真時，在未知 preset 要求斷電的檢查之後、資格預覽之前回 IDLE（比較器 3），不呼叫
     *     {@code readiness} 與 {@code start}。DISABLED（INVALID）、ACTIVE（ARMED）、ARMING（READY）的判斷在它之前，順序不變；斷電不清 latch。</li>
     * <li>D（永久封存的最小解除路徑）：presence 為 {@code COLLAPSE} 或 {@code BUSY}、原艙已停用、實際電位 LOW，而且 {@link SessionActions#permanentlySealedOnly}
     *     時，power state 設為 OFF、回 INVALID（比較器 0），之後照既有流程核對並解除保護；重新供電或啟用時回到上方的既有保護。PASSAGE 不適用。</li>
     * </ul>
     */
    static ChamberState reconcile(ChamberRegistry registry, UUID uuid, boolean powered, ChamberState current,
                                  Supplier<ArmAttemptResult> readiness, SessionActions sessions) {
        // R2 M5：先取出上一次的記號並清除，這一次只有再由 start 回 ARMED_ONLY／STARTED（或依記號保持）時才重新記下。
        boolean heldByStart = sessions.heldByStart();
        sessions.setHeldByStart(false);
        var record = registry.records().get(uuid);
        if (record == null || record.destroyed() || record.instanceKind() != ChamberInstanceKind.ORIGIN) return ChamberState.INVALID;
        try {
            // production僅在exact原艙及完整供電鄰域已核實後進入此方法。
            if(!powered)sessions.clearCandidateRetryRequiresLow();
            var presence = Objects.requireNonNull(sessions.presence(), "presence");
            if (presence == ChamberSessionGateway.Presence.BUSY) {
                if (releasesPermanentSeal(powered, record.enabled(), sessions::permanentlySealedOnly)) return releasePermanentSeal(registry, uuid);
                registry.setPowerState(uuid,powered && record.enabled() ? ChamberPowerState.POWERED : ChamberPowerState.RETURNING);
                return ChamberState.ARMED;
            }
            if (presence == ChamberSessionGateway.Presence.COLLAPSE || presence == ChamberSessionGateway.Presence.PASSAGE) {
                if (presence == ChamberSessionGateway.Presence.COLLAPSE && releasesPermanentSeal(powered, record.enabled(), sessions::permanentlySealedOnly))
                    return releasePermanentSeal(registry, uuid);
                // M5 塌縮狀態（spec §10.7）：不走 pending／needsReturn、不呼叫 returnToOrigin（斷電等即時訊號由塌縮流程處理）。
                boolean poweredAndEnabled = powered && record.enabled();
                registry.setPowerState(uuid, poweredAndEnabled ? ChamberPowerState.POWERED : ChamberPowerState.RETURNING);
                return presence == ChamberSessionGateway.Presence.PASSAGE && poweredAndEnabled ? ChamberState.PASSAGE : ChamberState.ARMED;
            }
            boolean pending = record.powerState() == ChamberPowerState.RETURNING
                    || record.powerState() == ChamberPowerState.UNKNOWN
                    || presence == ChamberSessionGateway.Presence.RETURNING
                    || presence == ChamberSessionGateway.Presence.UNKNOWN;
            if (pending || !powered || !record.enabled()) {
                boolean needsReturn = pending || presence != ChamberSessionGateway.Presence.NONE
                        || record.powerState() != ChamberPowerState.OFF && (!powered || current == ChamberState.ARMED);
                if (needsReturn) {
                    registry.setPowerState(uuid, ChamberPowerState.RETURNING);
                    if (!sessions.returnToOrigin()) return ChamberState.ARMED;
                    // 明確返還成功後才允許解除保護；復電也要重新評估資格。
                    current = ChamberState.INVALID;
                    presence = Objects.requireNonNull(sessions.presence(), "presence");
                    if (presence != ChamberSessionGateway.Presence.NONE) {
                        registry.setPowerState(uuid, ChamberPowerState.RETURNING);
                        return ChamberState.ARMED;
                    }
                    registry.setPowerState(uuid, powered ? ChamberPowerState.POWERED : ChamberPowerState.OFF);
                }
                if (!powered) return ChamberState.INVALID;
            }
            registry.setPowerState(uuid, ChamberPowerState.POWERED);
            if (!record.enabled()) return ChamberState.INVALID;
            if (presence == ChamberSessionGateway.Presence.ACTIVE) return ChamberState.ARMED;
            if (presence == ChamberSessionGateway.Presence.ARMING) return ChamberState.READY;
            if(sessions.candidateRetryRequiresLow())return ChamberState.IDLE;
            // M7 spec v1.6 A：取消或回家之後要玩家親手重新關門才再出發。
            if(sessions.rearmRequiresPlayerClose())return ChamberState.IDLE;
            var preview = readiness.get();
            if (!preview.accepted()) return preview.readiness();
            if (sessions.activationBlocked()) return ChamberState.IDLE;
            if (current == ChamberState.ARMED && heldByStart) return holdArmed(sessions);
            return switch (Objects.requireNonNull(sessions.start(preview.participantUuids()), "start result")) {
                case ARMED_ONLY, STARTED -> holdArmed(sessions);
                case STAGING -> ChamberState.READY;
                case REJECTED -> ChamberState.READY;
            };
        } catch (RuntimeException failure) {
            registry.setPowerState(uuid, ChamberPowerState.RETURNING);
            LOGGER.warn("艙體 {} 的 session 協調失敗，保留返還保護", uuid, failure);
            return ChamberState.ARMED;
        }
    }

    /**
     * M7 T7-1（T7 設計稿第 2 節）：已確認投影 B 的 Controller 的協調（{@link #refreshNow} 在投影索引認得這個位置時呼叫）。組 {@link EntryActions} 交給純函式
     * {@link #reconcileEntry}；不呼叫 {@link #reconcile}、不讀寫 registry、不 registerOrigin、不寫 B 的 chamber UUID、不做 ORIGIN 尾段的量子膜正規化。
     * 協調丟出例外時回 ARMED（比較器 11），以這座 B 的位置加原因去重記一則 WARN；正常路徑不記 log（M5 的 recognition 與 W4／W6 斷言沒有提到投影 Controller 的 log）。
     * <p>重試記號是 B 的 Controller block entity 的 {@code candidateRetryRequiresLow}（NBT {@code CandidateRetryRequiresLow}）：出發時 A 不合格或檢查逾時由 session 端設下
     * （投影艙電路 spec 4.4）。照原規則清：checked ARMING 時由 {@link #releaseEntryRetry}、B 斷電時由這裡（{@link #reconcileEntry} 開頭）、玩家親手關門時由門 adapter
     * （只限 PROJECTION）。A 的候選旗標語意不變。
     */
    private static ChamberState refreshEntry(ServerWorld world, ChamberControllerBlockEntity controller, boolean powered) {
        var key = new EntryFailureKey(world.getRegistryKey(), controller.getPos().toImmutable());
        // M9 T4（plan [P-6]）：refreshNow 交下的這一次刷新的端點核對；沒有交下（或不是這座 Controller）時自己建一份。
        var shared = ENTRY_CHECK.get();
        var entry = shared != null && shared.controller == controller ? shared : new EntryCheck(world, controller);
        try {
            var next = reconcileEntry(powered, new EntryActions() {
                @Override public ChamberSessionGateway.Presence presence() { return ChamberSessions.localPresence(world, controller.getPos()); }
                @Override public boolean verified() { return entry.verified(); }
                @Override public boolean retryRequiresReclose() { return controller.candidateRetryRequiresLow(); }
                @Override public void clearRetry() { controller.clearCandidateRetryRequiresLow(); }
                @Override public boolean latched() { return controller.rearmRequiresPlayerClose(); }
                @Override public boolean activationBlocked() { return controller.activationBlocked(); }
                @Override public ArmAttemptResult readiness() { return new ChamberActivationService().evaluateEntryReadiness(world, controller); }
                @Override public ChamberSessionGateway.StartResult start(List<UUID> participants) {
                    // M9 spec 3.3：同原艙；testmod 攔 entryStart 時 gateway 沒有記下原因，不提示。
                    return StartRejectionNotices.observe(world, controller, participants, () -> entryStart(world, controller, participants));
                }
                @Override public boolean returnToEntry() { return entryReturn(world, controller); }
            });
            ENTRY_FAILURES.remove(key);
            return next;
        } catch (RuntimeException failure) {
            var reason = failure.getClass().getName();
            if (!reason.equals(ENTRY_FAILURES.put(key, reason)))
                LOGGER.warn("投影 B 的 Controller 協調失敗，比較器暫時顯示 11、不啟動也不取消：world={} pos={}", world.getRegistryKey().getValue(), controller.getPos(), failure);
            return ChamberState.ARMED;
        }
    }

    /**
     * M7 T7-1（T7 設計稿 2.3，spec §6 :190、§11 :323、plan :381）：B 的 local 比較器對照表（純函式）。開頭先依實際 LOW 清重試記號（比照 A 的 {@link #reconcile}）。
     * <ul>
     * <li>UNKNOWN：已核實 11、未核實 0（M-1），不啟動。</li>
     * <li>ARMING（自己的列 ARMING）：有電 7；沒電時 {@link EntryActions#returnToEntry}（取消），回 true 時 0、否則 11。</li>
     * <li>ACTIVE（SUPERPOSITION、MEASURED）：有電 11；沒電時同上（選定的列 {@code returnToEntry} 不寫、回 false）。</li>
     * <li>RETURNING、COLLAPSE：11，不取消（收尾與 B 端續行屬 session manager 與 HomePassage）。PASSAGE：有電 15、沒電 11，不取消。</li>
     * <li>BUSY（同艙其他端）：已核實 11、未核實 0，不啟動。</li>
     * <li>NONE：未核實（含原艙已拆除的 Dead Chamber）或沒電 0；之後依序：重試記號 3 → latch 3 → 資格預覽不通過回預覽的狀態 → {@code activationBlocked} 3 → start（STAGING、REJECTED 7；ARMED_ONLY、
     *     STARTED 11）。</li>
     * </ul>
     */
    static ChamberState reconcileEntry(boolean powered, EntryActions actions) {
        if (!powered) actions.clearRetry();
        var presence = Objects.requireNonNull(actions.presence(), "presence");
        return switch (presence) {
            case UNKNOWN, BUSY -> actions.verified() ? ChamberState.ARMED : ChamberState.INVALID;
            case ARMING -> powered ? ChamberState.READY : lowCancel(actions);
            case ACTIVE -> powered ? ChamberState.ARMED : lowCancel(actions);
            case RETURNING, COLLAPSE -> ChamberState.ARMED;
            case PASSAGE -> powered ? ChamberState.PASSAGE : ChamberState.ARMED;
            case NONE -> startEntry(powered, actions);
        };
    }

    /** B 斷電取消未選定的列：{@code returnToEntry} 回 true（已沒有旅程）時 0，否則 11。 */
    private static ChamberState lowCancel(EntryActions actions) {
        return actions.returnToEntry() ? ChamberState.INVALID : ChamberState.ARMED;
    }

    /** presence 為 NONE 的 B：電位 → 記號 → latch → 資格預覽 → {@code activationBlocked} → start（對應 {@link #reconcile} 的次序與 spec v1.6 A :432）。 */
    private static ChamberState startEntry(boolean powered, EntryActions actions) {
        if (!actions.verified() || !powered) return ChamberState.INVALID;
        if (actions.retryRequiresReclose()) return ChamberState.IDLE;
        if (actions.latched()) return ChamberState.IDLE;
        var preview = Objects.requireNonNull(actions.readiness(), "readiness");
        if (!preview.accepted()) return preview.readiness();
        if (actions.activationBlocked()) return ChamberState.IDLE;
        return switch (Objects.requireNonNull(actions.start(preview.participantUuids()), "start result")) {
            case STAGING, REJECTED -> ChamberState.READY;
            case ARMED_ONLY, STARTED -> ChamberState.ARMED;
        };
    }

    /** B 分支的啟動呼叫點（session gateway 的 {@code start}；對 PROJECTION 改派 HOME 入場）。testmod 的 opt-in 鉤子攔這裡。 */
    private static ChamberSessionGateway.StartResult entryStart(ServerWorld world, ChamberControllerBlockEntity controller, List<UUID> participants) {
        return ChamberSessions.gateway().start(world, controller, participants);
    }

    /** B 分支的斷電取消呼叫點（session gateway 的 {@code returnToOrigin}，B 走 HOME 分支）。testmod 的 opt-in 鉤子攔這裡。 */
    private static boolean entryReturn(ServerWorld world, ChamberControllerBlockEntity controller) {
        return ChamberSessions.gateway().returnToOrigin(world, controller);
    }

    /** T7-1（設計稿 3.4）：checked ARMING 之後清 B 的重試記號（session manager 呼叫）。只對 PROJECTION 的 Controller 動作；ORIGIN 一律不動（A 的候選旗標只在實際 LOW 時清）。 */
    public static void releaseEntryRetry(ChamberControllerBlockEntity controller) {
        if (controller != null && controller.instanceKind() == ChamberInstanceKind.PROJECTION) controller.clearCandidateRetryRequiresLow();
    }

    /**
     * M7 spec v1.6 D：原艙已停用、實際電位 LOW，而且這座艙只剩已 checked 的永久封存（先看停用與電位，條件不成立時不查 journal）。{@link #reconcile} 的解除與 M9 外殼轉換的
     * (4b)（{@link #convertsOriginShell}）共用這一份（M9 T6 Step 0，T5 品質席 Q-M4）。
     */
    private static boolean releasesPermanentSeal(boolean powered, boolean enabled, BooleanSupplier permanentlySealedOnly) {
        return !powered && !enabled && permanentlySealedOnly.getAsBoolean();
    }

    /** M7 spec v1.6 D：解除保護（power state 設為 OFF，比較器 0）；封存列原樣保留，核對與解除保護照 {@code refreshNow} 的既有流程。 */
    private static ChamberState releasePermanentSeal(ChamberRegistry registry, UUID uuid) {
        registry.setPowerState(uuid, ChamberPowerState.OFF);
        return ChamberState.INVALID;
    }

    /** R2 M5：記下這座艙的 ARMED 來自 start（{@link SessionActions#setHeldByStart}），回 ARMED。 */
    private static ChamberState holdArmed(SessionActions sessions) {
        sessions.setHeldByStart(true);
        return ChamberState.ARMED;
    }

    /** 最外層交易結束後才依最終世界狀態合併刷新，finally 保證巢狀 guard 釋放。 */
    public static <T> T deferActivation(Supplier<T> action) {
        Objects.requireNonNull(action, "action");
        if (DEFERRED.get() != null) return action.get();
        Deferred deferred = new Deferred();
        DEFERRED.set(deferred);
        try {
            return action.get();
        } finally {
            DEFERRED.remove();
            for (var target : deferred.pending) new ChamberPowerCoordinator().refresh(target.world, target.pos);
        }
    }

    static boolean activationDeferred() { return DEFERRED.get() != null; }

    private static boolean boundsLoaded(ServerWorld world, ChamberFrame frame) {
        return boundsLoaded(world, ChamberGeometry.bounds(frame));
    }

    /**
     * M10 P2（spec 3.1）：{@code bounds} 涵蓋的 chunk 都已載入（只查詢、不載入）。本體 bounds 走上面的 frame 版本；高階艙的外框範圍以
     * {@code ChamberTierGeometry.bounds(frame, ADVANCED)} 傳入。
     */
    private static boolean boundsLoaded(ServerWorld world, BlockBox bounds) {
        for (int x = bounds.getMinX() >> 4; x <= bounds.getMaxX() >> 4; x++) {
            for (int z = bounds.getMinZ() >> 4; z <= bounds.getMaxZ() >> 4; z++) {
                if (world.getChunkManager().getWorldChunk(x, z) == null) return false;
            }
        }
        return true;
    }

    private static void changeState(ServerWorld world, ChamberControllerBlockEntity controller, ChamberState next) {
        if (controller.chamberState() == next) return;
        controller.setChamberState(next);
        controller.markDirty();
        world.updateComparators(controller.getPos(), ModBlocks.CHAMBER_CONTROLLER);
    }

    /**
     * {@link #reconcile} 對一座原艙的 session 與 Controller 的讀寫。實作只有 {@code refreshNow} 的 Controller 接線與 JUnit 的 fake；每個方法都是 abstract（F6-1 Step 0，F6-0
     * quality Minor 1：原本 {@code activationBlocked}、{@code heldByStart}、{@code setHeldByStart} 是回 false、什麼都不做的 default 方法，拿掉接線的 override 仍能編譯、JUnit 也
     * 全綠），漏接任何一個都在編譯期失敗。
     */
    interface SessionActions {
        /** Controller 是否因門切換的 rollback 失敗而禁止啟動（production 經 {@link ChamberControllerBlockEntity#activationBlocked}，寫入 NBT）。 */
        boolean activationBlocked();
        /**
         * R2 M5 的記號（{@link #reconcile}）：目前的 ARMED 是上一次協調由 {@code start} 回 ARMED_ONLY／STARTED 留下的。production 經 Controller 的 block entity 讀寫
         * （{@link ChamberControllerBlockEntity#heldByStart}，不寫入 NBT）；新的 block entity 是 false。
         */
        boolean heldByStart();
        /** 寫回 {@link #heldByStart}（每次協調先寫 false，只有 start 留下或依記號保持 ARMED 時寫 true）。 */
        void setHeldByStart(boolean held);
        boolean candidateRetryRequiresLow();
        void clearCandidateRetryRequiresLow();
        /**
         * M7 spec v1.6 A 的 latch（production 經 {@link ChamberControllerBlockEntity#rearmRequiresPlayerClose}，寫入 NBT）。協調只讀不清：清除只在玩家親手關門的路徑。
         * T5～T7 也只經這組 API 檢查 latch。
         */
        boolean rearmRequiresPlayerClose();
        /** M7 spec v1.6 D：這座艙只剩已 checked 的永久封存（production 經 {@link ChamberSessionGateway#permanentlySealedOnly}）。 */
        boolean permanentlySealedOnly();
        ChamberSessionGateway.Presence presence();
        ChamberSessionGateway.StartResult start(List<UUID> participants);
        boolean returnToOrigin();
    }

    /** M7 T7-1：B 分支（{@link #reconcileEntry}）對一座已確認投影 B 的 session 與 Controller 的讀寫；全部 abstract。 */
    interface EntryActions {
        ChamberSessionGateway.Presence presence();
        boolean verified();
        boolean retryRequiresReclose();
        void clearRetry();
        boolean latched();
        boolean activationBlocked();
        ArmAttemptResult readiness();
        ChamberSessionGateway.StartResult start(List<UUID> participants);
        boolean returnToEntry();
    }
    /**
     * M9 T4（spec 5.3、plan [P-6]）：投影分支一次刷新的端點核對（{@link ChamberSessionGateway#entryStatus}），第一次需要時才查、之後沿用，所以每次刷新至多查一次。
     * 查詢丟出的例外也沿用：{@link #verified} 照舊丟出（{@link #refreshEntry} 依原規則記 WARN、回 ARMED），{@link #dead} 與 {@link #verifiedOrDead} 視為未核實。
     */
    private static final class EntryCheck {
        private final ServerWorld world;
        final ChamberControllerBlockEntity controller;
        private ChamberSessionGateway.EntryVerdict verdict;
        private RuntimeException failure;

        EntryCheck(ServerWorld world, ChamberControllerBlockEntity controller) {
            this.world = world;
            this.controller = controller;
        }

        private ChamberSessionGateway.EntryVerdict verdict() {
            if (failure != null) throw failure;
            if (verdict == null) {
                try {
                    verdict = Objects.requireNonNull(ChamberSessions.gateway().entryStatus(world, controller), "entryStatus");
                } catch (RuntimeException unreadable) {
                    failure = unreadable;
                    throw unreadable;
                }
            }
            return verdict;
        }

        /** 已核實（{@code refreshEntry} 的 {@code verified()}）；查詢丟出時照樣丟出。 */
        boolean verified() { return verdict() == ChamberSessionGateway.EntryVerdict.VERIFIED; }

        /** Dead Chamber（燈號 5 的判定）；查詢丟出時視為不是。 */
        boolean dead() { return safe() == ChamberSessionGateway.EntryVerdict.DEAD; }

        /** 外觀維護的條件：已核實或 Dead Chamber（spec 5.2 第 2(b) 點）；查詢丟出時視為未核實。 */
        boolean verifiedOrDead() { return safe() != ChamberSessionGateway.EntryVerdict.UNVERIFIED; }

        private ChamberSessionGateway.EntryVerdict safe() {
            try { return verdict(); }
            catch (RuntimeException unreadable) { return ChamberSessionGateway.EntryVerdict.UNVERIFIED; }
        }
    }
    private static final class Deferred { final Set<RefreshTarget> pending = new LinkedHashSet<>(); }
    private record RefreshTarget(ServerWorld world, BlockPos pos) { }
    /** T7-2（Q-M2）：{@link #ENTRY_FAILURES} 的 key（維度 key 與座標，不持有世界物件）。 */
    private record EntryFailureKey(net.minecraft.registry.RegistryKey<net.minecraft.world.World> world, BlockPos pos) { }
    /** M9 T4：{@link #APPEARANCE_FAILURES} 的 key（維度 key、座標與寫入的種類，不持有世界物件）。 */
    private record AppearanceFailureKey(net.minecraft.registry.RegistryKey<net.minecraft.world.World> world, BlockPos pos, String kind) { }
}
