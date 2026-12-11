package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.registry.ModBlocks;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 T6A（spec 文末修訂 R-8；V33 的 JUnit 部分）：能量柱的粒子樣本（{@link ChamberColumnPattern}，純函式）。四個朝向、多個 game time：每個樣本落在 local (3,2..4,3) 三格的
 * 方塊範圍內、每次至多 12 個、三格都有樣本；粒子類型是 {@code DUST}、顏色偏紫（藍、紅分量都大於綠），不是 {@code DUST_COLOR_TRANSITION} 或 {@code END_ROD}（M8 T12A 的
 * {@code M7ExploreTripGameTests.particles()} 以這兩種辨認投影艙出現的特效）。同樣的輸入得到同樣的樣本。
 */
class M9ColumnPatternTest {
    private static final List<Direction> FACINGS = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        ModBlocks.register();
    }

    /** 能量柱的三格（世界座標）：local (3,2,3)、(3,3,3)、(3,4,3)，test 自己經 {@link ChamberGeometry#localToWorld} 換算。 */
    private static Set<BlockPos> columnCells(ChamberFrame frame) {
        return Set.of(ChamberGeometry.localToWorld(frame, 3, 2, 3), ChamberGeometry.localToWorld(frame, 3, 3, 3), ChamberGeometry.localToWorld(frame, 3, 4, 3));
    }

    @Test
    void samplesStayInTheThreeColumnCells() {
        List<Executable> checks = new ArrayList<>();
        for (Direction facing : FACINGS) {
            ChamberFrame frame = new ChamberFrame(new BlockPos(-301, 70, 512), facing);
            Set<BlockPos> cells = columnCells(frame);
            for (long time = 0; time < 400; time += 7) {
                var samples = ChamberColumnPattern.sample(frame, time);
                long at = time;
                checks.add(() -> assertTrue(!samples.isEmpty() && samples.size() <= 12, facing + " t=" + at + "：每次 1～12 個樣本：" + samples.size()));
                Set<BlockPos> covered = new HashSet<>();
                for (var sample : samples) {
                    BlockPos block = BlockPos.ofFloored(sample.x(), sample.y(), sample.z());
                    covered.add(block);
                    checks.add(() -> assertTrue(cells.contains(block), facing + " t=" + at + "：樣本 (" + sample.x() + "," + sample.y() + "," + sample.z() + ") 在能量柱三格內"));
                }
                checks.add(() -> assertEquals(cells, covered, facing + " t=" + at + "：三格都有樣本"));
            }
        }
        assertAll(checks);
    }

    @Test
    void particleIsPurpleDust() {
        List<Executable> checks = new ArrayList<>();
        for (Direction facing : FACINGS) {
            for (var sample : ChamberColumnPattern.sample(new ChamberFrame(BlockPos.ORIGIN, facing), 123)) {
                DustParticleEffect effect = sample.effect();
                checks.add(() -> assertEquals(ParticleTypes.DUST, effect.getType(), "粒子類型是 DUST"));
                checks.add(() -> assertNotSame(ParticleTypes.DUST_COLOR_TRANSITION, effect.getType(), "不是 DUST_COLOR_TRANSITION"));
                checks.add(() -> assertNotSame(ParticleTypes.END_ROD, effect.getType(), "不是 END_ROD"));
                var color = effect.getColor();
                checks.add(() -> assertTrue(color.z() > color.y() && color.x() > color.y(), "顏色偏紫（藍、紅都大於綠）：" + color));
                checks.add(() -> assertTrue(effect.getScale() > 0 && effect.getScale() <= 4, "scale 在原版上限 4 之內：" + effect.getScale()));
            }
        }
        assertAll(checks);
    }

    /**
     * M9 T7（plan Task 7「使用者確認之後」、[P-5]）：能量柱的定稿參數，照現值（使用者第一輪截圖意見沒有要求改能量柱）：顏色 (0.72, 0.28, 1.0)、scale 2、每格 4 個，
     * 三格共 12 個，等於修訂 R-8 固定的每次上限 12。期望值在本測試明列，不讀 production 的常數。
     */
    @Test
    void finalizedColumnParameters() {
        List<Executable> checks = new ArrayList<>();
        checks.add(() -> assertEquals(12, ChamberColumnPattern.MAX_SAMPLES, "每次至多 12 個（修訂 R-8 固定的上限）"));
        for (Direction facing : FACINGS) {
            ChamberFrame frame = new ChamberFrame(new BlockPos(40, 64, -77), facing);
            for (long time = 0; time < 200; time += 13) {
                var samples = ChamberColumnPattern.sample(frame, time);
                String at = facing + " t=" + time;
                checks.add(() -> assertEquals(12, samples.size(), at + "：每次 12 個樣本"));
                Map<BlockPos, Long> perCell = samples.stream()
                        .collect(Collectors.groupingBy(sample -> BlockPos.ofFloored(sample.x(), sample.y(), sample.z()), Collectors.counting()));
                for (BlockPos cell : columnCells(frame)) {
                    checks.add(() -> assertEquals(4L, perCell.getOrDefault(cell, 0L), at + "：" + cell + " 每格 4 個"));
                }
                for (var sample : samples) {
                    DustParticleEffect effect = sample.effect();
                    checks.add(() -> assertEquals(new Vector3f(0.72F, 0.28F, 1.0F), effect.getColor(), at + "：顏色"));
                    checks.add(() -> assertEquals(2.0F, effect.getScale(), at + "：scale"));
                }
            }
        }
        assertAll(checks);
    }

    @Test
    void sameInputSameSamples() {
        var frame = new ChamberFrame(new BlockPos(9, 80, -3), Direction.EAST);
        assertEquals(ChamberColumnPattern.sample(frame, 4321), ChamberColumnPattern.sample(frame, 4321), "純函式：同樣的 frame 與 game time 得到同樣的樣本");
    }
}
