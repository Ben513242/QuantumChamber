# 9×9×9 正式結構評估（唯讀）

## 最新（接手入口）

- 開工時間：2026-12-15 13:5x。工作樹 `.worktrees/9x9x9-eval`，分支 `codex/9x9x9-eval`，從 main `799e169` 開出。
- 評估報告已完成：`docs/superpowers/specs/2026-12-15-9x9x9-evaluation.md`。下方 Step0 的 main push CI 也已讀回。經過、CI 與報告 commit 記在文末「交回紀錄」。
- 下一步：把結論交給使用者，以 AskUserQuestion 問報告第 7 節第 1～4 題：
  - 要不要開 milestone、何時開；
  - 尺寸；
  - 投影帶不帶外圈；
  - 存檔 schema 變更。
  裁示原文記到本 note，再決定開不開下一個工作樹。
- `EnterWorktree` 對這個工作樹會拒絕：主 checkout 的擁有者是 CodexSandboxOffline，git 回報 dubious ownership。不要繞過，用絕對路徑在工作樹裡工作即可。

## Step0：測試分層整理的合併與工作樹退役（2026-12-15）

依使用者測試分層第 8 題「全綠後 ff 合併，不打 tag（建議）」執行。原文在 `docs/implementation-notes/2026-12-15-test-layering.md` 的「第 5～8 題」節。

**重型 CI 49463284978**（dispatch，`799e169`）
- Windows 各 job 都是 success：
  - `windows-native` 43.8 分；
  - `m7-validation` Windows 71.3 分；
  - `m6-native` 16.6 分；
  - `m7-home-native` 6 個 shard 與 aggregate；
  - `cross-restart-native` 73.7 分。
- `cross-restart-check.ps1` 的結果：`CROSS_RESTART M3 PASS receipts=9`、`M4 PASS phases=25`、`M5 PASS phases=67 m9=2`、`CROSS_RESTART PASS M3,M4,M5`。S3 失敗的 `unreadablelate-restart`，連同 w8late、waitinglate 共 6 個 phase 都 PASS，日誌沒有 FAIL 行。
- Ubuntu 的 `m7-validation` success，Ubuntu `build` failure，不採計。

**同一筆與前一筆的 push CI**
- 49463279491（`799e169`）：`windows-native` success。
- S4 的 49461005244（`fe7564b`）：`windows-native` success。
- 兩次的 Ubuntu `build` 都是 failure，不採計。

**合併**（13:43）
- 主 checkout 先 `fetch`，核對乾淨、`main`＝`origin/main`＝`4a4cbfc`，而且 `4a4cbfc` 是 `799e169` 的祖先。
- `git merge --ff-only 799e169`，42 個檔案。
- `push origin main` 推送 `4a4cbfc..799e169`；`ls-remote` 讀回 `main` 與 `codex/test-layering` 都是 `799e169`，主 checkout 乾淨。
- 沒有打 tag。

**工作樹退役**
- 刪除前核對：
  - 工作樹沒有未 commit 的變更，HEAD＝upstream＝`799e169`；
  - `gradlew --stop` 停掉 1 個 daemon，之後 `java` 為 0；
  - 路徑是 canonical，不是 reparse point；
  - 工作樹內 reparse point 0 個，70 個 `session.lock` 都能獨占開啟；
  - 共 12,350 檔、2.62 GB；
  - SDD 裡只有探針的證據根（m4／m5／m6／m9 路徑），沒有進度文件。
- 刪除過程：`git worktree remove --force` 回報 Filename too long，但已經解除登記。改用 `Remove-Item` 刪掉寫死的完整路徑，耗時 2 秒，再 `git worktree prune`。
- 刪除後狀態：
  - `git worktree list` 只剩主 checkout 與 `m6-w10-m5-producer`（`a2d2b40`，沒有動）；
  - 分支 `codex/test-layering` 在本機與 origin 都保留在 `799e169`。

**main push CI 49473351771**（`799e169`，含重型 job；接手的對話 14:5x 讀回）
- Windows 各 job 都是 success：
  - `windows-native` 23.6 分；
  - `m7-validation` Windows 57.2 分；
  - `m6-native` 21.1 分；
  - `m7-home-native` 6 個 shard（12.0～42.7 分）與 aggregate；
  - `cross-restart-native` 73.5 分。
