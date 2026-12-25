package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.*;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.registry.ModPotions;
import dev.quantumchamber.universe.DimensionRole;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.s2c.play.ParticleS2CPacket;
import net.minecraft.particle.DustColorTransitionParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ConnectedClientData;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.ObserverBlock;
import net.minecraft.block.PistonBlock;
import net.minecraft.block.ComparatorBlock;
import net.minecraft.block.LeverBlock;
import net.minecraft.block.enums.BlockFace;
import net.minecraft.block.entity.ComparatorBlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.potion.Potions;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestState;
import net.minecraft.test.TestContext;
import net.minecraft.test.TestListener;
import net.minecraft.test.TestRunContext;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;

public final class M1ChamberGameTests implements FabricGameTest {
    @GameTest(templateName = "quantumchamber:m1_empty", tickLimit = 100)
    public void powered_idle_origin_emits_bounded_native_blue_particles_without_state_mutation(TestContext context) {
        var frame = build(context, true);
        var packets = new ArrayList<ParticleS2CPacket>();
        var observer = participant(context, false, packets);
        context.waitAndRun(2, () -> {
            try {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                state(context, ChamberState.IDLE, 3);
                var controller = ChamberGameTestBuilder.controller(context);
                var before = controller.createNbt(context.getWorld().getRegistryManager());
                var registry = ChamberRegistryState.get(context.getWorld().getServer()).registry();
                var records = registry.records();
                packets.clear();
                ChamberGlowEmitter.emit(context.getWorld(), frame.controllerPos());
                context.assertEquals(24, packets.size(), "真實 ServerWorld 原生粒子封包預算");
                int blue = 0;
                int spark = 0;
                for (var packet : packets) {
                    context.assertEquals(0, packet.getCount(), "count=0 精確單粒子模式，不隨機散射");
                    context.assertTrue(packet.getOffsetY() >= 0.08f && packet.getOffsetY() <= 0.16f,
                            "原生封包保留向上速度");
                    context.assertTrue(packet.getOffsetX() == 0 && packet.getOffsetZ() == 0 && packet.getSpeed() == 1,
                            "沒有側向隨機速度");
                    if (packet.getParameters() instanceof DustColorTransitionParticleEffect dust) {
                        context.assertTrue(dust.getFromColor().z > dust.getFromColor().x
                                && dust.getFromColor().y > dust.getFromColor().x, "青藍原生漸變");
                        blue++;
                    } else if (packet.getParameters() == ParticleTypes.END_ROD) {
                        spark++;
                    }
                }
                context.assertEquals(20, blue, "柔和青藍樣本");
                context.assertEquals(4, spark, "少量原生明亮 spark");
                context.assertEquals(before, controller.createNbt(context.getWorld().getRegistryManager()), "不修改 controller 狀態");
                context.assertEquals(records, registry.records(), "不修改供電／保護／registry");
            } finally {
                context.getWorld().getServer().getPlayerManager().remove(observer);
            }
            context.complete();
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty", tickLimit = 100)
    public void glow_rejects_draft_wrong_identity_nonpowered_and_unloaded_origins(TestContext context) {
        var frame = build(context, true);
        var packets = new ArrayList<ParticleS2CPacket>();
        var observer = participant(context, false, packets);
        context.waitAndRun(2, () -> {
            try {
                packets.clear();
                ChamberGlowEmitter.emit(context.getWorld(), frame.controllerPos());
                context.assertTrue(packets.isEmpty(), "未註冊原艙無輸出");
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                var controller = ChamberGameTestBuilder.controller(context);
                var registry = ChamberRegistryState.get(context.getWorld().getServer()).registry();
                var uuid = controller.chamberUuid();
                packets.clear();
                ChamberGlowEmitter.emit(context.getWorld(), frame.controllerPos());
                context.assertEquals(24, packets.size(), "負面 fixture 的有效供電控制組確實輸出");
                packets.clear();
                controller.setChamberUuid(UUID.randomUUID());
                ChamberGlowEmitter.emit(context.getWorld(), frame.controllerPos());
                context.assertTrue(packets.isEmpty(), "錯誤 UUID 必須拒絕");
                controller.setChamberUuid(uuid);
                controller.setInstanceKind(ChamberInstanceKind.PROJECTION);
                ChamberGlowEmitter.emit(context.getWorld(), frame.controllerPos());
                context.assertTrue(packets.isEmpty(), "projection 身分必須拒絕");
                controller.setInstanceKind(ChamberInstanceKind.ORIGIN);
                for (var power : new ChamberPowerState[] {ChamberPowerState.OFF, ChamberPowerState.RETURNING, ChamberPowerState.UNKNOWN}) {
                    registry.setPowerState(uuid, power);
                    ChamberGlowEmitter.emit(context.getWorld(), frame.controllerPos());
                    context.assertTrue(packets.isEmpty(), power + " 不新增粒子");
                }
                registry.setPowerState(uuid, ChamberPowerState.POWERED);
                controller.setWasPowered(false);
                ChamberGlowEmitter.emit(context.getWorld(), frame.controllerPos());
                context.assertTrue(packets.isEmpty(), "斷電 latch 不新增粒子");
                controller.setWasPowered(true);
                var distant = frame.controllerPos().add(100000, 0, 100000);
                context.assertTrue(!context.getWorld().isChunkLoaded(distant), "控制組遠方 chunk 未載入");
                ChamberGlowEmitter.emit(context.getWorld(), distant);
                context.assertTrue(packets.isEmpty() && !context.getWorld().isChunkLoaded(distant), "不強載 chunk");
            } finally {
                context.getWorld().getServer().getPlayerManager().remove(observer);
            }
            context.complete();
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty", tickLimit = 100)
    public void scheduled_glow_obeys_original_cadence_off_and_native_observation_distance(TestContext context) {
        var frame = build(context, true);
        var packets = new ArrayList<ParticleS2CPacket>();
        var observer = participant(context, false, packets);
        context.waitAndRun(2, () -> {
            context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
            packets.clear();
        });
        context.waitAndRun(25, () -> {
            boolean emitted = packets.stream().anyMatch(p -> glowPacketAt(p, frame));
            if (!emitted) context.getWorld().getServer().getPlayerManager().remove(observer);
            context.assertTrue(emitted, "既有 scheduledTick 會產生艙體輝光");
            context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
            packets.clear();
        });
        context.waitAndRun(50, () -> {
            try {
                context.assertTrue(packets.stream().noneMatch(p -> glowPacketAt(p, frame)), "斷電後週期不再新增粒子");
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                observer.refreshPositionAndAngles(frame.controllerPos().getX() + 100, frame.controllerPos().getY(),
                        frame.controllerPos().getZ(), 0, 0);
                packets.clear();
                ChamberGlowEmitter.emit(context.getWorld(), frame.controllerPos());
                context.assertTrue(packets.isEmpty(), "原生非強制粒子不傳送到遠距離觀察者");
            } finally {
                context.getWorld().getServer().getPlayerManager().remove(observer);
            }
            context.complete();
        });
    }

    private static boolean glowPacketAt(ParticleS2CPacket packet, ChamberFrame frame) {
        var bounds = ChamberGeometry.bounds(frame);
        return packet.getX() >= bounds.getMinX() - 0.5 && packet.getX() <= bounds.getMaxX() + 1.5
                && packet.getZ() >= bounds.getMinZ() - 0.5 && packet.getZ() <= bounds.getMaxZ() + 1.5;
    }

    @GameTest(templateName = "quantumchamber:m1_empty", tickLimit = 100)
    public void native_failed_door_rollback_false_blocks_start_until_successful_repair(TestContext context) {
        failedDoorRollback(context, false);
    }

    @GameTest(templateName = "quantumchamber:m1_empty", tickLimit = 100)
    public void native_failed_door_rollback_throw_blocks_start_until_successful_repair(TestContext context) {
        failedDoorRollback(context, true);
    }

    private static void failedDoorRollback(TestContext context, boolean throwing) {
        var frame = build(context, true);
        var world = context.getWorld();
        var player = participant(context, true);
        context.waitAndRun(2, () -> {
            var saved = ChamberSessions.gateway();
            int[] starts = {0};
            int[] consumptions = {0};
            int[] returns = {0};
            try {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                var controller = ChamberGameTestBuilder.controller(context);
                UUID uuid = controller.chamberUuid();
                var faultGateway = new ChamberSessionGateway() {
                    @Override public Presence presence(net.minecraft.server.MinecraftServer server, UUID requested) {
                        return uuid.equals(requested) ? Presence.NONE : saved.presence(server, requested);
                    }
                    @Override public StartResult start(net.minecraft.server.world.ServerWorld origin,
                                                       ChamberControllerBlockEntity requested, java.util.List<UUID> participants) {
                        if (!uuid.equals(requested.chamberUuid())) return saved.start(origin, requested, participants);
                        starts[0]++;
                        if (player.hasStatusEffect(ModEffects.QUANTUM_STATE)) {
                            player.removeStatusEffect(ModEffects.QUANTUM_STATE);
                            consumptions[0]++;
                        }
                        return StartResult.ARMED_ONLY;
                    }
                    @Override public boolean returnToOrigin(net.minecraft.server.world.ServerWorld origin, ChamberControllerBlockEntity requested) {
                        if (!uuid.equals(requested.chamberUuid())) return saved.returnToOrigin(origin, requested);
                        returns[0]++;
                        return true;
                    }
                };
                ChamberSessions.install(faultGateway);
                var result = DoorWriteFault.during(world, frame, throwing, () -> useController(context, frame, player));
                context.assertTrue(!result.isAccepted(), "rollback 失敗原生互動必須拒絕");
                assertDoors(context, frame, false);
                context.assertEquals(0, starts[0], "失敗交易仍 sealed 不得啟動");
                context.assertEquals(0, consumptions[0], "失敗交易不得消耗 buff");
                for (int index = 0; index < 3; index++) world.updateNeighborsAlways(frame.controllerPos().up(), Blocks.REDSTONE_BLOCK);
                context.assertEquals(0, starts[0], "重複 neighbor 不得繞過故障");
                var nbt = controller.createNbt(world.getRegistryManager());
                world.removeBlockEntity(frame.controllerPos());
                var restored = new ChamberControllerBlockEntity(frame.controllerPos(), controller.getCachedState());
                restored.read(nbt, world.getRegistryManager());
                world.addBlockEntity(restored);
                ChamberSessions.install(saved);
                context.waitAndRun(25, () -> {
                    var previous = ChamberSessions.gateway();
                    ChamberSessions.install(faultGateway);
                    try {
                        context.assertTrue(restored.chamberState() != ChamberState.ARMED, "真實 20 tick 刷新不得繞過故障");
                        ChamberControllerBlock.refreshState(world, frame.controllerPos());
                        context.assertEquals(0, starts[0], "重載及 20 tick 刷新仍不可啟動");
                        context.assertEquals(0, consumptions[0], "重載及週期刷新不得消耗 buff");
                        context.assertTrue(player.hasStatusEffect(ModEffects.QUANTUM_STATE), "故障前效果仍存在");
                        context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
                        context.assertTrue(returns[0] > 0, "門故障不得阻止安全返還");
                        context.assertEquals(ChamberPowerState.OFF, ChamberRegistryState.get(world.getServer()).registry().records().get(uuid).powerState(), "返還後照常 OFF");
                        context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                        context.assertEquals(0, starts[0], "單純復電不得解除故障");
                        context.assertTrue(useController(context, frame, player).isAccepted(), "完整成功開門解除故障");
                        assertDoors(context, frame, true);
                        context.assertEquals(0, starts[0], "成功開門尚未 sealed 不啟動");
                        context.assertTrue(useController(context, frame, player).isAccepted(), "修復後完整關門成功");
                        context.assertEquals(1, starts[0], "修復後只啟動一次");
                        context.assertEquals(1, consumptions[0], "僅修復後 backend 接獲合法啟動才消耗");
                    } finally {
                        ChamberSessions.install(previous);
                        world.getServer().getPlayerManager().remove(player);
                    }
                    context.complete();
                });
            } catch (RuntimeException | Error failure) {
                ChamberSessions.install(saved);
                world.getServer().getPlayerManager().remove(player);
                throw failure;
            }
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void native_power_enter_close_buff_return_repower_and_remove(TestContext context) {
        var frame = build(context, true);
        var world = context.getWorld();
        var player = participant(context, false);
        moveToController(player, frame);
        context.waitAndRun(2, () -> {
            var savedGateway = ChamberSessions.gateway();
            try {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                var controller = ChamberGameTestBuilder.controller(context);
                var uuid = controller.chamberUuid();
                context.assertTrue(uuid != null, "先供電空艙取得 UUID");
                var gateway = new RecordingGateway(context, controller, player.getUuid());
                ChamberSessions.install(gateway);
                var inside = context.getAbsolutePos(new BlockPos(7, 2, 7));
                player.refreshPositionAndAngles(inside.getX() + 0.5, inside.getY(), inside.getZ() + 0.5, 0, 0);
                context.assertTrue(useController(context, frame, player).isAccepted(), "入艙關門");
                context.assertEquals(0, gateway.starts, "缺藥水不能啟動");
                player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 3600));
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                state(context, ChamberState.ARMED, 11);
                context.assertEquals(1, gateway.starts, "持續高電位補 buff 啟動一次");
                context.assertTrue(player.hasStatusEffect(ModEffects.QUANTUM_STATE), "M1.2 不消耗效果");
                player.removeStatusEffect(ModEffects.QUANTUM_STATE);
                moveToController(player, frame);
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                state(context, ChamberState.ARMED, 11);
                context.assertEquals(1, gateway.starts, "活動 session 不因原艙空了重啟");
                gateway.returned = false;
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
                state(context, ChamberState.ARMED, 11);
                context.assertTrue(!world.removeBlock(frame.controllerPos(), false), "返還未完成不得拆除");
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                context.assertEquals(1, gateway.starts, "返還未完成復電不得另開 session");
                gateway.returned = true;
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
                state(context, ChamberState.INVALID, 0);
                var registry = ChamberRegistryState.get(world.getServer()).registry();
                context.assertEquals(ChamberPowerState.OFF, registry.records().get(uuid).powerState(), "明確返還後才 OFF");
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                context.assertEquals(uuid, controller.chamberUuid(), "未拆 Controller 復電沿用 UUID");
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
                context.assertTrue(registry.records().get(uuid).enabled(), "一般停電不變更 enabled");
                ChamberControllerLoadSyncQueue.enqueue(world, controller);
                var replacementPending = new ChamberControllerBlockEntity(controller.getPos(), controller.getCachedState());
                replacementPending.setWorld(world);
                ChamberControllerLoadSyncQueue.enqueue(world, replacementPending);
                context.assertTrue(!world.removeBlock(frame.controllerPos(), false), "enqueue 後 OFF 尚未重新協調，不得普通拆除");
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                context.assertTrue(world.removeBlock(frame.controllerPos(), false), "OFF 原生 removeBlock 成功");
                context.assertTrue(!registry.records().containsKey(uuid), "原生成功移除清 record");
                context.assertTrue(!ChamberLoadSyncTestAccess.hasPending(world.getServer(), controller), "成功移除立即清同 BE queue");
                context.assertTrue(ChamberLoadSyncTestAccess.hasPending(world.getServer(), replacementPending), "不得清除同座標另一 BE 的 entry");
                context.assertTrue(registry.findAt(DimensionRole.OVERWORLD, frame.controllerPos().south(3)).isEmpty(), "原生移除清索引");
            } finally {
                ChamberSessions.install(savedGateway);
                world.getServer().getPlayerManager().remove(player);
            }
            context.complete();
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void native_reloaded_off_blocks_ordinary_remove_before_held_high_sync(TestContext context) {
        reloadedOffRemainsProtected(context, false);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void native_reloaded_off_blocks_creative_attack_before_held_high_sync(TestContext context) {
        reloadedOffRemainsProtected(context, true);
    }

    private static void reloadedOffRemainsProtected(TestContext context, boolean creativeAttack) {
        var frame = build(context, true);
        var world = context.getWorld();
        var player = participant(context, false);
        player.changeGameMode(GameMode.CREATIVE);
        moveToController(player, frame);
        context.waitAndRun(2, () -> {
            try {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
                var original = ChamberGameTestBuilder.controller(context);
                var uuid = original.chamberUuid();
                var registry = ChamberRegistryState.get(world.getServer()).registry();
                var nbt = original.createNbt(world.getRegistryManager());
                context.assertEquals(ChamberPowerState.OFF, registry.records().get(uuid).powerState(), "已保存 OFF 前置條件");
                world.removeBlockEntity(frame.controllerPos());
                var restored = new ChamberControllerBlockEntity(frame.controllerPos(), original.getCachedState());
                restored.read(nbt, world.getRegistryManager());
                world.addBlockEntity(restored);
                world.setBlockState(frame.controllerPos().up(), Blocks.REDSTONE_BLOCK.getDefaultState(), 2);
                context.assertTrue(ChamberLoadSyncTestAccess.hasPending(world.getServer(), restored)
                        && world.isReceivingRedstonePower(frame.controllerPos()), "重載未協調但實際高位");
                if (creativeAttack) {
                    nativeAttack(context, frame, player);
                    context.assertTrue(world.getBlockState(frame.controllerPos()).isOf(ModBlocks.CHAMBER_CONTROLLER), "pending OFF 必須阻擋創造模式拆除");
                } else {
                    context.assertTrue(!world.removeBlock(frame.controllerPos(), false), "pending OFF 必須阻擋普通拆除");
                }
                context.assertEquals(uuid, restored.chamberUuid(), "pending 不變更 UUID");
                context.assertEquals(ChamberPowerState.OFF, registry.records().get(uuid).powerState(), "runtime gate 不改 persisted OFF");
                context.waitAndRun(2, () -> {
                    try {
                        context.assertEquals(ChamberPowerState.POWERED, registry.records().get(uuid).powerState(), "原生 queue 重讀高位");
                        context.assertTrue(!world.removeBlock(frame.controllerPos(), false), "高位協調完成仍保護");
                        context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
                        context.assertTrue(world.removeBlock(frame.controllerPos(), false), "真實低位與返還完成才解除");
                        context.assertTrue(!registry.records().containsKey(uuid), "成功拆除清 record");
                    } finally {
                        world.getServer().getPlayerManager().remove(player);
                    }
                    context.complete();
                });
            } catch (RuntimeException | Error failure) {
                world.getServer().getPlayerManager().remove(player);
                throw failure;
            }
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void native_door_commit_starts_once_after_all_twenty_five_cells(TestContext context) {
        var frame = build(context, true);
        var player = participant(context, true);
        context.waitAndRun(2, () -> {
            var saved = ChamberSessions.gateway();
            try {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                var gateway = new RecordingGateway(context, ChamberGameTestBuilder.controller(context), player.getUuid());
                gateway.reentrantRefresh = true;
                ChamberSessions.install(gateway);
                context.assertTrue(useController(context, frame, player).isAccepted(), "整面關門提交成功");
                context.assertEquals(1, gateway.starts, "整面門關閉後僅啟動一次");
                state(context, ChamberState.ARMED, 11);
                ChamberControllerBlock.refreshState(context.getWorld(), frame.controllerPos());
                context.assertEquals(1, gateway.starts, "持續高電位不重複啟動");
            } finally {
                ChamberSessions.install(saved);
                context.getWorld().getServer().getPlayerManager().remove(player);
            }
            context.complete();
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void off_cleanup_rejects_false_throw_wrong_be_and_same_block_refresh(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        attempt(context);
        var world = context.getWorld();
        var controller = ChamberGameTestBuilder.controller(context);
        var uuid = controller.chamberUuid();
        context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
        ChamberControllerBlock.refreshState(world, frame.controllerPos());
        var registry = ChamberRegistryState.get(world.getServer()).registry();
        context.assertTrue(!ChamberLifecycleService.mutateController(world, frame.controllerPos(), Blocks.AIR.getDefaultState(), () -> false), "false 原生移除不清理");
        try {
            ChamberLifecycleService.mutateController(world, frame.controllerPos(), Blocks.AIR.getDefaultState(), () -> { throw new IllegalStateException("預期移除失敗"); });
            throw new AssertionError("throw 必須保留");
        } catch (IllegalStateException expected) { }
        context.assertTrue(registry.records().containsKey(uuid), "false／throw 保留 record");
        context.assertTrue(!world.setBlockState(frame.controllerPos(), controller.getCachedState()), "相同狀態不視為移除");
        context.assertTrue(registry.records().containsKey(uuid), "同方塊刷新不清理");
        controller.setInstanceKind(ChamberInstanceKind.PROJECTION);
        context.assertTrue(world.removeBlock(frame.controllerPos(), false), "測試一般底層移除錯誤 BE");
        context.assertTrue(registry.records().containsKey(uuid), "錯誤 projection BE 不得取得原艙清理權");
        finish(context, player);
    }

    private static final class RecordingGateway implements ChamberSessionGateway {
        private final TestContext context;
        private final ChamberControllerBlockEntity controller;
        private final UUID participant;
        private Presence presence = Presence.NONE;
        private boolean returned = true;
        private int starts;
        private boolean reentrantRefresh;
        private RecordingGateway(TestContext context, ChamberControllerBlockEntity controller, UUID participant) {
            this.context = context;
            this.controller = controller;
            this.participant = participant;
        }
        @Override public Presence presence(net.minecraft.server.MinecraftServer server, UUID uuid) {
            context.assertTrue(server == context.getWorld().getServer() && uuid.equals(controller.chamberUuid()), "gateway 接收精確 server 與 UUID");
            return presence;
        }
        @Override public StartResult start(net.minecraft.server.world.ServerWorld world, ChamberControllerBlockEntity requested,
                                           java.util.List<UUID> participants) {
            context.assertTrue(world == context.getWorld() && requested == controller, "啟動接收原 world 與 BE 實例");
            context.assertEquals(java.util.List.of(participant), participants, "啟動接收完整參與者 UUID");
            assertDoors(context, new ChamberFrame(controller.getPos(), controller.getCachedState().get(ChamberControllerBlock.FACING)), false);
            context.assertEquals(ChamberPowerState.POWERED, ChamberRegistryState.get(world.getServer()).registry()
                    .records().get(controller.chamberUuid()).powerState(), "啟動前已提交保護");
            starts++;
            if (starts == 1 && reentrantRefresh) ChamberControllerBlock.refreshState(world, controller.getPos());
            presence = Presence.ACTIVE;
            return StartResult.STARTED;
        }
        @Override public boolean returnToOrigin(net.minecraft.server.world.ServerWorld world, ChamberControllerBlockEntity requested) {
            context.assertTrue(world == context.getWorld() && requested == controller, "返還接收原艙實例");
            context.assertEquals(ChamberPowerState.RETURNING, ChamberRegistryState.get(world.getServer()).registry()
                    .records().get(controller.chamberUuid()).powerState(), "返還前先提交 RETURNING");
            if (returned) presence = Presence.NONE;
            return returned;
        }
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void native_lever_powers_empty_open_chamber_before_entry(TestContext context) {
        var frame = build(context, true);
        var lever = ChamberGameTestBuilder.CONTROLLER.north();
        context.setBlockState(lever, Blocks.LEVER.getDefaultState()
                .with(LeverBlock.FACE, BlockFace.WALL).with(LeverBlock.FACING, Direction.NORTH));
        var operator = participant(context, false);
        moveToController(operator, frame);
        context.waitAndRun(2, () -> {
            context.assertTrue(new ChamberOccupantService().findParticipants(context.getWorld(), frame).isEmpty(), "供電時艙內零人");
            context.useBlock(lever, operator);
            var uuid = ChamberGameTestBuilder.controller(context).chamberUuid();
            context.assertTrue(uuid != null, "有效開門空艙經原生拉桿供電即取得 UUID");
            context.assertEquals(ChamberPowerState.POWERED,
                    ChamberRegistryState.get(context.getWorld().getServer()).registry().records().get(uuid).powerState(), "先提交供電保護");
            context.assertTrue(!context.getWorld().setBlockState(ChamberGeometry.localToWorld(frame, 0, 3, 3), Blocks.STONE.getDefaultState()), "進人前已禁止普通修改");
            state(context, ChamberState.IDLE, 3);
            finish(context, operator);
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void own_registered_maintenance_callback_does_not_force_distant_unloaded_chunk(TestContext context) {
        var player = participant(context, false);
        var world = context.getWorld();
        var distant = new BlockPos(1_000_000, world.getBottomY() + 10, 1_000_000);
        context.assertTrue(!world.isChunkLoaded(distant), "遠距離目標 chunk 起初未載入");
        context.assertTrue(!player.canInteractWithBlockAt(distant, 1.0), "遠距離目標確實超出原生 reach");
        // 只測真實已註冊的模組 callback；Fabric router 基線會自行查詢遠端方塊，這不是原生端到端 noForce 證據。
        var eventResult = maintenanceCallback().interact(player, world, Hand.MAIN_HAND, distant, Direction.NORTH);
        context.assertEquals(ActionResult.PASS, eventResult, "遠距離 callback 回 PASS");
        context.assertTrue(!world.isChunkLoaded(distant), "模組 callback 本身不得強載 chunk");
        finish(context, player);
    }

    private static AttackBlockCallback maintenanceCallback() {
        try {
            var field = AttackBlockCallback.EVENT.getClass().getDeclaredField("handlers");
            field.setAccessible(true);
            for (var handler : (AttackBlockCallback[]) field.get(AttackBlockCallback.EVENT)) {
                if (handler.getClass().getNestHost() == ChamberMaintenanceInteraction.class) return handler;
            }
            throw new AssertionError("Origin 維護 callback 尚未註冊");
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("無法讀取真實事件監聽器", exception);
        }
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void native_empty_hands_sneaking_disables_without_shell_and_offhand_does_not_toggle_twice(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        context.assertTrue(attempt(context).accepted(), "維護 fixture 已註冊");
        var registry = ChamberRegistryState.get(context.getWorld().getServer()).registry();
        var controller = ChamberGameTestBuilder.controller(context);
        var uuid = controller.chamberUuid();
        ChamberProtectionService.get().authorizedMutation(() -> context.getWorld().removeBlock(frame.controllerPos().west(3), false));
        player.setSneaking(true);
        context.assertTrue(nativeUse(context, frame, player, Hand.MAIN_HAND).isAccepted(), "破損 shell 仍可停用");
        context.assertTrue(!registry.records().get(uuid).enabled(), "雙空手蹲下切換為停用");
        state(context, ChamberState.INVALID, 0);
        nativeUse(context, frame, player, Hand.OFF_HAND);
        context.assertTrue(!registry.records().get(uuid).enabled(), "off-hand 不重複切換");
        context.assertTrue(!context.getWorld().setBlockState(ChamberGeometry.localToWorld(frame, 0, 3, 3), Blocks.STONE.getDefaultState()), "停用仍保護艙體");
        finish(context, player);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void native_sneaking_item_placement_and_spectator_preserve_enabled(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        attempt(context);
        var registry = ChamberRegistryState.get(context.getWorld().getServer()).registry();
        var uuid = ChamberGameTestBuilder.controller(context).chamberUuid();
        player.setSneaking(true);
        player.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.LEVER));
        context.assertTrue(nativeUse(context, frame, player, Hand.MAIN_HAND).isAccepted(), "持物蹲下走原生放置");
        context.assertTrue(context.getWorld().getBlockState(frame.controllerPos().north()).isOf(Blocks.LEVER), "拉桿實際放置");
        context.assertTrue(registry.records().get(uuid).enabled(), "持物不切換 enabled");
        player.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
        player.setStackInHand(Hand.OFF_HAND, new ItemStack(Items.COMPARATOR));
        nativeUse(context, frame, player, Hand.MAIN_HAND);
        context.assertTrue(registry.records().get(uuid).enabled(), "副手持物不切換");
        player.setStackInHand(Hand.OFF_HAND, ItemStack.EMPTY);
        player.changeGameMode(GameMode.SPECTATOR);
        nativeUse(context, frame, player, Hand.MAIN_HAND);
        context.assertTrue(registry.records().get(uuid).enabled(), "旁觀者不得維護");
        finish(context, player);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void native_reenable_held_high_arms_and_disabled_door_still_works(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        attempt(context);
        player.setSneaking(true);
        nativeUse(context, frame, player, Hand.MAIN_HAND);
        state(context, ChamberState.INVALID, 0);
        player.setSneaking(false);
        context.assertTrue(nativeUse(context, frame, player, Hand.MAIN_HAND).isAccepted(), "停用仍可開門");
        assertDoors(context, frame, true);
        nativeUse(context, frame, player, Hand.MAIN_HAND);
        assertDoors(context, frame, false);
        context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
        state(context, ChamberState.INVALID, 0);
        player.setSneaking(true);
        nativeUse(context, frame, player, Hand.MAIN_HAND);
        state(context, ChamberState.ARMED, 11);
        var controller = ChamberGameTestBuilder.controller(context);
        context.assertTrue(controller.wasPowered() && controller.powerInitialized(), "重新啟用同步實際高電位");
        context.getWorld().updateNeighborsAlways(frame.controllerPos().up(), Blocks.REDSTONE_BLOCK);
        state(context, ChamberState.ARMED, 11);
        finish(context, player);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void native_creative_attack_dismantles_only_off_origin_and_releases_volume(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        attempt(context);
        var controller = ChamberGameTestBuilder.controller(context);
        var uuid = controller.chamberUuid();
        var registry = ChamberRegistryState.get(context.getWorld().getServer()).registry();
        moveToController(player, frame);
        nativeAttack(context, frame, player);
        context.assertTrue(context.getWorld().getBlockState(frame.controllerPos()).isOf(ModBlocks.CHAMBER_CONTROLLER), "啟用中不能左鍵拆除");
        player.setSneaking(true);
        nativeUse(context, frame, player, Hand.MAIN_HAND);
        context.assertTrue(!registry.records().get(uuid).enabled(), "拆除前先停用");
        nativeAttack(context, frame, player);
        context.assertTrue(context.getWorld().getBlockState(frame.controllerPos()).isOf(ModBlocks.CHAMBER_CONTROLLER), "停用但高電位仍不可拆除");
        context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
        ChamberControllerBlock.refreshState(context.getWorld(), frame.controllerPos());
        context.assertEquals(ChamberPowerState.OFF, registry.records().get(uuid).powerState(), "斷電返還完成");
        nativeAttack(context, frame, player);
        context.assertTrue(context.getWorld().getBlockState(frame.controllerPos()).isAir(), "Controller 真正移除為 air");
        context.assertTrue(controller.isRemoved(), "原 BE 已 removed");
        context.assertTrue(!registry.records().containsKey(uuid), "成功後移除 record");
        var bounds = ChamberGeometry.bounds(frame);
        for (int x = bounds.getMinX(); x <= bounds.getMaxX(); x++) for (int z = bounds.getMinZ(); z <= bounds.getMaxZ(); z++) {
            context.assertTrue(registry.findAt(DimensionRole.OVERWORLD, new BlockPos(x, bounds.getMinY(), z)).isEmpty(), "全部 bounds 無 ghost 保護");
        }
        var shell = ChamberGeometry.localToWorld(frame, 0, 3, 3);
        context.assertTrue(context.getWorld().setBlockState(shell, Blocks.STONE.getDefaultState()), "普通外殼修改恢復");
        context.assertTrue(shellCellAt(context, frame.controllerPos().west(3)), "不自動拆其他 shell");
        context.getWorld().setBlockState(shell, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
        context.getWorld().setBlockState(frame.controllerPos(), ModBlocks.CHAMBER_CONTROLLER.getDefaultState()
                .with(ChamberControllerBlock.FACING, frame.outwardFacing()));
        var interior = context.getAbsolutePos(new BlockPos(7, 2, 7));
        player.refreshPositionAndAngles(interior.getX() + 0.5, interior.getY(), interior.getZ() + 0.5, 0, 0);
        assertDraft(context, frame);
        context.waitAndRun(25, () -> {
            assertDraft(context, frame);
            context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
            state(context, ChamberState.ARMED, 11);
            context.assertTrue(!ChamberGameTestBuilder.controller(context).chamberUuid().equals(uuid), "同位置重建需新 edge 與新 UUID");
            finish(context, player);
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void native_attack_rejects_survival_projection_mismatch_and_distant_player(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        attempt(context);
        var controller = ChamberGameTestBuilder.controller(context);
        var uuid = controller.chamberUuid();
        var registry = ChamberRegistryState.get(context.getWorld().getServer()).registry();
        new ChamberLifecycleService(registry).setEnabled(uuid, false);
        moveToController(player, frame);
        // M9 T6 Step 0（spec 第 13 節、plan 4.1）：這一段的情境是「有電或還沒核對」——停用只寫 registry、不觸發協調，Controller 仍有紅石輸入、power state 仍是 POWERED，
        // 所以生存攻擊不拆除（斷言不改）。OFF、已核對時的生存拆除另見 m9_survival_dismantle_controller。
        player.changeGameMode(GameMode.SURVIVAL);
        nativeAttack(context, frame, player);
        assertOriginRemains(context, frame, uuid);
        player.changeGameMode(GameMode.CREATIVE);
        controller.setInstanceKind(ChamberInstanceKind.PROJECTION);
        nativeAttack(context, frame, player);
        assertOriginRemains(context, frame, uuid);
        controller.setInstanceKind(ChamberInstanceKind.ORIGIN);
        controller.setChamberUuid(UUID.randomUUID());
        nativeAttack(context, frame, player);
        assertOriginRemains(context, frame, uuid);
        controller.setChamberUuid(uuid);
        player.refreshPositionAndAngles(frame.controllerPos().getX() + 100, frame.controllerPos().getY(), frame.controllerPos().getZ(), 0, 0);
        nativeAttack(context, frame, player);
        assertOriginRemains(context, frame, uuid);
        finish(context, player);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void maintenance_adapter_rejects_wrong_be_world_facing_removed_uuid_and_projection(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        attempt(context);
        var world = context.getWorld();
        var controller = ChamberGameTestBuilder.controller(context);
        var uuid = controller.chamberUuid();
        var registry = ChamberRegistryState.get(world.getServer()).registry();
        var original = registry.records().get(uuid);
        var nether = world.getServer().getWorld(World.NETHER);
        context.assertTrue(!ChamberMaintenanceInteraction.toggleEnabled(nether, frame.controllerPos(), player).isAccepted(), "錯誤世界拒絕");
        controller.setWorld(nether);
        context.assertTrue(!ChamberMaintenanceInteraction.toggleEnabled(world, frame.controllerPos(), player).isAccepted(), "BE world 身分錯誤拒絕");
        controller.setWorld(world);
        var cached = controller.getCachedState();
        controller.setCachedState(cached.with(ChamberControllerBlock.FACING, Direction.SOUTH));
        context.assertTrue(!ChamberMaintenanceInteraction.toggleEnabled(world, frame.controllerPos(), player).isAccepted(), "BE cached facing 錯誤拒絕");
        controller.setCachedState(cached);
        controller.markRemoved();
        context.assertTrue(!ChamberMaintenanceInteraction.toggleEnabled(world, frame.controllerPos(), player).isAccepted(), "removed BE 拒絕");
        controller.cancelRemoval();
        controller.setChamberUuid(null);
        context.assertTrue(!ChamberMaintenanceInteraction.toggleEnabled(world, frame.controllerPos(), player).isAccepted(), "已註冊位置缺 UUID 拒絕");
        controller.setChamberUuid(uuid);
        controller.setInstanceKind(ChamberInstanceKind.PROJECTION);
        context.assertTrue(!ChamberMaintenanceInteraction.toggleEnabled(world, frame.controllerPos(), player).isAccepted(), "Projection 維護拒絕");
        controller.setInstanceKind(ChamberInstanceKind.ORIGIN);
        context.assertEquals(original, registry.records().get(uuid), "所有拒絕保留原紀錄");
        context.assertTrue(!world.removeBlock(frame.controllerPos(), false), "所有拒絕保留保護");
        finish(context, player);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void exact_target_scope_rejects_other_cell_and_world_restores_nested_scope_and_throw(TestContext context) {
        var frame = build(context, false);
        registerEligibleFixture(context);
        var protection = ChamberProtectionService.get();
        var world = context.getWorld();
        var target = frame.controllerPos();
        var other = ChamberGeometry.localToWorld(frame, 0, 3, 3);
        var nether = world.getServer().getWorld(World.NETHER);
        ChamberRegistryState.get(world.getServer()).registry().registerOrigin(World.NETHER.getValue(), DimensionRole.NETHER, frame);
        protection.authorizedMutation(world, target, () -> {
            context.assertTrue(!world.setBlockState(other, Blocks.STONE.getDefaultState()), "target scope 不授權另一格");
            context.assertTrue(!protection.mayMutate(nether, target), "不同 world identity 不授權");
            protection.authorizedMutation(world, other, () -> {
                context.assertTrue(protection.mayMutate(world, other), "巢狀目標可寫入");
                context.assertTrue(!protection.mayMutate(world, target), "內層取代外層 scope");
                return true;
            });
            context.assertTrue(protection.mayMutate(world, target), "內層結束恢復外層 scope");
            context.assertTrue(!protection.mayMutate(world, other), "外層不洩漏內層授權");
            try {
                protection.authorizedMutation(world, other, () -> { throw new IllegalStateException("巢狀預期例外"); });
            } catch (IllegalStateException expected) { }
            context.assertTrue(protection.mayMutate(world, target), "巢狀 throw 後恢復外層 target");
            context.assertTrue(!protection.mayMutate(world, other), "巢狀 throw 不洩漏授權");
            return true;
        });
        try {
            protection.authorizedMutation(world, target, () -> { throw new IllegalStateException("預期例外"); });
        } catch (IllegalStateException expected) { }
        context.assertTrue(!world.removeBlock(target, false), "throw 後一般移除仍受保護");
        context.assertTrue(protection.authorizedMutation(world, target, () -> world.removeBlock(target, false)), "精確授權可移除目標 C");
        context.complete();
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void native_draft_maintenance_does_not_register_and_creative_break_remains_vanilla(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        player.setSneaking(true);
        nativeUse(context, frame, player, Hand.MAIN_HAND);
        assertDraft(context, frame);
        moveToController(player, frame);
        nativeAttack(context, frame, player);
        context.assertTrue(context.getWorld().getBlockState(frame.controllerPos()).isAir(), "未註冊草稿保留原生 Creative 破壞");
        finish(context, player);
    }

    private static ActionResult nativeUse(TestContext context, ChamberFrame frame, ServerPlayerEntity player, Hand hand) {
        var pos = frame.controllerPos();
        return player.interactionManager.interactBlock(player, context.getWorld(), player.getStackInHand(hand), hand,
                new BlockHitResult(Vec3d.ofCenter(pos), Direction.NORTH, pos, false));
    }

    private static void nativeAttack(TestContext context, ChamberFrame frame, ServerPlayerEntity player) {
        player.interactionManager.processBlockBreakingAction(frame.controllerPos(),
                PlayerActionC2SPacket.Action.START_DESTROY_BLOCK, Direction.NORTH, context.getWorld().getTopY(), 0);
    }

    private static void moveToController(ServerPlayerEntity player, ChamberFrame frame) {
        var pos = frame.controllerPos();
        player.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY() - 1, pos.getZ() - 2, 0, 0);
    }

    private static void assertOriginRemains(TestContext context, ChamberFrame frame, UUID uuid) {
        context.assertTrue(context.getWorld().getBlockState(frame.controllerPos()).isOf(ModBlocks.CHAMBER_CONTROLLER), "拒絕不得移除 Controller");
        context.assertTrue(ChamberRegistryState.get(context.getWorld().getServer()).registry().records().containsKey(uuid), "拒絕保留 record");
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void unpowered_draft_waits_for_native_lever_and_falling_power_unlocks(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        ChamberControllerBlock.refreshState(context.getWorld(), frame.controllerPos());
        state(context, ChamberState.INVALID, 0);
        assertDraft(context, frame);
        context.assertTrue(useController(context, frame, player).isAccepted(), "草稿可開門");
        state(context, ChamberState.INVALID, 0);
        assertDraft(context, frame);
        context.assertTrue(useController(context, frame, player).isAccepted(), "草稿可關門");
        assertDraft(context, frame);
        var lever = ChamberGameTestBuilder.CONTROLLER.north();
        context.setBlockState(lever, Blocks.LEVER.getDefaultState()
                .with(LeverBlock.FACE, BlockFace.WALL).with(LeverBlock.FACING, Direction.NORTH));
        context.waitAndRun(25, () -> {
            state(context, ChamberState.INVALID, 0);
            assertDraft(context, frame);
            context.useBlock(lever, player);
            state(context, ChamberState.ARMED, 11);
            var controller = ChamberGameTestBuilder.controller(context);
            context.assertTrue(controller.chamberUuid() != null, "真正拉桿 edge 才配發 UUID");
            var record = ChamberRegistryState.get(context.getWorld().getServer()).registry()
                    .findOrigin(context.getWorld().getRegistryKey().getValue(), DimensionRole.OVERWORLD, frame).orElseThrow();
            context.assertEquals(controller.chamberUuid(), record.chamberUuid(), "BE 與 record UUID 相同");
            player.removeStatusEffect(ModEffects.QUANTUM_STATE);
            context.useBlock(lever, player);
            context.assertTrue(context.getWorld().setBlockState(ChamberGeometry.localToWorld(frame, 0, 3, 3),
                    Blocks.STONE.getDefaultState()), "斷電返還後原艙允許普通修改");
            finish(context, player);
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void zero_participant_power_registers_without_arming(TestContext context) {
        rejectedDraftPulse(context, false, false, false, false);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void unbuffed_power_registers_without_arming(TestContext context) {
        rejectedDraftPulse(context, false, true, false, false);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void open_door_power_registers_without_arming(TestContext context) {
        rejectedDraftPulse(context, true, true, true, false);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void invalid_shell_pulse_does_not_register(TestContext context) {
        rejectedDraftPulse(context, false, true, true, true);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void unknown_existing_uuid_is_not_treated_as_draft(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        UUID unknown = UUID.randomUUID();
        ChamberGameTestBuilder.controller(context).setChamberUuid(unknown);
        context.waitAndRun(2, () -> {
            context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
            state(context, ChamberState.INVALID, 0);
            context.assertEquals(unknown, ChamberGameTestBuilder.controller(context).chamberUuid(), "不得覆寫未知 UUID");
            context.assertTrue(ChamberRegistryState.get(context.getWorld().getServer()).registry()
                    .findAt(DimensionRole.OVERWORLD, frame.controllerPos()).isEmpty(), "身分拒絕不得註冊");
            finish(context, player);
        });
    }

    private static void rejectedDraftPulse(TestContext context, boolean open, boolean hasPlayer,
            boolean buffed, boolean missingShell) {
        var frame = ChamberGameTestBuilder.build(context, open, Direction.NORTH, missingShell);
        var player = hasPlayer ? participant(context, buffed) : null;
        context.waitAndRun(2, () -> {
            context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
            context.assertTrue(ChamberGameTestBuilder.controller(context).chamberState() != ChamberState.ARMED,
                    "條件不足不得 ARMED");
            if (missingShell) assertDraft(context, frame);
            else context.assertTrue(ChamberGameTestBuilder.controller(context).chamberUuid() != null, "有效 shell 先註冊");
            context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
            if (missingShell) assertDraft(context, frame);
            else context.assertEquals(ChamberPowerState.OFF, ChamberRegistryState.get(context.getWorld().getServer()).registry()
                    .records().get(ChamberGameTestBuilder.controller(context).chamberUuid()).powerState(), "低電位保留 UUID 並解除保護");
            if (player == null) context.complete(); else finish(context, player);
        });
    }

    private static void assertDraft(TestContext context, ChamberFrame frame) {
        context.assertTrue(ChamberGameTestBuilder.controller(context).chamberUuid() == null, "預覽不得配發 UUID");
        context.assertTrue(ChamberRegistryState.get(context.getWorld().getServer()).registry()
                .findOrigin(context.getWorld().getRegistryKey().getValue(), DimensionRole.OVERWORLD, frame).isEmpty(),
                "預覽不得註冊");
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void controller_interaction_toggles_all_cells_and_rearms_after_commit(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        attempt(context);
        context.waitAndRun(2, () -> {
            try {
                var shell = ChamberGeometry.localToWorld(frame, 0, 3, 3);
                context.assertTrue(!context.getWorld().setBlockState(shell, Blocks.STONE.getDefaultState()), "互動前一般受保護寫入被拒絕");
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                state(context, ChamberState.ARMED, 11);
                context.assertTrue(useController(context, frame, player).isAccepted(), "Controller 原生互動必須成功");
                assertDoors(context, frame, true);
                state(context, ChamberState.IDLE, 3);
                context.assertTrue(!context.getWorld().setBlockState(shell, Blocks.STONE.getDefaultState()), "開門後授權不得洩漏");
                context.assertTrue(useController(context, frame, player).isAccepted(), "Controller 可再次關門");
                assertDoors(context, frame, false);
                state(context, ChamberState.ARMED, 11);
                context.getWorld().updateNeighborsAlways(frame.controllerPos().up(), Blocks.REDSTONE_BLOCK);
                state(context, ChamberState.ARMED, 11);
                context.assertTrue(!context.getWorld().setBlockState(shell, Blocks.STONE.getDefaultState()), "關門後一般受保護寫入仍被拒絕");
                context.assertTrue(shellCellAt(context, shell), "受保護外殼不變");
                context.complete();
            } finally {
                context.getWorld().getServer().getPlayerManager().remove(player);
            }
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void controller_interaction_uses_its_east_facing(TestContext context) {
        var frame = ChamberGameTestBuilder.build(context, false, Direction.EAST, false);
        var player = participant(context, true);
        try {
            context.assertTrue(useController(context, frame, player).isAccepted(), "東向 Controller 原生互動必須成功");
            assertDoors(context, frame, true);
            context.complete();
        } finally {
            context.getWorld().getServer().getPlayerManager().remove(player);
        }
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void controller_interaction_rejects_missing_shell_without_door_changes(TestContext context) {
        var frame = ChamberGameTestBuilder.build(context, false, Direction.NORTH, true);
        assertRejectedController(context, frame);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void controller_interaction_rejects_mixed_door_without_partial_changes(TestContext context) {
        var frame = build(context, false);
        context.getWorld().setBlockState(frame.controllerPos().down(), ModBlocks.QUANTUM_BULKHEAD.getDefaultState().with(QuantumBulkheadBlock.OPEN, true));
        assertRejectedController(context, frame);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void controller_interaction_rejects_missing_door_without_partial_changes(TestContext context) {
        var frame = build(context, false);
        context.getWorld().setBlockState(frame.controllerPos().down(), Blocks.AIR.getDefaultState());
        assertRejectedController(context, frame);
    }

    private static ActionResult useController(TestContext context, ChamberFrame frame, ServerPlayerEntity player) {
        var pos = frame.controllerPos();
        return context.getWorld().getBlockState(pos).onUse(context.getWorld(), player,
                new BlockHitResult(Vec3d.ofCenter(pos), frame.outwardFacing(), pos, false));
    }

    private static void assertDoors(TestContext context, ChamberFrame frame, boolean open) {
        for (int x = -2; x <= 2; x++) for (int y = -5; y <= -1; y++) {
            var pos = frame.controllerPos().offset(frame.outwardFacing().rotateYCounterclockwise(), x).add(0, y, 0);
            var cell = context.getWorld().getBlockState(pos);
            context.assertTrue(cell.isOf(ModBlocks.QUANTUM_BULKHEAD) && cell.get(QuantumBulkheadBlock.OPEN) == open,
                    "整面 25 格門狀態必須一致：" + pos.toShortString());
        }
    }

    private static void assertRejectedController(TestContext context, ChamberFrame frame) {
        var before = new java.util.LinkedHashMap<BlockPos, net.minecraft.block.BlockState>();
        for (int x = -2; x <= 2; x++) for (int y = -5; y <= -1; y++) {
            var pos = frame.controllerPos().add(x, y, 0);
            before.put(pos, context.getWorld().getBlockState(pos));
        }
        var player = participant(context, true);
        try {
            context.assertEquals(useController(context, frame, player), ActionResult.FAIL, "無效 shell／門格必須回傳失敗");
            before.forEach((pos, original) -> context.assertEquals(context.getWorld().getBlockState(pos), original, "拒絕互動不得部分寫門格"));
            context.complete();
        } finally {
            context.getWorld().getServer().getPlayerManager().remove(player);
        }
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void unloaded_chunk_entry_is_dropped_without_loading_it(TestContext context) {
        var world = context.getWorld();
        BlockPos pos = context.getAbsolutePos(new BlockPos(4096, 3, 4096));
        context.assertTrue(world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4) == null, "測試前 chunk 未載入");
        var detached = new ChamberControllerBlockEntity(pos, ModBlocks.CHAMBER_CONTROLLER.getDefaultState());
        detached.setWorld(world);
        var receipts = ChamberLoadSyncTestAccess.observe(world, detached);
        ChamberControllerLoadSyncQueue.enqueue(world, detached);
        context.waitAndRun(2, () -> {
            try (receipts) {
                context.assertTrue(world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4) == null, "queue 不得強載 chunk");
                context.assertTrue(!detached.powerInitialized(), "未載入 chunk 的 BE 不得同步");
                context.assertTrue(!ChamberLoadSyncTestAccess.hasPending(world.getServer(), detached), "未載入 chunk 的 entry 已丟棄");
                context.assertEquals(receipts.outcomes(), List.of(ChamberLoadSyncOutcome.REQUEUED_NOT_DUE,
                        ChamberLoadSyncOutcome.DROPPED_NO_FULL_CHUNK), "必須由未 FULL 分支丟棄");
            }
            context.complete();
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void replaced_entity_is_not_synced_by_an_older_queue_entry(TestContext context) {
        BlockPos pos = new BlockPos(7, 3, 7);
        var world = context.getWorld();
        world.setBlockState(context.getAbsolutePos(pos.up()), Blocks.REDSTONE_BLOCK.getDefaultState(), 2);
        context.setBlockState(pos, ModBlocks.CHAMBER_CONTROLLER);
        var original = (ChamberControllerBlockEntity) context.getBlockEntity(pos);
        var receipts = ChamberLoadSyncTestAccess.observe(world, original);
        context.waitAndRun(1, () -> {
            world.removeBlockEntity(context.getAbsolutePos(pos));
            var replacement = new ChamberControllerBlockEntity(context.getAbsolutePos(pos), original.getCachedState());
            replacement.setPowerInitialized(true);
            world.addBlockEntity(replacement);
            // 即使舊物件的 removed flag 已被清除，也必須由 current BE identity 排除它。
            original.cancelRemoval();
            context.waitAndRun(1, () -> {
                try (receipts) {
                    context.assertTrue(!replacement.wasPowered(), "舊 entry 不得提前同步替代 BE");
                    context.assertTrue(!ChamberLoadSyncTestAccess.hasPending(world.getServer(), original), "舊 identity entry 已丟棄");
                    context.assertTrue(ChamberLoadSyncTestAccess.hasPending(world.getServer(), replacement), "新 entry 要等自己的 due tick");
                    context.assertEquals(receipts.outcomes(), List.of(ChamberLoadSyncOutcome.REQUEUED_NOT_DUE,
                            ChamberLoadSyncOutcome.DROPPED_REPLACED_BE), "必須辨識 current BE identity 不符");
                }
            });
            context.waitAndRun(2, () -> {
                context.assertTrue(replacement.wasPowered(), "新 BE 在自己的 due tick 才同步");
                context.assertTrue(!original.powerInitialized(), "不得同步舊物件");
                context.assertTrue(!ChamberLoadSyncTestAccess.hasPending(world.getServer(), replacement), "新 entry 已完成並釋放");
                context.complete();
            });
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void reload_sync_is_not_delayed_by_existing_periodic_block_tick(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        context.waitAndRun(3, () -> {
            var original = ChamberGameTestBuilder.controller(context);
            context.assertTrue(original.powerInitialized(), "第一次載入同步已完成");
            context.assertTrue(context.getWorld().getBlockTickScheduler().isQueued(frame.controllerPos(), ModBlocks.CHAMBER_CONTROLLER), "20 tick periodic refresh 已存在");
            context.getWorld().setBlockState(frame.controllerPos().up(), Blocks.REDSTONE_BLOCK.getDefaultState(), 2);
            original.setChamberState(ChamberState.READY);
            var nbt = original.createNbt(context.getWorld().getRegistryManager());
            nbt.putBoolean("WasPowered", false);
            nbt.putBoolean("PowerInitialized", true);
            context.getWorld().removeBlockEntity(frame.controllerPos());
            var restored = new ChamberControllerBlockEntity(frame.controllerPos(), original.getCachedState());
            restored.read(nbt, context.getWorld().getRegistryManager());
            context.getWorld().addBlockEntity(restored);
            context.assertTrue(!restored.wasPowered(), "本 tick 不可立即 sync");
            context.waitAndRun(2, () -> {
                context.assertTrue(restored.wasPowered(), "既有 periodic tick 不得把 load sync 延後到20 ticks");
                state(context, ChamberState.ARMED, 11);
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                state(context, ChamberState.ARMED, 11);
                finish(context, player);
            });
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void removed_controller_load_tick_does_not_touch_old_entity(TestContext context) {
        BlockPos pos = new BlockPos(7, 3, 7);
        context.setBlockState(pos, ModBlocks.CHAMBER_CONTROLLER);
        var oldController = (ChamberControllerBlockEntity) context.getBlockEntity(pos);
        context.assertTrue(!oldController.powerInitialized(), "load 不可在同一 tick 同步");
        context.removeBlock(pos);
        context.waitAndRun(2, () -> {
            context.assertTrue(oldController.isRemoved(), "舊 controller 已移除");
            context.assertTrue(!oldController.powerInitialized(), "不得同步已移除的 BE");
            context.assertTrue(context.getBlockState(pos).isAir(), "移除後保持 air");
            context.assertTrue(!ChamberLoadSyncTestAccess.hasPending(context.getWorld().getServer(), oldController), "queue 必須釋放已移除的 BE");
            context.complete();
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void replaced_controller_load_tick_does_not_touch_replacement_entity(TestContext context) {
        BlockPos pos = new BlockPos(7, 3, 7);
        context.setBlockState(pos, ModBlocks.CHAMBER_CONTROLLER);
        var oldController = (ChamberControllerBlockEntity) context.getBlockEntity(pos);
        context.setBlockState(pos, Blocks.CHEST);
        var replacement = context.getBlockEntity(pos);
        context.waitAndRun(2, () -> {
            context.assertTrue(oldController.isRemoved() && !oldController.powerInitialized(), "不得同步被替換的 controller");
            context.assertTrue(context.getBlockEntity(pos) == replacement && !replacement.isRemoved(), "替代 chest BE 保持原身分");
            context.assertTrue(!ChamberLoadSyncTestAccess.hasPending(context.getWorld().getServer(), oldController), "queue 必須釋放已替換的 BE");
            context.complete();
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void controller_load_and_periodic_refresh_read_actual_power_and_arm(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        var controller = ChamberGameTestBuilder.controller(context);
        ChamberProtectionService.get().authorizedMutation(() -> context.getWorld().setBlockState(
                controller.getPos().up(), Blocks.REDSTONE_BLOCK.getDefaultState(), 2));
        controller.setChamberState(ChamberState.READY);
        controller.setWasPowered(false);
        controller.setPowerInitialized(true);
        context.assertTrue(!controller.wasPowered(), "callback 不可同步當前 tick");
        context.waitAndRun(2, () -> {
            context.assertTrue(controller.powerInitialized() && controller.wasPowered(), "下一個 block tick 同步 held-high");
            state(context, ChamberState.ARMED, 11);
            context.assertTrue(controller.chamberUuid() != null, "載入時高電位可註冊");
            // 故意讓快取偏離世界電位，後續有限週期刷新必須再次讀取真實電位。
            controller.setWasPowered(false);
        });
        context.waitAndRun(25, () -> {
            context.assertTrue(controller.powerInitialized() && controller.wasPowered(), "一般 refresh 仍讀真實電位");
            state(context, ChamberState.ARMED, 11);
            finish(context, player);
        });
    }

    private static ChamberFrame build(TestContext context, boolean open) {
        return ChamberGameTestBuilder.build(context, open, Direction.NORTH, false);
    }

    private static ServerPlayerEntity participant(TestContext context, boolean buffed) {
        return participant(context, buffed, null);
    }

    private static ServerPlayerEntity participant(TestContext context, boolean buffed,
            List<ParticleS2CPacket> particles) {
        // Vanilla helper 將 isSpectator 固定為 false；此處使用未覆寫的真實 ServerPlayerEntity。
        UUID uuid = UUID.randomUUID();
        var data = ConnectedClientData.createDefault(new GameProfile(uuid, "m1-" + uuid.toString().substring(0, 8)), false);
        var player = new ServerPlayerEntity(context.getWorld().getServer(), context.getWorld(), data.gameProfile(), data.syncedOptions());
        var connection = new ClientConnection(NetworkSide.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        if (particles != null) channel.pipeline().addLast(new ChannelOutboundHandlerAdapter() {
            @Override public void write(ChannelHandlerContext channelContext, Object message,
                                        ChannelPromise promise) throws Exception {
                if (message instanceof ParticleS2CPacket particle) particles.add(particle);
                super.write(channelContext, message, promise);
            }
        });
        context.getWorld().getServer().getPlayerManager().onPlayerConnect(connection, player, data);
        player.changeGameMode(GameMode.CREATIVE);
        BlockPos pos = context.getAbsolutePos(new BlockPos(7, 2, 7));
        player.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        player.setNoGravity(true);
        if (buffed) player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 3600));
        return player;
    }

    private static void finish(TestContext context, ServerPlayerEntity... players) {
        for (ServerPlayerEntity player : players) context.getWorld().getServer().getPlayerManager().remove(player);
        context.complete();
    }

    private static ArmAttemptResult attempt(TestContext context) {
        var result = new ChamberActivationService().attemptArm(context.getWorld(), ChamberGameTestBuilder.controller(context));
        if (result.accepted()) {
            context.getWorld().setBlockState(context.getAbsolutePos(ChamberGameTestBuilder.CONTROLLER.up()), Blocks.REDSTONE_BLOCK.getDefaultState(), 2);
            ChamberControllerBlock.refreshState(context.getWorld(), context.getAbsolutePos(ChamberGameTestBuilder.CONTROLLER));
        }
        return result;
    }

    private static void registerEligibleFixture(TestContext context) {
        var player = participant(context, true);
        try {
            context.assertTrue(attempt(context).accepted(), "保護 fixture 必須先通過完整資格才註冊");
        } finally {
            context.getWorld().getServer().getPlayerManager().remove(player);
        }
    }

    private static void state(TestContext context, ChamberState expected, int signal) {
        var controller = ChamberGameTestBuilder.controller(context);
        context.assertEquals(controller.chamberState(), expected, "controller 狀態");
        context.assertEquals(context.getWorld().getBlockState(controller.getPos())
                .getComparatorOutput(context.getWorld(), controller.getPos()), signal, "comparator 輸出");
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void valid_closed_buffed_draft_previews_ready_but_unpowered_output_is_zero(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        context.assertTrue(new ChamberActivationService().evaluateReadiness(
                context.getWorld(), ChamberGameTestBuilder.controller(context)).accepted(), "有效且有 buff 的參與者可預覽");
        ChamberControllerBlock.refreshState(context.getWorld(), frame.controllerPos());
        state(context, ChamberState.INVALID, 0);
        assertDraft(context, frame);
        finish(context, player);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void open_bulkhead_stays_idle(TestContext context) {
        var frame = build(context, true);
        var player = participant(context, true);
        ChamberControllerBlock.refreshState(context.getWorld(), frame.controllerPos());
        state(context, ChamberState.INVALID, 0);
        context.assertTrue(!attempt(context).accepted(), "開門不得啟用");
        finish(context, player);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void missing_shell_is_invalid(TestContext context) {
        var frame = ChamberGameTestBuilder.build(context, false, Direction.NORTH, true);
        context.assertTrue(!new ChamberDetector().validate(new WorldChamberBlockView(context.getWorld()), frame).valid(),
                "缺少 shell 必須無效");
        context.complete();
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void unbuffed_participant_blocks_activation(TestContext context) {
        build(context, false);
        var buffed = participant(context, true);
        var unbuffed = participant(context, false);
        var result = attempt(context);
        context.assertTrue(!buffed.getUuid().equals(unbuffed.getUuid()), "兩位獨立 UUID");
        context.assertEquals(2, result.participantUuids().size(), "兩位參與者確實都被檢查");
        context.assertTrue(!result.accepted(), "兩位玩家其中一位無 buff 必須拒絕");
        context.assertTrue(result.failureReasons().contains(ArmAttemptResult.Failure.MISSING_QUANTUM_STATE), "缺少 buff 原因");
        finish(context, buffed, unbuffed);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void spectator_is_excluded(TestContext context) {
        build(context, false);
        var buffed = participant(context, true);
        var spectator = participant(context, false);
        spectator.changeGameMode(GameMode.SPECTATOR);
        context.assertTrue(spectator.isSpectator(), "實際玩家模式為 spectator");
        var result = attempt(context);
        context.assertTrue(result.accepted(), "旁觀者不得阻止已 buff 的參與者");
        context.assertEquals(1, result.participantUuids().size(), "僅一位參與者");
        finish(context, buffed, spectator);
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void held_high_reconciles_readiness_without_another_edge(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        context.waitAndRun(2, () -> {
            context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
            state(context, ChamberState.ARMED, 11);
            // 可見狀態落後時由實際高電位重新協調。
            ChamberGameTestBuilder.controller(context).setChamberState(ChamberState.READY);
            context.getWorld().updateNeighborsAlways(frame.controllerPos().up(), Blocks.REDSTONE_BLOCK);
            state(context, ChamberState.ARMED, 11);
            finish(context, player);
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void held_power_registers_and_arms_after_reload_sync(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
        var original = ChamberGameTestBuilder.controller(context);
        original.setChamberState(ChamberState.READY);
        var nbt = original.createNbt(context.getWorld().getRegistryManager());
        // 故意載入落後於世界實際電平的 latch，證明 LOAD 回呼真的同步且不產生 edge。
        nbt.putBoolean("WasPowered", false);
        nbt.putBoolean("PowerInitialized", true);
        context.getWorld().removeBlockEntity(frame.controllerPos());
        var restored = new ChamberControllerBlockEntity(frame.controllerPos(), original.getCachedState());
        restored.read(nbt, context.getWorld().getRegistryManager());
        context.getWorld().addBlockEntity(restored);
        context.assertTrue(restored.powerInitialized() && !restored.wasPowered(), "保留已持久化 initialized=true；runtime load 尚未同步");
        context.getWorld().updateNeighborsAlways(frame.controllerPos().up(), Blocks.REDSTONE_BLOCK);
        state(context, ChamberState.READY, 7);
        context.waitAndRun(2, () -> {
            context.assertTrue(restored.wasPowered() && restored.powerInitialized(), "BLOCK_ENTITY_LOAD 同步高電位");
            context.assertTrue(restored.chamberUuid() != null, "載入高電位註冊有效原艙");
            context.getWorld().updateNeighborsAlways(frame.controllerPos().up(), Blocks.REDSTONE_BLOCK);
            state(context, ChamberState.ARMED, 11);
            finish(context, player);
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void scheduled_refresh_drives_comparator(TestContext context) {
        build(context, false);
        var comparatorPos = ChamberGameTestBuilder.CONTROLLER.north();
        context.setBlockState(comparatorPos.down(), Blocks.BEDROCK);
        context.setBlockState(comparatorPos, Blocks.COMPARATOR.getDefaultState().with(ComparatorBlock.FACING, Direction.SOUTH));
        var player = participant(context, false);
        context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
        context.waitAndRun(25, () -> {
            state(context, ChamberState.IDLE, 3);
            context.assertEquals(3, ((ComparatorBlockEntity) context.getBlockEntity(comparatorPos)).getOutputSignal(), "真實 comparator 輸出 IDLE");
            player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 3600));
        });
        context.waitAndRun(50, () -> {
            state(context, ChamberState.ARMED, 11);
            context.assertEquals(11, ((ComparatorBlockEntity) context.getBlockEntity(comparatorPos)).getOutputSignal(), "真實 comparator 收到自動 ARMED 更新");
            finish(context, player);
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void overlapping_same_role_chamber_is_rejected(TestContext context) {
        var frame = build(context, false);
        registerEligibleFixture(context);
        var registry = ChamberRegistryState.get(context.getWorld().getServer()).registry();
        var result = registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD,
                new ChamberFrame(frame.controllerPos().east(), frame.outwardFacing()));
        context.assertEquals(ChamberRegistrationResult.Status.OVERLAP, result.status(), "同 role 重疊被拒絕");
        context.complete();
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void same_xyz_different_role_registry_records_are_allowed(TestContext context) {
        var frame = build(context, false);
        registerEligibleFixture(context);
        var registry = ChamberRegistryState.get(context.getWorld().getServer()).registry();
        var result = registry.registerOrigin(World.NETHER.getValue(), DimensionRole.NETHER, frame);
        context.assertEquals(ChamberRegistrationResult.Status.CREATED, result.status(), "不同 role 同座標可註冊");
        context.assertTrue(registry.findAt(DimensionRole.NETHER, frame.controllerPos()).isPresent(), "Nether 記錄存在");
        context.complete();
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void protected_volume_rejects_ordinary_set_block(TestContext context) {
        var frame = build(context, false);
        registerEligibleFixture(context);
        M1LifecycleProbe.observeProtectedPosition(context.getWorld(), frame.controllerPos());
        // 1.3.3 S2：只保護艙體自己的 218 格（外殼、門、Controller）；艙內 125 格照原版。
        var world = context.getWorld();
        int body = 0;
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
            var pos = ChamberGeometry.localToWorld(frame, x, y, z);
            var before = world.getBlockState(pos);
            boolean changed = world.setBlockState(pos, Blocks.STONE.getDefaultState());
            if (x == 0 || x == 6 || y == 0 || y == 6 || z == 0 || z == 6) {
                body++;
                context.assertTrue(!changed && world.getBlockState(pos).equals(before), "S2_BODY_CHANGED：有電時艙體方塊改不了：" + pos.toShortString() + " " + world.getBlockState(pos));
            } else {
                context.assertTrue(changed && world.getBlockState(pos).isOf(Blocks.STONE), "S2_INTERIOR_GUARDED：有電時艙內照原版：" + pos.toShortString() + " " + world.getBlockState(pos));
            }
        }
        context.assertEquals(body, 218, "艙體自己的格數");
        context.assertTrue(!world.setBlockState(frame.controllerPos(), Blocks.AIR.getDefaultState()), "controller 禁止刪除");
        context.assertTrue(context.getWorld().setBlockState(frame.controllerPos().up(2), Blocks.STONE.getDefaultState()), "外部仍可修改");
        context.complete();
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void explosion_does_not_modify_registered_volume(TestContext context) {
        var frame = build(context, false);
        registerEligibleFixture(context);
        var target = frame.controllerPos().add(0, -4, 3);
        var body = bodyBlocks(context.getWorld(), frame);
        context.assertTrue(context.getWorld().setBlockState(target, Blocks.GLASS.getDefaultState()), "S2_INTERIOR_GUARDED：有電時艙內放得下玻璃");
        var outside = frame.controllerPos().add(0, 2, 0);
        context.getWorld().setBlockState(outside, Blocks.GLASS.getDefaultState());
        context.getWorld().createExplosion(null, target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5, 3, World.ExplosionSourceType.BLOCK);
        context.getWorld().createExplosion(null, outside.getX() + 0.5, outside.getY() + 0.5, outside.getZ() + 0.5, 2, World.ExplosionSourceType.BLOCK);
        context.assertTrue(bodyBlocks(context.getWorld(), frame).equals(body), "艙體自己的 218 格免於爆炸");
        context.assertTrue(context.getWorld().getBlockState(target).isAir(), "S2_INTERIOR_GUARDED：艙內的玻璃照原版被炸掉");
        context.assertTrue(context.getWorld().getBlockState(outside).isAir(), "外部控制組確實被爆炸移除");
        context.complete();
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void piston_cannot_move_registered_bulkhead_or_shell(TestContext context) {
        // 僅驗證方塊移動 contract；Bulkhead／bedrock 本身不可推動，不獨立證明 Mixin。
        var frame = build(context, false);
        registerEligibleFixture(context);
        var door = frame.controllerPos().down(3);
        var piston = door.north();
        context.getWorld().setBlockState(piston, Blocks.PISTON.getDefaultState().with(PistonBlock.FACING, Direction.SOUTH));
        context.getWorld().setBlockState(piston.north(), Blocks.REDSTONE_BLOCK.getDefaultState());
        var shell = frame.controllerPos().add(3, -3, 0);
        context.getWorld().setBlockState(shell.north(), Blocks.PISTON.getDefaultState().with(PistonBlock.FACING, Direction.SOUTH));
        context.getWorld().setBlockState(shell.north(2), Blocks.REDSTONE_BLOCK.getDefaultState());
        var control = frame.controllerPos().add(5, -3, 0);
        context.getWorld().setBlockState(control, Blocks.STONE.getDefaultState());
        context.getWorld().setBlockState(control.north(), Blocks.PISTON.getDefaultState().with(PistonBlock.FACING, Direction.SOUTH));
        context.getWorld().setBlockState(control.north(2), Blocks.REDSTONE_BLOCK.getDefaultState());
        context.waitAndRun(5, () -> {
            context.assertTrue(context.getWorld().getBlockState(door).isOf(dev.quantumchamber.registry.ModBlocks.QUANTUM_BULKHEAD), "bulkhead 未移動");
            context.assertTrue(context.getWorld().getBlockState(door.south()).isAir(), "bulkhead 未推入內部");
            context.assertTrue(shellCellAt(context, frame.controllerPos().west(3)), "shell 保留");
            context.assertTrue(shellCellAt(context, shell), "活塞目標 shell 未移動");
            context.assertTrue(context.getWorld().getBlockState(control.south()).isOf(Blocks.STONE), "外部控制組確實被活塞推動");
            context.complete();
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void fluid_update_cannot_replace_registered_volume(TestContext context) {
        var frame = build(context, false);
        registerEligibleFixture(context);
        var player = participant(context, true);
        try {
            context.assertTrue(useController(context, frame, player).isAccepted(), "fluid fixture 在註冊後開門");
        } finally {
            context.getWorld().getServer().getPlayerManager().remove(player);
        }
        var source = frame.controllerPos().add(0, -3, 2);
        var body = bodyBlocks(context.getWorld(), frame);
        ChamberProtectionService.get().authorizedMutation(() -> context.getWorld().setBlockState(source, Blocks.WATER.getDefaultState()));
        var control = frame.controllerPos().add(5, -3, 2);
        context.getWorld().setBlockState(control, Blocks.WATER.getDefaultState());
        context.waitAndRun(15, () -> {
            context.assertTrue(bodyBlocks(context.getWorld(), frame).equals(body), "fluid 不得換掉艙體自己的方塊（含開著的門）");
            context.assertTrue(!context.getWorld().getFluidState(source.down()).isEmpty(), "S2_INTERIOR_GUARDED：艙內的流體照原版流動");
            context.assertTrue(!context.getWorld().getFluidState(control.down()).isEmpty(), "外部控制組確實流動");
            context.complete();
        });
    }

    // ---------------------------------------------------------------- 1.3.3 S2：有電的原艙只保護艙體自己的方塊
    // 防的風險：原版很多流程先給或先收物品、再改方塊，而且不看 setBlockState 的回傳值。艙內的寫入一律被拒時，方塊留著、物品已經出來（無限複製）或已經收走（吞物）。

    /** 有電的原艙內，裝滿的界伏盒被炸：盒子消失、內容只掉一份，再炸一次沒有東西。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s2_powered_origin")
    public void s2_powered_interior_shulker_box_drops_once(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        var cell = ChamberGeometry.localToWorld(frame, 3, 2, 3);
        int stored = fillShulkerBox(world, cell);
        registerEligibleFixture(context);
        blast(world, Vec3d.ofCenter(cell.up()));
        context.assertEquals(count(takeDrops(world, cell), Items.DIAMOND), stored, "S2_SHULKER_DROPS：第一次爆炸掉出整盒內容");
        context.assertTrue(world.getBlockState(cell).isAir(), "S2_SHULKER_STAYS：界伏盒要消失：" + world.getBlockState(cell));
        blast(world, Vec3d.ofCenter(cell.up()));
        context.assertEquals(count(takeDrops(world, cell), Items.DIAMOND), 0, "S2_SHULKER_DUPLICATED：再炸一次不得再掉");
        context.complete();
    }

    /** 有電的原艙內，連續空手右鍵凋零玫瑰花盆：只拿到一朵，花盆變空。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s2_powered_origin")
    public void s2_powered_interior_flower_pot_gives_once(TestContext context) {
        s2InteriorUse(context, Blocks.POTTED_WITHER_ROSE, 5, slot -> ItemStack.EMPTY, (player, cell) -> {
            context.assertEquals(player.getInventory().count(Items.WITHER_ROSE), 1, "S2_POT_DUPLICATED：只拿到一朵");
            context.assertTrue(context.getWorld().getBlockState(cell).isOf(Blocks.FLOWER_POT), "S2_POT_STAYS：花盆變空：" + context.getWorld().getBlockState(cell));
        });
    }

    /** 有電的原艙內，三個空桶舀同一個岩漿鍋釜：只得到一桶，鍋釜變空。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s2_powered_origin")
    public void s2_powered_interior_lava_cauldron_gives_once(TestContext context) {
        s2InteriorUse(context, Blocks.LAVA_CAULDRON, 3, slot -> new ItemStack(Items.BUCKET), (player, cell) -> {
            context.assertEquals(player.getInventory().count(Items.LAVA_BUCKET), 1, "S2_CAULDRON_DUPLICATED：只舀到一桶");
            context.assertTrue(context.getWorld().getBlockState(cell).isOf(Blocks.CAULDRON), "S2_CAULDRON_STAYS：鍋釜變空：" + context.getWorld().getBlockState(cell));
        });
    }

    /** 有電的原艙內，打火石連點三次同一個 TNT：只點燃一顆，TNT 方塊消失。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s2_powered_origin")
    public void s2_powered_interior_tnt_primes_once(TestContext context) {
        s2InteriorUse(context, Blocks.TNT, 3, slot -> new ItemStack(Items.FLINT_AND_STEEL), (player, cell) -> {
            var primed = context.getWorld().getEntitiesByType(net.minecraft.entity.EntityType.TNT, new net.minecraft.util.math.Box(cell).expand(2), any -> true);
            primed.forEach(net.minecraft.entity.Entity::discard);
            context.assertEquals(primed.size(), 1, "S2_TNT_DUPLICATED：只點燃一顆");
            context.assertTrue(context.getWorld().getBlockState(cell).isAir(), "S2_TNT_STAYS：TNT 方塊消失：" + context.getWorld().getBlockState(cell));
        });
    }

    /** 有電的原艙內，把書放上講台：講台記住有書，拆掉講台掉出那一本。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s2_powered_origin")
    public void s2_powered_interior_lectern_returns_the_book(TestContext context) {
        s2InteriorUse(context, Blocks.LECTERN, 1, slot -> new ItemStack(Items.WRITABLE_BOOK), (player, cell) -> {
            var world = context.getWorld();
            context.assertTrue(player.getInventory().count(Items.WRITABLE_BOOK) == 0 && world.getBlockState(cell).get(net.minecraft.block.LecternBlock.HAS_BOOK),
                    "S2_LECTERN_SWALLOWED：書離開手上時，講台要記住有書：" + world.getBlockState(cell));
            context.assertTrue(world.breakBlock(cell, true), "S2_INTERIOR_GUARDED：講台拆得掉");
            context.assertEquals(count(takeDrops(world, cell), Items.WRITABLE_BOOK), 1, "S2_LECTERN_LOST_BOOK：拆掉講台掉出那一本書");
        });
    }

    /**
     * 斷電時把一格外殼換成裝滿的界伏盒再通電：那一格現在不是艙體方塊，炸一次就消失、內容只掉一份；旁邊的外殼照舊炸不掉、改不了。缺格在有電時補得回合金，補上之後立刻受保護。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s2_powered_origin", tickLimit = 100)
    public void s2_powered_shell_shulker_box_drops_once(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        var hole = ChamberGeometry.localToWorld(frame, 0, 3, 3);
        var outside = Vec3d.ofCenter(hole.add(hole.subtract(ChamberGeometry.localToWorld(frame, 1, 3, 3))));
        context.waitAndRun(2, () -> {
            var uuid = poweredThenOff(context, frame, "S2 外殼的界伏盒");
            int stored = fillShulkerBox(world, hole);
            context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
            ChamberControllerBlock.refreshState(world, frame.controllerPos());
            var registry = ChamberRegistryState.get(world.getServer()).registry();
            context.assertTrue(registry.records().get(uuid).powerState() == ChamberPowerState.POWERED && world.getBlockState(hole).isOf(Blocks.SHULKER_BOX), "前提：重新供電，那一格仍是界伏盒");
            var body = bodyBlocks(world, frame);
            blast(world, outside);
            context.assertEquals(count(takeDrops(world, hole), Items.DIAMOND), stored, "S2_SHULKER_DROPS：第一次爆炸掉出整盒內容");
            context.assertTrue(world.getBlockState(hole).isAir(), "S2_SHULKER_STAYS：界伏盒要消失：" + world.getBlockState(hole));
            blast(world, outside);
            context.assertEquals(count(takeDrops(world, hole), Items.DIAMOND), 0, "S2_SHULKER_DUPLICATED：再炸一次不得再掉");
            body.put(hole, Blocks.AIR);
            context.assertTrue(bodyBlocks(world, frame).equals(body), "S2_BODY_CHANGED：其他艙體方塊照舊炸不掉");
            context.assertTrue(world.setBlockState(hole, ModBlocks.ADAPTIVE_ALLOY.getDefaultState()), "S2_GAP_GUARDED：有電時補得回缺格");
            context.assertTrue(!world.setBlockState(hole, Blocks.AIR.getDefaultState()), "S2_REFILLED_GAP_UNGUARDED：補回的合金立刻受保護");
            context.complete();
        });
    }

    /**
     * 有電的原艙內放的合金、艙門、沒登記的控制器都不是艙體自己的方塊：生存玩家挖得走、各掉一個；創造模式也拆得掉那顆控制器。外殼與艙體的控制器照舊挖不動
     * （「拆控制器要先斷電並完成返還」不變）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s2_powered_origin", tickLimit = 100)
    public void s2_powered_interior_chamber_blocks_can_be_mined(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        var cell = ChamberGeometry.localToWorld(frame, 3, 2, 1);
        var hooks = new M2CorridorGameTests.TestHooks();
        hooks.add(() -> context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR));
        context.waitAndRun(2, () -> {
            try {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                var uuid = ChamberGameTestBuilder.controller(context).chamberUuid();
                var registry = ChamberRegistryState.get(world.getServer()).registry();
                context.assertTrue(uuid != null && registry.records().get(uuid).powerState() == ChamberPowerState.POWERED, "前提：供電登記、POWERED");
                var miner = miner(context, hooks, frame, Items.IRON_PICKAXE);
                for (var item : List.of(dev.quantumchamber.registry.ModItems.ADAPTIVE_ALLOY, dev.quantumchamber.registry.ModItems.QUANTUM_BULKHEAD,
                        dev.quantumchamber.registry.ModItems.CHAMBER_CONTROLLER)) {
                    context.assertTrue(world.setBlockState(cell, Block.getBlockFromItem(item).getDefaultState()), "S2_INTERIOR_GUARDED：有電時艙內放得下：" + item);
                    minedBack(context, miner, world, cell, item, "有電的艙內");
                }
                refused(context, miner, world, ChamberGeometry.localToWorld(frame, 0, 3, 0), ModBlocks.ADAPTIVE_ALLOY, "有電的外殼");
                refused(context, miner, world, frame.controllerPos(), ModBlocks.CHAMBER_CONTROLLER, "有電的控制器");
                miner.player().changeGameMode(GameMode.CREATIVE);
                world.setBlockState(cell, ModBlocks.CHAMBER_CONTROLLER.getDefaultState());
                startMining(miner.player(), world, cell);
                context.assertTrue(world.getBlockState(cell).isAir(), "S2_STRAY_CONTROLLER_STUCK：創造模式拆得掉艙內沒登記的控制器：" + world.getBlockState(cell));
                startMining(miner.player(), world, frame.controllerPos());
                assertOriginRemains(context, frame, uuid);
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            hooks.release();
            context.complete();
        });
    }

    // ---------------------------------------------------------------- 1.3.3 S3：登記與拆除之後，艙登記檔立刻落盤
    // 防的風險：登記最久 5 分鐘才落盤，旅程紀錄卻立刻落盤；這段時間當機，重啟後登記檔沒有這座艙。寫入失敗則不能反過來讓登記或拆除半途而廢。

    /** 供電登記之後、斷電拆掉控制器之後，磁碟上的登記檔在同一刻就是新內容（不等 autosave）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s3_registry_on_disk", tickLimit = 100)
    public void s3_registration_and_dismantling_reach_the_disk_at_once(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        context.waitAndRun(2, () -> {
            var uuid = registeredByPower(context, frame);
            context.assertTrue(registryOnDisk(world).containsKey(uuid), "S3_REGISTRATION_NOT_ON_DISK：登記之後磁碟上立刻有這座艙");
            dismantledByRemoval(context, frame, uuid);
            context.assertTrue(!registryOnDisk(world).containsKey(uuid), "S3_REMOVAL_NOT_ON_DISK：拆除之後磁碟上立刻沒有這座艙");
            context.complete();
        });
    }

    /** 登記檔寫不進去時，登記與拆除照常完成（只是還沒落盤、仍是未寫出）；恢復之後寫得進去。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s3_registry_write_fails", tickLimit = 100)
    public void s3_failed_registry_write_does_not_interrupt_registration_or_dismantling(TestContext context) {
        var frame = build(context, false);
        var state = ChamberRegistryState.get(context.getWorld().getServer());
        var hooks = new M2CorridorGameTests.TestHooks();
        context.waitAndRun(2, () -> {
            try {
                state.flush(context.getWorld().getServer());
                var fault = M5GameTestSupport.installCheckedReadFault(context, ChamberRegistryState.STATE_ID + ".dat", 0, Integer.MAX_VALUE, hooks);
                var uuid = registeredByPower(context, frame);
                state(context, ChamberState.IDLE, 3);
                context.assertTrue(fault.hits() == 1 && state.isDirty(), "S3_FAILURE_LOST：登記時試寫一次、失敗後仍是未寫出：" + fault.hits() + " " + state.isDirty());
                dismantledByRemoval(context, frame, uuid);
                context.assertTrue(fault.hits() == 2 && state.isDirty(), "S3_FAILURE_LOST：拆除時再試寫一次、失敗後仍是未寫出：" + fault.hits() + " " + state.isDirty());
                hooks.release();
                state.flush(context.getWorld().getServer());
                context.assertTrue(!state.isDirty() && !registryOnDisk(context.getWorld()).containsKey(uuid), "S3_NOT_RECOVERED：恢復之後寫得進去");
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            context.complete();
        });
    }

    // ---------------------------------------------------------------- 1.3.3 S17：登記紀錄與控制器對不上時，自動認領或接手
    // 防的風險：登記檔立刻落盤，控制器的識別碼要等 chunk 存檔；這段時間硬當機、或只還原某個 region 檔，重啟後整座艙鎖死——外殼與控制器都改不了，新艙也登記不了。

    /** 控制器從沒有識別碼的存檔載入，登記檔還有這座艙：載入後的第一次協調就認領原本的識別碼（一則 INFO），之後照常供電、斷電、拆除。識別碼不同的控制器仍判無效。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s17_identity_repair", tickLimit = 100)
    public void s17_controller_without_an_id_takes_back_its_record(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        context.waitAndRun(2, () -> {
            var uuid = registeredByPower(context, frame);
            var capture = new LogCapture("quantumchamber");
            var restored = controllerWithoutId(world, frame);
            context.waitAndRun(3, () -> {
                try (capture) {
                    context.assertTrue(uuid.equals(restored.chamberUuid()), "S17_NOT_ADOPTED：控制器取回登記檔的識別碼：" + restored.chamberUuid());
                    state(context, ChamberState.IDLE, 3);
                    context.assertEquals(ChamberRegistryState.get(world.getServer()).registry().records().get(uuid).powerState(), ChamberPowerState.POWERED, "照常供電");
                    ChamberControllerBlock.refreshState(world, frame.controllerPos());
                    context.assertEquals(capture.matching(org.apache.logging.log4j.Level.INFO, "認領", uuid.toString()).size(), 1, "S17_ADOPT_LOG：認領恰記一則 INFO");
                }
                var stranger = UUID.randomUUID();
                restored.setChamberUuid(stranger);
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                state(context, ChamberState.INVALID, 0);
                context.assertEquals(restored.chamberUuid(), stranger, "S17_STRANGER_ADOPTED：識別碼不同的控制器維持無效、不改");
                restored.setChamberUuid(uuid);
                dismantledByRemoval(context, frame, uuid);
                context.complete();
            });
        });
    }

    /** 同上，但載入時已斷電、外殼缺一格：照樣認領並協調到 OFF，外殼改得了、控制器拆得掉、紀錄跟著移除（不再鎖死）。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s17_identity_repair", tickLimit = 100)
    public void s17_unpowered_broken_chamber_without_an_id_can_be_dismantled(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        var shell = ChamberGeometry.localToWorld(frame, 0, 3, 3);
        context.waitAndRun(2, () -> {
            var uuid = registeredByPower(context, frame);
            ChamberProtectionService.get().authorizedMutation(() -> world.removeBlock(ChamberGeometry.localToWorld(frame, 6, 3, 3), false));
            quietPower(world, context.getAbsolutePos(ChamberGameTestBuilder.CONTROLLER.up()), false);
            controllerWithoutId(world, frame);
            context.waitAndRun(3, () -> {
                var registry = ChamberRegistryState.get(world.getServer()).registry();
                context.assertTrue(registry.records().get(uuid).powerState() == ChamberPowerState.OFF && world.setBlockState(shell, Blocks.AIR.getDefaultState()),
                        "S17_SHELL_LOCKED：斷電之後協調到 OFF、外殼改得了：" + registry.records().get(uuid).powerState());
                context.assertTrue(world.removeBlock(frame.controllerPos(), false) && !registry.records().containsKey(uuid), "S17_CONTROLLER_LOCKED：控制器拆得掉、紀錄移除");
                context.complete();
            });
        });
    }

    /**
     * 新艙和一筆舊紀錄重疊。舊紀錄的錨點還有控制器、那座艙有旅程紀錄、或有進行中的旅程時，照舊拒絕；都沒有時移除舊紀錄、登記新艙（一則 INFO）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s17_identity_repair", tickLimit = 100)
    public void s17_record_without_a_controller_yields_to_a_new_chamber(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        var server = world.getServer();
        // 舊艙和新艙共用一層外殼；它的錨點在新艙外面。
        var oldFrame = new ChamberFrame(frame.controllerPos().east(6), frame.outwardFacing());
        context.waitAndRun(2, () -> {
            var registry = ChamberRegistryState.get(server).registry();
            var old = registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, oldFrame).chamberUuid();
            registry.setPowerState(old, ChamberPowerState.POWERED);
            java.util.function.Consumer<String> refused = why -> {
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                context.assertTrue(ChamberGameTestBuilder.controller(context).chamberUuid() == null && registry.records().containsKey(old), "S17_TAKEN_OVER：" + why + "時照舊拒絕");
                state(context, ChamberState.INVALID, 0);
            };
            ChamberProtectionService.get().authorizedMutation(() -> world.setBlockState(oldFrame.controllerPos(),
                    ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, oldFrame.outwardFacing()), Block.NOTIFY_LISTENERS));
            context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
            refused.accept("錨點還有控制器");
            ChamberProtectionService.get().authorizedMutation(() -> world.setBlockState(oldFrame.controllerPos(), Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS));

            var journal = dev.quantumchamber.persistence.SessionRecoveryState.get(server);
            var row = returningRow(context, old, oldFrame);
            journal.put(row);
            try { refused.accept("舊艙有旅程紀錄"); } finally { journal.remove(row.sessionUuid()); }

            var manager = (dev.quantumchamber.superposition.SuperpositionSessionManager) ChamberSessions.gateway();
            var sid = UUID.randomUUID();
            context.assertTrue(manager.claimProvisional(server, old, sid), "前提：舊艙的旅程正在開始");
            try { refused.accept("舊艙有進行中的旅程"); } finally { manager.cancelProvisional(server, old, sid); }

            try (var capture = new LogCapture("quantumchamber")) {
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                var uuid = ChamberGameTestBuilder.controller(context).chamberUuid();
                context.assertTrue(uuid != null && !registry.records().containsKey(old) && registry.records().containsKey(uuid), "S17_STILL_BLOCKED：控制器已不在、沒有旅程的舊紀錄讓出位置");
                state(context, ChamberState.IDLE, 3);
                context.assertEquals(capture.matching(org.apache.logging.log4j.Level.INFO, "接手", old.toString()).size(), 1, "S17_TAKEOVER_LOG：接手恰記一則 INFO");
                context.assertTrue(registryOnDisk(world).containsKey(uuid) && !registryOnDisk(world).containsKey(old), "接手之後登記檔立刻落盤");
            }
            context.complete();
        });
    }

    /** 舊紀錄在同一個位置、朝向不同（例如地獄重置之後在原地重蓋）：那一格現在是這顆新控制器，舊的一定不在了，新艙照常登記。 */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s17_identity_repair", tickLimit = 100)
    public void s17_record_with_another_facing_at_the_same_spot_yields(TestContext context) {
        var frame = build(context, false);
        context.waitAndRun(2, () -> {
            var registry = ChamberRegistryState.get(context.getWorld().getServer()).registry();
            var old = registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, new ChamberFrame(frame.controllerPos(), Direction.EAST)).chamberUuid();
            registry.setPowerState(old, ChamberPowerState.POWERED);
            context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
            ChamberControllerBlock.refreshState(context.getWorld(), frame.controllerPos());
            context.assertTrue(ChamberGameTestBuilder.controller(context).chamberUuid() != null && !registry.records().containsKey(old), "S17_STILL_BLOCKED：同位置、不同朝向的舊紀錄讓出位置");
            state(context, ChamberState.IDLE, 3);
            context.complete();
        });
    }

    /** 模擬「登記檔已落盤、控制器的識別碼還沒存就當機」之後的載入：換上從沒有識別碼的 NBT 讀回的控制器方塊實體（觸發真正的載入同步）。 */
    static ChamberControllerBlockEntity controllerWithoutId(ServerWorld world, ChamberFrame frame) {
        var pos = frame.controllerPos();
        var original = world.getBlockEntity(pos);
        var nbt = original.createNbt(world.getRegistryManager());
        nbt.remove("ChamberUuid");
        world.removeBlockEntity(pos);
        var restored = new ChamberControllerBlockEntity(pos, original.getCachedState());
        restored.read(nbt, world.getRegistryManager());
        world.addBlockEntity(restored);
        return restored;
    }

    /** 以 {@code chamber} 為原艙、正在返還的旅程紀錄（一位不在線的參與者；只放進記憶體，不落盤）。 */
    private static dev.quantumchamber.persistence.SessionRecoveryRecord returningRow(TestContext context, UUID chamber, ChamberFrame frame) {
        var effect = (net.minecraft.nbt.NbtCompound) new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1200).writeNbt();
        var person = new dev.quantumchamber.persistence.SessionRecoveryRecord.Participant(UUID.randomUUID(), Vec3d.ofBottomCenter(frame.controllerPos().add(0, -5, 3)),
                Vec3d.ZERO, 0, 0, effect, false);
        return M4CandidateTestAccess.candidateAware(new dev.quantumchamber.persistence.SessionRecoveryRecord(UUID.randomUUID(), chamber,
                new ChamberOriginAuthority(chamber, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, frame.controllerPos(), frame.outwardFacing(), ChamberInstanceKind.ORIGIN),
                List.of(person), List.of(new dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease(0, new net.minecraft.util.math.BlockBox(997, 64, 1328, 1003, 70, 2767))),
                dev.quantumchamber.superposition.SessionState.RETURNING, true), context.getWorld().getServer());
    }

    /** 供電（協調器登記）：回傳 chamber UUID。 */
    private static UUID registeredByPower(TestContext context, ChamberFrame frame) {
        context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
        ChamberControllerBlock.refreshState(context.getWorld(), frame.controllerPos());
        var uuid = ChamberGameTestBuilder.controller(context).chamberUuid();
        context.assertTrue(uuid != null && ChamberRegistryState.get(context.getWorld().getServer()).registry().records().containsKey(uuid), "前提：供電登記");
        return uuid;
    }

    /** 斷電協調到 OFF 之後移除控制器：紀錄跟著移除。 */
    private static void dismantledByRemoval(TestContext context, ChamberFrame frame, UUID uuid) {
        var world = context.getWorld();
        context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
        ChamberControllerBlock.refreshState(world, frame.controllerPos());
        context.assertTrue(world.removeBlock(frame.controllerPos(), false) && !ChamberRegistryState.get(world.getServer()).registry().records().containsKey(uuid),
                "前提：斷電之後拆掉控制器、紀錄移除");
    }

    /** 磁碟上的艙登記檔（直接讀檔，不經記憶體裡的 state）。 */
    private static java.util.Map<UUID, ChamberRecord> registryOnDisk(ServerWorld world) {
        var file = world.getServer().getSavePath(net.minecraft.util.WorldSavePath.ROOT).resolve("data").resolve(ChamberRegistryState.STATE_ID + ".dat");
        if (!java.nio.file.Files.exists(file)) return java.util.Map.of();
        try {
            var stored = ChamberRegistryState.fromNbt(net.minecraft.nbt.NbtIo.readCompressed(file, net.minecraft.nbt.NbtSizeTracker.ofUnlimitedBytes()).getCompound("data"));
            stored.requireHealthy();
            return stored.registry().records();
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    /** 有電的原艙內（local (3,2,3)）放 {@code block}，生存玩家在第 0～{@code uses}−1 格物品欄各拿 {@code held}、依序右鍵同一格，再執行 {@code verify}。 */
    private static void s2InteriorUse(TestContext context, Block block, int uses, java.util.function.IntFunction<ItemStack> held,
            java.util.function.BiConsumer<ServerPlayerEntity, BlockPos> verify) {
        var frame = build(context, false);
        var world = context.getWorld();
        var cell = ChamberGeometry.localToWorld(frame, 3, 2, 3);
        world.setBlockState(cell, block.getDefaultState());
        registerEligibleFixture(context);
        var player = participant(context, false);
        try {
            player.changeGameMode(GameMode.SURVIVAL);
            player.getInventory().clear();
            for (int use = 0; use < uses; use++) {
                // 空手時一律用最後一格：拿到的東西放進前面的空格，手上仍是空的。
                var stack = held.apply(use);
                player.getInventory().selectedSlot = stack.isEmpty() ? 8 : use;
                player.setStackInHand(Hand.MAIN_HAND, stack);
                player.interactionManager.interactBlock(player, world, player.getMainHandStack(), Hand.MAIN_HAND,
                        new BlockHitResult(Vec3d.ofCenter(cell), Direction.UP, cell, false));
            }
            verify.accept(player, cell);
        } finally {
            world.getServer().getPlayerManager().remove(player);
        }
        context.complete();
    }

    /** 艙體自己的 218 格（外殼、門、Controller）現在的方塊種類。 */
    private static java.util.Map<BlockPos, Block> bodyBlocks(ServerWorld world, ChamberFrame frame) {
        var blocks = new java.util.HashMap<BlockPos, Block>();
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
            if (x > 0 && x < 6 && y > 0 && y < 6 && z > 0 && z < 6) continue;
            var pos = ChamberGeometry.localToWorld(frame, x, y, z);
            blocks.put(pos, world.getBlockState(pos).getBlock());
        }
        return blocks;
    }

    /** 在 {@code pos} 放一個 27 格都是 64 顆鑽石的界伏盒；回傳鑽石總數。 */
    private static int fillShulkerBox(ServerWorld world, BlockPos pos) {
        world.setBlockState(pos, Blocks.SHULKER_BOX.getDefaultState());
        var box = (net.minecraft.block.entity.ShulkerBoxBlockEntity) world.getBlockEntity(pos);
        for (int slot = 0; slot < box.size(); slot++) box.setStack(slot, new ItemStack(Items.DIAMOND, 64));
        return box.size() * 64;
    }

    private static void blast(ServerWorld world, Vec3d center) {
        world.createExplosion(null, center.x, center.y, center.z, 4, World.ExplosionSourceType.TNT);
    }

    /** {@code stacks} 裡 {@code item} 的總數，包含裝在界伏盒裡的。 */
    private static int count(List<ItemStack> stacks, net.minecraft.item.Item item) {
        int total = 0;
        for (var stack : stacks) {
            if (stack.isOf(item)) total += stack.getCount();
            var stored = stack.get(DataComponentTypes.CONTAINER);
            if (stored != null) for (var each : stored.iterateNonEmpty()) if (each.isOf(item)) total += each.getCount();
        }
        return total;
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void authorized_bulkhead_toggle_changes_all_twenty_five_cells(TestContext context) {
        var frame = build(context, false);
        var player = participant(context, true);
        attempt(context);
        context.waitAndRun(2, () -> {
            context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
            state(context, ChamberState.ARMED, 11);
            context.useBlock(ChamberGameTestBuilder.CONTROLLER.down(3), player);
            int opened = 0;
            for (int x = -2; x <= 2; x++) for (int y = -5; y <= -1; y++) {
                if (context.getWorld().getBlockState(frame.controllerPos().add(x, y, 0)).get(QuantumBulkheadBlock.OPEN)) opened++;
            }
            context.assertEquals(25, opened, "onUse 一次開啟 25 格");
            state(context, ChamberState.IDLE, 3);
            context.useBlock(ChamberGameTestBuilder.CONTROLLER.down(3), player);
            context.assertTrue(new ChamberDetector().validate(new WorldChamberBlockView(context.getWorld()), frame).sealed(), "第二次 onUse 關閉整面門");
            state(context, ChamberState.ARMED, 11);
            finish(context, player);
        });
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void quantum_state_brewing_recipe_produces_registered_potion(TestContext context) {
        var input = PotionContentsComponent.createStack(Items.POTION, Potions.AWKWARD);
        var ingredient = new ItemStack(Items.ECHO_SHARD);
        var recipes = context.getWorld().getBrewingRecipeRegistry();
        context.assertTrue(recipes.hasRecipe(input, ingredient), "runtime brewing recipe 存在");
        var output = recipes.craft(ingredient, input);
        context.assertEquals(ModPotions.QUANTUM_STATE, output.get(DataComponentTypes.POTION_CONTENTS).potion().orElseThrow(), "產物 potion registry entry");
        context.complete();
    }

    @GameTest(templateName = "quantumchamber:m1_empty")
    public void null_uuid_is_omitted_and_load_event_initializes_power(TestContext context) {
        ChamberGameTestBuilder.build(context, false, Direction.NORTH, true);
        context.waitAndRun(2, () -> {
            var controller = ChamberGameTestBuilder.controller(context);
            context.assertTrue(controller.powerInitialized(), "真實 BLOCK_ENTITY_LOAD 初始化 latch");
            context.assertTrue(!controller.createNbt(context.getWorld().getRegistryManager()).contains("ChamberUuid"), "null UUID 不寫入 NBT");
            state(context, ChamberState.INVALID, 0);
            context.complete();
        });
    }

    // ---------------------------------------------------------------- M9 T4：門板拼圖與 Controller 燈號（spec 5.2、5.3；V19、V20）
    // 期望的門板位置一律由 test 自己從世界座標推得（M5GameTestSupport.expectedPanel），不讀 production 的 DoorPanels。default run 不配置宇宙，
    // 通道開（燈號 4）在 M5 run（M5UniversePassageGameTests），投影艙的燈號在 M7 Entry 段（plan [P-3]）。每案一個 batch（plan [P-2]）。

    /**
     * V19：未登記、結構完整、沒有電的艙。沒開關過門時 25 格都是 {@code panel=0}（協調不補寫未登記的艙）；玩家經 Controller 開門、再關門之後，25 格的 {@code panel}
     * 都等於公式（朝北的門：世界座標沿 X，與 local x 的順序相反）。整個過程沒有登記、燈號 0。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_unregistered_toggle_assembles_cross", tickLimit = 100)
    public void m9_unregistered_toggle_assembles_cross(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        var player = participant(context, false);
        try {
            ChamberControllerBlock.refreshState(world, frame.controllerPos());
            context.assertTrue(M5GameTestSupport.panelsNot(world, frame, 0).isEmpty(),
                    "M9_PANEL_WRITTEN_WITHOUT_TOGGLE：未登記也沒開關過門，25 格都是 panel=0：" + M5GameTestSupport.panelsNot(world, frame, 0));
            context.assertTrue(useController(context, frame, player).isAccepted(), "經 Controller 開門");
            assertDoors(context, frame, true);
            context.assertTrue(M5GameTestSupport.panelMismatches(world, frame).isEmpty(),
                    "M9_PANEL_NOT_ASSEMBLED：開門之後 25 格的 panel 等於公式：" + M5GameTestSupport.panelMismatches(world, frame));
            context.assertTrue(useController(context, frame, player).isAccepted(), "經 Controller 關門");
            assertDoors(context, frame, false);
            context.assertTrue(M5GameTestSupport.panelMismatches(world, frame).isEmpty(),
                    "M9_PANEL_NOT_ASSEMBLED：關門之後 25 格的 panel 仍等於公式：" + M5GameTestSupport.panelMismatches(world, frame));
            assertDraft(context, frame);
            context.assertEquals(M5GameTestSupport.lamp(world, frame), 0, "未登記、沒電：燈號 0");
        } finally {
            world.getServer().getPlayerManager().remove(player);
        }
        context.complete();
    }

    /**
     * V19、V20：已登記的原艙。從 {@code panel=0} 的舊狀態（M8 以前蓋的艙）開始供電：登記的那一次協調就補寫 25 格；A 的 {@code panel} 與 {@code lamp} 以具名斷言核對
     * （關門、艙內沒人 → 待機，燈號 1、比較器 3）。之後把 25 格改回 {@code panel=0}（以授權寫入，模擬 M8 時期登記、還沒補過的艙）：下一次協調補寫，燈號不變。
     * 最後（T4 品質席 Q-M2）Controller 的 chamber UUID 改成亂數造出身分不符：協調走只算得出 INVALID 的分支，燈號由 1 回到 0；還原之後回到待機。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_registered_origin_panels_after_refresh", tickLimit = 100)
    public void m9_registered_origin_panels_after_refresh(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        context.waitAndRun(2, () -> {
            try {
                context.assertTrue(M5GameTestSupport.panelsNot(world, frame, 0).isEmpty(), "前提：舊狀態的 25 格都是 panel=0");
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                context.assertTrue(ChamberGameTestBuilder.controller(context).chamberUuid() != null, "供電之後登記");
                context.assertTrue(M5GameTestSupport.panelMismatches(world, frame).isEmpty(),
                        "M9_PANEL_NOT_ASSEMBLED：登記的那一次協調補寫 25 格：" + M5GameTestSupport.panelMismatches(world, frame));
                context.assertEquals(M5GameTestSupport.lamp(world, frame), 1, "A 的燈號：待機（1）");
                state(context, ChamberState.IDLE, 3);
                context.assertTrue(M5GameTestSupport.resetPanels(world, frame), "前提：已登記的艙改回 panel=0");
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                context.assertTrue(M5GameTestSupport.panelMismatches(world, frame).isEmpty(),
                        "M9_PANEL_NOT_ASSEMBLED：下一次協調補寫 25 格：" + M5GameTestSupport.panelMismatches(world, frame));
                context.assertEquals(M5GameTestSupport.lamp(world, frame), 1, "補寫拼板不改燈號");
                state(context, ChamberState.IDLE, 3);
                // T4 品質席 Q-M2：只算得出 INVALID、呼叫過 changeState 的分支（身分不符，ChamberPowerCoordinator 的 settle）也寫燈號。Controller 的 block entity 的
                // chamber UUID 改成亂數（registry 的紀錄不變）→ 刷新 → 燈號 0、比較器 0；還原 UUID → 刷新 → 回到待機（燈號 1）。
                var controller = ChamberGameTestBuilder.controller(context);
                var registered = controller.chamberUuid();
                controller.setChamberUuid(UUID.randomUUID());
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                context.assertEquals(M5GameTestSupport.lamp(world, frame), 0, "M9_LAMP_IDENTITY_MISMATCH：身分不符（INVALID 分支）的燈號");
                state(context, ChamberState.INVALID, 0);
                controller.setChamberUuid(registered);
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                context.assertEquals(M5GameTestSupport.lamp(world, frame), 1, "身分還原之後回到待機的燈號");
                state(context, ChamberState.IDLE, 3);
            } finally {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
            }
            context.complete();
        });
    }

    /**
     * V19（spec 5.2 第 1 點的「不寫」；技術席 M-4）：走廊世界（{@code SuperpositionWorld.KEY}）的入口艙與走廊門不拼板。以 M2 的
     * {@link M2CorridorGameTests.TrustedSpace} 建真的 session、走廊頁與入口艙（{@code SessionEntranceAllocator}）；準備完成、連接還沒開時入口是完整的 7×7×7，
     * 玩家點它的門板會走到 {@code QuantumBulkheadBlock.onUse} → {@code WorldChamberDoorAdapter.toggle}（spec 5.2 第 1 點引的路徑）。玩家點入口艙的門開門、再點一次
     * 關門：門照常整面切換，入口艙 25 格與這一頁走廊租約範圍內（已載入的 chunk）所有 bulkhead 的 {@code panel} 一直是 0；入口 Controller 協調之後燈號 0。收尾照 M2
     * 未入場的流程（{@code finishUnentered} → {@code releaseComplete} → {@code assertComplete}）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_corridor_doors_and_entrance_keep_panel_zero", tickLimit = 100000)
    public void m9_corridor_doors_and_entrance_keep_panel_zero(TestContext context) {
        var fixture = new M2CorridorGameTests.TrustedSpace(context, Direction.NORTH, 1);
        fixture.prepare();
        awaitWall(context, 1, () -> fixture.manager.ready(fixture.prepared), tick -> {
            var corridor = fixture.target;
            var player = fixture.players.getFirst().player();
            var entrance = fixture.manager.entrance(fixture.session);
            var bounds = fixture.prepared.target().instances().getFirst().bounds();
            context.assertTrue(corridor.getBlockState(entrance.controllerPos()).isOf(ModBlocks.CHAMBER_CONTROLLER)
                            && new ChamberDetector().validate(new WorldChamberBlockView(corridor), entrance).valid(),
                    "M9_T4_PRECONDITION：入口艙是完整、結構有效的 7×7×7（連接還沒開）");
            context.assertTrue(M5GameTestSupport.panelsNot(corridor, entrance, 0).isEmpty() && M5GameTestSupport.doorAll(corridor, entrance, false, MembraneState.NONE),
                    "M9_T4_PRECONDITION：入口艙的門關著、25 格都是 panel=0：" + M5GameTestSupport.panelsNot(corridor, entrance, 0));
            int scanned = corridorPanelsZero(context, corridor, bounds, entrance, "準備完成");
            var door = ChamberGeometry.localToWorld(entrance, 3, 3, 0);
            var opened = corridor.getBlockState(door).onUse(corridor, player, new BlockHitResult(Vec3d.ofCenter(door), entrance.outwardFacing(), door, false));
            context.assertTrue(opened.isAccepted() && M5GameTestSupport.doorAll(corridor, entrance, true, MembraneState.NONE), "玩家點入口艙的門：整面開門");
            context.assertTrue(M5GameTestSupport.panelsNot(corridor, entrance, 0).isEmpty(),
                    "M9_CORRIDOR_PANEL_WRITTEN：入口艙不拼板（開門之後）：" + M5GameTestSupport.panelsNot(corridor, entrance, 0));
            var closed = corridor.getBlockState(door).onUse(corridor, player, new BlockHitResult(Vec3d.ofCenter(door), entrance.outwardFacing(), door, false));
            context.assertTrue(closed.isAccepted() && M5GameTestSupport.doorAll(corridor, entrance, false, MembraneState.NONE), "再點一次：整面關門");
            context.assertTrue(M5GameTestSupport.panelsNot(corridor, entrance, 0).isEmpty(),
                    "M9_CORRIDOR_PANEL_WRITTEN：入口艙不拼板（關門之後）：" + M5GameTestSupport.panelsNot(corridor, entrance, 0));
            ChamberControllerBlock.refreshState(corridor, entrance.controllerPos());
            context.assertTrue(M5GameTestSupport.panelsNot(corridor, entrance, 0).isEmpty() && M5GameTestSupport.lamp(corridor, entrance) == 0,
                    "M9_CORRIDOR_PANEL_WRITTEN：入口 Controller 協調之後 panel 仍是 0、燈號 0：lamp=" + M5GameTestSupport.lamp(corridor, entrance));
            corridorPanelsZero(context, corridor, bounds, entrance, "開關門與協調之後");
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("M9_CORRIDOR_PANELS entrance={} bulkheadsScanned={}", entrance.controllerPos().toShortString(), scanned);
            fixture.finishUnentered();
            awaitWall(context, tick + 1, () -> fixture.manager.releaseComplete(fixture.session), ignored -> {
                fixture.assertComplete();
                context.complete();
            });
        });
    }

    /**
     * V20：原艙的燈號依序沒電（0）→ 待機（1）→ 就緒（2）→ 旅程中（3），比較器照舊（0、3、7、11）。gateway 換成 test 的 {@link LampGateway}（{@code start} 回 STAGING、
     * presence 由 test 設定）。燈號改變前後 Controller 的 block entity 是同一個物件；只有燈號不同的那一次協調（把世界裡的燈號以授權寫入改回 0，ChamberState 仍是
     * ARMED）把燈號寫回 3，ChamberState 與 block entity 的 NBT 都不變。提早 return 的分支（Controller 的 cachedState 與世界不一致，{@code refreshNow} 開頭的核對）
     * 不寫燈號；cachedState 一致之後的下一次協調才寫。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_origin_lamp_sequence_to_armed", tickLimit = 100)
    public void m9_origin_lamp_sequence_to_armed(TestContext context) {
        var frame = ChamberGameTestBuilder.buildForSession(context, true, Direction.NORTH, false);
        var world = context.getWorld();
        var pos = frame.controllerPos();
        var player = participant(context, true);
        context.waitAndRun(2, () -> {
            var gateway = new LampGateway(world, pos);
            Runnable restore = useGateway(context, gateway);
            try {
                var controller = ChamberGameTestBuilder.controller(context);
                ChamberControllerBlock.refreshState(world, pos);
                lampAndState(context, frame, 0, ChamberState.INVALID, 0, "沒電");
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                lampAndState(context, frame, 1, ChamberState.IDLE, 3, "待機（門開著）");
                context.assertTrue(useController(context, frame, player).isAccepted(), "參與者在艙內、經 Controller 關門");
                lampAndState(context, frame, 2, ChamberState.READY, 7, "就緒（start 回 STAGING）");
                gateway.presence = ChamberSessionGateway.Presence.ACTIVE;
                ChamberControllerBlock.refreshState(world, pos);
                lampAndState(context, frame, 3, ChamberState.ARMED, 11, "旅程中");
                context.assertTrue(ChamberGameTestBuilder.controller(context) == controller, "M9_LAMP_REPLACED_ENTITY：燈號改變前後 block entity 是同一個物件");
                // 只有燈號不同：協調把燈號寫回 3，ChamberState 不變（changeState 不寫），block entity 的 NBT 不變。
                var nbt = controller.createNbt(world.getRegistryManager());
                staleLamp(world, pos, 0);
                context.assertEquals(M5GameTestSupport.lamp(world, frame), 0, "前提：世界裡的燈號改回 0");
                ChamberControllerBlock.refreshState(world, pos);
                lampAndState(context, frame, 3, ChamberState.ARMED, 11, "燈號不同時寫回");
                context.assertTrue(ChamberGameTestBuilder.controller(context) == controller
                        && controller.createNbt(world.getRegistryManager()).equals(nbt), "M9_LAMP_CHANGED_ENTITY：燈號寫入不改 block entity 與它的 NBT");
                // 提早 return 的分支：cachedState 與世界不一致時不寫燈號。
                staleLamp(world, pos, 0);
                controller.setCachedState(world.getBlockState(pos).with(ChamberControllerBlock.LAMP, 2));
                ChamberControllerBlock.refreshState(world, pos);
                context.assertTrue(world.getBlockState(pos).get(ChamberControllerBlock.LAMP) == 0 && controller.chamberState() == ChamberState.ARMED,
                        "M9_LAMP_WRITTEN_ON_EARLY_RETURN：提早 return 的分支不寫燈號：lamp=" + world.getBlockState(pos).get(ChamberControllerBlock.LAMP));
                controller.setCachedState(world.getBlockState(pos));
                ChamberControllerBlock.refreshState(world, pos);
                lampAndState(context, frame, 3, ChamberState.ARMED, 11, "cachedState 一致之後寫回");
            } finally {
                restore.run();
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
                world.getServer().getPlayerManager().remove(player);
            }
            context.complete();
        });
    }

    /**
     * V20 的旗標（plan Task 4，技術席 PT-I1）：Controller 正前方（艙外）放一個面向它的 observer，Controller 頂上放一段紅石線、由旁邊的紅石塊點亮（紅石線供電給
     * Controller）。供電登記、observer 靜止之後，在固定的電位下讓燈號依序改變 5 次（2 就緒、3 旅程中、4 通道開、3、2：關門、presence ACTIVE、PASSAGE、COLLAPSE、NONE，
     * 每一 tick 一次）。從第一次改變的前一個 tick 到最後一次改變之後 4 個 tick，每 tick 讀 observer：沒有 POWERED、也沒有排程的 tick（脈衝 0 次）；紅石線的方塊狀態
     * （含強度）一直不變。燈號以 {@code FORCE_STATE} 寫入、不做形狀更新，observer 才不會觸發（原版推論）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_lamp_flags_do_not_pulse_observer", tickLimit = 200)
    public void m9_lamp_flags_do_not_pulse_observer(TestContext context) {
        var frame = ChamberGameTestBuilder.buildForSession(context, true, Direction.NORTH, false);
        var world = context.getWorld();
        var pos = frame.controllerPos();
        var player = participant(context, true);
        var observer = context.getAbsolutePos(ChamberGameTestBuilder.CONTROLLER.north());
        var wire = context.getAbsolutePos(ChamberGameTestBuilder.CONTROLLER.up());
        var gateway = new LampGateway(world, pos);
        // 收尾只做一次：成功路徑在完成之前呼叫；失敗與 tickLimit 逾時由 useGateway 的 TestListener 呼叫（callback 不再執行時也會換回 gateway、移走玩家）。
        var removed = new java.util.concurrent.atomic.AtomicBoolean();
        Runnable removePlayer = () -> { if (!removed.getAndSet(true)) world.getServer().getPlayerManager().remove(player); };
        Runnable restore = useGateway(context, gateway, removePlayer);
        Runnable cleanup = () -> { restore.run(); removePlayer.run(); };
        context.waitAndRun(2, () -> {
            try {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_WIRE);
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up().north(), Blocks.REDSTONE_BLOCK);
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.north(), Blocks.OBSERVER.getDefaultState().with(ObserverBlock.FACING, Direction.SOUTH));
            } catch (RuntimeException | Error failure) { cleanup.run(); throw failure; }
            int placed = Math.toIntExact(context.getTick());
            M5GameTestSupport.whenTicks(context, placed + 1, 60, () -> ChamberGameTestBuilder.controller(context).chamberUuid() != null
                    && M5GameTestSupport.lamp(world, frame) == 1 && world.isReceivingRedstonePower(pos)
                    && !world.getBlockState(observer).get(ObserverBlock.POWERED) && !world.getBlockTickScheduler().isQueued(observer, Blocks.OBSERVER), settled -> {
                var wireBefore = world.getBlockState(wire);
                var observed = new ObserverWindow(wireBefore, cleanup);
                observerStep(context, frame, gateway, player, observer, wire, settled + 1, 0, observed, () -> {
                    try {
                        context.assertEquals(observed.lamps, List.of(2, 3, 4, 3, 2), "M9_LAMP_SEQUENCE：燈號依序 2、3、4、3、2");
                        context.assertEquals(observed.comparators, List.of(7, 11, 15, 11, 7), "比較器依序 7、11、15、11、7（不變的對照表）");
                        context.assertEquals(observed.pulses, List.of(), "M9_LAMP_PULSED_OBSERVER：燈號改變不得讓 observer 觸發");
                        context.assertEquals(observed.wireChanges, List.of(), "M9_LAMP_CHANGED_WIRE：相鄰紅石線的強度不變");
                        context.assertTrue(gateway.starts >= 2, "就緒兩次都由 start 回 STAGING：starts=" + gateway.starts);
                    } finally { cleanup.run(); }
                    context.complete();
                });
            }, () -> "M9_T4_PRECONDITION：供電登記、燈號 1、observer 靜止：lamp=" + M5GameTestSupport.lamp(world, frame)
                    + " powered=" + world.isReceivingRedstonePower(pos) + " observer=" + world.getBlockState(observer), null);
        });
    }

    /**
     * V20（技術席 PT-M6）：燈號由 1 變 0 的那一次協調是斷電且停用的協調（停用只寫 registry、斷電以不送鄰格更新的寫法移走紅石塊，兩者都不觸發協調）。在同一次協調之後、
     * 下一次協調之前（直接呼叫一次協調再立刻讀），保護已解除到 OFF：{@code completeReconciliation} 照樣完成（燈號寫在事後核對之後）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_lamp_change_completes_reconciliation_same_refresh", tickLimit = 100)
    public void m9_lamp_change_completes_reconciliation_same_refresh(TestContext context) {
        var frame = build(context, true);
        var world = context.getWorld();
        var pos = frame.controllerPos();
        var shell = ChamberGeometry.localToWorld(frame, 0, 3, 3);
        context.waitAndRun(2, () -> {
            var power = context.getAbsolutePos(ChamberGameTestBuilder.CONTROLLER.up());
            context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
            var uuid = ChamberGameTestBuilder.controller(context).chamberUuid();
            var registry = ChamberRegistryState.get(world.getServer()).registry();
            context.assertTrue(uuid != null && M5GameTestSupport.lamp(world, frame) == 1, "前提：登記、待機（燈號 1）");
            context.assertTrue(new ChamberLifecycleService(registry).setEnabled(uuid, false), "停用（只寫 registry，不協調）");
            world.setBlockState(power, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
            context.assertTrue(!world.isReceivingRedstonePower(pos) && M5GameTestSupport.lamp(world, frame) == 1
                            && registry.records().get(uuid).powerState() == ChamberPowerState.POWERED && !ChamberProtectionService.get().mayMutate(world, shell),
                    "前提：斷電與停用都還沒協調（燈號 1、POWERED、受保護）");
            ChamberControllerBlock.refreshState(world, pos);
            context.assertEquals(M5GameTestSupport.lamp(world, frame), 0, "這一次協調把燈號由 1 改成 0");
            context.assertEquals(registry.records().get(uuid).powerState(), ChamberPowerState.OFF, "斷電返還完成：OFF");
            context.assertTrue(ChamberProtectionService.get().mayMutate(world, shell),
                    "M9_LAMP_BLOCKED_RECONCILIATION：同一次協調就完成核對、解除保護（燈號寫在事後核對之後）");
            context.complete();
        });
    }

    // ---------------------------------------------------------------- M9 T5：外殼合金轉換（spec 6.1.5；V24、V25）
    // 外殼格、裝飾格與合金目標一律由 test 自己由 local 座標與朝向推得（M5GameTestSupport.shellCell、decoration、alloyTarget；T6A 起是 spec 文末修訂 R-3 的裝飾表），
    // 不讀 production 的 ShellTargets。
    // default run 不配置宇宙：presence COLLAPSE、舊列與 HOME 列、一般門列的永久封存在 M5 run 與 Corridor 段（plan [P-3]）。每案一個 batch（plan [P-2]）。

    /**
     * V25：以基岩蓋（M8 以前的艙）、供電登記。登記的那一次刷新（放紅石塊的鄰格更新同步協調）外殼 192 格都是合金，逐格等於裝飾表（T6A，spec 文末修訂 R-3；58 個裝飾格、
     * 134 格一般合金）；門（開關、量子膜、回家標記；不看 T4 同一次刷新補寫的 {@code panel}）、Controller（不看燈號）與 interior 都不變；記一則 INFO（艙體 UUID、
     * 寫入 192 格），之後再刷新不再寫、不再記。轉好之後經世界的 {@code WorldChamberBlockView.cellAt} 判定：裝飾格都是外殼格、整座艙結構有效（T1 規格席 S-M1）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_bedrock_origin_converts_on_registration", tickLimit = 100)
    public void m9_bedrock_origin_converts_on_registration(TestContext context) {
        var frame = ChamberGameTestBuilder.buildWithShell(context, false, Direction.NORTH, Blocks.BEDROCK.getDefaultState());
        var world = context.getWorld();
        context.waitAndRun(2, () -> {
            try (var capture = new LogCapture("quantumchamber")) {
                context.assertTrue(M5GameTestSupport.bedrockShellCells(world, frame) == M5GameTestSupport.SHELL_CELLS, "前提：192 格外殼都是基岩");
                var before = notShell(world, frame);
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                var uuid = ChamberGameTestBuilder.controller(context).chamberUuid();
                context.assertTrue(uuid != null, "供電之後登記");
                assertShellConverted(context, world, frame, "登記的那一次刷新");
                var after = notShell(world, frame);
                context.assertTrue(before.equals(after), "M9_SHELL_TOUCHED_OTHERS：外殼轉換不碰門、Controller、interior：" + changed(before, after));
                var infos = conversionInfos(capture, uuid);
                context.assertTrue(infos.size() == 1 && infos.getFirst().contains("寫入 192 格"), "M9_SHELL_INFO：轉換完成記一則 INFO（艙體、格數）：" + infos);
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                context.assertTrue(conversionInfos(capture, uuid).size() == 1, "M9_SHELL_INFO_REPEATED：已轉好的艙再刷新不寫、不記：" + conversionInfos(capture, uuid));
                assertShellCellsInWorld(context, world, frame, "轉好之後");
            } finally {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
            }
            context.complete();
        });
    }

    /**
     * V25：玩家以一般合金新蓋的艙（裝飾格放的也是一般合金）。登記之前沒有裝飾；登記的那一次刷新寫好 58 個裝飾格（134 格仍是一般合金，INFO 記寫入 58 格；T6A，spec 文末
     * 修訂 R-10 的 V25）。裝飾格經世界的 {@code cellAt} 判定為外殼格（T1 規格席 S-M1）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_alloy_origin_gets_strips_on_registration", tickLimit = 100)
    public void m9_alloy_origin_gets_strips_on_registration(TestContext context) {
        var frame = ChamberGameTestBuilder.buildWithShell(context, false, Direction.NORTH, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
        var world = context.getWorld();
        context.waitAndRun(2, () -> {
            try (var capture = new LogCapture("quantumchamber")) {
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                context.assertTrue(ChamberGameTestBuilder.controller(context).chamberUuid() == null && M5GameTestSupport.decorationCells(world, frame).isEmpty()
                        && M5GameTestSupport.bedrockShellCells(world, frame) == 0, "M9_STRIP_BEFORE_REGISTRATION：未登記的艙沒有裝飾：" + M5GameTestSupport.decorationCells(world, frame));
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                var uuid = ChamberGameTestBuilder.controller(context).chamberUuid();
                context.assertTrue(uuid != null, "供電之後登記");
                assertShellConverted(context, world, frame, "登記的那一次刷新");
                var infos = conversionInfos(capture, uuid);
                context.assertTrue(infos.size() == 1 && infos.getFirst().contains("寫入 58 格"), "M9_SHELL_INFO：只補寫 58 個裝飾格：" + infos);
                assertShellCellsInWorld(context, world, frame, "補寫裝飾之後");
            } finally {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
            }
            context.complete();
        });
    }

    /**
     * V25（spec 6.1.3、6.1.5「當機與部分完成」）：已登記的艙外殼一半是基岩（模擬轉換到一半當機；含燈條格 local (4,6,0)），另一個燈條格 local (2,6,0) 仍是目標。
     * T6A（spec 文末修訂 R-10 的 V25）：另把光柱格 local (0,3,2) 的 {@code facing} 改掉（不在放回基岩的格裡）。這個混合外殼經世界的 {@code cellAt} 判定有效（基岩、一般合金、
     * 裝飾合金都是外殼格；T1 規格席 S-M1），Controller 仍是待機；下一次刷新補完（192 格都是目標，記第二則 INFO、寫入的格數等於放回的基岩數加改掉的裝飾格數），待機不變。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_mixed_shell_valid_and_completed_next_refresh", tickLimit = 100)
    public void m9_mixed_shell_valid_and_completed_next_refresh(TestContext context) {
        var frame = ChamberGameTestBuilder.buildWithShell(context, false, Direction.NORTH, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
        var world = context.getWorld();
        context.waitAndRun(2, () -> {
            try (var capture = new LogCapture("quantumchamber")) {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                var uuid = ChamberGameTestBuilder.controller(context).chamberUuid();
                context.assertTrue(uuid != null, "供電之後登記");
                assertShellConverted(context, world, frame, "登記的那一次刷新");
                state(context, ChamberState.IDLE, 3);
                var half = new ArrayList<BlockPos>();
                int index = 0;
                for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
                    if (!M5GameTestSupport.shellCell(x, y, z)) continue;
                    boolean keepStrip = x == 2 && y == 6 && z == 0, forceStrip = x == 4 && y == 6 && z == 0, turned = x == 0 && y == 3 && z == 2;
                    if (!keepStrip && !turned && (forceStrip || index % 2 == 0)) half.add(new BlockPos(x, y, z));
                    index++;
                }
                M5GameTestSupport.revertShell(world, frame, half, List.of());
                var turnedState = M5GameTestSupport.turnDecoration(world, frame, new BlockPos(0, 3, 2));
                var turnedCell = ChamberGeometry.localToWorld(frame, 0, 3, 2);
                context.assertTrue(M5GameTestSupport.bedrockShellCells(world, frame) == half.size()
                                && world.getBlockState(ChamberGeometry.localToWorld(frame, 2, 6, 0)).equals(M5GameTestSupport.alloyTarget(frame.outwardFacing(), 2, 6, 0))
                                && world.getBlockState(turnedCell).equals(turnedState)
                                && !turnedState.equals(M5GameTestSupport.alloyTarget(frame.outwardFacing(), 0, 3, 2)),
                        "前提：外殼混合（基岩 " + half.size() + " 格、燈條 local (2,6,0) 仍是目標、光柱 local (0,3,2) 的 facing 被改掉）");
                var view = new WorldChamberBlockView(world);
                var strip = ChamberGeometry.localToWorld(frame, 2, 6, 0);
                var bedrockStrip = ChamberGeometry.localToWorld(frame, 4, 6, 0);
                context.assertTrue(view.cellAt(strip) == ChamberCell.BEDROCK && view.cellAt(bedrockStrip) == ChamberCell.BEDROCK && view.cellAt(turnedCell) == ChamberCell.BEDROCK,
                        "M9_MIXED_CELL：裝飾合金與基岩經世界的 cellAt 都是外殼格：" + view.cellAt(strip) + " " + view.cellAt(bedrockStrip) + " " + view.cellAt(turnedCell));
                var result = new ChamberDetector().validate(view, frame);
                context.assertTrue(result.valid(), "M9_MIXED_INVALID：基岩與合金混合的外殼有效：" + result.failures());
                state(context, ChamberState.IDLE, 3);
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                assertShellConverted(context, world, frame, "下一次刷新");
                state(context, ChamberState.IDLE, 3);
                var infos = conversionInfos(capture, uuid);
                context.assertTrue(infos.size() == 2 && infos.getLast().contains("寫入 " + (half.size() + 1) + " 格"),
                        "M9_SHELL_INFO：補完時再記一則，格數等於放回的基岩數加改掉的裝飾格數（" + (half.size() + 1) + "）：" + infos);
            } finally {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
            }
            context.complete();
        });
    }

    /**
     * V25：未登記的艙不轉；已登記但結構不完整（A0r）的艙不轉、不補缺格。同一座以基岩蓋的艙：沒有電時刷新不登記、192 格仍是基岩；供電登記的那一次刷新就轉（對照）。之後一格外殼
     * 挖成空氣、另一格放回基岩（有電，A0r：INVALID、比較器 0）→ 刷新：基岩不轉、空氣不補。把缺的格補回（合金）之後下一次刷新才轉，回到待機。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_unregistered_and_incomplete_not_converted", tickLimit = 100)
    public void m9_unregistered_and_incomplete_not_converted(TestContext context) {
        var frame = ChamberGameTestBuilder.buildWithShell(context, false, Direction.NORTH, Blocks.BEDROCK.getDefaultState());
        var world = context.getWorld();
        var hole = ChamberGeometry.localToWorld(frame, 0, 3, 3);
        var old = ChamberGeometry.localToWorld(frame, 6, 3, 3);
        context.waitAndRun(2, () -> {
            try {
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                context.assertTrue(ChamberGameTestBuilder.controller(context).chamberUuid() == null, "沒有電：不登記");
                context.assertTrue(M5GameTestSupport.bedrockShellCells(world, frame) == M5GameTestSupport.SHELL_CELLS,
                        "M9_UNREGISTERED_CONVERTED：未登記的艙不轉：基岩 " + M5GameTestSupport.bedrockShellCells(world, frame) + " 格");
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                context.assertTrue(ChamberGameTestBuilder.controller(context).chamberUuid() != null, "供電之後登記");
                assertShellConverted(context, world, frame, "登記的那一次刷新（對照）");
                M5GameTestSupport.revertShell(world, frame, List.of(new BlockPos(6, 3, 3)), List.of());
                ChamberProtectionService.get().authorizedMutation(() -> world.setBlockState(hole, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE));
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                context.assertTrue(world.getBlockState(old).isOf(Blocks.BEDROCK) && world.getBlockState(hole).isAir(),
                        "M9_INCOMPLETE_CONVERTED：結構不完整時不轉、不補：" + world.getBlockState(old) + " " + world.getBlockState(hole));
                state(context, ChamberState.INVALID, 0);
                ChamberProtectionService.get().authorizedMutation(() -> world.setBlockState(hole, ModBlocks.ADAPTIVE_ALLOY.getDefaultState(),
                        Block.NOTIFY_LISTENERS | Block.FORCE_STATE));
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                assertShellConverted(context, world, frame, "補回缺格之後的下一次刷新");
                state(context, ChamberState.IDLE, 3);
            } finally {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
            }
            context.complete();
        });
    }

    /**
     * V25（技術席 PT-M6）：旅程中（presence ACTIVE，gateway 換成 test 的 {@link LampGateway}）不轉、裝飾也不補：外殼在登記的那一次刷新就轉好，所以 ACTIVE 期間以授權寫入放回
     * 一格基岩（local (0,3,3)）、把裝飾格（燈條格 local (2,6,0)）改成一般合金（{@code deco=0}），刷新兩次之後兩格都不變。之後在一次真正的轉換中（presence 回到 NONE 的那一次刷新），step 0 在轉換之前讀、
     * 轉換之後 step 1～4 每 tick 讀兩個貼著外殼、面向這兩格的 observer（艙外）：脈衝 0 次（{@code POWERED} 與排程的 tick 都沒有）；這次刷新把兩格轉回目標。外殼以
     * {@code FORCE_STATE} 寫入、不做形狀更新，observer 才不會觸發（原版推論）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_active_trip_not_converted_and_no_observer_pulse", tickLimit = 200)
    public void m9_active_trip_not_converted_and_no_observer_pulse(TestContext context) {
        var frame = ChamberGameTestBuilder.buildForSessionWithShell(context, true, Direction.NORTH, ModBlocks.ADAPTIVE_ALLOY.getDefaultState());
        var world = context.getWorld();
        var pos = frame.controllerPos();
        var oldLocal = new BlockPos(0, 3, 3);
        var stripLocal = new BlockPos(2, 6, 0);
        var oldCell = ChamberGeometry.localToWorld(frame, 0, 3, 3);
        var stripCell = ChamberGeometry.localToWorld(frame, 2, 6, 0);
        var along = frame.outwardFacing().rotateYCounterclockwise();
        // 艙外、貼著外殼：側牆那格的外側（面向 +local x，即 along），燈條格的門面前方（面向艙內）。
        var shellObserver = oldCell.offset(along.getOpposite());
        var stripObserver = stripCell.offset(frame.outwardFacing());
        var observers = List.of(shellObserver, stripObserver);
        var gateway = new LampGateway(world, pos);
        Runnable restore = useGateway(context, gateway);
        Runnable cleanup = () -> { restore.run(); context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR); };
        context.waitAndRun(2, () -> {
            try {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                context.assertTrue(ChamberGameTestBuilder.controller(context).chamberUuid() != null, "供電之後登記");
                assertShellConverted(context, world, frame, "登記的那一次刷新（presence NONE）");
                gateway.presence = ChamberSessionGateway.Presence.ACTIVE;
                ChamberControllerBlock.refreshState(world, pos);
                state(context, ChamberState.ARMED, 11);
                world.setBlockState(shellObserver, Blocks.OBSERVER.getDefaultState().with(ObserverBlock.FACING, along));
                world.setBlockState(stripObserver, Blocks.OBSERVER.getDefaultState().with(ObserverBlock.FACING, frame.outwardFacing().getOpposite()));
            } catch (RuntimeException | Error failure) { cleanup.run(); throw failure; }
            int placed = Math.toIntExact(context.getTick());
            M5GameTestSupport.whenTicks(context, placed + 1, 60, () -> observers.stream().allMatch(observer -> !world.getBlockState(observer).get(ObserverBlock.POWERED)
                    && !world.getBlockTickScheduler().isQueued(observer, Blocks.OBSERVER)), settled -> {
                try {
                    M5GameTestSupport.revertShell(world, frame, List.of(oldLocal), List.of(stripLocal));
                    ChamberControllerBlock.refreshState(world, pos);
                    ChamberControllerBlock.refreshState(world, pos);
                    context.assertTrue(M5GameTestSupport.reverted(world, frame, List.of(oldLocal), List.of(stripLocal)),
                            "M9_SHELL_CONVERTED_DURING_TRIP：presence ACTIVE 時不轉、裝飾也不補：" + world.getBlockState(oldCell) + " " + world.getBlockState(stripCell));
                    state(context, ChamberState.ARMED, 11);
                } catch (RuntimeException | Error failure) { cleanup.run(); throw failure; }
                var pulses = new ArrayList<String>();
                shellObserverStep(context, frame, gateway, observers, settled + 1, 0, pulses, cleanup, () -> {
                    try {
                        context.assertEquals(pulses, List.of(), "M9_SHELL_PULSED_OBSERVER：外殼轉換不得讓貼著外殼的 observer 觸發");
                        assertShellConverted(context, world, frame, "presence 回到 NONE 的那一次刷新");
                    } finally { cleanup.run(); }
                    context.complete();
                });
            }, () -> "M9_T5_PRECONDITION：observer 靜止：" + observers.stream().map(observer -> world.getBlockState(observer).toString()).toList(), null);
        });
    }

    /**
     * {@link #m9_active_trip_not_converted_and_no_observer_pulse} 的觀察窗口第 {@code step} 個 tick（{@code start + step}）：先讀兩個 observer（反映之前的 tick），step 0 讀完之後把
     * presence 改回 NONE、刷新一次（真正的轉換）；step 1～4 是轉換之後的 4 個 tick。每個 tick 只排一個 callback。
     */
    private static void shellObserverStep(TestContext context, ChamberFrame frame, LampGateway gateway, List<BlockPos> observers, int start, int step,
            List<String> pulses, Runnable cleanup, Runnable done) {
        context.runAtTick(start + step, () -> {
            try {
                var world = context.getWorld();
                for (var observer : observers)
                    if (world.getBlockState(observer).get(ObserverBlock.POWERED) || world.getBlockTickScheduler().isQueued(observer, Blocks.OBSERVER))
                        pulses.add("step " + step + " " + observer.toShortString() + "：" + world.getBlockState(observer));
                if (step == 0) {
                    gateway.presence = ChamberSessionGateway.Presence.NONE;
                    ChamberControllerBlock.refreshState(world, frame.controllerPos());
                }
            } catch (RuntimeException | Error failure) {
                cleanup.run();
                throw failure;
            }
            if (step < 4) shellObserverStep(context, frame, gateway, observers, start, step + 1, pulses, cleanup, done);
            else done.run();
        });
    }

    /** 192 格外殼逐格等於裝飾表（T6A，spec 文末修訂 R-3；test 自己推得），帶裝飾的恰是表上的 58 格。 */
    private static void assertShellConverted(TestContext context, ServerWorld world, ChamberFrame frame, String step) {
        var mismatches = M5GameTestSupport.shellMismatches(world, frame);
        context.assertTrue(mismatches.isEmpty(), "M9_SHELL_NOT_CONVERTED（" + step + "）：外殼 192 格逐格等於裝飾表：" + mismatches);
        context.assertTrue(M5GameTestSupport.decorationCells(world, frame).equals(M5GameTestSupport.expectedDecorationCells(frame)),
                "M9_STRIPS_WRONG（" + step + "）：帶裝飾的恰是表上的 58 格：" + M5GameTestSupport.decorationCells(world, frame).size());
    }

    /** T1 規格席 S-M1：世界裡的裝飾格（T6A；帶 {@code deco} 的合金）經 {@code WorldChamberBlockView.cellAt} 是外殼格，整座艙經它判定結構有效。 */
    private static void assertShellCellsInWorld(TestContext context, ServerWorld world, ChamberFrame frame, String step) {
        var view = new WorldChamberBlockView(world);
        for (var strip : M5GameTestSupport.expectedDecorationCells(frame))
            context.assertTrue(view.cellAt(strip) == ChamberCell.BEDROCK, "M9_STRIP_NOT_SHELL（" + step + "）：" + strip.toShortString() + " 的 cellAt=" + view.cellAt(strip));
        var result = new ChamberDetector().validate(view, frame);
        context.assertTrue(result.valid(), "M9_CONVERTED_INVALID（" + step + "）：" + result.failures());
    }

    // ---------------------------------------------------------------- M9 T6A：外殼裝飾的朝向、能量柱（spec 文末修訂 R-3、R-8；V24、V25、V33）

    /**
     * T6A Step 0 第 4 點（V24、V25 的朝向）：T5 的外殼案都朝北，這一案以朝東的一般合金艙登記：登記的那一次刷新外殼逐格等於裝飾表（test 自己由 local 座標與朝向推得），
     * 帶裝飾的恰是表上的 58 格，記一則 INFO「寫入 58 格」；裝飾格經世界的 {@code cellAt} 都是外殼格、結構有效。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_alloy_origin_decorations_east", tickLimit = 100)
    public void m9_alloy_origin_decorations_east(TestContext context) {
        var frame = ChamberGameTestBuilder.build(context, false, Direction.EAST, false);
        var world = context.getWorld();
        var power = frame.controllerPos().up();
        context.waitAndRun(2, () -> {
            try (var capture = new LogCapture("quantumchamber")) {
                context.assertTrue(M5GameTestSupport.decorationCells(world, frame).isEmpty(), "前提：未登記的朝東合金艙沒有裝飾");
                world.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState());
                var uuid = world.getBlockEntity(frame.controllerPos()) instanceof ChamberControllerBlockEntity controller ? controller.chamberUuid() : null;
                context.assertTrue(uuid != null, "供電之後登記");
                assertShellConverted(context, world, frame, "朝東、登記的那一次刷新");
                var infos = conversionInfos(capture, uuid);
                context.assertTrue(infos.size() == 1 && infos.getFirst().contains("寫入 58 格"), "M9_SHELL_INFO：朝東的艙登記時寫 58 個裝飾格：" + infos);
                assertShellCellsInWorld(context, world, frame, "朝東、轉好之後");
            } finally {
                world.setBlockState(power, Blocks.AIR.getDefaultState());
            }
            context.complete();
        });
    }

    /**
     * V33（default）：朝東的原艙，燈號 3（旅程中：test 的 {@link LampGateway} 把 presence 設成 ACTIVE）時，Controller 的排程刻（每 20 ticks）送出的 {@code DUST} 封包至少一個、
     * 全部落在能量柱三格（local (3,2..4,3)）的方塊範圍內、count=0；收到的所有粒子封包以 {@code M7ExploreTripGameTests.particles()} 的同一條件（{@code DUST_COLOR_TRANSITION}
     * 或 {@code END_ROD}、而且 count＞0）過濾之後是空集合（艙體輝光的 count 是 0）。送出前後艙內 125 格方塊與艙內實體不變。觀察者在艙外、32 格內。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_column_origin_armed_emits_dust_column", tickLimit = 200)
    public void m9_column_origin_armed_emits_dust_column(TestContext context) {
        var frame = ChamberGameTestBuilder.buildForSession(context, true, Direction.EAST, false);
        var world = context.getWorld();
        var pos = frame.controllerPos();
        var power = pos.up();
        var packets = new ArrayList<ParticleS2CPacket>();
        var observer = participant(context, false, packets);
        var outside = context.getAbsolutePos(new BlockPos(1, 2, 1));
        observer.refreshPositionAndAngles(outside.getX() + 0.5, outside.getY(), outside.getZ() + 0.5, 0, 0);
        var gateway = new LampGateway(world, pos);
        Runnable restore = useGateway(context, gateway);
        Runnable cleanup = () -> {
            restore.run();
            world.setBlockState(power, Blocks.AIR.getDefaultState());
            world.getServer().getPlayerManager().remove(observer);
        };
        context.waitAndRun(2, () -> {
            List<net.minecraft.block.BlockState> interiorBefore;
            List<UUID> entitiesBefore;
            try {
                world.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState());
                context.assertTrue(world.getBlockEntity(pos) instanceof ChamberControllerBlockEntity controller && controller.chamberUuid() != null, "供電之後登記");
                gateway.presence = ChamberSessionGateway.Presence.ACTIVE;
                ChamberControllerBlock.refreshState(world, pos);
                context.assertEquals(3, M5GameTestSupport.lamp(world, frame), "M9_COLUMN_PRECONDITION：燈號 3（旅程中）");
                interiorBefore = interior(world, frame);
                entitiesBefore = interiorEntities(world, frame);
                packets.clear();
            } catch (RuntimeException | Error failure) { cleanup.run(); throw failure; }
            context.waitAndRun(25, () -> {
                try {
                    var dust = M5GameTestSupport.dustPackets(packets);
                    var cells = M5GameTestSupport.columnCells(frame);
                    context.assertEquals(3, M5GameTestSupport.lamp(world, frame), "M9_COLUMN_LAMP：觀察期間燈號仍是 3");
                    context.assertTrue(!dust.isEmpty(), "M9_COLUMN_MISSING：排程刻送出能量柱的 DUST 封包：收到 " + packets.size() + " 個粒子封包");
                    context.assertTrue(M5GameTestSupport.dustInsideCells(dust, cells), "M9_COLUMN_OUTSIDE：DUST 封包都在能量柱三格內、count=0："
                            + dust.stream().map(packet -> packet.getX() + "," + packet.getY() + "," + packet.getZ() + " count=" + packet.getCount()).toList());
                    context.assertTrue(M5GameTestSupport.arrivalEffectLike(packets).isEmpty(), "M9_COLUMN_LOOKS_LIKE_ARRIVAL：以 T12A 的辨認條件過濾是空集合");
                    context.assertTrue(interior(world, frame).equals(interiorBefore), "M9_COLUMN_TOUCHED_BLOCKS：艙內 125 格方塊不變");
                    context.assertTrue(interiorEntities(world, frame).equals(entitiesBefore), "M9_COLUMN_TOUCHED_ENTITIES：艙內實體不變");
                } finally { cleanup.run(); }
                context.complete();
            });
        });
    }

    /**
     * V33（default）：燈號 0（沒電）、1（待機）、2（就緒：參與者經 Controller 關門，start 回 STAGING）時直接呼叫 {@code ChamberColumnEmitter.emit} 不送 {@code DUST}；Controller
     * 所在 chunk 未載入時不送、也不載入那個 chunk；燈號 3 時 32 格外的觀察者收不到（移回 32 格內的對照收得到）。燈號沿用 T4 的 {@link LampGateway} 做法。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_column_absent_for_other_lamps_and_unloaded", tickLimit = 100)
    public void m9_column_absent_for_other_lamps_and_unloaded(TestContext context) {
        var frame = ChamberGameTestBuilder.buildForSession(context, true, Direction.NORTH, false);
        var world = context.getWorld();
        var pos = frame.controllerPos();
        var packets = new ArrayList<ParticleS2CPacket>();
        var observer = participant(context, false, packets);
        var outside = context.getAbsolutePos(new BlockPos(1, 2, 1));
        observer.refreshPositionAndAngles(outside.getX() + 0.5, outside.getY(), outside.getZ() + 0.5, 0, 0);
        var player = participant(context, true);
        context.waitAndRun(2, () -> {
            var gateway = new LampGateway(world, pos);
            Runnable restore = useGateway(context, gateway);
            try {
                ChamberControllerBlock.refreshState(world, pos);
                lampAndState(context, frame, 0, ChamberState.INVALID, 0, "沒電");
                noColumn(context, world, pos, packets, "燈號 0");
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                lampAndState(context, frame, 1, ChamberState.IDLE, 3, "待機（門開著）");
                noColumn(context, world, pos, packets, "燈號 1");
                context.assertTrue(useController(context, frame, player).isAccepted(), "參與者在艙內、經 Controller 關門");
                lampAndState(context, frame, 2, ChamberState.READY, 7, "就緒（start 回 STAGING）");
                noColumn(context, world, pos, packets, "燈號 2");
                // Controller 所在 chunk 未載入：不送、不載入。
                var distant = pos.add(100000, 0, 100000);
                context.assertTrue(!world.isChunkLoaded(distant), "控制組遠方 chunk 未載入");
                packets.clear();
                ChamberColumnEmitter.emit(world, distant);
                context.assertTrue(packets.isEmpty() && !world.isChunkLoaded(distant), "M9_COLUMN_UNLOADED：未載入的 Controller 不送、不強載 chunk");
                // 燈號 3：32 格外收不到，移回之後收得到（對照）。
                gateway.presence = ChamberSessionGateway.Presence.ACTIVE;
                ChamberControllerBlock.refreshState(world, pos);
                lampAndState(context, frame, 3, ChamberState.ARMED, 11, "旅程中");
                var near = observer.getPos();
                observer.refreshPositionAndAngles(pos.getX() + 100, pos.getY(), pos.getZ(), 0, 0);
                packets.clear();
                ChamberColumnEmitter.emit(world, pos);
                context.assertTrue(M5GameTestSupport.dustPackets(packets).isEmpty(), "M9_COLUMN_FAR：32 格外的觀察者收不到能量柱");
                observer.refreshPositionAndAngles(near.x, near.y, near.z, 0, 0);
                packets.clear();
                ChamberColumnEmitter.emit(world, pos);
                context.assertTrue(!M5GameTestSupport.dustPackets(packets).isEmpty(), "M9_COLUMN_CONTROL：32 格內的觀察者收得到（對照）");
            } finally {
                restore.run();
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
                world.getServer().getPlayerManager().remove(observer);
                world.getServer().getPlayerManager().remove(player);
            }
            context.complete();
        });
    }

    /** 直接呼叫 {@code ChamberColumnEmitter.emit}，斷言沒有 {@code DUST} 封包。 */
    private static void noColumn(TestContext context, ServerWorld world, BlockPos pos, List<ParticleS2CPacket> packets, String step) {
        packets.clear();
        ChamberColumnEmitter.emit(world, pos);
        context.assertTrue(M5GameTestSupport.dustPackets(packets).isEmpty(), "M9_COLUMN_UNEXPECTED：" + step + " 不送能量柱：" + M5GameTestSupport.dustPackets(packets).size());
    }

    /** 艙內 125 格（local 1～5）的方塊狀態，依 local 座標順序。 */
    private static List<net.minecraft.block.BlockState> interior(ServerWorld world, ChamberFrame frame) {
        var result = new ArrayList<net.minecraft.block.BlockState>();
        for (int x = 1; x <= 5; x++) for (int y = 1; y <= 5; y++) for (int z = 1; z <= 5; z++) result.add(world.getBlockState(ChamberGeometry.localToWorld(frame, x, y, z)));
        return result;
    }

    /** 艙內的實體（UUID，排序）。 */
    private static List<UUID> interiorEntities(ServerWorld world, ChamberFrame frame) {
        return world.getOtherEntities(null, ChamberGeometry.interiorBox(frame)).stream().map(net.minecraft.entity.Entity::getUuid).sorted().toList();
    }

    /** 7×7×7 中外殼以外的 151 格（門 25、Controller、interior 125），門與 Controller 去掉 {@code panel}、{@code lamp}（{@code M5GameTestSupport.withoutAppearance}）。 */
    private static java.util.Map<BlockPos, net.minecraft.block.BlockState> notShell(ServerWorld world, ChamberFrame frame) {
        var cells = new java.util.LinkedHashMap<BlockPos, net.minecraft.block.BlockState>();
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) {
            if (M5GameTestSupport.shellCell(x, y, z)) continue;
            var pos = ChamberGeometry.localToWorld(frame, x, y, z);
            cells.put(pos, M5GameTestSupport.withoutAppearance(world.getBlockState(pos)));
        }
        return cells;
    }

    /** 兩份 {@link #notShell} 之間不同的格（最多 8 格）。 */
    private static List<String> changed(java.util.Map<BlockPos, net.minecraft.block.BlockState> before, java.util.Map<BlockPos, net.minecraft.block.BlockState> after) {
        return before.keySet().stream().filter(pos -> !before.get(pos).equals(after.get(pos))).limit(8)
                .map(pos -> pos.toShortString() + "：" + before.get(pos) + "→" + after.get(pos)).toList();
    }

    /** 這座原艙的外殼轉換 INFO（「外殼轉成自適應合金」、含艙體 UUID）的訊息。 */
    private static List<String> conversionInfos(LogCapture capture, UUID chamber) {
        return capture.matching(org.apache.logging.log4j.Level.INFO, "外殼轉成自適應合金", chamber.toString()).stream().map(LogCapture.Entry::message).toList();
    }

    /** M9 T5（spec 第 13 節的精確替換，V24、V25）：外殼格是基岩或合金（{@code WorldChamberBlockView} 的外殼格；登記之後外殼會轉成合金）。 */
    private static boolean shellCellAt(TestContext context, BlockPos pos) {
        return new WorldChamberBlockView(context.getWorld()).cellAt(pos) == ChamberCell.BEDROCK;
    }

    /** 燈號、ChamberState 與比較器（{@link #state}）。 */
    private static void lampAndState(TestContext context, ChamberFrame frame, int lamp, ChamberState state, int signal, String step) {
        context.assertEquals(M5GameTestSupport.lamp(context.getWorld(), frame), lamp, "M9_LAMP：" + step + " 的燈號");
        state(context, state, signal);
    }

    /** 把世界裡的燈號改成 {@code lamp}（授權寫入、不做形狀更新），模擬 Controller 方塊與 ChamberState 不一致。只在 testmod 寫 LAMP。 */
    private static void staleLamp(ServerWorld world, BlockPos pos, int lamp) {
        ChamberProtectionService.get().authorizedMutation(world, pos, () -> world.setBlockState(pos,
                world.getBlockState(pos).with(ChamberControllerBlock.LAMP, lamp), Block.NOTIFY_LISTENERS | Block.FORCE_STATE));
    }

    /** 有限等待（比照 {@code M2CorridorGameTests} 的 whenUntil：牆鐘 60 秒、tick 90000）：每個 tick 檢查一次，成立時執行 {@code ready}；逾時以斷言失敗。 */
    private static void awaitWall(TestContext context, int tick, java.util.function.BooleanSupplier condition, java.util.function.IntConsumer ready) {
        awaitWall(context, tick, condition, ready, System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(60));
    }

    private static void awaitWall(TestContext context, int tick, java.util.function.BooleanSupplier condition, java.util.function.IntConsumer ready, long deadline) {
        context.runAtTick(tick, () -> {
            if (condition.getAsBoolean()) {
                ready.accept(tick);
                return;
            }
            context.assertTrue(tick < 90_000 && System.nanoTime() < deadline, "M9_WAIT_TIMEOUT：有限等待逾時（tick=" + tick + "）");
            awaitWall(context, tick + 1, condition, ready, deadline);
        });
    }

    /**
     * 走廊這一頁的租約範圍內、已載入的 chunk 裡每個 bulkhead 的 {@code panel} 都是 0（spec 5.2「不寫：走廊幾何、走廊入口、走廊世界裡任何艙」）。只讀已載入的 chunk
     * （不載入）；回傳掃到的 bulkhead 數。下限（T4 規格席 S-M1）：掃到的 bulkhead 多於 25 格、而且至少一格不在入口艙的 7×7×7 內，否則 chunk 沒載入或範圍不對時
     * 會默默變成只驗入口艙。
     */
    private static int corridorPanelsZero(TestContext context, ServerWorld corridor, net.minecraft.util.math.BlockBox bounds, ChamberFrame entrance, String when) {
        var entranceCells = new java.util.HashSet<BlockPos>();
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) entranceCells.add(ChamberGeometry.localToWorld(entrance, x, y, z));
        int count = 0;
        int outsideEntrance = 0;
        var wrong = new ArrayList<String>();
        for (int cx = bounds.getMinX() >> 4; cx <= bounds.getMaxX() >> 4; cx++) for (int cz = bounds.getMinZ() >> 4; cz <= bounds.getMaxZ() >> 4; cz++) {
            var chunk = corridor.getChunkManager().getWorldChunk(cx, cz);
            if (chunk == null) continue;
            for (int x = Math.max(bounds.getMinX(), cx << 4); x <= Math.min(bounds.getMaxX(), (cx << 4) + 15); x++)
                for (int z = Math.max(bounds.getMinZ(), cz << 4); z <= Math.min(bounds.getMaxZ(), (cz << 4) + 15); z++)
                    for (int y = bounds.getMinY(); y <= bounds.getMaxY(); y++) {
                        var pos = new BlockPos(x, y, z);
                        var state = chunk.getBlockState(pos);
                        if (!state.isOf(ModBlocks.QUANTUM_BULKHEAD)) continue;
                        count++;
                        if (!entranceCells.contains(pos)) outsideEntrance++;
                        if (state.get(QuantumBulkheadBlock.PANEL) != 0 && wrong.size() < 8) wrong.add(pos.toShortString() + " panel=" + state.get(QuantumBulkheadBlock.PANEL));
                    }
        }
        context.assertTrue(count > 25 && outsideEntrance >= 1,
                "M9_CORRIDOR_SCAN_TOO_SMALL：走廊這一頁掃到的 bulkhead（" + when + "）：共 " + count + "，入口艙外 " + outsideEntrance);
        context.assertTrue(wrong.isEmpty(), "M9_CORRIDOR_PANEL_WRITTEN：走廊這一頁的 bulkhead（" + when + "）：" + wrong);
        return count;
    }

    /**
     * 這個 test 期間改用 {@code gateway}。test 結束（通過、失敗、tickLimit 逾時）時一定換回原本的 gateway（原版 TestListener）；同步路徑另可呼叫回傳的 Runnable
     * 提早換回（只在目前仍是 {@code gateway} 時換）。
     */
    private static Runnable useGateway(TestContext context, ChamberSessionGateway gateway) {
        return useGateway(context, gateway, () -> { });
    }

    /** 同上；test 結束時另執行 {@code alsoOnEnd}（必須可重複呼叫）。 */
    private static Runnable useGateway(TestContext context, ChamberSessionGateway gateway, Runnable alsoOnEnd) {
        var saved = ChamberSessions.gateway();
        Runnable restore = () -> { if (ChamberSessions.gateway() == gateway) ChamberSessions.install(saved); };
        M5GameTestSupport.gameTestState(context).addListener(new TestListener() {
            @Override public void onStarted(GameTestState test) { }
            @Override public void onPassed(GameTestState test, TestRunContext run) { restore.run(); alsoOnEnd.run(); }
            @Override public void onFailed(GameTestState test, TestRunContext run) { restore.run(); alsoOnEnd.run(); }
            @Override public void onRetry(GameTestState lastState, GameTestState nextState, TestRunContext run) { }
        });
        ChamberSessions.install(gateway);
        return restore;
    }

    /** {@link #m9_lamp_flags_do_not_pulse_observer} 的觀察紀錄與收尾。 */
    private static final class ObserverWindow {
        final net.minecraft.block.BlockState wireBefore;
        final Runnable cleanup;
        final List<Integer> lamps = new ArrayList<>(), comparators = new ArrayList<>();
        final List<String> pulses = new ArrayList<>(), wireChanges = new ArrayList<>();
        ObserverWindow(net.minecraft.block.BlockState wireBefore, Runnable cleanup) { this.wireBefore = wireBefore; this.cleanup = cleanup; }
    }

    /**
     * observer 觀察窗口的第 {@code step} 個 tick（{@code start + step}）：先讀 observer 與紅石線（反映之前的 tick），再做這一 tick 的燈號改變（step 1～5）；
     * step 0 是第一次改變的前一個 tick，step 9 是最後一次改變之後 4 個 tick。每個 tick 只排一個 callback，前一步才排下一步（避開同一 tick 多個 callback 的先後）。
     */
    private static void observerStep(TestContext context, ChamberFrame frame, LampGateway gateway, ServerPlayerEntity player, BlockPos observer, BlockPos wire,
            int start, int step, ObserverWindow window, Runnable done) {
        context.runAtTick(start + step, () -> {
            try {
                var world = context.getWorld();
                var pos = frame.controllerPos();
                if (world.getBlockState(observer).get(ObserverBlock.POWERED) || world.getBlockTickScheduler().isQueued(observer, Blocks.OBSERVER))
                    window.pulses.add("step " + step + "：" + world.getBlockState(observer));
                if (!world.getBlockState(wire).equals(window.wireBefore)) window.wireChanges.add("step " + step + "：" + world.getBlockState(wire));
                switch (step) {
                    case 1 -> context.assertTrue(useController(context, frame, player).isAccepted(), "參與者經 Controller 關門");
                    case 2 -> { gateway.presence = ChamberSessionGateway.Presence.ACTIVE; ChamberControllerBlock.refreshState(world, pos); }
                    case 3 -> { gateway.presence = ChamberSessionGateway.Presence.PASSAGE; ChamberControllerBlock.refreshState(world, pos); }
                    case 4 -> { gateway.presence = ChamberSessionGateway.Presence.COLLAPSE; ChamberControllerBlock.refreshState(world, pos); }
                    case 5 -> { gateway.presence = ChamberSessionGateway.Presence.NONE; ChamberControllerBlock.refreshState(world, pos); }
                    default -> { }
                }
                if (step >= 1 && step <= 5) {
                    window.lamps.add(M5GameTestSupport.lamp(world, frame));
                    window.comparators.add(world.getBlockState(pos).getComparatorOutput(world, pos));
                }
            } catch (RuntimeException | Error failure) {
                window.cleanup.run();
                throw failure;
            }
            if (step < 9) observerStep(context, frame, gateway, player, observer, wire, start, step + 1, window, done);
            else done.run();
        });
    }

    /**
     * M9 T4 的燈號序列用的 session gateway：只對 {@code pos} 的 Controller（這個 test 的艙）回 test 設定的 presence、{@code start} 回 STAGING（就緒）、返還一律成功並回到 NONE；
     * 其他艙的這三個方法交給建立時的 gateway。其他方法用預設。M9 T5（階段二實測）：原本對每一座艙都回同一個 presence，Controller 每 20 tick 排程刷新，前面 test
     * 留下、沒有供電的艙在 ACTIVE 期間刷新時呼叫 returnToOrigin，把這個 test 的 presence 改回 NONE。
     */
    private static final class LampGateway implements ChamberSessionGateway {
        private final ServerWorld world;
        private final BlockPos pos;
        private final ChamberSessionGateway fallback = ChamberSessions.gateway();
        private Presence presence = Presence.NONE;
        private int starts;
        LampGateway(ServerWorld world, BlockPos pos) { this.world = world; this.pos = pos.toImmutable(); }
        private boolean ours(ServerWorld w, ChamberControllerBlockEntity controller) { return w == world && controller.getPos().equals(pos); }
        private boolean ours(UUID uuid) { return world.getBlockEntity(pos) instanceof ChamberControllerBlockEntity be && uuid.equals(be.chamberUuid()); }
        @Override public Presence presence(net.minecraft.server.MinecraftServer server, UUID uuid) { return ours(uuid) ? presence : fallback.presence(server, uuid); }
        @Override public StartResult start(ServerWorld w, ChamberControllerBlockEntity controller, List<UUID> participants) {
            if (!ours(w, controller)) return fallback.start(w, controller, participants);
            starts++;
            return StartResult.STAGING;
        }
        @Override public boolean returnToOrigin(ServerWorld w, ChamberControllerBlockEntity controller) {
            if (!ours(w, controller)) return fallback.returnToOrigin(w, controller);
            presence = Presence.NONE;
            return true;
        }
    }

    // ---------------------------------------------------------------- M9 T6：生存取得（spec 6.1.4、6.1.7、6.1.8 與 v1.3 勘誤 E-1；V27、V29、V30）
    // fake 生存玩家用 ConnectedGameTestPlayer（讀得到 actionbar），手上是鐵鎬，站在門外（M5GameTestSupport.connectOutside）。開始挖用原生 START_DESTROY_BLOCK
    // （Fabric 在 processBlockBreakingAction 的開頭觸發 AttackBlockCallback）；挖完直接呼叫 tryBreakBlock：原版 finishMining 在挖掘進度足夠時呼叫的就是它，Fabric 的
    // PlayerBlockBreakEvents.BEFORE 注入在它的 onBreak 之前（javap、Fabric 原始碼）。M9 提示的 key 以字面值斷言（不讀 production 常數）。
    // default run 不配置宇宙：「同艙另一端有旅程」、拆控制器之後投影 lamp＝5、A9（舊列永久封存解除之後）在 M5 run（plan [P-3]）。每案一個 batch（plan [P-2]）。

    private static final String MINE_REFUSED = "message.quantumchamber.m9.mine_refused";
    private static final String DISMANTLE_REQUIRES_CREATIVE = "message.quantumchamber.maintenance.dismantle_requires_creative";
    private static final String DISMANTLED = "message.quantumchamber.maintenance.dismantled";

    /**
     * V27：未登記的艙（以合金蓋、沒有供電）的合金、艙門、控制器，生存玩家用鐵鎬挖：開始挖不被拒（沒有任何提示），挖完方塊移除、掉回自己各一個（沒有附加資料：控制器不帶
     * block entity 資料）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_unregistered_blocks_drop", tickLimit = 100)
    public void m9_unregistered_blocks_drop(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        var hooks = new M2CorridorGameTests.TestHooks();
        context.waitAndRun(2, () -> {
            try {
                ChamberControllerBlock.refreshState(world, frame.controllerPos());
                context.assertTrue(ChamberGameTestBuilder.controller(context).chamberUuid() == null, "M9_T6_PRECONDITION：沒有供電、未登記");
                var miner = miner(context, hooks, frame, Items.IRON_PICKAXE);
                minedBack(context, miner, world, ChamberGeometry.localToWorld(frame, 0, 3, 0), dev.quantumchamber.registry.ModItems.ADAPTIVE_ALLOY, "未登記的外殼");
                minedBack(context, miner, world, ChamberGeometry.localToWorld(frame, 3, 3, 0), dev.quantumchamber.registry.ModItems.QUANTUM_BULKHEAD, "未登記的艙門");
                minedBack(context, miner, world, frame.controllerPos(), dev.quantumchamber.registry.ModItems.CHAMBER_CONTROLLER, "未登記的控制器");
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            hooks.release();
            context.complete();
        });
    }

    /**
     * V27（[D-40]、[D-43]）：已登記的原艙，三種情況都「開始挖就被拒（server 的 AttackBlockCallback 回 FAIL、恰一則 {@code m9.mine_refused}、沒有創造模式拆除的字句）、
     * 挖完也被 BEFORE 拒絕（再一則 {@code m9.mine_refused}）、方塊仍在、沒有掉落、鐵鎬不扣耐久」：
     * <ol>
     * <li>POWERED（外殼、控制器）；</li>
     * <li>OFF 但這個 instance 還沒協調過（registry 記 OFF，像開服讀回；斷電不送鄰格更新，沒有協調；外殼）；</li>
     * <li>OFF、已協調，但 Controller 此刻有紅石輸入（紅石塊不送鄰格更新，還沒協調；外殼、艙門）。</li>
     * </ol>
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_powered_unreconciled_or_redstone_refused", tickLimit = 100)
    public void m9_powered_unreconciled_or_redstone_refused(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        var pos = frame.controllerPos();
        var power = context.getAbsolutePos(ChamberGameTestBuilder.CONTROLLER.up());
        var shell = ChamberGeometry.localToWorld(frame, 0, 3, 0);
        var door = ChamberGeometry.localToWorld(frame, 3, 3, 0);
        var hooks = new M2CorridorGameTests.TestHooks();
        hooks.add(() -> context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR));
        context.waitAndRun(2, () -> {
            try {
                var registry = ChamberRegistryState.get(world.getServer()).registry();
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                var uuid = ChamberGameTestBuilder.controller(context).chamberUuid();
                context.assertTrue(uuid != null && registry.records().get(uuid).powerState() == ChamberPowerState.POWERED, "M9_T6_PRECONDITION：供電登記、POWERED");
                var miner = miner(context, hooks, frame, Items.IRON_PICKAXE);
                // 1. POWERED。
                refused(context, miner, world, shell, ModBlocks.ADAPTIVE_ALLOY, "POWERED 的外殼");
                refused(context, miner, world, pos, ModBlocks.CHAMBER_CONTROLLER, "POWERED 的控制器");
                // 2. OFF 但這個 instance 還沒協調過。
                quietPower(world, power, false);
                registry.setPowerState(uuid, ChamberPowerState.OFF);
                context.assertTrue(!world.isReceivingRedstonePower(pos) && !ChamberProtectionService.get().mayMutate(world, shell),
                        "M9_T6_PRECONDITION：registry 記 OFF、沒有紅石輸入，但還沒協調（受保護）");
                refused(context, miner, world, shell, ModBlocks.ADAPTIVE_ALLOY, "OFF、還沒協調的外殼");
                // 3. OFF、已協調、Controller 有紅石輸入。
                ChamberControllerBlock.refreshState(world, pos);
                context.assertTrue(registry.records().get(uuid).powerState() == ChamberPowerState.OFF && ChamberProtectionService.get().mayMutate(world, shell),
                        "M9_T6_PRECONDITION：協調之後 OFF、保護解除");
                quietPower(world, power, true);
                context.assertTrue(world.isReceivingRedstonePower(pos) && ChamberProtectionService.get().mayMutate(world, shell),
                        "M9_T6_PRECONDITION：Controller 有紅石輸入、下一次協調之前仍是已核對的 OFF");
                refused(context, miner, world, shell, ModBlocks.ADAPTIVE_ALLOY, "OFF、已協調、有紅石輸入的外殼");
                refused(context, miner, world, door, ModBlocks.QUANTUM_BULKHEAD, "OFF、已協調、有紅石輸入的艙門");
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            hooks.release();
            context.complete();
        });
    }

    /**
     * V27（A0r，v1.1 規格席 S-I1）：已登記、斷電協調到 OFF、閒置的原艙。生存玩家挖裝飾格（燈條格，掉一般合金）與一格艙門（掉艙門），registry 紀錄保留、結構不完整。重新供電：燈號 0、
     * 比較器 0，挖另一格外殼被拒（{@code m9.mine_refused}）；缺格現在是空氣，不是艙體方塊，所以有電也補得上（1.3.3 S2），放下的是一般合金（{@code deco=0}、{@code facing=north}；
     * T6A），補上之後立刻受保護。斷電、協調到 OFF 之後艙門也補回（關門、{@code panel=0}），結構恢復完整；下一次協調外殼逐格等於裝飾表。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_idle_origin_shell_drops_then_a0r", tickLimit = 100)
    public void m9_idle_origin_shell_drops_then_a0r(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        var pos = frame.controllerPos();
        var strip = ChamberGeometry.localToWorld(frame, 2, 6, 0);
        var door = ChamberGeometry.localToWorld(frame, 1, 1, 0);
        var hooks = new M2CorridorGameTests.TestHooks();
        hooks.add(() -> context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR));
        context.waitAndRun(2, () -> {
            try {
                var registry = ChamberRegistryState.get(world.getServer()).registry();
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                var uuid = ChamberGameTestBuilder.controller(context).chamberUuid();
                context.assertTrue(uuid != null && world.getBlockState(strip).equals(M5GameTestSupport.alloyTarget(frame.outwardFacing(), 2, 6, 0)), "M9_T6_PRECONDITION：供電登記、裝飾格（燈條格）已轉好");
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
                ChamberControllerBlock.refreshState(world, pos);
                context.assertTrue(registry.records().get(uuid).powerState() == ChamberPowerState.OFF && ChamberProtectionService.get().mayMutate(world, strip),
                        "M9_T6_PRECONDITION：斷電協調到 OFF、保護解除");
                lampAndState(context, frame, 0, ChamberState.INVALID, 0, "OFF、閒置");
                var miner = miner(context, hooks, frame, Items.IRON_PICKAXE);
                var player = miner.player();
                minedBack(context, miner, world, strip, dev.quantumchamber.registry.ModItems.ADAPTIVE_ALLOY, "裝飾格（燈條格，掉一般合金）");
                minedBack(context, miner, world, door, dev.quantumchamber.registry.ModItems.QUANTUM_BULKHEAD, "艙門");
                context.assertTrue(registry.records().containsKey(uuid), "M9_RECORD_REMOVED：挖外殼與艙門不是拆除，registry 紀錄保留");
                context.assertTrue(!new ChamberDetector().validate(new WorldChamberBlockView(world), frame).valid(), "M9_T6_PRECONDITION：缺兩格，結構不完整");
                // A0r：重新供電。
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                lampAndState(context, frame, 0, ChamberState.INVALID, 0, "A0r（重新供電、結構不完整）");
                refused(context, miner, world, ChamberGeometry.localToWorld(frame, 0, 3, 0), ModBlocks.ADAPTIVE_ALLOY, "A0r 挖另一格外殼");
                player.setStackInHand(Hand.MAIN_HAND, new ItemStack(dev.quantumchamber.registry.ModItems.ADAPTIVE_ALLOY));
                placeInto(player, world, frame, new BlockPos(1, 6, 0), new BlockPos(2, 6, 0));
                context.assertTrue(world.getBlockState(strip).equals(ModBlocks.ADAPTIVE_ALLOY.getDefaultState()) && player.getMainHandStack().isEmpty(),
                        "S2_GAP_GUARDED：重新供電時補得回缺格，放下的是一般合金（deco=0、facing=north）：" + world.getBlockState(strip) + " " + player.getMainHandStack());
                context.assertTrue(!world.setBlockState(strip, Blocks.AIR.getDefaultState()) && world.getBlockState(strip).isOf(ModBlocks.ADAPTIVE_ALLOY),
                        "S2_REFILLED_GAP_UNGUARDED：補回的合金是艙體方塊，立刻受保護");
                // 斷電、協調到 OFF 之後補艙門。
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
                ChamberControllerBlock.refreshState(world, pos);
                context.assertTrue(registry.records().get(uuid).powerState() == ChamberPowerState.OFF, "M9_T6_PRECONDITION：再斷電協調到 OFF");
                player.setStackInHand(Hand.MAIN_HAND, new ItemStack(dev.quantumchamber.registry.ModItems.QUANTUM_BULKHEAD));
                placeInto(player, world, frame, new BlockPos(0, 1, 0), new BlockPos(1, 1, 0));
                context.assertTrue(world.getBlockState(door).equals(ModBlocks.QUANTUM_BULKHEAD.getDefaultState()) && player.getMainHandStack().isEmpty(),
                        "M9_DOOR_NOT_REFILLED：艙門補回（預設狀態：關門、panel=0）：" + world.getBlockState(door));
                context.assertTrue(new ChamberDetector().validate(new WorldChamberBlockView(world), frame).valid(), "M9_A0R_STILL_INVALID：補回之後結構完整");
                ChamberControllerBlock.refreshState(world, pos);
                assertShellConverted(context, world, frame, "補回之後的下一次協調");
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            hooks.release();
            context.complete();
        });
    }

    /**
     * V27（spec 6.1.7 第 5 點）：已登記、OFF、已協調的原艙，生存玩家用鐵鎬挖控制器：開始挖不被拒；挖完由 BEFORE 經 {@code dismantleOrigin} 拆除（{@code tryBreakBlock} 回 false：
     * 取消原版的第二次移除），控制器變成空氣、block entity 已移除、registry 紀錄移除，恰掉一個控制器（沒有 block entity 資料）。同位置重建（新身分）之後用石鎬拆：拆除成功、
     * 不掉落（{@code needs_iron_tool}）。再重建一次，創造模式的拆除照舊（{@code maintenance.dismantled}）。「有電時不拆除」由保留的既有案
     * {@link #native_attack_rejects_survival_projection_mismatch_and_distant_player} 守。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_survival_dismantle_controller", tickLimit = 200)
    public void m9_survival_dismantle_controller(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        var pos = frame.controllerPos();
        var hooks = new M2CorridorGameTests.TestHooks();
        hooks.add(() -> context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR));
        var ids = new UUID[2];
        context.waitAndRun(2, () -> {
            ConnectedGameTestPlayer miner;
            try {
                ids[0] = poweredThenOff(context, frame, "第一座");
                miner = miner(context, hooks, frame, Items.IRON_PICKAXE);
                dismantled(context, miner, world, frame, ids[0], true, "鐵鎬");
                world.setBlockState(pos, ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, frame.outwardFacing()));
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            context.waitAndRun(2, () -> {
                try {
                    ids[1] = poweredThenOff(context, frame, "重建（石鎬）");
                    context.assertTrue(!ids[1].equals(ids[0]), "M9_T6_PRECONDITION：同位置重建是新身分");
                    miner.player().setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.STONE_PICKAXE));
                    dismantled(context, miner, world, frame, ids[1], false, "石鎬");
                    world.setBlockState(pos, ModBlocks.CHAMBER_CONTROLLER.getDefaultState().with(ChamberControllerBlock.FACING, frame.outwardFacing()));
                } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
                context.waitAndRun(2, () -> {
                    try {
                        var third = poweredThenOff(context, frame, "重建（創造模式）");
                        var registry = ChamberRegistryState.get(world.getServer()).registry();
                        var player = miner.player();
                        player.changeGameMode(GameMode.CREATIVE);
                        M5GameTestSupport.hud(miner);
                        startMining(player, world, pos);
                        var told = M5GameTestSupport.hud(miner);
                        context.assertTrue(world.getBlockState(pos).isAir() && !registry.records().containsKey(third), "M9_CREATIVE_DISMANTLE：創造模式的拆除照舊");
                        context.assertTrue(told.overlays().equals(List.of(DISMANTLED)) && told.m9Overlays().isEmpty(),
                                "M9_CREATIVE_DISMANTLE_TEXT：創造模式拆除的字句照舊、沒有 M9 提示：" + told);
                        takeDrops(world, pos);
                    } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
                    hooks.release();
                    context.complete();
                });
            });
        });
    }

    /**
     * V27（[D-43]、6.1.7 閘門 3）：已登記、OFF、已協調的原艙，開始挖一格外殼時條件成立（不被拒、沒有提示）；挖的期間在 Controller 上方接上紅石塊（不送鄰格更新：下一次協調之前
     * 仍是已核對的 OFF，保護也解除），挖完被 BEFORE 拒絕：{@code tryBreakBlock} 回 false、恰一則 {@code m9.mine_refused}、方塊仍在、沒有掉落、不扣耐久。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_repower_during_mining_refused_by_before", tickLimit = 100)
    public void m9_repower_during_mining_refused_by_before(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        var pos = frame.controllerPos();
        var power = context.getAbsolutePos(ChamberGameTestBuilder.CONTROLLER.up());
        var shell = ChamberGeometry.localToWorld(frame, 0, 3, 0);
        var hooks = new M2CorridorGameTests.TestHooks();
        hooks.add(() -> context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR));
        context.waitAndRun(2, () -> {
            try {
                poweredThenOff(context, frame, "原艙");
                var miner = miner(context, hooks, frame, Items.IRON_PICKAXE);
                var player = miner.player();
                M5GameTestSupport.hud(miner);
                startMining(player, world, shell);
                var started = M5GameTestSupport.hud(miner);
                context.assertTrue(started.m9Overlays().isEmpty() && started.overlays().isEmpty(), "M9_START_REFUSED：開始挖時條件成立、沒有提示：" + started);
                quietPower(world, power, true);
                context.assertTrue(world.isReceivingRedstonePower(pos) && ChamberProtectionService.get().mayMutate(world, shell),
                        "M9_T6_PRECONDITION：挖的期間重新供電、還沒協調（保護仍解除）");
                int damage = player.getMainHandStack().getDamage();
                context.assertTrue(!finishMining(player, shell), "M9_BEFORE_MISSING：挖完被 BEFORE 拒絕");
                var finished = M5GameTestSupport.hud(miner);
                context.assertTrue(finished.m9Overlays().equals(List.of(MINE_REFUSED)), "M9_BEFORE_NO_MESSAGE：挖完被拒送 m9.mine_refused：" + finished);
                context.assertTrue(world.getBlockState(shell).isOf(ModBlocks.ADAPTIVE_ALLOY) && takeDrops(world, shell).isEmpty(),
                        "M9_BEFORE_DROPPED：方塊仍在、沒有掉落：" + world.getBlockState(shell));
                context.assertEquals(player.getMainHandStack().getDamage(), damage, "M9_BEFORE_DAMAGED：不扣耐久");
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            hooks.release();
            context.complete();
        });
    }

    /**
     * V29（spec 6.1.8；v1.3 勘誤 E-1 取代 V29 的凋零那一句）：
     * <ol>
     * <li>三種方塊在 {@code minecraft:wither_immune}、{@code minecraft:dragon_immune}、{@code minecraft:mineable/pickaxe}、{@code minecraft:needs_iron_tool} 中；</li>
     * <li>凋零判斷可破壞方塊的方法（1.21 Yarn：{@code public static boolean WitherEntity.canDestroy(BlockState)}，以 {@code BlockTags.WITHER_IMMUNE} 判斷；T6 Step 0 javap）對三種方塊的
     *     每個狀態回 false（對照：石頭 true、基岩 false）；</li>
     * <li>爆炸抗性 3,600,000；</li>
     * <li>在已登記、有電的原艙側牆外 2 格引爆 TNT：外殼、艙門、控制器（343 格）都不變，沒有這三種物品的掉落物；TNT 另一側的玻璃被炸掉（爆炸確實發生）。</li>
     * </ol>
     * 不斷言「直接呼叫 {@code World.breakBlock} 沒有掉落」（保護只攔 {@code setBlockState}，勘誤節改列已知限制）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_wither_and_tnt_cannot_duplicate", tickLimit = 100)
    public void m9_wither_and_tnt_cannot_duplicate(TestContext context) {
        var frame = build(context, false);
        var world = context.getWorld();
        var hooks = new M2CorridorGameTests.TestHooks();
        hooks.add(() -> context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR));
        context.waitAndRun(2, () -> {
            net.minecraft.entity.TntEntity tnt;
            List<net.minecraft.block.BlockState> before;
            BlockPos glass;
            try {
                context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
                context.assertTrue(ChamberGameTestBuilder.controller(context).chamberUuid() != null, "M9_T6_PRECONDITION：供電登記");
                for (var block : List.of(ModBlocks.ADAPTIVE_ALLOY, ModBlocks.QUANTUM_BULKHEAD, ModBlocks.CHAMBER_CONTROLLER)) {
                    var state = block.getDefaultState();
                    for (var tag : List.of(net.minecraft.registry.tag.BlockTags.WITHER_IMMUNE, net.minecraft.registry.tag.BlockTags.DRAGON_IMMUNE,
                            net.minecraft.registry.tag.BlockTags.PICKAXE_MINEABLE, net.minecraft.registry.tag.BlockTags.NEEDS_IRON_TOOL))
                        context.assertTrue(state.isIn(tag), "M9_TAG_MISSING：" + block + " 在 " + tag.id());
                    for (var each : block.getStateManager().getStates())
                        context.assertTrue(!net.minecraft.entity.boss.WitherEntity.canDestroy(each), "M9_WITHER_CAN_DESTROY：" + each);
                    context.assertEquals(block.getBlastResistance(), 3_600_000.0F, "M9_BLAST_RESISTANCE：" + block);
                }
                context.assertTrue(net.minecraft.entity.boss.WitherEntity.canDestroy(Blocks.STONE.getDefaultState())
                        && !net.minecraft.entity.boss.WitherEntity.canDestroy(Blocks.BEDROCK.getDefaultState()), "M9_T6_PRECONDITION：凋零的判斷對照（石頭可、基岩不可）");
                before = chamberCells(world, frame);
                // 側牆（區域 x=0）外 2 格：離 Controller 上方的紅石塊夠遠，爆炸不會改到供電。
                var wall = ChamberGeometry.localToWorld(frame, 0, 2, 3);
                var inner = ChamberGeometry.localToWorld(frame, 1, 2, 3);
                var outward = java.util.Objects.requireNonNull(Direction.fromVector(wall.getX() - inner.getX(), wall.getY() - inner.getY(), wall.getZ() - inner.getZ()), "不相鄰");
                var at = wall.offset(outward, 2);
                glass = at.offset(outward);
                world.setBlockState(glass, Blocks.GLASS.getDefaultState());
                tnt = new net.minecraft.entity.TntEntity(world, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, null);
                tnt.setFuse(1);
                context.assertTrue(world.spawnEntity(tnt), "M9_T6_PRECONDITION：TNT 生成");
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            var spawned = tnt; var snapshot = before; var witness = glass;
            M5GameTestSupport.whenTicks(context, Math.toIntExact(context.getTick()) + 1, 40, spawned::isRemoved, exploded -> {
                try {
                    context.assertTrue(world.getBlockState(witness).isAir(), "M9_TNT_DID_NOT_EXPLODE：TNT 另一側的玻璃應被炸掉：" + world.getBlockState(witness));
                    var after = chamberCells(world, frame);
                    context.assertTrue(snapshot.equals(after), "M9_TNT_CHANGED_CHAMBER：外殼、艙門、控制器都在、不變");
                    var drops = world.getEntitiesByClass(net.minecraft.entity.ItemEntity.class, chamberBox(frame).expand(6), entity -> entity.getStack().isOf(dev.quantumchamber.registry.ModItems.ADAPTIVE_ALLOY)
                            || entity.getStack().isOf(dev.quantumchamber.registry.ModItems.QUANTUM_BULKHEAD) || entity.getStack().isOf(dev.quantumchamber.registry.ModItems.CHAMBER_CONTROLLER));
                    context.assertTrue(drops.isEmpty(), "M9_TNT_DROPPED：沒有這三種物品的掉落物：" + drops);
                } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
                hooks.release();
                context.complete();
            }, () -> "M9_TNT_NOT_EXPLODED：TNT 沒有在 40 tick 內引爆", hooks);
        });
    }

    /**
     * V30（[Q25]、6.1.4）：伺服器的 recipe manager 有三個配方；3×3 格子照 6.1.4 的圖形放入材料時分別產出 8 個合金、5 個艙門、1 個控制器；九格中任一格空著時沒有任何配方成立。
     * 圖形與材料以字面值寫在這裡（不讀 production 的資料檔）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_recipes_craft_spec_counts", tickLimit = 20)
    public void m9_recipes_craft_spec_counts(TestContext context) {
        var world = context.getWorld();
        var manager = world.getServer().getRecipeManager();
        var alloy = dev.quantumchamber.registry.ModItems.ADAPTIVE_ALLOY;
        for (var id : List.of("adaptive_alloy", "quantum_bulkhead", "chamber_controller"))
            context.assertTrue(manager.get(net.minecraft.util.Identifier.of("quantumchamber", id)).isPresent(), "M9_RECIPE_MISSING：quantumchamber:" + id);
        crafted(context, world, List.of(Items.IRON_INGOT, Items.OBSIDIAN, Items.IRON_INGOT, Items.OBSIDIAN, Items.AMETHYST_SHARD, Items.OBSIDIAN,
                Items.IRON_INGOT, Items.OBSIDIAN, Items.IRON_INGOT), "adaptive_alloy", alloy, 8);
        crafted(context, world, List.of(alloy, Items.AMETHYST_SHARD, alloy, Items.AMETHYST_SHARD, Items.ENDER_PEARL, Items.AMETHYST_SHARD,
                alloy, Items.AMETHYST_SHARD, alloy), "quantum_bulkhead", dev.quantumchamber.registry.ModItems.QUANTUM_BULKHEAD, 5);
        crafted(context, world, List.of(alloy, Items.ENDER_EYE, alloy, Items.ECHO_SHARD, Items.COMPARATOR, Items.ECHO_SHARD,
                alloy, Items.REDSTONE_BLOCK, alloy), "chamber_controller", dev.quantumchamber.registry.ModItems.CHAMBER_CONTROLLER, 1);
        context.complete();
    }

    /**
     * V30（[Q26]、[D-39]）：配方書。一位剛連線的生存玩家：三個配方都還沒解鎖；三個 recipe 進度存在、父進度是 {@code minecraft:recipes/root}、沒有 display（不出現在進度畫面）。
     * 第一次拿到紫水晶碎片之後（下一次玩家 tick 觸發 {@code inventory_changed}）解鎖合金配方，艙門與控制器仍未解鎖；第一次拿到自適應合金之後解鎖艙門與控制器。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_recipe_book_unlocks_on_shard_and_alloy", tickLimit = 100)
    public void m9_recipe_book_unlocks_on_shard_and_alloy(TestContext context) {
        var world = context.getWorld();
        var server = world.getServer();
        var hooks = new M2CorridorGameTests.TestHooks();
        var recipes = List.of("adaptive_alloy", "quantum_bulkhead", "chamber_controller").stream().map(id -> net.minecraft.util.Identifier.of("quantumchamber", id)).toList();
        var advancements = List.of("recipes/building/adaptive_alloy", "recipes/redstone/quantum_bulkhead", "recipes/redstone/chamber_controller").stream()
                .map(id -> net.minecraft.util.Identifier.of("quantumchamber", id)).toList();
        ServerPlayerEntity player;
        try {
            var connection = new ConnectedGameTestPlayer(world);
            hooks.add(connection::close);
            player = connection.player();
            player.changeGameMode(GameMode.SURVIVAL);
            player.setNoGravity(true);
            var at = context.getAbsolutePos(new BlockPos(7, 2, 7));
            player.teleport(world, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0);
            for (var id : advancements) {
                var entry = server.getAdvancementLoader().get(id);
                context.assertTrue(entry != null, "M9_ADVANCEMENT_MISSING：" + id);
                context.assertTrue(entry.value().display().isEmpty(), "M9_ADVANCEMENT_VISIBLE：配方書進度不出現在進度畫面：" + id);
                context.assertTrue(entry.value().parent().equals(java.util.Optional.of(net.minecraft.util.Identifier.ofVanilla("recipes/root"))), "M9_ADVANCEMENT_PARENT：" + id);
            }
            for (var id : recipes) context.assertTrue(!player.getRecipeBook().contains(id), "M9_T6_PRECONDITION：剛連線時沒有解鎖 " + id);
            player.getInventory().insertStack(new ItemStack(Items.AMETHYST_SHARD));
        } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
        var p = player;
        M5GameTestSupport.whenTicks(context, 1, 40, () -> p.getRecipeBook().contains(recipes.get(0)), shard -> {
            try {
                context.assertTrue(!p.getRecipeBook().contains(recipes.get(1)) && !p.getRecipeBook().contains(recipes.get(2)),
                        "M9_RECIPE_UNLOCKED_EARLY：只拿到紫水晶碎片時，艙門與控制器的配方還沒解鎖");
                context.assertTrue(p.getAdvancementTracker().getProgress(server.getAdvancementLoader().get(advancements.get(0))).isDone(), "M9_ADVANCEMENT_NOT_DONE：合金的配方書進度完成");
                p.getInventory().insertStack(new ItemStack(dev.quantumchamber.registry.ModItems.ADAPTIVE_ALLOY));
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            M5GameTestSupport.whenTicks(context, shard + 1, 40, () -> p.getRecipeBook().contains(recipes.get(1)) && p.getRecipeBook().contains(recipes.get(2)), alloy -> {
                hooks.release();
                context.complete();
            }, () -> "M9_RECIPE_NOT_UNLOCKED：拿到合金之後艙門與控制器的配方沒有解鎖", hooks);
        }, () -> "M9_RECIPE_NOT_UNLOCKED：拿到紫水晶碎片之後合金的配方沒有解鎖", hooks);
    }

    /**
     * V30（「三種方塊用正確工具挖掉回自己」）：零散放的合金、艙門、控制器（不在任何艙裡、未登記），生存玩家用鐵鎬挖：開始挖不被拒、原版維度的挖掘速度不是 0、挖完掉回自己各一個；
     * 用石鎬挖：方塊移除、不掉落（{@code requiresTool} 與 {@code needs_iron_tool}）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "m9_blocks_mine_back_with_correct_tool", tickLimit = 60)
    public void m9_blocks_mine_back_with_correct_tool(TestContext context) {
        var world = context.getWorld();
        var hooks = new M2CorridorGameTests.TestHooks();
        var blocks = List.<Block>of(ModBlocks.ADAPTIVE_ALLOY, ModBlocks.QUANTUM_BULKHEAD, ModBlocks.CHAMBER_CONTROLLER);
        var items = List.of(dev.quantumchamber.registry.ModItems.ADAPTIVE_ALLOY, dev.quantumchamber.registry.ModItems.QUANTUM_BULKHEAD,
                dev.quantumchamber.registry.ModItems.CHAMBER_CONTROLLER);
        var iron = new ArrayList<BlockPos>(); var stone = new ArrayList<BlockPos>();
        for (int i = 0; i < 3; i++) {
            iron.add(context.getAbsolutePos(new BlockPos(5 + 2 * i, 3, 9)));
            stone.add(context.getAbsolutePos(new BlockPos(5 + 2 * i, 5, 9)));
            world.setBlockState(iron.get(i), blocks.get(i).getDefaultState());
            world.setBlockState(stone.get(i), blocks.get(i).getDefaultState());
        }
        context.waitAndRun(2, () -> {
            try {
                var connection = new ConnectedGameTestPlayer(world);
                hooks.add(connection::close);
                var player = connection.player();
                player.changeGameMode(GameMode.SURVIVAL);
                player.setNoGravity(true);
                var at = context.getAbsolutePos(new BlockPos(7, 3, 7));
                player.teleport(world, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), 0, 0);
                player.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
                for (int i = 0; i < 3; i++) {
                    var pos = iron.get(i);
                    context.assertTrue(world.getBlockState(pos).calcBlockBreakingDelta(player, world, pos) > 0, "M9_UNMINABLE_IN_OVERWORLD：主世界裡鐵鎬的挖掘速度不是 0：" + blocks.get(i));
                    minedBack(context, connection, world, pos, items.get(i), "零散的 " + blocks.get(i) + "（鐵鎬）");
                }
                player.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.STONE_PICKAXE));
                for (int i = 0; i < 3; i++) {
                    var pos = stone.get(i);
                    M5GameTestSupport.hud(connection);
                    startMining(player, world, pos);
                    context.assertTrue(M5GameTestSupport.hud(connection).m9Overlays().isEmpty(), "M9_START_REFUSED：零散方塊開始挖不被拒（石鎬）");
                    context.assertTrue(finishMining(player, pos) && world.getBlockState(pos).isAir(), "M9_NOT_MINED：石鎬照樣挖得掉：" + blocks.get(i));
                    context.assertTrue(takeDrops(world, pos).isEmpty(), "M9_STONE_PICKAXE_DROPPED：石鎬不掉落：" + blocks.get(i));
                }
            } catch (RuntimeException | Error failure) { hooks.releaseAfter(failure); throw failure; }
            hooks.release();
            context.complete();
        });
    }

    /** 生存玩家（ConnectedGameTestPlayer）：在 {@code hooks} 登記關閉、站在門外（{@link M5GameTestSupport#connectOutside}），生存模式，手上是 {@code tool}；先讀掉登入時的封包。 */
    static ConnectedGameTestPlayer miner(TestContext context, M2CorridorGameTests.TestHooks hooks, ChamberFrame frame, net.minecraft.item.Item tool) {
        var connection = M5GameTestSupport.connectOutside(context, hooks, frame);
        var player = connection.player();
        player.changeGameMode(GameMode.SURVIVAL);
        player.setStackInHand(Hand.MAIN_HAND, new ItemStack(tool));
        M5GameTestSupport.hud(connection);
        return connection;
    }

    /** 開始挖：原生 {@code START_DESTROY_BLOCK}（Fabric 在開頭觸發 {@code AttackBlockCallback}；之後才是原版的距離、高度與可修改檢查）。 */
    static void startMining(ServerPlayerEntity player, ServerWorld world, BlockPos pos) {
        player.interactionManager.processBlockBreakingAction(pos, PlayerActionC2SPacket.Action.START_DESTROY_BLOCK, Direction.NORTH, world.getTopY(), 0);
    }

    /** 挖完：原版 {@code finishMining} 在挖掘進度足夠時呼叫的 {@code tryBreakBlock}（Fabric 的 BEFORE 在它的 {@code onBreak} 之前）。 */
    static boolean finishMining(ServerPlayerEntity player, BlockPos pos) {
        return player.interactionManager.tryBreakBlock(pos);
    }

    /** 生存玩家挖 {@code pos}：開始挖沒有任何提示，挖完方塊移除，恰掉一個 {@code item}（沒有附加的 component：控制器即不帶 block entity 資料），也沒有被拒的提示。 */
    private static void minedBack(TestContext context, ConnectedGameTestPlayer miner, ServerWorld world, BlockPos pos, net.minecraft.item.Item item, String step) {
        var player = miner.player();
        takeDrops(world, pos); // 場地在天然地形裡、位置隨機：清場地時，洞穴的苔蘚毯、杜鵑等會變成掉落物落到艙邊，先清掉才只算這次挖出來的
        M5GameTestSupport.hud(miner);
        startMining(player, world, pos);
        var started = M5GameTestSupport.hud(miner);
        context.assertTrue(started.m9Overlays().isEmpty() && started.overlays().isEmpty(), "M9_START_REFUSED（" + step + "）：開始挖不被拒、沒有提示：" + started);
        context.assertTrue(finishMining(player, pos), "M9_NOT_MINED（" + step + "）：挖完移除");
        context.assertTrue(world.getBlockState(pos).isAir(), "M9_NOT_REMOVED（" + step + "）：" + world.getBlockState(pos));
        var drops = takeDrops(world, pos);
        context.assertTrue(drops.size() == 1 && drops.getFirst().isOf(item) && drops.getFirst().getCount() == 1 && drops.getFirst().getComponentChanges().isEmpty(),
                "M9_DROP（" + step + "）：恰掉一個 " + item + "、沒有附加資料：" + drops);
        context.assertTrue(M5GameTestSupport.hud(miner).m9Overlays().isEmpty(), "M9_FINISH_REFUSED（" + step + "）：挖完沒有被拒的提示");
    }

    /**
     * 生存玩家挖 {@code pos} 被拒：模組的 {@code AttackBlockCallback} 直接呼叫回 FAIL；原生開始挖恰一則 {@code m9.mine_refused}（沒有創造模式拆除的字句）；挖完（BEFORE）回 false、
     * 再一則 {@code m9.mine_refused}；方塊仍是 {@code block}、沒有掉落、手上的工具不扣耐久。
     */
    private static void refused(TestContext context, ConnectedGameTestPlayer miner, ServerWorld world, BlockPos pos, Block block, String step) {
        var player = miner.player();
        int damage = player.getMainHandStack().getDamage();
        takeDrops(world, pos); // 同 minedBack：先清掉天然地形落下來的
        context.assertEquals(maintenanceCallback().interact(player, world, Hand.MAIN_HAND, pos, Direction.NORTH), ActionResult.FAIL,
                "M9_ATTACK_NOT_REFUSED（" + step + "）：開始挖的 callback 回 FAIL");
        M5GameTestSupport.hud(miner);
        startMining(player, world, pos);
        var started = M5GameTestSupport.hud(miner);
        context.assertTrue(started.m9Overlays().equals(List.of(MINE_REFUSED)) && !started.overlays().contains(DISMANTLE_REQUIRES_CREATIVE),
                "M9_START_NOT_REFUSED（" + step + "）：開始挖恰一則 m9.mine_refused：" + started);
        context.assertTrue(!finishMining(player, pos), "M9_BEFORE_NOT_REFUSED（" + step + "）：挖完被 BEFORE 拒絕");
        var finished = M5GameTestSupport.hud(miner);
        context.assertTrue(finished.m9Overlays().equals(List.of(MINE_REFUSED)), "M9_BEFORE_NO_MESSAGE（" + step + "）：挖完被拒也送 m9.mine_refused：" + finished);
        context.assertTrue(world.getBlockState(pos).isOf(block), "M9_REFUSED_REMOVED（" + step + "）：方塊仍在：" + world.getBlockState(pos));
        context.assertTrue(takeDrops(world, pos).isEmpty(), "M9_REFUSED_DROPPED（" + step + "）：沒有掉落");
        context.assertEquals(player.getMainHandStack().getDamage(), damage, "M9_REFUSED_DAMAGED（" + step + "）：不扣耐久");
    }

    /**
     * 生存拆除：開始挖不被拒、沒有提示；挖完 {@code tryBreakBlock} 回 false（BEFORE 經 {@code dismantleOrigin} 拆除後取消原版的第二次移除）；控制器變成空氣、原本的 block entity
     * 已移除、registry 沒有 {@code chamber}；{@code drops} 時恰掉一個控制器（沒有 block entity 資料），否則不掉落。
     */
    static void dismantled(TestContext context, ConnectedGameTestPlayer miner, ServerWorld world, ChamberFrame frame, UUID chamber, boolean drops, String step) {
        var player = miner.player();
        var pos = frame.controllerPos();
        var entity = ChamberGameTestBuilder.controller(context);
        var registry = ChamberRegistryState.get(world.getServer()).registry();
        M5GameTestSupport.hud(miner);
        startMining(player, world, pos);
        var started = M5GameTestSupport.hud(miner);
        context.assertTrue(started.m9Overlays().isEmpty() && started.overlays().isEmpty(), "M9_DISMANTLE_START_REFUSED（" + step + "）：開始挖不被拒：" + started);
        context.assertTrue(!finishMining(player, pos), "M9_DISMANTLE_NOT_CANCELLED（" + step + "）：BEFORE 拆除之後取消原版的第二次移除");
        context.assertTrue(world.getBlockState(pos).isAir() && entity.isRemoved() && !registry.records().containsKey(chamber),
                "M9_NOT_DISMANTLED（" + step + "）：控制器移除、registry 紀錄移除：" + world.getBlockState(pos) + " removed=" + entity.isRemoved());
        var dropped = takeDrops(world, pos);
        if (drops) {
            context.assertTrue(dropped.size() == 1 && dropped.getFirst().isOf(dev.quantumchamber.registry.ModItems.CHAMBER_CONTROLLER) && dropped.getFirst().getCount() == 1
                    && dropped.getFirst().getComponentChanges().isEmpty(), "M9_DISMANTLE_DROP（" + step + "）：恰掉一個控制器、沒有 block entity 資料：" + dropped);
        } else {
            context.assertTrue(dropped.isEmpty(), "M9_DISMANTLE_DROPPED（" + step + "）：不掉落：" + dropped);
        }
        context.assertTrue(M5GameTestSupport.hud(miner).m9Overlays().isEmpty(), "M9_DISMANTLE_TOLD（" + step + "）：拆除成功沒有被拒的提示");
    }

    /**
     * 供電（鄰格更新同步協調、登記；剛放下的 Controller 若還在等載入同步，鄰格更新會略過，所以另外直接刷新一次）再斷電、協調到 OFF：回傳 chamber UUID（斷言 OFF、保護解除）。
     */
    static UUID poweredThenOff(TestContext context, ChamberFrame frame, String step) {
        var world = context.getWorld();
        var registry = ChamberRegistryState.get(world.getServer()).registry();
        context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.REDSTONE_BLOCK);
        ChamberControllerBlock.refreshState(world, frame.controllerPos());
        var uuid = ChamberGameTestBuilder.controller(context).chamberUuid();
        context.assertTrue(uuid != null, "M9_T6_PRECONDITION（" + step + "）：供電登記");
        context.setBlockState(ChamberGameTestBuilder.CONTROLLER.up(), Blocks.AIR);
        ChamberControllerBlock.refreshState(world, frame.controllerPos());
        context.assertTrue(registry.records().get(uuid).powerState() == ChamberPowerState.OFF && ChamberProtectionService.get().mayMutate(world, frame.controllerPos()),
                "M9_T6_PRECONDITION（" + step + "）：斷電協調到 OFF、保護解除");
        return uuid;
    }

    /** 在 {@code power} 放上或拿掉紅石塊，不送鄰格更新（Controller 不協調）。 */
    private static void quietPower(ServerWorld world, BlockPos power, boolean on) {
        world.setBlockState(power, (on ? Blocks.REDSTONE_BLOCK : Blocks.AIR).getDefaultState(), Block.NOTIFY_LISTENERS | Block.FORCE_STATE);
    }

    /** 以玩家放置手上的方塊：蹲下（不觸發被點方塊的使用），點區域座標 {@code neighbor} 那一格朝向 {@code hole} 的面（原版 {@code interactBlock}）。 */
    private static ActionResult placeInto(ServerPlayerEntity player, ServerWorld world, ChamberFrame frame, BlockPos neighbor, BlockPos hole) {
        var at = ChamberGeometry.localToWorld(frame, neighbor.getX(), neighbor.getY(), neighbor.getZ());
        var into = ChamberGeometry.localToWorld(frame, hole.getX(), hole.getY(), hole.getZ());
        var side = java.util.Objects.requireNonNull(Direction.fromVector(into.getX() - at.getX(), into.getY() - at.getY(), into.getZ() - at.getZ()), "不相鄰");
        player.setSneaking(true);
        try {
            var hit = new BlockHitResult(Vec3d.ofCenter(at).add(Vec3d.of(side.getVector()).multiply(0.5)), side, at, false);
            return player.interactionManager.interactBlock(player, world, player.getMainHandStack(), Hand.MAIN_HAND, hit);
        } finally {
            player.setSneaking(false);
        }
    }

    /** {@code pos} 附近（1.5 格內）掉落物的物品（複本），讀完就移除，不留給之後的步驟。 */
    static List<ItemStack> takeDrops(ServerWorld world, BlockPos pos) {
        var drops = new ArrayList<ItemStack>();
        for (var entity : world.getEntitiesByClass(net.minecraft.entity.ItemEntity.class, new net.minecraft.util.math.Box(pos).expand(1.5), any -> true)) {
            drops.add(entity.getStack().copy());
            entity.discard();
        }
        return drops;
    }

    /** 這座艙 7×7×7 的 343 格（依區域座標順序）。 */
    private static List<net.minecraft.block.BlockState> chamberCells(ServerWorld world, ChamberFrame frame) {
        var cells = new ArrayList<net.minecraft.block.BlockState>();
        for (int x = 0; x < 7; x++) for (int y = 0; y < 7; y++) for (int z = 0; z < 7; z++) cells.add(world.getBlockState(ChamberGeometry.localToWorld(frame, x, y, z)));
        return cells;
    }

    /** 這座艙 7×7×7 的外框（整格）。 */
    private static net.minecraft.util.math.Box chamberBox(ChamberFrame frame) {
        var bounds = ChamberGeometry.bounds(frame);
        return new net.minecraft.util.math.Box(bounds.getMinX(), bounds.getMinY(), bounds.getMinZ(), bounds.getMaxX() + 1, bounds.getMaxY() + 1, bounds.getMaxZ() + 1);
    }

    /** 3×3 有序合成：{@code grid} 照列放入時是 {@code recipe} 這個配方、產出 {@code count} 個 {@code result}；九格中任一格空著時沒有任何配方成立。 */
    private static void crafted(TestContext context, ServerWorld world, List<net.minecraft.item.Item> grid, String recipe, net.minecraft.item.Item result, int count) {
        var manager = world.getServer().getRecipeManager();
        var stacks = grid.stream().map(ItemStack::new).toList();
        var input = net.minecraft.recipe.input.CraftingRecipeInput.create(3, 3, stacks);
        var match = manager.getFirstMatch(net.minecraft.recipe.RecipeType.CRAFTING, input, world);
        context.assertTrue(match.isPresent() && match.get().id().equals(net.minecraft.util.Identifier.of("quantumchamber", recipe)), "M9_RECIPE_NOT_MATCHED：" + recipe + " → " + match);
        var crafted = match.get().value().craft(input, world.getRegistryManager());
        context.assertTrue(crafted.isOf(result) && crafted.getCount() == count, "M9_RECIPE_COUNT：" + recipe + " 產出 " + count + " 個 " + result + "：" + crafted);
        for (int missing = 0; missing < 9; missing++) {
            var partial = new ArrayList<ItemStack>(stacks);
            partial.set(missing, ItemStack.EMPTY);
            var lacking = manager.getFirstMatch(net.minecraft.recipe.RecipeType.CRAFTING, net.minecraft.recipe.input.CraftingRecipeInput.create(3, 3, partial), world);
            context.assertTrue(lacking.isEmpty(), "M9_RECIPE_MATCHED_WITH_A_GAP：" + recipe + " 第 " + missing + " 格空著時不成立：" + lacking);
        }
    }
}
