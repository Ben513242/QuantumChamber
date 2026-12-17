# G2 探險紀錄與世界辨認

## 最新：整合與發布 1.1.0（2026-12-17）

### 終稿裁示（14:1x，AskUserQuestion，題目與選項由 controller 撰寫）
- 題目：「QuantumChamber 1.1.0（G2 探險紀錄）的終稿可以發布嗎？內容：版本 1.1.0、tag v1.1.0 建在分支最新的 d9c291b（含剛改的 CI 精簡）；CHANGELOG 的 1.1.0 段；README 快速上手加第 8 步「探險紀錄」與接電說明、新增「G2 探險紀錄與成就」段；Release 說明如右側預覽。證據：重型 CI 13 個 job 全綠、各片 push CI 兩平台全綠、人工 smoke 6 項全 PASS。」
- 選：「照終稿發布（建議）」——「等 d9c291b 的 push CI 綠，核對它建出的 quantumchamber-1.1.0.jar（版本、LICENSE、沒有測試類別、含探險紀錄與成就）後：main 以 --ff-only 前進到 d9c291b、建 annotated tag v1.1.0、gh release create 附這個 JAR；再寫整合紀錄文件進 main，退役 G2 工作樹（分支保留；工作樹裡的 smoke 測試世界 G2-smoke 會一起刪掉，截圖證據在 repo 外保留）。」
- 未選：「只合併 main 與打 tag，Release 晚點」、「先不發，我要改內容」。
- controller 讀法：這些授權只用這一次，不外推（比照 M7～M10 與 1.0.0）。

### 執行結果
- 證據：
  - 重型 CI run 49979803263（`df9eebe`，dispatch）13 個 job 全 success；
  - `d9c291b` 的 push run 49988106560 兩平台 success：Ubuntu default 219、M5 111、M6 35、legacy 1、JUnit 1565，都 0 失敗；
  - 人工 smoke H01～H06 全 PASS（`3129254`）。
- main 以 `--ff-only` 從 `4b39b4b` 前進到 `d9c291b`，已 push。
- annotated tag `v1.1.0`（物件 `42a1bb9`）的 peeled 是 `d9c291b`，已 push。
- GitHub Release：https://github.com/Ben513242/QuantumChamber/releases/tag/v1.1.0（Latest，不是 draft 或 prerelease）。
  - 附檔是 `quantumchamber-1.1.0.jar`，從 run 49988106560 的 artifact `quantumchamber-jars` 取出，1,692,942 bytes，SHA-256 `9D0B1442B52B515E7153B5D40A5FF4019382270D066B951E74178F9A73950F47`。
  - 發布前核過 JAR：921 個 entry；`fabric.mod.json` 是 1.1.0、MIT、作者 Ben513242；含 `LICENSE_quantumchamber`、`exploration/*` 類別、兩個新 mixin（mixins json 已登記）與四個成就檔；除了合法的 `ModPresenceProbe` 之外，沒有 gametest、testmod、probe、fault 類別。
- CI 精簡生效：main（run 49993483309）與 tag（run 49993486560）的 push，五個重型 job 都是 skipped，只跑 `build` 與 `windows-native`。這兩輪的結果，以及這份整合紀錄（只改文件，不應觸發 CI）的核對，由下一個任務讀回。
- 工作樹 `.worktrees/g2-exploration-log` 在本文件併進 main 之後退役，分支保留。退役結果由下一個任務記錄。

## Step0（2026-12-17）

### 開工
- 使用者問「目前還有哪些項目沒做，整個模組玩法都做完了嗎」，controller 對照原始遊戲設計（`docs/QuantumChamber_Gameplay_Core_Design_v0.1.md` 第 16 節的 G0～G5）回報：G0、G3（M7）、G4（M8）已完成；G1 大部分完成（缺教學）；G2 探險紀錄沒做；G5 部分完成。
- 使用者打字：「開 G2 探險紀錄，先寫 spec」。
- 09:13 從 main `cf0931f` 開工作樹 `.worktrees/g2-exploration-log`、分支 `codex/g2-exploration-log`。
- controller 讀法：這次只寫 spec。依專案慣例，spec 經審查之後，問題以 AskUserQuestion 交使用者裁示；定案之前不寫 plan、不改程式。
- 依據：原始設計第 9 節（宇宙辨認與探險紀錄）、第 16 節 G2、第 17.2 節（紀錄、多人與資料安全的驗收）。

