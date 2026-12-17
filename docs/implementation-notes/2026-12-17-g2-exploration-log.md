# G2 探險紀錄與世界辨認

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
