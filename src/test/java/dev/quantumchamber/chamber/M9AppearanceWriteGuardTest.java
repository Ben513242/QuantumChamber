package dev.quantumchamber.chamber;

import static dev.quantumchamber.testsupport.SourceGuards.blankComments;
import static dev.quantumchamber.testsupport.SourceGuards.calls;
import static dev.quantumchamber.testsupport.SourceGuards.inside;
import static dev.quantumchamber.testsupport.SourceGuards.javaSources;
import static dev.quantumchamber.testsupport.SourceGuards.lineOf;
import static dev.quantumchamber.testsupport.SourceGuards.repositoryRoot;
import static dev.quantumchamber.testsupport.SourceGuards.writeReceiver;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.testsupport.SourceGuards;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.block.Block;
import org.junit.jupiter.api.Test;

/**
 * M9 外觀屬性的寫入守門（spec 5.2、V18；原始碼守門，比照 {@code MembraneStateTest.everyOpenAndMembraneWriteGoesThroughTheBulkheadGuards}）。
 * T1：{@code PANEL} 只由 {@link QuantumBulkheadBlock#withPanel} 寫（另外只有 bulkhead 建構子的預設狀態）。T4：{@code LAMP} 只在燈號寫入點寫
 * （{@link #lampOnlyAtLampWritePoint}），拼板與燈號的寫入一律用 chamber 端的旗標（{@link #appearanceWritesUseChamberFlags}）。T5：外殼轉換的寫入點（{@code ShellTargets.convert}）
 * 也在 {@link #appearanceWritesUseChamberFlags} 守門，合金的 {@code deco} 只由 {@code ShellTargets.target} 給出（T6A 由 {@code strip} 精確替換）。
 * 原始碼守門只看得到「寫了 PANEL」；{@code withOpen}／{@code withDoor} 從預設狀態重建之類的錯誤，由 {@code M9BlockStateResourceTest#withOpenAndWithDoorKeepPanel} 的行為測試抓。
 * 掃描工具（repo 根目錄、原始碼清單、寫入 receiver、方法範圍、呼叫的參數）在 {@code testsupport.SourceGuards}（M9 T4 Step 0，審查 T1 Q-M7）。
 */
class M9AppearanceWriteGuardTest {
    private static final String BULKHEAD = "src/main/java/dev/quantumchamber/chamber/QuantumBulkheadBlock.java";
    private static final String CONTROLLER = "src/main/java/dev/quantumchamber/chamber/ChamberControllerBlock.java";
    private static final String COORDINATOR = "src/main/java/dev/quantumchamber/chamber/ChamberPowerCoordinator.java";
    private static final String CHAMBER_DIR = "src/main/java/dev/quantumchamber/chamber";

