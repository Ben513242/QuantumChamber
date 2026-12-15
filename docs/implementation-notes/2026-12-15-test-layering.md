# 測試分層整理：實作紀錄

設計見 `docs/superpowers/specs/2026-12-15-test-layering-design.md`。本檔記錄範圍裁示原文、Step0 與各片結案（每片 10 行以內）。

## 範圍裁示（2026-12-14～15）

使用者 2026-12-11 15:5x：「M9 收尾後排一個測試分層整理任務，才可以加快開發速度」；2026-12-14：「下一個工作是測試分層整理之後再評估 9×9×9 結構」。

以下四題由 controller 以 AskUserQuestion 撰題，使用者都選建議項。照錄題目、所選選項的說明與未選選項。

### 第 1 題：範圍
- 題目：「測試分層整理的範圍要多大？盤點結果：開發分支 CI 38 分（JUnit 全套跑兩次），main CI 65 分（M7 14 段各自啟動 Gradle），驗證腳本約 35% 在驗證工具本身（SelfTest 負控、收據核對、ci-rule-check），已知偶發 10 類，其中熔岩、PASSAGE_READY 400 tick、M9 等待提示 200 tick 三個可修。本機完整回歸（Tier 3）怎麼處理下一題另問。」
- 所選「修偶發＋拆證據鏈＋去重複（建議）」：「三個偶發改成『等條件成立』或移除對自然地形的依賴，修不了的移到不擋合併的 job；重跑額度規則退場。以 CI 綠紅與 Gradle／XML 結果為準：移除 SelfTest 負控、收據核對、ci-rule-check 與 build.yml 內嵌的驗證；去掉 JUnit 重跑。M7 段數與測試分布不動。估計開發分支 CI 少約 5 分，CI 與腳本的維護面明顯縮小。」
- 未選「只修偶發＋規則退場」：「只處理三個偶發（修掉或隔離）並讓重跑額度規則退場。驗證腳本、SelfTest、CI 結構都不動。改動最小，但開發分支 CI 時間與工具維護成本不變。」
- 未選「全面重整分層」：「建議項的全部，再加上重新分配層次：純判斷的 GameTest 下移到 JUnit、M7 14 段合併成少數幾次啟動（main CI 估計少約 10 分）、同一行為在四層重複涵蓋的收斂（例如回程關門）、testmod 與驗證 README 瘦身。效益最大，但改動面最廣、要動的測試檔最多。」

### 第 2 題：本機完整回歸
- 題目：「本機完整回歸（Tier 3，run-all.ps1，約 2.5 小時，每個 milestone 合併前跑一次）要怎麼處理？盤點：它跑的東西大多 CI 已經有，CI 沒涵蓋的只有三條跨重啟鏈——M3（9 phase）、M4 恢復（25 phase）、M5 塌縮（69 phase，其中 W10 是「m5 舊版存檔→現版」，綁死本機的 W10 producer 工作樹路徑）。本機專屬的環境偶發（AccessDenied、綁埠失敗、Windows Update 重開機、跨午夜 log 輪替）都出在這裡。」
- 所選「三條鏈移進 CI，Tier 3 退場（建議）」：「M3、M4 恢復、M5 塌縮（不含 W10）移進 CI 的重型 job，只在 main／tag／手動 dispatch 跑，和現有重型 job 平行、不延長 main CI 的關鍵路徑。這屬於「新增 CI 段」，這題就是在問你。W10 改成只在存檔格式或塌縮流程有改動時才在本機跑（存檔 schema 變更本來就要先問你）。每個 milestone 不再固定跑 2.5 小時。風險：三條鏈在較慢的 CI runner 上可能出現新的偶發，屆時照「修掉或隔離」處理。」
- 未選「Tier 3 保留但只跑三條鏈」：「不加 CI job。本機 Tier 3 縮成只跑 CI 沒涵蓋的 M3、M4 恢復、M5 塌縮（含 W10），估計 30～40 分，每個 milestone 合併前跑一次。本機環境偶發的暴露時間變短，但仍在。」
- 未選「Tier 3 照舊」：「每個 milestone 仍跑完整 run-all 約 2.5 小時，只拿掉第 1 題決定移除的自我驗證步驟（SelfTest 負控、ci-rule-check 等）。」

