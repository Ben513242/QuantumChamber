# G2 探險紀錄與世界辨認：實作計畫

- 依據：spec v1.0 `docs/superpowers/specs/2026-12-17-g2-exploration-log-design.md`（下稱 spec）。範圍、字句、裁示與決定都以 spec 為準，本計畫只寫做法與驗證。
- 狀態：v1.0（2026-12-17）。使用者 2026-12-17 同意「發行完接著寫 plan 開始 J1」。v0.1 經一席審查（C0／I5／M9），全數處理，見文末「審查處理」。
- 工作樹 `C:/Users/Ben/Documents/minecraft QuantumChamber/.worktrees/g2-exploration-log`，分支 `codex/g2-exploration-log`。git 指令加 `-c safe.directory="<工作樹>" -c safe.directory="C:/Users/Ben/Documents/minecraft QuantumChamber" -C "<工作樹>"`。
- 路徑記號：`P/`＝`src/main/java/dev/quantumchamber/`，`R/`＝`src/main/resources/`，`J/`＝`src/test/java/dev/quantumchamber/`，`G/`＝`src/testmod/java/dev/quantumchamber/gametest/`，`S/`＝`scripts/verification/`。
- 共通規則（AGENTS）：
  - 逐檔 stage；每次 push 與手動 dispatch CI 之前先 `Get-Date`，避開 06:45～08:00；
  - 正式類別名稱不可含 Probe；不改 T4 檔與保護檔；不放寬時限、不加 CI 段；測試期間不讀 `run/`；不假造結果；
  - 每片結案紀錄 10 行以內，寫在 G2 note；
  - Linux spec 6.2 已在發行分支落實（`0e36822`，見發行 note）。本分支在 Step 0 merge main 之後，Ubuntu `build` 與 `m7-validation` 的 Ubuntu 也擋合併，紅了要修。

## 全域約束（照抄 spec）

- NBT key `quantumchamber:exploration_journal`，`SchemaVersion` 1；不放進 `PlayerRecoveryCheckpoint`（spec 3.2）。
- 上限：`Universes` 4096 筆；`Name` 24、`Note` 100 個 code point（spec 3.2）。
- 字元規則：去頭尾空白；拒絕 `Character.isISOControl` 與 `§`；去空白之後是空字串就等於清除。編輯與 decode 都套用（spec 3.2）。
- 天數：主世界 `getTimeOfDay() / 24000 + 1`；排序用主世界 `getTime()`（spec 3.2、第 11 節第 2 題）。
- 記錄時點：兩個 `COMMITTED` 分支裡、`saveCrossedPlayerData` 之前；recorder 不讀 catalog、不往外丟例外（spec 3.3）。
- 短代號 `U-<AllocationOrdinal+1>`；n 重複時 `U-<n>-<UUID 前 4 個十六進位字元>`；接受 `U-7`、`u-7`、`7`、`U-7-ab12`（spec 3.4）。
- 指令只有 `/quantumchamber journal [頁]`、`name <代號> [名字…]`、`note <代號> [備註…]`；permission level 0；只限本人（`@Accessor("output")` 比身分）；回覆不廣播；一頁 8 筆（spec 3.5）。
- 成就：自訂 criterion `quantumchamber:exploration`，事件 `arrival`、`home`、`revisit`；每次事件都觸發；`announce_to_chat` 為 true（spec 3.6）。
- 字句照 spec 第 4 節，lang key 用 `message.quantumchamber.journal.*` 與 `advancements.quantumchamber.exploration.*`。

## 讀碼勘誤（2026-12-17 寫 plan 時重核，不改規則）

1. spec 第 2 節第 2 點「從原版地獄的原艙出發，會抵達那個宇宙的地獄（`CollapseTarget:51`）」不對。非主世界的出發一律被拒：
   - 選門時：`CandidateDoorInteraction:45`、`CollapseService:375`；
   - 解析目的地時：`DestinationResolver:256`；
   - 投影只有 OVERWORLD：`CollapseAuthorities:603,662`。
   
   catalog 的 schema2 雖然有三個 role 的 descriptor，玩家實際只會到達宇宙的主世界。這和 README「平行宇宙只有主世界」一致。3.4 表格的「宇宙的地獄或終界」那一列照做，當防禦，實際上不會出現。
2. spec 第 2 節第 5 點的 `HomePassage:1117-1118` 在 `transfer()` 裡。`commitCrossed`（`HomePassage:1128-1174`）裡的取法：
   - 出發地是 `current.entryEndpoint().universeId()`；
   - 目的地是 `current.explore()` 裡 `Destination.Universe` 的 `id()`。`commitCrossed` 目前沒有讀它，比照 `HomePassage:487`、`CollapseTarget.ofExplore` 的寫法。
3. spec 6.2「寫入沒有確認時不記：用既有的寫入失敗案」。既有的案有四個，本計畫都加斷言，不新增寫入失敗案：
   - M5（`M5UniversePassageGameTests`）：
     - `crossed_write_failure_pauses_the_passage_until_it_converges_then_expires`（`:758`，ROLL_FORWARD_PENDING）；
     - `crossed_write_rejected_still_shows_the_arrival_title_and_the_closed_message_at_the_expiry`（`:1187`，REJECTED）。
   - M7 回家：`M7HomeDoorGameTests.two_players_one_crosses_one_stays_riding_and_outsiders_never_cross`（`:894`）。HOME 列的 Crossed 寫入在 `:917` 被拒、在 `:940` 是 ROLL_FORWARD_PENDING。
   - M8 一般門：`M7ExploreDoorGameTests.general_transfer_rollback_sends_transfer_failed`（`:710`）。`failCrossed=1` 在 `:731`。
