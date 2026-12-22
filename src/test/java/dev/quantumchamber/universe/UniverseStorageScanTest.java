package dev.quantumchamber.universe;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 1.4.0 W3（spec W3）：宇宙資料夾裡多出來的東西。可能是世界資料、分不清楚的照舊擋住開服（不刪、不搬）；確定不是的只警告。
 * 兩層（{@code universe/} 與 {@code <id>/}）是同一套規則，所以每個案例兩層都驗。
 */
class UniverseStorageScanTest {
    private static final UUID ID = UUID.fromString("0a1b2c3d-0000-4000-8000-000000000001");
    private static final String OTHER = "0a1b2c3d-0000-4000-8000-000000000002";

    @TempDir Path temp;
    private Path save, universes, known;
    private Collection<UniverseRecord> records;

    @BeforeEach void prepare() throws Exception {
        save = temp.resolve("save");
        universes = save.resolve("dimensions/quantumchamber/universe");
        known = universes.resolve(ID.toString());
        var catalog = new UniverseRegistryState();
        catalog.allocateOverworld(ID, 0);
        records = catalog.records().values();
        write(known.resolve("overworld/region/r.0.0.mca"));
    }

    // ---- 只警告 ----

    @ParameterizedTest
    @ValueSource(strings = {"desktop.ini", ".DS_Store", "Thumbs.db", "0a1b2c3d-0000-4000-8000-000000000001.zip", "新增文字文件.txt"})
    void ordinaryFilesOnlyWarn(String name) throws Exception {
        for (var layer : List.of(universes, known)) write(layer.resolve(name));
        assertStrays(universes.resolve(name), known.resolve(name));
    }

    @Test void foldersWithoutWorldDataOnlyWarn() throws Exception {
        for (var layer : List.of(universes, known)) {
            Files.createDirectories(layer.resolve("新增資料夾"));
            Files.createDirectories(layer.resolve("empty/one/two/three"));
            write(layer.resolve("筆記/圖片/a/說明.txt"));
        }
        assertStrays(universes.resolve("empty"), universes.resolve("新增資料夾"), universes.resolve("筆記"),
                known.resolve("empty"), known.resolve("新增資料夾"), known.resolve("筆記"));
    }

    @Test void nothingExtraMeansNothingToReport() throws Exception {
        assertStrays();
        // 還沒有任何宇宙的存檔；以及登記了、資料夾卻不見（重新生成，維持 1.3.3）。
        for (var root : List.of(temp.resolve("absent"), temp.resolve("lost"))) {
            if (root.endsWith("lost")) Files.createDirectories(root.resolve("dimensions/quantumchamber/universe"));
            assertEquals(new UniverseStorageScan.Result(java.util.Optional.empty(), List.of()), UniverseStorageScan.inspect(root, records));
        }
    }

    // ---- 擋 ----

    /** 1：名稱含宇宙 ID、沒有登記的資料夾，空的也擋（不分大小寫，前後可以有別的字）。5：檔案只擋名稱恰好是 ID 的。 */
    @ParameterizedTest
    @ValueSource(strings = {OTHER, "0A1B2C3D-0000-4000-8000-00000000000F", "0a1b2c3d-0000-4000-8000-000000000001 - 複製", "backup_0A1B2C3D-0000-4000-8000-000000000001.old"})
    void unregisteredUniverseFoldersBlock(String name) throws Exception {
        for (var layer : List.of(universes, known)) {
            var folder = Files.createDirectories(layer.resolve(name));
            assertBlocked(folder, "名稱含宇宙 ID");
            Files.delete(folder);
        }
    }

    @Test void fileNamedExactlyLikeAUniverseBlocks() throws Exception {
        for (var layer : List.of(universes, known)) {
            var file = write(layer.resolve(OTHER));
            assertBlocked(file, "名稱就是宇宙 ID");
            Files.delete(file);
        }
    }

    /** 2：不認得的資料夾裡有世界資料，往下 3 層都看得到。 */
    @ParameterizedTest
    @ValueSource(strings = {"region/", "entities/", "poi/", "data/", "overworld/", "Region/", "r.0.0.mca", "R.-1.2.MCA", "level.dat"})
    void foldersHoldingWorldDataBlock(String evidence) throws Exception {
        for (var layer : List.of(universes, known)) for (var below : List.of("", "a/", "a/b/")) {
            var stray = layer.resolve("backup"); var found = stray.resolve(below + evidence);
            if (evidence.endsWith("/")) Files.createDirectories(found); else write(found);
            assertBlocked(stray, "世界資料");
            deleteTree(stray);
        }
    }

