package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.registry.ModBlocks;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/** 僅 testmod：對單一 fixture／world 的整面門注入一次最後格失敗及全部 rollback 拒絕。 */
public final class DoorWriteFault {
    private static final ThreadLocal<Plan> CURRENT = new ThreadLocal<>();
    private static WriteObservation observation;
    private static ClearFailure clearFailure;
    private static OpenFailure openFailure;
    private static DoorWatch doorWatch;
    private DoorWriteFault() { }

    public static <T> T during(ServerWorld world, ChamberFrame frame, boolean throwing, Supplier<T> action) {
        if (CURRENT.get() != null) throw new IllegalStateException("測試故障 scope 不得巢狀");
        Set<BlockPos> positions = new HashSet<>();
        for (int y = 1; y <= 5; y++) for (int x = 1; x <= 5; x++) positions.add(ChamberGeometry.localToWorld(frame, x, y, 0));
        CURRENT.set(new Plan(world, positions, throwing));
        try { return action.get(); } finally { CURRENT.remove(); }
    }

    public static boolean write(ServerWorld world, BlockPos pos, BlockState state, BooleanSupplier original) {
        var door=doorWatch;
        if (door==null || door.observed!=null || door.world!=world || !door.positions.contains(pos)) return observedWrite(world,pos,state,original);
        BlockState before=world.getBlockState(pos); String sample=door.sampler.get();
        try { return observedWrite(world,pos,state,original); }
        finally { if (!before.equals(world.getBlockState(pos))) door.observed=sample; }
    }

    private static boolean observedWrite(ServerWorld world, BlockPos pos, BlockState state, BooleanSupplier original) {
        var active=observation!=null && observation.world==world ? observation : null;
        BlockState before=active==null ? null : world.getBlockState(pos);
        try { return writeFault(world,pos,state,original); }
        finally {
            if (active!=null && !before.equals(world.getBlockState(pos))) active.changed(world.getServer().getTicks());
        }
    }

    /** 只觀察真 setBlockState 前後的狀態變化，不替代寫入或 budget 實作。 */
    public static WriteObservation observeWrites(ServerWorld world) {
        if (observation!=null) throw new IllegalStateException("寫入觀察 scope 不可重疊");
        observation=new WriteObservation(world); return observation;
    }

    public static final class WriteObservation implements AutoCloseable {
        private final ServerWorld world;
        private final java.util.Map<Integer,Integer> counts=new java.util.HashMap<>();
        private WriteObservation(ServerWorld world) { this.world=world; }
        private void changed(int tick) { counts.merge(tick,1,Integer::sum); }
        public int peak() { return counts.values().stream().mapToInt(Integer::intValue).max().orElse(0); }
        public int total() { return counts.values().stream().mapToInt(Integer::intValue).sum(); }
        @Override public void close() { if (observation==this) observation=null; }
    }

