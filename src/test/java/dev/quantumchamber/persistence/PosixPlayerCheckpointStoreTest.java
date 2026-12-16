package dev.quantumchamber.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** Linux spec 5.2：Linux／macOS 經 {@link PlayerCheckpointStore} 的平台判斷點走 POSIX verifier，預檢與 checkpoint 都通過。 */
@EnabledOnOs({OS.LINUX, OS.MAC})
class PosixPlayerCheckpointStoreTest {
    @TempDir Path directory;

    @Test void startCapabilityPrecheckPassesWithoutCreatingFiles() throws Exception {
        assertTrue(PlayerCheckpointStore.nativeCheckpointPlatform(), "Linux／macOS 是原生 checkpoint 平台");
        Path playerdata = Files.createDirectory(directory.resolve("playerdata"));
        assertEquals(Optional.empty(), PlayerCheckpointStore.unsupportedReason(playerdata));
        try (var listing = Files.list(playerdata)) { assertEquals(0, listing.count(), "預檢不得建立玩家檔"); }
        Path absent = directory.resolve("absent-playerdata");
        var reason = PlayerCheckpointStore.unsupportedReason(absent);
        assertTrue(reason.isPresent(), "playerdata 不存在必須拒絕");
        assertTrue(Files.notExists(absent), "預檢不得建立 playerdata");
    }

    @Test void checkpointVerifiesFullNbtOfTheOfficialFile() throws Exception {
        Path playerdata = Files.createDirectory(directory.resolve("playerdata"));
        var expected = snapshot(); Path target = playerdata.resolve("player.dat");
        NbtIo.writeCompressed(expected, target);
        PlayerCheckpointStore.verifyAndForce(target, expected);
        var changed = expected.copy(); changed.getCompound("othermod:data").putInt("Energy", 42);
        assertThrows(IOException.class, () -> PlayerCheckpointStore.verifyAndForce(target, changed));
        assertEquals(expected, NbtIo.readCompressed(target, NbtSizeTracker.ofUnlimitedBytes()), "checkpoint 不改寫玩家檔");
    }

    private static NbtCompound snapshot() {
        var nbt = new NbtCompound(); nbt.putInt("DataVersion", 3953); nbt.putInt("foodLevel", 20);
        var extra = new NbtCompound(); extra.putInt("Energy", 41); nbt.put("othermod:data", extra); return nbt;
    }
}
