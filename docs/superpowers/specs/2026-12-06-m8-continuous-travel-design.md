# M8 連續穿越：binding spec（v1.5，已採用）

日期：2026-12-07。基準工作樹：`codex/m8-continuous-travel`，從 main `acec10f` 開出；Step0 文件 commit `4561036`。
狀態：v1.5 已採用。規格席（初審 C0／I4／M13 → 窄審 C0／I0／M4）與技術席（初審 C0／I5／M11 → 窄審五輪，最後一輪 C0／I0／M2）兩席的 Critical／Important 都已清零，最後的 Minor 由 controller 同輪修正。目前沒有任何實作或測試結果；本文的「推論」都是讀碼推得，沒有實跑。文末的「勘誤」節是 plan 審查時發現的 §13 錯誤與漏列；使用者 2026-12-07 選「同意這節勘誤（建議）」，已生效（M8 note「plan 採用與使用者裁示」節）。文末另有「修訂」節（2026-12-08；標 [C*] 那幾點的玩法結論與 E-3～E-6 的勘誤句是使用者裁示，其餘是 controller 決定）。
範圍唯一來源：[M8 note](../../implementation-notes/2026-12-06-m8-continuous-travel.md) 的「範圍裁示（2026-12-06）」第 1～6 題、「玩法補充裁示（2026-12-06，spec 前盤點之後）」第 7～10 題，以及「範圍摘要」「沿用 M7 的常駐規則」「不在 M8 範圍」各節。
本文沒有寫到要改的 M2、M4、M5、M6、M7 契約，一律維持原樣；要改的都列在第 15 節。唯讀盤點報告是 M8 SDD `inventory-m8-20261206.md`。程式行號以 `acec10f` 為準，`src/main/java/dev/quantumchamber/` 前綴省略。

變更紀錄：
- v1.0（2026-12-06）：初稿。
- v1.1（2026-12-06）：依規格席（C0／I4／M13）與技術席（C0／I5／M11）兩份審查修正，並照 controller 對五個開放選擇的決定修改（候選失敗不讓 session 失敗、一般門選定失敗比照 M7、D-3 改寫、`Optional<Explore>` 與兩個謂詞、成長量以代理列計算）。主要改動如下：
  - 新增 7.1「Java 表示」與 7.4「失敗語意」；
  - SOURCE 改為不經 CloseIntent 的移除路徑，M7 共用 enum 不加值；
  - 刪除 `UnknownPresetRequiresLow`；
  - 補驗收 V05、V11、V13、V15、V18、V19、V21；
  - §11.3 照錄完成定義；
  - §13 逐案寫承接；
  - §15、§16、§17 補項。
  - 逐項對照見 M8 SDD `spec-fix1-report.md`。
- v1.2（2026-12-07）：依規格席窄審（C0／I0／M4）與技術席窄審（C0／I2／M5，另有三項 PARTIAL）修正，並照 controller 的三點決定修改（採用 D-27、SOURCE 收尾的次序與重做、最壞情況照實寫）。主要改動如下：
  - 新增 7.1 的「封存原因讀取點」表；
  - 7.4 分成「寫出前失敗」與「寫出結果不明（possiblyMoved）」兩種情況；
  - SOURCE 新增專用的 finish 入口，checkpoint 改用 `ChunkSaveCheckpoint`，重做不要求參與者在艙內；
  - D-20 的退避只套在失敗的 key；
  - D-28 只限 M8 space；
  - 補 §15（M4§9 :218、M7§6 :186、§5.3 :172）、§14、V16、V18、V19、V22。
  - 逐項對照見 M8 SDD `spec-fix2-report.md`。
- v1.3（2026-12-07）：依技術席第二次窄審（C0／I1／M2；上一輪項目全部 CLOSED）修正，處置方向是 controller 的決定。主要改動如下：
  - 5.2 的 SOURCE 收尾加 per-SID 退避（200→12000 ticks），每個失敗點記退避、WARN 去重；本 instance 改過門之後的重試一律用重做條件，重做不要求即時供電（新增 D-31；同步 §9、§12、§16、D-5、V09）；
  - 7.4 與 §14 改寫 pending 的實際收斂路徑，寫明最長約一個 autosave 間隔的凍結；
  - 7.1「封存原因讀取點」表補 `HomePassage` 型別為 `Seal` 的參數與簽章。
  - 逐項對照見 M8 SDD `spec-fix3-report.md`。
- v1.4（2026-12-07）：依技術席第三次窄審（C0／I1／M2；上一輪的新 I-1 與 M-2 已關閉，M-1 只到 PARTIAL）修正，處置方向是 controller 的決定。主要改動如下：
  - 閘門與權威分層（新增 D-32）：當站閘門只含物理訊號，權威在閘門之後依 M7 的分層核對，持續失效就封存。5.1 新增「當站權威」列，改寫 PREPARE、提交塌縮、PASSAGE_READY 各列；
  - SOURCE 的重做條件只看已載入、結構合法；SOURCE 列可以封存（5.2 新增「SOURCE 的封存」、7.3、5.6），永久原因走 M7 v1.6 D 的解除路徑；
  - V15 補三個例子（含 WAITING 中權威失效、SOURCE 權威失效）；§9、§12、§15、§16 同步；
  - 7.4 與 §14 刪掉「舊候選列有返還工作」，改寫成被 `requireRoom` 擋下；
  - V09 的退避 fixture 改用 journal 寫出的故障注入，寫明 `pendingRestartRequired` 以測試 hook 解除；
  - 全文自查「閘門、重做條件、核實、VALID」的用法：另外補了 DORMANT 觸發與 PASSAGE_READY 的權威分層、進入 SEALED 時釋放目的世界票、UNIVERSE 的重啟限定重試條件；「當站失效」改寫成物理訊號。
  - 逐項對照與自查結果見 M8 SDD `spec-fix4-report.md`。
- v1.5（2026-12-07）：依技術席第四次窄審（C0／I1／M1；上一輪三項與自查的 7 處都已確認）修正，只改這兩項，處置方向是 controller 的決定：
  - 重啟限定封存的重試不再要求權威 VALID，比照 `dormantEntry` 只因技術等待不提交；持續失效時回到 COLLAPSING，再改封為永久原因（新增 D-33）。改了 5.6、5.2、§9，§15 補一列與 M7 `unreadableRetry` 的差異，V15 補一例，§14 補一行 M7 HOME 列的已知限制，§16 補第 14 點；另寫明回到 COLLAPSING 之後要登記當站來源票的 owner（給 plan 的提醒）；
  - 5.2 新增 SOURCE 的「準備階段」：閘門成立之後進入，技術等待與退避期間不離開，只有物理訊號不再 OK 才回 WAITING，嘗試改門之後改用重做條件。
  - 逐項對照見 M8 SDD `spec-fix5-report.md`。
  - controller 在 fix5 之後直接補兩處（2026-12-07）：5.2 與第 16 節第 13 點的「起草讀法」改標為 controller 已採用；第 14 節補一行「曾 READY 的一般門列」的已知限制。
  - 技術席第五次窄審 C0／I0／M2（M8 SDD `spec-review-tech-seat-fix5.md`）：兩項 Minor 由 controller 在同一輪修正，不送複審——7.3 的 restore 邊改寫成「非永久原因的 SEALED→COLLAPSING」並限定曾 READY 的列；5.6 與 5.2 寫明提交 checked 成立時才算用掉本 instance 的這次；第 14 節「曾 READY 的一般門列」補上開服當下的前提，並改正 ERROR 的條件。（2026-12-07，plan fix1 期間：文末新增「勘誤（待使用者裁示）」節，E-1 是第 13 節對 `entry_start_messages_follow_root_status` 的 DESTROYED 子情境，E-2 是第 13 節漏列、依賴 START_CHECK、暫占或 STAGING 的案例；本文其他地方不改，這一節待使用者裁示，同意之前不生效。本句接在同一行，是為了不讓既有行號位移。）（2026-12-07：使用者選「同意這節勘誤（建議）」，勘誤節已生效。）

## 0. 來源標記

- `[Qn]`：M8 note 第 n 題。第 1～6 題在「範圍裁示」節，第 7～10 題在「玩法補充裁示」節。
- `[Sum]`：M8 note「範圍摘要」節。它是 controller 依原文整理的摘要，衝突時以題目原文為準。
- `[R⑤]`、`[R⑥]`：M8 note「沿用 M7 的常駐規則」節第⑤、⑥項。
- `[M7-Nn]`、`[M7-N14a]`：M7 note（`docs/implementation-notes/2026-11-13-m7-return-home.md`）範圍裁示第 n 題；14a 指第 14 題細節 a（:3513）。
- `M7§x`、`M7 v1.6 A`：M7 spec `2026-11-13-m7-return-home-design.md` 的條號與 v1.6 小節。`M5§x`、`M4§x` 同理，分別指 `2026-10-01-m5-collapse-passage-design.md`、`2026-09-21-m4-candidate-doors-design.md`。`M6:n` 指 `2026-10-24-m6-universe-generation-design.md` 第 n 行。
- `[D-n]`：controller 的技術設計決定，不是使用者裁示；第 8 節逐條寫理由。標「controller 決定」的，是 controller 在 v1.1、v1.2 兩輪修訂時對開放選擇的決定；其餘 [D] 是起草者的提案，經審查採用。
- 「推論」：讀碼推得，未以測試或執行證實。
- 引用來源原文時加引號，而且逐字；轉述不加引號。章節名、提示字句（照錄 lang 檔）、名詞與 controller 自訂的名稱（例如「HOME＋全牆」）也用引號標示，這些不是引用來源。

## 1. 範圍、名詞與交付

### 1.1 名詞

| 名詞 | 定義 |
| --- | --- |
| 原艙 A（Root） | 這座艙在 canonical 主世界的既有 ORIGIN，chamber registry 有紀錄（M7§3）。 |
| 投影艙 | 這座艙在某個平行宇宙 U 的 COMPLETE 投影，projection ledger 的 key 是 `(ChamberUuid, UniverseId)`（M5§6.5）。 |
| 當站（Entry） | 本趟出發的投影艙：M7 的 B，以及之後各站 C、D…。依 [Q2]，每一站都以自己所在的宇宙為準。 |
| 一般門 | 走廊裡的 M4 候選門（SOURCE、EXISTING、NEW）。 |
| HOME 門 | M7 的回家門；位置、外觀與選門檢查沿 M7§4.2。 |
| 一般門旅程 | 從當站出發、沒有選 HOME 門的旅程，包括還在走廊、尚未選門的那一段。第 7 題所說的「進行中的一般門旅程」就是這個意思，所以走廊中尚未選門的列也在第 7 題的範圍內（[D-8]）。 |
| HOME 旅程 | 從當站出發、選了 HOME 門的旅程；選定之後完全沿 M7。 |
| Dead Chamber | 原艙 A 已被拆除，也就是 chamber registry 健康，但已沒有這個 Chamber UUID 的紀錄，或紀錄是 destroyed。這時這座艙的所有投影都不能再出發（[Q7]）。 |
| M8 列 | 新的熱 journal 列，`RecordVersion=3`，帶 `Explore`（第 7 節）。 |
| M7 列 | M7 的 HOME 列，`RecordVersion=2`。M8 列選了 HOME 之後也變成 M7 列（[D-2]）。 |
| 舊候選列 | 從 A 出發的列，沒有 `RecordVersion`，沿 schema5 的形狀。 |
| HOME 占住 | 有人點了 HOME 門、正在等 A 的 SELECT_CHECK 結果的暫時狀態（[Q8]），最多 200 server ticks（M7§7）。 |

### 1.2 玩家看得到的行為

| 條款 | 本次交付 | 來源 |
| --- | --- | --- |
| 從投影艙出發 | 當站供電、全員具 QuantumState、完整入艙並親手關門，就進走廊。**不檢查 A**：不暫時載入 A，也不看 A 的電位、停用或結構。 | [Q9]、[Sum] |
| Dead Chamber | A 被拆除後，這座艙所有投影都不能再出發。比較器 0，關門時提示原因。 | [Q7]；比較器沿 M7 現行；提示 [D-16] |
| 走廊 | HOME 門沿 M7 的位置，其餘門位都是一般候選門。 | [Q1]、M7§4.2 |
| 選門 | 一般門之間，先完成 checked 寫入的人贏（M4 first-wins）。點 HOME 門會先占住這次選擇：檢查期間其他人點一般門，只看到「已有人在選回家門」。A 檢查失敗（HOME 門鎖住）就放開。 | [Q8]；占住期間點 HOME 門的提示 [D-10] |
| 一般門的內容 | 原艙門直接打開＝留在當站；「同 seed」類以當站的生成設定為基準；「已去過的宇宙」＝整個存檔已發現的宇宙，排除當站與 A。 | [Q1]、[Q10]、[M7-N15] |
| 前往下一個宇宙 | 返還當站 → 當站的量子膜 → 下一個宇宙同座標；沿 M5 的塌縮、PREPARE 與通道，出發端換成當站。 | [Q1]、M5§7–§10 |
| 抵達已有同艙投影 | 只修補外殼、Controller 與門，保留艙內（M5 的 REPAIR）。 | [Sum]、M5§9.2 |
| 取消與藥效 | 走廊中途取消、喝牛奶、藥效到期都回到當站；斷線、重啟與走廊死亡也回到當站。 | [Q1]、[M7-N14] 細節 b；斷線與重啟沿 M7§10；死亡沿 M7 2026-11-26 裁示（M7 note :1015） |
| 一直往下走 | C→D→…，不計站數。 | [Q2] |
| 任一站的 HOME | 回原艙 A 同座標；HOME 門鎖住的條件照 M7。 | [Q3] |
| A 不能回 | A 斷電、停用或結構不完整時，只鎖 HOME 門，一般門照常。 | [M7-N14a]、[Sum] |
| 同艙一次一趟 | A 原艙與各站投影艙合計，同時只能有一趟旅程。 | [M7-N8]（controller 沿用，[Sum]） |
| A 被拆除時進行中的旅程 | 一般門旅程照常走完，目的地不是 A。已選 HOME 門的照 M7 停止回程。 | [Q7] |
| 外觀 | 不改；HOME 門維持 M7 的最小區別。 | [M7-N10] |

### 1.3 不做

- 延到下一個 milestone（[Q1]）：停用與拆除權限、離線參與者、原地重建艙、等待上限與狀態提示。M7 v1.6 E 寫成屬於 M8 的三處也一併改到下一個 milestone（第 14 節）。
- HOME 回上一站、限制只到 C（[Q2]、[Q3] 未選）；只限這座艙去過的宇宙（[Q10] 未選）。
- M8 note「不在 M8 範圍」列的其他項目：在投影新蓋的艙作為起點、外觀改版、完整狀態提示與探險紀錄、專屬 Nether／End family、可逆佔位、自選航路、任意生物或載具旅行。
- M7 技術債表的項目（M7 note「M7 已知限制與技術債」節），除非 M8 的審查判為 Critical／Important（M8 note「不在 M8 範圍」最後一點）。
- `FamilyCapabilityVersion` 維持 0，平行宇宙只有主世界（M6 v1.7）。
- **從 A 出發的行為一律不變**：候選、M6:180 的未知 preset 阻擋、選定失敗時整組返還、候選容量上限都照 M4～M6。第 4 節與 7.4 節對失敗處理的改變，只適用於 M8 列（controller 決定）。

## 2. 從投影艙出發

### 2.1 次序

全部在 server thread 的同一步完成，次序比照 A 的 `SuperpositionSessionManager.startClaimed`（SSM:1358-1400）：

1. latch（M7 v1.6 A）：當站的 `RearmRequiresPlayerClose` 為真時拒絕。
2. 平台的原生玩家 checkpoint 能力（`checkpointCapable`）。
3. 當站資格：exact live world、Controller instance、PROJECTION、結構、封艙、供電、cohort 全員 QuantumState、跨 session 玩家可用（M7§4.1 第 1～3 步原樣）。
4. 當站權威：`HomeEndpointAuthority.resolveEntry` 成立。它包含「A 的 registry 紀錄存在、身分相符、未 destroyed」，只讀 registry，**不載入 A 的 chunk**。
   - 不成立時拒絕。拒絕原因分成 Dead Chamber 與未核實兩類，分類規則見第 6 節與 [D-26]。
5. 同艙全域暫占（`claimProvisional`）。
6. 凍結候選 context（第 4 節）→ 參與者快照與藥效快照取自當站 → 租走廊（M8 幾何模式，[D-25]）→ checked ARMING（M8 列，經 `admitHome`）。
7. ARMING 讀回確認之後，才取當站來源票、排入走廊幾何。之後沿 M7 HOME runtime 入場（checked SUPERPOSITION）。

### 2.2 契約

- 不取 A 的 START_CHECK 票，不送「正在檢查原艙…」，也不因 A 的電位、停用、結構或未載入而拒絕（[Q9]）。M7§4.1 第 4 步的後半（取 A 檢查票）、第 5 步、§6 :182 與 §7 :198 的 START_CHECK 部分，由本節取代（第 15 節）。
- 第 5 步之前的拒絕：沒有暫占、票、reservation、journal 或玩家移動。
- ARMING 寫出結果不明：沿 M7 `admitHome` 失敗後的 `homeAbandons`＋`finishHomeAbandoned`（SSM:684-694、:718-740）。per-SID 退避；未確認的殘留收斂之前，保留暫占與 reservation（M7§6 :184）。
- 走廊入場、整組返還、藥效與 cohort 規則沿 M7（`LATERAL_BUFF_MAINTAINED`、`RestoreEntryEffectOnReturn=0`）。
- 已在進行的 M7 列不受本節影響（7.8）。

## 3. 走廊與選門

### 3.1 幾何

- HOME 門沿 M7§4.2：`HomeDoorKey=(SessionUuid, 1, POSITIVE_LATERAL)`，25 格帶 `home_marker` 的 bulkhead；station0 的 POSITIVE 側仍是入口 overlay。
- M8 列的走廊（M8 幾何模式）：其餘側門位置（每個 station 的 NEGATIVE、POSITIVE 兩側，扣掉入口 overlay 與 HOME 門）都是一般 bulkhead 門，依 M4§3 的完整性條件成為候選門。
- 換頁沿 M7 的 HOME 換頁：新舊租約聯集以 checked roll-forward 寫入；容量拒絕是可重試的 pending。新實例照樣生成一般門；HOME 門只在 station1 出現一次。
- HOME key 的排除**只適用 M8 列**（[D-9]）。從 A 出發的舊候選列走廊，`(SID,1,POSITIVE)` 仍是合法候選門，行為不變。

### 3.2 一般門的選擇

- 沿 M4§10 與 `CandidateLedgerService.trySelect`：在 guard 內以 checked restore CAS 寫入 SUPERPOSITION→MEASURED 與一般門選擇；先完成 checked 寫入的人贏。
- 選門者條件沿 M4 與 `CPM.candidateSelectionRecord`：exact 在線、存活、非旁觀的凍結 cohort 成員；全員仍有效；沒有人已 Returned；完整門與租約都已就緒。
- HOME 占住期間一律拒絕（3.3）。
- 選定的那一筆寫入同時把 ledger 縮成被選中的那一筆（[D-3]，7.3）。
- 寫入沒有成立時，比照 M7 HOME 選定失敗（`continueHomeSelects` :1131-1136；controller 決定，[D-21]）：
  - 記 WARN（同原因去重，附 cause）；
  - 列保持未選定；
  - 點門者收到「選門沒有完成，請稍後再點一次門。」（`message.quantumchamber.m8.select_failed`）；
  - 不整組返還，大家可以再點。
  - 精確語意見 7.4。
- **選定之後點門（只限 M8 space）**：
  - 已選定之後（任一種選擇），點這個 SID 走廊 current mapping 上的任何完整側門或 HOME 門，都收到「候選已鎖定。」。
  - 判斷依走廊幾何，不依 ledger：選定之後，ledger 只剩一筆，或已沒有 Explore（[D-28]）。
  - 這一條只適用 reservation 時就是 M8 模式的 space（[D-25]）。重啟之前照本條；重啟之後 `restoreHomeSpace` 不建 current mapping，照 D-25（點了沒有反應）。
  - 純 M7 走廊（M7 列）選 HOME 之後再點 HOME 門，維持 M7 的靜默 FAIL（`homeSelectValid` 為假，SSM:1058-1083），不改。

### 3.3 HOME 門的選擇與 HOME 占住 [Q8]

- 點 HOME 門的受理、檢查與提交沿 M7§4.2：
  - 借 A 的 SELECT_CHECK 票，最多 200 ticks；
  - 票 FULL 的 tick 在 guard 內重驗全部條件，再核 A 此刻的 enabled、身分、結構與即時電位；
  - 全部通過，才以 checked 寫入 MEASURED＋HOME。
- **占住**：受理的那一刻起，到這次請求結束，這個 SID 處於 HOME 占住狀態。
  - 其他人點一般門：FAIL，不寫 journal，對點門者送 actionbar「已有人在選回家門」（`message.quantumchamber.m8.home_selecting`），每次點門一則。
  - 其他人點 HOME 門：同上（[D-10]；M7 原本是靜默 FAIL，SSM:1064）。
  - 原點門者點一般門：FAIL，不改選，占住不解除；送「正在檢查原艙…」（`m7.checking_root`）（[D-29]）。
  - 原點門者再點 HOME 門：沿 M7，FAIL。
- **放開**：下列任一種情況結束占住，大家可以再選。
  1. A 檢查不是 READY：沿 M7，送原因（`root_unpowered`／`root_disabled`／`root_destroyed`／`root_invalid`）給原點門者，HOME 門保持未選定，也就是「HOME 門鎖住」。
  2. 200 tick 逾時（`check_timeout`，`timeoutHomeSelect`）或 `/reload`。
  3. FULL 時重驗失敗：例如原點門者離開門、cohort 有人藥效失效。
  4. 走廊失敗、取消或返還開始（喝牛奶、當站斷電）；此時整組回當站，票釋放。
  5. HOME 選定的寫出沒有成立：沿 M7，送 `m7.select_failed`，保持未選定。
- **成功**：checked MEASURED＋HOME，選擇就此固定。
- 占住只存在記憶體（沿 M7 `HomeSelectRequest`），不持久。重啟時，未選定的列依 M7§10 轉 RETURNING、回當站，占住自然消失（[D-10]）。
- A 斷電、停用或結構不完整時，只有這一步會鎖 HOME 門；出發與一般門都不受影響（[M7-N14a]、[Sum]）。

### 3.4 選定之後

- 選 HOME：該列在同一筆 checked 寫入中變成 M7 列（RecordVersion 2，移除 Explore，[D-2]）。之後完全沿 M7（M7§8–§10、v1.6 A–D）：返還當站 → HOME 準備 → 當站的膜 → A 原艙同座標 → title「已回到原本世界。」。
- 選一般門：返還當站，之後依第 5 節。
- 兩種選擇互斥。checked 選擇完成後就不能改選，也不重抽（M4§14、M5§2 :48）。

## 4. 候選規則：以當站為準

- 凍結的 context 固定為：
  - `quantumchamber:m6_profiles_v1`、`PolicyVersion=3`、`CandidateSchemaVersion=2`、權重 5／20／75、`MaxCandidateEntries=4096`、`FamilyCapabilityVersion=0`（`M6CandidatePolicySelector`；M6:60、M6:195）；
  - `SourceFamilyRef` 必須是 `CATALOG(UniverseId=當站的 UniverseId, Role=OVERWORLD)`（[M7-N15]、[Q2]）；
  - `DiscoveryWatermark` 取出發時的值；`EntropyFingerprint` 是 save 的 entropy 指紋（M4§4、§5）。
  - 依 M4§5 與 `CandidateResolver`：bucket 0..4 是 SOURCE，5..24 是 EXISTING（pool 為空時改 NEW），25..99 是 NEW。
- **SOURCE**＝留在當站（5.2；[M7-N15]）。
- **EXISTING** 的 pool＝discovery 中 gameplayEligible、ordinal 不超過凍結 watermark、而且不是當站 UniverseId 的宇宙（`UniverseDiscoveryState.eligibleSnapshot`；M4§5 :118-122）。
  - 範圍是整個存檔已發現的宇宙，含別座艙發現的（[Q10]）。
  - A 是 canonical 主世界，從不在 discovery 裡，自然被排除（推論：discovery 只在 NEW 物化成功後追加，`DestinationResolver.resolveNew:184-187`）。
  - 前一站可以入選（[Q2]）。塌縮時依 M5§8.1 重驗。
- **NEW** 的來源 snapshot 取當站 catalog 的生成權威（M6:64、M6:197；`CandidateLedgerService.sourceSnapshot`）：
  - schema2（NEW_M6）當站：用它的 `RootWorldSeed` 與 `TargetSettingsSnapshot`。
  - schema1（M5 時期）當站：沿現行程式，以 canonical 的 lease 偵測 preset、取 canonical 的 seed（推論：legacy U 與存檔同 seed，`SHARED_SAVE_SEED_V1`）。偵測不到就是未知 preset。
  - profile 沿 M6：same-seed 複製當站的 seed 與 snapshot；toggle 翻轉當站的 normal／amplified，保留 GenerateStructures；random 換 seed、改 normal，保留當站的 GenerateStructures。
