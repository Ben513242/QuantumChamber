package dev.quantumchamber.gametest;

import dev.quantumchamber.candidate.UniverseDiscoveryState;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessionGateway;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.CollapseBackoff;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.HomePassage;
import dev.quantumchamber.collapse.HomeRootFence;
import dev.quantumchamber.collapse.HomeTicketFaultFixture;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.collapse.UniverseAllocationLedger;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.RootReason;
import dev.quantumchamber.persistence.HomeSessionRecord.Selected;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.CanonicalHomeTarget;
import dev.quantumchamber.universe.DynamicDimensionBackend;
import dev.quantumchamber.universe.HomeTransferResult;
import dev.quantumchamber.universe.MaterializeResult;
import dev.quantumchamber.universe.TransferSafety;
import dev.quantumchamber.universe.UniverseLifecycleService;
import dev.quantumchamber.universe.UniverseRegistryState;
import dev.quantumchamber.universe.UniverseTransferAuthority.Decision;
import dev.quantumchamber.universe.UniverseTransferPoint;
import dev.quantumchamber.universe.UniverseTransferResult.NativeOutcome;
import dev.quantumchamber.universe.UniverseTransferResult.RollbackOutcome;
import dev.quantumchamber.universe.UniverseTransferService;
import dev.quantumchamber.universe.UniverseWorldDescriptor;
import dev.quantumchamber.universe.UnloadResult;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.resource.LifecycledResourceManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkStatus;
import org.apache.logging.log4j.Level;

/**
 * M7 T6 的 Passage 段（{@link M7HomePassageGameTests}）與 HomeDoor 段（{@link M7HomeDoorGameTests}）共用的 fixture 與 helper（T6-5 併入 T6-4 品質 M-7，controller 決定）。
 * T6-5 由 {@code M7HomePassageGameTests} 搬入：只把對 {@code M7HomePassageGameTests} 的限定名改成本類、把原本 private 的 {@code reload}／{@code chamberSnapshot}／
 * {@code healLedger}／{@code stores} 放寬為 package-private；同一筆另夾帶 T6-4 品質 M-4 與 T6-5 的改動（{@link Writes} 的 Crossed 分支、{@code failCrossed}、
 * {@code onCrossedWrite}、{@code probe}／{@link #unwatch}、刪 {@code failRemove}、第二趟先 {@code unwatch} 再裝探針）——T6-5 品質 M-4 指出原本「逐字搬入、語意不變」的說法
 * 不精確，T6-6 更正。對既有 Passage 案的語意沒有改變。兩個測試類別都只依賴本類，不再互相引用成員。T6-6 另加 {@link #restartAsNewInstance}
 * （T6-6 另加的 {@code Writes.failSeal} 沒有案使用，T6-6 fix1 品質 M-2 刪除），fixture 原生移動被拒時以 {@code M7_T65_FIXTURE_MOVE_REFUSED} 開頭（T6-5 品質 M-7），
 * fixture 建構子的前提以 {@code M7_T65_PRECONDITION} 開頭（T6-6 fix1 品質 M-3）。
 */
final class M7HomePassageSupport {
    private M7HomePassageSupport() {}
    /** {@link #moveLive} 的落點：B 艙內（返還的原位，艙體區域座標 (1,1,3)）與 A 艙外（門中央 (3,1,0) 再往外兩格，不進 A 艙）。 */
    static final int INSIDE_B = 0, OUTSIDE_A = 1;

    /** HomeEntry 的參與者以原生移動到 {@code world} 的落點 {@code spot}（{@link #INSIDE_B}／{@link #OUTSIDE_A}；速度歸零、確認原生傳送封包）。 */
    static void moveLive(M7HomeCorridorGameTests.HomeEntry e, int index, ServerWorld world, int where, String message) {
        var player = e.player(index);
        var cell = where == INSIDE_B ? ChamberGeometry.localToWorld(e.frame, 1, 1, 3) : ChamberGeometry.localToWorld(e.frame, 3, 1, 0).offset(e.frame.outwardFacing(), 2);
        var spot = Vec3d.ofBottomCenter(cell);
        e.c.assertTrue(new SessionTransferService().move(player, world, spot, Vec3d.ZERO, 0, 0) && player.getServerWorld() == world, "M7_T65_FIXTURE_MOVE_REFUSED：" + message);
        player.setVelocity(Vec3d.ZERO);
        try { e.f.players.get(index).confirmTeleport(); }
        catch (IllegalStateException none) { /* 沒有待確認的原生傳送封包 */ }
    }

    /** 列（current 與 checked）沒有 StopReason；否則以 {@code message} 失敗。 */
    static void requireNoStop(Dormant d, String message) {
        var current = d.journal.allSessions().get(d.sid);
        var row = d.row();
        if (row != null && row.home().stopReason().isPresent() || current instanceof HomeSessionRecord now && now.home().stopReason().isPresent())
            throw new GameTestException(message + "：row=" + row);
    }

    /** {@code /reload}（沿 {@code M7HomeSelectGameTests} :346）：直接呼叫 START／END_DATA_PACK_RELOAD 的 invoker（{@code HomeRootTickets} 經 START 關掉全部票、清空 retry）。 */
    static void reload(MinecraftServer server) {
        if (!(server.getResourceManager() instanceof LifecycledResourceManager resources)) throw new GameTestException("RELOAD_FIXTURE：resource manager 不是 LifecycledResourceManager");
        ServerLifecycleEvents.START_DATA_PACK_RELOAD.invoker().startDataPackReload(server, resources);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.invoker().endDataPackReload(server, resources, true);
    }

    /**
     * 艙體範圍（外擴一格）的方塊狀態，加上 Controller 以外的 block entity NBT（Controller 的狀態欄位由協調器維護，不是 PREPARE 的寫入；它的方塊狀態照樣比對）。
     * M9 T4（spec 第 13 節的精確替換）：方塊狀態先經 {@code M5GameTestSupport.withoutAppearance}，Controller 的 {@code lamp}、bulkhead 的 {@code panel} 與合金的
     * {@code deco}、{@code facing}（T6A 由 {@code strip} 換成這兩個）設成預設值（只這些屬性、只這三種方塊，其餘不變；這些值由協調器的外觀維護寫入，另以具名斷言核對，
     * V19、V20、V25）。{@link #snapshotDiff}
     * 比的是這裡存下的值，所以跟著用同一個正規化。
     */
    static Map<String, Object> chamberSnapshot(ServerWorld world, ChamberFrame frame) {
        var bounds = ChamberGeometry.bounds(frame);
        var snapshot = new TreeMap<String, Object>();
        for (var pos : BlockPos.iterate(bounds.getMinX() - 1, bounds.getMinY() - 1, bounds.getMinZ() - 1, bounds.getMaxX() + 1, bounds.getMaxY() + 1, bounds.getMaxZ() + 1)) {
            var key = pos.toShortString();
            snapshot.put(key, M5GameTestSupport.withoutAppearance(world.getBlockState(pos)));
            var entity = world.getBlockEntity(pos);
            if (entity != null && !pos.equals(frame.controllerPos())) snapshot.put(key + "#nbt", entity.createNbt(world.getRegistryManager()));
        }
        return snapshot;
    }

    /** 兩份 {@link #chamberSnapshot} 不同的格（最多 8 格，前 → 後），給失敗訊息用；相同時是空字串。 */
    static String snapshotDifference(Map<String, Object> before, Map<String, Object> after) {
        var keys = new java.util.TreeSet<>(before.keySet());
        keys.addAll(after.keySet());
        return keys.stream().filter(key -> !java.util.Objects.equals(before.get(key), after.get(key))).limit(8)
                .map(key -> key + "：" + before.get(key) + " → " + after.get(key)).collect(java.util.stream.Collectors.joining("；"));
    }

