package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.enums.BedPart;
import net.minecraft.entity.EntityPose;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

/**
 * 1.3.3 S13：睡在原艙床上的參與者入場前先起床。防的風險：S2 之後艙內可以放床，睡著被帶進走廊的話，那張床永遠顯示「已被佔用」，要打掉重放。
 * 投影艙的同一案在 {@code M7HomeCorridorGameTests}。
 */
public final class SleepingEntryGameTests implements FabricGameTest {
    /** 床在地板上：睡著的人照常入場，進走廊時已起床，原艙的床沒有人佔用。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s13_sleeping_entry", tickLimit = 100000)
    public void sleeping_participant_wakes_before_entering(TestContext c) { enter(c, "s13_sleeping_entry", 1); }

    /** 床架在 local y=4：站起來的高度會超出艙內，起床之後仍要能照常入場，不能因此入場失敗。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s13_sleeping_entry_high_bed", tickLimit = 100000)
    public void participant_sleeping_near_the_ceiling_still_enters(TestContext c) { enter(c, "s13_sleeping_entry_high_bed", 4); }

    private static void enter(TestContext c, String label, int y) {
        if (!NativeCheckpointCases.begin(c)) return;
        var trip = new ReturnLandingGameTests.Trip(c, label, 2);
        var sleeper = trip.f.players.getFirst().player();
        var bed = sleep(trip.world, trip.f.frame, y, sleeper);
        trip.active(t -> {
            requireAwake(trip.world, bed, sleeper, label);
            c.assertTrue(t.log.matching(org.apache.logging.log4j.Level.WARN, "入場交易保留 RETURNING").isEmpty(), "S13_ENTRY_FAILED：第一次就入場成功");
            c.assertTrue(trip.world.getBlockState(bed).getBlock() instanceof BedBlock, "前提：床還在");
            trip.finish();
        });
    }

    /** 在 local (3,y,4)～(3,y,5) 放一張床，讓 {@code player} 睡上去；回傳床頭的位置。 */
    static BlockPos sleep(ServerWorld world, ChamberFrame frame, int y, ServerPlayerEntity player) {
        var foot = ChamberGeometry.localToWorld(frame, 3, y, 4);
        var head = ChamberGeometry.localToWorld(frame, 3, y, 5);
        var state = Blocks.RED_BED.getDefaultState().with(BedBlock.FACING, frame.outwardFacing().getOpposite());
        world.setBlockState(foot, state.with(BedBlock.PART, BedPart.FOOT), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
        world.setBlockState(head, state.with(BedBlock.PART, BedPart.HEAD), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
        player.sleep(head);
        if (!player.isSleeping() || !world.getBlockState(head).get(BedBlock.OCCUPIED) || !ChamberGeometry.interiorBox(frame).contains(player.getPos()))
            throw new GameTestException("S13_FIXTURE：玩家要睡在艙內的床上：" + world.getBlockState(head) + " " + player.getPos());
        return head;
    }

    static void requireAwake(ServerWorld source, BlockPos bed, ServerPlayerEntity player, String label) {
        if (player.getServerWorld() == source) throw new GameTestException("S13_NOT_ENTERED（" + label + "）");
        if (source.getBlockState(bed).get(BedBlock.OCCUPIED)) throw new GameTestException("S13_BED_STILL_OCCUPIED（" + label + "）：人已離開，床不能還是「已被佔用」");
        if (player.isSleeping() || player.getPose() != EntityPose.STANDING)
            throw new GameTestException("S13_STILL_SLEEPING（" + label + "）：sleeping=" + player.isSleeping() + " pose=" + player.getPose());
    }
}
