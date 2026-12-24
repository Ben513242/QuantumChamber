package dev.quantumchamber.corridor;

import dev.quantumchamber.persistence.HomeJournalBudget.CapacityExceeded;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.candidate.CandidateLedgerService;
import dev.quantumchamber.candidate.CandidateSelection;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.UniverseLimit;
import dev.quantumchamber.chosen.ChosenDoor;
import dev.quantumchamber.chosen.ChosenDoorNotice;
import dev.quantumchamber.persistence.SessionSemantics;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import dev.quantumchamber.chamber.*;
import dev.quantumchamber.persistence.*;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionWorld;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.Box;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import java.util.*;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.server.world.ChunkTicketType;

public final class CorridorPageManager {
    public record MappingRef(UUID sessionUuid, long instanceEpoch, int slotId) {}
    public record CandidateDoorLocation(DoorKey key, MappingRef owner) {}
    /**
     * M7 T5-4：HOME 門格的定位（spec §4.2）。{@code owner} 是門所在實例（含 instanceEpoch 與 slot），{@code mappingEpoch} 是定位當下的 current MappingSet epoch；
     * {@code current} 只在 owner 屬於 current mapping、25 格完整時為真（退休中、pending 的實例為假）。
     */
    public record HomeDoorHit(UUID sessionUuid, DoorKey key, MappingRef owner, long mappingEpoch, boolean current) {}
    public record MappingView(MappingRef ref, long firstCorePage, long lastCorePage, long aliasStartBlock,
            long aliasEndBlock, long logicalAnchorBlock, BlockPos localBlockOrigin, Direction outwardFacing, BlockBox bounds) {
        public MappingView { localBlockOrigin = localBlockOrigin.toImmutable(); bounds = SlotAllocator.copy(bounds); }
        @Override public BlockBox bounds() { return SlotAllocator.copy(bounds); }
    }
    public record MappingSet(long epoch, List<MappingView> instances) {
        public MappingSet { instances = List.copyOf(instances); }
    }
    public record PreparedMappings(UUID token, UUID sessionUuid, long baseEpoch, MappingSet target) {}
    public record PhysicalPose(Vec3d position, Vec3d velocity, float yaw, float pitch) {}
    public record LogicalPose(double lateral, double height, double logicalZ, Vec3d localVelocity, float localYaw, float pitch) {}
    public record EntityMove(UUID entityUuid, MappingRef source, MappingRef target, LogicalPose logicalPose,
            PhysicalPose before, PhysicalPose after) {}
    public record RemapBatch(UUID token, PreparedMappings prepared, List<EntityMove> moves) {
        public RemapBatch { moves = List.copyOf(moves); }
    }
    public record RetiredMappings(UUID token, UUID sessionUuid, List<MappingRef> instances) {
        public RetiredMappings { instances = List.copyOf(instances); }
    }
    /**
     * 未選定 HOME 返還的一次性移除權威（M7 T5-2，controller C3，比照 {@code HomeClosure.HomeClosureProof}）：全員已返回 B、走廊幾何已清空、HOME 原生 checkpoint
     * 已在同一個 tick 成功之後，只由本類建立，交給 {@link SessionRecoveryState#finishHomeReturn}。
     * <p>T5-4 Step 0（T5-2 品質 M-6 的選做）：proof 記下建立時的 server tick，{@link #consume} 只在同一個 tick 有效，「同 tick」由建構順序提升為檢查。
     */
    public static final class HomeReturnProof {
        private final MinecraftServer server;
        private final HomeSessionRecord row;
        private final int tick;
        private boolean used;
        private HomeReturnProof(MinecraftServer server, HomeSessionRecord row) { this.server = server; this.row = row; this.tick = server.getTicks(); }
        public boolean consume(MinecraftServer owner, HomeSessionRecord expected) {
            if (used || owner == null || owner != server || owner.getTicks() != tick || !row.equals(expected)) return false;
            used = true;
            return true;
        }
    }
    private static CorridorPageManager active;
    private static final ChunkTicketType<UUID> TICKET=ChunkTicketType.create("quantumchamber_corridor",Comparator.comparing(UUID::toString));
    private static final int CHECKPOINT_RETRY_MIN_TICKS=20, CHECKPOINT_RETRY_MAX_TICKS=1200;
    private MinecraftServer server;
    private ServerWorld world;
    private SessionRecoveryState journal;
    private final CandidateLedgerService candidates = new CandidateLedgerService();
    private final SlotAllocator allocator = new SlotAllocator(this::retainedLeases);
    private Collection<SessionRecoveryRecord.SpaceLease> retainedLeases() {
        if (journal==null) return List.of();
        return java.util.stream.Stream.of(journal.allSessions(),journal.allFlushedSessions(),journal.pendingSessions())
                .flatMap(rows -> rows.values().stream()).flatMap(row -> row.spaceLeases().stream()).distinct().toList();
    }
    public static void validateJournalCoverage(MinecraftServer server, Collection<SessionRecoveryRecord.SpaceLease> proposed) {
        if (active==null || active.server!=server) return;
        active.requireThread();
        var physical=new ArrayList<>(active.protectedLeases.values());
        proposed.forEach(lease -> physical.add(lease.bounds()));
        active.allocator.checkCoverageWithRoots(physical);
    }
    private final Map<UUID,Space> spaces = new LinkedHashMap<>();
    private final Map<Integer,BlockBox> protectedLeases = new LinkedHashMap<>();
    private final Set<UUID> completedReleases = new HashSet<>();
    private int budgetTick = Integer.MIN_VALUE, writes, lastTick = Integer.MIN_VALUE;
    private int peakCenterTickets;
    private final Set<UUID> operating = new HashSet<>();
    // T5-3 fix2（品質 M-7）：最近一次走廊的 HOME roll-forward（換頁聯集、退休移除）寫出未確認（ROLL_FORWARD_PENDING）的 server tick；recovery 依此記 journal 退避。
    private int homeRollForwardPendingTick = Integer.MIN_VALUE;

    public static CorridorPageManager forServer(MinecraftServer server) {
        if (active == null || active.server != server || server.getWorld(SuperpositionWorld.KEY) != active.world) {
            throw new IllegalStateException("沒有此 server/world 的走廊 authority");
        }
        active.requireThread();
        return active;
    }
    public void attach(MinecraftServer server) {
        if (!server.isOnThread() || active != null || this.server != null) throw new IllegalStateException("authority 不可重複 attach");
        var journal = SessionRecoveryState.get(server);
        journal.requireHealthy();
        var world = server.getWorld(SuperpositionWorld.KEY);
        if (world == null) throw new IllegalStateException("固定 Superposition 世界不存在");
        this.server=server; this.world=world; this.journal=journal;
        org.slf4j.LoggerFactory.getLogger("quantumchamber").info("走廊 bootstrap：storage={}，durable sessions={}",
                server.getSavePath(net.minecraft.util.WorldSavePath.ROOT),journal.flushedRecords().size());
        for (var record : journal.flushedRecords().values()) restoreSpace(record);
        // M7 T5-5：需要走廊的 checked HOME 列重建 space（C13 加法分派，legacy 本體不動）；走廊票由下面的同一個迴圈取得。
        for (var row : journal.allFlushedSessions().values())
            if (row instanceof HomeSessionRecord home && homeAttachAction(home).space()) restoreHomeSpace(home);
        try {
            for (var space : spaces.values()) acquireTickets(space);
            active=this;
        } catch (RuntimeException failure) {
            for (var space : spaces.values()) removeAllTickets(space);
            throw failure;
        }
    }
    /**
     * attach 時依一筆 durable record 重建 space。不需要 space 的保留收據（{@link #spaceless}）不建立：M5 只有尚未完成返還與清理的
     * COLLAPSING 有 space，走 MEASURED 延伸後的同一路徑（spec §13.2）。
     */
    private void restoreSpace(SessionRecoveryRecord record) {
        if(spaceless(record)) return;
        var space=new Space(record.sessionUuid(),record.origin(),record.participants(),record.semantics());
        space.authority=record;
        space.measuredRecoveryRequested=record.state()==SessionState.MEASURED;
        for (var lease : record.spaceLeases()) {
            validateFacingBounds(lease.bounds(),record.semantics().corridorFacing(record.origin().facing()));
            validateWorldBounds(lease.bounds());
            allocator.restore(lease.slotId(),lease.bounds());
            space.leases.put(lease.slotId(),lease);
            protectedLeases.put(lease.slotId(),lease.bounds());
        }
        spaces.put(space.id,space);
    }
    /**
     * 不需要走廊 space 的保留收據：返還與清理都已完成的 MEASURED（DORMANT）與 COLLAPSING（SETTLED），以及一律全員已返還、
     * 沒有 lease 的 PASSAGE_READY 與 SEALED（spec §5、§13.2：其他 M5 狀態沒有 space）。
     */
    private static boolean spaceless(SessionRecoveryRecord record) {
        return switch(record.state()) {
            case MEASURED, COLLAPSING -> MeasuredRecoveryPhase.from(record).released();
            case PASSAGE_READY, SEALED -> true;
            case ARMING, SUPERPOSITION, RETURNING -> false;
        };
    }
    static void stopping(MinecraftServer server) {
        if (active!=null && active.server==server) {
            for (var space : active.spaces.values()) active.removeAllTickets(space);
            org.slf4j.LoggerFactory.getLogger("quantumchamber").info("走廊 STOPPING 票已對稱移除；中心票峰值={}，expanded coverage 峰值={} chunks",
                    active.peakCenterTickets,active.allocator.peakCoverage());
        }
    }
    static void detach(MinecraftServer server) {
        if (active != null && active.server == server) {
            active.spaces.clear(); active.protectedLeases.clear(); active.completedReleases.clear();
            active.server=null; active.world=null; active.journal=null; active=null;
        }
    }
    static boolean protectedPosition(ServerWorld world, BlockPos pos) {
        return active != null && active.world==world && active.server==world.getServer()
                && active.protectedLeases.values().stream().anyMatch(bounds -> bounds.contains(pos));
    }
    public void prepare(UUID sessionUuid, UUID chamberUuid, Direction facing, Set<Long> occupied) {
        var space=space(sessionUuid);
        if (!space.origin.chamberUuid().equals(chamberUuid) || space.origin.facing()!=facing
                || !space.pendingPages.equals(occupied) || space.pending==null || space.pending.baseEpoch()!=0) {
            throw new IllegalArgumentException("舊介面只可解析完全匹配的既有 initial reservation");
        }
        prepare(space.pending);
    }
    public void tick() {
        requireThread();
        if (lastTick==server.getTicks()) return;
        lastTick=server.getTicks(); resetBudget();
        for (var space : List.copyOf(spaces.values())) {
            try {
                if (space.operations!=0) continue;
                // 1.3.3 S21：上限每一趟各自計算，超量只讓那一趟返還；已在返還或收尾的不再檢查（返還要分批把實體送回去）。
                if (!space.failed && !space.releasing) {
                    try { requirePinCapacity(space); }
                    catch (IllegalStateException capacity) { fail(space,capacity); }
                }
                // M7 T5-2：從投影艙出發的 Space 走自己的分支（候選寫在 M8 列，不寫 M4 ledger；收尾要 HOME checkpoint）。
                if (space.home) { tickHome(space); continue; }
                if (measured(space)) {
                    if(space.measuredReleasing) tickMeasuredRelease(space);
                    continue;
                }
                if (space.releasing) { tickRelease(space); continue; }
                if (space.failed) continue;
                if (space.builds.isEmpty() && space.overlay.isEmpty() && space.retiring.isEmpty()) {
                    refreshCandidates(space); continue;
                }
                var record=durable(space);
                var staged=journal.records().get(space.id);
                if (record.state()==SessionState.RETURNING || staged==null || staged.state()==SessionState.RETURNING) continue;
                for (var job : List.copyOf(space.builds.values())) {
                    if (!leaseReady(job.view.bounds()) || !outsidersGone(space,job.view.bounds())) continue;
                    if (!pins(space,job.view.bounds()).isEmpty()) throw new IllegalStateException("prepared 空間出現 live pin，停止幾何寫入");
                    while (writes<4096) {
                        if (job.next==null) job.next=job.builder.next();
                        if (job.next==null) {
                            space.builds.remove(job.view.ref().slotId());
                            org.slf4j.LoggerFactory.getLogger("quantumchamber").info("走廊幾何完成：session={} slot={} bounds={} elapsedTicks={} elapsedMs={}",
                                    space.id,job.view.ref().slotId(),job.view.bounds(),server.getTicks()-space.prepareTick,
                                    (System.nanoTime()-space.prepareNanos)/1_000_000);
                            break;
                        }
                        write(job.next.position(),job.next.state());
                        if (job.next.state().isOf(dev.quantumchamber.registry.ModBlocks.CHAMBER_CONTROLLER)) {
                            SessionEntranceAllocator.identify(world,CorridorGeometry.entrance(job.view,space.semantics),space.origin.chamberUuid());
                        }
                        job.next=null;
                    }
                }
                while (writes<4096 && !space.overlay.isEmpty()) {
                    var cell=space.overlay.removeFirst(); write(cell.position(),cell.state());
                }
                for (int slot : List.copyOf(space.retiring)) tickRetirement(space,slot);
                refreshCandidates(space);
            } catch (RuntimeException failure) {
                fail(space,failure);
            }
        }
    }
    public boolean ready(UUID sessionUuid) {
        var space=space(sessionUuid);
        return space.pending!=null && ready(space.pending);
    }
    public ChamberFrame entrance(UUID sessionUuid) {
        var space=space(sessionUuid);
        var mappings=space.current.instances().isEmpty() && space.pending!=null ? space.pending.target() : space.current;
        return mappings.instances().stream().filter(CorridorGeometry::hasEntrance).findFirst()
                .map(view -> CorridorGeometry.entrance(view,space.semantics)).orElseThrow(() -> new IllegalStateException("目前局部映射沒有入口 replica"));
    }
    public Vec3d toPhysical(UUID sessionUuid, double lateral, double y, double logicalZ) {
        var space=space(sessionUuid);
        var view=select(space.current,logicalZ);
        return toPhysical(view.ref(),new LogicalPose(lateral,y,logicalZ,Vec3d.ZERO,0,0)).position();
    }
    public void release(UUID sessionUuid) {
        var space=space(sessionUuid);
        if (space.releasing) return;
        int outstanding=(int)spaces.values().stream().filter(value -> value.releasing).count();
        if (!canTrackRelease(completedReleases.size(),outstanding)) throw new IllegalStateException("收尾追蹤與未消費收據達容量");
        var record=durable(space);
        if (record.state()!=SessionState.RETURNING) throw new IllegalStateException("退休前必須 checked RETURNING");
        // ARMING落盤後、prepare之前也可能取消；退休同樣必須持有可見實體的完整票。
        acquireTickets(space);
        space.selectable=Map.of(); space.releasing=true; space.builds.clear(); space.overlay.clear();
    }
    public boolean releaseComplete(UUID sessionUuid) { requireThread(); return completedReleases.contains(sessionUuid); }

    /**
     * 請求只改 runtime；崩潰後 attach 會由 durable MEASURED 自動恢復。M5 的塌縮狀態沒有請求可做：COLLAPSING 的返還與清理由 receipt 推導、
     * 不需要請求（spec §7.3），PASSAGE_READY 與 SEALED 沒有 space（spec §13.2）。
     */
    public void requestMeasuredRecovery(UUID sessionUuid) {
        requireThread();
        var record=journal.flushedRecords().get(sessionUuid);
        if(record==null || !SessionRecoveryState.receiptRetained(record.state())) throw new IllegalArgumentException("缺少 durable 保留收據");
        if(record.state().collapseState() || MeasuredRecoveryPhase.from(record)==MeasuredRecoveryPhase.DORMANT) return;
        var space=space(sessionUuid);
        if(space.operations!=0) throw new IllegalStateException("空間交易中不可請求返還");
        space.measuredRecoveryRequested=true; space.selectable=Map.of();
    }
    public boolean measuredRecoveryRequested(UUID sessionUuid) {
        requireThread(); var space=spaces.get(sessionUuid);
        return space!=null && space.measuredRecoveryRequested;
    }
    /**
     * 保留式清理是否真的完成：flushed record 是 MEASURED 或 COLLAPSING、返還與清理都已完成（{@link MeasuredRecoveryPhase#released()}），
     * 而且走廊 space 已釋放（slot、保護範圍與 chunk ticket 都已歸還）。只看 record 不夠：清 lease 的寫出失敗之後，recovery 的 RETRY_FLUSH
     * 可能在同一個 tick 確認 SETTLED，但 space 要到下一個走廊 tick 才釋放。塌縮流程離開 SETTLED（RESOLVE、終局、進入 SEALED）之前必須等它為真。
     * MEASURED 時就是 DORMANT 且 space 已釋放，與 M4 相同。
     */
    public boolean measuredRecoveryComplete(UUID sessionUuid) {
        requireThread(); var record=journal.flushedRecords().get(sessionUuid);
        return record!=null && (record.state()==SessionState.MEASURED || record.state()==SessionState.COLLAPSING)
                && MeasuredRecoveryPhase.from(record).released() && !spaces.containsKey(sessionUuid);
    }
    /**
     * spec §7.1：M4 的 measured release 是否進行到一半（{@code measuredReleasing} 已開始，或 checked 收據已在 {@code finalizing}）。這時塌縮流程
     * 不提交 COLLAPSING，等它完成；完成之後 record 是 DORMANT，改走邊緣觸發。沒有走廊 space 時為假。
     */
    public boolean measuredReleaseInProgress(UUID sessionUuid) {
        requireThread(); var space=spaces.get(sessionUuid);
        return space!=null && (space.measuredReleasing || space.finalizing!=null);
    }
    /** MEASURED 與 COLLAPSING 共用的保留式清理（spec §13.2）：清完 lease 仍保留 record。COLLAPSING 不需要 recovery 請求（spec §7.3）。 */
    public void releaseMeasured(UUID sessionUuid) {
        var space=space(sessionUuid);
        if(space.measuredReleasing) return;
        var record=durable(space);
        if(!(space.measuredRecoveryRequested || record.state()==SessionState.COLLAPSING) || space.operations!=0
                || MeasuredRecoveryPhase.from(record)!=MeasuredRecoveryPhase.RELEASE_GEOMETRY)
            throw new IllegalStateException("保留收據清理前必須先確認全員返還（MEASURED 另須獨立 recovery 請求）");
        acquireTickets(space);
        space.measuredReleasing=true; space.selectable=Map.of(); space.builds.clear(); space.overlay.clear();
    }
    static boolean canTrackRelease(int completed,int outstanding) { return completed<64 && outstanding<64-completed; }
    public void acknowledgeRelease(UUID sessionUuid) {
        requireThread();
        if (!completedReleases.remove(sessionUuid)) throw new IllegalStateException("沒有可消費的完成收據");
    }
    public MappingSet currentMappings(UUID sessionUuid) { return space(sessionUuid).current; }

    /** 定位與可選性分離：未完成、pending、retired 及 MEASURED 側門仍保留攔截權。 */
    public Optional<CandidateDoorLocation> candidateDoor(ServerWorld target,BlockPos pos) {
        requireThread();
        if(target!=world || target.getServer()!=server) return Optional.empty();
        for(var space : spaces.values()) {
            // M7 走廊的側門格是牆，不定位。M8 走廊的 HOME 門也不定位（M8 spec D-9），由 HomeDoorInteraction 經 homeDoorAt 處理。
            if(!space.mode.candidateDoors()) continue;
            var known=new ArrayList<>(space.current.instances());
            if(space.pending!=null) known.addAll(space.pending.target().instances());
            known.addAll(space.retiredViews.values());
            for(var mapping : known) {
                if(!mapping.bounds().contains(pos) || entranceCell(space,mapping,pos)) continue;
                var key=CorridorGeometry.sideDoorKey(space.id,mapping,space.semantics,pos);
                if(key.isPresent() && !(space.home && key.get().equals(HomeDoorLayout.key(space.id))))
                    return Optional.of(new CandidateDoorLocation(key.get(),mapping.ref()));
            }
        }
        return Optional.empty();
    }

    private boolean entranceCell(Space space,MappingView mapping,BlockPos pos) {
        if(!CorridorGeometry.hasEntrance(mapping)) return false;
        var frame=CorridorGeometry.entrance(mapping,space.semantics);
        for(int x=1;x<=5;x++) for(int y=1;y<=5;y++)
            if(ChamberGeometry.localToWorld(frame,x,y,0).equals(pos)) return true;
        return false;
    }