- **M8 列的候選無法產生或無法寫入時，不讓 session 失敗**（controller 決定，[D-20]）：
  - 範圍：NEW 來源取不到（未知 preset、來源 catalog 尚未 checked 的 WAIT、`registry.resolve` 失敗）、候選追加的 checked 寫入沒有成立（7.4），以及超過 4096 筆的容量上限（[D-27]）。
  - 處理：該批中無法產生或寫入的 key 不寫 ledger、不發佈；同 (SID, 原因) 的 WARN 只記一則。
  - **退避只套在失敗的 key**（技術席窄審 M-4）：
    - 失敗的 key 依 per-SID 退避（`CollapseBackoff`，200→12000 ticks）重試；
    - 新頁產生的 key 照常逐批評估，不受退避阻擋，所以 SOURCE、EXISTING 的新門照常發佈；
    - 為了不每批都重取 lease，可以快取「本 session 的 NEW 來源在退避期滿前已知失敗」：退避期間的 NEW key 直接延後，不重取來源；期滿後再試一次；
    - 延後的 key 之後發佈時，由同一個 DoorKey 以 HMAC 重新衍生，內容相同，不構成重抽（`CandidateDerivation`）。
  - 同一批中可以產生的 key 照常提交；HOME 門與其他已發佈的候選照常可選。
  - 未發佈的門點了沒有反應，與 M4 走廊的未發佈門相同（`CandidateDoorInteraction` 回 FAIL，不提示）。
  - 持續性失敗（例如未知 preset）會讓該站永遠沒有 NEW 類的門；最壞情況見第 14 節。
- **A 出發的未知 preset 阻擋（M6:180）不變**。M8 列不呼叫 `onUnknownSourcePreset`，也不新增當站的阻擋欄位：session 不會因此失敗，也就沒有反覆出發又被彈回的情況（v1.1 刪除 v1.0 的 `UnknownPresetRequiresLow`，[D-11]）。
- 這些候選在當站出發的那一趟凍結；之後 `/reload` 或 datapack 變動不改既有 session（M4§5、M6:195）。

## 5. 一般門旅程

### 5.1 階段

以下的「當站門」指當站投影艙的 25 格門；「當站閘門」見下表 PREPARE 列。

| 階段 | 行為 | 沿用 |
| --- | --- | --- |
| 選定後 | checked MEASURED＋一般門選擇。全員依保留式流程返還當站，記 Returned，清走廊；全員 Returned、lease 清空時是 DORMANT，仍持鎖。 | M7§8 的返還（Entry）、M4§11 |
| 提交塌縮 | 選門後的第一個 tick（live），或 DORMANT 的邊緣觸發（原參與者由當站艙外進入艙內、當站物理訊號 OK、退避期外）時，checked MEASURED→COLLAPSING，寫入 Destination：SOURCE，或 `Universe(id)`，id 是 EXISTING 的 UniverseId 或 NEW 的推導值。DORMANT 觸發成立之後核對當站權威：只是技術等待時不提交、不消耗這次觸發；VALID 與持續失效都照樣提交，持續失效由之後的 PREPARE 或 5.2 封存（MEASURED 不能直接進 SEALED；沿 M7 `dormantEntry`，HomePassage:288-298）。 | M5§7.1、§7.2、§11.1；M7 HomePassage:256-298 |
| RESOLVE | 只對 UNIVERSE：EXISTING 重驗；NEW 依序 allocation、catalog、物化、discovery 追加（firstObserver＝選門者）。不需要供電。 | M5§8 |
| WAITING | 全員 Returned、沒有 lease、目的地已確定（SOURCE 不需要），但當站閘門不成立：等待；之後依 DORMANT 的邊緣觸發再評估。當站還沒載入時，這次觸發不消耗。 | M5§7.3 :445、:451 |
| PREPARE | 當站閘門＝當站的物理訊號 OK：已載入、結構合法、即時供電（M7 `entrySignal`，HomePassage:1420-1433）。第一次進入另加「有原參與者在當站艙內」（只是進入條件，M5§7.3 :449、:457；M7 `EntryWatch.gate`，HomePassage:358-364）。投影艙沒有 enabled 開關，所以沒有這一項。**當站權威不在閘門內**，在閘門之後核對（下面「當站權威」列，[D-32]）。SOURCE 走 5.2。UNIVERSE 每個 tick 依序：膜規則 → 當站權威 → 目的世界預載 → projection ledger（實體交叉檢查、衝突、PENDING）→ 寫投影（FIRST_WRITE 或 REPAIR）→ 原生 checkpoint → COMPLETE；權威 VALID 時才提交 PASSAGE_READY。 | M5§7.3、§9；M7 v1.6 B；M7 HomePassage:357-392 |
| PREPARE 中閘門失效 | 物理訊號不再 OK（斷電、結構失效）：釋放目的世界票 → 當站門改一般開門 → 退回 WAITING；已完成的 RESOLVE 與投影保留。權威失效不走這一列，見下一列。 | M5§7.3 :458-463；M7 HomePassage:366-369 |
| 當站權威（閘門之後；PREPARE、PASSAGE_READY，[D-32]） | 每個 tick 以 `inspectEntry`（經 `entryCheck`）核對，沿 M7 的分層：<br>- VALID：照常推進（PREPARE 時推進目的端、提交 PASSAGE_READY；READY 時跨越）。<br>- 技術等待（UNKNOWN，或投影 ledger、catalog 有未確認的寫入）：本 tick 不推進目的端、不提交、不跨越、不封存，之後再判斷。<br>- 持續失效：依 5.6 在 guard 內 roll-forward 進 SEALED（PREPARE 時 COLLAPSING→SEALED，READY 時 PASSAGE_READY→SEALED）。`ENTRY_AUTHORITY_INVALID`、`AUTHORITY_CORRUPT` 為永久；其他來源的 `AUTHORITY_UNREADABLE` 為重啟限定。 | M7 HomePassage:380-392、:613-622、`sealReason` :856-863 |
| PASSAGE_READY | checked 寫入 opened／expires（＋1200 ticks）；當站門改 passable 膜，當站比較器 15。當站權威依上一列。 | M5§10.2；M7 HomePassage:613-622 |
| 跨越 | 參與者越過當站門板中線 → `UniverseTransferService.moveToUniverse` 傳到目的宇宙同 XYZ、yaw、pitch、速度 → checked 加入 Crossed → 立即存 playerdata → title「你已進入新的宇宙。」或「你已進入另一個宇宙。」。 | M5§10.3、§10.4、§20.8–§20.11 |
| 結束（UNIVERSE） | 全員跨越、到期、參與者關門、當站斷電或結構失效（物理訊號 LOW／INVALID）、開服收尾 → checked CLOSE → 改當站門 → 原生 checkpoint → 單 SID 收據 → checked 移除（5.5）。 | M7§5.3、M5§10.6 |

### 5.2 SOURCE（留在當站）

- **判斷者**：`HomePassage`。
- **第一次收尾的時機**：COLLAPSING（Destination＝SOURCE）、全員 Returned、lease 空，而且當站閘門成立（物理訊號 OK，加上第一次進入的「原參與者在艙內」；比照 M5「進入 PREPARE 時」）。閘門不成立時是 WAITING，不收尾。
- **準備階段**（技術席第四次窄審 M-1；比照 UNIVERSE 的 PREPARE，M7 `collapsing` 的 `Stage.PREPARE`，HomePassage:357-369）：
  - 閘門成立之後，進入 SOURCE 的準備階段。「原參與者在艙內」只是進入條件，之後有人離艙不影響。
  - 當站權威的技術等待與退避期間，都不離開這個階段，也不必有人重新進艙。
  - 只有物理訊號不再 OK（斷電、結構失效、未載入）才回 WAITING，之後依 DORMANT 的邊緣觸發再評估。
  - 一旦嘗試過改門，就改用下面的重做條件（D-31），之後斷電也不回 WAITING。
- **當站權威**（技術席第三次窄審 I-1，[D-32]）：閘門成立之後（重做時是重做條件成立之後），每次收尾開始前依 5.1「當站權威」列核對：
  - VALID：做下面的收尾步驟。
  - 技術等待：不做任何一步、不記退避，之後再判斷。
  - 持續失效：依下面「SOURCE 的封存」進入 SEALED，不做收尾步驟。
- **退避**（技術席第二次窄審 I-1，[D-31]）：比照 `HomeClosure.converge`（HomeClosure:379-383 開頭檢查、:414-433 各失敗點、:451-458 `backoff`／`backOff`），per-SID 使用 `CollapseBackoff`（200→12000 ticks）。
  - 每次收尾開頭先檢查 `backoff.ready`；退避期間不做任何一步。
  - `ChunkSaveCheckpoint.ready` 尚未就緒只是等待，不記退避。
  - 改門失敗、任一步丟出例外、同 tick 再確認不符、移除回 REJECTED／RESTORED／QUARANTINED，都各記一次退避，並記 WARN（同 SID、同原因只記一則）。
  - 同 tick 再確認不符也記退避，比 `HomeClosure` 嚴（HomeClosure:422 直接 return、下一個 tick 重做）：SOURCE 每次重做都含一次全伺服器存檔，不退避就可能每 tick 存一次（controller 決定「每個失敗點都記退避」）。
  - 列移除讀回之後，清掉該 SID 的退避與 WARN 去重狀態（比照 HomeClosure:437）。
  - 理由：`ChunkSaveCheckpoint.save` 每次都做一次全伺服器存檔，重試與退避由呼叫端負責（ChunkSaveCheckpoint:21）。移除一直不成立時（例如 7.4 情況二 (b) 停寫、每次寫出都在寫出前失敗、隔離持續），不退避就會每個 tick 存一次全伺服器。（收據核對不會擋下 SOURCE 移除，見 V09。）
- **收尾**：在該 SID 的 guard 內依序：
  1. 當站門改一般開門；
  2. 當站的 `PassageTransferPolicy.homeChunks(frame)` 以 `ChunkSaveCheckpoint.ready`／`save` 做原生 checkpoint（比照 `HomeClosure:407-419` 的範圍，不用 `MeasuredWorldSaveCheckpoint`：它在 lease 為空時會丟出，:59-62）；
  3. 同一 tick 再確認門仍是一般開門、列與 expected exact 相同，才建立一次性的 SOURCE 移除 proof，交給新的 SOURCE 專用 finish 入口 checked 移除列；
  4. 列移除讀回之後，送 actionbar「量子態塌縮。」（`m5.collapsed`）（[D-5]）。
- **SOURCE 專用 finish 入口**：既有的 `finishHomeReturn` 只收 `!selected()`（7.1），`terminateHome` 對非 CLOSE 列要求 RETURNING（SessionRecoveryState:853-854），兩者都不能直接用。新入口的條件：
  - 列是 M8 列、Explore 已選 SOURCE、Destination＝SOURCE、COLLAPSING；
  - 全員 Returned、lease 空、CloseIntent＝NONE；
  - current＝flushed＝expected、沒有 pending、沒有 roll-forward、未隔離；
  - proof 是同一 tick、同一列、只能用一次（比照 `HomeReturnProof`，CPM:69-80）。
  - 失敗時沿 `terminateHome` 的 RESTORED、QUARANTINED 處置，記一次退避，**依退避**以新的 proof 重試。
- **次序是刻意的**：先改門與 checkpoint 再移除，比照 M7§5.3 :172 在解鎖之前完成改門與原生 checkpoint 的交接。內容與 M5§7.4（終局、門改一般開門、訊息）一致，次序不同（M5 是先終局再改門）（controller 決定）。
- **重做**（controller 決定）：
  - 適用：開服或重啟之後，以及**本 instance 對這一列執行過收尾第一步（改門）之後的每一次重試**。開始嘗試改門就算執行過，不論成敗：改門是冪等的，SOURCE 也不會開通道。「執行過」以記憶體中的 per-SID 狀態記錄（與退避放在一起），不持久；重啟之後本來就用重做條件。
  - 條件：COLLAPSING（Destination＝SOURCE）、全員 Returned、lease 空，而且當站已載入、結構合法（物理訊號，不含供電），並在退避期外。權威不在重做條件內，依上面「當站權威」核對：技術等待就等，持續失效就封存（[D-32]）。
  - **不要求原參與者在艙內，也不要求即時供電**。門已開、checkpoint 已做之後，SOURCE 不會再開通道；保留這兩個條件只會延長 BUSY，例如玩家走出艙外，或以為旅程已結束而拆掉紅石時，整座艙（含 A）會一直 BUSY（技術席第二次窄審 I-1）。
  - 做法：冪等重做上面的收尾。門已是一般開門就不再改；checkpoint 重做；再移除。
  - 只有本 instance 第一次收尾時，才用上面「第一次收尾的時機」（含供電與原參與者在艙內，比照 M5 進入 PREPARE）。
- **SOURCE 的封存**（controller 決定，[D-32]）：
  - 原因只限當站權威的三種：`ENTRY_AUTHORITY_INVALID`、`AUTHORITY_CORRUPT`（永久），其他來源的 `AUTHORITY_UNREADABLE`（重啟限定）。SOURCE 沒有目的端，所以不會出現 5.6 的其他原因。
  - 寫入：在該 SID 的 guard 內 roll-forward COLLAPSING→SEALED，原因寫在 `Explore.SealedReason`（`ExploreSeal`）。寫入被拒時，比照 M7 `seal`／`retrySeal`（HomePassage:875-915），依 per-SID 退避只重試這筆寫入，保留當初判定的原因。
  - 進入 SEALED 之後依 5.6：當站門改為關閉（門口有 entity 時一般開門），參與者收到 `m5.sealed`；永久原因記一則帶解除路徑的管理員 ERROR。永久原因不重試、不結束，依 M7 v1.6 D 解除 A 的佔地（`permanentlySealedOnly` 擴及這些原因，[D-14]）。
  - live runtime 與當站來源票，沿 M7 由 SSM 在列進入 SEALED 之後釋放（推論：SSM:869、:1244 只看 State，不分版本）。
  - **AUTHORITY_UNREADABLE 的重試**：每個 server instance 一次；本 instance 自己封存的不重試（比照 M7 `unreadableRetryAllowed`，HomePassage:1007-1009）。開服之後，當站已載入、結構合法、在退避期外時評估。不要求原參與者進艙，也不要求供電，理由同重做（起草讀法，controller 已採用，見第 16 節）。權威分流比照 `dormantEntry`，不要求權威 VALID（[D-33]）：
    - 只是技術等待：不提交、不消耗這次；
    - VALID 或持續失效：都 checked SEALED→COLLAPSING（只清 SealedReason），提交 checked 成立時才算用掉本 instance 的這次（被拒時只記退避，下一次再試；比照 M7 HomePassage:1052-1055、:1059），之後依上面的重做收尾。持續失效由上面的「當站權威」核對改封為永久原因，可走 M7 v1.6 D 解除；若仍是其他來源的 `AUTHORITY_UNREADABLE`，就再封存為重啟限定。
    - 回到 COLLAPSING 之後，登記當站來源票的 owner（給 plan 的提醒，同 5.6）。
- **不經 CloseIntent、不發收據、不上 latch**：與 M7 v1.6 A :436「不上鎖：……SOURCE fast path」一致。已選定的列不經 CloseIntent 就移除，是 M7§6 :186 與 §5.3 :172 之外的第三條釋放路徑（第 15 節）。
- 不配置宇宙、不寫 discovery、不寫 projection、不出現比較器 15（M5§7.4）。

### 5.3 UNIVERSE（EXISTING、NEW）

- 目的端的 RESOLVE、預載、projection ledger、ProjectionWriter、不變量再驗與 COMPLETE，全部沿 M5 既有規則；ledger key 是 `(ChamberUuid, 目的 UniverseId)`。
- 目的投影的位置與朝向就是原艙 A 的 frame（推論：M7 列已驗證 Root 與 Entry 同 frame，`HomeSessionRecord:80-81`；M8 列沿用同一條驗證）。
- 目的地已有本艙投影時：
  - 已有同艙 COMPLETE：PENDING 寫入回 ALREADY_COMPLETE，走 REPAIR，只寫與目標不同的外殼、Controller 與門，不碰艙內（M5§9.2、`ProjectionWriter`）。這適用於 EXISTING 回到前一站或以前去過的站。
  - 已有同艙 PENDING：照第一次寫入（FIRST_WRITE，清空艙內 5×5×5）。
- 衝突：沒有本艙 entry，目的地卻已有 Controller；或目的 volume 與另一座艙的 COMPLETE 相交 → SEALED(`PROJECTION_CONFLICT`)，永久（M5§6.5、§9.2）。
- 別座艙發現、本艙沒有投影的宇宙：FIRST_WRITE 新投影，清空該處艙內容器（M5 已知行為；[Q10] 選項說明）。
- 目的端不讀、不寫 A；跨越前不重驗 A。

### 5.4 當站的門、膜與 latch

- 門的擁有期間與攔截沿 M7 v1.6 B，「HOME 準備」換成本節的 PREPARE。擁有期間：
  - 第 1 款：COLLAPSING、全員 Returned、lease 空、當站閘門成立的 PREPARE（含目的預載），而且 Destination＝UNIVERSE。
  - 第 2 款：PASSAGE_READY，而且 now < expires。
- 期間內：
  - 參與者開關當站門 → PARTICIPANT_CLOSED（Phase PREPARE 或 PASSAGE，DoorGoal `CLOSE_IF_CLEAR_ELSE_OPEN`）；
  - 非參與者 → 拒絕、門不變，提示「這座艙已有旅程進行中」（`m7.chamber_busy`）；
  - roll-forward 未確認 → 拒絕、門不變。
- 期間外照一般門（含 WAITING、DORMANT、SEALED、返還與清理中）。
- 膜規則：門口有 entity，或艙內有非參與者玩家時，改一般開門；每 tick 重新判斷（M5§7.3、M7 v1.6 B）。不採用 M5 原艙「艙內非參與者開門讓他離開」的分支（[D-15]）。
- latch：M7 v1.6 A 事件 4（改當站門之前上鎖）擴及本節所有 UNIVERSE 列的 CLOSE。SOURCE 不上鎖（5.2）。

### 5.5 結束條件與終局（UNIVERSE）

- CLOSE 的原因、證據與門目標沿 M7§9.2 的驗證表。一般門列只接受 M7 `CloseReason` 的下列既有值，**不新增 enum 值**：
  - `ALL_CROSSED`、`EXPIRED`；
  - `PARTICIPANT_CLOSED`（Phase PREPARE 或 PASSAGE）；
  - `ENTRY_STOPPED`：Signal 只會出現 `LOW` 或 `INVALID`（M7 v1.4 勘誤：投影端不產生 DISABLED），對應 M5§10.6 (d) 的來源訊號；
  - `RESTART_CLOSED`：開服當下已是 READY，或曾 READY 的 AUTHORITY_UNREADABLE 已恢復；對應 M5§12 的 PASSAGE_ENDED。
- `ROOT_*` 的結案原因與 `StopReason` 一律不適用於一般門列（[Q7]：一般門旅程不受 A 影響）。
- 收尾次序沿 M7§5.3：checked CLOSE → 依 DoorGoal 改當站門 → 當站相關 chunks 原生 checkpoint → 發佈或 exact 驗單 SID 收據 → 同 tick 再確認門 → checked 移除 → 釋放票。當站未載入時，依 M7 v1.6 C 取當站收尾票（≤4 refs、200 ticks、退避）。
- 結案 owner 是 `HomeClosure`（T4 檔，第 12 節），入口以 `selected()` 判斷（7.2）。
- 提示：
  - 沒跨越的參與者在結案時收到「量子通道已關閉。」（`m5.passage_closed`）；已跨越的人不再收到（M5§20.9）。
  - 傳送失敗收到「傳送失敗，你仍在投影艙。」（`m7.transfer_failed`，[D-30]）。

### 5.6 SEALED

- 一般門列的封存原因存在 `Explore.SealedReason`，型別是 M8 專用的 `ExploreSeal`（[D-23]）；M7 的 `Seal` enum 與 `Home.SealedReason` 不變。

  | 類別 | 原因 | 處理 |
  | --- | --- | --- |
  | 可重試 | `ALLOCATION_IO_FAILED`、`PROJECTION_FAILED` | 邊緣觸發＋退避，checked SEALED→COLLAPSING，只清 SealedReason |
  | 重啟後每 instance 一次 | `MATERIALIZE_FAILED`、`AUTHORITY_UNREADABLE` | 同上；曾 READY 的 AUTHORITY_UNREADABLE 不重開，恢復後以 RESTART_CLOSED 收尾（M7§9.2） |
  | 永久 | `EXISTING_INELIGIBLE`、`AUTHORITY_CORRUPT`、`PROJECTION_CONFLICT`、`ENTRY_AUTHORITY_INVALID`、`TRANSFER_RECOVERY_REQUIRED` | 不自動重試，每 instance 一則管理員 ERROR |

- SOURCE 列也可以封存，原因只限當站權威的三種（`ENTRY_AUTHORITY_INVALID`、`AUTHORITY_CORRUPT`、`AUTHORITY_UNREADABLE`），重試規則見 5.2（[D-32]）。
- 當站權威造成的封存（UNIVERSE 與 SOURCE）由 5.1「當站權威」列與 5.2 判定，不在閘門內判定（[D-32]）。
- 進入 SEALED：roll-forward 寫入 → 釋放目的世界票（若有；比照 M7 進入 SEALED 時釋放 A 準備票，HomePassage `sealedDoor` :1287-1300）→ 當站門依 M5§11.2 改為關閉（門口有 entity 時改一般開門）→ 參與者收到「量子通道無法開啟，已封存。」（`m5.sealed`）。
- UNIVERSE 一般門列的重啟限定重試（`MATERIALIZE_FAILED`、`AUTHORITY_UNREADABLE`）：
  - 觸發沿 M7 `unreadableRetry`（HomePassage:1018-1060）：每個 server instance 一次、本 instance 自己封存的不重試、曾 READY 的不重開；原參與者由艙外進艙的邊緣觸發、物理訊號 OK、退避期外。
  - 觸發成立之後的權威分流改比照 `dormantEntry`（HomePassage:296-298），**不要求權威 VALID**（技術席第四次窄審 I-1，[D-33]）：
    - 只是技術等待：不提交、不消耗這次觸發；
    - VALID 或持續失效：都 checked SEALED→COLLAPSING（只清 SealedReason），提交 checked 成立時才算用掉本 instance 的這次（被拒時只記退避，下一次邊緣再試；比照 M7 HomePassage:1052-1055、:1059）。持續失效由之後的 PREPARE 依 5.1「當站權威」列改封為永久原因（`ENTRY_AUTHORITY_INVALID`、`AUTHORITY_CORRUPT`），可走 M7 v1.6 D 解除；若仍是其他來源的 `AUTHORITY_UNREADABLE`，就再封存為重啟限定。
  - 回到 COLLAPSING 之後，比照 M7 重試成功後的處理（HomePassage:1016 的說明、:1065-1066），登記當站來源票的 owner（`adoptHomeSource`），PREPARE 的閘門第一次以位準評估。**給 plan 的提醒**：UNIVERSE 與 SOURCE（5.2）兩支都要做。
  - 這與 M7 `unreadableRetry` 的 :1039-1045（非 VALID 就維持封存）不同，只適用 M8 一般門列；M7 列不變（第 14、15 節）。
- 永久封存仍佔住整座艙。最小解除路徑沿 M7 v1.6 D（以 A 停用＋實際 LOW 解除 A 的佔地）；`permanentlySealedOnly` 的永久集合擴及上表永久原因（[D-14]）。投影端仍是 COLLAPSE（比較器 11），不能再從那座投影出發（M7 v1.6 E 原樣）。

## 6. 任一站 HOME、同艙一次一趟、A 的狀態與 Dead Chamber

- **任一站 HOME**：C、D…的 HOME 門與 M7 B 的完全相同（[Q3]、[M7-N14] 細節 c）。前提是該站的 `(ChamberUuid, 該站 UniverseId)` 為 COMPLETE、索引的位置唯一、catalog 是 EAGER_ENABLED、lifecycle active，而且通過結構驗證（`HomeEndpointAuthority.inspectEntry`）。推論：從 C 出發的列，Entry＝C、Root＝A；M7 的 HOME 管線本來就只用 Entry 與 Root。
- **候選失敗不擋 HOME**：[D-20] 之後，即使當站的 NEW 來源持續失敗，HOME 門照常可選（[M7-N14] 細節 c「任何宇宙裡、由這座艙產生的投影艙都能回家」）。
- **同艙一次一趟**：M8 列、M7 列與舊候選列共用 `SuperpositionSessionManager.sessions`（以 Chamber UUID 為 key）與 `journalBusy`，判斷用 `globalChamberBusy`（[M7-N8]、M7§6）。
  - 一般門旅程期間，A 與其他投影都顯示 BUSY（比較器 11）；A 的出發被拒；其他投影關門時提示 `m7.chamber_busy`。
  - A 受 M7 [R3] 保護：`HomeRootFence.homeBusy` 對任何 `HomeSessionRecord`（含 M8 列）都成立（推論，不必修改）。