### 第 3 題：設計確認
- 題目：「測試分層整理的設計如上：三個偶發只改測試、不放寬時限；刪 SelfTest 負控、ci-rule-check 等自我驗證工具、build.yml 內嵌驗證、JUnit 重跑、run-all.ps1 與 m8-accept-check.ps1；保留「案數不少於預期＋失敗 0」、JAR 掃描、不帶 testmod 的啟動、原生鏈本身；M3／M4 恢復／M5 塌縮合成一個 CI 重型 job；四條重跑額度規則退場；分 S0～S4 五片，在新工作樹 codex/test-layering（從 main 4a4cbfc）做。要怎麼進行？」
- 所選「照這份設計開工（建議）」：「開工作樹與分支 codex/test-layering，設計文件跟 S0 一起 commit；之後依 S1～S4 做，每片 Tier 1＋push CI，S2、S3 另 dispatch 重型 CI。合併 main 與是否打 tag 結案時再問你。」
- 未選「先給我看設計文件再開工」：「先把設計寫成完整文件（放在 repo 外的暫存處）給你看，你確認後才開工作樹與分支。」

### 第 4 題：T4 檔 `m7-home-probe.ps1`
- 題目：「S2（拆證據鏈）要從 scripts/verification/m7-home-probe.ps1 移除內嵌的 SelfTest 負控（約 330 行），並改成只看 exit code＋「86 列都跑到、失敗 0」。這支腳本在 M7 plan 的 T4 檔清單裡（AGENTS 紅線：改 M7 T4 檔要先問）。T4 的其他檔（HomeClosure、M7HomeClosureGameTests、M7HomeClosurePhases、M7HomeProbe、M7HomeCloseWindowMixin）這次都不改。同意改這支腳本嗎？」
- 所選「同意只改 m7-home-probe.ps1（建議）」：「S2 只在這支腳本移除 SelfTest 與收據負控、保留原生鏈的執行與「列數齊全、失敗 0」的判定；T4 的 Java 檔與 mixin 不改，實作中發現必須改就停下來問。以 dispatch 重型 CI 的 m7-home-native 6 片＋aggregate 綠燈確認。」
- 未選「這支不改，保留原樣」：「m7-home-probe.ps1 的 SelfTest 照留（CI 每片與 aggregate 約 3～13 秒），S2 只處理其他腳本與 build.yml。」

controller 的讀法：四題只適用本任務。第 2 題同意的「新增 CI 段」只限 M3、M4 恢復、M5 塌縮那一個 job；第 1 題的「修不了的移到不擋合併的 job」同意的是建立隔離 job 的做法，真的要建時仍先報告。放寬測試時限仍要另問。

### 第 5～8 題：S4 之後一起問的四題（2026-12-15 12:3x）
使用者在無人職守期間說「做完 S3、S4 再一起問我」。controller 以 AskUserQuestion 一次問四題，使用者都選建議項。照錄如下。
- 第 5 題（late chain）。題目：「S3 重型 CI 的 cross-restart-native 紅燈了。M5 的 unreadablelate 只給 20 個 tick 等原艙的 chunk 載入。CI 伺服器補跑 tick 時，20 個 tick 只有約 330 毫秒，載入還沒完成就判失敗；產品行為沒錯。w8late、waitinglate 用的是同一種等法。這個偶發要怎麼處理？」
  - 所選「照提案改等法（建議）」：「三條 late chain 改成兩段：先等原艙載入（上限 200 tick，等不到就以具名斷言失敗），載入後再要求 20 tick 內觸發。抓錯能力不變：H7 修正前的錯是載入後也永遠不觸發，改了仍會在載入後第 20 tick 失敗。只改 testmod：本機先跑這三條，再 dispatch 一次重型 CI 確認全綠。因為拉長了等環境的時限，所以問你。」
  - 未選「隔離成不擋合併的 job」：「三條 late chain 的測試不改，從 cross-restart-native 移到另一個失敗不擋合併的 job。這等於新增一個 CI 段；偶發還在，只是不擋合併。」
