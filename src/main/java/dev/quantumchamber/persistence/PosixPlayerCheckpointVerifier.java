package dev.quantumchamber.persistence;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;

/**
 * Linux／macOS 的玩家原生 checkpoint 驗證（Linux spec 3.3、3.4），只用 {@code java.nio}、不用 JNA。
 * <p>目錄鏈：存檔根（playerdata 的上一層）以 {@code toRealPath()} 解析，它本身與它的上層可以是連結；存檔根之下的 playerdata 必須是普通目錄、
 * 不是連結、和存檔根在同一個裝置，檔案系統類型不在拒絕清單。checkpoint 會做的系統性操作（目錄 fsync、檔案系統類型、同裝置）預檢都先做過，
 * 避免預檢通過、入場之後 checkpoint 卻每次失敗而卡在 RETURNING。
 * <p>玩家檔：開檔前以 NOFOLLOW 讀屬性（一般檔案、1 B～64 MiB），同一個 channel 讀出、比對完整 NBT、{@code force}、從位置 0 重讀比對位元組，
 * 再對 playerdata 目錄 fsync；前後以路徑重核 fileKey 與大小。這是路徑層級的再核，不是開檔之後的 fd 身分；也沒有祖先目錄的鎖定（spec 第 9 節已知限制）。
 * <p>失敗一律丟 {@link IOException}，訊息寫明是哪一步；{@link RuntimeException} 包成 {@link IOException}（比照 Windows verifier）。
 */
final class PosixPlayerCheckpointVerifier {
    private static final long MAX_PLAYER_BYTES = 64L * 1024 * 1024;
    /** spec 3.4：網路或主機共享的類型，以及不支援 hardlink 的類型（HOME 回程的收據以 hardlink 發布，這類磁碟一開始就擋）。 */
    private static final Set<String> REJECTED_FILE_SYSTEMS = Set.of(
            "nfs", "nfs4", "cifs", "smb3", "smbfs", "afpfs", "webdav", "afs", "ceph", "fuse.ceph-fuse", "fuse.glusterfs", "fuse.sshfs",
            "lustre", "gpfs", "beegfs", "9p", "drvfs", "vboxsf", "virtiofs",
            "vfat", "msdos", "exfat");
    /**
     * 預檢的目錄 fsync 已經成功過的 playerdata（spec 3.3 目錄鏈第 6 步、D-10）：鍵是存檔根的實際路徑加 playerdata 的 fileKey。
     * 協調器每 20 tick 重試出發，每次都 fsync 會變成每秒一次的磁碟同步；「這個檔案系統接受目錄 fsync」在同一個程序裡不會變。checkpoint 本身的目錄 fsync 不用這份記憶，
     * 但它失敗時會撤銷對應的記錄。
     */
    private static final Set<DirectoryKey> DIRECTORY_FORCE_CONFIRMED = ConcurrentHashMap.newKeySet();

    private PosixPlayerCheckpointVerifier() {}

    /** 入場前能力預檢：目錄鏈第 1～6 步。不建立任何目錄，也不開任何玩家檔。 */
    static void verifyDirectory(Path playerdata) throws IOException {
        try {
            var chain = directoryChain(playerdata);
            var key = chain.fileKey() == null ? null : new DirectoryKey(chain.saveReal(), chain.fileKey());
            if (key != null && DIRECTORY_FORCE_CONFIRMED.contains(key)) return;
            forceDirectory(chain.target(), "預檢的目錄 fsync");
            if (key != null) DIRECTORY_FORCE_CONFIRMED.add(key);
        } catch (RuntimeException exception) {
            throw new IOException("POSIX checkpoint 無法安全驗證 playerdata 目錄", exception);
        }
    }

