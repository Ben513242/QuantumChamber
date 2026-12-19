# M10 高階艙體（11×11×11 三層同心）：設計

- 日期：2026-12-15。分支 `codex/m10-advanced-chamber`（工作樹 `.worktrees/m10-advanced-chamber`），程式與 main `799e169` 相同。
- 狀態：**v1.1**（v1.0 於 2026-12-15 16:1x 採用；v1.1 加入使用者追加的天然基岩層裁示，見下方）。文末第 18 節有兩條勘誤（E-1、E-2，使用者 2026-12-16 同意）。v1.0 的兩題使用者都選建議項，原文在 M10 note「spec 裁示」節：
  - 第 16 節選「只有高階艙才帶」；
  - spec 選「照 v0.2 採用，寫 plan 並開始 P1」。
  
  採用時只改了本段、第 16 節與 D-7、7.1 的「待裁示」字樣，內容與 v0.2 相同。
- **v1.1（2026-12-15 18:2x）**：使用者追加裁示「照建議修，連 M9 內壁一起」，要求天然基岩層不轉換，見第 17 節；依此修訂 1.2、4.1、第 13 節、第 14 節。另外依 P3 兩席審查，在 3.4 補一句 RETURNING 的說明，第 15 節加第 9 條；這是既有規則的說明，行為不變。
- v0.2 之前的紀錄：
  - v0.1 經兩席審查：規格席 C0／I6／M8，技術席 C0／I4／M7。v0.2 窄審 10 項 Important 都修好，另找到 1 項 Important（N-I1：等級判定漏了 RETURNING 轉通電）與 5 項 Minor，已在本版修正。
  - v0.2 依 controller 讀碼核實後處理了每一項。兩席都指出的 I-1「從投影艙出發會拿到過期的 11」，改列為已知限制，見第 3.4、14、15 節。
  - 規格席 I-3 的存檔形狀改列第 16 節，待使用者裁示。
- 本文的「推論」都是讀碼推得，沒有實跑。程式行號以本工作樹為準，省略 `src/main/java/dev/quantumchamber/` 前綴；plan Step 0 會逐條再核一次。
- 範圍的唯一來源：
  - 評估報告四題：`docs/implementation-notes/2026-12-15-9x9x9-evaluation.md` 的「報告裁示」節；
  - spec 層級七題：`docs/implementation-notes/2026-12-15-m10-advanced-chamber.md` 的「範圍裁示」節；
  - 評估報告 `docs/superpowers/specs/2026-12-15-9x9x9-evaluation.md` 是讀碼事實的起點。
- 本文沒寫到的 M1～M9 契約一律維持原樣。要補充的既有條款集中列在第 13 節。

## 0. 來源標記

- `[E1]`～`[E4]`：評估報告的四題。
  - [E1]：現在開 M10，排在 Linux 前。
  - [E2]：11×11×11 三層同心。
  - [E3]：投影只帶外裝甲。
  - [E4]：同意兩處存檔 schema 變更。
- `[S1]`～`[S7]`：spec 層級七題。
  - [S1]：通電時保護外裝甲。
  - [S2]：投影佔整個 11×11×11。
  - [S3]：已出現過的宇宙維持原尺寸。
  - [S4]：正面整面讓開。
  - [S5]：外裝甲用基岩或合金。
  - [S6]：素面合金，輝光移到外側。
  - [S7]：其他維持現狀。
- `[D-n]`：controller 的技術決定，不是使用者裁示。理由與替代方案在第 9 節，使用者需要知道的整理在第 15 節。
- `M5:n`、`M7:n`、`M8:n`、`M9:n`：分別指 M5、M7、M8、M9 spec 的第 n 行：
  - M5 spec：`2026-10-01-m5-collapse-passage-design.md`；
  - M7 spec：`2026-11-13-m7-return-home-design.md`；
  - M8 spec：`2026-12-06-m8-continuous-travel-design.md`；
  - M9 spec：`2026-12-10-m9-chamber-polish-design.md`。

## 1. 範圍

### 1.1 名詞

座標一律是本體的 local 座標（`ChamberGeometry`）：x 向右、y 向上、z 向艙內；Controller 在 (3,6,0)，門在 z=0。

- **本體**：local 0..6 的 7×7×7，就是現在的艙（內部 5×5×5 加 1 層內壁）。
- **夾層**：與本體距離恰好 1 的那一圈，local −1..7 去掉本體，再去掉門前通道（正面 z=−1 那塊 7×7），共 337 格。
- **外裝甲**：與本體距離恰好 2 的那一圈，local −2..8 去掉 −1..7，再去掉門前通道（正面 z=−2 那塊 7×7），共 553 格。
- **門前通道**：z=−1、z=−2，x、y 都在 0..6，共 98 格（[S4]）。
- **外框範圍**：整個 11×11×11，local −2..8，共 1331 格。[S4] 說的「外框」是外裝甲在正面的那一圈，本文稱為「正面裝甲框」。
- **P1～P6**：第 11 節的切片代號，和裁示 [S1]～[S7] 無關。
- **tier**：艙的等級，7 或 11。7 就是現在的艙；11 是**高階艙**。
- **擁有格**：會被判定、保護、投影修復的格。tier 7 是本體（343 格）。tier 11 是本體加外裝甲（896 格），其中不變量格（外殼、Controller、門加上外裝甲）是 218＋553＝771 格。
- **高階投影**：ledger entry 的尺寸是 11 的投影。

### 1.2 玩家看得到的行為

1. 在 7×7×7 本體外面，隔 1 格夾層再包一圈外裝甲（基岩或合金，[S5]），正面整面讓開、本體凹進 2 格（[S4]），就是高階艙。夾層隨玩家放紅石、箱子或任何方塊，模組不讀（[E2]）。
2. 艙的等級在每次通電時判定（[S1]）。要升級或降級：先斷電、改外圈、再通電。
3. 高階艙通電期間，外裝甲和本體一樣拆不掉、炸不掉、推不動；夾層照常運作，可以用放在夾層的拉桿斷電（[S1]）。
4. 外裝甲裡的基岩會照內壁現行的條件換成素面合金；天然基岩層的基岩（內壁與外裝甲都算）維持基岩（v1.1，第 17 節）。呼吸輝光改在 11×11×11 的四個角柱外側（[S6]）。
5. 出發到**新**宇宙時，高階艙在那裡出現 11×11×11 的投影（[E3]、[S2]）：
   - 外裝甲是素面合金；
   - 夾層與門前通道是空氣；
   - 本體和現在一樣。
   第一次出現時，範圍內原有方塊與箱子被覆寫（不掉落）、範圍內的玩家死亡（掉落物移進艙內）、其他實體被移除。規則和現在相同，只是範圍變成 11×11×11。
6. 已經有這座艙投影的宇宙，維持第一次出現時的尺寸（[S3]）：舊的 7×7×7 投影不會長出外裝甲，也不會清掉旁邊的箱子。
7. 高階投影的外裝甲在平行宇宙裡挖不走、炸不掉（合金的維度閘門與免疫 tag，M9 6.1.8）。夾層與門前通道不保護，修復時也不碰，和艙內相同。
8. 其他都和 7×7×7 艙相同（[S7]）：走廊入口艙、艙內 5×5×5、門、燈號、能量柱、比較器、多人返還站位、出發與回家的流程。

### 1.3 交付（兩段，[E1]）

- **第一段（不改存檔、不碰投影）**：幾何與外裝甲判定、即時等級、外裝甲轉換、輝光。做完可以停下。
- **第二段（存檔、保護、投影）**：
  - 登記檔 schema 3 與等級判定時機；
  - 原艙外裝甲保護、重疊；
  - ledger schema 3；
  - 投影寫入、到達、衝突、保護索引、接管、HOME 端點；
  - 跨重啟鏈；
  - README 與人工驗收。

### 1.4 不做

- 外裝甲的新裝飾或新材質（[S6] 未選）；投影帶夾層（[E3] 未選）；舊投影升級（[S3] 未選）。
- 走廊入口艙變大；高階艙的其他玩法差異，例如人數或準備時間（[S7]）。
- 等級改變的文字提示：玩家看到的回饋就是外觀，包括外裝甲轉成合金與輝光移到外側（[D-11]，第 15 節）。
- 9×9×9 讀法、全面取代（評估報告第 3、5.4 節，[E2] 未選）。
- 新方塊、新方塊狀態屬性、新的 journal 欄位、新的 PersistentState。

## 2. 幾何

1. `ChamberGeometry` 現有的方法與 `requireLocalCoordinate`（`chamber/ChamberGeometry.java:19`、`:80-84`）不改：超出 0..6 仍丟例外，tier 7 的所有結果不變。
2. 新增一組不設範圍限制的轉換，以及依 tier 的集合與 bounds，放在 chamber 套件的新小類別（暫名 `ChamberTierGeometry`，[D-1]）：
   - `bounds(frame, tier)`：tier 7 等於 `ChamberGeometry.bounds(frame)`；tier 11 是外框範圍。
   - `armorCells(frame)`、`interlayerCells(frame)`、`frontPassage(frame)`：第 1.1 節的三組格。
   - `owns(frame, tier, pos)`：純幾何。tier 7 等於「pos 在本體 bounds 內」；tier 11 是「在本體內，或在外裝甲上」。
   - `invariant(frame, tier, pos)`：tier 7 等於現行 `onShell(本體 bounds, pos)`（`collapse/ProjectionProtectionIndex.java:423-427`）；tier 11 另加外裝甲。
