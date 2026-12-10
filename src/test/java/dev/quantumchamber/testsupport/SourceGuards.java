package dev.quantumchamber.testsupport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    /**
     * M9 T4：把 Java 註解（行註解、區塊註解、Javadoc）換成等長的空白（換行保留），字串與字元常值原樣保留，所以位置與行號不變。註解裡的字樣
     * （例如說明寫入方式的 {@code world.setBlockState(…)}）不會被當成程式。
     */
    public static String blankComments(String text) {
        StringBuilder out = new StringBuilder(text);
        int index = 0;
        while (index < text.length()) {
            char c = text.charAt(index);
            if (c == '"' || c == '\'') {
                int end = index + 1;
                if (c == '"' && text.startsWith("\"\"\"", index)) {
                    int close = text.indexOf("\"\"\"", index + 3);
                    index = close < 0 ? text.length() : close + 3;
                    continue;
                }
                while (end < text.length() && text.charAt(end) != c) end += text.charAt(end) == '\\' ? 2 : 1;
                index = end + 1;
                continue;
            }
            if (c == '/' && index + 1 < text.length() && (text.charAt(index + 1) == '/' || text.charAt(index + 1) == '*')) {
                boolean line = text.charAt(index + 1) == '/';
                int end = line ? text.indexOf('\n', index) : text.indexOf("*/", index + 2);
                end = end < 0 ? text.length() : line ? end : end + 2;
                for (int blank = index; blank < end; blank++) if (text.charAt(blank) != '\n') out.setCharAt(blank, ' ');
                index = end;
                continue;
            }
            index++;
        }
        return out.toString();
    }

    /** {@link #calls} 的一個參數：原文（含空白）與它在原文的起訖位置（{@code end} 是分隔的逗號或右括號的位置）。 */
    public record Argument(String text, int start, int end) {
        /** 去掉空白之後的參數。 */
        public String compact() { return text.replaceAll("\\s+", ""); }
        public boolean contains(int position) { return position >= start && position < end; }
    }

    /** {@link #calls} 的一次呼叫：方法名稱的起點與依序的參數（沒有參數時是一個空字串參數）。 */
    public record Call(int start, List<Argument> arguments) { }

    /**
     * M9 T4：{@code text}（先以 {@link #blankComments} 去掉註解）中每一個名稱恰為 {@code name} 的方法呼叫（{@code name} 前面不是識別字字元；可以是
     * {@code world.name(…)} 或 {@code name(…)}），參數以最外層的逗號分開（略過字串、字元常值與巢狀的括號）。比照 {@code MembraneStateTest.toggleMutator} 的切法。
     */
    public static List<Call> calls(String text, String name) {
        List<Call> result = new ArrayList<>();
        Matcher matcher = Pattern.compile("(?<![\\w$])" + Pattern.quote(name) + "\\s*\\(").matcher(text);
        while (matcher.find()) {
            List<Argument> arguments = new ArrayList<>();
            int depth = 0, argumentStart = matcher.end();
            for (int index = matcher.end(); index < text.length(); index++) {
                char c = text.charAt(index);
                if (c == '"' || c == '\'') {
                    int end = index + 1;
                    while (end < text.length() && text.charAt(end) != c) end += text.charAt(end) == '\\' ? 2 : 1;
                    index = end;
                    continue;
                }
                if (depth == 0 && (c == ',' || c == ')')) {
                    arguments.add(new Argument(text.substring(argumentStart, index), argumentStart, index));
                    if (c == ')') break;
                    argumentStart = index + 1;
                    continue;
                }
                if (c == '(' || c == '[' || c == '{') depth++;
                if (c == ')' || c == ']' || c == '}') depth--;
            }
            result.add(new Call(matcher.start(), arguments));
        }
        return result;
    }
}