### Linux 收尾工作樹退役紀錄（前一個任務在 2026-12-16 23:4x 執行）
- 依 Linux 收尾 note「收尾裁示」第 2 題：
  - 23:42 main 以 `--ff-only` 從 `d495343` 前進到 `cf0931f`，push 之後讀回，主 checkout 的 porcelain 是空的；
  - 之後退役 `.worktrees/linux-followup`。
- 刪除前核對過：沒有未 commit 的變更，HEAD 等於 origin（`cf0931f`）；沒有 reparse point，883 檔、36.5 MB；沒有 `run/`；Java 0；兩個 shell 的 cwd 都已移出。
- `git worktree remove` 一次成功（exit 0），之後 `git worktree prune`。`git worktree list` 剩主 checkout 與 W10 producer。
- 分支 `codex/linux-followup`（`cf0931f`）與 `codex/linux-server`（`d495343`）在本機與 origin 保留。

### main `cf0931f` 的 CI 讀回：兩個重型 job 失敗
- run 49836168743（main push，`cf0931f`）：13 個 job 中 `m6-native` 與 `m7-home-native (corridor, Family, corridor,explore)` 是 failure，其餘 success。Ubuntu `build`、`m7-validation` 兩個平台都是 success。
- `cf0931f` 相對 `d495343` 只改文件，程式完全相同；`d495343` 的 main push（run 49803813791）13 個 job 全 success。
- `m6-native`：
  - `m6-universe-probe.ps1:489` 丟出「owned phase 逾時（total：超過 3 分鐘）」。
  - artifact 的 `timeout.json` 寫明是第一條鏈 `native-seed-diagnostic` 的第一個 phase `baseline`：計時 180 秒到時強制結束。其中 Java 在計時開始約 110 秒後才啟動，到被結束時伺服器還停在 mixin 初始化（最後一行 log 是 MixinExtras 初始化）。
  - 推論：那台 runner 的 Gradle 啟動與編譯特別慢，而 phase 計時把 Gradle 的時間也算進去。
- `m7-home-native` corridor：
  - 「確認 Windows M7 原生分片收據」以 exit code -1073741502（`0xC0000142`，程序初始化失敗）結束；
  - 之後的上傳證據與三個 `Post Run` 清理步驟也都失敗。
  - 推論：runner 在那段時間無法建立程序，是環境問題。
- 依 AGENTS「偶發失敗」：紅燈就是失敗，不重跑把它變成綠燈。要不要動 m6 phase 的計時（例如從 Java 啟動才開始算）屬於「放寬測試時限」，要問使用者。

### 裁示（2026-12-17 09:1x，AskUserQuestion，題目與選項由 controller 撰寫）
- 題目：「main 推上 `cf0931f` 之後的 CI 有兩個重型 job 紅了（程式和前一版全綠的 `d495343` 完全相同）：m6 的第一個階段 3 分鐘計時把 Gradle 啟動也算進去、runner 太慢而逾時；另一個 job 是 runner 無法建立程序。要怎麼處理？」
  - 選：「記錄為環境偶發，先不改（建議）」——「已寫進 G2 note 的 Step0；不重跑、不改時限。同樣的逾時再發生就開任務處理。發行前本來就會再跑一次重型 CI。」
  - 未選：「改成從 Java 啟動才開始計時」。
- 同一次提問的另外 3 題（LICENSE 用 MIT、用目前 main 先發第一版、發在 GitHub Releases）屬於發行任務，原文記在發行 note。

## 設計裁示（2026-12-17 09:2x～09:4x，brainstorming，AskUserQuestion 一次一題，題目與選項由 controller 撰寫）

1. 題目：「G2 探險紀錄要讓玩家從哪裡看、怎麼替宇宙取名字與寫備註？（目前 mod 完全沒有指令、書或自製畫面；原始設計建議「先用簡單列表或文字頁完成」）」
   - 選：「指令（建議）」——「例如 `/quantumchamber journal` 在聊天欄列出到過的宇宙；另有子指令取名、寫備註。不用改 client，專用伺服器也能用，工作量最小。」
   - 未選：「探險日誌書（物品）」、「自製畫面」。
