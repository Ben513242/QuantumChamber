# 小收尾 1.3.2 設計（v1.0）

- 依據：使用者 2026-12-19「開始A. 小收尾」與同日 4 題裁示（原文在 note `docs/implementation-notes/2026-12-19-small-wrapup.md` 的 Step0）。
- 小任務：spec 內含實作與驗證，不另寫 plan。
- 版本：1.3.2（裁示第 4 題）。

## 1. 範圍

| 片 | 內容 | 執行 |
|---|---|---|
| S1 | 14 則寫死的中文提示改走語言檔：中文逐字不變，補英文 | 實作子代理，一席審查 |
| S2 | 「旅行資料」兩句改字句（裁示第 1 題）；終界的基岩一律不轉成合金（裁示第 2 題） | 同一位實作子代理接續，一席審查 |
| D | README、CHANGELOG、版本號、相關 spec 的文末修訂、AGENTS；M10 spec 6.1 的遺留依裁示第 3 題以文字結案 | controller |

不做：
- 不改任何遊戲流程、比較器數值、存檔格式、mixin 或相依。
- 不改紀錄給管理員看的 log 字句（只動玩家看得到的訊息）。
- 不補 spec 6.1 的 GameTest（裁示第 3 題）。
- 不動保護檔 `HomeClosure`、`HomeRootFence`、`HomeRootTickets` 與 M7 T4 的 testmod 檔（`M7Home*Phases`、`M7HomeProbe` 等）。實作中發現必須改，先停下回報。

## 2. S1：14 則提示改走語言檔

### 2.1 規則
- 每則改成 `Text.translatable(key)`；`zh_tw.json` 的字句和原本寫死的字串**逐字相同**（含標點與「QuantumState」這種寫法），`en_us.json` 新增英文。
- 其他語言的 client 照原版規則退回 `en_us`（原本看到中文）。這是預期的改變，寫進 CHANGELOG。
- 送出的位置、時機、actionbar／聊天欄的選擇都不變。
- `SessionEntranceDoorService.ToggleResult` 的第二個欄位從字句改成 key，欄名改成 `messageKey`；`ChamberControllerBlock` 送出時用 `Text.translatable`。

### 2.2 字句表

key 前綴都是 `message.quantumchamber.`。

| # | 位置（main 的 `5bd6a1cc`） | key | zh_tw（不變） | en_us（新增） |
|---|---|---|---|---|
| 1 | `chamber/ChamberControllerBlock.java:145` | `controller.door_fault` | 艙門交易故障，已禁止新啟動；請完成一次成功開／關門以修復。斷電仍可安全返還。 | Door operation failed; new departures are blocked. Open or close the door successfully once to fix it. Cutting power still returns everyone safely. |
| 2 | 同檔 `:156` | `controller.unpowered` | 艙門已切換；目前未供電。 | Door toggled; the chamber has no power. |
| 3 | 同檔 `:158` | `controller.invalid` | 艙門已切換；量子功能已停用或結構無效。 | Door toggled; quantum functions are disabled or the structure is invalid. |
| 4 | 同檔 `:159` | `controller.idle` | 已供電保護；請關門、進艙並讓全員取得 QuantumState。 | Powered and protected. Enter, close the door, and make sure everyone has Quantum State. |
| 5 | 同檔 `:160` | `controller.ready` | 條件已齊，等待啟動。 | All conditions met; waiting to start. |
| 6 | 同檔 `:161` | `controller.armed` | 艙體已進入量子準備、活動或安全返還狀態。 | The chamber is preparing, on a trip, or returning everyone safely. |
| 7 | `candidate/CandidateDoorInteraction.java:104` | `candidate.selected` | 量子候選已鎖定，等待塌縮 | Quantum candidate locked; waiting for collapse. |
| 8 | 同檔 `:106` | `candidate.locked` | 候選已鎖定。 | A candidate is already locked. |
| 9 | `corridor/SuperpositionEntityPolicy.java:77` | `corridor.entity_refused` | 量子走廊內不能放置船、盔甲架、展示框、生物等實體；物品未消耗。 | Boats, armor stands, item frames, mobs and other entities can't be placed in the quantum corridor; the item was not used. |
| 10 | `corridor/CorridorPageManager.java:643` | `corridor.entrance_wall` | 左右走廊的入口正門位於走廊牆面，不開放切換。 | The entrance chamber's front door is part of the corridor wall and can't be toggled. |
| 11 | 同檔 `:644` | `corridor.entrance_denied` | 入口狀態、身分或操作條件不符，拒絕操作並保持保護。 | Entrance state, identity or conditions don't match; the action was refused and protection stays on. |
| 12 | 同檔 `:656` | `corridor.entrance_busy` | 本 tick 幾何預算不足，請稍後再試。 | Not enough build budget this tick; try again shortly. |
| 13 | 同檔 `:666` | `corridor.entrance_toggled` | 入口艙門已切換。 | Entrance chamber door toggled. |
| 14 | `corridor/SessionEntranceDoorService.java:13` | `corridor.entrance_unknown` | 未知或恢復中的入口身分，保持保護並拒絕操作。 | Unknown or recovering entrance identity; protection stays on and the action was refused. |

