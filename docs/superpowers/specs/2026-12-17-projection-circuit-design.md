# 投影艙複製紅石電路＋A 沒電時投影艙不能出發：設計

- 版本：v1.0（2026-12-17 15:34 使用者確認採用，原文在本任務 note「spec 確認」節）。
  - v0.1 經一席審查（C0／I4／M10），v0.2 全數處理；v0.2 另依唯讀盤點補第 9 節，並改了 A 沒載入時的做法（第 4.1 節、D-10）。
  - v0.2 經同一席窄範圍複審（C0／I2／M11），v0.3 全數處理。
  - 使用者確認 v0.3（含第 12 節的 10 項決定），定為 v1.0，內容與 v0.3 相同。
  - 處理對照見文末「審查處理」。
  - 文末另有「實作後修訂（2026-12-17）」：實作時讀碼勘誤、驗收落點與規則補充，正文與版本號不動。
- 依據：
  - 使用者裁示原文在 G2 note `docs/implementation-notes/2026-12-17-g2-exploration-log.md` 的兩節：「下一個任務的裁示：投影艙複製紅石電路」與「下一個任務的追加裁示：A 沒電時的出發規則」。
  - 本任務的設計裁示原文在本任務 note `docs/implementation-notes/2026-12-17-projection-circuit.md` 的「設計裁示」節。
- 讀碼基準：分支 `codex/projection-circuit` 的 `2118c1b`（程式與 main `8c0ec13` 相同）。

## 0. 來源標記

- [R1]～[R4]：G2 note「下一個任務的裁示」4 題。
  - [R1]：兩端供電不變，複製電路。
  - [R2]：紅石元件＋支撐方塊；高階艙是夾層與門前通道，7×7×7 是本體外 2 格內；泥土、草與箱子等容器不複製。
  - [R3]：只在投影第一次出現時複製；之後玩家在投影改的電路保留，重訪不覆蓋；已存在的投影不補。
  - [R4]：G2 做完再開（已滿足）。
- [R5]：G2 note「追加裁示」：A 沒電或停用時投影艙都不能出發，取代 M8 第 9 題。
- [P1]～[P3]：本任務 note「設計裁示」3 題（2026-12-17 14:59）。
  - [P1]：從出發的那座艙複製。
  - [P2]：A 的條件和點回家門時一樣；被拒之後要親手開關一次門才會再檢查（選項說明）。
  - [P3]：元件照原樣，支撐寫成石頭。
- [M7-12-01]：M7 note 2026-12-01 第 2 題（原艙檢查被拒「要玩家重新開關門才重試」），M8 spec `:839` 引用。[P2] 的選項說明與它一致。
- [D-n]：controller 的技術決定，理由在第 7 節，使用者需要知道的整理在第 12 節。
- [T]：讀碼事實，附 `檔案:行號`。
- 「推論」：讀碼推得、未以測試或執行證實；標「plan Step0 核」的要在 plan 開頭核對。

## 1. 範圍

### 1.1 要做

1. **電路複製**：投影艙第一次出現時，把出發那座艙外圍的紅石元件與它們的支撐，複製到投影艙外圍的同一個相對位置，拉桿的開關狀態照原樣。所以到達時投影艙就有電（[R1]、[R2]、[P1]、[P3]）。
2. **從投影艙出發時檢查 A**：關門出發時檢查原艙 A。A 沒載入時先暫時載入。A 不符合點回家門的條件（有電、已啟用、結構完整、沒被拆除）就不出發，並提示原因（[R5]、[P2]）。

### 1.2 不做

- 已存在的投影補電路；重訪時同步電路（[R3]）。
- 複製元件清單以外的方塊（第 3.4 節）：容器、觀察者、活塞、壓力板等。
- 投影的電路受保護；複製的方塊挖了不掉落（[P3] 未選）。
- 改變從原艙 A 出發的規則、點回家門的檢查、Dead Chamber 的判定。
- 改變 M9 既有五類出發被拒的行為。A 檢查的原因是新增的類別，走同一條提示管道（第 4.3 節）。
- 旅程中監看 A：通過出發檢查之後 A 才斷電，這趟照常走完（和 M8 第 7 題的「不新增監看機制」一致）。
- 任何存檔格式變更（第 5 節）。

## 2. 現況（讀碼事實）[T]

1. **投影寫入不讀來源**：`ProjectionWriter.targets` 是固定模板（`collapse/ProjectionWriter.java:191-224`）。
   - tier 11 的 FIRST_WRITE 把夾層 337 格與門前通道 98 格寫成空氣（`:203-209`），REPAIR 不碰它們（`:207`）。
   - tier 7 只寫 7×7×7（`:200-201`，margin 0）。
   - 旗標 `FLAGS` 不送形狀更新、不掉落（`:64`）。但原版的 `WorldChunk.setBlockState` 不看旗標，一定會呼叫被放入方塊的 `onBlockAdded`。紅石粉、紅石火把、中繼器、比較器的 `onBlockAdded` 會通知鄰格（推論，依 1.21 原版程式，plan Step0 核）。
2. **寫投影的時點**：`DestinationPreparer.project` 在 PENDING 確認之後呼叫 FIRST_WRITE（`collapse/DestinationPreparer.java:258`）。之後依序是：
   - 第一次出現的處置（`:260-262`）；
   - checkpoint 前的 REPAIR 再驗（`:294`）；
   - checkpoint（`:301`），chunk 集合是 `volumeChunks(frame, size)`（`:288`）；
   - COMPLETE（`:317-324`）。
3. **目的投影與出發艙同 XYZ、同朝向**：從 A 出發的列用原艙的 frame（`collapse/CollapseTarget.java:50`），從投影出發的列用當站的 frame（`:72`）。
4. **寫投影的那一刻，出發艙一定已載入而且有電**：
   - 從 A 出發（舊候選列）：PREPARE 的閘門要求來源艙已載入、結構合法、即時有電、已啟用（`collapse/CollapseService.java:1090-1110`）。「已載入」涵蓋本體水平外擴 3 格（`:1112-1118`）。閘門在 `:472` 推導、`:488` 準備，兩者在同一個 tick。
   - 從投影出發（M8 列）：`HomePassage` 的 `prepareStep(entrySignal)`（`collapse/HomePassage.java:531`）排在 `destination`（`:550`）之前，在同一個 tick。`entrySignal`（`:2112-2122`）同樣要求外擴 3 格已載入、Controller 是 PROJECTION、結構有效、即時有電。
5. **目的地預載**涵蓋本體水平外擴 3 格（`collapse/PassageTransferPolicy.java:36`、`:55-77`），所以外擴 2 格的複製區都在 FULL 的 chunk 裡。外框 11×11×11 的 `volumeChunks` 是預載範圍的子集（`DestinationPreparer.java:461-470`）。預載票只讓 chunk 到 FULL，不會 tick（`:48-51`）：排程 tick 與方塊實體的 tick 要等玩家抵達才開始跑。
6. **新寫入的投影 Controller**：方塊實體載入時進 load-sync 佇列，設下 `loadSyncPending`（`QuantumSuperpositionMod.java:55-58`、`chamber/ChamberControllerLoadSyncQueue.java:40-46`）。同一個 tick 的鄰格更新被略過（`chamber/ChamberRedstoneService.java:16-17`），下一次佇列處理時才刷新並讀即時電位（`ChamberControllerLoadSyncQueue.java:84-88`）。
7. **從投影出發不看 A**：`startHome` 的說明（`superposition/SuperpositionSessionManager.java:543-544`），同步走到 checked ARMING（`:559-578`）。原艙 root 固定是 OVERWORLD（`:595-596`），所以地獄、終界原艙的投影本來就不能出發。
8. **A 的檢查函式**：`HomeEndpointAuthority.checkRoot(server, root, requirePower)`（`collapse/HomeEndpointAuthority.java:128-146`）。
   - 依序：canonical 不符 → IDENTITY_MISMATCH；DESTROYED；registry 身分不符 → IDENTITY_MISMATCH；A 的 chunk 沒全部 FULL → UNKNOWN；Controller 身分不符 → IDENTITY_MISMATCH；DISABLED；INVALID_STRUCTURE；沒電 → LOW；READY。
   - 點回家門時以 `requirePower=true` 呼叫（`SuperpositionSessionManager.java:1172`）。
   - 檢查結果對應提示原因的函式 `rootReason` 還在（`SuperpositionSessionManager.java:201-204` 起）。
9. **M7 出發檢查的現況**：
   - 還在：`HomeRootTickets` 的 `START_CHECK` 用途與 API（`collapse/HomeRootTickets.java:17`，M8 spec `:739` 為了測試保留）；B 的重試記號 `CandidateRetryRequiresLow`（`chamber/ChamberControllerBlockEntity.java:22-37`），有記號時 B 停在 IDLE（`chamber/ChamberPowerCoordinator.java:513`），三條清除路徑是 B 實際斷電（`:493`）、checked ARMING（`:535-536`）、玩家親手關門（`chamber/WorldChamberDoorAdapter.java:166`）。
   - 已在 `8594a68` 刪除：等 START_CHECK 時 B 自己的 presence 回 ARMING（比較器 7）、B 斷電取消等待、逾時送提示並設記號、票 FULL 之後的續行（`continueHomeStarts`）。現在暫占期間 B 的 presence 是 BUSY（`SuperpositionSessionManager.java:186`），`reconcileEntry` 遇到 BUSY 回 11、不取消（`ChamberPowerCoordinator.java:496`）。
