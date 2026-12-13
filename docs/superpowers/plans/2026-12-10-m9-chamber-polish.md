# M9 等待與提示、原地重建、外觀與外殼合金、生存取得：實作計畫

> **For Claude:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development to implement this plan task-by-task.

**Goal（目標）**　照 binding spec v1.3 做完 M9 的五件事：舊列與一般門列的準備 5 分鐘逾時取消與等待提示（HOME 列只加提示）、出發被拒的提示、原地重建的新艙接管舊外殼、外觀第一版（門板十字、6 種燈號、合金外殼與依位置的裝飾、能量柱粒子、走廊牆改合金）、合金外殼與門板、Controller 的生存取得與生存挖掘；收尾出試玩版。
**Architecture（架構）**　先打方塊、journal 與 projection ledger 的資料基礎（不改玩法），再依序接外觀寫入、外殼轉換、生存取得、外殼裝飾與能量柱（T6A），之後插一個材質截圖確認的門檻點，再做提示、逾時、接管與門權威，最後補原生鏈與收尾。外觀維護寫入集中在供電協調器與投影寫入器；一般門列的逾時唯一經 T4 檔 `HomeClosure` 的新事件入口收尾；接管只在 `DestinationPreparer.project` 的新步驟裡發生。
**Tech Stack（技術基線）**　Minecraft 1.21、Yarn 1.21+build.9、Fabric Loader 0.17.2、Fabric API 0.102.0+1.21、Loom 1.7.4、Java 21、Gradle 8.8、PowerShell 7。
**對應規格（Spec）**　[binding spec v1.4（已採用，含文末的 v1.3 勘誤節與 v1.4 修訂節）](../specs/2026-12-10-m9-chamber-polish-design.md)，SHA-256 `ec5a67ad49005454a35c55cf7a0f1aad6b14a46c83d056933b0c70509f48a3db`（1821 行，含 2026-12-11 23:4x 的 V06 勘誤、2026-12-12 07:3x 的 2.6／第 14 節勘誤、2026-12-12 使用者 T15 第 1 題的文末勘誤 E-2～E-4 與 2026-12-13 使用者整合裁示第 4 題的文末勘誤 E-5～E-10；E-5～E-10 之前是 `9b654a04…0d9e`、1779 行；E-2～E-4 之前是 `130f14a6…d8b1`、1735 行；V06 勘誤後是 `8efee8d4…63d2`、1731 行；v1.4 寫入時是 `27594ae3…70ea`、1730 行；v1.3 勘誤版是 `90da8a85…bfe5f`、1331 行；勘誤之前是 `eb3e77a0…057c`、1312 行）。範圍與使用者裁示的唯一來源是 [M9 note](../../implementation-notes/2026-12-10-m9-chamber-polish.md) 的「範圍裁示（2026-12-10）」第 1～40 題（第 30～36 題是本計畫第 7 節的裁示；第 37～40 題是 spec v1.4 修訂的來源）。
**與 spec 的關係**：下列明列的偏離之外，本計畫與 spec 衝突時以 spec 為準。明列的偏離：
- [P-3]：spec 指定在 default run、而 default 做不到的子情境改到 M5 run 或 M7 段。斷言一項不少；controller 判定不屬於要問使用者的五類，見 3.1 第 5 點。
- [P-5]：光照等依材質而定的精確值延到 T7 才斷言。
- [P-14]：V06 (2) 拆成兩案。
- 第 7 節第 32 題（使用者選加 4 段）：V05、V06（一般門列）、V07（一般門列與 HOME 列）改放新類別與新段。
- 第 7 節第 34 題（使用者選另立清單）：V17 的鏈放在獨立的 phase 表，M5 collapse 的 phase 數維持 69，另計 `m9takeover`（spec V17 寫「M5 collapse 鏈，新增一條」、第 13 節寫「鏈數與 phase 數同步更新」，驗收內容不少；規格席 F-M4）。
- 第 7 節第 36 題（使用者同意勘誤）：V29 的一句與 spec 6.1.8 矛盾，改以 spec 文末「勘誤（2026-12-10，plan 審查後；使用者第 36 題同意）」節的 E-1 為準。

除 V29 的勘誤（使用者已同意）之外，沒有改玩法或縮小驗收。fix1 之前 V07 的一般門列 TAKEOVER 等待提示沒有落點，已在 T12 補上具名案例 `m7_home_m9_general_wait_takeover_windows`。

變更紀錄：
- 初稿（2026-12-10）：起草者依 spec v1.3、M9 note 與 M8 plan 的結構撰寫。
- fix1（2026-12-10）：依規格席審查（C0／I1／M9，SDD `plan/review-spec.md`）與技術席審查（C1／I2／M14，SDD `plan/review-tech.md`）修改，並落實 controller 的七項決定（3.1）。主要改動：
  - T14 的原生鏈另立 phase 表，既有 69 個 phase、W10 核對與 run-all 的 `$expectedCollapse` 一字不改（PT-C1）；
  - 兩個觀察不到的 mutation 改成殺得掉的版本（PT-I1）；
  - V29 的勘誤列為 Q7（PT-I2）；
  - 補一般門列 TAKEOVER 的等待案（P-I1）；
  - M5 步驟與新段的估時重算，PrepareWait 拆成 PrepareWait 與 PrepareTimeout 兩段（PT-M7）；
  - 加本機單一步驟 1200 秒的回報線（PT-M9）。
  - 逐項處置見 SDD `plan/draft-report.md` 的「fix1」節。
- fix1 窄審（2026-12-10）：規格席 Approved with minor（C0／I0／M7）、技術席 Approved with minor（C0／I0／M6），全文在 SDD `plan/review-spec.md`、`plan/review-tech.md` 末尾的「## fix1 窄審」節。fix1 之後 controller 改了 T14 的定向驗證（不跑完整回歸，改以 AST 抽出 summary 區塊驗證）。
- 使用者裁示（2026-12-10 18:00、18:02）：第 7 節七題都選建議項，note 收錄為第 30～36 題，原文另存 SDD `user-m9-ruling-q30-36-20261210.json`。
- fix2（定稿，2026-12-10）：
  - 第 7 節改成使用者裁示；
  - 依第 33 題，本機 `Fresh-Game` 的上限 1200 → 2100 秒，與 CI 的 M5 步驟一起在 T4 改，兩邊的回報線都是約 1600 秒；
  - 依第 36 題，spec 文末新增勘誤節，本計畫拿掉「待使用者確認」；
  - 處理兩席窄審的 Minor（F-M1～F-M7、F1-M1～F1-M6）；
  - 逐項處置見 SDD `plan/draft-report.md` 的「fix2（定稿）」節。
- v1.4 修訂（2026-12-11）：使用者第 37～40 題（外殼裝飾、能量柱、走廊改合金）；新增 Task 6A（Tier 1），改 [P-1]、[P-4]、[P-5]、[P-6]、[P-8]、第 4 節、Task 7、Task 12、Task 14、Task 15、第 6、8、9 節；第 1 節開頭加 1.0「流程變更」（使用者 2026-12-11 輕量裁示）。
- T15 結案時的調整（2026-12-12；不改玩法、不縮小驗收；沒有改 T4 檔）：
  - 最終證據：Tier 3 跑在 `771b1db`（code `e3203c4`）；之後的最終 code pin `c7ec5b8` 只加人工 smoke 用的 testmod 開發開關（`src/main` 不變），依使用者 2026-12-12 18:4x「加開發用開關，Tier 3 沿用（建議）」不在最終 pin 重跑（所選選項說明已寫明代價「最終版本沒有自己的完整回歸」）；`c7ec5b8` 以一席審查、定向、同 SHA CI、手動重型 CI 與 main-only 採計。
  - 人工 smoke 的 H01、H02、H07：第 8 節寫「開發 client 加 testmod」，testmod 的 environment 是 `server`，改成帶 testmod 的開發 dedicated server（`smokeServer`）加不帶 testmod 的開發 client（同一則裁示的「帶 testmod 的伺服器啟動設定」；開關審查 M-5 判定不算縮小驗收）。H08 的大量材料用 `/give`（同一時段第 3 題「關鍵步驟生存，大量材料用指令（建議）」）。
  - 整分支審查的範圍是 `52ef854..4092727`（當時的候選 pin，code `e681064`），之後的 `e3203c4` 由勘誤字句一席、`c7ec5b8` 由開關一席各自審查，沒有再做一輪整分支審查。
  - 依輕量裁示，note 結案節 10 行以內，只記最終證據；文件照 Task 15 一個起草加一席審查。
- M9 整合（2026-12-13；使用者整合裁示四題與追加題，原文見 M9 note「第十八次」）：main 以 `--ff-only` 從 `e0e6b3d` 前進到 `cbfa710`、tag `m9` 打在 `cbfa710`；spec 文末加勘誤 E-5～E-10（第 4 題；第 9 節 V17 列的「AST 抽出的新核對段」依 E-10 讀為「`-Only w10,takeover` 加 Tier 3 的完整回歸」）；Task 15 的「文件」框在整合狀態文件勾選，「main ff-only、tag、worktree 退役」框不勾（工作樹在整合狀態文件 push 之後才退役）。
- **狀態：已採用（2026-12-10）：兩席窄審清零，使用者第 30～36 題已裁示。** 可以開始 T1。v1.4 修訂於 2026-12-11 隨 spec v1.4 採用。

---

## 0. 讀法

- 路徑記號：`P/`＝`src/main/java/dev/quantumchamber/`，`R/`＝`src/main/resources/assets/quantumchamber/`，`D/`＝`src/main/resources/data/`，`J/`＝`src/test/java/dev/quantumchamber/`，`G/`＝`src/testmod/java/dev/quantumchamber/gametest/`，`M/`＝`G/mixin/`，`S/`＝`scripts/verification/`，`TM`＝`src/testmod/resources/fabric.mod.json`，`TMX`＝`src/testmod/resources/quantumchamber-test.mixins.json`，`W`＝`.github/workflows/build.yml`。SDD workspace：`.superpowers/sdd/2026-12-10-m9-chamber-polish/`（下稱 SDD，gitignored）。
- 程式行號以本工作樹 `7dd048e` 為準（`src` 與 main `e0e6b3d` 相同；`S/` 含 Step0b 的修改）。引用 spec 的行號（例如 `CollapseService.java:524`）是 spec 起草時核過的；起草本計畫時另抽查了 `CollapseService.java:524`、`HomePassage.java:620`、`:636`、`:653`、`:1657`、`:1732`、`HomeClosure.java:284`、`:330`、`:358`、`:375`、`ChamberPowerCoordinator.java:224`、`:229`、`:373`、`ChamberMaintenanceInteraction.java:40-74`、`DestinationPreparer.java:59`、`:75-85`、`:198`、`:210`、`:237`、`:264`、`:312`、`:320`、`ProjectionProtectionIndex.java:227`、`:288`、`W:23`、`:41`、`:55`、`:222`、`:900`、`:909`，都相符。新程式還沒有行號的地方，以方法或敘述指明。
- 標記：「讀碼」＝本工作樹程式碼讀得；「推論」＝讀碼推得、沒有實跑；「原版推論」＝依 1.21 原版行為的記憶，沒有反組譯；「未核」＝沒有核對。`[P-n]` 是本計畫的決定（起草者提案，經 plan 審查採用；不是使用者裁示）。`[Qn]`、`[D-n]`、`[Ctl-…]`、`[R①]`～`[R⑦]`、`V01`～`V32`、`H01`～`H08`、`G01` 沿 spec 的記號。「controller 的決定」指 M9 note 或 spec 第 16 節 A 已寫明的決定，或本計畫 3.1 列的決定（plan 採用時由 controller 記入 M9 note；規格席 F-M5），本計畫只落實。「使用者裁示」指 M9 note 的範圍裁示第 1～36 題（第 30～36 題見第 7 節）。本計畫的 Q1～Q7 是第 7 節提問時的編號，依序就是 note 的第 30～36 題；`[Qn]` 一律指 note 的第 n 題。
- `T1`～`T15` 指本計畫的 Task 1～15；「T4 檔」是 M7 保護檔的專有名詞（來自 M7 的 Task 4），和本計畫的 Task 4 無關。
- 「T4 檔」以 M9 note「沿用 M8 的常駐規則」⑦（＝M8 note ⑥）的清單為準：`P/collapse/{HomeClosure,HomeRootFence,HomeRootTickets}.java`，以及 testmod 的 `M7HomeClosureGameTests`、`M7HomeClosurePhases`、`M7HomeChainPhases`、`M7HomeCloseWindowMixin`、`M7HomeFenceStartupProbe`、`M7HomeReceiptWindowMixin`、`M7NativeSaveFault`。本計畫只有 T11 改 `HomeClosure.java`；其他 T4 檔都不改（第 7 節 Q1、Q2）。

## 1. 共通限制與門檻

### 1.0 流程變更（使用者 2026-12-11 輕量裁示）

使用者 2026-12-11 16:4x 正式裁示 M9 改用輕量驗證，取代本節（1.2～1.5）與各 Task 寫的重型門檻（每片完整回歸、accept-check、逐列 mutation、一般 Task 的兩席審查、新增原始碼正則守門）。原文與 controller 的過渡安排見 M9 note「使用者裁示：輕量驗證與開發節奏（2026-12-11 16:4x）」節；以下只列要點，各 Task 的內文不改寫，衝突時以本節為準。
- **Tier 1（一般 Task）**：本機 `.\gradlew.bat test`（全套 JUnit）＋受影響的 GameTest 類別或段，就可以 commit 與 push；不跑 `run-all.ps1`。一席審查；不做逐列 mutation；不新增原始碼正則守門（既有的只做精確替換）。
- **Tier 2（分支整合）**：交給 CI；本機不重複跑相同的測試。開發分支的 push 只跑快速 job，重型 job 只在 main、tag 與手動 dispatch 時跑。
- **Tier 3（完整回歸＋全套跨 JVM 探針）**：T14 完成之後、進 T15 之前跑一次。
- **一般 Task**：T6、T6A、T7、T8、T9。**高風險 Task**：T10～T14（準備逾時、改 `HomeClosure`、原地重建接管與跨重啟）：維持完整邊界測試與兩席審查，只對可能壞檔、吞物或死鎖的核心分支做少量定向負控。
- 結案紀錄每片 10 行以內。必須問使用者的紅線不變（改 binding spec 或玩家可見規則、存檔格式、未核准的保護檔、T7 材質確認、合併 main、tag、刪 worktree 或外部備份）。

### 1.1 工作區與 git

- 只在 `.worktrees/m9-chamber-polish`（分支 `codex/m9-chamber-polish`）實作，不在 main。git 指令以 `git -C "C:/Users/Ben/Documents/minecraft QuantumChamber/.worktrees/m9-chamber-polish" …` 執行；工作樹內不需要 `safe.directory`（起草時實測 `git log` 可用；M8 工作樹 2026-12-06 同樣實測）。主 checkout 的指令照 AGENTS 加 `safe.directory`。
- 逐檔 stage 本 task 表列的檔，先核 staged 清單；不用 `git add -A`，不 force-add ignored 證據，不 force push，不 rebase 已推送的分支。
- 刻意失敗的 RED commit 只留在本機，GREEN 之後才一起 push。正常 push 有持續授權。
- 合併 main、打 tag `m9`、人工代操作、退役 worktree、刪除備份、建立 PR 或 LICENSE，各自另問使用者。

### 1.2 每片的流程（[R⑥]）

1. Step 0：讀 AGENTS 入口、spec 相關節、本 task、前一片的 SDD 報告與 T1 的盤點檔（SDD `t1/inventory.md`）；處理前一片留下的 Minor（同輪修，或記入 M9 note「M9 已知限制與技術債」表）。
2. 具名 RED → 最小 GREEN → 本 task 表列的 mutation（每項以具名測試殺掉，逐位元還原）→ focused。
3. 凍結本機候選 commit（乾淨 pin），跑本 task 的門檻。
4. 審查：production task 由規格、品質兩席並行；只改測試、腳本、資源或文件的 task 或 commit 一席。fix round 由原 implementer 修、提出的那一席窄審。Critical／Important 清零才結案；Minor 不送複審。
5. push 後不等同 SHA CI 就開下一片；各片結案以自己的同 SHA CI 為準（CI 在背景讀回）。
6. controller 是 M9 note、AGENTS、本計畫核取框與 SDD `STATUS.md` 的唯一 writer；核取框依實際證據勾選（成果完成但過程與字面不同時不勾，行末註明）。
7. 既有測試只做 spec 第 13 節寫明的精確替換（4.1 的表）；其他任何放寬依 [R⑦] 先問。不得刪掉既有斷言。

### 1.3 門檻

| 種類 | 門檻 |
| --- | --- |
| production 改動（`src/main` 的程式、會改玩法的資源） | 具名 RED→GREEN；本 task 表列的 mutation 都被具名測試殺掉並逐位元還原；focused 全過；乾淨 pin 的 Windows 本機完整回歸 `pwsh -NoProfile -File scripts/verification/run-all.ps1` 自然印出 `END ALL exit=0 HEAD=<pin>`，之後 `m8-accept-check.ps1` 正例 `ACCEPT_FAILS=0`；push 後同 SHA CI 的 Windows 各 job success。 |
| 只改測試、腳本或文件（只影響 testmod 的 Gradle run 設定比照腳本，條件是以 main-only 核對 release JAR 不受影響；3.1 第 8 點） | 一席審查；本 task 列的定向驗證；push 後同 SHA CI 的 Windows 各 job success。免 production mutation 與本機完整回歸。 |
| 只改材質圖素、模型幾何（T7，不含 Java 與 lang；[P-15]） | 同上一列；另加材質截圖交使用者確認（G01）。 |

- 不得新增 CI 段、job 或分片，不得放寬時限，不得縮小驗收；需要時另行先問使用者（[R⑦]）。建段與改上限只做使用者第 32、33 題同意的部分（第 7 節 Q3、Q4）。
- 改 T4 檔：只改第 7 節 Q1（第 30 題）列出、經使用者同意的部分；其他 T4 檔實作中若必須改，改之前先問（Q2，第 31 題選「停下來先問你」）。
- 中間版本的暫時狀態見 [P-8]；T15 之前不作試玩版、不合併 main。

### 1.4 常駐規則（照 M9 note「沿用 M8 的常駐規則」，這裡只列執行時要記得的）

- ① 只以 Windows 驗證：結案看本機 Windows 與 CI 的 Windows 各 job；Ubuntu 一行照錄、不採計、不修。M9 在 M7 類別裡的新 GameTest 都是 `_windows` batch。
- ② AccessDenied：唯一起點是真實 AccessDenied（含追得到的連坐）時，同一個 M9 code pin 可換新 nonce 重跑 2 次，第 3 次停報；只改 docs 不重置；M8 的計數不帶入。
- ③ M5 熔岩偶發：CI 同簽章不擋（逐筆記錄，不寫成全綠）；本機完整回歸每個 M9 code pin 可重跑 1 次。
- ④ CI 單一 job 有環境證據時，每個 commit 可只重跑該 job 一次（`gh run rerun <id> --failed`）。
- ⑤ 完整回歸變慢逾時：每個 M9 code pin 1 次，條件照 AGENTS「M8 完整回歸變慢逾時的單次重跑規則」段。
- 「完整回歸不得跨本機午夜」已於 2026-12-10 取消；真的跨午夜又因讀 log 失敗時，保留原判、恢復限制並回報使用者。
- controller 的執行規則：push 與重跑 CI 避開本機 06:45～08:00；長時間回歸啟動前核對 Windows Update 有沒有待重開機（`RebootRequired`）；啟動 Gradle 前設 `GRADLE_OPTS=-Dorg.gradle.vfs.watch=false`；確認主 checkout 的 `.vscode/settings.json` 仍排除 `run`、`.superpowers`；測試期間不讀、不掃 `run/`。

### 1.5 完整回歸與 CI 讀回

- 跑任何會做 W10 preflight 的入口（完整或 `-PreflightOnly` 的 run-all、未限 `-Only` 的 `m5-collapse-probe.ps1`）之前，依 `S/README.md`「W10 每輪固定 m5 producer → 現版 consumer」節只讀核對 producer `.worktrees/m6-w10-m5-producer` 的身分（不重建、不重套 patch），console 先 `chcp 65001` 並讀回 65001。
- W10 只能在乾淨的 commit 上跑（技術席 F1-M2）：consumer 端的 `git status --porcelain --untracked-files=all` 必須是空的，否則 `W10_GIT：consumer須乾淨`（`S/m5-collapse-probe.ps1:139-140`）。所以任何含 `w10` 的 `-Only`（T5、T14 的 focused）與完整回歸，都要在提交候選 commit 之後才跑；本計畫檔與 spec 勘誤也要在 T1 開工前已提交。
- 完整回歸之後以 `S/m8-accept-check.ps1` 核對（[P-9]；各 task 的預期值見 6.5），加 `-ExpectedHead <pin>`。T14 之後另看 SUMMARY 行的 `m9takeover=2`（accept-check 不核這個欄位，run-all 的 summary step 已逐項核對，見 T14）。
- 本機單一步驟的時限（技術席 PT-M9、F1-M6；使用者第 33 題）：
  - 讀碼：`S/gates.ps1:480` 的 `Fresh-Game` 以 `$(if($scope -ceq 'm6'){180}else{1200})` 給 `Invoke-Gradle` 總時限，非 M6 時沒有 idle 檢查（`:242`、`:317`）。這個 `1200` 是同一個字面值，套用在經 `Fresh-Game` 的五個 mode（`-Mode`；它們的 `$scope` 都不是 `m6`）：`Full`、`GameTest`（default）、`Legacy`、`M4NormalGameTest`、`M5GameTest`（`:572-576`）；`M6GameTest` 的 180 秒不變（`:608`）。
  - 依第 33 題「CI 與本機都改成 35 分」，T4 的 CI commit 把這個 `1200` 改成 `2100`（35 分），只改這一個數字；因為是共用的字面值，五個 mode 都一起變成 2100 秒。這是起草者依讀碼與題目「只改兩個數字（CI 一個、本機驗證腳本一個）」的落實；controller 確認採用（2026-12-10，controller 的決定，不是使用者裁示）。理由：選項說明的本機那一個數字就是這個共用值；第 33 題併入本機上限，來自技術席 F1-M6，而 F1-M6 擔心的正是 full step 在慢的機器上會撞到 1200 秒。題目只寫「同類步驟」，沒有寫明含 full step，所以 controller 在 plan 採用的回報裡另告知使用者；使用者若要只放寬 M5 那一步，T4 改成只給 `m5` scope 另一個值。
  - 回報線：本機任一 `Fresh-Game` 步驟、CI 的 M5 GameTest 步驟，超過約 1600 秒（35 分的約 75%）先停下報使用者。估計見 6.2、6.4。
- CI：`gh run list -R Ben513242/QuantumChamber --branch codex/m9-chamber-polish --commit <sha>`、`gh run view <id> -R Ben513242/QuantumChamber --json headSha,status,conclusion,jobs`，逐 job 看 Windows 各 job 的 conclusion（不看 run 層），並記下 M7 各段、default、M5 步驟與 `m7-validation` job 的秒數（6.2 的估算以此校正）。

## 2. 常用 focused 指令

`<root>` 一律是本次新的、在 `.superpowers/` 底下的 gitignored 路徑，不在失敗的 root 上重跑。

| 用途 | 指令 |
| --- | --- |
| JUnit 單一類別 | `pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode M6JUnit -TestClass <類別全名> -Label <唯一標籤>` |
| default GameTest（現 166 案） | `pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode GameTest -Label <標籤>`。RED 取證或診斷要只跑部分 batch 時，先設 `$env:JAVA_TOOL_OPTIONS='-Dquantumchamber.gametest.onlyBatches=<batch,…>'`（`S/gates.ps1:404-421` 依它取交集；只當取證，不當 focused 通過的證據） |
| M5 GameTest（現 60 案） | `pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode M5GameTest -Label <標籤>`（同樣可用 onlyBatches 取證） |
| M4 normal（13 案） | `pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode M4NormalGameTest -Label <標籤>` |
| M3 | `pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode M3 -Label <標籤>` |
| M4 recovery | `pwsh -NoProfile -File scripts/verification/m4-recovery-probe.ps1 -SelfTest -EvidenceRoot <root>`，再不帶 `-SelfTest` 跑一次（`S/run-all.ps1:302-305` 的寫法） |
| M7 段 | `pwsh -NoProfile -File scripts/verification/m7-ci-gametest.ps1 -Platform Windows -Segment <段> -ExpectedHead <完整SHA> -OutputRoot .superpowers/<root>/<段小寫>`，再以同參數加 `-VerifyOnly -SelfTest`，輸出 `M7_VERIFIED PASS platform=Windows segment=<段> …`。`Main` 段另含全部 `M7*Test` JUnit 與兩個 JAR。 |
| 本機逐段全跑 | `pwsh -NoProfile -File scripts/verification/gates.ps1 -Mode M7GameTest -Label <標籤>`（`-M7Segment <段>` 只跑一段） |
| M5 collapse 原生鏈 | `pwsh -NoProfile -File scripts/verification/m5-collapse-probe.ps1 -Only <chain,…>`。只有 `-Only` 為空或含 `w10` 時才做 W10 preflight 並執行固定 producer（`S/m5-collapse-probe.ps1:474`；`w11` 不觸發），這時先照 1.5 核 producer 身分與 65001。T14 之後 `-Only` 也接受 `takeover` |
| M6 原生 | `pwsh -NoProfile -File scripts/verification/m6-universe-probe.ps1 -AllEnabled`（或 `-Chain <鏈> -ExpectedMode FUNCTIONAL`，`S/README.md:584-588`） |
| M7 原生 | `pwsh -NoProfile -File scripts/verification/m7-home-probe.ps1 -DoorState <門態>`（或 `-Family <族>`），再 `-VerifySummary <m7-home-run-*.json> -ExpectedHead <完整SHA> -SelfTest` |
| main-only | `pwsh -NoProfile -File scripts/verification/m6-ci-main-only.ps1 -EvidenceRoot <root> -ExpectedHead <完整SHA>`（`S/run-all.ps1:293` 的寫法） |
| CI step 的 M7 fixture | `pwsh -NoProfile -File scripts/verification/ci-rule-check.ps1 -Label <標籤> -Workflow .github/workflows/build.yml -Step '<該段驗證 step 名稱>' -GameTestXml UNUSED-IN-M7-PATH -M5GameTestXml UNUSED-IN-M7-PATH -JUnitDir UNUSED-IN-M7-PATH -SourceRoot src/testmod/java -M7Segment <段> -M7GameTestXml <該段 root>/raw/gametest.xml`（M7 路徑不讀那三個必填參數，M9 note Step0b；`-Step` 必須等於 `S/ci-rule-check.ps1:93` 表中的名稱）；加 `-Mutation drop` 做負例；`-M7Segment Final -M7SegmentRoots <root>,…` 做最後一步的正例，少給一段做負例 |
| 完整回歸 | `pwsh -NoProfile -File scripts/verification/run-all.ps1`（自然 `END ALL exit=0 HEAD=<pin>`） |
| accept-check | `pwsh -NoProfile -File scripts/verification/m8-accept-check.ps1 -RunRoot <RUN_ROOT> -Rows 86 -Phases 172 -NegCount 826 -M7Game '<6.5 的字串>' -RecoveryPhases 25 -CollapsePhases 69 -JUnit <實測> -ExpectedHead <pin>`；T14 之後另看 SUMMARY 行的 `m9takeover=2` |

## 3. 本計畫的決定

