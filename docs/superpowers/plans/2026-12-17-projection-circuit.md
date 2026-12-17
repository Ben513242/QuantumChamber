# 投影艙複製紅石電路＋A 沒電時投影艙不能出發：實作計畫

- 依據：spec v1.0 `docs/superpowers/specs/2026-12-17-projection-circuit-design.md`（下稱 spec）。範圍、字句、裁示與決定都以 spec 為準，本計畫只寫做法與驗證。
- 狀態：v0.2（2026-12-17）。v0.1 經一席審查（C0／I12／M14），全數處理，見文末「審查處理」。V06 的層依使用者 15:59 裁示改動（讀碼勘誤第 6 點）。
- 工作樹 `C:/Users/Ben/Documents/minecraft QuantumChamber/.worktrees/projection-circuit`，分支 `codex/projection-circuit`。git 指令加 `-c safe.directory="C:/Users/Ben/Documents/minecraft QuantumChamber"`，在工作樹目錄執行。
- 路徑記號：`P/`＝`src/main/java/dev/quantumchamber/`，`R/`＝`src/main/resources/`，`J/`＝`src/test/java/dev/quantumchamber/`，`G/`＝`src/testmod/java/dev/quantumchamber/gametest/`，`T/`＝`src/testmod/java/dev/quantumchamber/`，`S/`＝`scripts/verification/`。
- 共通規則（AGENTS）：
  - 逐檔 stage；每次 push 與手動 dispatch CI 之前先 `Get-Date`，避開 06:45～08:00；
  - 子代理不 commit，controller 審查之後逐檔 commit；
  - 正式類別名稱不可含 Probe；不改保護檔（`HomeClosure`、`HomeRootFence`、`HomeRootTickets`）與 M7 T4 的 testmod 檔；
  - 不放寬時限、不加 CI 段、不改 `build.yml`（要改先問使用者）；不新增存檔 schema；
  - 測試期間不讀 `run/`；不假造結果；
  - 每片結案紀錄 10 行以內，寫在本任務 note。

## 全域約束（照抄 spec）

- 複製只在 PENDING 的 FIRST_WRITE 回 `WRITTEN` 之後、同一個 tick、第一次出現的處置之後、checkpoint 之前；REPAIR 不複製（spec 3.1）。
- 來源是出發艙：舊候選列是 `origin()`，M8 列是 `entryEndpoint()`；同 XYZ、同朝向（spec 3.2）。
- 複製區依目的投影的 tier：tier 11 是夾層＋門前通道 435 格，tier 7 是 local −2..8 去掉本體 988 格（spec 3.3、D-12）。
- 元件 8 種；按鈕寫成沒按下；支撐規則、門格、複製區外、石頭（spec 3.4、3.5、D-1、D-2）。
- 不寫的格：別座艙投影的外框（COMPLETE、PENDING 都算）、目的地不可破壞、四種會通知鄰格的元件外擴 2 格的 chunk 不全是 FULL；支撐沒寫成時依附的元件不寫；支撐先寫（spec 3.6、D-3、D-11）。
- 寫完每個元件各更新一次；複製失敗只記 WARN（每個 session 一次），不封存（spec 3.7、3.8、D-5、D-6）。
- FIRST_WRITE 那一段的 checkpoint 用外框 11×11×11 的 chunk，tier 7 也一樣（spec 3.9、D-7）。
- 出發時：艙忙碌就靜默 REJECTED、不碰 A；A 已載入當場 `checkRoot(…, true)`；沒載入就開等待段（spec 4.1、D-10）。
- 等待段：B 的（世界、位置）為 key、每段新的隨機 SID、新 ticket type、`homeChunks`、計入 `reserveRootCoverage`；開段時記「檢查中」；A 判定 READY 之後被 M9 原因擋下時保留；200 ticks、B 停止要求 40 ticks、`/reload`、停服、checked ARMING、A 不合格、艙忙碌時結束（spec 4.1、4.5）。
- A 不合格與逾時設重試記號，其他不設（spec 4.4、D-9）。
- 提示：同步原因走 M9 管道（新的 `StartRejection` 類別），逾時由等待段的 owner 直接送；新 key `message.quantumchamber.depart.root_unpowered`、`root_disabled`、`root_invalid`（spec 4.3、D-8、D-13）。

## 讀碼勘誤（2026-12-17 寫 plan 與審查時重核）

前五點不改規則；第 6 點是使用者裁示；第 7 點是 spec 4.1 一句說明不成立。F1 在 spec 文末加修訂記下第 6～9 點。

1. **spec 3.2「原艙的世界可能是原版的主世界、地獄或終界」**：G2 plan 讀碼勘誤第 1 點已核，非主世界的出發一律被拒（`CandidateDoorInteraction:45`、`CollapseService:375`、`DestinationResolver:256`），投影只有 OVERWORLD。來源世界實際上只會是原版主世界（舊候選列）或宇宙的主世界（M8 列）。實作照 spec 從列的欄位取世界，不另加限制。
2. **`StartRejection` 送出的 key**：
   - 現在每一類帶一個 `M9Feedback.Message`，`key()` 已經存在（`P/chamber/StartRejection.java:28`）；
   - `send` 以 `M9Feedback.actionbar(player, Message)` 送出（`P/chamber/StartRejectionNotices.java:186-189`）；
   - `Message` 的 key 固定以 `message.quantumchamber.m9.` 開頭，不能表達 spec 4.3 沿用的 `m7.checking_root`、`m7.entry_unverified`、`m8.dead_chamber`。
   
   所以 `StartRejection` 改成帶完整的 translatable key。既有五類取 `Message.key()`，字句不變。
3. **chamber 套件不 import collapse**（`P/chamber/M7HomeFeedback.java:14`）：`RootStatus` → `StartRejection` 的對應寫在 collapse 套件的新類別裡。
4. **JUnit 沒有 populate tag**（`J/universe/Minecraft121RegistryLeafContractsTest.java:50`、`:602`）：按鈕的判定用 `getBlock() instanceof ButtonBlock`，不用 `BlockTags.BUTTONS`。
5. **紅石粉寫入之後讀回不會等於複製的狀態**：`RedstoneWireBlock.onBlockAdded` 會呼叫 `update`，當場重寫 POWER。所以「有沒有寫成」以 `setBlockState` 的回傳值，加上讀回 `isOf(state.getBlock())` 判斷。
6. **V06 的層（使用者 2026-12-17 15:59 裁示「改在 M7 段＋補 JUnit」，原文在 note）**：
   - 端到端放進 M7 ExploreTrip 段的既有案；
   - 另加 JUnit 驗 `CollapseTarget.ofExplore` 的來源世界是當站的世界。
