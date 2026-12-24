package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.chamber.StartRejection;
import dev.quantumchamber.chamber.StartRejectionNotices;
import dev.quantumchamber.gametest.M9TestHooks;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 僅 testmod（M9 plan [P-4]、Task 8；spec V09 的「只讀」）：出發被拒提示的送出開關。{@code StartRejectionNotices.send} 是所有被拒提示（協調器與 Controller 的 onUse）唯一的
 * 送出點；以 {@link M9TestHooks#silenceStartRejectionPrompts} 關掉期間，在開頭取消，一則都不送，去重紀錄與 {@code start} 照舊。沒有關掉時不做任何事。
 * {@code require=1}、{@code allow=1}：正式程式改名、改簽章、刪除或多出第二處時，套用 mixin 就失敗。
 */
@Mixin(value=StartRejectionNotices.class,remap=false)
abstract class StartRejectionPromptSwitchMixin {
    @Inject(method="send(Lnet/minecraft/entity/player/PlayerEntity;Ldev/quantumchamber/chamber/StartRejection;Z)V",
            at=@At("HEAD"),cancellable=true,remap=false,require=1,allow=1)
    private static void quantumchamberTest$silence(PlayerEntity player,StartRejection category,boolean sound,CallbackInfo callback) {
        if(M9TestHooks.startRejectionPromptsSilenced()) callback.cancel();
    }
}
