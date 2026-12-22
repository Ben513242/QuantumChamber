package dev.quantumchamber.corridor;

import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionWorld;
import dev.quantumchamber.transfer.SessionTransferService;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.MinecraftServer;

/** 只協調已發布玩家群體；所有空間、pin 就緒與票仍由 PageManager 擁有。 */
public final class CorridorRepositionService {
    private final MinecraftServer server;
    private final Predicate<SessionRecoveryRecord> managedActiveSession;
    /** M7 T5-3：HOME 列的換頁 predicate（正式 gateway 只在 HOME runtime 已入場、未選定時為真）；舊建構子一律不管 HOME。 */
    private final Predicate<HomeSessionRecord> managedHomeSession;
    private final Map<UUID,Tracking> tracking=new HashMap<>();
    /**
     * HOME 換頁目前處於容量 pending 的 SID（INFO 每段只記一次）。一段 pending 在換頁成功、玩家走回原頁（occupied 回到目前的頁）、列不再可換頁或消失時結束，
     * 結束時清除這裡與 {@link #homeCapacityRetry}（T5-4 Step 0，T5-3 品質 M-2）。
     */
    private final Set<UUID> homeCapacityPending=new HashSet<>();
    /**
     * HOME 換頁容量 pending 的重試退避（T5-4 Step 0，T5-3 品質 M-2）：SID →｛目前延遲, 下一次可以重試的 server tick｝。每次嘗試都要整份 journal 編碼、壓縮與量測，
     * 所以不每 tick 重試：第一次拒絕之後等 {@value #HOME_CAPACITY_RETRY_MIN_TICKS} tick，之後加倍、上限 {@value #HOME_CAPACITY_RETRY_MAX_TICKS} tick。
     * 節奏沿用同一個走廊 owner 的 HOME 收尾退避（{@code CorridorPageManager} 的 20→1200），不用 journal 的 200→12000：玩家停在頁邊界等待，容量恢復後最多再等 1 分鐘。
     */
    private final Map<UUID,int[]> homeCapacityRetry=new HashMap<>();
    private static final int HOME_CAPACITY_RETRY_MIN_TICKS=20, HOME_CAPACITY_RETRY_MAX_TICKS=1200;
    private final SessionTransferService transfers=new SessionTransferService();
    /** 1.4.0 W1：換頁配不到走廊空間的隊伍（規則見 {@link RemapWaitQueue}）。 */
    private final RemapWaitQueue waits=new RemapWaitQueue();

    public CorridorRepositionService(MinecraftServer server,Predicate<SessionRecoveryRecord> managedActiveSession) {
        this(server,managedActiveSession,home -> false);
    }
    public CorridorRepositionService(MinecraftServer server,Predicate<SessionRecoveryRecord> managedActiveSession,Predicate<HomeSessionRecord> managedHomeSession) {
        this.server=Objects.requireNonNull(server); this.managedActiveSession=Objects.requireNonNull(managedActiveSession);
        this.managedHomeSession=Objects.requireNonNull(managedHomeSession);
    }

    public void tick(MinecraftServer owner) {
        if(owner!=server || !owner.isOnThread()) throw new IllegalStateException("reposition 必須在同一 server thread");
        var journal=SessionRecoveryState.get(server); journal.requireHealthy();
        // M7 T5-3：追蹤以 allFlushedSessions() 為準（含 HOME 列）；舊列照原路徑與原 predicate，HOME 列在下面以 typed 分派走自己的路徑。
        tracking.keySet().retainAll(journal.allFlushedSessions().keySet());
        homeCapacityPending.retainAll(journal.allFlushedSessions().keySet());
        homeCapacityRetry.keySet().retainAll(journal.allFlushedSessions().keySet());
        // 1.4.0 W1：等待走廊空間的隊照先後順序先處理，其他列照原本的順序排在後面（RemapWaitQueue 的判斷靠這個順序）。每一列的處理與故障路徑和原本相同。
        var rows=journal.allFlushedSessions();
        waits.beginTick(server.getTicks(),sid -> remappable(rows.get(sid)));
        var order=new ArrayList<>(waits.order());
        for(var sid : rows.keySet()) if(!waits.waiting(sid)) order.add(sid);
        for(var sid : order) {
            if(rows.get(sid) instanceof HomeSessionRecord home) tickHome(home);
            else if(rows.get(sid) instanceof SessionRecoveryRecord record) tickLegacy(journal,record);
        }
        waitNotices(rows);
    }