- 第 6 題（Scale 段）。題目：「m7-validation 的 Scale 段（15 個 JUnit 規模測試，CI 上執行 4.5 分）和 windows-native 每次 push 都跑的全套 JUnit 重複。拿掉之後，這 15 個測試仍會在每次 push 跑，但不再受 Scale 段自己的 600 秒總時限與 90 秒 idle 約束，改由 windows-native 建置步驟的上限管（屬放寬時限）。要拿掉嗎？」
  - 所選「拿掉 Scale 段（建議）」：「m7-validation 是 main CI 的關鍵路徑（約 77 分），拿掉可少約 4.5 分。同時刪掉 build.yml 的 3 個 Scale step 與 m7-inventory.json 的 scale 清單。這 15 個測試仍在每次 push 的 windows-native 裡跑。」
  - 未選「照留」：「不改。測試重複跑一次，但保留 Scale 段獨立的 600 秒時限。」
- 第 7 題（`m7-home-probe.ps1` 的 log 鑑識）。題目：「m7-home-probe.ps1（T4 保護檔）在每個 phase 結束後，會複製並串接 server log（含跨午夜的輪替檔），再核對 BEGIN 恰一行、END 恰一行（crash phase 是 0 行）。phase 過不過，已經由 testmod 寫的 receipt 和退出碼判定，這段等於第二條證據鏈；M6 同類的檢查已在 S2b 拿掉。要拿掉這段嗎？」
  - 所選「拿掉（建議）」：「只刪 log 的複製、串接、BEGIN／END 核對，以及它對 gate-evidence.ps1 的依賴。receipt、退出碼和 86 列 172 phase 的彙總核對都不動。改完用一次重型 CI 驗證。」
  - 未選「照留」：「T4 檔維持 S2b 之後的樣子。」
- 第 8 題（合併 main）。題目：「測試分層整理要不要合併到 main？目前 main 是 4a4cbfc，分支 codex/test-layering 在 fe7564b。」
  - 所選「全綠後 ff 合併，不打 tag（建議）」：「第 1～3 題的改動做完後 dispatch 重型 CI。Windows 各 job 都綠，才用 --ff-only 把 main 前進到分支最新一筆，push 後讀回。這不是功能 milestone，不打 tag。合併後照 M9 的程序退役 test-layering 工作樹（分支保留），再開始評估 9×9×9。」
  - 未選「全綠後合併並打 tag」：「同上，另外在最新一筆建 annotated tag（名稱另議）。」
  - 未選「先不合併」：「分支留著。9×9×9 評估另外從 main 開。」
- controller 的讀法：選項裡的「第 1～3 題」指本次的第 5～7 題。四項都只用這一次。退役工作樹只限 `.worktrees/test-layering`；W10 producer 工作樹不動。9×9×9 評估開工前仍先和使用者確認範圍。

## Step0：M9 收尾的待記事項（2026-12-15）

M9 note「最新：M9 整合與工作樹退役」交代由下一個工作開工時記錄的事項：