- `cross-restart-check.ps1` 的結果：`CROSS_RESTART M3 PASS receipts=9`、`M4 PASS phases=25`、`M5 PASS phases=67 m9=2`、`CROSS_RESTART PASS M3,M4,M5`。
- Ubuntu 的 `m7-validation` success，Ubuntu `build` failure，不採計。
- 測試分層整理合併到 main 之後，main 上的這一輪重型 CI 全綠。

## 範圍裁示（2026-12-15 13:5x）

controller 以 AskUserQuestion 一次問兩題。題目與選項由 controller 撰寫，兩題都選建議項。

**1. 下一步**
- 題目：「測試分層整理已收尾：重型 CI 全綠，main 已快轉到 799e169（沒打 tag），工作樹已退役、分支保留。依你上一輪第 8 題，接著是評估 9×9×9 正式結構（M9 時你選了「維持 7×7×7，外層玩家自己蓋」，並說「9*9*9擬評估甚麼時候蓋」）。另外 12-15 另一個對話分析過「Linux dedicated server 支援」任務單，也排在測試分層之後、還沒開工。這次要做哪一件、產出什麼？」
- 使用者選：「9×9×9 唯讀評估報告（建議）」——「開新工作樹與分支，寫一份評估文件，內容有三塊：要動哪些地方（結構判定、投影寫入、走廊入口艙、保護範圍、存檔格式、測試）；2～3 個做法各自的工作量與風險；建議排在什麼時候。不改程式，你看完再決定要不要開 milestone。測試分層整理的合併紀錄也寫進這份文件的開頭。Linux 支援之後再問。」
- 未選：
  - 「直接寫 9×9×9 milestone 設計」——「跳過評估，直接起草 spec 與 plan 給你審。會先問玩法規則再寫，等於開工下一個功能 milestone。」
  - 「先做 Linux 伺服器支援」——「9×9×9 評估延後。開 linux-server 工作樹，先問那份任務單的 6 題（含是否推翻「只以 Windows 驗證」）。」

**2. 評估方向**
- 題目：「如果做 9×9×9 評估，要評估哪些做法？」
- 使用者選：「並存的高階艙體為主（建議）」——「7×7×7 照舊可用、舊存檔不變，9×9×9 是另一種可選的大艙。重點估三件事：外裝甲與紅石夾層要不要納入判定；投影時帶不帶過去；夾層裡玩家放的紅石與容器帶過去，會不會造成物品複製或吞物。另附一段「全面改成 9×9×9」的比較，說明為什麼不建議。」
- 未選：
  - 「並存與全面取代都完整評估」——「兩個方向都做完整的工作量與風險估計。報告比較長，時間約多一半。」
  - 「只評估全面取代」——「7×7×7 退場，舊艙與舊存檔要遷移（屬存檔 schema 變更）。」

controller 讀法：
- 「開新工作樹與分支」就是本工作樹。
- 「寫進這份文件的開頭」由本 note 的 Step0 承擔，評估報告開頭只放一行連結過來。
- 兩題都只決定這次評估的範圍，不授權開 milestone、改玩法規則或做存檔 schema 變更，這些仍是紅線。

背景來源：
- 設計圖：`docs/MC量子盒子構造9×9×9 雙層裝甲＋紅石夾層.jpeg`。
- 使用者貼文原句、M9 第 37～40 題與 14:5x 原話，在 `docs/implementation-notes/2026-12-10-m9-chamber-polish.md` 第十三次（約 705～746 行）。

## 評估工作計畫（唯讀，不改 `src/`）

已知起點：`src/main/java/dev/quantumchamber/chamber/ChamberGeometry.java` 集中了 `OUTER_SIZE = 7`、`INTERIOR_SIZE = 5`、`CONTROLLER_LOCAL_POS = (3,6,0)`。`grep` 這些常數，會在 25 個 main 檔案、72 處命中，其中不少在 `collapse/`、`corridor/`、`persistence/`、`superposition/`。寫死的字面值與隱含假設還沒盤點。

