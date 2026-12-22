package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M5CollapseFixture.EVERYONE;
import static dev.quantumchamber.gametest.M5CollapseFixture.FRAME;

import com.google.gson.JsonObject;
import dev.quantumchamber.chamber.ChamberSessionGateway.Presence;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.gametest.M5CollapseRun.HaltAt;
import dev.quantumchamber.gametest.M5CollapseRun.Phase;
import dev.quantumchamber.gametest.M5CollapseRun.Step;
import dev.quantumchamber.gametest.M5TestHooks.CrashWindow;
import dev.quantumchamber.persistence.SessionRecoveryManager;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * 僅 testmod（1.4.0 W6 第 2 項）：從原艙出發、人在走廊、還沒選門時硬當機，再開服（phase 表在 {@link M10AdvancedRecoveryProbe}）。防的風險：走廊中當機之後人被困住、掉物品或物品重複，
 * 或那座艙不能再用。選門之後的當機是 W1，從投影艙出發的是 M7 corridor 族，都不在這裡。
 * <p>當機前一刻：第一位把 5 顆鑽石丟在走廊，接著一次原生存檔（自動存檔碰巧在這時候），第二位再把 3 顆綠寶石丟在走廊，然後 halt。所以重啟之後，鑽石那一堆只在走廊的實體存檔裡（沒送回來就是
 * 吞物），綠寶石只在玩家存檔裡（走廊那一堆也出現就是重複）。
 */
final class CorridorUnselectedChain {
    static final String CRASH = "corridorunselected-crash", RESTART = "corridorunselected-restart";
    private static final String TRIP = "corridorTrip";
    private static final int DIAMONDS = 37, EMERALDS = 21;
    /** 返還之後「附近」的半徑（格，以 Controller 為中心）。 */
    private static final int NEARBY = 16;
    private final M5CollapseRun run;
    private final M5CollapseFixture fixture;
    private List<UUID> participants;
    private UUID chamber;
    /** 這一趟占用的走廊範圍。 */
    private List<SessionRecoveryRecord.SpaceLease> leases;

    CorridorUnselectedChain(M5CollapseRun run) {
        this.run = run;
        fixture = new M5CollapseFixture(run);
    }

    Phase crash() {
        return Phase.halt(List.of(
                new Step("build", 1, () -> {
                    fixture.buildOrigin(2);
                    fixture.moveInside();
                    fixture.players().get(0).getInventory().setStack(0, new ItemStack(Items.DIAMOND, DIAMONDS));
                    fixture.players().get(1).getInventory().setStack(0, new ItemStack(Items.EMERALD, EMERALDS));
                    return true;
                }),
                new Step("departed", 200, this::departed),
                new Step("superposition", 400, this::superposition),
                new Step("crash", 1, this::crashInTheCorridor)))
                .started(fixture::requireFreshWorld);
    }

    Phase restart() {
        return Phase.stop(List.of(
                new Step("join", 1, this::joinInTheCorridor),
                new Step("returned", 400, this::returned),
                new Step("released", 100, this::released),
                new Step("departedAgain", 200, this::departed),
                new Step("superpositionAgain", 400, this::superposition),
                new Step("powerOff", 1, () -> run.source().setBlockState(FRAME.controllerPos().up(), Blocks.AIR.getDefaultState(), 3)),
                new Step("returnedAgain", 400, this::returned),
                new Step("releasedAgain", 100, this::released)))
                .started(this::started);
    }

    /** 真實的 LOW→HIGH 供電與藥效；重啟之後必須是同一座艙、新的旅程。 */
    private boolean departed() throws Exception {
        var arming = fixture.arm(EVERYONE);
        if (arming == null) return false;
        run.expect("sameChamberNewTrip", chamber == null || arming.chamberUuid().equals(chamber) && !arming.sessionUuid().equals(fixture.sid()),
                () -> "chamber=" + arming.chamberUuid() + "（原本 " + chamber + "）session=" + arming.sessionUuid());
        fixture.session(arming.sessionUuid());
        return true;
    }

    /** 358 扇門都能選、兩人都在走廊。 */
    private boolean superposition() {
        var record = run.journal().flushedRecords().get(fixture.sid());
        if (record == null || record.state() != SessionState.SUPERPOSITION || fixture.pages().selectableDoors(fixture.sid()).size() != 358
                || fixture.players().stream().anyMatch(player -> player.getServerWorld() != fixture.corridor())) return false;
        leases = record.spaceLeases();
        return true;
    }

    private boolean crashInTheCorridor() {
        var first = fixture.players().get(0);
        var second = fixture.players().get(1);
        first.dropItem(first.getInventory().removeStack(0, 5), false);
        run.expect("nativeSaveInTheCorridor", run.server().saveAll(false, true, true), () -> "saveAll 回 false");
        second.dropItem(second.getInventory().removeStack(0, 3), false);
        int diamonds = count(Items.DIAMOND, false), emeralds = count(Items.EMERALD, false);
        run.expect("itemsBeforeTheCrash", diamonds == DIAMONDS && emeralds == EMERALDS, () -> "鑽石 " + diamonds + "、綠寶石 " + emeralds);
        var onDisk = M4CandidateTestAccess.diskRecords(run.server()).get(fixture.sid());
        run.expect("unselectedOnDisk", onDisk != null && onDisk.state() == SessionState.SUPERPOSITION && onDisk.selectedCandidate().isEmpty(), () -> "磁碟上的旅程：" + onDisk);
        run.recordProof(TRIP, Map.of("session", fixture.sid().toString(), "chamber", fixture.chamber().toString(),
                "participants", fixture.participants().stream().map(UUID::toString).toList()));
        run.armCrash(CrashWindow.CORRIDOR_UNSELECTED, HaltAt.WINDOW, detail -> true, String::valueOf, evidence -> { }, (detail, evidence) -> { });
        M5TestHooks.reachedCrashWindow(CrashWindow.CORRIDOR_UNSELECTED, onDisk.state());
        return false;
    }

