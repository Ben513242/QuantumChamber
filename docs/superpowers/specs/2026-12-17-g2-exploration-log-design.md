# G2 探險紀錄與世界辨認：設計

- 版本：v1.0（2026-12-17 採用）。
  - v0.1 經一席審查（C0／I4／M12），v0.2 全數處理；
  - v0.2 經同一席窄範圍複審（C0／I2／M2），v0.3 全數處理；
  - 使用者確認第 11 節 4 題（都選建議項），定為 v1.0。
  
  處理對照見文末「審查處理」。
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
1. 每位玩家的探險紀錄：
   - 到過哪些宇宙，以及各自的初次與最近抵達、抵達次數、最近從哪裡出發；
   - 回家的次數與時間。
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
- 讓其他玩家或 op 經由指令看到或修改別人的紀錄（[Q2]）。
- 原始設計 9.2 列出、這次省略的兩個欄位：
  - 「經過哪座艙」：艙沒有名稱可以顯示，改用「最近從哪裡出發」（原本世界或 `U-x`）表達。
  - 「已知能力」：這個版本裡每座投影艙都能回家，也都能再出發，每一筆都一樣，存了沒有資訊量。

## 2. 現況（讀碼事實）[T]

1. **沒有任何玩家介面**：main 裡沒有指令；client 端只設定門的 render layer（`QuantumSuperpositionClient:15-21`）；沒有自訂封包、書或 screen。`/quantumchamber` 沒有和其他指令撞名（testmod 只有 `qcprobe`）。
2. **宇宙身分**：
   - `UniverseId` 只包一個 UUID（`universe/UniverseId:6`）。
   - catalog 每一列有 `AllocationOrdinal`（`UniverseRecord:70,129`）。配發時取 flushed 的最大值＋1，catalog 空的時候從 0 開始（`collapse/CollapseAuthorities:857`）。catalog 不刪列；`MIGRATED_SCHEMA1` 在載入時就被拒（`UniverseRecord:23-25`）。
   - 沒有名稱，也沒有建立時間。提示文字刻意不顯示宇宙 ID（`collapse/UniverseCrossing:75`、`chamber/M9Feedback:9`）。
   - schema2 的宇宙有 OVERWORLD、NETHER、END 三個世界（`universe/UniverseDefinition:30`）。從原版地獄的原艙出發，會抵達那個宇宙的地獄（`collapse/CollapseTarget:51`）。
3. **discovery 不是到訪紀錄**：`quantumchamber_universe_discovery.dat` 只在 NEW 宇宙 RESOLVE 時寫一筆，`FirstObserver` 是選門的人（`candidate/UniverseDiscoveryState:131`）。EXISTING 不寫；沒有人跨越也會有這筆。
4. **沒有可回填的歷史**：M5 通道結束時整列移除（`collapse/PassageService:185-193`）；M7／M8 的 HomeReceipt 規定不能列舉（`persistence/HomeReceiptStore:13-18`）。
5. **跨越的確認點**（記錄的時點；`withCrossed`／`crossed.add` 在全 repo 只出現在這兩處）：
   - **M5 原艙通道**：`PassageService.crossed` 的 `COMMITTED` 分支（`PassageService:352-358`），之後立即 `saveCrossedPlayerData`（`:387-391`）。
     - 目的地是 `collapse().destination()` 的 `UniverseId`。
     - M5 的原艙只能在原版世界（`persistence/SessionRecoveryRecord:81-85`），所以出發地一定是原本世界。
   - **M7 回家與 M8 前往下一個宇宙**：`HomePassage.commitCrossed` 的 `COMMITTED` 分支（`HomePassage:1137-1152`），之後立即 `saveCrossedPlayerData`（`:1170-1174`）。
     - `state.general` 為真：前往下一個宇宙。目的地是 `explore().destination()`，PASSAGE_READY 時一定是 `Universe(id)`；出發地是 `entryEndpoint().universeId()`（`:1117-1118`）。
     - `state.general` 為假：回到原艙 A 所在的原本世界（`:1134`）。
   - **寫入沒有確認的情況**：不存 playerdata、只記 WARN。包括：
     - `ROLL_FORWARD_PENDING`（磁碟寫入未確認）；
     - session operation guard 被占或列已改變（`HomePassage:1143-1147`）；
     - 前置檢查被拒（`PassageService:365-369`、`HomePassage:1159-1162`）。
   - **重放**：重啟後不會對同一位玩家再走一次確認點，因為已經在 Crossed 裡的人不會再被傳送。