4. 原版 Yarn 1.21 的 `Criteria.register` 是 private；Fabric API 的 transitive access widener 把它開成 public，所以編譯時看得到（J3 審查 m1 更正）。自訂 criterion 仍用 `Registry.register(Registries.CRITERION, id, criterion)` 註冊：效果相同，也不依賴 access widener。
5. **J3 開工前要問使用者（玩家看得到的字）**：原版的成就分頁，標題就是根成就的標題（client `AdvancementTab` 取根的 `display.getTitle()`）。spec 第 4 節有「成就分頁：量子探險」，D-5 又定「分頁的根就是另一個世界」，兩者不能同時成立：分頁會顯示成「另一個世界」。J3 開工前用 AskUserQuestion 問：
   - 甲（建議）：根「量子探險」用同一個 `arrival` 條件，和「另一個世界」同時達成。根不跳通知、不公告，分頁標題是「量子探險」，根也不是達不到的。這仍是 spec 第 4 節的字，只是多一個 advancement 檔。
   - 乙：分頁標題就是「另一個世界」，不用「量子探險」這個 key。
   - 丙：多一個達不到、只當分頁標題的根。這個做法違反 D-5。

## Step 0（J1 開工時）

1. **先跟上 main**：發行第一版併進 main 之後，`git merge --no-ff origin/main` 到 `codex/g2-exploration-log`。不 rebase、不 force push。merge commit 會帶進 MIT、1.0.0 與 Ubuntu 必要檢查。衝突只會在 AGENTS 的入口段，手動合併兩邊的入口。
2. 重核本計畫引用的行號（`git grep -n`），不符就更正在 note：
   - 正式程式：`PassageService:293,346-391`、`HomePassage:1128-1174,1037,1067,224,2278`、`ServerPlayerRecoveryCheckpointMixin`；
   - M5 測試：`M5UniversePassageGameTests:202,230-241,758,786-791,1187`；
   - M7 測試：`M7HomeDoorGameTests:740,756,894,917,940`、`M7ExploreDoorGameTests:710,731`、`M7ExploreTripGameTests:136,180,253-273`；
   - 其他：`gates.ps1:420-447`、`S/README.md` 的「新增 M5 GameTest」節（約 `:140`）。
3. note 記：Linux spec 6.2 已在發行分支落實（`0e36822`），G2 的 push 照新的規則判讀。

## J1：紀錄、mixin、recorder 與兩個呼叫點（中風險，一席審查＋定向負控）

### 改動

**`P/exploration/ExplorationJournal.java`（新，純邏輯，不碰 server）**

```java
public record ExplorationJournal(List<UniverseEntry> universes, Optional<HomeEntry> home) {
    public static final String NBT_KEY = "quantumchamber:exploration_journal";
    public static final int SCHEMA_VERSION = 1, MAX_UNIVERSES = 4096, MAX_NAME = 24, MAX_NOTE = 100;
    public static final String FROM_ROOT = "ROOT";
    public static final ExplorationJournal EMPTY = new ExplorationJournal(List.of(), Optional.empty());

    public record UniverseEntry(UUID universe, long firstArrival, long lastArrival, int firstDay, int lastDay,
                                int arrivals, UUID lastSession, String lastFrom, Optional<String> name, Optional<String> note) {}
    public record HomeEntry(int returns, long firstReturn, long lastReturn, int firstDay, int lastDay, UUID lastSession) {}
    public enum Event { ARRIVAL, HOME, REVISIT }
    /** capped：宇宙數已達上限、這次沒有新增。journal 沒變時 events 也可能不是空的（到達照樣發生）。 */
    public record Update(ExplorationJournal journal, Set<Event> events, boolean capped) {}

    public static ExplorationJournal fromNbt(NbtElement raw);      // 損壞丟 IllegalArgumentException（訊息寫原因）
    public NbtCompound toNbt();
    public Update recordArrival(UUID universe, UUID session, String from, long time, int day);
    public Update recordHome(UUID session, long time, int day);
    public ExplorationJournal withName(UUID universe, Optional<String> name);   // universe 不在紀錄裡丟 IllegalArgumentException
    public ExplorationJournal withNote(UUID universe, Optional<String> note);
    public Optional<UniverseEntry> find(UUID universe);
    /** 字元規則：去頭尾空白；含 ISO 控制字元或 § 丟 IllegalArgumentException；超過 max 個 code point 丟；空字串回 empty。 */
    public static Optional<String> normalizeText(String raw, int maxCodePoints);
    public static int dayOf(long timeOfDay);   // floorDiv(timeOfDay, 24000) + 1，夾在 [1, Integer.MAX_VALUE]
}
```

規則（spec 3.2、3.3）：
- `recordArrival`：
  - 同一筆的 `lastSession` 等於 `session`：回原 journal、events 空。
  - 沒有那一筆、而且已有 4096 筆：journal 不變，`capped=true`，events `{ARRIVAL}`。
  - 沒有那一筆：新增 `arrivals=1`，初次＝最近＝`time`／`day`，events `{ARRIVAL}`。
  - 有那一筆：`arrivals+1`，更新最近抵達、`lastSession`、`lastFrom`，events `{ARRIVAL, REVISIT}`。
- `recordHome`：
  - `lastSession` 相同就不變；
  - 沒有 `Home` 就建立 `returns=1`；有就 `returns+1`，更新最近回家。
  - events `{HOME}`。
