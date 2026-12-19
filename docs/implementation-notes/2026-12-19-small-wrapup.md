# 小收尾 1.3.2（控制器等提示補英文、旅行資料字句、終界基岩、M10 遺留）

- spec：`docs/superpowers/specs/2026-12-19-small-wrapup-design.md`（小任務，spec 內含實作與驗證，不另寫 plan；controller 的決定，比照世界觀文字）。

## 整合紀錄（2026-12-19 13:1x，controller 執行）

### 整合裁示（13:1x，AskUserQuestion，題目與選項由 controller 撰寫，4 題都選建議項）
1. 題目：「小收尾 1.3.2 的一般 CI 與重型 CI 都通過了（都在 83b25fe3；重型 13 個 job 全部 success）。要合併 main、打 tag 嗎？」
   - 選：「合併並打 tag（建議）」——「main 以 --ff-only 從 5bd6a1cc 前進到分支最新的 8488ebf7（83b25fe3 之後只多一個文件 commit）；annotated tag v1.3.2 打在跑過 CI 的 83b25fe3。之後 main 與 tag 的 push 只跑一般檢查」
   - 未選：「只合併 main，不打 tag」、「先不整合」。
2. 題目：「要發 GitHub Release v1.3.2 嗎？要附的 JAR 我已從一般 CI（run 50440347664）下載檢查過：版本 1.3.2、沒有測試或 probe 類別（只有正式版本來就有的 ModPresenceProbe）、中英文語言檔都有新字句。」
   - 選：「發 Release，標成 Latest（建議）」——「附 quantumchamber-1.3.2.jar，說明取自 CHANGELOG 的 1.3.2 段；比照 1.3.1」
   - 未選：「不發 Release」。
3. 題目：「要在遊戲裡做人工 smoke 嗎？這次的改動：14 則提示改走語言檔（中文一字不變、補英文）、「旅行資料」兩句換新字句、終界裡的基岩不再轉成合金。三者都已有 JUnit 或 GameTest 在比對。」
   - 選：「不做（建議）」——「中文沒變、翻譯有沒有缺、終界的判定都有測試在檢查；英文字句你可以在 README 或 CHANGELOG 讀到」
   - 未選：「做，Claude 代操作」、「做，你自己玩」。
4. 題目：「整合紀錄併進 main 之後，要退役工作樹 .worktrees/small-wrapup 嗎？分支 codex/small-wrapup 會保留在本機與 origin。」
   - 選：「退役，分支保留（建議）」——「比照前幾次：刪除前先確認工作樹乾淨、HEAD 等於 origin、沒有 java 程序；退役結果記在下一個任務 note 的 Step0」
   - 未選：「先保留工作樹」。
- 這些授權只用這一次，不外推為其他 main 前進、tag、Release 或刪除的授權（controller 的讀法，比照前幾次）。

### 執行結果
- 13:14 主 checkout：`git fetch` 後 main 與 origin/main 都是 `5bd6a1cc`、工作樹乾淨；`merge --ff-only origin/codex/small-wrapup` 前進到 `8488ebf7`。
- annotated tag `v1.3.2`（物件 `c5f95436`）指向 `83b25fe3`。第一次下指令時 SHA 多打兩個字元，git 拒絕（`Failed to resolve`），沒有建出任何 tag；改用完整 SHA 重下。
- push：origin `main`＝`8488ebf7`，`refs/tags/v1.3.2^{}`＝`83b25fe3`（`ls-remote` 讀回）。
- 13:14 GitHub Release「QuantumChamber 1.3.2」：Latest、非 draft、非 prerelease；附件 `quantumchamber-1.3.2.jar` 1,799,804 bytes，GitHub 記的 SHA-256 與上方 CI 讀回的 `39955a47…f007e` 相同。
- main push CI run 50447703063（`8488ebf7`）與 tag push CI run 50447706133（`83b25fe3`）在跑；讀回由下一個任務的 Step0 記錄。
- 整合紀錄（本節）只改文件，之後 main 再以 `--ff-only` 前進到它；這個 push 不跑 CI。

## Step0（2026-12-19）

### 開工
- 11:0x 開工。工作樹 `.worktrees/small-wrapup`，分支 `codex/small-wrapup`，從 main `5bd6a1cc` 開出（開出前 `git fetch`，main 與 origin/main 相同）。

### 任務選擇
- 使用者原話：「列出下一部可作項目」。controller 讀核心玩法設計文件第 16 節、世界觀筆記與 README 各版的已知限制，回報 A～F 六類：A 小收尾、B 玩法打磨（G5）、C 世界觀剩下的項目、D 多人伺服器的權限、E 程式健康與維運、F 上架其他平台。設計文件的 G3、G4 已由 M7、M8 做完。
- 使用者原話：「開始A. 小收尾」。
- controller 開工前讀碼核過的事實：
  - 寫死在程式裡、玩家看得到的中文提示共 14 則：`ChamberControllerBlock` 6 則、`CandidateDoorInteraction` 2 則、`SuperpositionEntityPolicy` 1 則、`CorridorPageManager` 4 則、`SessionEntranceDoorService` 1 則。
  - 「旅行資料暫時無法讀取…」：兩個出發入口（`SuperpositionSessionManager` 約 :687 與 :1418）都把凍結候選 context 時的任何 `IOException`／`RuntimeException` 歸成同一個原因，程式分不出「正在重新載入」與「檔案壞了」。
  - spec 6.1「已拆除的紀錄也用它的等級」：正式程式拆艙時以 `removeOrigin` 整筆移除紀錄；建立紀錄（`ChamberRegistry` :53）一律 `destroyed=false`，其他三處只複製原值。`Destroyed=true` 只可能從存檔解碼出現。規則本身已由 JUnit `M10ProjectionTierTest` 以注入的 record 覆蓋。
  - 終界的基岩：`NaturalBedrockLayers` 只涵蓋各維度最底下 5 層與地獄頂；這個排除是 M10 controller 的讀法（M10 note「天然基岩層裁示」節），不是使用者裁示。

