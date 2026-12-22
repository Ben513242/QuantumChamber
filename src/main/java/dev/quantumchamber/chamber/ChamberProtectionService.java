package dev.quantumchamber.chamber;

import dev.quantumchamber.universe.DimensionRole;
import java.util.Objects;
import java.util.Optional;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.block.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * Guards registered chamber bodies while keeping persistent-state access off the block mutation path.
 * <p>1.3.3 S2（使用者 2026-12-22）：原艙只保護艙體自己的方塊——格子屬於外殼面（{@link ChamberRegistry#bodyAt}；高階艙另加外裝甲），而且那一格現在是自適應合金、基岩、艙門或
 * Controller。艙內 5×5×5、外殼缺格與補在缺格的別種方塊都照原版：原版很多流程先給或先收物品、再改方塊，而且不看 {@code setBlockState} 的回傳值，拒絕寫入就會複製或吞掉物品；
 * 艙體自己的四種方塊抗爆、活塞推不動，沒有這個問題。
 */
public final class ChamberProtectionService {
    private static final ChamberProtectionService INSTANCE = new ChamberProtectionService();
    private static final java.util.List<java.util.function.BiPredicate<ServerWorld,BlockPos>> ADDITIONAL_GUARDS = new java.util.ArrayList<>();

    /** 追加唯讀許可判斷；任何 guard 回傳 false 即拒絕普通寫入。 */
    public static void registerAdditionalGuard(java.util.function.BiPredicate<ServerWorld,BlockPos> guard) {
        ADDITIONAL_GUARDS.add(Objects.requireNonNull(guard));
    }

    private final ThreadLocal<Integer> authorizationDepth = ThreadLocal.withInitial(() -> 0);
    private final ThreadLocal<TargetAuthorization> targetAuthorization = new ThreadLocal<>();
    private MinecraftServer attachedServer;
    private ChamberRegistry attachedRegistry;
    // 不持久化：載入的 OFF 也必須先核對實際世界，才能開放普通寫入。
    private final Set<UUID> reconciledOffOrigins = new HashSet<>();

    public static ChamberProtectionService get() {
        return INSTANCE;
    }

    public static void initialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            ChamberRegistryState state = ChamberRegistryState.get(server);
            state.requireHealthy();
            INSTANCE.attach(server, state.registry());
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(INSTANCE::detach);
    }

    /**
     * 每次 {@code World.setBlockState} 的保護判斷（{@code WorldSetBlockStateMixin}；玩家破壞與放置、活塞、爆炸、流體都經過它）。vanilla 的 world key 查
     * chamber registry（先判斷格子與供電，受保護的艙體格才讀那一格的方塊，見 {@link #holdsChamberBlock}）；
     * 非 vanilla 的 world key（M5 的動態宇宙）只查投影保護索引的記憶體快照（M5 spec §9.3，F4b-1）：投影的不變量 cell 拒絕未授權的變更，
     * interior 與其他格放行。授權寫入在前面就放行。投影保護索引經 {@link ChamberCollapsePort#projections()} 查詢（F4b-3 Step 0：chamber 不 import collapse；
     * 沒有註冊時沒有任何格受投影保護）。
     */
    public boolean mayMutate(ServerWorld world, BlockPos pos) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(pos, "pos");
        TargetAuthorization target = targetAuthorization.get();
        if (isAuthorized() || (target != null && target.world() == world && target.pos().equals(pos))) {
            return true;
        }
        for (var guard : ADDITIONAL_GUARDS) if (!guard.test(world,pos)) return false;
        if (world.getServer() != attachedServer) return true;
        return DimensionRole.fromVanillaKey(world.getRegistryKey())
                .map(role -> (attachedServer.getWorld(world.getRegistryKey()) == world
                        ? mayMutate(world.getRegistryKey().getValue(), role, pos)
                        : mayMutate(role, pos)) || !holdsChamberBlock(world, pos))
                .orElseGet(() -> !ChamberCollapsePort.projections().protectedCell(world.getServer(), world.getRegistryKey(), pos));
    }

    /**
     * 這一格現在是不是艙體自己的方塊（自適應合金、基岩、艙門、Controller）。只讀已載入的 chunk；沒載入時無法確認，當成是（維持拒絕），不觸發同步載入。
     */
    private static boolean holdsChamberBlock(ServerWorld world, BlockPos pos) {
        var chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return true;
        var state = chunk.getBlockState(pos);
        return state.isOf(Blocks.BEDROCK) || SurvivalMining.isChamberBlock(state);
    }

    /** 僅讀已發布索引，不讀 PersistentState，也不存取 chunk。 */
    public Optional<ChamberRecord> originAt(ServerWorld world, BlockPos pos) {
        if (attachedRegistry == null || world.getServer() != attachedServer
                || attachedServer.getWorld(world.getRegistryKey()) != world) return Optional.empty();
        return DimensionRole.fromVanillaKey(world.getRegistryKey())
                .flatMap(role -> attachedRegistry.findAt(role, pos))
                .filter(record -> record.anchorPos().equals(pos) && record.originWorldKey().equals(world.getRegistryKey().getValue())
                        && record.instanceKind() == ChamberInstanceKind.ORIGIN && !record.destroyed());
    }

    /**
     * M9 spec 6.1.7 定義第 4 點（{@code SurvivalMining}）：這個 server 已附掛的 chamber registry；{@code world} 不是附掛的 server 目前的 exact live world、或還沒附掛
     * （開服之前、停服之後）時空。只讀已發布的參照，不讀 PersistentState。生存挖掘以它判斷「server 已附掛 registry」，不沿用 {@link #mayMutate} 在沒有附掛時放行的行為。
     */
    Optional<ChamberRegistry> attachedRegistry(ServerWorld world) {
        if (attachedRegistry == null || world.getServer() != attachedServer || attachedServer.getWorld(world.getRegistryKey()) != world) return Optional.empty();
        return Optional.of(attachedRegistry);
    }

    boolean completeOriginRemoval(ChamberOriginAuthority authority) {
        boolean removed = attachedRegistry != null && new ChamberLifecycleService(attachedRegistry).completeRemoval(authority);
        if (removed) reconciledOffOrigins.remove(authority.chamberUuid());
        return removed;
    }

    /** 原艙紀錄移除之後盡力寫出登記檔（1.3.3 S3）；{@code registry} 不是附掛 server 的那一份時（單元測試）不做事。 */
    void flushAttached(ChamberRegistry registry) {
        if (attachedServer != null && registry == attachedRegistry) ChamberRegistryState.flushAfterChange(attachedServer);
    }

    void requireReconciliation(ServerWorld world, BlockPos controllerPos) {
        originAt(world, controllerPos).ifPresent(record -> reconciledOffOrigins.remove(record.chamberUuid()));
    }

    /** 同艙另一端開始旅程時撤銷舊的斷電協調結果（M7 spec §2 [R3]）：下一次協調核實 presence 與電位之前，A 的艙體維持保護。 */
    public void revokeReconciliation(UUID chamberUuid) {
        reconciledOffOrigins.remove(Objects.requireNonNull(chamberUuid, "chamberUuid"));
    }

    /** 僅供已核對原艙身分、實際電位與 session 結果的協調器發布。 */
    void completeReconciliation(ChamberRegistry registry, UUID uuid) {
        if (registry != attachedRegistry) return;
        var record = registry.records().get(uuid);
        if (record != null && record.powerState() == ChamberPowerState.OFF
                && record.instanceKind() == ChamberInstanceKind.ORIGIN && !record.destroyed()) {
            reconciledOffOrigins.add(uuid);
        } else {
            reconciledOffOrigins.remove(uuid);
        }
    }

    /** 只看格子與供電、不讀方塊：艙體格一律當成放著艙體自己的方塊（{@link #mayMutate(ServerWorld, BlockPos)} 之後才讀方塊）。 */
    boolean mayMutate(Identifier worldKey, DimensionRole role, BlockPos pos) {
        Objects.requireNonNull(worldKey, "worldKey");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(pos, "pos");
        ChamberRegistry registry = attachedRegistry;
        return isAuthorized() || registry == null || registry.bodyAt(role, pos)
                .map(record -> record.powerState() == ChamberPowerState.OFF
                        && reconciledOffOrigins.contains(record.chamberUuid())
                        && record.instanceKind() == ChamberInstanceKind.ORIGIN
                        && !record.destroyed()
                        && record.originWorldKey().equals(worldKey)
                        && record.originDimensionRole() == role)
                .orElse(true);
    }

    /** 同上，用在不是附掛的 exact live world 時：不論供電，艙體格一律受保護。 */
    boolean mayMutate(DimensionRole role, BlockPos pos) {
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(pos, "pos");
        ChamberRegistry registry = attachedRegistry;
        return isAuthorized() || registry == null || registry.bodyAt(role, pos).isEmpty();
    }

    public <T> T authorizedMutation(Supplier<T> mutation) {
        Objects.requireNonNull(mutation, "mutation");
        int previousDepth = authorizationDepth.get();
        authorizationDepth.set(previousDepth + 1);
        try {
            return mutation.get();
        } finally {
            if (previousDepth == 0) {
                authorizationDepth.remove();
            } else {
                authorizationDepth.set(previousDepth);
            }
        }
    }

    public <T> T authorizedMutation(ServerWorld world, BlockPos target, Supplier<T> action) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(action, "action");
        TargetAuthorization previous = targetAuthorization.get();
        targetAuthorization.set(new TargetAuthorization(world, target.toImmutable()));
        try {
            return action.get();
        } finally {
            if (previous == null) targetAuthorization.remove();
            else targetAuthorization.set(previous);
        }
    }

    public void authorizedMutation(Runnable mutation) {
        Objects.requireNonNull(mutation, "mutation");
        authorizedMutation(() -> {
            mutation.run();
            return null;
        });
    }

    void attach(ChamberRegistry registry) {
        reconciledOffOrigins.clear();
        attachedServer = null;
        attachedRegistry = Objects.requireNonNull(registry, "registry");
    }

    private void attach(MinecraftServer server, ChamberRegistry registry) {
        reconciledOffOrigins.clear();
        attachedServer = server;
        attachedRegistry = registry;
    }

    private void detach(MinecraftServer server) {
        if (attachedServer == server) {
            attachedServer = null;
            attachedRegistry = null;
            reconciledOffOrigins.clear();
        }
    }

    private boolean isAuthorized() {
        return authorizationDepth.get() > 0;
    }

    private record TargetAuthorization(ServerWorld world, BlockPos pos) { }
}