    private void started() throws Exception {
        JsonObject trip = fixture.readHaltReceipt(CRASH, CrashWindow.CORRIDOR_UNSELECTED).getAsJsonObject(TRIP);
        chamber = UUID.fromString(M5CollapseRun.text(trip, "chamber"));
        participants = StreamSupport.stream(trip.getAsJsonArray("participants").spliterator(), false).map(id -> UUID.fromString(id.getAsString())).toList();
        fixture.session(UUID.fromString(M5CollapseRun.text(trip, "session")));
        var record = run.journal().flushedRecords().get(fixture.sid());
        run.expect("tripKeptAcrossTheCrash", record != null && !record.spaceLeases().isEmpty()
                && record.participants().stream().noneMatch(SessionRecoveryRecord.Participant::returned), () -> "開服時的旅程：" + record);
        leases = record.spaceLeases();
    }

    /** 兩人 JOIN 在走廊、返還之前不能動。藥效先拿掉：返還之後艙仍有電，留著藥效時協調器會自己再出發，之後的斷言就看不到「旅程與走廊都清掉」那一刻。 */
    private boolean joinInTheCorridor() {
        for (var id : participants) {
            var player = fixture.connectParticipant(id).player();
            run.expect("joinedInTheCorridor", player.getServerWorld() == fixture.corridor(), () -> "JOIN 在 " + player.getServerWorld().getRegistryKey().getValue());
            run.expect("blockedUntilReturned", SessionRecoveryManager.blocks(id, run.server()), () -> "返還之前沒有被攔住：" + id);
            player.removeStatusEffect(ModEffects.QUANTUM_STATE);
        }
        return true;
    }

    /** 旅程紀錄消失時：兩人都在原艙內、能動，物品一件不少、一件不多。 */
    private boolean returned() {
        if (run.journal().records().containsKey(fixture.sid()) || run.journal().flushedRecords().containsKey(fixture.sid())) return false;
        for (var player : fixture.players()) {
            run.expect("backInsideTheChamber", player.getServerWorld() == run.source() && M5CollapseFixture.inside(player) && !SessionRecoveryManager.blocks(player.getUuid(), run.server()),
                    () -> player.getUuid() + " 在 " + player.getServerWorld().getRegistryKey().getValue() + " " + player.getPos());
        }
        int diamonds = count(Items.DIAMOND, true), emeralds = count(Items.EMERALD, true);
        run.expect("sameItemsAsBefore", diamonds == DIAMONDS && emeralds == EMERALDS,
                () -> "鑽石 " + diamonds + "／" + DIAMONDS + "、綠寶石 " + emeralds + "／" + EMERALDS + "（少了是吞物，多了是重複）");
        return true;
    }

    /** 走廊空間、租約、來源票與執行中的旅程都清掉，走廊原本占用的位置是空的。 */
    private boolean released() {
        var pages = fixture.pages();
        var gateway = ChamberSessions.gateway();
        boolean cleared = Stream.of(M4CandidateTestAccess.get(pages, "spaces"), M4CandidateTestAccess.get(pages, "protectedLeases"),
                M4CandidateTestAccess.get(M4CandidateTestAccess.get(pages, "allocator"), "leases"), M4CandidateTestAccess.get(gateway, "sessions"),
                M4CandidateTestAccess.get(gateway, "tickets")).allMatch(owned -> ((Map<?, ?>) owned).isEmpty());
        if (!cleared || gateway.presence(run.server(), chamber) != Presence.NONE) return false;
        for (var lease : leases) {
            var left = BlockPos.stream(lease.bounds()).filter(pos -> !fixture.corridor().getBlockState(pos).isAir()).map(BlockPos::toImmutable).findFirst();
            run.expect("corridorCleared", left.isEmpty(), () -> "走廊還有方塊：" + left);
        }
        return true;
    }

    /** 兩人身上加掉落物的數量；{@code nearby} 時只算原艙附近的掉落物（返還之後還留在走廊的算少了）。 */
    private int count(Item item, boolean nearby) {
        int carried = fixture.players().stream().mapToInt(player -> player.getInventory().count(item)).sum();
        return carried + dropped(run.source(), item, nearby) + (nearby ? 0 : dropped(fixture.corridor(), item, false));
    }

    private static int dropped(ServerWorld world, Item item, boolean nearby) {
        return StreamSupport.stream(world.iterateEntities().spliterator(), false).filter(entity -> !nearby || entity.getBlockPos().isWithinDistance(FRAME.controllerPos(), NEARBY))
                .filter(entity -> entity instanceof ItemEntity drop && drop.getStack().isOf(item)).mapToInt(entity -> ((ItemEntity) entity).getStack().getCount()).sum();
    }
}
