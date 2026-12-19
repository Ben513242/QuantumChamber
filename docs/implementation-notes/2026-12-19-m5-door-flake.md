# M5 原艙門測試的偶發修正（Ubuntu CI，2026-12-19）

- 小任務：只改一個 GameTest，不改正式程式，不發版。設計寫在本 note 的「設計」節，不另寫 spec 或 plan（controller 的決定，比照小收尾）。

## 整合紀錄（2026-12-19 15:0x）

### 整合裁示（15:0x，AskUserQuestion，題目與選項由 controller 撰寫，2 題都選建議項）
1. 題目：「M5 原艙門偶發的修正已通過 push CI（run 50454098455，Windows 與 Ubuntu 都綠；Ubuntu M5 115 案全過，這一案 PASS，沒有「環境沒準備好」）。要合併 main 嗎？」
   - 選：「合併，不跑重型 CI（建議）」——「main 以 --ff-only 從 fc055182 前進到 d615f572。只改了一個 M5 GameTest（不進正式 JAR），這個測試 push CI 兩個平台都跑過；重型 CI 的 M6、M7、跨重啟鏈都不跑這一案。不打 tag、不發版。只適用這一次」
   - 未選：「先跑重型 CI 再合併」、「先不合併」。
2. 題目：「合併後要退役工作樹 .worktrees/m5-door-flake 嗎？分支 codex/m5-door-flake 會保留在本機與 origin。」
   - 選：「等這個工作階段結束後再退役（建議）」——「這個工作階段的 cwd 現在就在這個工作樹裡，現在刪會和 small-wrapup 一樣留下被鎖住的空資料夾。整合紀錄併進 main 之後由下一個任務的 Step0 退役（刪前照常核乾淨、HEAD 等於 origin、沒有 java），順便刪掉 small-wrapup 的空資料夾」
   - 未選：「現在就退役」、「保留工作樹」。
- 這些授權只用這一次，不外推為其他 main 前進、略過重型 CI 或刪除的授權（controller 的讀法）。

### 執行
- 第 1 題選項裡寫的 `d615f572` 是問的當下的分支頂端。本節（整合紀錄）也只改文件，所以 main 以 `--ff-only` 一次前進到包含本節的 commit，不另外分兩次。
- main 的 push 含 testmod 的改動，會跑一般的 Windows＋Ubuntu 檢查。讀回由下一個任務的 Step0 記錄。

## Step0（2026-12-19）

### 開工
- 14:1x 開工。工作樹 `.worktrees/m5-door-flake`，分支 `codex/m5-door-flake`，從 main `fc055182` 開出（開出前 `git fetch`，main 與 origin/main 相同）。

### 小收尾工作樹的退役紀錄（2026-12-19 13:1x，controller 執行）
- 依據：小收尾 note 最上方「整合紀錄」第 4 題（使用者選「退役，分支保留（建議）」）。
- 刪前核過：
  - 路徑是 canonical、不是 reparse point；
  - 工作樹乾淨，HEAD 等於 origin（`fc055182`）；
  - 0 個 java 程序，0 個 junction；
  - 共 14,099 檔、約 1.5 GB；`run/` 只有 GameTest 的目錄，沒有使用者的世界。
- `Remove-Item -LiteralPath`（寫死的路徑）把內容全部刪除，再 `git worktree prune`。
- 根目錄刪不掉（"being used by another process"）：controller 這個工作階段是從那個工作樹啟動的，cwd 鎖住它。Bash 與 PowerShell 都切到主 checkout 之後仍然 busy。到開工時，它仍是 0 個項目的空資料夾，等工作階段結束後再刪。
- 讀回：
  - `git worktree list` 只剩主 checkout（`fc055182`）與 W10 producer（`a2d2b404`）；
  - 分支 `codex/small-wrapup` 本機與 origin 都是 `fc055182`。

### main 與 tag `v1.3.2` 的 CI 讀回（13:55 讀回，都是 attempt 1）
- run 50447706133（tag `v1.3.2` push，`83b25fe3`，13:14～13:39）：failure。
  - `windows-native` success。
  - Ubuntu `build` 在「Set up job」失敗：runner 下載 `actions/setup-java`（codeload.github.com）連續 3 次 100 秒逾時，沒有 checkout、沒有跑任何測試。
