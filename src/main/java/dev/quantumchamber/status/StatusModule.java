package dev.quantumchamber.status;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/** G1 查看艙的狀態：由 {@code QuantumSuperpositionMod.onInitialize} 呼叫一次，註冊 {@code /quantumchamber status} 與 {@code SERVER_STOPPED} 的清理。 */
public final class StatusModule {
    private StatusModule() { }

    public static void initialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> StatusCommands.register(dispatcher));
        // spec 3.4：WARN 去重只在記憶體，伺服器停止時清空
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> ChamberStatusService.clearWarnings());
    }
}