- **[P-1] 切片順序**：
  - 資料與方塊基礎（不改玩法）：T1 方塊、屬性、資源與結構判定；T2 journal 的新結案原因；T3 projection ledger schema 2 與保護索引。
  - 外觀與生存：T4 拼板與燈號；T5 外殼合金轉換；T6 生存取得；T6A 外殼依位置裝飾、能量柱、走廊改合金（使用者第 38 題「在 T6 之後、T7 截圖之前加一片」）。
  - 門檻點：T7 材質定稿（G01）。
  - 玩法：T8 出發被拒；T9 等待提示；T10 舊列逾時；T11 一般門列逾時（T4 檔）；T12 接管；T13 接管之後的門權威、開服提醒與解除提示。
  - 驗證與收尾：T14 原生鏈（只改測試與腳本）；T15 收尾（README、整分支審查、人工 smoke、試玩版、結案文件）。
  - 理由：資料契約與方塊屬性先落地、沒有呼叫者時行為不變，後面各片只接上呼叫端；外觀寫入（T4）先於外殼轉換（T5），因為兩者共用協調器的寫入點與 testmod 暫停接點，快照正規化（第 13 節）也在 T4 一次做完；生存挖掘（T6）要用 T5 的燈條（挖下燈條格掉一般合金）；T6A 在 T6 之後（掉落表與生存挖掘的閘門已在）、T7 之前（截圖要拍到裝飾與能量柱）；材質截圖（T7）要等燈號、拼板、合金、物品都在遊戲裡出現；等待提示（T9）先於逾時（T10、T11），兩者共用 `prepareSince` 與計時純函式；接管（T12）要用 T9 的 TAKEOVER 類別與 T10 的逾時。
- **[P-2] 測試命名與歸屬**：
  - M7 類別裡的新 GameTest：每案一個 batch，命名 `m7_home_m9_<案>_windows`（`M4LegacyGameTestFilterMixin.java:46-49` 只選 `m7_home` 開頭、平台尾碼篩選）；逐案列進 `S/m7-inventory.json` 的 `windows.gametest`。新類別名必須符合 `^M7[A-Za-z0-9]*GameTests$`（`S/m7-ci-gametest.ps1:98`）並在 `TM` 註冊。
  - M5 run 的新 GameTest：每案一個 batch，命名 `m5_universe_m9_<案>`；每案照 M5 支援程式留下恰一行 `M5_UNIVERSE_CATALOG_DELTA`（`S/gates.ps1:425-469` 的 M5 oracle）。
  - default run 的新 GameTest：batch 不得以 `m4_normal_`、`m4_legacy_runtime`、`m5_universe`、`m6_universe`、`m7_home` 開頭，命名 `m9_<案>`；不得配置或物化宇宙（default 的 M4 boundary oracle 要求整個 suite 前後 catalog 與 world keys 不變，`build.gradle:177-178`）。
  - 新 JUnit 類別命名 `M9*Test`，不進 M7 inventory，在 Gradle `test`（CI `windows-native` 的建置步驟、run-all 的 `full`）執行。理由：M7 inventory 只收 `M7*Test` 並要求逐方法列出（`S/m7-ci-gametest.ps1:120` 起的 `Assert-M7JUnitDeclarations`），M9 的 JUnit 沒有必要進 M7 段，避免每片改 inventory。例外：spec 第 13 節指定改寫的既有 `M7*Test`（`M7ExploreRecordTest`、`M7HomeFeedbackTest`、`M7HomeDoorLayoutTest`、`M7ExploreDoorLayoutTest`、預算類）照改，方法名有變時同步改 inventory 的 `portable.junit`。
  - JUnit 方法只能是無參數 `void` 加 `@Test`（M7 類別的限制；M9 類別比照，方便日後搬移）。
- **[P-3] spec 指定在 default 而 default 做不到的子情境**：default run 不能配置宇宙（[P-2]），所以下列子情境改放 M5 run 或 M7 段，斷言照 spec 原文、一項不少：
  - V20：原艙的燈號序列在 default 驗到「旅程中」（燈號 3）為止；「通道開」（燈號 4、比較器 15）要有 PASSAGE_READY，改在 M5 run `M5UniversePassageGameTests`。投影艙的燈號照 spec 在 Entry 段。
  - V25：default 驗登記轉換、燈條、混合外殼、未登記與結構不完整不轉、observer、presence ACTIVE（走廊中）不轉；presence COLLAPSE 不轉與舊列永久封存解除後轉換改在 M5 run `M5UniverseProjectionGameTests`；HOME 列封存（presence BUSY）解除後轉換、一般門列永久封存＋過期 OFF 不轉改在 `M7SealReleaseGameTests`。
  - V27：default 驗未登記、有電、未協調、紅石輸入、閒置挖掘、A0r、生存拆控制器（registry 移除與掉落）、石鎬、創造模式、挖的期間重新供電；「同艙另一端有旅程」、拆控制器之後「投影 lamp＝5」、A9（舊列永久封存解除之後）改在 M5 run `M5UniverseProjectionGameTests`。
  - V25 另有「旅程中（同艙另一端有旅程、沒有永久封存）的 BUSY 不轉」：併在 `m7_home_m9_home_seal_release_converts_busy_windows` 的前段（HOME 列還在進行、尚未封存時先斷言不轉）。
  - 理由：這幾項都要宇宙或旅程列；把 default 的 boundary oracle 放寬等於縮小驗收，要先問，而換 run 不改任何斷言。搬去的 run 同樣在 run-all 與 CI 的 Windows job 內，是 fresh 世界、每 tick 至少 10 ms，條件不比 default 寬（規格席 P-M1 的判斷）。T1 的 Step 0 以讀碼確認每一項的歸屬（例如 V09 的 PARTICIPANT_BUSY 在 default 可以靠既有的 `CollapseSuspendMixin` 讓 MEASURED 停住，不必配置宇宙；推論，T8 的 RED 實證）。
  - 定性（controller 的決定，3.1 第 5 點）：這是 spec 11.1 位置欄的偏離，不是縮小驗收，不屬於要問使用者的五類；7.0 告知使用者。
- **[P-4] 測試接點（只在 testmod）**：
  - 逾時上限：production 的 `P/collapse/PrepareTimeout.limitTicks()` 回常數 6000；testmod `M/PrepareTimeoutLimitMixin` 在 HEAD 依 `G/M9TestHooks` 的設定回較小的值（只在該案設、cleanup 還原）。V01 的 JUnit 不載入 testmod，直接斷言 6000；接點不進 release JAR 由既有 artifact oracle 守。
  - 投影的外觀維護暫停（V19、V23 (4)(5)、V26、V14 的另一案）：production 把協調器投影分支的外觀維護寫入（外殼轉換（含合金的 `deco`、`facing`）、`panel`；不含燈號）集中在一個方法；testmod `M/ProjectionAppearancePauseMixin` 依 `M9TestHooks` 的座標集合取消它。
  - 出發被拒提示的開關（V09 的只讀對照）：production 的送出集中在 `P/chamber/M9Feedback` 的單一方法；testmod `M/StartRejectionPromptSwitchMixin` 依開關取消送出。
  - 同 tick 先後（V06 (2b)「逾時先」）：testmod 以 mixin 在舊列與一般門列的每 tick 推進之後執行測試給的動作（關門），讓同一個 tick 的逾時先成立；綁定方法由實作時以完整 descriptor 指定。
  - 所有 mixin 照既有慣例明寫 `require=1`，target 改名時開服即失敗；每片新增 mixin 都要登記在 `TMX`（列在該片的修改清單）。
- **[P-5] 依賴材質細節的斷言延到 T7 之後**：spec 5.4 的光照值、5.5 的合金變化圖張數 N、Controller 底面要不要畫燈都在 G01 可調（spec 5.6）。T7 之前只斷言不會因截圖而改的關係：Controller `lamp=0` 不發光、其他燈號發光；門板只有「關門、拼好、不是回家門、在十字上」的 9 格發光；合金依 `deco`：光條類發光、通風口與格柵與一般合金不發光（spec 文末修訂 R-4）；N 在 2～4 之間而且每個列出的模型與材質都存在。精確的光照值、N 與底面的斷言在 T7 使用者確認之後加入（`J/chamber/M9LightLevelTest`）。能量柱的顏色、scale、每格數量的定稿值同樣在 T7 之後（`M9ColumnPatternTest`；T6A 只斷言類型、紫色、範圍與每次至多 12 個的上限）。檔名、state→模型的對應、texture 變數名由 spec 固定，不屬材質細節，T1 就斷言。
- **[P-6] 共用元件**：
  - `P/chamber/DoorPanels`：門板位置公式（spec 5.2）、chamber 端的寫入旗標常數（與 `ProjectionWriter.FLAGS` 同值，`collapse/ProjectionWriter.java:49`；chamber 不 import collapse）。
  - `P/chamber/ChamberLamp`：(`ChamberState`, 是否 Dead) → lamp 的純函式（V21）。
  - `P/chamber/ShellTargets`：spec 文末修訂 R-3 的裝飾表（唯一的一份；v1.4 之前是燈條格位置）、`target(Direction, x, y, z)` 與外殼轉換，協調器、`ProjectionWriter` 與走廊入口艙（`SessionEntranceAllocator`）共用。collapse 可以 import chamber（讀碼：`J/collapse/ChamberCollapseDependencyGuardTest` 只禁 chamber 引用 collapse，:16-43）。
  - `P/chamber/ChamberColumnPattern`：能量柱的樣本（純函式，V33；T6A）。
  - 不改 `ChamberPowerCoordinator.SessionActions`、`EntryActions` 兩個介面（:422-434，方法都是 abstract，fake 在 `ChamberPowerCoordinatorTest`、`M7RearmLatchTest`、`M7EntryCoordinatorTest`）：燈號、拼板、外殼轉換與被拒原因的 consume 都在 `refreshNow` 裡直接呼叫 gateway 或新的 helper。實作若證明必須加介面方法，三個測試檔一起列進該片的修改清單（後兩者在 M7 inventory，方法名不變就不必改 inventory）。
  - `P/chamber/M9Feedback`：M9 的 15 則提示（spec 第 10 節）與送出（送不出只記 DEBUG，比照 `M7HomeFeedback.actionbar`）。`M7HomeFeedback` 與它的 key 不動。
  - `P/collapse/PrepareTimeout`：上限、逾時判定與等待提示時點的純函式（V01）。
  - 投影的核實與 Dead 共用一次端點核對（spec 5.3「plan 決定做法」）：`ChamberSessionGateway` 加 `entryStatus(world, controller)`（VERIFIED／DEAD／UNVERIFIED，預設由既有的 `entryVerified` 推得、不會回 DEAD），`deadChamber(world, controller)` 預設等於 `entryStatus==DEAD`；`SuperpositionSessionManager` 以一次 `HomeEndpointAuthority` 核對算出三者。協調器投影分支每次刷新只呼叫一次。
  - [D-42] 的「接管後還沒 checkpoint」記號放在 `CollapseAuthorities`（spec「例如 CollapseAuthorities 旁」）：兩個 `DestinationPreparer` 都持有同一個 server instance 的 `CollapseAuthorities`，生命週期一致，不必新增 per-server 狀態。
- **[P-7] 「新 key 落在其他艙占用的位置」的規則延到 T12**：spec 7.1 的 `ProjectionLedger.with` 不變量與 `writeProjection` 對這種新 key 回 `CORRUPT`（[D-30]），在接管存在之前會改變既有存檔的行為（spec 4.1 最後一點的既有不唯一位置，原本會寫 PENDING，之後會封存）。所以 T3 只做 schema 2、SUPERSEDED、接管寫入方法（尚無呼叫者）、SUPERSEDED key 的前置判斷與索引；占用位置的兩條規則與接管同一片（T12）落地。
- **[P-8] 中間版本的暫時狀態**（不會出貨：T15 之前不合併 main、不作試玩版；使用者若要中途試玩，先告知當時的狀態）：
  - T1 之後：合金只在創造物品欄、挖不動（強度仍比照基岩）；材質是暫定圖。
  - T4、T5 之後：燈號、拼板、合金外殼出現；材質仍暫定。
  - T6 之後：生存取得與挖掘可用；材質仍暫定，直到 T7 使用者確認。
  - T6A 之後：外殼裝飾、能量柱、走廊合金出現；材質仍暫定，直到 T7 使用者確認。
  - T9 之後：等待提示；T10、T11 之後才有逾時取消。
  - T12 之後：接管可用；被接管外殼上舊艙的永久封存列，開服時仍可能改那扇門（T13 補門權威）。
- **[P-9] accept-check 沿用 `S/m8-accept-check.ps1`，不另寫 M9 版**：它的參數（列數、phase、負控、`m7game`、recovery、`m5collapse`、JUnit、HEAD）已涵蓋 M9 會變的每一項；M9 不新增 M7 原生列，`-Rows 86 -Phases 172 -NegCount 826` 不變，只有 `-M7Game`、`-CollapsePhases`、`-JUnit` 隨 task 改（6.5）。T15 另跑一次舊值負控。
- **[P-10] GameTest 段的分配**：使用者第 32 題選「加 4 段，工作上限 90→150 分（建議）」（第 7 節 Q3）：加 4 段（`ExploreEntry`、`PrepareWait`、`PrepareTimeout`、`SealRelease`），其中 `PrepareWait`、`PrepareTimeout` 是新類別；`m7-validation` job 的上限由 T8 的 CI commit 改成 150 分。fix1 依重算（6.2）把原本的一段 PrepareWait 拆成兩段，因為等待提示與逾時合在一段估約 490 秒，超過回報線。6.1 的替代分配只保留為紀錄，不使用。
- **[P-11] M7 段裡的長案每 1000 ticks 記一則進度**（技術席 PT-M8 改成通則）：M7 段的 Gradle 呼叫有 90 秒無輸出逾時（`S/gates.ps1:234`、`:242`，M7Runtime 模式啟用 idle 檢查），M7 run 每 tick 至少 10 ms（`build.gradle:197`）。所以 M7 段裡預期超過約 60 秒的案，都由 testmod 每 1000 ticks 記一則 INFO（`M9_LONG_CASE_PROGRESS case=… tick=…`）。已知的兩案：
  - HOME 列「超過 6000 ticks 仍不取消」（V07）：不用縮短上限的接點，照 spec 字面實際等過 6000 ticks（至少 60 秒），tickLimit 7500；
  - 一般門列的「取消寫不出去、重試次數有上限」（V06 (1)）：要在固定的 N ticks 內數退避次數，WARN 又去重。
  M5 run 與 default run 經 `Fresh-Game`，沒有 idle 檢查（`S/gates.ps1:317`），不需要。GameTest server 的 log 會進 Gradle 的 stdout 是推論（規格席審查讀碼：`Invoke-Gradle` 每讀到一行就更新 `lastActivity`），以第一次跑該案時的 `stdout.log` 確認。
- **[P-12] 既有測試的 actionbar 過濾一次做完**：spec 第 13 節「濾掉 `message.quantumchamber.m9.` 開頭的 key」在第一個會送 m9 提示的 task（T6）對 T1 盤點出的所有 `overlays()` 精確清單一次套用；過濾只看這個前首碼，m9 之前不存在這種 key，所以提前套用不會藏住差異。
- **[P-13] UNSTABLE 等待的 GameTest**（V07）：先以既有的再驗修復 fixture 試做，限 60 分鐘；做不出可重複的 fixture，改以 V08 的 JUnit 涵蓋。spec V07 規定理由寫在 plan：這時 controller 同步改本計畫 T9 的案例清單與第 9 節的 V 對應表，寫明理由（spec 允許，規格席 M-5）。
- **[P-14] V06 (2)「同一 tick 參與者關門與到期」分兩案**：(2a) 參與者先（測試在 tick 內開關門，早於塌縮流程的 END tick，必然先成立）；(2b) 逾時先（以 [P-4] 的接點在推進之後才關門）。spec 寫「恰一個終局，…或…」，兩種順序各驗一次，斷言照原文。（2026-12-11 23:4x：T10 Step 0 讀碼的 (2b) 終態和原字句不同，使用者選「照現行程式，改驗收字句（建議）」，spec V06 (2) 已改；T11 的同類情況照同一個選擇處理，結構不同時再問。原文見 M9 note。）
  - (2b) 的預期終態要先讀碼定下（技術席 PT-M13）：逾時終局之後列已不在，同一 tick 的開關門是一般門切換；此時門可能仍是 sealed 量子膜（`OPEN_AFTER_TERMINAL` 排在之後，`OriginDoors.java:730-731`；新 session 開始時會放棄那次改門，`:863-866`），玩家這一下可能就是「由開切成關」而滿足 latch 的親手關門（推論）。T10、T11 的 Step 0 讀 `OriginDoors.openDoor`、待套用門的處理與 latch 的清除點（一般門列讀 `HomeClosure.converge` 與 B latch），寫下這一案的門、latch 與「出發或不出發」的斷言。結論若與 spec V06 的「一般開門（逾時先）」不同，依 [R⑦] 先問使用者，不自行改斷言。
- **[P-15] T7 只有圖素與模型幾何時走一席審查**（1.3 第三列）：blockstate、模型與材質只在 client 載入，server 端的行為、存檔與 GameTest 都不受影響；最終 code pin 的完整回歸（完成定義 (b)）照跑，材質另有使用者確認（G01）。光照值、名稱或 N 有改時含 Java 或 lang，照 production 門檻。note「流程」節只分兩類，這是本計畫加的第三類（規格席 P-M9）。

### 3.1 controller 的決定（2026-12-10，plan fix1；不是使用者裁示）

1. **T14 原生鏈不打壞 W10 與 run-all**（技術席 PT-C1）：優先採「既有 69 個 phase 的 W10 核對與 run-all 的 `$expectedCollapse` 一個字都不改」的做法：新鏈放進獨立的 phase 表，run-all 另加對應的 summary 欄位。讀碼之後判斷做不到，才改成「以 producer 固定的 69 項逐項核對 producer 那一份 halt」，並證明不是放寬。不論哪一種，T14 的修改清單都列出 run-all 等全部要改的檔；定向驗證加 `-Only w10,takeover` 與 summary 核對；Q5 用白話告訴使用者。PT-M1、PT-M14 一併處理。本計畫的落實見 T14。
2. **兩個「加 `NOTIFY_NEIGHBORS`」的 mutation 改成殺得掉的版本**（PT-I1），寫明殺手與觀察時點（T4、T5）。
3. **V29 的勘誤**（PT-I2）：「凋零 `World.breakBlock` 沒有掉落」和 spec 6.1.8 矛盾，改成斷言凋零破壞不了這三種方塊，防複製的目的不變。這是改 spec 的驗收字句，列為第 7 節 Q7 問使用者；使用者第 36 題選「同意這樣改（建議）」，已寫進 spec 文末的「勘誤（2026-12-10，plan 審查後；使用者第 36 題同意）」節（v1.3 勘誤），T6 照勘誤節驗收。
4. **V07 的一般門列 TAKEOVER 等待補具名案例**（P-I1）：T12 加 `m7_home_m9_general_wait_takeover_windows`，不縮小驗收；改正檔頭「沒有一處縮小驗收」的根據。
5. **[P-3] 換 run 不是縮小驗收**（P-M1）：default run 不能建宇宙（`build.gradle:177-178`），斷言一項不少，不屬於要問使用者的五類；檔頭改寫「衝突時以 spec 為準」那一句，明列位置偏離與理由。
6. **重算 M5 步驟與 PrepareWait 段的估時**（PT-M7、PT-M9）：含長案加成，加本機 `Fresh-Game` 1200 秒的回報線；Q4 的數字依重算調整，讓建議項有合理餘量，不讓第一次 CI 就觸發停點。使用者第 33 題選「CI 與本機都改成 35 分（建議）」之後：CI 的 M5 步驟 20→35 分、本機 `Fresh-Game` 1200→2100 秒，兩邊的回報線都是約 1600 秒（1.5、6.2、6.4；T4 的 CI commit）。
7. **第 7 節題目整體**（P-M2、P-M3）：白話、每題能獨立讀懂、建議項放第一個；Q1 表補 `HomeClosure` 類別說明的入口清單；題目總數不超過 7 題。（已問：使用者第 30～36 題，第 7 節改寫成裁示紀錄。）
8. **只影響 testmod 的 Gradle run 設定比照腳本**（規格席 F-M2，plan fix2）：`build.gradle` 裡只為 testmod 的 GameTest 或原生 probe 新增或調整的 run 設定（例如 T14 的 `m9Takeover` run、新的 GameTest 段 run 參數），算「只改測試、腳本或文件」那一類（1.3 第二列），不算 production。條件：同一片以 main-only 核對 release JAR 不受影響（既有 artifact oracle：release／sources JAR 不含 testmod、gametest、fault mixin 或 testmod probe class，`ModPresenceProbe` 例外照舊）；核對不過，或改到 main 的 source set、依賴、`processResources`、jar 任務，就照 production 門檻。

## 4. 檔案責任圖

| 責任 | 主要檔案 |
| --- | --- |
| 方塊、屬性、註冊 | `P/registry/{ModBlocks,ModItems}.java`、新 `P/chamber/AdaptiveAlloyBlock.java`、`P/chamber/{QuantumBulkheadBlock,ChamberControllerBlock,WorldChamberBlockView,ChamberCell,ChamberDetector}.java` |
| 外觀維護寫入（拼板、燈號、外殼轉換） | `P/chamber/{ChamberPowerCoordinator,WorldChamberDoorAdapter,ChamberSessionGateway}.java`、新 `P/chamber/{DoorPanels,ChamberLamp,ShellTargets}.java`、`P/collapse/ProjectionWriter.java`、`P/superposition/SuperpositionSessionManager.java` |
| 生存取得與挖掘 | 新 `P/chamber/SurvivalMining.java`、`P/chamber/{ChamberMaintenanceInteraction,ChamberLifecycleService}.java`、`P/QuantumSuperpositionMod.java`、`D/quantumchamber/{recipe,loot_table,advancement}/…`、`D/minecraft/tags/block/…` |
| 外殼依位置裝飾、能量柱、走廊合金（T6A） | `P/chamber/{AdaptiveAlloyBlock,ShellTargets,ChamberControllerBlock}.java`、新 `P/chamber/{ChamberColumnPattern,ChamberColumnEmitter}.java`、`P/collapse/ProjectionWriter.java`、`P/corridor/{CorridorGeometry,SessionEntranceAllocator}.java`、`R/blockstates/adaptive_alloy.json`、`R/models/block/adaptive_alloy_*.json`、`R/textures/block/adaptive_alloy_*.png` |
| 提示 | 新 `P/chamber/M9Feedback.java`、`R/lang/{zh_tw,en_us}.json` |
| 出發被拒 | `P/superposition/SuperpositionSessionManager.java`、`P/chamber/{ChamberPowerCoordinator,ChamberSessionGateway,ChamberControllerBlock}.java` |
| 等待與逾時 | 新 `P/collapse/{PrepareTimeout,WaitReason}.java`、`P/collapse/{DestinationPreparer,CollapseService,OriginDoors,HomePassage}.java`、`P/persistence/SessionRecoveryState.java` |
| 一般門列逾時的資料與收尾 | `P/persistence/{HomeSessionRecord,HomeJournalCodec,HomeJournalBudget}.java`、T4 檔 `P/collapse/HomeClosure.java` |
| 接管 | `P/collapse/{ProjectionLedger,CollapseAuthorities,ProjectionProtectionIndex,DestinationPreparer,HomeEndpointAuthority,OriginDoors,HomePassage,CollapseService}.java`、`P/superposition/SuperpositionSessionManager.java` |
| 驗證接線 | `S/{m7-inventory.json,m7-ci-gametest.ps1,ci-rule-check.ps1,m5-collapse-probe.ps1,run-all.ps1,README.md}`、`W`、`TM`、`TMX`、`build.gradle`（T14 的 `m9Takeover` run） |
| 接管之後重啟的原生鏈（T14） | 新 `G/{M9TakeoverRecoveryProbe,M5CollapseTakeoverChain}.java`、`G/M5CollapseRun.java`（`Configuration.read` 參數化） |

### 4.1 既有測試的承接（spec 第 13 節 → task）

T1 的 Step 0 以 grep 重新盤點全部類別（含 spec 未列的），結果寫在 SDD `t1/inventory.md`；新發現的依 spec 第 13 節通則歸到下表的 task。

| spec 第 13 節的列 | 處理的 task | 承接 |
| --- | --- | --- |
| `M7ExploreRecordTest.m7EnumsUnchanged`（`J/persistence/M7ExploreRecordTest.java:379-385`） | T2 | V02 |
| `MembraneStateTest.blockstateMapsEveryStateToExactlyOneModel`（:463-501） | T1 | V18 |
| `Minecraft121SettingsCanonicalizerTest.blockLeafRejectsForeignSourceBlock`（:1474-1486） | T1 | — |
| `M7HomeDoorLayoutTest`（:287-295）、`M7ExploreDoorLayoutTest`（:216-221） | T1 | V19 |
| `M7HomeFeedbackTest` 的 `PREFIXES`（:31） | T6 | V08 |
| `M5GameTestSupport.projectionTarget`／`projectionMismatches`（`G/M5GameTestSupport.java:1063-1085`） | T4（門格 `panel`、Controller 只比方塊與 `FACING`）、T5（外殼合金、燈條） | V19、V26 |
| `M7HomePassageSupport.chamberSnapshot` 的 13 個使用處（:124-134） | T4（三個屬性一起正規化） | V19、V20、V25 |
| 其他以完整 `BlockState.equals` 比門格或 Controller 的斷言 | T4 | V19、V20 |
| 以精確清單或空集合斷言 actionbar 的案例 | T6（[P-12]） | V07、V09 |
| 讀「已拆除艙的永久封存列」開服提醒 ERROR 的案例 | T13 | V16 |
| 同一 PREPARE 段等待超過 6000 ticks 的案例 | T10（舊列）、T11（一般門列） | — |
| `MembraneStateTest.everyOpenAndMembraneWriteGoesThroughTheBulkheadGuards`（:569-617） | 一字不改（spec 第 13 節「不改」）；`PANEL` 守門放在 T1 新增的 `M9AppearanceWriteGuardTest`，`LAMP` 與旗標守門在 T4 加進同一類別（規格席 P-M8） | V18 |
| `MembraneStateTest.homeModelIsTheBulkheadModelWithOneExistingTextureSwapped` | T1 確認不失敗 | — |
| 預算 JUnit 與 `M7ExploreCloseDecisionTest` | T2（峰值若改變，依實測更新並寫明理由，不放寬上限） | V03 |
| 既有 `PROJECTION_CONFLICT` 案例 | T12 確認不失敗 | V13 |
| `S/m7-inventory.json` 與 gate 的 exact 集合、M5 collapse 的鏈數 | 每一片同步；T14 另立 phase 表，既有 69 個 phase 不動 | — |
| 非 T4 的 testmod 蓋艙 fixture（以基岩蓋艙，spec 列 10 處，加上 `M6RandomProbePhases.java:897`，技術席 PT-M10） | T5 | — |
| 以基岩斷言原艙外殼（`M1ChamberGameTests.java:621`、`:1342-1343`、`M11PersistenceProbe.java:112`、`M12PersistenceProbe.java:104`） | T5 | V24、V25 |
| 以基岩斷言投影外殼（`M5UniverseProjectionGameTests.java:460`、`:533`、`:766`；`M5CollapseWindows.java:811`、`:824`、`:849`、`:1331`、`:1431`、`:1438`；`M5CollapseFixture.java:81`；`M5CollapseRevisitChains.java:113`） | T5 | V26 |
| `M1ChamberGameTests.java:644-650`（生存攻擊不拆除） | T6：既有案保留，情境明寫為「有電或還沒核對」、斷言一字不改（該案 :650 之後的創造模式與投影不符等斷言也照留）；新案只加「OFF、已核對時生存拆除」（規格席 P-M8） | V27 |
| 依 `Settings.copy(BEDROCK)` 推得的方塊設定斷言 | T1（強度不變的部分）、T6（強度與掉落） | V31 |
| M6 same-seed 比較的取樣範圍是否含艙體（[Ctl-fix1-19]） | T5 Step 0（技術席讀碼：取樣是 chunk (32,32) 的 x、z 512～527 與 CARVERS 的 16384～16399，`M6ProfileProbePhases.java:243-260`、`:311-322`；艙在 (8,80,8)，`:507`。不含艙體，Step 0 核對後即可結案） | — |
| testmod 以玩家放置物品在非原版維度放三種方塊 | T6 Step 0 | V28 |
| T1／T5 的合金 JUnit（`M9BlockStateResourceTest` 含 `:144`、`:158` 的狀態總數、`M9StructureJudgmentTest`、`M9AppearanceWriteGuardTest` 的 `STRIP`→`DECO`）（spec 修訂 R-13） | T6A | V18、V24、V31 |
| `M5GameTestSupport.projectionTarget`／`projectionMismatches` 與外殼 helper、`M7HomePassageSupport.chamberSnapshot` 的合金正規化、T5 的 14 案（含 `M1ChamberGameTests.java:1724`、`:1773` 的 INFO 格數）、T6 引用 `strip` 的斷言（spec 修訂 R-13） | T6A | V25、V26、V27 |
| `M7HomeDoorLayoutTest`、`M7ExploreDoorLayoutTest` 的走廊基岩期望與 digest；`M2CorridorGameTests` 的 9 處基岩斷言（spec 修訂 R-13） | T6A | V34 |