2. 題目：「多人伺服器上，探險紀錄與宇宙的名字要怎麼分？」
   - 選：「每人各自一份，短代號全服一致（建議）」——「每位玩家只看得到自己到過哪些宇宙、自己取的名字與備註；伺服器給每個宇宙一個全服相同的短代號（例如 U-7），隊友之間可以用它溝通。」
   - 未選：「全服共用一份」、「個人備註＋全服名字」。
3. 題目：「哪些事件要寫進探險紀錄？（穩定可靠的時點是「玩家穿過量子臜、已跨越確認寫入」之後；回家的目的地是原本世界，不是平行宇宙）」（題目裡的「量子臜」是錯字，原意是「量子膜」，照原文保留。）
   - 選：「穿膜到達宇宙＋回家都記（建議）」——「從原艙或投影艙穿膜到達一個宇宙，記一筆到訪（更新初次／最近抵達與次數）；穿膜回到原本世界也記一筆「回家」。死亡重生、指令傳送不算。」
   - 未選：「只記到達宇宙」。
4. 題目：「原始設計第 9.5 節建議的成就（第一次抵達平行宇宙、第一次平安回家、重訪同一個宇宙、分開的隊友重新會合），要這次和探險紀錄一起做嗎？（只是進度提示，不發物品獎勵）」
   - 選：「這次做前三個（建議）」——「第一次抵達、第一次回家、重訪同一個宇宙，都能直接由探險紀錄判斷；「隊友會合」需要另外定義什麼叫會合，留到之後。」
   - 未選：「四個都做」、「這次不做」。
5. 題目：「探險紀錄要存在哪裡？（兩種都算新增存檔資料，屬於要你同意的範圍）」
   - 選：「存在玩家存檔裡（建議）」——「跟玩家的位置、物品存在同一份檔案。穿膜之後本來就會強制存一次玩家檔，所以「人到了」與「紀錄寫了」一起落盤，當機也不會兩邊對不上。每人一份是天然的。缺點：用舊版 mod 開檔會無聲丟掉紀錄（不會壞檔）。」
   - 未選：「世界裡另存一份檔案」。

之後 controller 在對話裡分段列出設計（元件、資料、記錄規則、指令、成就、測試、已知限制），使用者回覆：「可以，寫成 spec」。

## spec 審查與確認（2026-12-17 09:2x～09:4x）

- spec v0.1（`3f2c7a8`）經一席審查，C0／I4／M12，全數處理成 v0.2（`a0ea41e`）。
- v0.2 經同一席窄範圍複審，C0／I2／M2，全數處理成 v0.3（`606eceb`）。兩個 Important 是：1.21 沒有 `getOutput()`，改用 accessor mixin；「落盤」測試改成直接讀 `.dat`。
- 之後以 AskUserQuestion 問 spec 第 11 節 4 題，題目與選項由 controller 撰寫，4 題都選建議項：
  1. 題目：「探險紀錄的字句與指令：照草稿可以嗎？（指令 `/quantumchamber journal`；名字最多 24 字、備註 100 字、最多記 4096 個宇宙；成就名稱「另一個世界」「平安回家」「似曾相識」，分頁叫「量子探險」）」
     - 選：「照草稿，不加別名（建議）」，附列表樣張；
     - 未選：「照草稿，另加 /qc 短別名」。
  2. 題目：「紀錄裡的「第 N 天」要怎麼算？（排序一律用不會倒退的遊戲時間，不受這題影響）」
     - 選：「跟遊戲內的天數一致（建議）」——「用主世界的一天時間算，和睡覺跳過夜晚、F3 看到的天數一致；但管理員用 /time set 會讓它跳動，關掉日夜循環時不前進。」
     - 未選：「用不會倒退的遊戲時間」、「不顯示天數」。
  3. 題目：「達成三個探險成就時，要不要照原版在聊天欄公告給全服（例如「QC_A 達成了〔另一個世界〕」）？」
     - 選：「照原版公告（建議）」——「和原版成就一樣；只說達成了哪個成就，不洩漏是哪個宇宙。伺服器用 announceAdvancements 規則關掉就不公告。」
     - 未選：「不公告」。
  4. 題目：「玩家的探險紀錄損壞時（通常是存檔被外部工具改壞），要不要讓玩家自己清空重來？」
     - 選：「不提供，由管理員處理（建議）」——「損壞極少發生；紀錄停止更新但不影響旅行，管理員可以離線編輯。少一個會刪資料的指令。」
     - 未選：「提供 reset 指令」。
