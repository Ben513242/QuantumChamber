package dev.quantumchamber.persistence;

/**
 * 玩家原生 checkpoint 的平台分類（Linux spec 3.1）：{@link PlayerCheckpointStore} 唯一的平台判斷點回傳這三種之一。
 * public 是為了讓 testmod 的平台模擬 mixin 能直接回傳 {@link #UNSUPPORTED}。
 */
public enum CheckpointPlatform {
    /** Windows：本機固定 NTFS，經 {@code WindowsPlayerCheckpointVerifier}。 */
    WINDOWS,
    /** Linux 與 macOS：本機檔案系統，經 {@code PosixPlayerCheckpointVerifier}（純 {@code java.nio}）。 */
    POSIX,
    /** 其他平台：預檢與 checkpoint 都受控拒絕。 */
    UNSUPPORTED
}
