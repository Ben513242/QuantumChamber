# 交接：投影艙複製紅石電路＋A 沒電時投影艙不能出發（2026-12-17）

寫給接手這個任務的新對話（Claude Code，controller 角色）。前一個對話完成了發行 1.0.0、G2 探險紀錄與發行 1.1.0、CI 精簡，之後交接。

## 1. 目前狀態（以 git 與遠端為準，開工時先讀回）

- main＝`8c0ec13`（G2 整合紀錄）。tag：`v1.0.0`→`0e36822`、`v1.1.0`→`d9c291b`（都是 annotated，已 push）。GitHub Releases 有 1.0.0 與 1.1.0（Latest）。
- 工作樹：
  - 本任務：`.worktrees/projection-circuit`，分支 `codex/projection-circuit`，2026-12-17 從 main `8c0ec13` 開出；目前只有這份交接檔。
  - `.worktrees/m6-w10-m5-producer`：W10 producer，保留不動。
  - G2 工作樹與發行工作樹都已退役，分支 `codex/g2-exploration-log`、`codex/release-1` 保留。
- CI（2026-12-17 起）：
  - 只改 `docs/` 或 `*.md` 的 push 不跑 CI；tag push 不套用路徑過濾。
  - 重型 job 只在手動 dispatch 時跑，main 與 tag 的 push 只跑 `build`（Ubuntu）與 `windows-native`。
  - Ubuntu 也擋合併（Linux spec 6.2，2026-12-17 落實）。