- spec 定為 v1.0。使用者這次只要求寫 spec；要不要寫 plan、開始 J1，另外問。

## plan（2026-12-17）

- 使用者打字：「可以，發行完接著寫 plan 開始 J1」（回應 controller「G2 要不要接著寫 plan、開始 J1？如果要，我會在發行處理完之後開始」）。
- plan `docs/superpowers/plans/2026-12-17-g2-exploration-log.md`：v0.1 經一席審查（C0／I5／M9），全數處理，定為 v1.0。處理對照在 plan 文末。
- 寫 plan 時重核的讀碼勘誤有 5 點，都不改規則，記在 plan 的「讀碼勘誤」節。其中第 5 點是玩家看得到的字：原版成就分頁的標題就是根成就的標題，spec 的「量子探險」分頁名稱和 D-5 不能同時成立。J3 開工前要問使用者。
- J1 等發行第一版併進 main 之後才開工。開工時先把 main merge 進本分支（plan Step 0）。

## J1 Step0（2026-12-17 10:4x）

- **跟上 main**：`git merge --no-ff origin/main`（main `4b39b4b`），把發行第一版帶進本分支：MIT `LICENSE`、`mod_version=1.0.0`、CHANGELOG，以及 Ubuntu 必要檢查（`0e36822`）。衝突只在 AGENTS 的工作樹清單與入口段，已手動合併兩邊。從這個 merge 起，本分支的 Ubuntu `build` 與 `m7-validation` Ubuntu 也擋合併。
- **發行工作樹退役**（使用者 2026-12-17 終稿裁示第 4 題同意，原文在發行 note）：
  - 退役前核對：工作樹沒有未 commit 的改動，也沒有沒 push 的 commit；只剩 ignored 的 `.gradle`、`build`、`run/testworlds`（GameTest 產生）、`.superpowers`。找不到 junction 或 symlink，也沒有 Java 程序在用。
  - `git worktree remove` 因 Filename too long 失敗，但已經從清單移除。改用 `Remove-Item -LiteralPath`（寫死的完整路徑）刪除目錄，再 `git worktree prune`。
  - 結果：目錄不存在；`git worktree list` 只剩主 checkout、G2 與 W10 producer。分支 `codex/release-1` 在本機與 origin 都保留（`4b39b4b`）。
- **main 與 tag 的 CI 讀回**：run 49961662065（main `0e36822`）與 49961666973（tag `v1.0.0`），以及整合紀錄 `4b39b4b` 的 main run，開工時都還在跑。結果記在 J1 結案。

## J1 結案（2026-12-17）

- 改動（`2781c98`）：
  - 新增：`exploration/ExplorationJournal`、`ExplorationJournalAccess`、`ExplorationRecorder`，以及 `mixin/ServerPlayerExplorationJournalMixin`；
  - `PassageService`、`HomePassage` 各在 `COMMITTED` 分支、`saveCrossedPlayerData` 之前加一行呼叫；
  - 測試：JUnit 13 案；default 2 案；M5 到期案的落盤斷言與損壞隔離新案（`m5_universe_passage_journal_corrupt`）；寫入沒確認不記的四案（M5 兩案、HomeDoor 894、ExploreDoor 710）；ExploreTrip 的 `LastFrom`。
- Tier 1（本機，實作子代理跑）：
  - `gradlew test` 1559 案 0 失敗；JAR 檢查 `M6_ARTIFACT PASS`；
  - default 211/211、M5 111/111，gate 與 oracle 都 PASS；
  - M7 段 HomeDoor 23、ExploreDoor 15、ExploreTrip 14，都 `M7_VERIFIED PASS`；
  - W10 在 commit 之後由 controller 跑：exit 0，`PASS w10-restart`。