    /** 空間操作共用的不可重入 guard；finally 保證提交失敗也會釋放。 */
    public <T> T exclusiveOperation(UUID sessionUuid,java.util.function.Supplier<T> operation) {
        requireThread();
        var space=spaces.get(sessionUuid);
        if ((space != null && space.operations != 0) || !operating.add(sessionUuid)) throw new IllegalStateException("同一 session 已有進行中的操作");
        if (space != null) space.operations++;
        try { return operation.get(); }
        finally {
            if (space != null) space.operations--;
            operating.remove(sessionUuid);
        }
    }
    public boolean hasReservation(UUID sid) { requireThread(); return spaces.containsKey(sid); }

    /**
     * 原艙票（A，原版主世界）或 B 收尾票（投影宇宙）的覆蓋（M7 spec v1.6 C）：鍵是 exact world＋chunk，同 world 同 chunk 才去重；每 SID 同時最多一份，
     * 與走廊共用 4096 coverage（{@link SlotAllocator#reserveRoot}）。
     */
    public boolean reserveRootCoverage(UUID sid, RegistryKey<net.minecraft.world.World> world, Collection<ChunkPos> chunks) {
        requireThread();
        var keys=new LinkedHashSet<SlotAllocator.RootChunk>();
        for (var chunk : chunks) keys.add(new SlotAllocator.RootChunk(world.getValue(),chunk.toLong()));
        return allocator.reserveRoot(sid,keys);
    }

    public void releaseRootCoverage(UUID sid) {
        requireThread();
        allocator.releaseRoot(sid);
    }

    public boolean operationInProgress(UUID sessionUuid) {
        requireThread(); var space=spaces.get(sessionUuid);
        return operating.contains(sessionUuid) || space!=null && space.operations!=0;
    }

    /**
     * 選擇的 checked 提交失敗後，由互動 owner 在釋放 guard 後呼叫：ledger owner 已還原未 checked authority，
     * 此處以 flushed authority 標記 failure 並安全返還（SUPERPOSITION 寫 checked RETURNING；已 checked 的 MEASURED 走保留式恢復）。
     */
    public void failCandidateSession(UUID sessionUuid,Exception cause) {
        var space=space(sessionUuid);
        if(space.operations!=0) throw new IllegalStateException("候選互動 guard 尚未釋放");
        fail(space,cause);
    }

    /** 只在持有操作guard時取得最新可供CAS的完整實體與durable證據。 */
    public Optional<SessionRecoveryRecord> candidateSelectionRecord(CandidateDoorLocation door,ServerPlayerEntity player) {
        var space=space(door.key().sessionUuid());
        // 從投影艙出發的列不是舊候選列，這個查詢不受理；HOME 門另經 homeDoorAt。
        if(space.home) return Optional.empty();
        if(!doorReady(space,door)) return Optional.empty();
        return candidateRecord(space,player).filter(record -> record.candidateLedger().stream().anyMatch(entry -> entry.doorKey().equals(door.key()))
                && (record.state()!=SessionState.SUPERPOSITION || door.owner().equals(space.selectable.get(door.key()))));
    }

    /** {@link #candidateSelectionRecord} 裡和門無關的條件：列還能選、點門者是這一趟的參與者而且人在走廊、全員仍有效。 */
    private Optional<SessionRecoveryRecord> candidateRecord(Space space,ServerPlayerEntity player) {
        var record=durable(space);
        if((record.state()!=SessionState.SUPERPOSITION && record.state()!=SessionState.MEASURED)
                || !record.equals(journal.records().get(space.id)) || record.candidateContext().isEmpty()
                || record.participants().stream().noneMatch(person -> person.playerUuid().equals(player.getUuid()))
                || record.participants().stream().anyMatch(SessionRecoveryRecord.Participant::returned)
                || !exactSelector(space,player) || !cohortHasBuff(record)) return Optional.empty();
        return Optional.of(record);
    }

    /** 1.4.0 W4：這扇門還沒準備好（{@link #doorWaiting}），其他選門條件都成立時的未選定列；呼叫端據此提示「稍後再點一次」。不受理的判斷仍只看 {@link #candidateSelectionRecord}。 */
    public Optional<SessionRecoveryRecord> candidateWaitingRecord(CandidateDoorLocation door,ServerPlayerEntity player) {
        var space=space(door.key().sessionUuid());
        return space.home || !doorWaiting(space,door) ? Optional.empty() : candidateRecord(space,player).filter(record -> record.state()==SessionState.SUPERPOSITION);
    }

    /**
     * 1.4.0 W4：門只是還沒準備好，等走廊自己做完就能選——正在換區段（新實例建造、搬移、舊實例退休中，或 current 的租約還沒實體就緒），或門已完整但還沒發佈。走廊已失敗、
     * 正在收掉，門本身缺格，或候選已延後（{@link CandidateLedgerService.ExploreProgress#postponed}）都是假：等一下也不會好。
     */
    private boolean doorWaiting(Space space,CandidateDoorLocation door) {
        if(space.failed || space.releasing || space.current.instances().isEmpty()) return false;
        if(!idleMapping(space) || space.current.instances().stream().anyMatch(value -> !leaseReady(value.bounds()))) return true;
        return !door.owner().equals(space.selectable.get(door.key())) && !space.candidateProgress.postponed(door.key())
                && space.current.instances().stream().anyMatch(value -> value.ref().equals(door.owner()) && completeDoor(space,value,door.key()));
    }

    /** 呼叫端持有 guard、走廊閒置，門是 current 實例上完整的門，current 的租約都已實體就緒。 */
    private boolean doorReady(Space space,CandidateDoorLocation door) {
        if(space.operations!=1 || !idleMapping(space)) return false;
        var mapping=space.current.instances().stream().filter(value -> value.ref().equals(door.owner())).findFirst().orElse(null);
        return mapping!=null && completeDoor(space,mapping,door.key()) && space.current.instances().stream().allMatch(value -> leaseReady(value.bounds()));
    }
    /** 選門者是在線、存活、非旁觀的同一個實體，bbox 完整在唯一一個 current 實例內。 */
    private boolean exactSelector(Space space,ServerPlayerEntity player) {
        return server.getPlayerManager().getPlayer(player.getUuid())==player && player.getServerWorld()==world
                && world.getEntity(player.getUuid())==player && !player.isSpectator() && player.isAlive() && !player.isRemoved()
                && space.current.instances().stream().filter(value -> contains(box(value.bounds()),player.getBoundingBox())).count()==1;
    }

    /**
     * 投影走廊選一般門的條件（M8 spec 3.2），比照 {@link #candidateSelectionRecord}：checked 列未選定、沒有未確認的 roll-forward，門已發佈，選門者是凍結 cohort 的一員，全員仍有效、
     * 沒有人已返還。journal 有結果不明的寫出時仍回傳列，由提交回 REJECTED，呼叫端才能提示。只在持有操作 guard 時查詢；回傳可供 CAS 的列，不可選時為空。當站是不是入場時的
     * 那座艙，由 gateway 另核。
     */
    public Optional<HomeSessionRecord> exploreSelectionRow(CandidateDoorLocation door,ServerPlayerEntity player) {
        var space=space(door.key().sessionUuid());
        if(!exploreCorridor(space.id) || !doorReady(space,door)) return Optional.empty();
        return exploreRow(space,player).filter(row -> door.owner().equals(space.selectable.get(door.key()))
                && row.explore().stream().flatMap(explore -> explore.candidateLedger().stream()).anyMatch(entry -> entry.doorKey().equals(door.key())));
    }

    /** {@link #exploreSelectionRow} 裡和門無關的條件，比照 {@link #candidateRecord}。 */
    private Optional<HomeSessionRecord> exploreRow(Space space,ServerPlayerEntity player) {
        var row=homeDurable(space);
        return homeRemappable(space,row) && row.participants().stream().anyMatch(person -> person.playerUuid().equals(player.getUuid()))
                && row.participants().stream().noneMatch(SessionRecoveryRecord.Participant::returned)
                && exactSelector(space,player) && cohortHasBuff(row.participants()) ? Optional.of(row) : Optional.empty();
    }

    /** 1.4.0 W4：從投影艙出發的走廊，比照 {@link #candidateWaitingRecord}。 */
    public Optional<HomeSessionRecord> exploreWaitingRow(CandidateDoorLocation door,ServerPlayerEntity player) {
        var space=space(door.key().sessionUuid());
        return !exploreCorridor(space.id) || !doorWaiting(space,door) ? Optional.empty() : exploreRow(space,player);
    }

    /**
     * 投影走廊已選定（HOME 門或一般門）之後，{@code key} 是不是 {@code owner} 這個 current 實例上完整的門，HOME 門也算（M8 spec D-28）。選定之後 ledger 只剩一筆，或已沒有
     * Explore，所以只看幾何。M7 模式的走廊，以及開服重建、沒有 current 實例的 space（D-25），一律為假。
     */
    public boolean exploreDoorLocked(DoorKey key,MappingRef owner) {
        var space=space(key.sessionUuid());
        return space.mode==HomeDoorLayout.Mode.HOME_WITH_CANDIDATES && journal.allFlushedSessions().get(space.id) instanceof HomeSessionRecord row && row.selected()
                && space.current.instances().stream().anyMatch(view -> view.ref().equals(owner) && completeDoor(space,view,key));
    }

    /** 從投影艙出發、側門是候選的走廊（M8 模式）：選一般門寫在 M8 列，失敗語意也和 A 的走廊不同。 */
    public boolean exploreCorridor(UUID sessionUuid) { return space(sessionUuid).mode==HomeDoorLayout.Mode.HOME_WITH_CANDIDATES; }

    /** 保留收據（MEASURED 與 M5 塌縮狀態）的 space 凍結：不再 publish、remap、retire，只走保留式返還與清理（spec §13.2）。 */
    private boolean measured(Space space) {
        var record=journal.flushedRecords().get(space.id); var staged=journal.records().get(space.id);
        return record!=null && SessionRecoveryState.receiptRetained(record.state()) || staged!=null && SessionRecoveryState.receiptRetained(staged.state());
    }

    /** 實體索引是可重建 view；查詢仍核對 exact world、current owner 與完整 25 格。 */
    public Optional<DoorKey> selectableDoor(ServerWorld target, BlockPos pos) {
        if(target!=world || target==null || target.getServer()!=server) return Optional.empty();
        requireThread();
        for(var space : spaces.values()) {
            if(!publishable(space)) continue;
            for(var mapping : space.current.instances()) {
                if(!mapping.bounds().contains(pos)) continue;
                var key=CorridorGeometry.sideDoorKey(space.id,mapping,space.semantics,pos);
                if(key.isPresent() && mapping.ref().equals(space.selectable.get(key.get())) && completeDoor(space,mapping,key.get()))
                    return key;
            }
        }
        return Optional.empty();
    }

    public Optional<QuantumCandidate> flushedCandidate(DoorKey key) {
        requireThread();
        var record=journal.flushedRecords().get(key.sessionUuid());
        return record==null ? Optional.empty() : record.candidateLedger().stream().filter(entry -> entry.doorKey().equals(key))
                .map(dev.quantumchamber.candidate.CandidateLedgerEntry::candidate).findFirst();
    }

    public Set<DoorKey> selectableDoors(UUID sessionUuid) {
        requireThread(); var space=spaces.get(sessionUuid);
        if(space==null || !publishable(space)) return Set.of();
        var result=new HashSet<DoorKey>();
        for(var mapping : space.current.instances()) for(var entry : space.selectable.entrySet())
            if(mapping.ref().equals(entry.getValue()) && completeDoor(space,mapping,entry.getKey())) result.add(entry.getKey());
        return Set.copyOf(result);
    }

    private boolean publishable(Space space) {
        // M7 走廊沒有候選門。
        if(!space.mode.candidateDoors() || space.operations!=0 || !idleMapping(space)) return false;
        if(space.home) {
            var row=homeDurable(space);
            return row.explore().isPresent() && homeRemappable(space,row) && space.current.instances().stream().allMatch(mapping -> leaseReady(mapping.bounds()));
        }
        var record=durable(space);
        return record.state()==SessionState.SUPERPOSITION && record.candidateContext().isPresent()
                && record.candidateSelection().orElse(null) instanceof CandidateSelection.Selectable
                && record.equals(journal.records().get(space.id))
                && space.current.instances().stream().allMatch(mapping -> leaseReady(mapping.bounds()));
    }

    private boolean idleMapping(Space space) {
        return !(space.failed || space.releasing || space.pending!=null || space.batch!=null
                || !space.builds.isEmpty() || !space.overlay.isEmpty() || !space.retiredViews.isEmpty() || !space.retiring.isEmpty()
                || space.current.epoch()==0 || space.current.instances().isEmpty());
    }

    private boolean completeDoor(Space space, MappingView mapping, DoorKey key) {
        if(!space.current.instances().contains(mapping) || !space.id.equals(key.sessionUuid())) return false;
        long start=Math.multiplyExact(key.logicalStationIndex(),8);
        if(start+1<mapping.aliasStartBlock() || start+5>=mapping.aliasEndBlock()) return false;
        // 入口返還門可與 lateral station 重合；只排除其實際 25 格，不排除整個 station。
        if(CorridorGeometry.hasEntrance(mapping)) {
            var entrance=CorridorGeometry.entrance(mapping,space.semantics);
            for(int column=1;column<=5;column++) for(int y=1;y<=5;y++)
                if(CorridorGeometry.sideDoorKey(space.id,mapping,space.semantics,
                        ChamberGeometry.localToWorld(entrance,column,y,0)).filter(key::equals).isPresent()) return false;
        }
        int x=key.wallSide()==DoorKey.DoorWallSide.NEGATIVE_LATERAL ? 0 : 6;
        for(int z=1;z<=5;z++) for(int y=1;y<=5;y++) {
            var pos=CorridorGeometry.block(CorridorGeometry.frame(mapping),x,y,Math.toIntExact(start+z-mapping.logicalAnchorBlock()));
            if(!mapping.bounds().contains(pos) || !world.getBlockState(pos).isOf(dev.quantumchamber.registry.ModBlocks.QUANTUM_BULKHEAD)
                    || !CorridorGeometry.sideDoorKey(space.id,mapping,space.semantics,pos).filter(key::equals).isPresent()) return false;
        }
        return true;
    }

    private void refreshCandidates(Space space) {
        space.selectable=Map.of();
        if(!publishable(space)) return;
        var complete=completeDoors(space);
        var known=new HashSet<DoorKey>(); durable(space).candidateLedger().forEach(entry -> known.add(entry.doorKey()));
        var missing=complete.keySet().stream().filter(key -> !known.contains(key)).limit(256).toList();
        // manager.tick 本身按 server tick 去重；此欄再防止同 session 的其他路徑重複提交。
        if(!missing.isEmpty() && space.candidateTick!=server.getTicks()) {
            space.candidateTick=server.getTicks();
            var result=exclusiveOperation(space.id,() -> candidates.commitCandidates(server,space.id,missing,space.chosen.destination()));
            if(result.sessionFailed()) throw new IllegalStateException("候選 checked batch 失敗，禁止發布實體門");
        }
        if(!publishable(space)) return;
        var ledger=journal.flushedRecords().get(space.id).candidateLedger();
        space.selectable=published(complete,ledger);
        noticeNowhere(space,ledger);
        noticeChosen(space);
    }

    /** 1.7.0 S1：指定門可以選之後（或知道這一趟不會有指定門時）說明一次。 */
    private void noticeChosen(Space space) {
        if(space.chosenNoticed || space.chosen instanceof ChosenDoor.Door && !space.selectable.containsKey(ChosenDoorLayout.key(space.id))) return;
        space.chosenNoticed=true;
        ChosenDoorNotice.tell(world,space.id,ids(space.source),space.chosen);
    }

    /** 1.4.0 W2（使用者 2026-12-23 第 4 題）：宇宙已達上限又沒有別的宇宙可去時，對還在走廊裡的參與者說一次；同一趟不重複。 */
    private void noticeNowhere(Space space,List<dev.quantumchamber.candidate.CandidateLedgerEntry> ledger) {
        if(space.nowhereNoticed || !UniverseLimit.nowhereToGo(server,ledger)) return;
        space.nowhereNoticed=true;
        for(var person : space.source) {
            var player=server.getPlayerManager().getPlayer(person.playerUuid());
            if(player!=null && player.getServerWorld()==world) UniverseLimit.tellNowhereToGo(player);
        }
    }

    /** current 實例上完整的側門與它所在的實例（從投影艙出發的走廊也含 HOME 門）。 */
    private Map<DoorKey,MappingRef> completeDoors(Space space) {
        var complete=new LinkedHashMap<DoorKey,MappingRef>();
        for(var mapping : space.current.instances()) {
            long first=Math.floorDiv(mapping.aliasStartBlock(),8), last=Math.floorDiv(mapping.aliasEndBlock()-1,8);
            for(long station=first;station<=last;station++) for(var side : DoorKey.DoorWallSide.values()) {
                var key=new DoorKey(space.id,station,side);
                if(completeDoor(space,mapping,key) && complete.putIfAbsent(key,mapping.ref())!=null)
                    throw new IllegalStateException("同一 DoorKey 不得有兩個 current physical owner");
            }
        }
        return complete;
    }
    /** 已在 checked ledger、門也還完整的候選。 */
    private static Map<DoorKey,MappingRef> published(Map<DoorKey,MappingRef> complete,List<dev.quantumchamber.candidate.CandidateLedgerEntry> ledger) {
        var projection=new LinkedHashMap<DoorKey,MappingRef>();
        for(var entry : ledger) {
            var owner=complete.get(entry.doorKey());
            if(owner!=null) projection.put(entry.doorKey(),owner);
        }
        return Map.copyOf(projection);
    }
    /**
     * 從投影艙出發的 M8 走廊發佈候選（M8 spec 3.1、第 4 節），比照 {@link #refreshCandidates}：checked 寫入之後才可選。產生不了或寫不進的門由
     * {@link CandidateLedgerService.ExploreProgress} 延後，不讓走廊失敗。
     */
    private void refreshHomeCandidates(Space space) {
        space.selectable=Map.of();
        if (operationInProgress(space.id) || !publishable(space)) return;
        var complete=completeDoors(space);
        var missing=new HashSet<>(complete.keySet());
        exploreLedger(space).forEach(entry -> missing.remove(entry.doorKey()));
        var due=space.candidateProgress.due(missing,server.getTicks());
        if (!due.isEmpty()) {
            exclusiveOperation(space.id,() -> { candidates.commitExplore(server,space.id,due,space.candidateProgress,space.chosen.destination()); return null; });
            if (!publishable(space)) return;
        }
        var ledger=exploreLedger(space);
        space.selectable=published(complete,ledger);
        noticeNowhere(space,ledger);
        noticeChosen(space);
    }
    private List<dev.quantumchamber.candidate.CandidateLedgerEntry> exploreLedger(Space space) { return homeDurable(space).explore().orElseThrow().candidateLedger(); }

    /**
     * 補寫 RETURNING 時要帶的租約（1.3.3 S5）：走廊實際占著的那一組。換頁的寫出結果不明時走廊留著新舊租約的聯集（current 與磁碟也可能已是它）；補寫若帶 flushed 的舊租約，
     * 新租約會從 journal 消失而走廊仍占著，之後 {@link #durable} 永遠對不上、返還收不了尾。兩組相同或沒有這個 space 時原樣回 flushed 的租約。
     */
    public List<SessionRecoveryRecord.SpaceLease> heldLeases(SessionRecoveryRecord flushed) {
        requireThread(); var space=spaces.get(flushed.sessionUuid());
        return space==null || leasesEqual(flushed.spaceLeases(),space.leases.values()) ? flushed.spaceLeases() : List.copyOf(space.leases.values());
    }

    /** 只有整份 durable lease 的實體皆可見，才可發布返還 pin 快照。 */
    public Optional<List<UUID>> returnEntityPins(UUID sessionUuid) {
        var space=space(sessionUuid);
        if(space.home) return homeReturnEntityPins(space);
        var record=durable(space);
        // COLLAPSING 的返還由 receipt 推導，不需要請求（spec §7.3）。
        if(record.state()!=SessionState.RETURNING && record.state()!=SessionState.COLLAPSING
                && !(record.state()==SessionState.MEASURED && space.measuredRecoveryRequested))
            throw new IllegalStateException("未請求安全返還不可取得 pins");
        if(space.leases.values().stream().anyMatch(lease -> !leaseReady(lease.bounds()))) return Optional.empty();
        // 1.3.3 S21：返還不因超量而拒絕。pins 每份租約最多回 257 個，超量時這裡是一批；呼叫端每個 tick 再取，走廊要等全部送完（沒有 pin）才清空。
        var result=new LinkedHashSet<UUID>();
        for(var lease : space.leases.values()) for(var entity : pins(space,lease.bounds())) result.add(entity.getUuid());
        return Optional.of(List.copyOf(result));
    }

