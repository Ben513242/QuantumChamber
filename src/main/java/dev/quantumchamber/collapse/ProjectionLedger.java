package dev.quantumchamber.collapse;

import dev.quantumchamber.persistence.LedgerNbt;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * spec §6.5 的 projection ledger：{@code <save>/data/quantumchamber_projections.dat}，exact keys。
 * {@code (ChamberUuid, UniverseId)} 唯一；一般寫入的 Status 只能 PENDING→COMPLETE；不刪除 entry。
 * <p>M9 T3（M9 spec 7.1、[D-8]、[D-10]）：schema 2 加 {@link Entry.Status#SUPERSEDED}（被同一位置重建的新艙接管，終態）與它的 {@code SupersededBy}。
 * SchemaVersion 不存欄位、由內容推得（{@link #schemaVersion()}）：沒有 SUPERSEDED 時寫 1，寫出的程式路徑與 M8 相同（6 個鍵的 put 順序不變），所以位元組也相同；
 * 至少一筆 SUPERSEDED 時寫 2，SUPERSEDED 不會消失，寫成 2 之後一直是 2。decode 時宣告的版本必須等於內容推得的版本。
 * 「同一位置」（{@link Site}）是宇宙、Role、ControllerPos、OutwardFacing，不含艙。同一位置的非 SUPERSEDED 紀錄可能不只一筆（M9 spec 4.1 的既有不唯一），
 * 建構子與 decode 都不拒絕；「新 key 不得落在其他艙占用的位置」（M9 T12，plan [P-7]）是寫入規則，在 {@link #with}，不在建構子或 decode。
 * <p>本類別是不可變的內容（strict codec 與狀態轉換）；檔案的 checked 寫入、讀回、初始化與收斂由 {@link CollapseAuthorities} 負責，
 * 它也負責把不合法的寫入對應成結果狀態。不是 PersistentState（spec §6 收斂共通第 1 點）。實體交叉檢查（§6.5）屬於 F4b。
 */
public final class ProjectionLedger {
    public static final String FILE_NAME = "quantumchamber_projections.dat";
    /** 沒有任何 SUPERSEDED 時寫出的 SchemaVersion（M8 以前的格式）。 */
    static final int SCHEMA_VERSION = 1;
    /** 至少一筆 SUPERSEDED 時寫出的 SchemaVersion（M9 T3）。 */
    static final int SCHEMA_VERSION_SUPERSEDED = 2;
    /** 逐筆解碼前檢查的筆數上限，理由與數值同 {@link UniverseAllocationLedger#MAX_ENTRIES}；寫入新 key 時也先檢查。 */
    public static final int MAX_ENTRIES = UniverseAllocationLedger.MAX_ENTRIES;
    private static final Set<String> ROOT_KEYS = Set.of("SchemaVersion", "Entries");
    private static final Set<String> ENTRY_KEYS = Set.of("ChamberUuid", "UniverseId", "Role", "ControllerPos", "OutwardFacing", "Status");
    /** SUPERSEDED 的 entry：{@link #ENTRY_KEYS} 加 {@code SupersededBy}。列的鍵集合只依 Status 決定，不依 SchemaVersion。 */
    private static final Set<String> SUPERSEDED_ENTRY_KEYS =
            Set.of("ChamberUuid", "UniverseId", "Role", "ControllerPos", "OutwardFacing", "Status", "SupersededBy");
    private static final ProjectionLedger EMPTY = new ProjectionLedger(List.of());

    /** M9 spec 1.1 的「同一位置」：宇宙、Role、ControllerPos、OutwardFacing（不含艙）。 */
    public record Site(UniverseId universeId, DimensionRole role, BlockPos controllerPos, Direction outwardFacing) {
        public Site {
            Objects.requireNonNull(universeId, "universeId");
            Objects.requireNonNull(role, "role");
            controllerPos = Objects.requireNonNull(controllerPos, "controllerPos").toImmutable();
            Objects.requireNonNull(outwardFacing, "outwardFacing");
        }
    }

    /**
     * 一座來源艙在一個宇宙的投影。outwardFacing 必須是水平方向（與來源艙的 Origin 相同）。
     * {@code supersededBy}（M9 T3）只在 {@link Status#SUPERSEDED} 時有值，而且不等於自己的 {@code chamberUuid}。
     */
    public record Entry(UUID chamberUuid, UniverseId universeId, DimensionRole role, BlockPos controllerPos,
            Direction outwardFacing, Status status, Optional<UUID> supersededBy) {
        /** {@code SUPERSEDED}（M9 T3）是終態：這一列已被同一位置重建的新艙接管（{@code supersededBy}）。 */
        public enum Status { PENDING, COMPLETE, SUPERSEDED }

        public Entry {
            Objects.requireNonNull(chamberUuid, "chamberUuid");
            Objects.requireNonNull(universeId, "universeId");
            Objects.requireNonNull(role, "role");
            controllerPos = Objects.requireNonNull(controllerPos, "controllerPos").toImmutable();
            Objects.requireNonNull(outwardFacing, "outwardFacing");
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(supersededBy, "supersededBy");
            if (outwardFacing.getAxis().isVertical()) throw new IllegalArgumentException("投影的 OutwardFacing 必須是水平方向");
            if ((status == Status.SUPERSEDED) != supersededBy.isPresent()) {
                throw new IllegalArgumentException("只有 SUPERSEDED 帶 SupersededBy，而且一定要帶");
            }
            if (supersededBy.isPresent() && supersededBy.get().equals(chamberUuid)) throw new IllegalArgumentException("SupersededBy 不能是自己的 ChamberUuid");
        }

        /** M8 以前的 6 欄：沒有 SupersededBy，所以 Status 不能是 SUPERSEDED（要 SUPERSEDED 用 {@link #superseded(UUID)}）。 */
        public Entry(UUID chamberUuid, UniverseId universeId, DimensionRole role, BlockPos controllerPos, Direction outwardFacing, Status status) {
            this(chamberUuid, universeId, role, controllerPos, outwardFacing, status, Optional.empty());
        }

        /** 同一位置換一個 Status，不帶 SupersededBy（{@code next} 是 SUPERSEDED 時丟 {@link IllegalArgumentException}）。 */
        public Entry withStatus(Status next) {
            return new Entry(chamberUuid, universeId, role, controllerPos, outwardFacing, next);
        }

        /** 被 {@code by} 接管之後的這一列（SUPERSEDED，同一位置）。 */
        public Entry superseded(UUID by) {
            return new Entry(chamberUuid, universeId, role, controllerPos, outwardFacing, Status.SUPERSEDED, Optional.of(Objects.requireNonNull(by, "by")));
        }

        /** 這一列的位置（M9 spec 1.1）：不含艙與 Status。 */
        public Site site() { return new Site(universeId, role, controllerPos, outwardFacing); }

        /** 同一個 (ChamberUuid, UniverseId) 的投影位置是否相同：Role、ControllerPos、OutwardFacing（spec §6.5 的既有 entry 驗證），不比 Status。 */
        public boolean sameSite(Entry other) {
            return chamberUuid.equals(other.chamberUuid) && universeId.equals(other.universeId) && role == other.role
                    && controllerPos.equals(other.controllerPos) && outwardFacing == other.outwardFacing;
        }
    }

    private final List<Entry> entries;
    /** 至少一筆 SUPERSEDED：寫出的 SchemaVersion 依它（{@link #schemaVersion()}）。不參與 {@link #equals}（由 entries 推得）。 */
    private final boolean anySuperseded;

    /**
     * 驗證（M9 spec 7.1「decode 與每次寫出前」）：{@code (ChamberUuid, UniverseId)} 唯一、筆數上限；每筆 SUPERSEDED 的 {@code SupersededBy} 那座艙在同一個宇宙、
     * 同一位置有紀錄（任何狀態）。不檢查「同一位置的非 SUPERSEDED 只能一筆」（既有不唯一的存檔要照舊開得起來）。
     */
    private ProjectionLedger(List<Entry> entries) {
        this.entries = List.copyOf(entries);
        var byKey = new HashMap<List<Object>, Entry>();
        boolean superseded = false;
        for (var entry : this.entries) {
            if (byKey.putIfAbsent(List.of(entry.chamberUuid(), entry.universeId()), entry) != null) {
                throw new IllegalArgumentException("projection ledger 的 (ChamberUuid, UniverseId) 重複");
            }
            superseded |= entry.status() == Entry.Status.SUPERSEDED;
        }
        if (this.entries.size() > MAX_ENTRIES) throw new IllegalArgumentException("projection ledger 超過 " + MAX_ENTRIES + " 筆");
        for (var entry : this.entries) {
            if (entry.supersededBy().isEmpty()) continue;
            var by = byKey.get(List.of(entry.supersededBy().get(), entry.universeId()));
            if (by == null || !by.site().equals(entry.site())) {
                throw new IllegalArgumentException("projection ledger 的 SupersededBy 那座艙在同一個宇宙、同一位置沒有紀錄");
            }
        }
        this.anySuperseded = superseded;
    }

    public static ProjectionLedger empty() { return EMPTY; }

    /** 依寫入順序的全部 entry（不可變）。 */
    public List<Entry> entries() { return entries; }

    public Optional<Entry> find(UUID chamberUuid, UniverseId universeId) {
        return entries.stream().filter(entry -> entry.chamberUuid().equals(chamberUuid) && entry.universeId().equals(universeId)).findFirst();
    }

    /** 寫出的 SchemaVersion，由內容決定（M9 spec 7.1）：至少一筆 SUPERSEDED 為 2，否則為 1。 */
    int schemaVersion() { return anySuperseded ? SCHEMA_VERSION_SUPERSEDED : SCHEMA_VERSION; }

    /**
     * 合法的單筆寫入，回傳新 ledger：新 key 只能寫 PENDING（追加在尾端）；既有 key 的 site 必須相同，而且只能 PENDING→COMPLETE（原位取代）。
     * 其他情況（含同狀態重寫、已達上限）丟 {@link IllegalArgumentException}，本 ledger 不變。
     * <p>M9 T3：SUPERSEDED 是終態，由同一個轉換條件擋住——既有 SUPERSEDED 不是 PENDING，所以不能改成任何狀態，也不能原樣再寫；新 key 寫 SUPERSEDED 不是 PENDING。
     * SUPERSEDED 只由 {@link #takeover} 產生。
     * <p>M9 T12（plan [P-7]、M9 spec 7.1）：新 key 落在其他艙的非 SUPERSEDED 紀錄的同一位置時丟 {@link IllegalArgumentException}（ledger 的不變量；接管先做，所以正常流程不會走到）。
     * 既有 key 的 PENDING→COMPLETE 不受影響（既有的不唯一位置照舊前進）。
     */
    ProjectionLedger with(Entry entry) {
        Objects.requireNonNull(entry, "entry");
        var existing = find(entry.chamberUuid(), entry.universeId());
        var next = new ArrayList<>(entries);
        if (existing.isEmpty()) {
            if (entry.status() != Entry.Status.PENDING) throw new IllegalArgumentException("新的投影只能先寫 PENDING");
            if (!othersAtSite(entry).isEmpty()) throw new IllegalArgumentException("同一位置已有其他艙的非 SUPERSEDED 紀錄，新的投影不能寫在那裡（M9 spec 7.1）");
            if (entries.size() >= MAX_ENTRIES) throw new IllegalArgumentException("projection ledger 已達 " + MAX_ENTRIES + " 筆上限");
            next.add(entry);
        } else {
            var previous = existing.orElseThrow();
            if (!previous.sameSite(entry)) throw new IllegalArgumentException("既有投影的 Role／ControllerPos／OutwardFacing 不可改變");
            if (previous.status() != Entry.Status.PENDING || entry.status() != Entry.Status.COMPLETE) {
                throw new IllegalArgumentException("投影 Status 只能 PENDING→COMPLETE");
            }
            next.set(entries.indexOf(previous), entry);
        }
        return new ProjectionLedger(next);
    }

    /** 同一位置（{@link Site}）上其他艙、狀態不是 SUPERSEDED 的紀錄，依寫入順序（M9 spec 4.3 第 1 步、7.1）。 */
    List<Entry> othersAtSite(Entry self) {
        Objects.requireNonNull(self, "self");
        var site = self.site();
        return entries.stream().filter(entry -> !entry.chamberUuid().equals(self.chamberUuid()) && entry.status() != Entry.Status.SUPERSEDED
                && entry.site().equals(site)).toList();
    }

    /**
     * M9 T3 的接管（M9 spec 4.3 第 3 步、7.1）：一次產生新內容——{@link #othersAtSite} 的每一筆改成 SUPERSEDED（{@code SupersededBy}＝本艙），本艙在這個宇宙的
     * 紀錄成為 COMPLETE：沒有紀錄時以 {@code self} 的位置追加 COMPLETE 於尾端（只有接管可以讓新 key 直接是 COMPLETE），已有 PENDING 時原位前進為 COMPLETE，
     * 已是 COMPLETE 時不改。{@code self} 的 Status 只要不是 SUPERSEDED 都可以（只取 key 與位置）。已是 SUPERSEDED 的列一律不改（{@code SupersededBy} 不變）。
     * @throws IllegalArgumentException {@code self} 是 SUPERSEDED；同一位置沒有其他艙的非 SUPERSEDED 紀錄；本艙既有紀錄是 SUPERSEDED 或位置不同；
     *     或追加之後超過 {@link #MAX_ENTRIES}（建構子）。呼叫端（{@link CollapseAuthorities#writeTakeover}）先把可預期的情況轉成結果狀態。
     */
    ProjectionLedger takeover(Entry self) {
        Objects.requireNonNull(self, "self");
        if (self.status() == Entry.Status.SUPERSEDED) throw new IllegalArgumentException("接管者自己的紀錄不能是 SUPERSEDED");
        var others = othersAtSite(self);
        if (others.isEmpty()) throw new IllegalArgumentException("同一位置沒有其他艙的非 SUPERSEDED 紀錄，不是接管");
        var existing = find(self.chamberUuid(), self.universeId());
        if (existing.isPresent()) {
            var previous = existing.get();
            if (previous.status() == Entry.Status.SUPERSEDED) throw new IllegalArgumentException("本艙在這個宇宙的紀錄已是 SUPERSEDED（終態）");
            if (!previous.sameSite(self)) throw new IllegalArgumentException("既有投影的 Role／ControllerPos／OutwardFacing 不可改變");
        }
        var replaced = new HashSet<List<Object>>();
        for (var other : others) replaced.add(List.of(other.chamberUuid(), other.universeId()));
        var next = new ArrayList<Entry>(entries.size() + 1);
        for (var entry : entries) {
            if (replaced.contains(List.of(entry.chamberUuid(), entry.universeId()))) next.add(entry.superseded(self.chamberUuid()));
            else if (entry.chamberUuid().equals(self.chamberUuid()) && entry.universeId().equals(self.universeId())) next.add(entry.withStatus(Entry.Status.COMPLETE));
            else next.add(entry);
        }
        if (existing.isEmpty()) next.add(self.withStatus(Entry.Status.COMPLETE));
        return new ProjectionLedger(next);
    }

    NbtCompound toNbt() {
        var list = new NbtList();
        for (var entry : entries) {
            var row = new NbtCompound();
            // 6 個鍵的 put 順序與 M8 相同（沒有 SUPERSEDED 時位元組與 M8 相同的前提，M9 spec 7.1、V11）；SupersededBy 只在 SUPERSEDED 那一列、放在最後。
            row.putUuid("ChamberUuid", entry.chamberUuid());
            row.putUuid("UniverseId", entry.universeId().value());
            row.putString("Role", entry.role().name());
            var pos = entry.controllerPos();
            row.putIntArray("ControllerPos", new int[] {pos.getX(), pos.getY(), pos.getZ()});
            row.putString("OutwardFacing", entry.outwardFacing().name());
            row.putString("Status", entry.status().name());
            entry.supersededBy().ifPresent(by -> row.putUuid("SupersededBy", by));
            list.add(row);
        }
        var root = new NbtCompound();
        root.putInt("SchemaVersion", schemaVersion());
        root.put("Entries", list);
        return root;
    }

    /**
     * strict decode：root 與每筆 entry 都必須恰為 exact keys（entry 的鍵集合依 Status：SUPERSEDED 多一個 {@code SupersededBy}）；筆數上限在逐筆解碼之前檢查；
     * SchemaVersion 只能是 1 或 2，而且必須等於內容推得的版本（M9 spec 7.1：1 ⇔ 沒有 SUPERSEDED）。任何不符丟 {@link IllegalArgumentException}。
     */
    static ProjectionLedger fromNbt(NbtCompound nbt) {
        Objects.requireNonNull(nbt, "nbt");
        if (!nbt.getKeys().equals(ROOT_KEYS)) throw new IllegalArgumentException("projection ledger root 欄位缺失或含未知欄位");
        LedgerNbt.requireType(nbt, "SchemaVersion", NbtElement.INT_TYPE);
        int declared = nbt.getInt("SchemaVersion");
        if (declared != SCHEMA_VERSION && declared != SCHEMA_VERSION_SUPERSEDED) throw new IllegalArgumentException("不支援的 projection ledger schema");
        var list = LedgerNbt.compounds(nbt, "Entries", MAX_ENTRIES);
        var decoded = new ArrayList<Entry>(list.size());
        for (int index = 0; index < list.size(); index++) {
            var row = list.getCompound(index);
            var status = LedgerNbt.enumValue(Entry.Status.class, row, "Status");
            var keys = status == Entry.Status.SUPERSEDED ? SUPERSEDED_ENTRY_KEYS : ENTRY_KEYS;
            if (!row.getKeys().equals(keys)) throw new IllegalArgumentException("projection ledger Entries[" + index + "] 欄位缺失或含未知欄位");
            var chamber = LedgerNbt.uuid(row, "ChamberUuid");
            var universeId = UniverseId.of(LedgerNbt.uuid(row, "UniverseId"));
            var role = LedgerNbt.enumValue(DimensionRole.class, row, "Role");
            LedgerNbt.requireType(row, "ControllerPos", NbtElement.INT_ARRAY_TYPE);
            int[] pos = row.getIntArray("ControllerPos");
            if (pos.length != 3) throw new IllegalArgumentException("projection ledger Entries[" + index + "].ControllerPos 必須是三個 int");
            var facing = LedgerNbt.enumValue(Direction.class, row, "OutwardFacing");
            Optional<UUID> supersededBy = status == Entry.Status.SUPERSEDED ? Optional.of(LedgerNbt.uuid(row, "SupersededBy")) : Optional.empty();
            decoded.add(new Entry(chamber, universeId, role, new BlockPos(pos[0], pos[1], pos[2]), facing, status, supersededBy));
        }
        var ledger = new ProjectionLedger(decoded);
        if (ledger.schemaVersion() != declared) {
            throw new IllegalArgumentException("projection ledger 的 SchemaVersion 與內容不符：1 不得含 SUPERSEDED，2 必須至少一筆 SUPERSEDED（宣告 " + declared + "）");
        }
        return ledger;
    }

    @Override public boolean equals(Object other) {
        return other instanceof ProjectionLedger ledger && entries.equals(ledger.entries);
    }

    @Override public int hashCode() { return entries.hashCode(); }

    @Override public String toString() { return "ProjectionLedger[" + entries.size() + " entries]"; }
}
