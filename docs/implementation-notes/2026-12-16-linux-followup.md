# Linux 支援收尾

## Step0（2026-12-16 22:1x）

### 開工
- 使用者看完 Linux 支援整合後的「還沒做的」回報，打字：「可以開始下一步，繼續做」。
- controller 讀法：照該回報的「建議的下一步」做。
  - 開這個收尾任務：先記錄 Linux 工作樹退役與 main、tag 的 CI 讀回；
  - 調查 smoke 裡 SOURCE 塌縮完成時的 2.5 秒卡頓。只讀碼與 log，不代操作 client：L4 的代操作授權只用那一次；
  - Ubuntu 必要檢查（Linux spec 6.2）照使用者 12-16 第 2 題的裁示，等自然出現的程式 push。
- 證據夾與測試機上的東西要不要刪，使用者沒有回覆，照舊保留。
- 22:17 從 main `d495343` 開工作樹 `.worktrees/linux-followup`、分支 `codex/linux-followup`。

### Linux 工作樹退役紀錄（前一個任務在 21:0x 執行）
- 依 Linux note「整合裁示」第 1 題，在整合狀態文件 `d495343` 的 `windows-native` 綠、main 跟上之後退役。
- 刪除前核對過：
  - 工作樹沒有未 commit 的變更，HEAD 等於 origin（`d495343`）；
  - 沒有 reparse point，21,245 檔、2.86 GB；
  - Gradle daemon 已停，Java 0；
  - 5 個 `session.lock` 都能獨占開啟；
  - 兩個 shell 的 cwd 都已移出工作樹。
- `git worktree remove --force` 照例報 Filename too long，登記已被移除、資料夾留著。改用 PowerShell `Remove-Item` 刪除，再 `git worktree prune`，讀回資料夾不存在。
- `git worktree list` 剩主 checkout 與 W10 producer。分支 `codex/linux-server` 在本機與 origin 保留（`d495343`）。主 checkout 的 porcelain 是空的。

### main 與 tag 的 CI 讀回
| run | 觸發 | SHA | 結果 |
|---|---|---|---|
| 49797214874 | main push | `9031835` | 13 個 job 全 success（含 Ubuntu `build`、`m7-validation` 兩個平台） |
| 49797220198 | tag `linux-server` push | `9031835` | 13 個 job 全 success |
| 49803813791 | main push | `d495343` | 13 個 job 全 success |

依使用者 12-16 第 2 題，合併 main 這幾次 push 不計入 6.2，計數仍是 2/3（`ea52afa`、`319694a`）。

## 下一步
- 讀碼與 log：SOURCE 塌縮完成的那個 tick 做了哪些同步的事，2.5 秒可能花在哪裡。結果與處理選項寫在下一節；要改程式的話，先寫清楚風險再決定。