    /**
     * 測試收尾：投影 ledger 仍未確認時，清掉這個權威的收斂退避（testmod 反射）再收斂一次，讓失敗的案不把未確認的 ledger 留給之後的 batch（之後的 fixture 寫投影時會被拒）。
     * 讀取故障已移除或已用完時才會成功；仍未確認時不丟出（之後的案會以自己的前提失敗）。
     */
    static void healLedger(MinecraftServer server) {
        var authorities = CollapseAuthorities.get(server);
        if (!authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER)) return;
        ((CollapseBackoff) M4CandidateTestAccess.get(M4CandidateTestAccess.get(authorities, "projection"), "backoff")).reset();
        authorities.convergeIfNeeded(CollapseAuthorities.Authority.PROJECTION_LEDGER);
    }

    /** 這個 SID 在 canonical overworld 的原艙票 refs 數（R3-M2：既有 public helper {@code HomeTicketFaultFixture.count}，不依賴 T6-7 的錄製事件）。 */
    static int rootTickets(MinecraftServer server, UUID sid) { return HomeTicketFaultFixture.count(server.getOverworld(), sid); }

    /** checked（current＝flushed）的 PASSAGE_READY。 */
    static boolean ready(HomeSessionRecord row, SessionRecoveryState journal, UUID sid) {
        return row != null && row.sessionUuid().equals(sid) && row.state() == SessionState.PASSAGE_READY && row.equals(journal.allSessions().get(sid));
    }

    /** 全員已返還、租約已清（{@code HomeRootTickets} 的 PREPARE 授權同一條件）。 */
    static boolean settledRow(HomeSessionRecord row) {
        return row != null && row.spaceLeases().isEmpty() && row.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned);
    }

    /** 列不是 PASSAGE_READY（checked 或 current 都不是）；否則以 {@code message} 失敗。 */
    static void requireNoReady(Dormant d, String message) {
        var current = d.journal.allSessions().get(d.sid);
        var row = d.row();
        if (row != null && row.state() == SessionState.PASSAGE_READY || current instanceof HomeSessionRecord now && now.state() == SessionState.PASSAGE_READY)
            throw new GameTestException(message + "：row=" + row + " refs=" + rootTickets(d.server, d.sid));
    }

    /** B 門 25 格都是 {@code target}（開關與量子膜都相同）。 */
    static boolean doorIs(ServerWorld world, ChamberFrame frame, ChamberDoorService.DoorState target) {
        for (int y = 1; y <= 5; y++) for (int x = 1; x <= 5; x++) {
            var state = world.getBlockState(ChamberGeometry.localToWorld(frame, x, y, 0));
            if (!state.isOf(ModBlocks.QUANTUM_BULKHEAD) || state.get(QuantumBulkheadBlock.OPEN) != target.open() || QuantumBulkheadBlock.membrane(state) != target.membrane())
                return false;
        }
        return true;
    }

    /** 門 25 格的狀態：全部相同時是 {@code 開關/膜}，否則 {@code MIXED}（診斷用）。 */
    static String door(ServerWorld world, ChamberFrame frame) {
        String seen = null;
        for (int y = 1; y <= 5; y++) for (int x = 1; x <= 5; x++) {
            var state = world.getBlockState(ChamberGeometry.localToWorld(frame, x, y, 0));
            if (!state.isOf(ModBlocks.QUANTUM_BULKHEAD)) return "NOT_BULKHEAD";
            var cell = (state.get(QuantumBulkheadBlock.OPEN) ? "OPEN" : "CLOSED") + "/" + QuantumBulkheadBlock.membrane(state).name();
            if (seen == null) seen = cell; else if (!seen.equals(cell)) return "MIXED";
        }
        return seen;
    }

    /** 延遲 FULL（{@link M7HomeProbe#blockRootFull}）：hooks 釋放時撤銷。 */
    static void blockRootFull(UUID sid, int leases, M2CorridorGameTests.TestHooks hooks) {
        M7HomeProbe.blockRootFull(sid, leases);
        hooks.add(() -> M7HomeProbe.unblockRootFull(sid));
    }

    static Counts counts(UUID sid) { return new Counts(M7HomeProbe.homePassageTicks(sid), M7HomeProbe.homePassageAdvanced(sid)); }

    /** I-5、R3-M1：觀察窗口內 HomePassage 對這個 SID 持續推進（鉤子沒有取消、也通過 lastTick 守門）。 */
    static void requireAdvanced(TestContext c, UUID sid, Counts before, String window) {
        var now = counts(sid);
        c.assertTrue(now.ticks() > before.ticks() && now.advanced() > before.advanced(),
                "HOME_PASSAGE_NOT_ADVANCED（前提，" + window + "）：負向斷言的窗口內 HomePassage 必須持續推進：before=" + before + " now=" + now);
    }

    /** opt-in 鉤子（設計稿 5.1）：登記本案的 SID，hooks 釋放時撤銷登記。 */
    static void enableHomePassage(UUID sid, M2CorridorGameTests.TestHooks hooks) {
        M7HomeProbe.enableHomePassage(sid);
        hooks.add(() -> M7HomeProbe.disableHomePassage(sid));
    }

    /** checked（current＝flushed）的 COLLAPSING。 */
    static boolean collapsing(HomeSessionRecord row, SessionRecoveryState journal, UUID sid) {
        return row != null && row.sessionUuid().equals(sid) && row.state() == SessionState.COLLAPSING && row.equals(journal.allSessions().get(sid));
    }

    /** 已清理的 checked COLLAPSING：全員已返還、租約已清、走廊 space 已釋放。 */
    static boolean cleanedCollapsing(HomeSessionRecord row, SessionRecoveryState journal, CorridorPageManager pages, UUID sid) {
        return collapsing(row, journal, sid) && row.spaceLeases().isEmpty() && row.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned)
                && !pages.hasReservation(sid);
    }

    /**
     * 每一次帶著這個 SID 變更的 journal checked 寫出（寫出開頭 current 與 flushed 不同）：種類與當下這個 SID 的 session operation guard 是否持有，比照
     * {@code HomeEntry.guardWitness}，另分出 stop／close。{@code failCollapsing} 大於 0 時，前幾次 MEASURED→COLLAPSING 的寫出在寫出開頭受控失敗
     * （探針丟出、checked restore 還原，等同 production 可以到達的「提交被拒」）。探針自己的例外只記在 {@code error}，不丟進 production。
     */
    static final class Writes {
        private final List<String> kinds = new ArrayList<>();
        int collapsingAttempts;
        String error;
        /** T6-4：前 {@code failReady} 次 COLLAPSING→PASSAGE_READY 的寫出在寫出開頭受控失敗（READY 提交被拒，checked restore 還原）；{@link #readyAttempts} 是嘗試次數。 */
        volatile int failReady;
        int readyAttempts;
        /** T6-4：為真時 StopReason 的 roll-forward 寫出在寫出開頭失敗（ROLL_FORWARD_PENDING，之後由 production 的唯一重試者收斂）。 */
        volatile boolean failStops;
        /** T6-5：前 {@code failCrossed} 次加入 Crossed 的 roll-forward 寫出在寫出開頭失敗（ROLL_FORWARD_PENDING）；{@link #crossedAttempts} 是嘗試次數。 */
        volatile int failCrossed;
        int crossedAttempts;
        /** T6-5：加入 Crossed 的寫出開頭（寫出之前）呼叫，引數是這次要寫出的列（事件順序 Crossed→playerdata 的見證）。 */
        volatile java.util.function.Consumer<HomeSessionRecord> onCrossedWrite;
        /** T6-5（T6-4 品質 M-4）：裝在 journal flush 位置的探針本身（同一個 Projection 的下一趟換裝自己的探針時移除它）。 */
        private java.util.function.Consumer<SessionRecoveryState> probe;
        /** T6-6（T6-5 規格 M-3）：為真時熱列的 checked 移除在寫出開頭失敗（回程終局 owner 凍結的 CLOSE 留在列上、退避重試）。 */
        volatile boolean failRemoval;
        List<String> kinds() { return List.copyOf(kinds); }
    }

    static Writes watchWrites(TestContext c, CorridorPageManager pages, UUID sid, int failCollapsing, M2CorridorGameTests.TestHooks hooks) {
        var writes = new Writes();
        writes.probe = M5GameTestSupport.installFlushProbe(c, state -> {
            boolean fail = false;
            try {
                var current = state.allSessions().get(sid);
                var flushed = state.allFlushedSessions().get(sid);
                if (Objects.equals(current, flushed)) return;
                String kind;
                if (!(current instanceof HomeSessionRecord now)) {
                    kind = "remove";
                    fail = writes.failRemoval;
                }
                else if (!(flushed instanceof HomeSessionRecord before)) kind = "admit";
                else if (now.state() != before.state()) {
                    kind = "state:" + now.state();
                    if (now.state() == SessionState.COLLAPSING && before.state() == SessionState.MEASURED) fail = ++writes.collapsingAttempts <= failCollapsing;
                    if (now.state() == SessionState.PASSAGE_READY && before.state() == SessionState.COLLAPSING) fail = ++writes.readyAttempts <= writes.failReady;
                }
                else if (!now.home().closeIntent().equals(before.home().closeIntent())) kind = "close";
                else if (!now.home().stopReason().equals(before.home().stopReason())) {
                    kind = "stop:" + now.home().stopReason().map(Enum::name).orElse("NONE");
                    fail = writes.failStops;
                }
                else if (!now.spaceLeases().equals(before.spaceLeases())) kind = "leases";
                else if (!now.participants().equals(before.participants())) kind = "returned";
                else if (!now.home().crossed().equals(before.home().crossed())) {
                    kind = "crossed:" + now.home().crossed().size();
                    var witness = writes.onCrossedWrite;
                    if (witness != null) witness.accept(now);
                    fail = ++writes.crossedAttempts <= writes.failCrossed;
                }
                else kind = "other";
                writes.kinds.add(kind + " guard=" + pages.operationInProgress(sid));
            } catch (RuntimeException failure) {
                if (writes.error == null) writes.error = String.valueOf(failure);
            }
            if (fail) throw new IllegalStateException("M7_T62_LIVE_COMMIT_FAULT：testmod 讓這次寫出（MEASURED→COLLAPSING；T6-4 起另有 PASSAGE_READY、StopReason；T6-5 起另有 Crossed；"
                    + "T6-6 起另有 SEALED 與熱列移除）在寫出開頭失敗");
        }, hooks);
        return writes;
    }

    /** T6-5（T6-4 品質 M-4）：移除 {@code writes} 的 flush 探針（之後它不再記錄；同一個 Projection 的下一趟換裝自己的探針）。 */
    static void unwatch(Writes writes) { M5TestHooks.FLUSH_PROBE.remove(writes.probe); }

    /** 推進計數的快照（{@link M7HomeProbe#homePassageTicks}、{@link M7HomeProbe#homePassageAdvanced}）。 */
    record Counts(int ticks, int advanced) { }

    /**
     * T6-2 的 HOME DORMANT fixture：{@code M7HomeClosureGameTests.Projection} 經正式 journal 入口造出的已選定、全員已返還、無租約的 MEASURED（參與者是 fixture 的玩家），
     * B 以紅石塊供電，玩家一開始在 A 艙內（B 艙外）。journal 寫出都經 {@link #writes} 記錄。收尾（成功與失敗路徑都一樣）先還原 lifecycle，再釋放 Projection 與 hooks，
     * 只做一次。callback 內的非 GameTestException 一律包成 GameTestException（原版只把它記成測試失敗，其他例外會讓整個 test server 崩潰）。
     */
    static final class Dormant {
        final TestContext c;
        final M2CorridorGameTests.TestHooks hooks;
        final M7HomeClosureGameTests.Projection p;
        final MinecraftServer server;
        final SessionRecoveryState journal;
        final CorridorPageManager pages;
        final UUID sid = UUID.randomUUID();
        final HomeSessionRecord dormant;
        final Writes writes;
        private Runnable lifecycleRestore;
        private boolean closed;

        Dormant(TestContext c, int slot) {
            this.c = c;
            hooks = new M2CorridorGameTests.TestHooks();
            p = new M7HomeClosureGameTests.Projection(c, hooks);
            try {
                server = p.f.server;
                journal = SessionRecoveryState.get(server);
                pages = CorridorPageManager.forServer(server);
                dormant = p.dormant(sid, slot);
                var power = p.frame.controllerPos().offset(p.frame.outwardFacing());
                ChamberProtectionService.get().authorizedMutation(() -> p.b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3));
                c.assertTrue(p.b.isReceivingRedstonePower(p.frame.controllerPos()), "M7_T65_PRECONDITION：前提：B 已供電");
                c.assertTrue(player().getServerWorld() == c.getWorld(), "M7_T65_PRECONDITION：前提：參與者在 A（B 艙外）");
                writes = watchWrites(c, pages, sid, 0, hooks);
            } catch (RuntimeException | Error failure) {
                closeAfter(failure);
                throw failure;
            }
        }

        /**
         * T6-4：同一個 Projection 的下一趟（前一趟已結案移除、參與者已回到 A）：新 SID、新 DORMANT，共用 hooks、Projection 與收尾（收尾都只做一次）。
         * T6-5（T6-4 品質 M-4）：前一趟的 flush 探針先移除，這一趟裝自己的探針，{@link #writes} 照樣記錄（{@link #requireDormant} 不再是空真）。
         */
        Dormant(Dormant first, int slot) {
            c = first.c;
            hooks = first.hooks;
            p = first.p;
            server = first.server;
            journal = first.journal;
            pages = first.pages;
            try {
                c.assertTrue(first.row() == null && !journal.allSessions().containsKey(first.sid), "M7_T65_PRECONDITION：前提：前一趟已結案移除");
                c.assertTrue(player().getServerWorld() == c.getWorld(), "M7_T65_PRECONDITION：前提：參與者在 A（B 艙外）");
                unwatch(first.writes);
                dormant = p.dormant(sid, slot);
                writes = watchWrites(c, pages, sid, 0, hooks);
            } catch (RuntimeException | Error failure) {
                closeAfter(failure);
                throw failure;
            }
        }

        ServerPlayerEntity player() { return p.f.players.getFirst().player(); }

        /** 這個 SID 的 checked 列（flushed）；沒有時為 null。 */
        HomeSessionRecord row() { return journal.allFlushedSessions().get(sid) instanceof HomeSessionRecord row ? row : null; }

        /** 以原生移動把參與者送進 B 艙內。 */
        void enterB() { move(p.b, "參與者原生移動進 B 艙內"); }

        /** 以原生移動把參與者送回 A 艙內（B 艙外）。 */
        void leaveB() { move(c.getWorld(), "參與者原生移動回 A 艙內（B 艙外）"); }

        /**
         * T6-3：登記 HomePassage，在它推進、看見參與者在 B 艙外的窗口（3 tick，列維持 DORMANT、推進計數增加）之後，才讓參與者走進 B 艙內，接著執行 {@code then}。
         * 登記的當下就在 B 艙內不算進入邊緣（EntryWatch 的第一次觀察只記下狀態）。
         */
        void enterFromOutside(Runnable then) {
            enableHomePassage(sid, hooks);
            var outside = counts();
            hold(3, this::requireDormant, () -> {
                requireAdvanced(outside, "走進 B 之前（B 艙外）");
                enterB();
                then.run();
            });
        }

        private void move(ServerWorld world, String message) {
            var spot = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(p.frame, 2, 1, 3));
            var player = player();
            c.assertTrue(new SessionTransferService().move(player, world, spot, Vec3d.ZERO, 0, 0) && player.getServerWorld() == world, "M7_T65_FIXTURE_MOVE_REFUSED：" + message);
            player.setVelocity(Vec3d.ZERO);
            try { p.f.players.getFirst().confirmTeleport(); }
            catch (IllegalStateException none) { /* 沒有待確認的原生傳送封包 */ }
        }

        /** B 暫時不是 exact live：以 testmod 反射把 lifecycle 的 {@code ready} 設成 false（比照 {@code M7HomeCorridorGameTests}），收尾一定還原。 */
        void unreadyLifecycle() {
            var lifecycle = ((Map<?, ?>) M4CandidateTestAccess.get(UniverseLifecycleService.class, "CONTEXTS")).get(server);
            var ready = M4CandidateTestAccess.get(lifecycle, "ready");
            lifecycleRestore = () -> M4CandidateTestAccess.set(lifecycle, "ready", ready);
            hooks.add(this::restoreLifecycle);
            M4CandidateTestAccess.set(lifecycle, "ready", false);
        }

        void restoreLifecycle() {
            var restore = lifecycleRestore;
            lifecycleRestore = null;
            if (restore != null) restore.run();
        }

        Counts counts() { return M7HomePassageSupport.counts(sid); }

        void requireAdvanced(Counts before, String window) { M7HomePassageSupport.requireAdvanced(c, sid, before, window); }

        /** 列仍是 checked DORMANT，也沒有任何 MEASURED→COLLAPSING 的寫出。 */
        void requireDormant() {
            var row = row();
            if (row == null || row.state() != SessionState.MEASURED || !row.spaceLeases().isEmpty() || writes.collapsingAttempts != 0 || writes.error != null)
                throw new GameTestException("DORMANT_COMMITTED_WITHOUT_EDGE：沒有 B 的進入邊緣（或 B 未載入）時不得提交：row=" + row + " writes=" + writes.kinds() + " error=" + writes.error);
        }

        /** Entry=B 的來源票在 B 的 Controller chunk 恰一張，A 沒有這個 SID 的來源票。 */
        void assertSourceTicketOnB() {
            var onB = M5GameTestSupport.tickets(p.b, "quantumchamber_source", sid);
            c.assertTrue(onB.size() == 1 && onB.containsKey(new ChunkPos(p.frame.controllerPos())), "HOME_SOURCE_TICKET_MISSING_ON_B：Entry=B 的來源票恰一張、在 B 的 Controller chunk：" + onB);
            c.assertTrue(M5GameTestSupport.tickets(c.getWorld(), "quantumchamber_source", sid).isEmpty(), "HOME_SOURCE_TICKET_ON_ROOT：A 不得有 HOME 的來源票");
        }

        void assertNoSourceTicket() {
            c.assertTrue(M5GameTestSupport.tickets(p.b, "quantumchamber_source", sid).isEmpty() && M5GameTestSupport.tickets(c.getWorld(), "quantumchamber_source", sid).isEmpty(),
                    "HOME_SOURCE_TICKET_LEAKED：收尾之後來源票必須釋放");
        }

        /** 成功路徑的收尾：仍未停止的列以原艙停止 checked latch，交回程終局 owner 結案移除；之後沒有殘留、不再 busy，才執行 {@code then}。 */
        void closeOut(String label, Runnable then) {
            var row = row();
            if (row != null && row.home().stopReason().isEmpty() && row.home().closeIntent() instanceof None) {
                var stopped = M7HomeClosureGameTests.withStop(row, RootReason.ROOT_DISABLED, server.getOverworld().getTime());
                c.assertTrue(pages.exclusiveOperation(sid, () -> journal.commitHomeRollForward(server, row, stopped)).committed(), "收尾：原艙停止 checked latch");
            }
            M7HomeClosureGameTests.until(c, label + "/closed", 200, () -> row() == null && !journal.allSessions().containsKey(sid)
                    && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(server, p.chamber), step(() -> {
                assertNoSourceTicket();
                then.run();
            }), step(() -> { throw new GameTestException("HOME_ROW_NOT_CLOSED：收尾的原艙停止之後沒有結案移除：row=" + journal.allSessions().get(sid)); }));
        }

        void guard(Runnable body) { step(body).run(); }

        Runnable step(Runnable body) {
            return () -> {
                try { body.run(); }
                catch (RuntimeException | Error failure) {
                    closeAfter(failure);
                    if (failure instanceof GameTestException test) throw test;
                    var wrapped = new GameTestException("M7_T62_CALLBACK：回呼內例外：" + failure);
                    wrapped.initCause(failure);
                    throw wrapped;
                }
            };
        }

        void nextTick(Runnable body) { c.waitAndRun(1, step(body)); }

        /** 之後的 {@code ticks} 個 tick 每 tick 執行一次 {@code monitor}，結束後執行 {@code then}；任一步失敗都先收尾。 */
        void hold(int ticks, Runnable monitor, Runnable then) {
            if (ticks <= 0) { step(then).run(); return; }
            nextTick(() -> { monitor.run(); hold(ticks - 1, monitor, then); });
        }

        void finish() {
            close();
            c.complete();
        }

        private void close() {
            if (closed) return;
            closed = true;
            restoreLifecycle();
            try { p.close(); }
            finally { hooks.release(); }
        }

        private void closeAfter(Throwable failure) {
            if (closed) return;
            closed = true;
            try {
                restoreLifecycle();
                p.close();
            } catch (RuntimeException | Error cleanup) {
                if (cleanup != failure) failure.addSuppressed(cleanup);
            } finally {
                hooks.releaseAfter(failure);
            }
        }
    }

    /** catalog、allocation、discovery、projection：檔案 SHA-256（不存在是 ABSENT），以及記憶體內 confirmed／current 的內容與筆數（slot 尚未載入是 UNSET）。 */
    static Map<String, Object> stores(MinecraftServer server) {
        var out = new TreeMap<String, Object>();
        var data = server.getSavePath(WorldSavePath.ROOT).resolve("data");
        for (var name : List.of(UniverseRegistryState.STATE_ID + ".dat", UniverseAllocationLedger.FILE_NAME, UniverseDiscoveryState.FILE_NAME, ProjectionLedger.FILE_NAME)) {
            var path = data.resolve(name);
            try { out.put("file:" + name, Files.exists(path) ? HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))) : "ABSENT"); }
            catch (Exception failure) { throw new GameTestException("讀取 " + name + " 失敗：" + failure); }
        }
        var catalog = UniverseRegistryState.get(server);
        out.put("catalog.current", Map.copyOf(catalog.records()));
        out.put("catalog.current.count", catalog.records().size());
        out.put("catalog.flushed", Map.copyOf(catalog.flushedRecords()));
        out.put("catalog.flushed.count", catalog.flushedRecords().size());
        var authorities = CollapseAuthorities.get(server);
        for (var slotName : List.of("allocation", "projection", "discovery")) {
            var slot = M4CandidateTestAccess.get(authorities, slotName);
            for (var side : List.of("confirmed", "current")) {
                var value = M4CandidateTestAccess.get(slot, side);
                // discovery 的 slot 在 M5 寫入之前是 null（CollapseAuthorities 不建立或載入它，M4 擁有建立）；檔案 hash 已在上面。
                if (value == null) {
                    out.put(slotName + "." + side, "UNSET");
                    continue;
                }
                List<?> entries = switch (value) {
                    case UniverseAllocationLedger ledger -> ledger.entries();
                    case ProjectionLedger ledger -> ledger.entries();
                    case UniverseDiscoveryState state -> state.records();
                    default -> throw new GameTestException("未知的 authority slot 型別：" + slotName + "=" + value);
                };
                out.put(slotName + "." + side, List.copyOf(entries));
                out.put(slotName + "." + side + ".count", entries.size());
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- T6-5：跨越的 fixture 與 helper

    /** 門板中線的內側與外側（M5 §10.3：上一個 tick z ≥ 0.5、這個 tick z &lt; 0.5 才跨越；比照 {@code M5UniversePassageGameTests.crossMidline} 的 0.7／0.3）。 */
    static final double INSIDE_MIDLINE = 0.7, OUTSIDE_MIDLINE = 0.3;

    /** 第 {@code index} 位參與者站在門口的欄（local x；門口是 x∈[1,6)）。 */
    static double column(int index) { return 1.5 + index; }

    /** {@code player} 在 canonical A（overworld）的同一個 XYZ：B 端 local ({@code x}, {@code y}, {@code z}) 的世界座標（A 與 B 同一個 frame）。 */
    static boolean arrivedAt(MinecraftServer server, ServerPlayerEntity player, ChamberFrame frame, double x, double y, double z) {
        var expected = dev.quantumchamber.chamber.ChamberSpaceCoordinates.position(frame, x, y, z);
        return player.getServerWorld() == server.getOverworld() && server.getOverworld().getEntity(player.getUuid()) == player
                && player.getPos().squaredDistanceTo(expected) < 1e-9;
    }

    /** {@code player} 在 exact B 的 world（不論位置）。 */
    static boolean inWorld(ServerPlayerEntity player, ServerWorld world) {
        return player.getServerWorld() == world && world.getEntity(player.getUuid()) == player;
    }

    /** {@code HomePassage.registerStartupForTest}（package-private，T6-2 品質 M-6 的測試登記入口）的反射呼叫；開服集合本身不以反射改寫。 */
    static void registerStartupReady(MinecraftServer server, UUID sid) {
        try {
            var method = HomePassage.class.getDeclaredMethod("registerStartupForTest", MinecraftServer.class, UUID.class, boolean.class);
            method.setAccessible(true);
            if (!(Boolean) method.invoke(null, server, sid, true)) throw new GameTestException("STARTUP_REGISTER_FIXTURE：這個 server 沒有回程塌縮流程");
        } catch (java.lang.reflect.InvocationTargetException failure) {
            throw new GameTestException("STARTUP_REGISTER_FIXTURE：登記丟出：" + failure.getCause());
        } catch (ReflectiveOperationException failure) { throw new GameTestException("STARTUP_REGISTER_FIXTURE：" + failure); }
    }

    /**
     * T6-6：{@code HomePassage.restartForTest}（package-private 的測試登記入口）的反射呼叫：同 JVM 模擬「這個 SID 在新的 server instance」（加進開服集合、丟掉本 instance 的
     * 記憶體簿記）。開服集合本身不以反射改寫。
     */
    static void restartAsNewInstance(MinecraftServer server, UUID sid) {
        try {
            var method = HomePassage.class.getDeclaredMethod("restartForTest", MinecraftServer.class, UUID.class);
            method.setAccessible(true);
            if (!(Boolean) method.invoke(null, server, sid)) throw new GameTestException("STARTUP_RESTART_FIXTURE：這個 server 沒有回程塌縮流程");
        } catch (java.lang.reflect.InvocationTargetException failure) {
            throw new GameTestException("STARTUP_RESTART_FIXTURE：登記丟出：" + failure.getCause());
        } catch (ReflectiveOperationException failure) { throw new GameTestException("STARTUP_RESTART_FIXTURE：" + failure); }
    }

    // ---------------------------------------------------------------- T7-1：入口 B（Entry、EntryTrip 段）的 helper

    /** B 的 Controller 在世界 {@code world} 的協調器鉤子登記（設計稿 7.1、7.3）；hooks 釋放時撤銷。 */
    static void enableEntry(ServerWorld world, ChamberFrame frame, M2CorridorGameTests.TestHooks hooks) {
        M7HomeProbe.enableEntry(world.getRegistryKey(), frame.controllerPos());
        hooks.add(() -> M7HomeProbe.disableEntry(world.getRegistryKey(), frame.controllerPos()));
    }

    /** 協調器對這座 B 走 B 分支的次數。 */
    static int entryEvaluations(ServerWorld world, ChamberFrame frame) { return M7HomeProbe.entryEvaluations(world.getRegistryKey(), frame.controllerPos()); }

    /** 設計稿 7.4：負向斷言的窗口內協調器持續評估這座 B（{@code entryEvaluations} 增加）。 */
    static void requireEntryEvaluated(TestContext c, ServerWorld world, ChamberFrame frame, int before, String window) {
        int now = entryEvaluations(world, frame);
        c.assertTrue(now > before, "ENTRY_NOT_EVALUATED（前提，" + window + "）：負向斷言的窗口內協調器必須評估這座 B：before=" + before + " now=" + now);
    }

    /**
     * 設計稿 7.4 的負向觀察窗口：至少 {@code minTicks} 個 tick，而且協調器對這座 B 至少再評估 {@code evaluations} 次（Controller 的排程刷新每 20 tick 一次）；期間每 tick 先執行
     * {@code monitor}（負向斷言）。{@code bound} 個 tick 內沒有達到時以 {@code ENTRY_NOT_EVALUATED} 失敗。{@code nextTick} 是 fixture 的下一 tick 排程（失敗時先收尾）。
     */
    static void entryWindow(TestContext c, ServerWorld world, ChamberFrame frame, int minTicks, int evaluations, int bound, String window,
            java.util.function.Consumer<Runnable> nextTick, Runnable monitor, Runnable then) {
        entryWindowStep(c, world, frame, entryEvaluations(world, frame), 0, minTicks, evaluations, bound, window, nextTick, monitor, then);
    }

    private static void entryWindowStep(TestContext c, ServerWorld world, ChamberFrame frame, int start, int elapsed, int minTicks, int evaluations, int bound,
            String window, java.util.function.Consumer<Runnable> nextTick, Runnable monitor, Runnable then) {
        nextTick.accept(() -> {
            monitor.run();
            int now = elapsed + 1;
            int seen = entryEvaluations(world, frame) - start;
            if (now >= minTicks && seen >= evaluations) { then.run(); return; }
            if (now >= bound) throw new GameTestException("ENTRY_NOT_EVALUATED（前提，" + window + "）：" + bound + " tick 內協調器對這座 B 的評估少於 " + evaluations
                    + " 次（實際 " + seen + "；B Controller chunk ticking=" + entryTicking(world, frame) + "）");
            entryWindowStep(c, world, frame, start, now, minTicks, evaluations, bound, window, nextTick, monitor, then);
        });
    }

    /**
     * B 的 Controller chunk 已 block ticking（在模擬距離內、ticking future 已完成），Controller 每 20 tick 的排程刷新才會執行（比照 {@code M5GameTestSupport.blockTicking}；
     * 玩家剛移入時鄰居 chunk 還在非同步產生，固定等幾個 tick 不夠）。
     */
    static boolean entryTicking(ServerWorld world, ChamberFrame frame) {
        long chunk = new ChunkPos(frame.controllerPos()).toLong();
        return world.shouldTickBlocksInChunk(chunk) && world.getChunkManager().isTickingFutureReady(chunk);
    }

    /** T7-4 fix2：測試自己保持 B Controller chunk ticking 的 ticket 類型（見 {@link #holdBTicking}）。 */
    private static final net.minecraft.server.world.ChunkTicketType<ChunkPos> B_TICKING =
            net.minecraft.server.world.ChunkTicketType.create("quantumchamber_m7_b_ticking_hold", java.util.Comparator.comparingLong(ChunkPos::toLong));

    /**
     * T7-4 fix2（CI 46680027830 的 {@code root_stop…/b_ticking_closed} 逾時；controller 決定，不是使用者裁示）：B 沒有 HOME 會期（或收尾已依設計釋放 B 的來源票）時，
     * B 的 Controller chunk 只剩 fixture 的 FULL 票（{@code holdChunks}，半徑 0，不 ticking）與 B 裡玩家的原版 PLAYER ticket。GameTest server 的視距與模擬距離都是 0
     * （PLAYER ticket 只涵蓋玩家四周兩格），而且 PLAYER ticket 經原版的 player ticket throttler 非同步套用：玩家剛移入或剛由走廊送回 B 時，負載下何時套上沒有以 tick 計的
     * 上限（CI 上 400 tick 都沒有；拋棄式 clone 移除 B 的 PLAYER ticket 即逐字重現）。所以負向窗口與等 B ticking 之前由測試自己以半徑 2 的 ticket（Controller chunk
     * level 31，與 production 的來源票同級）保持 B ticking，排程刷新才會執行、窗口的推進見證才拿得到。只是前提：不碰 production 的票，判定、窗口參數、等待上限與 tickLimit
     * 都不變。回傳冪等的 release，同時登記到 {@code hooks}（本案收尾或失敗時釋放）；要讓 B 卸載的步驟（load-sync）先自行呼叫、重新載入之後再取。
     * T7-4 fix2b：EntryTrip 段 formal、reload 案；T7-4 fix2c：由 {@code M7HomeEntryTripGameTests} 搬來，Entry 段同型的案也用（controller 決定）。
     * M8 T9 fix2：取票之後先生成票的範圍（{@link #generateB}），之後等 B ticking 只等票的升級。
     */
    static Runnable holdBTicking(ServerWorld b, ChamberFrame frame, M2CorridorGameTests.TestHooks hooks) {
        var chunk = new ChunkPos(frame.controllerPos());
        b.getChunkManager().addTicket(B_TICKING, chunk, 2, chunk);
        boolean[] released = {false};
        Runnable release = () -> {
            if (released[0]) return;
            released[0] = true;
            b.getChunkManager().removeTicket(B_TICKING, chunk, 2, chunk);
        };
        hooks.add(release);
        generateB(b, frame);
        return release;
    }

    /**
     * M8 T9 fix2（CI 47944314962、47984443632）：等 B ticking 之前，同步把 B 的 Controller chunk 四周 5×5 生成（已生成過就載入）到 FULL 並自檢，不消耗 tick，不加持久票。
     * 1.21 的 block ticking 要 3×3 都是 FULL，B 又多半是剛載入的宇宙；不先生成，等待的上限就有一大段花在地形上，慢機會逾時。5×5 是 {@link #holdBTicking} 那張票的範圍。
     * 只是前提。刻意驗 B 沒有載入、卸載或票期的案不呼叫。
     */
    static void generateB(ServerWorld b, ChamberFrame frame) {
        var pregen = M7HomeEntryTicketGameTests.pregenerate(b, java.util.Set.of(new ChunkPos(frame.controllerPos())));
        org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("M8_T9_B_PREGEN chunks={} wallMillis={} world={}", pregen.regionChunks(), pregen.wallMillis(), b.getRegistryKey().getValue());
    }

    /**
     * M8 T9 fix2：B 的 Controller 已完成載入同步（production 的 {@code ChamberControllerLoadSyncQueue}，在載入之後的第二個 END tick 才處理）。之前上電的 neighbor update
     * 不刷新，所以靠上電出發的案要等它。{@code powerInitialized} 不夠：B 門關上時的直接刷新就會設它。欄位是 private（存取方法是 package-private），比照 M6ProfileProbePhases 以反射讀取。
     * 以前等 B ticking 一定要好幾個 tick，順便等到了；先生成之後等待可能在 0 tick 就成立。
     */
    static boolean loadSynced(dev.quantumchamber.chamber.ChamberControllerBlockEntity controller) {
        return controller.powerInitialized() && !(Boolean) M4CandidateTestAccess.get(controller, "loadSyncPending");
    }

    /** Controller 的比較器輸出（原版讀取路徑）。 */
    static int comparator(ServerWorld world, ChamberFrame frame) {
        var pos = frame.controllerPos();
        return world.getBlockState(pos).getComparatorOutput(world, pos);
    }

    /** 以 Controller 外側（朝外一格）的紅石塊供電或斷電（授權寫入，neighbor update 立即刷新 Controller）。 */
    static void power(ServerWorld world, ChamberFrame frame, boolean on) {
        var pos = frame.controllerPos().offset(frame.outwardFacing());
        ChamberProtectionService.get().authorizedMutation(() -> world.setBlockState(pos, on ? Blocks.REDSTONE_BLOCK.getDefaultState() : Blocks.AIR.getDefaultState(), 3));
        if (world.isReceivingRedstonePower(frame.controllerPos()) != on) throw new GameTestException("M7_T71_FIXTURE_POWER：Controller 的電位沒有變成 " + on);
    }

    /** 玩家親手以 bulkhead 開關整面門（門中央一格的 {@code onUse}），回傳互動是否被接受。 */
    static boolean useDoor(ServerWorld world, ChamberFrame frame, ServerPlayerEntity player) {
        return M5GameTestSupport.interact(world, ChamberGeometry.localToWorld(frame, 3, 3, 0), player).isAccepted();
    }

    /** 這座艙的門 25 格都是一般門（沒有量子膜）而且 {@code open}。 */
    static boolean plainDoor(ServerWorld world, ChamberFrame frame, boolean open) {
        return doorIs(world, frame, open ? ChamberDoorService.DoorState.OPEN : ChamberDoorService.DoorState.CLOSED);
    }

    /**
     * 擋住這個 SID 的 START_CHECK 票：把票的 backend 換成 200 tick 內不會 FULL 的 {@link HomeTicketFaultFixture.DelayedFull}（加票與移除仍是原生），回傳還原原本 backend 的動作
     * （還原之後下一個 END tick 照原生判斷 FULL）。只在 START_CHECK 受理的同一個 callback 內呼叫。
     * M8 起出發不取這張票，出發的案例不再使用；依 M8 spec 第 13 節保留。投影艙電路 D1 的出發另用 {@code DepartureRootCheck} 自己的載入票，也不取這張。
     */
    static Runnable holdStartCheck(MinecraftServer server, UUID sid) {
        var owner = ((Map<?, ?>) M4CandidateTestAccess.get(dev.quantumchamber.collapse.HomeRootTickets.class, "servers")).get(server);
        var lease = owner == null ? null : ((Map<?, ?>) M4CandidateTestAccess.get(owner, "leases")).get(sid);
        if (lease == null) throw new GameTestException("M7_T71_FIXTURE_START_CHECK：這個 SID 沒有 START_CHECK 票：" + sid);
        var original = M4CandidateTestAccess.get(lease, "backend");
        M4CandidateTestAccess.set(lease, "backend", new HomeTicketFaultFixture.DelayedFull(server));
        return () -> M4CandidateTestAccess.set(lease, "backend", original);
    }

    /** chamber registry 的全部 ORIGIN（UUID → record 的字串），比對「沒有新 ORIGIN」。 */
    static Map<UUID, String> origins(MinecraftServer server) {
        var out = new TreeMap<UUID, String>();
        ChamberRegistryState.get(server).registry().records().forEach((uuid, record) -> out.put(uuid, record.instanceKind() + "@" + record.originWorldKey()));
        return out;
    }

    /** 「設定世界時間→同步呼叫 {@code HomePassage.tick}→finally 還原」（I-1；前例 {@code M7HomeAuthorityGameTests} 的 setTime）。只用於已清理的列。 */
    static void tickAt(MinecraftServer server, HomeSessionRecord row, long gameTime) {
        var properties = server.getSaveProperties().getMainWorldProperties();
        long saved = properties.getTime();
        try {
            properties.setTime(gameTime);
            HomePassage.tick(server, row);
        } finally { properties.setTime(saved); }
    }

    /**
     * T6-5 的 HOME DORMANT fixture（N 位參與者、指定朝向與位移；設計稿 10.2 R2-M5）：照 {@code M7HomeClosureGameTests.Projection} 建構子的步驟自建正式登記的 A 與同艙已確認 COMPLETE
     * 的 B 投影（Projection 寫死一位玩家與預設朝向，不改那個 T4 testmod 檔），再經正式 journal 入口造出全部參與者已返還、無租約的已選定 MEASURED。B 以紅石塊供電，參與者一開始在 A 艙內。
     * {@code watch} 時 journal 寫出經 {@link #writes} 記錄（同一時間只能有一份 flush 探針）。收尾（成功與失敗路徑都一樣）只做一次：仍在 journal 的本 fixture 列以正式路徑收掉
     * （比照 Projection 的 closeOutResidue），再釋放 B 的區塊票、玩家連線與 hooks。callback 內的非 GameTestException 一律包成 GameTestException。
     */
    static final class Trip {
        final TestContext c;
        final M2CorridorGameTests.TestHooks hooks;
        final M2CorridorGameTests.NativeEntry f;
        final MinecraftServer server;
        final SessionRecoveryState journal;
        final CorridorPageManager pages;
        final ServerWorld b;
        final ChamberFrame frame;
        final UUID chamber;
        final HomeSessionRecord.EntryEndpoint entry;
        final dev.quantumchamber.chamber.ChamberOriginAuthority root;
        UUID sid;
        HomeSessionRecord dormant;
        Writes writes;
        private final boolean ownsHooks;
        /** 共用 hooks 時的第一座艙（失敗收尾一律交給它：先收自己、再釋放共用的 hooks，其他座艙的收尾登記在裡面）；自己擁有 hooks 時是 this。 */
        private final Trip owner;
        private final List<UUID> owned = new ArrayList<>();
        private Runnable release = () -> { };
        private final Runnable predicateCleanup;
        private boolean closed;

        Trip(TestContext c, int count, net.minecraft.util.math.Direction facing, BlockPos offset, int slot, boolean watch) {
            this(c, new M2CorridorGameTests.TestHooks(), null, count, facing, offset, slot, watch);
        }

        /** 與 {@code shared} 共用 hooks 的另一座艙（例如四個朝向依序進行）；收尾登記在共用的 hooks（{@code shared} 收尾時一併執行），失敗收尾交給 {@code shared}。 */
        Trip(Trip shared, int count, net.minecraft.util.math.Direction facing, BlockPos offset, int slot) {
            this(shared.c, shared.hooks, shared, count, facing, offset, slot, false);
            hooks.add(this::closeFixture);
        }

        private Trip(TestContext c, M2CorridorGameTests.TestHooks hooks, Trip shared, int count, net.minecraft.util.math.Direction facing, BlockPos offset, int slot,
                boolean watch) {
            this.c = c;
            this.hooks = hooks;
            this.ownsHooks = shared == null;
            this.owner = shared == null ? this : shared;
            f = new M2CorridorGameTests.NativeEntry(c, count, facing, true, offset);
            server = f.server;
            journal = SessionRecoveryState.get(server);
            pages = CorridorPageManager.forServer(server);
            predicateCleanup = M7HomeClosureGameTests.onPredicateFailure(c, failure -> closeAfter(failure));
            try {
                M7HomeClosureGameTests.requireCandidateStores(server);
                var a = f.controller();
                c.assertTrue(new dev.quantumchamber.chamber.ChamberActivationService().attemptArm(c.getWorld(), a).accepted(), "正式 A 登記");
                chamber = a.chamberUuid();
                frame = new ChamberFrame(a.getPos(), a.getCachedState().get(dev.quantumchamber.chamber.ChamberControllerBlock.FACING));
                var id = dev.quantumchamber.universe.UniverseId.of(UUID.randomUUID());
                b = M6ProfileProbePhases.fixtureSource(server, id, "normal");
                var authorities = CollapseAuthorities.get(server);
                var index = dev.quantumchamber.collapse.ProjectionProtectionIndex.get(server);
                var pending = authorities.writeProjection(new ProjectionLedger.Entry(chamber, id, DimensionRole.OVERWORLD, a.getPos(), frame.outwardFacing(),
                        ProjectionLedger.Entry.Status.PENDING));
                index.confirmed(pending);
                release = M7HomeClosureGameTests.holdChunks(b, frame);
                c.assertTrue(ProjectionWriter.write(b, frame, ProjectionWriter.Mode.FIRST_WRITE).status() == ProjectionWriter.Status.WRITTEN, "正式投影寫入");
                ((dev.quantumchamber.chamber.ChamberControllerBlockEntity) b.getBlockEntity(a.getPos())).setInstanceKind(dev.quantumchamber.chamber.ChamberInstanceKind.PROJECTION);
                index.confirmed(authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE)));
                entry = new HomeSessionRecord.EntryEndpoint(chamber, id, b.getRegistryKey().getValue(), DimensionRole.OVERWORLD, a.getPos(), frame.outwardFacing(),
                        dev.quantumchamber.chamber.ChamberInstanceKind.PROJECTION);
                root = new dev.quantumchamber.chamber.ChamberOriginAuthority(chamber, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, a.getPos(), frame.outwardFacing(),
                        dev.quantumchamber.chamber.ChamberInstanceKind.ORIGIN);
                c.assertTrue(HomeEndpointAuthority.inspectEntry(server, entry) == HomeEndpointAuthority.EntryStatus.VALID, "B 是合法投影端");
                var power = frame.controllerPos().offset(frame.outwardFacing());
                ChamberProtectionService.get().authorizedMutation(() -> b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3));
                c.assertTrue(b.isReceivingRedstonePower(frame.controllerPos()), "M7_T65_PRECONDITION：前提：B 已供電");
                begin(slot, watch);
            } catch (RuntimeException | Error failure) {
                closeAfter(failure);
                throw failure;
            }
        }

        /** 同一座艙的下一趟（前一趟已結案移除）：新 SID、新 DORMANT；{@code watch} 時先移除前一趟的 flush 探針、再裝這一趟的。 */
        void next(int slot, boolean watch) {
            c.assertTrue(row() == null && !journal.allSessions().containsKey(sid), "M7_T65_PRECONDITION：前提：前一趟已結案移除");
            if (writes != null) unwatch(writes);
            writes = null;
            begin(slot, watch);
        }

        private void begin(int slot, boolean watch) {
            for (var connection : f.players) c.assertTrue(connection.player().getServerWorld() == c.getWorld(), "M7_T65_PRECONDITION：前提：參與者都在 A（B 艙外）");
            sid = UUID.randomUUID();
            dormant = dormant(sid, slot);
            if (watch) writes = watchWrites(c, pages, sid, 0, hooks);
        }

        /** 經正式 journal 入口：ARMING → SUPERPOSITION → 選定 MEASURED → 全員返還 → 清除租約（HOME DORMANT；比照 Projection.settled／dormant，參與者是全部玩家）。 */
        private HomeSessionRecord dormant(UUID sid, int slot) {
            owned.add(sid);
            var people = new ArrayList<SessionRecoveryRecord.Participant>();
            var back = new ArrayList<SessionRecoveryRecord.Participant>();
            for (var connection : f.players) {
                var id = connection.player().getUuid();
                people.add(new SessionRecoveryRecord.Participant(id, Vec3d.ZERO, Vec3d.ZERO, 0, 0, new net.minecraft.nbt.NbtCompound(), false));
                back.add(new SessionRecoveryRecord.Participant(id, Vec3d.ZERO, Vec3d.ZERO, 0, 0, new net.minecraft.nbt.NbtCompound(), true));
            }
            var actor = people.getFirst().playerUuid();
            int x = 640000 + slot * 1000;
            var lease = new SessionRecoveryRecord.SpaceLease(slot, new net.minecraft.util.math.BlockBox(x, 64, 640000, x + 6, 70, 640006));
            var empty = new HomeSessionRecord.Home(new HomeSessionRecord.Unselected(), -1, -1, -1, List.of(), List.of(), Optional.empty(), -1, new None(), Optional.empty());
            var gate = (SuperpositionSessionManager) ChamberSessions.gateway();
            var arming = new HomeSessionRecord(sid, chamber, root, entry, people, List.of(lease), SessionState.ARMING, empty);
            c.assertTrue(gate.claimProvisional(server, chamber, sid), "先占後寫");
            var admitted = journal.admitHome(server, arming);
            if (!admitted.committed()) M5GameTestSupport.logFixtureCommitFailure("M7 Trip checked ARMING", admitted);
            c.assertTrue(admitted.committed() && gate.finishProvisional(server, chamber, sid), "checked ARMING");
            var active = new HomeSessionRecord(sid, chamber, root, entry, people, List.of(lease), SessionState.SUPERPOSITION, empty);
            committed(journal.commitHomeRestore(server, arming, active), "checked SUPERPOSITION");
            var selected = new HomeSessionRecord.Home(new Selected(new dev.quantumchamber.corridor.DoorKey(sid, 1, dev.quantumchamber.corridor.DoorKey.DoorWallSide.POSITIVE_LATERAL),
                    actor, server.getOverworld().getTime()), -1, -1, -1, List.of(), List.of(), Optional.empty(), -1, new None(), Optional.empty());
            var measured = new HomeSessionRecord(sid, chamber, root, entry, people, List.of(lease), SessionState.MEASURED, selected);
            committed(journal.commitHomeRestore(server, active, measured), "checked HOME 選擇");
            // 返還的進度一次只記一位（資料層的 roll-forward 邊），依凍結 cohort 的順序逐位 checked。
            var settled = measured;
            var progress = new ArrayList<>(people);
            for (int i = 0; i < back.size(); i++) {
                progress.set(i, back.get(i));
                var next = new HomeSessionRecord(sid, chamber, root, entry, List.copyOf(progress), List.of(lease), SessionState.MEASURED, selected);
                committed(journal.commitHomeRollForward(server, settled, next), "checked 返回 B（第 " + (i + 1) + " 位）");
                settled = next;
            }
            var result = new HomeSessionRecord(sid, chamber, root, entry, back, List.of(), SessionState.MEASURED, selected);
            committed(journal.commitHomeRollForward(server, settled, result), "checked 清除租約");
            return result;
        }

        private void committed(SessionRecoveryState.CommitResult result, String message) {
            if (!result.committed()) M5GameTestSupport.logFixtureCommitFailure("M7 Trip " + message, result);
            c.assertTrue(result.committed(), message);
        }

        ServerPlayerEntity player(int index) { return f.players.get(index).player(); }

        ConnectedGameTestPlayer connection(int index) { return f.players.get(index); }

        /** 這個 SID 的 checked 列（flushed）；沒有時為 null。 */
        HomeSessionRecord row() { return journal.allFlushedSessions().get(sid) instanceof HomeSessionRecord row ? row : null; }

        dev.quantumchamber.persistence.HomeReceiptStore receipts() {
            try { return new dev.quantumchamber.persistence.HomeReceiptStore(server.getSavePath(WorldSavePath.ROOT)); }
            catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
        }

        /** 這個 SID 的收據（沒有時為 null）。 */
        HomeSessionRecord receipt() {
            try { return receipts().lookup(sid).orElse(null); }
            catch (java.io.IOException failure) { throw new GameTestException("收據讀取失敗：" + failure); }
        }

        /** 第 {@code index} 位參與者以原生移動到 {@code world} 的艙內（local ({@link #column}, 1, 3.5)，速度歸零、確認原生傳送封包）。 */
        void moveInside(int index, ServerWorld world, String message) {
            move(index, world, dev.quantumchamber.chamber.ChamberSpaceCoordinates.position(frame, column(index), 1, 3.5), message);
        }

        /** fixture 的原生移動；被拒時以固定 marker {@code M7_T65_FIXTURE_MOVE_REFUSED} 開頭失敗（T6-5 品質 M-7：分得出 fixture 與跨越的失敗）。 */
        void move(int index, ServerWorld world, Vec3d spot, String message) {
            var player = player(index);
            c.assertTrue(new SessionTransferService().move(player, world, spot, Vec3d.ZERO, 0, 0) && player.getServerWorld() == world, "M7_T65_FIXTURE_MOVE_REFUSED：" + message);
            player.setVelocity(Vec3d.ZERO);
            try { connection(index).confirmTeleport(); }
            catch (IllegalStateException none) { /* 沒有待確認的原生傳送封包 */ }
        }

        /** 第 {@code index} 位參與者在 B 的門口（同一個 world 內移動；local ({@link #column}, {@code y}, {@code z})，速度 {@code velocity}）。 */
        void stand(int index, double y, double z, Vec3d velocity) {
            M5GameTestSupport.standInDoorway(player(index), frame, column(index), y, z, 0, 0, velocity);
        }

        /** 第 {@code index} 位參與者由門板中線內側（這個 callback）走到外側（下一個 callback），同一個 END tick 才可能跨越；再下一個 callback 執行 {@code then}。 */
        void stepAcross(int index, Runnable then) {
            stand(index, 1, INSIDE_MIDLINE, Vec3d.ZERO);
            nextTick(() -> {
                stand(index, 1, OUTSIDE_MIDLINE, Vec3d.ZERO);
                nextTick(then);
            });
        }

        /** 登記 HomePassage，在它推進、看見參與者都在 B 艙外的窗口（3 tick）之後，才讓 {@code who} 走進 B 艙內，接著執行 {@code then}。 */
        void enterFromOutside(List<Integer> who, Runnable then) {
            enableHomePassage(sid, hooks);
            var outside = counts();
            hold(3, this::requireDormant, () -> {
                requireAdvanced(outside, "走進 B 之前（B 艙外）");
                for (int index : who) moveInside(index, b, "參與者原生移動進 B 艙內");
                then.run();
            });
        }

        /** 等到 checked PASSAGE_READY、B 門是 passable 量子膜，再執行 {@code then}。 */
        void awaitPassage(String label, Runnable then) {
            var passable = ChamberDoorService.DoorState.passable(frame.outwardFacing());
            M7HomeClosureGameTests.until(c, label + "/passage", 120, () -> ready(row(), journal, sid) && doorIs(b, frame, passable), step(then),
                    step(() -> { throw new GameTestException("PASSAGE_NOT_READY：沒有 READY 或 passable 量子膜：row=" + row() + " door=" + door(b, frame) + " refs="
                            + rootTickets(server, sid)); }));
        }

        Counts counts() { return M7HomePassageSupport.counts(sid); }

        void requireAdvanced(Counts before, String window) { M7HomePassageSupport.requireAdvanced(c, sid, before, window); }

        /** 列仍是 checked DORMANT（watch 時另要求沒有任何 MEASURED→COLLAPSING 的寫出）。 */
        void requireDormant() {
            var row = row();
            if (row == null || row.state() != SessionState.MEASURED || !row.spaceLeases().isEmpty() || writes != null && (writes.collapsingAttempts != 0 || writes.error != null))
                throw new GameTestException("DORMANT_COMMITTED_WITHOUT_EDGE：沒有 B 的進入邊緣時不得提交：row=" + row + " writes=" + (writes == null ? "-" : writes.kinds()));
        }

        /** 成功路徑的收尾：仍未停止、未凍結 CLOSE 的 COLLAPSING／READY 以原艙停止 checked latch，交回程終局 owner 結案移除；之後沒有殘留、不再 busy，才執行 {@code then}。 */
        void closeOut(String label, Runnable then) {
            var row = row();
            if (row != null && row.home().stopReason().isEmpty() && row.home().closeIntent() instanceof None && row.state() != SessionState.SEALED) {
                var stopped = M7HomeClosureGameTests.withStop(row, RootReason.ROOT_DISABLED, server.getOverworld().getTime());
                c.assertTrue(pages.exclusiveOperation(sid, () -> journal.commitHomeRollForward(server, row, stopped)).committed(), "收尾：原艙停止 checked latch");
            }
            awaitRemoved(label, then);
        }

        /** 等到這個 SID 已結案移除、A 不再 busy，再執行 {@code then}。 */
        void awaitRemoved(String label, Runnable then) { awaitRemoved(label, "HOME_ROW_NOT_CLOSED", then); }

        /** 同 {@link #awaitRemoved(String, Runnable)}；逾時以 {@code marker} 失敗。 */
        void awaitRemoved(String label, String marker, Runnable then) {
            M7HomeClosureGameTests.until(c, label + "/closed", 300, () -> row() == null && !journal.allSessions().containsKey(sid)
                    && !((SuperpositionSessionManager) ChamberSessions.gateway()).globalChamberBusy(server, chamber), step(then),
                    step(() -> { throw new GameTestException(marker + "：沒有結案移除：row=" + journal.allSessions().get(sid)); }));
        }

        void guard(Runnable body) { step(body).run(); }

        Runnable step(Runnable body) {
            return () -> {
                try { body.run(); }
                catch (RuntimeException | Error failure) {
                    closeAfter(failure);
                    if (failure instanceof GameTestException test) throw test;
                    var wrapped = new GameTestException("M7_T65_CALLBACK：回呼內例外：" + failure);
                    wrapped.initCause(failure);
                    throw wrapped;
                }
            };
        }

        void nextTick(Runnable body) { c.waitAndRun(1, step(body)); }

        /** 之後的 {@code ticks} 個 tick 每 tick 執行一次 {@code monitor}，結束後執行 {@code then}；任一步失敗都先收尾。 */
        void hold(int ticks, Runnable monitor, Runnable then) {
            if (ticks <= 0) { step(then).run(); return; }
            nextTick(() -> { monitor.run(); hold(ticks - 1, monitor, then); });
        }

        void finish() {
            closeFixture();
            if (ownsHooks) hooks.release();
            c.complete();
        }

        /** 本座艙的收尾（只做一次）：取消判斷式失敗的登記、收掉仍在 journal 的本 fixture 列、釋放 B 的區塊票與玩家連線。 */
        private void closeFixture() {
            if (closed) return;
            closed = true;
            predicateCleanup.run();
            try { closeOutResidue(); }
            finally {
                try { release.run(); }
                finally {
                    if (departure == null) f.close();
                    else M7HomeCorridorGameTests.FailureSettle.settleThen(departure, f::close);
                }
            }
        }

        /** {@link #settleOnFailure} 登記的出發；沒有登記時立即斷開。 */
        private M7HomeCorridorGameTests.Departure departure;

        /**
         * M8 T6：參與者從這座 B 同步出發、已有 checked 列之後登記。{@link #closeOutResidue} 只收本 fixture 自建的舊 SID；失敗時另外請求這座艙正式返還，等它收尾才斷開玩家
         * （{@code FailureSettle}）。成功路徑已收尾，所以照舊立即斷開。
         */
        void settleOnFailure() {
            departure = new M7HomeCorridorGameTests.Departure(server, chamber, b, M7HomeEntryGameTests.controller(b, frame));
        }

        private void closeAfter(Throwable failure) {
            if (owner != this) {
                try { closeFixture(); }
                catch (RuntimeException | Error cleanup) { if (cleanup != failure) failure.addSuppressed(cleanup); }
                owner.closeAfter(failure);
                return;
            }
            try { closeFixture(); }
            catch (RuntimeException | Error cleanup) { if (cleanup != failure) failure.addSuppressed(cleanup); }
            finally { if (ownsHooks) hooks.releaseAfter(failure); }
        }

        /** 比照 {@code Projection.closeOutResidue}：test 在收尾前失敗時，以正式路徑（原艙停止 latch → 回程終局 owner 的 step）收掉仍在的本 fixture 列；不成立時只記 WARN。 */
        private void closeOutResidue() {
            for (var id : owned) {
                try {
                    if (!journal.allSessions().containsKey(id) && !journal.allFlushedSessions().containsKey(id)) continue;
                    HomeSessionRecord row = journal.allSessions().get(id) instanceof HomeSessionRecord h ? h : null;
                    if (row != null && residueSettled(row) && row.home().closeIntent() instanceof None && row.home().stopReason().isEmpty() && row.state() != SessionState.SEALED) {
                        var stopped = M7HomeClosureGameTests.withStop(row, RootReason.ROOT_DISABLED, server.getOverworld().getTime());
                        if (journal.commitHomeRollForward(server, row, stopped).committed()) row = stopped;
                    }
                    if (row != null && residueSettled(row)) dev.quantumchamber.collapse.HomeClosure.step(server, row);
                    if (journal.allSessions().containsKey(id) || journal.allFlushedSessions().containsKey(id))
                        org.slf4j.LoggerFactory.getLogger("quantumchamber-gametest").warn("M7_GT_LEFTOVER_HOME sid={} row={}", id, journal.allSessions().get(id));
                } catch (RuntimeException | Error failure) {
                    org.slf4j.LoggerFactory.getLogger("quantumchamber-gametest").warn("M7_GT_LEFTOVER_HOME sid={} 收尾丟出例外", id, failure);
                }
            }
        }

        private boolean residueSettled(HomeSessionRecord row) {
            var id = row.sessionUuid();
            return row.equals(journal.allSessions().get(id)) && row.equals(journal.allFlushedSessions().get(id)) && !journal.rollForwardPending(id)
                    && !journal.pendingSessions().containsKey(id) && !journal.quarantinedSessions().contains(id);
        }
    }

    // ---------------------------------------------------------------- T7-3 Step 1：A 快照底層封固與差異訊息（controller 決定，不是使用者裁示）

    /**
     * T7-3 Step 1（依據 SDD {@code homedoor-diag-report.md}、{@code user-homedoor-ci-failure-ruling-20261201.md} 檔尾；controller 決定，不是使用者裁示）：GameTest 是 normal 世界、
     * 測試格在深層，相鄰測試格縫隙落下的水會在 {@link #chamberSnapshot} 最底層（{@code bounds.minY-1}；GameTest 的 barrier 牆從上一層才開始）流進快照的外擴底圈，與模組無關。
     * before 快照之前以授權寫入把這一層（x、z 各外擴一格的整面）的空氣、流體與可取代方塊填成石頭（不流動、不 tick）；已是固體或其他方塊的格不動。
     * {@link #chamberSnapshot} 本身、快照範圍與判定條件都不變：模組若寫到這一層仍會被偵測。chunk 未載入、寫入沒有生效時以 {@code M7_T73_SNAPSHOT_FLOOR} 失敗，不靜默略過。
     */
    static void sealSnapshotFloor(ServerWorld world, ChamberFrame frame) {
        var bounds = ChamberGeometry.bounds(frame);
        int y = bounds.getMinY() - 1;
        var stone = Blocks.STONE.getDefaultState();
        for (var cursor : BlockPos.iterate(bounds.getMinX() - 1, y, bounds.getMinZ() - 1, bounds.getMaxX() + 1, y, bounds.getMaxZ() + 1)) {
            var pos = cursor.toImmutable();
            if (!world.isChunkLoaded(pos)) throw new GameTestException("M7_T73_SNAPSHOT_FLOOR：快照底層的 chunk 沒有載入：" + pos.toShortString());
            var state = world.getBlockState(pos);
            if (state.isSolidBlock(world, pos) || !(state.isAir() || !state.getFluidState().isEmpty() || state.isReplaceable())) continue;
            boolean[] written = new boolean[1];
            ChamberProtectionService.get().authorizedMutation(() -> written[0] = world.setBlockState(pos, stone, 3));
            if (!written[0] || !world.getBlockState(pos).isOf(Blocks.STONE))
                throw new GameTestException("M7_T73_SNAPSHOT_FLOOR：快照底層封固寫入沒有生效：" + pos.toShortString() + " " + state + " -> " + world.getBlockState(pos));
        }
    }

    /** {@link #snapshotDiff} 最多列出的筆數（超過時註明總筆數）與每個值的最大字元數。 */
    private static final int SNAPSHOT_DIFF_LIMIT = 16, SNAPSHOT_VALUE_LIMIT = 160;

    /**
     * T7-3 Step 1（只改訊息；判定仍是快照 {@code equals}）：{@link #chamberSnapshot} 的 before 與 now 中值不同的 key，逐筆列出 {@code [世界座標] local=(x,y,z) 前值 -> 後值}
     * （local 是 {@code ChamberGeometry.localToWorld} 的反運算：y＝6 是 Controller 那一層、z＝0 是門板、往內為正；{@code #nbt} 是 block entity NBT），
     * 超過 {@value #SNAPSHOT_DIFF_LIMIT} 筆只列前面並註明總筆數；沒有差異時是 {@code none}。格式取自 HomeDoor 診斷的 {@code diagDiff}（只取訊息部分）。
     */
    static String snapshotDiff(Object before, Object now, ChamberFrame frame) {
        var was = (Map<?, ?>) before;
        var is = (Map<?, ?>) now;
        var keys = new java.util.TreeSet<String>();
        was.keySet().forEach(key -> keys.add(String.valueOf(key)));
        is.keySet().forEach(key -> keys.add(String.valueOf(key)));
        var out = new StringBuilder();
        int total = 0;
        for (var key : keys) {
            Object a = was.get(key), b = is.get(key);
            if (Objects.equals(a, b)) continue;
            if (++total > SNAPSHOT_DIFF_LIMIT) continue;
            if (!out.isEmpty()) out.append(" ; ");
            out.append('[').append(key).append("] ").append(snapshotLocal(key, frame)).append(' ')
                    .append(was.containsKey(key) ? clip(String.valueOf(a)) : "<absent>").append(" -> ").append(is.containsKey(key) ? clip(String.valueOf(b)) : "<absent>");
        }
        if (total == 0) return "none";
        return total > SNAPSHOT_DIFF_LIMIT ? out + "（共 " + total + " 筆，只列前 " + SNAPSHOT_DIFF_LIMIT + " 筆）" : out.toString();
    }

    private static String clip(String value) {
        return value.length() <= SNAPSHOT_VALUE_LIMIT ? value : value.substring(0, SNAPSHOT_VALUE_LIMIT) + "…（" + value.length() + " 字元）";
    }

    /** {@link #chamberSnapshot} 的 key（{@code x, y, z}，可能帶 {@code #nbt}）相對 Controller 的 local 座標。 */
    private static String snapshotLocal(String key, ChamberFrame frame) {
        try {
            var base = key.endsWith("#nbt") ? key.substring(0, key.length() - 4) : key;
            var parts = base.split(",");
            var d = new BlockPos(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()), Integer.parseInt(parts[2].trim())).subtract(frame.controllerPos());
            var right = frame.outwardFacing().rotateYCounterclockwise();
            var inward = frame.outwardFacing().getOpposite();
            int x = ChamberGeometry.CONTROLLER_LOCAL_POS.getX() + d.getX() * right.getOffsetX() + d.getZ() * right.getOffsetZ();
            int z = d.getX() * inward.getOffsetX() + d.getZ() * inward.getOffsetZ();
            return "local=(" + x + "," + (ChamberGeometry.CONTROLLER_LOCAL_POS.getY() + d.getY()) + "," + z + ")";
        } catch (RuntimeException failure) { return "local=?"; }
    }
}