- decode 規則：
  - exact keys 白名單；`SchemaVersion==1`；型別要對；
  - `Universe` 不重複；`Arrivals`／`Returns` ≥ 1；天數 ≥ 1；筆數 ≤ 4096；
  - `Name`／`Note` 經 `normalizeText` 後必須等於原字串，而且不是空的；
  - 不檢查 `FirstDay` 與 `LastDay` 的大小關係。
- UUID 用 `NbtHelper.fromUuid`／`toUuid`（int array）。`LastFrom` 是字串：`"ROOT"`，或 `UUID.toString()`，decode 時驗證可解析。
- `universes` 保持插入順序；排序交給 J2 的顯示。

**`P/exploration/ExplorationJournalAccess.java`（新）＋`P/mixin/ServerPlayerExplorationJournalMixin.java`（新）**

照 `ServerPlayerRecoveryCheckpointMixin` 的前例。mixin 登記在 `R/quantumchamber.mixins.json` 的 `mixins` 陣列（`defaultRequire: 1`）。

```java
public interface ExplorationJournalAccess {
    /** 沒有 key 回 EMPTY；損壞丟 IllegalStateException（保留原始 NBT）。 */
    ExplorationJournal quantumchamber$getExplorationJournal();
    /** 只在 server thread；先讀一次，損壞時拒絕覆寫。 */
    void quantumchamber$setExplorationJournal(ExplorationJournal journal);
    Optional<NbtElement> quantumchamber$copyExplorationJournalRaw();
}

@Mixin(ServerPlayerEntity.class)
public abstract class ServerPlayerExplorationJournalMixin implements ExplorationJournalAccess {
    @Unique private NbtElement quantumchamber$rawExplorationJournal;
    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void quantumchamber$readJournal(NbtCompound nbt, CallbackInfo ci) {
        NbtElement raw = nbt.get(ExplorationJournal.NBT_KEY);
        quantumchamber$rawExplorationJournal = raw == null ? null : raw.copy();
    }
    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void quantumchamber$writeJournal(NbtCompound nbt, CallbackInfo ci) {
        if (quantumchamber$rawExplorationJournal != null) nbt.put(ExplorationJournal.NBT_KEY, quantumchamber$rawExplorationJournal.copy());
    }
    @Inject(method = "copyFrom", at = @At("TAIL"))
    private void quantumchamber$copyJournal(ServerPlayerEntity oldPlayer, boolean alive, CallbackInfo ci) {
        quantumchamber$rawExplorationJournal = ((ExplorationJournalAccess) oldPlayer).quantumchamber$copyExplorationJournalRaw().orElse(null);
    }
    // get／set／copy 照前例；get 失敗時包成 IllegalStateException("探險紀錄損壞，保留原始資料", e)
}
```

**`P/exploration/ExplorationRecorder.java`（新）**

```java
public final class ExplorationRecorder {
    /** M5 原艙通道的 COMMITTED：目的地取 current.collapse().destination() 的 Universe，出發地一律 ROOT。 */
    public static void passageCrossed(ServerPlayerEntity player, SessionRecoveryRecord current);
    /** M7／M8 的 COMMITTED：general 為真是前往下一個宇宙（目的地取 current.explore() 的 Destination.Universe，出發地 current.entryEndpoint().universeId()），為假是回家。 */
    public static void homeCrossed(ServerPlayerEntity player, HomeSessionRecord current, boolean general);
    // 兩者都委派給下面兩個 public 方法（J3 的 GameTest 在 dev.quantumchamber.gametest 套件，也直接呼叫它們）。
    public static void universeArrival(ServerPlayerEntity player, UUID session, UniverseId destination, Optional<UniverseId> from);
    public static void homeReturn(ServerPlayerEntity player, UUID session);
    public static void initialize();   // SERVER_STOPPED 時清空 WARN 去重表（比照 StartRejectionNotices）
}
```

- 從 session 列取目的地與出發地的動作也在 recorder 裡做，整個方法包在 `try { … } catch (RuntimeException e)` 裡。這樣呼叫點只有一行，任何取值錯誤都不外洩。
- 取目的地不是 `Universe` 時（照讀碼不應發生：`HomeSessionRecord:243` 讓 Source 列不開通道），只記 WARN。
- WARN 去重：
  - 鍵是（玩家 UUID, 原因）：損壞、capped、目的地缺、其他例外分開；
  - 用 `ConcurrentHashMap.newKeySet()`，第一次才記，帶 session 與原因；
  - `SERVER_STOPPED` 清空，整合伺服器重開世界之後會再記。
- 讀時間：`player.getServer().getOverworld()` 的 `getTime()` 與 `getTimeOfDay()`。
- 流程：`get` → `recordArrival`／`recordHome` → journal 有變才 `set`。`capped` 時記 WARN。
- J1 先不觸發成就：events 留給 J3 接。J1 的 recorder 只用 `Update.journal()` 與 `capped`。
- `QuantumSuperpositionMod.onInitialize` 加 `ExplorationRecorder.initialize()`。

**兩個呼叫點（大檔只加一行呼叫；`HomePassage` 有 2302 行）**
- `P/collapse/PassageService.java:355-358`（`crossed` 的 `COMMITTED`），在 `saveCrossedPlayerData` 之前加 `ExplorationRecorder.passageCrossed(player, current);`。
- `P/collapse/HomePassage.java:1149-1152`（`commitCrossed` 的 `COMMITTED`），在 `saveCrossedPlayerData` 之前加 `ExplorationRecorder.homeCrossed(player, current, state.general);`。
- 讀碼確認：
  - `state.general = selected && !homeSelected`（`:224`），M7 列與 M8 的 HOME 列都判成回家；
  - `EntryEndpoint` 建構時對 `universeId` 做 requireNonNull（`HomeSessionRecord:38-41`）。