3. 外框範圍與本體同中心（local 3,3,3）。11 格每邊仍小於 16，一座艙最多涵蓋 2×2 個 chunk，和 7 相同（推論）。
4. 可以重用不檢查範圍的 `ChamberSpaceCoordinates.block`（`chamber/ChamberSpaceCoordinates.java:9-13`）。

## 3. 外裝甲判定與等級

### 3.1 判定（第一段）

- 新小類別（暫名 `ArmorJudgment`），輸入 `ChamberBlockView` 與 frame，讀外裝甲的 553 格。每格都必須是 `ChamberCell.BEDROCK`，也就是基岩或任何狀態的合金（`chamber/WorldChamberBlockView.java:25-32`），否則不成立。
- 夾層、門前通道一律不讀。
- `ChamberDetector.validate`（`chamber/ChamberDetector.java`）不改，保護檔 `HomeClosure.java:353` 依賴它。等級 11 的條件是「`validate` 有效，而且外裝甲成立」。
- 判定只在外框範圍涵蓋的 chunk 都已載入時做（新增接受 `BlockBox` 的 `boundsLoaded`，比照 `ChamberPowerCoordinator.java:542-550`）。沒載入時，結果是「不明」。

### 3.2 即時等級（第一段，只用於外觀）

- 原艙每次刷新（`ChamberPowerCoordinator.refreshNow`）在外殼轉換之前算一次：外框範圍已載入、`validate` 有效、外裝甲成立，就是 11；否則 7。結果只放在記憶體（以 chamber uuid 為 key），不寫任何檔案。
- 每次刷新多讀 553 格，現在一次刷新最多讀 343×4 格（`ChamberPowerCoordinator.java:130`、`:145`、`:152`、`ChamberActivationService.java:68`）。不另做快取（推論：成本相當於多一次 `validate`）。
- 紅石時脈貼著 Controller（例如放在 (3,7,0)）會頻繁觸發刷新（`ChamberControllerBlock.java:154-161`），第一段的成本跟著放大。第一段是過渡，可以接受；第二段改成只在通電時讀。
- 第二段改用登記檔的 `Tier`（3.3），即時等級就移除。

### 3.3 登記等級（第二段）

- **時機**（[S1]「每次通電時判定」）：在 `refreshNow` 的身分核對（`ChamberPowerCoordinator.java:120-126`）之後、外殼轉換（`:151`）之前判定，所以也在 `reconcile`（`:163`）之前：
  - 第一次登記：併進 `:134` 的 `registerOrigin`，以帶 tier 的版本登記。`:141` 會立刻設成 POWERED，事後補判就錯過了。
  - record 的 `powerState` 不是 POWERED（OFF、UNKNOWN 或 RETURNING），而且這次刷新有電，也就是每次轉成通電。RETURNING 接上電之後會直接變成 POWERED，不經過 OFF（`ChamberPowerCoordinator.java:354`、`:362`、`:365-386`），所以 RETURNING 也要算（窄審 N-I1）。旅程途中 A 斷電又復電也會重判。外裝甲在非 OFF 期間受保護，所以結果通常不變；外框範圍沒載入時不判定（下一點），不會因此降級。

  放在外殼轉換之前，同一次刷新的外裝甲轉換才會用到新等級；放在 `reconcile` 之前，離開 OFF 時的 record 就已經是新等級（[D-2]）。
- **結果**：
  - 外框範圍沒全部載入：這次不判定，維持原等級；第一次登記時是 7（[D-3]）。
  - 外框範圍已載入、`validate` 有效、外裝甲成立，而且以 11 外框範圍檢查重疊沒有撞到其他已登記艙，就是 11。
  - 其他情況是 7，包括 11 外框範圍重疊（[D-4]）。
- **寫入**：值和 record 相同時不做事、不 markDirty。值不同時，在 `ChamberRegistry` 新增 package-private 的 `setTier`，依序：
  1. 以新外框範圍做重疊檢查（排除自己）；
  2. 以舊外框範圍從空間索引移除；
  3. 寫入新 record；
  4. 以新外框範圍加入索引；
  5. `changed.run()`。
  
  空間索引以 bounds 加入（`ChamberRegistry.java:115`、`:125`），所以必須照「先移除、再加入」的順序。
- **POWERED 期間不再判定**：外裝甲受保護（第 5 節），改不了；夾層的改變不影響等級。
- 已經是 POWERED 的舊艙（v2 存檔），等級是 7，要等下一次「斷電→通電」才會升級（[S1] 所選說明的字面意思）。

### 3.4 等級與世界不一致（已知）

- 通電中才補外裝甲：record 仍是 7，外裝甲不受保護、投影維持 7，輝光被擋在夾層裡。要等下次斷電再通電才升級（[S1]）。
  - 這裡的「通電中」指 record 是 POWERED。依 3.3 的時機，record 是 RETURNING 而且有電時（例如艙已停用、返還一直失敗），每次刷新都會重判，所以這段期間補齊外裝甲，下一次刷新就會升級（v1.1，P3 技術席 M-2）。
- 「OFF 且已核對」的空窗可以拆外裝甲。
  - 從投影艙 B 出發（M8）：不需要 A 有電，也不經過 A 的「斷電→通電」。A 的協調走 BUSY 分支（`ChamberPowerCoordinator.java:352-355`），不會重判。所以 A 斷電、拆外裝甲之後，record 仍是 11，從 B 去新宇宙仍會得到 11 的投影（兩席審查 I-1）。
  - 同一段期間，`revokeReconciliation`（`ChamberProtectionService.java:98-100`）讓 A 回到受保護，原本外裝甲的位置也被凍住：玩家放在那裡的方塊拆不掉，但不會吞物。
  - 這段期間，鄰艙要蓋進那個外框範圍也會被 OVERLAP 擋下，要等 A 再接上電（從 OFF 或 RETURNING 轉成通電都算，3.3）重判之後才會讓出。
  - 從 A 出發不會拿到過期的 11：出發前 A 一定先轉成通電，轉的那一刻就重判了。
  - 這只會在多人遊戲出現：有人在 A 拆外裝甲，同時另一人從 B 出發。單人遊戲時玩家在 B 就不在 A，沒有人能拆 A 的外裝甲；合金與基岩也不怕爆炸與凋零（推論）。列為已知限制（第 14、15 節）。
- 重開服後 `reconciledOffOrigins` 不持久（`ChamberProtectionService.java:30-31`），OFF 的 11 艙在協調之前連外裝甲一起保護。和現行行為一樣，只是範圍變大。

## 4. 外觀

1. **外裝甲轉換**（第一段）：
   - 新小類別在 `authorizedMutation` 裡，以 `DoorPanels.FLAGS` 把外裝甲裡的基岩寫成 `ModBlocks.ADAPTIVE_ALLOY.getDefaultState()`（素面：deco=0、facing=north，`AdaptiveAlloyBlock.java:30`、`:46`）。不通知鄰格，所以夾層的紅石不會因此觸發（同 M9 R-11「外殼轉換與裝飾寫入不通知鄰格」）。
   - 條件：
     - 內壁轉換的全部條件（`ChamberPowerCoordinator.java:151-160`、`convertsOriginShell` `:244-249`）；
     - 這次刷新的外裝甲判定成立，而且等級是 11。
       - 第一段：每次刷新的即時判定。
       - 第二段：只在等級判成 11 的那次刷新（第 3.3 節）。之後通電期間外裝甲受保護，不會出現新的基岩；OFF 期間可能過期的 11 也不會觸發轉換（規格席 M-6）。
     - 外框範圍已載入。
   - 判定讀 553 格時順便記下外裝甲裡有沒有基岩；沒有就不寫，不另外掃。
   - 第二段判成 11 的那次刷新，若不符合內壁轉換的條件，這次不轉，等下一次轉成通電判定時再轉；只影響外觀。例如 record 是 UNKNOWN 或 RETURNING（`convertsOriginShell` 要求 OFF 或 POWERED，`:247`），或艙內有人（presence 不是 NONE）。
   - 轉換寫入失敗只記 WARN，下一次判成 11 時再轉；結構判定本來就接受基岩，不轉也能用（同內壁，`ChamberPowerCoordinator.java:148-150` 的註解）。
   - 已是合金（任何狀態）的外裝甲格不改（[D-5]）。
   - 天然基岩層的格不轉，維持基岩（v1.1，第 17 節）。
   - 不寫 `DECO`、不呼叫 `ShellTargets.target(`，也不在 `ShellTargets.java` 加第二處 `setBlockState`。守門測試 `M9AppearanceWriteGuardTest` 用的是正規表達式（`:137`、`:162-167`、`:174`、`:179`、`:187`），這樣寫不會撞到它（[D-5]）。
2. **輝光**：`ChamberGlowEmitter.java:40` 改用 `bounds(frame, tier)`，chunk 檢查與取樣位置跟著動（`:41-46`）。`ChamberGlowPattern` 的垂直層數改成依 bounds 高度涵蓋到頂；取樣上限由 plan 定，不超過現行上限的兩倍（[D-6]）。tier 7 的輸出不變。
3. **投影的外裝甲**：投影寫入器照模板寫素面合金（第 6.2 節）。投影外觀維護（`ChamberPowerCoordinator.java:104-107`）只維護本體，不變。
4. 本體的裝飾、燈號、能量柱、門板拼圖都不變（[S6]、[S7]）。