- **A 斷電、停用或結構不完整**：只鎖 HOME 門（3.3），出發與一般門照常。
- **Dead Chamber（A 被拆除）** [Q7]：
  - **新的出發**：任何投影都拒絕（2.1 第 4 步）。比較器 0。全員資格成立時，關門送 `m8.dead_chamber`。分流規則（[D-26]）：
    - 只有 chamber registry 健康、而且這個 Chamber UUID 的紀錄不存在或為 destroyed 時，算 Dead Chamber；
    - registry 不健康、讀取丟出、身分不符，或投影本身未核實時，送 `m7.entry_unverified`。
  - **已選一般門的列**：照常走完，目的地不是 A。旅程中的當站權威用 `inspectEntry`，它不看 A 的 registry（推論：`SSM.entryAuthority:880-891`、`HomePassage:1446`）。
  - **已選 HOME 的列（M7 列）**：照 M7 停止回程（`ROOT_DESTROYED`），A 修復也不復活。
  - **走廊中尚未選門的列**：照常。點 HOME 門會鎖住，並提示「原艙已拆除或身分不符，無法回程。」；一般門可選，選了照常走完（[D-8]）。
  - **旅程結束後**：抵達站的新投影與原本各站都是 Dead Chamber，不能再出發。
  - 不新增「旅程中監看 A」的機制。
- **死亡**：沿 M7 2026-11-26「維持現行行為（建議）」（M7 note :1015、:1243）與 M6 宇宙內重生。
  - 走廊中死亡：掉落物隨返還送回當站艙內，重生先到 canonical 主世界 spawn，再送回 exact 當站。
  - 當站或目的宇宙內死亡：依 M6 的宇宙內重生。
  - 推論：M8 列的返還引擎沿 M7 的 `recoverHome`，以 Entry 為目標。

## 7. 資料契約 [D]

### 7.1 Java 表示（[D-22]）

- `HomeSessionRecord` 加上第 9 個 component：`Optional<Explore> explore`。
  - 保留 8 參數建構子，語意固定是「沒有 Explore」，也就是 M7 列。
  - M7 的建構點、HomeRootFence 與全部 M7 testmod 都繼續用 8 參數建構子，產生的是 M7 列。
- 新增會保留 `explore` 的複製方法，例如 `withState`、`withLeases`、`withProgress`、`withHome`、`withClose`。凡是「同一列換欄位」，一律改用這些方法。
- 兩個謂詞：
  - `homeSelected()`：`Home.Selection` 是 HOME。`Home.Selection` 只代表 HOME。
  - `selected()`：`homeSelected()`，或 Explore 的 CandidateSelection 是 SELECTED。
- 驗證式「保留收據的狀態 ⇔ 已選定」改成「保留收據的狀態 ⇔ `selected()`」。另外：
  - `homeSelected()` ⇒ `explore.isEmpty()`；
  - Explore 已選定 ⇒ `Home.Selection` 為 UNSELECTED。
- 下列 15 個從既有列複製新列的地方，逐處處置如下：

| 位置 | 用途 | 處置 |
| --- | --- | --- |
| `collapse/HomePassage.java:1405`（`withHome`） | 推進 COLLAPSING、READY、SEALED（:310、:526、:739、:809、:880、:1048） | 改用保留 Explore 的 `withHome` |
| `collapse/HomeRootFence.java:211`（`withStop`，T4） | 原艙停止 latch | **不改**：`latchable`（:236-239）只收 `homeSelected()` 的列，那些列已經沒有 Explore |
| `corridor/CorridorPageManager.java:1153` | failHome 轉 RETURNING | 改用 `withState` |
| `corridor/CorridorPageManager.java:1215` | 換頁的租約聯集 | 改用 `withLeases` |
| `corridor/CorridorPageManager.java:1381` | 退休舊租約 | 改用 `withLeases` |
| `corridor/CorridorPageManager.java:1545` | 已選定的清 lease | 改用 `withLeases` |
| `persistence/HomeJournalBudget.java:55`（`compact`） | 預算的代理列 | 依版本建代理列（7.6） |
| `persistence/HomeJournalBudget.java:114`（峰值形狀） | 預算形狀 | 依版本列舉（7.6） |
| `persistence/HomeSessionRecord.java:191`（`withClose`） | CLOSE | 保留 Explore |
| `persistence/SessionRecoveryManager.java:602` | 斷線或重啟轉 RETURNING | 改用 `withState` |
| `persistence/SessionRecoveryManager.java:615` | 返還進度 | 改用 `withProgress` |
| `persistence/SessionRecoveryState.java:445`（`convergeQuarantined`） | 隔離收斂 | 保留 Explore（M8 列收斂後仍是 RecordVersion 3） |
| `superposition/SuperpositionSessionManager.java:951` | ARMING→SUPERPOSITION | 改用 `withState` |
| `superposition/SuperpositionSessionManager.java:1005` | 未選定轉 RETURNING | 改用 `withState` |
| `superposition/SuperpositionSessionManager.java:1154` | HOME 選定 | 刻意產生沒有 Explore 的列（HOME 選擇邊，7.3），可沿用 8 參數建構，但要由 edge 驗證允許 |

  另有兩處建立新列：`SSM:677`（M8 出發改建 RecordVersion 3）與 `HomeJournalCodec.java:52`（decode 依版本）。

- 判斷「選定」的地方逐處改用以下謂詞（未選定＝`!selected()`）：

  | 謂詞 | 位置 |
  | --- | --- |
  | `selected()` | `HomeClosure:164`（T4）；`HomePassage:216`（之後依 `homeSelected()` 分 HOME 與一般門兩支）、`:1217`；`CPM:1184`、`:1507`、`:1518`、`:1529`、`:1584`；`MeasuredWorldSaveCheckpoint:56`；`SessionRecoveryManager:557`；`SSM:758`、`:1003`、`:1018`、`:1315`、`:1337` |
  | `!selected()` | `CPM:868`、`:1002`、`:1082`、`:1150`、`:1178`、`:1347`、`:1497`；`CorridorRepositionService:73`；`SessionRecoveryManager:568`、`:598`；`SessionRecoveryState:833`；`SSM:332`、`:828`、`:1102`、`:1185` |
  | `homeSelected()` | `HomeRootFence:238`（T4，程式不變） |
  | 依版本 | `HomeJournalBudget:71`（7.6） |
  | 選定時間（新增存取方法 `selectedAtGameTime()`：HOME 取 `Home.Selection`，一般門取 Explore SELECTED 的 `SelectedAtGameTime`） | `HomePassage:309`（`commit()` 的提交時間下限）、`HomeSessionRecord:110`（`validateClose` 的結案時序）。這兩處原本是 `((Selected) h.selection())` 轉型，一般門列會丟 ClassCastException（技術席窄審 M-1） |
  | 不變（只碰 HOME 列） | `HomeRootFence:183`（`latchable` 之後才轉型）、`HomeJournalCodec:80`（只編碼 `Home.Selection`） |

  `HomeSessionRecord` 自己的 `:78`、`:79`、`:84`、`:107` 依 7.3 改寫；`HomeJournalCodec:79` 只編碼 `Home.Selection`，不變。

- **封存原因讀取點**（技術席窄審 I-1，[D-23]）：一般門列的封存原因在 `Explore.SealedReason`，`Home.SealedReason` 為空。程式普遍假設 SEALED 時 `Home.SealedReason` 一定存在，所以要統一經 `HomeSessionRecord` 的存取方法讀取：
  - `sealCause()`：M7 列與 HOME 列讀 `Home.SealedReason`（M7 `Seal`）；一般門列讀 `Explore.SealedReason`（`ExploreSeal`）。結果是兩者的聯集型別，非 SEALED 時為空。
  - `sealIsUnreadable()`、`sealIsTransferRecovery()`：兩種型別的 AUTHORITY_UNREADABLE、TRANSFER_RECOVERY_REQUIRED。
  - `sealIsPermanent()`：M7 列為 `ENTRY_AUTHORITY_INVALID`、`AUTHORITY_CORRUPT`、`TRANSFER_RECOVERY_REQUIRED`；一般門列為 5.6 的永久原因。
  - `sealBlocksClose()`：SEALED 而且不是 AUTHORITY_UNREADABLE。HomeClosure 不替這些列 mint 結案；一般門列的可重試封存由 HomePassage 重試。

  逐處處置：

  | 位置 | 原本 | 處置 |
  | --- | --- | --- |
  | `HomeJournalBudget:67`（`peaks` 開頭） | `sealedReason().orElseThrow()` | **移到版本分派之後**：M7 列照原本；一般門列用 `sealIsUnreadable()`。沒移的話，任一一般門列 SEALED 後，每次 `requireReserved` 都丟 NoSuchElementException，全服 journal 寫不出（M7 回歸）。 |
  | `HomeJournalBudget:101-108`（封存形狀） | 列舉 `Seal` | 依版本列舉（7.6） |
  | `HomeSessionRecord:93` | SEALED ⇔ `Home.SealedReason` 存在 | 改成 SEALED ⇔ `sealCause()` 存在；另驗一般門列的 `Home.SealedReason` 為空 |
  | `HomeSessionRecord:96` | TRR ⇔ RecoveryRequired | 改用 `sealIsTransferRecovery()` |
  | `HomeSessionRecord:99`、`:108` | `orElseThrow()==AUTHORITY_UNREADABLE` | 改用 `sealIsUnreadable()` |
  | `HomeSessionRecord:148`、`:151`、`:181`（edge） | 同上 | 改用 `sealIsUnreadable()`。在 `commitHomeEdge` 的 if 條件裡（SessionRecoveryState:797）不得丟例外；不符時回 false，也就是 REJECTED |
  | `HomePassage:1258-1262`（`sealed()`）、`:1299`（log） | `orElseThrow()`、依 `Seal` 分支 | 改用 `sealCause()`；一般門列另依 5.6 分派可重試、重啟限定與永久 |
  | `HomePassage:809-814`（TRR 寫入）、`:858-860`（權威→原因）、`:880`（封存寫入）、`:931-937`、`:992`（寫入簿記） | 寫入與比較 `Seal` | 依版本：M7 列寫 `Home.SealedReason`；一般門列以保留 Explore 的 with 方法寫 `Explore.SealedReason`；比較改用存取方法 |
  | `HomePassage:311`、`:527`、`:740` | 複製 `h.sealedReason()` | 改用保留 Explore 的 `withHome`（7.1 第一張表） |
  | `HomeClosure:137`（開服 RESTART_CLOSED 的候選集合） | `Home.SealedReason`＝AUTHORITY_UNREADABLE | 改用 `sealIsUnreadable()`（T4，第 12 節） |
  | `HomeClosure:203`（`permanent()`） | `Home.SealedReason`≠AUTHORITY_UNREADABLE | 改用 `sealBlocksClose()`（T4）。沒改的話，一般門列一律被判成永久，曾 READY 後因 AUTHORITY_UNREADABLE 封存的列永遠不會 RESTART_CLOSED |
  | `HomeClosure:504`（`restartVerifies`） | 同 :137 | 改用 `sealIsUnreadable()`（T4） |
  | `SSM:421-426`（`PERMANENT_HOME_SEALS`、`permanentSeal`） | M7 `Seal` 集合 | 改用 `sealIsPermanent()`（[D-14]） |
  | `SSM:1250`（log） | `Home.SealedReason` 名稱 | 改用 `sealCause()` |
  | `HomePassage` 中型別為 `Seal` 的參數與簽章：`sealReason(EntryCheck)` :856、`seal` :875、`sealCommitted` :929、`sealedLog` :953、`remindAtStartup` :1266、`PendingSeal` :1504 | 型別固定為 M7 `Seal` | 改成 `sealCause()` 的聯集型別（M7 `Seal` 或 `ExploreSeal`），或依列的版本分成兩支；一般門列不得把 `ExploreSeal` 轉成 M7 `Seal`（技術席第二次窄審 M-2；編譯期就會發現） |
  | 不變 | — | `HomeRootFence:213`、`:239`（只碰 `homeSelected()` 的列）、`SSM:1157`（HOME 選定時沒有封存）、`HomeJournalCodec:34`（只編碼 `Home.SealedReason`；一般門列的原因在 Explore 內編碼） |

### 7.2 分派與版本

- journal envelope 維持 schema6（[D-12]）。schema6 的列依 `RecordVersion` 分派：

  | `RecordVersion` | 分派 |
  | --- | --- |
  | 沒有 | 舊候選列，交原 schema5 decoder |
  | 2 | M7 列，交現行 `HomeJournalCodec`，不放寬 |
  | 3 | M8 列（7.3） |
  | 其他值、錯型別、新舊欄位拼裝 | 整份 journal fail closed |

- M8 列固定 `TravelCapabilityVersion=2`，表示「COMPLETE projection 可以走 HOME 與一般門」。`FamilyCapabilityVersion` 仍為 0，在 Explore 的 context 內。
- 推論：M7 build 讀到 RecordVersion 3 會 fail closed（`HomeJournalCodec.decode:41` 固定要求 2），所以 M7 build 不能開還有 M8 列的存檔。M8 列全部 checked 移除之後，journal 不再含 RecordVersion 3，M7 build 可以再開（技術席審查第 1 點）。README 要寫明。
- 單 SID 收據檔維持 SchemaVersion 1，其 `Session` 欄依上表分派。
- M6 的 intent validator（`SessionRecoveryState` 的 `M6IntentValidator`，:49-51）在載入與寫出前，也驗 M8 列 `Explore.CandidateLedger` 內的 NEW intent（M6:176、:193），與舊候選列相同。

### 7.3 RecordVersion 3 的 exact keys 與單步邊

- M8 列＝M7§5.2 的 exact keys 加上 `Explore`，其中 `RecordVersion` 為 int 3、`TravelCapabilityVersion` 為 int 2。其餘欄位沿 M7、不變：
  - `SessionUuid`、`ChamberUuid`、`RootAnchor`、`EntryEndpoint`、`Participants`、`SpaceLeases`、`State`；
  - `RestoreEntryEffectOnReturn`（byte 0）、`SessionSemantics`（`LATERAL_BUFF_MAINTAINED`）、`Home`。
- `Explore` 是 compound，每層都是 exact keys；raw 重鍵沿 M7§5.1 拒絕：

| 欄位 | NBT 型別與限制 |
| --- | --- |
| `ExploreRevision` | int，固定 1 |
| `CandidateContext` | 原 schema5 context 的 exact 形狀（`CandidateJournalCodec.context`），必須是 M6 形狀：`PolicyId=quantumchamber:m6_profiles_v1`、`PolicyVersion=3`、`CandidateSchemaVersion=2`、`MaxCandidateEntries=4096`、`FamilyCapabilityVersion=0`；`SourceFamilyRef` 必須是 `{Kind:"CATALOG", Role:"OVERWORLD", UniverseId=EntryEndpoint.UniverseId}`。 |
| `CandidateLedger` | 原 schema5 ledger 的 entry 形狀與 canonical 排序。DoorKey 的 SessionUuid 等於外層；DoorKey 與 CandidateId 都唯一；**不得有 key 等於 `HomeDoorLayout.key(SessionUuid)`**；NEW intent 的 policy 與 capability 等於 context；筆數不超過 4096。 |
| `CandidateSelection` | `{Kind:"SELECTABLE"}`，或原 schema5 的 SELECTED 形狀（DoorKey、CandidateId、SelectedBy、SelectedAtGameTime、SelectionRevision=1）。 |
| `Destination` | `{Kind:"NONE"}`、`{Kind:"SOURCE"}`，或 `{Kind:"UNIVERSE", UniverseId:UUID}`。 |
| `SealedReason` | string。不是 SEALED 時必為空字串；SEALED 時必為 5.6 表中的 `ExploreSeal` 名稱。 |

- 同 M7，`Origin`、頂層 `CandidateContext` 等舊列欄位不得出現在 M8 列。
- **未選定**（ARMING、SUPERPOSITION、RETURNING）：
  - `Home` 欄位同 M7 的未選定（Selection=UNSELECTED、時間全為 -1、清單全空）；
  - Explore 的 CandidateSelection=SELECTABLE、Destination=NONE、SealedReason=""；
  - ledger 可以為空。
- **ledger 的邊界**（validator）：
  - ledger 只能在 SUPERPOSITION 的 self 邊追加（新 key、既有 entry 不變）。
  - ledger 減少**只在**下面「選一般門的邊」合法，而且結果必須恰好等於 `{被選中的 entry}`。
  - 其他任何邊上的減少、改寫或重排，以及選定邊縮成別的集合，一律 fail closed。這是 M4§8 :199「remove→reinsert 不能繞過」的對應防護，比照 `SessionRecoveryRecord.sameAuthority` 以上一份 flushed 為準。
- **選 HOME 的邊**：SUPERPOSITION→MEASURED 的同一筆 checked restore CAS 寫入，改動 `State`、`Home.Selection`（HOME，key＝HOME 門）、移除 `Explore`、`RecordVersion` 改為 2、`TravelCapabilityVersion` 改為 1。
  - 寫出的列必須與以 M7 編碼同一組欄位的結果逐位元相同。
  - 之後這筆列就是 M7 列，邊與欄位全部依 M7§5、§9（[D-2]）。
  - 這是 M7§5.2 :159「travel capability……從 ARMING 即不可變」在 M8 列上唯一的例外。
- **選一般門的邊**：SUPERPOSITION→MEASURED 的同一筆 checked restore CAS 寫入，改動 `State`、`Explore.CandidateSelection`（SELECTED），並把 `Explore.CandidateLedger` 縮成恰好被選中的那一筆（[D-3]）。`Home.Selection` 保持 UNSELECTED。這條邊在 M8 列上取代 M4§8 :197、:199 的 append-only（第 15 節）。
- **已選一般門**（MEASURED、COLLAPSING、PASSAGE_READY、SEALED）：
  - `Home` 欄位沿 M7§9.1 對應狀態的規則（CommittedAtGameTime、passage 時間、Crossed、RecoveryRequired、CloseIntent）；
  - `Home.SealedReason` 必為空字串，封存原因在 `Explore.SealedReason`；
  - `StopReason` 必為空字串、`StoppedAtGameTime=-1`，而且不接受 StopReason 的邊；
  - CloseIntent 的 CloseReason 只接受 5.5 的子集。
- **Destination**：在 MEASURED→COLLAPSING 那一筆寫入，之後不變。
  - SOURCE 只能對應被選中的 SOURCE；UNIVERSE 必須等於 EXISTING 的 UniverseId，或 NEW 的推導值（`UniverseAllocationLedger.deriveUniverseId`；M5§7.2）。
  - Destination=SOURCE 的列永遠不能 PASSAGE_READY、不能 CLOSE。可以進入 SEALED，原因只限 `ENTRY_AUTHORITY_INVALID`、`AUTHORITY_CORRUPT`、`AUTHORITY_UNREADABLE`；SEALED→COLLAPSING 只限 `AUTHORITY_UNREADABLE`（5.2，[D-32]）。
  - SOURCE 列的結束只有 5.2 的移除路徑；永久封存的 SOURCE 列不結束，依 M7 v1.6 D 解除 A 的佔地，與 UNIVERSE 一般門列相同。
- 其餘單步邊比照 M7§9.1 的分類：
  - restore CAS：COLLAPSING→READY、非永久原因的 SEALED→COLLAPSING（含 5.6 的可重試類與重啟限定類；其中 `AUTHORITY_UNREADABLE` 只限 `passageOpenedAtGameTime == -1`，比照 M7 edge 的 HomeSessionRecord:181-182，曾 READY 的列由 validator 拒絕）、候選追加；
  - roll-forward：進入 SEALED、返還、Crossed、NONE→CLOSE。
  - 狀態邊不得夾帶來源、cohort、context 或選擇的變動。
  - 所有寫入都在該 SID 的 session operation guard 內，前置條件是 current＝flushed＝expected（M7§9.1）。

### 7.4 兩個新寫入的失敗語意（controller 決定）

兩個寫入都是 restore CAS，經 `commitHomeRestore` → `commitHomeEdge` → `finishHome`（SessionRecoveryState:780-890）。結果依寫出失敗的時點，分成兩種情況（技術席窄審 I-2）。

**情況一：寫出前失敗，或寫出失敗但正式檔確定沒被替換（`possiblyMoved=false`）**

journal 不留 pending（:1078-1079）；`finishHome` 以 `restoreCheckedAuthority` 讓 current 回到上一份 flushed（:884-887，RESTORED）。記憶體與磁碟都是舊權威，兩邊一致。
- 候選追加：
  - COMMITTED：照常發佈。
  - REJECTED（寫入前就不符）：該批不發佈，下一批重提。
  - `CapacityExceeded`：該批不發佈、session 不失敗，下一批重提（沿 `CandidateLedgerService:125-128`）。
  - RESTORED：該批不發佈、session 不失敗，以第 4 節的退避重試，記 WARN（[D-20]）。
- 一般門選定：
  - COMMITTED：選定成立。
  - RESTORED：比照 M7 HOME 選定（SSM:1131-1136）：記 WARN，列保持 SUPERPOSITION 未選定，點門者收到 `m8.select_failed`，**其他人可以立即再點**；不整組返還（[D-21]）。
- 兩者的 QUARANTINED（current 已被他人改變，或還原本身失敗）：該 SID 的 authority 不確定，沿 M7 既有的隔離收斂；未選定列收斂成 RETURNING，回當站（:443-452）。這是 journal 完整性的保護路徑，不是候選失敗語意。

**情況二：寫出結果不明（atomic move 可能已完成，`possiblyMoved=true`）**

程式實際的語意（M5、M7 既有的保護機制，不是 M8 新增）：
1. pending 保留（:1074-1080）；這次提交回報 RESTORED（或 QUARANTINED），點門者收到 `m8.select_failed`，候選這一批不發佈。
2. pending 不為 null 期間，`commitHomeEdge`（:796-799）對**所有** HOME 類列（M7 列與 M8 列）的 restore 與 roll-forward 邊都回 REJECTED；`admitHome`（:770，新出發）與舊候選列的 `requireRoom`（:1311-1312）也一樣被擋。所以這段期間：
   - 所有點門（一般門與 HOME 門）的提交都被拒；
   - 候選追加不發佈；
   - 新出發被拒；
   - 返還、Crossed 等 roll-forward 也被拒，依各自的退避重試。
3. pending 只在下一次 journal 寫出時處理：原生存檔與 checked flush 共用同一個 `save`（:956-972），開頭由 `reconcilePending`（:1042-1048、:1256-1265）核對磁碟（技術席第二次窄審 M-1）。pending 期間 checked 提交都被拒（第 2 點），所以實際的觸發者只有：
   - autosave、`/save-all`、停服；
   - 任何呼叫 `ChunkSaveCheckpoint.save` 的路徑：它會做全伺服器 `server.save(false,true,true)`（ChunkSaveCheckpoint:21），順帶經原生 journal 存檔執行 `reconcilePending`。目前的呼叫者是 `CollapseService:728`、`MeasuredWorldSaveCheckpoint:23`、`:49`、`HomeClosure:419`，M8 再加 5.2 的 SOURCE 收尾；
   - recovery 的 journal 退避重試（checked flush），**只在有待確認的 roll-forward 時才寫出**：舊列的 RETRY_FLUSH（SessionRecoveryManager:163-168）與 HOME 列的 `retryHomeRollForward`（:203-211）。pending 期間，舊列的返還寫入會被 `requireRoom` 擋下（`put` 先跑 `requireRoom`，SessionRecoveryState:923、:1311-1312；SessionRecoveryManager:367），不會觸發核對（技術席第三次窄審 M-1）。沒有待確認的 roll-forward 時，pending 只能等上面兩種寫出。

   所以 pending 期間，全服 HOME 類進度最長可凍結約一個 autosave 間隔（推論：沒有其他呼叫 `ChunkSaveCheckpoint.save` 的旅程時）。核對的結果：
   - 磁碟仍是舊權威：清掉 pending，之後照常寫出；被拒的提交依各自的退避重試，點門的玩家要再點一次。
   - 磁碟等於這次的嘗試：丟 `JOURNAL_PENDING_EXACT_ATTEMPT_RESTART_REQUIRED`（:1284），`pendingRestartRequired` 保持為真，**本 instance 從此不再寫 journal**，所有旅程（含 M7 列與舊候選列）的 checked 提交都失敗，直到重啟。重開時 strict 載入磁碟上的列，也就是採用那次回報失敗的選擇（或那一批候選）。「只有讀回的才算」仍成立。
   - 磁碟讀不到或與兩者都不同：`JOURNAL_PENDING_UNREADABLE`／`JOURNAL_PENDING_AUTHORITY_UNKNOWN`，同樣停寫、需要重啟（:1270-1285）。
4. M8 讓 checked 寫入變多（每一頁走廊的候選追加都是一筆），遇到 AccessDenied 這類 possiblyMoved 事件的機會也跟著增加（推論）。處置沿 AGENTS 的 AccessDenied 規則，第 14 節列為已知限制。

v1.0 寫的「未確認期間其他人點門被拒」與 v1.1 寫的「下一次寫出覆寫磁碟」，都以本節取代。

### 7.5 收據

- UNIVERSE 一般門列的 CLOSE 與單 SID 收據沿 M7§5.3：路徑、只按 SID 精確查找、同 bytes、16 MiB、raw strict、發佈後 exact 讀回。收據的 `Session` 是 M8 列的編碼；因為 [D-3]，只帶 context 與一筆 ledger entry。
- SOURCE 列沒有收據（5.2）。

