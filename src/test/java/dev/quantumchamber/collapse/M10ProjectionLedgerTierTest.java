package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberRegistry;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.collapse.CollapseAuthorities.Authority;
import dev.quantumchamber.collapse.CollapseAuthorities.WriteResult;
import dev.quantumchamber.collapse.ProjectionLedger.Entry;
import dev.quantumchamber.collapse.ProjectionLedger.Entry.Status;
import dev.quantumchamber.persistence.CheckedNbtFile;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

/**
 * M10 V08（spec 7.2、6.7、6.8）：projection ledger schema 3 與投影尺寸的寫入契約。
 * <ul>
 * <li>codec：只有 7 的 ledger 照寫 v1、v2，位元組和 M9 相同（預期值以 M9 的 put 順序手寫，不經 production 的 encode）；只有 11 的列帶 {@code Tier}（int 11）、
 *     寫 v3；版本與內容不符、{@code Tier} 不是 int 11 都拒讀；</li>
 * <li>{@code with} 拒絕既有 key 改尺寸；{@code withStatus}、{@code superseded} 保留尺寸；</li>
 * <li>{@code writeProjection}：請求 COMPLETE、既有 PENDING 尺寸不同回 CORRUPT（不丟例外、不寫）；請求 PENDING 時既有 entry 優先；WRITTEN 帶回 ledger 實際寫入的那筆；</li>
 * <li>保護索引的 {@code confirmed} 對同 key 改尺寸丟例外；</li>
 * <li>接管沿用被接管者的尺寸；被接管各筆不一致、本艙既有 PENDING 不同時 {@code writeTakeover} 回 CORRUPT、不丟例外；不比 {@code self} 的尺寸（plan 審查 M-6）；</li>
 * <li>HOME 端點比對索引那一筆時不比尺寸（spec 6.8；GameTest 的完整路徑是 P5 的 V14）。</li>
 * </ul>
 * 防的風險：壞檔（尺寸讀錯、舊版讀到看不懂的欄位、沒有高階投影的世界被迫升版）、回不了家（高階投影的 HOME 端點被判無效、索引與 ledger 同 key 不同尺寸）。
 * <p>P4 時 production 還不會寫出 tier 11 的 entry（P5 才接），所以這些行為只能在這裡觀察。權威的 fixture 比照 {@code M9ProjectionLedgerSchemaTest}。
 */
class M10ProjectionLedgerTierTest {
    @TempDir Path root;
    private static final ChamberTier STANDARD = ChamberTier.STANDARD;
    private static final ChamberTier ADVANCED = ChamberTier.ADVANCED;
    private static final UniverseId U = UniverseId.of(UUID.fromString("00000000-0000-4000-8000-000000010e01"));
    private static final UniverseId OTHER_U = UniverseId.of(UUID.fromString("00000000-0000-4000-8000-000000010e02"));
    /** 已拆除的舊艙。 */
    private static final UUID OLD = UUID.fromString("00000000-0000-4000-8000-000000010a01");
    /** 同一位置的第二座舊艙（M9 spec 4.1 的既有不唯一，只能由 decode 建立）。 */
    private static final UUID OLD_TWO = UUID.fromString("00000000-0000-4000-8000-000000010a02");
    /** 在同一位置原地重建的新艙。 */
    private static final UUID NEW = UUID.fromString("00000000-0000-4000-8000-000000010b01");
    /** 別的位置的艙。 */
    private static final UUID STRANGER = UUID.fromString("00000000-0000-4000-8000-000000010c01");
    private static final BlockPos POS = new BlockPos(48, 70, -64);
    private static final BlockPos ELSEWHERE = new BlockPos(240, 70, 240);
    private static final Set<String> SIX_KEYS = Set.of("ChamberUuid", "UniverseId", "Role", "ControllerPos", "OutwardFacing", "Status");
    private static final Set<String> SEVEN_KEYS = Set.of("ChamberUuid", "UniverseId", "Role", "ControllerPos", "OutwardFacing", "Status", "SupersededBy");
    private static final Set<String> SIX_KEYS_WITH_TIER = Set.of("ChamberUuid", "UniverseId", "Role", "ControllerPos", "OutwardFacing", "Status", "Tier");
    private static final Set<String> SEVEN_KEYS_WITH_TIER =
            Set.of("ChamberUuid", "UniverseId", "Role", "ControllerPos", "OutwardFacing", "Status", "SupersededBy", "Tier");
    /** 權威讀檔的次數：寫入一定會讀暫存檔與讀回，所以「沒有新的讀取」就是沒有嘗試寫入（比照 M9ProjectionLedgerSchemaTest）。 */
    private final AtomicInteger reads = new AtomicInteger();

    @BeforeAll static void gameVersion() {
        net.minecraft.SharedConstants.createGameVersion();
    }

    // ---- codec ----