10. **M9 的出發被拒提示**：`startHome` 同步回 REJECTED 時記下原因（`StartRejection` 五類，`chamber/StartRejection.java:8-18`），協調器在同一次刷新送出；同一原因約每 10 秒一則，原因消失後下一次刷新就照常出發，不上鎖（`ChamberPowerCoordinator.java:464-467`、`chamber/StartRejectionNotices.java:141-168`；README `:319-329`）。
    - 用 Controller 關門時，`ChamberControllerBlock.onUse` 先看 `consumeClosedDoorNotice`，再看這個 tick 有沒有記下 `StartRejection`（`StartRejectionNotices.java:174-179`）；兩者都沒有時送艙體字句（`chamber/ChamberControllerBlock.java:125-134`），REJECTED 對應的是「條件已齊，等待啟動。」。所以直接送的 actionbar 會被它蓋掉。
    - 等待中回 REJECTED 但沒有記下原因時，不會清掉紀錄，也不會誤送提示（`StartRejectionNotices.java:115-116`、`:153-159`）。
    - B 的定期刷新間隔是 20 ticks（`ChamberControllerBlock.java:45`、`:192`）。
11. **A 的載入票額度**：載入 A 的票（`HomeRootTickets`、`HomeEntryTickets`）都經 `CorridorPageManager.reserveRootCoverage`，依 SID 計入和走廊共用的 coverage 額度（`corridor/CorridorPageManager.java:370-384`、`corridor/SlotAllocator.java:46-62`）。A 的 chunk 範圍是 `PassageTransferPolicy.homeChunks`（`:62-68`）。
12. **高階艙幾何**：夾層是到本體距離恰好 1、去掉正面 z=−1 那塊；門前通道是 z∈{−1,−2}、x、y∈0..6（`chamber/ChamberTierGeometry.java:18-24`、`:117-123`）。Controller 在 local (3,6,0)，上方 (3,7,0) 在夾層，前方 (3,6,−1) 在門前通道。
13. **對鄰格更新起反應的艙體方塊只有 Controller**（`chamber/ChamberControllerBlock.java:154`）；合金與艙門沒有。REPAIR 比對 Controller 時不看燈號（`ProjectionWriter.java:236-242`），所以電路穩定時 Controller 燈號改變，不會讓再驗反覆修補。

## 3. 電路複製

### 3.1 什麼時候複製

- 只在 ledger 是 PENDING 的 FIRST_WRITE 成功（`WRITTEN`）之後複製。和 FIRST_WRITE 在同一個 tick，排在第一次出現的處置之後、checkpoint 之前（[R3]）。
  - 這包括寫到一半當機之後的重做（PENDING、Controller 已在）：重做會重新複製一次。tier 11 的重做本來就會把夾層清成空氣，所以結果和第一次相同。
- REPAIR（重訪、修補）一律不複製、不碰複製過的格（[R3]）。
- FIRST_WRITE 被擋、沒載入、驗證或寫入失敗時不複製；下一次 FIRST_WRITE 成功時才複製。

### 3.2 從哪裡複製（[P1]）

- 來源是**出發的那座艙**：
  - 從 A 出發（舊候選列）：A 本身，世界是原艙的世界（可能是原版的主世界、地獄或終界）；
  - 從投影出發（M8 列）：當站，世界是當站的世界。
- 位置：來源與目的同 XYZ、同朝向（第 2 節第 3 點），所以逐格以相同的 local 座標對應。
- 時點：寫投影的那一刻讀來源，不在出發時凍結。依第 2 節第 4 點，那一刻來源已載入而且有電。
- 來源的複製區有任何 chunk 沒載入時（防禦，推論不可達）：這次不複製，記一則 WARN（[D-6]）。

### 3.3 複製區

複製區是外框 11×11×11（local −2..8）之內、不屬於目的投影本身的格（[R2]）。依目的投影的尺寸（PENDING entry 的 tier）決定：

| 目的投影 | 複製區 | 格數 |
| --- | --- | --- |
| tier 11 | 夾層＋門前通道 | 337＋98＝435 |
| tier 7 | 本體外 1～2 格（local −2..8 去掉本體） | 1331−343＝988 |

- 來源的等級不影響複製區（[D-12]）。例：A 升級成高階之後，從舊的 7×7×7 當站出發到新宇宙，目的是 tier 11，複製區就是夾層＋門前通道；當站在外裝甲位置的方塊不讀。
- 超出目的世界高度範圍的格跳過。

### 3.4 複製哪些方塊（元件）

只複製 [R2] 列名的 8 種（[D-1]）：

| 元件 | 寫入狀態 |
| --- | --- |
| 拉桿 | 照原樣（含開關） |
| 按鈕（各材質） | 照原樣，但一律寫成沒按下 |
| 紅石粉 | 照原樣，之後由第 3.7 節的更新重算 |
| 紅石中繼器 | 照原樣（朝向、延遲、鎖定、通電），之後重算 |
| 紅石比較器 | 照原樣的方塊狀態；方塊實體是新的預設值，之後重算 |
| 紅石火把（立式、牆上） | 照原樣，之後重算 |
| 紅石塊 | 照原樣 |
| 紅石燈 | 照原樣，之後重算 |

其他方塊一律不複製，包括觀察者、日光感測器、壓力板、標靶、絆線鉤、活塞、音符盒、TNT、鐵軌、門與活板門，以及所有容器（投擲器、發射器、漏斗、箱子等）。泥土、草不是元件，只在當支撐時以石頭的形式出現（第 3.5 節）。

### 3.5 支撐方塊（[P3]）

1. **支撐的位置**依元件而定：
   - 紅石粉、中繼器、比較器、立式紅石火把：正下方；
   - 牆上紅石火把：背後（朝向的反方向）；
   - 拉桿、按鈕：依附著面，地板是正下方，天花板是正上方，牆面是朝向的反方向；
   - 紅石塊、紅石燈：沒有支撐。
2. **支撐落在哪裡**：
   - 落在目的投影本身的格（本體或 tier 11 的外裝甲）：不寫，由投影艙的方塊撐住。例外：落在門格（門在投影裡是開的）時，這個元件不複製（[D-2]）。
   - 落在複製區：
     - 來源的支撐本身是元件（例如紅石塊上的紅石粉）：照元件複製；
     - 其他：一律寫成石頭（`minecraft:stone`），不論來源是泥土、草、鑽石磚、玻璃、半磚或其他方塊（[P3]）。
   - 落在複製區外：這個元件不複製（[D-2]）。
3. 只有元件的支撐會寫；元件旁邊傳電用、但不是支撐的一般方塊不寫（第 10 節）。

### 3.6 寫進目的地

1. **哪些格不寫**（不寫的格若是某個元件的支撐，那個元件也不寫，[D-11]）：
   - 落在目的世界另一座艙投影的外框範圍裡（投影保護索引的 `intersecting`，COMPLETE、PENDING 都算）（[D-3]）；
   - 目的地那一格現在是不可破壞的方塊（硬度小於 0，例如基岩）（[D-11]）；
   - 紅石粉、紅石火把、中繼器、比較器的格，水平外擴 2 格涵蓋的 chunk 不是全部 FULL（這四種放入與更新時會通知到外擴 2 格；防禦，避免同步載入預載範圍外的 chunk。推論只會在預載範圍 min 側的邊界發生，見第 10 節第 9 點，plan Step0 核）（[D-11]）。
2. **順序**（[D-11]）：先寫所有支撐，包括寫成石頭的支撐、以及當支撐的元件（紅石塊、紅石燈）；再寫其他元件。所以任何元件被放入、通知鄰格時，它的支撐已經在了，不會因為沒有支撐而掉落。
3. **寫法**：
   - 寫之前清空既有方塊實體的內容（`Clearable.clear`）；
   - 旗標同 `ProjectionWriter.FLAGS`。元件被放入時，原版仍會通知鄰格（第 2 節第 1 點），目的地緊鄰的既有紅石可能因此動作（第 10 節）；
   - 不在 `authorizedMutation` 之內：受保護的格本來就寫不進去，寫入被拒只算那一格沒寫成；依賴它的元件同樣不寫。
4. **覆寫**：tier 7 的複製區在 7×7×7 之外。只有實際寫入的格會蓋掉目的地原本的方塊；箱子等容器的內容被清掉、不掉落；其他格不動（[R2]「投影蓋掉的範圍只多這些格」）。tier 11 的複製區本來就在 FIRST_WRITE 的範圍內。
5. **實體**：tier 7 的複製格不在第一次出現的致死與移除範圍（M8 R-1）內，也不等玩家離開。寫在玩家身上的石頭或紅石塊，依原版造成窒息傷害（[D-4]）。tier 11 照 M10 6.3，整個 11×11×11 都在範圍內。

