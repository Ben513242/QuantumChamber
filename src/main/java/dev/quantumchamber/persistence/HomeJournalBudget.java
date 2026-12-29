package dev.quantumchamber.persistence;

import java.io.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.util.math.BlockBox;
import dev.quantumchamber.candidate.*;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.corridor.HomeDoorLayout;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.GenerationSettingsSnapshot;
import dev.quantumchamber.universe.OverworldPreset;
import static dev.quantumchamber.persistence.HomeSessionRecord.*;
import static dev.quantumchamber.superposition.SessionState.*;

/**
 * 量測整檔與每個 SID 的可達峰值，都以原生 NBT 計量為準。M7 列與 M8 列各自列舉還走得到的形狀（M8 spec 7.6）；候選的追加不預留（D-13），
 * 容量不足時以 {@link CapacityExceeded} 拒絕那一批。成長計算只能丟 {@link CapacityExceeded}：其他例外會讓同一份 journal 的所有列都寫不出。
 */
public final class HomeJournalBudget {
    private HomeJournalBudget() {}
    /** 僅由已知大小上限觸發；嚴格內容、深度與 IO 問題一律交原本錯誤路徑。 */
    public static final class CapacityExceeded extends IllegalArgumentException {
        private CapacityExceeded(String message) { super(message); }
    }
    private static long measure(NbtCompound encoded) {
        try {
            var bytes=new ByteArrayOutputStream(); NbtIo.writeCompressed(encoded,bytes);
            var tracker=new NbtSizeTracker(SessionJournalStore.SCHEMA_FIVE_BUDGET,512) {
                @Override public void add(long bytes) {
                    try { super.add(bytes); }
                    catch(NbtSizeValidationException size) { throw new CapacityExceeded("HOME NBT 配置量超過 16 MiB"); }
                }
            };
            NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()),tracker);
            return tracker.getAllocatedBytes();
        } catch(IOException failure) { throw new UncheckedIOException(failure); }
    }
    public static void requireReserved(NbtCompound wrapped) {
        long total=measure(wrapped);
        for(var raw:JournalNbt.compounds(JournalNbt.compound(wrapped,"data"),"Records",6)) {
            var n=(NbtCompound)raw;
            if(!n.contains("RecordVersion")) continue;
            var reserve=reserve(HomeJournalCodec.decode(n),n);
            total=Math.addExact(total,reserve.growth());
            if(total>SessionJournalStore.SCHEMA_FIVE_BUDGET) throw new CapacityExceeded("HOME 熱 journal 完成預留不足");
            if(reserve.receipt()>SessionJournalStore.SCHEMA_FIVE_BUDGET) throw new CapacityExceeded("HOME 單 SID 最壞收據超限");
        }
    }
    static long remaining(HomeSessionRecord row) { return reserve(row,HomeJournalCodec.encode(row)).growth(); }

    /** 一列的成長計算：{@code input} 是實際拿來計算的代理列，{@code growth} 是熱列還需要的最大成長，{@code receipt} 是最壞的單 SID 收據（走不到結案時是 0）。 */
    record Reserve(HomeSessionRecord input,long growth,long receipt) {}
    /**
     * 輸入是代理列，不是整列：除了找最大的一筆，工作量與 ledger 的筆數無關（M8 spec D-24）。{@code encoded} 是 {@code row} 的編碼，
     * 來源快照與各筆候選的大小都取自它，不重新編碼整列。
     */
    static Reserve reserve(HomeSessionRecord row,NbtCompound encoded) {
        var input=proxy(row,encoded); var proxy=HomeJournalCodec.encode(input);
        long base=measure(proxy),hot=0,closed=0;
        // 形狀都不帶來源快照，只有數十 KB，不必壓縮再讀回：getSizeInBytes 和有界 tracker 的算法相同（M7ExploreBudgetTest 對列舉到的每個形狀核對）。
        for(var shape:shapes(input)) {
            hot=Math.max(hot,HomeJournalCodec.encode(shape).getSizeInBytes());
            if(shape.home().closeIntent() instanceof Close) closed=Math.max(closed,HomeReceiptStore.wrapper(shape).getSizeInBytes());
        }
        // 收據在選定之後才產生，那時 ledger 至多一筆，所以由代理列的形狀算，再加上固定來源快照的差額（只計一次）。差額只量 Participants：
        // 空 ledger 的代理列比實際列大，整列一起量會先碰到 measure 自己的 16 MiB 上限，擋下已經預留的寫入。
        long receipt=closed==0 ? 0 : measure(participants(encoded))-measure(participants(proxy))+closed;
        return new Reserve(input,hot-base,receipt);
    }
    private static NbtCompound participants(NbtCompound row) { var n=new NbtCompound(); n.put("Participants",row.get("Participants")); return n; }
    /**
     * 去掉來源快照，租約只留筆數（見 {@link #leases}）；未選定的 M8 列另把 ledger 換成編碼最大的一筆，空的時候換成合法最壞形狀的 NEW。其他欄位都不變。
     * <p>要守住的不變量：除了候選追加，每一條單步邊的「用量＋成長」與最壞收據都不變大，所以寫得進的列，之後每一步也都寫得進。M8 旅程到選 HOME 為止由
     * {@code M7ExploreBudgetTest} 逐邊核對；選 HOME 之後的 M7 列由同一個類別的固定數值與 {@code M7HomeJournalTest} 的峰值守住。
     * <ul>
     * <li>ledger 只會在選擇邊縮成一筆或整個移除，所以選定之後的成長只和被選中的那一筆有關。</li>
     * <li>取編碼最大的一筆就夠：由小到大是 SOURCE、EXISTING、NEW，而 SOURCE 不開通道、不結案，之後的形狀也比另外兩種少。增加候選種類或欄位時要重新確認。</li>
     * <li>空 ledger 的列只能換頁、取消或選 HOME。一般門的最大形狀去掉那一筆 NEW 之後，仍大於最大的 HOME 形狀，所以也夠。</li>
     * <li>租約只留筆數，前提是每一筆租約的用量固定。租約若加上長度會變的欄位，這裡要跟著改。</li>
     * </ul>
     */
    private static HomeSessionRecord proxy(HomeSessionRecord r,NbtCompound encoded) {
        var people=r.participants().stream().map(p -> new SessionRecoveryRecord.Participant(p.playerUuid(),
                p.sourcePosition(),p.sourceVelocity(),p.yaw(),p.pitch(),new NbtCompound(),p.returned())).toList();
        var explore=r.selected() ? r.explore() : r.explore().map(e -> e.withLedger(List.of(largest(r.sessionUuid(),e,encoded))));
        return row(r,people,leases(r.spaceLeases().size()),r.state(),r.home(),explore);
    }
    /**
     * {@code count} 格排得很緊的合法租約。用量只和筆數有關，和座標無關；列的建構子會重播租約的 ticket 覆蓋，64 格分散的租約每建構一次要數毫秒到二十多毫秒，
     * 排緊之後約 1 毫秒。
     */
    private static List<SessionRecoveryRecord.SpaceLease> leases(int count) {
        var result=new ArrayList<SessionRecoveryRecord.SpaceLease>();
        for(int i=0;i<count;i++) {
            int x=i%8*8,y=i/8*8; result.add(new SessionRecoveryRecord.SpaceLease(i,new BlockBox(x,y,0,x+6,y+6,6)));
        }
        return List.copyOf(result);
    }
    /** {@code encoded} 的 CandidateLedger 與 {@code ledger} 逐筆對應、次序相同（codec 核對過 canonical 順序）。 */
    private static CandidateLedgerEntry largest(UUID sid,HomeSessionRecord.Explore explore,NbtCompound encoded) {
        var raw=encoded.getCompound("Explore").getList("CandidateLedger",NbtElement.COMPOUND_TYPE); int best=-1,size=0;
        for(int i=0;i<raw.size();i++) {
            int bytes=raw.getCompound(i).getSizeInBytes();
            if(bytes>size) { best=i; size=bytes; }
        }
        return best<0 ? worst(sid,explore.candidateContext().policyVersion()) : explore.candidateLedger().get(best);
    }
    /** 編碼最大的合法候選：profile 名稱最長的 toggle，來源是名稱最長的巨大生態域（policy 3 只有普通與巨大化）、目標是巨大化。只供計量，不會寫出。 */
    private static CandidateLedgerEntry worst(UUID sid,int policyVersion) {
        // 候選要和這一列凍結的 policy 相同，否則代理列不合法、整份紀錄寫不出去：升級當下還在路上的旅程用舊的 policy。每一版選出 toggle 的 material 不同，所以用找的（都在前幾個）。
        byte[] material=new byte[32];
        while(!NewUniverseIntent.selectedProfileId(policyVersion,new CandidateBytes(material)).equals(NewUniverseIntent.TOGGLE_AMPLIFIED_PROFILE_ID)) material[0]++;
        var zero=new CandidateBytes(new byte[32]);
        return new CandidateLedgerEntry(new DoorKey(sid,0,DoorKey.DoorWallSide.NEGATIVE_LATERAL),new QuantumCandidate.New(new CandidateId(zero),
                new NewUniverseIntent(zero,new CandidateBytes(material),policyVersion,NewUniverseIntent.TOGGLE_AMPLIFIED_PROFILE_ID,1,0,
                        settings(policyVersion==3 ? OverworldPreset.NORMAL : OverworldPreset.LARGE_BIOMES),settings(OverworldPreset.AMPLIFIED),0)));
    }
    private static GenerationSettingsSnapshot settings(OverworldPreset preset) {
        var parameters=new NbtCompound(); parameters.putString("OverworldPreset",preset.id()); parameters.putByte("GenerateStructures",(byte)0);
        var n=new NbtCompound(); n.putInt("SnapshotVersion",1); n.putString("ProviderId",preset.providerId()); n.putInt("ProviderVersion",1);
        n.put("Parameters",parameters); n.putByteArray("OutputFingerprint",new byte[32]);
        return GenerationSettingsSnapshot.fromNbt(n);
    }

    /**
     * 代理列 {@code r} 自己，以及它之後還走得到的最大形狀。每個形狀都經 {@link HomeSessionRecord} 的建構子：拼出不合法的形狀會丟 {@link IllegalArgumentException}，
     * 整份 journal 因此寫不出，所以每一種列都要有測試走過。
     */
    static List<HomeSessionRecord> shapes(HomeSessionRecord r) {
        var result=new ArrayList<>(List.of(r));
        // 永久封存不再成長。一般門列的可重試與重啟限定封存還能回到 COLLAPSING 走完全程，所以照樣預留（M8 spec 5.6）。
        if(r.home().closeIntent() instanceof Close || r.state()==RETURNING || r.sealIsPermanent()) return result;
        var leases=r.selected() ? r.spaceLeases() : leases(64);
        var returned=r.participants().stream().map(p -> new SessionRecoveryRecord.Participant(p.playerUuid(),p.sourcePosition(),
                p.sourceVelocity(),p.yaw(),p.pitch(),p.quantumStateSnapshot(),true)).toList();
        // 未選定的 M8 列兩種門都還能選；選了 HOME 就是 M7 列（M8 spec D-2）。
        if(r.explore().isEmpty() || !r.selected()) homeShapes(result,r,leases,returned);
        if(r.explore().isPresent()) generalShapes(result,r,r.explore().get(),leases,returned);
        return result;
    }
    /** M7 列：選定 HOME 之後的全部峰值。 */
    private static void homeShapes(List<HomeSessionRecord> result,HomeSessionRecord r,List<SessionRecoveryRecord.SpaceLease> leases,List<SessionRecoveryRecord.Participant> returned) {
        var cohort=cohort(r);
        var selection=new Selected(HomeDoorLayout.key(r.sessionUuid()),cohort.getFirst(),0);
        var root=RootReason.ROOT_INVALID_STRUCTURE;
        // 持租約時，停止原因與 COLLAPSING 狀態字串都可能同時增長（包含固定 32 格）。
        if(holding(r)) {
            var held=new Home(selection,0,-1,-1,List.of(),List.of(),Optional.of(root),0,new None(),Optional.empty());
            result.add(row(r,r.participants(),leases,COLLAPSING,held,Optional.empty()));
        }
        // 清租約後的上界按合法形狀取最大值，不能將 TRR 與全員 Crossed 拼在同一列。PREPARE_TIMEOUT 只在 COLLAPSING 合法，另列在迴圈之後。
        for(var reason:CloseReason.values()) {
            if(reason==CloseReason.PREPARE_TIMEOUT) continue;
            boolean stopped=rootReason(reason);
            var stop=stopped ? Optional.of(RootReason.valueOf(reason.name())) : Optional.<RootReason>empty();
            var close=close(r,reason);
            var h=new Home(selection,0,0,1200,cohort,List.of(),stop,stopped?0:-1,close,Optional.empty());
            result.add(row(r,returned,List.of(),PASSAGE_READY,h,Optional.empty()));
            if(stopped || reason==CloseReason.RESTART_CLOSED) result.add(row(r,returned,List.of(),SEALED,
                    new Home(selection,0,0,1200,cohort,List.of(),stop,stopped?0:-1,close,Optional.of(Seal.AUTHORITY_UNREADABLE)),Optional.empty()));
        }
        // 1.3.3 S19：回家旅程等待到期的取消：全員返還、lease 空、COLLAPSING、timing −1、Crossed 空、沒有 StopReason。比通道開了之後的結案形狀小，不改變峰值；
        // 仍列進來，讓這個形狀也經建構子驗證、也算進收據的上界。
        result.add(row(r,returned,List.of(),COLLAPSING,new Home(selection,0,-1,-1,List.of(),List.of(),Optional.empty(),-1,close(r,CloseReason.PREPARE_TIMEOUT),Optional.empty()),
                Optional.empty()));
        for(var seal:Seal.values()) {
            boolean trr=seal==Seal.TRANSFER_RECOVERY_REQUIRED;
            var crossed=trr?cohort.subList(0,cohort.size()-1):cohort;
            var recovery=trr?List.of(cohort.getLast()):List.<UUID>of();
            var stop=seal==Seal.AUTHORITY_UNREADABLE ? Optional.of(root) : Optional.<RootReason>empty();
            result.add(row(r,returned,List.of(),SEALED,new Home(selection,0,0,1200,crossed,recovery,stop,stop.isPresent()?0:-1,new None(),Optional.of(seal)),Optional.empty()));
        }
    }
    /**
     * 一般門列：選定代理列唯一的那一筆之後的全部峰值。比 M7 列多 Explore 的選擇、目的地與封存原因；沒有原艙停止，結案原因只有 M8 spec 5.5 的子集，
     * 加上 UNIVERSE 列準備中的逾時取消（M9 spec 7.2、D-5）。
     */
    private static void generalShapes(List<HomeSessionRecord> result,HomeSessionRecord r,Explore explore,List<SessionRecoveryRecord.SpaceLease> leases,
            List<SessionRecoveryRecord.Participant> returned) {
        var cohort=cohort(r);
        var entry=explore.candidateLedger().getFirst(); var target=Destination.of(entry.candidate());
        var chosen=explore.withSelection(new CandidateSelection.Selected(entry.doorKey(),entry.candidate().candidateId(),cohort.getFirst(),0,1))
                .withDestination(target).withSealedReason(Optional.empty());
        var committed=general(-1,-1,List.of(),List.of(),new None());
        if(holding(r)) result.add(row(r,r.participants(),leases,COLLAPSING,committed,Optional.of(chosen)));
        if(target instanceof Destination.Source) {
            // 不開通道、不結案（M8 spec 5.2）；清租約之後只剩封存會再變大。
            for(var seal:SOURCE_SEALS) result.add(row(r,returned,List.of(),SEALED,committed,Optional.of(chosen.withSealedReason(Optional.of(seal)))));
            return;
        }
        for(var reason:CloseReason.values()) {
            if(rootReason(reason) || reason==CloseReason.PREPARE_TIMEOUT) continue;
            var h=general(0,1200,cohort,List.of(),close(r,reason));
            result.add(row(r,returned,List.of(),PASSAGE_READY,h,Optional.of(chosen)));
            if(reason==CloseReason.RESTART_CLOSED) result.add(row(r,returned,List.of(),SEALED,h,
                    Optional.of(chosen.withSealedReason(Optional.of(ExploreSeal.AUTHORITY_UNREADABLE)))));
        }
        // 準備中的逾時取消：全員返還、lease 空、COLLAPSING、timing −1、Crossed 空。比通道開了之後參與者關門的形狀小，不改變峰值。
        result.add(row(r,returned,List.of(),COLLAPSING,general(-1,-1,List.of(),List.of(),close(r,CloseReason.PREPARE_TIMEOUT)),Optional.of(chosen)));
        for(var seal:ExploreSeal.values()) {
            boolean trr=seal==ExploreSeal.TRANSFER_RECOVERY_REQUIRED;
            var h=general(0,1200,trr?cohort.subList(0,cohort.size()-1):cohort,trr?List.of(cohort.getLast()):List.of(),new None());
            result.add(row(r,returned,List.of(),SEALED,h,Optional.of(chosen.withSealedReason(Optional.of(seal)))));
        }
    }
    private static Home general(long opened,long expires,List<UUID> crossed,List<UUID> recovery,CloseIntent close) {
        return new Home(new Unselected(),0,opened,expires,crossed,recovery,Optional.empty(),-1,close,Optional.empty());
    }
    private static Close close(HomeSessionRecord r,CloseReason reason) {
        var ev=switch(reason) {
            case ALL_CROSSED -> new AllCrossed();
            case EXPIRED -> new Expired(1200);
            case ENTRY_STOPPED -> new EntryStopped(Signal.DISABLED,0);
            case PARTICIPANT_CLOSED -> new ParticipantClosed(cohort(r).getFirst(),Phase.PASSAGE,0);
            case RESTART_CLOSED -> new RestartClosed(r.sessionUuid(),0);
            case PREPARE_TIMEOUT -> new PrepareTimedOut(0);
            default -> new RootStop(RootReason.valueOf(reason.name()),0);
        };
        return new Close(reason,1200,reason==CloseReason.PARTICIPANT_CLOSED ? DoorGoal.CLOSE_IF_CLEAR_ELSE_OPEN : DoorGoal.OPEN,ev);
    }
    private static boolean rootReason(CloseReason reason) { return reason.name().startsWith("ROOT_"); }
    private static boolean holding(HomeSessionRecord r) { return r.state()==ARMING || r.state()==SUPERPOSITION || r.state()==MEASURED || r.state()==COLLAPSING; }
    private static List<UUID> cohort(HomeSessionRecord r) { return r.participants().stream().map(SessionRecoveryRecord.Participant::playerUuid).toList(); }
    private static HomeSessionRecord row(HomeSessionRecord r,List<SessionRecoveryRecord.Participant> people,
            List<SessionRecoveryRecord.SpaceLease> leases,SessionState state,Home h,Optional<Explore> explore) {
        return new HomeSessionRecord(r.sessionUuid(),r.chamberUuid(),r.rootAnchor(),r.entryEndpoint(),people,leases,state,h,explore);
    }
}