    public Optional<Map<UUID,MappingRef>> currentEntityOwners(UUID sessionUuid) {
        var space=space(sessionUuid);
        // M7 T5-3：HOME Space 走自己的 durable 核對（legacy durable 只看舊列）。
        if (space.home) return homeCurrentEntityOwners(space);
        durable(space);
        if(space.current.instances().isEmpty() || space.current.instances().stream().anyMatch(view -> !leaseReady(view.bounds())))
            return Optional.empty();
        requirePinCapacity(space); var owners=new LinkedHashMap<UUID,MappingRef>();
        for(var view : space.current.instances()) for(var entity : pins(space,view.bounds())) {
            if(!contains(box(view.bounds()),entity.getBoundingBox()) || owners.put(entity.getUuid(),view.ref())!=null)
                throw new IllegalStateException("entity 沒有唯一完整 current bbox owner");
        }
        return Optional.of(Map.copyOf(owners));
    }

    public Map<UUID,MappingRef> affectedEntityOwners(PreparedMappings prepared) {
        var space=pending(prepared);
        if (space.home) return homeAffectedEntityOwners(space,prepared);
        durable(space);
        if(!ready(prepared) || changedSources(space).stream().anyMatch(view -> !leaseReady(view.bounds())))
            throw new IllegalStateException("affected owners 尚未實體就緒");
        requirePinCapacity(space); return affectedOwners(space);
    }
    Optional<SessionEntranceDoorService.ToggleResult> toggleEntrance(ServerWorld target,BlockPos pos) {
        requireThread();
        if (target!=world) return Optional.empty();
        for (var space : spaces.values()) {
            var known=java.util.stream.Stream.concat(space.current.instances().stream(),space.pending==null ? java.util.stream.Stream.empty()
                    : space.pending.target().instances().stream()).filter(CorridorGeometry::hasEntrance)
                    .filter(view -> CorridorGeometry.entrance(view,space.semantics).controllerPos().equals(pos)).findFirst();
            if (known.isEmpty()) continue;
            // 左右模式的入口 replica 正門位於走廊側牆：開啟會在牆面開出通往 lease 外 void 的 5×5 洞，一律 handled 拒絕，不讓 session 失敗。
            if (space.semantics==SessionSemantics.LATERAL_BUFF_MAINTAINED)
                return Optional.of(new SessionEntranceDoorService.ToggleResult(false,"message.quantumchamber.corridor.entrance_wall"));
            var denied=new SessionEntranceDoorService.ToggleResult(false,"message.quantumchamber.corridor.entrance_denied");
            if (space.pending!=null || space.failed || space.releasing || space.operations!=0
                    || !space.current.instances().contains(known.get())) return Optional.of(denied);
            try {
                var record=durable(space);
                if (record.state()!=SessionState.SUPERPOSITION || record.restoreEntryEffectOnReturn()) return Optional.of(denied);
                if (!(world.getBlockEntity(pos) instanceof ChamberControllerBlockEntity controller) || controller.getWorld()!=world
                        || controller.isRemoved() || controller.instanceKind()!=ChamberInstanceKind.PROJECTION
                        || !space.origin.chamberUuid().equals(controller.chamberUuid())
                        || world.getBlockState(pos).get(ChamberControllerBlock.FACING)!=space.origin.facing()) return Optional.of(denied);
                resetBudget();
                // 預留最多 25 次正向與 25 次 rollback；所有實際嘗試仍共用同一計數器。
                if (writes>4096-50) return Optional.of(new SessionEntranceDoorService.ToggleResult(false,"message.quantumchamber.corridor.entrance_busy"));
                space.operations++;
                try {
                    boolean changed=new ChamberDoorService().toggle(new WorldChamberBlockView(world),
                            (position,open) -> write(position,QuantumBulkheadBlock.withOpen(world.getBlockState(position),open)),
                            ChamberMutationExecutor.DIRECT,CorridorGeometry.entrance(known.get(),space.semantics));
                    if (!changed) {
                        fail(space,new IllegalStateException("入口整面門交易被拒絕")); return Optional.of(denied);
                    }
                    space.frontOpen=!space.frontOpen;
                    return Optional.of(new SessionEntranceDoorService.ToggleResult(true,"message.quantumchamber.corridor.entrance_toggled"));
                } finally { space.operations--; }
            } catch (RuntimeException failure) {
                fail(space,failure); return Optional.of(denied);
            }
        }
        return Optional.empty();
    }
    public PreparedMappings prepareRemap(UUID sessionUuid, long expectedCurrentEpoch, Set<Long> occupiedPages) {
        var space=space(sessionUuid);
        // M7 T5-3：HOME 以 checked roll-forward 寫租約聯集，容量拒絕留可重試的 pending（spec §5.1）。
        if (space.home) return prepareHomeRemap(space,expectedCurrentEpoch,occupiedPages);
        if (space.current.epoch()!=expectedCurrentEpoch || expectedCurrentEpoch==0 || space.pending!=null || space.releasing
                || space.failed || space.operations!=0) throw new IllegalStateException("remap epoch／操作狀態不符");
        var record=durable(space);
        if (record.state()!=SessionState.SUPERPOSITION || measured(space)) throw new IllegalStateException("只有已發布 SUPERPOSITION 可 remap");
        requireActiveBuff(space);
        var oldSlots=Set.copyOf(space.leases.keySet());
        var oldPending=space.pending;
        var oldPages=space.pendingPages;
        long oldInstanceEpoch=space.instanceEpoch;
        space.operations++;
        try {
            requirePageCapacity(space,occupiedPages); requirePinCapacity(space);
            var prepared=reserve(space,expectedCurrentEpoch,occupiedPages);
            try {
                journal.put(record.withProgress(record.participants(),List.copyOf(space.leases.values()),record.state(),record.restoreEntryEffectOnReturn()));
            } catch(CapacityExceeded retry) {
                // 本次額外租約尚未寫入 journal、建構幾何或取得票；完整撤回，不取消舊映射。
                withdrawRemap(space,oldSlots,oldPending,oldPages,oldInstanceEpoch);
                throw retry;
            }
            space.selectable=Map.of();
            journal.flush(server); durable(space); acquireTickets(space); enqueue(space); return prepared;
        } catch (RuntimeException failure) {
            // 只有寫前容量拒絕已還原；其他失敗包含可能落盤的進度，收尾（1.3.3 S5，見 settleFailedRemap）之後仍需原本的 fail。
            if(failure instanceof CapacityExceeded && space.pending==oldPending && space.leases.keySet().equals(oldSlots)) throw failure;
            // 1.4.0 W1：配不到空間只會從 reserve 丟出，這時還沒有寫 journal、取票或排幾何；把這次已經先拿到的 slot 完整撤回，舊映射不動，交呼叫端排隊等待，不轉返還。
            if(failure instanceof CorridorSpaceFull) { withdrawRemap(space,oldSlots,oldPending,oldPages,oldInstanceEpoch); throw failure; }
            settleFailedRemap(space,oldSlots,oldPending,oldPages,oldInstanceEpoch,failure);
            fail(space,failure); throw failure;
        } finally { space.operations--; }
    }
    public boolean ready(PreparedMappings prepared) {
        var space=pending(prepared);
        if (space.home) return homeRemapReady(space,prepared);
        if (!space.queued || space.failed || space.releasing || space.operations!=0 || measured(space) || !space.builds.isEmpty()) return false;
        var record=durable(space); var staged=journal.records().get(space.id);
        return record.state()!=SessionState.RETURNING && staged!=null && staged.state()!=SessionState.RETURNING
                && prepared.target().instances().stream().allMatch(view -> leaseReady(view.bounds()));
    }
    public LogicalPose toLogical(MappingRef source, PhysicalPose physicalPose) {
        var view=view(source); validate(physicalPose);
        if (!box(view.bounds()).contains(physicalPose.position())) throw new IllegalArgumentException("physical pose 不在 source bounds");
        var frame=CorridorGeometry.frame(view);
        var local=CorridorGeometry.localPosition(frame,physicalPose.position());
        var facing=CorridorGeometry.localVector(frame,yawVector(physicalPose.yaw()));
        return new LogicalPose(local.x,local.y,local.z+view.logicalAnchorBlock(),
                CorridorGeometry.localVector(frame,physicalPose.velocity()),yaw(facing),physicalPose.pitch());
    }
    public PhysicalPose toPhysical(MappingRef target, LogicalPose logicalPose) {
        var view=view(target); validate(logicalPose);
        if (logicalPose.logicalZ()<view.aliasStartBlock() || logicalPose.logicalZ()>=view.aliasEndBlock()) {
            throw new IllegalArgumentException("logical pose 不在 target alias");
        }
        var frame=CorridorGeometry.frame(view);
        var position=CorridorGeometry.position(frame,logicalPose.lateral(),logicalPose.height(),logicalPose.logicalZ()-view.logicalAnchorBlock());
        if (!box(view.bounds()).contains(position)) throw new IllegalArgumentException("logical pose 超出完整 bounds");
        return new PhysicalPose(position,CorridorGeometry.vector(frame,logicalPose.localVelocity()),
                yaw(CorridorGeometry.vector(frame,yawVector(logicalPose.localYaw()))),logicalPose.pitch());
    }
    public RemapBatch beginRemap(PreparedMappings prepared, Map<UUID, MappingRef> affectedEntityOwners) {
        var space=pending(prepared);
        if (space.home) return beginHomeRemap(space,prepared,affectedEntityOwners);
        if (prepared.baseEpoch()==0 || !ready(prepared) || space.batch!=null || space.operations!=0) throw new IllegalStateException("remap 尚未就緒");
        if (durable(space).state()!=SessionState.SUPERPOSITION) throw new IllegalStateException("session 正在安全返還");
        requireActiveBuff(space);
        requirePinCapacity(space);
        var owners=affectedOwners(space);
        if (!owners.equals(affectedEntityOwners)) throw new IllegalArgumentException("affected entity 清單不等於最新完整 live pins");
        for (var target : changedTargets(space)) if (!pins(space,target.bounds()).isEmpty()) throw new IllegalStateException("新 target 已出現額外 pin");
        if (changedSources(space).stream().anyMatch(view -> !leaseReady(view.bounds()))) throw new IllegalStateException("source 實體載入尚未確認");
        var moves=new ArrayList<EntityMove>();
        for (var owner : owners.entrySet()) {
            var entity=world.getEntity(owner.getKey());
            if (entity==null) throw new IllegalStateException("live entity 已消失");
            var before=pose(entity); var logical=toLogical(owner.getValue(),before);
            var target=select(prepared.target(),logical.logicalZ()); var after=toPhysical(target.ref(),logical);
            if (!contains(box(target.bounds()),entity.getBoundingBox().offset(after.position().subtract(before.position())))) {
                throw new IllegalStateException("entity 完整 bbox 無法放入 target");
            }
            moves.add(new EntityMove(entity.getUuid(),owner.getValue(),target.ref(),logical,before,after));
        }
        space.batchTick=server.getTicks();
        space.batch=new RemapBatch(UUID.randomUUID(),prepared,moves);
        return space.batch;
    }
    public RetiredMappings commitRemap(RemapBatch batch) {
        var space=pending(batch.prepared());
        if (space.home) return commitHomeRemap(space,batch);
        if (space.batch!=batch || space.batchTick!=server.getTicks()) throw new IllegalArgumentException("過期或偽造 remap batch");
        if (space.failed || space.releasing || space.operations!=0 || measured(space) || durable(space).state()!=SessionState.SUPERPOSITION) throw new IllegalStateException("session 不再允許發布");
        requireActiveBuff(space);
        requirePinCapacity(space);
        var expected=batch.moves().stream().map(EntityMove::entityUuid).collect(java.util.stream.Collectors.toSet());
        if (!movingPins(space).equals(expected)) throw new IllegalStateException("begin 後出現新的 pin 或遺失 entity");
        for (var move : batch.moves()) {
            var entity=world.getEntity(move.entityUuid());
            if (entity==null || entity.getWorld()!=world || !samePose(pose(entity),move.after())
                    || !contains(box(view(move.target()).bounds()),entity.getBoundingBox())) {
                throw new IllegalStateException("全群 actual target 尚未確認；保留唯一 batch 與兩邊租約");
            }
        }
        var previous=changedSources(space);
        previous.forEach(view -> space.retiredViews.put(view.ref(),view));
        var retired=retiredToken(space,previous.stream().map(MappingView::ref).toList());
        space.current=space.pending.target(); space.currentPages=space.pendingPages;
        space.pending=null; space.pendingPages=Set.of(); space.queued=false; space.batch=null;
        return retired;
    }
    public RetiredMappings cancelPrepared(PreparedMappings prepared) {
        var space=pending(prepared);
        if (space.home) return cancelHomePrepared(space,prepared);
        if(space.operations!=0 || measured(space)) throw new IllegalStateException("空間操作中或已測量，不可取消mapping");
        if (prepared.baseEpoch()==0) {
            if (space.queued || journal.records().containsKey(space.id) || journal.flushedRecords().containsKey(space.id)) {
                throw new IllegalStateException("只有零 geometry 且無 journal 的 provisional reservation 可取消");
            }
            space.provisionalCancelled=true;
        } else {
            if (durable(space).state()!=SessionState.SUPERPOSITION) throw new IllegalStateException("RETURNING 不可當作普通 remap 取消");
            if (space.batch!=null) {
                for (var move : space.batch.moves()) {
                    var entity=world.getEntity(move.entityUuid());
                    if (entity==null || entity.getWorld()!=world || !samePose(pose(entity),move.before())) {
                        throw new IllegalStateException("部分移動尚未安全 rollback，保留兩邊 owner");
                    }
                }
            }
            for (var target : changedTargets(space)) if (!pins(space,target.bounds()).isEmpty()) throw new IllegalStateException("target 仍有 pin");
        }
        var changed=changedTargets(space);
        changed.forEach(view -> space.retiredViews.put(view.ref(),view));
        var token=retiredToken(space,changed.stream().map(MappingView::ref).toList());
        space.pending=null; space.pendingPages=Set.of(); space.queued=false; space.batch=null; space.builds.clear();
        return token;
    }
    public void retire(RetiredMappings retired) {
        var space=space(retired.sessionUuid());
        if(measured(space)) throw new IllegalStateException("已測量空間保留所有mapping");
        // M7 T5-3：已選定的 HOME 列同樣保留所有 mapping（選門之後的換頁不在 T5-3）；未選定的 HOME 退休與 legacy 相同，舊租約由 tickHomeRetirement 清除與 checked 移除。
        if(space.home && rowSelected(space)) throw new IllegalStateException("已選定的 HOME 空間保留所有 mapping");
        if (space.retireTokens.get(retired.token())!=retired) throw new IllegalArgumentException("偽造或過期退休 token");
        if (space.operations!=0) throw new IllegalStateException("入口操作租約尚未結束");
        if (space.provisionalCancelled) {
            if (journal.records().containsKey(space.id) || journal.flushedRecords().containsKey(space.id)
                    || space.leases.values().stream().anyMatch(lease -> !pins(space,lease.bounds()).isEmpty())) {
                throw new IllegalStateException("provisional 取消仍有權威或 pin");
            }
            for (int slot : space.leases.keySet()) { allocator.release(slot); protectedLeases.remove(slot); }
            spaces.remove(space.id); return;
        }
        for (var ref : retired.instances()) {
            if (!space.retiredViews.containsKey(ref)) throw new IllegalArgumentException("退休內容不匹配已保留實例");
            space.retiring.add(ref.slotId());
        }
        if (retired.instances().isEmpty()) space.retireTokens.remove(retired.token());
    }
    public PreparedMappings reserveInitial(UUID sessionUuid, UUID chamberUuid, Direction facing, Set<Long> occupiedPages) {
        return reserveInitial(sessionUuid,chamberUuid,facing,occupiedPages,SessionSemantics.LEGACY_FORWARD_CONSUMED);
    }
    public PreparedMappings reserveInitial(UUID sessionUuid, UUID chamberUuid, Direction facing, Set<Long> occupiedPages,SessionSemantics semantics) {
        requireThread();
        if (spaces.containsKey(sessionUuid) || completedReleases.contains(sessionUuid) || journal.records().containsKey(sessionUuid)
                || !occupiedPages.equals(Set.of(0L))) throw new IllegalArgumentException("initial 必須是新的 session 與 occupied page 0");
        var registry=ChamberRegistryState.get(server); registry.requireHealthy();
        var record=registry.registry().records().get(chamberUuid);
        if (record==null || record.instanceKind()!=ChamberInstanceKind.ORIGIN || record.destroyed() || record.facing()!=facing) {
            throw new IllegalArgumentException("來源艙權威不匹配");
        }
        var origin=new ChamberOriginAuthority(chamberUuid,record.originWorldKey(),record.originDimensionRole(),
                record.anchorPos(),facing,ChamberInstanceKind.ORIGIN);
        var source=server.getWorld(RegistryKey.of(RegistryKeys.WORLD,origin.worldKey()));
        if (source==null) throw new IllegalStateException("來源世界不存在");
        var cohort=new ChamberOccupantService().findParticipants(source,new ChamberFrame(record.anchorPos(),facing));
        if (cohort.isEmpty()) throw new IllegalStateException("initial cohort 不得為空");
        var snapshots=new ArrayList<SessionRecoveryRecord.Participant>();
        for (var player : cohort) {
            var effect=player.getStatusEffect(ModEffects.QUANTUM_STATE);
            if (effect==null) throw new IllegalStateException("來源 cohort 必須全員持有 QuantumState");
            snapshots.add(new SessionRecoveryRecord.Participant(player.getUuid(),player.getPos(),player.getVelocity(),player.getYaw(),
                    player.getPitch(),(net.minecraft.nbt.NbtCompound)effect.writeNbt(),false));
        }
        var space=new Space(sessionUuid,origin,snapshots,semantics);
        requirePageCapacity(space,occupiedPages);
        spaces.put(sessionUuid,space);
        try { return reserve(space,0,occupiedPages); }
        catch (RuntimeException failure) {
            // 尚未回傳 reservation，也沒有 journal 或任何 geometry。
            for (int slot : space.leases.keySet()) { allocator.release(slot); protectedLeases.remove(slot); }
            spaces.remove(sessionUuid); throw failure;
        }
    }
    /** 1.7.0 S1：決定這一趟的指定門。只能在預留之後、{@link #prepare}／{@link #prepareHome} 之前。 */
    public void chooseDoor(PreparedMappings initial, ChosenDoor chosen) {
        var space=pending(initial);
        if (initial.baseEpoch()!=0 || space.queued || space.releasing) throw new IllegalStateException("走廊已經開始建造，不能再決定指定門");
        space.chosen=Objects.requireNonNull(chosen,"chosen");
    }
    public void prepare(PreparedMappings initial) {
        var space=pending(initial);
        if (initial.baseEpoch()!=0 || space.queued || space.releasing || space.operations!=0 || measured(space)) throw new IllegalStateException("initial 狀態不合法");
        var record=durable(space);
        if (record.state()!=SessionState.ARMING || record.restoreEntryEffectOnReturn()!=(space.semantics==SessionSemantics.LEGACY_FORWARD_CONSUMED)
                || !participantsEqual(space.source,record.participants())) throw new IllegalStateException("initial 需要完整 durable ARMING 快照");
        acquireTickets(space); enqueue(space);
    }
    public void commitInitial(UUID sessionUuid, Set<UUID> cohort) {
        var space=space(sessionUuid);
        if (space.pending==null || space.pending.baseEpoch()!=0 || space.operations!=0 || measured(space)) throw new IllegalStateException("initial reservation 不存在");
        var record=durable(space);
        if (record.state()!=SessionState.SUPERPOSITION || record.restoreEntryEffectOnReturn()) {
            throw new IllegalStateException("initial 需要精確全 cohort 與 durable SUPERPOSITION,false");
        }
        try {
            if (!ready(space.pending) || !cohort.equals(ids(space.source)) || !participantsEqual(space.source,record.participants())) {
                throw new IllegalStateException("已提交 false 決策，但 initial readiness／cohort 權威不符");
            }
            checkInitialCohort(space,cohort);
            for (UUID id : cohort) PlayerCheckpointStore.saveAndVerify(server,server.getPlayerManager().getPlayer(id),Optional.empty());
            checkInitialCohort(space,cohort);
        } catch (IOException | RuntimeException failure) {
            fail(space,failure);
            throw new IllegalStateException("已提交 false 決策後的發布前核對失敗；保留空間等待安全返還",failure);
        }
        space.current=space.pending.target(); space.currentPages=space.pendingPages;
        space.pending=null; space.queued=false; space.rearOpen=true;
        var frame=entrance(sessionUuid);
        for (int y=1;y<=5;y++) for(int n=1;n<=5;n++) {
            if(space.semantics==SessionSemantics.LATERAL_BUFF_MAINTAINED) {
                for(int x : new int[]{0,6}) space.overlay.add(new CorridorGeometry.Cell(
                        ChamberSpaceCoordinates.block(frame,x,y,n),Blocks.AIR.getDefaultState()));
            } else space.overlay.add(new CorridorGeometry.Cell(ChamberSpaceCoordinates.block(frame,n,y,6),Blocks.AIR.getDefaultState()));
        }
    }