### 3.7 通電與穩定

- 全部寫完之後，每一格寫成的元件各收到一次原版的方塊更新，讓紅石粉、中繼器、比較器、火把、燈依原版規則重算（[D-5]）。
- 投影 Controller 在下一次 load-sync 處理時讀即時電位（第 2 節第 6 點）。
- 中繼器、火把、比較器有排程 tick 的變化，要等目的地的 chunk 開始 tick（玩家抵達）之後才完成（第 2 節第 5 點）。驗收在玩家抵達之後才斷言 Controller 有電。
- 結果：電源與通往 Controller 的線路都在複製區內，而且出發艙有電時（寫入那一刻一定有電，第 2 節第 4 點），投影艙在玩家抵達後就有電。

### 3.8 失敗處理：盡力而為

- 複製失敗（例外、某格沒寫成、來源沒載入）不封存、不停下這趟，只記一則 WARN（同一個 session 只記一次）。投影艙照常完成，只是少了部分或全部電路（[D-6]）。
- 複製的格不在 `ProjectionWriter` 的驗證目標裡，不會因為紅石狀態改變而驗證失敗。

### 3.9 與其他規則的關係

- **保護**：複製的格不受保護，和現在的夾層、門前通道相同。挖了照常掉落（[P3]）。
- **checkpoint**：FIRST_WRITE 那一段的 checkpoint 改用外框 11×11×11 涵蓋的 chunk，tier 7 也一樣；這個集合仍是預載範圍的子集（第 2 節第 5 點），讓複製的格和投影一起存下（[D-7]）。
- **衝突**：衝突檢查照舊用目的投影尺寸的外框範圍（M10 6.4）。複製區不產生新的 `PROJECTION_CONFLICT`，碰到別座艙的投影只是跳過（第 3.6 節）。
- **第一次出現**：致死與移除的範圍不變（M8 R-1、M10 6.3）。
- **已存在的投影**：不補（[R3]）。

## 4. 從投影艙出發時檢查 A（[R5]、[P2]）

### 4.1 次序

M8 spec 2.1 的第 1～4 步不變（latch、平台、當站資格、當站權威含 Dead Chamber）。第 4 步之後、第 5 步（暫占）之前加兩步（[D-10]）：

1. **艙忙碌就停**：`globalChamberBusy` 為真（同艙另一端正在旅程中）時，照現行靜默回 REJECTED，不碰 A；這個 B 若有等待中的載入（見下方「等待段」），一併釋放。
2. **核 A**：
   - **A 已載入**（`checkRoot` 不是 UNKNOWN）：當場判定。
     - READY：接原本的第 5～7 步（暫占、凍結候選 context、租走廊、checked ARMING、取當站來源票），和現在一樣在同一步完成。checked ARMING 成立後釋放等待段。
     - 其他：不出發，依第 4.3 節記下原因，B 設重試記號（第 4.4 節），釋放等待段。
   - **A 沒載入**（UNKNOWN）：這個 B 沒有等待段時開一段，有就沿用；這次回 REJECTED，比較器照現行對照表是 7（`ChamberPowerCoordinator.java:519`）。

**等待段**（只在記憶體，[D-10]）：
- 以 B 的（世界、位置）為 key；每段用一個新的隨機 SID。
- 開段時取一張只用來載入 A 的票：新類別、新的 ticket type，不經 `HomeRootTickets`；範圍是 A 的 `homeChunks`，等級讓它們成為 FULL；計入 `reserveRootCoverage` 的額度（第 2 節第 11 點）。取不到額度時，下一次呼叫再試。
- 開段的那一次呼叫記下「檢查中」的原因（第 4.3 節），之後同一段裡的 REJECTED 不帶原因。
- 票 FULL 時，以 `scheduleBlockTick(B, Controller, 1)` 讓 B 在下一個 tick 刷新，不從 tick handler 直接重入 `startHome`。
- A 已判定為 READY、但同一次呼叫被 M9 的原因擋下（走廊滿、資料讀不到、journal 寫不進去）時，保留等待段與票，讓 M9 的自動重試不必每次重新載入 A。
- 等待段在下列情況結束（第 4.4、4.5 節）：checked ARMING；A 判定不合格；艙忙碌；從開段起 200 ticks 而 A 仍沒判定出來；B 停止要求；`/reload`；停服。

### 4.2 條件（[P2]）

和點回家門相同：A 已登記、沒拆除、身分相符、已啟用、結構完整、有電。用的是同一個函式（`checkRoot(..., true)`）。

### 4.3 提示

同步發生的原因，經 M9 的被拒提示管道送出（`StartRejectionHandoff` 記下、`StartRejectionNotices` 送給艙內參與者與用 Controller 關門的人，同一個 tick 內也會壓住艙體字句）。所以要新增 `StartRejection` 的類別（[D-13]）。逾時不在任何一次呼叫之內，由等待段的 owner 直接以 actionbar 送給在線參與者。

| 情況 | 提示 | key | 送法 |
| --- | --- | --- | --- |
| 開段（A 沒載入） | 正在檢查原艙… | 沿用 `m7.checking_root` | M9 管道（新類別） |
| A 沒電（LOW） | 原艙沒有供電，投影艙不能出發。 | 新增 | M9 管道（新類別） |
| A 停用（DISABLED） | 原艙已停用，投影艙不能出發。 | 新增 | M9 管道（新類別） |
| A 結構不完整（INVALID_STRUCTURE） | 原艙結構不完整，投影艙不能出發。 | 新增 | M9 管道（新類別） |
| 身分不符（IDENTITY_MISMATCH） | 無法確認這座投影艙的身分，不能出發。 | 沿用 `m7.entry_unverified` | M9 管道（新類別） |
| A 已拆除（DESTROYED） | 原艙已拆除，這座投影艙不能再出發。 | 沿用 `m8.dead_chamber` | 防禦：第 4 步的 `resolveEntry` 已先擋下，推論不可達 |
| 開段起 200 ticks 內 A 仍沒判定出來（含一直取不到額度、載入後仍 UNKNOWN），而 B 仍在要求出發 | 原艙檢查逾時，請稍後重試 | 沿用 `m7.check_timeout` | 等待段的 owner 直接送 |

- 新增的三個 key 放在 `message.quantumchamber.depart.*`，zh_tw 與 en_us 同 key（[D-8]）。
- 「原艙沒有供電，無法回程。」等 M7 字句只用在點回家門，不改。
- M9 管道「同一原因約每 10 秒一則」的去重照舊。A 不合格時 B 有重試記號，協調器不會再呼叫 `startHome`，所以實際上只送一次。

### 4.4 被拒或逾時之後

- 沒有暫占、ARMING 列或走廊；不扣藥效；人不移動。
- B 設重試記號，下一次刷新起比較器停在 3（被拒的那一次刷新仍是 7）。要再出發，得有玩家親手把門打開再關上，或 B 斷電再通電（[P2]、[M7-12-01]；記號的清除路徑見第 2 節第 9 點）。指令關門、系統代關都不算。
- 記號只在這兩種情況設：A 的判定不是 READY；或逾時時 B 仍在要求出發（[D-9]）。
- M9 既有的五類被拒（走廊額度滿、旅行資料讀不到、journal 寫不進去、參與者忙碌、平台不支援）照舊：同步發生、不設記號、約每 10 秒一則、原因消失後自動出發。

### 4.5 等待段的其他結束方式

- **B 停止要求**：B 斷電、門被打開、參與者離開或藥效到期時，供電協調不再呼叫 `startHome`。最後一次呼叫之後 40 ticks（B 定期刷新間隔的 2 倍）內沒有再呼叫，就釋放，不提示、不設記號（[D-9]）。這個判定由 server tick 執行，不依賴 B 的 chunk 有沒有 tick。
- **`/reload`**：釋放所有等待段，不提示。B 仍在要求出發時，下一次呼叫開新的一段（會再看到一次「正在檢查原艙…」）。
- **停服**：釋放所有等待段，不提示、不設記號。

### 4.6 不變的部分

- 從原艙 A 出發的規則。
- 點回家門時的檢查（SELECT_CHECK）、HOME 占住。
- Dead Chamber 的判定與提示（第 4 步）。
- 通過檢查之後 A 才變化：這趟照常走完，只有回家門會鎖（第 1.2 節）。
- M9 既有五類被拒的提示與自動重試（第 4.4 節）。
- `HomeRootTickets`（含 START_CHECK）不改、不用。
- 等待段載入 A 時，A 自己的 load-sync 會照常協調一次（可能更新登記的供電狀態、做外殼轉換），和玩家走近 A 讓它載入時相同。

## 5. 資料契約

- **沒有存檔格式變更**：journal、projection ledger、艙登記檔、投影保護索引都不改。B 的重試記號是既有欄位。
- `CollapseTarget` 多一個記憶體欄位：來源的世界 key。它由既有的列欄位推導（舊候選列是 `origin().worldKey()`，M8 列是 `entryEndpoint().worldKey()`），不寫進任何檔案。
- 等待段與它的載入票只在記憶體，不存檔。
- `StartRejection` 新增類別（第 4.3 節）是程式裡的 enum，不進存檔。
- lang：新增 3 個 key（第 4.3 節），zh_tw 與 en_us 各 3 行。