- 定向負控（拋棄式，已還原、SHA256 對過）：
  - 負控 1 同時拿掉 `passageCrossed` 外層與 `read()` 兩處的 catch，損壞隔離案紅；
  - 負控 2 把呼叫移到存檔之後，到期案的 `.dat` 斷言紅（`journalSavedTogetherWithThePosition=false`）。
- 一席審查：C0／I1／M3。I-1 指出只拿掉外層 catch 的負控不會紅；負控 1 本來就拿掉了兩處，不用改程式。
- controller 的決定：
  - `normalizeText` 先拒控制字元與 §，再去頭尾空白，所以尾端的 `\n` 會被拒、不會被去掉；
  - `LastFrom` 必須是 UUID 的標準小寫字串；
  - `Arrivals`／`Returns` 到 int 上限就停住。
  
  玩家都碰不到這些差別。
- plan 行號更正：`PassageService` 照 participants 跑的迴圈在 `:294`，COMMITTED 在 `:355-359`；`gates.ps1` 的 M5 oracle 是 `:418-460`；`HomeSessionRecord` 的 SOURCE 不開通道在 `:244-245`、`EntryEndpoint` 的 requireNonNull 在 `:39`。
- 已知遺留：W10 不進 CI；main／tag 的 CI 讀回還在等。

## 下一個任務的裁示：投影艙複製紅石電路（2026-12-17 11:5x，不屬於 G2）

- 起因：使用者在主 checkout 的開發 client（1.0.0）用測試包蓋高階艙，到新宇宙之後回不了家，看到「艙門已切換；目前未供電。」。
- controller 代操作查證：
  - 投影艙控制器 `INVALID`、`WasPowered: 0b`；
  - 在控制器正前方（門前通道）`/setblock` 一塊紅石塊之後，變成 `IDLE`、`WasPowered: 1b`。
  - 截圖在 repo 外的 `QC-acceptance-evidence\2026-12-17-advanced-power`。
- 使用者打字：「這樣玩法正確嗎，無論進入多少宇宙投影艙都要保持通電，因為是靠主世界的艙維持狀態與對齊，如果主世界被關閉投影艙就都不能使用(我記得是最初玩法要求)，我要讓紅石電路也要出現與複製(新指示)」
- controller 的回答：現況符合 M7 範圍裁示（原文在 M7 note「範圍裁示（2026-11-13）」節）：
  - 第 2 題：在 B 的投影艙照常供電；
  - 第 4 題：使用者選非建議項「A、B 兩端都要供電」；
  - 第 5 題：選回家門時檢查 A 的電。
  
  （**更正，2026-12-17 13:2x**：原本寫「M8 一般門同樣檢查 A」是錯的。M8 第 9 題使用者選「不檢查，點 HOME 才查（建議）」，所以從投影艙出發不看 A 的電、停用或結構，只有點 HOME 門時檢查；A 被拆除時才完全不能出發（M8 第 7 題）。J4 文件審查 I-1 發現，見下方「A 沒電時的出發規則」節。）原始設計第 13.1、13.2 節是「紅石是運作許可」「投影出發前讀 A 根錨」。
