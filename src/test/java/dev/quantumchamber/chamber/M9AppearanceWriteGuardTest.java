package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * M9 外觀屬性的寫入守門（spec 5.2、V18；原始碼守門，比照 {@code MembraneStateTest.everyOpenAndMembraneWriteGoesThroughTheBulkheadGuards}）。
 * T1：{@code PANEL} 只由 {@link QuantumBulkheadBlock#withPanel} 寫（另外只有 bulkhead 建構子的預設狀態）。T4 再加 {@code LAMP} 與寫入旗標。
 * 原始碼守門只看得到「寫了 PANEL」；{@code withOpen}／{@code withDoor} 從預設狀態重建之類的錯誤，由 {@code M9BlockStateResourceTest#withOpenAndWithDoorKeepPanel} 的行為測試抓。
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
                int line = (int) text.substring(0, reference).chars().filter(c -> c == '\n').count() + 1;
                unexpected.computeIfAbsent(relative, ignored -> new ArrayList<>()).add(line);
            }
        }
        assertEquals(Map.of(), unexpected, "直接寫 PANEL 的位置必須改用 QuantumBulkheadBlock.withPanel");
        assertEquals(2, allowedInBulkhead, "QuantumBulkheadBlock 內恰有兩處寫 PANEL：預設狀態與 withPanel");
        assertTrue(Files.readString(root.resolve(BULKHEAD), StandardCharsets.UTF_8).contains("public static BlockState withPanel("), "withPanel 存在");
    }

    /** {@code position} 是否在 {@code opener} 開頭的那一段（方法本體以配對的大括號結束；其他以第一個分號結束）之內。 */
    private static boolean inside(String text, int position, String opener) {
        for (int start = text.indexOf(opener); start >= 0; start = text.indexOf(opener, start + 1)) {
            int end;
            int brace = text.indexOf('{', start);
            int semicolon = text.indexOf(';', start);
            if (brace >= 0 && (semicolon < 0 || brace < semicolon)) {
                int depth = 0;
                end = brace;
                for (int index = brace; index < text.length(); index++) {
                    char c = text.charAt(index);
                    if (c == '{') depth++;
                    if (c == '}' && --depth == 0) { end = index; break; }
                }
            } else {
                end = semicolon;
            }
            if (position > start && position < end) return true;
        }
        return false;
    }

    private static List<Path> javaSources(Path root) throws IOException {
        List<Path> files = new ArrayList<>();
        for (String sourceSet : List.of("src/main/java", "src/client/java")) {
            try (var walk = Files.walk(root.resolve(sourceSet))) {
                walk.filter(path -> path.toString().endsWith(".java")).sorted().forEach(files::add);
            }
        }
        return files;
    }

    /** 位置是 {@code <receiver>.with(…)}、{@code withIfExists(…)} 或 {@code cycle(…)} 的參數時回傳 receiver 結尾；否則回 null（與 MembraneStateTest 相同）。 */
    private static String writeReceiver(String text, int argumentStart) {
        int cursor = skipWhitespaceBackward(text, argumentStart - 1);
        if (cursor < 0 || text.charAt(cursor) != '(') return null;
        cursor = skipWhitespaceBackward(text, cursor - 1);
        int nameEnd = cursor + 1;
        while (cursor >= 0 && Character.isJavaIdentifierPart(text.charAt(cursor))) cursor--;
        if (!Set.of("with", "withIfExists", "cycle").contains(text.substring(cursor + 1, nameEnd))) return null;
        cursor = skipWhitespaceBackward(text, cursor);
        if (cursor < 0 || text.charAt(cursor) != '.') return null;
        return text.substring(Math.max(0, cursor - 200), cursor).replaceAll("\\s+", "");
    }

    private static int skipWhitespaceBackward(String text, int index) {
        while (index >= 0 && Character.isWhitespace(text.charAt(index))) index--;
        return index;
    }

    private static Path repositoryRoot() {
        for (Path cursor = Path.of("").toAbsolutePath(); cursor != null; cursor = cursor.getParent()) {
            if (Files.isRegularFile(cursor.resolve("settings.gradle"))
                    && Files.isDirectory(cursor.resolve("src/main/java/dev/quantumchamber"))) return cursor;
        }
        throw new IllegalStateException("找不到 repo root：" + Path.of("").toAbsolutePath());
    }
}