    /** 這一列現在是不是可以換頁的旅程（和 {@link #tickLegacy}、{@link #tickHome} 開頭的條件相同）；不是的列不留在等待序裡。 */
    private boolean remappable(dev.quantumchamber.persistence.JournalSession row) {
        return switch(row) {
            case SessionRecoveryRecord record -> record.state()==SessionState.SUPERPOSITION && managedActiveSession.test(record);
            case HomeSessionRecord home -> home.state()==SessionState.SUPERPOSITION && !home.selected() && managedHomeSession.test(home);
            case null -> false;
        };
    }

    /**
     * 1.4.0 W1 的等待提示：節奏比照準備與選門之後的等待（{@link dev.quantumchamber.collapse.PrepareTimeout#waitPromptDue}，這一段等待滿 200 ticks 起每 200 ticks），
     * 對象是那一趟還在走廊裡的參與者。只送出，不寫任何狀態。
     */
    private void waitNotices(Map<UUID,dev.quantumchamber.persistence.JournalSession> rows) {
        var world=server.getWorld(SuperpositionWorld.KEY);
        for(var sid : waits.order()) {
            var row=rows.get(sid);
            if(row==null || !dev.quantumchamber.collapse.PrepareTimeout.waitPromptDue(waits.since(sid),server.getTicks())) continue;
            for(var person : row.participants()) {
                var player=server.getPlayerManager().getPlayer(person.playerUuid());
                if(player!=null && player.getServerWorld()==world)
                    dev.quantumchamber.chamber.M9Feedback.actionbar(player,dev.quantumchamber.chamber.M9Feedback.Message.CORRIDOR_WAIT_SPACE);
            }
        }
    }

    private void tickLegacy(SessionRecoveryState journal,SessionRecoveryRecord record) {
        if(record.state()!=SessionState.SUPERPOSITION || !managedActiveSession.test(record)) return;
        if(CorridorPageManager.forServer(server).operationInProgress(record.sessionUuid())) return;
        try { advance(record); }
        catch(RuntimeException failure) {
            // 1.4.0 W1：換頁故障（離線、藥效失效、實體超過上限、journal 寫入失敗……）照舊轉返還；這一趟不再等走廊空間。
            waits.leave(record.sessionUuid());
            var durable=journal.flushedRecords().get(record.sessionUuid());
            if(durable!=null) try {
                journal.put(durable.withProgress(durable.participants(),CorridorPageManager.forServer(server).heldLeases(durable),SessionState.RETURNING,
                        durable.restoreEntryEffectOnReturn())); journal.flush(server);
            } catch(RuntimeException persistence) { failure.addSuppressed(persistence); }
            org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("頁面移動失敗，保留所有租約並要求安全返還，session={}",record.sessionUuid(),failure);
        }
    }

    /**
     * M7 T5-3：HOME 列（未選定的 SUPERPOSITION、正式 predicate 為真）的換頁。容量拒絕留 pending（{@link #advanceHome}）；其他失敗交 PageManager 的 HOME 故障路徑，
     * 只回 B。每列各自隔離，不中斷其他列。
     */
    private void tickHome(HomeSessionRecord home) {
        if(home.state()!=SessionState.SUPERPOSITION || home.selected() || !managedHomeSession.test(home)) {
            endHomeCapacityPending(home.sessionUuid());
            return;
        }
        var pages=CorridorPageManager.forServer(server);
        if(pages.operationInProgress(home.sessionUuid())) return;
        try { advanceHome(home); }
        catch(RuntimeException failure) {
            waits.leave(home.sessionUuid());
            try { pages.failHome(home.sessionUuid(),new IllegalStateException("HOME 頁面移動失敗，保留所有租約並要求安全返回 B",failure)); }
            catch(RuntimeException cleanup) {
                failure.addSuppressed(cleanup);
                org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("HOME 頁面移動失敗，且故障路徑尚未接手（下一 tick 由 HOME runtime 重試）：session={}",home.sessionUuid(),failure);
            }
        }
    }

