package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M5GameTestSupport.at;
import static dev.quantumchamber.gametest.M5GameTestSupport.cleanupFixtures;
import static dev.quantumchamber.gametest.M5GameTestSupport.moveInside;
import static dev.quantumchamber.gametest.M5GameTestSupport.moveOutside;
import static dev.quantumchamber.gametest.M5GameTestSupport.whenTicks;
import static dev.quantumchamber.gametest.M5UniverseSupport.PREPARE_WAIT_TICKS;
import static dev.quantumchamber.gametest.M5UniverseSupport.collapsedToUniverse;
import static dev.quantumchamber.gametest.M5UniverseSupport.openOrigin;
import static dev.quantumchamber.gametest.M5UniverseSupport.prepared;
import static dev.quantumchamber.gametest.M5UniverseSupport.sealedWith;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberPowerState;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.CollapseService;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.collapse.SealedReason;
import dev.quantumchamber.gametest.M5GameTestSupport.DormantOrigin;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.IntFunction;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.apache.logging.log4j.Level;

/**
 * M9 T12（spec 4、V13、V14、V23；plan Task 12）：原地重建的接管 fixture。全部以正式入口建立（M5 的 DORMANT 收據、正式塌縮、終局 API、斷電協調、創造模式拆除的
 * {@code dismantleOrigin}、原地放 Controller 再由協調器登記），不偽造 ledger 以外的狀態：
 * <ol>
 * <li>原艙 X（{@link DormantOrigin}）以 NEW 正式塌縮到宇宙 U，依 {@link Old} 停在三種投影之一；</li>
 * <li>以終局 API 結束 X 的這一趟，P 走出艙外；</li>
 * <li>斷電、協調到 OFF，以創造模式拆除的正式入口 {@code dismantleOrigin} 拆掉 X 的 Controller（registry 移除 X）；之後呼叫端可以替 X 留 journal 列（{@code oldRows}）；</li>
 * <li>同一位置、同一朝向重建 Y（放 Controller、供電、協調器登記，新 UUID）。</li>
 * </ol>
 * 之後 test 以 {@link #depart} 讓 Y 選 EXISTING U 出發（DORMANT 收據，P 由艙外進入）。U 的 chunk 由 {@code forceProjectionChunks} 保持載入；U 的原生存檔 checkpoint 從一開始就由探針
 * 記下（{@link Stage#checkpoints}，X 的那一次也在裡面，Y 的從 {@link Stage#checkpointBase} 起算）。
 */
final class M9TakeoverFixture {
    /** 接管的 INFO 開頭（production 的字句，寫成字面）。 */
    static final String TAKEOVER_INFO = "接管舊外殼：";
    /** 投影艙第一次出現的 INFO 開頭（M8 T12A 的 {@code ProjectionArrival}）。 */
    static final String ARRIVAL_INFO = "投影艙第一次出現";
    /** 到達 EXISTING 的 title key（字面）。 */
    static final String ARRIVED_EXISTING = "message.quantumchamber.m5.arrived_existing";

    private M9TakeoverFixture() {}

    /** X 在宇宙 U 留下的投影。 */
    enum Old {
        /** X 的準備完成：ledger 是 COMPLETE、Controller 在（第一次寫入、checkpoint、COMPLETE 都完成）。 */
        COMPLETE,
        /** 只有 PENDING、Controller 在：X 的第一次寫入完成之後，原生存檔 checkpoint 受控失敗一次 → SEALED(PROJECTION_FAILED)，COMPLETE 沒有寫成。 */
        PENDING_CONTROLLER_PRESENT,
        /** 只有 PENDING、Controller 不在：X 寫 PENDING 之後，預載範圍的 entity storage 被保留，第一次寫入之前就結束。 */
        PENDING_CONTROLLER_ABSENT
    }