### 測試

**JUnit `J/exploration/ExplorationJournalTest.java`（新）**，涵蓋 spec 6.1 第 1～3 點：
- 往返：空紀錄；一筆有名字與備註；有 Home；`LastFrom` 是 ROOT 與 UUID 兩種。
- 拒讀：
  - 多一個 key、少一個必要 key；`SchemaVersion` 2；`Arrivals` 是字串；
  - 重複 `Universe`；`Arrivals=0`；`FirstDay=0`；
  - `Name` 含 `§`、含 `\n`、頭尾有空白、是空字串、25 個字；4097 筆；
  - `LastFrom` 不是 ROOT 也不是 UUID。
- 接受：`LastDay < FirstDay`。
- `normalizeText`：
  - 24 與 25 個 code point（用代理對的字，例如 `😀`，驗證算的是 code point）；
  - 去頭尾空白；空白字串回 empty；`§` 與 `\u0007` 都丟例外。
- 規則：
  - 第一次到達的欄位與 `{ARRIVAL}`；第二次是不同 session，`arrivals=2`，events `{ARRIVAL, REVISIT}`，初次的欄位不變；
  - 同一 session 重放，journal 相等、events 空；
  - 4096 筆時新宇宙 `capped`，已有的照樣更新；
  - `recordHome` 第一次與第二次；同一 session 重放不變。
- `dayOf`：0→1、23999→1、24000→2、負數→1、極大值不溢位。

**GameTest**
- `G/ExplorationGameTestSupport.java`（新，package-private 的小工具）：
  - `static NbtCompound readPlayerFile(MinecraftServer server, UUID id)`：讀 `server.getSavePath(WorldSavePath.PLAYERDATA).resolve(id + ".dat")`，用 `NbtIo.readCompressed(path, NbtSizeTracker.ofUnlimitedBytes())`；檔案不存在回 null；
  - `static ExplorationJournal journalIn(NbtCompound playerFile)`：沒有 key 回 EMPTY；
  - `static ExplorationJournal journalOf(ServerPlayerEntity p)`：走 access 介面；
  - `static void injectRawJournal(ServerPlayerEntity p, NbtElement raw)`：`writeNbt` → 換掉 key → `readNbt`，並斷言前後位置相同。
    - 只給損壞案用，正式程式沒有寫入原始 NBT 的入口。
    - 對活玩家 `readNbt` 會重建背包、效果與 Brain，所以要在 fixture 建好玩家、還沒入艙與開 session 之前注入。
- M5（`G/M5UniversePassageGameTests.java`，在 M5 run 執行，兩個平台都跑）：
  - **到期案**（`:202`）：
    - 跨越前（`crossMidline` 之前）讀 P 的 `.dat`，紀錄裡沒有 U；
    - `appliedAt + 4` 那段斷言（`:231-241`）加三件事：
      1. P 的記憶體紀錄一筆，`arrivals=1`、`lastFrom=ROOT`；
      2. P 的 `.dat` 同一份檔裡，`Dimension` 是 U 的主世界 key，而且紀錄裡有 U、`Arrivals=1`（spec 6.2「落盤」）；
      3. B 的紀錄是 EMPTY。
  - **ROLL_FORWARD_PENDING 案**（`:758`）：
    - `:786-791` 加「P1 的紀錄沒有 U」；
    - 通道收斂、到期之後，再斷言一次仍沒有 U。這是 spec 9-2 的已知限制：收斂之後也不補記。
  - **REJECTED 案**（`:1187`）：跨越之後，紀錄沒有 U。
  - **損壞隔離（新案）**：
    - 案名 `passage_journal_failure_does_not_block_other_crossers_or_the_save`，batch `m5_universe_passage_journal_corrupt`，tickLimit 比照到期案的寫法估，不超過到期案的 45000。
    - 照 M5 run 的規定（`S/README.md` 的「新增 M5 GameTest」節、`gates.ps1:420-447`）：
      - `NativeCheckpointCases.begin`／`begin` 是第一個動作；
      - 收尾用 `releaseThenComplete` 或 `awaitConvergedThenComplete`；
      - 這一案的 `M5_UNIVERSE_CATALOG_DELTA` 是 1（新建一個 U），和前後案接得上；
      - 每案有自己的 batch。
    - 設定：
      - P、Q 兩位參與者。建好 P 之後、入艙之前，對 P `injectRawJournal`（`SchemaVersion: 99`）；
      - P 必須排在 `record.participants()` 的前面，因為 `PassageService:293` 照這個順序逐一處理，否則驗不到「其他參與者照常」；
      - 讓 P、Q 在同一個 tick 越過中線。
    - 斷言：
      - 兩人都在 U；
      - 兩人的 `.dat` 都已寫，`Dimension` 都是 U；
      - P 的 `.dat` 裡原始紀錄等於注入的 NBT；
      - Q 的紀錄有 U。
    - 這一案是 J1 的定向負控對象。