### 2.3 測試
- JUnit（新增或併入既有的 lang 測試，比照 `G1LangTest`、`M9LangTest` 的寫法）：14 個 key 在兩個語言檔都存在且不空；zh_tw 等於上表逐字。
  - 防的風險：漏 key 時遊戲裡直接顯示 key 字串；中文玩家看到的字句被意外改掉。
- 既有 GameTest 直接比對中文字串的地方（`M4CandidateDoorGameTests`、`M7ExploreCorridorGameTests`、`M9StartRejectionSupport` 的 `READY_TEXT` 等），改成比對 key，斷言的意思不變（例如「恰一則」照舊）。
  - 防的風險：改成 translatable 之後，伺服器端取到的字串變成英文或 key，舊斷言會假失敗或失去辨識力。
- 不新增 GameTest 案例。

## 3. S2

### 3.1 「旅行資料」兩句（裁示第 1 題）

| key | zh_tw（新） | en_us（新） |
|---|---|---|
| `message.quantumchamber.m9.start_rejected.data_unavailable` | 旅行資料無法讀取：剛重新載入設定就稍後再試，一直出現請找管理員。 | Travel data can't be read. If settings were just reloaded, try again later; if it keeps happening, ask an admin. |
| `message.quantumchamber.journal.unavailable` | 同上 | 同上 |

- 只改字句；觸發條件、送出位置不變。
- 更新 `M9LangTest`、`ExplorationLangTest` 的預期字句；`ExplorationCommands` 的 Javadoc「字句不變」改成指向本 spec。

### 3.2 終界的基岩一律不轉（裁示第 2 題）
- `chamber/NaturalBedrockLayers`：在原版終界（`World.END`），任何高度的基岩都算在「不轉」的範圍。主世界與地獄的規則不變。
- 呼叫端（`ShellTargets.convert`、`ArmorConversion.convert`）不改；它們已經透過 `NaturalBedrockLayers.contains(World, BlockPos)` 判定。
- 純判定函式維持不依賴世界物件，方便 JUnit；簽名可以調整，既有測試跟著改。類別 Javadoc 刪掉「終界的結構基岩不在範圍內（已知限制）」，改寫成新規則。
- 不做：已經轉成合金的格不轉回；資料包自訂、類似終界的維度不在範圍內（判定只認 `World.END`）。
- 玩家看得到的後果：在終界用創造模式基岩蓋的艙，通電後那些基岩格維持基岩外觀；艙照樣成立、照樣能用（`ChamberDetector.validate` 與外裝甲判定本來就把基岩算數）。
- JUnit：終界的 `bottomY`、0、出口傳送門附近的高度（例如 60～64）、建築上限都回 true；主世界與地獄既有的邊界不變。
  - 防的風險：生存玩家把出口傳送門、折躍門、黑曜石柱頂的基岩轉成合金後挖走（壞掉結構、白拿合金）。
- 不新增 GameTest：GameTest 的測試世界在主世界；轉換的接線已由 M10 P3a 的 default GameTest 覆蓋。

## 4. D（controller）
- README：
  - M8 已知限制與 M9 出發被拒表格、M9 已知限制：改成新字句，刪掉「字句寫『暫時』」那一條；
  - M10 已知限制：終界那一點改成「1.3.2 起終界的基岩一律不轉」；
  - M10 節補 spec 第 15 節第 6 點：原地重建接管舊外殼時，沿用舊外殼的尺寸；
  - G1 已知限制刪掉第 10 點（控制器提示沒有英文版）。
- CHANGELOG 加 1.3.2 段；`gradle.properties` 的 `mod_version=1.3.2`。
- spec 文末修訂：M9 spec（`data_unavailable` 字句）、G2 spec（`journal.unavailable` 字句）、M10 spec（第 14、17 節的終界）、G1 spec（第 458 行「沒有英文版」），各加一段指向本 spec。
- M10 spec 6.1 的遺留以文字結案（裁示第 3 題）：正式流程不會產生 `destroyed=true` 的紀錄（拆艙是整筆移除），規則本身由 `M10ProjectionTierTest` 以注入的 record 覆蓋。寫進本任務 note 與 AGENTS。

## 5. 驗證
- 每片 Tier 1：`.\gradlew.bat test`（全套 JUnit），加上受影響的 GameTest：
  - S1：default GameTest（含 `M2CorridorGameTests`、`M4CandidateDoorGameTests` 與 M9 的出發被拒案例），以及 M7 段 `ExploreSelect`、`ExploreEntry`、`PrepareWait`、`PrepareTimeout`；實作者讀過測試後，若有其他段比對這些字句，一併跑。
  - S2：全套 JUnit 與 default GameTest（基岩層案例）。
- push 後 CI（Windows＋Ubuntu）兩個都要綠。
- 合併 `main` 之前手動 dispatch 重型 CI（AGENTS 規則）。
- W10 不跑：存檔格式與塌縮流程沒有改動。
- 人工 smoke：controller 建議不做。中文逐字不變與 key 存在由 JUnit 核；終界規則由 JUnit 核判定、既有 GameTest 核接線。整合時一併問使用者。
- release JAR 照常核：不含 testmod、gametest、fault mixin 或 probe 類別。
