package dev.quantumchamber.status;

import dev.quantumchamber.chamber.ChamberStatusPort;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

/**
 * G1 查看艙的狀態：由 {@code QuantumSuperpositionMod.onInitialize} 呼叫一次，註冊 {@code /quantumchamber status}、安裝拿望遠鏡右鍵的 port
 * （{@link ChamberStatusPort}，spec 3.2、D-9），以及 {@code SERVER_STOPPED}、玩家離線的清理。
 */
public final class StatusModule {
    private StatusModule() { }

    public static void initialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> StatusCommands.register(dispatcher));
        // spec 3.2：控制器經 port 呼叫（chamber 套件不 import status），節流之後送報告
        ChamberStatusPort.install(ChamberStatusService::click);
        // spec 3.3、3.4：WARN 去重與右鍵節流只在記憶體，伺服器停止時清空；節流另在玩家離線時移除那一筆
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ChamberStatusService.clearWarnings();
            StatusClickThrottle.clear();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> StatusClickThrottle.forget(handler.player.getUuid()));
    }
}
