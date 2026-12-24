package dev.quantumchamber.gametest;

import dev.quantumchamber.candidate.CandidateLedgerEntry;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.corridor.ChosenDoorLayout;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTestException;
import net.minecraft.util.math.BlockPos;

/** 1.7.0 S1 指定門的 GameTest 小工具。 */
final class ChosenDoorSupport {
    static final String NOTICE = "message.quantumchamber.chosen.";

    private ChosenDoorSupport() { }

    /** {@code chamber} 先前去過 {@code id}：以正式的寫入順序留下 COMPLETE 的投影艙。 */
    static void project(ServerWorld world, ChamberFrame frame, UUID chamber, UniverseId id) {
        var authorities = CollapseAuthorities.get(world.getServer());
        var index = ProjectionProtectionIndex.get(world.getServer());
        var pending = authorities.writeProjection(new ProjectionLedger.Entry(chamber, id, DimensionRole.OVERWORLD, frame.controllerPos(), frame.outwardFacing(),
                ProjectionLedger.Entry.Status.PENDING));
        index.confirmed(pending);
        var written = ProjectionWriter.write(world, frame, ProjectionWriter.Mode.FIRST_WRITE).status();
        if (written != ProjectionWriter.Status.WRITTEN) throw new GameTestException("CHOSEN_FIXTURE：投影艙沒有寫成：" + written);
        index.confirmed(authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE)));
    }

    /** 走廊目前的實例上，帶指定門標記的格（實際讀世界）。 */
    static Set<BlockPos> marked(CorridorPageManager pages, ServerWorld corridor, UUID sid) {
        var cells = new HashSet<BlockPos>();
        for (var view : pages.currentMappings(sid).instances()) for (var pos : BlockPos.iterate(view.bounds().getMinX(), view.bounds().getMinY(), view.bounds().getMinZ(),
                view.bounds().getMaxX(), view.bounds().getMaxY(), view.bounds().getMaxZ())) {
            var state = corridor.getBlockState(pos);
            if (state.isOf(ModBlocks.QUANTUM_BULKHEAD) && state.get(QuantumBulkheadBlock.CHOSEN_MARKER)) cells.add(pos.toImmutable());
        }
        return cells;
    }

    /** 金色的恰是指定門那一扇的 25 格，而且它可以選、紀錄寫的是 {@code target}。 */
    static DoorKey requireDoor(CorridorPageManager pages, ServerWorld corridor, UUID sid, List<CandidateLedgerEntry> ledger, UniverseId target, String label) {
        var key = ChosenDoorLayout.key(sid);
        var cells = marked(pages, corridor, sid);
        if (cells.size() != 25 || !cells.stream().allMatch(pos -> pages.selectableDoor(corridor, pos).filter(key::equals).isPresent()))
            throw new GameTestException("CHOSEN_DOOR_NOT_MARKED（" + label + "）：左邊第一扇恰 25 格是金色而且可以選：" + cells.size());
        var entry = ledger.stream().filter(candidate -> candidate.doorKey().equals(key)).findFirst().map(CandidateLedgerEntry::candidate).orElse(null);
        if (!(entry instanceof QuantumCandidate.Existing existing) || !existing.universeId().equals(target))
            throw new GameTestException("CHOSEN_DOOR_WRONG_UNIVERSE（" + label + "）：指定門通往指定的宇宙：" + entry);
        return key;
    }

    /** 讀掉這位玩家收到的訊息，回傳其中指定門的說明（畫面下方）。 */
    static List<String> notices(ConnectedGameTestPlayer connection) {
        return connection.drainOutbound(GameMessageS2CPacket.class).stream().filter(GameMessageS2CPacket::overlay)
                .map(packet -> ExplorationGameTestSupport.describe(packet.content())).filter(message -> message.startsWith(NOTICE)).toList();
    }
}
