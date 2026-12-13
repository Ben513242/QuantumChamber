# M9 等待與提示、原地重建、外觀第一版：實作紀錄

本檔記錄 M9 的範圍裁示、Step0 與之後各 task 的實際狀態。「範圍裁示（2026-12-10）」節是 M9 範圍的使用者決策來源，binding spec 依它定義技術契約。沿用 M8 的規則見「沿用 M8 的常駐規則」節與 AGENTS。

## 使用者裁示：輕量驗證與開發節奏（2026-12-11 16:4x）

這一節取代本檔「沿用 M8 的常駐規則」「流程」兩節，以及 plan 第 1 節與各 Task 的重型驗證門檻；功能範圍與 spec 的玩家可見驗收不變。AGENTS.md 已依第 2 節第 2 項精簡，舊版原封移到 `docs/archive/AGENTS-m0-m8-history.md`。

使用者原文（照錄）：

> 【使用者正式裁示：M9 即刻起切換為輕量驗證與開發節奏】你評估後等背景agent與任務進行中慢慢使用新流程
>
> 以下裁示立即生效，覆寫既有 `AGENTS.md` 與 M9 實作紀錄中的重型常駐驗證規則（目標是把日常 Task 回饋壓回分鐘級，不再讓驗證流程拖垮開發）：
>
> #### 1. 立即調整的執行規則（自當前 Task 收尾與起生效）
> 1. **停止每片跑本機完整回歸（`run-all.ps1`）**：
>    - **Tier 1（一般 Task：T6、T7、T8、T9 等外觀／配方／提示／一般玩法）**：本機只需通過 `.\gradlew.bat test`（全套 JUnit）＋受影響的單一 GameTest 類別／段即可 commit 與 push，**禁止**執行 2.5 小時的 `run-all.ps1`。
>    - **Tier 2（分支整合）**：交由 CI 驗證，本機不重複跑相同測試。
>    - **Tier 3（完整回歸＋全套跨 JVM 探針）**：延後到 **M9 全部功能（T14）完成、準備進 T15 收尾合併 `main` 前，統一跑一次即可**。
> 2. **依風險分級審查與測試**：
>    - **一般 Task（T6～T9）**：正常補齊單元測試／GameTest，**取消人工逐列 mutation**、**取消兩席並行審查（改為一席審查即結案）**、**禁止再新增綁死實作細節的原始碼正則守門測試（如 `SourceGuards` 類）**。
>    - **高風險 Task（T10～T14：準備逾時、修改 `HomeClosure`、原地重建接管與跨重啟）**：維持完整邊界測試與兩席審查；僅對「可能造成壞檔、吞物或死鎖」的核心分支做少量定向負控，不對低風險邏輯做全面 mutation。
> 3. **驗證腳本與文件瘦身**：
>    - 測試結果一律以 **Gradle exit code 與標準 JUnit/GameTest XML** 為準；**禁止**再新增或擴充 PowerShell 驗證腳本的 `-SelfTest`、log 輪替鑑識、hash 證據鏈或負控 fixture。
>    - 每個 Task 結案紀錄壓在 **10 行以內**（改動摘要、跑了哪個 Tier、已知遺留），不再另派子代理起草與審查長篇結案文件。
> 4. **程式碼健康原則**：
>    - 新增邏輯優先抽成獨立小類別，不再持續堆疊進破千行大檔（`HomePassage`、`CorridorPageManager`、`SuperpositionSessionManager`）。
>
> #### 2. 需優先完成的兩項輕量化前置（可用獨立小 commit 處理，不走重型門檻）
> 1. **`.github/workflows/build.yml` 分流**：
>    - 加上 `workflow_dispatch`（帶 `run_heavy_probes` 布林輸入，預設 `true`）。
>    - 讓 4 個重型 job（`m7-validation`、`m6-native`、`m7-home-native`、`m7-home-native-aggregate`）僅在 `refs/heads/main`、`refs/tags/*` 或手動 `workflow_dispatch` 時觸發；開發分支 `push`／`pull_request` 只跑快速建置與核心測試。
> 2. **`AGENTS.md` 歸檔瘦身**：
>    - 將原 280 KB `AGENTS.md` 的 M0～M8 歷史紀錄原封移至 `docs/archive/AGENTS-m0-m8-history.md`，根目錄改為精簡版（只保留專案基線、現行入口、上述 Tier 1～3 驗證分級、必須問使用者的紅線與常用指令）。
>
> #### 3. 仍維持必須停下來問我的紅線（不變）
> - 修改已定案的 binding spec 或玩家可見玩法規則。
> - 新增存檔 Schema 變更或修改未經核准的保護檔（`HomeClosure`、`HomeRootFence`、`HomeRootTickets`；T11 已核准部分除外）。
> - T7 材質截圖確認、合併 `main`、建立 `m9` tag、刪除 worktree 或外部備份。
>
> 請簡短確認已切換至新節奏，先完成第 2 節的兩項輕量化前置（或收完當前正在跑的 T5 步驟後立刻處理），接著依新節奏繼續推進 M9。

controller 的讀法與過渡（不是使用者裁示）：
- T5 在裁示之前已依舊流程結案，不重做。T6 正在階段二，從收到通知起改用 Tier 1：還沒做的 mutation 不做；plan 列的三個原始碼正則守門（`M9ClientAttackTest#clientBranchOnlyReturnsThroughPureFunction`、`#serverJudgementAfterGuard`、`M9SurvivalMiningRuleTest#controllerBreakOnlyViaDismantleOrigin`）取消；本機驗證是 `gradlew.bat test` 加受影響的 GameTest；一席審查。
- 既有的原始碼守門（例如 `M9AppearanceWriteGuardTest`）照留，只做必要的精確替換。
- 重型 CI 只在 `main`、tag 與手動 dispatch 跑；controller 在 T10～T14 這類高風險片之後、以及 Tier 3 之前手動觸發。
- 已起草並兩席清零的 spec v1.4 修訂（第 37～40 題）照寫入，那是範圍修訂、不是結案文件；寫入後不另派文件審查。plan 的 T6A 改寫成輕量格式。

## 最新：M9 整合與工作樹退役（2026-12-13）

狀態：M9 已完成並整合。完成定義（「沿用 M8 的常駐規則」⑥）的 (a)～(c) 見「（歷史）T15 結案」節；(d) 依使用者 2026-12-13 的裁示完成：main 以 `--ff-only` 前進到 `cbfa710` 並 push，tag `m9` 打在 `cbfa710`。裁示原文見「範圍裁示」的「第十八次」與 AGENTS「M9 整合與工作樹退役專屬裁示」。

- CI：`cbfa710`（T15 結案文件）的同 SHA CI 49008724014（push），不是全綠：
  - attempt 1：job `windows-native` 的 step「Windows 原生 M5 GameTest」唯一失敗 `m5universeprojectiongametests.projection_invariant_cells_resist_breaking_placing_explosions_pistons_and_fluids`「有界等待逾時（至 tick 249）：對照組沒有發生：controlPistonPushed=true waterMoved=false …」，連帶 step「Windows M6 JUnit 與獨立 GameTest」`M6_SCOPE_MISMATCH（m5）：expected=104 actual=104 缺 [] 多 []`。這是使用者 2026-11-18 裁示可忽略的熔岩偶發簽章（第 5 次），原判保留。
  - 程式與已通過的 `c7ec5b8` 相同、卡在隨機地形，依使用者 2026-12-07 的單一 job 重跑規則以 `gh run rerun --failed` 重跑 attempt 1 失敗的兩個 job（Windows `windows-native` 與不採計的 Ubuntu `build`），用掉 `cbfa710` 這一 commit 的一次重跑（controller 的決定，為了讓 main 快轉有 Windows 通過的 CI；11-18 熔岩的「不重跑」是 controller 的讀法，12-07 的規則是使用者裁示、條件吻合）。attempt 2 的 Windows `windows-native` success。
  - Ubuntu `build` 兩次都 failure（不採計）。plan Task 15 的「文件」框依此在本筆勾選；「main ff-only、tag、worktree 退役」框不勾（工作樹在本筆 push 之後才退役）。
- main：主 checkout 第一次 `merge --ff-only cbfa710` 被 git 中止，因為 M9 分支在 `f2155f4` 已追蹤 `docs/MC量子盒子構造9×9×9 雙層裝甲＋紅石夾層.jpeg`，主 checkout 有同路徑的未追蹤原檔（逐位元相同，SHA-256 `17E448CC…E85F`）。第 1 題選項說明寫「不受影響」是 controller 撰題錯誤，另問使用者（追加題）。之後原檔移到 repo 外暫存資料夾，`--ff-only` `e0e6b3d..cbfa710`，寫回的圖 SHA-256 相同、主 checkout 乾淨；`push origin main`，`ls-remote` 讀回 `cbfa710`；暫存複本與資料夾刪除，讀回不存在。
- tag：annotated tag `m9` object `5e45cce96dfdf896efa67ee06405de48f7040be2`、peeled `cbfa710`，已 push 並讀回；之後不移動。
- main 的 push CI 49046105241 與 tag 的 push CI 49046111212 在本筆起草時還在跑，結果由下一個 milestone 開工時的文件讀回記錄。
- spec：文末加勘誤 E-5～E-10（第 4 題；整分支規格席 M-3 的六點）。
- 本筆整合狀態文件只在 feature 分支；main 是否再前進到本筆，另問使用者（比照 M8）。
- 工作樹：`.worktrees/m9-chamber-polish` 依第 3 題在本筆 push 之後不備份刪除；`run/` 與 `.superpowers/`（M9 SDD、驗證 root）一起刪除，以本 note 的文字紀錄取代。刪除前核對路徑唯一、不是 reparse point（內部的 reparse point 只解除連結本身）、沒有 Java 在用、`session.lock` 已釋放，並先停 Gradle daemon（controller 的讀法）。分支 `codex/m9-chamber-polish` 在本機與 origin 保留；`.worktrees/m6-w10-m5-producer`（W10 producer）保留。刪除結果由下一個 milestone 開工時的文件記錄。
- repo 外保留到使用者說可以刪：`C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-12-m9\`（三份證據索引；release 伺服器與世界 `QC-M9-MP`、`QC-M8-MP-copy`、`QC-M9-SURV`；smoke 開關伺服器 runDir 的複本）、`C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-11-m9-textures\`（T7 材質截圖）、試玩版 `C:\Users\Ben\Documents\QC-test-builds\2026-12-12-c7ec5b8\`。
- 下一步：main 是否再前進到本筆，另問使用者。下一個工作是「測試分層整理」（使用者 2026-12-11），之後再評估 9×9×9 正式結構（使用者第 37 題與 14:5x 原話）；開工前和使用者確認範圍，再另開新的 worktree 與分支。

## （歷史）T15 結案（2026-12-12～13，收尾）

1. 改動：spec 文末勘誤 E-2～E-4（第十六次第 1 題，`771b1db`）；testmod 一行空白（`e3203c4`，run-all 認不出 `begin(context, "…")`）；人工 smoke 用的開發開關 `c7ec5b8`（`smokeServer` run、擋住準備／擋住原艙核對；只改 testmod、`build.gradle` 與驗證 README，`git diff e3203c4 c7ec5b8 -- src/main` 為空；第十七次第 2 題）；README 的 M9 玩家說明、降版表與權限三點。最終 code pin `c7ec5b8`（`src/main` 與 `e3203c4` 相同；smoke 中沒有 production 修正）。
2. Tier 3（最終證據）：第五次 `run-all-cc07f0dee91944a091c0834667e3c198`（HEAD `771b1db`，code `e3203c4`；18:22～20:47）自然 `END ALL exit=0`（default 199、M5 104、M6 35、normal 13、JUnit 1480、m5collapse 69、m6native DIAGNOSTIC:2,FUNCTIONAL:25、m7native COMPLETE:86、m7game 合計 266、m9takeover=2、mainOnly PASS）；accept-check 正例 `ACCEPT_FAILS=0`、舊值負控（M8 的 `-M7Game`）`ACCEPT_FAILS=1 summary.m7game`。最終 code pin `c7ec5b8` 依第十七次第 2 題沿用這次 Tier 3，另有 Tier 1 JUnit 1480、default 199、M5 104、M7 PrepareWait 10／PrepareTimeout 8／Passage 24、main-only PASS、JAR 掃描 testmodHits=0／smokeHits=0（release 877 entries，SHA-256 `603C02CF…D895`）。
3. 前四次 Tier 3（原判、root 保留）：第一次 `run-all-8be3cf69…`（`4092727`）執行期步驟全過、summary 認不出 begin 的空格（修在 `e3203c4`）；第二次 `run-all-8023c1a1…` 真實 AccessDenied（`e3203c4` 的額度用 1／2）；第三次 `run-all-931d7d1f…`、第四次 `run-all-8a7f8428…` 綁埠失敗 `No buffer space available`（遊戲程式還沒開始，開機 64 小時；第四次後依第十七次第 1 題由使用者重開機）。
4. CI：`c7ec5b8` 的 push 48989198865 Windows `windows-native` success，手動重型 48989203642 的 Windows 10 個 job 全 success（都是 attempt 1）；T13、T14 的重型 48923656408、48928580711 與 push 48923656507、48928580709，以及 `771b1db` 的 push 48944379517，Windows 都 success；`4092727` 的 push 48930781127 Windows 失敗（M5 四案 400 tick 等待逾時，原判保留，列技術債表）；Ubuntu 照錄不採計。本筆結案文件待本 commit 的同 SHA CI（之後讀回：見「最新：M9 整合與工作樹退役」的 CI 那一點）。交付負控：只在 `c7ec5b8` 的 PrepareWait、PrepareTimeout 兩段跑了 M7 fixture 的正例與 drop，都如預期；`ExploreEntry`、`SealRelease` 兩段與 `Final`（缺一段的負例）在 `c7ec5b8` 沒有同 HEAD 的 root，沒有跑（細節見 plan Task 15 行末）。
5. 審查：整分支規格席 ✅ C0／I0／M8、品質席 Approved C0／I0／M8（範圍 `52ef854..4092727`，M9 SDD `t15/review-branch-spec.md`、`review-branch-quality.md`）；勘誤字句一席 C0／I0／M5（同輪修，含 `e3203c4`）；開關 `c7ec5b8` 一席 Approved C0／I0／M6（M9 SDD `t15/review-smoke-switch.md`；M-1～M-3 補在驗證 README，M-4、M-6 列技術債表），定向證據見 `t15/smoke-switch.md`；本筆文件一席：初審 C0／I2／M11，修正後同席窄審 Approved C0／I0／M1（N-1 同輪修）。
6. 人工 smoke（2026-12-12～13，Claude 代操作，第十六次第 3 題）：H01～H08 PASS（H05 的 Sodium／Iris 未驗：client 沒裝），H09（選做）未做；結果、偏差與三份證據索引見 `docs/manual-acceptance/2026-12-10-m9-manual-smoke.md`。偏離（開關審查 M-5）：H01、H02、H07 用帶 testmod 的開發 dedicated server 加不帶 testmod 的開發 client，不是 plan 第 8 節寫的「開發 client 加 testmod」（testmod 的 environment 是 `server`）；依據是第十七次第 2 題所選選項說明的「帶 testmod 的伺服器啟動設定」，不算縮小驗收，spec 本文不改。試玩版 `C:\Users\Ben\Documents\QC-test-builds\2026-12-12-c7ec5b8\`（JAR 與 H03～H06、H08 用的相同，SHA-256 `603C02CF…D895`）。
7. 遺留：兩席 Minor、勘誤核對的觀察與 Tier 3／CI 的非程式失敗列技術債表；額度：`e3203c4` AccessDenied 1／2，熔岩、變慢逾時、CI 單一 job 重跑都沒用（`c7ec5b8` 的兩次 CI 都是 attempt 1）。

## （歷史）T14 結案（2026-12-12，高風險，跨重啟）

1. 改動：原生鏈「接管之後重啟」（spec V17）放進獨立的 phase 表（使用者第 34 題「另立清單，既有 69 項與 W10 都不動」）：testmod 入口 `M9TakeoverRecoveryProbe`、chain `M5CollapseTakeoverChain`、`M5CollapseRun.Configuration` 參數化成 `Identity`（`Identity.M5` 與原值逐字相同）、Gradle run `m9Takeover`、`m5-collapse-probe.ps1` 的 `$m9Chains`／`M9_AGGREGATE`／summary `m9Phases`、`run-all.ps1` 的 7c 核對與 SUMMARY `m9takeover=`。plan 列的四處（`M5CollapseRecoveryProbe.PHASES`、probe 的 `$chains`／`$tablePhases`／W10 函式、run-all 的 `$expectedCollapse` 與 7b、`Assert-W10FullEvidence`）逐字未變（`items=36 diff=0`）；plan 的退路沒用到。Step 0（T13 交下的六項）含少量 production log：`SiteOwnership` 的非預期例外記去重 WARN、活著的列被拒門權威改記去重 WARN。依輕量裁示不做 plan S3 的 AST 抽取與兩個負例、不跑 run-all（controller 的決定；7c 第一次實跑在 Tier 3）。commit：`dfc03d4`（Step 0）、`d6e2404`（本體）、`e681064`（修正輪 1：停服後再核 ERROR 與磁碟、修復路徑斷言、off-thread WARN、log 名稱、README、註解）。
2. 驗證：Step 0 負控（活列改回 INFO）被 `M9SiteOwnershipTest#deniedLiveRowsWarnAndSealedRowsInfo` 殺、還原相同。W10 producer 身分 14／14、console 65001。`e681064`：`-Only w10,takeover` PASS（W10 兩 phase；takeover 兩 phase、53 個具名斷言，含 `noErrorThroughStop`、`takenOverOnDiskAfterStop`、`repairAtRestart`）、`-Only w6x` PASS；`d6e2404` 的 main-only PASS（release／sources JAR `testmodHits=0`）；`gradlew test` 1480 案（1478 通過、2 略過）；M7 SealRelease 13（`e681064`），Passage 24、HomeDoor 23、ExploreTrip 11（`d6e2404`）全 `M7_VERIFIED PASS`。Tier 3 第一次（`run-all-8be3cf69da52458684d42adc9ec305a5`，HEAD `4092727`，12:27～14:50）：所有執行期步驟 exit 0（含 m5-collapse 與新的 takeover 鏈、m6-native、m7-home-native、ci-rule），最後的 summary 以「per-test begin 呼叫 58 個，可解析的宣告 57 個」FAIL，原判保留：T13 Step 0 新增的 default 案 `m9_terminated_forgets_timeout_memory_only_after_release`（`15ee8fb`）把 `M4PerTestUniverseProbe.begin(context,"…")` 寫成逗號後有空格，run-all 的嚴格樣式（`run-all.ps1:392`）認不出。只改 testmod 那一行的空白之後換新 root 整份重跑。
3. 審查：規格席 ✅ C0／I0／M5（7c 以真實證據唯讀模擬全成立）、品質席 Approved C0／I0／M6；修正輪 1 由品質席窄審 Approved C0／I0／M0（M9 SDD `t14/review-spec.md`、`review-quality.md`）。
4. 遺留：品質 M-2（鎖可移進 catch、WARN 字句）、M-6（M6／M7 probe 的屬性隔離斷言沒加 `m9takeover`；`M7HomeClosurePhases` 是 T4 檔不動），規格 M-4（`shellProtectedAtStart` 抽樣）、M-5（`ended()` 少兩項 V17 不要求的斷言）列技術債表。

## （歷史）T13 結案（2026-12-12，高風險）

1. 改動：接管之後的門權威、開服提醒與解除提示（spec 4.5、4.7、4.8、[D-12]、[D-13]）。擁有者核對在新小類別 `SiteOwnership`（經 `ProjectionProtectionIndex.uniqueSite`，只讀記憶體；讀不到時維持既有行為），開服提醒的分級在 `SealReminder`（registry 健康而原艙已拆除記 INFO，仍登記或讀不到照舊 ERROR；沿用 `TakeoverJudgment.root`）；`OriginDoors.homeSessionAt`、`HomePassage` 的門動作與 `remindAtStartup`、`CollapseService.remindAtStartup`、`SuperpositionSessionManager.exploreTrip` 只做接線。`PERMANENT_RELEASE_HINT` 與 4.7 的 INFO 與 spec 逐字相同。建 `SealRelease` 段（使用者第 32 題）：`M7SealReleaseGameTests` 由 Corridor 移出，兩個平台都跑。保護檔、存檔 schema 都沒動。commit：`15ee8fb`（Step 0：T12 交下的九項，含 V15 (2) 補修復格數＝26 與 checkpoint 恰一次）、`6e7918a`（RED）、`14e7ede`（GREEN）、`f2f6bd5`（測試：走訪順序也重抽 Y）、`24182e9`（CI）。
2. 驗證（高風險）：4 個定向負控 NC1b～NC4（`homeSessionAt` 不依擁有者篩選、門權威整個關掉、已拆除艙仍記 ERROR、registry 讀不到也當已拆除）各被具名殺、還原相同；NC1 第一輪以 `ORDER_PRECONDITION` 失敗（測試的走訪順序前提，原判保留）→ `f2f6bd5`。Tier 1（`24182e9`）：`gradlew test` 1476 案（1474 通過、2 略過）；default 199／199、M5 104／104；M7 14 段全 `M7_VERIFIED PASS`（SealRelease 13 案、本機 50 秒）。另跑 `m5-collapse-probe.ps1 -Only trr,sealclose,sealmembrane` 一次：6 phase PASS。CI 待讀回（之後讀回：見「（歷史）T15 結案」第 4 點）。
3. 審查：規格席 ✅ C0／I0／M4、品質席 Approved C0／I0／M6，建段 CI commit 一席 Approved C0／I0／M0（M9 SDD `t13/review-spec.md`、`review-quality.md`）。偏離（兩席判可接受或合理讀法，不必問使用者）：V16 門權威一案沒走真的接管旅程（X 是從未登記的 UUID，記憶體 ledger 加正式 `writeTakeover`），而且 X 沒進索引，看不到「接管 → 索引對齊」的轉換（由 T12 的 V13／V15 與 T14 的 V17 守）；V16 寫 HOME 列，fixture 用一般門列（`exploreTrip` 只看一般門列）；「未核實」讀成 `uniqueSite` 為空；讀不到的原因只出現在 600 tick 的等待 WARN 與逾時 WARN。
4. 遺留：規格 M-3（選做）、M-4 與品質 M-1、M-2、M-4、M-5 併入 T14 Step 0（M9 SDD `t14/step0-from-t13.md`）；plan 6.5 的 `-M7Game` 依實測更新（`PrepareTimeout:8`，合計 266）。

## （歷史）T12 結案（2026-12-12，高風險）

1. 改動：原地重建的新艙接管舊外殼（spec 第 4 節、7.1、[D-25]、[D-26]、[D-42]）。判定在新小類別 `TakeoverJudgment`（registry 三態 DEAD／REGISTERED／UNREADABLE，journal 比照 `permanentlySealedOnly` 但「沒有列」也成立），`project` 的第 0～4 步在新小類別 `ProjectionTakeover`；`DestinationPreparer.project`、`SuperpositionSessionManager.takeoverTrips`、`CollapseAuthorities`（[D-42] 記號只在記憶體；[P-7] 的 `writeProjection` 回 CORRUPT）、`ProjectionLedger.with`（[P-7]）只做接線。新提示 `prepare_wait.takeover`。保護檔、存檔 schema、CI 段都沒動；新 testmod mixin `TakeoverRegistryFaultMixin`（V14 (4)）。與 plan 修改清單不同：`HomePassage`、`HomeEndpointAuthority` 沒改（TAKEOVER 類別由 `project` 的 WaitReason 帶出；registry 分類不經 `rootRecord`，兩者等價），另改了 `M7ExploreCorridorGameTests`。commit：`5e8bed9`（Step 0：T11 審查交下的五項）、`45a5d22`（RED）、`25924ff`（GREEN）、`41aee41`（V14 (5) 兩案改呼叫正式 `convergeIfNeeded`、README）。
2. 驗證（高風險）：4 個定向負控 NC1～NC4（接管寫成 PENDING——interior 被清、有人死；舊艙還有非永久列也接管；WRITE_FAILED 不設記號；跳過 site 對齊）各被具名殺、還原相同。Tier 1（`41aee41`）：`gradlew test` 1472 案（1470 通過、2 略過）；default 198／198、M5 104／104；M7 13 段全 `M7_VERIFIED PASS`。另依 plan 跑 `m5-collapse-probe.ps1 -Only w4,w4b,w6,w6x,degraded` 一次（CI 沒有這組；controller 的決定）：10 phase PASS。CI 48912689006 `windows-native` success；手動重型 48912688978 的 Windows 各 job（m7-validation、m6-native、m7-home-native 六片＋aggregate）全 success，m7-validation Windows 75.3 分。Ubuntu `build`：重型那一次 M5 1 案失敗（照錄，不採計）。過程中的非預期失敗（原判保留、只改測試）：EntryTrip RED 第一次是 fixture 拆 X 時拉桿掉落；M5 GREEN 第一輪 V14 (5) 兩案以為閒置時會收斂。
3. 審查：規格席 ✅ C0／I0／M6；品質席初審 C0／I1／M7，I-1（舊艙只留舊列時可拆、接管永遠等）經 controller 讀碼質疑、同席再核前提不成立（拆除要 OFF，有非永久列時供電協調到不了 OFF）→ 改判 Approved C0／I0／M8（M9 SDD `t12/review-spec.md`、`review-quality.md`）。實作者請判斷的 4 點（整份 journal 有未確認寫入就 CONFIRMING、同艙 TAKEOVER 優先、新 testmod mixin、V23 (3) 注入 PENDING）兩席都判合理，不必問使用者。
4. 遺留：規格 M-1～M-4、M-6 與品質 M-2～M-5 併入 T13 Step 0（M9 SDD `t13/step0-from-t12.md`）；品質 M-1、M-6、M-8 列技術債表（M-8 是 spec 字句，T15 一起問使用者）；規格 M-5 即本節第 1 點的清單差異。

## （歷史）T11 結案（2026-12-12，高風險，T4 檔 `HomeClosure`）

1. 改動：一般門列準備的 5 分鐘逾時取消。`HomeClosure` 只改 plan 第 7 節 Q1 的四處（`prepareTimeout`、`PrepareTimeoutResult`／`onPrepareTimedOut`、`notifyClosed` 的新分支、類別說明）加 import，`decide`、`participantClose`、`onEntryStopped`、`converge`、`latch` 不變，其他 T4 檔沒動；判定與 per-SID 取消退避在新小類別 `GeneralPrepareTimeout`，`HomePassage` 只做接線（`Row.cancelBackoff`）。逾時判斷在 `prepareStep` 之後、只在 PAUSED／WAIT／DESTINATION；PAUSED 而當站權威會封存時不取消（使用者 07:3x 裁示，spec 2.6 已補）。V06 (2b) 與 T10 同結構，照使用者 23:4x 第 2 題斷言；V06 (4) 注入真的 ROLL_FORWARD_PENDING。建 `PrepareTimeout` 段（第 32 題）。commit：`6e47a75`（Step 0：T7、T10 審查交下的六項，含 `LegacyPrepareTimeout` 失敗路徑修正）、`b864b83`（RED）、`89a255b`（GREEN）、`4e79e88`（CI）。
2. 驗證（高風險）：4 個定向負控 NC-1～NC-4（RFP 仍推進——實測會用過時的列寫投影、斷電 tick 也判逾時、退避共用 `state.backoff`、當站要封存的 tick 也判逾時）各被具名殺、還原相同。Tier 1（`4e79e88`）：`gradlew test` 1464 案（1462 通過、2 略過）；default 198／198、M5 92／92；M7 13 段全 `M7_VERIFIED PASS`（PrepareTimeout 7）。CI 48851953842 `windows-native` success；手動重型 48851953953 的 Windows 各 job（m7-validation、m6-native、m7-home-native 六片＋aggregate）全 success，m7-validation Windows 64.3 分、PrepareTimeout 段 151 秒。Ubuntu `build`：push 的 CI 是 M5 `m5_universe_m9_old_timeout_vs_close_timeout_first` 一案失敗；手動重型那一次是 M5 23 案失敗（含這一案）（照錄，不採計）。
3. 審查：規格席 ❌ C0／I1／M3 → I-1（上面的 PAUSED 讀法是 spec 沒寫的新規則）由使用者裁示、spec 勘誤後關閉（規格席窄審 C0／I1／M3：勘誤把當站 B 寫成「目的端」、三個數字有誤，修正後同席複核 C0／I0／M0）；品質席 Approved C0／I0／M6（M9 SDD `t11/review-spec.md`、`review-quality.md`）。品質席從安全角度確認 PAUSED 不取消是必要的。
4. 遺留：規格 M-1（V06 (1) 的 RESTORED 對一般門列不可能出現，以 REJECTED 驗同一分支；controller 的讀法）、規格 M-3 與品質 M-3 寫進 spec 第 14 節。品質 M-1、M-2、M-5、M-6 與規格 M-2 併入 T12 Step 0；品質 M-4 列技術債表。

