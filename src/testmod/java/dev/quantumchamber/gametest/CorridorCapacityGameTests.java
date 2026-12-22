package dev.quantumchamber.gametest;

import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.superposition.SessionState;
import java.util.UUID;
import java.util.function.Function;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * 1.3.3 S21：走廊的 256 個受管實體上限改成每一趟各自計算。防的風險：一個人在走廊狂丟物品，全服每一隊都被送回；超量期間各隊的返還收不了尾，留在走廊的掉落物放滿 5 分鐘就消失。
 * <p>每一案有兩座原艙（甲在下、乙在上方 12 格）各一人出發。物品用木劍（不能堆疊，掉落物不會合併），所以「幾個實體」就是「幾把劍」。
 */
public final class CorridorCapacityGameTests implements FabricGameTest {
    /**
     * 甲的走廊放 255 把劍（加玩家剛好 256）：40 ticks 內兩趟都照常。再放 45 把（共 300 把）：只有甲返還，乙 60 ticks 後仍在旅程中。甲照樣收尾：紀錄移除，
     * 300 把劍全部在甲的艙內、一把不多一把不少，走廊裡沒有留下。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s21_over_limit_trip_returns_alone", tickLimit = 100000)
    public void only_the_trip_over_the_limit_returns_and_every_item_comes_back(TestContext c) {
        var label = "s21_over_limit_trip_returns_alone";
        two(c, label, t -> {
            t.drop(t.a, t.sidA, 0, 255);
            c.runAtTick(c.getTick() + 40, t.step.apply(() -> {
                t.requireTrip(t.a, t.sidA, "甲：255 把劍加一位玩家剛好 256，不返還");
                t.requireTrip(t.b, t.sidB, "乙：甲剛好 256 時");
                t.drop(t.a, t.sidA, 255, 45);
                CorridorRemapJournalFaultGameTests.await(c, t.step, c.getTick() + 1, "S21_NOT_RETURNING（" + label + "）：超過 256 的那一趟沒有返還",
                        () -> !t.journal.flushedRecords().containsKey(t.sidA) || t.journal.flushedRecords().get(t.sidA).state() == SessionState.RETURNING, () -> "甲=" + t.a.record(), () -> {
                    long seen = c.getTick();
                    CorridorRemapJournalFaultGameTests.await(c, t.step, c.getTick() + 1, "S21_NOT_SETTLED（" + label + "）：超量的那一趟沒有收尾",
                            () -> c.getTick() >= seen + 60 && !t.journal.records().containsKey(t.sidA) && !t.journal.flushedRecords().containsKey(t.sidA),
                            () -> "甲=" + t.journal.flushedRecords().get(t.sidA) + " 甲的艙內劍數=" + t.swords(t.a), () -> {
                        t.requireTrip(t.b, t.sidB, "乙：甲超量、返還並收尾之後");
                        c.assertTrue(t.swords(t.a) == 300 && t.swordsInCorridor() == 0, "S21_ITEMS_LOST（" + label + "）：走廊裡的 300 把劍要全部回到甲的艙內：艙內 "
                                + t.swords(t.a) + "、走廊還有 " + t.swordsInCorridor());
                        t.finish();
                    });
                });
            }));
        });
    }

    /**
     * 甲超量而且還沒收尾的期間（甲的走廊放 300 把劍、甲的玩家斷線，紀錄停在返還中），乙斷電：乙照常返還，乙走廊裡的 3 把劍回到乙的艙內，紀錄移除；甲的 300 把一把不少。
     * 之後甲的玩家登入，甲也收尾、300 把劍都在甲的艙內。
     */
    @GameTest(templateName = "quantumchamber:m1_empty", batchId = "s21_other_trip_returns_with_drops", tickLimit = 100000)
    public void another_trip_returns_with_its_drops_while_one_trip_stays_over_the_limit(TestContext c) {
        var label = "s21_other_trip_returns_with_drops";
        two(c, label, t -> {
            t.drop(t.b, t.sidB, 0, 3);
            t.drop(t.a, t.sidA, 0, 300);
            var offline = t.a.players.removeFirst();
            var profile = offline.player().getGameProfile();
            offline.disconnect();
            CorridorRemapJournalFaultGameTests.await(c, t.step, c.getTick() + 1, "S21_FIXTURE（" + label + "）：甲沒有轉返還", () -> t.journal.flushedRecords().containsKey(t.sidA)
                    && t.journal.flushedRecords().get(t.sidA).state() == SessionState.RETURNING, () -> "甲=" + t.a.record(), () -> {
                c.assertTrue(t.swordsInCorridor() + t.swords(t.a) == 303 && t.swords(t.b) == 0, "S21_FIXTURE（" + label + "）：乙的 3 把還在走廊，甲的 300 把在走廊或已送回甲的艙：走廊 "
                        + t.swordsInCorridor() + "、甲艙內 " + t.swords(t.a));
                t.b.power();
                CorridorRemapJournalFaultGameTests.await(c, t.step, c.getTick() + 1, "S21_OTHER_TRIP_STUCK（" + label + "）：甲超量期間，乙的返還沒有收尾",
                        () -> !t.journal.records().containsKey(t.sidB) && !t.journal.flushedRecords().containsKey(t.sidB),
                        () -> "乙=" + t.journal.flushedRecords().get(t.sidB) + " 乙的艙內劍數=" + t.swords(t.b), () -> {
                    c.assertTrue(t.swords(t.b) == 3 && t.swordsInCorridor() + t.swords(t.a) == 300 && t.journal.flushedRecords().containsKey(t.sidA),
                            "S21_DROPS_LOST（" + label + "）：乙的 3 把劍回到乙的艙內；甲還沒收尾，它的 300 把一把不少（在走廊或已送回甲的艙）：乙艙內 " + t.swords(t.b)
                                    + "、走廊 " + t.swordsInCorridor() + "、甲艙內 " + t.swords(t.a));
                    var rejoined = new ConnectedGameTestPlayer(c.getWorld(), profile);
                    t.a.players.add(rejoined);
                    CorridorRemapJournalFaultGameTests.await(c, t.step, c.getTick() + 1, "S21_NOT_SETTLED（" + label + "）：甲的玩家登入之後，超量的那一趟沒有收尾",
                            () -> !t.journal.records().containsKey(t.sidA) && !t.journal.flushedRecords().containsKey(t.sidA),
                            () -> "甲=" + t.journal.flushedRecords().get(t.sidA) + " 甲的艙內劍數=" + t.swords(t.a), () -> {
                        c.assertTrue(t.swords(t.a) == 300 && t.swordsInCorridor() == 0, "S21_ITEMS_LOST（" + label + "）：甲的 300 把劍全部回到甲的艙內：艙內 " + t.swords(t.a)
                                + "、走廊還有 " + t.swordsInCorridor());
                        t.finish();
                    });
                });
            });
        });
    }