### 7.6 16 MiB 預算（[D-13]、[D-24]）

- 沿 M7§5.1 的不變量（M7 spec :121）：「`實際整份用量＋各active HOME尚需最大成長餘額≤16MiB`」。M8 列的算法如下。
- **候選 ledger 的追加不預留**：與舊候選列相同；容量不足以 `CapacityExceeded` 留下可重試的 pending，已發佈的門保留（7.4）。
- **其餘成長以去掉 ledger 的代理列計算**（技術席 I-5）：
  - 未選定的 M8 列，代理列＝同一列，但 `Explore.CandidateLedger` 換成「ledger 中編碼最大的一筆」（ledger 為空時，換成合法最壞形狀的一筆 NEW intent）。代理列不含 ledger 的其他筆，因為 ledger 只會在選擇邊縮小或消失，其餘成長與 ledger 筆數無關。
  - 以代理列列舉所有可達形狀：
    - 換頁的 64 slot 新舊租約聯集；
    - 選 HOME 後的 M7 列全部峰值；
    - 選一般門後的峰值：SELECTED、Destination、passage 時間、25 位 Crossed、RecoveryRequired、最長 CloseIntent（5.5 子集）、`ExploreSeal` 各值；
    - 單 SID 收據的最壞形狀。
  - 成長＝峰值－代理列的實際用量。實際用量以整份 journal 的實測為準。
  - 一般門選定與 COLLAPSING 都可能讓列變大：例如 ledger 只有一筆時，SELECTED 會加上 DoorKey、CandidateId、SelectedBy，Destination 會加上 UUID。這些成長已列入上面的峰值，不能省略（技術席 M-3；v1.0「兩條選擇邊都只會讓列變小或持平」的說法刪除）。
- **單 SID 收據檢查**：`requireReserved` 的 `measure(n)-base+peaks.receipt`（HomeJournalBudget:44）對 M8 列改用代理列。理由：M8 列的收據只在選定之後產生；那時 ledger 已縮成一筆，或 Explore 已移除。所以「目前整列」不是收據的大小；收據最壞形狀由代理列的選定峰值計算。
- **逐列 decode**（:36）：仍是整列 decode，屬於 strict 驗證的必要成本，與舊候選列在 strict reader 的 decode 相同。它**不計入** V19 的耗時上限。
- `HomeJournalBudget.requireReserved` 擴及 RecordVersion 3；峰值迴圈依版本列舉：M7 列照原本的 `CloseReason`、`Seal` 全部值；M8 一般門列用 5.5 子集與 `ExploreSeal`。`peaks` 開頭的封存判斷（:67）移到版本分派之後（7.1 封存原因讀取點表）。
- 前提：M8 列的成長計算除了 `CapacityExceeded` 之外不得丟出例外；否則與它共用同一次 `requireReserved` 的 M7 列也會寫不出（技術席窄審第五節）。
- plan 要以最壞形狀 fixture（4096 筆 NEW intent、25 人、64 租約）驗證「可寫者皆可讀」與耗時上限（V19）。

### 7.7 其他權威與 NBT

- 不新增 discovery 的 chamber 欄位（[Q10]）。
- 不改 projection ledger、allocation ledger、catalog 的 schema。
- 不新增任何 block entity NBT 欄位：v1.0 的 `UnknownPresetRequiresLow` 刪除（[D-11]）。

### 7.8 舊存檔與進行中的舊旅程（[M7-N14] 細節 e 的精神）

| 開服時的舊資料 | M8 的處理 |
| --- | --- |
| 舊候選列（A 出發，含 M5、M6 的各種狀態） | 原意不變，沿 M4～M6 的管線 |
| M7 列，未選定（ARMING、SUPERPOSITION、RETURNING） | 沿 M7§10：轉 RETURNING、回 B、checked 移除；space 以 M7 幾何模式重建（[D-25]） |
| M7 列，已選 HOME、READY、CLOSE、SEALED | 原意不變，沿 M7 |
| M7 時期 B Controller 的重試記號（`CandidateRetryRequiresLow`，M7 T7-1） | 沿 M7 的清除規則：B 實際 LOW、checked ARMING、玩家親手關門。M8 不再設定它，因為依 [Q9]，它的觸發點 START_CHECK 已不存在 |
| M7 的 START_CHECK 暫占 | process 狀態，重啟即消失（M7§10 第一列） |
| discovery、projection ledger、allocation、catalog、entropy、chamber registry | 格式與語意不變 |

## 8. 技術設計決定與理由

| ID | 決定 | 理由 |
| --- | --- | --- |
| D-1 | M8 列沿用 `HomeSessionRecord` 這個 Java 型別，以 RecordVersion 3 加 `Explore`（表示見 D-22），不擴充舊的 `SessionRecoveryRecord`。 | 從投影出發的 session 在選門前與 M7 列完全相同（Entry 返還、當站門、當站票、checkpoint、同艙鎖、不看 A）。M7§3 :68 禁止把動態端點塞進只收 ORIGIN 的舊建構子。反方案要把 `HomePassage`、`HomeClosure`、`HomeRootFence` 與 SSM 的 HOME 程式全部改型別，碰到的 T4 檔更多。 |
| D-2 | 選 HOME 的那一筆寫入移除 `Explore`，列變回 M7 列（RecordVersion 2）。 | 選 HOME 之後完全走 M7 管線。`HomeRootFence` 只碰 `homeSelected()` 的列，所以那些列都沒有 Explore，它的 8 參數複製（:211）可以不改（7.1）。預算與收據也沿 M7。代價是 travel capability 在這一條邊破例改變（7.3）。 |
| D-3 | 選一般門的那一筆寫入，把 ledger 縮成被選中的一筆；validator 只在這條邊允許減少（7.3）。 | 選定之後只用得到被選中的候選（`DestinationResolver`、Destination 推導、到達提示）。縮小之後，熱 journal 與收據的大小有界，可沿 M7 的預留模型。它在 M8 列上取代 M4§8 :197、:199 的 append-only，第 15 節列明。M5§2 :48 的「不覆寫或刪除 M4 receipt 的 context、ledger、selection」不受影響，理由有二：M8 列的收據在選定邊才產生，之後不再改寫或刪除；這條硬界線源自使用者 2026-10-01 對 M5 第一切片的指示，範圍是 M5 第一切片。不重抽。 |
| D-4 | 一般門分支分兩端：當站端（返還、門、膜、閘門、跨越判定、Crossed、DORMANT 觸發、SEALED 重試觸發、SOURCE 收尾）由 `HomePassage` 推進；目的端（RESOLVE、目的預載、projection ledger 與寫入、不變量再驗與 checkpoint、`moveToUniverse`、到達提示）從 `CollapseService`、`DestinationResolver`、`PassageService` 抽出共用元件，以「collapse 目標」的窄介面供舊候選列與 M8 列共用。**共用元件不寫 journal 列**，只處理世界與 M5 權威（allocation、catalog、discovery、projection ledger、ProjectionWriter、checkpoint、`moveToUniverse`）；journal 的邊一律由呼叫端以各自的 checked API 寫入（舊列由 `CollapseService`，M8 列由 `HomePassage`）。 | 兩套管線不合併：舊候選列照舊走 `CollapseService`，M7 列照舊走 `HomePassage`；M8 只新增「當站端用 M7、目的端用 M5」的組合。M7 技術債表已列「HOME 與 legacy 平行重複的 production 程式沒有整理」（M7 note :349），抽出是讓兩邊共用，不是新增第三份。**給 plan 的建議**（技術席 M-11）：先做一片「純搬移、不改行為」的抽出，以 M5 GameTest、collapse 原生鏈與完整回歸守住，再接 M8 行為。 |
| D-5 | UNIVERSE 一般門列的終局沿 M7 的 CloseIntent＋單 SID 收據（`HomeClosure`），只用 M7 `CloseReason` 的既有值（5.5）。SOURCE 列不經 CloseIntent：由 `HomePassage` 依「改當站門 → `ChunkSaveCheckpoint` → SOURCE 專用 finish 入口以一次性 proof 移除」收尾；重做只看物理訊號（已載入、結構合法），不要求原參與者在艙內，也不要求即時供電，失敗依 per-SID 退避重試（5.2、D-31）；當站權威持續失效時封存（D-32）。 | UNIVERSE 列在終局前要依 DoorGoal 改當站門並 checkpoint，再解鎖（M7§5.3、v1.6 B、C），這套只存在於 `HomeClosure`。SOURCE 沒有跨越、沒有原艙停止，M5 的 fast path 本來就沒有收據，也不上鎖（M7 v1.6 A :436），所以比照 M7 未選定返還的移除 proof，不必在共用 enum 加值，也不必讓 `HomeClosure` 處理 SOURCE。<br>SOURCE 的次序與重做是 controller 的決定：先改門與 checkpoint 再移除，比照 M7§5.3；重做不等參與者，避免艙一直 BUSY。既有的 `finishHomeReturn`、`terminateHome` 不能直接用，所以新增專用入口（技術席窄審 M-3）。<br>代價是要改 T4 檔 `HomeClosure`（第 12 節，依 [R⑥] 要先問使用者）。 |
| D-6 | 從投影出發改成同步入場，次序比照 A 的 start；不取 START_CHECK 票，也不經 STAGING 等 A。 | [Q9]：A 的檢查移到點 HOME 門時（M7 原本就有 SELECT_CHECK）。 |
| D-7 | 出發時以 `resolveEntry` 判斷 Dead Chamber 或未核實，它只讀 chamber registry、不載入 A；旅程中的當站權威一律用 `inspectEntry`，它不看 A 的 registry。 | [Q7] 要求拆除後不能出發，[Q9] 要求不載入 A，registry 查詢兩者都滿足。旅程中不看 A，所以 [Q7] 所選選項說明的「拆除當下已在進行的一般門旅程照常走完」不需要新增機制。 |
| D-8 | A 被拆除時，走廊中尚未選門的列照常：HOME 鎖住（ROOT_DESTROYED），一般門可選並走完。 | 第 7 題所選選項說明原文：「拆除當下已在進行的一般門旅程照常走完（目的地不是 A）；已選 HOME 門的照 M7：停止回程。」它把「一般門旅程」與「已選 HOME 門的」對舉，未選的第三項又寫「全員回到出發的投影艙」，可見使用者說的「進行中的一般門旅程」包含尚未選門的那一趟（規格席 M-2）。 |
| D-9 | DoorKey `(SID,1,POSITIVE)` 保留給 HOME 門：只在 M8 列的走廊，候選 key 集合排除它；M8 列的 codec 與 M8 列的候選提交拒絕 HOME key；`candidateDoor` 對 M8 space 的 HOME 門格回 empty。舊候選列不受影響。 | 它同時是 M4 的合法側門 key。不排除，M8 走廊同一扇門會有兩種意義。A 出發的走廊每個側門都是 bulkhead（`CorridorGeometry.java:157-158`），全域拒絕會讓已出貨的 A 走廊與舊存檔的同 key 候選失效（技術席 M-1）。HMAC 逐 key 獨立衍生（`CandidateDerivation:39-66`），排除一個 key 不影響其他 key。 |
| D-10 | HOME 占住只存在記憶體（沿 M7 的 `HomeSelectRequest`），不持久。占住期間其他人點 HOME 門，也送「已有人在選回家門」。 | M7 的選門請求本來就不持久；重啟時未選定的列會返還，占住自然結束。M7 對第二個人點 HOME 原本是靜默 FAIL（SSM:1064）；改送提示，與點一般門一致，可由第 8 題「點 HOME 門就先占住這次選擇」推得（第 16 節列出）。 |
| D-11 | **v1.1 刪除** v1.0 的當站 NBT `UnknownPresetRequiresLow`。M8 列遇到未知 preset 時，只是該站不發佈 NEW 類門（D-20），不呼叫 `onUnknownSourcePreset`。A 出發的 M6:180 阻擋不變。 | M6:180 的阻擋，是為了防止 session 失敗返還之後、持續 HIGH 又立刻出發的循環。[D-20] 之後 M8 列不會因此失敗，循環不存在，加欄位沒有作用（最小改動，controller 決定第 1 點）。 |
| D-12 | journal envelope 維持 6，新增 RecordVersion 3。 | M7 reader 遇到 RecordVersion≠2，已會讓整份 journal fail closed；升到 7 會因「已確認版本永不降版」（SessionRecoveryState:984-991），讓存檔永遠回不了 M7 build，又多一條版本分支，不增加安全。 |
| D-13 | 候選 ledger 的追加不預留；其餘成長預留（7.6）。 | 舊候選列本來就不預留，容量不足時留可重試的 pending。只有 M7 那些「已接受的團隊不能因容量失敗」的寫入需要預留。 |
| D-14 | 一般門列的封存原因＝M5§11.2 的原因＋`ENTRY_AUTHORITY_INVALID`（型別見 D-23）；`permanentlySealedOnly`（SSM:388-428）的永久集合依版本擴及這些原因。 | 目的端的失敗類別就是 M5 的；當站權威失效沿 M7。永久封存的解除路徑（M7 v1.6 D）以 Chamber UUID 判定，自然涵蓋。 |
| D-15 | 當站門的擁有、攔截與 latch，沿 M7 v1.6 A 事件 4 與 v1.6 B；不採 M5 原艙「艙內非參與者開門」的分支。 | 投影端已有使用者裁示 [U2]（「非參與者開關一律拒絕」）與 [S1]；非參與者能否離開，由膜規則保證（M7 v1.6 B）。 |
| D-16 | 新增提示 key（字句見第 10 節與第 16 節）：`m8.home_selecting`、`m8.dead_chamber`、`m8.controller_passage`、`m8.select_failed`；既有 `m7.entry_unverified` 的中文改成「無法確認這座投影艙的身分，不能出發。」（key 不變）。英文比照。 | M8 的完成定義包含「看得到提示」（[R⑤]）。M7 的字句寫「回程」，在一般門旅程不正確。字句由 controller 撰寫，有 M7 T7-2 的前例。 |
| D-17 | M8 新增的 GameTest 放在新的 M8 類別；段的分配由 plan 估算後，依 [R⑥] 問使用者（第 17 節）。 | 加 CI 段要問使用者。M7 各段的 CI 時間曾到約 450 秒回報線的 89%（AGENTS「M7 驗證分段與新案放段」段：T6 期間 Main 400 秒）。 |
| D-18 | 保留 M7 的「HOME＋全牆」幾何模式，給 M7 列使用；新增「HOME＋候選門」模式給 M8 列。 | 舊 M7 列的語意不變（7.8）；`M7HomeDoorLayoutTest` 照常有效。 |
| D-19 | 權重沿 M6 policy3 的 5／20／75，HOME 門不參與機率。 | M7§4.2「HOME 不進 CandidateResolver」保留；使用者沒有裁示新權重。 |
| D-20 | M8 列的候選無法產生或寫入時，該批中失敗的 key 不發佈、留 pending、只對失敗的 key 以 per-SID 退避重試，session 不失敗（第 4 節、7.4）。QUARANTINED 仍走 M7 的隔離收斂。只限 M8 列。 | controller 決定。依據分兩種：<br>(1) **持續性的 NEW 來源失敗**（例如未知 preset）：沿 M6 讓 session 失敗的話，該站（例如 M5 時期的 schema1 U）每一趟都在點到 HOME 之前被彈回，永遠回不了家，違反 [M7-N14] 細節 c「任何宇宙裡、由這座艙產生的投影艙都能回家」，也是已出貨 M7 行為的回歸（技術席 I-3）。<br>(2) **暫時性的寫入失敗**（RESTORED、`CapacityExceeded`、catalog WAIT）：讓 session 失敗不會讓人回不了家，只是被送回當站；理由是與 HOME 選定（D-21）一致、不把人彈回（規格席窄審 N-2）。<br>隔離是 journal authority 不確定時的既有保護，與候選失敗不同。 |
| D-21 | M8 列的一般門選定寫出沒有成立時，比照 M7 HOME 選定失敗：WARN、保持未選定、送 `m8.select_failed`，不整組返還（3.2、7.4）。A 出發仍沿 M4 的 failSession。 | controller 決定：比照 M7 HOME 選定失敗（SSM:1131-1136），同一條走廊內 HOME 門與一般門的失敗行為一致，玩家不會被彈回當站。寫出前失敗時，回復未選定的路徑是 `finishHome` 的 RESTORED（SessionRecoveryState:884-887）；寫出結果不明時依 7.4 情況二。 |
| D-22 | `HomeSessionRecord` 以 `Optional<Explore>` 表示 M8 資料；8 參數建構子＝沒有 Explore；複製一律用保留 Explore 的 with 方法；判斷選定用 `selected()`、`homeSelected()` 兩個謂詞（7.1）。 | 技術席 I-1、I-2：不明定表示，8 參數複製點會悄悄丟掉 Explore（edge 拒絕使列卡住，`convergeQuarantined` 甚至不經 edge），而以 `Home.Selection` 判斷「已選定」的約 30 處，會讓一般門列卡在走廊、重啟後無法續行。 |
| D-23 | 一般門列的封存原因放在 `Explore.SealedReason`，型別是 M8 專用的 `ExploreSeal`；M7 的 `Seal`、`CloseReason` enum 不加值。所有讀取封存原因的地方統一經 `sealCause()` 等存取方法，逐處處置見 7.1「封存原因讀取點」表。 | 技術席 I-1：共用 enum 加值會讓 `HomeJournalBudget` 的峰值迴圈（:85、:94、:103）對 M7 列丟例外，整份 journal 寫不出，也就是 M7 回歸。技術席窄審 I-1：搬到 Explore 之後，約 18 行假設 SEALED 時 `Home.SealedReason` 一定存在的讀取要逐處改，否則 `HomeJournalBudget:67` 會讓全服 journal 寫不出，`HomeClosure:137`、`:203` 會讓曾 READY 的 AUTHORITY_UNREADABLE 一般門列永久 BUSY。 |
| D-24 | 成長量與單 SID 收據檢查都以去掉 ledger 的代理列計算（7.6）。V19 加耗時上限：滿載 fixture 下，單一 M8 列的成長計算 ≤ 100 ms。量法：Windows，暖機 5 次不計，再量 10 次取中位數；計時範圍見 V19。這個上限之後不得放寬；要放寬，依 [R⑥] 先問使用者。 | 技術席 I-5：以整列（最多 4096 筆 NEW）計算數十個形狀，會在 server thread 造成秒級停頓（推論）。代理列的編碼只有數 KB，100 ms 約是估計值的 20 倍餘裕（推論）。 |
| D-25 | 走廊的幾何模式是 Space 在 reservation 時決定的屬性，之後不變：M8 列用 M8 模式。開服重建時，依列的版本選擇模式：RecordVersion 3 用 M8 模式；RecordVersion 2（含選 HOME 後的前 M8 列）用 M7 模式，只負責返還與提示，不發佈候選。 | 技術席 M-7：模式不能由 RecordVersion 推得，因為選 HOME 後列是 v2，但走廊實體是 M8 模式；明定之後，重建行為可以預測。實體上留著的候選門，點了沒有反應（推論：home space 的 `candidateDoor` 不定位，`QuantumBulkheadBlock.onUse` 落到一般流程，找不到艙 frame，沒有動作）。 |
| D-26 | Dead Chamber 的提示分流：只有 registry 健康、而且紀錄不存在或為 destroyed 時，送 `m8.dead_chamber`；其餘（registry 不健康、讀取丟出、身分不符、投影未核實）送 `m7.entry_unverified`。需要在 `HomeEndpointAuthority` 加一個不吃掉例外的分類查詢。 | 規格席 M-8：`registeredRoot`（:112-117）吃掉例外回 false，無法分辨讀不到與真的拆除；把讀不到報成拆除，會誤導玩家。 |
| D-27 | M8 列超過 4096 筆的容量上限時，之後的門不發佈，session 不失敗。只限 M8 列。 | controller 決定（v1.2 確認採用）。理由是與 HOME 選定一致、不把人彈回：容量上限時讓 session 失敗，玩家只是被送回當站，下一趟仍能點到 HOME，所以這裡不引用 [M7-N14] 細節 c（規格席窄審 N-2）。D-27 取代 M4§8 :201 的「必fail session並走安全返還」；:201 禁止的「丟舊candidate或循環使用DoorKey」照舊不做（第 15 節）。 |
| D-28 | 選定之後的「候選已鎖定。」以走廊幾何判斷（該 SID current mapping 上的完整側門與 HOME 門），不依 ledger。只限 reservation 時就是 M8 模式的 space：重啟前照本條；重啟後照 D-25。純 M7 走廊維持 M7 的靜默 FAIL。 | 技術席 M-6：D-3 之後 ledger 只剩一筆，選 HOME 後也沒有 Explore，以 ledger 查詢會讓其他門點了沒有提示。技術席窄審 M-5：不限定 M8 space，會改變已出貨的純 M7 走廊行為，也會與 D-25 衝突。 |
| D-29 | HOME 占住期間，原點門者點一般門：FAIL、不改選、占住不解除，送「正在檢查原艙…」。 | 規格席 M-1：第 8 題只寫了「其他人」。依「先占住這次選擇」，原點門者也不能在檢查中改選；送檢查中的提示，比「已有人在選回家門」貼切。 |
| D-30 | 一般門列的傳送失敗，送 `m7.transfer_failed`「傳送失敗，你仍在投影艙。」，不用 M5 的「你仍在原世界」。 | 規格席 M-11：玩家此時在投影站，「原世界」容易讀成 A。 |
| D-31 | SOURCE 收尾比照 `HomeClosure.converge`，per-SID 以 `CollapseBackoff`（200→12000 ticks）退避：改門、checkpoint、同 tick 再確認、移除，每個失敗點都記一次退避，WARN 依 SID 與原因去重。本 instance 執行過收尾第一步（改門）之後，重試一律用 5.2 的重做條件：當站已載入、結構合法，不要求即時供電，也不要求原參與者在艙內；權威在條件之外另依 D-32 核對（5.2、第 9 節）。 | controller 決定（技術席第二次窄審 I-1）。`ChunkSaveCheckpoint.save` 每次呼叫都做一次全伺服器存檔，重試與退避由呼叫端負責（ChunkSaveCheckpoint:21）；沒有退避時，移除持續被拒會變成每 tick 一次全伺服器存檔（推論）。門已改回一般開門之後，SOURCE 不會再開通道，所以重試不需要供電；要求供電，會讓拆掉紅石的玩家看到整座艙（含 A）一直 BUSY。 |
| D-32 | 當站閘門只含物理訊號（已載入、結構合法、即時供電），第一次進入另加「原參與者在艙內」；SOURCE 的重做條件只含已載入、結構合法。當站權威不在閘門或重做條件內，而是在之後核對，沿 M7 的分層：技術等待就等；持續失效依 5.6 封存，`ENTRY_AUTHORITY_INVALID`、`AUTHORITY_CORRUPT` 為永久，其他來源的 `AUTHORITY_UNREADABLE` 為重啟限定。適用於 UNIVERSE 一般門列（PREPARE、PASSAGE_READY）與 SOURCE 列（第一次收尾與重做）。SOURCE 列因此可以進入 SEALED（7.3），永久原因走 M7 v1.6 D 的解除路徑（5.1、5.2、5.6）。 | controller 決定（技術席第三次窄審 I-1）。<br>v1.1～v1.3 把「權威 VALID」放進閘門與 SOURCE 的重做條件。照字面實作時，權威持續失效的列永遠進不了 PREPARE 或收尾，也就不會封存。結果是整座艙（含 A）永久 BUSY；這種列不在 `permanentlySealedOnly` 的範圍內，沒有解除路徑，也沒有管理員 ERROR（推論）。<br>M7 HomePassage 本來就分兩層：閘門只看物理訊號（:358-369），權威在閘門之後核對與封存（:380-392、:613-622）；DORMANT 觸發也只因技術等待不提交（:288-298）。M5§7.3 的閘門也不含權威。<br>SOURCE 採同樣封存，避免艙永久 BUSY 而沒有出口，並與 UNIVERSE 一般門列、M7 HOME 一致。審查提的另一個選項是「不封存，退避到上限記管理員 ERROR」（比照 M7 v1.6 C 的 CLOSE 列），沒有採用，因為列會一直停在 COLLAPSING，也沒有解除路徑。 |
| D-33 | M8 一般門列（UNIVERSE 與 SOURCE）的重啟限定封存（`MATERIALIZE_FAILED`、`AUTHORITY_UNREADABLE`），重試觸發成立之後的權威分流比照 `dormantEntry`（HomePassage:296-298）：只有技術等待時不提交；權威 VALID 或持續失效都 checked SEALED→COLLAPSING。持續失效之後由 PREPARE（UNIVERSE）或 5.2 的權威核對（SOURCE）改封為永久原因，可走 M7 v1.6 D 解除。只改 M8 一般門列，M7 列照 M7 `unreadableRetry`（:1039-1045）不變（5.6、5.2、第 15 節）。 | controller 決定（技術席第四次窄審 I-1，採審查建議的方案 1）。<br>v1.4 照 M7 `unreadableRetry` 要求重試時權威 VALID：非 VALID 就用掉這次、維持重啟限定的封存。重啟限定的原因不在 `permanentlySealedOnly`（SSM:388-428）的範圍內，所以兩個故障相繼發生時（先 MATERIALIZE_FAILED 或其他來源讀不到，之後當站權威持續失效），每次開服都只判出失效、維持原封存，列永遠不會改封為永久原因。結果是整座艙（含 A）永久 BUSY、沒有解除路徑（推論）。<br>改成這樣，避免兩個故障相繼時艙永久 BUSY，也沿 M7 v1.6 D「永久封存的艙給一條最小解除路徑」（[U3]，M7 spec :496）的精神。用的都是既有的合法邊（restore SEALED→COLLAPSING、roll-forward COLLAPSING→SEALED），不新增邊；代價是每個 instance 多一次 SEALED→COLLAPSING→SEALED 的寫入。 |

