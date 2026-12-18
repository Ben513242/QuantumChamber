# G1：艙體狀態查詢＋新手指引

- 依據：核心玩法設計文件 `docs/QuantumChamber_Gameplay_Core_Design_v0.1.md` 的 G1（第 8.2、8.3、15.2、16 節）；使用者 2026-12-18 的任務選擇（原文在下方 Step0）。
- spec 與 plan：待 brainstorming 之後撰寫。

## Step0（2026-12-18）

### 開工
- 09:2x 開工。工作樹 `.worktrees/g1-chamber-status`，分支 `codex/g1-chamber-status`，從 main `afb1e1b` 開出。

### 任務選擇（AskUserQuestion，題目與選項由 controller 撰寫）
1. 09:0x，題目：「1.2.0 已發布，AGENTS 寫「下一個任務：尚未指定」。下一個任務要做哪一個？」
   - 選：「更新測試包到 1.2.0（建議）」。
   - 未選：「G1：遊戲內教學與狀態判讀」、「G5：音效與多人打磨」、「M10 已知遺留收尾」。
   - 這一步在 repo 外完成，結果見下方「測試包」。
2. 使用者打字：「舊的測試包刪掉並規畫下一個任務」。controller 刪除 1.0.0 測試包之後，用 AskUserQuestion 問兩題：
   - 題目：「下一個任務要規劃哪一個？選定之後，我照慣例開新工作樹、寫 Step0，再走 brainstorming → spec → plan；實作前 spec 與 plan 都會先給你確認。」
     - 選：「G1：艙體狀態查詢＋新手指引（建議）」——「玩家用一個明確的動作（例如指令，或對控制器的新互動），查看這座艙是原艙還是投影、有沒有電、結構是否完整、原艙狀態、現在能不能出發與原因；另加第一次蓋艙時的簡短指引。只讀、不改旅行規則。對應設計文件 G1 的第二層。」
     - 未選：「G5：音效與多人提示」、「M10 已知遺留收尾」。
   - 題目：「QC-test-builds 裡還有兩個更舊的測試包：2026-11-13-2255027（M6 時期，你 11-17 回報過它在多模組＋光影下運作良好）與 2026-12-12-c7ec5b8（M9 時期）。要一起刪嗎？1.2.0 的測試包會保留。」
     - 選：「一起刪掉（建議）」。

### 投影艙電路工作樹的退役紀錄（前一個對話 2026-12-17 23:1x 執行）
- 依據：投影艙電路 note「整合裁示」節第 4 題。
- 刪除前核對：
  - `.worktrees/projection-circuit` 沒有未提交的變更；
  - HEAD 等於 origin（`afb1e1b`）；
  - 沒有 java 程序；0 個 reparse point。
- 刪除：用 `Remove-Item -LiteralPath`（寫死路徑）刪除，42,234 個檔、8 秒；之後 `git worktree prune`。
  - 工作樹裡的 smoke 世界 Circuit-smoke 與 SDD workspace 一併刪除。
  - repo 外的 `QC-acceptance-evidence\2026-12-17-circuit`（72 張截圖）與 `tools\2026-12-17-circuit` 保留。
- 本對話 09:21 讀回：
  - `git worktree list`：主 checkout（`afb1e1b`）、本工作樹、W10 producer（`a2d2b40`）；
  - `.worktrees/` 下只有 `g1-chamber-status` 與 `m6-w10-m5-producer`；
  - 分支 `codex/projection-circuit` 本機與 origin 都是 `afb1e1b`；
  - main 與 origin/main 都是 `afb1e1b`；
  - tag `v1.2.0` 物件 `fc4bcaf`、peeled `5c275f3`。
- main（run 50074963721）與 tag `v1.2.0`（run 50075026581）的 CI 讀回已記在投影艙電路 note 的整合紀錄：兩輪都 success。
- 整合紀錄 `afb1e1b` 只改文件，push 不跑 CI。

### 測試包（repo 外，2026-12-18）
- 新增 `C:\Users\Ben\Documents\QC-test-builds\2026-12-18-5c275f3\`：
  - `quantumchamber-1.2.0.jar` 從 GitHub Release 下載，SHA-256 和發布時一致（`6B7EA84A…27F2`）；
  - 資料包只改版本字樣與 `qct:help` 的回家說明，ZIP 的 SHA-256 是 `CB6F5B34…9E23`；
  - README 加入電路複製與原艙檢查。
- 驗證：用 1.2.0 JAR 開全新伺服器，跑 `verify-datapack.ps1`（和 1.0.0 測試包同一支）。
  - 35 項方塊檢查全部 Test passed；
  - 兩座艙通電後都是 IDLE、比較器輸出 3，斷電後 0；
  - 登記檔有 1 筆 Tier；EXIT=0。
- 依使用者指示刪除三個舊測試包：`2026-12-17-0e36822`（1.0.0，174 檔、196.9 MB）、`2026-11-13-2255027`（M6，170 檔、201.1 MB）、`2026-12-12-c7ec5b8`（M9，2 檔、1.5 MB）。
  - 刪除前核對：沒有 java 程序、不是連結、裡面沒有 reparse point。
  - 現在只剩 1.2.0 這一包。
