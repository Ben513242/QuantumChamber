package dev.quantumchamber.chamber;

import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.util.math.BlockPos;

/**
 * M10 高階艙測試的手寫預期值（spec 1.1）：local 區域照 spec 的文字寫（「local −2..8 去掉 −1..7，再去掉正面那塊」），世界座標用獨立的換算；
 * 刻意不經 {@link ChamberGeometry}、{@link ChamberSpaceCoordinates} 或 {@link ChamberTierGeometry} 推導（比照 {@code ChamberDetectorTest} 的 {@code world}）。
 * <p>M10 P5 起是 public：collapse 套件的投影測試（{@code M10ProjectionTierTest}）共用同一份手寫規則。
 */
public final class AdvancedChamberLayout {
    /** 掃描範圍比外框範圍（−2..8）每邊再多 1 格，用來確認範圍外的格不屬於任何一區。 */
    public static final int SCAN_MIN = -3;
    public static final int SCAN_MAX = 9;

    private AdvancedChamberLayout() {
    }

    @FunctionalInterface
    public interface LocalRule {
        boolean test(int x, int y, int z);
    }

    // 獨立的 fixture 座標換算：刻意不用 ChamberGeometry 或 ChamberSpaceCoordinates（比照 ChamberDetectorTest）。
    public static BlockPos world(ChamberFrame frame, int x, int y, int z) {
        int lateral = x - 3;
        int vertical = y - 6;
        return switch (frame.outwardFacing()) {
            case NORTH -> frame.controllerPos().add(-lateral, vertical, z);
            case EAST -> frame.controllerPos().add(-z, vertical, -lateral);
            case SOUTH -> frame.controllerPos().add(lateral, vertical, -z);
            case WEST -> frame.controllerPos().add(z, vertical, lateral);
            default -> throw new AssertionError("frame must be horizontal");
        };
    }

    /** 三軸都在 {@code min..max} 的立方體內。 */
    public static boolean cube(int x, int y, int z, int min, int max) {
        return x >= min && x <= max && y >= min && y <= max && z >= min && z <= max;
    }

    /** 正面那塊：x、y 都在 0..6。 */
    public static boolean frontFace(int x, int y) {
        return x >= 0 && x <= 6 && y >= 0 && y <= 6;
    }

    /** 本體：local 0..6。 */
    public static boolean body(int x, int y, int z) {
        return cube(x, y, z, 0, 6);
    }

    /** 本體的外殼面（外殼、Controller、門）：本體內，任一軸是 0 或 6。 */
    public static boolean bodyShell(int x, int y, int z) {
        return body(x, y, z) && (x == 0 || x == 6 || y == 0 || y == 6 || z == 0 || z == 6);
    }

    /** 夾層：local −1..7 去掉本體，再去掉 z=−1 的正面那塊。 */
    public static boolean interlayer(int x, int y, int z) {
        return cube(x, y, z, -1, 7) && !body(x, y, z) && !(z == -1 && frontFace(x, y));
    }

    /** 外裝甲：local −2..8 去掉 −1..7，再去掉 z=−2 的正面那塊。 */
    public static boolean armor(int x, int y, int z) {
        return cube(x, y, z, -2, 8) && !cube(x, y, z, -1, 7) && !(z == -2 && frontFace(x, y));
    }

    /** 門前通道：z=−1、−2，x、y 都在 0..6。 */
    public static boolean passage(int x, int y, int z) {
        return (z == -1 || z == -2) && frontFace(x, y);
    }

    /** 掃描範圍內符合 {@code rule} 的世界座標。 */
    public static Set<BlockPos> cells(ChamberFrame frame, LocalRule rule) {
        Set<BlockPos> cells = new LinkedHashSet<>();
        for (int x = SCAN_MIN; x <= SCAN_MAX; x++) {
            for (int y = SCAN_MIN; y <= SCAN_MAX; y++) {
                for (int z = SCAN_MIN; z <= SCAN_MAX; z++) {
                    if (rule.test(x, y, z)) cells.add(world(frame, x, y, z));
                }
            }
        }
        return cells;
    }
}
