package dev.quantumchamber.persistence;

import com.sun.jna.Platform;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 存檔換名（或建立連結）之後，把資料夾裡的那一筆也同步到磁碟（1.8.1 S3）。Linux、macOS 上，檔案內容同步過、換名卻還沒落盤時斷電，開機後看到的是上一版。
 * Windows 不能這樣同步資料夾，不做。這是降低機率，不是保證。
 * <p><b>失敗不丟例外</b>：這時新檔的內容已經寫入、也讀得回來，只是少了這一層保障，和 1.8.0 一樣。當成存檔失敗的話，不支援這個動作的檔案系統會變成存不了檔。
 */
public final class DirectorySync {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** 已經警告過的檔案或資料夾：存檔很頻繁，同一個連續失敗只記一次；成功之後再失敗會再記。 */
    private static final Set<Path> WARNED = ConcurrentHashMap.newKeySet();

    private DirectorySync() {}

    /** 同步 {@code file} 所在的資料夾。在換名成功之後呼叫；回傳有沒有同步成功（Windows、不是預設檔案系統時一律 false），呼叫端不必看。 */
    public static boolean afterRename(Path file) {
        return supported(file) && sync(file.toAbsolutePath().normalize().getParent(), StandardOpenOption.READ);
    }

    /**
     * 原版自己換名寫入的檔（{@code level.dat}）：原版沒有同步過內容，所以先同步內容、再同步資料夾；只同步資料夾的話，斷電可能留下空檔。失敗與略過的規則同 {@link #afterRename}。
     */
    static boolean afterVanillaSave(Path file) {
        return supported(file) && sync(file.toAbsolutePath().normalize(), StandardOpenOption.WRITE) && afterRename(file);
    }

    private static boolean supported(Path file) { return !Platform.isWindows() && file.getFileSystem() == FileSystems.getDefault(); }

    private static boolean sync(Path target, StandardOpenOption mode) {
        try (var channel = FileChannel.open(target, mode)) {
            channel.force(true);
            WARNED.remove(target);
            return true;
        } catch (IOException | RuntimeException failure) {
            if (WARNED.add(target)) LOGGER.warn("存檔已寫入，但同步不到磁碟；這時斷電可能退回上一版（連續失敗只記一次）：{}", target, failure);
            return false;
        }
    }
}
