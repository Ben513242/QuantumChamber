# 測試分層整理：設計

- 日期：2026-12-15
- 分支：`codex/test-layering`（工作樹 `.worktrees/test-layering`，從 main `4a4cbfc` 開出）
- 範圍裁示的原文在 `docs/implementation-notes/2026-12-15-test-layering.md`「範圍裁示」節；本檔是依裁示整理的技術設計。
- 不改玩法、不改存檔 schema、不改 binding spec。

## 1. 目的

使用者 2026-12-11：「M9 收尾後排一個測試分層整理任務，才可以加快開發速度」；2026-12-14：「下一個工作是測試分層整理之後再評估 9×9×9 結構」。

依據是使用者全域原則「測試與驗證原則」：
- 每個測試、CI 步驟或保護機制都要說得出防哪個真實風險；說不出就不加。
- CI 綠燈或紅燈就是證據，不另做證據鏈。
- 偶發失敗修掉或隔離成不擋合併的檢查，不靠重跑額度或例外規則。
- 驗證成本要和風險成比例。

## 2. 盤點摘要（main `4a4cbfc`，2026-12-14）

| 項目 | 數字 |
|---|---|
| 開發分支 push CI | 38 分（Windows 只跑 `windows-native`；Ubuntu `build` 照跑、不採計；run 49047842790） |
| main CI | 65 分，關鍵路徑是 `m7-validation` Windows 64.6 分（14 段 GameTest 各自啟動 Gradle 與伺服器；run 49058026246） |
| 重複執行 | `windows-native` 跑兩次 JUnit 全套（`m6-ci-gametest.ps1` 以 `test runGameTestLegacy runGameTestM6 --rerun-tasks` 再跑，約 4.5 分）；M7 Main 段再跑 183 個 M7 JUnit |
| 本機 Tier 3（`run-all.ps1`） | 約 2 時 13 分～2 時 26 分，慢的日子 3 時以上；約 2/3 是原生跨 JVM 鏈 |
| CI 沒涵蓋、只在本機跑的鏈 | M3（9 phase）、M4 恢復（25 phase）、M5 塌縮（67 phase＋M9 接管 2 phase，另含 W10 的 2 phase） |
| 規模 | testmod 約 8 萬行，main 程式約 3.8 萬行；驗證腳本約 7,700 行，其中約 35% 在驗證驗證工具本身；`build.yml` 約 1,460 行，其中約 640 行是內嵌驗證 |
| 已知偶發 | 10 類；本任務要修的三個見第 4 節 |

## 3. 改完之後的分層

| 時機 | 跑什麼 | 判定 |
|---|---|---|
| 每一片（Tier 1，不變） | `gradlew test`＋受影響的 GameTest 類別或段 | Gradle exit code 與 JUnit／GameTest XML |
| 開發分支 push（Tier 2） | `windows-native`（去掉 JUnit 重跑）；Ubuntu `build` 照跑、不採計 | Windows CI 綠或紅 |
| milestone 合併 main 之前（取代 Tier 3） | 在分支上手動 dispatch 重型 CI（含第 6 節新增的跨重啟鏈 job） | CI 綠或紅 |
| 只在存檔格式或塌縮流程有改動時 | 本機跑 W10（m5 舊版存檔 → 現版）：`m5-collapse-probe.ps1 -Only w10` | exit code |

Tier 3（`run-all.ps1`）退場，每個 milestone 不再固定跑本機完整回歸。

## 4. 三個偶發的修法（只改測試、不放寬時限）

| 偶發 | 原因 | 修法 |
|---|---|---|
| M5 熔岩：`projection_invariant_cells_resist_breaking_placing_explosions_pistons_and_fluids` 對照組「`waterMoved=false`、wet=cobblestone」（CI 5 次） | 對照組的水流路徑在宇宙的自然地形裡，附近的自然熔岩流進來和水相遇變成圓石 | 對照組的水流路徑四周以石頭包住，放水之前清掉附近的流體，不再依賴自然地形 |
| M5 等 PASSAGE_READY 400 tick 逾時（CI 3 次，含 M9 的 `m9_origin_lamp_passage`） | 等的是目的地預載的 chunk；載入跟著 CI 機器快慢，預載中位數已到 274 tick | RESOLVE 之後、PREPARE 第一個 tick 之前，test 先在同一個 tick 同步產生預載範圍並以 test ticket 留住（`M5GameTestSupport.generatePreload`，經 `M5UniverseSupport.passageToUniverse`），之後的有界等待只量 PREPARE 本身；400 tick 上限不變。只用在「緊接著等 400 tick 的 PASSAGE_READY」的 13 處（Passage 12、Projection 的 `m9_column_passage_and_projection` 1）；量預載或載入等待的 test（M9 等待提示等）照舊。這樣還不夠時停下來問使用者是否放寬（紅線） |
| M9 `m7_home_m9_general_wait_unstable_windows`「類別不符：Seen[tick=3446, loading]」（CI 1 次，49046105241） | 測試看到重做就放開 entity storage 保留，並假設放開後到下一個時點（最多 200 tick）之前讀完（`M7PrepareWaitGameTests.java:176-177` 的 `established`、`first`）；CI 慢時那個時點仍是 LOADING，遊戲行為正確 | 放開保留之前，先等預載範圍的實體實際讀完（`M5GameTestSupport.entityStorageLoaded`：與 checkpoint 同一個條件但直接讀 entity manager；保留只擋 checkpoint 的判斷、不擋載入），放開的當下原因就成立。判定內容不變：之前的時點只能是載入，之後連續兩則 unstable。`tickLimit` 不變。同一個寫法的 M5 `m5_universe_m9_wait_unstable` 一併改 |