## （歷史）T10 結案（2026-12-12，高風險）

1. 改動：舊列準備的 5 分鐘（6000 ticks）逾時取消。判定在 `derive` 確認仍在 PREPARE 之後、推進之前；取消的 per-SID 退避 200→12000 獨立於 `track.backoff`；REJECTED／RESTORED 這個 tick 照常推進，QUARANTINED／ROLL_FORWARD_PENDING 停止推進；同 instance 記「逾時發起」，收斂成移除時補 latch（[D-29]）。新邏輯在 `LegacyPrepareTimeout`，`CollapseService` 只做接線，`OriginDoors.applyOwnerless` 加一行；T4 檔、存檔格式沒動（`PREPARE_TIMED_OUT` 不序列化）。V06 (2b) 照使用者 2026-12-11 23:4x 的裁示斷言。commit：`58e1b1d`（Step 0）、`b6c99bb`（RED）、`cbb6a0b`（GREEN）、`ccf75c0`（測試）。
2. 驗證（高風險，使用者輕量裁示）：完整邊界測試；4 個定向負控 NC-1～NC-4（判斷移到 `derive` 前、QUARANTINED／RFP 仍推進、收斂移除不補 latch、退避共用 `track.backoff`）各被具名測試殺掉、還原後 SHA 相同。Tier 1：`gradlew test` 1457 通過、2 略過；default 198／198、M5 92／92；M7 PrepareWait、Main 在 `ccf75c0`，其他十段在 `18478eb`（與 `ccf75c0` 只差 docs）全 `M7_VERIFIED PASS`。第一輪十段因 controller 在驗證中途提交 `18478eb` 而以 `M7_HEAD_CHANGED` 停下，原 root 保留。CI 48832523390 `windows-native` success；手動重型 48832539276 的 Windows 各 job 全 success（含 m7-home-native 六片的跨 JVM 原生探針）。Ubuntu `build`：M5 `m5_universe_m9_old_timeout_vs_close_timeout_first` 失敗（照錄；這一案的新 SID 出發只在 Windows 斷言）。
3. 審查：規格席 ✅ C0／I0／M6、品質席 Approved C0／I0／M8（M9 SDD `t10/review-spec.md`、`review-quality.md`）。規格席判定「收斂回 COLLAPSING 之後重新計時、不要求參與者重新走進」符合 spec 2.4 與第 9 節，不必問使用者。
4. 遺留：規格 M-1（V06 (4) 注入的是 QUARANTINED，不是 RFP；兩者同一分支，已接受；T11 的一般門列要注入真的 RFP，做不到時再問使用者）；規格 M-2（[D-29] 的同 instance 收斂成移除在現行程式沒有自然路徑，GameTest 用反射模擬，屬防禦性分支，待使用者知悉）。品質 M-1、M-2、M-3、M-7 與規格 M-3、M-4 併入 T11 Step 0；品質 M-4、M-5、M-6、M-8 與規格 M-5 列技術債表。

## （歷史）T7 結案（2026-12-12）

1. 改動：44 張材質依 `docs/mc量子盒構造1～4.png` 與 9×9×9 概念圖重畫（`ee5d62a`）；依使用者第一輪意見，燈號 3 改琥珀、Controller 燈條 1.5→3px（`46022ac`）；光照與能量柱的定稿值斷言（`ad17046`：新增 `M9LightLevelTest`，`M9BlockStateResourceTest`、`M9ColumnPatternTest` 各補）。光照值、N、Controller 底面、門框燈點、能量柱參數都不變；spec R-3 的位置表沒有改格位，不必同步。
2. 截圖確認（G01，Claude 代操作，使用者同意的 2026-12-11 22:00 之後）：22:00～22:26 第一輪 254 張、23:14～23:20 燈號 v2 補拍；新建世界 `QC-M9-T7-20261211`，client 不帶 testmod；證據 `C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-11-m9-textures\`，索引 468 檔 SHA-256 `546D00D2BED4C8903E88191C2D385DAA42B55A4A2E3BD0D11B18129C4B4C7043`。使用者確認：第一輪「1A 2B 3B 4A」、燈號 v2「可以定稿（建議）」、名稱「可以名稱「自適應合金」」（原文見「範圍裁示」第十四次）。能量柱在燈號 3、4 看得到且連續；`floor_cross` 頂面隨 `y` 旋轉，不用替代對應。
3. 驗證：Tier 1 `gradlew test --rerun-tasks` 1448 通過、2 略過；CI 48816234141（`1b20214`）`build`、`windows-native` success。審查一席 Approved，C0／I0／M3（M9 SDD `t7/review.md`）。
4. 遺留：M-2（`alloyVariantCountIsThree` 的 Javadoc 比斷言多）併入 T11 Step 0；真旅程的 sealed 量子膜只有 3 ticks，改拍展示牆（sealed 與 passable 同一模型）；截圖工具存成 32bpp 帶 alpha 的問題已在 repo 外的工具修正。

## （歷史）T9 結案（2026-12-11）

1. 改動：準備階段的等待提示（spec 2.5：13 個產生點各帶 `WaitReason`，對到 LOADING／OCCUPIED／CONFIRMING／UNSTABLE 與 HOME 列的 ROOT；段開始滿 200 起每 200、不擁有門就跳過不補送；對象是艙內參與者）。新邏輯在新的小類別 `WaitReason`、`PrepareTimeout`、`HomeWait`、`PrepareWaitNotices`，`CollapseService`、`HomePassage`、`DestinationPreparer` 只做接線；T4 檔沒動；TAKEOVER 留給 T12。建 `PrepareWait` 段（第 32 題）。commit：`e3de313`（Step 0）、`a2dc89f`＋`97ef8e4`（RED）、`bba044d`（GREEN）、`066613b`（CI）、`fa0753d`（DEBUG log 補 marker；CI commit 之後第一輪 Tier 1 的 `CollapseLogMarkerGuardTest` 失敗，原件保留）。
2. 驗證（Tier 1，HEAD `fa0753d` 各一輪）：`gradlew.bat test` 1442 通過、2 略過；default 198／198、M5 84／84；M7 全部 12 段 `M7_VERIFIED PASS`（PrepareWait 9）。V08 依使用者輕量裁示不做原始碼守門，改成 13 個 reason 的對照表 JUnit＋每類別至少一個 GameTest 行為案；造不出行為案的 6 個產生點與只經過的 2 個由對照表鎖住（M9 SDD `t9/step0.md`）。`f20194b` 的 CI（push 48789810658、dispatch 48789847788）Windows 與 Ubuntu 共 4 次，M5 只失敗 `m5_universe_m9_wait_confirming`，原判保留：production 在時點 200 準時送 loading，但測試在等待期間沒有逐 tick 讀 actionbar，CI 預載 279 tick 時提示積在佇列、晚 80 tick 才讀到而誤判。修正輪 1 只改 testmod：`b0d8c52`（RED，本機重現同形狀）、`2926474`（逐 tick 讀＋讀取空檔的 fixture 守門）；`2926474` 上 JUnit 1442、M5 84／84、PrepareWait 9 通過。重型 CI 的 m7-validation 兩平台與 PrepareWait 段（CI 222 秒）都 success。修正輪 1 的 CI 待本 commit。
3. 審查：一席 Approved，C0／I0／M6（M9 SDD `t9/review.md`）；實作者自報的 16 項偏離都不算縮小驗收。修正輪 1 由同席窄審 ADDRESSED，C0／I0／M2。
4. 遺留：M-2（`Row.prepareSince` 只在 `leavePrepare` 清）、M-3（`waitingReason` 改窮舉 switch）、M-5（兩個 GameTest 的判定與時序）、修正輪 1 的 F1-M1（confirming 案的「時點 200 恰一則 loading」數整份 log，CI 預載超過約 400 tick 會誤報）併入 T10 Step 0；M-1、M-4、M-6、F1-M2 列入技術債表。

## （歷史）T8 結案（2026-12-11）

1. 改動：出發被拒時，艙內參與者收到原因（spec 3.2 的五類；同類 200 ticks 去重、類別改變立即送；Controller 點擊照 [D-27]）。`SuperpositionSessionManager` 只在回 REJECTED 的同一步記下原因，去重與狀態放在新的小類別 `StartRejection`、`StartRejectionHandoff`、`StartRejectionNotices`。建 `ExploreEntry` 段（`M7ExploreDepartureGameTests` 由 Entry 移入；`m7-validation` 上限 150 分，第 32 題）。commit：`7b0f7c0`（RED）、`8dbf37b`（GREEN）、`96c3403`（CI）、`48ca550`（T6A 的 CI 修正）。
2. 驗證（Tier 1，HEAD `48ca550` 各一輪）：`gradlew.bat test` 1436 通過、2 略過；default 198／198、M5 79／79；M7 全部 11 段 `M7_VERIFIED PASS`（ExploreEntry 18、Entry 15）；既有 `ci-rule-check` 對新段的正負例如預期。開發分支不跑 `m7-validation`，新段在 CI 的實跑另以手動 dispatch 的重型 CI 確認。CI 待本 commit。
3. 審查：一席 Approved，C0／I0／M7（M9 SDD `t8/review.md`）；實作者自報的 13 項偏離都不算縮小驗收。H03 的前提由 GameTest 實證（一般語意的返還走 KEEP_CURRENT，效果不動）。
4. 遺留：M-1、M-5、M-7 併入 T9 Step 0；M-2、M-3、M-4、M-6 與 Step 0 發現的 `m2-cohort` adapter 失敗列入技術債表。

## （歷史）T6A 結案（2026-12-11）

1. 改動（使用者第 37～40 題，spec v1.4 修訂節）：合金改成 `deco`（0～9）＋`facing`，取代 `strip`；外殼依 R-3 的位置表上裝飾（58 格，46 格發光），沿用 T5 的轉換路徑。能量柱 `ChamberColumnPattern`（純函式）＋`ChamberColumnEmitter`（Controller 排程刻，燈號 3、4，每次至多 12 個 `DUST`）。走廊頁改一般合金，入口艙照表。8 張材質是暫定圖，T7 定稿。commit：`f818d1c`（Step 0）、`7ed73a6`＋`541e442`（RED）、`d1251d5`（GREEN）。
2. 驗證（Tier 1，HEAD `d1251d5` 各一輪）：`gradlew.bat test` 1430 通過、2 略過；default 190／190、M5 79／79；M7 Main、Corridor、ExploreTrip 都是 `M7_VERIFIED PASS`。T4 testmod 以基岩蓋的 A 轉成帶裝飾的合金之後是否仍過，由 Tier 3 的 `m7-home-probe` 確認。CI 48760637330（`c20a5b1`）`windows-native` 失敗，原判保留、不重跑：新 M5 案 `m9_column_passage_and_projection` 等 PASSAGE_READY 的 400 tick 在 CI 不夠（tick 407 仍 COLLAPSING；同 run 其他 M5 案預載中位數 274、這一案 386）。controller 推論是等待期間先讓觀察者進 U、拖慢預載；只改測試修在 `48ca550`（觀察者改在 PASSAGE_READY 之後進 U，上限不變），CI 見 T8 結案。
3. 審查：一席 Approved，C0／I0／M3（M9 SDD `t6a/review.md`）；實作者自報的 8 項偏離都不算縮小驗收。兩筆 RED 單獨編譯不過（RED 期間用了沒提交的 production 骨架），不改歷史（M-1）。
4. 遺留：排程刻送出能量柱的自動證據只有「原艙＋燈號 3」，投影艙與燈號 4 靠同一條呼叫鏈推得，T15 的 H05 人工 smoke 順便看投影艙那一側（M-3）；`M9StructureJudgmentTest` 兩個沒用到的 import 併入下一片 Step 0（M-2）。

## （歷史）T6 結案（2026-12-11）

1. 改動：合金、艙門、控制器可在生存模式取得（配方、掉落、`mineable/pickaxe`、`needs_iron_tool`、進度）。原版維度裡，艙沒電、沒在使用時，用鐵鎬以上挖得下並掉回方塊；宇宙與走廊裡挖不動也放不下。生存拆控制器和創造模式走同一個 `dismantleOrigin`。新邏輯放在新的小類別 `SurvivalMining`、`M9Feedback`。commit：`29699da`、`f88c022`（Step 0）、`7cc2091`（RED）、`c81a51d`＋`c086b9f`（GREEN；實作者 git add 失誤拆成兩筆，沒有 amend）。
2. 驗證（Tier 1，裁示後的新流程，HEAD `c086b9f` 各一輪）：`gradlew.bat test` 1418 通過、2 略過；default 186／186、M5 76／76；M7 Main、Entry、Corridor 都是 `M7_VERIFIED PASS`。mutation 只留已做完的 s0；plan 原列的三個原始碼正則守門依裁示刪除。CI 待本 commit。
3. 審查：一席 Approved，C0／I0／M9（M9 SDD `t6/review.md`）。偏離（controller 已裁示）：V28 在走廊世界另找位置；非原版維度的 BEFORE 也送 `m9.mine_refused`；旁觀者攻擊回 FAIL。
4. 遺留：M-1、M-7、M-8 併入 T6A Step 0；M-2、M-3 和「生存拆控制器不扣耐久」一起列為已知行為（T15 寫進 README）；M-4、M-5、M-6、M-9 列入技術債表。

## （歷史）T5 結案（2026-12-11）

1. 改動：原艙與投影的外殼轉成合金（新增 `ShellTargets`；production 只改 `ChamberPowerCoordinator`、`ShellTargets`、`ProjectionWriter`）。commit：`d8b6c20`、`669eb1f`（Step 0）、`d648cd8`（RED）、`9ef38f6`（T4 的 LampGateway 只代答該 test 的艙，修跨艙干擾造成的偶發）、`6c60434`（GREEN）。
2. 驗證（裁示前的舊流程）：mutation 12 列加負控都殺；完整回歸 `run-all-8b917b6e…`（`67efe79`）`END ALL exit=0`，JUnit 1407、default 177、M5 71、Corridor 38；accept-check 0；CI 48723151860 全 success。第一次回歸 `run-all-ee83dafb…` 是 controller 沒切 65001 造成 `W10_SOURCE_PIN`，不算。
3. 審查：規格席 ✅ C0／I0／M4、品質席 C0／I0／M8。偏離：stale OFF 案沒有真的卸載 chunk，規格席判斷不算縮小驗收（同一個 `refresh`、輸入相同），controller 接受。
4. 遺留：Minor 多數併入 T6 Step 0（M9 SDD `t6/step0-from-t5.md`），其餘列技術債表。

## （歷史）T4 結案（2026-12-11）

T4（門板拼圖與 Controller 燈號）走 production 門檻。使用者 2026-12-11 07:0x「T3 好了直接接 T4」、10:2x「T4 好了直接接 T5。盒子造型在哪個階段做」；controller 照 22:15 的無人值守讀法做（見「（歷史）T1～T3 結案」節）。T4 期間沒有遇到需要裁示的事；上限的 CI commit 是使用者第 33 題已裁示的。

- 盒子造型的分配（controller 回答使用者 10:2x 的問題，依 plan）：T1（已完成，方塊與暫定材質）、T4（門板拼圖、燈號）、T5（外殼轉合金）、T7（依 `docs/mc量子盒構造1～4.png` 定稿材質與模型細節，由 Claude 代操作開發用 client 截圖給使用者確認，開始前告知時段；可和 T8 之後並行）。
- commit：Step 0 `985028f`（T1 審查的 S-M2、Q-M7；新增 `SourceGuards`）、RED `067b6ce`（12 檔；`compileTestJava` 8 個 cannot find symbol；default 5、M5 4、Entry 2 個具名 FAIL）、GREEN `a3ae53b`（production 新增 `DoorPanels`、`ChamberLamp`，修改 8 檔；testmod 新增 `ProjectionAppearancePauseMixin`；T4 檔與門切換的 mutator 字面都沒動）、修正輪 1 `42cdffb`（只改測試 6 檔）、上限 `940b5b8`（使用者第 33 題「CI 與本機都改成 35 分」：CI M5 GameTest 20→35 分、本機 `Fresh-Game` 1200→2100 秒；`Fresh-Game` 是五個 mode 共用的值，一起改是 controller 的落實；一席審查 C0／I0／M4，同輪修）。
- mutation：plan 10 列（m1～m10）與修正輪的 m11（刪投影補拼板）、m12（`verifiedOrDead`→`verified`）、m13（身分不符分支 `settle`→`changeState`），都有具名殺手、逐位元組還原。負控 n1（暫停旗標強制 false）讓 M5 `m9_m8_projection_repair_with_pause` 與 Entry 序列都失敗：n1 證實暫停接點有效；品質席原本對 D2 視窗的推論沒有驗到（42cdffb 在 D1 加了一次刷新，n1 的結果只用這次刷新就能解釋）。
- focused（`a3ae53b`）：JUnit 6 類兩輪；default 172（480 秒）；M5 64（211 秒）；M7 七段加 VerifyOnly SelfTest（Entry 25 案 111 秒）；`m7-home-probe -DoorState ordinary` 13 列 26 phase，沒有任何一列因 `panel`／`lamp` 失敗（使用者第 31 題的停點沒有觸發）；`m5-collapse-probe` w4、w6、w6x、readycommit 8 phase。修正輪（`42cdffb`）：JUnit 兩類兩輪、default 172（487 秒）、M5 64（213 秒）、Entry 25＋VerifyOnly SelfTest。
- 完整回歸 `run-all-1d83bb09d80f4aa78e14bdb412d04050`（`a3ae53b`，08:55～11:18，2 時 23 分）自然 `END ALL exit=0`，本機 `Fresh-Game` 仍以 1200 秒跑；accept-check `-M7Game` 的 Entry 是 25、`-JUnit 1406`，`ACCEPT_FAILS=0`。重跑額度都沒用。修正輪只改測試，依測試片門檻（兩席各自窄審＋定向＋CI）。
- CI：`727cebb`（push 範圍 `0f31094..727cebb`：T3 Minor 兩筆、T4 的 `985028f`～`a3ae53b`、`940b5b8`、`164144e`、`42cdffb`、`727cebb`；`src/main` 與 GREEN `a3ae53b` 相同）run 48708013350 attempt 1，Windows 10 個 job 全 success（m7-validation 50.8 分、windows-native 45.8 分、m6-native 26.0 分、m7-home-native 六片與 aggregate）。Ubuntu：`build` 的「非 Windows M5 GameTest」失敗（step 6 分 42 秒，不是 35 分逾時；64 案全部跑完、20 案失敗，例如 `m5universepassagegametests.passage_power_loss_skips_the_one_who_crossed`，也含 T4 的 `m9_origin_lamp_passage`），之後 Ubuntu M6 兩步也失敗（原因未查）；`m7-validation (ubuntu)` success。step 時間與案名是 controller 以 `gh` 讀 CI 所得，存在 M9 SDD `t4/ci-727cebb.txt`。Ubuntu 未採計（暫停雙平台驗證），不調查。
- 審查：規格席 C0／I1／M3 → 修正輪 1 → 同席窄審 C0／I0／M0；品質席 C0／I1／M4 → 修正輪 1 → 同席窄審 C0／I0／M0。兩席的 Important 是同一個驗收缺口：V19「不暫停的 M8 投影」那句在 GREEN 之後是空斷言，協調器替已核實或 Dead 的投影補拼板、以及 [P-4] 暫停接點都沒有殺手；修正輪在 M5 案的 D1 期間補「改回 0→刷新→等於公式」（不暫停），在暫停案補「暫停中刷新仍是 0」；Entry 既有案補「核實→補、暫停→不補、索引退化→不補、Dead→補」的序列；default 既有案補身分不符→燈號 0（品質席 Q-M2）。案數不變。
- 偏離與做法（處置是 controller 的決定；除了走廊那項，兩席都判斷可接受）：
  - GREEN 改了 RED 已提交的 M5 案 `m9_lamp_change_then_repair_writes_zero`：舊 witness 殺不到 m9，改成燈號改變的同一個 tick 直接 REPAIR、斷言寫 0 格。改過的案沒有在 RED 實跑：RED 原件（舊版）有三個 witness 是 false：`lampChangedBeforeTheRevisit`、`lampKeptByTheWriter`、`panelsFollowTheFormula`。新版保留前提與 `panelsFollowTheFormula`，推論在 RED 仍會失敗。新 witness `lampChangeRepairWritesZero` 在 RED 時本身會是 true（讀碼推論：RED 沒有燈號寫入，Controller 等於目標；規格席 S-M3）。
  - 外觀的 WARN 不帶 marker：chamber 沒有 marker，`ChamberCollapseDependencyGuardTest` 禁止引用 collapse。
  - 走廊案改用真的入口艙（M2 `TrustedSpace`；照 controller 的處置與 plan，規格席判斷不是縮小驗收，品質席沒有評）。
  - 4 個 INVALID 分支改走 `settle`（[D-17]）；`EntryCheck` 用 ThreadLocal（[P-6]）。
- 觀察：`ChamberSessionGateway.deadChamber` 預設方法在 production 沒有呼叫端（品質席觀察 11，不改）。
- 延後項（controller 的決定）：規格席觀察「M5 暫停案自己沒有『B 已核實』前提 witness」→ T5 Step 0；品質席觀察「把 25 格改回 panel=0 的迴圈有四份」→ T5 若再加同類迴圈就收進 `M5GameTestSupport`（這兩項已由 T5 Step 0 `d8b6c20`、`669eb1f` 處理：暫停前提 witness `entryVerifiedWhilePaused`、`resetPanels` 收進 `M5GameTestSupport`；結果在 T5 結案時記）；`settle` 其他三個呼叫點沒有殺手 → 技術債表。

## （歷史）T1～T3 結案（2026-12-10～11）

三片都走 production 門檻：具名 RED→GREEN、plan 的 mutation、focused、本機完整回歸自然 `END ALL exit=0`、`m8-accept-check` `ACCEPT_FAILS=0`、規格與品質兩席 C0／I0、同 SHA CI 的 Windows 各 job success。三次完整回歸都沒有用到 AccessDenied、熔岩、變慢的重跑額度。使用者指示：2026-12-10 20:34「繼續，回歸過了直接做 T2」、22:15「T2 好了直接接 T3，無人職守自既做」、2026-12-11 07:0x「T3 好了直接接 T4」、10:2x「T4 好了直接接 T5。盒子造型在哪個階段做」。controller 把 22:15 那句讀成：依既有規則連續往下做，需要使用者裁示的事記下來、跳過那條路（比照 M8 2026-12-09 的無人值守讀法）；10:2x 那句也照同一方式做，T5 的草稿在 T4 結案之前先派（不碰 tracked、不跑 Gradle）。T1～T3 期間沒有遇到需要裁示的事。

### T1：方塊、屬性、資源、結構判定
- commit：RED `489828b`、GREEN `5c6f9f8`（production 8 檔、資源 81 檔（76 新增、5 修改；T1 報告寫 82 是加總錯誤）、既有測試 4 檔精確替換、RED 測試 2 檔（`M9AppearanceWriteGuardTest`、`M9BlockSettingsTest`）；T4 檔、testmod、腳本未改）、修正輪 1 `23ca51b`（只改 src/test 4 檔）。
- Step 0 盤點（M9 SDD `t1/inventory.md`）：202 處，分配給 T1 10、T4 32、T5 29、T6 94、T13 7、不改 28、跨片 2。controller 依盤點的 7 項決定見 SDD `progress.md`「T1 Step 0 盤點」；其中兩項要在後續 task 結案時進本檔技術債表：CORRIDOR_FULL 的非容量失敗也顯示「走廊滿」（T8）、M11／M12／M2 probe 沒有 gate 執行（T5）。
- mutation：plan 6 列加 m7b，修正輪再加 (a)、(b)、a2、c，都有具名殺手、逐位元組還原；修正輪前在舊守門上做 (b) 存活，證實品質席指出的盲區。
- 完整回歸 `run-all-0d8a3065c8dd4a819a02a14d728d433c`（`5c6f9f8`，2 時 22 分），accept-check `-JUnit 1353`。CI：`5c6f9f8` run 48536604778、`23ca51b` run 48569252812，attempt 1 都是 12 個 job 全 success。
- 審查：規格席 C0／I0／M4；品質席 C0／I1／M8 → 修正輪 1（Q-I1：`withOpen`／`withDoor` 保留 panel 的行為測試 520 個狀態、守門同時抓限定名與裸字）→ 同席窄審 C0／I0／M1。實作者自報的偏離：守門去註解、`cellOf` 改 public static 兩席都判斷可接受；測試內放三個原版模型的最小內容是修正輪 1 的偏離，由品質席窄審判斷可接受。
- 交給後續（controller 的決定）：S-M4 不修（T6 換新值）；S-M1 → T5；S-M2、Q-M7 → T4 Step 0；S-M3、Q-M2 → T6；Q-M5、F1-M1 → T4；`ProjectionWriter` 以完整 equals 比 Controller、T4 寫燈號後會衝突 → plan 排在 T4（[D-18]）。

### T2：journal 的 PREPARE_TIMEOUT
- commit：RED `adf8702`（含 `scripts/verification/m7-inventory.json` 一行）、GREEN `b615d22`（`HomeSessionRecord`、`HomeJournalCodec`、`HomeJournalBudget`）。
- mutation 7 列（plan 6 列加 controller 決定的 D1），都有具名殺手、逐位元組還原。
- 完整回歸 `run-all-de34432986aa442189dacd09feda6166`（`b615d22`，2026-12-10 23:04～12-11 01:28），accept-check `-JUnit 1378`。整份回歸跨過本機午夜（跨過的是 m5-collapse 段，23:52～00:12），自然 `END ALL exit=0`。M7 GameTest 各段在 23:41 之前就結束、m4 recovery 在 23:52 結束，所以不算 Step0b 修正（`m7-ci-gametest.ps1`、`m4-recovery-probe.ps1`）的真實跨日正例；`run-all.ps1` 的 summary 在午夜後重讀 log 時有沒有經過輪替檔未核對。CI：run 48575729313，12 個 job 全 success。
- 審查：規格席 C0／I0／M2；品質席 C0／I0／M3。
- 範圍：T2 只承接 spec V02 的資料部分（列的形狀、codec、驗證、預算）；逾時的決策在 T11。
- Minor（controller 的決定）：Q-M1、Q-M2 在 T3 Step 0（`7433b8a`）修；S-M1、Q-M3 列進本檔「M9 已知限制與技術債」節；S-M2 的 accept-check 以實測為準（實測 1378，規格席推論 1377）。

### T3：projection ledger schema 2、SUPERSEDED 與索引 site 對齊
- commit：Step 0 `7433b8a`（T2 審查的 Minor；`HomeSessionRecord` 只改註解，31 個 class 逐位元組相同）、RED `fbdee8b`（三個新測試類別；`compileTestJava` 92 個錯誤）、GREEN `0f31094`（`ProjectionLedger`、`CollapseAuthorities`、`ProjectionProtectionIndex`、`HomePassage`）。
- mutation 13 列（plan 8 列加 S1～S5），加上 Step 0 的 Q-M2 一列，都有具名殺手、逐位元組還原。
- 偏離（controller 的決定 D3，規格席判斷守住 plan 的意圖）：SUPERSEDED 在收錄時排除（`load`、`confirmed`、`reconcileSite` 三處），四個查詢與包它們的兩個 static 熱路徑入口不改（`ac81856` 的註解寫法）。所以 plan mutation 表第 5 列從「`uniqueSite` 不排除 SUPERSEDED」改寫成「`load` 收進 SUPERSEDED」，殺手不變。
- 完整回歸 `run-all-65cc0b43d61b42d699722c46399a3736`（`0f31094`，05:05～07:28），accept-check `-JUnit 1399`。CI：run 48647331438，12 個 job 全 success。
- 審查：規格席 C0／I0／M4；品質席 C0／I0／M3（品質席另算過 HashMap bucket，推論 schema 1 的位元組比對是真的守門）。
- Minor（兩席重疊兩項）在 T4 之前修成兩筆（controller 的決定）：`1afbe4e` test（fixture 不替 T12 決定判斷順序、每次寫入各自進 assertAll 子案、新增 WRITE_FAILED 之後 unconfirmed 的案與兩列 mutation）、`ac81856` docs（PPI 與 HP 的註解；javap 比對）。兩筆落在 T4 的審查與完整回歸範圍內。
- 交給 T12（controller 的決定）：`#takeoverWriteTransitions` 依賴 [P-7]，寫進 T12 派工。

