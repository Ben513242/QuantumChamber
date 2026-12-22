package dev.quantumchamber.persistence;

import dev.quantumchamber.chamber.*;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionWorld;
import dev.quantumchamber.transfer.ReturnLanding;
import dev.quantumchamber.transfer.SessionTransferService;
import java.io.IOException;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;

/** 以 durable cohort 驅動返還；玩家 checkpoint 與最後 lease 收據皆不可省略。 */
public final class SessionRecoveryManager {
    private static SessionRecoveryManager active;
    private final MinecraftServer server;
    private final SessionRecoveryState journal;
    private final Predicate<SessionRecoveryRecord> sourceAuthority;
    private final Map<UUID,Integer> joinTicks=new HashMap<>();
    private final Set<UUID> disconnected=new HashSet<>(),disconnectWarnings=new HashSet<>();
    private final Map<UUID,String> failures=new HashMap<>();
    private final Map<UUID,Integer> returnTicks=new HashMap<>();
    private final Map<UUID,Set<UUID>> moveWarnings=new HashMap<>(),landingWarnings=new HashMap<>();
    // 已以最後 checked authority 取代 current、尚待 checked 寫出確認的隔離 session（值為收斂目標，空值代表移除）。
    private final Map<UUID,Optional<JournalSession>> converging=new LinkedHashMap<>();
    private final Map<UUID,String> convergenceFailures=new HashMap<>();
    // 收斂寫出失敗的 WARN 去重鍵（FailureText.dedupeKey）與顯示文字（FailureText.describe）；恢復時的 INFO 印顯示文字。
    private String convergenceWarning,convergenceWarningText;
    // spec §6 收斂共通第 2 點：roll-forward 尚未確認時只重試同一份寫出（RETRY_FLUSH），以 journal 這個權威為單位退避（§11.2 的數列）。
    // 第一次失敗後 200 ticks 才重試，之後加倍到 12000；任何一次寫出讀回確認、或已沒有尚未確認的 roll-forward 時清除。新 instance 沒有退避。
    private final dev.quantumchamber.collapse.CollapseBackoff journalRetry=new dev.quantumchamber.collapse.CollapseBackoff();
    private int journalRetryFailedTick=Integer.MIN_VALUE;
    // M7 HOME 列 roll-forward 重試寫出的 WARN 去重鍵（FailureText.dedupeKey）；寫出確認或已沒有待確認的 HOME roll-forward 時清除。
    private String homeRetryWarning;
    // 凍結中位置修正的節流：玩家 → 最近一次修正的 server tick。過期的項目與不存在等價，每個 recovery tick 清掉，
    // 所以只留最近 CORRECTION_INTERVAL_TICKS 內修正過的玩家；斷線或 session 結束後最多再留一個間隔。
    private final Map<UUID,Integer> corrections=new HashMap<>();
    private final SessionTransferService transfers=new SessionTransferService();
    private final ReturnLanding landings=new ReturnLanding();
    /** 1.3.3 S10：任何人最多被旅程占住 5 分鐘（計時只在記憶體）。 */
    private final ReturnGiveUp giveUp=new ReturnGiveUp();
    // M7 HOME（T5-2）：未選定 RETURNING 的返回 B。與 legacy 的同名 map 分開（legacy 的每 tick 以 flushedRecords() 修剪，不含 HOME 列）。
    private final Map<UUID,Integer> homeReturnTicks=new HashMap<>();
    private final Map<UUID,String> homeFailures=new HashMap<>();
    private final Map<UUID,Set<UUID>> homeMoveWarnings=new HashMap<>(),homeLandingWarnings=new HashMap<>();

    /** 凍結中的位置修正：同一玩家在這麼多 server ticks 內最多送一次。 */
    public static final int CORRECTION_INTERVAL_TICKS=10;

    public SessionRecoveryManager(MinecraftServer server,Predicate<SessionRecoveryRecord> sourceAuthority) {
        if(!server.isOnThread() || active!=null) throw new IllegalStateException("recovery authority 不可重複 attach");
        this.server=server; this.journal=SessionRecoveryState.get(server);
        this.sourceAuthority=Objects.requireNonNull(sourceAuthority); active=this;
    }

    /**
     * 只能在原生網路 handler 已序列化的執行緒查詢，不讀取 Netty 執行緒上的 journal。
     * 除了 JOIN 排隊與斷線待處理，record 凍結該玩家（{@link #frozen}）就攔截。
     */
    public static boolean blocks(UUID player,MinecraftServer owner) {
        if(active==null || active.server!=owner) return false;
        active.requireServer(owner);
        try {
            return active.joinTicks.containsKey(player) || active.disconnected.contains(player) || frozen(active.journal,player);
        } catch(RuntimeException unreadable) { return true; }
    }

    /**
     * 是否有 record 凍結這位玩家。M4 的 session：current 或 flushed 任一份凍結就算。M5 的塌縮狀態（current 或 flushed 任一份是塌縮狀態的
     * session）只看 spec §6 的 collapse view：返還進度的 roll-forward 尚未確認時採用 current，已返還的人先於落盤解除凍結；隔離中則看 flushed。
     */
    static boolean frozen(SessionRecoveryState journal,UUID player) {
        var current=journal.records(); var durable=journal.flushedRecords();
        var sessions=new LinkedHashSet<UUID>(current.keySet()); sessions.addAll(durable.keySet());
        for(var sid : sessions) {
            var staged=current.get(sid); var checked=durable.get(sid);
            if(staged!=null && staged.state().collapseState() || checked!=null && checked.state().collapseState()) {
                if(journal.collapseView(sid).filter(view -> freezes(view,player)).isPresent()) return true;
            } else if(staged!=null && freezes(staged,player) || checked!=null && freezes(checked,player)) return true;
        }
        // M7 HOME（T5-2）：未選定的 RETURNING 只凍結尚未返還的參與者（current 或 flushed 任一份）。T5-4：選定之後的 MEASURED／COLLAPSING（保留式返還）同樣只凍結尚未返還者。
        for(var rows : List.of(journal.allSessions(),journal.allFlushedSessions()))
            for(var row : rows.values()) if(row instanceof HomeSessionRecord home && homeReturning(home)
                    && home.participants().stream().anyMatch(person -> person.playerUuid().equals(player) && !person.returned())) return true;
        return false;
    }

