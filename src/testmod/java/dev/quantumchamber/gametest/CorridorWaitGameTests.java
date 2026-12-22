package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.corridor.SlotAllocator;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * 1.4.0 W1：走廊配不到空間時，換頁改成留在原本的走廊等待，空出來自動繼續。防的風險：隊伍走著走著被無預警送回原艙、回到走廊起點（1.3.3 實測）；
 * 或者改成等待之後每一隊各占一份、都等第二份，全體卡到藥效結束。
 * <p>每一案都是真的原艙、真的連線假玩家：艙往上疊（每座高 12 格），拉桿通電出發，{@code walkNative} 把玩家移到下一頁，換頁由正式 tick 完成。
 * 新空間周圍的走廊 chunk 由測試先同步生成（只改 chunk 載入，比照 M7 的 {@code pregenerateNewLeases}），不然每一次換頁在測試機上要等十幾秒。
 * 以 {@code NativeCheckpointCases.begin} 起頭：Windows 與 Linux 都真跑。
 */
public final class CorridorWaitGameTests implements FabricGameTest {
    private static final String WAIT_KEY = "message.quantumchamber.m9.corridor_wait.space";
    private static final String FULL_KEY = "message.quantumchamber.m9.start_rejected.corridor_full";
    private static final String BORDER_KEY = "message.quantumchamber.m9.start_rejected.border_too_small";

