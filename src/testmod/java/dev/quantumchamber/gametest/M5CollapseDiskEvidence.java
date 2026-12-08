package dev.quantumchamber.gametest;

import dev.quantumchamber.candidate.UniverseDiscoveryRecord;
import dev.quantumchamber.candidate.UniverseDiscoveryState;
import dev.quantumchamber.collapse.CollapseLedgerTestAccess;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.UniverseAllocationLedger;
import dev.quantumchamber.persistence.SessionJournalStore;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseRecord;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

/**
 * 僅 testmod（M5 F6-1）：跨 JVM 的塌縮 probe 讀磁碟上的 M5 權威（{@code world/data} 的正式檔），不經 production 的記憶體狀態。只讀，不寫任何檔。
 * 每一份都以 production 的嚴格 decode 讀：allocation 與 projection ledger 經 {@link CollapseLedgerTestAccess}（F6-2a：package-private 的 {@code fromNbt}，exact keys、
 * {@code SchemaVersion}、筆數上限；格式不符時丟出，不會讀成空的 ledger），catalog 經 {@link UniverseRegistryState#fromNbt}，journal 經
 * {@link SessionJournalStore#read}＋{@link SessionRecoveryState#fromNbt}，discovery 經 {@link UniverseDiscoveryState#load}。檔案不存在時回空的結果（還沒有寫過）。
 * 投影的方塊以 raw MCA 讀（{@link #block}）。F6-2e-2 起另有 journal 的 envelope 的寫出（{@link #writeJournal}：fixture 與 evidence 的 NBT）與 journal 的讀回斷言
 * （{@link #expectJournalOnDisk}，F6-2e-3 起不限 schema 3）；其餘只讀。
 */
final class M5CollapseDiskEvidence {
    static final String JOURNAL = SessionRecoveryState.STATE_ID + ".dat";
    static final String CATALOG = UniverseRegistryState.STATE_ID + ".dat";
    /** halt receipt 摘要的五個權威檔（依這個順序）。 */
    static final List<String> FILES = List.of(JOURNAL, UniverseAllocationLedger.FILE_NAME, CATALOG, UniverseDiscoveryState.FILE_NAME, ProjectionLedger.FILE_NAME);

    private M5CollapseDiskEvidence() {}

    /** allocation ledger 的一筆（AllocationToken 以十六進位表示）。 */
    record Allocation(String token, UUID universeId) {}

    /** projection ledger 的一筆。 */
    record Projection(UUID chamber, UUID universeId, String status) {}