- AskUserQuestion 4 題（題目與選項由 controller 撰寫），都選建議項：
  1. 題目：「投影艙（到達新宇宙時身後出現的那座）的供電要用哪個規則？目前是你在 M7 選的「A 原艙、B 投影艙兩端都要供電」：A 關掉就不能回家或再出發，B 也要自己接紅石。」
     - 選：「兩端供電不變，複製電路（建議）」——「保留 M7 的規則，只多一件事：投影第一次出現時，把原艙的紅石電路連同拉桿的開關狀態一起複製過去。出發時 A 的拉桿是開的，所以到達時 B 已經有電；A 關掉照樣不能回家或再出發。改動最小。」
     - 未選：「投影艙改成跟著 A 的電」。
  2. 題目：「原艙周圍要複製哪些方塊到投影艙？（現況：高階艙的夾層與門前通道在投影艙裡是空的；7×7×7 艙只複製 7×7×7 本體）」
     - 選：「紅石元件＋支撐方塊（建議）」——「在艙外的範圍內（高階艙：夾層與門前通道；7×7×7：本體外面 2 格內）只複製紅石相關方塊（拉桿、按鈕、紅石粉、中繼器、比較器、紅石火把、紅石塊、紅石燈等）和它們底下或貼著的支撐方塊。泥土、草與箱子等容器不複製（避免複製物品），投影蓋掉的範圍只多這些格。」
     - 未選：「外圍範圍全部照搬」、「只複製供電用的方塊」。
  3. 題目：「原艙的紅石電路要在什麼時候複製到投影艙？」
     - 選：「只在投影第一次出現時（建議）」——「和投影艙本體一樣，第一次寫入時複製一次；之後玩家在 B 改的電路保留，重訪也不覆蓋。已經存在的投影（例如你測試世界裡那座）不會補上，要到新的宇宙才看得到。」
     - 未選：「每次到達都同步原艙目前的電路」。
  4. 題目：「這個新功能（投影艙複製紅石電路）和正在做的 G2 探險紀錄（J1 已完成、J2 指令正在實作）要怎麼排？」
     - 選：「G2 做完再開（建議）」——「先把 G2 做完、發 1.1.0；接著為電路複製寫 spec 與 plan，再實作。兩邊不會互相改到同一批檔案。」
     - 未選：「J2 做完就先做電路複製」、「另開工作樹並行」。
- controller 讀法：
  - 這是改玩家看得到的規則（M10 spec「投影的夾層與門前通道是空氣」、7×7×7 投影的覆寫範圍），G2 結案之後另開任務，走 spec 流程；
  - 測試包 README 已補「高階投影艙的電源只能放在控制器正前方」；
  - G2 的 J4 會在 README 補同一句（只改文件）。

## J3 開工前的裁示：成就分頁標題（2026-12-17 12:1x，AskUserQuestion，題目與選項由 controller 撰寫）

- 題目：「G2 的三個探險成就放在一個新的成就分頁。原版的分頁標題就是「根成就」的標題，所以 spec 想要的分頁名稱「量子探險」和「根就是『另一個世界』」不能同時成立。要怎麼做？」
- 選：「加一個同時達成的根「量子探險」（建議）」
  - 說明原文：「分頁標題是「量子探險」。它和「另一個世界」用同一個條件（第一次抵達平行宇宙），同時達成；根不跳通知、不在聊天欄公告，只當分頁標題。三個成就掛在它底下，公告照舊。字句都是 spec 第 4 節已定的。」
  - 預覽樹：量子探險（分頁、根：不通知、不公告）→ 另一個世界（第一次抵達，公告）→ 平安回家（公告）、似曾相識（公告）。
- 未選：「分頁標題就用「另一個世界」」、「根「量子探險」達不到、只當標題」。
- controller 讀法：
  - 這一題取代 spec D-5「分頁的根就是『另一個世界』」，J3 在 spec 文末加修訂。
  - 根的說明（advancement 的 description 必填）沿用 spec 第 4 節「另一個世界」的說明字句，不新增字句；用獨立的 key，字句相同。
  - 兩個子成就照預覽掛在「另一個世界」底下。

## main 與 tag `v1.0.0` 的 CI 讀回（J1 Step0 的待辦，2026-12-17 12:2x）

- run 49961662065（main `0e36822`）、49961666973（tag `v1.0.0`）、49961801559（main `4b39b4b`）：都是 attempt 1，各 13 個 job 全部 success，含 `m7-validation` 的 Ubuntu。
- Linux spec V4 的最後一項（改成必要檢查之後，重型 CI 的 `m7-validation` Ubuntu 綠）因此成立；發行 note 說要由下一個任務讀回的就是這一項。
- J1 的 push run 49968886205（`6588382`）兩平台都綠：Ubuntu default 211、M5 111、JUnit 1559，都 0 失敗。

## J2 結案（2026-12-17）

- 改動（`7498c79`）：
  - 新增 `exploration/UniverseShortCodes`、`ExplorationCommands`、`mixin/ServerCommandSourceAccessor`；
  - lang 23 個 key；JUnit 5 案（短代號 4、lang 1）；
  - default 7 案（每案獨立 batch）；M5 到期案加取名、備註、代號流程（catalog 增量不變）。