- default run（新類別 `G/ExplorationJournalGameTests.java`，batch 以 `exploration_` 開頭，兩個平台都跑；在 `src/testmod/resources/fabric.mod.json` 的 `fabric-gametest` 加這個類別）：
  - `journal_survives_death_respawn`：
    - 用 `ConnectedGameTestPlayer`，先 `set` 一份紀錄；
    - `server.getPlayerManager().respawnPlayer(player, false, Entity.RemovalReason.KILLED)`，新實體的紀錄相等；
    - 再 `respawnPlayer(newPlayer, true, Entity.RemovalReason.CHANGED_DIMENSION)` 覆蓋離開終界的路徑（前例在 `M7HomeSelectGameTests:1341`），紀錄仍相等；
    - 收尾照 `M6UniverseRespawnGameTests:226-233` 的做法，手動移除新實體；
  - `journal_round_trips_through_player_nbt`：`writeNbt` → 新的 `ServerPlayerEntity` `readNbt` → 相等（只驗 mixin 的讀寫）。
- M7（只在 Windows）：
  - `G/M7HomeDoorGameTests.java` 的 `home_arrival_requires_player_reclose_at_a`（`:740`，HomeDoor 段）：跨越之後（`:756` 之後），`home().returns()==1`；
  - `G/M7HomeDoorGameTests.java` 的 `two_players_one_crosses_one_stays_riding_and_outsiders_never_cross`（`:894`，HomeDoor 段）：
    - 第一位的 Crossed 寫入被拒（`:917`）與 ROLL_FORWARD_PENDING（`:940`）期間，始終沒有 `Home`；
    - 最後一起越過（ALL_CROSSED）時，第二位的 `Returns=1`；
  - `G/M7ExploreDoorGameTests.java` 的 `general_transfer_rollback_sends_transfer_failed`（`:710`，ExploreDoor 段）：甲在 `failCrossed=1`（`:731`）之後、寫入待確認期間，紀錄裡沒有目的宇宙；
  - `G/M7ExploreTripGameTests.java` 的 `b_to_new_c_full_trip`（`:180`，ExploreTrip 段）的 `crossFirst`（`:253-273`）：跨越之後，紀錄裡 C 那一筆的 `lastFrom` 等於 B 所在宇宙的 UUID 字串。`.dat` 的斷言照既有 `writes.onCrossedWrite` 的位置加：檔案已在 C 時，紀錄也有 C。

### 驗證（Tier 1＋受影響的段＋W10）

Windows 本機（工作樹根目錄，pwsh，先設 `GRADLE_OPTS` 與 UTF-8 console）：
1. `.\gradlew.bat test`：全過。
2. `.\gradlew.bat build` 之後，`& ./scripts/verification/m6-ci-gametest.ps1 -VerifyOnly -Artifacts @(Get-ChildItem build/libs -Filter '*.jar' | ForEach-Object FullName)`。這片新增正式類別，先在本機擋 JAR 檢查。用 `&`，不用 `pwsh -File`：陣列參數會被拆壞。
3. `gates.ps1 -Mode GameTest -Label j1-default`、`gates.ps1 -Mode M5GameTest -Label j1-m5`：0 失敗。
4. M7 段 HomeDoor、ExploreDoor、ExploreTrip：`m7-ci-gametest.ps1 -Platform Windows -Segment <段>`。`-OutputRoot` 用工作樹內的 `.superpowers\verification\...`；放在工作樹外會 `M6_OUTPUT_UNSAFE`。
5. W10：`m5-collapse-probe.ps1 -Only w10`（spec 5；AGENTS：塌縮流程的呼叫點有改動）。

定向負控（拋棄式改動，不 commit）：
- recorder 拿掉 try/catch：損壞隔離案要紅；
- `PassageService` 的呼叫移到 `saveCrossedPlayerData` 之後：到期案的 `.dat` 斷言要紅。

結果記在 note。

CI（push）：`windows-native` 與 Ubuntu `build` 都綠；`ci-results-check.ps1` 的 default、m5、junit 下限照舊（只有新增案，不調整）。

### 審查
一席：對 spec 3.2、3.3、第 5 節、6.1、6.2 逐條核；重點是例外不外洩、呼叫點在 `saveCrossedPlayerData` 之前、decode 的 fail-closed，以及 `copyFrom` 在死亡與離開終界時都帶過去。

## J2：短代號、指令、lang（低風險，一席審查）

### 改動
- `P/mixin/ServerCommandSourceAccessor.java`（新）：
  - `@Mixin(ServerCommandSource.class) public interface ServerCommandSourceAccessor { @Accessor("output") CommandOutput quantumchamber$output(); }`；
  - 登記在 mixins json；
  - 讀碼確認：Yarn 1.21 的欄位是 `private final CommandOutput output`，沒有 `getOutput()`。
- `P/exploration/UniverseShortCodes.java`（新）：
  - 純函式，JUnit 可測：
    ```java
    static Map<UUID, String> codes(Map<UUID, Long> ordinals);          // U-<n>；n 重複的兩邊都加 -<UUID 前 4 個十六進位字元>
    static Optional<UUID> resolve(String input, Map<UUID, String> codes); // 去空白、不分大小寫；接受 "U-7"、"u-7"、"7"、"U-7-ab12"；n 重複時裸 "U-7" 回 empty
    ```
    `codes` 的輸入一律是**整份 catalog**。只放紀錄裡有的宇宙會讓消歧後綴因人而異，違反 [Q2]「短代號全服一致」；`location` 也需要紀錄外宇宙的代號。
  - server 端：
    - `static Map<UUID, Long> catalogOrdinals(MinecraftServer)`：`UniverseRegistryState.get(server).records()`，鍵是 `definition().universeId().value()`，值是 `definition().allocationOrdinal()`。呼叫端接 `RuntimeException`（含 `requireHealthy` 的 `IllegalStateException`），回覆 `unavailable`；
    - `static Text location(ServerPlayerEntity player, Map<UUID, String> codes)`：
      - `SuperpositionWorld.KEY` → 量子走廊；
      - 否則用 `UniverseRoleResolver.resolve(server, key)`（`universe/UniverseRoleResolver:21-35`）取 role。vanilla key 是原本世界；catalog 裡的是代號（UniverseId 由 `findByWorldKey` 取）。地獄、終界都加註；
      - 沒有 role → 不在平行宇宙。
