package dev.quantumchamber.universe;

import net.minecraft.entity.Entity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.world.TeleportTarget;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 1.5.0 P2（使用者 2026-12-23 裁示，取代 M6 spec 第 6 節「地獄門回程一律落在原版主世界」）：所有平行宇宙共用原版的地獄，從宇宙進地獄的玩家與實體，從地獄門回來時回到進去的
 * 那個宇宙。真的到了地獄才記下來處，真的離開地獄就清掉；沒有紀錄、宇宙不在或紀錄看不懂時照原版到原本的主世界。終界不變。
 */
public final class UniverseNetherRoute {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** 實體存檔裡的可選欄位：進地獄之前所在宇宙的 world key。 */
    public static final String NBT_KEY = "quantumchamber:nether_portal_from";

    private UniverseNetherRoute() { }

    /** 每個實體都有的記憶；{@code null} 表示沒有。由 {@code EntityNetherOriginMixin} 實作並存進實體的 NBT。 */
    public interface Origin {
        String quantumchamber$netherPortalFrom();
        void quantumchamber$setNetherPortalFrom(String world);
    }

    /** 地獄門要通往的世界：原版選了 {@code vanilla}，從地獄出來而且有紀錄時改成那個宇宙。 */
    public static ServerWorld destination(ServerWorld from, Entity entity, ServerWorld vanilla) {
        if (from.getRegistryKey() != World.NETHER) return vanilla;
        var recorded = ((Origin) traveller(entity)).quantumchamber$netherPortalFrom();
        if (recorded == null) return vanilla;
        var id = Identifier.tryParse(recorded);
        RegistryKey<World> key = id == null ? null : RegistryKey.of(RegistryKeys.WORLD, id);
        var universe = key == null || !UniverseKeys.isUniverseWorld(key) ? null : active(from, key);
        if (universe != null) return universe;
        LOGGER.info("從地獄門回來：進去的宇宙不在了，改到原本的主世界：entity={} from={}", entity.getUuid(), recorded);
        return vanilla;
    }

    /** 抵達之後更新紀錄：由宇宙到地獄時記下，其他情況清掉。乘客與載具各自抵達、各自更新。 */
    public static TeleportTarget remember(ServerWorld from, TeleportTarget target) {
        var recorded = target.world().getRegistryKey() == World.NETHER && UniverseKeys.isUniverseWorld(from.getRegistryKey())
                ? from.getRegistryKey().getValue().toString() : null;
        return new TeleportTarget(target.world(), target.pos(), target.velocity(), target.yaw(), target.pitch(), target.missingRespawnBlock(),
                target.postDimensionTransition().then(arrived -> ((Origin) arrived).quantumchamber$setNetherPortalFrom(recorded)));
    }

    /** 載著玩家時以玩家為準（例如騎地獄裡的熾足獸回來）；多位玩家時看第一位。 */
    private static Entity traveller(Entity entity) {
        if (entity instanceof ServerPlayerEntity) return entity;
        for (var passenger : entity.getPassengersDeep()) if (passenger instanceof ServerPlayerEntity) return passenger;
        return entity;
    }

    private static ServerWorld active(ServerWorld from, RegistryKey<World> key) {
        var server = from.getServer();
        try {
            return UniverseRespawnService.lookup(UniverseRegistryState.get(server), key, id -> UniverseLifecycleService.resolveActive(server, id))
                    .flatMap(UniverseRespawnService.Checked::active).orElse(null);
        } catch (RuntimeException failure) {
            LOGGER.warn("從地獄門回來：查不到進去的宇宙，改到原本的主世界：from={}", key.getValue(), failure);
            return null;
        }
    }
}
