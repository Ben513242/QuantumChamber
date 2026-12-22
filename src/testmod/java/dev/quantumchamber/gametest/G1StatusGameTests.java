package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberRecord;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessionGateway;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.ChamberState;
import dev.quantumchamber.chamber.StartRejection;
import dev.quantumchamber.chamber.StartRejectionNotices;
import dev.quantumchamber.collapse.DepartureRootCheck;
import dev.quantumchamber.gametest.mixin.ChunkTicketManagerTestAccessor;
import dev.quantumchamber.status.ChamberStatusReaderFixture;
import dev.quantumchamber.universe.DimensionRole;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.command.argument.EntityAnchorArgumentType;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;

/**
 * G1 R1a 的 default run GameTest：{@code /quantumchamber status} 查看原艙（spec 3.1、3.4、4.2、4.3；9.1 的 V04、V05、V11 指令路徑與身分不符）。
 * <ul>
 * <li>原艙的佈置（{@link #registeredOrigin}）：門開著的 7×7×7、控制器上方紅石塊，呼叫 {@code refreshState} 讓協調器自己登記；不用 {@code attemptArm}（它只在就緒時登記）。</li>
 * <li>玩家用 {@link ConnectedGameTestPlayer}（讀得到聊天封包），站在門外 3 格、看著控制器。</li>
 * <li>每案獨立 batch：gamerule 與讀取替換點是全域的，也避免同 batch 平行案子的訊息混進來。不配置宇宙、不碰 catalog（default run 的 M4 boundary oracle）。</li>
 * <li>訊息以 key 與參數比對（{@link ExplorationGameTestSupport#describe} 的格式），不比中文；key 以字面值寫，不讀 production 常數。</li>
 * <li>佈置、玩家、回覆與前後比較（{@link #witness}）的小工具是 package-private，R2 的 {@link G1SpyglassGameTests} 共用。</li>
 * </ul>
 */
public final class G1StatusGameTests implements FabricGameTest {
    private static final String STATUS = "message.quantumchamber.status.";

    // ---------------------------------------------------------------- 小工具

    /** 預期的一則訊息描述：{@code message.quantumchamber.status.<key>(參數,…)}，格式同 {@link ExplorationGameTestSupport#describe}。 */
    static String s(String key, Object... args) {
        var out = new StringBuilder(STATUS).append(key).append('(');
        for (int i = 0; i < args.length; i++) out.append(i == 0 ? "" : ",").append(args[i]);
        return out.append(')').toString();
    }

    /** 佈置好的原艙（已登記、有電、IDLE、門開著、艙內沒有人）用指令查看的完整報告：原艙，可以出發，還差進艙與關門。 */
    static List<String> idleOpenReport() {
        return List.of(
                s("title"),
                s("this.origin", s("size.standard"), s("place.home_world")),
                s("power.origin", s("powered.yes"), s("enabled.yes"), s("structure.complete")),
                s("lamp", s("lamp.idle"), 3),
                s("depart.can", s("step.enter") + s("separator.reason") + s("step.close")));
    }

    record Origin(ChamberFrame frame, ChamberControllerBlockEntity controller) { }

    /**
     * 原艙的佈置（brief R1a「測試」）：門開著的 7×7×7（NORTH），控制器上方放紅石塊（不通知鄰格，同 M1 的 {@code attempt}），再呼叫 {@code refreshState}，由協調器自己登記
     * （{@code ChamberPowerCoordinator.java:135-147}）。斷言登記檔有這座的紀錄、控制器的 UUID 相同、狀態是 IDLE、有電。
     */
    static Origin registeredOrigin(TestContext context) {
        var world = context.getWorld();
        var frame = ChamberGameTestBuilder.build(context, true, Direction.NORTH, false);
        world.setBlockState(frame.controllerPos().up(), Blocks.REDSTONE_BLOCK.getDefaultState(), Block.NOTIFY_LISTENERS);
        ChamberControllerBlock.refreshState(world, frame.controllerPos());
        var controller = (ChamberControllerBlockEntity) world.getBlockEntity(frame.controllerPos());
        var record = record(world, frame);
        context.assertTrue(controller != null && controller.chamberUuid() != null
                        && record.filter(found -> found.chamberUuid().equals(controller.chamberUuid())).isPresent(),
                "G1_FIXTURE_REGISTERED：協調器沒有登記這座原艙：" + record);
        context.assertTrue(controller.chamberState() == ChamberState.IDLE && controller.wasPowered(),
                "G1_FIXTURE_IDLE：佈置好的原艙應該是有電的 IDLE：" + controller.chamberState() + " powered=" + controller.wasPowered());
        return new Origin(frame, controller);
    }