    /** 比照 {@link #advance}：Buff 核對換成 HOME 的 {@code homeCohortHasBuff}，容量拒絕（{@link dev.quantumchamber.persistence.HomeJournalBudget.CapacityExceeded}）留 pending。 */
    private void advanceHome(HomeSessionRecord row) {
        var sid=row.sessionUuid();
        var pages=CorridorPageManager.forServer(server); var world=server.getWorld(SuperpositionWorld.KEY);
        requireHomeBuff(sid,pages);
        var state=tracking.computeIfAbsent(sid,ignored -> new Tracking());
        if(state.pending!=null) {
            if(!pages.ready(state.pending)) return;
            var batch=pages.beginRemap(state.pending,pages.affectedEntityOwners(state.pending));
            try {
                for(var move : batch.moves()) {
                    requireHomeBuff(sid,pages);
                    var entity=world.getEntity(move.entityUuid()); var pose=move.after();
                    if(entity==null || !transfers.move(entity,world,pose.position(),pose.velocity(),pose.yaw(),pose.pitch()))
                        throw new IllegalStateException("HOME native entity remap 尚未確認："+move.entityUuid());
                }
                requireHomeBuff(sid,pages);
                var retired=pages.commitRemap(batch);
                state.occupied=state.targetPages; state.pending=null; state.targetPages=Set.of();
                pages.retire(retired);
            } catch(RuntimeException failure) {
                if(state.pending!=null) {
                    boolean restored=true;
                    for(var move : batch.moves().reversed()) {
                        var entity=world.getEntity(move.entityUuid()); var pose=move.before();
                        if(entity==null || !transfers.move(entity,world,pose.position(),pose.velocity(),pose.yaw(),pose.pitch())) restored=false;
                    }
                    if(restored) try { pages.retire(pages.cancelPrepared(state.pending)); state.pending=null; }
                    catch(RuntimeException unsafeCancellation) { failure.addSuppressed(unsafeCancellation); }
                }
                throw failure;
            }
            return;
        }
        var visible=pages.currentEntityOwners(sid);
        if(visible.isEmpty()) return;
        var owners=visible.get();
        for(var person : row.participants()) {
            var player=server.getPlayerManager().getPlayer(person.playerUuid());
            if(player==null || player.getServerWorld()!=world || world.getEntity(person.playerUuid())!=player || !owners.containsKey(person.playerUuid()))
                throw new IllegalStateException("HOME 完整凍結 cohort 已離線或離開目前唯一映射");
        }
        var occupied=new HashSet<Long>();
        var tag="quantumchamber_session:"+sid;
        for(var entry : owners.entrySet()) {
            var entity=world.getEntity(entry.getKey());
            if(entity==null) throw new IllegalStateException("已發布 pin 的真 UUID 已消失");
            if(SuperpositionEntityPolicy.managed(entity) && !(entity instanceof PlayerEntity)) {
                if(entity.getCommandTags().stream().anyMatch(value -> value.startsWith("quantumchamber_session:") && !value.equals(tag))
                        || !entity.getCommandTags().contains(tag) && !entity.addCommandTag(tag))
                    throw new IllegalStateException("普通實體沒有唯一 session tag");
            }
            var logical=pages.toLogical(entry.getValue(),pose(entity));
            occupied.add((long)Math.floor(logical.logicalZ()/96.0));
        }
        // 1.4.0 W1：occupied 含走廊裡的掉落物與投射物；回到目前的頁就不再需要新空間，離開等待序。
        if(occupied.isEmpty() || occupied.equals(state.occupied)) { endHomeCapacityPending(sid); waits.leave(sid); return; }
        // T5-4 Step 0（T5-3 品質 M-2）：容量 pending 的退避期間不重試（每次嘗試都整份量測 journal）；occupied 照常每 tick 計算，玩家走回原頁時上面就結束這段 pending。
        var retry=homeCapacityRetry.get(sid);
        if(retry!=null && server.getTicks()<retry[1]) return;
        if(!waits.mayAttempt(sid,server.getTicks())) return;
        state.targetPages=Set.copyOf(occupied);
        try {
            state.pending=pages.prepareRemap(sid,pages.currentMappings(sid).epoch(),state.targetPages);
            endHomeCapacityPending(sid); waits.leave(sid);
        } catch(CorridorSpaceFull full) {
            // 1.4.0 W1：配不到走廊空間。PageManager 已完整撤回，舊映射、原 SID、Selection 與 CLOSE 空間都不變；留在原本的走廊排隊，不回 B。
            state.targetPages=Set.of();
            waitForSpace(sid,full);
        } catch(dev.quantumchamber.persistence.HomeJournalBudget.CapacityExceeded refused) {
            // spec §5.1：容量不足是可重試的 pending，不轉 RETURNING。PageManager 已撤回本次多保留的 slot，舊 mapping、原 SID、未變的 Selection 與 CLOSE 空間都保留；
            // 退避之後再算一次 occupied 並重試。同一段 pending 只記一則 INFO。
            // 1.4.0 W1：這次是旅程紀錄的額度不夠，不是走廊空間；離開等待序（不再顯示走廊空間不足）。
            state.targetPages=Set.of(); waits.leave(sid);
            int delay=retry==null ? HOME_CAPACITY_RETRY_MIN_TICKS : Math.min(retry[0]*2,HOME_CAPACITY_RETRY_MAX_TICKS);
            homeCapacityRetry.put(sid,new int[]{delay,server.getTicks()+delay});
            if(homeCapacityPending.add(sid))
                org.slf4j.LoggerFactory.getLogger("quantumchamber").info("HOME 換頁的 journal 預留不足，保留原映射、原 SID 與 CLOSE 空間，退避後重試（不轉 RETURNING）：session={}：{}",
                        sid,refused.getMessage());
        }
    }

