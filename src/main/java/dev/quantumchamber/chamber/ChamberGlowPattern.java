package dev.quantumchamber.chamber;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.math.BlockBox;

/**
 * 艙殼外的有界輝光樣本；不存取世界或遊戲狀態。
 * <p>M10 P2（spec 4.2、[D-6]、plan P-6）：四個角柱的細流層數依 {@code bounds} 的高度涵蓋到頂，取 ceil(高度／1.9) 層（層距 1.9 格）；7 格高是 4 層，和改之前相同，
 * 所以 tier 7 的輸出逐值不變；11 格高是 6 層。樣本總數（四角各「層數＋1 個火花」，加上四面中點 4 個）不超過 {@value #SAMPLE_BUDGET}。
 */
public final class ChamberGlowPattern {
    private static final int BREATH_TICKS = 80;
    private static final int SAMPLE_BUDGET = 48;
    /** 細流的層距（格）。 */
    private static final double LEVEL_SPACING = 1.9;
    /** 在 {@value #SAMPLE_BUDGET} 之內最多幾層：4×(層數＋1)＋4 ≤ 上限。 */
    private static final int MAX_LEVELS = (SAMPLE_BUDGET - 4) / 4 - 1;
    private ChamberGlowPattern() { }

    public static List<Sample> sample(BlockBox bounds, long ticks) {
        // ceil(高度／1.9)，以整數算（高度×10／19 無條件進位），避免浮點誤差。
        int levels = Math.min(Math.ceilDiv(bounds.getBlockCountY() * 10, 19), MAX_LEVELS);
        int phase = Math.floorMod(ticks, BREATH_TICKS);
        double breath = (1 - Math.cos(phase * Math.PI * 2 / BREATH_TICKS)) / 2;
        float intensity = (float) (0.15 + 0.30 * breath);
        double upward = 0.08 + 0.08 * breath;
        double west = bounds.getMinX() - 0.18;
        double east = bounds.getMaxX() + 1.18;
        double north = bounds.getMinZ() - 0.18;
        double south = bounds.getMaxZ() + 1.18;
        double centerX = (bounds.getMinX() + bounds.getMaxX() + 1.0) / 2;
        double centerZ = (bounds.getMinZ() + bounds.getMaxZ() + 1.0) / 2;
        var samples = new ArrayList<Sample>(SAMPLE_BUDGET);
        for (double x : new double[] {west, east}) {
            for (double z : new double[] {north, south}) {
                for (int level = 0; level < levels; level++) {
                    samples.add(new Sample(x, bounds.getMinY() + 0.3 + level * LEVEL_SPACING + phase * 0.006,
                            z, 0, upward, 0, intensity, false));
                }
                samples.add(new Sample(x, bounds.getMinY() + 0.25, z, 0, upward, 0, intensity, true));
            }
        }
        samples.add(new Sample(west, bounds.getMinY() + 0.5, centerZ, 0, upward, 0, intensity, false));
        samples.add(new Sample(east, bounds.getMinY() + 0.5, centerZ, 0, upward, 0, intensity, false));
        samples.add(new Sample(centerX, bounds.getMinY() + 0.5, north, 0, upward, 0, intensity, false));
        samples.add(new Sample(centerX, bounds.getMinY() + 0.5, south, 0, upward, 0, intensity, false));
        return List.copyOf(samples);
    }

    public record Sample(double x, double y, double z, double velocityX, double velocityY,
                         double velocityZ, float intensity, boolean spark) { }
}