6. **玩家資料掛載的前例**：`ServerPlayerRecoveryCheckpointMixin` 的做法：
   - 在 `readCustomDataFromNbt`／`writeCustomDataToNbt` 的 TAIL 保存原始 NBT；
   - `copyFrom` 時不論 `alive` 都帶過去，所以死亡與離開終界都保得住；
   - 壞資料保留原樣、拒絕交易（`mixin/ServerPlayerRecoveryCheckpointMixin:20-56`）。
   
   mixin 設定 `defaultRequire: 1`，注入失敗會在開服時就報錯。
7. **checkpoint 不衝突**：`PlayerCheckpointStore:92-97` 在同一個 server thread 呼叫裡先存檔、再拍快照，中間不會插入紀錄的修改。checkpoint 的 64 MiB 是壓縮後的上限。
8. **成就**：只有三個配方解鎖的 advancement，沒有自訂 criterion。`savePlayerData` 會一起存 advancements（`PassageService:379` 的說明），順序是先 playerdata、再 advancements。
9. **訊息參數**：M5～M10 的提示訊息都不帶參數，只有死亡訊息 `death.attack.quantumchamber.projection` 帶 `%1$s`。

## 3. 設計

### 3.1 元件 [D-1]

新邏輯都放在新的小類別（AGENTS「程式碼健康」），既有大檔只加呼叫：

| 元件 | 套件（建議） | 責任 |
|---|---|---|
| `ExplorationJournal` | `exploration` | 一位玩家的紀錄（不可變的值）、NBT 讀寫、上限、字元規則與去重；純邏輯，JUnit 可測 |
| `ExplorationJournalAccess`＋`ServerPlayerExplorationJournalMixin` | `exploration`、`mixin` | 掛在玩家資料上，比照 2.6 的前例 |
| `ExplorationRecorder` | `exploration` | 兩個確認點呼叫：更新紀錄、觸發成就；不讀 catalog；任何例外只記 WARN |
| `UniverseShortCodes` | `exploration` | 由 catalog 算短代號、由短代號找宇宙、由玩家所在世界找目前位置（只給指令用） |
| `ExplorationCommands` | `exploration` | 註冊 `/quantumchamber journal`、輸出與編輯 |
| `ExplorationCriterion` | `exploration` | 自訂 advancement criterion，三種事件 |

### 3.2 每位玩家的資料 [Q2][Q5]

NBT key `quantumchamber:exploration_journal`，掛在玩家資料上（不放進 `PlayerRecoveryCheckpoint`）：

```
{
  SchemaVersion: 1,
  Universes: [                    // 每個到過的宇宙一筆，以 Universe 為鍵、不重複
    { Universe: <UUID>,
      FirstArrival: <long>, LastArrival: <long>,   // 主世界 game time（tick），排序用
      FirstDay: <int>, LastDay: <int>,             // 顯示用的天數：主世界 timeOfDay ÷ 24000＋1（第 11 節第 2 題）
      Arrivals: <int>,                             // ≥ 1
      LastSession: <UUID>,                         // 去重用
      LastFrom: <string>,                          // "ROOT"，或出發宇宙 UUID 的標準字串
      Name: <string>?, Note: <string>? }           // 玩家自取，可省略
  ],
  Home: { Returns: <int>, FirstReturn: <long>, LastReturn: <long>, FirstDay: <int>, LastDay: <int>, LastSession: <UUID> }?
}
```

- `FirstDay`／`LastDay` 用主世界的 `getTimeOfDay()` ÷ 24000＋1 算，和遊戲內的天數一致（第 11 節第 2 題）；排序用 `FirstArrival`／`LastArrival`（`getTime()`，不會倒退）。
- decode 用 exact keys 白名單。以下情況都視為損壞（fail-closed，保留原始 NBT）：
  - `SchemaVersion` 不是 1、型別不對、`Universe` 重複；
  - 數值不合理：次數 < 1、天數 < 1；
  - 名字與備註違反字元規則（含 `§`）。
  
  decode 不檢查 `FirstDay` 與 `LastDay` 的大小關係：`/time set` 可能讓 `LastDay` 小於 `FirstDay`，關掉日夜循環時天數也不會前進，這些都不算損壞。
