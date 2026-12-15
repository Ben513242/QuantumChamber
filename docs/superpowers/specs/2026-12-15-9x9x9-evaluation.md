# 9×9×9 高階艙體：唯讀評估

測試分層整理的合併、工作樹退役與 CI 讀回，記在 [9×9×9 note 的 Step0 節](../../implementation-notes/2026-12-15-9x9x9-evaluation.md#step0測試分層整理的合併與工作樹退役2026-12-15)。

- 日期：2026-12-15。分支 `codex/9x9x9-eval`（工作樹 `.worktrees/9x9x9-eval`）。程式碼事實讀自 `7bf5410`，它的 `src/` 與 main `799e169` 相同。
- 範圍裁示的原文在 note 的「範圍裁示」節：唯讀評估，以「與 7×7×7 並存的高階艙體」為主，另附「全面取代」的比較。
- 本檔不改 `src/`、測試或 binding spec。文中「事實」都附 `檔案:行號`；「推論」與「建議」是 controller 的判斷，不是使用者裁示。
- 名詞：
  - **本體**：現在的 7×7×7（5×5×5 內部＋1 層內壁），Controller 在 local (3,6,0)，門在 z=0 面。
  - **外圈**：包在本體外面的方塊。
  - **原艙 A**：玩家蓋的艙。
  - **投影**：旅程中在平行宇宙寫出的艙。
  - **tier**：艙的等級，7×7×7 或高階。

## 1. 結論

**建議做法：做法 B「投影帶外裝甲、不帶紅石夾層」，分兩段做。**
- 第一段：只做判定與外觀（＝做法 A），不碰投影、不改存檔格式。
- 第二段：投影帶外裝甲，需要兩處存檔 schema 變更。
- 第一段做完可以停下，再決定要不要做第二段。

使用者要估的三件事（右欄都是 controller 的建議，待第 7 節第 3、5、8 題裁示）：

| 問題 | controller 建議 |
|---|---|
| 外裝甲與紅石夾層要不要納入判定 | 外裝甲納入（認哪些材質見第 7 節第 8 題）。夾層不納入：玩家自由放紅石，不判定、不保護。 |
| 投影時帶不帶過去 | 帶外裝甲，不帶夾層。投影照固定模板一律寫模組合金；合金有維度閘門，也免疫凋零與終界龍。 |
| 夾層裡的紅石與容器帶過去，會不會複製或吞物 | 會，所以不建議帶（第 5.3 節）：<br>• 照抄：每去一個新宇宙就複製一份容器內容。<br>• 搬移：跨兩個世界的寫入不是原子的，當機時會複製或吞物；回程還要寫回 A，違反 M7、M8 的 binding spec，也要改保護檔 `HomeRootTickets`。 |

**建議排程**：評估之後就開 M10 做高階艙體，排在 Linux dedicated server 支援之前。理由：
1. 保護檔在做法 A、B 都不用改，存檔變更是「舊檔讀成 7×7×7」的加法，風險可控。
2. 測試分層剛整理完，新測試會自動收進現有的 CI 段，不需要新增 CI 段。
3. Linux 支援可能改到驗證規則（「只以 Windows 驗證」）。先做高階艙體，Linux 支援驗證時就能一次涵蓋最終的功能與存檔格式。

**最大的風險**：
1. **尺寸本身還沒定**（第 3 節）。5×5×5 內部加內壁是 7，再加 1 圈就到 9，放不下「夾層＋裝甲」兩圈。設計圖與貼文的說法互相矛盾，開工前要先定。
2. **原艙保護不能直接擴到整個外圈。** 現行保護擋下範圍內所有未授權的方塊變更，夾層的紅石會被凍住，艙可能永遠斷不了電（第 5.2 節「原艙保護」）。保護只能涵蓋裝甲格。
3. **做法 B 有兩條新的吞物路徑**（第 5.2 節）：
   - 同一位置的舊 7×7×7 投影被修復成高階時，貼著舊外殼放的容器內容會被清掉；
   - 外圈可能蓋到鄰艙投影的外殼、門或 Controller。
   兩條都要在設計時處理。改用全尺寸的衝突檢查後，永久的 `PROJECTION_CONFLICT` 封鎖也會變多。
4. **兩處存檔 schema 變更**：艙登記檔與投影 ledger。這是紅線，要先問使用者（第 7 節第 4 題）。

**不會碰的地方**：做法 A、B 都不改保護檔 `HomeClosure`、`HomeRootFence`、`HomeRootTickets`，前提是：
- 不改 `ChamberDetector.validate(view, frame)` 的語意與簽名（`HomeClosure.java:353` 呼叫它）；
- 不改 `PassageTransferPolicy.homeChunks(frame)`（`HomeRootTickets.java:74`）；
- 不在 `ChamberOriginAuthority` 或 `Home` record 加欄位（`HomeRootFence.java:211-213`、`:289-290` 建構它們）；
- 不改 `ChamberFrame` 的兩參數建構方式（`HomeClosure.java:313`、`:447`、`:513` 與 `HomeRootTickets.java:74` 直接 `new ChamberFrame(pos, facing)`）；
- 不新增 `ChamberCollapsePort.RootEvent` 的值（`HomeRootFence.java:291-296` 對它做窮舉 switch，加值就要改這個保護檔；和第 7 節第 7 題「旅程中外圈被拆」直接相關）。

三個保護檔本身都沒有任何幾何常數（grep `OUTER_SIZE|ChamberGeometry|interiorBox|bounds(` 為 0 筆）。

## 2. 現況（事實）

1. **幾何全由 frame 與常數推導。**
   - `ChamberFrame` 只有 controllerPos 與 outwardFacing（`chamber/ChamberFrame.java:6`）。
   - 常數 `OUTER_SIZE = 7`、`INTERIOR_SIZE = 5`、`CONTROLLER_LOCAL_POS = (3,6,0)`（`chamber/ChamberGeometry.java:11-13`）。
   - `localToWorld` 拒絕 0..6 以外的座標（`:19`、`:80-83`），所以外圈目前無法定址。
   - `ChamberRecord` 沒有尺寸欄位（`chamber/ChamberRecord.java:10-19`）。
2. **判定只讀 7×7×7。**
   - `ChamberDetector.validate` 只走 local 0..6（`chamber/ChamberDetector.java:11-13`）。
   - 規則：(3,6,0) 是 Controller，門 25 格全開或全關，其餘 192 格是基岩或合金。
   - 所以玩家今天在外面自己包一圈，不影響判定；這就是 M9 的 H09（M9 spec `:1610`、R-11 `:1619`）。
   - main 裡有 15 處呼叫 `validate`，其中一處在保護檔 `HomeClosure.java:353`。
3. **投影不複製任何容器或方塊實體。**
   - 寫入器只靠 frame 推出固定模板，寫出 7×7×7（`collapse/ProjectionWriter.java:169-189`）。
   - 每格寫入前先 `Clearable.clear`，再以 `NOTIFY_LISTENERS|FORCE_STATE|SKIP_DROPS` 寫入（`:55`、`:209-216`）。
   - 第一次寫入時，Controller 的 block entity 必須是新建的（`chamberUuid() == null`，`:226`）。
   - spec 原句：
     - M5 §9.2「block entity 用預設值，不複製來源的身分欄位」（`2026-10-01-m5-collapse-passage-design.md:537`）；
     - 「interior 5×5×5 清成 AIR；volume 內原本的方塊與 block entity 直接覆寫，不掉落物品」（`:543`）；
     - M5 §2「只傳送玩家本人。掉落物、投射物與坐騎不會跟著穿過」（`:50`）。
   - 也就是「人旅行、艙不旅行」：A 與每個宇宙的投影各有一份獨立的內容。
4. **回程不寫 A。** M7 §2：「成功時同樣不寫／清空 A 的艙體或內容，不執行 FIRST_WRITE 或修復。」（`2026-11-13-m7-return-home-design.md:48`）。§8 也有同義句（`:212`）。
5. **原艙保護。**
   - 每次 `setBlockState` 都先問 `ChamberProtectionService.mayMutate`（`mixin/WorldSetBlockStateMixin`）。
   - 登記範圍內的格，要等艙是「OFF 而且這次開服已核對」才放行（`chamber/ChamberProtectionService.java:114-127`）。
   - 這個判斷只查記憶體裡已發布的登記索引，不讀 PersistentState（類別說明 `:16`）。所以它推導不出「這座艙現在是不是高階」，tier 要先存在登記紀錄裡。
6. **chunk 票。**
   - 預載範圍是本體 bbox 水平外擴 3 格：`REACH = 1`（`collapse/PassageTransferPolicy.java:36`）加 `FULL_MARGIN = 2`（`universe/TransferSafety.java:24`）。
   - A 票每份最多 4 個 chunk refs，超過就拒絕（`corridor/SlotAllocator.java:43`；M7 §7 `:195`）。
   - 外圈在 ±1（9×9×9）或 ±2（11×11×11），都已在現有範圍內，票的範圍不必動。
7. **走廊入口艙固定 7×7×7。**
   - 模板在 `corridor/SessionEntranceAllocator.java:22-35`，overlay 343 格在 `corridor/CorridorGeometry.java:152-174`。
   - 開服時，journal 裡已存的走廊 lease 必須是 7×7 截面，否則丟出 `LEASE_BOUNDS_INVALID`（`SlotAllocator.java:126-134`）。
8. **存檔裡沒有任何尺寸欄位。**
   - 艙登記檔：`SCHEMA_VERSION = 2`（`chamber/ChamberRegistryState.java:36`；NBT 鍵是 `SchemaVersion`）。版本不是 1 或 2 就進 loadError（`:92-94`），此時拒絕覆寫（`:130-133`），開服由 `requireHealthy` 擋下（`ChamberProtectionService.java:38-42`）。多出來的 key 會被忽略。
   - session journal、HOME 列、projection ledger 都是 exact-key 解碼，多一個 key 就拒讀（`persistence/SessionRecoveryRecord.java:354-355`、`:366`；`persistence/HomeJournalCodec.java:96-97`；`collapse/ProjectionLedger.java:234-249`）。

## 3. 尺寸的歧義（開工前要先定）

**事實：說法互相矛盾。**
- 指向「外面 2 圈」的說法：
  - 貼文：「三層同心結構」、「內部的 7×7×7…外包一層紅石夾層＋外裝甲」（M9 note 約 737～740 行）；
  - 圖的「水平三層剖面」是外裝甲、紅石、內壁三層。
- 指向「外面 1 圈」的說法：
  - 圖的標題「9×9×9」、「總體積 729 BLOCKS」；
  - 貼文的「內層：5×5×5 淨空艙室（x, y, z = 2..6）」（M9 spec `:1378` 的 controller 說明引用了這句）。在 9 格座標裡，這只容得下本體外 1 圈。
- 算術：5（內部）＋2×1（內壁）＝7；外面 1 圈＝9，2 圈＝11。

**事實：正面與供電的限制。**
- 外圈在正面一定要讓出 5×5 的門，否則玩家進不去。
- Controller 的六個鄰格裡，只有上方 (3,7,0) 與前方 (3,6,−1) 在本體之外，兩格都落在外面第 1 圈。現在的紅石輸入與比較器只能放這兩格。
- 測試慣例裡用 (3,7,0) 供電的有 120 處。

**三種讀法：**

| 讀法 | 外面第 1 圈 | 外面第 2 圈 | 優點 | 代價 |
|---|---|---|---|---|
| **G1：11×11×11 三層同心**（controller 建議） | 紅石夾層：玩家自由放，不判定、不保護、不投影 | 外裝甲：全部合金，判定、可保護、可投影 | 外裝甲是完整的一圈，規則簡單；Controller 的兩個鄰格落在夾層，供電與比較器照現在的方式放；符合「三層同心」與圖的剖面 | 名稱要改；佔地 11³；門前與 Controller 前都是 2 格深；投影時夾層格與正面通道寫什麼要另定（第 7 節第 6 題）；GameTest 現行錨點會讓外圈落到模板外，要改錨點或另開模板（只在 testmod） |
| **G2：9×9×9，外圈只當裝甲** | 外裝甲（全部合金），留門口與 1～2 格供電口 | — | 和標題、729 格、貼文座標一致；測試模板放得下 | 沒有獨立的紅石夾層，紅石只能放在供電口或裝甲外面 |
| **G3：9×9×9，外圈混合** | 同一圈裡指定哪些格是裝甲、哪些格給紅石 | — | 名稱與夾層都保留 | 裝甲有缺口；判定、保護、投影都要逐格分類，規則最複雜 |

以下工作量以「外面 1 圈」估。G1 多出來的部分：
- 判定多讀外裝甲圈：每次 343＋602＝945 格（現在是 343 格），夾層 386 格不讀；
- 投影第一次出現時的清除範圍變大；
- GameTest 要改錨點或另開模板。

這些不改變做法之間的排序。

## 4. 影響面表

「A／B／C」是第 5 節的三個做法。改動量：小＝1～3 檔，中＝4～8 檔，大＝9 檔以上或碰到核心流程。「風險」是改錯時會發生的真實問題。

| 子系統 | 主要檔案（事實出處） | A | B | C | 風險 | 紅線 |
|---|---|---|---|---|---|---|
| 幾何與判定 | `ChamberGeometry`、新的外圈判定小類別、`ChamberCell`（`ChamberCell.java:3-10` 只有 5 種）；`validate` 語意不動 | 小 | 小 | 小 | 誤判結構 | 無 |
| 艙紀錄與重疊 | `ChamberRecord`、`ChamberRegistry.java:37-43`（重疊）、`:131-133`（bounds）、`ChamberRegistryState` | 無（tier 即時推導） | 中：登記檔升 v3 加 `Tier` | 同 B | 壞檔、鄰艙共用外圈 | B、C：存檔 schema |
| 原艙保護 | `ChamberProtectionService`、`SurvivalMining.java:92-104` | 無（外圈照舊不保護） | 中：只保護裝甲格 | 中 | 夾層被凍住、斷不了電 | 玩法規則 |
| 外觀 | `ShellTargets`（整份以 7 為準，`:27-28`、`:72-107`）、`AdaptiveAlloyBlock.DECO`、`ChamberGlowEmitter`／`ChamberGlowPattern`、投影外觀維護 `ChamberPowerCoordinator.java:104-107`、守門測試 `M9AppearanceWriteGuardTest` | 中 | 同 A | 同 A | 外觀寫入觸發夾層紅石（現行旗標不通知鄰格） | 外觀規則 |
| 投影寫入與修復 | `ProjectionWriter.java:141-189`、`ProjectionLedger`、`ProjectionTakeover.java:46-47` | 無 | 大 | 大，另需改 spec | 吞物、壞檔 | B、C：ledger schema |
| 投影第一次出現 | `ProjectionArrival.java:151-159`（範圍＝7×7×7；M8 R-1 `:956`） | 無 | 中：範圍擴大 | 同 B | 誤殺、清掉目的地物品 | 玩法規則（M8 R-1） |
| 目的地準備與存檔點 | `DestinationPreparer.java:224`（衝突）、`:446-452`（volumeChunks）、`MeasuredWorldSaveCheckpoint.java:38`、`:68` | 無 | 中 | 中，加上容器快照 | 外圈漏存、蓋到鄰艙 | — |
| 投影保護索引 | `ProjectionProtectionIndex.java:327-344`、`:423-434` | 無 | 中 | 中 | 投影外圈可被拆而白拿 | — |
| HOME 端點驗證 | `HomeEndpointAuthority.java:85-87`（以 6 欄 `ProjectionLedger.Entry` 做 equals） | 無 | 小：expected 要補尺寸 | 同 B | 沒跟著改時高階 B 端點被判 `ENTRY_AUTHORITY_INVALID`，HOME 收尾卡住 | — |
| 預載與 chunk 票 | `PassageTransferPolicy`、`HomeEntryTickets`、`SlotAllocator.java:43` | 無 | 無（現有範圍已涵蓋外圈） | 要在非 HOME 用途載入 A | 改大範圍會超過 4 refs，HOME 永遠就緒不了 | C：改 `HomeRootTickets` 或違反 M7 §7 |
| 走廊入口艙 | `CorridorGeometry`、`SessionEntranceAllocator`、`SlotAllocator.java:126-134` | 無 | 無（維持 7×7×7） | 無 | 改的話舊存檔開不了 | — |
| 門、跨越、返還 | `OriginDoors.java:972-982`、`PassageService.java:283-286`、`ChamberReturnPlacement.java:58-85` | 無 | 無 | 搬移時要寫回 A | — | C：M7 §2、§8 |
| session journal | `SessionRecoveryRecord`、`HomeJournalCodec` | 無 | 無（尺寸凍結在 ledger） | 容器快照要另開檔與 schema | 壞檔、超過 16 MiB 預算 | C：存檔 schema |
| 保護檔 | `HomeClosure`、`HomeRootFence`、`HomeRootTickets` | 不改 | 不改（第 1 節的前提） | 要改 | — | C |

## 5. 做法比較

### 5.1 做法 A：外圈只算判定與外觀，投影不帶

- **內容**：
  - 新的外圈判定小類別，回傳 tier，只在外觀上使用；
  - 外圈的合金套裝飾與燈條，輝光改成依高階尺寸分層。
- **複製與吞物**：沒有新增路徑，投影管線完全不變。
- **存檔**：不需要變更，tier 每次從世界方塊推導。外圈缺一格或 chunk 還沒載入時 tier 會掉回 7，但只影響外觀。
- **保護檔**：不改。
- **代價**：
  - 旅程體驗和今天玩家自己蓋（H09）一樣，投影只有本體；
  - 外圈照舊不受保護，任何人都能拆（M9 R-11 已列為已知限制）；
  - 玩家看到的差別只有「模組認得、外觀一致」。

### 5.2 做法 B：投影帶外裝甲，不帶夾層（建議）

- **內容**：第一段（＝做法 A），再加上：
  - 投影模板加外裝甲圈；
  - 第一次出現的範圍、衝突檢查、volumeChunks、投影保護索引、接管位置改用全尺寸；
  - 登記檔記錄 tier；
  - 原艙通電時保護裝甲格。
- **防白拿**：
  - 投影的外裝甲照固定模板寫模組合金，和現在的外殼一樣（`ProjectionWriter.java:169-189` 只靠 frame 推出模板），不照抄原艙的方塊。所以原艙的裝甲用什麼材質，只影響判定，不影響投影裡出現什麼。
  - 合金已有維度閘門：「投影或走廊的方塊｜挖到就是白拿｜維度閘門」（M9 spec `:811`）。
  - 合金也在凋零、終界龍免疫的 tag 裡（`src/main/resources/data/minecraft/tags/block/wither_immune.json`、`dragon_immune.json`），爆炸抗性 3,600,000，活塞推不動（`registry/ModBlocks.java:46-53`）。
  - 若改成照抄原艙裝甲的材質，用原版方塊時每去一個新宇宙就多一圈白拿的方塊，所以投影要維持固定模板。
- **新的吞物路徑（設計時要處理）**：
  1. **修復寫外圈時清掉容器。**
     - 情境：某宇宙已有這座艙的 7×7×7 投影，玩家在那裡貼著舊外殼放了箱子；之後原艙升級成高階，再造訪時走修復。
     - 程式：修復寫外圈的每一格都先 `Clearable.clear`（`ProjectionWriter.java:211`），箱子內容會無聲消失。修復不經 `ProjectionArrival`，所以也沒有「第一次出現」的處理。
     - 對策二選一（第 7 節第 7 題）：照 M5「覆寫不掉落」的已知行為寫進 spec；或已存在的投影維持原本的尺寸、不升級。
  2. **外圈蓋到鄰艙投影。**
     - 程式：衝突檢查（`DestinationPreparer.java:224`）與登記重疊（`ChamberRegistry.java:37-43`）都用 7×7×7。寫入在授權區塊裡進行，會繞過保護（`ProjectionWriter.java:152`）。
     - 結果：外圈可能蓋到鄰艙投影的外殼、門或 Controller，兩座艙互相覆寫、來回修復。
     - 對策：兩處都改用全尺寸，所以登記檔需要 tier。
     - 副作用：衝突檢查範圍變大，永久的 `PROJECTION_CONFLICT` 封鎖會變多（M5 spec `:554`「進 SEALED(`PROJECTION_CONFLICT`)，不覆寫」、`:741` 列為「永久」）。這是玩家可見的變化（第 7 節第 6 題）。
- **已知行為的範圍變大**（不算新路徑）：第一次出現時，目的地外圈原有的方塊與容器會被覆寫（M5 已知行為）；範圍內的玩家致死、實體清除的範圍也跟著變大（M8 R-1 的玩法規則）。
- **原艙保護**：
  - 只保護裝甲格。現行保護擋範圍內所有未授權的寫入（`ChamberProtectionService.java:114-127`），整圈保護會讓夾層的紅石線、中繼器、拉桿在通電期間都改不了狀態。
  - 如果 Controller 的電源在夾層裡，玩家就關不掉電，協調器又要看到斷電才會解除保護，這是死結。
  - G1 可以依幾何區分（夾層圈放行、裝甲圈保護）；G2 只要讓出供電口；G3 要逐格分類。
- **存檔 schema（紅線）**：
  - 艙登記檔升到 v3，每筆加 `Tier`，讀到 v1、v2 時預設 7。
    - 不能只加選用 key 而不升版：舊版會忽略它，存檔時又不寫回，tier 就被靜默抹掉。
    - 舊版讀到 v3 會拒絕開服，這和現有「不可降版」的立場一致（`ChamberState.java:10`「M5 本來就不可降版」）。
  - 投影 ledger 的高階紀錄才帶尺寸鍵，7×7×7 的紀錄位元組不變（比照 M9 處理 SUPERSEDED 的方式）。
    - 尺寸要在 PENDING 時凍結，否則重啟後重做可能依被改過的外圈寫出不同的模板。
    - 舊版讀到帶新鍵的 ledger 會解碼失敗，並退化成保守保護（fail closed）。
    - HOME 端點驗證的 expected `Entry`（`HomeEndpointAuthority.java:85-87`）要一起補上尺寸，否則高階投影當 B 端點時會被判成 `ENTRY_AUTHORITY_INVALID`。
- **保護檔**：不改（第 1 節的前提）。
- **要改的 binding spec**：
  - M5 §9.2 的模板（`:537-547`）；
  - M8 R-1 的範圍（`:956`「以下的「範圍」指目的世界的 7×7×7。」）；
  - M9 R-11 的「保護只涵蓋 7×7×7」（`:1619`）。

### 5.3 做法 C：外裝甲與紅石夾層都帶（不建議）

- **照抄**（每次第一次寫入時讀 A 的外圈）：
  - **複製**：A 外圈容器的內容，去幾個宇宙就複製幾份。紅石元件與容器是原版方塊，在宇宙裡挖得動，又是白拿。
  - **狀態錯亂**：寫入旗標不通知鄰格（`ProjectionWriter.java:55`），抄過去的 `powered`／`lit`／`extended` 會停在舊值。比較器的 block entity 新建時輸出是 0，和 `powered=true` 對不上。活塞若正在推動中，或頭不在範圍內，抄不出合理的結果。這幾點是依旗標讀碼的推論，原版行為沒有實測。
  - **吞物**（前提：夾層列為不變量格，也就是會被修復的格）：修復逐格比對 `equals`（`ProjectionWriter.java:201-207`），紅石一運作就被判成不符而重寫，並清空 block entity。存檔點前的再驗會一直修到東西，卡在 `INVARIANT_UNSTABLE` 等待，最後由 M9 的 5 分鐘準備逾時取消。夾層不列為不變量格時沒有這個問題，但上面的「複製」照樣存在，已足以不建議照抄。
  - **違反 spec**：要抄 A 就得載入 A。但從投影出發時，M8 5.3 規定「目的端不讀、不寫 A」（`2026-12-06-m8-continuous-travel-design.md:290`），§2.2 規定不取 A 的檢查票（`:122`）。
- **搬移**（從 A 移到投影）：
  - **非原子**：兩個世界之間靠一次全伺服器存檔（`persistence/ChunkSaveCheckpoint.java:21-35`）；M8 R-5 寫明「可能只存下一部分」（`:1081`）。當機時會複製或遺失。
  - **回程要寫回 A**：違反 M7 §2（`:48`）與 §8（`:212`）。
  - **改到保護檔**：要在 HOME 以外的用途載入 A，就得在 `HomeRootTickets` 加新用途（`:17`、`:108-119`），或另設第二個 A 票 owner。後者違反 M7 §7「HOME協調器為A票唯一owner」（`:194`）。
  - **存檔預算**：容器快照（可能有層層嵌套的界伏盒）會撞上 journal 的 16 MiB 預留（M7 §5.1 `:121`），要另開檔案與 schema。

### 5.4 全面取代（不建議）

「全面取代」有兩種意思，都不建議：
- **所有艙都要外圈**：現有每座 7×7×7 都變成不成立。
  - 已登記的艙、旅程中的 session、各宇宙裡的 7×7×7 投影都要遷移，這是批次改寫玩家世界的存檔 schema 變更。
  - 各宇宙的舊投影下次被修復成新模板時，會清掉貼著舊外殼的容器，等於第 5.2 節的吞物路徑 1 對所有玩家發生。
- **真的把 `OUTER_SIZE` 改成 9**（內部 7×7×7、門 7×7）：
  - 門的方塊狀態 `PANEL` 值域是 0..25（`QuantumBulkheadBlock.java:59`、`DoorPanels.java:23-25`），要跟著變，已放下的門會對不上；
  - 走廊入口艙若跟著變大，開服時舊 lease 的 7×7 驗證失敗（`SlotAllocator.java:126-134`），舊存檔開不起來；
  - chamber 等四個套件約 16 檔、50 處以上要改，collapse、corridor 另計；
  - 測試約 450 處、80 檔要改，W10（m5 舊存檔→現版）鏈要重做；
  - M1～M9 的 binding spec 裡的尺寸、範圍與驗收大量改寫。

兩種都要遷移玩家已有的世界或存檔，壞檔與吞物的風險落在每一位玩家身上，改動面也遠大於並存做法；換來的只是「只有一種艙」的簡單。並存做法不用遷移，舊艙與舊存檔照舊運作。

## 6. 工作量與驗證成本（依現行驗證分級）

**共同前提**：
- 7×7×7 保持預設入口：`ChamberGeometry` 的 static API 照舊代表 7×7×7、`ChamberFrame` 保留兩參數建構子、測試 builder 只加 overload。這樣既有測試幾乎不用改，只有原始碼字面守門約 0～10 處要動：
  - `M9AppearanceWriteGuardTest.java:130-188`：裝飾只准 `ShellTargets.target` 寫、外殼轉換恰好一處；
  - `MembraneStateTest.java:575-621`；
  - `ChamberCollapseDependencyGuardTest.java:25-26`：chamber 不得引用 collapse，tier 型別要放在 chamber。
- 如果 tier 改成必填參數，既有測試約 450 處、80 檔要改，不建議。
- 存檔 schema 若有變更，逐鍵比對 keySet 的 schema 測試至少 11 處要跟著改。

| | 做法 A | 做法 B（建議） | 做法 C |
|---|---|---|---|
| 切片 | 2～3 片：判定、外觀、文件與人工驗收 | 6～8 片：第一段 2～3 片（＝A）；第二段 4～5 片（登記檔 v3 與原艙保護、投影寫入與 ledger、第一次出現與修復規則、跨重啟鏈、文件） | 9 片以上，另加 M7、M8 spec 改寫與保護檔改動 |
| 高風險片（兩席審查＋邊界測試，只對壞檔、吞物、死鎖做少量定向負控） | 0 | 3 片（登記檔 v3、投影寫入與 ledger、修復規則） | 5 片以上 |
| 新增 JUnit | 12～18 | 25～35 | 35～50 |
| 新增 GameTest（default／M5） | 8～12／2～4 | 10～14／12～20 | 12～16／25～35 |
| 新增跨重啟鏈 | 0～1 條 | 1～2 條（2～4 phase） | 3～5 條（6～10 phase） |
| W10（本機） | 不用（存檔格式不變） | 要（存檔格式有改） | 要 |
| 新增 CI 段 | 不需要 | 不需要 | 不需要，但跨重啟 step 可能逼近 60 分上限 |

新增測試的數量是推論，依據是 M9 在 default run 加了 33 個 `m9_*` 案。每類測試防的真實風險：
- 誤判結構：外圈不完整仍判成 7×7×7、相鄰艙的外殼被當成外圈、四個朝向；
- 壞檔：舊檔沒有 `Tier` 時讀成 7、版本不認得時拒讀；
- 吞物與複製：投影出來的裝甲被挖、被炸、被凋零或活塞推動都不能掉物；第 5.2 節的兩條路徑；
- 保護失效：裝甲格受保護、夾層照常運作，也就是電源關得掉；
- 跨重啟：投影寫到一半當機之後的修復，比照既有的 w4、w6x。

**驗證成本（事實）**：
- 每片照 Tier 1 跑：`gradlew test` 加受影響的 GameTest；push 交給 CI；合併 main 前手動 dispatch 重型 CI。
- 新的 GameTest 依 batchId 前綴自動進 default run 或 M5 run（`src/testmod/java/dev/quantumchamber/gametest/mixin/M4LegacyGameTestFilterMixin.java:42-49`、`scripts/verification/gates.ps1:373`），類別要登記在 testmod 的 `fabric.mod.json`。會配置宇宙的測試放 `m5_universe` 前綴，並列進 `gates.ps1` 的 `$M5RunClasses`（`:417`）。
- 案數下限新增時不必改：`ci-results-check.ps1:6`「刪測試時同步調低，新增測試不必改」。
- 新的跨重啟鏈可以掛進既有的 `cross-restart-native`，比照 M9 另立的表 `M9TakeoverRecoveryProbe`。要同步改：
  - `build.yml` 的 `-Only`（`:489-491`）；
  - `cross-restart-check.ps1` 的預期清單（`:31`）；
  - `m5-collapse-probe.ps1` 的 `$m9Chains`（`:102-105`）。
  - `M5CollapseRecoveryProbe.PHASES` 不能加 phase，否則 W10 的 69 項表會壞（`M9TakeoverRecoveryProbe.java:11-15`）。
- **M5 GameTest 時限**：
  - 實測：push CI 49463279491 的 M5 step 跑 683 秒、49461005244 跑 471 秒，都是 104 案；上限 35 分，超過約 1600 秒要先停下回報（`build.yml:733-739`）。
  - 推論：做法 B 加 12～20 案約多 1～2 分鐘，離警戒還遠；做法 C 加 25～35 案也還在上限內，但會把重型案集中在 M5 run。
- **跨重啟鏈時限**：
  - 實測：重型 CI 49463284978 的「執行 M5 塌縮跨重啟鏈（不含 W10）」step 跑了 2837 秒（47.3 分），共 69 個 phase（67＋M9 接管 2）；上限 60 分（`build.yml:486`）。
  - 推論：每個 phase 平均約 41 秒。做法 B 加 2～4 phase，約到 49～50 分；做法 C 加 6～10 phase，約到 52～54 分，CI 慢的時候可能超時。超時之後要嘛放寬時限、要嘛拆段，兩者都是紅線，要先問使用者。
- **測試基礎設施**：
  - GameTest 只有一個模板 `m1_empty`，16×12×16 全空氣（`src/testmod/resources/data/quantumchamber/gametest/structure/m1_empty.snbt:1`）。
    - 現行錨點 `CONTROLLER=(7,7,4)`（`ChamberGameTestBuilder.java:13`）讓本體落在 y=1..7。外面 1 圈是 y=0..8，剛好放得下；2 圈是 y=−1..9，會掉出模板底部。
    - 所以 11×11×11 要改錨點或另開模板（只在 testmod）。
  - 共用 builder `ChamberGameTestBuilder`（`:59-71` 寫死 7×7×7 迴圈）要加高階的 overload。
  - 慣例位置會和外圈相撞：供電格 `CONTROLLER.up()`＝(3,7,0)、拉桿 (3,6,−1)（`M2CorridorGameTests.java:2543`）、M5 bunker 的地板 y=−1（`M5GameTestSupport.java:733-734`）。高階艙的測試要另訂一套位置。

## 7. 要問使用者的問題

### 開 milestone 之前（本次一併問）

1. **要不要開、排在何時**。controller 建議：現在開 M10，做法 B 分兩段，排在 Linux 支援之前。
2. **尺寸**：G1 11×11×11 三層同心、G2 9×9×9 外圈全裝甲、G3 9×9×9 外圈混合（第 3 節）。controller 建議 G1。
3. **投影帶不帶外圈**：A 不帶、B 只帶外裝甲、C 外裝甲與夾層都帶。controller 建議 B。
4. **存檔 schema 變更**（紅線）：做法 B 需要兩處（第 5.2 節）：
   - 艙登記檔升 v3 加 `Tier`，舊檔讀成 7；
   - 投影 ledger 的高階紀錄帶尺寸鍵，7×7×7 紀錄不變。
   兩者都會讓舊版讀不了新存檔，這和現有的不可降版一致。

### 寫 milestone spec 時再問

5. **原艙通電時外裝甲要不要保護**。controller 建議：只保護裝甲格，夾層與供電口照常可改。
6. **高階投影在目的地佔多大**：
   - 第一次出現時的清除與致死範圍，要不要跟著擴大到高階尺寸（M8 R-1 的玩法規則）？
   - G1 的夾層格與正面 2 格深的通道，在投影裡要清成空氣（覆寫範圍再變大），還是保留目的地原有的方塊（可能是岩漿或水）？
   - 衝突檢查改用全尺寸後，兩座艙的外圈在某個宇宙相撞時會永久封鎖（`PROJECTION_CONFLICT`）。這個代價可以接受嗎？
7. **升級與降級**：
   - 已登記的 7×7×7 補上外圈之後，何時算升級？
   - 旅程中外圈被拆，本趟是否照出發時凍結的尺寸？若要讓旅程因此停下，就得新增 `RootEvent` 的值，也就會改到保護檔 `HomeRootFence`（第 1 節）。
   - 已有 7×7×7 投影的宇宙，下次以高階造訪時，外圈位置原有的容器怎麼辦（照 M5 覆寫的已知行為，或舊投影不升級）？
8. **外裝甲認哪些材質**：投影一律照模板寫合金，所以這題只影響判定。controller 建議和內壁同一套（基岩或合金，M9 spec 6.1.3）。
9. **走廊入口艙維持 7×7×7**。controller 建議維持；變大會讓舊存檔的走廊 lease 驗證失敗。
10. **外圈外觀**：裝飾、燈條、輝光要不要延伸到外圈；燈號與能量柱要不要有高階差異。
11. **高階艙除了外觀與投影帶裝甲，有沒有其他玩法差異**。controller 建議：先不加。

## 8. 調查方式

- 三個唯讀子代理平行調查：
  - 結構判定、外殼與存檔欄位；
  - 投影、塌縮、走廊、保護與跨重啟；
  - 測試。
- 子代理沒有跑 Gradle，也沒有讀 `run/`、`build/`、`.gradle/`、`.superpowers/`。
- controller 抽查了本文引用的關鍵事實，結果都與子代理一致：
  - 判定只讀 0..6；
  - 投影固定模板與清空；
  - spec 原句；
  - 登記檔版本與拒讀；
  - 保護的擋法；
  - 三個保護檔沒有幾何常數；
  - A 票 4 refs、預載外擴 3 格；
  - 走廊 lease 7×7 驗證；
  - 衝突與重疊用 7×7×7；
  - 案數下限與 M5 時限；
  - 測試模板大小。
- M5 step 與跨重啟 step 的秒數，是 controller 從 CI 讀回的實測值。
- 一席文件審查：審查員抽查 40 個以上的引用，指出的必修與建議項都由 controller 讀碼核對後修正。
