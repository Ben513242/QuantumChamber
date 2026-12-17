# G2 探險紀錄與世界辨認：設計

- 版本：v0.1（2026-12-17，草稿，待審查與使用者確認字句）
- 依據：原始遊戲設計 `docs/QuantumChamber_Gameplay_Core_Design_v0.1.md` 第 9 節（宇宙辨認與探險紀錄）、第 16 節 G2、第 17.2 節。
- 使用者裁示：G2 note `docs/implementation-notes/2026-12-17-g2-exploration-log.md`「設計裁示」節 5 題（以下記為 [Q1]～[Q5]）。

## 0. 來源標記

- [Q1]：介面用指令。
- [Q2]：每位玩家各自一份紀錄；短代號全服一致。
- [Q3]：穿膜到達宇宙與穿膜回家都記；死亡重生、指令傳送不算。
- [Q4]：成就這次做三個：第一次抵達、第一次回家、重訪同一個宇宙。
- [Q5]：紀錄存在玩家存檔裡。
- [D-n]：controller 的決定，見第 10 節。
- [T]：讀碼事實，附 `檔案:行號`（以 main `cf0931f` 為準）。

## 1. 範圍

### 1.1 要做
1. 每位玩家的探險紀錄：到過哪些宇宙、各自的初次與最近抵達、抵達次數、最近從哪裡出發；回家的次數與時間。
2. 每個宇宙的短代號（`U-7` 這種），全服一致，只用來顯示與在指令裡指名。
3. 玩家替自己紀錄裡的宇宙取名、寫備註。
4. 指令 `/quantumchamber journal` 查看與編輯。
5. 三個成就與一個新的成就分頁。

### 1.2 不做
- 任何傳送、航路選擇、指定目的地。紀錄不授權旅行（原始設計 9.3）。
- 「隊友會合」成就（[Q4]）、物品獎勵、經濟。
- 書、物品、自製畫面、client 端程式與網路封包（[Q1]）。
- 回填舊紀錄：既有存檔沒有可用的到訪歷史（第 2 節第 4 點），從更新之後開始記。
- 改變旅行流程、journal、catalog、discovery、收據的任何寫法。
- 讓其他玩家或 op 看到或修改別人的紀錄（[Q2]）。

## 2. 現況（讀碼事實）[T]

1. **沒有任何玩家介面**：main 裡沒有指令；client 端只設定門的 render layer（`QuantumSuperpositionClient:15-21`）；沒有自訂封包、書或 screen。
2. **宇宙身分**：`UniverseId` 只包一個 UUID（`universe/UniverseId:6`）。catalog 每一列有 `AllocationOrdinal`（`UniverseRecord:70,129`），配發時是 flushed 最大值＋1（`collapse/CollapseAuthorities:778`）。沒有名稱、沒有建立時間；提示文字刻意不顯示宇宙 ID（`collapse/UniverseCrossing:75`、`chamber/M9Feedback:9`）。
3. **discovery 不是到訪紀錄**：`quantumchamber_universe_discovery.dat` 只在 NEW 宇宙 RESOLVE 時寫一筆，`FirstObserver` 是選門的人（`candidate/UniverseDiscoveryState:131`），EXISTING 不寫，沒有人跨越也會有。
4. **沒有可回填的歷史**：M5 通道結束時整列移除（`collapse/PassageService:185-193`）；M7／M8 的 HomeReceipt 規定不能列舉（`persistence/HomeReceiptStore:13-18`）。
5. **跨越的確認點**（記錄的時點）：
   - M5 原艙通道：`PassageService.crossed` 的 `COMMITTED` 分支（`PassageService:355-358`），之後立即 `saveCrossedPlayerData`（`:387-391`）。目的地是 `collapse().destination()` 的 `UniverseId`。
   - M7 回家與 M8 前往下一個宇宙：`HomePassage.commitCrossed` 的 `COMMITTED` 分支（`HomePassage:1149-1152`），之後立即 `saveCrossedPlayerData`（`:1170-1174`）。`state.general` 為真是前往下一個宇宙（目的地是 explore 的 destination），為假是回到原艙 A 所在的原本世界（`:1134`）。
   - 寫入沒有確認（`ROLL_FORWARD_PENDING`、被拒、guard 被占）時不存 playerdata、只記 WARN（`PassageService:360-369`、`HomePassage:1143-1147,1154-1162`）。
