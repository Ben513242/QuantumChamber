package dev.quantumchamber.gametest;

import com.mojang.authlib.GameProfile;
import com.sun.jna.Platform;
import dev.quantumchamber.persistence.PlayerCheckpointStore;
import dev.quantumchamber.persistence.PlayerRecoveryCheckpoint;
import dev.quantumchamber.persistence.PlayerRecoveryCheckpointAccess;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionSemantics;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.registry.ModEffects;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtInt;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.corridor.CorridorGeometry;
import dev.quantumchamber.corridor.SessionEntranceDoorService;
import java.util.Set;
import java.util.List;
import java.util.Map;

public final class M2CorridorGameTests implements FabricGameTest {
    /** 捕捉入場消耗／重設正式藥效；全程使用原生飲用及玩家 inventory。 */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task8_native_drink",tickLimit=100000)
    public void native_drink_retains_effect_and_milk_returns_whole_cohort_windows(TestContext context) {
        // Linux spec 5.3：在支援原生 checkpoint 的平台都真跑（名稱的 _windows 只代表需要原生 checkpoint）。
        if(!NativeCheckpointCases.begin(context)) return;
        var fixture=new NativeEntry(context,2,Direction.NORTH,false);
        var before=new java.util.HashMap<UUID,NbtCompound>();
        for(var connection : fixture.players) {
            var player=connection.player();
            drink(context,player,net.minecraft.component.type.PotionContentsComponent.createStack(net.minecraft.item.Items.POTION,
                    dev.quantumchamber.registry.ModPotions.QUANTUM_STATE));
            context.assertEquals(3600,player.getStatusEffect(ModEffects.QUANTUM_STATE).getDuration(),"正式藥水3600 ticks");
            before.put(player.getUuid(),((NbtCompound)player.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt()).copy());
        }
        context.waitAndRun(2,fixture::power);
        when(context,3,() -> fixture.record()!=null,armingTick -> {
            context.assertEquals(SessionState.ARMING,fixture.record().state(),"正式藥水先持久ARMING才移動");
            context.assertEquals(SessionSemantics.LATERAL_BUFF_MAINTAINED,fixture.record().semantics(),"fresh正式飲用只建立新模式");
            context.assertTrue(!fixture.record().restoreEntryEffectOnReturn(),"fresh ARMING就採KEEP_CURRENT");
            fixture.players.forEach(connection -> nativeEffectTicks(connection.player(),7));
        when(context,armingTick+1,() -> fixture.record()!=null && fixture.record().state()==SessionState.SUPERPOSITION,tick -> {
            try {
            var initial=fixture.record();
            for(var connection : fixture.players) {
                var player=connection.player();
                context.assertTrue(player.getServerWorld()==fixture.target,"真固定world入場");
                context.assertTrue(player.hasStatusEffect(ModEffects.QUANTUM_STATE),"入場保留QuantumState");
                context.assertEquals(effectAfter(before.get(player.getUuid()),7),player.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt(),
                        "ARMING後7次原生playerTick：完整效果NBT不可重設或移除");
                player.playerTick();
                context.assertEquals(3592,player.getStatusEffect(ModEffects.QUANTUM_STATE).getDuration(),"一次原生playerTick只減一");
            }
            var first=fixture.players.getFirst().player();
            drink(context,first,new net.minecraft.item.ItemStack(net.minecraft.item.Items.MILK_BUCKET));
            context.assertTrue(!first.hasStatusEffect(ModEffects.QUANTUM_STATE),"vanilla milk移除真Buff");
            when(context,tick+1,fixture::returning,returnTick -> {
                context.assertTrue(!fixture.record().restoreEntryEffectOnReturn(),"milk全組KEEP_CURRENT返還");
                context.assertEquals(initial.participants().size(),fixture.record().participants().size(),"凍結完整cohort");
                when(context,returnTick+1,() -> fixture.record()==null && dev.quantumchamber.chamber.ChamberSessions.gateway()
                        .presence(fixture.server,initial.chamberUuid())==dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE,idleTick -> {
                    assertHighIdle(fixture,initial.sessionUuid());
                    context.assertTrue(!first.hasStatusEffect(ModEffects.QUANTUM_STATE),"返還不可退款milk已移除的效果");
                    context.assertEquals(3592,fixture.players.get(1).player().getStatusEffect(ModEffects.QUANTUM_STATE).getDuration(),"同行者效果不可退款或消耗");
                    for(var connection : fixture.players) drink(context,connection.player(),net.minecraft.component.type.PotionContentsComponent.createStack(
                            net.minecraft.item.Items.POTION,dev.quantumchamber.registry.ModPotions.QUANTUM_STATE));
                    when(context,idleTick+1,fixture::activeReady,reentryTick -> {
                        var second=fixture.record();
                        context.assertTrue(!initial.sessionUuid().equals(second.sessionUuid()),"HIGH再喝正式藥水必須新SID");
                        fixture.players.forEach(connection -> context.assertEquals(3600,connection.player().getStatusEffect(ModEffects.QUANTUM_STATE).getDuration(),
                                "正式3600再入場不改duration"));
                        org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK8_NATIVE_DRINK_MILK_HIGH_REENTRY sid={} nextSid={} before={} after={} elapsedNativeTicks=8 serverTicks={}",
                                initial.sessionUuid(),second.sessionUuid(),before,effectAfter(before.get(first.getUuid()),8),fixture.server.getTicks());
                        fixture.trustedTeardown(reentryTick+1,() -> { assertLowAndCreativeBreak(fixture); context.complete(); });
                    });
                });
            });
            } catch(RuntimeException | Error failure) { fixture.close(); throw failure; }
        });
        });
    }
    private static void nativeEffectTicks(ServerPlayerEntity player,int count) {
        // EmbeddedChannel 不經 NetworkIo 輪詢；呼叫相同原生 playerTick，明確計數效果 ticks。
        for(int i=0;i<count;i++) player.playerTick();
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task8_native_custom_expiry_single",tickLimit=100000)
    public void native_custom_single_expiry_returns_without_refund_windows(TestContext context) { nativeExpiry(context,1,false); }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task8_native_custom_hidden",tickLimit=100000)
    public void native_custom_hidden_continues_then_one_expiry_returns_two_windows(TestContext context) { nativeExpiry(context,2,true); }
    private static void nativeExpiry(TestContext context,int count,boolean hidden) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,count,Direction.EAST,false);
        fixture.players.forEach(connection -> customDrink(context,connection.player(),100,0));
        var first=fixture.players.getFirst().player();
        if(hidden) customDrink(context,first,3,2);
        var before=((NbtCompound)first.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt()).copy();
        context.assertEquals(hidden,before.contains("hidden_effect"),"native custom多劑飲用形成真hidden chain");
        context.waitAndRun(2,fixture::power);
        when(context,3,() -> fixture.record()!=null,armingTick -> {
            nativeEffectTicks(first,2);
            when(context,armingTick+1,fixture::activeReady,tick -> {
                try {
                    var sid=fixture.record().sessionUuid();
                    context.assertEquals(effectAfter(before,2),first.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt(),"入場完整hidden/current NBT只受2次原生tick影響");
                    nativeEffectTicks(first,1);
                    context.assertEquals(97,first.getStatusEffect(ModEffects.QUANTUM_STATE).getDuration(),"hidden接續沿用原生剩餘97tick");
                    context.assertEquals(0,first.getStatusEffect(ModEffects.QUANTUM_STATE).getAmplifier(),"較弱hidden仍有效，不能當作失效");
                    org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK8_NATIVE_CUSTOM_EFFECT_NBT sid={} hidden={} before={} entry={} continued={} elapsedNativeTicks=3",
                            sid,hidden,before,effectAfter(before,2),first.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt());
                    context.runAtTick(tick+1,() -> {
                        context.assertEquals(SessionState.SUPERPOSITION,fixture.record().state(),"hidden接續後整組仍active");
                        nativeEffectTicks(first,97);
                        context.assertTrue(!first.hasStatusEffect(ModEffects.QUANTUM_STATE),"只用100次原生tick自然到期");
                        when(context,tick+2,fixture::returning,returnTick -> {
                            context.assertTrue(!fixture.record().restoreEntryEffectOnReturn(),"任何人到期都KEEP_CURRENT全組返還");
                            when(context,returnTick+1,() -> fixture.record()==null && dev.quantumchamber.chamber.ChamberSessions.gateway()
                                    .presence(fixture.server,fixture.controller().chamberUuid())==dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE,idleTick -> {
                                try {
                                    assertHighIdle(fixture,sid);
                                    context.assertTrue(!first.hasStatusEffect(ModEffects.QUANTUM_STATE),"已過期效果不得退款");
                                    if(count==2) context.assertEquals(100,fixture.players.get(1).player().getStatusEffect(ModEffects.QUANTUM_STATE).getDuration(),"未到期同行效果完整保留");
                                    org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK8_NATIVE_CUSTOM_EXPIRY_OK sid={} cohort={} hidden={} before={} elapsedNativeTicks=100 serverTicks={}",
                                            sid,count,hidden,before,fixture.server.getTicks());
                                    fixture.power(); assertLowAndCreativeBreak(fixture); context.complete();
                                } finally { fixture.close(); }
                            });
                        });
                    });
                } catch(RuntimeException | Error failure) { fixture.close(); throw failure; }
            });
        });
    }
    private static void customDrink(TestContext context,ServerPlayerEntity player,int duration,int amplifier) {
        var stack=new net.minecraft.item.ItemStack(net.minecraft.item.Items.POTION);
        stack.set(net.minecraft.component.DataComponentTypes.POTION_CONTENTS,new net.minecraft.component.type.PotionContentsComponent(
                Optional.empty(),Optional.empty(),List.of(new StatusEffectInstance(ModEffects.QUANTUM_STATE,duration,amplifier,true,false,false))));
        drink(context,player,stack);
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task8_native_partial_milk",tickLimit=100000)
    public void native_custom_partial_entry_milk_rolls_back_pose_keeps_current_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,2,Direction.WEST,false);
        fixture.players.forEach(connection -> customDrink(context,connection.player(),1000,0));
        context.waitAndRun(2,fixture::power);
        when(context,3,() -> fixture.record()!=null,tick -> {
            var initial=fixture.record();
            var fault=new SessionTransferFault(context.getWorld(),initial,SessionTransferFault.Case.MILK_AFTER_FIRST_MOVE);
            when(context,tick+1,fixture::returning,returnTick -> {
                try {
                    context.assertTrue(fault.hit() && fault.successfulMoves()==1 && fault.rollbackVerified(),"真首人move後milk：全組原pose rollback、效果KEEP_CURRENT");
                    context.assertEquals(0L,fixture.pages.currentMappings(initial.sessionUuid()).epoch(),"prepared失效不可publish半群");
                    context.assertTrue(!fixture.record().restoreEntryEffectOnReturn(),"ARMING false不可被當作已提交而跳過pose rollback");
                    org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK8_NATIVE_PARTIAL_MILK_OK sid={} captureTick={} {}",initial.sessionUuid(),fault.rollbackTick(),fault.rollbackEvidence());
                    fault.close(); fixture.trustedTeardown(returnTick+1,context::complete);
                } catch(RuntimeException | Error failure) { fault.close(); fixture.close(); throw failure; }
            });
        });
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task8_native_returning_redrink",tickLimit=100000)
    public void native_custom_redrink_during_returning_cannot_revoke_old_session_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,1,Direction.NORTH,false);
        var player=fixture.players.getFirst().player(); customDrink(context,player,1000,0);
        context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,tick -> {
            var initial=fixture.record();
            drink(context,player,new net.minecraft.item.ItemStack(net.minecraft.item.Items.MILK_BUCKET));
            when(context,tick+1,fixture::returning,returnTick -> {
                customDrink(context,player,2000,1);
                var redrink=player.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt();
                for(int i=0;i<3;i++) new dev.quantumchamber.chamber.ChamberPowerCoordinator().refresh(context.getWorld(),fixture.frame.controllerPos());
                context.assertEquals(initial.sessionUuid(),fixture.record().sessionUuid(),"RETURNING再喝不可換SID");
                context.assertEquals(SessionState.RETURNING,fixture.record().state(),"新Buff不能撤銷RETURNING");
                context.assertTrue(dev.quantumchamber.persistence.SessionRecoveryManager.blocks(player.getUuid(),fixture.server),"RETURNING中redrink後仍凍結玩家");
                when(context,returnTick+1,() -> fixture.record()!=null && !fixture.record().sessionUuid().equals(initial.sessionUuid()) && fixture.activeReady(),reentryTick -> {
                    try {
                        context.assertTrue(!SessionRecoveryState.get(fixture.server).records().containsKey(initial.sessionUuid())
                                && !SessionRecoveryState.get(fixture.server).flushedRecords().containsKey(initial.sessionUuid())
                                && !fixture.pages.releaseComplete(initial.sessionUuid()),"新SID只在舊journal/receipt全部清理後出現");
                        context.assertEquals(redrink,player.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt(),"安全返還及新入場不覆寫redrink效果");
                        org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK8_NATIVE_RETURNING_REDRINK_OK oldSid={} newSid={} effect={}",initial.sessionUuid(),fixture.record().sessionUuid(),redrink);
                        fixture.trustedTeardown(reentryTick+1,context::complete);
                    } catch(RuntimeException | Error failure) { fixture.close(); throw failure; }
                });
            });
        });
    }
    private static NbtCompound effectAfter(NbtCompound original,int ticks) {
        var expected=original.copy();
        expected.putInt("duration",original.getInt("duration")-ticks);
        if(original.contains("hidden_effect")) expected.put("hidden_effect",effectAfter(original.getCompound("hidden_effect"),ticks));
        return expected;
    }
    private static void assertHighIdle(NativeEntry fixture,UUID sid) {
        var context=fixture.context;
        context.assertTrue(context.getWorld().isReceivingRedstonePower(fixture.frame.controllerPos()),"全組返還不改外部HIGH");
        context.assertEquals(dev.quantumchamber.chamber.ChamberState.IDLE,fixture.controller().chamberState(),"缺Buff全組返還後IDLE");
        context.assertEquals(dev.quantumchamber.chamber.ChamberPowerState.POWERED,dev.quantumchamber.chamber.ChamberRegistryState.get(fixture.server)
                .registry().records().get(fixture.controller().chamberUuid()).powerState(),"HIGH收尾仍POWERED");
        context.assertTrue(!dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(context.getWorld(),fixture.frame.controllerPos()),"HIGH保護不能解除");
        context.assertTrue(!SessionRecoveryState.get(fixture.server).records().containsKey(sid)
                && !SessionRecoveryState.get(fixture.server).flushedRecords().containsKey(sid) && !fixture.pages.releaseComplete(sid),"journal與release receipt已完整清除及ack");
        for(var connection : fixture.players) context.assertTrue(connection.player().getServerWorld()==context.getWorld(),"完整cohort皆真返還");
    }
    private static void assertLowAndCreativeBreak(NativeEntry fixture) {
        fixture.context.assertEquals(dev.quantumchamber.chamber.ChamberPowerState.OFF,dev.quantumchamber.chamber.ChamberRegistryState.get(fixture.server)
                .registry().records().get(fixture.controller().chamberUuid()).powerState(),"LOW完整返還才OFF");
        var operator=fixture.operator.player(); operator.changeGameMode(net.minecraft.world.GameMode.CREATIVE);
        fixture.context.assertTrue(operator.interactionManager.tryBreakBlock(fixture.frame.controllerPos()),"最後LOW OFF才允許原生Creative拆除");
    }
    private static void drink(TestContext context,ServerPlayerEntity player,net.minecraft.item.ItemStack stack) {
        boolean milk=stack.isOf(net.minecraft.item.Items.MILK_BUCKET);
        player.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
        player.getInventory().setStack(8,stack);
        var result=player.getInventory().getStack(8).finishUsing(player.getServerWorld(),player);
        player.getInventory().setStack(8,result);
        context.assertTrue(result.isOf(milk ? net.minecraft.item.Items.BUCKET : net.minecraft.item.Items.GLASS_BOTTLE),
                "正常inventory飲用後容器依Vanilla回傳");
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task7_lateral_north",tickLimit=100000)
    public void trusted_lateral_geometry_north_windows(TestContext context) { lateralGeometry(context,Direction.NORTH); }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task7_lateral_south",tickLimit=100000)
    public void trusted_lateral_geometry_south_windows(TestContext context) { lateralGeometry(context,Direction.SOUTH); }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task7_lateral_east",tickLimit=100000)
    public void trusted_lateral_geometry_east_windows(TestContext context) { lateralGeometry(context,Direction.EAST); }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task7_lateral_west",tickLimit=100000)
    public void trusted_lateral_geometry_west_windows(TestContext context) { lateralGeometry(context,Direction.WEST); }
    /**
     * M9 T6A（spec 文末修訂 R-7、R-9；V34 的 GameTest 部分）：可信 lateral 走廊（朝北、一位參與者）建好、入口 overlay 寫完之後（publish 後下一個 tick，比照 {@code lateralGeometry}）：
     * 走廊頁（租約範圍內、入口艙 7×7×7 之外）的每一格合金都是一般合金（{@code deco=0}、{@code facing=north}），合金格數大於 0，租約範圍內沒有基岩；入口艙的外殼等於裝飾表
     * （test 自己推得，{@code M5GameTestSupport.alloyTarget}），左右壁 y、z 1～5 的 25×2 格是空氣（連接開啟，照舊）。生存玩家（鐵鎬）開始挖一格走廊頁的牆：
     * {@code AttackBlockCallback} 回 FAIL、原生開始挖恰一則 {@code m9.mine_refused_projection}、方塊不變。之後照常返還收尾。可信走廊的原生 checkpoint 只在 Windows 驗
     * （同 {@code lateralGeometry}），其他平台略過。
     */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m9_corridor_pages_alloy_entrance_decorated",tickLimit=100000)
    public void m9_corridor_pages_alloy_entrance_decorated(TestContext context) {
        if(!Platform.isWindows()) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("平台略過：可信 lateral 走廊的原生 checkpoint 只在 Windows 驗");
            context.complete(); return;
        }
        withTrustedSpace(context,"m9-corridor-alloy",Direction.NORTH,1,SessionSemantics.LATERAL_BUFF_MAINTAINED,fixture -> {
        fixture.prepare();
        fixture.run.await(1,"INITIAL_READY",() -> fixture.manager.ready(fixture.prepared),tick -> {
            fixture.commit();
            fixture.run.schedule(tick+1,"M9_CORRIDOR_ALLOY",() -> {
                assertCorridorAlloy(fixture);
                fixture.returnTrusted();
                fixture.run.await(tick+2,"RETURN_RELEASE",() -> fixture.manager.releaseComplete(fixture.session),ignored -> {fixture.assertComplete(); context.complete();});
            });
        });
        });
    }
    private static void assertCorridorAlloy(TrustedSpace fixture) {
        var context=fixture.context; var world=fixture.target;
        var plain=dev.quantumchamber.registry.ModBlocks.ADAPTIVE_ALLOY.getDefaultState();
        var entrance=fixture.manager.entrance(fixture.session);
        var entranceCells=new java.util.HashSet<BlockPos>();
        for(int x=0;x<7;x++) for(int y=0;y<7;y++) for(int z=0;z<7;z++) entranceCells.add(ChamberSpaceCoordinates.block(entrance,x,y,z));
        // 入口艙：外殼照裝飾表；左右壁連接開啟（LATERAL）。
        var entranceWrong=new java.util.ArrayList<String>();
        for(int x=0;x<7;x++) for(int y=0;y<7;y++) for(int z=0;z<7;z++) {
            if(!M5GameTestSupport.shellCell(x,y,z)) continue;
            boolean opened=(x==0 || x==6) && y>=1 && y<=5 && z>=1 && z<=5;
            var want=opened ? net.minecraft.block.Blocks.AIR.getDefaultState() : M5GameTestSupport.alloyTarget(entrance.outwardFacing(),x,y,z);
            var actual=world.getBlockState(ChamberSpaceCoordinates.block(entrance,x,y,z));
            if(!want.equals(actual) && entranceWrong.size()<8) entranceWrong.add(x+","+y+","+z+" 期待 "+want+" 實得 "+actual);
        }
        context.assertTrue(entranceWrong.isEmpty(),"M9_ENTRANCE_DECORATION：入口艙的外殼照裝飾表、左右壁連接開啟："+entranceWrong);
        // 走廊頁：租約範圍內、入口艙之外的合金都是一般合金；沒有基岩。
        int alloy=0,bedrock=0; var pageWrong=new java.util.ArrayList<String>();
        for(var view : fixture.manager.currentMappings(fixture.session).instances()) {
            var box=view.bounds();
            for(var pos : BlockPos.iterate(box.getMinX(),box.getMinY(),box.getMinZ(),box.getMaxX(),box.getMaxY(),box.getMaxZ())) {
                var state=world.getBlockState(pos);
                if(state.isOf(net.minecraft.block.Blocks.BEDROCK)) bedrock++;
                if(entranceCells.contains(pos) || !state.isOf(dev.quantumchamber.registry.ModBlocks.ADAPTIVE_ALLOY)) continue;
                alloy++;
                if(!state.equals(plain) && pageWrong.size()<8) pageWrong.add(pos.toShortString()+"="+state);
            }
        }
        context.assertTrue(bedrock==0,"M9_CORRIDOR_BEDROCK：走廊租約範圍內沒有基岩："+bedrock);
        context.assertTrue(alloy>0 && pageWrong.isEmpty(),"M9_CORRIDOR_PAGE_ALLOY：走廊頁的合金都是一般合金（共 "+alloy+" 格）："+pageWrong);
        // 生存玩家開始挖走廊頁的牆：挖不動、恰一則提示、方塊不變。牆格取觸及範圍內、入口艙外、玩家腳下那一層以上最近的一般合金。
        var connection=fixture.players.getFirst(); var player=connection.player();
        var mode=player.interactionManager.getGameMode();
        player.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
        player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND,new net.minecraft.item.ItemStack(net.minecraft.item.Items.IRON_PICKAXE));
        try {
            var feet=player.getBlockPos(); BlockPos wall=null; double best=Double.MAX_VALUE;
            for(var pos : BlockPos.iterate(feet.add(-6,0,-6),feet.add(6,4,6))) {
                if(entranceCells.contains(pos) || !world.getBlockState(pos).equals(plain) || !player.canInteractWithBlockAt(pos,1.0)) continue;
                double distance=player.getEyePos().squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(pos));
                if(distance<best) {best=distance; wall=pos.toImmutable();}
            }
            context.assertTrue(wall!=null,"M9_CORRIDOR_WALL_PRECONDITION：觸及範圍內有走廊頁的牆");
            M5GameTestSupport.hud(connection);
            var result=net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.invoker().interact(player,world,net.minecraft.util.Hand.MAIN_HAND,wall,Direction.NORTH);
            M5GameTestSupport.hud(connection);
            player.interactionManager.processBlockBreakingAction(wall,net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action.START_DESTROY_BLOCK,
                    Direction.NORTH,world.getTopY(),0);
            var hud=M5GameTestSupport.hud(connection);
            context.assertTrue(result==net.minecraft.util.ActionResult.FAIL,"M9_CORRIDOR_ATTACK：走廊牆的 AttackBlockCallback 回 FAIL："+result);
            context.assertTrue(hud.m9Overlays().equals(List.of("message.quantumchamber.m9.mine_refused_projection")),
                    "M9_CORRIDOR_MINE_REFUSED：開始挖走廊牆恰一則挖不動的提示："+hud);
            context.assertTrue(world.getBlockState(wall).equals(plain),"M9_CORRIDOR_WALL_CHANGED：走廊牆不變："+world.getBlockState(wall));
        } finally {
            player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND,net.minecraft.item.ItemStack.EMPTY);
            player.changeGameMode(mode);
        }
    }
    /** 只驗可信 lateral 幾何及原生 remap，飲用流程由明確 native drink 案例驗證。 */
    private static void lateralGeometry(TestContext context,Direction facing) {
        if(!Platform.isWindows()) { context.complete(); return; }
        withTrustedSpace(context,"lateral-"+facing,facing,2,SessionSemantics.LATERAL_BUFF_MAINTAINED,fixture -> {
        fixture.prepare();
        fixture.run.await(1,"INITIAL_READY",() -> fixture.manager.ready(fixture.prepared),tick -> {
            fixture.commit();
            var entrance=fixture.manager.entrance(fixture.session);
            // 左右模式入口正門位於走廊側牆，開啟會在牆面開出通往 lease 外 void 的 5×5 洞：Controller 右鍵一律 handled 拒絕，session 不因此失敗。
            context.assertEquals(net.minecraft.util.ActionResult.FAIL,useEntrance(fixture,entrance),"lateral 入口正門拒絕切換");
            var toggle=SessionEntranceDoorService.tryToggle(fixture.target,entrance.controllerPos());
            context.assertTrue(toggle.isPresent() && !toggle.orElseThrow().changed(),"lateral 入口 handled 拒絕，不回落 Origin 門交易");
            // publish 後兩側覆寫需走原本共用4096預算。
            fixture.run.schedule(tick+1,"ENTRANCE_OVERLAY",() -> {
                assertLateralEntrance(fixture);
                lateralRemap(fixture,0,tick+2);
            });
        });
        });
    }
    private static void assertLateralEntrance(TrustedSpace fixture) {
        var context=fixture.context; var frame=fixture.manager.entrance(fixture.session);
        var view=fixture.manager.currentMappings(fixture.session).instances().stream()
                .filter(value -> value.aliasStartBlock()<=-2 && value.aliasEndBlock()>=9).findFirst().orElseThrow();
        var facing=fixture.initial.origin().facing();
        context.assertEquals(facing.rotateYClockwise(),view.outwardFacing(),"mapping 朝向是實際走廊朝向");
        context.assertEquals(facing,frame.outwardFacing(),"入口仍是來源方向");
        var expected=view.localBlockOrigin().offset(view.outwardFacing().rotateYCounterclockwise(),6).up(6)
                .offset(view.outwardFacing().getOpposite(),Math.toIntExact(3-view.logicalAnchorBlock()));
        context.assertEquals(expected,frame.controllerPos(),"source Controller 位於 corridor block(6,6,3-anchor)");
        context.assertEquals(facing,fixture.target.getBlockState(expected).get(dev.quantumchamber.chamber.ChamberControllerBlock.FACING),"Controller FACING 保持原艙");
        for(int y=1;y<=5;y++) for(int n=1;n<=5;n++) {
            context.assertTrue(!fixture.target.getBlockState(ChamberSpaceCoordinates.block(frame,n,y,0))
                    .get(dev.quantumchamber.chamber.QuantumBulkheadBlock.OPEN),"25格入口正門保持關閉（位於走廊牆面，拒絕切換）");
            context.assertTrue(fixture.target.getBlockState(ChamberSpaceCoordinates.block(frame,n,y,6)).isOf(dev.quantumchamber.registry.ModBlocks.ADAPTIVE_ALLOY),"不開來源後牆");
            for(int x : new int[]{-1,0,6,7}) context.assertTrue(fixture.target.getBlockState(ChamberSpaceCoordinates.block(frame,x,y,n)).isAir(),"左右25格與外側connection都是AIR");
        }
        context.assertEquals(6,view.outwardFacing().getAxis()==Direction.Axis.X ? view.bounds().getMaxZ()-view.bounds().getMinZ()
                : view.bounds().getMaxX()-view.bounds().getMinX(),"窄軸採實際corridorFacing");
    }
    private static void lateralRemap(TrustedSpace fixture,int index,int tick) {
        long[][] occupied={{1},{-2},{0},{0,7},{0,13},{0,16},{9},{7},{6}};
        double[][] positions={{95.5,96.5},{-97.5,-98.5},{3.5,4.5},{95.5,672.5},{95.5,1248.5},{95.5,1536.5},{672.5,866.5},{672.5,673.5},{576.5,577.5}};
        if(index==occupied.length) {
            fixture.returnTrusted();
            fixture.run.await(tick,"RETURN_RELEASE",() -> fixture.manager.releaseComplete(fixture.session),ignored -> {fixture.assertComplete(); fixture.context.complete();});
            return;
        }
        var context=fixture.context;
        for(int i=0;i<2;i++) fixture.run.moveToTarget(fixture.players.get(i).player(),new CorridorPageManager.PhysicalPose(
                fixture.manager.toPhysical(fixture.session,3.5,1,positions[index][i]),Vec3d.ZERO,37,15));
        var extra=itemAt(fixture.target,fixture.manager.toPhysical(fixture.session,2.5,1,positions[index][0]),4);
        fixture.run.ownEntity(extra,fixture.initial.participants().getFirst().sourcePosition().add(11,0,0));
        context.assertTrue(fixture.run.spawn(extra),"lateral item pin");
        var arrow=net.minecraft.entity.EntityType.ARROW.create(fixture.target);
        var point=fixture.manager.toPhysical(fixture.session,4.5,1,positions[index][0]);
        arrow.refreshPositionAndAngles(point.x,point.y,point.z,-25,12); arrow.setNoGravity(true); arrow.setVelocity(Vec3d.ZERO);
        fixture.run.ownEntity(arrow,fixture.initial.participants().getFirst().sourcePosition().add(11,0,0));
        context.assertTrue(fixture.run.spawn(arrow),"lateral projectile pin");
        var targetPages=java.util.Arrays.stream(occupied[index]).boxed().collect(java.util.stream.Collectors.toSet());
        var prepared=fixture.manager.prepareRemap(fixture.session,index+1,targetPages);
        context.assertEquals(index==5 ? 2 : 1,prepared.target().instances().size(),"0/16 split，其餘merge");
        // 保留整個 lease 的原 ready 條件，在本案既有測試 tick 預算內逐 tick 等候。
        fixture.run.await(tick,"REMAP_READY",() -> fixture.manager.ready(prepared),readyTick -> {
            var owners=fixture.manager.affectedEntityOwners(prepared);
            var batch=fixture.manager.beginRemap(prepared,owners);
            for(var operation : batch.moves()) {
                context.assertEquals(operation.before().velocity(),operation.after().velocity(),"正交同方向映射保留速度");
                context.assertTrue(Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(operation.before().yaw()-operation.after().yaw()))<1e-4,"yaw不反射");
                context.assertEquals(operation.before().pitch(),operation.after().pitch(),"pitch保留");
                fixture.run.moveToTarget(fixture.target.getEntity(operation.entityUuid()),operation.after());
                var destination=prepared.target().instances().stream().filter(view -> view.ref().equals(operation.target())).findFirst().orElseThrow();
                context.assertTrue(fullBox(destination.bounds(),fixture.target.getEntity(operation.entityUuid()).getBoundingBox()),"完整bbox仍在target lease");
            }
            fixture.manager.retire(fixture.manager.commitRemap(batch));
            if(index==7) {
                assertRejected(context,() -> fixture.manager.entrance(fixture.session),"{7}缺完整入口，不可建立半個overlay");
                var view=fixture.manager.currentMappings(fixture.session).instances().getFirst();
                context.assertEquals(0L,view.aliasStartBlock(),"{7}原cap邊界");
                for(int x=1;x<=5;x++) for(int y=1;y<=5;y++) context.assertTrue(fixture.target.getBlockState(
                        view.localBlockOrigin().offset(view.outwardFacing().rotateYCounterclockwise(),x).up(y)
                        .offset(view.outwardFacing().getOpposite(),Math.toIntExact(-view.logicalAnchorBlock())))
                        .isOf(dev.quantumchamber.registry.ModBlocks.ADAPTIVE_ALLOY),"切邊cap完整，沒有入口AIR覆寫");
            } else if(index!=6) assertLateralEntrance(fixture);
            for(var id : List.of(extra.getUuid(),arrow.getUuid())) {
                var entity=fixture.target.getEntity(id);
                var returned=entity.teleportTo(new net.minecraft.world.TeleportTarget(context.getWorld(),fixture.initial.participants().getFirst().sourcePosition().add(11,0,0),
                        Vec3d.ZERO,0,0,net.minecraft.world.TeleportTarget.NO_OP));
                context.assertTrue(returned!=null && returned.getUuid().equals(id),"item/projectile UUID不遺失");
                if(returned instanceof net.minecraft.entity.ItemEntity item) context.assertEquals(4,item.getStack().getCount(),"有價stack不減少");
                fixture.run.recordReturn(id,returned);
            }
            fixture.run.await(readyTick+1,"LEASE_UNION",() -> fixture.state.flushedRecords().get(fixture.session).spaceLeases().size()
                    ==fixture.manager.currentMappings(fixture.session).instances().size(),nextTick -> lateralRemap(fixture,index+1,nextTick+1));
        });
    }
    private static final Map<net.minecraft.server.MinecraftServer,DisconnectJournalFault> DISCONNECT_FAULTS=new java.util.IdentityHashMap<>();
    private static final Map<net.minecraft.server.MinecraftServer,RemapPowerLoss> REMAP_LOW=new java.util.IdentityHashMap<>();

    public static void afterRemapMove(ServerPlayerEntity player,net.minecraft.server.world.ServerWorld world,Vec3d position,Vec3d velocity,
            float yaw,float pitch,boolean success) {
        if(!world.getServer().isOnThread()) return;
        var entries=CORRIDOR_ENTRIES.get(world.getServer());
        if(entries!=null && success && world.getRegistryKey()==dev.quantumchamber.superposition.SuperpositionWorld.KEY) entries.add(player.getUuid());
        var fault=REMAP_LOW.get(world.getServer());
        if(fault==null || fault.hit || !success || world!=fault.fixture.target || player.getServerWorld()!=world
                || fault.fixture.server.getWorld(dev.quantumchamber.superposition.SuperpositionWorld.KEY)!=world
                || fault.fixture.server.getWorld(fault.fixture.context.getWorld().getRegistryKey())!=fault.fixture.context.getWorld()
                || world.getEntity(player.getUuid())!=player || fault.fixture.server.getPlayerManager().getPlayer(player.getUuid())!=player
                || fault.initial.participants().stream().noneMatch(person -> person.playerUuid().equals(player.getUuid()))) return;
        var record=SessionRecoveryState.get(fault.fixture.server).flushedRecords().get(fault.initial.sessionUuid());
        if(record==null || record.state()!=SessionState.SUPERPOSITION || record.restoreEntryEffectOnReturn()) return;
        if(!record.origin().equals(fault.initial.origin()) || !SessionRecoveryRecord.sameParticipantSources(record.participants(),fault.initial.participants()))
            throw new IllegalStateException("remap LOW 失去凍結來源範圍");
        var current=fault.fixture.pages.currentMappings(record.sessionUuid());
        var currentSlots=current.instances().stream().map(view -> view.ref().slotId()).collect(java.util.stream.Collectors.toSet());
        if(current.epoch()!=1 || current.instances().stream().anyMatch(view -> fullBox(view.bounds(),player.getBoundingBox()))) return;
        if(record.spaceLeases().stream().noneMatch(lease -> !currentSlots.contains(lease.slotId()) && fullBox(lease.bounds(),player.getBoundingBox()))) return;
        if(player.getPos().squaredDistanceTo(position)>=1e-12 || player.getVelocity().squaredDistanceTo(velocity)>=1e-12
                || Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(player.getYaw()-yaw))>=1e-4 || Math.abs(player.getPitch()-pitch)>=1e-4)
            throw new IllegalStateException("remap LOW 必須在真 UUID／完整 pose 已確認之後");
        fault.hit=true; fault.tick=fault.fixture.server.getTicks(); fault.moved=player.getUuid();
        if(fault.buffLoss) {
            drink(fault.fixture.context,player,new net.minecraft.item.ItemStack(net.minecraft.item.Items.MILK_BUCKET));
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK8_NATIVE_REMAP_MILK_HIT sid={} player={} epoch={}",record.sessionUuid(),player.getUuid(),current.epoch());
            return;
        }
        fault.fixture.power();
        fault.fixture.context.assertTrue(fault.fixture.record().state()==SessionState.RETURNING
                && !fault.fixture.record().restoreEntryEffectOnReturn(),"first actual remap move後真LOW持久RETURNING,false");
        fault.fixture.context.assertTrue(!dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(
                fault.fixture.context.getWorld(),fault.fixture.frame.controllerPos()),"partial remap斷電同tick保持source保護");
        fault.fixture.context.assertEquals(1L,fault.fixture.pages.currentMappings(record.sessionUuid()).epoch(),"partial batch不得提早publish");
        org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK4_REMAP_LOW_HIT sid={} player={} tick={} pose={} velocity={} yaw={} pitch={} epoch=1 leases={}",
                record.sessionUuid(),player.getUuid(),fault.tick,position,velocity,yaw,pitch,record.spaceLeases().size());
    }
    private static boolean fullBox(BlockBox box,net.minecraft.util.math.Box entity) {
        return dev.quantumchamber.chamber.ChamberOccupantService.contains(new net.minecraft.util.math.Box(box.getMinX(),box.getMinY(),box.getMinZ(),
                box.getMaxX()+1,box.getMaxY()+1,box.getMaxZ()+1),entity);
    }
    private static final class RemapPowerLoss implements AutoCloseable {
        final NativeEntry fixture; final SessionRecoveryRecord initial;
        boolean hit; int tick=-1; UUID moved; final boolean buffLoss;
        RemapPowerLoss(NativeEntry fixture) {
            this(fixture,false);
        }
        RemapPowerLoss(NativeEntry fixture,boolean buffLoss) {
            this.buffLoss=buffLoss;
            this.fixture=fixture; initial=fixture.record();
            if(initial.state()!=SessionState.SUPERPOSITION || initial.restoreEntryEffectOnReturn() || initial.spaceLeases().size()!=1
                    || REMAP_LOW.putIfAbsent(fixture.server,this)!=null) throw new IllegalStateException("只能明確安裝單初始mapping的remap LOW");
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(owner -> { if(owner==fixture.server) close(); });
        }
        @Override public void close() { REMAP_LOW.remove(fixture.server,this); }
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task8_native_remap_milk",tickLimit=100000)
    public void native_custom_milk_after_first_remap_move_never_publishes_half_cohort_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,2,Direction.SOUTH,false);
        fixture.players.forEach(connection -> customDrink(context,connection.player(),1000,0));
        context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,tick -> {
            var initial=fixture.record(); var fault=new RemapPowerLoss(fixture,true);
            new MilkRemapWait(fixture,initial,fault,tick+1).start(tick);
        });
    }

    /** milk 案獨有的終局：先停止不安全 runtime，再交回同一原錯。 */
    private interface MilkCleanupTerminal {
        void finish(Throwable original,boolean clean,String phase);
        boolean done();
        void lowAttempted();
        void stopAfter(Throwable original);
    }
    private static void deliverMilkTerminal(MilkCleanupTerminal terminal,Throwable original,boolean clean,String phase) {
        try {terminal.finish(original,clean,phase);}
        catch(RuntimeException | Error failure) {
            appendMilkFailure(original,failure);
            try {terminal.stopAfter(original);}
            catch(RuntimeException | Error stopFailure){appendMilkFailure(original,stopFailure);}
        }
    }
    private static void appendMilkFailure(Throwable original,Throwable failure) {
        if(original==failure) return;
        for(var prior : original.getSuppressed()) if(prior==failure) return;
        original.addSuppressed(failure);
    }
    private static void throwMilkFailure(Throwable original) {
        if(original instanceof RuntimeException runtime) throw runtime;
        throw (Error)original;
    }
    /** 只讀正式返還見證；已驗返還後只關連線，不再次要求返還。 */
    private static boolean milkBackendClean(NativeEntry fixture,SessionRecoveryRecord initial,boolean checkPlayers) {
        var gateway=dev.quantumchamber.chamber.ChamberSessions.gateway();
        if(gateway.presence(fixture.server,initial.chamberUuid())!=dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE) return false;
        var journal=SessionRecoveryState.get(fixture.server);
        if(journal.flushedRecords().containsKey(initial.sessionUuid()) || journal.records().containsKey(initial.sessionUuid())) return false;
        if(checkPlayers) for(var connection : fixture.players) {
            var player=connection.player();
            if(player.getServerWorld()!=fixture.context.getWorld() || !dev.quantumchamber.chamber.ChamberOccupantService.contains(
                    dev.quantumchamber.chamber.ChamberGeometry.interiorBox(fixture.frame),player.getBoundingBox())) return false;
        }
        if(!dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(fixture.context.getWorld(),fixture.frame.controllerPos())) return false;
        try { fixture.pages.currentMappings(initial.sessionUuid()); return false; }
        catch(IllegalArgumentException unknown) { if(!"未知 session".equals(unknown.getMessage())) throw unknown; }
        return !fixture.pages.releaseComplete(initial.sessionUuid());
    }
    /** 每條連線只嘗試一次；相同訊息的不同錯誤仍逐一保留。 */
    private record MilkCloseResult(Throwable primary,boolean failed) {}
    private static MilkCloseResult closeMilkPlayers(NativeEntry fixture,java.util.Set<UUID> attempted,Throwable original) {
        Throwable result=original;boolean failed=false;
        var connections=new java.util.ArrayList<>(fixture.players);connections.add(fixture.operator);
        for(var connection : connections) {
            if(!attempted.add(connection.player().getUuid())) continue;
            try { connection.close(); }
            catch(RuntimeException | Error failure) { failed=true;if(result==null)result=failure;else appendMilkFailure(result,failure); }
        }
        for(var connection : connections) if(fixture.server.getPlayerManager().getPlayer(connection.player().getUuid())!=null) {
            failed=true;
            var failure=new IllegalStateException("milk 玩家連線尚未關閉："+connection.player().getUuid());
            if(result==null)result=failure;else appendMilkFailure(result,failure);
        }
        return new MilkCloseResult(result,failed);
    }
    /** milk 專用有限排程；LOW fence 與排程接手是不同狀態。 */
    private static final class MilkRemapWait implements MilkCleanupTerminal {
        private final NativeEntry fixture;
        private final SessionRecoveryRecord initial;
        private final RemapPowerLoss fault;
        private final CohortWaitTrace trace;
        private final java.util.Set<UUID> closeAttempted=new java.util.HashSet<>();
        private boolean cleanupStarted,lowAttempted,returnedVerified,terminalDelivered,stopRequested,closing;
        private Throwable primary;
        private String phase="WAITING";
        private long teardownDeadline;
        MilkRemapWait(NativeEntry fixture,SessionRecoveryRecord initial,RemapPowerLoss fault,int tick) {
            this.fixture=fixture;this.initial=initial;this.fault=fault;
            trace=new CohortWaitTrace(fixture,initial.sessionUuid(),0,tick,1,"fault.hit && fixture.returning()","remap-milk-return",fault);
        }
        void start(int tick) {
            guarded(tick,() -> {
                trace.begin();
                walkNative(fixture,fixture.players.get(0).player(),95.5);
                walkNative(fixture,fixture.players.get(1).player(),96.5);
                poll(tick+1);
            });
        }
        private void poll(int tick) {
            fixture.context.runAtTick(tick,() -> guarded(tick,() -> {
                if(fault.hit && fixture.returning()) {
                    trace.ready(tick);fault.close();hookClosed("READY");
                    var context=fixture.context;
                    context.assertEquals(1L,fixture.pages.currentMappings(initial.sessionUuid()).epoch(),"真首人remap移動後milk失效不可publish半群epoch2");
                    context.assertEquals(2,fixture.record().participants().size(),"不可縮減凍結cohort");
                    context.assertTrue(!fixture.record().restoreEntryEffectOnReturn(),"remap失效保持KEEP_CURRENT");
                    prepareTeardown(tick+1);
                } else {
                    fixture.context.assertTrue(tick<90000 && System.nanoTime()<trace.deadlineNanos,"remap-milk-return 有限等待逾時："+trace.snapshot(tick));
                    poll(tick+1);
                }
            }));
        }
        private void prepareTeardown(int tick) {
            phase="PREPARING";
            var current=fixture.record();
            fixture.context.assertTrue(current!=null && current.sessionUuid().equals(initial.sessionUuid())
                    && current.chamberUuid().equals(initial.chamberUuid()),"milk 收尾必須符合captured exact SID/chamber");
            teardownDeadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(60);
            boolean powered=fixture.context.getWorld().isReceivingRedstonePower(fixture.frame.controllerPos());
            lowAttempted();
            if(powered) fixture.power();
            else dev.quantumchamber.chamber.ChamberSessions.gateway().returnToOrigin(fixture.context.getWorld(),fixture.controller());
            SessionRecoveryState.get(fixture.server).flushedRecords();
            scheduleTeardown(tick);
        }
        @Override public void lowAttempted() {
            if(lowAttempted) throw new IllegalStateException("MILK_DUPLICATE_LOW_ATTEMPT");
            lowAttempted=true;phase="LOW_ATTEMPTED";
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK13_MILK_LOW_ATTEMPT sid={} count=1",initial.sessionUuid());
        }
        private void scheduleTeardown(int tick) {
            fixture.context.runAtTick(tick,() -> guarded(tick,() -> teardownPoll(tick)));
            phase="SCHEDULED";
        }
        private void teardownPoll(int tick) {
            fixture.context.assertTrue(tick<99000 && System.nanoTime()<teardownDeadline,"MILK_TEARDOWN_TIMEOUT");
            if(!milkBackendClean(fixture,initial,true)) { scheduleTeardown(tick+1);return; }
            returnedVerified=true;phase="RETURN_VERIFIED";
            fixture.context.assertTrue(!fixture.server.getPlayerManager().getPlayer(fault.moved).hasStatusEffect(ModEffects.QUANTUM_STATE),"rollback與返還皆不得退款milk");
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK8_NATIVE_REMAP_MILK_OK sid={} epoch=1 moved={}",initial.sessionUuid(),fault.moved);
            closing=true;
            var closeFailure=closeMilkPlayers(fixture,closeAttempted,null);
            if(closeFailure.failed()) throwMilkFailure(closeFailure.primary());
            phase="CLOSED";
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK13_MILK_RETURN_CLOSED sid={} playersClosed=true",initial.sessionUuid());
            terminalDelivered=true;
            fixture.context.complete();
        }
        private void guarded(int tick,Runnable work) {
            if(cleanupStarted || terminalDelivered) return;
            try { work.run(); }
            catch(RuntimeException failure) { fail(tick,failure); }
            catch(Error failure) {
                if(primary==null)primary=failure;else appendMilkFailure(primary,failure);
                closeAfter(primary);deliverMilkTerminal(this,primary,false,"ERROR");throwMilkFailure(primary);
            }
        }
        private void fail(int tick,RuntimeException failure) {
            if(primary==null)primary=failure;else appendMilkFailure(primary,failure);
            if(terminalDelivered) {throwMilkFailure(primary);return;}
            try { trace.failed(tick,failure); }
            catch(RuntimeException diagnostic){appendMilkFailure(primary,diagnostic);}
            catch(Error diagnostic){appendMilkFailure(primary,diagnostic);closeAfter(primary);deliverMilkTerminal(this,primary,false,"DIAGNOSTIC_ERROR");throwMilkFailure(primary);return;}
            closeAfter(primary);
            if(terminalDelivered){throwMilkFailure(primary);return;}
            if(cleanupStarted) {deliverMilkTerminal(this,primary,false,"DUPLICATE_FAILURE");throwMilkFailure(primary);return;}
            cleanupStarted=true;phase="FAILURE_OWNED";
            if(returnedVerified) {
                boolean backend=false;
                try { backend=milkBackendClean(fixture,initial,false); }
                catch(RuntimeException | Error observed){appendMilkFailure(primary,observed);}
                boolean closeFailed=!backend || closeMilkPlayers(fixture,closeAttempted,primary).failed();
                boolean clean=backend && !closeFailed && closeAttempted.size()==fixture.players.size()+1;
                // close 已拋錯即使連線實際移除，也不能改稱 CLEAN。
                if(closing || System.nanoTime()>=teardownDeadline) clean=false;
                deliverMilkTerminal(this,primary,clean,clean?"CLEAN_WITH_RETRY_ERROR":"CLOSE_FAILED");throwMilkFailure(primary);return;
            }
            try {
                org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK13_MILK_CLEANUP_OWNER sid={} calls=1 skipLow={} hookClosed={}",initial.sessionUuid(),lowAttempted,REMAP_LOW.get(fixture.server)!=fault);
                fixture.failCohortAfterCleanup(tick,(RuntimeException)primary,trace,initial,lowAttempted,this);
            } catch(RuntimeException | Error observed) {
                appendMilkFailure(primary,observed);
                if(!terminalDelivered)deliverMilkTerminal(this,primary,false,"HANDOFF_FAILED");
                throwMilkFailure(primary);
            }
        }
        @Override public boolean done() {return terminalDelivered;}
        @Override public void finish(Throwable original,boolean clean,String terminalPhase) {
            if(terminalDelivered) return;
            terminalDelivered=true;phase=terminalPhase;
            if(primary==null)primary=original;else appendMilkFailure(primary,original);
            try {org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK13_MILK_TERMINAL sid={} calls=1 phase={} clean={} primary={} suppressed={}",initial.sessionUuid(),phase,clean,primary.toString(),primary.getSuppressed().length);}
            catch(RuntimeException | Error diagnostic){appendMilkFailure(primary,diagnostic);if(diagnostic instanceof Error)clean=false;}
            if(!clean)stopAfter(primary);
            failureEvidence();
        }
        @Override public void stopAfter(Throwable original) {
            terminalDelivered=true;
            if(primary==null)primary=original;else appendMilkFailure(primary,original);
            if(stopRequested)return;
            stopRequested=true;
            try {org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK13_MILK_STOP_REQUESTED sid={} calls=1 beforePrimary=true",initial.sessionUuid());}
            catch(RuntimeException | Error diagnostic){appendMilkFailure(primary,diagnostic);}
            try {fixture.server.stop(false);}
            catch(RuntimeException | Error stopFailure){appendMilkFailure(primary,stopFailure);}
        }
        private void failureEvidence() {
            try {org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").error("TASK13_MILK_FAILURE_EVIDENCE sid={} primaryIdentity={} terminal=1 stopRequested={}",initial.sessionUuid(),System.identityHashCode(primary),stopRequested,primary);}
            catch(RuntimeException | Error diagnostic){appendMilkFailure(primary,diagnostic);}
        }
        private void closeAfter(Throwable original) {
            try {fault.close();}
            catch(RuntimeException closeFailure){appendMilkFailure(original,closeFailure);}
            catch(Error closeFailure){appendMilkFailure(original,closeFailure);deliverMilkTerminal(this,original,false,"HOOK_CLOSE_ERROR");return;}
            try {hookClosed("FAILURE");}
            catch(RuntimeException diagnostic){appendMilkFailure(original,diagnostic);}
            catch(Error diagnostic){appendMilkFailure(original,diagnostic);deliverMilkTerminal(this,original,false,"HOOK_DIAGNOSTIC_ERROR");}
        }
        private void hookClosed(String state) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK13_MILK_HOOK_CLOSED sid={} phase={} closed={}",initial.sessionUuid(),state,REMAP_LOW.get(fixture.server)!=fault);
        }
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task4_mid_remap_low",tickLimit=1000000)
    public void native_power_loss_during_actual_remap_returns_cohort_and_value_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,2); context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,tick -> {
            var initial=fixture.record(); var hooks=new TestHooks(); var fault=new RemapPowerLoss(fixture);
            hooks.add(fault::close);
            try {
                var view=fixture.pages.currentMappings(initial.sessionUuid()).instances().getFirst();
                var position=fixture.pages.toPhysical(view.ref(),new CorridorPageManager.LogicalPose(1.5,1,95.5,Vec3d.ZERO,0,0)).position();
                var item=new net.minecraft.entity.ItemEntity(fixture.target,position.x,position.y,position.z,new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND,5));
                item.setNoGravity(true); item.setVelocity(Vec3d.ZERO); item.setNeverDespawn(); item.setPickupDelayInfinite();
                context.assertTrue(fixture.target.spawnEntity(item),"mid-remap真有價item"); var itemId=item.getUuid();
                walkNative(fixture,fixture.players.get(0).player(),95.5); walkNative(fixture,fixture.players.get(1).player(),96.5);
                long waitStart=System.nanoTime();
                long deadline=waitStart+java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
                class RemapWait {
                    void schedule(int testTick) {
                        context.runAtTick(testTick,() -> {
                            try {
                                long now=System.nanoTime();
                                if(now>=deadline) {
                                    var world=context.getWorld().getServer().getWorld(dev.quantumchamber.superposition.SuperpositionWorld.KEY);
                                    var sample=new net.minecraft.util.math.ChunkPos(62,125);
                                    org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").warn(
                                            "M2_REMAP_WALL_TIMEOUT sid={} elapsedMs={} testTick={} serverTick={} actualHit={}",initial.sessionUuid(),
                                            java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(now-waitStart),testTick,fixture.server.getTicks(),fault.hit);
                                    context.assertTrue(false,"有限等待逾時：FULL="+(world.getChunkManager().getWorldChunk(62,125)!=null)
                                            +" loaded="+world.isChunkLoaded(sample.toLong())+" ticking="+world.shouldTick(sample)
                                            +" tickingFuture="+world.getChunkManager().isTickingFutureReady(sample.toLong())
                                            +" chunkDebug="+world.getChunkManager().getChunkLoadingDebugInfo(sample)
                                            +" worldTime="+world.getTime()+" serverTicks="+world.getServer().getTicks()+" own="+waitingLeaseEvidence(context));
                                    return;
                                }
                                if(!fault.hit) { schedule(testTick+1); return; }
                                hooks.release();
                                context.assertTrue(fault.moved!=null && fault.tick>=0,"真move RETURN窗口必須命中");
                                context.assertTrue(SessionRecoveryRecord.sameParticipantSources(initial.participants(),fixture.record().participants())
                                        && fixture.record().spaceLeases().size()>=2,"partial batch保留完整sources與兩邊lease");
                                fixture.trustedTeardown(testTick+1,() -> {
                                    var value=context.getWorld().getEntity(itemId);
                                    context.assertTrue(value instanceof net.minecraft.entity.ItemEntity returned && returned.getStack().getCount()==5
                                            && returned.getStack().isOf(net.minecraft.item.Items.DIAMOND),"cohort與五顆鑽石均真返還後才清理");
                                    org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK4_REMAP_LOW_OK sid={} sourceOff=true item={} amount=5",initial.sessionUuid(),itemId);
                                    context.complete();
                                });
                            } catch(RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
                        });
                    }
                }
                new RemapWait().schedule(tick+1);
            } catch(RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
        });
    }

    /** 只供此明確安裝的原生案例拒絕整份 journal flush；沒有把共享檔案寫入假稱為單 SID 操作。 */
    public static void beforeDisconnectJournalFlush(SessionRecoveryState journal,net.minecraft.server.MinecraftServer server) {
        if(!server.isOnThread()) return;
        var fault=DISCONNECT_FAULTS.get(server); if(fault==null) return;
        var current=journal.records().get(fault.initial.sessionUuid()); var durable=journal.flushedRecords().get(fault.initial.sessionUuid());
        if(current==null || durable==null || current.state()!=SessionState.RETURNING || durable.state()!=SessionState.SUPERPOSITION) return;
        if(!server.isOnThread() || SessionRecoveryState.get(server)!=journal || server.getWorld(fault.source.getRegistryKey())!=fault.source
                || server.getWorld(dev.quantumchamber.superposition.SuperpositionWorld.KEY)!=fault.target
                || !fault.initial.origin().equals(current.origin()) || !fault.initial.origin().equals(durable.origin())
                || durable.restoreEntryEffectOnReturn() || current.restoreEntryEffectOnReturn()
                || !SessionRecoveryRecord.sameParticipantSources(fault.initial.participants(),current.participants())
                || !SessionRecoveryRecord.sameParticipantSources(fault.initial.participants(),durable.participants()))
            throw new AssertionError("DisconnectJournalFault 失去原生 server/world/SID/凍結cohort範圍");
        fault.rejectedTicks.add(server.getTicks());
        throw new java.io.UncheckedIOException(new java.io.IOException("own DISCONNECT RETURNING journal flush 受控拒絕"));
    }
    private static final class DisconnectJournalFault implements AutoCloseable {
        final net.minecraft.server.MinecraftServer server;
        final net.minecraft.server.world.ServerWorld source,target;
        final SessionRecoveryRecord initial;
        final Set<Integer> rejectedTicks=new java.util.HashSet<>();
        DisconnectJournalFault(NativeEntry fixture) {
            server=fixture.server; source=fixture.context.getWorld(); target=fixture.target; initial=fixture.record();
            if(!(server instanceof net.minecraft.test.TestServer) || initial.state()!=SessionState.SUPERPOSITION
                    || initial.restoreEntryEffectOnReturn() || DISCONNECT_FAULTS.putIfAbsent(server,this)!=null)
                throw new IllegalStateException("只能在已知原生 ACTIVE 測試session明確安裝");
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(owner -> { if(owner==server) close(); });
        }
        @Override public void close() { DISCONNECT_FAULTS.remove(server,this); }
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task4_disconnect_io",tickLimit=100000)
    public void native_disconnect_io_failure_preserves_removal_pending_and_retry_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,2); context.waitAndRun(2,fixture::power);
        // 先完成初始候選兩批，再量測拒絕 RETURNING flush 的整份檔案窗口。
        when(context,3,() -> fixture.activeReady() && fixture.pages.selectableDoors(fixture.record().sessionUuid()).size()==358,tick -> {
            var initial=fixture.record(); var fault=new DisconnectJournalFault(fixture); var before=journalBytes(fixture.server);
            var offline=fixture.players.remove(1); var profile=offline.player().getGameProfile(); var online=fixture.players.getFirst();
            RuntimeException[] finding={null};
            try {
                offline.disconnect();
                context.assertTrue(offline.disconnectTick()==fixture.server.getTicks() && fixture.server.getPlayerManager().getPlayer(profile.getId())==null,
                        "IO拒絕不能中斷真Fabric DISCONNECT後的原生player removal");
            } catch(RuntimeException failure) { finding[0]=failure; }
            context.runAtTick(tick+3,() -> {
                try {
                    context.assertTrue(fault.rejectedTicks.size()>=2,"必須在兩個不同server ticks真正重試flush");
                    var after=journalBytes(fixture.server);
                    org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK4_DISCONNECT_IO_FORMAL sid={} beforeSha256={} afterSha256={} retryTicks={}",
                            initial.sessionUuid(),disconnectHash(before),disconnectHash(after),fault.rejectedTicks);
                    context.assertTrue(java.util.Arrays.equals(before,after),"整份formal journal hash/bytes不變，其他SID資料也未被覆寫");
                    var durable=SessionRecoveryState.get(fixture.server).flushedRecords().get(initial.sessionUuid());
                    context.assertTrue(durable.state()==SessionState.SUPERPOSITION && SessionRecoveryRecord.sameParticipantSources(initial.participants(),durable.participants()),
                            "失敗不偽稱durable RETURNING，也不縮減原cohort/source");
                    context.assertTrue(!dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(context.getWorld(),fixture.frame.controllerPos())
                            && !fixture.pages.releaseComplete(initial.sessionUuid()),"失敗保持來源保護、lease與未完成狀態");
                    online.confirmTeleport(); var position=online.player().getPos();
                    online.player().networkHandler.onPlayerMove(new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.Full(
                            position.x+0.125,position.y,position.z,online.player().getYaw(),online.player().getPitch(),false));
                    context.assertEquals(position,online.player().getPos(),"staged RETURNING同群在線者也必須停止正常移動");
                } catch(RuntimeException failure) { if(finding[0]==null) finding[0]=failure; }
                finally { fault.close(); }
                offline.close();
                fixture.players.add(new ConnectedGameTestPlayer(context.getWorld(),profile));
                net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(owner -> {
                    if(owner!=fixture.server) return;
                    if(dev.quantumchamber.persistence.SessionRecoveryManager.blocks(profile.getId(),owner))
                        throw new AssertionError("TASK4_DISCONNECT_STOPPED_FAILED 舊UUID仍pending");
                    org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK4_DISCONNECT_STOPPED_OK sid={} uuid={} queueVisible=false",initial.sessionUuid(),profile.getId());
                });
                fixture.trustedTeardown(tick+4,() -> {
                    if(finding[0]!=null) throw finding[0];
                    org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK4_DISCONNECT_IO_OK sid={} retryTicks={} formalUnchanged=true sourceOff=true",
                            initial.sessionUuid(),fault.rejectedTicks);
                    context.complete();
                });
            });
        });
    }
    private static String disconnectHash(byte[] bytes) {
        try { return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch(java.security.NoSuchAlgorithmException failure) { throw new IllegalStateException(failure); }
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task4_group_walk",tickLimit=100000)
    public void native_cohort_walks_seam_splits_merges_and_returns_windows(TestContext context) {
        cohortWalk(context,Direction.NORTH,true);
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task4_group_south",tickLimit=100000)
    public void native_cohort_walks_and_returns_south_windows(TestContext context) { cohortWalk(context,Direction.SOUTH,false); }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task4_group_east",tickLimit=100000)
    public void native_cohort_walks_and_returns_east_windows(TestContext context) { cohortWalk(context,Direction.EAST,false); }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task4_group_west",tickLimit=100000)
    public void native_cohort_walks_and_returns_west_windows(TestContext context) { cohortWalk(context,Direction.WEST,false); }
    /** {@code nativeCore}：Linux spec 5.3 只讓 seam 這一案在支援原生 checkpoint 的平台都真跑；south、east、west 三案照舊只在 Windows 跑。 */
    private static void cohortWalk(TestContext context,Direction facing,boolean nativeCore) {
        if(nativeCore) { if(!NativeCheckpointCases.begin(context)) return; }
        else if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,2,facing); context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,activeTick -> {
            var sid=fixture.record().sessionUuid();
            // page0與page16的aliases [-672,768)、[864,2304)分離；每一步仍在舊mapping有底板的範圍內。
            walkStages(fixture,sid,List.of(new WalkStage(95.5,96.5,1),new WalkStage(95.5,672.5,1),
                    new WalkStage(95.5,1248.5,1),new WalkStage(95.5,1536.5,2),new WalkStage(95.5,866.5,1),
                    new WalkStage(95.5,97.5,1),new WalkStage(-97.5,-98.5,1)),0,activeTick+1);
        });
    }
    private record WalkStage(double first,double second,int instances) {}
    private static void walkStages(NativeEntry fixture,UUID sid,List<WalkStage> stages,int index,int tick) {
        if(index==stages.size()) { fixture.trustedTeardown(tick,fixture.context::complete); return; }
        var stage=stages.get(index);
        walkNative(fixture,fixture.players.get(0).player(),stage.first());
        walkNative(fixture,fixture.players.get(1).player(),stage.second());
        var trace=new CohortWaitTrace(fixture,sid,index,tick);
        when(fixture.context,tick,() -> fixture.pages.currentMappings(sid).epoch()==index+2
                && fixture.record().spaceLeases().size()==fixture.pages.currentMappings(sid).instances().size(),readyTick -> {
            assertLogical(fixture.context,fixture,fixture.players.get(0).player(),stage.first());
            assertLogical(fixture.context,fixture,fixture.players.get(1).player(),stage.second());
            fixture.context.assertEquals(stage.instances(),fixture.pages.currentMappings(sid).instances().size(),"alias是否重疊決定近共享／遠分離");
            walkStages(fixture,sid,stages,index+1,readyTick+1);
        },trace);
    }
    /** 只屬於具名cohort的等待快照；每個stage只記開始、ready、失敗各一次。 */
    private static final class CohortWaitTrace {
        final NativeEntry fixture;
        final UUID sid;
        final int stage;
        final int startTick;
        final long expectedEpoch;
        final String condition,label;
        final RemapPowerLoss fault;
        final long startNanos=System.nanoTime();
        final long deadlineNanos=startNanos+java.util.concurrent.TimeUnit.SECONDS.toNanos(60);
        boolean readyLogged;
        boolean failureLogged;
        CohortWaitTrace(NativeEntry fixture,UUID sid,int stage,int startTick) {
            this(fixture,sid,stage,startTick,stage+2,"epoch="+(stage+2),"cohort",null);
        }
        CohortWaitTrace(NativeEntry fixture,UUID sid,int stage,int startTick,long expectedEpoch,String condition,String label,RemapPowerLoss fault) {
            this.fixture=fixture; this.sid=sid; this.stage=stage; this.startTick=startTick;
            this.expectedEpoch=expectedEpoch;this.condition=condition;this.label=label;this.fault=fault;
        }
        void begin() { log("BEGIN",startTick,null); }
        void ready(int tick) { if(!readyLogged) { readyLogged=true; log("READY",tick,null); } }
        void failed(int tick,Throwable failure) {
            if(!failureLogged) { failureLogged=true; log("FAIL",tick,failure); }
        }
        String snapshot(int tick) {
            long now=System.nanoTime();
            var line=new StringBuilder("sid=").append(sid).append(" stage=").append(stage)
                    .append(" expectedEpoch=").append(expectedEpoch)
                    .append(" elapsedMs=").append(java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(now-startNanos))
                    .append(" elapsedTicks=").append(tick-startTick)
                    .append(" deadlineNanos=").append(deadlineNanos)
                    .append(" remainingMs=").append(java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(deadlineNanos-now))
                    .append(" label=").append(label).append(" condition=").append(condition);
            try {
                if(fault!=null)line.append(" fault.hit=").append(fault.hit).append(" returning=").append(fixture.returning());
                var journal=SessionRecoveryState.get(fixture.server);
                var flushed=journal.flushedRecords().get(sid);
                var staged=journal.records().get(sid);
                var current=fixture.pages.currentMappings(sid);
                line.append(" currentEpoch=").append(current.epoch())
                        .append(" instances=").append(current.instances().size())
                        .append(" leases=").append(flushed==null ? -1 : flushed.spaceLeases().size())
                        .append(" flushed=").append(flushed==null ? "ABSENT" : flushed.state())
                        .append(" current=").append(staged==null ? "ABSENT" : staged.state());
                for(var view : current.instances()) line.append(" mappingSlot=").append(view.ref().slotId()).append(" bounds=").append(view.bounds());
                if(flushed!=null) {
                    var world=fixture.target;
                    for(var lease : flushed.spaceLeases()) {
                        var box=lease.bounds(); int total=0,full=0,loaded=0,ticking=0;
                        for(int x=box.getMinX()>>4;x<=box.getMaxX()>>4;x++) for(int z=box.getMinZ()>>4;z<=box.getMaxZ()>>4;z++) {
                            total++; var chunk=new net.minecraft.util.math.ChunkPos(x,z);
                            if(world.getChunkManager().getWorldChunk(x,z)!=null) full++;
                            if(world.isChunkLoaded(chunk.toLong())) loaded++;
                            if(world.shouldTick(chunk)) ticking++;
                        }
                        line.append(" leaseSlot=").append(lease.slotId()).append(" leaseBounds=").append(box)
                                .append(" chunks=").append(total).append(" FULL=").append(full)
                                .append(" loaded=").append(loaded).append(" ticking=").append(ticking);
                    }
                }
            } catch(RuntimeException diagnosticFailure) {
                line.append(" snapshotFailure=").append(diagnosticFailure.getClass().getSimpleName())
                        .append(':').append(diagnosticFailure.getMessage());
            }
            return line.toString();
        }
        private void log(String phase,int tick,Throwable failure) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber").info("CI_W1_COHORT_WAIT {} {} failure={}",
                    phase,snapshot(tick),failure==null ? "NONE" : failure.getClass().getName()+":"+failure.getMessage());
        }
    }
    static void walkNative(NativeEntry fixture,ServerPlayerEntity player,double z) {
        var owners=fixture.pages.currentEntityOwners(fixture.record().sessionUuid()).orElseThrow();
        var target=fixture.pages.toPhysical(owners.get(player.getUuid()),new CorridorPageManager.LogicalPose(3.5,1,z,Vec3d.ZERO,0,0));
        var box=player.getBoundingBox().offset(target.position().subtract(player.getPos()));
        fixture.context.assertTrue(fixture.target.isSpaceEmpty(player,box),"腳本長走終點仍有完整原生collision空間");
        fixture.context.assertTrue(new dev.quantumchamber.transfer.SessionTransferService().move(player,fixture.target,target.position(),
                target.velocity(),target.yaw(),target.pitch()),"真native pose推進，後續remap由產品tick完成");
    }
    private static void assertLogical(TestContext context,NativeEntry fixture,ServerPlayerEntity player,double z) {
        var owners=fixture.pages.currentEntityOwners(fixture.record().sessionUuid()).orElseThrow();
        var logical=fixture.pages.toLogical(owners.get(player.getUuid()),new CorridorPageManager.PhysicalPose(
                player.getPos(),player.getVelocity(),player.getYaw(),player.getPitch()));
        context.assertTrue(Math.abs(logical.logicalZ()-z)<1e-9,"remap保持手算logical z="+z);
        var floor=BlockPos.ofFloored(player.getPos()).down();
        context.assertTrue(!fixture.target.getBlockState(floor).getCollisionShape(fixture.target,floor).isEmpty(),"remap後仍有原生底板collision");
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task4_no_entrance",tickLimit=100000)
    public void native_remote_mapping_without_entrance_returns_to_frozen_source_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,1); context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,tick -> {
            var sid=fixture.record().sessionUuid(); var player=fixture.players.getFirst().player();
            walkNative(fixture,player,576.5);
            var firstTrace=new CohortWaitTrace(fixture,sid,0,tick+1);
            when(context,tick+1,() -> fixture.pages.currentMappings(sid).epoch()==2,second -> {
                walkNative(fixture,player,672.5);
                var secondTrace=new CohortWaitTrace(fixture,sid,1,second+1);
                when(context,second+1,() -> fixture.pages.currentMappings(sid).epoch()==3,third -> {
                    var view=fixture.pages.currentMappings(sid).instances().getFirst();
                    context.assertEquals(0L,view.aliasStartBlock(),"page7遠端alias從0開始，端cap不可假造入口");
                    boolean absent=false;
                    try { fixture.pages.entrance(sid); } catch(IllegalStateException expected) { absent=true; }
                    context.assertTrue(absent,"遠端current mapping明確沒有物化入口");
                    fixture.trustedTeardown(third+1,context::complete);
                },secondTrace);
            },firstTrace);
        });
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task4_entities",tickLimit=100000)
    public void native_items_projectiles_cross_seam_and_return_before_cleanup_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,1); context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,tick -> {
            var sid=fixture.record().sessionUuid(); var view=fixture.pages.currentMappings(sid).instances().getFirst();
            var position=fixture.pages.toPhysical(view.ref(),new CorridorPageManager.LogicalPose(1.5,1,95.5,Vec3d.ZERO,0,0)).position();
            var item=new net.minecraft.entity.ItemEntity(fixture.target,position.x,position.y,position.z,
                    new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND,3));
            item.setNoGravity(true); item.setVelocity(Vec3d.ZERO); item.setNeverDespawn(); item.setPickupDelayInfinite();
            context.assertTrue(fixture.target.spawnEntity(item),"真有價item入世界");
            var projectile=net.minecraft.entity.EntityType.SNOWBALL.create(fixture.target);
            context.assertTrue(projectile!=null,"原生projectile建立");
            var shot=fixture.pages.toPhysical(view.ref(),new CorridorPageManager.LogicalPose(5,1,96.5,Vec3d.ZERO,0,0)).position();
            projectile.refreshPositionAndAngles(shot,0,0); projectile.setNoGravity(true); projectile.setVelocity(Vec3d.ZERO);
            context.assertTrue(fixture.target.spawnEntity(projectile),"真projectile入世界");
            var itemId=item.getUuid(); var shotId=projectile.getUuid();
            when(context,tick+1,() -> fixture.pages.currentMappings(sid).epoch()==2,remapped -> {
                var owners=fixture.pages.currentEntityOwners(sid).orElseThrow();
                context.assertTrue(owners.containsKey(itemId) && owners.containsKey(shotId),"remap包含item與projectile的唯一UUID owner");
                var actual=fixture.target.getEntity(itemId);
                var next=fixture.pages.toPhysical(owners.get(itemId),new CorridorPageManager.LogicalPose(1.5,1,96.5,Vec3d.ZERO,0,0));
                context.assertTrue(new dev.quantumchamber.transfer.SessionTransferService().move(actual,fixture.target,next.position(),next.velocity(),0,0),
                        "item真跨96seam重定位");
                fixture.trustedTeardown(remapped+1,() -> {
                    var returnedItem=context.getWorld().getEntity(itemId); var returnedShot=context.getWorld().getEntity(shotId);
                    context.assertTrue(returnedItem instanceof net.minecraft.entity.ItemEntity value && value.getStack().isOf(net.minecraft.item.Items.DIAMOND)
                            && value.getStack().getCount()==3,"以真target UUID找到三顆鑽石，不能使用舊removed reference");
                    context.assertTrue(returnedShot instanceof net.minecraft.entity.projectile.ProjectileEntity,"projectile也先返還原world才清lease");
                    context.assertTrue(!returnedItem.getCommandTags().contains("quantumchamber_session:"+sid)
                            && !returnedShot.getCommandTags().contains("quantumchamber_session:"+sid),"返還後移除本session的管理tag");
                    context.complete();
                });
            });
        });
    }
    /** 走廊 pin／返還只承認玩家、掉落物、投射物與經驗球；在 testmod 內獨立列出，不借用 production 判斷。 */
    private static boolean managedCorridorEntity(net.minecraft.entity.Entity entity) {
        return entity instanceof ServerPlayerEntity || entity instanceof net.minecraft.entity.ItemEntity
                || entity instanceof net.minecraft.entity.projectile.ProjectileEntity || entity instanceof net.minecraft.entity.ExperienceOrbEntity;
    }
    private static BlockPos corridorBlock(CorridorPageManager.MappingView view,int lateral,int height,long logicalZ) {
        var frame=new dev.quantumchamber.chamber.ChamberFrame(view.localBlockOrigin().offset(view.outwardFacing().rotateYCounterclockwise(),3).up(6),view.outwardFacing());
        return CorridorGeometry.block(frame,lateral,height,Math.toIntExact(logicalZ-view.logicalAnchorBlock()));
    }
    /**
     * 走廊世界不得出現玩家／掉落物／投射物／經驗球以外的 entity：船、盔甲架、終界水晶、展示框、生怪蛋與滯留型藥水在使用物品階段拒絕且不消耗；
     * 直接加入世界、FallingBlock 與非玩家 entity 跨維度進入由 backstop 拒絕，被拒 entity 留在原世界不遺失。
     */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_ifix1_entity_placement",tickLimit=100000)
    public void native_superposition_rejects_entity_placement_without_consuming_items_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        M4PerTestUniverseProbe.begin(context,"native_superposition_rejects_entity_placement_without_consuming_items_windows");
        var fixture=new NativeEntry(context,1); context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,tick -> {
            var sid=fixture.record().sessionUuid(); var view=fixture.pages.currentMappings(sid).instances().getFirst();
            var player=fixture.players.getFirst().player(); player.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
            var target=fixture.target; var witness=new java.util.LinkedHashMap<String,Boolean>();
            // 使用方塊：盔甲架、終界水晶（地板是基岩）與生怪蛋點地板；物品展示框點牆面基岩。
            record Use(String label,net.minecraft.item.Item item,BlockPos pos,Direction side) {}
            var floorUp=Direction.getFacing(Vec3d.of(corridorBlock(view,3,1,12).subtract(corridorBlock(view,3,0,12))));
            var wallIn=Direction.getFacing(Vec3d.of(corridorBlock(view,1,2,14).subtract(corridorBlock(view,0,2,14))));
            for(var use : List.of(new Use("armorStand",net.minecraft.item.Items.ARMOR_STAND,corridorBlock(view,3,0,12),floorUp),
                    new Use("endCrystal",net.minecraft.item.Items.END_CRYSTAL,corridorBlock(view,3,0,20),floorUp),
                    new Use("cowSpawnEgg",net.minecraft.item.Items.COW_SPAWN_EGG,corridorBlock(view,3,0,28),floorUp),
                    new Use("itemFrame",net.minecraft.item.Items.ITEM_FRAME,corridorBlock(view,0,2,14),wallIn))) {
                var stack=new net.minecraft.item.ItemStack(use.item(),3); player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND,stack);
                var hit=new net.minecraft.util.hit.BlockHitResult(Vec3d.ofCenter(use.pos()).add(Vec3d.of(use.side().getVector()).multiply(0.5)),use.side(),use.pos(),false);
                var result=player.interactionManager.interactBlock(player,target,stack,net.minecraft.util.Hand.MAIN_HAND,hit);
                witness.put(use.label()+"Rejected",!result.isAccepted());
                witness.put(use.label()+"NotConsumed",player.getMainHandStack().isOf(use.item()) && player.getMainHandStack().getCount()==3);
            }
            // 使用物品：站在走廊地板上沿走廊斜看前方地板放船（船不可與玩家 bbox 重疊），以及丟滯留型藥水。
            var look=fixture.pages.toPhysical(view.ref(),new CorridorPageManager.LogicalPose(3.5,1,40.5,Vec3d.ZERO,0,45));
            move(target,player,new CorridorPageManager.PhysicalPose(look.position(),Vec3d.ZERO,look.yaw(),45));
            for(var entry : List.of(Map.entry("boat",new net.minecraft.item.ItemStack(net.minecraft.item.Items.OAK_BOAT,3)),
                    Map.entry("lingeringPotion",net.minecraft.component.type.PotionContentsComponent.createStack(net.minecraft.item.Items.LINGERING_POTION,
                            net.minecraft.potion.Potions.REGENERATION).copyWithCount(3)))) {
                var stack=entry.getValue(); var item=stack.getItem(); player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND,stack);
                var result=player.interactionManager.interactItem(player,target,stack,net.minecraft.util.Hand.MAIN_HAND);
                witness.put(entry.getKey()+"Rejected",!result.isAccepted());
                witness.put(entry.getKey()+"NotConsumed",player.getMainHandStack().isOf(item) && player.getMainHandStack().getCount()==3);
            }
            player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND,net.minecraft.item.ItemStack.EMPTY);
            // backstop：直接加入世界、FallingBlock（受保護格不被移除）與藥水雲都不得進入走廊世界。
            var inside=fixture.pages.toPhysical(view.ref(),new CorridorPageManager.LogicalPose(3.5,1,48.5,Vec3d.ZERO,0,0)).position();
            witness.put("armorStandAddRejected",!target.spawnEntity(new net.minecraft.entity.decoration.ArmorStandEntity(target,inside.x,inside.y,inside.z)));
            witness.put("cloudAddRejected",!target.spawnEntity(new net.minecraft.entity.AreaEffectCloudEntity(target,inside.x,inside.y,inside.z)));
            var fallingAt=corridorBlock(view,3,0,56); var floorBefore=target.getBlockState(fallingAt);
            net.minecraft.entity.FallingBlockEntity.spawnFromBlock(target,fallingAt,floorBefore);
            witness.put("fallingBlockRejectedAndFloorKept",target.getBlockState(fallingAt).equals(floorBefore));
            // 非玩家 entity 跨維度進入：拒絕時留在原世界，不遺失。
            var cow=net.minecraft.entity.EntityType.COW.create(context.getWorld());
            var outside=CorridorGeometry.position(fixture.frame,3.5,1,-4.5);
            cow.refreshPositionAndAngles(outside.x,outside.y,outside.z,0,0); cow.setNoGravity(true); cow.setAiDisabled(true);
            context.assertTrue(context.getWorld().spawnEntity(cow),"來源世界可正常生成測試用牛");
            var moved=cow.teleportTo(new net.minecraft.world.TeleportTarget(target,inside,Vec3d.ZERO,0,0,net.minecraft.world.TeleportTarget.NO_OP));
            witness.put("crossDimensionRejected",moved==null);
            witness.put("rejectedEntityKeptAtSource",!cow.isRemoved() && context.getWorld().getEntity(cow.getUuid())==cow);
            var unmanaged=java.util.stream.StreamSupport.stream(target.iterateEntities().spliterator(),false)
                    .filter(entity -> !managedCorridorEntity(entity)).map(entity -> net.minecraft.entity.EntityType.getId(entity.getType()).toString()).toList();
            witness.put("noUnmanagedEntityInCorridorWorld",unmanaged.isEmpty());
            if(moved!=null && moved!=cow) moved.discard();
            cow.discard();
            context.assertTrue(!witness.containsValue(false),"走廊世界只容許玩家／掉落物／投射物／經驗球："+witness+" unmanaged="+unmanaged);
            fixture.trustedTeardown(tick+1,() -> {
                var left=java.util.stream.StreamSupport.stream(target.iterateEntities().spliterator(),false).filter(entity -> !managedCorridorEntity(entity)).toList();
                context.assertTrue(left.isEmpty(),"返還與清理後走廊世界不得殘留非管理 entity："+left);
                M4PerTestUniverseProbe.complete(context);
            });
        });
    }
    /**
     * /tp、/execute in … run tp 走 Entity.teleport(ServerWorld, x, y, z, flags, yaw, pitch)：原版先以 CHANGED_DIMENSION 移除原 entity
     * 才把副本加入目標世界，且不看 addEntity 回傳值。非管理 entity 被送往量子走廊世界時必須在開頭被拒（回傳 false），原 entity 留在來源世界；
     * 同世界傳送不受影響。不需要玩家 checkpoint，兩平台都實際執行。
     * API 步驟與真指令步驟各用一隻獨立的活 entity，指令步驟不會因目標已被 API 步驟移走而空過。
     */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_ifix2_command_teleport",tickLimit=100000)
    public void unmanaged_entity_command_teleport_into_superposition_stays_at_source(TestContext context) {
        M4PerTestUniverseProbe.begin(context,"unmanaged_entity_command_teleport_into_superposition_stays_at_source");
        var world=context.getWorld(); var server=world.getServer();
        var corridor=server.getWorld(dev.quantumchamber.superposition.SuperpositionWorld.KEY);
        var start=context.getAbsolute(new Vec3d(3.5,2,3.5));
        var cow=spawnHeldCow(context,start);
        var commandStart=context.getAbsolute(new Vec3d(5.5,2,3.5));
        var commandCow=spawnHeldCow(context,commandStart);
        var id=cow.getUuid(); var commandId=commandCow.getUuid(); var witness=new java.util.LinkedHashMap<String,Boolean>();
        List<String> unmanaged=List.of(); var commands=new java.util.ArrayList<String>();
        try {
            // /tp 使用的原版 API：目標為走廊世界、來源為其他世界、非管理 entity。
            witness.put("apiReturnsFalse",!cow.teleport(corridor,start.x,128,start.z,Set.of(),0,0));
            witness.put("apiKeptAtSource",!cow.isRemoved() && world.getEntity(id)==cow);
            // 真指令路徑（伺服器權限、靜默）。座標以 Locale.ROOT 固定小數輸出：GameTest 座標可達 ±1.5e7，double 直接拼接會印成科學記號，
            // Brigadier 無法解析且靜默來源不報錯。先以同一格式在來源世界內傳送作正向對照，證明指令確實解析並執行。
            var control=commandStart.add(1,0,0);
            var sameWorld=runCommand(server,commandTeleport(world,commandId,control),commands);
            witness.put("sameWorldCommandParsedCompletely",sameWorld.parsedCompletely());
            witness.put("sameWorldCommandMoved",sameWorld.results().equals(List.of("true:1")) && world.getEntity(commandId)==commandCow
                    && commandCow.getPos().squaredDistanceTo(control)<1e-12);
            // /execute in quantumchamber:superposition run tp <uuid> x y z：TeleportCommand 回傳目標數 1，但 entity 必須留在來源世界原處。
            var crossWorld=runCommand(server,commandTeleport(corridor,commandId,new Vec3d(control.x,128,control.z)),commands);
            witness.put("commandParsedCompletely",crossWorld.parsedCompletely());
            witness.put("commandExecuted",crossWorld.results().equals(List.of("true:1")));
            witness.put("commandKeptAtSource",!commandCow.isRemoved() && world.getEntity(commandId)==commandCow
                    && commandCow.getPos().squaredDistanceTo(control)<1e-12);
            witness.put("absentFromCorridor",corridor.getEntity(id)==null && corridor.getEntity(commandId)==null);
            // 同世界 API 傳送照原版執行。
            witness.put("sameWorldTeleportStillWorks",cow.teleport(world,start.x+1,start.y,start.z,Set.of(),0,0)
                    && world.getEntity(id)==cow && Math.abs(cow.getX()-start.x-1)<1e-9);
            unmanaged=java.util.stream.StreamSupport.stream(corridor.iterateEntities().spliterator(),false)
                    .filter(entity -> !managedCorridorEntity(entity)).map(entity -> net.minecraft.entity.EntityType.getId(entity.getType()).toString()).toList();
            witness.put("noUnmanagedEntityInCorridorWorld",unmanaged.isEmpty());
        } finally {
            for(var uuid : List.of(id,commandId)) {
                var live=world.getEntity(uuid); if(live!=null) live.discard();
                var stray=corridor.getEntity(uuid); if(stray!=null) stray.discard();
            }
        }
        context.assertTrue(!witness.containsValue(false),"指令跨維度傳送不得讓非管理 entity 遺失："+witness+" commands="+commands+" unmanaged="+unmanaged);
        M4PerTestUniverseProbe.complete(context);
    }
    private static net.minecraft.entity.passive.CowEntity spawnHeldCow(TestContext context,Vec3d position) {
        var cow=net.minecraft.entity.EntityType.COW.create(context.getWorld());
        cow.refreshPositionAndAngles(position.x,position.y,position.z,0,0); cow.setNoGravity(true); cow.setAiDisabled(true);
        context.assertTrue(context.getWorld().spawnEntity(cow),"來源世界可正常生成測試用牛");
        return cow;
    }
    private static String commandTeleport(net.minecraft.server.world.ServerWorld target,UUID entity,Vec3d position) {
        return String.format(java.util.Locale.ROOT,"execute in %s run tp %s %.3f %.3f %.3f",target.getRegistryKey().getValue(),entity,position.x,position.y,position.z);
    }
    private record CommandRun(boolean parsedCompletely,List<String> results) {}
    /** 以伺服器權限、靜默來源解析後執行；parsedCompletely＝無解析例外且輸入全部消耗，results＝ReturnValueConsumer 收到的 success:value。 */
    private static CommandRun runCommand(net.minecraft.server.MinecraftServer server,String command,List<String> log) {
        var results=new java.util.ArrayList<String>();
        var source=server.getCommandSource().withSilent().withReturnValueConsumer((success,value) -> results.add(success+":"+value));
        var manager=server.getCommandManager();
        var parse=manager.getDispatcher().parse(command,source);
        boolean parsed=!parse.getReader().canRead() && parse.getExceptions().isEmpty() && net.minecraft.server.command.CommandManager.getException(parse)==null;
        if(parsed) manager.execute(parse,command);
        log.add(command+" parsed="+parsed+" results="+results);
        return new CommandRun(parsed,List.copyOf(results));
    }
    /** 經驗球比照掉落物：成為 pin、跨 seam 換頁，返還時回原艙且移除 session tag，不隨清理遺失。 */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_ifix1_experience_orb",tickLimit=1000000)
    public void native_experience_orb_crosses_seam_and_returns_before_cleanup_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        M4PerTestUniverseProbe.begin(context,"native_experience_orb_crosses_seam_and_returns_before_cleanup_windows");
        var fixture=new NativeEntry(context,1); context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,tick -> {
            var sid=fixture.record().sessionUuid(); var view=fixture.pages.currentMappings(sid).instances().getFirst();
            var player=fixture.players.getFirst().player(); player.experiencePickUpDelay=1_000_000;
            var spawn=fixture.pages.toPhysical(view.ref(),new CorridorPageManager.LogicalPose(3.5,1,96.5,Vec3d.ZERO,0,0)).position();
            var orb=new net.minecraft.entity.ExperienceOrbEntity(fixture.target,spawn.x,spawn.y,spawn.z,7);
            orb.setNoGravity(true); orb.setVelocity(Vec3d.ZERO);
            context.assertTrue(fixture.target.spawnEntity(orb),"真經驗球入走廊世界");
            var orbId=orb.getUuid(); var tag="quantumchamber_session:"+sid; var witness=new java.util.LinkedHashMap<String,Boolean>();
            long waitStart=System.nanoTime();
            long deadline=waitStart+java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
            class OrbWait {
                void schedule(int testTick) {
                    context.runAtTick(testTick,() -> {
                        long now=System.nanoTime();
                        if(now>=deadline) {
                            witness.put("orbPageTriggeredRemap",false);
                            long epoch=fixture.pages.currentMappings(sid).epoch();
                            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").warn(
                                    "M2_ORB_WALL_TIMEOUT sid={} elapsedMs={} testTick={} serverTick={} epoch={}",sid,
                                    java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(now-waitStart),testTick,fixture.server.getTicks(),epoch);
                            settle(testTick,false);
                            return;
                        }
                        if(fixture.pages.currentMappings(sid).epoch()==2) { settle(testTick,true); return; }
                        schedule(testTick+1);
                    });
                }
                void settle(int testTick,boolean onTime) {
                    witness.put("orbPageTriggeredRemap",onTime);
                    var owners=fixture.pages.currentEntityOwners(sid);
                    witness.put("orbHasUniqueCurrentOwner",owners.isPresent() && owners.get().containsKey(orbId));
                    var live=fixture.target.getEntity(orbId);
                    witness.put("orbTagged",live!=null && live.getCommandTags().contains(tag));
                    fixture.trustedTeardown(testTick+1,() -> {
                        var returned=context.getWorld().getEntity(orbId);
                        witness.put("orbReturnedToSourceChamber",returned instanceof net.minecraft.entity.ExperienceOrbEntity value && value.getExperienceAmount()==7
                                && dev.quantumchamber.chamber.ChamberOccupantService.contains(dev.quantumchamber.chamber.ChamberGeometry.interiorBox(fixture.frame),value.getBoundingBox()));
                        witness.put("orbTagRemoved",returned!=null && !returned.getCommandTags().contains(tag));
                        if(returned!=null) returned.discard();
                        var stray=fixture.target.getEntity(orbId); if(stray!=null) stray.discard();
                        context.assertTrue(!witness.containsValue(false),"經驗球必須比照掉落物搬運與返還："+witness);
                        M4PerTestUniverseProbe.complete(context);
                    });
                }
            }
            new OrbWait().schedule(tick+1);
        });
    }
    /**
     * 肩上鸚鵡只以 NBT 存在玩家身上：走廊內觸發原版「放下肩上 entity」（此處以受傷觸發，同路徑還有跳躍落下、碰水、飛行、睡眠、
     * 粉雪、riptide、死亡、切換旁觀）時，不得交給走廊世界拒絕後被原版清空而永久遺失；返還原艙後仍在肩上，一般世界的原版放下照常。
     */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_ifix2_shoulder_parrot",tickLimit=100000)
    public void native_shoulder_parrot_stays_on_shoulder_in_corridor_and_returns_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        M4PerTestUniverseProbe.begin(context,"native_shoulder_parrot_stays_on_shoulder_in_corridor_and_returns_windows");
        var fixture=new NativeEntry(context,1); context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,tick -> {
            var player=fixture.players.getFirst().player(); player.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
            // 比照原版 ShoulderRidingEntity.mountOnto：以完整 entity NBT（含 id 與 UUID）放上肩膀，不在任何世界生成實體。
            var parrot=net.minecraft.entity.EntityType.PARROT.create(context.getWorld()); parrot.setOwner(player);
            var shoulder=new NbtCompound();
            context.assertTrue(parrot.saveSelfNbt(shoulder),"鸚鵡 NBT 必須可保存");
            var parrotId=parrot.getUuid();
            player.setOnGround(true);
            context.assertTrue(player.getServerWorld()==fixture.target && player.addShoulderEntity(shoulder),"走廊內玩家肩上放置鸚鵡");
            long placed=player.getWorld().getTime();
            // 原版放上肩膀後 20 tick 內不會放下；等窗口確實開啟，受傷才會真的走到 dropShoulderEntities。
            // 跨維度 teleport 後未 ACK 的玩家處於 teleportation state，原版視為對所有傷害無敵；比照真 client 先確認 teleport。
            when(context,tick+1,() -> player.getWorld().getTime()>placed+21,armed -> {
                fixture.players.getFirst().confirmTeleport();
                var witness=new java.util.LinkedHashMap<String,Boolean>();
                witness.put("damageReachesDropLogic",!player.isInTeleportationState() && !player.isInvulnerableTo(player.getDamageSources().outOfWorld()));
                player.damage(player.getDamageSources().outOfWorld(),0.0f);
                witness.put("dropWindowOpen",player.getWorld().getTime()>placed+20);
                witness.put("stillInCorridor",player.getServerWorld()==fixture.target);
                witness.put("shoulderKept",sameShoulderParrot(player.getShoulderEntityLeft(),parrotId));
                witness.put("noParrotEntityInAnyWorld",entityInAnyWorld(fixture.server,parrotId)==null);
                context.assertTrue(!witness.containsValue(false),"走廊內肩上鸚鵡不得因放下被拒而遺失："+witness+" shoulder="+player.getShoulderEntityLeft());
                fixture.trustedTeardown(armed+1,() -> {
                    var returned=new java.util.LinkedHashMap<String,Boolean>();
                    returned.put("shoulderKeptAfterReturn",sameShoulderParrot(player.getShoulderEntityLeft(),parrotId));
                    // 正向對照：回到一般世界後同一觸發照原版放下，證明攔截只限走廊世界（返還同樣是跨維度 teleport，先確認）。
                    fixture.players.getFirst().confirmTeleport();
                    returned.put("damageReachesDropLogic",!player.isInTeleportationState());
                    player.damage(player.getDamageSources().outOfWorld(),0.0f);
                    var dropped=context.getWorld().getEntity(parrotId);
                    returned.put("vanillaDropInSourceWorld",dropped instanceof net.minecraft.entity.passive.ParrotEntity value && value.isTamed()
                            && player.getUuid().equals(value.getOwnerUuid()) && player.getShoulderEntityLeft().isEmpty());
                    if(dropped!=null) dropped.discard();
                    context.assertTrue(!returned.containsValue(false),"返還後鸚鵡仍在肩上，一般世界原版放下照常："+returned);
                    M4PerTestUniverseProbe.complete(context);
                });
            });
        });
    }
    private static boolean sameShoulderParrot(NbtCompound shoulder,UUID id) {
        return !shoulder.isEmpty() && "minecraft:parrot".equals(shoulder.getString("id")) && shoulder.containsUuid("UUID") && shoulder.getUuid("UUID").equals(id);
    }
    private static net.minecraft.entity.Entity entityInAnyWorld(net.minecraft.server.MinecraftServer server,UUID id) {
        for(var world : server.getWorlds()) { var entity=world.getEntity(id); if(entity!=null) return entity; }
        return null;
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task4_reconnect",tickLimit=100000)
    public void native_channel_disconnect_and_join_queue_block_movement_until_next_tick_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,2); context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,activeTick -> {
            var initial=fixture.record(); var offline=fixture.players.remove(1); var id=offline.player().getUuid();
            var profile=offline.player().getGameProfile(); offline.disconnect();
            context.assertTrue(offline.disconnectTick()==fixture.server.getTicks() && offline.disconnectOnThread(),
                    "真channel關閉必須進入Fabric DISCONNECT事件與server thread");
            context.assertTrue(fixture.server.getPlayerManager().getPlayer(id)==null,"原生disconnect移除真正online玩家");
            fixture.power();
            when(context,activeTick+1,() -> fixture.record().participants().stream().anyMatch(SessionRecoveryRecord.Participant::returned),returnedTick -> {
                context.assertTrue(SessionRecoveryRecord.sameParticipantSources(initial.participants(),fixture.record().participants()),
                        "離線返還仍保留完整UUID cohort與逐欄來源snapshot");
                context.assertTrue(fixture.record().participants().stream().filter(person -> person.playerUuid().equals(id))
                        .noneMatch(SessionRecoveryRecord.Participant::returned),"離線者不可被當作returned");
                var rejoined=new ConnectedGameTestPlayer(context.getWorld(),profile); fixture.players.add(rejoined);
                context.assertEquals(fixture.server.getTicks(),rejoined.joinTick(),"真JOIN callback已觸發");
                context.assertTrue(rejoined.player().getServerWorld()==fixture.target,"JOIN callback只能queue，原生playerdata仍在fixed world");
                rejoined.confirmTeleport();
                var before=rejoined.player().getPos();
                rejoined.player().networkHandler.onPlayerMove(new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.Full(
                        before.x+0.125,before.y,before.z,rejoined.player().getYaw(),rejoined.player().getPitch(),false));
                context.assertEquals(before,rejoined.player().getPos(),"JOIN queue等待下一tick期間封鎖真handler正常移動");
                when(context,returnedTick+1,() -> fixture.record()==null && dev.quantumchamber.chamber.ChamberSessions.gateway()
                        .presence(fixture.server,initial.chamberUuid())==dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE,finishedTick -> {
                    try {
                        context.assertTrue(fixture.server.getTicks()>rejoined.joinTick(),"不能於JOIN當tick返還");
                        context.assertTrue(rejoined.player().getServerWorld()==context.getWorld(),"下一tick由真backend回同一source");
                        context.assertTrue(dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(context.getWorld(),fixture.frame.controllerPos()),
                                "離線cohort重登返還完成後才OFF解保護");
                        rejoined.confirmTeleport();
                        var returned=rejoined.player().getPos();
                        rejoined.player().networkHandler.onPlayerMove(new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.Full(
                                returned.x+0.125,returned.y,returned.z,rejoined.player().getYaw(),rejoined.player().getPitch(),false));
                        context.assertTrue(Math.abs(rejoined.player().getX()-returned.x-0.125)<1e-9,"recovery完成後恢復正常網路移動");
                        context.complete();
                    } finally { offline.close(); fixture.close(); }
                });
            });
        });
    }
    /** RETURNING 只凍結尚未返還者：離線者未回來時，已返還者仍可正常網路移動；原艙保護與玩家所有權不變，離線者重連後才返還。 */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_ifix1_returned_not_frozen",tickLimit=100000)
    public void native_returned_participant_moves_while_offline_member_pending_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        M4PerTestUniverseProbe.begin(context,"native_returned_participant_moves_while_offline_member_pending_windows");
        var fixture=new NativeEntry(context,2); context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,activeTick -> {
            var initial=fixture.record(); var online=fixture.players.getFirst(); var id=online.player().getUuid();
            var offline=fixture.players.remove(1); var absent=offline.player().getUuid(); var profile=offline.player().getGameProfile();
            offline.disconnect();
            fixture.power();
            when(context,activeTick+1,() -> fixture.record()!=null && fixture.record().participants().stream()
                    .anyMatch(person -> person.playerUuid().equals(id) && person.returned()),returnedTick -> {
                var server=fixture.server; var journal=SessionRecoveryState.get(server);
                var witness=new java.util.LinkedHashMap<String,Boolean>();
                witness.put("durableReturning",fixture.record().state()==SessionState.RETURNING);
                witness.put("offlinePending",fixture.record().participants().stream().anyMatch(person -> person.playerUuid().equals(absent) && !person.returned()));
                witness.put("returnedAtSource",online.player().getServerWorld()==context.getWorld());
                witness.put("returnedNotBlocked",!dev.quantumchamber.persistence.SessionRecoveryManager.blocks(id,server));
                witness.put("offlineStillBlocked",dev.quantumchamber.persistence.SessionRecoveryManager.blocks(absent,server));
                online.confirmTeleport(); var before=online.player().getPos();
                online.player().networkHandler.onPlayerMove(new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.Full(
                        before.x+0.125,before.y,before.z,online.player().getYaw(),online.player().getPitch(),false));
                witness.put("returnedMovesNatively",Math.abs(online.player().getX()-before.x-0.125)<1e-9);
                witness.put("sourceStillProtected",!dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(context.getWorld(),fixture.frame.controllerPos()));
                witness.put("returnedStillOwnedByCohort",!journal.participantsAvailable(List.of(id)));
                witness.put("notReleased",!fixture.pages.releaseComplete(initial.sessionUuid()) && journal.flushedRecords().containsKey(initial.sessionUuid()));
                context.assertTrue(!witness.containsValue(false),"RETURNING 只凍結尚未返還者："+witness);
                var rejoined=new ConnectedGameTestPlayer(context.getWorld(),profile); fixture.players.add(rejoined);
                when(context,returnedTick+1,() -> fixture.record()==null && dev.quantumchamber.chamber.ChamberSessions.gateway()
                        .presence(server,initial.chamberUuid())==dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE,finishedTick -> {
                    try {
                        context.assertTrue(rejoined.player().getServerWorld()==context.getWorld()
                                && dev.quantumchamber.chamber.ChamberOccupantService.contains(dev.quantumchamber.chamber.ChamberGeometry.interiorBox(fixture.frame),
                                        rejoined.player().getBoundingBox()),"離線者重連後才由真 backend 返還同一來源艙");
                        context.assertTrue(dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(context.getWorld(),fixture.frame.controllerPos()),
                                "全員返還與最後 lease 收尾後，LOW 才解除來源保護");
                        M4PerTestUniverseProbe.complete(context);
                    } finally { offline.close(); fixture.close(); }
                });
            });
        });
    }
    /** 返還移動的原生例外保留 cause 與 UUID／來源／目的 world 並去重；recovery 的移動失敗同樣只記一次 WARN，故障解除後正常返還。 */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_ifix1_transfer_diagnostics",tickLimit=100000)
    public void native_return_move_exception_logs_cause_once_then_recovers_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        M4PerTestUniverseProbe.begin(context,"native_return_move_exception_logs_cause_once_then_recovers_windows");
        var fixture=new NativeEntry(context,1); context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,tick -> {
            var initial=fixture.record(); var player=fixture.players.getFirst().player(); var id=player.getUuid();
            // teleport fault 與 log capture 是本測試專用 hook：斷言失敗或等待逾時也必須移除，不得殘留到後續 batch。
            var hooks=new TestHooks();
            var capture=new LogCapture("quantumchamber"); hooks.add(capture::close);
            var fault=new TeleportExceptionFault(id,context.getWorld()); TELEPORT_FAULTS.put(fixture.server,fault);
            hooks.add(() -> TELEPORT_FAULTS.remove(fixture.server,fault));
            try { fixture.power(); } catch(RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            whenUntil(context,tick+1,() -> fault.hits>=5,faulted -> {
                var witness=new java.util.LinkedHashMap<String,Boolean>(); int hits; int transferCount; int pendingCount;
                try {
                    fault.armed=false; hits=fault.hits;
                    var transfer=capture.matching(org.apache.logging.log4j.Level.WARN,"原生移動例外",id.toString());
                    var pending=capture.matching(org.apache.logging.log4j.Level.WARN,"返還移動尚未確認",initial.sessionUuid().toString(),id.toString());
                    transferCount=transfer.size(); pendingCount=pending.size();
                    witness.put("repeatedAttempts",hits>=5);
                    witness.put("transferWarnOnce",transfer.size()==1);
                    witness.put("transferKeepsCause",transfer.size()==1 && transfer.getFirst().thrown()!=null
                            && String.valueOf(transfer.getFirst().thrown().getMessage()).contains("受控原生 teleport 例外"));
                    witness.put("transferNamesWorlds",transfer.size()==1 && transfer.getFirst().message().contains("quantumchamber:superposition")
                            && transfer.getFirst().message().contains(context.getWorld().getRegistryKey().getValue().toString()));
                    witness.put("recoveryPendingWarnOnce",pending.size()==1);
                } finally { hooks.release(); }
                context.assertTrue(!witness.containsValue(false),"移動例外必須保留 cause 並去重記錄："+witness+" hits="+hits
                        +" transfer="+transferCount+" pending="+pendingCount);
                when(context,faulted+1,() -> fixture.record()==null && dev.quantumchamber.chamber.ChamberSessions.gateway()
                        .presence(fixture.server,initial.chamberUuid())==dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE,done -> {
                    try {
                        context.assertTrue(player.getServerWorld()==context.getWorld(),"故障解除後由真 backend 正常返還來源艙");
                        M4PerTestUniverseProbe.complete(context);
                    } finally { fixture.close(); }
                });
            },System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(30),hooks);
        });
    }
    /**
     * H4：凍結中的移動封包被丟棄時，伺服器送回自己的權威位置。同一玩家每 CORRECTION_INTERVAL_TICKS（10）最多一次：同一 tick（S）
     * 連送 20 個只修正一次，之後連續 20 ticks 各送一個，恰在 S+interval 與 S+2*interval 修正。位置是伺服器現值（絕對座標），
     * 視角以相對 0 送出，不把客戶端鏡頭拉回伺服器的舊朝向。
     */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m5_h4_freeze_correction",tickLimit=100000)
    public void native_frozen_movement_gets_throttled_position_corrections_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        M4PerTestUniverseProbe.begin(context,"native_frozen_movement_gets_throttled_position_corrections_windows");
        var fixture=new NativeEntry(context,1); context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,tick -> {
            var connection=fixture.players.getFirst(); var player=connection.player(); var id=player.getUuid();
            var chamber=fixture.record().chamberUuid();
            // teleport fault 讓返還移動持續失敗，玩家停在 durable RETURNING 的凍結中；斷言失敗或等待逾時也必須移除，不得殘留到後續 batch。
            var hooks=new TestHooks();
            var fault=new TeleportExceptionFault(id,context.getWorld()); TELEPORT_FAULTS.put(fixture.server,fault);
            hooks.add(() -> TELEPORT_FAULTS.remove(fixture.server,fault));
            try { fixture.power(); } catch(RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            when(context,tick+1,() -> fixture.returning() && fault.hits>=1,frozen -> {
                positionCorrections(connection);
                var anchor=player.getPos(); var corrections=new java.util.ArrayList<FrozenCorrection>();
                for(int step=1;step<=20;step++) frozenMove(player,anchor,step);
                for(var packet : positionCorrections(connection)) corrections.add(new FrozenCorrection(fixture.server.getTicks(),true,packet));
                frozenMoves(context,connection,anchor,frozen+1,20,corrections,last -> {
                    int interval=dev.quantumchamber.persistence.SessionRecoveryManager.CORRECTION_INTERVAL_TICKS;
                    var burst=corrections.stream().filter(FrozenCorrection::burst).map(FrozenCorrection::serverTick).toList();
                    var spread=corrections.stream().filter(correction -> !correction.burst()).map(FrozenCorrection::serverTick).toList();
                    var witness=new java.util.LinkedHashMap<String,Boolean>();
                    try {
                        witness.put("stillFrozen",fixture.returning() && player.getServerWorld()==fixture.target
                                && dev.quantumchamber.persistence.SessionRecoveryManager.blocks(id,fixture.server));
                        witness.put("serverPositionHeld",player.getPos().equals(anchor));
                        witness.put("burstCorrectedOnce",burst.size()==1);
                        // burst 在 server tick S；之後 S+1..S+20 各一個封包，修正必須恰在 S+interval 與 S+2*interval。
                        witness.put("spreadCorrectedAtExactInterval",burst.size()==1
                                && spread.equals(List.of(burst.getFirst()+interval,burst.getFirst()+2*interval)));
                        witness.put("correctionsSpacedByInterval",java.util.stream.IntStream.range(1,corrections.size())
                                .allMatch(i -> corrections.get(i).serverTick()-corrections.get(i-1).serverTick()>=interval));
                        witness.put("serverAuthoritativePosition",corrections.stream().allMatch(correction -> correction.packet().getX()==anchor.x
                                && correction.packet().getY()==anchor.y && correction.packet().getZ()==anchor.z));
                        witness.put("viewNotPulledBack",corrections.stream().allMatch(correction -> correction.packet().getFlags().equals(Set.of(
                                net.minecraft.network.packet.s2c.play.PositionFlag.Y_ROT,net.minecraft.network.packet.s2c.play.PositionFlag.X_ROT))
                                && correction.packet().getYaw()==0f && correction.packet().getPitch()==0f));
                    } finally { hooks.release(); }
                    context.assertTrue(!witness.containsValue(false),"凍結中的移動封包必須得到節流的位置修正："+witness
                            +" interval="+interval+" burstTicks="+burst+" spreadTicks="+spread);
                    when(context,last+1,() -> fixture.record()==null && dev.quantumchamber.chamber.ChamberSessions.gateway()
                            .presence(fixture.server,chamber)==dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE,done -> {
                        try {
                            context.assertTrue(player.getServerWorld()==context.getWorld(),"故障解除後由真 backend 正常返還來源艙");
                            M4PerTestUniverseProbe.complete(context);
                        } finally { fixture.close(); }
                    });
                },hooks);
            },hooks);
        });
    }
    private record FrozenCorrection(int serverTick,boolean burst,net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket packet) { }
    /** 客戶端在凍結中繼續移動與轉頭：每一步往 +x 漂 0.125 格、yaw 加 1 度。 */
    private static void frozenMove(ServerPlayerEntity player,Vec3d anchor,int step) {
        player.networkHandler.onPlayerMove(new net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket.Full(
                anchor.x+0.125*step,anchor.y,anchor.z,player.getYaw()+step,player.getPitch(),false));
    }
    /** 從 tick 起每 tick 送一個凍結中的移動封包，共 count 個；每次立即讀出 outbound 的位置修正，最後以最後一個 tick 呼叫 done。 */
    private static void frozenMoves(TestContext context,ConnectedGameTestPlayer connection,Vec3d anchor,int tick,int count,
            List<FrozenCorrection> corrections,java.util.function.IntConsumer done,TestHooks hooks) {
        context.runAtTick(tick,() -> {
            try {
                frozenMove(connection.player(),anchor,count);
                for(var packet : positionCorrections(connection))
                    corrections.add(new FrozenCorrection(connection.player().getServer().getTicks(),false,packet));
                if(count>1) frozenMoves(context,connection,anchor,tick+1,count-1,corrections,done,hooks);
                else done.accept(tick);
            } catch(RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
        });
    }
    /** 讀出並釋放玩家連線已送出的封包，只回傳位置修正（PlayerPositionLookS2CPacket）；flush 與讀取見 {@link ConnectedGameTestPlayer#drainOutbound}。 */
    private static List<net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket> positionCorrections(ConnectedGameTestPlayer connection) {
        return connection.drainOutbound(net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket.class);
    }
    /** 正常 Buff 到期／喝牛奶觸發的整組返還記 INFO、不附 stack；SUPERPOSITION 與 ARMING 兩種路徑都不得以 WARN＋stack 冒充故障。 */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_ifix1_normal_end_info",tickLimit=100000)
    public void native_buff_loss_return_logs_info_without_stack_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        M4PerTestUniverseProbe.begin(context,"native_buff_loss_return_logs_info_without_stack_windows");
        var fixture=new NativeEntry(context,1); context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,tick -> {
            var first=fixture.record(); var player=fixture.players.getFirst().player();
            // log capture 是本測試專用 hook：任一段等待逾時或斷言失敗都必須移除。
            var hooks=new TestHooks();
            var capture=new LogCapture("quantumchamber"); hooks.add(capture::close);
            try { drink(context,player,new net.minecraft.item.ItemStack(net.minecraft.item.Items.MILK_BUCKET)); }
            catch(RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            java.util.function.BooleanSupplier idle=() -> fixture.record()==null && dev.quantumchamber.chamber.ChamberSessions.gateway()
                    .presence(fixture.server,first.chamberUuid())==dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE;
            when(context,tick+1,idle,idleTick -> {
                player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE,1_000_000));
                when(context,idleTick+1,() -> fixture.record()!=null && fixture.record().state()==SessionState.ARMING,armingTick -> {
                    var second=fixture.record();
                    player.removeStatusEffect(ModEffects.QUANTUM_STATE);
                    when(context,armingTick+1,idle,doneTick -> {
                        var witness=new java.util.LinkedHashMap<String,Boolean>();
                        try {
                            for(var entry : Map.of("superposition",first.sessionUuid(),"arming",second.sessionUuid()).entrySet()) {
                                var infos=capture.matching(org.apache.logging.log4j.Level.INFO,"正常結束",entry.getValue().toString());
                                var warns=capture.matching(org.apache.logging.log4j.Level.WARN,entry.getValue().toString());
                                witness.put(entry.getKey()+"InfoWithoutStack",infos.size()==1 && infos.getFirst().thrown()==null);
                                witness.put(entry.getKey()+"NoWarn",warns.isEmpty());
                            }
                        } finally { hooks.release(); }
                        context.assertTrue(!witness.containsValue(false),"正常 Buff 失效返還必須記 INFO 不附 stack："+witness);
                        fixture.power();
                        when(context,doneTick+1,() -> dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(context.getWorld(),fixture.frame.controllerPos()),off -> {
                            fixture.close(); M4PerTestUniverseProbe.complete(context);
                        });
                    },hooks);
                },hooks);
            },hooks);
        });
    }
    /** ARMING 中止只拉回確實被本 session 移動、或目前真的在走廊世界的參與者；從未進走廊的在線成員保持原地。 */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_ifix1_arming_rollback_scope",tickLimit=100000)
    public void native_arming_abort_leaves_unentered_members_in_place_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        M4PerTestUniverseProbe.begin(context,"native_arming_abort_leaves_unentered_members_in_place_windows");
        var fixture=new NativeEntry(context,2); context.waitAndRun(2,fixture::power);
        when(context,3,() -> fixture.record()!=null,armingTick -> {
            context.assertEquals(SessionState.ARMING,fixture.record().state(),"先證實 geometry 準備期，尚無人被移動");
            var entries=new java.util.HashSet<UUID>();
            if(CORRIDOR_ENTRIES.putIfAbsent(fixture.server,entries)!=null) throw new IllegalStateException("corridor entry observer 不可重複安裝");
            // corridor entry observer 是本測試專用 hook：等待逾時或例外也必須移除，否則後續安裝者會連鎖失敗。
            var hooks=new TestHooks(); hooks.add(() -> CORRIDOR_ENTRIES.remove(fixture.server,entries));
            var walker=fixture.players.get(0).player(); var lapsed=fixture.players.get(1).player();
            var walked=CorridorGeometry.position(fixture.frame,4.5,1,4.5);
            var lapsedPose=lapsed.getPos();
            try {
                walker.refreshPositionAndAngles(walked.x,walked.y,walked.z,33,4); walker.setVelocity(Vec3d.ZERO);
                lapsed.removeStatusEffect(ModEffects.QUANTUM_STATE);
            } catch(RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            when(context,armingTick+1,fixture::returning,returnTick -> {
                hooks.release();
                var witness=new java.util.LinkedHashMap<String,Boolean>();
                witness.put("nobodyEnteredCorridor",entries.isEmpty());
                witness.put("walkerKeptItsOwnPose",walker.getServerWorld()==context.getWorld() && walker.getPos().squaredDistanceTo(walked)<1e-12
                        && Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(walker.getYaw()-33))<1e-4);
                witness.put("lapsedMemberUnmoved",lapsed.getServerWorld()==context.getWorld() && lapsed.getPos().squaredDistanceTo(lapsedPose)<1e-12);
                witness.put("rollbackKeepsCurrentEffects",!fixture.record().restoreEntryEffectOnReturn());
                context.assertTrue(!witness.containsValue(false),"ARMING 中止不得拉回從未進走廊的成員："+witness);
                fixture.trustedTeardown(returnTick+1,() -> {
                    context.assertTrue(walker.getPos().squaredDistanceTo(walked)<1e-12,"返還收尾也不改寫仍在原艙內的成員位置");
                    M4PerTestUniverseProbe.complete(context);
                });
            },hooks);
        });
    }
    /**
     * 跨維度 teleport 不重設玩家速度；帶速度的玩家返還時原生 move 會回報 pose 未確認、但人已在原艙內，下一 tick 自然接續。
     * 這種暫態不是移動失敗，不得記「返還移動尚未確認」WARN。
     */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_ifix1_moving_return_quiet",tickLimit=100000)
    public void native_moving_player_return_logs_no_pending_move_warning_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        M4PerTestUniverseProbe.begin(context,"native_moving_player_return_logs_no_pending_move_warning_windows");
        var fixture=new NativeEntry(context,1); context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,tick -> {
            var initial=fixture.record(); var player=fixture.players.getFirst().player();
            player.setVelocity(0.25,0,-0.125);
            // log capture 是本測試專用 hook：等待逾時或斷言失敗也必須移除。
            var hooks=new TestHooks();
            var capture=new LogCapture("quantumchamber"); hooks.add(capture::close);
            try { fixture.power(); } catch(RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            when(context,tick+1,() -> fixture.record()==null && dev.quantumchamber.chamber.ChamberSessions.gateway()
                    .presence(fixture.server,initial.chamberUuid())==dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE,done -> {
                try {
                    List<LogCapture.Entry> pending;
                    try { pending=capture.matching(org.apache.logging.log4j.Level.WARN,"返還移動尚未確認",initial.sessionUuid().toString()); }
                    finally { hooks.release(); }
                    context.assertTrue(player.getServerWorld()==context.getWorld() && dev.quantumchamber.chamber.ChamberOccupantService.contains(
                            dev.quantumchamber.chamber.ChamberGeometry.interiorBox(fixture.frame),player.getBoundingBox()),"帶速度的玩家仍由真 backend 返還原艙");
                    context.assertTrue(pending.isEmpty(),"人已在原艙內的 pose 暫態不得記移動失敗 WARN："+pending.size());
                    M4PerTestUniverseProbe.complete(context);
                } finally { fixture.close(); }
            },hooks);
        });
    }
    private static final Map<net.minecraft.server.MinecraftServer,TeleportExceptionFault> TELEPORT_FAULTS=new java.util.IdentityHashMap<>();
    private static final class TeleportExceptionFault {
        final UUID player; final net.minecraft.server.world.ServerWorld destination; int hits; boolean armed=true;
        TeleportExceptionFault(UUID player,net.minecraft.server.world.ServerWorld destination) { this.player=player; this.destination=destination; }
    }
    /** testmod mixin 在 ServerPlayerEntity.teleportTo 開頭呼叫；只對 own 玩家、own 目的 world 受控丟例外。 */
    public static void beforePlayerTeleport(ServerPlayerEntity player,net.minecraft.world.TeleportTarget target) {
        if(player.getServer()==null || !player.getServer().isOnThread()) return;
        var fault=TELEPORT_FAULTS.get(player.getServer());
        if(fault==null || !fault.player.equals(player.getUuid()) || target.world()!=fault.destination) return;
        fault.hits++;
        if(fault.armed) throw new IllegalStateException("M2 GameTest 受控原生 teleport 例外："+player.getUuid());
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task4_native_low",tickLimit=100000)
    public void native_external_low_returns_cohort_before_source_unlock_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,2);
        fixture.players.get(0).player().refreshPositionAndAngles(CorridorGeometry.position(fixture.frame,4.25,2,4.25),17,9);
        fixture.players.get(1).player().refreshPositionAndAngles(CorridorGeometry.position(fixture.frame,2.25,3,2.25),18,10);
        context.waitAndRun(2,fixture::power);
        when(context,3,fixture::activeReady,activeTick -> {
            var initial=fixture.record();
            var renewed=fixture.players.getFirst().player();
            renewed.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE,900,2));
            var renewedNbt=renewed.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt();
            fixture.power();
            context.assertTrue(!context.getWorld().isReceivingRedstonePower(fixture.frame.controllerPos()),
                    "先由真外部拉桿切至LOW");
            context.assertEquals(SessionState.RETURNING,fixture.record().state(),"真LOW立即進入持久RETURNING");
            context.assertTrue(!dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(
                    context.getWorld(),fixture.frame.controllerPos()),"返還尚待處理時原艙保持保護");
            when(context,activeTick+1,() -> fixture.players.stream().allMatch(connection -> connection.player().getServerWorld()==context.getWorld()),returnedTick -> {
                var returning=fixture.record();
                context.assertTrue(returning!=null && returning.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned),
                        "真player checkpoint之後完整cohort returned才checked落盤");
                context.assertTrue(SessionRecoveryRecord.sameParticipantSources(initial.participants(),returning.participants()),
                        "返還floor placement不可回寫入場來源pose／NBT");
                context.assertTrue(!dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(context.getWorld(),fixture.frame.controllerPos()),
                        "全員returned仍須等最後lease與coordinator收尾");
            });
            context.runAtTick(activeTick+200,() -> {
                try {
                    for(var connection : fixture.players) {
                        var player=connection.player();
                        context.assertTrue(player.getServerWorld()==context.getWorld(),"斷電必須由真backend回到同一來源world");
                        context.assertTrue(dev.quantumchamber.chamber.ChamberOccupantService.contains(
                                dev.quantumchamber.chamber.ChamberGeometry.interiorBox(fixture.frame),player.getBoundingBox()),
                                "返還後全身位於有限原艙interior");
                    }
                    fixture.assertInventory();
                    context.assertEquals(CorridorGeometry.position(fixture.frame,2.5,1,1.5),fixture.players.get(0).player().getPos(),"A依來源z/x排序落在第二個floor slot");
                    context.assertEquals(CorridorGeometry.position(fixture.frame,1.5,1,1.5),fixture.players.get(1).player().getPos(),"B依來源z/x排序落在第一個floor slot");
                    context.assertEquals(renewedNbt,renewed.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt(),"committed false完整保留新900/amp2當下效果");
                    for(var connection : fixture.players) context.assertEquals(Optional.of(new PlayerRecoveryCheckpoint(initial.sessionUuid(),
                            PlayerRecoveryCheckpoint.AppliedPolicy.KEEP_CURRENT)),((PlayerRecoveryCheckpointAccess)connection.player()).quantumchamber$getRecoveryCheckpoint(),
                            "每個真人持有同sid、false policy持久marker");
                    context.assertTrue(!SessionRecoveryState.get(fixture.server).flushedRecords().containsKey(initial.sessionUuid()),
                            "完整返還及最後lease清理之後journal才移除");
                    context.assertEquals(dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE,
                            dev.quantumchamber.chamber.ChamberSessions.gateway().presence(fixture.server,initial.chamberUuid()),
                            "真收尾完成後移除runtime session");
                    context.assertTrue(dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(
                            context.getWorld(),fixture.frame.controllerPos()),"真返還完成後來源coordinator才解除保護");
                    context.complete();
                } finally { fixture.close(); }
            });
        });
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_r1_boundary_publish",tickLimit=100000)
    public void native_projection_identified_before_budget_split_publish_windows(TestContext context) { projectionBoundary(context,false); }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_r1_boundary_cancel",tickLimit=100000)
    public void native_projection_identified_before_budget_split_cancel_windows(TestContext context) { projectionBoundary(context,true); }
    private static void projectionBoundary(TestContext context,boolean cancel) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new TrustedSpace(context,Direction.NORTH,1); fixture.prepare();
        when(context,1,() -> fixture.manager.ready(fixture.prepared),initialTick -> {
            fixture.commit(); var before=fixture.manager.currentMappings(fixture.session).instances().getFirst();
            // 真1536格rear-open布局36939次changed writes；C在36792，4096週期內4024，尚餘147次，天然跨tick。
            var prepared=fixture.manager.prepareRemap(fixture.session,1,Set.of(0L,1L));
            var target=prepared.target().instances().getFirst();
            var position=BlockPos.ofFloored(fixture.manager.toPhysical(target.ref(),
                    new CorridorPageManager.LogicalPose(3.5,6,0.5,Vec3d.ZERO,0,0)).position());
            RuntimeException[] finding={null};
            when(context,initialTick+1,() -> fixture.target.getBlockEntity(position) instanceof dev.quantumchamber.chamber.ChamberControllerBlockEntity
                    && !fixture.manager.ready(prepared),boundaryTick -> {
                var replica=(dev.quantumchamber.chamber.ChamberControllerBlockEntity)fixture.target.getBlockEntity(position);
                try { assertProjection(context,replica,fixture.initial.chamberUuid(),"4096邊界C真建立同tick必須已標識"); }
                catch(RuntimeException expectedFinding) { finding[0]=expectedFinding; }
                context.assertEquals(1L,fixture.manager.currentMappings(fixture.session).epoch(),"邊界仍未publish新mapping");
                org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("Task3 R1 boundary：SID={} cancel={} tick={} C={} kind={} UUID={} ready=false",
                        fixture.session,cancel,fixture.target.getServer().getTicks(),position,replica.instanceKind(),replica.chamberUuid());
                if(cancel) {
                    fixture.manager.retire(fixture.manager.cancelPrepared(prepared));
                    context.runAtTick(boundaryTick+1,() -> {
                        context.assertTrue(fixture.target.getBlockEntity(position)==replica,"取消下一tick Controller尚未被清理");
                        context.assertTrue(replica.powerInitialized(),"取消下一tick已經過真load-sync，身分仍需正確");
                        try { assertProjection(context,replica,fixture.initial.chamberUuid(),"取消後load-sync下一tick也保持來源身分"); }
                        catch(RuntimeException expectedFinding) { if(finding[0]==null) finding[0]=expectedFinding; }
                        fixture.returnTrusted();
                        when(context,boundaryTick+2,() -> fixture.manager.releaseComplete(fixture.session),ignored -> {
                            fixture.assertComplete(); if(finding[0]!=null) throw finding[0]; context.complete();
                        });
                    });
                } else {
                    when(context,boundaryTick+1,() -> fixture.manager.ready(prepared),readyTick -> {
                        assertProjection(context,replica,fixture.initial.chamberUuid(),"完整ready仍正確projection");
                        var player=fixture.players.getFirst().player();
                        var batch=fixture.manager.beginRemap(prepared,Map.of(player.getUuid(),before.ref()));
                        move(fixture.target,player,batch.moves().getFirst().after());
                        fixture.manager.retire(fixture.manager.commitRemap(batch));
                        context.assertEquals(2L,fixture.manager.currentMappings(fixture.session).epoch(),"真actual-cohort核對後publish epoch2");
                        fixture.returnTrusted();
                        when(context,readyTick+1,() -> fixture.manager.releaseComplete(fixture.session),ignored -> {
                            fixture.assertComplete(); if(finding[0]!=null) throw finding[0]; context.complete();
                        });
                    });
                }
            });
        });
    }
    private static void assertProjection(TestContext context,dev.quantumchamber.chamber.ChamberControllerBlockEntity replica,UUID chamber,String phase) {
        context.assertTrue(replica.instanceKind()==ChamberInstanceKind.PROJECTION && chamber.equals(replica.chamberUuid()),phase);
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_r1_source_replace",tickLimit=100000)
    public void native_replaced_source_controller_never_rolls_to_snapshot_windows(TestContext context) { invalidSource(context,true); }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_r1_source_uuid",tickLimit=100000)
    public void native_changed_source_uuid_never_rolls_to_snapshot_windows(TestContext context) { invalidSource(context,false); }
    private static void invalidSource(TestContext context,boolean replacement) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,2); context.waitAndRun(2,fixture::power);
        when(context,3,() -> fixture.record()!=null,tick -> {
            var initial=fixture.record(); var original=fixture.controller(); var player=fixture.players.getFirst().player();
            var current=CorridorGeometry.position(fixture.frame,4.5,1,4.5);
            player.refreshPositionAndAngles(current,123,23); player.setVelocity(Vec3d.ZERO);
            var effects=player.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt();
            if(replacement) {
                context.getWorld().removeBlockEntity(fixture.frame.controllerPos());
                var changed=new dev.quantumchamber.chamber.ChamberControllerBlockEntity(fixture.frame.controllerPos(),original.getCachedState());
                changed.setChamberUuid(initial.chamberUuid()); context.getWorld().addBlockEntity(changed);
                context.assertTrue(fixture.controller()!=original && original.isRemoved(),"來源真的替換成另一instance，UUID仍相同");
            } else { original.setChamberUuid(UUID.randomUUID()); original.markDirty(); }
            when(context,tick+1,() -> SessionRecoveryState.get(fixture.server).flushedRecords().get(initial.sessionUuid()).state()==SessionState.RETURNING,failedTick -> {
                RuntimeException finding=null;
                try {
                    context.assertTrue(player.getServerWorld()==context.getWorld() && player.getPos().squaredDistanceTo(current)<1e-12
                            && player.getYaw()==123 && player.getPitch()==23,"來源權威失效不得把目前pose搬回舊snapshot");
                    context.assertEquals(effects,player.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt(),"錯來源不得消耗／覆寫目前效果");
                    var returning=SessionRecoveryState.get(fixture.server).flushedRecords().get(initial.sessionUuid());
                    context.assertTrue(!returning.restoreEntryEffectOnReturn() && initial.participants().equals(returning.participants()),"錯身分仍KEEP_CURRENT與完整原cohort");
                    context.assertEquals(0L,fixture.pages.currentMappings(initial.sessionUuid()).epoch(),"來源失效不得publish");
                    context.assertTrue(!context.getWorld().setBlockState(fixture.frame.controllerPos().down(3),net.minecraft.block.Blocks.DIRT.getDefaultState()),
                            "錯來源仍保留原registry保護");
                } catch(RuntimeException expectedFinding) { finding=expectedFinding; }
                if(replacement) {
                    context.getWorld().removeBlockEntity(fixture.frame.controllerPos()); original.cancelRemoval(); context.getWorld().addBlockEntity(original);
                } else { original.setChamberUuid(initial.chamberUuid()); original.markDirty(); }
                var observed=finding;
                fixture.trustedTeardown(failedTick+1,() -> { if(observed!=null) throw observed; context.complete(); });
            });
        });
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_r1_partial_bad_source",tickLimit=100000)
    public void native_partial_move_invalid_source_keeps_actual_world_pose_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,2); context.waitAndRun(2,fixture::power);
        when(context,3,() -> fixture.record()!=null,tick -> {
            var initial=fixture.record(); var second=fixture.players.get(1).player();
            var secondPose=CorridorGeometry.position(fixture.frame,4.5,1,4.5);
            second.refreshPositionAndAngles(secondPose,77,19); second.setVelocity(Vec3d.ZERO);
            var fault=new SessionTransferFault(context.getWorld(),initial,SessionTransferFault.Case.SECOND_MOVE_INVALID_SOURCE);
            when(context,tick+1,() -> SessionRecoveryState.get(fixture.server).flushedRecords().get(initial.sessionUuid()).state()==SessionState.RETURNING,failedTick -> {
                RuntimeException finding=null;
                try {
                    context.assertTrue(fault.sourceInvalidated() && fault.successfulMoves()==1,"必須真首人入fixed後才錯置來源，第二move前guard拒絕");
                    var first=fixture.server.getPlayerManager().getPlayer(fault.firstMovedUuid());
                    context.assertTrue(first.getServerWorld()==fixture.target && first.getPos().squaredDistanceTo(fault.firstMovedPose().position())<1e-12,
                            "部分move來源失效不得把fixed玩家錯rollback至原艙");
                    context.assertTrue(second.getServerWorld()==context.getWorld() && second.getPos().squaredDistanceTo(secondPose)<1e-12
                            && second.getYaw()==77 && second.getPitch()==19,"未搬者也不能搬向錯來源舊snapshot");
                    var returning=SessionRecoveryState.get(fixture.server).flushedRecords().get(initial.sessionUuid());
                    context.assertTrue(!returning.restoreEntryEffectOnReturn() && initial.participants().equals(returning.participants()),"partial錯來源KEEP_CURRENT，完整journal來源不改");
                    context.assertEquals(0L,fixture.pages.currentMappings(initial.sessionUuid()).epoch(),"partial壞來源不可publish");
                    context.assertTrue(fixture.players.stream().allMatch(connection -> connection.player().hasStatusEffect(ModEffects.QUANTUM_STATE)),"尚未commit不可consume");
                } catch(RuntimeException expectedFinding) { finding=expectedFinding; }
                fault.restoreSourceIdentity(); fault.close();
                var observed=finding;
                fixture.trustedTeardown(failedTick+1,() -> { if(observed!=null) throw observed; context.complete(); });
            });
        });
    }
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m2_powered_entry", tickLimit = 100000)
    public void native_lever_closed_buffed_cohort_enters_fixed_world_windows(TestContext context) {
        if (!Platform.isWindows()) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("平台略過：Windows 真供電入場 checkpoint");
            context.complete(); return;
        }
        var frame = ChamberGameTestBuilder.buildForSession(context,true,Direction.NORTH,false);
        var connection = new ConnectedGameTestPlayer(context.getWorld());
        var player = connection.player();
        player.setNoGravity(true);
        var lever = ChamberGameTestBuilder.CONTROLLER.north();
        context.setBlockState(lever, net.minecraft.block.Blocks.LEVER.getDefaultState()
                .with(net.minecraft.block.LeverBlock.FACE,net.minecraft.block.enums.BlockFace.WALL)
                .with(net.minecraft.block.LeverBlock.FACING,Direction.NORTH));
        context.waitAndRun(2,() -> {
            context.useBlock(lever,player);
            player.refreshPositionAndAngles(dev.quantumchamber.corridor.CorridorGeometry.position(frame,3.5,1,3.5),37,12);
            player.getInventory().setStack(0,new net.minecraft.item.ItemStack(net.minecraft.item.Items.TORCH,7));
            context.useBlock(ChamberGameTestBuilder.CONTROLLER.down(3),player);
            var potion = net.minecraft.component.type.PotionContentsComponent.createStack(net.minecraft.item.Items.POTION,
                    dev.quantumchamber.registry.ModPotions.QUANTUM_STATE);
            potion.finishUsing(context.getWorld(),player);
            context.assertEquals(3600,player.getStatusEffect(ModEffects.QUANTUM_STATE).getDuration(),"真喝正式3600tick藥水");
        });
        when(context,3,() -> player.getServerWorld()==context.getWorld().getServer().getWorld(
                dev.quantumchamber.superposition.SuperpositionWorld.KEY),tick -> {
            try {
                context.assertTrue(player.getServerWorld() == context.getWorld().getServer().getWorld(
                        dev.quantumchamber.superposition.SuperpositionWorld.KEY),"完整cohort必須進入真實固定世界");
                context.assertTrue(player.hasStatusEffect(ModEffects.QUANTUM_STATE),"成功入場保留藥效");
                context.assertTrue(player.getInventory().getStack(0).isOf(net.minecraft.item.Items.TORCH),"入場保留攜帶物品");
                context.complete();
            } finally { connection.close(); }
        });
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_native_missing_buff",tickLimit=100)
    public void native_missing_one_buff_rejects_whole_cohort(TestContext context) {
        var fixture=new NativeEntry(context,2);
        fixture.players.get(1).player().removeStatusEffect(ModEffects.QUANTUM_STATE);
        context.waitAndRun(2,fixture::power);
        context.waitAndRun(30,() -> {
            try {
                fixture.assertNoSession();
                context.assertTrue(fixture.players.get(0).player().hasStatusEffect(ModEffects.QUANTUM_STATE),"少一人buff不消耗其他人效果");
                context.complete();
            } finally { fixture.close(); }
        });
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_native_zero",tickLimit=100)
    public void native_zero_people_never_starts_session(TestContext context) {
        var fixture=new NativeEntry(context,0);
        context.waitAndRun(2,fixture::power);
        context.waitAndRun(30,() -> { try { fixture.assertNoSession(); context.complete(); } finally { fixture.close(); } });
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_native_spectator",tickLimit=100)
    public void native_only_spectator_never_starts_or_consumes(TestContext context) {
        var fixture=new NativeEntry(context,1);
        fixture.players.getFirst().player().changeGameMode(net.minecraft.world.GameMode.SPECTATOR);
        context.waitAndRun(2,fixture::power);
        context.waitAndRun(30,() -> {
            try { fixture.assertNoSession(); context.assertTrue(fixture.players.getFirst().player().hasStatusEffect(ModEffects.QUANTUM_STATE),
                    "spectator不消耗效果"); context.complete(); } finally { fixture.close(); }
        });
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_native_capacity",tickLimit=100)
    public void native_twenty_six_people_rejected_before_reservation(TestContext context) {
        var fixture=new NativeEntry(context,26);
        context.waitAndRun(2,fixture::power);
        context.waitAndRun(30,() -> {
            try { fixture.assertNoSession();
                context.assertTrue(fixture.players.stream().allMatch(connection -> connection.player().hasStatusEffect(ModEffects.QUANTUM_STATE)),
                        "超過25floor slots時全員效果保持"); context.complete(); } finally { fixture.close(); }
        });
    }
    /**
     * 原生 checkpoint 能力不支援時（Windows 與 Linux 都以 testmod 平台路由模擬 UNSUPPORTED），start() 必須在任何
     * reservation、效果變動或玩家移動前受控 REJECTED、零殘留，重複嘗試只記一次 WARN。本案例兩平台都實際執行。
     */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_ifix1_platform_precheck",tickLimit=100000)
    public void unsupported_checkpoint_platform_rejects_start_without_residue(TestContext context) {
        M4PerTestUniverseProbe.begin(context,"unsupported_checkpoint_platform_rejects_start_without_residue");
        var fixture=new NativeEntry(context,2);
        context.waitAndRun(2,() -> {
            var server=fixture.server; var journal=SessionRecoveryState.get(server);
            var records=journal.records(); var flushed=journal.flushedRecords();
            var runtime=M4CandidateDoorGameTests.runtimeOwnership(fixture);
            var poses=fixture.players.stream().map(connection -> List.of(connection.player().getServerWorld(),connection.player().getPos(),
                    connection.player().getYaw(),connection.player().getPitch())).toList();
            // 平台 fault、corridor entry observer 與 log capture 都是本測試專用 hook：安裝途中例外、等待逾時或斷言失敗都必須全部移除；
            // 平台 fault 一旦殘留，同一 server 後續所有入場都會被預檢拒絕而連鎖失敗。
            var hooks=new TestHooks();
            var fault=CheckpointPlatformFault.simulateUnsupported(server); hooks.add(fault::close);
            var entries=new java.util.HashSet<UUID>();
            LogCapture capture;
            try {
                if(CORRIDOR_ENTRIES.putIfAbsent(server,entries)!=null) throw new IllegalStateException("corridor entry observer 不可重複安裝");
                hooks.add(() -> CORRIDOR_ENTRIES.remove(server,entries));
                // 預檢 WARN 的去重記號是整個 server 共用的狀態：先清成 null、收尾還原，所以兩個平台一律恰一則 WARN（與 batch 順序無關）。
                CheckpointWarningMemo.capture(hooks);
                capture=new LogCapture("quantumchamber"); hooks.add(capture::close);
                fixture.power();
            } catch(RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            // 無 record 時至少涵蓋供電當下與兩次 20 tick 週期 refresh；若已建立 session，則觀察到 RETURNING 後再等 40 tick 以證明卡住。
            // GameTest server 不以 20 TPS 節流，入場所需的 chunk 載入受 wall-clock 限制，故 session 路徑以 60 秒 wall-clock 為上限。
            var observed=new int[]{0,-1}; long settleDeadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(60);
            java.util.function.BooleanSupplier settled=() -> {
                observed[0]++;
                var chamber=fixture.controller().chamberUuid();
                var record=chamber==null ? null : journal.flushedRecords().values().stream().filter(value -> value.chamberUuid().equals(chamber)).findFirst().orElse(null);
                if(record!=null && record.state()==SessionState.RETURNING && observed[1]<0) observed[1]=observed[0];
                return record==null ? observed[0]>=45 : observed[1]>=0 && observed[0]-observed[1]>=40 || System.nanoTime()>=settleDeadline;
            };
            whenUntil(context,Math.toIntExact(context.getTick()+1),settled,settledTick -> {
                var witness=new java.util.LinkedHashMap<String,Boolean>(); SessionRecoveryRecord stuck; int warningCount;
                try {
                    var chamber=fixture.controller().chamberUuid();
                    stuck=chamber==null ? null : journal.flushedRecords().values().stream().filter(value -> value.chamberUuid().equals(chamber)).findFirst().orElse(null);
                    witness.put("neverMovedIntoCorridor",entries.isEmpty());
                    witness.put("notStuckReturning",stuck==null || stuck.state()!=SessionState.RETURNING);
                    witness.put("powered",context.getWorld().isReceivingRedstonePower(fixture.frame.controllerPos()));
                    witness.put("noJournalForChamber",chamber!=null && journal.records().values().stream().noneMatch(record -> record.chamberUuid().equals(chamber))
                            && journal.flushedRecords().values().stream().noneMatch(record -> record.chamberUuid().equals(chamber)));
                    witness.put("journalUnchanged",records.equals(journal.records()) && flushed.equals(journal.flushedRecords()));
                    witness.put("presenceNone",dev.quantumchamber.chamber.ChamberSessions.gateway().presence(server,chamber)
                            ==dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE);
                    witness.put("noReservationTicketOrRuntimeResidue",runtime.equals(M4CandidateDoorGameTests.runtimeOwnership(fixture)));
                    witness.put("playersNeverMoved",poses.equals(fixture.players.stream().map(connection -> List.of(connection.player().getServerWorld(),
                            connection.player().getPos(),connection.player().getYaw(),connection.player().getPitch())).toList()));
                    witness.put("effectsKept",fixture.players.stream().allMatch(connection -> connection.player().hasStatusEffect(ModEffects.QUANTUM_STATE)));
                    witness.put("repeatedStartAttempts",fault.consulted()>=2);
                    var warnings=capture.matching(org.apache.logging.log4j.Level.WARN,"checkpoint 能力預檢");
                    warningCount=warnings.size();
                    // 去重記號在供電前已清成 null，兩個平台都從乾淨狀態開始，必須恰好一次。
                    witness.put("dedupedWarning",warnings.size()==1);
                    var remembered=M4CandidateTestAccess.get(dev.quantumchamber.chamber.ChamberSessions.gateway(),"checkpointWarning");
                    witness.put("rejectionReasonRemembered",remembered instanceof String reason && reason.contains("尚未支援這個平台"));
                    witness.put("chamberReadyNotArmed",fixture.controller().chamberState()==dev.quantumchamber.chamber.ChamberState.READY);
                } finally { hooks.release(); }
                context.assertTrue(!witness.containsValue(false),"不支援 checkpoint 平台必須在 start() 預檢受控 REJECTED 且零殘留："+witness
                        +" consulted="+fault.consulted()+" warnings="+warningCount+" observedTicks="+observed[0]
                        +" stuck="+(stuck==null ? "ABSENT" : stuck.state()+"/"+stuck.sessionUuid())+" entered="+entries);
                fixture.power();
                when(context,Math.toIntExact(context.getTick()+1),() -> dev.quantumchamber.chamber.ChamberProtectionService.get()
                        .mayMutate(context.getWorld(),fixture.frame.controllerPos()),done -> {
                    fixture.close(); M4PerTestUniverseProbe.complete(context);
                });
            },System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(120),hooks);
        });
    }
    /** 僅供平台預檢案例：記錄 production 真 move 成功進入固定 Superposition world 的玩家。 */
    private static final Map<net.minecraft.server.MinecraftServer,Set<UUID>> CORRIDOR_ENTRIES=new java.util.IdentityHashMap<>();
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_native_partial",tickLimit=100000)
    public void native_second_move_failure_rolls_back_hidden_nbt_whole_cohort_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,2);
        fixture.players.forEach(connection -> connection.player().addStatusEffect(
                new StatusEffectInstance(ModEffects.QUANTUM_STATE,800_000,2,true,false,false)));
        context.waitAndRun(2,fixture::power);
        when(context,3,() -> fixture.record()!=null,tick -> {
            var initial=fixture.record();
            context.assertTrue(initial.participants().stream().allMatch(person -> person.quantumStateSnapshot().contains("hidden_effect")),
                    "原生效果必須真的具有hidden chain，不能copy constructor冒充");
            var fault=new SessionTransferFault(context.getWorld(),initial,SessionTransferFault.Case.SECOND_MOVE);
            when(context,tick+1,() -> fixture.returning(),ignored -> {
                try {
                    context.assertTrue(fault.hit() && fault.successfulMoves()==1,"真首人移動成功後第二move才命中失敗");
                    context.assertTrue(fault.rollbackVerified(),"checked RETURNING同tick完整NBT／原pose／bbox rollback");
                    context.assertTrue(fault.rollbackTick()>=0 && fault.rollbackTick()<=fixture.server.getTicks(),"真same-tick capture sentinel");
                    context.assertTrue(!fixture.record().restoreEntryEffectOnReturn(),"未提交pose rollback仍KEEP_CURRENT");
                    context.assertEquals(initial.participants(),fixture.record().participants(),"journal保留原完整cohort與source NBT");
                    fixture.assertInventory(); fixture.assertProtected();
                    context.assertEquals(1,fault.returnFlushes(),"已checked同筆RETURNING重複gateway請求不得再flush其他case的staged資料");
                    org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("Task3 partial rollback：SID={} cohort={} captureTick={} {}",
                            initial.sessionUuid(),initial.participants().stream().map(SessionRecoveryRecord.Participant::playerUuid).toList(),
                            fault.rollbackTick(),fault.rollbackEvidence());
                    // 所有原pose／hiddenNBT已證且全員在線；關observer後依真checkpoint／returned／release收尾，不稱Task4。
                    fault.close(); fixture.trustedTeardown(ignored+1,context::complete);
                } catch(RuntimeException | Error failure) { fault.close(); fixture.close(); throw failure; }
            });
        });
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_native_publish",tickLimit=100000)
    public void native_after_false_publish_failure_keeps_current_hidden_effect_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,2);
        context.waitAndRun(2,fixture::power);
        when(context,3,() -> fixture.record()!=null,tick -> {
            var initial=fixture.record();
            var fault=new SessionTransferFault(context.getWorld(),initial,SessionTransferFault.Case.PUBLISH_AFTER_FALSE);
            when(context,tick+1,() -> fixture.returning(),ignored -> {
                try {
                    context.assertTrue(fault.hit() && fault.falseVerified(),"fault必須命中真SID的durable false publish邊界");
                    context.assertTrue(!fixture.record().restoreEntryEffectOnReturn(),"false已提交後不能倒退補發entry效果");
                    context.assertTrue(fixture.players.stream().allMatch(connection -> connection.player().getServerWorld()==fixture.target),
                            "提交後不執行precommit rollback");
                    var affected=fixture.server.getPlayerManager().getPlayer(fault.affected());
                    context.assertTrue(affected.hasStatusEffect(ModEffects.QUANTUM_STATE)
                            && affected.getStatusEffect(ModEffects.QUANTUM_STATE).getAmplifier()==2
                            && ((NbtCompound)affected.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt()).contains("hidden_effect"),
                            "提交後新效果與hidden chain不得刪除");
                    context.assertEquals(fault.newEffect(),affected.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt(),"post-false完整新NBT精確不變");
                    context.assertTrue(fixture.players.stream().allMatch(connection -> connection.player().getUuid().equals(fault.affected())
                            || connection.player().hasStatusEffect(ModEffects.QUANTUM_STATE)),"其他cohort成員保留原有效效果");
                    fixture.assertInventory(); fixture.assertProtected();
                    context.complete();
                } finally { fault.close(); fixture.close(); }
            });
        });
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_native_expiry",tickLimit=100000)
    public void native_buff_expiry_during_geometry_keeps_precommit_returning_windows(TestContext context) {
        // 平台略過：本案只在 Windows 驗（Linux spec 5.4 維持原樣）。不支援原生 checkpoint 的平台在入場預檢受控拒絕、無法建立 ARMING，
        // 由 unsupported_checkpoint_platform_rejects_start_without_residue 以平台模擬在兩個平台覆蓋。
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,1,Direction.NORTH,false);
        var player=fixture.players.getFirst().player();
        customDrink(context,player,1,0);
        context.waitAndRun(2,fixture::power);
        when(context,3,() -> fixture.record()!=null,startedTick -> {
        context.assertEquals(SessionState.ARMING,fixture.record().state(),"先證實geometry準備期");
        // EmbeddedChannel不由NetworkIo輪詢；明確執行原生network handler使用的playerTick讓效果自然到期。
        player.playerTick();
        context.assertTrue(!player.hasStatusEffect(ModEffects.QUANTUM_STATE),"原生playerTick自然expiry，非直接remove冒充");
        when(context,startedTick+1,() -> fixture.returning(),tick -> {
            try {
                context.assertTrue(!fixture.record().restoreEntryEffectOnReturn(),"自然expiry不可退款，仍KEEP_CURRENT");
                context.assertEquals(0L,fixture.pages.currentMappings(fixture.record().sessionUuid()).epoch(),"geometry準備時不可publish");
                context.assertTrue(player.getServerWorld()==context.getWorld(),"expiry前尚未移動亦不可留下半cohort");
                fixture.assertProtected();
                org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("TASK8_NATIVE_CUSTOM_PREPARE_EXPIRY_OK sid={} elapsedNativeTicks=1 effectAbsent=true",fixture.record().sessionUuid());
                fixture.trustedTeardown(tick+1,context::complete);
            } catch(RuntimeException | Error failure) { fixture.close(); throw failure; }
        });
        });
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_task8_trusted_buff_guard",tickLimit=100000)
    public void trusted_lateral_remap_begin_and_commit_recheck_complete_buff_windows(TestContext context) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new TrustedSpace(context,Direction.NORTH,2,SessionSemantics.LATERAL_BUFF_MAINTAINED);
        fixture.prepare();
        when(context,1,() -> fixture.manager.ready(fixture.prepared),tick -> {
            fixture.commit();
            for(int i=0;i<2;i++) move(fixture.target,fixture.players.get(i).player(),new CorridorPageManager.PhysicalPose(
                    fixture.manager.toPhysical(fixture.session,3.5,1,95.5+i),Vec3d.ZERO,0,0));
            var prepared=fixture.manager.prepareRemap(fixture.session,1,Set.of(1L));
            when(context,tick+1,() -> fixture.manager.ready(prepared),readyTick -> {
                var first=fixture.players.getFirst().player();
                drink(context,first,new net.minecraft.item.ItemStack(net.minecraft.item.Items.MILK_BUCKET));
                context.assertTrue(!fixture.manager.activeCohortHasBuff(fixture.session),"getter查真Buff而非entry snapshot");
                assertRejected(context,() -> fixture.manager.beginRemap(prepared,fixture.manager.affectedEntityOwners(prepared)),"begin前缺任何一人Buff不能移動");
                customDrink(context,first,1000,0);
                var batch=fixture.manager.beginRemap(prepared,fixture.manager.affectedEntityOwners(prepared));
                for(var operation : batch.moves()) move(fixture.target,fixture.target.getEntity(operation.entityUuid()),operation.after());
                drink(context,first,new net.minecraft.item.ItemStack(net.minecraft.item.Items.MILK_BUCKET));
                assertRejected(context,() -> fixture.manager.commitRemap(batch),"actual全移動後失Buff也不可publish");
                context.assertEquals(1L,fixture.manager.currentMappings(fixture.session).epoch(),"failed commit保留epoch1");
                fixture.returnTrusted();
                when(context,readyTick+1,() -> fixture.manager.releaseComplete(fixture.session),ignored -> {fixture.assertComplete(); context.complete();});
            });
        });
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_native_shared_north",tickLimit=100000)
    public void native_shared_entry_preserves_frozen_relative_pose_north_windows(TestContext context) { sharedEntry(context,Direction.NORTH); }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_native_shared_east",tickLimit=100000)
    public void native_shared_entry_preserves_frozen_relative_pose_east_windows(TestContext context) { sharedEntry(context,Direction.EAST); }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_native_shared_south",tickLimit=100000)
    public void native_shared_entry_preserves_frozen_relative_pose_south_windows(TestContext context) { sharedEntry(context,Direction.SOUTH); }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_native_shared_west",tickLimit=100000)
    public void native_shared_entry_preserves_frozen_relative_pose_west_windows(TestContext context) { sharedEntry(context,Direction.WEST); }
    /**
     * 外層兩個回呼（入場、發布）的斷言失敗或例外：比照等待逾時（8-H），本 context 唯一登記的 fixture 仍有本艙 session 時走既有的正式失敗收尾
     * （{@link NativeEntry#failAfterCallbackCleanup}），收尾結束才丟出原錯；不放寬任何斷言（T5 Step 0，T4 完整回歸第 10 案的連坐缺口）。
     * 內層 {@code runAtTick(publishedTick+25)} 照舊自己 {@code fixture.close()}。
     */
    private static java.util.function.IntConsumer sharedEntryStep(TestContext context,java.util.function.IntConsumer body) {
        return tick -> {
            try { body.accept(tick); }
            catch(RuntimeException failure) { NativeEntry.failAfterCallbackCleanup(context,tick,failure); }
        };
    }
    private static void sharedEntry(TestContext context,Direction facing) {
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,2,facing);
        fixture.players.getFirst().player().setVelocity(new Vec3d(0.125,0.25,-0.375));
        context.waitAndRun(2,fixture::power);
        when(context,3,() -> fixture.record()!=null,sharedEntryStep(context,startedTick -> {
            var initial=fixture.record(); var chamber=fixture.controller().chamberUuid();
            context.assertEquals(SessionState.ARMING,initial.state(),"先checked ARMING,false才geometry／移動");
            context.assertTrue(!initial.restoreEntryEffectOnReturn(),"準備期KEEP_CURRENT政策");
            context.assertEquals(2,initial.participants().size(),"完整兩人真cohort");
            context.assertEquals(dev.quantumchamber.chamber.ChamberState.READY,fixture.controller().chamberState(),"來源staging comparator7");
            for(int i=0;i<3;i++) new dev.quantumchamber.chamber.ChamberPowerCoordinator().refresh(context.getWorld(),fixture.frame.controllerPos());
            context.assertEquals(initial.sessionUuid(),fixture.record().sessionUuid(),"held-high刷新不重複start");
            when(context,startedTick+1,fixture::activeReady,sharedEntryStep(context,publishedTick -> {
                var entrance=fixture.pages.entrance(initial.sessionUuid());
                var delta=new Vec3d(entrance.controllerPos().getX()-fixture.frame.controllerPos().getX(),
                        entrance.controllerPos().getY()-fixture.frame.controllerPos().getY(),entrance.controllerPos().getZ()-fixture.frame.controllerPos().getZ());
                for(var person : initial.participants()) {
                    var player=fixture.server.getPlayerManager().getPlayer(person.playerUuid());
                    context.assertTrue(player.getServerWorld()==fixture.target && fixture.target.getEntity(person.playerUuid())==player,"真fixed world與UUID");
                    context.assertTrue(player.getPos().squaredDistanceTo(person.sourcePosition().add(delta))<1e-12,"same facing物理平移精確保留相對pose");
                    context.assertEquals(person.sourceVelocity(),player.getVelocity(),"velocity不變");
                    // 原始 float 比較：±0 視為相同角度（裝箱的 assertEquals 以 Float.equals 區分 +0 與 -0）。
                    context.assertTrue(person.yaw()==player.getYaw(),"yaw不變："+person.yaw()+"→"+player.getYaw());
                    context.assertTrue(person.pitch()==player.getPitch(),"pitch不變："+person.pitch()+"→"+player.getPitch());
                    context.assertTrue(player.hasStatusEffect(ModEffects.QUANTUM_STATE),"完整群維持原有效效果");
                    context.assertTrue(dev.quantumchamber.chamber.ChamberOccupantService.contains(
                            dev.quantumchamber.chamber.ChamberGeometry.interiorBox(entrance),player.getBoundingBox()),"全員完整bbox位於replica");
                }
                fixture.assertInventory();
                context.assertEquals(new Vec3d(0.125,0.25,-0.375),fixture.players.getFirst().player().getVelocity(),
                        "三軸非零world速度在source/lateral座標轉換與真移動後精確保持");
                context.assertTrue(!fixture.record().restoreEntryEffectOnReturn(),"native checkpoint後checked false已提交");
                context.assertEquals(initial.participants(),fixture.record().participants(),"immutable entry snapshots保留完整cohort");
                var replica=(dev.quantumchamber.chamber.ChamberControllerBlockEntity)fixture.target.getBlockEntity(entrance.controllerPos());
                context.assertEquals(ChamberInstanceKind.PROJECTION,replica.instanceKind(),"replica不是另一Origin");
                context.assertEquals(chamber,replica.chamberUuid(),"replica正確來源UUID");
                context.runAtTick(publishedTick+25,() -> {
                    try {
                        context.assertEquals(ChamberInstanceKind.PROJECTION,replica.instanceKind(),"load-sync／periodic仍projection");
                        context.assertEquals(chamber,replica.chamberUuid(),"periodic不改UUID");
                        context.assertEquals(dev.quantumchamber.chamber.ChamberState.ARMED,fixture.controller().chamberState(),"ACTIVE空原艙不降級3");
                        context.assertEquals(dev.quantumchamber.chamber.ChamberSessionGateway.Presence.ACTIVE,
                                dev.quantumchamber.chamber.ChamberSessions.gateway().presence(fixture.server,chamber),"同sid維持active");
                        org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("Task8 native shared：facing={} SID={} cohort={} immutableSources={} actualInventory=true epoch={} lateralOpen=true",
                                facing,initial.sessionUuid(),initial.participants().stream().map(SessionRecoveryRecord.Participant::playerUuid).toList(),
                                initial.participants(),fixture.pages.currentMappings(initial.sessionUuid()).epoch());
                        var first=fixture.players.getFirst().player();
                        first.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE,500_000,1));
                        var newEffect=first.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt();
                        fixture.power();
                        context.assertEquals(SessionState.RETURNING,fixture.record().state(),"真外部拉桿低位請求安全返還");
                        context.assertTrue(!fixture.record().restoreEntryEffectOnReturn(),"ACTIVE轉返還不能改回true");
                        context.assertEquals(newEffect,first.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt(),"返還請求不得刪新效果");
                        context.assertTrue(first.getServerWorld()==fixture.target,"返還請求同tick保留真pending，下一tick才安全移回");
                        fixture.trustedTeardown(publishedTick+26,context::complete);
                    } catch(RuntimeException | Error failure) { fixture.close(); throw failure; }
                });
            }));
        }));
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_native_offline",tickLimit=100000)
    public void native_staging_disconnect_keeps_frozen_offline_participant_windows(TestContext context) {
        // 平台略過：本案只在 Windows 驗（Linux spec 5.4 維持原樣）。不支援原生 checkpoint 的平台在入場預檢受控拒絕、無法建立 ARMING，
        // 由 unsupported_checkpoint_platform_rejects_start_without_residue 以平台模擬在兩個平台覆蓋。
        if(!Platform.isWindows()) { context.complete(); return; }
        new OfflineCapacityCase(context).start();
    }
    /** 僅離線案例：原斷言完成後真重連，所有出口都保留原錯並完成自身返還。 */
    private static final class OfflineCapacityCase {
        private final TestContext context;
        private NativeEntry fixture;
        private com.mojang.authlib.GameProfile absentProfile;
        private UUID sid;
        private Throwable primary;
        private boolean cleaning,verified,terminal;
        private OfflineCapacityCase(TestContext context) {this.context=context;}
        private void start() {
            guard(() -> {
                fixture=new NativeEntry(context,2);
                schedule(2,fixture::power);
                await(3,() -> fixture.record()!=null,tick -> {
                    var initial=fixture.record();sid=initial.sessionUuid();
                    var disconnected=fixture.players.get(1);absentProfile=disconnected.player().getGameProfile();
                    disconnected.close();fixture.players.remove(disconnected);
                    var absent=absentProfile.getId();
                    context.assertTrue(fixture.server.getPlayerManager().getPlayer(absent)==null && context.getWorld().getEntity(absent)==null,
                            "第二位真離線，不以returned flag或mock冒充");
                    await(tick+1,fixture::returning,ignored -> {
                        context.assertEquals(initial.participants(),fixture.record().participants(),"失去online玩家仍保留完整原cohort來源快照");
                        context.assertTrue(!fixture.record().restoreEntryEffectOnReturn(),"offline staging保持KEEP_CURRENT");
                        context.assertEquals(0L,fixture.pages.currentMappings(initial.sessionUuid()).epoch(),"offline不得publish");
                        context.assertTrue(fixture.players.getFirst().player().getServerWorld()==context.getWorld()
                                && fixture.players.getFirst().player().hasStatusEffect(ModEffects.QUANTUM_STATE),"在線者保持來源與效果");
                        fixture.assertProtected();cleanup();
                    });
                });
            });
        }
        private void guard(Runnable action) {
            if(terminal)return;
            try {action.run();}
            catch(RuntimeException | Error failure) {
                remember(failure);
                if(cleaning){stop();return;}
                try {cleanup();}catch(RuntimeException | Error cleanup){remember(cleanup);stop();}
            }
        }
        private void remember(Throwable failure) {
            if(primary==null)primary=failure;
            else if(primary!=failure && java.util.Arrays.stream(primary.getSuppressed()).noneMatch(old -> old==failure))primary.addSuppressed(failure);
        }
        private void rethrow() {if(primary instanceof RuntimeException failure)throw failure;throw (Error)primary;}
        private void stop() {
            terminal=true;
            try {context.getWorld().getServer().stop(false);}catch(RuntimeException | Error failure){remember(failure);}
            rethrow();
        }
        private void schedule(int tick,Runnable action) {
            context.runAtTick(tick,() -> guard(action));
        }
        private void await(int tick,java.util.function.BooleanSupplier condition,java.util.function.IntConsumer ready) {
            await(tick,condition,ready,System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(10));
        }
        private void await(int tick,java.util.function.BooleanSupplier condition,java.util.function.IntConsumer ready,long deadline) {
            schedule(tick,() -> {
                if(condition.getAsBoolean())ready.accept(tick);
                else {context.assertTrue(tick<90000 && System.nanoTime()<deadline,"offline原有限等待逾時");await(tick+1,condition,ready,deadline);}
            });
        }
        private void cleanup() {
            cleaning=true;
            context.assertTrue(fixture!=null && fixture.record()!=null,"offline沒有可確認的自身session，不能假收尾");
            if(sid==null)sid=fixture.record().sessionUuid();
            context.assertEquals(sid,fixture.record().sessionUuid(),"offline只收尾自己的SID");
            if(absentProfile!=null) {
                context.assertTrue(fixture.server.getPlayerManager().getPlayer(absentProfile.getId())==null,"離線UUID不得以另一個live玩家替代");
                var rejoined=new ConnectedGameTestPlayer(context.getWorld(),absentProfile);
                fixture.players.add(rejoined);
                context.assertEquals(absentProfile.getId(),rejoined.player().getUuid(),"真重連保留UUID");
                absentProfile=null;
            }
            var hooks=new TestHooks();
            if(primary!=null)hooks.prefer(primary);
            // trustedTeardown稍後登記的close先執行；本動作最後才可完成GameTest。
            hooks.add(() -> {
                if(!verified) {
                    remember(new IllegalStateException("offline正式返還未完成"));
                    var preferred=hooks.preferred();if(preferred!=null)remember(preferred);
                    stop();return;
                }
            });
            fixture.trustedTeardown(Math.toIntExact(context.getTick())+1,() -> {
                try {
                    capacityReleased(context,fixture.pages,sid,"offline-before-close");
                    verified=true;
                    // 在complete前同步消費收尾清單；close的任何失敗仍由本owner停止並保存。
                    hooks.release();
                    capacityReleased(context,fixture.pages,sid,"offline");
                } catch(RuntimeException | Error failure) {remember(failure);stop();return;}
                terminal=true;
                if(primary!=null)rethrow();
                context.complete();
            },hooks);
        }
    }
    /** 兩案共用唯讀終局檢核：Space內含pending/provisional/retiring租約，不能以pin0代替。 */
    private static Map<?,?> capacitySpaces(CorridorPageManager manager) {
        return (Map<?,?>)M4CandidateTestAccess.get(manager,"spaces");
    }
    private static void capacityReleased(TestContext context,CorridorPageManager manager,UUID sid,String name) {
        var journal=SessionRecoveryState.get(context.getWorld().getServer());
        context.assertTrue(!capacitySpaces(manager).containsKey(sid) && !manager.releaseComplete(sid)
                && !journal.records().containsKey(sid) && !journal.flushedRecords().containsKey(sid),"自身space／租約／journal已清且release已ack");
        org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info(
                "M2_CAPACITY_CLEAN case={} sid={} ownSpaces=0 ownLeases=0 releaseAck=true liveSpaces={} protectedSlots={}",
                name,sid,capacitySpaces(manager).size(),((Map<?,?>)M4CandidateTestAccess.get(manager,"protectedLeases")).size());
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_native_cohort_change",tickLimit=100000)
    public void native_staging_extra_occupant_rejects_without_shortening_journal_windows(TestContext context) {
        // 平台略過：本案只在 Windows 驗（Linux spec 5.4 維持原樣）。不支援原生 checkpoint 的平台在入場預檢受控拒絕、無法建立 ARMING，
        // 由 unsupported_checkpoint_platform_rejects_start_without_residue 以平台模擬在兩個平台覆蓋。
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,2);
        context.waitAndRun(2,fixture::power);
        when(context,3,() -> fixture.record()!=null,tick -> {
            var initial=fixture.record(); var extra=new ConnectedGameTestPlayer(context.getWorld()); fixture.players.add(extra);
            var player=extra.player(); player.setNoGravity(true);
            player.refreshPositionAndAngles(CorridorGeometry.position(fixture.frame,3.5,1,3.5),0,0);
            player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE,1_000_000));
            when(context,tick+1,fixture::returning,failedTick -> {
                context.assertEquals(initial.participants(),fixture.record().participants(),"新加入人不能改寫既有凍結cohort");
                context.assertTrue(fixture.record().participants().stream().noneMatch(person -> person.playerUuid().equals(player.getUuid())),
                        "額外UUID不是已授權入場cohort");
                context.assertTrue(player.getServerWorld()==context.getWorld() && player.hasStatusEffect(ModEffects.QUANTUM_STATE),"額外人不搬移／不消耗");
                fixture.assertProtected();
                fixture.trustedTeardown(failedTick+1,context::complete);
            });
        });
    }
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m2_native_staging_low",tickLimit=100000)
    public void native_staging_low_keeps_current_effect_and_source_protection_windows(TestContext context) {
        // 平台略過：本案只在 Windows 驗（Linux spec 5.4 維持原樣）。不支援原生 checkpoint 的平台在入場預檢受控拒絕、無法建立 ARMING，
        // 由 unsupported_checkpoint_platform_rejects_start_without_residue 以平台模擬在兩個平台覆蓋。
        if(!Platform.isWindows()) { context.complete(); return; }
        var fixture=new NativeEntry(context,2);
        context.waitAndRun(2,fixture::power);
        when(context,3,() -> fixture.record()!=null,tick -> {
            var initial=fixture.record(); fixture.power();
            context.assertEquals(SessionState.RETURNING,fixture.record().state(),"真低位先請求返還");
            context.assertTrue(!fixture.record().restoreEntryEffectOnReturn(),"未提交的staging取消仍KEEP_CURRENT");
            context.assertEquals(initial.participants(),fixture.record().participants(),"取消不可重建短cohort");
            context.assertTrue(fixture.players.stream().allMatch(connection -> connection.player().getServerWorld()==context.getWorld()
                    && connection.player().hasStatusEffect(ModEffects.QUANTUM_STATE)),"低位全員仍在來源且效果未消耗");
            context.assertEquals(0L,fixture.pages.currentMappings(initial.sessionUuid()).epoch(),"低位不可publish");
            fixture.assertProtected();
            fixture.trustedTeardown(tick+1,context::complete);
        });
    }
    // ---------------------------------------------------------------- M9 T8：原艙出發被拒的提示（spec 3、V09、[D-27]；共用步驟在 M9StartRejectionSupport）

    /**
     * PARTICIPANT_BUSY，照 H03 的情境以真旅程造出（Step 0）：Z 艙兩人出發，乙斷線、Z 斷電 → RETURNING，甲由真 backend 送回 Z、乙離線未返還（RETURNING 佔用全員）。
     * H03 的前提：甲被送回之後仍有 QuantumState（一般語意的返還是 KEEP_CURRENT）。甲走進另一座原艙 A（在 Z 上方 12 格），A 上電：資格預覽通過、出發被拒，甲恰收到一則
     * 參與者忙碌的提示；之後 199 ticks 內不再送、第 200 tick 的刷新再送；比較器始終 7、燈號 2。乙重新連線、Z 的旅程收尾之後，A 照常出發、紀錄清除；A 斷電返還。
     */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m9_reject_participant_busy",tickLimit=100000)
    public void m9_reject_participant_busy(TestContext context) {
        var label="m9_reject_participant_busy";
        if(!Platform.isWindows()) { M9StartRejectionSupport.platformSkip(context,label); return; }
        var z=new NativeEntry(context,2);
        NativeEntry a;
        try { a=new NativeEntry(context,0,Direction.NORTH,true,new BlockPos(0,12,0)); }
        catch(RuntimeException | Error failure) { z.close(); throw failure; }
        // A 在測試場地上方，不在原版的屏障裡：旁邊的地下水會流進清空的地方沖掉拉桿（重型 CI 實際遇到），A 就不會有電。拉桿四周用玻璃圍起來。
        var lever=context.getAbsolutePos(a.lever);
        for(var side : Direction.values()) if(!lever.offset(side).equals(a.frame.controllerPos()))
            context.getWorld().setBlockState(lever.offset(side),net.minecraft.block.Blocks.GLASS.getDefaultState(),2);
        var hooks=new TestHooks();
        ConnectedGameTestPlayer[] rejoined={null};
        hooks.add(() -> { if(rejoined[0]!=null) rejoined[0].close(); });
        hooks.add(a::close);
        var step=M9StartRejectionSupport.defaultStep(context,z,hooks);
        var world=context.getWorld();
        var zWatch=new M9StartRejectionSupport.Watch(context,world,z.frame,List.of(),step);
        context.waitAndRun(2,step.apply(z::power));
        M9StartRejectionSupport.until(zWatch,3,4000,"M9_REJECT_FIXTURE：Z 艙沒有入場",z::activeReady,() -> {
            var first=z.players.getFirst();
            var player=first.player();
            var second=z.players.remove(1);
            var profile=second.player().getGameProfile();
            var absent=profile.getId();
            second.disconnect();
            z.power();
            M9StartRejectionSupport.until(zWatch,context.getTick()+1,4000,"M9_REJECT_FIXTURE：甲沒有被送回 Z 艙",() -> z.record()!=null && z.record().state()==SessionState.RETURNING
                    && z.record().participants().stream().anyMatch(person -> person.playerUuid().equals(player.getUuid()) && person.returned()),() -> {
                var zChamber=z.record().chamberUuid();
                context.assertTrue(z.record().participants().stream().anyMatch(person -> person.playerUuid().equals(absent) && !person.returned())
                        && !SessionRecoveryState.get(z.server).participantsAvailable(List.of(player.getUuid())),"M9_REJECT_FIXTURE：乙離線未返還，Z 的旅程仍佔用甲");
                context.assertTrue(player.hasStatusEffect(ModEffects.QUANTUM_STATE),"H03_PREMISE：甲被送回之後仍有 QuantumState（A 的資格預覽才會通過）");
                var spot=Vec3d.ofBottomCenter(dev.quantumchamber.chamber.ChamberGeometry.localToWorld(a.frame,3,1,3));
                context.assertTrue(new dev.quantumchamber.transfer.SessionTransferService().move(player,world,spot,Vec3d.ZERO,0,0),"M9_REJECT_FIXTURE：甲走進 A 艙");
                player.setVelocity(Vec3d.ZERO);
                try { first.confirmTeleport(); } catch(IllegalStateException none) { /* 沒有待確認的原生傳送封包 */ }
                var w=new M9StartRejectionSupport.Watch(context,world,a.frame,List.of(first),step);
                w.drain();
                a.power();
                context.assertTrue(world.isReceivingRedstonePower(a.frame.controllerPos()),"M9_REJECT_FIXTURE：A 艙沒有上電，拉桿那一格是 "+world.getBlockState(lever));
                w.requireEach(M9StartRejectionSupport.PARTICIPANT_BUSY,label+"（第一次被拒）");
                w.requireReady(label+"（第一次被拒）");
                M9StartRejectionSupport.dedupe(w,M9StartRejectionSupport.PARTICIPANT_BUSY,label,() -> {
                    rejoined[0]=new ConnectedGameTestPlayer(world,profile);
                    M9StartRejectionSupport.until(w,context.getTick()+1,4000,"M9_REJECT_FIXTURE：乙重新連線之後 Z 的旅程沒有收尾",() -> z.record()==null
                            && dev.quantumchamber.chamber.ChamberSessions.gateway().presence(z.server,zChamber)==dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE,() -> {
                        M9StartRejectionSupport.resolved(w,() -> { },label);
                        var departed=a.record();
                        context.assertTrue(departed!=null && (departed.state()==SessionState.ARMING || departed.state()==SessionState.SUPERPOSITION),
                                "M9_REJECT_RESOLVED_NOT_DEPARTED（"+label+"）：Z 的旅程不再佔用甲之後，A 照常出發："+departed);
                        a.power();
                        M9StartRejectionSupport.until(w,context.getTick()+1,4000,"M9_REJECT_TEARDOWN：A 斷電之後沒有收尾",() -> a.record()==null
                                && dev.quantumchamber.chamber.ChamberSessions.gateway().presence(a.server,departed.chamberUuid())==dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE
                                && dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(world,a.frame.controllerPos()),() -> {
                            context.assertTrue(player.getServerWorld()==world && dev.quantumchamber.chamber.ChamberOccupantService.contains(
                                    dev.quantumchamber.chamber.ChamberGeometry.interiorBox(a.frame),player.getBoundingBox()),"甲由 A 的旅程送回 A 艙內");
                            hooks.release();
                            z.close();
                            context.complete();
                        });
                    });
                });
            });
        });
    }

    /** PLATFORM_UNSUPPORTED：{@code CheckpointPlatformFault}（{@code startClaimed} 的 {@code checkpointCapable}）。 */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m9_reject_platform_unsupported",tickLimit=100000)
    public void m9_reject_platform_unsupported(TestContext context) {
        rejectCategory(context,"m9_reject_platform_unsupported",M9StartRejectionSupport.PLATFORM_UNSUPPORTED,(fixture,hooks) -> {
            var fault=CheckpointPlatformFault.simulateUnsupported(fixture.server);
            hooks.add(fault::close);
            return fault::close;
        },false);
    }

    /** DATA_UNAVAILABLE：discovery 讀不到（{@code freezeCandidateContext}）。 */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m9_reject_data_unavailable",tickLimit=100000)
    public void m9_reject_data_unavailable(TestContext context) {
        rejectCategory(context,"m9_reject_data_unavailable",M9StartRejectionSupport.DATA_UNAVAILABLE,(fixture,hooks) -> {
            var fault=M5GameTestSupport.installCheckedReadFault(context,dev.quantumchamber.candidate.UniverseDiscoveryState.FILE_NAME,0,Integer.MAX_VALUE,hooks);
            return () -> M5TestHooks.CHECKED_READ_FAULT.remove(fault);
        },true);
    }

    /** CORRIDOR_FULL：走廊容量 fixture（{@code reserveInitial} 被拒）。 */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m9_reject_corridor_full",tickLimit=100000)
    public void m9_reject_corridor_full(TestContext context) {
        rejectCategory(context,"m9_reject_corridor_full",M9StartRejectionSupport.CORRIDOR_FULL,(fixture,hooks) -> M9TestHooks.fillCorridor(context,hooks),true);
    }

    /** JOURNAL_UNAVAILABLE：初始 ARMING 的寫出在 flush 開頭失敗，{@code abandonInitial} 成立（沒有殘留）。 */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m9_reject_journal_unavailable",tickLimit=100000)
    public void m9_reject_journal_unavailable(TestContext context) {
        rejectCategory(context,"m9_reject_journal_unavailable",M9StartRejectionSupport.JOURNAL_UNAVAILABLE,(fixture,hooks) -> {
            var fault=new M5GameTestSupport.FlushFault(fixture.server,"M9 T8 GameTest 受控：原艙初始 ARMING 的 journal 寫出失敗",Integer.MAX_VALUE,
                    journal -> journal.records().values().stream().anyMatch(record -> record.chamberUuid().equals(fixture.controller().chamberUuid())
                            && record.state()==SessionState.ARMING && !journal.flushedRecords().containsKey(record.sessionUuid())));
            M5GameTestSupport.installFlushProbe(context,fault,hooks);
            return fault::disarm;
        },true);
    }

    /**
     * 1.3.3 S3：艙登記檔寫不進去時不出發（沿用 JOURNAL_UNAVAILABLE 的提示），沒有旅程紀錄、沒有走廊保留、沒有人移動；恢復之後同一座艙照常出發。
     * 防的風險：旅程紀錄立刻落盤、登記最久 5 分鐘才落盤，這段時間在走廊當機，重啟後登記檔沒有這座艙，整隊永久凍結。
     */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="s3_reject_registry_unavailable",tickLimit=100000)
    public void s3_reject_registry_unavailable(TestContext context) {
        rejectCategory(context,"s3_reject_registry_unavailable",M9StartRejectionSupport.JOURNAL_UNAVAILABLE,(fixture,hooks) -> {
            var file=dev.quantumchamber.chamber.ChamberRegistryState.STATE_ID+".dat";
            var fault=M5GameTestSupport.installCheckedReadFault(context,file,0,Integer.MAX_VALUE,hooks);
            var before=fixture.players.stream().map(connection -> connection.player().getPos()).toList();
            int reserved=reservations(fixture);
            return () -> {
                var chamber=fixture.controller().chamberUuid();
                fixture.assertNoSession();
                context.assertTrue(chamber!=null && fault.hits()>0 && SessionRecoveryState.get(fixture.server).records().values().stream().noneMatch(record -> record.chamberUuid().equals(chamber)),
                        "S3_REJECT_LEFT_A_RECORD：登記檔寫不進去而拒絕出發時，記憶體裡也沒有旅程紀錄");
                context.assertEquals(fixture.players.stream().map(connection -> connection.player().getPos()).toList(),before,"S3_REJECT_MOVED_SOMEONE：沒有人移動");
                context.assertEquals(reservations(fixture),reserved,"S3_REJECT_LEFT_A_RESERVATION：沒有走廊保留");
                M5TestHooks.CHECKED_READ_FAULT.remove(fault);
            };
        },true);
    }

    /** 1.3.3 S17：登記之後控制器從沒有識別碼的存檔載入，認領回原本的識別碼之後照常出發。 */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="s17_adopted_chamber_departs",tickLimit=100000)
    public void s17_adopted_chamber_departs(TestContext context) {
        if(!Platform.isWindows()) { M9StartRejectionSupport.platformSkip(context,"s17_adopted_chamber_departs"); return; }
        // 先不給藥效：上電只登記、不出發。
        var fixture=new NativeEntry(context,1,Direction.NORTH,false);
        context.waitAndRun(2,() -> {
            fixture.power();
            var chamber=fixture.controller().chamberUuid();
            context.assertTrue(chamber!=null && fixture.record()==null,"前提：已登記、還沒出發");
            M1ChamberGameTests.controllerWithoutId(context.getWorld(),fixture.frame);
            fixture.players.getFirst().player().addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE,1_000_000));
            M5GameTestSupport.whenTicks(context,(int)context.getTick()+1,60,() -> fixture.record()!=null,tick -> {
                context.assertEquals(fixture.record().chamberUuid(),chamber,"以原本的識別碼出發");
                fixture.trustedTeardown(tick+1,context::complete);
            },() -> "S17_NOT_DEPARTED：認領之後要能出發：chamber="+fixture.controller().chamberUuid()+" state="+fixture.controller().chamberState(),null);
        });
    }

    /**
     * 1.3.3 S17：旅程正在返還時重啟，控制器從沒有識別碼的存檔載入（剛登記就出發、chunk 還沒存就當機）。返還要核對控制器的識別碼，認領之後才做得完：全員回到原艙、旅程紀錄移除、保護解除。
     * 重啟以「拿掉記憶體裡的 session、換上重新讀回的控制器」模擬；journal 的 RETURNING 是 checked 的。
     */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="s17_return_completes_after_adoption",tickLimit=100000)
    public void s17_return_completes_after_adoption(TestContext context) {
        if(!Platform.isWindows()) { M9StartRejectionSupport.platformSkip(context,"s17_return_completes_after_adoption"); return; }
        var fixture=new NativeEntry(context,2);
        context.waitAndRun(2,() -> {
            fixture.power();
            when(context,(int)context.getTick()+1,fixture::activeReady,tick -> {
                var journal=SessionRecoveryState.get(fixture.server);
                var sid=fixture.record().sessionUuid();
                var chamber=fixture.record().chamberUuid();
                fixture.power();
                context.assertTrue(journal.flushedRecords().get(sid).state()==SessionState.RETURNING && fixture.players.stream().allMatch(value -> value.player().getServerWorld()==fixture.target),
                        "前提：旅程正在返還、全員還在走廊");
                ((Map<?,?>)M4CandidateTestAccess.get(dev.quantumchamber.chamber.ChamberSessions.gateway(),"sessions")).remove(chamber);
                M1ChamberGameTests.controllerWithoutId(context.getWorld(),fixture.frame);
                M5GameTestSupport.whenTicks(context,tick+1,200,() -> dev.quantumchamber.chamber.ChamberSessions.gateway().presence(fixture.server,chamber)
                        ==dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE,done -> {
                    context.assertTrue(!journal.records().containsKey(sid) && !journal.flushedRecords().containsKey(sid),"旅程紀錄移除");
                    context.assertTrue(fixture.players.stream().allMatch(value -> value.player().getServerWorld()==context.getWorld()
                            && dev.quantumchamber.chamber.ChamberOccupantService.contains(dev.quantumchamber.chamber.ChamberGeometry.interiorBox(fixture.frame),value.player().getBoundingBox())),
                            "全員回到原艙");
                    M5GameTestSupport.whenTicks(context,done+1,40,() -> dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(context.getWorld(),fixture.frame.controllerPos()),released -> {
                        fixture.close();
                        context.complete();
                    },() -> "S17_STILL_PROTECTED：斷電、返還完成之後保護解除",null);
                },() -> "S17_RETURN_STUCK：控制器沒有識別碼時返還做不完：controller="+fixture.controller().chamberUuid()+" record="+journal.records().get(sid),null);
            });
        });
    }

    /** 走廊目前的保留數（反射讀 {@code CorridorPageManager.spaces}，只讀）。 */
    private static int reservations(NativeEntry fixture) { return ((Map<?,?>)M4CandidateTestAccess.get(fixture.pages,"spaces")).size(); }

    /**
     * PARTICIPANT_RIDING（1.3.3 S6）：艙內兩人，其中一位騎在艙內的馬上（{@code startClaimed}，排在參與者忙碌之後）。被拒期間沒有建立旅程、沒有人被移動；
     * 下來之後出發。平台不支援排在騎乘之後，所以不做類別改變那一步。
     */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m9_reject_participant_riding",tickLimit=100000)
    public void m9_reject_participant_riding(TestContext context) {
        var label="m9_reject_participant_riding";
        rejectCategory(context,label,M9StartRejectionSupport.PARTICIPANT_RIDING,(fixture,hooks) -> M9StartRejectionSupport.ride(context.getWorld(),fixture.frame,
                fixture.players,() -> fixture.record()==null && SessionRecoveryState.get(fixture.server).records().values().stream()
                        .noneMatch(record -> record.origin().controllerPos().equals(fixture.frame.controllerPos())),hooks,label),false);
    }

    /**
     * 1.3.3 S6 的補完（整分支審查 M-3）：出發已被受理、走廊還在準備時才騎上艙內的馬。沒有人被送進走廊，這趟取消；下來之後照常出發。
     * 防的風險：帶著坐騎入場，下一個 tick 整隊又被送回。
     */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="s6_mount_while_arming",tickLimit=100000)
    public void mounting_while_arming_cancels_the_trip_before_anyone_enters(TestContext context) {
        var label="s6_mount_while_arming";
        if(!NativeCheckpointCases.begin(context)) return;
        var fixture=new NativeEntry(context,2);
        var hooks=new TestHooks();
        var step=M9StartRejectionSupport.defaultStep(context,fixture,hooks);
        var journal=SessionRecoveryState.get(fixture.server);
        context.waitAndRun(2,step.apply(() -> {
            fixture.power();
            var armed=fixture.record();
            context.assertTrue(armed!=null && armed.state()==SessionState.ARMING,"S6_FIXTURE（"+label+"）：上電之後正在準備走廊："+armed);
            var sid=armed.sessionUuid();
            boolean[] entered={false};
            var dismount=M9StartRejectionSupport.ride(context.getWorld(),fixture.frame,fixture.players,() -> !journal.records().containsKey(sid),hooks,label);
            CorridorRemapJournalFaultGameTests.await(context,step,context.getTick()+1,"S6_NOT_CANCELLED（"+label+"）",
                    () -> (entered[0]|=fixture.players.stream().anyMatch(value -> value.player().getServerWorld()==fixture.target)) || !journal.records().containsKey(sid) && !journal.flushedRecords().containsKey(sid),() -> "record="+fixture.record(),() -> {
                context.assertTrue(!entered[0],"S6_ENTERED_WHILE_RIDING（"+label+"）：準備期間騎上去就不能入場");
                dismount.run();
                CorridorRemapJournalFaultGameTests.await(context,step,context.getTick()+1,"S6_NOT_DEPARTED（"+label+"）：下來之後照常出發",fixture::activeReady,() -> "record="+fixture.record(),
                        () -> fixture.trustedTeardown((int)context.getTick()+1,context::complete,hooks));
            });
        }));
    }

    /**
     * 原艙五類共用（spec V09）：{@code induce} 造出原因（回傳解除的動作）；艙內兩人、門關著，上電的那一次刷新（登記並協調）出發被拒，各恰一則 {@code key}；之後 199 ticks 內不再送、
     * 第 200 tick 的刷新再送；{@code change} 時疊上平台不支援（排在資料、走廊、紀錄三類之前），立即改送平台的提示、拿掉之後立即改回；解除原因之後出發成功（checked ARMING 或已入場）、
     * 紀錄清除；比較器始終 7、燈號 2。最後斷電，由真 backend 收尾。
     */
    private static void rejectCategory(TestContext context,String label,String key,java.util.function.BiFunction<NativeEntry,TestHooks,Runnable> induce,boolean change) {
        if(!Platform.isWindows()) { M9StartRejectionSupport.platformSkip(context,label); return; }
        var fixture=new NativeEntry(context,2);
        var hooks=new TestHooks();
        var step=M9StartRejectionSupport.defaultStep(context,fixture,hooks);
        context.waitAndRun(2,step.apply(() -> {
            var resolve=induce.apply(fixture,hooks);
            var w=new M9StartRejectionSupport.Watch(context,context.getWorld(),fixture.frame,List.copyOf(fixture.players),step);
            w.drain();
            fixture.power();
            w.requireEach(key,label+"（第一次被拒）");
            w.requireReady(label+"（第一次被拒）");
            M9StartRejectionSupport.dedupe(w,key,label,() -> {
                if(change) {
                    CheckpointPlatformFault[] platform={null};
                    M9StartRejectionSupport.categoryChange(w,key,M9StartRejectionSupport.PLATFORM_UNSUPPORTED,() -> {
                        platform[0]=CheckpointPlatformFault.simulateUnsupported(fixture.server);
                        hooks.add(platform[0]::close);
                    },() -> platform[0].close(),label);
                }
                M9StartRejectionSupport.resolved(w,resolve,label);
                var departed=fixture.record();
                context.assertTrue(departed!=null && (departed.state()==SessionState.ARMING || departed.state()==SessionState.SUPERPOSITION),
                        "M9_REJECT_RESOLVED_NOT_DEPARTED（"+label+"）：解除原因之後出發成功："+departed);
                fixture.trustedTeardown((int)context.getTick()+1,context::complete,hooks);
            });
        }));
    }

    /** 經 Controller 關門 (a)：按的人是艙內參與者（[D-27]）。 */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m9_reject_controller_click_by_participant",tickLimit=100000)
    public void m9_reject_controller_click_by_participant(TestContext context) { rejectByControllerClick(context,"m9_reject_controller_click_by_participant",true); }

    /** 經 Controller 關門 (b)：按的人在艙外，不是參與者（[D-27]）。 */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m9_reject_controller_click_from_outside",tickLimit=100000)
    public void m9_reject_controller_click_from_outside(TestContext context) { rejectByControllerClick(context,"m9_reject_controller_click_from_outside",false); }

    /**
     * 經 Controller 關門（[D-27]，spec 3.3）：參與者親手開門、上電（門開著，資格預覽不通過、不呼叫 start），再由 {@code clicker} 按 Controller 關門；同一 tick 延後刷新出發被拒
     * （平台不支援）。艙內兩人各恰一則平台的提示、沒有艙體字句（例如「條件已齊，等待啟動。」）；參與者自己按時由協調器送（onUse 不再送），艙外的 operator 按時由 onUse
     * 對他送一則。比較器 7、燈號 2。最後斷電、拿掉平台模擬。
     */
    private static void rejectByControllerClick(TestContext context,String label,boolean participant) {
        if(!Platform.isWindows()) { M9StartRejectionSupport.platformSkip(context,label); return; }
        var fixture=new NativeEntry(context,2);
        var hooks=new TestHooks();
        hooks.add(fixture::close);
        var step=M9StartRejectionSupport.defaultStep(context,fixture,hooks);
        context.waitAndRun(2,step.apply(() -> {
            var world=context.getWorld();
            var fault=CheckpointPlatformFault.simulateUnsupported(fixture.server);
            hooks.add(fault::close);
            context.assertTrue(M7HomePassageSupport.useDoor(world,fixture.frame,fixture.players.getFirst().player()) && M7HomePassageSupport.plainDoor(world,fixture.frame,true),
                    "M9_REJECT_FIXTURE：參與者親手開門");
            fixture.power();
            context.assertTrue(M7HomePassageSupport.comparator(world,fixture.frame)!=7,"M9_REJECT_FIXTURE：門開著時資格預覽不通過、不呼叫 start："+M7HomePassageSupport.comparator(world,fixture.frame));
            var w=new M9StartRejectionSupport.Watch(context,world,fixture.frame,List.copyOf(fixture.players),step);
            var clicker=participant ? fixture.players.getFirst() : fixture.operator;
            w.drain();
            M5GameTestSupport.hud(fixture.operator);
            context.assertTrue(M5GameTestSupport.interact(world,fixture.frame.controllerPos(),clicker.player()).isAccepted() && M7HomePassageSupport.plainDoor(world,fixture.frame,false),
                    "按 Controller 關門（"+label+"）");
            M9StartRejectionSupport.requireClickPrompts(w,clicker,participant,M9StartRejectionSupport.PLATFORM_UNSUPPORTED,label);
            fixture.power();
            context.waitAndRun(1,step.apply(() -> {
                hooks.release();
                context.complete();
            }));
        }));
    }

    /**
     * 只讀（spec 3.4、V09）：走廊容量不足（原艙最深的被拒點：暫占、預覽、參與者、平台、凍結候選 context 都走過）時上電，先在提示開著時取一次快照（每位參與者各恰一則），
     * 斷電之後以 testmod 開關關掉提示的送出、同一情境再上電取一次（一則都沒有）。兩次的 start 回傳（REJECTED）、比較器、燈號、journal（current 與 flushed）、registry 紀錄、
     * 暫占／runtime、走廊 reservation 與 lease、來源票逐項相同。
     */
    @GameTest(templateName="quantumchamber:m1_empty",batchId="m9_reject_prompts_are_read_only",tickLimit=100000)
    public void m9_reject_prompts_are_read_only(TestContext context) {
        var label="m9_reject_prompts_are_read_only";
        if(!Platform.isWindows()) { M9StartRejectionSupport.platformSkip(context,label); return; }
        var fixture=new NativeEntry(context,2);
        var hooks=new TestHooks();
        hooks.add(fixture::close);
        var step=M9StartRejectionSupport.defaultStep(context,fixture,hooks);
        context.waitAndRun(2,step.apply(() -> {
            M9TestHooks.fillCorridor(context,hooks);
            var w=new M9StartRejectionSupport.Watch(context,context.getWorld(),fixture.frame,List.copyOf(fixture.players),step);
            w.drain();
            fixture.power();
            w.requireEach(M9StartRejectionSupport.CORRIDOR_FULL,label+"（提示開著）");
            var shown=readOnlySnapshot(fixture);
            fixture.power();
            context.waitAndRun(2,step.apply(() -> {
                M9TestHooks.silenceStartRejectionPrompts(context,hooks);
                w.drain();
                fixture.power();
                w.requireNone(label+"（提示關掉）");
                var silent=readOnlySnapshot(fixture);
                context.assertTrue(shown.equals(silent),"M9_REJECT_PROMPT_NOT_READ_ONLY：提示的送出不影響 start 的回傳、journal、registry、暫占與走廊：開著="+shown+" 關掉="+silent);
                fixture.power();
                context.waitAndRun(1,step.apply(() -> {
                    hooks.release();
                    context.complete();
                }));
            }));
        }));
    }

    /** 只讀案的快照：比較器、燈號、journal 的 current 與 flushed、這座艙的 registry 紀錄、暫占／runtime／走廊／票（最後才直接呼叫一次正式 start，取它的回傳）。 */
    private static List<Object> readOnlySnapshot(NativeEntry fixture) {
        var world=fixture.context.getWorld();
        var controller=fixture.controller();
        var journal=SessionRecoveryState.get(fixture.server);
        var registry=dev.quantumchamber.chamber.ChamberRegistryState.get(fixture.server).registry();
        var state=new java.util.ArrayList<Object>(List.of(M7HomePassageSupport.comparator(world,fixture.frame),
                world.getBlockState(fixture.frame.controllerPos()).get(dev.quantumchamber.chamber.ChamberControllerBlock.LAMP),
                Map.copyOf(journal.records()),Map.copyOf(journal.flushedRecords()),String.valueOf(registry.records().get(controller.chamberUuid())),
                M4CandidateDoorGameTests.runtimeOwnership(fixture)));
        state.add(dev.quantumchamber.chamber.ChamberSessions.gateway().start(world,controller,fixture.players.stream().map(connection -> connection.player().getUuid()).toList()));
        return state;
    }

    /** 真backend的來源fixture；不改global gateway、不假返還或清除durable pending。 */
    static final class NativeEntry implements AutoCloseable {
        final TestContext context;
        final net.minecraft.server.MinecraftServer server;
        final net.minecraft.server.world.ServerWorld target;
        final dev.quantumchamber.chamber.ChamberFrame frame;
        final CorridorPageManager pages;
        final List<ConnectedGameTestPlayer> players=new java.util.ArrayList<>();
        final Map<UUID,net.minecraft.nbt.NbtElement> inventories=new java.util.HashMap<>();
        private boolean cohortFailureOwned;
        final BlockPos lever;
        final ConnectedGameTestPlayer operator;
        /** 建立 fixture 時 server 的世界數；同一個 GameTest server 先跑的案例可能已建立動態宇宙，無效 case 只比對這個起點，不寫死數量（T3 fix3）。 */
        final long worldsAtStart;
        /** 等待逾時自清的登記，只在 server thread 使用；同一 context 第二個 fixture 改標不明確，該 context 不自清（8-H，2026-11-11）。 */
        private static final Map<TestContext,Object> TIMEOUT_CLEANUP=new java.util.IdentityHashMap<>();
        private static final Object AMBIGUOUS=new Object();
        NativeEntry(TestContext context,int count) {
            this(context,count,Direction.NORTH);
        }
        NativeEntry(TestContext context,int count,Direction facing) {
            this(context,count,facing,true);
        }
        NativeEntry(TestContext context,int count,Direction facing,boolean trustedEffects) {
            this(context,count,facing,trustedEffects,BlockPos.ORIGIN);
        }
        NativeEntry(TestContext context,int count,Direction facing,boolean trustedEffects,BlockPos offset) {
            this.context=context; server=context.getWorld().getServer(); target=server.getWorld(dev.quantumchamber.superposition.SuperpositionWorld.KEY);
            worldsAtStart=worldCount();
            pages=CorridorPageManager.forServer(server);
            frame=ChamberGameTestBuilder.buildForSession(context,false,facing,false,offset);
            var anchor=switch(facing) { case NORTH -> ChamberGameTestBuilder.CONTROLLER; case SOUTH -> new BlockPos(7,7,10);
                case EAST -> new BlockPos(10,7,7); case WEST -> new BlockPos(4,7,7); default -> throw new IllegalArgumentException(); };
            lever=anchor.add(offset).offset(facing);
            operator=new ConnectedGameTestPlayer(context.getWorld());
            operator.player().refreshPositionAndAngles(CorridorGeometry.position(frame,3.5,6,-1.5),0,0);
            operator.player().setNoGravity(true);
            context.setBlockState(lever,net.minecraft.block.Blocks.LEVER.getDefaultState()
                    .with(net.minecraft.block.LeverBlock.FACE,net.minecraft.block.enums.BlockFace.WALL)
                    .with(net.minecraft.block.LeverBlock.FACING,facing));
            for(int i=0;i<count;i++) {
                var connection=new ConnectedGameTestPlayer(context.getWorld()); players.add(connection);
                var player=connection.player(); player.setNoGravity(true);
                player.refreshPositionAndAngles(CorridorGeometry.position(frame,1.5+i%5,1,1.5+i/5%5),17+i,9+i);
                player.setVelocity(Vec3d.ZERO);
                if(trustedEffects) player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE,1_000_000));
                player.getInventory().setStack(0,new net.minecraft.item.ItemStack(net.minecraft.item.Items.TORCH,7+i));
                inventories.put(player.getUuid(),player.writeNbt(new NbtCompound()).get("Inventory").copy());
            }
            TIMEOUT_CLEANUP.merge(context,this,(previous,current) -> AMBIGUOUS);
        }
        void power() { context.useBlock(lever,operator.player()); }
        dev.quantumchamber.chamber.ChamberControllerBlockEntity controller() {
            return (dev.quantumchamber.chamber.ChamberControllerBlockEntity)context.getWorld().getBlockEntity(frame.controllerPos());
        }
        SessionRecoveryRecord record() {
            var chamber=controller().chamberUuid();
            return SessionRecoveryState.get(server).flushedRecords().values().stream()
                    .filter(record -> record.chamberUuid().equals(chamber)).findFirst().orElse(null);
        }
        boolean returning() { return record()!=null && record().state()==SessionState.RETURNING; }
        boolean activeReady() {
            var record=record();
            if(record==null || record.state()!=SessionState.SUPERPOSITION || pages.currentMappings(record.sessionUuid()).epoch()!=1) return false;
            var entrance=pages.entrance(record.sessionUuid());
            return target.getBlockState(ChamberSpaceCoordinates.block(entrance,
                    record.semantics()==SessionSemantics.LATERAL_BUFF_MAINTAINED ? 0 : 3,3,
                    record.semantics()==SessionSemantics.LATERAL_BUFF_MAINTAINED ? 3 : 6)).isAir();
        }
        void assertNoSession() {
            context.assertTrue(record()==null,"無效cohort不能reserve／寫journal／入場");
            context.assertTrue(players.stream().allMatch(connection -> connection.player().getServerWorld()==context.getWorld()),"無效case全員保持來源");
            context.assertEquals(worldCount(),worldsAtStart,"無效case不創造新world");
        }
        long worldCount() { return java.util.stream.StreamSupport.stream(server.getWorlds().spliterator(),false).count(); }
        void assertInventory() {
            for(var connection : players) context.assertEquals(inventories.get(connection.player().getUuid()),
                    connection.player().writeNbt(new NbtCompound()).get("Inventory"),"native完整inventory保持");
        }
        void assertProtected() {
            context.assertTrue(!context.getWorld().setBlockState(frame.controllerPos().down(3),net.minecraft.block.Blocks.DIRT.getDefaultState()),
                    "pending失敗不可解除來源艙保護");
            context.assertTrue(!dev.quantumchamber.chamber.ChamberSessions.gateway().returnToOrigin(context.getWorld(),
                    controller()),"完整checkpoint與lease尚未收尾前不得假returnComplete");
        }
        /** Task4 之後交由真 backend 收尾；保留既有呼叫名稱以便對照 Task3 入場案例。 */
        void trustedTeardown(int tick,Runnable complete) {
            trustedTeardown(tick,complete,null,TeardownFault.NONE);
        }
        enum TeardownFault { NONE, CONDITION, READY, TIMEOUT }
        void trustedTeardown(int tick,Runnable complete,TestHooks hooks) {
            trustedTeardown(tick,complete,hooks,TeardownFault.NONE);
        }
        void trustedTeardown(int tick,Runnable complete,TestHooks hooks,TeardownFault fault) {
            var initial=record();
            if(hooks==null)context.assertTrue(initial!=null,"必須是已知 source session 才能要求收尾");
            var chamber=initial==null?controller().chamberUuid():initial.chamberUuid();
            context.assertTrue(chamber!=null,"收尾必須有exact chamber身分");
            if(context.getWorld().isReceivingRedstonePower(frame.controllerPos())) power();
            else dev.quantumchamber.chamber.ChamberSessions.gateway().returnToOrigin(context.getWorld(),controller());
            var journal=SessionRecoveryState.get(server);
            if(hooks!=null && initial!=null) {
                var afterLow=journal.flushedRecords().get(initial.sessionUuid());
                if(afterLow!=null && afterLow.state()==SessionState.RETURNING && afterLow.equals(journal.records().get(initial.sessionUuid())))
                    org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("M6_RETRY_RETURNING_CHECKED pid={} session={} state=RETURNING currentExact=true",ProcessHandle.current().pid(),initial.sessionUuid());
            }
            boolean[] returnVerified={false},closed={false},returnLogged={false};
            Runnable returned=() -> {
                    returnVerified[0]=false;
                    if(hooks==null)context.assertTrue(!journal.flushedRecords().containsKey(initial.sessionUuid()),"真release收據消費前已durable移除");
                    else {
                        java.util.function.Predicate<SessionRecoveryRecord> belongs=row->row.chamberUuid().equals(chamber)
                                || row.origin().worldKey().equals(context.getWorld().getRegistryKey().getValue()) && row.origin().controllerPos().equals(frame.controllerPos());
                        context.assertTrue(journal.flushedRecords().values().stream().noneMatch(belongs)
                                && journal.records().values().stream().noneMatch(belongs),"真release必須current/flushed都無此艙或此origin的session");
                    }
                    for(var connection : players) {
                        var player=connection.player();
                        context.assertTrue(player.getServerWorld()==context.getWorld()
                                && dev.quantumchamber.chamber.ChamberOccupantService.contains(
                                        dev.quantumchamber.chamber.ChamberGeometry.interiorBox(frame),player.getBoundingBox()),
                                "真backend全員回同source完整bbox");
                    }
                    context.assertTrue(dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(context.getWorld(),frame.controllerPos()),
                            "LOW真返還收尾後解除來源保護");
                    returnVerified[0]=true;
                    if(hooks!=null && !returnLogged[0]) {
                        returnLogged[0]=true;
                        org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("M6_RETRY_RETURN_VERIFIED pid={} session={} chamber={} returned=true",ProcessHandle.current().pid(),initial==null?"NO_CHECKED":initial.sessionUuid(),chamber);
                    }
            };
            if(hooks!=null)hooks.add(() -> {
                if(!returnVerified[0])throw new IllegalStateException("M6_RETRY_CLOSE_PENDING_RETURN_NOT_VERIFIED");
                if(!closed[0]) {closed[0]=true;close();}
            });
            boolean[] injected={false};
            Runnable mark=() -> {
                if(!injected[0]) {
                    injected[0]=true;
                    org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("M6_RETRY_TEARDOWN_FAULT kind={} pid={} session={} returned=true",fault,ProcessHandle.current().pid(),initial==null?"NO_CHECKED":initial.sessionUuid());
                }
            };
            java.util.function.BooleanSupplier condition=() -> {
                if(dev.quantumchamber.chamber.ChamberSessions.gateway().presence(server,chamber)
                        !=dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE){returnVerified[0]=false;return false;}
                if(fault==TeardownFault.CONDITION || fault==TeardownFault.TIMEOUT) {
                    returned.run();mark.run();
                    if(fault==TeardownFault.CONDITION)throw new IllegalStateException("M6_RETRY_TEARDOWN_CONDITION");
                    return false;
                }
                return true;
            };
            java.util.function.IntConsumer ready=ignored -> {
                Throwable original=null;
                try {
                    returned.run();
                    if(fault==TeardownFault.READY){mark.run();throw new IllegalStateException("M6_RETRY_TEARDOWN_READY");}
                    complete.run();
                } catch(RuntimeException | Error failure) {
                    original=hooks==null?failure:hooks.primary(failure);
                    if(original instanceof RuntimeException runtime)throw runtime;throw (Error)original;
                }
                finally {
                    if(hooks==null)close();
                    else if(original!=null)hooks.releaseAfter(original);
                    else hooks.release();
                }
            };
            if(fault==TeardownFault.TIMEOUT)whenUntil(context,tick,condition,ready,System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(2),hooks);
            else when(context,tick,condition,ready,hooks);
        }
        /** 原等待失敗仍是本GameTest的結果；完成正式返還後才把同一原錯交給GameTest。 */
        void failCohortAfterCleanup(int tick,RuntimeException original,CohortWaitTrace trace) {
            if(cohortFailureOwned) {
                original.addSuppressed(new IllegalStateException("具名cohort失敗收尾已由同一fixture持有"));
                throw original;
            }
            cohortFailureOwned=true;
            try { new CohortFailureCleanup(this,trace,original,tick).start(); }
            catch(RuntimeException cleanupFailure) {
                if(cleanupFailure!=original) original.addSuppressed(cleanupFailure);
                throw original;
            }
        }
        /** milk 的 captured 身分與終局通知；舊 overload 不改。 */
        void failCohortAfterCleanup(int tick,RuntimeException original,CohortWaitTrace trace,
                SessionRecoveryRecord initial,boolean skipLow,MilkCleanupTerminal terminal) {
            try {
                if(cohortFailureOwned) throw new IllegalStateException("milk cleanup owner 重複");
                cohortFailureOwned=true;
                new CohortFailureCleanup(this,trace,original,tick,initial,skipLow,terminal).start();
            } catch(RuntimeException | Error failure) {
                appendMilkFailure(original,failure);
                if(!terminal.done())deliverMilkTerminal(terminal,original,false,"CONSTRUCTOR_OR_START_FAILED");
                throw original;
            }
        }
        /**
         * 回呼內的斷言失敗或例外（T5 Step 0：{@code sharedEntry} 外層回呼）：與等待逾時同一條路，本 context 唯一登記的 fixture 仍有本艙 session 時
         * 走既有正式失敗收尾，收尾結束才丟出原錯；查詢失敗、沒有 session 或已有收尾時照原樣丟出。
         */
        static void failAfterCallbackCleanup(TestContext context,int tick,RuntimeException failure) {
            failAfterCleanup(context,tick,failure,"callback-failure");
        }
        /**
         * 只供 {@code whenUntil} 的逾時分支（hooks==null）：本 context 唯一登記的 fixture 仍有本艙 session 時，
         * 改走既有正式失敗收尾，收尾結束才丟出原逾時錯誤；查詢失敗、沒有 session 或已有收尾時照原樣丟出。
         */
        static void failAfterTimeoutCleanup(TestContext context,int tick,RuntimeException timeout) {
            failAfterCleanup(context,tick,timeout,"when-timeout");
        }
        /** {@link #failAfterTimeoutCleanup} 與 {@link #failAfterCallbackCleanup} 的共用本體；{@code stage} 只是收尾 trace 的標記。 */
        private static void failAfterCleanup(TestContext context,int tick,RuntimeException timeout,String stage) {
            NativeEntry fixture=null; UUID sid=null;
            try {
                if(TIMEOUT_CLEANUP.get(context) instanceof NativeEntry entry && !entry.cohortFailureOwned) {
                    var record=entry.record();
                    if(record!=null) { fixture=entry; sid=record.sessionUuid(); }
                }
            } catch(RuntimeException lookupFailure) { timeout.addSuppressed(lookupFailure); }
            if(fixture==null) throw timeout;
            TIMEOUT_CLEANUP.remove(context,fixture);
            var trace=new CohortWaitTrace(fixture,sid,-1,tick,-1L,stage,"when",null);
            try { trace.failed(tick,timeout); }
            catch(RuntimeException diagnosticFailure) { timeout.addSuppressed(diagnosticFailure); }
            fixture.failCohortAfterCleanup(tick,timeout,trace);
        }
        @Override public void close() { TIMEOUT_CLEANUP.remove(context,this); players.forEach(ConnectedGameTestPlayer::close); operator.close(); }
    }
    /** 測試專用失敗收尾：只呼叫正式LOW與返還入口，不直接改journal、slot、lease或ticket。 */
    private static final class CohortFailureCleanup {
        private final NativeEntry fixture;
        private final CohortWaitTrace trace;
        private final RuntimeException original;
        private final UUID sid;
        private final UUID chamber;
        private final int startTick;
        private final int deadlineTick;
        private final long startNanos=System.nanoTime();
        private final long deadlineNanos=startNanos+java.util.concurrent.TimeUnit.SECONDS.toNanos(60);
        private RuntimeException firstCleanupFailure;
        private String phase="START";
        private SessionRecoveryRecord milkInitial;
        private boolean milkSkipLow;
        private MilkCleanupTerminal milkTerminal;
        private final java.util.Set<UUID> milkCloseAttempted=new java.util.HashSet<>();
        CohortFailureCleanup(NativeEntry fixture,CohortWaitTrace trace,RuntimeException original,int startTick) {
            this.fixture=fixture; this.trace=trace; this.original=original; this.sid=trace.sid;
            var record=fixture.record();
            this.chamber=record==null ? null : record.chamberUuid();
            this.startTick=startTick;
            this.deadlineTick=Math.min(99000,startTick+20000);
        }
        CohortFailureCleanup(NativeEntry fixture,CohortWaitTrace trace,RuntimeException original,int startTick,
                SessionRecoveryRecord initial,boolean skipLow,MilkCleanupTerminal terminal) {
            this.fixture=fixture;this.trace=trace;this.original=original;this.sid=trace.sid;
            this.chamber=initial.chamberUuid();this.startTick=startTick;this.deadlineTick=Math.min(99000,startTick+20000);
            this.milkInitial=initial;this.milkSkipLow=skipLow;this.milkTerminal=terminal;
            if(!sid.equals(initial.sessionUuid()) || chamber==null || !chamber.equals(fixture.controller().chamberUuid()))
                throw new IllegalStateException("MILK_CLEANUP_IDENTITY");
            var current=fixture.record();
            if(current!=null && (!sid.equals(current.sessionUuid()) || !chamber.equals(current.chamberUuid())))
                throw new IllegalStateException("MILK_CLEANUP_FOREIGN_SESSION");
        }
        void start() {
            if(milkTerminal!=null) {milkGuard(() -> milkStart());return;}
            info("BEGIN",startTick);
            if(chamber==null || !sid.equals(fixture.record().sessionUuid())) {
                failNow("找不到本cohort的checked來源session",startTick);
                return;
            }
            if(startTick>=deadlineTick) { failNow("GameTest剩餘tick不足以啟動收尾",startTick); return; }
            try {
                phase="LOW";
                if(fixture.context.getWorld().isReceivingRedstonePower(fixture.frame.controllerPos())) fixture.power();
            } catch(RuntimeException cleanupFailure) { firstCleanupFailure=cleanupFailure; failNow("LOW失敗",startTick); return; }
            schedule(startTick+1);
        }
        /** milk 的所有同步／異步出口都經同一 terminal，原 helper 分支維持不變。 */
        private void milkGuard(Runnable work) {
            if(milkTerminal.done())return;
            try {work.run();}
            catch(RuntimeException | Error failure) {
                appendMilkFailure(original,failure);
                if(!milkTerminal.done())milkFinish(false,"INCOMPLETE");
                throw original;
            }
        }
        private void milkError(Throwable failure) {
            if(firstCleanupFailure==null && failure instanceof RuntimeException runtime)firstCleanupFailure=runtime;
            appendMilkFailure(original,failure);
        }
        private void milkStart() {
            info("BEGIN",startTick);
            if(startTick>=deadlineTick) {milkIncomplete("GameTest剩餘tick不足");return;}
            if(!milkSkipLow) {
                boolean powered=fixture.context.getWorld().isReceivingRedstonePower(fixture.frame.controllerPos());
                milkTerminal.lowAttempted();
                if(powered)fixture.power();
                else dev.quantumchamber.chamber.ChamberSessions.gateway().returnToOrigin(fixture.context.getWorld(),fixture.controller());
            }
            milkSchedule(startTick+1);
        }
        private void milkSchedule(int tick) {
            if(tick>deadlineTick || System.nanoTime()>=deadlineNanos){milkIncomplete("測試收尾觀測期限已到");return;}
            fixture.context.runAtTick(tick,() -> milkGuard(() -> milkPoll(tick)));
        }
        private void milkPoll(int tick) {
            boolean expired=tick>=deadlineTick || System.nanoTime()>=deadlineNanos;
            phase="RETURNING";
            if(!expired)try {
                var current=fixture.record();
                if(!milkInitial.chamberUuid().equals(fixture.controller().chamberUuid()) || current!=null
                        && (!sid.equals(current.sessionUuid()) || !chamber.equals(current.chamberUuid())))
                    throw new IllegalStateException("MILK_CLEANUP_FOREIGN_SESSION");
                dev.quantumchamber.chamber.ChamberSessions.gateway().returnToOrigin(fixture.context.getWorld(),fixture.controller());
            }catch(RuntimeException failure){milkError(failure);}
            boolean clean=false;
            try {clean=cleanWitness(dev.quantumchamber.chamber.ChamberSessions.gateway());}
            catch(RuntimeException failure){milkError(failure);}
            if(clean) {
                phase="CLOSE";
                boolean closeFailed=closeMilkPlayers(fixture,milkCloseAttempted,original).failed();
                boolean late=expired || tick>=deadlineTick || System.nanoTime()>=deadlineNanos;
                if(late)milkError(new IllegalStateException("milk 正式返還在期限後才確認"));
                milkFinish(!closeFailed && !late,closeFailed?"CLOSE_FAILED":late?"LATE_BACKEND_CLEAN":
                        firstCleanupFailure!=null || original.getSuppressed().length>0?"CLEAN_WITH_RETRY_ERROR":"CLEAN");return;
            }
            if(expired || tick>=deadlineTick || System.nanoTime()>=deadlineNanos){milkIncomplete("正式返還無法在期限內確認");return;}
            milkSchedule(tick+1);
        }
        private void milkIncomplete(String reason) {
            milkError(new IllegalStateException("milk 收尾未完成："+reason));
            milkFinish(false,"INCOMPLETE");
        }
        private void milkFinish(boolean clean,String terminalPhase) {
            phase=terminalPhase;
            info("FINAL",startTick);
            deliverMilkTerminal(milkTerminal,original,clean,phase);
            throw original;
        }
        private void schedule(int tick) {
            if(tick>deadlineTick || System.nanoTime()-deadlineNanos>=0) {
                failNow("測試收尾觀測期限已到，不再排下一tick",tick-1); return;
            }
            try { fixture.context.runAtTick(tick,() -> poll(tick)); }
            catch(RuntimeException schedulingFailure) { firstCleanupFailure=schedulingFailure; failNow("收尾排程失敗",tick); }
        }
        private void poll(int tick) {
            boolean expired=tick>=deadlineTick || System.nanoTime()-deadlineNanos>=0;
            phase=expired ? "EXPIRED_WITNESS" : "RETURNING";
            boolean clean=false;
            if(!expired) try {
                // false 表示尚在返還或仍有操作，絕不能當完成；後續tick以正式witness為準。
                dev.quantumchamber.chamber.ChamberSessions.gateway().returnToOrigin(fixture.context.getWorld(),fixture.controller());
            } catch(RuntimeException requestFailure) {
                if(firstCleanupFailure==null) firstCleanupFailure=requestFailure;
            }
            // LOW可能已使production自行完成返還；請求失敗仍要獨立唯讀核正式完成狀態。
            try { clean=cleanWitness(dev.quantumchamber.chamber.ChamberSessions.gateway()); }
            catch(RuntimeException witnessFailure) { if(firstCleanupFailure==null) firstCleanupFailure=witnessFailure; }
            boolean expiredAfterWitness=expired || tick>=deadlineTick || System.nanoTime()-deadlineNanos>=0;
            if(clean) {
                phase="CLOSE";
                RuntimeException closeFailure=null;
                for(var connection : fixture.players) {
                    try { connection.close(); }
                    catch(RuntimeException failure) { if(closeFailure==null) closeFailure=failure; else closeFailure.addSuppressed(failure); }
                }
                try { fixture.operator.close(); }
                catch(RuntimeException failure) { if(closeFailure==null) closeFailure=failure; else closeFailure.addSuppressed(failure); }
                for(var connection : fixture.players) if(fixture.server.getPlayerManager().getPlayer(connection.player().getUuid())!=null) {
                    var remaining=new IllegalStateException("cohort玩家連線尚未關閉："+connection.player().getUuid());
                    if(closeFailure==null) closeFailure=remaining; else closeFailure.addSuppressed(remaining);
                }
                if(fixture.server.getPlayerManager().getPlayer(fixture.operator.player().getUuid())!=null) {
                    var remaining=new IllegalStateException("operator連線尚未關閉");
                    if(closeFailure==null) closeFailure=remaining; else closeFailure.addSuppressed(remaining);
                }
                boolean expiredAfterClose=expiredAfterWitness || tick>=deadlineTick || System.nanoTime()-deadlineNanos>=0;
                if(firstCleanupFailure!=null) original.addSuppressed(firstCleanupFailure);
                if(closeFailure!=null) original.addSuppressed(closeFailure);
                if(expiredAfterClose) original.addSuppressed(new IllegalStateException("測試收尾在期限後才確認正式返還："+witness(tick)));
                phase=closeFailure!=null ? "CLOSE_FAILED" : expiredAfterClose ? "LATE_BACKEND_CLEAN"
                        : firstCleanupFailure!=null ? "CLEAN_WITH_RETRY_ERROR" : "CLEAN";
                info("FINAL",tick);
                throw original;
            }
            if(expiredAfterWitness || tick>=deadlineTick || System.nanoTime()-deadlineNanos>=0) {
                failNow("正式返還無法在測試收尾觀測期限內確認",tick); return;
            }
            schedule(tick+1);
        }
        private boolean cleanWitness(dev.quantumchamber.chamber.ChamberSessionGateway gateway) {
            phase="WITNESS";
            if(gateway.presence(fixture.server,chamber)!=dev.quantumchamber.chamber.ChamberSessionGateway.Presence.NONE) return false;
            var journal=SessionRecoveryState.get(fixture.server);
            if(journal.flushedRecords().containsKey(sid) || journal.records().containsKey(sid)) return false;
            for(var connection : fixture.players) {
                var player=connection.player();
                if(player.getServerWorld()!=fixture.context.getWorld() || !dev.quantumchamber.chamber.ChamberOccupantService.contains(
                        dev.quantumchamber.chamber.ChamberGeometry.interiorBox(fixture.frame),player.getBoundingBox())) return false;
            }
            if(!dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(fixture.context.getWorld(),fixture.frame.controllerPos())) return false;
            try { fixture.pages.currentMappings(sid); return false; }
            catch(IllegalArgumentException unknown) { if(!"未知 session".equals(unknown.getMessage())) throw unknown; }
            return !fixture.pages.releaseComplete(sid);
        }
        private void failNow(String reason,int tick) {
            if(firstCleanupFailure!=null) original.addSuppressed(firstCleanupFailure);
            original.addSuppressed(new IllegalStateException("具名cohort收尾未完成："+reason+" "+witness(tick)));
            phase="INCOMPLETE";
            info("FINAL",tick);
            throw original;
        }
        private String witness(int tick) {
            var line=new StringBuilder("sid=").append(sid).append(" phase=").append(phase)
                    .append(" startTick=").append(startTick).append(" tick=").append(tick)
                    .append(" deadlineTick=").append(deadlineTick)
                    .append(" elapsedMs=").append(java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-startNanos))
                    .append(" deadlineNanos=").append(deadlineNanos);
            try {
                var journal=SessionRecoveryState.get(fixture.server);
                line.append(" presence=").append(chamber==null ? "UNKNOWN" : dev.quantumchamber.chamber.ChamberSessions.gateway().presence(fixture.server,chamber))
                        .append(" flushed=").append(journal.flushedRecords().containsKey(sid))
                        .append(" current=").append(journal.records().containsKey(sid));
                boolean sourceBbox=true,playersClosed=true;
                for(var connection : fixture.players) {
                    var player=connection.player();
                    sourceBbox &= player.getServerWorld()==fixture.context.getWorld() && dev.quantumchamber.chamber.ChamberOccupantService.contains(
                            dev.quantumchamber.chamber.ChamberGeometry.interiorBox(fixture.frame),player.getBoundingBox());
                    playersClosed &= fixture.server.getPlayerManager().getPlayer(player.getUuid())==null;
                }
                line.append(" sourceBbox=").append(sourceBbox).append(" playersClosed=").append(playersClosed)
                        .append(" operatorClosed=").append(fixture.server.getPlayerManager().getPlayer(fixture.operator.player().getUuid())==null)
                        .append(" mayMutate=").append(dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(fixture.context.getWorld(),fixture.frame.controllerPos()));
                boolean spaceAbsent=false;
                try { fixture.pages.currentMappings(sid); }
                catch(IllegalArgumentException unknown) { if(!"未知 session".equals(unknown.getMessage())) throw unknown; spaceAbsent=true; }
                line.append(" spaceAbsent=").append(spaceAbsent).append(" releaseReceiptOutstanding=").append(fixture.pages.releaseComplete(sid));
            } catch(RuntimeException observed) { if(milkTerminal!=null)milkError(observed);line.append(" witnessFailure=").append(observed.getClass().getSimpleName()).append(':').append(observed.getMessage()); }
            return line.append(" waitStage=").append(trace.stage)
                    .append(" waitExpectedEpoch=").append(trace.expectedEpoch)
                    .append(" waitLabel=").append(trace.label).append(" waitCondition=").append(trace.condition).toString();
        }
        private void info(String event,int tick) {
            try { org.slf4j.LoggerFactory.getLogger("quantumchamber").info("CI_W1_COHORT_CLEANUP {} {}",event,witness(tick)); }
            catch(RuntimeException diagnosticFailure) { if(milkTerminal!=null)milkError(diagnosticFailure);else original.addSuppressed(diagnosticFailure); }
        }
    }
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m2_return_cohort", tickLimit = 100000)
    public void trusted_offline_cohort_cannot_be_dropped_before_release_windows(TestContext context) {
        if (!Platform.isWindows()) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("平台略過：Windows 原生離線 cohort 收尾保護");
            context.complete(); return;
        }
        var fixture=new TrustedSpace(context,Direction.NORTH,2); fixture.prepare();
        when(context,1,() -> fixture.manager.ready(fixture.prepared),tick -> {
            fixture.commit();
            var server=context.getWorld().getServer();
            var first=fixture.initial.participants().get(0); var absent=fixture.initial.participants().get(1);
            var player=fixture.players.get(0).player(); var profile=fixture.players.get(1).player().getGameProfile();
            move(context.getWorld(),player,new CorridorPageManager.PhysicalPose(first.sourcePosition(),first.sourceVelocity(),first.yaw(),first.pitch()));
            saveCheckpoint(server,player); fixture.players.get(0).close(); fixture.players.get(1).close();
            context.assertTrue(server.getPlayerManager().getPlayer(absent.playerUuid())==null && fixture.target.getEntity(absent.playerUuid())==null,
                    "第二位真的離線且不再形成 live pin，不能只模擬 returned flag");
            var returnedFirst=new SessionRecoveryRecord.Participant(first.playerUuid(),first.sourcePosition(),first.sourceVelocity(),first.yaw(),first.pitch(),
                    first.quantumStateSnapshot(),true);
            var full=fixture.initial.withProgress(List.of(returnedFirst,absent),fixture.initial.spaceLeases(),SessionState.RETURNING,false);
            fixture.state.put(full); fixture.state.flush(server); fixture.manager.release(fixture.session);
            var before=journalBytes(server); var writes=DoorWriteFault.observeWrites(fixture.target);
            boolean rejected=false;
            try {
                fixture.state.put(full.withProgress(List.of(returnedFirst),full.spaceLeases(),full.state(),full.restoreEntryEffectOnReturn()));
            } catch(IllegalArgumentException expected) { rejected=true; }
            fixture.state.flush(server);
            final boolean refused=rejected;
            context.runAtTick(tick+2,() -> {
                try {
                    context.assertEquals(0,writes.total(),"離線未返還者遭漏列時不得有任何真清理寫入");
                    context.assertTrue(refused,"同 SID 不可用縮減 cohort 取代全員返還");
                    context.assertTrue(java.util.Arrays.equals(before,journalBytes(server)),"拒絕後正式 durable journal bytes 不變，重啟仍有完整 A/B");
                    context.assertEquals(full,fixture.state.flushedRecords().get(fixture.session),"完整來源 cohort 持續保存在 durable snapshot");
                    context.assertTrue(!fixture.manager.releaseComplete(fixture.session),"離線未返還不得完成");
                    var bounds=fixture.initial.spaceLeases().getFirst().bounds();
                    context.assertTrue(!fixture.target.setBlockState(new BlockPos(bounds.getMinX(),bounds.getMinY(),bounds.getMinZ()),net.minecraft.block.Blocks.DIRT.getDefaultState()),
                            "尚未返還的 lease guard 不得移除");
                    var other=new TrustedSpace(context,Direction.NORTH,1);
                    context.assertTrue(other.prepared.target().instances().getFirst().ref().slotId()!=fixture.initial.spaceLeases().getFirst().slotId(),
                            "未返還 lease 不能被另一 reservation 重用");
                    fixture.manager.retire(fixture.manager.cancelPrepared(other.prepared)); other.players.forEach(ConnectedGameTestPlayer::close);
                } finally { writes.close(); }
                // 以相同 UUID 真正重新登入，再由測試可信編排傳回來源與保存，才更新 returned。
                var data=ConnectedClientData.createDefault(profile,false);
                var rejoined=new ServerPlayerEntity(server,context.getWorld(),data.gameProfile(),data.syncedOptions());
                var connection=new ClientConnection(NetworkSide.SERVERBOUND); var channel=new EmbeddedChannel(connection);
                try {
                    server.getPlayerManager().onPlayerConnect(connection,rejoined,data);
                    context.assertEquals(absent.playerUuid(),rejoined.getUuid(),"重新登入保持離線玩家 UUID");
                    context.assertTrue(rejoined.getServerWorld()==fixture.target,"重新載入仍在原先未返還的 Superposition");
                    move(context.getWorld(),rejoined,new CorridorPageManager.PhysicalPose(absent.sourcePosition(),absent.sourceVelocity(),absent.yaw(),absent.pitch()));
                    saveCheckpoint(server,rejoined);
                    var returnedAbsent=new SessionRecoveryRecord.Participant(absent.playerUuid(),absent.sourcePosition(),absent.sourceVelocity(),absent.yaw(),absent.pitch(),
                            absent.quantumStateSnapshot(),true);
                    fixture.state.put(full.withProgress(List.of(returnedAbsent,returnedFirst),full.spaceLeases(),full.state(),full.restoreEntryEffectOnReturn()));
                    fixture.state.flush(server);
                } finally { server.getPlayerManager().remove(rejoined); channel.finishAndReleaseAll(); }
                when(context,tick+3,() -> fixture.manager.releaseComplete(fixture.session),ignored -> { fixture.assertComplete(); context.complete(); });
            });
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m2_return_snapshot", tickLimit = 100000)
    public void trusted_return_source_snapshot_changes_are_rejected_windows(TestContext context) {
        if (!Platform.isWindows()) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("平台略過：Windows 原生來源快照不變與返還重試");
            context.complete(); return;
        }
        withTrustedSpace(context,"snapshot",Direction.NORTH,1,SessionSemantics.LEGACY_FORWARD_CONSUMED,fixture -> { fixture.prepare();
        fixture.run.await(1,"INITIAL_READY",() -> fixture.manager.ready(fixture.prepared),tick -> {
            fixture.commit(); fixture.returnTrusted();
            var full=fixture.state.flushedRecords().get(fixture.session); var person=full.participants().getFirst();
            var before=journalBytes(context.getWorld().getServer());
            var changedNbt=person.quantumStateSnapshot(); changedNbt.putString("immutable-source-proof","changed");
            var changed=List.of(
                    new SessionRecoveryRecord.Participant(person.playerUuid(),person.sourcePosition().add(1,0,0),person.sourceVelocity(),person.yaw(),person.pitch(),person.quantumStateSnapshot(),true),
                    new SessionRecoveryRecord.Participant(person.playerUuid(),person.sourcePosition(),person.sourceVelocity().add(0,1,0),person.yaw(),person.pitch(),person.quantumStateSnapshot(),true),
                    new SessionRecoveryRecord.Participant(person.playerUuid(),person.sourcePosition(),person.sourceVelocity(),person.yaw()+1,person.pitch(),person.quantumStateSnapshot(),true),
                    new SessionRecoveryRecord.Participant(person.playerUuid(),person.sourcePosition(),person.sourceVelocity(),person.yaw(),person.pitch()+1,person.quantumStateSnapshot(),true),
                    new SessionRecoveryRecord.Participant(person.playerUuid(),person.sourcePosition(),person.sourceVelocity(),person.yaw(),person.pitch(),changedNbt,true));
            int refused=0;
            for(var candidate : changed) try {
                fixture.state.put(full.withProgress(List.of(candidate),full.spaceLeases(),full.state(),false));
            } catch(IllegalArgumentException expected) { refused++; }
            context.assertEquals(5,refused,"同 UUID 的 position／velocity／yaw／pitch／完整 NBT 逐欄改動都必須拒絕");
            context.assertTrue(!fixture.state.isDirty(),"被拒絕的 put 不可修改 dirty");
            context.assertEquals(full,fixture.state.records().get(fixture.session),"被拒絕的 put 不可修改 current record");
            fixture.state.flush(context.getWorld().getServer());
            context.assertTrue(java.util.Arrays.equals(before,journalBytes(context.getWorld().getServer())),"來源快照拒絕後正式 bytes 不變");
            fixture.run.await(tick+1,"RETURN_RELEASE",() -> fixture.manager.releaseComplete(fixture.session),ignored -> { fixture.assertComplete(); context.complete(); });
        });
        });
    }

    private static byte[] journalBytes(net.minecraft.server.MinecraftServer server) {
        try { return java.nio.file.Files.readAllBytes(server.getSavePath(net.minecraft.util.WorldSavePath.ROOT).resolve("data").resolve(SessionRecoveryState.STATE_ID+".dat")); }
        catch(java.io.IOException failure) { throw new IllegalStateException(failure); }
    }
    private static void saveCheckpoint(net.minecraft.server.MinecraftServer server,ServerPlayerEntity player) {
        try { PlayerCheckpointStore.saveAndVerify(server,player,Optional.empty()); }
        catch(java.io.IOException failure) { throw new IllegalStateException(failure); }
    }
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m2_entrance_edge", tickLimit = 100000)
    public void trusted_entrance_alias_edge_preserves_open_intent_windows(TestContext context) {
        if (!Platform.isWindows()) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("平台略過：Windows 原生入口切邊與 OPEN 重建正向");
            context.complete(); return;
        }
        var fixture=new TrustedSpace(context,Direction.NORTH,1); fixture.prepare();
        when(context,1,() -> fixture.manager.ready(fixture.prepared),tick -> {
            fixture.commit();
            var oldFrame=fixture.manager.entrance(fixture.session);
            context.assertEquals(net.minecraft.util.ActionResult.SUCCESS,useEntrance(fixture,oldFrame),"先由真 Controller 操作保存 OPEN 意圖");
            var player=fixture.players.getFirst().player();
            move(fixture.target,player,new CorridorPageManager.PhysicalPose(fixture.manager.toPhysical(fixture.session,3.5,1,672.5),Vec3d.ZERO,0,0));
            var oldRef=fixture.manager.currentMappings(fixture.session).instances().getFirst().ref();
            var edge=fixture.manager.prepareRemap(fixture.session,1,Set.of(7L));
            var view=edge.target().instances().getFirst();
            context.assertEquals(0L,view.aliasStartBlock(),"第7頁維持精確576 apron起點");
            context.assertEquals(1440L,view.aliasEndBlock(),"第7頁維持精確576 apron終點");
            when(context,tick+1,() -> fixture.manager.ready(edge),edgeTick -> {
                context.assertTrue(nativeLeaseReady(fixture.target,view.bounds()),"完整 footprint 仍需 FULL/entity loaded/ticking");
                var batch=fixture.manager.beginRemap(edge,Map.of(player.getUuid(),oldRef));
                move(fixture.target,player,batch.moves().getFirst().after());
                var retired=fixture.manager.commitRemap(batch);
                assertRejected(context,() -> fixture.manager.entrance(fixture.session),"切邊alias不可提供不完整入口 frame");
                var absentFrame=new dev.quantumchamber.chamber.ChamberFrame(view.localBlockOrigin().add(-3,6,
                        Math.toIntExact(-view.logicalAnchorBlock())),Direction.NORTH);
                for(int z=0;z<=6;z++) for(int y=0;y<=6;y++) for(int x=0;x<=6;x++) {
                    var position=CorridorGeometry.block(absentFrame,x,y,z);
                    var block=fixture.target.getBlockState(position);
                    boolean side=x==0 || x==6;
                    boolean shell=side || y==0 || y==6 || z==0;
                    var expected=side && y>0 && y<6 && z>=1 && z<=5 ? dev.quantumchamber.registry.ModBlocks.QUANTUM_BULKHEAD
                            : shell ? dev.quantumchamber.registry.ModBlocks.ADAPTIVE_ALLOY : net.minecraft.block.Blocks.AIR;
                    context.assertTrue(block.isOf(expected),"沒有 overlay 時343格全部由普通封端走廊填滿："+x+","+y+","+z);
                    context.assertTrue(fixture.target.getBlockEntity(position)==null,"切邊不得留下 Controller block entity");
                }
                context.assertTrue(!fixture.target.setBlockState(absentFrame.controllerPos(),net.minecraft.block.Blocks.DIRT.getDefaultState()),
                        "沒有入口的current lease仍受保護");
                var stale=SessionEntranceDoorService.tryToggle(fixture.target,oldFrame.controllerPos());
                context.assertTrue(stale.isPresent() && !stale.orElseThrow().changed(),"退休入口不得操作或回落 Origin");
                fixture.manager.retire(retired);
                move(fixture.target,player,new CorridorPageManager.PhysicalPose(fixture.manager.toPhysical(fixture.session,3.5,1,576.5),Vec3d.ZERO,0,0));
                var back=fixture.manager.prepareRemap(fixture.session,2,Set.of(6L));
                context.assertEquals(-96L,back.target().instances().getFirst().aliasStartBlock(),"第6頁仍維持精確576 apron");
                context.assertEquals(1344L,back.target().instances().getFirst().aliasEndBlock(),"第6頁不額外擴大租約");
                when(context,edgeTick+1,() -> fixture.manager.ready(back),backTick -> {
                    var returning=fixture.manager.beginRemap(back,Map.of(player.getUuid(),view.ref()));
                    move(fixture.target,player,returning.moves().getFirst().after());
                    fixture.manager.retire(fixture.manager.commitRemap(returning));
                    var restored=fixture.manager.entrance(fixture.session);
                    var controller=(dev.quantumchamber.chamber.ChamberControllerBlockEntity)fixture.target.getBlockEntity(restored.controllerPos());
                    context.assertTrue(controller!=null,"回到完整連接區後建立真 Controller");
                    context.assertEquals(ChamberInstanceKind.PROJECTION,controller.instanceKind(),"恢復入口仍是 replica");
                    context.assertEquals(fixture.initial.chamberUuid(),controller.chamberUuid(),"恢復來源身分");
                    context.assertTrue(fixture.target.getBlockState(CorridorGeometry.block(restored,3,3,0))
                            .get(dev.quantumchamber.chamber.QuantumBulkheadBlock.OPEN),"暫無入口不丟失前門 OPEN 意圖");
                    context.assertTrue(fixture.target.getBlockState(CorridorGeometry.block(restored,3,3,6)).isAir(),"後孔 OPEN 同樣恢復");
                    for(int z : new int[]{-1,7}) context.assertTrue(fixture.target.getBlockState(CorridorGeometry.block(restored,3,3,z)).isAir(),
                            "兩側連接格必須為普通走廊內部，不是 cap");
                    fixture.returnTrusted();
                    when(context,backTick+1,() -> fixture.manager.releaseComplete(fixture.session),ignored -> { fixture.assertComplete(); context.complete(); });
                });
            });
        });
    }
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m2_return_before_prepare", tickLimit = 100000)
    public void trusted_returning_before_prepare_retires_durable_reservation(TestContext context) {
        var fixture=new TrustedSpace(context,Direction.NORTH,1);
        var initial=fixture.initial;
        fixture.state.put(initial.withProgress(initial.participants(),initial.spaceLeases(),SessionState.RETURNING,true));
        fixture.state.flush(context.getWorld().getServer());
        assertRejected(context,() -> fixture.manager.prepare(fixture.prepared),"RETURNING不可入列geometry");
        var bounds=fixture.prepared.target().instances().getFirst().bounds();
        when(context,1,() -> !nativeLeaseReady(fixture.target,bounds),tick -> {
            fixture.finishUnentered();
            when(context,tick+1,() -> fixture.manager.releaseComplete(fixture.session),ignored -> { fixture.assertComplete(); context.complete(); });
        });
    }
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m2_clear_retry", tickLimit = 100000)
    public void trusted_retirement_retries_failed_cell_before_release(TestContext context) {
        var fixture=new TrustedSpace(context,Direction.NORTH,1); fixture.prepare();
        when(context,1,() -> fixture.manager.ready(fixture.prepared),tick -> {
            var bounds=fixture.prepared.target().instances().getFirst().bounds();
            var first=new BlockPos(bounds.getMinX(),bounds.getMinY(),bounds.getMinZ());
            context.assertTrue(fixture.target.getBlockState(first).isOf(dev.quantumchamber.registry.ModBlocks.ADAPTIVE_ALLOY),"選定真實已建造方塊");
            var fault=DoorWriteFault.failFirstClear(fixture.target,first);
            fixture.finishUnentered();
            when(context,tick+1,() -> fixture.manager.releaseComplete(fixture.session),ignored -> {
                try {
                    context.assertTrue(fixture.target.getBlockState(first).isAir(),"不能跳過失敗格就宣告清理完成");
                    context.assertTrue(fault.attempts()>=2,"失敗格需真正重試原生write");
                    fixture.assertComplete(); context.complete();
                } finally { fault.close(); }
            });
        });
    }
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m2_pin_capacity", tickLimit = 100000)
    public void trusted_pin_cap_includes_players_and_items_windows(TestContext context) {
        if (!Platform.isWindows()) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("平台略過：Windows 原生managed entity pin cap正向");
            context.complete(); return;
        }
        new PinCapacityCase(context).start();
    }
    /** 僅容量案例，重用既有自有資源收尾；業務等待仍是原10秒／90000 tick界線。 */
    private static final class PinCapacityCase {
        private final TestContext context;
        private final TrustedSpaceRun run;
        private final CorridorPageManager manager;
        private TrustedSpace fixture;
        private CorridorPageManager.PreparedMappings permitted;
        private CorridorPageManager.RetiredMappings retired;
        private boolean overflow,done;
        private PinCapacityCase(TestContext context) {
            this.context=context;run=new TrustedSpaceRun(context,"pin-capacity");
            manager=CorridorPageManager.forServer(context.getWorld().getServer());
        }
        private void start() {
            // admission與prepare共用原10秒期限，不清他案，也不額外延長等待。
            long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
            await(1,() -> capacitySpaces(manager).isEmpty(),tick -> {
                context.assertTrue(capacitySpaces(manager).isEmpty(),"容量case admission全Space空集合");
                org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("M2_CAPACITY_ADMISSION liveSpaces=0 protectedSlots={}",
                        ((Map<?,?>)M4CandidateTestAccess.get(manager,"protectedLeases")).size());
                fixture=new TrustedSpace(context,Direction.NORTH,1,SessionSemantics.LEGACY_FORWARD_CONSUMED,true,run);
                run.ownHandle(this::retirePermitted);
                fixture.prepare();
                await(tick+1,() -> manager.ready(fixture.prepared),this::exercise,deadline);
            },deadline);
        }
        private void exclusive() {
            context.assertTrue(fixture!=null && capacitySpaces(manager).keySet().equals(Set.of(fixture.session)),
                    "容量overflow窗口不得存在其他live/pending/provisional/retiring Space");
        }
        private void await(int tick,java.util.function.BooleanSupplier condition,java.util.function.IntConsumer ready) {
            await(tick,condition,ready,System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(10));
        }
        private void await(int tick,java.util.function.BooleanSupplier condition,java.util.function.IntConsumer ready,long deadline) {
            run.guarded(() -> context.runAtTick(tick,() -> run.guarded(() -> {
                if(overflow)exclusive();
                if(condition.getAsBoolean())ready.accept(tick);
                else {context.assertTrue(tick<90000 && System.nanoTime()<deadline,"pin-cap原有限等待逾時");await(tick+1,condition,ready,deadline);}
            })));
        }
        private void retirePermitted() {
            if(permitted!=null) {retired=manager.cancelPrepared(permitted);permitted=null;}
            if(retired!=null) {manager.retire(retired);retired=null;}
        }
        private void spawn(double z) {
            exclusive();
            var item=itemAt(fixture.target,manager.toPhysical(fixture.session,3.5,1,z),1);
            run.ownEntity(item,fixture.initial.participants().getFirst().sourcePosition().add(10,0,0));
            context.assertTrue(run.spawn(item),"建立精確managed pins並登記每個有價物品");
        }
        private void exercise(int tick) {
            exclusive();fixture.commit();exclusive();
            for(int i=0;i<255;i++)spawn(10.5+2*i);
            permitted=manager.prepareRemap(fixture.session,1,Set.of(0L));
            context.assertTrue(permitted!=null,"255 items加1玩家的256 pins仍可準備");
            retirePermitted();exclusive();
            spawn(520.5);overflow=true;
            monitor(tick+1);
            run.guarded(() -> context.runAtTick(tick+2,() -> run.guarded(() -> {
                exclusive();
                context.assertEquals(SessionState.RETURNING,fixture.state.flushedRecords().get(fixture.session).state(),
                        "即使occupied頁不變，下一tick也必須偵測超出256並安全返還");
                context.assertEquals(1L,manager.currentMappings(fixture.session).epoch(),"超量不發布新映射");
                for(var entity:run.entities.values())entity.returnOwned();
                exclusive();overflow=false;
                fixture.returnTrusted();
                await(tick+3,() -> manager.releaseComplete(fixture.session),ignored -> {
                    fixture.assertComplete();capacityReleased(context,manager,fixture.session,"pin-capacity");
                    done=true;context.complete();
                });
            })));
        }
        private void monitor(int tick) {
            run.guarded(() -> context.runAtTick(tick,() -> {
                if(done || !overflow || run.cleanupStarted || run.terminal)return;
                run.guarded(() -> {exclusive();monitor(tick+1);});
            }));
        }
    }

    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m2_far_mapping", tickLimit = 100000)
    public void trusted_far_components_retain_unaffected_instance_windows(TestContext context) {
        if (!Platform.isWindows()) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("平台略過：Windows 原生遠分量mapping正向");
            context.complete(); return;
        }
        var fixture=new TrustedSpace(context,Direction.NORTH,2); fixture.prepare();
        when(context,1,() -> fixture.manager.ready(fixture.prepared),tick -> {
            fixture.commit();
            var original=fixture.manager.currentMappings(fixture.session).instances().getFirst();
            var far=fixture.manager.prepareRemap(fixture.session,1,Set.of(0L,1_000_000L));
            context.assertEquals(2,far.target().instances().size(),"遠頁不生成中間gap");
            when(context,tick+1,() -> fixture.manager.ready(far),farTick -> {
                fixture.manager.retire(fixture.manager.commitRemap(fixture.manager.beginRemap(far,Map.of())));
                var current=fixture.manager.currentMappings(fixture.session);
                context.assertEquals(original.ref(),current.instances().getFirst().ref(),"未受影響分量保留epoch/lease");
                var distant=current.instances().getLast();
                var nearPlayer=fixture.players.get(0).player(); var farPlayer=fixture.players.get(1).player();
                move(fixture.target,nearPlayer,new CorridorPageManager.PhysicalPose(fixture.manager.toPhysical(fixture.session,3.5,1,96.5),Vec3d.ZERO,0,0));
                move(fixture.target,farPlayer,new CorridorPageManager.PhysicalPose(fixture.manager.toPhysical(fixture.session,3.5,1,96_000_003.5),Vec3d.ZERO,0,0));
                var farBefore=farPlayer.getPos();
                context.assertTrue(nearPlayer.getPos().distanceTo(farBefore)<2048,"物理配置不使用9600萬格歷史距離");
                var next=fixture.manager.prepareRemap(fixture.session,2,Set.of(1L,1_000_000L));
                when(context,farTick+1,() -> fixture.manager.ready(next),nextTick -> {
                    var batch=fixture.manager.beginRemap(next,Map.of(nearPlayer.getUuid(),original.ref()));
                    context.assertEquals(1,batch.moves().size(),"只搬移受影響分量，遠玩家保持原owner");
                    move(fixture.target,nearPlayer,batch.moves().getFirst().after());
                    fixture.manager.retire(fixture.manager.commitRemap(batch));
                    context.assertEquals(distant.ref(),fixture.manager.currentMappings(fixture.session).instances().getLast().ref(),"遠分量epoch/lease維持原值");
                    context.assertEquals(farBefore,farPlayer.getPos(),"遠玩家真實位置沒有被整session視窗帶走");
                    fixture.returnTrusted();
                    when(context,nextTick+1,() -> fixture.manager.releaseComplete(fixture.session),ignored -> { fixture.assertComplete(); context.complete(); });
                });
            });
        });
    }
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m2_final_flush", tickLimit = 100000)
    public void trusted_last_lease_requires_checked_remove_windows(TestContext context) {
        if (!Platform.isWindows()) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("平台略過：Windows 原生 journal rename拒絕與最後lease重試");
            context.complete(); return;
        }
        withTrustedSpace(context,"last",Direction.NORTH,1,SessionSemantics.LEGACY_FORWARD_CONSUMED,fixture -> {
        var diag=new FinalFlushDiag(context,fixture);
        diag.emit("ENTRY",null,null);
        fixture.prepare();
        context.assertTrue(!fixture.manager.releaseComplete(UUID.randomUUID()),"未知 SID 不可冒充已完成");
        fixture.run.await(1,"INITIAL_READY",() -> fixture.manager.ready(fixture.prepared),tick -> {
            fixture.commit(); fixture.returnTrusted();
            diag.emit("AFTER_RETURN",null,null);
            var returned=fixture.state.flushedRecords().get(fixture.session);
            fixture.run.rememberRemoved(returned);
            boolean removed=fixture.state.remove(fixture.session);
            diag.emit("AFTER_REMOVE",removed,null);
            fixture.run.schedule(tick+2,"DIRTY_REMOVE_ASSERT",() -> {
                diag.emit("BEFORE_ASSERT",null,returned!=null);
                context.assertTrue(!fixture.manager.releaseComplete(fixture.session),"只有 in-memory remove 不可當作返還完成");
                context.assertTrue(fixture.state.flushedRecords().containsKey(fixture.session),"未flush必須保留 durable evidence");
                fixture.run.restoreCaseCurrent(returned);
                var path=context.getWorld().getServer().getSavePath(net.minecraft.util.WorldSavePath.ROOT)
                        .resolve("data").resolve(SessionRecoveryState.STATE_ID+".dat").toAbsolutePath().normalize();
                var kernel=com.sun.jna.platform.win32.Kernel32.INSTANCE;
                var held=kernel.CreateFile(path.toString(),0x80000000,3,null,3,0,null);
                context.assertTrue(held!=null && !com.sun.jna.platform.win32.WinBase.INVALID_HANDLE_VALUE.equals(held),"取得own journal既有檔案的無DELETE分享HANDLE");
                fixture.run.ownHandle(() -> context.assertTrue(kernel.CloseHandle(held),"測試HANDLE必須對稱關閉"));
                fixture.run.await(tick+3,"JOURNAL_DIRTY",fixture.state::isDirty,failedTick -> {
                    try {
                        context.assertTrue(!fixture.manager.releaseComplete(fixture.session),"原生atomic rename拒絕不得完成退休");
                        context.assertTrue(fixture.state.flushedRecords().containsKey(fixture.session),"失敗仍保留上一份 durable record");
                        context.assertTrue(!dev.quantumchamber.chamber.ChamberProtectionService.get().mayMutate(fixture.target,
                                fixture.manager.entrance(fixture.session).controllerPos()),"final flush失敗不得解除slot guard");
                    } catch(RuntimeException | Error failure) {fixture.run.remember(failure);throw failure;} finally {
                        fixture.run.closeHandle();
                    }
                    fixture.run.await(failedTick+1,"RETURN_RELEASE",() -> fixture.manager.releaseComplete(fixture.session),ignored -> {
                        context.assertTrue(!fixture.state.flushedRecords().containsKey(fixture.session),"重試成功後才移除 durable SID");
                        fixture.assertComplete(); context.complete();
                    });
                });
            });
        });
        });
    }
    /** Windows 首錯的唯讀現場標記；失敗不參與原 GameTest 判決。 */
    private static final class FinalFlushDiag {
        private final TestContext context;
        private final TrustedSpace fixture;
        private final UUID sid;
        private final long started=System.nanoTime();
        private net.minecraft.server.MinecraftServer entryServer;

        private FinalFlushDiag(TestContext context,TrustedSpace fixture) {
            this.context=context;
            this.fixture=fixture;
            this.sid=fixture.session;
        }

        private void emit(String phase,Boolean removed,Boolean returnedPresent) {
            try {
                var server=context.getWorld().getServer();
                if(entryServer==null && "ENTRY".equals(phase))entryServer=server;
                if(server==null || server!=entryServer || !entryServer.isOnThread()) {
                    unavailable(phase,"OWNER_OR_THREAD");
                    return;
                }
                var current=fixture.state.records().get(sid);
                var flushed=fixture.state.flushedRecords().get(sid);
                String line="T12_FINAL_FLUSH_DIAG v1 phase="+phase+" sid="+sid
                        +" sameServer=true onThread=true"
                        +" serverTick="+server.getTicks()
                        +" elapsedMs="+Math.max(0L,(System.nanoTime()-started)/1_000_000L)
                        +" current="+(current!=null)+" flushed="+(flushed!=null)
                        +" dirty="+fixture.state.isDirty()
                        +" releaseComplete="+fixture.manager.releaseComplete(sid)
                        +" flushedState="+(flushed==null ? "ABSENT" : flushed.state())
                        +" flushedLeases="+(flushed==null ? "ABSENT" : flushed.spaceLeases().size())
                        +(removed==null ? "" : " removed="+removed)
                        +(returnedPresent==null ? "" : " returnedPresent="+returnedPresent);
                if(line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>512) {
                    unavailable(phase,"OVER_LIMIT");
                    return;
                }
                org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info(line);
            } catch (RuntimeException | Error failure) {
                unavailable(phase,"EXCEPTION");
            }
        }

        private void unavailable(String phase,String reason) {
            try {
                org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info(
                        "T12_FINAL_FLUSH_DIAG v1 phase={} sid={} DIAG_UNAVAILABLE reason={}",phase,sid,reason);
            } catch (RuntimeException | Error ignored) {
                // 診斷 logger 故障也不得遮蔽原測項的 Throwable。
            }
        }
    }
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m2_returning_before_build", tickLimit = 100000)
    public void trusted_returning_before_geometry_never_builds(TestContext context) {
        var fixture=new TrustedSpace(context,Direction.NORTH,1); fixture.prepare();
        var initial=fixture.initial;
        fixture.state.put(initial.withProgress(initial.participants(),initial.spaceLeases(),SessionState.RETURNING,true));
        fixture.state.flush(context.getWorld().getServer());
        var bounds=fixture.prepared.target().instances().getFirst().bounds();
        when(context,1,() -> nativeLeaseReady(fixture.target,bounds),tick -> {
            // 單一隔離 batch 的 1440×7×7 建造最多 18 個4096寫入tick；等待20 tick觀察禁止寫入。
            context.runAtTick(tick+20,() -> {
                context.assertTrue(fixture.target.getBlockState(new BlockPos(bounds.getMinX(),bounds.getMinY(),bounds.getMinZ())).isAir(),
                        "durable RETURNING 後，即使 chunk ready 也必須零 geometry");
                context.assertTrue(!fixture.manager.ready(fixture.prepared),"RETURNING 不可回報可提交 ready");
                fixture.finishUnentered();
                when(context,tick+21,() -> fixture.manager.releaseComplete(fixture.session),ignored -> { fixture.assertComplete(); context.complete(); });
            });
        });
    }

    private static boolean nativeLeaseReady(net.minecraft.server.world.ServerWorld world,BlockBox bounds) {
        for(int x=bounds.getMinX()>>4;x<=bounds.getMaxX()>>4;x++) for(int z=bounds.getMinZ()>>4;z<=bounds.getMaxZ()>>4;z++) {
            var chunk=new net.minecraft.util.math.ChunkPos(x,z);
            if (world.getChunkManager().getWorldChunk(x,z)==null || !world.isChunkLoaded(chunk.toLong()) || !world.shouldTick(chunk)) return false;
        }
        return true;
    }
    @GameTest(templateName = "quantumchamber:m1_empty", batchId="m2_task4_isolated_incomplete", tickLimit = 100000)
    public void trusted_incomplete_cohort_after_false_never_publishes_windows(TestContext context) {
        if (!Platform.isWindows()) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("平台略過：Windows durable false 後 cohort 拒絕");
            context.complete(); return;
        }
        var fixture=new TrustedSpace(context,Direction.NORTH,2); fixture.prepare();
        when(context,1,() -> fixture.manager.ready(fixture.prepared),tick -> {
            fixture.stageEntry();
            assertRejected(context,() -> fixture.manager.commitInitial(fixture.session,Set.of(fixture.players.getFirst().player().getUuid())),
                    "caller 少列 cohort 不得發布");
            context.assertEquals(0L,fixture.manager.currentMappings(fixture.session).epoch(),"全群不符保持 epoch0");
            var record=fixture.state.flushedRecords().get(fixture.session);
            context.assertEquals(SessionState.RETURNING,record.state(),"false 已提交後，發布核對失敗必須轉安全返還");
            context.assertTrue(!record.restoreEntryEffectOnReturn(),"不可倒退已 durable 的效果決策");
            fixture.returnTrusted();
            when(context,tick+1,() -> fixture.manager.releaseComplete(fixture.session),ignored -> { fixture.assertComplete(); context.complete(); });
        });
    }
    @GameTest(templateName = "quantumchamber:m1_empty", batchId="m2_task4_isolated_publish", tickLimit = 100000)
    public void trusted_publish_checkpoint_failure_preserves_false_windows(TestContext context) {
        if (!Platform.isWindows()) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("平台略過：Windows 發布前 checkpoint 拒絕；未執行原生正向保存");
            context.complete(); return;
        }
        var fixture=new TrustedSpace(context,Direction.SOUTH,1); fixture.prepare();
        when(context,1,() -> fixture.manager.ready(fixture.prepared),tick -> {
            var cohort=fixture.stageEntry();
            var player=fixture.players.getFirst().player();
            var healthy=player.writeNbt(new NbtCompound()); var broken=healthy.copy();
            broken.put(PlayerRecoveryCheckpoint.NBT_KEY,NbtInt.of(17)); player.readNbt(broken);
            assertRejected(context,() -> fixture.manager.commitInitial(fixture.session,cohort),"壞 marker 必須阻擋發布前保存");
            context.assertEquals(0L,fixture.manager.currentMappings(fixture.session).epoch(),"拒絕不發布 initial");
            var record=fixture.state.flushedRecords().get(fixture.session);
            context.assertEquals(SessionState.RETURNING,record.state(),"發布後驗證失敗交安全返還");
            context.assertTrue(!record.restoreEntryEffectOnReturn(),"已 durable false 不可倒退 true 補發");
            var frame=fixture.manager.entrance(fixture.session);
            context.assertTrue(fixture.target.getBlockState(CorridorGeometry.block(frame,3,3,6)).isOf(dev.quantumchamber.registry.ModBlocks.ADAPTIVE_ALLOY),
                    "失敗不能開 replica 後孔");
            context.assertTrue(!player.hasStatusEffect(ModEffects.QUANTUM_STATE),"失敗不能猜測補發效果");
            // 只撤回本測試自行注入的壞 marker；正式 setter 仍禁止覆蓋未知 NBT。
            player.readNbt(healthy); fixture.returnTrusted();
            when(context,tick+1,() -> fixture.manager.releaseComplete(fixture.session),ignored -> { fixture.assertComplete(); context.complete(); });
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty", batchId="m2_task4_isolated_value", tickLimit = 100000)
    public void trusted_retirement_preserves_live_valuable_item_windows(TestContext context) {
        if (!Platform.isWindows()) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("平台略過：Windows 原生入場後 item pin 退休正向");
            context.complete(); return;
        }
        var fixture=new TrustedSpace(context,Direction.WEST,1); fixture.prepare();
        var item=new net.minecraft.entity.ItemEntity[1];
        when(context,1,() -> fixture.manager.ready(fixture.prepared),tick -> {
            fixture.commit();
            var position=fixture.manager.toPhysical(fixture.session,3.5,1,20.5);
            item[0]=new net.minecraft.entity.ItemEntity(fixture.target,position.x,position.y,position.z,
                    new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND,24));
            item[0].setNoGravity(true); item[0].setPickupDelay(32767);
            context.assertTrue(fixture.target.spawnEntity(item[0]),"建立真有價物品 pin");
            fixture.returnTrusted();
            // 至少跨過一次 PageManager END_SERVER_TICK，驗證 pin 阻擋真清理嘗試。
            context.runAtTick(tick+2,() -> {
            context.assertTrue(!fixture.manager.releaseComplete(fixture.session),"有價物品仍在時不能退休");
            context.assertTrue(!item[0].isRemoved() && item[0].getStack().getCount()==24,"不能刪除 pin 或有價內容");
            var original=fixture.initial.participants().getFirst();
            var moved=item[0].teleportTo(new net.minecraft.world.TeleportTarget(context.getWorld(),original.sourcePosition().add(10,0,0),
                    Vec3d.ZERO,0,0,net.minecraft.world.TeleportTarget.NO_OP));
            context.assertTrue(moved instanceof net.minecraft.entity.ItemEntity && ((net.minecraft.entity.ItemEntity)moved).getStack().getCount()==24,
                    "trusted orchestration 先把原物品完整搬出，再允許清理");
                when(context,tick+3,() -> fixture.manager.releaseComplete(fixture.session),ignored -> { fixture.assertComplete(); context.complete(); });
            });
        });
    }
    @GameTest(templateName = "quantumchamber:m1_empty", batchId="m2_task4_isolated_remap", tickLimit = 100000)
    public void trusted_native_initial_and_whole_cohort_remap_windows(TestContext context) {
        if (!Platform.isWindows()) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("平台略過：Windows 原生 initial/remap 正向；此處不代表 checkpoint 通過");
            context.complete(); return;
        }
        withTrustedSpace(context,"initial",Direction.EAST,2,SessionSemantics.LEGACY_FORWARD_CONSUMED,fixture -> {
        fixture.prepare();
        var remap=new CorridorPageManager.PreparedMappings[1];
        var old=new CorridorPageManager.MappingSet[1];
        var extras=new net.minecraft.entity.Entity[2];
        fixture.run.await(1,"INITIAL_READY",() -> fixture.manager.ready(fixture.prepared),tick -> {
            context.assertTrue(fixture.manager.ready(fixture.prepared),"typed initial 已準備");
            var pose=fixture.manager.toPhysical(fixture.prepared.target().instances().getFirst().ref(),
                    new CorridorPageManager.LogicalPose(3.5,1,3.5,Vec3d.ZERO,90,15));
            context.assertTrue(pose!=null,"prepared mapping 必須提供有限 typed physical pose");
            fixture.commit();
            context.assertEquals(1L,fixture.manager.currentMappings(fixture.session).epoch(),"全員 checkpoint 後才發布 epoch1");
            old[0]=fixture.manager.currentMappings(fixture.session);
            var frame=fixture.manager.entrance(fixture.session);
            var controller=(dev.quantumchamber.chamber.ChamberControllerBlockEntity)fixture.target.getBlockEntity(frame.controllerPos());
            controller.setChamberUuid(UUID.randomUUID());
            context.assertEquals(net.minecraft.util.ActionResult.FAIL,useEntrance(fixture,frame),"已知入口錯UUID必須handled拒絕");
            controller.setChamberUuid(fixture.initial.chamberUuid());
            fixture.players.getFirst().player().setSneaking(true);
            context.assertEquals(net.minecraft.util.ActionResult.FAIL,useEntrance(fixture,frame),"projection不提供停用/拆除權");
            fixture.players.getFirst().player().setSneaking(false);
            context.assertEquals(net.minecraft.util.ActionResult.SUCCESS,useEntrance(fixture,frame),"普通Controller右鍵必須整面交易");
            context.assertTrue(fixture.target.getBlockState(CorridorGeometry.block(frame,3,3,0))
                    .get(dev.quantumchamber.chamber.QuantumBulkheadBlock.OPEN),"前門 OPEN 只在成功後發布");
            var sourceFrame=new dev.quantumchamber.chamber.ChamberFrame(fixture.initial.origin().controllerPos(),fixture.initial.origin().facing());
            for(var door : dev.quantumchamber.chamber.ChamberGeometry.bulkheadPositions(sourceFrame)) {
                context.assertTrue(!context.getWorld().getBlockState(door).get(dev.quantumchamber.chamber.QuantumBulkheadBlock.OPEN),"replica操作不改來源前門");
            }
            for(int i=0;i<2;i++) fixture.run.moveToTarget(fixture.players.get(i).player(),new CorridorPageManager.PhysicalPose(
                    fixture.manager.toPhysical(fixture.session,3.5,1,95.5+i),Vec3d.ZERO,0,0));
            extras[0]=itemAt(fixture.target,fixture.manager.toPhysical(fixture.session,2.5,1,94.5),4);
            fixture.run.ownEntity(extras[0],fixture.initial.participants().getFirst().sourcePosition().add(11,0,0));
            context.assertTrue(fixture.run.spawn(extras[0]),"建立真item remap對象");
            extras[1]=net.minecraft.entity.EntityType.ARROW.create(fixture.target);
            context.assertTrue(extras[1]!=null,"建立原生 projectile");
            var arrowPos=fixture.manager.toPhysical(fixture.session,4.5,1,94.5);
            extras[1].refreshPositionAndAngles(arrowPos.x,arrowPos.y,arrowPos.z,0,0); extras[1].setNoGravity(true); extras[1].setVelocity(Vec3d.ZERO);
            fixture.run.ownEntity(extras[1],fixture.initial.participants().getFirst().sourcePosition().add(12,0,0));
            context.assertTrue(fixture.run.spawn(extras[1]),"建立真projectile remap對象");
            remap[0]=fixture.manager.prepareRemap(fixture.session,1,Set.of(1L));
            context.assertTrue(remap[0]!=null,"remap 必須預留新映射");
            context.assertEquals(old[0],fixture.manager.currentMappings(fixture.session),"準備時保留舊映射");
            context.assertEquals(2,fixture.state.flushedRecords().get(fixture.session).spaceLeases().size(),"geometry 前先保存新舊 union");
            fixture.run.await(tick+1,"REMAP_READY",() -> fixture.manager.ready(remap[0]),remapTick -> {
            context.assertTrue(fixture.manager.ready(remap[0]),"remap 新幾何已完成");
            var source=old[0].instances().getFirst().ref();
            var a=fixture.players.get(0).player(); var b=fixture.players.get(1).player();
            assertRejected(context,() -> fixture.manager.beginRemap(remap[0],Map.of(a.getUuid(),source)),"少列 live cohort 必須拒絕");
            assertRejected(context,() -> fixture.manager.ready(new CorridorPageManager.PreparedMappings(remap[0].token(),fixture.session,
                    remap[0].baseEpoch(),remap[0].target())),"複製caller token不能取得held authority");
            var batch=fixture.manager.beginRemap(remap[0],Map.of(a.getUuid(),source,b.getUuid(),source,extras[0].getUuid(),source,extras[1].getUuid(),source));
            context.assertTrue(batch!=null && batch.moves().size()==4,"begin需擷取players/items/projectiles完整最新live群");
            assertRejected(context,() -> fixture.manager.commitRemap(new CorridorPageManager.RemapBatch(batch.token(),batch.prepared(),batch.moves())),
                    "caller不能複製batch token冒充authority");
            var first=batch.moves().getFirst();
            fixture.run.moveToTarget(fixture.target.getEntity(first.entityUuid()),first.after());
            assertRejected(context,() -> fixture.manager.commitRemap(batch),"部分移動不得發布");
            assertRejected(context,() -> fixture.manager.cancelPrepared(remap[0]),"部分移動不可釋放 target owner");
            for (var operation : batch.moves()) fixture.run.moveToTarget(fixture.target.getEntity(operation.entityUuid()),operation.after());
            var newPin=itemAt(fixture.target,batch.moves().getFirst().before().position(),1);
            fixture.run.ownEntity(newPin,fixture.initial.participants().getFirst().sourcePosition().add(10,0,0));
            context.assertTrue(fixture.run.spawn(newPin),"begin之後新增真pin");
            assertRejected(context,() -> fixture.manager.commitRemap(batch),"begin之後的新pin不得被略過");
            var movedPin=newPin.teleportTo(new net.minecraft.world.TeleportTarget(context.getWorld(),fixture.initial.participants().getFirst().sourcePosition().add(10,0,0),
                    Vec3d.ZERO,0,0,net.minecraft.world.TeleportTarget.NO_OP));
            fixture.run.recordReturn(newPin.getUuid(),movedPin);
            var retired=fixture.manager.commitRemap(batch);
            context.assertEquals(2L,fixture.manager.currentMappings(fixture.session).epoch(),"真全群搬移後發布 epoch2");
            context.assertEquals(1.0,a.getPos().distanceTo(b.getPos()),"95.5/96.5跨頁近玩家仍保持距離1");
            fixture.manager.retire(retired);
            var remappedFrame=fixture.manager.entrance(fixture.session);
            context.assertTrue(fixture.target.getBlockState(CorridorGeometry.block(remappedFrame,3,3,0))
                    .get(dev.quantumchamber.chamber.QuantumBulkheadBlock.OPEN),"重建保留入口前門 OPEN 狀態");
            for(int i=0;i<extras.length;i++) {
                var entity=fixture.target.getEntity(extras[i].getUuid());
                var moved=entity.teleportTo(new net.minecraft.world.TeleportTarget(context.getWorld(),fixture.initial.participants().getFirst().sourcePosition().add(11+i,0,0),
                        Vec3d.ZERO,0,0,net.minecraft.world.TeleportTarget.NO_OP));
                context.assertTrue(moved!=null && moved.getUuid().equals(extras[i].getUuid()),"回收前保留item/projectile UUID並安全移出");
                if (moved instanceof net.minecraft.entity.ItemEntity item) context.assertEquals(4,item.getStack().getCount(),"remap不刪有價物品");
                fixture.run.recordReturn(extras[i].getUuid(),moved);
            }
            fixture.returnTrusted();
                fixture.run.await(remapTick+1,"RETURN_RELEASE",() -> fixture.manager.releaseComplete(fixture.session),ignored -> { fixture.assertComplete(); context.complete(); });
            });
        });
        });
    }

    private static void move(net.minecraft.server.world.ServerWorld world,net.minecraft.entity.Entity entity,CorridorPageManager.PhysicalPose pose) {
        entity.teleportTo(new net.minecraft.world.TeleportTarget(world,pose.position(),pose.velocity(),pose.yaw(),pose.pitch(),
                net.minecraft.world.TeleportTarget.NO_OP));
    }
    private static net.minecraft.util.ActionResult useEntrance(TrustedSpace fixture,dev.quantumchamber.chamber.ChamberFrame frame) {
        return fixture.target.getBlockState(frame.controllerPos()).onUse(fixture.target,fixture.players.getFirst().player(),
                new net.minecraft.util.hit.BlockHitResult(Vec3d.ofCenter(frame.controllerPos()),frame.outwardFacing(),frame.controllerPos(),false));
    }
    private static net.minecraft.entity.ItemEntity itemAt(net.minecraft.server.world.ServerWorld world,Vec3d position,int count) {
        var item=new net.minecraft.entity.ItemEntity(world,position.x,position.y,position.z,new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND,count));
        item.setNoGravity(true); item.setVelocity(Vec3d.ZERO); item.setNeverDespawn(); item.setPickupDelayInfinite(); return item;
    }
    private static void when(TestContext context,int tick,java.util.function.BooleanSupplier condition,java.util.function.IntConsumer ready,CohortWaitTrace trace) {
        trace.begin();
        cohortWhenUntil(context,tick,condition,ready,trace);
    }
    private static void cohortWhenUntil(TestContext context,int tick,java.util.function.BooleanSupplier condition,
            java.util.function.IntConsumer ready,CohortWaitTrace trace) {
        context.runAtTick(tick,() -> {
            try {
                if(condition.getAsBoolean()) { trace.ready(tick); ready.accept(tick); }
                else {
                    if(tick>=90000 || System.nanoTime()>=trace.deadlineNanos)
                        context.assertTrue(false,"有限等待逾時："+trace.snapshot(tick));
                    cohortWhenUntil(context,tick+1,condition,ready,trace);
                }
            } catch(RuntimeException failure) {
                try { trace.failed(tick,failure); }
                catch(RuntimeException diagnosticFailure) { failure.addSuppressed(diagnosticFailure); }
                trace.fixture.failCohortAfterCleanup(tick,failure,trace);
            } catch(Error failure) {
                trace.failed(tick,failure);
                throw failure;
            }
        });
    }
    /** 預設有限等待：牆鐘 60 秒，與 M4 的 {@code when} 及 cohort 等待一致；CI 最慢的通過單段約 9.6 秒（8-H，2026-11-11）。 */
    private static void when(TestContext context,int tick,java.util.function.BooleanSupplier condition,java.util.function.IntConsumer ready) {
        whenUntil(context,tick,condition,ready,System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(60));
    }
    /** 同上；逾時、斷言失敗或例外時先釋放本測試安裝的 hook。 */
    private static void when(TestContext context,int tick,java.util.function.BooleanSupplier condition,java.util.function.IntConsumer ready,TestHooks hooks) {
        whenUntil(context,tick,condition,ready,System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(60),hooks);
    }
    private static void whenUntil(TestContext context,int tick,java.util.function.BooleanSupplier condition,java.util.function.IntConsumer ready,long deadline) {
        whenUntil(context,tick,condition,ready,deadline,null);
    }
    /**
     * 有限等待。hooks 不為 null 時，condition／ready 丟出（含斷言失敗）或逾時都先釋放本測試安裝的 hook 再讓測試失敗，
     * 避免 log capture、平台／teleport fault 或 corridor observer 殘留到同一 server 的後續 batch 而連鎖失敗。
     */
    private static void whenUntil(TestContext context,int tick,java.util.function.BooleanSupplier condition,java.util.function.IntConsumer ready,long deadline,
            TestHooks hooks) {
        context.runAtTick(tick,() -> {
            try {
                if (condition.getAsBoolean()) ready.accept(tick);
                else {
                    if (tick>=90000 || System.nanoTime()>=deadline) {
                        var world=context.getWorld().getServer().getWorld(dev.quantumchamber.superposition.SuperpositionWorld.KEY);
                        var sample=new net.minecraft.util.math.ChunkPos(62,125);
                        RuntimeException timeout;
                        try {
                            context.assertTrue(false,"有限等待逾時：FULL="+(world.getChunkManager().getWorldChunk(62,125)!=null)
                                    +" loaded="+world.isChunkLoaded(sample.toLong())+" ticking="+world.shouldTick(sample)
                                    +" tickingFuture="+world.getChunkManager().isTickingFutureReady(sample.toLong())
                                    +" chunkDebug="+world.getChunkManager().getChunkLoadingDebugInfo(sample)
                                    +" worldTime="+world.getTime()+" serverTicks="+world.getServer().getTicks()+" own="+waitingLeaseEvidence(context));
                            throw new IllegalStateException("有限等待逾時斷言沒有丟出");
                        } catch (RuntimeException failure) { timeout=failure; }
                        // 只有逾時且沒有 hooks 時，本艙 NativeEntry 才走正式失敗收尾；決定收尾就不再排下一輪等待。
                        if (hooks!=null) throw timeout;
                        NativeEntry.failAfterTimeoutCleanup(context,tick,timeout);
                        return;
                    }
                    whenUntil(context,tick+1,condition,ready,deadline,hooks);
                }
            } catch (RuntimeException | Error failure) {
                if(hooks==null)throw failure;
                var primary=hooks.primary(failure);hooks.releaseAfter(primary);
                if(primary instanceof RuntimeException runtime)throw runtime;throw (Error)primary;
            }
        });
    }
    /**
     * 測試專用 hook（log capture、平台／teleport fault、corridor observer、checkpoint probe）的收尾清單：
     * 依安裝相反順序釋放，每個動作各自執行、任一失敗（RuntimeException 或 Error，含斷言失敗）不跳過其餘；
     * 最後重丟第一個失敗，其餘附為 suppressed。重複釋放無作用，正常收尾與失敗路徑可共用。
     */
    static final class TestHooks {
        private final java.util.ArrayDeque<Runnable> releases=new java.util.ArrayDeque<>();
        private boolean released;
        private Throwable preferred;
        void prefer(Throwable original) {
            if(!(original instanceof RuntimeException) && !(original instanceof Error))throw new IllegalArgumentException("preferred必須是RuntimeException或Error");
            if(released || preferred!=null && preferred!=original)throw new IllegalStateException("preferred只允許同一原錯");
            preferred=original;
        }
        Throwable preferred() {return preferred;}
        Throwable primary(Throwable failure) {
            java.util.Objects.requireNonNull(failure);
            if(preferred==null || preferred==failure)return failure;
            for(var prior:preferred.getSuppressed())if(prior==failure)return preferred;
            preferred.addSuppressed(failure);return preferred;
        }
        void add(Runnable release) {
            if(released) throw new IllegalStateException("測試 hook 已釋放，不可再登記");
            releases.push(release);
        }
        void release() {
            if(released) return;
            released=true;
            Throwable failure=null;
            while(!releases.isEmpty()) {
                try { releases.pop().run(); }
                catch(RuntimeException | Error exception) { if(failure==null) failure=exception; else if(failure!=exception)failure.addSuppressed(exception); }
            }
            if(failure instanceof RuntimeException exception) throw exception;
            if(failure instanceof Error error) throw error;
        }
        /** 失敗路徑：先釋放 hook；釋放本身的例外或 Error 附在原失敗上，不遮蔽原因。 */
        void releaseAfter(Throwable failure) {
            try { release(); } catch(RuntimeException | Error cleanup) { if(failure!=cleanup)failure.addSuppressed(cleanup); }
        }
    }
    private static String waitingLeaseEvidence(TestContext context) {
        var server=context.getWorld().getServer(); var journal=SessionRecoveryState.get(server);
        var world=server.getWorld(dev.quantumchamber.superposition.SuperpositionWorld.KEY);
        var base=context.getAbsolutePos(BlockPos.ORIGIN); var details=new java.util.ArrayList<String>();
        for(var record : journal.flushedRecords().values()) {
            var offset=record.origin().controllerPos().subtract(base);
            if(offset.getX()<0 || offset.getX()>20 || offset.getZ()<0 || offset.getZ()>20) continue;
            var staged=journal.records().get(record.sessionUuid());
            String state="sid="+record.sessionUuid()+" flushed="+record.state()+" current="+(staged==null ? "absent" : staged.state());
            for(var lease : record.spaceLeases()) {
                var box=lease.bounds(); int total=0,full=0,loaded=0,ticking=0;
                for(int x=box.getMinX()>>4;x<=box.getMaxX()>>4;x++) for(int z=box.getMinZ()>>4;z<=box.getMaxZ()>>4;z++) {
                    total++; var chunk=new net.minecraft.util.math.ChunkPos(x,z);
                    if(world.getChunkManager().getWorldChunk(x,z)!=null) full++;
                    if(world.isChunkLoaded(chunk.toLong())) loaded++;
                    if(world.shouldTick(chunk)) ticking++;
                }
                state+=" slot="+lease.slotId()+" chunks="+total+" FULL="+full+" loaded="+loaded+" ticking="+ticking;
            }
            details.add(state);
        }
        return details.toString();
    }

    /** 僅七個具名 TrustedSpace 案例啟用；其他 fixture 與所有舊等待介面不變。 */
    private static void withTrustedSpace(TestContext context,String name,Direction facing,int count,
            SessionSemantics semantics,java.util.function.Consumer<TrustedSpace> body) {
        var run=new TrustedSpaceRun(context,name);
        run.guarded(() -> body.accept(new TrustedSpace(context,facing,count,semantics,true,run)));
    }
    private static final class TrustedSpaceRun {
        private final TestContext context;
        private final String name;
        private TrustedSpace fixture;
        private CorridorPageManager.PreparedMappings reservation;
        private SessionRecoveryRecord initial,returning,removedByCase,restoreFlushPending,observedAuthority;
        private final Set<UUID> checkpoints=new java.util.HashSet<>(),closeAttempts=new java.util.HashSet<>();
        private final Map<UUID,TrustedEntity> entities=new java.util.LinkedHashMap<>();
        private Throwable primary;
        private boolean connectionConstructing,reservationAttempted,cleanupStarted,terminal,stopRequested,releaseAccepted,releaseInFlight;
        private boolean backendWitnessed,ackAttempted,acknowledged,closeFailed,handleAttempted;
        private Runnable handleClose;
        private int releaseAttempts,cleanupDeadlineTick;
        private long cleanupDeadlineNanos;
        private String phase="CONSTRUCT";
        private TrustedSpaceRun(TestContext context,String name) {this.context=context;this.name=name;}
        private int tick() {return Math.toIntExact(context.getTick());}
        private void remember(Throwable failure) {
            if(primary==null)primary=failure;
            else if(primary!=failure) {
                for(var prior:primary.getSuppressed())if(prior==failure)return;
                primary.addSuppressed(failure);
            }
        }
        private void rethrow() {if(primary instanceof RuntimeException failure)throw failure;throw (Error)primary;}
        private void guarded(Runnable action) {
            if(cleanupStarted || terminal)return;
            try {action.run();}
            catch(RuntimeException | Error failure) {fail(failure);}
        }
        private void schedule(int tick,String nextPhase,Runnable action) {
            guarded(() -> {
                context.assertTrue(tick<99900,"TRUSTED_SCHEDULE_BUDGET");
                context.runAtTick(tick,() -> guarded(() -> {phase=nextPhase;action.run();}));
            });
        }
        private void await(int tick,String nextPhase,java.util.function.BooleanSupplier condition,java.util.function.IntConsumer ready) {
            schedule(tick,nextPhase,() -> {
                if(condition.getAsBoolean()) {observeChecked();ready.accept(tick);}
                else {
                    context.assertTrue(tick<90000,"TRUSTED_WAIT_ORIGINAL_READY phase="+phase+" tick="+tick);
                    await(tick+1,nextPhase,condition,ready);
                }
            });
        }
        private void ownEntity(net.minecraft.entity.Entity entity,Vec3d destination) {
            java.util.Objects.requireNonNull(entity);
            if(entities.putIfAbsent(entity.getUuid(),new TrustedEntity(entity,destination))!=null)
                throw new IllegalStateException("重複 entity owner");
        }
        private boolean spawn(net.minecraft.entity.Entity entity) {
            var owned=java.util.Objects.requireNonNull(entities.get(entity.getUuid()));
            owned.invalidateReturnWitness();
            return fixture.target.spawnEntity(entity);
        }
        private void moveToTarget(net.minecraft.entity.Entity entity,CorridorPageManager.PhysicalPose pose) {
            var owned=entities.get(entity.getUuid());
            if(owned!=null)owned.invalidateReturnWitness();
            move(fixture.target,entity,pose);
        }
        private void recordReturn(UUID id,net.minecraft.entity.Entity moved) {
            var owned=entities.get(id);
            requireAuthority(owned!=null,"TRUSTED_ENTITY_OWNER");
            owned.recordReturn(moved);
        }
        private enum EntityOwnership { NEVER_SPAWNED, SPAWNED_UNRETURNED, VERIFIED_RETURNED }
        /** 存證前完整比對原 stack；見證不持有或暴露可變的 Entity／ItemStack。 */
        private record EntityReturnWitness(UUID uuid,net.minecraft.registry.RegistryKey<World> world,
                net.minecraft.util.Identifier type,Vec3d destination,int itemCount) {}
        private final class TrustedEntity {
            private net.minecraft.entity.Entity entity;
            private final UUID uuid;
            private final net.minecraft.entity.EntityType<?> type;
            private final net.minecraft.util.Identifier typeId;
            private final Vec3d destination;
            private final net.minecraft.item.ItemStack stack;
            private EntityOwnership ownership=EntityOwnership.NEVER_SPAWNED;
            private EntityReturnWitness witness;
            private TrustedEntity(net.minecraft.entity.Entity entity,Vec3d destination) {
                this.entity=entity;this.destination=destination;
                uuid=entity.getUuid();type=entity.getType();typeId=net.minecraft.registry.Registries.ENTITY_TYPE.getId(type);
                stack=entity instanceof net.minecraft.entity.ItemEntity item?item.getStack().copy():null;
            }
            private void invalidateReturnWitness() {
                witness=null;ownership=EntityOwnership.SPAWNED_UNRETURNED;
            }
            private boolean stackMatches(net.minecraft.entity.Entity value) {
                return stack==null || value instanceof net.minecraft.entity.ItemEntity item
                        && net.minecraft.item.ItemStack.areItemsAndComponentsEqual(stack,item.getStack())
                        && stack.getCount()==item.getStack().getCount();
            }
            private boolean targetPresent() {
                var live=fixture.target.getEntity(uuid);
                if(live==null || live.isRemoved())return false;
                invalidateReturnWitness();entity=live;return true;
            }
            private void recordReturn(net.minecraft.entity.Entity moved) {
                invalidateReturnWitness();
                requireAuthority(moved!=null && moved.isAlive() && !moved.isRemoved()
                        && moved.getWorld()==context.getWorld() && uuid.equals(moved.getUuid()) && moved.getType()==type
                        && moved.getPos().squaredDistanceTo(destination)<1e-9 && stackMatches(moved),"TRUSTED_ENTITY_RETURN_PROOF");
                requireAuthority(!targetPresent(),"TRUSTED_ENTITY_STILL_TARGET");
                entity=moved;
                witness=new EntityReturnWitness(moved.getUuid(),moved.getWorld().getRegistryKey(),
                        net.minecraft.registry.Registries.ENTITY_TYPE.getId(moved.getType()),moved.getPos(),
                        moved instanceof net.minecraft.entity.ItemEntity item?item.getStack().getCount():-1);
                ownership=EntityOwnership.VERIFIED_RETURNED;
            }
            private boolean cleanupComplete() {
                if(targetPresent())return false;
                if(ownership==EntityOwnership.NEVER_SPAWNED) {
                    // 沒有嘗試過 spawn 才可走未暴露分類；空 lookup 本身不是返還見證。
                    return entity.isAlive() && !entity.isRemoved() && uuid.equals(entity.getUuid()) && entity.getType()==type
                            && stackMatches(entity) && context.getWorld().getEntity(uuid)==null;
                }
                return ownership==EntityOwnership.VERIFIED_RETURNED && witness!=null
                        && witness.uuid().equals(uuid) && witness.world().equals(context.getWorld().getRegistryKey())
                        && witness.type().equals(typeId) && witness.destination().squaredDistanceTo(destination)<1e-9
                        && witness.itemCount()==(stack==null?-1:stack.getCount());
            }
            private void assertCleanupComplete() {
                requireAuthority(cleanupComplete(),"TRUSTED_ENTITY_RETURN_WITNESS uuid="+uuid+" state="+ownership);
            }
            private void returnOwned() {
                if(cleanupComplete())return;
                var live=fixture.target.getEntity(uuid);
                requireAuthority(live!=null && !live.isRemoved() && live.getType()==type,"TRUSTED_ENTITY_UNRETURNED_MISSING uuid="+uuid);
                var moved=live.teleportTo(new net.minecraft.world.TeleportTarget(context.getWorld(),destination,Vec3d.ZERO,0,0,
                        net.minecraft.world.TeleportTarget.NO_OP));
                recordReturn(moved);
            }
        }
        private void ownHandle(Runnable close) {
            context.assertTrue(handleClose==null,"TRUSTED_HANDLE_OWNER");handleClose=close;
        }
        private void closeHandle() {
            if(handleClose==null || handleAttempted)return;
            handleAttempted=true;
            try {handleClose.run();}
            catch(RuntimeException | Error failure) {closeFailed=true;remember(failure);rethrow();}
        }
        private void rememberRemoved(SessionRecoveryRecord record) {removedByCase=record;}
        private void restoreCaseCurrent(SessionRecoveryRecord expected) {
            requireAuthority(expected!=null && expected.equals(removedByCase),"TRUSTED_OWN_REMOVE_CAPTURE");
            restoreOwnedRemove();
        }
        private static final class AuthorityFailure extends IllegalStateException {
            private AuthorityFailure(String message) {super(message);}
        }
        private void requireAuthority(boolean valid,String message) {if(!valid)throw new AuthorityFailure(message);}
        private void observeChecked() {
            var flushed=fixture.state.flushedRecords().get(fixture.session);
            if(flushed!=null && flushed.equals(fixture.state.records().get(fixture.session)))identity(flushed);
        }
        private void restoreOwnedRemove() {
            if(removedByCase==null)return;
            var expected=removedByCase;
            var current=fixture.state.records().get(fixture.session);
            var flushed=fixture.state.flushedRecords().get(fixture.session);
            requireAuthority(expected.equals(flushed) && (current==null || current.equals(expected)),"TRUSTED_DIRTY_RESTORE_EXACT");
            if(current==null)fixture.state.put(expected);
            // current 已恢復就結束本 case 的 remove 窗口；flush 失敗不可讓舊窗口復活。
            removedByCase=null;
            restoreFlushPending=expected;
            fixture.state.flush(context.getWorld().getServer());
            requireAuthority(expected.equals(fixture.state.records().get(fixture.session))
                    && expected.equals(fixture.state.flushedRecords().get(fixture.session)),"TRUSTED_RESTORE_FLUSH_EXACT");
            restoreFlushPending=null;
        }
        private void identity(SessionRecoveryRecord record) {
            requireAuthority(initial!=null && record!=null && record.sessionUuid().equals(initial.sessionUuid())
                    && record.chamberUuid().equals(initial.chamberUuid()) && record.origin().equals(initial.origin())
                    && record.semantics()==initial.semantics()
                    && java.util.Objects.equals(record.candidateContext(),initial.candidateContext()),"TRUSTED_AUTHORITY_IDENTITY");
            requireAuthority(SessionRecoveryRecord.sameAuthority(observedAuthority==null?initial:observedAuthority,record),"TRUSTED_AUTHORITY_LINEAGE");
            requireAuthority(initial.participants().size()==record.participants().size(),"TRUSTED_COHORT_COMPLETE");
            for(int i=0;i<initial.participants().size();i++) {
                var person=record.participants().get(i);var original=initial.participants().get(i);
                requireAuthority(new SessionRecoveryRecord.Participant(person.playerUuid(),person.sourcePosition(),person.sourceVelocity(),
                        person.yaw(),person.pitch(),person.quantumStateSnapshot(),false).equals(original),"TRUSTED_SOURCE_IMMUTABLE");
            }
            observedAuthority=record;
        }
        private void sourcePlayers() {
            context.assertTrue(initial!=null && checkpoints.size()==initial.participants().size(),"TRUSTED_CHECKPOINT_COMPLETE");
            for(int i=0;i<fixture.players.size();i++) {
                var player=fixture.players.get(i).player();var original=initial.participants().get(i);
                context.assertTrue(player.getUuid().equals(original.playerUuid()) && player.getServerWorld()==context.getWorld()
                        && player.getPos().squaredDistanceTo(original.sourcePosition())<1e-9
                        && player.getVelocity().squaredDistanceTo(original.sourceVelocity())<1e-9
                        && Math.abs(player.getYaw()-original.yaw())<1e-4 && Math.abs(player.getPitch()-original.pitch())<1e-4
                        && dev.quantumchamber.chamber.ChamberOccupantService.contains(dev.quantumchamber.chamber.ChamberGeometry.interiorBox(
                                new dev.quantumchamber.chamber.ChamberFrame(initial.origin().controllerPos(),initial.origin().facing())),player.getBoundingBox()),
                        "TRUSTED_PLAYER_SOURCE_CHECKPOINT");
            }
        }
        private void returnTrusted() {
            context.assertTrue(!backendWitnessed && !ackAttempted,"TRUSTED_RETURN_PHASE");
            if(fixture.manager.releaseComplete(fixture.session)) {backend();return;}
            if(releaseAccepted) {acceptedPending();return;}
            var current=fixture.state.records().get(fixture.session);var flushed=fixture.state.flushedRecords().get(fixture.session);
            identity(flushed);requireAuthority(flushed.equals(current),"TRUSTED_CURRENT_CHECKED");
            if(returning==null) {
                var people=new java.util.ArrayList<SessionRecoveryRecord.Participant>();
                for(int i=0;i<fixture.players.size();i++) {
                    var player=fixture.players.get(i).player();var original=initial.participants().get(i);
                    if(!checkpoints.contains(player.getUuid())) {
                        move(context.getWorld(),player,new CorridorPageManager.PhysicalPose(original.sourcePosition(),original.sourceVelocity(),original.yaw(),original.pitch()));
                        saveCheckpoint(context.getWorld().getServer(),player);checkpoints.add(player.getUuid());
                    }
                    people.add(new SessionRecoveryRecord.Participant(original.playerUuid(),original.sourcePosition(),original.sourceVelocity(),original.yaw(),
                            original.pitch(),original.quantumStateSnapshot(),true));
                }
                sourcePlayers();
                var wanted=flushed.withProgress(people,flushed.spaceLeases(),SessionState.RETURNING,flushed.restoreEntryEffectOnReturn());
                fixture.state.put(wanted);fixture.state.flush(context.getWorld().getServer());
                context.assertEquals(wanted,fixture.state.flushedRecords().get(fixture.session),"TRUSTED_RETURNING_CHECKED");
                returning=wanted;
            }
            requireAuthority(returning.equals(fixture.state.flushedRecords().get(fixture.session)),"TRUSTED_RETURNING_EXACT");
            if(!releaseAccepted) {
                context.assertTrue(!releaseInFlight,"TRUSTED_RELEASE_REENTRY");
                releaseInFlight=true;releaseAttempts++;
                try {fixture.manager.release(fixture.session);releaseAccepted=true;}
                finally {releaseInFlight=false;}
            }
        }
        private void acceptedPending() {
            requireAuthority(releaseAccepted && returning!=null,"TRUSTED_RELEASE_ACCEPTED_CAPTURE");
            var current=fixture.state.records().get(fixture.session);
            var flushed=fixture.state.flushedRecords().get(fixture.session);
            // manager finalizing 可先移除 current，稍後才發布 receipt；此處不重建，也不猜已完成。
            if(current!=null) {identity(current);requireAuthority(current.equals(returning),"TRUSTED_PENDING_CURRENT");}
            if(flushed!=null) {identity(flushed);requireAuthority(flushed.equals(returning),"TRUSTED_PENDING_FLUSHED");}
        }
        private boolean mappingAbsent() {
            try {fixture.manager.currentMappings(fixture.session);return false;}
            catch(IllegalArgumentException failure) {if(!"未知 session".equals(failure.getMessage()))throw failure;return true;}
        }
        private void backend() {
            context.assertTrue(fixture.manager.releaseComplete(fixture.session),"TRUSTED_RELEASE_RECEIPT");
            context.assertTrue(returning!=null,"TRUSTED_RETURN_CAPTURE");identity(returning);sourcePlayers();
            for(var entity:entities.values())entity.assertCleanupComplete();
            context.assertTrue(!fixture.state.records().containsKey(fixture.session) && !fixture.state.flushedRecords().containsKey(fixture.session)
                    && mappingAbsent(),"TRUSTED_BACKEND_ABSENT");
            backendWitnessed=true;
            removedByCase=null;restoreFlushPending=null;
        }
        private void closePlayers() {
            for(var connection:fixture.players) {
                if(!closeAttempts.add(connection.player().getUuid()))continue;
                try {connection.close();}
                catch(RuntimeException | Error failure) {closeFailed=true;remember(failure);}
            }
            for(var connection:fixture.players) {
                try {context.assertTrue(context.getWorld().getServer().getPlayerManager().getPlayer(connection.player().getUuid())==null
                        && fixture.target.getEntity(connection.player().getUuid())==null,"TRUSTED_PLAYER_CLOSED");}
                catch(RuntimeException | Error failure) {closeFailed=true;remember(failure);}
            }
            if(closeFailed)rethrow();
        }
        private void assertComplete() {
            if(!backendWitnessed)backend();
            if(!ackAttempted) {
                ackAttempted=true;fixture.manager.acknowledgeRelease(fixture.session);acknowledged=true;
            }
            context.assertTrue(acknowledged && !fixture.manager.releaseComplete(fixture.session),"TRUSTED_ACK_ONCE");
            closePlayers();
            info("CLOSED");
        }
        private void info(String event) {
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info(
                    "T13_TRUSTED_OWNER case={} sid={} event={} phase={} tick={} cleanup={} accepted={} attempts={} backend={} ack={} closed={} primary={} suppressed={}",
                    name,fixture==null?"UNBOUND":fixture.session,event,phase,tick(),cleanupStarted,releaseAccepted,releaseAttempts,backendWitnessed,acknowledged,
                    closeAttempts.size(),primary==null?0:System.identityHashCode(primary),primary==null?0:primary.getSuppressed().length);
        }
        private void fail(Throwable failure) {
            remember(failure);
            if(terminal){rethrow();return;}
            if(failure instanceof Error) {
                try {closeHandle();}catch(RuntimeException | Error cleanup){remember(cleanup);}
                if(fixture!=null && !reservationAttempted) {
                    try {closePlayers();}catch(RuntimeException | Error cleanup){remember(cleanup);}
                }
                finish(false,"ERROR");return;
            }
            if(cleanupStarted){finish(false,"DUPLICATE_FAILURE");return;}
            cleanupStarted=true;cleanupDeadlineTick=Math.min(tick()+8000,99900);
            cleanupDeadlineNanos=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(60);
            try {info("FAILURE_OWNED");}
            catch(RuntimeException | Error diagnostic) {remember(diagnostic);if(diagnostic instanceof Error){finish(false,"DIAGNOSTIC_ERROR");return;}}
            scheduleCleanup();
        }
        private void scheduleCleanup() {
            if(terminal)return;
            if(tick()>=cleanupDeadlineTick || System.nanoTime()>=cleanupDeadlineNanos){finish(false,"INCOMPLETE");return;}
            try {context.runAtTick(tick()+1,this::cleanup);}
            catch(RuntimeException | Error failure) {remember(failure);finish(false,"SCHEDULE_FAILED");}
        }
        private void cleanup() {
            if(terminal)return;
            if(tick()>=cleanupDeadlineTick || System.nanoTime()>=cleanupDeadlineNanos){finish(false,"INCOMPLETE");return;}
            try {
                closeHandle();
                if(connectionConstructing) {if(fixture!=null)closePlayers();finish(false,"CONSTRUCTOR_INCOMPLETE");return;}
                if(fixture==null) {finish(false,"CONSTRUCTOR_UNBOUND");return;}
                if(ackAttempted) {
                    context.assertTrue(acknowledged && backendWitnessed && !fixture.manager.releaseComplete(fixture.session)
                            && !fixture.state.records().containsKey(fixture.session) && !fixture.state.flushedRecords().containsKey(fixture.session)
                            && mappingAbsent(),"TRUSTED_AFTER_ACK");
                    closePlayers();
                } else if(fixture.manager.releaseComplete(fixture.session)) {backend();assertComplete();}
                else if(reservation==null) {
                    closePlayers();
                    if(reservationAttempted){finish(false,"RESERVATION_UNCONFIRMED");return;}
                }
                else if(!fixture.state.records().containsKey(fixture.session) && !fixture.state.flushedRecords().containsKey(fixture.session)
                        && returning==null) {
                    fixture.manager.retire(fixture.manager.cancelPrepared(reservation));
                    context.assertTrue(mappingAbsent(),"TRUSTED_PROVISIONAL_ABSENT");closePlayers();
                } else {
                    restoreOwnedRemove();
                    if(releaseAccepted)acceptedPending();
                    else {for(var entity:entities.values())entity.returnOwned();returnTrusted();}
                    scheduleCleanup();return;
                }
            } catch(RuntimeException | Error failure) {
                remember(failure);
                if(terminal){rethrow();return;}
                if(failure instanceof Error || failure instanceof AuthorityFailure || closeFailed || ackAttempted&&!acknowledged){finish(false,"CLEANUP_FAILED");return;}
                scheduleCleanup();return;
            }
            finish(true,"CLEAN_WITH_ERRORS");
        }
        private void finish(boolean clean,String terminalPhase) {
            if(terminal){rethrow();return;}
            if(clean && cleanupStarted && (tick()>=cleanupDeadlineTick || System.nanoTime()>=cleanupDeadlineNanos)) {
                clean=false;terminalPhase="INCOMPLETE_LATE";
            }
            terminal=true;phase=terminalPhase;
            try {info("TERMINAL");}
            catch(RuntimeException | Error failure) {remember(failure);clean=false;}
            if(!clean)requestStop();
            try {org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").error("T13_TRUSTED_FAILURE case="+name+" clean="+clean,primary);}
            catch(RuntimeException | Error failure){remember(failure);clean=false;requestStop();}
            rethrow();
        }
        private void requestStop() {
            if(stopRequested)return;
            stopRequested=true;
            try {info("STOP_REQUESTED");}catch(RuntimeException | Error failure){remember(failure);}
            try {context.getWorld().getServer().stop(false);}catch(RuntimeException | Error failure){remember(failure);}
        }
    }

    /** 只用於 geometry 測試的可信編排；紅石資格與失敗返還留 Task3/4。 */
    static final class TrustedSpace {
        private final TrustedSpaceRun run;
        final TestContext context;
        final CorridorPageManager manager;
        final SessionRecoveryState state;
        final net.minecraft.server.world.ServerWorld target;
        final UUID session=UUID.randomUUID();
        final List<ConnectedGameTestPlayer> players=new java.util.ArrayList<>();
        final SessionRecoveryRecord initial;
        final CorridorPageManager.PreparedMappings prepared;
        TrustedSpace(TestContext context,Direction facing,int count) {
            this(context,facing,count,SessionSemantics.LEGACY_FORWARD_CONSUMED);
        }
        TrustedSpace(TestContext context,Direction facing,int count,SessionSemantics semantics) {
            this(context,facing,count,semantics,true);
        }
        TrustedSpace(TestContext context,Direction facing,int count,SessionSemantics semantics,boolean candidateAware) {
            this(context,facing,count,semantics,candidateAware,null);
        }
        private TrustedSpace(TestContext context,Direction facing,int count,SessionSemantics semantics,boolean candidateAware,TrustedSpaceRun run) {
            this.run=run;
            this.context=context;
            var server=context.getWorld().getServer(); manager=CorridorPageManager.forServer(server); state=SessionRecoveryState.get(server);
            target=server.getWorld(dev.quantumchamber.superposition.SuperpositionWorld.KEY);
            if(run!=null)run.fixture=this;
            var frame=ChamberGameTestBuilder.build(context,false,facing,false);
            var chamber=registerUncoordinated(context,frame);
            var people=new java.util.ArrayList<SessionRecoveryRecord.Participant>();
            for(int i=0;i<count;i++) {
                if(run!=null)run.connectionConstructing=true;
                var connected=new ConnectedGameTestPlayer(context.getWorld()); players.add(connected);
                if(run!=null)run.connectionConstructing=false;
                var player=connected.player(); var position=CorridorGeometry.position(frame,2.5+i,1,3.5);
                player.teleport(context.getWorld(),position.x,position.y,position.z,Set.of(),0,0);
                player.setNoGravity(true);
                player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE,1_000_000));
                people.add(new SessionRecoveryRecord.Participant(player.getUuid(),player.getPos(),player.getVelocity(),player.getYaw(),player.getPitch(),
                        (NbtCompound)player.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt(),false));
            }
            if(run!=null)run.reservationAttempted=true;
            prepared=manager.reserveInitial(session,chamber,facing,Set.of(0L),semantics);
            if(run!=null)run.reservation=prepared;
            var legacy=new SessionRecoveryRecord(session,chamber,new ChamberOriginAuthority(chamber,World.OVERWORLD.getValue(),DimensionRole.OVERWORLD,
                    frame.controllerPos(),facing,ChamberInstanceKind.ORIGIN),people,prepared.target().instances().stream()
                    .map(view -> new SessionRecoveryRecord.SpaceLease(view.ref().slotId(),view.bounds())).toList(),SessionState.ARMING,
                    semantics==SessionSemantics.LEGACY_FORWARD_CONSUMED,semantics);
            initial=candidateAware ? M4CandidateTestAccess.candidateAware(legacy,server) : legacy;
            if(run!=null)run.initial=initial;
        }
        void prepare() { state.put(initial); state.flush(context.getWorld().getServer()); manager.prepare(prepared); }
        void commit() { manager.commitInitial(session,stageEntry()); }
        Set<UUID> stageEntry() {
            var cohort=new java.util.HashSet<UUID>();
            for(int i=0;i<players.size();i++) {
                var player=players.get(i).player(); cohort.add(player.getUuid());
                var pose=manager.toPhysical(prepared.target().instances().getFirst().ref(),
                        new CorridorPageManager.LogicalPose(2.5+i,1,3.5,Vec3d.ZERO,90,15));
                move(target,player,pose);
                if(initial.semantics()==SessionSemantics.LEGACY_FORWARD_CONSUMED) player.removeStatusEffect(ModEffects.QUANTUM_STATE);
                try { PlayerCheckpointStore.saveAndVerify(context.getWorld().getServer(),player,Optional.empty()); }
                catch(java.io.IOException failure) { throw new IllegalStateException(failure); }
            }
            state.put(new SessionRecoveryRecord(session,initial.chamberUuid(),initial.origin(),initial.participants(),initial.spaceLeases(),
                    SessionState.SUPERPOSITION,false,initial.semantics(),initial.candidateContext(),initial.candidateLedger(),initial.candidateSelection()));
            state.flush(context.getWorld().getServer());
            return Set.copyOf(cohort);
        }
        void returnTrusted() {
            if(run!=null) { run.returnTrusted(); return; }
            var people=new java.util.ArrayList<SessionRecoveryRecord.Participant>();
            for(int i=0;i<players.size();i++) {
                var player=players.get(i).player(); var original=initial.participants().get(i);
                move(context.getWorld(),player,new CorridorPageManager.PhysicalPose(original.sourcePosition(),original.sourceVelocity(),original.yaw(),original.pitch()));
                try { PlayerCheckpointStore.saveAndVerify(context.getWorld().getServer(),player,Optional.empty()); }
                catch(java.io.IOException failure) { throw new IllegalStateException(failure); }
                people.add(new SessionRecoveryRecord.Participant(original.playerUuid(),original.sourcePosition(),original.sourceVelocity(),original.yaw(),
                        original.pitch(),original.quantumStateSnapshot(),true));
            }
            var current=state.flushedRecords().get(session);
            state.put(new SessionRecoveryRecord(session,initial.chamberUuid(),initial.origin(),people,current.spaceLeases(),SessionState.RETURNING,
                    current.restoreEntryEffectOnReturn(),current.semantics(),current.candidateContext(),current.candidateLedger(),current.candidateSelection()));
            state.flush(context.getWorld().getServer()); manager.release(session);
            players.forEach(ConnectedGameTestPlayer::close);
        }
        void finishUnentered() {
            var people=new java.util.ArrayList<SessionRecoveryRecord.Participant>();
            for(int i=0;i<players.size();i++) {
                var player=players.get(i).player(); var original=initial.participants().get(i);
                context.assertTrue(player.getServerWorld()==context.getWorld() && player.getPos().squaredDistanceTo(original.sourcePosition())<1e-9,
                        "未入場 fixture 必須真實仍在原始位置");
                people.add(new SessionRecoveryRecord.Participant(original.playerUuid(),original.sourcePosition(),original.sourceVelocity(),original.yaw(),
                        original.pitch(),original.quantumStateSnapshot(),true));
            }
            var current=state.flushedRecords().get(session);
            state.put(current.withProgress(people,current.spaceLeases(),SessionState.RETURNING,current.restoreEntryEffectOnReturn()));
            state.flush(context.getWorld().getServer()); manager.release(session); players.forEach(ConnectedGameTestPlayer::close);
        }
        void assertComplete() {
            if(run!=null) { run.assertComplete(); return; }
            context.assertTrue(manager.releaseComplete(session),"trusted returned／無 pins／完整清理後取得收據");
            manager.acknowledgeRelease(session);
        }
    }
    @GameTest(templateName = "quantumchamber:m1_empty", batchId="m2_task4_isolated_reservation", tickLimit = 100000)
    public void trusted_geometry_requires_durable_reservation_and_stays_unpublished(TestContext context) {
        var server = context.getWorld().getServer();
        var manager = dev.quantumchamber.corridor.CorridorPageManager.forServer(server);
        context.assertTrue(manager != null, "bootstrap 必須發布唯一的走廊 authority");
        var fixture = new ConnectedGameTestPlayer(context.getWorld());
        var player = fixture.player();
        var frame = ChamberGameTestBuilder.build(context, false, Direction.NORTH, false);
        var chamber = registerUncoordinated(context, frame);
        player.teleport(context.getWorld(), frame.controllerPos().getX()+.5, frame.controllerPos().getY()-5,
                frame.controllerPos().getZ()+3.5, java.util.Set.of(), 0,0);
        player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1234));
        var session = UUID.randomUUID();
        var prepared = manager.reserveInitial(session, chamber, Direction.NORTH, java.util.Set.of(0L));
        context.assertTrue(prepared != null, "reserveInitial 必須只配置 typed reservation");
        var state = SessionRecoveryState.get(server);
        var destination = server.getWorld(dev.quantumchamber.superposition.SuperpositionWorld.KEY);
        var writes=DoorWriteFault.observeWrites(destination);
        var controller = manager.entrance(session).controllerPos();
        context.assertTrue(destination.getBlockState(controller).isAir(), "reserve 不可寫 geometry");
        assertRejected(context, () -> manager.prepare(prepared), "沒有 journal 必須拒絕");
        var origin = new ChamberOriginAuthority(chamber, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD,
                frame.controllerPos(), Direction.NORTH, ChamberInstanceKind.ORIGIN);
        var person = new SessionRecoveryRecord.Participant(player.getUuid(), player.getPos(), player.getVelocity(),
                player.getYaw(), player.getPitch(), (NbtCompound) player.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt(), false);
        var record = M4CandidateTestAccess.candidateAware(new SessionRecoveryRecord(session, chamber, origin, java.util.List.of(person),
                prepared.target().instances().stream().map(view -> new SessionRecoveryRecord.SpaceLease(view.ref().slotId(), view.bounds())).toList(),
                SessionState.ARMING, true),server);
        state.put(record);
        assertRejected(context, () -> manager.prepare(prepared), "put 不代表 durable");
        context.assertTrue(destination.getBlockState(controller).isAir(), "拒絕必須零 geometry");
        state.flush(server);
        manager.prepare(prepared);
        context.assertEquals(0L, manager.currentMappings(session).epoch(), "準備中不可發布");
        when(context,1,() -> manager.ready(prepared),tick -> {
            context.assertTrue(manager.ready(prepared), "有限 geometry 必須完成");
            context.assertEquals(0L, manager.currentMappings(session).epoch(), "ready 仍不可發布");
            context.assertTrue(destination.getBlockEntity(controller) instanceof dev.quantumchamber.chamber.ChamberControllerBlockEntity,
                    "必須建立真 Controller block entity");
            var replica = (dev.quantumchamber.chamber.ChamberControllerBlockEntity) destination.getBlockEntity(controller);
            context.assertEquals(ChamberInstanceKind.PROJECTION, replica.instanceKind(), "replica 不是新 Origin");
            context.assertEquals(chamber, replica.chamberUuid(), "replica 必須保留來源 UUID");
            context.assertTrue(destination.getBlockState(controller.add(0,-6,96)).isOf(dev.quantumchamber.registry.ModBlocks.ADAPTIVE_ALLOY),"第96格跨頁仍有真地板");
            context.assertTrue(destination.getBlockState(controller.add(0,-6,-672)).isOf(dev.quantumchamber.registry.ModBlocks.ADAPTIVE_ALLOY),"負向576 apron末端有真地板");
            context.assertTrue(destination.getBlockState(controller.add(0,-6,767)).isOf(dev.quantumchamber.registry.ModBlocks.ADAPTIVE_ALLOY),"正向576 apron末端有真地板");
            context.assertTrue(destination.getBlockState(controller.add(0,-3,6)).isOf(dev.quantumchamber.registry.ModBlocks.ADAPTIVE_ALLOY),"ready 前後孔保持封閉");
            context.assertTrue(destination.getBlockState(controller.add(0,-3,7)).isAir(),"後孔外相鄰走廊內部為 air");
            var toggle=SessionEntranceDoorService.tryToggle(destination,controller);
            context.assertTrue(toggle.isPresent() && !toggle.orElseThrow().changed(),"ARMING 入口 handled拒絕，不回落Origin");
            context.assertTrue(!destination.setBlockState(controller.down(), net.minecraft.block.Blocks.DIRT.getDefaultState()),
                    "已知 slot 的普通 setBlock 必須被 guard 拒絕");
            assertRejected(context, () -> manager.commitInitial(session, java.util.Set.of(player.getUuid())), "ARMING 不得發布");
            var returned = new SessionRecoveryRecord.Participant(person.playerUuid(), person.sourcePosition(), person.sourceVelocity(),
                    person.yaw(), person.pitch(), person.quantumStateSnapshot(), true);
            state.put(record.withProgress(java.util.List.of(returned),record.spaceLeases(),SessionState.RETURNING,true));
            state.flush(server);
            manager.release(session);
            fixture.close();
            when(context,tick+1,() -> manager.releaseComplete(session),ignored -> {
            context.assertTrue(manager.releaseComplete(session), "合法 RETURNING 全員 returned 後清理最後 lease");
            context.assertTrue(!state.flushedRecords().containsKey(session), "最後 lease 完成須移除 durable journal");
            manager.acknowledgeRelease(session);
            context.assertTrue(!manager.releaseComplete(session), "ack 不保留歷史收據");
            context.assertTrue(writes.total()>4096 && writes.peak()<=4096,"多 session 建造／清理／門與 overlay 必須共用每 tick 4096 真寫入上限");
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("走廊真寫入觀察：total={} peakPerTick={}",writes.total(),writes.peak());
            writes.close();
            context.complete();
            });
        });
    }

    /**
     * 直接登記 {@code frame}，旅程由測試自己寫 journal、不經供電協調器：控制器給一個和登記不符的識別碼，協調器一律判無效、不碰這座艙。
     * 控制器沒有識別碼時會被認領（1.3.3 S17），協調器看到沒電就照規則把旅程返還。
     */
    private static UUID registerUncoordinated(TestContext context, dev.quantumchamber.chamber.ChamberFrame frame) {
        var world = context.getWorld();
        ((dev.quantumchamber.chamber.ChamberControllerBlockEntity) world.getBlockEntity(frame.controllerPos())).setChamberUuid(UUID.randomUUID());
        return dev.quantumchamber.chamber.ChamberRegistryState.get(world.getServer()).registry()
                .registerOrigin(world.getRegistryKey().getValue(), DimensionRole.OVERWORLD, frame).chamberUuid();
    }

    private static void assertRejected(TestContext context, Runnable action, String message) {
        boolean rejected = false;
        try { action.run(); } catch (IllegalStateException | IllegalArgumentException expected) { rejected = true; }
        context.assertTrue(rejected, message);
    }
    @GameTest(templateName = "quantumchamber:m1_empty")
    public void native_journal_flush_updates_only_confirmed_snapshot(TestContext context) {
        var server = context.getWorld().getServer();
        var state = SessionRecoveryState.get(server);
        var sessionUuid = UUID.randomUUID(); var chamberUuid = UUID.randomUUID();
        var origin = new ChamberOriginAuthority(chamberUuid, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD,
                new BlockPos(100, 70, 100), Direction.NORTH, ChamberInstanceKind.ORIGIN);
        var participant = new SessionRecoveryRecord.Participant(UUID.randomUUID(), new Vec3d(100.5, 65, 100.5),
                Vec3d.ZERO, 90, 0, (NbtCompound) new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1234).writeNbt(), false);
        var record = M4CandidateTestAccess.candidateAware(new SessionRecoveryRecord(sessionUuid, chamberUuid, origin, java.util.List.of(participant),
                java.util.List.of(new SessionRecoveryRecord.SpaceLease(63, new BlockBox(10000, 0, 0, 10095, 20, 10))), SessionState.ARMING, true),server);
        try {
            state.put(record);
            context.assertTrue(!state.flushedRecords().containsKey(sessionUuid), "put 不冒充 durable");
            state.flush(server);
            context.assertTrue(state.flushedRecords().containsKey(sessionUuid), "checked flush 後才可發布 durable");
            context.assertTrue(SessionRecoveryState.get(server) == state, "原生 manager 快取同一 state");
            state.remove(sessionUuid);
            context.assertTrue(state.flushedRecords().containsKey(sessionUuid), "未保存的 remove 不提早釋放舊空間");
            state.flush(server);
            context.assertTrue(!state.flushedRecords().containsKey(sessionUuid), "保存移除後才更新 durable");
        } finally {
            state.remove(sessionUuid); state.flush(server);
        }
        context.complete();
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void runtime_recovery_mutations_require_server_thread(TestContext context) {
        var state = SessionRecoveryState.get(context.getWorld().getServer());
        boolean rejected = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try { state.remove(UUID.randomUUID()); return false; }
            catch (IllegalStateException expected) { return true; }
        }).join();
        context.assertTrue(rejected, "即使不存在的 session，離開 server thread 也不得修改 journal");
        var player = disconnected(context);
        var access = (PlayerRecoveryCheckpointAccess) player;
        var checkpoint = new PlayerRecoveryCheckpoint(UUID.randomUUID(), PlayerRecoveryCheckpoint.AppliedPolicy.KEEP_CURRENT);
        access.quantumchamber$setRecoveryCheckpoint(checkpoint);
        rejected = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try { access.quantumchamber$setRecoveryCheckpoint(checkpoint); return false; }
            catch (IllegalStateException expected) { return true; }
        }).join();
        context.assertTrue(rejected, "玩家 marker setter 必須在 server thread");
        context.complete();
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void static_superposition_world_exists(TestContext context) {
        RegistryKey<World> key = RegistryKey.of(RegistryKeys.WORLD,
                Identifier.of("quantumchamber", "superposition"));
        var world = context.getWorld().getServer().getWorld(key);
        context.assertTrue(world != null, "固定Superposition世界必須真實存在");
        context.assertTrue(!world.getDimension().hasSkyLight() && world.getBottomY() == 0
                && world.getHeight() == 256, "原生 dimension codec 必須保留無天光與固定高度");
        context.complete();
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void native_marker_roundtrip_copy_and_platform_checkpoint(TestContext context) throws Exception {
        var player = connect(context);
        try {
            player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1234));
            player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND, 3));
            var beforePosition = player.getPos();
            var beforeEffect = player.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt();
            var beforeInventory = player.writeNbt(new NbtCompound()).get("Inventory").copy();
            context.assertTrue(player instanceof PlayerRecoveryCheckpointAccess, "原生玩家必須提供窄 checkpoint API");
            var access = (PlayerRecoveryCheckpointAccess) player;
            context.assertTrue(access.quantumchamber$getRecoveryCheckpoint().isEmpty(), "舊玩家沒有 marker");
            var legacy = disconnected(context);
            legacy.readNbt(player.writeNbt(new NbtCompound()));
            context.assertTrue(((PlayerRecoveryCheckpointAccess) legacy).quantumchamber$getRecoveryCheckpoint().isEmpty(),
                    "舊版無 marker NBT 經原生 read 仍為空");
            assertCheckpointPlatformContract(context, player, Optional.empty());
            var checkpoint = new PlayerRecoveryCheckpoint(UUID.randomUUID(), PlayerRecoveryCheckpoint.AppliedPolicy.KEEP_CURRENT);
            access.quantumchamber$setRecoveryCheckpoint(checkpoint);
            var encoded = player.writeNbt(new NbtCompound());
            var restored = disconnected(context);
            restored.readNbt(encoded);
            context.assertEquals(Optional.of(checkpoint), ((PlayerRecoveryCheckpointAccess) restored)
                    .quantumchamber$getRecoveryCheckpoint(), "完整原生 write/read 保留 marker");
            var copied = connect(context);
            try {
                copied.copyFrom(player, true);
                context.assertEquals(Optional.of(checkpoint), ((PlayerRecoveryCheckpointAccess) copied)
                        .quantumchamber$getRecoveryCheckpoint(), "原生 copyFrom 保留 marker");
            } finally { context.getWorld().getServer().getPlayerManager().remove(copied); }
            assertCheckpointPlatformContract(context, player, Optional.of(checkpoint));
            context.assertTrue(player.writeNbt(new NbtCompound()).contains("DataVersion", 3), "原生 snapshot 已含 DataVersion");
            boolean rejected = false;
            try {
                PlayerCheckpointStore.saveAndVerify(context.getWorld().getServer(), player,
                        Optional.of(new PlayerRecoveryCheckpoint(UUID.randomUUID(), checkpoint.appliedPolicy())));
            } catch (java.io.IOException expected) { rejected = true; }
            context.assertTrue(rejected, "不符合 runtime marker 的保存必須拒絕");
            context.assertEquals(beforePosition, player.getPos(), "checkpoint 原語不移動玩家");
            context.assertEquals(beforeEffect, player.getStatusEffect(ModEffects.QUANTUM_STATE).writeNbt(), "checkpoint 原語不消耗或改寫效果");
            context.assertEquals(beforeInventory, player.writeNbt(new NbtCompound()).get("Inventory"), "checkpoint 原語不修改背包");
        } finally {
            context.getWorld().getServer().getPlayerManager().remove(player);
        }
        context.complete();
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void malformed_native_marker_is_preserved_and_reported_lazily(TestContext context) {
        var player = disconnected(context);
        context.assertTrue(player instanceof PlayerRecoveryCheckpointAccess, "原生 marker API 已安裝");
        for (var raw : new net.minecraft.nbt.NbtElement[] {NbtInt.of(17), new NbtCompound()}) {
            var encoded = player.writeNbt(new NbtCompound());
            encoded.put(PlayerRecoveryCheckpoint.NBT_KEY, raw.copy());
            player.readNbt(encoded);
            var access = (PlayerRecoveryCheckpointAccess) player;
            boolean rejected = false;
            try { access.quantumchamber$getRecoveryCheckpoint(); }
            catch (IllegalStateException expected) { rejected = true; }
            context.assertTrue(rejected, "getter 必須延後明確回報損壞 marker");
            context.assertEquals(raw, player.writeNbt(new NbtCompound()).get(PlayerRecoveryCheckpoint.NBT_KEY), "auto-save 保留原始未知 NBT");
            var copy = disconnected(context);
            copy.copyFrom(player, true);
            context.assertEquals(raw, copy.writeNbt(new NbtCompound()).get(PlayerRecoveryCheckpoint.NBT_KEY), "copyFrom 也保留壞 marker");
            rejected = false;
            try { ((PlayerRecoveryCheckpointAccess) copy).quantumchamber$getRecoveryCheckpoint(); }
            catch (IllegalStateException expected) { rejected = true; }
            context.assertTrue(rejected, "複製後仍不可假裝健康");
            rejected = false;
            try { access.quantumchamber$setRecoveryCheckpoint(new PlayerRecoveryCheckpoint(UUID.randomUUID(),
                    PlayerRecoveryCheckpoint.AppliedPolicy.RESTORE_ENTRY)); }
            catch (IllegalStateException expected) { rejected = true; }
            context.assertTrue(rejected, "setter 不得覆蓋未知 marker");
            context.assertEquals(raw, player.writeNbt(new NbtCompound()).get(PlayerRecoveryCheckpoint.NBT_KEY), "拒絕後仍保留原始 marker");
        }
        context.complete();
    }

    private static void assertCheckpointPlatformContract(TestContext context, ServerPlayerEntity player,
            Optional<PlayerRecoveryCheckpoint> checkpoint) throws java.io.IOException {
        // 支援的平台（Windows、Linux、macOS）都要真的保存並讀回成功。
        if (NativeCheckpointCases.expected()) {
            PlayerCheckpointStore.saveAndVerify(context.getWorld().getServer(), player, checkpoint);
            return;
        }
        // 不支援的平台只驗證受控拒絕；這個分支不代表原生 checkpoint 保存成功。
        boolean rejected = false;
        try {
            PlayerCheckpointStore.saveAndVerify(context.getWorld().getServer(), player, checkpoint);
        } catch (java.io.IOException failure) {
            rejected = failure.getMessage().contains("尚未支援這個平台");
        }
        context.assertTrue(rejected, "不支援的平台必須回報能力拒絕，不能因其他錯誤假通過");
    }

    private static ServerPlayerEntity disconnected(TestContext context) {
        UUID uuid = UUID.randomUUID();
        var data = ConnectedClientData.createDefault(new GameProfile(uuid, "m2-" + uuid.toString().substring(0, 8)), false);
        return new ServerPlayerEntity(context.getWorld().getServer(), context.getWorld(), data.gameProfile(), data.syncedOptions());
    }

    private static ServerPlayerEntity connect(TestContext context) {
        var player = disconnected(context);
        var data = ConnectedClientData.createDefault(player.getGameProfile(), false);
        var connection = new ClientConnection(NetworkSide.SERVERBOUND);
        new EmbeddedChannel(connection);
        context.getWorld().getServer().getPlayerManager().onPlayerConnect(connection, player, data);
        return player;
    }
}