## （歷史）接手核實、Step0b 收尾、第 22～36 題、spec 與 plan 採用（2026-12-10，第二個對話）

使用者 2026-12-10 在新對話貼入接手提示詞（上一個對話交給使用者的那份），controller 依序執行。本節第一版（`7974b06`）記到 Step0b 的四筆 commit push 之前；第二版（`7dd048e`）補上同 SHA CI 的結果、午夜限制的取消、第 25～29 題與 spec 的採用；第三版補上 plan 的審查、第 30～36 題與 plan 的採用（本節最後一小節）。

### 接手核實
- git 與交接相符：本機 `a47ff6f` → `8a1929e` → `52ef854` → `e0e6b3d`；`ls-remote` 的分支是 `52ef854`、main 是 `e0e6b3d`；`git worktree list` 三個（主 checkout `e0e6b3d`、`.worktrees/m6-w10-m5-producer` `a2d2b40`、本工作樹）。唯一的未追蹤檔是 spec v1.0 初稿，SHA-256 與 SDD 備份 `spec/draft-v1.0.md` 相同。
- 第 21 題原件 `user-m9-ruling-q21-20261210.json` 的 SHA-256 與「範圍裁示」節相符，照錄的三句使用者原話與 controller 讀法逐句相符。讀碼確認 `src/main/resources` 只有 `data/quantumchamber/dimension`、`dimension_type`，沒有 recipe 檔；藥水由 `ModPotions.registerBrewingRecipe` 註冊。
- 對話暫存檔（使用者勾選「對話暫存檔（0.6 GB，建議）」的後續，見上一個對話的「本對話期間的其他事項」）：上一個對話已刪掉約 623 MB；剩下的舊對話資料夾 `C:\Users\Ben\AppData\Local\Temp\claude\598fb4c5291134e9\95d748e0-1373-4181-bbf5-e22ad2e8294c`（67 個 tasks 輸出檔，約 1.4 MB，當時被佔用）在 2026-12-10 14:1x 刪除，讀回不存在。整個 `598fb4c5291134e9` 讀回約 36 KB：本對話的資料夾，以及兩個和本對話同時建立的空資料夾（可能是其他執行中的工作，沒有動）。

### Step0b 收尾
- 一席審查（範圍 `52ef854..8a1929e`）：Approved with minor，C0／I0／M6（M9 SDD `step0b/review.md`）。
  - 審查另做了端到端實測：把真實 EntryTrip 的 log 切成「午夜前的 gz＋午夜後的 latest」跑 `-VerifyOnly -SelfTest`，結果 PASS，pacing、mods、gameCases 都和原 summary 相同；同一份資料把 gz 改成啟動前已存在，以 `M7_RUNTIME_MODS` 拒絕。
  - 審查確認：`summary.json` 的欄位與計數不變，`m8-accept-check` 的 `-RecoveryPhases 25` 等既有預期仍成立；`gates.ps1:506` 只有 `M6GameTest` 走到，`runtime-full.log` 一定已產生並重驗；盤點的 B1、B2 已消失，B3～B5 仍在。
  - Minor 的處置（controller 的決定）：M-1（共用 `gate-evidence.ps1` 不驗 gzip 截斷）、M-2（`m6-summary.json` 的 `logSha256` 語意，手動 oracle `m6-refresh-seal-check.ps1` 跨日時會 `LOG_HASH` 失敗）、M-3（長路徑）在 README 補說明；M-1～M-6 都列進本檔技術債表，不改腳本。M-1 的 `gate-evidence.ps1` 不在第 16、20 題允許修改的檔案內。
- README：`b196b71` 補寫新行為（新小節「完整回歸跨本機午夜：改讀當次日誌（M9 Step0b）」與 5 處加註）；本筆再補審查 Minor 的說明與 fixture 的結果。
- ci-rule M7 fixture：
  - 第一次在 HEAD `a47ff6f` 以 `52ef854` 時產生的 root 跑，正例與 drop 負例都以 `M7_INPUT_IDENTITY` FAIL：fixture 把 `GITHUB_SHA` 設成目前 HEAD（`ci-rule-check.ps1:129`），root 的 `head` 不同（`m7-ci-gametest.ps1:226`）。原判保留（root `.superpowers/verification/ci-m9s0b-entrytrip-pos-f294afbf…`、`…-drop-96a4040f…`）。
  - 之後在 HEAD `b196b71` 新跑一段 EntryTrip（`M7_VERIFIED PASS platform=Windows segment=EntryTrip junit=0 gametest=14 launched=True`，86 秒，root 在 M9 SDD `step0b/fixture-src-b196b71/`），再跑 fixture：正例 `verdict=PASS`（root `ci-m9s0b-b196-pos-1c61f3e8…`，`result.json` SHA-256 `02a65c4d1dec2be07c79589a15e776fa4da2f1fd9bb31d9209563f460df35dc8`）；`-Mutation drop -MutationTarget m7exploresealgametests.permanent_general_seal_releases_root` 以 `M7_GAME_SET` FAIL（root `ci-m9s0b-b196-drop-8b7bd237…`，`result.json` SHA-256 `d93ca4dec7840095b4d9b0606211fde6f1103bb4cae2616e67c77d7c613815df`）。兩個 fixture 的 `scripts/verification/` 都有 `gate-evidence.ps1`。
  - 必填的 `-GameTestXml`、`-M5GameTestXml`、`-JUnitDir` 在 M7 路徑（`ci-rule-check.ps1:91-147`）不會被讀，傳字面值 `UNUSED-IN-M7-PATH`；和 M8 plan「從完整回歸 root 取」的做法不同（實作者讀碼，controller 核過兩次執行都沒有因此出錯）。
- 跑 EntryTrip 前核對：`RebootRequired` 不存在（沒有待重開機），沒有 java 程序；Gradle 前設 `GRADLE_OPTS=-Dorg.gradle.vfs.watch=false`。
- push 與 CI：`8a1929e`、`a47ff6f`、`b196b71` 與 `7974b06`（本節第一版）一起 push（`52ef854..7974b06`），`ls-remote` 讀回 `7974b06`。同 SHA CI run `48489086329`（push，head `7974b06`）attempt 1 的 12 個 job 全 success：Windows 10 個（`windows-native`、`m6-native`、`m7-validation (windows-latest, Windows)` 約 66 分、`m7-home-native` 六片與 aggregate），Ubuntu 的 `build`、`m7-validation (ubuntu-latest, Ubuntu)` 也 success（不採計）。Step0b 結案。
- 取消「完整回歸不得跨本機午夜」（2026-12-10，controller 的決定，條件見下方「（歷史）交接給新對話」節的 Step0b 小節）：審查清零（C0／I0）、上述 CI 的 Windows 各 job 全 success，已取消，AGENTS 與 README 同步改。跨日只有合成的正例（含審查的端到端切檔實測），真實跨午夜沒有實跑；之後若有完整回歸真的跨過午夜、又因讀 log 失敗，保留原判、恢復這條限制並回報使用者。

### 第 22～24 題
- 原文照錄在「範圍裁示」節第九次。要點：原艙外殼改成新的原創方塊（主動適應的合金），可以在生存取得；舊的基岩外殼原艙要轉換成合金，外觀照概念圖改；投影艙外殼也改成合金，可以更科幻；只有沒通電、沒在使用中的原艙挖得動，挖了掉回方塊，投影艙一律挖不動；回原艙的等待只加提示、不設上限。
- 起因：controller 讀碼發現原艙外殼判定是原版基岩（`chamber/WorldChamberBlockView.java:19`），門板與 Controller 的 Settings 複製基岩（`registry/ModBlocks.java:14-19`），所以只給門板與 Controller 配方，純生存玩家仍蓋不出艙。
- 研究稿 M9 SDD `research/m9-survival-options.md`（507 行，唯讀；方塊與挖掘的關鍵行為以 javap 反組譯 Loom 快取的 1.21 jar 核過）的結論：第 22、23 題的四點都做得到，M7 T4 檔都不用改，前提是結構判定永久逐格接受基岩與合金。之後問了第 25～27 題（配方成本、配方書、別人拆艙），都選建議項；起草者的 v1.1 以技術理由排除依位置的外殼裝飾，controller 判斷這是看得見的範圍取捨，再問第 28、29 題（外殼燈條、投影樣子），也都選建議項。原文照錄在「範圍裁示」節第十次、第十一次。

### spec fix1、fix2 與審查
- 新的起草者依兩席審查修改 spec，改成 v1.1；同時加入第 21 題的「玩家可見狀態機」、第 22～24 題。controller 交給起草者的決定（不是使用者裁示）：
  - 規格席 I-2、spec 16 B.1／B.2 與 17 節第 1 項，改成引用第 17～19 題。
  - 規格席 I-3＋技術席 M-1：第 11 題所選說明「艙內東西保留；…不會壓死人」適用於所有接管，包括被接管者只有 PENDING 的情況；在舊外殼存在時，第 11 題（較晚的裁示）優先於 M8 R-1。技術上做不到時再問使用者，不自行縮小保證，所以規格席 I-3 不問使用者。
  - 規格席 M-10：已解除封存列的開服提醒採 INFO 等級（原艙已拆除之後不需要管理員處置，每次開服記 ERROR 會誤導），取代上一個對話「只改字句」的說法。
  - 技術席 I-2：外觀屬性（燈號、拼板位置）的寫入，排除在「A 的方塊不變」之外，這是第 5 題外觀的必然結果。
- 外殼合金與生存取得，controller 依研究稿第 15.1、15.2 節採用的決定（不是使用者裁示）：
  - 合金方塊 id `quantumchamber:adaptive_alloy`，zh_tw「自適應合金」、en_us「Adaptive Alloy」（材質截圖確認時可以改名）；不發光、硬度約 25、要鐵鎬以上、爆炸抗性 3,600,000、掉落自己、免疫凋零與終界龍破壞（凋零走 `World.breakBlock` 是先掉落、後寫入，被保護擋下時物品照掉，不免疫會變成複製漏洞）。門板與 Controller 一樣改成生存可挖、掉落自己。
  - 結構判定永久逐格接受基岩與合金（可以混）；這只是相容，舊艙照樣轉成合金。
  - 舊原艙由供電協調器在「已登記、結構完整、範圍已載入、presence 是 NONE、OFF 或 POWERED」時，在 `reconcile` 之前把基岩格換成合金，不寫 registry、journal、ledger；當機只會留下混合外殼，下次刷新補完。永久封存的原艙在 M7 v1.6 D 的解除步驟（停用＋斷電）之後就轉（起草者原提「presence 回到 NONE 才轉」，照字面永久封存的艙永遠不會轉；controller 依第 23 題「已經用基岩蓋好的舊艙要轉換成合金」改成解除之後就轉）。fix2 再依技術席 T-M2 擴大到三種旅程（舊列、HOME 列、一般門列）的永久封存：條件是「實際斷電、已停用、只剩已確認的永久封存列」（和解除永久封存的即時判斷 `releasesPermanentSeal` 相同，不讀 registry 記的電位，那可能是旅程開始前留下的 OFF；fix3 依技術席 T2-M1 改成即時條件），presence 是 COLLAPSE 或 BUSY 都算。
  - 舊投影：`ProjectionWriter` 的外殼目標改成合金，下次修復時自動轉；協調器另轉已載入的投影；不強制載入宇宙。走廊維持基岩。
  - 生存挖掘：沿用 `mayMutate`，另加原版維度、Controller 沒有紅石輸入、挖 Controller 時 `permitsRemoval` 成立；宇宙與走廊一律挖不動；生存拆 Controller 重用 `dismantleOrigin`。合金、門板、Controller 不能放在原版以外的維度。
  - 配方書用隱藏的配方進度：拿到紫水晶碎片解鎖合金，拿到合金解鎖門板與 Controller。
  - 契約：spec 第 15 節把燈號、拼板位置、外殼轉換（以及第 28 題的燈條）合併成一個「A 的方塊不變」的例外；T4 檔不改，只寫明 `HomeClosure.entrySignal` 的判定隨 `WorldChamberBlockView` 變寬。
  - 起草者的其他提案也採用：挖掘被拒原本沿用既有提示 `maintenance.dismantle_not_returned`，條件是字句在生存挖掘的情境說得通；起草者核對後判斷說不通，在這個授權內改成新增 `m9.mine_refused`，controller 接受。另新增 `m9.place_refused`；H06 不加「用 M8 build 開 M9 存檔」的檢查，README 的降版表寫明是推論、未驗證、請先備份；合金放在創造物品欄的紅石分頁、用金屬聲音。
  - M6 same-seed 的取樣範圍有沒有包含艙體（研究稿未核），列為 plan Step 0 的盤點項。
- 起草者交回 v1.1（1219 行）之後，依第 28、29 題與上列決定再改一輪（1244 行），之後兩席各派新的審查員審查：
  - 規格席 Changes required，C0／I1／M8（M9 SDD `spec/review-spec-v1.1.md`）：v1.0 的 I-1～I-4、M-1～M-15 全部 ADDRESSED；抽查 25 處照錄的題目與選項說明，逐字相符。S-I1：玩家可見狀態機少了「已登記、結構不完整」。
  - 技術席 Changes required，C0／I1／M5（M9 SDD `spec/review-tech-v1.1.md`）：v1.0 的 C-1、I-1～I-3、M-1～M-10 全部 ADDRESSED；C-1 的新做法（site 對齊）推演成立；「M7 T4 檔都不用改」經讀碼核實；data pack 的目錄名與格式以 jar 對照原版檔核過。T-I1：只有 PENDING 的接管，可能沒 checkpoint 就提交 READY。
- fix2（v1.2，1299 行），controller 交給起草者的決定（不是使用者裁示）：
  1. T-I1：接管寫入確認之後，READY 之前一律做一次 checkpoint。
  2. T-M2：三種旅程的永久封存解除之後都轉成合金（見上方外殼轉換那一點）。
  3. T-M4：投影艙與走廊上的攻擊不送「斷電並等旅程結束後才挖得動」。
  4. S-M6：「非原版維度不能放置」對所有遊戲模式都成立，含創造模式；1.2 補上未登記的方塊也挖得動。
  5. S-M7：client 端與 server 端的挖掘閘門要一致，並補一項能抓到 client 端錯誤的驗收。
  6. S-M1、S-M2：11.3 逐字節錄本檔「沿用 M8 的常駐規則」⑥；[Qn] 範圍改成 1～29。
- fix2 起草者的四項提案，controller 都採用：
  - [D-42]：接管的 checkpoint 記號跟著「（本艙, 宇宙）」，跨趟也在 READY 前 checkpoint，比上面第 1 點的「本次準備」寬，補上「這趟在 checkpoint 前結束、下一趟修復寫 0 格」的空窗。
  - [D-44]：新增提示 `m9.mine_refused_projection`「投影艙與走廊的方塊挖不動。」，提示共 15 則。
  - [Ctl-fix2-4] 的後果：創造模式也不能在宇宙或走廊放門板與 Controller，拿掉了 M8 以前有的能力。在宇宙蓋原艙本來就不支援，放在那裡的方塊也永遠挖不回來；controller 判斷不屬於要問使用者的五類，在回報時告知使用者。
  - [D-43]：生存挖掘在「開始挖」時就由 server 拒絕並送出提示，不必挖到底才知道原因；副作用是被拒時畫面可能有裂痕、方塊閃一下又回來（原版推論，第 14 節已知行為，H08 記錄實際樣子）。
- v1.2 窄審（提出 Important 的兩席各自窄審）：規格席 Approved with minor，C0／I0／M2，S-I1 與 S-M1～S-M8 全部 ADDRESSED；起草者把「A9 挖掉一格」寫成仍是 A9（和規格席的建議不同），規格席讀碼確認成立。兩項 Minor（本小節的決定原文、兩處來源標示）同輪修正，不送複審。
  - 技術席 Changes required，C0／I1／M2：T-M1～T-M5 全部 ADDRESSED，T-I1 PARTIAL。T2-I1：接管寫入 WRITE_FAILED 時沒有設 [D-42] 的記號，收斂後同一 SID 重試、修復寫 0 格時仍會不 checkpoint 就 READY。T2-M1：外殼轉換條件讀 registry 記的電位，可能是旅程開始前留下的 OFF。T2-M2：新的攻擊判斷要放在非法封包 guard 之後，未載入的 chunk 不得同步載入。
- fix3（v1.3，1312 行）：T2-I1 改成接管內容進了 ledger 的 `current`（WRITTEN、WRITE_FAILED）就設記號，寫入前就被拒的不設（之後接管成立一定會再寫一次）；T2-M1 改用與 `releasesPermanentSeal` 相同的即時條件；T2-M2 照建議；規格席兩項 Minor 一併修正。
- 技術席 v1.3 窄審 Approved，C0／I0／M0：逐一對照讀碼確認記號的分類沒有漏洞，同一 server instance 內「接管後第一次 READY 之前一定 checkpoint」成立，V14 (5) 的新案抓得到回歸。
- 採用：兩席清零，依使用者 2026-12-10 原話「審查清零就採用 spec 寫 plan」，controller 採用 binding spec v1.3（`docs/superpowers/specs/2026-12-10-m9-chamber-polish-design.md`，1312 行，SHA-256 `eb3e77a018f34cfa51bf036b71cda39117f24b73a9fa20b824207a88eca1057c`）。採用時只改了檔頭的狀態與變更紀錄一筆；SDD 備份 `spec/adopted-v1.3.md`。審查原件：M9 SDD `spec/review-spec.md`、`review-tech.md`（v1.0）、`review-spec-v1.1.md`、`review-tech-v1.1.md`（v1.1 審查與之後各輪窄審），起草者的處置表在 `spec/fix1-report.md`。
- 下一步（當時）：寫 plan → 獨立審查清零 → 問使用者一次 → Subagent-Driven Development。已完成到 plan 採用，見下一小節。

### plan 的起草、審查、裁示與採用
- 起草：一位起草者依 spec v1.3、本檔與 M8 plan 的結構寫成初稿（1201 行，SHA-256 `d0dbf8a7…cffb`），15 個 task（T1 方塊與結構判定 → T2、T3 資料契約 → T4、T5 外觀寫入與外殼轉換 → T6 生存取得 → T7 材質定稿 → T8～T13 提示、逾時、接管、門權威 → T14 接管的原生鏈 → T15 收尾）。
- 審查（兩席，各派新的審查員）：規格席 C0／I1／M9（M9 SDD `plan/review-spec.md`）；技術席 C1／I2／M14（`plan/review-tech.md`）。要點：
  - PT-C1：V17 的原生鏈若加進 M5 collapse 既有的 69 個 phase，W10（M5 舊版 producer 記著當時的 69 項）一定對不上，完整回歸必然失敗；
  - PT-I1：兩個「加 `NOTIFY_NEIGHBORS`」的 mutation 觀察不到；
  - PT-I2：spec V29「直接呼叫 `World.breakBlock` 沒有掉落」和 spec 6.1.8 矛盾，寫不成；
  - P-I1：V07 的一般門列 TAKEOVER 等待沒有案例落點。
- fix1：起草者依兩席逐項修改，並落實 controller 的七項決定（plan 3.1 第 1～7 點：T14 另立 phase 表、改成殺得掉的 mutation、V29 勘誤列為問題、補 TAKEOVER 等待案、[P-3] 換 run 不算縮小驗收、重算 M5 步驟與 PrepareWait 段的估時、第 7 節題目的寫法）。fix1 之後 controller 另改 T14 的定向驗證：不跑完整回歸，以 AST 抽出 run-all summary 新增的部分驗證（plan 變更紀錄；最終的完整回歸在 T15）。
- fix1 窄審（提出的兩席各自窄審）：規格席 Approved with minor，C0／I0／M7；技術席 Approved with minor，C0／I0／M6（兩份 review 檔末尾的「## fix1 窄審」節）。
- 使用者裁示：依使用者原話「plan 審查清零就直接問我，趕快進入實作」，controller 把 plan 第 7 節的七題分兩次問，七題都選建議項，照錄在「範圍裁示」節第十二次（第 30～36 題）。
- fix2（定稿）：起草者把第 7 節改成裁示紀錄，落實第 30～36 題，處理兩席窄審的 13 項 Minor（處置表在 M9 SDD `plan/draft-report.md` 的「fix2（定稿）」節）。依第 36 題，spec 文末新增「勘誤（2026-12-10，plan 審查後；使用者第 36 題同意）」節（E-1 改寫 V29 的凋零那一句；V29 本文不改，以勘誤節為準），spec 變為 1331 行、SHA-256 `90da8a8570a68b4ec40b8ad4154ce80843d510701ccb3769d30a35c963bfbe5f`。
- controller 在 fix2 之後的決定（不是使用者裁示）：
  - 第 33 題的本機上限：`scripts/verification/gates.ps1:480` 的 `1200` 是五個 mode 共用的字面值（`Full`、`GameTest`、`Legacy`、`M4NormalGameTest`、`M5GameTest`）。照選項說明「只改兩個數字（CI 一個、本機驗證腳本一個）」，五個 mode 一起變成 2100 秒；第 33 題併入本機上限來自技術席 F1-M6，而 F1-M6 擔心的正是 full step 在慢的機器上會撞到 1200 秒。題目只寫「同類步驟」，沒寫明含 full step，所以在 plan 採用的回報裡告知使用者；使用者若要只放寬 M5 那一步，T4 改成只給 `m5` scope 另一個值。
  - 答題時間的更正：SDD 原件 `user-m9-ruling-q30-36-20261210.json` 與 plan 變更紀錄第一版寫「18:4x」，依對話紀錄的時間戳更正為 18:00、18:02。
- plan 的 controller 決定（plan 3.1 第 1～8 點，起草者請 controller 記入本檔）：第 1～7 點見上方 fix1；第 8 點（fix2，規格席 F-M2）：`build.gradle` 裡只為 testmod 的 GameTest 或原生 probe 新增或調整的 run 設定，算「只改測試、腳本或文件」那一類，條件是同一片以 main-only 核對 release JAR 不受影響；核對不過，或改到 main 的 source set、依賴、`processResources`、jar 任務，就照 production 門檻。
- 採用：兩席清零、第 30～36 題已裁示，controller 採用 plan（`docs/superpowers/plans/2026-12-10-m9-chamber-polish.md`，1182 行，SHA-256 `f3ee761d3d40ce7005a6837e5cd9b7088f414fb029fa24d116121adace04314c`；SDD 備份 `plan/adopted.md`，雜湊相同）。plan 與 spec 勘誤在 T1 開工前一起提交（W10 只能在乾淨的 commit 上跑，plan 1.5）。
- 下一步：T1（方塊、屬性、資源、結構判定；production 門檻）。Step 0 先盤點，寫進 M9 SDD `t1/inventory.md`，交 controller 核對分配之後才寫程式。之後照 plan 依序做 T2～T15；材質截圖（T7）開始前先告訴使用者時段；T15 的人工 smoke、合併 main、tag `m9`、工作樹退役各自另問。

## （歷史）交接給新對話（2026-12-10）

使用者 2026-12-10 原話：「這邊背景完成後就要給新對話完整接續要給我提示詞」。本節是交接當下的狀態快照，新對話以本節、AGENTS「目前接手入口」與 `git log` 為準。

### Git 狀態

- 分支 `codex/m9-chamber-polish`：
  - 本機 HEAD 是本節所在的交接文件 commit，它的父是 `8a1929e`（Step0b），再上一筆是 `52ef854`（Step0）。
  - origin 停在 `52ef854`：`8a1929e` 與交接文件**都還沒 push**。不 push 是 controller 的決定：`8a1929e` 還沒經過一席審查。新對話審查清零之後，一起 push。
- main `e0e6b3d`、tag `m8`（peeled `197a132`）不動。
- 工作樹的未追蹤檔：binding spec 初稿 `docs/superpowers/specs/2026-12-10-m9-chamber-polish-design.md`（v1.0，704 行，SHA-256 `96cbb709d5fb5d3978497193a716c83d9c733ca961735d73ffb08a67590bcf13`），SDD 有同內容的備份 `spec/draft-v1.0.md`。它還沒經審查清零，所以沒有 commit（controller 的決定，比照 M8 spec 採用時才提交）。

### Step0b（跨午夜修正）：已實作、未審查

- `8a1929e`（本機 commit）改了 5 個檔：`m7-ci-gametest.ps1`、`m4-recovery-probe.ps1`、`run-all.ps1`、`gates.ps1:506`，加上第 20 題允許的 `ci-rule-check.ps1:107`。
- 4 個腳本由實作者修改與驗證；`ci-rule-check.ps1:107` 的一個字串是 controller 依第 20 題直接改的。5 個檔的 PowerShell 語法解析都是 0 錯誤。
- 實作者的驗證（報告原文存在 M9 SDD `step0b/report.md`，SHA-256 `6e69f04ca82d5b3db831386c4ef29341878485e0b34af9a66be4ad8cdf4a05fb`；原始輸出在 `step0b/raw/`）：
  - m4 `-SelfTest` 是 6 案、5 個負控，PASS；m7 SelfTest 41 案都符合預期；
  - 5 個變異都被具名錯因抓到；
  - 新跑 M7 EntryTrip 段 `M7_VERIFIED PASS gametest=14`，`-VerifyOnly` 重放的結果相同；
  - M4 `-Only readback-fault` PASS；M6 gate `M6_SUMMARY PASS`。
- 沒有實跑的：
  - 完整回歸；
  - 真實的跨午夜（只有合成的跨日正例）；
  - CI；
  - `ci-rule-check.ps1` 的 M7 fixture。最後這條是讀碼推論需要改，改後沒有實跑。
- 新對話要做：
  1. 一席審查 `52ef854..8a1929e`（只改腳本：一席審查加定向驗證，不做 mutation 與完整回歸）。
  2. 補寫 `scripts/verification/README.md` 的新行為：`raw/runtime/current/`、`runtimeLogError`、`M7_RUNTIME_LOG_MISSING`、m4 的 `-SelfTest`、recovery step 先跑 SelfTest。要補是 controller 的決定。
  3. 跑一次 ci-rule 的 M7 fixture 正例。
  4. 修正輪，之後 push，再讀回同 SHA CI。
  5. 本檔技術債表補上 B3、B4、B5 三處變弱。
- 取消「完整回歸不得跨本機午夜」的時機：審查清零、同 SHA CI 的 Windows 各 job 全 success 之後取消。這是 controller 的決定，依第 15、16 題的「修好、也有跨日的正例之後」；正例只有合成的。取消之後若有完整回歸真的跨過午夜，又因讀 log 失敗，就保留原判、恢復這條限制，並回報使用者。

### binding spec v1.0：兩席審查都未過

- 起草報告是 M9 SDD `spec/draft-report.md`，列 24 條 [D-n]；spec 第 16 節列讀法，第 17 節列待裁示。
- 規格席 C0／I4／M15（`spec/review-spec.md`，SHA-256 `375fc7dbeb8f424e35d5902137294a77648cb6e364ee935b96c942442eba10d4`）：
  - I-1：回原艙 A 的 PREPARE（HOME 列）被排除在 5 分鐘上限與等待提示之外，第 9 題原文沒有排除它；要問使用者。
  - I-2：「有人站在裡面就等他離開」的讀法。審查讀到的 note 還沒有第 19 題；使用者之後在第 19 題選了「照修復規則（建議）」，和 spec 的讀法一致，所以 I-2 在 fix1 只要改成引用第 19 題。
  - I-3：只有 PENDING 的被接管者會清空艙內、可能致死，和「保留、不致死」矛盾。
  - I-4：第 15 節漏列 M7 v1.6 E :526。
- 技術席 C1／I3／M10（`spec/review-tech.md`，SHA-256 `4c816213a8ce04df317edac89aae110240e39ce2230e4960a6517ad79a7b1b2e`）：
  - C-1：接管寫入沒有當場確認時，保護索引沒有入口移除被接管的舊紀錄，重試會被判成 `PROJECTION_CONFLICT` 永久封存。
  - I-1：接管之後沒有重讀 `known`，實體交叉檢查會封存。
  - I-2：燈號與拼板寫入會改 A 的方塊，和 M7「不寫入 A」、M8 V07、本文 V05 衝突；用 `chamberSnapshot` 比對方塊的 GameTest 沒有盤點到。
  - I-3：按 Controller 關門時，出發被拒的提示會被「條件已齊」蓋掉，和 M8 H05 同類。
