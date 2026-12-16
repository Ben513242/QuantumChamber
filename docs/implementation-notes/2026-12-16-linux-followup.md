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

## SOURCE 塌縮時 2.5 秒卡頓的調查（2026-12-16 22:2x，只讀碼與 log）

- 現象：Linux smoke 的伺服器 log，17:31:10「塌縮已提交（SOURCE）」→ 17:31:11～13 四個維度依序「Saving chunks」與「All dimensions are saved」→ 17:31:13「SOURCE 塌縮完成」→ 同一秒「Can't keep up! … 2506ms or 50 ticks behind」。
- 原因（讀碼確認）：
  - 卡的是全伺服器的同步存檔 `server.save(false,true,true)`（含 flush），不是 `SOURCE fast path`（`CollapseService:977-989`）本身。
  - 它在選門、整組返還之後經 `MeasuredWorldSaveCheckpoint` → `ChunkSaveCheckpoint.save` 執行。`ChunkSaveCheckpoint:21` 的 Javadoc 寫明「每次呼叫都會做一次全伺服器的 flush」；M8 spec 第 528 行也列了它的呼叫者。
  - 這是 M4～M8 為了「物品與方塊先落盤，紀錄才前進」（防吞物）的既有設計。Windows 走同一段程式，不是 Linux 支援帶進來的，也不是 POSIX checkpoint 的 fsync。
- 量級：同一場 smoke 共 5 次全伺服器存檔。
  - 第 1 次約 2 秒（17:31:11→13）。推論：重開伺服器之後第一次強制 flush，累積的髒 chunk 較多。
  - 其餘 4 次（17:32:26、17:32:28、17:35:02、17:35:25）在 log 的秒解析度內都不超過 1 秒，沒有再出現「Can't keep up」。
  - 頻率：只在選門、準備完成、回程收尾這些事件各發生一次，不是每個 tick 都做。
- 選項：
  1. 只記錄（controller 建議）：這是已知的設計成本，已寫進本節；不改程式。
  2. README 加一句已知限制，例如「選門與旅程收尾時伺服器會做一次完整存檔，世界很大時可能卡頓一兩秒」。這是玩家看得到的文字，要使用者同意。
  3. 把全伺服器存檔縮小成只存相關 chunk：會動到 M5 以來防吞物的落盤保證（`ChunkSaveCheckpoint` 的 IO barrier 與 journal reconcile），風險高，要另開任務寫 spec。不建議現在做。
- 對 Linux spec 第 9 節第 10 點的補充：smoke 時一位玩家的 checkpoint（檔案與目錄 fsync）沒有造成可見的停頓；看得到的停頓來自上面的全伺服器存檔。

## 下一步
- 這次調查沒有產生程式改動，所以 6.2 仍是 2/3，等之後自然出現的程式 push。
- 這個收尾分支目前只有文件 commit。要不要以 `--ff-only` 併進 main、退役工作樹，以及上面選項 2，要問使用者。