6. **玩家資料掛載的前例**：`ServerPlayerRecoveryCheckpointMixin` 在 `readCustomDataFromNbt`／`writeCustomDataToNbt` 的 TAIL 保存原始 NBT，`copyFrom` 時不論 `alive` 都帶過去，壞資料保留原樣、拒絕交易（`mixin/ServerPlayerRecoveryCheckpointMixin:20-56`）。
7. **成就**：只有三個配方解鎖的 advancement，沒有自訂 criterion。

## 3. 設計

### 3.1 元件 [D-1]

新邏輯都放在新的小類別（AGENTS「程式碼健康」），既有大檔只加呼叫：

| 元件 | 套件（建議） | 責任 |
|---|---|---|
| `ExplorationJournal` | `exploration` | 一位玩家的紀錄（不可變的值）、NBT 讀寫、上限與去重規則；純邏輯，JUnit 可測 |
| `ExplorationJournalAccess`＋`ServerPlayerExplorationJournalMixin` | `exploration`、`mixin` | 掛在玩家資料上，比照 2.6 的前例 |
| `ExplorationRecorder` | `exploration` | 兩個確認點呼叫：更新紀錄、觸發成就；任何例外只記 WARN |
| `UniverseShortCodes` | `exploration` | 由 catalog 算短代號、由短代號找宇宙、由玩家所在世界找目前位置 |
| `ExplorationCommands` | `exploration` | 註冊 `/quantumchamber journal`、輸出與編輯 |
| `ExplorationCriterion` | `exploration` | 自訂 advancement criterion，三種事件 |

### 3.2 每位玩家的資料 [Q2][Q5]

NBT key `quantumchamber:exploration_journal`，掛在玩家資料上（不放進 `PlayerRecoveryCheckpoint`）：

```
{
  SchemaVersion: 1,
  Universes: [            // 每個到過的宇宙一筆，順序不代表意義
    { Universe: <UUID>,
      FirstArrival: <long>, LastArrival: <long>,   // 主世界的 game time（tick）
      Arrivals: <int>,                              // ≥ 1
      LastSession: <UUID>,                          // 去重用
      LastFrom: "ROOT" 或 <UUID>,                   // 最近一次是從原本世界，還是從哪個宇宙出發
      Name: <string>?, Note: <string>? }            // 玩家自取，可省略
  ],
  Home: { Returns: <int>, FirstReturn: <long>, LastReturn: <long>, LastSession: <UUID> }?  // 第一次回家之前不存在
}
```

- decode 用 exact keys 白名單；`SchemaVersion` 不是 1 就視為損壞（fail-closed）。
- 上限：`Universes` 最多 4096 筆；`Name` 最多 24 個字（code point），`Note` 最多 100 個字。
- 字元規則（名字與備註）：頭尾空白去掉；拒絕控制字元（`Character.isISOControl`）與 `§`；去掉空白之後是空字串就等於清除。
- 時間用 `server.getOverworld().getTime()`（不受 `/time set` 影響），顯示成「第 N 天」，N＝時間 ÷ 24000＋1。

### 3.3 記錄規則 [Q3][D-2]

- **時點**：第 2 節第 5 點的兩個 `COMMITTED` 分支裡，在 `saveCrossedPlayerData` **之前**呼叫 `ExplorationRecorder`。這樣紀錄和玩家位置寫在同一次存檔裡。
- **到達宇宙**（M5 通道、M8 一般門）：
  - 對目的地宇宙那一筆：沒有就新增（`Arrivals=1`、初次＝最近＝現在）；有就 `Arrivals+1`、更新最近抵達。
  - `LastSession` 寫入本次 session；`LastFrom` 寫出發地，取出發艙所在的世界，是原本世界就寫 `ROOT`，否則寫該宇宙的 UUID。