- **main 前進到整合狀態文件的裁示**（2026-12-13 08:5x，AskUserQuestion）：題目「M9 整合完成：main＝cbfa710、tag m9＝cbfa710，工作樹已依你的選擇刪除（分支保留）。之後另有一筆整合狀態文件 4a4cbfc（spec 文末勘誤 E-5～E-10、整合紀錄、第十二～十八次裁示原文照錄），只在 feature 分支。main 要不要再前進到這一筆？」使用者選「CI 綠後快轉到 4a4cbfc（建議）」：「等 4a4cbfc 的 CI（49047842790，跑中）Windows 各 job 成功（或依單一 job 重跑規則通過），主 checkout 以 --ff-only 前進到 4a4cbfc 並 push main、讀回。tag m9 維持 cbfa710、不移動。這樣下一個 milestone 從 main 開出時，讀到的就是最新入口。」未選「main 維持 cbfa710」（下一個 milestone 開工時，在它的 Step0 把 4a4cbfc 帶進來）。
- **執行**：4a4cbfc 的 push CI 49047842790 attempt 1 Windows `windows-native` success（Ubuntu `build` failure 不採計）；2026-12-13 10:45 主 checkout 以 `--ff-only` 從 `cbfa710` 前進到 `4a4cbfc` 並 push，`ls-remote` main＝`4a4cbfc`，tag `m9` 仍 peeled `cbfa710`。
- **M9 工作樹退役結果**（2026-12-13 08:54）：45 個 junction（都指向工作樹內）先逐一解除；`git worktree remove --force` 解除登記後因 Filename too long 留下資料夾，改用 PowerShell `Remove-Item` 刪除（467,573 檔、95.36 GB、81 秒），讀回不存在。`git worktree list` 只剩主 checkout 與 W10 producer；分支 `codex/m9-chamber-polish` 在本機與 origin 保留（＝`4a4cbfc`）。M9 的 SDD（`progress.md` 等）隨工作樹刪除，原文以 M9 note 為準。
- **CI 讀回**：
  - tag `m9` 的 CI 49046111212（`cbfa710`）：attempt 1 completed/success。
  - main push CI 49046105241（`cbfa710`）：attempt 1 failure。Windows `m7-validation` 的 PrepareWait 段 `M7_RUNTIME_EXIT 1`，唯一失敗案是 M9 新案 `m7preparewaitgametests.m7_home_m9_general_wait_unstable_windows`：「M9_WAIT_PROMPT_WRONG（m7_home_m9_general_wait_unstable_windows）：艙內參與者 m2-832b1a77（段開始 tick 3245，原因成立 tick 3247，第一個要求的時點 200）：類別不符：Seen[tick=3446, key=message.quantumchamber.m9.prepare_wait.loading]；全部：[Seen[tick=3446, key=message.quantumchamber.m9.prepare_wait.loading], Seen[tick=3646, key=message.quantumchamber.m9.prepare_wait.unstable]]」，之後的驗證 step 與 Final 連帶失敗。controller 判斷：測試假設放開 entity storage 保留後 200 tick 內載入完成，CI 慢時仍回報 LOADING（遊戲行為正確）；同 SHA 的 tag CI 通過。當時沒有重跑、原判保留。本任務 S1 修這個測試。
  - main push CI 49058026246（`4a4cbfc`）：Windows 各 job（`windows-native`、`m7-validation`、`m6-native`、`m7-home-native` 6 片與 aggregate）success，Ubuntu `m7-validation` success，Ubuntu `build` failure 不採計。
- **開工**：2026-12-15 08:4x 從 main `4a4cbfc` 開出工作樹 `.worktrees/test-layering`、分支 `codex/test-layering`。基準 `gradlew test` 見 S0 結案。

## 各片結案

### S0（文件）
- 改動：新增本設計與本 note；AGENTS 的工作樹那一行、「目前接手入口」與手動跑重型 CI 的 `--ref` 改為本任務。
- 驗證：工作樹基準 `.\gradlew.bat test`（HEAD `4a4cbfc`）1,480 案、0 失敗、2 略過，2 分 21 秒。S0 commit `23f1d72`。文件一席審查：沒有擋 commit 的錯；6 點不精確（main-only 開服鏈與 JAR 掃描的實作位置、三條鏈「都跑到」的核對在 run-all 裡、行號、開發分支也跑 Ubuntu build、本節漏列一處、S2～S3 之間 run-all 的狀態）都已改進設計與本 note。
- 遺留：無。