## 6. 實作位置（給 plan）

- 新增的邏輯放進獨立的小類別，不堆進 `SuperpositionSessionManager`、`HomePassage`、`CorridorPageManager`（AGENTS「程式碼健康」）：
  - `ProjectionCircuit`（純函式）：複製區、元件判定、支撐位置、寫入計畫與順序；
  - 複製器：讀來源、寫目的地、穩定，`DestinationPreparer` 在 FIRST_WRITE 成功後呼叫；
  - 出發時的 A 檢查：忙碌預檢、A 的判定、等待段與載入票（含額度、逾時、B 停止要求、`/reload`、停服）、重試記號、逾時提示。`startHome` 只加一個呼叫點。
  - `StartRejection` 加類別，`StartRejectionNotices` 照現行接法送出。
- 保護檔 `HomeClosure`、`HomeRootFence`、`HomeRootTickets` 都不改。
- `ProjectionWriter` 的模板、驗證與 REPAIR 不改。checkpoint 的 chunk 集合在 `DestinationPreparer` 改（第 3.9 節）。
- `ChamberPowerCoordinator` 的 B 對照表不改：等待載入時 REJECTED → 7，被拒之後有記號 → 3。

## 7. 技術決定 [D]

| 編號 | 決定 | 理由 | 替代方案 |
| --- | --- | --- | --- |
| D-1 | 元件只限 [R2] 列名的 8 種，按鈕寫成沒按下 | [R2] 的「等」由 controller 收斂成列名的種類，範圍明確、好測；按鈕是瞬間的，照原樣寫入按下的狀態而沒有排程，會一直按著 | 加觀察者、壓力板、日光感測器等（狀態多是瞬間的，複製語意不清） |
| D-2 | 支撐在門格或複製區外時，不複製該元件 | 沒有支撐的元件被更新時會掉落，等於憑空多出物品，也不構成電路 | 照寫、讓原版處理 |
| D-3 | 碰到目的地別座艙投影的外框範圍（COMPLETE、PENDING 都算）就跳過，不擴大衝突檢查 | 不覆寫別座艙的投影；擴大衝突範圍會讓現在走得通的旅程變成永久封存 | 擴大衝突範圍；用 `authorizedMutation` 強寫 |
| D-4 | tier 7 的複製格不納入致死範圍、不等玩家 | [R2] 只擴大蓋掉的格；複製區多半是石頭與紅石元件，傷害有限；等玩家會讓準備多一個卡住的原因 | 致死範圍擴成 11×11×11；寫之前等玩家離開 |
| D-5 | 寫完之後每個元件各更新一次，依原版規則穩定 | 元件放入時的鄰格通知發生在其他元件寫入之前，結果可能不完整；最後統一更新一次，讓結果和原版一致，也清掉電源在複製區外時殘留的電位 | 只靠放入時的通知 |
| D-6 | 複製盡力而為，失敗只記 WARN，不封存 | 電路是方便功能，不能為它讓旅程停住或封存；少了電路，玩家仍可手動接電（現行做法） | 失敗時封存或等待 |
| D-7 | FIRST_WRITE 那一段的 checkpoint 涵蓋外框 11×11×11 的 chunk | tier 7 的複製格可能在 7×7×7 的 chunk 之外；沒存到的話，當機之後會變成「投影在、電路不在」 | 不改（依賴之後的自動存檔） |
| D-8 | 出發被拒的字句新增 key，不沿用「無法回程」 | 現有字句寫「無法回程」，用在出發會誤導 | 沿用 M7 的 key |
| D-9 | 只有 A 判定不合格、或逾時而 B 仍在要求時設重試記號；B 自己放棄時靜默釋放 | [P2] 與 [M7-12-01]：A 不合格要親手開關門才重試，避免反覆載入 A、反覆提示；B 斷電或開門本來就不是 A 的問題，不該上鎖 | 照 M7 N-3 在受理時就設記號（M7 的受理在暫占之後，這次的等待不暫占） |
| D-10 | 先看艙忙碌；A 已載入時當場判定、同步出發；A 沒載入時開等待段、只取載入票，載入後由下一次 `startHome` 同步判定與出發。等待段以一段連續的要求為單位，A 判定 READY 之後被 M9 原因擋下時保留票。不恢復 M7 的非同步受理 | 出發仍是同步的：M8 的入場流程、M9 的被拒提示與自動重試都不變；不用恢復 `8594a68` 刪掉的 presence、斷電取消與續行；A 已載入時玩家不用等。忙碌預檢與保留票，避免艙忙碌或 M9 自動重試時反覆載入、卸載 A | 恢復 M7 的 START_CHECK 非同步受理（要在 SSM 加回四個掛點，M9 的三類被拒會變成非同步，提示會消失）；每次判定後都釋放票（會反覆載入、卸載） |
| D-11 | 支撐先寫、依附的元件後寫；支撐沒寫成（被跳過、被拒、不可破壞、chunk 不在）時，依附它的元件也不寫 | 元件放入時原版會通知鄰格，沒有支撐的元件會掉落成物品；不蓋掉基岩，以免挖穿世界底部 | 照來源的順序寫 |
| D-12 | 複製區依目的投影的尺寸決定，不看來源的等級 | 目的投影的擁有格是已定的事實（PENDING entry 的 tier）；寫進它的外裝甲位置會被模板覆蓋 | 依來源的等級 |
| D-13 | A 檢查的同步原因（檢查中、沒電、停用、結構不完整、身分不符）新增為 `StartRejection` 類別，走 M9 的提示管道；逾時由等待段的 owner 直接送 | 直接送的 actionbar 會被 Controller 的艙體字句「條件已齊，等待啟動。」蓋掉（README `:168` 記錄過的 M7 舊問題）；M9 的管道在同一個 tick 會壓住艙體字句，也送給用 Controller 關門的人 | 在 `startHome` 裡直接送 actionbar |

## 8. 驗收

### 8.1 自動驗收

J＝JUnit；G＝default 或 M7 段的 GameTest；M5＝M5 run 的 GameTest（要宇宙）。

| 編號 | 內容 | 防的風險 | 層 |
| --- | --- | --- | --- |
| V01 | 複製區：四個朝向下，tier 7 是 988 格、tier 11 是 435 格，和投影本身的格不重疊；來源等級不同時依目的尺寸 | 範圍錯、覆寫到投影本身 | J |
| V02 | 元件與支撐：8 種元件判定；按鈕寫成沒按下；觀察者、箱子、投擲器、活塞、泥土不是元件；各元件、各附著面的支撐位置；支撐在投影本身、複製區（寫石頭；是元件就照元件）、門格、複製區外的四種處理；寫入順序是支撐在前 | 複製到不該複製的、元件懸空掉落 | J |
| V03 | 高階：A 的夾層裡，控制器上方放開著的拉桿，另放箱子與泥土 → 到新宇宙，玩家抵達之後：投影 (3,7,0) 是開著的拉桿、Controller 有電；箱子與泥土的位置是空氣；預載範圍內沒有新產生的掉落物 | 主要功能、吞物或多出物品 | M5 |
| V04 | 7×7×7：控制器前方 2 格放紅石塊，以草地上的紅石粉接到控制器 → 到新宇宙，玩家抵達之後：紅石塊、紅石粉都在，粉底下是石頭，Controller 有電；複製區裡沒有複製的格保留目的地原本的方塊；目的地預先放在某個複製格的箱子被蓋掉、內容不掉落；預載範圍內沒有新產生的掉落物；目的地支撐位置是基岩時，那格與依附它的元件都不寫 | 主要功能、覆寫範圍、吞物、挖穿基岩 | M5 |
| V05 | 重訪：在投影把拉桿關掉、加一個紅石塊 → 再到同一個宇宙（REPAIR）：拉桿仍是關的、紅石塊還在 | [R3] | M5 |
| V06 | 連續穿越：在投影 B 改電路 → 從 B 出發到新宇宙 C：C 是 B 改過的電路 | [P1] | M5 |
| V07 | 別座艙投影：複製格落在目的地另一座艙投影的外框範圍時跳過，依附的元件也不寫；旅程照常完成、沒有封存 | 覆寫別座艙、誤封存、多出物品 | M5 |
| V08 | 出發檢查（A 已載入）：A 分別是沒電、停用、結構不完整時，B 關門被拒：艙內參與者與用 Controller 關門的人都收到對應提示恰一則（不是「條件已齊，等待啟動。」），沒有 ARMING 列，下一次刷新起 B 比較器 3；修好 A、親手開關門之後同一步出發 | [R5]、[P2]、提示被蓋掉 | G |
| V09 | 出發檢查（A 沒載入）：送「正在檢查原艙…」恰一則、B 比較器 7；A 載入後出發，等待段與票釋放。另一案：A 沒載入而且沒電 → 載入後送「原艙沒有供電，投影艙不能出發。」恰一則、之後 B 比較器 3 | 等待與釋票、判定錯 | G |
| V10 | 等待段的結束：開段起 200 ticks 不 FULL 而 B 仍要求 → 「原艙檢查逾時」恰一則、記號、票與額度釋放；等待中 B 斷電 → 40 ticks 內票釋放、不提示、沒有記號；等待中 `/reload` → 票釋放，B 仍要求時開新的一段；艙忙碌時不開段、不取票 | 卡住、鎖不放、多餘的提示、反覆載入 | G |
| V11 | lang：新增的 3 個 key 在兩份 locale 都有，字句照第 4.3 節 | 字句錯 | J |
| V12 | A 已載入、READY：出發和現在一樣在同一步走到 checked ARMING，不取任何載入票 | 回歸 | G（既有案承接） |