## 9. 重啟、crash 與恢復窗口

M7§10 與 M5§12 的既有窗口全部保留。下表是 M8 新增或改變的窗口；V16 的原生列只在 Windows。

| 邊界與持久證據 | 重啟、斷線或 reload 的結果 |
| --- | --- |
| 出發時，暫占已取得、ARMING 寫出結果不明 | 沿 M7 `admitHome` 失敗後的 `homeAbandons`＋`finishHomeAbandoned`（SSM:684-694、:718-740）：per-SID 退避，未確認殘留收斂前保留暫占與 reservation；沒有玩家移動。 |
| M8 列 ARMING／SUPERPOSITION 已 checked、未選定 | 沿 M7§10：轉 RETURNING，只回當站；離線者 JOIN 的下一個 tick 返還。HOME 占住消失。space 以 M8 模式重建（[D-25]）。 |
| 候選追加寫出未成立（寫出前失敗） | 7.4 情況一：RESTORED 不發佈、只對失敗的 key 退避重試；QUARANTINED 收斂成 RETURNING。 |
| HOME 占住中（SELECT_CHECK 未 FULL）重啟 | 占住消失，同上兩列。只有成功讀回的選擇才算數。 |
| 選 HOME 的邊 RESTORED 或 QUARANTINED | 7.4 與 M7；讀回 RecordVersion 2 列才算已選 HOME。 |
| 選一般門的邊，寫出前失敗 | 7.4 情況一：列保持未選定，送 `m8.select_failed`，其他人可以立即再點。 |
| 任一 HOME 類寫入（選門、候選追加、返還、Crossed、出發）結果不明（possiblyMoved） | 7.4 情況二：pending 期間，全服 HOME 類提交與新出發都回 REJECTED。下一次寫出由 `reconcilePending` 核對：<br>(a) 磁碟是舊權威：恢復寫出，被拒的提交依各自退避重試，點門的人要再點一次；<br>(b) 磁碟等於這次嘗試：`JOURNAL_PENDING_EXACT_ATTEMPT_RESTART_REQUIRED`，本 instance 停寫 journal、所有 checked 提交失敗，直到重啟；重開時採用磁碟上的列（例如那次回報失敗的選擇）；<br>(c) 讀不到或與兩者都不同：同 (b)，需要重啟。 |
| 已選一般門、返還與清理途中重啟 | `homeAttachAction` 以 `selected()` 判斷，取當站票、重建 space；依 Returned 與 lease 續行，回 exact 當站；當站不是 live 時託管，不回 A 或 spawn（M5§12、M7§10）。 |
| 已選一般門、DORMANT | 重啟後不取票；原參與者由當站艙外進入艙內的邊緣觸發續行（M5§11.1），沒有 runtime 也持鎖。 |
| COLLAPSING、SOURCE、已清理 | 重啟時 `homeAttachAction` 回 TICKET_ONLY（無 stop 的 COLLAPSING），取當站票；當站已載入、結構合法時，依 5.2 的重做規則收尾，不要求原參與者在艙內，也不要求即時供電。當站權威另依 5.2 核對：技術等待就等，持續失效就封存（[D-32]）。 |
| SOURCE 收尾：門已改、checkpoint 前後、移除前（重啟，或同一 instance 內移除失敗） | 依 5.2 冪等重做：門已是一般開門就不再改，重新 checkpoint，再以新的 proof 移除；不要求原參與者在艙內，也不要求即時供電。同一 instance 內的重試依 per-SID 退避（200→12000 ticks），每次失敗記一次退避，WARN 去重（[D-31]）。 |
| COLLAPSING：RESOLVE 各步（allocation、catalog、物化、discovery） | 沿 M5§8、§12：每步 idempotent，重啟後重新確認，不重抽。 |
| COLLAPSING：WAITING 或 PREPARE（PENDING、寫入、checkpoint、COMPLETE） | 沿 M5§7.3、§9.2、§12。 |
| PASSAGE_READY 已 checked、尚無移動 | 開服當下就是 READY：RESTART_CLOSED，不重開（M7§10），等同 M5§12 的 PASSAGE_ENDED。 |
| native move 完成、Crossed 未確認 | 沿 M5、M7 的三個存檔窗口：依最後成功存下的 playerdata 登入，不補傳、不用位置猜 Crossed。 |
| Crossed 已 checked、playerdata 未存下 | Crossed 保留，登入位置可能仍在當站。 |
| Crossed 與 playerdata 都已存下 | 玩家留在目的宇宙，永不回拉。 |
| CLOSE 已 checked，到門、checkpoint、收據、移除之間的各縫隙 | 沿 M7§5.3、§10：依 DoorGoal 冪等套用當站門並重新 checkpoint；收據只按 SID exact；錯配或未知就維持鎖。 |
| COLLAPSING 或 PASSAGE_READY 的一般門列，當站權威持續失效（含 WAITING 或 DORMANT 期間就已失效的列） | 閘門只看物理訊號，所以原參與者進艙、物理訊號 OK 之後照常進入 PREPARE 或 5.2 的收尾；權威核對判出持續失效時封存（5.1「當站權威」列、5.2，[D-32]）。永久原因可走 M7 v1.6 D 的解除路徑。 |
| 一般門列 SEALED（可重試、重啟限定、永久） | 沿 5.6 與 M5§11.2；曾 READY 的 AUTHORITY_UNREADABLE 以 RESTART_CLOSED 收尾。SOURCE 列的 AUTHORITY_UNREADABLE 依 5.2 每 instance 重試一次，不要求原參與者進艙。重啟限定封存（UNIVERSE 與 SOURCE）的重試只因技術等待不提交；權威持續失效時也回到 COLLAPSING，再由 PREPARE 或 5.2 改封為永久原因，可走 M7 v1.6 D 解除（5.6、5.2，[D-33]）。 |
| M8 列被隔離 | `convergeQuarantined` 保留 Explore（7.1）；未選定收斂成 RETURNING，已選定依 M7 規則。 |
| 旅程中 A 被拆除（registry 移除已存下） | 一般門列照常續行；M7 列依 root fence，以 `ROOT_DESTROYED` 收尾；未選定的列照常返還或選門（[D-8]）。開服 fence 只掃 `homeSelected()` 的列（M7§9.1），不影響一般門列。 |
| `/reload` | HOME 占住取消、釋票；已 checked 的選擇保留，不重新抽樣（M7§10）。 |

## 10. 提示與比較器

- 比較器沿 M7§6 與 `ChamberPowerCoordinator.reconcileEntry`：
  - 當站：ARMING 7、ACTIVE 11、RETURNING／COLLAPSE 11、PASSAGE 15（沒電時 11）、BUSY 11（未核實時 0）、NONE 依出發條件。
  - Dead Chamber 或未核實：0。
  - A 在任何投影旅程期間：11（BUSY）。
- 一般門 READY 時，玩家與當站 Controller 互動，送 `m8.controller_passage`；HOME 旅程沿 M7。
- 提示一覽（zh_tw；英文比照）：

| 時機 | key 與字句 | 來源 |
| --- | --- | --- |
| HOME 占住時，其他人點門 | `m8.home_selecting`「已有人在選回家門」 | [Q8]、D-10 |
| HOME 占住時，原點門者點一般門 | `m7.checking_root`「正在檢查原艙…」 | D-29 |
| Dead Chamber 出發嘗試 | `m8.dead_chamber`「原艙已拆除，這座投影艙不能再出發。」 | [Q7]、D-16、D-26 |
| 未核實投影的出發嘗試 | `m7.entry_unverified`「無法確認這座投影艙的身分，不能出發。」（改字句） | D-16、D-26 |
| 一般門選定沒有完成 | `m8.select_failed`「選門沒有完成，請稍後再點一次門。」 | D-21 |
| 一般門 READY 的 Controller | `m8.controller_passage`「艙體的量子通道已開啟，這座艙維持封鎖。」 | D-16 |
| 點 HOME 時 A 檢查中、或鎖住 | `m7.checking_root`、`root_*`、`check_timeout`、`m7.select_failed` | M7 |
| 一般門鎖定、選定後再點門 | 「量子候選已鎖定，等待塌縮」、「候選已鎖定。」（M4 literal） | M4、D-28 |
| 塌縮、封存、通道開啟與關閉 | `m5.collapsed`、`m5.sealed`、`m5.passage_opened`、`m5.passage_closed` | M5 |
| 一般門傳送失敗 | `m7.transfer_failed`「傳送失敗，你仍在投影艙。」 | D-30 |
| 到達目的宇宙 | `m5.arrived_new`、`m5.arrived_existing` | M5§20.8 |
| 到達 A | `title.quantumchamber.m7.home_arrived` | M7 |
| 同艙其他端忙 | `m7.chamber_busy` | M7 |

- 每一則都是 translatable，不帶 UUID 或 schema（M7§11）。

## 11. 驗收

平台：依常駐規則①，只以 Windows 驗收。需要原生玩家 checkpoint 的 GameTest（走廊入場）與原生列只在 Windows 跑；JUnit 兩平台都跑，但 Ubuntu 不採計。

### 11.1 自動驗收（每列至少一項精確斷言）

| ID | 平台 | 斷言 |
| --- | --- | --- |
| V01 | JUnit | **RecordVersion 3 的 codec**：exact keys 與型別；`RecordVersion=3`、`TravelCapabilityVersion=2`、`ExploreRevision=1`。<br>**下列都拒絕**：SourceFamilyRef 是 VANILLA，或 UniverseId≠EntryEndpoint；ledger 含 HOME key；超過 4096 筆；Explore 出現在 RecordVersion 2；RecordVersion 4；Explore 內 raw 重鍵；`Home.SealedReason` 非空的一般門列；Explore.SealedReason 不在 `ExploreSeal`；Destination＝SOURCE 而 SealedReason 不是當站權威的三種原因，或 SOURCE 列以 AUTHORITY_UNREADABLE 以外的原因 SEALED→COLLAPSING（[D-32]）；`homeSelected()` 而 Explore 存在。<br>**ledger 邊界**：在選定邊以外減少 ledger、選定邊縮成非 `{選中 entry}`、remove→reinsert，都 fail closed。<br>**選擇邊**：HOME 選擇邊的輸出與 M7 編碼逐位元相同（`RecordVersion=2`、沒有 Explore）；一般門選擇邊的輸出 ledger 恰為被選中的那一筆。<br>**複製方法**：7.1 表中每個複製方法對 M8 列都保留 Explore；`convergeQuarantined` 後仍是 RecordVersion 3。<br>**M7 enum**：M7 的 `CloseReason`、`Seal` 值的集合不變。 |
| V02 | Windows GT | 從 B 出發不檢查 A：A 分別處於斷電、停用、拆一格牆、chunk 未載入時，B 都受理。整段出發期間，A 世界的 `quantumchamber_home_root` 票數恆為 0；不送 `m7.checking_root`；start 回傳時，flushed 已有 checked ARMING 的 M8 列，其 SourceFamilyRef＝CATALOG(B)。 |
| V03 | Windows GT | Dead Chamber：移除 A 的 registry 紀錄後，B 有電、門關、全員有藥效：比較器 0；沒有暫占、journal 或票；艙內有人關門時，`m8.dead_chamber` 恰一則。registry 不健康（注入 loadError）時，改送 `m7.entry_unverified` 恰一則。還原 A 紀錄作為正向對照：同一次刷新就出發。 |
| V04 | Windows GT＋JUnit | **M8 走廊**：四個朝向的 station1 POSITIVE 都是 25 格 HOME marker；current 實例其餘每扇完整側門都是一般 bulkhead，發佈後其 DoorKey 都在 ledger；沒有任何 ledger key 等於 `HomeDoorLayout.key(sid)`；`candidateDoor(HOME 門格)` 為 empty，`homeDoorAt(候選門格)` 為 empty；入口 overlay 全是 AIR；換頁後仍恰一扇 HOME 門，新實例的一般門照樣發佈。<br>**A 出發的走廊**：station1 POSITIVE 仍發佈為候選門，可以選定（D-9 只限 M8 列）。<br>**JUnit**：新幾何模式逐格比對；M7 HOME 模式與 legacy 的輸出 digest 不變。 |
| V05 | Windows GT | HOME 占住，下列子情境各自斷言：<br>(1) P1 點 HOME（SELECT_CHECK 票被擋住、不 FULL）→ P2 點一般門：FAIL、journal 不變、P2 收到 `m8.home_selecting` 恰一則；P2 點 HOME 也一樣。<br>(2) P1 自己點一般門：FAIL、不改選、占住不解除、P1 收到 `m7.checking_root`。<br>(3) 放票，A 為 LOW：P1 收到 `root_unpowered`，占住解除；P2 點一般門 → checked MEASURED＋SELECTED（SelectedBy＝P2）。<br>(4) 擋票到 200 tick：P1 收到 `check_timeout`，占住解除；P2 點一般門 → checked SELECTED。<br>(5) 受理後 P1 離開門（或 cohort 有人藥效失效）：FULL 時重驗失敗、占住解除，沒有 SELECTED。<br>(6) 占住期間 P2 喝牛奶：整組回 exact 當站，SELECT_CHECK 票釋放，列移除。<br>(7) 反向：P2 先點一般門 → P1 點 HOME 收到 FAIL 與「候選已鎖定。」。<br>(8) 同 tick 兩人點不同一般門：恰一筆 SELECTED。<br>(9) 占住期間 `/reload`：解除並釋票。 |
| V06 | Windows GT＋JUnit | 以當站為準：B 是 schema2 U，RootWorldSeed≠canonical，preset 為 amplified（canonical 為 normal）。<br>B 走廊的 NEW intent：same-seed 的 sourceRootWorldSeed＝B 的 seed，來源 snapshot NBT＝B 的 catalog TargetSettingsSnapshot；toggle 的目標 preset＝normal；random 的 GenerateStructures＝B 的值。<br>EXISTING pool 不含 B 的 UniverseId，也從不含 canonical；含一個另一座艙發現的宇宙。<br>`/reload` 之後點門，選中的候選與 reload 前 ledger 中的 entry 逐位元相同。 |
| V07 | Windows GT | B→NEW C 完整一趟：<br>全員回 B → COLLAPSING 的 Destination＝推導出的 C → C 已物化 → discovery 追加（firstObserver＝選門者）→ projection `(chamber, C)` 由 PENDING 變 COMPLETE → PREPARE 期間 B 門是 sealed 膜 → READY 時 B 比較器 15、B 門 passable，與 B Controller 互動收到 `m8.controller_passage` → 跨越者在 C 的同 XYZ、yaw、pitch，收到 `m5.arrived_new`；Crossed checked 之後才存 playerdata。<br>全程 A 的方塊與容器內容不變，A 比較器 11。沒跨越的人留在 B。到期後 CLOSE `EXPIRED`、收據 exact、列已移除、B 門開啟。 |
| V08 | Windows GT | EXISTING 回到已有同艙 COMPLETE 投影的 C：C 艙內有裝了物品的箱子、外殼缺一格 → 從 B 選 EXISTING C → READY 時箱子內容相同、外殼已修復、門開；收到 `m5.arrived_existing`；projection ledger 沒有新增 entry。 |
| V09 | Windows GT | 從 B 選 SOURCE：全員回 B → 當站閘門成立時，B 門改一般開門 → checkpoint → 列移除讀回 → `m5.collapsed`。allocation、catalog、discovery、projection 的檔案位元組都不變；沒有收據檔；B 的 latch 為假（M7 v1.6 A :436）。閘門不成立（B 斷電）時停在 WAITING、列不移除；恢復供電後，原參與者走出再走進艙，就收尾。<br>移除走 SOURCE 專用 finish 入口：同 tick 的 proof 用過即失效；以舊 proof 或錯 tick 呼叫被拒；以 `finishHomeReturn`、`terminateHome` 移除 SOURCE 列被拒。<br>**退避**：以 journal 寫出的故障注入讓移除持續被拒，兩種擇一或都做：(a) 每次 checked 寫出都在寫出前失敗，移除回 RESTORED；(b) 注入 `pendingRestartRequired`。在固定的 N ticks 內，`ChunkSaveCheckpoint.save` 的呼叫次數不超過依 200→12000 退避算出的上限，而不是每 tick 一次；同原因的 WARN 恰一則。（收據核對不能當這個 fixture：`receiptHold` 只擋本次寫出有變動的列，SessionRecoveryState:1193-1205；SOURCE 移除只刪掉 SOURCE 列，技術席第三次窄審 M-2。）<br>**重做**：門已改成一般開門之後，讓參與者全部離艙、當站斷電，再解除寫出故障。`pendingRestartRequired` 在 production 只能靠重啟解除，fixture 以測試 hook 解除（hook 由 plan 定）。退避期滿後完成移除（不要求供電與參與者在艙內），列移除、A 解除 BUSY。 |
| V10 | Windows GT | 未選定時回當站：喝牛奶、藥效到期、B 斷電、參與者離線後重新登入、重啟、走廊內死亡，全員都在 exact B（不是 A，也不是 spawn；死亡者重生後送回 B，掉落物在 B 艙內）；列已移除；A 不變。 |
| V11 | Windows GT＋Windows 原生（各一） | **正式操作 A→B→C→A**：不以 fixture 建列，真紅石供電、玩家親手關門、真點門、越過膜。<br>A 出發，選一般門到 B（M5）→ B 親手關門出發，點一般門越膜到 C，斷言 `m5.arrived_*` → C 的 Context＝CATALOG(C)，EXISTING pool 可含 B → C 親手關門出發，點 HOME，選定的列是 RecordVersion 2 → 越膜到 A 同 XYZ，斷言 `home_arrived`。<br>這一列是完成定義 (a) 的自動證明。 |
| V12 | Windows GT | 同艙一次一趟：B→C 旅程期間（ARMING 到 CLOSE 的每個狀態），A 的 start 回 REJECTED、A 比較器 11；同艙另一座投影 D 不出發，關門提示 `m7.chamber_busy`；生存玩家不能拆 A。列移除之後，A 可以出發。 |
| V13 | Windows GT | A 斷電、停用、結構不完整時：從 B 出發成功，一般門旅程完整走完。<br>另一組：P1 點 HOME，分別收到 `root_unpowered`、`root_disabled`、`root_invalid`，占住解除，之後 P2 點一般門 checked SELECTED。<br>A 未載入時，HOME 檢查以不超過 4 refs 載入 A，選定成功。 |
| V14 | Windows GT | Dead Chamber 時進行中的旅程：<br>(a) 已選一般門的列，移除 A 紀錄 → 照常 READY、跨越、收尾；<br>(b) 未選定的列，移除 A → 點 HOME 收到 `root_destroyed`；一般門可選，選了照常走完；<br>(c) 已選 HOME 的列 → M7 的 `ROOT_DESTROYED` CLOSE；<br>(d) (a)(b) 結束後，B 與 C 都不能出發（比較器 0）。 |
| V15 | Windows GT | 封存：<br>C 的 volume 與另一座艙的 COMPLETE 投影相交 → `PROJECTION_CONFLICT` 永久，沒有任何投影寫入，ERROR 恰一則；<br>C 的 catalog 為 DISABLED 時選 EXISTING → `EXISTING_INELIGIBLE` 永久；<br>PREPARE 中 B 的投影 ledger 被改成錯配 → `ENTRY_AUTHORITY_INVALID` 永久；<br>ProjectionWriter 故障 → `PROJECTION_FAILED`，邊緣觸發加退避重試後成功。<br>只有永久封存的一般門列時，A 停用＋LOW → A 為 OFF、可拆，B 仍是 COLLAPSE（11）。<br>**WAITING 中權威失效（UNIVERSE，[D-32]）**：已選 NEW 的列在 WAITING（原參與者都在艙外），把 B 的投影 ledger 改成錯配 → 列維持 WAITING、不封存；原參與者進艙（物理訊號 OK）→ 進入 PREPARE，同一段核對判出 SEALED(`ENTRY_AUTHORITY_INVALID`) 永久；目的端沒有推進（projection ledger 沒有本艙在目的地的新 entry），目的世界票已釋放，ERROR 恰一則；之後 A 停用＋LOW → A 為 OFF、可拆。<br>**SOURCE 權威失效（[D-32]）**：(1) 已選 SOURCE 的列，全員回 B 之前把 B 的投影 ledger 改成錯配 → 閘門成立時 SEALED(`ENTRY_AUTHORITY_INVALID`) 永久；列不移除、B 門依 5.6 關閉（門口有 entity 時一般開門）、ERROR 恰一則；A 停用＋LOW → A 為 OFF、可拆。(2) 只是技術等待（注入未確認的投影 ledger 寫入）時，不封存、不做任何收尾步驟；寫入確認之後照常收尾、列移除。(3) SEALED(`AUTHORITY_UNREADABLE`)：本 instance 自己封存的不重試；以開服集合的 fixture（比照 M7HomeDoorGameTests 的 AUTHORITY_UNREADABLE 重試案）讓權威恢復，原參與者不在艙內、B 斷電，當站已載入、結構合法時重試一次，列移除。<br>**重啟限定封存之後權威持續失效（[D-33]）**：一般門列（UNIVERSE，未開過通道）處於 SEALED(`AUTHORITY_UNREADABLE`)，再把 B 的投影 ledger 改成錯配；以開服集合的 fixture 模擬重啟，原參與者進艙（物理訊號 OK）→ checked SEALED→COLLAPSING → PREPARE 的權威核對改封為 SEALED(`ENTRY_AUTHORITY_INVALID`) 永久，ERROR 恰一則；之後 A 停用＋LOW → A 為 OFF、可拆。 |
| V16 | Windows 原生 | 新增的跨 JVM 列（名稱由 plan 定），各自具名斷言 reopen 的精確結果：<br>一般門選擇寫出結果不明，而正式檔已被替換（possiblyMoved）：crash 前 pending 期間其他人點門被拒（REJECTED）；重開時 strict 載入磁碟上的 SELECTED 列，旅程依已選一般門續行；<br>同上，但 crash 前先發生下一次原生存檔：該次存檔記 `JOURNAL_PENDING_EXACT_ATTEMPT_RESTART_REQUIRED`，之後同 instance 的 checked 提交都失敗；重開後同上一點；<br>HOME 選擇邊未確認；已選一般門的返還途中；已選一般門的 DORMANT 重啟後進艙續行；SOURCE 收尾的改門後、移除前，重開時原參與者都不在艙內、當站斷電，只要當站可載入、結構合法（權威正常），仍完成移除；RESOLVE 物化之後；PREPARE COMPLETE 之前；READY 時開服（RESTART_CLOSED）；曾 READY 的 AUTHORITY_UNREADABLE 恢復後 RESTART_CLOSED；B→C 的三個移動存檔窗口；一般門列的 CLOSE 縫隙（至少 before-close、after-door、after-publish、after-remove）；拆除 A 後已選一般門的列重啟續行。 |
| V17 | Windows GT＋JUnit | 舊資料：<br>M7 列（未選定 → 回 B；已選 HOME → M7 續行；CLOSE 待收尾 → M7 收尾）與舊候選列，在 M8 build 照原意完成；<br>含 RecordVersion 3 的 journal，被只認 RecordVersion 2 的 decoder 拒絕（JUnit fixture）；<br>M7 B 重試記號依 M7 規則清除。 |
| V18 | Windows GT | 未知 preset 的站：B 是 schema1 legacy U，canonical 為 flat。<br>B 走廊的 NEW key 一律不發佈、session 不失敗、沒有任何返還、WARN 恰一則；SOURCE 與 EXISTING 照常發佈；HOME 門可選並回到 A（[M7-N14] 細節 c）；之後重新出發不會被彈回。<br>新頁的 SOURCE、EXISTING 門在 NEW 退避期間照常發佈（退避只套在失敗的 key）。<br>**最壞情況**：同一站另加「EXISTING pool 為空、A 斷電」，走廊中可能沒有任何可選的一般門，HOME 也鎖住；此時藥效到期，全員回到 exact B，列移除，不會被困超過藥效時間；喝牛奶同樣回到 B。<br>A 出發的 M6:180 阻擋行為不變（既有 M6 案例）。 |
| V19 | JUnit | 預算：<br>接近 16 MiB 的 journal 中有 M8 列時，候選追加遇到 `CapacityExceeded` → 已提交的 key 不變、session 不失敗；兩種選擇、CLOSE、Crossed、封存在預留之內一定寫得進；一般門列與 HOME 列的單 SID 收據都能以有界 tracker 解碼。<br>**SEALED 一般門列與 M7 列共存**：journal 中有一般門列處於 SEALED（每一種 `ExploreSeal`），同一 journal 的 M7 列的返還、Crossed、CLOSE 寫入照常成功；`requireReserved` 除 `CapacityExceeded` 外不丟例外（技術席窄審 I-1）。<br>**耗時**（[D-24]）：滿載 fixture（4096 筆 NEW、25 人、64 租約）下，單一 M8 列的成長計算 ≤ 100 ms，而且成長計算的輸入列 ledger 至多一筆。<br>- 量法：暖機 5 次不計，再量 10 次取中位數。<br>- 計時範圍：代理列建立、峰值形狀列舉與量測、代理列基準量測、單 SID 收據的代理列檢查；**不含**整份 journal 的 `measure(wrapped)`，也不含逐列 decode。<br>- 採計：Windows 本機的 focused 與完整回歸，以及 CI `m7-validation (windows-latest, Windows)` job 中執行這個 JUnit 的步驟（放在既有的 `Scale` 段，或 plan 指定的段；新增段依第 17 節先問）。Ubuntu 照跑，不採計。 |
| V20 | Windows（既有全部 gate） | 回歸：A 出發（M4、M5、M6）與 M7 HOME（RecordVersion 2）的既有案例，依第 13 節處置後全部通過；`FamilyCapabilityVersion` 仍為 0；Nether／End 仍共用原版。 |
| V21 | Windows GT | 一般門列（UNIVERSE）的門與結案：<br>PREPARE 期間參與者關 B 門 → CLOSE `PARTICIPANT_CLOSED`（Phase PREPARE，DoorGoal `CLOSE_IF_CLEAR_ELSE_OPEN`），收據、移除；READY 期間同樣（Phase PASSAGE）；全員跨越 → `ALL_CROSSED`；READY 時 B 斷電 → `ENTRY_STOPPED`（Signal LOW），B 結構失效 → `ENTRY_STOPPED`（INVALID）。<br>擁有期間非參與者開關 B 門被拒、門不變、收到 `m7.chamber_busy`；期間外照一般門。<br>膜規則：門口有 entity 或艙內有非參與者時，下一個 tick 改一般開門。<br>每種 CLOSE 改門之前 B 的 latch 為真。<br>PREPARE 中 B 斷電 → 釋放目的票、門一般開門、WAITING；恢復供電後原參與者走出再走進就續行。<br>傳送失敗（注入 rollback）收到 `m7.transfer_failed`。 |
| V22 | JUnit | 寫出結果不明（7.4 情況二），以 journal 層的 fixture 注入：<br>(1) pending 期間，M8 列的選門與候選追加、M7 列的返還與 Crossed 都回 REJECTED，`admitHome` 回 REJECTED；<br>(2) 磁碟仍是舊權威：下一次寫出清掉 pending，之後照常寫出；<br>(3) 磁碟等於這次嘗試：下一次寫出丟 `JOURNAL_PENDING_EXACT_ATTEMPT_RESTART_REQUIRED`，`pendingRestartRequired` 為真，之後的寫出也都失敗；<br>(4) 以磁碟 bytes 重新 strict 載入，得到那次嘗試的列（M8 列的 SELECTED，或那一批候選）。 |