    /** V08 •1：沒有高階投影時，v1、v2 的位元組和 M9 相同；讀進 M9 檔再寫出也相同；沒有任何列帶 Tier。 */
    @Test void standardOnlyLedgersKeepM9Bytes() throws Exception {
        var v1 = ProjectionLedger.empty().with(stranger()).with(old(Status.PENDING, STANDARD)).with(old(Status.COMPLETE, STANDARD));
        var v2 = v1.takeover(fresh(Status.PENDING, STANDARD));
        var cases = new ArrayList<Executable>();
        for (var fixture : List.of(new Object[] {1, ProjectionLedger.empty()}, new Object[] {1, v1}, new Object[] {2, v2})) {
            int schema = (Integer) fixture[0];
            var ledger = (ProjectionLedger) fixture[1];
            var m9 = handNbt(schema, ledger.entries());
            var written = ledger.toNbt();
            cases.add(() -> assertTrue(ledger.entries().stream().allMatch(entry -> entry.tier() == STANDARD), "fixture：只有 7"));
            cases.add(() -> assertEquals(schema, written.getInt("SchemaVersion"), "沒有 Tier：照 M9 寫 " + schema));
            cases.add(() -> assertArrayEquals(bytes(m9), bytes(written), "v" + schema + " 的位元組與 M9 的寫法相同"));
            cases.add(() -> assertArrayEquals(bytes(m9), bytes(ProjectionLedger.fromNbt(m9).toNbt()), "v" + schema + "：讀進 M9 檔再寫出，位元組也相同"));
            for (int index = 0; index < ledger.entries().size(); index++) {
                var row = row(written, index);
                cases.add(() -> assertFalse(row.contains("Tier"), "7 的列不帶 Tier"));
            }
        }
        assertAll(cases);
    }

    /** V08 •1：只有 11 的列帶 Tier（int 11，M9 的鍵加上 Tier），寫 v3；SUPERSEDED 的 11 列也帶；往返相等、尺寸保留。 */
    @Test void advancedRowsCarryTierAndWriteSchemaThree() throws Exception {
        var ledger = ProjectionLedger.empty().with(stranger()).with(old(Status.PENDING, ADVANCED)).with(old(Status.COMPLETE, ADVANCED));
        var nbt = ledger.toNbt();
        var taken = ledger.takeover(fresh(Status.PENDING, STANDARD));
        var takenNbt = taken.toNbt();
        assertAll(
            () -> assertEquals(3, nbt.getInt("SchemaVersion"), "至少一筆 Tier：寫 3"),
            () -> assertEquals(3, ledger.schemaVersion()),
            () -> assertEquals(SIX_KEYS, row(nbt, 0).getKeys(), "7 的列恰 6 鍵（不帶 Tier）"),
            () -> assertEquals(SIX_KEYS_WITH_TIER, row(nbt, 1).getKeys(), "11 的列是 6 鍵加 Tier"),
            () -> assertTrue(row(nbt, 1).contains("Tier", NbtElement.INT_TYPE), "Tier 是 int"),
            () -> assertEquals(11, row(nbt, 1).getInt("Tier")),
            () -> assertArrayEquals(bytes(handNbt(3, ledger.entries())), bytes(nbt), "11 的列：M9 的鍵加上 Tier"),
            () -> assertEquals(ledger, ProjectionLedger.fromNbt(nbt), "往返相等"),
            () -> assertEquals(List.of(STANDARD, ADVANCED), ProjectionLedger.fromNbt(nbt).entries().stream().map(Entry::tier).toList(), "往返保留尺寸"),
            () -> assertEquals(nbt, ProjectionLedger.fromNbt(nbt).toNbt(), "往返的 NBT 相同"),
            () -> assertEquals(3, takenNbt.getInt("SchemaVersion"), "有 SUPERSEDED 也有 Tier：寫 3"),
            () -> assertEquals(SEVEN_KEYS_WITH_TIER, row(takenNbt, 1).getKeys(), "被接管的 11 列：7 鍵加 Tier"),
            () -> assertEquals(SIX_KEYS_WITH_TIER, row(takenNbt, 2).getKeys(), "接管者的 COMPLETE 沿用 11：6 鍵加 Tier"),
            () -> assertEquals(taken, ProjectionLedger.fromNbt(takenNbt), "接管後往返相等"));
    }