    /** 兩座原艙各一人、都已入場。 */
    private record Two(TestContext c, M2CorridorGameTests.NativeEntry a, M2CorridorGameTests.NativeEntry b, M2CorridorGameTests.TestHooks hooks, Function<Runnable, Runnable> step,
            SessionRecoveryState journal, UUID sidA, UUID sidB) {
        /** 在 {@code f} 這趟的走廊裡（第 0 頁，邏輯 z 8 起每 0.25 格一把）放第 {@code from} 把起的 {@code count} 把木劍。 */
        void drop(M2CorridorGameTests.NativeEntry f, UUID sid, int from, int count) {
            for (int i = from; i < from + count; i++) {
                Vec3d at = f.pages.toPhysical(sid, 3.5, 1.1, 8 + 0.25 * i);
                var item = new ItemEntity(f.target, at.x, at.y, at.z, new ItemStack(Items.WOODEN_SWORD), 0, 0, 0);
                c.assertTrue(f.target.spawnEntity(item), "S21_FIXTURE：劍放進走廊");
            }
        }

        void requireTrip(M2CorridorGameTests.NativeEntry f, UUID sid, String where) {
            var record = journal.flushedRecords().get(sid);
            c.assertTrue(record != null && record.state() == SessionState.SUPERPOSITION && f.players.getFirst().player().getServerWorld() == f.target,
                    "S21_TRIP_ENDED（" + where + "）：這一趟要照常進行：" + (record == null ? "none" : record.state()));
        }

        int swords(M2CorridorGameTests.NativeEntry f) {
            return c.getWorld().getEntitiesByClass(ItemEntity.class, ChamberGeometry.interiorBox(f.frame), item -> item.getStack().isOf(Items.WOODEN_SWORD)).size();
        }

        int swordsInCorridor() {
            int count = 0;
            for (var entity : a.target.iterateEntities()) if (entity instanceof ItemEntity item && !item.isRemoved() && item.getStack().isOf(Items.WOODEN_SWORD)) count++;
            return count;
        }

        /** 還在旅程中的斷電收尾，清掉艙內的劍，關閉兩個夾具。 */
        void finish() {
            Runnable close = () -> {
                for (var f : java.util.List.of(a, b))
                    c.getWorld().getEntitiesByClass(ItemEntity.class, ChamberGeometry.interiorBox(f.frame), item -> true).forEach(ItemEntity::discard);
                hooks.release(); a.close(); b.close(); c.complete();
            };
            if (journal.flushedRecords().containsKey(sidB)) {
                b.power();
                CorridorRemapJournalFaultGameTests.await(c, step, c.getTick() + 1, "S21_TEARDOWN：乙斷電之後沒有收尾",
                        () -> !journal.records().containsKey(sidB) && !journal.flushedRecords().containsKey(sidB), () -> "乙=" + journal.flushedRecords().get(sidB), close);
            } else close.run();
        }
    }

    private static void two(TestContext c, String label, java.util.function.Consumer<Two> body) {
        if (!NativeCheckpointCases.begin(c)) return;
        var a = new M2CorridorGameTests.NativeEntry(c, 1);
        M2CorridorGameTests.NativeEntry b;
        try { b = new M2CorridorGameTests.NativeEntry(c, 1, Direction.NORTH, true, new BlockPos(0, 12, 0)); }
        catch (RuntimeException | Error failure) { a.close(); throw failure; }
        var hooks = new M2CorridorGameTests.TestHooks();
        hooks.add(b::close);
        var step = M9StartRejectionSupport.defaultStep(c, a, hooks);
        var journal = SessionRecoveryState.get(a.server);
        c.waitAndRun(2, step.apply(() -> { a.power(); b.power(); }));
        CorridorRemapJournalFaultGameTests.await(c, step, 3, label + "：兩趟沒有都入場", () -> a.activeReady() && b.activeReady(), () -> "甲=" + a.record() + " 乙=" + b.record(),
                () -> body.accept(new Two(c, a, b, hooks, step, journal, a.record().sessionUuid(), b.record().sessionUuid())));
    }
}
