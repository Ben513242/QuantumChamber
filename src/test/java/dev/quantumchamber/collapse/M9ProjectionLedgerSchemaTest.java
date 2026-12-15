package dev.quantumchamber.collapse;

import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.collapse.CollapseAuthorities.Authority;
import dev.quantumchamber.collapse.CollapseAuthorities.Lookup;
import dev.quantumchamber.collapse.CollapseAuthorities.WriteResult;
import dev.quantumchamber.collapse.ProjectionLedger.Entry;
import dev.quantumchamber.collapse.ProjectionLedger.Entry.Status;
import dev.quantumchamber.persistence.CheckedNbtFile;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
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
 * M9 T3（M9 spec 7.1；V11 中與占用位置無關的部分）：projection ledger schema 2、SUPERSEDED（終態）、接管寫入，以及
 * {@link CollapseAuthorities#writeProjection} 對 SUPERSEDED 的前置判斷（[D-30]）。「新 key 落在其他艙占用的位置」的規則在 T12（plan [P-7]），不在這裡。
 * <p>純 JUnit：ledger 用 package-private 的 {@code with}／{@code takeover}／{@code toNbt}／{@code fromNbt}；權威用 package-private 建構子、暫存目錄與
 * schema 4 的 journal（比照 {@code ProjectionProtectionIndexTest}），讀檔經計數的 {@link CollapseAuthorities.LedgerIo}，以「沒有新的讀取」斷言沒有嘗試寫入。
 * <p>其中 {@link #schemaTwoRequiresSuperseded}、{@link #readsM8SchemaOneUnchanged}、{@link #writesSchemaOneBytesIdenticalWithoutSuperseded}、
 * {@link #ordinaryNewKeyCompleteThrows} 的斷言在 M8 的程式上本來就成立（回歸守門）；它們在 RED commit 的失敗只是因為同一類別引用了新 API 而編譯不過。
 * 只用無參數的 {@code @Test}（plan [P-2]）。
 */
class M9ProjectionLedgerSchemaTest {
    @TempDir Path root;
    private static final UniverseId U = UniverseId.of(UUID.fromString("00000000-0000-4000-8000-0000000009e1"));
    private static final UniverseId OTHER_U = UniverseId.of(UUID.fromString("00000000-0000-4000-8000-0000000009e2"));
    /** 已拆除的舊艙 X。 */
    private static final UUID OLD = UUID.fromString("00000000-0000-4000-8000-0000000009a1");
    /** 同一位置的第二座舊艙（M9 spec 4.1 的既有不唯一）。 */
    private static final UUID OLD_TWO = UUID.fromString("00000000-0000-4000-8000-0000000009a2");
    /** 在同一位置、同一朝向原地重建的新艙 Y。 */
    private static final UUID NEW = UUID.fromString("00000000-0000-4000-8000-0000000009b1");
    /** 別的位置的艙。 */
    private static final UUID STRANGER = UUID.fromString("00000000-0000-4000-8000-0000000009c1");
    /** Y 也被拆掉之後，再一次原地重建的艙（M9 spec 4.6 的接管鏈）。 */
    private static final UUID LATER = UUID.fromString("00000000-0000-4000-8000-0000000009d1");
    private static final BlockPos POS = new BlockPos(32, 70, -48);
    private static final BlockPos ELSEWHERE = new BlockPos(200, 70, 200);
    /** 沒有任何艙占用的位置（T3 審查 S-M1：一般寫入「新 key 直接 COMPLETE」的子案放在這裡，不替 T12 決定它與「新 key 落在占用位置」誰先判斷）。 */
    private static final BlockPos FREE = new BlockPos(-300, 70, 120);
    private static final Set<String> SIX_KEYS = Set.of("ChamberUuid", "UniverseId", "Role", "ControllerPos", "OutwardFacing", "Status");
    private static final Set<String> SEVEN_KEYS = Set.of("ChamberUuid", "UniverseId", "Role", "ControllerPos", "OutwardFacing", "Status", "SupersededBy");
    /** 權威讀檔的次數（{@link CollapseAuthorities.LedgerIo} 的每一次讀取）：寫入一定會讀暫存檔與讀回，所以「沒有新的讀取」就是沒有嘗試寫入。 */
    private final AtomicInteger reads = new AtomicInteger();
    /** 權威的時鐘（收斂的退避看它；第一次退避 {@link CollapseBackoff#INITIAL_TICKS}）。 */
    private final int[] now = {1000};
    /** 不是 null 時，下一次讀這個正式檔（不是暫存檔）丟 IOException 一次：寫入時就是「atomic move 完成、讀回失敗」（比照 CollapseAuthoritiesTest 的 failReadback）。 */
    private String failReadbackOnce;

    @BeforeAll static void gameVersion() {
        // 比照 CollapseAuthoritiesTest：權威持有的 catalog 需要 game version（這裡不寫 catalog，保險起見）。
        net.minecraft.SharedConstants.createGameVersion();
    }

    // ---- codec ----

    /** 被接管之後寫出：root 2 鍵、SchemaVersion＝2；SUPERSEDED 列 7 鍵（SupersededBy 是 4 個 int 的 UUID），PENDING 與 COMPLETE 列恰 6 鍵；往返相等。 */
    @Test void exactKeysBySupersededStatus() {
        for (var oldStatus : List.of(Status.PENDING, Status.COMPLETE)) {
            var ledger = takenOver(oldStatus);
            var nbt = ledger.toNbt();
            var pending = row(nbt, 0);
            var superseded = row(nbt, 1);
            var owner = row(nbt, 2);
            assertAll("被接管者原本是 " + oldStatus,
                () -> assertEquals(Set.of("SchemaVersion", "Entries"), nbt.getKeys(), "root 的鍵不變"),
                () -> assertTrue(nbt.contains("SchemaVersion", NbtElement.INT_TYPE)),
                () -> assertEquals(2, nbt.getInt("SchemaVersion"), "有 SUPERSEDED：寫出 2（V11「寫出的版本依內容」）"),
                () -> assertEquals(2, ledger.schemaVersion()),
                () -> assertEquals(SIX_KEYS, pending.getKeys(), "PENDING 恰 6 鍵"),
                () -> assertEquals(SEVEN_KEYS, superseded.getKeys(), "SUPERSEDED 恰 7 鍵"),
                () -> assertEquals(SIX_KEYS, owner.getKeys(), "COMPLETE 恰 6 鍵"),
                () -> assertEquals("SUPERSEDED", superseded.getString("Status")),
                () -> assertTrue(superseded.contains("SupersededBy", NbtElement.INT_ARRAY_TYPE) && superseded.getIntArray("SupersededBy").length == 4,
                        "SupersededBy 是 4 個 int 的 UUID"),
                () -> assertEquals(NEW, superseded.getUuid("SupersededBy")),
                () -> assertEquals(OLD, superseded.getUuid("ChamberUuid")),
                () -> assertEquals("COMPLETE", owner.getString("Status")),
                () -> assertEquals(ledger, ProjectionLedger.fromNbt(nbt), "往返相等"),
                () -> assertEquals(nbt, ProjectionLedger.fromNbt(nbt).toNbt(), "往返的 NBT 相同"));
        }
    }

    /** schema 1 不得含 SUPERSEDED：fixture 除了 SchemaVersion 之外完全合法（列的鍵集合只依 Status 決定），所以只有「版本與內容」那一關能拒絕它。 */
    @Test void schemaOneRejectsSuperseded() {
        for (var oldStatus : List.of(Status.PENDING, Status.COMPLETE)) {
            var valid = takenOver(oldStatus).toNbt();
            var schemaOne = valid.copy();
            schemaOne.putInt("SchemaVersion", 1);
            assertAll("被接管者原本是 " + oldStatus,
                () -> assertDoesNotThrow(() -> ProjectionLedger.fromNbt(valid), "fixture：除了 SchemaVersion 之外完全合法"),
                () -> assertThrows(IllegalArgumentException.class, () -> ProjectionLedger.fromNbt(schemaOne), "SchemaVersion=1 不得含 SUPERSEDED"));
        }
    }

    /** schema 2 必須至少一筆 SUPERSEDED；不認得的版本拒讀（M10 起 3 是高階投影的版本，探測值改成 4，M10 plan P-7）。 */
    @Test void schemaTwoRequiresSuperseded() {
        var plain = ProjectionLedger.empty().with(stranger()).with(old(Status.PENDING)).with(old(Status.COMPLETE)).toNbt();
        var cases = new ArrayList<Executable>();
        cases.add(() -> assertEquals(1, plain.getInt("SchemaVersion"), "沒有 SUPERSEDED：寫出 1"));
        cases.add(() -> assertDoesNotThrow(() -> ProjectionLedger.fromNbt(plain), "fixture：合法"));
        rejects(cases, "沒有 SUPERSEDED 卻宣告 2", plain, nbt -> nbt.putInt("SchemaVersion", 2));
        rejects(cases, "空 ledger 宣告 2", ProjectionLedger.empty().toNbt(), nbt -> nbt.putInt("SchemaVersion", 2));
        var superseded = takenOver(Status.COMPLETE).toNbt();
        rejects(cases, "SchemaVersion 4", superseded, nbt -> nbt.putInt("SchemaVersion", 4));
        rejects(cases, "SchemaVersion 0", plain, nbt -> nbt.putInt("SchemaVersion", 0));
        assertAll(cases);
    }

    /** SupersededBy 不能是自己：直接建立與 decode 都拒絕。 */
    @Test void rejectsSelfSupersede() {
        var valid = takenOver(Status.COMPLETE).toNbt();
        var cases = new ArrayList<Executable>();
        cases.add(() -> assertThrows(IllegalArgumentException.class,
                () -> new Entry(OLD, U, DimensionRole.OVERWORLD, POS, Direction.NORTH, Status.SUPERSEDED, Optional.of(OLD)), "直接建立"));
        cases.add(() -> assertThrows(IllegalArgumentException.class, () -> old(Status.COMPLETE).superseded(OLD), "superseded(自己)"));
        rejects(cases, "decode：SupersededBy 等於自己的 ChamberUuid", valid, nbt -> row(nbt, 1).putUuid("SupersededBy", OLD));
        assertAll(cases);
    }

    /** SupersededBy 那座艙在同一個宇宙、同一位置（Role、ControllerPos、OutwardFacing）必須有紀錄（任何狀態）。 */
    @Test void rejectsSupersededByWithoutSameSiteEntry() {
        var valid = takenOver(Status.COMPLETE).toNbt();
        var ownerPending = valid.copy();
        row(ownerPending, 2).putString("Status", "PENDING");
        var cases = new ArrayList<Executable>();
        cases.add(() -> assertDoesNotThrow(() -> ProjectionLedger.fromNbt(valid), "fixture：合法"));
        cases.add(() -> assertDoesNotThrow(() -> ProjectionLedger.fromNbt(ownerPending), "接管者的紀錄任何狀態都可以（PENDING）"));
        rejects(cases, "(a) 同一宇宙沒有 SupersededBy 那座艙的紀錄", valid, nbt -> row(nbt, 1).putUuid("SupersededBy", LATER));
        rejects(cases, "(a') SupersededBy 那座艙只在別的位置有紀錄", valid, nbt -> row(nbt, 1).putUuid("SupersededBy", STRANGER));
        rejects(cases, "(b) 接管者的 ControllerPos 不同", valid,
                nbt -> row(nbt, 2).putIntArray("ControllerPos", new int[] {POS.getX() + 1, POS.getY(), POS.getZ()}));
        rejects(cases, "(c) 接管者的朝向不同", valid, nbt -> row(nbt, 2).putString("OutwardFacing", "SOUTH"));
        rejects(cases, "(c') 接管者的 Role 不同", valid, nbt -> row(nbt, 2).putString("Role", "NETHER"));
        rejects(cases, "(d) 接管者同座標，但在另一個宇宙", valid, nbt -> row(nbt, 2).putUuid("UniverseId", OTHER_U.value()));
        assertAll(cases);
    }

    /** SUPERSEDED 少 SupersededBy、PENDING／COMPLETE 多 SupersededBy、SupersededBy 型別錯或不是 4 個 int，都拒絕；直接建立也一樣。 */
    @Test void rejectsMissingOrExtraSupersededBy() {
        var valid = takenOver(Status.COMPLETE).toNbt();
        var cases = new ArrayList<Executable>();
        rejects(cases, "SUPERSEDED 少 SupersededBy", valid, nbt -> row(nbt, 1).remove("SupersededBy"));
        rejects(cases, "PENDING 多 SupersededBy", valid, nbt -> row(nbt, 0).putUuid("SupersededBy", NEW));
        rejects(cases, "COMPLETE 多 SupersededBy", valid, nbt -> row(nbt, 2).putUuid("SupersededBy", OLD));
        rejects(cases, "SupersededBy 型別是 string", valid, nbt -> row(nbt, 1).putString("SupersededBy", NEW.toString()));
        rejects(cases, "SupersededBy 三個 int", valid, nbt -> row(nbt, 1).putIntArray("SupersededBy", new int[3]));
        rejects(cases, "SupersededBy 五個 int", valid, nbt -> row(nbt, 1).putIntArray("SupersededBy", new int[5]));
        rejects(cases, "SUPERSEDED 多一個未知鍵", valid, nbt -> row(nbt, 1).putInt("Unexpected", 1));
        cases.add(() -> assertThrows(IllegalArgumentException.class,
                () -> new Entry(OLD, U, DimensionRole.OVERWORLD, POS, Direction.NORTH, Status.SUPERSEDED, Optional.empty()), "直接建立：SUPERSEDED 少"));
        cases.add(() -> assertThrows(IllegalArgumentException.class,
                () -> new Entry(OLD, U, DimensionRole.OVERWORLD, POS, Direction.NORTH, Status.PENDING, Optional.of(NEW)), "直接建立：PENDING 多"));
        cases.add(() -> assertThrows(IllegalArgumentException.class,
                () -> new Entry(OLD, U, DimensionRole.OVERWORLD, POS, Direction.NORTH, Status.COMPLETE, Optional.of(NEW)), "直接建立：COMPLETE 多"));
        cases.add(() -> assertThrows(IllegalArgumentException.class, () -> old(Status.SUPERSEDED), "6 參數建立 SUPERSEDED"));
        cases.add(() -> assertThrows(IllegalArgumentException.class, () -> old(Status.COMPLETE).withStatus(Status.SUPERSEDED), "withStatus(SUPERSEDED)"));
        cases.add(() -> assertThrows(NullPointerException.class,
                () -> new Entry(OLD, U, DimensionRole.OVERWORLD, POS, Direction.NORTH, Status.PENDING, null), "supersededBy 不能是 null"));
        assertAll(cases);
    }

    /**
     * M8 的 schema 1 檔照舊讀，照舊寫出。fixture 含「兩座艙在同一位置的非 SUPERSEDED 紀錄」（M9 spec 4.1 的既有不唯一，plan T3 D8 (a)）：decode 不拒絕，
     * 免得 T12 的占用規則誤放進建構子或 decode 之後，有這種紀錄的既有存檔開不起來。
     */
    @Test void readsM8SchemaOneUnchanged() {
        var expected = List.of(
                old(Status.PENDING),
                fresh(Status.COMPLETE),
                at(STRANGER, U, ELSEWHERE, Direction.EAST, Status.COMPLETE),
                at(OLD, OTHER_U, POS, Direction.WEST, Status.COMPLETE));
        var m8 = m8Nbt(expected);
        var decoded = ProjectionLedger.fromNbt(m8);
        assertAll(
            () -> assertEquals(expected, decoded.entries(), "M8 檔照舊解碼；同一位置兩座艙的非 SUPERSEDED 紀錄不拒絕"),
            () -> assertTrue(decoded.entries().stream().allMatch(entry -> entry.supersededBy().isEmpty()), "M8 的列都沒有 SupersededBy"),
            () -> assertEquals(1, decoded.schemaVersion()),
            () -> assertEquals(m8, decoded.toNbt(), "照舊寫出：SchemaVersion 1、每列 6 鍵"));
    }

    /** 沒有 SUPERSEDED 時，寫出的位元組與 M8 相同（V11）：在測試內照 M8 的 put 順序手建 NBT，以未壓縮的 {@link NbtIo#write} 比位元組（plan T3 D7）。 */
    @Test void writesSchemaOneBytesIdenticalWithoutSuperseded() throws Exception {
        var ledger = ProjectionLedger.empty();
        int seed = 0;
        for (var facing : List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST)) {
            var pending = at(new UUID(0x9000L, seed), U, new BlockPos(seed * 16, 64, -seed), facing, Status.PENDING);
            ledger = ledger.with(pending);
            if (facing.getAxis() == Direction.Axis.X) ledger = ledger.with(pending.withStatus(Status.COMPLETE));
            seed++;
        }
        for (var fixture : List.of(ProjectionLedger.empty(), ledger)) {
            var m8 = m8Nbt(fixture.entries());
            var written = fixture.toNbt();
            assertEquals(m8, written, "NBT 相等");
            assertArrayEquals(bytes(m8), bytes(written), "位元組與 M8 的寫法相同");
            assertArrayEquals(bytes(m8), bytes(ProjectionLedger.fromNbt(m8).toNbt()), "讀進 M8 檔再寫出，位元組也相同");
        }
        assertEquals(List.of(Status.PENDING, Status.PENDING, Status.COMPLETE, Status.COMPLETE),
                ledger.entries().stream().map(Entry::status).toList(), "fixture：四個朝向、PENDING 與 COMPLETE");
    }

    // ---- 狀態轉換 ----

    /** SUPERSEDED 是終態：不能改回、不能原樣再寫、不能換 SupersededBy；之後的接管也不改它（接管鏈只增不刪，M9 spec 4.6）。 */
    @Test void supersededIsTerminal() {
        var ledger = takenOver(Status.COMPLETE);
        var superseded = ledger.find(OLD, U).orElseThrow();
        assertEquals(Status.SUPERSEDED, superseded.status(), "fixture");
        assertAll(
            () -> assertThrows(IllegalArgumentException.class, () -> ledger.with(old(Status.PENDING)), "SUPERSEDED→PENDING"),
            () -> assertThrows(IllegalArgumentException.class, () -> ledger.with(old(Status.COMPLETE)), "SUPERSEDED→COMPLETE"),
            () -> assertThrows(IllegalArgumentException.class, () -> ledger.with(superseded), "SUPERSEDED 原樣再寫"),
            () -> assertThrows(IllegalArgumentException.class, () -> ledger.with(old(Status.COMPLETE).superseded(STRANGER)), "換一個 SupersededBy"),
            () -> assertThrows(IllegalArgumentException.class, () -> ProjectionLedger.empty().with(old(Status.COMPLETE).superseded(NEW)), "新 key 不能直接寫 SUPERSEDED"),
            () -> assertThrows(IllegalArgumentException.class, () -> ledger.takeover(old(Status.COMPLETE)), "被接管的艙不能反過來接管"),
            () -> assertEquals(superseded, ledger.find(OLD, U).orElseThrow(), "被拒的寫入不改 ledger"));
        var again = ledger.takeover(at(LATER, U, POS, Direction.NORTH, Status.PENDING));
        assertAll(
            () -> assertEquals(superseded, again.find(OLD, U).orElseThrow(), "已是 SUPERSEDED 的列不改（SupersededBy 仍是 NEW）"),
            () -> assertEquals(Optional.of(LATER), again.find(NEW, U).orElseThrow().supersededBy(), "上一座新艙的 COMPLETE 被接管"),
            () -> assertEquals(Status.COMPLETE, again.find(LATER, U).orElseThrow().status()),
            () -> assertEquals(again, ProjectionLedger.fromNbt(again.toNbt()), "接管鏈照常往返"));
    }

    /**
     * 接管的合法轉換。ledger 層：被接管者 PENDING／COMPLETE→SUPERSEDED；本艙不在時追加 COMPLETE 於尾端（只有接管可以讓新 key 直接是 COMPLETE）、PENDING 原位前進、
     * COMPLETE 不改；同一位置兩座舊艙都被接管（plan T3 D8 (c)）；別的宇宙同座標、同座標不同朝向的列不動。權威層：一筆 checked 寫入，WRITTEN 帶本艙的 COMPLETE，
     * 磁碟是 schema 2；不合法的接管回 CORRUPT（不寫）或丟 IAE（caller 錯誤）。
     */
    @Test void takeoverWriteTransitions() throws Exception {
        var strangerRow = stranger();
        for (var oldStatus : List.of(Status.PENDING, Status.COMPLETE)) {
            var before = ProjectionLedger.empty().with(strangerRow).with(old(Status.PENDING));
            if (oldStatus == Status.COMPLETE) before = before.with(old(Status.COMPLETE));
            for (var selfStatus : List.of(Status.PENDING, Status.COMPLETE)) {
                assertEquals(List.of(strangerRow, old(oldStatus).superseded(NEW), fresh(Status.COMPLETE)), before.takeover(fresh(selfStatus)).entries(),
                        () -> "被接管者 " + oldStatus + "、傳入的本艙 " + selfStatus + "：追加 COMPLETE 於尾端");
            }
        }
        // 同一位置有兩座艙的非 SUPERSEDED 紀錄（M9 spec 4.1 的既有不唯一）：以 decode 建立，不經 with。spec 7.1 明文 decode 不拒絕這種情況，
        // T12 在 with 加「新 key 不得落在占用位置」之後仍建得出來（T3 審查 S-M1）。
        var withPending = ProjectionLedger.fromNbt(m8Nbt(List.of(old(Status.COMPLETE), fresh(Status.PENDING), strangerRow)));
        var withComplete = ProjectionLedger.fromNbt(m8Nbt(List.of(old(Status.COMPLETE), fresh(Status.COMPLETE), strangerRow)));
        var oldTwo = at(OLD_TWO, U, POS, Direction.NORTH, Status.PENDING);
        var two = ProjectionLedger.fromNbt(m8Nbt(List.of(old(Status.COMPLETE), oldTwo)));
        var otherUniverse = at(OLD_TWO, OTHER_U, POS, Direction.NORTH, Status.PENDING);
        var turned = at(STRANGER, U, POS, Direction.EAST, Status.PENDING);
        var neighbours = ProjectionLedger.empty().with(old(Status.PENDING)).with(otherUniverse).with(turned);
        assertAll(
            () -> assertEquals(List.of(old(Status.COMPLETE).superseded(NEW), fresh(Status.COMPLETE), strangerRow), withPending.takeover(fresh(Status.PENDING)).entries(),
                    "本艙已有 PENDING：原位前進為 COMPLETE"),
            () -> assertEquals(List.of(old(Status.COMPLETE).superseded(NEW), fresh(Status.COMPLETE), strangerRow), withComplete.takeover(fresh(Status.COMPLETE)).entries(),
                    "本艙已是 COMPLETE：不改"),
            () -> assertEquals(List.of(old(Status.COMPLETE).superseded(NEW), oldTwo.superseded(NEW), fresh(Status.COMPLETE)), two.takeover(fresh(Status.PENDING)).entries(),
                    "同一位置兩座舊艙都被接管"),
            () -> assertEquals(List.of(old(Status.PENDING).superseded(NEW), otherUniverse, turned, fresh(Status.COMPLETE)), neighbours.takeover(fresh(Status.PENDING)).entries(),
                    "別的宇宙同座標、同座標不同朝向都不是同一位置，不接管"),
            () -> assertThrows(IllegalArgumentException.class, () -> ProjectionLedger.empty().with(strangerRow).takeover(fresh(Status.PENDING)),
                    "同一位置沒有其他艙：不是接管"),
            () -> assertThrows(IllegalArgumentException.class, () -> withComplete.takeover(fresh(Status.COMPLETE)).takeover(fresh(Status.COMPLETE)),
                    "已接管過、同一位置只剩本艙：不是接管"),
            () -> assertThrows(IllegalArgumentException.class, () -> ProjectionLedger.empty().with(old(Status.PENDING))
                    .with(at(NEW, U, ELSEWHERE, Direction.NORTH, Status.PENDING)).takeover(fresh(Status.PENDING)), "本艙既有紀錄的位置不同"));

        // 權威層：一筆 checked 寫入。
        var save = save("takeover");
        var authorities = initialized(save);
        assertEquals(WriteResult.Status.WRITTEN, authorities.writeProjection(old(Status.PENDING)).status(), "fixture");
        assertEquals(WriteResult.Status.WRITTEN, authorities.writeProjection(old(Status.COMPLETE)).status(), "fixture");
        var result = authorities.writeTakeover(fresh(Status.PENDING));
        var disk = disk(save);
        assertAll(
            () -> assertEquals(WriteResult.Status.WRITTEN, result.status(), () -> result.toString()),
            () -> assertEquals(Optional.of(fresh(Status.COMPLETE)), result.entry(), "成功的結果只帶本艙的 COMPLETE"),
            () -> assertTrue(result.succeeded()),
            () -> assertEquals(2, disk.getInt("SchemaVersion"), "磁碟是 schema 2"),
            () -> assertEquals(List.of(old(Status.COMPLETE).superseded(NEW), fresh(Status.COMPLETE)), ProjectionLedger.fromNbt(disk).entries(), "讀回相同"),
            () -> assertEquals(ProjectionLedger.fromNbt(disk).entries(), authorities.confirmedProjections(), "已確認的內容就是接管後的內容"),
            () -> assertFalse(authorities.unconfirmed(Authority.PROJECTION_LEDGER)),
            () -> assertNoTemporaryFiles(save));
        byte[] afterTakeover = Files.readAllBytes(projectionFile(save));
        int readsAfterTakeover = reads.get();
        // 每一次寫入都在自己的子案裡執行，各自回報（T3 審查 S-M2／Q-M2）；「不寫檔、不嘗試寫入」在全部子案之後另外核。
        assertAll(
            () -> assertCorrupt(authorities.writeTakeover(old(Status.COMPLETE)), "被接管的舊艙不能反過來接管（本艙既有紀錄是 SUPERSEDED）"),
            () -> assertCorrupt(authorities.writeTakeover(at(LATER, U, POS, Direction.NORTH, Status.COMPLETE).superseded(NEW)), "傳入的本艙紀錄本身是 SUPERSEDED"),
            () -> assertThrows(IllegalArgumentException.class, () -> authorities.writeTakeover(fresh(Status.COMPLETE)),
                    "同一位置已沒有其他艙的非 SUPERSEDED 紀錄：caller 錯誤"),
            () -> assertThrows(IllegalArgumentException.class,
                    () -> authorities.writeTakeover(new Entry(LATER, U, DimensionRole.NETHER, POS, Direction.NORTH, Status.PENDING)), "本切片只有 OVERWORLD"));
        assertAll("被拒的接管",
            () -> assertArrayEquals(afterTakeover, Files.readAllBytes(projectionFile(save)), "被拒的接管不寫檔"),
            () -> assertEquals(readsAfterTakeover, reads.get(), "被拒的接管不嘗試寫入"),
            () -> assertFalse(authorities.unconfirmed(Authority.PROJECTION_LEDGER)));

        // 本艙在這個宇宙的紀錄在別的位置：CORRUPT，不寫。
        var movedSave = save("takeover-moved");
        var moved = initialized(movedSave);
        assertEquals(WriteResult.Status.WRITTEN, moved.writeProjection(old(Status.PENDING)).status(), "fixture");
        assertEquals(WriteResult.Status.WRITTEN, moved.writeProjection(at(NEW, U, ELSEWHERE, Direction.NORTH, Status.PENDING)).status(), "fixture");
        byte[] beforeMoved = Files.readAllBytes(projectionFile(movedSave));
        int readsBeforeMoved = reads.get();
        assertAll(() -> assertCorrupt(moved.writeTakeover(fresh(Status.PENDING)), "本艙既有紀錄的位置與接管的位置不符"));
        assertAll("位置不符的接管",
            () -> assertArrayEquals(beforeMoved, Files.readAllBytes(projectionFile(movedSave)), "不寫檔"),
            () -> assertEquals(readsBeforeMoved, reads.get(), "不嘗試寫入"));
    }

    /**
     * 一般寫入的新 key 不能直接是 COMPLETE（現行行為，回歸守門）；只有接管寫入可以。權威層的子案放在沒有任何艙占用的位置（{@link #FREE}），不替 T12 決定
     * 「新 key 直接 COMPLETE」（IAE）與「新 key 落在占用位置」（CORRUPT，[D-30]）同時成立時誰先判斷（T3 審查 S-M1）。
     */
    @Test void ordinaryNewKeyCompleteThrows() throws Exception {
        assertAll(
            () -> assertThrows(IllegalArgumentException.class, () -> ProjectionLedger.empty().with(fresh(Status.COMPLETE)), "ledger：新 key 直接 COMPLETE"),
            () -> assertThrows(IllegalArgumentException.class,
                    () -> ProjectionLedger.empty().with(old(Status.PENDING)).with(old(Status.COMPLETE)).with(fresh(Status.COMPLETE)), "同一位置有其他艙時也一樣"));
        var save = save("ordinary-new-complete");
        var authorities = initialized(save);
        assertEquals(WriteResult.Status.WRITTEN, authorities.writeProjection(old(Status.PENDING)).status(), "fixture（後面接管的對照用）");
        byte[] before = Files.readAllBytes(projectionFile(save));
        int readsBefore = reads.get();
        assertThrows(IllegalArgumentException.class, () -> authorities.writeProjection(at(LATER, U, FREE, Direction.NORTH, Status.COMPLETE)),
                "writeProjection：新 key 直接 COMPLETE（沒有被占用的位置）");
        assertArrayEquals(before, Files.readAllBytes(projectionFile(save)), "不寫檔");
        assertEquals(readsBefore, reads.get(), "不嘗試寫入");
        var takeover = authorities.writeTakeover(fresh(Status.PENDING));
        assertEquals(WriteResult.Status.WRITTEN, takeover.status(), () -> "對照：接管寫入可以讓新 key 直接是 COMPLETE：" + takeover);
        assertEquals(Optional.of(fresh(Status.COMPLETE)), authorities.projection(NEW, U).value());
    }

    /**
     * {@link CollapseAuthorities#writeProjection} 對 SUPERSEDED 的 key 一律回 CORRUPT（[D-30]），而且排在 UNCHANGED 之前：(1) 讀回的 SUPERSEDED 原樣再寫；
     * (2) 那個 key 的 PENDING／COMPLETE 版（不是 IAE）；(3) 新 key 的 SUPERSEDED（不是「新 key 只能 PENDING」的 IAE）。都不寫檔、不變成未確認。
     * <p>每一次寫入都在自己的子案裡執行，各自回報：某個子案丟例外時，其他子案的結果照樣看得到（T3 審查 S-M2／Q-M2）。「不寫檔、不嘗試寫入」在全部子案之後另外核。
     */
    @Test void writeOfSupersededKeyIsCorruptEvenWhenUnchanged() throws Exception {
        var save = save("superseded-key");
        var authorities = onDisk(save, takenOver(Status.COMPLETE).toNbt());
        byte[] before = Files.readAllBytes(projectionFile(save));
        int readsBefore = reads.get();
        var read = authorities.projection(OLD, U);
        assertEquals(Lookup.Status.FOUND, read.status(), "fixture：讀得到舊艙的列");
        var asRead = read.value().orElseThrow();
        assertEquals(Status.SUPERSEDED, asRead.status(), "fixture：舊艙的列已是 SUPERSEDED");
        assertAll(
            () -> assertCorrupt(authorities.writeProjection(asRead), "(1) 讀回的 SUPERSEDED 原樣再寫：CORRUPT，不是 UNCHANGED"),
            () -> assertCorrupt(authorities.writeProjection(old(Status.PENDING)), "(2) SUPERSEDED key 的 PENDING 版：CORRUPT，不是 IAE"),
            () -> assertCorrupt(authorities.writeProjection(old(Status.COMPLETE)), "(2) SUPERSEDED key 的 COMPLETE 版：CORRUPT，不是 IAE"),
            () -> assertCorrupt(authorities.writeProjection(new Entry(LATER, U, DimensionRole.OVERWORLD, POS, Direction.NORTH, Status.SUPERSEDED, Optional.of(NEW))),
                    "(3) 新 key 的 SUPERSEDED：CORRUPT，不是 IAE"),
            () -> assertEquals(WriteResult.Status.UNCHANGED, authorities.writeProjection(fresh(Status.COMPLETE)).status(), "對照：接管者的 COMPLETE 照舊 UNCHANGED"),
            () -> assertEquals(WriteResult.Status.ALREADY_COMPLETE, authorities.writeProjection(fresh(Status.PENDING)).status(),
                    "對照：接管者寫 PENDING 照舊 ALREADY_COMPLETE"));
        assertAll("全部子案之後",
            () -> assertArrayEquals(before, Files.readAllBytes(projectionFile(save)), "都不寫檔"),
            () -> assertEquals(readsBefore, reads.get(), "都不嘗試寫入"),
            () -> assertFalse(authorities.unconfirmed(Authority.PROJECTION_LEDGER), "不變成未確認"),
            () -> assertEquals(Optional.empty(), authorities.unhealthy(Authority.PROJECTION_LEDGER), "單次的 CORRUPT 不讓權威不健康"),
            () -> assertNoTemporaryFiles(save));
    }

    /**
     * 接管寫入的閘門與 {@code checkedWrite} 的結果分類（T3 審查 S-M3／Q-M1；比照 {@code CollapseAuthoritiesTest#unconfirmedProjectionPendingBlocksDecisionsUntilConverged}）：
     * <ul>
     * <li>(a) atomic move 完成、讀回失敗：WRITE_FAILED（{@code PROJECTION_FAILED}），roll-forward——權威未確認、{@code confirmedProjections()} 仍是接管前的內容、
     *     磁碟已是接管後的內容；</li>
     * <li>(b) 未確認期間再呼叫接管寫入：閘門回 UNCONFIRMED（{@code PROJECTION_FAILED}），不嘗試寫入；</li>
     * <li>(c) 退避到期收斂之後：權威確認，磁碟與已確認的內容都是 schema 2 的接管內容。</li>
     * </ul>
     */
    @Test void takeoverWriteFailedThenUnconfirmed() throws Exception {
        var save = save("takeover-write-failed");
        var authorities = initialized(save);
        assertEquals(WriteResult.Status.WRITTEN, authorities.writeProjection(old(Status.PENDING)).status(), "fixture");
        assertEquals(WriteResult.Status.WRITTEN, authorities.writeProjection(old(Status.COMPLETE)).status(), "fixture");
        var confirmedBefore = authorities.confirmedProjections();
        assertEquals(List.of(old(Status.COMPLETE)), confirmedBefore, "fixture：接管之前只有舊艙的 COMPLETE");
        var takenOver = List.of(old(Status.COMPLETE).superseded(NEW), fresh(Status.COMPLETE));

        failReadbackOnce = ProjectionLedger.FILE_NAME;
        var failed = authorities.writeTakeover(fresh(Status.PENDING));
        var diskAfterFailure = disk(save);
        assertAll("(a) WRITE_FAILED",
            () -> assertEquals(WriteResult.Status.WRITE_FAILED, failed.status(), () -> failed.toString()),
            () -> assertEquals(Optional.of(SealedReason.PROJECTION_FAILED), failed.sealedReason()),
            () -> assertEquals(Optional.empty(), failed.entry(), "失敗的結果不帶 entry"),
            () -> assertNull(failReadbackOnce, "fixture：注入的讀回失敗確實用掉了"),
            () -> assertTrue(authorities.unconfirmed(Authority.PROJECTION_LEDGER), "roll-forward：權威未確認"),
            () -> assertEquals(confirmedBefore, authorities.confirmedProjections(), "已確認的內容不變（未確認的接管不在其中）"),
            () -> assertEquals(2, diskAfterFailure.getInt("SchemaVersion"), "atomic move 已完成：磁碟是 schema 2"),
            () -> assertEquals(takenOver, ProjectionLedger.fromNbt(diskAfterFailure).entries(), "atomic move 已完成：磁碟是接管後的內容"));

        byte[] beforeRetry = Files.readAllBytes(projectionFile(save));
        int readsBeforeRetry = reads.get();
        assertAll("(b) 未確認期間",
            () -> {
                var again = authorities.writeTakeover(fresh(Status.PENDING));
                assertEquals(WriteResult.Status.UNCONFIRMED, again.status(), () -> again.toString());
                assertEquals(Optional.of(SealedReason.PROJECTION_FAILED), again.sealedReason());
            });
        assertAll("(b) 不嘗試寫入",
            () -> assertEquals(readsBeforeRetry, reads.get(), "閘門擋下：沒有讀寫"),
            () -> assertArrayEquals(beforeRetry, Files.readAllBytes(projectionFile(save)), "不寫檔"),
            () -> assertTrue(authorities.unconfirmed(Authority.PROJECTION_LEDGER), "仍未確認"));

        now[0] += CollapseBackoff.INITIAL_TICKS;
        authorities.convergeIfNeeded(Authority.PROJECTION_LEDGER);
        var diskAfterConverge = disk(save);
        assertAll("(c) 收斂之後",
            () -> assertFalse(authorities.unconfirmed(Authority.PROJECTION_LEDGER), "收斂確認"),
            () -> assertEquals(2, diskAfterConverge.getInt("SchemaVersion"), "磁碟是 schema 2"),
            () -> assertEquals(takenOver, ProjectionLedger.fromNbt(diskAfterConverge).entries(), "磁碟是接管後的內容"),
            () -> assertEquals(takenOver, authorities.confirmedProjections(), "已確認的內容就是接管後的內容"),
            () -> assertNoTemporaryFiles(save));
    }

    /**
     * 接管寫入在 ledger 已達 {@link ProjectionLedger#MAX_ENTRIES}、本艙要追加 COMPLETE 時回 CORRUPT，不丟例外、不寫檔（M9 spec 7.1 的上限）。對照：本艙已有 PENDING
     * （不是新 key）時，在上限照常接管。
     */
    @Test void takeoverAtCapacityReturnsCorrupt() throws Exception {
        int limit = ProjectionLedger.MAX_ENTRIES;
        var target = ProjectionLedgerTest.entry(7, Direction.SOUTH, Status.COMPLETE);
        var self = new Entry(NEW, target.universeId(), DimensionRole.OVERWORLD, target.controllerPos(), Direction.SOUTH, Status.PENDING);
        var rows = new NbtList();
        for (int seed = 0; seed < limit; seed++) rows.add(completeRow(seed));
        var full = new NbtCompound(); full.putInt("SchemaVersion", 1); full.put("Entries", rows);
        var save = save("takeover-full");
        var authorities = onDisk(save, full);
        byte[] before = Files.readAllBytes(projectionFile(save));
        int readsBefore = reads.get();
        var rejected = assertDoesNotThrow(() -> authorities.writeTakeover(self), "已達上限：不丟例外");
        assertAll(
            () -> assertCorrupt(rejected, "已達上限、本艙要追加 COMPLETE"),
            () -> assertArrayEquals(before, Files.readAllBytes(projectionFile(save)), "不寫檔"),
            () -> assertEquals(readsBefore, reads.get(), "不嘗試寫入"),
            () -> assertFalse(authorities.unconfirmed(Authority.PROJECTION_LEDGER), "不變成未確認"),
            () -> assertEquals(Optional.empty(), authorities.unhealthy(Authority.PROJECTION_LEDGER), "已滿不是不健康"),
            () -> assertEquals(limit, authorities.confirmedProjections().size()),
            () -> assertNoTemporaryFiles(save));

        var ownRows = new NbtList();
        for (int seed = 0; seed < limit - 1; seed++) ownRows.add(completeRow(seed));
        ownRows.add(onlyRow(ProjectionLedger.empty().with(self)));
        var ownFull = new NbtCompound(); ownFull.putInt("SchemaVersion", 1); ownFull.put("Entries", ownRows);
        var ownSave = save("takeover-full-own-pending");
        var own = onDisk(ownSave, ownFull);
        var accepted = own.writeTakeover(self);
        var disk = ProjectionLedger.fromNbt(disk(ownSave));
        assertAll(
            () -> assertEquals(WriteResult.Status.WRITTEN, accepted.status(), () -> "本艙已有 PENDING：不是新 key，在上限照常接管：" + accepted),
            () -> assertEquals(Optional.of(self.withStatus(Status.COMPLETE)), accepted.entry()),
            () -> assertEquals(limit, disk.entries().size(), "筆數不變"),
            () -> assertEquals(Optional.of(target.superseded(NEW)), disk.find(target.chamberUuid(), target.universeId())),
            () -> assertEquals(2, disk.schemaVersion()));
    }

    /**
     * M9 T12（plan [P-7]、spec 7.1、[D-30]）：一般寫入的新 key 落在其他艙的非 SUPERSEDED 紀錄的同一位置時，{@code writeProjection} 回 CORRUPT（{@code AUTHORITY_CORRUPT}），不寫檔、不嘗試寫入、
     * 不變成未確認、權威仍健康。對照：同一個 Controller 位置但朝向不同、別的宇宙的同座標，都不是同一位置，照常寫 PENDING；同一位置只剩 SUPERSEDED 與接管者自己時，別的艙的新 key
     * 仍落在接管者占用的位置。
     */
    @Test void newKeyAtOccupiedSiteIsCorrupt() throws Exception {
        var save = save("occupied-site");
        var authorities = initialized(save);
        assertEquals(WriteResult.Status.WRITTEN, authorities.writeProjection(old(Status.PENDING)).status(), "fixture：舊艙在 POS 的 PENDING");
        byte[] before = Files.readAllBytes(projectionFile(save));
        int readsBefore = reads.get();
        assertAll(
            () -> assertCorrupt(authorities.writeProjection(fresh(Status.PENDING)), "新 key 落在舊艙 PENDING 占用的位置"));
        assertAll("被拒的寫入",
            () -> assertArrayEquals(before, Files.readAllBytes(projectionFile(save)), "不寫檔"),
            () -> assertEquals(readsBefore, reads.get(), "不嘗試寫入"),
            () -> assertFalse(authorities.unconfirmed(Authority.PROJECTION_LEDGER), "不變成未確認"),
            () -> assertEquals(Optional.empty(), authorities.unhealthy(Authority.PROJECTION_LEDGER), "單次的 CORRUPT 不讓權威不健康"));
        assertAll("不是同一位置",
            () -> assertEquals(WriteResult.Status.WRITTEN, authorities.writeProjection(at(NEW, U, POS, Direction.EAST, Status.PENDING)).status(), "同座標不同朝向"),
            () -> assertEquals(WriteResult.Status.WRITTEN, authorities.writeProjection(at(LATER, OTHER_U, POS, Direction.NORTH, Status.PENDING)).status(), "別的宇宙的同座標"));

        var takenSave = save("occupied-site-taken-over");
        var taken = onDisk(takenSave, takenOver(Status.COMPLETE).toNbt());
        assertAll(() -> assertCorrupt(taken.writeProjection(at(LATER, U, POS, Direction.NORTH, Status.PENDING)), "被接管之後，同一位置由接管者占用"));
    }

    /** M9 T12（plan [P-7]、spec 7.1）：{@code ProjectionLedger.with} 的新 key 不得落在其他艙的非 SUPERSEDED 紀錄的同一位置（ledger 的不變量）；既有 key 的 PENDING→COMPLETE 不受影響。 */
    @Test void withRejectsNewKeyAtOccupiedSite() {
        var occupied = ProjectionLedger.empty().with(old(Status.PENDING));
        var shared = ProjectionLedger.fromNbt(m8Nbt(List.of(old(Status.PENDING), fresh(Status.PENDING))));
        assertAll(
            () -> assertThrows(IllegalArgumentException.class, () -> occupied.with(fresh(Status.PENDING)), "新 key 落在舊艙 PENDING 占用的位置"),
            () -> assertThrows(IllegalArgumentException.class, () -> occupied.with(old(Status.COMPLETE)).with(fresh(Status.PENDING)), "新 key 落在舊艙 COMPLETE 占用的位置"),
            () -> assertThrows(IllegalArgumentException.class, () -> takenOver(Status.COMPLETE).with(at(LATER, U, POS, Direction.NORTH, Status.PENDING)),
                    "被接管之後，同一位置由接管者占用"),
            () -> assertEquals(List.of(old(Status.PENDING), at(NEW, U, POS, Direction.EAST, Status.PENDING)),
                    occupied.with(at(NEW, U, POS, Direction.EAST, Status.PENDING)).entries(), "同座標不同朝向不是同一位置"),
            () -> assertEquals(List.of(old(Status.COMPLETE), fresh(Status.PENDING)), shared.with(old(Status.COMPLETE)).entries(),
                    "既有的不唯一位置（decode 建立）：既有 key 的 PENDING→COMPLETE 照舊"));
    }

    /**
     * M9 T12（spec 4.3 第 4 步、[D-42]、v1.2 技術席 T2-I1）：接管寫入的內容進了 ledger 的 {@code current}（WRITTEN、WRITE_FAILED）時設「（本艙, 宇宙）接管後還沒 checkpoint」的記號；
     * 寫入之前就被拒（閘門 UNCONFIRMED、前置判斷 CORRUPT）時不設。記號只在記憶體，清除之後就沒有。
     */
    @Test void takeoverMarkFollowsTheTakeoverContentInCurrent() throws Exception {
        var written = initialized(save("mark-written"));
        assertEquals(WriteResult.Status.WRITTEN, written.writeProjection(old(Status.PENDING)).status(), "fixture");
        assertFalse(written.takeoverUncheckpointed(NEW, U), "接管之前沒有記號");
        assertEquals(WriteResult.Status.WRITTEN, written.writeTakeover(fresh(Status.PENDING)).status(), "fixture：接管寫入");
        boolean markedAfterWritten = written.takeoverUncheckpointed(NEW, U);
        boolean otherUniverseUnmarked = !written.takeoverUncheckpointed(NEW, OTHER_U) && !written.takeoverUncheckpointed(OLD, U);
        written.clearTakeoverUncheckpointed(NEW, U);
        boolean clearedAfterClear = !written.takeoverUncheckpointed(NEW, U);

        var failedSave = save("mark-write-failed");
        var failed = initialized(failedSave);
        assertEquals(WriteResult.Status.WRITTEN, failed.writeProjection(old(Status.PENDING)).status(), "fixture");
        failReadbackOnce = ProjectionLedger.FILE_NAME;
        var failure = failed.writeTakeover(fresh(Status.PENDING));
        boolean markedAfterWriteFailed = failed.takeoverUncheckpointed(NEW, U);
        var gated = failed.writeTakeover(at(LATER, U, ELSEWHERE, Direction.NORTH, Status.PENDING));

        var fullRows = new NbtList();
        for (int seed = 0; seed < ProjectionLedger.MAX_ENTRIES; seed++) fullRows.add(completeRow(seed));
        var full = new NbtCompound(); full.putInt("SchemaVersion", 1); full.put("Entries", fullRows);
        var capped = onDisk(save("mark-capped"), full);
        var target = ProjectionLedgerTest.entry(7, Direction.SOUTH, Status.COMPLETE);
        var self = new Entry(NEW, target.universeId(), DimensionRole.OVERWORLD, target.controllerPos(), Direction.SOUTH, Status.PENDING);
        var rejected = capped.writeTakeover(self);

        // M9 T13 Step 0（T12 品質 M-5 (b)）：檔案在寫入前已消失（checkedWrite 的 markLost）→ CORRUPT，寫入之前被拒，不設記號；之後同一個權威照舊是 CORRUPT。
        var lostSave = save("mark-lost");
        var lost = initialized(lostSave);
        assertEquals(WriteResult.Status.WRITTEN, lost.writeProjection(old(Status.PENDING)).status(), "fixture");
        Files.delete(projectionFile(lostSave));
        var vanished = lost.writeTakeover(fresh(Status.PENDING));
        boolean markedAfterLost = lost.takeoverUncheckpointed(NEW, U);
        boolean fileStillAbsent = !Files.exists(projectionFile(lostSave));
        assertAll(
            () -> assertCorrupt(vanished, "檔案在寫入前已消失（markLost）：CORRUPT"),
            () -> assertFalse(markedAfterLost, "markLost（寫入之前被拒，current 沒有接管內容）：不設記號"),
            () -> assertTrue(fileStillAbsent, "遺失之後不重建"));
        assertAll(
            () -> assertTrue(markedAfterWritten, "WRITTEN：設記號"),
            () -> assertTrue(otherUniverseUnmarked, "只有（本艙, 這個宇宙）"),
            () -> assertTrue(clearedAfterClear, "清除之後沒有記號"),
            () -> assertEquals(WriteResult.Status.WRITE_FAILED, failure.status(), () -> failure.toString()),
            () -> assertTrue(markedAfterWriteFailed, "WRITE_FAILED（roll-forward，current 已含接管內容）：設記號"),
            () -> assertEquals(WriteResult.Status.UNCONFIRMED, gated.status(), () -> gated.toString()),
            () -> assertFalse(failed.takeoverUncheckpointed(LATER, U), "閘門 UNCONFIRMED（寫入之前被拒）：不設記號"),
            () -> assertCorrupt(rejected, "已達上限：前置判斷 CORRUPT"),
            () -> assertFalse(capped.takeoverUncheckpointed(NEW, target.universeId()), "前置判斷 CORRUPT（寫入之前被拒）：不設記號"));
    }

    // ---- fixtures ----

    private static Entry at(UUID chamber, UniverseId universe, BlockPos pos, Direction facing, Status status) {
        return new Entry(chamber, universe, DimensionRole.OVERWORLD, pos, facing, status);
    }

    private static Entry old(Status status) { return at(OLD, U, POS, Direction.NORTH, status); }

    private static Entry fresh(Status status) { return at(NEW, U, POS, Direction.NORTH, status); }

    private static Entry stranger() { return at(STRANGER, U, ELSEWHERE, Direction.EAST, Status.PENDING); }

    /** [別的位置的 PENDING, 舊艙（原本 {@code oldStatus}）SUPERSEDED(by NEW), NEW 的 COMPLETE]。 */
    private static ProjectionLedger takenOver(Status oldStatus) {
        var ledger = ProjectionLedger.empty().with(stranger()).with(old(Status.PENDING));
        if (oldStatus == Status.COMPLETE) ledger = ledger.with(old(Status.COMPLETE));
        return ledger.takeover(fresh(Status.PENDING));
    }

    /** M8 的寫法（M8 的 {@code ProjectionLedger.toNbt}）：每列依序 put 6 個鍵；root 先 SchemaVersion＝1 再 Entries。 */
    private static NbtCompound m8Nbt(List<Entry> entries) {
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
            list.add(row);
        }
        var root = new NbtCompound();
        root.putInt("SchemaVersion", 1);
        root.put("Entries", list);
        return root;
    }

    private static byte[] bytes(NbtCompound nbt) throws IOException {
        var out = new ByteArrayOutputStream();
        NbtIo.write(nbt, new DataOutputStream(out));
        return out.toByteArray();
    }

    private static NbtCompound row(NbtCompound nbt, int index) { return ((NbtList) nbt.get("Entries")).getCompound(index); }

    private static NbtCompound onlyRow(ProjectionLedger ledger) { return row(ledger.toNbt(), 0).copy(); }

    /** {@code ProjectionLedgerTest.entry(seed, SOUTH, COMPLETE)} 的一列（先 PENDING 再 COMPLETE）。 */
    private static NbtCompound completeRow(int seed) {
        return onlyRow(ProjectionLedger.empty().with(ProjectionLedgerTest.entry(seed, Direction.SOUTH, Status.PENDING))
                .with(ProjectionLedgerTest.entry(seed, Direction.SOUTH, Status.COMPLETE)));
    }

    private static void rejects(List<Executable> cases, String name, NbtCompound valid, Consumer<NbtCompound> mutation) {
        var mutated = valid.copy();
        mutation.accept(mutated);
        cases.add(() -> assertThrows(IllegalArgumentException.class, () -> ProjectionLedger.fromNbt(mutated), name));
    }

    private static void assertCorrupt(WriteResult result, String what) {
        assertAll(what,
            () -> assertEquals(WriteResult.Status.CORRUPT, result.status(), () -> result.toString()),
            () -> assertEquals(Optional.of(SealedReason.AUTHORITY_CORRUPT), result.sealedReason()),
            () -> assertEquals(Optional.empty(), result.entry()));
    }

    private Path save(String name) throws IOException { return Files.createDirectories(root.resolve(name)); }

    private static Path projectionFile(Path save) { return save.resolve("data").resolve(ProjectionLedger.FILE_NAME); }

    private static NbtCompound disk(Path save) throws IOException { return NbtIo.readCompressed(projectionFile(save), NbtSizeTracker.ofUnlimitedBytes()); }

    /** 權威：讀檔經計數的正式 readFile（{@link #failReadbackOnce} 可注入一次讀回失敗）；時鐘是 {@link #now}；catalog 不寫。 */
    private CollapseAuthorities authorities(Path save) {
        var catalog = new UniverseRegistryState();
        return new CollapseAuthorities(save, path -> {
            reads.incrementAndGet();
            if (failReadbackOnce != null && path.getFileName().toString().equals(failReadbackOnce)) {
                failReadbackOnce = null;
                throw new IOException("注入：atomic move 完成、讀回失敗");
            }
            return CheckedNbtFile.readFile(path);
        }, new CollapseAuthorities.CatalogPort() {
            @Override public UniverseRegistryState catalog() { return catalog; }
            @Override public void flush(UniverseRegistryState state) { throw new AssertionError("這個 test 不寫 catalog"); }
        }, () -> now[0]);
    }

    /** 全新存檔：初始化建立兩個空 ledger。 */
    private CollapseAuthorities initialized(Path save) {
        var authorities = authorities(save);
        assertTrue(authorities.initialize(SessionRecoveryState::new).succeeded(), "fixture：初始化成功");
        return authorities;
    }

    /** 既有存檔：先寫好 projection ledger 與空的 allocation ledger，以 schema 4 的 journal 初始化（兩個檔都必須存在）。 */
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

    private static void assertNoTemporaryFiles(Path save) throws IOException {
        var data = save.resolve("data");
        if (!Files.exists(data)) return;
        try (var files = Files.list(data)) { assertEquals(List.of(), files.filter(file -> file.toString().endsWith(".tmp")).toList()); }
    }
}