- Tier 1（實作子代理跑）：`gradlew test` 1564 案 0 失敗；JAR 檢查 PASS；default 218/218、M5 111/111，gate 與 oracle 都 PASS。
- 一席審查：C0／I0／M4。m1（排序案分不出排序欄位）、m2（catalog 有但紀錄沒有的 not_found 沒測）、m3（catalog 讀取失敗沒記 WARN）併進 J3 修；m4（消歧後的代號在極端情況仍撞）列進 J4 的已知限制。
- controller 的決定：
  - 失敗用 `sendError`：spec 3.5 字面寫 `sendFeedback`，但「不廣播」的意圖相同；
  - 編輯的檢查順序：本人 → 損壞 → 字元規則 → catalog → 代號；
  - 只有 Home、沒有宇宙時照常列出，不回 `empty`；
  - 新增 `ExplorationLangTest` 固定 spec 第 4 節的字句。
- 要向使用者報告、J4 寫進 README 的已知限制：gamerule `sendCommandFeedback` 關掉時，列表與成功訊息看不到，錯誤訊息照常。

## J3 結案（2026-12-17）

- 改動（`73455c4`）：
  - 新增 `exploration/ExplorationCriterion`（`quantumchamber:exploration`，事件 arrival／home／revisit）；recorder 在紀錄更新之後依 `Event.values()` 的順序觸發；
  - 四個 advancement（根「量子探險」→ 另一個世界 → 平安回家、似曾相識），依使用者裁示甲；lang 8 個 key；spec 文末加修訂；
  - J2 審查的 m1（排序案改用打散的排列）、m2（catalog 有但紀錄沒有的 not_found）、m3（catalog 讀取失敗記 WARN，依玩家去重）。
- Tier 1（實作子代理跑）：
  - `gradlew test` 1565 案 0 失敗；JAR 檢查 PASS；
  - default 第一輪 219 案紅 1 案：測試裡 `/advancement revoke` 用 UUID 指定玩家，被原版拒絕。改用名字之後重跑 219/219，舊 root 保留；
  - M5 111/111；HomeDoor 23/23。
- J2 push CI 49973852739（`b35b60b`）兩平台都綠：Ubuntu default 218、M5 111、JUnit 1564。
- 一席審查：C0／I0／M3，三條都是文件：
  - m1：plan 勘誤第 4 點更正。原版是 private，Fabric API 的 access widener 開成 public；
  - m2：spec 修訂的「分頁在根達成之前不出現」加上例外，並列進 README 已知限制第 14 點；
  - m3：README 已知限制第 9 點補「也不再發放探險成就」。
- 已知遺留：「不在聊天欄公告」與 toast 只驗 display 旗標，沒有攔封包；capped 觸發 ARRIVAL 沒有 GameTest，JUnit 有驗 events。

## J4 裁示：人工 smoke 與合併發行（2026-12-17 13:0x，AskUserQuestion，題目與選項由 controller 撰寫，2 題都選建議項）

1. 題目：「G2 探險紀錄的遊戲內人工 smoke（單人：穿膜到新宇宙 → 用 /quantumchamber journal 取名 → 回家 → 再去同一個宇宙，看紀錄與三個成就）要怎麼做？自動測試已經涵蓋這些流程；smoke 是在真的 client 裡看一遍畫面。」
   - 選：「Claude 代操作（建議）」——「我從 G2 工作樹開一個開發 client、新建測試世界，用鍵鼠自動輸入＋截圖走完一輪，結果記進 note。你現在開著的 client（main）我不動；代操作期間請不要碰滑鼠鍵盤。」
   - 未選：「我自己玩，幫我打包」、「不做人工 smoke」。
2. 題目：「G2 完成（重型 CI 全綠、人工 smoke 照上題）之後，要不要合併並發行？」
   - 選：「終稿給我看後發 1.1.0（建議）」——「條件都成立之後，我把版本號 1.1.0、CHANGELOG 與 Release 說明的終稿給你看；你同意了才合併 main（--ff-only）、打 tag v1.1.0、發 GitHub Release，再退役 G2 工作樹（分支保留）。」
   - 未選：「只合併 main，先不發行」、「先不合併」。