### 11.2 人工 smoke（執行前另獲代操作授權，[Q6]）

| ID | 內容 |
| --- | --- |
| H01 | 單人 A→B→（一般門）C：看到候選門與 HOME 門並存、膜、到達提示、同座標；重登與重啟後仍在實際存下的世界。 |
| H02 | 從 C 經 HOME 回 A：同座標、title、A 的容器內容不變。 |
| H03 | A 斷電時從 B 出發：沒有「正在檢查原艙…」；點 HOME 被鎖並說明原因；改走一般門照常。 |
| H04 | 兩人：一人點 HOME 時，另一人點一般門，看到「已有人在選回家門」；檢查失敗後可以再選。 |
| H05 | 拆除 A（創造模式）之後，B 不能出發，並提示原因。 |
| H06 | EXISTING 回到以前的站：艙內箱子內容保留。 |
| H07 | release JAR main-only，實跑一趟 B→C 與 C→A，不靠 testmod。 |
| H08 | 從 B 抽到 SOURCE（留在當站）：大家回到 B，B 門打開，看到「量子態塌縮。」。 |

### 11.3 完成門檻

照錄 M8 note「沿用 M7 的常駐規則」⑤：

> 完成定義（收斂裁示第 0 條）四件事：(a) 玩家能用正常操作（紅石、親手關門、點門、過膜）從 B（及之後各站）經一般門到下一個宇宙，並能從任一站經 HOME 門回到原艙 A，看得到提示；(b) 最終 code pin 的本機 Windows 完整 run-all 自然 `END ALL exit=0`，同 SHA CI 的 Windows 各 job 全 success；(c) 人工 smoke 有結果；(d) main ff-only 與 tag `m8`（實際執行仍各自另問）。不在這四件事裡的工作，除非是審查的 Critical／Important，一律不做。

- (a) 的自動證明是 V11（GT 與原生各一），人工證明是 H01、H02。
- 各片的門檻依 [R⑤]：
  - production 改動：具名 RED→GREEN、plan 列出的 mutation、focused、Windows 本機完整回歸自然 `END ALL exit=0`、同 SHA CI 的 Windows 各 job success；
  - 只改測試、腳本或文件：一席審查、定向驗證與 CI；
  - task 與整分支審查 C／I 清零、docs truth 齊全。

## 12. 修改範圍與 T4 檔

M7 的「T4 檔」以 [R⑥] 的清單為準。要改的逐檔寫理由；依 [R⑥]，plan 審查清零之後、實作之前，就這些檔問使用者一次。

| 檔（`src/main/java/dev/quantumchamber/` 底下） | 預計 | T4 檔 | 理由 |
| --- | --- | --- | --- |
| `collapse/HomeClosure.java` | **要改** | 是 | 一般門列（UNIVERSE）的終局（D-5）：`decide`（:164）、`participantClose`、`onEntryStopped`、開服 RESTART_CLOSED 的入口改用 `selected()`；封存原因的讀取 `:137`、`:203`、`:504` 改用 `sealIsUnreadable()`、`sealBlocksClose()`（7.1 封存原因讀取點表）；結案提示對一般門列改用 M5 的 key。不處理 SOURCE（5.2）。 |
| `collapse/HomeRootFence.java` | 預計不改 | 是 | **前提**：(1) `Home.Selection` 只代表 HOME；(2) 8 參數建構子＝沒有 Explore；(3) 選 HOME 時移除 Explore（D-2）；(4) M7 enum 不加值（D-23）。在這些前提下，`latchable`（:236-239）只收 `homeSelected()` 的列，`withStop`（:209-214）不會丟資料（技術席審查第 10 點）。實作中若前提不成立、需要修改，改之前先問。 |
| `collapse/HomeRootTickets.java` | 預計不改 | 是 | SELECT_CHECK 沿用；START_CHECK 不再被 production 使用，但保留 enum 與 API（M7 測試直接呼叫）。 |
| T4 testmod 檔（`M7HomeClosureGameTests`、`M7HomeClosurePhases`、`M7HomeChainPhases`、`M7HomeCloseWindowMixin`、`M7HomeFenceStartupProbe`、`M7HomeReceiptWindowMixin`、`M7NativeSaveFault`） | 預計不改 | 是 | 前提同 HomeRootFence：它們以 8 參數建構子建 M7 列、不經 startHome、不列舉 enum（技術席審查第 10 點，以 grep 確認）。M8 的新原生列若要複用故障注入，只讀使用；要改時先問。 |
| `persistence/HomeSessionRecord.java`、`HomeJournalCodec.java`、`HomeJournalBudget.java`、`HomeReceiptStore.java`（若需要）、`SessionJournalStore.java`、`SessionRecoveryState.java`、`SessionRecoveryManager.java`、`MeasuredWorldSaveCheckpoint.java` | 要改 | 否 | 7.1 的表示、複製點、謂詞、選定時間與封存原因的存取方法；RecordVersion 3、兩條選擇邊、validator；預算代理列與單 SID 收據檢查；raw strict、M6 intent validator；SOURCE 專用 finish 入口與 proof（5.2）。`ChunkSaveCheckpoint` 只呼叫、不改。 |
| `candidate/CandidateLedgerService.java`、`CandidateDoorInteraction.java`、`SourceFamilyRef.java`（只改註解） | 要改 | 否 | M8 列的候選提交 port、逐 key 的來源失敗不讓 session 失敗（D-20）、HOME key 排除（D-9）、HOME 占住期間拒絕並提示、選定失敗語意（D-21）、選定後的提示（D-28）。 |
| `corridor/CorridorPageManager.java`、`CorridorGeometry.java`、`CorridorRepositionService.java`、`HomeDoorLayout.java` | 要改 | 否 | M8 幾何模式（D-18、D-25）、M8 space 發佈候選、換頁、謂詞（7.1）。 |
| `superposition/SuperpositionSessionManager.java`、`SuperpositionSession.java` | 要改 | 否 | 同步出發（D-6）、Catalog context 凍結、HOME 占住、一般門選擇、謂詞與複製點、`permanentlySealedOnly`（D-14）。 |
| `chamber/ChamberPowerCoordinator.java`、`M7HomeFeedback.java`、`ChamberSessionGateway.java`（若需要） | 要改 | 否 | B 分支去掉 START_CHECK 的語意；新提示（D-16）；Dead Chamber 分流（D-26）。 |
| `collapse/HomePassage.java`、`HomeEndpointAuthority.java`、`CollapseService.java`、`DestinationResolver.java`、`PassageService.java`、`OriginDoors.java` | 要改 | 否 | 一般門分支與 SOURCE 收尾（D-4、D-5；收尾的 per-SID 退避與重做見 D-31；閘門與權威的分層、SOURCE 的封存與重試見 D-32）、抽出目的端共用元件（不寫 journal）、當站門擁有期間擴及一般門列（D-15）、registry 分類查詢（D-26）。 |
| `resources/assets/quantumchamber/lang/zh_tw.json`、`en_us.json` | 要改 | 否 | 提示（D-16）。 |
| `scripts/verification/`（inventory、gate、README）、`.github/workflows/build.yml` | 要改 | 否 | 新案納入 exact 集合。README 寫明兩件事：M7 build 不能開有 M8 列的存檔（7.2）；管理員說明「只有 UNIVERSE 一般門列與 HOME 列留單 SID 收據，SOURCE 與未選定返還不留」（第 14 節）。新增 CI 段、job 或分片，依第 17 節先問。 |

不新增相依，不改固定版本。

## 13. 會因 M8 失敗的既有測試與處理

通則：
- 移除或改寫的每一案都寫出承接它的案例或 V 編號。
- 「整列全等」只能換成下面寫明的精確替換；其他任何放寬，依 [R⑥] 先問使用者。
- 原生列減少、SelfTest 負控超過 1000 個或 120 秒，或要新增 CI job、分片、GameTest 段，都依 [R⑥] 在 plan 階段先問使用者。
- 依 [Q9] 移除 START_CHECK 相關案例，不算縮小驗收：被移除的是裁示取消的行為；M7 2026-12-01 第 2 題（M7 note :241）因 [Q9] 失去觸發點。

| 測試 | 失敗原因 | 處理與承接（依據） |
| --- | --- | --- |
| `M7HomeCorridorGameTests.home_entry_commits_superposition_with_entry_b`（:56；:83、:85-88） | M8 列會發佈候選；HOME 門點擊前後 journal 可能因候選追加而不同。 | 改斷言：候選已發佈、ledger 沒有 HOME key、HOME 門不走候選互動。:87 的 journal 全等換成：除 `Explore.CandidateLedger` 外全等，且 ledger 只含合法、非 HOME key 的 entry。承接 V04。（[Q1]、D-9） |
| `M7HomeCorridorGameTests.home_remap_builds_no_second_home_door`（:758；`assertSingleHomeDoor` :1584-1593、:787） | 一般 bulkhead 不再只有入口正門。 | 改成「恰一扇 HOME 門；一般 bulkhead＝入口正門∪M8 候選門」，並斷言新實例發佈候選。承接 V04。（[Q1]） |
| `M7HomeSelectGameTests.home_corridor_walls_never_produce_candidates`（:442） | 其餘門位不再是牆。 | 改名並改寫為「HOME 門格永不定位成候選；其餘門位是候選」；:467-469 的 entropy 與 discovery 位元組不變照留。承接 V04。（[Q1]、D-9） |
| `M7HomeEntryGameTests.entry_start_messages_follow_root_status`（:622） | 出發不再檢查 A。 | 改寫為「A 為 LOW／DISABLED／DESTROYED／INVALID 時都出發成功；點 HOME 時收到同一組原因」。承接 V02、V13。（[Q9]） |
| `M7HomeEntryGameTests.entry_start_check_rejection_waits_for_reclose`（:404） | START_CHECK 與它的 B 重試記號已移除。 | 移除。拒絕時不取票的部分由 V02 承接；選門檢查被拒後放開由 V05(3)、V13 承接；舊記號的清除由 V17 承接。（[Q9]） |
| `M7HomeEntryGameTests.entry_start_check_timeout_and_reload_wait_for_retrigger`（:492） | 同上。 | 移除。逾時放開由 V05(4) 承接，`/reload` 由 V05(9) 與既有 `M7HomeSelectGameTests.select_check_released_on_reload`（:331）承接。（[Q9]） |
| `M7HomeCorridorGameTests.start_check_released_on_reload_and_timeout`（:424） | 同上。 | 移除，承接同上一列。（[Q9]） |
| `M7HomeCorridorGameTests.home_start_cleanup_fault_after_checked_arming_keeps_runtime`（:506）、`unchecked_home_arming_cleanup_fault_keeps_lock_until_converged`（:541） | 故障注入在 START_CHECK 票的釋放。 | 故障點改到同步出發的 `finishProvisional`、`homeAbandons`＋`finishHomeAbandoned`（SSM:684-694、:718-740）；保留「checked ARMING 後不留沒有 runtime 的列」與「未確認收斂前保留鎖」兩個斷言。（[Q9]、D-6） |
| `M7HomeEntryGameTests.entry_low_cancels_staging_and_unselected_corridor`（:265），以及斷言 START_CHECK 或比較器 7 的位置（:127、:278、:295、:308、:417、:509） | 不再有「等 A FULL」的 STAGING；ARMING 仍是 7（推論）。 | :127、:278、:295、:308 改等 ARMING（7）並取代暫占斷言；:417、:509 隨所在案例移除。B 斷電取消 ARMING 與未選定走廊的斷言保留。（[Q9]、D-6） |
| `M7HomeEntryGameTests.entry_unverified_projection_stays_inert`（:84） | 「原艙不在」那段仍成立（[Q7]）；正向對照「開始 START_CHECK」不成立；提示 key 改了。 | 正向對照改成「還原 A 後同一次刷新就出發（7）」；原艙不在時的提示改斷言 `m8.dead_chamber`；其餘未核實情形斷言 `m7.entry_unverified`。承接 V03。（[Q7]、[Q9]、D-26） |
| `M7HomeEntryTripGameTests.formal_projection_trip_uses_real_controls`（:125） | 斷言真協調器開始 START_CHECK（7、STAGING）。 | 改寫為 V11 的 GT 版（正式操作 A→B→C→A），:125 改等 ARMING。（[Q9]、I-4） |
| `M7HomeEntryTripGameTests.root_stop_unlocks_only_after_checkpoint`（:214、:294、:320） | 斷言 START_CHECK、受理時設 B 重試記號、等 A 時比較器 7。 | 這三處改等 ARMING；「重新開關門後以新 SID 出發」的斷言保留（M7 v1.6 A latch 仍適用）。（[Q9]） |
| `M7HomeEntryTripGameTests.formal_a_and_b_reload_independently`（:352-368）、`entry_join_startup_and_stop_never_start_new_sid`（:505、:570） | 同上。 | 改等 ARMING；`/reload`、JOIN、開服與停服不另開 SID 的斷言保留。（[Q9]） |
| 原生 `formal-home-trip`（`M7HomeEntryPhases.java:99`、`:473`） | 正式入場改建 M8 列，沒有 START_CHECK。 | 改等 ARMING；HOME 回家的斷言保留。列數不變。另新增 V11 的原生版。（[Q9]、D-1） |
| 原生 transfer 族（`M7HomeTransferPhases.java:486`、`:572-573`）、`M7HomeCorridorPhases.java:418` 與 `corridor-*` 列、`b-reentry-after-enable` | 經 `startHome` 入場，改建 M8 列；前三列依賴 START_CHECK 的 A 供電 fixture。 | 逐列改寫預期：`startHome` 仍回 STAGING（推論：ARMING 已 checked）；A 供電 fixture 只在後續 HOME 選門時需要。列數不變；若必須減少，先問使用者（[R⑥]）。（[Q9]） |
| testmod 工具 `M7HomePassageSupport.holdStartCheck`（:674-680）、`HomeTicketFaultFixture`（:24、:63）、`M7HomeCorridorGameTests.HomeEntry.delayRootTicket`（:1255） | 擋的是 START_CHECK 票。 | 不再被出發路徑使用；仍需要的案例改擋 SELECT_CHECK 票（V05 的擋票）。不用的工具保留不刪，避免牽動其他案例。（[Q9]） |
| 其他經正式 B 入場的 M7 GameTest（Corridor、Select、Passage、HomeDoor、Entry、EntryTrip 各段） | 推論：入場改建 M8 列，斷言「整列全等」或「journal 全等」的，可能因候選追加而不同。選 HOME 之後，列變回 RecordVersion 2（D-2），以 8 參數建構子建期望值的案例不受影響。 | plan Step 0 逐案盤點；只允許第 1 列寫的精確替換（除 `Explore.CandidateLedger` 外全等，ledger 只含合法、非 HOME key 的 entry）。（[Q1]） |
| `M7HomeCorridorGameTests.legacy_candidate_append_cannot_spend_home_remap_reserve`（:923）與預算 JUnit（`M7HomeJournalTest` 等） | 推論：預留計算擴及 RecordVersion 3。只用 RecordVersion 2 fixture 的案例不受影響。 | 實作時逐案確認；受影響的依 D-13、D-24 改寫，新增 V19。 |
| JUnit `M7EntryCoordinatorTest` | v1.0 的 D-11 會讓 `EntryActions` 加方法；v1.1 已刪除。 | 預計不變。 |
| JUnit `M7HomeAttachActionTest`（:86）、`M7HomeJournalTest`（:264）、`M7SealReleasePredicateTest`（:74） | 會逐一列舉 `Seal`、`CloseReason`。 | 預計不變：M7 enum 不加值（D-23）。`M7HomeAttachActionTest` 另加一般門列的 attach 案例（V16）。 |
| `M5UniverseProjectionGameTests.projection_controllers_are_recognized_by_the_index_on_load_sync_and_block_added`（:565） | 預計不失敗：原艙查不到的投影仍 inert（[Q7]）。 | 不改。 |
| JUnit `M7HomeDoorLayoutTest`（:104） | 預計不失敗：M7 模式保留（D-18）。 | 不改，另加新模式的 JUnit（V04）。 |
| `scripts/verification/m7-inventory.json` 的 exact 集合 | 改名、移除與新增的案例都會讓集合守門失敗。 | 同步更新；新的 M8 類別與段依 D-17、第 17 節處理。 |

## 14. 不在範圍與已知限制

- **延到下一個 milestone**（[Q1]）：停用與拆除權限、離線參與者、原地重建艙、等待上限與狀態提示。M7 v1.6 E 有三處寫成屬於 M8，本文一律改為屬於下一個 milestone，取代這三處的「M8」字樣：
  - 「放 M8」四項（:520）；
  - 「解除後的封存列留在熱 journal；原地重建後抽到舊艙去過的宇宙，可能再次封存（D 節，原地重建屬 M8）。」（:525）；
  - 「解除佔地的動作是移除 Controller，沿既有規則只限創造模式（權限屬 M8）。」（:527）。
- **M7 技術債表**的項目不在 M8 範圍，除非 M8 的審查判為 Critical／Important。
- **沿用的已知行為**（M7 v1.6 E）：PREPARE 無限等待、投影清空容器、不調整 Y；未選門就被系統整組送回艙內之後，可能立刻再出發。
- **候選無法產生的站**：持續性的 NEW 來源失敗（例如 schema1 legacy U 當站，而 canonical 是 flat 或自訂 preset）會讓該站永遠沒有 NEW 類的門，只剩 SOURCE、EXISTING 與 HOME。未發佈的門點了沒有反應（D-20）。
- **最壞情況：走廊沒有可選的一般門**（controller 決定照實寫）：持續性的 NEW 失敗、EXISTING pool 為空（EXISTING bucket 會改成 NEW），而且 A 斷電、停用或結構不完整，使 HOME 也鎖住時，只剩約 5% 的 SOURCE 門可能出現。容量到 4096 筆之後，則完全沒有新門。這時玩家只能喝牛奶，或等藥效到期回當站；不會被困超過藥效時間（V18）。
- **寫出結果不明的窗口**（7.4 情況二，M5、M7 既有機制）：
  - pending 期間，全服的 HOME 類提交與新出發都會被拒，點門要等下一次寫出之後再點。下一次寫出由 autosave、`/save-all`、停服，或任何呼叫 `ChunkSaveCheckpoint.save` 的路徑觸發；recovery 的退避重試只在有待確認的 roll-forward 時才寫出；pending 期間舊列的返還寫入會被 `requireRoom` 擋下，不會觸發核對（7.4 情況二第 3 點）。所以這段凍結最長約一個 autosave 間隔（推論）；
  - 若那次嘗試已落盤，本 instance 從此停寫 journal，所有旅程（含 M7 列與舊候選列）的 checked 提交都失敗，直到重啟；重開時採用磁碟上的列，也就是那次回報失敗的選擇。
  - M8 讓 checked 寫入變多，遇到這種事件的機會也跟著增加（推論）。
- **收據**：只有 UNIVERSE 一般門列與 HOME 列在 `<save>/data/quantumchamber_home_receipts/` 留單 SID 收據；SOURCE 與未選定返還不留（M5 的 A 出發本來就沒有收據）。README 的管理員說明要寫明。
- **宇宙數量**：連續旅程讓宇宙數量成長更快。每個 NEW 都是開服時就物化的 `EAGER_ENABLED` 宇宙，allocation 上限 16384；沒有世界池卸載（M5§2）。
- **Dead Chamber 的保護**：投影索引退化模式下，Dead Chamber 的投影不受保護（M5§9.3 的已知缺口原樣）。
- **永久封存的投影端**仍是 COLLAPSE，不能再從那座投影出發（M7 v1.6 E 原樣）。
- **不能降版**：有 M8 列的存檔不能用 M7 build 開（7.2）。
- **地形相符的前提**：same-seed 與 toggle 的「地形相符」，以兩端 datapack 與 mod 配置相同為前提（M6:158 的 SHALLOW_V1 限制）。
- **HOME 占住**最多約 10 秒，這段時間其他人不能選門（[Q8] 選項說明）。
- **選定後的走廊**：重啟之前，點任何門都收到「候選已鎖定。」（D-28，只限 M8 space）；重啟之後，space 依版本重建，不建 current mapping，實體上的候選門點了沒有反應（D-25）。
- **A 在旅程中被拆除**，實務上只會經由指令、創造模式或 M7 v1.6 D 的解除路徑發生；一般玩家受 M7 [R3] 保護（推論）。
- **M7 HOME 列的重啟限定封存**：M7 HOME 列本身的 SEALED(`AUTHORITY_UNREADABLE`)，在當站權威持續失效時不會轉成永久原因（M7 `unreadableRetry`，HomePassage:1039-1045），整座艙會一直 BUSY、沒有解除路徑（推論）。這是 M7 已出貨的行為，不在 M8 範圍；M8 一般門列依 D-33 處理。
- **曾 READY 的一般門列**：曾 READY 之後因 `AUTHORITY_UNREADABLE` 封存的 UNIVERSE 一般門列，要在開服當下已是這種封存、而且當站權威核對為 VALID 時，才由 HomeClosure 以 RESTART_CLOSED 收尾（M7§9.2；HomeClosure:131-143、:175-176、:231-246、:500-505）。在本 instance 才封存的列，即使當站在本 instance 恢復，也要等下次開服。當站權威持續失效時，整座艙會一直 BUSY、沒有解除路徑（推論）。開服核對不是 VALID 就不結案；只有替當站取了收尾票的情況才會退避並在上限記 ERROR（HomeClosure:235-243、:489-497）。這與 M7 HOME 列曾 READY 之後的行為相同；D-33 只處理沒開過通道的重試，不涵蓋這一種（controller 的決定：列為已知限制，不另設計）。

## 15. 取代與補充的既有條款