---

## 5. Tasks

### Task 1：方塊、屬性、資源與結構判定的基礎

**規模** M｜**T4 檔** 否｜**審查** 兩席｜**依賴** 無；開始前要有第 7 節的裁示

**Step 0（全 M9 的盤點，只寫 SDD `t1/inventory.md`，不改 tracked）**
- spec 第 13 節逐列 grep：`chamberSnapshot`、`snapshotDiff` 與其他以 `Map` 存 `BlockState` 的快照；`overlays()`；裸字 `BEDROCK` 與 `"minecraft:bedrock"`（完整限定名與三元式也要抓到，例如 `M6RandomProbePhases.java:897`；testmod 17 個檔），逐處分成蓋艙 fixture、外殼斷言、世界底層的原版基岩、走廊（走廊不改）四類；以完整 `BlockState.equals`／`getCachedState().equals` 比門格或 Controller 的斷言；`STARTUP_REMINDER` 與「開服時的提醒」；tickLimit 或 hold 讓同一 PREPARE 段超過 6000 ticks 的案例；Controller 狀態數或「只有 facing」的斷言；`Settings.copy(Blocks.BEDROCK)` 推得的斷言。每案標失敗原因、承接的 V、處理的 task（4.1）。
- 讀碼確認 [P-3] 各子情境的 run；V09 五類在 default 與 M7 段各用什麼 fixture（`CheckpointPlatformFault`、走廊容量、discovery 讀不到或 `/reload` hold、初始 ARMING 寫出故障）；V30 的進度觸發在 GameTest 的假玩家上是否成立（`inventory_changed`，未核；不成立時停下回報 controller，因為改成只驗 JSON 是縮小驗收）。
- canonicalizer JUnit 的 `:188` 註解與 `:1480`、`:1485` 的 fixture，加了合金之後是否仍成立（spec fix1 報告推論不失敗）。

**新增**　`P/chamber/AdaptiveAlloyBlock.java`（`STRIP`＝`BooleanProperty`，預設 false；luminance 依 [P-5] 的關係，初值取 spec 5.4）；`J/chamber/M9BlockStateResourceTest.java`（V18 的結構與資源部分）、`J/chamber/M9StructureJudgmentTest.java`（V24 的判定部分）、`J/registry/M9BlockSettingsTest.java`（V31 中不隨 T6 改的部分）、`J/chamber/M9LangTest.java`（方塊名稱；之後各片追加 key）、`J/chamber/M9AppearanceWriteGuardTest.java`（本片只有 `PANEL` 守門，T4 再加 `LAMP` 與旗標）；資源：`R/blockstates/adaptive_alloy.json`、`R/models/block/quantum_bulkhead_cross_template.json`、`quantum_bulkhead_cross_1.json`～`_25.json`、`chamber_controller_template.json`、`chamber_controller_idle.json`、`_ready.json`、`_active.json`、`_passage.json`、`_dead.json`、`adaptive_alloy_1.json`～`_N.json`（N 暫定 3）、`adaptive_alloy_strip.json`、`R/models/item/adaptive_alloy.json`、`R/textures/block/quantum_door_cross_00.png`～`_24.png`、`chamber_controller_face.png`、`chamber_lamp_{off,idle,ready,active,passage,dead}.png`、`adaptive_alloy_1.png`～`_N.png`、`adaptive_alloy_strip.png`（全部是暫定圖，16×16，依 `docs/mc量子盒構造1～4.png` 的配色）；`D/minecraft/tags/block/wither_immune.json`、`dragon_immune.json`（`"replace": false`，列三個方塊）。

**修改**
- `P/registry/ModBlocks.java`：註冊合金；三種方塊改成明確的 `Settings`（不再 `copy(BEDROCK)`）：本 task **維持**基岩的強度（不可破壞、抗性 3,600,000）與「沒有掉落」、`PistonBehavior.BLOCK`、`allowsSpawning(never)`、金屬類聲音（`BlockSoundGroup.NETHERITE`，[Ctl-fix1-24] 的具體值由本計畫定）、luminance 依狀態。強度、`requiresTool` 與掉落表在 T6 一起改（避免中間版本出現能挖、能掉卻沒有閘門的狀態）。不得引用 `ModItems`。
- `P/registry/ModItems.java`：合金的物品、紅石分頁。
- `P/chamber/QuantumBulkheadBlock.java`：`PANEL`＝`IntProperty.of("panel",0,25)`、`withPanel(state, panel)`（唯一寫 `PANEL` 的方法）；`withOpen`／`withDoor` 不動 `panel`。
- `P/chamber/ChamberControllerBlock.java`：`LAMP`＝`IntProperty.of("lamp",0,5)`（本 task 不寫）。
- `P/chamber/WorldChamberBlockView.java`：合金（任何 `strip`）對到 `ChamberCell.BEDROCK`；`ChamberCell.java`、`ChamberDetector.java` 只改 Javadoc（「外殼格」）。
- `R/blockstates/quantum_bulkhead.json`、`chamber_controller.json`、`R/models/block/chamber_controller.json`（lamp 0；`base`、`particle` 改合金材質）、`R/lang/zh_tw.json`、`en_us.json`（`block.quantumchamber.adaptive_alloy`）。
- 既有測試（4.1）：`J/chamber/MembraneStateTest.java`（只改 `blockstateMapsEveryStateToExactlyOneModel` 的 :467 期望數 520 與關門時的模型對照；`everyOpenAndMembraneWriteGoesThroughTheBulkheadGuards` 一字不改）、`J/universe/Minecraft121SettingsCanonicalizerTest.java`（:1474-1486 的前提）、`J/corridor/M7HomeDoorLayoutTest.java`、`J/corridor/M7ExploreDoorLayoutTest.java`（`panel=0`、`lamp=0` 比照 `home_marker=false` 視同沒有，另加「走廊幾何的每個 bulkhead `panel` 為 0、每個 Controller `lamp` 為 0」的斷言；新增方法時同步 `S/m7-inventory.json`）。

**具名 RED（V18、V24 的結構部分）**　`M9BlockStateResourceTest#bulkheadHasFiveHundredTwentyStates`（現為 20）、`#controllerHasTwentyFourStates`、`#alloyHasTwoStrips`、`#everyStateMapsToExactlyOneSpecifiedModel`、`#oldNbtWithoutNewPropertiesDecodesToDefaults`（`NbtHelper.toBlockState` 與 `BlockState.CODEC` 兩條）、`#everyReferencedModelAndTextureExistsAndIs16`；`M9StructureJudgmentTest#bedrockAlloyAndMixedShellsAreValid`、`#anyOtherShellBlockIsShellMissing`、`#alloyMapsToShellCellRegardlessOfStrip`；`M9BlockSettingsTest#resistancePistonSpawnAndSound`、`#modBlocksDoesNotReferenceModItems`（原始碼守門）；`M9BlockStateResourceTest#lightRelations`（[P-5] 的關係，不含精確值）；`M9AppearanceWriteGuardTest#panelOnlyViaWithPanel`（原始碼守門）。合金還不存在時以編譯失敗當 RED，記下 root。

**步驟**
- [ ] S0：上面的盤點；交 controller 核對分配後才寫程式。
- [ ] S1：寫 RED，跑 `gates.ps1 -Mode M6JUnit -TestClass` 各類別，記 RED root。
- [ ] S2：方塊、屬性、Settings、註冊、`WorldChamberBlockView`；JUnit GREEN。
- [ ] S3：blockstate、模型、暫定材質、tag、lang；資源測試 GREEN。
- [ ] S4：既有測試的精確替換（4.1 屬 T1 的列）。
- [ ] S5：mutation（下表），逐項還原。
- [ ] S6：focused、凍結 pin、完整回歸、accept-check。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| `cellAt` 不把合金對到外殼格 | `M9StructureJudgmentTest#bedrockAlloyAndMixedShellsAreValid` |
| `PANEL` 的範圍改成 0～24 | `M9BlockStateResourceTest#bulkheadHasFiveHundredTwentyStates`、`MembraneStateTest.blockstateMapsEveryStateToExactlyOneModel` |
| blockstate JSON 的 `panel=7` 對到 `quantum_bulkhead_cross_8` | `#everyStateMapsToExactlyOneSpecifiedModel` |
| Controller `lamp=0` 的 luminance 改成非 0 | `#lightRelations` |
| 合金的 `STRIP` 預設 true | `#oldNbtWithoutNewPropertiesDecodesToDefaults` |
| `ModBlocks` 加一個 `ModItems` 的引用 | `M9BlockSettingsTest#modBlocksDoesNotReferenceModItems` |

**focused**　JUnit：上列新類別、`MembraneStateTest`、`Minecraft121SettingsCanonicalizerTest`、`ChamberDetectorTest`、`ChamberLocatorTest`；`gates.ps1 -Mode GameTest`（default 全部，結構判定到處都用）；M7 段 `Main`（`M7HomeDoorLayoutTest`、`M7ExploreDoorLayoutTest` 在其中）。

**門檻**　production。accept-check：`-Rows 86 -Phases 172 -NegCount 826 -M7Game '<M8 最終字串>' -RecoveryPhases 25 -CollapsePhases 69 -JUnit <實測>`（6.5）。

**commit**　`test(m9): 方塊與結構判定 RED`（本機）→ `feat(m9): 自適應合金、門板位置與燈號屬性、結構判定接受合金`。

### Task 2：journal 的新結案原因 PREPARE_TIMEOUT（資料契約，不改行為）

**規模** S～M｜**T4 檔** 否｜**審查** 兩席｜**依賴** 無

**新增**　`J/persistence/M9PrepareTimeoutRecordTest.java`（V02 的資料部分）、`J/persistence/M9PrepareTimeoutBudgetTest.java`（V03）。

**修改**　`P/persistence/HomeSessionRecord.java`（`CloseReason` 最後追加 `PREPARE_TIMEOUT`；`Evidence` 加 `PrepareTimedOut(long observedAtGameTime)`；`validateClose` 依 spec 7.2 的條件，簽章改成能拿到 Explore）、`P/persistence/HomeJournalCodec.java`（`Evidence` 的 `{Kind:"PREPARE_TIMEOUT",ObservedAtGameTime}` exact keys）、`P/persistence/HomeJournalBudget.java`（`homeShapes` 略過、`generalShapes` 的 READY 迴圈略過並在 UNIVERSE 加一個形狀、`close()` 加證據；[D-5]）；既有：`J/persistence/M7ExploreRecordTest.java`（`m7EnumsUnchanged` 改名為 `m9EnumSets`：`CloseReason` 期望清單最後加 `PREPARE_TIMEOUT`，`Seal`、`ExploreSeal` 不變）、`S/m7-inventory.json`（同步改名）；預算類既有 JUnit 只在峰值改變時依實測更新並寫理由。`HomeReceiptStore.java` 預計不改（收據經同一個 codec 寫 CloseIntent，讀碼 `persistence/HomeReceiptStore.java:91`），往返由測試證明。

**具名 RED**
- `M9PrepareTimeoutRecordTest`：`#closeRoundTripsWithExactKeys`、`#receiptRoundTripsWithExactKeys`、拒絕：`#rejectsHomeRow`（RecordVersion 2）、`#rejectsSourceRow`、`#rejectsPassageReady`、`#rejectsSealed`、`#rejectsCloseIfClearDoorGoal`、`#rejectsObservedBeforeCommit`、`#rejectsClosedBeforeObserved`、`#rejectsEvidenceWithExtraOrMissingKeys`、`#rejectsEvidenceKindMismatch`、`#rejectsWhenNotAllReturnedOrLeaseHeldOrCrossed`。
- `M9PrepareTimeoutBudgetTest`：`#m7RowShapesExcludeTimeout`、`#generalUniverseRowHasOneTimeoutShape`、`#sourceRowHasNoTimeoutShape`、`#allShapesConstruct`、`#requireReservedNeverThrowsExceptCapacity`（M7 列、一般門列各狀態，含每一種 `ExploreSeal`）、`#timeoutCloseFitsReserveNearLimit`；耗時照 M8 V19 的上限。

**步驟**
- [ ] S0：讀 spec 2.3（一般門列）、7.2、[D-4]、[D-5]；M7 spec §9.2 的 CLOSE 驗證表。
- [ ] S1：RED；記 RED root。
- [ ] S2：型別、codec、驗證；資料 JUnit GREEN。
- [ ] S3：預算；預算 JUnit GREEN；既有預算 JUnit 與 `M7ExploreCloseDecisionTest` 照跑。
- [ ] S4：mutation、focused、凍結 pin、完整回歸。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| `validateClose` 接受 RecordVersion 2 的 `PREPARE_TIMEOUT` | `#rejectsHomeRow` |
| 接受 `DoorGoal`＝CLOSE_IF_CLEAR_ELSE_OPEN | `#rejectsCloseIfClearDoorGoal` |
| 拿掉 `ObservedAt ≥ CommittedAt` | `#rejectsObservedBeforeCommit` |
| codec 不核 Evidence 的 exact keys | `#rejectsEvidenceWithExtraOrMissingKeys` |
| `generalShapes` 不加逾時形狀 | `#generalUniverseRowHasOneTimeoutShape` |
| `close()` 不處理 `PREPARE_TIMEOUT`（落到 `RootReason` 的 default） | `#requireReservedNeverThrowsExceptCapacity` |

**focused**　JUnit：兩個新類別、`M7ExploreRecordTest`、`M7HomeJournalTest`、`M7CloseMatrixTest`、`M7ExploreBudgetTest`、`M7BudgetSpikeTest`、`M7ExploreCloseDecisionTest`；M7 段 `Main`、`Scale`（`M7ExploreBudgetScaleTest`）。

**門檻**　production。

**commit**　`test(m9): PREPARE_TIMEOUT 資料契約 RED`（本機）→ `feat(m9): journal 加 PREPARE_TIMEOUT 結案原因`。

### Task 3：projection ledger schema 2 與保護索引的 site 對齊（資料契約，不改行為）

**規模** M｜**T4 檔** 否｜**審查** 兩席｜**依賴** 無

**新增**　`J/collapse/M9ProjectionLedgerSchemaTest.java`（V11 中與占用位置無關的部分）、`J/collapse/M9ProjectionIndexSiteTest.java`（V12）、`J/collapse/M9ConvergeProjectionDecisionTest.java`。

**修改**
- `P/collapse/ProjectionLedger.java`：`SchemaVersion` 1 或 2；`SUPERSEDED`＋`SupersededBy`；驗證（schema 與內容的 ⇔、`SupersededBy` 不等於自己而且同宇宙同位置有那座艙的紀錄、SUPERSEDED 是終態）；寫出版本依內容；占用位置的新 key 規則**不在本 task**（[P-7]）。
- `P/collapse/CollapseAuthorities.java`：接管寫入方法（先 `gate(projection)`、再既有的 `checkedWrite`；本 task 沒有呼叫者）；ledger 已達 `MAX_ENTRIES` 而要追加時回 `CORRUPT`；`writeProjection` 在 UNCHANGED／ALREADY_COMPLETE 之前判斷「要寫的 key 已是 SUPERSEDED」回 `CORRUPT`。
- `P/collapse/ProjectionProtectionIndex.java`：`load`、`confirmed`、`protects`、`intersecting`、`uniqueSite`、`projectionController` 一律不含 SUPERSEDED；新增 `reconcileSite(world, site, confirmedAtSite)`（同一次 snapshot 替換、冪等、只在 server thread）。
- `P/collapse/HomePassage.java`：`convergeProjection`（:463-475）讀到 SUPERSEDED 時略過、只把成功的結果交給索引；判斷抽成純函式給 JUnit。

**具名 RED**　`M9ProjectionLedgerSchemaTest`：`#exactKeysBySupersededStatus`、`#schemaOneRejectsSuperseded`、`#schemaTwoRequiresSuperseded`、`#rejectsSelfSupersede`、`#rejectsSupersededByWithoutSameSiteEntry`、`#rejectsMissingOrExtraSupersededBy`、`#readsM8SchemaOneUnchanged`、`#writesSchemaOneBytesIdenticalWithoutSuperseded`、`#supersededIsTerminal`、`#takeoverWriteTransitions`（PENDING／COMPLETE→SUPERSEDED；本艙新 key 直接 COMPLETE 只在接管寫入；本艙 PENDING 前進為 COMPLETE）、`#ordinaryNewKeyCompleteThrows`、`#writeOfSupersededKeyIsCorruptEvenWhenUnchanged`、`#takeoverAtCapacityReturnsCorrupt`；`M9ProjectionIndexSiteTest`：`#supersededInvisibleToAllQueries`、`#reconcileSiteMakesOwnerUniqueWithoutProtectionGap`、`#reconcileSiteIsIdempotent`、`#reconcileSiteTouchesOnlySameSite`、`#reconcileSiteFixesLaggingIndex`、`#loadWithSupersededMatchesReconciled`；`M9ConvergeProjectionDecisionTest#skipsSupersededAndUnsuccessful`。

**步驟**
- [ ] S0：讀 spec 4.1、4.3、7.1、[D-10]、[D-11]、[D-25]、[D-30]；M5 spec §6.5。
- [ ] S1：RED；記 RED root。
- [ ] S2：ledger；schema JUnit GREEN。
- [ ] S3：`CollapseAuthorities` 的接管寫入、上限與 SUPERSEDED 前置判斷。
- [ ] S4：索引與 `reconcileSite`；`convergeProjection` 的略過。
- [ ] S5：mutation、focused、凍結 pin、完整回歸。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| schema 1 接受 SUPERSEDED | `#schemaOneRejectsSuperseded` |
| 允許 SUPERSEDED→PENDING | `#supersededIsTerminal` |
| SUPERSEDED 的判斷移到 UNCHANGED 之後 | `#writeOfSupersededKeyIsCorruptEvenWhenUnchanged` |
| 接管寫入在上限時呼叫 ledger 建構子（丟例外） | `#takeoverAtCapacityReturnsCorrupt` |
| `uniqueSite` 不排除 SUPERSEDED | `#supersededInvisibleToAllQueries` |
| `reconcileSite` 每次都建新 snapshot | `#reconcileSiteIsIdempotent` |
| `reconcileSite` 移除所有位置 | `#reconcileSiteTouchesOnlySameSite` |
| `convergeProjection` 登記 SUPERSEDED | `#skipsSupersededAndUnsuccessful` |

**focused**　JUnit：三個新類別與既有 ledger／索引／`CollapseAuthorities` 的 JUnit（類別名以 grep 定，未核）；`gates.ps1 -Mode M5GameTest`；M7 段 `ExploreDoor`、`ExploreTrip`、`EntryTrip`（`convergeProjection` 的既有案）；`m5-collapse-probe.ps1 -Only w4,w4b,w6,w6x,degraded`（磁碟上的 ledger）。

**門檻**　production。

**commit**　`test(m9): projection ledger schema 2 RED`（本機）→ `feat(m9): projection ledger schema 2、SUPERSEDED 與索引 site 對齊`。

### Task 4：門板拼圖與 Controller 燈號（外觀維護寫入）

**規模** L｜**T4 檔** 否（T4 testmod 檔只讀、實跑確認）｜**審查** 兩席｜**依賴** T1；上限的 CI commit 依使用者第 33 題（第 7 節 Q4）

**新增**　`P/chamber/DoorPanels.java`、`P/chamber/ChamberLamp.java`（[P-6]）；`J/chamber/M9DoorPanelFormulaTest.java`（V18 的公式部分）、`J/chamber/M9LampMappingTest.java`（V21）；`G/M9TestHooks.java`、`M/ProjectionAppearancePauseMixin.java`（[P-4]）；`TMX` 登記 mixin。

**修改（守門）**　`J/chamber/M9AppearanceWriteGuardTest.java`（T1 建立）：加 `LAMP` 只在燈號寫入點寫，以及 `#appearanceWritesUseChamberFlags`（chamber 端旗標常數等於 `NOTIFY_LISTENERS | FORCE_STATE | SKIP_DROPS`，而且拼板、燈號的每個寫入都用它；原始碼守門，比照 `MembraneStateTest`）。

**修改**
- `P/chamber/ChamberPowerCoordinator.java`：拼板補寫（spec 5.2 第 2 點：原艙分支已登記、bounds 已載入、結構有效；投影分支已核實或 Dead、結構有效）；燈號寫入（spec 5.3：只在呼叫過 `changeState` 的分支、在 `changeState` 之後，原艙分支在 `completeReconciliation` 與量子膜正規化之後；值不同才寫；提早 return 的分支不寫）；投影的外觀維護寫入集中在一個方法（[P-4]）；都在 `authorizedMutation` 內、用 chamber 端的旗標。
- `P/chamber/WorldChamberDoorAdapter.java`：`toggleDeferred`（:36-52）門切換成功之後補一趟拼板（原版維度與動態宇宙世界，排除走廊世界；結構有效的艙含未登記）；門切換的 mutator 字面不動。
- `P/chamber/ChamberSessionGateway.java`：`entryStatus`、`deadChamber` 預設方法（[P-6]）；`P/superposition/SuperpositionSessionManager.java`：以一次 `HomeEndpointAuthority` 核對實作；`P/collapse/HomeEndpointAuthority.java` 只在需要合併核對時改（只讀 registry，不載入 A）。
- `P/collapse/ProjectionWriter.java`：門目標帶公式的 `panel`；Controller 格只比方塊與 `FACING`（[D-18]）。外殼目標本 task 不動（T5）。
- 既有測試（4.1）：`G/M7HomePassageSupport.java`（`chamberSnapshot`、`snapshotDiff` 把 `lamp`、`panel`、`strip` 設成預設值，只這三個屬性、只這三種方塊）、`G/M5GameTestSupport.java`（`projectionTarget` 的門格帶公式、`projectionMismatches` 的 Controller 只比方塊與 `FACING`；測試端獨立實作公式，不讀 production）、T1 盤點出的其他完整 `BlockState.equals` 比較（例如 `G/M5UniverseProjectionGameTests.java` :305、:626、:1015、:1078；`G/M5CollapseGameTests.java` 以預設狀態比門的地方）只換成忽略 `panel`、`lamp` 的比較，並在 V19、V20 另以具名斷言核值。
- GameTest：`G/M1ChamberGameTests.java`（default）、`G/M5UniverseProjectionGameTests.java`、`G/M5UniversePassageGameTests.java`（M5 run）、`G/M7HomeEntryGameTests.java`（Entry 段）；`S/m7-inventory.json`、`TM`（若加類別）、`S/README.md`（預期數字）。
- 上限的 CI commit（使用者第 33 題「CI 與本機都改成 35 分（建議）」；只改兩個數字與註解、README，一席審查）：
  - `W:909` 的 `timeout-minutes` 20 → 35（CI 的 M5 GameTest 步驟）；
  - `S/gates.ps1:480` 的 `Fresh-Game` 總時限 `1200` → `2100`（`$(if($scope -ceq 'm6'){180}else{2100})`；讀碼：同一個字面值給 `Full`、`GameTest`、`Legacy`、`M4NormalGameTest`、`M5GameTest` 五個 mode，`M6GameTest` 的 180 不變，見 1.5）；
  - `S/README.md`：兩處上限與回報線（本機任一 `Fresh-Game` 步驟、CI 的 M5 步驟超過約 1600 秒先停下報使用者）；
  - 引用裁示的註解寫在兩個數字旁（比照 `W:898` 引用 2026-11-26 裁示的寫法）。
  - 本片之後的完整回歸與 CI 以新上限跑；超過約 1600 秒，依 1.5 停下報使用者，不再自行調整。

**具名 RED**
- JUnit：`M9DoorPanelFormulaTest#fourFacingsFollowWorldAxisAndAreDistinct`、`#southWestAndNorthEastTileOrdersMirror`；`M9LampMappingTest#onlyInvalidPlusDeadIsFive`、`#matchesComparatorTable`；`M9AppearanceWriteGuardTest#lampOnlyAtLampWritePoint`、`#appearanceWritesUseChamberFlags`。
- default（`M1ChamberGameTests`）：
  - `m9_unregistered_toggle_assembles_cross`；
  - `m9_registered_origin_panels_after_refresh`（從 `panel=0` 的舊狀態開始；A 的 `panel`、`lamp` 以具名斷言核對）；
  - `m9_corridor_doors_and_entrance_keep_panel_zero`（含玩家點入口艙的門之後）；
  - `m9_origin_lamp_sequence_to_armed`（沒電→待機→就緒→旅程中，比較器不變；block entity 同一物件、`ChamberState` 與 NBT 不變；提早 return 的分支不寫燈號）；
  - `m9_lamp_flags_do_not_pulse_observer`（spec V20：Controller 旁放一個面向它的 observer，燈號經歷 5 次改變；觀察時點是第一次改變的前一個 tick 到最後一次改變之後 4 個 tick，每 tick 讀 observer 的 `POWERED`，脈衝 0 次；相鄰紅石線的強度不變）；
  - `m9_lamp_change_completes_reconciliation_same_refresh`（燈號由 1 變 0 的那一次刷新是斷電且停用的協調：**在同一次刷新之後、下一次刷新之前**以直接呼叫 `refreshNow` 再立刻讀，斷言保護已解除到 OFF（`mayMutate` 為真）；技術席 PT-M6）。
- M5 run：`m5_universe_m9_first_write_panels`、`m5_universe_m9_m8_projection_repair_with_pause`（暫停協調器的投影外觀維護：修復寫 25 格、checkpoint 恰一次，以 `M5GameTestSupport.installChunkCheckpointProbe` 計數；再修復寫 0 格）、`m5_universe_m9_lamp_change_then_repair_writes_zero`（不暫停時只斷言 `panel` 等於公式；燈號改變後修復與 checkpoint 後再驗都寫 0 格）、`m5_universe_m9_origin_lamp_passage`（[P-3]：通道開時燈號 4、比較器 15）。
- Entry 段（`M7HomeEntryGameTests`）：`m7_home_m9_projection_lamp_dead_and_unverified_windows`（原艙拆除後 lamp＝5；索引退化時 lamp＝0）、`m7_home_m9_projection_lamp_sealed_occupied_windows`（永久封存仍佔住 lamp＝3）。