    /** 磁碟上的 allocation ledger（嚴格 decode；檔案不存在時是空的）。 */
    static List<Allocation> allocations(Path data) throws IOException {
        var file = data.resolve(UniverseAllocationLedger.FILE_NAME);
        if (!Files.exists(file)) return List.of();
        return CollapseLedgerTestAccess.allocations(NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes())).stream()
                .map(entry -> new Allocation(HexFormat.of().formatHex(entry.allocationToken().bytes()), entry.universeId().value())).toList();
    }

    /** 磁碟上的 projection ledger（嚴格 decode；檔案不存在時是空的）。 */
    static List<Projection> projections(Path data) throws IOException {
        var file = data.resolve(ProjectionLedger.FILE_NAME);
        if (!Files.exists(file)) return List.of();
        return CollapseLedgerTestAccess.projections(NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes())).stream()
                .map(entry -> new Projection(entry.chamberUuid(), entry.universeId().value(), entry.status().name())).toList();
    }

    static Map<UniverseId, UniverseRecord> catalog(Path data) throws IOException {
        var file = data.resolve(CATALOG);
        if (!Files.exists(file)) return Map.of();
        var state = UniverseRegistryState.fromNbt(NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes()).getCompound("data"));
        state.requireHealthy();
        return state.records();
    }

    static List<UniverseDiscoveryRecord> discovery(Path saveRoot) throws IOException {
        if (!Files.exists(saveRoot.resolve("data").resolve(UniverseDiscoveryState.FILE_NAME))) return List.of();
        return UniverseDiscoveryState.load(saveRoot).records();
    }

    /**
     * 磁碟上的 journal（{@link #journal}）：envelope 的 {@code SchemaVersion}、檔案的 {@code DataVersion}（沒有時是 -1；F6-2e-3，F6-2e-2 quality Minor 6：原本呼叫端要再讀一次檔）與
     * flushed 的 record（以 session 為鍵）。
     */
    record JournalOnDisk(int schema, int dataVersion, Map<UUID, SessionRecoveryRecord> records) {}

    /** 同一份 compressed bytes；正式 raw walker 與 schema5 16 MiB reader。 */
    record JournalSnapshot(byte[] bytes, NbtCompound wrapped, SessionRecoveryState decoded) {}

    static JournalSnapshot snapshot(net.minecraft.server.MinecraftServer server, Path file, boolean receipt) throws IOException {
        for (var cursor = file.toAbsolutePath().normalize(); cursor != null; cursor = cursor.getParent()) {
            if (Files.isSymbolicLink(cursor) || Files.readAttributes(cursor, java.nio.file.attribute.BasicFileAttributes.class,
                    java.nio.file.LinkOption.NOFOLLOW_LINKS).isOther()) throw new IOException("M5_DISK_PATH：不可經過 reparse：" + cursor);
        }
        if (!Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) throw new IOException("M5_DISK_FILE：必須一般檔案");
        byte[] bytes;
        try (var input = Files.newInputStream(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) { bytes = input.readAllBytes(); }
        try {
            var walkerType = Class.forName(SessionJournalStore.class.getName() + "$RawWalker");
            var constructor = walkerType.getDeclaredConstructor(byte[].class, boolean.class); constructor.setAccessible(true);
            var scan = walkerType.getDeclaredMethod("scan"); scan.setAccessible(true);
            int schema = (int) scan.invoke(constructor.newInstance(bytes, false));
            NbtCompound wrapped;
            if (receipt && schema < 5) {
                // 舊旁證不含 DataVersion；正式 schema5 絕不走此相容路徑。
                wrapped = NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtSizeTracker.of(16L * 1024 * 1024));
            } else {
                var type = Class.forName(SessionJournalStore.class.getName() + "$Snapshot");
                var create = type.getDeclaredConstructor(byte[].class); create.setAccessible(true);
                var decode = type.getDeclaredMethod("decode"); decode.setAccessible(true);
                wrapped = (NbtCompound) decode.invoke(create.newInstance((Object) bytes));
            }
            return new JournalSnapshot(bytes, wrapped, decode(server, wrapped.getCompound("data")));
        } catch (ReflectiveOperationException failure) {
            throw new IOException("M5_DISK_RAW：正式 snapshot 讀取失敗", failure instanceof java.lang.reflect.InvocationTargetException invoked ? invoked.getCause() : failure);
        }
    }

    static SessionRecoveryState decode(net.minecraft.server.MinecraftServer server, NbtCompound nbt) throws IOException {
        if (!nbt.contains("SchemaVersion", NbtElement.INT_TYPE)) throw new IOException("M5_DISK_SCHEMA：缺版本");
        int schema = nbt.getInt("SchemaVersion");
        if (schema < 1 || schema > 5) throw new IOException("M5_DISK_SCHEMA：未知版本");
        SessionRecoveryState decoded;
        if (schema < 5) decoded = SessionRecoveryState.fromNbt(nbt);
        else {
            if (server == null) throw new IOException("M5_DISK_SERVER_REQUIRED：schema5 必須明確 server");
            if (!server.isOnThread()) throw new IOException("M5_DISK_OWNER：必須 server thread");
            var installed = SessionRecoveryState.get(server); installed.requireHealthy();
            try {
                var owner = SessionRecoveryState.class.getDeclaredField("owner"); owner.setAccessible(true);
                if (owner.get(installed) != server) throw new IOException("M5_DISK_OWNER：非 exact owner");
                var field = SessionRecoveryState.class.getDeclaredField("intentValidator"); field.setAccessible(true);
                var validator = field.get(installed);
                if (validator == null || !field.getType().isInstance(validator)
                        || !field.getType().getName().equals(SessionRecoveryState.class.getName() + "$M6IntentValidator"))
                    throw new IOException("M5_DISK_VALIDATOR：缺正式 validator");
                var reader = SessionRecoveryState.class.getDeclaredMethod("fromNbt", NbtCompound.class, field.getType()); reader.setAccessible(true);
                decoded = (SessionRecoveryState) reader.invoke(null, nbt, validator);
                if (decoded == installed) throw new IOException("M5_DISK_DECODE：不可回 installed state");
            } catch (ReflectiveOperationException failure) { throw new IOException("M5_DISK_DECODE：bound decode 失敗", failure); }
        }
        try { decoded.requireHealthy(); }
        catch (IllegalStateException failure) { throw new IOException("M5_DISK_HEALTHY：strict 解碼拒絕", failure); }
        return decoded;
    }

    /** 只從已解碼正式 snapshot 的原 NBT 取 exact sid；不重序列化 record。 */
    static NbtCompound singleReceipt(M5CollapseRun run, JournalSnapshot source, UUID sid, SessionRecoveryRecord measured) throws IOException {
        var original = source.wrapped();
        var rows = original.getCompound("data").getList("Records", NbtElement.COMPOUND_TYPE);
        var matches = new java.util.ArrayList<NbtCompound>();
        for (var row : rows) {
            var compound = (NbtCompound) row;
            if (compound.containsUuid("SessionUuid") && sid.equals(compound.getUuid("SessionUuid"))) matches.add(compound);
        }
        run.expect("receiptSourceTargetUnique", matches.size() == 1, () -> "正式 NBT 目標 sid 不是恰一次：" + sid);
        var target = matches.getFirst();
        var wrapped = original.copy();
        var single = new net.minecraft.nbt.NbtList(); single.add(target.copy());
        wrapped.getCompound("data").put("Records", single);
        var restored = wrapped.copy(); restored.getCompound("data").put("Records", rows.copy());
        run.expect("receiptEnvelopeExact", original.equals(restored) && target.equals(single.getCompound(0)), () -> "旁證變更了 Records 以外內容或目標 NBT");
        var decoded = decode(run.server(), wrapped.getCompound("data")).flushedRecords();
        run.expect("receiptSingleTargetExact", decoded.size() == 1 && measured.equals(decoded.get(sid))
                && source.decoded().flushedRecords().get(sid).equals(decoded.get(sid)), () -> "旁證不是唯一 exact target");
        return wrapped;
    }

    static Optional<JournalOnDisk> journal(Path data) throws IOException { return journal(null, data); }

    static Optional<JournalOnDisk> journal(net.minecraft.server.MinecraftServer server, Path data) throws IOException {
        var file = data.resolve(JOURNAL);
        if (!Files.exists(file)) return Optional.empty();
        if (server != null && !data.toAbsolutePath().normalize().equals(server.getSavePath(net.minecraft.util.WorldSavePath.ROOT).toAbsolutePath().normalize().resolve("data")))
            throw new IOException("M5_DISK_SAVE_ROOT：非 exact server save root");
        var snapshot = snapshot(server, file, false);
        var root = snapshot.wrapped();
        return Optional.of(new JournalOnDisk(root.getCompound("data").getInt("SchemaVersion"), NbtHelper.getDataVersion(root, -1), snapshot.decoded().flushedRecords()));
    }

    static Optional<SessionRecoveryRecord> journalRecord(net.minecraft.server.MinecraftServer server, Path data, UUID session) throws IOException {
        return journal(server, data).map(journal -> journal.records().get(session));
    }

    /**
     * F6-2e-2（F6-2e-1 quality Minor 2）：{@code name}：磁碟上的 journal（{@link #journal}）的 {@code SchemaVersion} 是 {@code schema}，flushed 的 record 恰為 {@code expected}；回傳讀到的
     * journal（呼叫端要 DataVersion 時不必再讀一次檔）。proof 記 {@code <name>Schema}。由 {@code M5CollapseUnsupportedChain} 搬來，{@code data} 改由呼叫端給（開服之前讀
     * {@link M5CollapseRun#worldData}）。F6-2e-1 的版本另要求 {@code !m5Evidence}，但 production 的 {@code fromNbt} 只在讀到 schema 4 時設它（spec §5），{@code SchemaVersion}＝3 時恆為
     * false，沒有證明力，拿掉（F6-2e-1 spec review 的 nit）。F6-2e-3（F6-2e-2 quality Minor 6）：由 {@code expectSchemaThreeOnDisk} 一般化，schema 由呼叫端給（M4 時期的 envelope 是 3；
     * {@code M5CollapseInitChain} 原本手寫 schema 4 的版本）。
     * <p>F6-3 Step 0（F6-2e-3 quality Minor 4）：失敗訊息另列兩邊不相等的 session 的完整 record（{@link #unequal}；改成整份比對之後，state 以外的欄位不一致時原本的訊息無從診斷）。
     * <p>F6-3 Step 0（F6-2e-3 quality nit「proof 鍵 {@code …SchemaFourSchema} 重複」）：proof 鍵<b>保留</b> {@code <name>Schema}。鍵一律由斷言名稱機械地推出（12 個呼叫端都是），由 receipt
     * 找對應的斷言不需要另一張表；只有名稱本身含 Schema 的（{@code setupJournalSchemaFour}、{@code schemaFourAtTheFirstCheckedWrite}、{@code schemaThree…}）字面重複，為它們改成另一種
     * 推導只會讓規則不一致；斷言的名稱跨 run 比對，不為鍵改名；沒有程式讀這些鍵。
     */
    static Optional<JournalOnDisk> expectJournalOnDisk(M5CollapseRun run, Path data, String name, int schema, Map<UUID, SessionRecoveryRecord> expected) throws Exception {
        var journal = journal(run.server(), data);
        int actual = journal.map(JournalOnDisk::schema).orElse(-1);
        var records = journal.map(JournalOnDisk::records).orElse(Map.of());
        run.expect(name, actual == schema && records.equals(expected),
                () -> "磁碟上的 journal：SchemaVersion=" + actual + " " + states(records) + "（預期 SchemaVersion=" + schema + " " + states(expected) + "）；不相等的 session："
                        + unequal(records, expected));
        run.recordProof(name + "Schema", actual);
        return journal;
    }

    /** 失敗訊息用：每個 session 的狀態。 */
    private static Map<UUID, String> states(Map<UUID, SessionRecoveryRecord> records) {
        var result = new LinkedHashMap<UUID, String>();
        records.forEach((session, record) -> result.put(session, record.state().name()));
        return result;
    }

    /**
     * 失敗訊息用（F6-3 Step 0，F6-2e-3 quality Minor 4）：兩邊不相等的 session（磁碟上的在前、再補只在預期裡的），各印出兩邊完整的 record（沒有時是 ABSENT）；都相等時是「無」
     * （那時不相等的是 SchemaVersion）。
     */
    private static String unequal(Map<UUID, SessionRecoveryRecord> actual, Map<UUID, SessionRecoveryRecord> expected) {
        var sessions = new LinkedHashSet<>(actual.keySet());
        sessions.addAll(expected.keySet());
        var result = new StringJoiner(" | ");
        for (var session : sessions) {
            var onDisk = actual.get(session);
            var wanted = expected.get(session);
            if (Objects.equals(onDisk, wanted)) continue;
            result.add(session + "：磁碟=" + (onDisk == null ? "ABSENT" : onDisk) + " 預期=" + (wanted == null ? "ABSENT" : wanted));
        }
        return result.length() == 0 ? "無" : result.toString();
    }

    /**
     * F6-2e-2（F6-2e-1 quality Minor 2）：以正式的寫出把 {@code records} 寫成一份 journal 的 envelope（全新的 {@link SessionRecoveryState}，依序 put；{@code writtenSchema} 由 production
     * 決定：沒有 M5 證據、有 candidate-aware 的 record 時是 3）到 {@code file}，回傳寫出的 NBT（{@code data} 之下是 {@code writeNbt} 的結果）。{@code records} 可以是空的（那時 production
     * 寫 2，spec §5）。不加 DataVersion：evidence 的 receipt／batch NBT（原本 {@code M5CollapseFixture.recordReceipt}、{@code M5CollapseUnsupportedChain.writeBatch} 各寫一份）。
     */
    static NbtCompound writeJournal(Path file, Collection<SessionRecoveryRecord> records) throws IOException {
        return write(file, records, OptionalInt.empty());
    }

    /** 同 {@link #writeJournal(Path, Collection)}，另加 {@code DataVersion}＝{@code dataVersion}（正式檔 {@code data/}{@link #JOURNAL}，比照 legacy runner 的 {@code reloadEmptySchemaThree}）。 */
    static NbtCompound writeJournal(Path file, Collection<SessionRecoveryRecord> records, int dataVersion) throws IOException {
        return write(file, records, OptionalInt.of(dataVersion));
    }

    /** 兩個 {@code writeJournal} 共用的寫出（F6-2e-3，F6-2e-2 quality Minor 6：原本兩個多載各寫一份）：envelope、有 {@code dataVersion} 時加上它，寫到 {@code file}。 */
    private static NbtCompound write(Path file, Collection<SessionRecoveryRecord> records, OptionalInt dataVersion) throws IOException {
        var state = new SessionRecoveryState();
        records.forEach(state::put);
        var wrapped = new NbtCompound();
        wrapped.put("data", state.writeNbt(new NbtCompound()));
        if (dataVersion.isPresent()) NbtHelper.putDataVersion(wrapped, dataVersion.getAsInt());
        NbtIo.writeCompressed(wrapped, file);
        return wrapped;
    }

    static int journalSchema(Path data) throws IOException {
        var file = data.resolve(JOURNAL);
        return Files.exists(file) ? SessionJournalStore.read(file).getCompound("data").getInt("SchemaVersion") : -1;
    }

    /** {@link #block} 的結果在磁碟上沒有這一格（region 檔、chunk 或 section 不存在）時的值。 */
    static final String ABSENT = "ABSENT";

    /** raw MCA 讀到的一格：palette 的 {@code Name} 與 {@code Properties}（SNBT），以及那一格的 block entity id；沒有 block entity 時為 {@link #ABSENT}。 */
    record DiskBlock(String name, String properties, String blockEntity) {
        static final DiskBlock MISSING = new DiskBlock(ABSENT, ABSENT, ABSENT);
    }

    /**
     * 以 raw MCA 讀 {@code dimension}（世界的存檔目錄，例如 {@code DimensionType.getSaveDirectory} 的結果）裡 {@code pos} 這一格，不經 world、chunk 或 IO worker 的
     * 記憶體快取（比照 {@code M4RecoveryDiskEvidence}）。region 檔、chunk 或 section 不存在時回 {@link DiskBlock#MISSING}；檔案損壞或格式不支援時丟出。
     */
    static DiskBlock block(Path dimension, BlockPos pos) throws IOException {
        var chunk = chunk(dimension.resolve("region"), new ChunkPos(pos));
        if (chunk.isEmpty()) return DiskBlock.MISSING;
        var nbt = chunk.get();
        String blockEntity = ABSENT;
        for (var raw : nbt.getList("block_entities", NbtElement.COMPOUND_TYPE)) {
            var entity = (NbtCompound) raw;
            if (entity.getInt("x") == pos.getX() && entity.getInt("y") == pos.getY() && entity.getInt("z") == pos.getZ()) blockEntity = entity.getString("id");
        }
        for (var raw : nbt.getList("sections", NbtElement.COMPOUND_TYPE)) {
            var section = (NbtCompound) raw;
            if (section.getByte("Y") != (pos.getY() >> 4)) continue;
            if (!section.contains("block_states", NbtElement.COMPOUND_TYPE)) return new DiskBlock(ABSENT, ABSENT, blockEntity);
            var states = section.getCompound("block_states");
            var palette = states.getList("palette", NbtElement.COMPOUND_TYPE);
            if (palette.isEmpty()) throw new IOException("磁碟 section 沒有 block palette：" + pos.toShortString());
            int index = 0;
            if (palette.size() > 1) {
                int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(palette.size() - 1)), perLong = 64 / bits;
                int cell = ((pos.getY() & 15) << 8) | ((pos.getZ() & 15) << 4) | (pos.getX() & 15);
                var packed = states.getLongArray("data");
                if (cell / perLong >= packed.length) throw new IOException("磁碟 block data 長度不足：" + pos.toShortString());
                index = (int) ((packed[cell / perLong] >>> ((cell % perLong) * bits)) & ((1L << bits) - 1));
            }
            if (index >= palette.size()) throw new IOException("磁碟 palette index 超出範圍：" + pos.toShortString());
            var state = palette.getCompound(index);
            return new DiskBlock(state.getString("Name"), state.contains("Properties") ? state.getCompound("Properties").toString() : "{}", blockEntity);
        }
        return new DiskBlock(ABSENT, ABSENT, blockEntity);
    }

    /**
     * 以 raw MCA 讀 {@code dimension} 裡 {@code pos} 這一格的 block entity 的字串欄位 {@code key}（例如 Controller 的 {@code InstanceKind}）。region 檔、chunk 或
     * block entity 不存在時回 {@link #ABSENT}。
     */
    static String blockEntityString(Path dimension, BlockPos pos, String key) throws IOException {
        var chunk = chunk(dimension.resolve("region"), new ChunkPos(pos));
        if (chunk.isEmpty()) return ABSENT;
        for (var raw : chunk.get().getList("block_entities", NbtElement.COMPOUND_TYPE)) {
            var entity = (NbtCompound) raw;
            if (entity.getInt("x") == pos.getX() && entity.getInt("y") == pos.getY() && entity.getInt("z") == pos.getZ()) {
                return entity.contains(key, NbtElement.STRING_TYPE) ? entity.getString(key) : ABSENT;
            }
        }
        return ABSENT;
    }

    /**
     * M7 T7-1（T7 設計稿第 6 節 M11b、採用決定 N-4；只新增、不改既有方法）：以 raw MCA 讀 {@code dimension} 裡 {@code pos} 這一格的 block entity 的布林欄位 {@code key}
     * （例如 Controller 的 {@code RearmRequiresPlayerClose}，NBT byte），回 {@code "true"}／{@code "false"}；region 檔、chunk、block entity 或欄位不存在時回 {@link #ABSENT}。
     */
    static String blockEntityBoolean(Path dimension, BlockPos pos, String key) throws IOException {
        var chunk = chunk(dimension.resolve("region"), new ChunkPos(pos));
        if (chunk.isEmpty()) return ABSENT;
        for (var raw : chunk.get().getList("block_entities", NbtElement.COMPOUND_TYPE)) {
            var entity = (NbtCompound) raw;
            if (entity.getInt("x") == pos.getX() && entity.getInt("y") == pos.getY() && entity.getInt("z") == pos.getZ()) {
                return entity.contains(key, NbtElement.BYTE_TYPE) ? String.valueOf(entity.getBoolean(key)) : ABSENT;
            }
        }
        return ABSENT;
    }

    /** 磁碟上這位玩家的 playerdata（{@code playerdata/<uuid>.dat}）記的世界（{@code Dimension}）；檔案不存在時回 {@link #ABSENT}。 */
    static String playerDimension(Path saveRoot, UUID player) throws IOException {
        var file = saveRoot.resolve("playerdata").resolve(player + ".dat");
        if (!Files.exists(file)) return ABSENT;
        return NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes()).getString("Dimension");
    }

    /** 磁碟上一位玩家的 playerdata（M8 T12A）：生命值（{@code Health}）、背包各物品 id 的數量加總（{@code Inventory}），與檔案的修改時間（毫秒）。 */
    record PlayerSave(float health, Map<String, Integer> items, long modifiedMillis) { }

    /** 同 {@link #playerDimension} 的檔案（比照它的讀法），讀生命值、物品與修改時間；檔案不存在時回 null。修改時間在讀內容之前取。 */
    static PlayerSave playerSave(Path saveRoot, UUID player) throws IOException {
        var file = saveRoot.resolve("playerdata").resolve(player + ".dat");
        if (!Files.exists(file)) return null;
        long modified = Files.getLastModifiedTime(file).toMillis();
        var nbt = NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes());
        var items = new LinkedHashMap<String, Integer>();
        for (var element : nbt.getList("Inventory", NbtElement.COMPOUND_TYPE)) {
            var stack = (NbtCompound) element;
            items.merge(stack.getString("id"), stack.getInt("count"), Integer::sum);
        }
        return new PlayerSave(nbt.getFloat("Health"), Map.copyOf(items), modified);
    }

    private static Optional<NbtCompound> chunk(Path region, ChunkPos pos) throws IOException {
        var file = region.resolve("r." + (pos.x >> 5) + "." + (pos.z >> 5) + ".mca");
        if (!Files.exists(file)) return Optional.empty();
        try (var input = new RandomAccessFile(file.toFile(), "r")) {
            if (input.length() < 8192) return Optional.empty();
            input.seek(4L * ((pos.x & 31) + (pos.z & 31) * 32));
            int location = input.readInt();
            int sector = location >>> 8, count = location & 255;
            if (location == 0) return Optional.empty();
            if (sector < 2 || count == 0) throw new IOException("MCA 的 chunk 位置不合法：" + pos);
            input.seek(sector * 4096L);
            int size = input.readInt(), compression = input.readUnsignedByte();
            if (size <= 1 || size > count * 4096 - 4 || (compression & 128) != 0) throw new IOException("不支援或損壞的 MCA entry：" + pos);
            var payload = new byte[size - 1];
            input.readFully(payload);
            InputStream stream = new ByteArrayInputStream(payload);
            stream = switch (compression) {
                case 1 -> new GZIPInputStream(stream);
                case 2 -> new InflaterInputStream(stream);
                case 3 -> stream;
                default -> throw new IOException("不支援的 MCA compression " + compression + "：" + pos);
            };
            try (var data = new DataInputStream(stream)) {
                var nbt = NbtIo.readCompound(data, NbtSizeTracker.of(16L * 1024 * 1024));
                if (nbt.getInt("xPos") != pos.x || nbt.getInt("zPos") != pos.z) throw new IOException("MCA 的 chunk 座標不符：" + pos);
                return Optional.of(nbt);
            }
        }
    }

    static String sha256(Path file) throws IOException {
        if (!Files.exists(file)) return "ABSENT";
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static String sha256(NbtCompound nbt) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(nbt.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /**
     * halt receipt 的磁碟權威摘要：五個檔各自的 SHA-256 與內容摘要（journal 的 schema 與這個 session 的狀態、allocation、catalog、discovery、projection 的每一筆）。
     * journal 的 schema／狀態／SHA 來自同一 snapshot，讀取失敗必拒；其他權威保留 {@code UNREADABLE: <原因>} 診斷。
     */
    static Map<String, Object> summary(Path saveRoot, UUID session) { return summary(null, saveRoot, session); }

    static Map<String, Object> summary(net.minecraft.server.MinecraftServer server, Path saveRoot, UUID session) {
        var data = saveRoot.resolve("data");
        var result = new LinkedHashMap<String, Object>();
        var hashes = new LinkedHashMap<String, String>();
        for (var name : FILES) hashes.put(name, attempt(() -> sha256(data.resolve(name))).toString());
        result.put("sha256", hashes);
        try {
            var file = data.resolve(JOURNAL);
            if (!Files.exists(file)) {
                result.put("journalSchema", -1); result.put("journalState", "ABSENT");
            } else {
                if (server != null && !saveRoot.toAbsolutePath().normalize().equals(server.getSavePath(net.minecraft.util.WorldSavePath.ROOT).toAbsolutePath().normalize()))
                    throw new IOException("M5_DISK_SAVE_ROOT：摘要非 exact server save root");
                var snapshot = snapshot(server, file, false);
                hashes.put(JOURNAL, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(snapshot.bytes())));
                result.put("journalSchema", snapshot.wrapped().getCompound("data").getInt("SchemaVersion"));
                var record = session == null ? null : snapshot.decoded().flushedRecords().get(session);
                result.put("journalState", session == null ? "NO_SESSION" : record == null ? "ABSENT" : record.state().name());
            }
        } catch (IOException | NoSuchAlgorithmException failure) {
            throw new IllegalStateException("M5_SUMMARY_JOURNAL：不可把讀取失敗當有效摘要", failure);
        }
        result.put("allocations", attempt(() -> allocations(data).stream().map(Allocation::toString).toList()));
        result.put("catalog", attempt(() -> catalog(data).values().stream()
                .map(record -> record.definition().universeId().value() + " " + record.desiredAvailability()).toList()));
        result.put("discovery", attempt(() -> discovery(saveRoot).stream()
                .map(record -> record.universeId().value() + " ordinal=" + record.discoveryOrdinal() + " eligible=" + record.gameplayEligible()).toList()));
        result.put("projections", attempt(() -> projections(data).stream().map(Projection::toString).toList()));
        return result;
    }

    @FunctionalInterface private interface Read { Object get() throws Exception; }

    private static Object attempt(Read read) {
        try {
            return read.get();
        } catch (Exception | Error failure) {
            return "UNREADABLE: " + failure;
        }
    }
}