| 條款 | 處置 |
| --- | --- |
| M4§5 :118-122（pool 排除來源 UniverseId） | 補充：首次實際生效。 |
| M4§6 :137-142（只允許 vanilla Origin，CATALOG 只保留 codec） | 取代：投影出發的 context 使用 CATALOG。 |
| M4§8 :197（ledger append-only）、:199（ledger 單調增長、remove→reinsert 防護） | 取代，**只限 RecordVersion 3 列的一般門選定邊**：在 SUPERPOSITION→MEASURED＋SELECTED 的同一筆寫入，縮成被選中的一筆；其餘時候仍只增；remove→reinsert 防護以 7.3 的 validator 邊界保留。舊候選列不變。 |
| M4§8 :201（超過容量上限必 fail session） | 取代「必fail session並走安全返還」，只限 M8 列：之後的門不發佈，session 不失敗（D-27）。「不得丟舊candidate或循環使用DoorKey」照舊。舊候選列不變。 |
| M4§9 :218（「Flush／readback失敗時不得使用in-memory candidate；session標記failure並安全RETURNING。」） | 取代後半，只限 M8 列：該批不發佈、session 不失敗、只對失敗的 key 退避重試（D-20、7.4）。前半（不得使用 in-memory candidate）照舊。舊候選列不變。 |
| M5§2 :46（投影艙是 inert、activation 只收 vanilla Origin） | 取代：已核實的投影可以出發，Dead Chamber 除外。 |
| M5§2 :48（「不覆寫或刪除 M4 receipt 的 context、ledger、selection」） | 維持：M8 列的收據在選定邊產生，之後不再改寫或刪除；這條硬界線源自 M5 第一切片（D-3）。 |
| M5§7.1、§7.3（含 :449 的 PREPARE 閘門）、§7.4、§10、§11.1、§11.2 | 補充：一般門列的來源艙＝當站；閘門去掉 Origin enabled（投影艙沒有這個開關）；當站門依 M7 v1.6 B。閘門照 M5 不含權威；當站權威在閘門之後依 M7 的分層核對，持續失效就封存，SOURCE 也一樣（§7.4 的 fast path 在當站多一步權威核對，5.1、5.2、D-32）。 |
| M5§9.3 :575（Origin 拆除後的 Dead Chamber） | 維持，並明定「拆除當下已在進行的一般門旅程照常走完」（[Q7]）。 |
| M6:64、M6:197（現成 U 作為來源） | 補充：首次實際生效。 |
| M6:180（未知來源 preset 的持續供電拒絕） | A 出發維持不變；M8 列不套用，改為該站不發佈 NEW 類門（D-20、D-11）。 |
| M7§1 第 7 題、§2 :43、:44、:53、:55 | 取代：投影走廊有一般門；出發不檢查 A；做 A→B→C；TravelCapabilityVersion 2 表示可走一般門。 |
| M7§3 :63（B 走廊不提供 SOURCE） | 取代：SOURCE＝留在當站。 |
| M7§3 :68、:69、:73 | 維持：舊建構子仍不收動態端點；HOME 選擇本身仍不進 CandidateResolver、不呼叫 DestinationResolver。 |
| M7§4.1 第 4 步後半、第 5 步 | 取代：不取 START_CHECK 票（第 2 節）。 |
| M7§4.2 :95、:96 | 取代：其餘門位是候選門，會背景發佈候選。:94、:97 維持。 |
| M7§5.1、§5.2 | 補充：新增 RecordVersion 3（第 7 節）；RecordVersion 2 不變。 |
| M7§5.2 :159（travel capability 等從 ARMING 即不可變） | 補充：M8 列在 HOME 選擇邊破例，TravelCapabilityVersion 由 2 改為 1，並移除 Explore（D-2）。 |
| M7§6 :182（B 占位後才加票、等待）、§7 :194、:198（START_CHECK 與其逾時拒絕） | 取代：出發不取 START_CHECK 票、不等待；SELECT_CHECK 的部分不變。 |
| M7§6 :186（只有 checked 終局，或未選定 RETURNING 完整返還後才釋放）、§5.3 :172（固定的 CLOSE 交接） | 補充第三條釋放路徑：Destination＝SOURCE 的一般門列，以 5.2 的「改門 → checkpoint → SOURCE 專用 finish 入口移除」釋放，不經 CloseIntent 與收據。 |
| M7 v1.6 A :436（不上鎖：……SOURCE fast path） | 維持，並擴及當站的 SOURCE（5.2）。 |
| M7 v1.6 A 事件 4、v1.6 B、C、D | 補充：擴及 UNIVERSE 一般門列（5.4、5.5、5.6）。v1.6 D 的解除路徑另擴及 SOURCE 列的永久封存（5.2、D-32）。 |
| M7§9.2 :269（AUTHORITY_UNREADABLE 重啟後每 instance 一次驗證）與其實作 `unreadableRetry` 的 HomePassage:1039-1045（權威非 VALID 就用掉這次、維持 SEALED） | 只限 M8 一般門列，取代「非 VALID 就維持封存」：重啟限定封存的重試只因技術等待不提交；VALID 或持續失效都回到 COLLAPSING，持續失效再改封為永久原因（5.6、5.2、D-33）。每 instance 一次、曾 READY 不重開照舊。M7 列不變（第 14 節）。 |
| M7 2026-12-01 第 2 題（原艙檢查被拒「要玩家重新開關門才重試」，M7 note :241） | 因 [Q9] 不再有觸發點；既有記號照 M7 規則清除（7.8）。 |
| M7§11 V03（B 啟動時的 A 檢查部分）、V08（「其他頁／位置是牆且無candidate追加」）、H02（「A預先OFF拒B啟動」） | 由本文 V02、V04、V13、H03 取代對應部分。M7 V02（B 本身的核實）不變。 |
| M7§9.2 :258 第一列 | 取代：A 在出發前 OFF 不拒絕出發，只鎖 HOME。 |
| M7§12 :362 | 由本文取代。 |
| M7 v1.6 E 的三處「M8」字樣（:520、:525、:527） | 改為下一個 milestone（第 14 節）。 |
| M7 note 14a「原艙不在」 | 依 [Q7] 改讀：A 被拆除＝Dead Chamber，不適用「只鎖回家門」。 |

## 16. controller 讀法與決定（待使用者知悉）

以下是 controller 的讀法或決定，不是使用者裁示，會在下次回報時告知使用者：

1. **D-8**：A 被拆除時，走廊中尚未選門的列照常；HOME 鎖住，一般門可選並走完。依據是第 7 題所選選項說明，見 D-8。
2. **D-2**：選 HOME 之後，該列在資料上變回 M7 列；travel capability 從 2 改回 1，是 M7§5.2 :159 的窄例外。
3. **D-3**：在 M8 列的一般門選定邊，取代 M4 的 ledger append-only：只保留被選中的候選，之後不再改寫或刪除。舊候選列（A 出發）不受影響。M5 第一切片的硬界線「不覆寫或刪除 M4 receipt」照舊成立。
4. **D-20、D-21、D-27**（controller 決定）：M8 列的候選無法產生或寫入、超過容量，或一般門選定沒有寫成時，都不讓 session 失敗、不整組返還：門不發佈、可以再點。A 出發不變。依據分開寫：
   - D-20 對持續性的 NEW 來源失敗：[M7-N14] 細節 c「任何宇宙裡、由這座艙產生的投影艙都能回家」。若讓 session 失敗，未知 preset 的站每一趟都在點到 HOME 前被彈回。
   - D-20 的暫時性寫入失敗、D-27 的容量上限：與 HOME 選定一致、不把人彈回。這兩種情況讓 session 失敗不會讓人回不了家，所以不引用細節 c。
   - D-21：比照 M7 HOME 選定失敗。
   - D-27 取代 M4§8 :201 的「必fail session並走安全返還」，丟舊候選與循環使用 DoorKey 照舊不做。
   - 最壞情況（第 14 節）：走廊可能沒有可選的一般門；HOME 也鎖住時，只能喝牛奶或等藥效到期回當站。
5. **D-11**：v1.0 的當站阻擋欄位已刪除；未知 preset 的站只是沒有 NEW 類門。
6. **D-10**：HOME 占住期間，其他人點 HOME 門改送「已有人在選回家門」；M7 原本是靜默 FAIL（SSM:1064）。
7. **D-29**：HOME 占住期間，原點門者點一般門，不改選，送「正在檢查原艙…」。
8. **D-16、D-30 的字句**（controller 撰寫）：
   - `m8.home_selecting`「已有人在選回家門」（字句取自第 8 題選項說明）；
   - `m8.dead_chamber`「原艙已拆除，這座投影艙不能再出發。」；
   - `m8.controller_passage`「艙體的量子通道已開啟，這座艙維持封鎖。」；
   - `m8.select_failed`「選門沒有完成，請稍後再點一次門。」；
   - `m7.entry_unverified` 改成「無法確認這座投影艙的身分，不能出發。」；
   - 一般門的傳送失敗沿用 `m7.transfer_failed`「傳送失敗，你仍在投影艙。」。
9. **D-15**：M5 原艙「艙內非參與者開門讓他離開」的分支不用在當站，沿 M7 v1.6 B。
10. **D-24**：V19 的耗時上限是 100 ms（controller 提的數值）；之後不得放寬，要放寬先問使用者。
11. **D-5 的 SOURCE 收尾**（controller 決定）：
    - 次序：先改門與 checkpoint 再移除，比照 M7§5.3；內容與 M5 的 SOURCE fast path 一致，次序不同。
    - 開服或重啟後的重做，以及本 instance 改過門之後的重試，只看已載入、結構合法，不要求原參與者在艙內，也不要求即時供電，避免艙等人或玩家拆掉紅石時一直 BUSY（D-31）。
    - 收尾的每個失敗點記一次 per-SID 退避（200→12000 ticks），WARN 去重，比照 `HomeClosure.converge`（D-31）。
    - SOURCE 結束的旅程不留單 SID 收據，README 的管理員說明會寫明。
12. **D-28**：選定後點門收到「候選已鎖定。」只限 M8 space、重啟之前；純 M7 走廊維持 M7 的靜默 FAIL。
13. **D-32 閘門與權威分層、SOURCE 的封存**（controller 決定）：
    - 當站閘門只看物理訊號，權威在閘門之後核對：技術等待就等，持續失效就封存。UNIVERSE 一般門列與 SOURCE 列都一樣，與 M7 HOME 一致。
    - SOURCE 列因此可能封存。永久封存時整座艙仍佔住，要以 M7 v1.6 D 的方式（A 停用＋LOW）解除 A 的佔地，與 UNIVERSE 一般門列相同。
    - **起草讀法**（controller 已採用，2026-12-07）：SOURCE 列的 AUTHORITY_UNREADABLE 重啟後重試，不要求原參與者進艙，也不要求供電（5.2），理由與 D-31 的重做相同。UNIVERSE 一般門列與 M7 HOME 的這種重試，則要原參與者由艙外進艙的邊緣觸發。
14. **D-33 重啟限定封存的重試**（controller 決定）：M8 一般門列的重啟限定封存，重試時只因技術等待不提交；當站權威持續失效時也回到 COLLAPSING，再改封為永久原因，可走 M7 v1.6 D 解除。M7 HOME 列照舊，在同樣情況下會一直 BUSY，列在第 14 節的已知限制。

## 17. 待使用者裁示

**新的玩法問題：無。** [Q1]～[Q10] 與 M7 的裁示已涵蓋第 1～6 節的玩家可見行為。規格席審查列的兩題「可選確認」（D-8、D-3），由第 16 節第 1、3 點讓使用者知悉，不另列為待裁示。

下列是 [R⑥] 規定要問、現在還不能問的事，由 plan 階段處理：

1. **T4 檔 `HomeClosure.java` 的修改**（第 12 節，D-5）：plan 審查清零之後、實作之前，問使用者一次。若實作中發現 `HomeRootFence.java`、`HomeRootTickets.java` 或 T4 testmod 檔的前提不成立而需要修改，改之前先問。
2. **M8 GameTest 的 CI 段**（D-17）：V02～V22 預估新增 30～40 個 Windows GameTest（controller 粗估，plan 以實際案數重算）。M7 最後一次結案 CI（46702435007）各段實測是 134～300 秒，T6 期間最高到 400 秒（AGENTS 紀錄）；放進既有段，可能超過約 450 秒的回報線。是否加段、加幾段，由 plan 估算後問使用者；問之前不加段。
3. **原生列與 SelfTest**：V11、V16 新增的原生列（約 15 列），若使單份 SelfTest 負控超過 1000 個或 120 秒（使用者 2026-11-19 所選的上限），或需要新增 `m7-home-native` 的 CI job 或分片，依 [R⑥] 先問使用者。M7 結案時，單份負控是 632 個（65 列）。
4. **既有原生列**：第 13 節的改寫若必須減少列數，屬縮小驗收，先問使用者。

## 勘誤（2026-12-07，使用者已同意，已生效）

plan 初稿的審查發現第 13 節有一處與 [Q7] 矛盾、多處漏列。依 [R⑥]，改 spec 要問使用者；使用者 2026-12-07 選「同意這節勘誤（建議）」（題目與選項說明原文見 M8 note「plan 採用與使用者裁示（2026-12-07）」節第 5 題）。為了不讓既有行號位移，第 13 節本文不改；第 13 節以本節為準。

### E-1　`entry_start_messages_follow_root_status`（:622）的 DESTROYED 子情境

- 第 13 節原文：「改寫為「A 為 LOW／DISABLED／DESTROYED／INVALID 時都出發成功；點 HOME 時收到同一組原因」。」
- 這個 M7 案的 DESTROYED 子情境，是移除 A 的 chamber registry 紀錄（`M7HomeEntryGameTests.java` :642 的 `root::removeRecord`）。依 M8 note 第 7 題所選選項說明「A 被拆除後，這座艙所有投影都不能再出發」，以及第 6 節與 V03，這時出發必須被拒。照第 13 節原文改寫，會寫出與 V03 相反的斷言。
- 勘誤：LOW、DISABLED、INVALID_STRUCTURE 三個子情境照第 13 節原文（出發成功；點 HOME 時收到原因）。DESTROYED 子情境改為斷言 Dead Chamber 拒絕出發：比較器 0、沒有暫占、journal 或票，送 `m8.dead_chamber`；承接 V03。

### E-2　第 13 節漏列、依賴 START_CHECK、暫占或 STAGING 的既有案例

以 grep（`provisionalSid|holdStartCheck|delayRootTicket|cancelOwnStart|START_CHECK|StartResult.STAGING|ownEntryStaging`）掃 testmod、JUnit、production 與原生 phase 檔，下列案例第 13 節沒有列。依 [Q9] 處理如下。

共同前提（推論）：同步出發成功時，`startHome` 照 A 的 `startClaimed`（SSM:1394-1402）回 `StartResult.STAGING`；被拒回 `REJECTED`。暫占在回傳之前就釋放（`start` 的 `finally cancelProvisional`，SSM:1355-1357），只有 ARMING 寫出結果不明時依 2.2 保留。所以「受理之後讀暫占 SID」的地方改讀 journal 列的 SID；`StartResult` 與比較器的對應不變。

| 案例 | 處理 |
| --- | --- |
| `M7HomeEntryGameTests.entry_start_messages_follow_root_status`（:622）的 TIMEOUT、RELOAD 與 START_CHECK 票讀取故障三個子情境（`startAttempt` :658、`leaseFaultAttempt` :728、`failStartCheckRead` :748） | 移除：測的是已取消的出發檢查。選門檢查的逾時與 `/reload` 由 V05(4)、V05(9) 承接。未核實投影的子情境（`unverifiedAttempts` :697）保留，提示改斷言 `m7.entry_unverified`。 |
| `M7HomeEntryGameTests.entry_busy_elsewhere_shows_eleven_and_never_starts`（:223） | 精確替換：另一端的 SID 改讀 journal 列；比較器 11 與不出發的斷言保留。 |
| `M7HomeEntryGameTests.entry_closure_latches_b_until_player_recloses`（:328） | 精確替換：解鎖之後的新 SID 改讀 journal 列（:379-383）；比較器 7、B 斷電取消與 latch 的各項斷言保留。 |
| `M7HomeEntryGameTests.reloadB`（:449） | 只被第 13 節已移除的 `entry_start_check_rejection_waits_for_reclose`（:404）呼叫（:437），隨該案一併移除。 |
| `M7HomeEntryGameTests.door_close_paths_keep_origin_flag_and_survive_callback_failure`（:556） | 語意改寫：移除每次出發的「正在檢查原艙…」與 START_CHECK 票讀取故障；關門路徑與 callback 失敗不影響的斷言保留。B 的重試記號 M8 不再設定（7.8），改斷言它維持 false。 |
| `M7HomeEntryGameTests.door_close_tells_chamber_busy_only_when_other_end_busy`（:884） | 語意改寫：「B 自己的 STAGING（比較器 7）並擋住 START_CHECK 票」改成 B 自己的 ARMING 或走廊中；`m7.chamber_busy` 只在另一端忙時送出的斷言保留。 |
| `M7HomeEntryTripGameTests` 的 `closeB`（:119）中 :127「受理之後 B 的重試記號為真」 | 移除這一句（M8 不再設定，7.8）；:125 照第 13 節改等 ARMING。 |
| `M7HomeCorridorGameTests.HomeEntry.cancelOwnStart`（:1250） | 語意改寫：改以正式取消（全員返還當站）結束自己的出發；呼叫它的案例斷言不變。 |
| `M7HomeSelectGameTests.home_arming_quarantined_keeps_lock_until_converged`（:993）、`home_arming_rejected_before_write_releases_at_once`（:1040） | 語意改寫：注入點改到同步出發中的 `admitHome`；「收斂或被拒時解除暫占與 reservation、不再 busy」的斷言保留；START_CHECK 票的斷言改成 A 的 `quantumchamber_home_root` 票數恆為 0。 |
| 原生 `M7HomeEntryPhases` reopen 的新 SID（:768-789） | 精確替換：新 SID 改讀 journal 列；「沒有玩家親手重新關門不得開新 SID」的斷言保留。列數不變。 |

## 修訂（2026-12-08；標 [C*] 的內容與 E-3～E-6 的勘誤句是使用者裁示，其餘是 controller 決定）

來源是 M8 note「使用者裁示：投影艙出現時的粒子與佔位致死（2026-12-08）」節照錄的使用者原話與作答：
- `[C1]`：死者的物品；
- `[C2]`：沒有預警；
- `[C3]`：時機，M8 內、T12 之後；
- `[C4]`：4 處字句，第 (1)～(4) 題；
- `[C5]`：創造與旁觀也會死；先做粒子，音效以後再加。

**標了 `[C*]` 的那一點，只有它的玩法結論是使用者裁示**，也就是：
- 投影艙第一次出現時，站在那個位置的玩家會死，不分模式；
- 死者的物品照一般死亡掉落，可以撿回；
- 原本就在範圍內的物品與生物直接消失；
- 沒有預警；
- 只做粒子，音效以後再加；
- 從原艙與從投影艙出發都套用。

同一點裡的範圍、位置、數量、次序與實作方式，以及沒有標 `[C*]` 的內容，都是 controller 的讀法或決定。E-3～E-6 的勘誤句是使用者裁示；E-3 的「理由（controller 的說明）」，以及 E-4～E-6 下面標明「controller 的讀法」的那幾行，都不是。controller 的讀法或決定包括：
- 等 entity storage；
- 重做與修復照舊等人、不致死；
- 其他旅程的參與者沒有例外；
- 把「生物和物品」讀成所有非玩家實體；
- 游標與合成格的處理、把死者的東西移進 interior；
- 粒子的位置與 32 格；
- INFO 紀錄、補存死者；
- 死亡訊息的字句；
- D-34～D-37；
- E-3 的「理由（controller 的說明）」，以及 E-4～E-6 下面標明「controller 的讀法」的那幾行。

第 1～16 節與本節不同的地方，以本節為準；為了不讓既有行號位移，本文不改。

### R-1　投影艙第一次出現

從原艙出發（M5）與從投影艙出發（M8）都適用 [C3]。以下的「範圍」指目的世界的 7×7×7。

1. **第一次出現的定義**：第一次寫入（FIRST_WRITE）使投影 Controller 的位置從沒有 Controller 變成有 Controller，就是第一次出現。只看方塊，不看 projection ledger 是新寫的還是既有的 PENDING（[D-34]）。
2. **沒有預警** [C2]：不先發粒子、聲音或提示，也不等人離開。
3. **等 entity storage**：第一次寫入（FIRST_WRITE），而且寫入之前 Controller 不在時，PENDING 確認之後、寫第一格之前，預載範圍內每個 chunk 的 entity storage 都要已載入；還沒載入就下一個 tick 再試，併入 M5§9.1 的 600 ticks WARN。等待期間不寫方塊、不致死、不移除，參與者可以依 5.4（M5§7.3）關門結束。
4. **次序**：第 1～5 步在同一個 server tick 完成；第 6 步從同一個 tick 開始，等待的規則照 M5§9.2。
   1. 寫方塊。
   2. 移除範圍內的非玩家實體。
   3. 範圍內的玩家死亡。每處理完一人，只要他已經死亡，就記入死者名單；即使傷害的呼叫在他死後才丟出例外，也照樣記入。他死後，再收起他開著的畫面：游標與合成格裡的物品照原版死者的規則掉出。
   4. 把致死之後新出現的非玩家實體移進艙內。
   5. 粒子。
   6. 照 M5§9.2 再驗、原生 checkpoint、COMPLETE。checkpoint 成功之後，立刻存下死者名單上目前在線的人的 playerdata（[D-36]）：先取出名單並清空，再逐人存；存檔失敗只記 WARN，不重試。
5. **玩家** [C5]：bbox 與範圍相交、還活著的玩家全部死亡，**不分模式，包含創造與旁觀**（[D-35]）。
   - 不死圖騰、護甲、抗性、剛重生或剛登入的無敵時間、跨維度傳送尚未確認，都擋不住。騎乘中、睡覺中也一樣。
   - 只碰到邊界、沒有進入範圍的不算。
   - 旁觀者附身在別的實體上時，看他自己的 bbox（附身期間他的座標就是對象的座標）。
   - 正在其他旅程裡的參與者沒有例外。死後依該旅程既有的規則處理：已返還或已跨越的，列不變；還沒返還的，重生之後再送回（第 6 節「死亡」）。
   - 死亡訊息 `death.attack.quantumchamber.projection`：「%1$s 被憑空出現的投影艙壓死了」（D-35；字句由 controller 撰寫）。
6. **死者的物品** [C1]：照原版死亡掉落，落在投影艙 interior 內，可以進去撿。
   - 致死之後新出現的非玩家實體，不論死在哪裡，一律移進 interior、速度歸零。這包括死亡掉落物、經驗球、肩上的鸚鵡，以及收起畫面時掉出的游標與合成格物品。
   - 下列都照原版與 M6，只是時間提前、位置在 interior：
     - `keepInventory`、消失詛咒、旁觀者不掉落背包、拾取延遲、5 分鐘消失、重生地點、重生後的模式；
     - 游標與合成格的物品：照原版死者的規則一律掉出，旁觀者與 `keepInventory` 時也一樣。
7. **非玩家實體** [C1]：bbox 與範圍相交的全部移除，不掉落、沒有死亡訊息。
   - 移除時新產生的實體也一併移除，例如正在死亡的大史萊姆分裂出的小史萊姆。
   - 跨在邊界上的載具，內容也不掉落。
   - 範圍包括原本就在地上的物品、經驗球、生物、載具與載具裡的物品、畫、物品展示框、盔甲座、展示實體，以及其他模組的實體。
8. **粒子** [C5]：第一次出現時發一次，位置在艙體六個面的外側；同一個世界 32 格內的玩家看得到，並尊重玩家的粒子設定。沒有人死也照發。**這次不加聲音，音效留給以後**；特效集中在一個方法（[D-37]）。特效失敗不影響流程。
9. **只有一次**：下列情況不等 entity storage、不致死、不移除實體、不發粒子；而且照 M5§9.2 原規則，不把方塊寫在非旁觀玩家身上，有人就等：
   - 重做：ledger 是 PENDING，而 Controller 已在。包括寫入、驗證或 checkpoint 失敗後的重試，以及當機重啟之後；
   - 修復：ledger 是 COMPLETE，也就是再次造訪。
10. **紀錄**：有人死亡或有實體被移除時，伺服器記一則 INFO，帶 session、艙、目的宇宙、選門者、死者與移除數。

重啟與崩潰（補第 9 節「COLLAPSING：WAITING 或 PREPARE」列）：

| 停在哪裡 | 重啟或重試之後 |
| --- | --- |
| PENDING 已確認、還沒有 Controller | 還沒出現過：照第一次出現處理，當時在範圍內的人會死 |
| 已致死、checkpoint 之前當機 | 世界退回出現之前，同上一列：之後會再出現一次，那時在範圍內的人會死 |
| PENDING、Controller 已存下或仍在記憶體 | 重做，不致死 |
| 成功路徑：checkpoint 成功、死者的 playerdata 還沒存下 | 死者以上一次存下的資料登入，掉落物也在艙內：多一份，不會遺失。<br>- 專用伺服器與區網的非主機玩家，這段窗口只在同一個 tick 之內；<br>- 單人與區網的主機玩家，要到下一次世界存檔（R-5）；<br>- 上一次存下的位置在外殼裡時，見 R-5「離線玩家」。 |
| 失敗路徑：第 1～5 步之後封存，到重試成功之前 | 死者名單只在記憶體，不持久化；session 終局或伺服器重啟時丟棄，交給原版存檔。<br>- 原版的登出、autosave、停服會先存死者、後存世界；<br>- 有兩種情況會先存下 C 的方塊與掉落物、卻沒有存死者，這時當機會多一份：本次 checkpoint 已經寫出、之後驗證才失敗；或是這段期間別的旅程做了 checkpoint；<br>- 世界存不下時（例如 checkpoint 失敗的原因正是該 region 寫不進去），或死者重生並登出之後、下次世界存檔之前當機，掉落物會隨世界退回而遺失。這和原版「死後登出再當機」相同。 |
| COMPLETE | 修復，不致死 |