- **回家**（M7）：`Home` 沒有就建立（`Returns=1`），有就 `Returns+1`、更新最近回家。
- **去重**：同一筆的 `LastSession` 等於本次 session 時什麼都不做。同一位玩家在同一個 session 只會被加進 Crossed 一次，這條防的是重放。
- **不記**：
  - 跨越寫入沒有確認的情況（第 2 節第 5 點最後一項），列已知限制；
  - SOURCE 塌縮（沒有跨越）、死亡重生、`/tp` 與其他傳送。
- **失敗隔離**：紀錄損壞、超過上限或任何例外時，只記一則 WARN（依玩家去重），不往外丟，旅行與存檔照常。超過 4096 筆時不新增，已有的照樣更新。

### 3.4 短代號 [Q2][D-3]

- 格式 `U-<n>`，n＝catalog 的 `AllocationOrdinal`＋1。全服一致，不另存資料。
- catalog 裡兩個宇宙的 n 相同時（照第 2 節第 2 點不應發生，但不靠這個假設），兩者都改顯示 `U-<n>-<UUID 前 4 個十六進位字元>`。
- 指令接受 `U-7`、`u-7` 或 `7`。
- catalog 讀不到（`requireHealthy` 失敗）時，指令回覆「旅行資料暫時無法讀取」，不顯示 UUID。
- 目前位置：玩家所在世界的 key 屬於某個宇宙，就顯示該宇宙的代號；是原本世界就顯示「原本世界」；其他（走廊、地獄、終界）顯示「不在平行宇宙」。

### 3.5 指令 [Q1][D-4]

所有玩家都能用（permission level 0），只能由玩家執行，只讀寫自己的紀錄：

| 指令 | 作用 |
|---|---|
| `/quantumchamber journal [頁]` | 列出紀錄，最近抵達的在前，一頁 8 筆；開頭一行顯示目前位置與總數 |
| `/quantumchamber journal name <代號> <名字…>` | 取名；省略名字就清除 |
| `/quantumchamber journal note <代號> <備註…>` | 寫備註；省略備註就清除 |

- 只能替自己紀錄裡有的宇宙取名、寫備註；找不到就回覆「你的紀錄裡沒有這個代號」。
- 玩家自取的文字用 `Text.literal` 原樣顯示，不解析格式碼。
- 紀錄損壞時，查看與編輯都回覆「探險紀錄資料損壞，無法讀取；旅行不受影響」，不改資料。

### 3.6 成就 [Q4][D-5]

- 新增成就分頁「量子探險」，三個成就（只提示進度，不發獎勵）：

  | 成就 | 觸發 |
  |---|---|
  | 第一次抵達平行宇宙（分頁根） | 第一次有 `Universes` 新增 |
  | 第一次平安回家 | 第一次建立 `Home` |
  | 重訪同一個宇宙 | 某一筆的 `Arrivals` 從 1 變成 2 |

- 用一個自訂 criterion `quantumchamber:exploration`，條件是事件名稱。由 `ExplorationRecorder` 在紀錄更新成功之後觸發。原版 advancement 本身不會重複發放。
- 成就的發放由原版的 advancement 存檔保存，和 `savePlayerData` 一起寫（`PassageService:379` 的說明）。

## 4. 玩家看得到的字句（草稿，確切字句在第 11 節請使用者確認）

