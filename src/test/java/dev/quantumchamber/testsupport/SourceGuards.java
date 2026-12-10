package dev.quantumchamber.testsupport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 原始碼守門共用的掃描工具（M9 T4 Step 0，審查 T1 Q-M7）：原本 {@code MembraneStateTest}、{@code M9AppearanceWriteGuardTest} 與 {@code M9BlockSettingsTest}
 * 各寫一份，T1 修正輪 1 的限定名起點問題就是複製時改錯造成的。比對邏輯照搬，行為不變；守門測試本身（要抓哪些寫法、允許哪些位置）仍寫在各測試類別。
 */
public final class SourceGuards {
    private SourceGuards() {}

    /** repo 根目錄：由目前工作目錄往上找同時有 {@code settings.gradle} 與 {@code src/main/java/dev/quantumchamber} 的目錄。 */
    public static Path repositoryRoot() {
        for (Path cursor = Path.of("").toAbsolutePath(); cursor != null; cursor = cursor.getParent()) {
            if (Files.isRegularFile(cursor.resolve("settings.gradle"))
                    && Files.isDirectory(cursor.resolve("src/main/java/dev/quantumchamber"))) return cursor;
        }
        throw new IllegalStateException("找不到 repo root：" + Path.of("").toAbsolutePath());
    }

    /** production 與 client 的全部 {@code .java}（{@code src/main/java}、{@code src/client/java}），依路徑排序。 */
    public static List<Path> javaSources(Path root) throws IOException {
        List<Path> files = new ArrayList<>();
        for (String sourceSet : List.of("src/main/java", "src/client/java")) {
            try (var walk = Files.walk(root.resolve(sourceSet))) {
                walk.filter(path -> path.toString().endsWith(".java")).sorted().forEach(files::add);
            }
        }
        return files;
    }

    /**
     * 位置是 {@code <receiver>.with(…)}、{@code withIfExists(…)} 或 {@code cycle(…)} 的參數時，回傳 receiver 結尾（去掉空白與換行，
     * 最多 200 字元）；否則（例如 {@code state.get(…)}）回 null。
     */
    public static String writeReceiver(String text, int argumentStart) {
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

    public static int skipWhitespaceBackward(String text, int index) {
        while (index >= 0 && Character.isWhitespace(text.charAt(index))) index--;
        return index;
    }

    /** {@code position} 是否在 {@code opener} 開頭的那一段（方法本體以配對的大括號結束；其他以第一個分號結束）之內。 */
    public static boolean inside(String text, int position, String opener) {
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

    /** {@code position} 所在的行號（1 起算）。 */
    public static int lineOf(String text, int position) {
        return (int) text.substring(0, position).chars().filter(c -> c == '\n').count() + 1;
    }
}