    /** {@link #rebuilt} 交給 test 的狀態。{@code tick} 是交出時的 test tick；{@code checkpointBase} 是交出時探針已記下的 checkpoint 數。 */
    record Stage(TestContext context, M2CorridorGameTests.TestHooks hooks, DormantOrigin origin, ServerWorld universe, UniverseId id, UUID old, UUID rebuilt,
            M5TestHooks.ChunkCheckpointProbe checkpoints, AtomicReference<IntFunction<String>> observer, int checkpointBase, int tick) {
        /** 之後每一次 checkpoint 記下的觀察（預設是 X 那一趟的狀態）。 */
        void observe(IntFunction<String> observe) { observer.set(observe); }
        ChamberFrame frame() { return origin.frame; }
        MinecraftServer server() { return origin.server; }
        ServerPlayerEntity p() { return origin.player(); }
        SessionRecoveryState journal() { return SessionRecoveryState.get(origin.server); }
        LogCapture capture() { return origin.capture; }
        /** Y 的 checkpoint（{@link #checkpointBase} 之後的）。 */
        List<M5TestHooks.ChunkCheckpointProbe.Call> since(int base) {
            var calls = checkpoints.calls();
            return calls.subList(Math.min(base, calls.size()), calls.size());
        }
    }

    /** 不替 X 留任何 journal 列。 */
    static final BiConsumer<DormantOrigin, UUID> NO_ROWS = (origin, old) -> { };

    /** 見類別說明。{@code oldRows} 在拆除 X 之後、重建 Y 之前執行（替 X 留 journal 列，例如永久封存或進行中的列）。 */
    static void rebuilt(TestContext context, M2CorridorGameTests.TestHooks hooks, Old old, BiConsumer<DormantOrigin, UUID> oldRows, Consumer<Stage> then) {
        var origin = openOrigin(context, hooks);
        var world = context.getWorld(); var server = world.getServer(); var journal = SessionRecoveryState.get(server);
        var frame = origin.frame; var capture = origin.capture;
        collapsedToUniverse(context, origin, hooks, (resolved, universe, sidX, x, id) -> {
            M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            var observer = new AtomicReference<IntFunction<String>>(call -> M5GameTestSupport.state(journal, sidX));
            var checkpoints = M5GameTestSupport.installChunkCheckpointProbe(context, universe.getRegistryKey(), old == Old.PENDING_CONTROLLER_PRESENT ? 1 : 0,
                    call -> observer.get().apply(call), hooks);
            var hold = old == Old.PENDING_CONTROLLER_ABSENT ? M5GameTestSupport.holdEntityStorage(context, universe, M5GameTestSupport.preloadArea(frame), hooks) : null;
            var authorities = CollapseAuthorities.get(server);
            BooleanSupplier stopped = switch (old) {
                case COMPLETE -> () -> !prepared(capture, sidX).isEmpty();
                case PENDING_CONTROLLER_PRESENT -> () -> sealedWith(journal, sidX, SealedReason.PROJECTION_FAILED);
                case PENDING_CONTROLLER_ABSENT -> () -> status(authorities, x, id).equals("PENDING") && hold.hits() >= 3 && !controllerPresent(universe, frame);
            };
            whenTicks(context, resolved + 1, PREPARE_WAIT_TICKS, stopped, stoppedAt -> {
                String expected = old == Old.COMPLETE ? "COMPLETE" : "PENDING";
                boolean controller = controllerPresent(universe, frame);
                if (!status(authorities, x, id).equals(expected) || controller != (old != Old.PENDING_CONTROLLER_ABSENT))
                    throw new GameTestException("M9_T12_FIXTURE：X 在 U 的投影不是 " + old + "：ledger=" + status(authorities, x, id) + " controller=" + controller);
                // X 的這一趟以終局 API 結束（保留 U 與它的投影）。
                cleanupFixtures(server, List.of(sidX));
                if (hold != null) hold.release();
                moveOutside(origin.player(), frame);
                dismantle(context, origin, x);
                oldRows.accept(origin, x);
                var y = M7SealReleaseGameTests.rebuild(context, frame);
                if (y == null || y.equals(x)) throw new GameTestException("M9_T12_FIXTURE：原地重建沒有登記成新的艙：" + y);
                then.accept(new Stage(context, hooks, origin, universe, id, x, y, checkpoints, observer, checkpoints.calls().size(), (int) context.getTick()));
            }, () -> "M9_T12_FIXTURE：X 沒有停在 " + old + "：record=" + M5GameTestSupport.state(journal, sidX) + " ledger=" + status(authorities, x, id), hooks);
        });
    }