    @Test
    void panelOnlyViaWithPanel() throws IOException {
        Path root = repositoryRoot();
        Pattern qualified = Pattern.compile("(?<![\\w.])(?:dev\\s*\\.\\s*quantumchamber\\s*\\.\\s*chamber\\s*\\.\\s*)?QuantumBulkheadBlock\\s*\\.\\s*PANEL\\b");
        Pattern staticImport = Pattern.compile("import\\s+static\\s+dev\\.quantumchamber\\.chamber\\.QuantumBulkheadBlock\\s*\\.\\s*(PANEL|\\*)\\s*;");
        Pattern bare = Pattern.compile("(?<![\\w.])PANEL\\b");
        Map<String, List<Integer>> unexpected = new TreeMap<>();
        int allowedInBulkhead = 0;
        for (Path file : javaSources(root)) {
            String relative = root.relativize(file).toString().replace('\\', '/');
            // 註解先換成等長空白（SourceGuards.blankComments，位置與行號不變；T4 品質席 Q-M3），說明文字裡的寫法不算。
            String text = blankComments(Files.readString(file, StandardCharsets.UTF_8));
            List<Integer> references = new ArrayList<>();
            // 每個檔都抓限定名（{@code QuantumBulkheadBlock.PANEL}，含完整套件名）；參數的開頭是整個限定名的起點，writeReceiver 由這裡往前找 {@code .with(}。
            // bulkhead 自己的檔（以及 static import 的檔）另外抓裸字 {@code PANEL}（審查 T1 Q-I1：自己檔內兩種寫法都要抓）。裸字樣式排除前面是「.」的位置，兩者不重疊。
            for (Matcher matcher = qualified.matcher(text); matcher.find(); ) references.add(matcher.start());
            if (relative.equals(BULKHEAD) || staticImport.matcher(text).find()) {
                for (Matcher matcher = bare.matcher(text); matcher.find(); ) references.add(matcher.start());
            }
            for (int reference : references) {
                if (writeReceiver(text, reference) == null) continue; // 讀取，例如 state.get(PANEL)
                if (relative.equals(BULKHEAD) && (inside(text, reference, "public static BlockState withPanel(") || inside(text, reference, "setDefaultState("))) {
                    allowedInBulkhead++;
                    continue;
                }
                unexpected.computeIfAbsent(relative, ignored -> new ArrayList<>()).add(lineOf(text, reference));
            }
        }
        assertEquals(Map.of(), unexpected, "直接寫 PANEL 的位置必須改用 QuantumBulkheadBlock.withPanel");
        assertEquals(2, allowedInBulkhead, "QuantumBulkheadBlock 內恰有兩處寫 PANEL：預設狀態與 withPanel");
        assertTrue(Files.readString(root.resolve(BULKHEAD), StandardCharsets.UTF_8).contains("public static BlockState withPanel("), "withPanel 存在");
    }

    /**
     * M9 T4（spec 5.3、[D-17]、V18）：{@code LAMP} 只在燈號寫入點寫——{@code ChamberPowerCoordinator} 的 {@code writeLamp}（燈號的唯一寫入點），另外只有
     * Controller 建構子的預設狀態。掃描與 {@link #panelOnlyViaWithPanel} 相同（限定名每個檔都抓；Controller 自己的檔與 static import 的檔另抓裸字）。
     */
    @Test
    void lampOnlyAtLampWritePoint() throws IOException {
        Path root = repositoryRoot();
        Pattern qualified = Pattern.compile("(?<![\\w.])(?:dev\\s*\\.\\s*quantumchamber\\s*\\.\\s*chamber\\s*\\.\\s*)?ChamberControllerBlock\\s*\\.\\s*LAMP\\b");
        Pattern staticImport = Pattern.compile("import\\s+static\\s+dev\\.quantumchamber\\.chamber\\.ChamberControllerBlock\\s*\\.\\s*(LAMP|\\*)\\s*;");
        Pattern bare = Pattern.compile("(?<![\\w.])LAMP\\b");
        Map<String, List<Integer>> unexpected = new TreeMap<>();
        int allowedInController = 0, allowedInCoordinator = 0;
        for (Path file : javaSources(root)) {
            String relative = root.relativize(file).toString().replace('\\', '/');
            String text = blankComments(Files.readString(file, StandardCharsets.UTF_8));
            List<Integer> references = new ArrayList<>();
            for (Matcher matcher = qualified.matcher(text); matcher.find(); ) references.add(matcher.start());
            if (relative.equals(CONTROLLER) || staticImport.matcher(text).find()) {
                for (Matcher matcher = bare.matcher(text); matcher.find(); ) references.add(matcher.start());
            }
            for (int reference : references) {
                if (writeReceiver(text, reference) == null) continue; // 讀取，例如 state.get(LAMP)
                if (relative.equals(CONTROLLER) && inside(text, reference, "setDefaultState(")) {
                    allowedInController++;
                    continue;
                }
                if (relative.equals(COORDINATOR) && inside(text, reference, "private static void writeLamp(")) {
                    allowedInCoordinator++;
                    continue;
                }
                unexpected.computeIfAbsent(relative, ignored -> new ArrayList<>()).add(lineOf(text, reference));
            }
        }
        assertEquals(Map.of(), unexpected, "直接寫 LAMP 的位置必須經 ChamberPowerCoordinator.writeLamp（燈號的唯一寫入點）");
        assertEquals(1, allowedInController, "ChamberControllerBlock 內恰有一處寫 LAMP：預設狀態");
        assertEquals(1, allowedInCoordinator, "ChamberPowerCoordinator.writeLamp 內恰有一處寫 LAMP");
    }