- 第 17～19 題的使用者答案都和 spec 初稿的讀法一致：部分重疊照舊封存、封存的舊紀錄不算進行中、照修復規則。fix1 要把 spec 第 16 節 B.1、B.2 的讀法與第 17 節第 1 項改成引用這三題。
- 新對話要做：
  1. fix1：由新的起草者依兩份審查修改 spec。原起草者與兩席審查員都在本對話，新對話叫不回來。
  2. 問使用者：
     - 規格席 I-1：HOME 列要不要也有 5 分鐘上限與等待提示。審查另提折衷：只加等待提示、不加上限，這樣不碰 T4 檔。
     - 規格席 I-3：如果用審查的修法 1 處理，也就是把「保留、不致死」限縮成只對 COMPLETE 成立，就是縮小第 11、19 題所選說明的保證，要和 I-1 一起問；如果改設計，讓 PENDING 也不清空、不致死，就不用問。
     - 第 21 題的生存配方細節（見該題「之後要做的事」）。
     - fix1 期間若又有玩法問題，一起問。
  3. 兩席各派新的審查員窄審，把原審查檔交給他們。
  4. C／I 清零之後，spec 採用並提交；接著寫 plan。

### 第 21 題（交接前追加）

- 使用者在交接前追加生存配方，並確認 spec 要加「玩家可見狀態機」一節（第 21 題，照錄在「範圍裁示」節第八次）。spec v1.0 初稿與兩席審查都早於這一題，fix1 要把這兩件一併寫進 spec；配方細節要先研究再問使用者。
- 完成定義 (a) 由「四件事」改成「五件事」，加上生存模式取得（controller 的換算，見「沿用 M8 的常駐規則」⑥）。

### 本對話期間的其他事項