    /**
     * 兩隊入場：丙兩人、戊一人。測試把走廊其餘的額度占到「放得下一份一頁的空間、放不下一份跨兩頁的空間」（直接向走廊的配置器要；不建幾何、不取票，只占額度）。
     * 丙有一人走到下一頁，隊伍跨兩頁，要的空間配不到：60 ticks 後那一趟仍在進行、兩人都在走廊、門照常可選，滿 200 ticks 收到等待提示。
     * 之後戊斷電離開，丙不用任何操作就自動換頁完成，還是同一趟。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w1_wait_in_place_then_continue", tickLimit = 100000)
    public void team_without_space_waits_in_place_and_continues_when_a_team_leaves(TestContext c) {
        var label = "w1_wait_in_place_then_continue";
        var rig = Rig.begin(c, label, 2, 1);
        if (rig == null) return;
        rig.enter(2, () -> {
            var third = rig.teams.get(0); var leaving = rig.teams.get(1);
            rig.fillUntilOnlyOnePageFits();
            third.keys.clear();
            rig.walk(third, 1);
            rig.hold(60, () -> {
                rig.requireWaiting(third, "W1_NOT_WAITING（" + label + "）：配不到空間的隊要留在原本的走廊，那一趟照常進行");
                c.assertTrue(!third.f.pages.selectableDoors(third.sid).isEmpty(), "W1_DOORS_CLOSED（" + label + "）：等待期間這一段的門照常可以選");
                rig.await("W1_NO_NOTICE（" + label + "）：等待滿 200 ticks 要收到提示", () -> third.keys.contains(WAIT_KEY), () -> "收到=" + third.keys, () -> {
                    rig.requireWaiting(third, "W1_NOT_WAITING（" + label + "）：收到提示時仍在等待");
                    leaving.toggle();
                    rig.await("W1_NOT_CONTINUED（" + label + "）：有隊伍離開之後，等待的隊要自動換頁", () -> rig.gone(leaving) && rig.remapped(third, 2),
                            () -> "離開的隊=" + rig.describe(leaving) + " 等待的隊=" + rig.describe(third), () -> {
                        c.assertTrue(third.f.players.stream().allMatch(p -> p.player().getServerWorld() == third.f.target),
                                "W1_NOT_CONTINUED（" + label + "）：換頁完成後兩人都還在走廊");
                        rig.finish();
                    });
                });
            });
        });
    }

    /**
     * 等待序不卡死別人：丙（兩人，一人走到下一頁，要跨兩頁的空間）排在前面等；走廊其餘的額度只放得下一份一頁的空間。排在它後面的丁（一人）走到下一頁，
     * 要的就是一份一頁的空間：丁照樣換頁完成，丙那一趟沒有被送回。（丁換完之後丙拿不拿得到空間，要看歸還的位置，這一案不判定。）
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w1_head_does_not_block", tickLimit = 100000)
    public void waiting_team_that_cannot_be_served_does_not_block_a_smaller_team_behind_it(TestContext c) {
        var label = "w1_head_does_not_block";
        var rig = Rig.begin(c, label, 2, 1);
        if (rig == null) return;
        rig.enter(2, () -> {
            var third = rig.teams.get(0); var small = rig.teams.get(1);
            rig.fillUntilOnlyOnePageFits();
            rig.walk(third, 1);
            rig.hold(30, () -> {
                rig.requireWaiting(third, "W1_FIXTURE（" + label + "）：丙要先在等待");
                rig.walk(small, 0);
                rig.await("W1_HEAD_BLOCKS（" + label + "）：隊首要不到空間時，後面要得到的隊要照樣換頁", () -> {
                    var row = rig.journal.flushedRecords().get(third.sid);
                    if (row == null || row.state() != SessionState.SUPERPOSITION) throw new GameTestException("W1_TRIP_RETURNED（" + label + "）：等待的隊不可以被送回：" + rig.describe(third));
                    return rig.remapped(small, 2);
                }, () -> rig.describe(small) + " 等待中的隊=" + rig.describe(third), rig::finish);
            });
        });
    }

    /**
     * 七座艙同時通電：六隊入場，第七隊被拒並收到提示、人留在原艙。六隊同一個 tick 全部走到下一頁：有限時間內六隊都換頁完成，都是原本那一趟，沒有任何一趟返還。
     * 之後一隊斷電離開，第七隊不用任何操作就自己出發。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w1_all_change_page_together", tickLimit = 100000)
    public void every_team_at_the_limit_changes_page_together_and_a_refused_team_departs_when_one_leaves(TestContext c) {
        var label = "w1_all_change_page_together";
        var rig = Rig.begin(c, label, 1, 1, 1, 1, 1, 1, 1);
        if (rig == null) return;
        rig.enter(6, () -> {
            var refused = rig.teams.stream().filter(t -> t.sid == null).findFirst().orElseThrow();
            var entered = rig.teams.stream().filter(t -> t.sid != null).toList();
            rig.await("W1_NO_REFUSAL_NOTICE（" + label + "）：超過上限的隊要收到提示", () -> refused.keys.contains(FULL_KEY), () -> "收到=" + refused.keys, () -> {
                c.assertTrue(refused.f.record() == null && refused.f.players.getFirst().player().getServerWorld() == c.getWorld(),
                        "W1_REFUSED_TEAM_MOVED（" + label + "）：被拒的隊沒有旅程、人留在原艙");
                for (var t : entered) rig.walk(t, 0);
                rig.await("W1_NOT_ALL_REMAPPED（" + label + "）：入場到上限後全部同時換頁，要在有限時間內全部完成", () -> {
                    for (var t : entered) {
                        var row = rig.journal.flushedRecords().get(t.sid);
                        if (row == null || row.state() != SessionState.SUPERPOSITION)
                            throw new GameTestException("W1_TRIP_RETURNED（" + label + "）：等待換頁的隊不可以被送回：" + rig.describe(t));
                    }
                    return entered.stream().allMatch(t -> rig.remapped(t, 2));
                }, () -> entered.stream().map(rig::describe).toList().toString(), () -> {
                    c.assertTrue(refused.f.record() == null, "W1_ADMISSION_OVER_LIMIT（" + label + "）：六隊都還在走廊時，第七隊不出發");
                    var leaving = entered.getFirst();
                    leaving.toggle();
                    rig.await("W1_NO_AUTO_DEPARTURE（" + label + "）：有隊伍離開之後，被拒的隊要自己出發", () -> rig.gone(leaving) && refused.f.activeReady(),
                            () -> "離開的隊=" + rig.describe(leaving) + " 被拒的隊=" + refused.f.record(), rig::finish);
                });
            });
        });
    }

    /**
     * 六隊入場，三隊同一個 tick 走到下一頁：一隊拿到備用量開始換頁，另外兩隊等待。其中一隊等待時藥效被解除：照現行規則送回原艙、那一趟的紀錄移除（不是留在走廊一直等）。
     * 那一隊在走廊地上有一把木劍：返還之後劍回到艙內、數量不變。其餘兩隊都換頁完成；之後第四隊走到下一頁也換頁完成（返還的隊把空間還回來了）。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w1_waiting_team_potion_ends", tickLimit = 100000)
    public void waiting_team_whose_potion_ends_returns_and_teams_behind_it_still_get_space(TestContext c) {
        var label = "w1_waiting_team_potion_ends";
        var rig = Rig.begin(c, label, 1, 1, 1, 1, 1, 1);
        if (rig == null) return;
        rig.enter(6, () -> {
            var walkers = rig.teams.subList(0, 3);
            rig.pregenerate = false;
            for (var t : walkers) rig.walk(t, 0);
            rig.hold(3, () -> {
                var waiting = walkers.stream().filter(t -> rig.journal.flushedRecords().get(t.sid).spaceLeases().size() == 1).toList();
                c.assertTrue(waiting.size() == 2, "W1_FIXTURE（" + label + "）：三隊同時換頁，備用量只夠一隊，另外兩隊等待：" + walkers.stream().map(rig::describe).toList());
                var lapsed = waiting.getFirst();
                rig.requireWaiting(lapsed, "W1_FIXTURE（" + label + "）：藥效解除前在等待");
                ServerPlayerEntity player = lapsed.f.players.getFirst().player();
                // 等待中的隊在走廊地上有一把木劍（放在原本那一頁，離玩家 88 格，撿不到）。
                Vec3d at = lapsed.f.pages.toPhysical(lapsed.sid, 3.5, 1.1, 8);
                c.assertTrue(lapsed.f.target.spawnEntity(new ItemEntity(lapsed.f.target, at.x, at.y, at.z, new ItemStack(Items.WOODEN_SWORD), 0, 0, 0)), "W1_FIXTURE（" + label + "）：劍放進走廊");
                rig.hold(20, () -> {
                rig.requireWaiting(lapsed, "W1_FIXTURE（" + label + "）：地上有掉落物時仍在等待");
                c.assertTrue(player.removeStatusEffect(ModEffects.QUANTUM_STATE), "W1_FIXTURE（" + label + "）：解除藥效");
                rig.pregenerate = true;
                rig.await("W1_LAPSED_NOT_RETURNED（" + label + "）：等待中藥效到期，要照常返還並移除紀錄", () -> rig.gone(lapsed), () -> rig.describe(lapsed), () -> {
                    c.assertTrue(player.getServerWorld() == c.getWorld() && ChamberOccupantService.contains(ChamberGeometry.interiorBox(lapsed.f.frame), player.getBoundingBox()),
                            "W1_LAPSED_NOT_RETURNED（" + label + "）：玩家要回到原艙內");
                    var returned = c.getWorld().getEntitiesByClass(ItemEntity.class, ChamberGeometry.interiorBox(lapsed.f.frame), item -> item.getStack().isOf(Items.WOODEN_SWORD));
                    int swords = returned.stream().mapToInt(item -> item.getStack().getCount()).sum() + player.getInventory().count(Items.WOODEN_SWORD);
                    int left = 0;
                    for (var entity : lapsed.f.target.iterateEntities()) if (entity instanceof ItemEntity item && !item.isRemoved() && item.getStack().isOf(Items.WOODEN_SWORD)) left++;
                    c.assertTrue(swords == 1 && left == 0, "W1_ITEM_LOST（" + label + "）：等待中的隊返還時，走廊地上的東西要回到艙內、數量不變：艙內與背包=" + swords + " 走廊剩=" + left);
                    returned.forEach(ItemEntity::discard); player.getInventory().remove(stack -> stack.isOf(Items.WOODEN_SWORD), -1, player.playerScreenHandler.getCraftingInput());
                    var others = walkers.stream().filter(t -> t != lapsed).toList();
                    rig.await("W1_SPACE_NOT_PASSED_ON（" + label + "）：其餘兩隊要換頁完成", () -> others.stream().allMatch(t -> rig.remapped(t, 2)),
                            () -> others.stream().map(rig::describe).toList().toString(), () -> {
                        var later = rig.teams.get(3);
                        rig.walk(later, 0);
                        rig.await("W1_SPACE_NOT_RETURNED（" + label + "）：返還的隊要把空間還回來，之後的隊換頁拿得到", () -> rig.remapped(later, 2), () -> rig.describe(later), rig::finish);
                    });
                });
                });
            });
        });
    }

    /**
     * 世界邊界（走廊世界的邊界跟著主世界）：
     * 邊界小到連空的走廊都放不下時，出發被拒的提示是「世界邊界太小」，不是「走廊容量已滿，空出來後會自動出發」（等再久也不會有空間）。
     * 邊界放大到每一列只放得下一份之後，同一隊不用操作就出發；走到下一頁時，新空間改用邊界內的下一列，換頁完成，沒有被送回。
     * RED（修正前）：被拒時顯示走廊容量已滿；換頁時配到邊界外的位置，整隊被送回原艙。測試只改走廊世界的邊界，結束（含失敗）時還原。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "w1_world_border", tickLimit = 100000)
    public void small_world_border_gets_its_own_refusal_and_page_change_uses_space_inside_the_border(TestContext c) {
        var label = "w1_world_border";
        var rig = Rig.begin(c, label, 1);
        if (rig == null) return;
        var team = rig.teams.getFirst();
        c.waitAndRun(2, rig.step(() -> {
            rig.border(1000, 2000, 64);
            team.toggle();
            rig.await("W1_BORDER_NOTICE（" + label + "）：邊界放不下走廊時，被拒的提示要說世界邊界太小", System.nanoTime() + 20_000_000_000L,
                    () -> team.keys.contains(BORDER_KEY), () -> "收到=" + team.keys, () -> {
                c.assertTrue(!team.keys.contains(FULL_KEY) && team.f.record() == null, "W1_BORDER_NOTICE（" + label + "）：不可以顯示「空出來後會自動出發」，也沒有旅程：" + team.keys);
                // X −1000～3000、Z 1000～5000：每一列只放得下一份朝北的走廊空間（第二份的最大 X 是 3208）。
                rig.border(1000, 3000, 4000);
                rig.await("W1_BORDER_DEPART（" + label + "）：邊界放得下之後要自己出發", () -> team.f.activeReady(), () -> String.valueOf(team.f.record()), () -> {
                    team.sid = team.f.record().sessionUuid();
                    var first = rig.journal.flushedRecords().get(team.sid).spaceLeases().getFirst().bounds();
                    rig.walk(team, 0);
                    rig.await("W1_BORDER_REMAP（" + label + "）：換頁要改用邊界內的位置，不可以被送回", () -> {
                        var row = rig.journal.flushedRecords().get(team.sid);
                        if (row == null || row.state() != SessionState.SUPERPOSITION) throw new GameTestException("W1_TRIP_RETURNED（" + label + "）：換頁被送回：" + rig.describe(team));
                        return rig.remapped(team, 2);
                    }, () -> rig.describe(team), () -> {
                        var next = rig.journal.flushedRecords().get(team.sid).spaceLeases().getFirst().bounds();
                        c.assertTrue(next.getMinX() >= -1000 && next.getMaxX() < 3000 && next.getMinZ() >= 1000 && next.getMaxZ() < 5000 && next.getMinZ() != first.getMinZ(),
                                "W1_BORDER_REMAP（" + label + "）：新空間在邊界內的另一列：原本=" + first + " 新的=" + next);
                        rig.finish();
                    });
                });
            });
        }));
    }

    private static final class Team {
        final M2CorridorGameTests.NativeEntry f;
        boolean powered;
        /** 入場後這一趟的 SID；沒入場時為 null。 */
        UUID sid;
        /** 這一隊的玩家收到的 actionbar key。 */
        final List<String> keys = new ArrayList<>();