7. **spec 4.1「票 FULL 時以 `scheduleBlockTick(B, Controller, 1)` 讓 B 下一個 tick 刷新」不成立**：
   - 同一個位置、同一種方塊的排程 tick 只排一次（`ChunkTickScheduler.scheduleTick`）；
   - B 的 Controller 隨時都排著 20 ticks 的定期刷新（`P/chamber/ChamberControllerBlock.java:172-176`、`:190-192`），所以 1 tick 的那個會被丟掉。
   
   實作不做這一步，靠 B 的定期刷新：A 載入之後最多 20 ticks 判定。玩家看得到的規則不變。
8. **載入票的等級**：spec 4.1 要求「讓它們成為 FULL」。用 radius 0（level 33，只到 FULL、不 tick），比照 `DESTINATION_TICKET`（`P/collapse/DestinationPreparer.java:48-51`），不用 `HomeRootTickets` 的 radius 2。radius 2 會讓 A 一直 tick，Controller 每 20 ticks 協調一次。A 的 load-sync 在 END_SERVER_TICK 處理（`P/chamber/ChamberControllerLoadSyncQueue.java:32`），不需要 A 的 chunk tick。
9. **spec 4.5「`/reload` 之後會再看到一次『正在檢查原艙…』」不一定成立**：同一類 200 ticks 內會被 `StartRejectionNotices.shouldSend` 去重。V10 不斷言這一句。

## Step 0（C1 開工時，controller 做，結果記在 note）

1. 重核本計畫引用的行號（`git grep -n`），不符就更正在 note：
   - `P/collapse/DestinationPreparer.java:254-326`、`:461-470`；`P/collapse/CollapseTarget.java:23-74`；`P/collapse/ProjectionWriter.java:64`；
   - `P/superposition/SuperpositionSessionManager.java:132-150`、`:254`、`:559-578`、`:584-599`；
   - `P/chamber/StartRejection.java`、`P/chamber/StartRejectionNotices.java:141-189`、`P/chamber/ChamberControllerBlock.java:45`、`:125-134`、`:172-192`；
   - `P/collapse/HomeRootTickets.java:28-90`（新票類別照它的生命週期寫法）；
   - `G/M10UniverseGameTests.java`：`openAdvanced`（`:492`）、`drops`（`:499`）、`cell`（`:577`）、`clearSite`（`:607`）、`sideways`（`:641`）、`completeElsewhere`（`:646`）。
2. grep 盤點，結果寫進 note：
   - 斷言投影剛出現時沒電的案例：`grep -rn` `WasPowered`、`wasPowered`、`isReceivingRedstonePower`、`entryPowered`、`ChamberState.INVALID`，範圍是 `G/` 與 M5 跨重啟鏈 `T/**/M5Collapse*Chain*.java`。電源在 Controller 正前方的 tier 7 fixture，複製之後投影一出現就有電；
   - 所有 `powerA=false`、`M7HomePassageSupport.Trip` 而實際從投影出發的案例（spec 9.2 的清單不保證完整），含跨重啟 phases；
   - 會走到 FIRST_WRITE 的 M7 段（C2 要本機跑）。
3. spec 標「plan Step0 核」的推論，plan 審查已用 javap 核過，結果照錄進 note：
   - `WorldChunk.setBlockState` 一定呼叫 `onBlockAdded`；紅石粉的 `onBlockAdded` 經 `updateOffsetNeighbors` 通知到外擴 2 格；
   - 預載範圍 min 側是本體 −3、max 側是 +4；
   - load-sync 在 END_SERVER_TICK 處理。

## C1：複製計畫（純函式）（低風險，一席審查）

### 改動

**`P/collapse/ProjectionCircuit.java`（新，純函式，不碰 server、不讀寫世界）**
- `static Set<BlockPos> region(ChamberFrame frame, ChamberTier tier)`：
  - tier 11：`ChamberTierGeometry.interlayerCells(frame)` ∪ `frontPassage(frame)`；
  - tier 7：local −2..8 的每一格，去掉本體（local 0..6），以 `ChamberSpaceCoordinates.block` 映射；
  - 迭代順序固定（x、y、z 由小到大），回不可改的 `LinkedHashSet`。
- `static Optional<BlockState> component(BlockState source)`：8 種元件回寫入狀態，其他回空。
  - 判定：`Blocks.LEVER`、`getBlock() instanceof ButtonBlock`（讀碼勘誤第 4 點）、`Blocks.REDSTONE_WIRE`、`Blocks.REPEATER`、`Blocks.COMPARATOR`、`Blocks.REDSTONE_TORCH`、`Blocks.REDSTONE_WALL_TORCH`、`Blocks.REDSTONE_BLOCK`、`Blocks.REDSTONE_LAMP`；
  - 按鈕回 `with(ButtonBlock.POWERED, false)`，其他原樣。
- `static Optional<BlockPos> supportOf(BlockPos pos, BlockState component)`：spec 3.5 第 1 點。
  - 紅石粉、中繼器、比較器、立式火把：`pos.down()`；
  - 牆上火把：`pos.offset(state.get(WallRedstoneTorchBlock.FACING).getOpposite())`；
  - 拉桿、按鈕：依 `WallMountedBlock.FACE`：`FLOOR` 是 `down`，`CEILING` 是 `up`，`WALL` 是 `offset(FACING.getOpposite())`；
  - 紅石塊、紅石燈：空。