    /** V08 •1：版本與內容不符拒讀（v1、v2 帶 Tier；v3 沒有 Tier）；Tier=7、其他值、型別不是 int 都拒讀；Tier 之外的未知鍵照舊拒讀。 */
    @Test void decodeRejectsTierThatDisagreesWithSchemaOrValue() {
        var v3 = ProjectionLedger.empty().with(stranger()).with(old(Status.PENDING, ADVANCED)).with(old(Status.COMPLETE, ADVANCED)).toNbt();
        var v3Superseded = ProjectionLedger.fromNbt(v3).takeover(fresh(Status.PENDING, STANDARD)).toNbt();
        var v1 = ProjectionLedger.empty().with(stranger()).with(old(Status.PENDING, STANDARD)).toNbt();
        var v2 = ProjectionLedger.empty().with(old(Status.PENDING, STANDARD)).takeover(fresh(Status.PENDING, STANDARD)).toNbt();
        var cases = new ArrayList<Executable>();
        cases.add(() -> assertDoesNotThrow(() -> ProjectionLedger.fromNbt(v3), "fixture：v3 合法"));
        cases.add(() -> assertDoesNotThrow(() -> ProjectionLedger.fromNbt(v3Superseded), "fixture：v3 含 SUPERSEDED 合法"));
        cases.add(() -> assertEquals(1, v1.getInt("SchemaVersion"), "fixture：v1"));
        cases.add(() -> assertEquals(2, v2.getInt("SchemaVersion"), "fixture：v2"));
        rejects(cases, "宣告 1 卻有 Tier", v3, nbt -> nbt.putInt("SchemaVersion", 1));
        rejects(cases, "宣告 2 卻有 Tier", v3Superseded, nbt -> nbt.putInt("SchemaVersion", 2));
        rejects(cases, "v1 的列加 Tier=11", v1, nbt -> row(nbt, 1).putInt("Tier", 11));
        rejects(cases, "v2 的列加 Tier=11", v2, nbt -> row(nbt, 1).putInt("Tier", 11));
        rejects(cases, "宣告 3 卻沒有任何 Tier", v3, nbt -> row(nbt, 1).remove("Tier"));
        rejects(cases, "宣告 3、只有 SUPERSEDED、沒有 Tier", v2, nbt -> nbt.putInt("SchemaVersion", 3));
        rejects(cases, "Tier=7", v3, nbt -> row(nbt, 1).putInt("Tier", 7));
        rejects(cases, "7 的列帶 Tier=7", v3, nbt -> row(nbt, 0).putInt("Tier", 7));
        rejects(cases, "Tier=0", v3, nbt -> row(nbt, 1).putInt("Tier", 0));
        rejects(cases, "Tier=12", v3, nbt -> row(nbt, 1).putInt("Tier", 12));
        rejects(cases, "Tier 型別是 byte", v3, nbt -> row(nbt, 1).putByte("Tier", (byte) 11));
        rejects(cases, "Tier 型別是 long", v3, nbt -> row(nbt, 1).putLong("Tier", 11L));
        rejects(cases, "Tier 型別是 string", v3, nbt -> row(nbt, 1).putString("Tier", "11"));
        rejects(cases, "SUPERSEDED 列的 Tier=7", v3Superseded, nbt -> row(nbt, 1).putInt("Tier", 7));
        rejects(cases, "Tier 之外再多一個未知鍵", v3, nbt -> row(nbt, 1).putInt("Unexpected", 1));
        assertAll(cases);
    }

    // ---- 狀態轉換 ----

    /** V08 •2：{@code with} 拒絕既有 key 改尺寸（兩個方向），ledger 不變；{@code withStatus}、{@code superseded} 保留尺寸；6、7 參數建構子是 7；尺寸參與相等但不參與位置。 */
    @Test void withRejectsTierChangeAndTransitionsKeepTier() {
        var advancedPending = old(Status.PENDING, ADVANCED);
        var advanced = ProjectionLedger.empty().with(advancedPending);
        var standard = ProjectionLedger.empty().with(old(Status.PENDING, STANDARD));
        assertAll(
            () -> assertThrows(IllegalArgumentException.class, () -> advanced.with(old(Status.COMPLETE, STANDARD)), "PENDING(11)→COMPLETE(7)"),
            () -> assertThrows(IllegalArgumentException.class, () -> standard.with(old(Status.COMPLETE, ADVANCED)), "PENDING(7)→COMPLETE(11)"),
            () -> assertEquals(Optional.of(advancedPending), advanced.find(OLD, U), "被拒的寫入不改 ledger"),
            () -> assertEquals(Optional.of(old(Status.COMPLETE, ADVANCED)), advanced.with(advancedPending.withStatus(Status.COMPLETE)).find(OLD, U), "同尺寸照常前進"),
            () -> assertEquals(ADVANCED, advancedPending.withStatus(Status.COMPLETE).tier(), "withStatus 保留 11"),
            () -> assertEquals(ADVANCED, old(Status.COMPLETE, ADVANCED).superseded(NEW).tier(), "superseded 保留 11"),
            () -> assertEquals(STANDARD, old(Status.PENDING, STANDARD).withStatus(Status.COMPLETE).tier(), "withStatus 保留 7"),
            () -> assertEquals(STANDARD, old(Status.COMPLETE, STANDARD).superseded(NEW).tier(), "superseded 保留 7"),
            () -> assertEquals(STANDARD, new Entry(OLD, U, DimensionRole.OVERWORLD, POS, Direction.NORTH, Status.PENDING).tier(), "6 參數建構子是 7"),
            () -> assertEquals(STANDARD, new Entry(OLD, U, DimensionRole.OVERWORLD, POS, Direction.NORTH, Status.SUPERSEDED, Optional.of(NEW)).tier(), "7 參數建構子是 7"),
            () -> assertThrows(NullPointerException.class, () -> new Entry(OLD, U, DimensionRole.OVERWORLD, POS, Direction.NORTH, Status.PENDING, Optional.empty(), null),
                    "tier 不能是 null"),
            () -> assertNotEquals(old(Status.PENDING, ADVANCED), old(Status.PENDING, STANDARD), "只差尺寸也不相等（HOME 端點要求 ledger 那一筆等於索引那一筆，含尺寸）"),
            () -> assertTrue(old(Status.PENDING, ADVANCED).sameSite(old(Status.PENDING, STANDARD)), "sameSite 不比尺寸"),
            () -> assertEquals(old(Status.PENDING, ADVANCED).site(), old(Status.PENDING, STANDARD).site(), "Site 不含尺寸"));
    }

