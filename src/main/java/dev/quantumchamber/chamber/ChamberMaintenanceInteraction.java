package dev.quantumchamber.chamber;

import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.universe.DimensionRole;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * 只在伺服器核對當下世界身分，再提交 Origin 維護。
 * <p>M9 T6（spec 6.1.7、[D-43]、[D-44]、V32）：攻擊合金、艙門、控制器時——client 分支只經純函式 {@link #clientAttack} 回傳（非創造、非旁觀一律 PASS，能不能挖只由 server
 * 判斷）；server 分支在既有的 {@code ServerWorld} 檢查與非法封包 guard 之後，非創造、非旁觀的玩家交給 {@link SurvivalMining#onAttack}（取代生存模式一律回
 * {@code DISMANTLE_REQUIRES_CREATIVE} 的行為；key 保留）。創造模式的拆除路徑與字句不變。
 */
public final class ChamberMaintenanceInteraction {
    private ChamberMaintenanceInteraction() { }

    /**
     * 1.4.0 W5：排在其他模組之後（{@link SurvivalMining#AFTER_OTHER_MODS}）。client 與 server 是同一個登記，一起移：client 端這裡只在創造模式打控制器時回 SUCCESS
     * （把開始挖送給 server），其他一律 PASS；別的模組在 client 端先回 SUCCESS 時封包照樣送出，回 FAIL 時不送，等於那個模組不讓打。
     */
    public static void initialize() {
        AttackBlockCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, SurvivalMining.AFTER_OTHER_MODS);
        AttackBlockCallback.EVENT.register(SurvivalMining.AFTER_OTHER_MODS, (player, world, hand, pos, direction) -> attack(player, world, pos));
    }

    public static ActionResult toggleEnabled(ServerWorld world, BlockPos pos, PlayerEntity player) {
        OriginContext context = resolve(world, pos, player);
        if (context == null) return result(player, false, Message.IDENTITY_REQUIRED);
        boolean enabled = !context.record().enabled();
        if (!context.lifecycle().setOriginEnabled(context.authority(), enabled)) {
            // M7 spec §9.1：回程停止尚未持久時不回報完成；停用已登記則等收尾，啟用則暫不放行。
            var registry = ChamberRegistryState.get(world.getServer()).registry();
            var after = registry.records().get(context.record().chamberUuid());
            if (after != null && !enabled && !after.enabled())
                return result(player, false, Message.DISABLE_PENDING);
            if (after != null && enabled && !after.enabled() && !ChamberCollapsePort.roots().permitsEnable(registry, after.chamberUuid()))
                return result(player, false, Message.ENABLE_PENDING);
            return result(player, false, Message.IDENTITY_CHANGED);
        }
        // 管理停用也經過同一返還交易；高電位不解除艙體保護。
        new ChamberRedstoneService().onLoad(world, pos);
        return result(player, true, enabled ? Message.ENABLED : Message.DISABLED);
    }

    private static ActionResult attack(PlayerEntity player, World world, BlockPos pos) {
        if (world.isClient) {
            var target = ClientTarget.of(world.getBlockState(pos));
            var controller = target == ClientTarget.CONTROLLER && world.getBlockEntity(pos) instanceof ChamberControllerBlockEntity entity ? entity : null;
            return clientAttack(player.isCreative(), player.isSpectator(), target, controller != null && controller.chamberUuid() != null,
                    controller == null ? ChamberInstanceKind.ORIGIN : controller.instanceKind());
        }
        if (!(world instanceof ServerWorld serverWorld)) return ActionResult.PASS;
        // 非法封包先交回原生 guard；非 PASS 會觸發 Fabric 座標同步，不能用它拒絕未載入遠端目標。
        if (player.getWorld() != world || !player.canInteractWithBlockAt(pos, 1.0)
                || pos.getY() >= world.getTopY() || !world.canPlayerModifyAt(player, pos)
                || !world.isChunkLoaded(pos)) return ActionResult.PASS;
        // M9 spec 6.1.7 閘門 2（[D-43]、[D-44]）：guard 之後才判斷（guard 之前讀方塊或回非 PASS 會對未載入或越界的格觸發同步載入）。非創造、非旁觀的玩家開始挖三種方塊
        // 一律交給 SurvivalMining.onAttack；Controller 不再一律回 DISMANTLE_REQUIRES_CREATIVE（之後那一行只剩旁觀會走到）。
        var target = world.getBlockState(pos);
        if (!player.isCreative() && !player.isSpectator() && SurvivalMining.isChamberBlock(target)) return SurvivalMining.onAttack(serverWorld, pos, target, player);
        if (!target.isOf(ModBlocks.CHAMBER_CONTROLLER)) return ActionResult.PASS;
        var role = DimensionRole.fromVanillaKey(world.getRegistryKey());
        var state = ChamberRegistryState.get(serverWorld.getServer());
        var entity = world.getBlockEntity(pos);
        if (state.loadError().isEmpty() && role.isPresent()
                && entity instanceof ChamberControllerBlockEntity controller
                && controller.chamberUuid() == null && controller.instanceKind() == ChamberInstanceKind.ORIGIN
                && state.registry().bodyAt(role.get(), pos).isEmpty()) return ActionResult.PASS;
        // M9 T6 起只剩旁觀走到這裡（非創造、非旁觀已交給 SurvivalMining.onAttack）；字句與 key 照舊。
        if (!player.isCreative() || player.isSpectator()) {
            return result(player, false, Message.DISMANTLE_REQUIRES_CREATIVE);
        }
        OriginContext context = resolve(serverWorld, pos, player);
        if (context == null) return result(player, false, Message.DISMANTLE_IDENTITY_MISMATCH);
        if (context.record().powerState() != ChamberPowerState.OFF
                || !ChamberProtectionService.get().mayMutate(serverWorld, pos)) {
            return result(player, false, Message.DISMANTLE_NOT_RETURNED);
        }
        boolean removed = context.lifecycle().dismantleOrigin(context.authority(), () ->
                ChamberProtectionService.get().authorizedMutation(serverWorld, pos, () -> serverWorld.removeBlock(pos, false)));
        // 非 PASS 取消原生後續 break，避免同一輸入再執行第二次 mutation。
        return result(player, removed, removed ? Message.DISMANTLED : Message.DISMANTLE_FAILED);
    }

    /**
     * M9 V32（spec 6.1.7 第 4 點、[D-43]）：client 端的攻擊判斷（純函式；client 分支只經這裡回傳，由 {@code M9ClientAttackTest} 的行為案驗證）。輸入只有遊戲模式、是否旁觀、
     * 方塊種類與 client 端看到的 Controller 資料：
     * <ul>
     * <li>不是三種方塊：PASS（照原版）。</li>
     * <li>旁觀：FAIL（原版 client 對旁觀在呼叫 callback 之前就限制挖掘，這一列走不到）。</li>
     * <li>非創造、非旁觀：一律 PASS，不看 client 端的 Controller 資料（之後加了 block entity 同步也不變）；能不能挖只由 server 的閘門 2、3 判斷。client 回非 PASS 時生存模式
     *     永遠進不了挖掘狀態（Fabric 原始碼、javap，spec 6.1.7 第 4 點）。</li>
     * <li>創造模式：與 M8 相同：Controller 帶 chamber UUID 或不是 ORIGIN 時 SUCCESS（送開始挖給 server 的拆除），其他 PASS。</li>
     * </ul>
     */
    static ActionResult clientAttack(boolean creative, boolean spectator, ClientTarget target, boolean controllerHasChamber, ChamberInstanceKind controllerKind) {
        if (target == ClientTarget.OTHER) return ActionResult.PASS;
        if (spectator) return ActionResult.FAIL;
        if (!creative) return ActionResult.PASS;
        return target == ClientTarget.CONTROLLER && (controllerHasChamber || controllerKind != ChamberInstanceKind.ORIGIN) ? ActionResult.SUCCESS : ActionResult.PASS;
    }

    /** {@link #clientAttack} 的方塊種類（client 端看到的方塊）。 */
    enum ClientTarget {
        ALLOY, BULKHEAD, CONTROLLER, OTHER;

        static ClientTarget of(BlockState state) {
            if (state.isOf(ModBlocks.ADAPTIVE_ALLOY)) return ALLOY;
            if (state.isOf(ModBlocks.QUANTUM_BULKHEAD)) return BULKHEAD;
            if (state.isOf(ModBlocks.CHAMBER_CONTROLLER)) return CONTROLLER;
            return OTHER;
        }
    }

    /** 原艙身分核對（創造模式拆除與 M9 生存拆除 {@code SurvivalMining} 共用）：不成立時 null。 */
    static OriginContext resolve(ServerWorld world, BlockPos pos, PlayerEntity player) {
        if (player.isSpectator() || player.getWorld() != world || !world.getBlockState(pos).isOf(ModBlocks.CHAMBER_CONTROLLER)) return null;
        var role = DimensionRole.fromVanillaKey(world.getRegistryKey());
        var state = ChamberRegistryState.get(world.getServer());
        if (role.isEmpty() || state.loadError().isPresent() || world.getServer().getWorld(world.getRegistryKey()) != world) return null;
        if (!(world.getBlockEntity(pos) instanceof ChamberControllerBlockEntity controller)
                || controller.isRemoved() || controller.getWorld() != world || !controller.getPos().equals(pos)
                || controller.chamberUuid() == null || controller.instanceKind() != ChamberInstanceKind.ORIGIN
                || !controller.getCachedState().isOf(ModBlocks.CHAMBER_CONTROLLER)) return null;
        var facing = world.getBlockState(pos).get(ChamberControllerBlock.FACING);
        if (controller.getCachedState().get(ChamberControllerBlock.FACING) != facing) return null;
        var record = state.registry().findOrigin(world.getRegistryKey().getValue(), role.get(), new ChamberFrame(pos, facing)).orElse(null);
        if (record == null || record.destroyed() || record.instanceKind() != ChamberInstanceKind.ORIGIN
                || !record.chamberUuid().equals(controller.chamberUuid())) return null;
        var authority = new ChamberOriginAuthority(controller.chamberUuid(), world.getRegistryKey().getValue(), role.get(),
                pos, facing, controller.instanceKind());
        return new OriginContext(controller, record, authority, new ChamberLifecycleService(state.registry()));
    }

    /** M7 T7-2（T4 Phase A M8 交 T7；設計稿 8.1）：回傳值不變，actionbar 改成 translatable（不帶參數；zh_tw 沿用原本的字句）。 */
    private static ActionResult result(PlayerEntity player, boolean accepted, Message message) {
        player.sendMessage(Text.translatable(message.key()), true);
        return accepted ? ActionResult.SUCCESS : ActionResult.FAIL;
    }

    /** 維護與拆除的提示（{@code message.quantumchamber.maintenance.*}；兩份 locale 同 key，JUnit {@code M7HomeFeedbackTest} 核）。 */
    enum Message {
        IDENTITY_REQUIRED("identity_required"),
        DISABLE_PENDING("disable_pending"),
        ENABLE_PENDING("enable_pending"),
        IDENTITY_CHANGED("identity_changed"),
        ENABLED("enabled"),
        DISABLED("disabled"),
        DISMANTLE_REQUIRES_CREATIVE("dismantle_requires_creative"),
        DISMANTLE_IDENTITY_MISMATCH("dismantle_identity_mismatch"),
        DISMANTLE_NOT_RETURNED("dismantle_not_returned"),
        DISMANTLED("dismantled"),
        DISMANTLE_FAILED("dismantle_failed");

        private final String key;

        Message(String suffix) { this.key = "message.quantumchamber.maintenance." + suffix; }

        String key() { return key; }
    }

    record OriginContext(ChamberControllerBlockEntity controller, ChamberRecord record,
            ChamberOriginAuthority authority, ChamberLifecycleService lifecycle) { }
}