- 上限：`Universes` 最多 4096 筆；`Name` 最多 24 個字（code point），`Note` 最多 100 個字。
- 字元規則（名字與備註，編輯與 decode 都套用）：
  - 頭尾空白去掉；
  - 拒絕控制字元（`Character.isISOControl`）與 `§`。這是防格式碼的真正防線，`Text.literal` 本身擋不住 client 解析 `§`；
  - 去掉空白之後是空字串，就等於清除。
- 大小：4096 筆在最壞情況下未壓縮約 4 MB，對玩家檔與 checkpoint 的上限影響不大。

### 3.3 記錄規則 [Q3][D-2]

- **時點**：第 2 節第 5 點的兩個 `COMMITTED` 分支裡，在 `saveCrossedPlayerData` **之前**呼叫 `ExplorationRecorder`。這樣紀錄和玩家位置寫在同一次存檔裡。
- **到達宇宙**（M5 通道、M8 一般門）：
  - 對目的地宇宙那一筆：沒有就新增（`Arrivals=1`、初次＝最近＝現在）；有就 `Arrivals+1`、更新最近抵達。
  - `LastSession` 寫入本次 session。`LastFrom` 寫出發地：M5 一律是 `ROOT`；M8 寫 `entryEndpoint().universeId()`。
  - 宇宙以 `UniverseId` 為單位，不分抵達的是它的主世界、地獄或終界。
- **回家**（M7）：`Home` 沒有就建立（`Returns=1`），有就 `Returns+1`、更新最近回家。
- **去重**：同一筆的 `LastSession` 等於本次 session 時什麼都不做。照第 2 節第 5 點，正常流程沒有重放路徑；這條只是防禦。
- **不記**：
  - 跨越寫入沒有確認的情況（第 2 節第 5 點）；
  - SOURCE 塌縮（沒有跨越）；
  - 死亡重生、`/tp` 與其他傳送；
  - 在通道前沒有跨越、留在原地的參與者。
- **失敗隔離**：紀錄損壞、超過上限，或發生任何例外時，只記一則 WARN（依玩家去重），不往外丟。旅行、`saveCrossedPlayerData` 與同一個 tick 的其他參與者都照常。超過 4096 筆時不新增，已有的照樣更新。
- **recorder 不讀 catalog**：目的地與出發地都從 session 列取得，縮小失敗面。

### 3.4 短代號與目前位置 [Q2][D-3]

- 格式 `U-<n>`，n＝catalog 的 `AllocationOrdinal`＋1。全服一致，不另存資料。
- 兩個宇宙的 n 相同時（照第 2 節第 2 點不應發生，但不靠這個假設），兩者都顯示成 `U-<n>-<UUID 前 4 個十六進位字元>`。
- 指令接受 `U-7`、`u-7`、`7`，以及消歧後的 `U-7-ab12`（不分大小寫）。
- catalog 讀不到（`requireHealthy` 失敗）時，指令回覆「旅行資料暫時無法讀取」，不顯示 UUID。
- 紀錄裡的宇宙在 catalog 找不到時（catalog 不刪列，不應發生）：顯示「已不在宇宙目錄中」，沒有代號，不能取名或寫備註，次數照常顯示。
- 目前位置，依玩家所在世界：

  | 所在世界 | 顯示 |
  |---|---|
  | 某個宇宙的主世界 | `U-7` |
  | 某個宇宙的地獄或終界 | `U-7（地獄）`、`U-7（終界）` |
  | 原版主世界、地獄、終界 | 原本世界（地獄與終界加註） |
  | 走廊 | 量子走廊 |
  | 其他維度（例如其他 mod 的世界） | 不在平行宇宙 |

  這和 `LastFrom=ROOT` 的語意一致：原版的三個世界都算「原本世界」。

### 3.5 指令 [Q1][D-4]

所有玩家都能用（permission level 0），只讀寫自己的紀錄：

| 指令 | 作用 |
|---|---|
| `/quantumchamber journal [頁]` | 列出紀錄，最近抵達的在前，一頁 8 筆；開頭一行顯示目前位置與總數 |
| `/quantumchamber journal name <代號> <名字…>` | 取名；省略名字就清除 |
| `/quantumchamber journal note <代號> <備註…>` | 寫備註；省略備註就清除 |