    /**
     * V08 •3：{@code writeProjection} 的尺寸契約。
     * <ul>
     * <li>新 key 的 11 PENDING：WRITTEN，帶回的 entry 等於磁碟上 ledger 實際寫入的那筆（11），磁碟是 v3；</li>
     * <li>請求 COMPLETE(7)、既有 PENDING(11)：CORRUPT（AUTHORITY_CORRUPT），不丟例外、不寫檔、不嘗試寫入、不變成未確認、權威仍健康；反方向也一樣；</li>
     * <li>請求 PENDING(7)、既有 PENDING(11) 或 COMPLETE(11)：照舊 UNCHANGED／ALREADY_COMPLETE，帶回既有那筆（既有 entry 優先，spec 6.1、7.2）；</li>
     * <li>請求 COMPLETE(7)、既有 COMPLETE(11)：spec 沒有另外規定，沿用現行的 UNCHANGED，帶回既有那筆。</li>
     * </ul>
     */
    @Test void writeProjectionKeepsTheExistingTierAndReturnsTheWrittenRow() throws Exception {
        var save = save("write");
        var authorities = initialized(save);
        var pending = authorities.writeProjection(old(Status.PENDING, ADVANCED));
        var diskAfterPending = disk(save);
        assertAll("新 key 的 11 PENDING",
            () -> assertEquals(WriteResult.Status.WRITTEN, pending.status(), () -> pending.toString()),
            () -> assertEquals(Optional.of(old(Status.PENDING, ADVANCED)), pending.entry(), "帶回 11 的 PENDING"),
            () -> assertEquals(ProjectionLedger.fromNbt(diskAfterPending).find(OLD, U), pending.entry(), "帶回的就是磁碟上 ledger 寫入的那筆"),
            () -> assertEquals(3, diskAfterPending.getInt("SchemaVersion"), "磁碟是 v3"),
            () -> assertEquals(11, row(diskAfterPending, 0).getInt("Tier")));

        byte[] before = Files.readAllBytes(projectionFile(save));
        int readsBefore = reads.get();
        assertAll(
            () -> assertCorrupt(assertDoesNotThrow(() -> authorities.writeProjection(old(Status.COMPLETE, STANDARD)), "不丟例外"),
                    "請求 COMPLETE(7)、既有 PENDING(11)"),
            () -> assertEquals(WriteResult.of(WriteResult.Status.UNCHANGED, old(Status.PENDING, ADVANCED)), authorities.writeProjection(old(Status.PENDING, STANDARD)),
                    "請求 PENDING(7)、既有 PENDING(11)：UNCHANGED，帶回既有的 11"));
        assertAll("被拒與沒有寫入的請求之後",
            () -> assertArrayEquals(before, Files.readAllBytes(projectionFile(save)), "不寫檔"),
            () -> assertEquals(readsBefore, reads.get(), "不嘗試寫入"),
            () -> assertFalse(authorities.unconfirmed(Authority.PROJECTION_LEDGER), "不變成未確認"),
            () -> assertEquals(Optional.empty(), authorities.unhealthy(Authority.PROJECTION_LEDGER), "單次的 CORRUPT 不讓權威不健康"),
            () -> assertEquals(Optional.of(old(Status.PENDING, ADVANCED)), authorities.projection(OLD, U).value(), "ledger 仍是 11 的 PENDING"));

        var complete = authorities.writeProjection(pending.entry().orElseThrow().withStatus(Status.COMPLETE));
        var diskAfterComplete = disk(save);
        assertAll("同尺寸前進",
            () -> assertEquals(WriteResult.Status.WRITTEN, complete.status(), () -> complete.toString()),
            () -> assertEquals(Optional.of(old(Status.COMPLETE, ADVANCED)), complete.entry()),
            () -> assertEquals(ProjectionLedger.fromNbt(diskAfterComplete).find(OLD, U), complete.entry(), "帶回的就是磁碟上 ledger 寫入的那筆"),
            () -> assertEquals(WriteResult.of(WriteResult.Status.ALREADY_COMPLETE, old(Status.COMPLETE, ADVANCED)), authorities.writeProjection(old(Status.PENDING, STANDARD)),
                    "請求 PENDING(7)、既有 COMPLETE(11)：ALREADY_COMPLETE，帶回既有的 11"),
            () -> assertEquals(WriteResult.of(WriteResult.Status.UNCHANGED, old(Status.COMPLETE, ADVANCED)), authorities.writeProjection(old(Status.COMPLETE, STANDARD)),
                    "請求 COMPLETE(7)、既有 COMPLETE(11)：沿用現行 UNCHANGED，帶回既有的 11"));

        var mirrorSave = save("write-mirror");
        var mirror = initialized(mirrorSave);
        assertEquals(WriteResult.Status.WRITTEN, mirror.writeProjection(old(Status.PENDING, STANDARD)).status(), "fixture：既有 PENDING(7)");
        byte[] mirrorBefore = Files.readAllBytes(projectionFile(mirrorSave));
        int mirrorReads = reads.get();
        assertAll(() -> assertCorrupt(assertDoesNotThrow(() -> mirror.writeProjection(old(Status.COMPLETE, ADVANCED)), "不丟例外"), "請求 COMPLETE(11)、既有 PENDING(7)"));
        assertAll("反方向被拒之後",
            () -> assertArrayEquals(mirrorBefore, Files.readAllBytes(projectionFile(mirrorSave)), "不寫檔"),
            () -> assertEquals(mirrorReads, reads.get(), "不嘗試寫入"),
            () -> assertFalse(mirror.unconfirmed(Authority.PROJECTION_LEDGER)));
    }