**步驟**
- [ ] S0：讀 spec 5.1～5.3、5.7、[D-14]～[D-18]、第 13 節；T1 盤點檔中屬 T4 的列。
- [ ] S1：JUnit RED；GameTest RED（現行沒有拼板與燈號）；記 RED root。
- [ ] S2：`DoorPanels`、`ChamberLamp`、gateway；JUnit GREEN。
- [ ] S3：協調器、門切換、`ProjectionWriter`；testmod 接點；GameTest GREEN。
- [ ] S4：既有測試的精確替換（快照正規化、`projectionTarget`、其他比較）。
- [ ] S5：mutation、focused、凍結 pin、完整回歸。
- [ ] S6：上限的 CI commit（`W:909` 與 `S/gates.ps1:480`，一席審查），與本片 production commit 一起 push；定向：`gates.ps1` 以 PowerShell parser 解析無錯誤，`git diff` 只見那兩個數字、註解與 README；新上限第一次實際生效是下一次跑 `Fresh-Game` 的 focused 或完整回歸（T5）。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| 公式的 col 改用 local x | `#fourFacingsFollowWorldAxisAndAreDistinct`、`m9_unregistered_toggle_assembles_cross` |
| 協調器的原艙分支不補寫 `panel` | `m9_registered_origin_panels_after_refresh` |
| 門切換之後不補拼板 | `m9_unregistered_toggle_assembles_cross` |
| 拼板不排除走廊世界 | `m9_corridor_doors_and_entrance_keep_panel_zero` |
| 燈號寫在事後核對（:128-131）之前 | `m9_lamp_change_completes_reconciliation_same_refresh`（同一次刷新之後保護沒有解除；下一次刷新會自癒，所以只在那一刻看） |
| 燈號寫入拿掉 `FORCE_STATE` | `m9_lamp_flags_do_not_pulse_observer`（形狀更新讓 observer 在改變後 2～4 tick 內脈衝；原版推論） |
| chamber 端旗標常數加 `NOTIFY_NEIGHBORS` | `M9AppearanceWriteGuardTest#appearanceWritesUseChamberFlags`（原始碼守門；`NOTIFY_NEIGHBORS` 只觸發鄰格的 `neighborUpdate`，observer 與比較器觀察不到，原版推論，技術席 PT-I1） |
| 投影分支不查 Dead | `m7_home_m9_projection_lamp_dead_and_unverified_windows` |
| `ProjectionWriter` 的 Controller 比較含 `lamp` | `m5_universe_m9_lamp_change_then_repair_writes_zero` |
| `ProjectionWriter` 的門目標 `panel`＝0 | `m5_universe_m9_first_write_panels` |

**focused**　新 JUnit、`MembraneStateTest`；`gates.ps1 -Mode GameTest`、`-Mode M5GameTest`；M7 段 `Entry`、`EntryTrip`、`Passage`、`HomeDoor`、`ExploreTrip`、`ExploreDoor`（快照使用處）與 `Main`（T4 testmod `M7HomeClosureGameTests`）；`m7-home-probe.ps1 -DoorState ordinary`（T4 testmod 的原生列；任一列因新屬性失敗就停下問使用者，使用者第 31 題選「停下來先問你（建議）」）；`m5-collapse-probe.ps1 -Only w4,w6,w6x,readycommit`。

**門檻**　production；上限的 commit 只改 workflow、`gates.ps1` 的一個數字與 README（腳本類，一席）。Entry 段估約 403 秒（6.2）。

**commit**　`test(m9): 拼板與燈號 RED`（本機）→ `feat(m9): 門板拼圖與 Controller 燈號`→ `ci(m9): M5 GameTest 步驟與本機 Fresh-Game 上限改 35 分（使用者第 33 題）`。

### Task 5：外殼合金轉換（原艙與投影）

**規模** L｜**T4 檔** 否（T4 testmod `M7HomeClosurePhases.java:717-726` 以基岩建 A，只讀、實跑確認）｜**審查** 兩席｜**依賴** T1、T4

**Step 0**
- M6 same-seed 比較的取樣範圍是否含艙體（[Ctl-fix1-19]）：技術席讀碼為不含（4.1 該列）；本片核對同一組行號後在 SDD 記下結案。若核對結果不同、需要放寬或改比較範圍，停下依 [R⑦] 先問。
- T4 testmod 檔 grep `BEDROCK` 與 A 的方塊比較，確認只看門、標記方塊、journal、registry（spec 第 12 節的推論；技術席讀碼：`M7HomeClosurePhases` 以 `doorSummary` 比門、checkpoint 只核 B，A 有 HOME 列、列移除前 presence 不是 NONE，不會被轉換）。
- W10：crash 世界由固定 producer（M5 時期的舊版程式）產生，本片改 `M5CollapseUnsupportedChain.java:176` 不影響 W10 的 crash phase；W10 的 restart 在現版會把 producer 蓋的基岩艙轉成合金，restart 不斷言外殼（技術席讀碼，`M5CollapseUnsupportedChain.java:186`、`:590`）。記進 SDD，focused 以 `-Only w10` 實跑確認；W10 只在乾淨的 commit 上跑（1.5），所以先提交候選 commit 再跑。
- T1 盤點檔中屬 T5 的 fixture 與斷言。

**新增**　`P/chamber/ShellTargets.java`（[P-6]）；GameTest 見下。

**修改**
- `P/chamber/ChamberPowerCoordinator.java`：原艙分支在身分核對與新登記之後、`reconcile` 之前轉換（spec 6.1.5 的 (1)～(4)；(4b) 用與 `releasesPermanentSeal` 相同的即時條件，不讀 registry 的 power state）；投影分支轉換已核實或 Dead、bounds 已載入、結構有效、COMPLETE 的投影（6.1.6）；轉換完成記一則 INFO、例外記 WARN 不擋協調；併入 T4 的投影外觀維護方法（暫停接點一併涵蓋）。
- `P/collapse/ProjectionWriter.java`：外殼目標由基岩改成合金，燈條格 `strip=true`。
- testmod：`M/ProjectionAppearancePauseMixin.java`（涵蓋外殼與 `strip`）、`G/M5GameTestSupport.java`（`projectionTarget` 的外殼格是合金、燈條格 `strip=true`）。
- fixture 改用合金蓋艙（4.1，11 處）：`G/ChamberGameTestBuilder.java:47`、`G/M5GameTestSupport.java:738`、`:1072`、`G/M5CollapseFixture.java:193`、`G/M5CollapseUnsupportedChain.java:176`、`G/M4CandidateRecoveryProbe.java:276`、`G/M2PersistenceProbe.java:107`、`G/M6ProfileProbePhases.java:564`、`G/M6RandomProbePhases.java:897`（技術席 PT-M10；Step 0 若判定要保留基岩，寫明理由）、`G/M11PersistenceProbe.java:122`、`G/M12PersistenceProbe.java:143`；保留 V25、V26 刻意用基岩的 fixture。T1 盤點出的其他蓋艙 fixture 依同一規則處理。
- 斷言改成「基岩或合金」或「合金」（4.1）：`G/M1ChamberGameTests.java:621`、`:1342-1343`、`G/M11PersistenceProbe.java:112`、`G/M12PersistenceProbe.java:104`、`G/M5UniverseProjectionGameTests.java:460`、`:533`、`:766`、`G/M5CollapseWindows.java:811`、`:824`、`:849`、`:1331`、`:1431`、`:1438`、`G/M5CollapseFixture.java:81`、`G/M5CollapseRevisitChains.java:113`。
- GameTest：`G/M1ChamberGameTests.java`、`G/M5UniverseProjectionGameTests.java`、`G/M7SealReleaseGameTests.java`（Corridor 段，[P-3]）；`S/m7-inventory.json`、`S/README.md`。

**具名 RED**
- `M9StructureJudgmentTest#stripTargetsAreTheTwoControllerNeighbours`（V24 的燈條位置，四個朝向）。
- default（`M1ChamberGameTests`）：`m9_bedrock_origin_converts_on_registration`（192 格合金、燈條恰兩格、門、Controller、interior 不變、INFO 恰一則）、`m9_alloy_origin_gets_strips_on_registration`、`m9_mixed_shell_valid_and_completed_next_refresh`、`m9_unregistered_and_incomplete_not_converted`、`m9_active_trip_not_converted_and_no_observer_pulse`（技術席 PT-M6：外殼在登記的那一次刷新就轉完，所以在 presence ACTIVE 期間由 fixture 以 `authorizedMutation` 放回一格基岩、把一格燈條格改成 `strip=false`，經過至少一次協調刷新之後兩格都不變（不轉、燈條也不補）；另在一次真正的轉換中，從轉換的那一次刷新到之後 4 個 tick 每 tick 讀貼著外殼的 observer，脈衝 0 次）。
- M5 run（`M5UniverseProjectionGameTests`）：`m5_universe_m9_collapse_presence_not_converted`、`m5_universe_m9_old_seal_release_converts_same_refresh`（解除的那一次協調就轉；重新供電或啟用回到 A8 時不轉；HOME 核對與 Dead 判定的結果不變）、`m5_universe_m9_first_write_is_alloy_with_strips`、`m5_universe_m9_old_bedrock_projection_repair_with_pause`（修復寫 192＋25 格、checkpoint 恰一次，之後 0 格）、`m5_universe_m9_old_bedrock_projection_without_pause`（只斷言 READY 時的結果；checkpoint 0 或 1 次都合規）、`m5_universe_m9_strip_cell_restored_by_repair`、`m5_universe_m9_coordinator_converts_loaded_complete_only`（已核實與 Dead 的 COMPLETE 投影轉、燈號比較器不變；PENDING 與索引退化不轉）。
- Corridor 段（`M7SealReleaseGameTests`）：
  - `m7_home_m9_home_seal_release_converts_busy_windows`：前段 HOME 列還在進行、沒有封存（presence BUSY）時不轉（規格席 P-M6）；之後 HOME 列永久封存、停用並斷電解除，解除的那一次協調就轉。
  - `m7_home_m9_stale_off_sealed_not_converted_windows`：A 斷電核對到 OFF、chunk 卸載，之後一筆以 A 為原艙的一般門列永久封存；**A 停用而且載入時有電**（registry 仍留著 OFF）：外殼不變、停在 A8。取「停用＋有電」這個變體，因為只有它能分出「讀即時電位」與「讀 registry 的 OFF」（`ChamberPowerCoordinator.java:373-375`；技術席 PT-M3）；仍啟用的變體兩者都不轉。

**步驟**
- [ ] S0：上面的 Step 0；讀 spec 6.1.3、6.1.5、6.1.6、1.5.2 的外殼表、[D-32]～[D-35]。
- [ ] S1：RED；記 RED root。
- [ ] S2：`ShellTargets` 與協調器原艙分支；default GameTest GREEN。
- [ ] S3：投影分支與 `ProjectionWriter`；M5 GameTest GREEN；M7 兩案 GREEN。
- [ ] S4：fixture 與斷言的精確替換。
- [ ] S5：mutation、focused、凍結 pin、完整回歸。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| (4a) 在 presence ACTIVE 也轉 | `m9_active_trip_not_converted_and_no_observer_pulse`（ACTIVE 期間放回的基岩格被轉） |
| (4b) 改讀 registry 的 power state | `m7_home_m9_stale_off_sealed_not_converted_windows`（停用＋有電的變體） |
| (4b) 只認 presence COLLAPSE | `m7_home_m9_home_seal_release_converts_busy_windows` |
| 燈條格位置改成 (1,6,0)、(5,6,0) | `#stripTargetsAreTheTwoControllerNeighbours`、`m9_bedrock_origin_converts_on_registration` |
| 轉換寫入拿掉 `FORCE_STATE` | `m9_active_trip_not_converted_and_no_observer_pulse`（轉換之後 2～4 tick 內 observer 脈衝；原版推論） |
| 轉換寫入改用非 chamber 端常數的旗標（例如加 `NOTIFY_NEIGHBORS`） | `M9AppearanceWriteGuardTest#appearanceWritesUseChamberFlags`（本片把外殼轉換的寫入點加進這個守門；技術席 PT-I1） |
| 結構不完整也轉 | `m9_unregistered_and_incomplete_not_converted` |
| `ProjectionWriter` 外殼目標仍是基岩 | `m5_universe_m9_first_write_is_alloy_with_strips` |
| 投影分支轉換 PENDING | `m5_universe_m9_coordinator_converts_loaded_complete_only` |

**focused**　`M9StructureJudgmentTest`；`gates.ps1 -Mode GameTest`、`-Mode M5GameTest`、`-Mode M3`、`m4-recovery-probe.ps1`（fixture 改了）；M7 段 `Corridor`、`Main`；`m5-collapse-probe.ps1 -Only w4,w4b,w6,w6x,readycommit,terminaldoor,sealmembrane`（磁碟證據的方塊名）與 `-Only w10`（在提交候選 commit 之後跑；先照 1.5 核 producer 身分與 65001）；`m6-universe-probe.ps1 -AllEnabled`（`M6ProfileProbePhases` 的 fixture）；`m7-home-probe.ps1 -DoorState ordinary`（T4 testmod 以基岩建的 A 會被轉；任一列失敗就停下問使用者，使用者第 31 題）。

**門檻**　production。Corridor 段估約 389 秒（6.2）。

**commit**　`test(m9): 外殼合金轉換 RED`（本機）→ `feat(m9): 原艙與投影的外殼轉成合金`→ `test(m9): fixture 改用合金蓋艙`（可與前一筆合併，視審查方便）。

### Task 6：生存取得：配方、掉落、挖掘與放置

**規模** L｜**T4 檔** 否｜**審查** 兩席｜**依賴** T1、T5

**Step 0**
- T1 盤點的 `overlays()` 精確清單：依 [P-12] 一次加上 m9 前首碼的過濾（`G/M5UniversePassageGameTests.java:168`、`:178`、`:251-252`、`:1177`、`G/M7ExploreDepartureGameTests.java:155` 與盤點出的其他處）。
- grep testmod 以玩家放置物品（`ItemPlacementContext`、`useOnBlock`、`interactBlock`）在非原版維度放三種方塊的地方；有的話改用 `setBlockState`，語意不變（spec 6.1.7）。
- `G/M1ChamberGameTests.java:644-650`：既有案保留，情境明寫為「有電或還沒核對」，斷言一字不改；OFF 已核對的生存拆除另寫新案（4.1）。
- V29 照 spec 文末的「勘誤（2026-12-10，plan 審查後；使用者第 36 題同意）」節驗收（取代 V29 原句）：確認 1.21 Yarn 的 `WitherEntity` 判斷可破壞方塊的方法名與簽章（原版推論是 `canDestroy(BlockState)`，以 `BlockTags.WITHER_IMMUNE` 判斷；研究稿二以 javap 核過「以這個 tag 判斷」，方法簽章未核），寫進 SDD。

**新增**　`P/chamber/SurvivalMining.java`（定義的純函式：遊戲模式、方塊、維度、registry 是否附掛而且健康、`mayMutate`、Controller 供電鄰域是否載入與紅石輸入、`permitsRemoval`；`PlayerBlockBreakEvents.BEFORE` 閘門；生存拆控制器經 `dismantleOrigin` 再依 `canHarvest` 掉落、回 false）、`P/chamber/M9Feedback.java`（[P-6]，本片加 `place_refused`、`mine_refused`、`mine_refused_projection`）；資源：`D/quantumchamber/recipe/{adaptive_alloy,quantum_bulkhead,chamber_controller}.json`、`D/quantumchamber/loot_table/blocks/{adaptive_alloy,quantum_bulkhead,chamber_controller}.json`、`D/quantumchamber/advancement/recipes/building/adaptive_alloy.json`、`…/recipes/redstone/{quantum_bulkhead,chamber_controller}.json`、`D/minecraft/tags/block/mineable/pickaxe.json`、`needs_iron_tool.json`；JUnit：`J/chamber/M9SurvivalMiningRuleTest.java`、`J/chamber/M9ClientAttackTest.java`（V32）、`J/registry/M9RecipeResourceTest.java`（V18 的資料檔部分）。

**修改**
- `P/registry/ModBlocks.java`：三種方塊硬度 25、`requiresTool()`、掉落改由掉落表（不再「沒有掉落」）。
- `P/chamber/AdaptiveAlloyBlock.java`、`QuantumBulkheadBlock.java`、`ChamberControllerBlock.java`：`calcBlockBreakingDelta` 在非原版維度回 0；`getPlacementState` 在非原版維度回 null，server 端對放置者送 `m9.place_refused`（所有遊戲模式）。
- `P/chamber/ChamberMaintenanceInteraction.java`：client 分支抽成純函式，非創造、非旁觀攻擊三種方塊一律 PASS（V32）；server 分支在既有 `ServerWorld` 檢查與非法封包 guard（:48、:49-52）**之後**判斷三種方塊：非原版維度回 FAIL＋`m9.mine_refused_projection`；原版維度依定義 PASS 或 FAIL＋`m9.mine_refused`；Controller 取代生存的 `DISMANTLE_REQUIRES_CREATIVE`（key 保留）；創造模式路徑不變。
- `P/chamber/ChamberLifecycleService.java`：只在 `dismantleOrigin` 需要回報掉落時機時改（spec 第 12 節允許）。
- `P/QuantumSuperpositionMod.java`：註冊 `BEFORE` 閘門。
- `R/lang/zh_tw.json`、`en_us.json`（3 則，字句照 spec 第 10 節）；`J/chamber/M9LangTest.java`（加這 3 則）；`J/chamber/M7HomeFeedbackTest.java`（`PREFIXES` 加 `message.quantumchamber.m9.`，不刪任何前首碼）。
- GameTest：`G/M1ChamberGameTests.java`（default）、`G/M5UniverseProjectionGameTests.java`（M5 run）；`S/README.md`。

**具名 RED**
- JUnit：`M9SurvivalMiningRuleTest#registryAbsentOrUnhealthyDenies`、`#powerNeighborhoodUnloadedDenies`、`#definitionTableMatchesSpec`（研究稿二 7.2 的對照表逐列）；`M9ClientAttackTest#nonCreativeAlwaysPassEvenWithSyncedControllerData`、`#spectatorFails`、`#creativeUnchanged`、`#clientBranchOnlyReturnsThroughPureFunction`、`#serverJudgementAfterGuard`（後兩者是原始碼守門）；`M9BlockSettingsTest#hardnessToolDrops`（V31 其餘）；`M9RecipeResourceTest#recipesLootAdvancementsTagsEqualSpec`；`M9SurvivalMiningRuleTest#controllerBreakOnlyViaDismantleOrigin`（原始碼守門，見 mutation 表；RED 是現行沒有 `BEFORE` 閘門）。
- default（`M1ChamberGameTests`，fake 生存玩家、鐵鎬）：`m9_unregistered_blocks_drop`、`m9_powered_unreconciled_or_redstone_refused`（開始挖就 FAIL＋`m9.mine_refused`；`BEFORE` 也拒絕；不扣耐久、不掉落）、`m9_idle_origin_shell_drops_then_a0r`（燈條格掉一般合金、放下是 `strip=false`、registry 保留；A0r：重新供電燈號 0、比較器 0、挖別格被拒、補格被擋，斷電核對到 OFF 之後補得上、下一次協調外殼仍是合金）、`m9_survival_dismantle_controller`（OFF、已核對：`dismantleOrigin` 成功、registry 移除、掉落沒有 block entity 資料；石鎬不掉落；創造模式拆除照舊。「有電時不拆除」由保留的既有案守，見 Step 0）、`m9_repower_during_mining_refused_by_before`、`m9_wither_and_tnt_cannot_duplicate`（V29，照 spec 文末勘誤節的斷言：三種方塊在 `minecraft:wither_immune`、`minecraft:dragon_immune`、`minecraft:mineable/pickaxe`、`minecraft:needs_iron_tool` 中；三種方塊的 `WitherEntity` 可破壞判斷為 false（凋零破壞不了）；爆炸抗性 3,600,000；在已登記、有電的原艙旁引爆 TNT：外殼、艙門、控制器都在，沒有掉落物。不斷言「直接呼叫 `World.breakBlock` 沒有掉落」：保護只攔 `setBlockState`，`breakBlock` 先掉落（spec 6.1.8），勘誤節把它改列已知限制，README 加一句（T15））、`m9_recipes_craft_spec_counts`（三個配方的產出 8、5、1；各少一格材料時不成立）、`m9_recipe_book_unlocks_on_shard_and_alloy`（V30；拿到紫水晶碎片解鎖合金、拿到合金解鎖艙門與控制器；這三個進度不出現在進度畫面（隱藏）；若 Step 0 判定假玩家觸發不了進度，停下回報）、`m9_blocks_mine_back_with_correct_tool`。
- M5 run（`M5UniverseProjectionGameTests`）：
  - `m5_universe_m9_other_end_trip_blocks_mining_and_dismantle`（同艙另一端有旅程、本艙已斷電：挖外殼被拒；挖控制器被拒，`permitsRemoval` 為假，registry 不變、控制器仍在、沒有孤兒紀錄）；
  - `m5_universe_m9_dismantle_makes_projection_dead_and_a9_minable`（拆控制器之後投影 lamp＝5；A9：舊列永久封存、停用、斷電、OFF、已協調時可挖可拆；只停用、還有電時開始挖就被拒）；
  - `m5_universe_m9_universe_blocks_unminable`（`calcBlockBreakingDelta`＝0、恰一則 `m9.mine_refused_projection`、沒有 `m9.mine_refused` 或 `dismantle_requires_creative`；走廊的艙門同樣）；
  - `m5_universe_m9_place_refused_survival`、`m5_universe_m9_place_refused_creative`（平行宇宙與走廊各試一次：放不下、物品不消耗、`m9.place_refused`；原版維度照常可放；規格席 P-M6 的附註）。

**步驟**
- [ ] S0：上面的 Step 0；讀 spec 6.1.2、6.1.4、6.1.7、6.1.8、[D-36]～[D-40]、[D-43]、[D-44]。
- [ ] S1：RED；記 RED root。
- [ ] S2：Settings、掉落表、tag、配方、進度；資源 JUnit GREEN。
- [ ] S3：維度閘門、放置；`SurvivalMining` 與 `BEFORE`；攻擊處理的 client 純函式與 server 判斷。
- [ ] S4：GameTest GREEN；既有測試（:644-650、overlays 過濾）。
- [ ] S5：mutation、focused、凍結 pin、完整回歸。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| 維度閘門回原版的進度 | `m5_universe_m9_universe_blocks_unminable` |
| 拿掉 `BEFORE` 閘門 | `m9_repower_during_mining_refused_by_before` |
| server 開始挖的判斷不看紅石輸入 | `m9_powered_unreconciled_or_redstone_refused` |
| registry 沒附掛時放行（沿用 `mayMutate` 的 null→true） | `#registryAbsentOrUnhealthyDenies` |
| 鄰域未載入時照讀紅石 | `#powerNeighborhoodUnloadedDenies` |
| 生存拆控制器改成原版移除加事後清 registry | `M9SurvivalMiningRuleTest#controllerBreakOnlyViaDismantleOrigin`（原始碼守門：`BEFORE` 閘門的 Controller 分支只呼叫 `ChamberLifecycleService.dismantleOrigin`、之後回 false，不讓原版移除走下去；技術席 F1-M4）。改用守門的理由：在可到達的狀態裡這是等價變異。另一端開始旅程時 `revokeReconciliation` 先撤銷 OFF（`ChamberProtectionService.java:88-91`），協調在 BUSY 時把 power state 設成 RETURNING（`ChamberPowerCoordinator.java:223-226`），`mayMutate` 為假（`ChamberProtectionService.java:110-117`），所以「開始挖」與 `BEFORE` 的定義檢查先拒絕，兩條拆除路徑都走不到；成功的情況兩條路結果相同。`m5_universe_m9_other_end_trip_blocks_mining_and_dismantle` 照留，驗被拒的結果，不當這列的殺手 |
| client 分支對有 UUID 的 Controller 回 SUCCESS | `#nonCreativeAlwaysPassEvenWithSyncedControllerData` |
| 新判斷放到非法封包 guard 之前 | `M9ClientAttackTest#serverJudgementAfterGuard`（原始碼守門：三種方塊的判斷在 `:48`、`:49-52` 之後） |
| `wither_immune` 少列合金 | `m9_wither_and_tnt_cannot_duplicate`（tag 成員與凋零的可破壞判斷） |
| 合金配方的 pattern 把中間的紫水晶碎片改成空格（少一格也成立） | `m9_recipes_craft_spec_counts`（少一格材料時不成立） |
| 非原版維度允許放置 | `m5_universe_m9_place_refused_survival` |
| 合金配方產出 7 | `m9_recipes_craft_spec_counts` |

**focused**　新 JUnit、`M7HomeFeedbackTest`、`M9LangTest`；`gates.ps1 -Mode GameTest`、`-Mode M5GameTest`；M7 段 `Main`、`Entry`（overlays 過濾）；`m6-ci-main-only.ps1`（JAR 新增資源與類別，main-only 與 release JAR 檢查照舊）。

**門檻**　production。

**commit**　`test(m9): 生存取得 RED`（本機）→ `feat(m9): 合金、艙門、控制器的配方、掉落與生存挖掘`。

### Task 6A：外殼依位置裝飾、能量柱、走廊牆改合金（使用者第 37～40 題）

**規模** M｜**Tier** 1（一般 Task，使用者 2026-12-11 輕量裁示）｜**T4 檔** 否｜**審查** 一席｜**依賴** T6 結案（掉落表、生存挖掘的維度閘門與 `m9.mine_refused_projection`；T6 的測試與 `AdaptiveAlloyBlock` 引用 `strip`，由本片換掉，controller 的決定（2026-12-11））；spec v1.4（文末「修訂（2026-12-11，使用者第 37～40 題）」節，下稱「修訂」）

**Step 0**（讀碼，結果寫在 SDD `t6a/step0.md`）
- `strip` 的引用：在 T6 結案的 HEAD 上 grep `STRIP`、`strip=`、`isStrip`、`stripCell`、`stripCells`、`expectedStripCells`、`alloyTarget`、`LEGACY_PLAIN`、`adaptive_alloy_strip`、`寫入 2 格`、`520 + 24 + 2`（`src/`、`S/README.md`），對到修訂 R-13 的列。
- 走廊的釋放路徑：確認有幾何的釋放都先 `clear`、開服恢復不重寫方塊（技術席已讀碼：`CorridorPageManager.java:1174`、`:1457`、`:1617`、`:1829`、`:1863`、`:1915`，行號以 T6 結案的 HEAD 重核）。不成立就停下回報 controller（修訂 R-7 的「舊走廊不轉」要改 spec）。
- 粒子封包的斷言：grep testmod 的 `ParticleS2CPacket`，確認只有 `M1ChamberGameTests` 的三個輝光案與 `M7ExploreTripGameTests.particles()`；有其他會把能量柱算進去的斷言時交 controller。
- 外殼 GameTest 至少一個 default 案與一個 M5 案用 north 以外的朝向建艙（沒有就在本片加）。

**新增**
- `P/chamber/ChamberColumnPattern.java`（純函式：frame、game time → 這一次的粒子樣本；顏色、scale、每格數量、位置與速度都由它決定，每次至多 12 個；不讀世界）、`P/chamber/ChamberColumnEmitter.java`（`emit(world, controllerPos)`：修訂 R-8 的條件、`DUST`、count=0、非強制、例外只記 debug）。不得把能量柱放進 `ChamberGlowEmitter.emit`。參數的初值由實作定，T7 定稿。
- JUnit：`J/chamber/M9DecorationLayoutTest.java`（V24 的裝飾表；測試端獨立寫出修訂 R-3 的表）、`J/chamber/M9ColumnPatternTest.java`（V33）、`J/corridor/M9CorridorShellTest.java`（V34；`M9*Test` 不進 M7 inventory）。
- 資源：`R/models/block/adaptive_alloy_{face,floor,ceiling}_template.json`、`adaptive_alloy_{frame_strip,frame_dot,floor_cross,floor_core,wall_pillar,wall_vent,wall_grille,ceiling_core}.json`；`R/textures/block/` 的同名 8 張 PNG（暫定圖，16×16）。