    // ---- M7 HOME（T5-5）：開服接手（attach）的決策（SSM 與 CPM 的 attach 共用）。 ----

    /** 開服時一筆 checked HOME 列要接手的資源：B 來源票、重建走廊 space、轉 RETURNING（只對未選定的 ARMING／SUPERPOSITION）。 */
    public enum HomeAttach {
        NONE, TICKET_ONLY, TICKET_AND_SPACE, RETURN_TICKET_AND_SPACE;
        public boolean ticket() { return this != NONE; }
        public boolean space() { return this == TICKET_AND_SPACE || this == RETURN_TICKET_AND_SPACE; }
        public boolean convert() { return this == RETURN_TICKET_AND_SPACE; }
    }

    /**
     * 開服時一筆 checked HOME 列的接手動作（設計稿第 2 節的動作表；純函式，SSM 與 CPM 的 attach 共用）：
     * <ul>
     * <li>CloseIntent 不是 NONE、PASSAGE_READY、SEALED：NONE（由 T4 的回程終局 owner 處理，或永久持鎖）；</li>
     * <li>未選定的 ARMING／SUPERPOSITION：取 B 票、重建 space、轉 RETURNING；未選定的 RETURNING：取 B 票、重建 space（不再寫）；</li>
     * <li>選定的 MEASURED／COLLAPSING：租約非空時取 B 票、重建 space（保留選擇，絕不轉 RETURNING）；租約空時 MEASURED 是 DORMANT（NONE），COLLAPSING 已清理
     *     （只取 B 票，交 T6 的 PREPARE 原地接手）。</li>
     * <li>M7 T6（T6 設計稿 2.6 M-5）：已清理、帶 StopReason（CloseIntent＝NONE）的 COLLAPSING 是 NONE：不會再進 PREPARE，之後只由回程終局 owner 以原艙停止收尾
     *     （B 未載入時由它自取 B 收尾票），所以不取 B 來源票、不登記 HomeResume。</li>
     * </ul>
     */
    public static HomeAttach homeAttachAction(HomeSessionRecord row) {
        var home=row.home();
        if (!(home.closeIntent() instanceof HomeSessionRecord.None) || row.state()==SessionState.PASSAGE_READY || row.state()==SessionState.SEALED) return HomeAttach.NONE;
        if (!row.selected()) return switch (row.state()) {
            case ARMING, SUPERPOSITION -> HomeAttach.RETURN_TICKET_AND_SPACE;
            case RETURNING -> HomeAttach.TICKET_AND_SPACE;
            default -> HomeAttach.NONE;
        };
        if (row.state()!=SessionState.MEASURED && row.state()!=SessionState.COLLAPSING) return HomeAttach.NONE;
        if (!row.spaceLeases().isEmpty()) return HomeAttach.TICKET_AND_SPACE;
        return row.state()==SessionState.COLLAPSING && home.stopReason().isEmpty() ? HomeAttach.TICKET_ONLY : HomeAttach.NONE;
    }

    /**
     * attach 時依一筆 checked HOME 列重建走廊 space（比照 {@link #restoreSpace}；設計稿第 4 節）：租約回填 allocator、保護範圍與 space，之後由 attach 的
     * {@link #acquireTickets} 取走廊票。current／pending／retiring 都是空的（重建的列不再換頁，checked 列的全部租約在收尾時一次清掉）。驗證失敗時與 legacy 相同，attach 丟出。
     */
    private void restoreHomeSpace(HomeSessionRecord row) {
        var space=restoredHomeSpace(row);
        for (var lease : row.spaceLeases()) {
            validateFacingBounds(lease.bounds(),space.semantics.corridorFacing(space.origin.facing()));
            validateWorldBounds(lease.bounds());
            allocator.restore(lease.slotId(),lease.bounds());
            space.leases.put(lease.slotId(),lease);
            protectedLeases.put(lease.slotId(),lease.bounds());
        }
        spaces.put(space.id,space);
    }
    /**
     * 開服重建的 HOME Space，還沒有租約。幾何模式依列的版本（M8 spec D-25）：RecordVersion 3（有 Explore）是 M8 模式，RecordVersion 2 是 M7 模式。
     * M8 列選了 HOME 之後也是 RecordVersion 2，所以重建成 M7 模式；重建的 space 只負責返還與提示，不再建造，也不發佈候選。
     */
    static Space restoredHomeSpace(HomeSessionRecord row) {
        return new Space(row.sessionUuid(),row.rootAnchor(),row.entryEndpoint(),row.participants(),SessionSemantics.LATERAL_BUFF_MAINTAINED,
                row.explore().isPresent() ? HomeDoorLayout.Mode.HOME_WITH_CANDIDATES : HomeDoorLayout.Mode.HOME_ONLY);
    }

    // ---- M7 HOME（T5-2）：從 B 入走廊與未選定的整組返回 B。legacy 方法本體不動，HOME Space 只經下列方法與 tick／fail 的 HOME 分派。 ----

    /**
     * HOME 初始 reservation（plan Task 5 :315）：比照 {@link #reserveInitial}，但來源是 exact B——cohort 與快照取自 B 艙內，Space 記 Entry；Root（A）只提供 chamber 身分與朝向。
     * 沒有 journal、沒有幾何；之後由呼叫端 checked ARMING（{@code SessionRecoveryState.admitHome}），成功才 {@link #prepareHome}，失敗由 {@link #abandonHomeReservation} 歸還。
     * <p>{@code mode} 是這條走廊的幾何模式，之後不變（M8 spec D-25）：M7 列用 {@link HomeDoorLayout.Mode#HOME_ONLY}，M8 列用
     * {@link HomeDoorLayout.Mode#HOME_WITH_CANDIDATES}。
     */
    public PreparedMappings reserveHomeInitial(UUID sessionUuid, ChamberOriginAuthority root, HomeSessionRecord.EntryEndpoint entry, ServerWorld entryWorld,
            Set<Long> occupiedPages, HomeDoorLayout.Mode mode) {
        requireThread();
        if (spaces.containsKey(sessionUuid) || completedReleases.contains(sessionUuid) || journal.allSessions().containsKey(sessionUuid)
                || journal.allFlushedSessions().containsKey(sessionUuid) || !occupiedPages.equals(Set.of(0L)))
            throw new IllegalArgumentException("HOME initial 必須是新的 session 與 occupied page 0");
        if (!root.chamberUuid().equals(entry.chamberUuid()) || !root.controllerPos().equals(entry.controllerPos()) || root.facing()!=entry.facing()
                || root.instanceKind()!=ChamberInstanceKind.ORIGIN || entryWorld==null || entryWorld.getServer()!=server || entryWorld==world
                || server.getWorld(entryWorld.getRegistryKey())!=entryWorld || !entryWorld.getRegistryKey().getValue().equals(entry.worldKey()))
            throw new IllegalArgumentException("HOME 的 Root／Entry 權威不匹配");
        var cohort=new ChamberOccupantService().findParticipants(entryWorld,new ChamberFrame(entry.controllerPos(),entry.facing()));
        if (cohort.isEmpty()) throw new IllegalStateException("HOME initial cohort 不得為空");
        var snapshots=new ArrayList<SessionRecoveryRecord.Participant>();
        for (var player : cohort) {
            var effect=player.getStatusEffect(ModEffects.QUANTUM_STATE);
            if (effect==null) throw new IllegalStateException("B 的 cohort 必須全員持有 QuantumState");
            snapshots.add(new SessionRecoveryRecord.Participant(player.getUuid(),player.getPos(),player.getVelocity(),player.getYaw(),
                    player.getPitch(),(net.minecraft.nbt.NbtCompound)effect.writeNbt(),false));
        }
        var space=new Space(sessionUuid,root,entry,snapshots,SessionSemantics.LATERAL_BUFF_MAINTAINED,mode);
        requirePageCapacity(space,occupiedPages);
        spaces.put(sessionUuid,space);
        try { return reserve(space,0,occupiedPages); }
        catch (RuntimeException failure) {
            for (int slot : space.leases.keySet()) { allocator.release(slot); protectedLeases.remove(slot); }
            spaces.remove(sessionUuid); throw failure;
        }
    }

    /** checked ARMING 之後取得走廊票、排入 HOME 幾何（Space 的幾何模式）。比照 {@link #prepare(PreparedMappings)}。 */
    public void prepareHome(PreparedMappings initial) {
        var space=pending(initial);
        if (!space.home || initial.baseEpoch()!=0 || space.queued || space.releasing || space.operations!=0) throw new IllegalStateException("HOME initial 狀態不合法");
        var record=homeDurable(space);
        if (record.state()!=SessionState.ARMING || !participantsEqual(space.source,record.participants()))
            throw new IllegalStateException("HOME initial 需要完整 durable ARMING 快照");
        acquireTickets(space); enqueue(space);
    }

    /** HOME 的入場前置：幾何寫完、租約實體就緒，而且 checked 與 current 都仍是同一份 ARMING。 */
    public boolean homeReady(PreparedMappings prepared) {
        var space=pending(prepared);
        if (!space.home || !space.queued || space.failed || space.releasing || space.operations!=0 || !space.builds.isEmpty()) return false;
        var record=homeDurable(space);
        return record.state()==SessionState.ARMING && record.equals(journal.allSessions().get(space.id))
                && prepared.target().instances().stream().allMatch(view -> leaseReady(view.bounds()));
    }

    /** checked SUPERPOSITION 之後發布 HOME mapping 與入口連接開口（比照 {@link #commitInitial}；HOME 只有 lateral 語意）。 */
    public void commitHomeInitial(UUID sessionUuid, Set<UUID> cohort) {
        var space=space(sessionUuid);
        if (!space.home || space.pending==null || space.pending.baseEpoch()!=0 || space.operations!=0) throw new IllegalStateException("HOME initial reservation 不存在");
        var record=homeDurable(space);
        if (record.state()!=SessionState.SUPERPOSITION) throw new IllegalStateException("HOME initial 需要 durable SUPERPOSITION");
        try {
            if (!space.queued || !space.builds.isEmpty() || space.pending.target().instances().stream().anyMatch(view -> !leaseReady(view.bounds()))
                    || !cohort.equals(ids(space.source)) || !participantsEqual(space.source,record.participants()))
                throw new IllegalStateException("已提交 SUPERPOSITION，但 HOME initial readiness／cohort 權威不符");
            checkInitialCohort(space,cohort);
            for (UUID id : cohort) PlayerCheckpointStore.saveAndVerify(server,server.getPlayerManager().getPlayer(id),Optional.empty());
            checkInitialCohort(space,cohort);
        } catch (IOException | RuntimeException failure) {
            fail(space,failure);
            throw new IllegalStateException("HOME 已提交 SUPERPOSITION 後的發布前核對失敗；保留空間等待安全返回 B",failure);
        }
        space.current=space.pending.target(); space.currentPages=space.pendingPages;
        space.pending=null; space.queued=false; space.rearOpen=true;
        var frame=entrance(sessionUuid);
        for (int y=1;y<=5;y++) for (int n=1;n<=5;n++) for (int x : new int[]{0,6})
            space.overlay.add(new CorridorGeometry.Cell(ChamberSpaceCoordinates.block(frame,x,y,n),Blocks.AIR.getDefaultState()));
    }

    /** SUPERPOSITION 的 HOME 走廊：checked 與 current 一致，凍結 cohort 全員在線、在走廊、存活、非旁觀且仍有 QuantumState。 */
    public boolean homeCohortHasBuff(UUID sessionUuid) {
        var space=space(sessionUuid);
        if (!space.home || space.failed || space.releasing) return false;
        var record=homeDurable(space);
        return record.state()==SessionState.SUPERPOSITION && record.equals(journal.allSessions().get(sessionUuid)) && cohortHasBuff(record.participants());
    }

    public boolean homeFailed(UUID sessionUuid) {
        requireThread(); var space=spaces.get(sessionUuid);
        return space!=null && space.home && space.failed;
    }

    /**
     * T5-3 fix2（品質 M-7）：{@code tick} 這個 server tick 裡，走廊的 HOME roll-forward（換頁的租約聯集、退休的舊租約移除）寫出未確認（{@code ROLL_FORWARD_PENDING}）。
     * recovery 的 HOME 重試依此與自己的寫出失敗相同記一次 journal 退避，同一個 tick 不再重寫（比照 Step 0 M-8）。
     */
    public boolean homeRollForwardLeftPending(int tick) {
        requireThread();
        return homeRollForwardPendingTick==tick;
    }

    /** 未選定 RETURNING 全員已返回 B：開始清除走廊（比照 {@link #release}）；收尾在 {@link #tickHomeRelease} 以 HOME checkpoint 與 finishHomeReturn 完成。 */
    public void releaseHome(UUID sessionUuid) {
        var space=space(sessionUuid);
        if (!space.home) throw new IllegalArgumentException("不是 HOME 走廊");
        if (space.releasing) return;
        int outstanding=(int)spaces.values().stream().filter(value -> value.releasing).count();
        if (!canTrackRelease(completedReleases.size(),outstanding)) throw new IllegalStateException("收尾追蹤與未消費收據達容量");
        var record=homeDurable(space);
        if (record.state()!=SessionState.RETURNING || record.selected()
                || record.participants().stream().anyMatch(person -> !person.returned()))
            throw new IllegalStateException("HOME 退休前必須 checked 未選定 RETURNING 且全員已返回 B");
        acquireTickets(space);
        space.selectable=Map.of(); space.releasing=true; space.builds.clear(); space.overlay.clear();
    }

    /**
     * 從未 checked 的 HOME 初始 reservation（admission 被拒，或寫出未確認、之後已確認沒有殘留）：零幾何、零票，直接歸還 slot 與保護範圍。
     * journal 的 current、flushed 或 pending 仍有這個 SID 時拒絕（fail-closed，殘留確認移除之前保留 reservation）。
     */
    public void abandonHomeReservation(UUID sessionUuid) {
        requireThread();
        var space=spaces.get(sessionUuid);
        if (space==null) return;
        if (!space.home || space.queued || space.operations!=0 || !space.current.instances().isEmpty() || !space.ticketed.isEmpty()
                || java.util.stream.Stream.of(journal.allSessions(),journal.allFlushedSessions(),journal.pendingSessions()).anyMatch(rows -> rows.containsKey(sessionUuid)))
            throw new IllegalStateException("只有零幾何、沒有 journal 殘留的 HOME 初始 reservation 可以放棄");
        for (int slot : space.leases.keySet()) { allocator.release(slot); protectedLeases.remove(slot); }
        spaces.remove(sessionUuid);
    }

    /** HOME Space 的 durable 證據（比照 {@link #durable}）：checked HOME 列的 Root／Entry、參與者來源與租約都與 Space 一致。 */
    private HomeSessionRecord homeDurable(Space space) {
        journal.requireHealthy();
        if (!(journal.allFlushedSessions().get(space.id) instanceof HomeSessionRecord record) || !space.id.equals(record.sessionUuid())
                || !space.origin.equals(record.rootAnchor()) || !space.entry.equals(record.entryEndpoint())
                || space.semantics!=SessionSemantics.LATERAL_BUFF_MAINTAINED
                || !SessionRecoveryRecord.sameParticipantSources(space.source,record.participants())
                || !leasesEqual(record.spaceLeases(),space.leases.values())) throw new IllegalStateException("durable HOME lease／來源權威不符");
        return record;
    }

    /**
     * HOME Space 的每 tick：收尾，或寫 HOME 幾何（初始與換頁的新實例都用 Space 的幾何模式）、入口 overlay 與換頁退休的舊租約；都做完之後，M8 走廊發佈候選。不寫 M4 ledger（T5-1 審查 M-1）。
     */
    private void tickHome(Space space) {
        settleConfirmedHomeRetirement(space);
        // T5-4：已選定（HOME 門或一般門）的清 lease 寫出未確認、之後被其他寫出確認時，先補做原生釋放（比照退休的 settle）。
        if (settleConfirmedHomeMeasuredRelease(space)) return;
        if (space.releasing) { tickHomeRelease(space); return; }
        if (space.homeMeasuredReleasing) { tickHomeMeasuredRelease(space); return; }
        if (space.failed) return;
        if (space.builds.isEmpty() && space.overlay.isEmpty() && space.retiring.isEmpty()) { refreshHomeCandidates(space); return; }
        var record=homeDurable(space);
        if (record.state()==SessionState.RETURNING || !(journal.allSessions().get(space.id) instanceof HomeSessionRecord staged)
                || staged.state()==SessionState.RETURNING) return;
        // T5-4：選定之後不再建造、寫 overlay 或退休（換頁已停止）；保留式清理一次清掉全部 lease。
        if (rowSelected(space)) return;
        for (var job : List.copyOf(space.builds.values())) {
            if (!leaseReady(job.view.bounds()) || !outsidersGone(space,job.view.bounds())) continue;
            if (!pins(space,job.view.bounds()).isEmpty()) throw new IllegalStateException("HOME prepared 空間出現 live pin，停止幾何寫入");
            while (writes<4096) {
                if (job.next==null) job.next=job.builder.next();
                if (job.next==null) {
                    space.builds.remove(job.view.ref().slotId());
                    org.slf4j.LoggerFactory.getLogger("quantumchamber").info("HOME 走廊幾何完成：session={} slot={} bounds={} elapsedTicks={}",
                            space.id,job.view.ref().slotId(),job.view.bounds(),server.getTicks()-space.prepareTick);
                    break;
                }
                write(job.next.position(),job.next.state());
                if (job.next.state().isOf(dev.quantumchamber.registry.ModBlocks.CHAMBER_CONTROLLER))
                    SessionEntranceAllocator.identify(world,CorridorGeometry.entrance(job.view,space.semantics),space.origin.chamberUuid());
                job.next=null;
            }
        }
        while (writes<4096 && !space.overlay.isEmpty()) {
            var cell=space.overlay.removeFirst(); write(cell.position(),cell.state());
        }
        // T5-3：換頁退休的舊租約（比照 legacy tick 的 tickRetirement）。
        for (int slot : List.copyOf(space.retiring)) tickHomeRetirement(space,slot);
        refreshHomeCandidates(space);
    }