    private static boolean writeFault(ServerWorld world,BlockPos pos,BlockState state,BooleanSupplier original) {
        if (clearFailure!=null && clearFailure.world==world && clearFailure.position.equals(pos) && state.isAir()) {
            clearFailure.attempts++;
            if (clearFailure.attempts==1) return false;
        }
        var opens=openFailure;
        if (CURRENT.get()==null && opens!=null && opens.world==world && opens.positions.contains(pos)
                && state.isOf(ModBlocks.QUANTUM_BULKHEAD) && state.get(QuantumBulkheadBlock.OPEN)) {
            opens.failures++;
            if (opens.failures == 1 && opens.firstHitObserver != null) opens.firstHitObserver.run();
            return false;
        }
        var plan = CURRENT.get();
        if (plan == null || plan.world != world || !plan.positions.contains(pos)
                || !state.isOf(ModBlocks.QUANTUM_BULKHEAD)) return original.getAsBoolean();
        if (state.get(QuantumBulkheadBlock.OPEN)) return false;
        boolean changed = original.getAsBoolean();
        if (++plan.closes == 25) {
            if (plan.throwing) throw new IllegalStateException("測試注入：最後格已改，rollback 全部拒絕");
            return false;
        }
        return changed;
    }
    /**
     * T5 Step 0（T4B 審查 M-2）：在 {@link OpenFailure#close} 之前，這座門（{@code world} 的 25 格門板）改成開門的寫入一律不寫入、回 false；關門照常寫入。
     * 不限呼叫端（例如回程終局 owner 在 server tick 內的 {@code applyTarget}），只在 server thread 使用；不可重疊。原本的 {@link #during} 範圍內不套用。
     */
    public static OpenFailure failOpens(ServerWorld world,ChamberFrame frame) {
        if (openFailure!=null) throw new IllegalStateException("開門故障scope不可重疊");
        Set<BlockPos> positions = new HashSet<>();
        for (int y = 1; y <= 5; y++) for (int x = 1; x <= 5; x++) positions.add(ChamberGeometry.localToWorld(frame, x, y, 0));
        openFailure=new OpenFailure(world,positions); return openFailure;
    }
    public static final class OpenFailure implements AutoCloseable {
        private final ServerWorld world; private final Set<BlockPos> positions; private int failures;
        private Runnable firstHitObserver;
        private OpenFailure(ServerWorld world,Set<BlockPos> positions) { this.world=world; this.positions=positions; }
        /** 門案故障瞬間的觀察（正式見證與診斷）：在原故障命中點取樣，回呼自行隔離觀測例外、不丟回呼叫端。 */
        void observeFirstHit(Runnable observer) { firstHitObserver = observer; }
        /** 被擋下的開門寫入次數（每格每次一筆）。 */
        public int failures() { return failures; }
        @Override public void close() { if (openFailure==this) openFailure=null; }
    }
    /**
     * M8 T9：這座門（{@code world} 的 25 格門板）的第一格實際改變之前，以 {@code sampler} 取樣一次；被擋下、沒有改變的寫入不算。只觀察，不改寫入與結果。
     * {@code sampler} 只讀，自行隔離例外、不丟回呼叫端。只在 server thread 使用；不可重疊。
     */
    static DoorWatch watchDoor(ServerWorld world,ChamberFrame frame,Supplier<String> sampler) {
        if (doorWatch!=null) throw new IllegalStateException("門的取樣scope不可重疊");
        Set<BlockPos> positions = new HashSet<>();
        for (int y = 1; y <= 5; y++) for (int x = 1; x <= 5; x++) positions.add(ChamberGeometry.localToWorld(frame, x, y, 0));
        doorWatch=new DoorWatch(world,positions,sampler); return doorWatch;
    }
    public static final class DoorWatch implements AutoCloseable {
        private final ServerWorld world; private final Set<BlockPos> positions; private final Supplier<String> sampler; private String observed;
        private DoorWatch(ServerWorld world,Set<BlockPos> positions,Supplier<String> sampler) { this.world=world; this.positions=positions; this.sampler=sampler; }
        /** 丟掉取樣，重新等第一格。 */
        void reset() { observed=null; }
        /** 第一格改變之前的取樣；還沒有任何一格改變時是 null。 */
        String observed() { return observed; }
        @Override public void close() { if (doorWatch==this) doorWatch=null; }
    }
    public static ClearFailure failFirstClear(ServerWorld world,BlockPos position) {
        if (clearFailure!=null) throw new IllegalStateException("清理故障scope不可重疊");
        clearFailure=new ClearFailure(world,position.toImmutable()); return clearFailure;
    }
    public static final class ClearFailure implements AutoCloseable {
        private final ServerWorld world; private final BlockPos position; private int attempts;
        private ClearFailure(ServerWorld world,BlockPos position) { this.world=world; this.position=position; }
        public int attempts() { return attempts; }
        @Override public void close() { if (clearFailure==this) clearFailure=null; }
    }

    private static final class Plan {
        final ServerWorld world;
        final Set<BlockPos> positions;
        final boolean throwing;
        int closes;
        Plan(ServerWorld world, Set<BlockPos> positions, boolean throwing) {
            this.world = world;
            this.positions = positions;
            this.throwing = throwing;
        }
    }
}