| 用途 | zh_tw | en_us |
|---|---|---|
| 列表標題 | 量子探險紀錄：到過 %s 個宇宙，回家 %s 次 | Quantum journal: %s universes visited, %s returns home |
| 目前位置 | 你現在在：%s | You are in: %s |
| 一筆宇宙 | %s「%s」：到過 %s 次，初次第 %s 天，最近第 %s 天，最近從 %s 出發 | %s "%s": %s visits, first on day %s, last on day %s, last from %s |
| 備註 | 　備註：%s | 　Note: %s |
| 回家 | 原本世界：回家 %s 次，最近第 %s 天 | Home world: %s returns, last on day %s |
| 原本世界 | 原本世界 | the home world |
| 不在宇宙 | 不在平行宇宙 | not in a parallel universe |
| 沒有紀錄 | 你還沒有到過任何平行宇宙。 | You have not visited any parallel universe yet. |
| 取名成功／清除 | 已把 %s 取名為「%s」。／已清除 %s 的名字。 | Named %s "%s". ／Cleared the name of %s. |
| 備註成功／清除 | 已更新 %s 的備註。／已清除 %s 的備註。 | Updated the note for %s. ／Cleared the note for %s. |
| 找不到 | 你的紀錄裡沒有 %s。 | %s is not in your journal. |
| 字太長或不合法 | 名字最多 24 個字、備註最多 100 個字，而且不能有格式碼或控制字元。 | Names are up to 24 characters and notes up to 100, without formatting codes or control characters. |
| 讀不到 | 旅行資料暫時無法讀取，請稍後再試。 | Travel data is temporarily unavailable. Try again later. |
| 損壞 | 探險紀錄資料損壞，無法讀取；旅行不受影響。 | Your journal data is damaged and cannot be read; travel is not affected. |
| 成就分頁／第一次抵達 | 量子探險／另一個世界：第一次穿過量子膜，抵達平行宇宙。 | Quantum Exploration／Another World: Cross a quantum membrane into a parallel universe for the first time. |
| 第一次回家 | 平安回家：從投影艙回到原本的世界。 | Safe Return: Return home from a projection chamber. |
| 重訪 | 似曾相識：再次抵達同一個平行宇宙。 | Déjà Vu: Arrive in the same parallel universe again. |

lang key 用 `message.quantumchamber.journal.*` 與 `advancements.quantumchamber.exploration.*`。列表與回覆帶參數，是本專案第一批帶參數的訊息（現有訊息都不帶參數）。

## 5. 存檔與相容 [Q5]

- **新增**：玩家資料多一個 NBT key（3.2）。沒有新檔案，不改 journal、catalog、discovery、收據、chamber registry 的 schema。這是使用者 [Q5] 同意的存檔變更。
- **既有存檔**：玩家資料沒有這個 key，就當成空紀錄；不做遷移、不回填。
- **降版**：舊版 mod 讀檔時不認得這個 key；原版不保留不認得的玩家欄位，下次存檔時紀錄會無聲消失，不會壞檔。這點寫進 README。
- **玩家 checkpoint**：`PlayerCheckpointStore` 比對完整 NBT，紀錄是快照的一部分，不影響比對（推論，J1 以既有 GameTest 驗證）。
- **原地重建、接管、W10**：紀錄只掛在玩家身上，和艙體與宇宙的存檔無關。J1 動到塌縮流程的呼叫點，依 AGENTS 跑一次 W10。

## 6. 測試

### 6.1 JUnit（`ExplorationJournal`、`UniverseShortCodes` 純邏輯）
- NBT 往返；exact keys；不認得的版本拒讀；上限（4096 筆、24／100 字）；字元規則。
- 到達與回家的更新規則；同一 session 重放不改變；`Arrivals` 從 1 變成 2 時回報「重訪」事件。
- 短代號格式、解析（`U-7`／`u-7`／`7`）、n 重複時的消歧。

