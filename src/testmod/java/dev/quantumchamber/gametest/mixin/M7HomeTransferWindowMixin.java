package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.HomePassage;
import dev.quantumchamber.collapse.HomeRootTickets;
import dev.quantumchamber.gametest.M7HomeDoorGameTests;
import dev.quantumchamber.gametest.M7HomeProbe;
import dev.quantumchamber.persistence.HomeSessionRecord;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 僅 testmod（M7 T6-2，T6 設計稿第 5 節 R1、I-5、檔尾 R3-M1）：{@link HomePassage} 的 opt-in 鉤子與推進計數。
 * <ul>
 * <li>{@code HomePassage.tick} 的 HEAD：沒有經 {@link M7HomeProbe#enableHomePassage} 登記的 SID 一律取消。HomePassage 對它沒有 per-SID 狀態，所以不提交、
 *     不取票、不改 B 門，既有的 M7 案與原生鏈都不會被它推進。已登記的 SID 每次沒有被取消就計一次 {@link M7HomeProbe#homePassageTicks}（同 tick 第二次呼叫也計，
 *     之後被 lastTick 守門擋下）。</li>
 * <li>{@code HomePassage.advance} 的 HEAD（lastTick 守門之後）：計一次 {@link M7HomeProbe#homePassageAdvanced}。只斷言「沒有發生」的子情境另斷言它增加。</li>
 * </ul>
 * 只計數與取消，不改參數與結果、不吞例外。兩個注入點都是 {@code require=1}、{@code allow=1}：正式程式改名、刪除或多出第二處時，套用 mixin 就失敗。
 * T6-3 起以其他類別為目標的鉤子（T6-3 的延遲 FULL、T6-6 的 {@code inspectEntry} 注入）放同檔另一個 package-private 頂層類，各自列進 mixins.json。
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

/**
 * 僅 testmod（M7 T6-3，T6 設計稿 5.1、10.2、13 節 T6-3）：A 準備票的延遲 FULL。{@code HomeRootTickets$Lease.full()} 的每一個回傳點：只有 HOME_PREPARE_PASSAGE 的票、
 * 原本要回 true、而且這個 SID 經 {@link M7HomeProbe#blockRootFull} 登記了「前 N 張票擋住」時，把這張票（以 instance 身分記下）換成 false。被擋的票在 A 的區塊其實已 FULL，
 * 只是 HomePassage 看不到；票本身的 refresh、逾時與 retry 都照 production 走（START tick 的 refresh 直接讀 backend，不經 {@code full()}）。沒有登記時不做任何事，
 * 不改參數、不吞例外。{@code full()} 有兩個回傳點（refresh 不成立的 false、FULL 判斷），所以不加 {@code allow}；{@code require=1}：正式程式改名或改簽章時套用 mixin 就失敗。
 */
@Mixin(value=HomeRootTickets.Lease.class,remap=false)
abstract class M7HomeRootFullDelayMixin {
    @Shadow(remap=false) @Final private UUID sid;
    @Shadow(remap=false) @Final private HomeRootTickets.Purpose purpose;

    @Inject(method="full()Z",at=@At("RETURN"),cancellable=true,remap=false,require=1)
    private void quantumchamberTest$delayFull(CallbackInfoReturnable<Boolean> callback) {
        if(callback.getReturnValueZ() && purpose==HomeRootTickets.Purpose.HOME_PREPARE_PASSAGE && M7HomeProbe.rootFullBlocked(sid,this)) callback.setReturnValue(false);
    }
}

/**
 * 僅 testmod（M7 T6-6，T6 設計稿 7.5 I-6、R2-M4）：{@code HomeEndpointAuthority.inspectEntry} 的回傳值注入。每一個回傳點（{@code @At("RETURN")}，含 catch 的回傳）只查一次
 * {@link M7HomeDoorGameTests.EntryAuthorityFault} 的 {@code ConcurrentHashMap}：testmod 對這個完整的 {@code EntryEndpoint}（record，值相等）arm 了，才把回傳值換成 arm 的狀態
 * （設計稿的 AUTHORITY_UNREADABLE；T6-6 另以同一個注入點 arm AUTHORITY_CORRUPT，見該類別）。沒有 arm 時不做任何事。
 * <p>注入程式不能丟例外（R2-M4）：插入點在 {@code inspectEntry} 的 try 範圍內，丟出會被它的 catch 轉成 AUTHORITY_UNREADABLE，等於把沒有 arm 的呼叫也變成 AU。所以只做
 * null 檢查與一次 {@code get}，不讀 journal、不讀世界、不記 log。{@code inspectEntry} 有多個回傳點，所以不加 {@code allow}；{@code require=1}：正式程式改名或改簽章時套用 mixin 就失敗。
 */
@Mixin(value=HomeEndpointAuthority.class,remap=false)
abstract class M7HomeEntryAuthorityFaultMixin {
    @Inject(method="inspectEntry(Lnet/minecraft/server/MinecraftServer;Ldev/quantumchamber/persistence/HomeSessionRecord$EntryEndpoint;)Ldev/quantumchamber/collapse/HomeEndpointAuthority$EntryStatus;",
            at=@At("RETURN"),cancellable=true,remap=false,require=1)
    private static void quantumchamberTest$injectEntryStatus(MinecraftServer server,HomeSessionRecord.EntryEndpoint endpoint,
            CallbackInfoReturnable<HomeEndpointAuthority.EntryStatus> callback) {
        var armed=endpoint==null ? null : M7HomeDoorGameTests.EntryAuthorityFault.armed(endpoint);
        if(armed!=null) callback.setReturnValue(armed);
    }
}