- `static boolean notifiesNeighbors(BlockState component)`：紅石粉、兩種紅石火把、中繼器、比較器為真。
- `record Cell(BlockPos pos, BlockState state)`；`record Plan(List<Cell> supports, List<Cell> components)`。
- `static Plan plan(ChamberFrame frame, ChamberTier tier, Function<BlockPos, BlockState> source, Predicate<BlockPos> blocked, Predicate<BlockPos> notifyRangeLoaded)`：
  - 對 `region` 的每一格，`component(source.apply(pos))` 有值才是候選；
  - `blocked(pos)` 為真（別座艙投影、目的地不可破壞、超出高度、chunk 不是 FULL，由呼叫端組合）時不寫；
  - `notifiesNeighbors` 的元件另要 `notifyRangeLoaded(pos)`；
  - 支撐依 spec 3.5 第 2 點：
    - 在投影本身（`ChamberTierGeometry.owns(frame, tier, pos)`）且不是門格：不寫，元件可寫；
    - 是門格：元件不寫；
    - 在 `region` 且沒被 `blocked`：來源是紅石塊或紅石燈 → 照元件放進 `supports`；來源是其他元件 → 元件不寫（防禦）；其他 → `Blocks.STONE.getDefaultState()` 放進 `supports`；
    - 在 `region` 但被 `blocked`、或在 `region` 外：元件不寫；
  - 紅石塊、紅石燈一律放進 `supports`，其他元件放進 `components`；
  - 同一格只出現一次。一格同時是元件與另一元件的支撐時，以元件的身分出現一次；
  - 回傳的兩個清單都依 `region` 的迭代順序。
- 門格的判定需要 local 座標：在 `P/chamber/ChamberTierGeometry.java` 加 `public static BlockPos local(ChamberFrame frame, BlockPos pos)`，委派到既有的 private `toLocal`，不改行為。門格是 local `z==0 && 1<=x<=5 && 1<=y<=5`（和 `ProjectionWriter.targets` 的 `:217` 一致）。

### 測試

**JUnit `J/collapse/ProjectionCircuitTest.java`（新）**：`@BeforeAll` 照 `J/collapse/M10ProjectionTierTest.java` 的 `SharedConstants`＋`Bootstrap` 初始化。
- V01：
  - 四個朝向下，tier 7 是 988 格、tier 11 是 435 格；
  - 每一格都不是 `owns(frame, tier, pos)`；tier 11 的結果等於 `interlayerCells ∪ frontPassage`；
  - (3,7,0) 與 (3,6,−1) 在兩種 tier 的 region 裡；
  - **跨等級**（spec 3.3 的例子、D-12）：來源在外裝甲位置（例如 local (−2,3,3)）放合金，夾層 (−1,3,3) 放一支貼在它上面的拉桿（WALL，FACING 指向 +x）。tier 7 目的：拉桿照寫，(−2,3,3) 寫成石頭；tier 11 目的：拉桿照寫，(−2,3,3) 是擁有格，不寫石頭。
- V02：
  - `component`：8 種各回非空；`Blocks.OAK_BUTTON`、`Blocks.STONE_BUTTON` 回 `POWERED=false`；拉桿的 `POWERED=true` 保留；觀察者、箱子、投擲器、活塞、泥土、石頭回空；
  - `supportOf`：每種元件、拉桿與按鈕的三種 FACE 與四個朝向、牆上火把四個朝向；
  - `plan`（以 `Map<BlockPos, BlockState>` 當來源，其他格是空氣）：
    - 草上的紅石粉 → `supports` 有一格石頭、`components` 有紅石粉；
    - 鑽石磚上的紅石粉 → 支撐是石頭；
    - 紅石塊上的紅石粉 → 紅石塊在 `supports`、紅石粉在 `components`，沒有石頭；
    - 貼在 Controller（local (3,6,0)）前面的拉桿 → 只有拉桿，沒有支撐格；
    - 貼在門格的拉桿 → 不寫；
    - 支撐在 region 外的拉桿（tier 7 local (3,6,−2) 貼著 (3,6,−3)）→ 不寫；
    - `blocked` 包含支撐格 → 元件也不寫；`blocked` 包含元件格 → 不寫；
    - `notifyRangeLoaded` 為假 → 紅石粉不寫，拉桿照寫；
    - 箱子、泥土不出現在計畫裡；
    - 計畫裡沒有任何格在 `owns` 之內；
    - `supports` 的每一格都排在依附它的元件之前（兩個清單本來就分開，斷言依附的元件只出現在 `components`）。

### 驗證
- `.\gradlew.bat test --tests "dev.quantumchamber.collapse.ProjectionCircuitTest"` 之後全套 `.\gradlew.bat test`：0 失敗。
- 只新增純函式，不跑 GameTest、不跑 W10。

### 審查
一席：逐條對 spec 3.3～3.5、D-1、D-2、D-11、D-12；重點是支撐判定與四個朝向的映射。

## C2：複製器與目的地準備的接線（高風險，兩席審查＋定向負控）

### 改動

**`P/collapse/CollapseTarget.java`**
- record 加最後一個欄位 `RegistryKey<World> sourceWorld`（非 null）：
  - `of(view)`：`RegistryKey.of(RegistryKeys.WORLD, view.origin().worldKey())`；
  - `ofExplore(row)`：`RegistryKey.of(RegistryKeys.WORLD, row.entryEndpoint().worldKey())`；
  - 說明寫明：只在記憶體、由列的既有欄位推導，不寫進任何檔案（spec 第 5 節）。
- 其他 `new CollapseTarget(` 的呼叫者照補：JUnit `J/…/CollapseTargetTest.java:42`、`M7ExplorePassageDecisionTest.java:217`（testmod 沒有）。

**`P/collapse/ProjectionCircuitCopier.java`（新）**
- `static Result copy(ServerWorld source, ServerWorld destination, ChamberFrame frame, ChamberTier tier, ProjectionProtectionIndex index, UUID chamber, UniverseId universe)`，只在 server thread 呼叫，不往外丟例外。
- `record Result(int written, Optional<RuntimeException> failure)`。
- 步驟：
  1. 來源的外框（`ChamberTierGeometry.bounds(frame, ADVANCED)`）涵蓋的 chunk 有任何一個 `source.getChunkManager().getWorldChunk(x, z)==null`：回 failure（`IllegalStateException("來源艙的複製區沒有載入")`），不寫任何格。
  2. 讀來源用 `source.getBlockState(pos)`。chunk 都已確認 FULL，不會載入。
  3. `blocked(pos)` 為真的情況：
     - `destination.isOutOfHeightLimit(pos)`；
     - 目的地這一格的 chunk 不是 FULL；
     - `destination.getBlockState(pos).getHardness(destination, pos) < 0`；
     - `index.intersecting(destination.getRegistryKey(), new BlockBox(pos))` 有任何一筆不是（`chamber`、`universe`）本身。
  4. `notifyRangeLoaded(pos)`：`pos` 水平外擴 2 格涵蓋的 chunk 都 `getWorldChunk != null`。
  5. `ProjectionCircuit.plan(...)`。
  6. 依序寫 `supports`、再寫 `components`。每一格：
     - 先 `Clearable.clear(destination.getBlockEntity(pos))`；
     - 再 `destination.setBlockState(pos, state, ProjectionWriter.FLAGS)`；
     - 回傳 true、而且讀回 `isOf(state.getBlock())`，才算寫成（讀碼勘誤第 5 點）。
     - 寫元件之前，它的支撐若在 `supports` 裡卻沒寫成，這個元件跳過。用 `Set<BlockPos> failedSupports` 判斷。
  7. 穩定：對每一格寫成的元件呼叫 `destination.updateNeighbor(pos, state.getBlock(), pos)`，讓這一格自己收到一次原版的鄰格更新。
  8. 任何一步丟出 `RuntimeException`：停止，回已寫的格數與 failure。
