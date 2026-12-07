package dev.quantumchamber.gametest.mixin;

import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.collapse.HomeRootTickets;
import dev.quantumchamber.gametest.M7HomeProbe;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 僅 testmod（M8 T6）：在原艙票的取票入口（{@code HomeRootTickets.acquire}，production 的呼叫者都經過它）的 HEAD 依艙計數，讓「從投影艙出發不取 A 的票」連同一次呼叫內取了又放的票
 * 也看得到。只計數（{@link M7HomeProbe#rootAcquiring}），不改參數與結果。{@code require=1}、{@code allow=1}。
 */
@Mixin(value=HomeRootTickets.class,remap=false)
abstract class M7HomeRootAcquireCountMixin {
    @Inject(method="acquire(Lnet/minecraft/server/MinecraftServer;Ljava/util/UUID;Ldev/quantumchamber/chamber/ChamberOriginAuthority;Ldev/quantumchamber/collapse/HomeRootTickets$Purpose;)Ljava/util/Optional;",
            at=@At("HEAD"),remap=false,require=1,allow=1)
    private static void quantumchamberTest$acquiring(MinecraftServer server,UUID sid,ChamberOriginAuthority root,HomeRootTickets.Purpose purpose,
            CallbackInfoReturnable<Optional<HomeRootTickets.Lease>> callback) {
        M7HomeProbe.rootAcquiring(root.chamberUuid());
    }
}
