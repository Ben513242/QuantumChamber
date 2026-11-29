package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.collapse.HomePassage;
import dev.quantumchamber.gametest.M7HomeProbe;
import dev.quantumchamber.persistence.HomeSessionRecord;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 僅 testmod（M7 T6-2，T6 設計稿第 5 節 R1、I-5、檔尾 R3-M1）：{@link HomePassage} 的 opt-in 鉤子與推進計數。
 * <ul>
 * <li>{@code HomePassage.tick} 的 HEAD：沒有經 {@link M7HomeProbe#enableHomePassage} 登記的 SID 一律取消。HomePassage 對它沒有 per-SID 狀態，所以不提交、
 *     不取票、不改 B 門，既有的 M7 案與原生鏈都不會被它推進。已登記的 SID 每次沒有被取消就計一次 {@link M7HomeProbe#homePassageTicks}（同 tick 第二次呼叫也計，
 *     之後被 lastTick 守門擋下）。</li>
 * <li>{@code HomePassage.advance} 的 HEAD（lastTick 守門之後）：計一次 {@link M7HomeProbe#homePassageAdvanced}。只斷言「沒有發生」的子情境另斷言它增加。</li>
 * </ul>
 * 只計數與取消，不改參數與結果、不吞例外。兩個注入點都是 {@code require=1}、{@code allow=1}：正式程式改名、刪除或多出第二處時，套用 mixin 就失敗。
 * T6-3 起以其他類別為目標的鉤子（延遲 FULL、AU 注入）放同檔另一個 package-private 頂層類，各自列進 mixins.json。
 */
@Mixin(value=HomePassage.class,remap=false)
abstract class M7HomeTransferWindowMixin {
    @Inject(method="tick(Lnet/minecraft/server/MinecraftServer;Ldev/quantumchamber/persistence/HomeSessionRecord;)V",at=@At("HEAD"),cancellable=true,
            remap=false,require=1,allow=1)
    private static void quantumchamberTest$optIn(MinecraftServer server,HomeSessionRecord row,CallbackInfo callback) {
        if(!M7HomeProbe.homePassageCalled(row.sessionUuid())) callback.cancel();
    }

    @Inject(method="advance(Ldev/quantumchamber/persistence/HomeSessionRecord;I)V",at=@At("HEAD"),remap=false,require=1,allow=1)
    private void quantumchamberTest$advanced(HomeSessionRecord row,int now,CallbackInfo callback) {
        M7HomeProbe.homePassageAdvancing(row.sessionUuid());
    }
}