- 不進 `authorizedMutation`（spec 3.6 第 3 點）；不記 log，由呼叫端以 session 記。

**`P/collapse/DestinationPreparer.java`**
- `project` 裡，`ProjectionArrival.arrive`（`:260-262`）之後、`stopped(first)` 之前加：
  - 條件：`mode == FIRST_WRITE && first.status() == WRITTEN`；
  - 取 `server.getWorld(target.sourceWorld())`；是 null 時視為複製失敗；
  - 呼叫 `ProjectionCircuitCopier.copy(...)`；
  - failure 存在時記 WARN（`CollapseService.LOG_MARKER`、`session=`、chamber、原因），以 `session.warnings` 加 `CollapseService.sideEffect` 去重（比照 `ProjectionArrival.savePlayers`）；
  - 寫成任何一格時記一則 INFO：`session`、`chamber`、寫入格數。
- checkpoint 的 chunk 集合（`:288` 的 `chunks`，`ready` 與 `save` 兩處都用它）：`mode == FIRST_WRITE` 時改用 `volumeChunks(frame, ChamberTier.ADVANCED)`，REPAIR 照舊 `volumeChunks(frame, size)`（spec D-7；這個集合仍是預載範圍的子集）。
- 類別說明與 `project` 的 Javadoc 補上這一步（spec 3.1、3.9）。

### 測試

**JUnit**
- `J/…/CollapseTargetTest.java`：`of(view)` 的 `sourceWorld` 是原艙世界，`ofExplore(row)` 的 `sourceWorld` 是當站的世界（讀碼勘誤第 6 點，V06 的 JUnit 部分）。
- `J/collapse/M10ProjectionTierTest.java:116`：只更新說明，寫明模板的夾層仍是空氣，複製另走一段（spec 9.4）。

**M5（新案放進既有的 `G/M10UniverseGameTests.java`）**
- 放這裡的理由：直接用它的 private helper，也不必改 `S/gates.ps1` 的 `$M5RunClasses`（`:418`、`:428-429`）與 `fabric.mod.json`。
- 依 `S/README.md`「新增 M5 GameTest」節與 `S/gates.ps1` 的 M5 規定寫：`begin` 是第一個動作、每案自己的 batch（前綴 `m5_universe_circuit_`）、`M5_UNIVERSE_CATALOG_DELTA`、收尾用 `releaseThenComplete` 或 `awaitConvergedThenComplete`。
- 每案寫明「防的風險」（照 spec 8.1）。
- `circuit_advanced_lever_powers_the_projection`（V03）：
  - 用 `openAdvanced`、`collapsedToUniverse`、`generatePreload`、`passageToUniverse`；
  - A 的電源改成夾層 (3,7,0) 一支開著的拉桿（FACE=FLOOR，支撐是 Controller），拿掉原本的紅石塊；另在 A 的夾層放一個裝了東西的箱子與一格泥土；
  - 準備完成之後：投影 (3,7,0) 是 `POWERED=true` 的拉桿；箱子與泥土的位置是空氣；預載範圍內沒有任何新的掉落物（`drops` 對所有物品計數為 0）；
  - 一位參與者過膜到 U、等 40 ticks 之後：投影 Controller 的 `WasPowered` 為真、比較器不是 0。
- `circuit_standard_copies_dust_on_stone`（V04）。tier 7 原艙，所有座標都是 local：
  - 來源（A 那邊；先清掉這些格附近的雜物）：
    - 紅石塊 (3,6,−2)；
    - 主線：紅石粉 (3,6,−1)，草 (3,5,−1)。紅石塊、粉、Controller 成一直線，粉指向 Controller；
    - 相鄰的兩格粉 (5,6,−1)、(6,6,−1)，草 (5,5,−1)、(6,5,−1)，不接到主線（(4,6,−1) 是空氣）；
    - 孤立的粉 (1,6,−1)，草 (1,5,−1)。
  - 目的地 U（RESOLVE 之後、寫入之前，比照 V09 的時點）：
    - 先 `clearSite`，讓複製區都是空氣；
    - (3,6,−2) 放一個裝了 5 顆鑽石的箱子；
    - (6,2,−2) 放一格羊毛（複製區但不會被複製）；
    - (1,5,−1) 放基岩。
  - 準備完成之後：
    - (3,6,−2) 是紅石塊，附近沒有鑽石的掉落物；
    - (3,5,−1)、(5,5,−1)、(6,5,−1) 是石頭；(3,6,−1)、(5,6,−1)、(6,6,−1) 是紅石粉；
    - (1,5,−1) 仍是基岩，(1,6,−1) 是空氣；
    - (6,2,−2) 仍是羊毛；
    - 預載範圍內沒有任何新的掉落物。
  - 過膜之後（等 40 ticks）：Controller 有電。
- `circuit_skips_another_chambers_projection`（V07）：
  - 目的投影是 tier 7（tier 11 的複製區落在自己的外框裡，碰到別座艙會直接 PROJECTION_CONFLICT）；
  - 在 U 先用 `sideways`／`completeElsewhere` 替另一個 chamber UUID 登記一筆 COMPLETE 投影。外框在本艙側邊偏移 7 格，蓋住本艙複製區 local x=8 那一面，但不和本艙 7×7×7 相交，所以衝突不成立；
  - 本艙來源在 local x=8 放元件，位置選在對方的非不變量格（對方 tier 7 的 interior），讓保護本身擋不住、只有索引檢查擋得住：一個紅石塊；另一支貼在 x=8 格上、位在 x=7 的拉桿（支撐被蓋住）；
  - 準備完成、旅程照常 PASSAGE_READY（沒有 SEALED）：x=8 的格沒有寫，x=7 的拉桿也沒有寫；預載範圍內沒有新的掉落物。

