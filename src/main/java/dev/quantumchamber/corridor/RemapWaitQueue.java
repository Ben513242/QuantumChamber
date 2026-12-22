package dev.quantumchamber.corridor;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * 1.4.0 W1：換頁配不到走廊空間的隊伍的等待序。只在記憶體、只在 server thread 使用，不落盤。重開伺服器之後是空的：還沒選門的旅程重開後照既有規則返還，不會接著等。
 * <p>用法（{@code CorridorRepositionService.tick}）：每個 tick 先 {@link #beginTick}，再照 {@link #order} 的順序處理等待中的隊、之後才是其他隊；一隊要配新空間之前問
 * {@link #mayAttempt}，被 {@link CorridorSpaceFull} 拒絕時呼叫 {@link #refused}，換頁配到、走回原頁、改因別的原因暫停或那一趟不再可以換頁時呼叫 {@link #leave}。
 * <p>規則：
 * <ul>
 * <li>先到先試：有隊伍在等的時候，所有隊的換頁都改成每 {@value #RETRY_TICKS} ticks 一輪，同一輪裡照先後順序各試一次；新來的排到隊尾，不能插隊。沒有人在等時，新的請求當下就試。</li>
 * <li>擋住後面：一隊被拒，而且「別隊都靜止下來之後放得下」（{@link CorridorSpaceFull#fitsWhenIdle}），這一輪它後面的隊都不試。它要的空間只被確定很快會歸還的空間占著
 *     （別隊換頁中的舊空間、收尾中的空間），歸還之後下一輪它排在前面先拿，不會被後面的隊一直搶走。</li>
 * <li>不擋後面：一隊被拒，而且就算別隊都靜止下來也放不下（隊員散在多頁讓空間變大、別隊也變大把備用量吃掉、原艙票增加、有隊伍故障後一直占著，或世界邊界內沒有位置），
 *     它不擋後面的隊：後面要得少的隊照樣可以換頁。這種隊每一輪仍然排在前面先試。</li>
 * <li>不保證的事：首次入場不經過這個等待序。一次要的空間大於備用量（640 chunks）的隊，在有隊伍離開之後、它下一輪試之前，空間可能先被新入場的隊拿走；
 *     持續有人出發的伺服器上，它可能一路等到藥效結束。要的空間不超過備用量的隊不受影響（入場之後一定還剩備用量）。</li>
 * <li>一直等不到時，最差是藥效結束，照現行規則返還。這個類別不設期限、不改返還。</li>
 * </ul>
 */
final class RemapWaitQueue {
    /** 有隊伍在等時，每幾個 tick 試一輪。每次嘗試都要掃一次這趟的實體、算一次區塊票覆蓋，所以不每個 tick 試；空出來之後最多晚半秒接上。 */
    static final int RETRY_TICKS=10;
    /** SID → 這一段等待開始的 server tick（提示的節奏以它為基準）；順序就是先後順序。 */
    private final Map<UUID,Integer> since=new LinkedHashMap<>();
    /** 這一段等待裡真的被拒過（不只是排隊等輪次）的隊；呼叫端用它替每一隊的每一段等待各記一則 log。 */
    private final Set<UUID> refusedOnce=new HashSet<>();
    private int lastRound=Integer.MIN_VALUE;
    private boolean round, blocked;

    /** 一個 tick 的開頭：移除不再可以換頁的隊（那一趟結束、返還中、已選門），決定這個 tick 是不是一輪。 */
    void beginTick(int now,Predicate<UUID> remappable) {
        since.keySet().removeIf(sid -> !remappable.test(sid));
        refusedOnce.retainAll(since.keySet());
        blocked=false;
        // 沒有人在等的 tick 也算一輪：這個 tick 才被拒的隊，下一次要等滿間隔。
        round=since.isEmpty() || lastRound==Integer.MIN_VALUE || now-lastRound>=RETRY_TICKS || now<lastRound;
        if(round) lastRound=now;
    }

    /** 等待中的隊，照先後順序（複本）。 */
    List<UUID> order() { return List.copyOf(since.keySet()); }

    /**
     * {@code sid} 現在可不可以去配新空間。不行的時候它會留在（或排進）等待序。呼叫端必須照 {@link #order} 的順序處理等待中的隊、再處理其他隊，這裡的判斷才成立。
     */
    boolean mayAttempt(UUID sid,int now) {
        if(round && !blocked) return true;
        since.putIfAbsent(sid,now);
        return false;
    }

    /**
     * {@code sid} 這次配不到空間：排進等待序（已經在等的保留原位與原本的開始時間）；{@code fitsWhenIdle} 為真時這一輪擋住它後面的隊。
     * @return 這一段等待裡第一次被拒（呼叫端記 log 用）
     */
    boolean refused(UUID sid,int now,boolean fitsWhenIdle) {
        since.putIfAbsent(sid,now);
        if(fitsWhenIdle) blocked=true;
        return refusedOnce.add(sid);
    }

    /** {@code sid} 不再等待（換頁配到了、走回原頁、改因別的原因暫停、那一趟返還或結束）。 */
    void leave(UUID sid) { since.remove(sid); refusedOnce.remove(sid); }

    boolean waiting(UUID sid) { return since.containsKey(sid); }

    /** {@code sid} 這一段等待開始的 server tick；沒有在等時為 -1。 */
    int since(UUID sid) { return since.getOrDefault(sid,-1); }
}