    /**
     * 「record 是否凍結這位玩家」的唯一判斷。RETURNING、MEASURED 與 M5 的 COLLAPSING 只凍結尚未 checked 返還的參與者；已返還者即使
     * 同組仍有離線 pending，也恢復正常操作（M2 spec §6）。PASSAGE_READY 與 SEALED 不凍結（spec §5）。
     */
    private static boolean freezes(SessionRecoveryRecord record,UUID player) {
        return (record.state()==SessionState.RETURNING || record.state()==SessionState.MEASURED || record.state()==SessionState.COLLAPSING)
                && record.participants().stream().anyMatch(person -> person.playerUuid().equals(player) && !person.returned());
    }

    /**
     * {@link #blocks} 為真、丟棄移動封包時，是否該附送位置修正：同一玩家每 {@link #CORRECTION_INTERVAL_TICKS} 個 server ticks 最多一次，
     * 回 true 即記下本次。與 blocks 相同，只能在原生 handler 已序列化的 server thread 呼叫。
     */
    public static boolean correctionDue(UUID player,MinecraftServer owner) {
        if(active==null || active.server!=owner) return false;
        active.requireServer(owner);
        int now=owner.getTicks(); var last=active.corrections.get(player);
        if(last!=null && now-last<CORRECTION_INTERVAL_TICKS) return false;
        active.corrections.put(player,now); return true;
    }

    /** JOIN 只排下一 tick，不把 server.execute 視為登入完成。 */
    public void onJoin(UUID player,MinecraftServer owner) {
        requireServer(owner);
        if(recordFor(player)!=null || homeRecordFor(journal,player)!=null) joinTicks.put(player,owner.getTicks()+1);
    }

    public void onDisconnect(UUID player,MinecraftServer owner) {
        if(owner!=server) return;
        owner.execute(() -> {
            if(active!=this) return;
            joinTicks.remove(player);
            disconnected.add(player);
        });
    }

    public void tick(MinecraftServer owner) {
        requireServer(owner);
        // 先於 journal 健康檢查：journal 不健康時 blocks 仍會攔截並修正，節流狀態照樣過期。
        corrections.values().removeIf(last -> owner.getTicks()-last>=CORRECTION_INTERVAL_TICKS);
        journal.requireHealthy();
        // checked 提交（commitChecked、start 的初始 ARMING）失敗時，owner 會立即 CAS 還原或隔離未 checked authority；但雙重故障
        // （例如 abort 本身失敗、或初始 ARMING 的清理與 RETURNING 都寫不出）仍可能留下殘留。tick 在任何提交的同步 put→flush 之外執行，
        // 此時看得到的未 checked current 都是殘留：只隔離並收斂該 session，其他 session 的 recovery 照常，不全域暫停。
        convergeUnchecked(owner);
        // 落盤失敗不能中斷原生 disconnect 清理；識別資訊留在本服務，下一 tick 重試。
        for(var id : Set.copyOf(disconnected)) {
            try {
                var record=recordFor(id); if(record!=null) markReturning(record);
                var home=homeRecordFor(journal,id); if(home!=null) markHomeReturning(home);
                disconnected.remove(id); disconnectWarnings.remove(id);
            } catch(RuntimeException failure) {
                if(disconnectWarnings.add(id)) org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("斷線返還尚未落盤，保留重試：{}",id,failure);
            }
        }
        // 1.3.3 S10：排在返還引擎之前，不受它的任何提早返回影響（來源艙核對不過、退避中、操作進行中都照樣計時）。
        giveUp.tick(owner,journal,CorridorPageManager.forServer(owner));
        joinTicks.entrySet().removeIf(entry -> owner.getTicks()>=entry.getValue());
        returnTicks.keySet().retainAll(journal.flushedRecords().keySet());
        moveWarnings.keySet().retainAll(journal.flushedRecords().keySet());
        landingWarnings.keySet().retainAll(journal.flushedRecords().keySet());
        landings.retain(journal.allFlushedSessions().keySet());
        var pages=CorridorPageManager.forServer(owner);
        int now=owner.getTicks();
        boolean rollForwardOutstanding=false;
        for(var record : journal.flushedRecords().values()) {
            var work=recoveryWork(journal,record,pages.measuredRecoveryRequested(record.sessionUuid()));
            if(work==RecoveryWork.NONE || pages.operationInProgress(record.sessionUuid())) continue;
            // dirty candidate/selection 不得隨返還進度一併被承認；僅重試同一份 receipt 的進度。
            var current=journal.records().get(record.sessionUuid());
            if(current==null || !record.candidateContext().equals(current.candidateContext())
                    || !record.candidateLedger().equals(current.candidateLedger()) || !record.candidateSelection().equals(current.candidateSelection())) continue;
            try {
                if(work==RecoveryWork.RETRY_FLUSH) {
                    // 只重試同一份 current 的寫出，以 journal 為單位退避（spec §6 收斂共通第 2 點）。同一個 tick 之前的寫出已確認時，
                    // 這個 session 的 recoveryWork 已經不是 RETRY_FLUSH，不會走到這裡。
                    rollForwardOutstanding=true;
                    if(!journalRetry.ready(now)) continue;
                    journal.flush(owner);
                } else {
                    // 先完成本 tick 的入場／rollback 交易，下一 tick 才進行獨立返還 checkpoint。
                    if(now<=returnTicks.computeIfAbsent(record.sessionUuid(),ignored -> now)) continue;
                    recover(record);
                }
                failures.remove(record.sessionUuid());
            } catch(IOException | RuntimeException failure) {
                // 返還寫入（roll-forward）或 RETRY_FLUSH 失敗、留下尚未確認的進度：journal 這個權威進入退避，同一個 tick 只算一次失敗。
                if(journal.rollForwardPending(record.sessionUuid())) {
                    rollForwardOutstanding=true;
                    if(journalRetryFailedTick!=now) { journalRetry.failed(now); journalRetryFailedTick=now; }
                }
                // 整合審查延後清單「新 WARN 缺 cause」：以 FailureText.dedupeKey 去重，WARN 帶 root cause 的顯示文字並附 stack。
                var key=FailureText.dedupeKey(failure);
                if(!key.equals(failures.put(record.sessionUuid(),key)))
                    org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("recovery 寫出保留 pending（返還，或 roll-forward 的重試寫出），session={}：{}",record.sessionUuid(),
                            FailureText.describe(failure),failure);
            }
        }
        if(recoverHomeRows(owner,pages,now)) rollForwardOutstanding=true;
        // M7 HOME 列（root latch、CLOSE latch 與其他 roll-forward）不在上面的 legacy 迴圈：寫出失敗後同樣只由這裡重試同一份寫出，
        // 沿用同一個 journal 退避（同一個 tick 只算一次失敗）。HomeRootFence 與 HomeClosure 在未確認時只排隊／收斂，不自行重寫。
        if(retryHomeRollForward(owner,pages,now)) rollForwardOutstanding=true;
        // 已沒有尚未確認的 roll-forward（本 tick 的寫出已確認，或其他寫出、原生 autosave 已帶出）：清除 journal 的退避。
        if(!rollForwardOutstanding) { journalRetry.reset(); journalRetryFailedTick=Integer.MIN_VALUE; }
    }