- 交接文件的審查：一席事實窄審 C0／I0／M6（M9 SDD `handoff/review.md`），6 項 Minor 同輪修正，不送複審。第 21 題與它帶來的修改（範圍摘要第 6 點、完成定義 (a)、本節「第 21 題」小節、AGENTS 對應的幾行）是窄審之後才加的，沒有另外送審；新對話開工時請先讀過一次（controller 的說明）。
- 對話暫存檔：使用者 2026-12-10 在 M8 整合後的清理題（多選）勾了「對話暫存檔（0.6 GB，建議）」，原文見 M8 note「最新：M8 整合與工作樹退役（2026-12-10）」節的「裁示原文」，以及 AGENTS「M8 整合與工作樹退役專屬裁示」的「清理」。交接時已確認要保留的檔都複製進 M9 SDD（研究稿、reparse 清單、CI 原件），之後刪除 `C:\Users\Ben\AppData\Local\Temp\claude\598fb4c5291134e9\` 底下各對話的暫存資料夾（約 624 MB）。結果由新對話的第一筆文件記錄。
- Step0b 實跑 M4 時起的 Gradle daemon，交接前已用 `gradle.bat --stop` 停掉，確認沒有 java 程序。

## Step0（2026-12-10，只改文件）

狀態：M9 的範圍與玩法細節已和使用者確認（見「範圍裁示（2026-12-10）」節）；工作樹與分支已開出。本筆記錄四件事：main 前進到 `e0e6b3d`、M8 工作樹的刪除結果、M9 範圍原文（含 Step0b 盤點之後的第 16 題），以及 Step0b 的盤點結果。另外更新 AGENTS 的入口與「正確工作區」。跨午夜腳本的修正是下一筆，見「下一步」。

### 基線

- 分支 `codex/m9-chamber-polish`，工作樹 `.worktrees/m9-chamber-polish`。2026-12-10 從 main `e0e6b3d1b1031880f1a49cf7ffd790c3aaf6ba9c` 開出（`git worktree add -b`）。
- main 前進到 `e0e6b3d`：
  - 依據：使用者 2026-12-10 原話「main 可以快轉到 e0e6b3d比照之前處理方式」。
  - CI：`e0e6b3d`（M8 整合與工作樹退役紀錄）的同 SHA CI run 48463444243（push，`codex/m8-continuous-travel`）attempt 1，12 個 job 全 success。
  - 執行：主 checkout（乾淨、branch `main`）先 `fetch`，再 `merge --ff-only e0e6b3d`，然後 `push origin main`（`197a132..e0e6b3d`）。
  - 讀回：`ls-remote` 的 main 與 `codex/m8-continuous-travel` 都是 `e0e6b3d`。tag `m8` 不動（object `ee799b8126c3147df854d52a8a293a56733c99f9`，peeled `197a132`）。
  - controller 的讀法：比照「M7 結案事後裁示」第 2 題，這是一次性授權，已用掉。
- 開工前的 `git worktree list`：主 checkout（`e0e6b3d`）與 `.worktrees/m6-w10-m5-producer`（`a2d2b40`，detached）。後者是 W10 producer，保留不動。
- 本 Step0 只改文件，沒有跑 Gradle 或任何 gate。

### M8 工作樹的刪除結果（2026-12-10）

依 AGENTS「M8 整合與工作樹退役專屬裁示」工作樹一項的授權執行。做法和選項說明不同，見本小節最後一點。以下時間是台北時間。

- 11:15 盤點（在 `e0e6b3d` 11:19 push 之前，只讀）：560011 個檔、65 個 reparse point，65 個的目標都在 M8 工作樹內。完整清單另存 M9 SDD `step0/m8-reparse.txt`（65 行，SHA-256 `a7361abb30f80901ea66812f136ebaa6e6ffaed041fe33a8f08094495e4c7afb`）。依路徑分兩類：
  - 39 個在 `.superpowers/verification/run-all-*/m6-oracle-selftest/fixtures/path-guards/` 底下（13 個 run-all root，各有 `ancestor`、`dangling`、`linked\world`），是 M6 oracle SelfTest 的 path-guard fixture；
  - 26 個在 `.superpowers/sdd/2026-10-24-m6-universe-generation/task-01/full-owned-root-*/` 底下（13 個 root，各有 `reject-run-junction\project\run`、`reject-project-ancestor-junction\project\alias`）。
- 以下兩步在 push 之後執行。11:19 刪除前核對：
  - 沒有 `java` 程序，也沒有程序的命令列包含該路徑；
  - 2696 個 `session.lock` 都能獨占開啟；
  - 路徑 canonical，本身不是 reparse point。
- 刪除（11:22 完成）：
  1. 以 `[IO.Directory]::Delete(path,$false)` 只解除 65 個 junction 本身（65／65）；
  2. 再 `Remove-Item -Recurse -Force`，連同第 1 步共 130 秒；
  3. 讀回路徑不存在；`git worktree prune` 之後，`git worktree list` 不再列出它。
- 分支 `codex/m8-continuous-travel` 在本機與 origin 保留，都是 `e0e6b3d`。
- M8 的 SDD ledger、報告與驗證 root 已不存在，以 M8 note 的文字紀錄取代。
- 對話暫存檔是使用者勾選要刪的項目之一，要等本對話的背景工作都結束才清。本筆寫成時還沒清，之後由文件記錄。
- 和選項說明的差異：選項說明寫「再 git worktree remove 並 prune」。實際沒有執行 `git worktree remove`，而是先只解除 reparse point 本身，再 `Remove-Item`，最後 `git worktree prune`。這是 controller 的決定（不是使用者裁示），理由是避免遞迴刪除時穿過 junction：M6 退役時遇過指向使用者目錄的 junction fixture。結果相同，都是工作樹已移除並 prune。

### Step0 的文件變更

- 新增本檔。
- AGENTS：
  - 「正確工作區」：加 M9 工作樹，M8 工作樹那一點補記刪除結果；
  - 「M8 整合與工作樹退役專屬裁示」：加「之後」一點，指向本檔的刪除結果，並記 main 前進到 `e0e6b3d`；
  - 「目前接手入口」：加 M9 段，原本 12-10 的 M8 段標為歷史。
- 本檔也記了第 16 題與 Step0b 的盤點結果（「範圍裁示」節第 16 題、「下一步」第 2 點）。

### Step0 審查

- 一席文件審查：C0／I4／M9（M9 SDD `step0/review.md`）。4 項 Important 都是揭露或標註的缺口：
  - reparse point 的描述和完整清單不符；
  - 刪除做法和選項說明不同，沒有揭露；
  - 3 處 controller 的讀法與決定沒有標註；
  - 常駐規則⑥漏了收斂裁示第 0 條的限制句。
  
  沒有不實的事實。照錄原文 103 段字串逐字相符；CI、ls-remote、SHA-256、刪除數字與程式出處都以唯讀指令核過。
- fix1 後同席窄審：I-1～I-4、M-1～M-9 全部關閉。另查出 3 項 Minor：技術債處數、第 16 題題目內的節錄、第 16 題加入後幾處沒跟著更新。依執行節奏同輪修正，不再送複審。

### Step0 的同 SHA CI

- Step0 commit `52ef854eeb613de4761786cac0180dfa6599423b`（只改文件）已正常 push，`ls-remote` 讀回相同；main 仍是 `e0e6b3d`。
- run `48475460960`（push，`codex/m9-chamber-polish`）attempt 1 completed：Windows 10 個 job 全 success（`windows-native`、`m6-native`、`m7-validation (windows-latest, Windows)`、`m7-home-native` 六片與 aggregate）。依只以 Windows 驗證的規則採計為通過。
- Ubuntu：`m7-validation (ubuntu-latest, Ubuntu)` success；`build` failure，未採計、不修、不重跑。失敗的是 step「非 Windows M5 GameTest」：M5 既有案 `m5universeprojectiongametests.projection_invariant_cells_resist_breaking_placing_explosions_pistons_and_fluids` 沒有完成；之後的兩個 M6 step 跟著失敗：「Ubuntu M6 JUnit 與獨立 GameTest」是 `M6_SCOPE_MISMATCH（m5）expected=60 actual=60 缺 [] 多 []`，「確認 Ubuntu M6 精確集合與隔離」是 `M6_NATIVE_EXCLUSION_MISSING`。原件存 M9 SDD `step0/ci-48475460960/`。

## 範圍裁示（2026-12-10）

起點是使用者 2026-12-10 的原話（原文分兩行）：「main 可以快轉到 e0e6b3d比照之前處理方式」「下一個 milestone 要做什麼 你可以你確認範圍與優先序並完整描述整個進度與詳細玩法」。controller 先做唯讀研究，向使用者說明進度與玩法，之後以 AskUserQuestion 分四次提問；Step0b 盤點之後再問第五次（第 16 題），spec 初稿之後問第六次（第 17～19 題），Step0b 實作之後問第七次（第 20 題）；第 21 題是對話中的原話與確認（第八次）；第 22～36 題在第二個對話（第九次到第十二次）。

題目與選項由 controller 撰寫。下面照錄每一題的題目、使用者選的選項標籤與選項說明，以及未選的選項。原文另存 M9 SDD `user-m9-rulings-20261210.json`（gitignored，SHA-256 `718dd09e4f3ceabf974864c4e4d8851af64efb5776f2a51aed84736bf090443c`）。

M9 SDD（`.superpowers/sdd/2026-12-10-m9-chamber-polish/`，含本節各次提到的使用者裁示原文檔 `user-m9-*.md`、`user-m9-*.json`）隨 M9 工作樹在整合狀態文件 push 之後刪除（第十八次第 3 題），原文以本 note 照錄為準。第一～十三次照錄了題目、所選選項的說明與未選選項；第十四～十八次在各節末的「原文」小節照錄。

### 第一次（主軸、範圍、試玩版）

1. 主軸。
   - 題目：「M9（下一個 milestone）的主軸要做哪個？（M1～M8 已完成；候選是 M8 開工時延後的四項、試玩版與穩定性、地獄與終界也分平行世界、技術債整理）」
   - 使用者選：「M8 延後的四項（建議）」。
   - 選項說明：「停用與拆除權限、等待上限與狀態提示、原地重建艙、離線參與者。M8 開工時你指定放到下一個 milestone，對多人伺服器最有感。規模中～大。」
   - 未選：
     - 「試玩版與穩定性」：「產出可分享的試玩版、可重跑的 release 伺服器整趟測試、重驗 Iris／Sodium／資源包、量存檔寫入與開服時間、補 README。規模小、風險低。」
     - 「地獄與終界也分平行世界」：「每個宇宙有自己的地獄與終界（M6 時移出排程）。規模最大、風險最高，開工前還要細定很多玩法。」
     - 「技術債整理」：「拆核心狀態機、修跨午夜腳本限制、清重複測試。玩家幾乎無感，但之後每個功能都比較好做。」
2. 範圍。
   - 題目：「如果 M9 做「M8 延後的四項」，範圍要多大？四項是：停用與拆除權限、等待上限與狀態提示、原地重建艙、離線參與者（最大、最險：要設計每位玩家的返還責任與重連狀態）。」
   - 使用者選：「先做三項，離線參與者另開（建議）」。
   - 選項說明：「M9 做權限、等待上限與提示、原地重建；離線參與者留到下一個 milestone。比照 M8「範圍小、較快合併」。」
   - 未選：
     - 「四項一次做完」：「四項都在 M9 做；工期較長，離線參與者會牽動返還與存檔的核心流程。」
     - 「主軸不是四項，這題不適用」：「第一題選了別的主軸時選這個。」
3. 試玩版。
   - 題目：「要不要在 M9 收尾時順便產出試玩版（release JAR＋玩法說明，可給朋友或自己在正式世界前先玩）？」
   - 使用者選：「M9 收尾時一起出（建議）」。
   - 選項說明：「M9 合併 main 前，用最終版本打包 release JAR 與說明，放在 repo 外的資料夾（比照 M6 的 QC-test-builds）。」
   - 未選：
     - 「現在就先出一版 M8 試玩版」：「M9 開工前先用目前 main 打包一份，讓你先玩 M8；M9 收尾再出一版。」
     - 「先不出」：「之後要時再說。」

### 第二次（外觀）

使用者追加的原話：「還有可以規劃量子倉造型(之前提出還沒改過) @docs/mc量子盒構造1.png 到 @docs/mc量子盒構造4.png 參考」。

背景：M7 範圍裁示第 10 題，使用者曾選「這兩個 milestone 不改外觀（建議）」，選項說明寫「完整外觀改版另外開 milestone」（M7 note「範圍裁示」節的「10. 外觀」）。

4. 放在哪個 milestone。
   - 題目：「量子艙外觀改版（參考 docs/mc量子盒構造1～4.png；目前門板與控制器只用原版材質拼成）要放在哪個 milestone？M9 已定做「停用與拆除權限、等待上限與狀態提示、原地重建艙」並在收尾出試玩版。」
   - 使用者選：「併入 M9（建議）」。
   - 選項說明：「外觀和三項玩法互不依賴，狀態燈又和「狀態提示」互補；M9 收尾的試玩版就是新外觀。M9 會變大一些（多一組材質、模型與截圖驗收）。」
   - 未選：「M9 之後另開 M10」：「M9 維持三項、較快合併；外觀在 M10 單獨做，試玩版先是舊外觀。」
5. 程度。
   - 題目：「外觀改版要做到什麼程度？（艙的結構 7×7×7、1 格基岩外殼是所有旅程規則與舊存檔的基礎）」
   - 使用者選：「門板＋控制器＋狀態燈，結構不變（建議）」。
   - 選項說明：「門板 25 格拼成紫色十字發光大圖（回家門仍看得出不同）、控制器發光青色、旁邊狀態燈依艙的狀態變色（含 Dead Chamber 的外觀）。基岩外殼與尺寸不變，舊艙自動換新外觀。」
   - 未選：
     - 「上一項＋裝飾方塊」：「再加一組只供裝飾的方塊（核心光柱、發光地板磚、機台），由玩家自己擺進艙內，不影響旅程規則；要留空間給人站。工作量約多一倍。」
     - 「照概念圖改結構」：「加厚牆、內建紅石與裝置。要改結構判定、保護、投影與舊存檔相容，規模接近一個完整 milestone，不建議。」
6. 材質。
   - 題目：「新外觀的像素材質圖（16×16）由誰做？」
   - 使用者選：「Claude 依概念圖畫，你看截圖再調（建議）」。
   - 選項說明：「我用概念圖的配色與構圖畫像素材質，在測試世界截圖給你看，你說哪裡要改再改。風格以概念圖為準，但沒辦法完全一樣。」
   - 未選：「你提供材質圖檔」：「你給 16×16 的 PNG（或可以縮圖的圖），我負責接到方塊模型。」
7. 發光。
   - 題目：「發光效果用哪種做法？（概念圖的紫色／青色線條看起來在發光）」
   - 使用者選：「明亮材質＋方塊發光（建議）」。
   - 選項說明：「用亮色材質，再讓門板中心與控制器發出光照（照亮周圍）。原版做法，開光影包（Iris）、Sodium 都穩定；夜裡看起來是亮的，但不會有真正的自發光光暈。」
   - 未選：「真正的自發光」：「門板線條在暗處也全亮（不受環境光影響），較像概念圖。要用 Fabric 的渲染介面，在 Sodium／Iris 下要另外驗證，有相容性風險。」

### 第三次（玩法細節）

提問前，controller 派一位研究員唯讀盤點三項玩法與外觀的現況與做法。研究稿存在 M9 SDD `research/m9-design-options.md`（SHA-256 `b92f917a305e38c666fcd4902a93add1a555ee1457e20fcddf5c47701639b7db`），controller 對照程式抽查了 6 點，都相符。研究前的進度與玩法盤點另存 `research/next-milestone-research.md`（SHA-256 `eeb942674b3d88bd9cb8e76c7f53f14402e0b35253b425e462e83fb60bbf2935`）。

8. 停用與拆除權限。
   - 題目：「M9「停用與拆除權限」：現在任何玩家都能蹲下空手右鍵停用別人的原艙（停用後，那座艙在其他宇宙的人就回不了家）；拆除只要求創造模式＋已斷電；艙也沒有記錄擁有者。要怎麼限制？」
   - 使用者沒有選列出的選項，以 Other 回答，原文：「艙不計入誰蓋的權限可以文件保留未來更改時候知道」。controller 接著以第 12 題確認讀法。
   - 未選：
     - 「擁有者＋OP（建議）」：「放 Controller 的人記為擁有者；只有擁有者、OP、單人世界的主機能停用、啟用、拆除。M9 之前已登記的艙沒有擁有者，只有 OP 和單人主機能管。代價：艙的登記資料多一個欄位，存檔不能再用 M8 版開（M7 起本來就不能降版）。限制：沒有生存配方，幫人蓋艙的管理員會成為擁有者，M9 不做轉移。」
     - 「只有 OP」：「單人主機一律可。不記擁有者、不改存檔；伺服器上一般玩家連自己的艙也不能停用，要找管理員（停用也是解除永久封存的第一步）。」
     - 「擁有者＋OP，只管停用」：「同建議項，但拆除維持「創造模式＋已斷電」、不檢查擁有者。差別只在全員創造模式的伺服器。」
     - 「維持現狀」：「不改程式，README 的已知限制照留。」
9. 等待上限。
   - 題目：「M9「等待上限」：目的地準備階段（玩家已回到出發艙、門口是量子膜、比較器 11）目前沒有上限，也沒有任何提示，原因只寫在伺服器 log。其實玩家可以關門取消，只是沒有人告訴他。要怎麼處理？」
   - 使用者選：「5 分鐘上限，逾時取消（建議）」。
   - 選項說明：「超過 5 分鐘自動結束這趟，提示「目的地準備逾時，這趟已取消」，門恢復一般開門；要再出發得重新關門，和自己關門取消一樣。等待時也會提示在等什麼、可以關門取消。代價：從投影艙出發的那種旅程要改 M7 的保護檔 HomeClosure，並新增一個結案原因（M8 原本規定不加），存檔不能再用 M8 版開。plan 寫好後會再請你確認改法。」
   - 未選：
     - 「不設上限，只加提示」：「不改結案流程、不碰保護檔；玩家知道在等什麼、可以關門取消。等於把範圍裡的「等待上限」縮掉。」
     - 「5 分鐘上限，逾時封存」：「逾時顯示「已封存」，重新進艙才會再試。代價同建議項，還要另加封存原因；「封存」對玩家比「取消」嚇人，而且等待多半是暫時的。」
10. 出發被拒的提示。
    - 題目：「M9「狀態提示」的另一種情況：出發條件都齊，最後一步卻被系統拒絕（例如有參與者還在另一趟旅程、走廊容量已滿、/reload 進行中、存檔不在 Windows 本機 NTFS）。這時比較器停在 7，看起來像正要出發，但沒有任何文字。要做到哪裡？」
    - 使用者選：「被拒時提示（建議）」。
    - 選項說明：「被拒時，在艙內參與者的畫面下方顯示原因，例如「有參與者還在另一趟旅程中」「走廊容量已滿，稍後再試」，同一原因約每 10 秒重送一次。只讀狀態、不改出發邏輯；M9 spec 會改寫 M8 的提示表。」
    - 未選：
      - 「被拒提示＋另三種等待」：「另外加三種等待：兩次 /reload 重疊後新宇宙一直等到重開服、回程檢查無限退避、收尾時當站投影艙不完整讓整座艙一直忙碌。要改兩個 M7 保護檔，範圍明顯變大。」
      - 「被拒維持現狀」：「維持比較器 7、沒有文字，README 的已知限制照留。」
11. 原地重建。
    - 題目：「M9「原地重建」：拆掉原艙後在同位置重蓋，新艙會拿到新身分。舊艙去過的宇宙都留著它的投影外殼（Dead Chamber）；新艙抽到這些宇宙時（候選權重約 20%），一定會撞到舊外殼，整座艙永久封存。伺服器 log 的解除說明甚至建議原地重建。要怎麼改？」
    - 使用者選：「新艙接管舊外殼（建議）」。
    - 選項說明：「到了舊外殼，它就變成新艙在那個宇宙的投影艙，可以再出發、回家。艙內東西保留；有人站在裡面就等他離開（照修復規則，不會壓死人）。只接管原艙已拆除、沒有進行中旅程的舊外殼。代價：投影紀錄檔升版，存檔不能再用 M8 版開；不碰保護檔。」
    - 未選：
      - 「新艙不抽那些宇宙」：「永遠不會撞到。但只有一座艙的存檔，重建後幾乎所有已知宇宙都抽不到，大多會變成去新宇宙。要改候選推導（M4／M8 的核心）。」
      - 「算同一座艙」：「沿用舊身分，舊投影全部恢復。但拆除多半是為了解除永久封存，舊封存會一起帶回來，得另外把封存紀錄移出 journal；要改保護檔，也要改設計文件的 Dead Chamber 規則。風險最高。」
      - 「維持封存，只加警告」：「重建時警告「這裡曾有量子艙」，封存訊息講清楚原因；問題本身不解決。」

### 第四次（權限確認、外觀細節、常駐規則）

12. 權限的讀法。
    - 題目：「權限那題你回答「艙不計入誰蓋的權限可以文件保留未來更改時候知道」。我的讀法：不記錄誰蓋的艙，M9 不加權限限制，維持任何人都能停用；這次查到的現況、做法與代價寫進文件，留給以後要改時參考。這樣對嗎？」
    - 使用者選：「對，M9 不做權限」。
    - 選項說明：「M9 只做等待上限與提示、原地重建、外觀。「任何人都能停用別人的原艙」「全員創造的伺服器任何人都能拆已斷電的艙」留在 README 已知限制；權限的現況、選項與代價寫進 M9 note。」
    - 未選：「不記誰蓋的，只限 OP」：「不記擁有者、不改存檔；只有 OP 和單人世界的主機能停用、啟用、拆除。伺服器上一般玩家要找管理員才能停用。」
13. 門板大圖。
    - 題目：「外觀：門板 25 格要拼成一整面紫色十字圖，每一格得知道自己在 5×5 的哪個位置。有兩種做法；另外，走廊兩側的門（每 8 格一扇）要不要也拼圖？」
    - 使用者選：「伺服器記位置，走廊不拼（建議）」。
    - 選項說明：「開關門、接上電或投影修復時，伺服器把位置寫進方塊；新蓋的艙第一次開關門或接上電後拼出十字，舊艙和投影艙會自動補上。沿用一般模型，光影／Sodium 風險最低。走廊門維持單格面板、不發光，換頁不多光源。client 與 server 要同版（本來就要）。」
    - 未選：
      - 「伺服器記位置，走廊也拼」：「走廊門也拼十字（回家門用青色版）；要改走廊幾何與它的固定測試，每頁多數百個光源，要量換頁耗時。」
      - 「客戶端依鄰格自動拼」：「不改方塊狀態與存檔，任何門板（含走廊、還沒接電的艙）立刻拼好；但要新增自訂渲染模型（新的渲染路徑），光影與 Sodium 相容要另外人工驗。」
14. 狀態燈。
    - 題目：「狀態燈：基岩外殼不動，所以燈畫在控制器方塊自己的正面（例如左右兩條燈），依艙的狀態變色。控制器依燈號發光（熄滅時不發光）；門板的十字用明亮材質，關著且已拼好的門給中等亮度，截圖後你可以再調。燈要分幾種？」
    - 使用者選：「6 種（建議）」。
    - 選項說明：「熄滅（沒電／停用／結構不完整）、待機、就緒、旅程中、通道開、Dead Chamber。和比較器一一對應，只多分出 Dead Chamber。」
    - 未選：
      - 「7 種（加永久封存）」：「再加「永久封存」（目前和旅程中都是比較器 11），要多讀一次旅程紀錄。」
      - 「4 種」：「熄滅、待機、忙碌（就緒＋旅程中）、通道開；最簡單，看不出 Dead Chamber。」
15. 常駐規則。
    - 題目：「M8 的常駐規則要不要沿用到 M9？包括：只以 Windows 驗證、AccessDenied 與熔岩偶發的重跑規則、CI 單一 job 重跑一次、完整回歸變慢逾時重跑一次、push 避開 06:45～08:00；改 spec、縮小驗收、放寬時限、加 CI 段、改 M7 保護檔（T4 檔）都要先問你。另外「完整回歸不得跨午夜」是因為有一支驗證腳本只讀當天的 log，我建議 M9 開工時順便修掉。」
    - 使用者選：「全部沿用，開工時修跨午夜（建議）」。
    - 選項說明：「照 M8 的做法。開工第一步只改那支腳本，經一席審查；修好、也有跨日的正例之後，取消午夜限制，夜間回歸就不用再卡時間。」
    - 未選：
      - 「全部沿用，不修」：「維持「完整回歸不得跨午夜」，每次啟動前核對時間。」
      - 「逐條重新確認」：「我把每一條列出來，由你逐條決定。」

### 第五次（跨午夜修正的範圍）

Step0b 的唯讀盤點（M9 SDD `step0b/inventory.md`）發現，跨午夜會誤判的地方不只第 15 題說的那一支腳本，controller 因此再問一題。原文另存 M9 SDD `user-m9-ruling-q16-20261210.json`（SHA-256 `f7d87a486256df6902651aebc8e62dc47354374de546f8b87d804e1c53d48c68`）。

16. 跨午夜修正的範圍。
    - 題目：「跨午夜修正的範圍：你選了「開工第一步只改那支腳本，修好後取消午夜限制」。盤點後發現，完整回歸跨過本機午夜時會誤判失敗的地方有 3 處，不只一支：M7 GameTest 的檢查（m7-ci-gametest.ps1，已發生過）、M4 recovery 的一個故障 phase（m4-recovery-probe.ps1，讀單一 latest.log，要求錯誤恰好兩則），以及完整回歸 summary 重讀同一份 log（run-all.ps1）。另外 5 處跨午夜時檢查只會變弱、不會誤判。只改第一支的話，午夜限制還不能取消。要怎麼做？」
    - 題目開頭「你選了「開工第一步只改那支腳本，修好後取消午夜限制」」是 controller 對第 15 題選項說明的節錄改寫，不是原文；原文見第 15 題，其中還有「也有跨日的正例」。
    - 使用者選：「改三支，取消午夜限制（建議）」。
    - 選項說明：「改 m7-ci-gametest.ps1、m4-recovery-probe.ps1、run-all.ps1，再加 gates.ps1 一行（消掉一處變弱）。沿用既有讀輪替檔的做法，只改驗證腳本，不碰遊戲程式。一席審查，加上合成的跨日正例與負控。修好之後取消「完整回歸不得跨午夜」。剩下 4 處變弱在測試 fixture 與 CI workflow，風險低，列為已知限制。」
    - 未選：
      - 「只改那一支，限制照舊」：「照原選項只修 m7-ci-gametest.ps1，避免再發生那種誤判；M4 那處仍可能誤判，所以「完整回歸不得跨午夜」繼續生效，每次啟動前照舊核時間。」
      - 「先不修」：「維持現狀，午夜限制照舊；M9 直接進規格。」

### 第六次（spec 初稿之後的三題）

binding spec v1.0 初稿（M9 SDD 起草報告 `spec/draft-report.md`）把兩處寫成起草者的讀法（都改變了所選選項說明的字面意思），另把一處列為待裁示的新玩法問題，controller 因此再問三題。原文另存 M9 SDD `user-m9-ruling-q17-19-20261210.json`（SHA-256 `9bd31f2dc054f94d5c43af2502b147d33191554d1e3cac71442bb8bf07e2f2c3`）。

17. 部分重疊。
    - 題目：「原地重建的補充情況：你選了「新艙接管舊外殼」。如果新艙不是蓋在原位置、原朝向（例如往旁邊移了一格，或轉了方向），它在舊宇宙的投影只會和舊外殼部分重疊，沒辦法整座接管。這時要怎麼辦？」
    - 使用者選：「照舊封存，說明要原位重建（建議）」。
    - 選項說明：「這趟照現在的規則進入永久封存，不覆寫舊外殼；README 與伺服器的解除提示寫明「要原地重建，請用同一位置、同一朝向」。不新增結案原因，也不再多碰保護檔。」
    - 未選：
      - 「這趟取消，不封存」：「撞到部分重疊的舊外殼時，這趟取消、門恢復一般開門，之後再出發還可能抽到別的宇宙。要再加一個結案原因，一般門旅程還要另改 HomeClosure。」
      - 「覆寫舊外殼」：「直接蓋掉部分重疊的舊外殼。違反 M5 起「不覆寫別座艙投影」的規則，舊外殼裡的東西會被清掉，不建議。」
18. 接管條件。
    - 題目：「接管的條件是「只接管原艙已拆除、沒有進行中旅程的舊外殼」。起草時遇到一個字面問題：最常見的情境是舊艙的旅程永久封存，管理員停用、斷電、拆掉之後重建。這時舊艙那趟封存的紀錄，依 M7 的規則會永遠留著（不刪除）。如果它算「進行中旅程」，這種情境就永遠不能接管。怎麼算？」
    - 使用者選：「封存的舊紀錄不算（建議）」。
    - 選項說明：「已確認的永久封存紀錄不算進行中；只要舊艙沒有其他還在跑的旅程，就可以接管。還在跑的旅程（例如有人在走廊或通道）仍要等它結束，這段等待算在 5 分鐘上限內。」
    - 未選：「照字面，任何紀錄都算」：「舊艙只要留有任何旅程紀錄就不接管，照舊永久封存；解封後重建的艙仍會撞到。」
19. 艙內有人。
    - 題目：「接管舊外殼時，你選的說明是「艙內東西保留；有人站在裡面就等他離開（照修復規則，不會壓死人）」。現有的修復規則只在「要修的那幾格（外殼、Controller、門）上有人」時等待；站在艙內空間的人不擋，也不會受傷。困在舊外殼裡的人，正是在等接管才能回家。要照哪一種？」
    - 使用者選：「照修復規則（建議）」。
    - 選項說明：「只有站在要修的外殼、Controller、門的格子上的人會讓接管等待；站在艙內的人不受影響，接管之後就能用這座投影艙回到新原艙。」
    - 未選：「艙內有人就等到沒人」：「只要舊外殼裡有人就不接管、一直等（算在 5 分鐘上限內，逾時就取消這趟）。困在裡面的人會擋住接管，自己也回不了家，除非先走出去。」

### 第七次（Step0b 的第 5 個檔）

Step0b 實作者改完四支腳本之後回報：`ci-rule-check.ps1:107` 建 M7 fixture 的複製清單少了 `gate-evidence.ps1`，超出第 16 題列的檔案，controller 因此再問一題。原文另存 M9 SDD `user-m9-ruling-q20-20261210.json`（SHA-256 `c463256c55895a6c954801a3cd7ee1d8598b520eb576647901f2f6d9639dec77`）。

20. 第 5 個檔。
    - 題目：「跨午夜修正：你選了「改三支（m7-ci-gametest、m4-recovery-probe、run-all）加 gates.ps1 一行」。四支都改好並驗過了（自測、變異檢查、新跑的 M7 段與重放、M4 與 M6 實跑都通過）。但改完後發現第 5 個檔也要動一個字：ci-rule-check.ps1 建立 M7 測試用複本時，複製清單少了新用到的 gate-evidence.ps1，那個複本會在載入時失敗。完整回歸與 CI 不跑這條，但 M7 時各 task 結案用過它。要不要改？」
    - 使用者選：「允許改這一行（建議）」。
    - 選項說明：「在 ci-rule-check.ps1:107 的複製清單加上 'gate-evidence.ps1' 一個字串，不改任何判定；5 個檔一起提交、一席審查。讓既有的 M7 測試用複本繼續可用。」
    - 未選：「不改，列為已知限制」：「只提交原本的 4 個檔；M7 測試用複本之後會載入失敗，寫進技術債表。」

### 第八次（生存配方與玩家可見狀態機；使用者原話，不是選項題）

原文另存 M9 SDD `user-m9-ruling-q21-20261210.json`（SHA-256 `af8a7465d91d867871dad2cd019a1bee3e587261fde8ddd7288af0d060b7fbeb`，含使用者三句原話與 controller 兩則回覆的全文）。

21. 生存配方與玩家可見狀態機。
    - 使用者問：「現在玩法是足夠完善」。
    - controller 的回覆裡列了 M9 做完後仍不足的地方，第 1 項是：門板與 Controller 沒有任何合成配方，只能從創造模式的物品欄拿，純生存的玩家要有人用創造模式或指令幫忙才蓋得出艙；藥水有釀造配方（讀碼：`src/main/resources` 沒有 recipe 檔；`ModPotions.registerBrewingRecipe`）。回覆另問要不要把這項放進 M9。
    - 使用者原話：「好，把第 1 項（生存配方）也放進 M9，感覺沒有嚴謹定義細節遊玩會有很多隱式狀態機」。
    - controller 回覆的讀法（下面照錄）：

    > 你說「沒有嚴謹定義細節，遊玩會有很多隱式狀態機」，我的讀法是：M9 spec 要把玩家看得到的狀態明確寫出來。具體做法是加一節「玩家可見狀態機」，內容包括：
    > - 原艙、投影艙、Dead Chamber 和一趟旅程各有哪些狀態；
    > - 狀態之間在什麼條件下轉移；
    > - 每個狀態下，玩家看到的燈號、比較器值和提示字句。
    >
    > M9 新增的逾時、被拒、接管、燈號都要放進去。生存配方的取得流程也要定義清楚。這個讀法我會寫進交接，請新對話開工時先跟你確認。

    - 使用者原話：「對，就照這個讀法，完成後給我提示詞」。所以上面的讀法是使用者確認過的裁示；讀法最後一句「請新對話開工時先跟你確認」已經不需要。
    - 之後要做的事（controller 的安排，不是使用者裁示）：
      - 生存配方：門板（`quantum_bulkhead`）與 Controller（`chamber_controller`）要有生存模式的取得方式。目前沒有定的有：材料、數量、要不要特殊材料或進度門檻，以及一座艙要 25 塊門板加 1 個 Controller 的總成本。新對話先研究現況與選項，再用選項題問使用者。
      - 玩家可見狀態機：binding spec 加一節，內容照上面的讀法；燈號、比較器值與提示字句要和這一節互相對得上。

### 第九次（外殼合金與回家等待；第二個對話）

第 22、23 題是使用者原話，不是選項題；第 24 題是選項題，題目與選項由 controller 撰寫。原文另存 M9 SDD `user-m9-ruling-q22-20261210.json`、`user-m9-ruling-q23-20261210.json`、`user-m9-ruling-q24-20261210.json`。

22. 外殼材質。
    - 起因（controller 回報的要點，不是逐字原文）：原艙外殼要用原版基岩（`WorldChamberBlockView.java:19`），一座艙約要 192 塊，生存模式拿不到；所以只給門板和 Controller 配方，純生存玩家還是蓋不出艙；這兩種方塊的硬度和基岩一樣，生存挖不動，放錯了也收不回。
    - 使用者原話：「原艙外殼可以比造你之前建立的原創方塊，你可以理解盒子外層是一種主動適應的合金，用來抵消外界對內部的任何接觸影響來達到量子疊加」。
    - controller 回覆的讀法：原艙外殼改成新的原創方塊（主動適應的合金），和門板、Controller 一樣是本 mod 自己的方塊，生存模式拿得到；這取代第 5 題「基岩外殼不變」裡外殼材質的部分；艙的大小 7×7×7、形狀、門板與 Controller 的位置都不變。回覆另列了五項待問的細節（見第 23 題的 controller 原問）。
23. 外殼的細節。
    - controller 原問的五項：「1. 已經用基岩蓋好的舊艙，要繼續有效、還是要轉換成合金。」「2. 投影艙（穿越後在對面宇宙出現的那座）的外殼，要維持基岩，還是也改成合金。」「3. 生存模式下什麼時候挖得動。初步想法是：只有沒通電、沒在使用中的原艙才挖得動，挖了會掉回方塊；投影艙一律挖不動。」「4. 合金、門板、Controller 的配方，以及蓋一座艙的總成本。」「5. 「回原艙 A」的等待要不要也有 5 分鐘上限（規格席 I-1）。」
    - 使用者原話（原文分五行）：「對，照這個讀法繼續」「已經用基岩蓋好的舊艙要轉換成合金而且造型也有指示要改」「投影艙（穿越後在對面宇宙出現的那座）的外殼，也改成合金造型你可以科幻一點」「生存模式下什麼時候挖得動。只有沒通電、沒在使用中的原艙才挖得動，挖了會掉回方塊；投影艙一律挖不動。」「回原艙的等待 5 分鐘上限忘記是甚麼意思了」。
    - controller 的讀法：第 22 題的讀法經使用者確認；舊的基岩外殼原艙轉換成合金，外觀照概念圖改；投影艙外殼也改成合金，造型可以更科幻；只有沒通電、沒在使用中的原艙挖得動、掉回方塊，投影艙一律挖不動。第 4 項（配方與成本）研究後再問；第 5 項 controller 以白話重述後另問（第 24 題）。
24. 回原艙的等待。
    - 題目：「回原艙的等待要怎麼處理？情境：你在別的宇宙（投影艙 B）選了走廊的回家門之後，會先回到 B 艙裡，門口變成量子膜，系統在背景確認原艙 A 能不能回（A 那一帶要能載入、A 要通電而且完好、存檔都已確認）。平常很快就好；但如果 A 一直確認不了，玩家就一直站在 B 艙裡等，比較器停在 11，畫面上沒有任何說明。其實關門就能取消，只是沒人告訴你。另外兩種出發（從原艙出發、從投影艙去新宇宙），你已經選了「5 分鐘上限，逾時取消」再加等待提示。」
    - 使用者選：「只加提示，不設上限（建議）」。
    - 選項說明：「等待時在畫面下方提示在等什麼，並告訴你「關門可以取消」；不會自動取消，A 一恢復就照常回家。初步判斷不用為這一項改 M7 的保護檔（spec 會核實）。代價：A 若長時間確認不了，要玩家自己關門取消。」
    - 未選：
      - 「提示＋5 分鐘上限，比照出發」：「同上加提示；超過 5 分鐘自動取消這趟回家，提示「回家準備逾時，這趟已取消」，門恢復一般開門，要回家得重新關門、再選一次回家門。三種旅程規則一致。代價：M7 的保護檔 HomeClosure 要再多改一種收尾，存檔多一種結案原因，測試也多一些。」
      - 「維持現狀」：「不加上限也不加提示，和 spec 初稿一樣。玩家不會知道可以關門取消。」

### 第十次（生存配方；第二個對話）

依研究稿 M9 SDD `research/m9-survival-options.md` 第 11、15 節出題，一次三題，題目與選項由 controller 撰寫。原文另存 M9 SDD `user-m9-ruling-q25-27-20261210.json`。

25. 配方成本。
    - 題目：「生存配方要多貴？外殼改成合金之後，一座量子艙要 192 塊合金外殼、25 塊艙門、1 個控制器（艙門與控制器的配方也用合金）。三組都是原版材料、工作台 3×3 合成。參考：出發要喝的量子態藥水本來就要回響碎片（古城）與地獄疹瘩。」
    - 題目裡的「地獄疹瘩」是 controller 打錯字，原意是「地獄疙瘩」；照錄原文。
    - 使用者選：「中等：鐵、黑曜石、紫水晶（建議）」。
    - 選項說明：「合金＝4 鐵錠＋4 黑曜石＋1 紫水晶碎片，一次 8 塊；艙門＝4 合金＋4 紫水晶碎片＋1 終界珍珠，一次 5 塊；控制器要終界之眼、2 片回響碎片、比較器與紅石方塊。一座艙約 108 鐵錠、108 黑曜石、47 紫水晶碎片、6 終界珍珠、2 回響碎片。要去過地獄和古城，和藥水同一個進度；量大但都可再生。」
    - 未選：
      - 「便宜：銅與紫水晶」：「合金＝8 銅錠＋1 紫水晶碎片，一次 8 塊；艙門用玻璃與紅石；控制器用紅石與比較器。一座艙約 216 銅錠、28 紫水晶碎片、20 玻璃、8 紅石粉、1 比較器。開局不久就蓋得出來，但要穿越還是得先做出藥水。」
      - 「昂貴：哭泣黑曜石、獄髓、地獄之星」：「合金用哭泣黑曜石、紫水晶與獄髓碎片；艙門用遮光玻璃與終界之眼；控制器要 1 顆地獄之星與 4 片回響碎片。一座艙約 108 哭泣黑曜石、148 紫水晶碎片、27 獄髓碎片、4 回響碎片、1 地獄之星。要打凋零、挖遠古遺骸，終盤才蓋得出來。」
26. 配方書。
    - 題目：「要不要用遊戲進度限制什麼時候能做量子艙的方塊？原版的配方任何人隨時都能合成，「進度」通常只決定配方書什麼時候顯示那個配方。」
    - 使用者選：「不擋合成，拿到材料時顯示（建議）」。
    - 選項說明：「原版做法：配方隨時都能用，配方書在你第一次拿到關鍵材料（例如紫水晶碎片、合金）時才出現對應的配方。工作量最小。」
    - 未選：
      - 「另加「量子艙」成就分頁」：「同上，再加一個成就分頁：拿到回響碎片、做出合金、蓋好第一座艙、第一次穿越各有一個成就。只當提示與成就感，不擋合成；多一點工作量（成就、字句、圖示）。」
      - 「真的擋住合成」：「沒達成進度就做不出來。要改合成規則，或開全伺服器的「限制合成」設定；後者會影響所有原版配方，不建議。」
27. 別人拆艙。
    - 題目：「別人拆你的艙怎麼辦？你在上一題定了「只有沒通電、沒在使用中的原艙才挖得動，挖了掉回方塊」；M9 又不做權限（第 12 題）。所以多人伺服器上，任何人都能拆走別人沒通電、閒置的艙並拿走方塊（也可以先拆掉紅石電源再挖），那座艙在其他宇宙的投影會變成 Dead Chamber（不能再用）。單人世界不受影響。」題目裡的「上一題」指第 23 題。
    - 使用者選：「接受，寫進已知限制（建議）」。
    - 選項說明：「維持第 12 題「M9 不做權限」，README 的已知限制寫清楚這件事；多人伺服器要防，只能靠伺服器自己的保護外掛或規則。權限留給以後。」
    - 未選：「只有 OP 與單人主機能拆」：「不記錄誰蓋的、不改存檔；伺服器上一般玩家挖不動艙的方塊，要找管理員拆；單人世界不受影響。代價：一般玩家放錯了也要找管理員；停用艙仍然是任何人都能做（第 12 題）。」

### 第十一次（外殼燈條與投影樣子；第二個對話）

起因：spec v1.1 起草者以技術理由排除依位置的外殼裝飾（spec [D-35]）。controller 判斷門板的十字拼圖本來就用同一種做法，所以這是看得見的範圍取捨，不是做不到，應由使用者決定；投影艙的樣子一併問。一次兩題，題目與選項由 controller 撰寫。原文另存 M9 SDD `user-m9-ruling-q28-29-20261210.json`。

28. 外殼燈條。
    - 題目：「概念圖（docs/mc量子盒構造1、2.png）上，控制器左右兩格外殼各有一條紫色燈條，門框旁也有燈條與角落燈點。外殼改成合金之後，這些「依位置不同的外殼裝飾」要做嗎？（艙內的光柱、機台在第 5 題已定不做，不在這題範圍。）」
    - 使用者選：「只做控制器兩側燈條（建議）」。
    - 選項說明：「控制器左右各 1 格合金畫紫色燈條，其餘外殼是同一種合金。做法和門板拼十字一樣：伺服器把「這格是燈條」寫進方塊，舊艙轉換、投影修補時一起寫。每座艙只多 2 格，工作量小～中。」
    - 未選：
      - 「燈條、門框燈條與角落燈點都做」：「照概念圖把控制器兩側、門框旁、角落的裝飾都畫上。做法同上，但要寫位置的格數與材質種類多很多，轉換與投影寫入的測試也跟著變多，工作量中～大。」
      - 「都不做，外殼全部同一種樣子」：「外殼 192 格都是同一種合金，外觀重點只在門板十字與控制器；最簡單。」
29. 投影樣子。
    - 題目：「投影艙（穿越後在對面宇宙出現的那座）的外殼你說「也改成合金造型你可以科幻一點」。投影艙要和原艙同一種樣子，還是另一種更科幻、一眼就看得出是投影的樣子？」
    - 使用者選：「和原艙同一種，合金本身畫得科幻（建議）」。
    - 選項說明：「原艙與投影艙都用同一種合金，合金材質照概念圖的深色金屬加科幻細節來畫。最簡單；截圖確認時你要另一種樣子，可以再改。」
    - 未選：「投影艙另一種樣子」：「投影艙外殼用另一種材質（例如帶發光線條、半透明感），一眼看得出是投影。投影外殼本來就挖不動，所以這種樣子不會變成玩家拿得到的方塊。工作量小～中（多一組材質，投影寫入的目標改成這種）。」

### 第十二次（plan 第 7 節；第二個對話）

起因：plan 兩席窄審清零之後，依使用者原話「plan 審查清零就直接問我，趕快進入實作」，controller 把 plan 第 7 節的七題分兩次（4＋3 題）以 AskUserQuestion 提問，題目與選項由 controller 依 plan 撰寫；第 33 題依技術席 F1-M6 併入本機上限，第 34 題選項 1 的說明依規格席 F-M3 更正。七題都選建議項；第 30～33 題在 2026-12-10 18:00、第 34～36 題在 18:02 作答（台北時間，依對話紀錄的時間戳；SDD 原件第一版誤寫成「18:4x」，已更正）。題目、所選與未選選項的說明全文另存 M9 SDD `user-m9-ruling-q30-36-20261210.json`；下面照錄題目與所選選項。

30. 保護檔 `HomeClosure` 的改法（plan Q1）。
    - 題目：「保護檔 HomeClosure 的改法：「保護檔」是 M7 指定改之前一定要先問你的檔。「準備 5 分鐘逾時取消」用在從投影艙經一般門出發的旅程時，要改其中的 HomeClosure（負責這種旅程結束時的收尾）。你第 9 題已預告會再確認改法。改法只有四處：①新增一個判斷，只對「一般門、目的地是另一個宇宙、正在準備、全員已回到出發艙」的旅程在逾時那一刻判定可以結束（回原艙的旅程一律不會）；②新增一個入口，寫下新的結束原因「準備逾時」，之後走 M7 已驗過的收尾（上鎖、門改一般開門、存檔、留收據）；③結束提示加「目的地準備逾時，這趟已取消」；④檔頭說明的入口清單補一筆（只改註解）。其他部分一律不動。同意嗎？」
    - 使用者選：「同意照這四處修改（建議）」。選項說明：「逾時取消和參與者自己關門取消走同一套已驗過的收尾，改動集中在新增的四處。」
    - 未選：「一般門旅程只提示、不設上限」（不碰保護檔；但第 9 題的「5 分鐘上限」只剩從原艙出發的旅程有。）「另設計不經 HomeClosure 的收尾」（要改 spec（M8 規定一般門旅程的結案只能經 HomeClosure），風險較高，不建議。）。
31. 其他保護檔（plan Q2）。
    - 題目：「其他保護檔（HomeRootFence、HomeRootTickets 與 7 個保護測試檔）M9 都預計不改。只有一點要實際跑過才確定：M9 會把原艙的基岩外殼自動轉成合金，也會在艙門寫拼圖位置、在控制器寫燈號；而保護測試檔 M7HomeClosurePhases 用基岩蓋原艙。讀程式推論它不受影響。如果實際跑過發現保護測試檔只因為外殼材料或新的方塊狀態而失敗，要怎麼處理？」
    - 使用者選：「停下來先問你（建議）」。選項說明：「照現行規則，改保護檔之前一定先問；可能多停一次。」
    - 未選：「預先同意只改蓋艙的那一行」（只把保護測試檔裡蓋艙的那一行基岩改成合金，不改任何檢查；省一次停頓。要改其他地方（含因燈號或拼圖位置而要改的檢查）仍先問你。）。
32. CI 分段（plan Q3）。
    - 題目：「GitHub 自動測試（CI）把 M7 驗證工具的測試分成好幾「段」，每段硬上限 600 秒、超過約 450 秒我就先停下來問你；加新段一向要問你。M9 在這些段新增約 33 個測試，照 spec 原本的位置放，有四段會超過回報線（ExploreDoor 約 595 秒，逼近硬上限）。另外整個 Windows M7 測試工作現在約 64～68 分，加完約 84～88 分、可能到 110 分，而它的上限是 90 分。要怎麼處理？」
    - 使用者選：「加 4 段，工作上限 90→150 分（建議）」。選項說明：「新增 ExploreEntry、SealRelease（各把一個既有測試類別整個搬過去）、PrepareWait、PrepareTimeout（新類別）；各段約 210～385 秒，都在回報線以下；要檢查的事一項不少。工作上限只是安全網，各段仍有自己的上限；整個工作超過約 120 分會先問你。」
    - 未選：「加 4 段，工作上限不改」（同上，但整個工作很可能超過 90 分被中止；第一次 CI 超過 85 分就停下問你（估計很可能觸發）。）「加 4 段，工作拆成兩個同時跑」（總時間變短（各約 45～55 分），但要多一個彙總工作，CI 改動大。）「不加段，照 spec 原本的位置放」（四段超過回報線、ExploreDoor 逼近硬上限，不建議。）。
33. M5 步驟上限（plan Q4，併入本機上限）。
    - 題目：「M5 那一輪遊戲內測試的時間上限：GitHub 上有一步專跑 M5 那一輪的測試，上限 20 分（spec 原本寫成 45 分，實際是 20 分）；本機完整回歸裡同類步驟的上限也是 20 分（1200 秒）。這一步現在約 350～480 秒，M9 預估新增約 40 個測試（接管類每個要跑兩趟旅程），重新估算後一般約 935～1005 秒、慢的機器約 1290 秒，會超過 20 分。要怎麼處理？」
    - 使用者選：「CI 與本機都改成 35 分（建議）」。選項說明：「只改兩個數字（CI 一個、本機驗證腳本一個），一席審查。慢的機器仍有約 800 秒餘裕；任一邊超過約 1600 秒我會先停下問你。代價是真的卡住時多等 15 分鐘才失敗。」
    - 未選：「只改 CI（20→35 分），本機不改」（本機維持 1200 秒，超過約 1000 秒我先停下問你；機器慢時本機完整回歸可能因此停下。）「CI 改 30 分，本機不改」（慢的機器約 1290 秒，離 CI 回報線（約 1350 秒）很近，可能第一次 CI 就要停下問你。）「都不改」（照估計，第一次 CI 很可能就超過 20 分而失敗。）。
34. 「真的重開伺服器」的新測試（plan Q5）。
    - 題目：「「真的重開伺服器」的新測試怎麼加？M9 要新增一個這類測試（spec V17）：新艙接管舊外殼之後模擬當機、再重開伺服器，確認一切接得上。它只在本機完整回歸跑。現在這類 M5 測試有一張 69 項的清單；其中一項 W10（驗「M5 時期的舊存檔升級」）用一份固定不動的 M5 舊版程式跑，舊版那邊也記著當時的 69 項清單，兩邊要逐項相同。所以新測試若加進這張清單，兩邊對不上，完整回歸一定失敗。不新增 M7 那類重開測試、自我檢查負控數維持在你訂的上限內、也不新增 GitHub 工作，這些不變。要怎麼做？」
    - 使用者選：「另立清單，既有 69 項與 W10 都不動（建議）」。選項說明：「新測試放進只有它自己的清單；既有 69 項、W10 的核對、完整回歸總結裡核這張清單的那幾行一個字都不改，只新增部分。那一片先以定向測試確認，最後的完整回歸再整體確認 W10 與新測試都通過。」
    - 未選：「加進既有清單，W10 改用固定的 69 項核對」（一樣逐項比對，不是放寬；但會改到 W10 這個舊存檔升級測試的核對方式。）「不加這個測試」（只靠一般的遊戲內測試模擬開服；等於縮小 spec V17 的驗收，不建議。）。
35. 材質截圖（plan Q6）。
    - 題目：「外觀材質要在測試世界截圖給你確認（你第 6 題選的做法）。截圖要開遊戲 client，由誰操作？」
    - 使用者選：「由 Claude 代操作開發用 client（建議）」。選項說明：「在新建的專用測試世界、用測試工具造出 6 種燈號等狀態，截完整理成一份索引給你看；不碰你自己的世界，證據放 repo 外。開始前會先告訴你時段。」
    - 未選：「你自己開遊戲截圖」（我給你逐步的操作清單與要拍的畫面清單。）。
    - controller 的讀法：這個同意只限 M9 材質截圖，不含 T15 的人工 smoke（人工 smoke 開始前另問）。
36. spec 勘誤 V29（plan Q7）。
    - 題目：「spec 勘誤：驗收 V29（防止凋零、爆炸讓艙的方塊被複製）有一句寫不成。原句要求「直接呼叫遊戲的破壞方法，讓凋零去破壞受保護的外殼格：方塊仍在、沒有掉落物」。但 spec 自己寫明這個破壞方法是「先掉落、再改方塊」，保護只擋得住改方塊，所以一定會掉出一塊合金。真正擋住凋零的是另一層：把這三種方塊列進「凋零破壞不了」的清單，凋零動手前會先查這份清單。要不要把這一句改成：檢查三種方塊都在「凋零破壞不了」與「終界龍破壞不了」兩份清單裡、凋零的判斷回「不能破壞」？TNT 爆炸那句不變；指令或其他 mod 直接呼叫那個破壞方法仍會掉落，寫進已知限制。」
    - 使用者選：「同意這樣改（建議）」。選項說明：「防凋零複製物品的目的不變，檢查改成寫得出來、也真的在保護玩家的那一層；README 的已知限制多一句。」
    - 未選：「不改 spec，另加攔截點」（加一個插進原版程式的攔截點（mixin），讓直接呼叫那個破壞方法也不掉落：超出 spec 目前的設計，風險較高；T6 要多一個實作項目，spec 也要改寫後再送審。）。

### 第十三次（外殼裝飾、能量柱、走廊牆壁與 9×9×9；2026-12-11）

起因：使用者 2026-12-11 14:4x 貼出 `docs/MC量子盒子構造9×9×9 雙層裝甲＋紅石夾層.jpeg`（當時只在主 checkout 的 `docs/`；`f2155f4` 複製進工作樹）與一段設計說明，開頭是「這是我設想的新結構」。內容超出 spec v1.3 的 1.4（「依位置變化的外殼裝飾只做 Controller 左右兩格的燈條」「走廊…的外殼維持基岩」），依 [R⑦] 先問；controller 以 AskUserQuestion 一次四題提問，題目與選項由 controller 撰寫，四題都選建議項。題目、選項、貼文與之後的原話另存 M9 SDD `user-m9-ruling-q37-40-20261211.json`；下面照錄題目、所選與未選選項。落實在 spec v1.4 文末「修訂（2026-12-11，使用者第 37～40 題）」節與 plan 的 Task 6A。

37. 9×9×9 結構。
    - 題目：「你的 9×9×9 設計（7×7×7 本體外面再包一層紅石夾層與一層裝甲）要怎麼處理？你貼的說明寫「完全不用改動既有的結構判定邏輯」，我照這個讀法給建議。」
    - 使用者選：「維持 7×7×7，外層玩家自己蓋（建議）」。
    - 選項說明：「模組的結構判定、尺寸、舊存檔都不變；玩家在現版就能把 7×7×7 本體外包夾層與裝甲蓋成 9×9×9。代價：投影艙在平行宇宙只會出現 7×7×7 本體，玩家自己蓋的裝甲與紅石夾層不會跟過去。正式的 9×9×9「高階艙體」可以之後另開 milestone。」
    - 未選：「M9 就改成 9×9×9 正式結構」：「結構判定、投影寫入、走廊入口艙、保護範圍與大部分既有測試都要改，舊艙會變成不成立；等於重做 M9 的大半，M9 會延後很多。」
38. 外殼裝飾。
    - 題目：「圖上的裝飾（艙內：地板十字光與中心、內壁紫光柱、機櫃格柵、天花板核心；正面：門框兩側直燈條與角落燈點）要不要做進 M9？做法都是換外殼合金方塊某一面的圖，不佔艙內空間、結構判定不變。」
    - 使用者選：「全做（建議）」。
    - 選項說明：「合金加一個「裝飾」屬性，依位置只換朝艙內（正面的則是朝外）那一面的圖，投影艙也一起有；光條類的格像控制器燈條一樣發光。要改 spec（解除當時「只做控制器兩側燈條」的限制）並經審查，在 T6 之後、T7 截圖之前加一片程式任務。」
    - 未選：
      - 「只做艙內裝飾」：「地板十字與中心、內壁光柱、格柵、天花板核心；正面維持只有控制器兩側燈條。同樣要改 spec、加一片任務，量稍小。」
      - 「這次不做」：「維持現在的 spec，T7 照原計畫只定稿現有材質；裝飾留到以後。」
39. 能量柱。
    - 題目：「艙心的紫光能量柱（艙內正中央、離地 1～3 格高的那一直排）要怎麼做？只用粒子：沒有碰撞、不佔格，玩家可以穿過，多人返還不會卡住。」
    - 使用者選：「旅程中與通道開時出現（建議）」。
    - 選項說明：「燈號是「旅程中」（含塌縮、忙碌、封存、返還）或「通道開」時，伺服器每隔幾 tick 在艙心放紫色粒子，平常不出現。沿用既有輝光粒子的做法，併進外殼裝飾那一片。」
    - 未選：
      - 「只在通道開時出現」：「只有通道開（可以穿越）的那段時間才出現。」
      - 「這次不做」：「不做粒子柱；若外殼裝飾有做，天花板與地板中心仍有靜態的核心圖。」
40. 走廊牆壁。
    - 題目：「走廊的牆壁要怎麼更新外觀？目前走廊頁與走廊入口艙的牆都是基岩（spec 當時決定維持基岩）。」
    - 使用者選：「改成合金，入口艙套艙的裝飾（建議）」。
    - 選項說明：「走廊頁與走廊入口艙的牆從基岩改成同一套科幻合金材質；入口艙也是 7×7×7，套用和艙相同的裝飾，走廊頁只換材質。走廊門維持單格面板。要改 spec 與走廊的既有測試；已經蓋好的舊走廊是否跟著換要實作時確認。」
    - 未選：
      - 「改成合金，走廊也加光柱等裝飾」：「走廊頁另外設計一套依間隔排列的光柱與地板光線，量比較大。」
      - 「這次不改」：「走廊維持基岩。」

貼文要點（照錄原句；全文在 json 的 `userPastedDesign`）：
- 「改為 9×9×9 雙層裝甲＋紅石夾層 結構，完整保留 5×5×5 全淨空內部（移除中央能量柱），三層同心結構與實機整合方式如下：」
- 「中央完全淨空無柱體，玩家進出、擺放箱子與多人返還站位完全不受干擾；視覺靠內壁垂直紫光條、青色通風口與地板微光十字維持科幻氛圍。」
- 「保留 5×5 量子艙門、頂緣中央腔室控制器與左右自適應合金燈條作為正面識別面，外框加厚成裝甲機殼。」
- 「與現行模組相容的優點：內部的 7×7×7（5×5×5 空間＋1 層內壁） 剛好就是你們現在實作的 ChamberGeometry，玩家在現行版本就能直接用這套設計「外包一層紅石夾層＋外裝甲」蓋出整座 9×9×9 擬科幻主機，完全不用改動既有的結構判定邏輯；未來若想把「紅石夾層」納入正式多方塊升級版（例如高階艙體），也能直接沿用這套三層座標。」
- 「在 AdaptiveAlloyBlock 增加少數內側裝飾變體（例如地板中心、地板光線、內壁燈柱、機櫃格柵，共 5～6 種），在結構有效時由 ShellTargets 只對面向艙內的 6 個內壁／地板／天花板面套用對應模型」
- 「採「頂掛＋粒子／全息」方案：天花板正中央 (3,6,3) 朝下做 1 格凹槽發光基座，地板正中央 (3,0,3) 做發光核心紋路；平常 IDLE 只亮微光，進入 ARMED／PASSAGE_READY 時才在艙心 (3,2..4,3) 生成無碰撞的垂直紫光粒子柱或短暫全息核心」
- 「走廊的牆壁也要同步更新外觀」

之後的原話：
- 14:5x：「9*9*9擬評估甚麼時候蓋，目前先完成到一個段落」。controller 的讀法：9×9×9 正式結構不放 M9，評估之後排哪個 milestone；眼前先把 M9 做到一個段落；第 38～40 題照排 M9（已在回覆說明這個讀法）。
- 15:5x：「M9 收尾後排一個測試分層整理任務，才可以加快開發速度」。見「下一步」第 6 點，這裡只引用。

controller 的決定（不是使用者裁示；全文照錄在 spec v1.4 文末修訂節的 R-16，原件在 M9 SDD `spec-amend/decisions.md`）：
- C-1～C-17（15:1x，都採起草者建議的選項）：合金以 `deco`＋`facing` 取代 `strip`（`deco=1` 是 Controller 燈條，T5 的 GameTest 案名不改）；正面照圖面（直燈條 x=0／6 的 y=2～4、燈點 y=1 與 5、四角素面，T7 截圖時再確認）；艙內位置表照修訂節 R-3，G01 可在同類同面內移動或增減格位（增減種類、改面仍先問）；通風口在內壁最下排、光柱正下方；光條類光照 7、通風口與格柵 0（T7 可調）；能量柱原艙與投影艙都有，沿用 Controller 每 20 ticks 的排程刻，紫色 `DUST`、count=0、新類別、不改 `ChamberGlowEmitter`；舊走廊頁與入口艙不轉（T6A 核所有釋放路徑）；一片 T6A，T6 照草稿結案、T6A 換掉 `strip`；入口艙的門維持單格面板；spec 以文末新節為主、加必要的逐句修改；光照外漏寫進已知限制；走廊牆照 T6 的閘門送挖不動的提示；永久封存仍佔住的艙也有能量柱（「含封存」）；M7 layout 測試的 digest 把合金寫成基岩字串、材質另由逐格測試驗。
- N-1～N-5（16:0x，spec 修訂草稿修正輪 1 帶出）：H09（外包紅石夾層與裝甲實際蓋一次）是選做、不擋完成定義 (c)；G01 改格位時 T7 實作者改程式與測試端的表，controller 在 T7 結案文件同步 spec 的表；能量柱「每次至多 12 個」是 spec 固定上限；`facing` 不另設守門（輕量裁示之後只靠行為測試）；貼文的「平常 IDLE 只亮微光」「天花板凹槽」讀成不在第 38、39 題範圍，這次不做。

已告知使用者（在對話中；使用者都還沒有回應）：能量柱每 20 ticks、沿用既有輝光節奏（C-7）；走廊牆改合金後挖牆會看到「投影艙與走廊的方塊挖不動。」（C-15）；永久封存仍佔住的艙會一直有能量柱（C-16）（以上三點在 15:1x）；發光的裝飾格朝外那一面也亮，夜裡從外牆看得到一排排亮格、懸空艙底下看得到十字（技術席 T-M3）；貼文的 IDLE 微光與天花板凹槽不做（N-5）。另外，spec v1.4 修訂寫入之後，「寫入 spec 之後告知」的 13 項（R-16）已在 2026-12-11 16:5x 告知使用者（M9 SDD `progress.md`；整分支規格席 M-2 指出本節原本沒有記）。

### 第十四次（能量柱確認、T7 材質、V06 同刻；2026-12-11 晚）

題目與選項由 controller 撰寫；原文照錄在本節末的「原文」小節（原件 M9 SDD `user-m9-column-confirm-20261211.md`、`user-m9-t7-texture-ruling-20261211.md`、`user-m9-v06-t7-ruling-20261211.md`，工作樹退役時隨之刪除）。
- 18:2x，能量柱：使用者擔心「中間不要出現能量柱」（紀錄裡沒有更早的出處；最接近的是 14:4x 貼文「移除中央能量柱」，同段後文改用「無碰撞的垂直紫光粒子柱」）。AskUserQuestion 選「維持現狀（建議）」：艙心的紫色粒子柱照 T6A 做（不佔格、燈號 3／4 才出現）。同一則訊息同意「今晚 22:00 後可以截圖」。
- 22:4x，T7 第一輪截圖（12 張代表圖）：使用者回「1A 2B 3B 4A」——控制器燈號條加粗、燈號 3 改用和紫色分得開的顏色（controller 選琥珀）；艙內亮度維持；Controller 朝艙內那一面維持素面；門框燈點位置不變。
- 23:3x，AskUserQuestion 三題（原記與裁示檔寫 23:4x；落實 V06 (2) 的 `1b20214` 在 23:34:28 提交，所以三題在那之前，合金名稱那一則在 23:40 push 之後才是 23:4x；整分支規格席 M-7 指出，依 commit 時間推得，裁示內容不受影響。controller 的題目有「一趟」誤打成「一趣」、「逾時」誤打成「逐時」兩個錯字，意思不變）：
  - V06 (2) 同一 tick 到期與參與者關門、逾時先：選「照現行程式，改驗收字句（建議）」——只有逾時一個終局；那一刻門是一般開門；玩家那一下是一般的關門，門關上、條件成立就重新出發。spec V06 (2) 已改（v1.4 勘誤）。
  - T11 的同類情況：選「照上一題一起處理（建議）」——T11 Step 0 讀碼確認是同一種結構就照辦，結構不同時再問。
  - T7 燈號 v2（燈條 3px、燈號 3 琥珀）的 6 張補拍：選「可以定稿（建議）」。
- 23:4x，合金名稱（T7 審查 M-1 指出 spec 5.6 要在這道門檻確認，先前的代表圖沒含名稱；controller 補傳 `220919-QC_A-s21a2-item-alloy-name.png`、`220917-QC_A-s21e-tooltip-alloy.png`）：使用者回「可以名稱「自適應合金」」。T7 截圖確認（G01）完成；證據 `C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-11-m9-textures\evidence-index.json`（468 檔，SHA-256 `546D00D2BED4C8903E88191C2D385DAA42B55A4A2E3BD0D11B18129C4B4C7043`）。

#### 第十四次的原文

- 18:2x，能量柱。使用者原話（照錄，訊息在句中斷掉）：「今晚 22:00 後可以截圖然後關閉遠端監看，確認 T6A 裡的「能量柱」是不是我要的：代理回報 T6A 的範圍寫著「外殼裝飾、能量柱、走廊合金」，但你剛才設計 9×9×9 藍圖時特別交代「中間不要出現能量柱」。如果 T6A 的能量柱是指舊版構想（或放在別處的裝飾）」
  - 題目：「T6A 的「能量柱」只是艙心（艙內正中央、離地 1～3 格）的紫色粒子，沒有任何方塊、不佔格、可以穿過；平常不出現，只在燈號「旅程中」或「通道開」時出現。這是依你 14:4x 貼文的「無碰撞的垂直紫光粒子柱」和第 39 題所選做的。艙心的粒子柱要怎麼處理？（改動算改 spec，所以先問你；今晚截圖前就能改好）」
  - 使用者選：「維持現狀（建議）」——「照第 39 題：只有粒子、不佔格，旅程中與通道開才出現。艙心的方塊照樣全部淨空。今晚截圖會拍能量柱給你看。」
  - 未選：「艙心完全不要粒子柱」（拿掉能量柱，第 39 題的「這次不做」）；「只在通道開時出現」。
- 22:4x，T7 材質截圖第一輪。使用者原話（照錄）：「1A 2B 3B 4A」。對應的題目與選項（controller 在對話中撰寫，12 張代表圖已先傳給使用者）：
  1. 控制器兩側的燈號條太細，燈號不易分辨；燈號 3 的紫色和旁邊的紫燈條混在一起。A（建議）：燈號條加粗，燈號 3 改用和紫色分得開的顏色。B：維持。→ A
  2. 門關著時艙內偏暖褐色，紫色十字看起來像米色（原版方塊光的色調）。A：發光裝飾的光照 7 調到 10。B（建議）：維持；門開著、通道開時看起來正常。→ B
  3. 控制器朝艙內那一面是素面合金、沒有燈。A：加一個小燈。B（建議）：維持素面。→ B
  4. 門框燈點和門板四角的青燈同高。A（建議）：這樣就好。B：照概念圖再調。→ A
- 23:3x，AskUserQuestion 三題（題目照錄，含「一趣」「逐時」兩個錯字）：
  - 第 1 題（header「逐時同刻」）：「T10（準備等太久就取消）：同一個 tick 裡「到期取消」和「參與者親手關門」同時發生，而且到期先處理時，spec V06 寫「最後門是一般開門」。但現行程式是：到期先把門打開，接著玩家那一下照一般規則把門關上，條件成立就以新的一趣出發（和第 9 題「要再出發得親手重新關門」是同一件事）。這種極少見的同時發生要怎麼定？」使用者選「照現行程式，改驗收字句（建議）」——「只有「逾時」一個終局；那一刻門是一般開門；玩家那一下是一般的關門，門關上、條件成立就重新出發。不改程式、不加規則，只改 spec V06 (2) 的字句。」未選：「照 spec 字面，最後要是開門」（程式要加一條新規則：吃掉同一個 tick 裡玩家的開關門動作。等於忽略玩家明確的操作，不建議。）；「只驗逾時那一刻」（不驗玩家那一下之後的結果，等於縮小驗收。不建議。）
  - 第 2 題（header「T11 同題」）：「下一片 T11（一般門列的準備逐時）推測有同樣的同刻情況。要不要照你上一題的選擇一起處理？」使用者選「照上一題一起處理（建議）」——「T11 的 Step 0 讀碼確認是同一種結構就照上一題的選擇改；結構不同時再問你。」未選：「T11 到時再問」。
  - 第 3 題（header「燈號定稿」）：「T7 材質：控制器燈號 v2（燈條加粗到 3 像素、燈號 3 改琥珀色）的 6 張遊戲內補拍圖已經傳給你。這樣可以定稿嗎？」使用者選「可以定稿（建議）」——「T7 的材質就定稿；做完一席審查後 push，結案。」未選：「還要改」。
- 23:4x，合金名稱。controller 問：「合金的物品名稱「自適應合金」這樣可以嗎？」使用者原話（照錄）：「可以名稱「自適應合金」」。

### 第十五次（T11 退避期間到期而之後必封存；2026-12-12）

原文照錄在本節末的「原文」小節（原件 M9 SDD `user-m9-t11-seal-timeout-ruling-20261212.md`，工作樹退役時隨之刪除）；題目與選項由 controller 撰寫（03:0x 發問，有「艙」誤打成「艺」、「趟」誤打成「趣」的錯字，意思不變；題目另把「當站（出發的投影艙 B）」寫成「目的地的投影艙」，規格席窄審指出，所選選項說明描述的是現行程式的行為與代價、不涉及是哪一端，裁示不受影響）。
- 07:3x，T11 規格席 I-1（一般門列在提交被拒的退避等待中到期，而當站（出發的投影艙 B）的紀錄已壞、之後一定會封存；spec 只寫了「已進入 SEALED 先於逾時」，照字面取消會讓整座艙收不了尾）：使用者選「先等封存、這次不逾時（建議）」——「程式現在就是這樣：等退避結束（最多約 10 分鐘，期間門是開的），再由既有規則封存、走既有的解除路徑。不改程式，只補 spec 勘誤與已知限制。代價：這種極少見的情況要超過 5 分鐘才結束。」spec 2.6 與第 14 節已補（v1.4 勘誤）。
- 同一時段使用者原話：「今天周末可以跑」（push 與手動 CI 不必避開 06:45～08:00；controller 讀成只限 2026-12-12 這一天）。

#### 第十五次的原文

- 題目（header「逾時與封存」，照錄，含「艺」「趣」錯字與「目的地的投影艺紀錄」的撰題錯誤）：「T11（一般門列的準備逾時）：一般門的準備已經完成、提交被拒而在退避等待時剛好滿 5 分鐘，而同時目的地的投影艺紀錄已經壞掉（之後一定會封存）。spec 只寫了「已經封存的先於逾時」，沒寫這種「還沒封存、但一定會封存」的情況。照字面取消的話，取消需要投影艺紀錄合法，這趣會永遠收不了尾、整座艺一直被佔用。要怎麼處理？」
- 使用者選：「先等封存、這次不逾時（建議）」——「程式現在就是這樣：等退避結束（最多約 10 分鐘，期間門是開的），再由既有規則封存、走既有的解除路徑。不改程式，只補 spec 勘誤與已知限制。代價：這種極少見的情況要超過 5 分鐘才結束。」
- 未選：「退避期間也立刻封存」（改程式：一發現紀錄壞了就封存，不等退避結束。比較快結束，但要改準備退避期間的規則、要再審查一輪。）；「照字面逾時」（取消收不了尾，整座艙會卡死、沒有解除路徑。不建議。）

### 第十六次（T15：spec 字句更正、資料損壞提示、人工 smoke；2026-12-12）

原文照錄在本節末的「原文」小節（原件 M9 SDD `user-m9-t15-ruling-20261212.md`，工作樹退役時隨之刪除）；題目與選項由 controller 撰寫（13:0x 發問）。第 2 題引號內的提示字句是 controller 的轉述，實際字句是「旅行資料暫時無法讀取（例如正在重新載入設定），請稍後再試。」（`zh_tw.json:48`），問的是「暫時」一詞，裁示不受影響。
- 第 1 題（整分支規格席的 Q-1～Q-3：接管的「要等（TAKEOVER）」在遊戲內推論不可達、[D-29] 同一 instance 收斂成移除沒有自然路徑、一般門列的取消不會回 RESTORED）：使用者選「三處都照實更正（建議）」——「在 spec 文末勘誤節照實改寫這三處的字句（註明是推論不可達的防禦分支、一般門旅程不會出現「已還原」），程式與遊戲行為都不變；寫入後由一席核對字句。」寫入 spec 文末「勘誤（2026-12-12，M9 整分支審查後；使用者 T15 第 1 題）」節（E-2～E-4）。
- 第 2 題（候選資料檔損壞時被拒提示說「暫時」）：使用者選「只在 README 寫明（建議）」——「提示字句不改，README 的已知限制寫明：這個提示也可能代表資料檔損壞，重開也不會好，要找管理員處理。不改程式與 spec。」
- 第 3 題（T15 人工 smoke H01～H08，H09 選做）：使用者選「由 Claude 代操作（建議）」——「完整回歸通過、試玩版 JAR 打包之後，由 Claude 以鍵鼠自動輸入＋截圖＋唯讀指令代操作，照 M7、M8 的做法；需要下載 Fabric 官方 server launcher 架 release 伺服器時再另外問你。」controller 的讀法：只限 M9 T15 這一輪（含 smoke 中修正 production bug 之後的重驗），比照 M7、M8 不列常駐規則。
- 同時告知（不需裁示）：T11 第十五次題目把「當站（出發的投影艙 B）」寫成「目的地的投影艙」（見上一節）。

#### 第十六次的原文

- 第 1 題（header「spec 更正」）：「M9 的整分支審查發現 spec 有三處說明和實際程式不符，遊戲行為都不用改，只是字句要更正：(1) 原地重建時「要等舊艙的旅程結束」這條規則寫得像玩家會遇到，但拆舊艙必須先斷電到底，有沒結束的旅程時根本拆不掉，所以實際上遇不到，只是防禦用；(2) 舊旅程逾時取消有一條「同一次開服內收斂成移除時補鎖」的分支，現行程式沒有自然路徑會走到，也是防禦用；(3) spec 寫一般門旅程被拒時可能回「已還原」，實際上一般門旅程不會出現這個結果（測試改用「被拒」驗同一段程式）。要怎麼處理？」所選見上。未選：「不改 spec，記已知限制」——「spec 維持原字句，只在 M9 實作紀錄的已知限制與技術債表寫明這三處和實際不同。」
- 第 2 題（header「資料損壞提示」）：「候選資料檔損壞（重啟也不會自己恢復）時，玩家點出發看到的被拒提示是「資料暫時無法讀取，請稍後再試」，「暫時」會讓人以為等一下就好。要怎麼處理？」所選見上。未選：「改提示字句」——「把提示改成不說「暫時」（例如「候選資料無法讀取」），要改 spec 第 10 節、語言檔與對應測試，多一小片程式修改與重跑相關測試。」
- 第 3 題（header「人工 smoke」）：「M9 收尾的人工 smoke（H01～H08，H09 的 9×9×9 外包選做）要怎麼進行？內容包括：逾時與等待提示、兩人旅程的被拒提示、拆掉原艙後原地重建並接管舊外殼、外觀與能量柱（有 Sodium／Iris 時再看一次）、release JAR 開 M8 存檔複本看舊艙自動換外觀、純生存一輪（取得材料、合成、蓋艙、挖與補外殼）。只用新建的專用測試世界，世界與證據放 repo 外；不開你的「量子盒」「新的世界」與受保護世界。」所選見上。未選：「我自己操作」「先不做」。

### 第十七次（Tier 3 綁埠失敗、人工 smoke 的環境；2026-12-12）

原文照錄在本節末的「原文」小節（原件 M9 SDD `user-m9-tier3-reboot-ruling-20261212.md`、`user-m9-t15-smoke-env-ruling-20261212.md`，工作樹退役時隨之刪除）；題目與選項由 controller 撰寫。本節依時間編號，第 2～4 題在後一份原文檔裡是第 1～3 題。
- 第 1 題（17:3x，Tier 3 第三、四次都在某一步的伺服器啟動時綁不到網路埠（`No buffer space available`，遊戲程式還沒開始））：使用者選「我重開機後再跑（建議）」——「你自己把電腦重新開機（清掉系統資源狀態），回來跟我說「繼續」；我再做前置檢查、換新 root 整份重跑一次（約 2.5 小時）。我不會替你重開機。」18:2x 使用者「已經重啟。繼續」，第五次通過（見「（歷史）T15 結案」）。
- 18:4x，人工 smoke 的環境三題：
  - 第 2 題（H01、H02、H07 要「開發 client 加 testmod 擋住準備」，照字面做不到）：選「加開發用開關，Tier 3 沿用（建議）」——「加一個只在開發環境用、帶 testmod 的伺服器啟動設定＋可以用啟動參數打開的「擋住準備／擋住原艙核對」開關（只改 testmod 與開發啟動設定，release JAR 不受影響，以 main-only 核對）。一席審查＋定向測試＋重型 CI；完整回歸沿用現在這一版（771b1db）的結果，不再重跑 2.5 小時。代價：最終版本沒有自己的完整回歸（plan 原本寫要在最終版本重跑）。」落實是 `c7ec5b8`。
  - 第 3 題（H06 要 release JAR，H03、H04 要兩個玩家）：選「同意下載並架設（建議）」——「從 Fabric 官網下載 server launcher，在 repo 外（QC-acceptance-evidence 下的 M9 資料夾）架 release 伺服器、放試玩版 JAR；H06 開 M8 存檔的複本。驗收完保留到你說可以刪。」
  - 第 4 題（H08 純生存的材料量）：選「關鍵步驟生存，大量材料用指令（建議）」——「在生存模式親手取得每種材料至少一份，驗證配方書解鎖與三種方塊的合成；蓋艙要的大量材料用 /give；蓋艙、接紅石、喝藥、出發、挖與補外殼、拆控制器都在生存模式做。」
- controller 的讀法與落實（不是使用者裁示）：
  - 第 2 題：開關只在 testmod 與開發 run，release／sources JAR 不含（main-only 與 JAR 掃描核對），H07 也用開關；`c7ec5b8` 的證據是一席審查、定向、同 SHA CI、手動重型 CI 與 main-only。testmod 的 environment 是 `server`，所以「開發 client 加 testmod」改成帶 testmod 的開發 dedicated server（`smokeServer`）加不帶 testmod 的開發 client；「擋住準備」用新的 testmod mixin（GameTest 的 READY_HOLD 不送等待提示），controller 接受。
  - 第 3 題：launcher 實際沿用 12-04 下載的官方檔（雜湊同 M8，沒有重新下載；M9 SDD `progress.md` 23:0x）；伺服器與證據在 `C:\Users\Ben\Documents\QC-acceptance-evidence\2026-12-12-m9\`，保留到使用者說可以刪。
  - 第 4 題：「每種材料至少一份」指配方用到的每一種原料；回響碎片找不到古城時改用 /give 並記下。

#### 第十七次的原文

- 第 1 題（17:3x，header「完整回歸」）：「M9 的 Tier 3 完整回歸連續兩次（第三、四次）卡在同一個環境問題：某一步的 Minecraft 伺服器啟動時「綁不到網路埠」（Windows 回報 No buffer space available），這時遊戲程式還沒開始跑，和 M9 程式無關。兩次失敗前的步驟全部通過，含新的接管重啟鏈、W10、M7 全部 14 段；第一次則是執行期步驟全過、只有最後的總結核對因一個空格失敗（已修）。事後看：電腦已開機 64 小時，系統的非分頁集區用到約 1.6 GB（偏高），Gradle 背景程序也跑了很久；推論是長時間開機後的系統資源狀態，未證實。接下來要怎麼做？」所選見上。未選：「不重開機，停掉 Gradle 後再跑」——「我先用 gradlew --stop 停掉跑了很久的 Gradle 背景程序，再換新 root 整份重跑一次；若仍是同一個綁埠失敗就停下來。可能沒用，因為原因可能在系統層。」；「今天先停，改天再跑」——「Tier 3 暫停，先記錄現況；也先不做試玩版與人工 smoke（它們要在 Tier 3 通過之後）。」
- 第 2 題（18:4x，header「H01/H02/H07」）：「人工驗收的 H01、H02（準備 5 分鐘逾時取消）與 H07（回原艙時「正在確認原艙能不能回」的等待提示），spec 寫要「開發 client 加 testmod 擋住準備」，但現在沒有帶 testmod 的遊戲啟動設定，擋住的機關也只有自動測試能打開，所以照字面做不到。這三件事的自動測試（V04、V05、V07）都有、也都過了。要怎麼處理？」所選見上。未選：「加開發用開關，Tier 3 再跑一次」（同上加開關；但照 plan，最終版本變了就在新版本再跑一次完整回歸，約 2.5 小時，另有碰到環境問題的風險）；「記「未驗」，由自動測試涵蓋」（不改程式；H01、H02、H07 記「未驗，由 V04、V05、V07 的 GameTest 涵蓋」（比照 M8 H04）。等於縮小 spec 11.3 的人工證明，另要寫進 spec 勘誤）。
- 第 3 題（18:4x，header「release 伺服器」）：「人工驗收的 H06 要用 release JAR（試玩版）實跑，另外 H03、H04 要兩個玩家。M7、M8 的做法是在 repo 外架一台 release 伺服器（放試玩版 JAR），再開兩個開發 client 連進去；之前那台已在 12-10 依你的指示刪除，重架要從 Fabric 官網下載 server launcher（Minecraft 1.21、Loader 0.17.2）。同意嗎？」所選見上。未選：「不下載，用開發伺服器」（H03、H04 改用開發環境的伺服器（同一份程式，不是 release JAR）；H06 記「未驗」，release JAR 只靠自動的 main-only 核對）。
- 第 4 題（18:4x，header「純生存」）：「人工驗收的 H08「純生存一輪」：蓋一座艙要約 108 鐵錠、108 黑曜石等大量材料，還要古城的回響碎片，全程手動採集要好幾個小時。要做到什麼程度？」所選見上。未選：「全程純生存」（所有材料都在生存模式從頭採集，耗時數小時，也更容易在自動操作中出意外）。

### 第十八次（M9 整合、tag、工作樹退役、spec 勘誤；2026-12-13）

題目與選項由 controller 撰寫，四題與追加題都選建議項；四題在 03:4x 提問、08:2x 作答，追加題在 08:3x。完整題目、所選與未選選項的說明照錄在本節末的「裁示原文」小節（原件 M9 SDD `user-m9-integration-ruling-20261213.md`，工作樹退役時隨之刪除）。
- 第 1 題（main；題目要點：M9 全部結案、結案文件 `cbfa710` 已 push，它的 CI 第一次是已知的熔岩偶發，只重跑失敗的那個 job 一次後 Windows 成功，main 要不要前進）：選「快轉到 cbfa710（建議）」——「主 checkout 以 git merge --ff-only 從 e0e6b3d 前進到 cbfa710，push main 後讀回確認。主 checkout 裡你放的未追蹤圖片（docs 下的 9×9×9 構造圖）不受影響，我不會動它。」未選：「先不合併」。題目寫「只重跑失敗的那個 job」，實際 `gh run rerun --failed` 重跑了 attempt 1 失敗的兩個 job（Windows `windows-native` 與不採計的 Ubuntu `build`），是撰題落差，不影響裁示。
- 第 2 題（tag m9）：選「建立在 cbfa710（建議）」——「main 快轉之後，在 cbfa710（含結案文件）建立 annotated tag m9 並 push、讀回，之後不移動。比照 M8 的 tag 指向結案文件那一筆。」未選：「建立在 c7ec5b8」「先不建 tag」。
- 第 3 題（工作樹）：選「比照 M8 文字紀錄後刪除（建議）」——「main 與 tag 處理完，先 push 一筆整合狀態文件，再核對路徑唯一、不是 reparse point、沒有 Java 在用、session.lock 已釋放，然後 git worktree remove 並 prune，不做外部備份。分支在本機與 origin 保留；W10 producer 工作樹保留不動。repo 外的證據夾、release 伺服器與試玩版保留到你說可以刪。」未選：「先保留工作樹」。
- 第 4 題（spec 勘誤；題目要點：整分支審查指出 spec 有六處字句和實際做法不同步，都不影響玩法）：選「在 spec 文末加勘誤（建議）」——「在 spec 文末加一節勘誤照實列出六點，正文不動；併進整合狀態文件那一筆，一席文件審查。」未選：「只留在技術債表」。
- 追加題（08:3x，9×9×9 圖；起因：主 checkout 的 `merge --ff-only` 被 git 中止，第 1 題選項說明的「不受影響」是 controller 撰題錯誤）：選「移開→快轉→核對後刪複本（建議）」——「先把你的原檔移到 repo 外的暫存資料夾並記 SHA-256，再 --ff-only 快轉到 cbfa710、push main；git 會在原位置寫回同一張圖。核對寫回的檔案和原檔 SHA-256 相同之後，刪掉暫存複本（不同就停下來問你，複本保留）。」未選：「移開→快轉，複本保留」「先不快轉」。
- controller 的讀法（不是使用者裁示）：四項都只用這一次，不外推為其他 main 前進、tag、工作樹退役或刪除的授權（比照 M7、M8）；整合狀態文件只在 feature 分支，main 是否再前進到那一筆之後另問；工作樹刪除前先列出內部的 reparse point、只解除連結本身，並先停 Gradle daemon；六點勘誤的內容依整分支規格席 `t15/review-branch-spec.md` 4.3 節。

#### 第十八次的裁示原文（AskUserQuestion，題目與選項由 controller 撰寫；照錄）

第 1 題（header「main」）
- 題目：「M9 已全部結案（T1～T15；人工 smoke H01～H08 PASS，H09 選做未做），結案文件 cbfa710 已 push。它的 CI 第一次失敗，是已知的熔岩偶發（你 11-18 裁示可忽略，原判保留）；只重跑失敗的那個 job 一次後，Windows 成功。main 要不要前進？」
- 使用者選「快轉到 cbfa710（建議）」。選項說明：「主 checkout 以 git merge --ff-only 從 e0e6b3d 前進到 cbfa710，push main 後讀回確認。主 checkout 裡你放的未追蹤圖片（docs 下的 9×9×9 構造圖）不受影響，我不會動它。」
- 未選：「先不合併」（main 維持 e0e6b3d，M9 只留在分支 codex/m9-chamber-polish）。

第 2 題（header「tag m9」）
- 題目：「要不要建立 tag m9？」
- 使用者選「建立在 cbfa710（建議）」。選項說明：「main 快轉之後，在 cbfa710（含結案文件）建立 annotated tag m9 並 push、讀回，之後不移動。比照 M8 的 tag 指向結案文件那一筆。」
- 未選：「建立在 c7ec5b8」（tag 指向最終 code pin（只差結案文件那一筆））；「先不建 tag」（之後再決定）。

第 3 題（header「工作樹」）
- 題目：「M9 工作樹 .worktrees/m9-chamber-polish 怎麼退役？裡面的 run/（測試世界、smoke 開關伺服器的世界）與 .superpowers/（M9 SDD、驗證 root）只有這一份；人工 smoke 的證據、release 伺服器與世界複本、試玩版都在 repo 外，不受影響。」
- 使用者選「比照 M8 文字紀錄後刪除（建議）」。選項說明：「main 與 tag 處理完，先 push 一筆整合狀態文件，再核對路徑唯一、不是 reparse point、沒有 Java 在用、session.lock 已釋放，然後 git worktree remove 並 prune，不做外部備份。分支在本機與 origin 保留；W10 producer 工作樹保留不動。repo 外的證據夾、release 伺服器與試玩版保留到你說可以刪。」
- 未選：「先保留工作樹」（之後再決定；工作樹與裡面的檔案都不動）。

第 4 題（header「spec 勘誤」）
- 題目：「整分支審查指出 spec 有六處字句和實際做法不同步，都不影響玩法。例如 spec 寫的常數名 PREPARE_TIMEOUT_TICKS，程式裡叫 PrepareTimeout.LIMIT_TICKS（值都是 6000）；有一處字句已被後來的修訂取代但沒改；兩處原始碼守門依你的輕量裁示改成對照表測試。改 spec 要你同意。要怎麼處理？」
- 使用者選「在 spec 文末加勘誤（建議）」。選項說明：「在 spec 文末加一節勘誤照實列出六點，正文不動；併進整合狀態文件那一筆，一席文件審查。」
- 未選：「只留在技術債表」（spec 不動；六點已記在 M9 note 的技術債表）。

追加題（08:3x，header「9×9×9 圖」）
- 起因：08:29 主 checkout `git merge --ff-only cbfa710` 被中止（「The following untracked working tree files would be overwritten by merge: docs/MC量子盒子構造9×9×9 雙層裝甲＋紅石夾層.jpeg」），main 沒有變動。M9 分支在 `f2155f4`（T4 結案文件的審查修正；9×9×9 概念圖）已追蹤同路徑的圖；主 checkout 的未追蹤原檔與 cbfa710 的 blob 逐位元相同（SHA-256 17E448CC13F73A31B1DF5B3994B872CAB691D8C7AF98CA85C9D111AA421BE85F，2521448 bytes）。第 1 題選項說明寫「不受影響，我不會動它」是 controller 撰題錯誤。
- 題目：「main 快轉被 git 中止了：M9 分支在 T4 時已把你那張「MC量子盒子構造9×9×9 雙層裝甲＋紅石夾層.jpeg」納入版本控制，主 checkout 裡你放的未追蹤原檔在同一個路徑，git 不肯覆蓋。我上一題寫「這張圖不受影響、我不會動它」是錯的。兩份檔案逐位元相同（SHA-256 17E448CC…E85F），main 目前沒有任何變動。要怎麼做？」
- 使用者選「移開→快轉→核對後刪複本（建議）」。選項說明：「先把你的原檔移到 repo 外的暫存資料夾並記 SHA-256，再 --ff-only 快轉到 cbfa710、push main；git 會在原位置寫回同一張圖。核對寫回的檔案和原檔 SHA-256 相同之後，刪掉暫存複本（不同就停下來問你，複本保留）。」
- 未選：「移開→快轉，複本保留」（同上，但暫存複本留到你說可以刪）；「先不快轉」（main 維持 e0e6b3d、不動你的圖；tag m9 與工作樹退役也先暫停，等你之後決定）。

## 範圍摘要（controller 的整理，以上方原文為準）

M9 做下面幾件事，收尾時出試玩版（第 3 題）；第 6 點是第 21 題追加的。權限不做（第 8、12 題），現況與做法留在本檔「權限：現況與做法」節；離線參與者另開 milestone（第 2 題）。本摘要寫於 spec 起草時，沒有逐條收第 30～40 題與第十四～十七次；外殼裝飾、能量柱與走廊合金以第 37～40 題與 spec 文末修訂節（R-1 起）為準（整分支規格席 M-1）。

1. 目的地準備（PREPARE）的等待上限（第 9 題）：
   - 範圍：從原艙出發的旅程（M5 的列），以及從投影艙出發的一般門旅程（M8 的列）。
   - 上限 5 分鐘。逾時就取消這趟，效果比照參與者自己關門：門恢復一般開門，要再出發得親手重新關門（M7 T4A 的規則）；提示「目的地準備逾時，這趟已取消」。
   - 等待期間提示在等什麼，以及可以關門取消。
   - 回原艙 A 的旅程（M7 的 HOME 列）：依第 24 題只加等待提示（在等什麼、關門可以取消），不設上限、不自動取消。選項說明寫「初步判斷不用為這一項改 M7 的保護檔」，spec 要核實。
   - 改法要碰 T4 檔：一般門的列要改 `HomeClosure`，並新增一個結案原因。這和 M8 spec D-23「M7 的 `Seal`、`CloseReason` enum 不加值」（:606）與 V01「M7 的 `CloseReason`、`Seal` 值的集合不變」（:683）衝突，M9 spec 要明確取代。存檔因此不能再用 M8 版開。plan 寫好後，要再請使用者確認改法（第 9 題選項說明）。
   - 「PREPARE 無限等待」原本記為已知行為（M5 spec、M7 spec v1.6 E、M8 spec），M9 spec 要明確取代這幾處記載。
2. 出發被拒的提示（第 10 題）：
   - 出發條件都齊、最後一步被系統拒絕時，對艙內參與者送畫面下方的文字（actionbar），同一原因約每 10 秒重送一次。
   - 只讀狀態，不改出發邏輯。M9 spec 會改寫 M8 spec 第 10 節的提示表。
   - 不包括另外三種等待：兩次 `/reload` 重疊、回程檢查的無限退避、收尾時當站投影艙不完整。
3. 原地重建（第 11 題）：
   - 重建的艙仍是新身分（新 UUID）。
   - 新艙抽到舊艙留有投影的已知宇宙時，接管舊外殼，讓它成為新艙在那個宇宙的投影艙：可以再出發、可以回家。
   - 只接管「原艙已拆除、沒有進行中旅程」的舊外殼。依第 18 題，已確認的永久封存紀錄不算進行中；舊艙還有其他旅程在跑時，等它結束，這段等待算在 5 分鐘上限內。
   - 艙內東西保留。依第 19 題，只有站在要修的外殼、Controller、門格子上的人會讓接管等待；站在艙內的人不受影響，不壓死人。
   - 依第 17 題，沒有蓋在原位置、原朝向的重建，照舊永久封存；README 與解除提示寫明要原位重建。
   - 投影紀錄檔升版，存檔不能再用 M8 版開。選項說明寫「不碰保護檔」，這是研究稿的推論，spec 與 plan 要核實。
4. 外觀第一版（第 4～7、13、14 題）：
   - 範圍：門板、控制器與狀態燈，加上外殼（第 22、23 題）。艙的 7×7×7 大小、形狀、門板與 Controller 的位置不變，舊艙自動換新外觀。
   - 外殼（第 22、23 題，取代第 5 題「基岩外殼不變」的外殼材質部分）：原艙外殼改成新的原創方塊「主動適應的合金」；舊的基岩外殼原艙要轉換成合金，外觀照概念圖改；投影艙外殼也改成合金，造型可以更科幻。依第 28 題，只有 Controller 左右兩格合金畫紫色燈條（伺服器寫進方塊，比照門板拼圖）；依第 29 題，投影艙和原艙用同一種合金，合金本身畫得科幻。轉換的時機與做法由 spec 定。（第 38 題「全做」之後，「只有 Controller 左右兩格畫燈條」已被取代：外殼依位置帶裝飾，58 格、46 格發光，見 spec 文末修訂 R-3。）
   - 門板：25 格拼成一整面紫色十字大圖，回家門仍要看得出不同。每格的位置由伺服器寫進方塊狀態，時機是開關門、接上電與投影修復；還沒拼好的門顯示通用面板。
   - 走廊門：側門與回家門都維持單格面板，不發光。
   - 控制器：改成發光的青色。
   - 狀態燈：6 種，分別是熄滅（沒電／停用／結構不完整）、待機、就緒、旅程中、通道開、Dead Chamber。燈畫在控制器方塊自己的正面；這個讀法寫在第 14 題的題目裡（當時的理由是外殼格維持基岩），使用者沒有更正。第 22、23 題之後外殼改成合金，這個理由不再成立，但狀態燈仍畫在控制器上；外殼只有第 28 題的兩格固定燈條，不隨狀態變化。
   - 發光：用明亮材質加方塊光照等級。控制器依燈號發光，熄滅時不發光；門板十字用明亮材質，關著且已拼好的門給中等亮度。不做 Fabric 渲染 API 的自發光。
   - 材質：Claude 依概念圖畫 16×16 像素材質，在測試世界截圖給使用者看，再依意見調整。
5. 常駐規則全部沿用 M8；M9 開工時修跨午夜限制（第 15 題），範圍依第 16 題擴大為三支腳本加 `gates.ps1` 一行，第 20 題再加 `ci-rule-check.ps1:107`。見「沿用 M8 的常駐規則」節與「下一步」第 2 點。
6. 生存配方與玩家可見狀態機（第 21～23、25～27 題）：合金外殼、門板與 Controller 都要有生存模式的取得方式；配方照第 25 題的中等方案（合金＝4 鐵錠＋4 黑曜石＋1 紫水晶碎片，一次 8 塊；艙門＝4 合金＋4 紫水晶碎片＋1 終界珍珠，一次 5 塊；控制器要終界之眼、2 片回響碎片、比較器與紅石方塊）；依第 26 題不擋合成，拿到關鍵材料時配方書才顯示；生存模式下只有沒通電、沒在使用中的原艙挖得動，挖了掉回方塊，投影艙一律挖不動（第 23 題）；多人伺服器上任何人都能拆走別人沒通電、閒置的艙，依第 27 題寫進 README 已知限制；binding spec 加一節「玩家可見狀態機」，把原艙、投影艙、Dead Chamber 與一趟旅程的狀態、轉移條件，以及每個狀態下的燈號、比較器值與提示字句明確列出。

controller 的決定（不是使用者裁示）：

- 已解除的永久封存列照 M7 v1.6 D 留在熱 journal，不歸檔、不刪除，也不碰 T4 檔。只把開服時的 ERROR 改成說明原艙已拆除的字句（研究稿 Q3-4 的 A）。
- 伺服器 log 的解除提示目前建議「也可以在原地重建」（`CollapseService.java:903-904`）。接管做好之後，這個建議就成立了；字句是否要改，由 spec 決定。

## 權限：現況與做法（第 8、12 題，留給以後）

使用者裁示 M9 不做權限，並要求把查到的結果留在文件裡，給以後要改時參考。以下整理自研究稿第 (1) 節。行號以 main `197a132` 為準，`e0e6b3d` 只改文件，所以行號相同。

### 現況

- 停用與啟用：
  - 操作方式：雙手空手、蹲下、右鍵 Controller，進入 `ChamberMaintenanceInteraction.toggleEnabled`（`ChamberControllerBlock.java:73-75`）。
  - 檢查內容（`ChamberMaintenanceInteraction.java:21-38`、`:76-93`）：只檢查「這是原艙」，也就是非旁觀、Controller 與 block entity 一致、`instanceKind==ORIGIN`、registry 健康且有同 UUID 的紀錄。**沒有玩家身分、OP 或擁有者的檢查**。production 沒有任何 `hasPermissionLevel`／`isOperator` 的用法。
  - M8 起的影響：停用原艙會讓這座艙所有投影的回家門鎖住（README「M8 連續穿越」節），進行中的回程也會停止（README「M7 正規回程」節的「回程已停止，回家的選擇已保留。」）。也就是說，別人停用你的原艙，會讓你在其他宇宙的人回不了家。
  - 停用也是永久封存唯一解除路徑的第一步：停用並斷電，等 OFF 之後再拆 Controller。
- 拆除：
  - 條件只有「創造模式、非旁觀、原艙身分、已 OFF、保護已解除」（`ChamberMaintenanceInteraction.java:40-74`）。
  - 方塊硬度比照基岩（`ModBlocks.java:14-19`），生存模式挖不動。所以在生存伺服器上，「只限創造模式」實際上約等於「只限能切換創造模式的人」（推論）。全員創造模式的伺服器上，任何人都能拆別人已斷電的原艙。
  - 拆除成功後，registry 直接刪掉這筆紀錄（`ChamberRegistry.java:119-129`）。
- 艙沒有擁有者資料：
  - `ChamberRecord` 的 9 個欄位沒有玩家 UUID（`ChamberRecord.java:10-19`）；Controller 的 block entity NBT 也沒有（`ChamberControllerBlockEntity.java:146-169`）。
  - Controller 沒有覆寫 `onPlaced`。原版的 `Block.onPlaced(World, BlockPos, BlockState, LivingEntity, ItemStack)` 可以用。
  - 註冊發生在「供電且結構有效」的那一刻（`ChamberPowerCoordinator.java:90-103`），當時沒有玩家，所以擁有者只能在放置時記進 block entity，再於註冊時帶進 registry。
  - Controller 目前沒有生存配方，伺服器上常由管理員代為放置（推論）。
- 單人世界沒開作弊時，主機的權限等級推論是 0（依原版行為的記憶，沒有反組譯核對）。只用 OP 判斷的話，單人玩家會連自己的艙都停用不了，所以需要「單人主機一律可」之類的規則（`MinecraftServer.isHost`／`isSingleplayer`）。
- 設計文件 §4.1「Origin ownership」講的是哪個宇宙有權停用與拆除（只有原艙那一端），不是哪個玩家。`D:1455` 在資料模型註明 owner/creator metadata if later required；`D:2304` 把 ownership UI 列為 §29.1 的開放問題。

### 做過的選項與代價（第 8 題的四個選項）

- 擁有者加 OP：
  - 放置時把放置者記進 block entity，註冊時帶進 registry。
  - registry 有兩種做法：升到 `SchemaVersion=3`（舊版會拒絕整份），或沿用 schema 2 加選填欄位（舊版讀得到，但存檔時會把欄位丟掉）。
  - 要一併決定舊艙（沒有擁有者）怎麼辦：只讓 OP 管、維持任何人可管、讓第一個操作的人認領（不建議）。
  - 不必碰 T4 檔（推論）。
- 只有 OP（單人主機一律可）：不改存檔，只加權限判斷。
- 擁有者加 OP 只管停用：拆除維持現狀。
- 維持現狀：不改程式。M9 採這一項（第 12 題）。

### M9 的處理

- 不改程式。
- README：第 12 題選項說明寫，「任何人都能停用別人的原艙」「全員創造的伺服器任何人都能拆已斷電的艙」留在 README 已知限制。但 controller 在 `e0e6b3d` 核對時，README 並沒有寫這兩點；研究稿說 README 有，實際找不到。所以「留在」讀成「補寫」：M9 的 README 補寫這兩點已知限制。這是 controller 的讀法，不是使用者裁示。第 27 題之後再加一點：多人伺服器上任何人都能拆走別人沒通電、閒置的艙（生存模式也挖得動，第 23 題）；它和上面第二點有重疊，字句由 spec 定（spec v1.1 寫成三點）。
- spec：M7 spec v1.6 E（`S7:527`「權限屬 M8」）與 M8 spec（`S8:791`）把權限延後到下一個 milestone。M9 spec 要寫明 M9 不做權限、也沒有排程。這是 controller 的決定，不是使用者裁示。

## 沿用 M8 的常駐規則（第 15 題「全部沿用，開工時修跨午夜（建議）」；跨午夜的範圍見第 16 題）

（2026-12-11 起：驗證與審查的門檻改依本檔「使用者裁示：輕量驗證與開發節奏」節；本節其餘內容保留為歷史。）

以下是 M8 note「沿用 M7 的常駐規則」節各點在 M9 的對應。對應方式與 M8 專屬字眼的換算，是 controller 依第 15 題寫的，不是使用者逐條裁示。各規則的原文在 AGENTS「目前接手入口」下方的各常駐規則段、M7 note 與 M8 note。

- ① 只以 Windows 驗證：AGENTS「Windows 優先驗證（使用者 2026-11-24）」段原樣沿用。結案只要求本機 Windows 的門檻與 CI 的 Windows 各 job success；Ubuntu 的結果照錄一行，不採計、不修。
- ② AccessDenied：AGENTS「M7 Windows atomic-move AccessDenied 單次重跑規則」，連同 2026-11-25 的擴充與 2026-12-01 改為兩次的額度，原樣沿用。額度是每個 M9 code pin 各 2 次；M8 各 pin 的計數不帶入，只改 docs 也不重置。
- ③ M5 熔岩偶發：AGENTS 的 CI 與本機完整 run-all 兩段原樣沿用。本機完整 run-all 的重跑額度是每個 M9 code pin 1 次，M8 的計數不帶入。
- ④ CI 單一 job 重跑：每個 commit 一次（含只改文件的 commit）。需要有證據指向環境；「環境證據」的範圍照使用者 2026-12-07 的裁示（M8 note「plan 採用與使用者裁示（2026-12-07）」節第 6 題）。
- ⑤ 完整回歸變慢逾時：AGENTS「M8 完整回歸變慢逾時的單次重跑規則」段，每個 M9 code pin 1 次。
- ⑥ 收斂與節奏：照 M8 的做法（M8 note 的⑤）。
  - 完成定義四件事：
    - (a) 玩家用正常操作就能遇到並看到 M9 的五件事：準備逾時取消與等待提示、出發被拒的提示、重建後接管舊外殼、新外觀（含合金外殼，第 22、23 題）、生存模式取得材料、蓋出並拆除一座艙（合金外殼、門板、Controller；第 21～23 題追加）；
    - (b) 最終 code pin 的本機 Windows 完整 run-all 自然 `END ALL exit=0`，同 SHA CI 的 Windows 各 job 全 success；
    - (c) 人工 smoke 有結果；
    - (d) main ff-only 與 tag `m9`，實際執行時各自另問。
  - (a) 的措辭是 controller 的換算，binding spec 起草時以本節為準。
  - 收斂裁示第 0 條的限制句照用：「不在這四件事裡的工作，除非是審查的 Critical／Important，一律不做。」
  - 下列三件是使用者裁示範圍內的交付，不算「這四件事以外的工作」：試玩版（第 3 題）、README 補寫權限的已知限制（第 12 題兩點，加上第 27 題一點）、外觀材質截圖交使用者確認（第 6 題）。這是 controller 的讀法，不是使用者裁示。
  - 每片一個實作、規格與品質兩席審查並行；fix round 只由提出的那一席窄審。
  - Minor 同輪修，或併到下一片 Step 0，不送複審。task 結案時還沒做的，以及整分支審查的 Minor，列進本檔「M9 已知限制與技術債」表。
  - push 之後不等同 SHA CI 就開下一片，CI 在背景讀回。
  - 每個 task 的結案文件只做一次，一個起草加一席審查。
  - 最後一個 task 比照 M7 收斂裁示第 5 條。
  - 其餘照 M8 note「沿用 M7 的常駐規則」節的⑤，上面不是完整清單。包括：
    - 第 3 條：不回補前面 task 的證據；以各 task 的結案為準，不以核取框數量為準；
    - 第 8 條：盤點與彙整由子代理自己讀檔，不再往下開子代理；note 的結案節只記最終證據；
    - 第 9 條的底線：Critical／Important 清零才往下、原判保留、不假造、git 規則；
    - 執行節奏：權限內自己決定並記錄。
- ⑦ 仍要問使用者：改 spec、縮小驗收、放寬時限、加 CI 段、改 T4 檔。
  - T4 檔的範圍照 M8 note 的⑥：`HomeClosure.java`、`HomeRootFence.java`、`HomeRootTickets.java`，以及其中列出的 T4 testmod 檔。
  - 做法：M9 plan 若列出要改這些檔，在 plan 審查清零之後、實作之前，就這些檔問使用者一次；實作中才發現要改時，改之前先問。
  - 已知要改的是 `HomeClosure`（第 9 題的一般門逾時取消，選項說明已寫「plan 寫好後會再請你確認改法」）。
- push 與重跑 CI 避開本機 06:45～08:00（controller 的執行規則）。
- 長時間回歸啟動前，先核對 Windows Update 有沒有待重開機。這不在第 15 題列出的規則裡，是 controller 的執行規則，出處是 M8 T15 的教訓（AGENTS 歷史 M8 段）。
- 驗證分段：既有 M7 十段 GameTest 與 `Scale` 照跑。M9 新增的 GameTest 放進所屬類別的段；要新增段時依⑦先問使用者。Windows default GameTest 步驟上限 45 分鐘、Ubuntu 略過沒有本平台案例的段，都照現行設定。
- 「完整回歸不得跨本機午夜」：2026-12-10 已取消（controller 依第 15、16 題的決定）。條件是 Step0b 審查清零、同 SHA CI 的 Windows 各 job 全 success，兩者都已達成（CI 48489086329），見「（歷史）接手核實、Step0b 收尾、第 22～36 題、spec 與 plan 採用」節。真的跨午夜又因讀 log 失敗時，保留原判、恢復這條限制並回報使用者。

## 不在 M9 範圍

- 停用與拆除權限（第 8、12 題）。見「權限：現況與做法」節。
- 離線參與者：另開 milestone（第 2 題）。
- 另外三種沒有上限的等待（第 10 題未選）：兩次 `/reload` 重疊後新宇宙一直等到重開服、回程檢查票的無限退避（T4 檔 `HomeRootTickets`）、收尾時當站投影艙不完整讓整座艙一直忙碌。
- 外觀：
  - 走廊門拼大圖（第 13 題未選）；
  - 裝飾方塊、照概念圖改結構（第 5 題未選）；
  - 真正的自發光（第 7 題未選）；
  - 「永久封存」獨立燈號（第 14 題未選）；
  - （已取代）概念圖上門框旁的燈條與角落燈點（第 28 題未選）：第 38 題選「全做（建議）」，門框直燈條與燈點都已在 T6A 做進 M9（spec 文末修訂 R-3），這一點不再是範圍外。
  - 投影艙另一種樣子（第 29 題未選）。
- 重建的艙繼承舊身分，或新艙不抽舊艙去過的宇宙（第 11 題未選）。
- M8 note「不在 M8 範圍」節與「M8 已知限制與技術債」表的其他項目。M9 的審查判為 Critical／Important 時才處理。

## 流程

（2026-12-11 起：驗證與審查的門檻改依本檔「使用者裁示：輕量驗證與開發節奏」節；本節其餘內容保留為歷史。）

依第 15 題「照 M8 的做法」，沿用 M8 note「流程」節（controller 的讀法）：

- 先 binding spec，經獨立審查 C/I 清零；再寫 plan，經獨立審查 C/I 清零；之後用 Subagent-Driven Development 實作。審查清零就接著往下做，不另等整份核可；本檔沒有涵蓋、需要使用者決定的玩法問題才停下來問。
- production 改動走完整門檻：
  - 具名 RED→GREEN；
  - plan 列出的 mutation；
  - focused；
  - Windows 本機完整回歸（`pwsh -NoProfile -File scripts/verification/run-all.ps1`，要自然 `END ALL exit=0`）；
  - push 後同 SHA CI 的 Windows 各 job success。
- 只改測試、腳本或文件：一席審查、定向驗證、CI，不做 mutation 與本機完整回歸。
- 外觀另有一道門檻：材質與模型在測試世界截圖，交使用者確認後才定稿（第 6 題）。
- 正常 push 有持續授權。合併 main、打 tag、人工代操作、退役 worktree、刪除備份，各自另問使用者。
- binding spec 的路徑是 `docs/superpowers/specs/2026-12-10-m9-chamber-polish-design.md`，plan 是 `docs/superpowers/plans/2026-12-10-m9-chamber-polish.md`，SDD workspace 是 `.superpowers/sdd/2026-12-10-m9-chamber-polish/`（gitignored）。

## M9 已知限制與技術債

| 項目 | 類別 | 出處 |
| --- | --- | --- |
| 跨本機午夜時檢查變弱（B3）：`ci-rule-check.ps1:164` 的 M6 fixture 只放單一 `latest.log`，輪替檔不進 fixture | 驗證腳本 | Step0b 盤點 B3；第 16 題 |
| 跨本機午夜時檢查變弱（B4）：`build.yml:917` CI `windows-native` 的 M6 GameTest 讀單一 `latest.log`（只在 UTC 午夜、本機 08:00 前後） | CI workflow | Step0b 盤點 B4；第 16 題 |
| 跨本機午夜時檢查變弱（B5）：`build.yml:929` 同 job 的 M6 精確集合驗證讀單一 `latest.log` | CI workflow | Step0b 盤點 B5；第 16 題 |
| 共用 `gate-evidence.ps1` 的 `Read-GateLogBytes`（:31-39）不驗 gzip 結尾框架，截斷的輪替檔會被靜默縮短 | 驗證腳本 | Step0b 審查 M-1 |
| `m6-summary.json` 的 `logSha256` 在 run-all 的 M6 gate 改成 `runtime-full.log` 的 hash；手動 oracle `m6-refresh-seal-check.ps1:28-29` 跨日時會 `LOG_HASH` 失敗（不在 run-all／CI） | 驗證腳本 | Step0b 審查 M-2 |
| 證據路徑最深約 297 字元（超過 260）；本機 `LongPathsEnabled=1` 沒問題，不支援長路徑的工具（例如退役工作樹時的 `git worktree remove`）可能失敗 | 環境 | Step0b 審查 M-3 |
| SelfTest 小缺口：`runtimeLogError` 分支沒有案例、損壞輪替檔只比錯因前綴、M4 沒有「未變的舊 archive」案例 | 驗證腳本 | Step0b 審查 M-4 |
| `Read-M7RuntimeLog` 沒有斷言啟動前快照為空、所有 piece 都被選入（目前靠 hash 鏈保證） | 驗證腳本 | Step0b 審查 M-5 |
| 讀當次日誌的 helper 已有 4 份幾乎相同的複本 | 驗證腳本 | Step0b 審查 M-6 |
| 指令或其他 mod 直接呼叫 `World.breakBlock`（掉落）破壞受保護的艙格時，方塊仍在，但會掉出一份（原版推論；和 `/setblock … destroy` 同一類）；README 的已知限制補一句 | 玩法（已知行為） | spec 勘誤 E-1；第 36 題 |
| `HomeJournalBudget.close(HomeSessionRecord, CloseReason)`（`HomeJournalBudget.java:202-211`）的 `default` 沒改成窮舉 switch，`:149-150`、`:184-185` 的 `CloseReason` 略過清單（迴圈裡的 `continue`）也沒有逐值處理（之後加 enum 值不會在編譯時提醒） | 程式 | T2 品質席 Q-M3 |
| 近 16 MiB 頂格的 PREPARE_TIMEOUT 正式提交沒有自動測試；JUnit 以 fits 比較加頂格 padding 寫出，容量檢查和正式提交走同一個 `requireReserved`（T11 不測近 16 MiB） | 測試 | T2 規格席 S-M1 |
| `ChamberPowerCoordinator` 的 4 個 INVALID 分支改走 `settle`，只有身分不符那一處有殺手（m13）；另外三處（role 為空或不是 ORIGIN；未登記而且沒電、未載入或結構無效；登記結果不是 CREATED）改回 `changeState` 推論不會被測試抓到（讀碼，沒有跑 mutation）。行號在 `a3ae53b` 是 :104、:115、:122、:127，`6c60434` 之後是 :106、:117、:124、:129 | 測試 | T4 品質席 Q-M2、窄審觀察 1 |
| 原艙與投影「bounds 未載入不轉、不載入 chunk」沒有自動測試 | 測試 | T5 品質席 Q-M1(b) |
| 外觀維護寫入（拼板、燈號、外殼轉換）丟出例外時「只記 WARN、不擋協調」沒有例外注入測試；寫到一半丟出時已寫的格數不進 INFO | 測試 | T5 品質席 Q-M2 |
| 原艙與投影兩個分支每次刷新都驗兩次結構：原艙是拼板與外殼轉換各呼叫一次 `ChamberDetector.validate`；投影是 `entry.verifiedOrDead()`（經 `HomeEndpointAuthority.inspectEntry`，VALID 已含 `validate`）之後 `appearance` 又呼叫一次（`ChamberPowerCoordinator.java:104-107`，已核實與 Dead 的投影每 20 ticks 多讀 218 格） | 程式 | T5 品質席 Q-M5（T6 Step 0 沒做：合成一次會把它搬出 `appearance` 的例外保護）；投影分支是 T15 整分支品質席 M-2 |
| `M9AppearanceWriteGuardTest#appearanceWritesUseChamberFlags` 的 `LAMP` 與 `DECO` 樣式漏全限定名寫法（`dev.quantumchamber.chamber.ChamberControllerBlock.LAMP`、`…AdaptiveAlloyBlock.DECO`；另兩個方法的 `PANEL`、`LAMP` 樣式已收全限定名），`getDefaultState()` 配別的旗標也抓不到；collapse package 不在掃描範圍；合金的 `facing` 沒有原始碼守門（依輕量裁示不再新增） | 測試 | T5 品質席 Q-M6；T6A 以 `deco`＋`facing` 取代 `strip`（樣式變數名仍是 `stripWrite`），原字句的 `STRIP` 依 T15 整分支品質席 M-8 與讀碼更正 |
| 測試 gateway（`LampGateway`、既有 `RecordingGateway`）對其他艙沒有一律轉交，仍有依執行順序互相干擾的殘留風險 | 測試 | T5 品質席 Q-M7 |
| 投影剛寫出、協調器第一次刷新之前 Controller 仍是 ORIGIN，gateway 判成未核實 | 程式（既有行為） | T5 實作者與品質席的觀察 |
| 投影外殼轉換的 INFO 沒有艙體 UUID（要另查一次才拿得到） | 程式 | T5 品質席 Q-M3（T6 Step 0 只補斷言） |
| 生存拆控制器不走原版 `onBreak`／`afterBreak`：鎬子不扣耐久、不記 `Stats.MINED`、不扣飢餓，其他玩家看不到破壞的粒子與聲音；Fabric 的 `CANCELED` 事件照樣觸發（方塊其實已移除），`AFTER` 不觸發。T15 在 README 已知行為補一句 | 玩法（已知行為） | T6 controller 的決定（不扣耐久）、一席 M-2 |
| 生存拆控制器時身分核對失敗，送的是 `m9.mine_refused`（說有電或使用中），原因說錯；可改送既有的 `maintenance.dismantle_identity_mismatch` | 玩法（已知限制） | T6 一席 M-3 |
| `SurvivalMining.permits` 有 10 個位置參數（7 個 boolean），參數寫錯位置也能編譯；之後可改成小 record | 程式 | T6 一席 M-4 |
| `permitsMining` 把 `attachedRegistry` 轉成「registry 健康」的接線沒有測試，JUnit 只驗純函式 | 測試 | T6 一席 M-5 |
| `ChamberProtectionService` 新方法 `attachedRegistry` 的判斷和 `originAt` 重複，名稱也和欄位相同 | 程式 | T6 一席 M-6 |
| M9 的 GameTest 輔助方法在 `M1ChamberGameTests`、`M5UniverseProjectionGameTests` 各有一份，`M7HomeEntryGameTests` 另寫一份 `Hud.of` 的過濾 | 測試 | T6 一席 M-9 |
| M5 GameTest 等 PASSAGE_READY 多用 400 tick，CI 上預載 4 chunk 的中位數已到 274 tick，餘裕偏少（T6A 的新案曾因此在 CI 失敗） | 測試 | CI 48760637330 |
| `StartRejectionNotices` 的去重紀錄在 Controller 被拆或 chunk 卸載之後留到停服（每筆很小、數量有上限） | 程式 | T8 一席 M-2 |
| 投影艙 `requireHealthy` → JOURNAL_UNAVAILABLE 的分支沒有 JUnit 或 GameTest | 測試 | T8 一席 M-3 |
| 走廊預留裡不是容量的拒絕（registry 不健康、cohort 缺 QuantumState、權威不符）也顯示「走廊容量已滿」；符合 spec 3.2 字面，預覽剛通過、同一 tick 內幾乎遇不到 | 玩法（已知限制） | T8 一席 M-4 |
| H03 的人工 smoke 要用不會移除甲效果的原因造出「甲回、乙未回」；甲若是喝牛奶或藥效到期被送回，就沒有 QuantumState，A 的預覽不通過、看不到提示（T15 的操作說明寫明） | 人工 smoke | T8 一席 M-6 |
| `scripts/verification/m2-cohort-failure-adapter.ps1:196` 的 anchor 唯一性檢查在 T8 之前就失敗（7 個情境都是，`c20a5b1` 也一樣）；開發入口，不在 run-all 與 CI | 驗證腳本 | T8 Step 0 |
| 等待提示在 `CollapseService.java:656`、`HomePassage.java:238` 的提早 return 路徑上會少送（例如準備完成後等 READY 前置條件時，參與者關門的終局寫入失敗、`track.backoff` 讓 `ready()` 先 return，整段退避期不送）；只會少送、不會送錯 | 玩法（已知限制） | T9 一席 M-1 |
| `PrepareWaitNotices` 的 DEBUG 用 `TICK_LOG_MARKER`、沒帶 session | 程式 | T9 一席 M-4 |
| T9 測試的 `damageEachTick` 兩份重複、反射路徑重複、多處完整類名沒用 import | 測試 | T9 一席 M-6 |
| M5 LOADING、OCCUPIED 兩案在 `[since+403, ready)`、`[first+203, ready)` 不再檢查提示形狀（時點錯位的提示會漏網；時點規則另有 JUnit 與其他窗口守著） | 測試 | T9 修正輪 1 窄審 F1-M2 |
| 舊列準備逾時的取消退避跨 PREPARE 段落累積、不重設；前幾段若已把延遲推到 12000，後一段可能拖到約 6000＋12000 ticks 才取消（spec 只寫 per-SID 退避，不違反；要收緊先問使用者） | 玩法（已知行為） | T10 品質席 M-4 |
| `LegacyPrepareTimeout.afterTick` 每個 tick 都複製兩份 legacy map（`journal.records()`、`flushedRecords()`，`SessionRecoveryState.java:331-337`），即使沒有待處理的 SID；修法是開頭三個集合都空時直接 return（T11 Step 0 已改成每個 tick 只取一次，原字句「每一筆都重新複製」是 T10 時的情形） | 程式 | T10 品質席 M-5；字句依 T15 整分支品質席 M-3 更正 |
| 等 chunk 載入才補設的 latch（[D-29]）若期間正常停服會遺失，也可能補到同艙新開的 session 上（都只會更嚴，實際走不到） | 程式（防禦性分支） | T10 品質席 M-6 |
| `LegacyPrepareTimeout` 兩處 log 字句和實際行為不完全相符（沒換新時也寫「從 0 起算」；收斂成移除的 INFO 寫「由正規化改為一般開門」） | 程式 | T10 品質席 M-8 |
| V04「只斷電再供電不出發」本身沒有鑑別力（那時門開著、P 也沒有量子狀態效果；latch 與比較器另有直接斷言） | 測試 | T10 規格席 M-5 |
| 一般門列的取消退避（`HomePassage.Row.cancelBackoff`）同樣跨 PREPARE 段落累積、不重設（同 T10 品質席 M-4；要收緊先問使用者） | 玩法（已知行為） | T11 品質席 M-4 |
| 接管寫入排在 §9.2 相交檢查之前（spec 4.3 的順序）：舊艙 X 只有 PENDING、又與另一座已拆艙 Z 的 COMPLETE 相交時，Y 會先接管成 COMPLETE 再被永久封存，留下一筆沒寫過方塊卻受保護的 COMPLETE（極少見；不壞檔、不致死）。不會波及活著的艙：活著的原艙不能相交，所以相交的另一座艙 Z 必定已拆除 | 程式（已知限制） | T12 品質席 M-1；理由依 T15 整分支品質席補 |
| `CollapseAuthorities.takeoverUncheckpointed`、`TakeoverJudgment.Root`／`Verdict` 為了 testmod 設成 public；另有 `CollapseAuthorities.writeTakeover`（會改 ledger 的 checked 寫入入口，production 唯一的呼叫端在同一個 package）與 `ProjectionProtectionIndex.currentSnapshot()`（只給 JUnit 觀察快照）也只為測試開放 | 程式 | T12 品質席 M-6；後兩項是 T15 整分支品質席 M-6 |
| （已處理）spec [D-9] 理由欄「已拆除艙的一般門旅程會照常走完」與第 14 節「接管要等」字句不準：TAKEOVER 等待在遊戲內推論不可達，保留為防禦。使用者第十六次第 1 題選「三處都照實更正（建議）」，寫成 spec 文末勘誤 E-2（同一題另處理 [D-29] 的 E-3、一般門列不會回 RESTORED 的 E-4） | spec 字句 | T12 品質席 M-8（I-1 前提再核）；T15 整分支規格席 Q-1～Q-3 |
| spec 2.3 把一般門列的「寫出結果不明」寫成 ROLL_FORWARD_PENDING 與 QUARANTINED，但 `latchHomeClose` 只回 COMMITTED 或 ROLL_FORWARD_PENDING，一般門列不會出現 QUARANTINED（處置相同、沒有實害；不在使用者 T15 第 1 題的三處內，要改 spec 字句再問） | spec 字句 | T15 勘誤核對的觀察 |
| `SiteOwnership.owner` 每次呼叫都先加鎖取去重 set（只有例外路徑用得到）；去重鍵不含位置，WARN 沒寫「之後不再記」 | 程式 | T14 品質席 M-2 |
| `M6UniverseRecoveryProbe`、`M7HomeClosurePhases`（T4 檔）的屬性隔離斷言沒加 `m9takeover` 前綴（實務上不會混） | 測試 | T14 品質席 M-6 |
| takeover 鏈的 `shellProtectedAtStart` 是抽樣核對；`ended()` 比 M5 的 `expectEnd` 少 `activeWorldKeyIsTheDestination`、`oneUniverseWorld`（V17 不要求） | 測試 | T14 規格席 M-4、M-5 |
| `ProjectionTakeover` 的 site 對齊每個 PREPARE tick 都掃整份已確認 ledger 兩遍（`atSite` 對 `confirmedProjections()` 逐筆比對、每筆建一個 `Site`；`reconcileSite` 另建兩個 map），沒有接管的一般修復也會走到；只是 CPU 與配置成本，隨 ledger 筆數成長，不影響正確性 | 程式（效能） | T15 整分支品質席 M-1 |
| `LegacyPrepareTimeout` 與 `GeneralPrepareTimeout` 重複：`attemptCancel` 逐字相同、`Next` 的三個值與語意相同、`lastWait` 的三段邏輯相同；之後改其中一份（例如收緊取消退避跨段累積）時容易只改一邊。可移到 `PrepareTimeout` 共用 | 程式 | T15 整分支品質席 M-4 |
| `GeneralPrepareTimeout.unchanged` 是 T4 檔 `HomeClosure.settled` 的逐字複本（保護檔不能放寬可見性，只能複製）；兩份條件分歧時，一般門列逾時的 ADVANCE／HALT 分類會錯。之後若要改 `HomeClosure`（先問使用者），順便把 `settled` 改成 package-private 共用 | 程式 | T11 品質席 M-6（T12 Step 0 以註解處理）；T15 整分支品質席 M-5 |
| `ChamberPowerCoordinator` 在 M9 由 467 行增到 648 行：外觀維護（拼板、燈號、外殼轉換、失敗去重）和供電協調混在同一個類別。之後可抽成 `ChamberAppearance`（保留 `maintainProjectionAppearance` 的簽章，testmod mixin 以它為目標） | 程式（健康） | T15 整分支品質席 M-7 |
| （已處理）spec 字句與已核准的做法不同步（都不涉玩法、不是縮小驗收）：V01 的常數名 `PREPARE_TIMEOUT_TICKS`（程式是 `PrepareTimeout.LIMIT_TICKS`，值都是 6000）；V08「逐點」與 V32「另以原始碼守門」（依輕量裁示改成對照表 JUnit 加行為案）；第 12 節 `ChamberProtectionService.java`「不改」（T6 加了 package-private 的 `attachedRegistry`，已接受的偏離）；第 15 節的 `strip=true`（已被 R-14 取代）；2.5 的 HOME 表（見下一列）；plan 第 9 節 V17 列的「AST 抽出的新核對段」（T14 依輕量裁示沒做）。使用者第十八次第 4 題同意，寫成 spec 文末勘誤 E-5～E-10 | spec 字句 | T15 整分支規格席 M-3 |
| （已處理）`HomeWait` 把 `RootStatus.LOW` 也歸成 ROOT（`HomeWait.java:23`），spec 2.5 的 HOME 表只寫 UNKNOWN；PREPARE 以 `requirePower=false` 核對，推論不會回 LOW，無實害。使用者第十八次第 4 題同意，寫成 spec 文末勘誤 E-9 | spec 字句 | T15 整分支規格席 M-6 |
| `WorldChamberBlockView.java:22` 的 Javadoc 仍寫「合金不論 `strip`」（行為正確） | 程式（註解） | T15 整分支規格席 M-4 |
| 被拒原因 DATA_UNAVAILABLE 的字句說「暫時」，但候選資料檔遺失或損壞（重啟也不會恢復）時也是這一句（`SuperpositionSessionManager.java:666-680` 把候選 context 凍結失敗一律記成 DATA_UNAVAILABLE）；字句不改，README 的已知限制寫明 | 玩法（已知限制） | T15 整分支規格席 Q-4、M-5；使用者第十六次第 2 題 |
| `4092727`（T14 結案文件，程式同 `e681064`）的 push CI 48930781127 `windows-native` 失敗：M5 104 案中 4 案「有界等待逾時（至 tick 407）：沒有提交 PASSAGE_READY」（`passage_transfer_recovery_required_seals_and_keeps_the_crossed_receipt`、`passage_closed_by_the_one_who_stayed_skips_the_one_who_crossed`、`passage_recovery_seal_write_failure_closes_the_passage_until_another_flush`，以及 M9 新案 `m9_origin_lamp_passage`），M6 步驟以 `M6_SCOPE_MISMATCH（m5）` 連帶失敗。同程式的 push CI 48930576103 `windows-native` success（Ubuntu 不採計）、本機 Tier 3 M5 104／104，判為 CI 機器慢造成的 400 tick 等待逾時（不是熔岩簽章），原判保留、不重跑。`m9_origin_lamp_passage` 沿用同一個 400 tick 等待，CI 慢時會偶發（同上方「M5 GameTest 等 PASSAGE_READY 多用 400 tick」那一列） | 測試（CI 偶發） | M9 SDD `progress.md`（12-12 23:0x） |
| Tier 3 前四次的失敗（原判、root 保留；都不是 M9 production 的問題）：`run-all-8be3cf69…`（`4092727`）summary 認不出 per-test begin 呼叫逗號後的空格（testmod 寫法，修在 `e3203c4`）；`run-all-8023c1a1…`（`771b1db`）M2 既有案在真實 Windows AccessDenied 之後斷言失敗（`e3203c4` 的額度用 1／2）；`run-all-931d7d1f…`、`run-all-8a7f8428…` 伺服器啟動時綁不到埠（`SocketException: No buffer space available`，遊戲程式還沒開始；開機 64 小時，推論是長時間開機後的系統資源狀態，未證實；使用者重開機後第五次通過） | 環境／測試 | M9 SDD `progress.md`（Tier 3 節）；第十七次 |
| 人工 smoke 開發開關（`c7ec5b8`）的四種防呆（`M9_SMOKE_SWITCH_OUTSIDE_SMOKE_RUN`、`M9_SMOKE_SWITCH_VALUE`、`M9_SMOKE_RUN_FLAGS_MIXED`、`M9_SMOKE_SWITCH_UNKNOWN`）與 Gradle 的兩個檢查（`-P` 值、`-PsmokeNonce` 必填）沒有實跑負控，只有讀碼（開關審查 1-5 讀碼判定正確，依輕量裁示不補）；啟動與連線用的 harness 腳本只在 M9 SDD（gitignored） | 測試（開發工具） | T15 開關實作者回報（M9 SDD `t15/smoke-switch.md`） |
| `build.gradle` 的 run `smokeServer` 沒有設 `ideConfigGenerated false`：Loom 會為它產生 IDE 執行設定，從 IDE 直接啟動時不經 `doFirst`，略過 nonce 檢查、落在共用的 `run/smoke-server-disabled`，而且帶著 `smoke.run=true`（同檔 `clientProbe`／`serverProbe` 有設，m3～m9 各 probe 沒設）；驗證 README 寫明只用 `gradlew.bat runSmokeServer` 啟動 | 開發工具 | T15 開關一席 M-4 |
| `M9SmokeSwitches.blockNewHomeRows` 以完整類名寫 `java.util.Map`、`JournalSession`，與同檔的 import 風格不一致（不影響行為） | 測試（開發工具） | T15 開關一席 M-6 |
| `M9SmokeSwitches` 的 `journalWarned` 設定後不重設：journal 恢復之後再讀不到，不會再記 WARN | 測試（開發工具） | T15 開關一席 M-6 |
| `M9SmokeSwitches` 的 `SERVER_STOPPING` 只清 `prepareHeld`，沒清 `ROOT_BLOCKED` 與 `blockRootFull` 的登記（一個 JVM 只跑一次 dedicated server，沒有實際影響） | 測試（開發工具） | T15 開關一席 M-6 |
| `M9SmokePrepareHoldMixin` 登記在 testmod 共用的 mixin 設定，所有帶 testmod 的 JVM 都套用（沒開關時是 no-op）；要讓 GameTest 的 bytecode 完全不變，可改成只在 smoke run 啟用的獨立 mixin 設定 | 測試（開發工具） | T15 開關一席 1-7 |
| 走廊裡有參與者斷線時，整組返還照規則進行（玩家行為正確），但伺服器記一則附整段 stack trace 的 WARN：`IllegalStateException: 活動中的來源身分或完整cohort效果失效`（`SuperpositionSessionManager.java:1568`）。2026-09-29 `541295a` 把藥效到期或被解除的情況改成不帶 stack 的 INFO，其他原因（例如斷線）照舊記帶 stack 的 WARN；M9 之前就有，不是 M9 引入。正常遊玩的情況被記成像故障，與 M7 技術債表「走廊死亡的 WARN 帶 stack trace」同類 | 程式（log） | T15 人工 smoke H03（2026-12-12 23:35:00，`logs\server-r3-QC-M9-MP.log`） |
| 平行宇宙裡生存挖投影艙、放開左鍵的那一刻，伺服器記一則原版 WARN「Mismatch in destroy block pos: class_2338{x=0, y=0, z=0} class_2338{…}」。推論：開始挖時已被拒（spec 6.1.7 開始挖的閘門），伺服器沒有記下挖掘位置，原版處理中止時留下這則；玩家看到的行為正確（沒有裂痕、看到「投影艙與走廊的方塊挖不動。」） | 程式（log） | T15 人工 smoke H08（2026-12-13 01:34:01，`logs\server-b1-QC-M9-SURV.log`） |

