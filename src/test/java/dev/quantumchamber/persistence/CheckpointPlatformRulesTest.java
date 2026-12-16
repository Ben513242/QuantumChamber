package dev.quantumchamber.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

/** Linux spec 5.1 的純函式規則：平台分類（3.1）、檔案系統拒絕清單（3.4）、同裝置（3.3 第 4 步）。所有平台都跑。 */
class CheckpointPlatformRulesTest {
    @Test void classifyPrefersWindowsThenPosixElseUnsupported() {
        assertEquals(CheckpointPlatform.WINDOWS, PlayerCheckpointStore.classify(true, false, false));
        assertEquals(CheckpointPlatform.WINDOWS, PlayerCheckpointStore.classify(true, true, true), "Windows 優先");
        assertEquals(CheckpointPlatform.POSIX, PlayerCheckpointStore.classify(false, true, false));
        assertEquals(CheckpointPlatform.POSIX, PlayerCheckpointStore.classify(false, false, true));
        assertEquals(CheckpointPlatform.POSIX, PlayerCheckpointStore.classify(false, true, true));
        assertEquals(CheckpointPlatform.UNSUPPORTED, PlayerCheckpointStore.classify(false, false, false));
    }

    /** 測試 JVM 所在的平台（CI 與本機只有這三種）經同一個判斷點，一律是原生 checkpoint 平台。 */
    @Test @EnabledOnOs({OS.WINDOWS, OS.LINUX, OS.MAC}) void currentPlatformIsNative() {
        assertTrue(PlayerCheckpointStore.nativeCheckpointPlatform());
    }

    @Test void networkSharedAndHardlinklessFileSystemsAreRejected() {
        for (String type : List.of("nfs", "nfs4", "cifs", "smb3", "smbfs", "afpfs", "webdav", "afs", "ceph", "fuse.ceph-fuse", "fuse.glusterfs",
                "fuse.sshfs", "lustre", "gpfs", "beegfs", "9p", "drvfs", "vboxsf", "virtiofs", "vfat", "msdos", "exfat"))
            assertTrue(PosixPlayerCheckpointVerifier.rejectedFileSystem(type), type);
        assertTrue(PosixPlayerCheckpointVerifier.rejectedFileSystem("NFS4"), "不分大小寫");
        assertTrue(PosixPlayerCheckpointVerifier.rejectedFileSystem(null), "類型讀不到保守拒絕");
        assertTrue(PosixPlayerCheckpointVerifier.rejectedFileSystem(""), "類型讀不到保守拒絕");
    }

    @Test void localFileSystemsAreAllowed() {
        for (String type : List.of("ext4", "xfs", "btrfs", "zfs", "overlay", "tmpfs", "apfs", "hfs"))
            assertFalse(PosixPlayerCheckpointVerifier.rejectedFileSystem(type), type);
        // spec 第 9 節第 5 點：清單外的類型（例如舊核心以 exfat-fuse 掛載時的 fuseblk）不擋，列為已知限制。
        assertFalse(PosixPlayerCheckpointVerifier.rejectedFileSystem("fuseblk"));
    }

    @Test void sameDeviceRequiresEqualKnownDevices() {
        assertTrue(PosixPlayerCheckpointVerifier.sameDevice(2049L, 2049L));
        assertFalse(PosixPlayerCheckpointVerifier.sameDevice(2049L, 2050L));
        assertFalse(PosixPlayerCheckpointVerifier.sameDevice(null, null), "讀不到裝置不算相同");
        assertFalse(PosixPlayerCheckpointVerifier.sameDevice(2049L, null));
    }
}
