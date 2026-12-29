package dev.quantumchamber.superposition;

import dev.quantumchamber.chamber.*;
import dev.quantumchamber.corridor.*;
import dev.quantumchamber.persistence.*;
import dev.quantumchamber.transfer.*;
import dev.quantumchamber.registry.ModEffects;
import java.util.*;
import java.io.IOException;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.registry.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.*;

/** 真共享入場 gateway；來源 tickets 與交易協調，不擁有走廊 tick／allocator。 */
public final class SuperpositionSessionManager implements ChamberSessionGateway {
    private static boolean initialized;
    private static final ChunkTicketType<UUID> SOURCE_TICKET=ChunkTicketType.create("quantumchamber_source",Comparator.comparing(UUID::toString));
    sealed interface Owner permits SuperpositionSession, Provisional, HomeRuntime, HomeResume {}
    private static final class Provisional implements Owner {
        final UUID sid;
        final int claimedAt;
        boolean valid = true;
        boolean warned;
        Provisional(UUID sid,int claimedAt) { this.sid = sid; this.claimedAt=claimedAt; }
    }
    /**
     * M7 T5-4：點 HOME 門的選門請求（spec §4.2）：原互動的玩家 UUID 與實體、走廊世界、門格、點門當下的門定位（DoorKey、owner MappingRef、current epoch）、受理的 tick 與
     * A 的 SELECT_CHECK 票。只用一次。
     */
    private record HomeSelectRequest(UUID player,ServerPlayerEntity instance,ServerWorld world,BlockPos pos,CorridorPageManager.HomeDoorHit hit,int requestedAt,
            dev.quantumchamber.collapse.HomeRootTickets.Lease lease) {}
    /** B 的資格與投影權威都已核對：Entry 是 exact B，Root 是同一個 Chamber 的 canonical 主世界 ORIGIN。 */
    private record HomeEntryCheck(HomeSessionRecord.EntryEndpoint endpoint,ChamberOriginAuthority root) {}
    /**
     * M7 HOME 的 runtime 入場交易（T5-2，比照 {@link SuperpositionSession}）：恢復權威仍在 checked journal。來源是 exact B，所以與 legacy runtime 分開型別，
     * legacy 的 {@link #runtime}／{@link #activeSessions} 看不到它。
     */
    static final class HomeRuntime implements Owner {
        final ServerWorld entryWorld;
        final ChamberControllerBlockEntity controller;
        final ChamberFrame frame;
        final QuantumEffectTransaction effects;
        final CorridorPageManager.PreparedMappings prepared;
        final HomeSessionRecord initial;
        SessionState state=SessionState.ARMING;
        /** 本 session 已嘗試原生移動的參與者；ARMING rollback 只拉回這些人或目前真的在走廊世界的人。 */
        final Set<UUID> moveAttempted=new HashSet<>();
        /**
         * M7 T5-4：等待 A 的 SELECT_CHECK 票 FULL 的選門請求（同 SID 最多一份；只在本 server instance、記憶體中）。不是 null 的期間就是 HOME 占住（M8 spec 3.3、D-10）：
         * 受理時設定，這次請求不論怎麼結束都清掉；期間其他門都不受理。
         */
        HomeSelectRequest select;
        /** M7 T7-2（設計稿 8.1）：目前的選門請求已對點門者送過「正在檢查原艙…」（每個請求一次；受理新請求時重設）。 */
        boolean selectCheckingNotified;
        HomeRuntime(ServerWorld entryWorld,ChamberControllerBlockEntity controller,ChamberFrame frame,QuantumEffectTransaction effects,
                CorridorPageManager.PreparedMappings prepared,HomeSessionRecord initial) {
            this.entryWorld=entryWorld; this.controller=controller; this.frame=frame; this.effects=effects; this.prepared=prepared; this.initial=initial;
        }
    }
    /**
     * M7 T5-5：開服接手（attach）時需要 B 的 checked HOME 列的唯一 owner（spec §6 :180，沿 {@link #sessions} 的 Chamber UUID key）；T6 起，DORMANT 續行等沒有 owner 的提交
     * 之後也由 {@link #adoptHomeSource} 登記（{@code convert=false}）。不建 {@link HomeRuntime}（它需要 {@code startHome} 才有的 B Controller、藥效交易與 PreparedMappings）；
     * busy 仍來自 journal。第一個 tick 起由 {@link #resumeHomes} 把未選定的 ARMING／SUPERPOSITION 轉 RETURNING（{@code convert}）、在 exact live B 出現之後取 Entry=B 來源票；
     * 返還、清理與 checkpoint 沿用既有引擎；{@link #finishResumedHomes} 收尾（ack、釋票、移除自己）。
     * <p>T6 契約（T6 設計稿 2.6）：T6 不取代 {@link #sessions} 的值，B 來源票的唯一 owner 仍是本 manager。HomePassage 經下列方法要求登記或釋放：
     * <ul>
     * <li>{@link #adoptHomeSource}：HomePassage 提交 COLLAPSING 之後呼叫。已有同一個 SID 的 owner（live 的 {@link HomeRuntime} 或本類）時沿用，沒有時登記本類；exact live B
     *     已存在就立刻取票。{@link #homeTickets} 裡以 SID 為 key 的票原地沿用，不先釋放再取（spec §7 :203「不雙重取得」）。</li>
     * <li>釋放沿用現行：列移除、選定的 MEASURED DORMANT、SEALED 時由 {@link #finishResumedHomes} 收尾；T6-6 起 live runtime 在 SEALED 時也釋放（{@link #releaseDormantHomeRuntimes}）。</li>
     * <li>T6-6（設計稿 7.4）：返還中的列遇到 B 端點持久失效時，{@link #boundInvalidHomeEntries} 釋放 B 來源票並依退避重取（{@link #resumeHomes} 在那段期間不取）。</li>
     * </ul>
     */
    static final class HomeResume implements Owner {
        final UUID sid, chamber;
        final HomeSessionRecord.EntryEndpoint entry;
        final boolean convert;
        /** exact live B 解析不到（托管等待）時，本 instance 只記一次 WARN。 */
        boolean pendingWarned;
        HomeResume(UUID sid,UUID chamber,HomeSessionRecord.EntryEndpoint entry,boolean convert) {
            this.sid=sid; this.chamber=chamber; this.entry=entry; this.convert=convert;
        }
    }
    private static UUID ownerSid(Owner owner) {
        return switch(owner) {
            case Provisional provisional -> provisional.sid;
            case SuperpositionSession runtime -> runtime.initial.sessionUuid();
            case HomeRuntime home -> home.initial.sessionUuid();
            case HomeResume resume -> resume.sid;
        };
    }
    private final Map<UUID,Owner> sessions=new LinkedHashMap<>();

    private SuperpositionSession runtime(UUID chamber) {
        return sessions.get(chamber) instanceof SuperpositionSession session ? session : null;
    }
    private List<SuperpositionSession> activeSessions() {
        return sessions.values().stream().filter(SuperpositionSession.class::isInstance).map(SuperpositionSession.class::cast).toList();
    }

    /** 已確認的 ARMING 取代暫占。未確認或保留中的寫入繼續占位。 */
    public boolean finishProvisional(MinecraftServer owner,UUID chamber,UUID sid) {
        if (!ownsProvisional(owner,chamber,sid)) return false;
        var checked=journal.allFlushedSessions().get(sid);
        if (!(checked instanceof HomeSessionRecord home) || home.state()!=SessionState.ARMING || !home.chamberUuid().equals(chamber)
                || !home.equals(journal.allSessions().get(sid)) || journal.pendingSessions().containsKey(sid)
                || journal.quarantinedSessions().contains(sid)) return false;
        var token=(Provisional)sessions.get(chamber);
        token.valid=false;
        dev.quantumchamber.collapse.HomeRootTickets.release(owner,sid);
        sessions.remove(chamber,token);
        return true;
    }