    /**
     * HOME 列的 roll-forward 尚未確認時，在 journal 退避允許的 tick 重試寫出同一份 current（審查 T4a I-1）。寫出失敗沿用 {@link #journalRetry}
     * 的退避（200→12000 ticks），WARN 以 {@link FailureText#dedupeKey} 去重並附 cause；寫出確認後清除去重鍵。
     * <p>T5-3 fix2（品質 M-7）：本 tick 走廊的 HOME roll-forward（換頁聯集、退休移除，都在 recovery 之前執行）寫出未確認時，與這裡的寫出失敗相同記一次 journal 退避，
     * 同一個 tick 不再重寫（比照 Step 0 M-8 的 {@link #recoverHomeRows}）。legacy 的 RETRY_FLUSH 已在這之前跑完，不受影響。
     * @return 呼叫前仍有待確認的 HOME roll-forward（本 tick 是否寫出成功都算，與 legacy 的 RETRY_FLUSH 一致）
     */
    private boolean retryHomeRollForward(MinecraftServer owner,CorridorPageManager pages,int now) {
        var pending=new ArrayList<UUID>();
        for(var row : journal.allSessions().values())
            if(row instanceof HomeSessionRecord && journal.rollForwardPending(row.sessionUuid())) pending.add(row.sessionUuid());
        if(pending.isEmpty()) { homeRetryWarning=null; return false; }
        if(pages.homeRollForwardLeftPending(now) && journalRetryFailedTick!=now) { journalRetry.failed(now); journalRetryFailedTick=now; }
        if(!journalRetry.ready(now)) return true;
        try {
            journal.flush(owner);
            homeRetryWarning=null;
        } catch(RuntimeException failure) {
            if(journalRetryFailedTick!=now) { journalRetry.failed(now); journalRetryFailedTick=now; }
            var key=FailureText.dedupeKey(failure);
            if(!key.equals(homeRetryWarning))
                org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("HOME roll-forward 的重試寫出失敗，保留 pending 並依 journal 退避重試：sessions={}：{}",pending,
                        FailureText.describe(failure),failure);
            homeRetryWarning=key;
        }
        return true;
    }

    /** recovery tick 對一筆 flushed record 要做的事。 */
    enum RecoveryWork { NONE, RECOVER, RETRY_FLUSH }

    /**
     * RETURNING 一律返還；MEASURED 只在保留式 recovery 已請求時返還與清理。M5 的 COLLAPSING 依 receipt 推導（spec §7.3 的 RETURN_PLAYERS、
     * RELEASE_GEOMETRY），不需要請求；返還與清理都完成（SETTLED）之後沒有返還工作。
     * <p>三個塌縮狀態只要有尚未確認的 roll-forward（返還與清 lease 進度、進入 SEALED、Crossed 等），一律只重試寫出同一份 current
     * （RETRY_FLUSH，以 journal 為單位退避，見 {@link #tick}），不從 flushed 疊寫新進度（spec §6 收斂共通第 2 點、§7；疊寫會讓已返還者倒退，
     * 被 sameAuthority 拒絕）。這是所有 roll-forward 唯一的重試者：塌縮流程與走廊清理在 roll-forward 未確認時只暫停，不自行重寫。
     * M7 的 HOME 列不經這個 switch（{@code flushedRecords()} 只列舊列），由 {@link #tick} 的 HOME 分支以同一個 journal 退避重試；
     * 回程停用防線與終局 owner（{@code HomeRootFence}、{@code HomeClosure}）在 roll-forward 未確認時同樣只排隊或等待，不自行重寫。
     * PASSAGE_READY 與 SEALED 全員已返還、沒有 lease，沒有返還工作。
     */
    static RecoveryWork recoveryWork(SessionRecoveryState journal,SessionRecoveryRecord record,boolean measuredRecoveryRequested) {
        return switch(record.state()) {
            case RETURNING -> RecoveryWork.RECOVER;
            case MEASURED -> measuredRecoveryRequested ? RecoveryWork.RECOVER : RecoveryWork.NONE;
            case COLLAPSING -> journal.rollForwardPending(record.sessionUuid()) ? RecoveryWork.RETRY_FLUSH
                    : MeasuredRecoveryPhase.from(record).released() ? RecoveryWork.NONE : RecoveryWork.RECOVER;
            case PASSAGE_READY, SEALED -> journal.rollForwardPending(record.sessionUuid()) ? RecoveryWork.RETRY_FLUSH : RecoveryWork.NONE;
            case ARMING, SUPERPOSITION -> RecoveryWork.NONE;
        };
    }

