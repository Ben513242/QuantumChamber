package dev.quantumchamber.collapse;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;

/**
 * 投影艙電路 D1（spec 4.1、4.5，V10）：換掉 {@link DepartureRootCheck} 的取票 backend（同 package，比照 {@link HomeTicketFaultFixture}）。只影響之後開的等待段；
 * 收尾由 test 的 hooks 呼叫 {@link #restore}。
 */
public final class DepartureRootCheckFixture {
    private DepartureRootCheckFixture() {}

    /**
     * 之後開的等待段「加票」不加真的票、移除也不做事，A 一直不會 FULL（逾時、B 停止要求、{@code /reload} 的案用）。額度（{@code reserveRootCoverage}）照常取、照常還。
     * 回傳收到加票的 SID（依先後，同一個 SID 只記一次），讓 test 核那個 SID 的額度。
     */
    public static List<UUID> noLoad() {
        var sids = new ArrayList<UUID>();
        DepartureRootCheck.backendForTest(new DepartureRootCheck.Backend() {
            @Override public void add(ServerWorld world, ChunkPos pos, UUID sid) { if (!sids.contains(sid)) sids.add(sid); }
            @Override public void remove(ServerWorld world, ChunkPos pos, UUID sid) { }
        });
        return sids;
    }

    /**
     * 之後開的等待段照原生加票、移除，另外記下加票次數（V12：A 已載入、READY 時出發不取任何載入票，連「取了又在 checked ARMING 放掉」也不行）。回傳計數格；收尾呼叫
     * {@link #restore}。
     */
    public static int[] countingNative() {
        int[] adds = {0};
        DepartureRootCheck.backendForTest(new DepartureRootCheck.Backend() {
            @Override public void add(ServerWorld world, ChunkPos pos, UUID sid) {
                adds[0]++;
                DepartureRootCheck.NATIVE.add(world, pos, sid);
            }
            @Override public void remove(ServerWorld world, ChunkPos pos, UUID sid) { DepartureRootCheck.NATIVE.remove(world, pos, sid); }
        });
        return adds;
    }

    /** 換回原生 backend。 */
    public static void restore() { DepartureRootCheck.backendForTest(DepartureRootCheck.NATIVE); }

    /** 這個世界的 ticket 表裡 {@code quantumchamber_root_check} 票的張數（只讀）。 */
    public static int tickets(ServerWorld world) {
        var index = ((dev.quantumchamber.gametest.mixin.ChunkTicketManagerTestAccessor)
                world.getChunkManager().chunkLoadingManager.getTicketManager()).quantumchamberTest$getTicketsByPosition();
        int count = 0;
        for (var held : index.values()) for (var ticket : held) if (ticket.getType().toString().equals("quantumchamber_root_check")) count++;
        return count;
    }
}
