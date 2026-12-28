package dev.quantumchamber.persistence;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** 1.8.1 S3：換名之後同步資料夾。斷電本身測不到，這裡守的是「同步不了時，不能讓原本成功的存檔變成失敗」，以及 Linux 上真的有同步。Windows 不做這件事，主要靠 Ubuntu CI。 */
class DirectorySyncTest {
    @Test
    void failureNeverReachesTheCaller(@TempDir Path root) {
        var missing = root.resolve("missing").resolve("saved.dat");
        assertFalse(DirectorySync.afterRename(missing), "資料夾打不開：不丟例外，只回報沒有同步");
        assertFalse(DirectorySync.afterVanillaSave(missing), "檔案打不開：不丟例外，只回報沒有同步");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "Windows 不能這樣同步資料夾，正式程式也不做")
    void directoryIsSyncedAndTheFileIsUntouched(@TempDir Path root) throws Exception {
        var saved = Files.write(root.resolve("saved.dat"), new byte[] {1, 2, 3});
        assertTrue(DirectorySync.afterRename(saved));
        assertTrue(DirectorySync.afterVanillaSave(saved));
        assertArrayEquals(new byte[] {1, 2, 3}, Files.readAllBytes(saved), "以寫入模式打開只為了同步，不能清掉內容");
    }
}