    /**
     * H3 q3／q4：未 checked authority 的收斂（candidate 三欄位，以及 M5 restore 類狀態邊的殘留，見 {@link SessionRecoveryState#uncheckedSessions}）。
     * 殘留先隔離（之後的寫出只帶上一份 flushed authority）；隔離 session 再以最後 checked authority 取代 current——flushed 為 ARMING／SUPERPOSITION
     * 時推進為 checked RETURNING，玩家照常返還；RETURNING、MEASURED 與三個塌縮狀態原樣保留 flushed；沒有 flushed authority 時 checked 移除——
     * 並以 checked flush 確認。寫出失敗時保持 dirty，下一 tick 重試；WARN 同原因只記一次。
     */
    private void convergeUnchecked(MinecraftServer owner) {
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        for(var sid : journal.uncheckedSessions()) if(journal.quarantine(sid))
            logger.warn("recovery 發現未 checked authority 殘留（candidate 或 M5 restore 類寫入），隔離 session={}：之後的寫出只帶上一份 flushed authority，"
                    +"並收斂為該 flushed 狀態（ARMING／SUPERPOSITION 推進為 checked RETURNING，其餘原樣保留；沒有 flushed 時 checked 移除）",sid);
        var pages=CorridorPageManager.forServer(owner);
        var quarantined=journal.quarantinedSessions();
        convergenceFailures.keySet().retainAll(quarantined);
        for(var sid : quarantined) {
            if(pages.operationInProgress(sid)) continue;
            try { converging.put(sid,journal.convergeQuarantined(sid)); convergenceFailures.remove(sid); }
            catch(RuntimeException failure) {
                var cause=FailureText.dedupeKey(failure);
                if(!cause.equals(convergenceFailures.put(sid,cause))) logger.warn("隔離 session 尚無法收斂，維持隔離並於下一 tick 重試：session={}",sid,failure);
            }
        }
        if(converging.isEmpty()) return;
        try { journal.flush(owner); }
        catch(RuntimeException failure) {
            var cause=FailureText.dedupeKey(failure);
            if(!cause.equals(convergenceWarning)) logger.warn("未 checked authority 的收斂寫出失敗，保持 dirty 並於下一 tick 重試：sessions={}",converging.keySet(),failure);
            convergenceWarning=cause; convergenceWarningText=FailureText.describe(failure); return;
        }
        // checked 寫出成功：逐一以 flushed 比對收斂目標，只有 exact 相符才宣告收斂。
        var flushed=journal.allFlushedSessions();
        converging.forEach((sid,target) -> {
            var durable=flushed.get(sid);
            // 收斂對象不限 candidate authority，也包含 M5 restore 類寫入的殘留（uncheckedSessions）。
            if(target.map(record -> record.equals(durable)).orElse(durable==null))
                logger.info("未 checked authority 已收斂：session={} → {}",sid,target.map(record -> "checked "+record.state()).orElse("checked 移除"));
            else logger.warn("收斂寫出成功，但 flushed 與收斂目標不符（之後的寫入已改動該 session）：session={} 目標={} flushed={}",sid,
                    target.map(record -> "checked "+record.state()).orElse("移除"),durable==null ? "ABSENT" : durable.state());
        });
        // 恢復時印顯示文字（describe，含 root cause），不印去重鍵（H3 fix round 1 re-review 的 Nit 1）。
        if(convergenceWarning!=null) logger.info("收斂寫出已恢復（先前原因：{}）",convergenceWarningText);
        converging.clear(); convergenceWarning=null; convergenceWarningText=null;
    }

    /**
     * 該 session 的收斂是否仍未經 checked 寫出確認（隔離中，或已取代 current 但寫出尚未成功）。fail-closed：
     * 依賴「殘留已 checked 移除」的清理（例如釋放 chamber）必須等它回 false。
     */
    public boolean convergencePending(UUID session) {
        requireServer(server);
        return converging.containsKey(session) || journal.quarantinedSessions().contains(session);
    }

    public boolean returnComplete(UUID session) {
        requireServer(server);
        return CorridorPageManager.forServer(server).releaseComplete(session);
    }

    /** 艙內落點的挑選（1.3.3 S12）；入場失敗的回復也用這一份，同一個人一趟只清一次。 */
    public ReturnLanding landings() { requireServer(server); return landings; }

    public void requestMeasuredRecovery(UUID session) {
        requireServer(server);
        CorridorPageManager.forServer(server).requestMeasuredRecovery(session);
    }

    /** 保留式清理是否真的完成（record 已 DORMANT／SETTLED，而且走廊 space 已釋放），見 {@link CorridorPageManager#measuredRecoveryComplete}。 */
    public boolean measuredRecoveryComplete(UUID session) {
        requireServer(server);
        return CorridorPageManager.forServer(server).measuredRecoveryComplete(session);
    }

    public void detach(MinecraftServer owner) {
        requireServer(owner); joinTicks.clear(); disconnected.clear(); disconnectWarnings.clear(); failures.clear(); returnTicks.clear(); moveWarnings.clear();
        landingWarnings.clear();
        corrections.clear(); converging.clear(); convergenceFailures.clear(); convergenceWarning=null; convergenceWarningText=null;
        journalRetry.reset(); journalRetryFailedTick=Integer.MIN_VALUE; homeRetryWarning=null;
        homeReturnTicks.clear(); homeFailures.clear(); homeMoveWarnings.clear(); homeLandingWarnings.clear(); giveUp.clear();
        if(active==this) active=null;
    }