### S1（三個偶發；只改 testmod）
- 熔岩：`M5UniverseProjectionGameTests` 對照組水流路徑的每個鄰格（路徑、dry 與活塞對照組的方塊以外）換成石頭。依據：CI 49008724014 的 `M5_WATER_GEOMETRY stage=timeout` 樣本，wet 在 y=−55（deepslate 層洞穴空氣換成熔岩的高度）變成圓石。
- PASSAGE_READY：新增 `M5GameTestSupport.generatePreload`（預載範圍同步產生並以 test ticket 留住）與 `M5UniverseSupport.passageToUniverse`，只用在緊接著等 400 tick PASSAGE_READY 的 13 處（Passage 12、Projection 的 `m9_column_passage_and_projection` 1）；400 上限不變。
- M9 unstable：M7 `m7_home_m9_general_wait_unstable_windows` 與 M5 `m5_universe_m9_wait_unstable` 改成預載範圍的實體實際讀完（`M5GameTestSupport.entityStorageLoaded`，由 Projection 的 private 移來共用）才放開保留；判定與 tickLimit 不變。M5 那一案還沒在 CI 失敗過，寫法相同所以一併改（controller 決定）。
- 驗證（Tier 1）：`gradlew test` 1,480 案、0 失敗、2 略過；M5 run 104／104（6.1 分；本機預載等待 92 次，中位數 0、最大 63 tick）；M7 PrepareWait 段 `M7_VERIFIED PASS`（10 案，3 分）。push CI 見下一筆紀錄。
- 一席審查：三個修法正確、沒有改到遊戲行為或讓判定失去檢出力。修正 1 點：M5 那一案新增的等待上限 600 使有界等待的最壞總和（約 2431）超過 tickLimit 2400（違反驗證 README 的 M5 規則），改為 500（約 2331），只重新編譯。
- 遺留：本機重現不了 CI 的慢，偶發是否消除以之後的 CI 為準。M7 那一案的最壞總和在修改前就約 3002、修改後約 3602，超過 tickLimit 3000（不放寬，紅線）；實際路徑遠低於最壞值，但實體讀回若在 CI 上超過 600 tick，會以「預載範圍的實體一直沒有從磁碟讀回」失敗，觀察之後的重型 CI。

### S2a（開發分支路徑：`windows-native` 與 Ubuntu `build`）
- 改動：`build.yml` 1,456 → 約 790 行（拿掉 Windows 386 行、Ubuntu 250 行的內嵌驗證、日誌空目錄守門與 Main-only 收據重核）；`m6-ci-gametest.ps1` 464 → 128 行（拿掉 SelfTest、收據、HEAD 與 log 鑑識、第二次 JUnit）；新增 `ci-results-check.ps1`（各 run 通過數不少於下限、0 失敗、同一案例不跨 run；JUnit 看通過數 1,478，防 Windows 原生 checkpoint 測試被平台條件略過卻綠燈）；刪 11 支只驗證工具本身或沒有呼叫端的腳本（2,045 行）。
- 保留：release／sources JAR 不含測試碼（`-VerifyOnly -Artifacts`）、Main-only 開服（`m6-ci-main-only.ps1 -Ci`，自己核收據）、legacy／M6 精確集合、`verifySourceRemap`、新鮮世界與輸出路徑守門。default 與 M5 由精確集合改為下限（刪測試時同步調低）。
- 驗證：子代理本機照 CI 方式跑 `m6-ci-gametest.ps1` exit 0（legacy 1、M6 35，沒有跑 `:test`），`-VerifyOnly -Artifacts` exit 0，`ci-results-check.ps1` 正例過、6 個改壞負例都 exit 1，YAML 與 PowerShell parse 通過；controller 親核新腳本與 `windows-native`。push CI 見下一筆紀錄。估計 `windows-native` 38 → 約 32 分（M6 step 約 8.5 → 2.5 分）。
- 遺留：`run-all.ps1` 已不能跑（S3 刪）；驗證 README 仍提到已刪的工具（S4）；`Assert-M6OutputFresh`、`Assert-M6Runtime` 只剩 `m7-ci-gametest.ps1` 以 AST 取用（S2b）。

### CI 讀回（S1、S2a）
- `e3ef99f`（S1）push CI 49435964608：Windows `windows-native` success（43.4 分，runner 偏慢）；Ubuntu `build` failure 不採計；重型 job 依條件略過。
- `18e635b`（S1 審查修正＋S2a）push CI 49438902563：Windows `windows-native` success（32.6 分）；`ci-results-check.ps1` 在 CI 上 default 199／199、normal 13／13、legacy 1／1、M5 104／104、M6 35／35、JUnit 1,480 案（通過 1,478、略過 2）；JAR 掃描兩個 JAR PASS、Main-only `M6_MAIN_RUN PASS`。Ubuntu `build` failure 不採計。