**M5（既有，改）**
- `G/M10UniverseGameTests.java` `m10_first_write_fills_the_outer_range`（`:117`，V09）：期望目標改成「(3,7,0) 是紅石塊（A 的 `ADVANCED_POWER` 被複製），其他夾層與門前通道是空氣」。`mismatches` 的期望由 `:515-520` 推出，加一個例外格。
- `G/M10UniverseGameTests.java` V10（`:272`，tier 7 舊投影的重訪）加 V05 的斷言：
  - 第一次出現之後，在投影把被複製的電源改掉：拿掉 (3,7,0) 的紅石塊，在另一個複製格放一支關著的拉桿；
  - 重訪（REPAIR）之後，兩格都維持改過的樣子。
  - 這和 spec V05 的「拉桿關掉、加一個紅石塊」等價，都在驗「玩家在投影改的電路保留」。F1 在 spec 文末記下。
- `G/M5UniverseProjectionGameTests.java:778`（FIRST_WRITE 的 checkpoint 斷言）：期望改成 `volumeChunks(frame, ADVANCED)` 的 chunk 集合（測試自己由 local −2..8 推）。
- `:934`、`:1002` 是 REPAIR 的 checkpoint，不改：它們剛好是「REPAIR 不複製、checkpoint 照舊」的回歸。
- Step0 盤點到的「投影剛出現時沒電」斷言：照新規則改。

**跨重啟（既有，改）**
- `T/…/M10AdvancedRecoveryChain.java` `:183-188` 的 `interlayerAllAirAtReady`：排除 (3,7,0)，並斷言它是紅石塊。`clearedOnDisk`（`:192-195`）的取樣格不含 (3,7,0)，不改。

**M7（Windows 段 ExploreTrip，既有，改）**
- `G/M7ExploreTripGameTests.java` `b_to_new_c_full_trip`（`:181`，V06 端到端）：
  - 從 B 出發之前，在 B 的複製區加一格紅石塊，不影響 B 原本的供電；
  - 到 C 之後，C 的同一個 local 格是紅石塊。

### 驗證（Tier 1＋受影響的段＋W10）

Windows 本機（工作樹根目錄，pwsh；先 `$env:GRADLE_OPTS='-Dorg.gradle.vfs.watch=false'`、`chcp.com 65001 > $null; [Console]::OutputEncoding=[Text.UTF8Encoding]::new($false)`）：
1. `.\gradlew.bat test`：全過。
2. `.\gradlew.bat build` 之後，`& ./scripts/verification/m6-ci-gametest.ps1 -VerifyOnly -Artifacts @(Get-ChildItem build/libs -Filter '*.jar' | ForEach-Object FullName)`。新增正式類別，先在本機擋 JAR 檢查。用 `&`，不用 `pwsh -File`。
3. `gates.ps1 -Mode GameTest -Label c2-default`、`gates.ps1 -Mode M5GameTest -Label c2-m5`：0 失敗。
4. M7 段：ExploreTrip，加上 Step0 盤點到會走 FIRST_WRITE 的段。指令是 `m7-ci-gametest.ps1 -Platform Windows -Segment <段> -ExpectedHead (git rev-parse HEAD) -OutputRoot .superpowers\verification\c2-<段>`。
5. `m5-collapse-probe.ps1 -Only advanced`（V15 的 chain）。
6. W10：`m5-collapse-probe.ps1 -Only w10`（塌縮流程有改動）。

定向負控（拋棄式改動，不 commit，結果記 note）：
- 複製器先寫元件、後寫支撐：V04 的「沒有新的掉落物」要紅（靠 (5,6,−1)、(6,6,−1) 相鄰、目的地支撐原本是空氣）；
- `blocked` 拿掉「別座艙投影」：V07 要紅；
- `blocked` 拿掉不可破壞的判定：V04 的基岩斷言要紅；
- 拿掉 `Clearable.clear`：V04 的「沒有鑽石的掉落物」要紅。

CI（push）：`windows-native` 與 Ubuntu `build` 都綠；`ci-results-check.ps1` 的下限照舊（只有新增案）。

### 審查
兩席並行：
- 規格席：逐條對 spec 第 3 節、D-3～D-7、D-11；
- 技術席：寫入順序與掉落、`onBlockAdded` 與 `updateNeighbor` 的實際行為、chunk 載入、checkpoint 集合、例外不外洩、`CollapseTarget` 的所有呼叫者。

## D1：出發時檢查 A（高風險，兩席審查＋定向負控）

### 改動

**`P/chamber/StartRejection.java`**
- 每一類改成帶完整的 translatable key（讀碼勘誤第 2 點）：建構子收 `String key`；既有五類傳 `M9Feedback.Message.X.key()`，`key()` 照舊回它。
- 新增六類（spec 4.3、D-13）：
  - `ROOT_CHECKING` → `message.quantumchamber.m7.checking_root`；
  - `ROOT_UNPOWERED` → `message.quantumchamber.depart.root_unpowered`；
  - `ROOT_DISABLED` → `message.quantumchamber.depart.root_disabled`；
  - `ROOT_INVALID` → `message.quantumchamber.depart.root_invalid`；
  - `ROOT_UNVERIFIED` → `message.quantumchamber.m7.entry_unverified`；
  - `ROOT_DESTROYED` → `message.quantumchamber.m8.dead_chamber`（防禦）。
- 拿掉 `message()`。全 repo 只有 `StartRejectionNotices.send` 與 `J/chamber/M9StartRejectionTest.java` 用到，一併改。

**`P/chamber/StartRejectionNotices.java`**：`send(PlayerEntity, StartRejection)` 的簽名不變（testmod `StartRejectionPromptSwitchMixin` 掛在這裡）。內容改成以 `category.key()` 送 actionbar：`player.sendMessage(Text.translatable(key), true)`，例外只記 DEBUG，比照 `M9Feedback.actionbar`。

**`R/assets/quantumchamber/lang/zh_tw.json`、`en_us.json`**：新增三個 key，字句照 spec 4.3。en_us：
- 「The origin chamber has no power; this projection chamber cannot depart.」
- 「The origin chamber is disabled; this projection chamber cannot depart.」
- 「The origin chamber's structure is incomplete; this projection chamber cannot depart.」