## 5. 原艙登記與保護（第二段）

1. **`ChamberRecord`**：加第 10 個欄位 `tier`，compact 建構子只接受 7 或 11。
   - 保留 9 參數與 8 參數建構子，預設 7。T4 testmod `M7HomeClosureGameTests:1561` 用的是 9 參數建構子。
   - `ChamberRegistry.java:92`（`setEnabled`）與 `:106`（`setPowerState`）逐欄位重建時，必須明確傳 `current.tier()`。否則能編譯，等級卻會被悄悄重設成 7（[D-7]）。
2. **`registerOrigin`**：新增帶 tier 的版本，舊的 3 參數版本預設 7。T4 testmod 經 `ChamberActivationService.attemptArm` 走 3 參數版本（`M7HomeClosureGameTests:40/169/399/1488`、`M7HomeClosurePhases:429`、`M7HomeChainPhases:460`）。
3. **重疊**（`ChamberRegistry.java:37-43`）：雙方都用自己的外框範圍（tier 7 是本體，tier 11 是 11×11×11）。所以兩座高階艙的夾層不能相鄰共用；7×7×7 也不能蓋進高階艙的夾層（[D-4]）。
4. **擁有格查詢**：`ChamberRegistry.findAt` 改成「空間索引以外框範圍找候選，命中後以 `owns(frame, tier, pos)` 判斷」。tier 7 和現在完全相同。所有呼叫者因此語意一致：
   - `ChamberProtectionService.mayMutate`（`:114-127`、`:129-134`）不用改：外裝甲在「OFF 且已核對」之外拒絕未授權的寫入；夾層與門前通道沒命中，照常放行。
   - `SurvivalMining` 的 `insideRegistered`（`chamber/SurvivalMining.java:112`）與 `ChamberMaintenanceInteraction.java:69`：夾層與門前通道不算在艙內（[D-8]）。
   - `originAt`（只看 anchor）結果不變。
   - 投影保護索引的退化模式（`collapse/ProjectionProtectionIndex.java:339-341`）在 `findAt` 命中之後，另外以 `onShell(本體 bounds)` 過濾，實作時保留這層過濾（第 6.6 節，D-10）。
   - 沒有任何 production 呼叫者依賴「整個 bounds 都算命中」（技術席讀碼）。
5. **斷電的死結**：Controller 的鄰格裡只有上方 (3,7,0) 與前方 (3,6,−1) 在本體外，兩格都在夾層或門前通道，不受保護。玩家放在那裡的電源關得掉，協調器才能回到 OFF（評估報告第 5.2 節）。第 10 節 V06 驗證這件事。
6. 凋零、終界龍、爆炸、活塞：外裝甲的合金本來就在免疫 tag 裡（`src/main/resources/data/minecraft/tags/block/wither_immune.json`、`dragon_immune.json`），基岩本來就破壞不了。保護另外擋 `setBlockState` 路徑（`mixin/WorldSetBlockStateMixin.java`），和本體相同。

## 6. 投影（第二段）

### 6.1 尺寸的來源（[S3]、[D-9]）

在 `DestinationPreparer.project` 的接管處理之後、衝突檢查（`collapse/DestinationPreparer.java:224`）之前決定，依序：
1. 這座艙在這個宇宙已有 entry（`known` 有值，`:196`），就用 entry 的尺寸。
2. 沒有 entry：讀記憶體裡的艙登記 record（`ChamberRegistryState.get(server).registry().records().get(chamberUuid)`，前例 `collapse/TakeoverJudgment.java:118-128`）。
   - record 存在（含 destroyed），就用它的 `Tier`；
   - record 不存在（已移除，`ChamberRegistry.java:125`），用 7。
3. 11 外框範圍超出目的世界的高度範圍時用 7（防禦；推論：宇宙與主世界同高度時不可達，plan Step 0 核）。

規則補充：
- PENDING 寫入（`:229`）帶這個尺寸。之後一律用寫入結果的 `entry`（`:234`）的尺寸：既有 key 時，`CollapseAuthorities.writeProjection` 回傳 ledger 原本那筆（`collapse/CollapseAuthorities.java:612-613`），所以「既有 entry 優先」由結構保證。
- 讀記憶體裡的登記 record 不是讀 A 的世界方塊，不違反 M8 5.3 的「目的端不讀、不寫 A」（`M8:290`，第 13 節補充）。
- 尺寸在 PENDING 那一刻讀，不在出發時凍結（凍結要改 journal，不在 [E4] 同意的範圍）。所以旅程中途 A 斷電再通電改了等級，之後新到的宇宙會用新等級（第 15 節）。

### 6.2 寫入（`collapse/ProjectionWriter.java`）

1. 新增 `write(world, frame, mode, tier)`；3 參數的 `write` 保留、委派到 tier 7（testmod 有 43 處呼叫）。main 的 3 處呼叫（`DestinationPreparer.java:248`、`:284`、`:298`）改傳 entry 的尺寸。
2. testmod 的 `ProjectionWriterCrashWindowMixin.java:39`（`require=1`）與 `ProjectionWriteFaultMixin.java:21` 以完整描述子掛在 `write` 上，要改掛新的 4 參數方法；否則 crash 窗口與故障注入會失效。這兩個檔不是 M7 T4 檔（T4 清單見 M8 note :792）。`ProjectionWriterCrashWindowMixin.java:31` 掛在 `writeCell`（`PROJECTION_CELL_WRITTEN` 窗口，V15 要重用），`writeCell` 的簽名不改。
3. `targets(frame, mode, tier)`：
   - **FIRST_WRITE**：外框範圍 1331 格。
     - 本體照現行模板：外殼依 `ShellTargets.target`、Controller、門帶 panel、艙內 AIR，見 `:169-189`。
     - 外裝甲 553 格寫素面合金。
     - 夾層 337 格與門前通道 98 格寫 AIR。
   - **REPAIR**：不變量格。tier 7 是 218 格（照舊）；tier 11 是 771 格（加外裝甲）。夾層、門前通道、艙內不碰。
   - 寫入與寫後驗證共用同一份 targets（`:158`、`:220-231`），所以驗證範圍跟著改。
4. `loaded`（`:142`、`:245-251`）與 FIRST_WRITE 的擋人範圍（`:146-149`，`box(bounds)`）改用 `bounds(frame, tier)`。外框範圍的連續 box 只在一處推導（`ProjectionWriter.box`，`:253-256`），`ProjectionArrival` 共用它。
5. 寫入旗標、`Clearable.clear`、`authorizedMutation` 都照舊（`:55`、`:152`、`:210-217`）。

### 6.3 第一次出現（`collapse/ProjectionArrival.java`）

- `box`、`range`（`:152-159`）、`effects`（`:119-135`）、`arrive`（`:66-90`）都帶尺寸，由 `project` 從 entry 傳入。
- 範圍內玩家致死、非玩家實體移除、載具內容不掉落（`:174-197`）的規則都不變，只有範圍改成外框範圍（M8 R-1，`M8:956` 補充）。
- 致死後的掉落物仍移進本體艙內（`interiorBox`，`:79`），與尺寸無關。
- 粒子在外框範圍六個面的外側。
- 「寫入前先等預載範圍的 entity storage」（`DestinationPreparer.java:245`）用的是 `preloadChunks`，已涵蓋外框範圍（6.5），不變。
  - 但餘裕變小了：預載的方塊範圍是本體 bbox 外擴 3 格，外框範圍是外擴 2 格，只剩 1 格。
  - 實體存在「中心所在的 chunk」（`:242-243` 的理由）。中心在預載範圍外、半寬超過 1 格的大型實體，bbox 可能伸進外框範圍，但牠所在的 chunk 不在等待範圍內，第一次出現時可能漏移除。
  - 列為已知限制（第 14 節）。不擴大預載範圍：擴大會讓 `homeChunks` 超過 4 refs（6.5）。

### 6.4 衝突（[S2]）

- `DestinationPreparer.java:224` 以自己的外框範圍，對索引裡各筆 COMPLETE 的外框範圍（7 或 11）做 `intersecting`。相交就照現行規則進 SEALED(`PROJECTION_CONFLICT`)，永久封鎖（`M5:554`、`M5:741`）。
- 實體交叉檢查（`:212-223`，只看 Controller 那一格）不變。
- 範圍內別座艙的 PENDING，或不在 Controller 位置的別座 Controller，現行規則都不算衝突，照樣覆寫；M10 不改這一點（第 14 節）。

### 6.5 chunk 範圍

- `DestinationPreparer.volumeChunks`（`:446-452`，`:278` 使用；`CollapseService.java:739` 委派過去）改用外框範圍。這個集合是 `preloadChunks` 的子集（推論，見下一點），所以 `ready` 與 `save` 不受影響。
  - 保留 1 參數的 `CollapseService.volumeChunks(frame)`，代表 tier 7。`CollapseServiceTest:227` 呼叫它。
- 下列一律維持以本體 frame 推導，不改：
  - `PassageTransferPolicy` 的 `REACH`（`:36`）、`preloadChunks`、`homeChunks`（`:55-77`）；
  - `CollapseService.neighborhoodLoaded`（`:1112-1118`）。

  理由：
  - 預載範圍是本體 bbox 外擴 3 格，已涵蓋外裝甲的 ±2。
  - 改用外框範圍會讓 `homeChunks` 每軸最多 3 個 chunk、共 9 refs，超過 `SlotAllocator.java:43` 的上限 4。A 票與 B 收尾票就永遠取不到。
  - 保護檔 `HomeClosure`、`HomeRootTickets` 依賴這些函式，改了等於改保護檔的行為。