    static Optional<ChamberRecord> record(ServerWorld world, ChamberFrame frame) {
        return ChamberRegistryState.get(world.getServer()).registry().findOrigin(world.getRegistryKey().getValue(),
                DimensionRole.fromVanillaKey(world.getRegistryKey()).orElseThrow(), frame);
    }

    /** 連上一位玩家，站在門外 3 格（腳在控制器下一格的高度、不受重力），看著控制器的中心。 */
    static ConnectedGameTestPlayer outsideLookingAtController(TestContext context, ChamberFrame frame) {
        var connection = new ConnectedGameTestPlayer(context.getWorld());
        var player = connection.player();
        player.setNoGravity(true);
        var feet = Vec3d.ofBottomCenter(frame.controllerPos().offset(frame.outwardFacing(), 3).down());
        player.teleport(context.getWorld(), feet.x, feet.y, feet.z, Set.of(), 0, 0);
        look(player, Vec3d.ofCenter(frame.controllerPos()));
        return connection;
    }

    private static void look(ServerPlayerEntity player, Vec3d target) {
        player.lookAt(EntityAnchorArgumentType.EntityAnchor.EYES, target);
    }

    /** 從 {@code from} 看向 {@code to} 的 {yaw, pitch}（算法同原版 {@code Entity.lookAt}）。 */
    private static float[] rotationTo(Vec3d from, Vec3d to) {
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        float pitch = (float) -(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * (180.0 / Math.PI));
        float yaw = (float) (Math.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        return new float[] {MathHelper.wrapDegrees(yaw), MathHelper.wrapDegrees(pitch)};
    }

    /** {@code connection} 收到的聊天訊息裡，狀態報告與指令錯誤（{@code message.quantumchamber.status.*}、原版 {@code command.*}）的描述，依送出順序。 */
    static List<String> replies(ConnectedGameTestPlayer connection) {
        return ExplorationGameTestSupport.chat(connection).stream().filter(message -> message.startsWith(STATUS) || message.startsWith("command.")).toList();
    }

    /** 先讀掉 {@code listener} 之前的封包，以 {@code source} 執行 {@code command}，回傳 {@code listener} 這次收到的 {@link #replies}。 */
    private static List<String> run(ConnectedGameTestPlayer listener, ServerCommandSource source, String command) {
        listener.drainOutbound(Object.class);
        source.getServer().getCommandManager().executeWithPrefix(source, command);
        return replies(listener);
    }

    /** 玩家自己執行 {@code /quantumchamber status}。 */
    static List<String> statusAsSelf(ConnectedGameTestPlayer connection) {
        return run(connection, connection.player().getCommandSource(), "quantumchamber status");
    }

    static Map<BlockPos, BlockState> doors(ServerWorld world, ChamberFrame frame) {
        var doors = new HashMap<BlockPos, BlockState>();
        for (var pos : ChamberGeometry.bulkheadPositions(frame)) doors.put(pos, world.getBlockState(pos));
        return doors;
    }

    // ---------------------------------------------------------------- V05：指令

    /** V05：看著控制器執行，聊天欄收到完整報告（原艙，可以出發，還差進艙與關門）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_status_report")
    public void status_command_matches_report(TestContext context) {
        var origin = registeredOrigin(context);
        var connection = outsideLookingAtController(context, origin.frame());
        try {
            var replies = statusAsSelf(connection);
            context.assertTrue(replies.equals(idleOpenReport()), "G1_STATUS_REPORT：報告的行與 key 不符：" + replies);
        } finally {
            connection.close();
        }
        context.complete();
    }

    /**
     * V05：gamerule {@code sendCommandFeedback=false} 時報告照樣出現（報告用 {@code sendMessage}，不是 {@code sendFeedback}）。對照：同一個 gamerule 下，用 {@code sendFeedback}
     * 回覆的 {@code /quantumchamber journal} 沒有回覆，證明這個 gamerule 真的生效。gamerule 是全服的，在 finally 還原。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_status_feedback_gamerule")
    public void status_command_ignores_feedback_gamerule(TestContext context) {
        var server = context.getWorld().getServer();
        var rule = context.getWorld().getGameRules().get(GameRules.SEND_COMMAND_FEEDBACK);
        boolean previous = rule.get();
        var origin = registeredOrigin(context);
        var connection = outsideLookingAtController(context, origin.frame());
        try {
            rule.set(false, server);
            var control = ExplorationGameTestSupport.journal(connection, "");
            context.assertTrue(control.isEmpty(), "G1_STATUS_FEEDBACK_CONTROL：sendCommandFeedback=false 時 journal 應該沒有回覆：" + control);
            var replies = statusAsSelf(connection);
            context.assertTrue(replies.equals(idleOpenReport()), "G1_STATUS_FEEDBACK：sendCommandFeedback=false 時報告不完整：" + replies);
        } finally {
            rule.set(previous, server);
            connection.close();
        }
        context.complete();
    }

    /**
     * V05、D-12：沒看著控制器回 {@code error.target}：看著控制器旁的外殼（打到方塊，但不是控制器）、看著天空（什麼都沒打到）、旁觀者看著控制器。對照：同一位玩家看著控制器時回報告。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_status_needs_target")
    public void status_command_needs_target(TestContext context) {
        var origin = registeredOrigin(context);
        var frame = origin.frame();
        var connection = outsideLookingAtController(context, frame);
        var player = connection.player();
        var target = List.of(s("error.target"));
        try {
            look(player, Vec3d.ofCenter(frame.controllerPos().offset(frame.outwardFacing().rotateYClockwise())));
            var shell = statusAsSelf(connection);
            look(player, player.getEyePos().add(0, 10, 0));
            var sky = statusAsSelf(connection);
            look(player, Vec3d.ofCenter(frame.controllerPos()));
            var control = statusAsSelf(connection);
            player.changeGameMode(GameMode.SPECTATOR);
            var spectator = statusAsSelf(connection);
            context.assertTrue(shell.equals(target), "G1_STATUS_TARGET_SHELL：看著外殼應該回 error.target：" + shell);
            context.assertTrue(sky.equals(target), "G1_STATUS_TARGET_SKY：什麼都沒看著應該回 error.target：" + sky);
            context.assertTrue(control.equals(idleOpenReport()), "G1_STATUS_TARGET_CONTROL：看著控制器應該回報告：" + control);
            context.assertTrue(spectator.equals(target), "G1_STATUS_TARGET_SPECTATOR：旁觀者應該回 error.target：" + spectator);
        } finally {
            connection.close();
        }
        context.complete();
    }

    /**
     * V05、spec 3.1：只限玩家本人。op 以 {@code /execute as <看著控制器的玩家>} 執行時，執行者收到 {@code error.owner}、對方什麼都沒收到；主控台直接執行也回 {@code error.owner}。
     * 對照：本人執行照常回報告。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_status_owner_only")
    public void status_command_owner_only(TestContext context) {
        var server = context.getWorld().getServer();
        var origin = registeredOrigin(context);
        var owner = outsideLookingAtController(context, origin.frame());
        var operator = new ConnectedGameTestPlayer(context.getWorld());
        try {
            var own = statusAsSelf(owner);
            context.assertTrue(own.equals(idleOpenReport()), "G1_STATUS_OWNER_CONTROL：本人查看應該回報告：" + own);
            owner.drainOutbound(Object.class);
            var toOperator = run(operator, operator.player().getCommandSource().withLevel(2),
                    "execute as " + owner.player().getUuidAsString() + " run quantumchamber status");
            var toOwner = replies(owner);
            context.assertTrue(toOperator.equals(List.of(s("error.owner"))) && toOwner.isEmpty(),
                    "G1_STATUS_EXECUTE_AS：執行者只收到 error.owner、對方什麼都沒收到：" + toOperator + " " + toOwner);
            var console = new ExplorationGameTestSupport.CapturedOutput();
            server.getCommandManager().executeWithPrefix(server.getCommandSource().withOutput(console), "quantumchamber status");
            context.assertTrue(console.messages().equals(List.of(s("error.owner"))), "G1_STATUS_CONSOLE：主控台應該回 error.owner：" + console.messages());
        } finally {
            operator.close();
            owner.close();
        }
        context.complete();
    }

    /**
     * V05、spec 3.1：目標用玩家本身的眼睛與視線，不用指令來源的位置與朝向。
     * <ol>
     * <li>玩家看著控制器，指令來源移到 60 格高、朝天（{@code /execute positioned … rotated …}）：照常回報告。</li>
     * <li>玩家朝天，指令來源放在玩家眼睛的位置、朝向控制器的中心（和 {@code lookAt} 同一個算法）：回 {@code error.target}。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_status_player_view")
    public void status_command_uses_player_view(TestContext context) {
        var origin = registeredOrigin(context);
        var frame = origin.frame();
        var connection = outsideLookingAtController(context, frame);
        var player = connection.player();
        try {
            var eye = player.getCameraPosVec(1.0f);
            var far = run(connection, player.getCommandSource().withLevel(2), String.format(Locale.ROOT,
                    "execute positioned %.3f %.3f %.3f rotated 0 -90 run quantumchamber status", eye.x, eye.y + 60, eye.z));
            look(player, eye.add(0, 10, 0));
            var toward = rotationTo(eye, Vec3d.ofCenter(frame.controllerPos()));
            var near = run(connection, player.getCommandSource().withLevel(2), String.format(Locale.ROOT,
                    "execute positioned %.3f %.3f %.3f rotated %.3f %.3f run quantumchamber status", eye.x, eye.y, eye.z, toward[0], toward[1]));
            context.assertTrue(far.equals(idleOpenReport()), "G1_STATUS_VIEW_PLAYER：玩家看著控制器時，指令來源的位置與朝向不影響：" + far);
            context.assertTrue(near.equals(List.of(s("error.target"))), "G1_STATUS_VIEW_SOURCE：玩家沒看著控制器時，指令來源看著也不算：" + near);
        } finally {
            connection.close();
        }
        context.complete();
    }

    // ---------------------------------------------------------------- V04：查看不改世界（指令入口）

    /** 查看前後要相同的東西（同一個 tick）。 */
    record Witness(Map<BlockPos, BlockState> blocks, List<Object> controller, int comparator, Optional<ChamberRecord> record,
            ChamberSessionGateway.Presence presence, Optional<StartRejection> lastRejection, int rootCheckTickets,
            Map<Long, List<String>> tickets, List<Long> loadedChunks) { }

    /** 控制器周圍要核對載入狀態的 chunk 半徑（涵蓋觸及距離屬性上限 64 格）。 */
    private static final int CHUNK_RADIUS = 5;

    static Witness witness(ServerWorld world, ChamberFrame frame, ChamberControllerBlockEntity controller) {
        var pos = frame.controllerPos();
        var blocks = doors(world, frame);
        blocks.put(pos, world.getBlockState(pos));
        List<Object> entity = Arrays.asList(world.getBlockEntity(pos) == controller, controller.isRemoved(), controller.chamberUuid(),
                controller.instanceKind(), controller.chamberState(), controller.wasPowered(), controller.powerInitialized(),
                controller.activationBlocked(), controller.candidateRetryRequiresLow(), controller.rearmRequiresPlayerClose());
        int comparator = world.getBlockState(pos).getComparatorOutput(world, pos);
        // 讀碼勘誤第 17 點：原版讀方塊沒命中 chunk cache 時會加 UNKNOWN 暫時票（區塊已載入也加），排除之後各類票要相同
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
        var center = new ChunkPos(pos);
        var loaded = new ArrayList<Long>();
        for (int dx = -CHUNK_RADIUS; dx <= CHUNK_RADIUS; dx++) {
            for (int dz = -CHUNK_RADIUS; dz <= CHUNK_RADIUS; dz++) {
                if (world.getChunkManager().getWorldChunk(center.x + dx, center.z + dz) != null) loaded.add(ChunkPos.toLong(center.x + dx, center.z + dz));
            }
        }
        return new Witness(blocks, entity, comparator, record(world, frame), ChamberSessions.localPresence(world, pos),
                StartRejectionNotices.lastCategory(world, pos), DepartureRootCheck.tickets(world.getServer()), tickets, loaded);
    }

    /**
     * V04（指令入口）：同一個 tick 內，查看前後這些都不變：門、控制器方塊（含燈號）、block entity 的 {@code ChamberState}、有沒有電、重試記號、要親手開關門、門交易故障、UUID、
     * 比較器、登記紀錄（含電位與等級）、旅程狀態（沒有開始旅程）、出發被拒的紀錄、{@code DepartureRootCheck} 的票、排除 UNKNOWN 之後的各類票、控制器周圍 chunk 的載入狀態。
     * 查看之後 {@code DepartureRootCheck} 的票數是 0（spec 9.1 V04）。
     * <p>先拿掉控制器上方的紅石塊、不通知鄰格：快取仍是有電，實際已經沒電。查看若誤呼叫供電協調（{@code refreshState}），電位、狀態、燈號、比較器與登記的電位都會變，
     * 這裡才看得出來（不然 IDLE 的艙刷新一次也還是 IDLE）。同一個佈置也驗 D-3「電用快取」：完整報告要寫有電。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_status_changes_nothing")
    public void status_command_changes_nothing(TestContext context) {
        var world = context.getWorld();
        var origin = registeredOrigin(context);
        var frame = origin.frame();
        var pos = frame.controllerPos();
        var connection = outsideLookingAtController(context, frame);
        try {
            world.setBlockState(pos.up(), Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
            context.assertTrue(origin.controller().wasPowered() && !world.isReceivingRedstonePower(pos),
                    "G1_STATUS_UNCHANGED_SETUP：快取應該仍是有電、實際沒電");
            var before = witness(world, frame, origin.controller());
            var replies = statusAsSelf(connection);
            var after = witness(world, frame, origin.controller());
            // D-3、spec 4.2 第 3 點：「有電」用快取，所以實際沒電時報告仍寫有電（完整報告和佈置好的原艙相同）
            context.assertTrue(replies.equals(idleOpenReport()), "G1_STATUS_UNCHANGED_REPLIED：報告要用快取的電（有電）：" + replies);
            context.assertTrue(before.equals(after), "G1_STATUS_UNCHANGED：查看前後不同：\n before=" + before + "\n after=" + after);
            // spec 9.1 V04：DepartureRootCheck 的票數是 0（default run 沒有會產生這種票的案；別案漏了票時這裡會紅）
            int rootCheckTickets = DepartureRootCheck.tickets(world.getServer());
            context.assertTrue(rootCheckTickets == 0, "G1_STATUS_ROOT_CHECK_TICKETS：查看之後 DepartureRootCheck 的票數應該是 0：" + rootCheckTickets);
        } finally {
            connection.close();
        }
        context.complete();
    }

    // ---------------------------------------------------------------- 重疊（乙 6）

    /** 1.3.3 S17：還沒登記的艙和一筆舊紀錄重疊時，只有舊艙的控制器還在才報告「重疊、無法登記」；控制器已不在的舊紀錄供電時會自動讓出位置，不叫玩家移開艙。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_status_overlap")
    public void status_reports_overlap_only_while_the_other_chamber_exists(TestContext context) {
        var world = context.getWorld();
        var frame = ChamberGameTestBuilder.build(context, true, Direction.NORTH, false);
        var other = new ChamberFrame(frame.controllerPos().east(6), Direction.NORTH);
        ChamberRegistryState.get(world.getServer()).registry().registerOrigin(world.getRegistryKey().getValue(), DimensionRole.OVERWORLD, other);
        var connection = outsideLookingAtController(context, frame);
        try {
            var abandoned = statusAsSelf(connection);
            context.assertTrue(!abandoned.isEmpty() && abandoned.stream().noneMatch(line -> line.contains(s("reason.overlap"))), "G1_STATUS_ABANDONED_OVERLAP：控制器已不在的舊紀錄不算重疊：" + abandoned);
            dev.quantumchamber.chamber.ChamberProtectionService.get().authorizedMutation(() -> world.setBlockState(other.controllerPos(),
                    dev.quantumchamber.registry.ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, Direction.NORTH), Block.NOTIFY_LISTENERS));
            var occupied = statusAsSelf(connection);
            context.assertTrue(occupied.stream().anyMatch(line -> line.contains(s("reason.overlap"))), "G1_STATUS_OVERLAP：另一座艙的控制器還在時報告重疊：" + occupied);
        } finally {
            connection.close();
        }
        context.complete();
    }

    // ---------------------------------------------------------------- 身分不符（乙 3）

    /**
     * 讀碼勘誤第 14、15 點：登記好之後把控制器的 UUID 換成別的。第 2 行是沒有大小的「這座：原艙，在原本世界」，供電行沒有啟用欄，結構欄照實際方塊是「完整」，
     * 「出發」行是乙 3、下一步請管理員處理。finally 換回原本的 UUID。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_status_identity")
    public void status_reports_identity_mismatch(TestContext context) {
        var origin = registeredOrigin(context);
        var controller = origin.controller();
        var registered = controller.chamberUuid();
        var connection = outsideLookingAtController(context, origin.frame());
        try {
            controller.setChamberUuid(UUID.randomUUID());
            var replies = statusAsSelf(connection);
            var expected = List.of(
                    s("title"),
                    s("this.origin_unsized", s("place.home_world")),
                    s("power.other", s("powered.yes"), s("structure.complete")),
                    s("lamp", s("lamp.idle"), 3),
                    s("depart.blocked", s("reason.identity")),
                    s("next", s("advice.admin")));
            context.assertTrue(replies.equals(expected), "G1_STATUS_IDENTITY：身分不符的報告不符：" + replies);
        } finally {
            controller.setChamberUuid(registered);
            connection.close();
        }
        context.complete();
    }

    // ---------------------------------------------------------------- V11：讀取丟例外（指令路徑）

    /**
     * V11（指令路徑）：testmod 把讀取換成丟例外的，玩家收到一行 {@code error.unreadable}（不是原版的 {@code command.failed}），門不動。還原之後照常回報告。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "g1_status_reader_failure")
    public void status_command_survives_reader_failure(TestContext context) {
        var world = context.getWorld();
        var origin = registeredOrigin(context);
        var frame = origin.frame();
        var connection = outsideLookingAtController(context, frame);
        try {
            var doors = doors(world, frame);
            List<String> failed;
            ChamberStatusReaderFixture.failing();
            try {
                failed = statusAsSelf(connection);
            } finally {
                ChamberStatusReaderFixture.restore();
            }
            context.assertTrue(failed.equals(List.of(s("error.unreadable"))),
                    "G1_STATUS_UNREADABLE：讀取丟例外時應該只回一行 error.unreadable：" + failed);
            context.assertTrue(doors(world, frame).equals(doors), "G1_STATUS_UNREADABLE_DOORS：門不應該動");
            var recovered = statusAsSelf(connection);
            context.assertTrue(recovered.equals(idleOpenReport()), "G1_STATUS_UNREADABLE_RESTORED：還原之後應該照常回報告：" + recovered);
        } finally {
            ChamberStatusReaderFixture.restore();
            connection.close();
        }
        context.complete();
    }
}
