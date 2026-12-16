package dev.quantumchamber.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * Linux spec 5.1：POSIX verifier 的目錄鏈與玩家檔規則（Ubuntu CI 與 Spark 執行，Windows 略過）。
 * 失敗訊息帶步驟名稱，這裡斷言的是「被哪一條擋下」，所以拿掉其中一條時對應的案例會變紅，不會被後面的檢查代替。
 */
@EnabledOnOs({OS.LINUX, OS.MAC})
class PosixPlayerCheckpointVerifierTest {
    @TempDir Path directory;

    /** spec 3.4 的實測：@TempDir 所在檔案系統的類型字串（plan Step 0 第 4 點，從 JUnit XML 讀）。 */
    @BeforeAll static void printTempDirFileSystemType(@TempDir Path shared) {
        String type;
        try { type = Files.getFileStore(shared).type(); }
        catch (IOException | RuntimeException failure) { type = "UNREADABLE " + failure; }
        System.err.println("POSIX_CHECKPOINT_FILESYSTEM os.name=" + System.getProperty("os.name") + " os.arch=" + System.getProperty("os.arch")
                + " tempDir=" + shared + " type=" + type);
    }

    @Test void precheckAndCheckpointPassWithoutCreatingFiles() throws Exception {
        Path save = Files.createDirectory(directory.resolve("save"));
        Path playerdata = Files.createDirectory(save.resolve("playerdata"));
        PosixPlayerCheckpointVerifier.verifyDirectory(playerdata);
        PosixPlayerCheckpointVerifier.verifyDirectory(playerdata);
        try (var listing = Files.list(playerdata)) { assertEquals(0, listing.count(), "預檢不得建立玩家檔"); }
        try (var listing = Files.list(save)) { assertEquals(1, listing.count(), "預檢不得在存檔根建立任何東西"); }
        Path absent = save.resolve("absent");
        assertThrows(IOException.class, () -> PosixPlayerCheckpointVerifier.verifyDirectory(absent));
        assertTrue(Files.notExists(absent), "預檢不得建立 playerdata");
        var expected = snapshot(); Path file = playerdata.resolve("player.dat");
        NbtIo.writeCompressed(expected, file);
        PosixPlayerCheckpointVerifier.verify(file, expected);
        assertEquals(expected, NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes()), "checkpoint 不改寫玩家檔");
    }

    @Test void symbolicLinksAtOrAboveTheSaveRootAreAllowed() throws Exception {
        var expected = snapshot();
        Path realSave = Files.createDirectory(directory.resolve("real-save"));
        Files.createDirectory(realSave.resolve("playerdata"));
        NbtIo.writeCompressed(expected, realSave.resolve("playerdata/player.dat"));
        Path linkedSave = Files.createSymbolicLink(directory.resolve("linked-save"), realSave);
        PosixPlayerCheckpointVerifier.verifyDirectory(linkedSave.resolve("playerdata"));
        PosixPlayerCheckpointVerifier.verify(linkedSave.resolve("playerdata/player.dat"), expected);

        Path realParent = Files.createDirectory(directory.resolve("real-parent"));
        Path nested = Files.createDirectories(realParent.resolve("save/playerdata"));
        NbtIo.writeCompressed(expected, nested.resolve("player.dat"));
        Path linkedParent = Files.createSymbolicLink(directory.resolve("linked-parent"), realParent);
        PosixPlayerCheckpointVerifier.verifyDirectory(linkedParent.resolve("save/playerdata"));
        PosixPlayerCheckpointVerifier.verify(linkedParent.resolve("save/playerdata/player.dat"), expected);
    }

    @Test void linkedPlayerdataIsRejected() throws Exception {
        var expected = snapshot();
        Path save = Files.createDirectory(directory.resolve("save"));
        Path realData = Files.createDirectory(save.resolve("real-data"));
        NbtIo.writeCompressed(expected, realData.resolve("player.dat"));
        Path playerdata = Files.createSymbolicLink(save.resolve("playerdata"), realData);
        IOException precheck = assertThrows(IOException.class, () -> PosixPlayerCheckpointVerifier.verifyDirectory(playerdata));
        assertTrue(precheck.getMessage().contains("不是連結"), precheck.getMessage());
        IOException checkpoint = assertThrows(IOException.class,
                () -> PosixPlayerCheckpointVerifier.verify(playerdata.resolve("player.dat"), expected));
        assertTrue(checkpoint.getMessage().contains("不是連結"), checkpoint.getMessage());
    }

    @Test void linkedPlayerFileIsRejected() throws Exception {
        var expected = snapshot();
        Path playerdata = Files.createDirectories(directory.resolve("save/playerdata"));
        Path elsewhere = directory.resolve("elsewhere.dat");
        NbtIo.writeCompressed(expected, elsewhere);
        Path file = Files.createSymbolicLink(playerdata.resolve("player.dat"), elsewhere);
        IOException failure = assertThrows(IOException.class, () -> PosixPlayerCheckpointVerifier.verify(file, expected));
        assertTrue(failure.getMessage().contains("一般檔案"), failure.getMessage());
    }

    @Test void fifoPlayerFileIsRejectedBeforeOpeningWithoutBlocking() throws Exception {
        Path playerdata = Files.createDirectories(directory.resolve("save/playerdata"));
        Path fifo = playerdata.resolve("player.dat");
        var process = new ProcessBuilder("mkfifo", fifo.toString()).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), output);
        try {
            IOException failure = assertTimeoutPreemptively(Duration.ofSeconds(10),
                    () -> assertThrows(IOException.class, () -> PosixPlayerCheckpointVerifier.verify(fifo, snapshot())));
            assertTrue(failure.getMessage().contains("一般檔案"), failure.getMessage());
        } finally {
            // 驗證若誤開 FIFO 而卡在 open：以讀寫模式開一次讓它返回，測試執行緒不會一直卡著。
            try (var unblock = FileChannel.open(fifo, StandardOpenOption.READ, StandardOpenOption.WRITE)) { }
        }
    }

    @Test void emptyAndOversizedPlayerFilesAreRejected() throws Exception {
        Path playerdata = Files.createDirectories(directory.resolve("save/playerdata"));
        Path empty = Files.createFile(playerdata.resolve("empty.dat"));
        IOException tooSmall = assertThrows(IOException.class, () -> PosixPlayerCheckpointVerifier.verify(empty, snapshot()));
        assertTrue(tooSmall.getMessage().contains("64 MiB"), tooSmall.getMessage());
        Path sparse = playerdata.resolve("sparse.dat");
        try (var channel = FileChannel.open(sparse, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            channel.write(ByteBuffer.wrap(new byte[] {1}), 64L * 1024 * 1024);
        }
        assertEquals(64L * 1024 * 1024 + 1, Files.size(sparse));
        IOException tooLarge = assertThrows(IOException.class, () -> PosixPlayerCheckpointVerifier.verify(sparse, snapshot()));
        assertTrue(tooLarge.getMessage().contains("64 MiB"), tooLarge.getMessage());
    }

    @Test void fullNbtEqualityIncludesUnknownModKeys() throws Exception {
        var expected = snapshot();
        Path file = Files.createDirectories(directory.resolve("save/playerdata")).resolve("player.dat");
        NbtIo.writeCompressed(expected, file);
        var changed = expected.copy(); changed.getCompound("othermod:data").putInt("Energy", 42);
        IOException failure = assertThrows(IOException.class, () -> PosixPlayerCheckpointVerifier.verify(file, changed));
        assertTrue(failure.getMessage().contains("完整 NBT"), failure.getMessage());
        assertEquals(expected, NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes()));
    }

    @Test void missingCorruptAndStaleOfficialFileCannotUseBackupAsSuccess() throws Exception {
        var expected = snapshot();
        Path playerdata = Files.createDirectories(directory.resolve("save/playerdata"));
        Path file = playerdata.resolve("player.dat");
        NbtIo.writeCompressed(expected, playerdata.resolve("player.dat_old"));
        assertThrows(IOException.class, () -> PosixPlayerCheckpointVerifier.verify(file, expected));
        Files.write(file, new byte[] {0, 1, 2});
        IOException corrupt = assertThrows(IOException.class, () -> PosixPlayerCheckpointVerifier.verify(file, expected));
        assertTrue(corrupt.getMessage().contains("解壓玩家檔 NBT"), corrupt.getMessage());
        var stale = expected.copy(); stale.putInt("foodLevel", 1); NbtIo.writeCompressed(stale, file);
        IOException old = assertThrows(IOException.class, () -> PosixPlayerCheckpointVerifier.verify(file, expected));
        assertTrue(old.getMessage().contains("完整 NBT"), old.getMessage());
    }

    @Test void relativePathWithParentSegmentsPasses() throws Exception {
        var expected = snapshot();
        Path playerdata = Files.createDirectories(directory.resolve("save/playerdata"));
        NbtIo.writeCompressed(expected, playerdata.resolve("player.dat"));
        Path relative = Path.of("").toAbsolutePath().relativize(playerdata);
        assertTrue(!relative.isAbsolute() && relative.toString().contains(".."), "相對路徑要含「..」：" + relative);
        PosixPlayerCheckpointVerifier.verifyDirectory(relative);
        PosixPlayerCheckpointVerifier.verify(relative.resolve("player.dat"), expected);
    }

    /** /proc 的存檔根是 /，procfs 的 st_dev 和 / 不同：必須被同裝置那一條擋下（排在檔案系統類型之前）。 */
    @Test @EnabledOnOs(OS.LINUX) void playerdataOnAnotherDeviceIsRejectedBySameDeviceRule() {
        IOException failure = assertThrows(IOException.class, () -> PosixPlayerCheckpointVerifier.verifyDirectory(Path.of("/proc")));
        assertTrue(failure.getMessage().contains("同裝置"), failure.getMessage());
    }

    private static NbtCompound snapshot() {
        var nbt = new NbtCompound(); nbt.putInt("DataVersion", 3953); nbt.putInt("foodLevel", 20);
        var extra = new NbtCompound(); extra.putInt("Energy", 41); nbt.put("othermod:data", extra); return nbt;
    }
}