- run 50447703063（main push，`8488ebf7`，13:14～13:51）：failure。
  - `windows-native` success。
  - Ubuntu `build` 的「Ubuntu M5 GameTest」1 案失敗（log 寫「1 required tests failed」）：`M5UniverseDoorGameTests.prepare_door_use_failures_refuse_and_warn_once_per_cause_until_recovery_writes_are_safe`。
  - 見證有 10 項 false，從第一項 `sealedWhenPrepared` 起。同一步的其他步驟（建置、default、M6 與 legacy、上傳）都 success。
- 兩個 run 的五個重型 job 照規則 skipped。
- 對照：同一份程式（`83b25fe3`；`8488ebf7` 只多一個文件 commit）在 run 50440347664 與 50440358896 的 Ubuntu M5 都通過。到 2026-12-19 為止，note 與 CI 紀錄裡沒有這一案失敗過的記錄。

### 調查（fable 子代理，唯讀；controller 核過關鍵兩點）
- 失敗那一案的 session 一進 PREPARE，就記了「PREPARE：門口有 entity（或門口的 entity storage 尚未載入），原艙門維持一般開門」，之後沒有這個 session 的「原艙門套用 sealed 量子膜」。controller 讀 log 核過。
- 正式程式：`OriginDoors.prepareDoor` 以 `doorwayEntitiesLoaded && !doorwayOccupied` 判斷門口乾淨，不乾淨時不封門，下一個 tick 再判斷（spec §7.3 的 fail-open）。controller 讀碼核過。
- 測試：`prepared(capture, sid)` 只看「準備完成」那則 INFO。等到它出現，就立刻量 `doorSealed`，沒有等門口就緒這個前提。
- 10 項 false 都含「門是 sealed」或「門已關」的條件，屬於同一個原因，沒看到第二個問題。
- 沒確認的部分：
  - 這次是 entity storage 還沒載入，還是門框裡真的有 entity？正式程式把兩者寫成同一句 log，分不出來。
  - 子代理傾向前者（這次門剛好跨兩個 chunk），但同一個 run 裡也有門跨 chunk 卻正常封門的案例，所以只是推論。
- 判斷：測試前提的問題，不是遊戲行為的缺陷，正式程式不用改。

### 裁示（2026-12-19 14:0x，AskUserQuestion，題目與選項由 controller 撰寫，2 題都選建議項）
1. 題目：「main 的 Ubuntu CI 有一個 M5 測試第一次偶發失敗（prepare_door_use_failures…）。原因：測試一看到「準備完成」就檢查原艙門有沒有封住，但那一刻門口的實體資料還沒載入；遊戲刻意在狀態不明時不封門。這是測試的問題，遊戲本身不用改。依規則偶發要修掉。怎麼處理？」
   - 選：「開小修正任務，只修這一案（建議）」——「開新工作樹：測試開始塌縮之前，先等門口的實體資料載入（有上限，逾時就報「環境沒準備好」），失敗訊息另外印出門口狀態。不動正式程式、不改時限，原有檢查全部保留。跑 Tier 1＋push CI，綠了再問你合併；只動測試碼，不發新版」
   - 未選：「開修正任務，同類測試一起修」、「先只記錄，不修」。
2. 題目：「tag v1.3.2 的 CI（run 50447706133）是 GitHub 的 runner 下載 actions/setup-java 逾時，Ubuntu job 連程式碼都沒 checkout、沒跑任何測試（Windows 那邊通過）。同一個 SHA 83b25fe3 的 Ubuntu build 已經在分支 push 和重型 CI 各通過一次。要重跑嗎？」
   - 選：「不重跑，記錄原因（建議）」——「同一個 SHA 已經有兩次 Ubuntu 通過，重跑不會多出新資訊；在 note 記下 runner 下載逾時的證據」
   - 未選：「重跑失敗的 job 一次」。

## 設計（controller）