**修改**
- `P/chamber/AdaptiveAlloyBlock.java`：`DECO`＝`IntProperty.of("deco",0,9)`、`FACING`＝`Properties.HORIZONTAL_FACING`，預設 `deco=0`、`facing=north`；移除 `STRIP`；`luminance` 依 `deco`（初值照修訂 R-4）。T6 加的放置與挖掘不動。
- `P/chamber/ShellTargets.java`：修訂 R-3 的表；`target(Direction outward, int x, int y, int z)`；`needsConversion(BlockState current, Direction outward, int x, int y, int z)`（基岩，或合金而狀態不等於目標）；`convert` 傳 `frame.outwardFacing()`。
- `P/collapse/ProjectionWriter.java`：外殼目標改呼叫 `ShellTargets.target(frame.outwardFacing(), x, y, z)`。
- `P/corridor/CorridorGeometry.java`：`Builder.next` 的外殼 `BEDROCK` → `ModBlocks.ADAPTIVE_ALLOY.getDefaultState()`（`:163`）。
- `P/corridor/SessionEntranceAllocator.java`：外殼回 `ShellTargets.target(frame.outwardFacing(), x, y, z)`（`:31-32`）。
- `P/chamber/ChamberControllerBlock.java`：`scheduledTick` 在 `ChamberGlowEmitter.emit(world, pos)` 之後呼叫 `ChamberColumnEmitter.emit(world, pos)`。
- `R/blockstates/adaptive_alloy.json`（修訂 R-4）；`R/models/block/adaptive_alloy_strip.json` 改成 parent `adaptive_alloy_face_template`。
- 既有測試（只做修訂 R-13 的精確替換）：
  - `J/chamber/M9BlockStateResourceTest.java`：`alloyHasTwoStrips` → `alloyHasFortyStates`；`:144` 的說明與 `:158` 的總數 `520 + 24 + 2` → `520 + 24 + 40`；舊 NBT 讀成 `deco=0`、`facing=north`，帶 `strip` 的 NBT 也一樣；合金的 variant 對應（`floor_cross` 的替代對應二擇一）；`adaptive_alloy_strip` 的面；必要材質清單加 8 張；`lightRelations` 的合金依 `deco`；另加 `#decorationTemplatesPaintOnlyOneFace`（讀模型 JSON 的行為測試）。
  - `J/chamber/M9StructureJudgmentTest.java`：`:45`、`:87` 的 fixture 換成一個裝飾狀態；`alloyMapsToShellCellRegardlessOfStrip` → `…RegardlessOfDecoration`（40 個狀態）；`stripTargetsAreTheTwoControllerNeighbours` 移到 `M9DecorationLayoutTest`。
  - `J/chamber/M9AppearanceWriteGuardTest.java`：既有的原始碼守門，只把 `STRIP` 精確替換成 `DECO`；不擴充正則範圍，不加 `facing` 的守門（輕量裁示）。
  - `J/corridor/M7HomeDoorLayoutTest.java`、`J/corridor/M7ExploreDoorLayoutTest.java`：逐格期望改成合金（入口艙照表）；`canonical`／`describe` 把合金寫成 `minecraft:bedrock{}`，digest 期望值不變；方法名不變。
  - `G/M5GameTestSupport.java`：`projectionTarget`／`projectionMismatches`（`:1071-1096`）與外殼 helper 改成測試端獨立的裝飾表；`withoutAppearance` 正規化合金的 `deco`、`facing`。`G/M7HomePassageSupport.java`、`G/ChamberGameTestBuilder.java` 只改說明。
  - T5 的 GameTest（`G/M1ChamberGameTests.java` 5 案、`G/M5UniverseProjectionGameTests.java` 7 案、`G/M7SealReleaseGameTests.java` 2 案）：「燈條恰兩格」→「逐格等於表」，案名與案數不變；`M1ChamberGameTests.java:1724` 的 INFO「寫入 2 格」→「寫入 58 格」；`m9_mixed_shell_valid_and_completed_next_refresh` 另把一個裝飾格的 `facing` 改掉、斷言補回，`:1773` 的 INFO 期望改成 `half.size() + 1`；`m9_strip_cell_restored_by_repair` 改成一個光柱格改成一般合金、另一個裝飾格改掉 `facing`，修復恰寫 2 格。
  - T6 的測試裡引用 `strip` 的斷言（例如「燈條格掉一般合金、放下是 `strip=false`」→「裝飾格掉一般合金、放下是 `deco=0`、`facing=north`」）。
  - `G/M2CorridorGameTests.java`：9 處 `isOf(Blocks.BEDROCK)` → `isOf(ModBlocks.ADAPTIVE_ALLOY)`（`:285`、`:333`、`:2777`、`:2829`、`:3129`、`:3919`～`:3922`）。
  - `G/M7ExploreTripGameTests.java:1122-1125`：只改註解。
- `S/README.md`：M9 T5 節的 helper 名與案數。

**測試**（測試先行；都是行為測試，不新增原始碼正則守門）
- JUnit：`M9DecorationLayoutTest`（192 格逐格的 `deco`、`facing`，四個朝向；各種類格數；「沿上色面走一步，艙內類落在 interior、正面類落在 7×7×7 之外」；`floor_cross` 兩臂的 `facing`；`needsConversion` 在同 `deco` 不同 `facing` 時也要轉）、`M9ColumnPatternTest`（樣本在 local (3,2..4,3) 三格內、至多 12 個、`DUST`、偏紫）、`M9CorridorShellTest`（只列合法組合：LEGACY 模式 × 兩種語意，`HOME_ONLY`、`HOME_WITH_CANDIDATES` × LATERAL；走廊頁是一般合金、入口艙照表、沒有基岩），以及上面改寫的既有 JUnit。
- default（`M1ChamberGameTests`）：`m9_column_origin_armed_emits_dust_column`（燈號 3：`DUST` 封包在三格內、count=0；以 `M7ExploreTripGameTests.particles()` 的同一條件過濾結果是空集合；艙內方塊與實體不變）、`m9_column_absent_for_other_lamps_and_unloaded`（燈號 0、1、2 沒有；Controller 的 chunk 未載入時不送也不載入；32 格外收不到；燈號沿用 T4 `LampGateway` 的做法）。
- default（`M2CorridorGameTests`）：`m9_corridor_pages_alloy_entrance_decorated`（走廊頁一般合金、入口艙照表；連接開啟後左右壁 AIR；生存玩家挖走廊牆：FAIL、恰一則 `m9.mine_refused_projection`）。
- M5 run：`m5_universe_m9_column_passage_and_projection`（原艙燈號 4、投影艙燈號 3 與 4 有；Dead 沒有）、`m5_universe_m9_t5_alloy_projection_gets_decorations`（192 格全 `deco=0` 的投影；暫停協調器時修復恰寫 58 格、checkpoint 恰一次，之後 0 格）。

**本機驗證**（Tier 1）　`.\gradlew.bat test`（全套 JUnit，含 `MembraneStateTest`）；受影響的 GameTest：default run（`gates.ps1 -Mode GameTest`，含 `M1ChamberGameTests`、`M2CorridorGameTests`）、M5 run（`-Mode M5GameTest`）、M7 段 `Main`、`Corridor`、`ExploreTrip`（`-Mode M7GameTest -M7Segment <段>`；Main 有兩個 layout 測試，Corridor 有 T5 的案，ExploreTrip 有 T12A 的粒子辨認）。不跑 `run-all.ps1` 與原生探針（T4 testmod 以基岩建的 A 轉成帶裝飾的合金之後是否仍過，由 Tier 3 的 `m7-home-probe` 確認；失敗時依使用者第 31 題停下先問）。

**門檻**　Tier 1：上面的本機驗證全過；一席審查；push 後讀回 CI。

**commit**　`feat(m9): 外殼依位置裝飾、能量柱、走廊牆改合金`（含測試、資源與暫定材質；可依審查方便拆成兩筆）。

### Task 7：材質定稿與截圖確認（G01，門檻點）

**規模** M｜**T4 檔** 否｜**審查** 一席（只有資源時）；有 Java 或 lang 改動時兩席｜**依賴** T1～T6A；使用者第 35 題已同意由 Claude 代操作開發用 client，開始前先告知使用者時段

