# 小收尾 1.3.2（控制器等提示補英文、旅行資料字句、終界基岩、M10 遺留）

- spec：`docs/superpowers/specs/2026-12-19-small-wrapup-design.md`（小任務，spec 內含實作與驗證，不另寫 plan；controller 的決定，比照世界觀文字）。

## Step0（2026-12-19）

### 開工
- 11:1x 開工。工作樹 `.worktrees/small-wrapup`，分支 `codex/small-wrapup`，從 main `5bd6a1cc` 開出（開出前 `git fetch`，main 與 origin/main 相同）。

### 任務選擇
- 使用者原話：「列出下一部可作項目」。controller 讀核心玩法設計文件第 16 節、世界觀筆記與 README 各版的已知限制，回報 A～F 六類：A 小收尾、B 玩法打磨（G5）、C 世界觀剩下的項目、D 多人伺服器的權限、E 程式健康與維運、F 上架其他平台。設計文件的 G3、G4 已由 M7、M8 做完。
- 使用者原話：「開始A. 小收尾」。
- controller 開工前讀碼核過的事實：
  - 寫死在程式裡、玩家看得到的中文提示共 14 則：`ChamberControllerBlock` 6 則、`CandidateDoorInteraction` 2 則、`SuperpositionEntityPolicy` 1 則、`CorridorPageManager` 4 則、`SessionEntranceDoorService` 1 則。
  - 「旅行資料暫時無法讀取…」：兩個出發入口（`SuperpositionSessionManager` 約 :687 與 :1418）都把凍結候選 context 時的任何 `IOException`／`RuntimeException` 歸成同一個原因，程式分不出「正在重新載入」與「檔案壞了」。
  - spec 6.1「已拆除的紀錄也用它的等級」：正式程式拆艙時以 `removeOrigin` 整筆移除紀錄；建立紀錄（`ChamberRegistry` :53）一律 `destroyed=false`，其他三處只複製原值。`Destroyed=true` 只可能從存檔解碼出現。規則本身已由 JUnit `M10ProjectionTierTest` 以注入的 record 覆蓋。
  - 終界的基岩：`NaturalBedrockLayers` 只涵蓋各維度最底下 5 層與地獄頂；這個排除是 M10 controller 的讀法（M10 note「天然基岩層裁示」節），不是使用者裁示。

### 裁示（2026-12-19 11:1x，AskUserQuestion，題目與選項由 controller 撰寫，4 題都選建議項）
1. 題目：「「旅行資料暫時無法讀取（例如正在重新載入設定），請稍後再試。」在候選資料檔損壞時也會出現，可是重開並不會好。程式分不出是「正在重新載入」還是「檔案壞了」，所以只能改字句，讓兩種情況都說得通。要怎麼改？」
   - 選：「兩處都改（建議）」——「出發被拒與 /quantumchamber journal 的同義句都改成「旅行資料無法讀取：剛重新載入設定就稍後再試，一直出現請找管理員。」英文同義。README 的已知限制刪掉這一條」
   - 未選：「只改出發被拒那句」、「不改」。
2. 題目：「終界的出口傳送門、折躍門、黑曜石柱頂的基岩，若剛好在艙的外殼位置，通電時會被轉成合金；斷電後生存玩家就能挖走它們（拆壞出口傳送門，還白拿合金）。M10 只保護了各維度最底 5 層與地獄頂。要補上終界嗎？」
   - 選：「補：終界的基岩一律不轉（建議）」——「改動約幾行，加 JUnit。代價：在終界用創造模式基岩蓋的艙，那些格維持基岩外觀（艙照樣成立、照樣能用）」
   - 未選：「不補，維持已知限制」。
3. 題目：「M10 遺留的「spec 6.1：原艙紀錄標成已拆除時，投影也照它的等級」沒有測試。讀碼發現：正式程式拆艙時是整筆移除紀錄，從來不會標成「已拆除」，只有讀存檔時才可能出現；規則本身已有 JUnit。要補 GameTest 嗎？」
   - 選：「不補，記錄原因後結案（建議）」——「說不出它防的真實風險；在 note 與 AGENTS 寫明「正式流程走不到、規則已有 JUnit」」
   - 未選：「補一個 GameTest」。
4. 題目：「這批小收尾完成後的版本號？（合併 main、打 tag、發 Release 照例在最後另外問你）」
   - 選：「1.3.2（建議）」——「只有文字、翻譯與一個小規則修正，沒有新功能」
   - 未選：「1.4.0」、「不發版」。

### 世界觀文字工作樹的退役紀錄（2026-12-18 22:4x，controller 執行）
- 依據：世界觀文字 note「整合裁示」節（使用者選「照終稿發布並退役（建議）」）。
- 刪前核過：
  - 工作樹乾淨，HEAD 等於 origin（`5bd6a1cc`）；
  - 0 個 junction；
  - smoke 世界 `Worldview-smoke` 的 `session.lock` 能獨占打開；
  - 共 6,053 檔。
- 原本有 1 個 java 程序，是實作子代理 20:31 留下的 Gradle daemon；`gradlew --stop` 之後是 0。
- `git worktree remove` 報 Filename too long。改用 PowerShell `Remove-Item -LiteralPath` 刪除寫死的路徑，再 `git worktree prune`。
- 讀回：
  - `git worktree list` 只剩主 checkout（`5bd6a1cc`）與 W10 producer（`a2d2b404`）；
  - 分支 `codex/worldview-text` 本機與 origin 都是 `5bd6a1cc`；
  - 主 checkout 乾淨。
- 書頁換行模擬 `bookwrap.py` 存到 repo 外 `QC-acceptance-evidence\tools\2026-12-18-worldview\`，用法寫在那裡的 README.txt。

### main 與 tag `v1.3.1` 的 CI 讀回
- 都是 attempt 1、結論 success（2026-12-18 22:37 讀回）：
  - run 50309862498（main push，`078a494f`，21:56～22:35）：`build`、`windows-native` success；
  - run 50309867853（tag `v1.3.1` push，`c961fa65`，21:56～22:24）：`build`、`windows-native` success。
- 五個重型 job 照 CI 精簡規則 skipped。整合紀錄 `5bd6a1cc` 只改文件，push 不跑 CI。