        Team(M2CorridorGameTests.NativeEntry f) { this.f = f; }

        void toggle() { f.power(); powered = !powered; }

        void drain() {
            for (var connection : f.players)
                for (var packet : connection.drainOutbound(GameMessageS2CPacket.class))
                    if (packet.overlay() && packet.content().getContent() instanceof TranslatableTextContent text) keys.add(text.getKey());
        }
    }

    /** 一案的全部原艙與共用的等待、收尾。 */
    private static final class Rig {
        final TestContext c;
        final String label;
        final List<Team> teams = new ArrayList<>();
        SessionRecoveryState journal;
        /** 是否替新租約先生成走廊 chunk；要讓一次換頁停在準備中的案例暫時關掉。 */
        boolean pregenerate = true;
        private final Set<String> generated = new HashSet<>();
        private Throwable failure;
        /** 測試占用的走廊額度（{@link #fillUntilOnlyOnePageFits}）。 */
        private final List<Integer> filler = new ArrayList<>();
        private Runnable releaseFiller = () -> { };
        /** 改過走廊世界的邊界時，原本的中心與大小（{@link #border}）。 */
        private double[] originalBorder;

        private Rig(TestContext c, String label) { this.c = c; this.label = label; }

        /** {@code sizes} 是每一隊的人數；第 i 隊的艙在模板上方 12×i 格。 */
        static Rig begin(TestContext c, String label, int... sizes) {
            if (!NativeCheckpointCases.begin(c)) return null;
            var rig = new Rig(c, label);
            try {
                for (int i = 0; i < sizes.length; i++)
                    rig.teams.add(new Team(new M2CorridorGameTests.NativeEntry(c, sizes[i], Direction.NORTH, true, new BlockPos(0, 12 * i, 0))));
            } catch (RuntimeException | Error broken) { rig.teams.forEach(t -> t.f.close()); throw broken; }
            rig.journal = SessionRecoveryState.get(rig.teams.getFirst().f.server);
            return rig;
        }

        /** 改走廊世界的邊界；第一次改之前記下原本的值，收尾或失敗時 {@link #restoreBorder} 還原。 */
        void border(double centerX, double centerZ, double size) {
            var border = teams.getFirst().f.target.getWorldBorder();
            if (originalBorder == null) originalBorder = new double[] { border.getCenterX(), border.getCenterZ(), border.getSize() };
            border.setCenter(centerX, centerZ);
            border.setSize(size);
        }

        private void restoreBorder() {
            if (originalBorder == null) return;
            var border = teams.getFirst().f.target.getWorldBorder();
            border.setCenter(originalBorder[0], originalBorder[1]);
            border.setSize(originalBorder[2]);
            originalBorder = null;
        }

        /** 包住每個排程的 callback：失敗時先讓所有艙斷電、等旅程收尾，再關閉夾具並丟出原本的失敗（不把進行中的旅程留給下一案）。 */
        Runnable step(Runnable body) {
            return () -> {
                if (failure != null) return;
                try { body.run(); }
                catch (RuntimeException | Error broken) {
                    failure = broken;
                    try { releaseFiller.run(); } catch (RuntimeException ignored) { broken.addSuppressed(ignored); }
                    try { restoreBorder(); } catch (RuntimeException ignored) { broken.addSuppressed(ignored); }
                    for (var t : teams) { try { if (t.powered) t.toggle(); } catch (RuntimeException ignored) { broken.addSuppressed(ignored); } }
                    settle(System.nanoTime() + 60_000_000_000L);
                }
            };
        }

        private void settle(long deadline) {
            c.runAtTick(c.getTick() + 1, () -> {
                boolean clear;
                try { clear = teams.stream().allMatch(t -> t.f.record() == null); } catch (RuntimeException lookup) { clear = true; failure.addSuppressed(lookup); }
                if (!clear && System.nanoTime() < deadline && c.getTick() < 99000) { settle(deadline); return; }
                teams.forEach(t -> { try { t.f.close(); } catch (RuntimeException close) { failure.addSuppressed(close); } });
                if (failure instanceof Error error) throw error;
                throw (RuntimeException) failure;
            });
        }

        /** 每個 tick 判斷 {@code condition}，成立時執行 {@code then}；180 秒內不成立以 {@code marker} 失敗。期間替新租約生成走廊 chunk、讀掉玩家收到的提示。 */
        void await(String marker, BooleanSupplier condition, Supplier<String> diagnostics, Runnable then) { await(marker, System.nanoTime() + 180_000_000_000L, condition, diagnostics, then); }

        void await(String marker, long deadline, BooleanSupplier condition, Supplier<String> diagnostics, Runnable then) {
            c.runAtTick(c.getTick() + 1, step(() -> {
                observe();
                if (condition.getAsBoolean()) then.run();
                else if (c.getTick() >= 95000 || System.nanoTime() >= deadline) throw new GameTestException(marker + "：" + diagnostics.get());
                else await(marker, deadline, condition, diagnostics, then);
            }));
        }

        /** 過 {@code ticks} 個 tick 之後執行 {@code then}。 */
        void hold(int ticks, Runnable then) {
            c.runAtTick(c.getTick() + 1, step(() -> { observe(); if (ticks <= 1) then.run(); else hold(ticks - 1, then); }));
        }

        private void observe() {
            teams.forEach(Team::drain);
            if (!pregenerate) return;
            var corridor = teams.getFirst().f.target;
            var held = new HashSet<String>();
            for (var row : journal.flushedRecords().values()) for (var lease : row.spaceLeases()) {
                var box = lease.bounds();
                var key = row.sessionUuid() + "/" + lease.slotId() + "@" + box;
                held.add(key);
                if (!generated.add(key)) continue;
                for (int x = (box.getMinX() >> 4) - 2; x <= (box.getMaxX() >> 4) + 2; x++)
                    for (int z = (box.getMinZ() >> 4) - 2; z <= (box.getMaxZ() >> 4) + 2; z++) corridor.getChunk(x, z);
            }
            // 歸還之後同一個位置再被配到時要重新生成（chunk 已經卸載）。
            generated.retainAll(held);
        }

        /** 全部通電，等到恰好 {@code expected} 隊入場、其餘沒有旅程。 */
        void enter(int expected, Runnable then) {
            c.waitAndRun(2, step(() -> teams.forEach(Team::toggle)));
            c.runAtTick(3, step(() -> await("W1_FIXTURE（" + label + "）：要有 " + expected + " 隊入場", () -> teams.stream().filter(t -> t.f.activeReady()).count() == expected
                    && teams.stream().allMatch(t -> t.f.record() == null || t.f.activeReady()), () -> teams.stream().map(t -> String.valueOf(t.f.record() == null ? "none" : t.f.record().state())).toList().toString(),
                    () -> { for (var t : teams) if (t.f.record() != null) t.sid = t.f.record().sessionUuid(); then.run(); })));
        }

        /**
         * 把走廊其餘的額度占到「一份一頁的空間（1440×7）還配得到、一份跨兩頁的空間（1536×7）配不到」：先放一頁大小的占位，再用 7×7 的小占位微調
         * （一個小占位最多 36 chunks，正好不超過兩種空間的差距）。占位只在配置器裡占額度，收尾時歸還。
         */
        @SuppressWarnings("unchecked")
        void fillUntilOnlyOnePageFits() {
            var allocator = (SlotAllocator) M4CandidateTestAccess.get(teams.getFirst().f.pages, "allocator");
            // 一頁的空間取第一隊目前那一份的相對範圍；跨兩頁的空間是同一份往任一端多 96 格（兩端都試，不假設走廊往哪一邊延伸）。
            var first = teams.getFirst();
            var held = ((java.util.Map<Integer, SlotAllocator.SlotLease>) M4CandidateTestAccess.get(allocator, "leases")).get(journal.flushedRecords().get(first.sid).spaceLeases().getFirst().slotId());
            var o = held.origin(); var w = held.bounds();
            var onePage = new BlockBox(w.getMinX() - o.getX(), w.getMinY() - o.getY(), w.getMinZ() - o.getZ(), w.getMaxX() - o.getX(), w.getMaxY() - o.getY(), w.getMaxZ() - o.getZ());
            boolean alongX = onePage.getBlockCountX() > 7;
            var longerHigh = new BlockBox(onePage.getMinX(), onePage.getMinY(), onePage.getMinZ(), onePage.getMaxX() + (alongX ? 96 : 0), onePage.getMaxY(), onePage.getMaxZ() + (alongX ? 0 : 96));
            var longerLow = new BlockBox(onePage.getMinX() - (alongX ? 96 : 0), onePage.getMinY(), onePage.getMinZ() - (alongX ? 0 : 96), onePage.getMaxX(), onePage.getMaxY(), onePage.getMaxZ());
            var small = new BlockBox(-3, onePage.getMinY(), -3, 3, onePage.getMaxY(), 3);
            java.util.function.Predicate<BlockBox> fits = box -> {
                var trial = allocator.reserve(box);
                trial.ifPresent(lease -> allocator.release(lease.slotId()));
                return trial.isPresent();
            };
            releaseFiller = () -> { filler.forEach(allocator::release); filler.clear(); };
            while (true) {
                var lease = allocator.reserve(onePage);
                if (lease.isEmpty()) break;
                filler.add(lease.get().slotId());
            }
            allocator.release(filler.removeLast());
            while (fits.test(longerHigh) || fits.test(longerLow))
                filler.add(allocator.reserve(small).orElseThrow(() -> new GameTestException("W1_FIXTURE（" + label + "）：小占位配不到")).slotId());
            c.assertTrue(fits.test(onePage), "W1_FIXTURE（" + label + "）：占位之後要還配得到一份一頁的空間");
        }

        /** 把第 {@code member} 位隊員移到下一頁（邏輯 z 96.5）。 */
        void walk(Team t, int member) { M2CorridorGameTests.walkNative(t.f, t.f.players.get(member).player(), 96.5); }

        /** 原本那一趟還在、已換到第 {@code epoch} 份映射、舊空間已歸還。 */
        boolean remapped(Team t, long epoch) {
            var row = journal.flushedRecords().get(t.sid);
            return row != null && row.state() == SessionState.SUPERPOSITION && t.f.pages.currentMappings(t.sid).epoch() == epoch && row.spaceLeases().size() == 1;
        }

        /** 那一趟已收尾：紀錄移除。 */
        boolean gone(Team t) { return !journal.records().containsKey(t.sid) && !journal.flushedRecords().containsKey(t.sid); }

        void requireWaiting(Team t, String marker) {
            var row = journal.flushedRecords().get(t.sid);
            c.assertTrue(row != null && row.state() == SessionState.SUPERPOSITION && row.equals(journal.records().get(t.sid)) && row.spaceLeases().size() == 1
                    && t.f.pages.currentMappings(t.sid).epoch() == 1 && t.f.players.stream().allMatch(p -> p.player().getServerWorld() == t.f.target), marker + "：" + describe(t));
        }

        String describe(Team t) {
            SessionRecoveryRecord row = t.sid == null ? null : journal.flushedRecords().get(t.sid);
            return row == null ? "none" : row.state() + "/leases=" + row.spaceLeases().size() + "/epoch=" + t.f.pages.currentMappings(t.sid).epoch()
                    + "/inCorridor=" + t.f.players.stream().map(p -> p.player().getServerWorld() == t.f.target).toList();
        }

        /** 全部斷電，等所有旅程收尾，關閉夾具。 */
        void finish() {
            releaseFiller.run();
            restoreBorder();
            for (var t : teams) if (t.powered) t.toggle();
            await("W1_TEARDOWN（" + label + "）：斷電之後旅程沒有全部收尾", () -> teams.stream().allMatch(t -> t.f.record() == null) && journal.records().isEmpty()
                    && journal.flushedRecords().isEmpty(), () -> "records=" + journal.flushedRecords().keySet(), () -> { teams.forEach(t -> t.f.close()); c.complete(); });
        }
    }
}