### S2b（四個重型 job：`m7-validation`、`m6-native`、`m7-home-native`、aggregate）
- 改動：`m7-ci-gametest.ps1` 492 → 128 行、`m6-universe-probe.ps1` 812 → 492、`m7-home-probe.ps1`（T4 檔，使用者 2026-12-15 同意）1,371 → 1,028（執行路徑不動）、`m4-recovery-probe.ps1` 262 → 189、`m7-inventory.json` schema 5 → 6（拿掉 JUnit 清單；段名與各段精確集合保留）、`build.yml` 798 → 741；拿掉各 SelfTest（M7 段每段約 41、M6 482、M7 原生 826／926、M4 6 例）、hash 與收據重驗、日誌鑑識、M7 Main 段的 183 個 JUnit 重跑與重複的 JAR 掃描、M7 原生分片的 runner 環境 step。
- 保留：M7 每段 XML 恰為本段集合、0 失敗、段之間互斥；最後一步核 14 段加 Scale 都有 PASS（原本沒核 Scale）；全新世界與輸出根；M6 原生 9 鏈 27 phase 都 PASS；M7 原生每片的列都 PASS、彙總恰 86 列 172 phase；M4 的 25 phase 與 readback-fault 判定。
- 驗證：子代理本機照 CI 方式跑 M7 SealRelease（13 案）、Main（36 案，只跑 `runGameTestM7`）、Scale（15 案）的執行與確認都 exit 0；以 main CI 49058026246 的真 summary 跑瘦身後的 M6（9 鏈 27 phase）與 M7 原生（10 份、86 列 172 phase）核對都 PASS；各種改壞的複本都 exit 1；PowerShell parse、AST 取用的函式名稱、YAML 都通過，`timeout-minutes` 沒有變。重型 CI 見下一筆紀錄。估計 `m7-validation` 64.6 → 約 60 分、`m6-native` 21.3 → 約 14 分。
- controller 決定：Scale 段實際上和 `windows-native` 的 JUnit 重複，但拿掉等於改由較寬的上限管這組測試（放寬時限，紅線），照留；M7 Main 段的 JAR 角色檢查（恰一個 sources JAR 等）拿掉，`verifySourceRemap` 與 `-Artifacts` 已涵蓋；`m7-home-probe.ps1` 執行路徑裡的 phase log 鑑識照留（使用者同意的範圍是 SelfTest 與收據負控）。
- 遺留：每個 M7 段都帶 `--rerun-tasks` 重新編譯，可再省幾分鐘（超出本次範圍）；`src/test` 兩處註解提到已不存在的 m7-ci-gametest 宣告限制（無害）。

### CI 讀回（S2b）
- `1a8013d`（S2b）手動重型 CI 49444347211：Windows 全部 job success（`windows-native`、`m7-validation`、`m6-native`、`m7-home-native` 6 片與 aggregate）；S1 改的 M7 PrepareWait 段在 CI 上第一次通過（324 秒）。Ubuntu `m7-validation` success、Ubuntu `build` failure 不採計。
- 時間：`m7-validation` Windows 76.7 分（參考 49058026246 是 64.6 分）。15 個確認 step 由 3.8 分降到 0.2 分；但 14 個 GameTest 段合計 70.9 分（參考 54.9 分），每段約 1.2～1.5 倍。判定是 runner 變慢：同一天程式沒有改的 `windows-native` 建置＋default GameTest 也是 16～18.6 分（參考 12.9 分；12-13 同一份程式的另一次是 17.0 分），連 S2 之前的 S1 push CI 也一樣慢；兩次重型 CI 的 runner 映像版本與參考相同（`windows-2025-vs2026` 20261207.335.1），區域不同（westus3 對 westus2／centralus）。S2b 對 M7 段的呼叫方式（`runGameTestM7`、同樣的參數與 `--rerun-tasks`）與之前相同。