    /** V08 •4：保護索引的 {@code confirmed} 對同一個 key 改尺寸丟例外（PENDING 時與已是 COMPLETE 時都一樣），索引不變；同尺寸照常登記。 */
    @Test void confirmedRejectsTierChangeOfTheSameKey() {
        var index = new ProjectionProtectionIndex(Optional::empty, (id, role) -> Optional.empty(), new ChamberRegistry(), () -> true);
        index.load(List::of);
        var world = UniverseKeys.world(U, DimensionRole.OVERWORLD);
        var volume = ChamberGeometry.bounds(new ChamberFrame(POS, Direction.NORTH));
        index.confirmed(written(old(Status.PENDING, ADVANCED)));
        assertAll("已登記 PENDING(11)",
            () -> assertThrows(IllegalArgumentException.class, () -> index.confirmed(written(old(Status.COMPLETE, STANDARD))), "登記 COMPLETE(7)"),
            () -> assertThrows(IllegalArgumentException.class, () -> index.confirmed(WriteResult.of(WriteResult.Status.UNCHANGED, old(Status.PENDING, STANDARD))),
                    "登記 PENDING(7)"),
            () -> assertEquals(List.of(old(Status.PENDING, ADVANCED)), index.intersecting(world, volume), "被拒的登記不改變索引"));
        index.confirmed(written(old(Status.COMPLETE, ADVANCED)));
        assertAll("已登記 COMPLETE(11)",
            () -> assertThrows(IllegalArgumentException.class,
                    () -> index.confirmed(WriteResult.of(WriteResult.Status.ALREADY_COMPLETE, old(Status.COMPLETE, STANDARD))),
                    "登記 COMPLETE(7)：排在「已是 COMPLETE 就不改」之前"),
            () -> assertThrows(IllegalArgumentException.class, () -> index.confirmed(written(old(Status.PENDING, STANDARD))), "登記 PENDING(7)"),
            () -> assertDoesNotThrow(() -> index.confirmed(WriteResult.of(WriteResult.Status.ALREADY_COMPLETE, old(Status.COMPLETE, ADVANCED))), "對照：同尺寸照常"),
            () -> assertEquals(List.of(old(Status.COMPLETE, ADVANCED)), index.intersecting(world, volume), "索引仍是 11 的 COMPLETE"));
    }

    // ---- 接管 ----