### 6.6 投影保護索引（`collapse/ProjectionProtectionIndex.java`）

- `Indexed.of`（`:432-434`）依 entry 的尺寸先算好外框範圍 bounds；`byChunk`（`:441-453`）與 `intersecting`（`:315-321`）用外框範圍。
- `protects`（`:327-343`）的不變量判斷改成 `invariant(frame, tier, pos)`。夾層、門前通道、艙內不保護。熱路徑仍是一次 chunk 查詢，加上每個候選固定次數的整數比較（推論 O(1)）。
- `load`、`confirmed`、`reconcileSite`、`with` 都經 `Indexed.of`，跟著改。`uniqueSite`（`:346-354`）只比 Controller 位置，不變。
- **退化模式**（`:337-342`，以登記檔保護）維持只保護本體外殼（`onShell(本體 bounds)`），不保護外裝甲（[D-10]，第 14 節）。

### 6.7 接管（M9 原地重建）

- 新艙接管舊外殼時，新的 COMPLETE 沿用被接管 entry 的尺寸（[S3]：這個宇宙的投影大小在第一次出現時已定）。寫在純函式 `ProjectionLedger.takeover`（`collapse/ProjectionLedger.java:189-210`）。
- 被接管的各筆 entry 尺寸不一致時，或本艙既有 PENDING 的尺寸和被接管的不同時，回 `CORRUPT`（防禦；推論正常流程不可達）。
  - 依現行慣例，純函式 `takeover` 遇到不合法的輸入丟 `IllegalArgumentException`（`ProjectionLedger.java:189-199`）。
  - 所以由 `CollapseAuthorities.writeTakeover` 在呼叫它之前先判斷，回 `CORRUPT`，比照 `:652-667` 的既有前置判斷，不讓例外丟到塌縮流程。
- 升級不是接管：同一顆 Controller 依 frame 回 EXISTING（`ChamberRegistry.java:32-35`），uuid 不變，走自己 entry 的 REPAIR。

### 6.8 HOME 端點（`collapse/HomeEndpointAuthority.java:85-90`）

- 現在以 6 欄 `Entry` 建 expected，再用 `equals` 比對索引與 ledger。entry 加了尺寸之後，高階投影會一律被判成 `ENTRY_AUTHORITY_INVALID`。
- 改法：
  - 比對索引那一筆時，比 chamber、universe、OVERWORLD、pos、facing、COMPLETE、未被接管，不比尺寸；
  - 再要求 ledger 那一筆等於索引那一筆（含尺寸）。
- `inspectEntry` 的簽名與 `EntryStatus`、`RootStatus` 兩個 enum 不變。`HomeClosure`（`:246`、`:251`、`:432`、`:435`）、`HomeRootFence`（`:109`、`:292-295`）、`HomeRootTickets`（`:66-67`、`:74`）都不用改。
- 尺寸不進 journal 的 `EntryEndpoint`（那會是 journal schema 變更）。

### 6.9 不變的部分

- 走廊入口艙與 lease 的 7×7 截面（`corridor/SlotAllocator.java:126-134`）。
- 進出走廊的座標換算（`superposition/SuperpositionSessionManager.java:929-936`、`:1652-1659`，以 Controller 與朝向為錨點）。
- 跨越判定：在門板中線，`collapse/PassageService.java:277-286`、`collapse/OriginDoors.java:977-982`；凹進去的 2 格在跨越之後。
- 返還站位：`transfer/ChamberReturnPlacement.java:58-85`。
- 走廊收尾的存檔點：`persistence/MeasuredWorldSaveCheckpoint.java:38`、`:68` 存的是返還者所在的本體，外圈不在交易裡被改動。
- HOME 回程不寫投影（`collapse/HomePassage.java` 只在 `:488` 呼叫 `writeProjection`，那是一般門收斂後把讀到的 entry 原樣再寫，尺寸跟著 entry 走）。

## 7. 資料契約

### 7.1 艙登記檔 schema 3（`data/quantumchamber_chambers.dat`，[E4]）

- 版本由內容決定（[D-7]，比照 M9 的 ledger）：
  - 任何一筆 record 的 tier 是 11，就寫 3，而且只有 tier 11 的 record 帶 `Tier`（int，值只能是 11）；
  - 否則寫 2，位元組和現在相同。
- 讀入：
  - 接受 1、2、3。`PowerState` 的讀取條件從 `schemaVersion == 2` 改成 `>= 2`（`chamber/ChamberRegistryState.java:203`）。
  - v3：沒有 `Tier` 的 record 是 7；`Tier` 不是 int 或不是 11 就丟例外；整份 v3 至少要有一筆 `Tier`，否則版本與內容不符。
  - v1、v2：出現 `Tier` 就丟例外。
  - 丟例外會讓登記檔進 loadError、拒絕覆寫，開服由 `requireHealthy` 擋下（`:77-82`、`:125-133`；`ChamberProtectionService.java:39-40`）。
- 沒有高階艙的世界，登記檔照寫 v2、位元組不變。T4 testmod 的 `M7HomeChainPhases:909`（`registryBytesFromCrash`）比對同一次執行裡開頭（`:315`）與當機時（`:746`）的 SHA-256，不受影響。
- 本節的形狀（只有高階 record 帶 `Tier`、版本由內容決定）由使用者在第 16 節選定。
- 降版：M9 以前的版本讀到 v3 會拒絕開服（`:94`），所以有高階艙的世界不能再用舊版開。

### 7.2 projection ledger schema 3（`data/quantumchamber_projections.dat`，[E4]）

- `Entry` 加欄位 `tier`，`Site` 與 `sameSite`（`collapse/ProjectionLedger.java:47-54`、`:99-102`）不含尺寸。保留 6 參數與 7 參數建構子，預設 7（test 31 處、testmod 34 處不改）。
- 只有 tier 11 的 entry 帶 `Tier`（int，值只能是 11）。鍵集合是「依 Status 的基本鍵（`:40-43`），加上可選的 `Tier`」。
- 版本由內容決定：

  | 版本 | 內容 |
  |---|---|
  | 1 | 沒有 SUPERSEDED，也沒有 `Tier` |
  | 2 | 至少一筆 SUPERSEDED，沒有 `Tier` |
  | 3 | 至少一筆 `Tier`（SUPERSEDED 可有可無） |

  decode 接受 1、2、3，宣告與內容不符就拒絕（`:241-242`、`:260-263`）。
- 寫入規則（`CollapseAuthorities.writeProjection`，`:595-626`）：
  - `withStatus`、`superseded`（`ProjectionLedger.java:86-93`）保留尺寸。
  - 請求 PENDING、既有 PENDING 或 COMPLETE 時（`:612-613`）：照舊回傳既有那一筆（UNCHANGED 或 ALREADY_COMPLETE），請求的尺寸不同也一樣（既有 entry 優先，6.1），不算 CORRUPT。
  - 請求 COMPLETE、既有 PENDING 而尺寸不同時：回 CORRUPT，比照 `:609-611` 的 site 不符，不讓 `with` 的例外丟出。正常流程不可達，因為 production 的 COMPLETE 都由 entry 的 `withStatus` 產生（`DestinationPreparer.java:308`）。
  - `with`（`:154-172`）：既有 key 前進時尺寸不得改變，否則丟 `IllegalArgumentException`（ledger 的不變量）。
  - WRITTEN 回傳 ledger 實際寫入的那一筆，不是傳進來的那筆（現在 `:625` 回傳傳入值）。
  - `ProjectionProtectionIndex.confirmed`：同一個 key 的尺寸和索引裡的不同時丟 `IllegalArgumentException`（現在 `:247` 只比 `sameSite`）。這樣索引與 ledger 不會出現同 key 不同尺寸，6.8 的 HOME 端點比對才可靠。
  - 接管見 6.7。
- 舊檔：v1、v2 照舊讀，沒有高階投影時照舊寫，位元組不變。
- 降版：M9 以前的版本讀到 v3，會判「不支援的 projection ledger schema」，比照 M9 7.1（`M9:857-860`）：
  - 投影權威損壞、保護索引退化；
  - 所有新的 PREPARE 永久封存；
  - 所有投影艙變成未核實，在平行宇宙的人回不了家。
  
  README 要寫明。

### 7.3 不變的格式

- journal（envelope、RecordVersion、`EntryEndpoint`、`RootAnchor`）、單 SID 收據、Controller block entity NBT、allocation ledger、catalog、discovery、entropy。
- 方塊與方塊狀態：沒有新方塊、沒有新屬性；外裝甲用現有的合金預設狀態。

### 7.4 舊存檔與降版總表

| 存檔內容 | M10 讀入 | 之後用 M9 開 |
| --- | --- | --- |
| M9 存檔 | 照舊。所有艙是 7；POWERED 的艙要等下次斷電→通電才判等級 | — |
| M10 存檔，沒有任何高階艙，也沒有高階投影 | — | 可以：兩個檔都還是 v2 以下 |
| M10 存檔，有高階艙（登記檔 v3） | — | **不可以**：開服被擋（7.1） |
| M10 存檔，有高階投影（ledger v3） | — | **不可以**：所有投影艙未核實（7.2） |

