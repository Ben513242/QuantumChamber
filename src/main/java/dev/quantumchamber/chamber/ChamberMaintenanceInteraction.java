package dev.quantumchamber.chamber;

import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.universe.DimensionRole;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** 只在伺服器核對當下世界身分，再提交 Origin 維護。 */
public final class ChamberMaintenanceInteraction {
    private ChamberMaintenanceInteraction() { }

    public static void initialize() {
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> attack(player, world, pos));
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
            if (!world.getBlockState(pos).isOf(ModBlocks.CHAMBER_CONTROLLER)) return ActionResult.PASS;
            if (player.isSpectator()) return ActionResult.FAIL;
            return world.getBlockEntity(pos) instanceof ChamberControllerBlockEntity controller
                    && (controller.chamberUuid() != null || controller.instanceKind() != ChamberInstanceKind.ORIGIN)
                    ? ActionResult.SUCCESS : ActionResult.PASS;
        }
        if (!(world instanceof ServerWorld serverWorld)) return ActionResult.PASS;
        // 非法封包先交回原生 guard；非 PASS 會觸發 Fabric 座標同步，不能用它拒絕未載入遠端目標。
        if (player.getWorld() != world || !player.canInteractWithBlockAt(pos, 1.0)
                || pos.getY() >= world.getTopY() || !world.canPlayerModifyAt(player, pos)
                || !world.isChunkLoaded(pos)) return ActionResult.PASS;
        if (!world.getBlockState(pos).isOf(ModBlocks.CHAMBER_CONTROLLER)) return ActionResult.PASS;
        var role = DimensionRole.fromVanillaKey(world.getRegistryKey());
        var state = ChamberRegistryState.get(serverWorld.getServer());
        var entity = world.getBlockEntity(pos);
        if (state.loadError().isEmpty() && role.isPresent()
                && entity instanceof ChamberControllerBlockEntity controller
                && controller.chamberUuid() == null && controller.instanceKind() == ChamberInstanceKind.ORIGIN
                && state.registry().findAt(role.get(), pos).isEmpty()) return ActionResult.PASS;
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

    private static OriginContext resolve(ServerWorld world, BlockPos pos, PlayerEntity player) {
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

    private record OriginContext(ChamberControllerBlockEntity controller, ChamberRecord record,
            ChamberOriginAuthority authority, ChamberLifecycleService lifecycle) { }
}