    /** 入場後的 checkpoint：對 {@code path} 的上一層跑目錄鏈第 1～5 步，再驗玩家檔（spec 3.3 玩家檔第 2～9 步）。 */
    static void verify(Path path, NbtCompound expected) throws IOException {
        try {
            Path absolute = path.toAbsolutePath();
            Path parent = absolute.getParent();
            Path name = absolute.getFileName();
            if (parent == null || name == null || dotName(name)) throw failure("玩家檔路徑", "最後一段必須是一般檔名：" + absolute);
            var chain = directoryChain(parent);
            // 之後一律以已驗證的 playerdata 加檔名為基準，不再用呼叫者給的相對路徑。
            Path file = chain.target().resolve(name);
            // 開檔之前先確認是一般檔案：對 FIFO 開讀會卡住伺服器執行緒。
            var before = attributes(file, "開檔前的玩家檔屬性");
            if (!before.isRegularFile()) throw failure("開檔前的玩家檔屬性", "玩家檔必須是一般檔案（不是連結、FIFO 或裝置）：" + file);
            long length = before.size();
            if (length < 1 || length > MAX_PLAYER_BYTES) throw failure("開檔前的玩家檔屬性", "玩家 compressed 檔超出 1 B～64 MiB 邊界：" + length);
            if (before.fileKey() == null) throw failure("開檔前的玩家檔屬性", "玩家檔沒有 fileKey：" + file);
            try (var channel = io("以 NOFOLLOW_LINKS 開玩家檔", () -> FileChannel.open(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))) {
                long opened = io("讀開檔後的大小", channel::size);
                if (opened != length) throw failure("讀開檔後的大小", "開檔後的大小 " + opened + " 和開檔前的 " + length + " 不同");
                byte[] first = readFully(channel, (int) length, "讀玩家檔");
                same(file, before, "讀完之後的路徑重核");
                NbtCompound actual = io("解壓玩家檔 NBT",
                        () -> NbtIo.readCompressed(new ByteArrayInputStream(first), NbtSizeTracker.ofUnlimitedBytes()));
                if (!expected.equals(actual)) throw failure("完整 NBT 比對", "正式玩家檔仍是舊資料或完整 NBT 不相等");
                io("玩家檔 force", () -> { channel.force(true); return null; });
                byte[] second = readFully(channel, (int) length, "force 之後從位置 0 重讀");
                if (!Arrays.equals(first, second)) throw failure("force 之後從位置 0 重讀", "force 後同一個 channel 的內容改變");
                // 讓原版 rename 寫進目錄的那一筆落盤；失敗就是 checkpoint 失敗，不吞掉。
                try {
                    forceDirectory(chain.target(), "checkpoint 的目錄 fsync");
                } catch (IOException exception) {
                    // 撤銷預檢記憶：下一次預檢重做目錄 fsync，持續失敗時在入場前受控拒絕，而不是每次入場都在 checkpoint 失敗。
                    if (chain.fileKey() != null) DIRECTORY_FORCE_CONFIRMED.remove(new DirectoryKey(chain.saveReal(), chain.fileKey()));
                    throw exception;
                }
                same(file, before, "最後的路徑重核");
            }
        } catch (RuntimeException exception) {
            throw new IOException("POSIX checkpoint 無法安全驗證玩家檔", exception);
        }
    }

    /** 同裝置（spec 3.3 目錄鏈第 4 步）：playerdata 的 {@code unix:dev} 必須等於存檔根的；讀不到就不相同。 */
    static boolean sameDevice(Object saveRoot, Object playerdata) {
        return saveRoot != null && saveRoot.equals(playerdata);
    }

    /** spec 3.4 的檔案系統拒絕清單；類型讀不到（null 或空白）也保守拒絕。 */
    static boolean rejectedFileSystem(String type) {
        return type == null || type.isBlank() || REJECTED_FILE_SYSTEMS.contains(type.toLowerCase(Locale.ROOT));
    }