    /** 斷電、協調到 OFF，以創造模式拆除的正式入口（{@code dismantleOrigin}＋授權內移除 Controller）拆掉 X；registry 不再有 X。 */
    static void dismantle(TestContext context, DormantOrigin origin, UUID old) {
        var world = origin.world; var pos = origin.frame.controllerPos();
        var registry = ChamberRegistryState.get(origin.server).registry();
        context.setBlockState(DormantOrigin.POWER, Blocks.AIR);
        ChamberControllerBlock.refreshState(world, pos);
        var record = registry.records().get(old);
        if (record == null || record.powerState() != ChamberPowerState.OFF) throw new GameTestException("M9_T12_FIXTURE：X 斷電之後沒有協調到 OFF：" + record);
        boolean removed = new ChamberLifecycleService(registry).dismantleOrigin(M4CandidateTestAccess.origin(old, pos),
                () -> ChamberProtectionService.get().authorizedMutation(world, pos, () -> world.removeBlock(pos, false)));
        if (!removed || registry.records().containsKey(old) || !world.getBlockState(pos).isAir())
            throw new GameTestException("M9_T12_FIXTURE：拆除 X：removed=" + removed + " record=" + registry.records().get(old) + " block=" + world.getBlockState(pos));
    }

    /** X 的一筆非永久列：X 上的 DORMANT 收據（原參與者是不在線的隨機 UUID，所以不會被觸發）。回傳它的 SID（已加入 owned，收尾時移除）。 */
    static UUID activeRow(DormantOrigin origin, UUID old) {
        return origin.own(origin.receipt(old, Map.of(UUID.randomUUID(), true), true)).sessionUuid();
    }

    /** Y 選 EXISTING U 的 DORMANT 收據（{@code people} 的值是是否已返還；第一位是選門者），下一個 test tick P 由艙外進入。回傳 Y 這一趟的 SID。 */
    static UUID depart(Stage stage, Map<UUID, Boolean> people) {
        var receipt = stage.origin.own(M5GameTestSupport.existingReceipt(stage.server(), M4CandidateTestAccess.origin(stage.rebuilt, stage.frame().controllerPos()), people,
                stage.id));
        at(stage.context, stage.context.getTick() + 1, stage.hooks, () -> moveInside(stage.p(), stage.frame()));
        return receipt.sessionUuid();
    }

    /** 只有 P 的 {@link #depart}。 */
    static UUID depart(Stage stage) { return depart(stage, Map.of(stage.p().getUuid(), true)); }

    /** P 越過原艙門板的中線（test tick {@code tick} 在內側、下一個 tick 在外側），通道把他送到 U 的投影艙門口（比照 M5 的 {@code crossMidline}）。 */
    static void cross(Stage stage, int tick) {
        var p = stage.p(); var frame = stage.frame();
        at(stage.context, tick, stage.hooks, () -> M5GameTestSupport.standInDoorway(p, frame, 3.5, 1, 0.7, 0, 0, Vec3d.ZERO));
        at(stage.context, tick + 1, stage.hooks, () -> M5GameTestSupport.standInDoorway(p, frame, 3.5, 1, 0.3, 0, 0, Vec3d.ZERO));
    }

    // ---- 斷言 ----

    /** 這座艙在 {@code id} 的投影紀錄狀態；沒有時是 {@code ABSENT}，讀不到時是查詢的狀態。 */
    static String status(CollapseAuthorities authorities, UUID chamber, UniverseId id) {
        var lookup = authorities.projection(chamber, id);
        return lookup.value().map(entry -> entry.status().name()).orElse(lookup.status().name());
    }

    /** spec V13：(X,U) 是 SUPERSEDED、{@code SupersededBy}＝Y；(Y,U) 是 COMPLETE、與 X 同一位置（就是這座艙的位置與朝向）。 */
    static boolean takenOver(Stage stage) {
        var authorities = CollapseAuthorities.get(stage.server());
        var x = authorities.projection(stage.old, stage.id).value().orElse(null);
        var y = authorities.projection(stage.rebuilt, stage.id).value().orElse(null);
        var frame = stage.frame();
        return x != null && x.status() == ProjectionLedger.Entry.Status.SUPERSEDED && x.supersededBy().equals(Optional.of(stage.rebuilt))
                && y != null && y.status() == ProjectionLedger.Entry.Status.COMPLETE && y.site().equals(x.site())
                && y.controllerPos().equals(frame.controllerPos()) && y.outwardFacing() == frame.outwardFacing();
    }

