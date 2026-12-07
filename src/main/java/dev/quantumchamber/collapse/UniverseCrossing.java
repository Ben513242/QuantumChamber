package dev.quantumchamber.collapse;

import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.DynamicDimensionBackend;
import dev.quantumchamber.universe.MaterializeResult;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import dev.quantumchamber.universe.UniverseLifecycleService;
import dev.quantumchamber.universe.UniverseRegistryState;
import dev.quantumchamber.universe.UniverseTransferResult;
import dev.quantumchamber.universe.UniverseTransferService;
import dev.quantumchamber.universe.UniverseWorldDescriptor;
import dev.quantumchamber.universe.UnloadResult;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;

/**
 * 跨越到目的宇宙（M8 T1，spec D-4）：以 passage 的政策傳送（M5 spec §10.4），與到達提示的 key 和顯示（§10.8、§20.8、§20.9）。由 {@link PassageService} 純搬移出來，行為不變，
 * 供 legacy 候選列與 M8 的一般門列共用。跨越的判定、Crossed 與 SEALED 的寫入、提示的時機與失敗的 log 都由呼叫端處理：這裡不看、不寫 journal 的列，也不記 log。
 * 每個呼叫端一個 instance，只在 server thread 使用。
 */
final class UniverseCrossing {
    /** spec §10.8「跨越成功、到達目的宇宙」（§20.8、§20.9，F5-3）：候選是 NEW 時的到達提示，以 title 只對到達的那位玩家顯示（{@link #showArrival}）。 */
    static final String MESSAGE_ARRIVED_NEW = "message.quantumchamber.m5.arrived_new";
    /** 同 {@link #MESSAGE_ARRIVED_NEW}，候選是 EXISTING 時（重逢到既有的宇宙）。 */
    static final String MESSAGE_ARRIVED_EXISTING = "message.quantumchamber.m5.arrived_existing";
    /** spec §20.9：到達提示的淡入、停留、淡出（ticks），原版的預設值；送 title 之前先明確送出，不沿用 client 先前的設定。 */
    static final int ARRIVAL_FADE_IN = 10, ARRIVAL_STAY = 70, ARRIVAL_FADE_OUT = 20;
    /** 原生移動（{@code UniverseTransferService} 的 NativeMove）；它自己以 entity 去重原生例外的 WARN。 */
    private final SessionTransferService transfers = new SessionTransferService();

    /** {@link #cross} 的結果。 */
    sealed interface Crossing {
        /** 已呼叫傳送：{@code result} 是移動與回滾的證據；{@code arrivalKey} 是 MOVED 時要顯示的到達提示（{@link UniverseCrossing#arrivalKey}）。 */
        record Attempted(UniverseTransferResult result, Optional<String> arrivalKey) implements Crossing {
            public Attempted { Objects.requireNonNull(result, "result"); Objects.requireNonNull(arrivalKey, "arrivalKey"); }
        }

        /** descriptor 讀不到（catalog 不健康或沒有這筆，不應發生）：沒有呼叫傳送，玩家仍在原世界。 */
        record NotAttempted(IllegalStateException cause) implements Crossing {
            public NotAttempted { Objects.requireNonNull(cause, "cause"); }
        }
    }

    /**
     * 以 passage 的政策把 {@code player} 傳送到 {@code target} 的目的宇宙（§10.4：同 XYZ、yaw、pitch 與速度）：目的地是 flushed catalog 這個 UniverseId 的 OVERWORLD descriptor，
     * exact ACTIVE world 由 lifecycle 提供（{@link LifecycleView}，M5 不自建 backend，spec §6.3）。
     */
    Crossing cross(MinecraftServer server, CollapseTarget target, ServerPlayerEntity player) {
        var id = target.destination().id();
        UniverseWorldDescriptor descriptor;
        try {
            var universe = UniverseRegistryState.get(server).flushedRecords().get(id);
            descriptor = universe == null ? null : universe.definition().worlds().get(DimensionRole.OVERWORLD);
        } catch (IllegalStateException unhealthy) {
            return new Crossing.NotAttempted(unhealthy);
        }
        if (descriptor == null) {
            return new Crossing.NotAttempted(new IllegalStateException("flushed catalog 沒有目的宇宙的 OVERWORLD descriptor：universe=" + id.value()));
        }
        var result = new UniverseTransferService(new LifecycleView(id), transfers).moveToUniverse(player, descriptor, PassageTransferPolicy.INSTANCE);
        return new Crossing.Attempted(result, arrivalKey(Optional.of(target.candidate())));
    }

    /**
     * 對到達的那位玩家以 title 顯示到達提示（spec §10.8、§20.8、§20.9）：先明確送出淡入、停留、淡出（{@link #ARRIVAL_FADE_IN}／{@link #ARRIVAL_STAY}／
     * {@link #ARRIVAL_FADE_OUT}，不沿用 client 先前的設定），再送 title；不送 subtitle、不用 actionbar，不顯示 Universe ID。
     */
    static void showArrival(ServerPlayerEntity player, String key) {
        player.networkHandler.sendPacket(new TitleFadeS2CPacket(ARRIVAL_FADE_IN, ARRIVAL_STAY, ARRIVAL_FADE_OUT));
        player.networkHandler.sendPacket(new TitleS2CPacket(Text.translatable(key)));
    }

    /** 到達提示的 key（純函式，spec §20.8）：NEW「你已進入新的宇宙。」、EXISTING「你已進入另一個宇宙。」；SOURCE 或沒有選中的候選為空。 */
    static Optional<String> arrivalKey(Optional<QuantumCandidate> selected) {
        return selected.flatMap(chosen -> switch (chosen) {
            case QuantumCandidate.New ignored -> Optional.of(MESSAGE_ARRIVED_NEW);
            case QuantumCandidate.Existing ignored -> Optional.of(MESSAGE_ARRIVED_EXISTING);
            case QuantumCandidate.Source ignored -> Optional.empty();
        });
    }

    /**
     * passage 的 transfer 只需要「目的地的 exact ACTIVE world」：委派 lifecycle 的 {@link UniverseLifecycleService#resolveActive}（M5 不自建 backend、不繞過 lifecycle 的
     * runtime owner，spec §6.3）。descriptor 的 world key 不是這個 UniverseId 的 OVERWORLD key 時為空；不物化、不卸載。
     */
    private record LifecycleView(UniverseId id) implements DynamicDimensionBackend {
        @Override public Optional<ServerWorld> resolveActive(MinecraftServer server, UniverseWorldDescriptor descriptor) {
            if (!UniverseKeys.world(id, DimensionRole.OVERWORLD).equals(descriptor.worldKey())) return Optional.empty();
            return UniverseLifecycleService.resolveActive(server, id);
        }

        @Override public MaterializeResult materialize(MinecraftServer server, UniverseWorldDescriptor descriptor) {
            throw new UnsupportedOperationException("passage 不物化（物化由 lifecycle 擁有，spec §6.3）");
        }

        @Override public UnloadResult unload(MinecraftServer server, UniverseWorldDescriptor descriptor, ServerWorld expectedWorld) {
            throw new UnsupportedOperationException("passage 不卸載");
        }
    }
}