### 8.2 人工 smoke（代操作要另外取得授權）

1. 高階艙在控制器上方放拉桿並打開，出發到新宇宙：投影艙一到就有電，不用自己接電，可以直接回家或再出發。
2. 7×7×7 艙用紅石塊加紅石粉供電，出發到新宇宙：電路跟著出現，支撐是石頭。
3. 人在投影艙時把 A 的拉桿關掉（由另一人或指令），關門出發：被拒，看到「原艙沒有供電，投影艙不能出發。」；A 恢復供電、親手開關門之後出發成功。

### 8.3 完成門檻

- Tier 1：`gradlew test` 全綠、受影響的 GameTest 類別或段全綠、JAR 檢查。
- 動到塌縮流程（第 3 節），本機跑 W10。
- 合併前在分支 dispatch 重型 CI，各 job 綠。
- 人工 smoke 要先問使用者。

## 9. 會受影響的既有測試

依唯讀盤點（2026-12-17）。處理原則：
- 被取代的行為改寫成新規則的斷言，其他斷言保留；
- 不減少原生列，要減少時先問使用者；
- 改名、刪除或新增 M7 段的案例，同步改 `scripts/verification/m7-inventory.json`（`m7-ci-gametest.ps1:38` 要求完全相同）；
- 不新增 CI 段。

### 9.1 直接斷言舊規則（改寫）

| 案例 | 段 | 現在斷言 | 改成 |
| --- | --- | --- | --- |
| `M7ExploreDepartureGameTests.projection_departure_skips_root_check`（:105） | ExploreEntry | A 為 LOW、DISABLED、INVALID_STRUCTURE、UNLOADED 時都出發；不取 A 票、不送 `checking_root` | 本文 V08、V09 |
| `M7HomeEntryGameTests.entry_start_messages_follow_root_status`（:459） | Entry | 同上三態出發成功，A 票數 0，到走廊為止 HUD 是空的 | 三態都被拒、送新字句、B 比較器 3 |
| `M7ExploreCorridorGameTests.root_off_locks_home_only`（:1180） | ExploreSelect | A 三種狀態下各出發一次，只鎖 HOME 門 | 出發時 A 正常，進走廊之後才讓 A 變成三種狀態，斷言照舊 |
| `M7ExploreCorridorGameTests.root_unloaded_home_check_within_four_refs`（:1220） | ExploreSelect | A 在 +4096 沒載入時出發，`rootAcquires` 先 0 後 1；走廊時的前提是 A 沒載入（:1236） | 出發時先經等待段載入 A；出發之後等 A 卸載，再照舊測 HOME 檢查。`rootAcquires` 斷言照舊（載入票不經 `HomeRootTickets`，不計入） |
| `M7ExploreTripGameTests.root_off_general_trip_completes`（:443）、`m7_home_m10_stripped_root_trip_windows`（:798） | ExploreTrip | 出發前讓 A 斷電，一般門旅程照常走完 | 出發之後才讓 A 斷電，斷言照舊 |

### 9.2 fixture 讓 A 不供電而出發（改成出發時 A 有電）

- fixture：`M7HomeCorridorGameTests.HomeEntry(c,n,hooks,powerA)`（:1229，A 只在 `powerA` 為真時供電，:1276）、`M7HomePassageSupport.Trip`（:760，A 一律不供電）。
- **處理原則**：在 fixture 層統一「出發前讓 A 有電」。出發時 A 有電且已載入，走同步分支，出發後的斷言（含同一步 checked ARMING）不變。之後需要 A 沒電的步驟（例如鎖 HOME 門），改在出發之後才斷電。plan 只逐案列出這類「出發之後才要斷電」的案例。
- 兩次盤點看到 `powerA=false` 或 `Trip` 而實際出發的案例（不保證完整，plan Step0 以 grep 重新盤點）：
  - `M7ExploreDepartureGameTests` :244、:288（Dead Chamber 本身仍在第 4 步被拒，:322 還原後的出發要 A 有電）、:338、:765 管到的 5 個 `m7_home_m9_projection_reject_*`、:851、:893；
  - `M7ExploreCorridorGameTests` :192、:299、:357、:527、:813；
  - `M7ExploreTripGameTests` :484、:538、:689、:712、:737、:831（3 個 `m7_home_m10_*`）；
  - `M7ExploreDoorGameTests` :215～:712，共 14 處；
  - `M7ExploreSealGameTests` :147、:198、:233、:271、:312、:385、:468、:562；
  - `M7ExploreSourceGameTests` :132、:217、:269、:346、:387、:442；
  - `M7HomeEntryGameTests` :85、:327；`M7HomeEntryTripGameTests:829`；
  - `M7PrepareWaitGameTests` :38、:61、:85、:119、:167、:201；
  - `M7PrepareTimeoutGameTests` :71、:122、:169、:210、:248、:285、:340、:393；
  - `M7HomeCorridorGameTests:432`、`M7SealReleaseGameTests:573`。

### 9.3 預期不受影響（plan Step0 逐案核）

- 出發後立刻斷言 checked ARMING 的約 40 處（`requireArming`、`onAdmit`）：A 有電且已載入時仍是同步的。
- 斷言 A 票數為 0、`rootAcquires`、`requireRootUntouched`、`requireNoRootAcquire`：A 已載入時不取任何票；載入票是另一種 ticket type，不經 `HomeRootTickets.acquire`。
- `M7HomeSelectGameTests.requireNoRetryFlag`（:1561）：斷言的是非 A 原因的被拒不設記號，和 D-9 一致。
- 跨 JVM phases（`M7HomeCorridorPhases:418-428`、`M7HomeTransferPhases:572-575`、`M7ExplorePhases:448-452`、`M7HomeEntryPhases:483-487`、`M7ExploreTripPhases:659-660`、`:745-746`）：要核出發的列 A 都有電；盤點看到 CORRIDOR 列與 Transfer 第 1～3 列有電，`M7HomeEntryPhases`、`M7ExploreTripPhases` 未核。
- 說明文字要更新（本身不會失敗）：`M7ExplorePhases.java:401`、`M7HomeTransferPhases.java:486`、`M7HomeCorridorGameTests.java:1191`、`:1373`、`:1419`、`M7HomePassageSupport.java:703`、`M7HomeProbe.java:237`。

### 9.4 電路複製

| 案例 | 層 | 影響 | 改成 |
| --- | --- | --- | --- |
| `M10UniverseGameTests.m10_first_write_fills_the_outer_range`（:117，V09） | M5 | 來源 A 以夾層 (3,7,0) 的紅石塊供電，會被複製；`every1331CellIsTheAdvancedTarget` 要求夾層全是空氣 | (3,7,0) 是紅石塊，其他夾層與門前通道照舊是空氣 |
| `M10AdvancedRecoveryChain`（:183-195，V15，`m5-collapse-probe.ps1` 的 `advanced` chain） | 跨重啟 | `interlayerAllAirAtReady`、`passageAllAirAtReady`、`clearedOnDisk` | 同上，排除 (3,7,0) |
| `M10ProjectionTierTest`（:116） | J | 斷言模板 `targets` 的夾層是空氣 | 不變：模板沒改，複製另走一段；只更新說明 |
| 以 Controller 正前方的拉桿或紅石塊供電的 tier 7 fixture（`M2CorridorGameTests.java:2552-2556`、`M7HomePassageSupport.java:685`） | 各段 | 電源會被複製，投影一出現就有電 | plan Step0 核：有沒有斷言「投影剛出現時沒電」的案例 |

直接呼叫 `ProjectionWriter.write(…, FIRST_WRITE)` 的 fixture 不經複製器，不受影響。`ci-results-check.ps1` 的下限只在刪測試時要調。

## 10. 已知限制

1. 電源或線路在複製區外（例如很遠的拉桿拉一條長線過來）：投影艙到達時沒電。中繼器的鎖定訊號來自複製區外時，複製後可能一直鎖著。
2. 電路靠一般方塊傳電，而那格不是任何元件的支撐（例如中繼器打進一塊石頭、石頭再推動控制器）：那格不複製，電路斷掉。
3. 元件清單以外的紅石方塊（觀察者、壓力板、日光感測器、活塞等）不複製。
4. 支撐一律是石頭，外觀和原艙不同；拿玻璃、半磚當支撐的電路，換成石頭之後可能多導電（[P3]）。
5. 複製的方塊挖了照常掉落，每到一個新宇宙，元件的材料就多一份（[P3]）。
6. tier 7 的複製格在 7×7×7 之外：
   - 會蓋掉目的地那幾格原本的方塊（容器內容被清）；
   - 站在那裡的玩家可能窒息受傷（[D-4]）；
   - 目的地相鄰的另一座 7×7×7 投影，它本體外的電路不在保護或外框範圍內，可能被蓋掉。
