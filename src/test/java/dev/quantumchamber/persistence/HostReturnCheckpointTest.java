package dev.quantumchamber.persistence;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 1.3.3 S14：移除旅程紀錄之前要不要先存檔，以及 {@code level.dat} 有沒有真的寫進主機目前的資料（原版寫失敗只記 log）。 */
class HostReturnCheckpointTest {
    @TempDir Path directory;
    private final UUID host=new UUID(0,1),guest=new UUID(0,2);

    @Test void onlyAnIntegratedServerWithTheHostTravellingNeedsTheSave() {
        assertTrue(HostReturnCheckpoint.required(false,List.of(guest,host),host::equals),"單人或區網，主機在這趟旅程裡");
        assertFalse(HostReturnCheckpoint.required(false,List.of(guest),host::equals),"區網訪客自己的旅程不受影響");
        assertFalse(HostReturnCheckpoint.required(true,List.of(guest,host),host::equals),"專用伺服器一律不變");
    }

    @Test void staleOrMissingLevelDatIsAFailure() throws Exception {
        var levelDat=directory.resolve("level.dat");
        assertThrows(IOException.class,() -> HostReturnCheckpoint.verify(levelDat,player("minecraft:overworld")),"沒有檔案");
        var data=new NbtCompound(); data.put("Player",player("quantumchamber:superposition"));
        var root=new NbtCompound(); root.put("Data",data);
        NbtIo.writeCompressed(root,levelDat);
        assertThrows(IOException.class,() -> HostReturnCheckpoint.verify(levelDat,player("minecraft:overworld")),"還是人在走廊的舊資料");
        assertThrows(IOException.class,() -> HostReturnCheckpoint.verify(levelDat,null),"伺服器沒有主機資料可比");
        data.put("Player",player("minecraft:overworld"));
        NbtIo.writeCompressed(root,levelDat);
        assertDoesNotThrow(() -> HostReturnCheckpoint.verify(levelDat,player("minecraft:overworld")));
    }

    private static NbtCompound player(String dimension) {
        var nbt=new NbtCompound(); nbt.putString("Dimension",dimension); nbt.putInt("XpLevel",7); return nbt;
    }
}
