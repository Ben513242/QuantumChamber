package dev.quantumchamber.chamber;

import static dev.quantumchamber.testsupport.SourceGuards.inside;
import static dev.quantumchamber.testsupport.SourceGuards.javaSources;
import static dev.quantumchamber.testsupport.SourceGuards.lineOf;
import static dev.quantumchamber.testsupport.SourceGuards.repositoryRoot;
import static dev.quantumchamber.testsupport.SourceGuards.writeReceiver;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import org.junit.jupiter.api.Test;

/**
 * M9 外觀屬性的寫入守門（spec 5.2、V18；原始碼守門，比照 {@code MembraneStateTest.everyOpenAndMembraneWriteGoesThroughTheBulkheadGuards}）。
 * T1：{@code PANEL} 只由 {@link QuantumBulkheadBlock#withPanel} 寫（另外只有 bulkhead 建構子的預設狀態）。T4 再加 {@code LAMP} 與寫入旗標。
 * 原始碼守門只看得到「寫了 PANEL」；{@code withOpen}／{@code withDoor} 從預設狀態重建之類的錯誤，由 {@code M9BlockStateResourceTest#withOpenAndWithDoorKeepPanel} 的行為測試抓。
 * 掃描工具（repo 根目錄、原始碼清單、寫入 receiver、方法範圍）在 {@code testsupport.SourceGuards}（M9 T4 Step 0，審查 T1 Q-M7）。
 */
class M9AppearanceWriteGuardTest {
    private static final String BULKHEAD = "src/main/java/dev/quantumchamber/chamber/QuantumBulkheadBlock.java";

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
            String text = Files.readString(file, StandardCharsets.UTF_8);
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
}