- 測試包：repo 外 `C:\Users\Ben\Documents\QC-test-builds\2026-12-17-0e36822\`（1.0.0 JAR、`qct:*` 指令資料包、README、驗證伺服器）。使用者會用它在開發 client 試玩。

## 2. Step0（開工第一件事，寫進本任務 note 的 Step0）

1. **G2 工作樹退役紀錄**（前一個對話 14:4x 執行）：
   - `git worktree remove` 因 Filename too long 失敗；用 `Remove-Item -LiteralPath '\\?\…'` 刪內容；
   - 空目錄被 shell 的工作目錄鎖住，`Set-Location` 到主 checkout 之後刪除，`git worktree prune`；
   - 分支 `codex/g2-exploration-log`（`8c0ec13`）本機與 origin 都保留；工作樹裡的 smoke 世界 G2-smoke 一併刪除（使用者 1.1.0 終稿裁示同意）。
2. **main 與 tag 的 CI 讀回**：run 49993483309（main `d9c291b`）、49993486560（tag `v1.1.0`）。新規則下只應有 `build` 與 `windows-native`，五個重型 job 是 skipped。另外核 `8c0ec13`（只改文件）沒有觸發任何 run。
3. 本任務的 note：建議 `docs/implementation-notes/2026-12-17-projection-circuit.md`（日期用實際開工日）。

## 3. 任務範圍（使用者裁示，原文在 G2 note）

原文在 `docs/implementation-notes/2026-12-17-g2-exploration-log.md` 的兩節（照錄，不要改寫成自己的話）：
- 「下一個任務的裁示：投影艙複製紅石電路（2026-12-17 11:5x，不屬於 G2）」：4 題；
- 「下一個任務的追加裁示：A 沒電時的出發規則（2026-12-17 13:2x）」：1 題。

要點：
1. **複製紅石電路**：投影第一次出現時，把原艙外圍的紅石元件與支撐方塊一起複製，拉桿等的開關狀態也照原樣，所以到達時投影艙已有電。
   - 範圍：高階艙是夾層與門前通道；7×7×7 是本體外面 2 格內。
   - 只複製紅石相關方塊（拉桿、按鈕、紅石粉、中繼器、比較器、紅石火把、紅石塊、紅石燈等）和它們底下或貼著的支撐方塊；泥土、草、箱子等容器不複製。
2. **只在第一次出現時**複製；之後玩家在投影改的電路保留，重訪不覆蓋；已存在的投影不補。
3. **A 沒電時投影艙不能出發**：從投影艙關門出發時先檢查原艙 A 的電與啟用，不合就不出發並提示原艙沒有供電。這取代 M8 範圍裁示第 9 題「不檢查，點 HOME 才查」。
4. 供電規則其他部分照舊：B（投影艙）本身仍要有電，A 被拆除時本來就不能出發（M8 第 7 題）。

controller 曾說錯「M8 一般門也檢查 A」，已向使用者更正：現行程式從投影艙出發不看 A，只有點 HOME 門時檢查。講任何規則之前，先讀現行程式與 README 的對應段，不要只憑舊 spec 或測試名推論。

## 4. 已知的讀碼線索（未逐條核對，開工時重核）

- 從投影艙出發：`SuperpositionSessionManager` 的 startHome 說明（約 :541-544）寫「不取 A 的票、不載入 A，也不看 A 的電位、停用或結構」。A 的電位檢查在 `HomeEndpointAuthority.checkRoot(owner, rootAnchor, true)`，目前只在 `commitHomeSelect`（約 :1172）用。
- M8 spec `docs/superpowers/specs/2026-12-06-m8-continuous-travel-design.md`：
  - :81、:122、D-6、D-7、V02 寫明「出發不檢查 A」；
  - V02 有 GameTest 斷言出發不載入 A、不送 `m7.checking_root`，改規則會牽動既有測試；
  - M7 時期的出發檢查（START_CHECK、「正在檢查原艙…」）在 M8 取消。
- README：
  - M8 段 :144、:162 寫「出發不看 A」，要跟著改；
  - M10 段寫高階投影的夾層與門前通道是空氣；
  - 快速上手第 7 步寫接電說明。
- 投影寫入：`collapse/ProjectionWriter`（FIRST_WRITE／REPAIR）。M10 spec `docs/superpowers/specs/2026-12-15-m10-advanced-chamber-design.md` 規定高階投影的夾層與門前通道寫成空氣、修補時不碰；7×7×7 投影只寫 7×7×7。
  - 擴大寫入範圍會影響「第一次出現時蓋掉的範圍、壓死站在裡面的人」（M8 T12A 規則）與保護範圍。
- 寫入方塊的旗標：`DoorPanels.FLAGS` 不通知鄰格、不做形狀更新。複製紅石時要想清楚：電位怎麼傳到控制器、紅石粉的連線形狀、比較器與中繼器的狀態。
- 高階投影的夾層對門前通道是開的，玩家走得進去，控制器上方那格放得到方塊；不要寫「只能放在控制器正前方」。

## 5. 工作方式（照 AGENTS 與前一個任務的做法）

1. 走 superpowers brainstorming：這是改玩家看得到的規則，屬於架構級。
   - 需要使用者決定的，用 AskUserQuestion 問；題目、選項與說明原文照錄進 note。
   - 寫 spec `docs/superpowers/specs/<日期>-<主題>-design.md`，派一席審查，修完之後請使用者確認。
   - spec 要寫出它取代或修訂了哪些既有 spec 條文（M8 第 9 題、M10 的夾層與門前通道、覆寫範圍），舊 spec 只在文末加修訂。
2. writing-plans 寫 plan，派一席審查。
3. 實作用子代理逐片做（不讓子代理 commit），controller 審查後逐檔 commit；每片派一席審查，高風險片（例如出發規則、改寫入範圍）照 AGENTS 用兩席審查＋定向負控。
4. 驗證：
   - Tier 1：`gradlew test`、受影響的 GameTest 段、JAR 檢查（`& ./scripts/verification/m6-ci-gametest.ps1 -VerifyOnly -Artifacts @(...)`，在同一個 pwsh 用 `&`）；
   - 動到塌縮流程或存檔，就本機跑 W10；
   - 合併前在分支上 dispatch 重型 CI；
   - 人工 smoke 要先問使用者，前一次是 Claude 代操作，工具在 repo 外的 `QC-acceptance-evidence\tools\2026-12-17-g2\`。
5. 合併 main、tag、Release、刪工作樹，一律先問使用者；發行時先給終稿。

## 6. 前一個對話踩過的坑

- 工作樹刪除：路徑太長，要用 `\\?\` 前綴刪；shell 工作目錄不能停在要刪的工作樹裡。
- `m7-ci-gametest.ps1` 的 `-OutputRoot` 要放在工作樹內（`.superpowers\verification\…`），否則 `M6_OUTPUT_UNSAFE`。
- default GameTest run 不能新增宇宙目錄的列（M4 boundary oracle）；需要宇宙目錄的測試放 M5 run，並照 `scripts/verification/README.md`「新增 M5 GameTest」節的規定寫。
- `/advancement` 用 UUID 選擇器會被原版拒絕，要用玩家名字。
- 等 CI：repo 外有 `C:\Users\Ben\Documents\QC-acceptance-evidence\tools\ci-wait.ps1`（`-Sha <完整SHA> [-Event push|workflow_dispatch]`），會等 run 跑完、下載 Ubuntu artifact、彙總 XML。
- push 與手動觸發 CI 之前先 `Get-Date`，避開本機 06:45～08:00。
- 代操作遊戲：使用者可能自己開著主 checkout 的 client；工具用 `--username QC_A` 找視窗，不會碰到它。

## 7. 交回紀錄

（接手的對話在這裡記開工時間、Step0 的結果，以及之後的交接。）

- 2026-12-17 14:48 新對話（Claude Code，controller）接手。Step0 的結果與設計裁示記在本任務 note `docs/implementation-notes/2026-12-17-projection-circuit.md`；spec 是 `docs/superpowers/specs/2026-12-17-projection-circuit-design.md`。
- 2026-12-17 22:2x 結案：
  - C1、C2、D1、F1 都完成；
  - 1.2.0 已發布：tag `v1.2.0`（peeled `5c275f3`）、GitHub Release；main 前進到整合紀錄；
  - 經過與證據記在本任務 note 最上方的「最新：整合與發布 1.2.0」節；
  - 工作樹在整合紀錄併進 main 之後退役（使用者同意，分支保留），退役結果由下一個任務記錄。

  本交接檔到此結束。