    private boolean journalBusy(UUID chamber) {
        var snapshots = List.of(journal.allSessions(),journal.allFlushedSessions(),journal.pendingSessions());
        var quarantine = journal.quarantinedSessions();
        // 未知的隔離列連艙身分也不能確認，先保守擋住所有入場。
        return snapshots.stream().flatMap(rows -> rows.values().stream()).anyMatch(row -> row.chamberUuid().equals(chamber))
                || quarantine.stream().anyMatch(sid -> snapshots.stream().noneMatch(rows -> rows.containsKey(sid)));
    }
    public boolean globalChamberBusy(MinecraftServer owner, UUID chamber) {
        if (owner==null || owner!=server || !owner.isOnThread()) return true;
        try { return sessions.containsKey(chamber) || journalBusy(chamber); }
        catch (RuntimeException unreadable) { return true; }
    }
    public boolean claimProvisional(MinecraftServer owner, UUID chamber, UUID sid) {
        Objects.requireNonNull(chamber); Objects.requireNonNull(sid);
        if (globalChamberBusy(owner,chamber)) return false;
        var pages=CorridorPageManager.forServer(owner);
        if (pages.operationInProgress(sid) || pages.hasReservation(sid) || sessions.values().stream().anyMatch(value -> ownerSid(value).equals(sid))) return false;
        if (journal.allSessions().containsKey(sid) || journal.allFlushedSessions().containsKey(sid)
                || journal.pendingSessions().containsKey(sid) || journal.quarantinedSessions().contains(sid)) return false;
        boolean claimed=pages.exclusiveOperation(sid,() -> sessions.putIfAbsent(chamber,new Provisional(sid,owner.getTicks()))==null);
        // M7 spec §2 [R3]：A 自 B 暫占起受保護；撤銷舊的斷電協調結果，之後的協調看到 BUSY 不會再判 OFF。
        if (claimed) ChamberProtectionService.get().revokeReconciliation(chamber);
        return claimed;
    }
    /** 同艙另一端的回程暫占（尚未 checked ARMING）。 */
    public boolean provisionalClaimed(MinecraftServer owner, UUID chamber) {
        return owner==server && owner.isOnThread() && sessions.get(chamber) instanceof Provisional p && p.valid;
    }
    public boolean ownsProvisional(MinecraftServer owner, UUID chamber, UUID sid) {
        return owner==server && owner.isOnThread() && sessions.get(chamber) instanceof Provisional p && p.valid && p.sid.equals(sid);
    }
    public void cancelProvisional(MinecraftServer owner, UUID chamber, UUID sid) {
        if (owner!=server || !owner.isOnThread()) throw new IllegalStateException("必須在原 server thread 取消暫占");
        if (!(sessions.get(chamber) instanceof Provisional p) || !p.sid.equals(sid)) return;
        p.valid=false;
        dev.quantumchamber.collapse.HomeRootTickets.release(owner,sid);
        if (!CorridorPageManager.forServer(owner).hasReservation(sid)) {
            try { if (!journalBusy(chamber)) sessions.remove(chamber,p); }
            catch (RuntimeException unreadable) { /* journal 恢復後重新確認。 */ }
        }
    }
    @Override public Presence localPresence(ServerWorld world, net.minecraft.util.math.BlockPos pos) {
        var owner=world.getServer();
        if (owner!=server || !owner.isOnThread() || owner.getWorld(world.getRegistryKey())!=world) return Presence.UNKNOWN;
        var chunk=world.getChunkManager().getWorldChunk(pos.getX()>>4,pos.getZ()>>4);
        if (chunk==null) return Presence.UNKNOWN;
        if (!(chunk.getBlockEntity(pos) instanceof ChamberControllerBlockEntity controller)) return Presence.NONE;
        if (controller.instanceKind()==ChamberInstanceKind.PROJECTION) {
            var id=ChamberCollapsePort.projections().entryChamber(world,controller);
            if (id.isEmpty()) return Presence.NONE;
            try {
                for (var row:journal.allFlushedSessions().values()) if (row instanceof HomeSessionRecord h
                        && h.chamberUuid().equals(id.get()) && h.entryEndpoint().worldKey().equals(world.getRegistryKey().getValue())
                        && h.entryEndpoint().controllerPos().equals(pos)) {
                    if (!h.equals(journal.allSessions().get(h.sessionUuid())) || journal.quarantinedSessions().contains(h.sessionUuid())) return Presence.UNKNOWN;
                    return switch(h.state()) {
                        case ARMING -> Presence.ARMING;
                        case SUPERPOSITION, MEASURED -> Presence.ACTIVE;
                        case RETURNING -> Presence.RETURNING;
                        case COLLAPSING, SEALED -> Presence.COLLAPSE;
                        case PASSAGE_READY -> h.home().stopReason().isPresent()
                                || h.home().closeIntent() instanceof HomeSessionRecord.Close
                                || owner.getOverworld().getTime()>=h.home().passageExpiresAtGameTime()
                                ? Presence.COLLAPSE : Presence.PASSAGE;
                    };
                }
                return globalChamberBusy(owner,id.get()) ? Presence.BUSY : Presence.NONE;
            } catch (RuntimeException unreadable) { return Presence.UNKNOWN; }
        }
        return controller.chamberUuid()==null ? Presence.NONE : presence(owner,controller.chamberUuid());
    }
    /**
     * checked ARMING 之後清當站的重試記號（M8 spec 7.8）：出發時 A 不合格或檢查逾時設下（投影艙電路 spec 4.4）；其他清除點是當站實際斷電與玩家親手關門。記號只擋協調器再試，不是權威，
     * 所以寫入丟出時只記 WARN，不影響已入場的旅程。
     */
    private void clearEntryRetry(ChamberControllerBlockEntity controller) {
        try { if(!controller.isRemoved()) ChamberPowerCoordinator.releaseEntryRetry(controller); }
        catch(RuntimeException failure) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("投影艙的舊重試記號沒有清除，不影響這次入場：{}",FailureText.describe(failure),failure);
        }
    }
    /** M7 T7-2（設計稿 8.1）：原艙的檢查結果 → 提示原因（chamber 不 import collapse，對應寫在這裡）。UNKNOWN 依 spec §7 :198 當成檢查逾時；READY 不是拒絕。 */
    static M7HomeFeedback.Reason rootReason(dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus status) {
        return switch(status) {
            case LOW -> M7HomeFeedback.Reason.ROOT_UNPOWERED;
            case DISABLED -> M7HomeFeedback.Reason.ROOT_DISABLED;
            case DESTROYED, IDENTITY_MISMATCH -> M7HomeFeedback.Reason.ROOT_DESTROYED;
            case INVALID_STRUCTURE -> M7HomeFeedback.Reason.ROOT_INVALID;
            case UNKNOWN -> M7HomeFeedback.Reason.CHECK_TIMEOUT;
            case READY -> throw new IllegalArgumentException("READY 不是拒絕原因");
        };
    }
    private final Map<UUID,SourceTicket> tickets=new LinkedHashMap<>();
    private final SessionTransferService transfers=new SessionTransferService();
    private MinecraftServer server;
    private SessionRecoveryState journal;
    private SessionRecoveryManager recovery;
    private CorridorRepositionService reposition;
    /** 1.3.3 S8：走廊救援（計時只在記憶體；attach 時建立、detach 時丟掉）。 */
    private dev.quantumchamber.persistence.CorridorStrayRescue rescue;
    private int lastTick=Integer.MIN_VALUE;
    private String checkpointWarning;
    // 初始 ARMING 未能 checked 落盤而放棄入場時，各 chamber 已記 WARN 的原因；同一 chamber 同一原因（去重鍵）只記一次。
    private final Map<UUID,AbandonWarning> abandonWarnings=new HashMap<>();
    // 初始 authority 從未 checked、放棄入場失敗而改走 fail 的 session → 取消 reservation 失敗時已記 WARN 的去重鍵（尚未失敗為 null）。
    private final Map<UUID,String> abandonPending=new LinkedHashMap<>();
    // cancelPrepared 已成功、retire 尚未成功的初始 reservation；重試時只做 retire（cancelPrepared 不可重做）。
    private final Map<UUID,CorridorPageManager.RetiredMappings> retiredInitial=new HashMap<>();
    // ---- M7 HOME（T5-2） ----
    /** HOME 的 Entry=B 來源票（SID → B 的世界與 Controller chunk）；與 legacy 的 {@link #tickets} 分開（legacy 的 SourceTicket 綁舊列）。 */
    private final Map<UUID,HomeTicket> homeTickets=new LinkedHashMap<>();
    private record HomeTicket(ServerWorld world,ChunkPos chunk) {}
    /** 初始 ARMING 沒有 checked 的 HOME 入場：暫占記號與 reservation 保留到 journal 確認沒有殘留（spec §6 :184）。 */
    private final Map<UUID,HomeAbandon> homeAbandons=new LinkedHashMap<>();
    private record HomeAbandon(UUID chamber,dev.quantumchamber.collapse.CollapseBackoff backoff) {}
    /** 投影艙出發在暫占之後被拒時，各艙最近一次記 WARN 的原因：協調器每次刷新都會再試，同一個原因只記一次；checked ARMING 之後清除。 */
    private final Map<UUID,String> homeStartRefusals=new HashMap<>();
    /** 要轉 RETURNING 但還沒 checked 的 HOME 列：per-SID 退避重試（B 的 Controller 沒有協調器會再呼叫 returnToOrigin）。 */
    private final Map<UUID,dev.quantumchamber.collapse.CollapseBackoff> homeReturnRetries=new HashMap<>();
    /** HOME 的 WARN 去重鍵（SID → 最近一次的原因）。 */
    private final Map<UUID,String> homeWarnings=new HashMap<>();
    /**
     * M7 T6-6（T6 設計稿 7.4，Q3 的有界處置）：返還中的 HOME 列，exact B 的端點持久失效而釋放 B 來源票之後的 per-SID 退避（200→12000 tick）；B 端點再次 VALID 或沒有 owner 時移除。
     * 有這筆時 B 來源票只由 {@link #boundInvalidHomeEntries} 在退避期滿時重取（{@link #resumeHomes} 不取）。
     */
    private final Map<UUID,dev.quantumchamber.collapse.CollapseBackoff> homeEntryInvalid=new HashMap<>();
    /** 本 server instance 已為 Q3 記過 ERROR 的 SID（每 instance 每 SID 一則）。 */
    private final Set<UUID> homeEntryInvalidReported=new HashSet<>();
    /** HOME tick 段的意外例外去重（T5-3 Step 0，品質 M-10）：段名 → 最近一次的 {@link FailureText#dedupeKey}；該段之後成功一次就清除。 */
    private final Map<String,String> homeTickFailures=new HashMap<>();

    public static void initialize() {
        if(initialized) return;
        initialized=true;
        var manager=new SuperpositionSessionManager();
        ChamberSessions.install(manager);
        dev.quantumchamber.collapse.HomeRootTickets.initialize();
        // 投影艙電路 spec 第 4 節：從投影艙出發時核 A 的等待段與載入票（不經 HomeRootTickets）。
        dev.quantumchamber.collapse.DepartureRootCheck.initialize();
        // M7 spec v1.6 C：回程收尾的 B 收尾票（與 A 票共用份數、refs 與 coverage 上限）。
        dev.quantumchamber.collapse.HomeEntryTickets.initialize();
        ServerLifecycleEvents.START_DATA_PACK_RELOAD.register((owner,resources) -> { manager.cancelAllProvisional(owner); manager.cancelHomeSelects(owner); });
        ServerLifecycleEvents.SERVER_STARTED.register(manager::attach);
        ServerTickEvents.END_SERVER_TICK.register(manager::tick);
        ServerPlayConnectionEvents.JOIN.register((handler,sender,owner) -> manager.recovery.onJoin(handler.player.getUuid(),owner));
        ServerPlayConnectionEvents.DISCONNECT.register((handler,owner) -> {
            var id=handler.player.getUuid();
            owner.execute(() -> {
                if(manager.server==owner && manager.recovery!=null) manager.recovery.onDisconnect(id,owner);
            });
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(manager::stopping);
        ServerLifecycleEvents.SERVER_STOPPED.register(manager::detach);
    }
    private void attach(MinecraftServer owner) {
        if(server!=null || !owner.isOnThread()) throw new IllegalStateException("session authority 不可重複 attach");
        server=owner; journal=SessionRecoveryState.get(owner); journal.requireHealthy();
        CorridorPageManager.forServer(owner);
        recovery=new SessionRecoveryManager(owner,this::sourceAuthority);
        rescue=new dev.quantumchamber.persistence.CorridorStrayRescue();
        reposition=new CorridorRepositionService(owner,record -> {
            var runtime=runtime(record.chamberUuid());
            return server==owner && runtime!=null && runtime.initial.sessionUuid().equals(record.sessionUuid())
                    && runtime.state==SessionState.SUPERPOSITION && record.state()==SessionState.SUPERPOSITION;
        },home -> {
            // M7 T5-3：HOME 列只在本 server 的 HOME runtime 已入場（SUPERPOSITION）、checked 列未選定時換頁；選門之後的換頁不在 T5-3。
            var runtime=sessions.get(home.chamberUuid()) instanceof HomeRuntime value ? value : null;
            return server==owner && runtime!=null && runtime.initial.sessionUuid().equals(home.sessionUuid())
                    && runtime.state==SessionState.SUPERPOSITION && home.state()==SessionState.SUPERPOSITION
                    && !home.selected();
        });
        for(var record : journal.flushedRecords().values()) attachRecord(record);
        // M7 T5-5（設計稿第 2、3 節）：需要 B 的 checked HOME 列登記 HomeResume。attach 只建記憶體：不寫 journal、不取 B 票（attach 當下 lifecycle 的 context
        // 還不存在，exact B 一定解析不到）；轉 RETURNING 與取票在第一個 tick 起由 resumeHomes 做。
        for(var row : journal.allFlushedSessions().values()) if(row instanceof HomeSessionRecord home) {
            var action=CorridorPageManager.homeAttachAction(home);
            if(action.ticket()) sessions.put(home.chamberUuid(),new HomeResume(home.sessionUuid(),home.chamberUuid(),home.entryEndpoint(),action.convert()));
        }
    }
    /**
     * 開服時依一筆 flushed record 接手。M4 狀態：非 DORMANT 一律取得來源 ticket 並轉 RETURNING（MEASURED 改為保留式 recovery）。
     * M5 的塌縮狀態不轉 RETURNING（spec §5、§12、§13.2），留給塌縮流程（F3d 的 CollapseService）：只有 COLLAPSING 需要來源 ticket
     * （返還需要）；PASSAGE_READY 與 SEALED 不建 ticket、不寫入，record 原樣保留——PASSAGE_READY 由塌縮流程在開服後結束，SEALED 保留。
     */
    private void attachRecord(SessionRecoveryRecord record) {
        switch(record.state()) {
            case COLLAPSING -> sourceTicket(record);
            case PASSAGE_READY, SEALED -> { }
            case MEASURED -> { if(MeasuredRecoveryPhase.from(record)!=MeasuredRecoveryPhase.DORMANT) { sourceTicket(record); returning(record); } }
            case ARMING, SUPERPOSITION, RETURNING -> { sourceTicket(record); returning(record); }
        }
    }
    @Override public Presence presence(MinecraftServer owner,UUID chamber) {
        if (!globalChamberBusy(owner,chamber)) return Presence.NONE;
        if (owner!=server || !owner.isOnThread()) return Presence.UNKNOWN;
        SessionRecoveryRecord durable;
        try { durable=record(chamber); } catch (RuntimeException unreadable) { return Presence.UNKNOWN; }
        // spec §5、§10.7：三個塌縮狀態只依 collapse view 推導，排在 runtime 判斷之前（DORMANT 續行與重啟之後都沒有 runtime）。
        if(durable!=null && durable.state().collapseState()) {
            var view=journal.collapseView(durable.sessionUuid()).orElse(durable);
            return view.state()==SessionState.PASSAGE_READY ? Presence.PASSAGE : Presence.COLLAPSE;
        }
        var runtime=runtime(chamber);
        if(runtime!=null && runtime.state==SessionState.RETURNING) return Presence.RETURNING;
        if(durable==null) return globalChamberBusy(owner,chamber) ? Presence.BUSY : Presence.NONE;
        if(durable.state()==SessionState.RETURNING) return Presence.RETURNING;
        if(runtime==null) return Presence.UNKNOWN;
        return runtime.state==SessionState.SUPERPOSITION || runtime.state==SessionState.MEASURED
                || durable.state()==SessionState.MEASURED ? Presence.ACTIVE : Presence.ARMING;
    }
    /**
     * M7 spec v1.6 D（{@link ChamberSessionGateway#permanentlySealedOnly}）：讀本 server 的 journal、runtime／暫占與走廊 reservation，交給純函式
     * {@link #permanentlySealedOnly(UUID, Map, Map, Map, Set, java.util.function.Predicate, boolean, java.util.function.Predicate)}。不在原 server thread、journal
     * 不健康或讀取丟出時回 false（不依讀不到的權威放行）。只讀，不寫 journal 或任何 ledger。
     * <p>保守行為（T4A 審查 M-7，T4B Step 0 只評估、不改）：{@code runtimeOrProvisional} 取 {@code sessions.containsKey(chamber)}，已失效（{@code valid=false}）但因
     * {@link #cancelProvisional} 遇到 journal 仍有這座艙的列而保留的暫占記號也算在內，這時不放行，要等重啟（記號是 process 狀態）才解除。暫占只在這座艙沒有任何 journal 列時取得
     * （{@link #globalChamberBusy}），所以能留下失效記號的只有同一個 SID 的 HOME 列；它要變成永久封存才會走到這裡，而 HOME 永久封存的產生點屬 T6，T4A／T4B 只由測試 fixture
     * 造出。屬 fail-closed（只延後解除），T6 加入產生點時再評估。
     * <p>T6-6 的評估（產生點已加入：HomePassage 的 PREPARE／PASSAGE 封存與 T6-5 的 TRANSFER_RECOVERY_REQUIRED）：維持現行、不改判斷。理由：(1) HOME 列能走到永久封存，先經
     * {@code startHome} 的暫占、checked ARMING 之後由 {@link #finishProvisional} 移除暫占記號；失效記號只在 {@link #cancelProvisional} 遇到走廊 reservation 或 journal 仍有這座艙的列時
     * 留下（讀碼推論，沒有以測試見證「永久封存列與失效記號並存」不可達）。(2) live {@link HomeRuntime} 與 {@link HomeResume} 在 checked 列進入 SEALED 之後的下一個 tick
     * 由 {@link #releaseDormantHomeRuntimes}／{@link #finishResumedHomes} 移除，之後 {@code sessions.containsKey(chamber)} 為假，解除路徑成立（GameTest
     * {@code ready_authority_corrupt_seals_and_releases_live_runtime} 以 live runtime、{@code entry_authority_invalid_seals_permanently_with_release_hint} 以 HomeResume 見證）。
     * 仍保留 fail-closed：記號若因其他原因殘留，只延後到重啟才解除。
     */
    @Override public boolean permanentlySealedOnly(MinecraftServer owner,UUID chamber) {
        if(owner==null || owner!=server || !owner.isOnThread() || chamber==null) return false;
        try {
            journal.requireHealthy();
            var pages=CorridorPageManager.forServer(owner);
            return permanentlySealedOnly(chamber,journal.allSessions(),journal.allFlushedSessions(),journal.pendingSessions(),journal.quarantinedSessions(),
                    journal::rollForwardPending,sessions.containsKey(chamber),sid -> pages.hasReservation(sid) || pages.operationInProgress(sid));
        } catch(RuntimeException unreadable) { return false; }
    }
    /**
     * M9 T12（spec 4.2、[D-9]）：接管判定要的這座（已拆除的）舊艙在 journal 的旅程（{@code TakeoverJudgment.trips}）。輸入比照 {@link #permanentlySealedOnly(MinecraftServer, UUID)}：journal 的
     * current、flushed、送出中的 attempt、隔離、roll-forward，這座艙的 runtime 或暫占，各列的走廊 reservation 或進行中的操作。journal 或走廊讀不到時是 UNREADABLE，原因交給
     * {@code unreadable}（M9 T13 Step 0，T12 品質 M-3）。只讀。
     */
    public dev.quantumchamber.collapse.TakeoverJudgment.Trips takeoverTrips(MinecraftServer owner,UUID chamber,java.util.function.Consumer<RuntimeException> unreadable) {
        if(owner==null || owner!=server || !owner.isOnThread() || chamber==null) {
            unreadable.accept(new IllegalStateException("不在這個 session manager 的 server thread，或沒有 chamber"));
            return dev.quantumchamber.collapse.TakeoverJudgment.Trips.UNREADABLE;
        }
        try {
            journal.requireHealthy();
            var pages=CorridorPageManager.forServer(owner);
            return dev.quantumchamber.collapse.TakeoverJudgment.trips(chamber,journal.allSessions(),journal.allFlushedSessions(),journal.pendingSessions(),journal.quarantinedSessions(),
                    journal::rollForwardPending,sessions.containsKey(chamber),sid -> pages.hasReservation(sid) || pages.operationInProgress(sid));
        } catch(RuntimeException failure) {
            // M9 T13 Step 0（T12 品質 M-3）：回傳值不變，原因交給呼叫端放進等待的字句。
            unreadable.accept(failure);
            return dev.quantumchamber.collapse.TakeoverJudgment.Trips.UNREADABLE;
        }
    }
    /**
     * M7 spec v1.6 D 的「只剩永久封存」判定（純函式）。只有下列全部成立時為真：
     * <ul>
     * <li>沒有 runtime 或暫占（{@code runtimeOrProvisional} 為假），也沒有送出中尚未確認的寫入（{@code pending} 為空）；</li>
     * <li>這座艙在 current 或 flushed 至少有一列，每一列在 current 與 flushed 都存在而且相同，沒有 roll-forward 尚未確認、沒有隔離、沒有走廊 reservation 或進行中的操作；
     *     連艙身分都無法確認的隔離列（不在 current 與 flushed）也不放行；</li>
     * <li>每一列都是永久原因的 SEALED：舊列 EXISTING_INELIGIBLE、AUTHORITY_CORRUPT、PROJECTION_CONFLICT、TRANSFER_RECOVERY_REQUIRED（{@link dev.quantumchamber.collapse.SealedReason#retryable()}
     *     為假）；HOME 列與一般門列見 {@link HomeSessionRecord#sealIsPermanent()}（M8 spec D-14）。可重試與 restart-only 的原因、DORMANT、WAITING 一律不適用。</li>
     * </ul>
     */
    static boolean permanentlySealedOnly(UUID chamber,Map<UUID,JournalSession> current,Map<UUID,JournalSession> flushed,Map<UUID,JournalSession> pending,
            Set<UUID> quarantined,java.util.function.Predicate<UUID> rollForwardPending,boolean runtimeOrProvisional,java.util.function.Predicate<UUID> reserved) {
        if(runtimeOrProvisional || !pending.isEmpty()) return false;
        for(var sid : quarantined) if(!current.containsKey(sid) && !flushed.containsKey(sid)) return false;
        var rows=new LinkedHashSet<UUID>();
        for(var snapshot : List.of(current,flushed)) snapshot.forEach((sid,row) -> { if(row.chamberUuid().equals(chamber)) rows.add(sid); });
        if(rows.isEmpty()) return false;
        for(var sid : rows) {
            var row=current.get(sid);
            if(row==null || !row.equals(flushed.get(sid)) || rollForwardPending.test(sid) || quarantined.contains(sid) || reserved.test(sid)
                    || !permanentSeal(row)) return false;
        }
        return true;
    }
    /**
     * 這一列是已 checked 的永久原因 SEALED（{@link #permanentlySealedOnly(UUID, Map, Map, Map, Set, java.util.function.Predicate, boolean, java.util.function.Predicate)} 的逐列條件）。
     * M9 T12 的接管判定（{@code TakeoverJudgment.trips}）共用同一個條件，所以 public。
     */
    public static boolean permanentSeal(JournalSession row) {
        if(row.state()!=SessionState.SEALED) return false;
        if(row instanceof SessionRecoveryRecord old) return old.collapse().sealedReason().filter(reason -> !reason.retryable()).isPresent();
        return row instanceof HomeSessionRecord home && home.sealIsPermanent();
    }
    /**
     * M7 T7-1（設計稿 2.2）：玩家親手關門的通知（{@link ChamberSessionGateway#onPlayerClosedDoor}）：門 adapter 在玩家親手把門由開切成關之後（門交易已提交、延後刷新之前）呼叫，
     * 例外由 adapter 接住、不當成 rollback 失敗（M-4）。T7-2（設計稿 8.1、8.2，報告 D4）的在地提示，對關門的玩家：
     * <ul>
     * <li>這一端的 {@link #localPresence} 是 BUSY（同艙其他端有旅程或暫占；A、B 兩端都一樣）：chamber_busy，每次關門。只看 BUSY、不看 {@link #globalChamberBusy}：
     *     自己的列不提示（{@code M7HomeDoorGameTests} 的 {@code requireNoBusy}）。</li>
     * <li>否則，只在這次關門構成出發嘗試、卻因身分而不能出發時（{@link #refusedEntryAttempt}）：原艙已拆除送 dead_chamber，其餘送 entry_unverified，每次關門（M8 spec D-26）。</li>
     * </ul>
     * 只讀，不改任何狀態。判斷丟出的例外在這裡接住，同一個原因只記一則 WARN（門已切換、不影響這次開關門；比照 adapter 的處理）。
     */
    @Override public void onPlayerClosedDoor(ServerWorld world,BlockPos controllerPos,net.minecraft.entity.player.PlayerEntity player) {
        try {
            var owner=world.getServer();
            if(owner==null || owner!=server || !owner.isOnThread() || player==null || player.isSpectator()) return;
            // 1.7.0 S1：指定門以關門的人的指定為準。
            dev.quantumchamber.chosen.ChosenUniverses.doorClosed(world,controllerPos,player.getUuid());
            var refused=localPresence(world,controllerPos)==Presence.BUSY ? M7HomeFeedback.Reason.CHAMBER_BUSY : refusedEntryAttempt(world,controllerPos);
            if(refused!=null) {
                M7HomeFeedback.actionbar(player,refused);
                closedDoorNoticePlayer=player.getUuid();
                closedDoorNoticeTick=owner.getTicks();
            }
            doorNoticeFailure=null;
        } catch(RuntimeException failure) {
            var key=FailureText.dedupeKey(failure);
            if(key.equals(doorNoticeFailure)) return;
            doorNoticeFailure=key;
            org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("玩家關門的在地提示判斷丟出例外，這次不提示（門已切換、不影響這次開關門）：{}",FailureText.describe(failure),failure);
        }
    }
    /** {@link #onPlayerClosedDoor} 的 WARN 去重（最近一次的原因；成功一次就清）。 */
    private String doorNoticeFailure;
    /** M8 T15（H05）：{@link #onPlayerClosedDoor} 最近一次送出在地提示的對象與 server tick（{@link #consumeClosedDoorNotice}）。 */
    private java.util.UUID closedDoorNoticePlayer;
    private int closedDoorNoticeTick=-1;
    /**
     * M8 T15（人工 smoke H05）：同一位玩家、同一個 server tick 內，{@link #onPlayerClosedDoor} 已對他送出在地提示時回 true；不論結果都清掉記錄。
     * {@code ChamberControllerBlock.onUse} 在自己的門切換（同一個呼叫裡觸發了 onPlayerClosedDoor）之後立刻問，所以成立時就是這一次互動的提示；開門、沒有提示的關門、
     * 其他 tick 留下的記錄都不成立（記錄只在送出提示時寫，而且比對 tick）。只在原 server thread 讀寫。
     */
    @Override public boolean consumeClosedDoorNotice(ServerWorld world,net.minecraft.entity.player.PlayerEntity player) {
        var owner=world.getServer();
        boolean sent=owner!=null && owner==server && owner.isOnThread() && player!=null && player.getUuid().equals(closedDoorNoticePlayer)
                && owner.getTicks()==closedDoorNoticeTick;
        closedDoorNoticePlayer=null;
        closedDoorNoticeTick=-1;
        return sent;
    }
    /** M9（spec 3.2、3.3、[D-7]）：{@link #start}／{@link #startHome} 回 REJECTED 的同一步記下的原因（{@link #consumeStartRejection} 讀一次）。只在原 server thread 讀寫。 */
    private final StartRejectionHandoff startRejection=new StartRejectionHandoff();
    /** M9（spec 3.3）：這座 Controller 最近一次被拒時記下的原因，讀一次就清。去重與送出在供電協調器（{@code StartRejectionNotices}）。 */
    @Override public Optional<StartRejection> consumeStartRejection(ServerWorld world,ChamberControllerBlockEntity controller) {
        return startRejection.consume(world.getRegistryKey(),controller.getPos());
    }
    /** 記下被拒原因、回 REJECTED（M9 spec 3.2 的五類與投影艙電路 spec 4.3 的原艙檢查；回傳值與副作用同原本的 {@code return StartResult.REJECTED}）。 */
    private StartResult rejected(ServerWorld world,ChamberControllerBlockEntity controller,StartRejection reason) {
        startRejection.put(world.getRegistryKey(),controller.getPos(),reason);
        return StartResult.REJECTED;
    }
    /** 旅程紀錄寫不進去而不能出發：確定要重開伺服器才會恢復時另說（1.4.0 W4）。 */
    private StartRejection journalRejection() { return journalStopped() ? StartRejection.JOURNAL_STOPPED : StartRejection.JOURNAL_UNAVAILABLE; }
    /** 1.4.0 W4：旅程紀錄確定要重開伺服器才會恢復。 */
    public boolean journalStopped() { return journal.restartRequired(); }
    /** 1.4.0 W4：點門的「請稍後再點一次」在旅程紀錄確定要重開伺服器才會恢復時不成立，改說已停止寫入。 */
    public M7HomeFeedback.Reason orJournalStopped(M7HomeFeedback.Reason retryLater) { return journalStopped() ? M7HomeFeedback.Reason.JOURNAL_STOPPED : retryLater; }
    /** 1.3.3 S6：參與者裡有人正在騎乘。入場的跨維度移動不帶坐騎，騎乘者下一個 tick 會被坐騎拉回來源座標，整組因此返還；所以有人騎乘就不出發。 */
    private boolean anyRiding(List<UUID> requested) {
        return requested.stream().map(server.getPlayerManager()::getPlayer).anyMatch(player -> player!=null && player.hasVehicle());
    }
    /**
     * 這次關門構成投影艙的出發嘗試、卻因身分而不能出發時的原因（M7 T7-2 報告 D4；M8 spec 第 6 節、D-26），否則 null。出發嘗試是：動態世界、投影索引認得這個 Controller、
     * 它是 PROJECTION、有電，而且資格預覽通過（{@link ChamberActivationService#evaluateEntryReadiness}：結構完整、封艙、艙內全員有藥效）。門開著或艙內沒有人時的關門都不算。
     */
    private M7HomeFeedback.Reason refusedEntryAttempt(ServerWorld world,BlockPos pos) {
        if(dev.quantumchamber.universe.DimensionRole.fromVanillaKey(world.getRegistryKey()).isPresent()
                || !ChamberCollapsePort.projections().projectionControllerAt(server,world.getRegistryKey(),pos)) return null;
        var chunk=world.getChunkManager().getWorldChunk(pos.getX()>>4,pos.getZ()>>4);
        if(chunk==null || !(chunk.getBlockEntity(pos) instanceof ChamberControllerBlockEntity controller) || controller.isRemoved()
                || controller.instanceKind()!=ChamberInstanceKind.PROJECTION || entryVerified(world,controller)
                || !ChamberActivationService.entryPowered(world,pos) || !new ChamberActivationService().evaluateEntryReadiness(world,controller).accepted()) return null;
        return dev.quantumchamber.collapse.HomeEndpointAuthority.deadChamber(world,controller) ? M7HomeFeedback.Reason.DEAD_CHAMBER : M7HomeFeedback.Reason.ENTRY_UNVERIFIED;
    }
    /**
     * M7 T7-1（設計稿 2.2）：{@code controller} 是已核實的入口 B：投影權威（同艙 COMPLETE、端點 VALID）與原艙登記都成立（{@code resolveEntry}），而且它的世界就是該宇宙目前的
     * exact live world（比照 {@link #homeEntryCheck}；只讀呼叫 {@code HomeEndpointAuthority}）。不在原 server thread、尚未 attach 或讀取丟出時回 false。
     */
    @Override public boolean entryVerified(ServerWorld world,ChamberControllerBlockEntity controller) {
        return entryStatus(world,controller)==EntryVerdict.VERIFIED;
    }
    /**
     * M9（spec 5.3、plan [P-6]）：一次 {@code HomeEndpointAuthority.entryRoot} 核對同時算出已核實（同 {@link #entryVerified} 的條件：投影端點合法、原艙已登記，而且它的世界就是
     * 該宇宙目前的 exact live world）與 Dead Chamber（投影已核實、原艙已拆除；與 {@code HomeEndpointAuthority.deadChamber} 相同，不看 exact live world）。不在原 server thread、
     * 尚未 attach 或讀取丟出時回 UNVERIFIED。
     */
    @Override public EntryVerdict entryStatus(ServerWorld world,ChamberControllerBlockEntity controller) {
        var owner=world.getServer();
        if(owner==null || owner!=server || !owner.isOnThread()) return EntryVerdict.UNVERIFIED;
        try {
            var entry=dev.quantumchamber.collapse.HomeEndpointAuthority.entryRoot(world,controller).orElse(null);
            if(entry==null) return EntryVerdict.UNVERIFIED;
            if(entry.dead()) return EntryVerdict.DEAD;
            return entry.registered() && exactEntry(entry.endpoint())==world ? EntryVerdict.VERIFIED : EntryVerdict.UNVERIFIED;
        } catch(RuntimeException unreadable) { return EntryVerdict.UNVERIFIED; }
    }
    @Override public boolean exploreTrip(ServerWorld world,net.minecraft.util.math.BlockPos pos) {
        if(world.getServer()!=server || !world.getServer().isOnThread()) return false;
        try {
            // M9 T13（spec 4.5、[D-12]）：只看這個位置目前擁有者的列（原地重建的新艙接管舊外殼之後，被接管的舊艙的列不算）；擁有者讀不到時照舊看全部。
            var owner=dev.quantumchamber.collapse.SiteOwnership.owner(server,world.getRegistryKey(),pos);
            return journal.allFlushedSessions().values().stream().anyMatch(row->row instanceof HomeSessionRecord h && h.selected() && !h.homeSelected()
                    && h.entryEndpoint().worldKey().equals(world.getRegistryKey().getValue()) && h.entryEndpoint().controllerPos().equals(pos)
                    && dev.quantumchamber.collapse.SiteOwnership.admits(owner,h.chamberUuid()));
        } catch(RuntimeException unreadable) { return false; }
    }
    /** 互動仍綁定入場時的runtime與來源Controller；重啟return-only record沒有選擇權。 */
    public boolean candidateSourceAuthorized(MinecraftServer owner,SessionRecoveryRecord record) {
        requireServer(owner);
        var runtime=runtime(record.chamberUuid());
        return runtime!=null && (runtime.state==SessionState.SUPERPOSITION || runtime.state==SessionState.MEASURED)
                && SessionRecoveryRecord.sameAuthority(runtime.initial,record)
                && record.equals(journal.flushedRecords().get(record.sessionUuid()))
                && record.equals(journal.records().get(record.sessionUuid())) && sourceAuthority(runtime);
    }
    /** 投影走廊選一般門，比照 {@link #candidateSourceAuthorized}：仍綁定入場時的 runtime 與當站；開服接手的列沒有選擇權。 */
    public boolean exploreSourceAuthorized(MinecraftServer owner,HomeSessionRecord row) {
        requireServer(owner);
        return sessions.get(row.chamberUuid()) instanceof HomeRuntime runtime && runtime.initial.sessionUuid().equals(row.sessionUuid())
                && runtime.state==SessionState.SUPERPOSITION && entryAuthority(runtime);
    }
    /** 選一般門的寫入沒有成立（M8 spec D-21）：比照 HOME 選門記 WARN，同一個原因只記一則。不重試、不主動寫出。 */
    public void exploreSelectFailed(UUID sid,SessionRecoveryState.CommitResult result) {
        warnHome(sid,"一般門選門的寫出未確認（"+result.status()+"），保持未選定",result.failure().orElseGet(() -> new IllegalStateException(result.status().name())));
    }
    /** 只承認checked SELECTED讀回；呼叫者仍持有空間操作guard。 */
    public void candidateMeasured(MinecraftServer owner,UUID sid) {
        requireServer(owner);
        var record=journal.flushedRecords().get(sid);
        if(record==null || record.state()!=SessionState.MEASURED || !candidateSourceAuthorized(owner,record))
            throw new IllegalStateException("測量尚未完成exact readback");
        runtime(record.chamberUuid()).state=SessionState.MEASURED;
    }
    @Override public void onUnknownSourcePreset(MinecraftServer owner,SessionRecoveryRecord checked) {
        requireServer(owner);
        java.util.Objects.requireNonNull(checked,"checked");
        var runtime=runtime(checked.chamberUuid());
        if(checked.state()!=SessionState.SUPERPOSITION || !checked.candidateContext().map(dev.quantumchamber.candidate.CandidatePolicySnapshot::isM6).orElse(false)
                || !checked.equals(journal.flushedRecords().get(checked.sessionUuid())) || !checked.equals(journal.records().get(checked.sessionUuid()))
                || runtime==null || !runtime.initial.sessionUuid().equals(checked.sessionUuid()) || !sourceAuthority(runtime))
            throw new IllegalStateException("未知preset通知的exact session/controller owner不符");
        runtime.controller.requireCandidateRetryLow();
    }
    /**
     * 從投影艙（當站）出發（M8 spec 第 2 節、D-6；投影艙電路 spec 第 4 節）。次序比照 A 的 {@link #startClaimed}，出發仍是同步的：A 有電而且已載入時，在 server thread 的同一步
     * 走到 checked ARMING。出發時檢查 A，條件和點回家門相同（{@code checkRoot(…, true)}）。
     * <ol>
     * <li>任何暫占之前依序：當站的 latch（M7 spec v1.6 A）→ 平台的原生玩家 checkpoint 能力（{@link PlayerCheckpointStore#unsupportedReason}）→ 區塊的存檔元件（{@code ChunkStorageSupport}，1.7.0）→ 當站的資格與權威
     *     （{@link #homeEntryCheck}；原艙已拆除或身分無法確認也在這裡拒絕）。</li>
     * <li>艙忙碌（同艙另一端正在旅程中）就靜默拒絕、不碰 A，並釋放這個 B 的等待段。</li>
     * <li>核 A（{@code DepartureRootCheck.check}）：A 沒載入時開一段等待、只取載入 A 的票（不暫占），這次拒絕，開段那一次記下「檢查中」；A 不合格時記下原因、B 設重試記號
     *     （要玩家親手開關門才再試），拒絕；READY 才往下。</li>
     * <li>暫占（{@link #claimProvisional}，從這一刻起 A 也 busy），再於該 SID 的 operation guard 內走到 checked ARMING（{@link #admitHomeStart}）；checked ARMING 之後釋放等待段。</li>
     * <li>checked ARMING 之後才取當站的來源票、排入走廊幾何；之後由 {@link #tickHomeRuntimes} 入場。</li>
     * </ol>
     * 回傳值：
     * <ul>
     * <li>{@link StartResult#STAGING}：checked ARMING 已在 journal，暫占已由 runtime 取代。ARMING 的寫出結果不明時也回它，這時沒有 checked 列，暫占與 reservation 保留到
     *     {@link #finishHomeAbandoned} 確認沒有殘留（spec 2.2）。</li>
     * <li>{@link StartResult#REJECTED}：沒有暫占、reservation、journal 或玩家移動；等 A 載入時只有等待段的載入票。條件仍成立時，協調器下一次刷新會再試（A 不合格與逾時設了重試記號時
     *     不再試）。唯一的保守副作用：暫占之後才被拒時，A 的斷電協調結果已撤銷，A 維持受保護到下一次協調（與 A 的 {@link #start} 相同，fail-closed）。</li>
     * </ul>
     */
    public StartResult startHome(ServerWorld entry,ChamberControllerBlockEntity controller,List<UUID> requested) {
        var owner=entry.getServer();
        if(owner==null || owner!=server || !owner.isOnThread() || requested.isEmpty()
                || new HashSet<>(requested).size()!=requested.size()) return StartResult.REJECTED;
        if(controller.rearmRequiresPlayerClose()) return StartResult.REJECTED;
        if(!checkpointCapable()) return rejected(entry,controller,StartRejection.PLATFORM_UNSUPPORTED);
        if(!dev.quantumchamber.persistence.ChunkStorageSupport.supported(entry)) return rejected(entry,controller,StartRejection.STORAGE_REPLACED);
        var check=homeEntryCheck(entry,controller,requested);
        if(check==null) return StartResult.REJECTED;
        var chamber=check.endpoint().chamberUuid();
        // 投影艙電路 spec 4.1（[D-10]）：暫占之前，先看艙忙碌（不碰 A），再核 A（DepartureRootCheck）。
        if(globalChamberBusy(owner,chamber)) { dev.quantumchamber.collapse.DepartureRootCheck.release(owner,entry,controller.getPos()); return StartResult.REJECTED; }
        var verdict=dev.quantumchamber.collapse.DepartureRootCheck.check(owner,entry,controller.getPos(),check.root(),requested);
        switch(verdict.outcome()) {
            case WAIT -> {
                verdict.reason().ifPresent(reason -> startRejection.put(entry.getRegistryKey(),controller.getPos(),reason));
                return StartResult.REJECTED;
            }
            case REJECT -> {
                controller.requireCandidateRetryLow();
                return verdict.reason().map(reason -> rejected(entry,controller,reason)).orElse(StartResult.REJECTED);
            }
            case PROCEED -> { }
        }
        var sid=UUID.randomUUID();
        if(!claimProvisional(owner,chamber,sid)) return StartResult.REJECTED;
        var pages=CorridorPageManager.forServer(owner);
        HomeRuntime admitted;
        try { admitted=pages.exclusiveOperation(sid,() -> admitHomeStart(owner,entry,controller,requested,check,sid)); }
        catch(RuntimeException failure) { return settleFailedHomeStart(owner,chamber,sid,failure); }
        if(admitted==null) return homeAbandons.containsKey(sid) ? StartResult.STAGING : StartResult.REJECTED;
        dev.quantumchamber.collapse.DepartureRootCheck.release(owner,entry,controller.getPos());
        try {
            homeSourceTicket(admitted);
            pages.chooseDoor(admitted.prepared,dev.quantumchamber.chosen.ChosenUniverses.forDeparture(entry,admitted.frame,chamber,requested,
                    admitted.initial.explore().orElseThrow().candidateContext()));
            pages.prepareHome(admitted.prepared);
        }
        catch(RuntimeException failure) { failHome(admitted,failure); }
        return StartResult.STAGING;
    }
    /**
     * B 的資格與投影權威（spec §4.1 第 1～3 步；不含 latch 與平台檢查，那兩項只在 {@link #startHome} 的固定順序裡）。不合格或讀不到時回 null，沒有副作用。
     * 資格預覽用 {@link ChamberActivationService#evaluateEntryReadiness}（controller C2：既有的 {@code evaluateReadiness} 不改、仍拒絕 PROJECTION）。
     * <p>M9（spec 3.2、[D-7]）：journal 不健康與參與者忙碌分別記下被拒原因（{@link #startHome} 拿到 null 就回 REJECTED）；其他不合格回 null、不記。判斷次序與回傳值不變。
     * 1.3.3 起騎乘、1.8.1 起人數超過上限也記原因。
     */
    private HomeEntryCheck homeEntryCheck(ServerWorld entry,ChamberControllerBlockEntity controller,List<UUID> requested) {
        try {
            try { journal.requireHealthy(); }
            catch(RuntimeException unhealthy) { startRejection.put(entry.getRegistryKey(),controller.getPos(),StartRejection.JOURNAL_UNAVAILABLE); return null; }
            if(controller.activationBlocked()) return null;
            var endpoint=dev.quantumchamber.collapse.HomeEndpointAuthority.resolveEntry(entry,controller).orElse(null);
            if(endpoint==null || exactEntry(endpoint)!=entry) return null;
            var preview=new ChamberActivationService().evaluateEntryReadiness(entry,controller);
            if(!preview.accepted() || !new HashSet<>(preview.participantUuids()).equals(new HashSet<>(requested))
                    || !ChamberActivationService.entryPowered(entry,controller.getPos())) return null;
            if(requested.size()>ChamberOccupantService.MAX_CREW) { startRejection.put(entry.getRegistryKey(),controller.getPos(),StartRejection.CREW_TOO_LARGE); return null; }
            if(!journal.participantsAvailable(requested)) { startRejection.put(entry.getRegistryKey(),controller.getPos(),StartRejection.PARTICIPANT_BUSY); return null; }
            if(anyRiding(requested)) { startRejection.put(entry.getRegistryKey(),controller.getPos(),StartRejection.PARTICIPANT_RIDING); return null; }
            var root=new ChamberOriginAuthority(endpoint.chamberUuid(),net.minecraft.world.World.OVERWORLD.getValue(),
                    dev.quantumchamber.universe.DimensionRole.OVERWORLD,endpoint.controllerPos(),endpoint.facing(),ChamberInstanceKind.ORIGIN);
            return new HomeEntryCheck(endpoint,root);
        } catch(RuntimeException unreadable) { return null; }
    }
    /** exact live B：Entry 的 world key 存在，而且是該宇宙目前的 active world；否則 null。 */
    private ServerWorld exactEntry(HomeSessionRecord.EntryEndpoint endpoint) {
        var world=server.getWorld(RegistryKey.of(RegistryKeys.WORLD,endpoint.worldKey()));
        return world!=null && dev.quantumchamber.universe.UniverseLifecycleService.resolveActive(server,endpoint.universeId()).orElse(null)==world ? world : null;
    }
    /**
     * {@link #admitHomeStart} 丟出意外例外時依現況收斂，不在 journal 未確認時釋放鎖或 reservation（M7 T5-3 品質 M-1）。
     * <ul>
     * <li>這座艙已有本 SID 的 runtime（checked ARMING 之後才建立）：補取當站來源票與走廊票（返還要它們），交 {@link #failHome}，只回當站。
     *     <b>防禦性分支</b>：{@code sessions.put(chamber,runtime)} 之後只剩記 log 與清舊重試記號，目前不可達；保留它，日後在 put 之後加入會丟例外的步驟時，
     *     仍不會留下沒有收斂者的 runtime。</li>
     * <li>還有走廊 reservation 或 journal 殘留：暫占記號與 reservation 保留（鎖），交 {@link #finishHomeAbandoned}，journal 確認沒有殘留之後才歸還。</li>
     * <li>兩者皆無：只釋放暫占，拒絕。</li>
     * </ul>
     */
    private StartResult settleFailedHomeStart(MinecraftServer owner,UUID chamber,UUID sid,RuntimeException failure) {
        if(sessions.get(chamber) instanceof HomeRuntime runtime && runtime.initial.sessionUuid().equals(sid)) {
            try { homeSourceTicket(runtime); CorridorPageManager.forServer(owner).prepareHome(runtime.prepared); }
            catch(RuntimeException setup) { failure.addSuppressed(setup); }
            failHome(runtime,failure);
            return StartResult.STAGING;
        }
        boolean held;
        try { held=CorridorPageManager.forServer(owner).hasReservation(sid) || homeResidue(sid); }
        catch(RuntimeException unreadable) { failure.addSuppressed(unreadable); held=true; }
        if(!held) return rejectHomeStart(owner,chamber,sid,"HOME 入場丟出例外",failure);
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        logger.warn("HOME 入場在走廊 reservation 之後丟出例外，保留暫占與 reservation，journal 確認沒有殘留之後才解除：chamber={} session={}",chamber,sid,failure);
        try { cancelProvisional(owner,chamber,sid); }
        catch(RuntimeException cleanup) { logger.warn("HOME 入場的暫占取消待重試：session={}",sid,cleanup); }
        awaitHomeResidue(owner,chamber,sid);
        return StartResult.STAGING;
    }
    /** 交 {@link #finishHomeAbandoned}。第一次核對排在退避之後，不在同一個 tick 立刻重寫。 */
    private void awaitHomeResidue(MinecraftServer owner,UUID chamber,UUID sid) {
        if(homeAbandons.containsKey(sid)) return;
        var backoff=new dev.quantumchamber.collapse.CollapseBackoff();
        backoff.failed(owner.getTicks());
        homeAbandons.put(sid,new HomeAbandon(chamber,backoff));
    }
    /** 出發在暫占之後被拒，沒有 reservation 也沒有 journal 殘留：解除暫占。WARN 依 {@link #homeStartRefusals} 去重。 */
    private StartResult rejectHomeStart(MinecraftServer owner,UUID chamber,UUID sid,String reason,Exception failure) {
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        var key=reason+"｜"+FailureText.dedupeKey(failure);
        if(!key.equals(homeStartRefusals.put(chamber,key)))
            logger.warn("{}，拒絕從投影艙出發（同一座艙同一個原因只記一次）：chamber={} session={}",reason,chamber,sid,failure);
        try { cancelProvisional(owner,chamber,sid); }
        catch(RuntimeException cleanup) { logger.warn("HOME 入場的暫占取消待重試：session={}",sid,cleanup); }
        return StartResult.REJECTED;
    }
    /**
     * M8 spec 2.1 第 6 步，在該 SID 的 operation guard 內：凍結來源是當站的候選 context（不需要設定 context，{@code /reload} 失敗之後照樣出發）→ 參與者與藥效快照 → 租走廊（M8 幾何模式）→ checked ARMING（RecordVersion 3，空 ledger；
     * {@code admitHome}）。成功時以 runtime 取代暫占並回傳它。回 null 時：
     * <ul>
     * <li>被拒，或寫出失敗而 journal 沒有這個 SID：reservation 與暫占都已解除；</li>
     * <li>ARMING 的寫出結果不明：保留暫占記號與 reservation，交 {@link #finishHomeAbandoned} 等 journal 確認沒有殘留（M7 spec §6 :184）。</li>
     * </ul>
     */
    private HomeRuntime admitHomeStart(MinecraftServer owner,ServerWorld entry,ChamberControllerBlockEntity controller,List<UUID> requested,HomeEntryCheck check,UUID sid) {
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        var endpoint=check.endpoint();
        var chamber=endpoint.chamberUuid();
        var pages=CorridorPageManager.forServer(owner);
        HomeSessionRecord.Explore explore;
        QuantumEffectTransaction effects;
        CorridorPageManager.PreparedMappings prepared;
        // M9（spec 3.2、[D-7]）：這個 try 的三步各自對應被拒原因（候選 context → DATA_UNAVAILABLE、快照 → 不提示、走廊 → CORRIDOR_FULL）；次序與處置不變。
        StartRejection refusal=StartRejection.DATA_UNAVAILABLE;
        try {
            explore=new HomeSessionRecord.Explore(SuperpositionSession.freezeCandidateContext(owner,
                    new dev.quantumchamber.candidate.SourceFamilyRef.Catalog(endpoint.universeId(),dev.quantumchamber.universe.DimensionRole.OVERWORLD),
                    dev.quantumchamber.candidate.M6CandidatePolicySelector.forProjectionDeparture(owner)),
                    List.of(),new dev.quantumchamber.candidate.CandidateSelection.Selectable(),new HomeSessionRecord.Destination.None(),Optional.empty());
            refusal=null;
            effects=new QuantumEffectTransaction(requested.stream().map(id -> owner.getPlayerManager().getPlayer(id)).toList());
            refusal=StartRejection.CORRIDOR_FULL;
            prepared=pages.reserveHomeInitial(sid,check.root(),endpoint,entry,Set.of(0L),HomeDoorLayout.Mode.HOME_WITH_CANDIDATES);
        } catch(IOException | RuntimeException refused) {
            // reserveHomeInitial 失敗時自己歸還，所以這裡沒有 reservation。
            // 1.4.0 W1：走廊這一步被拒時，世界邊界放不下走廊的用自己的原因（原因與例外由下面的 rejectHomeStart 記進 log）。
            if(refusal==StartRejection.CORRIDOR_FULL && refused instanceof RuntimeException runtime) refusal=StartRejection.corridorRefusal(runtime);
            if(refusal!=null) startRejection.put(entry.getRegistryKey(),controller.getPos(),refusal);
            rejectHomeStart(owner,chamber,sid,"HOME 入場的候選 context、快照或走廊 reservation 被拒",refused);
            return null;
        }
        HomeSessionRecord arming;
        try {
            arming=new HomeSessionRecord(sid,chamber,check.root(),endpoint,effects.snapshots(),prepared.target().instances().stream()
                    .map(view -> new SessionRecoveryRecord.SpaceLease(view.ref().slotId(),view.bounds())).toList(),SessionState.ARMING,UNSELECTED,Optional.of(explore));
        } catch(IllegalArgumentException invalid) {
            pages.abandonHomeReservation(sid);
            rejectHomeStart(owner,chamber,sid,"HOME 入場的 ARMING 列不合法",invalid);
            return null;
        }
        var admitted=journal.admitHome(owner,arming);
        if(!admitted.committed()) {
            var reason="HOME 入場的 ARMING 未能 checked 落盤（"+admitted.status()+"）";
            var cause=admitted.failure().orElseGet(() -> new IllegalStateException(admitted.status().name()));
            if(!homeResidue(sid)) {
                pages.abandonHomeReservation(sid);
                startRejection.put(entry.getRegistryKey(),controller.getPos(),journalRejection());
                rejectHomeStart(owner,chamber,sid,reason,cause);
                return null;
            }
            logger.warn("{}，保留暫占與 reservation，未確認的寫入收斂後才解除：chamber={} session={}",reason,chamber,sid,cause);
            // reservation 還在，所以只作廢暫占記號，艙仍占用。
            cancelProvisional(owner,chamber,sid);
            awaitHomeResidue(owner,chamber,sid);
            return null;
        }
        // 先建立 runtime 再釋放暫占（M7 T5-3 品質 M-1）：釋放丟出例外時入場照常，不會留下沒有 runtime、也沒有收斂者的 ARMING 列。
        var runtime=new HomeRuntime(entry,controller,new ChamberFrame(endpoint.controllerPos(),endpoint.facing()),effects,prepared,arming);
        try { finishProvisional(owner,chamber,sid); }
        catch(RuntimeException cleanup) {
            logger.warn("HOME 入場已 checked ARMING，但暫占的釋放丟出例外；入場照常：chamber={} session={}",chamber,sid,cleanup);
        }
        sessions.put(chamber,runtime);
        homeStartRefusals.remove(chamber);
        logger.info("HOME 入場已 checked ARMING（Entry=B）：chamber={} session={} participants={}",chamber,sid,arming.participants().size());
        clearEntryRetry(controller);
        return runtime;
    }
    private static final HomeSessionRecord.Home UNSELECTED=new HomeSessionRecord.Home(new HomeSessionRecord.Unselected(),-1,-1,-1,List.of(),List.of(),
            Optional.empty(),-1,new HomeSessionRecord.None(),Optional.empty());
    /**
     * 初始 ARMING 沒有 checked 的 HOME 入場：journal 的 current、flushed、pending 與隔離都已沒有這個 SID（未確認的嘗試已收斂）之後，才歸還走廊 reservation 並解除暫占。
     * 還有殘留而 current 不帶這列時（寫出結果不明，pending 保留這次嘗試），依 per-SID 退避（200→12000 ticks）做 checked 寫出：先核對磁碟上的權威，再覆寫可能已落地、
     * 未確認的 ARMING；隔離的列交 recovery 收斂。
     */
    private void finishHomeAbandoned(MinecraftServer owner) {
        if(homeAbandons.isEmpty()) return;
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        var pages=CorridorPageManager.forServer(owner);
        for(var entry : List.copyOf(homeAbandons.entrySet())) {
            var sid=entry.getKey(); var abandon=entry.getValue();
            if(homeResidue(sid) && !journal.allSessions().containsKey(sid) && !journal.quarantinedSessions().contains(sid)
                    && abandon.backoff().ready(owner.getTicks())) {
                try { journal.flush(owner); abandon.backoff().reset(); }
                catch(RuntimeException failure) {
                    abandon.backoff().failed(owner.getTicks());
                    warnHome(sid,"HOME 入場未確認的 ARMING 尚未收斂（checked 寫出失敗），保留暫占與 reservation，退避後重試",failure);
                }
            }
            if(homeResidue(sid) || recovery.convergencePending(sid)) continue;
            try { pages.abandonHomeReservation(sid); }
            catch(RuntimeException failure) { warnHome(sid,"HOME 入場的 reservation 尚未歸還，下一 tick 重試",failure); continue; }
            homeAbandons.remove(sid); homeWarnings.remove(sid);
            try { cancelProvisional(owner,abandon.chamber(),sid); }
            catch(RuntimeException failure) { logger.warn("HOME 入場的暫占取消待重試：session={}",sid,failure); }
            logger.info("HOME 入場未確認的 ARMING 已收斂、沒有殘留，解除 reservation 與暫占：chamber={} session={}",abandon.chamber(),sid);
        }
    }
    private boolean homeResidue(UUID sid) {
        return journal.allSessions().containsKey(sid) || journal.allFlushedSessions().containsKey(sid)
                || journal.pendingSessions().containsKey(sid) || journal.quarantinedSessions().contains(sid);
    }
    private List<HomeRuntime> homeRuntimes() {
        return sessions.values().stream().filter(HomeRuntime.class::isInstance).map(HomeRuntime.class::cast).toList();
    }
    /**
     * HOME runtime 的每 tick（比照 legacy 迴圈）：ARMING 在幾何就緒時入場，資格失效即整組返還；SUPERPOSITION 在 B 身分或凍結 cohort 藥效失效時整組返還
     * （牛奶、到期、離線，spec §2「取消與藥效」）。選定之後屬 T5-4／T6，這裡只同步狀態。
     */
    private void tickHomeRuntimes(MinecraftServer owner) {
        var pages=CorridorPageManager.forServer(owner);
        for(var runtime : homeRuntimes()) {
            var sid=runtime.initial.sessionUuid();
            if(pages.operationInProgress(sid)) continue;
            var durable=journal.allFlushedSessions().get(sid) instanceof HomeSessionRecord home ? home : null;
            if(durable!=null && durable.selected()) { runtime.state=durable.state(); continue; }
            if(durable!=null && durable.state()==SessionState.RETURNING) runtime.state=SessionState.RETURNING;
            if(runtime.state==SessionState.RETURNING) { retryHomeReturning(owner,runtime,durable); continue; }
            if(pages.homeFailed(sid)) { failHome(runtime,new IllegalStateException("HOME 走廊 space 已失敗")); continue; }
            if(runtime.state==SessionState.SUPERPOSITION) {
                try {
                    if(!entryAuthority(runtime) || !pages.homeCohortHasBuff(sid))
                        throw homeBuffLapsed(runtime) ? new CohortBuffLapsed("凍結 cohort 有成員的 QuantumState 已到期或被解除")
                                : new IllegalStateException("活動中的 B 身分或完整 cohort 效果失效");
                } catch(RuntimeException failure) { failHome(runtime,failure); }
                continue;
            }
            if(runtime.state!=SessionState.ARMING) continue;
            try {
                if(!homeEligible(runtime)) throw homeBuffLapsed(runtime) ? new CohortBuffLapsed("準備期間凍結 cohort 有成員的 QuantumState 已到期或被解除")
                        : new IllegalStateException("準備期間 B 身分／cohort／全員資格改變");
                if(!pages.homeReady(runtime.prepared)) continue;
                enterHome(runtime,pages);
            } catch(IOException | RuntimeException failure) { failHome(runtime,failure); }
        }
    }
    /** RETURNING 的列已 checked 移除、走廊已記完成收據：消費收據（X5，completedReleases 上限 64）、釋放 runtime 與 Entry=B 來源票。 */
    private void completeHomeReturns(MinecraftServer owner) {
        var pages=CorridorPageManager.forServer(owner);
        for(var runtime : homeRuntimes()) {
            var sid=runtime.initial.sessionUuid();
            if(runtime.state!=SessionState.RETURNING || !pages.releaseComplete(sid) || journal.allSessions().containsKey(sid)
                    || journal.allFlushedSessions().containsKey(sid)) continue;
            pages.acknowledgeRelease(sid);
            releaseHomeRuntime(runtime);
            homeReturnRetries.remove(sid); homeWarnings.remove(sid);
            org.slf4j.LoggerFactory.getLogger("quantumchamber").info("HOME 未選定的整組返回 B 完成，解除占用：chamber={} session={}",runtime.initial.chamberUuid(),sid);
        }
    }
    private void releaseHomeRuntime(HomeRuntime runtime) {
        sessions.remove(runtime.initial.chamberUuid(),runtime);
        releaseHomeTicket(runtime.initial.sessionUuid());
    }
    /** 釋放這個 SID 的 Entry=B 來源票（沒有時不做事）。 */
    private void releaseHomeTicket(UUID sid) {
        var ticket=homeTickets.remove(sid);
        if(ticket!=null) ticket.world().getChunkManager().removeTicket(SOURCE_TICKET,ticket.chunk(),2,sid);
    }
    /** Entry=B 的來源票（spec §7 :203：B 的來源票由原 owner 持有；比照 legacy 的 {@code sourceTicket}，票在 B 的 Controller chunk）。 */
    private void homeSourceTicket(HomeRuntime runtime) {
        homeSourceTicket(runtime.initial.sessionUuid(),runtime.entryWorld,runtime.frame.controllerPos());
    }
    /** 同上，給沒有 runtime 的開服接手（{@link HomeResume}）用；依 SID 冪等。 */
    private void homeSourceTicket(UUID sid,ServerWorld entry,BlockPos controllerPos) {
        if(homeTickets.containsKey(sid)) return;
        var chunk=new ChunkPos(controllerPos);
        entry.getChunkManager().addTicket(SOURCE_TICKET,chunk,2,sid);
        homeTickets.put(sid,new HomeTicket(entry,chunk));
    }
    private List<HomeResume> homeResumes() {
        return sessions.values().stream().filter(HomeResume.class::isInstance).map(HomeResume.class::cast).toList();
    }
    /**
     * M7 T5-5（設計稿第 3 節）：開服接手的 HOME 列，第一個 tick 起。
     * <ol>
     * <li>{@code convert} 而 checked 列仍是未選定的 ARMING／SUPERPOSITION：per-SID 退避允許時以既有 {@link #homeReturning} 轉 RETURNING（有 pending 時先做一次 checked 寫出，
     *     {@code commitHomeEdge} 在 pending 非空時拒絕）；失敗只記 WARN（去重），退避後重試，不丟出。</li>
     * <li>還沒有 B 票、exact live B 已出現：取 Entry=B 來源票。exact B 解析不到時不取（托管等待，spec §9.2 :271），本 instance 每個 SID 只記一則 WARN。</li>
     * </ol>
     * 取到票、B 載入、端點 VALID 之前，返還引擎不動任何人（{@code SessionRecoveryManager.recoverHome}）。
     */
    private void resumeHomes(MinecraftServer owner) {
        var pages=CorridorPageManager.forServer(owner);
        for(var resume : homeResumes()) {
            var sid=resume.sid;
            if(resume.convert && journal.allFlushedSessions().get(sid) instanceof HomeSessionRecord row && !row.selected()
                    && (row.state()==SessionState.ARMING || row.state()==SessionState.SUPERPOSITION) && !pages.operationInProgress(sid)) {
                var backoff=homeReturnRetries.computeIfAbsent(sid,ignored -> new dev.quantumchamber.collapse.CollapseBackoff());
                if(backoff.ready(owner.getTicks())) {
                    try {
                        if(!journal.pendingSessions().isEmpty()) journal.flush(owner);
                        homeReturning(sid);
                        backoff.reset(); homeWarnings.remove(sid);
                    } catch(RuntimeException failure) {
                        backoff.failed(owner.getTicks());
                        warnHome(sid,"開服接手的 HOME 返還（RETURNING）尚未 checked，依退避重試",failure);
                    }
                }
            }
            // T6-6（7.4）：B 端點持久失效而釋放過 B 來源票的列，重取只在退避期滿時由 boundInvalidHomeEntries 做。
            if(homeTickets.containsKey(sid) || homeEntryInvalid.containsKey(sid)) continue;
            var entry=exactEntry(resume.entry);
            if(entry!=null) homeSourceTicket(sid,entry,resume.entry.controllerPos());
            else if(!resume.pendingWarned) {
                resume.pendingWarned=true;
                org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("開服接手的 HOME 旅程：exact B 目前不是 live（宇宙未啟用或端點不在），保持托管，不取 B 來源票、不移動任何人：chamber={} session={} entry={}",
                        resume.chamber,sid,resume.entry.worldKey());
            }
        }
    }
    /**
     * M7 T5-5（設計稿 5.1）：開服接手的 HOME 列的收尾。每 tick 依 SID 重讀 journal，不快取列：
     * <ol>
     * <li>列已從 current、flushed、pending 消失，不在隔離，也沒有 reservation：有完成收據就 ack（以 {@code releaseComplete} 守門），釋放 B 票，移除自己；</li>
     * <li>選定的 MEASURED、租約空、current＝flushed、沒有 reservation（DORMANT，有沒有 stop 都一樣）：釋放 B 票，移除自己；有 stop 時之後由 T4 {@code HomeClosure} 獨立 CLOSE；</li>
     * <li>列變成 SEALED（任何原因）：釋放 B 票，移除自己（比照 {@link #releaseOnSealed}；T5 不會產生，T6 起由 HomePassage 產生）。</li>
     * </ol>
     * COLLAPSING 只在第 1 或第 3 款時釋放（已清理的 COLLAPSING 持票，交 T6 的 PREPARE 原地接手）。移除時一併清 per-SID 的退避與 WARN 狀態。
     */
    private void finishResumedHomes(MinecraftServer owner) {
        var pages=CorridorPageManager.forServer(owner);
        for(var resume : homeResumes()) {
            var sid=resume.sid;
            var row=journal.allFlushedSessions().get(sid) instanceof HomeSessionRecord home ? home : null;
            boolean gone=!homeResidue(sid) && !pages.hasReservation(sid);
            boolean dormant=row!=null && row.state()==SessionState.MEASURED && pages.homeMeasuredReleaseComplete(sid);
            boolean sealed=row!=null && row.state()==SessionState.SEALED;
            if(!gone && !dormant && !sealed) continue;
            if(gone && pages.releaseComplete(sid)) pages.acknowledgeRelease(sid);
            sessions.remove(resume.chamber,resume);
            releaseHomeTicket(sid);
            homeReturnRetries.remove(sid); homeWarnings.remove(sid);
            org.slf4j.LoggerFactory.getLogger("quantumchamber").info("開服接手的 HOME 旅程已收尾（{}），釋放 B 來源票：chamber={} session={}",
                    gone ? "列已移除" : dormant ? "MEASURED DORMANT 持鎖" : "SEALED",resume.chamber,sid);
        }
    }
    /** 只核對凍結的 Entry 權威（exact live B、Controller 實例、PROJECTION、投影端點 VALID），不把供電、cohort 或藥效當成返還目的的身分。 */
    private boolean entryAuthority(HomeRuntime runtime) {
        var endpoint=runtime.initial.entryEndpoint();
        var controller=runtime.controller;
        var pos=endpoint.controllerPos();
        if(exactEntry(endpoint)!=runtime.entryWorld || controller.isRemoved() || controller.getWorld()!=runtime.entryWorld
                || !controller.getPos().equals(pos) || controller.instanceKind()!=ChamberInstanceKind.PROJECTION) return false;
        var chunk=runtime.entryWorld.getChunkManager().getWorldChunk(pos.getX()>>4,pos.getZ()>>4);
        if(chunk==null || chunk.getBlockEntity(pos)!=controller) return false;
        var block=chunk.getBlockState(pos);
        if(!block.isOf(dev.quantumchamber.registry.ModBlocks.CHAMBER_CONTROLLER) || !block.equals(controller.getCachedState())
                || block.get(ChamberControllerBlock.FACING)!=endpoint.facing()) return false;
        try { return dev.quantumchamber.collapse.HomeEndpointAuthority.inspectEntry(server,endpoint)==dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus.VALID; }
        catch(RuntimeException unreadable) { return false; }
    }
    private boolean homeEligible(HomeRuntime runtime) {
        if(!entryAuthority(runtime) || runtime.controller.activationBlocked()
                || !ChamberActivationService.entryPowered(runtime.entryWorld,runtime.frame.controllerPos())) return false;
        var preview=new ChamberActivationService().evaluateEntryReadiness(runtime.entryWorld,runtime.controller);
        return preview.accepted() && new HashSet<>(preview.participantUuids()).equals(homeIds(runtime.initial))
                && runtime.initial.participants().stream().allMatch(person -> {
                    var player=server.getPlayerManager().getPlayer(person.playerUuid());
                    return player!=null && player.getServerWorld()==runtime.entryWorld && !player.isSpectator() && !player.hasVehicle()
                            && player.hasStatusEffect(ModEffects.QUANTUM_STATE);
                });
    }
    /** B 權威仍有效，且至少一位在線、存活的凍結參與者已沒有 QuantumState（自然到期或被牛奶解除）。 */
    private boolean homeBuffLapsed(HomeRuntime runtime) {
        return entryAuthority(runtime) && runtime.initial.participants().stream().anyMatch(person -> {
            var player=server.getPlayerManager().getPlayer(person.playerUuid());
            return player!=null && !player.isRemoved() && player.isAlive() && !player.hasStatusEffect(ModEffects.QUANTUM_STATE);
        });
    }
    /**
     * HOME 入場（plan :317）：checked ARMING → 逐人原生移動 → 重驗位置與 cohort 效果 → 逐人 {@link PlayerCheckpointStore#saveAndVerify} → 重驗位置、exact B 與效果 →
     * checked SUPERPOSITION（restore CAS，operation guard 內）→ 發布 mapping（{@code commitHomeInitial}）。任一步失敗都交 {@link #failHome}：依 ARMING 的進度把已移動的人
     * 原生移回 exact B 的原位，再 checked RETURNING。
     */
    private void enterHome(HomeRuntime runtime,CorridorPageManager pages) throws IOException {
        var target=server.getWorld(SuperpositionWorld.KEY);
        var sid=runtime.initial.sessionUuid();
        var entrance=pages.entrance(sid);
        var view=runtime.prepared.target().instances().getFirst();
        var poses=new LinkedHashMap<UUID,CorridorPageManager.PhysicalPose>();
        var basis=new CorridorBasis(runtime.frame.outwardFacing(),SessionSemantics.LATERAL_BUFF_MAINTAINED);
        for(var person : runtime.initial.participants()) {
            var local=basis.toCorridorPosition(ChamberSpaceCoordinates.localPosition(runtime.frame,person.sourcePosition()));
            var logical=new CorridorPageManager.LogicalPose(local.x,local.y,local.z,
                    basis.toCorridorVector(ChamberSpaceCoordinates.localVector(runtime.frame,person.sourceVelocity())),
                    basis.toCorridorYaw(localYaw(runtime.frame,person.yaw())),person.pitch());
            var player=server.getPlayerManager().getPlayer(person.playerUuid());
            var pose=SleepingEntry.standing(player,ChamberGeometry.interiorBox(entrance),pages.toPhysical(view.ref(),logical));
            if(player==null || !ChamberOccupantService.contains(ChamberGeometry.interiorBox(entrance),
                    player.getBoundingBox().offset(pose.position().subtract(player.getPos())))) throw new IllegalStateException("HOME 入場完整 bbox 超出入口");
            poses.put(person.playerUuid(),pose);
        }
        for(var move : poses.entrySet()) {
            if(!entryAuthority(runtime)) throw new IllegalStateException("HOME 入場移動前 B 身分失效");
            runtime.effects.verifyCurrent(server);
            var pose=move.getValue();
            runtime.moveAttempted.add(move.getKey());
            if(!transfers.move(server.getPlayerManager().getPlayer(move.getKey()),target,pose.position(),pose.velocity(),pose.yaw(),pose.pitch()))
                throw new IllegalStateException("HOME 部分移動失敗，尚未提交 cohort");
        }
        checkHomeTargets(runtime,target,entrance,poses);
        runtime.effects.verifyCurrent(server);
        for(var person : runtime.initial.participants()) PlayerCheckpointStore.saveAndVerify(server,
                server.getPlayerManager().getPlayer(person.playerUuid()),Optional.empty());
        checkHomeTargets(runtime,target,entrance,poses);
        if(!entryAuthority(runtime)) throw new IllegalStateException("HOME 發布前 B 身分失效");
        runtime.effects.verifyCurrent(server);
        var initial=runtime.initial;
        var active=initial.withState(SessionState.SUPERPOSITION);
        pages.exclusiveOperation(sid,() -> {
            var result=journal.commitHomeRestore(server,initial,active);
            if(!result.committed()) throw new IllegalStateException("HOME checked SUPERPOSITION 尚未確認："+result.status(),result.failure().orElse(null));
            return null;
        });
        pages.commitHomeInitial(sid,homeIds(initial));
        runtime.state=SessionState.SUPERPOSITION;
    }
    private void checkHomeTargets(HomeRuntime runtime,ServerWorld target,ChamberFrame entrance,Map<UUID,CorridorPageManager.PhysicalPose> poses) {
        for(var person : runtime.initial.participants()) {
            var player=server.getPlayerManager().getPlayer(person.playerUuid()); var pose=poses.get(person.playerUuid());
            if(player==null || player.getServerWorld()!=target || target.getEntity(person.playerUuid())!=player || player.isSpectator()
                    || player.getPos().squaredDistanceTo(pose.position())>=1e-12
                    || Math.abs(MathHelper.wrapDegrees(player.getYaw()-pose.yaw()))>=1e-4 || Math.abs(player.getPitch()-pose.pitch())>=1e-4
                    || !ChamberOccupantService.contains(ChamberGeometry.interiorBox(entrance),player.getBoundingBox()))
                throw new IllegalStateException("HOME 全群 actual world／pose／bbox 尚未確認");
        }
    }
    /**
     * HOME 入場或走廊的失敗（比照 legacy {@code fail}）：ARMING（或從未 checked）時把本 session 移動過、或目前在走廊的參與者原生移回 exact B 的快照原位
     * （last_checkpoint_fails_after_native_moves）；之後 checked RETURNING，只回 B。HOME 的 RestoreEntryEffectOnReturn 固定 0，不還原入場藥效。
     */
    private void failHome(HomeRuntime runtime,Exception failure) {
        var sid=runtime.initial.sessionUuid();
        // T5-4：入場或走廊失敗時，進行中的選門請求一併作廢、只釋放 SELECT_CHECK 票。
        releaseHomeSelect(runtime);
        var durable=journal.allFlushedSessions().get(sid) instanceof HomeSessionRecord home ? home : null;
        boolean rollback=durable==null || durable.state()==SessionState.ARMING;
        runtime.state=SessionState.RETURNING;
        if(rollback && entryAuthority(runtime)) {
            var corridor=server.getWorld(SuperpositionWorld.KEY);
            for(var person : runtime.initial.participants()) {
                var player=server.getPlayerManager().getPlayer(person.playerUuid());
                if(player!=null && !runtime.moveAttempted.contains(person.playerUuid()) && player.getServerWorld()!=corridor) continue;
                if(player!=null && (!rollback(player,runtime.entryWorld,runtime.frame,sid,runtime.initial.participants(),person)
                        || !ChamberOccupantService.contains(ChamberGeometry.interiorBox(runtime.frame),player.getBoundingBox())))
                    failure.addSuppressed(new IllegalStateException("rollback pose 尚未確認："+person.playerUuid()));
            }
        } else if(rollback) {
            failure.addSuppressed(new IllegalStateException("B 權威已失效，禁止向保存 pose 移動；保留 pending"));
        }
        try { homeReturning(sid); } catch(RuntimeException persistence) { failure.addSuppressed(persistence); }
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        if(failure instanceof CohortBuffLapsed && failure.getSuppressed().length==0)
            logger.info("凍結 cohort 的 QuantumState 已失效，依規則整組返回 B（正常結束，非故障、不退款）：session={}，原因={}",sid,failure.getMessage());
        else logger.warn("HOME 入場交易保留 RETURNING（返回 B）：session={}",sid,failure);
    }
    /** 未選定的 ARMING／SUPERPOSITION 以 checked restore CAS 轉 RETURNING（operation guard 內）；已是 RETURNING、已選定或已移除時不寫。 */
    private void homeReturning(UUID sid) {
        var durable=journal.allFlushedSessions().get(sid) instanceof HomeSessionRecord home ? home : null;
        if(durable==null || durable.state()==SessionState.RETURNING || durable.selected()) return;
        if(!journal.recoveryWritesSafe()) throw new IllegalStateException("未 checked authority 尚未確認，不可經返還落盤");
        var next=durable.withState(SessionState.RETURNING);
        CorridorPageManager.forServer(server).exclusiveOperation(sid,() -> {
            var result=journal.commitHomeRestore(server,durable,next);
            if(!result.committed()) throw new IllegalStateException("HOME RETURNING 尚未 checked："+result.status(),result.failure().orElse(null));
            return null;
        });
    }
    /**
     * runtime 已要求返還、checked 列卻仍是 ARMING／SUPERPOSITION（上一次寫不出）：依 per-SID 退避重試。B 的 Controller 沒有供電協調器會再呼叫 returnToOrigin，
     * 所以由這裡重試；有未確認的寫入（pending）時先做一次 checked 寫出讓它收斂。
     */
    private void retryHomeReturning(MinecraftServer owner,HomeRuntime runtime,HomeSessionRecord durable) {
        if(durable==null || durable.state()==SessionState.RETURNING || durable.selected()) return;
        var sid=runtime.initial.sessionUuid();
        var backoff=homeReturnRetries.computeIfAbsent(sid,ignored -> new dev.quantumchamber.collapse.CollapseBackoff());
        if(!backoff.ready(owner.getTicks())) return;
        try {
            if(!journal.pendingSessions().isEmpty()) journal.flush(owner);
            homeReturning(sid);
            backoff.reset(); homeWarnings.remove(sid);
        } catch(RuntimeException failure) {
            backoff.failed(owner.getTicks());
            warnHome(sid,"HOME 返還的 RETURNING 尚未 checked，依退避重試",failure);
        }
    }
    /**
     * HOME 的一個 tick 段（T5-3 Step 0，品質 M-10）：段內漏接的 RuntimeException 只記 WARN（同段同原因只記一次），不丟出，本 tick 其餘的 legacy、reposition 與 recovery
     * 照常。段內的 HOME 狀態不因此改變；下一 tick 照常重做。
     */
    private void isolateHome(String segment,Runnable body) {
        try {
            body.run();
            homeTickFailures.remove(segment);
        } catch(RuntimeException failure) {
            var key=FailureText.dedupeKey(failure);
            if(key.equals(homeTickFailures.put(segment,key))) return;
            org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("HOME 的 tick 段（{}）丟出意外例外，已隔離；本 tick 其餘的 legacy、reposition 與 recovery 照常：{}",
                    segment,FailureText.describe(failure),failure);
        }
    }
    private void warnHome(UUID sid,String message,RuntimeException failure) {
        var key=message+"｜"+FailureText.dedupeKey(failure);
        if(key.equals(homeWarnings.put(sid,key))) return;
        org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("{}：session={}：{}",message,sid,FailureText.describe(failure),failure);
    }
    // ---- M7 HOME（T5-4）：唯一 HOME 選擇（spec §4.2、§7 :198／:200／:201；plan :321、:323） ----

    /**
     * 點 HOME 門（{@code HomeDoorInteraction} 經 {@code ChamberCollapsePort.HomeDoors} 呼叫）：在該 SID 的 session operation guard 內做受理前預檢（不寫 journal），通過才借 A 的
     * SELECT_CHECK 票、記下請求；之後由 {@link #continueHomeSelects} 在票 FULL 的 tick 重驗並提交。受理回 {@link net.minecraft.util.ActionResult#CONSUME}（尚未選定，不宣稱成功），
     * 不受理回 FAIL。互動一律消耗，不落到候選門或一般艙門。
     * <p>受理之後到請求結束是 HOME 占住（M8 spec 3.3）：其他人再點，提示已有人在選；原點門者再點沒有提示（沿 M7）。已選定之後再點，提示已鎖定（D-28，M7 模式的走廊除外）；
     * 還沒返還的參與者這時已被 {@code ServerPlayNetworkHandlerRecoveryMixin} 凍結，真 client 的點門封包到不了這裡，所以看不到這一則（沿 M4 spec §10、M5 spec §10.8）。
     */
    public net.minecraft.util.ActionResult requestHomeSelect(ServerWorld world,BlockPos pos,ServerPlayerEntity player,CorridorPageManager.HomeDoorHit hit) {
        var owner=world.getServer();
        if(owner!=server || !owner.isOnThread() || !hit.current()) return net.minecraft.util.ActionResult.FAIL;
        var sid=hit.sessionUuid();
        var runtime=homeRuntimes().stream().filter(value -> value.initial.sessionUuid().equals(sid)).findFirst().orElse(null);
        var pages=CorridorPageManager.forServer(owner);
        if(pages.exploreDoorLocked(hit.key(),hit.owner())) {
            dev.quantumchamber.candidate.CandidateDoorInteraction.tellLocked(player);
            return net.minecraft.util.ActionResult.FAIL;
        }
        if(runtime!=null && runtime.select!=null && !runtime.select.player().equals(player.getUuid())) M7HomeFeedback.actionbar(player,M7HomeFeedback.Reason.HOME_SELECTING);
        if(runtime==null || runtime.select!=null || pages.operationInProgress(sid)) return net.minecraft.util.ActionResult.FAIL;
        try {
            return pages.exclusiveOperation(sid,() -> {
                // M7 T7-2（設計稿 8.1，切片方案交 T7 項 #8）：門命中正確、但新走廊還在生成（homeSelectable 為假）時提示點門者（每次點門）；回傳值不變（FAIL）。
                if(sameHomeDoor(pages,sid,pos,hit) && !pages.homeSelectable(sid)) {
                    M7HomeFeedback.actionbar(player,orJournalStopped(M7HomeFeedback.Reason.CORRIDOR_BUILDING));
                    return net.minecraft.util.ActionResult.FAIL;
                }
                if(!homeSelectValid(owner,runtime,player.getUuid(),player,world,pos,hit)) return net.minecraft.util.ActionResult.FAIL;
                // M8 spec D-8：原艙已拆除時，下面一定借不到票（要求 A 已登記），所以先說明原因；不借票、不占住。其他借不到票的情形照 M7，不提示。
                if(dev.quantumchamber.collapse.HomeEndpointAuthority.deadChamber(runtime.entryWorld,runtime.controller)) {
                    M7HomeFeedback.actionbar(player,M7HomeFeedback.Reason.ROOT_DESTROYED);
                    return net.minecraft.util.ActionResult.FAIL;
                }
                var lease=dev.quantumchamber.collapse.HomeRootTickets.acquire(owner,sid,runtime.initial.rootAnchor(),dev.quantumchamber.collapse.HomeRootTickets.Purpose.SELECT_CHECK);
                if(lease.isEmpty()) return net.minecraft.util.ActionResult.FAIL;
                runtime.select=new HomeSelectRequest(player.getUuid(),player,world,pos.toImmutable(),hit,owner.getTicks(),lease.get());
                runtime.selectCheckingNotified=false;
                return net.minecraft.util.ActionResult.CONSUME;
            });
        } catch(RuntimeException refused) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber").debug("HOME 點門不受理：session={}：{}",sid,FailureText.describe(refused));
            return net.minecraft.util.ActionResult.FAIL;
        }
    }

    /** HOME 占住（M8 spec 3.3、D-10）：這個 SID 有人點了 HOME 門、請求還沒結束時，是那位點門者；否則為空。 */
    public Optional<UUID> homeSelectHolder(MinecraftServer owner,UUID sid) {
        requireServer(owner);
        return homeRuntimes().stream().filter(runtime -> runtime.initial.sessionUuid().equals(sid) && runtime.select!=null).map(runtime -> runtime.select.player()).findFirst();
    }

    /**
     * 選門請求的續行（spec §4.2 :100–:103、§7 :198）：受理之後 200 tick 內，A 的 SELECT_CHECK 票 FULL 的那個 tick 進該 SID 的 operation guard，重抓並重驗全部條件
     * （{@link #homeSelectValid}，含 A 此刻的電位），全過才以 restore CAS checked MEASURED＋HOME（first-wins）。請求只用一次；不論結果都只釋放自己的 SELECT_CHECK 票。
     * <p>T5-4 fix1：runtime 已不是 SUPERPOSITION，或 checked 列已不是 SUPERPOSITION／未選定（取消、牛奶、離線、B 失效或另一個已確認狀態）時，請求已不可能提交：立即釋票、
     * 丟請求，不等滿 200 tick（品質 M-6，設計稿 §1.2「票已失效：釋票、丟請求」）。選門 checked 之後的釋票失敗只記 WARN，仍完成 runtime 的 MEASURED 與 INFO（品質 M-5；
     * 票由原艙票 owner 之後續清，比照 {@link #releaseHomeSelect}）。
     */
    private void continueHomeSelects(MinecraftServer owner) {
        var pages=CorridorPageManager.forServer(owner);
        for(var runtime : homeRuntimes()) {
            var request=runtime.select;
            if(request==null) continue;
            var sid=runtime.initial.sessionUuid();
            if(owner.getTicks()-request.requestedAt()>=200) { timeoutHomeSelect(runtime); continue; }
            boolean stale;
            try {
                stale=runtime.state!=SessionState.SUPERPOSITION || !(journal.allFlushedSessions().get(sid) instanceof HomeSessionRecord row)
                        || row.state()!=SessionState.SUPERPOSITION || row.selected();
            } catch(RuntimeException unreadable) { stale=true; }
            if(stale) { releaseHomeSelect(runtime); continue; }
            if(pages.operationInProgress(sid)) continue;
            boolean full;
            try { full=request.lease().full(); }
            catch(RuntimeException unreadable) { releaseHomeSelect(runtime); continue; }
            if(!full) {
                // M7 T7-2（設計稿 8.1）：選門請求第一次看到 A 的 SELECT_CHECK 票未 FULL 時，提示點門者「正在檢查原艙…」（每個請求一次）。
                if(!runtime.selectCheckingNotified) {
                    runtime.selectCheckingNotified=true;
                    M7HomeFeedback.actionbar(owner.getPlayerManager().getPlayer(request.player()),M7HomeFeedback.Reason.CHECKING_ROOT);
                }
                continue;
            }
            runtime.select=null;
            SessionRecoveryState.CommitResult result=null;
            boolean released=false;
            try { result=pages.exclusiveOperation(sid,() -> commitHomeSelect(owner,runtime,request)); }
            catch(RuntimeException failure) { warnHome(sid,"HOME 選門的重驗或提交丟出例外，保持未選定",failure); }
            finally {
                // T6 設計稿 11.1（M-4）：以 lease 身分釋放（不是以 SID 釋放），PREPARE 的 A 準備票加入之後也只會釋放自己的 SELECT_CHECK 票。
                try { request.lease().close(); released=true; }
                catch(RuntimeException failure) { warnHome(sid,"HOME 選門之後的 SELECT_CHECK 票釋放失敗（原艙票 owner 之後續清）",failure); }
            }
            if(result!=null && result.committed()) {
                runtime.state=SessionState.MEASURED;
                org.slf4j.LoggerFactory.getLogger("quantumchamber").info("HOME 選門已 checked（MEASURED＋HOME），SELECT_CHECK 票{}：chamber={} session={} player={}",
                        released ? "已釋放" : "釋放失敗、由原艙票 owner 續清",runtime.initial.chamberUuid(),sid,request.player());
                dev.quantumchamber.candidate.CandidateDoorInteraction.soundLocked(owner,runtime.initial.participants());
            } else if(result!=null) {
                // M7 T7-4 Step 0（formal-select-diag-report 建議 1；spec §4.2「保持未選定、提示原因」）：提交沒有成立（例如 journal 的 atomic move 被外部程序拒絕）時不再靜默：
                // 記 WARN（同原因去重、附原始 cause）並提示點門者；列保持未選定。不重試、不主動 flush（使用者 10-21 裁示）。
                var status=result.status();
                warnHome(sid,"HOME 選門的寫出未確認（"+status+"），保持未選定",result.failure().orElseGet(() -> new IllegalStateException(status.name())));
                M7HomeFeedback.actionbar(request.instance(),orJournalStopped(M7HomeFeedback.Reason.SELECT_FAILED));
            }
        }
    }

    /**
     * guard 內：重驗通過才 checked SUPERPOSITION→MEASURED＋Selected；不通過回 null（不寫）。FULL 之後另核 A 此刻的 enabled／身分／結構／電位（{@code checkRoot(...,true)}
     * 為 READY；在其他條件都通過之後才核，與原本在 {@link #homeSelectValid} 末尾的次序相同）。M7 T7-2（設計稿 8.1）：A 不是 READY 時依結果提示點門者一則。
     */
    private SessionRecoveryState.CommitResult commitHomeSelect(MinecraftServer owner,HomeRuntime runtime,HomeSelectRequest request) {
        if(!homeSelectValid(owner,runtime,request.player(),request.instance(),request.world(),request.pos(),request.hit())) return null;
        var root=dev.quantumchamber.collapse.HomeEndpointAuthority.checkRoot(owner,runtime.initial.rootAnchor(),true);
        if(root!=dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus.READY) {
            M7HomeFeedback.actionbar(request.instance(),rootReason(root));
            return null;
        }
        var row=(HomeSessionRecord)journal.allFlushedSessions().get(runtime.initial.sessionUuid());
        var h=row.home();
        // 選了 HOME 的列沒有 Explore（M8 spec 7.3、D-2），所以這裡刻意用 8 參數建構子，不用 with 方法。
        var selected=new HomeSessionRecord(row.sessionUuid(),row.chamberUuid(),row.rootAnchor(),row.entryEndpoint(),row.participants(),row.spaceLeases(),SessionState.MEASURED,
                new HomeSessionRecord.Home(new HomeSessionRecord.Selected(HomeDoorLayout.key(row.sessionUuid()),request.player(),owner.getOverworld().getTime()),
                        h.committedAtGameTime(),h.passageOpenedAtGameTime(),h.passageExpiresAtGameTime(),h.crossed(),h.recoveryRequired(),h.stopReason(),h.stoppedAtGameTime(),
                        h.closeIntent(),h.sealedReason()));
        return journal.commitHomeRestore(owner,row,selected);
    }

    /**
     * 選門的條件（spec §4.2 :99–:101、plan :321）。受理與 FULL 之後共用；FULL 之後另核的 A（此刻的 enabled／身分／結構／電位）在 {@link #commitHomeSelect}
     * （M7 T7-2 拆出 RootStatus 以便提示原因；次序不變，仍在下列條件都通過之後才核）。
     * <ol>
     * <li>門：current mapping 上的 HOME 門與點門當下的定位完全相同（DoorKey、owner 的 instanceEpoch 與 slot、current epoch），點的格是它的 25 格之一；</li>
     * <li>走廊：沒有新實例在建造或搬移、租約都已實體就緒（使用者 2026-11-25「新走廊建造中不受理」）；</li>
     * <li>原玩家實體：同一個 instance、在走廊、存活、非旁觀、未 removed，bbox 完整在門所在的唯一 current 實例，可以互動這扇門；</li>
     * <li>cohort：凍結 cohort 全員仍有 QuantumState、在走廊（{@code homeCohortHasBuff}），沒有人已 Returned；</li>
     * <li>checked 列 current＝flushed＝SUPERPOSITION、未選定、沒有待確認的 roll-forward、不在隔離；runtime 仍是 SUPERPOSITION；</li>
     * <li>B：exact live、Controller 與投影端點 VALID、此刻供電、封艙。</li>
     * </ol>
     */
    private boolean homeSelectValid(MinecraftServer owner,HomeRuntime runtime,UUID playerUuid,ServerPlayerEntity player,ServerWorld world,BlockPos pos,
            CorridorPageManager.HomeDoorHit hit) {
        var sid=runtime.initial.sessionUuid();
        var pages=CorridorPageManager.forServer(owner);
        var door=pages.currentHomeDoor(sid);
        if(!sameHomeDoor(pages,sid,pos,hit) || !pages.homeSelectable(sid)) return false;
        var corridor=owner.getWorld(SuperpositionWorld.KEY);
        boolean sameEntity=owner.getPlayerManager().getPlayer(playerUuid)==player && world==corridor && player.getServerWorld()==corridor
                && corridor.getEntity(playerUuid)==player && player.isAlive() && !player.isSpectator() && !player.isRemoved();
        if(!sameEntity || !pages.homePlayerOwner(sid,player).equals(Optional.of(door.get().owner()))
                || pages.homeDoorCells(sid,door.get().owner()).stream().noneMatch(cell -> player.canInteractWithBlockAt(cell,1.0))) return false;
        if(!(journal.allFlushedSessions().get(sid) instanceof HomeSessionRecord row) || !row.equals(journal.allSessions().get(sid))
                || row.state()!=SessionState.SUPERPOSITION || row.selected()
                || journal.rollForwardPending(sid) || journal.quarantinedSessions().contains(sid) || runtime.state!=SessionState.SUPERPOSITION
                || row.participants().stream().noneMatch(person -> person.playerUuid().equals(playerUuid))
                || row.participants().stream().anyMatch(SessionRecoveryRecord.Participant::returned) || !pages.homeCohortHasBuff(sid)) return false;
        return entryAuthority(runtime) && ChamberActivationService.entryPowered(runtime.entryWorld,runtime.frame.controllerPos()) && homeEntrySealed(runtime);
    }

    /** 點的格是 current mapping 上的 HOME 門，而且與點門當下的定位完全相同（DoorKey、owner 的 instanceEpoch 與 slot、current epoch），在它的 25 格之一。 */
    private static boolean sameHomeDoor(CorridorPageManager pages,UUID sid,BlockPos pos,CorridorPageManager.HomeDoorHit hit) {
        var door=pages.currentHomeDoor(sid);
        return door.isPresent() && door.get().equals(hit) && pages.homeDoorCells(sid,hit.owner()).contains(pos);
    }

    /** B 封艙：exact B 的艙體結構完整、門關上（{@link ChamberDetector} 的 valid 與 sealed；不看 cohort，cohort 在走廊）。 */
    private boolean homeEntrySealed(HomeRuntime runtime) {
        var structure=new ChamberDetector().validate(new WorldChamberBlockView(runtime.entryWorld),runtime.frame);
        return structure.valid() && structure.sealed();
    }

    /** 作廢這個 runtime 的選門請求並只釋放它的 SELECT_CHECK 票（冪等；T6 設計稿 11.1 M-4：以 lease 身分釋放，已不是本票時 {@code Lease.close} 不動作）。 */
    private void releaseHomeSelect(HomeRuntime runtime) {
        var request=runtime.select;
        if(request==null) return;
        runtime.select=null;
        try { request.lease().close(); }
        catch(RuntimeException failure) { warnHome(runtime.initial.sessionUuid(),"HOME 選門請求的 SELECT_CHECK 票釋放失敗（原艙票 owner 之後續清）",failure); }
    }

    /** spec §10 :311：{@code /reload} 時取消所有未選定的選門請求、釋放票（已 checked 的 HOME 不受影響）。M7 T7-2：點門者收到檢查逾時提示（{@link #timeoutHomeSelect}）。 */
    private void cancelHomeSelects(MinecraftServer owner) {
        if(owner!=server || !owner.isOnThread()) return;
        for(var runtime : homeRuntimes()) timeoutHomeSelect(runtime);
    }

    /**
     * M7 T7-2（設計稿 8.1；spec §7 :198）：選門請求 200 tick 逾時或 {@code /reload} 取消時，先提示點門者（在線時）「原艙檢查逾時，請稍後重試」一則，再作廢請求、只釋放它的
     * SELECT_CHECK 票（{@link #releaseHomeSelect}）。沒有請求時不做事。其他作廢（請求已不可能提交、票讀取失敗、入場或走廊失敗、釋放 runtime）不提示。
     */
    private void timeoutHomeSelect(HomeRuntime runtime) {
        var request=runtime.select;
        if(request==null) return;
        M7HomeFeedback.actionbar(server.getPlayerManager().getPlayer(request.player()),M7HomeFeedback.Reason.CHECK_TIMEOUT);
        releaseHomeSelect(runtime);
    }

    /**
     * 選定之後的保留式清理已完成、列是 MEASURED DORMANT：釋放 HOME runtime 與 Entry=B 來源票（比照 legacy DORMANT）；艙仍由 journal 持鎖（spec §6）。
     * <p>M7 T6-6（T6 設計稿 2.6 第 2 點）：checked 列進入 SEALED（任何原因）時同樣釋放 live runtime 與 B 來源票，比照 {@link #finishResumedHomes} 第 3 款與 {@link #releaseOnSealed}：
     * 永久封存不讓 B 的 Controller chunk 一直被載入，也滿足 v1.6 D {@link #permanentlySealedOnly} 的「沒有 runtime」前提。SEALED(AUTHORITY_UNREADABLE) 之後的重試由 HomePassage
     * 提交 COLLAPSING、再經 {@link #adoptHomeSource} 登記（HomeResume），不需要原本的 runtime。
     */
    private void releaseDormantHomeRuntimes(MinecraftServer owner) {
        var pages=CorridorPageManager.forServer(owner);
        for(var runtime : homeRuntimes()) {
            var sid=runtime.initial.sessionUuid();
            // 選定之後的列已 checked 移除（回程終局 owner 的結案，或 HomePassage 收完「留在這裡」的列）：runtime 不再有列可跟隨，一併釋放。
            boolean removed=runtime.state!=SessionState.ARMING && runtime.state!=SessionState.SUPERPOSITION && runtime.state!=SessionState.RETURNING
                    && !homeResidue(sid) && !pages.hasReservation(sid);
            var row=journal.allFlushedSessions().get(sid) instanceof HomeSessionRecord home ? home : null;
            boolean sealed=row!=null && row.state()==SessionState.SEALED;
            if(!removed && !sealed && (row==null || row.state()!=SessionState.MEASURED || !pages.homeMeasuredReleaseComplete(sid))) continue;
            releaseHomeSelect(runtime);
            releaseHomeRuntime(runtime);
            homeReturnRetries.remove(sid); homeWarnings.remove(sid);
            if(sealed) org.slf4j.LoggerFactory.getLogger("quantumchamber").info("HOME 列已進入 SEALED（{}），釋放 live runtime 與 B 來源票（封存列留在 journal、艙仍由 journal 持鎖）：chamber={} session={}",
                    row.sealCause().map(HomeSessionRecord.SealCause::name).orElse("?"),runtime.initial.chamberUuid(),sid);
            else if(removed) org.slf4j.LoggerFactory.getLogger("quantumchamber").info("HOME 選定之後的旅程已收完、列已移除，釋放 runtime 與 B 來源票，艙解除占用：chamber={} session={}",
                    runtime.initial.chamberUuid(),sid);
            else org.slf4j.LoggerFactory.getLogger("quantumchamber").info("HOME 選定之後全員已返回 B、走廊已清理，MEASURED DORMANT 持鎖、釋放 runtime 與 B 來源票：chamber={} session={}",
                    runtime.initial.chamberUuid(),sid);
        }
    }

    /**
     * M7 T6-6（T6 設計稿 7.4；使用者 2026-11-29 選「不新增出口，記為已知限制（建議）」）：返還中的 HOME 列遇到 B 端點長期失效時的有界處置。對象是本 manager 持有 Entry=B 來源票的
     * owner（live {@link HomeRuntime} 與 {@link HomeResume}），而且 checked 列還在返還中（{@link #homeReturnInProgress}：未選定的 RETURNING，或選定的 MEASURED／
     * COLLAPSING 而租約非空）；已清理的選定列交 HomePassage 的封存（7.1）。
     * <ul>
     * <li>觸發：持有 B 來源票、exact live B 存在、B 的 Controller chunk 已載入，而且 {@code inspectEntry} 是 ENTRY_AUTHORITY_INVALID 或 AUTHORITY_CORRUPT（不套 HomePassage 的物理分類：
     *     B 結構被破壞與持久錯配都算；UNKNOWN、AUTHORITY_UNREADABLE 不觸發）。</li>
     * <li>處置：釋放 B 來源票，per-SID 退避（{@link dev.quantumchamber.collapse.CollapseBackoff}，200→12000 tick）期滿之後由這裡重取（取到的那個 tick 不判斷）；每個 server instance
     *     每個 SID 只記一則 ERROR（字句涵蓋兩種原因）。列、busy 與 A 的保護都保留，不改送 A、出生點或其他宇宙，不新增出口（spec §9.2 :271）。</li>
     * <li>B 修好之後：返還引擎每 tick 重判 B 的端點（{@code SessionRecoveryManager.recoverHome}），退避期滿重取票之後返還續做；持票時 B 端點 VALID 就清掉退避。</li>
     * </ul>
     * 只讀 journal 與世界，不寫 journal；查詢丟出時本 tick 略過這個 SID。
     */
    private void boundInvalidHomeEntries(MinecraftServer owner) {
        var owners=new LinkedHashMap<UUID,HomeSessionRecord.EntryEndpoint>();
        for(var value : sessions.values()) {
            if(value instanceof HomeRuntime runtime) owners.put(runtime.initial.sessionUuid(),runtime.initial.entryEndpoint());
            else if(value instanceof HomeResume resume) owners.put(resume.sid,resume.entry);
        }
        homeEntryInvalid.keySet().retainAll(owners.keySet());
        int now=owner.getTicks();
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        for(var entry : owners.entrySet()) {
            var sid=entry.getKey(); var endpoint=entry.getValue();
            var backoff=homeEntryInvalid.get(sid);
            if(!homeTickets.containsKey(sid)) {
                if(backoff==null || !backoff.ready(now)) continue;
                var world=exactEntry(endpoint);
                if(world==null) continue;
                homeSourceTicket(sid,world,endpoint.controllerPos());
                logger.info("HOME 返還中 B 端點失效的退避期滿，重取 B 來源票（下一個 tick 起重新核對 B 端點）：session={} entry={}",sid,endpoint.worldKey());
                continue;
            }
            if(!(journal.allFlushedSessions().get(sid) instanceof HomeSessionRecord row) || !homeReturnInProgress(row)) continue;
            var world=exactEntry(endpoint);
            var pos=endpoint.controllerPos();
            if(world==null || world.getChunkManager().getWorldChunk(pos.getX()>>4,pos.getZ()>>4)==null) continue;
            dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus status;
            try { status=dev.quantumchamber.collapse.HomeEndpointAuthority.inspectEntry(owner,endpoint); }
            catch(RuntimeException unreadable) { continue; }
            if(status==dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus.VALID) {
                if(homeEntryInvalid.remove(sid)!=null) logger.info("HOME 返還中的 B 端點已恢復 VALID，返還續做：session={} entry={}",sid,endpoint.worldKey());
                continue;
            }
            if(status!=dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus.ENTRY_AUTHORITY_INVALID
                    && status!=dev.quantumchamber.collapse.HomeEndpointAuthority.EntryStatus.AUTHORITY_CORRUPT) continue;
            releaseHomeTicket(sid);
            var delay=homeEntryInvalid.computeIfAbsent(sid,ignored -> new dev.quantumchamber.collapse.CollapseBackoff());
            delay.failed(now);
            if(homeEntryInvalidReported.add(sid)) {
                logger.error("HOME 返還中，B 端點的結構或身分紀錄不合法（{}：結構被破壞，或 ledger／catalog 錯配）：保留這趟回程（不改送 A、出生點或其他宇宙），A 維持保護、艙維持占用；"
                        +"已釋放 B 來源票，依退避（200→12000 tick）重取，B 修好之後會自動續做返還。已知限制：B 修好之前這趟回程不會結束（每個 server instance 每個 session 只記這一則）："
                        +"chamber={} session={} entry={} 下一次重取 tick {}",status,row.chamberUuid(),sid,endpoint.worldKey(),delay.retryAtTick());
            } else logger.info("HOME 返還中 B 端點仍不合法（{}），再次釋放 B 來源票，{} tick 後重取：session={}",status,delay.delayTicks(),sid);
        }
    }

    /** 返還還在進行（{@link #boundInvalidHomeEntries} 的對象）：未選定的 RETURNING，或選定的 MEASURED／COLLAPSING 而租約非空。 */
    private static boolean homeReturnInProgress(HomeSessionRecord row) {
        if(!row.selected()) return row.state()==SessionState.RETURNING;
        return (row.state()==SessionState.MEASURED || row.state()==SessionState.COLLAPSING) && !row.spaceLeases().isEmpty();
    }

    /**
     * C4：未選定的走廊取消沿用 gateway 的 {@link #returnToOrigin}，B（PROJECTION）的 Controller 走這個 HOME 分支：以投影索引辨識 exact B 的 Chamber，
     * 未選定的 ARMING／SUPERPOSITION checked 轉 RETURNING（只回 B）；回傳是否已沒有這座艙的旅程。已選定的 HOME 列這裡不動（選定之後 B 端的操作屬 T6）。
     */
    private boolean returnToEntry(ServerWorld world,ChamberControllerBlockEntity controller) {
        var id=ChamberCollapsePort.projections().entryChamber(world,controller);
        if(id.isEmpty()) return false;
        var chamber=id.get();
        HomeSessionRecord row=null;
        for(var value : journal.allFlushedSessions().values()) if(value instanceof HomeSessionRecord home && home.chamberUuid().equals(chamber)
                && home.entryEndpoint().worldKey().equals(world.getRegistryKey().getValue()) && home.entryEndpoint().controllerPos().equals(controller.getPos())) row=home;
        var runtime=sessions.get(chamber) instanceof HomeRuntime home ? home : null;
        if(row==null && runtime==null) return !globalChamberBusy(server,chamber);
        if(row==null || row.selected()
                || CorridorPageManager.forServer(server).operationInProgress(row.sessionUuid())) return false;
        if(row.state()==SessionState.ARMING || row.state()==SessionState.SUPERPOSITION) {
            try { homeReturning(row.sessionUuid()); }
            catch(RuntimeException failure) { warnHome(row.sessionUuid(),"HOME 走廊取消的 RETURNING 尚未 checked，稍後重試",failure); }
            if(runtime!=null) runtime.state=SessionState.RETURNING;
        }
        return false;
    }
    private static Set<UUID> homeIds(HomeSessionRecord record) {
        return record.participants().stream().map(SessionRecoveryRecord.Participant::playerUuid).collect(java.util.stream.Collectors.toSet());
    }
    @Override public StartResult start(ServerWorld source,ChamberControllerBlockEntity controller,List<UUID> requested) {
        // M7 T7-1（設計稿 3.3）：投影 B 的 Controller（供電協調的 B 分支）改派 HOME 入場；B 沒有 chamber UUID，legacy 路徑一律拒絕。
        if(controller.instanceKind()==ChamberInstanceKind.PROJECTION) return startHome(source,controller,requested);
        var owner=source.getServer();
        var chamber=controller.chamberUuid();
        var id=UUID.randomUUID();
        if(chamber==null || !claimProvisional(owner,chamber,id)) return StartResult.REJECTED;
        try { return startClaimed(source,controller,requested,chamber,id); }
        finally { cancelProvisional(owner,chamber,id); }
    }
    private StartResult startClaimed(ServerWorld source,ChamberControllerBlockEntity controller,List<UUID> requested,UUID chamber,UUID id) {
        // M7 spec v1.6 A：latch 為真（取消或回家之後尚未有玩家親手關門）時，與供電協調同樣拒絕。
        if(requested.isEmpty()
                || new HashSet<>(requested).size()!=requested.size() || controller.activationBlocked() || controller.candidateRetryRequiresLow()
                || controller.rearmRequiresPlayerClose()) return StartResult.REJECTED;
        var preview=new ChamberActivationService().evaluateReadiness(source,controller);
        if(!preview.accepted() || !new HashSet<>(preview.participantUuids()).equals(new HashSet<>(requested))
                || !source.isReceivingRedstonePower(controller.getPos())) return StartResult.REJECTED;
        // 1.8.1 S2：地獄與終界的原艙，走廊裡的一般門一扇都打不開，不讓整隊白進去一趟。排在隊員修得好的原因（人數、忙碌、騎乘）之前，免得修好了才發現不能出發。
        if(dev.quantumchamber.candidate.SourceWorldSupport.wrongDimension(source)) return rejected(source,controller,StartRejection.DIMENSION_UNSUPPORTED);
        if(requested.size()>ChamberOccupantService.MAX_CREW) return rejected(source,controller,StartRejection.CREW_TOO_LARGE);
        // 任何 authority 建立或 reservation 前先做跨 session 玩家預檢；DORMANT receipt 只封鎖自己的 Chamber。
        if(!journal.participantsAvailable(requested)) return rejected(source,controller,StartRejection.PARTICIPANT_BUSY);
        if(anyRiding(requested)) return rejected(source,controller,StartRejection.PARTICIPANT_RIDING);
        // 原生玩家 checkpoint 是提交 SUPERPOSITION 與安全返還的必要條件；平台或存檔 volume 不支援時，在凍結 candidate context、
        // reservation、效果快照或任何玩家移動之前受控拒絕，不能讓玩家進走廊後卡在 RETURNING。
        if(!checkpointCapable()) return rejected(source,controller,StartRejection.PLATFORM_UNSUPPORTED);
        // 1.7.0：別的模組換掉存檔元件時（C2ME 的預設設定），旅程永遠收不了尾，同樣在動任何東西之前拒絕。
        if(!dev.quantumchamber.persistence.ChunkStorageSupport.supported(source)) return rejected(source,controller,StartRejection.STORAGE_REPLACED);
        // 1.8.0 S2：來源世界開不出新的宇宙時，進了走廊也只會整隊被送回；從投影艙出發（startHome）不擋，回家門一定要走得到。
        if(dev.quantumchamber.candidate.SourceWorldSupport.blocksDeparture(server)) return rejected(source,controller,StartRejection.WORLD_UNSUPPORTED);
        // 1.3.3 S3：登記要先落盤，旅程紀錄才不會指向磁碟上沒有的艙（重啟後整隊凍結）；失敗已由登記檔記 ERROR。
        try { ChamberRegistryState.get(server).flush(server); }
        catch(RuntimeException unwritten) { return rejected(source,controller,journalRejection()); }
        var frame=new ChamberFrame(controller.getPos(),controller.getCachedState().get(ChamberControllerBlock.FACING));
        dev.quantumchamber.candidate.CandidatePolicySnapshot candidateContext;
        try { candidateContext=SuperpositionSession.freezeCandidateContext(server,source); }
        catch(IOException | RuntimeException unhealthy) { return rejected(source,controller,StartRejection.DATA_UNAVAILABLE); }
        var effects=new QuantumEffectTransaction(requested.stream().map(playerId -> server.getPlayerManager().getPlayer(playerId)).toList());
        var pages=CorridorPageManager.forServer(server);
        CorridorPageManager.PreparedMappings prepared;
        try { prepared=pages.reserveInitial(id,chamber,frame.outwardFacing(),Set.of(0L),SessionSemantics.LATERAL_BUFF_MAINTAINED); }
        catch(IllegalArgumentException | IllegalStateException capacity) {
            // 1.4.0 W1：世界邊界放不下走廊時用自己的原因；走廊額度不足之外的例外提示「走廊暫時開不起來」（1.9.0 F4），原因留在 log。
            // 出發會自動重試，同一座艙同一個原因只記一次（和從投影艙出發共用去重表；艙的 UUID 不重複）。
            if(!(capacity instanceof dev.quantumchamber.corridor.CorridorSpaceFull)
                    && !("走廊預留被拒｜"+FailureText.dedupeKey(capacity)).equals(homeStartRefusals.put(chamber,"走廊預留被拒｜"+FailureText.dedupeKey(capacity))))
                org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("走廊預留被拒（不是走廊額度不足；同一座艙同一個原因只記一次）：chamber={}",chamber,capacity);
            return rejected(source,controller,StartRejection.corridorRefusal(capacity));
        }
        var origin=new ChamberOriginAuthority(chamber,source.getRegistryKey().getValue(),
                dev.quantumchamber.universe.DimensionRole.fromVanillaKey(source.getRegistryKey()).orElseThrow(),
                frame.controllerPos(),frame.outwardFacing(),ChamberInstanceKind.ORIGIN);
        var initial=SessionRecoveryRecord.candidateAware(id,chamber,origin,effects.snapshots(),prepared.target().instances().stream()
                .map(view -> new SessionRecoveryRecord.SpaceLease(view.ref().slotId(),view.bounds())).toList(),SessionState.ARMING,false,
                SessionSemantics.LATERAL_BUFF_MAINTAINED,candidateContext);
        var runtime=new SuperpositionSession(source,controller,frame,effects,prepared,initial);
        if (!ownsProvisional(server,chamber,id)) throw new IllegalStateException("入場前的暫占已失效");
        sessions.put(chamber,runtime);
        try { journal.put(initial); journal.flush(server); }
        catch(RuntimeException failure) {
            // 初始 ARMING 未 checked：沒有上一份 flushed authority，只能 CAS 移除並取消零 geometry reservation。
            if(abandonInitial(runtime,failure)) return rejected(source,controller,journalRejection());
            fail(runtime,failure); settleUncheckedInitial(runtime); return StartResult.STAGING;
        }
        var previous=abandonWarnings.remove(chamber);
        if(previous!=null) org.slf4j.LoggerFactory.getLogger("quantumchamber").info("入場 ARMING 已恢復 checked 落盤：chamber={}（先前放棄原因：{}）",chamber,previous.reason());
        try {
            sourceTicket(initial);
            pages.chooseDoor(prepared,dev.quantumchamber.chosen.ChosenUniverses.forDeparture(source,frame,chamber,requested,candidateContext));
            pages.prepare(prepared);
            return StartResult.STAGING;
        } catch(RuntimeException failure) {
            fail(runtime,failure); return StartResult.STAGING;
        }
    }
    /**
     * 每次入場前重驗 playerdata 的原生 checkpoint 能力（只做目錄的 metadata 檢查，不開玩家檔，成本小；Linux／macOS 的目錄 fsync 每個程序只做一次），不快取成功結果；
     * 同一原因只記一次 WARN，恢復通過時記一次 INFO。
     */
    private boolean checkpointCapable() {
        var reason=PlayerCheckpointStore.unsupportedReason(server);
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        if(reason.isEmpty()) {
            if(checkpointWarning!=null) logger.info("玩家原生 checkpoint 能力預檢已恢復通過，重新允許入場（先前原因：{}）",checkpointWarning);
            checkpointWarning=null;
            return true;
        }
        if(!reason.get().equals(checkpointWarning)) logger.warn("玩家原生 checkpoint 能力預檢未通過，拒絕入場（不預留走廊、不改效果、不移動玩家）：{}；playerdata={}",
                reason.get(),server.getSavePath(net.minecraft.util.WorldSavePath.PLAYERDATA));
        checkpointWarning=reason.get();
        return false;
    }
    /**
     * 初始 ARMING 未能 checked 落盤時放棄入場：先以 CAS 移除未 checked record，再補一次 checked 寫出，覆寫磁碟上可能已原子寫入但未確認的
     * ARMING（readback 才失敗的窗口）；最後取消零 geometry reservation 並移除 runtime。成功時玩家未移動，沒有 journal、runtime、source ticket、
     * slot 或 page 保留。補寫失敗不影響放棄：record 已不在 current，journal 保持 dirty，由下一次寫出覆寫。CAS 或清理失敗才改走既有 RETURNING。
     */
    private boolean abandonInitial(SuperpositionSession runtime,RuntimeException failure) {
        var initial=runtime.initial;
        RuntimeException unacknowledged=null;
        try {
            if(!journal.abortUnchecked(initial) || journal.records().containsKey(initial.sessionUuid())
                    || journal.flushedRecords().containsKey(initial.sessionUuid())) return false;
            try { journal.flush(server); }
            catch(RuntimeException overwrite) { unacknowledged=overwrite; }
            cancelInitial(runtime);
        } catch(RuntimeException cleanup) {
            failure.addSuppressed(cleanup);
            if(unacknowledged!=null) failure.addSuppressed(unacknowledged);
            return false;
        }
        warnAbandoned(initial,failure,unacknowledged);
        return true;
    }
    /**
     * 取消從未 checked 的初始 reservation，並移除 runtime 與來源票。可安全重試：cancelPrepared 成功後先保留 RetiredMappings，
     * retire 失敗時下一次只重做 retire。
     */
    private void cancelInitial(SuperpositionSession runtime) {
        var pages=CorridorPageManager.forServer(server);
        var sid=runtime.initial.sessionUuid();
        var retired=retiredInitial.get(sid);
        if(retired==null) { retired=pages.cancelPrepared(runtime.prepared); retiredInitial.put(sid,retired); }
        pages.retire(retired);
        retiredInitial.remove(sid);
        sessions.remove(runtime.initial.chamberUuid());
        var ticket=tickets.remove(sid);
        if(ticket!=null) ticket.world().getChunkManager().removeTicket(SOURCE_TICKET,ticket.chunk(),2,sid);
    }
    /** 放棄入場時已記 WARN 的原因：key 只用來去重（不含檔案路徑等不穩定細節），reason 是顯示文字。 */
    private record AbandonWarning(String key,String reason) {}
    /**
     * 放棄入場的 WARN 帶 root cause，依 chamber＋原因去重（比照 checkpointCapable）；同一 chamber 之後 checked 落盤成功時記一次 INFO。
     * 去重鍵是 {@link FailureText#dedupeKey} 加上補寫是否成功，不用顯示文字：暫存檔路徑等細節每次都不同，持續故障時會讓同一原因每次都記 WARN。
     */
    private void warnAbandoned(SessionRecoveryRecord initial,RuntimeException failure,RuntimeException unacknowledged) {
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        var key=FailureText.dedupeKey(failure)+"｜補寫="+(unacknowledged==null ? "成功" : "失敗");
        var reason=FailureText.describe(failure)+"；"+(unacknowledged==null ? "磁碟上可能未確認的 ARMING 已由 checked 寫出覆寫"
                : "補寫失敗，journal 保持 dirty，由下一次寫出覆寫（"+FailureText.describe(unacknowledged)+"）");
        var previous=abandonWarnings.put(initial.chamberUuid(),new AbandonWarning(key,reason));
        if(previous!=null && previous.key().equals(key)) {
            logger.debug("入場 ARMING 以相同原因再次放棄（WARN 已去重）：chamber={} session={}",initial.chamberUuid(),initial.sessionUuid());
            return;
        }
        logger.warn("入場 ARMING 未能 checked 落盤，已移除未 checked record 並取消 reservation（同一 chamber 同一原因只記一次）：chamber={} session={} 原因={}",
                initial.chamberUuid(),initial.sessionUuid(),reason,failure);
    }
    /**
     * 放棄入場失敗、改走 fail 之後（H3 q4）：fallback RETURNING 已 checked 時由一般返還流程接手。初始 authority 從未 checked 時，立即隔離仍留在
     * current 的未 checked record（同一 tick 內其他寫出也不得承認它），並交給 finishAbandoned：recovery 以 checked 寫出確認移除之後，
     * 才取消 reservation 並移除 runtime。立即隔離分支由 GameTest native_start_cancel_fault_quarantines_unchecked_initial_at_once_windows 覆蓋。
     */
    private void settleUncheckedInitial(SuperpositionSession runtime) {
        var sid=runtime.initial.sessionUuid();
        if(journal.flushedRecords().containsKey(sid)) return;
        try { if(journal.uncheckedSessions().contains(sid)) journal.quarantine(sid); }
        catch(RuntimeException failure) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("初始 ARMING 殘留尚未隔離，交由 recovery tick 處理：session={}",sid,failure);
        }
        abandonPending.putIfAbsent(sid,null);
    }
    /**
     * 初始 authority 從未 checked 的 session：等 recovery 以 checked 寫出確認殘留已移除（current、flushed 都沒有，且 convergencePending 為假），
     * 才取消 reservation 並移除 runtime，chamber 可再使用。確認之前一律保留（fail-closed）。
     */
    private void finishAbandoned() {
        if(abandonPending.isEmpty()) return;
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        for(var sid : List.copyOf(abandonPending.keySet())) {
            var runtime=activeSessions().stream().filter(value -> value.initial.sessionUuid().equals(sid)).findFirst().orElse(null);
            // runtime 已不在，或 fallback RETURNING 後來已 checked：由一般返還流程接手。
            if(runtime==null || journal.flushedRecords().containsKey(sid)) { abandonPending.remove(sid); retiredInitial.remove(sid); continue; }
            if(journal.records().containsKey(sid) || recovery.convergencePending(sid)) continue;
            try {
                cancelInitial(runtime); abandonPending.remove(sid);
                logger.info("初始 ARMING 殘留已 checked 移除，取消 reservation 並釋放 chamber：chamber={} session={}",runtime.initial.chamberUuid(),sid);
            } catch(RuntimeException failure) {
                var cause=FailureText.dedupeKey(failure);
                if(!cause.equals(abandonPending.put(sid,cause))) logger.warn("初始 ARMING 殘留已移除，但 reservation 尚未取消，下一 tick 重試：session={}",sid,failure);
            }
        }
    }
    public void tick(MinecraftServer owner) {
        requireServer(owner);
        if(lastTick==owner.getTicks()) return;
        lastTick=owner.getTicks();
        for (var entry:List.copyOf(sessions.entrySet())) if(entry.getValue() instanceof Provisional p && (!p.valid || owner.getTicks()-p.claimedAt>=200))
            cancelForEvent(owner,entry.getKey(),p);
        // M7 HOME（T5-2）：HOME runtime；legacy 的迴圈只看 SuperpositionSession。
        // T5-3 Step 0（品質 M-10）：HOME 各段各自隔離意外例外（isolateHome）。不隔離時例外會從 END_SERVER_TICK 丟出：本 tick 其後的 legacy、reposition、recovery
        // 與之後註冊的 tick owner 都被跳過，原版的 server 迴圈還會把它當成未預期例外而停服。
        // M7 T5-5：開服接手的 HOME 列排在最前面（同一個 END tick 的 recovery 之前先轉 RETURNING，JOIN 的凍結期內就已是返還中）。
        isolateHome("resumeHomes",() -> resumeHomes(owner));
        // M7 T5-4：選門請求的 SELECT_CHECK 續行排在 tickHomeRuntimes 之前：FULL 當下的重驗看的是 gateway 尚未處理的狀態（例如藥效剛失效），不能依 gateway 已取消才拒絕。
        isolateHome("continueHomeSelects",() -> continueHomeSelects(owner));
        isolateHome("tickHomeRuntimes",() -> tickHomeRuntimes(owner));
        for(var runtime : activeSessions()) {
            if(CorridorPageManager.forServer(owner).operationInProgress(runtime.initial.sessionUuid())) continue;
            var durable=journal.flushedRecords().get(runtime.initial.sessionUuid());
            // spec §13.2：塌縮狀態由塌縮流程負責（F3d 的 CollapseService）；這裡不請求 measured recovery、不 fail，runtime 只跟隨 durable 狀態。
            if(durable!=null && durable.state().collapseState()) { runtime.state=durable.state(); continue; }
            if(durable!=null && durable.state()==SessionState.RETURNING) runtime.state=SessionState.RETURNING;
            if(durable!=null && durable.state()==SessionState.MEASURED) runtime.state=SessionState.MEASURED;
            if(runtime.state==SessionState.MEASURED) {
                try {
                    if(!sourceAuthority(runtime) || !CorridorPageManager.forServer(owner).activeCohortHasBuff(runtime.initial.sessionUuid()))
                        recovery.requestMeasuredRecovery(runtime.initial.sessionUuid());
                } catch(RuntimeException failure) { recovery.requestMeasuredRecovery(runtime.initial.sessionUuid()); }
                continue;
            }
            if(runtime.state==SessionState.SUPERPOSITION) {
                try {
                    if(!sourceAuthority(runtime) || !CorridorPageManager.forServer(owner).activeCohortHasBuff(runtime.initial.sessionUuid()))
                        throw buffLapsed(runtime) ? new CohortBuffLapsed("凍結 cohort 有成員的 QuantumState 已到期或被解除")
                                : new IllegalStateException("活動中的來源身分或完整cohort效果失效");
                } catch(RuntimeException failure) { fail(runtime,failure); continue; }
            }
            if(runtime.state!=SessionState.ARMING) continue;
            try {
                if(!eligible(runtime)) throw buffLapsed(runtime) ? new CohortBuffLapsed("準備期間凍結 cohort 有成員的 QuantumState 已到期或被解除")
                        : new IllegalStateException("準備期間來源身分／cohort／全員資格改變");
                var pages=CorridorPageManager.forServer(owner);
                if(!pages.ready(runtime.prepared)) continue;
                enter(runtime,pages);
            } catch(IOException | RuntimeException failure) { fail(runtime,failure); }
        }
        dev.quantumchamber.persistence.ChunkSaveCheckpoint.savingOff(owner);
        reposition.tick(owner); recovery.tick(owner); finishAbandoned();
        isolateHome("corridorStrayRescue",() -> rescue.tick(owner));
        isolateHome("releaseOrphanedReturns",this::releaseOrphanedReturns);
        isolateHome("finishHomeAbandoned",() -> finishHomeAbandoned(owner));
        isolateHome("completeHomeReturns",() -> completeHomeReturns(owner));
        isolateHome("finishResumedHomes",() -> finishResumedHomes(owner));
        isolateHome("releaseDormantHomeRuntimes",() -> releaseDormantHomeRuntimes(owner));
        isolateHome("boundInvalidHomeEntries",() -> boundInvalidHomeEntries(owner));
        // 只有 DORMANT 的 MEASURED 在保留式清理完成後釋放 runtime 與來源 ticket。COLLAPSING 的清理收尾走 CorridorPageManager 延伸後的同一路徑，
        // runtime 與來源 ticket 保留到塌縮流程的終局或進入 SEALED 才釋放（spec §5：releaseAfterTerminal、releaseOnSealed）。
        for(var record : journal.flushedRecords().values()) if(record.state()==SessionState.MEASURED
                && recovery.measuredRecoveryComplete(record.sessionUuid())) {
            sessions.remove(record.chamberUuid());
            var ticket=tickets.remove(record.sessionUuid());
            if(ticket!=null) ticket.world().getChunkManager().removeTicket(SOURCE_TICKET,ticket.chunk(),2,record.sessionUuid());
        }
    }
    private boolean eligible(SuperpositionSession runtime) {
        if(!sourceAuthority(runtime) || runtime.controller.activationBlocked()
                || !runtime.source.isReceivingRedstonePower(runtime.sourceFrame.controllerPos())) return false;
        var preview=new ChamberActivationService().evaluateReadiness(runtime.source,runtime.controller);
        return preview.accepted() && new HashSet<>(preview.participantUuids()).equals(ids(runtime.initial))
                && runtime.initial.participants().stream().allMatch(person -> {
                    var player=server.getPlayerManager().getPlayer(person.playerUuid());
                    return player!=null && player.getServerWorld()==runtime.source && !player.isSpectator() && !player.hasVehicle()
                            && player.hasStatusEffect(ModEffects.QUANTUM_STATE);
                });
    }
    /** 只核對凍結來源權威，不把供電、enabled、buff或cohort資格當成返還目的身分。 */
    private boolean sourceAuthority(SuperpositionSession runtime) {
        var origin=runtime.initial.origin();
        if(runtime.source.getServer()!=server || server.getWorld(runtime.source.getRegistryKey())!=runtime.source
                || !origin.worldKey().equals(runtime.source.getRegistryKey().getValue())
                || !origin.controllerPos().equals(runtime.sourceFrame.controllerPos()) || origin.facing()!=runtime.sourceFrame.outwardFacing()
                || runtime.controller.isRemoved() || runtime.controller.getWorld()!=runtime.source
                || !origin.controllerPos().equals(runtime.controller.getPos()) || !origin.chamberUuid().equals(runtime.controller.chamberUuid())
                || runtime.controller.instanceKind()!=ChamberInstanceKind.ORIGIN) return false;
        var chunk=runtime.source.getChunkManager().getWorldChunk(origin.controllerPos().getX()>>4,origin.controllerPos().getZ()>>4);
        if(chunk==null || chunk.getBlockEntity(origin.controllerPos())!=runtime.controller) return false;
        var block=chunk.getBlockState(origin.controllerPos());
        if(!block.isOf(dev.quantumchamber.registry.ModBlocks.CHAMBER_CONTROLLER) || !block.equals(runtime.controller.getCachedState())
                || block.get(ChamberControllerBlock.FACING)!=origin.facing()) return false;
        try {
            var state=ChamberRegistryState.get(server); state.requireHealthy();
            return state.registry().findOrigin(origin.worldKey(),origin.role(),runtime.sourceFrame)
                    .filter(record -> record.chamberUuid().equals(origin.chamberUuid()) && !record.destroyed()
                            && record.instanceKind()==ChamberInstanceKind.ORIGIN && record.originWorldKey().equals(origin.worldKey())
                            && record.originDimensionRole()==origin.role() && record.anchorPos().equals(origin.controllerPos())
                            && record.facing()==origin.facing()).isPresent();
        } catch(RuntimeException unreadableAuthority) { return false; }
    }
    /** 重啟只用持久 origin 核對；同程序仍綁定入場時的 Controller 實例。 */
    private boolean sourceAuthority(SessionRecoveryRecord record) {
        var runtime=runtime(record.chamberUuid());
        if(runtime!=null) return runtime.initial.sessionUuid().equals(record.sessionUuid()) && sourceAuthority(runtime);
        var origin=record.origin();
        var source=server.getWorld(RegistryKey.of(RegistryKeys.WORLD,origin.worldKey()));
        if(source==null) return false;
        var chunk=source.getChunkManager().getWorldChunk(origin.controllerPos().getX()>>4,origin.controllerPos().getZ()>>4);
        if(chunk==null || !(chunk.getBlockEntity(origin.controllerPos()) instanceof ChamberControllerBlockEntity controller)
                || controller.isRemoved() || controller.getWorld()!=source || controller.instanceKind()!=ChamberInstanceKind.ORIGIN
                || !origin.chamberUuid().equals(controller.chamberUuid())) return false;
        var block=chunk.getBlockState(origin.controllerPos());
        if(!block.isOf(dev.quantumchamber.registry.ModBlocks.CHAMBER_CONTROLLER) || !block.equals(controller.getCachedState())
                || block.get(ChamberControllerBlock.FACING)!=origin.facing()) return false;
        var registry=ChamberRegistryState.get(server); registry.requireHealthy();
        return registry.registry().findOrigin(origin.worldKey(),origin.role(),new ChamberFrame(origin.controllerPos(),origin.facing()))
                .filter(value -> value.chamberUuid().equals(origin.chamberUuid()) && !value.destroyed()
                        && value.instanceKind()==ChamberInstanceKind.ORIGIN && value.originWorldKey().equals(origin.worldKey())
                        && value.originDimensionRole()==origin.role() && value.anchorPos().equals(origin.controllerPos())
                        && value.facing()==origin.facing()).isPresent();
    }
    private void enter(SuperpositionSession runtime,CorridorPageManager pages) throws IOException {
        var target=server.getWorld(SuperpositionWorld.KEY);
        var entrance=pages.entrance(runtime.initial.sessionUuid());
        var view=runtime.prepared.target().instances().getFirst();
        var poses=new LinkedHashMap<UUID,CorridorPageManager.PhysicalPose>();
        var basis=new CorridorBasis(runtime.sourceFrame.outwardFacing(),runtime.initial.semantics());
        for(var person : runtime.initial.participants()) {
            var local=basis.toCorridorPosition(ChamberSpaceCoordinates.localPosition(runtime.sourceFrame,person.sourcePosition()));
            var logical=new CorridorPageManager.LogicalPose(local.x,local.y,local.z,
                    basis.toCorridorVector(ChamberSpaceCoordinates.localVector(runtime.sourceFrame,person.sourceVelocity())),
                    basis.toCorridorYaw(localYaw(runtime.sourceFrame,person.yaw())),person.pitch());
            var player=server.getPlayerManager().getPlayer(person.playerUuid());
            var pose=SleepingEntry.standing(player,ChamberGeometry.interiorBox(entrance),pages.toPhysical(view.ref(),logical));
            if(player==null || !ChamberOccupantService.contains(ChamberGeometry.interiorBox(entrance),
                    player.getBoundingBox().offset(pose.position().subtract(player.getPos())))) throw new IllegalStateException("入場完整 bbox 超出入口");
            poses.put(person.playerUuid(),pose);
        }
        for(var move : poses.entrySet()) {
            if(!sourceAuthority(runtime)) throw new IllegalStateException("入場移動前來源身分失效");
            runtime.effects.verifyCurrent(server);
            var pose=move.getValue();
            runtime.moveAttempted.add(move.getKey());
            if(!transfers.move(server.getPlayerManager().getPlayer(move.getKey()),target,pose.position(),pose.velocity(),pose.yaw(),pose.pitch()))
                throw new IllegalStateException("部分移動失敗，尚未提交 cohort");
        }
        checkTargets(runtime,target,entrance,poses);
        runtime.effects.verifyCurrent(server);
        for(var person : runtime.initial.participants()) PlayerCheckpointStore.saveAndVerify(server,
                server.getPlayerManager().getPlayer(person.playerUuid()),Optional.empty());
        checkTargets(runtime,target,entrance,poses);
        if(!sourceAuthority(runtime)) throw new IllegalStateException("發布前來源身分失效");
        runtime.effects.verifyCurrent(server);
        var initial=runtime.initial;
        journal.put(initial.withProgress(initial.participants(),initial.spaceLeases(),SessionState.SUPERPOSITION,false));
        journal.flush(server);
        pages.commitInitial(initial.sessionUuid(),ids(initial));
        runtime.state=SessionState.SUPERPOSITION;
        new ChamberPowerCoordinator().refresh(runtime.source,runtime.sourceFrame.controllerPos());
    }
    private void checkTargets(SuperpositionSession runtime,ServerWorld target,ChamberFrame entrance,
            Map<UUID,CorridorPageManager.PhysicalPose> poses) {
        for(var person : runtime.initial.participants()) {
            var player=server.getPlayerManager().getPlayer(person.playerUuid()); var pose=poses.get(person.playerUuid());
            if(player==null || player.getServerWorld()!=target || target.getEntity(person.playerUuid())!=player || player.isSpectator()
                    || player.getPos().squaredDistanceTo(pose.position())>=1e-12
                    || Math.abs(MathHelper.wrapDegrees(player.getYaw()-pose.yaw()))>=1e-4 || Math.abs(player.getPitch()-pose.pitch())>=1e-4
                    || !ChamberOccupantService.contains(ChamberGeometry.interiorBox(entrance),player.getBoundingBox()))
                throw new IllegalStateException("全群 actual world／pose／bbox 尚未確認");
        }
    }
    @Override public boolean returnToOrigin(ServerWorld source,ChamberControllerBlockEntity controller) {
        requireServer(source.getServer());
        // M7 HOME（T5-2，controller C4）：B 的 Controller（PROJECTION）走 HOME 分支；legacy 路徑不變。
        if(controller.instanceKind()==ChamberInstanceKind.PROJECTION) return returnToEntry(source,controller);
        var runtime=runtime(controller.chamberUuid()); var durable=record(controller.chamberUuid());
        var known=tickets.entrySet().stream().filter(entry -> entry.getValue().record().chamberUuid().equals(controller.chamberUuid()))
                .findFirst().orElse(null);
        if(runtime==null && durable==null && known==null) return !globalChamberBusy(source.getServer(),controller.chamberUuid());
        var authority=durable!=null ? durable : runtime!=null ? runtime.initial : known.getValue().record();
        // spec §10.7、§13.2：塌縮狀態一律沒有副作用、回 false。斷電、停用與結構失效的後果由塌縮流程依即時訊號處理
        // （RESOLVE 不受影響、PREPARE 退回 WAITING、PASSAGE_READY 結束、SEALED 保留）。
        if(authority.state().collapseState()) return false;
        if(CorridorPageManager.forServer(server).operationInProgress(authority.sessionUuid())) return false;
        if(authority.state()==SessionState.MEASURED) {
            recovery.requestMeasuredRecovery(authority.sessionUuid());
            // 清完幾何仍未消耗 selection；LOW 不可解除 Chamber 的 durable 阻擋。
            return false;
        }
        if(!sourceAuthority(authority) || server.getWorld(source.getRegistryKey())!=source
                || source.getBlockEntity(authority.origin().controllerPos())!=controller) return false;
        if(recovery.returnComplete(authority.sessionUuid())) {
            sessions.remove(authority.chamberUuid());
            var ticket=tickets.remove(authority.sessionUuid());
            if(ticket!=null) ticket.world().getChunkManager().removeTicket(SOURCE_TICKET,ticket.chunk(),2,authority.sessionUuid());
            CorridorPageManager.forServer(server).acknowledgeRelease(authority.sessionUuid());
            return true;
        }
        if(durable!=null) {
            if(!durable.origin().worldKey().equals(source.getRegistryKey().getValue())
                    || !durable.origin().controllerPos().equals(controller.getPos()) || controller.instanceKind()!=ChamberInstanceKind.ORIGIN)
                return false;
            returning(durable);
        }
        if(runtime!=null) runtime.state=SessionState.RETURNING;
        return false;
    }
    /** 入場失敗的回復：移回入場前的原位；原位這時不安全（例如 ARMING 期間被倒了岩漿）就和返還一樣挑落點（1.3.3 S12）。 */
    private boolean rollback(ServerPlayerEntity player,ServerWorld world,ChamberFrame frame,UUID sid,
            List<SessionRecoveryRecord.Participant> people,SessionRecoveryRecord.Participant person) {
        var sources=new LinkedHashMap<UUID,Vec3d>();
        people.forEach(value -> sources.put(value.playerUuid(),value.sourcePosition()));
        var position=recovery.landings().rollback(sid,world,frame,sources,person.playerUuid());
        return transfers.move(player,world,position,position.equals(person.sourcePosition()) ? person.sourceVelocity() : Vec3d.ZERO,person.yaw(),person.pitch());
    }
    private void fail(SuperpositionSession runtime,Exception failure) {
        var durable=journal.flushedRecords().get(runtime.initial.sessionUuid());
        var authority=durable==null ? runtime.initial : durable;
        boolean restore=authority.restoreEntryEffectOnReturn();
        // 效果政策不是提交旗標；新模式從 ARMING 起即 KEEP_CURRENT，仍須 rollback 未提交的 pose。
        boolean rollback=durable==null || durable.state()==SessionState.ARMING;
        runtime.state=SessionState.RETURNING;
        if(rollback && sourceAuthority(runtime)) {
            var corridor=server.getWorld(SuperpositionWorld.KEY);
            for(var person : runtime.initial.participants()) {
                var player=server.getPlayerManager().getPlayer(person.playerUuid());
                // 只拉回本 session 確實嘗試移動過、或目前真的在固定走廊世界的參與者；從未進走廊的在線成員保持原地。
                if(player!=null && !runtime.moveAttempted.contains(person.playerUuid()) && player.getServerWorld()!=corridor) continue;
                if(player!=null && (!rollback(player,runtime.source,runtime.sourceFrame,runtime.initial.sessionUuid(),runtime.initial.participants(),person)
                        || !ChamberOccupantService.contains(ChamberGeometry.interiorBox(runtime.sourceFrame),player.getBoundingBox())))
                    failure.addSuppressed(new IllegalStateException("rollback pose 尚未確認："+person.playerUuid()));
            }
            if(restore && !runtime.effects.restore(server)) failure.addSuppressed(new IllegalStateException("rollback effects 尚未確認"));
        } else if(rollback) {
            failure.addSuppressed(new IllegalStateException("來源權威已失效，禁止向保存pose移動或覆寫目前效果；保留pending"));
        }
        try { returning(durable==null ? runtime.initial : durable); sourceTicket(runtime.initial); }
        catch(RuntimeException persistence) { failure.addSuppressed(persistence); }
        var logger=org.slf4j.LoggerFactory.getLogger("quantumchamber");
        // Buff 自然到期或喝牛奶是規則內的整組返還，不附 stack；rollback／落盤等任何附帶失敗仍視為故障記 WARN＋stack。
        if(failure instanceof CohortBuffLapsed && failure.getSuppressed().length==0)
            logger.info("凍結 cohort 的 QuantumState 已失效，依規則整組安全返還（正常結束，非故障）：session={}，效果恢復決策={}，原因={}",
                    runtime.initial.sessionUuid(),restore,failure.getMessage());
        else logger.warn("入場交易保留 RETURNING，效果恢復決策={}，session={}",restore,runtime.initial.sessionUuid(),failure);
    }
    /** 來源權威仍有效，且至少一位在線、存活的凍結參與者已沒有 QuantumState（自然到期或被牛奶解除）。 */
    private boolean buffLapsed(SuperpositionSession runtime) {
        return sourceAuthority(runtime) && runtime.initial.participants().stream().anyMatch(person -> {
            var player=server.getPlayerManager().getPlayer(person.playerUuid());
            return player!=null && !player.isRemoved() && player.isAlive() && !player.hasStatusEffect(ModEffects.QUANTUM_STATE);
        });
    }
    /** 規則內的整組返還原因（Buff 到期／喝牛奶）；只用來分流 log 等級，返還流程與其他失敗完全相同。 */
    private static final class CohortBuffLapsed extends IllegalStateException {
        CohortBuffLapsed(String message) { super(message); }
    }
    private void returning(SessionRecoveryRecord record) {
        if(record.state()==SessionState.MEASURED) { recovery.requestMeasuredRecovery(record.sessionUuid()); return; }
        // 塌縮狀態不轉 RETURNING（spec §13.2）；呼叫端（attach、returnToOrigin）已先排除，這裡再防守一次。
        if(record.state().collapseState()) return;
        if(!journal.recoveryWritesSafe()) throw new IllegalStateException("未 checked authority 尚未確認，不可經返還落盤");
        if(record.state()==SessionState.RETURNING && record.equals(journal.records().get(record.sessionUuid()))) return;
        var pages=CorridorPageManager.forServer(server);
        pages.exclusiveOperation(record.sessionUuid(),() -> {
            journal.put(record.withProgress(record.participants(),pages.heldLeases(record),SessionState.RETURNING,record.restoreEntryEffectOnReturn()));
            journal.flush(server); return null;
        });
    }
    /**
     * spec §5「終局」：checked 終局讀回確認之後，移除該 session 的 runtime（{@code sessions}）與來源 ticket（{@code tickets}）。不移除的話，
     * {@link #presence} 會因殘留的 runtime 回 UNKNOWN，{@link #returnToOrigin} 也會從殘留的 ticket 取得塌縮 authority，原艙一直停在 RETURNING、
     * 不能開新 session。前提：journal 的 current 與 flushed 都已沒有該 session；不符就丟例外，不釋放仍在進行的塌縮。冪等。
     */
    public void releaseAfterTerminal(MinecraftServer owner,UUID sessionUuid) {
        requireServer(owner);
        if(journal.records().containsKey(sessionUuid) || journal.flushedRecords().containsKey(sessionUuid))
            throw new IllegalStateException("runtime 與來源 ticket 只能在 checked 終局之後釋放：session="+sessionUuid);
        releaseRuntimeAndTicket(sessionUuid);
    }
    /**
     * spec §5：執行期間進入 SEALED 時立即釋放來源 ticket，避免永久原因的 SEALED 讓來源 chunk 一直被載入；runtime 一併移除（SEALED 的
     * presence 只依 record 推導，SEALED→COLLAPSING 重試也不需要 runtime）。重試提交之後以 {@link #acquireCollapseTicket} 再取得。
     * 前提：該 session 的 collapse view 是 SEALED（含 roll-forward 尚未確認的 SEALED）；不符就丟例外。冪等。
     */
    public void releaseOnSealed(MinecraftServer owner,UUID sessionUuid) {
        requireServer(owner);
        var view=journal.collapseView(sessionUuid).orElse(null);
        if(view==null || view.state()!=SessionState.SEALED)
            throw new IllegalStateException("只有 SEALED 的 session 可以在進入時釋放來源 ticket：session="+sessionUuid);
        releaseRuntimeAndTicket(sessionUuid);
    }
    /**
     * 提交 COLLAPSING 之後取得來源 ticket（返還需要，spec §5）。live 塌縮的 runtime 在入場時已取得，這裡不重複；DORMANT 續行與同一個
     * server instance 內的 SEALED→COLLAPSING 重試沒有 ticket，必須在這裡取得（attach 只為開服當下就是 COLLAPSING 的 record 取得）。
     * 前提：flushed 恰是這筆 COLLAPSING record；不符就丟例外。冪等。
     */
    public void acquireCollapseTicket(MinecraftServer owner,SessionRecoveryRecord record) {
        requireServer(owner);
        var durable=journal.flushedRecords().get(record.sessionUuid());
        if(durable==null || durable.state()!=SessionState.COLLAPSING || !durable.equals(record))
            throw new IllegalStateException("只有已 checked 的 COLLAPSING 可以取得來源 ticket：session="+record.sessionUuid());
        sourceTicket(record);
    }
    /**
     * M7 T6（T6 設計稿 2.6）：HomePassage 提交 COLLAPSING（DORMANT 續行、live 的選門之後；T6-6 起另有 SEALED(AUTHORITY_UNREADABLE) 的重試）之後，要求本 manager 持有這一列的
     * Entry=B 來源票。owner 不換：這座艙已有同一個 SID 的 owner（live 的 {@link HomeRuntime} 或開服接手的 {@link HomeResume}）時沿用；沒有時登記 {@code HomeResume(convert=false)}，
     * 之後的取票與收尾都走 {@link #resumeHomes}／{@link #finishResumedHomes}。exact live B 已存在就立刻取票（依 SID 冪等：已持有的票原地沿用、不先釋放再取，spec §7 :203）；
     * 不在時由 {@link #resumeHomes} 在 B 出現時取。前提：flushed 恰是這筆 COLLAPSING 列、這座艙沒有其他 SID 的 owner；不符就丟例外，不改任何狀態。
     */
    public void adoptHomeSource(MinecraftServer owner,HomeSessionRecord row) {
        requireServer(owner);
        var sid=row.sessionUuid();
        if(row.state()!=SessionState.COLLAPSING || !row.equals(journal.allFlushedSessions().get(sid)))
            throw new IllegalStateException("只有已 checked 的 HOME COLLAPSING 可以登記 B 來源票 owner：session="+sid);
        var existing=sessions.get(row.chamberUuid());
        if(existing!=null && !ownerSid(existing).equals(sid))
            throw new IllegalStateException("這座艙已有其他 session 的 owner，不登記 B 來源票：chamber="+row.chamberUuid()+" session="+sid);
        if(existing==null) sessions.put(row.chamberUuid(),new HomeResume(sid,row.chamberUuid(),row.entryEndpoint(),false));
        if(homeTickets.containsKey(sid)) return;
        var entry=exactEntry(row.entryEndpoint());
        if(entry!=null) homeSourceTicket(sid,entry,row.entryEndpoint().controllerPos());
    }
    /**
     * 1.3.3 S10：原艙已不可用（控制器或登記不在）的旅程收尾之後，沒有控制器會來協調、消費走廊的完成收據（平常由 {@link #returnToOrigin} 做）。
     * 紀錄已從 journal 消失、走廊已釋放、來源艙核對不過時，在這裡放掉 runtime、來源票與收據，否則來源區塊一直被載入、收據占滿走廊的收尾追蹤。
     */
    private void releaseOrphanedReturns() {
        var pages=CorridorPageManager.forServer(server);
        for(var entry : List.copyOf(tickets.entrySet())) {
            var sid=entry.getKey();
            if(journal.records().containsKey(sid) || journal.flushedRecords().containsKey(sid) || !pages.releaseComplete(sid)
                    || sourceAuthority(entry.getValue().record())) continue;
            releaseRuntimeAndTicket(sid); pages.acknowledgeRelease(sid);
            org.slf4j.LoggerFactory.getLogger("quantumchamber").info("原艙已不可用的旅程已收尾，釋放來源票與走廊的完成收據：session={}",sid);
        }
    }
    private void releaseRuntimeAndTicket(UUID sessionUuid) {
        sessions.values().removeIf(value -> value instanceof SuperpositionSession runtime && runtime.initial.sessionUuid().equals(sessionUuid));
        var ticket=tickets.remove(sessionUuid);
        if(ticket!=null) ticket.world().getChunkManager().removeTicket(SOURCE_TICKET,ticket.chunk(),2,sessionUuid);
    }
    private SessionRecoveryRecord record(UUID chamber) {
        return journal.flushedRecords().values().stream().filter(record -> record.chamberUuid().equals(chamber)).findFirst().orElse(null);
    }
    private void sourceTicket(SessionRecoveryRecord record) {
        if(tickets.containsKey(record.sessionUuid())) return;
        var source=server.getWorld(RegistryKey.of(RegistryKeys.WORLD,record.origin().worldKey()));
        if(source==null) throw new IllegalStateException("來源 world 不存在，不猜 spawn");
        var chunk=new ChunkPos(record.origin().controllerPos());
        source.getChunkManager().addTicket(SOURCE_TICKET,chunk,2,record.sessionUuid());
        tickets.put(record.sessionUuid(),new SourceTicket(source,chunk,record));
    }
    private void cancelForEvent(MinecraftServer owner,UUID chamber,Provisional token) {
        try { cancelProvisional(owner,chamber,token.sid); }
        catch(RuntimeException failure) {
            // root ticket owner 保留原生 refs，該 SID 下次再試；不得中斷其他暫占。
            if (!token.warned) {
                token.warned=true;
                org.slf4j.LoggerFactory.getLogger("quantumchamber").warn("暫占取消待重試：SID={}",token.sid,failure);
            }
        }
    }
    private void cancelAllProvisional(MinecraftServer owner) {
        if (owner!=server) return;
        for (var entry:List.copyOf(sessions.entrySet())) if(entry.getValue() instanceof Provisional p)
            cancelForEvent(owner,entry.getKey(),p);
    }
    private void stopping(MinecraftServer owner) {
        // 前置 authority attach 失敗時仍會收到 STOPPING；此時沒有本 manager 的資源。
        if(server==null) return;
        if(owner!=server || !owner.isOnThread()) throw new IllegalStateException("session cleanup 必須在同一 server thread");
        // 釋放已持有的來源票不讀寫 journal，不能由不健康或部分初始化的 journal 中斷關閉。
        for(var entry : tickets.entrySet()) entry.getValue().world().getChunkManager()
                .removeTicket(SOURCE_TICKET,entry.getValue().chunk(),2,entry.getKey());
        tickets.clear();
        for(var entry : homeTickets.entrySet()) entry.getValue().world().getChunkManager()
                .removeTicket(SOURCE_TICKET,entry.getValue().chunk(),2,entry.getKey());
        homeTickets.clear();
    }
    private void detach(MinecraftServer owner) {
        if(server!=owner) return;
        if(!owner.isOnThread()) throw new IllegalStateException("session detach 必須在同一 server thread");
        if(recovery!=null) recovery.detach(owner);
        recovery=null; reposition=null; rescue=null; sessions.clear(); tickets.clear(); journal=null; server=null; lastTick=Integer.MIN_VALUE; checkpointWarning=null;
        abandonWarnings.clear(); abandonPending.clear(); retiredInitial.clear();
        homeTickets.clear(); homeAbandons.clear(); homeReturnRetries.clear(); homeWarnings.clear(); homeTickFailures.clear();
        homeEntryInvalid.clear(); homeEntryInvalidReported.clear();
        homeStartRefusals.clear(); doorNoticeFailure=null;
    }
    private void requireServer(MinecraftServer owner) {
        if(owner!=server || server==null || !owner.isOnThread()) throw new IllegalStateException("session 必須在 attached server thread");
        journal.requireHealthy();
    }
    private static Set<UUID> ids(SessionRecoveryRecord record) {
        return record.participants().stream().map(SessionRecoveryRecord.Participant::playerUuid).collect(java.util.stream.Collectors.toSet());
    }
    private static float localYaw(ChamberFrame frame,float yaw) {
        double angle=Math.toRadians(yaw);
        var direction=ChamberSpaceCoordinates.localVector(frame,new Vec3d(-Math.sin(angle),0,Math.cos(angle)));
        return (float)Math.toDegrees(Math.atan2(-direction.x,direction.z));
    }
    private record SourceTicket(ServerWorld world,ChunkPos chunk,SessionRecoveryRecord record) {}
}