    private void recover(SessionRecoveryRecord initial) throws IOException {
        var source=sourceAuthority.test(initial) ? server.getWorld(RegistryKey.of(RegistryKeys.WORLD,initial.origin().worldKey())) : null;
        if(source==null) {
            finishWithoutChamber(initial.sessionUuid(),initial.participants(),pages -> {
                if(initial.state()==SessionState.MEASURED || initial.state()==SessionState.COLLAPSING) pages.releaseMeasured(initial.sessionUuid());
                else pages.release(initial.sessionUuid());
            });
            return;
        }
        giveUp.chamberMissing(initial.sessionUuid(),false,server.getTicks());
        var frame=new ChamberFrame(initial.origin().controllerPos(),initial.origin().facing());
        var positions=new LinkedHashMap<UUID,Vec3d>();
        initial.participants().forEach(person -> positions.put(person.playerUuid(),person.sourcePosition()));
        var record=initial;
        for(var person : initial.participants()) {
            if(person.returned() || joinTicks.containsKey(person.playerUuid())) continue;
            var player=server.getPlayerManager().getPlayer(person.playerUuid());
            if(player==null || player.isRemoved()) continue;
            var marker=new PlayerRecoveryCheckpoint(record.sessionUuid(),record.restoreEntryEffectOnReturn()
                    ? PlayerRecoveryCheckpoint.AppliedPolicy.RESTORE_ENTRY : PlayerRecoveryCheckpoint.AppliedPolicy.KEEP_CURRENT);
            var access=(PlayerRecoveryCheckpointAccess)player;
            var previous=access.quantumchamber$getRecoveryCheckpoint();
            boolean applyMarker=shouldApplyMarker(marker,previous);
            // R2 M6、1.3.3 S12：落點避開碰撞與會傷人的方塊；整座艙都不安全時清一次，清過仍沒有才沿用預設的地板 slot 並記一次 WARN。
            var landing=inside(player,source,frame) ? null : landings.player(record.sessionUuid(),source,frame,positions,person.playerUuid());
            if(landing!=null && !landing.safe()) warnLandingBlocked(record.sessionUuid(),person.playerUuid(),source);
            if(landing!=null && !transfers.move(player,source,landing.position(),Vec3d.ZERO,person.yaw(),person.pitch())
                    || !inside(player,source,frame)) {
                // 原生 move 可能回報 pose 未確認但人已在原艙內（玩家的速度不比，1.4.0 W5-1）；這是下一 tick 自然接續的暫態，
                // 只有嘗試後仍不在原艙 interior 才是真的移動失敗而記 WARN。
                if(!inside(player,source,frame)) warnMovePending(record.sessionUuid(),person.playerUuid(),source);
                continue;
            }
            if(!sourceAuthority.test(record)) continue;
            if(applyMarker) {
                if(record.restoreEntryEffectOnReturn()) {
                    var effect=StatusEffectInstance.fromNbt(person.quantumStateSnapshot());
                    if(effect==null || !effect.getEffectType().equals(ModEffects.QUANTUM_STATE)) throw new IOException("來源 QuantumState snapshot 不合法");
                    player.removeStatusEffect(ModEffects.QUANTUM_STATE); player.addStatusEffect(effect);
                    if(!person.quantumStateSnapshot().equals(player.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt()))
                        throw new IOException("完整來源效果尚未還原");
                }
                access.quantumchamber$setRecoveryCheckpoint(marker);
            }
            PlayerCheckpointStore.saveAndVerify(server,player,Optional.of(marker));
            if(!inside(player,source,frame) || !sourceAuthority.test(record)) continue;
            record=returnedRecord(record,person.playerUuid());
            journal.put(record); journal.flush(server);
            var warned=moveWarnings.get(record.sessionUuid()); if(warned!=null) warned.remove(person.playerUuid());
        }
        var pages=CorridorPageManager.forServer(server);
        var pins=pages.returnEntityPins(record.sessionUuid());
        if(pins.isEmpty()) return;
        var corridor=server.getWorld(SuperpositionWorld.KEY);
        for(var id : pins.get()) {
            var entity=corridor.getEntity(id);
            if(entity==null || entity instanceof ServerPlayerEntity) return;
            var position=landings.entity(record.sessionUuid(),source,frame,entity);
            if(!ChamberOccupantService.contains(ChamberGeometry.interiorBox(frame),entity.getBoundingBox().offset(position.subtract(entity.getPos())))
                    || !sourceAuthority.test(record) || !transfers.move(entity,source,position,Vec3d.ZERO,entity.getYaw(),entity.getPitch())) return;
            source.getEntity(id).removeCommandTag("quantumchamber_session:"+record.sessionUuid());
        }
        if(record.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned)) {
            // MEASURED 與 COLLAPSING 保留收據：走保留式清理（spec §13.2），清完仍保留 record；RETURNING 走一般 release（移除 record）。
            if(record.state()==SessionState.MEASURED || record.state()==SessionState.COLLAPSING) pages.releaseMeasured(record.sessionUuid());
            else pages.release(record.sessionUuid());
        }
    }

    /** 返還移動未確認時保留 pending 並於下一 tick 重試；同一 session 的同一玩家只記一次 WARN，成功返還或 record 消失後才重置。 */
    private void warnMovePending(UUID session,UUID player,ServerWorld source) {
        if(moveWarnings.computeIfAbsent(session,ignored -> new HashSet<>()).add(player))
            org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("返還移動尚未確認，保留 pending 並於下一 tick 重試：session={} player={} source={}",
                    session,player,source.getRegistryKey().getValue());
    }

    /** 原艙內沒有安全的返還落點、沿用預設地板 slot 時記 WARN；同一 session 的同一玩家只記一次（與移動失敗的去重相同的重置時機）。 */
    private void warnLandingBlocked(UUID session,UUID player,ServerWorld source) {
        if(landingWarnings.computeIfAbsent(session,ignored -> new HashSet<>()).add(player))
            org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("原艙內沒有安全的返還落點，沿用預設地板落點：session={} player={} source={}",
                    session,player,source.getRegistryKey().getValue());
    }

    private boolean inside(ServerPlayerEntity player,ServerWorld source,ChamberFrame frame) {
        return player.getServerWorld()==source && source.getEntity(player.getUuid())==player
                && server.getPlayerManager().getPlayer(player.getUuid())==player
                && ChamberOccupantService.contains(ChamberGeometry.interiorBox(frame),player.getBoundingBox());
    }

    /** 同一 session 的 marker 是已套用政策的收據；不同 policy 不可重解釋。 */
    static boolean shouldApplyMarker(PlayerRecoveryCheckpoint expected,Optional<PlayerRecoveryCheckpoint> previous) throws IOException {
        if(previous.isPresent() && previous.get().sessionUuid().equals(expected.sessionUuid()) && !previous.get().equals(expected))
            throw new IOException("同 session marker policy 不符");
        return !previous.equals(Optional.of(expected));
    }

    private SessionRecoveryRecord recordFor(UUID player) { return recordFor(journal,player); }

    /**
     * 依玩家找仍佔用他的 session（spec §5 的 {@link SessionRecoveryState#occupies}；塌縮狀態依 §6 的 collapse view）。DORMANT、PASSAGE_READY、
     * SEALED 與塌縮狀態的已返還參與者不算，所以玩家同時是 SEALED A 的已返還參與者與活動 B 的參與者時只會找到 B。由於唯一性規則，最多一筆。
     */
    static SessionRecoveryRecord recordFor(SessionRecoveryState journal,UUID player) {
        return journal.flushedRecords().values().stream()
                .map(record -> record.state().collapseState() ? journal.collapseView(record.sessionUuid()).orElse(record) : record)
                .filter(record -> SessionRecoveryState.occupies(record,player)).findFirst().orElse(null);
    }

    private void markReturning(SessionRecoveryRecord record) {
        if(record.state()==SessionState.MEASURED) { requestMeasuredRecovery(record.sessionUuid()); return; }
        // COLLAPSING 的返還由 receipt 推導（recoveryWork），斷線不寫入；PASSAGE_READY 與 SEALED 不寫入（spec §12、§13.2）。
        if(record.state()==SessionState.RETURNING || record.state().collapseState()) return;
        var pages=CorridorPageManager.forServer(server);
        pages.exclusiveOperation(record.sessionUuid(),() -> {
            journal.put(record.withProgress(record.participants(),pages.heldLeases(record),SessionState.RETURNING,record.restoreEntryEffectOnReturn()));
            journal.flush(server); return null;
        });
    }

    private void requireServer(MinecraftServer owner) {
        if(owner!=server || !owner.isOnThread()) throw new IllegalStateException("recovery 必須使用同一 server thread");
    }

    static SessionRecoveryRecord returnedRecord(SessionRecoveryRecord record,UUID player) {
        // COLLAPSING 的返還進度是 roll-forward 類寫入（spec §6），經一般 put 寫入。
        if(record.state()!=SessionState.RETURNING && record.state()!=SessionState.MEASURED && record.state()!=SessionState.COLLAPSING)
            throw new IllegalArgumentException("只有返還中的 session 可更新玩家 checkpoint 進度");
        if(record.participants().stream().noneMatch(person -> person.playerUuid().equals(player)))
            throw new IllegalArgumentException("玩家不屬於凍結 cohort");
        var people=record.participants().stream().map(person -> person.playerUuid().equals(player)
                ? new SessionRecoveryRecord.Participant(person.playerUuid(),person.sourcePosition(),person.sourceVelocity(),person.yaw(),person.pitch(),
                    person.quantumStateSnapshot(),true) : person).toList();
        return record.withProgress(people,record.spaceLeases(),record.state(),record.restoreEntryEffectOnReturn());
    }

    // ---- M7 HOME（T5-2）：未選定的 RETURNING 只回 exact B ----

    /**
     * 未選定 HOME RETURNING 的返還（spec §6 :186、§9 :227、§10 :297）：與 legacy 迴圈同樣在入場／rollback 的下一個 tick 才開始；只處理走廊 space 仍在、
     * checked 與 current 一致、沒有待確認 roll-forward 的列（開服接手屬 T5-5）。寫出失敗時與 legacy 共用 journal 退避。
     * @return 本 tick 有 HOME 返還進度的 roll-forward 尚未確認
     */
    private boolean recoverHomeRows(MinecraftServer owner,CorridorPageManager pages,int now) {
        var flushed=journal.allFlushedSessions();
        homeReturnTicks.keySet().retainAll(flushed.keySet()); homeFailures.keySet().retainAll(flushed.keySet());
        homeMoveWarnings.keySet().retainAll(flushed.keySet()); homeLandingWarnings.keySet().retainAll(flushed.keySet());
        boolean outstanding=false;
        for(var row : flushed.values()) {
            // T5-4（C12）：同一條返還引擎也處理選定之後的 MEASURED／COLLAPSING（保留式返還，列保留）。
            if(!(row instanceof HomeSessionRecord home) || !homeReturning(home)) continue;
            var sid=home.sessionUuid();
            if(pages.operationInProgress(sid) || !pages.hasReservation(sid) || journal.rollForwardPending(sid)
                    || journal.quarantinedSessions().contains(sid) || !home.equals(journal.allSessions().get(sid))) continue;
            if(now<=homeReturnTicks.computeIfAbsent(sid,ignored -> now)) continue;
            try {
                recoverHome(home); homeFailures.remove(sid);
                // T5-3 Step 0（品質 M-8）：返還進度的 roll-forward 寫出未確認（ROLL_FORWARD_PENDING，recoverHome 正常返回、current 帶著這筆進度）時，
                // 與寫出丟出例外相同記一次 journal 退避；同一個 tick 的 retryHomeRollForward 不再立刻重寫。
                if(journal.rollForwardPending(sid)) {
                    outstanding=true;
                    if(journalRetryFailedTick!=now) { journalRetry.failed(now); journalRetryFailedTick=now; }
                }
            }
            catch(IOException | RuntimeException failure) {
                if(journal.rollForwardPending(sid)) {
                    outstanding=true;
                    if(journalRetryFailedTick!=now) { journalRetry.failed(now); journalRetryFailedTick=now; }
                }
                var key=FailureText.dedupeKey(failure);
                if(!key.equals(homeFailures.put(sid,key)))
                    org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("HOME 返回 B 保留 pending，下一 tick 重試：session={}：{}",sid,FailureText.describe(failure),failure);
            }
        }
        return outstanding;
    }

    /**
     * 把未返還的參與者原生移回 exact B 的艙內、checkpoint，再逐人 checked 記 Returned；之後送回走廊裡的受管實體，全員返還後交走廊收尾（HOME checkpoint 與 checked 移除）。
     * exact B 不可用（世界或宇宙不是 live、端點核對不是 VALID）時不動任何人、保持托管，絕不改送 A、spawn 或其他宇宙（spec §9.2 :271）。
     * HOME 的 RestoreEntryEffectOnReturn 固定 0：一律保留目前藥效（不退款、不還原入場快照）。
     */
    private void recoverHome(HomeSessionRecord initial) throws IOException {
        var world=exactEntry(initial);
        var sid=initial.sessionUuid();
        if(world==null || !entryValid(initial)) {
            finishWithoutChamber(sid,initial.participants(),pages -> { if(initial.selected()) pages.releaseHomeMeasured(sid); else pages.releaseHome(sid); });
            return;
        }
        giveUp.chamberMissing(sid,false,server.getTicks());
        var frame=new ChamberFrame(initial.entryEndpoint().controllerPos(),initial.entryEndpoint().facing());
        var positions=new LinkedHashMap<UUID,Vec3d>();
        initial.participants().forEach(person -> positions.put(person.playerUuid(),person.sourcePosition()));
        var record=initial;
        for(var person : initial.participants()) {
            if(person.returned() || joinTicks.containsKey(person.playerUuid())) continue;
            var player=server.getPlayerManager().getPlayer(person.playerUuid());
            // T5-4（使用者 2026-11-25「照原版，記為已知行為」）：死亡中的玩家不移動、不記 Returned，等他照原版重生之後再送回 exact B。
            if(player==null || player.isRemoved() || !player.isAlive()) continue;
            var marker=new PlayerRecoveryCheckpoint(sid,PlayerRecoveryCheckpoint.AppliedPolicy.KEEP_CURRENT);
            var access=(PlayerRecoveryCheckpointAccess)player;
            boolean applyMarker=shouldApplyMarker(marker,access.quantumchamber$getRecoveryCheckpoint());
            var landing=inside(player,world,frame) ? null : landings.player(sid,world,frame,positions,person.playerUuid());
            if(landing!=null && !landing.safe()) warnOnce(homeLandingWarnings,sid,person.playerUuid(),"B 艙內沒有安全的返還落點，沿用預設地板落點");
            if(landing!=null && !transfers.move(player,world,landing.position(),Vec3d.ZERO,person.yaw(),person.pitch())
                    || !inside(player,world,frame)) {
                if(!inside(player,world,frame)) warnOnce(homeMoveWarnings,sid,person.playerUuid(),"返回 B 的移動尚未確認，保留 pending 並於下一 tick 重試");
                continue;
            }
            if(!entryValid(record)) continue;
            if(applyMarker) access.quantumchamber$setRecoveryCheckpoint(marker);
            PlayerCheckpointStore.saveAndVerify(server,player,Optional.of(marker));
            if(!inside(player,world,frame) || !entryValid(record)) continue;
            var next=returnedHome(record,person.playerUuid());
            var expected=record;
            // T5-4 Step 0（T5-2 規格 M-2，spec §9.1）：返還進度的 checked 寫入在該 SID 的 session operation guard 內（呼叫前 recoverHomeRows 已核對 guard 未被占）。
            var result=CorridorPageManager.forServer(server).exclusiveOperation(sid,() -> journal.commitHomeRollForward(server,expected,next));
            // 寫出未確認：current 帶著這筆進度，只由 journal 退避重試同一份寫出（retryHomeRollForward），這裡不從 flushed 疊寫。
            if(result.status()==SessionRecoveryState.CommitResult.Status.ROLL_FORWARD_PENDING) return;
            if(!result.committed()) throw new IllegalStateException("HOME 返還進度尚未 checked："+result.status(),result.failure().orElse(null));
            record=next;
            var warned=homeMoveWarnings.get(sid); if(warned!=null) warned.remove(person.playerUuid());
        }
        var pages=CorridorPageManager.forServer(server);
        var pins=pages.returnEntityPins(sid);
        if(pins.isEmpty()) return;
        var corridor=server.getWorld(SuperpositionWorld.KEY);
        for(var id : pins.get()) {
            var entity=corridor.getEntity(id);
            if(entity==null || entity instanceof ServerPlayerEntity) return;
            var position=landings.entity(sid,world,frame,entity);
            if(!ChamberOccupantService.contains(ChamberGeometry.interiorBox(frame),entity.getBoundingBox().offset(position.subtract(entity.getPos())))
                    || !entryValid(record) || !transfers.move(entity,world,position,Vec3d.ZERO,entity.getYaw(),entity.getPitch())) return;
            world.getEntity(id).removeCommandTag("quantumchamber_session:"+sid);
        }
        if(record.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned)) {
            // 未選定：移除列（T5-2）；選定：保留式清理，列保留（T5-4，C12）。
            if(record.selected()) pages.releaseHomeMeasured(sid);
            else pages.releaseHome(sid);
        }
    }

    /**
     * 返還引擎的範圍（T5-4，C12）：未選定的 RETURNING，或選定之後、租約仍在的 MEASURED／COLLAPSING。
     * <p>T5-4 fix1（品質 M-10）：與 {@code CorridorPageManager.homeReturnable} 刻意不同——這裡也決定凍結與返還，所以 Selected 另要求租約非空：清 lease 之後的
     * DORMANT（全員已返還、空租約）不凍結、不占玩家（spec §6 :189）；走廊那一側只在 space 還在時使用，租約由呼叫端自己核。
     */
    static boolean homeReturning(HomeSessionRecord home) {
        if(!home.selected()) return home.state()==SessionState.RETURNING;
        return (home.state()==SessionState.MEASURED || home.state()==SessionState.COLLAPSING) && !home.spaceLeases().isEmpty();
    }

    /** exact live B：Entry 的 world key 存在，而且是該宇宙目前的 active world；否則 null（不猜另一個 B）。 */
    private ServerWorld exactEntry(HomeSessionRecord row) {
        var world=server.getWorld(RegistryKey.of(RegistryKeys.WORLD,row.entryEndpoint().worldKey()));
        return world!=null && dev.quantumchamber.universe.UniverseLifecycleService.resolveActive(server,row.entryEndpoint().universeId()).orElse(null)==world
                ? world : null;
    }

    private boolean entryValid(HomeSessionRecord row) {
        try { return dev.quantumchamber.collapse.HomeEndpointAuthority.inspectEntry(server,row.entryEndpoint())
                == dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus.VALID; }
        catch(RuntimeException unreadable) { return false; }
    }

    /** 依玩家找仍佔用他的 HOME 列（{@link SessionRecoveryState#occupies}，flushed）；由於唯一性規則最多一筆。 */
    static HomeSessionRecord homeRecordFor(SessionRecoveryState journal,UUID player) {
        for(var row : journal.allFlushedSessions().values())
            if(row instanceof HomeSessionRecord home && SessionRecoveryState.occupies(home,player)) return home;
        return null;
    }

    /**
     * 斷線：未選定的 ARMING／SUPERPOSITION 以 checked restore CAS 轉 RETURNING（只回 B）；RETURNING 已在返還。已選定的 MEASURED／COLLAPSING 不轉 RETURNING、不撤銷選擇：
     * 列保留，離線者由保留式返還引擎在他 JOIN 的下一個 tick 送回 exact B（spec §8 :207）。
     */
    private void markHomeReturning(HomeSessionRecord home) {
        if(home.state()!=SessionState.ARMING && home.state()!=SessionState.SUPERPOSITION
                || home.selected()) return;
        var sid=home.sessionUuid();
        if(!home.equals(journal.allSessions().get(sid))) throw new IllegalStateException("HOME 列有未確認的寫入，斷線返還稍後重試：session="+sid);
        CorridorPageManager.forServer(server).exclusiveOperation(sid,() -> {
            var result=journal.commitHomeRestore(server,home,home.withState(SessionState.RETURNING));
            if(!result.committed()) throw new IllegalStateException("HOME 斷線返還尚未 checked："+result.status(),result.failure().orElse(null));
            return null;
        });
    }

    static HomeSessionRecord returnedHome(HomeSessionRecord record,UUID player) {
        if(!homeReturning(record)) throw new IllegalArgumentException("只有返還中的 HOME 列（未選定 RETURNING，或選定的 MEASURED／COLLAPSING）可更新玩家返還進度");
        if(record.participants().stream().noneMatch(person -> person.playerUuid().equals(player))) throw new IllegalArgumentException("玩家不屬於凍結 cohort");
        var people=record.participants().stream().map(person -> person.playerUuid().equals(player)
                ? new SessionRecoveryRecord.Participant(person.playerUuid(),person.sourcePosition(),person.sourceVelocity(),person.yaw(),person.pitch(),
                    person.quantumStateSnapshot(),true) : person).toList();
        return record.withProgress(people);
    }

    /**
     * 1.3.3 S8：走廊救援把已返還的參與者送回艙時的落點，與返還用同一套挑選（{@link ReturnLanding}；同一個人一趟只清一次）。清過仍沒有安全的位置時為空，由救援改送重生點。
     */
    static Optional<Vec3d> rescueSpot(UUID session,ServerWorld world,ChamberFrame frame,UUID player,Vec3d sourcePosition) {
        if(active==null || active.server!=world.getServer()) return Optional.empty();
        var landing=active.landings.player(session,world,frame,Map.of(player,sourcePosition),player);
        return landing.safe() ? Optional.of(landing.position()) : Optional.empty();
    }

    /**
     * 1.3.3 S10：要送回去的艙核對不過（控制器或登記不在、世界不在）時的收尾。艙連續不可用滿同一個上限（5 分鐘）才走這裡，短暫核對不過照舊只是等；還有人沒返還也只是等
     * （{@link ReturnGiveUp} 滿上限會把他記為已返還）。全員都已返還之後，走廊裡的掉落物沒有艙可以送，改送主世界出生點（不讓它們隨走廊清掉），再照正常流程釋放走廊
     * （{@code release}）。走廊裡還有這趟的玩家時先等走廊救援把他送走。
     */
    private void finishWithoutChamber(UUID sid,List<SessionRecoveryRecord.Participant> people,java.util.function.Consumer<CorridorPageManager> release) {
        if(!giveUp.chamberMissing(sid,true,server.getTicks()) || people.stream().anyMatch(person -> !person.returned())) return;
        var pages=CorridorPageManager.forServer(server);
        var pins=pages.returnEntityPins(sid);
        if(pins.isEmpty()) return;
        var corridor=server.getWorld(SuperpositionWorld.KEY); var overworld=server.getOverworld();
        var spot=overworld.getSpawnPos().toBottomCenterPos();
        for(var id : pins.get()) {
            var entity=corridor.getEntity(id);
            if(entity==null || entity instanceof ServerPlayerEntity
                    || !transfers.move(entity,overworld,spot,Vec3d.ZERO,entity.getYaw(),entity.getPitch())) return;
            overworld.getEntity(id).removeCommandTag("quantumchamber_session:"+sid);
        }
        if(!pins.get().isEmpty()) org.slf4j.LoggerFactory.getLogger("quantumchamber").info("返還的艙已不可用，走廊裡的 {} 個掉落物改送主世界出生點：session={}",pins.get().size(),sid);
        release.accept(pages);
    }

    private static void warnOnce(Map<UUID,Set<UUID>> warned,UUID session,UUID player,String message) {
        if(warned.computeIfAbsent(session,ignored -> new HashSet<>()).add(player))
            org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("{}：session={} player={}",message,session,player);
    }
}