**做法**
- 依 `docs/mc量子盒構造1～4.png` 與 `docs/MC量子盒子構造9×9×9 雙層裝甲＋紅石夾層.jpeg` 畫定稿材質（spec 5.5 與文末修訂 R-4 的檔名，含 9 張裝飾材質；合金照 [Q29]「同一種合金，本身畫得科幻」）。
- 截圖集合照 spec 5.6（原艙正面門關且拼好，白天、夜晚；艙內看門；6 種燈號各一（testmod 造狀態）；未拼好的通用面板；走廊側門與回家門；sealed 與 passable 量子膜；合金外殼的原艙近看、遠看與投影艙；Controller 兩側燈條白天、夜晚；三種物品圖示）。v1.4 加（spec 文末修訂 R-10）：艙內四面與地板、天花板（白天、夜晚）；正面的門框直燈條與燈點（白天、夜晚；燈點的位置請使用者確認）；側牆外側（白天、夜晚：沒有露出艙內的圖，記下發光格的亮度）；開門時從門口看門框；能量柱（燈號 3 與 4；夜晚一張；連拍或錄影幾秒看是否連續）；投影艙的裝飾；走廊頁的合金牆、走廊入口艙的裝飾。`floor_cross` 的線若沒有隨 `y` 旋轉，改用修訂 R-4 預先允許的替代對應。只用新建的專用測試世界（開發 client，不碰使用者的世界）。
- 證據放 repo 外 `C:\Users\Ben\Documents\QC-acceptance-evidence\<日期>-m9-textures\`，附 SHA-256 索引；交使用者確認。
- 使用者要求的改動只限圖素、模型幾何細節、光照值與名稱時照改、再截圖；改到 spec 5.5 與文末修訂 R-4 固定的部分、屬性結構、投影專用變體、增減裝飾種類、改上色面的類別或能量柱的頻率時，依 [R⑦] 先問。同一種裝飾、同一類面之內移動或增減格位：本片的實作者改 `ShellTargets` 的表、測試端的表（`M9DecorationLayoutTest`、`M5GameTestSupport`）與 V24 的期望，controller 在本片的結案紀錄把 spec 修訂 R-3 的表同步成定稿。調整選項：外牆亮格或光照太亮時，可以降低光照，或改成亮色材質、光照 0；能量柱可以調 scale（上限 4）、每格數量與顏色（每次至多 12 個的上限不變；頻率不在本片調）。
- 使用者確認之後：controller 把確認原話與證據索引寫進 M9 note；本片加入精確值的斷言（[P-5]）：`J/chamber/M9LightLevelTest.java`（spec 5.4 的表以定稿值逐一核對、合金依 `deco` 的光照（spec 文末修訂 R-4））、`M9BlockStateResourceTest` 的 N 與 Controller 底面、`M9ColumnPatternTest` 的能量柱定稿參數（顏色、scale、每格數量；每次至多 12 個的上限不變）。
- 本片可以和 T8 之後的玩法片並行：使用者回覆之前照常做下一片；最終 code pin 必須含確認過的材質。

**修改**　`R/textures/block/*.png`、`R/models/block/*.json`（幾何細節）、`R/blockstates/adaptive_alloy.json`（N 改變時）；光照值改變時 `P/registry/ModBlocks.java` 與 `P/chamber/AdaptiveAlloyBlock.java`；名稱改變時 `R/lang/*.json` 與 `M9LangTest`；新增 `J/chamber/M9LightLevelTest.java`。能量柱參數改變時 `P/chamber/ChamberColumnPattern.java` 與 `M9ColumnPatternTest`；裝飾格位改變時 `P/chamber/ShellTargets.java` 與兩個測試端的表；`floor_cross` 改用替代對應時 `R/blockstates/adaptive_alloy.json` 與 `R/models/block/adaptive_alloy_floor_cross_ew.json`（spec 文末修訂 R-4）。

**步驟**
- [ ] S0：告知使用者截圖的時段（第 35 題選項說明）；讀 spec 5.4～5.6、[D-19]、[D-20]、[D-41]。
- [ ] S1：定稿材質與模型；`M9BlockStateResourceTest` 照過。
- [ ] S2：截圖、證據索引；交使用者（controller）。
- [ ] S3：依意見修改、再截圖（重複到使用者確認）。
- [ ] S4：精確值斷言：先以定稿值寫 `M9LightLevelTest`（光照常數尚未改時為 RED），再改常數 GREEN；mutation：任一燈號光照值 ±1 由 `M9LightLevelTest` 殺。
- [ ] S5：門檻。

**門檻**　只有圖素與模型幾何（[P-15]）：一席審查＋`M9BlockStateResourceTest`＋截圖確認＋CI。有光照值、N、名稱等 Java 或 lang 改動：production 門檻（完整回歸；若之後到最終 pin 都沒有程式改動，T15 沿用這次的完整回歸）。能量柱參數或裝飾格位改變時含 Java，照 1.0 的 Tier 1。

**commit**　`assets(m9): 材質定稿`→（有改值時）`test(m9): 光照定稿值 RED`（本機）→ `feat(m9): 光照與名稱定稿`。

### Task 8：出發被拒的提示；建 `ExploreEntry` 段

**規模** M｜**T4 檔** 否｜**審查** production 兩席；建段的 CI commit 一席｜**依賴** T1、T6；建段依使用者第 32 題（Q3）

**Step 0**
- H03 的前提「甲被送回之後仍有 QuantumState」（spec H03「由 plan 核實」）：**待本片的 PARTICIPANT_BUSY GameTest 實證**。規格席讀碼指出，返還時還原 QuantumState 的那段（`P/persistence/SessionRecoveryManager.java:357-359`）在 `restoreEntryEffectOnReturn()` 的條件內（:355），只在 `LEGACY_FORWARD_CONSUMED` 語意成立（`CorridorPageManager.java:879`）；一般語意下前提若成立，原因應是效果在入場時沒有被消耗（推論，未核）。所以不以那段當依據；GameTest 不成立時停下回報 controller（H03 的情境要改）。
- 讀 `SuperpositionSessionManager.java:510-550`，記下投影艙出發各拒絕點的現行判斷次序，給兩個原因同時成立的那一案定預期（規格席 P-M7、技術席 PT-M4）。
- `S/m2-cohort-failure-fixture.ps1` 讀 `M2CorridorGameTests` 原始碼（:18、:86、:179），確認加案不影響它的 source guard（這支是開發入口，不在 run-all 或 CI，推論）。

**新增**　`J/chamber/M9StartRejectionTest.java`（V10）；`M/StartRejectionPromptSwitchMixin.java`、`M9TestHooks` 的開關（[P-4]）；`TMX` 登記 mixin（技術席 PT-M2）。

**修改**
- `P/superposition/SuperpositionSessionManager.java`：`start`／`startHome` 回 `REJECTED` 的同一步記下原因（spec 3.2 的五類與「不提示」）；投影艙 `homeEntryCheck`（:534-550）與 `admitHomeStart`（:615-626）分別回報原因，**回傳值、副作用與判斷次序不變**。
- `P/chamber/ChamberSessionGateway.java`：`consumeStartRejection(world, controller)`（預設空）。
- `P/chamber/ChamberPowerCoordinator.java`：`start` 回來之後立刻 consume；以維度 key＋座標去重（無紀錄、類別不同、≥200 ticks 才送）；記下同一 tick 的類別與實際送出的對象；清除規則；`SERVER_STOPPED` 清空。
- `P/chamber/ChamberControllerBlock.java`：`onUse` 在 `consumeClosedDoorNotice`（:95）之後、艙體字句之前查同一 tick 的被拒類別（[D-27]）。
- `P/chamber/M9Feedback.java`（5 則）、`R/lang/*.json`、`J/chamber/M9LangTest.java`。
- GameTest：`G/M2CorridorGameTests.java`（default）、`G/M7ExploreDepartureGameTests.java`；`S/m7-inventory.json`、`S/README.md`。
- 建段的 CI commit（使用者第 32 題）：`M7ExploreDepartureGameTests` 由 `Entry` 移到新段 `ExploreEntry`（6.1 的接線），同一筆把 `m7-validation` 的 job `timeout-minutes`（`W:23`）90 → 150，並在旁加引用第 32 題的註解。回報線：整個 job 超過約 120 分、任一段超過約 450 秒，先停下問使用者（第 32 題選項說明；6.2）。

**具名 RED**
- `M9StartRejectionTest#categoryToKey`、`#dedupeNoRecordSame199Same200DifferentCleared`、`#consumeReadsOnce`、`#sameTickQueryReturnsCategoryAndSentSetNextTickEmpty`、`#clickerInSentSetGetsNothingElseOne`。
- default（`M2CorridorGameTests`）：`m9_reject_participant_busy`、`m9_reject_platform_unsupported`、`m9_reject_data_unavailable`、`m9_reject_corridor_full`、`m9_reject_journal_unavailable`（各類：第一次被拒的刷新艙內參與者各恰一則；199 ticks 內不再送、200 之後再送；類別改變立即送；解除後出發成功、紀錄清除；比較器始終 7、燈號 2）、`m9_reject_controller_click_by_participant`（(a)）、`m9_reject_controller_click_from_outside`（(b)）、`m9_reject_prompts_are_read_only`（開關關掉送出，`start` 的回傳、journal、registry、暫占與走廊逐項相同）。
- Entry 段（`M7ExploreDepartureGameTests`，投影艙；建段後在 `ExploreEntry`）：`m7_home_m9_projection_reject_participant_busy_windows`、`_platform_unsupported_windows`、`_data_unavailable_windows`、`_corridor_full_windows`、`_journal_unavailable_windows`；經 Controller 關門兩案 `m7_home_m9_projection_reject_controller_click_participant_windows`（(a)）、`m7_home_m9_projection_reject_controller_click_outside_windows`（(b)；規格席 P-M6 附註：投影艙也分兩案）；`m7_home_m9_projection_reject_first_reason_windows`（參與者忙碌與平台不支援同時成立，送出的是 Step 0 記下的現行次序中的第一個原因）。

**步驟**
- [ ] S0：上面的 Step 0；讀 spec 第 3 節、[D-7]、[D-27]。
- [ ] S1：RED；記 RED root。
- [ ] S2：原因記錄與 gateway；JUnit GREEN。
- [ ] S3：協調器的送出與去重、`onUse`；GameTest GREEN。
- [ ] S4：mutation（新類別案暫放 `Entry`）；這筆 production commit 先不 push。
- [ ] S5：建 `ExploreEntry` 段的 CI commit：正例、`-Mutation drop`、`Final` 正例與缺 `ExploreEntry` 的負例；一席審查。之後在這個 pin 跑 focused 與完整回歸，兩筆一起 push，結案採計 CI commit 的同 SHA CI（比照 M8 6.1 的做法）。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| 去重門檻 200 改 199 | `#dedupeNoRecordSame199Same200DifferentCleared`、`m9_reject_corridor_full` |
| 類別改變不立即重送 | `#dedupeNoRecordSame199Same200DifferentCleared` |
| `consumeStartRejection` 不清 | `#consumeReadsOnce` |
| `onUse` 仍送「條件已齊，等待啟動。」 | `m9_reject_controller_click_by_participant` |
| `onUse` 對已收到的參與者再送 | `m9_reject_controller_click_by_participant` |
| CORRIDOR_FULL 歸成「不提示」 | `m9_reject_corridor_full` |
| `homeEntryCheck` 的判斷次序改變（例如平台檢查移到參與者檢查之前或之後） | `m7_home_m9_projection_reject_first_reason_windows`（單一原因的案觀察不到次序；原艙的只讀案不經 `homeEntryCheck`；規格席 P-M7、技術席 PT-M4）。殘餘缺口（技術席 F1-M5，不補）：這一案只守跨方法的次序，也就是 `startHome:515` 的平台檢查與 `homeEntryCheck:543` 的參與者檢查之間的對調；`homeEntryCheck` 內部 `requireHealthy`（`:536`）與 `participantsAvailable`（`:543`）的對調要 JOURNAL_UNAVAILABLE＋PARTICIPANT_BUSY 同時成立才看得到，本計畫不加這一案 |

**focused**　`M9StartRejectionTest`、`M9LangTest`、`M7EntryCoordinatorTest`；`gates.ps1 -Mode GameTest`；M7 段 `Entry`、`ExploreEntry`（建段後）、`EntryTrip`、`Main`。

**門檻**　production；CI commit 一席。採計 CI commit 的同 SHA CI。

**commit**　`test(m9): 出發被拒提示 RED`（本機）→ `feat(m9): 出發被拒的提示`→ `ci(m9): 新增 ExploreEntry 段、m7-validation 上限 150 分`。

### Task 9：準備的等待提示；建 `PrepareWait` 段

**規模** L｜**T4 檔** 否（HOME 列的分類只用 `HomePassage` 已算出的結果，不改 `HomeRootTickets`、`HomeRootFence`、`HomeClosure`；[D-28]）｜**審查** production 兩席；建段的 CI commit 一席｜**依賴** T6（`M9Feedback`）；建段依使用者第 32 題（Q3）

**新增**　`P/collapse/PrepareTimeout.java`（本片只放等待提示的時點純函式：段開始滿 200 起每 200、不擁有門就跳過不補送）、`P/collapse/WaitReason.java`（每個等待產生點一個常數，附它的類別；純對照表）；`J/collapse/M9PrepareWaitTest.java`（V01 的時點、V08 的類別）、`J/collapse/M9HomeWaitClassifyTest.java`；`G/M7PrepareWaitGameTests.java`（新類別，`TM` 註冊）。

**V08「逐產生點」的做法**（技術席 PT-M11：這些產生點在 `project`／`readiness` 裡，要 `ServerWorld` 與 `CollapseAuthorities`，純 JUnit 驅動不了）：每個產生點改成傳入一個 `WaitReason` 常數（舊的 WARN 字串照舊帶著）；JUnit 測 `WaitReason` → 類別 → key 的對照表；另以原始碼守門核對每個 `new Step.Waiting(`、`new Readiness.Waiting(`，以及兩個呼叫端的 preload 分支與 `prepareStep` 的 WAIT，用的是表中指定的 `WaitReason`（守門以「產生點的 WARN 字串 → `WaitReason`」的 exact 表比對，字串或 reason 錯一處就失敗）。

**修改**
- `P/collapse/DestinationPreparer.java`：`Step.Waiting`（:59）與 `Readiness.Waiting`（:80）加 `WaitReason`；每個產生點依 spec 2.5 的表帶 reason；舊的字串照舊給 WARN。
- `P/collapse/CollapseService.java`：舊列 PREPARE 的等待提示（以 `Prepare.since`；對象 `inside`；只在 `OriginDoors.door` 的 `owns` 時送）；呼叫端 preload 分支 `prepareWait(view, progress, "預載目的世界…")`（:600-602）帶 LOADING（規格席 P-M4）。
- `P/collapse/HomePassage.java`：`Row` 加 `prepareSince`（`enterPrepare` :636 設、`leavePrepare` :653 清）；呼叫端 preload 分支 `destinationWait(row, state, now, "預載目的世界…")`（:574-576）帶 LOADING；一般門列的當站權威技術等待（`prepareStep` 的 WAIT，:620-628）歸 CONFIRMING；HOME 列的分類純函式（CONFIRMING／ROOT，只用 `entryCheck`、`leaseFull`、`checkWaiting`、`checkRoot` 的結果）；只在 `owns`（:1657）時送。
- `P/chamber/M9Feedback.java`（`prepare_wait.loading`、`occupied`、`confirming`、`unstable`、`home_wait.root`；TAKEOVER 在 T12）、`R/lang/*.json`、`M9LangTest`。
- GameTest：`G/M5UniversePassageGameTests.java`（M5 run）、`G/M7PrepareWaitGameTests.java`；`S/m7-inventory.json`、`S/README.md`。
- 建段的 CI commit（使用者第 32 題）：新段 `PrepareWait`（`M7PrepareWaitGameTests`），6.1 的接線。

**具名 RED**
- JUnit：`M9PrepareWaitTest#firstAt200EveryNext200`、`#skippedSlotNotBackfilled`、`#reasonToCategoryToKey`（對照表）、`#eachProducerCarriesSpecReason`（原始碼守門，逐產生點：`DestinationPreparer` 的 `:198`、`:210`、`:237`、`:264`、`:312`、`:320`、`:333`、`:340`、`:368`、`:378`、`:384-387`，`CollapseService.java:600-602` 與 `HomePassage.java:574-576` 的 preload，`HomePassage.prepareStep` 的 WAIT）；`M9HomeWaitClassifyTest#confirmingWhenEntryNotValid`、`#rootWhenTicketNotFullOrCheckWaitOrRootUnknown`。
- M5 run（舊列）：`m5_universe_m9_wait_loading`（entity storage hold；第 200、400 tick 艙內參與者各恰一則；艙外沒有；READY 之後不再送）、`m5_universe_m9_wait_occupied`、`m5_universe_m9_wait_confirming`、`m5_universe_m9_wait_unstable`（[P-13]）、`m5_universe_m9_no_wait_prompt_while_ready_paused`。
- PrepareWait 段（`M7PrepareWaitGameTests`）：一般門列 `m7_home_m9_general_wait_loading_windows`、`_occupied_windows`、`_confirming_windows`、`_unstable_windows`、`m7_home_m9_general_no_wait_prompt_while_paused_windows`；HOME 列 `m7_home_m9_home_wait_root_hold_never_cancels_windows`（A 準備票 hold；超過 6000 ticks 不取消、列仍在、門仍是量子膜；之後參與者關門＝`PARTICIPANT_CLOSED`；[P-11]）、`m7_home_m9_home_wait_root_unknown_windows`、`m7_home_m9_home_wait_confirming_windows`、`m7_home_m9_home_no_wait_prompt_while_paused_windows`。

**步驟**
- [ ] S0：讀 spec 2.1、2.5、[D-6]、[D-28]。
- [ ] S1：RED；記 RED root。
- [ ] S2：類別欄位與分類純函式；JUnit GREEN。
- [ ] S3：三種列的送出；GameTest GREEN（新類別暫放 `Passage`）。
- [ ] S4：mutation；production commit 先不 push。
- [ ] S5：建 `PrepareWait` 段的 CI commit（定向同 T8 S5）；focused 與完整回歸在建段後的 pin；兩筆一起 push。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| 第一則在 199 送 | `#firstAt200EveryNext200`、`m5_universe_m9_wait_loading` |
| PAUSED 期間照送 | `m7_home_m9_general_no_wait_prompt_while_paused_windows` |
| `readyPaused` 期間照送 | `m5_universe_m9_no_wait_prompt_while_ready_paused` |
| 對照表裡 LOADING 與 CONFIRMING 對調 | `#reasonToCategoryToKey` |
| 呼叫端 preload 分支改傳 CONFIRMING 的 reason | `#eachProducerCarriesSpecReason`（規格席 P-M4） |
| `prepareStep` 的 WAIT 改傳 LOADING 的 reason | `#eachProducerCarriesSpecReason`（GameTest 的一般門 CONFIRMING 案造的是投影 ledger 未確認，不經這個產生點） |
| HOME 列 ROOT 與 CONFIRMING 對調 | `#rootWhenTicketNotFullOrCheckWaitOrRootUnknown`、`m7_home_m9_home_wait_root_unknown_windows` |
| 送給艙外參與者 | `m5_universe_m9_wait_loading` |

**focused**　新 JUnit、`M7HomePassageDecisionTest`、`M7ExplorePassageDecisionTest`；`gates.ps1 -Mode M5GameTest`；M7 段 `PrepareWait`、`Passage`、`ExploreDoor`、`ExploreTrip`、`EntryTrip`。

**門檻**　production；CI commit 一席。

**commit**　`test(m9): 等待提示 RED`（本機）→ `feat(m9): 準備的等待提示`→ `ci(m9): 新增 PrepareWait 段`。

### Task 10：舊列的準備逾時

**規模** M｜**T4 檔** 否｜**審查** 兩席｜**依賴** T9

**Step 0**
- T1 盤點出的「舊列同一 PREPARE 段等待超過 6000 ticks」的既有案：各案以 [P-4] 的接點把上限調大（只在該案），不改斷言。
- V06 (2b) 的預期終態（[P-14]，技術席 PT-M13）：讀 `OriginDoors.openDoor`（:730-731）、待套用門的處理（:863-866）與 latch 的清除點，寫下這一案的門、latch 與「出發或不出發」的斷言；結論與 spec V06「一般開門（逾時先）」不同時，依 [R⑦] 先問，不自行改斷言。

**新增**　`J/collapse/M9PrepareTimeoutTest.java`（V01 的上限與判定）；`M/PrepareTimeoutLimitMixin.java`、`M9TestHooks` 的上限覆寫（[P-4]）；同 tick 先後的接點（[P-14]）；`TMX` 登記這兩個 mixin（技術席 PT-M2）。（T10 結案補記：實際另新增 production `P/collapse/LegacyPrepareTimeout.java`（逾時判定、per-SID 取消退避、逾時發起的記錄；使用者輕量裁示「新邏輯抽小類別」）、`J/collapse/M9LegacyPrepareTimeoutTest.java`、testmod `M9PrepareTimeoutSupport`、`CollapseTickEndHookMixin`（同 tick 先後的接點），M5 多一案 `m5_universe_m9_old_timeout_backoff_participant_close_cancels`。mutation 表依使用者輕量裁示改成 4 個定向負控 NC-1～NC-4；跨 JVM 探針留到 Tier 3。）

**修改**
- `P/collapse/PrepareTimeout.java`：`LIMIT_TICKS`＝6000、`limitTicks()`、`expired(since, now)`（`since<0` 不逾時）。
- `P/collapse/CollapseService.java`：每個 PREPARE tick 在 `CollapsePhase.derive` 確認仍在 PREPARE 之後、推進之前判斷逾時；取消的 per-SID 退避（200→12000，獨立於 `track.backoff`）；REJECTED／RESTORED 時這個 tick 照常推進；QUARANTINED／ROLL_FORWARD_PENDING 時這個 tick 停止推進；同一 instance 記「逾時發起」，收斂成移除時補設 latch（[D-29]）；提示對在線參與者。兩則 WARN（規格席 P-M5）：逾時時每段一則，帶 session、chamber、目的地與最後一次等待的原因（spec 2.2 :309）；`terminate` 回 REJECTED／RESTORED 時同 SID、同原因一則（spec 2.4 :338）。
- `P/collapse/OriginDoors.java`：`latchRearm`（上鎖事件 5）、`OPEN_AFTER_TERMINAL`。
- `P/persistence/SessionRecoveryState.java`：`TerminalOrigin.PREPARE_TIMED_OUT`，`accepts` 同 `PREPARE_DOOR_CLOSED`（:595-608）。
- `P/chamber/M9Feedback.java`（`prepare_timed_out`）、`R/lang/*.json`、`M9LangTest`。
- GameTest：`G/M5UniversePassageGameTests.java`；`S/README.md`。

**具名 RED**
- `M9PrepareTimeoutTest#limitIsSixThousand`、`#expiresAt6000Not5999`、`#negativeSinceNeverExpires`、`#waitWarningUnchanged`（`CollapseService.waitWarning`，:517-519）。
- M5 run：`m5_universe_m9_old_prepare_timeout_cancels`（V04：列 checked 移除；25 格一般開門；latch 為真；每位在線參與者恰一則；WARN 恰一則；catalog 與 discovery 保留；目的世界的票釋放；只斷電再供電不出發（比較器 3、燈號 1）；親手關門以新 SID 出發）、`m5_universe_m9_old_timeout_cancel_restored_retries_bounded`（V06 (1)；另斷言 REJECTED／RESTORED 的 WARN 同 SID、同原因恰一則）、`m5_universe_m9_old_timeout_vs_close_participant_first`（(2a)）、`m5_universe_m9_old_timeout_vs_close_timeout_first`（(2b)，斷言依 Step 0）、`m5_universe_m9_old_power_loss_restarts_segment`（(3)，含到期同 tick 斷電）、`m5_universe_m9_old_timeout_rollforward_halts_tick`（(4)）、`m5_universe_m9_old_timeout_converged_removal_latches`（(5)）。

**步驟**
- [ ] S0：上面的 Step 0；讀 spec 2.2～2.4、2.6、[D-1]～[D-3]、[D-29]、第 9 節舊列各列。
- [ ] S1：RED；記 RED root。
- [ ] S2：`PrepareTimeout`、`TerminalOrigin`；JUnit GREEN。
- [ ] S3：`CollapseService`、`OriginDoors`；GameTest GREEN。
- [ ] S4：mutation、focused、凍結 pin、完整回歸。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| `>=` 改 `>` | `#expiresAt6000Not5999` |
| 逾時判斷移到閘門推導之前 | `m5_universe_m9_old_power_loss_restarts_segment`（到期同 tick 斷電） |
| 取消共用 `track.backoff` | `m5_universe_m9_old_timeout_cancel_restored_retries_bounded` |
| 終局後不設 latch | `m5_universe_m9_old_prepare_timeout_cancels` |
| 門目標改成關門 | `m5_universe_m9_old_prepare_timeout_cancels` |
| 收斂成移除時不補 latch | `m5_universe_m9_old_timeout_converged_removal_latches` |
| ROLL_FORWARD_PENDING 時照常推進 | `m5_universe_m9_old_timeout_rollforward_halts_tick` |

**focused**　`M9PrepareTimeoutTest`、`SessionRecoveryState` 相關 JUnit；`gates.ps1 -Mode M5GameTest`；`m5-collapse-probe.ps1 -Only waitingdoor,preparedoor,readycommit,terminaldoor`。

**門檻**　production。

**commit**　`test(m9): 舊列準備逾時 RED`（本機）→ `feat(m9): 舊列準備 5 分鐘逾時取消`。

### Task 11：一般門列的準備逾時（T4 檔 `HomeClosure`）

**規模** M｜**T4 檔** **是**（`HomeClosure.java`，依第 7 節 Q1，使用者第 30 題同意）｜**審查** production 兩席；建段的 CI commit 一席｜**依賴** T2、T9、T10；建段依使用者第 32 題（Q3）

**Step 0**
- T1 盤點出的「一般門列同一 PREPARE 段等待超過 6000 ticks」的既有案，以接點調大上限。
- V06 (2b) 的一般門列預期終態：讀 `HomeClosure.converge`（:375-436）的改門與 B latch，比照 T10 Step 0 定下斷言；與 spec 不同時先問。

**新增**　`J/collapse/M9GeneralTimeoutDecisionTest.java`（V02 的決策部分）；`G/M7PrepareTimeoutGameTests.java`（新類別，`TM` 註冊；使用者第 32 題）。

**修改**
- `P/collapse/HomeClosure.java`（只改 Q1 表列的地方）：純決策 `prepareTimeout(row, observedAt, now)`；事件入口 `onPrepareTimedOut(server, row, observedAt)`（同 SID guard 內核對 spec 2.3 一般門列第 2 點的條件，mint `Close(PREPARE_TIMEOUT, observedAt, DoorGoal.OPEN, PrepareTimedOut(observedAt))`，經既有 `latch`（:330）、`converge`（:375））；`notifyClosed`（:358）加 `PREPARE_TIMEOUT` 分支送 `m9.prepare_timed_out` 給不在 Crossed 的在線參與者（roll-forward 待確認時沿 `noticeAfterConfirmed` 補送）；類別說明（程式註解）的入口清單補上新入口（Q1 表第四列）。`latch` 沒有 checked 時沿既有 `HomeClosure.warn` 的去重記 WARN（spec 2.4 :342；既有行為，新入口經同一個 `latch`）。`decide`、`participantClose`、`onEntryStopped`、`converge`、B 收尾票、`startup`、`entrySignal` 不改。
- `P/collapse/HomePassage.java`：以 `prepareSince` 計時；逾時判斷在 `prepareStep` 的物理訊號之後、推進目的端之前；取消的 per-SID 退避（獨立於 `state.backoff`，不讓列進 PAUSED）；REJECTED／RESTORED 照常推進、ROLL_FORWARD_PENDING／QUARANTINED 停止推進；CloseIntent 凍結後 `yieldToClosure`；逾時 WARN 每段一則，帶 session、chamber、目的地與最後一次等待的原因（spec 2.2 :309，規格席 P-M5）。
- GameTest：`G/M7PrepareTimeoutGameTests.java`（使用者第 32 題）；`S/m7-inventory.json`、`S/README.md`。
- 建段的 CI commit（使用者第 32 題）：新段 `PrepareTimeout`（`M7PrepareTimeoutGameTests`；test commit 先暫放 `PrepareWait`），6.1 的接線；與 production commit 一起 push，結案採計 CI commit 的同 SHA CI。

**具名 RED**
- `M9GeneralTimeoutDecisionTest#decideNeverProducesPrepareTimeout`、`#prepareTimeoutOnlyForEligibleRowAtNow`、`#prepareTimeoutNeverForHomeRow`。
- PrepareTimeout 段（`M7PrepareTimeoutGameTests`）：`m7_home_m9_general_prepare_timeout_closes_windows`（V05：CLOSE 的原因、DoorGoal、Evidence 的時間；收據 exact、列移除；B 門 25 格一般開門；B latch；未跨越的在線參與者各恰一則；逾時 WARN 恰一則；A 的方塊（快照依第 13 節）與容器不變；只斷電再供電不出發；親手關門以新 SID 出發）、`m7_home_m9_general_timeout_cancel_restored_retries_bounded_windows`（[P-11] 的長案，每 1000 ticks 記進度）、`m7_home_m9_general_timeout_vs_close_participant_first_windows`、`m7_home_m9_general_timeout_vs_close_timeout_first_windows`、`m7_home_m9_general_power_loss_restarts_segment_windows`、`m7_home_m9_general_timeout_rollforward_halts_tick_windows`。

**步驟**
- [ ] S0：上面的 Step 0；讀 spec 2.3 一般門列、2.4、[D-2]、[D-4]、M7 spec §5.3、§9.1、§9.2。
- [ ] S1：RED；記 RED root。
- [ ] S2：`HomeClosure` 的純決策與入口；JUnit GREEN。以 `git diff` 核對 `decide`、`participantClose`、`onEntryStopped`、`converge` 沒有變動。
- [ ] S3：`HomePassage` 的計時與呼叫；GameTest GREEN（新類別暫放 `PrepareWait`）。
- [ ] S4：mutation；production commit 先不 push。
- [ ] S5：建 `PrepareTimeout` 段的 CI commit（定向同 T8 S5）；focused 與完整回歸在建段後的 pin；兩筆一起 push。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| `prepareTimeout` 接受 HOME 列 | `#prepareTimeoutNeverForHomeRow`、`m7_home_m9_home_wait_root_hold_never_cancels_windows` |
| 不核 `observedAt==now` | `#prepareTimeoutOnlyForEligibleRowAtNow` |
| `notifyClosed` 沒有新分支 | `m7_home_m9_general_prepare_timeout_closes_windows` |
| DoorGoal 改 CLOSE_IF_CLEAR_ELSE_OPEN | `m7_home_m9_general_prepare_timeout_closes_windows` |
| 取消共用 `state.backoff`（列進 PAUSED） | `m7_home_m9_general_timeout_cancel_restored_retries_bounded_windows` |
| ROLL_FORWARD_PENDING 時照常推進 | `m7_home_m9_general_timeout_rollforward_halts_tick_windows` |

**focused**　新 JUnit、`M7ExploreCloseDecisionTest`、`M7CloseMatrixTest`；M7 段 `PrepareTimeout`（建段後）、`PrepareWait`、`Main`（`M7HomeClosureGameTests`）、`ExploreDoor`、`ExploreTrip`；`m7-home-probe.ps1 -DoorState ordinary`、`-DoorState sealed`、`-DoorState passable`（close 矩陣，驗 M7 列不變）。

**門檻**　production；CI commit 一席。

**commit**　`test(m9): 一般門列準備逾時 RED`（本機）→ `feat(m9): HomeClosure 收一般門列的準備逾時`→ `ci(m9): 新增 PrepareTimeout 段`。

### Task 12：原地重建：新艙接管舊外殼

**規模** L｜**T4 檔** 否｜**審查** 兩席｜**依賴** T3、T5、T9、T10

**新增**　`J/collapse/M9TakeoverJudgmentTest.java`；`G/M9TakeoverFixture.java`（X 的投影：COMPLETE、只有 PENDING、Controller 在或不在；拆 X；同位置同朝向建 Y；EXISTING_INELIGIBLE 與「留一筆非永久列」的 fixture；以正式入口建立，不偽造 ledger 以外的狀態）。

**修改**
- `P/collapse/DestinationPreparer.java`（`project`，:188-299）：第 0 步 site 對齊、第 1～4 步接管、確認後重讀 `known`（[D-26]）；修復寫 0 格時看「接管後還沒 checkpoint」記號（:246-249、:262、:289）。
- `P/collapse/CollapseAuthorities.java`：記號集合（[P-6]）；接管寫入 WRITTEN 或 WRITE_FAILED 時設、寫入前被拒不設；[P-7] 的占用位置前置判斷（`writeProjection` 回 `CORRUPT`）。
- `P/collapse/ProjectionLedger.java`：`with` 的占用位置不變量（[P-7]）。
- `P/superposition/SuperpositionSessionManager.java`：接管判定要的查詢（舊艙只剩已確認的永久封存或沒有列；runtime、暫占、走廊 reservation、未確認寫入），比照 `permanentlySealedOnly`（:359-372）但「沒有列」也成立。
- `P/collapse/HomeEndpointAuthority.java`：只在需要 `rootRecord`＝DEAD 的共用查詢時改。
- `P/chamber/M9Feedback.java`（`prepare_wait.takeover`）、`R/lang/*.json`、`M9LangTest`。
- `P/collapse/HomePassage.java`：一般門列的等待提示也送 TAKEOVER 類別（類別由 `project` 的 `WaitReason` 帶出，T9 的送出不分類別；本片只補 reason 與案例）。
- GameTest：`G/M5UniverseProjectionGameTests.java`、`G/M7PrepareWaitGameTests.java`（使用者第 32 題）、`G/M7HomeEntryTripGameTests.java`、`G/M7ExploreTripGameTests.java`；`S/m7-inventory.json`、`S/README.md`。

**具名 RED**
- `M9TakeoverJudgmentTest#threeStatesIncludingRegisteredIsConflict`、`#takeoverWaitBeatsConfirming`、`#onlyPermanentSealsOrNoRowsAllowTakeover`；`M9ProjectionLedgerSchemaTest#newKeyAtOccupiedSiteIsCorrupt`、`#withRejectsNewKeyAtOccupiedSite`；`M9PrepareWaitTest#eachProducerCarriesSpecReason` 的表加接管的兩個 reason（TAKEOVER、CONFIRMING）。
- M5 run：`m5_universe_m9_takeover_complete_controller_present`（V13：沒有 SEALED；ledger 與 `uniqueSite`；箱子內容逐項相同；interior 的玩家全程活著、位置不變；沒有呼叫 `ProjectionArrival`；修復格數＝不同的不變量 cell 數，之後 checkpoint、READY；`m5.arrived_existing`；燈號不再是 Dead；U 的外殼逐格等於 spec 文末修訂 R-3 的表（V26 末句，規格席 P-M6））；V14：`m5_universe_m9_takeover_after_permanent_seal_only`（(1)）、`m5_universe_m9_takeover_waits_for_old_trip`（(2)，含 `prepare_wait.takeover`，即 V07 的 TAKEOVER）、`m5_universe_m9_takeover_wait_then_timeout`（(3)）、`m5_universe_m9_takeover_registry_unhealthy_confirming`（(4)）、`m5_universe_m9_takeover_write_failed_then_retry`（(5)）、`m5_universe_m9_takeover_write_failed_zero_repair_checkpoints`（(5) 的另一案）；V23：`m5_universe_m9_takeover_pending_controller_present`（(1)）、`m5_universe_m9_takeover_pending_controller_absent`（(2)）、`m5_universe_m9_takeover_self_pending_advances`（(3)）、`m5_universe_m9_takeover_zero_repair_checkpoints_once`（(4)）、`m5_universe_m9_takeover_mark_spans_trips`（(5)）。
- PrepareWait 段（`M7PrepareWaitGameTests`）：`m7_home_m9_general_wait_takeover_windows`（V07 的一般門列 TAKEOVER，規格席 P-I1、controller 決定 3.1 第 4 點：Y 從投影艙經一般門抽到 U（EXISTING），X 已拆除，以 fixture 留一筆 X 的非永久列；第 200、400 tick 艙內參與者各恰一則 `m9.prepare_wait.takeover`；不封存、不寫 ledger；移除那筆列之後接管照常）。
- EntryTrip 段：`m7_home_m9_trapped_player_returns_home_after_takeover_windows`（V15 (1)）；ExploreTrip 段：`m7_home_m9_general_door_takeover_windows`（V15 (2)）。

**步驟**
- [ ] S0：讀 spec 第 4 節、7.1、[D-8]、[D-9]、[D-25]、[D-26]、[D-42]、第 9 節接管各列。
- [ ] S1：RED；記 RED root。
- [ ] S2：判定純函式與查詢；占用位置規則；JUnit GREEN。
- [ ] S3：`project` 的新步驟與記號；M5 GameTest GREEN。
- [ ] S4：V15 兩案；既有 `PROJECTION_CONFLICT` 案（`M5UniverseProjectionGameTests` :1066、:1126；`M7ExploreSealGameTests` :196；`M7SealReleaseGameTests` :279）照過。
- [ ] S5：mutation、focused、凍結 pin、完整回歸。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| 跳過第 0 步 site 對齊 | `m5_universe_m9_takeover_write_failed_then_retry` |
| 接管後不重讀 `known` | `m5_universe_m9_takeover_complete_controller_present` |
| TAKEOVER 與 CONFIRMING 的優先序對調 | `#takeoverWaitBeatsConfirming`、`m5_universe_m9_takeover_registry_unhealthy_confirming` |
| 舊艙還有非永久列也接管 | `m5_universe_m9_takeover_waits_for_old_trip` |
| WRITE_FAILED 不設記號 | `m5_universe_m9_takeover_write_failed_zero_repair_checkpoints` |
| 修復寫 0 格時不看記號 | `m5_universe_m9_takeover_zero_repair_checkpoints_once` |
| 記號在 READY 後不清 | `m5_universe_m9_takeover_mark_spans_trips`（第三趟） |
| 接管寫入讓本艙成為 PENDING | `m5_universe_m9_takeover_pending_controller_absent`（interior 被清或有人死） |
| 一般門列的 TAKEOVER 等待歸成 CONFIRMING | `m7_home_m9_general_wait_takeover_windows`（收到的是 `prepare_wait.confirming`） |

**focused**　新 JUnit、`M9ProjectionLedgerSchemaTest`、`M9ProjectionIndexSiteTest`、`M9PrepareWaitTest`；`gates.ps1 -Mode M5GameTest`；M7 段 `PrepareWait`、`EntryTrip`、`ExploreTrip`、`Corridor`；`m5-collapse-probe.ps1 -Only w4,w4b,w6,w6x,degraded`。

**門檻**　production。

**commit**　`test(m9): 接管 RED`（本機）→ `feat(m9): 原地重建的新艙接管舊外殼`。

### Task 13：接管之後的門權威、開服提醒與解除提示；建 `SealRelease` 段

**規模** M｜**T4 檔** 否｜**審查** production 兩席；建段的 CI commit 一席｜**依賴** T12；建段依使用者第 32 題（Q3）

**Step 0**　T1 盤點出的開服提醒案（`M7SealReleaseGameTests.rebuilt_chamber_door_ignores_released_seal_after_restart_reapply`，:305-350；`M5CollapsePassage` 的 `SessionErrors.STARTUP_REMINDER` 系列）逐案核對；受影響的改斷言 INFO 一則、含「原艙已拆除」，原艙仍登記的情境保留「解除佔地：」與「封存紀錄保留在 journal」。

**修改**
- `P/collapse/OriginDoors.java`：`homeSessionAt`（:520-529）只回「chamber 等於該位置目前擁有者」的列。
- `P/collapse/HomePassage.java`：`startupDoor`（:1618-1627）、`startupSealedDoor`（:1740-1752）、`sealedDoor`（:1755-1778）與 PREPARE／PASSAGE 的門動作先核擁有者；`remindAtStartup`（:1732-1737）對已拆除艙記 INFO。
- `P/collapse/CollapseService.java`：`remindAtStartup`（:892-899）同上；`PERMANENT_RELEASE_HINT`（:903-904）照 spec 4.8 的字句。
- `P/superposition/SuperpositionSessionManager.java`：`exploreTrip`（:449-454）只看擁有者的列。
- 擁有者查詢經 `ProjectionProtectionIndex.uniqueSite`（擁有者讀不到時維持既有行為）。
- GameTest：`G/M7SealReleaseGameTests.java`；`S/m7-inventory.json`、`S/README.md`。
- 建段的 CI commit（使用者第 32 題）：`M7SealReleaseGameTests` 由 `Corridor` 移到新段 `SealRelease`；這一段含 portable 案例，兩個平台都跑（不加 `matrix.platform == 'Windows'` 條件）。

**具名 RED**　`m7_home_m9_taken_over_door_authority_windows`（Y 接管 U 後 PREPARE 中關 U 門＝Y 的 `PARTICIPANT_CLOSED`；開服集合 fixture 模擬重啟，X 的列不改 U 的門；`exploreTrip` 只看 Y；presence 以 Y 的列判斷）、`m7_home_m9_destroyed_seal_reminder_is_info_windows`、`m7_home_m9_registered_seal_reminder_error_with_hint_windows`（ERROR 一則，含「解除佔地：」「封存紀錄保留在 journal」「同一位置、同一朝向」「接管」）。

**步驟**
- [ ] S0：上面的 Step 0；讀 spec 4.5、4.7、4.8、[D-12]、[D-13]。
- [ ] S1：RED；記 RED root。
- [ ] S2：門權威；提醒與提示字句；GameTest GREEN。
- [ ] S3：mutation；production commit 先不 push。
- [ ] S4：建 `SealRelease` 段的 CI commit（定向同 T8 S5）；focused 與完整回歸在建段後的 pin；兩筆一起 push。

**mutation**

| 改動 | 預期殺手 |
| --- | --- |
| `homeSessionAt` 不依擁有者篩選 | `m7_home_m9_taken_over_door_authority_windows` |
| `startupSealedDoor` 不核擁有者 | `m7_home_m9_taken_over_door_authority_windows`（重啟 fixture） |
| 已拆除艙的提醒仍是 ERROR | `m7_home_m9_destroyed_seal_reminder_is_info_windows` |
| 提示字句漏「接管」 | `m7_home_m9_registered_seal_reminder_error_with_hint_windows` |

**focused**　M7 段 `SealRelease`（建段後）、`Corridor`、`HomeDoor`、`Passage`、`ExploreTrip`；`gates.ps1 -Mode M5GameTest`（舊列的開服提醒）；`m5-collapse-probe.ps1 -Only trr,sealclose,sealmembrane`。

**門檻**　production；CI commit 一席。

**commit**　`test(m9): 接管後門權威 RED`（本機）→ `feat(m9): 接管後的門權威、開服提醒與解除提示`→ `ci(m9): 新增 SealRelease 段`。

### Task 14：原生鏈「接管之後重啟」（V17；只改測試與腳本）

**規模** M｜**T4 檔** 否（不碰 `M7HomeClosurePhases.rows()`；[D-22]）｜**審查** 一席｜**依賴** T12、T13；使用者第 34 題（Q5）

**為什麼不能直接加進既有的 phase 表**（技術席 PT-C1，讀碼）：
- W10 的 crash phase 由固定 producer（`.worktrees/m6-w10-m5-producer`，m5 tag `a2d2b40` 的舊版 testmod）執行；它的 halt receipt 記的 `phaseTable` 是 producer 自己那份 69 項的表（`G/M5CollapseRun.java:240-241`、`:377`）。consumer（現版）以自己的 `$tablePhases` 逐項比對（`S/m5-collapse-probe.ps1:99`、`:192`、`:247`、`:449`，以及 `:276`、`:386-387`、`:645`）。
- run-all 的 summary step 另核兩件事：每份 receipt 的 `phaseTable` 等於本次全部 phase（`S/run-all.ps1:543-551`）；寫死的 `$expectedCollapse` 69 項（`:522-541`）。
- 所以把新鏈加進 `M5CollapseRecoveryProbe.PHASES` 與 `$chains`，T15 的完整回歸一定在 W10 與 summary 失敗。只跑 `-Only takeover`、`-Only w6x` 不觸發 W10（`:474`），T14 自己測不出來。

**做法（controller 決定 3.1 第 1 點的優先方案；使用者第 34 題選「另立清單，既有 69 項與 W10 都不動（建議）」）**：新鏈放進**獨立的 phase 表**。下列四處在 `git diff` 中必須一個字都沒有變：
- `M5CollapseRecoveryProbe.PHASES`；
- `m5-collapse-probe.ps1` 的 `$chains`、`$tablePhases` 與全部 W10 函式（含 W10 resume 呼叫 `Invoke-M5Phase` 的 `:633` 那一行）；
- `run-all.ps1` 的 `$expectedCollapse` 與 7b 區塊（`:517-557`）；
- `run-all.ps1` 的 `Assert-W10FullEvidence`。

另有幾處共用程式要改，但只加參數或欄位，預設值維持 M5／W10 的原行為（技術席 F1-M3）：
- `m5-collapse-probe.ps1`：`-Only` 的驗證（`:101`，改成接受兩張表的 chain 名）；`$probeContext`（`:488`；Task、PropertyPrefix、RootPrefix、NonceProperty 本來就是 context 欄位，m9 表另建一份 context）；`Invoke-M5Phase` 以 `$tablePhases` 核 receipt 的段落（`:529-534`，加一個「核哪一張表」的參數，預設是 `$tablePhases`）；summary 寫出（`:713`，只加 `m9Phases` 欄位）。
- `run-all.ps1`：`$summary` 物件（寫出在 `:622`）與 SUMMARY 行（`:625`）只加欄位，既有欄位與字句不變。
- `G/M5CollapseRun.java`：`Configuration.read`（`:209-234`）與 `start` 寫死的 `proof.put("producer", "M5CollapseRecoveryProbe")`（`:375`）一起參數化，免得 takeover 的 receipt 標錯來源；M5 的值不變。

新增與逐檔的改法：
- 新的 testmod 入口 `G/M9TakeoverRecoveryProbe.java`（`ModInitializer`，`TM` 登記）：自己的 phase 表只有 `takeover-crash`、`takeover-restart`，讀 system property `quantumchamber.m9takeover.*`。`M5CollapseRecoveryProbe` 只看 `quantumchamber.m5collapse.phase`，沒有這個屬性時不啟動（`M5CollapseRun.Configuration.read` 回 null，:209-212），所以兩個入口不會互相干擾。
- `G/M5CollapseRun.java`：`Configuration.read` 加一個參數化的多載（屬性前綴、root 目錄名前綴、evidence owner）；既有的 `read(phases)` 改成以 M5 的三個常數呼叫它，M5 的行為逐位元不變。`start` 的 producer 名（`:375`）由同一份設定帶入。Step 0 讀碼確認 runner 的路徑與屬性只在這兩處取得；若另有寫死處，一併參數化，M5 的值不變。
- `build.gradle`：新的 run `m9Takeover`（比照 `m5Collapse`，:112-123；`runDir "run/m9-takeover-${nonce}"`、屬性前綴 `m9takeover`）。只影響 testmod 的 run，release JAR 與 main-only 不受影響（定向核）；依 3.1 第 8 點算腳本類。
- `G/M5CollapseTakeoverChain.java`（chain 類別，比照 `M5CollapseConvergenceChain`）。halt 窗口沿用既有的 `CrashWindow.DESTINATION_CHECKPOINT`（目的 chunks 的 checkpoint 開始之前，`G/M5TestHooks.java` 的 enum、`M/ChunkSaveCheckpointCrashWindowMixin.java:26`）。chain 自己的條件是「ledger 已是 `(X,U)` SUPERSEDED、`(Y,U)` COMPLETE」，所以 phase 1 前段 X 自己的投影 checkpoint 不會誤觸。不新增 enum 值、不改 `M5CollapseWindows` 的表（技術席 PT-M1 的第二個選項）。Step 0 讀碼若判斷條件分不出來，才改成新增 enum 值 `TAKEOVER_CONFIRMED`，並在接管寫入確認點加注入：擴充 `M/CollapseAuthoritiesCrashWindowMixin.java` 或新增 mixin，並登記 `TMX`、`M5TestHooks`。這時 `M5CollapseWindows` 的表仍不加列，由 chain 直接 `armCrash`。
- `S/m5-collapse-probe.ps1`：
  - 新增 `$m9Chains` 表：`'takeover' = @(@{phase='takeover-crash'; ending='halt'; window='DESTINATION_CHECKPOINT'}, @{phase='takeover-restart'; ending='stop'; window=''})`。
  - 每張表各自的設定：Gradle task（`runM9Takeover`）、`-P` 屬性前綴、root 目錄名（`run/m9-takeover-<nonce>`）、evidence 位置（`.superpowers/sdd/2026-12-10-m9-chamber-polish/takeover-<nonce>/<phase>`）。
  - `-Only` 接受兩張表的 chain 名。m9 表的 receipt 以 m9 表核 `phaseTable`。
  - `-Only` 為空時（run-all 呼叫 probe 不帶 `-Only`，`S/run-all.ps1:306`）依序跑 `$chains` 與 `$m9Chains`；summary 的 `m9Phases` 只來自 m9 表，takeover 的結果不進 `$taskResults`。
  - 結果分流有既有的守門：`$expectedRunPhases` 由 `$chains` 依 `-Only` 篩選，必須等於 `$taskResults`（`:707-710`，`W10_AGGREGATE`）；takeover 的結果若誤進 `$taskResults`，`-Only w10,takeover` 就會以 `W10_AGGREGATE` 失敗。
  - summary JSON 加 `m9Phases`，既有的 `phases`、`phaseCount`、`w10` 不變。名稱都不含數字。
- `S/run-all.ps1`：7b 區塊、`$expectedCollapse`、`Assert-W10FullEvidence` 不變；`:622`、`:625` 只加欄位（上面「共用程式」）。summary step 在 7b 區塊之後新增一段 m9 鏈的核對，exact 項目：
  - `takeover:takeover-crash:halt:DESTINATION_CHECKPOINT`、`takeover:takeover-restart:stop:`；
  - 每份 receipt 的 `phaseTable` 等於 m9 表；
  - halt／stop 的結束條件與既有相同；
  - JVM 與 startupNonce 互不相同。
  `$summary` 加 `m9Takeover` 欄位，SUMMARY 行加 `m9takeover=<phase 數>`。
- `S/README.md`：新增「M9 takeover 鏈」一節（獨立 phase 表的理由、`-Only` 用法、SUMMARY 欄位）。「69 phase、31 HALT」的既有字句不改。
- **退路（只在 Step 0 讀碼判定上面做不到時）**：照技術席 PT-C1 的 (a)，consumer 改以「producer pin 固定的 69 項」逐項核對 producer 那一份 halt，現版表只核 consumer 自己的 phase；run-all `:546-551` 對 w10-crash 用同一份固定表。這仍是逐項 exact、不是放寬（固定表與 m5 tag 的 `PHASES` 逐字相同，以 `git show m5:…/M5CollapseRecoveryProbe.java` 核對）；但它改的是 `w10-fixed-m5-full-v1` 契約的 `halt-phaseTable-identity` 檢查（`:395`）。使用者第 34 題選了「另立清單，既有 69 項與 W10 都不動（建議）」，這條退路會改 W10 的核對，等於未選的選項 2；所以走這條路之前，先報 controller 並另問使用者。

**內容**　phase 1：Y 的旅程完成接管寫入（checked、已確認），在修復的 checkpoint 之前 halt（不存檔）。phase 2：開服 ledger 是 schema 2、`(X,U)` SUPERSEDED、`(Y,U)` COMPLETE；索引建立時 SUPERSEDED 不入索引、U 外殼格受保護；Y 的列繼續 PREPARE 到 READY；READY 時 U 的外殼逐格等於 spec 文末修訂 R-3 的表、門格 `panel` 等於公式、Controller 在；沒有 SEALED、沒有 ERROR。不斷言修復格數與 checkpoint 次數（spec V17）。

**步驟**
- [ ] S0：讀 spec V17、第 9 節；讀 `M5CollapseRun`（:200-235、:240-241、:281-283、:373-397）、`m5-collapse-probe.ps1` 的 phase 執行與 receipt 核對（含 `:101`、`:488`、`:529-534`、`:633`、`:707-713`）、`run-all.ps1:517-557`、`:605-625`，確認上面的做法可行。
- [ ] S1：寫入口、chain、Gradle run、腳本與 run-all 的新增部分。
- [ ] S2：以 `git diff` 核對上面列的四處沒有任何變動，共用程式只加參數或欄位（記進 SDD）；提交候選 commit（W10 只在乾淨的 commit 上跑，1.5）。
- [ ] S3：定向：
  - 在 S2 的候選 commit 上，先照 1.5 核 producer 身分與 65001，再跑 `m5-collapse-probe.ps1 -Only w10,takeover`：W10 照過，takeover 兩個 phase 依預期結束，沒有 `W10_AGGREGATE`；
  - `-Only w6x`；
  - `m6-ci-main-only.ps1`（release JAR 與 main-only 不受新 run 影響）；
  - run-all summary 的新核對：不跑完整回歸（controller 的決定：本片只改測試、腳本與只影響 testmod 的 build 設定，依 1.3 第二列與 3.1 第 8 點不做完整回歸；省約 2.7 小時）。改以 AST 抽出 `run-all.ps1` **新增的 takeover 核對段**，以及 `$summary` 與 SUMMARY 行（`:622`、`:625`）新加欄位的那幾行，套在本片 `-Only w10,takeover` 產生的真實 collapse-run（`collapse-run-<runId>.json`）與 takeover 證據上跑正例，並以拿掉一個 takeover phase、多一個 phase 兩個負例確認具名拒絕（做法比照 M9 Step0b 的 `runall-pending-check`）。
    - 既有 7b 區塊不在 `-Only` 的證據上跑正例：它要求 `only` 為空、恰 69 項（`:520`、`:541`），在 `-Only w10,takeover` 的證據上一定以具名錯誤失敗；它一字不改，由 S2 的 `git diff` 證明。
    - run-all 的完整路徑（`-Only` 為空時兩張表都跑、7b 與新核對段接連執行）第一次實跑在 T15 的最終完整回歸；那裡失敗時回 T14 修，修正照本片的門檻（技術席 F1-M1、規格席 F-M1）；
  - accept-check 的 T14 值與 SUMMARY 行的 `m9takeover=2` 在 T15 的最終完整回歸核對。
- [ ] S4：一席審查；push；同 SHA CI（CI 不跑這條鏈，採計的是其他 job 照過）。

**門檻**　只改測試、腳本與只影響 testmod 的 build 設定（3.1 第 8 點，條件是 `m6-ci-main-only.ps1` 核對通過）：一席審查＋定向（不含完整回歸，新增的 summary 核對段以 AST 抽出驗證）＋同 SHA CI。使用者第 34 題的選項說明是「那一片先以定向測試確認，最後的完整回歸再整體確認 W10 與新測試都通過」，與本片做法相同。

**commit**　`test(m9): 原生鏈 takeover（接管之後重啟，獨立 phase 表）`。

### Task 15：收尾（比照 M7 收斂裁示第 5 條）

**規模** M｜**T4 檔** 否｜**審查** 規格、品質兩席並行（整分支）；文件一席｜**依賴** T1～T14 結案、T7 的使用者確認

**修改**　根目錄 `README.md`、`docs/manual-acceptance/2026-12-10-m9-manual-smoke.md`（新）、M9 note、`AGENTS.md`、本計畫（都由 controller 寫）。README 要改（spec 第 12 節）：權限三點已知限制（[Q12]、[Q27]）；逾時、等待與被拒提示；原地重建（含「同一位置、同一朝向」）；外觀（取代 :184）；外殼合金；配方與配方書；生存挖掘與拆除（含「補洞要先斷電」、投影艙與走廊挖不動、平行宇宙與走廊不能放置而且創造模式也一樣）；7.5 的降版表（推論、未驗證的列照實寫）；:47 補接管；:91 改寫狀態數（bulkhead 520、Controller 24）並保留同版要求；M8 已知限制「出發被拒沒有提示」改為已處理；已知限制加「指令或其他 mod 直接破壞（`breakBlock`）受保護的艙格時可能掉落」，比照 `/setblock … destroy`（spec 文末勘誤節，使用者第 36 題）。v1.4 另加（spec 文末修訂 R-11）：外殼依位置的裝飾（只換朝艙內或朝外的一面、光條類發光、挖下來是一般合金）；能量柱（旅程中與通道開時、每 20 ticks、永久封存仍佔住的艙也會有）；走廊牆改成合金（入口艙帶裝飾；挖走廊牆會看到「投影艙與走廊的方塊挖不動。」）；已知限制：9×9×9 的外層玩家自己蓋、投影不帶外層、外層不受保護、正面要留門口與 Controller；光照外漏與外牆亮格；升級當下進行中的那一趟走廊仍是基岩。

- [ ] 整分支審查：範圍 `52ef854..<候選 pin>`（M9 第一筆程式之前的 Step0 commit 起），規格、品質兩席並行一輪；C／I 回 owning task，production 修正重跑該片完整門檻；Minor 記入 M9 note 技術債表。（不勾：成果已完成，範圍與字面不同（比照 M8 從嚴）。兩席範圍 `52ef854..4092727`，規格 ✅、品質 Approved，各 C0／I0／M8；之後 `e3203c4` 由勘誤字句一席（C0／I0／M5）、`c7ec5b8` 由開關一席（C0／I0／M6）涵蓋；Minor 都記入 M9 note 技術債表。）
- [ ] 人工 smoke（第 8 節）：開始前問使用者代操作；只用新建的專用測試世界，世界與證據放 repo 外。發現 production bug 時 controller 判定修正的 task，走 production 完整門檻（比照 M8 H05）。（H01～H08 PASS（2026-12-12～13；H05 的 Sodium／Iris 未驗），H09（選做）未做；結果與偏差在 `docs/manual-acceptance/2026-12-10-m9-manual-smoke.md`，證據在 repo 外 `C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-12-m9\`。H01、H02、H07 的世界在工作樹的 `run/smoke-server-t15-smoke-c-2193e633/`（gitignored），repo 外只有整份複本，與字面「世界放 repo 外」不同，比照 M8 從嚴不勾；H03～H06、H08 的世界在 repo 外的 release 伺服器。開始前已問：使用者第十六次第 3 題選「由 Claude 代操作（建議）」。H01、H02、H07 用帶 testmod 的 `smokeServer` 加不帶 testmod 的開發 client，見變更紀錄「T15 結案時的調整」。）
- [ ] 最終證據：最終 code pin 之後若只有文件，沿用該 pin 的完整回歸與同 SHA CI；否則以最終 pin 重跑。accept-check 正例（6.5 的最終值；`-CollapsePhases` 仍是 69，另看 SUMMARY 行的 `m9takeover=2`）與舊值負控（M8 的 `-M7Game` 字串）各一次，負控必須以具名項目失敗、exit 1。（不勾（比照 M8 從嚴）：最終 pin `c7ec5b8` 改了 testmod 與 `build.gradle`，依使用者第十七次第 2 題（「加開發用開關，Tier 3 沿用（建議）」）以 `771b1db`（code `e3203c4`）的完整回歸代替，不在最終 pin 重跑，與字面「否則以最終 pin 重跑」不同。完整回歸 `run-all-cc07f0dee91944a091c0834667e3c198`（HEAD `771b1db`）自然 `END ALL exit=0`；`m8-accept-check.ps1` 正例（log 的預期值：rows 86、phases 172、negativeChecks 826、recovery 25、m5collapse 69、JUnit 1480、`m7game` 是 6.5 的 T13～T15 列、HEAD `771b1db`）`ACCEPT_FAILS=0`（M9 SDD `tier3/accept-positive.log`）；舊值負控（M8 的 `-M7Game`）`ACCEPT_FAILS=1 summary.m7game`、exit 1；SUMMARY `m9takeover=2`。同 SHA CI（`c7ec5b8`）：push 48989198865 attempt 1 的 Windows `windows-native` success；手動重型 48989203642 attempt 1 的 Windows 10 個 job 全 success；Ubuntu 不採計。）
- [ ] 交付負控：新段各跑 `ci-rule-check.ps1` 的 M7 fixture 正例與 `-Mutation drop`，`Final` 正例與缺一段的負例（第 2 節）；「漏 H 列」以收尾人工核對。（不勾：段與 `Final` 沒有全跑。以既有 `ci-rule-check.ps1` 的 M7 fixture，用 `c7ec5b8` 的 PrepareWait、PrepareTimeout 兩段 root 各跑正例與 `-Mutation drop`：兩個正例 verdict=PASS（`M7_VERIFIED PASS`，HEAD `c7ec5b8`），兩個 drop verdict=FAIL、具名錯因 `M7_GAME_SET`。`ExploreEntry`、`SealRelease` 兩段與 `Final`（缺一段的負例）在 `c7ec5b8` 沒有同 HEAD 的 root（Tier 3 的 root 是 `771b1db`，會被 `M7_INPUT_IDENTITY` 擋），沒有跑。第一次執行漏傳 `-SourceRoot` 卡住約一小時（controller 操作錯誤，log 保留），重跑才得到上述結果。「漏 H 列」：controller 收尾時核人工清單每列都有結果（H01～H08 有結果，H09 未做）。）
- [ ] 試玩版（spec 11.4）：最終 code pin 的 (b) 達成之後、合併 main 之前，以 release JAR 打包到 `C:\Users\Ben\Documents\QC-test-builds\<日期>-<短 SHA>\`（JAR、SHA-256、繁體中文玩法說明：固定版本、安裝、玩法要點、已知限制含權限三點與降版、「先備份世界再試」）；不 push、不建 release。H06 用這個 JAR；最終 pin 在 smoke 之後改變時重打、H06 重驗。（不勾（比照 M8 從嚴）：成果已完成，但打包在 `c7ec5b8` 的同 SHA CI 讀回之前，與字面「(b) 達成之後」的順序不同。資料夾 `C:\Users\Ben\Documents\QC-test-builds\2026-12-12-c7ec5b8\`：`quantumchamber-0.1.0-SNAPSHOT.jar`（SHA-256 `603C02CFDABABEC9CF2CA12AFBD7193C092F72AA511103500EE200D60D08D895`，就是 H06 用的 JAR）與中文說明 `README.txt`（固定版本、安裝、已知限制、先備份世界）；沒有 push、沒有建 release；最終 pin 在 smoke 之後沒有改變。）
- [x] 文件：README、人工清單、note 結案節（只記最終證據、各片審查結論、額度與止損）、AGENTS、本計畫；一個起草加一席審查；正常 push；同 SHA CI 讀回後由下一筆文件勾選。（結案文件 `cbfa710`：一席審查初審 C0／I2／M11，修正後同席窄審 Approved C0／I0／M1；正常 push。同 SHA CI 49008724014：attempt 1 Windows `windows-native` 的 M5 GameTest 唯一失敗是投影不變格的熔岩偶發（使用者 2026-11-18 裁示可忽略的簽章，原判保留），連帶 M6 步驟 `M6_SCOPE_MISMATCH（m5）`；依使用者 2026-12-07 的單一 job 重跑規則以 `gh run rerun --failed` 重跑 attempt 1 失敗的兩個 job（`windows-native` 與不採計的 Ubuntu `build`）一次，attempt 2 的 Windows `windows-native` success（Ubuntu `build` 兩次都 failure，不採計）。本框在整合狀態文件勾選，比照 M8；逐筆紀錄見 M9 note「最新：M9 整合與工作樹退役」。）
- [ ] main ff-only、tag `m9`、worktree 退役：各自另問使用者。（不勾：工作樹在整合狀態文件 push 之後才退役（比照 M8）。三項已各自問過（2026-12-13，M9 note「第十八次」）：main 以 `--ff-only` 從 `e0e6b3d` 前進到 `cbfa710` 並 push、讀回；annotated tag `m9`（object `5e45cce96dfdf896efa67ee06405de48f7040be2`、peeled `cbfa710`）已 push、讀回；工作樹比照 M8 文字紀錄取代備份後刪除，刪除結果由下一個 milestone 開工時的文件記錄。）

---

## 6. 驗證接線與時間估算

### 6.1 GameTest 段與建段時間表

- 類別與段（使用者第 32 題）：

  | 類別（現有案數 → M9 之後，估） | 段 | 加案的 task |
  | --- | --- | --- |
  | `M7HomeEntryGameTests`（13 → 15） | 既有 `Entry` | T4 |
  | `M7SealReleaseGameTests`（8 → 13） | 既有 `Corridor` → T13 移到新段 `SealRelease` | T5、T13 |
  | `M7ExploreDepartureGameTests`（10 → 18） | 既有 `Entry` → T8 移到新段 `ExploreEntry` | T8 |
  | `M7PrepareWaitGameTests`（新，0 → 10：一般門列 5、HOME 列 4、一般門列 TAKEOVER 1） | 新段 `PrepareWait` | T9、T12 |
  | `M7PrepareTimeoutGameTests`（新，0 → 6：V05 1、V06 一般門列 5） | 新段 `PrepareTimeout` | T11 |
  | `M7HomeEntryTripGameTests`（6 → 7） | 既有 `EntryTrip` | T12 |
  | `M7ExploreTripGameTests`（10 → 11） | 既有 `ExploreTrip` | T12 |
  | M5 run 四個類別（60 → 約 102） | `windows-native` 的「Windows 原生 M5 GameTest」步驟 | T4、T5、T6、T6A、T9、T10、T12 |
  | default 的 `M1ChamberGameTests`、`M2CorridorGameTests`（166 → 約 197） | `windows-native` 的「Windows 原生建置與 GameTest」步驟 | T4、T5、T6、T6A、T8 |

- 建段時間表（驗證工具不接受沒有類別或列了未宣告類別的段，`S/m7-ci-gametest.ps1:92-108`；所以每段在它第一次有新案或要搬類別的 task 才建）：

  | 時間點 | 動作 | 段名守門字串（`W:55`、`:222`） |
  | --- | --- | --- |
  | T8 | CI commit 把 `M7ExploreDepartureGameTests` 移到 `ExploreEntry`；`m7-validation` job 上限 90 → 150 分 | `…,ExploreTrip,ExploreEntry` |
  | T9 | test commit 先把 `M7PrepareWaitGameTests` 暫放 `Passage`；CI commit 建 `PrepareWait` 並移入 | `…,ExploreEntry,PrepareWait` |
  | T11 | test commit 先把 `M7PrepareTimeoutGameTests` 暫放 `PrepareWait`；CI commit 建 `PrepareTimeout` 並移入 | `…,PrepareWait,PrepareTimeout` |
  | T13 | CI commit 把 `M7SealReleaseGameTests` 移到 `SealRelease` | `…,PrepareTimeout,SealRelease` |

- 每筆建段的 CI commit 要同時改（比照 M8 6.1）：`S/m7-inventory.json` 的 `gametestSegments`（新段附在最後）；`W` 的 `m7-validation`：「執行 M7 <段> 段 GameTest」（20 分）、「確認 M7 <段> 段精確集合與隔離」（`-VerifyOnly -SelfTest`，10 分）、artifact `m7-<段小寫>-<平台>`，以及 `W:55`、`:222` 的段名守門字串；`S/ci-rule-check.ps1:36`（ValidateSet）與 `:93`（`$m7Steps`）；`S/m7-ci-gametest.ps1` 只改註解；`S/README.md` 新增一節記分配、預期數字與 450 秒回報線。定向：新段的 `ci-rule-check` 正例與 `-Mutation drop`、`Final` 正例與缺新段的負例、`gates.ps1 -Mode M7GameTest -M7Segment <新段>` 一次；一席審查。
- `ExploreEntry`、`PrepareWait`、`PrepareTimeout` 的案例都只在 Windows（`_windows`），Ubuntu 各留一行 `M7_SEGMENT_PLATFORM_SKIP`；`SealRelease` 含 portable 案例，兩平台都跑。
- 新類別暫放既有段時那一段的秒數會暫時偏高，所以 production commit 與建段的 CI commit 一起 push，結案採計 CI commit 的同 SHA CI（M8 6.1 的做法）。
- （紀錄，不使用；使用者第 32 題選了選項 1）Q3 選別的選項時：選項 2 同上分配、不改 job 上限；選項 3 同上分配，另拆 job（要先設計彙總步驟，plan 另補）；選項 4 照 spec 原文放：V05、V06（一般門）、V07（一般門，含 TAKEOVER）在 `M7ExploreDoorGameTests`、V07（HOME）在 `M7HomePassageGameTests`、V09（投影）留在 `Entry`、V16 留在 `Corridor`，不建段。

### 6.2 CI 秒數的估算方法

- 資料：M8 最後三次同 SHA CI（M8 note :9 的 48453800363、:69 的 48323375571、:135 的 48298436388 attempt 2）Windows `m7-validation` 各段執行 step 的秒數，取最高值當基準；每案秒數 c＝(最高－60)／案數（60 秒是 Gradle、testmod 編譯、開服與停服的固定開銷，照 M8 6.2）。

  | 段 | 三次（秒） | 最高 | 案數 | c |
  | --- | --- | --- | --- | --- |
  | Main | 414／396／412 | 414 | 36 GT＋M7 JUnit | — |
  | Corridor | 359／347／365 | 365 | 36 | 8.5 |
  | Select | 333／337／351 | 351 | 28 | 10.4 |
  | Passage | 297／299／315 | 315 | 24 | 10.6 |
  | HomeDoor | 340／348／419 | 419 | 23 | 15.6 |
  | Entry | 355／339／376 | 376 | 23 | 13.7 |
  | EntryTrip | 264／279／294 | 294 | 14 | 16.7 |
  | ExploreSelect | 397／377／393 | 397 | 22 | 15.3 |
  | ExploreDoor | 310／285／307 | 310 | 15 | 16.7 |
  | ExploreTrip | 315／330／344 | 344 | 10 | 28.4 |

- 新案的成本（fix1 依技術席 PT-M7 重算，長案照同一套方法加成）：
  - 一般案：取所在段（或性質最近的段）的 c；
  - 一般門列的等待與逾時案：每案都要先有 B 的投影，再從 B 經一般門出發到準備，性質介於 ExploreDoor（16.7）與 ExploreTrip（28.4）之間。等待案（至少 400 ticks）約 21 秒；逾時案（縮短的上限約 400～600 ticks）約 22 秒；V06 (1) 有界重試一案約 40 秒；
  - HOME 列的等待案約 15 秒；「超過 6000 ticks」一案約 70～100 秒（M7 run 每 tick 至少 10 ms，6000 ticks 至少 60 秒，CI 上 tick 可能更慢；推論）；
  - 接管與端到端旅程另加約 25～40 秒。
- 估算（使用者第 32 題的分配；最高值基準，一個 task 一個 task 疊加）：

  | 段 | 估算 | 結果（秒） |
  | --- | --- | --- |
  | Entry | T4：376＋2×13.7＝403；T8 移出 10 案：403－137 | 約 266 |
  | ExploreEntry（新） | 60＋18×13.7 | 約 307 |
  | PrepareWait（新） | 60＋5×21（一般門等待）＋3×15＋100（HOME 等待）＋30（一般門 TAKEOVER） | 約 340 |
  | PrepareTimeout（新） | 60＋22（V05）＋40（V06 (1)）＋4×22 | 約 210 |
  | Corridor | T5：365＋2×13＝391；T13 移出 SealRelease 8 案＋2 案：391－68－26 | 約 297 |
  | SealRelease（新） | 60＋8×8.5＋2×13＋3×25 | 約 229 |
  | EntryTrip | 294＋40 | 約 334 |
  | ExploreTrip | 344＋40 | 約 384 |
  | 其他段 | 不變 | Main 414、Select 351、Passage 315、HomeDoor 419、ExploreSelect 397、ExploreDoor 310 |

  - 等待提示與逾時合在一段（fix1 之前的寫法）約 490 秒，超過回報線，所以拆兩段（[P-10]）。
  - 選項 4（不加段，照 spec 原本的類別）時：Entry 約 513（376＋10×13.7）、ExploreDoor 約 595（310＋一般門的逾時 6 案、等待 5 案與 TAKEOVER 1 案）、Passage 約 460（315＋HOME 4 案）、Corridor 約 466（365＋SealRelease 5 案）。四段都超過約 450 秒的回報線；ExploreDoor 也逼近每段 Gradle 呼叫 600 秒的硬上限（`S/gates.ps1:234` 的 `Invoke-Gradle`，總時限 600 秒、idle 90 秒；規格席 F-M7）。這是未選的選項 4，只作紀錄。
- `m7-validation` Windows job：
  - M8 結束時約 64～68 分（M8 note :69、:135、:187、:224）。
  - 使用者第 32 題的分配新增：M7 案約 33 個（約 750 秒），加上四組新段的開銷（每組執行 step 約 60 秒、驗證 step 約 50 秒、上傳約 10 秒，共約 480 秒），合計約 20 分，估 84～88 分。
  - M8 plan 6.2 對加三段的事前估計是一般約 52 分，M8 期間實測 61～68 分。期間另有案數增加，差距不全是估計誤差；推論事前估計偏低約 15～25%，換算約 97～110 分，會超過 90 分的 job 上限（Q3；使用者第 32 題改成 150 分）。
  - 每個執行 step 仍各有 20 分、每個驗證 step 各有 10 分的上限（`W:41`、`:47`），真的卡住時由 step 上限先擋下，所以 job 上限主要是安全網。
- `windows-native` job：
  - 「Windows 原生建置與 GameTest」（clean build、全部 JUnit、default GameTest；上限 45 分＝2700 秒，`W:900`）：M8 最近 1068～1336 秒，歷來最高 1436 秒。M9 加約 31 案（default 每案約 6～7.7 秒；含 T6A 的 3 案）與約 95 個 JUnit（含 T6A 約 15 個），估 +275 秒，最高約 1715 秒，低於上限的 75%（2025 秒）。
  - 「Windows 原生 M5 GameTest」：上限 20 分＝1200 秒（`W:909`），使用者第 33 題改成 35 分＝2100 秒（T4 的 CI commit）。spec D-23、第 17 節第 2 項寫成「比照 45 分鐘上限」，實際是 20 分。M8 最近 348～480 秒（60 案）。
    - M9 加約 40 案，逐類估計：接管 12 案約 210 秒（10 案各約 15 秒、V14 (5) 與 V23 (5) 各約 30 秒），逾時 7 案約 115 秒（V04 約 20、V06 (1) 約 35、其餘各約 12），等待 5 案約 50 秒，其餘 16 案（外觀、外殼、挖掘、放置）約 150 秒；合計約 525 秒（M5 run 每 tick 至少 10 ms，`build.gradle:218`）。
    - 一般約 935～1005 秒（以 M8 的 407～480 秒加約 525 秒）。慢的 runner 以 M8 實測的快慢比（480／348≈1.38）推：935×1.38≈1290 秒、1005×1.38≈1390 秒（技術席 F1-M6 寫明基準）。兩者都超過原本的 1200 秒，都低於 35 分（2100 秒）的回報線約 1600 秒（Q4，使用者第 33 題）。T6A 再加約 30 秒（能量柱與 T5 時期投影兩案）：一般約 965～1035 秒、慢的約 1330～1430 秒，仍低於約 1600 秒（v1.4 修訂）。
  - job 合計：一般約 56 分、慢的約 68～70 分（技術席逐步加總），低於 90 分 job 上限。
- 第一次 CI 以實測校正上表。任一項超過下列回報線，先停下報使用者，不自行移案或放寬：
  - M7 段：約 450 秒（每段硬上限 600 秒）；
  - CI 的 M5 步驟：約 1600 秒（上限依使用者第 33 題改成 35 分＝2100 秒；T4 之前仍是 20 分，回報線約 900 秒）；
  - `m7-validation` job：約 120 分（上限依使用者第 32 題改成 150 分；T8 之前仍是 90 分，回報線約 85 分）；
  - 本機任一 `Fresh-Game` 步驟（`Full`、`GameTest`、`Legacy`、`M4NormalGameTest`、`M5GameTest`）：約 1600 秒（上限依使用者第 33 題由 1200 改成 2100 秒；改之前回報線約 1000 秒；1.5）。
  - 規則：回報線取上限的約 75～80%（450／600、1600／2100、120／150）。未選的 Q4 選項 2（30 分）時是約 1350 秒，只作紀錄（規格席 F-M7）。

### 6.3 原生列與 SelfTest

- M7 原生（`m7-home`）：不新增列（[D-22]），維持 86 列、172 phase；SelfTest 負控單份 826、CI 門態彙總 926（M8 note :69），都低於使用者 2026-11-19 的每次 1000 個；時間約 13 秒，低於 120 秒。M9 的 production 改動不改原生列的預期（T4、T5 的 focused 以 `m7-home-probe.ps1 -DoorState ordinary` 實跑確認；完整回歸跑全部 86 列）。
- M5 collapse 原生鏈：T14 加一條 `takeover`（2 phase：1 HALT、1 stop），放在**獨立的 phase 表**：既有的 69 phase、31 HALT 與 W10 的核對都不變，run-all 的 SUMMARY 另加 `m9takeover=2`。只在本機 run-all，不在 CI（`S/README.md:468`）。這支 probe 沒有 SelfTest 負控，不受 1000 個的上限約束。
- 不新增 CI job 或分片（Q5，使用者第 34 題）。

### 6.4 本機完整回歸的時間

- M8 最終 `run-all-63cb81bd…` 2 時 22 分（`531cf14`）；M8 期間實測 2 時 22 分～3 時 49 分（機器慢時）。
- M9 增量估計，合計約 +22 分（含 T6A 約 2 分）：一般約 2 時 44 分，慢時約 4 時 23 分。
  - default：約 +28 案，本機約 1.5 分；
  - M5 run：約 +40 案，每 tick 至少 10 ms，約 6 分（含接管與有界重試的長案）；
  - M7 段：約 +33 案與四個新段的開銷，約 8 分，含 HOME 列 6000 ticks 一案約 65 秒；
  - JUnit：約 +80，約 1 分；
  - M5 collapse 的 takeover 鏈：2 個 phase，約 2 分。
- 單一步驟的本機時限（`Fresh-Game`，1.5，技術席 PT-M9、F1-M6）：使用者第 33 題把 `S/gates.ps1:480` 的 1200 秒改成 2100 秒，五個非 M6 的 mode 一起變（T4 的 CI commit）。
  - full step：M7 時期本機 610～728 秒（M7 note :1081），M9 加 default 約 31 案、JUnit 約 95 個（含 T6A），估約 730～850 秒；慢時（以 M8 的 2 時 22 分～3 時 49 分推約 1.6 倍）可能到 1150～1350 秒（推論）。會撞原本的 1200 秒，不會撞 2100 秒，也低於約 1600 秒的回報線。
  - M5 GameTest step：本機 M8 的單步秒數沒有記在 note（未核），M9 估增加約 6 分。
  - 本機任一 `Fresh-Game` 步驟超過約 1600 秒，先停下報使用者；再改上限是放寬時限，要先問使用者。
  - T1～T4 的完整回歸仍以 1200 秒跑（上限的 CI commit 排在 T4 的完整回歸之後），回報線約 1000 秒；那時 M9 的新案還少，推論不會撞到。
- 「不得跨午夜」已取消；長時間回歸啟動前仍核對 `RebootRequired`（1.4）。

### 6.5 accept-check 的預期值

固定：`-Rows 86 -Phases 172 -NegCount 826 -RecoveryPhases 25 -CollapsePhases 69`（T14 的鏈另立 phase 表，不計進 `m5collapse`）；`-JUnit` 一律以該次實測（M8 結束 1338，M9 估 +約 80）；`-ExpectedHead <pin>`。T14 之後另看 SUMMARY 行的 `m9takeover=2`。

| 完整回歸的 task | `-M7Game`（段序照 `gametestSegments`） |
| --- | --- |
| T1、T2、T3 | `Main:36,Corridor:36,Select:28,Passage:24,HomeDoor:23,Entry:23,EntryTrip:14,ExploreSelect:22,ExploreDoor:15,ExploreTrip:10` |
| T4 | 同上，`Entry:25` |
| T5、T6、T7 | 同上，`Corridor:38,…,Entry:25` |
| T8 | `Main:36,Corridor:38,Select:28,Passage:24,HomeDoor:23,Entry:15,EntryTrip:14,ExploreSelect:22,ExploreDoor:15,ExploreTrip:10,ExploreEntry:18` |
| T9、T10 | 同上，加 `,PrepareWait:9` |
| T11 | 同上，加 `,PrepareTimeout:6` |
| T12 | `Main:36,Corridor:38,Select:28,Passage:24,HomeDoor:23,Entry:15,EntryTrip:15,ExploreSelect:22,ExploreDoor:15,ExploreTrip:11,ExploreEntry:18,PrepareWait:10,PrepareTimeout:6` |
| T13、T14、T15 | `Main:36,Corridor:28,Select:28,Passage:24,HomeDoor:23,Entry:15,EntryTrip:15,ExploreSelect:22,ExploreDoor:15,ExploreTrip:11,ExploreEntry:18,PrepareWait:10,PrepareTimeout:8,SealRelease:13`（T13 結案時依實測更新：`PrepareTimeout` 由估計的 6 改為 8——T11 實測 7、T12 Step 0 加 1；合計 266） |

案數是逐項列案的估計，以各 task 的實測為準（實測與上表不同時，結案報告寫明差異與理由）；段序照使用者第 32 題的分配。

---

## 7. 使用者裁示（2026-12-10）

來源：controller 在 plan 兩席窄審清零之後，依使用者原話「plan 審查清零就直接問我，趕快進入實作」，以 AskUserQuestion 分兩次（4＋3 題）提問；題目與選項由 controller 依本節 fix1 版的七題撰寫（第 33 題依技術席 F1-M6 併入本機上限，第 34 題選項 1 的說明依規格席 F-M3 更正）。時間 2026-12-10 18:4x（台北時間）；提問時的 plan SHA-256 `d0dbf8a73a2bca17ec9b1dcab476f782932912d86ad82aae0088fb78b787cffb`。七題都選建議項。題目、所選與未選選項的說明全文另存 M9 SDD `user-m9-ruling-q30-36-20261210.json`，M9 note「第十二次（plan 第 7 節；第二個對話）」照錄題目與所選選項。下面照錄題目與所選選項；每題最後一行是本計畫的落實（起草者的整理，不是使用者原話）。

### 7.0 待使用者知悉（不必裁示）

以下各點在提問前已寫在本計畫；其中「完整回歸變長」一點已依第 33 題更新。

- **新增的測試數**：逐項列案之後，M9 約新增 100 個遊戲內自動測試（GameTest：default 那一輪約 28、M5 那一輪約 40、M7 各段約 33）與約 80 個程式單元測試（JUnit），比 spec 起草時粗估的 40～55 個多。案數以實作時的實測為準。
- **測試換地方放，斷言不變**：spec 指定在 default 那一輪跑的幾個情況（燈號「通道開」、旅程中與永久封存時的外殼轉換、挖掉控制器之後投影艙變 Dead Chamber、永久封存解除後的生存拆除等），都需要平行宇宙或旅程；而 default 那一輪規定不能建立宇宙，所以改在 M5 或 M7 的那一輪跑，要檢查的事一項不少（[P-3]）。controller 判斷這不屬於要先問你的五類，在這裡告訴你。
- **燈光亮度等精確數字在你確認材質之後才寫進測試**：截圖確認時你可能調亮度、合金花紋張數，所以這些數字等你確認後才固定（[P-5]）。
- **中間版本不能試玩**：M9 分 15 片做，T15 之前 feature 分支上的版本玩法不完整（例如有接管但門的權限還沒補、材質是暫定圖）。這些版本不合併 main、不出試玩版；你若要中途試玩請先問，會先說明當時的狀態（[P-8]）。
- **完整回歸變長**：本機完整回歸估一般約 2 時 42 分、慢時約 4 時 20 分（M8 最終 2 時 22 分）。本機的建置與遊戲內測試各步上限依你第 33 題由 20 分（1200 秒）改成 35 分（2100 秒），超過約 1600 秒時會先停下來問你。
- **測試名稱裡的「M7」**：M9 在 M7 驗證工具裡的新測試沿用 `m7_home_…` 的名稱與 M7 的 CI 段，這是為了沿用已驗過的工具；名稱裡的 M7 指驗證工具，不指 milestone（[P-2]）。
- **回原艙等待「超過 5 分鐘也不取消」那一案要真的等 6000 個遊戲刻**（至少 60 秒），所以那一案特別長；它和另一個長案會每隔一段時間印一行進度，避免被測試工具誤判成卡住（[P-11]）。

### Q1（第 30 題）　保護檔 `HomeClosure` 的改法

- 題目：「保護檔 HomeClosure 的改法：「保護檔」是 M7 指定改之前一定要先問你的檔。「準備 5 分鐘逾時取消」用在從投影艙經一般門出發的旅程時，要改其中的 HomeClosure（負責這種旅程結束時的收尾）。你第 9 題已預告會再確認改法。改法只有四處：①新增一個判斷，只對「一般門、目的地是另一個宇宙、正在準備、全員已回到出發艙」的旅程在逾時那一刻判定可以結束（回原艙的旅程一律不會）；②新增一個入口，寫下新的結束原因「準備逾時」，之後走 M7 已驗過的收尾（上鎖、門改一般開門、存檔、留收據）；③結束提示加「目的地準備逾時，這趟已取消」；④檔頭說明的入口清單補一筆（只改註解）。其他部分一律不動。同意嗎？」
- 使用者選：「同意照這四處修改（建議）」。選項說明：「逾時取消和參與者自己關門取消走同一套已驗過的收尾，改動集中在新增的四處。」
- 未選的選項：原文見 note 第 30～36 題（說明全文在上述 json）。
- 本計畫的落實：T11 只改 Q1 這四處（`HomeClosure.java` 的 `prepareTimeout`、`onPrepareTimedOut`、`notifyClosed` 的 `PREPARE_TIMEOUT` 分支、類別說明的入口清單）；其他部分一律不動。題目裡的四處與 fix1 起草時的 Q1 表（`prepareTimeout`、`onPrepareTimedOut`、結束提示、類別說明）一一對應。

### Q2（第 31 題）　其他保護檔

- 題目：「其他保護檔（HomeRootFence、HomeRootTickets 與 7 個保護測試檔）M9 都預計不改。只有一點要實際跑過才確定：M9 會把原艙的基岩外殼自動轉成合金，也會在艙門寫拼圖位置、在控制器寫燈號；而保護測試檔 M7HomeClosurePhases 用基岩蓋原艙。讀程式推論它不受影響。如果實際跑過發現保護測試檔只因為外殼材料或新的方塊狀態而失敗，要怎麼處理？」
- 使用者選：「停下來先問你（建議）」。選項說明：「照現行規則，改保護檔之前一定先問；可能多停一次。」
- 未選的選項：原文見 note 第 30～36 題（說明全文在上述 json）。
- 本計畫的落實：T4、T5 的 focused 以 `m7-home-probe.ps1 -DoorState ordinary` 與 M7 `Main` 段實跑 T4 testmod；任一保護測試檔只因外殼材料或新的方塊狀態失敗，就停下來問使用者，不先改。

### Q3（第 32 題）　M7 的 CI 段與 `m7-validation` job 的上限

- 題目：「GitHub 自動測試（CI）把 M7 驗證工具的測試分成好幾「段」，每段硬上限 600 秒、超過約 450 秒我就先停下來問你；加新段一向要問你。M9 在這些段新增約 33 個測試，照 spec 原本的位置放，有四段會超過回報線（ExploreDoor 約 595 秒，逼近硬上限）。另外整個 Windows M7 測試工作現在約 64～68 分，加完約 84～88 分、可能到 110 分，而它的上限是 90 分。要怎麼處理？」
- 使用者選：「加 4 段，工作上限 90→150 分（建議）」。選項說明：「新增 ExploreEntry、SealRelease（各把一個既有測試類別整個搬過去）、PrepareWait、PrepareTimeout（新類別）；各段約 210～385 秒，都在回報線以下；要檢查的事一項不少。工作上限只是安全網，各段仍有自己的上限；整個工作超過約 120 分會先問你。」
- 未選的選項：原文見 note 第 30～36 題（說明全文在上述 json）。
- 本計畫的落實：[P-10]、6.1：加 `ExploreEntry`（T8）、`PrepareWait`（T9）、`PrepareTimeout`（T11）、`SealRelease`（T13）四段；T8 的 CI commit 把 `m7-validation` job 上限（`W:23`）90 → 150 分。回報線：每段約 450 秒、整個 job 約 120 分（6.2）。

### Q4（第 33 題）　M5 GameTest 步驟與本機 `Fresh-Game` 的上限

- 題目：「M5 那一輪遊戲內測試的時間上限：GitHub 上有一步專跑 M5 那一輪的測試，上限 20 分（spec 原本寫成 45 分，實際是 20 分）；本機完整回歸裡同類步驟的上限也是 20 分（1200 秒）。這一步現在約 350～480 秒，M9 預估新增約 40 個測試（接管類每個要跑兩趟旅程），重新估算後一般約 935～1005 秒、慢的機器約 1290 秒，會超過 20 分。要怎麼處理？」
- 使用者選：「CI 與本機都改成 35 分（建議）」。選項說明：「只改兩個數字（CI 一個、本機驗證腳本一個），一席審查。慢的機器仍有約 800 秒餘裕；任一邊超過約 1600 秒我會先停下問你。代價是真的卡住時多等 15 分鐘才失敗。」
- 未選的選項：原文見 note 第 30～36 題（說明全文在上述 json）。
- 本計畫的落實：T4 的 CI commit 改兩個數字：`W:909` 的 M5 步驟 20 → 35 分；`S/gates.ps1:480` 的 `Fresh-Game` 1200 → 2100 秒（讀碼：同一個字面值給 `Full`、`GameTest`、`Legacy`、`M4NormalGameTest`、`M5GameTest` 五個 mode，`M6GameTest` 的 180 秒不變；起草者依讀碼與「只改兩個數字」的落實，controller 確認採用，理由與告知使用者的方式見 1.5）。回報線兩邊都是約 1600 秒（1.5、6.2、6.4）。

### Q5（第 34 題）　「真的重開伺服器」的測試怎麼加

- 題目：「「真的重開伺服器」的新測試怎麼加？M9 要新增一個這類測試（spec V17）：新艙接管舊外殼之後模擬當機、再重開伺服器，確認一切接得上。它只在本機完整回歸跑。現在這類 M5 測試有一張 69 項的清單；其中一項 W10（驗「M5 時期的舊存檔升級」）用一份固定不動的 M5 舊版程式跑，舊版那邊也記著當時的 69 項清單，兩邊要逐項相同。所以新測試若加進這張清單，兩邊對不上，完整回歸一定失敗。不新增 M7 那類重開測試、自我檢查負控數維持在你訂的上限內、也不新增 GitHub 工作，這些不變。要怎麼做？」
- 使用者選：「另立清單，既有 69 項與 W10 都不動（建議）」。選項說明：「新測試放進只有它自己的清單；既有 69 項、W10 的核對、完整回歸總結裡核這張清單的那幾行一個字都不改，只新增部分。那一片先以定向測試確認，最後的完整回歸再整體確認 W10 與新測試都通過。」
- 未選的選項：原文見 note 第 30～36 題（說明全文在上述 json）。
- 本計畫的落實：T14：新鏈放進獨立的 phase 表；既有 69 項、W10 的核對、`$expectedCollapse` 與 7b 區塊不改，共用程式只加參數或欄位。T14 以定向（`-Only w10,takeover`、AST 抽出的新核對段）確認，T15 的最終完整回歸再整體確認 W10 與新測試都通過。原本的退路（改 W10 的核對）等於未選的選項，要用時先另問。

### Q6（第 35 題）　材質截圖由誰操作

- 題目：「外觀材質要在測試世界截圖給你確認（你第 6 題選的做法）。截圖要開遊戲 client，由誰操作？」
- 使用者選：「由 Claude 代操作開發用 client（建議）」。選項說明：「在新建的專用測試世界、用測試工具造出 6 種燈號等狀態，截完整理成一份索引給你看；不碰你自己的世界，證據放 repo 外。開始前會先告訴你時段。」
- 未選的選項：原文見 note 第 30～36 題（說明全文在上述 json）。
- 本計畫的落實：T7 由 Claude 代操作開發用 client 截圖；開始前先告訴使用者時段；只用新建的專用測試世界，證據放 repo 外。依 note 的 controller 讀法，這個同意只限材質截圖，不含 T15 的人工 smoke（開始前另問）。

### Q7（第 36 題）　spec 勘誤：V29「凋零破壞不了」那一句

- 題目：「spec 勘誤：驗收 V29（防止凋零、爆炸讓艙的方塊被複製）有一句寫不成。原句要求「直接呼叫遊戲的破壞方法，讓凋零去破壞受保護的外殼格：方塊仍在、沒有掉落物」。但 spec 自己寫明這個破壞方法是「先掉落、再改方塊」，保護只擋得住改方塊，所以一定會掉出一塊合金。真正擋住凋零的是另一層：把這三種方塊列進「凋零破壞不了」的清單，凋零動手前會先查這份清單。要不要把這一句改成：檢查三種方塊都在「凋零破壞不了」與「終界龍破壞不了」兩份清單裡、凋零的判斷回「不能破壞」？TNT 爆炸那句不變；指令或其他 mod 直接呼叫那個破壞方法仍會掉落，寫進已知限制。」
- 使用者選：「同意這樣改（建議）」。選項說明：「防凋零複製物品的目的不變，檢查改成寫得出來、也真的在保護玩家的那一層；README 的已知限制多一句。」
- 未選的選項：原文見 note 第 30～36 題（說明全文在上述 json）。
- 本計畫的落實：spec 文末新增「勘誤（2026-12-10，plan 審查後；使用者第 36 題同意）」節（檔頭變更紀錄記為 v1.3 勘誤），V29 以勘誤節為準；T6 的 `m9_wither_and_tnt_cannot_duplicate` 照勘誤節的斷言；T15 的 README 已知限制加「指令或其他 mod 直接破壞（`breakBlock`）受保護的艙格時可能掉落」。

---

## 8. 人工 smoke（T15，開始前另問使用者代操作）與材質確認（T7）

只用新建的專用測試世界；HEAD、release JAR 的 SHA-256、按鍵與畫面、比較器與燈號、玩家位置與 log 記在 `docs/manual-acceptance/2026-12-10-m9-manual-smoke.md`，證據放 repo 外 `C:\Users\Ben\Documents\QC-acceptance-evidence\<日期>-m9\`。

| ID | 做法（spec 11.2） | 預期 | 涵蓋的 task |
| --- | --- | --- | --- |
| H01 | 開發 client 加 testmod 擋住準備（不縮短上限），從原艙出發，等滿 5 分鐘。 | 約每 10 秒看到等待提示；逾時看到「目的地準備逾時，這趟已取消」；門開著；只斷電再供電不出發；親手關門才再出發。 | T9、T10 |
| H02 | 同上，從投影艙經一般門出發。 | 同上（B 門）。 | T9、T11 |
| H03 | 兩人從艙 Z 出發、選門之後，甲先被送回 Z、乙還在走廊；甲走進另一座原艙 A、在艙內關門；另一次甲點 Controller 關門。 | 甲看到「有參與者還在另一趟旅程中」，約每 10 秒；比較器 7；點 Controller 當下看到的是被拒原因，不是「條件已齊，等待啟動。」；乙返還之後 A 照常出發。 | T8 |
| H04 | 去過某宇宙後創造模式拆除原艙，原地同朝向重建；出發到抽到那個宇宙（EXISTING）；另一人原本困在那裡。 | 不封存；艙內箱子保留；困住的人之後從那座投影艙經 HOME 門回到新原艙。 | T12、T13 |
| H05 | 外觀：門關時的十字（艙外、艙內）、夜晚亮度、6 種燈號、走廊側門與回家門不變、量子膜照舊；有 Sodium／Iris 時再看一次（沒有就記未驗）；合金外殼的原艙與投影艙近看、遠看。v1.4：艙內看地板、內壁、天花板（白天、夜晚）；正面看門框直燈條與燈點；從艙外看側牆與後牆（白天、夜晚）；開門時看門框；旅程中與通道開時看艙心；走一趟看走廊牆與入口艙。 | 與 T7 確認的截圖一致；側牆外側與門框側面沒有裝飾圖，夜裡外牆上光柱位置的格比較亮（已知限制，照實記錄）；能量柱在燈號 3、4 時出現、其他燈號沒有、玩家穿得過，記下是否連續。 | T4、T5、T6A、T7 |
| H06 | release JAR main-only（就是試玩版的 JAR）：實跑一趟出發與回家、看外觀；開一份 M8 存檔的複本，舊艙在供電與開關門後換成新外觀、基岩外殼轉成合金、裝飾出現；去一次舊投影，修復之後裝飾出現。 | mod 清單沒有 testmod、沒有 mixin 錯誤；舊艙自動換外觀與合金。 | T15 |
| H07 | testmod 擋住 A 的核對，從投影艙選 HOME 門。 | 約每 10 秒看到「正在確認原艙能不能回…」；超過 5 分鐘不取消；關門取消這趟。 | T9 |
| H08 | 純生存一輪：新的生存世界取得材料、合成三種方塊（配方書在拿到紫水晶碎片、合金時出現），蓋艙、接紅石、喝藥、出發；回來之後斷電挖外殼一格；接回電試著補格與挖另一格；斷電約 1 秒後補回；挖控制器；在平行宇宙試著挖投影艙與放置方塊（生存、創造）；挖下一個裝飾格（例如內壁光柱）、放回去。 | 該挖的看得到裂痕、挖完掉落；有電時開始挖就看到 `m9.mine_refused`（記下 client 端的實際樣子）；平行宇宙挖不動、沒有裂痕、看到 `m9.mine_refused_projection`，生存與創造都放不下；裝飾格掉一般合金、放下沒有裝飾，接回電、協調之後那一格補回裝飾。 | T6、T6A |
| H09（選做一次） | 在 7×7×7 外面包一層紅石夾層與一層裝甲（9×9×9），正面留出門口與 Controller，照常出發、回家（spec 文末修訂 R-10；規格席 S-M12）。 | 結構判定、出發與回家都照常；投影艙只有 7×7×7；外層的紅石不因外殼轉換或裝飾寫入而觸發。選做：做了記結果，沒做記「未做」，不擋完成定義 (c)（controller 的決定（2026-12-11），N-1）。 | T15 |
| G01 | 材質截圖確認（spec 5.6）。 | 使用者確認，原話記入 M9 note。 | T7 |

## 9. 完成定義與驗收索引

完成定義照錄 M9 note「沿用 M8 的常駐規則」⑥（spec 11.3 同此節錄；不一致時以 note 為準）：

> - 完成定義四件事：
>   - (a) 玩家用正常操作就能遇到並看到 M9 的五件事：準備逾時取消與等待提示、出發被拒的提示、重建後接管舊外殼、新外觀（含合金外殼，第 22、23 題）、生存模式取得材料、蓋出並拆除一座艙（合金外殼、門板、Controller；第 21～23 題追加）；
>   - (b) 最終 code pin 的本機 Windows 完整 run-all 自然 `END ALL exit=0`，同 SHA CI 的 Windows 各 job 全 success；
>   - (c) 人工 smoke 有結果；
>   - (d) main ff-only 與 tag `m9`，實際執行時各自另問。
> - (a) 的措辭是 controller 的換算，binding spec 起草時以本節為準。
> - 收斂裁示第 0 條的限制句照用：「不在這四件事裡的工作，除非是審查的 Critical／Important，一律不做。」
> - 下列三件是使用者裁示範圍內的交付，不算「這四件事以外的工作」：試玩版（第 3 題）、README 補寫權限的已知限制（第 12 題兩點，加上第 27 題一點）、外觀材質截圖交使用者確認（第 6 題）。這是 controller 的讀法，不是使用者裁示。

- 對應到 task：
  - (a)：自動證明 V04、V05、V07、V09、V13、V15、V19、V20、V23、V25～V28、V30、V32、V33、V34（spec 11.3）；人工證明 H01～H05、H07、H08。
  - (b)：T15 的最終證據（6.5 的最終值）。
  - (c)：T15 的人工 smoke（第 8 節）。
  - (d)：T15 最後一個核取框，各自另問。
  - 三件交付：試玩版（T15）、README（T15）、材質截圖確認（T7，G01）。spec 11.3 把三件列為 M9 完成的門檻（起草者的讀法，spec 16 B.14），本計畫照辦。
- V 對應：

  | V | task | V | task |
  | --- | --- | --- | --- |
  | V01 | T9（時點）、T10（上限與判定）；「HOME 列在任何 `now−since` 都不逾時」在 T11 的 `#prepareTimeoutNeverForHomeRow` 與 T9 的 HOME 6000 ticks 案（規格席 P-M6） | V17 | T14（獨立 phase 表的鏈；定向 `-Only w10,takeover` 與 AST 抽出的新核對段）、T15（最終完整回歸整體確認 W10 與新鏈，使用者第 34 題） |
  | V02 | T2（資料）、T11（決策） | V18 | T1（結構、資源）、T4（公式、守門）、T6（資料檔）、T7（光照定稿值）、T6A（合金 40 個狀態、裝飾模型、帶 `strip` 的舊 NBT） |
  | V03 | T2 | V19 | T4 |
  | V04 | T10 | V20 | T4 |
  | V05 | T11 | V21 | T4 |
  | V06 | T10（舊列）、T11（一般門列） | V22 | 每個 production task 的完整回歸；T15 |
  | V07 | T9；TAKEOVER 在 T12（舊列 `m5_universe_m9_takeover_waits_for_old_trip`、一般門列 `m7_home_m9_general_wait_takeover_windows`） | V23 | T12 |
  | V08 | T9（類別）；語系在 T1、T6、T8～T10、T12 逐步加 | V24 | T1（判定）、T5（燈條位置）、T6A（裝飾表） |
  | V09 | T8 | V25 | T5、T6A（裝飾） |
  | V10 | T8 | V26 | T5、T6A（裝飾） |
  | V11 | T3；占用位置的規則在 T12 | V27 | T6、T6A（裝飾格的掉落） |
  | V12 | T3 | V28 | T6 |
  | V13 | T12 | V29 | T6（照 spec 文末勘誤節，使用者第 36 題） |
  | V14 | T12 | V30 | T6 |
  | V15 | T12 | V31 | T1（不隨 T6 改的部分）、T6、T7、T6A（合金依 `deco` 的光照關係） |
  | V16 | T13 | V32 | T6 |
  | V33 | T6A（能量柱）、T7（定稿參數） | V34 | T6A（走廊） |

- H01～H08：T15；H09（選做）：T15；G01：T7。
- 本計畫列的是待執行工作；實際的 task、fix round、審查、hash、CI 與阻點記在 SDD `STATUS.md`，tracked 文件由 controller 依事實同步。