- **只限玩家本人執行**：
  - 指令來源的實體必須是玩家（`source.getPlayer()` 不是 null），而且輸出對象就是同一位玩家。
  - 1.21 Yarn 的 `ServerCommandSource` 沒有公開的 `getOutput()`，只有 private 欄位 `output`，所以要新增一個 `@Accessor("output")` 的小 mixin（不是保護檔）。比對的寫法是 `accessor.output() == source.getPlayer()`，比的是身分，不用 equals。
  - 讀碼確認的效果：
    - 玩家自己打指令時，來源是 `player.getCommandSource()`，output 就是那位玩家，會通過；
    - 玩家自己 `/execute as @s`，以及聊天欄的 clickEvent 執行指令，也都會通過；
    - op 用 `/execute as <別人> run quantumchamber journal …` 時，`withEntity` 只換實體、沿用原執行者的 output，比對不相等，會被拒（[Q2]）；
    - 主控台、指令方塊沒有玩家，會被拒。
- 回覆一律用 `sendFeedback(…, false)`，不廣播給 op。
- 只能替自己紀錄裡有、而且有代號的宇宙取名、寫備註；找不到就回覆「你的紀錄裡沒有這個代號」。
- 玩家自取的文字用 `Text.literal` 顯示；`§` 已在字元規則擋掉。
- 紀錄損壞時，查看與編輯都回覆「探險紀錄資料損壞，無法讀取；旅行不受影響」，不改資料。不提供自助重設，由管理員處理（第 11 節第 4 題）。
- 不加短別名，只有 `/quantumchamber journal`（第 11 節第 1 題）。
- 取名與備註改的是記憶體中的紀錄，要等下一次玩家存檔（自動存檔、登出、停服、下一次跨越）才落盤。

### 3.6 成就 [Q4][D-5]

- 新增成就分頁「量子探險」，三個成就（只提示進度，不發獎勵）：

  | 成就 | 觸發（每次事件都送，原版負責不重複發放） |
  |---|---|
  | 另一個世界（分頁根） | 每次到達宇宙 |
  | 平安回家 | 每次回家 |
  | 似曾相識 | 到達之後該筆 `Arrivals` ≥ 2 |

- 用一個自訂 criterion `quantumchamber:exploration`，條件是事件名稱（`arrival`、`home`、`revisit`），由 `ExplorationRecorder` 在紀錄更新之後觸發。
- 每次事件都觸發（level trigger），不是只在「第一次」觸發。這樣即使 advancements 檔在 playerdata 之後才寫、中間當機，或成就被 `/advancement revoke` 收回，下一次事件仍會補發。
- 「量子探險」分頁在根成就達成之前不會出現（原版行為）。
- 三個成就都照原版在聊天欄公告（`announce_to_chat` 為 true，第 11 節第 3 題），只說達成了哪個成就，不提是哪個宇宙；伺服器的 `announceAdvancements` 規則關掉時不公告。

## 4. 玩家看得到的字句（使用者已確認，第 11 節第 1 題）