### R-2　技術決定（接第 8 節）

| ID | 決定 | 理由 |
| --- | --- | --- |
| D-34 | 以「Controller 從沒有變成有」判定第一次出現，不加存檔欄位。處置放在 `DestinationPreparer` 呼叫的新類別 `ProjectionArrival`；`ProjectionWriter` 仍只寫方塊。 | Controller 與艙體的方塊在同一次存檔寫出，當機時一起退回；實體與玩家另見 R-5、D-36。<br>只看「ledger 是新寫的」，PENDING 之後當機時會漏掉第一次；只看 PENDING，重做時會再殺一次。<br>沒有紀錄卻已有 Controller 的情況，本來就是 `PROJECTION_CONFLICT`。<br>完成之前 Controller 不受保護：生存玩家挖不動、活塞推不動，但仍有其他方式可以移除它，見 R-5「Controller 在完成之前被移除」。 |
| D-35 | 用原版 `generic_kill` 傷害（`/kill` 那一種），只換死亡訊息，字句由 controller 撰寫。傳送尚未確認的玩家，先解除那個狀態。 | 它在 BYPASSES_INVULNERABILITY、BYPASSES_ARMOR、BYPASSES_RESISTANCE 三個 tag 裡，所以創造、旁觀、圖騰、抗性與重生無敵都擋不住。<br>傳送中的無敵不看 tag，要另外處理。<br>自建傷害種類要多一個 registry 項目和四個 tag，漏一個就會有人不死。 |
| D-36 | 次序：寫方塊 → 移除實體 → 致死 → 致死之後收起畫面 → 把新出現的實體移進 interior。<br>死者名單放在跨 PREPARE 段落保留的簿記裡，每死一人立即記入；不持久化。checkpoint 成功之後，取出名單並清空，再逐人存 playerdata；失敗只記 WARN。<br>補存只對專用伺服器與區網的非主機玩家有效。 | 先移除再致死，死者的掉落物才不會被當成「原本就在地上」。<br>掉在外殼裡的物品會被原版推到艙外或屋頂。<br>收起畫面放在致死之後，物品就走原版死者的分支一律掉出，和原版只差時間與位置。放在致死之前，旁觀者與 `keepInventory` 時的游標物品會被保留、帶消失詛咒的會消失，都偏離原版。<br>checkpoint 只存世界、不存玩家；不補存的話，5 分鐘內當機會讓死者帶著全部物品活在外殼裡（比照 M5§10.3 v5.7）。<br>先清空名單再存，存檔失敗時才不會每個 tick 重做一次全伺服器存檔。<br>主機玩家的資料在 level.dat，不另加主機專用程式（R-5）。 |
| D-37 | 出現的特效集中在一個方法，不加設定或抽象層。 | [C5]：之後加音效只改那一處。 |

### R-3　驗收（接 11.1、11.2）

| ID | 平台 | 斷言 |
| --- | --- | --- |
| V23 | Windows GT＋JUnit | **情境**：從 B 出發，C 是別座艙發現、本艙沒有投影的宇宙，C 的實體在 tick。<br>**entity storage 還沒載入時**：218 個不變量 cell 都還不是投影的方塊；範圍內的人活著、實體都在；沒有粒子。<br>**載入之後的那一個 tick**：<br>- 範圍內三人都死亡，死亡訊息是 R-1 的 key：<br>　- 生存玩家：抗性、手持不死圖騰、肩上有鸚鵡、有經驗、跨世界傳送尚未確認、站在側牆那一格、背包全滿、游標上有物品；<br>　- 創造玩家：騎乘中；<br>　- 旁觀玩家：游標上有物品。<br>- 兩名範圍外的生存玩家都活著、位置不變：一名的 bbox 剛好貼著外殼外側一面；另一名在門外 2 格，收到艙體的粒子。<br>- 範圍內的實體都消失，預載範圍內也找不到礦車的內容物：原有的生物（含正在死亡的大史萊姆與它的分裂體）、地上的物品、跨邊界的盔甲座、跨邊界而中心在範圍外的箱子礦車與它的內容。<br>- 只貼著邊界的盔甲座還在。<br>**下一個 tick**：<br>- 都完整在 interior，依種類核總數：生存與創造玩家的物品（含圖騰與游標上的物品）、旁觀玩家游標上的物品、活著的鸚鵡、經驗球（核總經驗值）；<br>- 這些掉落物的水平速度都是 0；<br>- 旁觀玩家背包裡的物品沒有掉落；<br>- 磁碟上三名死者的 playerdata 都是死亡狀態，而且是在第一次出現的 checkpoint 之後才寫出。<br>**60 tick 後**：只核物品（鸚鵡與經驗球只在下一個 tick 核）。物品確實有在 tick，各種類的總數仍在 interior、已可拾取，範圍外的玩家進去撿得到。<br>**其他**：<br>- 伺服器 INFO 恰一則，帶艙與三名死者；<br>- 通道照常 READY；<br>- 重生後創造、旁觀的模式不變，旁觀者背包裡的物品都在。<br>**JUnit**：<br>- 四個朝向，範圍內與邊緣各點移進 interior 之後都完整在內；<br>- 死亡訊息兩種語言都有，zh_tw 逐字相同。 |
| V24 | Windows（M5 GameTest） | **從原艙出發**：PENDING 已確認、方塊還沒寫而在等待時，範圍內的玩家活著；之後第一次出現，他死亡，物品在 interior，通道 READY。<br>**重做不致死**：ledger 是 PENDING、Controller 已在、範圍內有人 → 不寫、不移動、不致死，超過 600 ticks 記一則 WARN；他離開之後照常完成，全程活著。<br>**先致死、再失敗、再重試**：<br>- 第一次寫入之後注入失敗而封存 → 範圍內的玩家已死，物品在 interior；<br>- 封存之後走進範圍的另一人，重試時活著並擋住寫入；他離開之後完成，仍活著；<br>- 完成時，磁碟上死者的 playerdata 是死亡狀態，而且是在重試成功的 checkpoint 之後才寫出。<br>**寫入器**：<br>- Controller 已在時，範圍內的非旁觀玩家擋住寫入：`BLOCKED_BY_PLAYER` 只列他，不列範圍內的旁觀者，343 格不變；<br>- 他離開之後，即使旁觀者仍在範圍內，也照常寫入；<br>- 修復的既有斷言不變。 |

| ID | 內容 |
| --- | --- |
| H09 | 兩人：甲在平行宇宙站在乙那座艙的同座標，乙從自己的艙到那個宇宙。甲看到粒子並死亡；重生之後走回去，在投影艙內撿回物品。另以創造與旁觀各試一次，記錄死亡畫面。 |

### R-4　取代與補充的條款（接第 15 節）

| 條款 | 原文 | 處置 |
| --- | --- | --- |
| M5§2 :56 | 「**投影不處理非玩家 entity。** 第一次寫入投影時，目的 volume 內的非玩家 entity 不移動、不移除，交由原版處理；……」 | 取代為：「第一次出現時，範圍內的非玩家實體全部移除、不掉落（M8 修訂 R-1）。重做與修復仍不處理非玩家實體。」 |
| M5§9.2 :549 | 「**既有 entity**（兩種寫法都適用）：」 | 取代為：「**既有 entity**（第一次出現依 M8 修訂 R-1；以下只適用重做與修復）：」 |
| M5§9.2 :551 | 「玩家：任何非旁觀玩家的 bbox 與這次要寫入的 cell 相交時，不寫入任何方塊，下一個 tick 再試，……第一次寫入的範圍是整個 7×7×7；……絕不把方塊寫在玩家身上；……」 | 第一次出現不適用：照常寫入，範圍內的玩家死亡。「第一次寫入的範圍」改讀為「重做的範圍」；其餘照舊，只適用重做與修復。 |
| M5§9.2 :552 | 「非玩家 entity：投影不移動、不移除、不殺死，也不給予物品；……」 | 第一次出現不適用；重做與修復照舊。 |
| M5§9.2 :542～:546（第一次寫入的步驟） | 寫完整的 7×7×7、逐格驗證、checkpoint、COMPLETE | 補充：第一次出現時，寫之前先等 entity storage，寫之後做 R-1 第 4 點第 2～5 步。 |
| M5§10.3（v5.7 存 playerdata） | 只在 Crossed 確認之後存跨越者 | 補充：第一次出現之後第一次成功的 checkpoint，另外存目前在線的死者。 |
| M5§15 :884 | 「投影寫入：目的 volume 有玩家時不寫入、等到他離開；有非玩家 entity（例如生成的動物）時照常寫入、不移除 entity。」 | 取代為 V23、V24。 |
| 設計文件 §3.5 | 只寫到覆寫方塊 | 維持；R-1 是它在實體上的延伸。 |
| 1.2 的表（:79 起） | — | 補一列：「投影艙第一次在某個宇宙出現｜有粒子；站在那個位置的玩家（所有模式）死亡，物品掉在艙內；其他實體消失；沒有預警｜[C1]、[C2]、[C5]；『其他實體』的範圍見 R-1 第 7 點（controller 讀法）」。 |
| 1.2 :94「外觀｜不改」、1.3 :100「外觀改版」不做 | — | 補充：第一次出現的粒子是一次性的出現特效，不算外觀改版（[C5]、R-1 第 8 點）；艙體的外觀不變。 |
| 5.3 :287 | 「已有同艙 PENDING：照第一次寫入（FIRST_WRITE，清空艙內 5×5×5）。」 | 補：「Controller 還不在時是第一次出現（R-1）；已在時是重做，不致死，有人在範圍內就等。」 |
| 5.3 :289 | 「別座艙發現、本艙沒有投影的宇宙：FIRST_WRITE 新投影，清空該處艙內容器（M5 已知行為；[Q10] 選項說明）。」 | 補：「這是第一次出現，依 R-1。」 |
| 第 10 節的提示表 | — | 補一列：「被第一次出現的投影艙佔到位置｜`death.attack.quantumchamber.projection`「%1$s 被憑空出現的投影艙壓死了」｜R-1、D-35（字句由 controller 撰寫）」。這是原版的死亡訊息，帶玩家名稱；除了「不帶 UUID 或 schema」的那些之外，只有這一則有參數。 |
| 第 12 節 | — | 補：新增 `collapse/ProjectionArrival.java`；修改 `collapse/DestinationPreparer.java`、`collapse/ProjectionWriter.java` 與兩份 lang。都不是 T4 檔。 |
| 第 16 節 | — | 補一點：「15. 本文文末的修訂節：標 [C*] 的那一點只有玩法結論是使用者裁示，其餘是 controller 的讀法或決定（見修訂節第一段）。要讓使用者知悉的事，列在 M8 note『T12A 待使用者知悉（controller）』節。」 |

第 13 節補列（都在 M5，案名與案數不變）：

| 測試 | 失敗原因 | 處理與承接 |
| --- | --- | --- |
| `M5UniverseProjectionGameTests.projection_writer_waits_for_players_and_repairs_only_the_invariant_cells` | 第一次出現不再等玩家 | 擋住的那一步改成在 Controller 已在時做，也就是重做：<br>- `controllerAbsentBefore` 留在放舊 Controller 之前；<br>- 範圍內另放一位旁觀者，`BLOCKED_BY_PLAYER` 只列 Q；<br>- 第 2～5 步不變。<br>V24 |
| `….prepare_waits_for_a_player_in_the_destination_volume_and_warns_once_after_six_hundred_ticks` | 同上 | fixture 改成 PENDING、Controller 已在。<br>- `nothingWrittenWhileBlocked` 與 `stillOneWarnWhileBlocked` 裡的「Controller 不在」，改成「Controller 的 block entity 仍是 fixture 放的同一個」；<br>- 600 ticks WARN、去重、不移動、離開後完成都保留；<br>- 加「全程活著」。<br>V24 |
| `….prepare_waits_while_another_projection_write_is_unconfirmed` | 原本用玩家佔位擋住第一次寫入 | 改用既有的 entity storage 保留工具擋；原斷言保留；加第一次出現的斷言。V24 |
| `….projection_write_failure_seals_then_retries_after_the_backoff_over_its_own_pending` | 不會失敗；借它驗「先致死、再失敗、再重試」 | 加兩名範圍內的玩家與他們的斷言；原斷言保留。V24 |
| `M5UniversePassageGameTests.onlyBoundedPrepareWarnings`（helper） | 等待原因多一種 | 加一條逐字相等的原因。分類依據：第一次出現改成在寫入之前等 entity storage，所以 checkpoint 之前的同類等待，在第一次出現時不會再發生；新原因仍是有界的載入等待，不是新增的容許。 |

### R-5　已知限制（接第 14 節）

- **可能被拿來害人**：沒有預警是使用者的選擇 [C2]。
  - 知道某座艙座標的人，可以讓投影出現在別人站的地方。所有模式都會死，含管理員；關閉 PvP 也擋不住。
  - 限制條件：同一座艙在同一個宇宙只有第一次出現有效，位置固定是原艙的同座標，而且要抽到那個宇宙。
  - 避開的方法是不要停在主世界艙體的同座標。伺服器 log 可以查到艙、選門者與死者。
- **消失的東西拿不回來**：
  - 範圍內的寵物、具名生物、展示框，以及方塊容器（M5 既有行為）。
  - 所有載具裡的物品，包括箱子礦車、漏斗礦車與箱子船。
  - 盔甲座身上的裝備，以及生物手持或穿戴的裝備。
  - 20 tick 內剛死、還在死亡畫面的玩家：他已經掉在地上的物品會被當成原本在地上而移除。他游標與合成格裡的物品，要到屍體移除時才掉，位置在外殼裡，會被原版推出。
  - 坐騎的鞍與馬鎧、驢與羊駝背上箱子的內容、悅靈等生物手上的物品。
  - 插在地上或飛行中的三叉戟（含忠誠）與箭。
- **再算一次第一次出現時，前一批死者的東西也會消失**：會再算一次的情況，見下面「寫到一半出錯」的第二種與「Controller 在完成之前被移除」。
  - 上一批死者留在 interior 的物品、經驗球與鸚鵡，以及之後有人放進去的物品，會被當成原本就在範圍內的實體一起移除，拿不回來。
  - 那時在範圍內的人也會再死一次。
  - 不另加特例程式。
- **仍會等人的情況**：重做與修復（R-1 第 9 點）。第 14 節的「PREPARE 無限等待」仍然成立，只是第一次出現不再因為有人佔位而等。
- **鄰接區塊的實體檔損壞**：第一次出現要等預載範圍（艙體外擴 3 格）的 entity storage。只有鄰接 chunk 的實體檔損壞時，原本開得了通道，現在會一直等。只影響這一趟：600 ticks 有 WARN，參與者可以關門結束。
- **單人與區網的主機玩家**：他的資料在 level.dat，checkpoint 之後的補存要到下一次世界存檔才生效。被壓死之後、下次存檔之前當機，他會帶著全部物品活著回來，艙內另有一份，不會遺失。M5 v5.7 的跨越存檔也有同樣的缺口。
- **離線玩家**：
  - 出現當下不受影響。
  - 之後登入時，位置若在外殼裡，照原版窒息或卡住；物品照原版掉落並被推出方塊，不保證在 interior。
  - 位置在 interior 裡則沒事。
  - 重啟表「成功路徑」那一列的死者，若上一次存下的位置在外殼裡，也是同樣的情況。
- **失敗路徑的存檔**：第 1～5 步之後封存時，死者名單只在記憶體。旅程若在成功的 checkpoint 之前結束（參與者關門、永久封存），死者由原版的 autosave 或登出存下；在那之前當機的後果，見重啟表的「失敗路徑」列。
- **寫到一半出錯**：只有其他模組讓寫入丟出例外才會發生，分兩種：
  - 在寫到 Controller 之前丟出：部分外殼已經出現，但還沒有人死；退避之後重試，才算第一次出現。
  - 重做時，舊的 Controller 已清掉、新的還沒寫成就丟出：下一次重試會再算一次第一次出現。
- **移除實體的次數有上限**：其他模組若讓實體一移除就不斷產生新的實體，伺服器記 WARN，剩下的留在艙內。
- **存檔途中當機**：
  - 艙體跨多個 chunk 時，若當機剛好在 checkpoint 寫檔途中，可能只存下一部分；Controller 那個 chunk 沒存到時，重啟之後會再算一次第一次出現。
  - 方塊已存、實體未存時，重啟之後走重做，被移除的實體會回到艙體裡。
  - 外圈 chunk 的實體寫入失敗，不在 checkpoint 的判定範圍內。
- **Controller 在完成之前被移除**：創造模式、指令、凋零怪（mobGriefing 開啟時）或其他模組，都可以在完成之前移除 Controller；這時再寫入就算第一次出現。完成之後受保護。反過來，若有人在這段期間於那一格放上 Controller，就會略過第一次出現：不致死、不移除實體、不發粒子，改成有人就等。
- **其他模組**：取消死亡的模組會讓人活著卡在外殼裡，伺服器記 WARN；墓碑與領地模組的行為沒有核對。
- **原版細節**：
  - 範圍外的生物若拴在範圍內的柵欄結上，會在原地掉一條栓繩。
  - 掛在艙體外側的展示框，若它貼的方塊變成門，依原版掉落。
  - 死者身上若有滲漿或織網效果，原版要到屍體移除時才生成史萊姆或蜘蛛網，位置在死者原處，可能在外殼裡。
  - 極限模式的死者重生後是旁觀模式。

### E-3　V15（SOURCE）第 (1) 點的時點（:697）[C4] 第 (1) 題

- 原文：「(1) 已選 SOURCE 的列，全員回 B 之前把 B 的投影 ledger 改成錯配 → 閘門成立時 SEALED(`ENTRY_AUTHORITY_INVALID`) 永久；」
- 勘誤：「(1) 已選 SOURCE 的列，全員已返還當站、閘門還沒成立時，把 B 的投影 ledger 改成錯配 → 閘門成立時 SEALED(`ENTRY_AUTHORITY_INVALID`) 永久；」後面的斷言不變。
- 理由（controller 的說明）：B 的權威不是 VALID 時，返還不會送人回 B，原寫的時點在正式旅程中走不到。只改時點，檢查的內容不變。

### E-4　選定之後的「候選已鎖定。」（3.2 :150、第 14 節 :807）[C4] 第 (2) 題

- :150 原文：「已選定之後（任一種選擇），點這個 SID 走廊 current mapping 上的任何完整側門或 HOME 門，都收到「候選已鎖定。」。」
- :807 原文：「**選定後的走廊**：重啟之前，點任何門都收到「候選已鎖定。」（D-28，只限 M8 space）；……」
- 勘誤：兩處都補「例外：還沒返還的參與者看不到這則提示。」
- controller 的讀法（不在使用者同意的題目內）：
  - 看不到的原因：還沒返還的參與者這時已被凍結，點門不會處理。
  - V05(7)、D-28、第 10 節與第 16 節第 12 點的「候選已鎖定。」，都在伺服器互動層驗（直接呼叫 `onUse`）。在真 client 上，還沒返還的參與者依本條看不到這則提示。

### E-5　當站權威失效而封存時的比較器（5.6 :339）[C4] 第 (3) 題

- 原文：「投影端仍是 COLLAPSE（比較器 11），不能再從那座投影出發（M7 v1.6 E 原樣）。」
- 勘誤：補「因當站權威失效而封存時，當站是未核實的投影，依第 10 節為 0。」
- controller 的讀法（不在使用者同意的題目內）：
  - 比較器依第 10 節，看的是當下是否核實。封存之後，當站權威若已恢復，就是 11。例如 T11 的 `prepare_entry_ledger_mismatch_seals_permanent`：以 `ENTRY_AUTHORITY_INVALID` 封存，但當時紀錄已修好，所以是 11。
  - V15 的「B 仍是 COLLAPSE（11）」，改用當站權威正常的封存原因來驗。

### E-6　塌縮提示的送出時機（5.2 :255）[C4] 第 (4) 題

- 原文：「列移除讀回之後，送 actionbar「量子態塌縮。」（`m5.collapsed`）（[D-5]）。」
- 勘誤：補「提交塌縮（MEASURED→COLLAPSING）時也送一次。」
- controller 的讀法（不在使用者同意的題目內）：這和 UNIVERSE 列及 M5 相同；所以 SOURCE 一趟會送兩次，提交塌縮時一次，列移除讀回之後一次。

## 修訂（2026-12-17，投影艙複製紅石電路＋A 沒電時投影艙不能出發）

正文不動，以下取代對應字句。規則與編號見 [投影艙電路 spec](2026-12-17-projection-circuit-design.md)（下稱「本文」）。使用者裁示原文在 G2 note `docs/implementation-notes/2026-12-17-g2-exploration-log.md` 的「下一個任務的裁示：投影艙複製紅石電路」與「下一個任務的追加裁示：A 沒電時的出發規則」兩節，設計裁示在本任務 note `docs/implementation-notes/2026-12-17-projection-circuit.md` 的「設計裁示」節。實作後的補充見本文文末「實作後修訂」。
- **PC-1**（M8 note 玩法補充裁示第 9 題「出發不檢查 A，點 HOME 才查」）：由本文 [R5]、[P2] 取代：出發時檢查 A，條件同點回家門。
- **PC-2**（1.2「從投影艙出發」列，`M8:81`）：「不檢查 A」改為檢查 A（本文第 4 節）。
- **PC-3**（1.2「A 不能回」列，`M8:91`；第 6 節「A 斷電、停用或結構不完整」，`M8:348`）：
  - 原文：只鎖 HOME 門，出發與一般門照常。
  - 讀為：A 不合格時投影艙不能出發；已在走廊或旅程中的照舊（走廊中尚未選門的列只鎖 HOME 門，一般門照常）。
- **PC-4**（2.1、2.2，`M8:107-126`）：第 4、5 步之間加「核 A」。A 沒載入時取載入票（不是 START_CHECK）並送「正在檢查原艙…」；這時的拒絕留下載入票，由本文 4.5 的規則釋放。「第 5 步之前的拒絕沒有票」改讀為：A 沒載入時的拒絕有載入票。
- **PC-5**（D-6，`M8:589`）：出發仍是同步的；A 沒載入時先載入（本文 D-10）。「不取 START_CHECK 票」照舊。
- **PC-6**（D-7，`M8:590` 的「[Q9] 要求不載入 A」）：出發要讀 A，沒載入時載入；以 registry 判斷 Dead Chamber 的部分不變。
- **PC-7**（7.8 表，`M8:576`）：重試記號「M8 不再設定它」改為：A 檢查被拒或逾時時重新設定（本文 4.4、D-9）；清除規則不變。
- **PC-8**（第 12 節，`M8:739`、`:745`）：START_CHECK 照舊不用；B 的對照表不改（本文第 6 節）。
- **PC-9**（第 15 節，`M8:834`、`:839`）：M7 2026-12-01 第 2 題「不再有觸發點」改為：「要親手開關門才重試」恢復觸發點（A 檢查被拒）；START_CHECK 與它的逾時拒絕仍不恢復，改由本文的載入票與逾時提示。
- **PC-10**（V02，`M8:684`）：「A 斷電、停用、拆一格牆、未載入時 B 都受理；A 票數恆為 0；不送 `checking_root`」由本文 V08～V10、V12 取代。
- **PC-11**（5.3「目的端不讀、不寫 A」，`M8:290`）：照舊成立。M8 列讀的是當站，不是 A；從 A 出發的舊候選列讀的是來源艙 A 本身。

## 修訂（2026-12-23，1.5.0；使用者同意）

正文不動，以下取代對應字句。規則、驗收見 [1.5.0 設計](2026-12-23-release-1-5-0-design.md)，裁示原文在 note `docs/implementation-notes/2026-12-23-release-1-5-0.md`。
- **一般門旅程的 READY 提交**：沒有任何參與者在線時不提交，有人回來才提交（P5）。PREPARE 的 5 分鐘上限照舊，等待的時間算在內。
- **開服時已打開、還沒有人穿過的一般門旅程（重啟表中引用 M7 第 10 節「READY、尚無移動」的那一列）**：退回準備中再重新打開，規則同 M7 spec 的 1.5.0 修訂。

## 修訂（2026-12-24，1.7.0；使用者同意設計）

正文不動，以下取代對應字句。規則、驗收見 [1.7.0 設計](2026-12-24-release-1-7-0-design.md) 的 S1，裁示原文在 note `docs/implementation-notes/2026-12-24-release-1-7-0.md` 的「設計裁示」節。
- **投影走廊的一般門（3.1、第 4 節）**：有指定門時，station 1 NEGATIVE 側（左邊第一扇）通往指定的宇宙，和 station 1 POSITIVE 側的 HOME 門相對，兩扇沒有共用的格。它仍是一般候選門，選定、返還與之後的流程不變。
- 指定的宇宙就是當站時，沒有指定門。