- `P/exploration/ExplorationCommands.java`（新）：
  - `public static void initialize()`：`CommandRegistrationCallback.EVENT.register(...)`。在 `QuantumSuperpositionMod.onInitialize` 加一行呼叫。
  - Brigadier 結構：
    ```
    literal("quantumchamber").then(literal("journal")
        .executes(c -> list(c, 1))
        .then(argument("page", IntegerArgumentType.integer(1)).executes(c -> list(c, getInteger(c, "page"))))
        .then(literal("name").then(argument("code", StringArgumentType.word())
            .executes(c -> edit(c, NAME, ""))
            .then(argument("text", StringArgumentType.greedyString()).executes(c -> edit(c, NAME, getString(c, "text"))))))
        .then(literal("note") … 同上，NOTE …))
    ```
  - 每個執行點都先過 `owner(source)`：
    - `player = source.getPlayer()`，是 null 就拒；
    - `((ServerCommandSourceAccessor) source).quantumchamber$output() != player` 也拒，回覆 `owner_only`。
  - 回覆：成功用 `source.sendFeedback(() -> text, false)`，失敗用 `source.sendError(text)`。兩者都不呼叫 `sendToOps`，不廣播。
    - 失敗改用 `sendError`，和 spec 3.5「一律用 sendFeedback」字面不同；意圖「不廣播」相同。這是 controller 的決定，J2 結案時記在 note。
    - `sendFeedback` 受 gamerule `sendCommandFeedback` 控制；這個規則關掉時，玩家看不到列表與成功訊息，錯誤訊息照常。這是原版行為的結果，J4 列進 README 已知限制，J2 結案時向使用者報告。
  - `list`：
    - 先讀紀錄，損壞就回 `corrupt`；再讀 catalog，讀不到就回 `unavailable`；
    - 依 `lastArrival` 由新到舊排序，一頁 8 筆；頁碼超過範圍時回最後一頁；
    - 第一行是 header（宇宙數、回家次數），接著 location，再來是各筆；
    - 每筆用 `entry_named` 或 `entry`，有備註再加一行 `note`；有 Home 時加一行 `home`；最後一行是 `page`；
    - 不在 catalog 的那一筆：代號位置顯示 `uncataloged`，次數照常；
    - `lastFrom`：ROOT 顯示「原本世界」，UUID 照 codes 顯示，找不到代號也顯示 `uncataloged`；
    - 沒有任何紀錄時回 `empty`。
  - `edit`：
    - `normalizeText` 失敗回 `invalid_text`；代號解析不到、或不在自己的紀錄裡，回 `not_found`；
    - 成功就 `set`，回 `named`／`name_cleared`／`noted`／`note_cleared`；
    - 玩家自取的文字用 `Text.literal` 包。
- lang（`R/assets/quantumchamber/lang/zh_tw.json`、`en_us.json`）：照 spec 第 4 節逐字。key：
  - `message.quantumchamber.journal.`：`header`、`location`、`entry_named`、`entry`、`note`、`home`；
  - 地點：`place.home_world`、`place.nether`、`place.end`、`place.corridor`、`place.other`；
  - 其他訊息：`uncataloged`、`page`、`empty`、`named`、`name_cleared`、`noted`、`note_cleared`、`not_found`、`invalid_text`、`owner_only`、`unavailable`、`corrupt`。

### 測試
- JUnit `J/exploration/UniverseShortCodesTest.java`：
  - 格式（ordinal 0 → `U-1`）；n 重複時兩邊都消歧，而且裸 `U-7` 解析不到；
  - 解析 `U-7`、`u-7`、` 7 `、`U-7-AB12`；
  - 拒絕 `U-`、`U-0x7`、`U-7-zz`、不存在的 n。
- 共通做法：
  - 執行：用 `ConnectedGameTestPlayer` 與 `server.getCommandManager().executeWithPrefix(source, "quantumchamber journal …")`；
  - 回覆：用 `drainOutbound(GameMessageS2CPacket.class)` 讀，比對翻譯 key 與參數。`sendError` 會包成 `Text.empty().append(msg).formatted(RED)`，key 在 siblings 裡，所以比對時要連 siblings 一起走訪。既有的 `textKey`（`G/M5GameTestSupport:1649`）只看 `getContent()`，要擴充或另寫；
  - 每案用獨立的 batch，避免同 batch 平行案子的廣播（加入訊息、成就公告）混進來。