## 8. 重啟、當機與恢復窗口

1. **PENDING 重做**：當機後，列經 `CollapseService.java:625` 或 `HomePassage.java:610` 回到 `project`。`:229` 得到既有 PENDING，`writeMode` 判成 FIRST_WRITE（`DestinationPreparer.java:431-437`），尺寸取自 entry，重做外框範圍 1331 格。
2. **寫完、存檔點之前當機**（M5 w4b 的窗口）：磁碟上沒有投影，PENDING 帶尺寸，重啟後照 1 重做。
3. **COMPLETE 之後**：修復照 entry 的尺寸，只修不變量格。
4. **存檔點前後的再驗**（`DestinationPreparer.java:284` 在存檔點之前、`:298` 在之後）用 REPAIR，不含夾層與門前通道。FIRST_WRITE 之後被填回的夾層不會再清（第 14 節）。
5. **登記等級寫入與當機**：`setTier` 和其他 record 變更一樣，在下一次世界存檔時寫出。當機時沒存到，就回到舊的等級，下次斷電→通電再判（推論；和 `setPowerState` 同一條路徑）。
6. **接管後重啟**：沿用 M9 的 takeover 鏈，尺寸隨被接管的 entry。
7. **新增跨重啟鏈（1 條，2 phase）**：
   - 防的風險：ledger v3 往返，以及高階 FIRST_WRITE 寫到一半當機之後，重做是否照 entry 的尺寸，也就是夾層有沒有清空、外裝甲有沒有補齊。只有跨 JVM 才走得到 v3 的開服載入與索引重建。
   - 做法：比照 M9 另立的表（`M9TakeoverRecoveryProbe`），不動 `M5CollapseRecoveryProbe.PHASES` 與 W10。窗口重用 `PROJECTION_CELL_WRITTEN`，由鏈自己給條件。
   - 斷言：
     - 重啟時磁碟上是 PENDING 而且 `Tier`=11；
     - 重做後外裝甲 553 格是合金、夾層與門前通道是空氣；
     - COMPLETE 也帶 `Tier`=11。
   - 掛進既有的 `cross-restart-native` job，這不是新增 CI 段（AGENTS「新增 M5 chain 時同時改」的常規）。比照 M9 的 `m9Takeover` 要改：
     - testmod 的新 probe entrypoint 與 `fabric.mod.json`；
     - `build.gradle` 的新 run 設定（比照 `:124-138`）；
     - `m5-collapse-probe.ps1` 的鏈表、context 與彙整（比照 `$m9Chains` `:102-106`、`:502-505`、`:719-740`）；
     - `cross-restart-check.ps1` 的預期清單與 phaseTable 核對（比照 `:7`、`:31`）；
     - `build.yml` 的 `-Only`（`:489-491`）與 artifact 路徑（約 `:507-516`）。

     行號由 plan Step 0 再核。
   - 用時：M5 跨重啟 step 實測 2837 秒（重型 CI 49463284978），上限 60 分；69 個 phase 平均約 41 秒，加 2 phase 約多 1.5 分（推論）。

## 9. 技術設計決定與理由

| 編號 | 決定 | 理由 | 不選的替代 |
| --- | --- | --- | --- |
| D-1 | 新幾何放 chamber 套件的新小類別，`ChamberGeometry` 現有方法與範圍檢查不動 | tier 7 的結果逐位元相同；放寬 `requireLocalCoordinate` 會讓 `isShellCell(-1,…)` 靜默回錯答案；chamber 不得引用 collapse（`ChamberCollapseDependencyGuardTest`） | 放寬範圍檢查；`ChamberFrame` 加 tier（會改 record 的 equals，HomeClosure 等處直接 `new ChamberFrame(pos, facing)`） |
| D-2 | 等級在外殼轉換與 `reconcile` 之前判定；第一次登記時併進 `registerOrigin` | 同一次刷新的外裝甲轉換要用新等級；離開 OFF 時 record 就是新等級，之後任何時點讀到的都一致。`start` 只到 STAGING，投影的 PENDING 要到 COLLAPSING 才寫，所以投影端本來就晚好幾個 tick 才讀（技術席 M-7 更正 v0.1 的理由） | 在 `setPowerState(POWERED)` 之後補判（第一次登記會錯過，`:141` 立刻設成 POWERED） |
| D-3 | 外框範圍沒全部載入時這次不判定、維持原等級；第一次登記時是 7 | 判定時機包含 RETURNING 轉通電（旅程途中也會發生），「沒載入就判 7」會只因為 chunk 載入順序把高階艙降級，之後的新宇宙就變小。拆外裝甲需要有人在場，那時 chunk 已載入，「維持原等級」留下過期 11 的機會很小（v0.2 窄審 N-I1 後改，v0.1 是「判成 7」） | 判成 7（旅程途中可能被誤降級）；這次不轉通電（改變通電的時序，牽動協調器） |
| D-4 | 11 外框範圍和其他已登記艙重疊時判成 7，不判 INVALID；重疊雙方都用自己的外框範圍 | 不新增失敗方式，舊的 7×7×7 照舊能用；外框範圍不重疊，投影在任何宇宙都不會互相覆寫 | 判 INVALID（艙突然不能用）；只比擁有格（兩座艙可共用夾層，投影的夾層清空會蓋到鄰艙的外裝甲） |
| D-5 | 外裝甲轉換另開小類別，只把基岩寫成合金預設狀態；已是合金的不改 | 玩家放下的合金本來就是預設狀態（`AdaptiveAlloyBlock.java:70-72`）；不寫 `DECO`、不經 `ShellTargets.target(`，守門測試的「外殼寫入恰好一處」不受影響 | 擴充 `ShellTargets`（守門測試會紅，要改測試的規則） |
| D-6 | 輝光層數依高度涵蓋到頂，取樣上限至多加倍 | 現在 4 層×1.9 格只涵蓋約 7 格高（`ChamberGlowPattern.java:27-28`），11 格時上段沒有粒子 | 層數不變（高階艙上半段沒有輝光） |
| D-7 | 兩份存檔的版本都由內容決定，只有高階的列帶 `Tier`；`ChamberRecord` 逐欄重建時明確帶 tier。登記檔的形狀和 [E4] 所同意的「每筆加欄位」不同，已由使用者在第 16 節選定（選項 A） | 沒蓋高階艙的世界兩個檔的位元組都不變，可以用 M9 開；改寫的位元組只出現在真的有高階艙的世界 | 登記檔一律寫 v3、每筆都帶 `Tier`（評估報告 5.2 的形狀）：所有 M10 存過的世界都不能用 M9 開。T4 的 `registryBytesFromCrash` 比的是同一次執行的前後位元組，兩種形狀都不受影響，不是選擇的理由（v0.1 寫錯，已更正） |
| D-8 | `findAt` 改成擁有格語意，保護、生存挖掘、維護互動一起適用 | 夾層與門前通道「隨玩家放」（[E2]），通電時也要挖得動、改得動 | 只改 `mayMutate`（生存挖掘與維護互動仍把夾層當艙內） |
| D-9 | 新宇宙的尺寸：先用既有 entry，再用登記 record（含 destroyed），沒有 record 就是 7；在 PENDING 那一刻讀 | 不需要 journal 欄位；M8 D-7（`M8:590`）寫明「拆除當下已在進行的一般門旅程照常走完」，不能因讀不到而卡住；M8 出發時本來就讀 chamber registry（同一行的 `resolveEntry`），讀記憶體裡的登記 record 是既有做法 | 出發時凍結（journal schema 變更，未獲同意）；讀不到就等待或封存 |
| D-10 | 退化模式只保護本體外殼 | 退化模式以登記檔保護，但每個宇宙的投影尺寸可能和原艙現在的等級不同；用登記等級會漏保護或凍住地形。M5 §9.3 本來就寫明退化模式不是完整的超集（`M5:572`） | 依登記等級保護外裝甲 |
| D-11 | 不加等級改變的文字提示 | [S7]「沒有其他玩法差異」；外裝甲轉成合金與輝光外移就是回饋 | 加 actionbar 提示（新的玩家可見規則，要另問） |

## 10. 驗收

### 10.1 自動驗收

每列都至少有一項精確斷言。層的代號：
- J：JUnit。
- G：default GameTest。
- M5：M5 GameTest run。類別要列進 `gates.ps1` 的 `$M5RunClasses`（`:417`），每個案例各自一個 batch，並留下恰好一行 `M5_UNIVERSE_CATALOG_DELTA`（`:418-445`）。
- M7：既有的 M7 段。batch 前綴是 `m7_home`，由 `gates.ps1:373` 的 `Batch-Scope` 分流，案例要列進 `scripts/verification/m7-inventory.json`。不新增段。
- X：跨重啟鏈。

保護相關的斷言一律針對保護本身（`ChamberProtectionService.mayMutate`，或未授權的 `setBlockState` 回 false），不用「爆炸、活塞」當證據。合金本來就有 3,600,000 的爆炸抗性與 `PistonBehavior.BLOCK`（`registry/ModBlocks.java:50-52`），保護失效時那些斷言照樣會過（技術席 M-3）。