### S3（三條跨重啟鏈進 CI；Tier 3 退場）
- 改動：`build.yml` 新增 Windows 重型 job `cross-restart-native`（觸發條件同其他重型 job）：先編譯（避免冷 runner 把 Loom 設定與編譯算進 M3 第一個 phase 的 300 秒）→ M3（`gates.ps1 -Mode M3`）→ M4 恢復（`m4-recovery-probe.ps1`）→ M5 塌縮（`m5-collapse-probe.ps1 -Only` 明列 W10 以外 33 條 chain 加 M9 `takeover`）→ `cross-restart-check.ps1`；失敗或取消時上傳證據。三條鏈互不連坐。上限依本機實跑約 3 倍（各 step 10／25／60 分、編譯 20 分、job 135 分，低於 `m7-validation` 的 150 分）。刪除 `run-all.ps1`、`m8-accept-check.ps1`（沒有執行期依賴）。
- `cross-restart-check.ps1`（79 行）只核都跑到：M3 九份 receipt PASS；M4 25 phase 正常停止；M5 依序恰為 67 列（run-all 的 `$expectedCollapse` 去掉 W10 兩列）、M9 接管 2 列，另核 probe 的 phase 表去掉 W10 後等於這份清單（probe 新增 chain 而 `-Only` 沒跟上時紅燈；Tier 3 退場後 CI 是唯一跑這些鏈的地方）。
- 驗證：子代理本機照 job 的 `run:` 原文逐步實跑，M3 171 秒（9 receipt）、M4 425 秒（25 phase）、M5＋M9 1,189 秒（67＋2 phase）、核對 `CROSS_RESTART PASS M3,M4,M5`，都 exit 0，沒有環境錯誤；改壞的複本（M5 少 w12、M3 少一份 receipt、M4 一個 phase 失敗、phase 表多一條）都 exit 1。重型 CI 見下一筆紀錄。
- 遺留：本機三條鏈約 30 分，CI runner 慢時加上 setup 可能 60～70 分，可能超過 `m7-validation` 而拉長 main CI；以重型 CI 實測判斷，若拉長，拆成兩個平行 job 要先問使用者（第 3 題選了合成一個 job）。還提到 run-all 的文件與 testmod 註解留給 S4。

### CI 讀回（S3）
- `f6fc06a`（S3）手動重型 CI 49449811898：Windows `windows-native`（32.8 分）、`m7-validation`（77.1 分）、`m6-native`、`m7-home-native` 6 片與 aggregate 都 success；Ubuntu `m7-validation` success、Ubuntu `build` failure 不採計。
- **`cross-restart-native` failure**（42.7 分）：編譯 39 秒、M3 5.1 分（9 receipt PASS）、M4 12.9 分（25 phase PASS）；M5 跑 23.8 分，67 列的前 46 列 PASS，第 47 列 `unreadablelate-restart` 失敗（`retriedWithoutReentry`：JOIN 之後 20 個 tick，SEALED(AUTHORITY_UNREADABLE) 的重試 INFO=0）。其餘 20 列、M9 接管 2 列與 `cross-restart-check.ps1` 都沒有跑。證據在該 run 的 artifact `cross-restart-native-failure`。
- root cause：receipt 沒有 `chamberLoadedAtPhaseTick`，20 個 tick 內原艙附近一直沒有載入；這 20 個 tick 只用了約 330 毫秒（JOIN 那個 tick 慢，伺服器之後連續補跑 tick）。同一次 CI 的 `w8late`（同一種等法）在 JOIN 後 1 個 tick 就載入；本機的 `unreadablelate` 是 2 個 tick（約 230 毫秒）。H7 三條 late chain（`w8late`、`unreadablelate`、`waitinglate`）用 tick 數（`LATE_TRIGGER_TICKS` 20）等一件靠牆鐘時間完成的非同步 chunk 讀取，runner 慢時會偶發失敗。產品行為（載入之後才觸發、觸發不被提前消耗）沒有錯。
- 修法提案（待裁示，屬放寬測試時限所以沒有自行修改）：`Await.AFTER_THE_LOAD` 與 `waitinglate` 的 `prepared` 改為先等原艙附近載入（上限 200 tick，沒有載入以具名斷言失敗），載入之後再要求 20 tick 內觸發。檢出力不變：H7 修正之前的錯是載入之後也永遠不觸發，改了之後仍會在載入後第 20 個 tick 失敗。
- 時間：M5 每 phase 平均約 31 秒，外推 69 phase 約 36 分、整個 job 約 55 分，短於同一次的 `m7-validation`（77.1 分），不會拉長 main CI，不需要拆成兩個 job。

