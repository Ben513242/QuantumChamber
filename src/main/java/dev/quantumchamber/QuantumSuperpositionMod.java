package dev.quantumchamber;

import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberMaintenanceInteraction;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberControllerLoadSyncQueue;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.CollapseService;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.compat.CompatibilityManager;
import dev.quantumchamber.compat.RuntimeCompatibility;
import dev.quantumchamber.registry.ModBlockEntities;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.registry.ModItems;
import dev.quantumchamber.registry.ModPotions;
import dev.quantumchamber.universe.UniverseLifecycleService;
import dev.quantumchamber.universe.Minecraft121SettingsLifecycle;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import dev.quantumchamber.persistence.SessionRecoveryState;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class QuantumSuperpositionMod implements ModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");

    @Override
    public void onInitialize() {
        ModBlocks.register();
        ModItems.register();
        ModBlockEntities.register();
        ModEffects.register();
        ModPotions.register();
        ModPotions.registerBrewingRecipe();
        Minecraft121SettingsLifecycle.initialize();
        ChamberProtectionService.initialize();
        ChamberMaintenanceInteraction.initialize();
        // M9 spec 6.1.7 閘門 3：生存挖完的閘門（PlayerBlockBreakEvents.BEFORE；開始挖的閘門在上面的 AttackBlockCallback 裡）。
        dev.quantumchamber.chamber.SurvivalMining.initialize();
        ChamberControllerLoadSyncQueue.initialize();
        // M9 spec 3.3：出發被拒提示的去重紀錄不持久化，SERVER_STOPPED 時清空。
        dev.quantumchamber.chamber.StartRejectionNotices.initialize();
        dev.quantumchamber.chamber.TripSounds.initialize();
        // G2 spec 3.3：探險紀錄的 WARN 去重不持久化，SERVER_STOPPED 時清空。
        dev.quantumchamber.exploration.ExplorationRecorder.initialize();
        // G2 spec 3.5：/quantumchamber journal。
        dev.quantumchamber.exploration.ExplorationCommands.initialize();
        // G1 spec 3.1：/quantumchamber status（和 journal 併在同一個 /quantumchamber 節點）；spec 3.2：拿望遠鏡右鍵控制器的 port 與節流。
        dev.quantumchamber.status.StatusModule.initialize();
        // G2 spec 3.6：成就的自訂 criterion quantumchamber:exploration。
        dev.quantumchamber.exploration.ExplorationCriterion.register();
        // 1.4.0 W2：宇宙的全服上限（遊戲規則 quantumchamberMaxUniverses）。
        dev.quantumchamber.candidate.UniverseLimit.initialize();
        // 1.7.0 S1：玩家指定的宇宙只在記憶體，SERVER_STOPPED 時清空。
        dev.quantumchamber.chosen.ChosenUniverses.initialize();
        // 1.5.0 P2：從宇宙進地獄的玩家與實體，記得回來的路。
        dev.quantumchamber.universe.UniverseNetherRoute.initialize();
        // 1.9.0 F2：淹水宇宙的沉船與海底廢墟多抽回響碎片。
        dev.quantumchamber.universe.FloodedLoot.initialize();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> SessionRecoveryState.get(server).requireHealthy());
        dev.quantumchamber.corridor.SessionSpaceProtection.initialize();
        dev.quantumchamber.superposition.SuperpositionSessionManager.initialize();
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((blockEntity, world) -> {
            if (blockEntity instanceof ChamberControllerBlockEntity controller) {
                // 僅保留事件身分並入列；chunk 尚未 FULL，不得在此查回 world/chunk。
                ChamberControllerLoadSyncQueue.enqueue(world, controller);
            }
        });
        // M5 authority 的 SERVER_STARTED 初始化必須早於 lifecycle 的 bootstrap 物化（plan 決策 2；Fabric 依註冊順序執行）。
        CollapseAuthorities.registerEvents();
        // plan 決策 1：塌縮流程排在 session／recovery 之後（END_SERVER_TICK 晚於它們的 tick；SERVER_STARTED 晚於它們的 attach 與上面的
        // M5 authority 初始化），而且早於 lifecycle。
        CollapseService.initialize();
        // plan 決策 2（spec §9.3）：投影保護索引的 SERVER_STARTED 在 M5 authority 初始化之後、lifecycle 的 bootstrap 物化任何動態世界之前建立；
        // 它的 END_SERVER_TICK（同步權威健康）晚於塌縮流程的 tick。
        ProjectionProtectionIndex.registerEvents();
        UniverseLifecycleService.initialize();
        // M7 T4：回程終局 owner 與原艙停用防線。SERVER_STARTED 晚於 journal／registry／ownership 與上面的 authority 初始化，早於任何玩家維護；
        // END_SERVER_TICK 排在最後，看到的是本 tick 其他流程之後的 journal。
        dev.quantumchamber.collapse.HomeRootFence.initialize();
        RuntimeCompatibility compatibility = CompatibilityManager.detect(
                FabricLoader.getInstance()::isModLoaded);
        LOGGER.info("Detected optional mod compatibility: sodium={}, iris={}, immersive_portals={}",
                compatibility.sodiumLoaded(),
                compatibility.irisLoaded(),
                compatibility.immersivePortalsLoaded());
    }
}