修不掉的偶發才建一個不擋合併的隔離 job（`continue-on-error`），建立時另外報告；預期三個都修得掉，不預先建。

## 5. 拆證據鏈與去重複

測試結果一律看 Gradle 與 probe 的 exit code、JUnit／GameTest XML。

刪除（都只是在驗證驗證工具，或重複執行）：
- 各執行器內嵌的 SelfTest 負控與收據核對：`m7-home-probe.ps1`（使用者 2026-12-15 同意只改這支 T4 檔）、`m6-universe-probe.ps1`、`m6-ci-gametest.ps1`、`m7-ci-gametest.ps1`、`m4-recovery-probe.ps1`。
- 自我驗證工具：`ci-rule-check.ps1`、`m6-harness-safety-check.ps1`、`gradle-task-guard-check.ps1`、`source-remap-init-check.ps1`、`m2-cohort-failure-{fixture,adapter}.ps1` 與 `m2-cohort-failure-oracle.py`（anchor 檢查已壞）、`m6-focused.ps1`。開發入口 `m6-deadline-check.ps1`（只在 `m6-ci-gametest.ps1` 的 SelfTest 裡被呼叫）、`m6-refresh-seal-check.ps1`、`source-remap-check.ps1` 在 S2 逐一判斷：有 CI 或 Gradle 在用、而且防得出真實風險的留，否則刪。
- `build.yml` 內嵌的驗證（約 640 行），改成第 5 節保留項的共用小腳本。
- JUnit 重跑：`windows-native` 的第二次全套、M7 Main 段的 183 個 M7 JUnit。
- `run-all.ps1`、`m8-accept-check.ps1`（Tier 3 退場後用不到）。

保留（每項防一個真實風險）：

| 保留 | 防的風險 | 沒有它會怎樣 |
|---|---|---|
| 每個 job 檢查「XML 的案數不少於預期、失敗 0」；原生鏈檢查「列或 phase 都跑到、失敗 0」 | filter 或段名寫錯，測試沒跑到卻是綠燈 | 回歸在沒跑到的案裡靜默通過 |
| release／sources JAR 不得含 testmod、gametest、fault mixin、probe 類別 | 測試碼混進正式版 | 玩家拿到含測試鉤子的 JAR |
| 不帶 testmod 的伺服器能開服 | 正式版只有在 testmod 在場時才能啟動 | 正式版開不了服 |
| `verifySourceRemap`（Gradle `check`） | sources JAR remap 弄錯 CODEC 欄位 | 發布的原始碼與執行檔不一致 |
| 原生跨 JVM 鏈本身（M6 9 鏈、M7 86 列、第 6 節的三條） | 跨重啟壞檔、吞物 | 只有同一個 JVM 內的測試，抓不到重啟後的狀態錯誤 |

保留項目前的實作位置（瘦身時不能一起刪）：
- 不帶 testmod 開服：`build.yml` 的 main-only step → `m6-ci-main-only.ps1` → `gates.ps1 -Mode Main` → `main-oracle.ps1 -Gate`。`m6-ci-main-only.ps1` 以 AST 從 `m6-ci-gametest.ps1` 取出 `Assert-M6DirectoryPath`、`Assert-M6FreshWorld`，改寫 `m6-ci-gametest.ps1` 時這兩個函式名稱要留著。`m6-ci-main-only.ps1 -VerifyOnly` 只留 exit code 與必要的開服結果判定。
- JAR 掃描：`m6-ci-gametest.ps1` 的 `Assert-M6Artifact`（經 `-VerifyOnly -Artifacts`）與 `m7-ci-gametest.ps1` 的 Main 段。
- 共用 helper：`gate-evidence.ps1`（`build.yml` 與多個執行器載入）、`probe-common.ps1`（三條跨重啟鏈共用）。

哪個 probe 失敗時 exit code 不是非零，就在那個 probe 修好。M7 段數與測試的分布不動（使用者 2026-12-14 未選「全面重整分層」）。

## 6. 三條跨重啟鏈進 CI