- 只改 `src/testmod/java/dev/quantumchamber/gametest/M5UniverseDoorGameTests.java` 的 `prepare_door_use_failures_refuse_and_warn_once_per_cause_until_recovery_writes_are_safe`。
- 前置等待：`openOrigin` 與 `extraPlayer` 之後、`collapsedToUniverse` 之前，以 `whenTicks` 從 tick 1 起最多等 200 tick，等 `OriginDoorsTestAccess.doorwayEntitiesLoaded(world, frame)` 成立，成立的那個 tick 才呼叫 `collapsedToUniverse`。
  - `whenRegistered` 以呼叫當下的 tick 為基準，Javadoc 寫明可以在 callback 裡呼叫。
  - 逾時的診斷訊息以 `ENV_NOT_READY` 開頭，寫明是測試環境沒準備好，比照 `M7HomeClosureGameTests.whenEntryReady`（只參考寫法，不改那個受保護檔）。
- 只等「門口的 entity storage 已載入」，不等「門口沒有 entity」。門口真的有 entity 時，原有的 `sealedWhenPrepared` 照樣會抓到。
- 診斷：
  - `sealedWhenPrepared` 量的那一刻，另外記下 `doorwayEntitiesLoaded` 與 `doorwayOccupied` 當下的值，接在失敗訊息後面。
  - 只是診斷，不放進 witness map：放進去的話，門口有 entity 時就多一項 false，判定的組成會改變。
- 不改：正式程式、`tickLimit`（1200）、既有的等待上限（PREPARE 600 等）、所有 witness 與 `releaseThenComplete`。
- tick 預算（README 第 204 行）：最壞的總和原本約 690 tick。加上 200 tick 的前置等待約 890，小於 1200。
- 防的風險：Ubuntu CI 上「門口 entity storage 還沒載入」造成的假紅。沒有這個修法，這一案會偶發擋住 main 或分支的 CI，而且 log 分不出是環境問題還是封門真的壞了。

## 各片結案

**F1：前置等待門口 entity storage＋診斷（`4022a652`，2026-12-19 14:2x）**
- 改動：只改 `M5UniverseDoorGameTests` 的這一案（+10／−3）：
  - `collapsedToUniverse` 之前加 `whenTicks(context, 1, 200, doorwayEntitiesLoaded, …)`，逾時的診斷以 `ENV_NOT_READY` 開頭；
  - 失敗訊息附 `doorwayAtPrepared=loaded:…,occupied:…`；
  - Javadoc 補理由。
- Tier 1（實作子代理；controller 讀回 XML 核過）：
  - JUnit 1656 通過、0 失敗、12 略過；
  - M5 GameTest 115 案 0 失敗，這一案 PASS（root `gate-flake-m5-2d240259…`）。
  - 本機門口一開始就已載入，沒有重現 Ubuntu 的情況；是否修好要看 push 後 Ubuntu CI 的 M5。
- 審查：一席 Approved with minor，C0／I0／M3。
  - M-2（lambda 參數 `loaded` 其實是 tick）改名為 `loadedAt`，只重新編譯 testmod（exit 0）。
  - M-1（若 `doorwayEntitiesLoaded` 本身退化，會報成 `ENV_NOT_READY`）不改：仍是紅燈；同一個函式也決定 SEALED 的關門，其他 M5 案會抓到。
  - M-3（診斷沒有其他不封門的原因）不改：CI log 已有這個 session 的「PREPARE：」INFO，這次調查就是靠它。

## CI 讀回（`65c4825d`，2026-12-19 15:0x）
- push CI run 50454098455（14:24～14:55，attempt 1）：success。
  - `build`（Ubuntu）的 default、M5、M6 與 legacy GameTest 都 success。
  - `windows-native` 的建置與 GameTest、normal 選門、原生 M5、M6 與 legacy 都 success。
  - 五個重型 job 照規則 skipped。
- Ubuntu M5 的 log：
  - 「All 115 required tests passed」；
  - 這一案的 `M5_UNIVERSE_CATALOG_DELTA` 是 `status=PASS`；
  - 整份 log 沒有 `ENV_NOT_READY`；
  - 唯一一則「PREPARE：門口有 entity…」屬於故意在門口放 entity 的 `prepare_participant_closing_by_the_controller_with_an_entity_in_the_doorway_leaves_it_open`（PASS）。
- 限制：原本的失敗是偶發，一次綠燈不能證明根因已排除。之後若再出現，看失敗訊息的 `doorwayAtPrepared`，或看有沒有 `ENV_NOT_READY`。
- 只改 testmod，不進正式 JAR，所以沒有跑重型 CI（controller 的判斷，依 AGENTS 合併前要跑重型 CI 的規則，整合時一併問使用者）。