**`P/collapse/DepartureRootCheck.java`（新）**
- 生命週期比照 `HomeRootTickets.initialize`（`:28-45`）：
  - `SERVER_STARTED` 建立每個 server 的狀態；
  - `START_SERVER_TICK` 跑 `tick`；
  - `START_DATA_PACK_RELOAD` 與 `SERVER_STOPPING` 釋放全部；
  - `SERVER_STOPPED` 移除。
  - `initialize()` 在 `SuperpositionSessionManager.initialize` 裡、`HomeRootTickets.initialize()` 旁邊呼叫（`:254`）。
- ticket：`ChunkTicketType<UUID> TYPE = ChunkTicketType.create("quantumchamber_root_check", Comparator.comparing(UUID::toString))`，radius 0（讀碼勘誤第 8 點）。
- package-private `interface Backend { void add(ServerWorld, ChunkPos, UUID); void remove(ServerWorld, ChunkPos, UUID); }`，`NATIVE` 用 `addTicket`／`removeTicket`。`static void backendForTest(Backend)` 讓 testmod 同 package 的 fixture 換掉。生產程式只用 `NATIVE`。
- 等待段 `Episode`：
  - key `(RegistryKey<World> entryWorld, BlockPos entryPos)`；
  - 欄位：`sid`（隨機）、`ChamberOriginAuthority root`、`chunks`（`PassageTransferPolicy.homeChunks(new ChamberFrame(root.controllerPos(), root.facing()))`）、`ticketed`、`startTick`、`lastRequestTick`、`judged`、`List<UUID> requested`。
- `public enum Outcome { PROCEED, WAIT, REJECT }`；`public record Verdict(Outcome outcome, Optional<StartRejection> reason)`。
- `public static Verdict check(MinecraftServer server, ServerWorld entry, BlockPos entryPos, ChamberOriginAuthority root, List<UUID> requested)`：
  1. `var status = HomeEndpointAuthority.checkRoot(server, root, true)`；
  2. `READY`：有等待段時設 `judged=true`、更新 `lastRequestTick`；回 `PROCEED`；
  3. `UNKNOWN`：
     - 沒有等待段：開一段（`startTick=lastRequestTick=now`），試著取票：`CorridorPageManager.forServer(server).reserveRootCoverage(sid, overworld key, chunks)` 成功才加票，設 `ticketed=true`；回 `WAIT` 帶 `ROOT_CHECKING`；
     - 有等待段：更新 `lastRequestTick`；還沒 `ticketed` 時再試一次取票；回 `WAIT`，不帶原因；
  4. 其他：釋放等待段；回 `REJECT`，原因對應：`LOW`→`ROOT_UNPOWERED`、`DISABLED`→`ROOT_DISABLED`、`INVALID_STRUCTURE`→`ROOT_INVALID`、`IDENTITY_MISMATCH`→`ROOT_UNVERIFIED`、`DESTROYED`→`ROOT_DESTROYED`。
- `public static void release(MinecraftServer server, ServerWorld entry, BlockPos entryPos)`：
  - 沒有等待段時不做事；
  - 有就移除票、`releaseRootCoverage(sid)`、移除等待段；
  - 移除票丟出時，比照 `HomeRootTickets.Lease.close` 保留未清的 refs、下一個 tick 再試，記一則 WARN。
- 唯讀查詢（給 testmod 斷言）：`public static boolean waiting(MinecraftServer server, RegistryKey<World> entryWorld, BlockPos entryPos)`、`public static int tickets(MinecraftServer server)`（目前持有票的等待段數）。
- `tick(server)` 的判斷抽成純函式 `static Action next(int now, int startTick, int lastRequestTick, boolean judged)`，回 `KEEP`、`RELEASE_SILENT`、`TIMEOUT`：
  - `now - lastRequestTick > 40` → `RELEASE_SILENT`（spec 4.5）；
  - 否則 `!judged && now - startTick >= 200` → `TIMEOUT`；
  - 否則 `KEEP`。
- `TIMEOUT` 的處理：
  - 對 `requested` 中在線的玩家送 `M7HomeFeedback.actionbar(player, CHECK_TIMEOUT)`；
  - B 的 Controller 所在 chunk 已載入、方塊實體是 PROJECTION 時，`requireCandidateRetryLow()`；
  - 釋放。
- 不主動刷新 B（讀碼勘誤第 7 點）。
- 只在 server thread 使用。所有入口丟出的例外都接住，記 WARN（同一原因去重），讓 `startHome` 照舊收到結果；`check` 丟出時回 `WAIT`、不帶原因。

**`P/superposition/SuperpositionSessionManager.java`（只加呼叫點，不搬邏輯）**
- `startHome`（`:559-578`）在 `homeEntryCheck` 回非 null、`var chamber=…` 之後、`claimProvisional` 之前加：
  1. `if(globalChamberBusy(owner,chamber)) { DepartureRootCheck.release(owner,entry,controller.getPos()); return StartResult.REJECTED; }`
  2. `var root=DepartureRootCheck.check(owner,entry,controller.getPos(),check.root(),requested);`
     - `WAIT`：原因存在就 `startRejection.put(entry.getRegistryKey(),controller.getPos(),reason)`；回 REJECTED；
     - `REJECT`：`controller.requireCandidateRetryLow()`，再 `return rejected(entry,controller,reason)`；
     - `PROCEED`：往下照舊。
- 走到 checked ARMING（`admitted!=null`）之後，呼叫 `DepartureRootCheck.release(owner,entry,controller.getPos())`。
- `startHome` 的 Javadoc（`:543-558`）改寫：出發時檢查 A（spec 第 4 節），取代「不取 A 的票、不載入 A」的說法。

### 測試

**JUnit**
- `J/chamber/M9StartRejectionTest.java`：
  - `:41` 的「只有五類」改成十一類；
  - `:48` 起的 key 斷言：既有五類的 key 不變，新增六類的 key 照 spec 4.3。
- V11（新 `J/chamber/DepartureLangTest.java`，比照 `ExplorationLangTest`）：三個新 key 在兩份 locale 都有，zh_tw 字句照 spec 4.3。
- 新 `J/collapse/DepartureRootCheckTest.java`：`next` 的四個分支（40 ticks 邊界、200 ticks 邊界、`judged` 時不逾時、`KEEP`），以及 `RootStatus` → 原因的對應表。