7. 元件寫入與穩定時都會通知鄰格，可能觸發目的地緊鄰複製區的既有紅石裝置（例如天然的 TNT、活塞）。寫入的元件若取代了目的地原本撐著目的地自己的紅石或物品展示框的方塊，那些東西會掉成物品（是目的地原有的東西，不是多出來的）。
8. 複製是盡力而為，失敗只記 WARN；目的地是不可破壞方塊的格不寫，這只對 tier 7 有作用，tier 11 的 FIRST_WRITE 已先把整個 11×11×11 寫成空氣（[D-6]、[D-11]）。
9. 預載範圍在本體的 min 側只保證到 −3 格（推論，plan Step0 核）。所以本體 min 座標減 3 剛好落在 chunk 邊界時（每個軸約 1/16 的位置），min-x 或 min-z 側距離 2 那一圈的紅石粉、火把、中繼器、比較器會因為第 3.6 節第 1 點的防禦而不寫，除非那個 chunk 剛好被別的票載入。
10. 已存在的投影不會補上電路，要到新的宇宙才看得到（[R3]）。
11. 從投影出發要先檢查 A：A 沒載入時要先載入，通常約 0～10 秒，最多 200 ticks 逾時（[R5]）。等待期間 A 不是 busy；A 被載入時，它自己的供電協調會照常跑一次（第 4.6 節）。
12. 多人：有人關掉 A 的電源時，所有在外的人都不能從投影艙出發，回家門也鎖住，要等 A 恢復供電（[R5] 選項說明）。

## 11. 取代與修訂的既有條文

舊 spec 只在文末加修訂，指向本文；README 在實作片改寫。

| 條文 | 現在的內容 | 改成 |
| --- | --- | --- |
| M8 note 玩法補充裁示第 9 題 | 不檢查，點 HOME 才查 | 由 [R5]、[P2] 取代：出發時檢查 A，條件同點回家門 |
| M8 spec 1.2「從投影艙出發」列（`M8:81`） | 不檢查 A | 檢查 A（本文第 4 節） |
| M8 spec 1.2「A 不能回」列（`M8:91`） | 只鎖 HOME 門，一般門照常 | A 不合格時投影艙不能出發；已在走廊或旅程中的照舊 |
| M8 spec 2.1、2.2（`M8:107-126`） | 第 4 步之後直接暫占；不取 START_CHECK 票，不送「正在檢查原艙…」；「第 5 步之前的拒絕」沒有票 | 第 4、5 步之間加「核 A」；A 沒載入時取載入票（不是 START_CHECK）並送「正在檢查原艙…」；這時的拒絕留下載入票，由第 4.5 節的規則釋放 |
| M8 spec D-6（`M8:589`） | 同步出發；不取 START_CHECK 票，不經 STAGING 等 A | 出發仍是同步的；A 沒載入時先載入（本文 D-10） |
| M8 spec D-7（`M8:590`）的「[Q9] 要求不載入 A」 | 出發不載入 A | 出發要讀 A，沒載入時載入；以 registry 判斷 Dead Chamber 的部分不變 |
| M8 spec 第 6 節「A 斷電、停用或結構不完整」（`M8:348`） | 只鎖 HOME 門，出發與一般門照常 | 出發被拒；走廊中尚未選門的列照舊 |
| M8 spec 7.8 表（`M8:576`） | 重試記號「M8 不再設定它」 | A 檢查被拒時重新設定（本文 4.4、D-9）；清除規則不變 |
| M8 spec 第 12 節（`M8:739`、`:745`） | START_CHECK 不再被 production 使用；B 分支去掉 START_CHECK 的語意 | 照舊不用 START_CHECK；B 對照表不改（本文第 6 節） |
| M8 spec 第 15 節（`M8:834`、`:839`） | M7§6 :182、§7 :194、:198 被取代；M7 2026-12-01 第 2 題「不再有觸發點」 | 「要親手開關門才重試」恢復觸發點（A 檢查被拒）；START_CHECK 與它的逾時拒絕仍不恢復，改由本文的載入票與逾時提示 |
| M8 spec V02（`M8:684`） | A 斷電、停用、拆一格牆、未載入時 B 都受理；A 票數恆為 0；不送 `checking_root` | 由本文 V08～V10、V12 取代 |
| M7 spec §4.1 第 5 步（`M7:83`） | 被 M8 取代 | 恢復「A 未載入先顯示「正在檢查原艙…」、讀 A 的身分、enabled、結構與即時電位，失敗按原因拒絕」；載入方式與字句改用本文第 4 節 |
| M10 spec [E3]（`M10:26`）、1.2 第 5 點「夾層與門前通道是空氣」（`M10:67`）、1.4「投影帶夾層（[E3] 未選）」（`M10:87`）、6.2「夾層 337 格與門前通道 98 格寫 AIR」（`M10:214`） | 投影只帶外裝甲，夾層與門前通道是空氣 | 模板照舊寫空氣，之後依本文第 3 節複製電路；沒複製的格仍是空氣 |
| M10 spec 1.2 第 1 點「夾層…模組不讀」（`M10:61`）、3.1「夾層、門前通道一律不讀」（`M10:109`） | 模組不讀夾層 | 判定等級時仍不讀；投影第一次出現時，複製電路會讀出發艙的夾層與門前通道 |
| M10 spec V09（`M10:406`）、人工 smoke 第 2 點（`M10:421`） | 夾層與門前通道是空氣；「夾層是空的」 | A 的夾層沒有紅石元件時照舊；有時依本文 V03 |
| M10 spec 第 14 節（`M10:506`） | 夾層與門前通道不保護、不修復 | 照舊；複製的電路同樣不保護、不修復 |
| M5 spec §9.2「寫完整的 7×7×7」（`M5:543`），以及 M8 5.3、M10 第 13 節對它的改讀 | tier 7 只寫 7×7×7 | 另外寫複製區裡實際複製的格 |
| M8 spec 5.3「目的端不讀、不寫 A」（`M8:290`） | — | 照舊成立：M8 列讀的是當站，不是 A。從 A 出發的舊候選列讀的是來源艙 A 本身（M5 本來就在 PREPARE 讀來源艙的訊號） |
| M9 spec 3.2 原因分類（`M9:405` 起）、3.3 送出規則（`M9:418` 起） | 五類 | 加上 A 檢查的類別：檢查中、A 沒電、停用、結構不完整、身分不符（本文 4.3、D-13）。這些類別被拒之後設重試記號，和既有五類的自動重試不同；送出規則照 3.3 |

README 要改的段：
- 快速上手第 7 步（`README.md:40-41`）、出發前要知道（`:59`）；
- M7 節（`:146`、`:147`、`:164`、`:168`、`:170`）；
- M8 節（`:193`、`:205`）；
- M9 節的 9×9×9 外包說明（`:392`，「外層不會跟過去」改成只有紅石元件會跟過去）；
- M10 節（`:438`、`:442`）。

M9 節的「出發被拒的提示」（`:319-329`）：表格加 A 檢查的幾句，並註明這幾類被拒之後要親手開關門才重試，和其他原因的自動重試不同。

## 12. controller 讀法與決定（待使用者知悉）

1. 元件只複製你列名的 8 種；按鈕一律寫成沒按下（D-1）。
2. 元件的支撐在門格、複製區外，或目的地那格是基岩之類不可破壞的方塊時（最後這項只對 7×7×7 有作用），那個元件不複製（D-2、D-11）。
3. 碰到目的地別座艙的投影就跳過那幾格，不會因此封存（D-3）。
4. 7×7×7 的複製格在 7×7×7 外，不在第一次出現的致死範圍內；寫在玩家身上的方塊依原版造成窒息（D-4）。
5. 寫完之後讓電路依原版規則重算一次；中繼器等有延遲的元件，玩家抵達後才跑完（D-5、第 3.7 節）。
6. 複製失敗只記 WARN，不影響旅程（D-6）。
7. 複製區依目的投影的大小決定，不看出發艙的大小（D-12）。
8. A 已載入時當場檢查，玩家不用等；沒載入時才顯示「正在檢查原艙…」等它載入。同艙另一端正在旅程中時，不去載入 A（D-10）。
9. 出發被拒的三句新字句（第 4.3 節），和 M9 的被拒提示一樣，用 Controller 關門的人也看得到；只有 A 不合格或檢查逾時才要親手開關門，B 自己斷電或開門不上鎖（D-8、D-9、D-13）。
10. 少數位置（每個軸約 1/16）的 min 側外圈，紅石粉等元件可能不複製（第 10 節第 9 點）。

## 審查處理（v0.1 → v0.2）