## 下一步

1. （已完成）Step0 `52ef854` 已 push，同 SHA CI 48475460960 的 Windows 各 job 全 success（見「Step0 的同 SHA CI」）。
2. Step0b，修跨午夜（第 15、16、20 題；已結案，見「（歷史）接手核實、Step0b 收尾、第 22～36 題、spec 與 plan 採用」節）：
   - 起因：`scripts/verification/m7-ci-gametest.ps1` 第 213～215 行只讀 `raw/runtime/logs/latest.log` 找 mod 清單；phase 跨過本機午夜時，log4j 會把舊內容輪替成 `.log.gz`，造成 `M7_RUNTIME_MODS` 誤判。
   - 改法：沿用 `gate-evidence.ps1` 與 M7 T7-3 已修的 `m7-home-probe.ps1` 的做法，連同 phase 開始之後輪替出的 `.log.gz` 一起讀。SelfTest 補合成的跨日正例與負控，經一席審查、定向驗證、CI。修改範圍見本點下方，依第 16 題是三支腳本加 `gates.ps1` 一行。
   - 經過：先唯讀盤點 `scripts/verification` 裡其他讀 runtime log 的地方，含同一行呼叫的 `Assert-M6Runtime`；如果完整回歸還有別的腳本會因跨午夜而誤判，修那些腳本就超出第 15 題「只改那支腳本」的範圍，要先問使用者，問之前「不得跨午夜」照舊。先盤點是 controller 的安排，「超出範圍要先問」是 controller 對選項說明的讀法，都不是使用者裁示。
   - 盤點結果（M9 SDD `step0b/inventory.md`）：跨午夜會誤判失敗的有 3 處：`m7-ci-gametest.ps1:213-215`（mod 清單）、`m4-recovery-probe.ps1:86-93`（`readback-fault` phase 讀複製的單一 `latest.log`，要求 exact stack 存在、ERROR 恰兩則）、`run-all.ps1:503-506`（summary 重讀同一份檔）。另有 5 處經 `Assert-M6Runtime` 讀單一 `latest.log`，跨午夜時檢查會變弱：它檢查的兩個標記都在停服時才寫，推論實際風險低。所以只改 `m7-ci-gametest.ps1` 不足以取消午夜限制。controller 因此再問使用者一題，使用者選「改三支，取消午夜限制（建議）」，原文見「範圍裁示」節第 16 題。
   - Step0b 的範圍：`m7-ci-gametest.ps1`、`m4-recovery-probe.ps1`、`run-all.ps1`，加 `gates.ps1` 一行（第 16 題），再加 `ci-rule-check.ps1:107`（第 20 題）。取消「完整回歸不得跨本機午夜」的時機見「（歷史）交接給新對話」節的 Step0b 小節。
   - 變弱的 5 處（盤點的 B1～B5；Ubuntu 的 B6 只列不計）：B1 隨 `m7-ci-gametest.ps1` 的修改消失，B2 由 `gates.ps1` 那一行消除；剩下 fixture 與 workflow 的 B3、B4、B5，共 3 處，列進本檔的技術債表。Step0b 結案時要核實 B1、B2 確實消失。第 16 題選項說明寫「剩下 4 處」，是 controller 撰題時算錯：5 處只扣了 B1，漏扣 `gates.ps1` 那一行消掉的 B2。以盤點的編號為準，剩 3 處。
   - 舊 root 的重放（controller 的決定，不是使用者裁示）：修改之前留下的 M7 root 沒有新的 log manifest。不為了重放舊 root 而加「沒有 manifest 就退回只讀 `latest.log`」的退路，因為那會放寬檢查。定向驗證改為：用修改後的腳本跑一段新的 M7 GameTest，產生新 root，再用 `-VerifyOnly` 重放。