- **default run 不能新增 catalog 列**：M4 boundary oracle（`G/M4GameTestBoundaryProbe:28-36,63-66`）要求 suite 結束時 catalog 不變。所以 default run 只測不需要 catalog 的部分。新類別 `G/ExplorationCommandGameTests.java`，batch 以 `exploration_command_` 開頭，在 testmod `fabric.mod.json` 登記。案例：
  - 空紀錄回 `empty`。
  - 分頁與排序：用 `set` 放 9 筆假紀錄（宇宙不在 catalog，都顯示 `uncataloged`）。第 1 頁 8 筆、第 2 頁 1 筆，頁碼對；依 `lastArrival` 由新到舊。
  - `not_found`：代號不在紀錄裡。
  - `invalid_text`：25 個字、含 `§`。正規化在解析代號之前檢查，所以不需要 catalog。
  - `corrupt`：紀錄損壞時，查看與取名都回 `corrupt`，原始 NBT 不變。
  - permission level 0 的玩家可以查看：`ConnectedGameTestPlayer` 預設不是 op，核 `player.hasPermissionLevel(1)` 為 false。
  - 只限本人：
    - 用 `A.getCommandSource().withLevel(2)` 執行 `execute as B run quantumchamber journal`（查看）。A 收到 `owner_only`，沒有收到 B 的 header 或 `empty`；
    - 用非玩家 output（`server.getCommandSource()`）執行 `execute as P run quantumchamber journal name U-1 x`。回覆是 `owner_only`，P 的紀錄不變；
    - 主控台直接執行 `quantumchamber journal`：回 `owner_only`。
  - 不廣播：
    - 另一位玩家 O 先 `server.getPlayerManager().addToOperators(O.getGameProfile())`，在 hooks 登記 `removeFromOperators`；
    - P 執行查看與一次失敗的取名之後，O 的 outbound 沒有 `chat.type.admin` 的訊息。只比對這個 key，其他聊天訊息不算。
- **M5 run（需要 catalog 的部分）**：P 跨越之後，紀錄與 catalog 都真的有 U。做法：
  - 優先加在到期案 P 跨越之後、到期之前的段落。前提是 P 的 fixture 能取得 `ConnectedGameTestPlayer` 來讀 outbound；
  - 取不到時，另開一個 M5 案（catalog 增量 1，照 J1 損壞隔離案的 M5 規定寫），並在 note 記錄理由。
  
  斷言：
  - 查看時 location 是 `U-<n>`，那一筆顯示代號、`lastFrom` 顯示「原本世界」；
  - 取名、清除名字、寫備註、清除備註，回覆的 key 與參數都對，記憶體裡的紀錄也跟著變；
  - 用小寫 `u-<n>` 與純數字 `<n>` 指名也成功。

### 驗證
`.\gradlew.bat test`、default 與 M5 GameTest、JAR 檢查（同 J1 第 2 步）。CI 兩平台都綠。一席審查：對 spec 3.4、3.5、第 4 節逐條核，重點是只限本人的情境與字句逐字。

## J3：criterion 與三個成就（低風險，一席審查；開工前先問勘誤第 5 點）

### 改動
- `P/exploration/ExplorationCriterion.java`（新）：
  ```java
  public final class ExplorationCriterion extends AbstractCriterion<ExplorationCriterion.Conditions> {
      public static final ExplorationCriterion INSTANCE = new ExplorationCriterion();
      public static void register() { Registry.register(Registries.CRITERION, Identifier.of("quantumchamber", "exploration"), INSTANCE); }
      public void trigger(ServerPlayerEntity player, ExplorationJournal.Event event) { trigger(player, c -> c.event() == event); }
      @Override public Codec<Conditions> getConditionsCodec() { return Conditions.CODEC; }
      public record Conditions(Optional<LootContextPredicate> player, ExplorationJournal.Event event) implements AbstractCriterion.Conditions {
          public static final Codec<Conditions> CODEC = RecordCodecBuilder.create(i -> i.group(
                  EntityPredicate.LOOT_CONTEXT_PREDICATE_CODEC.optionalFieldOf("player").forGetter(Conditions::player),
                  EVENT_CODEC.fieldOf("event").forGetter(Conditions::event)).apply(i, Conditions::new));
      }
  }
  ```
  - `EVENT_CODEC` 寫在 criterion 裡：`Codec.STRING.comapFlatMap`，接受小寫的 `arrival`、`home`、`revisit`。不讓純邏輯的 `ExplorationJournal.Event` 實作 MC 的 `StringIdentifiable`。
  - 類別與方法名稱照 Yarn 1.21 的 mapped jar 核對（`AbstractCriterion`、`EntityPredicate.LOOT_CONTEXT_PREDICATE_CODEC`）；名稱不符時照實際名稱改，並記在 note。
  - `QuantumSuperpositionMod.onInitialize` 加 `ExplorationCriterion.register()`。
- `ExplorationRecorder`：`set` 之後，對 `Update.events()` 每個事件呼叫 `ExplorationCriterion.INSTANCE.trigger`。
  - 同一 session 重放時 events 是空的，所以不觸發；
  - `capped` 時照樣觸發 `ARRIVAL`；
  - trigger 也在 try/catch 裡。
- advancement（`R/data/quantumchamber/advancement/exploration/`）：
  - `another_world.json`（根）：
    - `display`：icon `{"id": "quantumchamber:chamber_controller"}`，title／description 用 translate，`background: "minecraft:textures/gui/advancements/backgrounds/end.png"`，`frame: "task"`，`show_toast`、`announce_to_chat` 為 true；
    - criteria：`{"arrival": {"trigger": "quantumchamber:exploration", "conditions": {"event": "arrival"}}}`；
  - `safe_return.json`：`parent` 是根，條件 `home`。display：icon `{"id": "quantumchamber:quantum_bulkhead"}`，`frame: "task"`，`show_toast`、`announce_to_chat` 為 true；
  - `deja_vu.json`：`parent` 是根，條件 `revisit`。display：icon `{"id": "minecraft:recovery_compass"}`，其餘同上；
  - 都沒有 `rewards`。
  - 勘誤第 5 點：使用者 2026-12-17 選甲（原文在 G2 note「J3 開工前的裁示」）。多一個 `journal.json` 當分頁的根，標題「量子探險」，條件同樣是 `arrival`，`show_toast` 與 `announce_to_chat` 為 false；說明沿用「另一個世界」的字句（獨立 key）。「另一個世界」的 `parent` 是 `journal`，`background` 移到新的根；`safe_return` 與 `deja_vu` 的 `parent` 是 `another_world`。spec 文末加修訂，取代 D-5。
