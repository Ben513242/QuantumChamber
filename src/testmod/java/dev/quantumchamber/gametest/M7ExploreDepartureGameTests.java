package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomeEntryGameTests.DEAD_CHAMBER;
import static dev.quantumchamber.gametest.M7HomeEntryGameTests.hud;
import static dev.quantumchamber.gametest.M7HomeEntryGameTests.requireCloseHint;
import static dev.quantumchamber.gametest.M7HomePassageSupport.INSIDE_B;
import static dev.quantumchamber.gametest.M7HomePassageSupport.comparator;
import static dev.quantumchamber.gametest.M7HomePassageSupport.holdBTicking;
import static dev.quantumchamber.gametest.M7HomePassageSupport.moveLive;
import static dev.quantumchamber.gametest.M7HomePassageSupport.plainDoor;
import static dev.quantumchamber.gametest.M7HomePassageSupport.power;
import static dev.quantumchamber.gametest.M7HomePassageSupport.useDoor;

import dev.quantumchamber.candidate.CandidateSelection;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.chamber.ChamberActivationService;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessionGateway.Presence;
import dev.quantumchamber.chamber.ChamberSessionGateway.StartResult;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.M7HomeFeedback;
import dev.quantumchamber.collapse.DepartureRootCheck;
import dev.quantumchamber.collapse.DepartureRootCheckFixture;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.gametest.M7HomeCorridorGameTests.HomeEntry;
import dev.quantumchamber.persistence.HomeReceiptStore;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.Minecraft121SettingsLifecycle;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.c2s.play.ClientStatusC2SPacket;
import net.minecraft.resource.LifecycledResourceManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * M8 T6：從投影艙同步出發、Dead Chamber、{@code /reload} 失敗之後照樣出發，以及未選定時回當站（M8 spec 第 2、6 節，V02、V03、V10、V17 的重試記號）。B 是 fixture 造出的確認合法 COMPLETE 投影
 * （{@link HomeEntry}），協調器的 B 分支以 {@link M7HomeProbe#enableEntry} 依 B 端點開放。入場需要原生玩家 checkpoint，所以全部是 Windows 案。
 * <p>投影艙電路 D1（spec 第 4 節）：出發時檢查 A（V08～V10、V12），取代 M8 的「出發不檢查 A」；其他案的出發都讓 A 有電。
 */
public final class M7ExploreDepartureGameTests implements FabricGameTest {
    private static final String ENTRY_UNVERIFIED = M7HomeFeedback.key(M7HomeFeedback.Reason.ENTRY_UNVERIFIED);

    private static SuperpositionSessionManager gate() { return (SuperpositionSessionManager) ChamberSessions.gateway(); }

    /**
     * 各案的起點：B 的 Controller 已完成 load-sync（之前的 neighbor update 不刷新），chunk 由測試票保持 tick；B 斷電、開放協調器的 B 分支之後執行 {@code then}，之後 B 一上電就會
     * 在同一次刷新評估出發。
     */
    private static void ready(HomeEntry e, String label, Runnable then) {
        holdBTicking(e.b, e.frame, e.hooks);
        M7HomeClosureGameTests.until(e.c, label + "/b_ready", 200, () -> M7HomePassageSupport.entryTicking(e.b, e.frame) && M7HomePassageSupport.loadSynced(e.bController), e.step(() -> {
            power(e.b, e.frame, false);
            M7HomePassageSupport.enableEntry(e.b, e.frame, e.hooks);
            then.run();
        }), e.timeout(label + "/b_ready"));
    }

    // ---------------------------------------------------------------- 投影艙電路 D1：出發時檢查 A（spec 第 4 節，V08～V10、V12）

    private static final String CHECKING_ROOT = "message.quantumchamber.m7.checking_root";
    private static final String CHECK_TIMEOUT = "message.quantumchamber.m7.check_timeout";
    private static final String DEPART_UNPOWERED = "message.quantumchamber.depart.root_unpowered";
    private static final String DEPART_DISABLED = "message.quantumchamber.depart.root_disabled";
    private static final String DEPART_INVALID = "message.quantumchamber.depart.root_invalid";

    /**
     * V08、V12（spec 4.1～4.4、[D-9]、[D-13]）：A 已載入，依序是沒電、停用、側牆缺一格。每一輪 B 有電、門開著，艙外的人（operator，不是參與者）按 B 的 Controller 關門，同一次延後刷新
     * 出發被拒：艙內兩位參與者與按的人都恰收到對應的字句一則（新 key 不是 {@code m9.} 開頭，在 {@code overlays()}；不是「條件已齊，等待啟動。」）；沒有暫占、列、等待段或載入票，
     * 被拒的那一次 B 7、重試記號為真；下一次刷新起 B 3、不再提示。修好 A、參與者親手開關門之後同一步 checked ARMING，沒有等待段、沒有載入票，A 的世界上也沒有
     * {@code quantumchamber_root_check} 票（V12）。每輪以 B 斷電返還。防的風險：A 不合格照樣出發、提示被艙體字句蓋掉、被拒之後反覆重試或反覆提示。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_departure_rejects_unready_root_windows", tickLimit = 3000)
    public void projection_departure_rejects_unready_root(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 2, hooks, false);
        e.guard(() -> {
            var label = "projection_departure_rejects_unready_root";
            var root = new M7HomeEntryGameTests.RootFaults(e);
            hooks.add(root::restoreAll);
            var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(e.server).registry());
            hooks.add(() -> lifecycle.setEnabled(e.chamber, true));
            // V12：A 一直是載入的，整案都不得加任何載入票（連 READY 時取了又在 checked ARMING 放掉也不行）。
            var adds = DepartureRootCheckFixture.countingNative();
            hooks.add(DepartureRootCheckFixture::restore);
            ready(e, label, () -> rejectsUnready(c, e, label + "/LOW", RootStatus.LOW, DEPART_UNPOWERED, adds, e.f::power, () -> {
                c.assertTrue(lifecycle.setEnabled(e.chamber, false), "D1_PRECONDITION：A 停用");
                rejectsUnready(c, e, label + "/DISABLED", RootStatus.DISABLED, DEPART_DISABLED, adds,
                        () -> c.assertTrue(lifecycle.setEnabled(e.chamber, true), "D1_PRECONDITION：A 重新啟用"), () -> {
                    root.breakWall();
                    rejectsUnready(c, e, label + "/INVALID_STRUCTURE", RootStatus.INVALID_STRUCTURE, DEPART_INVALID, adds, root::restoreWall, () -> {
                        DepartureRootCheckFixture.restore();
                        e.finish();
                    });
                });
            }));
        });
    }

    /**
     * 一輪：A 已載入、是 {@code status} → 艙外的人按 Controller 關門被拒、提示 {@code key} → 下一次刷新起 B 3 → {@code fix} 修好 A → 參與者親手開關門、同一步出發 → B 斷電返還
     * → {@code then}。起點：B 沒有電、門關著。{@code adds} 是 {@link DepartureRootCheckFixture#countingNative} 的加票次數，出發的那一步核它仍是 0（V12）。
     */
    private static void rejectsUnready(TestContext c, HomeEntry e, String step, RootStatus status, String key, int[] adds, Runnable fix, Runnable then) {
        c.assertTrue(HomeEndpointAuthority.checkRoot(e.server, e.root, true) == status, "D1_PRECONDITION（" + step + "）：A 已載入、是 " + status + "："
                + HomeEndpointAuthority.checkRoot(e.server, e.root, true));
        var participant = e.player(0);
        c.assertTrue(useDoor(e.b, e.frame, participant) && plainDoor(e.b, e.frame, true), "D1_FIXTURE（" + step + "）：參與者親手開門");
        power(e.b, e.frame, true);
        c.assertTrue(comparator(e.b, e.frame) != 7 && e.homeRow() == null, "D1_FIXTURE（" + step + "）：門開著時資格預覽不通過、不呼叫 start：" + comparator(e.b, e.frame));
        e.f.players.forEach(connection -> hud(c, connection, step + "（之前）"));
        var clicker = e.f.operator;
        hud(c, clicker, step + "（按的人，之前）");
        c.assertTrue(M5GameTestSupport.interact(e.b, e.frame.controllerPos(), clicker.player()).isAccepted() && plainDoor(e.b, e.frame, false),
                "艙外的人按 B 的 Controller 關門（" + step + "）");
        for (var connection : e.f.players) {
            var shown = hud(c, connection, step + "（參與者）");
            c.assertTrue(shown.overlays().equals(List.of(key)) && shown.m9Overlays().isEmpty() && shown.titles().isEmpty(),
                    "ROOT_REASON_WRONG（" + step + "）：艙內參與者恰收到一則 " + key + "：" + shown);
        }
        var clicked = hud(c, clicker, step + "（按的人）");
        c.assertTrue(clicked.overlays().equals(List.of(key)) && clicked.titles().isEmpty(),
                "ROOT_REASON_OVERWRITTEN（" + step + "）：按 Controller 的人恰收到一則 " + key + "，不是「" + M9StartRejectionSupport.READY_TEXT + "」：" + clicked);
        requireNoDepartureTicket(c, e, step + "（被拒）");
        c.assertTrue(e.homeRow() == null && M7HomeCorridorGameTests.provisionalSid(e.chamber) == null && e.bController.candidateRetryRequiresLow() && comparator(e.b, e.frame) == 7,
                "ROOT_REJECT_STATE（" + step + "）：沒有暫占、列，B 設重試記號，被拒的那一次 B 7：comparator=" + comparator(e.b, e.frame)
                        + " retry=" + e.bController.candidateRetryRequiresLow() + " row=" + e.homeRow());
        Runnable held = () -> {
            if (e.homeRow() != null || !e.bController.candidateRetryRequiresLow())
                throw new GameTestException("RETRY_NOT_HELD（" + step + "）：被拒之後不出發、記號保留：row=" + e.homeRow() + " retry=" + e.bController.candidateRetryRequiresLow());
        };
        M7HomePassageSupport.entryWindow(c, e.b, e.frame, 1, 1, 100, step + "：被拒之後的下一次刷新", e::nextTick, held, () -> {
            c.assertTrue(comparator(e.b, e.frame) == 3, "RETRY_COMPARATOR（" + step + "）：被拒之後的下一次刷新起 B 3：" + comparator(e.b, e.frame));
            for (var connection : e.f.players) {
                var later = hud(c, connection, step + "（之後的刷新）");
                c.assertTrue(later.overlays().isEmpty() && later.m9Overlays().isEmpty(), "ROOT_REASON_REPEATED（" + step + "）：記號擋著，不再提示：" + later);
            }
            fix.run();
            c.assertTrue(HomeEndpointAuthority.checkRoot(e.server, e.root, true) == RootStatus.READY, "D1_PRECONDITION（" + step + "）：修好之後 A 是 READY");
            c.assertTrue(useDoor(e.b, e.frame, participant) && plainDoor(e.b, e.frame, true), "參與者親手開門（" + step + "，修好之後）");
            c.assertTrue(useDoor(e.b, e.frame, participant) && plainDoor(e.b, e.frame, false), "參與者親手關門（" + step + "，修好之後）");
            var sid = e.requireArming("FIXED_ROOT_NOT_DEPARTED（" + step + "）").sessionUuid();
            c.assertTrue(comparator(e.b, e.frame) == 7 && !e.bController.candidateRetryRequiresLow(), "FIXED_ROOT_NOT_DEPARTED（" + step + "）：出發之後 B 7、記號清除");
            requireNoDepartureTicket(c, e, step + "（出發）");
            c.assertTrue(adds[0] == 0, "ROOT_CHECK_TICKET_ADDED（" + step + "）：A 已載入時，被拒到出發都沒有加過任何載入票（連取了又放也沒有）：adds=" + adds[0]);
            e.lowCancel(sid, step, then);
        });
    }

    /**
     * V12：這座 B 沒有等待段，server 沒有持有載入票的等待段，A 的世界上也沒有 {@code quantumchamber_root_check} 票。
     * <p>前提：{@code DepartureRootCheck.tickets} 與 A 世界的票數都是全 server 計數，所以用到它的案各有自己的 batch，同一個 batch 裡不得有其他會開等待段的案。
     */
    private static void requireNoDepartureTicket(TestContext c, HomeEntry e, String step) {
        boolean waiting = waiting(e);
        int held = DepartureRootCheck.tickets(e.server), onA = DepartureRootCheckFixture.tickets(e.a);
        c.assertTrue(!waiting && held == 0 && onA == 0, "ROOT_CHECK_TICKET（" + step + "）：沒有等待段、沒有載入票：waiting=" + waiting + " tickets=" + held + " A 的票=" + onA);
    }

    private static boolean waiting(HomeEntry e) { return DepartureRootCheck.waiting(e.server, e.b.getRegistryKey(), e.frame.controllerPos()); }

    /**
     * V09、V10（spec 4.1、4.3～4.5、[D-9]、[D-10]）：A 是真的蓋好的艙，離測試區 4096 格（比照 {@code M7ExploreCorridorGameTests.root_unloaded_home_check_within_four_refs}）；
     * 地形先生成、存檔。參與者親手開、關 B 門出發，每一輪 A 的 {@code homeChunks} 都沒有載入：
     * <ol>
     * <li>A 有電：關門的那一次「正在檢查原艙…」恰一則、B 7、開等待段（A 的每個 homeChunk 一張票）；A 載入之後 B 的下一次定期刷新出發，等待段與票都已釋放，期間沒有其他提示。</li>
     * <li>A 沒電：載入之後「原艙沒有供電，投影艙不能出發。」恰一則、等待段與票釋放、記號，之後 B 3。</li>
     * <li>加票不加（{@link DepartureRootCheckFixture#noLoad}）：開段起 200 ticks「原艙檢查逾時，請稍後重試」恰一則、記號、票與額度釋放，之後 B 3。</li>
     * <li>等待中 B 斷電：最後一次要求之後 41 ticks 內靜默釋放：沒有提示、沒有記號、額度釋放。</li>
     * <li>等待中 {@code /reload}：票全部釋放；B 仍在要求，下一次刷新開新的一段（不斷言再提示一次，plan 讀碼勘誤第 9 點）。</li>
     * <li>艙忙碌（{@code claimProvisional} 造出另一端的暫占）：{@code startHome} 不碰 A，已有的等待段一併釋放、之後不開段、不取票；關門時協調器看到 BUSY，也不開段。</li>
     * </ol>
     * 防的風險：等 A 時卡住、鎖不放、額度不還、多餘的提示、反覆載入 A。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_departure_loads_unloaded_root_windows", tickLimit = 6000)
    public void projection_departure_loads_unloaded_root(TestContext c) {
        var label = "projection_departure_loads_unloaded_root";
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 2, hooks, false, Direction.NORTH, new BlockPos(4096, 0, 0), (server, id) -> M6ProfileProbePhases.fixtureSource(server, id, "normal"));
        e.guard(() -> {
            hooks.add(DepartureRootCheckFixture::restore);
            var chunks = M7HomeEntryTicketGameTests.homeChunks(e.frame);
            rootPower(e, chunks, true);
            var status = HomeEndpointAuthority.checkRoot(e.server, e.root, true);
            c.assertTrue(status == RootStatus.READY && chunks.size() <= 4, "D1_PRECONDITION：A 是真的艙、有電，艙體不超過 4 個 chunk：" + status + " " + chunks);
            ready(e, label, () -> unloaded(e, chunks, label + "/1", () -> loadsThenDeparts(c, e, chunks, label + "/1_載入後出發", () -> {
                rootPower(e, chunks, false);
                unloaded(e, chunks, label + "/2", () -> loadsThenRejects(c, e, chunks, label + "/2_載入後沒電", () -> {
                    rootPower(e, chunks, true);
                    unloaded(e, chunks, label + "/3", () -> timesOut(c, e, label + "/3_逾時", () -> stopsRequesting(c, e, label + "/4_B停止要求",
                            () -> reloads(c, e, label + "/5_reload", () -> busy(c, e, label + "/6_艙忙碌")))));
                }));
            })));
        });
    }

    /** 同步載入 A（homeChunks 外擴 2 個 chunk，之後的票只從磁碟讀、不現場生成），以 Controller 外側的紅石塊供電或斷電；之後由原版自行卸載。 */
    private static void rootPower(HomeEntry e, Set<ChunkPos> chunks, boolean on) {
        for (var chunk : chunks) for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) e.a.getChunk(chunk.x + x, chunk.z + z);
        power(e.a, e.frame, on);
    }

    /** 等 A 的 homeChunks 都沒有載入（每一輪的起點）。 */
    private static void unloaded(HomeEntry e, Set<ChunkPos> chunks, String step, Runnable then) {
        M7HomeClosureGameTests.until(e.c, step + "/a_unloaded", 300, () -> !M7HomeEntryTicketGameTests.anyLoaded(e.a, chunks), e.step(then),
                e.step(() -> { throw new GameTestException("ENV_A_NOT_UNLOADED（" + step + "）：300 tick 內 A 沒有卸載：loaded=" + M7HomeEntryTicketGameTests.loaded(e.a, chunks)); }));
    }

    /** 參與者親手開門、B 上電（門開著不出發），讀掉提示，再親手關門：協調器在同一次互動呼叫 {@code startHome}。 */
    private static void closeByHand(TestContext c, HomeEntry e, String step) {
        var participant = e.player(0);
        if (!plainDoor(e.b, e.frame, true)) c.assertTrue(useDoor(e.b, e.frame, participant) && plainDoor(e.b, e.frame, true), "參與者親手開門（" + step + "）");
        if (!e.b.isReceivingRedstonePower(e.frame.controllerPos())) power(e.b, e.frame, true);
        c.assertTrue(e.homeRow() == null && !waiting(e), "D1_FIXTURE（" + step + "）：門開著時不出發、沒有等待段");
        e.f.players.forEach(connection -> hud(c, connection, step + "（之前）"));
        c.assertTrue(useDoor(e.b, e.frame, participant) && plainDoor(e.b, e.frame, false), "參與者親手關門（" + step + "）");
    }

    /**
     * 關門的那一次：每位參與者恰收到「正在檢查原艙…」一則、B 7、沒有列、開了等待段，server 有一段持有票，A 的世界上有 {@code nativeTickets} 張載入票。
     * <p>前提：持有票的段數與 A 世界的票數都是全 server 計數，所以本案有自己的 batch，同一個 batch 裡不得有其他會開等待段的案。
     */
    private static void requireChecking(TestContext c, HomeEntry e, String step, int nativeTickets) {
        for (var connection : e.f.players) {
            var shown = hud(c, connection, step + "（關門）");
            c.assertTrue(shown.overlays().equals(List.of(CHECKING_ROOT)) && shown.titles().isEmpty(), "ROOT_CHECKING_MISSING（" + step + "）：關門的那一次恰一則「正在檢查原艙…」：" + shown);
        }
        int held = DepartureRootCheck.tickets(e.server), onA = DepartureRootCheckFixture.tickets(e.a);
        c.assertTrue(comparator(e.b, e.frame) == 7 && e.homeRow() == null && waiting(e) && held == 1 && onA == nativeTickets,
                "ROOT_NOT_WAITING（" + step + "）：A 沒有載入時不出發（B 7）、開一段等待並取票：comparator=" + comparator(e.b, e.frame) + " row=" + e.homeRow()
                        + " waiting=" + waiting(e) + " tickets=" + held + " A 的票=" + onA);
    }

    /** 被拒或逾時之後（記號為真）的下一次刷新起 B 3、不出發，之後 B 斷電清記號，再執行 {@code then}。 */
    private static void retryHeldThenLow(TestContext c, HomeEntry e, String step, Runnable then) {
        Runnable held = () -> {
            if (e.homeRow() != null || !e.bController.candidateRetryRequiresLow())
                throw new GameTestException("RETRY_NOT_HELD（" + step + "）：記號為真時不出發：row=" + e.homeRow());
        };
        M7HomePassageSupport.entryWindow(c, e.b, e.frame, 1, 1, 100, step + "：之後的下一次刷新", e::nextTick, held, () -> {
            c.assertTrue(comparator(e.b, e.frame) == 3, "RETRY_COMPARATOR（" + step + "）：下一次刷新起 B 3：" + comparator(e.b, e.frame));
            power(e.b, e.frame, false);
            c.assertTrue(!e.bController.candidateRetryRequiresLow(), "D1_FIXTURE（" + step + "）：B 斷電清記號");
            then.run();
        });
    }

    /** 第 1 輪：A 有電、沒有載入 → 檢查中 → A 載入、下一次定期刷新出發 → 等待段與票都已釋放 → B 斷電返還。 */
    private static void loadsThenDeparts(TestContext c, HomeEntry e, Set<ChunkPos> chunks, String step, Runnable then) {
        closeByHand(c, e, step);
        requireChecking(c, e, step, chunks.size());
        M7HomeClosureGameTests.until(c, step + "/departed", 240, () -> e.homeRow() != null, e.step(() -> {
            var sid = e.requireArming("UNLOADED_ROOT_NOT_DEPARTED（" + step + "）").sessionUuid();
            for (var connection : e.f.players) {
                var shown = hud(c, connection, step + "（出發）");
                c.assertTrue(shown.overlays().isEmpty() && shown.titles().isEmpty(), "ROOT_CHECKING_REPEATED（" + step + "）：等待到出發之間沒有其他提示：" + shown);
            }
            c.assertTrue(comparator(e.b, e.frame) == 7 && !e.bController.candidateRetryRequiresLow(), "UNLOADED_ROOT_NOT_DEPARTED（" + step + "）：出發之後 B 7、沒有記號");
            requireNoDepartureTicket(c, e, step + "（出發）");
            e.lowCancel(sid, step, then);
        }), e.step(() -> { throw new GameTestException("UNLOADED_ROOT_NOT_DEPARTED（" + step + "）：A 載入之後沒有出發：waiting=" + waiting(e) + " tickets="
                + DepartureRootCheck.tickets(e.server) + " retry=" + e.bController.candidateRetryRequiresLow() + " loaded=" + M7HomeEntryTicketGameTests.loaded(e.a, chunks)); }));
    }

    /** 第 2 輪：A 沒電、沒有載入 → 檢查中 → A 載入之後「原艙沒有供電」恰一則、記號、等待段與票釋放 → 之後 B 3。 */
    private static void loadsThenRejects(TestContext c, HomeEntry e, Set<ChunkPos> chunks, String step, Runnable then) {
        closeByHand(c, e, step);
        requireChecking(c, e, step, chunks.size());
        M7HomeClosureGameTests.until(c, step + "/rejected", 240, () -> e.bController.candidateRetryRequiresLow(), e.step(() -> {
            for (var connection : e.f.players) {
                var shown = hud(c, connection, step + "（載入之後）");
                c.assertTrue(shown.overlays().equals(List.of(DEPART_UNPOWERED)) && shown.titles().isEmpty(), "ROOT_REASON_WRONG（" + step + "）：A 載入之後恰收到一則「原艙沒有供電」：" + shown);
            }
            c.assertTrue(e.homeRow() == null && comparator(e.b, e.frame) == 7, "ROOT_REJECT_STATE（" + step + "）：不出發，被拒的那一次 B 7：" + comparator(e.b, e.frame));
            requireNoDepartureTicket(c, e, step + "（被拒）");
            retryHeldThenLow(c, e, step, then);
        }), e.step(() -> { throw new GameTestException("UNLOADED_LOW_NOT_REJECTED（" + step + "）：A 載入之後沒有以沒電拒絕：waiting=" + waiting(e) + " row=" + e.homeRow()); }));
    }

    /** 第 3 輪：A 一直不會 FULL → 開段起 200 ticks 逾時：提示恰一則、記號、票與額度釋放 → 之後 B 3。 */
    private static void timesOut(TestContext c, HomeEntry e, String step, Runnable then) {
        var sids = DepartureRootCheckFixture.noLoad();
        closeByHand(c, e, step);
        int opened = e.server.getTicks();
        requireChecking(c, e, step, 0);
        c.assertTrue(sids.size() == 1 && M7HomeEntryTicketGameTests.Budget.reserved(e.server, sids.getFirst()), "D1_FIXTURE（" + step + "）：等待段已取額度：" + sids);
        M7HomeClosureGameTests.until(c, step + "/timed_out", 260, () -> e.bController.candidateRetryRequiresLow(), e.step(() -> {
            int elapsed = e.server.getTicks() - opened;
            for (var connection : e.f.players) {
                var shown = hud(c, connection, step + "（逾時）");
                c.assertTrue(shown.overlays().equals(List.of(CHECK_TIMEOUT)) && shown.titles().isEmpty(), "TIMEOUT_MESSAGE_WRONG（" + step + "）：逾時恰一則「原艙檢查逾時」：" + shown);
            }
            boolean reserved = M7HomeEntryTicketGameTests.Budget.reserved(e.server, sids.getFirst());
            c.assertTrue(elapsed >= 200 && e.homeRow() == null && !waiting(e) && DepartureRootCheck.tickets(e.server) == 0 && !reserved,
                    "TIMEOUT_NOT_RELEASED（" + step + "）：開段起 200 ticks 逾時，等待段、票與額度都釋放：elapsed=" + elapsed + " waiting=" + waiting(e) + " tickets="
                            + DepartureRootCheck.tickets(e.server) + " reserved=" + reserved);
            retryHeldThenLow(c, e, step, then);
        }), e.step(() -> { throw new GameTestException("TIMEOUT_MISSING（" + step + "）：開段起 260 ticks 內沒有逾時：waiting=" + waiting(e) + " row=" + e.homeRow()); }));
    }

    /** 第 4 輪：等待中 B 斷電（B 停止要求）→ 最後一次要求之後 41 ticks 內靜默釋放：沒有提示、沒有記號、額度釋放。 */
    private static void stopsRequesting(TestContext c, HomeEntry e, String step, Runnable then) {
        var sids = DepartureRootCheckFixture.noLoad();
        closeByHand(c, e, step);
        requireChecking(c, e, step, 0);
        power(e.b, e.frame, false);
        int off = e.server.getTicks();
        M7HomeClosureGameTests.until(c, step + "/released", 60, () -> !waiting(e), e.step(() -> {
            int elapsed = e.server.getTicks() - off;
            for (var connection : e.f.players) {
                var shown = hud(c, connection, step + "（釋放）");
                c.assertTrue(shown.overlays().isEmpty() && shown.titles().isEmpty(), "SILENT_RELEASE_MESSAGE（" + step + "）：B 停止要求時靜默釋放：" + shown);
            }
            boolean reserved = M7HomeEntryTicketGameTests.Budget.reserved(e.server, sids.getFirst());
            c.assertTrue(elapsed <= 41 && DepartureRootCheck.tickets(e.server) == 0 && !reserved && !e.bController.candidateRetryRequiresLow() && e.homeRow() == null,
                    "STOP_NOT_RELEASED（" + step + "）：最後一次要求之後 41 ticks 內釋放、沒有記號：elapsed=" + elapsed + " reserved=" + reserved
                            + " retry=" + e.bController.candidateRetryRequiresLow());
            then.run();
        }), e.step(() -> { throw new GameTestException("STOP_NOT_RELEASED（" + step + "）：B 斷電之後 60 ticks 內等待段沒有釋放"); }));
    }

    /** 第 5 輪：等待中 {@code /reload} → 票全部釋放；B 仍在要求，下一次刷新開新的一段 → B 斷電、等它靜默釋放。 */
    private static void reloads(TestContext c, HomeEntry e, String step, Runnable then) {
        var sids = DepartureRootCheckFixture.noLoad();
        closeByHand(c, e, step);
        requireChecking(c, e, step, 0);
        M7HomePassageSupport.reload(e.server);
        boolean reserved = M7HomeEntryTicketGameTests.Budget.reserved(e.server, sids.getFirst());
        c.assertTrue(!waiting(e) && DepartureRootCheck.tickets(e.server) == 0 && !reserved, "RELOAD_KEPT_TICKET（" + step + "）：/reload 釋放全部等待段、票與額度：waiting=" + waiting(e)
                + " tickets=" + DepartureRootCheck.tickets(e.server) + " reserved=" + reserved);
        M7HomeClosureGameTests.until(c, step + "/reopened", 60, () -> waiting(e), e.step(() -> {
            c.assertTrue(sids.size() == 2 && DepartureRootCheck.tickets(e.server) == 1 && e.homeRow() == null, "RELOAD_NOT_REOPENED（" + step + "）：B 仍在要求，下一次刷新以新的 SID 開一段：" + sids);
            power(e.b, e.frame, false);
            M7HomeClosureGameTests.until(c, step + "/released", 60, () -> !waiting(e) && DepartureRootCheck.tickets(e.server) == 0, e.step(() -> {
                e.f.players.forEach(connection -> hud(c, connection, step + "（結束）"));
                then.run();
            }), e.timeout(step + "/released"));
        }), e.step(() -> { throw new GameTestException("RELOAD_NOT_REOPENED（" + step + "）：/reload 之後 B 仍在要求，60 ticks 內沒有開新的一段"); }));
    }

    /** 第 6 輪：艙忙碌（另一端的暫占）→ {@code startHome} 釋放已有的等待段、之後不開段、不取票；關門時協調器看到 BUSY（11），也不開段 → 收尾。 */
    private static void busy(TestContext c, HomeEntry e, String step) {
        DepartureRootCheckFixture.noLoad();
        closeByHand(c, e, step);
        requireChecking(c, e, step, 0);
        var other = UUID.randomUUID();
        c.assertTrue(gate().claimProvisional(e.server, e.chamber, other), "D1_FIXTURE（" + step + "）：另一端暫占（艙忙碌）");
        e.hooks.add(() -> gate().cancelProvisional(e.server, e.chamber, other));
        var first = gate().startHome(e.b, e.bController, e.ids());
        c.assertTrue(first == StartResult.REJECTED && !waiting(e) && DepartureRootCheck.tickets(e.server) == 0,
                "BUSY_KEPT_WAITING（" + step + "）：艙忙碌時 startHome 不碰 A，這個 B 的等待段一併釋放：" + first + " waiting=" + waiting(e));
        var again = gate().startHome(e.b, e.bController, e.ids());
        c.assertTrue(again == StartResult.REJECTED && !waiting(e) && DepartureRootCheck.tickets(e.server) == 0 && e.homeRow() == null,
                "BUSY_OPENED_WAITING（" + step + "）：艙忙碌時不開段、不取票：" + again + " waiting=" + waiting(e));
        var participant = e.player(0);
        c.assertTrue(useDoor(e.b, e.frame, participant) && plainDoor(e.b, e.frame, true), "參與者親手開門（" + step + "）");
        c.assertTrue(useDoor(e.b, e.frame, participant) && plainDoor(e.b, e.frame, false), "參與者親手關門（" + step + "）");
        c.assertTrue(!waiting(e) && DepartureRootCheck.tickets(e.server) == 0 && comparator(e.b, e.frame) == 11 && e.homeRow() == null,
                "BUSY_OPENED_WAITING（" + step + "）：艙忙碌時關門，協調器不呼叫 start（B 11）、不開段：comparator=" + comparator(e.b, e.frame) + " waiting=" + waiting(e));
        gate().cancelProvisional(e.server, e.chamber, other);
        power(e.b, e.frame, false);
        DepartureRootCheckFixture.restore();
        e.finish();
    }

    /**
     * 同步出發的契約（M8 spec 2.1）：正式 gateway 的 {@code start} 回 STAGING 的當下，flushed 已有 checked ARMING 的 M8 列（磁碟上的原始 NBT 是 RecordVersion 3、
     * TravelCapabilityVersion 2），候選 context 的來源是 CATALOG(當站)、ledger 是空的、沒有選擇；暫占已由 runtime 取代，當站來源票恰一張，全員還在 B。之後同艙不能再出發，
     * 正式取消返回 B。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_departure_checked_arming_windows", tickLimit = 1200)
    public void projection_departure_checked_arming_before_return(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        // 投影艙電路 spec 第 4 節：出發時 A 要有電（本案的主題不是 A，A 一開始就供電）。
        var e = new HomeEntry(c, 2, hooks, true);
        e.guard(() -> {
            var label = "projection_departure_checked_arming_before_return";
            var pos = e.frame.controllerPos();
            // M8 T9 fix2：本案不等 B 就緒就出發；先生成 B 的鄰近區塊，取消之後的收尾才不必等地形。
            M7HomePassageSupport.generateB(e.b, e.frame);
            var result = gate().start(e.b, e.bController, e.ids());
            c.assertTrue(result == StartResult.STAGING, "DEPARTURE_REJECTED：合法的 B 必須受理：" + result);
            var row = e.requireArming("NO_CHECKED_ARMING_AT_RETURN");
            var sid = row.sessionUuid();
            var disk = M7HomeCorridorGameTests.diskRow(e.server, sid);
            c.assertTrue(row.explore().isPresent() && disk != null && disk.getInt("RecordVersion") == 3 && disk.getInt("TravelCapabilityVersion") == 2,
                    "NOT_RECORD_VERSION_3：出發建立的是 M8 列：row=" + row + " disk=" + disk);
            var explore = row.explore().orElseThrow();
            c.assertTrue(explore.candidateContext().sourceFamilyRef().equals(new SourceFamilyRef.Catalog(e.entry.universeId(), DimensionRole.OVERWORLD)),
                    "SOURCE_NOT_STATION：候選 context 的來源必須是 CATALOG(當站)：" + explore.candidateContext().sourceFamilyRef());
            c.assertTrue(explore.candidateLedger().isEmpty() && explore.candidateSelection() instanceof CandidateSelection.Selectable
                    && explore.destination() instanceof HomeSessionRecord.Destination.None && explore.sealedReason().isEmpty()
                    && row.home().selection() instanceof HomeSessionRecord.Unselected, "ARMING_NOT_EMPTY：剛出發的列是空 ledger、沒有選擇：" + row);
            c.assertTrue(row.entryEndpoint().equals(e.entry) && row.rootAnchor().equals(e.root) && row.spaceLeases().size() == 1 && row.participants().size() == 2
                    && e.ids().stream().allMatch(id -> e.inB(e.server.getPlayerManager().getPlayer(id))), "Entry 是 exact B、Root 是 A、一筆租約，全員還在 B：" + row);
            c.assertTrue("HomeRuntime".equals(M7HomeCorridorGameTests.ownerType(e.chamber)) && e.homeRootTickets() == 0 && M7HomeProbe.rootAcquires(e.chamber) == 0
                    && !e.bController.candidateRetryRequiresLow(),
                    "PROVISIONAL_NOT_REPLACED：回傳時暫占已由 runtime 取代、沒有 A 的票、不設重試記號：" + M7HomeCorridorGameTests.ownerType(e.chamber));
            e.assertSourceTicketOnB(sid);
            c.assertTrue(gate().localPresence(e.b, pos) == Presence.ARMING && gate().localPresence(e.a, pos) == Presence.BUSY, "B 是 ARMING、A 是 BUSY");
            c.assertTrue(gate().start(e.b, e.bController, e.ids()) == StartResult.REJECTED && row.equals(e.homeRow()), "同艙一次一趟：再出發被拒、列不變");
            c.assertTrue(!gate().returnToOrigin(e.b, e.bController), "正式取消（返回 B）開始");
            e.awaitReleased(sid, label, null, () -> {
                c.assertTrue(e.ids().stream().allMatch(id -> e.inB(e.server.getPlayerManager().getPlayer(id))) && M7HomeProbe.rootAcquires(e.chamber) == 0, "取消之後全員在 exact B，整段沒有取 A 的票");
                e.finish();
            });
        });
    }

    // ---------------------------------------------------------------- V03：Dead Chamber

    /**
     * 原艙已拆除（A 的 registry 紀錄不在；B 有電、門關、全員有藥效）：比較器 0，一個刷新窗口內不呼叫 start，沒有暫占、走廊、journal 或票；直接呼叫 {@code start} 也被拒。
     * 構成出發嘗試的關門收到 dead_chamber 恰一則。紀錄還在但標成 destroyed 時相同。還原紀錄作正向對照：同一次刷新就出發（7），B 斷電返還。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_dead_chamber_windows", tickLimit = 1200)
    public void dead_chamber_blocks_departure(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, false);
        e.guard(() -> {
            var label = "dead_chamber_blocks_departure";
            var key = e.b.getRegistryKey();
            var pos = e.frame.controllerPos();
            var connection = e.f.players.getFirst();
            var root = new M7HomeEntryGameTests.RootFaults(e);
            hooks.add(root::restoreAll);
            ready(e, label, () -> {
                root.removeRecord();
                var before = e.ownership();
                int calls = M7HomeProbe.entryPassed(key, pos) + M7HomeProbe.entryBlocked(key, pos);
                Runnable dead = () -> {
                    if (comparator(e.b, e.frame) != 0 || M7HomeProbe.entryPassed(key, pos) + M7HomeProbe.entryBlocked(key, pos) != calls || !before.equals(e.ownership()))
                        throw new GameTestException("DEAD_CHAMBER_DEPARTED：原艙已拆除時比較器 0、不呼叫 start、沒有暫占、走廊、journal 或票：comparator=" + comparator(e.b, e.frame)
                                + " calls=" + (M7HomeProbe.entryPassed(key, pos) + M7HomeProbe.entryBlocked(key, pos)) + "/" + calls + " row=" + e.homeRow());
                };
                power(e.b, e.frame, true);
                dead.run();
                M7HomePassageSupport.entryWindow(c, e.b, e.frame, 21, 1, 100, "原艙已拆除", e::nextTick, dead, () -> {
                    var forced = gate().start(e.b, e.bController, e.ids());
                    c.assertTrue(forced == StartResult.REJECTED, "DEAD_CHAMBER_DEPARTED：直接呼叫 start 也必須拒絕：" + forced);
                    dead.run();
                    requireCloseHint(c, e.b, e.frame, connection, DEAD_CHAMBER, "紀錄不在");
                    dead.run();
                    root.restoreRecord();
                    root.destroyRecord();
                    requireCloseHint(c, e.b, e.frame, connection, DEAD_CHAMBER, "紀錄是 destroyed");
                    dead.run();
                    // M8 T15（H05 修正輪 1）：提示只吞「同一位玩家、同一個 tick」的門切換字句；另一位是原生入場的 operator。
                    M7HomeEntryGameTests.requireNoticeScoped(c, e.b, e.frame, connection, e.f.operator, DEAD_CHAMBER, "紀錄是 destroyed", e::nextTick, () -> {
                        dead.run();
                        root.restoreRecord();
                        // 投影艙電路 spec 第 4 節：對照的出發要 A 有電（Dead Chamber 的部分照舊在 A 沒電時核）。
                        e.f.power();
                        ChamberControllerBlock.refreshState(e.b, pos);
                        var sid = e.requireArming("RESTORED_ROOT_NOT_DEPARTED（還原紀錄之後）").sessionUuid();
                        c.assertTrue(comparator(e.b, e.frame) == 7, "RESTORED_ROOT_NOT_DEPARTED：出發之後 B 7：" + comparator(e.b, e.frame));
                        e.lowCancel(sid, label, e::finish);
                    });
                });
            });
        });
    }

    /**
     * registry 不健康（注入 {@code loadError}；A 的紀錄同時不在，讀起來與拆除一樣）：不能說成原艙已拆除，關門收到 entry_unverified 恰一則，比較器 0、不出發。
     * 注入只在同一個 callback 內：A 的排程刷新遇到不健康的 registry 會丟出。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_unhealthy_registry_windows", tickLimit = 600)
    public void dead_chamber_unhealthy_registry_sends_unverified(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, false);
        e.guard(() -> {
            var root = new M7HomeEntryGameTests.RootFaults(e);
            hooks.add(root::restoreAll);
            ready(e, "dead_chamber_unhealthy_registry_sends_unverified", () -> {
                root.removeRecord();
                var before = e.ownership();
                var registry = ChamberRegistryState.get(e.server);
                try {
                    M4CandidateTestAccess.set(registry, "loadError", "M8_T6_UNHEALTHY_REGISTRY");
                    c.assertTrue(registry.loadError().isPresent() && !gate().entryVerified(e.b, e.bController), "M8_T6_PRECONDITION：registry 不健康，B 未核實");
                    power(e.b, e.frame, true);
                    requireCloseHint(c, e.b, e.frame, e.f.players.getFirst(), ENTRY_UNVERIFIED, "registry 不健康");
                    c.assertTrue(comparator(e.b, e.frame) == 0 && gate().start(e.b, e.bController, e.ids()) == StartResult.REJECTED && before.equals(e.ownership()),
                            "UNVERIFIED_DEPARTED：registry 不健康時比較器 0、不出發、零副作用：" + comparator(e.b, e.frame));
                } finally { M4CandidateTestAccess.set(registry, "loadError", null); }
                // 對照：registry 恢復健康、紀錄仍不在，才是原艙已拆除。
                requireCloseHint(c, e.b, e.frame, e.f.players.getFirst(), DEAD_CHAMBER, "registry 恢復健康");
                e.finish();
            });
        });
    }

    // ---------------------------------------------------------------- /reload 失敗之後

    /**
     * 讓設定 context 因為一次失敗的 reload 而不可用，直到 {@link #restore}。只送 Fabric 的 START／END 事件，走 production 的同一段 listener（比照 {@code M6UniverseReloadGameTests}）。
     * 還原是冪等的，而且只補送需要的事件：RELOADING 時再送 START 會進 POISONED，之後無法恢復。
     */
    private static final class FailedReload {
        private final MinecraftServer server;
        private boolean started, failed;

        FailedReload(MinecraftServer server) { this.server = server; }

        void fail() {
            start();
            end(false);
            failed = true;
        }

        void restore() {
            if (!started && !failed) return;
            if (!started) start();
            failed = false;
            end(true);
            Minecraft121SettingsLifecycle.acquire(server).requireValid();
        }

        boolean unavailable() {
            try { Minecraft121SettingsLifecycle.acquire(server); return false; }
            catch (IllegalStateException unavailable) { return true; }
        }

        private void start() {
            ServerLifecycleEvents.START_DATA_PACK_RELOAD.invoker().startDataPackReload(server, (LifecycledResourceManager) server.getResourceManager());
            started = true;
        }

        private void end(boolean success) {
            ServerLifecycleEvents.END_DATA_PACK_RELOAD.invoker().endDataPackReload(server, (LifecycledResourceManager) server.getResourceManager(), success);
            started = false;
        }
    }

    /**
     * {@code /reload} 失敗之後（設定 context 不可用，直到下一次成功的 reload 或重啟），投影艙照樣出發、走進走廊、點 HOME 門選定（M8 spec 第 6 節「候選失敗不擋 HOME」；M7 的回程本來就
     * 不需要它）。走廊上只有 NEW 的門延後，SOURCE、EXISTING 的門照常可選（D-20）。對照：同一個人在條件齊全的 A 艙內，同一狀態下 A 的 {@code start} 仍被拒、零副作用。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_failed_reload_windows", tickLimit = 2400)
    public void projection_departure_reaches_home_door_after_failed_reload(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var label = "projection_departure_reaches_home_door_after_failed_reload";
            var player = e.player(0);
            var origin = e.f.controller();
            var reload = new FailedReload(e.server);
            hooks.add(reload::restore);
            reload.fail();
            c.assertTrue(reload.unavailable(), "M8_T6_PRECONDITION：失敗的 reload 之後取不到設定 context");
            moveLive(e, 0, e.a, INSIDE_B, "參與者移到 A 艙內（對照）");
            c.assertTrue(new ChamberActivationService().evaluateReadiness(e.a, origin).accepted() && e.a.isReceivingRedstonePower(origin.getPos()) && !origin.rearmRequiresPlayerClose(),
                    "M8_T6_PRECONDITION：A 除了設定 context 之外都符合出發條件");
            var before = e.ownership();
            var refused = gate().start(e.a, origin, e.ids());
            c.assertTrue(refused == StartResult.REJECTED && before.equals(e.ownership()), "ORIGIN_DEPARTED_WITHOUT_CONTEXT：設定 context 不可用時 A 仍拒絕出發、零副作用：" + refused);
            moveLive(e, 0, e.b, INSIDE_B, "參與者回到 B 艙內");
            var result = gate().start(e.b, e.bController, e.ids());
            c.assertTrue(result == StartResult.STAGING, "PROJECTION_BLOCKED_BY_RELOAD：reload 失敗之後投影艙必須照樣出發：" + result);
            var row = e.requireArming("PROJECTION_BLOCKED_BY_RELOAD");
            var sid = row.sessionUuid();
            c.assertTrue(row.explore().isPresent(), "出發建立的是 M8 列：" + row);
            e.awaitSuperposition(label, entered -> {
                var doors = e.candidateKeys(sid);
                var expected = M7ExploreCorridorGameTests.withoutNew(e, sid, doors).keySet();
                c.assertTrue(!expected.isEmpty() && expected.size() < doors.size(), "M8_T8_PRECONDITION：走廊上有 NEW，也有其他候選：" + expected.size() + "/" + doors.size());
                c.assertTrue(e.pages.selectableDoors(sid).equals(expected) && e.ledger(sid).stream().noneMatch(entry -> entry.candidate() instanceof QuantumCandidate.New),
                        "CONTEXT_FAILURE_HID_DOORS：設定 context 不可用時只延後 NEW，SOURCE、EXISTING 的門照常可選：selectable=" + e.pages.selectableDoors(sid).size() + " expected=" + expected.size());
                e.walkHome(sid, player, 11.5);
                M7HomeSelectGameTests.requireAccepted(e, sid, M7HomeSelectGameTests.click(e, player, M7HomeSelectGameTests.doorCell(e, sid)));
                M7HomeClosureGameTests.until(c, label + "/selected", 300, () -> M7HomeSelectGameTests.selected(e, sid), e.step(() -> {
                    c.assertTrue(reload.unavailable(), "M8_T6_PRECONDITION：出發到選定的整段期間，設定 context 都不可用");
                    reload.restore();
                    M7HomeSelectGameTests.awaitDormant(e, sid, label, () -> M7HomeSelectGameTests.closeOut(e, sid, label, e::finish));
                }), e.step(() -> { throw new GameTestException("HOME_NOT_SELECTED：reload 失敗之後點 HOME 門沒有選定：row=" + e.homeRow()); }));
            });
        });
    }

    // ---------------------------------------------------------------- V10：未選定時回當站

    /** 一趟未選定旅程的 A：快照之前各刷新一次 A 的 Controller，讓供電協調維護的外觀一致。 */
    private static Map<String, Object> rootSnapshot(HomeEntry e) {
        ChamberControllerBlock.refreshState(e.a, e.frame.controllerPos());
        return M7HomePassageSupport.chamberSnapshot(e.a, e.frame);
    }

    /** B 上電出發 → SUPERPOSITION → {@code cause} → checked RETURNING → {@link #backAtStation} → {@code then}。 */
    private static void cancelled(TestContext c, HomeEntry e, String step, Map<String, Object> rootBefore, Runnable cause, Runnable then) {
        power(e.b, e.frame, true);
        var sid = e.requireArming("DEPARTURE_REJECTED（" + step + "）").sessionUuid();
        e.awaitSuperposition("unselected/" + step, row -> {
            cause.run();
            awaitReturning(c, e, sid, step, () -> backAtStation(c, e, sid, step, rootBefore, then));
        });
    }

    /**
     * 等這個 SID 轉成 checked RETURNING，它仍是未選定的 M8 列（磁碟上也是 RecordVersion 3，候選 context 沒有在複製時掉）。之後 B 斷電：返還不看電，只是不讓協調器在收尾之後
     * 立刻再出發。
     */
    private static void awaitReturning(TestContext c, HomeEntry e, UUID sid, String step, Runnable then) {
        M7HomeClosureGameTests.until(c, "unselected/" + step + "/returning", 60, () -> e.homeRow() != null && e.homeRow().state() == SessionState.RETURNING, e.step(() -> {
            var row = e.homeRow();
            var disk = M7HomeCorridorGameTests.diskRow(e.server, sid);
            c.assertTrue(row.sessionUuid().equals(sid) && row.home().selection() instanceof HomeSessionRecord.Unselected && row.explore().isPresent() && disk != null
                    && disk.getInt("RecordVersion") == 3, "EXPLORE_LOST_ON_RETURN（" + step + "）：未選定的返還仍是 M8 列：row=" + row + " disk=" + disk);
            if (e.b.isReceivingRedstonePower(e.frame.controllerPos())) power(e.b, e.frame, false);
            then.run();
        }), e.timeout("unselected/" + step + "/returning"));
    }

    /** 列已移除、全員在 exact B（途中沒有到過 A），A 的方塊與容器不變、沒有 latch；B 也不上 latch。 */
    private static void backAtStation(TestContext c, HomeEntry e, UUID sid, String step, Map<String, Object> rootBefore, Runnable then) {
        boolean[] inA = {false};
        e.awaitReleased(sid, "unselected/" + step, () -> inA[0] |= e.f.players.stream().anyMatch(connection -> connection.player().getServerWorld() == e.a), () -> {
            c.assertTrue(!inA[0] && e.ids().stream().allMatch(id -> e.inB(e.server.getPlayerManager().getPlayer(id))), "NOT_BACK_AT_STATION（" + step + "）：全員必須回 exact B、不經過 A：viaA=" + inA[0]);
            var rootNow = rootSnapshot(e);
            c.assertTrue(rootBefore.equals(rootNow) && !e.f.controller().rearmRequiresPlayerClose() && !e.bController.rearmRequiresPlayerClose(),
                    "RETURN_CHANGED_ROOT（" + step + "）：A 不變、兩端都不上 latch：diff=" + M7HomePassageSupport.snapshotDiff(rootBefore, rootNow, e.frame));
            then.run();
        });
    }

    /** {@link #ready} 之後記下 A 的快照，B 上電出發，SUPERPOSITION 時把 SID 與快照交給 {@code then}。 */
    private static void entered(TestContext c, HomeEntry e, String step, BiConsumer<UUID, Map<String, Object>> then) {
        ready(e, "unselected/" + step, () -> {
            M7HomePassageSupport.sealSnapshotFloor(e.a, e.frame);
            var rootBefore = rootSnapshot(e);
            power(e.b, e.frame, true);
            var sid = e.requireArming("DEPARTURE_REJECTED（" + step + "）").sessionUuid();
            e.awaitSuperposition("unselected/" + step, row -> then.accept(sid, rootBefore));
        });
    }

    /** 兩人入走廊、都沒有選門：一人喝牛奶、另一人藥效自然到期、B 斷電，三次都整組回 exact B，列移除、A 不變；失去的藥效不退款。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_unselected_returns_windows", tickLimit = 4000)
    public void unselected_returns_to_station_on_milk_expiry_and_power_loss(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 2, hooks, true);
        var first = e.player(0);
        var second = e.player(1);
        e.guard(() -> ready(e, "unselected", () -> {
            M7HomePassageSupport.sealSnapshotFloor(e.a, e.frame);
            var rootBefore = rootSnapshot(e);
            cancelled(c, e, "牛奶", rootBefore, () -> c.assertTrue(first.clearStatusEffects() && !first.hasStatusEffect(ModEffects.QUANTUM_STATE), "一人喝牛奶"), () -> {
                c.assertTrue(!first.hasStatusEffect(ModEffects.QUANTUM_STATE) && second.hasStatusEffect(ModEffects.QUANTUM_STATE), "BUFF_REFUNDED：喝牛奶的人不退款，另一人保留");
                first.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1_000_000));
                cancelled(c, e, "藥效到期", rootBefore, () -> {
                    second.removeStatusEffect(ModEffects.QUANTUM_STATE);
                    second.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1));
                    // 假連線不經網路 tick，效果不會自己倒數；執行原生 network handler 用的 playerTick，讓它自然到期（比照 M2 的到期案）。
                    second.playerTick();
                    c.assertTrue(!second.hasStatusEffect(ModEffects.QUANTUM_STATE), "另一人的藥效自然到期");
                }, () -> {
                    c.assertTrue(!second.hasStatusEffect(ModEffects.QUANTUM_STATE), "BUFF_REFUNDED：到期的人不退款");
                    second.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1_000_000));
                    cancelled(c, e, "斷電", rootBefore, () -> power(e.b, e.frame, false), e::finish);
                });
            });
        }));
    }

    /** 唯一的參與者在走廊斷線：列轉 RETURNING、保留未返還與占用；重新登入之後才由正式 recovery 送回 exact B，列移除、A 不變。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_unselected_relog_windows", tickLimit = 2400)
    public void unselected_returns_to_station_after_relog(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var step = "重新登入";
            entered(c, e, step, (sid, rootBefore) -> {
                var offline = e.f.players.removeFirst();
                hooks.add(offline::close);
                var profile = offline.player().getGameProfile();
                offline.disconnect();
                awaitReturning(c, e, sid, step, () -> e.hold(10, () -> {
                    var held = e.homeRow();
                    if (held == null || held.participants().getFirst().returned() || !gate().globalChamberBusy(e.server, e.chamber))
                        throw new GameTestException("OFFLINE_RETURNED：離線的人不可當作已返還，艙仍占用：row=" + held);
                }, () -> {
                    var rejoined = new ConnectedGameTestPlayer(e.a, profile);
                    e.f.players.add(rejoined);
                    c.assertTrue(rejoined.player().getServerWorld() == e.corridor(), "前提：照 playerdata 先回到走廊：" + rejoined.player().getServerWorld().getRegistryKey().getValue());
                    backAtStation(c, e, sid, step, rootBefore, () -> {
                        c.assertTrue(rejoined.player().hasStatusEffect(ModEffects.QUANTUM_STATE), "重新登入不改藥效");
                        e.finish();
                    });
                }));
            });
        });
    }

    /**
     * 未選定時在走廊死亡：重生之後送回 exact B（不是 A，也不留在 spawn），列移除；他掉的物品（火把 7 支）隨返還到 B 艙內。重生照真客戶端走
     * {@code onClientStatus(PERFORM_RESPAWN)}，之後每 tick 有原生 teleport 封包就 ACK（比照 {@code M7HomeSelectGameTests.corridor_death_returns_to_exact_b_with_returned}）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_corridor_death_windows", tickLimit = 2400)
    public void corridor_death_respawns_at_station(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var step = "走廊死亡";
            entered(c, e, step, (sid, rootBefore) -> {
                var connection = e.f.players.getFirst();
                var player = connection.player();
                var uuid = player.getUuid();
                c.assertTrue(player.getInventory().count(Items.TORCH) == 7, "前提：身上有 7 支火把");
                // 原生 damage 在傳送確認之前（假連線不回確認）會被 invulnerable 擋下，所以直接以原版的死亡流程（health 0＋onDeath）。
                player.setHealth(0.0f);
                player.onDeath(player.getDamageSources().genericKill());
                c.assertTrue(!player.isAlive() && player.getInventory().count(Items.TORCH) == 0, "前提：他在走廊內死亡、物品已掉落");
                awaitReturning(c, e, sid, step, () -> e.hold(5, () -> {
                    var held = e.homeRow();
                    if (held == null || held.participants().getFirst().returned()) throw new GameTestException("DEAD_RETURNED：死亡期間不得記 Returned：row=" + held);
                }, () -> {
                    player.networkHandler.onClientStatus(new ClientStatusC2SPacket(ClientStatusC2SPacket.Mode.PERFORM_RESPAWN));
                    var respawned = e.server.getPlayerManager().getPlayer(uuid);
                    c.assertTrue(respawned != null && respawned != player && respawned.isAlive() && respawned.networkHandler.player == respawned, "前提：真重生之後是新的、活著的玩家實體");
                    hooks.add(() -> { if (e.server.getPlayerManager().getPlayer(uuid) == respawned) e.server.getPlayerManager().remove(respawned); });
                    e.awaitReleased(sid, "unselected/" + step, () -> M7HomeSelectGameTests.ack(connection), () -> {
                        c.assertTrue(e.server.getPlayerManager().getPlayer(uuid) == respawned && respawned.isAlive() && e.inB(respawned), "DEATH_NOT_BACK_AT_STATION：重生之後必須送回 exact B：world="
                                + respawned.getServerWorld().getRegistryKey().getValue() + " pos=" + respawned.getPos());
                        int torches = torchesInB(e) + respawned.getInventory().count(Items.TORCH);
                        c.assertTrue(torches == 7, "DROPS_NOT_AT_STATION：走廊掉的物品必須隨返還到 B 艙內：" + torches);
                        var rootNow = rootSnapshot(e);
                        c.assertTrue(rootBefore.equals(rootNow), "RETURN_CHANGED_ROOT（" + step + "）：A 不變：diff=" + M7HomePassageSupport.snapshotDiff(rootBefore, rootNow, e.frame));
                        e.finish();
                    });
                }));
            });
        });
    }

    // ---------------------------------------------------------------- 1.3.3 S10：從投影艙出發的列，任何人最多被占住 5 分鐘（上限以 ReturnWaitLimit 縮短）

    private static final int S10_LIMIT = 200;

    /** 列已移除、艙不再占用；{@code since} 是列轉 RETURNING 被看到的 server tick，放開不得早於上限。 */
    private static void s10Released(TestContext c, HomeEntry e, String step, int since, Runnable then) {
        M7HomeClosureGameTests.until(c, "s10/" + step + "/released", S10_LIMIT + 400, () -> e.homeRow() == null && !gate().globalChamberBusy(e.server, e.chamber), e.step(() -> {
            int waited = e.server.getTicks() - since;
            c.assertTrue(waited >= S10_LIMIT - 5, "S10_TOO_EARLY（" + step + "）：上限 " + S10_LIMIT + " ticks 之前不得放開：只等了 " + waited);
            then.run();
        }), e.timeout("s10/" + step + "/released"));
    }

    /**
     * 唯一的參與者在走廊斷線、不回來：上限之內列保留、艙占用（不當作已返還）；滿上限之後列移除、艙放開。之後他登入時還在走廊座標，由走廊救援送出走廊，物品不變。
     * 防的風險：從投影艙出發的隊伍有人掉線，當站與原艙永久占用、隊友困在平行宇宙（H2-2）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_s10_offline_released_windows", tickLimit = 3000)
    public void s10_offline_participant_is_released_after_the_limit(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var step = "離線逾時";
            entered(c, e, step, (sid, rootBefore) -> {
                var offline = e.f.players.removeFirst();
                hooks.add(offline::close);
                var profile = offline.player().getGameProfile();
                ReturnWaitLimit.shorten(c, hooks, S10_LIMIT);
                offline.disconnect();
                awaitReturning(c, e, sid, step, () -> {
                    int since = e.server.getTicks();
                    e.hold(S10_LIMIT - 60, () -> {
                        var held = e.homeRow();
                        if (held == null || held.participants().getFirst().returned() || !gate().globalChamberBusy(e.server, e.chamber))
                            throw new GameTestException("S10_TOO_EARLY（" + step + "）：上限之內離線的人不可當作已返還，艙仍占用：row=" + held);
                    }, () -> s10Released(c, e, step, since, () -> {
                        var rejoined = new ConnectedGameTestPlayer(e.a, profile);
                        hooks.add(rejoined::close);
                        var back = rejoined.player();
                        c.assertTrue(back.getServerWorld() == e.corridor(), "前提：照 playerdata 先回到走廊：" + back.getServerWorld().getRegistryKey().getValue());
                        M7HomeClosureGameTests.until(c, "s10/" + step + "/rescued", 200, () -> back.getServerWorld() != e.corridor(), e.step(() -> {
                            c.assertTrue(back.isAlive() && back.getInventory().count(Items.TORCH) == 7, "S10_ITEMS_CHANGED（" + step + "）：被送出走廊的人物品不變："
                                    + back.getInventory().count(Items.TORCH));
                            e.finish();
                        }), e.timeout("s10/" + step + "/rescued"));
                    }));
                });
            });
        });
    }

    /**
     * 唯一的參與者在走廊死亡、停在死亡畫面不按重生：上限之內不記 Returned；滿上限之後列移除、艙放開，他掉在走廊的物品仍隨返還送到 B 艙內。之後他按重生，照原版回到重生點（不在走廊）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_s10_death_screen_released_windows", tickLimit = 3000)
    public void s10_participant_on_the_death_screen_is_released_after_the_limit(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var step = "死亡畫面逾時";
            entered(c, e, step, (sid, rootBefore) -> {
                var player = e.f.players.getFirst().player();
                var uuid = player.getUuid();
                ReturnWaitLimit.shorten(c, hooks, S10_LIMIT);
                player.setHealth(0.0f);
                player.onDeath(player.getDamageSources().genericKill());
                c.assertTrue(!player.isAlive() && player.getInventory().count(Items.TORCH) == 0, "前提：他在走廊內死亡、物品已掉落");
                awaitReturning(c, e, sid, step, () -> {
                    int since = e.server.getTicks();
                    e.hold(S10_LIMIT - 60, () -> {
                        var held = e.homeRow();
                        if (held == null || held.participants().getFirst().returned()) throw new GameTestException("S10_TOO_EARLY（" + step + "）：上限之內死亡中不得記 Returned：row=" + held);
                    }, () -> s10Released(c, e, step, since, () -> {
                        c.assertTrue(!player.isAlive() && e.server.getPlayerManager().getPlayer(uuid) == player, "前提：放開時他仍停在死亡畫面");
                        c.assertTrue(torchesInB(e) == 7, "S10_DROPS_LOST（" + step + "）：走廊掉的物品隨返還到 B 艙內：" + torchesInB(e));
                        player.networkHandler.onClientStatus(new ClientStatusC2SPacket(ClientStatusC2SPacket.Mode.PERFORM_RESPAWN));
                        var respawned = e.server.getPlayerManager().getPlayer(uuid);
                        hooks.add(() -> { if (e.server.getPlayerManager().getPlayer(uuid) == respawned) e.server.getPlayerManager().remove(respawned); });
                        c.assertTrue(respawned != null && respawned != player && respawned.isAlive() && respawned.getServerWorld() != e.corridor(),
                                "S10_RESPAWN_IN_CORRIDOR（" + step + "）：重生之後不在走廊：" + (respawned == null ? "none" : respawned.getServerWorld().getRegistryKey().getValue()));
                        e.finish();
                    }));
                });
            });
        });
    }

    /**
     * 1.3.3 S21：從投影艙出發的一趟，走廊裡放 300 把木劍（不能堆疊；加玩家超過每趟 256 的上限）：這一趟返還，照樣收尾，300 把劍全部回到 B 艙內、走廊沒有留下。
     * 防的風險：超量時返還因為同一個上限被拒，收不了尾，掉落物放到消失。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_s21_over_limit_returns_windows", tickLimit = 3000)
    public void s21_over_limit_trip_returns_to_station_with_every_item(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var step = "超量返還";
            entered(c, e, step, (sid, rootBefore) -> {
                for (int i = 0; i < 300; i++) {
                    var at = e.pages.toPhysical(sid, 3.5, 1.1, 8 + 0.25 * i);
                    c.assertTrue(e.corridor().spawnEntity(new ItemEntity(e.corridor(), at.x, at.y, at.z, new net.minecraft.item.ItemStack(Items.WOODEN_SWORD), 0, 0, 0)), "前提：劍放進走廊");
                }
                awaitReturning(c, e, sid, step, () -> e.awaitReleased(sid, "s21/" + step, null, () -> {
                    var inB = e.b.getEntitiesByClass(ItemEntity.class, ChamberGeometry.interiorBox(e.frame), item -> item.getStack().isOf(Items.WOODEN_SWORD));
                    int left = 0;
                    for (var entity : e.corridor().iterateEntities()) if (entity instanceof ItemEntity item && !item.isRemoved() && item.getStack().isOf(Items.WOODEN_SWORD)) left++;
                    c.assertTrue(inB.size() == 300 && left == 0, "S21_ITEMS_LOST（" + step + "）：300 把劍全部回到 B 艙內：艙內 " + inB.size() + "、走廊還有 " + left);
                    inB.forEach(ItemEntity::discard);
                    e.finish();
                }));
            });
        });
    }

    private static int torchesInB(HomeEntry e) {
        return e.b.getEntitiesByClass(ItemEntity.class, ChamberGeometry.interiorBox(e.frame), item -> item.getStack().isOf(Items.TORCH)).stream().mapToInt(item -> item.getStack().getCount()).sum();
    }

    // ---------------------------------------------------------------- V17：M7 時期的重試記號

    /**
     * M7 存檔留下的 {@code CandidateRetryRequiresLow}（從 NBT 讀回；M8 spec 7.8）：為真時協調器照 M7 停在 3、不出發。三條清除規則各走一次：當站實際斷電、玩家親手關門、checked
     * ARMING（直接呼叫 {@code start}，它不看這個記號）。每次清除之後照常出發，出發、取消都不再設它。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_legacy_retry_flag_windows", tickLimit = 2400)
    public void legacy_entry_retry_flag_clears_by_m7_rules(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, true);
        var player = e.player(0);
        e.guard(() -> ready(e, "legacy_retry", () -> {
            blockedByLegacyFlag(c, e, "斷電");
            power(e.b, e.frame, false);
            c.assertTrue(!e.bController.candidateRetryRequiresLow() && comparator(e.b, e.frame) == 0, "LOW_KEPT_RETRY：當站斷電清記號、0：" + comparator(e.b, e.frame));
            power(e.b, e.frame, true);
            departedWithoutFlag(c, e, "斷電", () -> {
                blockedByLegacyFlag(c, e, "親手關門");
                c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, true) && e.bController.candidateRetryRequiresLow(), "玩家親手開門不清記號");
                c.assertTrue(useDoor(e.b, e.frame, player) && plainDoor(e.b, e.frame, false), "玩家親手關門");
                departedWithoutFlag(c, e, "親手關門", () -> {
                    blockedByLegacyFlag(c, e, "ARMING");
                    var result = gate().start(e.b, e.bController, e.ids());
                    c.assertTrue(result == StartResult.STAGING, "DEPARTURE_REJECTED：start 不看重試記號：" + result);
                    departedWithoutFlag(c, e, "ARMING", e::finish);
                });
            });
        }));
    }

    /** B 沒有電時把記號從存檔讀回（Controller 自己的 NBT，記號改成 true），再上電：協調器照 M7 停在 3、不出發。 */
    private static void blockedByLegacyFlag(TestContext c, HomeEntry e, String step) {
        var saved = e.bController.createNbt(e.b.getRegistryManager());
        c.assertTrue(saved.contains("CandidateRetryRequiresLow") && !saved.getBoolean("CandidateRetryRequiresLow"), "RETRY_SET_BY_M8（" + step + "）：M8 不設這個記號：" + saved);
        saved.putBoolean("CandidateRetryRequiresLow", true);
        e.bController.read(saved, e.b.getRegistryManager());
        power(e.b, e.frame, true);
        c.assertTrue(e.bController.candidateRetryRequiresLow() && comparator(e.b, e.frame) == 3 && e.homeRow() == null && !gate().globalChamberBusy(e.server, e.chamber),
                "LEGACY_RETRY_IGNORED（" + step + "）：M7 存檔的記號為真時停在 3、不出發：comparator=" + comparator(e.b, e.frame) + " row=" + e.homeRow());
    }

    // ---------------------------------------------------------------- V17：M7 列在 M8 build 照原意完成（M8 T13）

    /**
     * M8 T13（spec V17、7.8）：M8 build 讀到的 M7 列（RecordVersion 2，8 參數建構子，沒有 Explore）照 M7 的原意完成。以正式 journal 入口造已選 HOME 的 DORMANT（沿
     * {@code M7HomeChainPhases.dormant}），同一列接著走兩段：
     * <ol>
     * <li>已選 HOME → M7 續行：HomePassage 推進這個 SID，參與者走出再走進 B → checked COLLAPSING；列與磁碟上的原始 NBT 都仍是 RecordVersion 2、沒有 Explore。</li>
     * <li>CLOSE 待收尾 → M7 收尾：A 停用，原艙停止防線 latch ROOT_DISABLED，回程終局 owner 凍結 CLOSE 並收尾：收據 ROOT_DISABLED、收據的列是 RecordVersion 2、B 門開、
     *     列移除、艙不再被占用。</li>
     * </ol>
     * 協調器的 B 分支不開放（不呼叫 {@code enableEntry}），所以 B 有電、門關、參與者在艙內也不會另外出發。「M7 列未選定 → 回 B」與舊候選列（V17 (c)(d)）不在這一案：
     * (c) 的 GameTest 兩種做法都不成立：正式出發之後以 checked restore 拿掉 Explore，journal 以 {@code REJECTED} 拒絕（提交邊只允許 HOME 選擇邊拿掉 Explore）；以正式 journal
     * 入口直接造的 M7 列沒有 SSM runtime，當站斷電時協調器不轉 RETURNING（{@code LOW_NOT_RETURNING}）。依使用者 2026-12-09 的同意改成原生列 {@code explore-old-unselected}
     * （M7ExplorePhases）；(d) 沒有試做，交 V20 的既有案（M5 GameTest 的 M4 時期 SOURCE 收據案與 M5 跨 JVM 鏈 w10、w11；controller 接受的偏離，2026-12-09）；重試記號在
     * {@link #legacy_entry_retry_flag_clears_by_m7_rules}。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_explore_m7_rows_windows", tickLimit = 2400)
    public void m7_rows_finish_with_original_meaning_under_m8(TestContext c) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 1, hooks, true);
        e.guard(() -> {
            var sid = m7Dormant(e);
            M7HomeProbe.enableHomePassage(sid);
            hooks.add(() -> M7HomeProbe.disableHomePassage(sid));
            var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(e.server).registry());
            hooks.add(() -> lifecycle.setEnabled(e.chamber, true));
            reenterB(e, sid, "m7_rows", () -> M7HomeClosureGameTests.until(c, "m7_rows/collapsing", 200,
                    () -> e.homeRow() != null && e.homeRow().state() == SessionState.COLLAPSING, e.step(() -> {
                        var collapsing = e.homeRow();
                        var disk = M7HomeCorridorGameTests.diskRow(e.server, sid);
                        c.assertTrue(collapsing.sessionUuid().equals(sid) && collapsing.homeSelected() && collapsing.explore().isEmpty() && disk != null
                                && disk.getInt("RecordVersion") == 2 && !disk.contains("Explore"),
                                "M7_ROW_CHANGED：M7 列續行之後仍是 RecordVersion 2、沒有 Explore：" + collapsing + " disk=" + disk);
                        c.assertTrue(lifecycle.setEnabled(e.chamber, false), "M8_T13_PRECONDITION：A 停用");
                        M7HomeClosureGameTests.until(c, "m7_rows/closed", 400, () -> e.homeRow() == null && !gate().globalChamberBusy(e.server, e.chamber), e.step(() -> {
                            var receipt = receipt(e, sid);
                            c.assertTrue(receipt.isPresent() && receipt.get().explore().isEmpty() && receipt.get().home().closeIntent() instanceof HomeSessionRecord.Close close
                                    && close.reason() == HomeSessionRecord.CloseReason.ROOT_DISABLED && close.doorGoal() == HomeSessionRecord.DoorGoal.OPEN,
                                    "M7_ROW_NOT_CLOSED_BY_M7：M7 列照 M7 以 ROOT_DISABLED 收尾，收據的列是 RecordVersion 2：" + receipt);
                            c.assertTrue(plainDoor(e.b, e.frame, true), "M7_ROW_DOOR：ROOT_DISABLED 收尾之後 B 門一般開門");
                            c.assertTrue(lifecycle.setEnabled(e.chamber, true), "M8_T13_PRECONDITION：A 重新啟用");
                            e.finish();
                        }), e.timeout("m7_rows/closed"));
                    }), e.timeout("m7_rows/collapsing")));
        });
    }

    /** 以正式 journal 入口造 M7 列（8 參數建構子）已選 HOME 的 DORMANT：ARMING → SUPERPOSITION → MEASURED＋HOME → 返還 → 清租約；磁碟上的列是 RecordVersion 2。 */
    private static UUID m7Dormant(HomeEntry e) {
        var sid = UUID.randomUUID();
        var id = e.player(0).getUuid();
        var spot = e.player(0).getPos();
        var lease = new SessionRecoveryRecord.SpaceLease(0, new BlockBox(680000, 64, 680000, 680006, 70, 680006));
        var empty = new HomeSessionRecord.Home(new HomeSessionRecord.Unselected(), -1, -1, -1, List.of(), List.of(), Optional.empty(), -1, new HomeSessionRecord.None(), Optional.empty());
        var out = List.of(new SessionRecoveryRecord.Participant(id, spot, Vec3d.ZERO, 0, 0, new NbtCompound(), false));
        var back = List.of(new SessionRecoveryRecord.Participant(id, spot, Vec3d.ZERO, 0, 0, new NbtCompound(), true));
        var arming = new HomeSessionRecord(sid, e.chamber, e.root, e.entry, out, List.of(lease), SessionState.ARMING, empty);
        e.beforeClose(() -> { if (e.journal.allFlushedSessions().containsKey(sid)) M4CandidateTestAccess.removeMeasuredForTeardown(e.server, sid); });
        e.c.assertTrue(gate().claimProvisional(e.server, e.chamber, sid), "M8_T13_FIXTURE：先占後寫");
        e.c.assertTrue(e.journal.admitHome(e.server, arming).committed() && gate().finishProvisional(e.server, e.chamber, sid), "M8_T13_FIXTURE：ARMING 未 checked");
        var active = arming.withState(SessionState.SUPERPOSITION);
        e.c.assertTrue(e.journal.commitHomeRestore(e.server, arming, active).committed(), "M8_T13_FIXTURE：SUPERPOSITION 未 checked");
        var selected = new HomeSessionRecord.Home(new HomeSessionRecord.Selected(new DoorKey(sid, 1, DoorKey.DoorWallSide.POSITIVE_LATERAL), id, e.server.getOverworld().getTime()),
                -1, -1, -1, List.of(), List.of(), Optional.empty(), -1, new HomeSessionRecord.None(), Optional.empty());
        var measured = new HomeSessionRecord(sid, e.chamber, e.root, e.entry, out, List.of(lease), SessionState.MEASURED, selected);
        e.c.assertTrue(e.journal.commitHomeRestore(e.server, active, measured).committed(), "M8_T13_FIXTURE：HOME 選擇未 checked");
        var returned = new HomeSessionRecord(sid, e.chamber, e.root, e.entry, back, List.of(lease), SessionState.MEASURED, selected);
        e.c.assertTrue(e.journal.commitHomeRollForward(e.server, measured, returned).committed(), "M8_T13_FIXTURE：返還未 checked");
        var dormant = new HomeSessionRecord(sid, e.chamber, e.root, e.entry, back, List.of(), SessionState.MEASURED, selected);
        e.c.assertTrue(e.journal.commitHomeRollForward(e.server, returned, dormant).committed(), "M8_T13_FIXTURE：清租約未 checked");
        var disk = M7HomeCorridorGameTests.diskRow(e.server, sid);
        e.c.assertTrue(disk != null && disk.getInt("RecordVersion") == 2 && !disk.contains("Explore"), "M8_T13_FIXTURE：磁碟上的 M7 列是 RecordVersion 2：" + disk);
        return sid;
    }

    /** 參與者以原生移動走出 B（門外兩格），HomePassage 觀察到他在艙外（推進至少兩次）之後再走進 B 艙內：DORMANT 的進入邊緣。 */
    private static void reenterB(HomeEntry e, UUID sid, String label, Runnable then) {
        var player = e.player(0);
        e.c.assertTrue(new SessionTransferService().move(player, e.b, M7ExploreFixture.front(e), Vec3d.ZERO, 0, 0) && !e.inB(player), "M8_T13_PRECONDITION：參與者走出 B");
        int from = M7HomeProbe.homePassageTicks(sid);
        M7HomeClosureGameTests.until(e.c, label + "/outside", 40, () -> M7HomeProbe.homePassageTicks(sid) >= from + 2, e.step(() -> {
            var inside = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(e.frame, 1, 1, 3));
            e.c.assertTrue(new SessionTransferService().move(player, e.b, inside, Vec3d.ZERO, 0, 0) && e.inB(player), "M8_T13_PRECONDITION：參與者走進 B");
            then.run();
        }), e.timeout(label + "/outside"));
    }

    /** 這個 SID 的單 SID 收據（{@code <save>/data/quantumchamber_home_receipts/<SID>.dat}）。 */
    private static Optional<HomeSessionRecord> receipt(HomeEntry e, UUID sid) {
        try { return new HomeReceiptStore(e.server.getSavePath(WorldSavePath.ROOT)).lookup(sid); }
        catch (java.io.IOException failure) { throw new GameTestException("M8_T13：讀不到收據：" + failure); }
    }

    /** 這次清除之後已出發（checked ARMING）、記號為假；B 斷電返還之後仍是假。 */
    private static void departedWithoutFlag(TestContext c, HomeEntry e, String step, Runnable then) {
        var sid = e.requireArming("LEGACY_RETRY_NOT_CLEARED（" + step + "）").sessionUuid();
        c.assertTrue(!e.bController.candidateRetryRequiresLow(), "LEGACY_RETRY_NOT_CLEARED（" + step + "）：出發之後記號為假");
        e.lowCancel(sid, "legacy_retry/" + step, () -> {
            c.assertTrue(!e.bController.candidateRetryRequiresLow(), "RETRY_SET_BY_M8（" + step + "）：取消、返還之後記號仍為假");
            then.run();
        });
    }

    // ---------------------------------------------------------------- M9 T8：投影艙出發被拒的提示（spec 3、V09、[D-27]）

    /** 投影艙 B 的觀察對象：B 的 Controller 與艙內兩位參與者，callback 以 {@code HomeEntry.step} 包住。 */
    private static M9StartRejectionSupport.Watch watch(HomeEntry e) {
        return new M9StartRejectionSupport.Watch(e.c, e.b, e.frame, List.copyOf(e.f.players), e::step);
    }

    /**
     * 五類共用（spec V09）：{@code induce} 造出原因（回傳解除的動作），B 上電的那一次刷新出發被拒，艙內兩位參與者各恰一則 {@code key}；之後 199 ticks 內不再送、第 200 tick
     * 的刷新再送；{@code change} 時疊上平台不支援（投影艙的平台檢查排在其他原因之前），立即改送平台的提示、拿掉之後立即改回；解除原因之後出發（checked ARMING）、紀錄清除；
     * 比較器始終 7、燈號 2。最後 B 斷電返還。
     */
    private static void rejectCategory(TestContext c, String label, String key, java.util.function.BiFunction<HomeEntry, M2CorridorGameTests.TestHooks, Runnable> induce,
            boolean change) {
        var hooks = new M2CorridorGameTests.TestHooks();
        // 投影艙電路 spec 第 4 節：A 沒電時會先以原艙檢查的原因拒絕（排在走廊、資料、journal 之前），所以 A 一開始就供電。
        var e = new HomeEntry(c, 2, hooks, true);
        e.guard(() -> ready(e, label, () -> {
            var resolve = induce.apply(e, hooks);
            var w = watch(e);
            w.drain();
            power(e.b, e.frame, true);
            w.requireEach(key, label + "（第一次被拒）");
            w.requireReady(label + "（第一次被拒）");
            M9StartRejectionSupport.dedupe(w, key, label, () -> {
                if (change) {
                    CheckpointPlatformFault[] platform = {null};
                    M9StartRejectionSupport.categoryChange(w, key, M9StartRejectionSupport.PLATFORM_UNSUPPORTED, () -> {
                        platform[0] = CheckpointPlatformFault.simulateUnsupported(e.server);
                        hooks.add(platform[0]::close);
                    }, () -> platform[0].close(), label);
                }
                M9StartRejectionSupport.resolved(w, resolve, label);
                var sid = e.requireArming("M9_REJECT_RESOLVED_NOT_DEPARTED（" + label + "）").sessionUuid();
                e.lowCancel(sid, label, e::finish);
            });
        }));
    }

    /** {@code player} 被另一座艙的旅程佔用：塌縮 fixture（COLLAPSING、他尚未返還、塌縮流程暫停；M5§5 的 occupies）。回傳移除 fixture 的動作；hooks 釋放時也移除。 */
    private static Runnable occupy(HomeEntry e, M2CorridorGameTests.TestHooks hooks, UUID player) {
        var owned = new java.util.ArrayList<UUID>();
        hooks.add(() -> M5GameTestSupport.cleanupFixtures(e.server, owned));
        var far = e.frame.controllerPos().add(4000, 0, 4000);
        M5GameTestSupport.collapseFixtureOwnedBy(e.server, M4CandidateTestAccess.origin(UUID.randomUUID(), far), Map.of(player, false),
                List.of(new SessionRecoveryRecord.SpaceLease(10021, new BlockBox(1000, 80, 1000, 1006, 86, 1006))), false, SessionState.COLLAPSING, true, owned);
        e.c.assertTrue(!e.journal.participantsAvailable(List.of(player)), "M9_REJECT_FIXTURE：另一座艙的旅程佔用參與者");
        return () -> M5GameTestSupport.cleanupFixtures(e.server, owned);
    }

    /** PARTICIPANT_BUSY：一位參與者仍被另一座艙的旅程佔用（{@code homeEntryCheck} 的 {@code participantsAvailable}）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_projection_reject_participant_busy_windows", tickLimit = 2400)
    public void m7_home_m9_projection_reject_participant_busy_windows(TestContext c) {
        rejectCategory(c, "m7_home_m9_projection_reject_participant_busy_windows", M9StartRejectionSupport.PARTICIPANT_BUSY,
                (e, hooks) -> occupy(e, hooks, e.player(0).getUuid()), false);
    }

    /**
     * PARTICIPANT_RIDING（1.3.3 S6）：B 艙內兩人，其中一位騎在艙內的馬上（{@code homeEntryCheck}，排在參與者忙碌之後）。被拒期間沒有建立旅程、沒有人被移動；
     * 下來之後出發（checked ARMING）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_projection_reject_participant_riding_windows", tickLimit = 2400)
    public void m7_home_m9_projection_reject_participant_riding_windows(TestContext c) {
        var label = "m7_home_m9_projection_reject_participant_riding_windows";
        rejectCategory(c, label, M9StartRejectionSupport.PARTICIPANT_RIDING, (e, hooks) -> M9StartRejectionSupport.ride(e.b, e.frame, e.f.players,
                () -> e.journal.allSessions().values().stream().noneMatch(row -> row.chamberUuid().equals(e.chamber))
                        && ChamberSessions.gateway().presence(e.server, e.chamber) == Presence.NONE, hooks, label), false);
    }

    /** 1.8.1 S1：B 艙內 26 人（{@code homeEntryCheck}；原艙的在 {@code M2CorridorGameTests}）：不出發，每人恰收到一則原因。以前沒有任何提示。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_s1_projection_reject_crew_too_large_windows", tickLimit = 1200)
    public void m7_home_s1_projection_reject_crew_too_large_windows(TestContext c) {
        var label = "m7_home_s1_projection_reject_crew_too_large_windows";
        var e = new HomeEntry(c, 26, new M2CorridorGameTests.TestHooks(), true);
        e.guard(() -> ready(e, label, () -> {
            var w = watch(e);
            w.drain();
            power(e.b, e.frame, true);
            w.requireEach(M9StartRejectionSupport.CREW_TOO_LARGE, label);
            w.requireReady(label);
            power(e.b, e.frame, false);
            e.nextTick(e::finish);
        }));
    }

    /** PLATFORM_UNSUPPORTED：{@code CheckpointPlatformFault}（{@code startHome} 的 {@code checkpointCapable}）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_projection_reject_platform_unsupported_windows", tickLimit = 2400)
    public void m7_home_m9_projection_reject_platform_unsupported_windows(TestContext c) {
        rejectCategory(c, "m7_home_m9_projection_reject_platform_unsupported_windows", M9StartRejectionSupport.PLATFORM_UNSUPPORTED, (e, hooks) -> {
            var fault = CheckpointPlatformFault.simulateUnsupported(e.server);
            hooks.add(fault::close);
            return fault::close;
        }, false);
    }

    /** STORAGE_REPLACED（1.7.0）：別的模組換掉原版的 region 儲存（{@code startHome} 的 {@code ChunkStorageSupport}）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_projection_reject_storage_replaced_windows", tickLimit = 2400)
    public void m7_home_m9_projection_reject_storage_replaced_windows(TestContext c) {
        rejectCategory(c, "m7_home_m9_projection_reject_storage_replaced_windows", M9StartRejectionSupport.STORAGE_REPLACED, (e, hooks) -> {
            var fault = ChunkStorageFault.replaced(e.server);
            hooks.add(fault::close);
            return fault::close;
        }, false);
    }

    /** DATA_UNAVAILABLE：discovery 讀不到（{@code admitHomeStart} 的 {@code freezeCandidateContext}；投影艙不需要設定 context，{@code /reload} 失敗照樣出發）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_projection_reject_data_unavailable_windows", tickLimit = 2400)
    public void m7_home_m9_projection_reject_data_unavailable_windows(TestContext c) {
        rejectCategory(c, "m7_home_m9_projection_reject_data_unavailable_windows", M9StartRejectionSupport.DATA_UNAVAILABLE, (e, hooks) -> {
            var fault = M5GameTestSupport.installCheckedReadFault(e.c, dev.quantumchamber.candidate.UniverseDiscoveryState.FILE_NAME, 0, Integer.MAX_VALUE, hooks);
            return () -> M5TestHooks.CHECKED_READ_FAULT.remove(fault);
        }, true);
    }

    /** CORRIDOR_FULL：走廊容量 fixture（{@code reserveHomeInitial} 被拒）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_projection_reject_corridor_full_windows", tickLimit = 2400)
    public void m7_home_m9_projection_reject_corridor_full_windows(TestContext c) {
        rejectCategory(c, "m7_home_m9_projection_reject_corridor_full_windows", M9StartRejectionSupport.CORRIDOR_FULL,
                (e, hooks) -> M9TestHooks.fillCorridor(e.c, hooks), true);
    }

    /** JOURNAL_UNAVAILABLE：初始 ARMING 的寫出在 flush 開頭失敗、journal 還原、沒有殘留（{@code admitHome} 未 checked）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_projection_reject_journal_unavailable_windows", tickLimit = 2400)
    public void m7_home_m9_projection_reject_journal_unavailable_windows(TestContext c) {
        rejectCategory(c, "m7_home_m9_projection_reject_journal_unavailable_windows", M9StartRejectionSupport.JOURNAL_UNAVAILABLE, (e, hooks) -> {
            var fault = new M5GameTestSupport.FlushFault(e.server, "M9 T8 GameTest 受控：投影艙初始 ARMING 的 journal 寫出失敗", Integer.MAX_VALUE,
                    journal -> journal.allSessions().values().stream().anyMatch(row -> row instanceof HomeSessionRecord home && home.chamberUuid().equals(e.chamber)
                            && home.state() == SessionState.ARMING && !journal.allFlushedSessions().containsKey(home.sessionUuid())));
            M5GameTestSupport.installFlushProbe(e.c, fault, hooks);
            return fault::disarm;
        }, true);
    }

    /**
     * 經 Controller 關門（[D-27]，spec 3.3）：B 斷電時參與者親手開門、B 上電（門開著，資格預覽不通過、不呼叫 start），再由 {@code clicker} 按 B 的 Controller 關門；
     * 同一 tick 延後刷新出發被拒（平台不支援）。艙內兩位參與者各恰一則平台的提示、沒有艙體字句；參與者自己按時由協調器送（onUse 不再送），艙外的人（operator，不是參與者）
     * 按時由 onUse 對他送一則。比較器 7、燈號 2。最後 B 斷電、拿掉平台模擬。
     */
    private static void rejectByControllerClick(TestContext c, String label, boolean participant) {
        var hooks = new M2CorridorGameTests.TestHooks();
        var e = new HomeEntry(c, 2, hooks, false);
        e.guard(() -> ready(e, label, () -> {
            var fault = CheckpointPlatformFault.simulateUnsupported(e.server);
            hooks.add(fault::close);
            c.assertTrue(useDoor(e.b, e.frame, e.player(0)) && plainDoor(e.b, e.frame, true), "M9_REJECT_FIXTURE：參與者親手開門");
            power(e.b, e.frame, true);
            c.assertTrue(comparator(e.b, e.frame) != 7, "M9_REJECT_FIXTURE：門開著時資格預覽不通過、不呼叫 start：" + comparator(e.b, e.frame));
            var w = watch(e);
            var clicker = participant ? e.f.players.getFirst() : e.f.operator;
            w.drain();
            M5GameTestSupport.hud(e.f.operator);
            c.assertTrue(M5GameTestSupport.interact(e.b, e.frame.controllerPos(), clicker.player()).isAccepted() && plainDoor(e.b, e.frame, false),
                    "按 B 的 Controller 關門（" + label + "）");
            M9StartRejectionSupport.requireClickPrompts(w, clicker, participant, M9StartRejectionSupport.PLATFORM_UNSUPPORTED, label);
            power(e.b, e.frame, false);
            e.nextTick(() -> {
                fault.close();
                e.finish();
            });
        }));
    }

    /** 經 Controller 關門 (a)：按的人是艙內參與者。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_projection_reject_controller_click_participant_windows", tickLimit = 1200)
    public void m7_home_m9_projection_reject_controller_click_participant_windows(TestContext c) {
        rejectByControllerClick(c, "m7_home_m9_projection_reject_controller_click_participant_windows", true);
    }

    /** 經 Controller 關門 (b)：按的人在艙外（不是參與者）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_projection_reject_controller_click_outside_windows", tickLimit = 1200)
    public void m7_home_m9_projection_reject_controller_click_outside_windows(TestContext c) {
        rejectByControllerClick(c, "m7_home_m9_projection_reject_controller_click_outside_windows", false);
    }

    /**
     * 兩個原因同時成立（參與者忙碌＋平台不支援；Step 0 記下的現行次序：{@code startHome} 的平台檢查排在 {@code homeEntryCheck} 的參與者檢查之前）：送出的是第一個原因
     * PLATFORM_UNSUPPORTED。拿掉平台模擬、強制刷新：立即改送 PARTICIPANT_BUSY（類別改變）。移除佔用之後出發、紀錄清除；B 斷電返還。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m7_home_m9_projection_reject_first_reason_windows", tickLimit = 1200)
    public void m7_home_m9_projection_reject_first_reason_windows(TestContext c) {
        var label = "m7_home_m9_projection_reject_first_reason_windows";
        var hooks = new M2CorridorGameTests.TestHooks();
        // 投影艙電路 spec 第 4 節：解除原因之後的出發要 A 有電。
        var e = new HomeEntry(c, 2, hooks, true);
        e.guard(() -> ready(e, label, () -> {
            var release = occupy(e, hooks, e.player(0).getUuid());
            var fault = CheckpointPlatformFault.simulateUnsupported(e.server);
            hooks.add(fault::close);
            var w = watch(e);
            w.drain();
            power(e.b, e.frame, true);
            w.requireEach(M9StartRejectionSupport.PLATFORM_UNSUPPORTED, label + "（兩個原因同時成立：送第一個原因）");
            w.requireReady(label + "（兩個原因）");
            fault.close();
            w.refresh();
            w.requireEach(M9StartRejectionSupport.PARTICIPANT_BUSY, label + "（拿掉平台模擬之後：立即改送參與者忙碌）");
            w.requireReady(label + "（只剩參與者忙碌）");
            M9StartRejectionSupport.resolved(w, release, label);
            var sid = e.requireArming("M9_REJECT_RESOLVED_NOT_DEPARTED（" + label + "）").sessionUuid();
            e.lowCancel(sid, label, e::finish);
        }));
    }
}