3. （已完成）binding spec 起草 → 獨立審查清零：v1.3 於 2026-12-10 採用。plan → 獨立審查清零 → 問使用者（第 30～36 題，含 T4 檔 `HomeClosure` 的改法）→ 2026-12-10 採用。見「（歷史）接手核實、Step0b 收尾、第 22～36 題、spec 與 plan 採用」節。
4. （已完成）Subagent-Driven Development 實作 T1～T15（含 T6A）：見本檔的「（歷史）T15 結案」節與其後的歷史節；2026-12-11 起依「使用者裁示：輕量驗證與開發節奏」節；逐片進度看 M9 SDD `progress.md`。外觀材質截圖已由使用者確認（T7，第十四次）。
5. （已完成）收尾：Tier 3（第五次通過）、整分支審查（兩席 C0／I0）、spec 勘誤 E-2～E-4、人工 smoke（H01～H08 PASS，H09 選做未做）、試玩版（`QC-test-builds\2026-12-12-c7ec5b8\`）、結案文件 `cbfa710`（一席初審 C0／I2／M11，窄審 Approved C0／I0／M1；同 SHA CI 見「最新：M9 整合與工作樹退役」）。
6. （main、tag、spec 勘誤已完成，2026-12-13）main 以 `--ff-only` 前進到 `cbfa710` 並 push，tag `m9` 打在 `cbfa710`；spec 文末勘誤 E-5～E-10（使用者第十八次）。工作樹在本筆 push 之後退役，結果由下一個 milestone 開工時記錄。main 是否再前進到本筆，另問使用者。
7. M9 之後：先做「測試分層整理」（下一點），再評估 9×9×9 正式結構排在哪個 milestone（使用者第 37 題選「維持 7×7×7，外層玩家自己蓋」，14:5x 原話「9*9*9擬評估甚麼時候蓋，目前先完成到一個段落」）。問下一個 milestone 的範圍時，兩件一起列出，測試分層整理排最前面。
8. 測試分層整理：使用者 2026-12-11 15:5x 原話「M9 收尾後排一個測試分層整理任務，才可以加快開發速度」（起因是問「目前CI都是端到端測試嗎，有做測試分層嗎」）。controller 的讀法：M9 合併之後、下一個功能 milestone 之前排一個獨立任務，目標是縮短 CI 與本機完整回歸、讓 production 改動的回饋更快；M9 收尾問下一個 milestone 的範圍時列在最前面一起確認。M9 期間不做。