    /** 一段 HOME 換頁容量 pending 結束：清除 INFO 去重鍵與重試退避（換頁成功、玩家走回原頁、列不再可換頁）。 */
    private void endHomeCapacityPending(UUID sid) {
        homeCapacityPending.remove(sid);
        homeCapacityRetry.remove(sid);
    }

    private static void requireHomeBuff(UUID sid,CorridorPageManager pages) {
        if(!pages.homeCohortHasBuff(sid)) throw new IllegalStateException("HOME remap 前完整 cohort 的 Buff 失效");
    }

    private void advance(SessionRecoveryRecord record) {
        var pages=CorridorPageManager.forServer(server); var world=server.getWorld(SuperpositionWorld.KEY);
        requireActiveBuff(record,pages);
        var state=tracking.computeIfAbsent(record.sessionUuid(),ignored -> new Tracking());
        if(state.pending!=null) {
            if(!pages.ready(state.pending)) return;
            var batch=pages.beginRemap(state.pending,pages.affectedEntityOwners(state.pending));
            try {
                for(var move : batch.moves()) {
                    requireActiveBuff(record,pages);
                    var entity=world.getEntity(move.entityUuid()); var pose=move.after();
                    if(entity==null || !transfers.move(entity,world,pose.position(),pose.velocity(),pose.yaw(),pose.pitch()))
                        throw new IllegalStateException("native entity remap 尚未確認："+move.entityUuid());
                }
                requireActiveBuff(record,pages);
                var retired=pages.commitRemap(batch);
                state.occupied=state.targetPages; state.pending=null; state.targetPages=Set.of();
                pages.retire(retired);
            } catch(RuntimeException failure) {
                if(state.pending!=null) {
                    boolean restored=true;
                    for(var move : batch.moves().reversed()) {
                        var entity=world.getEntity(move.entityUuid()); var pose=move.before();
                        if(entity==null || !transfers.move(entity,world,pose.position(),pose.velocity(),pose.yaw(),pose.pitch())) restored=false;
                    }
                    if(restored) try { pages.retire(pages.cancelPrepared(state.pending)); state.pending=null; }
                    catch(RuntimeException unsafeCancellation) { failure.addSuppressed(unsafeCancellation); }
                }
                throw failure;
            }
            return;
        }
        var visible=pages.currentEntityOwners(record.sessionUuid());
        if(visible.isEmpty()) return;
        var owners=visible.get();
        for(var person : record.participants()) {
            var player=server.getPlayerManager().getPlayer(person.playerUuid());
            if(player==null || player.getServerWorld()!=world || world.getEntity(person.playerUuid())!=player || !owners.containsKey(person.playerUuid()))
                throw new IllegalStateException("完整凍結 cohort 已離線或離開目前唯一映射");
        }
        var occupied=new HashSet<Long>();
        var tag="quantumchamber_session:"+record.sessionUuid();
        for(var entry : owners.entrySet()) {
            var entity=world.getEntity(entry.getKey());
            if(entity==null) throw new IllegalStateException("已發布 pin 的真 UUID 已消失");
            if(SuperpositionEntityPolicy.managed(entity) && !(entity instanceof PlayerEntity)) {
                if(entity.getCommandTags().stream().anyMatch(value -> value.startsWith("quantumchamber_session:") && !value.equals(tag))
                        || !entity.getCommandTags().contains(tag) && !entity.addCommandTag(tag))
                    throw new IllegalStateException("普通實體沒有唯一 session tag");
            }
            var logical=pages.toLogical(entry.getValue(),pose(entity));
            occupied.add((long)Math.floor(logical.logicalZ()/96.0));
        }
        // 1.4.0 W1：occupied 含走廊裡的掉落物與投射物；回到目前的頁就不再需要新空間，離開等待序。
        if(occupied.isEmpty() || occupied.equals(state.occupied)) { waits.leave(record.sessionUuid()); return; }
        if(!waits.mayAttempt(record.sessionUuid(),server.getTicks())) return;
        state.targetPages=Set.copyOf(occupied);
        try {
            state.pending=pages.prepareRemap(record.sessionUuid(),pages.currentMappings(record.sessionUuid()).epoch(),state.targetPages);
            waits.leave(record.sessionUuid());
        } catch(dev.quantumchamber.persistence.HomeJournalBudget.CapacityExceeded retry) {
            // 1.4.0 W1：這次是旅程紀錄的額度不夠，不是走廊空間；離開等待序（不再顯示走廊空間不足），下一個 tick 照舊重試。
            state.targetPages=Set.of(); waits.leave(record.sessionUuid());
        } catch(CorridorSpaceFull full) {
            // 1.4.0 W1：配不到走廊空間。PageManager 已完整撤回、舊映射不變；這一趟留在原本的走廊排隊，不轉返還。其他例外照舊往上丟、轉返還。
            state.targetPages=Set.of();
            waitForSpace(record.sessionUuid(),full);
        }
    }

