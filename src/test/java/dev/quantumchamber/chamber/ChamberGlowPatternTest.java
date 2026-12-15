package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.util.math.BlockBox;
import org.junit.jupiter.api.Test;

class ChamberGlowPatternTest {
    // 人工核對：北向 C=(15,70,14) 的 shell 為 x12..18、y64..70、z14..20。
    private static final BlockBox NORTH_SHELL = new BlockBox(12, 64, 14, 18, 70, 20);

    @Test
    void particlesSurroundAllFourCornersOutsideShellAndRiseWithinBudget() {
        var samples = ChamberGlowPattern.sample(NORTH_SHELL, 0);
        assertFalse(samples.isEmpty(), "供電艙體必須產生可見樣本");
        assertTrue(samples.size() <= 24, "每次有限粒子預算");
        for (var sample : samples) {
            assertTrue(sample.x() < 12 || sample.x() > 19 || sample.z() < 14 || sample.z() > 21,
                    "樣本必須在實際方塊殼外，不在 interior 或建材內");
            assertTrue(sample.x() >= 11.5 && sample.x() <= 19.5);
            assertTrue(sample.z() >= 13.5 && sample.z() <= 21.5);
            assertTrue(sample.y() >= 64 && sample.y() < 71);
            assertEquals(0, sample.velocityX());
            assertEquals(0, sample.velocityZ());
            assertTrue(sample.velocityY() >= 0.08 && sample.velocityY() <= 0.16);
        }
        for (boolean west : new boolean[] {true, false}) {
            for (boolean north : new boolean[] {true, false}) {
                assertTrue(samples.stream().anyMatch(s -> (west ? s.x() < 12 : s.x() > 19)
                        && (north ? s.z() < 14 : s.z() > 21)), "四個艙角都要可見");
            }
        }
        assertTrue(samples.stream().filter(ChamberGlowPattern.Sample::spark).count() > 0);
        assertTrue(samples.stream().filter(ChamberGlowPattern.Sample::spark).count() <= 4);
        assertTrue(samples.stream().anyMatch(s -> !s.spark() && s.y() > 69), "細流覆蓋艙角上段");
        assertTrue(samples.stream().anyMatch(s -> s.y() < 65), "細流由艙底開始");
    }

    @Test
    void fourSecondBreathingChangesObservableIntensityWithoutChangingBudget() {
        var low = ChamberGlowPattern.sample(NORTH_SHELL, 0);
        var high = ChamberGlowPattern.sample(NORTH_SHELL, 40);
        assertFalse(low.isEmpty());
        assertEquals(low.size(), high.size());
        assertTrue(high.getFirst().intensity() - low.getFirst().intensity() > 0.2);
        assertTrue(high.getFirst().velocityY() > low.getFirst().velocityY());
        for (int tick = 0; tick < 80; tick++) {
            for (var sample : ChamberGlowPattern.sample(NORTH_SHELL, tick)) {
                assertTrue(sample.intensity() >= 0.15f && sample.intensity() <= 0.45f);
            }
        }
        assertEquals(low, ChamberGlowPattern.sample(NORTH_SHELL, 80));
    }

    /**
     * M10 V07（spec 4.2「tier 7 的輸出不變」、plan P-6）：7 格高的 bounds，樣本逐值（{@code Sample} 的 record equals，double 與 float 都精確比較）等於改之前的輸出。
     * 預期值是 P2 改 {@code ChamberGlowPattern} 之前，以當時的程式對 {@link #NORTH_SHELL} 在 tick 0 與 37 算出、手寫在這裡。防的風險：外觀回歸（7×7×7 艙的輝光改變）。
     */
    @Test
    void tier7OutputIsUnchangedValueByValue() {
        double vy0 = 0.08;
        float i0 = 0.15f;
        assertEquals(List.of(
                glow(11.82, 64.3, 13.82, vy0, i0, false), glow(11.82, 66.2, 13.82, vy0, i0, false), glow(11.82, 68.1, 13.82, vy0, i0, false),
                glow(11.82, 70.0, 13.82, vy0, i0, false), glow(11.82, 64.25, 13.82, vy0, i0, true),
                glow(11.82, 64.3, 21.18, vy0, i0, false), glow(11.82, 66.2, 21.18, vy0, i0, false), glow(11.82, 68.1, 21.18, vy0, i0, false),
                glow(11.82, 70.0, 21.18, vy0, i0, false), glow(11.82, 64.25, 21.18, vy0, i0, true),
                glow(19.18, 64.3, 13.82, vy0, i0, false), glow(19.18, 66.2, 13.82, vy0, i0, false), glow(19.18, 68.1, 13.82, vy0, i0, false),
                glow(19.18, 70.0, 13.82, vy0, i0, false), glow(19.18, 64.25, 13.82, vy0, i0, true),
                glow(19.18, 64.3, 21.18, vy0, i0, false), glow(19.18, 66.2, 21.18, vy0, i0, false), glow(19.18, 68.1, 21.18, vy0, i0, false),
                glow(19.18, 70.0, 21.18, vy0, i0, false), glow(19.18, 64.25, 21.18, vy0, i0, true),
                glow(11.82, 64.5, 17.5, vy0, i0, false), glow(19.18, 64.5, 17.5, vy0, i0, false),
                glow(15.5, 64.5, 13.82, vy0, i0, false), glow(15.5, 64.5, 21.18, vy0, i0, false)),
                ChamberGlowPattern.sample(NORTH_SHELL, 0), "tick 0");
        double vy37 = 0.15889479681590707;
        float i37 = 0.4458555f;
        assertEquals(List.of(
                glow(11.82, 64.52199999999999, 13.82, vy37, i37, false), glow(11.82, 66.422, 13.82, vy37, i37, false),
                glow(11.82, 68.32199999999999, 13.82, vy37, i37, false), glow(11.82, 70.222, 13.82, vy37, i37, false), glow(11.82, 64.25, 13.82, vy37, i37, true),
                glow(11.82, 64.52199999999999, 21.18, vy37, i37, false), glow(11.82, 66.422, 21.18, vy37, i37, false),
                glow(11.82, 68.32199999999999, 21.18, vy37, i37, false), glow(11.82, 70.222, 21.18, vy37, i37, false), glow(11.82, 64.25, 21.18, vy37, i37, true),
                glow(19.18, 64.52199999999999, 13.82, vy37, i37, false), glow(19.18, 66.422, 13.82, vy37, i37, false),
                glow(19.18, 68.32199999999999, 13.82, vy37, i37, false), glow(19.18, 70.222, 13.82, vy37, i37, false), glow(19.18, 64.25, 13.82, vy37, i37, true),
                glow(19.18, 64.52199999999999, 21.18, vy37, i37, false), glow(19.18, 66.422, 21.18, vy37, i37, false),
                glow(19.18, 68.32199999999999, 21.18, vy37, i37, false), glow(19.18, 70.222, 21.18, vy37, i37, false), glow(19.18, 64.25, 21.18, vy37, i37, true),
                glow(11.82, 64.5, 17.5, vy37, i37, false), glow(19.18, 64.5, 17.5, vy37, i37, false),
                glow(15.5, 64.5, 13.82, vy37, i37, false), glow(15.5, 64.5, 21.18, vy37, i37, false)),
                ChamberGlowPattern.sample(NORTH_SHELL, 37), "tick 37");
    }