| 用途 | zh_tw | en_us |
|---|---|---|
| 列表標題 | 量子探險紀錄：到過 %s 個宇宙，回家 %s 次 | Quantum journal: %s universes visited, %s returns home |
| 目前位置 | 你現在在：%s | You are in: %s |
| 一筆宇宙 | %s「%s」：到過 %s 次，初次第 %s 天，最近第 %s 天，最近從 %s 出發 | %s "%s": %s visits, first on day %s, last on day %s, last from %s |
| 沒有名字的一筆 | %s：到過 %s 次，初次第 %s 天，最近第 %s 天，最近從 %s 出發 | %s: %s visits, first on day %s, last on day %s, last from %s |
| 備註 | 　備註：%s | 　Note: %s |
| 回家 | 原本世界：回家 %s 次，最近第 %s 天 | Home world: %s returns, last on day %s |
| 原本世界 | 原本世界 | the home world |
| 地獄／終界加註 | %s（地獄）／%s（終界） | %s (Nether)／%s (End) |
| 量子走廊 | 量子走廊 | the quantum corridor |
| 其他維度 | 不在平行宇宙 | not in a parallel universe |
| 不在目錄 | 已不在宇宙目錄中 | no longer in the universe catalog |
| 頁碼 | 第 %s／%s 頁 | Page %s of %s |
| 沒有紀錄 | 你還沒有到過任何平行宇宙。 | You have not visited any parallel universe yet. |
| 取名成功／清除 | 已把 %s 取名為「%s」。／已清除 %s 的名字。 | Named %s "%s". ／Cleared the name of %s. |
| 備註成功／清除 | 已更新 %s 的備註。／已清除 %s 的備註。 | Updated the note for %s. ／Cleared the note for %s. |
| 找不到 | 你的紀錄裡沒有 %s。 | %s is not in your journal. |
| 字太長或不合法 | 名字最多 24 個字、備註最多 100 個字，而且不能有格式碼或控制字元。 | Names are up to 24 characters and notes up to 100, without formatting codes or control characters. |
| 只限本人 | 只能由玩家本人查看或修改自己的探險紀錄。 | Only you can view or change your own journal. |
| 讀不到 | 旅行資料暫時無法讀取，請稍後再試。 | Travel data is temporarily unavailable. Try again later. |
| 損壞 | 探險紀錄資料損壞，無法讀取；旅行不受影響。 | Your journal data is damaged and cannot be read; travel is not affected. |
| 成就分頁 | 量子探險 | Quantum Exploration |
| 另一個世界 | 另一個世界：第一次穿過量子膜，抵達平行宇宙。 | Another World: Cross a quantum membrane into a parallel universe for the first time. |
| 平安回家 | 平安回家：從投影艙回到原本的世界。 | Safe Return: Return home from a projection chamber. |
| 似曾相識 | 似曾相識：再次抵達同一個平行宇宙。 | Déjà Vu: Arrive in the same parallel universe again. |

lang key 用 `message.quantumchamber.journal.*` 與 `advancements.quantumchamber.exploration.*`。

## 5. 存檔與相容 [Q5]

- **新增**：玩家資料多一個 NBT key（3.2）。沒有新檔案，也不改 journal、catalog、discovery、收據、chamber registry 的 schema。這是使用者 [Q5] 同意的存檔變更。
- **既有存檔**：玩家資料沒有這個 key，就當成空紀錄；不遷移、不回填。
- **降版**：舊版 mod 不認得這個 key；原版不保留不認得的玩家欄位，下次存檔時紀錄會無聲消失，不會壞檔。這點寫進 README。
- **玩家 checkpoint**：不衝突（第 2 節第 7 點）。
- **原地重建、接管、W10**：紀錄只掛在玩家身上，和艙體與宇宙的存檔無關。J1 動到塌縮流程的呼叫點，依 AGENTS 在 J1 跑一次 W10。

## 6. 測試

### 6.1 JUnit（`ExplorationJournal`、`UniverseShortCodes` 純邏輯）
- NBT 往返；exact keys；不認得的版本、型別錯、重複宇宙、含 `§` 的名字都拒讀。
- 上限（4096 筆、24／100 字）與字元規則。
- 到達與回家的更新規則；同一 session 重放不改變；`Arrivals` ≥ 2 時回報 `revisit` 事件。
- 短代號格式、解析（`U-7`／`u-7`／`7`／`U-7-ab12`）、n 重複時的消歧。

### 6.2 GameTest（測行為）
- **M5 原艙通道**：加在兩個平台都真跑的到期案 `passage_expires_after_one_of_two_crossed_and_the_chamber_opens_a_new_session_windows`（P 跨越、B 留在艙內）：
  - P 的紀錄有一筆，`Arrivals=1`、`LastFrom=ROOT`，並發放「另一個世界」；
  - **B 的紀錄是空的，也沒有成就**（G2 出口條件與 17.2「未跨越者不被記為到訪」）。
