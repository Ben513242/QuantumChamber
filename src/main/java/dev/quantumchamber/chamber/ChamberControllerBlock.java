package dev.quantumchamber.chamber;

import com.mojang.serialization.MapCodec;
import dev.quantumchamber.registry.ModBlocks;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.ItemActionResult;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.util.math.random.Random;
import org.jetbrains.annotations.Nullable;

public final class ChamberControllerBlock extends BlockWithEntity implements BlockEntityProvider {
    public static final MapCodec<ChamberControllerBlock> CODEC = createCodec(ChamberControllerBlock::new);
    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
    /**
     * M9 燈號（spec 5.3、1.5.1）：0 熄滅、1 待機、2 就緒、3 旅程中、4 通道開、5 Dead Chamber。舊存檔沒有這個屬性，讀入時是預設的 0。
     * 只影響模型與光照；比較器仍讀 block entity 的 {@code ChamberState}。原版 {@code IntProperty}（spec [D-16]）。值的意義與上限在 {@link ChamberLamp}；
     * 只由 {@code ChamberPowerCoordinator.writeLamp} 寫（{@code M9AppearanceWriteGuardTest} 守門）。
     */
    public static final IntProperty LAMP = IntProperty.of("lamp", ChamberLamp.OFF, ChamberLamp.DEAD);
    /**
     * lamp 0～5 的光照（spec 5.4 初值；T7 截圖確認時可調）：熄滅不發光，其他依序 6、9、12、15，Dead Chamber 3。長度必須等於 {@link #LAMP} 的值數（審查 T1 Q-M5）：
     * 下方的 static 區塊在 class 載入時就核對，不等到算光照時才丟陣列越界。
     */
    private static final int[] LAMP_LUMINANCE = {0, 6, 9, 12, 15, 3};

    static {
        if (LAMP_LUMINANCE.length != LAMP.getValues().size())
            throw new IllegalStateException("LAMP_LUMINANCE 的長度 " + LAMP_LUMINANCE.length + " 必須等於 lamp 的值數 " + LAMP.getValues().size());
    }
    private static final int REFRESH_DELAY_TICKS = 20;
    private static final ChamberRedstoneService REDSTONE = new ChamberRedstoneService();

    public ChamberControllerBlock(AbstractBlock.Settings settings) {
        super(settings);
        setDefaultState(getDefaultState().with(FACING, net.minecraft.util.math.Direction.NORTH).with(LAMP, 0));
    }

    /** 依燈號的光照（M9 spec 5.4；{@code ModBlocks} 的 luminance）。 */
    public static int luminance(BlockState state) {
        return LAMP_LUMINANCE[state.get(LAMP)];
    }

    @Override
    protected MapCodec<? extends BlockWithEntity> getCodec() {
        return CODEC;
    }

    /** M9 spec 6.1.7「放置」（[D-37]）：只在原版維度放得下（所有遊戲模式）；其他維度回 null，server 端對放置者送 {@code m9.place_refused}。 */
    @Override
    public @Nullable BlockState getPlacementState(ItemPlacementContext context) {
        if (!SurvivalMining.placementAllowed(context)) return null;
        return getDefaultState().with(FACING, context.getHorizontalPlayerFacing().getOpposite());
    }

    /** M9 spec 6.1.7 閘門 1（維度閘門）：平行宇宙與走廊裡回 0（client 與 server 同樣算）；原版維度照原版（硬度、工具）。 */
    @Override
    protected float calcBlockBreakingDelta(BlockState state, PlayerEntity player, net.minecraft.world.BlockView world, BlockPos pos) {
        return SurvivalMining.gatedBreakingDelta(world, player, super.calcBlockBreakingDelta(state, player, world, pos));
    }

    @Override
    protected void appendProperties(StateManager.Builder<net.minecraft.block.Block, BlockState> builder) {
        builder.add(FACING, LAMP);
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.MODEL;
    }