    /**
     * 未選定 RETURNING 的收尾（spec §6 :186、X1）：全員已返回 B → 清空走廊 → HOME 原生 checkpoint（B frame＋走廊 leases，A 不入列）→ 同 tick 以一次性 proof
     * checked 移除熱列 → 釋放票、slot 與保護範圍，記完成收據（由 gateway 消費，X5）。checkpoint 或移除失敗時保留列、走廊 space 與占用，依 per-space 退避重做。
     * checkpoint 與移除都在該 SID 的 session operation guard 內（spec §9.1）；guard 被占時這個 tick 什麼都不做（T5-4 Step 0）。
     */
    private void tickHomeRelease(Space space) {
        if (!journal.recoveryWritesSafe()) return;
        var row=homeDurable(space);
        if (row.state()!=SessionState.RETURNING || row.selected()
                || row.participants().stream().anyMatch(person -> !person.returned())
                || !row.equals(journal.allSessions().get(space.id)) || journal.rollForwardPending(space.id)) return;
        // T5-4 Step 0（T5-2 規格 M-2，spec §9.1）：同 SID 的 session operation guard 被占時不清除、不存檔、不移除（operating 或 space.operations 任一）。
        if (operationInProgress(space.id) || space.leases.values().stream().anyMatch(lease -> !leaseReady(lease.bounds()) || !pins(space,lease.bounds()).isEmpty())) return;
        if (space.homeCheckpointFailedFor!=null) {
            if (!space.homeCheckpointFailedFor.equals(row)) { resetCheckpointBackoff(space); space.homeCheckpointFailedFor=null; }
            else if (server.getTicks()<space.checkpointRetryTick) return;
        }
        // T5-3 Step 0（品質 M-2）：B 暫時不是 exact live 時托管等待（spec §9.2，與 recovery 的返還相同），不清除、不存檔，也不當成故障記 ERROR。
        if (!MeasuredWorldSaveCheckpoint.entryLive(server,row)) return;
        if (!MeasuredWorldSaveCheckpoint.ready(server,row)) return;
        for (var lease : space.leases.values()) if (!clear(space,lease.slotId(),lease.bounds())) return;
        for (var lease : space.leases.values()) {
            var box=lease.bounds();
            for (var pos : BlockPos.iterate(box.getMinX(),box.getMinY(),box.getMinZ(),box.getMaxX(),box.getMaxY(),box.getMaxZ()))
                if (!world.getBlockState(pos).isAir()) throw new IllegalStateException("HOME 走廊幾何仍未清空");
        }
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        // T5-4 Step 0（T5-2 規格 M-2，spec §9.1）：HOME checkpoint 與未選定移除都在該 SID 的 session operation guard 內（比照 HomeClosure 的 B 門 checkpoint 與移除）。
        var removed=exclusiveOperation(space.id,() -> {
            try { MeasuredWorldSaveCheckpoint.save(server,row); }
            catch (RuntimeException failure) {
                scheduleHomeReleaseRetry(space,row,"HOME 返還收尾的原生 checkpoint 失敗，保留 RETURNING 列、走廊與占用，退避後重做",failure);
                return null;
            }
            return journal.finishHomeReturn(server,row,new HomeReturnProof(server,row));
        });
        if (removed==null) return;
        if (!removed.removed()) {
            scheduleHomeReleaseRetry(space,row,"HOME 返還收尾的熱列尚未 checked 移除（"+removed.status()+"），保留占用，退避後重做",
                    removed.failure().orElseGet(() -> new IllegalStateException(removed.status().name())));
            return;
        }
        for (int slot : space.leases.keySet()) { releaseTickets(space,slot); allocator.release(slot); protectedLeases.remove(slot); }
        spaces.remove(space.id); completedReleases.add(space.id);
        logger.info("HOME 未選定的整組返回 B 已收尾：走廊清除、原生 checkpoint 與熱列移除都已 checked：session={} chamber={}",space.id,row.chamberUuid());
    }

    /** HOME 收尾失敗：per-space 20→40→…→1200 ticks 退避；同一原因的 WARN 只記一次。 */
    private void scheduleHomeReleaseRetry(Space space,HomeSessionRecord row,String message,Exception failure) {
        space.checkpointBackoff=space.checkpointBackoff==0 ? CHECKPOINT_RETRY_MIN_TICKS : Math.min(space.checkpointBackoff*2,CHECKPOINT_RETRY_MAX_TICKS);
        space.checkpointRetryTick=server.getTicks()+space.checkpointBackoff;
        space.homeCheckpointFailedFor=row; space.checkpointFailures++;
        var cause=message+"："+failure.getClass().getName()+": "+failure.getMessage();
        if (cause.equals(space.homeReleaseFailure)) return;
        space.homeReleaseFailure=cause;
        org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("{}：session={}",message,space.id,failure);
    }

    private Optional<List<UUID>> homeReturnEntityPins(Space space) {
        var record=homeDurable(space);
        // T5-4（C12）：未選定的 RETURNING，或選定之後的 MEASURED／COLLAPSING（保留式返還）。
        if (!homeReturnable(record)) throw new IllegalStateException("HOME 未請求安全返還不可取得 pins");
        if (space.leases.values().stream().anyMatch(lease -> !leaseReady(lease.bounds()))) return Optional.empty();
        var result=new LinkedHashSet<UUID>();
        for (var lease : space.leases.values()) for (var entity : pins(space,lease.bounds())) result.add(entity.getUuid());
        return Optional.of(List.copyOf(result));
    }

    /**
     * HOME Space 的故障：未選定的 ARMING／SUPERPOSITION 在該 SID 的 operation guard 內以 checked restore CAS 轉 RETURNING（返還由 recovery 進行，只回 B）；
     * 同 SID 已有進行中的操作或寫不出時保留，由 gateway 依 {@link #homeFailed} 重試。ERROR 對同一個 space、同一個原因（{@link FailureText#dedupeKey}）只記一次
     * （T5-4 fix1，品質 I-2：收尾分支每 tick 丟出時不再每 tick 一則）。
     */
    private void failHome(Space space,Exception failure) {
        space.selectable=Map.of(); space.failed=true;
        try {
            if (journal.allFlushedSessions().get(space.id) instanceof HomeSessionRecord record && !record.selected()
                    && (record.state()==SessionState.ARMING || record.state()==SessionState.SUPERPOSITION) && record.equals(journal.allSessions().get(space.id))
                    && !operationInProgress(space.id)) {
                var next=record.withState(SessionState.RETURNING);
                var result=exclusiveOperation(space.id,() -> journal.commitHomeRestore(server,record,next));
                if (!result.committed()) failure.addSuppressed(result.failure().orElseGet(() -> new IllegalStateException(result.status().name())));
            }
        } catch (RuntimeException persistence) { failure.addSuppressed(persistence); }
        var key=FailureText.dedupeKey(failure);
        if (key.equals(space.homeFailureLogged)) return;
        space.homeFailureLogged=key;
        org.slf4j.LoggerFactory.getLogger("quantumchamber").error("HOME 走廊保留租約等待安全返回 B：{}",space.id,failure);
    }

    // ---- M7 HOME（T5-3）：換頁（remap／頁面伸展）。legacy 的 remap 方法只在開頭加 HOME 分派；以下比照 legacy，durable 核對換成 HOME 列、租約以 checked roll-forward 寫入，
    // 容量拒絕是可重試的 pending（spec §5.1），其他失敗只回 B。新實例以 reservation 時的幾何模式建造（Space.queueBuilds）。 ----

    /** HOME 頁面移動的一般故障（正式 reposition 呼叫）：交 HOME 的故障路徑（未選定的 ARMING／SUPERPOSITION checked 轉 RETURNING，只回 B）。已標記故障的 space 不重複記錄。 */
    public void failHome(UUID sessionUuid,Exception cause) {
        var space=space(sessionUuid);
        if (!space.home) throw new IllegalArgumentException("不是 HOME 走廊");
        if (space.operations!=0) throw new IllegalStateException("HOME 走廊的操作 guard 尚未釋放");
        if (!space.failed) failHome(space,cause);
    }

    /** checked 未選定的 SUPERPOSITION、current 與 flushed 一致、沒有未確認的 roll-forward：才可以換頁、提交或退休租約。 */
    private boolean homeRemappable(Space space,HomeSessionRecord record) {
        return record.state()==SessionState.SUPERPOSITION && !record.selected()
                && record.equals(journal.allSessions().get(space.id)) && !journal.rollForwardPending(space.id);
    }

    /** current 或 flushed 的列已選定（HOME 門或一般門）。 */
    private boolean rowSelected(Space space) {
        return java.util.stream.Stream.of(journal.allFlushedSessions().get(space.id),journal.allSessions().get(space.id))
                .anyMatch(row -> row instanceof HomeSessionRecord home && home.selected());
    }

    private void requireHomeBuff(Space space) {
        if (!homeCohortHasBuff(space.id)) throw new IllegalStateException("HOME 凍結 cohort 的目前 Buff 失效，禁止繼續頁面移動或發布");
    }

    /**
     * HOME 的 remap 準備（比照 {@link #prepareRemap}）：保留新實例的 slot 之後，以 checked roll-forward 寫入新舊租約的聯集（未選定 HOME 的完成預留已含 64 slot 上界）。
     * <ul>
     * <li>寫入前就被拒（{@code REJECTED}）：本次額外租約還沒寫入 journal、建幾何或取票，完整撤回（slot、保護範圍、pending 與 instance epoch），舊 mapping、原 SID、未變的
     *     Selection 與 CLOSE 空間都保留。拒絕原因含 {@link CapacityExceeded} 時原樣丟出，交呼叫端留 pending、之後重試；其他拒絕交 HOME 故障路徑。</li>
     * <li>寫出未確認（{@code ROLL_FORWARD_PENDING}）或確認之後才失敗：current 已帶著聯集，額外 slot 留著（之後任何寫出都會帶出它），補取全部租約的票讓返還找得到 pin，
     *     再交 HOME 故障路徑。寫出未確認另記下本 tick（{@link #homeRollForwardLeftPending}），recovery 記 journal 退避、同一個 tick 不重寫（品質 M-7）。</li>
     * </ul>
     */
    private PreparedMappings prepareHomeRemap(Space space,long expectedCurrentEpoch,Set<Long> occupiedPages) {
        if (space.current.epoch()!=expectedCurrentEpoch || expectedCurrentEpoch==0 || space.pending!=null || space.releasing
                || space.failed || space.operations!=0) throw new IllegalStateException("HOME remap epoch／操作狀態不符");
        var record=homeDurable(space);
        if (!homeRemappable(space,record)) throw new IllegalStateException("只有 checked 未選定的 SUPERPOSITION HOME 走廊可以 remap");
        requireHomeBuff(space);
        var oldSlots=Set.copyOf(space.leases.keySet());
        var oldPending=space.pending;
        var oldPages=space.pendingPages;
        long oldInstanceEpoch=space.instanceEpoch;
        RuntimeException failed;
        space.operations++;
        try {
            requirePageCapacity(space,occupiedPages); requirePinCapacity(space);
            var prepared=reserve(space,expectedCurrentEpoch,occupiedPages);
            var next=record.withLeases(List.copyOf(space.leases.values()));
            var result=journal.commitHomeRollForward(server,record,next);
            if (result.status()==SessionRecoveryState.CommitResult.Status.ROLL_FORWARD_PENDING) homeRollForwardPendingTick=server.getTicks();
            if (!result.committed()) {
                var cause=result.failure().orElse(null);
                if (result.status()==SessionRecoveryState.CommitResult.Status.REJECTED) {
                    withdrawRemap(space,oldSlots,oldPending,oldPages,oldInstanceEpoch);
                    var capacity=capacityExceeded(cause);
                    if (capacity!=null) throw capacity;
                }
                throw new IllegalStateException("HOME remap 的租約聯集尚未 checked："+result.status(),cause);
            }
            space.selectable=Map.of();
            homeDurable(space); acquireTickets(space); enqueue(space); return prepared;
        } catch (RuntimeException failure) {
            // T5-4 Step 0（T5-3 品質 M-1）：比照 legacy prepareRemap，只有已撤回本次額外資源（pending 與 slot 都回到呼叫前）的容量拒絕才留 pending；
            // 其他位置丟出的 CapacityExceeded（目前不可觸發）改走一般故障路徑，並包成非容量例外，呼叫端不會把它當成可重試的 pending。
            if (failure instanceof CapacityExceeded retry && space.pending==oldPending && space.leases.keySet().equals(oldSlots)) throw retry;
            // 1.4.0 W1：同 legacy prepareRemap，配不到空間時完整撤回並原樣丟出（還沒有 roll-forward 寫入），不回 B。
            if (failure instanceof CorridorSpaceFull) { withdrawRemap(space,oldSlots,oldPending,oldPages,oldInstanceEpoch); throw failure; }
            if (failure instanceof CapacityExceeded unwithdrawn) failure=new IllegalStateException("HOME remap 的容量拒絕發生在撤回之外，交故障路徑",unwithdrawn);
            settleFailedRemap(space,oldSlots,oldPending,oldPages,oldInstanceEpoch,failure);
            failed=failure;
        } finally { space.operations--; }
        fail(space,failed);
        throw failed;
    }

    /**
     * remap 準備失敗的收尾（legacy 與 HOME 共用；legacy 是 1.3.3 S5）。journal 的 current 已帶著本次新保留的租約時，寫出的結果不明（磁碟可能已是新內容），不能撤回：
     * 留著新租約、補取全部租約的票，讓返還找得到 pin、{@link #release} 能把它們一起清掉；之後任何寫出都會帶出同一組租約。沒有帶時完整撤回。
     */
    private void settleFailedRemap(Space space,Set<Integer> oldSlots,PreparedMappings oldPending,Set<Long> oldPages,long oldInstanceEpoch,RuntimeException failure) {
        if (journalHoldsNewLeases(space,oldSlots)) {
            try { acquireTickets(space); } catch (RuntimeException tickets) { failure.addSuppressed(tickets); }
        } else withdrawRemap(space,oldSlots,oldPending,oldPages,oldInstanceEpoch);
    }

    /** 撤回 remap 尚未寫入 journal 的額外租約（slot、保護範圍、pending 與 instance epoch；legacy 與 HOME 共用）。 */
    private void withdrawRemap(Space space,Set<Integer> oldSlots,PreparedMappings oldPending,Set<Long> oldPages,long oldInstanceEpoch) {
        for (int slot : List.copyOf(space.leases.keySet())) if (!oldSlots.contains(slot)) {
            space.leases.remove(slot); allocator.release(slot); protectedLeases.remove(slot);
        }
        space.pending=oldPending; space.pendingPages=oldPages; space.instanceEpoch=oldInstanceEpoch;
    }

    /** journal 的 current 是否已帶著本次新保留的租約（寫出未確認，或確認之後才失敗）。 */
    private boolean journalHoldsNewLeases(Space space,Set<Integer> oldSlots) {
        try {
            var current=journal.allSessions().get(space.id);
            return current!=null && current.spaceLeases().stream().anyMatch(lease -> !oldSlots.contains(lease.slotId()));
        } catch (RuntimeException unreadable) { return true; }
    }

    /** 失敗原因（含 cause 鏈）裡的 {@link CapacityExceeded}；沒有時為 null。 */
    private static CapacityExceeded capacityExceeded(Throwable failure) {
        var seen=Collections.newSetFromMap(new IdentityHashMap<Throwable,Boolean>());
        for (Throwable cause=failure; cause!=null && seen.add(cause); cause=cause.getCause())
            if (cause instanceof CapacityExceeded capacity) return capacity;
        return null;
    }

    /** HOME 換頁的新實例已建好、租約實體就緒，而且 checked 列仍是未選定的 SUPERPOSITION（比照 {@link #ready(PreparedMappings)}）。 */
    private boolean homeRemapReady(Space space,PreparedMappings prepared) {
        if (prepared.baseEpoch()==0 || !space.queued || space.failed || space.releasing || space.operations!=0 || !space.builds.isEmpty()) return false;
        return homeRemappable(space,homeDurable(space)) && prepared.target().instances().stream().allMatch(view -> leaseReady(view.bounds()));
    }

    private Optional<Map<UUID,MappingRef>> homeCurrentEntityOwners(Space space) {
        homeDurable(space);
        if (space.current.instances().isEmpty() || space.current.instances().stream().anyMatch(view -> !leaseReady(view.bounds())))
            return Optional.empty();
        requirePinCapacity(space); var owners=new LinkedHashMap<UUID,MappingRef>();
        for (var view : space.current.instances()) for (var entity : pins(space,view.bounds())) {
            if (!contains(box(view.bounds()),entity.getBoundingBox()) || owners.put(entity.getUuid(),view.ref())!=null)
                throw new IllegalStateException("HOME entity 沒有唯一完整 current bbox owner");
        }
        return Optional.of(Map.copyOf(owners));
    }

    private Map<UUID,MappingRef> homeAffectedEntityOwners(Space space,PreparedMappings prepared) {
        homeDurable(space);
        if (!homeRemapReady(space,prepared) || changedSources(space).stream().anyMatch(view -> !leaseReady(view.bounds())))
            throw new IllegalStateException("HOME affected owners 尚未實體就緒");
        requirePinCapacity(space); return affectedOwners(space);
    }

    /** 比照 {@link #beginRemap}：durable 核對換成未選定的 HOME 列，Buff 核對換成 {@link #homeCohortHasBuff}。 */
    private RemapBatch beginHomeRemap(Space space,PreparedMappings prepared,Map<UUID,MappingRef> affectedEntityOwners) {
        if (prepared.baseEpoch()==0 || !homeRemapReady(space,prepared) || space.batch!=null || space.operations!=0) throw new IllegalStateException("HOME remap 尚未就緒");
        requireHomeBuff(space);
        requirePinCapacity(space);
        var owners=affectedOwners(space);
        if (!owners.equals(affectedEntityOwners)) throw new IllegalArgumentException("affected entity 清單不等於最新完整 live pins");
        for (var target : changedTargets(space)) if (!pins(space,target.bounds()).isEmpty()) throw new IllegalStateException("新 target 已出現額外 pin");
        if (changedSources(space).stream().anyMatch(view -> !leaseReady(view.bounds()))) throw new IllegalStateException("source 實體載入尚未確認");
        var moves=new ArrayList<EntityMove>();
        for (var owner : owners.entrySet()) {
            var entity=world.getEntity(owner.getKey());
            if (entity==null) throw new IllegalStateException("live entity 已消失");
            var before=pose(entity); var logical=toLogical(owner.getValue(),before);
            var target=select(prepared.target(),logical.logicalZ()); var after=toPhysical(target.ref(),logical);
            if (!contains(box(target.bounds()),entity.getBoundingBox().offset(after.position().subtract(before.position())))) {
                throw new IllegalStateException("entity 完整 bbox 無法放入 target");
            }
            moves.add(new EntityMove(entity.getUuid(),owner.getValue(),target.ref(),logical,before,after));
        }
        space.batchTick=server.getTicks();
        space.batch=new RemapBatch(UUID.randomUUID(),prepared,moves);
        return space.batch;
    }

    /** 比照 {@link #commitRemap}：全群已在新實例的 actual target 才切換 current，舊實例交退休。 */
    private RetiredMappings commitHomeRemap(Space space,RemapBatch batch) {
        if (space.batch!=batch || space.batchTick!=server.getTicks()) throw new IllegalArgumentException("過期或偽造 HOME remap batch");
        if (space.failed || space.releasing || space.operations!=0 || !homeRemappable(space,homeDurable(space)))
            throw new IllegalStateException("HOME session 不再允許發布");
        requireHomeBuff(space);
        requirePinCapacity(space);
        var expected=batch.moves().stream().map(EntityMove::entityUuid).collect(java.util.stream.Collectors.toSet());
        if (!movingPins(space).equals(expected)) throw new IllegalStateException("begin 後出現新的 pin 或遺失 entity");
        for (var move : batch.moves()) {
            var entity=world.getEntity(move.entityUuid());
            if (entity==null || entity.getWorld()!=world || !samePose(pose(entity),move.after())
                    || !contains(box(view(move.target()).bounds()),entity.getBoundingBox())) {
                throw new IllegalStateException("全群 actual target 尚未確認；保留唯一 batch 與兩邊租約");
            }
        }
        var previous=changedSources(space);
        previous.forEach(view -> space.retiredViews.put(view.ref(),view));
        var retired=retiredToken(space,previous.stream().map(MappingView::ref).toList());
        space.current=space.pending.target(); space.currentPages=space.pendingPages;
        space.pending=null; space.pendingPages=Set.of(); space.queued=false; space.batch=null;
        return retired;
    }

    /** 比照 {@link #cancelPrepared} 的 remap 分支（HOME 初始 reservation 只經 {@link #abandonHomeReservation} 放棄）。 */
    private RetiredMappings cancelHomePrepared(Space space,PreparedMappings prepared) {
        if (space.operations!=0) throw new IllegalStateException("HOME 空間操作中，不可取消 mapping");
        if (prepared.baseEpoch()==0) throw new IllegalStateException("HOME 初始 reservation 只經 abandonHomeReservation 放棄");
        var record=homeDurable(space);
        if (record.state()!=SessionState.SUPERPOSITION || record.selected())
            throw new IllegalStateException("RETURNING 或已選定的 HOME 不可當作普通 remap 取消");
        if (space.batch!=null) {
            for (var move : space.batch.moves()) {
                var entity=world.getEntity(move.entityUuid());
                if (entity==null || entity.getWorld()!=world || !samePose(pose(entity),move.before())) {
                    throw new IllegalStateException("部分移動尚未安全 rollback，保留兩邊 owner");
                }
            }
        }
        for (var target : changedTargets(space)) if (!pins(space,target.bounds()).isEmpty()) throw new IllegalStateException("target 仍有 pin");
        var changed=changedTargets(space);
        changed.forEach(view -> space.retiredViews.put(view.ref(),view));
        var token=retiredToken(space,changed.stream().map(MappingView::ref).toList());
        space.pending=null; space.pendingPages=Set.of(); space.queued=false; space.batch=null; space.builds.clear();
        return token;
    }