- **落盤**（守住 [Q5]「人到了與紀錄寫了一起落盤」）：同樣加在到期案，直接讀磁碟上的玩家檔。
  1. 跨越前，讀 `server.getSavePath(PLAYERDATA)/<P>.dat` 當基準，這時還沒有 U 這一筆。
  2. 跨越後立刻讀同一個檔：P 還沒登出，自動存檔每 6000 tick 才一次，所以這時的檔就是 `saveCrossedPlayerData` 寫的那一份。讀法是 `NbtIo.readCompressed(path, NbtSizeTracker.ofUnlimitedBytes())`。
  3. 斷言同一份檔裡 `Dimension` 已經是 U 的主世界 key，而且紀錄裡有 U、`Arrivals=1`。
  
  recorder 若被移到存檔之後，檔案會是「位置已在 U、卻沒有紀錄」，這一案就會紅。另外保留一個 `writeNbt` → 新玩家實體 `readNbt` 的往返，它只驗 mixin 的讀寫。
- **寫入沒有確認時不記**：用既有的寫入失敗案。
- **M7 回家**：`Home.Returns=1`，並發放「平安回家」（M7 段，只在 Windows）。
- **M8 前往另一個宇宙**：`LastFrom` 是出發宇宙的 UUID（M7 段）。
- **重訪**：規則由 JUnit 驗；GameTest 只核 `revisit` 事件確實接到成就。做法：直接對同一位玩家呼叫兩次 recorder，用兩個不同的 session。
- **死亡重生**（`copyFrom` 的 `alive=false`）之後紀錄還在。
- **指令**：
  - 查看、取名、清除、備註、找不到、超長、含 `§`、分頁；
  - permission level 0 的玩家可以用；
  - `/execute as` 別人、指令方塊、主控台都被拒；
  - 回覆沒有廣播。
- **損壞隔離**：兩位玩家在同一個 tick 跨越，第一位的紀錄是壞的。斷言：
  - 兩人都已跨越，兩人的 playerdata 都已存（用上一條「落盤」的讀檔做法核對）；
  - 第一位的原始 NBT 不變，指令回覆「損壞」。
  
  這也是 J1 的定向負控：把 recorder 的 try/catch 拿掉時，這一案要紅。

### 6.3 人工 smoke（要另外問使用者是否代操作）
單人：穿膜到新宇宙、取名、回家、再去同一個宇宙，看紀錄與三個成就。

## 7. 切片

| 片 | 內容 | 風險與審查 |
|---|---|---|
| J1 | `ExplorationJournal`、mixin、`ExplorationRecorder` 與兩個呼叫點、對應的 JUnit 與 GameTest、W10 | 中：動到跨越的確認點，但只多一個不會往外丟例外的呼叫。一席審查，加 6.2 的定向負控 |
| J2 | `UniverseShortCodes`、`ExplorationCommands`、lang | 低：一席審查 |
| J3 | `ExplorationCriterion`、三個 advancement、lang | 低：一席審查 |
| J4 | README 玩法段與已知限制、合併前的重型 CI、人工 smoke（另問） | 一席審查 |

**和 Linux spec 6.2 的關係**：Ubuntu 改成擋合併的必要檢查還在等第 3 次自然的程式 push。發行第一版的 `bd168c8` 可能已經補上；若還沒成立，J1 的第一個程式 push 就照 AGENTS 待辦處理（在那個 SHA dispatch 重型 CI，並在 Linux 測試機跑）。

## 8. 驗收

- V1：穿膜到達宇宙與回家都有紀錄，欄位正確；沒跨越的人沒有紀錄；重放不重複計數；寫入沒有確認的不記；紀錄和玩家位置走同一次存檔。
- V2：指令可以查看、取名、寫備註，限制與錯誤回覆照第 4 節；只能由本人改自己的紀錄，不能經由 `/execute as` 存取別人的紀錄。
- V3：三個成就各自在正確事件發放。
- V4：紀錄壞掉或記錄失敗，不影響旅行、存檔與其他參與者。
- V5：既有 GameTest、M7 各段、W10 與重型 CI 都綠（Windows）；Ubuntu 照 Linux spec 6.2 的現行規則。
- V6：release JAR 不含 testmod 類別。

## 9. 已知限制