controller 讀法：第 2 題同意的是「看過終稿之後」的動作。合併、tag、Release 與工作樹退役，要等使用者看過終稿再做。

## 下一個任務的追加裁示：A 沒電時的出發規則（2026-12-17 13:2x）

- 起因：J4 文件審查 I-1 指出，controller 先前對使用者說的「M8 一般門也檢查 A」「A 關掉就不能回家或再出發」是錯的。實際是 M8 第 9 題「不檢查，點 HOME 才查」：`SuperpositionSessionManager:541-544`；README M8 段 :144、:162。上一輪第 1 題的選項說明也因此不準確。controller 已向使用者更正。
- AskUserQuestion（題目與選項由 controller 撰寫）：
  - 題目：「更正：目前（M8 第 9 題）主世界的原艙 A 關掉（沒電）時，投影艙只是「回家門」被鎖，仍然可以出發去下一個宇宙；A 被拆除時投影艙才完全不能出發。你說「如果主世界被關閉投影艙就都不能使用」——下一個任務（投影艙複製紅石電路）要不要一併改成這樣？」
  - 選：「改成 A 沒電時投影艙都不能出發（建議）」——「符合你這次的說法與原始設計 13.2（投影出發前讀取根錨）。從投影艙關門出發時先檢查 A：A 沒電或停用就不出發並提示「原艙沒有供電」。代價：每次出發要暫時載入 A 檢查（M7 時期約 0～10 秒，會獨立提示），多人服有人關掉 A 的拉桿時，所有在外的人都被困住。和電路複製一起在下一個任務做。」
  - 未選：「維持 M8 第 9 題」。
- controller 讀法：
  - 這一題取代 M8 第 9 題，但不在 G2 做，G2 維持現行行為；下一個任務的 spec 要寫出對 M8 spec 與 README 的影響；
  - 上一輪第 1 題「兩端供電不變，複製電路」的「複製電路」部分不受這次更正影響。

## CI 精簡裁示（2026-12-17 13:3x，下一個任務落實）

- 使用者問：「ci流程有必要這麼多嗎」。controller 讀回當天 21 輪 CI：
  - 約 10 輪是只改文件的 push，照樣跑完整 push CI，每輪約 35 分；
  - 3 輪是 main 與 tag push 之後自動重跑的重型 CI（`0e36822` 的 main 與 tag、`4b39b4b` 的 main），每輪約 80 分。main 只用快轉，和分支上手動跑過重型的 SHA 相同。
- AskUserQuestion（multiSelect，題目與選項由 controller 撰寫）：題目「今天 21 輪 CI 裡約一半是重複的。要改 build.yml 的哪些觸發條件？（不刪任何測試；合併前手動跑重型 CI 的規則不變）」
  - 選：「只改文件的 push 不跑 CI（建議）」——「push 只動到 docs/ 或 *.md（spec、plan、note、README、CHANGELOG、AGENTS）時不觸發。程式、測試、scripts、build.yml 有改就照跑。今天可省約 10 輪（每輪約 35 分）。」
  - 選：「重型 CI 只在合併前手動跑（建議）」——「main 與 tag 的 push 不再自動重跑 13 個重型 job，只跑一般的 Windows＋Ubuntu 檢查。理由：main 只用快轉，SHA 和分支上已驗過的重型 CI 一樣。今天可省 3 輪（每輪約 80 分）。」
  - 未選：「現在就改，用在這次 1.1.0」——選項說明「……沒選這項就留到下一個任務。」
- controller 讀法：
  - G2 與 1.1.0 不改 CI；1.1.0 合併之後，main 與 tag 照舊自動跑重型。
  - **更新（13:4x）**：使用者打字「還在等那就改CI」，所以改成在 G2 分支現在就落實，跟 1.1.0 一起進 main，下一個任務不用再做。
  - 下一個任務第一個 commit 落實：`build.yml` 的 push 觸發加 paths-ignore（`docs/**`、`**/*.md`）；重型 job 的條件去掉 main 與 tag，只留 workflow_dispatch。同時改 AGENTS「驗證分級」與測試分層 spec 文末修訂。
  - 這不是新增 CI 段，也不刪測試。
