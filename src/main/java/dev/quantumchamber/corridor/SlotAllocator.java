package dev.quantumchamber.corridor;

import java.util.Optional;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Collection;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;

public final class SlotAllocator {
    /** 換頁可用的總額：走廊票覆蓋（所有租約外擴 2 chunks 的聯集）加原艙票的上限。存檔重播（{@link #restore}、{@link #validateSavedLeases}）與 journal 寫入前的核對也用它。 */
    static final int MAX_TICKET_COVERAGE_CHUNKS=4096;
    /**
     * 首次入場可用的額度（1.4.0 W1）：入場之後至少要剩 {@code MAX_TICKET_COVERAGE_CHUNKS − ADMISSION_COVERAGE_CHUNKS}（640 chunks，放得下一份跨兩頁的空間 606）給換頁。
     * 沒有這份備用量時，每隊各占一份、都等第二份，沒有人能前進。替代案（總額 5376、入場 4096）只要改這兩個數字。
     */
    static final int ADMISSION_COVERAGE_CHUNKS=3456;
    private final Map<Integer, SlotLease> leases = new LinkedHashMap<>();
    private int peakCoverage;
    private final java.util.function.Supplier<Collection<dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease>> retained;

    public SlotAllocator() { this(java.util.List::of); }
    SlotAllocator(java.util.function.Supplier<Collection<dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease>> retained) {
        this.retained=retained;
    }
    private Optional<Set<Long>> corridorCoverage(Collection<BlockBox> proposed) {
        var boxes=new ArrayList<>(proposed);
        retained.get().forEach(lease -> boxes.add(lease.bounds()));
        return coverage(boxes);
    }
    /**
     * 原艙票（A，原版主世界）與 B 收尾票（投影宇宙）的覆蓋鍵（M7 spec v1.6 C）：exact world＋chunk。同 world 同 chunk 才去重；A 與 B 同 XZ 異世界各記一格。
     * 不同 SID 各記責任（{@link #rootRefs} 以 SID 為 key），聯集只用於計量。
     */
    public record RootChunk(net.minecraft.util.Identifier world, long chunk) {
        public RootChunk { java.util.Objects.requireNonNull(world, "world"); }
    }
    private final Map<java.util.UUID, Set<RootChunk>> rootRefs = new LinkedHashMap<>();

    /**
     * 走廊只在固定走廊世界；原艙票在原版主世界、B 收尾票在投影宇宙，都不是走廊世界，所以走廊覆蓋與原艙／B 覆蓋相加。每 SID 同時最多一份 A 票或 B 收尾票
     * （{@code rootRefs} 以 SID 為 key），server 合計 ≤64 份、每份 ≤4 refs（256 refs），與走廊共用 4096 coverage。
     */
    public boolean reserveRoot(java.util.UUID sid, Set<RootChunk> chunks) {
        if (chunks.isEmpty() || chunks.size() > 4 || rootRefs.size() >= 64 || rootRefs.containsKey(sid)) return false;
        var corridor = corridorCoverage(leases.values().stream().map(SlotLease::bounds).toList());
        if (corridor.isEmpty()) return false;
        var root = rootCoverage();
        root.addAll(chunks);
        int total = corridor.get().size() + root.size();
        if (total > MAX_TICKET_COVERAGE_CHUNKS) return false;
        rootRefs.put(sid, Set.copyOf(chunks));
        peakCoverage = Math.max(peakCoverage, total);
        return true;
    }
    void checkCoverageWithRoots(Collection<BlockBox> proposed) {
        var current=coverage(proposed);
        if (current.isEmpty() || current.get().size()+rootCoverage().size()>MAX_TICKET_COVERAGE_CHUNKS)
            throw new IllegalStateException("[LEASE_COVERAGE_EXCEEDED] 原艙與走廊總覆蓋超限");
    }

    public void releaseRoot(java.util.UUID sid) { rootRefs.remove(sid); }