    /**
     * V08 •5：接管沿用被接管者的尺寸。ledger 層：本艙沒有紀錄時追加的 COMPLETE 取被接管者的尺寸，不取 {@code self} 的（兩個方向）；被接管的列保留各自的尺寸；本艙既有 PENDING
     * 同尺寸時原位前進；本艙已是 COMPLETE 時照舊不改（不比尺寸）；被接管各筆不一致、本艙既有 PENDING 不同時丟 IAE（純函式的慣例）。權威層：WRITTEN 帶回 ledger 實際寫入的
     * COMPLETE（11），磁碟是 v3。
     */
    @Test void takeoverInheritsTheTakenOverTier() throws Exception {
        var advancedOld = ProjectionLedger.empty().with(old(Status.PENDING, ADVANCED)).with(old(Status.COMPLETE, ADVANCED));
        var standardOld = ProjectionLedger.empty().with(old(Status.PENDING, STANDARD));
        var ownPending = ProjectionLedger.fromNbt(handNbt(3, List.of(old(Status.COMPLETE, ADVANCED), fresh(Status.PENDING, ADVANCED))));
        var ownComplete = ProjectionLedger.fromNbt(handNbt(3, List.of(old(Status.COMPLETE, ADVANCED), fresh(Status.COMPLETE, STANDARD))));
        var mixedOthers = ProjectionLedger.fromNbt(handNbt(3, List.of(old(Status.COMPLETE, ADVANCED), at(OLD_TWO, POS, Direction.NORTH, Status.PENDING, STANDARD))));
        var ownPendingMismatch = ProjectionLedger.fromNbt(handNbt(3, List.of(old(Status.COMPLETE, ADVANCED), fresh(Status.PENDING, STANDARD))));
        var takenAdvanced = List.of(old(Status.COMPLETE, ADVANCED).superseded(NEW), fresh(Status.COMPLETE, ADVANCED));
        assertAll(
            () -> assertEquals(takenAdvanced, advancedOld.takeover(fresh(Status.PENDING, STANDARD)).entries(), "被接管的是 11、self 帶 7：追加的 COMPLETE 是 11，被接管的列保留 11"),
            () -> assertEquals(List.of(old(Status.PENDING, STANDARD).superseded(NEW), fresh(Status.COMPLETE, STANDARD)),
                    standardOld.takeover(fresh(Status.PENDING, ADVANCED)).entries(), "被接管的是 7、self 帶 11：追加的 COMPLETE 是 7"),
            () -> assertEquals(takenAdvanced, ownPending.takeover(fresh(Status.PENDING, STANDARD)).entries(), "本艙既有 PENDING(11)：原位前進，尺寸不變"),
            () -> assertEquals(List.of(old(Status.COMPLETE, ADVANCED).superseded(NEW), fresh(Status.COMPLETE, STANDARD)),
                    ownComplete.takeover(fresh(Status.PENDING, STANDARD)).entries(), "本艙已是 COMPLETE(7)：照舊不改，也不比尺寸（plan 審查 M-6 只比兩件事）"),
            // P4 技術席 M-3：上面這種合法產出（SUPERSEDED(11)＋COMPLETE(7)）必須讀得回來，否則 checked 寫入讀回失敗，投影權威永久未確認。
            () -> assertEquals(ownComplete.takeover(fresh(Status.PENDING, STANDARD)),
                    ProjectionLedger.fromNbt(ownComplete.takeover(fresh(Status.PENDING, STANDARD)).toNbt()), "接管後尺寸不同的合法內容可以往返"),
            () -> assertThrows(IllegalArgumentException.class, () -> mixedOthers.takeover(fresh(Status.PENDING, ADVANCED)), "被接管的各筆尺寸不一致"),
            () -> assertThrows(IllegalArgumentException.class, () -> ownPendingMismatch.takeover(fresh(Status.PENDING, ADVANCED)), "本艙既有 PENDING(7) 和被接管的(11)不同"));

        var save = save("takeover");
        var authorities = onDisk(save, advancedOld.toNbt());
        var result = authorities.writeTakeover(fresh(Status.PENDING, STANDARD));
        var disk = disk(save);
        assertAll("權威層",
            () -> assertEquals(WriteResult.Status.WRITTEN, result.status(), () -> result.toString()),
            () -> assertEquals(Optional.of(fresh(Status.COMPLETE, ADVANCED)), result.entry(), "成功的結果帶本艙的 COMPLETE(11)"),
            () -> assertEquals(ProjectionLedger.fromNbt(disk).find(NEW, U), result.entry(), "帶回的就是磁碟上 ledger 寫入的那筆"),
            () -> assertEquals(3, disk.getInt("SchemaVersion"), "磁碟是 v3"),
            () -> assertEquals(takenAdvanced, ProjectionLedger.fromNbt(disk).entries(), "讀回相同"),
            () -> assertEquals(takenAdvanced, authorities.confirmedProjections(), "已確認的內容就是接管後的內容"));
    }

    /**
     * V08 •5：接管的尺寸前提不成立時，{@code writeTakeover} 回 CORRUPT（AUTHORITY_CORRUPT），不丟例外、不寫檔、不嘗試寫入、不變成未確認、權威仍健康、不設「接管後還沒
     * checkpoint」的記號。只比被接管各筆是否一致、本艙既有 PENDING 與被接管者是否一致：(b)(c) 的 {@code self} 和被接管者同尺寸照樣 CORRUPT；對照 (d) 的 {@code self}
     * 和被接管者不同尺寸照常 WRITTEN（不比 self，plan 審查 M-6）。
     */
    @Test void writeTakeoverReturnsCorruptOnTierMismatchWithoutThrowing() throws Exception {
        var mismatches = List.of(
                new Object[] {"(a) 被接管的各筆尺寸不一致", List.of(old(Status.COMPLETE, ADVANCED), at(OLD_TWO, POS, Direction.NORTH, Status.PENDING, STANDARD)),
                        fresh(Status.PENDING, ADVANCED)},
                new Object[] {"(b) 本艙既有 PENDING(7) 和被接管的(11)不同", List.of(old(Status.COMPLETE, ADVANCED), fresh(Status.PENDING, STANDARD)),
                        fresh(Status.PENDING, ADVANCED)},
                new Object[] {"(c) 本艙既有 PENDING(11) 和被接管的(7)不同", List.of(old(Status.COMPLETE, STANDARD), fresh(Status.PENDING, ADVANCED)),
                        fresh(Status.PENDING, STANDARD)});
        var cases = new ArrayList<Executable>();
        int seed = 0;
        for (var mismatch : mismatches) {
            var name = (String) mismatch[0];
            @SuppressWarnings("unchecked") var rows = (List<Entry>) mismatch[1];
            var self = (Entry) mismatch[2];
            var save = save("takeover-mismatch-" + seed++);
            var authorities = onDisk(save, handNbt(3, rows));
            byte[] before = Files.readAllBytes(projectionFile(save));
            int readsBefore = reads.get();
            var result = assertDoesNotThrow(() -> authorities.writeTakeover(self), name + "：不丟例外");
            byte[] after = Files.readAllBytes(projectionFile(save));
            int readsAfter = reads.get();
            cases.add(() -> assertCorrupt(result, name));
            cases.add(() -> assertArrayEquals(before, after, name + "：不寫檔"));
            cases.add(() -> assertEquals(readsBefore, readsAfter, name + "：不嘗試寫入"));
            cases.add(() -> assertFalse(authorities.unconfirmed(Authority.PROJECTION_LEDGER), name + "：不變成未確認"));
            cases.add(() -> assertEquals(Optional.empty(), authorities.unhealthy(Authority.PROJECTION_LEDGER), name + "：權威仍健康"));
            cases.add(() -> assertFalse(authorities.takeoverUncheckpointed(NEW, U), name + "：寫入之前被拒，不設記號"));
            cases.add(() -> assertEquals(rows, authorities.confirmedProjections(), name + "：已確認的內容不變"));
        }
        var controlSave = save("takeover-self-tier-ignored");
        var control = onDisk(controlSave, ProjectionLedger.empty().with(old(Status.PENDING, STANDARD)).with(old(Status.COMPLETE, STANDARD)).toNbt());
        var accepted = control.writeTakeover(fresh(Status.PENDING, ADVANCED));
        cases.add(() -> assertEquals(WriteResult.Status.WRITTEN, accepted.status(), () -> "(d) self 帶 11、被接管的是 7：不比 self，照常接管：" + accepted));
        cases.add(() -> assertEquals(Optional.of(fresh(Status.COMPLETE, STANDARD)), accepted.entry(), "(d) COMPLETE 沿用被接管的 7"));
        assertAll(cases);
    }