| 編號 | 審查意見（摘要） | 處理 |
| --- | --- | --- |
| I-1 | M7 出發等待的部件已在 `8594a68` 刪除，spec 誤寫成「機制還在」，比較器 7 與 B 斷電取消都不成立 | 接受。第 2 節第 9 點改寫現況；改採 D-10（A 沒載入時只載入、載入後同步判定），不恢復非同步受理 |
| I-2 | 受理移到票 FULL 之後，M9 的三類被拒會變成非同步、提示消失 | 接受。D-10 讓受理維持同步，M9 的被拒照舊（第 4.4、4.6 節） |
| I-3 | 「寫入不通知鄰格」不正確，元件先於支撐寫入會掉落成物品 | 接受。第 2 節第 1 點、3.6 第 2～3 點、D-11、第 10 節第 7 點；V03、V04 加「沒有新產生的掉落物」 |
| I-4 | 第 11 節漏列 M8 :576、:739、:745、:834、:839、2.2，M10 :109、:421、:506 | 接受，補進第 11 節 |
| m1 | Controller 經 load-sync 刷新；預載的 chunk 不 tick | 接受。第 2 節第 5、6 點，3.7；驗收改在玩家抵達之後斷言 |
| m2 | 重試記號什麼時候設沒有定 | 接受，改用 D-9 的條件（不照 M7 N-3，理由見 D-9） |
| m3 | 步驟編號錯 | 第 4.1 節改寫 |
| m4 | 鄰艙本體外的電路沒被保護；PENDING 算不算 | 接受。D-3 寫明 PENDING 也算；第 10 節第 6 點 |
| m5 | 石頭支撐可能蓋掉基岩 | 接受。3.6 第 1 點、D-11、V04 |
| m6 | 紅石粉的更新可能碰到預載範圍外的 chunk | 接受。3.6 第 1 點第 3 項（推論，plan Step0 核） |
| m7 | README 漏列 :147、:168、:170、:319-322、:392 | 接受，補進第 11 節 |
| m8 | V09 的 4 chunk 斷言測的是實作細節；V10 補 `/reload` 與停服 | 接受。刪 4 chunk 斷言；V10 補 `/reload`；停服在 D-10 之後不提示、不設記號，不另立案 |
| m9 | 跨等級的讀法沒給使用者看；中繼器鎖定 | 接受。第 12 節第 7 點、V01；第 10 節第 1 點 |
| m10 | checkRoot 的次序寫得簡略 | 接受，第 2 節第 8 點 |

## 審查處理（v0.2 → v0.3，窄範圍複審 C0／I2／M11）

| 編號 | 審查意見（摘要） | 處理 |
| --- | --- | --- |
| I-1 | 核 A 排在暫占（看艙忙碌）之前、判定後一律釋放票：艙忙碌或 M9 自動重試時，A 會反覆載入、卸載；「正在檢查原艙…」可能重送 | 接受。4.1 加「艙忙碌就停」；改成以一段連續的要求為單位的等待段；A 判定 READY 之後被 M9 原因擋下時保留票；「檢查中」每段只記一次（D-10） |
| I-2 | 直接送的提示會被 Controller 的「條件已齊，等待啟動。」蓋掉 | 接受。新增 `StartRejection` 類別、走 M9 管道；逾時由等待段的 owner 直接送（4.3、D-13）；第 1.2、5、6、11 節相應改寫；第 2 節第 10 點補事實 |
| m1 | 冪等與記帳要寫明：key、SID、200 ticks 起算、40 ticks 的意義 | 接受，4.1「等待段」、4.5 |
| m2 | 票的類型與等級；A 載入後自己的 load-sync 會協調一次 | 接受，4.1、4.6、第 10 節第 11 點 |
| m3 | 用 `scheduleBlockTick` 讓 B 刷新，不從 tick handler 重入 | 接受，4.1 |
| m4 | 外擴 2 格的防禦在 min 側有固定漏洞 | 接受。第 10 節第 9 點；3.6 的防禦限縮到會通知外擴 2 格的四種元件 |
| m5 | 不可破壞方塊的檢查對 tier 11 不會觸發 | 接受，第 10 節第 8 點、第 12 節第 2 點 |
| m6 | 寫入的元件可能讓目的地原有的東西掉成物品 | 接受，第 10 節第 7 點 |
| m7 | V08 的比較器 3 要等下一次刷新 | 接受，V08、4.4 |
| m8 | DESTROYED 列推論不可達 | 保留為防禦，4.3 表加註 |
| m9 | 9.2 清單不完整 | 接受。改成在 fixture 層統一「出發前讓 A 有電」，補上第二次盤點的案例，plan Step0 以 grep 重新盤點 |
| m10 | :1220 案要等 A 卸載 | 接受，9.1 |
| m11 | README 行號偏了 | 接受，`:319-329` |

## 實作後修訂（2026-12-17）

正文不動，以下取代或補充對應字句；版本號仍是 v1.0。程式在 C1 `5d107bb`、C2 `f7b166c`、D1 `940a817`。出處是 plan `docs/superpowers/plans/2026-12-17-projection-circuit.md` 的「讀碼勘誤」、本任務 note `docs/implementation-notes/2026-12-17-projection-circuit.md` 的各片結案，以及下面各點列的程式位置（`P/` 是 `src/main/java/dev/quantumchamber/`）。plan 讀碼勘誤第 1～5 點不改規則，只記在 plan。

### A. 驗收與做法的修訂（plan 讀碼勘誤第 6～9 點、V05）

- **R-1　V06 的層**（第 8.1 節 V06 的「層」欄）：
  - 原文：層是 M5，連續穿越時在投影 B 改電路、從 B 出發到新宇宙 C，C 是 B 改過的電路。
  - 改成：端到端放進 M7 ExploreTrip 段的既有案 `M7ExploreTripGameTests.b_to_new_c_full_trip`（出發之前在 B 的複製區加一格紅石塊，A 沒有；到 C 之後 C 帶著那一格）。另加 JUnit `CollapseTargetTest.sourceWorldIsTheDepartingChambersWorld`，驗 `CollapseTarget.ofExplore` 的來源世界是當站的世界。
  - 為什麼：「從投影艙出發」的完整旅程只有 M7 段的測試基礎設施做得到；在 M5 run 另建一套 fixture 工作量大。ExploreTrip 段只在 Windows、而且只在手動重型 CI 跑，所以另加 JUnit，讓這個性質每次 push 在兩個平台都驗到。
  - 出處：使用者 2026-12-17 15:59 AskUserQuestion，選「改在 M7 段＋補 JUnit」；原文在本任務 note「plan 審查與 V06 的層」。
- **R-2　票 FULL 之後不排 `scheduleBlockTick`**（第 4.1 節「等待段」第 4 點）：
  - 原文：「票 FULL 時，以 `scheduleBlockTick(B, Controller, 1)` 讓 B 在下一個 tick 刷新」。
  - 改成：不做這一步，靠 B 的定期刷新：A 載入之後最多 20 ticks 由 B 再呼叫一次 `startHome` 判定。玩家看得到的規則不變。
  - 為什麼：同一位置、同一種方塊的排程 tick 只排一次（`ChunkTickScheduler.scheduleTick`）；B 的 Controller 隨時都排著 20 ticks 的定期刷新（`P/chamber/ChamberControllerBlock.java:45` 的間隔、`:164-169` 的 `scheduledTick` 每次刷新之後重排、`:191-192` 的 `scheduleRefresh`），所以 1 tick 的那個會被丟掉。
  - 實作：`P/collapse/DepartureRootCheck.java` 類別說明「不主動刷新 B」。
- **R-3　載入票的等級**（第 4.1 節「等待段」第 2 點）：
  - 原文：「等級讓它們成為 FULL」。
  - 補充：用 radius 0（level 33，只到 FULL、不 tick），比照 `DestinationPreparer.DESTINATION_TICKET`；不用 `HomeRootTickets` 的 radius 2。ticket type 是新的 `quantumchamber_root_check`（`P/collapse/DepartureRootCheck.java:59`、`:68`）。
  - 為什麼：radius 2 會讓 A 一直 tick，A 的 Controller 每 20 ticks 協調一次；A 的 load-sync 在 END_SERVER_TICK 處理（`P/chamber/ChamberControllerLoadSyncQueue.java:32`），不需要 A 的 chunk tick。
- **R-4　`/reload` 之後的提示**（第 4.5 節「`/reload`」）：
  - 原文：「B 仍在要求出發時，下一次呼叫開新的一段（會再看到一次「正在檢查原艙…」）」。
  - 改成：開新的一段照舊，但「會再看到一次」不一定成立。
  - 為什麼：同一類提示在 200 ticks 內會被 `StartRejectionNotices.shouldSend` 去重。V10 不斷言這一句。
- **R-5　V05 的等價改法**（第 8.1 節 V05）：
  - 原文：在投影把拉桿關掉、加一個紅石塊，再到同一個宇宙（REPAIR），拉桿仍是關的、紅石塊還在。
  - 改成：在 `M10UniverseGameTests.m10_old_projection_stays_seven_after_upgrade`（M10 spec V10 的舊投影重訪）加斷言。第一次出現之後，在投影把複製來的紅石塊（Controller 上方 local (3,7,0)）拿掉，在另一個複製格 (5,7,1) 放一支關著的拉桿；重訪（REPAIR）之後兩格都維持改過的樣子。
  - 為什麼：兩者都在驗 [R3]「玩家在投影改的電路保留、修復不複製」。這個案本來就有第一次出現與重訪兩段，不必另建 fixture。