    /** 目錄鏈第 1～5 步。回傳存檔根的實際路徑、以它為基準的 playerdata，以及 playerdata 的 fileKey。 */
    private static DirectoryChain directoryChain(Path playerdata) throws IOException {
        // 第 1 步：預設檔案系統；不先 normalize()，讓「..」交給系統解析。
        if (playerdata.getFileSystem() != FileSystems.getDefault()) throw failure("路徑", "checkpoint 只支援預設檔案系統");
        Path absolute = playerdata.toAbsolutePath();
        Path parent = absolute.getParent();
        Path name = absolute.getFileName();
        if (parent == null || name == null || dotName(name)) throw failure("路徑", "playerdata 的最後一段必須是一般名稱：" + absolute);
        // 第 2 步：存檔根本身與它的上層可以是連結（[Q2]）。
        Path saveReal = io("解析存檔根", () -> parent.toRealPath());
        // 第 3 步：存檔根之下只有 playerdata 這一層；它必須是普通目錄、不是連結，實際路徑就是它自己。
        Path target = saveReal.resolve(name);
        var attributes = attributes(target, "playerdata 屬性");
        if (!attributes.isDirectory() || attributes.isSymbolicLink() || attributes.isOther())
            throw failure("playerdata 屬性", "playerdata 必須是普通目錄、不是連結：" + target);
        Path real = io("解析 playerdata", () -> target.toRealPath());
        if (!real.equals(target)) throw failure("解析 playerdata", "playerdata 的實際路徑不是它自己：" + target + " → " + real);
        // 第 4 步：和存檔根同一個裝置（擋 bind mount、btrfs 子卷、ZFS dataset；[S8]）。排在檔案系統類型之前，失敗訊息分得出是哪一條。
        Object saveDevice = io("讀存檔根的裝置", () -> Files.getAttribute(saveReal, "unix:dev", LinkOption.NOFOLLOW_LINKS));
        Object targetDevice = io("讀 playerdata 的裝置", () -> Files.getAttribute(target, "unix:dev", LinkOption.NOFOLLOW_LINKS));
        if (!sameDevice(saveDevice, targetDevice))
            throw failure("同裝置", "playerdata 和存檔根不在同一個裝置：" + target + "（" + targetDevice + "）、" + saveReal + "（" + saveDevice + "）");
        // 第 5 步：檔案系統類型（[S3]）；getFileStore 丟例外也拒絕。
        String type = io("讀檔案系統類型", () -> Files.getFileStore(target).type());
        if (rejectedFileSystem(type)) throw failure("檔案系統類型", "檔案系統類型 " + type + " 不支援（網路、主機共享或不支援 hardlink）：" + target);
        return new DirectoryChain(saveReal, target, attributes.fileKey());
    }

    private static boolean dotName(Path name) {
        String value = name.toString();
        return value.equals(".") || value.equals("..");
    }

    private static BasicFileAttributes attributes(Path path, String step) throws IOException {
        return io(step, () -> Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS));
    }

    /** 以路徑重核玩家檔：仍是一般檔案，fileKey（裝置＋inode）與大小都和開檔前相同。 */
    private static void same(Path file, BasicFileAttributes before, String step) throws IOException {
        var now = attributes(file, step);
        if (!now.isRegularFile() || !Objects.equals(before.fileKey(), now.fileKey()) || now.size() != before.size())
            throw failure(step, "玩家檔的 fileKey 或大小和開檔前不同：" + file);
    }

    /** 從位置 0 讀滿 {@code length} 個位元組（不移動 channel 自己的位置）。 */
    private static byte[] readFully(FileChannel channel, int length, String step) throws IOException {
        var buffer = ByteBuffer.allocate(length);
        while (buffer.hasRemaining()) {
            int read = io(step, () -> channel.read(buffer, buffer.position()));
            if (read < 0) throw failure(step, "讀到 " + buffer.position() + " 位元組就到檔尾，預期 " + length);
            // 阻塞模式的本機一般檔案不會讀到 0；若有檔案系統回 EAGAIN，失敗關閉而不是讓伺服器執行緒空轉。
            if (read == 0) throw failure(step, "讀到 " + buffer.position() + " 位元組時沒有進度，預期 " + length);
        }
        return buffer.array();
    }

    /** 以 READ 開目錄的 channel 再 {@code force(true)}。macOS 的 {@code F_FULLFSYNC} 不支援時會在這裡失敗（spec 3.6）。 */
    private static void forceDirectory(Path directory, String step) throws IOException {
        io(step, () -> {
            try (var channel = FileChannel.open(directory, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) { channel.force(true); }
            return null;
        });
    }

    private static IOException failure(String step, String detail) {
        return new IOException("POSIX checkpoint「" + step + "」：" + detail);
    }

    /** 執行一個 {@code java.nio} 呼叫；丟出的 {@link IOException} 包一層，訊息帶上步驟名稱。 */
    private static <T> T io(String step, IoAction<T> action) throws IOException {
        try { return action.run(); }
        catch (IOException exception) { throw new IOException("POSIX checkpoint「" + step + "」失敗：" + exception, exception); }
    }

    @FunctionalInterface private interface IoAction<T> { T run() throws IOException; }
    private record DirectoryChain(Path saveReal, Path target, Object fileKey) {}
    private record DirectoryKey(Path saveReal, Object fileKey) {}
}