1. 更新之前的旅行沒有紀錄（第 2 節第 4 點）。更新前就旅行過的玩家，下一次旅行才會拿到「第一次」的成就。
2. 跨越寫入沒有確認時不記這次到訪，包括：磁碟寫入未確認、session guard 被占或列已改變、前置檢查被拒。
3. 用舊版 mod 開檔，紀錄會無聲消失（第 5 節）。
4. 紀錄是個人的：隊友之間只能用短代號溝通，名字與備註不共享（[Q2]）。
5. op 用 `/data get entity` 本來就看得到玩家的 NBT，包括紀錄；這是原版行為，不另外擋。
6. 短代號只用於顯示，不是世界身分，也不能拿來傳送（原始設計 9.2、9.3）。
7. 超過 4096 個宇宙之後，不再新增紀錄。
8. 取名與備註要等下一次玩家存檔才落盤（3.5）。
9. 紀錄損壞之後就停止記錄。玩家無法用 `/data` 修改自己的資料，也沒有自助重設；要由管理員離線編輯 NBT（第 11 節第 4 題）。
10. 「第 N 天」跟遊戲內的天數一致：管理員用 `/time set` 會讓它跳動，關掉日夜循環時不前進（第 11 節第 2 題）。
11. 其他模組如果用 `withOutput` 包裝指令來源（例如擷取或記錄指令輸出的模組），經由它們執行的 `journal` 指令會被「只限本人」擋下（推論）。

## 10. controller 的決定

- **D-1**：元件拆成小類別，大檔只加呼叫（AGENTS「程式碼健康」）。
- **D-2**：記錄放在 `COMMITTED` 之後、`saveCrossedPlayerData` 之前，和玩家位置同一次落盤；沒有確認的不記。
  - 替代方案是在 roll-forward 收斂之後補記，但要在 recovery 加新的 hook，複雜度高，不做。
- **D-3**：短代號用 `AllocationOrdinal`＋1，不另存資料。
  - 替代方案是隨機詞組，好記，但要另外存，也要處理碰撞，不做。
- **D-4**：
  - 指令只有一個根 `/quantumchamber`，`journal` 是第一個子指令，其他名稱留給之後的子指令。
  - 一頁 8 筆，配合聊天欄的高度。
  - 只限本人：輸出對象必須是同一位玩家（3.5），這是為了守住 [Q2]。
- **D-5**：
  - 成就分頁的根就是「另一個世界」，不另做一個達不到的根。
  - 每次事件都觸發，交給原版去重。

## 11. 使用者確認紀錄（2026-12-17 09:3x，4 題都選建議項；題目與選項原文在 G2 note「spec 確認」節）

1. 第 4 節的字句、指令 `/quantumchamber journal`、上限（4096 筆、名字 24 字、備註 100 字）照草稿，不加短別名。
2. 「第 N 天」跟遊戲內的天數一致：用主世界的 `timeOfDay`。
3. 成就照原版在聊天欄公告。
4. 紀錄損壞時不提供自助重設，由管理員處理。

## 審查處理（v0.1 → v0.2）

- I1：6.2 在到期案加 B 沒有紀錄、沒有成就的斷言。
- I2：6.2 加「落盤」測試。
- I3：3.5 改成只限本人（輸出對象必須是同一位玩家）、回覆不廣播；9-5 加 `/data`。
- I4：第 11 節第 2 題列出三種天數算法交使用者決定；資料加 `FirstDay`／`LastDay`。
- M1：成就改成每次事件都觸發（3.6）。
- M2：3.6 寫明分頁在根成就達成前不出現；公告交第 11 節第 3 題。
- M3：3.4 改寫目前位置的表，原版三個世界都算「原本世界」，宇宙的地獄與終界加註。
- M4：`LastFrom` 固定是字串；3.3 寫明兩個呼叫點的出發地來源；recorder 不讀 catalog。
- M5：第 2 節第 5 點與 9-2 照實列出三種沒有確認的情況。
- M6：第 9 節補 4 條；自助重設交第 11 節第 4 題。
- M7：6.2 的損壞案改成兩人同 tick、驗行為，並作為 J1 的負控。
- M8：3.4 補消歧代號的解析與「不在目錄」的顯示。
- M9：字元規則同時套用在 decode。
- M10：1.2 列出省略的兩個欄位與理由。
- M11：行號改成 `CollapseAuthorities:857`、`HomePassage:1137-1152`；第 2 節第 9 點更正訊息參數的說法；W10 統一在 J1。
- M12：第 7 節補和 Linux spec 6.2 的關係。