### S4（AGENTS 與驗證 README 收尾）
- 改動：AGENTS「驗證分級」改寫成新分層（Tier 1、Tier 2、milestone 合併前 dispatch 重型 CI、W10 本機、偶發規則）；常用指令改成 `ci-results-check.ps1 -Only`、跨重啟鏈的順序與 W10；「目前接手入口」改為本任務的收尾狀態。驗證 README 1,605 → 1,464 行：最上方新增「目前的分層與入口」，刪掉已刪工具的段落，其餘提到它們的段落標為歷史。README 的「設計與執行紀錄」加上本任務的設計與 note。testmod 3 處、`src/test` 2 處的註解改掉指向 run-all 或已不存在的限制的文字。
- 驗證：`compileTestJava compileTestmodJava` 通過（只改註解）。已刪工具的名稱在文件裡仍有出現，但都在標為歷史的段落。
- 遺留：S3 的 CI 紅燈見上一節。

### S5（S3 重型 CI 的後續；使用者第 5～7 題）
- late chain：`M5CollapseRestartChains` 新增 `afterTheLoad`。它先等原艙附近載入（最多 `LATE_LOAD_WAIT_TICKS` 200 tick），`LATE_TRIGGER_TICKS` 20 改由載入的 tick 起算。`Await.AFTER_THE_LOAD`（`w8late`、`unreadablelate`）與 `waitinglate` 的 `prepared` 都改用它。一直沒有載入時，以 `chamberLoadedAfterTheJoin`／`chamberLoadedAfterTheStart` 失敗；原艙在第 1 個 tick 就已載入時，判定與原本相同。
- Scale 段：`m7-ci-gametest.ps1` 只剩 GameTest 段（inventory 升為 schema 7，拿掉 `scale`）；`gates.ps1` 拿掉 `M7ScaleTest`、`M7ScaleRuntime` 與 `-M7Tests`；`build.yml` 拿掉兩個 Scale step、最後核對裡的 Scale 與它的 artifact。
- `m7-home-probe.ps1`（T4 檔）：拿掉 phase 當次日誌的複製、串接與 BEGIN／END 核對，以及對 `gate-evidence.ps1` 的依賴；`Copy-OwnedLogs` 的診斷複本與缺檔判定照留。
- 文件：AGENTS 的工作樹那一行與「目前接手入口」改寫成合併前的狀態；驗證 README 標出 S5 的改動與成為歷史的段落；兩個 JUnit 檔的註解同步更新。
- 驗證（Tier 1）：
  - `gradlew test` 1,480 案、0 失敗、2 略過。
  - M5 `-Only w8late,unreadablelate,waitinglate` 6 個 phase 都 PASS；restart 時原艙在 tick 4／4／1 載入，觸發在 tick 4／4／2。
  - M7 SealRelease 段的執行與 `-VerifyOnly` 都是 `M7_VERIFIED PASS`（13 案）；`-Segment Scale` 以 `M7_SEGMENT_UNKNOWN` 拒絕。
  - `m7-home-probe.ps1 -Family transfer` 7 列 14 個 phase PASS，`-VerifySummary` 分片 PASS。
  - 本機重現不了 CI 的慢，偶發是否消除以重型 CI 為準。
- 一席審查：程式碼沒有缺陷。`afterTheLoad` 的邊界也核過：最晚在第 219 個 tick 完成，不會 stepBounded；H7 修正前的錯仍會失敗在原本的具名斷言。審查另指出 5 處文件或註解和程式碼不一致，都已改正。
- 遺留：重型 CI 讀回、合併 `main` 與工作樹退役的做法見 AGENTS「目前接手入口」，結果由下一個任務記錄。

## 結案時一起問的四題（已裁示）
S4 之後一起問的四題（late chain 修法、M7 Scale 段、`m7-home-probe.ps1` 的 log 鑑識、合併 `main` 與 tag），使用者 2026-12-15 都選了建議項。原文見上方「第 5～8 題」，前三題的改動在 S5。