    /**
     * HOME 換頁退休的舊租約（比照 {@link #tickRetirement}）：清空之後以 checked roll-forward 從 HOME 列移除該租約，確認之後才釋放票、slot 與保護範圍。
     * <p>寫出未確認（{@code ROLL_FORWARD_PENDING}，T5-3 fix2 品質 I-1，controller 採甲「寫出未確認即回 B」）：比照 legacy 的「舊租約移除尚未 durable」，保留 slot、
     * 丟出「HOME 舊租約移除的寫出未確認」交 HOME 故障路徑（{@link #tick} 的 {@code fail} → {@link #failHome(Space,Exception)}，只回 B）。current 已不含該 slot，
     * 所以這裡不另寫：記下本 tick（{@link #homeRollForwardLeftPending}，recovery 記 journal 退避、同一個 tick 不重寫，品質 M-7），之後由 journal 退避的重試、
     * HOME 返還的重試或任何其他寫出確認；checked RETURNING 也要等確認之後才寫得出。確認之後由 {@link #settleConfirmedHomeRetirement} 補做原生釋放。
     */
    private void tickHomeRetirement(Space space,int slot) {
        var lease=space.leases.get(slot);
        // T5-4 Step 0（T5-3 規格 M-2，spec §9.1）：同 SID 的 session operation guard 被占時不清除、不寫；清租約的 checked 寫入在 guard 內。
        if (lease==null || operationInProgress(space.id) || !leaseReady(lease.bounds()) || !pins(space,lease.bounds()).isEmpty()) return;
        var record=homeDurable(space);
        if (!homeRemappable(space,record)) return;
        if (!clear(space,slot,lease.bounds())) return;
        var remaining=space.leases.values().stream().filter(other -> other.slotId()!=slot).toList();
        if (remaining.isEmpty()) throw new IllegalStateException("最後租約必須經 release 收尾");
        var next=record.withLeases(remaining);
        var result=exclusiveOperation(space.id,() -> journal.commitHomeRollForward(server,record,next));
        if (result.status()==SessionRecoveryState.CommitResult.Status.ROLL_FORWARD_PENDING) {
            homeRollForwardPendingTick=server.getTicks();
            throw new IllegalStateException("HOME 舊租約移除的寫出未確認（ROLL_FORWARD_PENDING），保留舊 slot 並返回 B：slot="+slot,result.failure().orElse(null));
        }
        if (!result.committed()) throw new IllegalStateException("HOME 舊租約移除尚未 checked："+result.status(),result.failure().orElse(null));
        releaseRetiredHomeSlot(space,slot);
    }

    /**
     * 換頁退休的租約移除寫出未確認、已交 HOME 故障路徑（回 B）之後，由 journal 退避的重試、HOME 返還的重試或任何其他寫出確認時：checked 列已沒有該 slot，補做原生釋放
     * （票、slot 與保護範圍），讓 Space 與 checked 列一致。沒有這一步時 {@link #homeDurable} 永久不符，返還的 pins、收尾每 tick 丟例外，艙永久 BUSY。
     * 在 {@link #tickHome} 開頭、故障與收尾分支之前執行；只處理已清空、仍在退休中、checked 與 current 一致而且已不含該 slot 的租約。
     */
    private void settleConfirmedHomeRetirement(Space space) {
        if (!space.home || space.retiring.isEmpty() || space.operations!=0) return;
        if (!(journal.allFlushedSessions().get(space.id) instanceof HomeSessionRecord checked) || !checked.equals(journal.allSessions().get(space.id))) return;
        for (int slot : List.copyOf(space.retiring))
            if (space.cleared.contains(slot) && space.leases.containsKey(slot) && checked.spaceLeases().stream().noneMatch(lease -> lease.slotId()==slot))
                releaseRetiredHomeSlot(space,slot);
    }

    private void releaseRetiredHomeSlot(Space space,int slot) {
        releaseTickets(space,slot); space.leases.remove(slot); allocator.release(slot); protectedLeases.remove(slot);
        space.retiring.remove(slot); space.cleared.remove(slot);
        space.retiredViews.entrySet().removeIf(entry -> entry.getKey().slotId()==slot);
        space.retireTokens.values().removeIf(token -> token.instances().stream().noneMatch(space.retiredViews::containsKey));
    }

    // ---- M7 HOME（T5-4）：唯一 HOME 選擇的走廊側查詢，與選定之後（MEASURED／COLLAPSING）的保留式清理。legacy 方法本體不動。 ----

    /**
     * HOME 門格的定位（spec §4.2）：{@code pos} 落在某個 HOME Space 任一實例（current、pending target、退休中）的 HOME 門格上就回傳；不是 HOME 門格回 empty。
     * {@code current} 只在門所在實例屬於 current mapping、25 格完整時為真；退休中舊實例的同一個 DoorKey 的門為假（T5-3 規格 M-5，選門只認 current mapping 與 epoch）。
     */
    public Optional<HomeDoorHit> homeDoorAt(ServerWorld target, BlockPos pos) {
        requireThread();
        if (target!=world || target.getServer()!=server) return Optional.empty();
        for (var space : spaces.values()) {
            if (!space.home) continue;
            var key=HomeDoorLayout.key(space.id);
            var known=new ArrayList<>(space.current.instances());
            if (space.pending!=null) known.addAll(space.pending.target().instances());
            known.addAll(space.retiredViews.values());
            for (var mapping : known) {
                if (!mapping.bounds().contains(pos) || !homeDoorCells(mapping).contains(pos)) continue;
                boolean current=space.current.instances().contains(mapping) && completeDoor(space,mapping,key);
                return Optional.of(new HomeDoorHit(space.id,key,mapping.ref(),space.current.epoch(),current));
            }
        }
        // M7 T5-5（設計稿 4.1，M-4）：開服重建的 space 沒有 MappingView，算不出 homeDoorCells；租約內帶 home_marker 的 bulkhead 就是同一組 HOME 門格，
        // 回 current=false 的定位，由選門受理立即 FAIL 並消耗互動，不落到候選門或一般艙門。走廊入口的門格沒有 marker，維持原本的流程。
        for (var space : spaces.values()) {
            if (!space.home || space.pending!=null || !space.current.instances().isEmpty()) continue;
            for (var lease : space.leases.values()) {
                if (!lease.bounds().contains(pos)) continue;
                var state=world.getBlockState(pos);
                if (!state.isOf(dev.quantumchamber.registry.ModBlocks.QUANTUM_BULKHEAD) || !state.get(QuantumBulkheadBlock.HOME_MARKER)) continue;
                return Optional.of(new HomeDoorHit(space.id,HomeDoorLayout.key(space.id),new MappingRef(space.id,0,lease.slotId()),space.current.epoch(),false));
            }
        }
        return Optional.empty();
    }

    /** 這個 HOME Space 在 current mapping 上的 HOME 門（25 格完整）；沒有時為 empty。 */
    public Optional<HomeDoorHit> currentHomeDoor(UUID sessionUuid) {
        var space=space(sessionUuid);
        if (!space.home) return Optional.empty();
        var key=HomeDoorLayout.key(space.id);
        return space.current.instances().stream().filter(mapping -> completeDoor(space,mapping,key)).findFirst()
                .map(mapping -> new HomeDoorHit(space.id,key,mapping.ref(),space.current.epoch(),true));
    }

    /** current 實例 {@code owner} 上 HOME 門的 25 格（不在 current 時為空集合）。 */
    public Set<BlockPos> homeDoorCells(UUID sessionUuid, MappingRef owner) {
        var space=space(sessionUuid);
        return space.current.instances().stream().filter(mapping -> mapping.ref().equals(owner)).findFirst().map(this::homeDoorCells).orElse(Set.of());
    }

    private Set<BlockPos> homeDoorCells(MappingView mapping) {
        var key=HomeDoorLayout.key(mapping.ref().sessionUuid());
        long start=Math.multiplyExact(key.logicalStationIndex(),8);
        if (start+1<mapping.aliasStartBlock() || start+5>=mapping.aliasEndBlock()) return Set.of();
        int x=key.wallSide()==DoorKey.DoorWallSide.NEGATIVE_LATERAL ? 0 : 6;
        var cells=new HashSet<BlockPos>();
        for (int z=1;z<=5;z++) for (int y=1;y<=5;y++)
            cells.add(CorridorGeometry.block(CorridorGeometry.frame(mapping),x,y,Math.toIntExact(start+z-mapping.logicalAnchorBlock())).toImmutable());
        return cells;
    }

    /**
     * 選門的走廊側前置（spec §4.2；使用者 2026-11-25「新走廊建造中不受理（建議）」）：HOME Space 沒有新實例在建造或搬移（pending、batch 都是 null）、未故障、未收尾，
     * current 實例的租約都已實體就緒。退休中的舊實例不擋（選門只認 current 的門）。
     */
    public boolean homeSelectable(UUID sessionUuid) {
        var space=space(sessionUuid);
        return space.home && !space.failed && !space.releasing && !space.homeMeasuredReleasing && space.pending==null && space.batch==null
                && !space.current.instances().isEmpty() && space.current.instances().stream().allMatch(view -> leaseReady(view.bounds()));
    }

    /** 玩家 bbox 完整所在的唯一 current 實例；不在任何實例或不只一個時為 empty。 */
    public Optional<MappingRef> homePlayerOwner(UUID sessionUuid, ServerPlayerEntity player) {
        var space=space(sessionUuid);
        var owners=space.current.instances().stream().filter(view -> contains(box(view.bounds()),player.getBoundingBox())).map(MappingView::ref).toList();
        return owners.size()==1 ? Optional.of(owners.getFirst()) : Optional.empty();
    }

    /**
     * HOME 列是否在返還引擎的範圍（C12）：未選定的 RETURNING，或選定之後的 MEASURED／COLLAPSING。
     * <p>T5-4 fix1（品質 M-10）：與 {@code SessionRecoveryManager.homeReturning} 刻意不同——那裡的 Selected 另要求租約非空（DORMANT 不凍結、不占玩家、不再返還）；
     * 這裡只給走廊 space 的操作（pins、保留式清理的前置）用，呼叫時一定已有 space 與 durable 核對，租約是否為空由各呼叫端自己核（{@code releaseHomeMeasured}、
     * {@code tickHomeMeasuredRelease} 都另要求非空）。
     */
    private static boolean homeReturnable(HomeSessionRecord record) {
        return record.selected() ? record.state()==SessionState.MEASURED || record.state()==SessionState.COLLAPSING
                : record.state()==SessionState.RETURNING;
    }

    /** 已選定（HOME 門或一般門）、全員已返回 B：開始保留式清理（比照 {@link #releaseMeasured}）；收尾在 {@link #tickHomeMeasuredRelease}。已開始時不做事。 */
    public void releaseHomeMeasured(UUID sessionUuid) {
        var space=space(sessionUuid);
        if (!space.home) throw new IllegalArgumentException("不是 HOME 走廊");
        if (space.homeMeasuredReleasing) return;
        var record=homeDurable(space);
        if (!record.selected() || !homeReturnable(record) || record.spaceLeases().isEmpty()
                || record.participants().stream().anyMatch(person -> !person.returned()))
            throw new IllegalStateException("HOME 保留式清理前必須 checked 選定、全員已返回 B、租約仍在");
        acquireTickets(space);
        space.selectable=Map.of(); space.homeMeasuredReleasing=true; space.builds.clear(); space.overlay.clear();
    }

    /** 已選定（HOME 門或一般門）的保留式清理已完成：checked 列已沒有租約，走廊 space 已釋放（DORMANT 或 COLLAPSING 已清理）。 */
    public boolean homeMeasuredReleaseComplete(UUID sessionUuid) {
        requireThread();
        return !spaces.containsKey(sessionUuid) && journal.allFlushedSessions().get(sessionUuid) instanceof HomeSessionRecord row
                && row.selected() && row.spaceLeases().isEmpty() && row.equals(journal.allSessions().get(sessionUuid));
    }

    /**
     * 已選定（HOME 門或一般門）的保留式清理（spec §8 :207、§9.1；比照 {@link #tickMeasuredRelease} 與 {@link #tickHomeRelease}）：全員已返回 B → 清空全部租約的幾何（含退休中的舊實例）→
     * guard 內 HOME 原生 checkpoint（B frame＋走廊 leases，A 不入列）與 checked roll-forward 把 SpaceLeases 清成空（列保留：MEASURED 成 DORMANT）→ 釋放票、slot 與保護範圍。
     * checkpoint 或寫入失敗時保留列、space 與占用，依 per-space 退避重做；寫出未確認時記本 tick（journal 退避），確認之後由 {@link #settleConfirmedHomeMeasuredRelease} 釋放。
     */
    private void tickHomeMeasuredRelease(Space space) {
        if (!journal.recoveryWritesSafe()) return;
        var row=homeDurable(space);
        if (!row.selected() || !homeReturnable(row) || row.spaceLeases().isEmpty()
                || row.participants().stream().anyMatch(person -> !person.returned())
                || !row.equals(journal.allSessions().get(space.id)) || journal.rollForwardPending(space.id)) return;
        if (operationInProgress(space.id) || space.leases.values().stream().anyMatch(lease -> !leaseReady(lease.bounds()) || !pins(space,lease.bounds()).isEmpty())) return;
        if (space.homeCheckpointFailedFor!=null) {
            if (!space.homeCheckpointFailedFor.equals(row)) { resetCheckpointBackoff(space); space.homeCheckpointFailedFor=null; }
            else if (server.getTicks()<space.checkpointRetryTick) return;
        }
        if (!MeasuredWorldSaveCheckpoint.entryLive(server,row)) return;
        if (!MeasuredWorldSaveCheckpoint.ready(server,row)) return;
        for (var lease : space.leases.values()) if (!clear(space,lease.slotId(),lease.bounds())) return;
        for (var lease : space.leases.values()) {
            var box=lease.bounds();
            for (var pos : BlockPos.iterate(box.getMinX(),box.getMinY(),box.getMinZ(),box.getMaxX(),box.getMaxY(),box.getMaxZ()))
                if (!world.getBlockState(pos).isAir()) throw new IllegalStateException("HOME 選定之後的走廊幾何仍未清空");
        }
        var next=row.withLeases(List.of());
        var result=exclusiveOperation(space.id,() -> {
            try { MeasuredWorldSaveCheckpoint.save(server,row); }
            catch (RuntimeException failure) {
                scheduleHomeReleaseRetry(space,row,"HOME 選定之後的保留式清理，原生 checkpoint 失敗，保留選擇、走廊與占用，退避後重做",failure);
                return null;
            }
            return journal.commitHomeRollForward(server,row,next);
        });
        if (result==null) return;
        if (result.status()==SessionRecoveryState.CommitResult.Status.ROLL_FORWARD_PENDING) {
            // T5-4 fix1（品質 I-2）：記下已送出的清 lease，供 settle 判斷「確認之後同一個 tick 已由回程終局 owner 結案移除」。
            space.homeMeasuredClearSent=next;
            homeRollForwardPendingTick=server.getTicks(); return;
        }
        if (!result.committed()) {
            scheduleHomeReleaseRetry(space,row,"HOME 選定之後的清 lease 尚未 checked（"+result.status()+"），保留選擇與占用，退避後重做",
                    result.failure().orElseGet(() -> new IllegalStateException(result.status().name())));
            return;
        }
        releaseHomeMeasuredSpace(space,row.state(),false);
    }

    /**
     * 已選定（HOME 門或一般門）的清 lease 寫出未確認、之後被其他寫出確認：checked 列已沒有租約，補做原生釋放。回傳是否已釋放（space 已移除）。
     * <p>T5-4 fix1（品質 I-2）：確認寫出的重試（SSM 的 recovery）與回程終局 owner（{@code HomeRootFence}／{@code HomeClosure}）都排在走廊之後；cleaned＋stop 時同一個
     * tick 內就能結案並 checked 移除列。這時清 lease 已送出（{@code homeMeasuredClearSent}），而 current、flushed、pending 都已沒有這個 SID、也不在隔離：<b>已選定的</b> HOME 列只經
     * {@code terminateHome}，或 M8 T12 起「留在這裡」的列經 {@code finishHomeSource}，checked 移除才會從三份都消失；兩者都要求 current＝flushed、沒有未確認的 roll-forward（後者另要求
     * 租約已清），所以清 lease 一定已確認、走廊幾何已清空並 checkpoint（T5-5 S0-2：再新增選定列的移除路徑時，須重驗此前提）；
     * 沒有任何 durable 列再引用這些租約，補做原生釋放（票、slot、保護範圍）。之後 gateway 的 {@code removed} 分支釋放 HOME runtime 與 B 來源票。
     */
    private boolean settleConfirmedHomeMeasuredRelease(Space space) {
        if (!space.home || !space.homeMeasuredReleasing || space.operations!=0) return false;
        if (space.homeMeasuredClearSent!=null && !journal.allSessions().containsKey(space.id) && !journal.allFlushedSessions().containsKey(space.id)
                && !journal.pendingSessions().containsKey(space.id) && !journal.quarantinedSessions().contains(space.id) && !space.leases.isEmpty()) {
            releaseHomeMeasuredSpace(space,space.homeMeasuredClearSent.state(),true);
            return true;
        }
        if (!(journal.allFlushedSessions().get(space.id) instanceof HomeSessionRecord checked) || !checked.equals(journal.allSessions().get(space.id))
                || !checked.selected() || !checked.spaceLeases().isEmpty() || space.leases.isEmpty()) return false;
        releaseHomeMeasuredSpace(space,checked.state(),false);
        return true;
    }

    private void releaseHomeMeasuredSpace(Space space,SessionState state,boolean rowRemoved) {
        for (int slot : space.leases.keySet()) { releaseTickets(space,slot); allocator.release(slot); protectedLeases.remove(slot); }
        spaces.remove(space.id);
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        if (rowRemoved) logger.info("HOME 選定之後的清 lease 寫出確認之後，列已 checked 移除（回程終局 owner 的結案，或「留在這裡」的收尾）；補做走廊的原生釋放（票、slot、保護範圍）：session={} state={}",
                space.id,state);
        else logger.info("HOME 選定之後的保留式清理完成：全員已返回 B、走廊清除、原生 checkpoint 與清 lease 都已 checked，選擇保留：session={} state={}",space.id,state);
    }

    private boolean cohortHasBuff(List<SessionRecoveryRecord.Participant> people) {
        for (var person : people) {
            var player=server.getPlayerManager().getPlayer(person.playerUuid());
            if (player==null || player.getServer()!=server || player.getServerWorld()!=world || world.getEntity(person.playerUuid())!=player
                    || !player.isAlive() || player.isRemoved() || player.isSpectator() || !player.hasStatusEffect(ModEffects.QUANTUM_STATE)) return false;
        }
        return true;
    }