| 編號 | 內容 | 防的風險 | 層 |
| --- | --- | --- | --- |
| V01 | 幾何：四個朝向下，外裝甲 553、夾層 337、門前通道 98、外框範圍 1331、tier 11 不變量格 771；tier 7 的 `bounds`、`owns`、`invariant` 和現行逐格相同 | 誤判、保護範圍錯 | J |
| V02 | 外裝甲判定：完整成立；缺任一格（含角、含正面裝甲框）不成立；夾層與門前通道放任何方塊都不影響；四個朝向 | 誤判結構 | J |
| V03 | 登記檔 codec：v1、v2 照舊讀；只有 7 的世界寫出 v2，位元組和現在相同；v3 往返；v3 沒有 `Tier`、`Tier` 不是 11、v2 帶 `Tier` 都拒讀，而且拒絕覆寫 | 壞檔 | J |
| V04 | 等級時機：<br>• 第一次登記判 11；<br>• 斷電、拆一格外裝甲、通電，判 7；<br>• 通電中補外裝甲，維持 7；<br>• RETURNING 接上電轉成 POWERED 時也重判；<br>• 外框範圍沒載入：第一次登記判 7，已登記的維持原等級（JUnit 以注入的載入判斷驗證，GameTest 周邊 chunk 都已載入，構造不出來）；<br>• 11 外框範圍撞鄰艙判 7；<br>• `setEnabled`、`setPowerState` 保留 tier。<br>保護跟著 `setTier` 更新：<br>• 升成 11 之後外裝甲格的 `mayMutate` 為否；<br>• 降成 7 之後同一格放行；<br>• 鄰艙可以在讓出的外框範圍內登記。 | 等級錯、壞檔、保護殘留 | J＋G |
| V05 | 重疊：7×7×7 蓋進高階艙夾層，登記回 OVERLAP；兩座高階艙外框範圍相接（不重疊）可以各自是 11 | 投影互相覆寫 | J |
| V06 | 原艙保護：<br>• 通電時外裝甲每一面（含正面裝甲框）的 `mayMutate` 為否；<br>• 玩家破壞被擋下時方塊還在、沒有掉落物；<br>• 夾層的紅石線、中繼器、拉桿照常改變狀態；<br>• 用夾層的拉桿斷電後，協調器回到 OFF，外裝甲才放行；<br>• 夾層與門前通道的方塊通電時照常可挖。 | 保護失效、複製、斷不了電 | G |
| V07 | 外觀：外裝甲的基岩在內壁轉換的條件下轉成合金預設狀態，鄰格的觀察者沒有觸發；已是合金的格不改；輝光樣本在外框範圍四角外側、涵蓋到頂；tier 7 輸出不變；`M9AppearanceWriteGuardTest` 照舊通過 | 吞物（夾層紅石被觸發）、外觀回歸 | J＋G |
| V08 | ledger codec 與寫入契約：<br>• v1、v2 位元組不變；只有 11 帶 `Tier`；版本與內容不符拒讀；`Tier`=7 拒讀；<br>• `with` 拒絕改尺寸；`withStatus`、`superseded` 保留尺寸；<br>• `writeProjection`：請求 COMPLETE、既有 PENDING 尺寸不同時回 CORRUPT；WRITTEN 回傳 ledger 實際寫入的那筆；<br>• `confirmed` 對同 key 改尺寸丟例外；<br>• 接管沿用尺寸，不一致時 `writeTakeover` 回 CORRUPT、不丟例外。 | 壞檔、回不了家 | J |
| V09 | 高階 FIRST_WRITE：<br>• 1331 格逐格符合：外裝甲是合金、夾層與門前通道是空氣、本體照舊；<br>• 夾層位置原有的箱子內容被清、不掉落；<br>• 分別站在門前通道（z=−1）與夾層的兩名玩家都死亡，掉落物在本體艙內；<br>• bbox 只貼著外框範圍外側一面的玩家活著；<br>• 夾層裡的非玩家實體被移除。 | 範圍錯（仍是 7 的錯誤實作會過不了）、誤殺 | M5 |
| V10 | REPAIR 與舊投影：高階投影只修 771 格，玩家放在投影夾層的方塊與箱子不動；7 的舊投影在原艙升級成 11 之後再造訪，仍是 7，舊外殼旁 2 格內的箱子內容不變 | 吞物 | M5 |
| V11 | 尺寸來源：<br>• 從原艙出發：新宇宙取登記 Tier；已有 entry 時用 entry；record 已移除時用 7。〔M5〕<br>• 從 7 的舊投影出發（M8）到新宇宙得到 11。〔M7 ExploreTrip 段〕<br>• A 斷電並拆掉外裝甲之後（record 仍是 11），從 B 出發得到 11。這是 3.4 的已知行為，用來固定實際行為。〔M7 ExploreTrip 段〕 | 尺寸錯 | M5＋M7 |
| V12 | 衝突：<br>• 拆掉的舊艙留下的 COMPLETE 投影，只和新高階艙的外框範圍相交、不和本體相交，進 `PROJECTION_CONFLICT`；<br>• 完全在外框範圍外，照常。 | 覆寫鄰艙 | M5 |
| V13 | 投影保護：<br>• 外裝甲格的 `mayMutate` 為否，玩家破壞與流體被擋，挖不到掉落物；<br>• 夾層與門前通道放行；<br>• 退化模式下只有本體外殼為否。 | 白拿、保護失效 | M5 |
| V14 | HOME 端點：<br>• 高階投影當 B 端點時，`inspectEntry` 回 `VALID`（`HomeEndpointAuthority.java:18`），不是 `ENTRY_AUTHORITY_INVALID`；<br>• 從高階投影經走廊回家：HOME 列移除，玩家在 A 的艙內；<br>• 另一案：A 本身是高階艙（門凹進 2 格），回家位置照舊在本體艙內。 | 回不了家 | M7 EntryTrip 段 |
| V15 | 跨重啟：第 8 節第 7 點 | 壞檔、吞物 | X |
| V16 | tier 7 回歸：既有 JUnit、GameTest、原生鏈全部照舊通過，案數不少於現在 | 回歸 | 全部 |

W10（m5 舊存檔→現版）：存檔格式有改，第二段結束時在本機跑一次（AGENTS「W10」）。

### 10.2 人工 smoke（代操作要另外取得授權）

用白話寫成「項目、做法、預期」，比照 M9 的 H 列：
1. 生存模式蓋一座高階艙，通電後外裝甲的基岩換成合金、輝光在外側角柱。
2. 出發到新宇宙，投影有外裝甲、夾層是空的，門前 2 格可以走出去。
3. 回到原艙，用夾層裡的拉桿斷電，再拆外裝甲。
4. 不蓋外裝甲的 7×7×7 艙照常出發與回家。

### 10.3 完成門檻

- 每片照 Tier 1：`gradlew test` 加受影響的 GameTest 類別或段。push 交給 CI。
- 合併 main 之前，在分支上手動 dispatch 重型 CI，Windows 各 job 都要綠。
- 第二段結束時本機跑 W10。
- 第二段的高風險片（第 11 節）做兩席審查，加上邊界測試，只對壞檔、吞物、死鎖做少量定向負控；其他片一席審查。
- 新 GameTest 依 batchId 前綴分流到 default run、M5 run 或既有的 M7 段（第 10.1 節的層），不新增 CI 段。
- 案數下限新增時不必改（`scripts/verification/ci-results-check.ps1:6`）。
- M7 段只在重型 CI 跑，所以動到 M7 段的片，Tier 1 要在本機跑受影響的段（`m7-ci-gametest.ps1 -Segment <段名>`）。

## 11. 切片與修改範圍

| 片 | 內容 | 主要檔案 | 風險／審查 |
| --- | --- | --- | --- |
| P1 | 幾何、外裝甲判定、JUnit（V01、V02） | 新的 chamber 小類別 | 一般／一席 |
| P2 | 即時等級、外裝甲轉換、輝光；GameTest 的 builder overload，以及 11 用的錨點或模板（V07）。現行錨點 `ChamberGameTestBuilder.CONTROLLER`＝(7,7,4)（`:13`）會讓外框範圍落到 y=−1，超出 `m1_empty`（16×12×16）、在批次之間殘留。高階艙改用 y≥8 的錨點或另開較大的模板，只在 testmod；M5、M7 的 fixture 同步 | `ChamberPowerCoordinator`、新的轉換小類別、`ChamberGlowEmitter`、`ChamberGlowPattern`、testmod builder | 一般／一席。**第一段到此結束** |
| P3 | 登記檔 schema 3、`ChamberRecord.tier`、等級時機、`setTier`、重疊、`findAt` 擁有格、保護與生存挖掘（V03～V06） | `ChamberRecord`、`ChamberRegistry`、`ChamberRegistryState`、`ChamberPowerCoordinator`、`SurvivalMining`、`ChamberMaintenanceInteraction` | **高風險**（壞檔、保護失效、斷不了電）／兩席 |
| P4 | ledger schema 3、`Entry.tier`、`with`、接管、`HomeEndpointAuthority`（V08；V14 在 P5 之後以 M7 EntryTrip 段驗） | `ProjectionLedger`、`CollapseAuthorities`、`ProjectionTakeover`、`HomeEndpointAuthority` | **高風險**（壞檔、回不了家）／兩席 |
| P5 | 投影寫入、尺寸來源、到達、衝突、volumeChunks、保護索引；testmod 兩個 writer mixin 改掛新簽名（V09～V14） | `ProjectionWriter`、`DestinationPreparer`、`ProjectionArrival`、`ProjectionProtectionIndex`、`CollapseService` | **高風險**（吞物、誤殺、白拿）／兩席 |
| P6 | 跨重啟鏈（V15）、W10、README（降版表與已知限制）、人工 smoke 說明 | 第 8 節第 7 點列的檔（testmod probe 與 `fabric.mod.json`、`build.gradle`、`m5-collapse-probe.ps1`、`cross-restart-check.ps1`、`build.yml`）、README | 一般／一席 |

