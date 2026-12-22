package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M5GameTestSupport.whenTicks;
import static dev.quantumchamber.gametest.M5UniverseHold.asTestFailure;
import static dev.quantumchamber.gametest.M5UniverseHold.awaitConvergedThenComplete;
import static dev.quantumchamber.gametest.M5UniverseHold.begin;
import static dev.quantumchamber.gametest.M5UniverseSupport.newCollapse;
import static dev.quantumchamber.gametest.M5UniverseSupport.openOrigin;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberPowerState;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessionGateway.EntryVerdict;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.ChamberState;
import dev.quantumchamber.chamber.StartRejectionNotices;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.DepartureRootCheck;
import dev.quantumchamber.collapse.DepartureRootCheckFixture;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.exploration.UniverseCodeLookup;
import dev.quantumchamber.gametest.mixin.ChunkTicketManagerTestAccessor;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.status.ChamberStatusService;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * G1 R1b 的 M5 run GameTest（spec 4.2 第 5、8 點，9.1 的 V06、V07；plan 讀碼勘誤第 1、17、20、21 點）：查看平行宇宙裡的投影艙 B，「原艙」那一行讀原艙 A；
 * A 沒有載入時，查看不載入它、不取票。
 * <ul>
 * <li>放 M5 run（讀碼勘誤第 1 點）：投影艙一定要配置宇宙，default run 的 boundary oracle 不允許。batch 前綴 {@code m5_universe_}，第一個動作是
 *     {@link M5UniverseHold#begin}，最後是 {@link M5UniverseHold#awaitConvergedThenComplete}，catalog 增量 1（只有 U）。不經旅程、不需要原生 checkpoint。</li>
 * <li>佈置（讀碼勘誤第 20 點）：宇宙 U 是 {@code openOrigin} 加暫停塌縮流程的 {@code newCollapse}（RESOLVE 之後交出）；原艙 A 是主世界遠處的
 *     {@link M5GameTestSupport.RemoteOrigin}（協調器自己登記，紀錄的電位是 POWERED）；投影 B 是 test 經權威與索引在 U 同座標寫的 COMPLETE 投影，控制器上方放紅石塊、
 *     刷新一次（B 的 {@code instanceKind} 與有沒有電在這裡才寫入），前提是端點判定 VERIFIED。B 的門開著、艙內沒有人，協調器不會出發。</li>
 * <li>查看直接呼叫 {@link ChamberStatusService#report}（讀碼勘誤第 21 點）：玩家是 DormantOrigin 那位，留在主世界（傳過去會在 U 產生一大片區塊）。兩個入口由 R1a、R2 的案涵蓋。</li>
 * <li>V07 與 V06 合成一案、同一座 A（讀碼勘誤第 21 點：少一個宇宙與一次遠處地形產生）：先 V07（A 已載入、沒電），再 V06（A 卸載）。斷言訊息以段名開頭。</li>
 * </ul>
 */
public final class G1ProjectionStatusGameTests implements FabricGameTest {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber-testmod");
    private static final String STATUS = "message.quantumchamber.status.";
    /** 遠處原艙 A 的控制器。登記與投影紀錄會留在 M5 run 的世界裡，座標不能和別案重複（30003、30203 已用掉，R1b Step0 核過）。 */
    private static final BlockPos ROOT = new BlockPos(30403, 100, 30403);

    /** 預期的一則訊息描述，格式同 {@link ExplorationGameTestSupport#describe}（同 {@code G1StatusGameTests}）。 */
    private static String s(String key, Object... args) {
        var out = new StringBuilder(STATUS).append(key).append('(');
        for (int i = 0; i < args.length; i++) out.append(i == 0 ? "" : ",").append(args[i]);
        return out.append(')').toString();
    }

    /** 先讀掉之前的封包，對 {@code connection} 的玩家查看 {@code world} 裡 {@code controller} 這座控制器，回傳這次收到的狀態報告行。 */
    private static List<String> report(ConnectedGameTestPlayer connection, ServerWorld world, BlockPos controller) {
        connection.drainOutbound(Object.class);
        ChamberStatusService.report(connection.player(), world, controller);
        return ExplorationGameTestSupport.chat(connection).stream().filter(message -> message.startsWith(STATUS)).toList();
    }

    /** 照 {@code M5UniverseProjectionGameTests.completeProjection}（private，不改那個檔）：經權威與索引在 U 寫一座 COMPLETE 投影；三步都成功時回 true。 */
    private static boolean completeProjection(MinecraftServer server, ServerWorld universe, ChamberFrame frame, UUID chamber, UniverseId id) {
        var authorities = CollapseAuthorities.get(server);
        var index = ProjectionProtectionIndex.get(server);
        var pending = authorities.writeProjection(new ProjectionLedger.Entry(chamber, id, DimensionRole.OVERWORLD, frame.controllerPos(), frame.outwardFacing(),
                ProjectionLedger.Entry.Status.PENDING));
        index.confirmed(pending);
        boolean written = ProjectionWriter.write(universe, frame, ProjectionWriter.Mode.FIRST_WRITE).status() == ProjectionWriter.Status.WRITTEN;
        var complete = authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE));
        index.confirmed(complete);
        return pending.status() == CollapseAuthorities.WriteResult.Status.WRITTEN && written && complete.status() == CollapseAuthorities.WriteResult.Status.WRITTEN;
    }

    private static boolean allLoaded(ServerWorld world, Set<ChunkPos> chunks) {
        return chunks.stream().allMatch(chunk -> world.getChunkManager().getWorldChunk(chunk.x, chunk.z) != null);
    }

    /** 這個世界的 ticket 表，排除原版讀方塊時加的 UNKNOWN 暫時票（讀碼勘誤第 17 點）；依 chunk 排序，同一格的票依字串排序。只讀。 */
    private static Map<Long, List<String>> tickets(ServerWorld world) {
        var index = ((ChunkTicketManagerTestAccessor) world.getChunkManager().chunkLoadingManager.getTicketManager()).quantumchamberTest$getTicketsByPosition();
        var tickets = new TreeMap<Long, List<String>>();
        for (var entry : index.long2ObjectEntrySet()) {
            var held = new ArrayList<String>();
            for (var ticket : entry.getValue()) if (ticket.getType() != ChunkTicketType.UNKNOWN) held.add(ticket.toString());
            if (!held.isEmpty()) {
                Collections.sort(held);
                tickets.put(entry.getLongKey(), held);
            }
        }
        return tickets;
    }

    /**
     * V07 再 V06（見類別說明）。
     * <ol>
     * <li>V07：A 斷電、刷新（登記的電位寫成 OFF），A 的 {@code homeChunks} 都已載入（{@code rootChunksLoaded} 為真）。報告是「原艙：沒有供電」與乙 9 的「原艙沒有供電」；
     *     查看前後 B 的重試記號、出發被拒的上一則都不變。</li>
     * <li>V06：解除 A 的強制載入，有界等待（最多 200 tick，前例 {@code door_reload}）A 的 {@code homeChunks} 全部沒有載入（不用 {@code remote.unloaded()}，它只看
     *     bunker 的 chunk）。報告是「目前沒有載入；最後記錄：沒電，已啟用」、可以出發還差進艙與關門，以及「關門出發時會先檢查原艙」的註記。查看前後：
     *     {@code DepartureRootCheck} 的票數是 0、主世界的 root_check 票數相同、A 的 {@code homeChunks} 都沒有載入、兩個世界排除 UNKNOWN 之後的票相同（讀碼勘誤第 17 點）。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m5_universe_g1_projection_status", tickLimit = 600)
    public void projection_status_reads_root_without_loading(TestContext context) {
        begin(context, "projection_status_reads_root_without_loading");
        var overworld = context.getWorld();
        var server = overworld.getServer();
        var hooks = new M2CorridorGameTests.TestHooks();
        var origin = openOrigin(context, hooks);
        M5GameTestSupport.RemoteOrigin remote;
        try {
            remote = M5GameTestSupport.RemoteOrigin.open(context, ROOT, hooks);
        } catch (RuntimeException failure) { throw asTestFailure(context, "fixture", failure); }
        // B 是 A 在 U 同座標、同朝向的投影；查看的人是 DormantOrigin 那位（留在主世界）
        var frame = remote.frame;
        var controllerPos = frame.controllerPos();
        var rootChunks = M7HomeEntryTicketGameTests.homeChunks(frame);
        var connection = origin.connection;
        newCollapse(context, origin, hooks, true, List.of(), (resolved, universe, sid, originChamber, id) -> remote.whenRegistered((registered, rootChamber) -> {
            // ---- 佈置投影 B（讀碼勘誤第 20 點）
            M5GameTestSupport.forceProjectionChunks(universe, frame, hooks);
            context.assertTrue(completeProjection(server, universe, frame, rootChamber, id), "G1_PROJECTION_FIXTURE：COMPLETE 投影沒有寫成");
            ChamberProtectionService.get().authorizedMutation(() -> {
                universe.setBlockState(controllerPos.up(), Blocks.REDSTONE_BLOCK.getDefaultState());
            });
            ChamberControllerBlock.refreshState(universe, controllerPos);
            var b = M5GameTestSupport.controller(universe, frame);
            var verdict = ChamberSessions.gateway().entryStatus(universe, b);
            context.assertTrue(verdict == EntryVerdict.VERIFIED && b.instanceKind() == ChamberInstanceKind.PROJECTION && b.wasPowered()
                            && b.chamberState() == ChamberState.IDLE,
                    "G1_PROJECTION_FIXTURE：B 應該是已核實、有電、門開著的 IDLE：verdict=" + verdict + " kind=" + b.instanceKind() + " powered=" + b.wasPowered()
                            + " state=" + b.chamberState());
            var code = UniverseCodeLookup.codeOf(server, universe.getRegistryKey()).orElse(null);
            context.assertTrue(code != null && code.matches("U-\\d+(-[0-9a-f]{4})?"), "G1_PROJECTION_FIXTURE：U 的短代號讀不到：" + code);
            var thisLine = s("this.projection", s("size.standard"), code);
            var powerLine = s("power.other", s("powered.yes"), s("structure.complete"));
            var lampLine = s("lamp", s("lamp.idle"), 3);

            // ---- 1.4.0 W5：投影艙缺一格外殼時端點判定是 UNVERIFIED，但原因看得出來是結構，只列結構
            var missing = ChamberGeometry.localToWorld(frame, 0, 3, 3);
            var casing = universe.getBlockState(missing);
            ChamberProtectionService.get().authorizedMutation(() -> { universe.setBlockState(missing, Blocks.AIR.getDefaultState()); });
            var brokenVerdict = ChamberSessions.gateway().entryStatus(universe, b);
            var broken = report(connection, universe, controllerPos);
            ChamberProtectionService.get().authorizedMutation(() -> { universe.setBlockState(missing, casing); });
            context.assertTrue(casing.isOf(ModBlocks.ADAPTIVE_ALLOY) && brokenVerdict == EntryVerdict.UNVERIFIED,
                    "W5_BROKEN_SETUP：拿掉的應該是外殼，端點判定應該是 UNVERIFIED：" + casing + " verdict=" + brokenVerdict);
            var shell = s("fault.shell");
            var expectedBroken = List.of(s("title"), thisLine, s("power.other", s("powered.yes"), s("structure.incomplete", shell)), lampLine, s("root.unknown"),
                    s("depart.blocked", s("reason.structure", shell)), s("next", s("advice.projection_structure")));
            context.assertTrue(broken.equals(expectedBroken), "W5_BROKEN_REPORT：結構不完整的投影艙應該只列結構原因：\n actual=" + broken + "\n expected=" + expectedBroken);
            context.assertTrue(ChamberSessions.gateway().entryStatus(universe, b) == EntryVerdict.VERIFIED, "W5_BROKEN_SETUP：補回外殼之後端點應該恢復 VERIFIED");

            // ---- V07：A 已載入但沒電
            overworld.setBlockState(remote.power, Blocks.AIR.getDefaultState());
            ChamberControllerBlock.refreshState(overworld, ROOT);
            var rootRecord = ChamberRegistryState.get(server).registry().records().get(rootChamber);
            context.assertTrue(rootRecord != null && rootRecord.powerState() == ChamberPowerState.OFF && rootRecord.enabled() && !overworld.isReceivingRedstonePower(ROOT),
                    "V07_SETUP：A 斷電刷新之後，登記應該是 OFF、已啟用：" + rootRecord);
            context.assertTrue(allLoaded(overworld, rootChunks) && HomeEndpointAuthority.rootChunksLoaded(server, remote.authority(rootChamber)),
                    "V07_SETUP：A 的 homeChunks 應該都已載入（不然會走「沒載入」那條）：loaded=" + M7HomeEntryTicketGameTests.loaded(overworld, rootChunks)
                            + " of " + rootChunks.size());
            boolean retryBefore = b.candidateRetryRequiresLow();
            var rejectionBefore = StartRejectionNotices.lastCategory(universe, controllerPos);
            // 規格席 M1：B 沒有出發過，查看之前不該有出發被拒的紀錄；不然查看又記一筆同類的，前後相等也抓不到
            context.assertTrue(rejectionBefore.isEmpty(), "V07_SETUP：查看之前 B 不該有出發被拒的紀錄：" + rejectionBefore);
            var v07 = report(connection, universe, controllerPos);
            var expectedV07 = List.of(s("title"), thisLine, powerLine, lampLine, s("root.low"),
                    s("depart.blocked", s("reason.root_unpowered")), s("next", s("advice.root_unpowered")));
            context.assertTrue(v07.equals(expectedV07), "V07：原艙已載入但沒電的報告不符：\n actual=" + v07 + "\n expected=" + expectedV07);
            context.assertTrue(b.candidateRetryRequiresLow() == retryBefore && StartRejectionNotices.lastCategory(universe, controllerPos).equals(rejectionBefore),
                    "V07：查看不該動 B 的重試記號或出發被拒的紀錄：retry " + retryBefore + "→" + b.candidateRetryRequiresLow() + " rejection " + rejectionBefore
                            + "→" + StartRejectionNotices.lastCategory(universe, controllerPos));

            // ---- V06：A 卸載之後
            remote.unload();
            whenTicks(context, registered + 1, 200, () -> !M7HomeEntryTicketGameTests.anyLoaded(overworld, rootChunks), unloadedAt -> {
                int serverTicketsBefore = DepartureRootCheck.tickets(server);
                int rootCheckTicketsBefore = DepartureRootCheckFixture.tickets(overworld);
                var overworldTicketsBefore = tickets(overworld);
                var universeTicketsBefore = tickets(universe);
                var v06 = report(connection, universe, controllerPos);
                var loadedAfter = M7HomeEntryTicketGameTests.loaded(overworld, rootChunks);
                int serverTicketsAfter = DepartureRootCheck.tickets(server);
                int rootCheckTicketsAfter = DepartureRootCheckFixture.tickets(overworld);
                var expectedV06 = List.of(s("title"), thisLine, powerLine, lampLine, s("root.unloaded", s("last.off"), s("last.enabled")),
                        s("depart.can", s("step.enter") + s("separator.reason") + s("step.close")), s("note.root_check"));
                context.assertTrue(v06.equals(expectedV06), "V06：原艙沒載入的報告不符：\n actual=" + v06 + "\n expected=" + expectedV06);
                context.assertTrue(loadedAfter.isEmpty(), "V06：查看之後 A 的 homeChunks 不該載入：" + loadedAfter);
                context.assertTrue(serverTicketsBefore == 0 && serverTicketsAfter == 0,
                        "V06：DepartureRootCheck 的票數應該是 0：before=" + serverTicketsBefore + " after=" + serverTicketsAfter);
                context.assertTrue(rootCheckTicketsAfter == rootCheckTicketsBefore,
                        "V06：主世界的 root_check 票數前後不同：before=" + rootCheckTicketsBefore + " after=" + rootCheckTicketsAfter);
                var overworldTicketsAfter = tickets(overworld);
                var universeTicketsAfter = tickets(universe);
                context.assertTrue(overworldTicketsAfter.equals(overworldTicketsBefore) && universeTicketsAfter.equals(universeTicketsBefore),
                        "V06：排除 UNKNOWN 之後的票前後不同：\n overworld before=" + overworldTicketsBefore + "\n overworld after=" + overworldTicketsAfter
                                + "\n universe before=" + universeTicketsBefore + "\n universe after=" + universeTicketsAfter);
                // 偶發失敗的診斷：A 卸載花了幾個 tick（有界等待的上限是 200）
                LOGGER.info("G1_PROJECTION_STATUS resolved={} registered={} unloadedAt={} unloadTicks={} rootChunks={}", resolved, registered, unloadedAt,
                        unloadedAt - registered, rootChunks.size());
                hooks.release();
                awaitConvergedThenComplete(context, 1, 20);
            }, () -> "V06_SETUP：解除強制載入之後 A 的 homeChunks 仍有載入：" + M7HomeEntryTicketGameTests.loaded(overworld, rootChunks), hooks);
        }));
    }
}