    /** 2：名稱含宇宙 ID 的資料夾被包在別的資料夾裡，也分不清楚。 */
    @Test void universeFolderInsideAnotherFolderBlocks() throws Exception {
        Files.createDirectories(universes.resolve("backup/2026/" + OTHER));
        assertBlocked(universes.resolve("backup"), "世界資料");
    }

    /** 2：看不完的資料夾（項目太多，或 3 層以下還有東西）當作分不清楚。 */
    @Test void foldersTooLargeOrTooDeepToJudgeBlock() throws Exception {
        for (int i = 0; i < UniverseStorageScan.MAX_ENTRIES; i++) write(universes.resolve("many/" + i + ".txt"));
        assertStrays(universes.resolve("many"));
        write(universes.resolve("many/one-more.txt"));
        assertBlocked(universes.resolve("many"), "看不完");
        deleteTree(universes.resolve("many"));
        write(known.resolve("deep/a/b/c/hidden.txt"));
        assertBlocked(known.resolve("deep"), "看不完");
    }

    /** 3：連結（Windows 的 junction 不需要權限；其他平台用符號連結），直接放著或包在不認得的資料夾裡。 */
    @Test void linksBlockAndAreNeverFollowed() throws Exception {
        var elsewhere = Files.createDirectories(temp.resolve("elsewhere"));
        for (var link : List.of(universes.resolve("link"), known.resolve("link"), known.resolve("folder/link"))) {
            Files.createDirectories(link.getParent());
            directoryLink(link, elsewhere);
            assertBlocked(link.getParent().endsWith("folder") ? link.getParent() : link, "連結");
            Files.delete(link);
            if (link.getParent().endsWith("folder")) Files.delete(link.getParent());
        }
        assertStrays();
    }

    /** 4：登記的位置與 {@code universe} 本身，是檔案或連結都擋；訊息不能叫人把它移走（移走會重新生成）。 */
    @Test void registeredPlacesMustBeRealFolders() throws Exception {
        for (var place : List.of(known.resolve("overworld"), known, universes)) {
            var moved = temp.resolve("moved-" + place.getFileName());
            Files.move(place, moved);
            write(place);
            assertPlaceBlocked(place);
            Files.delete(place);
            directoryLink(place, moved);
            // Windows 上是 junction：把宇宙移到別的磁碟的做法，1.3.3 開得了，要照樣能開。其他平台是符號連結，1.3.3 就擋。
            if (Files.isSymbolicLink(place)) assertPlaceBlocked(place); else assertStrays();
            Files.delete(place);
            Files.move(moved, place);
        }
        assertStrays();
    }

    /** 6：讀不到就擋，訊息指出是哪一個資料夾。 */
    @Test void unreadableFoldersBlock() throws Exception {
        Files.createDirectories(universes.resolve("backup"));
        for (var unreadable : List.of(universes, known, universes.resolve("backup"))) {
            for (var failure : List.of(new AccessDeniedException(unreadable.toString()), new UncheckedIOException(new IOException("受控 " + unreadable)))) {
                var result = UniverseStorageScan.inspect(save, records, (folder, max) -> {
                    if (!folder.equals(unreadable)) return UniverseStorageScan.list(folder, max);
                    if (failure instanceof IOException io) throw io;
                    throw (UncheckedIOException) failure;
                });
                var blocked = result.blocked().orElseThrow();
                assertEquals(unreadable, blocked.path());
                assertTrue(blocked.reason().contains("讀取失敗"), blocked::reason);
                assertFalse(blocked.reason().contains(temp.toString()), "原因不帶本機的完整路徑");
            }
        }
    }

    // ---- 開服的處置 ----