    @Override
    public @Nullable BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new ChamberControllerBlockEntity(pos, state);
    }

    /**
     * G1 spec 3.2：不蹲下、主手拿望遠鏡右鍵是查看。server 端經 {@link ChamberStatusPort} 送報告（chamber 不 import status，D-9），一律回「已處理」：
     * 原版就不再呼叫 {@link #onUse}，門不動、旅程中也不結束旅程，望遠鏡也不舉起來。client 端不呼叫任何 server 的東西，回傳和 server 端相同。
     * <p>主手以外、不是望遠鏡、蹲下：照舊交給 {@code onUse}（原版只在主手而且回 {@code PASS_TO_DEFAULT_BLOCK_INTERACTION} 時呼叫它）。蹲下而且手上有東西時原版根本不呼叫
     * 這個方法，這裡的蹲下判斷只是防禦。走廊入口艙的控制器也走這裡：讀取只回一行，不呼叫 {@code SessionEntranceDoorService.tryToggle}。
     * 例外由 port 的實作在最外層整段接住（讀碼勘誤第 23 點），這裡不另外包。
     */
    @Override
    protected ItemActionResult onUseWithItem(ItemStack stack, BlockState state, World world, BlockPos pos,
                                             PlayerEntity player, Hand hand, BlockHitResult hit) {
        if (hand != Hand.MAIN_HAND || !stack.isOf(Items.SPYGLASS) || player.isSneaking()) {
            return ItemActionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (world.isClient) return ItemActionResult.SUCCESS;
        if (world instanceof ServerWorld serverWorld && player instanceof ServerPlayerEntity serverPlayer
                && !player.isSpectator()) {
            ChamberStatusPort.get().click(serverPlayer, serverWorld, pos);
        }
        return ItemActionResult.SUCCESS;
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player,
                                 BlockHitResult hit) {
        if (world.isClient) return ActionResult.SUCCESS;
        if (!(world instanceof ServerWorld serverWorld)) return ActionResult.FAIL;
        if (player.isSpectator()) return ActionResult.FAIL;
        if (player.isSneaking() && dev.quantumchamber.corridor.SessionSpaceProtection.isProtected(serverWorld,pos)) return ActionResult.FAIL;
        var entrance = dev.quantumchamber.corridor.SessionEntranceDoorService.tryToggle(serverWorld,pos);
        if (entrance.isPresent()) {
            player.sendMessage(Text.translatable(entrance.get().messageKey()),true);
            return entrance.get().changed() ? ActionResult.SUCCESS : ActionResult.FAIL;
        }
        if (player.isSneaking() && player.getMainHandStack().isEmpty() && player.getOffHandStack().isEmpty()) {
            return ChamberMaintenanceInteraction.toggleEnabled(serverWorld, pos, player);
        }
        var view = new WorldChamberBlockView(world);
        var frame = new ChamberFrame(pos, state.get(FACING));
        if (!new ChamberDetector().validate(view, frame).valid()) return ActionResult.FAIL;
        // M5 塌縮流程的攔截在 toggle 裡、門切換之前（spec §7.3）：處理了（INTERCEPTED）視同已切換，照常顯示門切換的訊息；被拒（REFUSED）時門不變、不顯示門切換的訊息。
        var toggled = WorldChamberDoorAdapter.toggle(serverWorld, view, frame, player);
        if (toggled == WorldChamberDoorAdapter.Result.REFUSED) {
            // M8 spec 第 10 節：一般門的通道開著時，門由 session 管、這次不切換；他按的是 Controller，所以告訴他艙體的狀態。
            if (ChamberSessions.localPresence(serverWorld, pos) == ChamberSessionGateway.Presence.PASSAGE && ChamberSessions.gateway().exploreTrip(serverWorld, pos))
                player.sendMessage(Text.translatable(M7HomeFeedback.controllerPassageKey(ChamberInstanceKind.PROJECTION, true)), true);
            return ActionResult.FAIL;
        }
        if (toggled != WorldChamberDoorAdapter.Result.TOGGLED && toggled != WorldChamberDoorAdapter.Result.INTERCEPTED) {
            if (world.getBlockEntity(pos) instanceof ChamberControllerBlockEntity controller && controller.activationBlocked()) {
                player.sendMessage(Text.translatable("message.quantumchamber.controller.door_fault"), true);
            }
            return ActionResult.FAIL;
        }
        // M8 T15（人工 smoke H05）：這次親手關門時 session manager 已送出在地提示（chamber_busy；M8 spec D-26 的 dead_chamber、entry_unverified），就不再送艙體狀態的
        // 字句，否則提示會被蓋掉。只有同一位玩家、同一個 tick 剛送出的提示才成立；開門與沒有提示的關門，下面的字句不變。
        if (ChamberSessions.gateway().consumeClosedDoorNotice(serverWorld, player)) return ActionResult.SUCCESS;
        // M9 spec 3.3（[D-27]）：門切換的延後刷新在同一個 tick 出發被拒時，不送艙體字句（例如「條件已齊，等待啟動。」，會把被拒提示蓋掉）；這位玩家沒有由協調器收到時，
        // 改對他送一則被拒提示。
        if (StartRejectionNotices.controllerClicked(serverWorld, pos, player)) return ActionResult.SUCCESS;
        if (world.getBlockEntity(pos) instanceof ChamberControllerBlockEntity controller) {
            Text message = !controller.wasPowered() ? Text.translatable("message.quantumchamber.controller.unpowered")
                    : switch (controller.chamberState()) {
                        case INVALID -> Text.translatable("message.quantumchamber.controller.invalid");
                        case IDLE -> Text.translatable("message.quantumchamber.controller.idle");
                        case READY -> Text.translatable("message.quantumchamber.controller.ready");
                        case ARMED -> Text.translatable("message.quantumchamber.controller.armed");
                        // M5 spec §10.7：比較器 15（PASSAGE_READY、已供電、enabled）。spec 沒有定字句：依上面各狀態的寫法描述艙體的狀態，「量子通道已開啟」同 §10.8；
                        // 新的 M5 訊息一律是 translatable（plan Global Constraints）。
                        // M7 T7-2（設計稿 8.1，報告 D5）：投影 B 的 Controller 在回程的 PASSAGE 另給一個 key（M5 的「原艙維持封鎖」對 B 不正確）；原艙照舊。
                        // M8 T10：一般門開的通道另有字句。剛凍結結案、門還沒改的時候也會走到這裡，所以只看旅程的種類。
                        case PASSAGE -> Text.translatable(M7HomeFeedback.controllerPassageKey(controller.instanceKind(), ChamberSessions.gateway().exploreTrip(serverWorld, pos)));
                    };
            player.sendMessage(message, true);
        }
        return ActionResult.SUCCESS;
    }

    @Override
    protected void onBlockAdded(BlockState state, World world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onBlockAdded(state, world, pos, oldState, notify);
        if (world instanceof ServerWorld serverWorld) scheduleRefresh(serverWorld, pos);
    }

    @Override
    protected void neighborUpdate(
            BlockState state, World world, BlockPos pos, net.minecraft.block.Block sourceBlock, BlockPos sourcePos, boolean notify) {
        super.neighborUpdate(state, world, pos, sourceBlock, sourcePos, notify);
        if (world instanceof ServerWorld serverWorld) {
            REDSTONE.onNeighborUpdate(serverWorld, pos);
            scheduleRefresh(serverWorld, pos);
        }
    }

    @Override
    protected void scheduledTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        if (!world.getBlockState(pos).isOf(ModBlocks.CHAMBER_CONTROLLER)
                || !(world.getBlockEntity(pos) instanceof ChamberControllerBlockEntity controller)
                || controller.isRemoved() || controller.getWorld() != world) return;
        refreshState(world, pos);
        scheduleRefresh(world, pos);
        ChamberGlowEmitter.emit(world, pos);
        // M9 T6A（spec 文末修訂 R-8）：燈號 3、4 時的艙心能量柱；在刷新之後，看到的是這一次剛寫好的燈號。
        ChamberColumnEmitter.emit(world, pos);
    }

    @Override
    protected boolean hasComparatorOutput(BlockState state) {
        return true;
    }

    @Override
    protected int getComparatorOutput(BlockState state, World world, BlockPos pos) {
        return world.getBlockEntity(pos) instanceof ChamberControllerBlockEntity controller
                ? ChamberStatusSignal.forState(controller.chamberState())
                : 0;
    }

    public static void refreshState(ServerWorld world, BlockPos pos) {
        REDSTONE.refreshState(world, pos);
    }

    public static void scheduleRefresh(ServerWorld world, BlockPos pos) {
        world.scheduleBlockTick(pos, ModBlocks.CHAMBER_CONTROLLER, REFRESH_DELAY_TICKS);
    }
}
