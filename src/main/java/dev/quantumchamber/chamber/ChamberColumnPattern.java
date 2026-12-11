package dev.quantumchamber.chamber;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.particle.DustParticleEffect;
import org.joml.Vector3f;

/**
 * 艙心能量柱的粒子樣本（M9 spec 文末「修訂（2026-12-11，使用者第 37～40 題）」的 R-8，[D-48]；純函式，不讀世界）。給 frame（Controller 的位置與 {@code FACING}）與 game time，
 * 回這一次要送的樣本：位置在艙內正中央 local (3,2,3)、(3,3,3)、(3,4,3) 三格的方塊範圍內（經 {@link ChamberGeometry#localToWorld}），每格 {@value #PER_CELL} 個、每次至多
 * {@value #MAX_SAMPLES} 個（修訂 R-8 固定的網路預算）；粒子是原版 {@code DUST}、紫色、固定的 scale（不用 {@code DUST_COLOR_TRANSITION} 與 {@code END_ROD}：M8 T12A 的測試以它們
 * 辨認投影艙出現的特效）。每次的高度與水平位置依 game time 以 20 ticks 為一步錯開（排程刻每 20 ticks 一次），讓柱子看起來連續。顏色、scale、每格數量是初值，T7 截圖時定稿
 * （scale 原版上限 4；每次至多 12 個不變）。
 */
public final class ChamberColumnPattern {
    /** 每次至多幾個樣本（修訂 R-8 固定的上限，T7 不能改）。 */
    public static final int MAX_SAMPLES = 12;
    /** 每格幾個樣本（初值，T7 可調；3 格 × 4＝12）。 */
    static final int PER_CELL = 4;
    /** 粒子顏色（紅、綠、藍；初值，T7 可調）：偏紫，藍、紅分量都大於綠。 */
    private static final Vector3f COLOR = new Vector3f(0.72F, 0.28F, 1.0F);
    /** 粒子大小（初值，T7 可調；原版上限 4）：2 時約四分之三的粒子壽命至少 20 ticks（修訂 R-8 的推論）。 */
    private static final float SCALE = 2.0F;
    /** 同一個效果物件（record 的 equals 以它比較；不可變使用）。 */
    private static final DustParticleEffect EFFECT = new DustParticleEffect(COLOR, SCALE);
    /** 向上的速度（count=0 時 offset 當速度；client 端會再乘約 0.1 並加上隨機值，所以只是讓柱子微微上飄）。 */
    private static final double RISE = 0.15;
    /** 樣本離格子中心的水平半徑（方塊內）。 */
    private static final double RADIUS = 0.12;
    /** 錯開的步數與一步的 ticks（排程刻每 20 ticks 一次）。 */
    private static final int STEPS = 4;
    private static final int STEP_TICKS = 20;

    static {
        if (3 * PER_CELL > MAX_SAMPLES) throw new IllegalStateException("能量柱每次至多 " + MAX_SAMPLES + " 個樣本");
    }

    private ChamberColumnPattern() {}

    /** 這一次的樣本（依 local y 2、3、4 的順序，每格 {@value #PER_CELL} 個）。 */
    public static List<Sample> sample(ChamberFrame frame, long gameTime) {
        int step = (int) Math.floorMod(Math.floorDiv(gameTime, STEP_TICKS), STEPS);
        var samples = new ArrayList<Sample>(MAX_SAMPLES);
        for (int level = 2; level <= 4; level++) {
            var cell = ChamberGeometry.localToWorld(frame, 3, level, 3);
            for (int k = 0; k < PER_CELL; k++) {
                double height = (k + (step + 0.5) / STEPS) / PER_CELL;
                double angle = (k * 0.5 + step * 0.125) * Math.PI;
                samples.add(new Sample(cell.getX() + 0.5 + RADIUS * Math.cos(angle), cell.getY() + height, cell.getZ() + 0.5 + RADIUS * Math.sin(angle),
                        0, RISE, 0, EFFECT));
            }
        }
        return List.copyOf(samples);
    }

    /** 一個粒子樣本：世界座標、速度（count=0 時當作速度送出）與粒子效果。 */
    public record Sample(double x, double y, double z, double velocityX, double velocityY, double velocityZ, DustParticleEffect effect) {}
}