- lang：`advancements.quantumchamber.exploration.<another_world|safe_return|deja_vu>.title|description`，照 spec 第 4 節；分頁標題依勘誤第 5 點的裁示。

### 測試
- default run `G/ExplorationJournalGameTests.java` 加：
  - `recorder_grants_each_advancement_on_its_event`：
    - 直接對同一位玩家呼叫 `ExplorationRecorder.universeArrival` 兩次（兩個不同 session、同一個宇宙），再呼叫 `homeReturn` 一次；
    - 三個成就都 `isDone()`；
    - 成就以 `server.getAdvancementLoader().get(Identifier)` 取，進度看 `player.getAdvancementTracker().getProgress(entry)`；
  - 同一 session 重放不觸發：先 `/advancement revoke`，再用同一 session 呼叫，成就仍未達成。
- M5 到期案加斷言：P 的「另一個世界」已達成；B 的沒有。
- M7 HomeDoor 那一案加斷言：「平安回家」已達成。

### 驗證
`.\gradlew.bat test`、default 與 M5 GameTest、HomeDoor 段、JAR 檢查。CI 兩平台都綠。一席審查：對 spec 3.6 與第 4 節。

## J4：README、重型 CI、人工 smoke（一席審查）

- README：
  - 玩家段的「出發前要知道」，把「目前沒有到訪紀錄，宇宙也沒有名稱」換成探險紀錄的用法（3～5 行）；
  - 開發狀態區加 G2 段：指令、成就、已知限制。已知限制照 spec 第 9 節，含第 3 點降版。
- CHANGELOG：加下一版的段落，版本號留給發行時問使用者，先寫「未發行」。
- 已知限制再加一條：gamerule `sendCommandFeedback` 關掉時，`journal` 的列表與成功訊息看不到（J2 的決定）。
- 合併前：在分支上 dispatch 重型 CI，各 job 都綠（含 `m7-validation` 的 Ubuntu 與 Ubuntu `build`）。合併前的要求照 AGENTS，不另外在 Linux 測試機跑。
- 人工 smoke（spec 6.3）：要不要由 Claude 代操作，另外問使用者。
- 結案：note 的 J1～J4 結案各 10 行以內；AGENTS 入口更新。合併 main、打 tag、退役工作樹都另外問使用者。

## 自我檢查（寫 plan 時）

- spec 覆蓋：
  - 3.1 的元件：J1 的 Journal、Access、mixin、Recorder；J2 的 ShortCodes、Commands；J3 的 Criterion；
  - 3.2 → J1；3.3 → J1（呼叫點與 recorder）；3.4、3.5 → J2；3.6 → J3；第 4 節 → J2、J3；
  - 第 5 節 → J1 的 W10 與 J4 的 README；6.1 → J1、J2 的 JUnit；6.2 → J1～J3 的 GameTest；6.3 → J4；
  - V1 → J1；V2 → J2；V3 → J3；V4 → J1 的損壞隔離案；V5 → J4；V6 → 每片的 JAR 檢查。
- 名稱一致：
  - `ExplorationJournal.Event` 給 J1 的 `Update` 與 J3 的 criterion 共用；
  - `passageCrossed`／`homeCrossed`（呼叫點用）與 `universeArrival`／`homeReturn`（public，J3 測試用）都在 J1 定義。

## 審查處理（v0.1 → v1.0，一席：C0／I5／M9）

- I1：default run 不能新增 catalog 列（M4 boundary oracle）。default run 只測不需要 catalog 的部分；取名、備註、代號與目前位置移到 M5 run。刪掉「沒有就只測 uncataloged」的備援。
- I2：勘誤第 3 點改正：M7 HomeDoor 與 M7 ExploreDoor 各有一個寫入失敗案。J1 加兩處斷言，驗證加 ExploreDoor 段。
- I3：損壞隔離案寫明 M5 run 的規定：`begin`／收尾、catalog 增量 1、獨立 batch，以及參與者順序（`PassageService:293`）。
- I4：指令測試改寫：
  - 不廣播：先加 op，只比對 `chat.type.admin`，每案獨立 batch；
  - `/execute as` 改用查看，並驗非玩家 output；
  - `sendError` 的 key 在 siblings 裡。
- I5：短代號一律由整份 catalog 算；n 重複時裸代號解析不到。
- M1：Ubuntu 規則從 Step 0 merge 之後才適用；J4 不加 Linux 測試機的合併前驗證。
- M2：取目的地與出發地的動作移進 recorder（`passageCrossed`／`homeCrossed`），`HomePassage` 只加一行。
- M3：`sendError` 記成 controller 的決定；`sendCommandFeedback` 列進已知限制。
- M4：WARN 去重的鍵改成（玩家, 原因），`SERVER_STOPPED` 清空。
- M5：`location` 重用 `UniverseRoleResolver`；catalog 讀取改接 `RuntimeException`。
- M6：`injectRawJournal` 在入艙之前做。
- M7：死亡重生案照前例移除新實體，並加離開終界的路徑。
- M8：勘誤第 5 點的提問加甲案（同條件的根），並列為建議。
- M9：`EVENT_CODEC` 改在 criterion 用 `comapFlatMap`；補兩個子成就的 display。