    // ---- HOME 端點 ----

    /**
     * spec 6.8：HOME 端點比對索引那一筆時，比 chamber、universe、OVERWORLD、ControllerPos、朝向、COMPLETE、未被接管，不比尺寸——高階投影不會一律被判成
     * {@code ENTRY_AUTHORITY_INVALID}。「ledger 那一筆等於索引那一筆（含尺寸）」靠 {@link Entry#equals}，見 {@link #withRejectsTierChangeAndTransitionsKeepTier}。
     * 完整路徑（{@code inspectEntry} 回 VALID、經走廊回家）由 P5 的 V14（M7 EntryTrip 段）驗。
     */
    @Test void homeEndpointMatchesTheIndexedRowWithoutComparingTier() {
        var endpoint = new EntryEndpoint(NEW, U, UniverseKeys.world(U, DimensionRole.OVERWORLD).getValue(), DimensionRole.OVERWORLD, POS, Direction.NORTH,
                ChamberInstanceKind.PROJECTION);
        assertAll(
            () -> assertTrue(HomeEndpointAuthority.endpointRow(endpoint, fresh(Status.COMPLETE, ADVANCED)), "高階投影的 COMPLETE"),
            () -> assertTrue(HomeEndpointAuthority.endpointRow(endpoint, fresh(Status.COMPLETE, STANDARD)), "7 的 COMPLETE（照舊）"),
            () -> assertFalse(HomeEndpointAuthority.endpointRow(endpoint, at(OLD, POS, Direction.NORTH, Status.COMPLETE, ADVANCED)), "別的艙"),
            () -> assertFalse(HomeEndpointAuthority.endpointRow(endpoint,
                    new Entry(NEW, OTHER_U, DimensionRole.OVERWORLD, POS, Direction.NORTH, Status.COMPLETE, Optional.empty(), ADVANCED)), "別的宇宙"),
            () -> assertFalse(HomeEndpointAuthority.endpointRow(endpoint,
                    new Entry(NEW, U, DimensionRole.NETHER, POS, Direction.NORTH, Status.COMPLETE, Optional.empty(), ADVANCED)), "不是 OVERWORLD"),
            () -> assertFalse(HomeEndpointAuthority.endpointRow(endpoint, at(NEW, POS.east(), Direction.NORTH, Status.COMPLETE, ADVANCED)), "別的 ControllerPos"),
            () -> assertFalse(HomeEndpointAuthority.endpointRow(endpoint, at(NEW, POS, Direction.SOUTH, Status.COMPLETE, ADVANCED)), "別的朝向"),
            () -> assertFalse(HomeEndpointAuthority.endpointRow(endpoint, fresh(Status.PENDING, ADVANCED)), "還是 PENDING"),
            () -> assertFalse(HomeEndpointAuthority.endpointRow(endpoint, fresh(Status.COMPLETE, ADVANCED).superseded(OLD)), "已被接管"));
    }

    // ---- fixtures ----

    private static Entry at(UUID chamber, BlockPos pos, Direction facing, Status status, ChamberTier tier) {
        return new Entry(chamber, U, DimensionRole.OVERWORLD, pos, facing, status, Optional.empty(), tier);
    }

    private static Entry old(Status status, ChamberTier tier) { return at(OLD, POS, Direction.NORTH, status, tier); }