**保護檔與 T4 檔**：
- 三個保護檔（`HomeClosure`、`HomeRootFence`、`HomeRootTickets`）與 M7 T4 testmod 檔都不改。
- 前提：
  - 評估報告第 1 節的五條：
    - `validate` 的語意與簽名不改；
    - `homeChunks` 不改；
    - `ChamberOriginAuthority` 與 `Home` record 不加欄位；
    - `ChamberFrame` 的兩參數建構不改；
    - `RootEvent` 不加值。
  - `ChamberRecord` 的 9、8 參數建構子與 `registerOrigin` 的 3 參數版本保留（第 5 節第 1、2 點）。
  - `inspectEntry` 的簽名與兩個 enum 不變（6.8）。
  - testmod 以反射取用的名字不改（含 T4 檔，技術席 I-4）：
    - `ChamberRegistry` 的欄位 `records`：`M7HomeClosureGameTests` 經 `M4CandidateTestAccess.get(registry, "records")`；另外還有 `M7HomeAuthorityGameTests:140`、`M7HomeDoorGameTests:1917`、`M7HomeEntryGameTests:1157` 等處；
    - 欄位 `projectionIndex`（`M11PersistenceProbe:142`、`M12PersistenceProbe:163`）；
    - 方法 `PassageTransferPolicy.homeChunks(ChamberFrame)`（`M7HomeClosureGameTests`、`M7HomeClosurePhases:888`）。
  - 1 參數的 `CollapseService.volumeChunks(frame)` 保留（6.5）。
- 實作中若發現非改不可，停下來問使用者。

## 12. 會受影響的既有測試

- `ChamberRegistryStateTest`：`:68`（只跑 `{1,2}`）、`:120`（斷言寫出 2，只有 7 時仍成立）、`:125-133`（拿 3 當不認得的版本）。推論：宣告 3、但沒有 `Tier` 的檔仍會因版本與內容不符被拒，結果照舊；改成 4 更清楚。由 plan 決定。
- `M9ProjectionLedgerSchemaTest:130`（拿 3 當不支援的版本，fixture 只有 SUPERSEDED）：推論仍因版本與內容不符被拒；同上。
- `M9AppearanceWriteGuardTest`：照舊通過（D-5）；外裝甲轉換的新類別不在它的掃描規則內，由 V07 的行為測試涵蓋。
- testmod 的 `ProjectionWriterCrashWindowMixin`、`ProjectionWriteFaultMixin`：改掛新簽名（6.2）。
- `CollapseServiceTest:227`：呼叫 1 參數 `volumeChunks(frame)`，保留舊簽名，所以不用改（6.5）。
- 加進 M7 段的新案例要列進 `m7-inventory.json`，`m7-ci-gametest.ps1` 要求精確相等。這不是 T4 檔。
- 其餘測試透過保留的建構子、3 參數 `write` 與 1 參數 `volumeChunks`，推論不用改；plan Step 0 編譯確認。

## 13. 取代與補充的既有條款

下列句子在高階艙（tier 11）時改讀如下；tier 7 照原文。

- M5 §9.2（`M5:543`、`:547`、`:551`）：「寫完整的 7×7×7」改讀為「寫完整的外框範圍」；夾層與門前通道比照艙內清成空氣。修復的不變量格加上外裝甲；「不碰 interior」也適用於夾層與門前通道。
- M5 §6.5（`M5:382-383`）：entry 欄位加可選的 `Tier`；既有 entry 的尺寸和本次請求不同時以 entry 為準，不算 `AUTHORITY_CORRUPT`。
- M5 衝突（`M5:554`）：「目的 volume」改讀為「本艙外框範圍，與既有投影各自的外框範圍相交」。
- M5 §9.3（`M5:562-572`）：不變量 cell 加外裝甲；退化模式只保護本體外殼（D-10）。
- M8 5.3（`M8:283-290`）：
  - ALREADY_COMPLETE 的 REPAIR 與 PENDING 的 FIRST_WRITE 都照 entry 的尺寸；
  - 新宇宙的尺寸依 6.1；
  - 「目的端不讀、不寫 A」不包括讀記憶體裡 A 的登記 record。
- M8 R-1（`M8:956`、`:968`、`:979`、`:983`、`:1026-1028`）：「目的世界的 7×7×7」改讀為「目的世界的外框範圍」；粒子在外框範圍外側。
- M8 V23、V24（`M8:1013-1014`）的「218 個不變量 cell」「343 格」是 tier 7 的數字；tier 11 對應 771 與 1331 格。
- M9 6.1.1（`M9:675`）「原艙整個 7×7×7」改讀為「原艙的擁有格」；R-11（`M9:1619`）「保護只涵蓋 7×7×7，外層任何人都能拆」改讀為「高階艙通電時保護本體與外裝甲；夾層任何人都能改」。
- M9 7.1（`M9:837`、`:843`）：`SchemaVersion` 可以是 3，規則見 7.2。`M9:848`「既有 key：site 必須相同；只能 PENDING→COMPLETE」加上「尺寸也不得改變」；`:849` 接管寫入的新 COMPLETE 沿用被接管 entry 的尺寸（6.7）。
- M9 7.1 的 `M9:863` 與 7.4 的 `:900` 寫的「chamber registry 不變」，以及 M5 `:579`「不改 `ChamberRegistryState`：仍是 schema v2」，由本文 7.1 取代。
- M9 第 29 條使用注意（`M9:1736`）「外層夾層與裝甲不受保護、不會出現在投影艙」：只適用於沒有成為高階艙的外包艙。
- M8 5.3 `M8:287`「清空艙內 5×5×5」：高階投影另外清空夾層與門前通道。`:288` 的「目的 volume」與 `:289` 的「清空該處艙內容器」：範圍改讀為外框範圍。
- M9 6.1.7 第 5、6 點（`M9:773` 起）的「已登記原艙的範圍」：改讀為擁有格，夾層與門前通道不算（5.4，D-8）。
- M9 R-6（`M9:1532`）「只看幾何（7×7×7、投影不變量 cell 的位置）」：幾何依 tier。
- M9 R-11（`M9:1619`）前半句「投影艙在平行宇宙只出現 7×7×7 本體，夾層與裝甲不會跟過去」，以及 H09（`M9:1610`）的「投影艙只有 7×7×7」：沒有成為高階艙的外包艙照舊；高階艙依本文第 6 節。
- M9 6.1.5 的外殼轉換（`ShellTargets.convert`），tier 7 與 tier 11 都適用（v1.1，第 17 節）：「基岩轉成合金」改讀為「天然基岩層以外的基岩轉成合金」。原艙與投影的外觀維護一律適用。

## 14. 已知限制

- 等級只在轉成通電時判定：通電中補外裝甲不會升級；撞到鄰艙時判成 7；外框範圍沒載入時維持原等級；都沒有文字提示（D-3、D-4、D-11）。
- 新宇宙的尺寸在 PENDING 那一刻讀登記等級，旅程中途改了等級，之後的新宇宙就跟著變（D-9）。
- 同一座艙在不同宇宙可能大小不一（[S3]）。
- 高階投影第一次出現時覆寫與致死的範圍是 11×11×11，比 7×7×7 大很多（[S2]）。
- 範圍內有別座艙的 COMPLETE 投影就永久封鎖；外框範圍比本體大，封鎖機會變多（[S2]）。
- 範圍內別座艙的 PENDING 照樣覆寫（現行規則）。
- 投影的夾層與門前通道不保護、不修復，可能被玩家堵住；FIRST_WRITE 之後、存檔點之前被填回的夾層不會再清。
- 退化模式不保護外裝甲（D-10）。
- 多人遊戲時，A 斷電、拆掉外裝甲之後，從投影艙 B 去新宇宙仍會得到 11 的投影；這段期間 A 原本外裝甲的位置被凍住，鄰艙也蓋不進那個外框範圍，要等 A 再接上電重判（3.4）。
- 第一次出現前等 entity storage 的餘裕只剩 1 格：中心在預載範圍外、半寬超過 1 格的大型實體可能漏移除（6.3）。
- 有高階艙或高階投影的世界不能再用 M9 以前的版本開（7.4）。
- 天然基岩層（第 17 節）：
  - M10 之前已經轉成合金的天然基岩不會轉回去，因為分不出來源；
  - 終界的出口傳送門、折躍門、黑曜石柱頂的基岩不在跳過範圍內；
  - 天然基岩層以外、玩家用創造模式放的基岩照常轉換；
  - 只涵蓋原版地形生成的基岩高度：資料包改過的地形、或自訂超平坦層裡的基岩不在範圍內。

## 15. controller 讀法與決定（待使用者知悉）

以下是起草時 controller 自己定的技術決定或讀法，裁示沒有直接涵蓋，但玩家看得到後果。使用者確認 spec 時一併看過：