    /**
     * M10 V07（spec 1.2 第 4 點、4.2、plan P-6）：高階艙的外框範圍（同一個北向 Controller (15,70,14)，手算 x10..20、y62..72、z12..22），每個 tick 的樣本都在外框範圍的方塊
     * 外側、貼著它（0.5 格內），四個角柱都有，而且每個角柱的細流從底部涵蓋到頂部兩格（y＞71）；樣本數不超過 48。防的風險：外觀回歸（高階艙上半段沒有輝光、輝光被擋在夾層裡）。
     * 改之前的 4 層只到 y≈68.5，頂部那一條斷言會失敗。
     */
    @Test
    void advancedBoundsSamplesSurroundFourCornersAndReachTheTop() {
        var advanced = new BlockBox(10, 62, 12, 20, 72, 22);
        for (int tick = 0; tick < 80; tick++) {
            var samples = ChamberGlowPattern.sample(advanced, tick);
            int at = tick;
            assertTrue(samples.size() <= 48, "取樣上限 48：" + samples.size());
            for (var sample : samples) {
                assertTrue(sample.x() < 10 || sample.x() > 21 || sample.z() < 12 || sample.z() > 23, "tick " + at + " 樣本在外框範圍的方塊外側：" + sample);
                assertTrue(sample.x() >= 9.5 && sample.x() <= 21.5 && sample.z() >= 11.5 && sample.z() <= 23.5, "tick " + at + " 貼著外框範圍：" + sample);
                assertTrue(sample.y() >= 62 && sample.y() < 73, "tick " + at + " 不低於底、不高於頂：" + sample);
            }
            for (boolean west : new boolean[] {true, false}) {
                for (boolean north : new boolean[] {true, false}) {
                    var corner = samples.stream().filter(s -> !s.spark() && (west ? s.x() < 10 : s.x() > 21) && (north ? s.z() < 12 : s.z() > 23)).toList();
                    assertTrue(corner.stream().anyMatch(s -> s.y() < 63), "tick " + at + " 角柱細流由底部開始：" + corner);
                    assertTrue(corner.stream().anyMatch(s -> s.y() > 71), "tick " + at + " 角柱細流涵蓋到頂部兩格：" + corner);
                }
            }
        }
    }

    /** M10 plan P-6：很高的 bounds 也不超過取樣上限 48（層數有上限）。防的風險：粒子量失控。 */
    @Test
    void tallBoundsStayWithinSampleBudget() {
        var samples = ChamberGlowPattern.sample(new BlockBox(0, 0, 0, 6, 39, 6), 0);
        assertTrue(samples.size() <= 48, "取樣上限 48：" + samples.size());
    }

    private static ChamberGlowPattern.Sample glow(double x, double y, double z, double velocityY, float intensity, boolean spark) {
        return new ChamberGlowPattern.Sample(x, y, z, 0.0, velocityY, 0.0, intensity, spark);
    }

    @Test
    void patternTracksTranslatedBoundsInsteadOfControllerCell() {
        var first = ChamberGlowPattern.sample(NORTH_SHELL, 20);
        var moved = ChamberGlowPattern.sample(new BlockBox(-8, 74, 44, -2, 80, 50), 20);
        assertFalse(first.isEmpty());
        assertEquals(first.size(), moved.size());
        for (int index = 0; index < first.size(); index++) {
            assertEquals(first.get(index).x() - 20, moved.get(index).x(), 1.0e-9);
            assertEquals(first.get(index).y() + 10, moved.get(index).y(), 1.0e-9);
            assertEquals(first.get(index).z() + 30, moved.get(index).z(), 1.0e-9);
        }
    }
}
