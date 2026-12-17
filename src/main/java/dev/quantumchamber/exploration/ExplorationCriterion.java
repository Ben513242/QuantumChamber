package dev.quantumchamber.exploration;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.advancement.criterion.AbstractCriterion;
import net.minecraft.predicate.entity.EntityPredicate;
import net.minecraft.predicate.entity.LootContextPredicate;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

/**
 * 自訂 advancement criterion {@code quantumchamber:exploration}（G2 spec 3.6）：條件是事件名稱 {@code arrival}、{@code home}、{@code revisit}，由
 * {@link ExplorationRecorder} 在紀錄更新之後對每個事件觸發。每次事件都觸發（level trigger），重複發放交給原版去重；成就被收回之後，下一次事件會補發。
 * <p>事件的 codec 寫在這裡，純邏輯的 {@link ExplorationJournal.Event} 不實作 MC 的介面。
 */
public final class ExplorationCriterion extends AbstractCriterion<ExplorationCriterion.Conditions> {
    public static final Identifier ID = Identifier.of("quantumchamber", "exploration");
    public static final ExplorationCriterion INSTANCE = new ExplorationCriterion();

    /** JSON 裡的事件名稱：小寫的 {@code arrival}、{@code home}、{@code revisit}；其他字串解碼失敗（成就檔載入時報錯）。 */
    static final Codec<ExplorationJournal.Event> EVENT_CODEC = Codec.STRING.comapFlatMap(ExplorationCriterion::parseEvent,
            event -> event.name().toLowerCase(Locale.ROOT));

    private ExplorationCriterion() { }

    /** {@code QuantumSuperpositionMod.onInitialize} 呼叫一次。 */
    public static void register() {
        Registry.register(Registries.CRITERION, ID, INSTANCE);
    }

    /** 對 {@code player} 觸發 {@code event}：條件是這個事件的成就都會達成（已達成的由原版略過）。 */
    public void trigger(ServerPlayerEntity player, ExplorationJournal.Event event) {
        trigger(player, conditions -> conditions.event() == event);
    }

    @Override
    public Codec<Conditions> getConditionsCodec() {
        return Conditions.CODEC;
    }

    private static DataResult<ExplorationJournal.Event> parseEvent(String name) {
        for (var event : ExplorationJournal.Event.values()) {
            if (event.name().toLowerCase(Locale.ROOT).equals(name)) return DataResult.success(event);
        }
        return DataResult.error(() -> "不認得的探險事件：" + name);
    }

    public record Conditions(Optional<LootContextPredicate> player, ExplorationJournal.Event event) implements AbstractCriterion.Conditions {
        public static final Codec<Conditions> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                EntityPredicate.LOOT_CONTEXT_PREDICATE_CODEC.optionalFieldOf("player").forGetter(Conditions::player),
                EVENT_CODEC.fieldOf("event").forGetter(Conditions::event)).apply(instance, Conditions::new));
    }
}