### B. 規則的補充

補 spec 字面沒涵蓋、或不精確的地方。以下是程式現行的行為。R-6～R-8 與 R-12 玩家看得到或縮小驗收，**使用者 2026-12-17 已同意**（合併前的終稿問題第 2、3 題，原文在本任務 note「整合裁示」節）；R-9～R-11、R-16～R-19 是實作細節，不改玩家看得到的規則。出處是 SDD ledger（`.superpowers/sdd/2026-12-17-projection-circuit/progress.md`，不進 git）的 `Ruling:` 各行。

- **R-6　停止要求之後第 41 tick 才釋放**（第 4.5 節「B 停止要求」；**使用者 2026-12-17 同意**）：
  - 原文：「最後一次呼叫之後 40 ticks 內沒有再呼叫，就釋放」。
  - 實作：B 最後一次要求之後超過 40 ticks 才釋放，也就是第 41 tick（`P/collapse/DepartureRootCheck.java:125` `next`，`now - lastRequestTick > STOP_TICKS`）。B 每 20 ticks 要求一次，所以玩家放棄之後約 21～41 ticks（約 1～2 秒）才釋放。
- **R-7　逾時要 B 仍在要求**（第 4.3 節表最後一列、第 4.4 節、D-9；**使用者 2026-12-17 同意**）：
  - 原文：「開段起 200 ticks 內 A 仍沒判定出來…而 B 仍在要求出發」。
  - 實作：開段滿 200 ticks 還沒判定，**而且** B 最後一次要求在 20 ticks 內，才逾時（送「原艙檢查逾時，請稍後重試」、設重試記號）。B 最後一次要求已超過 20 ticks（玩家開了門、放棄）時不逾時，交給 R-6 的靜默釋放。
  - 邊界：B 每 20 ticks 才要求一次，所以在 10 秒到點前約 1 秒內放棄，最後一次要求仍在 20 ticks 內，仍會逾時、送提示並設記號。
  - 為什麼：D-9 的本意是只有「A 不合格」與「檢查逾時」才設記號；玩家自己放棄不該收到逾時提示。
- **R-8　判定過又失效時重新起算**（第 4.3 節；**使用者 2026-12-17 同意**）：A 判定 READY 之後又變回沒載入（UNKNOWN，例如沒取到票、A 只靠別人載入）時，等待段重新起算 200 ticks（`P/collapse/DepartureRootCheck.java:141`、`:202` 的 `RESTART`）。spec 字面「開段起 200 ticks 仍沒判定」沒涵蓋這種情況；不重算，這一段會永不逾時。
- **R-9　同一個 B 位置換了 A**（第 4.1 節「等待段」第 1 點）：key 是 B 的（世界、位置）；等待段若屬於另一座 A（同位置換成另一座艙的投影），先釋放再重開（`P/collapse/DepartureRootCheck.java:143` `stale`）。這是防禦分支，由 JUnit `DepartureRootCheckTest.checkBranchesIncludingTheDefensiveOnes` 涵蓋。
- **R-10　艙忙碌的預檢經協調器走不到**（第 4.1 節第 1 步）：
  - 實作照做（`P/superposition/SuperpositionSessionManager.java:574`）。
  - 但經 Controller 的供電協調器時，艙忙碌（presence BUSY）就不會呼叫 `startHome`，所以這一步實際走不到。玩家看得到的效果（等待段結束、不再取票）由 R-6 的靜默釋放做到。
  - V10 第 6 輪改用直接呼叫 `startHome` 驗這一步。
- **R-11　「寫成」的判斷**（第 3.6 節、plan 讀碼勘誤第 5 點）：目的地那一格寫入前已經是要寫的狀態，也算寫成（`P/collapse/ProjectionCircuitCopier.java:126`、`:131`）。否則目的地本來就是石頭的支撐，會讓依附它的元件被誤擋。INFO 記錄分開報「新寫 N 格、原本就是 M 格」。
- **R-16　受保護的格在計畫階段先排除**（第 3.6 節第 3 點）：
  - 原文：「受保護的格本來就寫不進去，寫入被拒只算那一格沒寫成」。
  - 實作：算計畫時就以 `mayMutate` 排除（`P/collapse/ProjectionCircuitCopier.java:139`），和第 3.6 節第 1 點其他不寫的格同樣處理：不清容器、不算沒寫成、不記 WARN；依附它的元件同樣不寫（`P/collapse/ProjectionCircuit.java:134`、`:148`）。玩家看到的結果相同，也不會先清了受保護的容器才被拒。
- **R-17　目的地那一格的 chunk 不是 FULL 也不寫**（第 3.6 節第 1 點、D-11）：除了四種元件外擴 2 格的檢查，每一格（含支撐、拉桿、按鈕、紅石塊、紅石燈）都先看自己所在的 chunk（`P/collapse/ProjectionCircuitCopier.java:137`），即 D-11 的「chunk 不在」。第一次出現時，寫入之前已等預載範圍就緒（`P/collapse/DestinationPreparer.java:264`），所以只有重做（Controller 已在、不等預載）時才可能擋到。
- **R-18　來源的載入檢查範圍**（第 3.2 節最後一點）：實作檢查外框 11×11×11（local −2..8）涵蓋的 chunk，兩個等級都一樣（`P/collapse/ProjectionCircuitCopier.java:76`），是複製區的超集。寫投影的那一刻出發艙一定已載入（第 2 節第 4 點），推論不可達，不影響行為。
- **R-19　`startHome` 有三個呼叫點**（第 6 節）：第 6 節寫「`startHome` 只加一個呼叫點」；實際是艙忙碌時釋放等待段、核 A、checked ARMING 之後釋放等待段三處（`P/superposition/SuperpositionSessionManager.java:574`、`:575`、`:594`）。邏輯仍在 `DepartureRootCheck`。

### C. 驗收落點的修訂（第 8、9 節）

- **R-12　V03、V04 的掉落物**（第 8.1 節；AGENTS 紅線：縮小驗收；**使用者 2026-12-17 同意**）：
  - 原文：「預載範圍內沒有新產生的掉落物」。
  - 改成（測試照這個寫）：準備完成（READY）時檢查整個預載範圍；玩家抵達之後只檢查清場範圍（測試先清空的外框外擴 3 格，複製區整個在裡面，`M10UniverseGameTests.siteDrops`）。
  - 為什麼：chunk 開始 tick 之後天然地形會自己產生物品（例如雞下蛋、水流沖掉花），抵達後再看整個預載範圍會偶發紅燈。元件都在清場範圍內。
  - 這縮小了抵達之後的斷言範圍。使用者在合併前的終稿問題第 2 題選「同意這個範圍（建議）」，原文在本任務 note「整合裁示」節。
- **R-13　V12 的落點**（第 8.1 節 V12「A 已載入時不取票」）：`M7ExploreDepartureGameTests.projection_departure_rejects_unready_root` 以記錄型 backend 斷言成功出發時沒有加過載入票。
- **R-14　M10 stripped／removed 兩案**（第 9.1 節）：`m7_home_m10_stripped_root_trip_windows`、`m7_home_m10_removed_root_trip_windows` 的 A 斷電（`rootOff`）移到出發之後、選門之前（出發時 A 要有電）；斷言由 OFF 改成 RETURNING（旅程中 A 被占用）；尺寸斷言照舊。
- **R-15　M5 跨重啟鏈 Revisit 的 `deg-setup`**（第 9.4 節沒列到）：這條鏈的主題是「投影剛出現沒電」，會被電路複製破壞。testmod 加了只供測試的複製關閉開關（mixin `ProjectionCircuitCopySwitchMixin`、`CircuitCopySwitch`），只用在這一處；複製本身由本文 V03、V04、V07 與 M10 spec 的 V09、V15 驗。開關不進正式版。

### D. 已知限制的補充（第 10 節加第 13～15 點）

13. **紅石燈**：紅石燈穩定時可能讀到 2 格外的方塊；那個 chunk 沒載入時會同步載入一次，造成短暫卡頓。D-11 只要求四種會通知鄰格的元件（紅石粉、紅石火把、中繼器、比較器）外擴 2 格全 FULL，紅石燈不在內；要擋住就得縮小複製規則，不值得。
14. **等待中再關門**：只有開段那一次記下「正在檢查原艙…」；同一段裡之後的 REJECTED 不帶原因（第 4.1 節），所以把門打開之後、等待段靜默釋放之前（最後一次要求之後 40 ticks 內）用 Controller 再關門，會看到艙體字句「條件已齊，等待啟動。」，不會再看到「正在檢查原艙…」。照 spec。
15. **`failedSupports` 的執行期分支沒有測試走到**（`P/collapse/ProjectionCircuitCopier.java:82`、`:98`）：目前只有保護拒寫才走得到，而保護判斷已在計畫階段先擋下（`blocked`）。日後新增別的拒寫路徑時，這個分支要補測試。
