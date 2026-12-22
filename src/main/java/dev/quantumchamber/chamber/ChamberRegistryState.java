package dev.quantumchamber.chamber;

import dev.quantumchamber.persistence.CheckedNbtFile;
import dev.quantumchamber.persistence.FailureText;
import dev.quantumchamber.universe.DimensionRole;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Persistent M1 registry of origin chamber anchors.
 * <p>M10 spec 7.1（使用者第 16 節選項 A）：版本由內容決定。任何一筆紀錄是高階艙（tier 11）就寫 v3，而且只有 tier 11 的紀錄帶 {@code Tier}（int，值只能是 11）；
 * 否則寫 v2，位元組和 M10 之前相同。讀入接受 v1、v2、v3：v3 沒有 {@code Tier} 的紀錄是 7、{@code Tier} 不是 int 或不是 11 就拒讀、整份至少要有一筆 {@code Tier}；
 * v1、v2 出現 {@code Tier} 就拒讀。拒讀的登記檔進 loadError、拒絕覆寫，開服由 {@link #requireHealthy} 擋下。
 */
public final class ChamberRegistryState extends PersistentState {
    public static final String STATE_ID = "quantumchamber_chambers";
    public static final PersistentState.Type<ChamberRegistryState> TYPE = new PersistentState.Type<>(
            ChamberRegistryState::new,
            ChamberRegistryState::fromNbt,
            DataFixTypes.LEVEL);

    /** 沒有高階艙時寫的版本（M10 之前的現行版本）。 */
    private static final int SCHEMA_VERSION = 2;
    /** 至少一筆高階艙時寫的版本（M10 spec 7.1）。 */
    private static final int ADVANCED_SCHEMA_VERSION = 3;
    private static final String TIER = "Tier";
    private static final String FILE_NAME = STATE_ID + ".dat";
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");

    private final ChamberRegistry registry;
    private final String loadError;
    private final CheckedNbtFile.ReadPort io;
    /** 這一段寫入失敗期間已記過 ERROR 的原因；成功寫出時清空。 */
    private final Set<String> reportedSaveFailures = new HashSet<>();

    public ChamberRegistryState() {
        this(CheckedNbtFile::readFile);
    }

    /** 寫入時的讀回核對經過 {@code io}；正式是 {@link CheckedNbtFile#readFile}，pure JVM 測試注入寫入中途的失敗。 */
    ChamberRegistryState(CheckedNbtFile.ReadPort io) {
        this(null, io);
    }

    private ChamberRegistryState(String loadError, CheckedNbtFile.ReadPort io) {
        this.loadError = loadError;
        this.io = Objects.requireNonNull(io, "io");
        this.registry = new ChamberRegistry(this::markDirty);
    }

    public static ChamberRegistryState get(MinecraftServer server) {
        var manager = server.getOverworld().getPersistentStateManager();
        var loaded = manager.get(TYPE, STATE_ID);
        if (loaded != null) return loaded;
        // 原生 manager 會吞掉 IO／gzip／NBT 例外並回傳 null；只有確認不存在才可初建。
        var file = path(server);
        try {
            Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException absent) {
            return manager.getOrCreate(TYPE, STATE_ID);
        } catch (IOException | SecurityException unreadable) {
            throw new IllegalStateException("Chamber registry is unreadable; restore or repair " + STATE_ID
                    + " before starting the server: cannot determine file state", unreadable);
        }
        throw new IllegalStateException("Chamber registry is unreadable; restore or repair " + STATE_ID
                + " before starting the server: existing file could not be loaded: " + file);
    }

    public ChamberRegistry registry() {
        return registry;
    }

    public Optional<String> loadError() {
        return Optional.ofNullable(loadError);
    }

    public void requireHealthy() {
        if (loadError != null) {
            throw new IllegalStateException("Chamber registry is unreadable; restore or repair " + STATE_ID
                    + " before starting the server: " + loadError);
        }
    }

    /**
     * 登記檔的安全寫入（1.3.3 S3）：同目錄暫存檔、force、讀回核對、atomic move（{@link CheckedNbtFile#write}），寫入中途失敗時原檔完整。檔案內容和原版寫法相同
     * （{@code data} 與 {@code DataVersion}）。不 dirty 時不做事；失敗時保持 dirty、記 ERROR（同一段失敗期間同一種原因只記一次）並丟出。
     *
     * @throws IllegalStateException 這次沒有確認寫出
     */
    void checkedSave(Path target) {
        if (!isDirty()) return;
        try {
            var wrapped = new NbtCompound();
            wrapped.put("data", writeNbt(new NbtCompound()));
            NbtHelper.putDataVersion(wrapped);
            CheckedNbtFile.write(target, wrapped, io, written -> fromNbt(written.getCompound("data")).requireHealthy(), "chamber registry");
        } catch (IOException | RuntimeException failure) {
            if (reportedSaveFailures.add(FailureText.dedupeKey(failure))) {
                LOGGER.error("艙登記檔這次沒有確認寫出，保持未寫出的狀態，下一次存檔再寫（同一段失敗期間同一種原因只記一次）：path={}：{}",
                        target, FailureText.describe(failure), failure);
            }
            throw new IllegalStateException("艙登記檔沒有確認寫出，保持 dirty", failure);
        }
        setDirty(false);
        reportedSaveFailures.clear();
    }

    /** 立刻確認寫出（{@link #checkedSave}）：不 dirty 時不做事，失敗會丟出。原艙出發之前用，旅程紀錄因此不會指向磁碟上沒有的艙。 */
    public void flush(MinecraftServer server) {
        if (!server.isOnThread()) throw new IllegalStateException("艙登記檔必須在 server thread 寫出");
        if (get(server) != this) throw new IllegalStateException("艙登記檔不屬於這個 server");
        checkedSave(path(server));
    }

    /** 登記或移除之後盡力寫一次：失敗不丟出（{@link #checkedSave} 已記 ERROR），仍是 dirty，由之後的存檔或出發再寫。 */
    static void flushAfterChange(MinecraftServer server) {
        try {
            get(server).flush(server);
        } catch (RuntimeException failure) {
            LOGGER.debug("登記或移除之後的艙登記檔沒有寫出，之後再寫：{}", failure.toString());
        }
    }

    /**
     * 原生存檔（autosave、{@code /save-all}、停服）。失敗不丟進原版存檔鏈，否則其他資料與各世界會跟著存不成；{@link #checkedSave} 已記 ERROR 並保持 dirty，下一次存檔再寫。
     */
    @Override
    public void save(File file, RegistryWrapper.WrapperLookup registryLookup) {
        try {
            checkedSave(file.toPath());
        } catch (IllegalStateException alreadyReported) {
            // 見上：已記 ERROR、仍是 dirty。
        }
    }

    private static Path path(MinecraftServer server) {
        return server.getSavePath(WorldSavePath.ROOT).resolve("data").resolve(FILE_NAME);
    }

    public static ChamberRegistryState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        return fromNbt(nbt);
    }

    /** NBT codec entry point for tests and for the PersistentState deserializer. */
    public static ChamberRegistryState fromNbt(NbtCompound nbt) {
        if (!nbt.contains("SchemaVersion", NbtElement.INT_TYPE)) {
            return failed("Chamber registry SchemaVersion is missing or has the wrong NBT type");
        }
        int schemaVersion = nbt.getInt("SchemaVersion");
        if (schemaVersion != 1 && schemaVersion != SCHEMA_VERSION && schemaVersion != ADVANCED_SCHEMA_VERSION) {
            return failed("Unsupported chamber registry schema version: " + schemaVersion);
        }
        if (!nbt.contains("Records", NbtElement.LIST_TYPE)) {
            return failed("Chamber registry Records is missing or has the wrong NBT type");
        }
        NbtElement rawRecords = nbt.get("Records");
        if (!(rawRecords instanceof NbtList records)) {
            return failed("Chamber registry Records is not an NbtList");
        }

        ChamberRegistryState state = new ChamberRegistryState();
        try {
            if (!records.isEmpty() && records.getHeldType() != NbtElement.COMPOUND_TYPE) {
                throw new IllegalArgumentException("Records must contain compounds");
            }
            Set<UUID> chamberUuids = new HashSet<>();
            boolean advanced = false;
            for (int index = 0; index < records.size(); index++) {
                if (records.get(index).getType() != NbtElement.COMPOUND_TYPE) {
                    throw new IllegalArgumentException("Records entry " + index + " is not a compound");
                }
                ChamberRecord record = decodeRecord(records.getCompound(index), schemaVersion);
                if (!chamberUuids.add(record.chamberUuid())) {
                    throw new IllegalArgumentException("Records contains duplicate ChamberUuid " + record.chamberUuid());
                }
                if (record.instanceKind() != ChamberInstanceKind.ORIGIN) {
                    throw new IllegalArgumentException("M1 registry cannot load non-origin chamber records");
                }
                advanced |= record.tier() == ChamberTier.ADVANCED;
                state.registry.putLoaded(record);
            }
            // M10 spec 7.1：v3 只在有高階艙時寫，整份沒有任何 Tier 表示版本與內容不符。
            if (schemaVersion == ADVANCED_SCHEMA_VERSION && !advanced) {
                throw new IllegalArgumentException("Schema v3 must contain at least one record with Tier");
            }
            return state;
        } catch (RuntimeException exception) {
            return failed("Unable to decode chamber registry schema v" + schemaVersion + ": " + exception.getMessage());
        }
    }

    public NbtCompound writeNbt(NbtCompound nbt) {
        if (loadError != null) {
            throw new IllegalStateException("Refusing to overwrite unreadable chamber registry: " + loadError);
        }
        var all = registry.records().values();
        boolean advanced = all.stream().anyMatch(record -> record.tier() == ChamberTier.ADVANCED);
        nbt.putInt("SchemaVersion", advanced ? ADVANCED_SCHEMA_VERSION : SCHEMA_VERSION);
        NbtList records = new NbtList();
        for (ChamberRecord record : all) {
            records.add(encodeRecord(record));
        }
        nbt.put("Records", records);
        return nbt;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
        return writeNbt(nbt);
    }

    private static ChamberRegistryState failed(String error) {
        LOGGER.error(error);
        return new ChamberRegistryState(error, CheckedNbtFile::readFile);
    }

    private static NbtCompound encodeRecord(ChamberRecord record) {
        NbtCompound nbt = new NbtCompound();
        nbt.putUuid("ChamberUuid", record.chamberUuid());
        nbt.putString("OriginWorldKey", record.originWorldKey().toString());
        nbt.putString("OriginDimensionRole", record.originDimensionRole().name());
        nbt.putIntArray("AnchorPos", new int[] {
                record.anchorPos().getX(), record.anchorPos().getY(), record.anchorPos().getZ()});
        nbt.putString("Facing", record.facing().name());
        nbt.putString("InstanceKind", record.instanceKind().name());
        nbt.putBoolean("Enabled", record.enabled());
        nbt.putBoolean("Destroyed", record.destroyed());
        nbt.putString("PowerState", record.powerState().name());
        // M10 spec 7.1：只有高階艙帶 Tier（int 11）；tier 7 的紀錄和 M10 之前逐位元相同。
        if (record.tier() == ChamberTier.ADVANCED) nbt.putInt(TIER, ChamberTier.ADVANCED.size());
        return nbt;
    }

    private static ChamberRecord decodeRecord(NbtCompound nbt, int schemaVersion) {
        if (!nbt.containsUuid("ChamberUuid")) {
            throw new IllegalArgumentException("ChamberUuid is missing or has the wrong NBT type");
        }
        requireType(nbt, "OriginWorldKey", NbtElement.STRING_TYPE);
        Identifier worldKey = Identifier.tryParse(nbt.getString("OriginWorldKey"));
        if (worldKey == null) {
            throw new IllegalArgumentException("OriginWorldKey is invalid");
        }

        requireType(nbt, "OriginDimensionRole", NbtElement.STRING_TYPE);
        DimensionRole role = parseEnum(DimensionRole.class, nbt.getString("OriginDimensionRole"), "OriginDimensionRole");
        if (!isVanillaWorldForRole(worldKey, role)) {
            throw new IllegalArgumentException("OriginWorldKey must be the vanilla world identifier for OriginDimensionRole");
        }

        requireType(nbt, "AnchorPos", NbtElement.INT_ARRAY_TYPE);
        int[] coordinates = nbt.getIntArray("AnchorPos");
        if (coordinates.length != 3) {
            throw new IllegalArgumentException("AnchorPos must contain exactly three coordinates");
        }

        requireType(nbt, "Facing", NbtElement.STRING_TYPE);
        Direction facing = parseEnum(Direction.class, nbt.getString("Facing"), "Facing");
        if (!isHorizontal(facing)) {
            throw new IllegalArgumentException("Facing must be horizontal");
        }

        requireType(nbt, "InstanceKind", NbtElement.STRING_TYPE);
        ChamberInstanceKind instanceKind = parseEnum(
                ChamberInstanceKind.class, nbt.getString("InstanceKind"), "InstanceKind");

        boolean enabled = requiredBoolean(nbt, "Enabled");
        boolean destroyed = requiredBoolean(nbt, "Destroyed");
        ChamberPowerState powerState = ChamberPowerState.UNKNOWN;
        if (schemaVersion >= SCHEMA_VERSION) {
            requireType(nbt, "PowerState", NbtElement.STRING_TYPE);
            powerState = parseEnum(ChamberPowerState.class, nbt.getString("PowerState"), "PowerState");
        }
        ChamberTier tier = ChamberTier.STANDARD;
        if (nbt.contains(TIER)) {
            if (schemaVersion < ADVANCED_SCHEMA_VERSION) {
                throw new IllegalArgumentException("Tier is not allowed before schema v3");
            }
            requireType(nbt, TIER, NbtElement.INT_TYPE);
            if (nbt.getInt(TIER) != ChamberTier.ADVANCED.size()) {
                throw new IllegalArgumentException("Tier must be " + ChamberTier.ADVANCED.size());
            }
            tier = ChamberTier.ADVANCED;
        }
        return new ChamberRecord(
                nbt.getUuid("ChamberUuid"),
                worldKey,
                role,
                new BlockPos(coordinates[0], coordinates[1], coordinates[2]),
                facing,
                instanceKind,
                enabled,
                destroyed,
                powerState,
                tier);
    }

    private static void requireType(NbtCompound nbt, String key, byte type) {
        if (!nbt.contains(key, type)) {
            throw new IllegalArgumentException(key + " is missing or has the wrong NBT type");
        }
    }

    private static <T extends Enum<T>> T parseEnum(Class<T> type, String value, String key) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(key + " has an invalid enum value", exception);
        }
    }

    private static boolean requiredBoolean(NbtCompound nbt, String key) {
        requireType(nbt, key, NbtElement.BYTE_TYPE);
        byte value = nbt.getByte(key);
        if (value != 0 && value != 1) {
            throw new IllegalArgumentException(key + " must be encoded as boolean byte 0 or 1");
        }
        return value == 1;
    }

    private static boolean isHorizontal(Direction direction) {
        return direction == Direction.NORTH || direction == Direction.EAST
                || direction == Direction.SOUTH || direction == Direction.WEST;
    }

    private static boolean isVanillaWorldForRole(Identifier worldKey, DimensionRole role) {
        return switch (role) {
            case OVERWORLD -> World.OVERWORLD.getValue().equals(worldKey);
            case NETHER -> World.NETHER.getValue().equals(worldKey);
            case END -> World.END.getValue().equals(worldKey);
        };
    }
}