    /** 排進（或留在）等待序；每一隊的每一段等待各記一則 INFO（先排隊等輪次、之後才真的被拒的隊也記）。 */
    private void waitForSpace(UUID sid,CorridorSpaceFull full) {
        if(waits.refused(sid,server.getTicks(),full.fitsWhenIdle()))
            org.slf4j.LoggerFactory.getLogger("quantumchamber").info("走廊空間不足，換頁改為等待（保留原映射，不返還）：session={} 別隊靜止後放得下={} 走廊全空時放得下={}",
                    sid,full.fitsWhenIdle(),full.fitsWhenEmpty());
    }

    private static void requireActiveBuff(SessionRecoveryRecord record,CorridorPageManager pages) {
        if(record.semantics()==dev.quantumchamber.persistence.SessionSemantics.LATERAL_BUFF_MAINTAINED
                && !pages.activeCohortHasBuff(record.sessionUuid())) throw new IllegalStateException("remap前完整cohort的Buff失效");
    }

    private static CorridorPageManager.PhysicalPose pose(Entity entity) {
        return new CorridorPageManager.PhysicalPose(entity.getPos(),entity.getVelocity(),entity.getYaw(),entity.getPitch());
    }
    private static final class Tracking {
        Set<Long> occupied=Set.of(0L),targetPages=Set.of();
        CorridorPageManager.PreparedMappings pending;
    }
}