### 6.2 GameTest
- M5 原艙通道真跨越之後：紀錄有一筆，`Arrivals=1`、`LastFrom=ROOT`，並發放「第一次抵達」。這一項加在 Linux 也真跑的到期案（`passage_expires_after_one_of_two_crossed_and_the_chamber_opens_a_new_session_windows`），所以兩個平台都覆蓋到。
- 跨越寫入沒有確認時（既有的寫入失敗案）沒有紀錄。
- M7 回家：`Home.Returns=1` 並發放「第一次回家」（M7 段，只在 Windows）。
- M8 從投影艙前往另一個宇宙：`LastFrom` 是出發宇宙的 UUID（M7 段）。
- 重訪：同一位玩家第二次到同一個宇宙，`Arrivals=2` 並發放「重訪」。
- 死亡重生（`copyFrom` 的 `alive=false`）之後紀錄還在。
- 指令：查看、取名、清除、備註、找不到、超長、`§`、非玩家執行、分頁；permission level 0 的玩家也能用。
- 損壞的紀錄：穿膜照常成功、只有一則 WARN、指令回覆「損壞」、原始資料不變。

### 6.3 人工 smoke（要另外問使用者是否代操作）
單人：穿膜到新宇宙、取名、回家、再去同一個宇宙，看紀錄與三個成就。

## 7. 切片

| 片 | 內容 | 風險與審查 |
|---|---|---|
| J1 | `ExplorationJournal`、mixin、`ExplorationRecorder` 與兩個呼叫點、對應的 JUnit 與 GameTest | 中：動到跨越的確認點，但只多一個不會往外丟例外的呼叫。一席審查，加一項定向負控：拿掉 try/catch 讓紀錄丟出例外，旅行測試要紅 |
| J2 | `UniverseShortCodes`、`ExplorationCommands`、lang | 低：一席審查 |
| J3 | `ExplorationCriterion`、三個 advancement、lang | 低：一席審查 |
| J4 | README 玩法段與已知限制、W10、合併前的重型 CI、人工 smoke（另問） | 一席審查 |

## 8. 驗收

- V1：穿膜到達宇宙與回家都有紀錄，欄位正確；重放不重複計數；寫入沒有確認的不記。
- V2：指令可以查看、取名、寫備註，限制與錯誤回覆照第 4 節；只能改自己的紀錄。
- V3：三個成就各自在正確事件發放一次。
- V4：紀錄壞掉或記錄失敗不影響旅行。
- V5：既有 GameTest、M7 各段、W10 與重型 CI 都綠（Windows）；Ubuntu 照 Linux spec 6.2 的現行規則。
- V6：release JAR 不含 testmod 類別。

## 9. 已知限制

1. 更新之前的旅行沒有紀錄（第 2 節第 4 點）。
2. 跨越寫入沒有確認的少數情況（磁碟寫入失敗時）不記這次到訪。
3. 用舊版 mod 開檔，紀錄會無聲消失（第 5 節）。
4. 紀錄是個人的：隊友之間只能用短代號溝通，名字與備註不共享（[Q2]）。
5. 短代號只用於顯示，不是世界身分，也不能拿來傳送（原始設計 9.2、9.3）。
6. 時間以伺服器主世界的遊戲時間計，不是現實時間。

## 10. controller 的決定

- **D-1**：元件拆成小類別，大檔只加呼叫（AGENTS「程式碼健康」）。
- **D-2**：記錄放在 `COMMITTED` 之後、`saveCrossedPlayerData` 之前，和玩家位置同一次落盤；沒有確認的不記。替代方案是在 roll-forward 收斂之後補記，要新的 hook 進 recovery，複雜度高，不做。
- **D-3**：短代號用 `AllocationOrdinal`＋1，不另存資料。替代方案是隨機詞組，好記但要另存、要處理碰撞，不做。
- **D-4**：指令只有一個根 `/quantumchamber`，`journal` 是第一個子指令，留給之後的其他子指令。一頁 8 筆，配合聊天欄高度。
- **D-5**：成就分頁的根就是「第一次抵達」，不另做一個不可達的根。

## 11. 待使用者確認（審查之後再問）

1. 第 4 節的字句（尤其是成就名稱）。
2. 指令名稱：`/quantumchamber journal`，要不要另外加短的別名（例如 `/qc`）。
3. 時間顯示用「第 N 天」可以嗎，還是不顯示時間、只顯示次數。
4. 上限（4096 筆、名字 24 字、備註 100 字）。