窄範圍複審（同一席，v0.2 → v0.3）：
- Important-1：1.21 沒有公開的 `getOutput()`，3.5 改成用 `@Accessor("output")` mixin、比身分；並寫進讀碼確認的通過與拒絕情境。可能誤擋其他模組的 `withOutput` 包裝，列為第 9 節第 11 點。
- Important-2：6.2「落盤」改成跨越前後直接讀磁碟上的 `.dat`，同時斷言位置與紀錄；`writeNbt` 往返只驗 mixin。損壞隔離案也用同樣的讀檔做法。
- M-a：3.2 註明天數欄位依第 11 節第 2 題決定去留，decode 不檢查天數的大小關係。
- M-b：3.4 與第 4 節補「其他維度」。

## 修訂（2026-12-17，J3：成就分頁的根）

正文不改，以這一節為準。

- 起因：原版成就分頁的標題就是根成就的標題（plan 讀碼勘誤第 5 點）。第 4 節「成就分頁：量子探險」和 D-5「分頁的根就是另一個世界」不能同時成立。
- 使用者裁示：2026-12-17 以 AskUserQuestion 選甲「加一個同時達成的根『量子探險』（建議）」。題目、選項與說明的原文在 G2 note `docs/implementation-notes/2026-12-17-g2-exploration-log.md` 的「J3 開工前的裁示：成就分頁標題」節。
- 這一題取代 D-5 的第一點（「成就分頁的根就是『另一個世界』，不另做一個達不到的根」）。D-5 的第二點（每次事件都觸發，交給原版去重）不變。
- 做法：
  - 多一個根 `quantumchamber:exploration/journal`：標題用第 4 節「成就分頁」那一列（量子探險／Quantum Exploration）；條件和「另一個世界」相同（`arrival`），兩者同時達成；不跳通知、不在聊天欄公告（`show_toast`、`announce_to_chat` 都是 false）；分頁背景放在這個根。
  - 根的說明（advancement 必填）沿用第 4 節「另一個世界」的說明字句，用獨立的 key，字句相同。沒有新增玩家看得到的字句。
  - 「另一個世界」的父成就是這個根；「平安回家」與「似曾相識」的父成就是「另一個世界」。
  - 三個成就照 3.6 與第 11 節第 3 題，跳通知、在聊天欄公告。
- 影響的段落：3.6 表格的「另一個世界（分頁根）」改讀成「另一個世界（根『量子探險』底下）」；3.6「分頁在根成就達成之前不會出現」通常成立，因為根和「另一個世界」同時達成。例外：原版只要任何一個子孫成就達成，祖先也會顯示。所以更新前出發、更新後才回家的玩家（第 9 節第 1 點），或被管理員單獨給了「平安回家」的玩家，會先看到分頁，根顯示成未達成。這只影響外觀，列進 README 已知限制（J3 審查 m2）。

## 修訂（2026-12-19，小收尾 1.3.2）

正文不改，以這一節為準。依據 [小收尾 spec](2026-12-19-small-wrapup-design.md) 3.1；使用者裁示原文在 note `docs/implementation-notes/2026-12-19-small-wrapup.md` 的 Step0 第 1 題。
- 第 4 節字句表「讀不到」那一列（`G2:223`）與 `G2:147` 的引文：`message.quantumchamber.journal.unavailable` 改成「旅行資料無法讀取：剛重新載入設定就稍後再試，一直出現請找管理員。」，英文「Travel data can't be read. If settings were just reloaded, try again later; if it keeps happening, ask an admin.」。和出發被拒的同義句（M9 `start_rejected.data_unavailable`）字句相同。觸發條件與回覆方式不變。

## 修訂（2026-12-24，1.7.0；使用者同意設計）

正文不動，以下取代對應字句。規則、驗收見 [1.7.0 設計](2026-12-24-release-1-7-0-design.md) 的 S1，裁示原文在 note `docs/implementation-notes/2026-12-24-release-1-7-0.md` 的「設計裁示」節。
- **3.5 指令**：多一個 `/quantumchamber journal target <代號>`，指定下一趟要去的宇宙；省略代號是取消。規則同其他子指令：只限玩家本人、只能指定自己紀錄裡的宇宙。
- **第 4 節字句**：列表裡在宇宙目錄中的每一列後面多一個可以點的「[指定]」或「[已指定]」；有指定時，位置那一行之後多一行「已指定：…」。
- 到達指定的宇宙時（3.3 的到達記錄點），指定就用掉。指定不寫進玩家資料，探險紀錄的存檔格式不變。