    /** 接管之前：(X,U) 仍是 {@code oldStatus}，Y 在 U 沒有紀錄。 */
    static boolean untouched(Stage stage, ProjectionLedger.Entry.Status oldStatus) {
        var authorities = CollapseAuthorities.get(stage.server());
        return status(authorities, stage.old, stage.id).equals(oldStatus.name()) && status(authorities, stage.rebuilt, stage.id).equals("ABSENT");
    }

    /** 保護索引在這座艙的 Controller 位置唯一的紀錄（{@code ProjectionProtectionIndex.uniqueSite}，package-private，以反射讀；不唯一或沒有時為空）。 */
    @SuppressWarnings("unchecked")
    static Optional<ProjectionLedger.Entry> uniqueSite(Stage stage) {
        try {
            var method = ProjectionProtectionIndex.class.getDeclaredMethod("uniqueSite", RegistryKey.class, BlockPos.class);
            method.setAccessible(true);
            return (Optional<ProjectionLedger.Entry>) method.invoke(ProjectionProtectionIndex.get(stage.server()), stage.universe.getRegistryKey(),
                    stage.frame().controllerPos());
        } catch (ReflectiveOperationException failure) {
            throw new GameTestException("M9_T12_FIXTURE：讀不到 uniqueSite：" + failure);
        }
    }

    /** {@link #uniqueSite} 是 (Y,U) 的 COMPLETE。 */
    static boolean uniqueSiteIsRebuilt(Stage stage) {
        return uniqueSite(stage).filter(entry -> entry.chamberUuid().equals(stage.rebuilt) && entry.universeId().equals(stage.id)
                && entry.status() == ProjectionLedger.Entry.Status.COMPLETE).isPresent();
    }

    /** 刷新 U 的投影 Controller 之後，它以 Y 的端點核實（{@code inspectEntry} VALID）。 */
    static boolean verifiedForRebuilt(Stage stage) {
        ChamberControllerBlock.refreshState(stage.universe, stage.frame().controllerPos());
        var endpoint = new EntryEndpoint(stage.rebuilt, stage.id, stage.universe.getRegistryKey().getValue(), DimensionRole.OVERWORLD, stage.frame().controllerPos(),
                stage.frame().outwardFacing(), ChamberInstanceKind.PROJECTION);
        return HomeEndpointAuthority.inspectEntry(stage.server(), endpoint) == HomeEndpointAuthority.EntryStatus.VALID;
    }

