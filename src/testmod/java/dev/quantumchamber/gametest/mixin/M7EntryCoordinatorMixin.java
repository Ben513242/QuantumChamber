package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberPowerCoordinator;
import dev.quantumchamber.chamber.ChamberSessionGateway;
import dev.quantumchamber.chamber.ChamberState;
import dev.quantumchamber.gametest.M7HomeProbe;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import java.util.List;
import java.util.UUID;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 僅 testmod（M7 T7-1，T7 設計稿 7.1、7.3）：供電協調 B 分支的 opt-in 鉤子與推進計數。
 * <ul>
 * <li>{@code ChamberPowerCoordinator.refreshEntry} 的 HEAD：只計數（{@link M7HomeProbe#entryEvaluated}），不改參數與結果。</li>
 * <li>{@code entryStart} 的 HEAD：這座 B 沒有經 {@link M7HomeProbe#enableEntry} 登記（原生 entry 族另以整個 JVM 開放）時回 REJECTED，不進 session gateway；
 *     比較器與 production 的 STAGING 同為 7。</li>
 * <li>{@code entryReturn} 的 HEAD：沒有登記時回 false（比較器 11，與 production 的返還中相同）。</li>
 * </ul>
 * 只攔協調器的這兩個呼叫點，不攔 {@code startHome}、{@code start}、{@code returnToOrigin} 本體（T7-0 盤點 A1 界線 1）：testmod 直接呼叫正式 owner 的既有案不受影響。
 * 三個注入點都是 {@code require=1}、{@code allow=1}：正式程式改名、改簽章、刪除或多出第二處時，套用 mixin 就失敗。
 */
@Mixin(value=ChamberPowerCoordinator.class,remap=false)
abstract class M7EntryCoordinatorMixin {
    @Inject(method="refreshEntry(Lnet/minecraft/server/world/ServerWorld;Ldev/quantumchamber/chamber/ChamberControllerBlockEntity;Z)Ldev/quantumchamber/chamber/ChamberState;",
            at=@At("HEAD"),remap=false,require=1,allow=1)
    private static void quantumchamberTest$evaluated(ServerWorld world,ChamberControllerBlockEntity controller,boolean powered,CallbackInfoReturnable<ChamberState> callback) {
        M7HomeProbe.entryEvaluated(world.getRegistryKey(),controller.getPos());
    }

    @Inject(method="entryStart(Lnet/minecraft/server/world/ServerWorld;Ldev/quantumchamber/chamber/ChamberControllerBlockEntity;Ljava/util/List;)Ldev/quantumchamber/chamber/ChamberSessionGateway$StartResult;",
            at=@At("HEAD"),cancellable=true,remap=false,require=1,allow=1)
    private static void quantumchamberTest$start(ServerWorld world,ChamberControllerBlockEntity controller,List<UUID> participants,
            CallbackInfoReturnable<ChamberSessionGateway.StartResult> callback) {
        if(!M7HomeProbe.entryAllowed(world.getRegistryKey(),controller.getPos())) callback.setReturnValue(ChamberSessionGateway.StartResult.REJECTED);
    }

    @Inject(method="entryReturn(Lnet/minecraft/server/world/ServerWorld;Ldev/quantumchamber/chamber/ChamberControllerBlockEntity;)Z",
            at=@At("HEAD"),cancellable=true,remap=false,require=1,allow=1)
    private static void quantumchamberTest$return(ServerWorld world,ChamberControllerBlockEntity controller,CallbackInfoReturnable<Boolean> callback) {
        if(!M7HomeProbe.entryAllowed(world.getRegistryKey(),controller.getPos())) callback.setReturnValue(false);
    }
}

/**
 * 僅 testmod（M8 T6）：{@code SessionRecoveryState.admitHome} 的 HEAD，寫出初始 ARMING 之前呼叫 {@link M7HomeProbe#admitting}。沒有登記時不做任何事，不改參數與結果。
 * {@code require=1}、{@code allow=1}。
 */
@Mixin(value=SessionRecoveryState.class,remap=false)
abstract class M7HomeAdmitHookMixin {
    @Inject(method="admitHome(Lnet/minecraft/server/MinecraftServer;Ldev/quantumchamber/persistence/HomeSessionRecord;)Ldev/quantumchamber/persistence/SessionRecoveryState$CommitResult;",
            at=@At("HEAD"),remap=false,require=1,allow=1)
    private void quantumchamberTest$admitting(MinecraftServer server,HomeSessionRecord row,CallbackInfoReturnable<SessionRecoveryState.CommitResult> callback) {
        M7HomeProbe.admitting(row);
    }
}

/**
 * 僅 testmod（M7 T7-1，T7 設計稿 7.1 末列、8.2 M-4）：{@code SuperpositionSessionManager.onPlayerClosedDoor} 的一次性故障。testmod 以
 * {@link M7HomeProbe#failNextDoorCallback} 對一座艙登記之後，下一次玩家親手關門的通知在 HEAD 丟一次 {@code IllegalStateException}（門交易已提交之後的 callback 內），
 * 見證門 adapter 自己接住、不當成 rollback 失敗。沒有登記時不做任何事。{@code require=1}、{@code allow=1}。
 */
@Mixin(value=SuperpositionSessionManager.class,remap=false)
abstract class M7EntryDoorCallbackFaultMixin {
    @Inject(method="onPlayerClosedDoor(Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/entity/player/PlayerEntity;)V",
            at=@At("HEAD"),remap=false,require=1,allow=1)
    private void quantumchamberTest$fault(ServerWorld world,BlockPos controllerPos,PlayerEntity player,CallbackInfo callback) {
        if(M7HomeProbe.consumeDoorCallbackFault(world.getRegistryKey(),controllerPos)) throw new IllegalStateException("M7_T71_DOOR_CALLBACK_FAULT");
    }
}
