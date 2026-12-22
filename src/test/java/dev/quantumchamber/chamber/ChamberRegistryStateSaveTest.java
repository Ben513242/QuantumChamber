package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.persistence.CheckedNbtFile;
import dev.quantumchamber.universe.DimensionRole;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.datafixer.Schemas;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.PersistentState;
import net.minecraft.world.PersistentStateManager;
import net.minecraft.world.World;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 1.3.3 S3：艙登記檔的安全寫入。防的風險：原版先截斷再寫，寫到一半失敗就是壞檔（開不了服）；失敗只記一行 log 就清掉 dirty，登記因此遺失，走廊裡的整隊永久凍結。
 * 寫到一半失敗以 {@link CheckedNbtFile.ReadPort} 注入（暫存檔讀回核對時丟出），換不進正式檔以「正式檔的位置是有內容的目錄」重現。
 */
class ChamberRegistryStateSaveTest {
    private static final ChamberFrame STANDARD = new ChamberFrame(new BlockPos(0, 70, 0), Direction.NORTH);
    private static final ChamberFrame ADVANCED = new ChamberFrame(new BlockPos(100, 70, -40), Direction.EAST);

    @TempDir Path data;
    private boolean readFails;

    @BeforeAll
    static void version() { SharedConstants.createGameVersion(); }

    @Test
    void writesTheSameContentAsTheVanillaSaveAndLeavesNoTemporaryFile() throws IOException {
        ChamberRegistryState state = populated();
        Path vanilla = data.resolve("vanilla.dat");
        new VanillaSave(state).save(vanilla.toFile(), null);

        state.save(file().toFile(), null);

        assertEquals(read(vanilla), read(file()), "內容和原版寫法相同（data、DataVersion、schema 照舊）");
        assertFalse(state.isDirty());
        assertEquals(List.of("quantumchamber_chambers.dat", "vanilla.dat"), names());
    }

    @Test
    void bothTheVanillaFileAndTheNewFileLoadThroughTheVanillaManager() {
        ChamberRegistryState state = populated();
        new VanillaSave(state).save(file().toFile(), null);
        assertEquals(state.registry().records(), load().registry().records(), "1.3.2 以前寫出的檔照常讀入");

        state.registry().registerOrigin(World.NETHER.getValue(), DimensionRole.NETHER, STANDARD);
        state.save(file().toFile(), null);
        assertEquals(state.registry().records(), load().registry().records(), "新寫法的檔照常讀入");
    }

    @Test
    void failedNativeSaveKeepsThePreviousFileAndRetriesUntilItSucceeds() throws IOException {
        ChamberRegistryState state = populated();
        state.save(file().toFile(), null);
        byte[] previous = Files.readAllBytes(file());
        UUID added = state.registry().registerOrigin(World.NETHER.getValue(), DimensionRole.NETHER, STANDARD).chamberUuid();
        try (var logs = new Errors()) {
            readFails = true;
            for (int attempt = 0; attempt < 3; attempt++) {
                assertDoesNotThrow(() -> state.save(file().toFile(), null), "原生存檔失敗不得丟進原版存檔鏈");
                assertTrue(state.isDirty(), "失敗後保持 dirty");
                assertArrayEquals(previous, Files.readAllBytes(file()), "寫入中途失敗時原檔完整");
            }
            assertEquals(List.of("quantumchamber_chambers.dat"), names(), "失敗後不留暫存檔");
            assertEquals(1, logs.events.size(), "同一段失敗期間只記一則 ERROR");
            assertNotNull(logs.events.getFirst().getThrown(), "ERROR 附原因");

            readFails = false;
            state.save(file().toFile(), null);
            assertFalse(state.isDirty());
            assertTrue(load().registry().records().containsKey(added), "恢復之後寫得進去");

            state.registry().setPowerState(added, ChamberPowerState.OFF);
            readFails = true;
            state.save(file().toFile(), null);
            assertEquals(2, logs.events.size(), "成功寫出之後再失敗，再記一則");
        }
    }