    private void requireThread() {
        if (server==null || !server.isOnThread() || active!=this || server.getWorld(SuperpositionWorld.KEY)!=world) {
            throw new IllegalStateException("走廊操作必須在唯一 authority 的 server thread");
        }
    }
    private Space space(UUID id) {
        requireThread(); var value=spaces.get(id);
        if (value==null) throw new IllegalArgumentException("未知 session");
        return value;
    }
    private Space pending(PreparedMappings prepared) {
        Objects.requireNonNull(prepared);
        var space=space(prepared.sessionUuid());
        if (space.pending!=prepared || space.current.epoch()!=prepared.baseEpoch()) throw new IllegalArgumentException("偽造或過期 prepared token");
        return space;
    }
    private SessionRecoveryRecord durable(Space space) {
        journal.requireHealthy();
        var record=journal.flushedRecords().get(space.id);
        // 比較 Space 的不可變來源與語意；狀態、returned 與 lease 進度不構成來源身分。
        if (record==null || !space.id.equals(record.sessionUuid()) || !space.origin.equals(record.origin()) || space.semantics!=record.semantics()
                || !SessionRecoveryRecord.sameParticipantSources(space.source,record.participants())
                || space.authority!=null && !sameLineage(space.authority,record)
                || !leasesEqual(record.spaceLeases(),space.leases.values())) throw new IllegalStateException("durable lease／來源權威不符");
        space.authority=record;
        return record;
    }
    /**
     * 快取的 {@code space.authority}（上一次觀察到的 flushed）與最新 flushed 是否屬於同一條合法的寫入序列。
     * <p>先照舊以單步 {@link SessionRecoveryRecord#sameAuthority} 判定；M4 狀態之間它本來就可遞移，守門不變。
     * <p>塌縮狀態的邊是單步關係、不具遞移性（F2a R1）：快取與最新 flushed 之間若隔了不只一次 checked 寫入（例如 MEASURED→COLLAPSING 提交之後
     * 又寫了返還進度），sameAuthority 會把合法的序列誤判為違規。每一次寫入的單步狀態邊已由 journal 的 put（current、flushed 與 history 三者）
     * 把關，所以只放寬這一種情況：最新 flushed 是 COLLAPSING（走廊 space 存在期間，只有它會跨越多次寫入），而快取是 SUPERPOSITION（選門時
     * 的觀察）、MEASURED 或 COLLAPSING。這時只比對跨越任意多次合法寫入都仍成立的不變量：candidate context 不變、ledger 只增不減；快取已保留
     * 收據時，ledger、selection 與效果政策不變、returned 只增不減；快取已是 COLLAPSING 時，CollapseRevision、CommittedAtGameTime 與
     * Destination 不變。COLLAPSING 沒有 opened／expires、Crossed、RecoveryRequired 與 SealedReason（合法組合規定全部為空），所以不必重檢。
     * ARMING 不放寬：入場提交 SUPERPOSITION 時（{@code commitInitial}）與選門時都會經過這裡，快取到 MEASURED 之前至少是 SUPERPOSITION。
     * PASSAGE_READY 與 SEALED 都沒有 space，快取不可能是它們。來源身分、參與者來源與 lease 另由 {@link #durable} 對 Space 核對。
     */
    static boolean sameLineage(SessionRecoveryRecord cached,SessionRecoveryRecord record) {
        if(SessionRecoveryRecord.sameAuthority(cached,record)) return true;
        if(record.state()!=SessionState.COLLAPSING || cached.state()!=SessionState.SUPERPOSITION && cached.state()!=SessionState.MEASURED
                && cached.state()!=SessionState.COLLAPSING) return false;
        var from=cached.collapse(); var to=record.collapse();
        return cached.candidateContext().equals(record.candidateContext())
                && new HashSet<>(record.candidateLedger()).containsAll(cached.candidateLedger())
                && (!SessionRecoveryState.receiptRetained(cached.state()) || cached.candidateLedger().equals(record.candidateLedger())
                        && cached.candidateSelection().equals(record.candidateSelection())
                        && cached.restoreEntryEffectOnReturn()==record.restoreEntryEffectOnReturn()
                        && cached.participants().stream().filter(SessionRecoveryRecord.Participant::returned).allMatch(person -> record.participants()
                                .stream().anyMatch(other -> other.playerUuid().equals(person.playerUuid()) && other.returned())))
                && (!cached.state().collapseState() || from.revision()==to.revision()
                        && from.committedAtGameTime()==to.committedAtGameTime() && from.destination().equals(to.destination()));
    }
    private PreparedMappings reserve(Space space, long epoch, Set<Long> occupied) {
        var components=CorridorLayout.plan(occupied,576);
        var corridorFacing=space.semantics.corridorFacing(space.origin.facing());
        var views=new ArrayList<MappingView>();
        for (var component : components) {
            var retained=space.current.instances().stream().filter(view -> view.firstCorePage()==component.firstCorePage()
                    && view.lastCorePage()==component.lastCorePage() && view.aliasStartBlock()==component.aliasStartBlock()
                    && view.aliasEndBlock()==component.aliasEndBlock()).findFirst();
            if (retained.isPresent()) { views.add(retained.get()); continue; }
            long anchor=Math.multiplyExact(component.firstCorePage()+1,96);
            // 1.4.0 W1：首次入場（epoch 0）只能用到入場額度，留下備用量給換頁；換頁可以用到總額。
            // 世界邊界外的位置由配置器跳過（改用界內的下一個）；下面的 validateWorldBounds 保留當最後核對。
            var lease=allocator.reserve(CorridorGeometry.relativeBounds(component,anchor,corridorFacing),
                            epoch==0 ? SlotAllocator.ADMISSION_COVERAGE_CHUNKS : SlotAllocator.MAX_TICKET_COVERAGE_CHUNKS,this::withinWorld)
                    .orElseThrow(() -> spaceFull(space,components,corridorFacing));
            try { validateWorldBounds(lease.bounds()); }
            catch (RuntimeException failure) { allocator.release(lease.slotId()); throw failure; }
            var frame=new ChamberFrame(lease.origin(),corridorFacing);
            space.instanceEpoch=Math.incrementExact(space.instanceEpoch);
            var view=new MappingView(new MappingRef(space.id,space.instanceEpoch,lease.slotId()),component.firstCorePage(),component.lastCorePage(),
                    component.aliasStartBlock(),component.aliasEndBlock(),anchor,CorridorGeometry.block(frame,0,0,0),corridorFacing,lease.bounds());
            space.leases.put(lease.slotId(),new SessionRecoveryRecord.SpaceLease(lease.slotId(),lease.bounds()));
            protectedLeases.put(lease.slotId(),lease.bounds()); views.add(view);
        }
        space.pendingPages=Set.copyOf(occupied);
        space.pending=new PreparedMappings(UUID.randomUUID(),space.id,epoch,new MappingSet(epoch+1,views));
        return space.pending;
    }
    /**
     * 1.4.0 W1：{@code space} 這次要的新空間配不到。附上兩個判斷：別隊都靜止下來之後放不放得下（{@link CorridorSpaceFull#fitsWhenIdle}，等待序用），
     * 以及走廊完全沒有別人時放不放得下（{@link CorridorSpaceFull#fitsWhenEmpty}，出發被拒的提示用）。兩個都照正式配置的規則試排（含世界邊界），不改任何狀態。
     * 「靜止下來」只算確定很快會歸還的空間（{@link IdleLeaving}）；這一趟自己這次已經先拿到、馬上會被撤回的新空間也算。
     */
    private CorridorSpaceFull spaceFull(Space space,List<CorridorLayout.LayoutComponent> components,Direction corridorFacing) {
        var needed=new ArrayList<BlockBox>();
        for (var component : components) {
            if (space.current.instances().stream().anyMatch(view -> view.firstCorePage()==component.firstCorePage() && view.lastCorePage()==component.lastCorePage()
                    && view.aliasStartBlock()==component.aliasStartBlock() && view.aliasEndBlock()==component.aliasEndBlock())) continue;
            needed.add(CorridorGeometry.relativeBounds(component,Math.multiplyExact(component.firstCorePage()+1,96),corridorFacing));
        }
        var leaving=new HashSet<Integer>();
        for (var other : spaces.values()) {
            if (other==space) {
                var held=new HashSet<Integer>(); other.current.instances().forEach(view -> held.add(view.ref().slotId()));
                leaving.addAll(other.retiring);
                other.leases.keySet().forEach(slot -> { if(!held.contains(slot)) leaving.add(slot); });
                continue;
            }
            var sources=new ArrayList<Integer>();
            // 換頁還會繼續（那一趟的 flushed 列仍是 SUPERPOSITION）才算；已轉返還的隊（換頁服務直接寫 RETURNING、不一定設 failed）舊空間要等全員返還。
            if (other.pending!=null && other.pending.baseEpoch()!=0 && journal.allFlushedSessions().get(other.id) instanceof dev.quantumchamber.persistence.JournalSession row
                    && row.state()==SessionState.SUPERPOSITION) changedSources(other).forEach(view -> sources.add(view.ref().slotId()));
            IdleLeaving.add(leaving,other.retiring,other.leases.keySet(),other.releasing,other.failed,sources);
        }
        return new CorridorSpaceFull("局部實例／完整 AABB 容量不足",allocator.fitsWhenIdle(leaving,needed,this::withinWorld),
                SlotAllocator.fitsWhenEmpty(needed,this::withinWorld));
    }
    private void enqueue(Space space) {
        space.prepareTick=server.getTicks(); space.prepareNanos=System.nanoTime();
        space.queueBuilds();
        space.queued=true;
    }
    private void requirePageCapacity(Space replacement, Set<Long> pages) {
        int occupied=pages.size();
        for (var space : spaces.values()) if (space!=replacement) occupied+=Math.max(space.currentPages.size(),space.pendingPages.size());
        if (occupied>128) throw new IllegalStateException("全域 occupied page 容量不足");
    }
    private void checkInitialCohort(Space space, Set<UUID> cohort) {
        var box=ChamberGeometry.interiorBox(entrance(space.id));
        for (UUID id : cohort) {
            var player=server.getPlayerManager().getPlayer(id);
            if (player==null || player.getServerWorld()!=world || world.getEntity(id)!=player || !player.isAlive() || player.isRemoved()
                    || player.isSpectator() || !contains(box,player.getBoundingBox())
                    || player.hasStatusEffect(ModEffects.QUANTUM_STATE)!=(space.semantics==SessionSemantics.LATERAL_BUFF_MAINTAINED))
                throw new IllegalStateException("全cohort尚未完成真實入場與對應模式效果核對");
        }
        // 1.3.3 S9：入口艙裡不是這趟參與者的玩家（旁觀者或外人）不影響入場；全員就位已由上面逐人核對。
    }
    /** 同一份 Space／current／checked journal 與真玩家共同驗證；只供新模式維持資格。 */
    public boolean activeCohortHasBuff(UUID sessionUuid) {
        var space=space(sessionUuid);
        var record=durable(space); var current=journal.records().get(sessionUuid);
        if(space.semantics!=SessionSemantics.LATERAL_BUFF_MAINTAINED || space.failed || space.releasing
                || record.state()!=SessionState.SUPERPOSITION && record.state()!=SessionState.MEASURED
                || current==null || !current.equals(record)) return false;
        return cohortHasBuff(record);
    }
    private boolean cohortHasBuff(SessionRecoveryRecord record) {
        for(var person : record.participants()) {
            var player=server.getPlayerManager().getPlayer(person.playerUuid());
            if(player==null || player.getServer()!=server || player.getServerWorld()!=world || world.getEntity(person.playerUuid())!=player
                    || !player.isAlive() || player.isRemoved() || player.isSpectator() || !player.hasStatusEffect(ModEffects.QUANTUM_STATE)) return false;
        }
        return true;
    }
    private void requireActiveBuff(Space space) {
        if(space.semantics==SessionSemantics.LATERAL_BUFF_MAINTAINED && !activeCohortHasBuff(space.id))
            throw new IllegalStateException("新模式完整cohort的目前Buff失效，禁止繼續頁面移動或發布");
    }
    private void resetBudget() {
        if (budgetTick!=server.getTicks()) { budgetTick=server.getTicks(); writes=0; }
    }
    boolean write(BlockPos pos, BlockState state) {
        resetBudget();
        if (world.getBlockState(pos).equals(state)) return true;
        if (writes>=4096) throw new IllegalStateException("本 tick 方塊寫入預算已耗盡");
        writes++;
        boolean accepted=ChamberProtectionService.get().authorizedMutation(world,pos,() -> world.setBlockState(pos,state,3));
        if (!accepted || !world.getBlockState(pos).equals(state)) throw new IllegalStateException("授權幾何寫入失敗");
        return true;
    }
    private void tickRelease(Space space) {
        if(!journal.recoveryWritesSafe()) return;
        // 即使前次 checked remove 失敗，重試也先重驗完整凍結來源與所有返還進度。
        var record=durable(space);
        if (record.state()!=SessionState.RETURNING || record.participants().stream().anyMatch(person -> !person.returned())) return;
        if (space.finalizing==null && !journal.records().containsKey(space.id)) return;
        if (space.operations>0 || space.leases.values().stream().anyMatch(lease -> !leaseReady(lease.bounds()) || !pins(space,lease.bounds()).isEmpty())) return;
        for (var lease : space.leases.values()) {
            if (!clear(space,lease.slotId(),lease.bounds())) return;
        }
        if (space.finalizing==null && !hostSaved(space,record)) return;
        space.finalizing=record;
        // 失敗後保留自己的前一份 durable 證據；不能從 in-memory 缺失推測成功。
        journal.remove(space.id); journal.flush(server);
        if (journal.flushedRecords().containsKey(space.id)) throw new IllegalStateException("最後 journal 移除未確認");
        for (int slot : space.leases.keySet()) { releaseTickets(space,slot); allocator.release(slot); protectedLeases.remove(slot); }
        spaces.remove(space.id); completedReleases.add(space.id);
    }
    /** 1.3.3 S14：單人主機參與時，移除紀錄之前先存檔；未就緒或存檔失敗時保留紀錄與走廊，失敗照 checkpoint 的退避重試。專用伺服器一律直接通過。 */
    private boolean hostSaved(Space space,SessionRecoveryRecord record) {
        if (!HostReturnCheckpoint.required(server,record)) return true;
        if (space.checkpointFailedFor!=null && server.getTicks()<space.checkpointRetryTick || !HostReturnCheckpoint.ready(server,record)) return false;
        try { HostReturnCheckpoint.save(server,record); }
        catch(RuntimeException failure) { scheduleCheckpointRetry(space,record); warnMeasured(space,record.state(),failure); return false; }
        resetCheckpointBackoff(space); return true;
    }
    private void tickMeasuredRelease(Space space) {
        if(!journal.recoveryWritesSafe()) return;
        // checked 寫入成功後、native 資源釋放前可再次進入；不重建已移除的 lease。
        var record=journal.flushedRecords().get(space.id);
        if(record!=null && spaceless(record)) {
            if(space.finalizing==null || !space.finalizing.equals(record)) throw new IllegalStateException("缺少本次 retained cleanup 收據");
        } else {
            record=durable(space);
            if(MeasuredRecoveryPhase.from(record)!=MeasuredRecoveryPhase.RELEASE_GEOMETRY || space.operations!=0) return;
            // MEASURED 與 COLLAPSING 共用：只清空 lease，狀態原樣（COLLAPSING 的清 lease 是 roll-forward 類寫入，spec §6）。
            var expected=record.withProgress(record.participants(),List.of(),record.state(),record.restoreEntryEffectOnReturn());
            var current=journal.records().get(space.id);
            if(!record.equals(current) && !expected.equals(current)) throw new IllegalStateException("dirty authority 不可經 cleanup 落盤");
            // COLLAPSING 的清 lease 是 roll-forward：current 已是 expected、寫出尚未確認時，確認交給 recovery 以 journal 為單位退避的
            // RETRY_FLUSH（spec §6 收斂共通第 2 點），這裡不每個 tick 重掃 lease、重寫 journal。確認之後由上面的 spaceless 分支釋放。
            if(record.state()==SessionState.COLLAPSING && expected.equals(current) && journal.rollForwardPending(space.id)) return;
            // 原生存檔 checkpoint 失敗後依 per-space 指數退避；receipt 改變視為新狀態，立即重試。退避期間不做整段 AIR 掃描或全服存檔。
            if(space.finalizing==null && space.checkpointFailedFor!=null) {
                if(!space.checkpointFailedFor.equals(record)) resetCheckpointBackoff(space);
                else if(server.getTicks()<space.checkpointRetryTick) return;
            }
            if(space.leases.values().stream().anyMatch(lease -> !leaseReady(lease.bounds()) || !pins(space,lease.bounds()).isEmpty())) return;
            // M5 F6-0（G-NLIVE 的根因）：checkpoint 的相關範圍還有來源艙的 chunks，leaseReady 只看走廊。要做 checkpoint 時先問同一份範圍的 ready：未就緒（例如來源 chunk
            // 的 entity storage 還在非同步載入）時下一個 tick 再試，不清除、不掃描、不存檔，也不算 checkpoint 失敗（不記 WARN、不退避）。
            if(space.finalizing==null && !MeasuredWorldSaveCheckpoint.ready(server,record)) return;
            for(var lease : space.leases.values()) if(!clear(space,lease.slotId(),lease.bounds())) return;
            // 清除 iterator 完成後再查完整範圍；不能把曾寫 AIR 當成目前已清空。
            for(var lease : space.leases.values()) {
                var box=lease.bounds();
                for(var pos : BlockPos.iterate(box.getMinX(),box.getMinY(),box.getMinZ(),box.getMaxX(),box.getMaxY(),box.getMaxZ()))
                    if(!world.getBlockState(pos).isAir()) throw new IllegalStateException(record.state()+" 幾何仍未清空");
            }
            if(space.finalizing==null) {
                // receipt 仍持有完整 lease 時，先同步保存來源 pins 與已清空的走廊世界。
                // crash 若發生於此處，重啟仍有 lease 可重做清理；空 receipt 不可早於 native 世界存檔。
                try { MeasuredWorldSaveCheckpoint.save(server,record); }
                catch(RuntimeException failure) { scheduleCheckpointRetry(space,record); throw failure; }
                if(space.checkpointFailures>0) org.slf4j.LoggerFactory.getLogger("quantumchamber").info(
                        "{} 原生存檔 checkpoint 已恢復，繼續 {} 收尾：session={}，先前連續失敗 {} 次（同一原因的 WARN 已去重）",
                        record.state(),MeasuredRecoveryPhase.from(expected),space.id,space.checkpointFailures);
                resetCheckpointBackoff(space);
                space.finalizing=expected;
            }
            journal.put(expected); journal.flush(server);
            if(!expected.equals(journal.flushedRecords().get(space.id))) throw new IllegalStateException("retained receipt 尚未 exact readback");
        }
        for(int slot : space.leases.keySet()) { releaseTickets(space,slot); allocator.release(slot); protectedLeases.remove(slot); }
        spaces.remove(space.id);
    }
    /** MEASURED 原生存檔 checkpoint 失敗：per-space 20→40→…→1200 ticks 指數退避，避免持續失敗時每 tick 全服 flush 存檔。 */
    private void scheduleCheckpointRetry(Space space,SessionRecoveryRecord record) {
        space.checkpointBackoff=space.checkpointBackoff==0 ? CHECKPOINT_RETRY_MIN_TICKS : Math.min(space.checkpointBackoff*2,CHECKPOINT_RETRY_MAX_TICKS);
        space.checkpointRetryTick=server.getTicks()+space.checkpointBackoff;
        space.checkpointFailedFor=record; space.checkpointFailures++;
    }
    private static void resetCheckpointBackoff(Space space) {
        space.checkpointBackoff=0; space.checkpointRetryTick=0; space.checkpointFailedFor=null; space.checkpointFailures=0;
    }
    private boolean clear(Space space, int slot, BlockBox bounds) {
        if (space.cleared.contains(slot)) return true;
        if (!outsidersGone(space,bounds)) return false;
        var iterator=space.clearing.computeIfAbsent(slot,ignored -> CorridorGeometry.clearing(bounds));
        while (writes<4096) {
            var next=space.clearPending.get(slot);
            if (next==null) {
                if (!iterator.hasNext()) break;
                next=iterator.next().toImmutable(); space.clearPending.put(slot,next);
            }
            write(next,Blocks.AIR.getDefaultState());
            space.clearPending.remove(slot);
        }
        if (iterator.hasNext() || space.clearPending.containsKey(slot)) return false;
        space.cleared.add(slot); space.clearing.remove(slot); return true;
    }
    private void tickRetirement(Space space,int slot) {
        var lease=space.leases.get(slot);
        if (lease==null || space.operations>0 || !leaseReady(lease.bounds()) || !pins(space,lease.bounds()).isEmpty()) return;
        var record=durable(space);
        if (!clear(space,slot,lease.bounds())) return;
        var remaining=space.leases.values().stream().filter(other -> other.slotId()!=slot).toList();
        if (remaining.isEmpty()) throw new IllegalStateException("最後租約必須經 release 收尾");
        journal.put(record.withProgress(record.participants(),remaining,record.state(),record.restoreEntryEffectOnReturn()));
        journal.flush(server);
        if (journal.flushedRecords().get(space.id).spaceLeases().stream().anyMatch(other -> other.slotId()==slot)) {
            throw new IllegalStateException("舊租約移除尚未 durable");
        }
        releaseTickets(space,slot); space.leases.remove(slot); allocator.release(slot); protectedLeases.remove(slot);
        space.retiring.remove(slot); space.cleared.remove(slot);
        space.retiredViews.entrySet().removeIf(entry -> entry.getKey().slotId()==slot);
        space.retireTokens.values().removeIf(token -> token.instances().stream().noneMatch(space.retiredViews::containsKey));
    }
    /** 1.3.3 S21：這一趟自己的租約裡的受管實體（玩家只算這趟的參與者）不得超過 256；每一趟各自計算，別趟有多少不影響。 */
    private void requirePinCapacity(Space space) {
        var ids=new HashSet<UUID>();
        for (var lease : space.leases.values()) for (var entity : pins(space,lease.bounds())) ids.add(entity.getUuid());
        if (ids.size()>256) throw new IllegalStateException("這一趟走廊的 managed entity pin 已超過 256");
    }
    private static void validateFacingBounds(BlockBox bounds,Direction facing) {
        SlotAllocator.validateShape(bounds);
        if (facing.getAxis().isVertical() || (facing.getAxis()==Direction.Axis.Z
                ? (long)bounds.getMaxX()-bounds.getMinX()!=6 : (long)bounds.getMaxZ()-bounds.getMinZ()!=6)) {
            throw new IllegalArgumentException("[LEASE_FACING_INVALID] lease 截面與來源 facing 不符");
        }
    }
    private void validateWorldBounds(BlockBox bounds) {
        if (!withinWorld(bounds)) throw new IllegalArgumentException("[LEASE_WORLD_BORDER] 完整 lease 超出真實世界高度或 world border");
    }
    /** 整份空間都在走廊世界的高度與 world border 內。 */
    private boolean withinWorld(BlockBox bounds) {
        var border=world.getWorldBorder();
        double west=border.getBoundWest(),east=border.getBoundEast(),north=border.getBoundNorth(),south=border.getBoundSouth();
        // contains(Box) 不作完整包含假設；直接核對整個方塊體積的外緣。
        return Double.isFinite(west) && Double.isFinite(east) && Double.isFinite(north) && Double.isFinite(south)
                && bounds.getMinX()>=west && (long)bounds.getMaxX()+1<=east && bounds.getMinZ()>=north && (long)bounds.getMaxZ()+1<=south
                && bounds.getMinY()>=world.getBottomY() && bounds.getMaxY()<(long)world.getBottomY()+world.getHeight();
    }
    private void acquireTickets(Space space) {
        for (var lease : space.leases.values()) {
            validateFacingBounds(lease.bounds(),space.semantics.corridorFacing(space.origin.facing()));
            if (space.ticketed.containsKey(lease.slotId())) continue;
            var chunks=footprint(lease.bounds()); var acquired=new HashSet<Long>();
            try {
                for (long packed : chunks) {
                    int count=space.ticketRefs.getOrDefault(packed,0);
                    if (count==0) world.getChunkManager().addTicket(TICKET,new ChunkPos(packed),2,space.id);
                    space.ticketRefs.put(packed,count+1); acquired.add(packed);
                }
                space.ticketed.put(lease.slotId(),Set.copyOf(chunks));
            } catch (RuntimeException failure) {
                for (long packed : acquired) decrementTicket(space,packed);
                throw failure;
            }
        }
        peakCenterTickets=Math.max(peakCenterTickets,spaces.values().stream().mapToInt(value -> value.ticketRefs.size()).sum());
    }
    private static Set<Long> footprint(BlockBox bounds) {
        var result=new HashSet<Long>();
        for(int x=bounds.getMinX()>>4;x<=bounds.getMaxX()>>4;x++) for(int z=bounds.getMinZ()>>4;z<=bounds.getMaxZ()>>4;z++) {
            result.add(ChunkPos.toLong(x,z));
        }
        return Set.copyOf(result);
    }
    private boolean leaseReady(BlockBox bounds) {
        for(long packed : footprint(bounds)) {
            var chunk=new ChunkPos(packed);
            if (world.getChunkManager().getWorldChunk(chunk.x,chunk.z)==null || !world.isChunkLoaded(packed) || !world.shouldTick(chunk)) return false;
        }
        return true;
    }
    private void decrementTicket(Space space,long packed) {
        int count=space.ticketRefs.getOrDefault(packed,0);
        if (count<=0) throw new IllegalStateException("ticket refcount 不一致");
        if (count==1) { world.getChunkManager().removeTicket(TICKET,new ChunkPos(packed),2,space.id); space.ticketRefs.remove(packed); }
        else space.ticketRefs.put(packed,count-1);
    }
    private void releaseTickets(Space space,int slot) {
        var chunks=space.ticketed.remove(slot);
        if (chunks!=null) for(long packed : chunks) decrementTicket(space,packed);
    }
    private void removeAllTickets(Space space) {
        for(long packed : List.copyOf(space.ticketRefs.keySet())) world.getChunkManager().removeTicket(TICKET,new ChunkPos(packed),2,space.id);
        space.ticketRefs.clear(); space.ticketed.clear();
    }
    private List<MappingView> changedSources(Space space) {
        return space.current.instances().stream().filter(view -> !space.pending.target().instances().contains(view)).toList();
    }
    private List<MappingView> changedTargets(Space space) {
        return space.pending.target().instances().stream().filter(view -> !space.current.instances().contains(view)).toList();
    }
    private Map<UUID,MappingRef> affectedOwners(Space space) {
        var owners=new LinkedHashMap<UUID,MappingRef>();
        for (var source : changedSources(space)) for (var entity : pins(space,source.bounds())) {
            if (!contains(box(source.bounds()),entity.getBoundingBox()) || owners.put(entity.getUuid(),source.ref())!=null) {
                throw new IllegalStateException("entity bbox 跨出唯一 source owner");
            }
        }
        return Map.copyOf(owners);
    }
    private Set<UUID> movingPins(Space space) {
        var ids=new HashSet<UUID>();
        for (var view : java.util.stream.Stream.concat(changedSources(space).stream(),changedTargets(space).stream()).toList()) {
            for (var entity : pins(space,view.bounds())) ids.add(entity.getUuid());
        }
        return Set.copyOf(ids);
    }
    private RetiredMappings retiredToken(Space space,List<MappingRef> refs) {
        var retired=new RetiredMappings(UUID.randomUUID(),space.id,refs); space.retireTokens.put(retired.token(),retired); return retired;
    }
    private static PhysicalPose pose(Entity entity) { return new PhysicalPose(entity.getPos(),entity.getVelocity(),entity.getYaw(),entity.getPitch()); }
    private static boolean samePose(PhysicalPose a,PhysicalPose b) {
        return a.position().squaredDistanceTo(b.position())<1e-12 && a.velocity().squaredDistanceTo(b.velocity())<1e-12
                && Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(a.yaw()-b.yaw()))<1e-4 && Math.abs(a.pitch()-b.pitch())<1e-4;
    }
    /**
     * {@code bounds} 裡的受管實體。1.3.3 S9：玩家只算 {@code space} 這趟的凍結參與者（{@code space} 為 null 時是任何一趟的參與者）；其他玩家
     * （旁觀者、被傳送進來的人、已經不屬於任何旅程的人）不是 pin，不影響這趟的換頁、返還與清理，非旁觀的由 {@code CorridorStrayRescue} 送走。
     * 參與者自己切成旁觀仍是 pin（照現行規則整組返還）。停在死亡畫面的玩家不是 pin（1.3.3 S10：他被放開之後不能再擋住走廊的清理；重生時原版會把他帶離走廊）。
     */
    private List<Entity> pins(Space space,BlockBox bounds) {
        var result=new ArrayList<Entity>(); var volume=box(bounds);
        // native teleport 同 tick 已改 pose，但區段索引可能尚未更新；直接比對 live entity 真 bbox。
        // pin 種類與走廊世界的 entity 准入規則同源：玩家、掉落物、投射物與經驗球（經驗球比照掉落物搬運與返還）。
        for (var entity : world.iterateEntities()) if (!entity.isRemoved() && entity.getWorld()==world
                && SuperpositionEntityPolicy.managed(entity) && entity.getBoundingBox().intersects(volume) && (!(entity instanceof net.minecraft.entity.player.PlayerEntity) || entity.isAlive() && inCohort(space,entity.getUuid()))) {
            result.add(entity);
            // 257 已足以證明超量；退休只需知道非空，不建立無界的 pin 清單。
            if (result.size()>256) break;
        }
        return List.copyOf(result);
    }
    /**
     * 1.3.3 S8／S9：清空租約或在裡面蓋幾何之前，先把範圍內存活、非旁觀的外人立刻送走（{@code CorridorStrayRescue.evacuate}，不等 20 ticks 寬限），不把地板從他腳下清掉、
     * 也不把方塊蓋在他身上。回 false 時這個 tick 不動、下一個 tick 再試：還有外人沒離開走廊世界，或範圍裡有別隊的參與者（不同隊的租約不重疊，正常不會出現；不當成外人送走，
     * 擋住並每 1200 ticks 記一則 WARN）。旁觀者與死亡中的玩家不擋也不送；這趟自己的參與者由 {@link #pins} 把關。
     */
    private boolean outsidersGone(Space space,BlockBox bounds) {
        var volume=box(bounds); boolean gone=true;
        for (var player : List.copyOf(world.getPlayers())) {
            if (player.isRemoved() || player.isSpectator() || !player.isAlive() || !player.getBoundingBox().intersects(volume) || inCohort(space,player.getUuid())) continue;
            if (inCohort(null,player.getUuid())) {
                gone=false;
                var last=foreignWarned.get(player.getUuid());
                if (last==null || server.getTicks()-last>=1200) {
                    if (foreignWarned.size()>=256) foreignWarned.clear();
                    foreignWarned.put(player.getUuid(),server.getTicks());
                    org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("走廊的租約裡有別隊的參與者，暫不清空或建造，等他離開：session={} player={}",space.id,player.getUuid());
                }
            } else if (!dev.quantumchamber.persistence.CorridorStrayRescue.evacuate(player)) gone=false;
        }
        return gone;
    }
    /** {@link #outsidersGone} 的 WARN 節流：玩家 → 上一次記 WARN 的 server tick。 */
    private final Map<UUID,Integer> foreignWarned=new HashMap<>();
    /** {@code player} 是不是 {@code space} 這趟的凍結參與者（含已返還的）；{@code space} 為 null 時是任何一趟。 */
    private boolean inCohort(Space space,UUID player) {
        var owners=space==null ? spaces.values() : List.of(space);
        return owners.stream().anyMatch(owner -> owner.source.stream().anyMatch(person -> person.playerUuid().equals(player)));
    }
    private void fail(Space space,Exception failure) {
        if(space.home) { failHome(space,failure); return; }
        space.selectable=Map.of(); space.failed=true;
        var record=journal.flushedRecords().get(space.id);
        if (record!=null) {
            try {
                // 保留收據不轉 RETURNING。MEASURED 請求保留式 recovery；COLLAPSING 走同一路徑，但返還與清理由 receipt 推導，不需要請求（spec §13.2）。
                if(SessionRecoveryState.receiptRetained(record.state())) {
                    if(record.state()==SessionState.MEASURED) requestMeasuredRecovery(space.id);
                    warnMeasured(space,record.state(),failure);
                    return;
                }
                if(!journal.recoveryWritesSafe()) throw new IllegalStateException("未 checked authority 不可經 fault recovery 承認");
                var current=journal.records().get(space.id);
                if(current!=null && (!record.candidateContext().equals(current.candidateContext())
                        || !record.candidateLedger().equals(current.candidateLedger()) || !record.candidateSelection().equals(current.candidateSelection())))
                    throw new IllegalStateException("未 checked authority 不可經 fault recovery 承認");
                journal.put(record.withProgress(record.participants(),List.copyOf(space.leases.values()),SessionState.RETURNING,
                        record.restoreEntryEffectOnReturn()));
                journal.flush(server);
            } catch (RuntimeException persistenceFailure) { failure.addSuppressed(persistenceFailure); }
        }
        org.slf4j.LoggerFactory.getLogger("quantumchamber").error("走廊保留租約等待安全返還：{}",space.id,failure);
    }
    /** 保留 receipt（MEASURED、COLLAPSING）會 fail-closed 持續重試；同一原因只第一次附 stack，之後只計數，原因改變時補記前一原因的重複次數。 */
    private static void warnMeasured(Space space,SessionState state,Exception failure) {
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        var cause=failure.getClass().getName()+": "+failure.getMessage();
        if(cause.equals(space.measuredFailure)) { space.measuredFailureRepeats++; return; }
        if(space.measuredFailure!=null && space.measuredFailureRepeats>0)
            logger.warn("{} 保留 receipt 的前一失敗原因另重複 {} 次（未重複記錄 stack）：session={} cause={}",
                    state,space.measuredFailureRepeats,space.id,space.measuredFailure);
        space.measuredFailure=cause; space.measuredFailureRepeats=0;
        logger.warn("{} 保留 receipt 等待安全返還：{}",state,space.id,failure);
    }
    private static Set<UUID> ids(List<SessionRecoveryRecord.Participant> people) {
        return people.stream().map(SessionRecoveryRecord.Participant::playerUuid).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }
    private static boolean participantsEqual(List<SessionRecoveryRecord.Participant> a,List<SessionRecoveryRecord.Participant> b) {
        return new HashSet<>(a).equals(new HashSet<>(b));
    }
    private static boolean leasesEqual(Collection<SessionRecoveryRecord.SpaceLease> a,Collection<SessionRecoveryRecord.SpaceLease> b) {
        if (a.size()!=b.size()) return false;
        for (var lease : a) if (b.stream().noneMatch(other -> other.slotId()==lease.slotId() && sameBox(other.bounds(),lease.bounds()))) return false;
        return true;
    }
    private static boolean sameBox(BlockBox a,BlockBox b) {
        return a.getMinX()==b.getMinX() && a.getMinY()==b.getMinY() && a.getMinZ()==b.getMinZ()
                && a.getMaxX()==b.getMaxX() && a.getMaxY()==b.getMaxY() && a.getMaxZ()==b.getMaxZ();
    }
    private static Box box(BlockBox b) { return new Box(b.getMinX(),b.getMinY(),b.getMinZ(),b.getMaxX()+1,b.getMaxY()+1,b.getMaxZ()+1); }
    private static boolean contains(Box a,Box b) {
        return b.minX>=a.minX && b.minY>=a.minY && b.minZ>=a.minZ && b.maxX<=a.maxX && b.maxY<=a.maxY && b.maxZ<=a.maxZ;
    }
    private static MappingView select(MappingSet set,double logicalZ) {
        LogicalAddress.from(logicalZ);
        return set.instances().stream().filter(view -> logicalZ>=view.aliasStartBlock() && logicalZ<view.aliasEndBlock()).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("邏輯座標不在已準備的局部分量"));
    }
    private MappingView view(MappingRef ref) {
        var space=space(ref.sessionUuid());
        return java.util.stream.Stream.concat(space.current.instances().stream(),space.pending==null ? java.util.stream.Stream.empty()
                : space.pending.target().instances().stream()).filter(view -> view.ref().equals(ref)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知／偽造／過期 mapping ref"));
    }
    private static Vec3d yawVector(float yaw) {
        double radians=Math.toRadians(yaw); return new Vec3d(-Math.sin(radians),0,Math.cos(radians));
    }
    private static float yaw(Vec3d vector) { return (float)Math.toDegrees(Math.atan2(-vector.x,vector.z)); }
    private static void finite(Vec3d vector) {
        if (vector==null || !Double.isFinite(vector.x) || !Double.isFinite(vector.y) || !Double.isFinite(vector.z)) {
            throw new IllegalArgumentException("pose 向量必須有限");
        }
    }
    private static void validate(PhysicalPose pose) {
        finite(pose.position()); finite(pose.velocity());
        if (!Float.isFinite(pose.yaw()) || !Float.isFinite(pose.pitch())) throw new IllegalArgumentException("pose 視角必須有限");
    }
    private static void validate(LogicalPose pose) {
        finite(new Vec3d(pose.lateral(),pose.height(),pose.logicalZ())); finite(pose.localVelocity()); LogicalAddress.from(pose.logicalZ());
        if (!Float.isFinite(pose.localYaw()) || !Float.isFinite(pose.pitch())) throw new IllegalArgumentException("pose 視角必須有限");
    }
    static final class Build {
        final MappingView view; final CorridorGeometry.Builder builder; CorridorGeometry.Cell next;
        Build(MappingView view,boolean front,boolean rear,SessionSemantics semantics,HomeDoorLayout.Mode mode,boolean chosenDoor) {
            this.view=view; builder=new CorridorGeometry.Builder(view,front,rear,semantics,mode,chosenDoor);
        }
    }
    static final class Space {
        final UUID id; final ChamberOriginAuthority origin; final List<SessionRecoveryRecord.Participant> source;
        final SessionSemantics semantics;
        /**
         * M7 HOME（T5-2）：來源端點是 exact B；legacy 為 null。HOME Space 的 {@link #origin} 放 Root（A）的權威：Root 與 Entry 同一個 Chamber UUID、同位置朝向，
         * 既有程式只拿它取 chamber UUID 與朝向；入場與返還的世界一律取 {@code entry}。
         */
        final HomeSessionRecord.EntryEndpoint entry;
        final boolean home;
        /**
         * 側門格的幾何模式，在 reservation（或開服重建）時決定，之後不變（M8 spec D-25）。不能改由列的版本推得：M8 列選了 HOME 之後是 RecordVersion 2，
         * 走廊實體仍是 M8 模式。
         */
        final HomeDoorLayout.Mode mode;
        /** HOME 收尾的原生 checkpoint 失敗時的 record（退避用；與 legacy 的 {@code checkpointFailedFor} 分開型別）。 */
        HomeSessionRecord homeCheckpointFailedFor;
        String homeReleaseFailure;
        final Map<Integer,SessionRecoveryRecord.SpaceLease> leases=new LinkedHashMap<>();
        final Map<Integer,Build> builds=new LinkedHashMap<>();
        final ArrayDeque<CorridorGeometry.Cell> overlay=new ArrayDeque<>();
        final Set<Integer> retiring=new LinkedHashSet<>(), cleared=new HashSet<>();
        final Map<Integer,Iterator<BlockPos>> clearing=new HashMap<>();
        final Map<Integer,BlockPos> clearPending=new HashMap<>();
        final Map<UUID,RetiredMappings> retireTokens=new HashMap<>();
        final Map<MappingRef,MappingView> retiredViews=new HashMap<>();
        final Map<Integer,Set<Long>> ticketed=new HashMap<>();
        final Map<Long,Integer> ticketRefs=new HashMap<>();
        MappingSet current=new MappingSet(0,List.of()); PreparedMappings pending; RemapBatch batch;
        Set<Long> currentPages=Set.of(),pendingPages=Set.of();
        boolean queued,frontOpen,rearOpen,failed,releasing,provisionalCancelled,measuredRecoveryRequested,measuredReleasing;
        /** M7 T5-4：已選定（HOME 門或一般門；MEASURED／COLLAPSING）的保留式清理已開始（{@link #releaseHomeMeasured}）。 */
        boolean homeMeasuredReleasing;
        /** T5-4 fix1（品質 I-2）：保留式清理已送出、寫出未確認（ROLL_FORWARD_PENDING）的清 lease 列；沒有時為 null。 */
        HomeSessionRecord homeMeasuredClearSent;
        /** T5-4 fix1（品質 I-2）：HOME 走廊故障上一次記 ERROR 的原因（{@link FailureText#dedupeKey}）；同一 space、同一原因只記一次。 */
        String homeFailureLogged;
        int operations,batchTick,prepareTick; long instanceEpoch,prepareNanos;
        SessionRecoveryRecord finalizing,authority;
        Map<DoorKey,MappingRef> selectable=Map.of();
        int candidateTick=Integer.MIN_VALUE;
        /** 已經說過沒有別的宇宙可去（{@link #noticeNowhere}）。 */
        boolean nowhereNoticed;
        /** 1.7.0 S1：這一趟的指定門，排入建造之前決定（{@link #chooseDoor}），之後不變。 */
        ChosenDoor chosen=ChosenDoor.NONE;
        boolean chosenNoticed;
        /** M8 走廊的候選進度；其他走廊不用。 */
        final CandidateLedgerService.ExploreProgress candidateProgress=new CandidateLedgerService.ExploreProgress();
        int checkpointBackoff,checkpointRetryTick,checkpointFailures; SessionRecoveryRecord checkpointFailedFor;
        String measuredFailure; int measuredFailureRepeats;
        Space(UUID id,ChamberOriginAuthority origin,List<SessionRecoveryRecord.Participant> source,SessionSemantics semantics) {
            this(id,origin,null,source,semantics,HomeDoorLayout.Mode.LEGACY);
        }
        Space(UUID id,ChamberOriginAuthority origin,HomeSessionRecord.EntryEndpoint entry,List<SessionRecoveryRecord.Participant> source,SessionSemantics semantics,
                HomeDoorLayout.Mode mode) {
            if (mode.homeDoor()!=(entry!=null)) throw new IllegalArgumentException("走廊的幾何模式與來源端點不符："+mode);
            this.id=id; this.origin=origin; this.source=List.copyOf(source); this.semantics=Objects.requireNonNull(semantics);
            this.entry=entry; this.home=entry!=null; this.mode=mode;
        }
        /** pending 的新實例各排一份建造工作；沿用的實例不重建。初始與換頁都用同一個 {@link #mode}。 */
        void queueBuilds() {
            for (var view : pending.target().instances()) if (!current.instances().contains(view))
                builds.put(view.ref().slotId(),new Build(view,frontOpen,rearOpen,semantics,mode,chosen instanceof ChosenDoor.Door));
        }
    }
}
