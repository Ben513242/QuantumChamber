package dev.quantumchamber.chamber;

import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.universe.DimensionRole;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * M9 生存挖掘與放置（spec 6.1.7、[D-36]、[D-37]、[D-40]、[D-43]、[D-44]）。
 *
 * <p><b>「沒通電、沒在使用中」的定義</b>（{@link #permits}，全部成立才挖得動、掉回方塊）：(1) 挖的人不是創造模式；(2) 方塊是合金、艙門或控制器；(3) 所在世界是原版維度
 * （平行宇宙與走廊一律否：投影艙一律挖不動，不依賴保護索引）；(4) server 已附掛健康的 chamber registry（不沿用 {@code mayMutate} 在沒有附掛時放行的行為）；(5)
 * {@code ChamberProtectionService.mayMutate} 為真（不是任何已登記原艙的艙體格，或該艙 OFF、本 instance 已核對、ORIGIN、沒有 destroyed）；(6) 是已登記原艙的艙體格時，
 * 先確認該艙 Controller 的供電鄰域已載入（未載入時不成立，不讀紅石、不載入 chunk），再要求 Controller 此刻沒有紅石輸入；(7) 挖已登記原艙的控制器另要
 * {@code ChamberCollapsePort.roots().permitsRemoval}。
 * <p>艙體格是外殼面（外殼、門、控制器；高階艙另加外裝甲，{@code ChamberRegistry.bodyAt}）。1.3.3 S2：放在艙內 5×5×5 的合金、艙門、控制器不是艙體自己的方塊，有電時也挖得動。
 *
 * <p><b>閘門</b>：
 * <ol>
 * <li>維度閘門：三種方塊的 {@code calcBlockBreakingDelta} 經 {@link #gatedBreakingDelta}，非原版維度回 0（client 與 server 同樣算）。</li>
 * <li>開始挖（server 的 {@code AttackBlockCallback}，{@code ChamberMaintenanceInteraction.attack} 在既有的非法封包 guard 之後呼叫 {@link #onAttack}）：非原版維度 FAIL＋
 *     {@code m9.mine_refused_projection}；原版維度定義成立 PASS（讓原版的挖掘開始），不成立 FAIL＋{@code m9.mine_refused}。</li>
 * <li>挖完（{@code PlayerBlockBreakEvents.BEFORE}，{@link #beforeBreak}；Fabric 注入在 {@code tryBreakBlock} 的 {@code onBreak} 之前，回 false 時不扣耐久、不掉落）：
 *     再判一次（挖的期間可能重新供電），不成立就取消並送提示。已登記原艙的控制器在這裡走生存拆除（{@link #dismantleSurvival}）：重用創造模式拆除的
 *     {@code ChamberLifecycleService.dismantleOrigin}（先查 OFF 與 {@code permitsRemoval}、再在授權內移除），成功後依 {@code canHarvest} 掉落控制器（掉落表不帶 block entity
 *     資料），然後回 false 取消原版的第二次移除（不走「原版移除加事後清 registry」）。</li>
 * </ol>
 * 放置：三種方塊的 {@code getPlacementState} 經 {@link #placementAllowed}，非原版維度回 null（所有遊戲模式），server 端對放置者送 {@code m9.place_refused}。
 */
public final class SurvivalMining {
    /**
     * 1.4.0 W5：開始挖與挖完的監聽器排在預設階段之後。拆控制器是在事件裡就做完的，所以要讓其他模組（領地保護）先決定要不要擋；它們回絕時 Fabric 不會再呼叫這裡。
     * 回絕或搶先回 SUCCESS 都會取消原版的挖掘，不會因此挖得動；有電時的保護在 {@code WorldSetBlockStateMixin}，不靠這兩個事件。
     */
    static final Identifier AFTER_OTHER_MODS = Identifier.of("quantumchamber", "after_other_mods");

    private SurvivalMining() {}

    /** 註冊挖完的閘門（{@code QuantumSuperpositionMod} 在 mod 初始化時呼叫）。 */
    public static void initialize() {
        PlayerBlockBreakEvents.BEFORE.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER_OTHER_MODS);
        PlayerBlockBreakEvents.BEFORE.register(AFTER_OTHER_MODS, SurvivalMining::beforeBreak);
    }

    /** 定義第 2 點：合金、艙門或控制器（基岩維持原版）。 */
    static boolean isChamberBlock(BlockState state) {
        return state.isOf(ModBlocks.ADAPTIVE_ALLOY) || state.isOf(ModBlocks.QUANTUM_BULKHEAD) || state.isOf(ModBlocks.CHAMBER_CONTROLLER);
    }

    /** 定義第 3 點：原版維度（主世界、地獄、終界；{@code DimensionRole.fromVanillaKey} 有值）。 */
    static boolean vanillaDimension(World world) {
        return DimensionRole.fromVanillaKey(world.getRegistryKey()).isPresent();
    }

    /**
     * 閘門 1（維度閘門）：三種方塊的 {@code calcBlockBreakingDelta}。{@code world} 不是平行宇宙或走廊時回原版算出的 {@code vanilla}，否則回 0。{@code world} 不是 {@link World}
     * 時以玩家所在的世界判斷。client 與 server 以同一個維度 key 算出同樣的結果。
     */
    static float gatedBreakingDelta(BlockView world, PlayerEntity player, float vanilla) {
        World where = world instanceof World w ? w : player.getWorld();
        return vanillaDimension(where) ? vanilla : 0.0F;
    }

    /**
     * 放置閘門（spec 6.1.7「放置」、[D-37]）：三種方塊的 {@code getPlacementState}。原版維度回 true（照常放）；其他維度回 false（{@code getPlacementState} 回 null，放置失敗、
     * 物品不消耗；所有遊戲模式），server 端對放置的玩家送 {@code m9.place_refused}。投影寫入與指令走 {@code setBlockState}，不經這裡。
     */
    static boolean placementAllowed(ItemPlacementContext context) {
        if (vanillaDimension(context.getWorld())) return true;
        if (!context.getWorld().isClient && context.getPlayer() instanceof ServerPlayerEntity player) M9Feedback.actionbar(player, M9Feedback.Message.PLACE_REFUSED);
        return false;
    }

    /**
     * 定義（純函式；見類別說明的第 1～7 點）。世界的讀取由呼叫端交進來：紅石只在供電鄰域已載入時才讀，{@code permitsRemoval} 只在挖已登記原艙的控制器時才讀。
     *
     * @param creative 挖的人是創造模式（定義只描述非創造模式；創造模式照舊，不經這裡）
     * @param chamberBlock 方塊是合金、艙門或控制器
     * @param vanillaDimension 所在世界是原版維度
     * @param registryHealthy server 已附掛健康的 chamber registry
     * @param mayMutate {@code ChamberProtectionService.mayMutate(world, pos)}
     * @param insideRegistered 這一格是某座已登記原艙的艙體格（定義第 5 點的 (b)；艙內 5×5×5 不算）
     * @param neighborhoodLoaded 那座原艙 Controller 的供電鄰域已載入（{@code ChamberRedstoneService.powerNeighborhoodLoaded}）
     * @param redstoneInput 那座原艙 Controller 此刻有紅石輸入
     * @param registeredController 這一格是那座已登記原艙的控制器
     * @param permitsRemoval {@code ChamberCollapsePort.roots().permitsRemoval}
     */
    static boolean permits(boolean creative, boolean chamberBlock, boolean vanillaDimension, boolean registryHealthy, boolean mayMutate,
                           boolean insideRegistered, BooleanSupplier neighborhoodLoaded, BooleanSupplier redstoneInput,
                           boolean registeredController, BooleanSupplier permitsRemoval) {
        if (creative || !chamberBlock) return false;
        if (!vanillaDimension) return false;
        if (!registryHealthy) return false;
        if (!mayMutate) return false;
        if (insideRegistered) {
            if (!neighborhoodLoaded.getAsBoolean()) return false;
            if (redstoneInput.getAsBoolean()) return false;
        }
        return !registeredController || permitsRemoval.getAsBoolean();
    }

    /** 在 {@code world} 的 {@code pos} 讀定義需要的事實，交給 {@link #permits}。只讀已載入的 chunk、已發布的 registry 與 journal，不載入 chunk。 */
    static boolean permitsMining(ServerWorld world, BlockPos pos, BlockState state, PlayerEntity player) {
        var protection = ChamberProtectionService.get();
        var registry = protection.attachedRegistry(world).orElse(null);
        boolean healthy = registry != null && ChamberRegistryState.get(world.getServer()).loadError().isEmpty();
        var role = DimensionRole.fromVanillaKey(world.getRegistryKey());
        var covering = registry == null || role.isEmpty() ? null : registry.bodyAt(role.get(), pos).orElse(null);
        boolean registeredController = covering != null && state.isOf(ModBlocks.CHAMBER_CONTROLLER) && covering.anchorPos().equals(pos);
        return permits(player.isCreative(), isChamberBlock(state), role.isPresent(), healthy, protection.mayMutate(world, pos), covering != null,
                () -> ChamberRedstoneService.powerNeighborhoodLoaded(world, covering.anchorPos()),
                () -> world.isReceivingRedstonePower(covering.anchorPos()),
                registeredController, () -> ChamberCollapsePort.roots().permitsRemoval(registry, covering.chamberUuid()));
    }

    /**
     * 閘門 2（開始挖，server）：{@code ChamberMaintenanceInteraction.attack} 在既有的 {@code ServerWorld} 檢查與非法封包 guard 之後，對非創造、非旁觀的玩家攻擊三種方塊時呼叫。
     * 每次開始挖送一則提示，不另去重（[D-44]）。
     */
    static ActionResult onAttack(ServerWorld world, BlockPos pos, BlockState state, PlayerEntity player) {
        if (!vanillaDimension(world)) {
            M9Feedback.actionbar(player, M9Feedback.Message.MINE_REFUSED_PROJECTION);
            return ActionResult.FAIL;
        }
        if (permitsMining(world, pos, state, player)) return ActionResult.PASS;
        M9Feedback.actionbar(player, M9Feedback.Message.MINE_REFUSED);
        return ActionResult.FAIL;
    }

    /**
     * 閘門 3（挖完，server，{@code PlayerBlockBreakEvents.BEFORE}）：非創造玩家挖完三種方塊時再判一次。不成立回 false（不扣耐久、不掉落）並送 {@code m9.mine_refused}
     * （照 spec 6.1.7 閘門 3 的字面；非原版維度也是定義第 3 點不成立而送這一則，那裡的挖掘速度是 0，正常走不到）。成立時，已登記原艙的控制器走生存拆除（一律回 false），
     * 其他照原版移除、依掉落表掉落。
     */
    static boolean beforeBreak(World world, PlayerEntity player, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity) {
        if (player.isCreative() || !isChamberBlock(state) || !(world instanceof ServerWorld serverWorld)) return true;
        if (!permitsMining(serverWorld, pos, state, player)) {
            M9Feedback.actionbar(player, M9Feedback.Message.MINE_REFUSED);
            return false;
        }
        if (!state.isOf(ModBlocks.CHAMBER_CONTROLLER) || ChamberProtectionService.get().originAt(serverWorld, pos).isEmpty()) return true;
        return dismantleSurvival(serverWorld, pos, state, blockEntity, player);
    }

    /**
     * 生存拆除（spec 6.1.7 第 5 點）：與創造模式拆除相同的身分核對（{@code ChamberMaintenanceInteraction.resolve}），再經 {@code ChamberLifecycleService.dismantleOrigin}
     * （先查 OFF 與 {@code permitsRemoval}，再在授權內移除 Controller；被拒時世界與 registry 都不變，不留孤兒紀錄）。成功後依 {@code canHarvest} 以掉落表掉落控制器
     * （不帶 block entity 資料；石鎬不掉落），被拒時送 {@code m9.mine_refused}。一律回 false：取消原版的第二次移除（比照創造模式拆除「非 PASS 取消原生後續 break」）。
     */
    private static boolean dismantleSurvival(ServerWorld world, BlockPos pos, BlockState state, @Nullable BlockEntity blockEntity, PlayerEntity player) {
        var context = ChamberMaintenanceInteraction.resolve(world, pos, player);
        boolean removed = context != null && context.lifecycle().dismantleOrigin(context.authority(), () ->
                ChamberProtectionService.get().authorizedMutation(world, pos, () -> world.removeBlock(pos, false)));
        if (!removed) {
            M9Feedback.actionbar(player, M9Feedback.Message.MINE_REFUSED);
            return false;
        }
        if (player.canHarvest(state)) Block.dropStacks(state, world, pos, blockEntity, player, player.getMainHandStack());
        return false;
    }
}
