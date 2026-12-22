package dev.quantumchamber.corridor;

import java.util.Collection;
import java.util.Set;

/**
 * 1.4.0 W1：估計「別隊都靜止下來之後放不放得下」時，一隊手上哪些 slot 算「確定很快會歸還」。只算三種：退休中的舊空間、正在釋放的隊的全部空間、
 * 還會繼續的換頁要換掉的舊空間。故障（failed）的隊在開始釋放之前一律不算：有人離線時它最多占 6000 ticks，已選門之後故障的沒有期限；把它當成馬上會走，隊首會一直被判「只要等」而白擋後面放得下的隊。
 */
final class IdleLeaving {
    private IdleLeaving() { }

    /**
     * @param retiring 這一隊退休中的 slot
     * @param held 這一隊持有的全部 slot
     * @param releasing 這一隊正在釋放（收尾已開始，空間馬上歸還）
     * @param failed 這一隊故障中
     * @param remapSources 這一隊進行中、而且還會繼續的換頁要換掉的舊 slot；沒有這種換頁時是空的（那一趟已轉返還的不算，由呼叫端判斷）
     */
    static void add(Set<Integer> leaving,Collection<Integer> retiring,Collection<Integer> held,boolean releasing,boolean failed,Collection<Integer> remapSources) {
        // 故障之後不再跑退休：故障的隊退休中的舊空間也會占到它返還結束。
        if (!failed || releasing) leaving.addAll(retiring);
        if (releasing) leaving.addAll(held);
        else if (!failed) leaving.addAll(remapSources);
    }
}