    private static Entry fresh(Status status, ChamberTier tier) { return at(NEW, POS, Direction.NORTH, status, tier); }

    private static Entry stranger() { return at(STRANGER, ELSEWHERE, Direction.EAST, Status.PENDING, STANDARD); }

    /**
     * 測試端手寫的 ledger NBT（不經 production 的 encode）：root 先 SchemaVersion 再 Entries；每列依 M9 的順序 put 6 個鍵、SUPERSEDED 再 put SupersededBy；
     * 11 的列最後 put Tier（int 11）。只有 7 的列時就是 M9 的寫法。也用來建 decode 才建得出的 fixture（同一位置兩座艙的非 SUPERSEDED 紀錄）。
     */
    private static NbtCompound handNbt(int schema, List<Entry> entries) {
        var list = new NbtList();
        for (var entry : entries) {
            var row = new NbtCompound();
            row.putUuid("ChamberUuid", entry.chamberUuid());
            row.putUuid("UniverseId", entry.universeId().value());
            row.putString("Role", entry.role().name());
            var pos = entry.controllerPos();
            row.putIntArray("ControllerPos", new int[] {pos.getX(), pos.getY(), pos.getZ()});
            row.putString("OutwardFacing", entry.outwardFacing().name());
            row.putString("Status", entry.status().name());
            entry.supersededBy().ifPresent(by -> row.putUuid("SupersededBy", by));
            if (entry.tier() == ADVANCED) row.putInt("Tier", 11);
            list.add(row);
        }
        var root = new NbtCompound();
        root.putInt("SchemaVersion", schema);
        root.put("Entries", list);
        return root;
    }

    private static byte[] bytes(NbtCompound nbt) throws IOException {
        var out = new ByteArrayOutputStream();
        NbtIo.write(nbt, new DataOutputStream(out));
        return out.toByteArray();
    }

    private static NbtCompound row(NbtCompound nbt, int index) { return ((NbtList) nbt.get("Entries")).getCompound(index); }

    private static void rejects(List<Executable> cases, String name, NbtCompound valid, Consumer<NbtCompound> mutation) {
        var mutated = valid.copy();
        mutation.accept(mutated);
        cases.add(() -> assertThrows(IllegalArgumentException.class, () -> ProjectionLedger.fromNbt(mutated), name));
    }

    private static WriteResult written(Entry entry) { return WriteResult.of(WriteResult.Status.WRITTEN, entry); }

    private static void assertCorrupt(WriteResult result, String what) {
        assertAll(what,
            () -> assertEquals(WriteResult.Status.CORRUPT, result.status(), () -> result.toString()),
            () -> assertEquals(Optional.of(SealedReason.AUTHORITY_CORRUPT), result.sealedReason()),
            () -> assertEquals(Optional.empty(), result.entry()));
    }

    private Path save(String name) throws IOException { return Files.createDirectories(root.resolve(name)); }

    private static Path projectionFile(Path save) { return save.resolve("data").resolve(ProjectionLedger.FILE_NAME); }

    private static NbtCompound disk(Path save) throws IOException { return NbtIo.readCompressed(projectionFile(save), NbtSizeTracker.ofUnlimitedBytes()); }

    /** 權威：讀檔經計數的正式 readFile；catalog 不寫。 */
    private CollapseAuthorities authorities(Path save) {
        var catalog = new UniverseRegistryState();
        return new CollapseAuthorities(save, path -> {
            reads.incrementAndGet();
            return CheckedNbtFile.readFile(path);
        }, new CollapseAuthorities.CatalogPort() {
            @Override public UniverseRegistryState catalog() { return catalog; }
            @Override public void flush(UniverseRegistryState state) { throw new AssertionError("這個 test 不寫 catalog"); }
        }, () -> 1000);
    }

    /** 全新存檔：初始化建立兩個空 ledger。 */
    private CollapseAuthorities initialized(Path save) {
        var authorities = authorities(save);
        assertTrue(authorities.initialize(SessionRecoveryState::new).succeeded(), "fixture：初始化成功");
        return authorities;
    }

    /** 既有存檔：先寫好 projection ledger 與空的 allocation ledger，以 schema 4 的 journal 初始化。 */
    private CollapseAuthorities onDisk(Path save, NbtCompound projections) throws IOException {
        var data = Files.createDirectories(save.resolve("data"));
        NbtIo.writeCompressed(projections, data.resolve(ProjectionLedger.FILE_NAME));
        NbtIo.writeCompressed(UniverseAllocationLedger.empty().toNbt(), data.resolve(UniverseAllocationLedger.FILE_NAME));
        var authorities = authorities(save);
        assertTrue(authorities.initialize(() -> journal(4)).succeeded(), "fixture：既有的 ledger 照常讀得回來");
        return authorities;
    }

    private static SessionRecoveryState journal(int schema) {
        var nbt = new NbtCompound(); nbt.putInt("SchemaVersion", schema); nbt.put("Records", new NbtList());
        var state = SessionRecoveryState.fromNbt(nbt); state.requireHealthy(); return state;
    }
}