調查分三塊，彼此獨立，可以平行派唯讀子代理。指示子代理：不跑 Gradle，不讀或掃 `run/`、`.superpowers/`、`build/`、`.gradle/`，結論要附 `檔案:行號`，並把事實與推論分開。

1. **結構判定、外殼、存檔裡的艙資料**（`chamber/`、`candidate/`、`registry/`、`persistence/`）
   - 7×7×7 寫死在哪裡，分三類：常數、字面值、隱含假設；
   - 偵測要怎麼擴充成兩種 tier，以及「外包一圈的 7×7×7」會不會被誤判；
   - 外殼裝飾與燈條依賴尺寸的地方；
   - 每座艙存了哪些欄位，並存兩種尺寸要不要存檔 schema 變更（紅線，要明確回答）。
2. **投影、塌縮、通道、走廊、保護、跨重啟**（`collapse/`、`universe/`、`corridor/`、`superposition/`，加上 persistence 的 checkpoint 與 recovery，以及保護檔 `HomeClosure`、`HomeRootFence`、`HomeRootTickets`）
   - 投影現在寫入哪些格，艙內物品與容器的現行契約（引 spec 原句）；
   - 帶外裝甲與夾層過去時，物品複製與吞物的路徑，並比較兩個替代：只帶裝甲、都不帶；
   - 佔位致死、清空、預載、chunk ticket、保護框寫死 7 的地方；
   - 走廊入口艙是否固定 7×7×7；
   - 持久化格式需要的新欄位；
   - 會不會波及保護檔（紅線）。
3. **測試**（`src/test/`、`src/testmod/`）
   - 測試怎麼建艙，有沒有共用 helper 或結構模板；
   - 對 7×7×7 的依賴有多普遍；
   - 並存 tier 對既有測試的改動量，以及從真實風險出發的新增測試量；
   - `ci-results-check.ps1` 的案數下限要同步改哪裡。

## 評估報告的形狀

檔案：`docs/superpowers/specs/2026-12-15-9x9x9-evaluation.md`。

內容依序是：
1. 結論先行：建議做法、建議排程、最大的風險。
2. 影響面表：子系統、檔案、改動量、風險、是否碰紅線。
3. 做法比較，2～3 個，至少涵蓋：
   - 只有判定與外觀、投影不帶外圈；
   - 帶外裝甲、不帶夾層；
   - 外裝甲與夾層都帶。
   另附「全面取代」不建議的理由。
4. 每個做法的工作量（以切片數與審查等級估計）與驗證成本，依現行驗證分級。
5. 要問使用者的玩法與 schema 問題清單。

寫完後一席文件審查，修正後 commit、push。報告不改 `src/`，也不改 binding spec。

## 交回紀錄

**2026-12-15 13:5x，新對話接手**（使用者貼上 controller 先前撰寫的接續提示詞）
- CI 讀回：
  - main push CI 49473351771：見 Step0。
  - 本分支 push CI 49474414635（`7bf5410`）：`windows-native` success，30.7 分；Ubuntu `build` failure，不採計；重型 job 照開發分支的規則跳過。
- 調查：照「評估工作計畫」平行派三個唯讀子代理，分別負責結構判定與存檔、投影走廊與保護、測試。它們沒有跑 Gradle，也沒有讀 `run/`。controller 抽查了下列關鍵結論，都與子代理一致：
  - 判定只讀 0..6；
  - 投影固定模板、寫入前 `Clearable.clear`；
  - spec 原句；
  - 登記檔版本與拒讀；
  - 保護的擋法；
  - 三個保護檔沒有幾何常數；
  - A 票 4 refs、預載外擴 3 格；
  - 走廊 lease 7×7 驗證；
  - 案數下限、M5 時限與測試模板。
- M5 GameTest step 與跨重啟 step 的秒數，是 controller 從 CI 讀回的實測值。
- 報告的一席文件審查：必修 4 項、建議 10 項、小修若干。controller 讀碼核實後全數修正。審查員引的 M5 §2 `:53` 對不上，改引 `:554`、`:741`。
- 報告 commit：與本紀錄同一筆（`docs(9x9x9-eval): 評估報告…`），hash 以 git 為準。
- 使用者對報告的裁示：待問（見最上方「下一步」）。