    @Test
    void checkedSaveThrowsKeepsDirtyAndSucceedsAfterTheFaultIsGone() throws IOException {
        ChamberRegistryState state = populated();
        Files.createDirectories(file().resolve("occupied"));

        assertThrows(IllegalStateException.class, () -> state.checkedSave(file()), "checked 寫入失敗要丟出");
        assertTrue(state.isDirty());

        Files.delete(file().resolve("occupied"));
        Files.delete(file());
        state.checkedSave(file());
        assertFalse(state.isDirty());
        assertEquals(state.registry().records(), load().registry().records());
    }

    @Test
    void cleanStateTouchesNothing() throws IOException {
        ChamberRegistryState state = new ChamberRegistryState(this::readBack);
        readFails = true;

        state.checkedSave(file());
        state.save(file().toFile(), null);

        assertEquals(List.of(), names(), "不 dirty 時不做事");
    }

    @Test
    void unreadableRegistryIsNeverOverwritten() throws IOException {
        NbtCompound unknown = new NbtCompound();
        unknown.putInt("SchemaVersion", 99);
        ChamberRegistryState state = ChamberRegistryState.fromNbt(unknown);
        Files.writeString(file(), "損壞的原件");
        state.markDirty();

        assertDoesNotThrow(() -> state.save(file().toFile(), null));
        assertThrows(IllegalStateException.class, () -> state.checkedSave(file()));

        assertEquals("損壞的原件", Files.readString(file()), "讀不到的登記檔不得被覆寫");
    }

    private ChamberRegistryState populated() {
        ChamberRegistryState state = new ChamberRegistryState(this::readBack);
        UUID standard = state.registry().registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, STANDARD).chamberUuid();
        state.registry().registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, ADVANCED, ChamberTier.ADVANCED);
        state.registry().setPowerState(standard, ChamberPowerState.POWERED);
        return state;
    }

    /** 寫入時讀回核對用的 port；{@link #readFails} 時丟出。 */
    private byte[] readBack(Path path) throws IOException {
        if (readFails) throw new IOException("注入：寫入中途失敗");
        return CheckedNbtFile.readFile(path);
    }

    private static NbtCompound read(Path path) throws IOException { return NbtIo.readCompressed(path, NbtSizeTracker.ofUnlimitedBytes()); }

    private Path file() { return data.resolve(ChamberRegistryState.STATE_ID + ".dat"); }

    private ChamberRegistryState load() {
        return new PersistentStateManager(data.toFile(), Schemas.getFixer(), null).get(ChamberRegistryState.TYPE, ChamberRegistryState.STATE_ID);
    }

    private List<String> names() throws IOException {
        try (var files = Files.list(data)) { return files.map(path -> path.getFileName().toString()).sorted().toList(); }
    }

    /** 原版 {@code PersistentState.save} 的寫法（1.3.2 以前的登記檔就是這樣寫出的）。 */
    private static final class VanillaSave extends PersistentState {
        private final ChamberRegistryState state;
        VanillaSave(ChamberRegistryState state) { this.state = state; markDirty(); }
        @Override public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup lookup) { return state.writeNbt(nbt); }
    }

    /** 收 {@code quantumchamber} 的 ERROR。 */
    private static final class Errors extends AbstractAppender implements AutoCloseable {
        final List<LogEvent> events = new ArrayList<>();
        private final LoggerContext context = ((org.apache.logging.log4j.core.Logger) LogManager.getLogger("quantumchamber")).getContext();
        Errors() {
            super("s3-errors-" + UUID.randomUUID(), null, null, true, Property.EMPTY_ARRAY);
            start();
            context.getConfiguration().getRootLogger().addAppender(this, null, null);
            context.updateLoggers();
        }
        @Override public void append(LogEvent event) {
            if ("quantumchamber".equals(event.getLoggerName()) && event.getLevel() == Level.ERROR) events.add(event.toImmutable());
        }
        @Override public void close() {
            context.getConfiguration().getRootLogger().removeAppender(getName());
            context.updateLoggers();
            stop();
        }
    }
}