1. **撞到鄰艙時判成 7；外框範圍沒載入時維持原等級**（D-3、D-4）：高階艙不會因此不能用，只是這次不算高階，沒有文字提示；下次轉成通電再判。「轉成通電」包含旅程中 A 斷電後復電（3.3）。
2. **7×7×7 不能蓋進高階艙的夾層**（D-4 後半）：重疊以外框範圍計，登記會失敗；兩座高階艙的夾層也不能共用。
3. **不加等級改變的提示**（D-11）：外裝甲轉成合金、輝光移到外側就是回饋。
4. **M9 存檔裡已經通電的艙**，要先斷電再通電才會判等級（3.3）。
5. **新宇宙的尺寸在 PENDING 那一刻定下**（D-9），不是第一次出現時：
   - 旅程途中 A 改了等級，之後的新宇宙跟著變；
   - PENDING 已寫成 11、投影還沒出現就中斷時，之後再去仍照 11 寫；
   - 原艙已移除時用 7。
6. **原地重建接管舊外殼時，沿用舊外殼的尺寸**（6.7）：[S3] 問的是同一座艙的舊投影；延伸到原地重建、UUID 不同的新艙，是 controller 的讀法。理由是接管走 REPAIR，若改成 11，夾層不會清空、外裝甲會包著原地形，門口也可能被堵住。
7. **從投影艙出發可能拿到過期的 11**（3.4，多人遊戲限定）：A 再接上電就重判。列為已知限制，不另加機制。從 A 出發不會發生。
8. **退化模式不保護外裝甲**（D-10）：只在投影權威損壞時發生。
9. **紀錄是 RETURNING、而且有電時，每次刷新都重判**（v1.1，3.3、3.4）：例如艙已停用，或返還一直失敗。這段期間補齊外裝甲，下一次刷新就升成 11；門一直是混合狀態時，`validate` 無效，會降成 7。這是 3.3 時機規則的字面結果，P3 實作後才發現，會向使用者說明。

## 16. 使用者裁示（2026-12-15 16:1x 已決定）

使用者選「只有高階艙才帶（建議）」，也就是下面的選項 A。題目與選項原文在 M10 note 的「spec 裁示」節。

1. **艙登記檔的形狀**（D-7、7.1；規格席 I-3）。[E4] 同意的是評估報告 5.2 的做法：登記檔加「尺寸等級」欄位、版本從 2 升到 3；報告寫的是每筆都加。存檔形狀屬於紅線，由使用者決定。
   - **選項 A（controller 建議）：只有高階艙那筆帶 `Tier`，有高階艙時才寫 v3，否則照寫 v2。**
     - 好處：沒蓋高階艙的世界仍可以用 M9 開。
     - 代價：解碼規則多兩條（v3 至少要有一筆 `Tier`；v1、v2 不得帶 `Tier`）；最後一座高階艙降級或拆除時，檔案會退回 v2。
     - 和 ledger 的做法一致。
   - **選項 B：每筆都帶 `Tier`（7 或 11），一律寫 v3。**
     - 好處：形狀單純。
     - 代價：所有 M10 存過的世界都不能用 M9 開。
   - 兩者的實作量相當，都不影響 T4 測試。

第 15 節若有不同意見，改完再送審。

## 17. 追加裁示：天然基岩層（2026-12-15 17:3x，v1.1）

原文與 controller 讀法在 M10 note 的「天然基岩層裁示」節。

- **問題**：外殼與外裝甲的轉換會把世界生成的基岩也轉成合金，而「OFF 且已核對」時生存玩家挖得動合金（`chamber/SurvivalMining.java` 的 `permits`）。結果是可以挖穿主世界最底層，或打穿地獄頂。M9 的內壁轉換已經是這樣，M10 只是把範圍擴大到外裝甲。
- **規則**：下列兩種格不轉換，維持基岩：
  - 所在世界最底下 5 層（`bottomY`～`bottomY+4`），每個維度都算；
  - 地獄的 y=123～127。

  適用於 M9 的內壁轉換（`ShellTargets.convert`，原艙與投影的外觀維護都算）與 M10 的外裝甲轉換（4.1）。`validate` 與外裝甲判定都不變，基岩照樣算數。
- **只跳過基岩**：這些高度上已經是合金的格，照常依裝飾表修正狀態。這只是合金之間換裝飾，不會從基岩生出合金。
- **不做**：
  - 已經轉好的合金不轉回去；終界結構不在範圍內（第 14 節）。
  - 投影寫入器（FIRST_WRITE／REPAIR）不變，照樣寫合金：投影在平行宇宙，生存玩家挖不動（`SurvivalMining` 定義第 3 點）。投影的外觀維護共用 `ShellTargets.convert`，所以也會跳過基岩層。
- **驗收**：
  - JUnit：判定的邊界，三個原版維度都測。
  - default GameTest：
    - 7×7×7 艙的地板、高階艙外裝甲的底面落在底下 5 層時，那些格維持基岩，其他格照常轉換，高階艙仍判成 11；
    - 兩案都先斷言前提：那些格確實在 `bottomY+4` 以下。
- **切片**：P3a（plan），一席審查。

## 18. 勘誤（2026-12-16，使用者同意）

正文不動，以下兩點取代正文的對應字句。使用者裁示原文在 M10 note 的「勘誤與人工 smoke 裁示」節。

- **E-1**（第 13 節「M5 §6.5」那一條，與 7.2 的寫入規則）：第 13 節「既有 entry 的尺寸和本次請求不同時以 entry 為準，不算 `AUTHORITY_CORRUPT`」只適用於「請求 PENDING」：既有 PENDING 或 COMPLETE 時，照舊回傳既有的那一筆。「請求 COMPLETE、既有 PENDING 而尺寸不同」照 7.2 回 CORRUPT。實作（`CollapseAuthorities.writeProjection`）與 V08 的測試本來就照這個讀法；正常流程走不到這個分支，因為 production 的 COMPLETE 都由 entry 的 `withStatus` 產生。
- **E-2**（10.1 V11 第一點的層別）：「record 已移除時用 7」從原艙出發走不到。M5 的閘門要求原艙登記紀錄存在，否則不會進 PREPARE（`CollapseService.java:1105-1109` 一帶）。所以這一點改在 M7 ExploreTrip 段驗：`M7ExploreTripGameTests.m7_home_m10_removed_root_trip_windows`，情境是從投影艙出發、出發後原艙紀錄消失。規則本身另由 JUnit `M10ProjectionTierTest` 涵蓋。斷言內容不變，只是層別由〔M5〕改為〔M7 ExploreTrip〕。

## 修訂（2026-12-17，投影艙複製紅石電路＋A 沒電時投影艙不能出發）

正文不動，以下取代對應字句。規則與編號見 [投影艙電路 spec](2026-12-17-projection-circuit-design.md)（下稱「本文」）。使用者裁示原文在 G2 note `docs/implementation-notes/2026-12-17-g2-exploration-log.md` 的「下一個任務的裁示：投影艙複製紅石電路」與「下一個任務的追加裁示：A 沒電時的出發規則」兩節，設計裁示在本任務 note `docs/implementation-notes/2026-12-17-projection-circuit.md` 的「設計裁示」節。實作後的補充見本文文末「實作後修訂」。
- **PC-1**（[E3]，`M10:26`；1.2 第 5 點「夾層與門前通道是空氣」，`M10:67`；1.4「投影帶夾層（[E3] 未選）」，`M10:87`；6.2「夾層 337 格與門前通道 98 格寫 AIR」，`M10:214`）：
  - 原文：投影只帶外裝甲，夾層與門前通道是空氣。
  - 讀為：模板照舊寫空氣，之後依本文第 3 節複製電路；沒複製的格仍是空氣。
- **PC-2**（1.2 第 1 點「夾層…模組不讀」，`M10:61`；3.1「夾層、門前通道一律不讀」，`M10:109`）：判定等級時仍不讀；投影第一次出現時，複製電路會讀出發艙的夾層與門前通道。
- **PC-3**（V09，`M10:406`；人工 smoke 第 2 點「夾層是空的」，`M10:421`）：A 的夾層沒有紅石元件時照舊；有時依本文 V03。
- **PC-4**（第 14 節，`M10:506`）：夾層與門前通道不保護、不修復，照舊；複製來的電路同樣不保護、不修復。
- 不變：第一次出現的範圍 11×11×11、致死與移除（M10 6.3）。複製區依目的投影的尺寸決定，不看出發艙的等級（本文 D-12）。

## 修訂（2026-12-19，小收尾 1.3.2）

正文不動，以下取代對應字句。依據 [小收尾 spec](2026-12-19-small-wrapup-design.md) 3.2 與第 4 節；使用者裁示原文在 note `docs/implementation-notes/2026-12-19-small-wrapup.md` 的 Step0 第 2、3 題。
- **SW-1**（第 14 節「終界的出口傳送門、折躍門、黑曜石柱頂的基岩不在跳過範圍內」，`M10:513`；第 17 節「不做：…終界結構不在範圍內」，`M10:562`）：原版終界（`World.END`）的基岩不論高度都不轉，內壁與外裝甲都算。已經轉成合金的格不轉回；資料包自訂、類似終界的維度不在範圍內。主世界與地獄的規則不變。
- **SW-2**（6.1 第 2 點「record 存在（含 destroyed），就用它的 `Tier`」）：不補 GameTest，以文字結案。正式流程拆艙時以 `removeOrigin` 整筆移除紀錄，建立紀錄一律 `destroyed=false`，其他寫入只複製原值，所以 `destroyed=true` 只可能從存檔解碼出現；規則本身由 JUnit `M10ProjectionTierTest` 以注入的 record 覆蓋。