**testmod fixture**
- 新 `T/collapse/DepartureRootCheckFixture.java`（同 package，比照 `T/collapse/HomeTicketFaultFixture.java`）：
  - `noLoad()`：換成「`add` 不加票」的 backend，讓 A 一直不 FULL；
  - `restore()`：換回 `NATIVE`；
  - 收尾由 test 的 hooks 呼叫 `restore()`。

**M7（Windows 段 ExploreEntry；`G/M7ExploreDepartureGameTests.java`）**
- 改寫 `projection_departure_skips_root_check`（`:105`）為兩案，名字照新規則，改名同步 `S/m7-inventory.json` 的 `windows.gametest`。
- `projection_departure_rejects_unready_root`（V08、V12）：A 已載入，依序 LOW、DISABLED、INVALID_STRUCTURE。每一輪：
  - 用 Controller 關門的人與艙內參與者都收到對應的 key 恰一則，不是「條件已齊，等待啟動。」。新 key 不是 `m9.` 開頭，會被 `Hud.of` 分到 `overlays()`，不在 `m9Overlays()`（`G/M5GameTestSupport.java:1627-1641`），斷言要用 `overlays()`；
  - 沒有 ARMING 列；下一次刷新起 B 比較器 3、`CandidateRetryRequiresLow` 為真；
  - 修好 A、親手開關門之後，同一步 checked ARMING（`requireArming`）；
  - V12：成功出發那一輪，`DepartureRootCheck.waiting(...)` 為假、`tickets(server)==0`，A 的 chunk 上沒有 `quantumchamber_root_check` 票（可用既有的 `ChunkTicketManagerTestAccessor`）。
- `projection_departure_loads_unloaded_root`（V09、V10）：
  - A 是真的蓋好的艙，放在 +4096：照 `G/M7ExploreCorridorGameTests.java:1222` 的 `HomeEntry(..., new BlockPos(4096,0,0), ...)`，先生成、供電或斷電、存檔、卸載。只登記 registry 的寫法，載入後 `checkRoot` 會判 IDENTITY_MISMATCH；
  - 每一輪以「A 未載入」開始：上一輪之後先等 A 的 `homeChunks` 都是 `getWorldChunk==null`；
  - 第 1 輪：關門 → 「正在檢查原艙…」恰一則、B 比較器 7；A 載入、下一次定期刷新之後出發成功；`waiting` 為假、`tickets==0`；
  - 第 2 輪：A 未載入而且 LOW → 載入後收到「原艙沒有供電，投影艙不能出發。」恰一則，之後 B 比較器 3；
  - 第 3 輪：`DepartureRootCheckFixture.noLoad()` → 200 ticks 之後「原艙檢查逾時，請稍後重試」恰一則、記號為真、`tickets==0`、`reserveRootCoverage` 已釋放（同一個 SID 再 reserve 會成功，或查 `SlotAllocator` 的 root coverage）；
  - 第 4 輪：等待中讓 B 斷電 → 40 ticks 內 `waiting` 為假、`tickets==0`，沒有提示、沒有記號；
  - 第 5 輪：等待中 `/reload` → `tickets==0`；B 仍在要求時開新的一段（`waiting` 為真）。不斷言再看到一次提示（讀碼勘誤第 9 點）；
  - 第 6 輪：A 未載入時，以 `ssm.claimProvisional(server, chamber, 隨機 SID)` 造出 busy → 關門：不開段（`waiting` 為假）、`tickets==0`；收尾 `cancelProvisional`。
- `G/M7HomeEntryGameTests.java` `entry_start_messages_follow_root_status`（`:459`）：改成三態都被拒、送新字句、之後 B 比較器 3（spec 9.1）。
- spec 9.1 其餘三案（`M7ExploreCorridorGameTests` `:1180`、`:1220`，`M7ExploreTripGameTests` `:443`、`:798`）照 spec 9.1 的「改成」欄改寫。`:1220` 在出發之後先等 A 卸載，再照舊測 HOME 檢查。
- spec 9.2 與 Step0 盤點到的 fixture：
  - `M7HomeCorridorGameTests.HomeEntry` 的 `powerA` 改成只控制出發之後要不要讓 A 斷電，出發前一律讓 A 有電且已載入；或者新增一個出發前供電的步驟。plan 執行時擇改動面較小的一個，在結案紀錄寫明；
  - `M7HomePassageSupport.Trip`：出發前讓 A 有電；
  - 之後需要 A 沒電的案例，在出發之後才斷電；
  - 跨重啟 phases：Step0 核過 A 沒電而出發的列，照同一原則改。
- V12 另由出發後立刻 `requireArming` 的既有案例承接（照舊通過）。
- 說明文字（spec 9.3 最後一點）跟著更新。

### 驗證（Tier 1＋受影響的段）
1. `.\gradlew.bat test`：全過。
2. `.\gradlew.bat build`＋JAR 檢查（同 C2 第 2 點）。
3. `gates.ps1 -Mode GameTest -Label d1-default`：0 失敗。
4. M7 全部 14 段：`HomeEntry`、`Trip` 被 13 個 M7 類別使用。段名以 `S/m7-inventory.json` 的 `gametestSegments` 為準：Main、Corridor、Select、Passage、HomeDoor、Entry、EntryTrip、ExploreSelect、ExploreDoor、ExploreTrip、ExploreEntry、PrepareWait、PrepareTimeout、SealRelease。`-OutputRoot` 放在工作樹內的 `.superpowers\verification\d1-<段>`。
5. 改到跨重啟 phase 時，`m7-home-native` 由合併前的重型 CI 承接，本機不重跑（AGENTS Tier 2）。
6. 不跑 W10：D1 不動塌縮流程與存檔。

定向負控（拋棄式改動，不 commit，結果記 note）：
- `check` 一律回 `PROCEED`：V08 要紅；
- `REJECT` 時不設重試記號：V08 的「下一次刷新起比較器 3」要紅；
- 拿掉「艙忙碌就停」：V10 第 6 輪（A 未載入時不開段、不取票）要紅；
- 新類別改成直接 actionbar、不經 `startRejection.put`：V08 的「用 Controller 關門的人收到原因」要紅。

CI（push）：`windows-native` 與 Ubuntu `build` 都綠。M7 段改名或新增案例時，`S/m7-inventory.json` 同步。`ci-results-check.ps1` 的下限只在刪測試時調。

