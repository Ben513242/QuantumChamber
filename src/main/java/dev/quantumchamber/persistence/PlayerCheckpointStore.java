package dev.quantumchamber.persistence;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import com.sun.jna.Platform;
import dev.quantumchamber.mixin.PlayerManagerSaveInvoker;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.WorldSavePath;

/**
 * 原生保存後的窄確認原語；不提供跨檔原子性，也不自行改寫玩家檔案。
 * <p>平台只在 {@link #platform()} 判斷一次（Linux spec 3.1）：Windows 走 {@link WindowsPlayerCheckpointVerifier}，Linux／macOS 走
 * {@link PosixPlayerCheckpointVerifier}，其他平台預檢與 checkpoint 都受控拒絕。testmod 的平台模擬攔的就是這個判斷點。
 */
public final class PlayerCheckpointStore {
    private static final String UNSUPPORTED_PLATFORM = "checkpoint 尚未支援這個平台（os.name=" + System.getProperty("os.name") + "），保守拒絕";

    private PlayerCheckpointStore() {}

    /**
     * 入場前的 checkpoint 能力預檢：與 {@link #verifyAndForce} 相同的平台判斷，並以同一個 verifier 對正式 playerdata 目錄做 checkpoint
     * 會依賴的檢查。Windows：磁碟路徑、本機固定 NTFS、同 volume、每一層祖先的普通目錄／reparse 拒絕與 namespace 再核；Linux／macOS：
     * 存檔根之下的普通目錄與連結拒絕、同裝置、檔案系統類型、目錄 fsync（每個程序只做一次）。不支援的平台直接回原因。
     * 不建立目錄、不開啟也不讀寫任何玩家檔；回傳空值才代表這台 server 可以嘗試原生 checkpoint。
     */
    public static Optional<String> unsupportedReason(MinecraftServer server) {
        return unsupportedReason(server.getSavePath(WorldSavePath.PLAYERDATA));
    }

    /** 這個平台會不會嘗試原生 checkpoint（判斷點的結果不是 UNSUPPORTED）。經同一個判斷點，所以 testmod 的平台模擬開著時回 false。 */
    public static boolean nativeCheckpointPlatform() {
        return platform() != CheckpointPlatform.UNSUPPORTED;
    }

    /** 唯一呼叫 {@code Platform.isXxx()} 的地方；testmod 的 {@code CheckpointPlatformFaultMixin} 在開頭注入。 */
    private static CheckpointPlatform platform() {
        return classify(Platform.isWindows(), Platform.isLinux(), Platform.isMac());
    }

    /** spec 3.1 的分類：Windows 優先，Linux 或 macOS 是 POSIX，其他不支援。 */
    static CheckpointPlatform classify(boolean windows, boolean linux, boolean mac) {
        if (windows) return CheckpointPlatform.WINDOWS;
        if (linux || mac) return CheckpointPlatform.POSIX;
        return CheckpointPlatform.UNSUPPORTED;
    }

    static Optional<String> unsupportedReason(Path playerdata) {
        return switch (platform()) {
            case WINDOWS -> windowsUnsupportedReason(playerdata);
            case POSIX -> posixUnsupportedReason(playerdata);
            case UNSUPPORTED -> Optional.of(UNSUPPORTED_PLATFORM);
        };
    }

    private static Optional<String> posixUnsupportedReason(Path playerdata) {
        try {
            PosixPlayerCheckpointVerifier.verifyDirectory(playerdata);
            return Optional.empty();
        } catch (IOException exception) {
            // POSIX verifier 的步驟訊息已帶上直接原因；訊息裡已有的原因不再重複附加。
            var reason = new StringBuilder(String.valueOf(exception.getMessage()));
            for (Throwable cause = exception.getCause(); cause != null; cause = cause.getCause()) {
                String text = cause.toString();
                if (reason.indexOf(text) < 0) reason.append("；原因：").append(text);
            }
            return Optional.of(reason.toString());
        }
    }

    private static Optional<String> windowsUnsupportedReason(Path playerdata) {
        try {
            new WindowsPlayerCheckpointVerifier(new WindowsCheckpointNative()).verifyDirectory(playerdata);
            return Optional.empty();
        } catch (IOException exception) {
            var reason = new StringBuilder(String.valueOf(exception.getMessage()));
            for (Throwable cause = exception.getCause(); cause != null; cause = cause.getCause()) reason.append("；原因：").append(cause);
            return Optional.of(reason.toString());
        } catch (RuntimeException | LinkageError exception) {
            return Optional.of("Windows checkpoint 原生相依性不可用：" + exception);
        }
    }

    public static void saveAndVerify(MinecraftServer server, ServerPlayerEntity player,
            Optional<PlayerRecoveryCheckpoint> expected) throws IOException {
        Objects.requireNonNull(expected, "expected");
        if (!server.isOnThread() || player.getServer() != server) throw new IOException("checkpoint 只能在所屬伺服器執行緒保存");
        verifyMarker(player, expected);
        try {
            ((PlayerManagerSaveInvoker) server.getPlayerManager()).quantumchamber$savePlayerData(player);
            verifyMarker(player, expected);
            // pinned 1.21 PlayerEntity serializer 本身加入 DataVersion；完整快照保留所有其他 mod 欄位。
            NbtCompound snapshot = player.writeNbt(new NbtCompound());
            Path official = server.getSavePath(WorldSavePath.PLAYERDATA).resolve(player.getUuidAsString() + ".dat");
            verifyAndForce(official, snapshot);
        } catch (RuntimeException exception) {
            throw new IOException("原生玩家 checkpoint 保存／讀回失敗", exception);
        }
    }

    private static void verifyMarker(ServerPlayerEntity player, Optional<PlayerRecoveryCheckpoint> expected) throws IOException {
        try {
            var actual = ((PlayerRecoveryCheckpointAccess) player).quantumchamber$getRecoveryCheckpoint();
            if (expected.isPresent() && !expected.equals(actual)) throw new IOException("runtime marker 與要求的 checkpoint 不符");
        } catch (IllegalStateException exception) {
            throw new IOException("玩家 marker 不健康", exception);
        }
    }

    static void verifyAndForce(Path path, NbtCompound expected) throws IOException {
        switch (platform()) {
            case WINDOWS -> windowsVerifyAndForce(path, expected);
            case POSIX -> PosixPlayerCheckpointVerifier.verify(path, expected);
            case UNSUPPORTED -> throw new IOException(UNSUPPORTED_PLATFORM);
            // enum 的 switch 陳述式編譯器不要求窮舉；將來多一個平台常數卻沒補 case 時，失敗關閉而不是靜默成功。
            default -> throw new IOException(UNSUPPORTED_PLATFORM);
        }
    }

    private static void windowsVerifyAndForce(Path path, NbtCompound expected) throws IOException {
        try {
            new WindowsPlayerCheckpointVerifier(new WindowsCheckpointNative()).verify(path, expected);
        } catch (RuntimeException | LinkageError exception) {
            throw new IOException("Windows checkpoint 原生相依性不可用", exception);
        }
    }
}