    private Set<RootChunk> rootCoverage() {
        var root = new HashSet<RootChunk>();
        rootRefs.values().forEach(root::addAll);
        return root;
    }
    public record SlotLease(int slotId, BlockPos origin, BlockBox bounds) {
        public SlotLease { origin = origin.toImmutable(); bounds = copy(bounds); }
        @Override public BlockBox bounds() { return copy(bounds); }
    }
    public Optional<SlotLease> reserve(BlockBox relativeBounds) { return reserve(relativeBounds,MAX_TICKET_COVERAGE_CHUNKS,bounds -> true); }
    /**
     * {@code limit} 是這次配置之後覆蓋（走廊聯集加原艙票）的上限：首次入場用 {@link #ADMISSION_COVERAGE_CHUNKS}，換頁用 {@link #MAX_TICKET_COVERAGE_CHUNKS}。
     * {@code inWorld} 判斷一個實體位置在不在走廊世界的邊界與高度內（1.4.0 W1）：界外的格子跳過、改用下一個；沒有任何可用的格子才回空。
     */
    Optional<SlotLease> reserve(BlockBox relativeBounds,int limit,Predicate<BlockBox> inWorld) {
        var retainedLeases=retained.get();
        var slots=new HashSet<>(leases.keySet());
        retainedLeases.forEach(lease -> slots.add(lease.slotId()));
        if (slots.size() >= 64) return Optional.empty();
        int slot = 0;
        while (slots.contains(slot)) slot++;
        var kept=retainedLeases.stream().map(dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease::bounds).toList();
        var lease=place(slot,relativeBounds,leases.values(),kept,inWorld);
        if (lease==null) return Optional.empty();
        var proposed=new ArrayList<BlockBox>(); leases.values().forEach(held -> proposed.add(held.bounds)); proposed.add(lease.bounds);
        var coverage=corridorCoverage(proposed);
        if (coverage.isEmpty() || coverage.get().size() + rootCoverage().size() > limit) return Optional.empty();
        leases.put(slot, lease);
        peakCoverage=Math.max(peakCoverage,coverage.get().size() + rootCoverage().size());
        return Optional.of(lease);
    }
    /** 有限實體格網只依空間碰撞（與世界邊界）選位，與歷史邏輯距離無關：第一個在世界內、不和 {@code held}／{@code kept} 碰撞的格子；沒有就回 null。不看覆蓋額度。 */
    private static SlotLease place(int slot,BlockBox relativeBounds,Collection<SlotLease> held,Collection<BlockBox> kept,Predicate<BlockBox> inWorld) {
        for (int row = 0; row < 128; row++) for (int column = 0; column < 128; column++) {
            var origin = new BlockPos(1000 + 192 * column, 70, 2000 + 192 * row);
            BlockBox bounds;
            try {
                bounds = new BlockBox(Math.addExact(relativeBounds.getMinX(), origin.getX()),
                        Math.addExact(relativeBounds.getMinY(), origin.getY()), Math.addExact(relativeBounds.getMinZ(), origin.getZ()),
                        Math.addExact(relativeBounds.getMaxX(), origin.getX()), Math.addExact(relativeBounds.getMaxY(), origin.getY()),
                        Math.addExact(relativeBounds.getMaxZ(), origin.getZ()));
            } catch (ArithmeticException failure) { throw new IllegalArgumentException("實體 bounds 溢位", failure); }
            validateShape(bounds);
            if (bounds.getMinY() < 0 || bounds.getMaxY() >= 256
                    || Math.abs((long) bounds.getMinX()) >= 29_999_984 || Math.abs((long) bounds.getMaxX()) >= 29_999_984
                    || Math.abs((long) bounds.getMinZ()) >= 29_999_984 || Math.abs((long) bounds.getMaxZ()) >= 29_999_984) continue;
            if (!inWorld.test(bounds)) continue;
            boolean collision = held.stream().anyMatch(existing -> existing.bounds.intersects(bounds)
                    || existing.origin.getSquaredDistance(origin) < 160 * 160);
            if (!collision && kept.stream().noneMatch(other -> other.intersects(bounds))) return new SlotLease(slot, origin, bounds);
        }
        return null;
    }
    /**
     * 別隊都靜止下來之後（{@code leaving} 是確定很快會歸還的 slot），這次要的每一份空間 {@code needed}（相對範圍）放不放得下總額。照正式配置的規則實際試排
     * （位置、世界邊界、碰撞、覆蓋聯集與原艙票），不改任何狀態。因為世界邊界而沒有位置可放時回 false。
     */
    boolean fitsWhenIdle(Set<Integer> leaving,Collection<BlockBox> needed,Predicate<BlockBox> inWorld) {
        var held=new ArrayList<SlotLease>(); var kept=new ArrayList<BlockBox>();
        leases.values().forEach(lease -> { if(!leaving.contains(lease.slotId())) held.add(lease); });
        retained.get().forEach(lease -> { if(!leaving.contains(lease.slotId())) kept.add(lease.bounds()); });
        return fits(held,kept,rootCoverage().size(),needed,inWorld,MAX_TICKET_COVERAGE_CHUNKS);
    }
    /** 走廊完全沒有別人時，首次入場要的空間 {@code needed} 放不放得下（世界邊界與入場額度）。回 false 表示等別隊離開也沒有用。 */
    static boolean fitsWhenEmpty(Collection<BlockBox> needed,Predicate<BlockBox> inWorld) {
        return fits(new ArrayList<>(),List.of(),0,needed,inWorld,ADMISSION_COVERAGE_CHUNKS);
    }
    private static boolean fits(ArrayList<SlotLease> held,Collection<BlockBox> kept,int roots,Collection<BlockBox> needed,Predicate<BlockBox> inWorld,int limit) {
        for (var relativeBounds : needed) {
            if (held.size()+kept.size() >= 64) return false;
            var lease=place(-1,relativeBounds,held,kept,inWorld);
            if (lease==null) return false;
            held.add(lease);
            var boxes=new ArrayList<BlockBox>(kept); held.forEach(each -> boxes.add(each.bounds));
            var coverage=coverage(boxes);
            if (coverage.isEmpty() || coverage.get().size()+roots > limit) return false;
        }
        return true;
    }
    public void release(int slotId) {
        if (leases.remove(slotId) == null) throw new IllegalArgumentException("未知 slot");
    }
    void restore(int slotId, BlockBox bounds) {
        validateShape(bounds);
        if (slotId < 0 || leases.size() >= 64 || leases.containsKey(slotId)
                || leases.values().stream().anyMatch(lease -> lease.bounds.intersects(bounds))) {
            throw new IllegalStateException("[LEASE_OWNERSHIP_INVALID] 已保存租約重疊或超過容量");
        }
        var proposed=new ArrayList<BlockBox>(); leases.values().forEach(lease -> proposed.add(lease.bounds)); proposed.add(bounds);
        var coverage=corridorCoverage(proposed).orElseThrow(() -> new IllegalStateException("[LEASE_COVERAGE_EXCEEDED] 已保存租約超過 ticket coverage 容量"));
        if (coverage.size()+rootCoverage().size()>MAX_TICKET_COVERAGE_CHUNKS)
            throw new IllegalStateException("[LEASE_COVERAGE_EXCEEDED] 原艙與走廊總覆蓋超限");
        leases.put(slotId, new SlotLease(slotId, bounds.getCenter(), bounds));
        peakCoverage=Math.max(peakCoverage,coverage.size()+rootCoverage().size());
    }
    /** 用獨立配置器重播熱 journal 租約，採用正式上限、碰撞與區塊覆蓋規則。 */
    public static void validateSavedLeases(Collection<dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease> saved) {
        var replay=new SlotAllocator();
        for(var lease:saved) replay.restore(lease.slotId(),lease.bounds());
    }
    int peakCoverage() { return peakCoverage; }
    static void validateShape(BlockBox bounds) {
        long x=(long)bounds.getMaxX()-bounds.getMinX()+1,y=(long)bounds.getMaxY()-bounds.getMinY()+1,z=(long)bounds.getMaxZ()-bounds.getMinZ()+1;
        if (y!=7 || !(x==7 && z>=7 || z==7 && x>=7) || bounds.getMinY()<0 || bounds.getMaxY()>=256
                || Math.abs((long)bounds.getMinX())>=29_999_984 || Math.abs((long)bounds.getMaxX())>=29_999_984
                || Math.abs((long)bounds.getMinZ())>=29_999_984 || Math.abs((long)bounds.getMaxZ())>=29_999_984) {
            throw new IllegalArgumentException("[LEASE_BOUNDS_INVALID] lease 必須是合法世界範圍內的 7×7 走廊截面");
        }
    }
    static Optional<Set<Long>> coverage(Collection<BlockBox> bounds) {
        var union=new HashSet<Long>();
        for (var box : bounds) {
            long minX=((long)box.getMinX()>>4)-2,maxX=((long)box.getMaxX()>>4)+2;
            long minZ=((long)box.getMinZ()>>4)-2,maxZ=((long)box.getMaxZ()>>4)+2;
            long area=Math.multiplyExact(Math.addExact(maxX-minX,1),Math.addExact(maxZ-minZ,1));
            if (area>MAX_TICKET_COVERAGE_CHUNKS) return Optional.empty();
            for(long x=minX;x<=maxX;x++) for(long z=minZ;z<=maxZ;z++) {
                union.add(ChunkPos.toLong(Math.toIntExact(x),Math.toIntExact(z)));
                if (union.size()>MAX_TICKET_COVERAGE_CHUNKS) return Optional.empty();
            }
        }
        return Optional.of(Set.copyOf(union));
    }
    static BlockBox copy(BlockBox box) {
        return new BlockBox(box.getMinX(), box.getMinY(), box.getMinZ(), box.getMaxX(), box.getMaxY(), box.getMaxZ());
    }
}