    /**
     * M9 T4（spec 5.2、5.3「寫入方式」；plan Task 4 的 {@code #appearanceWritesUseChamberFlags}，技術席 PT-I1）：
     * <ol>
     * <li>chamber 端的旗標常數 {@link DoorPanels#FLAGS} 恰為 {@code NOTIFY_LISTENERS | FORCE_STATE | SKIP_DROPS}（不通知鄰格、不做形狀更新、不掉落），
     *     而且與 collapse 的 {@code ProjectionWriter.FLAGS} 同值（chamber 不 import collapse，所以另放一份同值常數）。多了 {@code NOTIFY_NEIGHBORS} 時只會觸發鄰格的
     *     {@code neighborUpdate}，observer 與比較器都觀察不到（原版推論），所以由這裡守住。</li>
     * <li>chamber package 裡拼板與燈號的每一個寫入，都直接以 {@code setBlockState(位置, 新狀態, 旗標)} 寫，旗標是 chamber 端的常數：
     *     {@code withPanel(…)}（{@code QuantumBulkheadBlock} 自己的定義除外）與 {@code .with(LAMP, …)}（Controller 建構子的預設狀態除外）都必須是某個 3 個參數的
     *     {@code setBlockState} 的第二個參數，第三個參數是 {@code DoorPanels.FLAGS}（{@code DoorPanels} 自己的檔裡寫 {@code FLAGS}）。拼板至少一處、燈號恰一處
     *     （{@code ChamberPowerCoordinator.writeLamp}）。</li>
     * <li>M9 T5（spec 6.1.5「怎麼寫」；plan Task 5 的 mutation「轉換寫入改用非 chamber 端常數的旗標」，技術席 PT-I1）：外殼轉換的寫入（新狀態是
     *     {@code ShellTargets.target(…)}；{@code ShellTargets} 自己的檔裡寫 {@code target(…)}）同樣是 3 個參數、旗標是 {@code DoorPanels.FLAGS}，chamber package 裡恰一處
     *     （{@code ShellTargets.convert}）。合金的 {@code deco} 在 chamber package 只能在 {@code ShellTargets.target} 的定義裡寫（另外只有 {@code AdaptiveAlloyBlock} 建構子的
     *     預設狀態），所以外殼與燈條不會由別的寫入點、以別的旗標寫出。</li>
     * </ol>
     * 註解先換成空白再掃描（{@code SourceGuards.blankComments}），說明文字裡的寫法不算。
     */
    @Test
    void appearanceWritesUseChamberFlags() throws IOException {
        assertEquals(Block.NOTIFY_LISTENERS | Block.FORCE_STATE | Block.SKIP_DROPS, DoorPanels.FLAGS, "chamber 端外觀寫入的旗標");
        assertEquals(ProjectionWriter.FLAGS, DoorPanels.FLAGS, "與 ProjectionWriter.FLAGS 同值");
        Path root = repositoryRoot();
        Path chamber = root.resolve(CHAMBER_DIR);
        Pattern lampWrite = Pattern.compile("(?<![\\w.])(?:ChamberControllerBlock\\s*\\.\\s*)?LAMP\\b");
        Pattern stripWrite = Pattern.compile("(?<![\\w.])(?:AdaptiveAlloyBlock\\s*\\.\\s*)?DECO\\b");
        List<String> problems = new ArrayList<>();
        int panelWrites = 0, lampWrites = 0, shellWrites = 0;
        List<Path> files;
        try (var walk = Files.walk(chamber)) {
            files = walk.filter(path -> path.toString().endsWith(".java")).sorted().toList();
        }
        for (Path file : files) {
            String name = chamber.relativize(file).toString().replace('\\', '/');
            String text = blankComments(Files.readString(file, StandardCharsets.UTF_8));
            String allowedFlags = name.equals("DoorPanels.java") ? "FLAGS" : "DoorPanels.FLAGS";
            var writes = calls(text, "setBlockState");
            // 1. 每一處 withPanel(…)／.with(LAMP, …) 都要落在某個 setBlockState 的第二個參數裡。
            List<Integer> appearance = new ArrayList<>();
            if (!name.equals("QuantumBulkheadBlock.java")) for (Matcher matcher = Pattern.compile("(?<![\\w$])withPanel\\s*\\(").matcher(text); matcher.find(); ) {
                appearance.add(matcher.start());
            }
            if (!name.equals("ChamberControllerBlock.java")) for (Matcher matcher = lampWrite.matcher(text); matcher.find(); ) {
                if (writeReceiver(text, matcher.start()) != null) appearance.add(matcher.start());
            }
            for (int position : appearance) {
                boolean wrapped = writes.stream().anyMatch(call -> call.arguments().size() >= 2 && call.arguments().get(1).contains(position));
                if (!wrapped) problems.add(name + ":" + lineOf(text, position) + " 拼板或燈號的新狀態沒有直接交給 setBlockState");
            }
            // 1b. M9 T5（T6A：strip 換成 deco）：合金的 deco 只在 ShellTargets.target 的定義裡寫（另外只有 AdaptiveAlloyBlock 建構子的預設狀態）。
            for (Matcher matcher = stripWrite.matcher(text); matcher.find(); ) {
                if (writeReceiver(text, matcher.start()) == null) continue; // 讀取，例如 state.get(AdaptiveAlloyBlock.DECO)
                boolean allowed = name.equals("AdaptiveAlloyBlock.java") && inside(text, matcher.start(), "setDefaultState(")
                        || name.equals("ShellTargets.java") && inside(text, matcher.start(), "public static BlockState target(");
                if (!allowed) problems.add(name + ":" + lineOf(text, matcher.start()) + " 合金的 deco 只能由 ShellTargets.target 給出");
            }
            // 2. 帶著拼板或燈號的 setBlockState 一律是 3 個參數，旗標是 chamber 端的常數。
            for (var call : writes) {
                if (call.arguments().size() < 2) continue;
                String state = call.arguments().get(1).compact();
                boolean panel = state.contains("withPanel(");
                boolean lamp = lampWrite.matcher(state).find() && state.contains(".with(");
                boolean shell = name.equals("ShellTargets.java") ? state.contains("target(") : state.contains("ShellTargets.target(");
                if (!panel && !lamp && !shell) continue;
                if (panel) panelWrites++;
                if (lamp) lampWrites++;
                if (shell) shellWrites++;
                if (call.arguments().size() != 3 || !call.arguments().get(2).compact().equals(allowedFlags)) {
                    problems.add(name + ":" + lineOf(text, call.start()) + " 外觀寫入的旗標必須是 " + allowedFlags + "：" + call.arguments().stream().map(SourceGuards.Argument::compact).toList());
                }
            }
        }
        assertEquals(List.of(), problems, "拼板、燈號與外殼轉換的寫入一律以 chamber 端旗標直接寫入（合金的 deco 只由 ShellTargets.target 給出）");
        assertTrue(panelWrites >= 1, "至少一處拼板寫入（DoorPanels）：" + panelWrites);
        assertEquals(1, lampWrites, "燈號恰一處寫入（ChamberPowerCoordinator.writeLamp）");
        assertEquals(1, shellWrites, "外殼轉換恰一處寫入（ShellTargets.convert）");
    }
}