- 新增一個 Windows 重型 job，只在 main、tag 或手動 dispatch 時跑，和其他重型 job 平行。
- 內容：`gates.ps1 -Mode M3`、`m4-recovery-probe.ps1`、`m5-collapse-probe.ps1`（不含 W10）。
- 判定：exit code＋phase 都跑到、失敗 0。「都跑到」的核對目前在 `run-all.ps1` 的 summary（M3 九份 receipt、M5 的 `$expectedCollapse`），S3 刪 run-all 之前先把它移到 CI step 或 probe 本身；M4 的 `m4-recovery-probe.ps1` 已自帶 25 項預期清單。
- `m5-collapse-probe.ps1` 沒有「排除 W10」的開關，不帶 `-Only` 會跑 W10 並先做綁本機路徑的 preflight。CI 以 `-Only` 明列 W10 以外的 chain，並核對跑到的 chain 等於預期清單，filter 寫錯時紅燈。
- 預估約 30～35 分，在 main CI 65 分的關鍵路徑之內。
- 這條鏈原本只在本機跑；搬進 CI 時若遇到只有本機才成立的前提（路徑、工作樹、權限），照實修正或回報，不靠放寬時限。

## 7. 規則

- 退場：AccessDenied 每個 code pin 重跑 2 次、M5 熔岩忽略與本機重跑 1 次、CI 單一 job 重跑一次、完整回歸變慢逾時重跑一次。舊文字留在 `docs/archive/AGENTS-m0-m8-history.md` 與各 milestone note 當歷史，不再適用。
- 新規則（寫進 AGENTS）：CI 或本機的紅燈就是失敗。確認是偶發之後，修掉或移到隔離 job；不用重跑把它變成綠燈。
- 仍有效：只以 Windows 驗證、Ubuntu 不採計；放寬測試時限與新增 CI 段先問使用者；push 與手動 CI 避開本機 06:45～08:00。

## 8. 切片

| 片 | 內容 | 驗證 |
|---|---|---|
| S0 | 本設計、note（範圍裁示原文、M9 收尾的 Step0 紀錄）、AGENTS 入口 | 文件，一席審查 |
| S1 | 三個偶發的修法（只改 testmod） | Tier 1：`gradlew test`、M5 run、M7 `PrepareWait` 段；push CI |
| S2 | 拆證據鏈與去重複（腳本、`build.yml`） | Tier 1＋push CI＋dispatch 重型 CI |
| S3 | 三條鏈進 CI；刪 `run-all.ps1`、`m8-accept-check.ps1` | dispatch 重型 CI（新 job 綠） |
| S4 | AGENTS（分層與規則）、驗證 README 刪掉已移除工具的段落、結案 | 文件，一席審查；最後一次 dispatch 重型 CI |

S2 會拿掉 `run-all.ps1` 仍在呼叫的 SelfTest 與自我驗證工具，所以 `run-all.ps1` 從 S2 起不再維護、不再執行，S3 刪除。合併 main 與是否打 tag，結案時另問使用者。

## 9. 預期效果與風險

- 開發分支 CI 約快 5 分（38 → 約 33 分）。main CI 的關鍵路徑少掉 M7 Main 段的 JUnit 重跑與每段的 SelfTest，估計少幾分鐘。
- 主要收穫：每個 milestone 省下約 2.5 小時本機回歸；本機環境偶發（AccessDenied、綁埠失敗、Windows Update 重開機、跨午夜 log 輪替）不再擋收尾；腳本約少 3,000 行、`build.yml` 約少 600 行要維護。
- 風險：三條鏈在較慢的 CI runner 上可能出現新的偶發，照第 7 節處理。刪掉 SelfTest 之後，腳本本身的錯誤改由「CI 紅燈＋案數檢查」發現。

## 修訂（2026-12-17，Linux spec 6.2 落實）

第 92 行「仍有效：只以 Windows 驗證、Ubuntu 不採計」由 [Linux spec](2026-12-16-linux-server-design.md) 第 6.2 節取代：連續綠的條件在 2026-12-17 成立（證據在發行第一版 note `docs/implementation-notes/2026-12-17-release-1.md`）。從那之後，Ubuntu `build` 與 `m7-validation` 的 Ubuntu 也擋合併。正文不動。

## 修訂（2026-12-17，CI 精簡）

依使用者 2026-12-17 的 CI 精簡裁示（原文在 G2 note `docs/implementation-notes/2026-12-17-g2-exploration-log.md` 的「CI 精簡裁示」節），本文第 81 行「只在 main、tag 或手動 dispatch 時跑」與其他重型 job 的觸發條件，改成**只在手動 dispatch 時跑**。理由：`main` 只用快轉，SHA 和分支上合併前驗過的相同。另外，只改 `docs/` 或 `*.md` 的 push 不再觸發 CI。正文不動。