### 裁示（2026-12-19 11:0x，AskUserQuestion，題目與選項由 controller 撰寫，4 題都選建議項）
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

## 各片結案

**S1：14 則提示改走語言檔（`be4d9479`，2026-12-19 11:4x）**
- 改動：5 個 production 檔改用 `Text.translatable`，`ToggleResult` 第二欄改成 `messageKey`；兩個語言檔各加 14 個 key（zh 逐字不變）；新 JUnit `S1LangTest`（2 案）；`M4CandidateDoorGameTests`、`M7ExploreCorridorGameTests`、`M9StartRejectionSupport` 改比對 key。
- spec 2.3 沒列到的比對點：`M7HomeEntryGameTests.doorText` 原本以「不以 `message.quantumchamber.` 開頭」認門切換字句，改成以 `message.quantumchamber.controller.` 開頭（正向比對）。這個檔不是 M7 T4 檔，controller 接受。
- Tier 1（實作子代理）：JUnit 1657 通過、0 失敗；default GameTest 239 案、M4Normal 13 案，M7 段 ExploreSelect 22、PrepareWait 10、PrepareTimeout 8、Entry 15、ExploreEntry 19 案，都 0 失敗。ExploreEntry 第一次因 `doorText` 假失敗，失敗 root 保留，修正後換新 root 重跑。
- 審查：一席 Approved，C0／I0／M3。controller 拿掉只數測試自己常數的 `thereAreFourteenKeys`（說不出防的風險），重跑 `S1LangTest` 2 案通過；失敗訊息裡的 `READY_TEXT` 可讀性不改。
- 沒實跑的 M5、M6 與其他 M7 段，合併前由重型 CI 涵蓋。

**S2：旅行資料兩句、終界基岩（`dd3ae25d`，2026-12-19 11:5x）**
- 改動：兩個 key 的 zh、en 改成 spec 3.1 字句，`M9LangTest`、`ExplorationLangTest` 同步；`NaturalBedrockLayers.contains` 改成 `(y, bottomY, nether, end)`，終界一律回 true，`ShellTargets`、`ArmorConversion` 只改 Javadoc；`NaturalBedrockLayersTest` 的 `endBottomOnly` 換成 `endAnyHeight`。
- Tier 1（實作子代理；controller 讀回 XML 核過）：JUnit 1656 通過、0 失敗、12 略過（含 `endAnyHeight`）；default GameTest 239 案、0 失敗（`gate-small-s2-default-09acd521…`）。
- 審查：一席 Approved，C0／I0／M2（不改）。平行宇宙不是 `World.END`，不受影響（審查席標為推論，判定只比對 registry key）。

**D：文件與版本號（controller，`83b25fe3`，2026-12-19 11:5x）**
- 改動：README（M8、M9 的旅行資料字句與已知限制、M10 終界基岩與「原地重建沿用舊投影艙大小」、G1 已知限制第 10 點）、CHANGELOG 1.3.2 段、`mod_version=1.3.2`、M9／M10／G2／G1 spec 文末修訂、AGENTS 接手入口與 M10 遺留結案。
- 審查：一席真實性審查 Approved with minor，C0／I0／M4。已修 M-1（AGENTS 世界觀工作樹那句過時）、M-2（README 創造模式基岩那點補「終界例外」，終界那點補「內壁與外裝甲都一樣」）。
- 不改：M-3 `ExplorationCommands` 的 WARN log 仍寫「回覆暫時無法讀取」，spec 第 1 節不動 log 字句，留到下次碰到時；M-4 本任務兩份新文件在工作樹是 LF，commit 內容由 autocrlf 正規化，沒有差別。

## CI 讀回（`83b25fe3`，2026-12-19 13:1x）
- push CI run 50440347664（11:55～12:21）：`windows-native`、`build` success；五個重型 job 照規則 skipped。
- 重型 CI run 50440358896（手動 dispatch，11:55～13:11）：13 個 job 全 success（`build`、`windows-native`、`m6-native`、`m7-validation` Windows 與 Ubuntu、`m7-home-native` 六個 family、aggregate、`cross-restart-native`）。都是 attempt 1。
- push CI 的 `quantumchamber-jars`：`quantumchamber-1.3.2.jar` SHA-256 `39955a47…f007e`，804 個 class；檔名比對 testmod／gametest／probe／fault 只有合法的 `compat/ModPresenceProbe` 與正式的 `status/ChamberStatusSnapshot$Fault`；`fabric.mod.json` 的 version 是 `1.3.2`；`en_us`、`zh_tw` 各有 14 個 S1 key 與 S2 的新字句。