### 審查
兩席並行：
- 規格席：逐條對 spec 第 4 節、D-8～D-10、D-13、第 9 節；
- 技術席：等待段的生命週期（冪等、額度、票的移除失敗、`/reload`、停服）、`startHome` 的次序、`StartRejectionNotices` 的同 tick 行為、重試記號的設與清、例外不外洩。

## F1：文件、版本、重型 CI、人工 smoke（一席審查）

1. 舊 spec 只在文末加修訂，指向本 spec 的對應節（spec 第 11 節的表）：
   - M5 spec `docs/superpowers/specs/2026-10-01-m5-collapse-passage-design.md`；
   - M7 spec `2026-11-13-m7-return-home-design.md`；
   - M8 spec `2026-12-06-m8-continuous-travel-design.md`；
   - M9 spec `2026-12-10-m9-chamber-polish-design.md`；
   - M10 spec `2026-12-15-m10-advanced-chamber-design.md`。
2. 本 spec 文末加修訂：讀碼勘誤第 6～9 點（V06 的層、`scheduleBlockTick`、載入票的等級、`/reload` 的提示），以及 V05 改用等價的改法。
3. README：照 spec 第 11 節最後的清單改（快速上手第 7 步、出發前要知道、M7、M8、M9、M10 各段）。另在 M10 段後新增一段「投影艙的紅石電路」，寫玩家看得到的規則與已知限制（spec 第 10 節）。
4. CHANGELOG 新版本段、`gradle.properties` 的 `mod_version`：版本號與發行與否先問使用者（AGENTS 紅線：Release、tag）。
5. AGENTS「目前接手入口」更新；交接檔第 7 節記結案。
6. 重型 CI：在分支手動 dispatch（`gh workflow run build.yml --ref codex/projection-circuit -f run_heavy_probes=true`），各 job 綠。dispatch 前 `Get-Date`。
7. 人工 smoke（spec 8.2）：先用 AskUserQuestion 問使用者要不要做、由誰做（代操作要另外授權）。
8. 合併 main、tag、Release、工作樹退役：一律先問使用者，給終稿。

## 自我檢查

- spec 每個驗收編號都有落點：
  - V01、V02：C1 JUnit；
  - V03、V04、V07：C2 新 M5 案；
  - V05：C2 改 M10 V10；
  - V06：C2 改 ExploreTrip，加 `CollapseTarget` JUnit（使用者裁示）；
  - V08～V10：D1 ExploreEntry；
  - V11：D1 JUnit；
  - V12：D1 V08 的斷言，加上既有案。
- spec 第 9 節的每一列都有處理：
  - 9.1：D1 改寫；
  - 9.2：D1 fixture；
  - 9.3：D1 Step0 核、說明更新；
  - 9.4：C2 改 M10 V09、V15、`:778` 的 checkpoint 斷言、到達即有電，以及 `M10ProjectionTierTest` 的說明。
- 保護檔、M7 T4 檔、`build.yml`、`S/gates.ps1` 都不改；不新增存檔欄位。
- 高風險片（C2、D1）兩席審查＋定向負控；低風險片（C1、F1）一席。

## 審查處理（v0.1 → v0.2，一席：C0／I12／M14）

| 編號 | 審查意見（摘要） | 處理 |
| --- | --- | --- |
| I-1 | JUnit 沒有 populate tag，`BlockTags.BUTTONS` 判不出按鈕 | 改用 `instanceof ButtonBlock`（讀碼勘誤第 4 點） |
| I-2 | 紅石粉寫入後讀回一定不等於複製的狀態 | 改用回傳值＋`isOf`（讀碼勘誤第 5 點） |
| I-3 | 新 M5 類別要改 `$M5RunClasses`；helper 是 private | 新案放進 `M10UniverseGameTests` |
| I-4 | `:934`、`:1002` 是 REPAIR 段，不該改 | 只改 `:778`，另兩處保留當回歸 |
| I-5 | 負控 1 要紅的條件沒寫 | V04 寫明目的地先清空、兩格相鄰的粉，負控只指定 V04 |
| I-6 | 負控 2 可能不會紅；V07 必須是 tier 7 | V07 的元件放在對方的非不變量格、目的地 tier 7 |
| I-7 | V10 逾時做不出來 | `DepartureRootCheck` 加 `Backend` 注入與唯讀查詢；testmod fixture |
| I-8 | V12「不取任何載入票」沒有斷言 | 加進 V08 成功那一輪 |
| I-9 | V01 少了跨等級 | C1 JUnit 加一案 |
| I-10 | radius 2 會讓 A 一直 tick | radius 0（讀碼勘誤第 8 點） |
| I-11 | `scheduleBlockTick(…, 1)` 不會生效 | 刪掉，靠定期刷新（讀碼勘誤第 7 點） |
| I-12 | 本機要跑的段不足；段名錯 | C2 跑 Step0 盤點到的段；D1 跑全部 14 段，段名更正 |
| M-1 | checkpoint 照 D-7 比較簡單 | 照 D-7：FIRST_WRITE 用 11×11×11，只改 `:778` |
| M-2 | +4096 的 A 要是真的艙 | V09、V10 照 `:1222` 的 `HomeEntry` |
| M-3 | 多輪要等 A 卸載 | 每輪開始前等 `homeChunks` 卸載 |
| M-4 | busy 用 `claimProvisional` 造 | V10 第 6 輪；A 未載入時做 |
| M-5 | `initialize` 的位置 | 改成 `SuperpositionSessionManager.initialize`（`:254`） |
| M-6 | `StartRejection` 的引用 | 更正（`key()` 已存在、測試 `:41`、`:48`） |
| M-7 | 新 key 在 HUD 歸在 `overlays()` | V08 寫明 |
| M-8 | V05、V06 和 spec 不同 | V05 等價改法記進 F1；V06 問使用者（讀碼勘誤第 6 點） |
| M-9 | `clearedOnDisk` 不用改 | 只改 `interlayerAllAirAtReady` |
| M-10 | V04 的配置自相矛盾 | 逐格寫出 local 座標 |
| M-11 | Step0 的 grep 範圍 | 擴大 |
| M-12 | `/reload` 後的提示會被去重 | 讀碼勘誤第 9 點；V10 不斷言 |
| M-13 | F1 沒有本 spec 的修訂；`M10ProjectionTierTest` 說明 | F1 第 2 點；C2 JUnit |
| M-14 | 加「拿掉 `Clearable.clear`」的負控 | C2 負控第 4 點 |