    /** 擋下：丟例外、不警告，訊息是存檔內的相對路徑。只警告：一次開服一則，最多列 10 個並附總數。兩種都不動任何檔案。 */
    @Test void startupThrowsOrWarnsOnceWithoutTouchingAnything() throws Exception {
        for (int i = 0; i < 12; i++) write(universes.resolve("note-" + (char) ('a' + i) + ".txt"));
        Files.createDirectories(known.resolve("empty"));
        var warnings = new ArrayList<String>(); var before = tree();
        UniverseStorageScan.requireReady(save, records, warnings::add);
        assertEquals(1, warnings.size());
        var warning = warnings.getFirst().replace('\\', '/');
        assertTrue(warning.contains("13"), "總數：" + warning);
        assertEquals(10, warning.split("dimensions/quantumchamber/universe/", -1).length - 1, "最多列 10 個：" + warning);
        assertFalse(warning.contains(temp.toString().replace('\\', '/')), "不帶本機的完整路徑：" + warning);
        assertEquals(before, tree());

        warnings.clear();
        write(universes.resolve("backup/region/r.0.0.mca")); before = tree();
        var refused = assertThrows(IllegalStateException.class, () -> UniverseStorageScan.requireReady(save, records, warnings::add));
        assertTrue(refused.getMessage().replace('\\', '/').contains("：dimensions/quantumchamber/universe/backup（"), refused::getMessage);
        assertFalse(refused.getMessage().contains(temp.toString()), "不帶本機的完整路徑");
        assertEquals(List.of(), warnings); assertEquals(before, tree());

        deleteTree(universes.resolve("backup")); deleteTree(known.resolve("empty"));
        for (int i = 0; i < 12; i++) Files.delete(universes.resolve("note-" + (char) ('a' + i) + ".txt"));
        UniverseStorageScan.requireReady(save, records, warnings::add);
        assertEquals(List.of(), warnings, "沒有多餘的東西就不記");
    }

    // ---- fixture ----

    private void assertStrays(Path... expected) {
        var result = UniverseStorageScan.inspect(save, records);
        assertEquals(java.util.Optional.empty(), result.blocked());
        assertEquals(List.of(expected).stream().sorted().toList(), result.strays().stream().sorted().toList());
        assertEquals(java.util.Optional.empty(), UniverseRegistryState.findOrphan(save, records));
    }
    private void assertBlocked(Path expected, String reason) {
        var blocked = UniverseStorageScan.inspect(save, records).blocked().orElseThrow(() -> new AssertionError("應該擋下：" + expected));
        assertEquals(expected, blocked.path());
        assertTrue(blocked.reason().contains(reason), () -> "原因要說明「" + reason + "」：" + blocked.reason());
        assertTrue(blocked.reason().contains("移走"), "多餘的東西移走之後就能開");
        assertEquals(java.util.Optional.of(expected), UniverseRegistryState.findOrphan(save, records));
    }
    private void assertPlaceBlocked(Path place) {
        var blocked = UniverseStorageScan.inspect(save, records).blocked().orElseThrow(() -> new AssertionError("應該擋下：" + place));
        assertEquals(place, blocked.path());
        assertFalse(blocked.reason().contains("移走"), () -> "登記的位置不能叫人移走：" + blocked.reason());
        assertTrue(blocked.reason().contains("放回"), blocked::reason);
    }
    private static Path write(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.write(file, new byte[] {1});
    }
    private Map<String, Long> tree() throws IOException {
        var all = new TreeMap<String, Long>();
        try (var paths = Files.walk(save)) {
            for (var path : paths.toList()) all.put(save.relativize(path).toString(), Files.isRegularFile(path) ? Files.getLastModifiedTime(path).toMillis() * 31 + Files.size(path) : -1);
        }
        return all;
    }
    private static void deleteTree(Path root) throws IOException {
        try (var paths = Files.walk(root)) { for (var path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(path); }
    }
    /** 比照 {@code M7HomeHistoryTest}：Windows 用 junction（不需要開發人員模式或管理員），其他平台用符號連結。 */
    private static void directoryLink(Path link, Path target) throws Exception {
        if (com.sun.jna.Platform.isWindows()) {
            var process = new ProcessBuilder("cmd.exe", "/d", "/c", "mklink", "/J", link.toString(), target.toString()).redirectErrorStream(true).start();
            var output = process.getInputStream().readAllBytes();
            assertEquals(0, process.waitFor(), () -> "無法建立 fixture junction：" + new String(output));
        } else {
            Files.createSymbolicLink(link, target);
        }
    }
}
