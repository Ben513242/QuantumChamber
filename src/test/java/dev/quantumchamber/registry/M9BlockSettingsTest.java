package dev.quantumchamber.registry;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.entity.EntityType;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EmptyBlockView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 T1（spec 6.1.2、V31 中不隨 T6 改變的部分）：三種方塊不再 {@code Settings.copy(Blocks.BEDROCK)}，改成明確的設定。爆炸抗性、活塞、
 * 生怪與聲音；不透光、實心、碰撞與地圖顏色等原本由 copy 帶來的行為照舊（M9 T1 Step 0 盤點 H-05）；{@code ModBlocks} 不引用 {@code ModItems}
 * （M6 canonicalizer JUnit 在 registry freeze 之前只初始化 {@code ModBlocks}）。硬度、工具與掉落在 T6 改（{@code #hardnessToolDrops}）。
 */
class M9BlockSettingsTest {
    private static final Pattern MOD_ITEMS = Pattern.compile("\\bModItems\\b");

    @BeforeAll
    static void bootstrap() {
        SharedConstants.createGameVersion();
        Bootstrap.initialize();
        ModBlocks.register();
    }

    private static List<Block> chamberBlocks() {
        return List.of(ModBlocks.ADAPTIVE_ALLOY, ModBlocks.QUANTUM_BULKHEAD, ModBlocks.CHAMBER_CONTROLLER);
    }

    @Test
    void resistancePistonSpawnAndSound() {
        List<Executable> checks = new ArrayList<>();
        for (Block block : chamberBlocks()) {
            checks.add(() -> assertEquals(3_600_000.0F, block.getBlastResistance(), block + " 爆炸抗性同基岩"));
            for (BlockState state : block.getStateManager().getStates()) {
                checks.add(() -> assertEquals(PistonBehavior.BLOCK, state.getPistonBehavior(), state + " 活塞 BLOCK"));
                checks.add(() -> assertFalse(state.allowsSpawning(EmptyBlockView.INSTANCE, BlockPos.ORIGIN, EntityType.ZOMBIE), state + " 不生成怪物"));
                checks.add(() -> assertEquals(BlockSoundGroup.NETHERITE, state.getSoundGroup(), state + " 金屬類聲音"));
            }
        }
        assertAll(checks);
    }

    /**
     * H-05：改成明確設定之後，原本由 {@code Settings.copy(Blocks.BEDROCK)} 帶來的不透光、實心、完整碰撞、地圖顏色與樂器照舊（合金與 Controller 的每個狀態、
     * bulkhead 的關門狀態；開門依 state 覆寫，見 {@code MembraneStateTest}）。
     */
    @Test
    void opacityAndSolidityLikeBedrock() {
        BlockState bedrock = Blocks.BEDROCK.getDefaultState();
        bedrock.initShapeCache();
        var view = EmptyBlockView.INSTANCE;
        var pos = BlockPos.ORIGIN;
        List<Executable> checks = new ArrayList<>();
        for (Block block : chamberBlocks()) {
            for (BlockState state : block.getStateManager().getStates()) {
                if (state.isOf(ModBlocks.QUANTUM_BULKHEAD) && state.get(QuantumBulkheadBlock.OPEN)) continue;
                state.initShapeCache();
                checks.add(() -> assertEquals(bedrock.isOpaque(), state.isOpaque(), state + " isOpaque"));
                checks.add(() -> assertEquals(bedrock.isSolidBlock(view, pos), state.isSolidBlock(view, pos), state + " isSolidBlock"));
                checks.add(() -> assertEquals(bedrock.isOpaqueFullCube(view, pos), state.isOpaqueFullCube(view, pos), state + " isOpaqueFullCube"));
                checks.add(() -> assertEquals(bedrock.getOpacity(view, pos), state.getOpacity(view, pos), state + " opacity"));
                checks.add(() -> assertEquals(bedrock.isFullCube(view, pos), state.isFullCube(view, pos), state + " isFullCube"));
                checks.add(() -> assertEquals(bedrock.blocksMovement(), state.blocksMovement(), state + " blocksMovement"));
                checks.add(() -> assertEquals(bedrock.isReplaceable(), state.isReplaceable(), state + " isReplaceable"));
                checks.add(() -> assertEquals(bedrock.getMapColor(view, pos), state.getMapColor(view, pos), state + " mapColor"));
                checks.add(() -> assertEquals(bedrock.getInstrument(), state.getInstrument(), state + " instrument"));
                checks.add(() -> assertEquals(bedrock.shouldSuffocate(view, pos), state.shouldSuffocate(view, pos), state + " suffocates"));
                checks.add(() -> assertEquals(bedrock.shouldBlockVision(view, pos), state.shouldBlockVision(view, pos), state + " blockVision"));
            }
        }
        assertAll(checks);
    }

    /**
     * 原始碼守門：{@code ModBlocks} 與它在 class init 時直接建立的三個方塊類別（合金、Controller、bulkhead）不引用 {@code ModItems}（引用會在 static
     * registry freeze 之後才註冊 Item）。只守這四個檔的直接引用；這些類別再遞移載入的其他類別不在範圍（審查 T1 Q-M1）。
     */
    @Test
    void modBlocksDoesNotReferenceModItems() throws IOException {
        Path root = repositoryRoot();
        List<Executable> checks = new ArrayList<>();
        for (String relative : List.of("src/main/java/dev/quantumchamber/registry/ModBlocks.java",
                "src/main/java/dev/quantumchamber/chamber/AdaptiveAlloyBlock.java",
                "src/main/java/dev/quantumchamber/chamber/ChamberControllerBlock.java",
                "src/main/java/dev/quantumchamber/chamber/QuantumBulkheadBlock.java")) {
            String code = withoutComments(Files.readString(root.resolve(relative), StandardCharsets.UTF_8));
            checks.add(() -> assertFalse(MOD_ITEMS.matcher(code).find(), relative + " 的程式碼不得引用 ModItems"));
        }
        // 去掉註解之後比對，註解裡出現這個字不算（審查 T1 Q-M1）。
        String modBlocks = withoutComments(Files.readString(root.resolve("src/main/java/dev/quantumchamber/registry/ModBlocks.java"), StandardCharsets.UTF_8));
        checks.add(() -> assertTrue(Pattern.compile("\\bADAPTIVE_ALLOY\\s*=\\s*register\\(").matcher(modBlocks).find(), "ModBlocks 的程式碼註冊合金"));
        assertAll(checks);
    }

    /** 去掉 Java 註解（區塊註解與行註解），只留程式碼；字串內不會出現註解記號（這四個檔沒有）。 */
    private static String withoutComments(String text) {
        return text.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("//[^\\r\\n]*", " ");
    }

    private static Path repositoryRoot() {
        for (Path cursor = Path.of("").toAbsolutePath(); cursor != null; cursor = cursor.getParent()) {
            if (Files.isRegularFile(cursor.resolve("settings.gradle"))
                    && Files.isDirectory(cursor.resolve("src/main/java/dev/quantumchamber"))) return cursor;
        }
        throw new IllegalStateException("找不到 repo root：" + Path.of("").toAbsolutePath());
    }
}
