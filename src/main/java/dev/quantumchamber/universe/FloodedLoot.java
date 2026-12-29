package dev.quantumchamber.universe;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.item.Items;
import net.minecraft.loot.LootPool;
import net.minecraft.loot.LootTable;
import net.minecraft.loot.LootTables;
import net.minecraft.loot.condition.LootCondition;
import net.minecraft.loot.condition.LootConditionType;
import net.minecraft.loot.condition.RandomChanceLootCondition;
import net.minecraft.loot.context.LootContext;
import net.minecraft.loot.entry.ItemEntry;
import net.minecraft.loot.function.SetCountLootFunction;
import net.minecraft.loot.provider.number.UniformLootNumberProvider;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import org.slf4j.LoggerFactory;

/**
 * 1.9.0 F2：淹水宇宙裡，沉船與海底廢墟的箱子在原本的戰利品之外多抽一次回響碎片。打開箱子時才看所在的宇宙，所以不改地形也不改存檔；機率之後可以調。
 */
public final class FloodedLoot {
    /** 出現的機率，與出現時最多幾個。 */
    private record Bonus(float chance, int most) { }

    private static final Bonus TREASURE = new Bonus(0.5F, 2), COMMON = new Bonus(0.25F, 1);
    private static final Map<RegistryKey<LootTable>, Bonus> CHESTS = Map.of(LootTables.SHIPWRECK_TREASURE_CHEST, TREASURE,
            LootTables.SHIPWRECK_MAP_CHEST, COMMON, LootTables.SHIPWRECK_SUPPLY_CHEST, COMMON,
            LootTables.UNDERWATER_RUIN_BIG_CHEST, COMMON, LootTables.UNDERWATER_RUIN_SMALL_CHEST, COMMON);

    private FloodedLoot() { }

    /** 加在每一張表的最後，而且先看宇宙才抽：其他宇宙連亂數都不多用，箱子內容和原版完全相同。資料包換掉這些表時照樣加。 */
    public static void initialize() {
        Registry.register(Registries.LOOT_CONDITION_TYPE, Identifier.of("quantumchamber", "in_flooded_universe"), InFloodedUniverse.TYPE);
        LootTableEvents.MODIFY.register((key, table, source, registries) -> {
            var bonus = CHESTS.get(key);
            if (bonus != null) table.pool(LootPool.builder().conditionally(InFloodedUniverse.INSTANCE).conditionally(RandomChanceLootCondition.builder(bonus.chance()))
                    .with(ItemEntry.builder(Items.ECHO_SHARD).apply(SetCountLootFunction.builder(UniformLootNumberProvider.create(1, bonus.most())))));
        });
    }

    /** 不確定時一律當作不是：少一次額外的抽獎，總比讓開箱子的人出錯好。 */
    private static boolean flooded(ServerWorld world) {
        var key = world.getRegistryKey();
        if (DimensionRole.fromVanillaKey(key).isPresent() || !world.getServer().isOnThread()) return false;
        try {
            return UniverseRegistryState.get(world.getServer()).findByWorldKey(key).map(UniverseRecord::generation)
                    .filter(generation -> GenerationSettingsSnapshot.fromNbt(generation.targetSettingsSnapshot()).preset() == OverworldPreset.FLOODED).isPresent();
        } catch (RuntimeException unreadable) {
            LoggerFactory.getLogger("quantumchamber").warn("查不到宇宙的種類，這個箱子不多抽回響碎片：world={}", key.getValue(), unreadable);
            return false;
        }
    }

    private enum InFloodedUniverse implements LootCondition {
        INSTANCE;

        private static final LootConditionType TYPE = new LootConditionType(MapCodec.unit(INSTANCE));

        @Override public LootConditionType getType() { return TYPE; }
        @Override public boolean test(LootContext context) { return flooded(context.getWorld()); }
    }
}