    /** 這個 session 的接管 INFO 數。 */
    static int takeoverInfos(LogCapture capture, UUID sid) {
        return capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), TAKEOVER_INFO, sid.toString()).size();
    }

    /**
     * 這個 session 沒有呼叫 {@code ProjectionArrival}（沒有「投影艙第一次出現」的 INFO）。前提（M9 T13 Step 0，T12 規格席 M-3）：那則 INFO 只在第一次出現真的處置了什麼（有人死亡或移除了實體）
     * 時才記，所以只有在投影範圍內有玩家或實體時，「沒有這則 INFO」才證明沒有走第一次出現；目前的用法都有玩家站在 interior。
     */
    static boolean noArrival(LogCapture capture, UUID sid) {
        return capture.marked(Level.INFO, CollapseService.LOG_MARKER.getName(), ARRIVAL_INFO, sid.toString()).isEmpty();
    }

    /** 「準備完成」INFO 記的修復格數（「投影=REPAIR（寫入 N 格）」）；不是修復或沒有時為 -1。 */
    static int repairWritten(LogCapture capture, UUID sid) {
        var ready = prepared(capture, sid);
        if (ready.isEmpty()) return -1;
        var matcher = java.util.regex.Pattern.compile("投影=REPAIR（寫入 (\\d+) 格）").matcher(ready.getFirst().message());
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : -1;
    }

    /** 這個 session 的準備是修復（「準備完成」INFO 記的是「投影=REPAIR」，格數不拘；M9 T13 Step 0，T12 規格席 M-6：取代 {@code repairWritten(...) >= 0}）。 */
    static boolean wentRepair(LogCapture capture, UUID sid) { return repairWritten(capture, sid) >= 0; }

    static boolean controllerPresent(ServerWorld world, ChamberFrame frame) {
        return world.getBlockState(frame.controllerPos()).isOf(dev.quantumchamber.registry.ModBlocks.CHAMBER_CONTROLLER);
    }

    /** 把玩家移到投影區域座標 (x, y, z) 的位置（同一個世界或跨世界）。 */
    static void standAt(ServerPlayerEntity player, ServerWorld world, ChamberFrame frame, double x, double y, double z) {
        var at = ChamberSpaceCoordinates.position(frame, x, y, z);
        player.teleport(world, at.x, at.y, at.z, Set.of(), 0, 0);
        player.setVelocity(Vec3d.ZERO);
    }

    /**
     * spec 4.1 最後一點的既有不唯一（M9 T12 之前的 build 可能留下）：把 (Y,U) 的 PENDING 直接加進已確認的 projection ledger（記憶體中的 current 與 confirmed，檔案不動；比照
     * {@code M7ExploreFixture.mismatchStation}）。T12 起一般寫入的新 key 不能落在占用的位置（plan [P-7]），所以只能這樣造。回傳加入之後的已確認內容。
     */
    @SuppressWarnings("unchecked")
    static List<ProjectionLedger.Entry> legacySharedSite(Stage stage) {
        var authorities = CollapseAuthorities.get(stage.server());
        if (authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER)) throw new GameTestException("M9_T12_FIXTURE：投影 ledger 未確認");
        var slot = M4CandidateTestAccess.get(authorities, "projection");
        var original = M4CandidateTestAccess.get(slot, "current");
        var nbt = ((Function<Object, NbtCompound>) M4CandidateTestAccess.get(slot, "encode")).apply(original);
        var row = new NbtCompound();
        row.putUuid("ChamberUuid", stage.rebuilt);
        row.putUuid("UniverseId", stage.id.value());
        row.putString("Role", DimensionRole.OVERWORLD.name());
        var pos = stage.frame().controllerPos();
        row.putIntArray("ControllerPos", new int[] {pos.getX(), pos.getY(), pos.getZ()});
        row.putString("OutwardFacing", stage.frame().outwardFacing().name());
        row.putString("Status", ProjectionLedger.Entry.Status.PENDING.name());
        nbt.getList("Entries", NbtElement.COMPOUND_TYPE).add(row);
        var changed = ((Function<NbtCompound, Object>) M4CandidateTestAccess.get(slot, "decode")).apply(nbt);
        for (var field : List.of("current", "confirmed")) M4CandidateTestAccess.set(slot, field, changed);
        return authorities.confirmedProjections();
    }

    /** 在 U 的區域座標放一個裝了 {@code stacks} 的箱子（授權寫入）；回傳它的位置。 */
    static BlockPos chest(ServerWorld world, ChamberFrame frame, int x, int y, int z, List<net.minecraft.item.ItemStack> stacks) {
        var pos = dev.quantumchamber.chamber.ChamberGeometry.localToWorld(frame, x, y, z);
        ChamberProtectionService.get().authorizedMutation(() -> world.setBlockState(pos, Blocks.CHEST.getDefaultState(), 3));
        if (!(world.getBlockEntity(pos) instanceof net.minecraft.block.entity.ChestBlockEntity chest)) throw new GameTestException("M9_T12_FIXTURE：箱子沒有放好");
        for (int i = 0; i < stacks.size(); i++) chest.setStack(i, stacks.get(i).copy());
        return pos;
    }

    /** 箱子的內容（每格的物品與數量）；不是箱子時為 null。 */
    static List<String> contents(ServerWorld world, BlockPos pos) {
        if (!(world.getBlockEntity(pos) instanceof net.minecraft.block.entity.ChestBlockEntity chest)) return null;
        var result = new java.util.ArrayList<String>();
        for (int i = 0; i < chest.size(); i++) {
            var stack = chest.getStack(i);
            if (!stack.isEmpty()) result.add(i + ":" + stack.getItem() + "x" + stack.getCount());
        }
        return List.copyOf(result);
    }

    /** 另一位（創造模式、不受重力的）非旁觀玩家，站在 U 的區域座標 (x, y, z)；hooks 釋放時斷線。 */
    static ConnectedGameTestPlayer bystander(Stage stage, double x, double y, double z) {
        var connection = new ConnectedGameTestPlayer(stage.context.getWorld());
        stage.hooks.add(connection::close);
        var player = connection.player();
        player.changeGameMode(net.minecraft.world.GameMode.CREATIVE);
        player.setNoGravity(true);
        standAt(player, stage.universe, stage.frame(), x, y, z);
        return connection;
    }

    /** World 的 registry key（診斷用）。 */
    static String key(World world) { return world.getRegistryKey().getValue().toString(); }
}
